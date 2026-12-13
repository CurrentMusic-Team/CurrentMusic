package com.rcst20.currentmusic.engine

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun QueueSheet(state: QueueState, model: EngineViewModel, sleep: (() -> Unit)? = null, close: () -> Unit) {
    var clear by remember { mutableStateOf(false) }
    GlassSheet(onDismissRequest = close) {
        val scroll = rememberLazyListState(initialFirstVisibleItemIndex = (state.index - 2).coerceAtLeast(0))
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("播放队列", style = MaterialTheme.typography.titleMedium)
                val status = buildString {
                    append("${state.beforeCount + state.tracks.size + state.afterCount} 首")
                    if (state.index in state.tracks.indices) append(" · 第 ${state.beforeCount + state.index + 1} 首")
                    if (state.afterCount > 0) append(" · 后续自动接入")
                    append(" · ${if (state.heart) "心动模式" else state.mode.label}")
                    if (state.sleepRemainingMs > 0 || state.sleepWaiting) append(" · ${state.sleepLabel}")
                }
                Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            PlayModeButton(state, model)
            if (sleep != null) IconButton(onClick = sleep, modifier = Modifier.apiHelp(ApiTopic.SLEEP)) {
                Icon(painterResource(R.drawable.ic_clock),
                    if (state.sleepRemainingMs > 0 || state.sleepWaiting) "定时关闭，${state.sleepLabel}" else "定时关闭")
            }
            IconButton(onClick = { clear = true }, enabled = state.tracks.isNotEmpty(), modifier = Modifier.apiHelp(ApiTopic.QUEUE)) {
                Icon(painterResource(R.drawable.ic_clear), "清空队列")
            }
        }
        QueueNotice(state.notice, state.noticeError)
        LazyColumn(Modifier.heightIn(max = 520.dp), state = scroll, contentPadding = PaddingValues(bottom = 16.dp)) {
            if (state.tracks.isEmpty()) item { Text("队列为空，可从搜索或歌单添加歌曲", modifier = Modifier.padding(24.dp)) }
            itemsIndexed(state.tracks, key = { _, track -> track.key }) { index, item ->
                val current = index == state.index
                var edit by remember(item.key) { mutableStateOf(false) }
                val detail = listOfNotNull(
                    item.artist.takeIf(String::isNotBlank), item.provider.label,
                    item.durationMs.takeIf { it > 0 }?.let(::playbackTime)
                ).distinct().joinToString(" · ")
                Surface(color = if (current) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    modifier = Modifier.fillMaxWidth().animateItem().semantics {
                        selected = current
                        if (current) stateDescription = "正在播放，第 ${index + 1} 首，共 ${state.tracks.size} 首"
                    }.helpClickable(ApiTopic.QUEUE, onClickLabel = if (current) "收起队列" else "播放", onClick = {
                        if (current) close() else { model.selectQueue(index); close() }
                    })) {
                    Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Cover(item.artwork, 40.dp)
                        Column(Modifier.weight(1f)) {
                            Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                fontWeight = if (current) androidx.compose.ui.text.font.FontWeight.SemiBold
                                else androidx.compose.ui.text.font.FontWeight.Normal)
                            Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        if (current) Icon(painterResource(R.drawable.ic_play), "正在播放", Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary)
                        Box {
                            IconButton(onClick = { edit = true }, modifier = Modifier.apiHelp(ApiTopic.QUEUE)) {
                                Icon(painterResource(R.drawable.ic_more), "${item.title}的队列操作")
                            }
                            DropdownMenu(expanded = edit, onDismissRequest = { edit = false }) {
                                DropdownMenuItem(text = { Text("下一首播放") }, enabled = !current, onClick = {
                                    edit = false; model.enqueueTrack(item, next = true)
                                }, modifier = Modifier.apiHelp(ApiTopic.QUEUE))
                                DropdownMenuItem(text = { Text("上移") }, enabled = index > 0, onClick = {
                                    edit = false; model.reorderQueue(index, index - 1)
                                }, modifier = Modifier.apiHelp(ApiTopic.QUEUE))
                                DropdownMenuItem(text = { Text("下移") }, enabled = index < state.tracks.lastIndex, onClick = {
                                    edit = false; model.reorderQueue(index, index + 1)
                                }, modifier = Modifier.apiHelp(ApiTopic.QUEUE))
                                DropdownMenuItem(text = { Text("移出队列") }, onClick = {
                                    edit = false; model.removeQueue(index)
                                }, modifier = Modifier.apiHelp(ApiTopic.QUEUE))
                            }
                        }
                    }
                }
            }
        }
    }
    if (clear) AlertDialog(onDismissRequest = { clear = false }, title = { Text("清空播放队列？") },
        text = { Text("将停止当前播放、取消定时关闭并清除已保存队列。") },
        confirmButton = { TextButton(onClick = { model.clearQueue(); clear = false }, modifier = Modifier.apiHelp(ApiTopic.QUEUE)) { Text("清空") } },
        dismissButton = { TextButton(onClick = { clear = false }) { Text("取消") } })
}

@Composable
private fun QueueNotice(text: String?, error: Boolean) {
    if (text.isNullOrBlank()) return
    Text(text, modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun SleepSheet(state: QueueState, model: EngineViewModel, close: () -> Unit) {
    val active = state.sleepRemainingMs > 0 || state.sleepWaiting
    val initialMinutes = if (state.sleepRemainingMs > 0)
        ((state.sleepRemainingMs + 59_999) / 60_000).toInt().coerceIn(1, 1440).toString() else "30"
    var minutes by remember { mutableStateOf(initialMinutes) }
    var finish by remember { mutableStateOf(state.sleepFinishCurrent) }
    val value = minutes.toIntOrNull()
    GlassSheet(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("定时关闭", style = MaterialTheme.typography.titleLarge)
            Text(if (active) "当前：${state.sleepLabel}" else "到时暂停播放，可选择等待当前歌曲结束。",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 30, 45, 60, 90, 120).forEach { preset ->
                    FilterChip(minutes == preset.toString(), { minutes = preset.toString() }, { Text("$preset 分钟") },
                        modifier = Modifier.apiHelp(ApiTopic.SLEEP))
                }
            }
            OutlinedTextField(minutes, { minutes = it.filter(Char::isDigit).take(4) }, label = { Text("自定义分钟数（1–1440）") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true,
                modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("到时等当前歌曲结束", modifier = Modifier.weight(1f))
                Switch(finish, { finish = it }, modifier = Modifier.apiHelp(ApiTopic.SLEEP)
                    .semantics { contentDescription = "到时等当前歌曲结束" })
            }
            Button(onClick = { model.setSleep(requireNotNull(value), finish); close() }, enabled = value != null && value in 1..1440,
                modifier = Modifier.fillMaxWidth().apiHelp(ApiTopic.SLEEP)) {
                Text(if (active) "更新定时" else "开始计时")
            }
            if (active) TextButton(onClick = { model.cancelSleep(); close() },
                modifier = Modifier.fillMaxWidth().apiHelp(ApiTopic.SLEEP)) { Text("取消当前定时") }
        }
    }
}
