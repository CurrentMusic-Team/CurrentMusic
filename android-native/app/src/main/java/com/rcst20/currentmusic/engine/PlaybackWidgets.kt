package com.rcst20.currentmusic.engine

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
        }, shape = CircleShape, modifier = Modifier.size(size - 6.dp).apiHelp(ApiTopic.PLAYBACK)) {
            Icon(painterResource(icon), description, Modifier.size(if (size > 60.dp) 32.dp else 22.dp))
        }
        if (now.loading) CircularProgressIndicator(Modifier.size(size), strokeWidth = 2.dp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaybackSeekBar(now: NowPlaying, model: EngineViewModel, compact: Boolean = false) {
    val chorus by model.chorus.collectAsStateWithLifecycle()
    val segments = if (now.stream?.source == Provider.NETEASE && now.stream.tier !in listOf("matched", "legacy")) chorus.within(now.duration) else emptyList()
    var seeking by remember(now.generation, now.track?.key) { mutableStateOf(false) }
    var position by remember(now.generation, now.track?.key) { mutableFloatStateOf(0f) }
    val duration = now.duration.coerceAtLeast(1).toFloat()
    val shown = if (seeking) position.coerceIn(0f, duration) else now.position.toFloat().coerceIn(0f, duration)
    val label: @Composable (Long) -> Unit = { value ->
        Text(playbackTime(value), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
    val slider: @Composable (Modifier) -> Unit = { modifier ->
        val colors = MaterialTheme.colorScheme
        Slider(value = shown, onValueChange = { seeking = true; position = it },
            onValueChangeFinished = {
                if (seeking && model.now.value.generation == now.generation && model.now.value.track?.key == now.track?.key && model.now.value.duration > 0)
                    model.seek(position.toLong())
                seeking = false
            }, enabled = now.duration > 0 && now.stream != null && now.connected,
            valueRange = 0f..duration, track = {
                Canvas(Modifier.fillMaxWidth().height(if (compact) 5.dp else 9.dp)) {
                    val round = CornerRadius(size.height / 2)
                    drawRoundRect(colors.surfaceContainerHighest, cornerRadius = round)
                    val buffered = (now.buffered.toFloat() / duration).coerceIn(0f, 1f)
                    drawRoundRect(colors.primary.copy(alpha = 0.18f), size = Size(size.width * buffered, size.height), cornerRadius = round)
                    drawRoundRect(colors.primary, size = Size(size.width * (shown / duration).coerceIn(0f, 1f), size.height), cornerRadius = round)
                    segments.forEach { segment ->
                        val left = size.width * segment.start / duration
                        val right = size.width * segment.end / duration
                        drawRoundRect(Color(0xFFD7A235), Offset(left, 0f), Size(right - left, size.height), round)
                        val played = minOf(right, size.width * shown / duration)
                        if (played > left) drawRoundRect(Color(0xFFFFD879), Offset(left, 0f), Size(played - left, size.height), round)
                    }
                }
            }, modifier = modifier.semantics {
                contentDescription = if (segments.isEmpty()) "播放进度" else "播放进度，副歌 " +
                    segments.joinToString("、") { "${playbackTime(it.start)}至${playbackTime(it.end)}" }
            }.apiHelp(ApiTopic.CHORUS))
    }
    if (compact) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        label(shown.toLong())
        slider(Modifier.weight(1f))
        if (now.duration > 0) label(now.duration) else Text("—:—", style = MaterialTheme.typography.labelSmall)
    } else Column {
        slider(Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            label(shown.toLong())
            if (now.duration > 0) label(now.duration) else Text("—:—", style = MaterialTheme.typography.labelSmall)
        }
        val nextChorus = segments.firstOrNull { it.end > shown } ?: segments.firstOrNull()
        if (nextChorus != null) TextButton(onClick = {
            if (model.now.value.generation == now.generation && model.now.value.duration > 0) model.seek(nextChorus.start)
        }, modifier = Modifier.apiHelp(ApiTopic.CHORUS)) { ActionLabel(R.drawable.ic_play, "播放副歌 · ${playbackTime(nextChorus.start)}") }
    }
}

@Composable
internal fun MiniPlayer(snapshot: NowPlaying, model: EngineViewModel, open: () -> Unit, login: () -> Unit,
    qqAuthorized: Boolean, loggedIn: Boolean, withNavigation: Boolean) {
    val now = smoothPlayback(snapshot)
    val track = now.track ?: return
    val queue by model.queueState.collectAsStateWithLifecycle()
    var queueOpen by remember { mutableStateOf(false) }
    var sleepOpen by remember { mutableStateOf(false) }
    val dockInsets = if (withNavigation) Modifier else Modifier.navigationBarsPadding()
    GlassPanel(Modifier.then(dockInsets).widthIn(max = 640.dp).fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 4.dp), artwork = track.artwork) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val roomy = maxWidth >= 460.dp && LocalDensity.current.fontScale <= 1.2f
            Column(Modifier.padding(start = 10.dp, end = 6.dp, top = 8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).helpClickable(ApiTopic.PLAYBACK, onClick = open).padding(end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Cover(track.artwork, 44.dp)
                        Column(Modifier.weight(1f)) {
                            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleSmall)
                            val status = when {
                                now.loading -> now.notice ?: "正在准备播放"
                                now.notice != null -> now.notice
                                now.stream != null && now.ready -> listOf(track.artist,
                                    qualityName(now.stream.tier, now.stream.source)).filter(String::isNotBlank).joinToString(" · ")
                                else -> track.artist.ifBlank { track.provider.label }
                            }
                            Text(status, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (!now.loading && now.notice != null && now.stream == null)
                                    MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (roomy) IconButton(onClick = { model.move(-1) }, enabled = queue.canPrevious,
                        modifier = Modifier.apiHelp(ApiTopic.QUEUE)) { Icon(painterResource(R.drawable.ic_previous), "上一首") }
                    PlaybackToggle(now, model, loggedIn, qqAuthorized, login, 48.dp)
                    IconButton(onClick = { model.move(1) }, enabled = queue.canNext,
                        modifier = Modifier.apiHelp(ApiTopic.QUEUE)) { Icon(painterResource(R.drawable.ic_next), "下一首") }
                    IconButton(onClick = { queueOpen = true }, modifier = Modifier.apiHelp(ApiTopic.QUEUE)) {
                        Icon(painterResource(R.drawable.ic_library), "播放队列，${queue.tracks.size} 首")
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (!roomy) IconButton(onClick = { model.move(-1) }, enabled = queue.canPrevious,
                        modifier = Modifier.apiHelp(ApiTopic.QUEUE)) { Icon(painterResource(R.drawable.ic_previous), "上一首") }
                    Box(Modifier.weight(1f).padding(end = 8.dp)) { PlaybackSeekBar(now, model, compact = true) }
                    if (roomy) PlayModeButton(queue, model)
                }
            }
        }
    }
    if (queueOpen) QueueSheet(queue, model, sleep = { queueOpen = false; sleepOpen = true }) { queueOpen = false }
    if (sleepOpen) SleepSheet(queue, model) { sleepOpen = false }
}
