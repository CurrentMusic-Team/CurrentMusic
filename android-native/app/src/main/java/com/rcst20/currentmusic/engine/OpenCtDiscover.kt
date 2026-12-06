package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

internal val ctHotLists = linkedMapOf("douban_movie_weekly" to "电影周榜", "douban_tv_chinese" to "国产剧周榜",
    "douban_tv_global" to "海外剧周榜", "douban_show_chinese" to "国内综艺", "douban_show_global" to "海外综艺", "baidu_teleplay" to "百度热播剧")

private val ctDiscoverSections = listOf("热榜", "豆瓣", "番剧", "用户")
private val ctDoubanTypes = linkedMapOf("movie" to "电影", "tv" to "剧集", "show" to "综艺")
private val ctDoubanTags = listOf("热门", "最新", "经典", "豆瓣高分", "冷门佳片", "华语", "欧美", "韩国", "日本",
    "动作", "喜剧", "爱情", "科幻", "悬疑").associateWith { it }
private val ctWeekdays = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
    .mapIndexed { index, label -> index.toString() to label }.toMap()
private val ctUserSorts = linkedMapOf("active" to "最近活跃", "favorites" to "收藏最多",
    "watch" to "看过最多", "name" to "昵称")

@Composable
internal fun CtChartPreview(tv: OpenCtViewModel, search: (String) -> Unit) {
    var data by remember { mutableStateOf<List<JSONObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(retry) {
        error = null
        try { data = tv.api.call("/api/hot-list", mapOf("id" to "douban_movie_weekly")).optJSONArray("items")?.objects().orEmpty().take(10) }
        catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message }
    }
    error?.let { CtMessage(it, error = true) { retry++ } }
    if (data == null && error == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    data?.let { rows ->
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(end = 16.dp)) {
            items(rows, key = { it.value("id") + it.value("title") }) { item ->
                CtPosterCard(ctChart(item, "豆瓣"), { search(item.value("title")) },
                    Modifier.width(CtDimens.PosterWidth), showSource = false)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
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
    var tagOpen by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val dataKey = "$section|$chart|$type|$tag|$day|$submitted|$sort"
    Column(Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = ctDiscoverSections.indexOf(section).coerceAtLeast(0),
            containerColor = Color.Transparent) {
            ctDiscoverSections.forEach { label ->
                Tab(selected = section == label, onClick = { section = label }, text = { Text(label) })
            }
        }
        when (section) {
            "热榜" -> Row(Modifier.padding(horizontal = CtDimens.Page, vertical = 4.dp)) { CtCatalogChoice(ctHotLists, chart) { chart = it } }
            "豆瓣" -> CtChipStrip(ctDoubanTypes, type, change = { type = it }, trailing = {
                Box {
                    AssistChip(onClick = { tagOpen = true }, label = { Text("标签 · $tag") })
                    DropdownMenu(expanded = tagOpen, onDismissRequest = { tagOpen = false }) {
                        ctDoubanTags.forEach { (id, label) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = { tag = id; tagOpen = false })
                        }
                    }
                }
            })
            "番剧" -> CtChipStrip(ctWeekdays, day.toString(), change = { day = it.toInt() })
            "用户" -> {
                OutlinedTextField(userQuery, { userQuery = it }, label = { Text("搜索昵称与简介") },
                    singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); submitted = userQuery }),
                    trailingIcon = {
                        IconButton(onClick = { focus.clearFocus(); submitted = userQuery }) {
                            Icon(painterResource(R.drawable.ic_search), "搜索用户")
                        }
                    })
                CtChipStrip(ctUserSorts, sort, change = { sort = it })
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            key(dataKey) {
                if (section == "用户") CtDiscoverUsers(tv, submitted, sort, user)
                else CtDiscoverResults(tv, section, chart, type, tag, day, search)
            }
        }
    }
}

@Composable
private fun CtDiscoverResults(
    tv: OpenCtViewModel, section: String, chart: String, type: String, tag: String, day: Int,
    search: (String) -> Unit
) {
    var page by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf(emptyList<JSONObject>()) }
    var busy by remember { mutableStateOf(true) }
    var more by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    fun reload() { page = 0; rows = emptyList(); more = true; error = null; attempt++ }
    LaunchedEffect(page, attempt) {
        busy = true; error = null
        try {
            val data = when (section) {
                "豆瓣" -> tv.api.call("/api/douban", mapOf("type" to type, "tag" to tag,
                    "pageStart" to (page * 20).toString(), "pageSize" to "20"))
                "番剧" -> tv.api.call("/api/bangumi/calendar")
                else -> tv.api.call("/api/hot-list", mapOf("id" to chart))
            }
            val loaded = when (section) {
                "番剧" -> data.optJSONArray("days")?.optJSONObject(day)?.optJSONArray("items")?.objects().orEmpty()
                else -> data.optJSONArray("items")?.objects().orEmpty()
            }
            rows = if (page == 0) loaded else rows + loaded
            more = when (section) {
                "豆瓣" -> loaded.size >= 20
                "番剧" -> false
                else -> false
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            error = e.message ?: "加载失败"
            if (page > 0) more = false
        } finally { busy = false }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cells = GridCells.Fixed(ctPosterColumns(maxWidth))
        Column(Modifier.fillMaxSize()) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { CtMessage(it, error = true) { reload() } }
            }
            when {
                rows.isEmpty() && busy -> LazyVerticalGrid(cells,
                    contentPadding = PaddingValues(horizontal = CtDimens.Page, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    items(6) { CtPosterSkeleton(Modifier.fillMaxWidth()) }
                }
                rows.isEmpty() && error == null -> Box(Modifier.padding(16.dp)) { CtMessage("暂无内容") }
                else -> LazyVerticalGrid(cells,
                    contentPadding = PaddingValues(horizontal = CtDimens.Page, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    itemsIndexed(rows.distinctBy { it.value("id") + it.value("title") },
                        key = { _, item -> item.value("id") + item.value("title") }) { position, item ->
                        CtPosterCard(ctChart(item, if (section == "豆瓣" || section == "热榜" && chart.startsWith("douban_")) "豆瓣" else "评分"), { search(item.value("title")) }, Modifier.fillMaxWidth(),
                            showSource = false, rank = if (section == "热榜") position + 1 else null)
                    }
                    if (more && error == null) item(span = { GridItemSpan(maxLineSpan) }) {
                        FilledTonalButton(onClick = { page++ }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                            Text("加载更多")
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        TextButton(onClick = { reload() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                            Text("刷新")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CtDiscoverUsers(tv: OpenCtViewModel, submitted: String, sort: String, user: (String) -> Unit) {
    var page by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf(emptyList<JSONObject>()) }
    var total by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    var more by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    fun reload() { page = 0; rows = emptyList(); total = 0; more = true; error = null; attempt++ }
    LaunchedEffect(page, attempt) {
        busy = true; error = null
        try {
            val data = tv.api.call("/users/square", mapOf("query" to submitted, "sort" to sort,
                "offset" to (page * 30).toString(), "limit" to "30"))
            val loaded = data.optJSONArray("users")?.objects().orEmpty()
            rows = if (page == 0) loaded else rows + loaded
            total = data.optInt("total")
            more = rows.size < total
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "加载失败"; if (page > 0) more = false }
        finally { busy = false }
    }
    Column(Modifier.fillMaxSize()) {
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { CtMessage(it, error = true) { reload() } }
        }
        if (!busy && rows.isEmpty() && error == null) {
            Box(Modifier.padding(16.dp)) { CtMessage("暂无用户") }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(rows.distinctBy { it.value("sub") }, key = { it.value("sub") }) { u ->
                Surface(onClick = { user(u.value("sub")) }, shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CtAvatar(u, 52)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(u.value("nickname").ifBlank { u.value("username") }.ifBlank { "Current 用户" },
                                style = MaterialTheme.typography.titleMedium)
                            if (u.value("title").isNotBlank()) Text(u.value("title"),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            if (u.value("bio").isNotBlank()) Text(u.value("bio"), maxLines = 2,
                                style = MaterialTheme.typography.bodySmall)
                            val stats = u.optJSONObject("stats") ?: JSONObject()
                            Text("收藏 ${stats.optInt("favorites")} · 看过 ${stats.optInt("watch")} · ${u.value("ipRegion")}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (more && error == null) item {
                FilledTonalButton(onClick = { page++ }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text("加载更多（${rows.size}/$total）")
                }
            }
        }
    }
}

@Composable
internal fun CtChips(options: Map<String, String>, value: String, change: (String) -> Unit) {
    CtChipStrip(options, value, change = change)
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
        if (error != null) item { CtMessage(error!!, error = true) { retry++ } }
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
                item { CtSectionHeader("最近收藏") }
                items(d.optJSONArray("favorites")?.objects().orEmpty()) { row -> val v = CtVideo.parse(row); CtVideoRow(v, click = { open(v) }) }
                item { CtSectionHeader("最近观看") }
                items(d.optJSONArray("recent")?.objects().orEmpty()) { row -> val v = CtVideo.parse(row); CtVideoRow(v, row, { open(v) }) }
            }
        }
    }
}

private fun ctChart(o: JSONObject, ratingSource: String) = CtVideo("", o.value("id"), o.value("title"), o.value("cover"),
    meta = if (o.optBoolean("isTv")) "剧集" else "", rating = ctRatingValue(o.value("rating")), ratingSource = ratingSource)
private fun UriSegment(sub: String): String { require(sub.matches(Regex("[A-Za-z0-9_-]{1,128}"))); return sub }

@Composable
private fun CtCatalogChoice(options: Map<String, String>, value: String, change: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        FilledTonalButton(onClick = { expanded = true }, shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
            Text(options[value].orEmpty(), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(8.dp))
            Icon(painterResource(R.drawable.ic_triangle_down), "选择榜单", Modifier.size(12.dp))
        }
        DropdownMenu(expanded, { expanded = false }) {
            options.forEach { (key, title) -> DropdownMenuItem(text = { Text(title) },
                trailingIcon = { if (value == key) Text("✓") }, onClick = { expanded = false; change(key) }) }
        }
    }
}
