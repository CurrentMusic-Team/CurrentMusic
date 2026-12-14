package com.rcst20.currentmusic.engine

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

@Composable
internal fun rememberPlaybackPosition(now: NowPlaying, model: EngineViewModel): LongState {
    val position = remember(now.generation) { mutableLongStateOf(now.position) }
    val running = now.playing && now.ready && !now.loading
    LaunchedEffect(position, running, if (running) null else now.position) {
        position.longValue = model.playbackPosition()
        if (running) while (true) withFrameNanos { frame ->
            position.longValue = model.displayPosition(frame)
        }
    }
    return position
}
