package com.rcst20.currentmusic.engine

import androidx.activity.ComponentActivity
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.media3.common.MimeTypes
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class PlayerSheet { OPTIONS, QUALITY, QUEUE, SLEEP, BACKGROUND, LYRICS, COMMENTS, DESKTOP, SONG_INFO }

@Composable
internal fun NowPlayingScreen(
    snapshot: NowPlaying, model: EngineViewModel, loggedIn: Boolean, qqAuthorized: Boolean,
    close: () -> Unit, login: () -> Unit, actions: (Track) -> Unit
) {
    val track = snapshot.track ?: return
    val context = LocalContext.current
    val appearance = LocalPlayerAppearance.current ?: remember(context) { PlayerAppearance(context) }
    val lyricPrefs = rememberLyricPreferences()
    val position = rememberPlaybackPosition(snapshot, model)
    val queue by model.queueState.collectAsStateWithLifecycle()
    val chorus by model.chorus.collectAsStateWithLifecycle()
    val desktopEnabled by model.desktopLyricsEnabled.collectAsStateWithLifecycle()
    val desktopLocked by model.desktopLyricsLocked.collectAsStateWithLifecycle()
    val favoriteRevision by model.favoriteRevision.collectAsStateWithLifecycle()
    val account by model.account.collectAsStateWithLifecycle()
    var sheet by rememberSaveable(track.key) { mutableStateOf<PlayerSheet?>(null) }
    var showOverlayDialog by remember { mutableStateOf(false) }
    var pendingDesktopEnable by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                model.refreshDesktopOverlayPermission()
                if (pendingDesktopEnable && hasOverlayPermission(context)) {
                    pendingDesktopEnable = false
                    showOverlayDialog = false
                    model.setDesktopLyricsEnabled(true)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val darkApp = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val immersiveStage = appearance.effectiveMode(LocalCoverMistEnabled.current) != PlayerBackdrop.SOLID
    val fg = if (immersiveStage) Color(0xFFF7F8FC) else MaterialTheme.colorScheme.onBackground
    val fgMuted = if (immersiveStage) Color(0xFFF7F8FC).copy(alpha = 0.68f) else MaterialTheme.colorScheme.onSurfaceVariant
    val pillBg = if (immersiveStage) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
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
            val screenWidth = maxWidth
            val screenHeight = maxHeight
            val density = LocalDensity.current
            val bars = WindowInsets.safeDrawing
            val usableHeight = screenHeight - with(density) { (bars.getTop(this) + bars.getBottom(this)).toDp() }
            val split = screenWidth >= 680.dp && usableHeight >= 370.dp * density.fontScale.coerceIn(1f, 1.4f)
            val spacious = split && usableHeight >= 620.dp
            val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
            val reduced = LocalReducedMotion.current
            // Never sample the shell, pager or modal window for player controls.
            val backdrop = if (glassControlsEnabled()) rememberHazeState() else null
            Box(Modifier.matchParentSize().then(if (backdrop == null) Modifier else Modifier.hazeSource(backdrop))) {
                PlayerBackground(
                    track = track,
                    playing = snapshot.playing,
                    appearance = appearance,
                    analyzer = model.audioAnalyzer,
                    pauseMeshMotion = !split && pagerState.currentPage == 1
                )
            }
            val lyricRequest = remember(track.key) { PlayerLyricRequest(context, track) }
            val document = Load(Triple(lyricRequest, lyricRequest.query, lyricPrefs.priorityMode), lyricRequest.revision) {
                val parts = lyricRequest.query.split('\n', limit = 2)
                model.lyrics(track, parts.first(), parts.getOrElse(1) { "" }, lyricPrefs.priorityMode)
            }
            val margin = when {
                screenWidth >= 900.dp -> 32.dp
                screenWidth >= 680.dp -> 24.dp
                screenWidth >= 360.dp -> 20.dp
                else -> 12.dp
            }
            val minimumHeight = (if (split) 240.dp else 460.dp) + 96.dp * LocalDensity.current.fontScale
            val viewport = if (usableHeight < minimumHeight) Modifier.verticalScroll(rememberScrollState()).height(minimumHeight)
            else Modifier.fillMaxHeight()

            val durationMs = snapshot.knownDuration()
            val stream = snapshot.stream
            val chorusSegments = remember(chorus, durationMs, stream?.source, stream?.tier) {
                if (durationMs > 0 && stream?.source == Provider.NETEASE && stream.tier != "matched" && stream.tier != "legacy")
                    chorus.within(durationMs) else emptyList()
            }
            var dismissDragPx by remember { mutableFloatStateOf(0f) }
            val dismissOffsetY by animateFloatAsState(
                targetValue = if (reduced) 0f else dismissDragPx.coerceIn(0f, 360f),
                animationSpec = EngineMotion.tactileSpring(reduced),
                label = "player-dismiss-y"
            )
            val dismissDragModifier = if (split) Modifier else Modifier.pointerInput(pagerState.currentPage) {
                if (pagerState.currentPage != 0) return@pointerInput
                detectVerticalDragGestures(
                    onDragStart = { dismissDragPx = 0f },
                    onDragCancel = { dismissDragPx = 0f },
                    onDragEnd = {
                        if (dismissDragPx > 120.dp.toPx()) close()
                        dismissDragPx = 0f
                    },
                    onVerticalDrag = { change, dragAmount ->
                        if (dismissDragPx + dragAmount > 0f) {
                            change.consume()
                            dismissDragPx = (dismissDragPx + dragAmount).coerceAtLeast(0f)
                        }
                    }
                )
            }

            Column(
                Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = 1240.dp)
                    .fillMaxWidth()
                    .graphicsLayer { translationY = dismissOffsetY }
                    .then(viewport)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = margin)
            ) {
                // Top Bar (Web .pl-top): Collapse chevron | Centered Quality/Source Pill | More menu
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).then(dismissDragModifier),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = close,
                        colors = IconButtonDefaults.iconButtonColors(contentColor = fg),
                        modifier = Modifier.engineFocusRing(CircleShape, ringColor = fg).apiHelp(ApiTopic.PLAYBACK)
                    ) {
                        Icon(painterResource(R.drawable.ic_chevron_down), "收起播放器", Modifier.size(24.dp))
                    }
                    Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                        val pillInteraction = remember { MutableInteractionSource() }
                        Surface(
                            onClick = { sheet = PlayerSheet.QUALITY },
                            interactionSource = pillInteraction,
                            shape = CircleShape,
                            color = if (backdrop == null) pillBg else Color.Transparent,
                            modifier = Modifier.engineFocusRing(CircleShape, ringColor = fg)
                                .controlGlass(backdrop, CircleShape, immersiveStage || darkApp, pillInteraction)
                                .apiHelp(ApiTopic.QUALITY)
                        ) {
                            Text(
                                playbackQualityPill(snapshot, track),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = fg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = { sheet = PlayerSheet.OPTIONS },
                        colors = IconButtonDefaults.iconButtonColors(contentColor = fg),
                        modifier = Modifier.engineFocusRing(CircleShape, ringColor = fg).apiHelp(ApiTopic.PLAYBACK)
                    ) {
                        Icon(painterResource(R.drawable.ic_more_vertical), "更多播放选项", Modifier.size(22.dp))
                    }
                }

                if (split) {
                    Row(
                        Modifier.fillMaxWidth().weight(1f).padding(top = if (spacious) 12.dp else 0.dp, bottom = if (spacious) 32.dp else 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(margin),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            Modifier.weight(1f).heightIn(max = 820.dp).fillMaxHeight().padding(horizontal = if (spacious) 12.dp else 0.dp),
                            verticalArrangement = Arrangement.spacedBy(if (spacious) 14.dp else 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                Modifier.weight(1f).fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                WebCoverPane(track, snapshot, appearance.coverCircle, fg, fgMuted)
                            }
                            WebPlayerDock(
                                track = track,
                                now = snapshot,
                                position = position,
                                model = model,
                                queue = queue,
                                chorusSegments = chorusSegments,
                                loggedIn = loggedIn,
                                qqAuthorized = qqAuthorized,
                                accountRevision = account.revision,
                                favoriteRevision = favoriteRevision,
                                login = login,
                                onActions = { actions(track) },
                                onOpenQueue = { sheet = PlayerSheet.QUEUE },
                                onOpenComments = { sheet = PlayerSheet.COMMENTS },
                                onOpenSleep = { sheet = PlayerSheet.SLEEP },
                                onSecondaryTap = null,
                                pagerPage = 0,
                                onSelectPage = null,
                                playBg = playBg,
                                playFg = playFg,
                                fg = fg,
                                fgMuted = fgMuted,
                                playSize = if (spacious) 68.dp else 54.dp,
                                immersive = immersiveStage, backdrop = backdrop
                            )
                        }
                        Box(
                            Modifier.weight(1.08f).fillMaxHeight().padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .background(if (immersiveStage) Color.Black.copy(alpha = 0.18f) else Color.Transparent)
                        ) {
                            key(track.key) {
                                LyricPage(track, position, model, lyricRequest, document, lyricPrefs) {
                                    sheet = PlayerSheet.LYRICS
                                }
                            }
                        }
                    }
                } else {
                    // Mobile Portrait: 2-page swipeable upper stage (Cover <-> Lyrics) + Pinned lower control dock
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxWidth().weight(1f)
                    ) { page ->
                        val pageModifier = Modifier.fillMaxSize().graphicsLayer {
                            if (!reduced) {
                                val offset = kotlin.math.abs((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
                                val s = 1f - 0.04f * offset
                                scaleX = s
                                scaleY = s
                                alpha = 1f - 0.24f * offset
                            }
                        }
                        if (page == 0) {
                            Box(pageModifier.then(dismissDragModifier).padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                                WebCoverPane(
                                    track = track,
                                    now = snapshot,
                                    circleCover = appearance.coverCircle,
                                    fg = fg,
                                    fgMuted = fgMuted,
                                    onCoverTap = {
                                        coroutineScope.launch {
                                            if (reduced) pagerState.scrollToPage(1)
                                            else pagerState.animateScrollToPage(1, animationSpec = EngineMotion.decelTween(EngineMotion.DurationStandard))
                                        }
                                    }
                                )
                            }
                        } else {
                            Column(pageModifier.padding(bottom = 4.dp)) {
                                // Compact tappable mini-header (Web .pl-lyric-head): tap returns to Cover
                                val headInteraction = remember { MutableInteractionSource() }
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .engineFocusRing(RoundedCornerShape(14.dp), ringColor = fg)
                                        .enginePressScale(headInteraction, 0.985f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(interactionSource = headInteraction, indication = LocalIndication.current) {
                                            coroutineScope.launch {
                                                if (reduced) pagerState.scrollToPage(0)
                                                else pagerState.animateScrollToPage(0, animationSpec = EngineMotion.decelTween(EngineMotion.DurationStandard))
                                            }
                                        }
                                        .padding(horizontal = 6.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Cover(track.artwork, 42.dp, shape = RoundedCornerShape(9.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            track.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = fg,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            track.artist.ifBlank { track.provider.label },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = fgMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        "封面",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = fgMuted,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(pillBg)
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                                Box(Modifier.weight(1f).fillMaxWidth()) {
                                    key(track.key) {
                                        LyricPage(track, position, model, lyricRequest, document, lyricPrefs) {
                                            sheet = PlayerSheet.LYRICS
                                        }
                                    }
                                }
                            }
                        }
                    }

                    WebPlayerDock(
                        track = track,
                        now = snapshot,
                        position = position,
                        model = model,
                        queue = queue,
                        chorusSegments = chorusSegments,
                        loggedIn = loggedIn,
                        qqAuthorized = qqAuthorized,
                        accountRevision = account.revision,
                        favoriteRevision = favoriteRevision,
                        login = login,
                        onActions = { actions(track) },
                        onOpenQueue = { sheet = PlayerSheet.QUEUE },
                        onOpenComments = { sheet = PlayerSheet.COMMENTS },
                        onOpenSleep = { sheet = PlayerSheet.SLEEP },
                        onSecondaryTap = {
                            val target = if (pagerState.currentPage == 0) 1 else 0
                            coroutineScope.launch { pagerState.animateScrollToPage(target) }
                        },
                        pagerPage = pagerState.currentPage,
                        onSelectPage = { target -> coroutineScope.launch { pagerState.animateScrollToPage(target) } },
                        playBg = playBg,
                        playFg = playFg,
                        fg = fg,
                        fgMuted = fgMuted,
                        playSize = if (screenWidth < 380.dp) 62.dp else 64.dp,
                        immersive = immersiveStage, backdrop = backdrop
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }

            when (sheet) {
                PlayerSheet.OPTIONS -> GlassSheet(onDismissRequest = { sheet = null }) {
                    val toggleDesktopQuick = {
                        sheet = null
                        if (desktopEnabled) {
                            model.setDesktopLyricsEnabled(false)
                        } else if (hasOverlayPermission(context)) {
                            model.setDesktopLyricsEnabled(true)
                        } else {
                            pendingDesktopEnable = true
                            showOverlayDialog = true
                        }
                    }
                    Column(
                        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(track.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.artist.ifBlank { track.provider.label }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (track.provider == Provider.NETEASE) {
                                PlayerQuickActionTile("评论", R.drawable.ic_messages, false, Modifier.weight(1f)) { sheet = PlayerSheet.COMMENTS }
                            }
                            PlayerQuickActionTile("歌单", R.drawable.ic_heart, false, Modifier.weight(1f)) { sheet = null; actions(track) }
                            PlayerQuickActionTile(
                                if (queue.sleepRemainingMs > 0 || queue.sleepWaiting) "定时中" else "定时",
                                R.drawable.ic_clock,
                                queue.sleepRemainingMs > 0 || queue.sleepWaiting,
                                Modifier.weight(1f)
                            ) { sheet = PlayerSheet.SLEEP }
                            PlayerQuickActionTile(
                                if (desktopEnabled) "桌面词开" else "桌面词",
                                R.drawable.ic_lyrics,
                                desktopEnabled,
                                Modifier.weight(1f),
                                onClick = toggleDesktopQuick
                            )
                        }
                        CtSettingsGroup("播放与外观") {
                            CtSettingsRow("播放音质", playbackQuality(snapshot, track), R.drawable.ic_quality) { sheet = PlayerSheet.QUALITY }
                            CtSettingsDivider()
                            CtSettingsRow("歌词设置", document.data?.sourceLabel() ?: "字体与卡拉 OK", R.drawable.ic_lyrics) { sheet = PlayerSheet.LYRICS }
                            CtSettingsDivider()
                            CtSettingsRow("桌面歌词外观与律动", "实时预览、舞台/精致模式与手势", R.drawable.ic_settings) { sheet = PlayerSheet.DESKTOP }
                            if (desktopEnabled) {
                                CtSettingsDivider()
                                CtSettingsRow(
                                    if (desktopLocked) "解锁桌面歌词" else "锁定桌面歌词",
                                    if (desktopLocked) "恢复拖动与点击" else "开启触摸穿透",
                                    if (desktopLocked) R.drawable.ic_unlock else R.drawable.ic_lock
                                ) {
                                    sheet = null
                                    model.setDesktopLyricsLocked(!desktopLocked)
                                }
                            }
                            CtSettingsDivider()
                            CtSettingsRow(
                                "播放背景与律动",
                                appearance.mode.label + if (appearance.glowEnabled) "" else " · 律动关",
                                R.drawable.ic_disc
                            ) { sheet = PlayerSheet.BACKGROUND }
                            if (track.provider == Provider.NETEASE) {
                                CtSettingsDivider()
                                CtSettingsRow("歌曲详情与百科", "曲风、百科词条与相似歌曲", R.drawable.ic_book) {
                                    sheet = PlayerSheet.SONG_INFO
                                }
                            }
                        }
                        listOfNotNull(snapshot.notice, queue.notice, snapshot.stream?.sourceTitle)
                            .filter(String::isNotBlank).distinct().forEach {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
                            }
                        Spacer(Modifier.height(12.dp))
                    }
                }
                PlayerSheet.QUALITY -> QualitySheet(snapshot, track, model) { sheet = null }
                PlayerSheet.COMMENTS -> MusicCommentsSheet(track.title, 0, track.id, model, account, login) { sheet = null }
                PlayerSheet.SONG_INFO -> SongDetailSheet(track, model, onComments = { sheet = PlayerSheet.COMMENTS }) { sheet = null }
                PlayerSheet.DESKTOP -> DesktopLyricsSettingsSheet(model) { sheet = null }
                PlayerSheet.BACKGROUND -> PlayerBackgroundSheet(appearance) { sheet = null }
                PlayerSheet.QUEUE -> QueueSheet(queue, model, sleep = { sheet = PlayerSheet.SLEEP }) { sheet = null }
                PlayerSheet.SLEEP -> SleepSheet(queue, model) { sheet = null }
                PlayerSheet.LYRICS -> LyricSettingsDialog(track, lyricRequest, lyricPrefs, document.data) { sheet = null }
                null -> Unit
            }
            if (showOverlayDialog) {
                AlertDialog(
                    onDismissRequest = {
                        pendingDesktopEnable = false
                        showOverlayDialog = false
                    },
                    title = { Text("需要悬浮窗权限") },
                    text = { Text("桌面歌词需要允许「在其他应用上层显示」权限，以展示歌词胶囊、封面、进度与实时频谱。") },
                    confirmButton = {
                        TextButton(onClick = {
                            showOverlayDialog = false
                            openOverlayPermissionSettings(context)
                        }) { Text("前往授权") }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            pendingDesktopEnable = false
                            showOverlayDialog = false
                        }) { Text("取消") }
                    }
                )
            }
        }
    }
}

@Composable
private fun PlayerQuickActionTile(
    label: String,
    icon: Int,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(16.dp)
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = shape,
        color = if (active) colors.primaryContainer else colors.surfaceContainer,
        contentColor = if (active) colors.onPrimaryContainer else colors.onSurface,
        modifier = modifier.heightIn(min = 72.dp).engineFocusRing(shape).enginePressScale(interaction, 0.96f)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
        ) {
            Icon(painterResource(icon), null, Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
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
    else if (stream.tier in setOf("vivid", "dolby")) {
        if (stream.tier == "dolby" && now.codec == MimeTypes.AUDIO_AC4) {
            return if (now.decoder == null) "杜比 AC-4 · 系统输出" else "杜比 AC-4 · 系统解码"
        }
        val output = when (now.decoder) {
            "OpenCM stereo" -> "立体声缩混"
            "OpenCM binaural" -> "软件双耳"
            null -> "输出待确认"
            else -> "系统解码"
        }
        "${qualityName(stream.tier, stream.source)} · $output"
    }
    else qualityName(stream.tier, stream.source)
}

private fun playbackQualityPill(now: NowPlaying, track: Track): String {
    val stream = now.stream?.takeIf { now.ready }
    return when {
        stream == null -> "${track.provider.label} · ${qualityName(now.requested, track.provider)}"
        stream.source != track.provider -> "${stream.source.label} 兜底 · ${playbackQuality(now, track)}"
        else -> "${stream.source.label} · ${playbackQuality(now, track)}"
    }
}

@Composable
private fun WebCoverPane(
    track: Track,
    now: NowPlaying,
    circleCover: Boolean,
    fg: Color,
    fgMuted: Color,
    onCoverTap: (() -> Unit)? = null
) {
    val reduced = LocalReducedMotion.current
    val coverScale by animateFloatAsState(
        targetValue = if (now.playing) 1f else 0.94f,
        animationSpec = EngineMotion.decelTween(EngineMotion.DurationStandard, reduced),
        label = "cover-scale"
    )
    BoxWithConstraints(Modifier.widthIn(max = 520.dp).fillMaxSize()) {
        val dense = maxHeight < 200.dp * LocalDensity.current.fontScale
        val coverShape = if (circleCover) CircleShape else RoundedCornerShape(20.dp)
        val subtitle = remember(track) {
            listOf(track.artist.ifBlank { track.provider.label }, track.album)
                .filter(String::isNotBlank)
                .joinToString(" · ")
        }
        val metadata: @Composable () -> Unit = {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    track.title,
                    fontSize = if (dense) 20.sp else 26.sp,
                    lineHeight = if (dense) 26.sp else 32.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp,
                    color = fg,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyLarge,
                    fontSize = 15.sp,
                    color = fgMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (dense) {
            val thumbnail = minOf(maxHeight, 72.dp)
            Row(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Cover(
                    track.artwork,
                    thumbnail,
                    Modifier.clip(coverShape).border(1.dp, Color.White.copy(alpha = 0.16f), coverShape),
                    shape = coverShape
                )
                Box(Modifier.weight(1f)) { metadata() }
            }
        } else {
            val artSize = minOf(maxWidth * 0.82f, (maxHeight - 96.dp * LocalDensity.current.fontScale).coerceAtLeast(72.dp), 420.dp)
            Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Cover(
                        track.artwork,
                        artSize,
                        Modifier
                            .scale(coverScale)
                            .shadow(
                                elevation = 22.dp,
                                shape = coverShape,
                                ambientColor = Color.Black.copy(alpha = 0.48f),
                                spotColor = Color.Black.copy(alpha = 0.48f)
                            )
                            .clip(coverShape)
                            .border(1.dp, Color.White.copy(alpha = 0.16f), coverShape)
                            .let { mod ->
                                if (onCoverTap != null) {
                                    val tapInteraction = remember { MutableInteractionSource() }
                                    mod.engineFocusRing(coverShape, ringColor = fg)
                                        .clickable(interactionSource = tapInteraction, indication = LocalIndication.current, onClickLabel = "查看歌词", onClick = onCoverTap)
                                } else mod
                            },
                        shape = coverShape
                    )
                }
                metadata()
            }
        }
    }
}

@Composable
private fun WebPlayerDock(
    track: Track,
    now: NowPlaying,
    position: LongState,
    model: EngineViewModel,
    queue: QueueState,
    chorusSegments: List<ChorusSegment>,
    loggedIn: Boolean,
    qqAuthorized: Boolean,
    accountRevision: Long,
    favoriteRevision: Int,
    login: () -> Unit,
    onActions: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenComments: () -> Unit,
    onOpenSleep: () -> Unit,
    onSecondaryTap: (() -> Unit)?,
    pagerPage: Int,
    onSelectPage: ((Int) -> Unit)?,
    playBg: Color,
    playFg: Color,
    fg: Color,
    fgMuted: Color,
    playSize: androidx.compose.ui.unit.Dp,
    immersive: Boolean,
    backdrop: HazeState?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val supportsDirectFavorite = loggedIn && (track.provider == Provider.NETEASE || track.provider == Provider.KUGOU)
    var favoriteState by remember(track.key, loggedIn) { mutableStateOf<FavoriteSelection?>(null) }
    var favoriteBusy by remember(track.key) { mutableStateOf(false) }
    LaunchedEffect(track.key, loggedIn, accountRevision, favoriteRevision) {
        if (!supportsDirectFavorite) {
            favoriteState = null
            return@LaunchedEffect
        }
        favoriteState = try {
            model.libraryClient().favorite(track, "auto")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    Column(
        Modifier.widthIn(max = 520.dp).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val reduced = LocalReducedMotion.current
        if (onSelectPage != null) {
            Row(
                Modifier.padding(top = 4.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (index in 0..1) {
                    val active = pagerPage == index
                    val dotWidth by animateDpAsState(
                        targetValue = if (active) 18.dp else 6.dp,
                        animationSpec = EngineMotion.microSpring(reduced),
                        label = "dot-width"
                    )
                    val dotColor by animateColorAsState(
                        targetValue = if (active) fg else fg.copy(alpha = 0.32f),
                        animationSpec = EngineMotion.microSpring(reduced),
                        label = "dot-color"
                    )
                    Box(
                        Modifier
                            .engineFocusRing(CircleShape, ringColor = fg)
                            .height(6.dp)
                            .width(dotWidth)
                            .clip(CircleShape)
                            .background(dotColor)
                            .semantics {
                                contentDescription = if (index == 0) "切换到封面页" else "切换到歌词页"
                            }
                            .clickable { onSelectPage(index) }
                    )
                }
            }
        }

        val notice = now.notice?.takeIf(String::isNotBlank) ?: queue.notice?.takeIf(String::isNotBlank)
        val error = if (now.notice?.isNotBlank() == true) now.noticeError else queue.noticeError
        if (notice != null) {
            Text(
                notice,
                style = MaterialTheme.typography.bodySmall,
                color = if (error) MaterialTheme.colorScheme.error else fgMuted,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // One play-order control owns both cycling and heart continuation.
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val favSelected = favoriteState?.selected == true
            val favScale by animateFloatAsState(
                targetValue = if (favSelected) 1.06f else 1f,
                animationSpec = EngineMotion.microSpring(reduced, stiffness = 460f, dampingRatio = 0.84f),
                label = "fav-scale"
            )
            IconButton(
                onClick = {
                    val currentFav = favoriteState
                    if (!favoriteBusy && supportsDirectFavorite && currentFav != null && currentFav.writable) {
                        favoriteBusy = true
                        val optimistic = currentFav.copy(selected = !currentFav.selected)
                        favoriteState = optimistic
                        scope.launch {
                            try {
                                model.libraryClient().setFavorite(track, currentFav)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (err: Exception) {
                                favoriteState = currentFav
                                android.widget.Toast.makeText(
                                    context,
                                    err.message ?: "更新红心收藏失败",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            } finally {
                                favoriteBusy = false
                            }
                        }
                    } else if (!favoriteBusy) {
                        onActions()
                    }
                },
                colors = IconButtonDefaults.iconButtonColors(
                    contentColor = if (favSelected) LocalSemanticColors.current.favoritePink else fg.copy(alpha = 0.88f)
                ),
                modifier = Modifier.size(EngineSpacing.MinTouchTarget).engineFocusRing(CircleShape, ringColor = fg).apiHelp(ApiTopic.FAVORITES)
            ) {
                Icon(
                    painterResource(if (favSelected) R.drawable.ic_heart_filled else R.drawable.ic_heart),
                    if (favSelected) "取消红心收藏" else "红心收藏",
                    Modifier.size(22.dp).scale(favScale)
                )
            }
            IconButton(
                onClick = onActions,
                colors = IconButtonDefaults.iconButtonColors(contentColor = fg.copy(alpha = 0.88f)),
                modifier = Modifier.size(44.dp).engineFocusRing(CircleShape, ringColor = fg).apiHelp(ApiTopic.LIBRARY)
            ) {
                Icon(painterResource(R.drawable.ic_add), "添加到歌单与更多操作", Modifier.size(22.dp))
            }
            PlayModeButton(queue, model, immersive = immersive)
            if (track.provider == Provider.NETEASE) IconButton(
                onClick = onOpenComments,
                colors = IconButtonDefaults.iconButtonColors(contentColor = fg.copy(alpha = 0.88f)),
                modifier = Modifier.size(44.dp).engineFocusRing(CircleShape, ringColor = fg)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(painterResource(R.drawable.ic_messages), "网易云音乐评论", Modifier.size(19.dp))
                    Text("评论", fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1)
                }
            }
            if (chorusSegments.isNotEmpty()) {
                val nextChorus by remember(chorusSegments, position) {
                    derivedStateOf {
                        val time = position.longValue
                        chorusSegments.firstOrNull { it.end > time } ?: chorusSegments.first()
                    }
                }
                IconButton(
                    onClick = { model.seek(nextChorus.start) },
                    enabled = now.connected && now.stream != null,
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = LocalSemanticColors.current.chorusAccent,
                        disabledContentColor = fg.copy(alpha = 0.32f)
                    ),
                    modifier = Modifier.size(44.dp).engineFocusRing(CircleShape, ringColor = fg).apiHelp(ApiTopic.CHORUS)
                ) {
                    Icon(painterResource(R.drawable.ic_chorus), "跳转到副歌 ${playbackTime(nextChorus.start)}", Modifier.size(22.dp))
                }
            } else if (onSecondaryTap != null) {
                IconButton(
                    onClick = onSecondaryTap,
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = if (pagerPage == 1) fg else fg.copy(alpha = 0.84f)
                    ),
                    modifier = Modifier.size(44.dp).engineFocusRing(CircleShape, ringColor = fg).apiHelp(if (track.provider == Provider.BILIBILI) ApiTopic.BILIBILI_LYRICS else ApiTopic.LYRICS)
                ) {
                    Icon(painterResource(R.drawable.ic_lyrics), if (pagerPage == 1) "查看封面" else "查看歌词", Modifier.size(22.dp))
                }
            }
            IconButton(
                onClick = onOpenQueue,
                colors = IconButtonDefaults.iconButtonColors(contentColor = fg.copy(alpha = 0.88f)),
                modifier = Modifier.size(44.dp).engineFocusRing(CircleShape, ringColor = fg).apiHelp(ApiTopic.QUEUE)
            ) {
                Icon(painterResource(R.drawable.ic_queue), "播放队列，共 ${queue.tracks.size} 首", Modifier.size(22.dp))
            }
        }

        // Web .pl-progress-stack
        PlaybackSeekBar(now, position, model, compact = false, immersive = immersive)

        // Transport (Web .pl-transport)
        Row(
            Modifier.padding(top = 2.dp).widthIn(max = 288.dp).fillMaxWidth()
                .controlGlass(backdrop, CircleShape, immersive || MaterialTheme.colorScheme.background.luminance() < .5f),
            horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PreviousButton(now, queue, model, 32.dp)
            PlaybackToggle(
                now, model, loggedIn, qqAuthorized, login, playSize,
                containerColor = playBg, contentColor = playFg, indicatorColor = playBg
            )
            NextButton(now, queue, model, 32.dp)
        }
    }
}

@Composable
private fun QualitySheet(now: NowPlaying, track: Track, model: EngineViewModel, close: () -> Unit) {
    val preference by model.spatialPreference.collectAsStateWithLifecycle()
    val vivid = Load(track.provider, 0) { track.provider == Provider.NETEASE && model.vividAvailable() }
    val listed = Load(track.key, 0) { model.dolbyListed(track) }
    var lookup by remember(track.key) { mutableIntStateOf(0) }
    val versions = if (lookup > 0) Load(track.key, lookup) { model.dolbyVersions(track) } else null
    val canRequest = now.dolby.canRequest(track.provider)
    GlassSheet(onDismissRequest = close) {
        LazyColumn(Modifier.heightIn(max = 540.dp).selectableGroup(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Text("播放音质", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
                Text("所选档位将保存为当前账号的默认音质。切换到不支持该档位的平台时使用自动音质。",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            }
            if ("dolby" in track.provider.tiers && NativeSpatial.AVAILABLE) item {
                Column(Modifier.padding(horizontal = 24.dp)) {
                    Text("空间音频输出", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SpatialPreference.entries.forEach { mode ->
                            FilterChip(mode == preference, { model.spatialOutput(mode) }, { Text(mode.label) })
                        }
                    }
                    Text("耳机和外放设置适用于软件解码。AC-4 始终使用系统解码或直通输出。",
                        style = MaterialTheme.typography.bodySmall)
                    Text("当前 · ${playbackQualityPill(now, track)}", style = MaterialTheme.typography.labelMedium)
                }
            }
            items(listOf("auto") + track.provider.tiers) { tier ->
                val available = (tier != "vivid" || vivid.data == true) &&
                    (tier != "dolby" || canRequest)
                val selected = now.requested == tier
                val detail = when {
                    tier == "vivid" -> when {
                        vivid.pending -> "正在检查解码资源"
                        vivid.data == true -> "AV3A 软件渲染 · 首次需准备解码资源"
                        else -> "设备或服务端解码资源不可用"
                    }
                    tier == "dolby" -> when {
                        !canRequest -> "当前输出设备不支持"
                        now.ready && now.stream?.tier == "dolby" -> playbackQuality(now, track)
                        listed.data == false -> "此版本未列出杜比音轨，仍可尝试获取"
                        track.provider != Provider.BILIBILI && now.dolby.ac4 -> "支持系统 AC-4 解码或直通"
                        track.provider == Provider.NETEASE -> "支持 JOC，未检测到 AC-4 系统支持"
                        now.dolby.joc -> "系统 JOC 输出"
                        else -> "OpenJOC 软件渲染"
                    }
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
                if (tier == "dolby" && track.provider == Provider.NETEASE && track.artist.isNotBlank()) {
                    Column(Modifier.fillMaxWidth().padding(start = 64.dp, end = 24.dp)) {
                        when {
                            versions == null -> TextButton(onClick = { lookup++ }) { Text("查找杜比版本") }
                            versions.pending -> Text("正在查询同名歌曲的音质…", style = MaterialTheme.typography.bodySmall)
                            versions.data.isNullOrEmpty() -> TextButton(onClick = { lookup++ }) {
                                Text((versions.error ?: "未找到标有杜比的其他版本") + " · 重试")
                            }
                            else -> {
                                Text("其他版本 · 点击从头播放，原曲保留在队列中",
                                    style = MaterialTheme.typography.bodySmall)
                                versions.data.orEmpty().forEach { version ->
                                    OutlinedButton(
                                        onClick = { close(); model.playDolbyVersion(track, version) },
                                        enabled = canRequest, modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(Modifier.fillMaxWidth()) {
                                            Text(version.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            Text(version.album.ifBlank { version.artist } + " · ID " + version.id,
                                                style = MaterialTheme.typography.labelSmall, maxLines = 2,
                                                overflow = TextOverflow.Ellipsis)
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
