package com.rcst20.currentmusic.engine

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Desktop-only appearance; the in-player lyric language, size and offset stay untouched. */
internal class DesktopLyricsPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("desktop_lyrics_appearance_v1", Context.MODE_PRIVATE)
    var fontSize: Float
        get() = prefs.getFloat("font", 16f).coerceIn(12f, 24f)
        set(value) { prefs.edit().putFloat("font", value.coerceIn(12f, 24f)).apply() }
    var opacity: Float
        get() = prefs.getFloat("opacity", 0.85f).coerceIn(0.35f, 0.95f)
        set(value) { prefs.edit().putFloat("opacity", value.coerceIn(0.35f, 0.95f)).apply() }
    var glow: Boolean
        get() = prefs.getBoolean("glow", true)
        set(value) { prefs.edit().putBoolean("glow", value).apply() }
    var glowStrength: Float
        get() = prefs.getFloat("glow_strength", 0.65f).coerceIn(0.1f, 1f)
        set(value) { prefs.edit().putFloat("glow_strength", value.coerceIn(0.1f, 1f)).apply() }
    var offset: Int
        get() = prefs.getInt("offset", 0).coerceIn(-30_000, 30_000)
        set(value) { prefs.edit().putInt("offset", value.coerceIn(-30_000, 30_000)).apply() }
    /** Null after the user drags the island, so the saved pixel position wins again. */
    var vertical: Float?
        get() = if (prefs.contains("vertical")) prefs.getFloat("vertical", 0.08f).coerceIn(0f, 1f) else null
        set(value) {
            if (value == null) prefs.edit().remove("vertical").apply()
            else prefs.edit().putFloat("vertical", value.coerceIn(0f, 1f)).apply()
        }
}

@Composable
internal fun DesktopLyricsSettingsSheet(model: EngineViewModel, close: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { DesktopLyricsPreferences(context) }
    var font by remember { mutableFloatStateOf(prefs.fontSize) }
    var opacity by remember { mutableFloatStateOf(prefs.opacity) }
    var glow by remember { mutableStateOf(prefs.glow) }
    var strength by remember { mutableFloatStateOf(prefs.glowStrength) }
    var offset by remember { mutableFloatStateOf(prefs.offset.toFloat()) }
    var vertical by remember { mutableFloatStateOf(prefs.vertical ?: 0.08f) }
    val translation by model.desktopLyricsTranslation.collectAsState()
    val locked by model.desktopLyricsLocked.collectAsState()
    GlassSheet(onDismissRequest = close) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 580.dp).verticalScroll(rememberScrollState())
                .navigationBarsPadding().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("桌面歌词", style = MaterialTheme.typography.titleLarge)
            Text("同步播放页逐字时间轴与单曲偏移，外观可独立调节", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("字号 · ${font.roundToInt()}")
            Slider(font, { font = it; prefs.fontSize = it }, valueRange = 12f..24f)
            Text("不透明度 · ${(opacity * 100).roundToInt()}%")
            Slider(opacity, { opacity = it; prefs.opacity = it }, valueRange = 0.35f..0.95f)
            Text("垂直位置 · ${(vertical * 100).roundToInt()}%")
            Slider(vertical, { vertical = it; prefs.vertical = it }, valueRange = 0f..1f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("显示翻译", Modifier.weight(1f))
                Switch(translation, model::setDesktopLyricsTranslation)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("锁定并穿透触摸", Modifier.weight(1f))
                Switch(locked, model::setDesktopLyricsLocked)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("辉光律动", Modifier.weight(1f))
                Switch(glow, { glow = it; prefs.glow = it })
            }
            if (glow) {
                Text("辉光强度 · ${(strength * 100).roundToInt()}%")
                Slider(strength, { strength = it; prefs.glowStrength = it }, valueRange = 0.1f..1f)
            }
            Text("桌面附加偏移 · ${offset.roundToInt()} ms")
            Slider(offset, { offset = it; prefs.offset = it.roundToInt() }, valueRange = -30_000f..30_000f)
            TextButton(onClick = { offset = 0f; prefs.offset = 0 }) { Text("重置偏移") }
            Text("暂停后辉光自然衰减；关闭屏幕或减弱动态效果时停止动态绘制。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
