package com.rcst20.currentmusic.engine

import android.os.SystemClock
import androidx.compose.runtime.*

internal data class ChorusSegment(val start: Long, val end: Long)
internal fun List<ChorusSegment>.within(duration: Long): List<ChorusSegment> {
    if (duration <= 0) return emptyList()
    val clipped = mapNotNull { segment ->
        val end = minOf(segment.end, duration)
        if (segment.start >= 0 && end > segment.start) ChorusSegment(segment.start, end) else null
    }.sortedBy { it.start }
    val merged = mutableListOf<ChorusSegment>()
    clipped.forEach { segment ->
        val last = merged.lastOrNull()
        if (last != null && segment.start <= last.end) merged[merged.lastIndex] = last.copy(end = maxOf(last.end, segment.end))
        else merged += segment
    }
    return merged
}

/** Project only while ExoPlayer reports actual playback, never while buffering or paused. */
@Composable
internal fun smoothPlayback(now: NowPlaying): NowPlaying {
    val position by produceState(now.position, now.position, now.playing, now.loading, now.ready, now.generation) {
        value = now.position
        if (now.playing && now.ready && !now.loading) {
            val anchor = SystemClock.elapsedRealtime()
            while (true) withFrameNanos {
                val elapsed = now.position + SystemClock.elapsedRealtime() - anchor
                value = if (now.duration > 0) elapsed.coerceAtMost(now.duration) else elapsed
            }
        }
    }
    return now.copy(position = position)
}
