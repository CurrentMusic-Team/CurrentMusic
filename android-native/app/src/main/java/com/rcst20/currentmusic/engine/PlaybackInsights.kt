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

/** One main-thread display clock shared by the player, mini-player and overlay.
 * Sample the media clock periodically, then advance with vsync between anchors.
 * Never use this extrapolated time for actual seeking, audio or saved positions.
 */
internal class PlaybackFrameClock {
    private var generation = -1L
    private var anchorNs = 0L
    private var frameNs = 0L
    private var displayed = 0.0
    private var rate = 1f
    private var correction = 0.0

    fun reset() { anchorNs = 0L }

    inline fun read(frame: Long, now: NowPlaying, position: () -> Long, speed: () -> Float): Long {
        if (!now.playing || !now.ready || now.loading) {
            reset()
            return position()
        }
        val fresh = generation != now.generation || anchorNs == 0L || frame - frameNs > 150_000_000L
        if (!fresh && frame <= frameNs) return displayed.toLong()
        val step = (frame - frameNs) / 1_000_000.0 * rate
        frameNs = frame
        if (!fresh) displayed += step * (1.0 + correction)
        if (fresh || frame - anchorNs >= 48_000_000L) {
            val actual = position()
            val error = actual - displayed
            if (fresh || kotlin.math.abs(error) >= 90.0) {
                displayed = actual.toDouble()
                correction = 0.0
            } else {
                // Distribute small corrections over the next frames instead of jumping on a sample.
                correction = (error / 160.0).coerceIn(-.15, .15)
            }
            generation = now.generation
            anchorNs = frame
            rate = speed()
        }
        if (now.duration > 0L) displayed = minOf(displayed, now.duration.toDouble())
        return displayed.toLong()
    }
}

@Composable
internal fun rememberPlaybackPosition(now: NowPlaying, model: EngineViewModel): State<Long> {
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
