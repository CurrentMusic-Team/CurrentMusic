package com.rcst20.currentmusic.engine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Path
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

internal const val POLAR_POINTS = 48

/**
 * Audio envelope shared by the player page glow and the desktop lyrics island.
 * Both surfaces advance the same prefilter, gravity falloff and beat spring, so they pulse identically.
 */
internal class GlowEnvelope {
    val sample = AudioVisualSample()
    val filteredBands = FloatArray(SpectrumAudioProcessor.BAND_COUNT)
    val smoothedBands = FloatArray(SpectrumAudioProcessor.BAND_COUNT)
    val polarBands = FloatArray(SpectrumAudioProcessor.BAND_COUNT)
    val prevBands = FloatArray(SpectrumAudioProcessor.BAND_COUNT)
    val bandBaseline = FloatArray(SpectrumAudioProcessor.BAND_COUNT)
    val bandFallTime = FloatArray(SpectrumAudioProcessor.BAND_COUNT)
    var loudness = 0f
    var subBass = 0f
    var mid = 0f
    var high = 0f
    var beatPos = 0f
    var beatVel = 0f
    var beatCooldown = 0f
    var glowLuma = 0f
    var coronaLuma = 0f
    var vocal = 0f
    var activeFactor = 0f
    var orbitPhase = 0f
    private var ringPhase = 0f
    private var sinceAccent = 2f
    private var accentDensity = 0f
    private var passageLevel = 0f
    var ringPulse = 0f
        private set
    private val vocalLobes = FloatArray(3)

    var avgSubBass = 0f
    var avgLoudness = 0f
    var avgFlux = 0f
    var waveCooldown = 0f

    val waveProgress = FloatArray(2)
    val waveStrength = FloatArray(2)
    val waveHueMix = FloatArray(2)

    val polarX = FloatArray(POLAR_POINTS)
    val polarY = FloatArray(POLAR_POINTS)
    val outerPolarPath = Path()
    val innerPolarPath = Path()

    var tick by mutableLongStateOf(0L)

    fun reset() {
        loudness = 0f; subBass = 0f; mid = 0f; high = 0f
        beatPos = 0f; beatVel = 0f; beatCooldown = 0f
        glowLuma = 0f; coronaLuma = 0f; vocal = 0f
        waveProgress.fill(0f); waveStrength.fill(0f); waveHueMix.fill(0f)
        filteredBands.fill(0f); smoothedBands.fill(0f); polarBands.fill(0f)
        prevBands.fill(0f); bandBaseline.fill(0f); bandFallTime.fill(0f)
        ringPhase = 0f; sinceAccent = 2f; accentDensity = 0f
        passageLevel = 0f; ringPulse = 0f; vocalLobes.fill(0f)
        avgSubBass = 0f; avgFlux = 0f; avgLoudness = 0f; waveCooldown = 0f
        tick++
    }

    /** Advances one frame and reports whether the envelope has settled and drawing can stop. */
    fun advance(dt: Float, sensitivity: Float, playing: Boolean,
        analyzer: SpectrumAudioProcessor?, speed: Float, vocalBoost: Float): Boolean {
        val sens = sensitivity.coerceIn(PlayerAppearance.MIN_GLOW_SCALE, PlayerAppearance.MAX_GLOW_SCALE)
        val sensGain = 0.55f + sens * 1.15f
        val hasAudio = playing && analyzer != null && analyzer.sampleAtPlayhead(sample, playingHint = true)

        // Follow the separated foreground independently of the beat detector. A sustained
        // note can widen the light without generating extra kicks or travelling waves.
        val voice = if (hasAudio) sample.vocal else 0f
        val targetVocal = (voice * vocalBoost.coerceIn(0f, 1f) * (1.25f + sens * 0.85f)).coerceIn(0f, 1f)
        vocal += (targetVocal - vocal) * (dt * if (targetVocal > vocal) 28f else 9f).coerceAtMost(1f)

        var bassFlux = 0f
        var midFlux = 0f
        val gravityAccel = 6.5f + sens * 5.5f
        for (b in 0 until SpectrumAudioProcessor.BAND_COUNT) {
            val raw = if (hasAudio) sample.bands[b] else 0f
            filteredBands[b] += (raw - filteredBands[b]) * (dt * 22f).coerceAtMost(1f)
            val f = filteredBands[b]
            val diff = (f - prevBands[b]).coerceAtLeast(0f)
            prevBands[b] = f
            if (b <= 2) bassFlux += diff else if (b <= 7) midFlux += diff

            val baseRate = if (f < bandBaseline[b]) 2.2f else 1.0f
            bandBaseline[b] += (f - bandBaseline[b]) * (dt * baseRate).coerceAtMost(1f)
            val delta = (f - bandBaseline[b] * 0.74f).coerceAtLeast(0f)
            val targetBand = if (hasAudio) {
                (f * (0.38f - 0.10f * sens) + delta * (1.20f * sensGain)).coerceIn(0f, 1f).pow(1.12f)
            } else 0f

            val cur = smoothedBands[b]
            if (targetBand >= cur) {
                smoothedBands[b] = cur + (targetBand - cur) * (dt * 26f).coerceAtMost(1f)
                bandFallTime[b] = 0f
            } else {
                bandFallTime[b] = (bandFallTime[b] + dt).coerceAtMost(1.2f)
                val drop = gravityAccel * bandFallTime[b] * dt
                smoothedBands[b] = (cur - drop).coerceAtLeast(targetBand)
            }
        }
        for (b in 0 until SpectrumAudioProcessor.BAND_COUNT) {
            val prev = smoothedBands[(b - 1).coerceAtLeast(0)]
            val curr = smoothedBands[b]
            val next = smoothedBands[(b + 1).coerceAtMost(SpectrumAudioProcessor.BAND_COUNT - 1)]
            polarBands[b] = prev * 0.22f + curr * 0.56f + next * 0.22f
        }

        val rawLoudness = if (hasAudio) sample.loudness else 0f
        val targetSubBass = if (hasAudio) {
            val b0 = filteredBands[0]
            val b1 = filteredBands[1]
            val b2 = filteredBands[2]
            (maxOf(b0, b1, b2) * 0.65f + (b0 * 0.45f + b1 * 0.35f + b2 * 0.20f) * 0.35f).coerceIn(0f, 1f)
        } else 0f
        val targetMid = if (hasAudio) {
            ((polarBands[3] + polarBands[4] + polarBands[5] + polarBands[6]) / 4f).coerceIn(0f, 1f)
        } else 0f
        val targetHigh = if (hasAudio) {
            ((polarBands[7] + polarBands[8] + polarBands[9] + polarBands[10] + polarBands[11]) / 5f).coerceIn(0f, 1f)
        } else 0f

        val totalFlux = bassFlux * 0.62f + midFlux * 0.26f
        val subSurge = if (hasAudio) (targetSubBass - avgSubBass * 0.92f).coerceAtLeast(0f) else 0f
        val loudSurge = if (hasAudio) (rawLoudness - avgLoudness * 0.92f).coerceAtLeast(0f) else 0f

        avgSubBass += (targetSubBass - avgSubBass) * (dt * 3.8f).coerceAtMost(1f)
        avgLoudness += (rawLoudness - avgLoudness) * (dt * 2.8f).coerceAtMost(1f)
        avgFlux += (totalFlux - avgFlux) * (dt * 3.5f).coerceAtMost(1f)

        val fluxExcess = (totalFlux - avgFlux * (1.28f - sens * 0.35f)).coerceAtLeast(0f)
        val loudGate = ((rawLoudness - 0.04f) / 0.16f).coerceIn(0f, 1f)
        val onsetStrength = if (hasAudio) {
            ((subSurge * 2.4f + loudSurge * 2.1f + fluxExcess * 3.2f) * sensGain * loudGate).coerceIn(0f, 1f)
        } else 0f

        beatCooldown = (beatCooldown - dt).coerceAtLeast(0f)
        val omega = 11.5f + sens * 4.5f
        val triggerThreshold = 0.42f - sens * 0.18f
        if (hasAudio && beatCooldown <= 0f && onsetStrength > triggerThreshold && rawLoudness > 0.08f) {
            val impulseVel = (onsetStrength * omega * 2.45f).coerceIn(0f, omega * 2.75f)
            if (impulseVel > beatVel) beatVel = beatVel * 0.30f + impulseVel * 0.70f
            beatCooldown = 0.14f
        }
        val subDt = dt * 0.5f
        repeat(2) {
            val acc = -omega * omega * beatPos - 2f * omega * beatVel
            beatVel += acc * subDt
            beatPos = (beatPos + beatVel * subDt).coerceIn(0f, 1.05f)
        }

        val reactiveLoud = if (hasAudio) {
            (rawLoudness * (0.50f - 0.12f * sens) + loudSurge * (1.9f * sensGain) + beatPos * 0.32f).coerceIn(0f, 1f)
        } else 0f
        loudness += (reactiveLoud - loudness) *
            (dt * if (reactiveLoud > loudness) 24f else (7.0f + sens * 2.5f)).coerceAtMost(1f)

        val reactiveSub = if (hasAudio) {
            (targetSubBass * (0.45f - 0.10f * sens) + subSurge * (2.0f * sensGain) + beatPos * 0.30f).coerceIn(0f, 1f)
        } else 0f
        subBass += (reactiveSub - subBass) *
            (dt * if (reactiveSub > subBass) 28f else (7.5f + sens * 2.5f)).coerceAtMost(1f)
        mid += (targetMid - mid) *
            (dt * if (targetMid > mid) 22f else (6.5f + sens * 2.0f)).coerceAtMost(1f)
        high += (targetHigh - high) *
            (dt * if (targetHigh > high) 24f else (7.0f + sens * 2.0f)).coerceAtMost(1f)

        val targetGlowLuma = if (hasAudio) {
            (rawLoudness * 0.46f + loudness * 0.34f + beatPos * 0.22f).coerceIn(0f, 1f)
        } else 0f
        glowLuma += (targetGlowLuma - glowLuma) *
            (dt * if (targetGlowLuma > glowLuma) 9.5f else 3.8f).coerceAtMost(1f)

        val targetCoronaLuma = if (hasAudio) {
            (loudness * 0.28f + beatPos * 0.72f).coerceIn(0f, 1f)
        } else 0f
        coronaLuma += (targetCoronaLuma - coronaLuma) *
            (dt * if (targetCoronaLuma > coronaLuma) 13f else 4.6f).coerceAtMost(1f)

        // Measure closely spaced attacks separately from the original beat spring:
        // a steady tone can keep the spring active but does not establish a fast rhythm.
        sinceAccent += dt
        accentDensity *= kotlin.math.exp(-dt / 0.82f)
        if (hasAudio && sinceAccent >= 0.155f && rawLoudness > 0.11f &&
            (fluxExcess > 0.055f * dt * 60f || rawLoudness > avgLoudness + 0.10f)) {
            val proximity = ((0.64f - sinceAccent) / 0.34f).coerceIn(0f, 1f)
            accentDensity = (accentDensity + proximity * 0.66f).coerceAtMost(1f)
            sinceAccent = 0f
        }
        passageLevel += (rawLoudness - passageLevel) * dt * 0.55f
        val lift = ((rawLoudness - passageLevel) * 2.8f + (rawLoudness - 0.50f) * 1.6f).coerceIn(0f, 1f)
        val drive = maxOf(accentDensity, lift)
        val pulse = if (hasAudio) drive * (beatPos * 1.55f + loudSurge * 1.8f).coerceIn(0f, 1f) else 0f
        ringPulse += (pulse - ringPulse) * (dt * if (pulse > ringPulse) 24f else 10f).coerceAtMost(1f)
        // Three separate directions for the body, middle and presence of a voice.
        for (i in vocalLobes.indices) {
            val b = 3 + i * 2
            val energy = (filteredBands[b] + filteredBands[b + 1]) * 0.5f
            val reach = vocal * (0.30f + energy * 1.55f).coerceAtMost(1f)
            vocalLobes[i] += (reach - vocalLobes[i]) * (dt * 18f).coerceAtMost(1f)
        }

        val targetActive = if (playing) 1f else 0f
        activeFactor += (targetActive - activeFactor) *
            (dt * if (playing) 6f else 2.6f).coerceAtMost(1f)

        if (playing) {
            ringPhase = (ringPhase + dt * EngineMotion.MotionRate * speed * (0.038f + drive * 0.055f)) % 1f
            orbitPhase = (orbitPhase + dt * EngineMotion.MotionRate / 11f * speed * (0.65f + loudness * 0.70f)) % 1f
        }

        waveCooldown = (waveCooldown - dt).coerceAtLeast(0f)
        if (hasAudio && waveCooldown <= 0f && onsetStrength > (0.50f - sens * 0.20f) && rawLoudness > 0.09f) {
            var slot = -1
            var oldest = -1f
            for (i in waveProgress.indices) {
                val p = waveProgress[i]
                if (p <= 0f) {
                    slot = i
                    break
                }
                if (p > oldest) {
                    oldest = p
                    slot = i
                }
            }
            if (slot >= 0) {
                waveProgress[slot] = 0.001f
                waveStrength[slot] = (0.45f + onsetStrength * 0.55f).coerceIn(0.35f, 1f)
                waveHueMix[slot] = (targetMid - targetSubBass + 0.5f).coerceIn(0f, 1f)
                waveCooldown = 0.22f
            }
        }

        var anyWaveActive = false
        for (i in waveProgress.indices) {
            val p = waveProgress[i]
            if (p > 0f) {
                val next = p + dt * 1.45f
                if (next >= 1f) waveProgress[i] = 0f
                else {
                    waveProgress[i] = next
                    anyWaveActive = true
                }
            }
        }

        tick++
        return !playing &&
            loudness < 0.004f &&
            beatPos < 0.004f &&
            glowLuma < 0.004f && vocal < 0.004f &&
            !anyWaveActive &&
            abs(activeFactor - targetActive) < 0.01f
    }

    /** Fills the outer polar spectrum points and returns the largest radius. */
    fun outerPolar(focalX: Float, focalY: Float, minDim: Float, amplitude: Float): Float {
        val beat = beatPos.coerceIn(0f, 1f)
        val amp = amplitude.coerceIn(PlayerAppearance.MIN_GLOW_SCALE, PlayerAppearance.MAX_GLOW_SCALE)
        val base = 0.30f + (loudness * 0.085f + beat * 0.10f + ringPulse * 0.19f) * amp
        val spin = ringPhase * Math.PI * 2.0
        var maxRadius = 0f
        for (i in 0 until POLAR_POINTS) {
            // Mirrored spectrum with a continuous seam, plus tapered lobes spaced 120° apart.
            val bin = (i / 2) % 12
            val band = if (bin < 6) bin * 2 else (11 - bin) * 2 + 1
            val sector = i / 16
            val distance = abs(i % 16 - 8)
            val taper = (1f - distance / 4f).coerceAtLeast(0f)
            val extension = vocalLobes[sector] * taper * taper * (3f - 2f * taper)
            val radius = base + amp * (polarBands[band] * (0.14f + beat * 0.08f) + extension * 0.48f)
            val r = minDim * radius
            maxRadius = maxOf(r, maxRadius)
            val theta = (i + 4) * Math.PI * 2.0 / POLAR_POINTS + spin
            polarX[i] = focalX + cos(theta).toFloat() * r
            polarY[i] = focalY + sin(theta).toFloat() * r
        }
        return maxRadius
    }

    /** Scales the current polar points toward the focal point for the inner aura. */
    fun innerPolar(focalX: Float, focalY: Float, scale: Float) {
        for (i in 0 until POLAR_POINTS) {
            polarX[i] = focalX + (polarX[i] - focalX) * scale
            polarY[i] = focalY + (polarY[i] - focalY) * scale
        }
    }
}

internal fun buildClosedCatmullRom(xs: FloatArray, ys: FloatArray, count: Int, out: Path) {
    out.reset()
    if (count < 3) return
    out.moveTo(xs[0], ys[0])
    for (i in 0 until count) {
        val p0 = (i - 1 + count) % count
        val p1 = i
        val p2 = (i + 1) % count
        val p3 = (i + 2) % count
        val c1x = xs[p1] + (xs[p2] - xs[p0]) / 6f
        val c1y = ys[p1] + (ys[p2] - ys[p0]) / 6f
        val c2x = xs[p2] - (xs[p3] - xs[p1]) / 6f
        val c2y = ys[p2] - (ys[p3] - ys[p1]) / 6f
        out.cubicTo(c1x, c1y, c2x, c2y, xs[p2], ys[p2])
    }
    out.close()
}
