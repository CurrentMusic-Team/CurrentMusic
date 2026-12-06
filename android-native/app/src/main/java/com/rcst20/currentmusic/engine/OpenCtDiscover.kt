package com.rcst20.currentmusic.engine

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

internal val ctHotLists = linkedMapOf("douban_movie_weekly" to "电影周榜", "douban_tv_chinese" to "国产剧周榜",
    "douban_tv_global" to "海外剧周榜", "douban_show_chinese" to "国内综艺", "douban_show_global" to "海外综艺", "baidu_teleplay" to "百度热播剧")

@Composable
internal fun CtChartPreview(tv: OpenCtViewModel, search: (String) -> Unit) {
    var data by remember { mutableStateOf<List<JSONObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(retry) {
        error = null
        try { data = tv.api.call("/api/hot-list", mapOf("id" to "douban_movie_weekly")).optJSONArray("items")?.objects().orEmpty().take(6) }
        catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message }
    }
    error?.let { CtMessage(it) { retry++ } }
    if (data == null && error == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    data?.chunked(2)?.forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pair.forEach { item -> Box(Modifier.weight(1f)) { CtPoster(ctChart(item), { search(item.value("title")) }) } }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
internal fun CtDiscoverPage(tv: OpenCtViewModel, search: (String) -> Unit, user: (String) -> Unit) {
    var section by rememberSaveable { mutableStateOf("热榜") }
    var chart by rememberSaveable { mutableStateOf(ctHotLists.keys.first()) }
    var type by rememberSaveable { mutableStateOf("movie") }
    var tag by rememberSaveable { mutableStateOf("热门") }
    var day by rememberSaveable { mutableIntStateOf((java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7) }
    var userQuery by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf("active") }
    var retry by remember { mutableIntStateOf(0) }
    var page by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf(emptyList<JSONObject>()) }
    var total by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val dataKey = "$section|$chart|$type|$tag|$day|$submitted|$sort"
    LaunchedEffect(dataKey, retry) {
        rows = emptyList(); page = 0; more = true
    }
    LaunchedEffect(dataKey, page, retry) {
        busy = true; error = null
        try {
            val data = when (section) {
                "豆瓣" -> tv.api.call("/api/douban", mapOf("type" to type, "tag" to tag, "pageStart" to (page * 20).toString(), "pageSize" to "20"))
                "番剧" -> tv.api.call("/api/bangumi/calendar")
                "用户" -> tv.api.call("/users/square", mapOf("query" to submitted, "sort" to sort, "offset" to (page * 30).toString(), "limit" to "30"))
                else -> tv.api.call("/api/hot-list", mapOf("id" to chart))
            }
            val loaded = when (section) {
                "番剧" -> data.optJSONArray("days")?.optJSONObject(day)?.optJSONArray("items")?.objects().orEmpty()
                "用户" -> data.optJSONArray("users")?.objects().orEmpty()
                else -> data.optJSONArray("items")?.objects().orEmpty()
            }
            rows = if (page == 0) loaded else rows + loaded
            total = data.optInt("total")
            more = when (section) { "豆瓣" -> loaded.size >= 20; "用户" -> rows.size < total; else -> false }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message ?: "加载失败" }
        finally { busy = false }
    }
    Column(Modifier.fillMaxSize()) {
        CtChips(listOf("热榜", "豆瓣", "番剧", "用户").associateWith { it }, section) { section = it }
        when (section) {
            "热榜" -> CtChips(ctHotLists, chart) { chart = it }
            "豆瓣" -> {
                CtChips(linkedMapOf("movie" to "电影", "tv" to "剧集", "show" to "综艺"), type) { type = it }
                CtChips(listOf("热门", "最新", "经典", "豆瓣高分", "冷门佳片", "华语", "欧美", "韩国", "日本", "动作", "喜剧", "爱情", "科幻", "悬疑").associateWith { it }, tag) { tag = it }
            }
            "番剧" -> CtChips(listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日").mapIndexed { i, s -> i.toString() to s }.toMap(), day.toString()) { day = it.toInt() }
            "用户" -> {
                OutlinedTextField(userQuery, { userQuery = it }, label = { Text("搜索昵称与简介") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), trailingIcon = { TextButton(onClick = { submitted = userQuery }) { Text("搜索") } })
                CtChips(linkedMapOf("active" to "最近活跃", "favorites" to "收藏最多", "watch" to "看过最多", "name" to "昵称"), sort) { sort = it }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { CtMessage(it) { retry++ } }
        if (!busy && error == null && rows.isEmpty()) CtMessage("暂无内容")
        if (section == "用户") {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(rows.distinctBy { it.value("sub") }, key = { it.value("sub") }) { u ->
                    Card(onClick = { user(u.value("sub")) }) { Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CtAvatar(u, 52)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(u.value("nickname").ifBlank { u.value("username") }.ifBlank { "Current 用户" }, style = MaterialTheme.typography.titleMedium)
                            if (u.value("title").isNotBlank()) Text(u.value("title"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            if (u.value("bio").isNotBlank()) Text(u.value("bio"), maxLines = 2, style = MaterialTheme.typography.bodySmall)
                            val stats = u.optJSONObject("stats") ?: JSONObject()
                            Text("收藏 ${stats.optInt("favorites")} · 看过 ${stats.optInt("watch")} · ${u.value("ipRegion")}", style = MaterialTheme.typography.bodySmall)
                        }
                    } }
                }
                if (more && error == null) item { TextButton(onClick = { page++ }, enabled = !busy) { Text("加载更多（${rows.size}/$total）") } }
            }
        } else LazyVerticalGrid(GridCells.Adaptive(140.dp), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(rows.distinctBy { it.value("id") + it.value("title") }) { item -> CtPoster(ctChart(item), { search(item.value("title")) }) }
            if (more && error == null) item(span = { GridItemSpan(maxLineSpan) }) { TextButton(onClick = { page++ }, enabled = !busy) { Text("加载更多") } }
            item(span = { GridItemSpan(maxLineSpan) }) { TextButton(onClick = { retry++ }, enabled = !busy) { Text("刷新") } }
        }
    }
}

@Composable
internal fun CtChips(options: Map<String, String>, value: String, change: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (id, label) -> FilterChip(value == id, { if (id != value) change(id) }, { Text(label) }) }
    }
}

@Composable
internal fun CtUserPage(sub: String, tv: OpenCtViewModel, open: (CtVideo) -> Unit) {
    var data by remember(sub) { mutableStateOf<JSONObject?>(null) }
    var error by remember(sub) { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(sub, retry) {
        error = null
        try { data = tv.api.call("/users/${UriSegment(sub)}/profile") }
        catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (error != null) item { CtMessage(error!!) { retry++ } }
        if (data == null && error == null) item { CircularProgressIndicator() }
        data?.let { d ->
            val user = d.optJSONObject("user") ?: JSONObject()
            val stats = d.optJSONObject("stats") ?: JSONObject()
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CtAvatar(user, 80)
                    Text(user.value("nickname").ifBlank { "Current 用户" }, style = MaterialTheme.typography.headlineMedium)
                    if (user.value("title").isNotBlank()) Text(user.value("title"), color = MaterialTheme.colorScheme.primary)
                    Text(user.value("bio")); Text(user.value("ipRegion"))
                    Text("${stats.optInt("favorites")} 部收藏 · ${stats.optInt("watch")} 部看过 · 累计进度 ${ctTime(stats.optLong("watchSeconds"))}")
                }
            }
            if (!d.optBoolean("public", true)) item { CtMessage("该用户没有公开观影资产。") }
            else {
                item { Text("最近收藏", style = MaterialTheme.typography.titleLarge) }
                items(d.optJSONArray("favorites")?.objects().orEmpty()) { row -> val v = CtVideo.parse(row); CtVideoRow(v, click = { open(v) }) }
                item { Text("最近观看", style = MaterialTheme.typography.titleLarge) }
                items(d.optJSONArray("recent")?.objects().orEmpty()) { row -> val v = CtVideo.parse(row); CtVideoRow(v, row, { open(v) }) }
            }
        }
    }
}

@Composable
private fun CtAvatar(user: JSONObject, size: Int) {
    val avatar = user.value("avatar").let { if (it.matches(Regex("[0-9]+(?:-[0-9a-f]+)?\\.(jpg|png|webp)"))) EngineApi.ROOT.toString() + "/avatar/" + it else it }
    Box(Modifier.size(size.dp), contentAlignment = Alignment.Center) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            AsyncImage(OpenCtApi.image(avatar), user.value("nickname"), Modifier.size(size.dp).clip(CircleShape), contentScale = ContentScale.Crop)
        }
    }
}
private fun ctChart(o: JSONObject) = CtVideo("", o.value("id"), o.value("title"), o.value("cover"),
    meta = listOf(o.value("rating").takeIf { it.isNotBlank() }?.let { "评分 $it" }.orEmpty(), if (o.optBoolean("isTv")) "剧集" else "").filter(String::isNotBlank).joinToString(" · "))
private fun UriSegment(sub: String): String { require(sub.matches(Regex("[A-Za-z0-9_-]{1,128}"))); return sub }
