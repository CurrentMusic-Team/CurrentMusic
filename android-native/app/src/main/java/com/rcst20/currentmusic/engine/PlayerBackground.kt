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

internal enum class PlayerBackdrop(val label: String) { FLOW("流动背景"), FROSTED("封面毛玻璃"), CUSTOM("自定义图片"), SOLID("纯色背景") }
internal class PlayerAppearance(context: Context) {
    private val preferences = context.getSharedPreferences("engine_style", Context.MODE_PRIVATE)
    var mode by mutableStateOf(PlayerBackdrop.entries.firstOrNull { it.name == preferences.getString("player_background", null) } ?: PlayerBackdrop.FROSTED)
        private set
    var blur by mutableFloatStateOf(preferences.getFloat("player_blur", 35f).coerceIn(0f, 100f)); private set
    var speed by mutableFloatStateOf(preferences.getFloat("player_speed", 1f).coerceIn(0.5f, 2f)); private set
    var image by mutableStateOf(preferences.getString("player_image", "").orEmpty()); private set
    var coverCircle by mutableStateOf(preferences.getBoolean("player_cover_circle", false)); private set
    fun mode(value: PlayerBackdrop) { mode = value; preferences.edit().putString("player_background", value.name).apply() }
    fun blur(value: Float) { blur = value.coerceIn(0f, 100f); preferences.edit().putFloat("player_blur", blur).apply() }
    fun speed(value: Float) { speed = value.coerceIn(0.5f, 2f); preferences.edit().putFloat("player_speed", speed).apply() }
    fun coverCircle(value: Boolean) { coverCircle = value; preferences.edit().putBoolean("player_cover_circle", value).apply() }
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
    hsv[1] = hsv[1].coerceIn(0.58f, 0.94f)
    hsv[2] = hsv[2].coerceIn(0.68f, 0.95f)
    return Color(android.graphics.Color.HSVToColor(255, hsv))
}

@Composable
internal fun BoxScope.PlayerBackground(
    track: Track,
    playing: Boolean,
    appearance: PlayerAppearance,
    spectrum: FloatArray = FloatArray(12)
) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalGlassEnabled.current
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
        ReactiveCircularGlow(
            palette = palette,
            spectrum = spectrum,
            playing = playing,
            speed = appearance.speed,
            intensity = if (darkTheme) 0.72f else 0.52f
        )
        return
    }
    Box(Modifier.matchParentSize().background(Color(0xFF0A0B0F)))
    if (appearance.mode == PlayerBackdrop.FLOW) {
        val motion = glass && playing && ValueAnimator.areAnimatorsEnabled()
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
        ReactiveCircularGlow(
            palette = palette,
            spectrum = spectrum,
            playing = playing,
            speed = appearance.speed,
            intensity = 1f
        )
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
    ReactiveCircularGlow(
        palette = palette,
        spectrum = spectrum,
        playing = playing,
        speed = appearance.speed,
        intensity = 1f
    )
}

private class CircularGlowState {
    var bass = 0f
    var mid = 0f
    var high = 0f
    var punch = 0f
    var activeFactor = 0f
    var orbitPhase = 0f

    var bassFloor = 0.25f
    var bassCeil = 0.65f
    var midFloor = 0.22f
    var midCeil = 0.60f
    var highFloor = 0.16f
    var highCeil = 0.55f

    var avgBass = 0f
    var avgTotal = 0f
    var waveCooldown = 0f

    val waveProgress = FloatArray(3)
    val waveStrength = FloatArray(3)
    val waveHueMix = FloatArray(3)

    var tick by mutableLongStateOf(0L)
}

@Composable
private fun BoxScope.ReactiveCircularGlow(
    palette: Pair<Color, Color>?,
    spectrum: FloatArray,
    playing: Boolean,
    speed: Float,
    intensity: Float
) {
    val state = remember { CircularGlowState() }
    val latestSpectrum by rememberUpdatedState(spectrum)
    val latestPlaying by rememberUpdatedState(playing)
    val animatorsEnabled = ValueAnimator.areAnimatorsEnabled()

    LaunchedEffect(playing, animatorsEnabled, speed) {
        if (!animatorsEnabled) {
            state.activeFactor = if (playing) 1f else 0f
            state.tick++
            return@LaunchedEffect
        }
        var lastNs = 0L
        while (true) {
            val shouldStop = withFrameNanos { frameNs ->
                val dt = if (lastNs == 0L) 0.016f else ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNs = frameNs
                val isPlaying = latestPlaying
                val spec = latestSpectrum

                val rawBass = if (isPlaying) {
                    val b0 = spec.getOrElse(0) { 0f }
                    val b1 = spec.getOrElse(1) { 0f }
                    val b2 = spec.getOrElse(2) { 0f }
                    (maxOf(b0, b1, b2) * 0.60f + (b0 * 0.45f + b1 * 0.35f + b2 * 0.20f) * 0.40f).coerceIn(0f, 1f)
                } else 0f
                val rawMid = if (isPlaying) {
                    val m0 = spec.getOrElse(3) { 0f }
                    val m1 = spec.getOrElse(4) { 0f }
                    val m2 = spec.getOrElse(5) { 0f }
                    val m3 = spec.getOrElse(6) { 0f }
                    (maxOf(m0, m1, m2, m3) * 0.55f + ((m0 + m1 + m2 + m3) / 4f) * 0.45f).coerceIn(0f, 1f)
                } else 0f
                val rawHigh = if (isPlaying) {
                    val h0 = spec.getOrElse(7) { 0f }
                    val h1 = spec.getOrElse(8) { 0f }
                    val h2 = spec.getOrElse(9) { 0f }
                    val h3 = spec.getOrElse(10) { 0f }
                    val h4 = spec.getOrElse(11) { 0f }
                    (maxOf(h0, h1, h2, h3, h4) * 0.55f + ((h0 + h1 + h2 + h3 + h4) / 5f) * 0.45f).coerceIn(0f, 1f)
                } else 0f
                val rawTotal = (rawBass * 0.46f + rawMid * 0.34f + rawHigh * 0.20f).coerceIn(0f, 1f)
                val gate = (rawTotal / 0.16f).coerceIn(0f, 1f)

                if (isPlaying && rawTotal > 0.04f) {
                    state.bassFloor += (rawBass - state.bassFloor) * (dt * if (rawBass < state.bassFloor) 2.5f else 0.18f).coerceAtMost(1f)
                    state.bassCeil += (rawBass - state.bassCeil) * (dt * if (rawBass > state.bassCeil) 3.5f else 0.22f).coerceAtMost(1f)
                    state.midFloor += (rawMid - state.midFloor) * (dt * if (rawMid < state.midFloor) 2.5f else 0.18f).coerceAtMost(1f)
                    state.midCeil += (rawMid - state.midCeil) * (dt * if (rawMid > state.midCeil) 3.5f else 0.22f).coerceAtMost(1f)
                    state.highFloor += (rawHigh - state.highFloor) * (dt * if (rawHigh < state.highFloor) 2.5f else 0.18f).coerceAtMost(1f)
                    state.highCeil += (rawHigh - state.highCeil) * (dt * if (rawHigh > state.highCeil) 3.5f else 0.22f).coerceAtMost(1f)
                }

                fun shape(value: Float, floor: Float, ceil: Float): Float {
                    val span = (ceil - floor).coerceAtLeast(0.18f)
                    val norm = (((value - floor) / span) * gate).coerceIn(0f, 1f)
                    return norm * norm * 0.35f + norm * 0.65f
                }

                val targetBass = if (isPlaying) shape(rawBass, state.bassFloor, state.bassCeil) else 0f
                val targetMid = if (isPlaying) shape(rawMid, state.midFloor, state.midCeil) else 0f
                val targetHigh = if (isPlaying) shape(rawHigh, state.highFloor, state.highCeil) else 0f

                val bassFlux = (rawBass - state.avgBass).coerceAtLeast(0f)
                val totalFlux = (rawTotal - state.avgTotal).coerceAtLeast(0f)
                val avgAlpha = (dt * 3.2f).coerceAtMost(1f)
                state.avgBass += (rawBass - state.avgBass) * avgAlpha
                state.avgTotal += (rawTotal - state.avgTotal) * avgAlpha

                val instantPunch = if (isPlaying) ((bassFlux * 4.5f + totalFlux * 3.0f) * gate).coerceIn(0f, 1f) else 0f
                state.punch += (instantPunch - state.punch) * (dt * if (instantPunch > state.punch) 28f else 4.5f).coerceAtMost(1f)

                state.bass += (targetBass - state.bass) * (dt * if (targetBass > state.bass) 20f else 6.5f).coerceAtMost(1f)
                state.mid += (targetMid - state.mid) * (dt * if (targetMid > state.mid) 18f else 6.8f).coerceAtMost(1f)
                state.high += (targetHigh - state.high) * (dt * if (targetHigh > state.high) 20f else 7.5f).coerceAtMost(1f)

                val targetActive = if (isPlaying) 1f else 0f
                state.activeFactor += (targetActive - state.activeFactor) * (dt * if (isPlaying) 5.5f else 1.7f).coerceAtMost(1f)

                if (isPlaying) {
                    state.orbitPhase = (state.orbitPhase + dt / 8.5f * speed * (1f + state.mid * 0.55f)) % 1f
                }

                state.waveCooldown = (state.waveCooldown - dt).coerceAtLeast(0f)
                if (isPlaying && state.waveCooldown <= 0f && gate > 0.25f && (bassFlux > 0.055f || totalFlux > 0.065f)) {
                    var slot = -1
                    var maxProgress = -1f
                    for (i in state.waveProgress.indices) {
                        val p = state.waveProgress[i]
                        if (p <= 0f) {
                            slot = i
                            break
                        }
                        if (p > maxProgress) {
                            maxProgress = p
                            slot = i
                        }
                    }
                    if (slot >= 0) {
                        state.waveProgress[slot] = 0.001f
                        state.waveStrength[slot] = (0.45f + instantPunch * 0.55f).coerceIn(0.35f, 1f)
                        state.waveHueMix[slot] = (rawMid - rawBass + 0.5f).coerceIn(0f, 1f)
                        state.waveCooldown = 0.21f
                    }
                }
                var anyWaveActive = false
                for (i in state.waveProgress.indices) {
                    val p = state.waveProgress[i]
                    if (p > 0f) {
                        val next = p + dt * 1.25f
                        if (next >= 1f) {
                            state.waveProgress[i] = 0f
                        } else {
                            state.waveProgress[i] = next
                            anyWaveActive = true
                        }
                    }
                }

                state.tick++
                !isPlaying && state.activeFactor < 0.004f && state.punch < 0.004f && !anyWaveActive
            }
            if (shouldStop) break
        }
    }

    val c1 = liftGlowColor(palette?.first ?: Color(0xFF4C80FF))
    val c2 = liftGlowColor(palette?.second ?: Color(0xFF8B5CF6))
    val c3 = lerp(c1, c2, 0.55f)
    val coronaHighlight = lerp(c1, Color.White, 0.38f)

    Canvas(Modifier.matchParentSize()) {
        // Read tick inside draw scope so animation invalidates Draw only without Compose recomposition.
        @Suppress("UNUSED_VARIABLE")
        val frameTick = state.tick
        val minDim = size.minDimension
        val focal = if (size.height >= size.width) {
            Offset(size.width * 0.50f, size.height * 0.34f)
        } else {
            Offset(size.width * 0.28f, size.height * 0.44f)
        }

        val bass = state.bass
        val mid = state.mid
        val high = state.high
        val punch = state.punch
        val activeFactor = state.activeFactor
        val angle = state.orbitPhase * Math.PI * 2
        val breathe = kotlin.math.sin(angle * 2.0).toFloat() * 0.03f * activeFactor

        // 1. Outer bass breathing halo
        val r1 = (minDim * (0.44f + bass * 0.40f + punch * 0.18f + breathe)).coerceAtLeast(1f)
        val a1 = ((0.14f + bass * 0.26f + punch * 0.18f) * intensity).coerceIn(0f, 0.58f)
        drawCircle(
            brush = Brush.radialGradient(
                0f to c1.copy(alpha = a1),
                0.38f to c1.copy(alpha = a1 * 0.78f),
                0.70f to c1.copy(alpha = a1 * 0.34f),
                1f to Color.Transparent,
                center = focal,
                radius = r1
            ),
            radius = r1,
            center = focal
        )

        // 2. Mid-frequency orbital glow
        val orbitMid = minDim * (0.05f + mid * 0.16f + punch * 0.05f)
        val cMid = Offset(
            focal.x + kotlin.math.cos(angle).toFloat() * orbitMid,
            focal.y + kotlin.math.sin(angle).toFloat() * orbitMid
        )
        val r2 = (minDim * (0.32f + mid * 0.34f + punch * 0.14f)).coerceAtLeast(1f)
        val a2 = ((0.10f + mid * 0.26f + punch * 0.14f) * intensity).coerceIn(0f, 0.50f)
        drawCircle(
            brush = Brush.radialGradient(
                0f to c2.copy(alpha = a2),
                0.42f to c2.copy(alpha = a2 * 0.72f),
                0.74f to c2.copy(alpha = a2 * 0.28f),
                1f to Color.Transparent,
                center = cMid,
                radius = r2
            ),
            radius = r2,
            center = cMid
        )

        // 3. High-frequency counter-orbit harmonic shimmer
        val orbitHigh = minDim * (0.06f + high * 0.15f)
        val cHigh = Offset(
            focal.x + kotlin.math.cos(-angle * 1.3 + 2.4).toFloat() * orbitHigh,
            focal.y + kotlin.math.sin(-angle * 1.3 + 2.4).toFloat() * orbitHigh
        )
        val r3 = (minDim * (0.24f + high * 0.22f + punch * 0.08f)).coerceAtLeast(1f)
        val a3 = ((0.06f + high * 0.22f + punch * 0.12f) * intensity).coerceIn(0f, 0.40f)
        drawCircle(
            brush = Brush.radialGradient(
                0f to c3.copy(alpha = a3),
                0.45f to c3.copy(alpha = a3 * 0.65f),
                0.76f to c3.copy(alpha = a3 * 0.22f),
                1f to Color.Transparent,
                center = cHigh,
                radius = r3
            ),
            radius = r3,
            center = cHigh
        )

        // 4. Cover-rim reactive luminous corona
        val energy = (bass * 0.50f + mid * 0.32f + high * 0.18f).coerceIn(0f, 1f)
        val coronaR = (minDim * (0.40f + energy * 0.26f + punch * 0.16f)).coerceAtLeast(1f)
        val coronaA = ((0.08f + energy * 0.24f + punch * 0.20f) * intensity * activeFactor).coerceIn(0f, 0.52f)
        if (coronaA > 0.004f) {
            drawCircle(
                brush = Brush.radialGradient(
                    0f to Color.Transparent,
                    0.44f to Color.Transparent,
                    0.66f to coronaHighlight.copy(alpha = coronaA),
                    0.74f to c1.copy(alpha = coronaA * 0.85f),
                    1f to Color.Transparent,
                    center = focal,
                    radius = coronaR
                ),
                radius = coronaR,
                center = focal
            )
        }

        // 5. Expanding circular beat glow waves
        for (i in state.waveProgress.indices) {
            val rawP = state.waveProgress[i]
            if (rawP <= 0f) continue
            val eased = 1f - (1f - rawP) * (1f - rawP)
            val waveR = (minDim * (0.36f + eased * 0.66f)).coerceAtLeast(1f)
            val fade = (1f - rawP) * (1f - rawP)
            val waveA = (fade * state.waveStrength[i] * 0.42f * intensity * activeFactor).coerceIn(0f, 0.42f)
            if (waveA > 0.004f) {
                val waveColor = lerp(c1, c2, state.waveHueMix[i])
                val wavePeak = lerp(waveColor, Color.White, 0.32f)
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to Color.Transparent,
                        0.52f to Color.Transparent,
                        0.72f to wavePeak.copy(alpha = waveA),
                        0.84f to waveColor.copy(alpha = waveA * 0.60f),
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
