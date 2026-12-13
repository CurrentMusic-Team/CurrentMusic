@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.rcst20.currentmusic.engine

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Reusable zero-allocation frame sampled at the exact AudioTrack output playhead. */
internal class AudioVisualSample {
    var rms: Float = 0f
    var peak: Float = 0f
    var loudness: Float = 0f
    var vocal: Float = 0f
    val bands: FloatArray = FloatArray(SpectrumAudioProcessor.BAND_COUNT)

    fun clear() {
        rms = 0f
        peak = 0f
        loudness = 0f
        vocal = 0f
        bands.fill(0f)
    }
}

/**
 * Passthrough Media3 [BaseAudioProcessor] computing 1024-pt FFT spectrum and time-domain RMS
 * loudness, buffering each frame by its exact presentation timestamp so [sampleAtPlayhead]
 * matches what leaves the speaker/Bluetooth route within ~1 display frame (<16 ms).
 */
internal class SpectrumAudioProcessor : BaseAudioProcessor() {
    companion object {
        const val BAND_COUNT = 12
        private const val FFT_SIZE = 1024
        private const val LOG2_N = 10
        private const val HOP_SIZE = 512
        private const val TIMELINE_CAPACITY = 512
        private const val FALLBACK_LATENCY_US = 220_000L
        private const val PRE_SMOOTH = 0.38f
    }

    private val ring = FloatArray(FFT_SIZE)
    private val sideRing = FloatArray(FFT_SIZE)
    private val vocal = VocalForeground()
    private var sideSum = 0f
    @Volatile private var resetVocal = true
    private var ringCursor = 0
    private var ringFilled = 0
    private var hopSamples = 0
    private var decimateSum = 0f
    private var decimateCount = 0

    private val hann = FloatArray(FFT_SIZE) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (FFT_SIZE - 1)))).toFloat()
    }
    private val bitReverse = IntArray(FFT_SIZE) { index ->
        var x = index
        var rev = 0
        repeat(LOG2_N) {
            rev = (rev shl 1) or (x and 1)
            x = x ushr 1
        }
        rev
    }
    private val real = FloatArray(FFT_SIZE)
    private val imag = FloatArray(FFT_SIZE)
    private val tempBands = FloatArray(BAND_COUNT)
    private var smoothLoudness = 0f
    private val smoothBands = FloatArray(BAND_COUNT)

    // Logarithmic 12-band bin boundaries for 1024-pt FFT (~43-47 Hz/bin, covering 43 Hz .. 14 kHz)
    private val bandEdges = intArrayOf(1, 2, 3, 5, 8, 12, 19, 30, 48, 76, 120, 190, 310)

    private val timelineLock = Any()
    private val tlPtsUs = LongArray(TIMELINE_CAPACITY)
    private val tlRms = FloatArray(TIMELINE_CAPACITY)
    private val tlPeak = FloatArray(TIMELINE_CAPACITY)
    private val tlLoudness = FloatArray(TIMELINE_CAPACITY)
    private val tlVocal = FloatArray(TIMELINE_CAPACITY)
    private val tlBands = FloatArray(TIMELINE_CAPACITY * BAND_COUNT)
    private var tlHead = 0
    private var tlCount = 0

    @Volatile private var pendingIncomingPtsUs = C.TIME_UNSET
    @Volatile private var hasFreshIncomingPts = false
    private var streamPtsUs = Double.NaN

    private var anchorPosUs = C.TIME_UNSET
    private var anchorMonoNs = 0L
    private var sinkPlaying = false
    private var playbackSpeed = 1f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val enc = inputAudioFormat.encoding
        if (enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    fun onIncomingPresentationTimeUs(ptsUs: Long) {
        if (ptsUs != C.TIME_UNSET && ptsUs >= 0L) {
            pendingIncomingPtsUs = ptsUs
            hasFreshIncomingPts = true
        }
    }

    fun onPlaybackPositionUs(posUs: Long) {
        if (posUs < 0L) return
        val nowNs = SystemClock.elapsedRealtimeNanos()
        synchronized(timelineLock) {
            anchorPosUs = posUs
            anchorMonoNs = nowNs
        }
    }

    fun onPlayStateChanged(playing: Boolean) {
        synchronized(timelineLock) {
            sinkPlaying = playing
            if (!playing && anchorPosUs >= 0L) {
                anchorMonoNs = SystemClock.elapsedRealtimeNanos()
            }
        }
    }

    fun onPlaybackSpeedChanged(speed: Float) {
        synchronized(timelineLock) {
            playbackSpeed = speed.coerceIn(0.25f, 4f)
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val readOnly = inputBuffer.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN)
        val out = replaceOutputBuffer(remaining)
        out.put(inputBuffer)
        out.flip()

        analyzeBuffer(readOnly)
    }

    private fun ByteBuffer.readLevel(floatPcm: Boolean): Float {
        if (!floatPcm) return getShort() / 32768f
        val sample = getFloat()
        return if (sample.isFinite()) sample.coerceIn(-1f, 1f) else 0f
    }

    private fun analyzeBuffer(buffer: ByteBuffer) {
        val channels = max(1, inputAudioFormat.channelCount)
        val floatPcm = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (floatPcm) 4 else 2
        val frameSize = channels * bytesPerSample
        if (frameSize <= 0) return

        val rate = inputAudioFormat.sampleRate.takeIf { it > 0 } ?: 44_100
        val step = max(1, (rate + 24_000) / 48_000)
        val effRate = rate.toDouble() / step.toDouble()
        val binHz = (effRate / FFT_SIZE).toFloat()
        val hopSeconds = (HOP_SIZE / effRate).toFloat()
        val usPerRawSample = 1_000_000.0 / rate.toDouble()
        val windowHalfUs = (FFT_SIZE * 500_000.0) / effRate

        if (hasFreshIncomingPts) {
            hasFreshIncomingPts = false
            val pts = pendingIncomingPtsUs.toDouble()
            if (streamPtsUs.isNaN() || abs(pts - streamPtsUs) > 85_000.0) {
                resetVocal = true
                streamPtsUs = pts
            } else {
                // Soft phase lock keeps sample clock aligned without discontinuous jumps
                streamPtsUs += (pts - streamPtsUs) * 0.25
            }
        }

        while (buffer.remaining() >= frameSize) {
            var mono = 0f
            if (channels == 2) {
                val left = buffer.readLevel(floatPcm)
                val right = buffer.readLevel(floatPcm)
                mono = (left + right) * 0.5f
                sideSum += (left - right) * 0.5f
            } else {
                for (c in 0 until channels) mono += buffer.readLevel(floatPcm)
                mono /= channels.toFloat()
            }

            if (!streamPtsUs.isNaN()) {
                streamPtsUs += usPerRawSample
            }

            decimateSum += mono
            decimateCount++
            val accumulated = decimateCount
            if (accumulated >= step) {
                val sample = decimateSum / accumulated
                sideRing[ringCursor] = sideSum / accumulated
                sideSum = 0f
                decimateSum = 0f
                decimateCount = 0

                ring[ringCursor] = sample
                ringCursor = (ringCursor + 1) and (FFT_SIZE - 1)
                if (ringFilled < FFT_SIZE) ringFilled++
                hopSamples++

                if (ringFilled >= FFT_SIZE && hopSamples >= HOP_SIZE) {
                    hopSamples = 0
                    val framePtsUs = if (streamPtsUs.isNaN()) {
                        -1L
                    } else {
                        (streamPtsUs - windowHalfUs).toLong().coerceAtLeast(0L)
                    }
                    computeAndEnqueueFrame(framePtsUs, binHz, hopSeconds, channels == 2)
                }
            }
        }
    }

    private fun computeAndEnqueueFrame(ptsUs: Long, binHz: Float, hopSeconds: Float, stereo: Boolean) {
        if (ptsUs < 0L) return

        // Time-domain RMS & Peak over the newest HOP_SIZE samples
        var sumSq = 0.0
        var peak = 0f
        val hopStart = (ringCursor - HOP_SIZE + FFT_SIZE) and (FFT_SIZE - 1)
        for (i in 0 until HOP_SIZE) {
            val s = ring[(hopStart + i) and (FFT_SIZE - 1)]
            sumSq += s.toDouble() * s.toDouble()
            val absS = abs(s)
            if (absS > peak) peak = absS
        }
        val rms = sqrt(sumSq / HOP_SIZE.toDouble()).toFloat().coerceIn(0f, 1f)
        val peakClamped = peak.coerceIn(0f, 1f)
        val dbLoud = ((20f * ln(max(rms, 1e-4f)) / ln(10f) + 38f) / 34f).coerceIn(0f, 1f).pow(1.30f)
        val linearRms = (rms * 2.15f).coerceIn(0f, 1f)
        val rawLoudness = (dbLoud * 0.45f + linearRms * 0.55f).coerceIn(0f, 1f)
        smoothLoudness = smoothLoudness * PRE_SMOOTH + rawLoudness * (1f - PRE_SMOOTH)
        val loudness = smoothLoudness

        // 1024-pt Hann-windowed radix-2 FFT
        for (i in 0 until FFT_SIZE) {
            val srcIndex = (ringCursor + i) and (FFT_SIZE - 1)
            val rev = bitReverse[i]
            real[rev] = ring[srcIndex] * hann[i]
            imag[rev] = sideRing[srcIndex] * hann[i]
        }

        var size = 2
        while (size <= FFT_SIZE) {
            val half = size ushr 1
            val angleStep = -2.0 * PI / size
            val wStepR = cos(angleStep).toFloat()
            val wStepI = sin(angleStep).toFloat()
            var start = 0
            while (start < FFT_SIZE) {
                var wR = 1f
                var wI = 0f
                for (k in 0 until half) {
                    val even = start + k
                    val odd = even + half
                    val tR = wR * real[odd] - wI * imag[odd]
                    val tI = wR * imag[odd] + wI * real[odd]
                    real[odd] = real[even] - tR
                    imag[odd] = imag[even] - tI
                    real[even] = real[even] + tR
                    imag[even] = imag[even] + tI
                    val nextWR = wR * wStepR - wI * wStepI
                    wI = wR * wStepI + wI * wStepR
                    wR = nextWR
                }
                start += size
            }
            size = size shl 1
        }

        // Gain factor 2 / (FFT_SIZE * 0.5 coherent Hann gain) = 4 / FFT_SIZE
        val scale = 4.0f / FFT_SIZE.toFloat()
        // Pack mid + i*side into a single complex FFT. The conjugate pair
        // Z[k], Z[N-k] recovers both real spectra without a second transform.
        // Only positive bins are overwritten; their mirror bins remain intact.
        for (k in 1..bandEdges.last()) {
            val mirror = FFT_SIZE - k
            val r = real[k]
            val i = imag[k]
            val midR = r + real[mirror]
            val midI = i - imag[mirror]
            real[k] = sqrt(midR * midR + midI * midI) * (0.5f * scale)
            if (stereo) {
                val sideR = i + imag[mirror]
                val sideI = real[mirror] - r
                imag[k] = sqrt(sideR * sideR + sideI * sideI) * (0.5f * scale)
            } else {
                imag[k] = 0f
            }
        }
        // Only the audio thread owns foreground history, even when a UI reset is requested.
        if (resetVocal) {
            resetVocal = false
            vocal.reset()
        }
        val vocalLevel = vocal.analyze(real, imag, binHz, hopSeconds, stereo)
        for (b in 0 until BAND_COUNT) {
            val lo = bandEdges[b]
            val hi = min(FFT_SIZE / 2 - 1, bandEdges[b + 1])
            var bandPeak = 0f
            for (bin in lo..hi) {
                val mag = real[bin]
                if (mag > bandPeak) bandPeak = mag
            }
            val tilted = bandPeak * (1f + b * 0.14f)
            val db = 20f * ln(max(tilted, 1e-4f)) / ln(10f)
            val rawBand = ((db + 50f) / 44f).coerceIn(0f, 1f).pow(1.38f)
            smoothBands[b] = smoothBands[b] * PRE_SMOOTH + rawBand * (1f - PRE_SMOOTH)
            tempBands[b] = smoothBands[b]
        }

        synchronized(timelineLock) {
            if (tlCount > 0) {
                val lastIdx = (tlHead + tlCount - 1) % TIMELINE_CAPACITY
                if (ptsUs + 120_000L < tlPtsUs[lastIdx]) {
                    // Backward discontinuity/seek detected; drop stale future frames
                    tlHead = 0
                    tlCount = 0
                }
            }
            val writeIdx = if (tlCount < TIMELINE_CAPACITY) {
                (tlHead + tlCount).also { tlCount++ } % TIMELINE_CAPACITY
            } else {
                tlHead.also { tlHead = (tlHead + 1) % TIMELINE_CAPACITY }
            }
            tlPtsUs[writeIdx] = ptsUs
            tlRms[writeIdx] = rms
            tlPeak[writeIdx] = peakClamped
            tlLoudness[writeIdx] = loudness
            tlVocal[writeIdx] = vocalLevel
            val bandBase = writeIdx * BAND_COUNT
            for (b in 0 until BAND_COUNT) {
                tlBands[bandBase + b] = tempBands[b]
            }
        }
    }

    /**
     * Samples the buffered timeline at the current hardware-compensated audio playhead,
     * linearly interpolating between neighboring frames. Returns false if no valid frame covers now.
     */
    fun sampleAtPlayhead(out: AudioVisualSample, playingHint: Boolean = true): Boolean {
        val nowNs = SystemClock.elapsedRealtimeNanos()
        synchronized(timelineLock) {
            if (tlCount <= 0) {
                out.clear()
                return false
            }
            val oldestIdx = tlHead
            val newestIdx = (tlHead + tlCount - 1) % TIMELINE_CAPACITY
            val oldestPts = tlPtsUs[oldestIdx]
            val newestPts = tlPtsUs[newestIdx]

            val targetPtsUs = if (anchorPosUs >= 0L) {
                val isAdvancing = playingHint && sinkPlaying
                val deltaUs = if (isAdvancing) {
                    val elapsedNs = (nowNs - anchorMonoNs).coerceIn(0L, 180_000_000L)
                    ((elapsedNs / 1_000L) * playbackSpeed).toLong()
                } else 0L
                anchorPosUs + deltaUs
            } else {
                (newestPts - FALLBACK_LATENCY_US).coerceAtLeast(0L)
            }

            if (targetPtsUs + 2_000_000L < oldestPts || targetPtsUs - newestPts > 400_000L) {
                out.clear()
                return false
            }

            if (targetPtsUs <= oldestPts || tlCount == 1) {
                copySlot(oldestIdx, out)
                return true
            }
            if (targetPtsUs >= newestPts) {
                copySlot(newestIdx, out)
                return true
            }

            // Binary search in logical index space [0 .. tlCount - 1]
            var lo = 0
            var hi = tlCount - 1
            while (lo + 1 < hi) {
                val mid = (lo + hi) ushr 1
                val slot = (tlHead + mid) % TIMELINE_CAPACITY
                if (tlPtsUs[slot] <= targetPtsUs) lo = mid else hi = mid
            }
            val idx0 = (tlHead + lo) % TIMELINE_CAPACITY
            val idx1 = (tlHead + hi) % TIMELINE_CAPACITY
            val pts0 = tlPtsUs[idx0]
            val pts1 = tlPtsUs[idx1]
            val span = (pts1 - pts0).coerceAtLeast(1L)
            val t = ((targetPtsUs - pts0).toFloat() / span.toFloat()).coerceIn(0f, 1f)
            val inv = 1f - t

            out.rms = tlRms[idx0] * inv + tlRms[idx1] * t
            out.peak = tlPeak[idx0] * inv + tlPeak[idx1] * t
            out.loudness = tlLoudness[idx0] * inv + tlLoudness[idx1] * t
            out.vocal = tlVocal[idx0] * inv + tlVocal[idx1] * t
            val base0 = idx0 * BAND_COUNT
            val base1 = idx1 * BAND_COUNT
            for (b in 0 until BAND_COUNT) {
                out.bands[b] = tlBands[base0 + b] * inv + tlBands[base1 + b] * t
            }
            return true
        }
    }

    private fun copySlot(slot: Int, out: AudioVisualSample) {
        out.rms = tlRms[slot]
        out.peak = tlPeak[slot]
        out.loudness = tlLoudness[slot]
        out.vocal = tlVocal[slot]
        val base = slot * BAND_COUNT
        for (b in 0 until BAND_COUNT) {
            out.bands[b] = tlBands[base + b]
        }
    }

    private fun clearBuffersOnly() {
        resetVocal = true
        sideRing.fill(0f)
        sideSum = 0f
        ring.fill(0f)
        ringCursor = 0
        ringFilled = 0
        hopSamples = 0
        decimateSum = 0f
        decimateCount = 0
        pendingIncomingPtsUs = C.TIME_UNSET
        hasFreshIncomingPts = false
        streamPtsUs = Double.NaN
        smoothLoudness = 0f
        smoothBands.fill(0f)
        synchronized(timelineLock) {
            tlHead = 0
            tlCount = 0
            anchorPosUs = C.TIME_UNSET
            anchorMonoNs = 0L
        }
    }

    fun clearLevels() {
        clearBuffersOnly()
        synchronized(timelineLock) {
            sinkPlaying = false
        }
    }

    fun onSinkFlush() {
        clearBuffersOnly()
    }

    fun onSinkReset() {
        clearLevels()
    }

    override fun onFlush() {
        clearBuffersOnly()
    }

    override fun onReset() {
        clearLevels()
    }
}
