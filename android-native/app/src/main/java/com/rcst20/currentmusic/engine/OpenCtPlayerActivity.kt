@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package com.rcst20.currentmusic.engine

import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.*
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class OpenCtPlayerActivity : ComponentActivity() {
    private var controller: MediaController? = null
    private var pip by mutableStateOf(false)
    private lateinit var tv: OpenCtViewModel
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as EngineApplication
        tv = ViewModelProvider(app, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[OpenCtViewModel::class.java]
        (app.runtime).setPlaying(false)
        setContent {
            val prefs = remember { getSharedPreferences("engine_style", MODE_PRIVATE) }
            val choice = prefs.getString("theme", "SYSTEM")
            val dark = choice == "DARK" || (choice != "LIGHT" && androidx.compose.foundation.isSystemInDarkTheme())
            MaterialTheme(colorScheme = if (dark) Dark else Light, shapes = EngineShapes, typography = EngineTypography) {
                CtPlayerPage(tv, intent, pip, playerReady = { controller = it }, finish = { controller?.pause(); finish() },
                    pictureInPicture = ::enterPip, activity = this)
            }
        }
    }
    private fun enterPip() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        if (controller?.currentMediaItem == null) return
        runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()) }
    }
    override fun onUserLeaveHint() { super.onUserLeaveHint(); if (controller?.isPlaying == true) enterPip() }
    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pip = isInPictureInPictureMode
    }
    override fun onStop() {
        super.onStop()
        if (pip && !isInPictureInPictureMode) controller?.pause()
    }
    override fun onDestroy() { if (isFinishing) tv.pauseVideo(); controller = null; super.onDestroy() }
    companion object {
        internal fun open(context: Context, video: CtVideo, index: Int, position: Long, owner: Long) {
            context.startActivity(Intent(context, OpenCtPlayerActivity::class.java).putExtra("video", video.toJson().toString())
                .putExtra("index", index).putExtra("position", position).putExtra("owner", owner))
        }
        internal fun openLive(context: Context, channel: CtChannel, owner: Long) {
            context.startActivity(Intent(context, OpenCtPlayerActivity::class.java)
                .putExtra("video", CtVideo("__live__", channel.url, channel.name, channel.logo, channel.group).toJson().toString())
                .putExtra("live", channel.url).putExtra("owner", owner))
        }
    }
}

@Composable
private fun CtPlayerPage(tv: OpenCtViewModel, launch: Intent, pip: Boolean, playerReady: (MediaController?) -> Unit,
    finish: () -> Unit, pictureInPicture: () -> Unit, activity: ComponentActivity) {
    val state by tv.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var player by remember { mutableStateOf<MediaController?>(null) }
    var view by remember { mutableStateOf<PlayerView?>(null) }
    var detail by remember { mutableStateOf<CtDetail?>(null) }
    var current by remember { mutableStateOf<CtVideo?>(null) }
    var index by remember { mutableIntStateOf(0) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf("画质未知 · 音质未知") }
    var fullscreen by rememberSaveable { mutableStateOf(tv.setting("startFullscreen", false)) }
    var episodes by rememberSaveable { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var speed by remember { mutableFloatStateOf(1f) }
    var owner by remember { mutableLongStateOf(launch.getLongExtra("owner", state.owner)) }
    val isLive = current?.source == "__live__"
    val close = { if (fullscreen && !pip) fullscreen = false else finish() }
    BackHandler(onBack = close)
    LaunchedEffect(state.owner) { if (state.owner != owner || state.owner <= 0) finish() }
    LaunchedEffect(retry) {
        loading = true; error = null
        try {
            val future = MediaController.Builder(context, SessionToken(context, ComponentName(context, OpenCtPlaybackService::class.java))).buildAsync()
            val connected = suspendCancellableCoroutine<MediaController> { next ->
                next.invokeOnCancellation { MediaController.releaseFuture(future) }
                future.addListener({ try { if (next.isActive) next.resume(future.get()) } catch (e: Exception) { if (next.isActive) next.resumeWithException(e) } }, ContextCompat.getMainExecutor(context))
            }
            player = connected; playerReady(connected)
            val requested = launch.getStringExtra("video")?.let { CtVideo.parse(JSONObject(it)) }
            val existing = connected.currentMediaItem?.mediaMetadata?.extras
            if (requested == null && existing == null) throw IllegalStateException("播放会话已结束，请重新选择影片")
            val video = requested ?: CtVideo.parse(JSONObject(existing!!.getString("video").orEmpty()))
            current = video
            val selected = launch.getIntExtra("index", -1)
            val currentVideo = existing?.getString("video")?.let { CtVideo.parse(JSONObject(it)) }
            if (currentVideo?.key != video.key || (selected >= 0 && connected.currentMediaItemIndex != selected) || retry > 0) {
                val data = if (video.source == "__live__") CtDetail(video, listOf(launch.getStringExtra("live") ?: video.id), "") else tv.detail(video)
                detail = data
                require(data.episodes.isNotEmpty()) { "该影片没有播放地址，请更换来源" }
                val start = selected.coerceIn(0, data.episodes.lastIndex)
                val items = data.episodes.mapIndexed { i, url -> ctMediaItem(data.video, url, i, owner) }
                connected.setMediaItems(items, start, launch.getLongExtra("position", 0).coerceAtLeast(0)); connected.prepare(); connected.play()
            } else {
                if (video.source != "__live__") detail = tv.detail(video)
                connected.play()
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { loading = false; error = e.message ?: "播放器连接失败，请重试" }
    }
    DisposableEffect(player) {
        val p = player
        var failedOver = ""
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                index = player.currentMediaItemIndex.coerceAtLeast(0); playing = player.isPlaying
                loading = player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_IDLE && player.playerError == null
                player.currentMediaItem?.mediaMetadata?.extras?.getString("video")?.let { raw -> current = runCatching { CtVideo.parse(JSONObject(raw)) }.getOrNull() }
                if (player.playbackState == Player.STATE_READY) error = null
                val audio = player.currentTracks.selectedAudio()
                val size = player.videoSize
                info = (if (size.width > 0 && size.height > 0) "${size.width} × ${size.height}" else "画质未知") + " · " +
                    (audio?.sampleMimeType ?: "音频编码未知") +
                    (audio?.sampleRate?.takeIf { it > 0 }?.let { " · ${it / 1000.0} kHz" } ?: "") +
                    (audio?.channelCount?.takeIf { it > 0 }?.let { " · $it 声道" } ?: "")
            }
            override fun onPlayerError(failure: PlaybackException) {
                val item = p?.currentMediaItem
                val raw = item?.mediaMetadata?.extras?.getString("raw")?.toHttpUrlOrNull()
                if (p != null && item != null && failedOver != item.mediaId && raw?.isHttps == true) {
                    failedOver = item.mediaId
                    val pos = p.currentPosition
                    p.replaceMediaItem(p.currentMediaItemIndex, item.buildUpon().setUri(raw.toString()).build())
                    p.seekTo(pos); p.prepare(); p.play()
                    error = "代理播放失败，正在尝试直连…"
                } else { error = "播放失败，请重试或更换来源"; loading = false }
            }
        }
        p?.addListener(listener)
        onDispose { p?.removeListener(listener); p?.release() }
    }
    LaunchedEffect(player) { while (true) { player?.let { position = it.currentPosition.coerceAtLeast(0); duration = it.duration.coerceAtLeast(0) }; delay(500) } }
    val lightSystemBars = !fullscreen && !pip && MaterialTheme.colorScheme.background.luminance() > .5f
    SideEffect {
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        bars.isAppearanceLightStatusBars = lightSystemBars
        bars.isAppearanceLightNavigationBars = lightSystemBars
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (fullscreen || pip) bars.hide(WindowInsetsCompat.Type.systemBars()) else bars.show(WindowInsetsCompat.Type.systemBars())
        if (playing) activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    DisposableEffect(Unit) { onDispose {
        view?.player = null
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).show(WindowInsetsCompat.Type.systemBars())
    } }
    OpenCtPlayerSurface(immersive = fullscreen || pip) {
        Column(Modifier.fillMaxSize()
            .then(if (pip) Modifier else Modifier.windowInsetsPadding(WindowInsets.safeDrawing))) {
            if (!pip) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = close) { Icon(painterResource(R.drawable.ic_back), "返回", tint = if (fullscreen) Color.White else MaterialTheme.colorScheme.onSurface) }
                Text(current?.title ?: "OpenCT 播放", modifier = Modifier.weight(1f), maxLines = 1, color = if (fullscreen) Color.White else MaterialTheme.colorScheme.onSurface)
                TextButton(onClick = { fullscreen = !fullscreen }) { Text(if (fullscreen) "退出全屏" else "全屏") }
                TextButton(onClick = pictureInPicture, enabled = player != null) { Text("小窗") }
            }
            Box(Modifier.fillMaxWidth().then(if (fullscreen || pip) Modifier.weight(1f) else Modifier.aspectRatio(16f / 9)).background(Color.Black), contentAlignment = Alignment.Center) {
                AndroidView(factory = { ctx -> PlayerView(ctx).apply {
                    this.player = player; keepScreenOn = true; controllerAutoShow = true
                    setShowNextButton(true); setShowPreviousButton(true); setShowFastForwardButton(true); setShowRewindButton(true)
                    view = this
                } }, update = { it.player = player; it.useController = !pip }, modifier = Modifier.fillMaxSize())
                if (!pip) Box(Modifier.fillMaxWidth().fillMaxHeight(.62f).align(Alignment.TopCenter).pointerInput(player) {
                    coroutineScope {
                        detectTapGestures(onTap = { view?.showController() }, onDoubleTap = { point ->
                            player?.let { p -> p.seekTo((p.currentPosition + if (point.x < size.width / 2) -10_000 else 10_000).coerceAtLeast(0)) }
                        }, onPress = {
                            val p = player; val previous = p?.playbackParameters?.speed ?: 1f
                            val hold = launch { delay(viewConfiguration.longPressTimeoutMillis); p?.setPlaybackSpeed(3f) }
                            try { tryAwaitRelease() } finally { hold.cancel(); if (p?.isConnected == true) p.setPlaybackSpeed(previous) }
                        })
                    }
                })
                if (loading) CircularProgressIndicator(color = Color.White)
                if (error != null) OpenCtVideoOverlay(modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp)) {
                    Column(Modifier.padding(8.dp)) {
                        Text(error!!, color = Color.White)
                        Row { TextButton(onClick = { player?.prepare(); player?.play(); if (player == null) retry++ }) { Text("重试") }
                            if (!isLive) TextButton(onClick = { tv.switchIndex = index; tv.switchQuery = current?.title.orEmpty(); finish() }) { Text("换源") } }
                    }
                }
            }
            if (!pip && !fullscreen) Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(info, style = MaterialTheme.typography.bodySmall)
                Text("${ctTime(position / 1000)} / ${ctTime(duration / 1000)}", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { player?.seekToPreviousMediaItem() }, enabled = index > 0) { Text("上一集") }
                    Button(onClick = { if (playing) player?.pause() else player?.play() }, enabled = player != null) { Text(if (playing) "暂停" else "播放") }
                    OutlinedButton(onClick = { player?.seekToNextMediaItem() }, enabled = player?.hasNextMediaItem() == true) { Text("下一集") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { val rates = listOf(.75f, 1f, 1.25f, 1.5f, 2f); speed = rates[(rates.indexOf(speed) + 1) % rates.size]; player?.setPlaybackSpeed(speed) }) { Text("${speed}× 倍速") }
                    TextButton(onClick = { episodes = true }, enabled = !isLive && detail != null) { Text("选集") }
                    current?.takeIf { !isLive }?.let { video ->
                        TextButton(onClick = { tv.toggleFavorite(video) }) { Text(if (tv.store?.entry("favorites", video.key) != null) "已收藏" else "收藏") }
                        TextButton(onClick = { tv.switchIndex = index; tv.switchQuery = video.title; finish() }) { Text("换源") }
                    }
                }
                if (!isLive) Text("第 ${index + 1} / ${detail?.episodes?.size ?: player?.mediaItemCount ?: 0} 集 · ${current?.sourceName.orEmpty()}")
                Text("双击视频左右快退 / 快进 10 秒，长按 3 倍速。", style = MaterialTheme.typography.bodySmall)
                detail?.description?.takeIf(String::isNotBlank)?.let { Text(it) }
            }
            if (!pip && fullscreen) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                TextButton(onClick = { episodes = true }, enabled = !isLive) { Text("选集") }
                TextButton(onClick = { speed = if (speed >= 2f) .75f else speed + .25f; player?.setPlaybackSpeed(speed) }) { Text("${speed}×") }
            }
        }
        if (episodes && detail != null) AlertDialog(onDismissRequest = { episodes = false }, title = { Text("选择集数") },
            text = { LazyVerticalGrid(GridCells.Adaptive(80.dp), modifier = Modifier.heightIn(max = 420.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(detail!!.episodes.size) { i -> FilterChip(i == index, { player?.seekTo(i, 0); player?.play(); episodes = false }, { Text("第 ${i + 1} 集") }) }
            } }, confirmButton = { TextButton(onClick = { episodes = false }) { Text("关闭") } })
    }
}

private fun ctMediaItem(video: CtVideo, url: String, index: Int, owner: Long): MediaItem {
    val extras = Bundle().apply { putString("video", video.toJson().toString()); putInt("index", index); putLong("owner", owner); putString("raw", url) }
    return MediaItem.Builder().setMediaId("${video.key}/$index").setUri(OpenCtApi.proxy(url))
        .apply { if (url.contains(".m3u8", true)) setMimeType(MimeTypes.APPLICATION_M3U8) }
        .setMediaMetadata(MediaMetadata.Builder().setTitle(if (video.source == "__live__") video.title else "${video.title} · 第 ${index + 1} 集")
            .setArtist(video.sourceName).setArtworkUri(OpenCtApi.image(video.cover).takeIf(String::isNotBlank)?.let(android.net.Uri::parse))
            .setExtras(extras).build()).build()
}
