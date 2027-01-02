@file:OptIn(
    androidx.media3.common.util.UnstableApi::class,
    androidx.media3.common.util.ExperimentalApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)
package com.rcst20.currentmusic.engine

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import androidx.media3.ui.compose.material3.PlayerDefaults
import androidx.media3.ui.compose.material3.buttons.PlaybackSpeedToggleButton
import androidx.media3.ui.compose.state.rememberPlaybackSpeedState
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal enum class CtAspectMode(val label: String) {
    FIT("适应"),
    ZOOM("填充"),
    STRETCH("拉伸")
}

private enum class CtHudType { SEEK_DELTA, DOUBLE_TAP, BRIGHTNESS, VOLUME }

private data class CtHudState(
    val type: CtHudType,
    val label: String,
    val progress: Float? = null,
    val icon: Int? = null
)

/** OpenCT video surface driven by the official Media3 Material3 Compose player with non-blocking gesture HUD. */
@Composable
internal fun OpenCtVideoStage(
    player: MediaController?, pip: Boolean, fullscreen: Boolean, isLive: Boolean,
    loading: Boolean, error: String?, mediaInfo: String, episodeLabel: String, canChooseEpisode: Boolean,
    title: String, onBack: () -> Unit,
    modifier: Modifier = Modifier, onFullscreen: () -> Unit, onPip: () -> Unit,
    onEpisodes: () -> Unit, onSwitchSource: () -> Unit, onRetry: () -> Unit,
    danmaku: List<CtDanmakuItem> = emptyList(), danmakuEnabled: Boolean = false,
    danmakuOffsetMs: Long = 0, danmakuError: String? = null,
    danmakuConfig: CtDanmakuConfig = CtDanmakuConfig(),
    onDanmaku: () -> Unit = {}, onDanmakuSettings: () -> Unit = {}, onAdMarks: () -> Unit = {},
    qualityLabel: String? = null, onQuality: () -> Unit = {}, onOfficial: (() -> Unit)? = null,
    biliAccountLabel: String? = null, onBiliAccount: (() -> Unit)? = null,
    hasNextEpisode: Boolean = false, autoplayNext: Boolean = false, onPlayNext: () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    var controls by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var aspectMode by remember { mutableStateOf(CtAspectMode.FIT) }
    var activityTick by remember { mutableIntStateOf(0) }
    var playing by remember(player) { mutableStateOf(player?.isPlaying == true) }
    var boosting by remember { mutableStateOf(false) }
    var hud by remember { mutableStateOf<CtHudState?>(null) }
    var hudTick by remember { mutableIntStateOf(0) }
    var cumulativeSeekDeltaSec by remember { mutableIntStateOf(0) }
    var seekBaseMs by remember { mutableLongStateOf(0L) }
    var seekTargetMs by remember { mutableLongStateOf(0L) }
    var autoNextCancelled by remember(title, episodeLabel) { mutableStateOf(false) }
    var nextCountdownSec by remember(title, episodeLabel) { mutableIntStateOf(0) }
    var videoWidth by remember(player) { mutableIntStateOf(player?.videoSize?.width ?: 0) }
    var videoHeight by remember(player) { mutableIntStateOf(player?.videoSize?.height ?: 0) }

    val speedState = rememberPlaybackSpeedState(player)
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                playing = player.isPlaying
                videoWidth = player.videoSize.width
                videoHeight = player.videoSize.height
            }
        }
        player?.addListener(listener)
        onDispose {
            player?.removeListener(listener)
            if (boosting) speedState.restoreOverriddenSpeed()
        }
    }
    LaunchedEffect(fullscreen) { if (!fullscreen) locked = false }
    LaunchedEffect(controls, activityTick, playing, pip, error, boosting, locked) {
        if (controls && (playing || locked) && !pip && error == null && !boosting) {
            delay(3_500)
            controls = false
        }
    }
    LaunchedEffect(hudTick) {
        if (hud != null) {
            delay(950)
            hud = null
            cumulativeSeekDeltaSec = 0
        }
    }
    LaunchedEffect(player, hasNextEpisode, autoplayNext, isLive, pip, autoNextCancelled, title, episodeLabel) {
        if (isLive || pip || !hasNextEpisode || !autoplayNext || autoNextCancelled || player == null) {
            nextCountdownSec = 0
            return@LaunchedEffect
        }
        while (true) {
            val dur = player.duration
            val pos = player.currentPosition
            if (dur > 15_000 && pos > 0 && dur - pos in 1..5_500 && player.isPlaying) {
                nextCountdownSec = (((dur - pos) + 999) / 1000).toInt().coerceIn(1, 5)
            } else {
                nextCountdownSec = 0
            }
            delay(300)
        }
    }

    val reduced = LocalReducedMotion.current
    val topBar: (@Composable BoxScope.(Player?, Boolean) -> Unit)? = if (pip) null else {
        { _, visible ->
            AnimatedVisibility(
                visible = visible && controls && !locked && !pip && error == null,
                enter = EngineMotion.overlayEnter(reduced),
                exit = EngineMotion.overlayExit(reduced)
            ) {
                Row(
                    Modifier.fillMaxWidth().background(
                        Brush.verticalGradient(listOf(Color.Black.copy(alpha = .66f), Color.Transparent))
                    )
                        .then(if (fullscreen) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)) else Modifier)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.size(EngineSpacing.MinTouchTarget).engineFocusRing(CircleShape)
                    ) {
                        Icon(painterResource(R.drawable.ic_back), "返回", tint = Color.White)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            title, color = Color.White, style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        if (episodeLabel.isNotBlank()) Text(
                            episodeLabel, color = Color.White.copy(alpha = .74f),
                            style = MaterialTheme.typography.labelSmall, maxLines = 1
                        )
                    }
                }
            }
        }
    }

    MaterialTheme(colorScheme = Dark) {
        BoxWithConstraints(modifier.background(Color.Black).clipToBounds()) {
            val stageHeight = maxHeight
            val stageWidth = maxWidth
            val aspectScaleX: Float
            val aspectScaleY: Float
            if (videoWidth > 0 && videoHeight > 0 && stageWidth.value > 0f && stageHeight.value > 0f) {
                val videoRatio = videoWidth.toFloat() / videoHeight.toFloat()
                val stageRatio = stageWidth.value / stageHeight.value
                when (aspectMode) {
                    CtAspectMode.FIT -> { aspectScaleX = 1f; aspectScaleY = 1f }
                    CtAspectMode.ZOOM -> {
                        val factor = if (videoRatio > stageRatio) videoRatio / stageRatio else stageRatio / videoRatio
                        aspectScaleX = factor.coerceIn(1f, 2.2f)
                        aspectScaleY = factor.coerceIn(1f, 2.2f)
                    }
                    CtAspectMode.STRETCH -> {
                        if (videoRatio > stageRatio) {
                            aspectScaleX = 1f
                            aspectScaleY = (videoRatio / stageRatio).coerceIn(1f, 2.2f)
                        } else {
                            aspectScaleX = (stageRatio / videoRatio).coerceIn(1f, 2.2f)
                            aspectScaleY = 1f
                        }
                    }
                }
            } else {
                aspectScaleX = 1f; aspectScaleY = 1f
            }

            // Gesture modifiers sit directly on the Player surface so top/bottom controls remain clickable.
            val gestureModifier = Modifier
                .fillMaxSize()
                .pointerInput(pip, locked, isLive, error, player) {
                    detectTapGestures(
                        onTap = {
                            controls = !controls
                            activityTick++
                        },
                        onDoubleTap = { offset ->
                            if (pip || locked || isLive || error != null || player == null) return@detectTapGestures
                            val dur = player.duration.takeIf { it > 0 } ?: return@detectTapGestures
                            val forward = offset.x > size.width * 0.5f
                            val stepSec = if (forward) 10 else -10
                            val target = (player.currentPosition + stepSec * 1_000L).coerceIn(0L, dur)
                            player.seekTo(target)
                            cumulativeSeekDeltaSec = if ((cumulativeSeekDeltaSec >= 0) == forward) cumulativeSeekDeltaSec + stepSec else stepSec
                            val sign = if (cumulativeSeekDeltaSec > 0) "+" else ""
                            hud = CtHudState(CtHudType.DOUBLE_TAP, "${sign}${cumulativeSeekDeltaSec}s")
                            hudTick++
                            activityTick++
                        },
                        onLongPress = {
                            val p = player
                            if (!pip && !locked && !isLive && error == null && p != null &&
                                p.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH)
                            ) {
                                speedState.temporarilyOverrideSpeedWith(2f)
                                boosting = true
                            }
                        },
                        onPress = {
                            tryAwaitRelease()
                            if (boosting) {
                                speedState.restoreOverriddenSpeed()
                                boosting = false
                            }
                        }
                    )
                }
                .pointerInput(pip, locked, isLive, error, player) {
                    if (pip || locked || isLive || error != null || player == null) return@pointerInput
                    var dragDeltaPx = 0f
                    detectHorizontalDragGestures(
                        onDragStart = {
                            if (boosting) {
                                speedState.restoreOverriddenSpeed()
                                boosting = false
                            }
                            dragDeltaPx = 0f
                            seekBaseMs = player.currentPosition
                            seekTargetMs = seekBaseMs
                        },
                        onDragCancel = {
                            hud = null
                            dragDeltaPx = 0f
                        },
                        onDragEnd = {
                            val dur = player.duration
                            if (dur > 0 && abs(dragDeltaPx) > 12f) {
                                player.seekTo(seekTargetMs.coerceIn(0L, dur))
                            }
                            hudTick++
                            dragDeltaPx = 0f
                        },
                        onHorizontalDrag = { change, amount ->
                            val dur = player.duration
                            if (dur <= 0 || size.width <= 1) return@detectHorizontalDragGestures
                            change.consume()
                            dragDeltaPx += amount
                            val maxSpanMs = minOf(dur, 180_000L)
                            val deltaMs = (dragDeltaPx / size.width.toFloat() * maxSpanMs).toLong()
                            seekTargetMs = (seekBaseMs + deltaMs).coerceIn(0L, dur)
                            val diffSec = ((seekTargetMs - seekBaseMs) / 1000L).toInt()
                            val sign = if (diffSec >= 0) "+" else ""
                            hud = CtHudState(
                                type = CtHudType.SEEK_DELTA,
                                label = "${playbackTime(seekTargetMs)} (${sign}${diffSec}s)",
                                progress = (seekTargetMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                            )
                            activityTick++
                        }
                    )
                }
                .pointerInput(pip, locked, fullscreen, error, activity, audioManager) {
                    if (pip || locked || error != null) return@pointerInput
                    var verticalLeft = false
                    var verticalRight = false
                    var brightnessValue = 0.5f
                    var volumeValue = 0.5f
                    var maxVol = 15
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            if (boosting) {
                                speedState.restoreOverriddenSpeed()
                                boosting = false
                            }
                            verticalLeft = offset.x < size.width * 0.35f
                            verticalRight = offset.x > size.width * 0.65f
                            if (verticalLeft && activity != null) {
                                val current = activity.window.attributes.screenBrightness
                                brightnessValue = if (current in 0f..1f) current else 0.5f
                            }
                            if (verticalRight && audioManager != null) {
                                maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                volumeValue = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol.toFloat()
                            }
                        },
                        onDragEnd = { hudTick++ },
                        onDragCancel = { hudTick++ },
                        onVerticalDrag = { change, dragAmount ->
                            if (!fullscreen && abs(dragAmount) < 4f) return@detectVerticalDragGestures
                            val delta = -dragAmount / size.height.toFloat().coerceAtLeast(1f) * 1.4f
                            if (verticalLeft && activity != null) {
                                change.consume()
                                brightnessValue = (brightnessValue + delta).coerceIn(0.05f, 1f)
                                val attrs = activity.window.attributes
                                attrs.screenBrightness = brightnessValue
                                activity.window.attributes = attrs
                                hud = CtHudState(
                                    CtHudType.BRIGHTNESS,
                                    "亮度 ${(brightnessValue * 100).roundToInt()}%",
                                    progress = brightnessValue,
                                    icon = R.drawable.ic_sun
                                )
                            } else if (verticalRight && audioManager != null) {
                                change.consume()
                                volumeValue = (volumeValue + delta).coerceIn(0f, 1f)
                                audioManager.setStreamVolume(
                                    AudioManager.STREAM_MUSIC,
                                    (volumeValue * maxVol).roundToInt().coerceIn(0, maxVol),
                                    0
                                )
                                hud = CtHudState(
                                    CtHudType.VOLUME,
                                    "音量 ${(volumeValue * 100).roundToInt()}%",
                                    progress = volumeValue,
                                    icon = R.drawable.ic_volume
                                )
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type == PointerEventType.Press) activityTick++
                        }
                    }
                }

            androidx.media3.ui.compose.material3.Player(
                player = player,
                surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                modifier = gestureModifier.graphicsLayer {
                    scaleX = aspectScaleX
                    scaleY = aspectScaleY
                },
                showControls = controls && !locked && !pip && error == null,
                topControls = topBar,
                bottomControls = { playerArg, visible ->
                    PlayerDefaults.BottomControls(
                        player = playerArg,
                        visible = visible && !locked,
                        modifier = if (fullscreen) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)) else Modifier,
                        above = { _ ->
                            if (fullscreen && stageHeight >= 240.dp && mediaInfo.isNotBlank())
                                Text(
                                    mediaInfo, color = Color.White.copy(alpha = .8f),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                        },
                        below = { _ ->
                            Row(
                                Modifier.fillMaxWidth().background(
                                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .66f)))
                                ).padding(horizontal = 10.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (fullscreen) {
                                    Row(
                                        Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (canChooseEpisode && !isLive) CtStageActionPill("选集", icon = R.drawable.ic_library, onClick = onEpisodes)
                                        if (!isLive) {
                                            if (qualityLabel != null) CtStageActionPill(qualityLabel, active = true, icon = R.drawable.ic_quality, onClick = onQuality)
                                            CtStageActionPill("换源", icon = R.drawable.ic_refresh, onClick = onSwitchSource)
                                            CtStageActionPill(if (danmakuEnabled) "弹幕开" else "弹幕", active = danmakuEnabled, icon = R.drawable.ic_messages, onClick = onDanmaku)
                                            CtStageActionPill("弹幕设置", onClick = onDanmakuSettings)
                                            CtStageActionPill("广告", icon = R.drawable.ic_clock, onClick = onAdMarks)
                                        }
                                        CtStageActionPill(aspectMode.label, icon = R.drawable.ic_aspect_ratio) {
                                            val entries = CtAspectMode.entries
                                            aspectMode = entries[(aspectMode.ordinal + 1) % entries.size]
                                        }
                                    }
                                } else {
                                    Spacer(Modifier.weight(1f))
                                }
                                PlaybackSpeedToggleButton(
                                    playerArg,
                                    speedSelection = listOf(.5f, .75f, 1f, 1.25f, 1.5f, 2f, 3f)
                                )
                                CtStageActionPill("小窗", onClick = onPip)
                                IconButton(
                                    onClick = onFullscreen,
                                    modifier = Modifier.size(EngineSpacing.MinTouchTarget).engineFocusRing(CircleShape)
                                ) {
                                    Icon(
                                        painterResource(if (fullscreen) R.drawable.ic_minimize else R.drawable.ic_maximize),
                                        if (fullscreen) "退出全屏" else "全屏", tint = Color.White
                                    )
                                }
                            }
                        }
                    )
                },
                errorOverlay = { _ ->
                    if (error != null) OpenCtVideoOverlay(Modifier.align(Alignment.Center).padding(16.dp)) {
                        Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(error, color = Color.White)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                                TextButton(onClick = onRetry) { Text("重试") }
                                if (!isLive) TextButton(onClick = onSwitchSource) { Text("换源") }
                                if (biliAccountLabel != null && onBiliAccount != null) {
                                    TextButton(onClick = onBiliAccount) { Text(biliAccountLabel) }
                                }
                                onOfficial?.let { action -> TextButton(onClick = action) { Text("官方打开") } }
                            }
                        }
                    }
                }
            )

            if (!pip) CtDanmakuOverlay(
                comments = danmaku,
                player = player,
                enabled = danmakuEnabled,
                offsetMs = danmakuOffsetMs,
                config = danmakuConfig,
                fullscreen = fullscreen,
                modifier = Modifier.fillMaxSize().padding(
                    top = if (fullscreen) 24.dp else 6.dp,
                    bottom = if (fullscreen) 32.dp else 8.dp
                )
            )

            // Position danmaku error below the top bar so it never obstructs the back button.
            danmakuError?.let { message ->
                Surface(
                    color = Color.Black.copy(alpha = .66f),
                    contentColor = Color.White,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.align(Alignment.TopStart).padding(
                        top = if (fullscreen) 64.dp else 54.dp,
                        start = 16.dp
                    )
                ) {
                    Text(
                        message,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Fullscreen lock toggle on the right edge.
            AnimatedVisibility(
                visible = fullscreen && !pip && controls && error == null,
                enter = EngineMotion.overlayEnter(reduced),
                exit = EngineMotion.overlayExit(reduced),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End))
                    .padding(end = 16.dp)
            ) {
                Surface(
                    onClick = { locked = !locked; controls = true; activityTick++ },
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = if (locked) .78f else .52f),
                    contentColor = Color.White,
                    modifier = Modifier.size(EngineSpacing.MinTouchTarget).engineFocusRing(CircleShape)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painterResource(if (locked) R.drawable.ic_lock else R.drawable.ic_unlock),
                            contentDescription = if (locked) "解锁屏幕" else "锁定屏幕防误触",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Center gesture HUD (seek preview / double-tap / brightness / volume).
            AnimatedVisibility(
                visible = hud != null && !pip,
                enter = EngineMotion.overlayEnter(reduced),
                exit = EngineMotion.overlayExit(reduced),
                modifier = Modifier.align(Alignment.Center)
            ) {
                hud?.let { state ->
                    Surface(
                        color = Color.Black.copy(alpha = .74f),
                        contentColor = Color.White,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            Modifier.padding(horizontal = 18.dp, vertical = 12.dp).widthIn(min = 124.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                state.icon?.let { iconRes ->
                                    Icon(painterResource(iconRes), null, Modifier.size(18.dp), tint = Color.White)
                                }
                                Text(state.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            }
                            state.progress?.let { ratio ->
                                LinearProgressIndicator(
                                    progress = { ratio.coerceIn(0f, 1f) },
                                    modifier = Modifier.width(120.dp).height(4.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = Color.White.copy(alpha = .24f)
                                )
                            }
                        }
                    }
                }
            }

            // 2x long-press boost pill.
            AnimatedVisibility(
                visible = boosting && !pip,
                enter = EngineMotion.overlayEnter(reduced),
                exit = EngineMotion.overlayExit(reduced),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = if (fullscreen) 64.dp else 14.dp)
            ) {
                Surface(color = Color.Black.copy(alpha = .72f), contentColor = Color.White, shape = CircleShape) {
                    Text(
                        "2× 快进中",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            // Auto-next 5-second countdown floating card near episode end.
            AnimatedVisibility(
                visible = nextCountdownSec > 0 && !pip && !locked && error == null,
                enter = EngineMotion.overlayEnter(reduced),
                exit = EngineMotion.overlayExit(reduced),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = if (fullscreen) 88.dp else 56.dp)
            ) {
                Surface(
                    color = Color.Black.copy(alpha = .78f),
                    contentColor = Color.White,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("${nextCountdownSec}s 后播放下一集", style = MaterialTheme.typography.labelMedium)
                        TextButton(onClick = onPlayNext, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                            Text("立即", color = MaterialTheme.colorScheme.primary)
                        }
                        TextButton(onClick = { autoNextCancelled = true }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                            Text("取消", color = Color.White.copy(alpha = .76f))
                        }
                    }
                }
            }

            if (loading && error == null) {
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun CtStageActionPill(
    label: String,
    active: Boolean = false,
    icon: Int? = null,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier.defaultMinSize(minHeight = EngineSpacing.MinTouchTarget),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            onClick = onClick,
            interactionSource = interaction,
            modifier = Modifier.engineFocusRing(CircleShape).enginePressScale(interaction, 0.96f),
            shape = CircleShape,
            color = if (active) Color.White.copy(alpha = .28f) else Color.White.copy(alpha = .14f),
            contentColor = Color.White
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                icon?.let { Icon(painterResource(it), null, Modifier.size(14.dp)) }
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}
