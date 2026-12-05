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
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NowPlayingScreen(
    snapshot: NowPlaying,
    model: EngineViewModel,
    loggedIn: Boolean,
    qqAuthorized: Boolean,
    close: () -> Unit,
    login: () -> Unit,
    actions: (Track) -> Unit
) {
    val now = smoothPlayback(snapshot)
    val track = now.track ?: return
    val context = androidx.compose.ui.platform.LocalContext.current
    val appearance = remember(context) { PlayerAppearance(context) }
    var backgroundOpen by remember { mutableStateOf(false) }
    var lyrics by rememberSaveable { mutableStateOf(false) }
    var queueOpen by remember { mutableStateOf(false) }
    var qualityOpen by remember { mutableStateOf(false) }
    val queueState by model.queueState.collectAsStateWithLifecycle()
    var sleepOpen by remember { mutableStateOf(false) }
    val canShowLyrics = true

    BoxWithConstraints(Modifier.fillMaxSize()) {
        PlayerBackground(track, now.playing, appearance)
        val wide = maxWidth >= 640.dp
        val short = !wide && (maxHeight < 740.dp || LocalDensity.current.fontScale > 1.3f)
        val shortCoverHeight = if (maxHeight < 520.dp) 180.dp else 260.dp
        val padCoverHeight = if (maxHeight < 550.dp) 180.dp else minOf(300.dp, maxHeight * 0.42f)
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = close, modifier = Modifier.apiHelp(ApiTopic.PLAYBACK)) { Icon(painterResource(R.drawable.ic_back), "返回") }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("OpenCM · 正在播放", style = MaterialTheme.typography.labelLarge)
                        Text("${track.provider.label} · ${if (queueState.index >= 0) queueState.index + 1 else 0} / ${queueState.tracks.size}", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { actions(track) }, modifier = Modifier.apiHelp(ApiTopic.PLAYBACK)) {
                        Icon(painterResource(R.drawable.ic_more), "曲目操作")
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (wide) {
                    Row(Modifier.widthIn(max = 1200.dp).fillMaxSize().padding(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                            Box(Modifier.fillMaxWidth().height(padCoverHeight), contentAlignment = Alignment.Center) { PlayerCover(track) }
                            PlaybackDetails(now, model, queueState.canPrevious, queueState.canNext,
                                loggedIn, qqAuthorized, login, queueState, { actions(track) }, { qualityOpen = true })
                            PlayerTools(false, true, {}, { qualityOpen = true }, { queueOpen = true }, queueState,
                                { sleepOpen = true }, { backgroundOpen = true }, showLyrics = false)
                        }
                        GlassPanel(Modifier.weight(1f).fillMaxHeight().padding(bottom = 12.dp)) {
                            LyricPage(track, now.position, model)
                        }
                    }
                } else if (short) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
                        Box(Modifier.fillMaxWidth().height(shortCoverHeight), contentAlignment = Alignment.Center) {
                            if (lyrics && canShowLyrics) LyricPage(track, now.position, model)
                            else PlayerCover(track)
                        }
                        PlaybackDetails(now, model, queueState.canPrevious, queueState.canNext,
                            loggedIn, qqAuthorized, login, queueState, { actions(track) }, { qualityOpen = true })
                        PlayerTools(lyrics && canShowLyrics, canShowLyrics, { lyrics = !lyrics },
                            { qualityOpen = true }, { queueOpen = true }, queueState, { sleepOpen = true }, { backgroundOpen = true })
                    }
                } else {
                    Column(Modifier.widthIn(max = 540.dp).fillMaxSize().padding(horizontal = 24.dp)) {
                        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center) {
                            if (lyrics && canShowLyrics) LyricPage(track, now.position, model)
                            else PlayerCover(track)
                        }
                        PlaybackDetails(now, model, queueState.canPrevious, queueState.canNext,
                            loggedIn, qqAuthorized, login, queueState, { actions(track) }, { qualityOpen = true })
                        PlayerTools(lyrics && canShowLyrics, canShowLyrics, { lyrics = !lyrics },
                            { qualityOpen = true }, { queueOpen = true }, queueState, { sleepOpen = true }, { backgroundOpen = true })
                    }
                }
            }
        }
    }

    if (backgroundOpen) PlayerBackgroundSheet(appearance) { backgroundOpen = false }
    if (qualityOpen) GlassSheet(onDismissRequest = { qualityOpen = false }) {
        Text("播放音质", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
        Text("选择的档位将保存为当前账号默认音质。其他平台不支持该档位时使用自动。",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        LazyColumn(Modifier.heightIn(max = 420.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(listOf("auto") + track.provider.tiers) { tier ->
                val available = tier != "vivid" && (tier != "dolby" || now.dolby)
                val selected = now.requested == tier
                val detail = when {
                    tier == "vivid" -> "本版本暂不支持臻音解码"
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
    if (queueOpen) QueueSheet(queueState, model, sleep = { queueOpen = false; sleepOpen = true }) { queueOpen = false }
    if (sleepOpen) SleepSheet(queueState, model) { sleepOpen = false }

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
    loggedIn: Boolean, qqAuthorized: Boolean, login: () -> Unit,
    queue: QueueState, actions: () -> Unit, quality: () -> Unit
) {
    val track = now.track ?: return
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(track.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(track.artist.ifBlank { track.provider.label }, style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            FilledTonalIconButton(onClick = actions, modifier = Modifier.apiHelp(ApiTopic.FAVORITES)) {
                Icon(painterResource(R.drawable.ic_heart), "收藏与歌单")
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val stream = now.stream
            Surface(onClick = quality, shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.8f),
                modifier = Modifier.apiHelp(ApiTopic.QUALITY)) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(painterResource(R.drawable.ic_quality), null, Modifier.size(14.dp))
                    Text(if (stream != null && now.ready) {
                        if (stream.tier == "dolby") "杜比全景声源" else qualityName(stream.tier, stream.source)
                    } else qualityName(now.requested, track.provider), style = MaterialTheme.typography.labelSmall)
                }
            }
            Text(if (stream != null && now.ready) stream.source.label else track.provider.label,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        now.notice?.let { Text(it, style = MaterialTheme.typography.bodySmall,
            color = if (!now.loading && now.stream == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 4.dp)) }
        if (now.loading && now.notice == null) Text("正在准备播放…", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        now.stream?.takeIf { now.ready && it.sourceTitle.isNotBlank() }?.let {
            Text(it.sourceTitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        queue.notice?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        PlaybackSeekBar(now, model)
        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically) {
            PlayModeButton(queue, model)
            IconButton(onClick = { model.move(-1) }, enabled = previous, modifier = Modifier.size(48.dp).apiHelp(ApiTopic.QUEUE)) {
                Icon(painterResource(R.drawable.ic_previous), "上一首", Modifier.size(30.dp))
            }
            PlaybackToggle(now, model, loggedIn, qqAuthorized, login, 76.dp)
            IconButton(onClick = { model.move(1) }, enabled = next, modifier = Modifier.size(48.dp).apiHelp(ApiTopic.QUEUE)) {
                Icon(painterResource(R.drawable.ic_next), "下一首", Modifier.size(30.dp))
            }
            IconButton(onClick = actions, modifier = Modifier.apiHelp(ApiTopic.PLAYBACK)) {
                Icon(painterResource(R.drawable.ic_more), "曲目操作")
            }
        }
    }
}

@Composable
private fun PlayerTools(lyrics: Boolean, lyricsAvailable: Boolean, toggleLyrics: () -> Unit,
    quality: () -> Unit, queue: () -> Unit, state: QueueState, sleep: () -> Unit, background: () -> Unit, showLyrics: Boolean = true) {
    GlassPanel(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            if (showLyrics) PlayerTool(if (lyrics) R.drawable.ic_disc else R.drawable.ic_lyrics, if (lyrics) "封面" else "歌词",
                ApiTopic.LYRICS, toggleLyrics, lyricsAvailable)
            PlayerTool(R.drawable.ic_disc, "背景", ApiTopic.PLAYER_BACKGROUND, background)
            PlayerTool(R.drawable.ic_quality, "音质", ApiTopic.QUALITY, quality)
            PlayerTool(R.drawable.ic_library, "队列 ${state.tracks.size}", ApiTopic.QUEUE, queue)
            PlayerTool(R.drawable.ic_clock, if (state.sleepRemainingMs > 0 || state.sleepWaiting) state.sleepLabel else "定时",
                ApiTopic.SLEEP, sleep)
        }
    }
}

@Composable
private fun RowScope.PlayerTool(icon: Int, label: String, topic: ApiTopic, click: () -> Unit, enabled: Boolean = true) {
    Column(Modifier.weight(1f).padding(horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(onClick = click, enabled = enabled, modifier = Modifier.apiHelp(topic)) {
            Icon(painterResource(icon), label, tint = if (enabled) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
