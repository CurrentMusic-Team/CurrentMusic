package com.rcst20.currentmusic.engine

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
internal fun LyricShareSheet(track: Track, lines: List<LyricLine>, initial: Int, close: () -> Unit) {
    val context = LocalContext.current
    var selected by remember(track.key) { mutableStateOf(setOf(initial)) }
    var translation by remember { mutableStateOf(true) }
    var metadata by remember { mutableStateOf(true) }
    var issue by remember { mutableStateOf<String?>(null) }
    GlassSheet(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding()) {
            Text("分享歌词", style = MaterialTheme.typography.titleLarge)
            Text("选择想分享的句子（最多 20 句）", style = MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp),
                state = rememberLazyListState(initialFirstVisibleItemIndex = initial.coerceAtLeast(0))) {
                itemsIndexed(lines) { index, line ->
                    Row(Modifier.fillMaxWidth().clickable {
                        selected = if (index in selected) selected - index
                        else if (selected.size < 20) selected + index else selected
                    }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(index in selected, null)
                        Column(Modifier.weight(1f)) {
                            Text(line.text)
                            if (translation && line.translation.isNotBlank()) Text(line.translation,
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(translation, { translation = it }); Text("包含翻译")
                Checkbox(metadata, { metadata = it }); Text("歌曲信息")
            }
            issue?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(enabled = selected.isNotEmpty(), onClick = {
                val text = buildString {
                    selected.sorted().forEach { index -> lines.getOrNull(index)?.let { line ->
                        appendLine(line.text)
                        if (translation && line.translation.isNotBlank()) appendLine(line.translation)
                    } }
                    if (metadata) appendLine("\n${track.title} · ${track.artist} · ${track.provider.label}")
                    append("\n分享自 OpenCM")
                }
                runCatching {
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text)
                    }, "分享歌词"))
                }.onSuccess { close() }.onFailure { issue = "未找到可用的分享应用" }
            }, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) { Text("分享 ${selected.size} 句歌词") }
        }
    }
}
