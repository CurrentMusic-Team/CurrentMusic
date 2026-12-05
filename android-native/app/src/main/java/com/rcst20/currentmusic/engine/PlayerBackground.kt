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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.SuccessResult
import coil.request.ImageRequest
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
    var mode by mutableStateOf(PlayerBackdrop.entries.firstOrNull { it.name == preferences.getString("player_background", null) } ?: PlayerBackdrop.FLOW)
        private set
    var blur by mutableFloatStateOf(preferences.getFloat("player_blur", 35f).coerceIn(0f, 100f)); private set
    var speed by mutableFloatStateOf(preferences.getFloat("player_speed", 1f).coerceIn(0.5f, 2f)); private set
    var image by mutableStateOf(preferences.getString("player_image", "").orEmpty()); private set
    fun mode(value: PlayerBackdrop) { mode = value; preferences.edit().putString("player_background", value.name).apply() }
    fun blur(value: Float) { blur = value.coerceIn(0f, 100f); preferences.edit().putFloat("player_blur", blur).apply() }
    fun speed(value: Float) { speed = value.coerceIn(0.5f, 2f); preferences.edit().putFloat("player_speed", speed).apply() }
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

@Composable
internal fun BoxScope.PlayerBackground(track: Track, playing: Boolean, appearance: PlayerAppearance) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalGlassEnabled.current
    val context = LocalContext.current
    Box(Modifier.matchParentSize().background(colors.surface))
    if (appearance.mode == PlayerBackdrop.SOLID) return
    if (appearance.mode == PlayerBackdrop.FLOW) {
        val tint by produceState<Color?>(null, track.artwork) {
            value = null
            val url = track.artwork.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isBlank() && it.password.isBlank() }
            if (url != null) try {
                value = withContext(Dispatchers.IO) {
                    val result = context.imageLoader.execute(ImageRequest.Builder(context).data(url.toString()).size(32).allowHardware(false).build())
                    val bitmap = ((result as? SuccessResult)?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                        ?: return@withContext null
                    var r = 0L; var g = 0L; var b = 0L; var n = 0
                    for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
                        val p = bitmap.getPixel(x, y); r += p ushr 16 and 255; g += p ushr 8 and 255; b += p and 255; n++
                    }
                    if (n == 0) null else Color((255 shl 24) or (r / n).toInt().shl(16) or (g / n).toInt().shl(8) or (b / n).toInt())
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { /* Album colour is decorative, never a playback dependency. */ }
        }
        val motion = glass && playing && ValueAnimator.areAnimatorsEnabled()
        val phase by produceState(0f, motion, appearance.speed) {
            if (motion) {
                val initial = value
                val start = android.os.SystemClock.elapsedRealtime()
                while (true) withFrameNanos {
                    value = (initial + (android.os.SystemClock.elapsedRealtime() - start) / 12000f * appearance.speed) % 1f
                }
            }
        }
        Canvas(Modifier.matchParentSize()) {
            drawRect(Brush.linearGradient(listOf(colors.tertiaryContainer, colors.surface, colors.primaryContainer)))
            val angle = phase * Math.PI * 2
            val center = androidx.compose.ui.geometry.Offset(
                size.width * (0.5f + kotlin.math.sin(angle).toFloat() * 0.25f),
                size.height * (0.4f + kotlin.math.cos(angle).toFloat() * 0.2f))
            drawRect(Brush.radialGradient(listOf((tint ?: colors.primary).copy(alpha = 0.28f), Color.Transparent), center, size.maxDimension * 0.7f))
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
    Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
        colors.surface.copy(alpha = 0.66f), colors.surface.copy(alpha = 0.8f), colors.surface.copy(alpha = 0.94f)))))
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
