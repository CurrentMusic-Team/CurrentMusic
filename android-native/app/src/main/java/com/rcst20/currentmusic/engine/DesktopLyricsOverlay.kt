package com.rcst20.currentmusic.engine

import android.animation.ValueAnimator
import android.app.Application
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.text.TextPaint
import android.view.HapticFeedbackConstants
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.FastOutSlowInInterpolator
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import coil.ImageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal fun hasOverlayPermission(context: Context): Boolean =
    Settings.canDrawOverlays(context)

internal fun openOverlayPermissionSettings(context: Context) {
    val overlayIntent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}")
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val launched = runCatching { context.startActivity(overlayIntent); true }.getOrDefault(false)
    if (!launched) {
        val detailsIntent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        runCatching { context.startActivity(detailsIntent) }
    }
}

private val WS_COLLAPSE_REGEX = Regex("\\s+")
private val PLACEHOLDER_LINE_REGEX = Regex("^[\\s♪♫♬♩~～·・.\\-—_…（）()\\[\\]]*(?:纯音乐[,，\\s]*请欣赏|前奏|间奏|尾奏|music)?[\\s♪♫♬♩~～·・.\\-—_…（）()\\[\\]]*$", RegexOption.IGNORE_CASE)

private fun normalizeLyricSingleLine(raw: String): String {
    if (raw.isEmpty()) return ""
    val cleaned = buildString(raw.length) {
        for (ch in raw) {
            append(if (ch == '\n' || ch == '\r' || ch == '\u2028' || ch == '\u2029' || ch == '\t') ' ' else ch)
        }
    }
    return WS_COLLAPSE_REGEX.replace(cleaned, " ").trim()
}

private fun isPlaceholderLyric(text: String): Boolean {
    if (text.isBlank()) return true
    if (text == "//") return true
    if (text.contains("纯音乐,请欣赏") || text.contains("纯音乐，请欣赏")) return true
    return PLACEHOLDER_LINE_REGEX.matches(text)
}

private fun formatDurationMinSec(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return if (sec < 10L) "$min:0$sec" else "$min:$sec"
}

private fun smoothstep01(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Dual-window Dynamic Island desktop lyrics overlay modeled after CurrentMusicX,
 * retaining our signature audio-reactive GlowEnvelope rhythm inside the obsidian pill.
 */
internal class DesktopLyricsOverlay(
    private val app: Application,
    private val runtime: EngineRuntime
) {
    private val windowManager = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val powerManager = app.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val keyguardManager = app.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
    private val prefs = app.getSharedPreferences("engine_style", Context.MODE_PRIVATE)
    private val lyricSettings = app.getSharedPreferences("engine_lyrics", Context.MODE_PRIVATE)
    private val appearance = DesktopLyricsPreferences(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val imageLoader by lazy { ImageLoader(app) }

    private var visualView: DynamicIslandView? = null
    private var visualParams: WindowManager.LayoutParams? = null
    private var touchView: View? = null
    private var touchParams: WindowManager.LayoutParams? = null
    private var tickJob: Job? = null

    private var lastEnabled = false
    private var attachedLocked = false
    private var appForeground = false
    private var screenInteractive = true
    private var receiverRegistered = false
    private var lastConfigRev = -1

    private var lastLoadedUrl: String? = null
    private var lastTrackKey: String? = null
    private var trackShownAtMs: Long = 0L
    private var coverBitmap: Bitmap? = null
    private val envelope = GlowEnvelope()
    private var lastFrameAt = 0L
    private var lastVisualY = -1
    private var cachedShowTranslation = true

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> screenInteractive = false
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> screenInteractive = powerManager.isInteractive
            }
            val now = runtime.now.value
            val lyrics = runtime.currentLyrics.value
            sync(lastEnabled, attachedLocked, cachedShowTranslation, now, lyrics)
        }
    }

    fun setAppForeground(foreground: Boolean) {
        if (appForeground == foreground) return
        appForeground = foreground
        if (lastEnabled) {
            sync(lastEnabled, attachedLocked, cachedShowTranslation, runtime.now.value, runtime.currentLyrics.value)
        }
    }

    fun sync(
        enabled: Boolean,
        locked: Boolean,
        showTranslation: Boolean,
        now: NowPlaying,
        lyrics: LyricDocument?
    ) {
        lastEnabled = enabled
        attachedLocked = locked
        cachedShowTranslation = showTranslation
        val permitted = enabled && hasOverlayPermission(app) && now.track != null
        if (!permitted) {
            detach()
            return
        }
        registerScreenReceiverIfNeeded()
        val key = now.track?.key
        if (key != lastTrackKey) {
            lastTrackKey = key
            trackShownAtMs = SystemClock.elapsedRealtime()
            visualView?.onTrackChanged(trackShownAtMs)
        }
        updateCover(now.track?.artwork.orEmpty())

        val hidden = shouldHardHide()
        if (hidden) {
            detachWindowsOnly()
            return
        }

        ensureVisualAttached()
        val view = visualView ?: return
        val vParams = visualParams ?: return
        view.showTranslation = showTranslation
        applyConfigAndGeometry(view, vParams)

        if (locked) {
            removeTouchWindow()
        } else {
            ensureTouchAttached()
        }

        refreshSnapshot(now, lyrics, runtime.displayPosition(System.nanoTime()))
        updateTouchBounds()
        if (tickJob == null) startTickLoop()
    }

    fun detach() {
        lastEnabled = false
        unregisterScreenReceiver()
        detachWindowsOnly()
        lastTrackKey = null
        lastLoadedUrl = null
        coverBitmap = null
    }

    private fun detachWindowsOnly() {
        tickJob?.cancel()
        tickJob = null
        removeTouchWindow()
        visualView?.let { v -> runCatching { windowManager.removeViewImmediate(v) } }
        visualView = null
        visualParams = null
        lastFrameAt = 0L
        envelope.reset()
    }

    private fun removeTouchWindow() {
        touchView?.let { t -> runCatching { windowManager.removeViewImmediate(t) } }
        touchView = null
        touchParams = null
    }

    private fun shouldHardHide(): Boolean {
        if (!screenInteractive || !powerManager.isInteractive) return true
        if (runCatching { keyguardManager.isKeyguardLocked }.getOrDefault(false)) return true
        if (desktopLyricsSettingsOpen.value) return true
        if (appearance.hideInForeground && appForeground) return true
        return false
    }

    private fun registerScreenReceiverIfNeeded() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                app.registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                app.registerReceiver(screenReceiver, filter)
            }
            receiverRegistered = true
        }
    }

    private fun unregisterScreenReceiver() {
        if (!receiverRegistered) return
        runCatching { app.unregisterReceiver(screenReceiver) }
        receiverRegistered = false
    }

    private fun displaySize(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = windowManager.maximumWindowMetrics.bounds
            b.width().coerceAtLeast(1) to b.height().coerceAtLeast(1)
        } else {
            val m = app.resources.displayMetrics
            m.widthPixels.coerceAtLeast(1) to m.heightPixels.coerceAtLeast(1)
        }
    }

    private fun bufferSize(): Pair<Int, Int> {
        val (safeW, safeH) = displaySize()
        val m = app.resources.displayMetrics
        val density = m.density
        val fontScale = m.scaledDensity / density.coerceAtLeast(0.01f)
        val w = min((640f * density).toInt(), safeW).coerceAtLeast(1)
        val h = ((112f + 96f * max(1f, fontScale)) * density).toInt().coerceIn(1, safeH)
        return w to h
    }

    private fun applyCutoutMode(params: WindowManager.LayoutParams) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun clampedAlpha(): Float =
        min(appearance.opacity.coerceIn(0.35f, 1f), maxAllowedOverlayAlpha(app))

    private fun ensureVisualAttached() {
        if (visualView != null) return
        val (safeW, safeH) = displaySize()
        val (bufW, bufH) = bufferSize()
        val density = app.resources.displayMetrics.density
        val xCenter = ((safeW - bufW) / 2).coerceAtLeast(0)
        val maxY = (safeH - bufH).coerceAtLeast(0)
        val initialY = resolveBufferY(maxY, density)

        val params = WindowManager.LayoutParams(
            bufW,
            bufH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
            x = xCenter
            y = initialY
            alpha = clampedAlpha()
            applyCutoutMode(this)
        }

        val view = DynamicIslandView(app).apply {
            setCoverBitmap(coverBitmap, animate = false)
            onTrackChanged(trackShownAtMs)
            applyAppearance(appearance)
            showTranslation = cachedShowTranslation
        }
        try {
            windowManager.addView(view, params)
            visualView = view
            visualParams = params
            lastVisualY = initialY
            lastConfigRev = appearance.revision()
        } catch (_: SecurityException) {
            runtime.onOverlayPermissionRevoked()
            detach()
        } catch (_: Throwable) {
            detach()
        }
    }

    private fun ensureTouchAttached() {
        if (touchView != null) return
        val view = visualView ?: return
        val vParams = visualParams ?: return
        val rect = view.currentTouchScreenRect(vParams.x, vParams.y)
        val params = WindowManager.LayoutParams(
            rect.w,
            rect.h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
            x = rect.x
            y = rect.y
            applyCutoutMode(this)
        }

        val overlay = View(app).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setOnTouchListener(IslandTouchHandler())
        }
        try {
            windowManager.addView(overlay, params)
            touchView = overlay
            touchParams = params
        } catch (_: Throwable) {
            removeTouchWindow()
        }
    }

    private fun resolveBufferY(maxY: Int, density: Float): Int {
        val ratio = appearance.vertical
        if (ratio != null) {
            return (maxY * ratio.coerceIn(0f, 1f)).toInt().coerceIn(0, maxY)
        }
        val defaultY = (20f * density).toInt().coerceIn(0, maxY)
        return prefs.getInt(PREF_Y, defaultY).coerceIn(0, maxY)
    }

    private fun applyConfigAndGeometry(view: DynamicIslandView, params: WindowManager.LayoutParams) {
        val rev = appearance.revision()
        if (rev != lastConfigRev) {
            lastConfigRev = rev
            view.applyAppearance(appearance)
        }
        val (safeW, safeH) = displaySize()
        val (bufW, bufH) = bufferSize()
        val density = app.resources.displayMetrics.density
        val xCenter = ((safeW - bufW) / 2).coerceAtLeast(0)
        val maxY = (safeH - bufH).coerceAtLeast(0)
        val desiredY = if (appearance.vertical != null) resolveBufferY(maxY, density) else params.y.coerceIn(0, maxY)
        val alpha = clampedAlpha()
        if (params.width != bufW || params.height != bufH || params.x != xCenter || params.y != desiredY || abs(params.alpha - alpha) > 0.002f) {
            params.width = bufW
            params.height = bufH
            params.x = xCenter
            params.y = desiredY
            params.alpha = alpha
            lastVisualY = desiredY
            runCatching { windowManager.updateViewLayout(view, params) }
        }
    }

    private fun updateTouchBounds() {
        val tView = touchView ?: return
        val tParams = touchParams ?: return
        val vView = visualView ?: return
        val vParams = visualParams ?: return
        val rect = vView.currentTouchScreenRect(vParams.x, vParams.y)
        if (tParams.x != rect.x || tParams.y != rect.y || tParams.width != rect.w || tParams.height != rect.h) {
            tParams.x = rect.x
            tParams.y = rect.y
            tParams.width = rect.w
            tParams.height = rect.h
            runCatching { windowManager.updateViewLayout(tView, tParams) }
        }
    }

    private fun startTickLoop() {
        tickJob?.cancel()
        tickJob = scope.launch {
            var lastGeometryCheck = 0L
            while (isActive) {
                if (!lastEnabled || shouldHardHide()) {
                    detachWindowsOnly()
                    break
                }
                val view = visualView ?: break
                val vParams = visualParams ?: break
                val frameNs = awaitFrame()
                if (visualView !== view) break
                val frameMs = SystemClock.elapsedRealtime()
                view.recordFrameTimestamp(frameNs)

                if (frameNs - lastGeometryCheck >= 200_000_000L || appearance.revision() != lastConfigRev) {
                    applyConfigAndGeometry(view, vParams)
                    lastGeometryCheck = frameNs
                }

                val now = runtime.now.value
                val lyrics = runtime.currentLyrics.value
                val reduced = !ValueAnimator.areAnimatorsEnabled()
                val dt = if (lastFrameAt == 0L) 0.016f
                else ((frameMs - lastFrameAt) / 1000f).coerceIn(0.001f, 0.05f)
                lastFrameAt = frameMs

                val glowActive = desktopIslandBackgroundGlowActive(appearance.effect, appearance.glow)
                if (reduced || !glowActive) {
                    envelope.reset()
                    envelope.activeFactor = if (now.playing && glowActive) 0.55f else 0f
                } else {
                    envelope.advance(
                        dt = dt,
                        sensitivity = prefs.getFloat("player_glow_sensitivity", 0.75f),
                        playing = now.playing,
                        analyzer = runtime.spectrumProcessor,
                        speed = prefs.getFloat("player_speed", 1f),
                        vocalBoost = prefs.getFloat(PlayerAppearance.VOCAL_BOOST_KEY, PlayerAppearance.DEFAULT_VOCAL_BOOST)
                    )
                }

                view.stepAnimations(dt, frameMs, reduced)
                refreshSnapshot(now, lyrics, runtime.displayPosition(frameNs))
                updateTouchBounds()

                val idle = !now.playing && !view.hasActiveTransitions() &&
                    envelope.loudness < 0.008f && envelope.beatPos < 0.008f
                if (idle) {
                    delay(120L)
                }
            }
        }
    }

    private fun refreshSnapshot(now: NowPlaying, lyrics: LyricDocument?, rawPos: Long) {
        val view = visualView ?: return
        val track = now.track
        if (track == null) {
            view.setSnapshot("", "", "", "", 0L, 0L, false, null, 0L)
            return
        }
        val pos = rawPos + lyricSettings.getInt("offset.${track.key}", 0) + appearance.offset
        val duration = now.duration.coerceAtLeast(track.durationMs).coerceAtLeast(0L)
        val lines = lyrics?.lines.orEmpty()
        var primaryText = ""
        var transText = ""
        var cue: LyricLine? = null

        if (lines.isNotEmpty()) {
            val idx = activeLyricIndex(lines, pos)
            if (idx >= 0) {
                val line = lines[idx]
                val normPrimary = normalizeLyricSingleLine(line.text)
                if (!isPlaceholderLyric(normPrimary)) {
                    primaryText = normPrimary
                    cue = line
                    val normTrans = normalizeLyricSingleLine(line.translation)
                    if (view.showTranslation && normTrans.isNotBlank() && normTrans != "//") {
                        transText = normTrans
                    }
                }
            }
        }
        val title = normalizeLyricSingleLine(track.title)
        val artist = normalizeLyricSingleLine(track.artist.ifBlank { track.provider.label })
        view.setSnapshot(title, artist, primaryText, transText, rawPos.coerceAtLeast(0L), duration, now.playing, cue, pos)
    }

    private fun updateCover(rawUrl: String) {
        val clean = rawUrl.toHttpUrlOrNull()
            ?.takeIf { it.isHttps && it.username.isBlank() && it.password.isBlank() }
            ?.toString()
        if (clean == lastLoadedUrl) return
        lastLoadedUrl = clean
        if (clean == null) {
            coverBitmap = null
            visualView?.setCoverBitmap(null, animate = true)
            return
        }
        val request = ImageRequest.Builder(app)
            .data(clean)
            .size(160)
            .allowHardware(false)
            .target(
                onSuccess = { result ->
                    if (lastLoadedUrl != clean) return@target
                    val bmp = (result as? BitmapDrawable)?.bitmap
                    coverBitmap = bmp
                    visualView?.setCoverBitmap(bmp, animate = true)
                },
                onError = {
                    if (lastLoadedUrl != clean) return@target
                    coverBitmap = null
                    visualView?.setCoverBitmap(null, animate = true)
                }
            )
            .build()
        imageLoader.enqueue(request)
    }

    private data class ScreenRect(val x: Int, val y: Int, val w: Int, val h: Int)

    private inner class IslandTouchHandler : View.OnTouchListener {
        private val density = app.resources.displayMetrics.density
        private val touchSlop = ViewConfiguration.get(app).scaledTouchSlop
        private val swipeThreshold = 32f * density
        private val expandSwipeThreshold = 20f * density

        private var downRawX = 0f
        private var downRawY = 0f
        private var downStartY = 0
        private var downTimeMs = 0L
        private var dragging = false
        private var downOnCover = false
        private var longPressPosted = false
        private val longPressRunnable = Runnable {
            val v = visualView ?: return@Runnable
            if (!v.isCollapsed()) {
                dragging = true
                touchView?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            }
        }

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            val island = visualView ?: return false
            val vParams = visualParams ?: return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    downStartY = vParams.y
                    downTimeMs = SystemClock.uptimeMillis()
                    dragging = false
                    downOnCover = !island.isCollapsed() && island.isScreenPointOnCover(event.rawX, event.rawY, vParams.x, vParams.y)
                    longPressPosted = true
                    v.postDelayed(longPressRunnable, 340L)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        if (longPressPosted) {
                            v.removeCallbacks(longPressRunnable)
                            longPressPosted = false
                        }
                    }
                    if (dragging) {
                        val (_, safeH) = displaySize()
                        val maxY = (safeH - vParams.height).coerceAtLeast(0)
                        val nextY = (downStartY + dy.toInt()).coerceIn(0, maxY)
                        if (vParams.y != nextY) {
                            vParams.y = nextY
                            lastVisualY = nextY
                            runCatching { windowManager.updateViewLayout(island, vParams) }
                            updateTouchBounds()
                        }
                        return true
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (longPressPosted) {
                        v.removeCallbacks(longPressRunnable)
                        longPressPosted = false
                    }
                    if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
                        dragging = false
                        return true
                    }
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    val duration = SystemClock.uptimeMillis() - downTimeMs

                    if (dragging) {
                        dragging = false
                        appearance.vertical = null
                        prefs.edit().putInt(PREF_Y, vParams.y).apply()
                        lastConfigRev = appearance.revision()
                        return true
                    }

                    if (island.isCollapsed()) {
                        if (dy > expandSwipeThreshold || (abs(dx) < touchSlop && abs(dy) < touchSlop)) {
                            island.setCollapsed(false)
                            updateTouchBounds()
                        }
                        return true
                    }

                    val absX = abs(dx)
                    val absY = abs(dy)
                    when {
                        absX >= swipeThreshold && absX > absY * 1.25f -> {
                            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            runtime.move(if (dx < 0f) 1 else -1, true)
                        }
                        dy <= -swipeThreshold && absY > absX * 1.25f -> {
                            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            island.setCollapsed(true)
                            updateTouchBounds()
                        }
                        absX < touchSlop && absY < touchSlop && duration < 360L -> {
                            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            if (downOnCover) {
                                runtime.toggle()
                            } else {
                                island.toggleFpsMode()
                            }
                        }
                    }
                    return true
                }
            }
            return false
        }
    }

    /**
     * Full Dynamic Island Canvas renderer with dual-palette GlowEnvelope aura,
     * 3D cover flip, intro reveal, vertical progress bar, pre-rasterized outer text glow,
     * word lift (Stage), ping-pong marquee with edge fade, and smooth collapse.
     */
    private inner class DynamicIslandView(context: Context) : View(context) {
        private val density = resources.displayMetrics.density
        private val scaledDensity = resources.displayMetrics.scaledDensity
        private val fastOutSlowIn = FastOutSlowInInterpolator()

        var showTranslation = true

        // Snapshot state
        private var titleText = ""
        private var artistText = ""
        private var primaryText = ""
        private var transText = ""
        private var rawPosMs = 0L
        private var durationMs = 0L
        private var lyricPosMs = 0L
        private var isPlaying = false
        private var cue: LyricLine? = null
        private var trackShownAt = 0L
        private var primaryChangedAt = 0L
        private var transChangedAt = 0L

        // Config cache
        private var effect = DesktopEffect.STAGE
        private var fontSizeSp = 14f
        private var glowEnabled = true
        private var glowStrength = 0.65f
        private var textGlowEnabled = true
        private var textGlowStrength = 1f
        private var textGlowSpread = 1f
        private var textColor = 0xFFFFFFFF.toInt()
        private var textGlowColor = 0xFFE0E0E0.toInt()

        // Interactive modes
        private var collapsed = false
        private var collapseProgress = 0f
        private var collapseStart = 0f
        private var collapseTarget = 0f
        private var collapseStartMs = 0L
        private var showFps = false

        // FPS ring buffer (128 samples)
        private val frameTimestamps = LongArray(128)
        private var frameWriteIdx = 0
        private var frameCount = 0

        // Adaptive width spring (dampingRatio = 0.95f, stiffness = 260f)
        private var pillWidthPx = 180f * density
        private var pillWidthVel = 0f
        private var currentPillRect = RectF()
        private var currentCoverCx = 0f
        private var currentCoverCy = 0f
        private var currentCoverR = 0f

        // Cover art & 3D flip animation (420ms)
        private var currCover: Bitmap? = null
        private var prevCover: Bitmap? = null
        private var currShader: BitmapShader? = null
        private var prevShader: BitmapShader? = null
        private var flipStartMs = 0L
        private var flipping = false
        private val shaderMatrix = Matrix()
        private val camera = Camera()

        // Glow palette (smoothly lerped)
        private var palettePrimary = 0xFF80DEFF.toInt()
        private var paletteSecondary = 0xFFC5B5FF.toInt()
        private var targetPrimary = palettePrimary
        private var targetSecondary = paletteSecondary

        // Paints
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.6f * density
        }
        private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.TRANSPARENT }
        private val coverPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val placeholderCoverPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val holePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0A0D12.toInt() }
        private val progTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x33FFFFFF
            strokeWidth = 1.5f * density
            strokeCap = Paint.Cap.ROUND
        }
        private val progFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xF2FFFFFF.toInt()
            strokeWidth = 1.5f * density
            strokeCap = Paint.Cap.ROUND
        }
        private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xE6FFFFFF.toInt()
            textSize = 7.5f * scaledDensity
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
        private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 11f * scaledDensity
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xA6FFFFFF.toInt()
            textSize = 9f * scaledDensity
        }
        private val primaryPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
        }
        private val transPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        private val fpsPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xF2FFFFFF.toInt()
            textSize = 13f * scaledDensity
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
        private val glowPoolPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val polarPath = Path()
        private val pillPath = Path()
        private val edgeFadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        private val haloBlitPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        // Pre-rasterized outer text glow cache (zero per-frame blur!)
        private var haloBitmap: Bitmap? = null
        private var haloCacheKey = ""
        private var haloPadPx = 0f

        // Per-line cached word metrics
        private var cachedCueKey = ""
        private var cachedPrimaryWidth = 0f
        private var cachedTransWidth = 0f
        private var wordStarts = LongArray(0)
        private var wordEnds = LongArray(0)
        private var wordTexts = emptyArray<String>()
        private var wordOffsets = FloatArray(0)
        private var wordWidths = FloatArray(0)

        private var lastHeightCached = -1f
        private var lastBgShaderHeight = -1f

        init {
            setLayerType(LAYER_TYPE_HARDWARE, null)
            applyPaintSizes()
        }

        fun applyAppearance(p: DesktopLyricsPreferences) {
            effect = p.effect
            fontSizeSp = p.fontSize
            glowEnabled = p.glow
            glowStrength = p.glowStrength
            textGlowEnabled = p.textGlowEnabled
            textGlowStrength = p.textGlowStrength
            textGlowSpread = p.textGlowSpread
            textColor = p.textColor
            textGlowColor = p.textGlowColor
            applyPaintSizes()
            invalidateHaloCache()
            invalidate()
        }

        private fun applyPaintSizes() {
            primaryPaint.textSize = fontSizeSp * scaledDensity
            transPaint.textSize = max(10f, fontSizeSp * 0.72f) * scaledDensity
            primaryPaint.color = textColor
            transPaint.color = ColorUtils.setAlphaComponent(textColor, 191)
            cachedCueKey = ""
        }

        private fun invalidateHaloCache() {
            haloCacheKey = ""
        }

        fun onTrackChanged(shownAtMs: Long) {
            trackShownAt = shownAtMs
            invalidate()
        }

        fun setCoverBitmap(bitmap: Bitmap?, animate: Boolean) {
            if (bitmap === currCover) return
            if (animate && currCover != null && bitmap != null) {
                prevCover = currCover
                prevShader = currShader
                flipStartMs = SystemClock.elapsedRealtime()
                flipping = true
            } else {
                prevCover = null
                prevShader = null
                flipping = false
            }
            currCover = bitmap
            currShader = bitmap?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
            if (bitmap != null) {
                extractMeshColors(bitmap)?.let { (p, s) ->
                    targetPrimary = liftGlowColor(p).toArgb()
                    targetSecondary = liftGlowColor(s).toArgb()
                }
            }
            invalidate()
        }

        fun setSnapshot(
            title: String,
            artist: String,
            primary: String,
            trans: String,
            rawPos: Long,
            duration: Long,
            playing: Boolean,
            line: LyricLine?,
            lPos: Long
        ) {
            val nowMs = SystemClock.elapsedRealtime()
            if (primary != primaryText) {
                primaryText = primary
                primaryChangedAt = nowMs
                cachedPrimaryWidth = if (primary.isNotEmpty()) primaryPaint.measureText(primary) else 0f
                invalidateHaloCache()
            }
            if (trans != transText) {
                transText = trans
                transChangedAt = nowMs
                cachedTransWidth = if (trans.isNotEmpty()) transPaint.measureText(trans) else 0f
            }
            titleText = title
            artistText = artist
            rawPosMs = rawPos
            durationMs = duration
            isPlaying = playing
            cue = line
            lyricPosMs = lPos
            ensureWordCache(line)
            invalidate()
        }

        private fun ensureWordCache(line: LyricLine?) {
            val key = if (line == null || primaryText.isEmpty()) "" else "${line.start}|$primaryText|${fontSizeSp}|${line.words.size}"
            if (key == cachedCueKey) return
            cachedCueKey = key
            cachedPrimaryWidth = if (primaryText.isNotEmpty()) primaryPaint.measureText(primaryText) else 0f
            cachedTransWidth = if (transText.isNotEmpty()) transPaint.measureText(transText) else 0f
            val words = line?.words.orEmpty()
            if (words.isEmpty() || primaryText.isEmpty()) {
                wordStarts = LongArray(0)
                wordEnds = LongArray(0)
                wordTexts = emptyArray()
                wordOffsets = FloatArray(0)
                wordWidths = FloatArray(0)
                return
            }
            val joined = words.joinToString("") { normalizeLyricSingleLine(it.text) }
            if (joined != primaryText && words.joinToString("") { it.text } != primaryText) {
                wordStarts = LongArray(0)
                wordEnds = LongArray(0)
                wordTexts = emptyArray()
                wordOffsets = FloatArray(0)
                wordWidths = FloatArray(0)
                return
            }
            val n = words.size
            wordStarts = LongArray(n)
            wordEnds = LongArray(n)
            wordTexts = Array(n) { "" }
            wordOffsets = FloatArray(n)
            wordWidths = FloatArray(n)
            var x = 0f
            for (i in 0 until n) {
                val w = words[i]
                val t = w.text.replace('\n', ' ').replace('\r', ' ')
                wordStarts[i] = w.start
                wordEnds[i] = max(w.end, w.start + 1L)
                wordTexts[i] = t
                wordOffsets[i] = x
                val ww = primaryPaint.measureText(t)
                wordWidths[i] = ww
                x += ww
            }
        }

        fun recordFrameTimestamp(frameNs: Long) {
            frameTimestamps[frameWriteIdx] = frameNs
            frameWriteIdx = (frameWriteIdx + 1) % frameTimestamps.size
            if (frameCount < frameTimestamps.size) frameCount++
        }

        private fun computeFps(nowNs: Long): Float {
            if (frameCount < 2) return 0f
            val cutoff = nowNs - 1_000_000_000L
            var count = 0
            for (i in 0 until frameCount) {
                val idx = (frameWriteIdx - 1 - i + frameTimestamps.size) % frameTimestamps.size
                if (frameTimestamps[idx] >= cutoff) count++ else break
            }
            return count.toFloat()
        }

        fun toggleFpsMode() {
            showFps = !showFps
            invalidate()
        }

        fun isCollapsed(): Boolean = collapsed

        fun setCollapsed(wantCollapsed: Boolean) {
            if (collapsed == wantCollapsed) return
            collapsed = wantCollapsed
            collapseStart = collapseProgress
            collapseTarget = if (wantCollapsed) 1f else 0f
            collapseStartMs = SystemClock.elapsedRealtime()
            invalidate()
        }

        fun hasActiveTransitions(): Boolean {
            if (flipping) return true
            if (abs(collapseProgress - collapseTarget) > 0.002f) return true
            if (abs(pillWidthVel) > 0.5f) return true
            val introElapsed = SystemClock.elapsedRealtime() - trackShownAt
            if (introElapsed in 0..2200L) return true
            if (showFps) return true
            return false
        }

        fun stepAnimations(dt: Float, nowMs: Long, reduced: Boolean) {
            // Smooth palette interpolation
            val colorRate = (dt * 2.5f).coerceAtMost(1f)
            palettePrimary = ColorUtils.blendARGB(palettePrimary, targetPrimary, colorRate)
            paletteSecondary = ColorUtils.blendARGB(paletteSecondary, targetSecondary, colorRate)

            // Collapse animation (320ms FastOutSlowIn)
            if (abs(collapseProgress - collapseTarget) > 0.001f) {
                if (reduced) {
                    collapseProgress = collapseTarget
                } else {
                    val p = ((nowMs - collapseStartMs) / 320f).coerceIn(0f, 1f)
                    val eased = fastOutSlowIn.getInterpolation(p)
                    collapseProgress = collapseStart + (collapseTarget - collapseStart) * eased
                }
            }

            // 3D cover flip (420ms)
            if (flipping && (reduced || nowMs - flipStartMs >= 420L)) {
                flipping = false
                prevCover = null
                prevShader = null
            }

            // Adaptive width spring (dampingRatio = 0.95f, stiffness = 260f)
            val targetW = computeTargetExpandedWidth()
            if (reduced) {
                pillWidthPx = targetW
                pillWidthVel = 0f
            } else {
                val omega = kotlin.math.sqrt(260.0).toFloat()
                val zeta = 0.95f
                val disp = pillWidthPx - targetW
                val acc = -2f * zeta * omega * pillWidthVel - omega * omega * disp
                pillWidthVel += acc * dt
                pillWidthPx = (pillWidthPx + pillWidthVel * dt).coerceAtLeast(60f * density)
            }
            invalidate()
        }

        private fun computeTargetExpandedWidth(): Float {
            val maxW = min(width.toFloat() - 16f * density, 600f * density).coerceAtLeast(140f * density)
            val pillH = expandedPillHeight()
            val coverDiam = (pillH - 8f * density).coerceAtLeast(22f * density)
            val sidePad = 5f * density * 2f
            val coverGap = 6f * density
            val dividerW = 18f * density + 4f * density
            val rightPad = 14f * density

            val metaW = max(titlePaint.measureText(titleText), artistPaint.measureText(artistText))
            val lyricW = if (showFps) {
                fpsPaint.measureText("120.0 FPS") + 16f * density
            } else {
                val hasTrans = showTranslation && transText.isNotBlank()
                max(cachedPrimaryWidth, if (hasTrans) cachedTransWidth else 0f)
            }
            val contentW = max(metaW, lyricW).coerceAtLeast(86f * density)
            val desired = sidePad + coverDiam + coverGap + dividerW + contentW + rightPad
            return desired.coerceIn(136f * density, maxW)
        }

        private fun expandedPillHeight(): Float {
            val pFm = primaryPaint.fontMetrics
            val pH = pFm.descent - pFm.ascent
            val hasTrans = showTranslation && transText.isNotBlank() && !showFps
            val tFm = transPaint.fontMetrics
            val tH = if (hasTrans) (tFm.descent - tFm.ascent + 2f * density) else 0f
            return max(38f * density, pH + tH + 16f * density).coerceAtMost(height.toFloat() - 24f * density)
        }

        fun currentTouchScreenRect(bufScreenX: Int, bufScreenY: Int): ScreenRect {
            val minTouchH = (48f * density).toInt()
            val r = currentPillRect
            if (r.isEmpty) {
                val expH = expandedPillHeight().toInt().coerceAtLeast(minTouchH)
                val expW = computeTargetExpandedWidth().toInt().coerceAtLeast(1)
                val cx = bufScreenX + (width - expW) / 2
                val cy = bufScreenY + (height - expH) / 2
                return ScreenRect(cx, cy, expW, expH)
            }
            val actualH = r.height().toInt().coerceAtLeast(1)
            val touchH = max(actualH, minTouchH)
            val touchY = (bufScreenY + r.centerY() - touchH / 2f).toInt()
            val touchW = max(r.width().toInt(), (80f * density).toInt())
            val touchX = (bufScreenX + r.centerX() - touchW / 2f).toInt()
            return ScreenRect(touchX, touchY, touchW, touchH)
        }

        fun isScreenPointOnCover(rawX: Float, rawY: Float, bufScreenX: Int, bufScreenY: Int): Boolean {
            if (currentCoverR <= 0f) return false
            val lx = rawX - bufScreenX
            val ly = rawY - bufScreenY
            val dx = lx - currentCoverCx
            val dy = ly - currentCoverCy
            val hitR = currentCoverR + 8f * density
            return dx * dx + dy * dy <= hitR * hitR
        }

        private fun ensureHaloBitmap(text: String, blurRadius: Float): Bitmap? {
            if (text.isEmpty() || !textGlowEnabled || textGlowStrength <= 0.01f) return null
            val key = "$text|${fontSizeSp}|${textGlowColor}|${textGlowSpread}"
            if (key == haloCacheKey && haloBitmap != null) return haloBitmap
            val pad = (blurRadius * 2.2f + 4f * density).coerceAtLeast(8f)
            val fm = primaryPaint.fontMetrics
            val textW = primaryPaint.measureText(text)
            val bmpW = (textW + pad * 2f).toInt().coerceIn(1, 4096)
            val bmpH = (fm.descent - fm.ascent + pad * 2f).toInt().coerceIn(1, 512)
            return runCatching {
                val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                val paint = TextPaint(primaryPaint).apply {
                    color = textGlowColor
                    maskFilter = BlurMaskFilter(blurRadius.coerceAtLeast(1f), BlurMaskFilter.Blur.OUTER)
                }
                c.drawText(text, pad, pad - fm.ascent, paint)
                haloBitmap?.recycle()
                haloBitmap = bmp
                haloPadPx = pad
                haloCacheKey = key
                bmp
            }.getOrNull()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val vw = width.toFloat()
            val vh = height.toFloat()
            if (vw <= 1f || vh <= 1f) return

            val nowMs = SystemClock.elapsedRealtime()
            val expW = pillWidthPx
            val expH = expandedPillHeight()
            val colW = 80f * density
            val colH = 2.5f * density
            val pillW = expW + (colW - expW) * collapseProgress
            val pillH = expH + (colH - expH) * collapseProgress
            val left = (vw - pillW) / 2f
            val top = (vh - pillH) / 2f
            currentPillRect.set(left, top, left + pillW, top + pillH)
            val cornerR = pillH / 2f

            pillPath.reset()
            pillPath.addRoundRect(currentPillRect, cornerR, cornerR, Path.Direction.CW)

            // Elevation shadow scaled by (1 - collapseProgress)
            if (collapseProgress < 0.98f) {
                val shadowAlpha = ((1f - collapseProgress) * 90f).toInt().coerceIn(0, 255)
                shadowPaint.setShadowLayer(
                    (2f * density * (1f - collapseProgress)).coerceAtLeast(0.5f),
                    0f,
                    1.5f * density * (1f - collapseProgress),
                    Color.argb(shadowAlpha, 0, 0, 0)
                )
                canvas.drawPath(pillPath, shadowPaint)
            }

            // Refresh background vertical gradient shader if height changed
            if (abs(lastBgShaderHeight - pillH) > 0.5f || abs(lastHeightCached - top) > 0.5f) {
                lastBgShaderHeight = pillH
                lastHeightCached = top
                bgPaint.shader = LinearGradient(
                    0f, top, 0f, top + pillH,
                    intArrayOf(0xFF11141B.toInt(), 0xFF080B10.toInt()),
                    null,
                    Shader.TileMode.CLAMP
                )
                borderPaint.shader = LinearGradient(
                    0f, top, 0f, top + pillH,
                    intArrayOf(0x29FFFFFF, 0x09FFFFFF),
                    null,
                    Shader.TileMode.CLAMP
                )
            }

            // Clip inside obsidian capsule
            val outerSave = canvas.save()
            canvas.clipPath(pillPath)
            canvas.drawRect(currentPillRect, bgPaint)

            // Signature Glow Rhythm inside capsule (Stage mode only)
            val showBgGlow = desktopIslandBackgroundGlowActive(effect, glowEnabled) &&
                collapseProgress < 0.85f &&
                ValueAnimator.areAnimatorsEnabled()
            if (showBgGlow) {
                drawGlowRhythm(canvas, currentPillRect, (1f - collapseProgress))
            }

            // Content fades out quickly during collapse
            val contentAlpha = ((1f - collapseProgress / 0.35f).coerceIn(0f, 1f))
            if (contentAlpha > 0.01f) {
                val layerSave = if (contentAlpha < 0.995f) {
                    canvas.saveLayerAlpha(currentPillRect, (contentAlpha * 255).toInt())
                } else {
                    canvas.save()
                }
                drawIslandContent(canvas, currentPillRect, nowMs)
                canvas.restoreToCount(layerSave)
            }

            canvas.restoreToCount(outerSave)

            // Crisp 0.6dp gradient hairline border
            canvas.drawPath(pillPath, borderPaint)
        }

        private fun drawGlowRhythm(canvas: Canvas, rect: RectF, visibility: Float) {
            val strength = glowStrength.coerceIn(0.1f, 1f) * visibility
            val active = envelope.activeFactor.coerceIn(0f, 1f)
            if (active <= 0.005f || strength <= 0.005f) return

            val cx = rect.centerX()
            val cy = rect.centerY()
            val w = rect.width()
            val h = rect.height()
            val minDim = min(w, h)
            val beat = envelope.beatPos.coerceIn(0f, 1f)
            val loud = envelope.loudness.coerceIn(0f, 1f)

            // 1. Primary breathing halo
            val haloAlpha = ((0.16f + envelope.glowLuma * 0.24f + beat * 0.14f) * strength * active).coerceIn(0f, 0.55f)
            drawPool(canvas, palettePrimary, rect.left + w * 0.35f, cy, w * 0.52f, h * 1.45f, haloAlpha)

            // 2. Orbiting secondary pool
            val angle = envelope.orbitPhase * Math.PI * 2.0
            val orbX = cx + kotlin.math.cos(angle).toFloat() * w * 0.28f
            val orbY = cy + kotlin.math.sin(angle * 1.3).toFloat() * h * 0.20f
            val orbAlpha = ((0.12f + loud * 0.20f + envelope.vocal * 0.14f) * strength * active).coerceIn(0f, 0.45f)
            drawPool(canvas, paletteSecondary, orbX, orbY, w * 0.38f, h * 1.35f, orbAlpha)

            // 3. 48-pt Catmull-Rom polar spectrum aura + thin rim
            val focalX = rect.left + w * 0.46f
            val maxR = envelope.outerPolar(focalX, cy, minDim * 1.35f, strength)
            if (maxR > 1f) {
                buildClosedCatmullRomNative(envelope.polarX, envelope.polarY, POLAR_POINTS, polarPath)
                val auraA = ((0.14f + envelope.coronaLuma * 0.22f) * strength * active).coerceIn(0f, 0.42f)
                if (auraA > 0.004f) {
                    auraPaint.shader = RadialGradient(
                        focalX, cy, maxR,
                        intArrayOf(
                            withAlpha(palettePrimary, auraA),
                            withAlpha(paletteSecondary, auraA * 0.48f),
                            0
                        ),
                        floatArrayOf(0f, 0.62f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawPath(polarPath, auraPaint)
                }
                val rimA = ((0.10f + beat * 0.18f + envelope.vocal * 0.10f) * strength * active).coerceIn(0f, 0.34f)
                if (rimA > 0.004f) {
                    rimPaint.strokeWidth = max(1f, minDim * 0.024f)
                    rimPaint.color = withAlpha(paletteSecondary, rimA)
                    canvas.drawPath(polarPath, rimPaint)
                }
            }

            // 4. Outward beat waves (up to 2)
            for (i in envelope.waveProgress.indices) {
                val raw = envelope.waveProgress[i]
                if (raw <= 0f) continue
                val eased = 1f - (1f - raw) * (1f - raw)
                val fadeIn = (raw / 0.18f).coerceIn(0f, 1f)
                val fadeOut = (1f - raw) * (1f - raw)
                val waveA = (fadeIn * fadeOut * envelope.waveStrength[i] * 0.32f * strength * active).coerceIn(0f, 0.42f)
                if (waveA <= 0.004f) continue
                val wc = ColorUtils.blendARGB(palettePrimary, paletteSecondary, envelope.waveHueMix[i])
                drawPool(canvas, wc, cx, cy, w * (0.28f + eased * 0.30f), h * (0.95f + eased * 0.70f), waveA)
            }
        }

        private fun drawPool(canvas: Canvas, color: Int, x: Float, y: Float, rx: Float, ry: Float, alpha: Float) {
            if (alpha <= 0.004f) return
            glowPoolPaint.shader = RadialGradient(
                0f, 0f, 1f,
                intArrayOf(withAlpha(color, alpha), withAlpha(color, alpha * 0.50f), 0),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.save()
            canvas.translate(x, y)
            canvas.scale(max(rx, 1f), max(ry, 1f))
            canvas.drawCircle(0f, 0f, 1f, glowPoolPaint)
            canvas.restore()
        }

        private fun withAlpha(color: Int, alpha: Float): Int =
            ColorUtils.setAlphaComponent(color, (alpha.coerceIn(0f, 1f) * 255).toInt())

        private fun drawIslandContent(canvas: Canvas, rect: RectF, nowMs: Long) {
            val h = rect.height()
            val padStart = 5f * density
            val coverGap = 6f * density
            val coverDiam = (h - 8f * density).coerceAtLeast(22f * density)
            val coverR = coverDiam / 2f
            val coverCx = rect.left + padStart + coverR
            val coverCy = rect.centerY()
            currentCoverCx = coverCx
            currentCoverCy = coverCy
            currentCoverR = coverR

            drawCoverDisc(canvas, coverCx, coverCy, coverR, nowMs)

            // Intro reveal timeline per track: 1200ms hold metadata -> 900ms morph to lyrics
            val hasLyrics = primaryText.isNotBlank()
            val introReveal = when {
                showFps -> 1f
                !hasLyrics -> 0f
                else -> {
                    val elapsed = (nowMs - trackShownAt).coerceAtLeast(0L)
                    if (elapsed <= 1200L) 0f
                    else fastOutSlowIn.getInterpolation(((elapsed - 1200f) / 900f).coerceIn(0f, 1f))
                }
            }

            val contentStart = rect.left + padStart + coverDiam + coverGap
            val rightLimit = rect.right - 14f * density

            // Vertical progress divider (18dp x 22dp)
            val divW = 18f * density * introReveal
            val divAlpha = (introReveal / 0.25f).coerceIn(0f, 1f)
            if (divW > 0.5f && divAlpha > 0.01f && !showFps) {
                val save = canvas.saveLayerAlpha(contentStart, rect.top, contentStart + 20f * density, rect.bottom, (divAlpha * 255).toInt())
                val barX = contentStart + 2f * density
                val barH = min(22f * density, h - 10f * density)
                val barTop = rect.centerY() - barH / 2f
                val progress = if (durationMs > 0L) (rawPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                canvas.drawLine(barX, barTop, barX, barTop + barH, progTrackPaint)
                if (progress > 0f) {
                    canvas.drawLine(barX, barTop + barH * (1f - progress), barX, barTop + barH, progFillPaint)
                }
                val timeLabel = formatDurationMinSec(rawPosMs)
                canvas.save()
                canvas.translate(contentStart + 10f * density, rect.centerY())
                canvas.rotate(-90f)
                val tfm = timePaint.fontMetrics
                canvas.drawText(timeLabel, 0f, -(tfm.ascent + tfm.descent) / 2f, timePaint)
                canvas.restore()
                canvas.restoreToCount(save)
            }

            val textLeft = if (showFps) contentStart else contentStart + divW + (4f * density * introReveal)
            val textW = (rightLimit - textLeft).coerceAtLeast(24f * density)

            if (showFps) {
                val fps = computeFps(System.nanoTime())
                val label = String.format("%.1f FPS", fps)
                val fm = fpsPaint.fontMetrics
                canvas.drawText(label, textLeft + textW / 2f, rect.centerY() - (fm.ascent + fm.descent) / 2f, fpsPaint)
                return
            }

            // Metadata (fades out 0..0.55)
            val metaAlpha = (1f - introReveal / 0.55f).coerceIn(0f, 1f)
            if (metaAlpha > 0.01f) {
                val tFm = titlePaint.fontMetrics
                val aFm = artistPaint.fontMetrics
                val tH = tFm.descent - tFm.ascent
                val aH = aFm.descent - aFm.ascent
                val totalMetaH = tH + aH + 1f * density
                val metaTop = rect.centerY() - totalMetaH / 2f
                titlePaint.color = withAlpha(Color.WHITE, metaAlpha)
                artistPaint.color = withAlpha(Color.WHITE, metaAlpha * 0.65f)
                drawMarqueeLine(canvas, titleText, textLeft, textW, metaTop - tFm.ascent, titlePaint, nowMs, trackShownAt)
                drawMarqueeLine(canvas, artistText, textLeft, textW, metaTop + tH + 1f * density - aFm.ascent, artistPaint, nowMs, trackShownAt)
            }

            // Lyrics (fade in 0.28..0.65)
            val lyricAlpha = ((introReveal - 0.28f) / 0.37f).coerceIn(0f, 1f)
            if (lyricAlpha > 0.01f && hasLyrics) {
                val hasTrans = showTranslation && transText.isNotBlank()
                val pFm = primaryPaint.fontMetrics
                val tFm = transPaint.fontMetrics
                val pH = pFm.descent - pFm.ascent
                val tH = if (hasTrans) (tFm.descent - tFm.ascent + 2f * density) else 0f
                val totalH = pH + tH
                val topY = rect.centerY() - totalH / 2f
                val pBaseline = topY - pFm.ascent

                drawPrimaryLyricLine(canvas, textLeft, textW, rect.top, rect.bottom, pBaseline, lyricAlpha, nowMs)
                if (hasTrans) {
                    transPaint.color = withAlpha(textColor, 0.75f * lyricAlpha)
                    val tBaseline = topY + pH + 2f * density - tFm.ascent
                    drawMarqueeLine(canvas, transText, textLeft, textW, tBaseline, transPaint, nowMs, transChangedAt)
                }
            }
        }

        private val flipMatrix = Matrix()

        private fun drawCoverDisc(canvas: Canvas, cx: Float, cy: Float, r: Float, nowMs: Long) {
            val spinDeg = (rawPosMs % 20000L) / 20000f * 360f
            var activeShader = currShader
            var flipAngle = 0f
            var arcOffset = 0f

            if (flipping) {
                val p = ((nowMs - flipStartMs) / 420f).coerceIn(0f, 1f)
                val eased = fastOutSlowIn.getInterpolation(p)
                val angle = eased * 180f
                arcOffset = -4f * eased * (1f - eased) * 10f * density
                if (p < 0.5f) {
                    activeShader = prevShader
                    flipAngle = angle
                } else {
                    activeShader = currShader
                    flipAngle = angle - 180f
                }
            }

            canvas.save()
            canvas.translate(cx, cy + arcOffset)
            if (flipping) {
                camera.save()
                camera.setLocation(0f, 0f, -8f)
                camera.rotateY(flipAngle)
                camera.getMatrix(flipMatrix)
                camera.restore()
                canvas.concat(flipMatrix)
            }
            canvas.rotate(spinDeg)
            if (activeShader != null) {
                val bmp = if (flipping && ((nowMs - flipStartMs) < 210L)) prevCover else currCover
                val bw = (bmp?.width ?: 1).coerceAtLeast(1).toFloat()
                val bh = (bmp?.height ?: 1).coerceAtLeast(1).toFloat()
                val scale = max(r * 2f / bw, r * 2f / bh)
                shaderMatrix.reset()
                shaderMatrix.setTranslate(-bw / 2f, -bh / 2f)
                shaderMatrix.postScale(scale, scale)
                activeShader.setLocalMatrix(shaderMatrix)
                coverPaint.shader = activeShader
                canvas.drawCircle(0f, 0f, r, coverPaint)
            } else {
                placeholderCoverPaint.shader = LinearGradient(
                    -r, -r, r, r,
                    intArrayOf(palettePrimary, paletteSecondary, 0xFF282C38.toInt()),
                    null,
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(0f, 0f, r, placeholderCoverPaint)
            }
            canvas.drawCircle(0f, 0f, r * 0.14f, holePaint)
            canvas.restore()
        }

        private fun marqueeOffset(textW: Float, viewW: Float, nowMs: Long, startedAt: Long): Float {
            val overflow = textW - viewW
            if (overflow <= 1f) return 0f
            val speed = 24f * density // 24dp/s
            val panMs = (overflow / speed * 1000f).toLong().coerceAtLeast(400L)
            val holdStart = 900L
            val holdEnd = 1300L
            val holdLoop = 400L
            val cycle = holdStart + panMs + holdEnd + panMs + holdLoop
            val t = (nowMs - startedAt).coerceAtLeast(0L) % cycle
            return when {
                t < holdStart -> 0f
                t < holdStart + panMs -> overflow * ((t - holdStart).toFloat() / panMs)
                t < holdStart + panMs + holdEnd -> overflow
                t < holdStart + panMs + holdEnd + panMs -> overflow * (1f - (t - holdStart - panMs - holdEnd).toFloat() / panMs)
                else -> 0f
            }
        }

        private fun drawMarqueeLine(
            canvas: Canvas,
            text: String,
            left: Float,
            viewW: Float,
            baseline: Float,
            paint: TextPaint,
            nowMs: Long,
            startedAt: Long
        ) {
            if (text.isEmpty()) return
            val w = paint.measureText(text)
            if (w <= viewW) {
                canvas.drawText(text, left, baseline, paint)
                return
            }
            val offset = marqueeOffset(w, viewW, nowMs, startedAt)
            val fadeW = min(14f * density, viewW * 0.2f)
            val fm = paint.fontMetrics
            val layerTop = baseline + fm.ascent - 2f * density
            val layerBottom = baseline + fm.descent + 2f * density
            val save = canvas.saveLayer(left, layerTop, left + viewW, layerBottom, null)
            canvas.clipRect(left, layerTop, left + viewW, layerBottom)
            canvas.drawText(text, left - offset, baseline, paint)
            applyEdgeFade(canvas, left, layerTop, left + viewW, layerBottom, fadeW, offset > 1f, offset < w - viewW - 1f)
            canvas.restoreToCount(save)
        }

        private fun applyEdgeFade(
            canvas: Canvas,
            l: Float,
            t: Float,
            r: Float,
            b: Float,
            fadeW: Float,
            fadeLeft: Boolean,
            fadeRight: Boolean
        ) {
            if (fadeW <= 0.5f || (!fadeLeft && !fadeRight)) return
            val span = (r - l).coerceAtLeast(1f)
            val f = (fadeW / span).coerceIn(0f, 0.45f)
            edgeFadePaint.shader = LinearGradient(
                l, 0f, r, 0f,
                intArrayOf(
                    if (fadeLeft) 0 else Color.BLACK,
                    Color.BLACK,
                    Color.BLACK,
                    if (fadeRight) 0 else Color.BLACK
                ),
                floatArrayOf(0f, f, 1f - f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(l, t, r, b, edgeFadePaint)
        }

        private fun drawPrimaryLyricLine(
            canvas: Canvas,
            left: Float,
            viewW: Float,
            clipTop: Float,
            clipBottom: Float,
            baseline: Float,
            alpha: Float,
            nowMs: Long
        ) {
            val isStage = effect == DesktopEffect.STAGE
            val unsungAlpha = if (isStage) 0.35f else 0.55f
            val effectGlowMult = if (isStage) 1f else 0.5f
            val scrollOffset = marqueeOffset(cachedPrimaryWidth, viewW, nowMs, primaryChangedAt)
            val overflowing = cachedPrimaryWidth > viewW + 1f
            val drawX = left - scrollOffset

            val layerSave = if (overflowing) {
                canvas.saveLayer(left, clipTop, left + viewW, clipBottom, null)
            } else {
                canvas.save()
            }
            if (overflowing) canvas.clipRect(left, clipTop, left + viewW, clipBottom)

            // 1. Pre-rasterized outer text glow (zero per-frame BlurMaskFilter!)
            if (textGlowEnabled && textGlowStrength > 0.01f) {
                val radius = 6f * density * desktopGlowSpreadFactor(textGlowSpread)
                val halo = ensureHaloBitmap(primaryText, radius)
                if (halo != null) {
                    val fm = primaryPaint.fontMetrics
                    val haloA = (textGlowStrength * effectGlowMult * 0.72f * alpha).coerceIn(0f, 1f)
                    haloBlitPaint.alpha = (haloA * 255).toInt()
                    canvas.drawBitmap(halo, drawX - haloPadPx, baseline + fm.ascent - haloPadPx, haloBlitPaint)
                }
            }

            // 2. Word-by-word karaoke with Stage 2dp lift (160ms rise / 240ms return)
            if (wordTexts.isNotEmpty()) {
                val liftMax = if (isStage && ValueAnimator.areAnimatorsEnabled()) 2f * density else 0f
                for (i in wordTexts.indices) {
                    val wt = wordTexts[i]
                    val wx = drawX + wordOffsets[i]
                    val ww = wordWidths[i]
                    if (wx + ww < left - 4f || wx > left + viewW + 4f) continue
                    val ws = wordStarts[i]
                    val we = wordEnds[i]
                    val lift = if (liftMax > 0f && lyricPosMs >= ws) {
                        val holdEnd = max(we, ws + 160L)
                        when {
                            lyricPosMs < ws + 160L -> -liftMax * smoothstep01((lyricPosMs - ws) / 160f)
                            lyricPosMs <= holdEnd -> -liftMax
                            lyricPosMs < holdEnd + 240L -> -liftMax * (1f - smoothstep01((lyricPosMs - holdEnd) / 240f))
                            else -> 0f
                        }
                    } else 0f

                    val wy = baseline + lift
                    when {
                        lyricPosMs >= we -> {
                            primaryPaint.color = withAlpha(textColor, alpha)
                            canvas.drawText(wt, wx, wy, primaryPaint)
                        }
                        lyricPosMs <= ws -> {
                            primaryPaint.color = withAlpha(textColor, unsungAlpha * alpha)
                            canvas.drawText(wt, wx, wy, primaryPaint)
                        }
                        else -> {
                            val prog = ((lyricPosMs - ws).toFloat() / (we - ws).coerceAtLeast(1L)).coerceIn(0f, 1f)
                            val splitX = wx + ww * prog
                            primaryPaint.color = withAlpha(textColor, unsungAlpha * alpha)
                            canvas.drawText(wt, wx, wy, primaryPaint)
                            canvas.save()
                            canvas.clipRect(wx, clipTop, splitX, clipBottom)
                            primaryPaint.color = withAlpha(textColor, alpha)
                            canvas.drawText(wt, wx, wy, primaryPaint)
                            canvas.restore()
                        }
                    }
                }
            } else {
                // Smooth line fallback (no word timings)
                primaryPaint.color = withAlpha(textColor, alpha)
                canvas.drawText(primaryText, drawX, baseline, primaryPaint)
            }

            if (overflowing) {
                val fadeW = min(14f * density, viewW * 0.2f)
                applyEdgeFade(canvas, left, clipTop, left + viewW, clipBottom, fadeW, scrollOffset > 1f, scrollOffset < cachedPrimaryWidth - viewW - 1f)
            }
            canvas.restoreToCount(layerSave)
        }
    }

    private companion object {
        const val PREF_Y = "desktop_lyrics_y"
    }
}

private fun buildClosedCatmullRomNative(xs: FloatArray, ys: FloatArray, count: Int, out: Path) {
    out.reset()
    if (count < 3) return
    out.moveTo(xs[0], ys[0])
    for (i in 0 until count) {
        val p0 = (i - 1 + count) % count
        val p1 = i
        val p2 = (i + 1) % count
        val p3 = (i + 2) % count
        val c1x = xs[p1] + (xs[p2] - xs[p0]) / 6f
        val c1y = ys[p1] + (ys[p2] - ys[p0]) / 6f
        val c2x = xs[p2] - (xs[p3] - xs[p1]) / 6f
        val c2y = ys[p2] - (ys[p3] - ys[p1]) / 6f
        out.cubicTo(c1x, c1y, c2x, c2y, xs[p2], ys[p2])
    }
    out.close()
}
