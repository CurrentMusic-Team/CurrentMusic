package com.rcst20.currentmusic.engine

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Size
import coil.transform.Transformation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

internal val LocalPlayerAppearance = staticCompositionLocalOf<PlayerAppearance?> { null }

internal enum class PlayerBackdrop(val label: String) { FLOW("流动背景"), FROSTED("封面毛玻璃"), CUSTOM("自定义图片"), SOLID("纯色背景") }
internal class PlayerAppearance(context: Context) {
    companion object {
        const val DEFAULT_GLOW_ENABLED = true
        const val DEFAULT_GLOW_AMPLITUDE = 0.50f
        const val DEFAULT_GLOW_SENSITIVITY = 0.75f
        const val VOCAL_BOOST_KEY = "player_glow_vocal_boost"
        const val DEFAULT_VOCAL_BOOST = 0.70f
        const val DEFAULT_GLOW_OPACITY = 0.45f
        const val DEFAULT_GLOW_CENTER_Y = 0.50f
        const val AUTO_GLOW_CENTER_X = -1f
        const val MIN_GLOW_SCALE = 0.10f
        const val MAX_GLOW_SCALE = 1.00f
        const val MIN_GLOW_CENTER_X = 0.05f
        const val MAX_GLOW_CENTER_X = 0.95f
        const val MIN_GLOW_CENTER_Y = 0.25f
        const val MAX_GLOW_CENTER_Y = 0.75f
    }

    private val preferences = context.getSharedPreferences("engine_style", Context.MODE_PRIVATE)
    var mode by mutableStateOf(PlayerBackdrop.entries.firstOrNull { it.name == preferences.getString("player_background", null) } ?: PlayerBackdrop.FROSTED)
        private set
    var blur by mutableFloatStateOf(preferences.getFloat("player_blur", 35f).coerceIn(0f, 100f)); private set
    var speed by mutableFloatStateOf(preferences.getFloat("player_speed", 1f).coerceIn(0.5f, 2f)); private set
    var image by mutableStateOf(preferences.getString("player_image", "").orEmpty()); private set
    var coverCircle by mutableStateOf(preferences.getBoolean("player_cover_circle", false)); private set
    var glowEnabled by mutableStateOf(preferences.getBoolean("player_glow_enabled", DEFAULT_GLOW_ENABLED)); private set
    var glowAmplitude by mutableFloatStateOf(preferences.getFloat("player_glow_amplitude", DEFAULT_GLOW_AMPLITUDE).coerceIn(MIN_GLOW_SCALE, MAX_GLOW_SCALE)); private set
    var glowSensitivity by mutableFloatStateOf(preferences.getFloat("player_glow_sensitivity", DEFAULT_GLOW_SENSITIVITY).coerceIn(MIN_GLOW_SCALE, MAX_GLOW_SCALE)); private set
    var vocalBoost by mutableFloatStateOf(preferences.getFloat(VOCAL_BOOST_KEY, DEFAULT_VOCAL_BOOST).coerceIn(0f, 1f)); private set
    var glowOpacity by mutableFloatStateOf(preferences.getFloat("player_glow_opacity", DEFAULT_GLOW_OPACITY).coerceIn(MIN_GLOW_SCALE, MAX_GLOW_SCALE)); private set
    /** Negative means automatic: use the centre of the whole window, even in split view. */
    var glowCenterX by mutableFloatStateOf(preferences.getFloat("player_glow_center_x", AUTO_GLOW_CENTER_X).let {
        if (it < 0f) AUTO_GLOW_CENTER_X else it.coerceIn(MIN_GLOW_CENTER_X, MAX_GLOW_CENTER_X)
    }); private set
    var glowCenterY by mutableFloatStateOf(preferences.getFloat("player_glow_center_y", DEFAULT_GLOW_CENTER_Y).coerceIn(MIN_GLOW_CENTER_Y, MAX_GLOW_CENTER_Y)); private set
    // Keep the saved choice intact so toggling mist back on restores it.
    fun effectiveMode(mist: Boolean): PlayerBackdrop =
        if (!mist && mode == PlayerBackdrop.FROSTED) PlayerBackdrop.SOLID else mode

    fun mode(value: PlayerBackdrop) { mode = value; preferences.edit().putString("player_background", value.name).apply() }
    fun blur(value: Float) { blur = value.coerceIn(0f, 100f); preferences.edit().putFloat("player_blur", blur).apply() }
    fun speed(value: Float) { speed = value.coerceIn(0.5f, 2f); preferences.edit().putFloat("player_speed", speed).apply() }
    fun coverCircle(value: Boolean) { coverCircle = value; preferences.edit().putBoolean("player_cover_circle", value).apply() }
    fun glowEnabled(value: Boolean) { glowEnabled = value; preferences.edit().putBoolean("player_glow_enabled", value).apply() }
    fun glowAmplitude(value: Float) {
        glowAmplitude = value.coerceIn(MIN_GLOW_SCALE, MAX_GLOW_SCALE)
        preferences.edit().putFloat("player_glow_amplitude", glowAmplitude).apply()
    }
    fun glowSensitivity(value: Float) {
        glowSensitivity = value.coerceIn(MIN_GLOW_SCALE, MAX_GLOW_SCALE)
        preferences.edit().putFloat("player_glow_sensitivity", glowSensitivity).apply()
    }
    fun vocalBoost(value: Float) {
        vocalBoost = value.coerceIn(0f, 1f)
        preferences.edit().putFloat(VOCAL_BOOST_KEY, vocalBoost).apply()
    }
    fun glowOpacity(value: Float) {
        glowOpacity = value.coerceIn(MIN_GLOW_SCALE, MAX_GLOW_SCALE)
        preferences.edit().putFloat("player_glow_opacity", glowOpacity).apply()
    }
    fun glowCenterX(value: Float) {
        glowCenterX = if (value < 0f) AUTO_GLOW_CENTER_X else value.coerceIn(MIN_GLOW_CENTER_X, MAX_GLOW_CENTER_X)
        preferences.edit().putFloat("player_glow_center_x", glowCenterX).apply()
    }
    fun glowCenterY(value: Float) {
        glowCenterY = value.coerceIn(MIN_GLOW_CENTER_Y, MAX_GLOW_CENTER_Y)
        preferences.edit().putFloat("player_glow_center_y", glowCenterY).apply()
    }
    fun resetGlow() {
        glowEnabled = DEFAULT_GLOW_ENABLED
        glowAmplitude = DEFAULT_GLOW_AMPLITUDE
        glowSensitivity = DEFAULT_GLOW_SENSITIVITY
        vocalBoost = DEFAULT_VOCAL_BOOST
        glowOpacity = DEFAULT_GLOW_OPACITY
        glowCenterX = AUTO_GLOW_CENTER_X
        glowCenterY = DEFAULT_GLOW_CENTER_Y
        preferences.edit()
            .putBoolean("player_glow_enabled", DEFAULT_GLOW_ENABLED)
            .putFloat("player_glow_amplitude", DEFAULT_GLOW_AMPLITUDE)
            .putFloat("player_glow_sensitivity", DEFAULT_GLOW_SENSITIVITY)
            .putFloat(VOCAL_BOOST_KEY, DEFAULT_VOCAL_BOOST)
            .putFloat("player_glow_opacity", DEFAULT_GLOW_OPACITY)
            .putFloat("player_glow_center_x", AUTO_GLOW_CENTER_X)
            .putFloat("player_glow_center_y", DEFAULT_GLOW_CENTER_Y)
            .apply()
    }
    fun image(context: Context, name: String) {
        val old = image
        image = name; preferences.edit().putString("player_image", name).apply()
        if (old.matches(Regex("player-background-[a-f0-9-]+\\.jpg"))) File(context.filesDir, old).delete()
    }
}

/** Small, bounded CPU blur keeps the image modes available on Android 8–11 too. */
internal class BackdropBlur(private val radius: Int) : Transformation {
    override val cacheKey = "opencm-background-blur-v1:$radius"
    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        if (radius <= 0) return input
        val w = input.width; val h = input.height
        val pixels = IntArray(w * h); input.getPixels(pixels, 0, w, 0, 0, w, h)
        val horizontal = IntArray(pixels.size); val output = IntArray(pixels.size)
        fun pass(source: IntArray, target: IntArray, vertical: Boolean) {
            for (y in 0 until h) for (x in 0 until w) {
                var r = 0; var g = 0; var b = 0
                for (d in -radius..radius) {
                    val p = source[(if (vertical) (y + d).coerceIn(0, h - 1) else y) * w +
                        (if (vertical) x else (x + d).coerceIn(0, w - 1))]
                    r += p ushr 16 and 255; g += p ushr 8 and 255; b += p and 255
                }
                val n = radius * 2 + 1
                target[y * w + x] = (255 shl 24) or (r / n shl 16) or (g / n shl 8) or (b / n)
            }
        }
        pass(pixels, horizontal, false); pass(horizontal, output, true)
        return Bitmap.createBitmap(output, w, h, Bitmap.Config.ARGB_8888)
    }
}

/** Extracts a vibrant primary hue and a contrasting secondary hue, clamped for legible foreground contrast. */
internal fun extractMeshColors(bitmap: Bitmap): Pair<Color, Color>? {
    val buckets = IntArray(12)
    val sumR = LongArray(12)
    val sumG = LongArray(12)
    val sumB = LongArray(12)
    val hsv = FloatArray(3)
    var fallbackR = 0L; var fallbackG = 0L; var fallbackB = 0L; var fallbackN = 0
    for (y in 0 until bitmap.height) {
        for (x in 0 until bitmap.width) {
            val p = bitmap.getPixel(x, y)
            val r = p ushr 16 and 255
            val g = p ushr 8 and 255
            val b = p and 255
            fallbackR += r; fallbackG += g; fallbackB += b; fallbackN++
            android.graphics.Color.RGBToHSV(r, g, b, hsv)
            val sat = hsv[1]; val valB = hsv[2]
            if (sat >= 0.22f && valB in 0.16f..0.95f) {
                val bucket = ((hsv[0] / 30f).toInt()).coerceIn(0, 11)
                val weight = ((sat * 2.5f + valB) * 10f).toInt().coerceAtLeast(1)
                buckets[bucket] += weight
                sumR[bucket] += r.toLong() * weight
                sumG[bucket] += g.toLong() * weight
                sumB[bucket] += b.toLong() * weight
            }
        }
    }
    fun clampMeshColor(argb: Int): Color {
        val out = FloatArray(3)
        android.graphics.Color.colorToHSV(argb, out)
        out[1] = out[1].coerceIn(0.38f, 0.84f)
        out[2] = out[2].coerceIn(0.34f, 0.72f)
        return Color(android.graphics.Color.HSVToColor(255, out))
    }
    val best = buckets.indices.maxByOrNull { buckets[it] } ?: -1
    if (best < 0 || buckets[best] == 0) {
        if (fallbackN == 0) return null
        val avgArgb = (255 shl 24) or ((fallbackR / fallbackN).toInt() shl 16) or ((fallbackG / fallbackN).toInt() shl 8) or (fallbackB / fallbackN).toInt()
        val avg = clampMeshColor(avgArgb)
        return avg to avg
    }
    fun bucketColor(idx: Int): Color {
        val w = buckets[idx].coerceAtLeast(1)
        val argb = (255 shl 24) or ((sumR[idx] / w).toInt() shl 16) or ((sumG[idx] / w).toInt() shl 8) or (sumB[idx] / w).toInt()
        return clampMeshColor(argb)
    }
    val primary = bucketColor(best)
    val secondaryIdx = buckets.indices
        .filter { kotlin.math.min(kotlin.math.abs(it - best), 12 - kotlin.math.abs(it - best)) >= 2 && buckets[it] > 0 }
        .maxByOrNull { buckets[it] } ?: best
    return primary to bucketColor(secondaryIdx)
}

internal fun liftGlowColor(color: Color): Color {
    val hsv = FloatArray(3)
    val argb = ((color.alpha * 255).toInt().coerceIn(0, 255) shl 24) or
        ((color.red * 255).toInt().coerceIn(0, 255) shl 16) or
        ((color.green * 255).toInt().coerceIn(0, 255) shl 8) or
        (color.blue * 255).toInt().coerceIn(0, 255)
    android.graphics.Color.colorToHSV(argb, hsv)
    hsv[1] = hsv[1].coerceIn(0.50f, 0.90f)
    hsv[2] = hsv[2].coerceIn(0.64f, 0.92f)
    return Color(android.graphics.Color.HSVToColor(255, hsv))
}

@Composable
internal fun BoxScope.PlayerBackground(
    track: Track,
    playing: Boolean,
    appearance: PlayerAppearance,
    analyzer: SpectrumAudioProcessor? = null,
    pauseMeshMotion: Boolean = false,
    glowCenterX: Float? = null
) {
    val colors = MaterialTheme.colorScheme
    val mode = appearance.effectiveMode(LocalCoverMistEnabled.current)
    val reducedMotion = LocalReducedMotion.current
    val context = LocalContext.current
    val palette by produceState<Pair<Color, Color>?>(null, track.artwork) {
        value = null
        val url = track.artwork.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isBlank() && it.password.isBlank() }
        if (url != null) try {
            value = withContext(Dispatchers.IO) {
                val result = context.imageLoader.execute(ImageRequest.Builder(context).data(url.toString()).size(32).allowHardware(false).build())
                val bitmap = ((result as? SuccessResult)?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                    ?: return@withContext null
                extractMeshColors(bitmap)
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { /* Album colour is decorative, never a playback dependency. */ }
    }
    val darkTheme = colors.background.luminance() < 0.5f
    val centerX = glowCenterX ?: appearance.glowCenterX.takeIf { it >= 0f }

    if (mode == PlayerBackdrop.SOLID) {
        Box(Modifier.matchParentSize().background(colors.background))
        if (appearance.glowEnabled) {
            ReactiveCircularGlow(
                palette = palette,
                analyzer = analyzer,
                playing = playing,
                speed = appearance.speed,
                intensity = if (darkTheme) 0.72f else 0.52f,
                amplitude = appearance.glowAmplitude,
                sensitivity = appearance.glowSensitivity,
                vocalBoost = appearance.vocalBoost,
                opacity = appearance.glowOpacity,
                centerX = centerX,
                centerY = appearance.glowCenterY,
                reducedMotion = reducedMotion
            )
        }
        return
    }
    Box(Modifier.matchParentSize().background(Color(0xFF0A0B0F)))
    if (mode == PlayerBackdrop.FLOW) {
        // Only pause the decorative mesh on the lyrics page. Both pages share the same live glow.
        val motion = playing && !reducedMotion && !appearance.glowEnabled && !pauseMeshMotion
        val phase by produceState(0f, motion, appearance.speed) {
            if (motion) {
                val initial = value
                val start = android.os.SystemClock.elapsedRealtime()
                while (true) withFrameNanos {
                    value = (initial + (android.os.SystemClock.elapsedRealtime() - start) / 14000f * appearance.speed * EngineMotion.MotionRate) % 1f
                }
            }
        }
        val c1 = palette?.first ?: Color(0xFF28558F)
        val c2 = palette?.second ?: Color(0xFF3E3578)
        Canvas(Modifier.matchParentSize()) {
            val angle = phase * Math.PI * 2
            val p1 = Offset(
                size.width * (0.28f + kotlin.math.sin(angle).toFloat() * 0.18f),
                size.height * (0.26f + kotlin.math.cos(angle).toFloat() * 0.14f)
            )
            val p2 = Offset(
                size.width * (0.76f - kotlin.math.cos(angle).toFloat() * 0.18f),
                size.height * (0.64f + kotlin.math.sin(angle).toFloat() * 0.16f)
            )
            val p3 = Offset(
                size.width * (0.45f + kotlin.math.sin(angle + 2.1).toFloat() * 0.16f),
                size.height * (0.85f + kotlin.math.cos(angle + 2.1).toFloat() * 0.10f)
            )
            drawRect(
                Brush.radialGradient(
                    listOf(c1.copy(alpha = 0.42f), Color.Transparent),
                    center = p1, radius = size.maxDimension * 0.72f
                )
            )
            drawRect(
                Brush.radialGradient(
                    listOf(c2.copy(alpha = 0.30f), Color.Transparent),
                    center = p2, radius = size.maxDimension * 0.68f
                )
            )
            drawRect(
                Brush.radialGradient(
                    listOf(c1.copy(alpha = 0.20f), Color.Transparent),
                    center = p3, radius = size.maxDimension * 0.62f
                )
            )
        }
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.36f),
                    0.5f to Color.Black.copy(alpha = 0.44f),
                    1f to Color.Black.copy(alpha = 0.62f)
                )
            )
        )
        if (appearance.glowEnabled) {
            ReactiveCircularGlow(
                palette = palette,
                analyzer = analyzer,
                playing = playing,
                speed = appearance.speed,
                intensity = 1f,
                amplitude = appearance.glowAmplitude,
                sensitivity = appearance.glowSensitivity,
                vocalBoost = appearance.vocalBoost,
                opacity = appearance.glowOpacity,
                centerX = centerX,
                centerY = appearance.glowCenterY,
                reducedMotion = reducedMotion
            )
        }
        return
    }
    val source: Any? = if (appearance.mode == PlayerBackdrop.CUSTOM) {
        appearance.image.takeIf { it.matches(Regex("player-background-[a-f0-9-]+\\.jpg")) }?.let { File(context.filesDir, it) }
    } else track.artwork.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isBlank() && it.password.isBlank() }?.toString()
    val amount = appearance.blur
    val imageSize = if (amount > 0) 192 else 1200
    val softwareRadius = if (Build.VERSION.SDK_INT < 31 && amount > 0) (amount / 8).toInt().coerceIn(1, 12) else 0
    val request = remember(context, source, imageSize, softwareRadius) {
        ImageRequest.Builder(context).data(source).size(imageSize).allowHardware(false)
            .apply { if (softwareRadius > 0) transformations(BackdropBlur(softwareRadius)) }.build()
    }
    AsyncImage(request, null, contentScale = ContentScale.Crop,
        modifier = Modifier.matchParentSize().then(if (Build.VERSION.SDK_INT >= 31 && amount > 0) Modifier.blur((amount * 0.65f).dp) else Modifier))
    val isCustom = appearance.mode == PlayerBackdrop.CUSTOM
    Box(
        Modifier.matchParentSize().background(
            Brush.verticalGradient(
                0f to Color.Black.copy(alpha = if (isCustom) 0.36f else 0.52f),
                0.5f to Color.Black.copy(alpha = if (isCustom) 0.48f else 0.56f),
                1f to Color.Black.copy(alpha = if (isCustom) 0.62f else 0.64f)
            )
        )
    )
    if (appearance.glowEnabled) {
        ReactiveCircularGlow(
            palette = palette,
            analyzer = analyzer,
            playing = playing,
            speed = appearance.speed,
            intensity = 1f,
            amplitude = appearance.glowAmplitude,
            sensitivity = appearance.glowSensitivity,
            vocalBoost = appearance.vocalBoost,
            opacity = appearance.glowOpacity,
            centerX = centerX,
            centerY = appearance.glowCenterY,
            reducedMotion = reducedMotion
        )
    }
}

@Composable
private fun BoxScope.ReactiveCircularGlow(
    palette: Pair<Color, Color>?,
    analyzer: SpectrumAudioProcessor?,
    playing: Boolean,
    speed: Float,
    intensity: Float,
    amplitude: Float,
    sensitivity: Float,
    vocalBoost: Float,
    opacity: Float,
    centerX: Float?,
    centerY: Float,
    reducedMotion: Boolean
) {
    val state = remember { GlowEnvelope() }
    val latestPlaying by rememberUpdatedState(playing)
    val latestSensitivity by rememberUpdatedState(sensitivity)
    val latestVocalBoost by rememberUpdatedState(vocalBoost)

    LaunchedEffect(playing, analyzer, reducedMotion, speed) {
        if (reducedMotion) {
            state.reset()
            state.activeFactor = if (playing) 0.55f else 0f
            return@LaunchedEffect
        }
        var lastNs = 0L
        while (true) {
            val shouldStop = withFrameNanos { frameNs ->
                val dt = if (lastNs == 0L) 0.016f else ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNs = frameNs
                state.advance(dt, latestSensitivity, latestPlaying, analyzer, speed, latestVocalBoost)
            }
            if (shouldStop) break
        }
    }

    val c1 = liftGlowColor(palette?.first ?: Color(0xFF4C80FF))
    val c2 = liftGlowColor(palette?.second ?: Color(0xFF8B5CF6))
    val c3 = lerp(c1, c2, 0.52f)
    val coronaHighlight = lerp(c1, Color.White, 0.36f)

    Canvas(Modifier.matchParentSize()) {
        // Read tick inside draw scope so animation invalidates Draw only without Compose recomposition.
        @Suppress("UNUSED_VARIABLE")
        val frameTick = state.tick
        val minDim = size.minDimension
        val cy = centerY.coerceIn(PlayerAppearance.MIN_GLOW_CENTER_Y, PlayerAppearance.MAX_GLOW_CENTER_Y)
        val fx = centerX ?: 0.50f
        val focal = Offset(
            size.width * fx.coerceIn(PlayerAppearance.MIN_GLOW_CENTER_X, PlayerAppearance.MAX_GLOW_CENTER_X),
            size.height * cy
        )

        val voice = state.vocal
        val loud = state.loudness
        val subBass = state.subBass
        val mid = state.mid
        val high = state.high
        val beat = state.beatPos.coerceIn(0f, 1f)
        val luma = state.glowLuma
        val coronaLuma = state.coronaLuma
        val active = state.activeFactor
        val angle = state.orbitPhase * (Math.PI * 2.0)
        val amp = amplitude.coerceIn(PlayerAppearance.MIN_GLOW_SCALE, PlayerAppearance.MAX_GLOW_SCALE)
        val effOpacity = intensity * opacity.coerceIn(PlayerAppearance.MIN_GLOW_SCALE, PlayerAppearance.MAX_GLOW_SCALE)

        // 1. Loudness-driven global breathing ambient halo (anti-flicker luma + smooth spring beat)
        val haloR = (minDim * (0.31f + (loud * 0.24f + subBass * 0.12f + beat * 0.20f + voice * 0.12f + state.ringPulse * 0.20f) * amp)).coerceAtLeast(1f)
        val haloA = ((0.06f + luma * 0.38f + voice * 0.23f) * effOpacity).coerceIn(0f, 0.50f)
        drawCircle(
            brush = Brush.radialGradient(
                0f to c1.copy(alpha = haloA),
                0.42f to lerp(c1, c3, voice * 0.65f).copy(alpha = haloA * (0.72f + voice * 0.18f)),
                0.76f to c1.copy(alpha = haloA * (0.26f + voice * 0.24f)),
                1f to Color.Transparent,
                center = focal,
                radius = haloR
            ),
            radius = haloR,
            center = focal
        )

        val midOrbit = minDim * (0.025f + (mid * 0.10f + beat * 0.06f) * amp)
        val midCenter = Offset(
            focal.x + kotlin.math.cos(angle).toFloat() * midOrbit,
            focal.y + kotlin.math.sin(angle).toFloat() * midOrbit
        )
        val midR = (minDim * (0.25f + (loud * 0.18f + mid * 0.18f + beat * 0.10f) * amp)).coerceAtLeast(1f)
        val midA = ((0.04f + luma * 0.22f + mid * 0.10f) * effOpacity).coerceIn(0f, 0.38f)
        drawCircle(
            brush = Brush.radialGradient(
                0f to c2.copy(alpha = midA),
                0.46f to c2.copy(alpha = midA * 0.66f),
                0.80f to c2.copy(alpha = midA * 0.20f),
                1f to Color.Transparent,
                center = midCenter,
                radius = midR
            ),
            radius = midR,
            center = midCenter
        )

        // 2. Smooth 48-point polar spectrum aura (CAVA gravity + Monstercat lateral smoothing)
        if (active > 0.01f && (loud > 0.01f || subBass > 0.01f || mid > 0.01f || luma > 0.01f)) {
            val maxPolarR = state.outerPolar(focal.x, focal.y, minDim, amp)
            buildClosedCatmullRom(state.polarX, state.polarY, POLAR_POINTS, state.outerPolarPath)
            val outerPolarA = ((0.05f + luma * 0.26f + high * 0.08f + voice * 0.13f) * effOpacity * active).coerceIn(0f, 0.42f)
            drawPath(
                path = state.outerPolarPath,
                brush = Brush.radialGradient(
                    0f to c2.copy(alpha = outerPolarA * 0.85f),
                    0.56f to c1.copy(alpha = outerPolarA),
                    0.82f to c3.copy(alpha = outerPolarA * 0.68f),
                    1f to Color.Transparent,
                    center = focal,
                    radius = (maxPolarR * 1.06f).coerceAtLeast(1f)
                )
            )

            // Keep the outer tips visible beyond the radial gradient.
            val rim = ((state.ringPulse * 0.58f + voice * 0.85f + high * 0.12f) *
                effOpacity * active).coerceIn(0f, 0.50f)
            if (rim > 0.004f) {
                drawPath(state.outerPolarPath, c2.copy(alpha = rim * 0.34f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = minDim * 0.044f))
                drawPath(state.outerPolarPath, coronaHighlight.copy(alpha = rim),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = minDim * 0.009f))
            }
            val innerScale = 0.80f
            state.innerPolar(focal.x, focal.y, innerScale)
            buildClosedCatmullRom(state.polarX, state.polarY, POLAR_POINTS, state.innerPolarPath)
            val innerPolarA = ((0.04f + luma * 0.22f + subBass * 0.08f) * effOpacity * active).coerceIn(0f, 0.36f)
            drawPath(
                path = state.innerPolarPath,
                brush = Brush.radialGradient(
                    0f to c3.copy(alpha = innerPolarA),
                    0.65f to c2.copy(alpha = innerPolarA * 0.78f),
                    1f to Color.Transparent,
                    center = focal,
                    radius = (maxPolarR * innerScale * 1.04f).coerceAtLeast(1f)
                )
            )
        }

        // 3. Exact-playhead kick corona & smooth fade-in/fade-out beat waves around cover rim
        val coronaR = (minDim * (0.32f + (loud * 0.10f + subBass * 0.08f + beat * 0.22f + voice * 0.10f + state.ringPulse * 0.19f) * amp)).coerceAtLeast(1f)
        val coronaA = ((0.04f + coronaLuma * 0.36f + voice * 0.31f) * effOpacity * active).coerceIn(0f, 0.46f)
        if (coronaA > 0.004f) {
            drawCircle(
                brush = Brush.radialGradient(
                    0f to Color.Transparent,
                    0.46f to Color.Transparent,
                    0.67f to lerp(coronaHighlight, c3, voice * 0.28f).copy(alpha = coronaA),
                    0.77f to c1.copy(alpha = coronaA * 0.82f),
                    1f to Color.Transparent,
                    center = focal,
                    radius = coronaR
                ),
                radius = coronaR,
                center = focal
            )
        }

        for (i in state.waveProgress.indices) {
            val rawP = state.waveProgress[i]
            if (rawP <= 0f) continue
            val eased = 1f - (1f - rawP) * (1f - rawP)
            val waveR = (minDim * (0.32f + eased * (0.16f + 0.44f * amp))).coerceAtLeast(1f)
            val fadeIn = (rawP / 0.18f).coerceIn(0f, 1f)
            val fadeOut = (1f - rawP) * (1f - rawP)
            val waveA = (fadeIn * fadeOut * state.waveStrength[i] * 0.38f * effOpacity * active).coerceIn(0f, 0.40f)
            if (waveA > 0.004f) {
                val waveColor = lerp(c1, c2, state.waveHueMix[i])
                val wavePeak = lerp(waveColor, Color.White, 0.30f)
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to Color.Transparent,
                        0.52f to Color.Transparent,
                        0.72f to wavePeak.copy(alpha = waveA),
                        0.84f to waveColor.copy(alpha = waveA * 0.58f),
                        1f to Color.Transparent,
                        center = focal,
                        radius = waveR
                    ),
                    radius = waveR,
                    center = focal
                )
            }
        }
    }
}

@Composable
internal fun PlayerBackgroundSheet(appearance: PlayerAppearance, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true; error = null
            try {
                val name = importPlayerImage(context, uri)
                appearance.image(context, name); appearance.mode(PlayerBackdrop.CUSTOM)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { error = "图片无法读取，请选择 20 MB 以内的常用格式图片" }
            finally { busy = false }
        }
    }
    GlassSheet(onDismissRequest = { if (!busy) close() }) {
        Column(Modifier.fillMaxWidth().heightIn(max = 540.dp).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("播放背景", style = MaterialTheme.typography.titleLarge)
            val mist = LocalCoverMistEnabled.current
            val current = appearance.effectiveMode(mist)
            PlayerBackdrop.entries.forEach { option ->
                if (!mist && option == PlayerBackdrop.FROSTED) {
                    Text("封面毛玻璃已关闭，可在「设置 → 外观 → 封面雾化」重新开启。", style = MaterialTheme.typography.bodySmall)
                    return@forEach
                }
                Row(Modifier.fillMaxWidth().helpClickable(ApiTopic.PLAYER_BACKGROUND) { if (!busy) appearance.mode(option) }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(current == option, { appearance.mode(option) }, enabled = !busy, modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND))
                    Text(option.label)
                }
            }
            if (appearance.mode == PlayerBackdrop.FLOW) {
                Text("流动速度 · ${"%.1f".format(appearance.speed)}×")
                Slider(appearance.speed, appearance::speed, valueRange = 0.5f..2f, modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND))
                Text("暂停或系统关闭动画时停止流动。", style = MaterialTheme.typography.bodySmall)
            } else if (current != PlayerBackdrop.SOLID) {
                Text("雾化程度 · ${appearance.blur.toInt()}%")
                Slider(appearance.blur, appearance::blur, valueRange = 0f..100f, modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND))
            }
            if (appearance.mode == PlayerBackdrop.CUSTOM) {
                Button(onClick = { picker.launch(arrayOf("image/*")) }, enabled = !busy, modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND)) {
                    ActionLabel(R.drawable.ic_import, "选择本机图片")
                }
                if (appearance.image.isNotBlank()) TextButton(onClick = { appearance.image(context, ""); appearance.mode(PlayerBackdrop.FROSTED) },
                    enabled = !busy, modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND)) { Text("移除图片") }
                Text("图片仅保存在此设备，不上传服务器。", style = MaterialTheme.typography.bodySmall)
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Row(
                Modifier.fillMaxWidth().helpClickable(ApiTopic.PLAYER_BACKGROUND) {
                    appearance.coverCircle(!appearance.coverCircle)
                }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("圆形唱片封面", style = MaterialTheme.typography.bodyLarge)
                    Text("默认使用 Web 端圆角方图", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = appearance.coverCircle, onCheckedChange = appearance::coverCircle)
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Row(
                Modifier.fillMaxWidth().helpClickable(ApiTopic.PLAYER_BACKGROUND) {
                    if (!busy) appearance.glowEnabled(!appearance.glowEnabled)
                }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("背景音乐律动", style = MaterialTheme.typography.bodyLarge)
                    Text("随声音大小与频谱律动的圆形背景辉光", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = appearance.glowEnabled, onCheckedChange = appearance::glowEnabled, enabled = !busy,
                    modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND))
            }
            if (appearance.glowEnabled) {
                Text("律动幅度 · ${(appearance.glowAmplitude * 100).roundToInt()}%")
                Slider(appearance.glowAmplitude, appearance::glowAmplitude,
                    valueRange = PlayerAppearance.MIN_GLOW_SCALE..PlayerAppearance.MAX_GLOW_SCALE,
                    enabled = !busy, modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND))
                Text("律动敏感度 · ${(appearance.glowSensitivity * 100).roundToInt()}%")
                Slider(appearance.glowSensitivity, appearance::glowSensitivity,
                    valueRange = PlayerAppearance.MIN_GLOW_SCALE..PlayerAppearance.MAX_GLOW_SCALE,
                    enabled = !busy, modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND))
                Text("人声突出 · ${(appearance.vocalBoost * 100).roundToInt()}%")
                Slider(appearance.vocalBoost, appearance::vocalBoost, valueRange = 0f..1f,
                    enabled = !busy, modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND))
                Text("歌声变强时，光环局部向外延伸。调到 0% 可只保留原有律动。此设置也适用于桌面歌词。",
                    style = MaterialTheme.typography.bodySmall)
                Text("律动透明度 · ${(appearance.glowOpacity * 100).roundToInt()}%")
                Slider(appearance.glowOpacity, appearance::glowOpacity,
                    valueRange = PlayerAppearance.MIN_GLOW_SCALE..PlayerAppearance.MAX_GLOW_SCALE,
                    enabled = !busy, modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND))
                Text("律动中心位置 · ${(appearance.glowCenterY * 100).roundToInt()}%")
                Slider(appearance.glowCenterY, appearance::glowCenterY,
                    valueRange = PlayerAppearance.MIN_GLOW_CENTER_Y..PlayerAppearance.MAX_GLOW_CENTER_Y,
                    enabled = !busy, modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND))
                val autoCenterX = appearance.glowCenterX < 0f
                Text(if (autoCenterX) "律动水平位置 · 屏幕居中"
                    else "律动水平位置 · ${(appearance.glowCenterX * 100).roundToInt()}%")
                Slider(
                    if (autoCenterX) 0.5f else appearance.glowCenterX,
                    appearance::glowCenterX,
                    valueRange = PlayerAppearance.MIN_GLOW_CENTER_X..PlayerAppearance.MAX_GLOW_CENTER_X,
                    enabled = !busy, modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND)
                )
                if (!autoCenterX || appearance.glowCenterY != 0.5f) {
                    TextButton(onClick = { appearance.glowCenterX(PlayerAppearance.AUTO_GLOW_CENTER_X); appearance.glowCenterY(0.5f) }, enabled = !busy,
                        modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND)) {
                        Text("恢复屏幕居中")
                    }
                }
                if (abs(appearance.glowAmplitude - PlayerAppearance.DEFAULT_GLOW_AMPLITUDE) > 0.005f ||
                    abs(appearance.glowSensitivity - PlayerAppearance.DEFAULT_GLOW_SENSITIVITY) > 0.005f ||
                    abs(appearance.vocalBoost - PlayerAppearance.DEFAULT_VOCAL_BOOST) > 0.005f ||
                    abs(appearance.glowOpacity - PlayerAppearance.DEFAULT_GLOW_OPACITY) > 0.005f ||
                    appearance.glowCenterX >= 0f ||
                    abs(appearance.glowCenterY - PlayerAppearance.DEFAULT_GLOW_CENTER_Y) > 0.005f) {
                    TextButton(onClick = appearance::resetGlow, enabled = !busy,
                        modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND)) {
                        Text("恢复默认律动")
                    }
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Status(it, true) }
        }
    }
}

private suspend fun importPlayerImage(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
        val output = java.io.ByteArrayOutputStream(); val buffer = ByteArray(16 * 1024)
        while (true) {
            val count = stream.read(buffer); if (count < 0) break
            require(output.size() + count <= 20 * 1024 * 1024); output.write(buffer, 0, count)
        }
        output.toByteArray()
    } ?: error("image")
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    require(bounds.outWidth in 1..100000 && bounds.outHeight in 1..100000)
    var sample = 1
    while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > 1600) sample *= 2
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: error("decode")
    val orientation = runCatching { ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }.getOrDefault(1)
    val matrix = Matrix().apply {
        when (orientation) {
            2 -> setScale(-1f, 1f); 3 -> setRotate(180f); 4 -> setScale(1f, -1f)
            5 -> { setRotate(90f); postScale(-1f, 1f) }; 6 -> setRotate(90f)
            7 -> { setRotate(270f); postScale(-1f, 1f) }; 8 -> setRotate(270f)
        }
    }
    val rotated = if (!matrix.isIdentity) Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true) else bitmap
    val name = "player-background-${UUID.randomUUID()}.jpg"
    val file = File(context.filesDir, name)
    try { file.outputStream().use { check(rotated.compress(Bitmap.CompressFormat.JPEG, 85, it)) } }
    catch (e: Exception) { file.delete(); throw e }
    finally { if (rotated !== bitmap) rotated.recycle(); bitmap.recycle() }
    name
}
