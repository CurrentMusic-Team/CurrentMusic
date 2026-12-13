package com.rcst20.currentmusic.engine

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Section keys mirror the web discover page. */
internal fun discoverySections(provider: Provider): List<Pair<String, String>> = when (provider) {
    Provider.NETEASE -> listOf(
        "banner" to "精选推荐", "heart" to "心动模式", "new" to "推荐新歌", "playlists" to "推荐歌单",
        "private" to "独家放送", "charts" to "排行榜", "styles" to "曲风分类", "premium" to "精品歌单",
        "albums" to "新碟上架", "mv" to "MV 排行", "artists" to "歌手榜"
    )
    Provider.KUGOU -> listOf("new" to "推荐新歌", "playlists" to "推荐歌单", "charts" to "排行榜", "artists" to "热门歌手")
    Provider.QQ -> listOf("new" to "推荐新歌", "playlists" to "推荐歌单", "charts" to "排行榜")
    else -> emptyList()
}

@Composable
internal fun DiscoveryAnchorBar(sections: List<Pair<String, String>>, selected: String?, measure: (Int) -> Unit, jump: (String) -> Unit) {
    if (sections.size < 2) return
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(selected) {
        val index = sections.indexOfFirst { it.first == selected }
        if (index >= 0 && state.layoutInfo.visibleItemsInfo.none { it.index == index && it.offset >= 0 &&
                it.offset + it.size <= state.layoutInfo.viewportEndOffset }) {
            state.animateScrollToItem((index - 1).coerceAtLeast(0))
        }
    }
    LazyRow(
        Modifier.fillMaxWidth().onSizeChanged { measure(it.height) }.background(MaterialTheme.colorScheme.background),
        state = state,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(sections, key = { it.first }) { (key, title) ->
            FilterChip(selected == key, { jump(key) }, { Text(title, maxLines = 1) },
                modifier = Modifier.glassFinish(MaterialTheme.shapes.small).apiHelp(ApiTopic.DISCOVER))
        }
    }
}

/** Starts heart continuation from the first daily recommendation, like the web discover entry. */
@Composable
internal fun DiscoveryHeartShelf(provider: Provider, model: EngineViewModel, signedIn: Boolean) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var hint by remember(provider) { mutableStateOf("以「每日推荐」第一首为种子，播完自动续播") }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("心动模式", style = MaterialTheme.typography.titleLarge)
        if (!signedIn) {
            Text("登录流声账号并绑定网易云后可用", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            FilterChip(false, {
                if (busy) return@FilterChip
                busy = true
                hint = "正在取种子曲目…"
                scope.launch {
                    try {
                        val home = model.home(provider)
                        val seed = home.daily.firstOrNull()
                        if (seed == null) {
                            hint = "每日推荐暂时为空，可先在播放页长按顺序按钮开启"
                        } else {
                            hint = "种子：${seed.title}"
                            model.chooseFrom(seed, listOf(seed))
                            model.setHeart(true)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        hint = "开启失败：${e.message ?: "请稍后重试"}"
                    } finally {
                        busy = false
                    }
                }
            }, { Text(if (busy) "正在开启…" else "用每日推荐开启心动模式") }, enabled = !busy,
                modifier = Modifier.apiHelp(ApiTopic.HEART))
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DiscoveryShelf(
    provider: Provider, section: String, title: String, model: EngineViewModel,
    open: (CatalogEntry) -> Unit, plaza: () -> Unit = {}
) {
    var retry by remember(provider, section) { mutableIntStateOf(0) }
    val result = Load(provider to section, retry) { model.discoverSection(provider, section) }
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (section == "playlists" && provider == Provider.NETEASE)
                TextButton(onClick = plaza) { Text("歌单广场 ›") }
            result.data?.tracks?.takeIf { it.isNotEmpty() }?.let { tracks ->
                TextButton(onClick = { model.chooseFrom(tracks.first(), tracks) }) { Text("播放全部") }
            }
        }
        when {
            result.pending -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp))
            result.error != null -> Column(Modifier.padding(horizontal = 20.dp)) {
                Text(result.error!!, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { retry++ }) { Text("重新加载") }
            }
            result.data?.tracks?.isNotEmpty() == true -> {
                val tracks = result.data!!.tracks
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(tracks, key = Track::key) { track ->
                        Column(Modifier.width(148.dp).engineFocusRing(RoundedCornerShape(18.dp))
                            .clip(RoundedCornerShape(18.dp)).clickable { model.chooseFrom(track, tracks) }.padding(4.dp)) {
                            Cover(track.artwork, 140.dp)
                            Text(track.title, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                            Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            result.data?.entries?.isNotEmpty() == true -> {
                val entries = result.data!!.entries
                val displayOnly = section == "private"
                if (section == "styles") {
                    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        entries.forEach { entry ->
                            FilterChip(false, { open(entry) }, { Text(entry.name) },
                                modifier = Modifier.apiHelp(ApiTopic.DISCOVER))
                        }
                    }
                } else {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val heroWidth = (maxWidth * 0.82f).coerceIn(236.dp, 426.dp)
                        val wide = section == "banner" || section == "private" || section == "mv"
                        if (maxWidth >= 680.dp && !wide) {
                            val columns = (maxWidth / 168.dp).toInt().coerceIn(3, 6)
                            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                entries.take(12).chunked(columns).forEach { row ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        row.forEach { entry ->
                                            DiscoveryCard(entry, Modifier.weight(1f), if (displayOnly) null else open)
                                        }
                                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        } else {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(entries, key = { "${it.category}:${it.id}" }) { entry ->
                                    DiscoveryCard(entry, Modifier.width(if (wide) heroWidth else 148.dp),
                                        if (displayOnly) null else open, wide = wide)
                                }
                            }
                        }
                    }
                }
            }
            else -> Text("暂无内容", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** NetEase chart shelf with the server's chart groups; other platforms fall back to the plain chart list. */
@Composable
internal fun DiscoveryChartsShelf(provider: Provider, model: EngineViewModel, open: (CatalogEntry) -> Unit) {
    if (provider != Provider.NETEASE) {
        DiscoveryShelf(provider, "charts", "排行榜", model, open)
        return
    }
    var retry by remember { mutableIntStateOf(0) }
    val result = Load(provider to "chartTabs", retry) { model.discoverChartTabs() }
    var selected by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Text("排行榜", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp))
        when {
            result.pending -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp))
            result.error != null -> Column(Modifier.padding(horizontal = 20.dp)) {
                Text(result.error!!, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { retry++ }) { Text("重新加载") }
            }
            else -> {
                val tabs = result.data.orEmpty()
                val index = selected.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(tabs.size) { position ->
                        FilterChip(index == position, { selected = position }, { Text(tabs[position].first) },
                            modifier = Modifier.apiHelp(ApiTopic.DISCOVER))
                    }
                }
                val entries = tabs.getOrNull(index)?.second.orEmpty()
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth >= 680.dp) {
                        val columns = (maxWidth / 168.dp).toInt().coerceIn(3, 6)
                        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            entries.take(12).chunked(columns).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    row.forEach { entry -> DiscoveryCard(entry, Modifier.weight(1f), open) }
                                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    } else {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(entries.take(18), key = { "${it.category}:${it.id}" }) { entry ->
                                DiscoveryCard(entry, Modifier.width(148.dp), open)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DiscoveryCard(entry: CatalogEntry, modifier: Modifier, open: ((CatalogEntry) -> Unit)?, wide: Boolean = false) {
    val action = if (open == null) Modifier else Modifier.engineFocusRing(RoundedCornerShape(18.dp))
        .clip(RoundedCornerShape(18.dp)).clickable { open(entry) }
    Column(modifier.then(action).glassFinish(RoundedCornerShape(18.dp)).padding(4.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val size = maxWidth
            Box(Modifier.fillMaxWidth().height(if (wide) size / 2.05f else size).clip(RoundedCornerShape(16.dp))) {
                Cover(entry.artwork, size, Modifier.align(Alignment.Center))
            }
        }
        Text(entry.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, minLines = 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        if (entry.description.isNotBlank()) Text(entry.description, style = MaterialTheme.typography.bodySmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
