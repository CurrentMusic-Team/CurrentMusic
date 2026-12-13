package com.rcst20.currentmusic.engine

import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Causal foreground estimate for visualization, using the existing Hann spectrum.
 * Inspired by REPET-SIM (librosa) and the stereo/sustain cues in SplitScope.
 * Only magnitudes and an envelope are retained. No resynthesis or look-ahead.
 */
internal class VocalForeground {
    private companion object {
        const val BINS = 256
        const val HISTORY = 128
        const val EPS = 1e-9f
    }

    // Sample roughly 12 seconds of history at 10 Hz. Never search the current phrase.
    private val history = FloatArray(HISTORY * BINS)
    private val norms = FloatArray(HISTORY)
    private val background = FloatArray(BINS)
    private val sustained = FloatArray(BINS)
    private var count = 0
    private var cursor = 0
    private var untilUpdate = 0f
    private var average = 0f
    private var level = 0f

    fun reset() {
        count = 0
        cursor = 0
        untilUpdate = 0f
        background.fill(0f)
        sustained.fill(0f)
        average = 0f
        level = 0f
    }

    // Median of three earlier spectra selected by cosine similarity, excluding
    // the most recent 1.5 s. A weak match must not erase a new solo.
    private fun updateBackground(mid: FloatArray, lo: Int, hi: Int) {
        var power = 0f
        for (k in lo..hi) power += mid[k] * mid[k]
        val norm = sqrt(power)
        var first = -1
        var second = -1
        var third = -1
        var a = 0f
        var b = 0f
        var c = 0f
        if (norm > 0.002f) {
            for (age in 16..count) {
                val slot = (cursor + HISTORY - age) % HISTORY
                val base = slot * BINS
                var dot = 0f
                for (k in lo..hi) dot += mid[k] * history[base + k]
                val score = dot / (norm * norms[slot] + EPS)
                when {
                    score > a -> {
                        third = second; c = b
                        second = first; b = a
                        first = base; a = score
                    }
                    score > b -> {
                        third = second; c = b
                        second = base; b = score
                    }
                    score > c -> { third = base; c = score }
                }
            }
        }
        val confidence = ((c - 0.28f) / 0.48f).coerceIn(0f, 1f)
        for (k in lo..hi) {
            background[k] = if (third < 0) 0f else {
                val x = history[first + k]
                val y = history[second + k]
                val z = history[third + k]
                maxOf(minOf(x, y), minOf(maxOf(x, y), z)) * confidence
            }
        }
        mid.copyInto(history, cursor * BINS + lo, lo, hi + 1)
        norms[cursor] = norm
        cursor = (cursor + 1) % HISTORY
        count = minOf(count + 1, HISTORY)
    }

    fun analyze(mid: FloatArray, side: FloatArray, binHz: Float, dt: Float, stereo: Boolean): Float {
        val lo = (120f / binHz).toInt().coerceIn(1, BINS - 1)
        val hi = (4600f / binHz).toInt().coerceIn(lo, BINS - 1)
        untilUpdate -= dt
        if (untilUpdate <= 0f) {
            updateBackground(mid, lo, hi)
            untilUpdate += 0.1f
        }

        var total = 0f
        var voice = 0f
        var body = 0f
        var presence = 0f
        var flux = 0f
        for (k in lo..hi) {
            val hz = k * binHz
            val m = mid[k]
            val power = m * m
            val sidePower = side[k] * side[k]
            total += power + sidePower
            // Soft spatial mask: a sound panned to one side also has a large difference channel.
            val centre = if (stereo) power / (power + 3f * sidePower + EPS) else 0.82f
            val backing = minOf(m, background[k])
            val residual = m - backing
            val foreground = residual * residual / (residual * residual + 2f * backing * backing + EPS)

            // Short percussive attacks have little support in previous frames.
            val prev = sustained[k]
            val stability = (prev / (m + 0.0001f)).coerceIn(0f, 1f)
            flux += (m - prev).coerceAtLeast(0f) * m
            sustained[k] += (m - prev) * (dt * if (m > prev) 24f else 10f).coerceAtMost(1f)
            val band = minOf((hz - 110f) / 170f, (4600f - hz) / 1200f).coerceIn(0f, 1f)
            // Retain some centered energy for held notes and repeated choruses.
            val mask = centre * band * stability * (0.30f + 0.70f * foreground)
            val separated = power * mask * mask
            voice += separated
            if (hz < 1050f) body += separated else presence += separated
        }

        // Reject isolated bass notes and cymbals. A voice usually has both
        // lower harmonics and higher formants. Require prominence as well as volume.
        val balance = minOf(body / 0.18f, presence / 0.045f) / (voice + EPS)
        val share = (voice / (total + EPS)).coerceIn(0f, 1f)
        val onset = (flux / (total + EPS)).coerceIn(0f, 1f)
        // One-sided amplitudes scaled by 4/N with a Hann window: RMS² = sum(magnitude²)/3.
        val rms = sqrt(voice / 3f)
        val volume = ((20f * ln(maxOf(rms, 0.0001f)) / ln(10f) + 44f) / 31f).coerceIn(0f, 1f)
        val confidence = balance.coerceIn(0f, 1f) * ((share - 0.035f) / 0.29f).coerceIn(0f, 1f)
        val strength = volume * confidence * (1f - onset)
        average += (strength - average) * (dt * 0.55f).coerceAtMost(1f)
        val target = (strength * 0.75f + (strength - average).coerceAtLeast(0f) * 0.80f).coerceIn(0f, 1f)
        level += (target - level) * (dt * if (target > level) 20f else 24f).coerceAtMost(1f)
        return level
    }
}
