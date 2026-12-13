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

private const val MAX_SHARE_LINES = 20

/** Long press on a lyric line opens this sheet; the pressed line starts selected and more can be added. */
@Composable
internal fun LyricShareSheet(track: Track, lines: List<LyricLine>, initial: Int, close: () -> Unit) {
    val context = LocalContext.current
    var selected by remember(track.key, initial) { mutableStateOf(setOf(initial)) }
    var withTranslation by remember { mutableStateOf(true) }
    var withMetadata by remember { mutableStateOf(true) }
    var issue by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initial.coerceIn(0, (lines.size - 1).coerceAtLeast(0)))
    GlassSheet(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp)) {
            Text("分享歌词", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 4.dp))
            Text("已选 ${selected.size} / $MAX_SHARE_LINES 句 · 按歌词顺序分享", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 360.dp).padding(vertical = 8.dp),
                state = listState
            ) {
                itemsIndexed(lines, key = { index, line -> "$index:${line.start}" }) { index, line ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            selected = when {
                                index in selected -> selected - index
                                selected.size < MAX_SHARE_LINES -> selected + index
                                else -> selected
                            }
                        }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(index in selected, null)
                        Column(Modifier.weight(1f)) {
                            Text(line.text)
                            if (withTranslation && line.translation.isNotBlank()) Text(
                                line.translation,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(withTranslation, { withTranslation = it })
                Text("包含翻译")
                Spacer(Modifier.width(16.dp))
                Checkbox(withMetadata, { withMetadata = it })
                Text("歌曲信息")
            }
            issue?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Button(
                enabled = selected.isNotEmpty(),
                onClick = {
                    val text = buildString {
                        selected.sorted().forEach { index -> lines.getOrNull(index)?.let { line ->
                            appendLine(line.text)
                            if (withTranslation && line.translation.isNotBlank()) appendLine(line.translation)
                        } }
                        if (withMetadata) {
                            appendLine()
                            appendLine("${track.title} · ${track.artist.ifBlank { track.provider.label }} · ${track.provider.label}")
                        }
                        append("分享自 OpenCT")
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(
                            Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, text)
                            },
                            "分享歌词"
                        ))
                    }.onSuccess { close() }.onFailure { issue = "未找到可用的分享应用" }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp)
            ) { Text("分享 ${selected.size} 句歌词") }
        }
    }
}
