package com.rcst20.currentmusic.engine

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.RectF
import android.hardware.input.InputManager
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal enum class DesktopEffect(val label: String, val desc: String) {
    STAGE("舞台", "岛内辉光律动、字词上浮与完整文字外发光"),
    PRECISE("精致", "关闭岛内背景辉光，字词无上浮，文字外发光减半")
}

internal val DESKTOP_LYRIC_PRESET_COLORS: List<Int> = listOf(
    0xFFFFFFFF.toInt(),
    0xFFE0E0E0.toInt(),
    0xFF80DEFF.toInt(),
    0xFF9DE6BA.toInt(),
    0xFFFFD58A.toInt(),
    0xFFFFAACC.toInt(),
    0xFFC5B5FF.toInt(),
    0xFF20232A.toInt()
)

internal val desktopLyricsSettingsOpen = MutableStateFlow(false)

internal fun desktopIslandBackgroundGlowActive(effect: DesktopEffect, glowEnabled: Boolean): Boolean =
    glowEnabled && effect == DesktopEffect.STAGE

internal fun desktopGlowSpreadFactor(spread: Float): Float =
    0.5f + (spread.coerceIn(0.5f, 1.5f) - 0.5f) * 0.2f

internal fun maxAllowedOverlayAlpha(context: Context): Float {
    val maxOpacity = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val input = context.getSystemService(Context.INPUT_SERVICE) as? InputManager
        runCatching { input?.maximumObscuringOpacityForTouch ?: 0.8f }.getOrDefault(0.8f)
    } else {
        0.8f
    }
    return (maxOpacity - 0.01f).coerceIn(0f, 1f)
}

/** Desktop-only appearance; the in-player lyric language, size and offset stay untouched. */
internal class DesktopLyricsPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("desktop_lyrics_appearance_v1", Context.MODE_PRIVATE)

    var effect: DesktopEffect
        get() = DesktopEffect.entries.firstOrNull { it.name == prefs.getString("effect", null) }
            ?: DesktopEffect.STAGE
        set(value) { prefs.edit().putString("effect", value.name).apply(); bump() }

    var fontSize: Float
        get() = prefs.getFloat("font", 14f).coerceIn(12f, 24f)
        set(value) { prefs.edit().putFloat("font", value.coerceIn(12f, 24f)).apply(); bump() }

    var opacity: Float
        get() = prefs.getFloat("opacity", 0.85f).coerceIn(0.35f, 1f)
        set(value) { prefs.edit().putFloat("opacity", value.coerceIn(0.35f, 1f)).apply(); bump() }

    var glow: Boolean
        get() = prefs.getBoolean("glow", true)
        set(value) { prefs.edit().putBoolean("glow", value).apply(); bump() }

    var glowStrength: Float
        get() = prefs.getFloat("glow_strength", 0.65f).coerceIn(0.1f, 1f)
        set(value) { prefs.edit().putFloat("glow_strength", value.coerceIn(0.1f, 1f)).apply(); bump() }

    var textGlowEnabled: Boolean
        get() = prefs.getBoolean("text_glow_enabled", true)
        set(value) { prefs.edit().putBoolean("text_glow_enabled", value).apply(); bump() }

    var textGlowStrength: Float
        get() = prefs.getFloat("text_glow_strength", 1f).coerceIn(0f, 1.5f)
        set(value) { prefs.edit().putFloat("text_glow_strength", value.coerceIn(0f, 1.5f)).apply(); bump() }

    var textGlowSpread: Float
        get() = prefs.getFloat("text_glow_spread", 1f).coerceIn(0.5f, 1.5f)
        set(value) { prefs.edit().putFloat("text_glow_spread", value.coerceIn(0.5f, 1.5f)).apply(); bump() }

    var textColor: Int
        get() = prefs.getInt("text_color", 0xFFFFFFFF.toInt())
        set(value) { prefs.edit().putInt("text_color", value).apply(); bump() }

    var textGlowColor: Int
        get() = prefs.getInt("text_glow_color", 0xFFE0E0E0.toInt())
        set(value) { prefs.edit().putInt("text_glow_color", value).apply(); bump() }

    var offset: Int
        get() = prefs.getInt("offset", 0).coerceIn(-60_000, 60_000)
        set(value) { prefs.edit().putInt("offset", value.coerceIn(-60_000, 60_000)).apply(); bump() }

    /** Null after the user drags the island, so the saved pixel position wins again. */
    var vertical: Float?
        get() = if (prefs.contains("vertical")) prefs.getFloat("vertical", 0.05f).coerceIn(0f, 1f) else null
        set(value) {
            if (value == null) prefs.edit().remove("vertical").apply()
            else prefs.edit().putFloat("vertical", value.coerceIn(0f, 1f)).apply()
            bump()
        }

    var hideInForeground: Boolean
        get() = prefs.getBoolean("hide_in_foreground", false)
        set(value) { prefs.edit().putBoolean("hide_in_foreground", value).apply(); bump() }

    fun revision(): Int = prefs.getInt("rev", 0)

    private fun bump() {
        prefs.edit().putInt("rev", prefs.getInt("rev", 0) + 1).apply()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DesktopLyricsSettingsSheet(model: EngineViewModel, close: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { DesktopLyricsPreferences(context) }
    var effect by remember { mutableStateOf(prefs.effect) }
    var font by remember { mutableFloatStateOf(prefs.fontSize) }
    var opacity by remember { mutableFloatStateOf(prefs.opacity) }
    var glow by remember { mutableStateOf(prefs.glow) }
    var strength by remember { mutableFloatStateOf(prefs.glowStrength) }
    var textGlowEnabled by remember { mutableStateOf(prefs.textGlowEnabled) }
    var textGlowStrength by remember { mutableFloatStateOf(prefs.textGlowStrength) }
    var textGlowSpread by remember { mutableFloatStateOf(prefs.textGlowSpread) }
    var textColor by remember { mutableIntStateOf(prefs.textColor) }
    var textGlowColor by remember { mutableIntStateOf(prefs.textGlowColor) }
    var offset by remember { mutableFloatStateOf(prefs.offset.toFloat()) }
    var vertical by remember { mutableFloatStateOf(prefs.vertical ?: 0.05f) }
    var hideInForeground by remember { mutableStateOf(prefs.hideInForeground) }
    val translation by model.desktopLyricsTranslation.collectAsState()
    val locked by model.desktopLyricsLocked.collectAsState()
    val maxAllowedAlpha = remember(context) { maxAllowedOverlayAlpha(context) }
    val effectiveAlpha = minOf(opacity, maxAllowedAlpha)

    DisposableEffect(Unit) {
        desktopLyricsSettingsOpen.value = true
        model.notifyDesktopLyricsConfigChanged()
        onDispose {
            desktopLyricsSettingsOpen.value = false
            model.notifyDesktopLyricsConfigChanged()
        }
    }

    var previewPhase by remember { mutableFloatStateOf(0f) }
    val animatePreview = desktopIslandBackgroundGlowActive(effect, glow) && ValueAnimator.areAnimatorsEnabled()
    LaunchedEffect(animatePreview) {
        if (!animatePreview) return@LaunchedEffect
        while (true) {
            previewPhase = (previewPhase + 0.045f) % 6.2831855f
            delay(33L)
        }
    }

    GlassSheet(onDismissRequest = close) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 640.dp).verticalScroll(rememberScrollState())
                .navigationBarsPadding().padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("桌面歌词", style = MaterialTheme.typography.titleLarge)
            Text(
                "灵动岛双窗口架构 + 岛内辉光律动，独立于播放页设置",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            DesktopIslandPreviewCard(
                effect = effect,
                fontSizeSp = font,
                alpha = effectiveAlpha,
                glowEnabled = glow,
                glowStrength = strength,
                textGlowEnabled = textGlowEnabled,
                textGlowStrength = textGlowStrength,
                textGlowSpread = textGlowSpread,
                textColor = textColor,
                textGlowColor = textGlowColor,
                showTranslation = translation,
                phase = previewPhase
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && opacity > maxAllowedAlpha + 0.005f) {
                Text(
                    "系统限制触摸穿透窗口最高不透明度为 ${(maxAllowedAlpha * 100).roundToInt()}%，实际显示已自动限制为 ${(effectiveAlpha * 100).roundToInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }

            HorizontalDivider(Modifier.padding(vertical = 2.dp))
            Text("动画效果", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DesktopEffect.entries.forEach { option ->
                    FilterChip(
                        selected = effect == option,
                        onClick = { effect = option; prefs.effect = option; model.notifyDesktopLyricsConfigChanged() },
                        label = { Text(option.label) }
                    )
                }
            }
            Text(
                effect.desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider(Modifier.padding(vertical = 2.dp))
            Text("显示样式", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text("字号 · ${font.roundToInt()} sp")
            Slider(font, { font = it; prefs.fontSize = it; model.notifyDesktopLyricsConfigChanged() }, valueRange = 12f..24f)
            Text("不透明度 · ${(opacity * 100).roundToInt()}%")
            Slider(opacity, { opacity = it; prefs.opacity = it; model.notifyDesktopLyricsConfigChanged() }, valueRange = 0.35f..1f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("显示翻译", Modifier.weight(1f))
                Switch(translation, model::setDesktopLyricsTranslation)
            }
            Text("文字颜色", style = MaterialTheme.typography.bodyMedium)
            DesktopColorSwatchRow(selected = textColor) {
                textColor = it; prefs.textColor = it; model.notifyDesktopLyricsConfigChanged()
            }

            HorizontalDivider(Modifier.padding(vertical = 2.dp))
            Text("辉光与律动", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("岛内辉光律动")
                    if (effect != DesktopEffect.STAGE) {
                        Text(
                            "仅「舞台」模式开启背景辉光",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(glow, { glow = it; prefs.glow = it; model.notifyDesktopLyricsConfigChanged() })
            }
            if (glow) {
                Text("律动强度 · ${(strength * 100).roundToInt()}%")
                Slider(strength, { strength = it; prefs.glowStrength = it; model.notifyDesktopLyricsConfigChanged() }, valueRange = 0.1f..1f)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("文字外发光", Modifier.weight(1f))
                Switch(textGlowEnabled, { textGlowEnabled = it; prefs.textGlowEnabled = it; model.notifyDesktopLyricsConfigChanged() })
            }
            if (textGlowEnabled) {
                Text("外发光强度 · ${(textGlowStrength * 100).roundToInt()}%")
                Slider(
                    textGlowStrength,
                    { textGlowStrength = it; prefs.textGlowStrength = it; model.notifyDesktopLyricsConfigChanged() },
                    valueRange = 0f..1.5f
                )
                Text("外发光扩散 · ${(textGlowSpread * 100).roundToInt()}%")
                Slider(
                    textGlowSpread,
                    { textGlowSpread = it; prefs.textGlowSpread = it; model.notifyDesktopLyricsConfigChanged() },
                    valueRange = 0.5f..1.5f
                )
                Text("发光颜色", style = MaterialTheme.typography.bodyMedium)
                DesktopColorSwatchRow(selected = textGlowColor) {
                    textGlowColor = it; prefs.textGlowColor = it; model.notifyDesktopLyricsConfigChanged()
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 2.dp))
            Text("窗口位置与交互", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text("垂直位置 · ${(vertical * 100).roundToInt()}%")
            Slider(vertical, { vertical = it; prefs.vertical = it; model.notifyDesktopLyricsConfigChanged() }, valueRange = 0f..1f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("锁定并穿透触摸", Modifier.weight(1f))
                Switch(locked, model::setDesktopLyricsLocked)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("应用在前台时隐藏", Modifier.weight(1f))
                Switch(hideInForeground, { hideInForeground = it; prefs.hideInForeground = it; model.notifyDesktopLyricsConfigChanged() })
            }
            Text(
                "手势：轻点封面播放/暂停 · 轻点歌词切换 FPS · 左滑下一首 / 右滑上一首 · 上滑收起 · 长按拖动位置",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider(Modifier.padding(vertical = 2.dp))
            Text("歌词同步", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text("桌面附加偏移 · ${offset.roundToInt()} ms")
            Slider(
                offset,
                { offset = it; prefs.offset = it.roundToInt(); model.notifyDesktopLyricsConfigChanged() },
                valueRange = -60_000f..60_000f
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val next = (offset.roundToInt() - 100).coerceIn(-60_000, 60_000)
                    offset = next.toFloat(); prefs.offset = next; model.notifyDesktopLyricsConfigChanged()
                }) { Text("延后 100ms") }
                OutlinedButton(onClick = {
                    offset = 0f; prefs.offset = 0; model.notifyDesktopLyricsConfigChanged()
                }) { Text("归零") }
                OutlinedButton(onClick = {
                    val next = (offset.roundToInt() + 100).coerceIn(-60_000, 60_000)
                    offset = next.toFloat(); prefs.offset = next; model.notifyDesktopLyricsConfigChanged()
                }) { Text("提前 100ms") }
            }
            Text(
                "预览时悬浮窗暂隐；锁屏、息屏或减弱动态效果时自动停止动态绘制。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DesktopColorSwatchRow(selected: Int, onPick: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DESKTOP_LYRIC_PRESET_COLORS.forEach { argb ->
            val active = selected == argb
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(
                        width = if (active) 2.5.dp else 1.dp,
                        color = if (active) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.25f),
                        shape = CircleShape
                    )
                    .clickable { onPick(argb) }
            )
        }
    }
}

@Composable
private fun DesktopIslandPreviewCard(
    effect: DesktopEffect,
    fontSizeSp: Float,
    alpha: Float,
    glowEnabled: Boolean,
    glowStrength: Float,
    textGlowEnabled: Boolean,
    textGlowStrength: Float,
    textGlowSpread: Float,
    textColor: Int,
    textGlowColor: Int,
    showTranslation: Boolean,
    phase: Float
) {
    val density = LocalDensity.current
    val pillHeightDp = remember(fontSizeSp, showTranslation) {
        val primary = fontSizeSp * 1.25f
        val trans = if (showTranslation) maxOf(10f, fontSizeSp * 0.72f) * 1.2f else 0f
        (primary + trans + 20f).coerceIn(44f, 76f)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF303646), Color(0xFF161A25))))
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(pillHeightDp.dp)
        ) {
            val d = density.density
            val h = size.height
            val w = size.width
            val r = h / 2f
            val pillPath = android.graphics.Path().apply {
                addRoundRect(RectF(0f, 0f, w, h), r, r, android.graphics.Path.Direction.CW)
            }
            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                nc.save()
                nc.clipPath(pillPath)

                // Obsidian capsule fill
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = android.graphics.LinearGradient(
                        0f, 0f, 0f, h,
                        intArrayOf(0xFF11141B.toInt(), 0xFF080B10.toInt()),
                        null,
                        android.graphics.Shader.TileMode.CLAMP
                    )
                    this.alpha = (alpha.coerceIn(0.35f, 1f) * 255).toInt()
                }
                nc.drawRect(0f, 0f, w, h, bgPaint)

                // Optional Stage glow rhythm preview inside pill
                if (desktopIslandBackgroundGlowActive(effect, glowEnabled)) {
                    val pulse = 0.55f + 0.45f * sin(phase * 1.6f)
                    val orbitX = w * (0.5f + 0.24f * cos(phase))
                    val orbitY = h * (0.5f + 0.16f * sin(phase * 1.3f))
                    val haloA = (glowStrength * pulse * 0.45f * alpha).coerceIn(0f, 0.55f)
                    val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = android.graphics.RadialGradient(
                            w * 0.42f, h * 0.5f, maxOf(w * 0.45f, 1f),
                            intArrayOf(
                                android.graphics.Color.argb((haloA * 255).toInt(), 0x80, 0xDE, 0xFF),
                                0
                            ),
                            null,
                            android.graphics.Shader.TileMode.CLAMP
                        )
                    }
                    nc.drawRect(0f, 0f, w, h, haloPaint)
                    val poolA = (glowStrength * (0.35f + 0.25f * pulse) * alpha).coerceIn(0f, 0.45f)
                    val poolPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = android.graphics.RadialGradient(
                            orbitX, orbitY, maxOf(h * 1.4f, 1f),
                            intArrayOf(
                                android.graphics.Color.argb((poolA * 255).toInt(), 0xC5, 0xB5, 0xFF),
                                0
                            ),
                            null,
                            android.graphics.Shader.TileMode.CLAMP
                        )
                    }
                    nc.drawRect(0f, 0f, w, h, poolPaint)
                }

                // Cover disc
                val coverDiam = (h - 8f * d).coerceAtLeast(22f * d)
                val coverCx = 5f * d + coverDiam / 2f
                val coverCy = h / 2f
                val coverPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = android.graphics.LinearGradient(
                        coverCx - coverDiam / 2f, coverCy - coverDiam / 2f,
                        coverCx + coverDiam / 2f, coverCy + coverDiam / 2f,
                        intArrayOf(0xFF4F6BFF.toInt(), 0xFF9C6BFF.toInt(), 0xFF282C38.toInt()),
                        null,
                        android.graphics.Shader.TileMode.CLAMP
                    )
                }
                nc.drawCircle(coverCx, coverCy, coverDiam / 2f, coverPaint)
                nc.drawCircle(coverCx, coverCy, coverDiam * 0.14f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFF0A0D12.toInt()
                })

                // Vertical progress divider (18dp x 22dp)
                val divX = 5f * d + coverDiam + 6f * d
                val barX = divX + 2f * d
                val barH = 22f * d
                val barTop = (h - barH) / 2f
                val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0x33FFFFFF
                    strokeWidth = 1.5f * d
                    strokeCap = Paint.Cap.ROUND
                }
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xF2FFFFFF.toInt()
                    strokeWidth = 1.5f * d
                    strokeCap = Paint.Cap.ROUND
                }
                nc.drawLine(barX, barTop, barX, barTop + barH, trackPaint)
                nc.drawLine(barX, barTop + barH * 0.35f, barX, barTop + barH, fillPaint)

                val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xE6FFFFFF.toInt()
                    textSize = 7.5f * density.fontScale * d
                    typeface = android.graphics.Typeface.MONOSPACE
                    textAlign = Paint.Align.CENTER
                }
                nc.save()
                nc.translate(divX + 10f * d, h / 2f)
                nc.rotate(-90f)
                val timeFm = timePaint.fontMetrics
                nc.drawText("1:42", 0f, -(timeFm.ascent + timeFm.descent) / 2f, timePaint)
                nc.restore()

                // Lyrics preview
                val textStart = divX + 18f * d + 4f * d
                val primaryText = "灵动岛桌面歌词 · 辉光律动"
                val transText = "Dynamic Island Lyrics Preview"
                val primaryPx = fontSizeSp.coerceIn(12f, 20f) * density.fontScale * d * 0.9f
                val transPx = maxOf(10f, fontSizeSp * 0.72f) * density.fontScale * d * 0.9f

                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = primaryPx
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    color = textColor
                }
                val pFm = textPaint.fontMetrics
                val pHeight = pFm.descent - pFm.ascent
                val tPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = transPx
                    color = androidx.core.graphics.ColorUtils.setAlphaComponent(textColor, 191)
                }
                val tFm = tPaint.fontMetrics
                val tHeight = if (showTranslation) tFm.descent - tFm.ascent + 2f * d else 0f
                val totalH = pHeight + tHeight
                val topY = (h - totalH) / 2f
                val pBaseline = topY - pFm.ascent

                val effectGlowMult = if (effect == DesktopEffect.STAGE) 1f else 0.5f
                if (textGlowEnabled && textGlowStrength > 0.01f) {
                    val glowAlpha = (textGlowStrength * effectGlowMult * 0.78f).coerceIn(0f, 1f)
                    val radius = (6f * d * desktopGlowSpreadFactor(textGlowSpread)).coerceAtLeast(1f)
                    val glowPaint = Paint(textPaint).apply {
                        color = androidx.core.graphics.ColorUtils.setAlphaComponent(
                            textGlowColor,
                            (glowAlpha * 255).toInt()
                        )
                        maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.OUTER)
                    }
                    nc.drawText(primaryText, textStart, pBaseline, glowPaint)
                }
                // Highlight half sung / half unsung
                val unsungAlpha = if (effect == DesktopEffect.STAGE) 0.35f else 0.55f
                val splitX = textStart + textPaint.measureText(primaryText) * 0.62f
                nc.save()
                nc.clipRect(textStart, 0f, splitX, h)
                nc.drawText(primaryText, textStart, pBaseline, textPaint)
                nc.restore()
                nc.save()
                nc.clipRect(splitX, 0f, w, h)
                textPaint.color = androidx.core.graphics.ColorUtils.setAlphaComponent(
                    textColor,
                    (unsungAlpha * 255).toInt()
                )
                nc.drawText(primaryText, textStart, pBaseline, textPaint)
                nc.restore()

                if (showTranslation) {
                    val tBaseline = topY + pHeight + 2f * d - tFm.ascent
                    nc.drawText(transText, textStart, tBaseline, tPaint)
                }

                nc.restore()
            }

            // 0.6dp crisp hairline gradient border
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color(0x29FFFFFF), Color(0x09FFFFFF))),
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = CornerRadius(r, r),
                style = Stroke(width = 0.6f * d)
            )
        }
    }
}
