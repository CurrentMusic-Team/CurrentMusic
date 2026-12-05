package com.rcst20.currentmusic.engine

import android.content.Context
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

@Composable
internal fun LyricPage(track: Track, position: Long, model: EngineViewModel) {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("engine_lyrics", Context.MODE_PRIVATE) }
    var offset by remember(track.key) { mutableIntStateOf(preferences.getInt("offset.${track.key}", 0).coerceIn(-30_000, 30_000)) }
    var query by remember(track.key) { mutableStateOf(preferences.getString("match.${track.key}", "").orEmpty()) }
    var options by remember { mutableStateOf(false) }
    var retry by remember(track.key) { mutableIntStateOf(0) }
    var follow by remember(track.key) { mutableStateOf(true) }
    val fields = query.split('\n', limit = 2)
    val result = Load(track.key to query, retry) { model.lyrics(track, fields[0], fields.getOrElse(1) { "" }) }
    val document = result.data
    val lines = document?.lines.orEmpty()
    val time = (position + offset).coerceAtLeast(0)
    val current = lines.indexOfLast { it.start <= time }
    val scroll = rememberLazyListState()
    LaunchedEffect(current, lines, follow) {
        if (follow && current >= 0 && !scroll.isScrollInProgress) scroll.animateScrollToItem((current - 2).coerceAtLeast(0))
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(document?.sourceLabel() ?: "正在读取歌词", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            if (!follow && current >= 0) TextButton(onClick = { follow = true }, modifier = Modifier.apiHelp(ApiTopic.LYRICS)) { Text("回到当前") }
            IconButton(onClick = { options = true }, modifier = Modifier.apiHelp(if (track.provider == Provider.BILIBILI) ApiTopic.BILIBILI_LYRICS else ApiTopic.LYRICS)) {
                Icon(painterResource(R.drawable.ic_settings), "歌词偏移与匹配")
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().pointerInput(track.key) {
            awaitEachGesture { awaitFirstDown(requireUnconsumed = false); follow = false; waitForUpOrCancellation() }
        }, state = scroll, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 26.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)) {
            itemsIndexed(lines, key = { index, line -> "$index:${line.start}" }) { index, line ->
                val active = index == current
                val dim = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (active) 0.5f else 0.65f)
                val bright = MaterialTheme.colorScheme.primary
                Column(Modifier.fillMaxWidth().helpClickable(ApiTopic.LYRICS) {
                    if (model.now.value.track?.key == track.key) { model.seek((line.start - offset).coerceAtLeast(0)); follow = true }
                }.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val text = buildAnnotatedString {
                        if (active && line.words.isNotEmpty()) line.words.forEach { word ->
                            val progress = ((time - word.start).toFloat() / (word.end - word.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                            withStyle(SpanStyle(color = lerp(dim, bright, progress))) { append(word.text) }
                        } else withStyle(SpanStyle(color = if (active) bright else dim)) { append(line.text) }
                    }
                    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                    if (line.translation.isNotBlank()) Text(line.translation, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (line.romanization.isNotBlank()) Text(line.romanization, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (lines.isEmpty()) item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (result.pending) CircularProgressIndicator(Modifier.size(24.dp))
                    else {
                        Text(result.error ?: document?.notice?.takeIf(String::isNotBlank)
                            ?: if (document?.instrumental == true) "这是一首纯音乐" else "暂未取得可用歌词",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { retry++ }, modifier = Modifier.apiHelp(ApiTopic.LYRICS)) { ActionLabel(R.drawable.ic_refresh, "重新读取") }
                        if (track.provider == Provider.BILIBILI) TextButton(onClick = { options = true }, modifier = Modifier.apiHelp(ApiTopic.BILIBILI_LYRICS)) {
                            ActionLabel(R.drawable.ic_search, "修正歌名与歌手")
                        }
                    }
                }
            }
        }
    }
    if (options) {
        var title by remember(track.key, query) { mutableStateOf(fields[0].ifBlank { track.title }) }
        var artist by remember(track.key, query) { mutableStateOf(fields.getOrElse(1) { "" }) }
        AlertDialog(onDismissRequest = { options = false }, title = { Text("歌词设置") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${if (offset >= 0) "歌词提前" else "歌词延后"} ${kotlin.math.abs(offset)} ms")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { offset = (offset - 500).coerceAtLeast(-30_000); preferences.edit().putInt("offset.${track.key}", offset).apply() },
                        modifier = Modifier.apiHelp(ApiTopic.LYRICS)) { Text("−500 ms") }
                    TextButton(onClick = { offset = 0; preferences.edit().remove("offset.${track.key}").apply() }, modifier = Modifier.apiHelp(ApiTopic.LYRICS)) { Text("重置") }
                    TextButton(onClick = { offset = (offset + 500).coerceAtMost(30_000); preferences.edit().putInt("offset.${track.key}", offset).apply() },
                        modifier = Modifier.apiHelp(ApiTopic.LYRICS)) { Text("+500 ms") }
                }
                if (track.provider == Provider.BILIBILI) {
                    Text("匹配仅用于歌词，不改变当前音源。请核对现场、翻唱等录音版本。", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(title, { title = it.replace('\n', ' ').take(200) }, label = { Text("匹配歌名") }, singleLine = true)
                    OutlinedTextField(artist, { artist = it.replace('\n', ' ').take(100) }, label = { Text("歌手（非上传者）") }, singleLine = true)
                    TextButton(onClick = {
                        query = title.trim() + "\n" + artist.trim()
                        preferences.edit().putString("match.${track.key}", query).apply(); retry++; options = false
                    }, enabled = title.isNotBlank(), modifier = Modifier.apiHelp(ApiTopic.BILIBILI_LYRICS)) { ActionLabel(R.drawable.ic_search, "重新匹配") }
                    TextButton(onClick = { query = ""; preferences.edit().remove("match.${track.key}").apply(); retry++; options = false },
                        modifier = Modifier.apiHelp(ApiTopic.BILIBILI_LYRICS)) { Text("恢复自动匹配") }
                }
                Text("估算逐字轴会明确标注，不作为官方逐字时间。", style = MaterialTheme.typography.bodySmall)
            }
        }, confirmButton = { TextButton(onClick = { options = false }, modifier = Modifier.apiHelp(ApiTopic.LYRICS)) { Text("完成") } })
    }
}
