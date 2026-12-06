@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package com.rcst20.currentmusic.engine

import android.os.Build
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.text.CueGroup
import androidx.media3.session.MediaController
import androidx.media3.ui.SubtitleView
import androidx.media3.ui.compose.ContentFrame
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect

private data class CtVideoClock(
    val mediaId: String = "", val connected: Boolean = false, val hasMedia: Boolean = false,
    val playing: Boolean = false, val wantsPlay: Boolean = false, val position: Long = 0,
    val duration: Long = 0, val speed: Float = 1f, val seekable: Boolean = false,
    val previous: Boolean = false, val next: Boolean = false, val canChangeSpeed: Boolean = false
)

private fun MediaController?.videoClock(): CtVideoClock {
    if (this == null || !isConnected) return CtVideoClock()
    val knownDuration = duration.coerceAtLeast(0)
    return CtVideoClock(currentMediaItem?.mediaId.orEmpty(), true, currentMediaItem != null,
        isPlaying, playWhenReady && playbackState != Player.STATE_ENDED, currentPosition.coerceAtLeast(0), knownDuration, playbackParameters.speed,
        knownDuration > 0 && isCurrentMediaItemSeekable && isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM),
        hasPreviousMediaItem() && isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM),
        hasNextMediaItem() && isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM),
        isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH))
}

/** One Compose control layer. Only the video background handles gestures; buttons are above it. */
@Composable
internal fun OpenCtVideoStage(
    player: MediaController?, pip: Boolean, fullscreen: Boolean, isLive: Boolean,
    loading: Boolean, error: String?, episodeLabel: String, canChooseEpisode: Boolean,
    modifier: Modifier = Modifier, onFullscreen: () -> Unit, onPip: () -> Unit,
    onEpisodes: () -> Unit, onSwitchSource: () -> Unit, onRetry: () -> Unit
) {
    var clock by remember(player) { mutableStateOf(player.videoClock()) }
    var cues by remember(player) { mutableStateOf(CueGroup.EMPTY_TIME_ZERO) }
    var visible by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    var rates by remember { mutableStateOf(false) }
    var scrubbing by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }
    var restoreSpeed by remember(player) { mutableStateOf<Float?>(null) }
    var activity by remember { mutableIntStateOf(0) }
    val accessibility = LocalAccessibilityManager.current
    val hideAfter = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        accessibility?.calculateRecommendedTimeoutMillis(4000, containsIcons = true,
            containsText = true, containsControls = true) ?: 4000L
    else 4000L
    fun interact() { visible = true; activity++ }
    fun toggleControls() { visible = !visible; activity++ }
    fun seekBy(delta: Long) {
        val latest = player.videoClock()
        if (!isLive && latest.seekable && latest.mediaId == clock.mediaId)
            player?.seekTo((latest.position + delta).coerceIn(0, latest.duration))
        interact()
    }
    fun togglePlayback() {
        val latest = player.videoClock()
        if (!latest.hasMedia) return
        if (latest.wantsPlay) player?.pause() else {
            if (player?.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player?.play()
        }
        interact()
    }
    DisposableEffect(player) {
        val controller = player
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) { clock = controller.videoClock() }
            override fun onCues(cueGroup: CueGroup) { cues = cueGroup }
        }
        player?.addListener(listener)
        if (player?.isConnected == true && player.isCommandAvailable(Player.COMMAND_GET_TEXT)) cues = player.currentCues
        onDispose {
            restoreSpeed?.let { original ->
                if (controller?.isConnected == true && controller.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH)) controller.setPlaybackSpeed(original)
            }
            player?.removeListener(listener)
        }
    }
    LaunchedEffect(player, pip) {
        while (true) { clock = player.videoClock(); delay(if (pip) 1000 else 400) }
    }
    LaunchedEffect(clock.mediaId, pip, error) { visible = true; menu = false; rates = false; scrubbing = false }
    LaunchedEffect(visible, clock.playing, pip, error, scrubbing, holding, menu, rates, activity, hideAfter) {
        if (visible && clock.playing && !pip && error == null && !scrubbing && !holding && !menu && !rates) {
            delay(hideAfter); visible = false
        }
    }
    BoxWithConstraints(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        // Always compose the surface, including before the controller connects.
        ContentFrame(player, Modifier.fillMaxSize())
        AndroidView(factory = { ctx -> SubtitleView(ctx).apply {
            setUserDefaultStyle(); setUserDefaultTextSize()
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        } }, update = { it.setCues(cues.cues) }, modifier = Modifier.fillMaxSize())
        if (!pip) {
            // This sibling is BELOW all buttons, sliders and menus in hit testing and drawing order.
            Box(Modifier.matchParentSize().pointerInput(player, clock.mediaId, isLive) {
                coroutineScope {
                    detectTapGestures(onTap = { toggleControls() }, onDoubleTap = { point ->
                        seekBy(if (point.x < size.width / 2) -10_000 else 10_000)
                    }, onPress = {
                        val controller = player
                        val media = controller?.currentMediaItem?.mediaId
                        val original = controller?.playbackParameters?.speed ?: 1f
                        var accelerated = false
                        val held = launch {
                            delay(viewConfiguration.longPressTimeoutMillis)
                            if (controller?.isConnected == true && controller.currentMediaItem?.mediaId == media &&
                                controller.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH)) {
                                restoreSpeed = original
                                controller.setPlaybackSpeed(3f); accelerated = true; holding = true
                            }
                        }
                        try { tryAwaitRelease() } finally {
                            held.cancel()
                            if (accelerated && controller?.isConnected == true &&
                                controller.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH)) controller.setPlaybackSpeed(original)
                            restoreSpeed = null; holding = false
                        }
                    })
                }
            }.semantics {
                role = Role.Button
                contentDescription = "视频画面"
                onClick(label = if (visible) "隐藏播放控制" else "显示播放控制") { toggleControls(); true }
            }.onKeyEvent { event ->
                if (event.type != KeyEventType.KeyUp) false else when (event.key) {
                    Key.Enter, Key.DirectionCenter -> { toggleControls(); true }
                    Key.DirectionLeft -> { seekBy(-10_000); true }
                    Key.DirectionRight -> { seekBy(10_000); true }
                    Key.Spacebar -> { togglePlayback(); true }
                    else -> false
                }
            }.focusable())
            if (holding) Surface(Modifier.align(Alignment.TopCenter).padding(12.dp), color = Color.Black.copy(alpha = .75f),
                contentColor = Color.White, shape = CircleShape) { Text("3× 快进中", Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) }
            if (visible && error == null) MaterialTheme(colorScheme = Dark) {
                val stageHeight = maxHeight
                val stageWidth = maxWidth
                val smallHeight = stageHeight < 168.dp
                val compact = stageWidth < 420.dp || stageHeight < 260.dp
                Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
                    Color.Black.copy(alpha = .26f), Color.Transparent, Color.Black.copy(alpha = .85f))))
                    .padding(horizontal = 10.dp, vertical = 4.dp)) {
                    if (stageHeight >= 260.dp) Text(episodeLabel, style = MaterialTheme.typography.labelLarge,
                        color = Color.White, modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp))
                    if (!smallHeight) Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (!compact && !isLive) IconButton(onClick = { player?.seekToPreviousMediaItem(); interact() }, enabled = clock.previous) {
                            Icon(painterResource(R.drawable.ic_previous), "上一集")
                        }
                        if (!isLive) FilledTonalIconButton(onClick = { seekBy(-10_000) }, enabled = !isLive && clock.seekable, modifier = Modifier.size(48.dp).semantics { contentDescription = "快退 10 秒" }) { Text("−10") }
                        FilledIconButton(onClick = { togglePlayback() }, enabled = clock.hasMedia,
                            modifier = Modifier.size(56.dp).semantics { contentDescription = if (clock.wantsPlay) "暂停" else "播放" }) {
                            if (loading && clock.wantsPlay) CircularProgressIndicator(Modifier.size(26.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                            else Icon(painterResource(if (clock.wantsPlay) R.drawable.ic_pause else R.drawable.ic_play), null, Modifier.size(28.dp))
                        }
                        if (!isLive) FilledTonalIconButton(onClick = { seekBy(10_000) }, enabled = !isLive && clock.seekable, modifier = Modifier.size(48.dp).semantics { contentDescription = "快进 10 秒" }) { Text("+10") }
                        if (!compact && !isLive) IconButton(onClick = { player?.seekToNextMediaItem(); interact() }, enabled = clock.next) {
                            Icon(painterResource(R.drawable.ic_next), "下一集")
                        }
                    }
                    if (!isLive) CtVideoSeek(clock, player, { scrubbing = it; interact() })
                    else Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (smallHeight) IconButton(onClick = { togglePlayback() }, enabled = clock.hasMedia) {
                            Icon(painterResource(if (clock.wantsPlay) R.drawable.ic_pause else R.drawable.ic_play), if (clock.wantsPlay) "暂停" else "播放")
                        }
                        Text(if (isLive) "直播" else "${ctTime(clock.position / 1000)} / ${if (clock.duration > 0) ctTime(clock.duration / 1000) else "—:—"}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = Color.White,
                            maxLines = 1, modifier = Modifier.weight(1f).padding(start = 4.dp))
                        if (stageWidth >= 360.dp) TextButton(onClick = { rates = true; interact() }, enabled = clock.canChangeSpeed,
                            contentPadding = PaddingValues(horizontal = 8.dp)) { Text("${clock.speed}×") }
                        Box {
                            IconButton(onClick = { menu = true; interact() }) { Icon(painterResource(R.drawable.ic_more), "播放选项") }
                            DropdownMenu(menu, { menu = false; interact() }) {
                                DropdownMenuItem(text = { Text("倍速 · ${clock.speed}×") }, enabled = clock.canChangeSpeed,
                                    onClick = { menu = false; rates = true; interact() })
                                if (!isLive) {
                                    DropdownMenuItem(text = { Text("选集") }, enabled = canChooseEpisode && clock.connected, onClick = { menu = false; interact(); onEpisodes() })
                                    DropdownMenuItem(text = { Text("上一集") }, enabled = clock.previous, onClick = { menu = false; player?.seekToPreviousMediaItem(); interact() })
                                    DropdownMenuItem(text = { Text("下一集") }, enabled = clock.next, onClick = { menu = false; player?.seekToNextMediaItem(); interact() })
                                    DropdownMenuItem(text = { Text("换源") }, onClick = { menu = false; onSwitchSource() })
                                }
                                DropdownMenuItem(text = { Text("画中画") }, enabled = clock.hasMedia, onClick = { menu = false; onPip() })
                            }
                        }
                        IconButton(onClick = { interact(); onFullscreen() }) {
                            Icon(painterResource(if (fullscreen) R.drawable.ic_minimize else R.drawable.ic_maximize), if (fullscreen) "退出全屏" else "全屏")
                        }
                    }
                }
            }
            if (!visible && error == null) IconButton(onClick = { interact() }, modifier = Modifier.align(Alignment.BottomEnd)
                .padding(6.dp).background(Color.Black.copy(alpha = .55f), CircleShape)) {
                Icon(painterResource(R.drawable.ic_more), "显示播放控制", tint = Color.White)
            }
            if (loading && (!visible || !clock.hasMedia) && error == null) CircularProgressIndicator(color = Color.White)
            if (error != null) OpenCtVideoOverlay(Modifier.align(Alignment.BottomCenter).padding(12.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(error, color = Color.White)
                    Row {
                        TextButton(onClick = onRetry) { Text("重试") }
                        if (!isLive) TextButton(onClick = onSwitchSource) { Text("换源") }
                    }
                }
            }
        }
    }
    if (rates && !pip) MaterialTheme(colorScheme = Dark) {
        AlertDialog(onDismissRequest = { rates = false; interact() }, title = { Text("播放倍速") }, text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) { listOf(.5f, .75f, 1f, 1.25f, 1.5f, 2f, 3f).forEach { rate ->
                TextButton(enabled = clock.canChangeSpeed, onClick = { player?.setPlaybackSpeed(rate); rates = false; interact() }, modifier = Modifier.fillMaxWidth()) {
                    Text("${if (clock.speed == rate) "✓  " else ""}${rate}×")
                }
            } }
        }, confirmButton = { TextButton(onClick = { rates = false; interact() }) { Text("关闭") } })
    }
}

@Composable
private fun CtVideoSeek(clock: CtVideoClock, player: MediaController?, interaction: (Boolean) -> Unit) {
    key(clock.mediaId) {
        var preview by remember { mutableStateOf<Float?>(null) }
        val input = remember { MutableInteractionSource() }
        LaunchedEffect(input) { input.interactions.collect { if (it is DragInteraction.Cancel) { preview = null; interaction(false) } } }
        DisposableEffect(Unit) { onDispose { interaction(false) } }
        val enabled = clock.seekable
        val range = clock.duration.toFloat().coerceAtLeast(1f)
        Column {
            if (preview != null) Text(ctTime(preview!!.toLong() / 1000), style = MaterialTheme.typography.labelSmall,
                color = Color.White, modifier = Modifier.align(Alignment.CenterHorizontally))
            Slider(value = if (clock.duration > 0) (preview ?: clock.position.toFloat()).coerceIn(0f, range) else 0f, valueRange = 0f..range,
                enabled = enabled, interactionSource = input, onValueChange = { preview = it; interaction(true) },
                onValueChangeFinished = {
                    val target = preview
                    val current = player.videoClock()
                    if (enabled && target != null && current.seekable && current.mediaId == clock.mediaId)
                        player?.seekTo(target.toLong().coerceIn(0, current.duration))
                    preview = null; interaction(false)
                }, modifier = Modifier.fillMaxWidth().height(40.dp).semantics {
                    contentDescription = "视频播放进度"
                    stateDescription = "${ctTime(clock.position / 1000)} / ${if (clock.duration > 0) ctTime(clock.duration / 1000) else "时长未知"}"
                })
        }
    }
}
