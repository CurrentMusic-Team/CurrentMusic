// Adapted from 6xingyv/accompanist-lyrics-ui, RowRenderState.kt (e563638).
// Copyright 2025 6xingyv. Apache-2.0, see assets/licenses/accompanist-lyrics-ui-Apache-2.0.txt.
// OpenCT changes: Long media timestamps, independent cursors for overlapping
// sweeps, and a shared timing model for Compose and the Android overlay.
package com.rcst20.currentmusic.engine

/** Endpoints are in reading order, so RTL sweeps have from > to. */
internal data class SweepSegment(val start: Long, val end: Long, val from: Float, val to: Float)

/** One non-overlapping sequence in a single visual direction. Owned by one drawing host. */
internal class KaraokeTimeline(private val segments: List<SweepSegment>) {
    init {
        require(segments.isNotEmpty())
    }

    private var cursor = 0
    private var previousTime = Long.MIN_VALUE

    fun centerAt(now: Long, halfFade: Float = 0f): Float {
        if (previousTime == Long.MIN_VALUE || now < previousTime || now - previousTime > 1000L) {
            var low = 0
            var high = segments.size
            while (low < high) {
                val middle = (low + high) ushr 1
                if (segments[middle].start <= now) low = middle + 1 else high = middle
            }
            cursor = (low - 1).coerceAtLeast(0)
        }
        while (cursor < segments.lastIndex && now >= segments[cursor + 1].start) cursor++
        previousTime = now
        val segment = segments[cursor]
        val fraction = when {
            now < segment.start -> 0f
            now >= segment.end -> 1f
            else -> (now - segment.start).toFloat() / (segment.end - segment.start)
        }
        // Move the whole soft edge outside the text at the first and last timestamps.
        val extension = if (segment.from > segment.to) -halfFade else halfFade
        val from = if (cursor == 0) segment.from - extension else segment.from
        val to = if (cursor == segments.lastIndex) segment.to + extension else segment.to
        return from + (to - from) * fraction
    }
}
