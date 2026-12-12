@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.rcst20.currentmusic.engine

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Lightweight passthrough Media3 [BaseAudioProcessor] computing real-time 12-band FFT magnitudes
 * directly from ExoPlayer's decoded PCM audio frames without requiring RECORD_AUDIO permissions.
 */
internal class SpectrumAudioProcessor : BaseAudioProcessor() {
    companion object {
        const val BAND_COUNT = 12
        private const val FFT_SIZE = 256
        private const val LOG2_N = 8
        private const val MIN_EMIT_INTERVAL_MS = 32L
    }

    private val _bands = MutableStateFlow(FloatArray(BAND_COUNT))
    val bands = _bands.asStateFlow()

    private val ring = FloatArray(FFT_SIZE)
    private var ringCursor = 0
    private var ringFilled = 0
    private var sampleSkipCounter = 0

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
    private val smoothed = FloatArray(BAND_COUNT)
    private var lastEmitMs = 0L

    // Logarithmically spaced bin ranges across bins 1..104 of the 256-pt FFT
    private val bandEdges = intArrayOf(1, 2, 3, 5, 7, 10, 15, 22, 32, 46, 66, 90, 118)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val enc = inputAudioFormat.encoding
        if (enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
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

    private fun analyzeBuffer(buffer: ByteBuffer) {
        val channels = max(1, inputAudioFormat.channelCount)
        val encoding = inputAudioFormat.encoding
        val bytesPerSample = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val frameSize = channels * bytesPerSample
        if (frameSize <= 0) return

        // Target roughly 16-24kHz effective analysis rate by decimation on high sample rates
        val rate = inputAudioFormat.sampleRate.takeIf { it > 0 } ?: 44_100
        val step = max(1, rate / 24_000)

        while (buffer.remaining() >= frameSize) {
            var mono = 0f
            if (encoding == C.ENCODING_PCM_FLOAT) {
                for (c in 0 until channels) {
                    mono += buffer.getFloat()
                }
            } else {
                for (c in 0 until channels) {
                    mono += buffer.getShort().toFloat() / 32768f
                }
            }
            mono /= channels.toFloat()

            if (sampleSkipCounter % step == 0) {
                ring[ringCursor] = mono
                ringCursor = (ringCursor + 1) and (FFT_SIZE - 1)
                if (ringFilled < FFT_SIZE) ringFilled++
            }
            sampleSkipCounter++
        }

        if (ringFilled >= FFT_SIZE) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastEmitMs >= MIN_EMIT_INTERVAL_MS) {
                lastEmitMs = now
                computeBands()
            }
        }
    }

    private fun computeBands() {
        for (i in 0 until FFT_SIZE) {
            val srcIndex = (ringCursor + i) and (FFT_SIZE - 1)
            val rev = bitReverse[i]
            real[rev] = ring[srcIndex] * hann[i]
            imag[rev] = 0f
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

        val scale = 2.0f / FFT_SIZE.toFloat()
        for (b in 0 until BAND_COUNT) {
            val lo = bandEdges[b]
            val hi = min(FFT_SIZE / 2 - 1, bandEdges[b + 1])
            var peak = 0f
            for (bin in lo..hi) {
                val mag = hypot(real[bin], imag[bin]) * scale
                if (mag > peak) peak = mag
            }
            // Apply mild treble tilt compensation + log perceptual compression
            val tilted = peak * (1f + b * 0.08f)
            val db = 20f * ln(max(tilted, 1e-4f)) / ln(10f)
            val normalized = ((db + 54f) / 48f).coerceIn(0f, 1f).pow(1.15f)
            val prev = smoothed[b]
            val alpha = if (normalized > prev) 0.56f else 0.22f
            smoothed[b] = prev + (normalized - prev) * alpha
        }
        _bands.value = smoothed.copyOf()
    }

    fun clearLevels() {
        ring.fill(0f)
        ringCursor = 0
        ringFilled = 0
        smoothed.fill(0f)
        _bands.value = FloatArray(BAND_COUNT)
    }

    override fun onFlush() {
        ring.fill(0f)
        ringCursor = 0
        ringFilled = 0
    }

    override fun onReset() {
        clearLevels()
    }
}
