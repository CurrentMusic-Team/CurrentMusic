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
import androidx.compose.ui.graphics.Path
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
import kotlin.math.pow
import kotlin.math.roundToInt

internal val LocalPlayerAppearance = staticCompositionLocalOf<PlayerAppearance?> { null }

internal enum class PlayerBackdrop(val label: String) { FLOW("流动背景"), FROSTED("封面毛玻璃"), CUSTOM("自定义图片"), SOLID("纯色背景") }
internal class PlayerAppearance(context: Context) {
    companion object {
        const val DEFAULT_GLOW_ENABLED = true
        const val DEFAULT_GLOW_AMPLITUDE = 0.50f
        const val DEFAULT_GLOW_SENSITIVITY = 0.75f
        const val DEFAULT_GLOW_OPACITY = 0.45f
        const val DEFAULT_GLOW_CENTER_Y = 0.50f
        const val MIN_GLOW_SCALE = 0.10f
        const val MAX_GLOW_SCALE = 1.00f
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
    var glowOpacity by mutableFloatStateOf(preferences.getFloat("player_glow_opacity", DEFAULT_GLOW_OPACITY).coerceIn(MIN_GLOW_SCALE, MAX_GLOW_SCALE)); private set
    var glowCenterX by mutableFloatStateOf(preferences.getFloat("player_glow_center_x", 0.5f).coerceIn(0.05f, 0.95f)); private set
    var glowCenterY by mutableFloatStateOf(preferences.getFloat("player_glow_center_y", DEFAULT_GLOW_CENTER_Y).coerceIn(MIN_GLOW_CENTER_Y, MAX_GLOW_CENTER_Y)); private set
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
    fun glowOpacity(value: Float) {
        glowOpacity = value.coerceIn(MIN_GLOW_SCALE, MAX_GLOW_SCALE)
        preferences.edit().putFloat("player_glow_opacity", glowOpacity).apply()
    }
    fun glowCenterX(value: Float) {
        glowCenterX = value.coerceIn(0.05f, 0.95f)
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
        glowOpacity = DEFAULT_GLOW_OPACITY
        glowCenterX = 0.5f
        glowCenterY = DEFAULT_GLOW_CENTER_Y
        preferences.edit()
            .putBoolean("player_glow_enabled", DEFAULT_GLOW_ENABLED)
            .putFloat("player_glow_amplitude", DEFAULT_GLOW_AMPLITUDE)
            .putFloat("player_glow_sensitivity", DEFAULT_GLOW_SENSITIVITY)
            .putFloat("player_glow_opacity", DEFAULT_GLOW_OPACITY)
            .putFloat("player_glow_center_x", 0.5f)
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
private class BackdropBlur(private val radius: Int) : Transformation {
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
private fun extractMeshColors(bitmap: Bitmap): Pair<Color, Color>? {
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

private fun liftGlowColor(color: Color): Color {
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
    suppressAmbientMotion: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalGlassEnabled.current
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

    if (appearance.mode == PlayerBackdrop.SOLID) {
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
                opacity = appearance.glowOpacity,
                centerX = appearance.glowCenterX,
                centerY = appearance.glowCenterY,
                reducedMotion = reducedMotion,
                suppressMotion = suppressAmbientMotion
            )
        }
        return
    }
    Box(Modifier.matchParentSize().background(Color(0xFF0A0B0F)))
    if (appearance.mode == PlayerBackdrop.FLOW) {
        // Keep background mesh static whenever glow is active or lyrics own the viewport so only one visual protagonist moves.
        val motion = glass && playing && !reducedMotion && !appearance.glowEnabled && !suppressAmbientMotion
        val phase by produceState(0f, motion, appearance.speed) {
            if (motion) {
                val initial = value
                val start = android.os.SystemClock.elapsedRealtime()
                while (true) withFrameNanos {
                    value = (initial + (android.os.SystemClock.elapsedRealtime() - start) / 14000f * appearance.speed) % 1f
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
                opacity = appearance.glowOpacity,
                centerX = appearance.glowCenterX,
                centerY = appearance.glowCenterY,
                reducedMotion = reducedMotion,
                suppressMotion = suppressAmbientMotion
            )
        }
        return
    }
    val source: Any? = if (appearance.mode == PlayerBackdrop.CUSTOM) {
        appearance.image.takeIf { it.matches(Regex("player-background-[a-f0-9-]+\\.jpg")) }?.let { File(context.filesDir, it) }
    } else track.artwork.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isBlank() && it.password.isBlank() }?.toString()
    val amount = if (glass) appearance.blur else 0f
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
            opacity = appearance.glowOpacity,
            centerX = appearance.glowCenterX,
                centerY = appearance.glowCenterY,
            reducedMotion = reducedMotion,
            suppressMotion = suppressAmbientMotion
        )
    }
}

private const val POLAR_POINTS = 24

private class CircularGlowState {
    val sample = AudioVisualSample()
    val filteredBands = FloatArray(SpectrumAudioProcessor.BAND_COUNT)
    val smoothedBands = FloatArray(SpectrumAudioProcessor.BAND_COUNT)
    val polarBands = FloatArray(SpectrumAudioProcessor.BAND_COUNT)
    val prevBands = FloatArray(SpectrumAudioProcessor.BAND_COUNT)
    val bandBaseline = FloatArray(SpectrumAudioProcessor.BAND_COUNT)
    val bandFallTime = FloatArray(SpectrumAudioProcessor.BAND_COUNT)
    var loudness = 0f
    var subBass = 0f
    var mid = 0f
    var high = 0f
    var beatPos = 0f
    var beatVel = 0f
    var beatCooldown = 0f
    var glowLuma = 0f
    var coronaLuma = 0f
    var activeFactor = 0f
    var orbitPhase = 0f

    var avgSubBass = 0f
    var avgLoudness = 0f
    var avgFlux = 0f
    var waveCooldown = 0f

    val waveProgress = FloatArray(2)
    val waveStrength = FloatArray(2)
    val waveHueMix = FloatArray(2)

    val polarX = FloatArray(POLAR_POINTS)
    val polarY = FloatArray(POLAR_POINTS)
    val outerPolarPath = Path()
    val innerPolarPath = Path()

    var tick by mutableLongStateOf(0L)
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
    opacity: Float,
    centerX: Float,
    centerY: Float,
    reducedMotion: Boolean,
    suppressMotion: Boolean
) {
    val state = remember { CircularGlowState() }
    val latestPlaying by rememberUpdatedState(playing)
    val latestSensitivity by rememberUpdatedState(sensitivity)
    val latestSuppress by rememberUpdatedState(suppressMotion)

    LaunchedEffect(playing, analyzer, reducedMotion, suppressMotion, speed) {
        if (reducedMotion) {
            state.loudness = 0f
            state.subBass = 0f
            state.mid = 0f
            state.high = 0f
            state.beatPos = 0f
            state.beatVel = 0f
            state.glowLuma = 0f
            state.coronaLuma = 0f
            state.waveProgress.fill(0f)
            state.activeFactor = if (playing) 0.55f else 0f
            state.tick++
            return@LaunchedEffect
        }
        var lastNs = 0L
        while (true) {
            val shouldStop = withFrameNanos { frameNs ->
                val dt = if (lastNs == 0L) 0.016f else ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNs = frameNs
                val isPlaying = latestPlaying
                val suppressed = latestSuppress
                val sens = latestSensitivity.coerceIn(PlayerAppearance.MIN_GLOW_SCALE, PlayerAppearance.MAX_GLOW_SCALE)
                val sensGain = 0.55f + sens * 1.15f
                val hasAudio = isPlaying && !suppressed && analyzer != null && analyzer.sampleAtPlayhead(state.sample, playingHint = true)

                var bassFlux = 0f
                var midFlux = 0f
                val gravityAccel = 6.5f + sens * 5.5f
                for (b in 0 until SpectrumAudioProcessor.BAND_COUNT) {
                    val raw = if (hasAudio) state.sample.bands[b] else 0f
                    state.filteredBands[b] += (raw - state.filteredBands[b]) * (dt * 22f).coerceAtMost(1f)
                    val f = state.filteredBands[b]
                    val diff = (f - state.prevBands[b]).coerceAtLeast(0f)
                    state.prevBands[b] = f
                    if (b <= 2) bassFlux += diff else if (b <= 7) midFlux += diff

                    val baseRate = if (f < state.bandBaseline[b]) 2.2f else 1.0f
                    state.bandBaseline[b] += (f - state.bandBaseline[b]) * (dt * baseRate).coerceAtMost(1f)
                    val delta = (f - state.bandBaseline[b] * 0.74f).coerceAtLeast(0f)
                    val targetBand = if (hasAudio) {
                        (f * (0.38f - 0.10f * sens) + delta * (1.20f * sensGain)).coerceIn(0f, 1f).pow(1.12f)
                    } else 0f

                    val cur = state.smoothedBands[b]
                    if (targetBand >= cur) {
                        state.smoothedBands[b] = cur + (targetBand - cur) * (dt * 26f).coerceAtMost(1f)
                        state.bandFallTime[b] = 0f
                    } else {
                        state.bandFallTime[b] = (state.bandFallTime[b] + dt).coerceAtMost(1.2f)
                        val drop = gravityAccel * state.bandFallTime[b] * dt
                        state.smoothedBands[b] = (cur - drop).coerceAtLeast(targetBand)
                    }
                }
                for (b in 0 until SpectrumAudioProcessor.BAND_COUNT) {
                    val prev = state.smoothedBands[(b - 1).coerceAtLeast(0)]
                    val curr = state.smoothedBands[b]
                    val next = state.smoothedBands[(b + 1).coerceAtMost(SpectrumAudioProcessor.BAND_COUNT - 1)]
                    state.polarBands[b] = prev * 0.22f + curr * 0.56f + next * 0.22f
                }

                val rawLoudness = if (hasAudio) state.sample.loudness else 0f
                val targetSubBass = if (hasAudio) {
                    val b0 = state.filteredBands[0]
                    val b1 = state.filteredBands[1]
                    val b2 = state.filteredBands[2]
                    (maxOf(b0, b1, b2) * 0.65f + (b0 * 0.45f + b1 * 0.35f + b2 * 0.20f) * 0.35f).coerceIn(0f, 1f)
                } else 0f
                val targetMid = if (hasAudio) {
                    ((state.polarBands[3] + state.polarBands[4] + state.polarBands[5] + state.polarBands[6]) / 4f).coerceIn(0f, 1f)
                } else 0f
                val targetHigh = if (hasAudio) {
                    ((state.polarBands[7] + state.polarBands[8] + state.polarBands[9] + state.polarBands[10] + state.polarBands[11]) / 5f).coerceIn(0f, 1f)
                } else 0f

                val totalFlux = bassFlux * 0.62f + midFlux * 0.26f
                val subSurge = if (hasAudio) (targetSubBass - state.avgSubBass * 0.92f).coerceAtLeast(0f) else 0f
                val loudSurge = if (hasAudio) (rawLoudness - state.avgLoudness * 0.92f).coerceAtLeast(0f) else 0f

                state.avgSubBass += (targetSubBass - state.avgSubBass) * (dt * 3.8f).coerceAtMost(1f)
                state.avgLoudness += (rawLoudness - state.avgLoudness) * (dt * 2.8f).coerceAtMost(1f)
                state.avgFlux += (totalFlux - state.avgFlux) * (dt * 3.5f).coerceAtMost(1f)

                val fluxExcess = (totalFlux - state.avgFlux * (1.28f - sens * 0.35f)).coerceAtLeast(0f)
                val loudGate = ((rawLoudness - 0.04f) / 0.16f).coerceIn(0f, 1f)
                val onsetStrength = if (hasAudio) {
                    ((subSurge * 2.4f + loudSurge * 2.1f + fluxExcess * 3.2f) * sensGain * loudGate).coerceIn(0f, 1f)
                } else 0f

                state.beatCooldown = (state.beatCooldown - dt).coerceAtLeast(0f)
                val omega = 11.5f + sens * 4.5f
                val triggerThreshold = 0.42f - sens * 0.18f
                if (hasAudio && state.beatCooldown <= 0f && onsetStrength > triggerThreshold && rawLoudness > 0.08f) {
                    val impulseVel = (onsetStrength * omega * 2.45f).coerceIn(0f, omega * 2.75f)
                    if (impulseVel > state.beatVel) {
                        state.beatVel = state.beatVel * 0.30f + impulseVel * 0.70f
                    }
                    state.beatCooldown = 0.14f
                }
                val subDt = dt * 0.5f
                repeat(2) {
                    val acc = -omega * omega * state.beatPos - 2f * omega * state.beatVel
                    state.beatVel += acc * subDt
                    state.beatPos = (state.beatPos + state.beatVel * subDt).coerceIn(0f, 1.05f)
                }

                val reactiveLoud = if (hasAudio) {
                    (rawLoudness * (0.50f - 0.12f * sens) + loudSurge * (1.9f * sensGain) + state.beatPos * 0.32f).coerceIn(0f, 1f)
                } else 0f
                state.loudness += (reactiveLoud - state.loudness) *
                    (dt * if (reactiveLoud > state.loudness) 24f else (7.0f + sens * 2.5f)).coerceAtMost(1f)

                val reactiveSub = if (hasAudio) {
                    (targetSubBass * (0.45f - 0.10f * sens) + subSurge * (2.0f * sensGain) + state.beatPos * 0.30f).coerceIn(0f, 1f)
                } else 0f
                state.subBass += (reactiveSub - state.subBass) *
                    (dt * if (reactiveSub > state.subBass) 28f else (7.5f + sens * 2.5f)).coerceAtMost(1f)
                state.mid += (targetMid - state.mid) *
                    (dt * if (targetMid > state.mid) 22f else (6.5f + sens * 2.0f)).coerceAtMost(1f)
                state.high += (targetHigh - state.high) *
                    (dt * if (targetHigh > state.high) 24f else (7.0f + sens * 2.0f)).coerceAtMost(1f)

                val targetGlowLuma = if (hasAudio) {
                    (rawLoudness * 0.46f + state.loudness * 0.34f + state.beatPos * 0.22f).coerceIn(0f, 1f)
                } else 0f
                state.glowLuma += (targetGlowLuma - state.glowLuma) *
                    (dt * if (targetGlowLuma > state.glowLuma) 9.5f else 3.8f).coerceAtMost(1f)

                val targetCoronaLuma = if (hasAudio) {
                    (state.loudness * 0.28f + state.beatPos * 0.72f).coerceIn(0f, 1f)
                } else 0f
                state.coronaLuma += (targetCoronaLuma - state.coronaLuma) *
                    (dt * if (targetCoronaLuma > state.coronaLuma) 13f else 4.6f).coerceAtMost(1f)

                val targetActive = when {
                    !isPlaying -> 0f
                    suppressed -> 0.35f
                    else -> 1f
                }
                state.activeFactor += (targetActive - state.activeFactor) *
                    (dt * if (isPlaying && !suppressed) 6f else 2.6f).coerceAtMost(1f)

                if (isPlaying && !suppressed) {
                    state.orbitPhase = (state.orbitPhase + dt / 11f * speed * (0.65f + state.loudness * 0.70f)) % 1f
                }

                state.waveCooldown = (state.waveCooldown - dt).coerceAtLeast(0f)
                if (hasAudio && state.waveCooldown <= 0f && onsetStrength > (0.50f - sens * 0.20f) && rawLoudness > 0.09f) {
                    var slot = -1
                    var oldest = -1f
                    for (i in state.waveProgress.indices) {
                        val p = state.waveProgress[i]
                        if (p <= 0f) {
                            slot = i
                            break
                        }
                        if (p > oldest) {
                            oldest = p
                            slot = i
                        }
                    }
                    if (slot >= 0) {
                        state.waveProgress[slot] = 0.001f
                        state.waveStrength[slot] = (0.45f + onsetStrength * 0.55f).coerceIn(0.35f, 1f)
                        state.waveHueMix[slot] = (targetMid - targetSubBass + 0.5f).coerceIn(0f, 1f)
                        state.waveCooldown = 0.22f
                    }
                }

                var anyWaveActive = false
                for (i in state.waveProgress.indices) {
                    val p = state.waveProgress[i]
                    if (p > 0f) {
                        val next = p + dt * 1.45f
                        if (next >= 1f) state.waveProgress[i] = 0f
                        else {
                            state.waveProgress[i] = next
                            anyWaveActive = true
                        }
                    }
                }

                state.tick++
                (!isPlaying || suppressed) &&
                    state.loudness < 0.004f &&
                    state.beatPos < 0.004f &&
                    state.glowLuma < 0.004f &&
                    !anyWaveActive &&
                    abs(state.activeFactor - targetActive) < 0.01f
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
        val focal = Offset(size.width * centerX.coerceIn(0.05f, 0.95f), size.height * cy)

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
        val haloR = (minDim * (0.31f + (loud * 0.24f + subBass * 0.12f + beat * 0.20f) * amp)).coerceAtLeast(1f)
        val haloA = ((0.06f + luma * 0.38f) * effOpacity).coerceIn(0f, 0.50f)
        drawCircle(
            brush = Brush.radialGradient(
                0f to c1.copy(alpha = haloA),
                0.42f to c1.copy(alpha = haloA * 0.72f),
                0.76f to c1.copy(alpha = haloA * 0.26f),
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

        // 2. Smooth 24-point polar spectrum aura (CAVA gravity + Monstercat lateral smoothing)
        if (active > 0.01f && (loud > 0.01f || subBass > 0.01f || mid > 0.01f || luma > 0.01f)) {
            val basePolar = minDim * (0.30f + (loud * 0.10f + beat * 0.12f) * amp)
            val stepAngle = (Math.PI * 2.0) / POLAR_POINTS
            val spin = angle * 0.65
            var maxPolarR = basePolar

            for (i in 0 until POLAR_POINTS) {
                val half = i % 12
                val bandIdx = if (half < 6) half * 2 else (11 - half) * 2 + 1
                val mag = state.polarBands[bandIdx]
                val r = basePolar + minDim * (mag * (0.22f + beat * 0.12f) * amp)
                if (r > maxPolarR) maxPolarR = r
                val theta = i * stepAngle + spin
                state.polarX[i] = focal.x + kotlin.math.cos(theta).toFloat() * r
                state.polarY[i] = focal.y + kotlin.math.sin(theta).toFloat() * r
            }
            buildClosedCatmullRomPath(state.polarX, state.polarY, POLAR_POINTS, state.outerPolarPath)
            val outerPolarA = ((0.05f + luma * 0.26f + high * 0.08f) * effOpacity * active).coerceIn(0f, 0.42f)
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

            val innerScale = 0.84f
            for (i in 0 until POLAR_POINTS) {
                state.polarX[i] = focal.x + (state.polarX[i] - focal.x) * innerScale
                state.polarY[i] = focal.y + (state.polarY[i] - focal.y) * innerScale
            }
            buildClosedCatmullRomPath(state.polarX, state.polarY, POLAR_POINTS, state.innerPolarPath)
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
        val coronaR = (minDim * (0.32f + (loud * 0.10f + subBass * 0.08f + beat * 0.22f) * amp)).coerceAtLeast(1f)
        val coronaA = ((0.04f + coronaLuma * 0.36f) * effOpacity * active).coerceIn(0f, 0.46f)
        if (coronaA > 0.004f) {
            drawCircle(
                brush = Brush.radialGradient(
                    0f to Color.Transparent,
                    0.46f to Color.Transparent,
                    0.67f to coronaHighlight.copy(alpha = coronaA),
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

private fun buildClosedCatmullRomPath(xs: FloatArray, ys: FloatArray, count: Int, out: Path) {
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
            PlayerBackdrop.entries.forEach { option ->
                Row(Modifier.fillMaxWidth().helpClickable(ApiTopic.PLAYER_BACKGROUND) { if (!busy) appearance.mode(option) }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(appearance.mode == option, { appearance.mode(option) }, enabled = !busy, modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND))
                    Text(option.label)
                }
            }
            if (appearance.mode == PlayerBackdrop.FLOW) {
                Text("流动速度 · ${"%.1f".format(appearance.speed)}×")
                Slider(appearance.speed, appearance::speed, valueRange = 0.5f..2f, modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND))
                Text("暂停、系统关闭动画或关闭玻璃效果时停止流动。", style = MaterialTheme.typography.bodySmall)
            } else if (appearance.mode != PlayerBackdrop.SOLID) {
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
                Text("律动透明度 · ${(appearance.glowOpacity * 100).roundToInt()}%")
                Slider(appearance.glowOpacity, appearance::glowOpacity,
                    valueRange = PlayerAppearance.MIN_GLOW_SCALE..PlayerAppearance.MAX_GLOW_SCALE,
                    enabled = !busy, modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND))
                Text("水平位置 · ${(appearance.glowCenterX * 100).roundToInt()}%")
                Slider(appearance.glowCenterX, appearance::glowCenterX,
                    valueRange = 0.05f..0.95f,
                    enabled = !busy, modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND))
                Text("垂直位置 · ${(appearance.glowCenterY * 100).roundToInt()}%")
                Slider(appearance.glowCenterY, appearance::glowCenterY,
                    valueRange = PlayerAppearance.MIN_GLOW_CENTER_Y..PlayerAppearance.MAX_GLOW_CENTER_Y,
                    enabled = !busy, modifier = Modifier.apiHelp(ApiTopic.PLAYER_BACKGROUND))
                TextButton(onClick = { appearance.glowCenterX(0.5f); appearance.glowCenterY(0.5f) }, enabled = !busy) {
                    Text("恢复屏幕居中")
                }
                if (abs(appearance.glowCenterX - 0.5f) > 0.005f || abs(appearance.glowAmplitude - PlayerAppearance.DEFAULT_GLOW_AMPLITUDE) > 0.005f ||
                    abs(appearance.glowSensitivity - PlayerAppearance.DEFAULT_GLOW_SENSITIVITY) > 0.005f ||
                    abs(appearance.glowOpacity - PlayerAppearance.DEFAULT_GLOW_OPACITY) > 0.005f ||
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
