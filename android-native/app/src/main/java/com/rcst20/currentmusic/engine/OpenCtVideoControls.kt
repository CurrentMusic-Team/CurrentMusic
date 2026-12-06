@file:OptIn(
    androidx.media3.common.util.UnstableApi::class,
    androidx.media3.common.util.ExperimentalApi::class
)
package com.rcst20.currentmusic.engine

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import androidx.media3.ui.compose.material3.PlayerDefaults
import androidx.media3.ui.compose.material3.buttons.PlaybackSpeedToggleButton
import kotlinx.coroutines.delay

/** OpenCT video surface driven by the official Media3 Material3 Compose player. */
@Composable
internal fun OpenCtVideoStage(
    player: MediaController?, pip: Boolean, fullscreen: Boolean, isLive: Boolean,
    loading: Boolean, error: String?, mediaInfo: String, episodeLabel: String, canChooseEpisode: Boolean,
    title: String, onBack: () -> Unit,
    modifier: Modifier = Modifier, onFullscreen: () -> Unit, onPip: () -> Unit,
    onEpisodes: () -> Unit, onSwitchSource: () -> Unit, onRetry: () -> Unit
) {
    var controls by remember { mutableStateOf(true) }
    var activity by remember { mutableIntStateOf(0) }
    var playing by remember(player) { mutableStateOf(player?.isPlaying == true) }
    val interaction = remember { MutableInteractionSource() }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) { playing = player.isPlaying }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    LaunchedEffect(controls, activity, playing, pip, error) {
        if (controls && playing && !pip && error == null) {
            delay(3_500)
            controls = false
        }
    }
    val topBar: (@Composable BoxScope.(Player?, Boolean) -> Unit)? = if (pip) null else {
        { _, visible ->
            AnimatedVisibility(visible = visible && controls && !pip && error == null, enter = fadeIn(), exit = fadeOut()) {
                Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(
                    Color.Black.copy(alpha = .62f), Color.Transparent)))
                    .then(if (fullscreen) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)) else Modifier)
                    .padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_back), "返回", tint = Color.White)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (episodeLabel.isNotBlank()) Text(episodeLabel, color = Color.White.copy(alpha = .72f),
                            style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
        }
    }
    MaterialTheme(colorScheme = Dark) {
        BoxWithConstraints(modifier.background(Color.Black)) {
            val stageHeight = maxHeight
            androidx.media3.ui.compose.material3.Player(
                player = player,
                surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                modifier = Modifier.fillMaxSize().clickable(
                    interactionSource = interaction, indication = null
                ) { controls = !controls }.pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type == PointerEventType.Press) activity++
                        }
                    }
                },
                showControls = controls && !pip && error == null,
                topControls = topBar,
                bottomControls = { playerArg, visible ->
                    PlayerDefaults.BottomControls(
                        player = playerArg,
                        visible = visible,
                        modifier = if (fullscreen) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)) else Modifier,
                        above = { _ ->
                            if (fullscreen && stageHeight >= 240.dp && mediaInfo.isNotBlank())
                                Text(mediaInfo, color = Color.White.copy(alpha = .8f), style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                        },
                        below = { _ ->
                            Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(
                                Color.Transparent, Color.Black.copy(alpha = .55f))))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                                verticalAlignment = Alignment.CenterVertically) {
                                if (fullscreen) {
                                    if (canChooseEpisode && !isLive) TextButton(onClick = onEpisodes) { Text("选集") }
                                    if (!isLive) TextButton(onClick = onSwitchSource) { Text("换源") }
                                }
                                PlaybackSpeedToggleButton(playerArg,
                                    speedSelection = listOf(.5f, .75f, 1f, 1.25f, 1.5f, 2f, 3f))
                                TextButton(onClick = onPip) { Text("小窗") }
                                IconButton(onClick = onFullscreen) {
                                    Icon(painterResource(if (fullscreen) R.drawable.ic_minimize else R.drawable.ic_maximize),
                                        if (fullscreen) "退出全屏" else "全屏", tint = Color.White)
                                }
                            }
                        })
                },
                errorOverlay = { _ ->
                    if (error != null) OpenCtVideoOverlay(Modifier.align(Alignment.Center).padding(16.dp)) {
                        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(error, color = Color.White)
                            Row {
                                TextButton(onClick = onRetry) { Text("重试") }
                                if (!isLive) TextButton(onClick = onSwitchSource) { Text("换源") }
                            }
                        }
                    }
                }
            )
            if (loading && error == null) {
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            }
        }
    }
}
