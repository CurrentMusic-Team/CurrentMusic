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

/** Only the progress slider and the active lyric consume this clock. */
@Composable
internal fun rememberPlaybackPosition(now: NowPlaying): State<Long> {
    val position = remember(now.generation) { mutableLongStateOf(now.position) }
    LaunchedEffect(now.generation, now.position, now.duration, now.playing, now.ready, now.loading) {
        position.longValue = now.position
        if (now.playing && now.ready && !now.loading) {
            val anchor = SystemClock.elapsedRealtime()
            val duration = now.knownDuration()
            while (duration <= 0 || position.longValue < duration) {
                withFrameNanos {
                    val projected = now.position + SystemClock.elapsedRealtime() - anchor
                    position.longValue = if (duration > 0) minOf(projected, duration) else projected
                }
            }
        }
    }
    return position
}
