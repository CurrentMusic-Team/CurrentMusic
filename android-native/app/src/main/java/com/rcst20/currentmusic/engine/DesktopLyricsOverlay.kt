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
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.provider.Settings
import android.text.TextPaint
import android.text.TextUtils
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
import coil.ImageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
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
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(detailsIntent) }
    }
}

/**
 * System-level rounded capsule desktop lyrics overlay showing active cover art, lyric line,
 * optional translation, playback progress bar, real-time audio spectrum bars, and quick controls.
 */
internal class DesktopLyricsOverlay(
    private val app: Application,
    private val runtime: EngineRuntime
) {
    private val windowManager = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val prefs = app.getSharedPreferences("engine_style", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val imageLoader by lazy { ImageLoader(app) }

    private var rootView: CapsuleContainer? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var tickJob: Job? = null
    private var hideControlsJob: Job? = null

    private var lastLoadedUrl: String? = null
    private var coverBitmap: Bitmap? = null
    private val audioSample = AudioVisualSample()
    private val desktopPreferences = DesktopLyricsPreferences(app)
    private var geometry = ""
    private var attachedLocked = false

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
        refreshSnapshot(now, lyrics)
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
        rootView?.let { view ->
            runCatching { windowManager.removeViewImmediate(view) }
        }
        rootView = null
        windowParams = null
        geometry = ""
        lastLoadedUrl = null
    }

    private fun buildFlags(locked: Boolean): Int {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (locked) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        return flags
    }

    private fun startTickLoop() {
        tickJob?.cancel()
        tickJob = scope.launch {
            while (isActive) {
                if (!(app.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).isInteractive) {
                    delay(500L); continue
                }
                val now = runtime.now.value
                val lyrics = runtime.currentLyrics.value
                refreshSnapshot(now, lyrics)
                val reduced = !ValueAnimator.areAnimatorsEnabled()
                val activeEnergy = !reduced && runtime.spectrumProcessor.sampleAtPlayhead(audioSample, now.playing) &&
                    (audioSample.loudness > 0.02f || audioSample.bands.any { it > 0.015f })
                delay(if (!reduced && (now.playing || activeEnergy)) 33L else 220L)
            }
        }
    }

    private fun refreshSnapshot(now: NowPlaying, lyrics: LyricDocument?) {
        val view = rootView?.canvasView ?: return
        val track = now.track
        if (track == null) {
            view.setSnapshot(
                primary = "",
                secondary = "",
                progress = 0f,
                playing = false,
                bands = FloatArray(SpectrumAudioProcessor.BAND_COUNT)
            )
            return
        }
        val pos = runtime.currentPlaybackPositionMs() + desktopPreferences.offset
        val duration = now.knownDuration()
        val progress = if (duration > 0L) (runtime.currentPlaybackPositionMs().toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f

        updateGeometry()
        val lines = lyrics?.lines.orEmpty()
        var highlight = 0f
        var primaryText = track.title
        var secondaryText = track.artist.ifBlank { track.provider.label }
        if (lyrics?.instrumental == true) {
            primaryText = "纯音乐，请欣赏"
            secondaryText = "${track.title} · ${track.artist.ifBlank { track.provider.label }}"
        } else if (lines.isNotEmpty()) {
            var idx = if (lyrics?.hasTimestamps == false) -1 else findActiveLine(lines, pos)
            fun real(index: Int): Boolean = lines.getOrNull(index)?.text?.trim()?.let {
                it.isNotBlank() && it !in setOf("♪", "♫", "♬", "前奏", "间奏", "尾奏", "纯音乐，请欣赏")
            } == true
            while (idx >= 0 && !real(idx)) idx--
            if (idx < 0) idx = lines.indices.firstOrNull(::real) ?: -1
            if (idx >= 0) {
                val line = lines[idx]
                primaryText = line.text.ifBlank { track.title }
                if (line.words.joinToString("") { it.text } == line.text) {
                    highlight = line.words.sumOf { word ->
                        (word.text.length * ((pos - word.start).toFloat() / (word.end - word.start).coerceAtLeast(1)).coerceIn(0f, 1f)).toDouble()
                    }.toFloat()
                } else if (pos >= line.start) highlight = line.text.length.toFloat()
                secondaryText = if (view.showTranslation && line.translation.isNotBlank()) {
                    line.translation
                } else {
                    "${track.title} · ${track.artist.ifBlank { track.provider.label }}"
                }
            } else {
                val first = lines.first()
                primaryText = track.title
                secondaryText = if (first.text.isNotBlank()) first.text else track.artist
            }
        }

        val reduced = !ValueAnimator.areAnimatorsEnabled()
        val hasAudio = !reduced && now.playing && runtime.spectrumProcessor.sampleAtPlayhead(audioSample, playingHint = true)
        if (!hasAudio) audioSample.clear()
        view.setSnapshot(
            primary = primaryText,
            secondary = secondaryText,
            progress = progress,
            playing = !reduced && now.playing,
            bands = audioSample.bands,
            highlight = highlight
        )
    }

    private fun updateGeometry() {
        val root = rootView ?: return
        val params = windowParams ?: return
        val metrics = app.resources.displayMetrics
        val bounds = if (android.os.Build.VERSION.SDK_INT >= 30) {
            val window = windowManager.maximumWindowMetrics
            val insets = window.windowInsets.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
            android.graphics.Rect(insets.left, insets.top, window.bounds.width() - insets.right, window.bounds.height() - insets.bottom)
        } else android.graphics.Rect(0, (24 * metrics.density).toInt(), metrics.widthPixels, metrics.heightPixels - (48 * metrics.density).toInt())
        val signature = "$bounds:${root.height}:${desktopPreferences.vertical}:${desktopPreferences.fontSize}:$attachedLocked:${desktopPreferences.opacity}"
        if (signature == geometry) return
        geometry = signature
        params.width = min(bounds.width() - (24 * metrics.density).toInt(), (480 * metrics.density).toInt()).coerceAtLeast(1)
        params.x = if (!prefs.contains(PREF_X)) bounds.left + (bounds.width() - params.width) / 2
            else params.x.coerceIn(bounds.left, (bounds.right - params.width).coerceAtLeast(bounds.left))
        val safeHeight = root.height.coerceAtLeast((150 * metrics.density).toInt())
        val maximumY = (bounds.bottom - safeHeight).coerceAtLeast(bounds.top)
        params.y = desktopPreferences.vertical?.let { bounds.top + ((maximumY - bounds.top) * it).toInt() }
            ?: params.y.coerceIn(bounds.top, maximumY)
        val maxOpacity = if (android.os.Build.VERSION.SDK_INT >= 31) {
            app.getSystemService(android.hardware.input.InputManager::class.java).maximumObscuringOpacityForTouch
        } else 1f
        params.alpha = if (attachedLocked) min(desktopPreferences.opacity, (maxOpacity - .01f).coerceAtLeast(0f)) else desktopPreferences.opacity
        runCatching { windowManager.updateViewLayout(root, params) }
    }

    private fun findActiveLine(lines: List<LyricLine>, timeMs: Long): Int {
        var lo = 0
        var hi = lines.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].start <= timeMs) lo = mid + 1 else hi = mid
        }
        return lo - 1
    }

    private fun updateCover(rawUrl: String) {
        val clean = rawUrl.toHttpUrlOrNull()
            ?.takeIf { it.isHttps && it.username.isBlank() && it.password.isBlank() }
            ?.toString()
        if (clean == lastLoadedUrl) return
        lastLoadedUrl = clean
        coverBitmap = null
        rootView?.canvasView?.setCoverBitmap(null)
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
        private var downRawX = 0f
        private var downRawY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false

        init {
            clipToPadding = false
            clipChildren = false
            addView(
                canvasView,
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            )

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
                    val lp = LinearLayout.LayoutParams(dp(30), dp(30)).apply {
                        marginStart = dp(4)
                        marginEnd = dp(4)
                    }
                    layoutParams = lp
                    setOnClickListener {
                        setControlsVisible(true)
                        onClick()
                    }
                }

            val prevBtn = makeActionButton(R.drawable.ic_previous, "上一首") { runtime.move(-1, true) }
            playPauseButton = makeActionButton(R.drawable.ic_pause, "播放或暂停") { runtime.toggle() }
            val nextBtn = makeActionButton(R.drawable.ic_next, "下一首") { runtime.move(1, true) }
            val lockBtn = makeActionButton(R.drawable.ic_shield, "锁定触摸穿透") {
                runtime.setDesktopLyricsLocked(true)
            }
            val openBtn = makeActionButton(R.drawable.ic_maximize, "打开播放器") {
                setControlsVisible(false)
                val intent = Intent(app, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                runCatching { app.startActivity(intent) }
            }
            val closeBtn = makeActionButton(R.drawable.ic_clear, "关闭桌面歌词") {
                runtime.setDesktopLyricsEnabled(false)
            }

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
                    val lp = windowParams
                    startX = lp?.x ?: 0
                    startY = lp?.y ?: 0
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(ev.rawX - downRawX) > touchSlop || abs(ev.rawY - downRawY) > touchSlop) {
                        dragging = true
                        return true
                    }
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
                    startX = lp.x
                    startY = lp.y
                    dragging = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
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
                    if (dragging) {
                        prefs.edit().putInt(PREF_X, lp.x).putInt(PREF_Y, lp.y).apply()
                        desktopPreferences.vertical = null
                        geometry = ""
                    } else {
                        setControlsVisible(controlsBar.visibility != View.VISIBLE)
                    }
                    dragging = false
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    }

    private inner class CapsuleCanvasView(context: Context) : View(context) {
        private val density get() = resources.displayMetrics.density
        private val scaledDensity get() = resources.displayMetrics.scaledDensity
        var showTranslation = true
        private var primaryText = ""
        private var secondaryText = ""
        private var progressRatio = 0f
        private var highlighted = 0f
        private var isPlaying = false
        private var coverBmp: Bitmap? = null
        private var coverShader: BitmapShader? = null
        private val shaderMatrix = Matrix()
        private val glowMatrix = Matrix()
        private val selectedPath = android.graphics.Path()
        private val glowState = CircularGlowState()
        private var lastFrame = 0L
        private var lineChangedAt = 0L
        private var lastFont = desktopPreferences.fontSize
        private var mainLayout: android.text.StaticLayout? = null
        private var subLayout: android.text.StaticLayout? = null
        private var layoutKey = ""
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF10131B.toInt() }
        private val coverPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF35415C.toInt() }
        private val primaryPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xCCDDE4F3.toInt(); textSize = lastFont * scaledDensity
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        private val secondaryPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xDDE2E8F0.toInt(); textSize = lastFont * 0.74f * scaledDensity
        }
        private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB7CFFF.toInt() }
        private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x30FFFFFF }
        private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.RadialGradient(0f, 0f, 1f,
                intArrayOf(0xB077A5FF.toInt(), 0x508B5CF6, 0x008B5CF6), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
        }
        private val rect = RectF()
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            // Fixed text envelope: lyric animation never resizes the native window.
            val textHeight = lastFont * scaledDensity * 4.8f
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (max(84f * density, textHeight) + 58f * density).toInt())
        }
        fun setCoverBitmap(bitmap: Bitmap?) {
            coverBmp = bitmap
            coverShader = bitmap?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
            invalidate()
        }
        fun setSnapshot(primary: String, secondary: String, progress: Float, playing: Boolean,
            bands: FloatArray, highlight: Float = 0f) {
            if (primary != primaryText || secondary != secondaryText) {
                lineChangedAt = if (ValueAnimator.areAnimatorsEnabled()) android.os.SystemClock.uptimeMillis() else 0L
            }
            primaryText = primary; secondaryText = secondary; progressRatio = progress; highlighted = highlight
            isPlaying = playing
            val newFont = desktopPreferences.fontSize
            if (newFont != lastFont || primaryPaint.textSize != newFont * scaledDensity) {
                lastFont = newFont; primaryPaint.textSize = newFont * scaledDensity
                secondaryPaint.textSize = newFont * .74f * scaledDensity
                layoutKey = ""; requestLayout()
            }
            val clock = android.os.SystemClock.elapsedRealtime()
            val dt = if (lastFrame == 0L) .033f else ((clock - lastFrame) / 1000f).coerceIn(.001f, .05f)
            lastFrame = clock
            if (ValueAnimator.areAnimatorsEnabled()) {
                advanceCircularGlow(glowState, dt, .75f, playing, !desktopPreferences.glow, runtime.spectrumProcessor, 1f)
            } else {
                glowState.loudness = 0f; glowState.beatPos = 0f; glowState.glowLuma = 0f; glowState.smoothedBands.fill(0f)
            }
            contentDescription = "$primary · $secondary"
            invalidate()
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat(); val h = height.toFloat()
            if (w <= 0 || h <= 0) return
            val inset = 14f * density
            val top = inset; val bottom = h - 44f * density
            val cy = (top + bottom) / 2f
            if (desktopPreferences.glow) {
                val energy = (.18f + glowState.loudness * .4f + glowState.beatPos * .42f).coerceIn(0f, 1f)
                haloPaint.alpha = (180f * desktopPreferences.glowStrength * energy).toInt().coerceIn(0, 255)
                haloPaint.shader?.setLocalMatrix(glowMatrix.apply {
                    reset(); setScale(w * (.56f + glowState.beatPos * .025f), (bottom - top) * .86f); postTranslate(w / 2, cy)
                })
                canvas.drawRect(0f, 0f, w, h, haloPaint)
            }
            rect.set(inset, top, w - inset, bottom)
            canvas.drawRoundRect(rect, 28f * density, 28f * density, bgPaint)
            val coverSize = 44f * density
            val coverX = inset + 12f * density
            val coverY = cy - coverSize / 2
            val shader = coverShader; val bmp = coverBmp
            if (shader != null && bmp != null && bmp.width > 0 && bmp.height > 0) {
                val scale = max(coverSize / bmp.width, coverSize / bmp.height)
                shader.setLocalMatrix(shaderMatrix.apply {
                    reset(); setScale(scale, scale)
                    postTranslate(coverX + (coverSize - bmp.width * scale) / 2, coverY + (coverSize - bmp.height * scale) / 2)
                })
                coverPaint.shader = shader
                canvas.drawCircle(coverX + coverSize / 2, cy, coverSize / 2, coverPaint)
            } else canvas.drawCircle(coverX + coverSize / 2, cy, coverSize / 2, fallbackPaint)
            val left = coverX + coverSize + 12f * density
            val right = w - inset - 38f * density
            val textWidth = (right - left).toInt().coerceAtLeast(1)
            val key = "$primaryText\n$secondaryText\n$textWidth\n$lastFont"
            if (key != layoutKey) {
                fun layout(text: String, paint: TextPaint) = android.text.StaticLayout.Builder.obtain(text, 0, text.length, paint, textWidth)
                    .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
                mainLayout = layout(primaryText.ifBlank { "OpenCM" }, primaryPaint)
                subLayout = layout(secondaryText, secondaryPaint)
                layoutKey = key
            }
            val main = mainLayout ?: return
            val sub = subLayout
            val combined = main.height + (sub?.height ?: 0) + 5f * density
            val y = max(top + 10f * density, cy - combined / 2)
            val transition = if (lineChangedAt == 0L || !ValueAnimator.areAnimatorsEnabled()) 1f
                else ((android.os.SystemClock.uptimeMillis() - lineChangedAt) / 420f).coerceIn(0f, 1f)
            val reveal = EngineMotion.SmoothDecelEasing.transform(transition)
            canvas.saveLayerAlpha(left, top, right, bottom, (190 + 65 * reveal).toInt())
            canvas.translate(left, y + (1f - reveal) * 4f * density)
            primaryPaint.color = 0xCCDDE4F3.toInt(); main.draw(canvas)
            if (highlighted > 0f) {
                val count = highlighted.toInt().coerceIn(0, main.text.length)
                selectedPath.reset(); main.getSelectionPath(0, count, selectedPath)
                if (count < main.text.length) {
                    val line = main.getLineForOffset(count)
                    val x1 = main.getPrimaryHorizontal(count); val x2 = main.getPrimaryHorizontal(count + 1)
                    val next = x1 + (x2 - x1) * (highlighted - count).coerceIn(0f, 1f)
                    selectedPath.addRect(min(x1, next), main.getLineTop(line).toFloat(), max(x1, next),
                        main.getLineBottom(line).toFloat(), android.graphics.Path.Direction.CW)
                }
                canvas.save(); canvas.clipPath(selectedPath)
                primaryPaint.color = Color.WHITE; main.draw(canvas); canvas.restore()
                primaryPaint.color = 0xCCDDE4F3.toInt()
            }
            if (sub != null && secondaryText.isNotBlank()) {
                canvas.translate(0f, main.height + 5f * density); sub.draw(canvas)
            }
            canvas.restore()
            if (transition < 1f) postInvalidateOnAnimation()
            val progressY = bottom - 6f * density
            rect.set(left, progressY, right, progressY + 2f * density)
            canvas.drawRoundRect(rect, density, density, trackPaint)
            rect.right = left + (right - left) * progressRatio.coerceIn(0f, 1f)
            canvas.drawRoundRect(rect, density, density, accentPaint)
            val spectrumLeft = right + 10f * density
            for (i in 0 until 6) {
                val value = glowState.smoothedBands[(i * 2).coerceAtMost(glowState.smoothedBands.lastIndex)]
                val barHeight = (3f + value * 22f) * density
                val x = spectrumLeft + i * 3f * density
                rect.set(x, cy - barHeight / 2, x + 1.5f * density, cy + barHeight / 2)
                canvas.drawRoundRect(rect, density, density, accentPaint)
            }
        }
    }

    private companion object {
        const val PREF_X = "desktop_lyrics_x"
        const val PREF_Y = "desktop_lyrics_y"
    }
}
