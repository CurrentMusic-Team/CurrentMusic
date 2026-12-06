package com.rcst20.currentmusic.engine

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CtSearchPage(tv: OpenCtViewModel, open: (CtVideo) -> Unit, sources: () -> Unit) {
    val state by tv.state.collectAsStateWithLifecycle()
    var word by rememberSaveable { mutableStateOf(state.query) }
    val prefs = LocalContext.current.getSharedPreferences("engine_style", Context.MODE_PRIVATE)
    var qualitySort by rememberSaveable { mutableStateOf(prefs.getBoolean("openct_quality_sort", false)) }
    var source by rememberSaveable { mutableStateOf("") }
    var merge by rememberSaveable { mutableStateOf(true) }
    var pickedId by rememberSaveable(state.query) { mutableStateOf<String?>(null) }
    LaunchedEffect(state.query) { word = state.query; source = ""; merge = true; pickedId = null }
    val focus = LocalFocusManager.current
    val submit = { focus.clearFocus(); source = ""; pickedId = null; tv.search(word) }
    val results = remember(state.videos, state.query, source, merge, qualitySort) {
        ctSearchGroups(state.videos, state.query, source, merge, qualitySort)
    }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(word, { word = it }, label = { Text("搜索影视") }, modifier = Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page), singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { submit() }),
            trailingIcon = { IconButton(onClick = submit, enabled = word.isNotBlank()) { Icon(painterResource(R.drawable.ic_search), "搜索") } })
        Row(Modifier.padding(horizontal = CtDimens.Page).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(merge, { merge = !merge; pickedId = null }, { Text("合并同名") })
            FilterChip(!qualitySort, { qualitySort = false; prefs.edit().putBoolean("openct_quality_sort", false).apply() }, { Text("综合排序") })
            FilterChip(qualitySort, { qualitySort = true; prefs.edit().putBoolean("openct_quality_sort", true).apply() }, { Text("画质降序") })
            AssistChip(onClick = sources, label = { Text("源管理") })
        }
        if (!state.searched) {
            CtBody {
                Text("搜索历史", style = MaterialTheme.typography.titleLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tv.store?.list("searchHistory").orEmpty().forEach { q -> SuggestionChip(onClick = { word = q; tv.search(q) }, label = { Text(q) }) }
                }
                TextButton(onClick = tv::clearSearchHistory) { Text("清空搜索历史") }
            }
        } else {
            if (state.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(Modifier.padding(horizontal = CtDimens.Page).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(source.isEmpty(), { source = ""; pickedId = null }, { Text("全部来源") })
                state.videos.distinctBy { it.source }.forEach { v ->
                    FilterChip(source == v.source, { source = v.source; pickedId = null }, { Text(ctSourceLabel(v.sourceName)) })
                }
            }
            Text("${results.size} 部影片 · ${state.videos.size} 条片源${if (state.searching) " · 搜索中" else ""}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = CtDimens.Page, vertical = 4.dp))
            state.message?.let { CtMessage(it) { tv.search(state.query) } }
            if (state.failures.isNotEmpty()) Text("${state.failures.size} 个来源未成功返回，可在源管理检测。",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = CtDimens.Page))
            if (!state.searching && results.isEmpty() && state.message == null) CtMessage("没有找到影片，请更换关键词或启用其它来源。")
            BoxWithConstraints(Modifier.weight(1f)) {
                LazyVerticalGrid(GridCells.Fixed(ctPosterColumns(maxWidth)), contentPadding = PaddingValues(CtDimens.Page),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    items(results, key = { it.id }) { group ->
                        CtPosterCard(group.video, {
                            if (group.sources.size == 1) open(group.video) else pickedId = group.id
                        }, Modifier.fillMaxWidth(), showSource = false, sourceCount = group.sourceCount, showQualities = true)
                    }
                }
            }
        }
    }
    results.firstOrNull { it.id == pickedId }?.let { group ->
        CtSearchSourceSheet(group, onSelect = { pickedId = null; open(it) }, onDismiss = { pickedId = null })
    }
}

@Composable
private fun CtSearchSourceSheet(group: CtSearchGroup, onSelect: (CtVideo) -> Unit, onDismiss: () -> Unit) {
    GlassSheet(onDismissRequest = onDismiss) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp), contentPadding = PaddingValues(CtDimens.Page),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text(group.video.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text("选择播放来源 · ${group.sourceCount} 个来源", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(group.sources, key = { it.key }) { video ->
                Card(onClick = { onSelect(video) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(ctSourceLabel(video.sourceName), style = MaterialTheme.typography.titleMedium)
                        CtMediaBadges(video.videoQuality, video.audioQuality)
                        CtRatingBadge(video)
                        if (video.meta.isNotBlank()) Text(video.meta, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
