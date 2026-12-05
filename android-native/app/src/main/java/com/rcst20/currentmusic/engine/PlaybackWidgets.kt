package com.rcst20.currentmusic.engine

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

internal fun playbackTime(position: Long): String {
    val seconds = position.coerceAtLeast(0) / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

/** Both players use the same authorization and pending-play semantics. */
@Composable
internal fun PlaybackToggle(now: NowPlaying, model: EngineViewModel, loggedIn: Boolean,
    qqAuthorized: Boolean, login: () -> Unit, size: Dp = 56.dp) {
    val track = now.track ?: return
    val pending = now.loading && now.wantsPlay
    val (icon, description) = when {
        !loggedIn -> R.drawable.ic_login to "登录播放"
        track.provider == Provider.QQ && !qqAuthorized -> R.drawable.ic_qr to "连接 QQ 音乐"
        now.playing || pending -> R.drawable.ic_pause to if (pending) "正在加载，点击暂停" else "暂停"
        now.stream == null && now.notice != null -> R.drawable.ic_play to "重试播放"
        else -> R.drawable.ic_play to "播放"
    }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        FilledIconButton(onClick = {
            when {
                !loggedIn -> login()
                track.provider == Provider.QQ && !qqAuthorized -> model.openQq()
                else -> model.toggle()
            }
        }, shape = CircleShape, modifier = Modifier.size((size - 6.dp).coerceAtLeast(48.dp)).apiHelp(ApiTopic.PLAYBACK)) {
            Icon(painterResource(icon), description, Modifier.size(if (size >= 60.dp) 32.dp else 22.dp))
        }
        if (now.loading) CircularProgressIndicator(Modifier.size(size), strokeWidth = 2.dp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaybackSeekBar(now: NowPlaying, clock: State<Long>, model: EngineViewModel, compact: Boolean = false) {
    val chorus by model.chorus.collectAsStateWithLifecycle()
    val stream = now.stream
    val segments = remember(chorus, now.duration, stream?.source, stream?.tier) {
        if (stream?.source == Provider.NETEASE && stream.tier != "matched" && stream.tier != "legacy")
            chorus.within(now.duration) else emptyList()
    }
    val enabled = now.duration > 0 && stream != null && now.connected
    val description = remember(segments) {
        if (segments.isEmpty()) "播放进度" else "播放进度，副歌 " +
            segments.joinToString("、") { "${playbackTime(it.start)}至${playbackTime(it.end)}" }
    }
    key(now.generation, now.track?.key, enabled) {
        var preview by remember { mutableStateOf<Float?>(null) }
        val duration = now.duration.coerceAtLeast(1).toFloat()
        val shown = (preview ?: clock.value.toFloat()).coerceIn(0f, duration)
        val input = remember { MutableInteractionSource() }
        LaunchedEffect(input) {
            input.interactions.collect { if (it is DragInteraction.Cancel) preview = null }
        }
        val timeStyle = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
        val colors = MaterialTheme.colorScheme
        fun seekCurrent(target: Long) {
            val current = model.now.value
            if (enabled && current.connected && current.generation == now.generation &&
                current.track?.key == now.track?.key && current.duration > 0) model.seek(target)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(playbackTime(shown.toLong()), style = timeStyle, color = colors.onSurfaceVariant, maxLines = 1)
            Slider(value = shown, onValueChange = { preview = it }, interactionSource = input, enabled = enabled,
                onValueChangeFinished = { preview?.let { seekCurrent(it.toLong()) }; preview = null },
                valueRange = 0f..duration, track = {
                    Canvas(Modifier.fillMaxWidth().height(if (compact) 4.dp else 7.dp)) {
                        val round = CornerRadius(size.height / 2)
                        drawRoundRect(colors.surfaceContainerHighest, cornerRadius = round)
                        val buffered = (now.buffered.toFloat() / duration).coerceIn(0f, 1f)
                        drawRoundRect(colors.primary.copy(alpha = 0.22f), size = Size(size.width * buffered, size.height), cornerRadius = round)
                        val playedWidth = size.width * (shown / duration)
                        drawRoundRect(colors.primary, size = Size(playedWidth, size.height), cornerRadius = round)
                        for (segment in segments) {
                            val left = size.width * segment.start / duration
                            val right = size.width * segment.end / duration
                            drawRoundRect(Color(0xFFD7A235), Offset(left, 0f), Size(right - left, size.height), round)
                            val playedEnd = minOf(right, playedWidth)
                            if (playedEnd > left) drawRoundRect(Color(0xFFFFD879), Offset(left, 0f), Size(playedEnd - left, size.height), round)
                        }
                    }
                }, modifier = Modifier.weight(1f).semantics { contentDescription = description }.apiHelp(ApiTopic.CHORUS))
            Text(if (now.duration > 0) playbackTime(now.duration) else "—:—", style = timeStyle, color = colors.onSurfaceVariant, maxLines = 1)
            if (!compact && segments.isNotEmpty()) {
                val next = segments.firstOrNull { it.end > shown } ?: segments.first()
                IconButton(onClick = { seekCurrent(next.start) }, enabled = enabled, modifier = Modifier.apiHelp(ApiTopic.CHORUS)) {
                    Icon(painterResource(R.drawable.ic_chorus), "播放副歌，从 ${playbackTime(next.start)} 开始")
                }
            }
        }
    }
}

@Composable
internal fun MiniPlayer(now: NowPlaying, model: EngineViewModel, open: () -> Unit, login: () -> Unit,
    qqAuthorized: Boolean, loggedIn: Boolean, withNavigation: Boolean) {
    val clock = rememberPlaybackPosition(now)
    val track = now.track ?: return
    val queue by model.queueState.collectAsStateWithLifecycle()
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    var sleepOpen by rememberSaveable { mutableStateOf(false) }
    val dockInsets = if (withNavigation) Modifier else Modifier.navigationBarsPadding()
    GlassPanel(Modifier.then(dockInsets).widthIn(max = 840.dp).fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 4.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            val inline = maxWidth >= 640.dp && LocalDensity.current.fontScale <= 1.35f
            val previousOnTop = inline || maxWidth >= 360.dp
            Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).heightIn(min = 54.dp).helpClickable(ApiTopic.PLAYBACK, onClick = open),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Cover(track.artwork, 40.dp)
                        Column(Modifier.weight(1f)) {
                            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                            val status = now.notice ?: when {
                                now.loading -> "正在准备播放"
                                now.ready && now.stream != null -> listOf(track.artist, qualityName(now.stream.tier, now.stream.source))
                                    .filter(String::isNotBlank).joinToString(" · ")
                                else -> track.artist.ifBlank { track.provider.label }
                            }
                            Text(status, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                                color = if (!now.loading && now.stream == null && now.notice != null) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (inline) Box(Modifier.weight(1f)) { PlaybackSeekBar(now, clock, model, compact = true) }
                    if (previousOnTop) PreviousButton(queue, model)
                    PlaybackToggle(now, model, loggedIn, qqAuthorized, login, 48.dp)
                    IconButton(onClick = { model.move(1) }, enabled = queue.canNext, modifier = Modifier.apiHelp(ApiTopic.QUEUE)) {
                        Icon(painterResource(R.drawable.ic_next), "下一首")
                    }
                    IconButton(onClick = { queueOpen = true }, modifier = Modifier.apiHelp(ApiTopic.QUEUE)) {
                        Icon(painterResource(R.drawable.ic_library), "播放队列，共 ${queue.tracks.size} 首")
                    }
                    if (inline) PlayModeButton(queue, model)
                }
                if (!inline) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (!previousOnTop) PreviousButton(queue, model)
                    Box(Modifier.weight(1f)) { PlaybackSeekBar(now, clock, model, compact = true) }
                    if (previousOnTop) PlayModeButton(queue, model)
                }
            }
        }
    }
    if (queueOpen) QueueSheet(queue, model, sleep = { queueOpen = false; sleepOpen = true }) { queueOpen = false }
    if (sleepOpen) SleepSheet(queue, model) { sleepOpen = false }
}

@Composable
private fun PreviousButton(queue: QueueState, model: EngineViewModel) {
    IconButton(onClick = { model.move(-1) }, enabled = queue.canPrevious, modifier = Modifier.apiHelp(ApiTopic.QUEUE)) {
        Icon(painterResource(R.drawable.ic_previous), "上一首")
    }
}
