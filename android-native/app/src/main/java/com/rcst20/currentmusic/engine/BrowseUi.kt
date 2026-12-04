package com.rcst20.currentmusic.engine

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Composable
internal fun Cover(url: String, size: Dp, modifier: Modifier = Modifier) {
    val parsed = remember(url) { url.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isBlank() && it.password.isBlank() } }
    val shape = RoundedCornerShape(if (size > 180.dp) 22.dp else if (size > 80.dp) 16.dp else 12.dp)
    Box(modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_music), null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        if (parsed != null) {
            AsyncImage(model = parsed.toString(), contentDescription = null, modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop)
        }
    }
}

private data class Loaded<T>(val data: T? = null, val pending: Boolean = true, val error: String? = null)

@Composable
private fun <T> Load(key: Any?, retry: Int, fetch: suspend () -> T): Loaded<T> =
    produceState(Loaded<T>(), key, retry) {
        value = Loaded()
        value = try { Loaded(fetch(), pending = false) }
        catch (error: CancellationException) { throw error }
        catch (error: ApiError) { Loaded(pending = false, error = error.message ?: "读取失败") }
    }.value

@Composable
internal fun PlatformTabs(provider: Provider, change: (Provider) -> Unit, options: List<Provider> = Provider.entries) {
    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp)) {
        items(options) { item ->
            FilterChip(selected = item == provider, onClick = { change(item) },
                shape = RoundedCornerShape(18.dp), label = { Text(item.label) }, modifier = Modifier.apiHelp(ApiTopic.platform(item)))
        }
    }
}

@Composable
internal fun HomePage(provider: Provider, user: User?, model: EngineViewModel, search: () -> Unit,
    open: (CatalogEntry) -> Unit) {
    var retry by remember(provider) { mutableIntStateOf(0) }
    val feed = Load(provider to user, retry) { model.home(provider) }
    Column(Modifier.fillMaxSize()) {
        PlatformTabs(provider, model::provider)
        if (provider == Provider.QQ || provider == Provider.BILIBILI) {
            TextButton(onClick = search, modifier = Modifier.padding(horizontal = 16.dp).apiHelp(ApiTopic.platform(provider))) { Text("搜索${provider.label}") }
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (feed.pending || feed.error != null) item { LoadNotice(feed.pending, feed.error) { retry++ } }
            feed.data?.let { data ->
                val featured = data.playlists.firstOrNull()
                if (featured != null) item {
                    CoverHeader(featured.name, "推荐歌单", featured.artwork,
                        topic = ApiTopic.platform(featured.provider), open = { open(featured) })
                }
                section("每日推荐", data.daily, model)
                section(if (provider == Provider.KUGOU) "新歌推荐" else "猜你喜欢", data.forYou, model)
                section("最近播放", data.recent, model)
                if (data.playlists.size > 1) {
                    item { SectionTitle("更多推荐歌单") }
                    item { CatalogShelf(data.playlists.drop(1), open) }
                }
                if (data.daily.isEmpty() && data.forYou.isEmpty() && data.recent.isEmpty() && data.playlists.isEmpty()) {
                    item { LoadNotice(false, "暂时没有推荐内容") { retry++ } }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DiscoverPage(provider: Provider, model: EngineViewModel, search: (String) -> Unit,
    open: (CatalogEntry) -> Unit) {
    var retry by remember(provider) { mutableIntStateOf(0) }
    val data = Load(provider, retry) { model.discover(provider) }
    Column(Modifier.fillMaxSize()) {
        PlatformTabs(provider, model::provider)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (data.pending || data.error != null) item { LoadNotice(data.pending, data.error) { retry++ } }
            val content = data.data
            if (content != null) {
                if (content.keywords.isNotEmpty()) {
                    item { SectionTitle("热门搜索") }
                    item {
                        FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            content.keywords.take(14).forEach { word ->
                                FilterChip(false, { search(word) }, { Text(word, maxLines = 1, overflow = TextOverflow.Ellipsis) }, modifier = Modifier.apiHelp(ApiTopic.platform(provider)))
                            }
                        }
                    }
                }
                if (content.charts.isNotEmpty()) {
                    item { SectionTitle("排行榜") }
                    items(content.charts.take(30)) { entry -> CatalogRow(entry, open) }
                }
                if (content.keywords.isEmpty() && content.charts.isEmpty()) {
                    item { TextButton(onClick = { search("") }, modifier = Modifier.padding(horizontal = 16.dp).apiHelp(ApiTopic.platform(provider))) {
                        Text("搜索${provider.label}")
                    } }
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
    LazyColumn(Modifier.fillMaxSize()) {
        if (result.pending || result.error != null) item { LoadNotice(result.pending, result.error) { retry++ } }
        result.data?.let { page ->
            items(page.items) { CatalogRow(it, open) }
            if (page.items.isEmpty()) item { LoadNotice(false, "没有找到${category.label}") }
            if (page.next != null) item { MoreButton { pageLimit++ } }
        }
    }
}

@Composable
internal fun CatalogDetailPage(entry: CatalogEntry, model: EngineViewModel, actions: (Track) -> Unit) {
    var pageLimit by remember(entry) { mutableIntStateOf(1) }
    var retry by remember { mutableIntStateOf(0) }
    val result = Load(entry to pageLimit, retry) { loadPages(pageLimit) { model.detail(entry, it) } }
    LazyColumn(Modifier.fillMaxSize()) {
        item { CoverHeader(entry.name, entry.description.ifBlank { entry.provider.label }, entry.artwork) }
        if (result.pending || result.error != null) item { LoadNotice(result.pending, result.error) { retry++ } }
        result.data?.let { page ->
            items(page.items) { TrackRow(it, { model.chooseFrom(it, page.items) }, actions) }
            if (page.items.isEmpty()) item { LoadNotice(false, "暂时没有可播放的曲目") }
            if (page.next != null) item { MoreButton { pageLimit++ } }
        }
    }
}

@Composable
internal fun CloudPage(user: User?, model: EngineViewModel, login: () -> Unit, open: (CloudPlaylist) -> Unit,
    actions: (Track) -> Unit) {
    if (user == null) {
        GlassPanel(Modifier.fillMaxWidth().padding(12.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(painterResource(R.drawable.ic_library), null, tint = MaterialTheme.colorScheme.primary)
                Text("我的歌单", style = MaterialTheme.typography.headlineSmall)
                Text("登录后查看账号中的歌单和收藏。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = login, modifier = Modifier.apiHelp(ApiTopic.LOGIN)) {
                    ActionLabel(R.drawable.ic_login, "登录")
                }
            }
        }
        return
    }
    var provider by remember { mutableStateOf(Provider.NETEASE) }
    var source by remember { mutableStateOf("auto") }
    var selected by remember { mutableStateOf(false) }
    var form by remember { mutableStateOf("") }
    var pageLimit by remember(provider, source, selected, user) { mutableIntStateOf(1) }
    var retry by remember { mutableIntStateOf(0) }
    val result = Load(listOf(provider, source, selected, pageLimit, user), retry) {
        if (selected) CloudPageResult(tracks = loadPages(pageLimit) { model.favorites(provider, source, it) })
        else CloudPageResult(playlists = loadPages(pageLimit) { model.playlists(provider, source, it) })
    }
    Column(Modifier.fillMaxSize()) {
        PlatformTabs(provider, { provider = it }, listOf(Provider.NETEASE, Provider.KUGOU))
        LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 16.dp)) {
            items(listOf("auto" to "账号默认", "aggregate" to "流声聚合", "native" to "App 歌单")) { (id, label) ->
                FilterChip(id == source, { source = id }, { Text(label) }, modifier = Modifier.apiHelp(ApiTopic.LIBRARY))
            }
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!selected, { selected = false }, { Text("我的歌单") }, modifier = Modifier.apiHelp(ApiTopic.LIBRARY))
            FilterChip(selected, { selected = true }, { Text("我喜欢") }, modifier = Modifier.apiHelp(ApiTopic.FAVORITES))
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = if (maxWidth >= 650.dp) 2 else 1
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
                if (!selected) item {
                    GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) {
                            TextButton(onClick = { form = "new" }, modifier = Modifier.apiHelp(ApiTopic.NEW_PLAYLIST)) { ActionLabel(R.drawable.ic_add, "新建歌单") }
                            TextButton(onClick = { form = "import" }, modifier = Modifier.apiHelp(ApiTopic.IMPORT_PLAYLIST)) { ActionLabel(R.drawable.ic_import, "导入歌单") }
                        }
                    }
                }
                if (result.pending || result.error != null) item { LoadNotice(result.pending, result.error) { retry++ } }
                result.data?.playlists?.let { page ->
                    items(page.items.chunked(columns), key = { it.first().id }) { entries ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            entries.forEach { entry ->
                                ListItem(headlineContent = { Text(entry.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                    leadingContent = { Cover(entry.cover, 52.dp) },
                                    trailingContent = { Icon(painterResource(R.drawable.ic_chevron), null) },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    modifier = Modifier.weight(1f).glassCard().helpClickable(ApiTopic.PLAYLIST_DETAIL) { open(entry) })
                            }
                            repeat(columns - entries.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    if (page.items.isEmpty()) item { LoadNotice(false, "暂无歌单") }
                    if (page.next != null) item { MoreButton { pageLimit++ } }
                }
                result.data?.tracks?.let { page ->
                    items(page.items) { TrackRow(it, { model.chooseFrom(it, page.items) }, actions) }
                    if (page.items.isEmpty()) item { LoadNotice(false, "暂无收藏歌曲") }
                    if (page.next != null) item { MoreButton { pageLimit++ } }
                }
            }
        }
    }
    if (form.isNotEmpty()) {
        val importing = form == "import"
        TextFormDialog(if (importing) "导入歌单" else "新建歌单", if (importing) "完整歌单链接" else "歌单名称",
            if (importing) 2048 else 60, { form = "" }, { form = ""; retry++ }) { value, requestId ->
            if (importing) model.importPlaylist(value, requestId)
            else model.createPlaylist(provider, source, value)
        }
    }
}

private data class CloudPageResult(val playlists: Page<CloudPlaylist>? = null, val tracks: Page<Track>? = null)

@Composable
internal fun CloudDetailPage(playlist: CloudPlaylist, model: EngineViewModel, actions: (Track) -> Unit) {
    var pageLimit by remember(playlist.id) { mutableIntStateOf(1) }
    var retry by remember { mutableIntStateOf(0) }
    val result = Load(playlist.id to pageLimit, retry) {
        loadPages(pageLimit) { model.playlistDetail(playlist.id, it).tracks }
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item { CoverHeader(playlist.name, playlist.description, playlist.cover) }
        if (result.pending || result.error != null) item { LoadNotice(result.pending, result.error) { retry++ } }
        result.data?.let { page ->
            items(page.items) { TrackRow(it, { model.chooseFrom(it, page.items) }, actions) }
            if (page.items.isEmpty()) item { LoadNotice(false, "歌单暂无曲目") }
            if (page.next != null) item { MoreButton { pageLimit++ } }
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
internal fun TrackActions(track: Track, model: EngineViewModel, dismiss: () -> Unit) {
    val docsContext = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var choosing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var playlistPage by remember { mutableIntStateOf(1) }
    val source = if (track.provider == Provider.KUGOU) Provider.KUGOU else Provider.NETEASE
    val result = Load(if (choosing) playlistPage else 0, 0) {
        if (choosing) loadPages(playlistPage) { model.playlists(source, "aggregate", it) }
        else Page(emptyList(), null)
    }
    val submit: (suspend () -> Unit) -> Unit = { operation ->
        busy = true
        error = null
        scope.launch {
            try { operation(); dismiss() }
            catch (e: ApiError) {
                error = if (e.code == "revision_conflict") "歌单已更新，请重新打开后再试" else e.message
            } finally { busy = false }
        }
    }

    AlertDialog(onDismissRequest = { if (!busy) dismiss() }, title = { Text(track.title, maxLines = 2) }, text = {
        Column {
            TextButton(onClick = { model.enqueueTrack(track, next = true); dismiss() }, modifier = Modifier.apiHelp(ApiTopic.QUEUE)) {
                ActionLabel(R.drawable.ic_next, "下一首播放")
            }
            TextButton(onClick = { model.enqueueTrack(track); dismiss() }, modifier = Modifier.apiHelp(ApiTopic.QUEUE)) {
                ActionLabel(R.drawable.ic_add, "加入播放队列")
            }
            TextButton(onClick = { docsContext.openApiDocs(ApiTopic.PLAYBACK) },
                modifier = Modifier.apiHelp(ApiTopic.PLAYBACK)) { ActionLabel(R.drawable.ic_book, "如何调用它？") }
            if (!choosing && track.provider in listOf(Provider.NETEASE, Provider.KUGOU)) {
                TextButton(enabled = !busy, onClick = { submit { model.setFavorite(track, true) } }, modifier = Modifier.apiHelp(ApiTopic.FAVORITES)) { ActionLabel(R.drawable.ic_heart, "加入我喜欢") }
                TextButton(enabled = !busy, onClick = { submit { model.setFavorite(track, false) } }, modifier = Modifier.apiHelp(ApiTopic.FAVORITES)) { Text("移出我喜欢") }
            }
            if (!choosing) {
                if (track.provider != Provider.BILIBILI) TextButton(onClick = { choosing = true }, enabled = !busy, modifier = Modifier.apiHelp(ApiTopic.ADD_TRACK)) { ActionLabel(R.drawable.ic_add, "添加到流声聚合歌单") }
            } else {
                LazyColumn(Modifier.height(220.dp)) {
                    if (result.pending || result.error != null) item { LoadNotice(result.pending, result.error) }
                    items(result.data?.items.orEmpty()) { playlist ->
                        TextButton(enabled = !busy, onClick = { submit { model.addTrack(track, playlist) } }, modifier = Modifier.apiHelp(ApiTopic.ADD_TRACK)) { Text(playlist.name) }
                    }
                    if (result.data?.items?.isEmpty() == true) item { LoadNotice(false, "请先在歌单页新建聚合歌单") }
                    if (result.data?.next != null) item { MoreButton { playlistPage++ } }
                }
            }
            error?.let { Status(it, true) }
        }
    }, confirmButton = { TextButton(onClick = dismiss, enabled = !busy, modifier = Modifier.apiHelp(ApiTopic.ADD_TRACK)) { Text("关闭") } })
}

@Composable
private fun TextFormDialog(title: String, label: String, limit: Int, close: () -> Unit, completed: () -> Unit,
    submit: suspend (String, String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val requestId = remember(text.trim()) { UUID.randomUUID().toString() }
    var pending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = { if (!pending) close() }, title = { Text(title) }, text = {
        Column {
            OutlinedTextField(text, { text = it.take(limit) }, label = { Text(label) }, enabled = !pending, singleLine = true)
            error?.let { Status(it, true) }
        }
    }, confirmButton = {
        TextButton(enabled = !pending && text.isNotBlank(), onClick = {
            pending = true
            scope.launch {
                try { submit(text.trim(), requestId); completed() }
                catch (e: ApiError) { error = e.message }
                finally { pending = false }
            }
        }, modifier = Modifier.apiHelp(if (title == "导入歌单") ApiTopic.IMPORT_PLAYLIST else ApiTopic.NEW_PLAYLIST)) { Text("确定") }
    }, dismissButton = { TextButton(onClick = close, enabled = !pending, modifier = Modifier.apiHelp(if (title == "导入歌单") ApiTopic.IMPORT_PLAYLIST else ApiTopic.NEW_PLAYLIST)) { Text("取消") } })
}

@Composable
private fun CoverHeader(
    title: String, description: String, url: String,
    topic: ApiTopic = LocalApiTopic.current, open: (() -> Unit)? = null
) {
    GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), artwork = url) {
        val action = if (open != null) Modifier.helpClickable(topic, open) else Modifier
        Row(Modifier.fillMaxWidth().then(action).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Cover(url, 88.dp)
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

private fun LazyListScope.section(title: String, tracks: List<Track>, model: EngineViewModel) {
    if (tracks.isEmpty()) return
    item { SectionTitle(title) }
    item {
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(tracks.take(16)) { track ->
                Surface(onClick = { model.chooseFrom(track, tracks) }, shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.width(156.dp).apiHelp(ApiTopic.PLAYBACK)) {
                    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Cover(track.artwork, 140.dp)
                        Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 5.dp))
                        if (track.artist.isNotBlank()) Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 5.dp))
                    }
                }
            }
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
private fun CatalogShelf(rows: List<CatalogEntry>, open: (CatalogEntry) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(rows.take(18)) { entry ->
            Surface(onClick = { open(entry) }, shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.width(156.dp).apiHelp(ApiTopic.platform(entry.provider))) {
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
private fun LoadNotice(pending: Boolean, error: String?, retry: (() -> Unit)? = null) {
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
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
internal fun LyricPage(track: Track, position: Long, model: EngineViewModel) {
    var retry by remember(track) { mutableIntStateOf(0) }
    val result = Load(track, retry) { model.lyrics(track) }
    val lines = result.data.orEmpty()
    val current = lines.indexOfLast { it.start <= position }
    val scroll = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(current, lines) {
        if (current >= 0) scroll.animateScrollToItem((current - 2).coerceAtLeast(0))
    }
    LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 36.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        items(lines.size) { i ->
            val line = lines[i]
            val palette = if (i == current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            Column(Modifier.fillMaxWidth().helpClickable(ApiTopic.LYRICS) { model.seek(line.start) }.padding(vertical = 6.dp)) {
                Text(line.text, color = palette, style = MaterialTheme.typography.titleLarge,
                    fontWeight = if (i == current) FontWeight.Bold else FontWeight.Normal)
                if (line.translation.isNotBlank()) Text(line.translation, color = palette, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (lines.isEmpty()) item {
            LoadNotice(result.pending, result.error ?: "这首曲目暂无歌词",
                if (result.error != null) ({ retry++ }) else null)
        }
    }
}

@Composable
internal fun CommunityPage(user: User?, model: EngineViewModel) {
    var retry by remember(user) { mutableIntStateOf(0) }
    var limit by remember(user) { mutableIntStateOf(1) }
    var expanded by remember { mutableStateOf<CommunityPost?>(null) }
    val result = Load(user to limit, retry) { loadPages(limit, model::community) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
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
