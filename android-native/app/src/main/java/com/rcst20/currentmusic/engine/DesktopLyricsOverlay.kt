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
        val maxWidth = min(metrics.widthPixels - (24f * density).toInt(), (372f * density).toInt())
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
        val pos = runtime.currentPlaybackPositionMs()
        val duration = now.duration.coerceAtLeast(track.durationMs).coerceAtLeast(0L)
        val progress = if (duration > 0L) (pos.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f

        val lines = lyrics?.lines.orEmpty()
        var primaryText = track.title
        var secondaryText = track.artist.ifBlank { track.provider.label }
        if (lyrics?.instrumental == true && lines.isEmpty()) {
            primaryText = "纯音乐，请欣赏"
            secondaryText = "${track.title} · ${track.artist.ifBlank { track.provider.label }}"
        } else if (lines.isNotEmpty()) {
            val idx = findActiveLine(lines, pos)
            if (idx >= 0) {
                val line = lines[idx]
                primaryText = line.text.ifBlank { track.title }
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
            bands = audioSample.bands
        )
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
        private val density = resources.displayMetrics.density
        private val scaledDensity = resources.displayMetrics.scaledDensity

        var showTranslation: Boolean = true
        private var primaryText: String = ""
        private var secondaryText: String = ""
        private var progressRatio: Float = 0f
        private var isPlaying: Boolean = false
        private val targetBands = FloatArray(10)
        private val visualBands = FloatArray(10)
        private var coverBmp: Bitmap? = null
        private var coverShader: BitmapShader? = null
        private val shaderMatrix = Matrix()
        private val musicPlaceholder = ContextCompat.getDrawable(context, R.drawable.ic_music)

        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xDC131722.toInt()
            style = Paint.Style.FILL
        }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x36FFFFFF
            style = Paint.Style.STROKE
            strokeWidth = 1f * density
        }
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
            textSize = 14.5f * scaledDensity
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(2f * density, 0f, 1f * density, 0x66000000)
        }
        private val secondaryPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xBFCBD5E1.toInt()
            textSize = 11.5f * scaledDensity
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

        private val capsuleRect = RectF()
        private val progressTrackRect = RectF()
        private val progressFillRect = RectF()
        private val barRect = RectF()

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val desiredWidth = MeasureSpec.getSize(widthMeasureSpec)
            val desiredHeight = (74f * density).toInt()
            setMeasuredDimension(desiredWidth, desiredHeight)
        }

        fun setCoverBitmap(bitmap: Bitmap?) {
            coverBmp = bitmap
            coverShader = bitmap?.let {
                BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }
            invalidate()
        }

        fun setSnapshot(
            primary: String,
            secondary: String,
            progress: Float,
            playing: Boolean,
            bands: FloatArray
        ) {
            primaryText = primary
            secondaryText = secondary
            progressRatio = progress
            isPlaying = playing

            // Downsample 12 FFT bands smoothly into 10 visual capsule bars
            for (i in 0 until 10) {
                val srcIdx = (i * bands.size) / 10
                val raw = bands.getOrElse(srcIdx) { 0f }
                targetBands[i] = if (playing) max(0.08f, raw) else 0.08f
                val step = if (targetBands[i] > visualBands[i]) 0.45f else 0.22f
                visualBands[i] += (targetBands[i] - visualBands[i]) * step
            }
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val inset = 1f * density
            val radius = min(h / 2f, 28f * density)
            capsuleRect.set(inset, inset, w - inset, h - inset)
            canvas.drawRoundRect(capsuleRect, radius, radius, bgPaint)
            canvas.drawRoundRect(capsuleRect, radius, radius, borderPaint)

            // Circular cover on left
            val coverSize = 46f * density
            val coverLeft = 14f * density
            val coverCenterX = coverLeft + coverSize / 2f
            val coverCenterY = h / 2f
            val coverRadius = coverSize / 2f

            val shader = coverShader
            val bmp = coverBmp
            if (shader != null && bmp != null && bmp.width > 0 && bmp.height > 0) {
                val scale = max(coverSize / bmp.width.toFloat(), coverSize / bmp.height.toFloat())
                val dx = coverLeft + (coverSize - bmp.width * scale) / 2f
                val dy = (coverCenterY - coverRadius) + (coverSize - bmp.height * scale) / 2f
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
                    icon.setBounds(
                        coverCenterX.toInt() - iconHalf,
                        coverCenterY.toInt() - iconHalf,
                        coverCenterX.toInt() + iconHalf,
                        coverCenterY.toInt() + iconHalf
                    )
                    icon.setTint(0xFF94A3B8.toInt())
                    icon.draw(canvas)
                }
            }
            canvas.drawCircle(coverCenterX, coverCenterY, coverRadius, coverRimPaint)

            // Right-side 10-bar real-time spectrum
            val spectrumWidth = 42f * density
            val spectrumRight = w - 16f * density
            val spectrumLeft = spectrumRight - spectrumWidth
            val spectrumCenterY = h / 2f
            val barCount = 10
            val barGap = 1.6f * density
            val barWidth = (spectrumWidth - barGap * (barCount - 1)) / barCount
            val maxBarHeight = 30f * density
            val minBarHeight = 4f * density

            for (i in 0 until barCount) {
                val level = visualBands[i].coerceIn(0f, 1f)
                val barH = minBarHeight + (maxBarHeight - minBarHeight) * level
                val left = spectrumLeft + i * (barWidth + barGap)
                val top = spectrumCenterY - barH / 2f
                val bottom = spectrumCenterY + barH / 2f
                barRect.set(left, top, left + barWidth, bottom)
                val blend = i / (barCount - 1f)
                val baseColor = ColorUtils.blendARGB(0xFF6EB5FF.toInt(), 0xFFC084FC.toInt(), blend)
                barPaint.color = if (isPlaying) {
                    ColorUtils.setAlphaComponent(baseColor, (150 + (level * 105).toInt()).coerceIn(140, 255))
                } else {
                    0x5594A3B8
                }
                val capRadius = barWidth / 2f
                canvas.drawRoundRect(barRect, capRadius, capRadius, barPaint)
            }

            // Center text & progress bar
            val textLeft = coverLeft + coverSize + 12f * density
            val textRight = spectrumLeft - 12f * density
            val availableWidth = (textRight - textLeft).coerceAtLeast(24f * density)

            val mainLine = TextUtils.ellipsize(
                primaryText.ifBlank { "OpenCM" },
                primaryPaint,
                availableWidth,
                TextUtils.TruncateAt.END
            ).toString()

            val subLine = TextUtils.ellipsize(
                secondaryText,
                secondaryPaint,
                availableWidth,
                TextUtils.TruncateAt.END
            ).toString()

            val hasSub = subLine.isNotBlank()
            val primaryY = if (hasSub) 29f * density else 37f * density
            canvas.drawText(mainLine, textLeft, primaryY, primaryPaint)
            if (hasSub) {
                canvas.drawText(subLine, textLeft, 47f * density, secondaryPaint)
            }

            // Slim bottom progress bar inside text column
            val progressTop = if (hasSub) 57f * density else 52f * density
            val progressHeight = 3f * density
            progressTrackRect.set(textLeft, progressTop, textRight, progressTop + progressHeight)
            val trackRadius = progressHeight / 2f
            canvas.drawRoundRect(progressTrackRect, trackRadius, trackRadius, trackPaint)

            if (progressRatio > 0.002f) {
                val fillEnd = textLeft + availableWidth * progressRatio
                progressFillRect.set(textLeft, progressTop, fillEnd, progressTop + progressHeight)
                progressPaint.shader = LinearGradient(
                    textLeft,
                    progressTop,
                    textRight,
                    progressTop,
                    0xFF6EB5FF.toInt(),
                    0xFFA78BFA.toInt(),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRoundRect(progressFillRect, trackRadius, trackRadius, progressPaint)
            }
        }
    }

    private companion object {
        const val PREF_X = "desktop_lyrics_x"
        const val PREF_Y = "desktop_lyrics_y"
    }
}
