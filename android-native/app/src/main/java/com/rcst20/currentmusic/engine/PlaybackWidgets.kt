package com.rcst20.currentmusic.engine

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

internal fun playbackTime(position: Long): String {
    val total = position.coerceAtLeast(0) / 1000
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
    else "$minutes:${seconds.toString().padStart(2, '0')}"
}

/** Both players use the same authorization and pending-play semantics. */
@Composable
internal fun PlaybackToggle(
    now: NowPlaying,
    model: EngineViewModel,
    loggedIn: Boolean,
    qqAuthorized: Boolean,
    login: () -> Unit,
    size: Dp = 56.dp,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    indicatorColor: Color = containerColor
) {
    val track = now.track ?: return
    val pending = now.loading && now.wantsPlay
    val active = now.playing || now.wantsPlay
    val (icon, description) = when {
        !loggedIn -> R.drawable.ic_login to "登录播放"
        track.provider == Provider.QQ && !qqAuthorized -> R.drawable.ic_qr to "连接 QQ 音乐"
        active -> R.drawable.ic_pause to if (pending) "正在加载，点击暂停" else "暂停"
        now.stream == null && now.notice != null && now.noticeError -> R.drawable.ic_play to "重试播放"
        else -> R.drawable.ic_play to "播放"
    }
    val pressInteraction = remember { MutableInteractionSource() }
    val pressed by pressInteraction.collectIsPressedAsState()
    val buttonScale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "play-press"
    )
    Box(Modifier.size(size).scale(buttonScale), contentAlignment = Alignment.Center) {
        FilledIconButton(
            onClick = {
                when {
                    !loggedIn -> login()
                    track.provider == Provider.QQ && !qqAuthorized -> model.openQq()
                    else -> model.toggle()
                }
            },
            interactionSource = pressInteraction,
            shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = containerColor,
                contentColor = contentColor
            ),
            modifier = Modifier.size((size - 6.dp).coerceAtLeast(40.dp)).apiHelp(ApiTopic.PLAYBACK)
        ) {
            AnimatedContent(targetState = icon, transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "playPauseIcon") { iconResource ->
                Icon(
                    painterResource(iconResource),
                    description,
                    Modifier.size(if (size >= 60.dp) 30.dp else if (size >= 48.dp) 22.dp else 19.dp)
                )
            }
        }
        if (now.loading && now.wantsPlay) {
            CircularProgressIndicator(
                Modifier.size(size).clearAndSetSemantics {},
                color = indicatorColor,
                strokeWidth = 2.dp
            )
        }
    }
}

@Composable
internal fun PlaybackWaveformBar(
    spectrum: FloatArray,
    playing: Boolean,
    immersive: Boolean,
    modifier: Modifier = Modifier
) {
    val fg = LocalContentColor.current
    val colors = MaterialTheme.colorScheme
    val barColor = if (immersive) fg else colors.primary
    val count = 24
    val animated = List(count) { idx ->
        val src = if (idx < 12) 11 - idx else idx - 12
        val target = if (playing) (0.12f + spectrum.getOrElse(src) { 0f } * 0.88f) else 0.10f
        animateFloatAsState(
            targetValue = target.coerceIn(0.08f, 1f),
            animationSpec = spring(stiffness = Spring.StiffnessMedium),
            label = "wave-$idx"
        ).value
    }
    Canvas(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .height(22.dp)
    ) {
        val gap = 3.dp.toPx()
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
        val centerY = size.height / 2f
        val minH = 3.dp.toPx()
        val maxH = size.height
        for (i in 0 until count) {
            val level = animated[i]
            val barH = minH + (maxH - minH) * level
            val x = i * (barWidth + gap)
            val top = centerY - barH / 2f
            val alpha = if (playing) (0.28f + 0.56f * level) else 0.16f
            drawRoundRect(
                color = barColor.copy(alpha = alpha),
                topLeft = Offset(x, top),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
internal fun PlaybackSeekBar(
    now: NowPlaying,
    clock: State<Long>,
    model: EngineViewModel,
    compact: Boolean = false,
    immersive: Boolean = false
) {
    val chorus by model.chorus.collectAsStateWithLifecycle()
    val stream = now.stream
    val durationMs = now.knownDuration()
    val segments = remember(chorus, durationMs, stream?.source, stream?.tier) {
        if (durationMs > 0 && stream?.source == Provider.NETEASE && stream.tier != "matched" && stream.tier != "legacy")
            chorus.within(durationMs) else emptyList()
    }
    val enabled = durationMs > 0 && stream != null && now.connected
    val description = remember(segments) {
        if (segments.isEmpty()) "播放进度" else "播放进度，副歌 " +
            segments.joinToString("、") { "${playbackTime(it.start)}至${playbackTime(it.end)}" }
    }
    key(now.generation, now.track?.key, enabled, durationMs) {
        var preview by remember { mutableStateOf<Float?>(null) }
        var dragging by remember { mutableStateOf(false) }
        var widthPx by remember { mutableFloatStateOf(0f) }
        val range = if (durationMs > 0) durationMs.toFloat() else 1f
        val shown = (preview ?: clock.value.toFloat()).coerceIn(0f, range)
        val displayPosition = if (durationMs > 0) shown.toLong() else clock.value
        val remainingMs = (durationMs - displayPosition).coerceAtLeast(0L)
        val progress = if (durationMs > 0) (shown / durationMs).coerceIn(0f, 1f) else 0f
        val stateText = if (durationMs > 0) "已播放 ${playbackTime(displayPosition)}，剩余 ${playbackTime(remainingMs)}"
        else "已播放 ${playbackTime(displayPosition)}，时长未知"
        val timeStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontFeatureSettings = "tnum")
        val colors = MaterialTheme.colorScheme
        val fg = LocalContentColor.current
        val labelColor = if (immersive) fg.copy(alpha = 0.65f) else colors.onSurfaceVariant
        val trackBg = if (immersive) fg.copy(alpha = 0.16f) else colors.onSurface.copy(alpha = 0.14f)
        val trackBuffered = if (immersive) fg.copy(alpha = 0.36f) else colors.primary.copy(alpha = 0.25f)
        val trackActive = if (immersive) fg.copy(alpha = 0.94f) else colors.primary
        val barHeight by animateDpAsState(
            targetValue = if (dragging) 8.dp else if (compact) 4.dp else 5.dp,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "seekbar-height"
        )
        fun seekCurrent(target: Long) {
            val current = model.now.value
            if (enabled && current.connected && current.generation == now.generation &&
                current.track?.key == now.track?.key && current.knownDuration() > 0) model.seek(target)
        }
        fun xToMs(x: Float): Float = if (widthPx <= 1f) 0f else ((x / widthPx).coerceIn(0f, 1f)) * range

        val trackCanvas: @Composable (Modifier) -> Unit = { trackModifier ->
            Box(
                trackModifier
                    .height(34.dp)
                    .onSizeChanged { widthPx = it.width.toFloat() }
                    .pointerInput(enabled, durationMs) {
                        if (!enabled) return@pointerInput
                        detectTapGestures { offset ->
                            seekCurrent(xToMs(offset.x).toLong())
                        }
                    }
                    .pointerInput(enabled, durationMs) {
                        if (!enabled) return@pointerInput
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                dragging = true
                                preview = xToMs(offset.x)
                            },
                            onDragCancel = {
                                dragging = false
                                preview = null
                            },
                            onDragEnd = {
                                preview?.let { seekCurrent(it.toLong()) }
                                dragging = false
                                preview = null
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                preview = xToMs(change.position.x)
                            }
                        )
                    }
                    .semantics {
                        contentDescription = description
                        stateDescription = stateText
                        if (durationMs > 0) {
                            progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
                            setProgress { fraction ->
                                if (!enabled) false else {
                                    seekCurrent((fraction.coerceIn(0f, 1f) * durationMs).toLong())
                                    true
                                }
                            }
                        }
                    }
                    .apiHelp(ApiTopic.CHORUS),
                contentAlignment = Alignment.CenterStart
            ) {
                Canvas(Modifier.fillMaxWidth().height(barHeight)) {
                    val round = CornerRadius(size.height / 2f)
                    drawRoundRect(trackBg, cornerRadius = round)
                    val buffered = if (durationMs > 0) (now.buffered.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                    drawRoundRect(trackBuffered, size = Size(size.width * buffered, size.height), cornerRadius = round)
                    val playedWidth = size.width * progress
                    if (playedWidth > 0f) {
                        drawRoundRect(trackActive, size = Size(playedWidth, size.height), cornerRadius = round)
                    }
                    for (segment in segments) {
                        val left = size.width * segment.start.toFloat() / durationMs.toFloat()
                        val right = size.width * segment.end.toFloat() / durationMs.toFloat()
                        if (right > left) {
                            drawRoundRect(Color(0xFFFFD166).copy(alpha = 0.48f), Offset(left, 0f), Size(right - left, size.height), round)
                            val playedEnd = minOf(right, playedWidth)
                            if (playedEnd > left) {
                                drawRoundRect(Color(0xFFFFD166), Offset(left, 0f), Size(playedEnd - left, size.height), round)
                            }
                        }
                    }
                    if (dragging && enabled) {
                        drawCircle(trackActive.copy(alpha = 0.28f), radius = size.height * 1.15f, center = Offset(playedWidth, size.height / 2f))
                        drawCircle(fg, radius = size.height * 0.68f, center = Offset(playedWidth, size.height / 2f))
                    }
                }
            }
        }

        if (compact) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(playbackTime(displayPosition), style = timeStyle, color = labelColor, maxLines = 1)
                trackCanvas(Modifier.weight(1f))
                Text(if (durationMs > 0) "−${playbackTime(remainingMs)}" else "—:—", style = timeStyle, color = labelColor, maxLines = 1)
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                trackCanvas(Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().offset(y = (-4).dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(playbackTime(displayPosition), style = timeStyle, color = labelColor, maxLines = 1)
                    Spacer(Modifier.weight(1f))
                    if (dragging && durationMs > 0) {
                        Surface(
                            shape = CircleShape,
                            color = fg.copy(alpha = if (immersive) 0.16f else 0.10f)
                        ) {
                            Text(
                                "${playbackTime(displayPosition)} / ${playbackTime(durationMs)}",
                                style = timeStyle.copy(fontWeight = FontWeight.SemiBold),
                                color = fg,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                maxLines = 1
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
                    Text(
                        if (durationMs > 0) "−${playbackTime(remainingMs)}" else "—:—",
                        style = timeStyle,
                        color = labelColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/** Compact single-line 60dp floating liquid-glass MiniPlayer capsule with swipe-to-skip & hairline progress. */
@Composable
internal fun MiniPlayer(
    now: NowPlaying, model: EngineViewModel, open: () -> Unit, login: () -> Unit,
    qqAuthorized: Boolean, loggedIn: Boolean, withNavigation: Boolean
) {
    val clock = rememberPlaybackPosition(now)
    val track = now.track ?: return
    val queue by model.queueState.collectAsStateWithLifecycle()
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    var sleepOpen by rememberSaveable { mutableStateOf(false) }
    val dockInsets = if (withNavigation) Modifier else Modifier.navigationBarsPadding()
    val durationMs = now.knownDuration()
    val progress = if (durationMs > 0) (clock.value.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    var dragAccumulator by remember(track.key) { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .then(dockInsets)
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = if (withNavigation) 2.dp else 10.dp),
        contentAlignment = Alignment.Center
    ) {
        LiquidGlassCapsule(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .pointerInput(track.key, queue.canNext, queue.canPrevious) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccumulator = 0f },
                        onHorizontalDrag = { _, dragAmount -> dragAccumulator += dragAmount },
                        onDragEnd = {
                            if (dragAccumulator < -72f && queue.canNext) model.move(1, start = now.playing || now.loading)
                            else if (dragAccumulator > 72f && (queue.canPrevious || now.position > 4_000)) {
                                model.move(-1, start = now.playing || now.loading)
                            }
                            dragAccumulator = 0f
                        }
                    )
                },
            shape = RoundedCornerShape(22.dp)
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val wide = maxWidth >= 600.dp && LocalDensity.current.fontScale <= 1.35f
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        MiniInfo(now, queue, track, Modifier.weight(1f), open)
                        if (wide) {
                            Box(Modifier.weight(1f)) { PlaybackSeekBar(now, clock, model, compact = true) }
                            PreviousButton(now, queue, model, 20.dp)
                            PlaybackToggle(now, model, loggedIn, qqAuthorized, login, 44.dp)
                            NextButton(now, queue, model, 20.dp)
                            QueueButton(queue) { queueOpen = true }
                            PlayModeButton(queue, model)
                        } else {
                            PlaybackToggle(now, model, loggedIn, qqAuthorized, login, 44.dp)
                            NextButton(now, queue, model, 20.dp)
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                    ) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progress)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }
        }
    }
    if (queueOpen) QueueSheet(queue, model, sleep = { queueOpen = false; sleepOpen = true }) { queueOpen = false }
    if (sleepOpen) SleepSheet(queue, model) { sleepOpen = false }
}

@Composable
private fun MiniInfo(now: NowPlaying, queue: QueueState, track: Track, modifier: Modifier, open: () -> Unit) {
    val notice = now.notice?.takeIf(String::isNotBlank) ?: queue.notice?.takeIf(String::isNotBlank)
    val error = if (now.notice?.isNotBlank() == true) now.noticeError else queue.noticeError
    Row(
        modifier.heightIn(min = 48.dp).helpClickable(ApiTopic.PLAYBACK, onClickLabel = "展开播放器", onClick = open),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Cover(track.artwork, 42.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                track.title,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            val status = notice ?: when {
                now.loading -> "正在准备播放"
                now.ready && now.stream != null -> listOf(track.artist, qualityName(now.stream.tier, now.stream.source))
                    .filter(String::isNotBlank).joinToString(" · ")
                else -> track.artist.ifBlank { track.provider.label }
            }
            Text(
                status,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { if (notice != null) liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

@Composable
internal fun PreviousButton(now: NowPlaying, queue: QueueState, model: EngineViewModel, iconSize: Dp = 24.dp) {
    val enabled = queue.canPrevious || (now.track != null && now.position > 4_000)
    val fg = LocalContentColor.current
    IconButton(
        onClick = { model.move(-1, start = now.playing || now.loading) },
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = fg,
            disabledContentColor = fg.copy(alpha = 0.32f)
        ),
        modifier = Modifier.apiHelp(ApiTopic.QUEUE)
    ) {
        Icon(painterResource(R.drawable.ic_previous), "上一首", Modifier.size(iconSize))
    }
}

@Composable
internal fun NextButton(now: NowPlaying, queue: QueueState, model: EngineViewModel, iconSize: Dp = 24.dp) {
    val fg = LocalContentColor.current
    IconButton(
        onClick = { model.move(1, start = now.playing || now.loading) },
        enabled = queue.canNext,
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = fg,
            disabledContentColor = fg.copy(alpha = 0.32f)
        ),
        modifier = Modifier.apiHelp(ApiTopic.QUEUE)
    ) {
        Icon(painterResource(R.drawable.ic_next), "下一首", Modifier.size(iconSize))
    }
}

@Composable
internal fun QueueButton(queue: QueueState, open: () -> Unit) {
    val fg = LocalContentColor.current
    IconButton(
        onClick = open,
        colors = IconButtonDefaults.iconButtonColors(contentColor = fg),
        modifier = Modifier.apiHelp(ApiTopic.QUEUE)
    ) {
        Icon(painterResource(R.drawable.ic_queue), "播放队列，共 ${queue.tracks.size} 首")
    }
}
