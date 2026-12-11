package com.rcst20.currentmusic.engine

import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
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
    var sheet by rememberSaveable { mutableStateOf<PlayerSheet?>(null) }
    var showLyrics by rememberSaveable(track.key) { mutableStateOf(false) }

    val darkApp = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val immersiveStage = appearance.mode != PlayerBackdrop.SOLID
    val fg = if (immersiveStage) Color(0xFFF7F8FC) else MaterialTheme.colorScheme.onBackground
    val fgMuted = if (immersiveStage) Color(0xFFF7F8FC).copy(alpha = 0.68f) else MaterialTheme.colorScheme.onSurfaceVariant
    val pillBg = if (immersiveStage) Color.White.copy(alpha = 0.13f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val playBg = if (immersiveStage) Color.White else MaterialTheme.colorScheme.onBackground
    val playFg = if (immersiveStage) Color(0xFF0E1016) else MaterialTheme.colorScheme.background

    val window = (context as? ComponentActivity)?.window
    DisposableEffect(window, immersiveStage, darkApp) {
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        if (controller != null && immersiveStage) {
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }
        onDispose {
            if (controller != null) {
                controller.isAppearanceLightStatusBars = !darkApp
                controller.isAppearanceLightNavigationBars = !darkApp
            }
        }
    }

    CompositionLocalProvider(LocalContentColor provides fg) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            PlayerBackground(track, snapshot.playing, appearance)
            val screenWidth = maxWidth
            val split = screenWidth >= 600.dp
            val lyricRequest = remember(track.key) { PlayerLyricRequest(context, track) }
            val document = Load(lyricRequest to lyricRequest.query, lyricRequest.revision) {
                val parts = lyricRequest.query.split('\n', limit = 2)
                model.lyrics(track, parts.first(), parts.getOrElse(1) { "" })
            }
            val margin = when {
                maxWidth >= 900.dp -> 32.dp
                maxWidth >= 680.dp -> 24.dp
                maxWidth >= 360.dp -> 20.dp
                else -> 10.dp
            }
            val minimumHeight = (if (split) 220.dp else 440.dp) + 96.dp * LocalDensity.current.fontScale
            val viewport = if (maxHeight < minimumHeight) Modifier.verticalScroll(rememberScrollState()).height(minimumHeight)
            else Modifier.fillMaxHeight()

            Column(
                Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = 1240.dp)
                    .fillMaxWidth()
                    .then(viewport)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = margin)
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = close,
                        colors = IconButtonDefaults.iconButtonColors(contentColor = fg),
                        modifier = Modifier.apiHelp(ApiTopic.PLAYBACK)
                    ) {
                        Icon(painterResource(R.drawable.ic_chevron), "收起播放器", Modifier.rotate(90f))
                    }
                    Column(
                        Modifier.weight(1f).padding(horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            if (!split && showLyrics) "歌词" else "正在播放",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = fg,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        val subtitle = listOfNotNull(
                            track.provider.label,
                            queue.index.takeIf { it in queue.tracks.indices }?.let { "${it + 1} / ${queue.tracks.size}" }
                        ).joinToString(" · ")
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = fgMuted,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { sheet = PlayerSheet.OPTIONS },
                        colors = IconButtonDefaults.iconButtonColors(contentColor = fg),
                        modifier = Modifier.apiHelp(ApiTopic.PLAYBACK)
                    ) {
                        Icon(painterResource(R.drawable.ic_more), "更多播放选项")
                    }
                }

                if (split) {
                    Row(
                        Modifier.fillMaxWidth().weight(1f).padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(margin),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            Modifier.weight(1f).heightIn(max = 760.dp).fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                MetrolistCoverPane(track, snapshot, fg, fgMuted, pillBg, actions)
                            }
                            PlayerTransport(
                                snapshot, position, model, queue, loggedIn, qqAuthorized, login,
                                openQueue = { sheet = PlayerSheet.QUEUE }, compact = false,
                                playBg = playBg, playFg = playFg, fgMuted = fgMuted,
                                immersive = immersiveStage
                            )
                        }
                        Box(Modifier.weight(1f).fillMaxHeight().padding(vertical = 8.dp)) {
                            key(track.key) { LyricPage(track, position, model, lyricRequest, document) }
                        }
                    }
                } else {
                    AnimatedContent(
                        targetState = showLyrics,
                        transitionSpec = {
                            (fadeIn() + scaleIn(initialScale = 0.96f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.96f))
                        },
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        label = "player-mode-view"
                    ) { lyricsMode ->
                        if (lyricsMode) {
                            Column(Modifier.fillMaxSize().padding(bottom = 8.dp)) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { showLyrics = false }
                                        .padding(horizontal = 6.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Cover(track.artwork, 46.dp)
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            track.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = fg,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            track.artist.ifBlank { track.provider.label },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = fgMuted,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    FilledTonalIconButton(
                                        onClick = { showLyrics = false },
                                        modifier = Modifier.size(36.dp),
                                        shape = CircleShape,
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = pillBg,
                                            contentColor = fg
                                        )
                                    ) {
                                        Icon(painterResource(R.drawable.ic_disc), "返回封面", Modifier.size(18.dp))
                                    }
                                }
                                Box(Modifier.weight(1f).fillMaxWidth()) {
                                    key(track.key) { LyricPage(track, position, model, lyricRequest, document) }
                                }
                                PlayerTransport(
                                    snapshot, position, model, queue, loggedIn, qqAuthorized, login,
                                    openQueue = { sheet = PlayerSheet.QUEUE }, compact = true,
                                    playBg = playBg, playFg = playFg, fgMuted = fgMuted,
                                    immersive = immersiveStage
                                )
                            }
                        } else {
                            Column(
                                Modifier.fillMaxSize().padding(bottom = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    MetrolistCoverPane(track, snapshot, fg, fgMuted, pillBg, actions)
                                }
                                Column(
                                    Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    PlayerTransport(
                                        snapshot, position, model, queue, loggedIn, qqAuthorized, login,
                                        openQueue = { sheet = PlayerSheet.QUEUE }, compact = screenWidth < 380.dp,
                                        playBg = playBg, playFg = playFg, fgMuted = fgMuted,
                                        immersive = immersiveStage
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = pillBg,
                                        contentColor = fg
                                    ) {
                                        Row(
                                            Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            TextButton(
                                                onClick = { showLyrics = true },
                                                shape = CircleShape,
                                                colors = ButtonDefaults.textButtonColors(contentColor = fg),
                                                modifier = Modifier.apiHelp(if (track.provider == Provider.BILIBILI) ApiTopic.BILIBILI_LYRICS else ApiTopic.LYRICS)
                                            ) {
                                                Icon(painterResource(R.drawable.ic_lyrics), null, Modifier.size(17.dp))
                                                Spacer(Modifier.width(5.dp))
                                                Text("歌词", fontWeight = FontWeight.Medium)
                                            }
                                            IconButton(
                                                onClick = { sheet = PlayerSheet.QUALITY },
                                                colors = IconButtonDefaults.iconButtonColors(contentColor = fg),
                                                modifier = Modifier.apiHelp(ApiTopic.QUALITY)
                                            ) {
                                                Icon(painterResource(R.drawable.ic_quality), "播放音质", Modifier.size(19.dp))
                                            }
                                            IconButton(
                                                onClick = { sheet = PlayerSheet.BACKGROUND },
                                                colors = IconButtonDefaults.iconButtonColors(contentColor = fg),
                                                modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND)
                                            ) {
                                                Icon(painterResource(R.drawable.ic_disc), "播放背景", Modifier.size(19.dp))
                                            }
                                            IconButton(
                                                onClick = { sheet = PlayerSheet.SLEEP },
                                                colors = IconButtonDefaults.iconButtonColors(contentColor = fg),
                                                modifier = Modifier.apiHelp(ApiTopic.SLEEP)
                                            ) {
                                                Icon(painterResource(R.drawable.ic_clock), "定时关闭", Modifier.size(19.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    when (sheet) {
        PlayerSheet.OPTIONS -> GlassSheet(onDismissRequest = { sheet = null }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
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
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { Icon(painterResource(icon), null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.fillMaxWidth().helpClickable(topic, onClick = open)
    )
}

private fun playbackQuality(now: NowPlaying, track: Track): String {
    val stream = now.stream?.takeIf { now.ready }
    return if (stream == null) qualityName(now.requested, track.provider)
        else if (stream.tier == "dolby") "杜比全景声源" else qualityName(stream.tier, stream.source)
}

@Composable
private fun MetrolistCoverPane(
    track: Track, now: NowPlaying,
    fg: Color, fgMuted: Color, pillBg: Color,
    actions: (Track) -> Unit
) {
    val coverScale by animateFloatAsState(
        targetValue = if (now.playing) 1f else 0.92f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
        label = "cover-scale"
    )
    BoxWithConstraints(Modifier.widthIn(max = 520.dp).fillMaxSize()) {
        val dense = maxHeight < 210.dp * LocalDensity.current.fontScale
        val identity: @Composable () -> Unit = {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        track.title,
                        style = if (dense) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = fg,
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        track.artist.ifBlank { track.provider.label },
                        style = MaterialTheme.typography.bodyLarge,
                        color = fgMuted,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    val stream = now.stream?.takeIf { now.ready }
                    if (stream != null) {
                        Surface(
                            shape = CircleShape,
                            color = pillBg,
                            modifier = Modifier.padding(top = 2.dp)
                        ) {
                            Text(
                                listOf(stream.source.label, playbackQuality(now, track)).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = fg.copy(alpha = 0.88f),
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                IconButton(
                    onClick = { actions(track) },
                    colors = IconButtonDefaults.iconButtonColors(contentColor = fg),
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(pillBg)
                        .apiHelp(ApiTopic.FAVORITES)
                ) {
                    Icon(painterResource(R.drawable.ic_heart), "收藏与歌单", Modifier.size(20.dp), tint = fg)
                }
            }
        }
        if (dense) {
            val thumbnail = minOf(maxHeight, 72.dp)
            Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Cover(track.artwork, thumbnail)
                Box(Modifier.weight(1f)) { identity() }
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                BoxWithConstraints(
                    Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val size = minOf(maxHeight, maxWidth, 340.dp)
                    val shape = RoundedCornerShape(24.dp)
                    Cover(
                        track.artwork,
                        size,
                        Modifier
                            .scale(coverScale)
                            .shadow(22.dp, shape, ambientColor = Color.Black.copy(alpha = 0.45f), spotColor = Color.Black.copy(alpha = 0.45f))
                    )
                }
                identity()
            }
        }
    }
}

@Composable
private fun PlayerTransport(
    now: NowPlaying, position: State<Long>, model: EngineViewModel, queue: QueueState,
    loggedIn: Boolean, qqAuthorized: Boolean, login: () -> Unit, openQueue: () -> Unit, compact: Boolean,
    playBg: Color, playFg: Color, fgMuted: Color, immersive: Boolean
) {
    Column(Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
        val notice = now.notice?.takeIf(String::isNotBlank) ?: queue.notice?.takeIf(String::isNotBlank)
        val error = if (now.notice?.isNotBlank() == true) now.noticeError else queue.noticeError
        if (notice != null) {
            Text(
                notice,
                style = MaterialTheme.typography.bodySmall,
                color = if (error) MaterialTheme.colorScheme.error else fgMuted,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp).semantics { liveRegion = LiveRegionMode.Polite },
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        PlaybackSeekBar(now, position, model, compact = compact, immersive = true)
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlayModeButton(queue, model, immersive = immersive)
            PreviousButton(now, queue, model, 28.dp)
            PlaybackToggle(
                now, model, loggedIn, qqAuthorized, login, 66.dp,
                containerColor = playBg, contentColor = playFg, indicatorColor = playBg
            )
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
                Surface(color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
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
