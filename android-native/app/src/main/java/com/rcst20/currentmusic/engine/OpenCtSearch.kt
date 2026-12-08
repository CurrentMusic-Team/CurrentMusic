package com.rcst20.currentmusic.engine

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CtSearchPage(tv: OpenCtViewModel, open: (CtVideo) -> Unit, sources: () -> Unit,
    subject: CtVideo? = null, clearSubject: () -> Unit = {}) {
    val state by tv.state.collectAsStateWithLifecycle()
    var word by rememberSaveable { mutableStateOf(state.query) }
    val prefs = LocalContext.current.getSharedPreferences("engine_style", Context.MODE_PRIVATE)
    var sort by rememberSaveable { mutableStateOf(prefs.getString("openct_search_sort", null)
        ?.takeIf { it in listOf("combined", "quality", "latency") }
        ?: if (prefs.getBoolean("openct_quality_sort", false)) "quality" else "combined") }
    var source by rememberSaveable { mutableStateOf("") }
    var merge by rememberSaveable { mutableStateOf(true) }
    var pickedId by rememberSaveable(state.query) { mutableStateOf<String?>(null) }
    var clearHistory by remember { mutableStateOf(false) }
    var hot by remember { mutableStateOf(emptyList<String>()) }
    var candidates by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    val history = remember(state.revision) { tv.store?.list("searchHistory").orEmpty() }
    val focus = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    // External searches (including same-route navigation) update the controlled field.
    LaunchedEffect(state.query) { word = state.query; source = ""; merge = true; pickedId = null }
    LaunchedEffect(Unit) {
        prefs.edit().putString("openct_search_sort", sort).apply()
        try {
            hot = tv.api.call("/api/hot-list", mapOf("id" to "douban_movie_weekly"))
                .optJSONArray("items")?.objects().orEmpty().map { it.value("title") }
                .filter(String::isNotBlank).distinct().take(10)
        } catch (e: CancellationException) { throw e } catch (_: Exception) { /* Optional discovery data. */ }
    }
    LaunchedEffect(word, history, hot) {
        candidates = emptyList()
        if (word.isNotBlank()) {
            delay(250)
            val query = word.trim()
            candidates = (history.map { it to "历史" } + hot.map { it to "豆瓣热榜" })
                .filter { it.first.contains(query, ignoreCase = true) }.distinctBy { it.first }.take(10)
        }
    }
    val submit: (String) -> Unit = { query ->
        clearSubject()
        word = query; source = ""; pickedId = null; candidates = emptyList()
        if (query.isNotBlank()) focus.clearFocus()
        tv.search(query)
    }
    val rawResults = remember(state.videos, state.query, source, merge, sort, state.searching, state.timings, state.revision, subject) {
        ctSearchGroups(state.videos.map { tv.restoreSubject(it, subject) }, state.query, source, merge, sort, stableOrder = state.searching, timings = state.timings)
    }
    // Append new groups during streaming; response arrivals never reshuffle existing cards.
    val streamingOrder = remember(state.query, source, merge) { linkedMapOf<String, Int>() }
    val results = if (state.searching) {
        rawResults.forEach { if (it.id !in streamingOrder) streamingOrder[it.id] = streamingOrder.size }
        rawResults.sortedBy { streamingOrder[it.id] }
    } else rawResults
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(word, { value ->
            clearSubject(); word = value
            if (value.isBlank()) { tv.resetSearch(); source = ""; pickedId = null }
        }, label = { Text("搜索影视") }, modifier = Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page).focusRequester(focusRequester),
            singleLine = true, shape = RoundedCornerShape(18.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { submit(word) }),
            trailingIcon = { Row {
                if (word.isNotEmpty()) IconButton(onClick = {
                    clearSubject(); word = ""; tv.resetSearch(); source = ""; pickedId = null; focusRequester.requestFocus()
                }) { Icon(painterResource(R.drawable.ic_clear), "清空搜索") }
                IconButton(onClick = { submit(word) }) { Icon(painterResource(R.drawable.ic_search), "搜索") }
            } })
        CtFilterRow {
            CtFilterPill("合并同名", merge) { merge = !merge; pickedId = null }
            CtChoiceMenu("排序", linkedMapOf("combined" to "综合排序", "quality" to "画质降序", "latency" to "延时优先"), sort) {
                sort = it; prefs.edit().putString("openct_search_sort", it).putBoolean("openct_quality_sort", it == "quality").apply()
            }
            if (state.searched) CtChoiceMenu("播放来源", mapOf("" to "全部来源") + state.sources.associate {
                it.value("key") to ctSourceLabel(it.value("name"))
            }, source) { source = it; pickedId = null }
            IconButton(onClick = sources) { Icon(painterResource(R.drawable.ic_settings), "管理播放来源") }
        }
        if (word.isBlank()) {
            CtBody {
                CtSectionHeader("最近搜索") {
                    if (history.isNotEmpty()) TextButton(onClick = { clearHistory = true }) { Text("清空") }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    history.forEach { q -> Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        CtFilterPill(q) { submit(q) }
                        IconButton(onClick = { tv.removeSearchHistory(q) }) { Icon(painterResource(R.drawable.ic_clear), "删除搜索记录 $q", Modifier.size(16.dp)) }
                    } }
                }
                if (history.isEmpty()) CtMessage("还没有搜索记录，输入片名开始搜索。")
                if (hot.isNotEmpty()) {
                    CtSectionHeader("豆瓣热榜") {}
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        hot.forEachIndexed { index, title -> CtFilterPill("${index + 1}. $title") { submit(title) } }
                    }
                }
            }
        } else {
            if (candidates.isNotEmpty()) Column(Modifier.heightIn(max = 180.dp)) {
                Text("搜索候选", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = CtDimens.Page))
                CtFilterRow {
                    candidates.forEach { (title, origin) -> CtFilterPill("$title · $origin") { submit(title) } }
                }
            }
            if (state.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (state.searched) {
                Row(Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("${results.size} 部影片 · ${results.sumOf { it.sources.size }} 条片源${if (state.searching) " · 搜索中" else ""}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f).padding(vertical = 8.dp))
                    if (state.searching) TextButton(onClick = tv::cancelSearch) { Text("暂停") }
                }
                state.searchMessage?.let { CtMessage(it) { tv.search(state.query) } }
                if (state.failures.isNotEmpty()) Row(Modifier.padding(horizontal = CtDimens.Page), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("${state.failures.size} 个来源未返回", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = tv::restoreSearchSources, enabled = !state.searching) { Text("恢复并重试") }
                }
                if (!state.searching && results.isEmpty() && state.searchMessage == null) CtMessage("没有找到影片，请更换关键词或启用其它来源。")
                BoxWithConstraints(Modifier.weight(1f)) {
                    LazyVerticalGrid(GridCells.Fixed(ctPosterColumns(maxWidth)), contentPadding = PaddingValues(CtDimens.Page),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        items(results, key = { it.id }) { group ->
                            CtPosterCard(group.displayVideo, {
                                if (group.sources.size == 1) open(group.withDoubanSubject(group.video)) else pickedId = group.id
                            }, Modifier.fillMaxWidth(), showSource = false, sourceCount = group.sourceCount,
                                showQualities = group.video.source != CT_BILI_SOURCE)
                        }
                    }
                }
            }
        }
    }
    if (clearHistory) CtConfirm("清空搜索历史？", "删除最近搜索记录，并在连接云同步后同步删除。", { clearHistory = false }) {
        tv.clearSearchHistory(); clearHistory = false
    }
    results.firstOrNull { it.id == pickedId }?.let { group ->
        CtSearchSourceSheet(group, onSelect = { pickedId = null; open(it) }, onDismiss = { pickedId = null }, quarantined = tv::quarantined)
    }
}

@Composable
internal fun CtSearchSourceSheet(group: CtSearchGroup, onSelect: (CtVideo) -> Unit, onDismiss: () -> Unit,
    quarantined: (String) -> Boolean = { false }) {
    GlassSheet(onDismissRequest = onDismiss) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp), contentPadding = PaddingValues(CtDimens.Page),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text(group.video.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text("选择播放来源 · ${group.sourceCount} 个来源", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(group.sources.map(group::withDoubanSubject), key = { it.key }) { video ->
                Card(onClick = { onSelect(video) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(ctSourceLabel(video.sourceName), style = MaterialTheme.typography.titleMedium)
                        if (video.source == CT_BILI_SOURCE) Text("在线目录 · 打开 B 站", style = MaterialTheme.typography.bodySmall)
                        else { CtMediaBadges(video.videoQuality, video.audioQuality); CtRatingBadge(video) }
                        val timing = group.timings[video.source]
                        Text(when {
                            quarantined(video.source) -> "隔离中"
                            timing != null && !timing.ok -> "失败"
                            timing != null && timing.firstMs > 0 -> "约 ${timing.firstMs} ms"
                            else -> "延时未知"
                        }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (video.meta.isNotBlank()) Text(video.meta, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
