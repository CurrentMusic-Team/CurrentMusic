package com.rcst20.currentmusic.engine

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun Cover(url: String, size: Dp, modifier: Modifier = Modifier, shape: Shape? = null,
    fallback: String = "", onFailure: (() -> Unit)? = null) {
    val primary = remember(url) { artworkUrl(url) }
    var failed by remember(primary) { mutableStateOf(false) }
    val parsed = if (failed || primary.isBlank()) remember(fallback) { artworkUrl(fallback) } else primary
    val clipShape = shape ?: RoundedCornerShape(if (size > 180.dp) 22.dp else if (size > 80.dp) 16.dp else 12.dp)
    Box(modifier.size(size).clip(clipShape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_music), null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        if (parsed.isNotBlank()) {
            AsyncImage(model = parsed, contentDescription = null, modifier = Modifier.fillMaxSize(),
                onError = { if (!failed && parsed == primary) { failed = true; onFailure?.invoke() } },
                contentScale = ContentScale.Crop)
        }
    }
}

internal data class Loaded<T>(val data: T? = null, val pending: Boolean = true, val error: String? = null)

@Composable
internal fun <T> Load(key: Any?, retry: Int, fetch: suspend () -> T): Loaded<T> =
    androidx.compose.runtime.key(key, retry) {
        produceState(Loaded<T>()) {
            value = try { Loaded(fetch(), pending = false) }
            catch (error: CancellationException) { throw error }
            catch (error: ApiError) { Loaded(pending = false, error = error.message ?: "读取失败") }
        }.value
    }

internal val Provider.iconRes: Int
    get() = when (this) {
        Provider.NETEASE -> R.drawable.ic_source_netease
        Provider.KUGOU -> R.drawable.ic_source_kugou
        Provider.QQ -> R.drawable.ic_source_qq
        Provider.BILIBILI -> R.drawable.ic_source_bilibili
        Provider.YTMUSIC -> R.drawable.ic_source_ytmusic
    }

internal val Provider.accentColor: Color
    get() = when (this) {
        Provider.NETEASE -> Color(0xFFE60026)
        Provider.KUGOU -> Color(0xFF1E88E5)
        Provider.QQ -> Color(0xFF1DB954)
        Provider.BILIBILI -> Color(0xFFFB7299)
        Provider.YTMUSIC -> Color(0xFFFF2442)
    }

internal val Provider.capabilityTag: String
    get() = when (this) {
        Provider.NETEASE -> "每日推荐 · 榜单 · 最高母带"
        Provider.KUGOU -> "新歌推荐 · 榜单 · 逐字歌词"
        Provider.QQ -> "新歌热榜 · 个人会话 · 无损"
        Provider.BILIBILI -> "BV 号直达 · 杜比音源 · LDDC 歌词"
        Provider.YTMUSIC -> "全球曲库 · 链接直达"
    }

/** Unified global source switcher on CM Home showing active source info + downward triangle dropdown menu. */
@Composable
internal fun GlobalSourceSwitcher(
    provider: Provider,
    change: (Provider) -> Unit,
    options: List<Provider> = Provider.entries
) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    val reduced = LocalReducedMotion.current
    var expanded by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = EngineMotion.microSpring(reduced),
        label = "source-chevron"
    )
    val interaction = remember { MutableInteractionSource() }
    val cardShape = RoundedCornerShape(20.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .engineFocusRing(cardShape)
                .enginePressScale(interaction, 0.985f)
                .glassCard(cardShape)
                .border(
                    width = 1.dp,
                    color = provider.accentColor.copy(alpha = if (dark) 0.34f else 0.22f),
                    shape = cardShape
                )
                .semantics {
                    contentDescription = "全局音源：${provider.label}，${provider.capabilityTag}，点击展开切换"
                }
                .clickable(
                    interactionSource = interaction,
                    indication = LocalIndication.current,
                    role = Role.DropdownList,
                    onClickLabel = "展开全局音源切换列表",
                    onClick = { expanded = true }
                )
                .apiHelp(ApiTopic.platform(provider))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(provider.accentColor.copy(alpha = if (dark) 0.22f else 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(provider.iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(21.dp),
                    tint = if (dark) Color.White else provider.accentColor
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = provider.label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        maxLines = 1
                    )
                    Surface(
                        shape = CircleShape,
                        color = provider.accentColor.copy(alpha = if (dark) 0.24f else 0.12f)
                    ) {
                        Text(
                            text = "全局音源",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (dark) Color.White.copy(alpha = 0.92f) else provider.accentColor,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = provider.capabilityTag,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_triangle_down),
                    contentDescription = null,
                    modifier = Modifier
                        .size(13.dp)
                        .rotate(rotation),
                    tint = colors.onSurfaceVariant
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(18.dp),
            containerColor = colors.surfaceContainerHigh
        ) {
            options.forEach { item ->
                val active = item == provider
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(item.accentColor.copy(alpha = if (dark) 0.22f else 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(item.iconRes),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = if (dark && active) Color.White else item.accentColor
                                )
                            }
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) item.accentColor else colors.onSurface,
                                    maxLines = 1
                                )
                                Text(
                                    text = item.capabilityTag,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    trailingIcon = {
                        if (active) {
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(item.accentColor)
                            )
                        }
                    },
                    onClick = {
                        expanded = false
                        if (!active) change(item)
                    },
                    modifier = Modifier.apiHelp(ApiTopic.platform(item))
                )
            }
        }
    }
}

@Composable
internal fun PlatformTabs(provider: Provider, change: (Provider) -> Unit, options: List<Provider> = Provider.entries) {
    GlobalSourceSwitcher(provider, change, options)
}

/** Compact read-only indicator showing the active global source and letting users jump back to Home to switch. */
@Composable
internal fun PlatformLocation(provider: Provider, home: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = home,
        interactionSource = interaction,
        shape = CircleShape,
        color = provider.accentColor.copy(alpha = if (dark) 0.16f else 0.09f),
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .engineFocusRing(CircleShape)
            .enginePressScale(interaction, 0.97f)
            .apiHelp(ApiTopic.platform(provider))
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                painterResource(provider.iconRes),
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = if (dark) Color.White else provider.accentColor
            )
            Text(
                provider.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 1
            )
            Text(
                "· 首页切换",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1
            )
            Icon(
                painterResource(R.drawable.ic_chevron),
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = colors.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun DiscoverPage(provider: Provider, model: EngineViewModel, search: (String) -> Unit,
    open: (CatalogEntry) -> Unit, home: () -> Unit) {
    var retry by remember(provider) { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    var plaza by androidx.compose.runtime.saveable.rememberSaveable(provider) { mutableStateOf(false) }
    if (plaza) {
        androidx.activity.compose.BackHandler { plaza = false }
        PlaylistDirectory(model, open) { plaza = false }
        return
    }
    val data = Load(provider, retry) { model.discover(provider) }
    val account by model.account.collectAsStateWithLifecycle()
    val sections = remember(provider) { discoverySections(provider) }
    val scope = rememberCoroutineScope()
    val shell = LocalShellPadding.current
    var anchorHeight by remember { mutableIntStateOf(0) }
    val selected by remember(listState, sections) { derivedStateOf {
        val info = listState.layoutInfo
        val active = info.visibleItemsInfo.firstOrNull { it.index >= 2 && it.offset + it.size > anchorHeight + 1 }
        sections.getOrNull((active?.index ?: 2) - 2)?.first
    } }
    Column(Modifier.fillMaxSize()) {
        PlatformLocation(provider, home)
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = shell.calculateBottomPadding() + 20.dp)) {
            stickyHeader(key = "anchor") {
                DiscoveryAnchorBar(sections, selected, { anchorHeight = it }) { key ->
                    val index = sections.indexOfFirst { it.first == key }
                    if (index >= 0) scope.launch { listState.animateScrollToItem(index + 2, -anchorHeight) }
                }
            }
            item(key = "keywords") {
                Column {
                    if (data.pending || data.error != null) LoadNotice(data.pending, data.error) { retry++ }
                    val content = data.data
                    if (content != null && content.keywords.isNotEmpty()) {
                        SectionTitle("热门搜索")
                        FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            content.keywords.take(14).forEach { word ->
                                FilterChip(false, { search(word) }, { Text(word, maxLines = 1, overflow = TextOverflow.Ellipsis) }, modifier = Modifier.apiHelp(ApiTopic.platform(provider)))
                            }
                        }
                    }
                }
            }
            items(sections, key = { it.first }) { (section, title) ->
                when (section) {
                    "heart" -> DiscoveryHeartShelf(provider, model, account.user != null)
                    "charts" -> DiscoveryChartsShelf(provider, model, open)
                    else -> DiscoveryShelf(provider, section, title, model, open, { plaza = true })
                }
            }
            item(key = "search") {
                if (data.data?.keywords.isNullOrEmpty() && data.data?.charts.isNullOrEmpty()) {
                    TextButton(onClick = { search("") }, modifier = Modifier.padding(horizontal = 16.dp).apiHelp(ApiTopic.platform(provider))) {
                        Text("搜索${provider.label}")
                    }
                }
            }
        }
    }
}

@Composable
internal fun SearchCategories(provider: Provider, category: Category, change: (Category) -> Unit) {
    if (provider == Provider.BILIBILI) return
    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp)) {
        items(Category.entries) { entry ->
            FilterChip(category == entry, { change(entry) }, { Text(entry.label) }, modifier = Modifier.apiHelp(ApiTopic.platform(provider)))
        }
    }
}

@Composable
internal fun CatalogSearchResults(query: String, provider: Provider, category: Category, request: Int,
    model: EngineViewModel, open: (CatalogEntry) -> Unit) {
    if (query.isBlank()) return
    var pageLimit by remember(query, provider, category, request) { mutableIntStateOf(1) }
    var retry by remember { mutableIntStateOf(0) }
    val result = Load(listOf(query, provider, category, request, pageLimit), retry) {
        loadPages(pageLimit) { model.find(provider, category, query, it) }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalShellPadding.current.calculateBottomPadding() + 20.dp)) {
        if (result.pending || result.error != null) item { LoadNotice(result.pending, result.error) { retry++ } }
        result.data?.let { page ->
            items(page.items) { CatalogRow(it, open) }
            if (page.items.isEmpty()) item { LoadNotice(false, "没有找到${category.label}") }
            if (page.next != null) item { MoreButton { pageLimit++ } }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CatalogDetailPage(entry: CatalogEntry, model: EngineViewModel, actions: (Track) -> Unit,
    login: () -> Unit = {}) {
    if (entry.provider == Provider.NETEASE && entry.category == Category.PLAYLIST) {
        if (entry.id.startsWith("mv:")) {
            VideoDetail(entry, model)
            return
        }
        if (Provider.NETEASE.idPattern.matches(entry.id)) {
            PublicPlaylistPage(entry, model, actions, login)
            return
        }
    }
    var pageLimit by remember(entry) { mutableIntStateOf(1) }
    var retry by remember { mutableIntStateOf(0) }
    val result = Load(entry to pageLimit, retry) { loadPages(pageLimit) { model.detail(entry, it) } }
    val now by model.now.collectAsStateWithLifecycle()
    val account by model.account.collectAsStateWithLifecycle()
    var filter by remember(entry) { mutableStateOf("") }
    var order by remember(entry) { mutableStateOf(PlaylistViewOrder.ORIGINAL) }
    var comments by remember(entry) { mutableStateOf(false) }
    val alternate = remember(entry, result.data) {
        if (entry.category == Category.PLAYLIST) result.data?.items.orEmpty().firstArtwork(entry.artwork) else ""
    }
    val visibleRows = remember(result.data?.items, filter, order) {
        presentPlaylist(result.data?.items.orEmpty(), filter, order)
    }
    val preparation = rememberLibraryMutation()
    val playAll = {
        preparation.run {
            val all = mutableListOf<Track>()
            val seen = mutableSetOf<Int>()
            var offset: Int? = 0
            while (offset != null) {
                val current = offset
                if (!seen.add(current) || all.size >= 10000) throw ApiError(502, "playlist_limit", null, "歌单分页异常或曲目过多")
                val response = model.detail(entry, current)
                all.addAll(response.items)
                offset = response.next
            }
            val complete = presentPlaylist(all.distinctBy { it.key }, "", order)
            if (complete.isNotEmpty()) model.chooseFrom(complete.first(), complete)
            if (complete.isEmpty()) "暂无可播放曲目" else null
        }
    }
    val commentable = entry.provider == Provider.NETEASE && entry.category == Category.PLAYLIST &&
        Provider.NETEASE.idPattern.matches(entry.id)
    val shell = LocalShellPadding.current
    val reduced = LocalReducedMotion.current
    if (comments && commentable) {
        MusicCommentsSheet(entry.name, 2, entry.id, model, account, login) { comments = false }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wideSplit = maxWidth >= 680.dp
        if (wideSplit) {
            val leftWidth = minOf(maxWidth * 0.40f, 360.dp)
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .width(leftWidth)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(top = shell.calculateTopPadding() + 6.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CoverHeader(entry.name, entry.description.ifBlank { entry.provider.label }, entry.artwork, fallback = alternate)
                    result.data?.let { page ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("已加载 ${page.items.size} 首", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            if (commentable) TextButton(onClick = { comments = true }) { Text("评论") }
                            if (page.items.isNotEmpty()) {
                                Button(onClick = playAll, enabled = !preparation.busy, shape = CircleShape) {
                                    Text("播放全部")
                                }
                            }
                        }
                    }
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        PlaylistViewControls(filter, { filter = it }, order, { order = it },
                            result.data?.items?.size ?: 0, result.data?.next == null && !result.pending)
                    }
                    LibraryMutationMessage(preparation) { retry++ }
                }
                LazyColumn(
                    Modifier.weight(1f).fillMaxHeight(),
                    contentPadding = PaddingValues(top = shell.calculateTopPadding() + 6.dp, bottom = shell.calculateBottomPadding() + 24.dp)
                ) {
                    if (result.pending || result.error != null) item { LoadNotice(result.pending, result.error) { retry++ } }
                    result.data?.let { page ->
                        itemsIndexed(visibleRows, key = { _, track -> track.key }) { index, track ->
                            PlaylistSongRow(track, index + 1, now.track?.key == track.key,
                                { model.chooseFrom(track, visibleRows) }, actions)
                        }
                        if (page.items.isEmpty()) item { LoadNotice(false, "暂时没有可播放的曲目") }
                        if (page.next != null) item { MoreButton { pageLimit++ } }
                    }
                }
            }
        } else {
            val listState = rememberLazyListState()
            val headerScrollPx by remember(listState) {
                derivedStateOf {
                    if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else 600f
                }
            }
            val barStuck by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex >= 1 } }
            val stickyTopPad by animateDpAsState(
                targetValue = if (barStuck) shell.calculateTopPadding() else 0.dp,
                animationSpec = EngineMotion.decelTween(EngineMotion.DurationTab, reduced),
                label = "catalog-sticky-top"
            )
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = shellContentPadding(extraTop = 4.dp, extraBottom = 24.dp)
            ) {
                item(key = "header") {
                    Box(Modifier.clipToBounds().graphicsLayer {
                        if (!reduced) {
                            translationY = headerScrollPx * 0.22f
                            alpha = (1f - headerScrollPx / 520f).coerceIn(0.4f, 1f)
                        }
                    }) {
                        CoverHeader(entry.name, entry.description.ifBlank { entry.provider.label }, entry.artwork, fallback = alternate)
                    }
                }
                val items = result.data?.items.orEmpty()
                if (items.isNotEmpty()) {
                    stickyHeader(key = "play-all") {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.background.copy(alpha = if (barStuck) 0.95f else 0f))
                                .padding(top = stickyTopPad, start = 16.dp, end = 16.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("已加载 ${items.size} 首曲目", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            if (commentable) TextButton(onClick = { comments = true }) { Text("评论") }
                            TextButton(onClick = playAll, enabled = !preparation.busy) { Text("播放全部") }
                        }
                    }
                }
                item(key = "controls") {
                    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp)) {
                        PlaylistViewControls(filter, { filter = it }, order, { order = it },
                            items.size, result.data?.next == null && !result.pending)
                        LibraryMutationMessage(preparation) { retry++ }
                    }
                }
                if (result.pending || result.error != null) item { LoadNotice(result.pending, result.error) { retry++ } }
                result.data?.let { page ->
                    itemsIndexed(visibleRows, key = { _, track -> track.key }) { index, track ->
                        PlaylistSongRow(track, index + 1, now.track?.key == track.key,
                            { model.chooseFrom(track, visibleRows) }, actions)
                    }
                    if (page.items.isEmpty()) item { LoadNotice(false, "暂时没有可播放的曲目") }
                    if (page.next != null) item { MoreButton { pageLimit++ } }
                }
            }
        }
    }
}

@Composable
internal fun DevicesPage(user: User?, model: EngineViewModel) {
    if (user == null) return
    val account by model.account.collectAsStateWithLifecycle()
    val client = remember(user.id, account.revision) { model.accountClient() }
    AccountDevices(client)
}

@Composable
internal fun CoverHeader(
    title: String, description: String, url: String,
    topic: ApiTopic = LocalApiTopic.current, fallback: String = "", open: (() -> Unit)? = null
) {
    GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), artwork = url) {
        val action = if (open != null) Modifier.helpClickable(topic, onClick = open) else Modifier
        Row(Modifier.fillMaxWidth().then(action).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Cover(url, 104.dp, fallback = fallback)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (open != null && description.isNotBlank()) {
                    Text(description, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                }
                Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (open == null && description.isNotBlank()) Text(description,
                    style = MaterialTheme.typography.bodySmall, maxLines = 4,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, overflow = TextOverflow.Ellipsis)
            }
            if (open != null) Icon(painterResource(R.drawable.ic_chevron), null)
        }
    }
}

@Composable
internal fun SectionTitle(title: String) {
    val icon = when (title) {
        "最近播放" -> R.drawable.ic_clock
        "排行榜" -> R.drawable.ic_chart
        "推荐歌单", "更多推荐歌单" -> R.drawable.ic_library
        "每日推荐", "新歌推荐", "猜你喜欢" -> R.drawable.ic_music
        "热门搜索" -> R.drawable.ic_search
        "播放" -> R.drawable.ic_play
        "开发者" -> R.drawable.ic_book
        "外观" -> R.drawable.ic_settings
        "账户与安全" -> R.drawable.ic_shield
        "应用" -> R.drawable.ic_download
        else -> null
    }
    Row(Modifier.padding(start = 16.dp, top = 16.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (icon != null) Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
internal fun CatalogShelf(rows: List<CatalogEntry>, open: (CatalogEntry) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(rows.take(18)) { entry ->
            val interaction = remember { MutableInteractionSource() }
            Surface(
                onClick = { open(entry) },
                interactionSource = interaction,
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .width(156.dp)
                    .engineFocusRing(MaterialTheme.shapes.large)
                    .enginePressScale(interaction, 0.975f)
                    .apiHelp(ApiTopic.platform(entry.provider))
            ) {
                Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Cover(entry.artwork, 140.dp)
                    Text(entry.name, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 4.dp))
                }
            }
        }
    }
}

@Composable
private fun CatalogRow(entry: CatalogEntry, open: (CatalogEntry) -> Unit) {
    ListItem(headlineContent = { Text(entry.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { Cover(entry.artwork, 48.dp) },
        supportingContent = { Text(entry.category.label) },
        trailingContent = { Icon(painterResource(R.drawable.ic_chevron), null, tint = MaterialTheme.colorScheme.outline) },
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 3.dp).glassCard()
            .helpClickable(ApiTopic.platform(entry.provider)) { open(entry) })
}

@Composable
internal fun TrackRow(track: Track, play: () -> Unit, actions: ((Track) -> Unit)? = null) {
    ListItem(headlineContent = { Text(track.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        supportingContent = { if (track.artist.isNotBlank()) Text(track.artist, maxLines = 1) },
        leadingContent = { Cover(track.artwork, 48.dp) },
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp).glassCard().helpClickable(ApiTopic.PLAYBACK, onClick = play),
        trailingContent = {
            Row {
                IconButton(onClick = play, modifier = Modifier.apiHelp(ApiTopic.PLAYBACK)) { Icon(painterResource(R.drawable.ic_play), "播放") }
                if (actions != null) {
                    IconButton(onClick = { actions(track) }, modifier = Modifier.apiHelp(ApiTopic.PLAYBACK)) { Icon(painterResource(R.drawable.ic_more), "曲目操作") }
                }
            }
        })
}

@Composable
private fun MoreButton(more: () -> Unit) {
    TextButton(onClick = more, modifier = Modifier.padding(horizontal = 12.dp).apiHelp()) { Text("加载更多") }
}

@Composable
internal fun LoadNotice(pending: Boolean, error: String?, retry: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (pending) CircularProgressIndicator(Modifier.size(24.dp))
        else error?.let { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium) }
        if (!pending && error != null && retry != null) TextButton(onClick = retry, modifier = Modifier.apiHelp()) { Text("重试") }
    }
}

private suspend fun <T> loadPages(limit: Int, load: suspend (Int) -> Page<T>): Page<T> {
    val items = mutableListOf<T>()
    var next: Int? = 0
    repeat(limit) {
        val offset = next ?: return Page(items.toList(), null)
        val page = load(offset)
        items.addAll(page.items)
        next = page.next
    }
    return Page(items.toList(), next)
}

@Composable
internal fun PlatformAccountPage(provider: Provider, user: User?, model: EngineViewModel) {
    if (user == null) return
    var refresh by remember { mutableIntStateOf(0) }
    val state = Load(provider to user, refresh) { model.connection(provider) }
    var phone by remember(provider) { mutableStateOf("") }
    var sentFor by remember(provider) { mutableStateOf("") }
    var code by remember(provider) { mutableStateOf("") }
    var request by remember(provider) { mutableStateOf(false) }
    var confirm by remember(provider) { mutableStateOf(false) }
    var feedback by remember(provider) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val perform: (suspend () -> Unit) -> Unit = { job ->
        request = true
        feedback = null
        scope.launch {
            try { job() } catch (e: ApiError) { feedback = e.message }
            finally { request = false }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(shellContentPadding(horizontal = 16.dp, extraTop = 8.dp, extraBottom = 24.dp)), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.pending || state.error != null) {
            LoadNotice(state.pending, state.error) { refresh++ }
        }
        val connection = state.data
        if (connection != null) {
            when {
                !connection.enabled -> Status("服务端暂未开放${provider.label}绑定")
                connection.bound -> {
                    Text(connection.name.ifBlank { "已绑定${provider.label}" }, style = MaterialTheme.typography.titleLarge)
                    TextButton(enabled = !request, onClick = { confirm = true }, modifier = Modifier.apiHelp(if (provider == Provider.KUGOU) ApiTopic.KUGOU_BIND else ApiTopic.NCM_BIND)) { Text("解除绑定") }
                }
                else -> {
                    OutlinedTextField(phone, { phone = it.filter(Char::isDigit).take(11) }, label = { Text("中国大陆手机号") },
                        singleLine = true, enabled = !request, modifier = Modifier.fillMaxWidth())
                    TextButton(enabled = !request && phone.matches(Regex("1[0-9]{10}")), onClick = {
                        perform {
                            model.sendBindingCode(provider, phone)
                            sentFor = phone
                            feedback = "验证码已发送"
                        }
                    }, modifier = Modifier.apiHelp(if (provider == Provider.KUGOU) ApiTopic.KUGOU_BIND else ApiTopic.NCM_BIND)) { Text("发送验证码") }
                    OutlinedTextField(code, { code = it.filter(Char::isDigit).take(8) }, label = { Text("短信验证码") },
                        singleLine = true, enabled = !request, modifier = Modifier.fillMaxWidth())
                    Button(enabled = !request && sentFor.isNotBlank() && sentFor == phone && code.length >= 4, onClick = {
                        perform {
                            model.bindPhone(provider, phone, code)
                            phone = ""
                            sentFor = ""
                            code = ""
                            refresh++
                        }
                    }, modifier = Modifier.apiHelp(if (provider == Provider.KUGOU) ApiTopic.KUGOU_BIND else ApiTopic.NCM_BIND)) { Text("登录并绑定") }
                }
            }
        }
        feedback?.let { Status(it) }
    }
    if (confirm) AlertDialog(onDismissRequest = { if (!request) confirm = false },
        title = { Text("解除绑定") }, text = { Text("解绑后需要重新登录${provider.label}才能使用个人曲库。") },
        confirmButton = {
            TextButton(enabled = !request, onClick = {
                confirm = false
                perform { model.unbind(provider); refresh++ }
            }, modifier = Modifier.apiHelp(if (provider == Provider.KUGOU) ApiTopic.KUGOU_BIND else ApiTopic.NCM_BIND)) { Text("解绑") }
        }, dismissButton = { TextButton(onClick = { confirm = false }, modifier = Modifier.apiHelp(if (provider == Provider.KUGOU) ApiTopic.KUGOU_BIND else ApiTopic.NCM_BIND)) { Text("取消") } })
}

@Composable
internal fun CommunityPage(user: User?, model: EngineViewModel) {
    var retry by remember(user) { mutableIntStateOf(0) }
    var limit by remember(user) { mutableIntStateOf(1) }
    var expanded by remember { mutableStateOf<CommunityPost?>(null) }
    val result = Load(user to limit, retry) { loadPages(limit, model::community) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = LocalShellPadding.current.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (result.pending || result.error != null) item { LoadNotice(result.pending, result.error) { retry++ } }
        result.data?.let { page ->
            items(page.items.distinctBy { it.id }, key = { it.id }) { post ->
                Surface(onClick = { expanded = post }, shape = MaterialTheme.shapes.large,
                    color = Color.Transparent, modifier = Modifier.fillMaxWidth().glassCard().apiHelp(ApiTopic.COMMUNITY)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ActionLabel(R.drawable.ic_user, post.author)
                        if (post.title.isNotBlank()) Text(post.title, style = MaterialTheme.typography.titleMedium)
                        if (post.body.isNotBlank()) Text(post.body, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            ActionLabel(R.drawable.ic_heart, "${post.likes} 赞")
                            ActionLabel(R.drawable.ic_messages, "${post.comments} 评论")
                        }
                    }
                }
            }
            if (page.items.isEmpty()) item { LoadNotice(false, "暂时没有动态") }
            if (page.next != null) item { MoreButton { limit++ } }
        }
    }
    expanded?.let { post ->
        AlertDialog(onDismissRequest = { expanded = null }, title = { Text(post.title.ifBlank { "动态" }) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item { ActionLabel(R.drawable.ic_user, post.author) }
                    item { Text(post.body) }
                }
            }, confirmButton = { TextButton(onClick = { expanded = null }, modifier = Modifier.apiHelp(ApiTopic.COMMUNITY)) { Text("关闭") } })
    }
}
