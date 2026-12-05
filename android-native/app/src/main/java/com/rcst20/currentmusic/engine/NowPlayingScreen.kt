package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private enum class PlayerSheet { OPTIONS, QUALITY, QUEUE, SLEEP, BACKGROUND }

@Composable
internal fun NowPlayingScreen(
    snapshot: NowPlaying, model: EngineViewModel, loggedIn: Boolean, qqAuthorized: Boolean,
    close: () -> Unit, login: () -> Unit, actions: (Track) -> Unit
) {
    val track = snapshot.track ?: return
    val context = LocalContext.current
    val appearance = remember(context) { PlayerAppearance(context) }
    val position = rememberPlaybackPosition(snapshot)
    val queue by model.queueState.collectAsStateWithLifecycle()
    var lyrics by rememberSaveable { mutableStateOf(false) }
    var sheet by rememberSaveable { mutableStateOf<PlayerSheet?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        PlayerBackground(track, snapshot.playing, appearance)
        val split = maxWidth >= 600.dp
        val lyricRequest = remember(track.key) { PlayerLyricRequest(context, track) }
        var lyricsOpened by remember(track.key) { mutableStateOf(false) }
        val showLyrics = split || lyrics
        if (showLyrics && !lyricsOpened) SideEffect { lyricsOpened = true }
        val document = if (showLyrics || lyricsOpened) {
            Load(lyricRequest to lyricRequest.query, lyricRequest.revision) {
                val parts = lyricRequest.query.split('\n', limit = 2)
                model.lyrics(track, parts.first(), parts.getOrElse(1) { "" })
            }
        } else Loaded<LyricDocument>()
        val margin = when {
            maxWidth >= 900.dp -> 32.dp
            maxWidth >= 680.dp -> 24.dp
            maxWidth >= 360.dp -> 16.dp
            else -> 8.dp
        }
        // Give split-screen and accessibility magnification a scrollable, bounded viewport.
        val minimumHeight = 220.dp + 96.dp * LocalDensity.current.fontScale
        val viewport = if (maxHeight < minimumHeight) Modifier.verticalScroll(rememberScrollState()).height(minimumHeight)
            else Modifier.fillMaxHeight()
        Column(Modifier.align(Alignment.TopCenter).widthIn(max = 1240.dp).fillMaxWidth().then(viewport)
            .padding(horizontal = margin)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = close, modifier = Modifier.apiHelp(ApiTopic.PLAYBACK)) {
                    Icon(painterResource(R.drawable.ic_back), "收起播放器")
                }
                val lyricHeader = !split && lyrics
                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(if (lyricHeader) track.title else "正在播放", style = MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val subtitle = if (lyricHeader) track.artist.ifBlank { track.provider.label }
                        else listOfNotNull(track.provider.label, queue.index.takeIf { it in queue.tracks.indices }
                            ?.let { "${it + 1} / ${queue.tracks.size}" }).joinToString(" · ")
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!split) TextButton(onClick = { lyrics = !lyrics }, modifier = Modifier.apiHelp(ApiTopic.LYRICS)) {
                    ActionLabel(if (lyrics) R.drawable.ic_disc else R.drawable.ic_lyrics, if (lyrics) "封面" else "歌词")
                }
                IconButton(onClick = { sheet = PlayerSheet.OPTIONS }, modifier = Modifier.apiHelp(ApiTopic.PLAYBACK)) {
                    Icon(painterResource(R.drawable.ic_more), "更多播放选项")
                }
            }
            Row(Modifier.fillMaxWidth().weight(1f).padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(margin), verticalAlignment = Alignment.CenterVertically) {
                val deckHeight = if (split) Modifier.heightIn(max = 760.dp) else Modifier
                Column(Modifier.weight(1f).then(deckHeight).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        if (!split && lyrics) {
                            GlassPanel(Modifier.fillMaxSize().padding(vertical = 8.dp), artwork = track.artwork) {
                                key(track.key) { LyricPage(track, position, model, lyricRequest, document) }
                            }
                        } else CoverPane(track, snapshot)
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        PlayerTransport(snapshot, position, model, queue, loggedIn, qqAuthorized, login,
                            openQueue = { sheet = PlayerSheet.QUEUE }, compact = maxWidth < 420.dp)
                    }
                }
                if (split) {
                    GlassPanel(Modifier.weight(1f).fillMaxHeight().padding(vertical = 8.dp)) {
                        key(track.key) { LyricPage(track, position, model, lyricRequest, document) }
                    }
                }
            }
        }
    }

    when (sheet) {
        PlayerSheet.OPTIONS -> GlassSheet(onDismissRequest = { sheet = null }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
                Text(track.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(20.dp))
                PlayerOption("收藏与歌单", R.drawable.ic_heart, ApiTopic.FAVORITES) { sheet = null; actions(track) }
                PlayerOption("播放音质 · " + playbackQuality(snapshot, track), R.drawable.ic_quality, ApiTopic.QUALITY) { sheet = PlayerSheet.QUALITY }
                PlayerOption("播放背景 · " + appearance.mode.label, R.drawable.ic_disc, ApiTopic.PLAYER_BACKGROUND) { sheet = PlayerSheet.BACKGROUND }
                PlayerOption(if (queue.sleepRemainingMs > 0 || queue.sleepWaiting) "定时关闭 · ${queue.sleepLabel}" else queue.sleepLabel, R.drawable.ic_clock, ApiTopic.SLEEP) { sheet = PlayerSheet.SLEEP }
                listOfNotNull(snapshot.notice, queue.notice, snapshot.stream?.sourceTitle).filter(String::isNotBlank).distinct().forEach {
                    Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                }
            }
        }
        PlayerSheet.QUALITY -> QualitySheet(snapshot, track, model) { sheet = null }
        PlayerSheet.BACKGROUND -> PlayerBackgroundSheet(appearance) { sheet = null }
        PlayerSheet.QUEUE -> QueueSheet(queue, model, sleep = { sheet = PlayerSheet.SLEEP }) { sheet = null }
        PlayerSheet.SLEEP -> SleepSheet(queue, model) { sheet = null }
        null -> Unit
    }
}

@Composable
private fun PlayerOption(label: String, icon: Int, topic: ApiTopic, open: () -> Unit) {
    ListItem(headlineContent = { Text(label) }, leadingContent = { Icon(painterResource(icon), null) },
        modifier = Modifier.fillMaxWidth().helpClickable(topic, onClick = open))
}

private fun playbackQuality(now: NowPlaying, track: Track): String {
    val stream = now.stream?.takeIf { now.ready }
    return if (stream == null) qualityName(now.requested, track.provider)
        else if (stream.tier == "dolby") "杜比全景声源" else qualityName(stream.tier, stream.source)
}

@Composable
private fun CoverPane(track: Track, now: NowPlaying) {
    BoxWithConstraints(Modifier.widthIn(max = 520.dp).fillMaxSize()) {
        val dense = maxHeight < 180.dp * LocalDensity.current.fontScale
        val identity: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                Text(track.title, style = if (dense) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(track.artist.ifBlank { track.provider.label }, style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val stream = now.stream?.takeIf { now.ready }
                if (stream != null) Text(listOf(stream.source.label, playbackQuality(now, track)).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (dense) {
            val thumbnail = minOf(maxHeight, 72.dp)
            Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                Cover(track.artwork, thumbnail)
                Box(Modifier.weight(1f)) { identity() }
            }
        } else {
            val identityLimit = maxHeight * 0.58f
            Column(Modifier.fillMaxSize()) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                    val size = minOf(maxHeight, maxWidth, 432.dp)
                    Cover(track.artwork, size, Modifier.shadow(10.dp, RoundedCornerShape(22.dp)))
                }
                Box(Modifier.heightIn(max = identityLimit).verticalScroll(rememberScrollState())) { identity() }
            }
        }
    }
}

@Composable
private fun PlayerTransport(
    now: NowPlaying, position: State<Long>, model: EngineViewModel, queue: QueueState,
    loggedIn: Boolean, qqAuthorized: Boolean, login: () -> Unit, openQueue: () -> Unit, compact: Boolean
) {
    Column(Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
        val notice = now.notice?.takeIf(String::isNotBlank) ?: queue.notice?.takeIf(String::isNotBlank)
        val error = if (now.notice?.isNotBlank() == true) now.noticeError else queue.noticeError
        Box(Modifier.fillMaxWidth().heightIn(min = 18.dp), contentAlignment = Alignment.CenterStart) {
            if (notice != null) Text(notice, style = MaterialTheme.typography.bodySmall,
                color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PlaybackSeekBar(now, position, model, compact = compact)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            PlayModeButton(queue, model)
            PreviousButton(now, queue, model, 28.dp)
            PlaybackToggle(now, model, loggedIn, qqAuthorized, login, 60.dp)
            NextButton(now, queue, model, 28.dp)
            QueueButton(queue, openQueue)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QualitySheet(now: NowPlaying, track: Track, model: EngineViewModel, close: () -> Unit) {
    GlassSheet(onDismissRequest = close) {
        LazyColumn(Modifier.heightIn(max = 540.dp).selectableGroup(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Text("播放音质", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
                Text("所选档位将保存为当前账号的默认音质。切换到不支持该档位的平台时使用自动音质。",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            }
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
                Surface(color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth().selectable(selected, enabled = available, role = Role.RadioButton) {
                        close(); model.quality(tier)
                    }.apiHelp(ApiTopic.QUALITY)) {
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
}
