package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun CtSourcesPage(tv: OpenCtViewModel) {
    val state by tv.state.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(retry) {
        error = null
        try { tv.sources() } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("点播源管理", style = MaterialTheme.typography.titleLarge) }
        item { Text("连续失败 3 次会暂停搜索此源 10 分钟；测速成功后立即恢复。手动停用的来源会参与云同步。") }
        item { OutlinedButton(onClick = { tv.testSources(state.sources) }, enabled = state.sources.isNotEmpty()) { Text("检测全部来源") } }
        state.biliNotice?.let { notice -> item { CtMessage(notice) } }
        if (error != null) item { CtMessage(error!!) { retry++ } }
        items(state.sources, key = { it.value("key") }) { source ->
            val key = source.value("key")
            Card { Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Row { Text(ctSourceLabel(source.value("name")), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Switch(tv.enabled(source), { tv.toggleSource(key) }) }
                if (key == CT_BILI_SOURCE) Text("番剧目录 · 流声引擎播放", style = MaterialTheme.typography.bodySmall)
                else {
                    Text(state.sourceHealth[key] ?: if (tv.quarantined(key)) "自动隔离中" else "尚未检测", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { tv.testSources(listOf(source)) }) { Text("测速并尝试恢复") }
                }
            } }
        }
    }
}

@Composable
internal fun CtLivePage(tv: OpenCtViewModel) {
    val state by tv.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var add by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var channels by remember { mutableStateOf(emptyList<CtChannel>()) }
    var busy by remember { mutableStateOf(false) }
    var probing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(emptyMap<String, JSONObject>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var removal by remember { mutableStateOf<JSONObject?>(null) }
    val sources = remember(state.revision) { tv.store?.map("live").orEmpty() }
    val source = sources.firstOrNull { it.value("id") == selected }
    LaunchedEffect(selected, retry) {
        channels = emptyList(); group = ""; status = emptyMap(); error = null
        if (source != null) {
            busy = true
            try { channels = tv.api.playlist(source.value("url")) }
            catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message }
            finally { busy = false }
        }
    }
    val filtered = channels.filter { (group.isEmpty() || it.group == group) && (query.isBlank() || it.name.contains(query, true)) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 16.dp)) { Text("电视直播", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f)); TextButton(onClick = { add = true }) { Text("添加 M3U 源") } }
        CtChips(sources.associate { it.value("id") to ctSourceLabel(it.value("name")) }, selected) { selected = it }
        if (sources.isEmpty()) CtMessage("当前站点没有默认直播源。添加你自己的 M3U 播放列表后即可分组浏览和播放。")
        source?.let { src -> TextButton(onClick = { removal = src }, modifier = Modifier.padding(horizontal = 16.dp)) { Text("删除当前直播源") } }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { CtMessage(it) { retry++ } }
        if (channels.isNotEmpty()) {
            OutlinedTextField(query, { query = it }, label = { Text("搜索频道") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            CtChips(mapOf("" to "全部分组") + channels.map { it.group }.distinct().associateWith { it }, group) { group = it }
            TextButton(enabled = !probing && filtered.isNotEmpty(), modifier = Modifier.padding(horizontal = 16.dp), onClick = {
                val urls = filtered.take(100).map { it.url }
                scope.launch {
                    probing = true
                    try { val result = tv.api.call("/api/live/probe", body = json("urls" to JSONArray(urls)))
                        status = status + result.optJSONArray("results")?.objects().orEmpty().associateBy { it.value("url") }
                    } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message } finally { probing = false }
                }
            }) { Text(if (probing) "检测中…" else "检测当前频道（最多 100 个）") }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { it.group + "|" + it.name }) { channel -> Card(onClick = { OpenCtPlayerActivity.openLive(context, channel, state.owner) }) {
                ListItem(headlineContent = { Text(channel.name) }, supportingContent = {
                    val result = status[channel.url]
                    Text(channel.group + if (result == null) "" else if (result.optBoolean("ok")) " · ${result.optLong("ms")} ms" else " · 检测失败")
                }, leadingContent = { Icon(painterResource(R.drawable.ic_tv), null) }, trailingContent = { Icon(painterResource(R.drawable.ic_play), "播放") })
            } }
        }
    }
    if (add) AlertDialog(onDismissRequest = { add = false }, title = { Text("添加直播源") }, text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(name, { name = it }, label = { Text("名称") }, singleLine = true)
        OutlinedTextField(url, { url = it }, label = { Text("M3U / M3U8 地址") }, maxLines = 4)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    } }, confirmButton = { TextButton(enabled = url.isNotBlank(), onClick = {
        runCatching { tv.addLive(name, url) }.onSuccess { add = false; name = ""; url = ""; error = null }.onFailure { error = it.message }
    }) { Text("添加") } }, dismissButton = { TextButton(onClick = { add = false }) { Text("取消") } })
    removal?.let { src -> CtConfirm("删除直播源？", ctSourceLabel(src.value("name")), { removal = null }) {
        tv.remove("live", src.value("id")); selected = ""; removal = null
    } }
}
