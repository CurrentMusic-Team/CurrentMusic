package com.rcst20.currentmusic.engine

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

internal val ctHotLists = linkedMapOf(
    "douban_movie_weekly" to "电影周榜", "douban_tv_chinese" to "国产剧周榜",
    "douban_tv_global" to "海外剧周榜", "douban_show_chinese" to "国内综艺",
    "douban_show_global" to "海外综艺", "baidu_teleplay" to "百度热播剧"
)

private val ctDiscoverSections = listOf("热榜", "豆瓣", "番剧", "用户")
private val ctDoubanTypes = linkedMapOf("movie" to "电影", "tv" to "剧集", "show" to "综艺")
private val ctDoubanTags = listOf(
    "热门", "最新", "经典", "豆瓣高分", "冷门佳片", "华语", "欧美", "韩国", "日本",
    "动作", "喜剧", "爱情", "科幻", "悬疑"
).associateWith { it }
private val ctWeekdays = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
    .mapIndexed { index, label -> index.toString() to label }.toMap()
private val ctBangumiFilters: Map<String, String> = linkedMapOf("all" to "全部", "today" to "今日").apply {
    ctWeekdays.forEach { (id, label) -> put("day:$id", label) }
    put("top", "高分")
}
private val ctUserSorts = linkedMapOf(
    "active" to "最近活跃", "favorites" to "收藏最多",
    "watch" to "看过最多", "name" to "昵称"
)

@Composable
internal fun CtChartPreview(tv: OpenCtViewModel, open: (CtVideo) -> Unit) {
    var data by remember { mutableStateOf<List<JSONObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(retry) {
        error = null
        try {
            data = tv.api.call("/api/hot-list", mapOf("id" to "douban_movie_weekly"))
                .optJSONArray("items")?.objects().orEmpty().take(10)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message }
    }
    error?.let {
        Box(Modifier.padding(horizontal = CtDimens.Page)) { CtMessage(it, error = true) { retry++ } }
    }
    if (data == null && error == null) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap),
            contentPadding = PaddingValues(horizontal = CtDimens.Page)
        ) {
            items(4) { CtPosterSkeleton(Modifier.width(CtDimens.PosterWidth)) }
        }
    }
    data?.let { rows ->
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap),
            contentPadding = PaddingValues(horizontal = CtDimens.Page)
        ) {
            itemsIndexed(rows, key = { _, it -> it.value("id") + it.value("title") }) { index, item ->
                val video = ctChartItem(item, "豆瓣")
                CtPosterCard(
                    video, { open(video) },
                    Modifier.width(CtDimens.PosterWidth), showSource = false, rank = index + 1
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CtDiscoverPage(tv: OpenCtViewModel, open: (CtVideo) -> Unit, user: (String) -> Unit) {
    var section by rememberSaveable { mutableStateOf("热榜") }
    var chart by rememberSaveable { mutableStateOf(ctHotLists.keys.first()) }
    var type by rememberSaveable { mutableStateOf("movie") }
    var tag by rememberSaveable { mutableStateOf("热门") }
    var bangumi by rememberSaveable { mutableStateOf("today") }
    var userQuery by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf("active") }
    val focus = LocalFocusManager.current
    val dataKey = "$section|$chart|$type|$tag|$bangumi|$submitted|$sort"
    val shell = LocalShellPadding.current
    Column(Modifier.fillMaxSize().padding(top = shell.calculateTopPadding())) {
        CtTabs(ctDiscoverSections, section) { section = it }
        when (section) {
            "热榜" -> CtChipStrip(ctHotLists, chart, change = { chart = it })
            "豆瓣" -> CtChipStrip(ctDoubanTypes, type, change = { type = it }, trailing = {
                CtChoiceMenu("选择标签", ctDoubanTags, tag) { tag = it }
            })
            "番剧" -> CtChipStrip(ctBangumiFilters, bangumi, change = { bangumi = it })
            "用户" -> {
                CtSearchBar(
                    value = userQuery,
                    onValueChange = { userQuery = it },
                    placeholder = "搜索昵称与简介",
                    onSubmit = { focus.clearFocus(); submitted = userQuery },
                    onClear = { userQuery = ""; submitted = "" },
                    modifier = Modifier.padding(horizontal = CtDimens.Page, vertical = 4.dp)
                )
                CtChipStrip(ctUserSorts, sort, change = { sort = it })
            }
        }
        val reduced = LocalReducedMotion.current
        Box(Modifier.fillMaxWidth().weight(1f)) {
            AnimatedContent(
                targetState = dataKey,
                transitionSpec = {
                    val prevSection = initialState.substringBefore('|')
                    val nextSection = targetState.substringBefore('|')
                    if (prevSection != nextSection) {
                        val delta = ctDiscoverSections.indexOf(nextSection) - ctDiscoverSections.indexOf(prevSection)
                        EngineMotion.tabTransition(direction = delta, reduced = reduced)
                    } else {
                        EngineMotion.overlayEnter(reduced) togetherWith EngineMotion.overlayExit(reduced)
                    }
                },
                label = "ct-discover-section"
            ) { keyTarget ->
                val activeSection = keyTarget.substringBefore('|')
                key(keyTarget) {
                    if (activeSection == "用户") CtDiscoverUsers(tv, submitted, sort, user)
                    else CtDiscoverResults(tv, activeSection, chart, type, tag, bangumi, open)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CtDiscoverResults(
    tv: OpenCtViewModel, section: String, chart: String, type: String, tag: String, bangumi: String,
    open: (CtVideo) -> Unit
) {
    var page by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf(emptyList<JSONObject>()) }
    var busy by remember { mutableStateOf(true) }
    var more by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    fun reload(isRefresh: Boolean = false) {
        if (isRefresh) refreshing = true
        page = 0; rows = emptyList(); more = true; error = null; attempt++
    }
    LaunchedEffect(page, attempt, bangumi) {
        busy = true; error = null
        try {
            val data = when (section) {
                "豆瓣" -> tv.api.call(
                    "/api/douban", mapOf(
                        "type" to type, "tag" to tag,
                        "pageStart" to (page * 20).toString(), "pageSize" to "20"
                    )
                )
                "番剧" -> tv.api.call("/api/bangumi/calendar")
                else -> tv.api.call("/api/hot-list", mapOf("id" to chart))
            }
            val loaded = when (section) {
                "番剧" -> ctBangumiRows(data, bangumi)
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
        } finally { busy = false; refreshing = false }
    }
    val nearEnd by remember {
        derivedStateOf {
            val total = gridState.layoutInfo.totalItemsCount
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && last >= total - 6
        }
    }
    LaunchedEffect(nearEnd, more, busy, error) {
        if (nearEnd && more && !busy && error == null && rows.isNotEmpty()) {
            page++
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = ctPosterColumns(maxWidth)
        val cells = GridCells.Fixed(columns)
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { reload(isRefresh = true) },
            modifier = Modifier.fillMaxSize()
        ) {
            Column(Modifier.fillMaxSize()) {
                if (busy && rows.isNotEmpty() && !refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let {
                    Box(Modifier.padding(horizontal = CtDimens.Page, vertical = 8.dp)) { CtMessage(it, error = true) { reload() } }
                }
                when {
                    rows.isEmpty() && busy -> LazyVerticalGrid(
                        cells,
                        contentPadding = PaddingValues(
                            start = CtDimens.Page, end = CtDimens.Page,
                            top = 14.dp, bottom = LocalShellPadding.current.calculateBottomPadding() + 20.dp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        items(columns * 2) { CtPosterSkeleton(Modifier.fillMaxWidth()) }
                    }
                    rows.isEmpty() && error == null -> Box(Modifier.padding(horizontal = CtDimens.Page, vertical = 14.dp)) {
                        CtEmptyState(R.drawable.ic_explore, "暂无内容", "当前分区暂无可展示影片，可尝试刷新或切换其他分类。", actionLabel = "刷新") { reload() }
                    }
                    else -> LazyVerticalGrid(
                        cells,
                        state = gridState,
                        contentPadding = PaddingValues(
                            start = CtDimens.Page, end = CtDimens.Page,
                            top = 14.dp, bottom = LocalShellPadding.current.calculateBottomPadding() + 20.dp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        itemsIndexed(
                            rows.distinctBy { it.value("id") + it.value("title") },
                            key = { _, item -> item.value("id") + item.value("title") }
                        ) { position, item ->
                            val video = ctChartItem(item, if (section == "豆瓣" || section == "热榜" && chart.startsWith("douban_")) "豆瓣" else "评分")
                            CtPosterCard(
                                video, { open(video) }, Modifier.fillMaxWidth(),
                                showSource = false, rank = when {
                                    section == "热榜" -> position + 1
                                    section == "番剧" && bangumi == "top" -> position + 1
                                    else -> null
                                }
                            )
                        }
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Row(
                                Modifier.fillMaxWidth().padding(top = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                            ) {
                                if (more && error == null) {
                                    FilledTonalButton(
                                        onClick = { page++ }, enabled = !busy,
                                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)
                                    ) { Text(if (busy) "加载中…" else "加载更多") }
                                }
                                OutlinedButton(
                                    onClick = { reload() }, enabled = !busy,
                                    shape = RoundedCornerShape(14.dp)
                                ) { Text("刷新") }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Calendar rows grouped by Bangumi weekday (1=Monday … 7=Sunday), plus all/today/top views. */
private fun ctBangumiRows(data: JSONObject, filter: String): List<JSONObject> {
    val days = data.optJSONArray("days")?.objects().orEmpty()
    if (filter == "all" || filter == "top") {
        val rows = days.flatMap { day -> day.optJSONArray("items")?.objects().orEmpty() }
            .distinctBy { it.value("id") }
        return if (filter == "top") rows
            .filter { ctRatingValue(it.value("rating")).toDoubleOrNull() != null }
            .sortedByDescending { ctRatingValue(it.value("rating")).toDoubleOrNull() ?: 0.0 }
            .take(30)
        else rows
    }
    val weekday = if (filter == "today") {
        ((java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7) + 1
    } else (filter.removePrefix("day:").toIntOrNull() ?: 0) + 1
    return days.firstOrNull { it.optInt("weekday") == weekday }
        ?.optJSONArray("items")?.objects().orEmpty()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CtDiscoverUsers(tv: OpenCtViewModel, submitted: String, sort: String, user: (String) -> Unit) {
    var page by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf(emptyList<JSONObject>()) }
    var total by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    var more by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    fun reload(isRefresh: Boolean = false) {
        if (isRefresh) refreshing = true
        page = 0; rows = emptyList(); total = 0; more = true; error = null; attempt++
    }
    LaunchedEffect(page, attempt) {
        busy = true; error = null
        try {
            val data = tv.api.call(
                "/users/square", mapOf(
                    "query" to submitted, "sort" to sort,
                    "offset" to (page * 30).toString(), "limit" to "30"
                )
            )
            val loaded = data.optJSONArray("users")?.objects().orEmpty()
            rows = if (page == 0) loaded else rows + loaded
            total = data.optInt("total")
            more = rows.size < total
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "加载失败"; if (page > 0) more = false }
        finally { busy = false; refreshing = false }
    }
    val nearEnd by remember {
        derivedStateOf {
            val count = listState.layoutInfo.totalItemsCount
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            count > 0 && last >= count - 6
        }
    }
    LaunchedEffect(nearEnd, more, busy, error) {
        if (nearEnd && more && !busy && error == null && rows.isNotEmpty()) {
            page++
        }
    }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { reload(isRefresh = true) },
        modifier = Modifier.fillMaxSize()
    ) {
        Column(Modifier.fillMaxSize()) {
            if (busy && !refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let {
                Box(Modifier.padding(horizontal = CtDimens.Page, vertical = 8.dp)) { CtMessage(it, error = true) { reload() } }
            }
            if (!busy && rows.isEmpty() && error == null) {
                Box(Modifier.padding(horizontal = CtDimens.Page, vertical = 14.dp)) {
                    CtEmptyState(R.drawable.ic_user, "暂无公开用户", "试试更换关键词，或切换排序浏览活跃观影主页。")
                }
            }
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    start = CtDimens.Page, end = CtDimens.Page,
                    top = 12.dp, bottom = LocalShellPadding.current.calculateBottomPadding() + 20.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
            items(rows.distinctBy { it.value("sub") }, key = { it.value("sub") }) { u ->
                CtSurfaceCard(onClick = { user(u.value("sub")) }) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CtAvatar(u, 52)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    u.value("nickname").ifBlank { u.value("username") }.ifBlank { "Current 用户" },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (u.value("title").isNotBlank()) {
                                    Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                                        Text(
                                            u.value("title"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            if (u.value("bio").isNotBlank()) {
                                Text(
                                    u.value("bio"), maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            val stats = u.optJSONObject("stats") ?: JSONObject()
                            val meta = listOfNotNull(
                                "收藏 ${stats.optInt("favorites")}",
                                "看过 ${stats.optInt("watch")}",
                                u.value("ipRegion").takeIf(String::isNotBlank)
                            ).joinToString(" · ")
                            Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (more && error == null) item {
                FilledTonalButton(
                    onClick = { page++ }, enabled = !busy,
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
                ) { Text(if (busy) "加载中…" else "加载更多（${rows.size}/$total）") }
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
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = shellContentPadding(horizontal = CtDimens.Page, extraTop = 10.dp, extraBottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (error != null) item { CtMessage(error!!, error = true) { retry++ } }
        if (data == null && error == null) item {
            Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        data?.let { d ->
            val user = d.optJSONObject("user") ?: JSONObject()
            val stats = d.optJSONObject("stats") ?: JSONObject()
            val bio = user.value("bio")
            val region = user.value("ipRegion")
            item(key = "user-card") {
                CtSurfaceCard(shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            CtAvatar(user, 72)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(user.value("nickname").ifBlank { "Current 用户" }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                                if (user.value("title").isNotBlank()) {
                                    Text(user.value("title"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                }
                                if (region.isNotBlank()) {
                                    Text(region, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        if (bio.isNotBlank()) {
                            Text(bio, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(stats.optInt("favorites").toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("收藏", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Box(Modifier.width(1.dp).height(24.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f)))
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(stats.optInt("watch").toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("看过", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Box(Modifier.width(1.dp).height(24.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f)))
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(ctTime(stats.optLong("watchSeconds")), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("累计进度", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            if (!d.optBoolean("public", true)) item {
                CtEmptyState(R.drawable.ic_shield, "未公开观影资产", "该用户将收藏与观看记录设为私密。")
            } else {
                val favs = d.optJSONArray("favorites")?.objects().orEmpty()
                val recents = d.optJSONArray("recent")?.objects().orEmpty()
                if (favs.isNotEmpty()) {
                    item { CtSectionHeader("最近收藏") }
                    items(favs) { row -> val v = CtVideo.parse(row); CtVideoRow(v, click = { open(v) }) }
                }
                if (recents.isNotEmpty()) {
                    item { CtSectionHeader("最近观看") }
                    items(recents) { row -> val v = CtVideo.parse(row); CtVideoRow(v, row, { open(v) }) }
                }
                if (favs.isEmpty() && recents.isEmpty()) item {
                    CtEmptyState(R.drawable.ic_tv, "暂无公开记录", "该用户还没有公开展示的收藏或观看记录。")
                }
            }
        }
    }
}

internal fun ctChartItem(o: JSONObject, ratingSource: String) = CtVideo(
    "", o.value("id"), o.value("title"), o.value("cover"),
    meta = if (o.optBoolean("isTv")) "剧集" else "", rating = ctRatingValue(o.value("rating")), ratingSource = ratingSource,
    subjectId = if (ratingSource == "豆瓣") o.value("id") else "",
    subjectSite = if (ratingSource == "豆瓣") "douban" else "catalog", year = o.value("year")
)

private fun UriSegment(sub: String): String { require(sub.matches(Regex("[A-Za-z0-9_-]{1,128}"))); return sub }
