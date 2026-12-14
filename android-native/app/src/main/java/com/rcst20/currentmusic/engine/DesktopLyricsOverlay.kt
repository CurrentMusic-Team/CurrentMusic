package com.rcst20.currentmusic.engine

import android.animation.ValueAnimator
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.text.TextPaint
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.compose.ui.graphics.toArgb
import coil.ImageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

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

/**
 * Island-style desktop lyrics overlay: cover, current line plus translation or next line, progress,
 * spectrum bars and the same audio-reactive glow envelope the player page uses.
 */
internal class DesktopLyricsOverlay(
    private val app: Application,
    private val runtime: EngineRuntime
) {
    private val windowManager = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val prefs = app.getSharedPreferences("engine_style", Context.MODE_PRIVATE)
    private val appearance = DesktopLyricsPreferences(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val imageLoader by lazy { ImageLoader(app) }

    private var rootView: CapsuleContainer? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var tickJob: Job? = null
    private var hideControlsJob: Job? = null

    private var lastLoadedUrl: String? = null
    private var coverBitmap: Bitmap? = null
    private val envelope = GlowEnvelope()
    private val lyricSettings = app.getSharedPreferences("engine_lyrics", Context.MODE_PRIVATE)
    private val playerSettings = app.getSharedPreferences("engine_style", Context.MODE_PRIVATE)
    private var attachedLocked = false
    private var lastFrameAt = 0L

    fun sync(
        enabled: Boolean,
        locked: Boolean,
        showTranslation: Boolean,
        now: NowPlaying,
        lyrics: LyricDocument?
    ) {
        val shouldShow = enabled && hasOverlayPermission(app) && now.track != null
        if (!shouldShow) {
            detach()
            return
        }
        ensureAttached(locked)
        val container = rootView ?: return
        val params = windowParams ?: return
        if (attachedLocked != locked) {
            attachedLocked = locked
            params.flags = buildFlags(locked)
            if (locked) setControlsVisible(false)
            runCatching { windowManager.updateViewLayout(container, params) }
        }
        updateCover(now.track?.artwork.orEmpty())
        container.canvasView.showTranslation = showTranslation
        container.updatePlayPauseIcon(now.playing || now.wantsPlay)
        applyGeometry(container, params)
        if (!now.playing) refreshSnapshot(now, lyrics)
    }

    private fun applyGeometry(container: CapsuleContainer, params: WindowManager.LayoutParams) {
        val metrics = app.resources.displayMetrics
        val density = metrics.density
        val maxY = (metrics.heightPixels - container.height).coerceAtLeast(0)
        val newY = (appearance.vertical?.let { (maxY * it).toInt() } ?: params.y).coerceIn(0, maxY)
        val width = min(metrics.widthPixels - (24f * density).toInt(), (480f * density).toInt())
        val x = params.x.coerceIn(0, (metrics.widthPixels - width).coerceAtLeast(0))
        if (params.y != newY || params.alpha != appearance.opacity || params.width != width || params.x != x) {
            params.y = newY
            params.x = x
            params.width = width
            params.alpha = appearance.opacity
            runCatching { windowManager.updateViewLayout(container, params) }
        }
    }

    private fun ensureAttached(locked: Boolean) {
        if (rootView != null) return
        val metrics = app.resources.displayMetrics
        val density = metrics.density
        val maxWidth = min(metrics.widthPixels - (24f * density).toInt(), (480f * density).toInt())
        val defaultX = ((metrics.widthPixels - maxWidth) / 2).coerceAtLeast(0)
        val defaultY = (96f * density).toInt()
        val savedX = prefs.getInt(PREF_X, defaultX)
            .coerceIn(0, (metrics.widthPixels - maxWidth).coerceAtLeast(0))
        val savedY = prefs.getInt(PREF_Y, defaultY)
            .coerceIn(0, (metrics.heightPixels - (120f * density).toInt()).coerceAtLeast(0))

        attachedLocked = locked
        val params = WindowManager.LayoutParams(
            maxWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            buildFlags(locked),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = savedX
            y = savedY
            alpha = appearance.opacity
        }

        val container = CapsuleContainer(app)
        try {
            windowManager.addView(container, params)
            rootView = container
            windowParams = params
            startTickLoop()
        } catch (_: SecurityException) {
            runtime.onOverlayPermissionRevoked()
            detach()
        } catch (_: Throwable) {
            detach()
        }
    }

    fun detach() {
        tickJob?.cancel()
        tickJob = null
        hideControlsJob?.cancel()
        hideControlsJob = null
        rootView?.let { view -> runCatching { windowManager.removeViewImmediate(view) } }
        rootView = null
        windowParams = null
        lastFrameAt = 0L
        envelope.reset()
    }

    private fun buildFlags(locked: Boolean): Int {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (locked) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        return flags
    }

    private fun startTickLoop() {
        tickJob?.cancel()
        tickJob = scope.launch {
            val power = app.getSystemService(Context.POWER_SERVICE) as PowerManager
            var lastGeometry = 0L
            while (isActive) {
                if (!power.isInteractive) {
                    delay(500L)
                    continue
                }
                val container = rootView ?: break
                val frame = awaitFrame()
                if (rootView !== container) break
                if (frame - lastGeometry >= 250_000_000L) {
                    windowParams?.let { applyGeometry(container, it) }
                    lastGeometry = frame
                }
                val now = runtime.now.value
                val lyrics = runtime.currentLyrics.value
                val reduced = !ValueAnimator.areAnimatorsEnabled()
                val frameAt = SystemClock.elapsedRealtime()
                val dt = if (lastFrameAt == 0L) 0.033f
                else ((frameAt - lastFrameAt) / 1000f).coerceIn(0.001f, 0.05f)
                lastFrameAt = frameAt
                val active = !reduced && (now.playing || envelope.loudness > 0.01f || envelope.beatPos > 0.01f)
                if (reduced) {
                    envelope.reset()
                    envelope.activeFactor = if (now.playing) 0.55f else 0f
                } else {
                    envelope.advance(dt, playerSettings.getFloat("player_glow_sensitivity", 0.75f),
                        now.playing, runtime.spectrumProcessor, playerSettings.getFloat("player_speed", 1f),
                        playerSettings.getFloat(PlayerAppearance.VOCAL_BOOST_KEY, PlayerAppearance.DEFAULT_VOCAL_BOOST))
                }
                refreshSnapshot(now, lyrics, runtime.displayPosition(frame))
                if (!active && !now.playing) delay(200L)
            }
        }
    }

    private fun refreshSnapshot(now: NowPlaying, lyrics: LyricDocument?, rawPos: Long = runtime.currentPlaybackPositionMs()) {
        val view = rootView?.canvasView ?: return
        val track = now.track
        if (track == null) {
            view.setSnapshot("", "", 0f, false, false)
            return
        }
        val pos = rawPos + lyricSettings.getInt("offset.${track.key}", 0) + appearance.offset
        var cue: LyricLine? = null
        val duration = now.duration.coerceAtLeast(track.durationMs).coerceAtLeast(0L)
        val progress = if (duration > 0L) (rawPos.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f

        val lines = lyrics?.lines.orEmpty()
        var primaryText = track.title
        var secondaryText = track.artist.ifBlank { track.provider.label }
        if (lyrics?.instrumental == true && lines.isEmpty()) {
            primaryText = "纯音乐，请欣赏"
            secondaryText = "${track.title} · ${track.artist.ifBlank { track.provider.label }}"
        } else if (lines.isNotEmpty()) {
            val idx = activeLyricIndex(lines, pos)
            if (idx >= 0) {
                val line = lines[idx]
                cue = line
                primaryText = line.text.ifBlank { track.title }
                secondaryText = when {
                    view.showTranslation && line.translation.isNotBlank() -> line.translation
                    idx + 1 < lines.size && lines[idx + 1].text.isNotBlank() -> lines[idx + 1].text
                    else -> "${track.title} · ${track.artist.ifBlank { track.provider.label }}"
                }
            } else {
                primaryText = track.title
                secondaryText = lines.first().text.ifBlank { track.artist }
            }
        }
        view.setSnapshot(primaryText, secondaryText, progress, now.playing, appearance.glow, cue, pos)
    }

    private fun updateCover(rawUrl: String) {
        val clean = rawUrl.toHttpUrlOrNull()
            ?.takeIf { it.isHttps && it.username.isBlank() && it.password.isBlank() }
            ?.toString()
        if (clean == lastLoadedUrl) return
        lastLoadedUrl = clean
        if (clean == null) {
            coverBitmap = null
            rootView?.canvasView?.setCoverBitmap(null)
            return
        }
        val request = ImageRequest.Builder(app)
            .data(clean)
            .size(144)
            .allowHardware(false)
            .target(
                onSuccess = { result ->
                    if (lastLoadedUrl != clean) return@target
                    val bmp = (result as? BitmapDrawable)?.bitmap
                    coverBitmap = bmp
                    rootView?.canvasView?.setCoverBitmap(bmp)
                },
                onError = {
                    if (lastLoadedUrl != clean) return@target
                    coverBitmap = null
                    rootView?.canvasView?.setCoverBitmap(null)
                }
            )
            .build()
        imageLoader.enqueue(request)
    }

    private fun setControlsVisible(visible: Boolean) {
        val container = rootView ?: return
        hideControlsJob?.cancel()
        container.controlsBar.visibility = if (visible) View.VISIBLE else View.GONE
        if (visible) {
            hideControlsJob = scope.launch {
                delay(3500L)
                rootView?.controlsBar?.visibility = View.GONE
            }
        }
    }

    private inner class CapsuleContainer(context: Context) : FrameLayout(context) {
        val canvasView = CapsuleCanvasView(context)
        val controlsBar: LinearLayout
        private val playPauseButton: ImageButton
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        private val swipeThreshold = 32f * resources.displayMetrics.density
        private var downRawX = 0f
        private var downRawY = 0f
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false
        private var swiping = false

        init {
            clipToPadding = false
            clipChildren = false
            addView(canvasView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

            controlsBar = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                visibility = View.GONE
                val padH = dp(10)
                val padV = dp(4)
                setPadding(padH, padV, padH, padV)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(20).toFloat()
                    setColor(0xEB0E121A.toInt())
                    setStroke(dp(1), 0x33FFFFFF)
                }
            }

            fun makeActionButton(iconRes: Int, desc: String, onClick: () -> Unit): ImageButton =
                ImageButton(context).apply {
                    contentDescription = desc
                    setImageResource(iconRes)
                    setColorFilter(0xFFE2E8F0.toInt())
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(0x1FFFFFFF)
                    }
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                    val p = dp(6)
                    setPadding(p, p, p, p)
                    layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply {
                        marginStart = dp(4)
                        marginEnd = dp(4)
                    }
                    setOnClickListener {
                        setControlsVisible(true)
                        onClick()
                    }
                }

            val prevBtn = makeActionButton(R.drawable.ic_previous, "上一首") { runtime.move(-1, true) }
            playPauseButton = makeActionButton(R.drawable.ic_pause, "播放或暂停") { runtime.toggle() }
            val nextBtn = makeActionButton(R.drawable.ic_next, "下一首") { runtime.move(1, true) }
            val lockBtn = makeActionButton(R.drawable.ic_shield, "锁定触摸穿透") { runtime.setDesktopLyricsLocked(true) }
            val openBtn = makeActionButton(R.drawable.ic_maximize, "打开播放器") {
                setControlsVisible(false)
                val intent = Intent(app, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                runCatching { app.startActivity(intent) }
            }
            val closeBtn = makeActionButton(R.drawable.ic_clear, "关闭桌面歌词") { runtime.setDesktopLyricsEnabled(false) }

            controlsBar.addView(prevBtn)
            controlsBar.addView(playPauseButton)
            controlsBar.addView(nextBtn)
            controlsBar.addView(lockBtn)
            controlsBar.addView(openBtn)
            controlsBar.addView(closeBtn)

            val barParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(4)
            }
            addView(controlsBar, barParams)
        }

        fun updatePlayPauseIcon(playing: Boolean) {
            playPauseButton.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        }

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            if (attachedLocked) return false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    downX = ev.x
                    downY = ev.y
                    val lp = windowParams
                    startX = lp?.x ?: 0
                    startY = lp?.y ?: 0
                    dragging = false
                    swiping = false
                    return false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && !swiping) {
                        val dx = ev.rawX - downRawX
                        val dy = ev.rawY - downRawY
                        if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                            if (abs(dx) > abs(dy) * 1.25f) swiping = true else dragging = true
                        }
                    }
                    return dragging || swiping
                }
            }
            return super.onInterceptTouchEvent(ev)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (attachedLocked) return false
            val lp = windowParams ?: return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    downX = event.x
                    downY = event.y
                    startX = lp.x
                    startY = lp.y
                    dragging = false
                    swiping = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (!dragging && !swiping && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        if (abs(dx) > abs(dy) * 1.25f) swiping = true else dragging = true
                    }
                    if (dragging) {
                        val metrics = app.resources.displayMetrics
                        val maxX = (metrics.widthPixels - width).coerceAtLeast(0)
                        val maxY = (metrics.heightPixels - height).coerceAtLeast(0)
                        lp.x = (startX + dx).coerceIn(0, maxX)
                        lp.y = (startY + dy).coerceIn(0, maxY)
                        runCatching { windowManager.updateViewLayout(this, lp) }
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    when {
                        swiping -> {
                            val dx = event.rawX - downRawX
                            if (abs(dx) >= swipeThreshold) runtime.move(if (dx < 0f) 1 else -1, true)
                        }
                        !dragging -> {
                            if (canvasView.isCoverTap(downX, downY)) runtime.toggle()
                            else setControlsVisible(controlsBar.visibility != View.VISIBLE)
                        }
                        else -> {
                            prefs.edit().putInt(PREF_X, lp.x).putInt(PREF_Y, lp.y).apply()
                            appearance.vertical = null
                        }
                    }
                    dragging = false
                    swiping = false
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    swiping = false
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    }

    private inner class CapsuleCanvasView(context: Context) : View(context) {
        private val density = resources.displayMetrics.density
        private val scaledDensity = resources.displayMetrics.scaledDensity

        var showTranslation: Boolean = true
        private var cue: LyricLine? = null
        private var clock = 0L
        private var changedAt = 0L
        private var oldText = ""
        private var measuredFont = 0f
        private var primaryText: String = ""
        private var secondaryText: String = ""
        private var primaryWidth = 0f
        private var secondaryWidth = 0f
        private var measuredTextSize = 0f
        private var sweep: OverlaySweep? = null
        private var progressRatio: Float = 0f
        private var isPlaying: Boolean = false
        private var glowEnabled: Boolean = true
        private var coverBmp: Bitmap? = null
        private var coverShader: BitmapShader? = null
        private val shaderMatrix = Matrix()
        private val musicPlaceholder = ContextCompat.getDrawable(context, R.drawable.ic_music)
        private var palettePrimary = 0xFF4C80FF.toInt()
        private var paletteSecondary = 0xFF8B5CF6.toInt()

        private val capsuleRect = RectF()
        private val capsulePath = Path()
        private val polarPath = Path()
        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val coverRect = RectF()
        private val progressTrackRect = RectF()
        private val progressFillRect = RectF()
        private val barRect = RectF()

        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xE6131722.toInt()
            style = Paint.Style.FILL
        }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x36FFFFFF
            style = Paint.Style.STROKE
            strokeWidth = 1f * density
        }
        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val coverFallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF232B3B.toInt()
            style = Paint.Style.FILL
        }
        private val coverPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val coverRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x42FFFFFF
            style = Paint.Style.STROKE
            strokeWidth = 1.2f * density
        }
        private val primaryPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFF8FAFC.toInt()
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(2f * density, 0f, 1f * density, 0x66000000)
        }
        private val secondaryPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xBFCBD5E1.toInt()
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x30FFFFFF
            style = Paint.Style.FILL
        }
        private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val desiredWidth = MeasureSpec.getSize(widthMeasureSpec)
            val font = appearance.fontSize
            measuredFont = font
            val desiredHeight = (font * scaledDensity * 2.6f + 30f * density).toInt()
            setMeasuredDimension(desiredWidth, desiredHeight)
        }

        fun setCoverBitmap(bitmap: Bitmap?) {
            coverBmp = bitmap
            coverShader = bitmap?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
            if (bitmap != null) {
                extractMeshColors(bitmap)?.let { (primary, secondary) ->
                    palettePrimary = liftGlowColor(primary).toArgb()
                    paletteSecondary = liftGlowColor(secondary).toArgb()
                }
            }
            invalidate()
        }

        fun setSnapshot(primary: String, secondary: String, progress: Float, playing: Boolean, glow: Boolean,
                        line: LyricLine? = null, position: Long = 0L) {
            if (measuredFont != appearance.fontSize) requestLayout()
            val title = primary.replace('\n', ' ')
            val subtitle = secondary.replace('\n', ' ')
            if (line !== cue || title != primaryText) {
                oldText = primaryText
                changedAt = SystemClock.uptimeMillis()
            }
            if (line !== cue || title != primaryText || subtitle != secondaryText) measuredTextSize = 0f
            cue = line
            clock = position
            primaryText = title
            secondaryText = subtitle
            progressRatio = progress
            isPlaying = playing
            glowEnabled = glow
            invalidate()
        }

        // Text motion is driven by media time, so pause, seek and line changes stay synchronized.
        private fun drawCue(canvas: Canvas, text: String, paint: TextPaint, x: Float, y: Float,
                            width: Float, main: Boolean, motion: Boolean) {
            val line = cue
            val overflow = ((if (main) primaryWidth else secondaryWidth) - width).coerceAtLeast(0f)
            val elapsed = (clock - (line?.start ?: 0L)).coerceAtLeast(0L)
            val karaoke = if (main && line != null &&
                lyricSettings.getBoolean(if (line.estimated) "pref.estimated" else "pref.karaoke", true)
            ) sweep else null
            val sung = karaoke?.centerAt(clock) ?: 0f
            val pan = when {
                !motion || overflow <= 0f -> 0f
                karaoke != null -> (sung - width * 0.62f).coerceIn(0f, overflow)
                else -> {
                    val duration = overflow * 1000f / (26f * density)
                    val phase = elapsed.toFloat() % (2f * duration + 2000f)
                    min(phase - 750f, 2f * duration + 2000f - phase).coerceIn(0f, duration) * overflow / duration
                }
            }
            val left = x - pan
            val alpha = paint.alpha
            val fade = if (motion && main) ((SystemClock.uptimeMillis() - changedAt) / 210f).coerceIn(0f, 1f) else 1f
            canvas.save()
            canvas.clipRect(x, y + paint.ascent() - density * 3, x + width, y + paint.descent() + density * 2)
            if (fade < 1f) {
                paint.alpha = ((1f - fade) * alpha).toInt()
                canvas.drawText(oldText, x, y - fade * density * 5, paint)
                postInvalidateOnAnimation()
            }
            val baseline = y + (1f - fade) * density * 5
            paint.alpha = (alpha * fade).toInt()
            if (karaoke == null) {
                canvas.drawText(text, left, baseline, paint)
            } else {
                // Keep the shader fixed at x=0. Translate the glyphs back to their original origin.
                canvas.translate(left + sung, 0f)
                paint.shader = karaoke.gradient
                canvas.drawText(text, -sung, baseline, paint)
                paint.shader = null
            }
            paint.alpha = alpha
            canvas.restore()
        }

        fun isCoverTap(x: Float, y: Float): Boolean = coverRect.contains(x, y)

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val font = appearance.fontSize
            primaryPaint.textSize = font * scaledDensity
            secondaryPaint.textSize = (font - 3f).coerceAtLeast(11f) * scaledDensity

            val coverSize = min(h - 28f * density, 46f * density)
            val spectrumWidth = 30f * density
            val padH = 14f * density
            val gap = 12f * density
            if (measuredTextSize != primaryPaint.textSize) {
                measuredTextSize = primaryPaint.textSize
                primaryWidth = primaryPaint.measureText(primaryText)
                secondaryWidth = secondaryPaint.measureText(secondaryText)
                sweep = cue?.takeIf { it.words.isNotEmpty() && it.text.replace('\n', ' ') == primaryText }
                    ?.let { OverlaySweep(primaryText, primaryPaint, it.words) }
            }
            val textWidth = max(primaryWidth, secondaryWidth)
            val contentWidth = padH + coverSize + gap + textWidth + gap + spectrumWidth + padH
            val pillWidth = min(w, max(contentWidth, 220f * density))
            val left = (w - pillWidth) / 2f
            val inset = 1f * density
            capsuleRect.set(left + inset, inset, left + pillWidth - inset, h - inset)
            val radius = min(capsuleRect.height() / 2f, 28f * density)
            capsulePath.reset()
            capsulePath.addRoundRect(capsuleRect, radius, radius, Path.Direction.CW)
            canvas.drawPath(capsulePath, bgPaint)

            // Audio-reactive glow, clipped to the island outline and driven by the shared envelope.
            if (glowEnabled) drawGlow(canvas)

            val coverCenterX = capsuleRect.left + padH + coverSize / 2f
            val coverCenterY = h / 2f
            val coverRadius = coverSize / 2f
            coverRect.set(coverCenterX - coverRadius, coverCenterY - coverRadius,
                coverCenterX + coverRadius, coverCenterY + coverRadius)
            val shader = coverShader
            val bmp = coverBmp
            if (shader != null && bmp != null && bmp.width > 0 && bmp.height > 0) {
                val scale = max(coverSize / bmp.width.toFloat(), coverSize / bmp.height.toFloat())
                val dx = coverRect.left + (coverSize - bmp.width * scale) / 2f
                val dy = coverRect.top + (coverSize - bmp.height * scale) / 2f
                shaderMatrix.reset()
                shaderMatrix.setScale(scale, scale)
                shaderMatrix.postTranslate(dx, dy)
                shader.setLocalMatrix(shaderMatrix)
                coverPaint.shader = shader
                canvas.drawCircle(coverCenterX, coverCenterY, coverRadius, coverPaint)
            } else {
                canvas.drawCircle(coverCenterX, coverCenterY, coverRadius, coverFallbackPaint)
                musicPlaceholder?.let { icon ->
                    val iconHalf = (11f * density).toInt()
                    icon.setBounds(coverCenterX.toInt() - iconHalf, coverCenterY.toInt() - iconHalf,
                        coverCenterX.toInt() + iconHalf, coverCenterY.toInt() + iconHalf)
                    icon.setTint(0xFF94A3B8.toInt())
                    icon.draw(canvas)
                }
            }
            canvas.drawCircle(coverCenterX, coverCenterY, coverRadius, coverRimPaint)

            val textLeft = coverRect.right + gap
            val spectrumRight = capsuleRect.right - padH
            val spectrumLeft = spectrumRight - spectrumWidth
            val textRight = spectrumLeft - gap
            val availableWidth = (textRight - textLeft).coerceAtLeast(24f * density)
            val motion = ValueAnimator.areAnimatorsEnabled()
            val hasSub = secondaryText.isNotBlank()
            val lineHeight = primaryPaint.textSize * 1.24f
            val blockHeight = if (hasSub) lineHeight + secondaryPaint.textSize * 1.3f else lineHeight
            val primaryY = h / 2f - blockHeight / 2f + primaryPaint.textSize * 0.88f
            drawCue(canvas, primaryText.ifBlank { "OpenCT" }, primaryPaint, textLeft, primaryY, availableWidth, true, motion)
            if (hasSub) drawCue(canvas, secondaryText, secondaryPaint, textLeft,
                primaryY + secondaryPaint.textSize * 1.32f, availableWidth, false, motion)

            val progressHeight = 3f * density
            val progressTop = h - 12f * density
            progressTrackRect.set(textLeft, progressTop, textRight, progressTop + progressHeight)
            canvas.drawRoundRect(progressTrackRect, progressHeight / 2f, progressHeight / 2f, trackPaint)
            if (progressRatio > 0.002f) {
                progressFillRect.set(textLeft, progressTop, textLeft + availableWidth * progressRatio, progressTop + progressHeight)
                progressPaint.shader = android.graphics.LinearGradient(textLeft, progressTop, textRight, progressTop,
                    0xFF6EB5FF.toInt(), 0xFFA78BFA.toInt(), Shader.TileMode.CLAMP)
                canvas.drawRoundRect(progressFillRect, progressHeight / 2f, progressHeight / 2f, progressPaint)
            }

            val barCount = 8
            val barGap = 1.6f * density
            val barWidth = (spectrumWidth - barGap * (barCount - 1)) / barCount
            val maxBarHeight = min(h * 0.42f, 30f * density)
            val minBarHeight = 3f * density
            for (i in 0 until barCount) {
                val band = envelope.smoothedBands[(i * SpectrumAudioProcessor.BAND_COUNT / barCount)
                    .coerceAtMost(SpectrumAudioProcessor.BAND_COUNT - 1)]
                val level = band.coerceIn(0f, 1f)
                val barH = minBarHeight + (maxBarHeight - minBarHeight) * level
                val barLeft = spectrumLeft + i * (barWidth + barGap)
                barRect.set(barLeft, coverCenterY - barH / 2f, barLeft + barWidth, coverCenterY + barH / 2f)
                val baseColor = ColorUtils.blendARGB(palettePrimary, paletteSecondary, i / (barCount - 1f))
                barPaint.color = if (isPlaying) {
                    ColorUtils.setAlphaComponent(baseColor, (150 + (level * 105).toInt()).coerceIn(140, 255))
                } else 0x5594A3B8
                canvas.drawRoundRect(barRect, barWidth / 2f, barWidth / 2f, barPaint)
            }

            canvas.drawPath(capsulePath, borderPaint)
        }

        private fun drawGlow(canvas: Canvas) {
            val strength = appearance.glowStrength
            val active = envelope.activeFactor
            if (active <= 0.01f) return
            val minDim = capsuleRect.height()
            val centerX = capsuleRect.centerX()
            val centerY = capsuleRect.centerY()
            val width = capsuleRect.width()
            canvas.save()
            canvas.clipPath(capsulePath)
            // 1. Breathing halo pool that follows loudness and the beat spring.
            val voice = envelope.vocal
            val haloStrength = ((0.10f + envelope.glowLuma * 0.44f + voice * 0.24f) * strength * active).coerceIn(0f, 0.6f)
            drawPool(canvas, palettePrimary, centerX, centerY, width * (0.46f + voice * 0.20f),
                minDim * (0.86f + envelope.loudness * 0.22f + voice * 0.16f), haloStrength)
            val angle = envelope.orbitPhase * (Math.PI * 2.0)
            val orbit = minDim * (0.12f + envelope.mid * 0.25f)
            drawPool(canvas, paletteSecondary,
                centerX + kotlin.math.cos(angle).toFloat() * orbit,
                centerY + kotlin.math.sin(angle).toFloat() * orbit * 0.4f,
                width * (0.40f + voice * 0.13f), minDim * (0.70f + envelope.beatPos * 0.2f),
                ((0.06f + envelope.glowLuma * 0.26f + envelope.mid * 0.10f) * strength * active).coerceIn(0f, 0.5f))
            // 2. Polar spectrum aura from the same smoothed bands as the player page.
            if (envelope.loudness > 0.01f || envelope.subBass > 0.01f || envelope.glowLuma > 0.01f) {
                val maxPolarR = envelope.outerPolar(centerX, centerY, minDim, playerSettings.getFloat("player_glow_amplitude", 0.5f))
                polarPath.reset()
                buildClosedCatmullRomNative(envelope.polarX, envelope.polarY, POLAR_POINTS, polarPath)
                glowPaint.shader = RadialGradient(centerX, centerY, maxPolarR.coerceAtLeast(1f),
                    intArrayOf(withAlpha(paletteSecondary, 0.30f * strength * active),
                        withAlpha(palettePrimary, 0.22f * strength * active), 0x00000000),
                    floatArrayOf(0f, 0.62f, 1f), Shader.TileMode.CLAMP)
                canvas.drawPath(polarPath, glowPaint)
                val rim = ((envelope.ringPulse * 0.58f + voice * 0.85f + envelope.high * 0.12f) *
                    strength * active).coerceIn(0f, 0.50f)
                if (rim > 0.004f) {
                    rimPaint.strokeWidth = minDim * 0.025f
                    rimPaint.color = withAlpha(paletteSecondary, rim)
                    canvas.drawPath(polarPath, rimPaint)
                }
            }
            // 3. Beat waves travelling outward from the island centre.
            for (i in envelope.waveProgress.indices) {
                val raw = envelope.waveProgress[i]
                if (raw <= 0f) continue
                val eased = 1f - (1f - raw) * (1f - raw)
                val fadeIn = (raw / 0.18f).coerceIn(0f, 1f)
                val fadeOut = (1f - raw) * (1f - raw)
                val waveA = (fadeIn * fadeOut * envelope.waveStrength[i] * 0.34f * strength * active).coerceIn(0f, 0.45f)
                if (waveA <= 0.004f) continue
                val waveColor = ColorUtils.blendARGB(palettePrimary, paletteSecondary, envelope.waveHueMix[i])
                drawPool(canvas, waveColor, centerX, centerY,
                    width * (0.30f + eased * 0.28f), minDim * (0.9f + eased * 0.7f), waveA)
            }
            canvas.restore()
        }

        private fun drawPool(canvas: Canvas, color: Int, x: Float, y: Float, width: Float, height: Float, alpha: Float) {
            if (alpha <= 0.004f) return
            glowPaint.shader = RadialGradient(0f, 0f, 1f,
                intArrayOf(withAlpha(color, alpha), withAlpha(color, alpha * 0.55f), 0x00000000),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            canvas.save()
            canvas.translate(x, y)
            canvas.scale(max(width, 1f), max(height, 1f))
            canvas.drawCircle(0f, 0f, 1f, glowPaint)
            canvas.restore()
        }

        private fun withAlpha(color: Int, alpha: Float): Int =
            ColorUtils.setAlphaComponent(color, (alpha.coerceIn(0f, 1f) * 255).toInt())
    }

    private companion object {
        const val PREF_X = "desktop_lyrics_x"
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

/** Single-line marquee. Sum the advances of simultaneous sweeps for one continuous pan. */
private class OverlaySweep(text: String, paint: TextPaint, words: List<LyricWord>) {
    private val halfFade = paint.textSize * .3f
    val gradient = LinearGradient(
        -halfFade, 0f, halfFade, 0f, paint.color, Color.argb(138, Color.red(paint.color),
            Color.green(paint.color), Color.blue(paint.color)), Shader.TileMode.CLAMP
    )
    private val timelines = mutableListOf<KaraokeTimeline>()

    init {
        // Measure the complete string once to preserve kerning across token boundaries.
        val widths = FloatArray(text.length)
        paint.getTextWidths(text, widths)
        var offset = 0
        var x = 0f
        var segments = mutableListOf<SweepSegment>()
        for (word in words) {
            if (segments.isNotEmpty() && word.start < segments.last().end) {
                timelines.add(KaraokeTimeline(segments))
                segments = mutableListOf()
                x = 0f
            }
            val from = x
            repeat(word.text.length) { x += widths[offset++] }
            segments.add(SweepSegment(word.start, word.end, from, x))
        }
        timelines.add(KaraokeTimeline(segments))
    }

    fun centerAt(time: Long): Float {
        if (timelines.size == 1) return timelines[0].centerAt(time, halfFade)
        var advance = 0f
        for (i in timelines.indices) advance += timelines[i].centerAt(time)
        return advance
    }
}
