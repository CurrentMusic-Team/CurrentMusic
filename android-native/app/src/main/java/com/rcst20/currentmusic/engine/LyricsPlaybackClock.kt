// Adapted from szzsuke/Mimikyu, LyricsPlaybackClock.kt (a9e7fb2).
// Copyright (c) 2026 rinchao0721. MIT, see assets/licenses/mimikyu-MIT.txt.
// OpenCT changes: share vsync samples, distribute phase corrections between
// samples, and bound extrapolation when the player's position stops updating.
package com.rcst20.currentmusic.engine

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToLong

/** Main-thread display time only. Seeks and persisted progress use the actual player. */
internal class LyricsPlaybackClock(
    private val position: () -> Long,
    private val speed: () -> Float
) {
    private var generation = -1L
    private var frameNs = 0L
    private var sampleNs = 0L
    private var sourceMs = 0L
    private var positionMs = 0.0
    private var remainingErrorMs = 0.0
    private var rate = 1f

    // Media3 also signals seeks, loops, play/pause and speed changes here.
    fun reset() {
        frameNs = 0L
    }

    fun read(frame: Long, now: NowPlaying): Long {
        if (!now.playing || !now.ready || now.loading) {
            reset()
            return position()
        }
        val fresh = frameNs == 0L || generation != now.generation || frame - frameNs > MAX_FRAME_GAP_NS
        if (!fresh && frame <= frameNs) return positionMs.roundToLong()

        val elapsedMs = if (fresh) 0.0 else (frame - frameNs) / 1_000_000.0
        frameNs = frame
        val projected = positionMs + elapsedMs * rate
        if (fresh || frame - sampleNs >= SAMPLE_INTERVAL_NS) {
            val sample = position()
            sampleNs = frame
            generation = now.generation
            rate = speed()
            // A repeated sample is not a request to rewind to the last anchor.
            if (fresh || sample != sourceMs) {
                sourceMs = sample
                remainingErrorMs = sourceMs - projected
                if (fresh || abs(remainingErrorMs) > DISCONTINUITY_MS * maxOf(1f, rate)) {
                    remainingErrorMs = 0.0
                    val anchor = if (now.duration > 0) minOf(sourceMs, now.duration) else sourceMs
                    positionMs = anchor.toDouble()
                    return anchor
                }
            }
        }

        // Apply the filter at display cadence, even on frames between media samples.
        val correction = remainingErrorMs * (1.0 - exp(-elapsedMs / CORRECTION_MS))
        remainingErrorMs -= correction
        val limit = sourceMs + MAX_PREDICTION_MS * rate
        positionMs = (projected + correction).coerceAtMost(limit).coerceAtLeast(positionMs)
        if (now.duration > 0) positionMs = minOf(positionMs, now.duration.toDouble())
        return positionMs.roundToLong()
    }

    private companion object {
        const val SAMPLE_INTERVAL_NS = 48_000_000L
        const val MAX_FRAME_GAP_NS = 750_000_000L
        const val DISCONTINUITY_MS = 750.0
        const val MAX_PREDICTION_MS = 500.0
        const val CORRECTION_MS = 120.0
    }
}
