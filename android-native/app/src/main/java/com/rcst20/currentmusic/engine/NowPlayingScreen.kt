package com.rcst20.currentmusic.engine

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NowPlayingScreen(
    now: NowPlaying,
    model: EngineViewModel,
    loggedIn: Boolean,
    qqAuthorized: Boolean,
    close: () -> Unit,
    login: () -> Unit,
    actions: (Track) -> Unit
) {
    val track = now.track ?: return
    var lyrics by rememberSaveable { mutableStateOf(false) }
    var queueOpen by remember { mutableStateOf(false) }
    var qualityOpen by remember { mutableStateOf(false) }
    val queue = remember(now.track, queueOpen) { model.playbackQueue() }
    val index = queue.indexOfFirst { it.provider == track.provider && it.id == track.id }
    val canShowLyrics = track.provider != Provider.BILIBILI

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 640.dp
        val short = !wide && (maxHeight < 600.dp || LocalDensity.current.fontScale > 1.3f)
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = close, modifier = Modifier.apiHelp(ApiTopic.PLAYBACK)) { Icon(painterResource(R.drawable.ic_back), "返回") }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("正在播放", style = MaterialTheme.typography.labelLarge)
                    Text(track.provider.label, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { actions(track) }, enabled = track.provider != Provider.BILIBILI, modifier = Modifier.apiHelp(ApiTopic.PLAYBACK)) {
                    Icon(painterResource(R.drawable.ic_more), "曲目操作")
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (wide) {
                    Row(Modifier.widthIn(max = 1040.dp).fillMaxSize().padding(horizontal = 28.dp),
                        horizontalArrangement = Arrangement.spacedBy(36.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            if (lyrics && canShowLyrics) LyricPage(track, now.position, model)
                            else PlayerCover(track)
                        }
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                            PlaybackDetails(now, model, index > 0, index >= 0 && index < queue.lastIndex,
                                loggedIn, qqAuthorized, login)
                            PlayerTools(lyrics && canShowLyrics, canShowLyrics, { lyrics = !lyrics },
                                { qualityOpen = true }, { queueOpen = true })
                        }
                    }
                } else if (short) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
                        Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                            if (lyrics && canShowLyrics) LyricPage(track, now.position, model)
                            else PlayerCover(track)
                        }
                        PlaybackDetails(now, model, index > 0, index >= 0 && index < queue.lastIndex,
                            loggedIn, qqAuthorized, login)
                        PlayerTools(lyrics && canShowLyrics, canShowLyrics, { lyrics = !lyrics },
                            { qualityOpen = true }, { queueOpen = true })
                    }
                } else {
                    Column(Modifier.widthIn(max = 540.dp).fillMaxSize().padding(horizontal = 24.dp)) {
                        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center) {
                            if (lyrics && canShowLyrics) LyricPage(track, now.position, model)
                            else PlayerCover(track)
                        }
                        PlaybackDetails(now, model, index > 0, index >= 0 && index < queue.lastIndex,
                            loggedIn, qqAuthorized, login)
                        PlayerTools(lyrics && canShowLyrics, canShowLyrics, { lyrics = !lyrics },
                            { qualityOpen = true }, { queueOpen = true })
                    }
                }
            }
        }
    }

    if (qualityOpen) ModalBottomSheet(onDismissRequest = { qualityOpen = false }) {
        Text("播放音质", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(24.dp))
        LazyColumn(Modifier.heightIn(max = 420.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(listOf("auto") + track.provider.tiers) { tier ->
                val available = tier != "vivid" && (tier != "dolby" || now.dolby)
                val selected = now.requested == tier
                val detail = when {
                    tier == "vivid" -> "当前设备暂不支持 AV3A"
                    tier == "dolby" && !now.dolby -> "当前输出设备不支持"
                    tier == "auto" -> "按音源与设备能力选择"
                    selected -> "已选择"
                    else -> ""
                }
                Surface(onClick = { qualityOpen = false; model.quality(tier) }, enabled = available,
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth().apiHelp(ApiTopic.QUALITY)) {
                    Row(Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        RadioButton(selected, onClick = null, enabled = available)
                        Column {
                            Text(qualityName(tier, track.provider), color = if (available) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant)
                            if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
    if (queueOpen) ModalBottomSheet(onDismissRequest = { queueOpen = false }) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("播放队列", style = MaterialTheme.typography.titleLarge)
            Text("${queue.size} 首", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(Modifier.heightIn(max = 440.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(queue, key = { it.provider to it.id }) { item ->
                val selected = item.provider == track.provider && item.id == track.id
                Surface(onClick = { model.chooseFrom(item, queue); queueOpen = false },
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth().apiHelp(ApiTopic.QUEUE)) {
                    Row(Modifier.padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Cover(item.artwork, 44.dp)
                        Column(Modifier.weight(1f)) {
                            Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (item.artist.isNotBlank()) Text(item.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (selected) Icon(painterResource(R.drawable.ic_music), "当前曲目",
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerCover(track: Track) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
        val size = minOf(maxWidth, maxHeight, 380.dp).coerceAtLeast(1.dp)
        Cover(track.artwork, size, Modifier.shadow(14.dp, RoundedCornerShape(22.dp),
            ambientColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
            spotColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)))
    }
}

@Composable
private fun PlaybackDetails(
    now: NowPlaying, model: EngineViewModel, previous: Boolean, next: Boolean,
    loggedIn: Boolean, qqAuthorized: Boolean, login: () -> Unit
) {
    val track = now.track ?: return
    var seeking by remember(track.provider, track.id) { mutableStateOf(false) }
    var position by remember(track.provider, track.id) { mutableFloatStateOf(0f) }
    Column(Modifier.fillMaxWidth()) {
        Text(track.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (track.artist.isNotBlank()) Text(track.artist, style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        val stream = now.stream
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                now.loading -> {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.5.dp)
                    Status(now.notice ?: "正在加载音源")
                }
                stream != null && now.ready -> {
                    Surface(shape = RoundedCornerShape(6.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        color = MaterialTheme.colorScheme.surface) {
                        Text(if (stream.tier == "dolby") "杜比全景声源" else qualityName(stream.tier, stream.source),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall)
                    }
                    Text(stream.source.label, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                now.notice != null -> Status(now.notice, error = stream == null)
            }
        }
        if (stream != null && now.ready && stream.sourceTitle.isNotBlank()) {
            Text(stream.sourceTitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val duration = now.duration.coerceAtLeast(1).toFloat()
        Slider(value = if (seeking) position.coerceIn(0f, duration) else now.position.toFloat().coerceIn(0f, duration),
            onValueChange = { seeking = true; position = it },
            onValueChangeFinished = { model.seek(position.toLong()); seeking = false },
            enabled = now.duration > 0 && stream != null, valueRange = 0f..duration,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).apiHelp(ApiTopic.QUEUE))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(playbackTime(if (seeking) position.toLong() else now.position),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(if (now.duration > 0) playbackTime(now.duration) else "—:—",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { model.move(-1) }, enabled = previous, modifier = Modifier.size(52.dp).apiHelp(ApiTopic.QUEUE)) {
                Icon(painterResource(R.drawable.ic_previous), "上一首", Modifier.size(30.dp))
            }
            FilledIconButton(onClick = {
                when {
                    !loggedIn -> login()
                    track.provider == Provider.QQ && !qqAuthorized -> model.openQq()
                    else -> model.toggle()
                }
            }, enabled = !now.loading, shape = CircleShape, modifier = Modifier.size(72.dp).apiHelp(ApiTopic.PLAYBACK)) {
                val (icon, label) = when {
                    !loggedIn -> R.drawable.ic_login to "登录播放"
                    track.provider == Provider.QQ && !qqAuthorized -> R.drawable.ic_qr to "连接 QQ"
                    now.playing -> R.drawable.ic_pause to "暂停"
                    else -> R.drawable.ic_play to "播放"
                }
                Icon(painterResource(icon), label, Modifier.size(30.dp))
            }
            IconButton(onClick = { model.move(1) }, enabled = next, modifier = Modifier.size(52.dp).apiHelp(ApiTopic.QUEUE)) {
                Icon(painterResource(R.drawable.ic_next), "下一首", Modifier.size(30.dp))
            }
        }
    }
}

@Composable
private fun PlayerTools(lyrics: Boolean, lyricsAvailable: Boolean, toggleLyrics: () -> Unit,
    quality: () -> Unit, queue: () -> Unit) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        TextButton(onClick = toggleLyrics, enabled = lyricsAvailable,
            colors = ButtonDefaults.textButtonColors(contentColor = if (lyrics) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant), modifier = Modifier.apiHelp(ApiTopic.LYRICS)) {
            ActionLabel(if (lyrics) R.drawable.ic_disc else R.drawable.ic_lyrics, if (lyrics) "封面" else "歌词")
        }
        TextButton(onClick = quality, modifier = Modifier.apiHelp(ApiTopic.QUALITY)) { ActionLabel(R.drawable.ic_quality, "音质") }
        TextButton(onClick = queue, modifier = Modifier.apiHelp(ApiTopic.QUEUE)) { ActionLabel(R.drawable.ic_library, "队列") }
    }
}

private fun playbackTime(position: Long): String {
    val seconds = position.coerceAtLeast(0) / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}
