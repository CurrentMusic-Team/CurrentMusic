package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import java.util.UUID

internal class LibraryPages<T> {
    var rows by mutableStateOf<List<T>>(emptyList())
        private set
    var busy by mutableStateOf(true)
        private set
    var error by mutableStateOf<ApiError?>(null)
        private set
    var next by mutableStateOf<Int?>(0)
        private set
    var request by mutableIntStateOf(0)
        private set

    fun more() {
        if (busy || next == null) return
        busy = true
        error = null
        request++
    }

    fun refresh() {
        next = 0
        more()
    }

    suspend fun load(fetch: suspend (Int) -> Page<T>, identity: (T) -> String) {
        val offset = next ?: return
        try {
            val page = fetch(offset)
            rows = ((if (offset == 0) emptyList() else rows) + page.items).distinctBy(identity)
            next = page.next?.takeIf { it in (offset + 1)..10_000 }
        } catch (failure: ApiError) {
            error = failure
        } finally {
            busy = false
        }
    }
}

@Composable
internal fun <T> libraryPages(key: Any, identity: (T) -> String, fetch: suspend (Int) -> Page<T>): LibraryPages<T> {
    val pages = remember(key) { LibraryPages<T>() }
    LaunchedEffect(pages, pages.request) { pages.load(fetch, identity) }
    return pages
}

@Composable
internal fun LibraryFeedback(pages: LibraryPages<*>, empty: String, topic: ApiTopic, onBind: (() -> Unit)? = null) {
    val error = pages.error
    when {
        pages.busy -> Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(24.dp))
        }
        error != null -> GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Column(Modifier.padding(16.dp)) {
                Status(error.message ?: "歌单读取失败", true)
                Row {
                    TextButton(onClick = {
                        if (error.code == "revision_conflict") pages.refresh() else pages.more()
                    }, modifier = Modifier.apiHelp(topic)) {
                        ActionLabel(R.drawable.ic_refresh, if (error.code == "revision_conflict") "刷新歌单" else "重试")
                    }
                    if (error.code == "binding_required" && onBind != null) TextButton(onClick = onBind,
                        modifier = Modifier.apiHelp(ApiTopic.ACCOUNT)) { Text("管理平台账号") }
                }
            }
        }
        pages.next != null -> TextButton(onClick = pages::more, modifier = Modifier.padding(horizontal = 12.dp).apiHelp(topic)) {
            ActionLabel(R.drawable.ic_chevron, "加载更多")
        }
        pages.rows.isEmpty() -> Text(empty, Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private enum class LibrarySource(val label: String) {
    AUTO("账号默认"), AGGREGATE("流声聚合"), NATIVE("平台歌单");
    val wire: String get() = name.lowercase(java.util.Locale.ROOT)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CloudPage(user: User?, model: EngineViewModel, login: () -> Unit, open: (CloudPlaylist) -> Unit,
    home: () -> Unit, onBind: (Provider) -> Unit, openCatalog: (CatalogEntry) -> Unit, actions: (Track, String) -> Unit) {
    var plaza by rememberSaveable { mutableStateOf(false) }
    if (plaza) {
        androidx.activity.compose.BackHandler { plaza = false }
        Box(Modifier.fillMaxSize().padding(top = LocalShellPadding.current.calculateTopPadding())) {
            PlaylistDirectory(model, openCatalog) { plaza = false }
        }
        return
    }
    var sharedOpen by remember { mutableStateOf(false) }
    if (sharedOpen) SharedPlaylistDialog({ sharedOpen = false }) { sharedOpen = false; open(it) }
    val shell = LocalShellPadding.current
    if (user == null) {
        Box(Modifier.fillMaxSize().padding(shellContentPadding(horizontal = 12.dp, extraTop = 12.dp))) {
            GlassPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(painterResource(R.drawable.ic_library), null, tint = MaterialTheme.colorScheme.primary)
                    TextButton(onClick = { plaza = true }) { Text("浏览网易云歌单广场") }
                    Text("登录后查看账号中的歌单和收藏。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = login, modifier = Modifier.apiHelp(ApiTopic.LOGIN)) { ActionLabel(R.drawable.ic_login, "登录") }
                    TextButton(onClick = { sharedOpen = true }, modifier = Modifier.apiHelp(ApiTopic.SHARE_PLAYLIST)) { ActionLabel(R.drawable.ic_link, "打开分享歌单") }
                }
            }
        }
        return
    }
    val account by model.account.collectAsStateWithLifecycle()
    val client = remember(user.id, account.revision) { model.libraryClient() }
    var preferencesOpen by remember { mutableStateOf(false) }
    val libraryRevision by model.libraryRevision.collectAsStateWithLifecycle()
    val catalog by model.catalog.collectAsStateWithLifecycle()
    val aggregateOnly = catalog.provider !in listOf(Provider.NETEASE, Provider.KUGOU)
    val provider = if (catalog.provider == Provider.KUGOU) Provider.KUGOU else Provider.NETEASE
    var source by rememberSaveable { mutableStateOf(LibrarySource.AUTO) }
    var favorites by rememberSaveable { mutableStateOf(false) }
    var playlistQuery by rememberSaveable { mutableStateOf("") }
    var form by remember { mutableStateOf<Boolean?>(null) }
    var listRevision by remember { mutableIntStateOf(0) }
    val revision by model.favoriteRevision.collectAsStateWithLifecycle()
    var preferenceRetry by remember { mutableIntStateOf(0) }
    var preferenceError by remember(client, provider, libraryRevision) { mutableStateOf<ApiError?>(null) }
    val preference by produceState<LibraryPreference?>(null, client, provider, libraryRevision, preferenceRetry) {
        value = null; preferenceError = null
        value = try { client.preferences()[provider] } catch (error: ApiError) { preferenceError = error; null }
    }
    val effectiveSource = if (aggregateOnly) "aggregate" else if (source == LibrarySource.AUTO) preference?.source else source.wire
    val sourceName = if (aggregateOnly) "流声聚合（${catalog.provider.label}）" else when (source) {
        LibrarySource.AUTO -> when (preference?.source) {
            "native" -> "${provider.label}歌单"
            "aggregate" -> "流声聚合"
            else -> "账号默认"
        }
        LibrarySource.NATIVE -> "${provider.label}歌单"
        LibrarySource.AGGREGATE -> "流声聚合"
    }
    val canCreate = if (aggregateOnly) true else when (source) {
        LibrarySource.AUTO -> preference?.writable == true
        LibrarySource.AGGREGATE -> true
        LibrarySource.NATIVE -> preference?.binding == "bound" &&
            (provider == Provider.NETEASE || (preference?.source == "native" && preference?.writable == true))
    }
    val key = listOf(client, provider, source, effectiveSource, libraryRevision)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cardWidth = 180.dp * LocalDensity.current.fontScale.coerceIn(1f, 2f)
        val columns = (maxWidth / cardWidth).toInt().coerceIn(1, 6)
        val lists = if (!favorites && effectiveSource != null) libraryPages(key to listRevision, CloudPlaylist::id) { offset ->
            client.playlists(provider, requireNotNull(effectiveSource), offset)
        } else null
        val tracks = if (favorites && effectiveSource != null) libraryPages(key to revision, Track::key) { offset ->
            client.favorites(provider, requireNotNull(effectiveSource), offset)
        } else null
        LaunchedEffect(lists, playlistQuery.isNotBlank(), lists?.next, lists?.busy, lists?.error) {
            if (lists != null && playlistQuery.isNotBlank() && !lists.busy && lists.error == null) lists.more()
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = shellContentPadding(extraTop = 4.dp, extraBottom = 24.dp)) {
            item {
                GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (catalog.provider == Provider.NETEASE)
                                FilterChip(false, { plaza = true }, { Text("歌单广场") })
                            FilterChip(!favorites, { favorites = false }, { ActionLabel(R.drawable.ic_library, "我的歌单") },
                                modifier = Modifier.apiHelp(ApiTopic.LIBRARY))
                            FilterChip(favorites, { favorites = true }, { ActionLabel(R.drawable.ic_heart, "我喜欢") },
                                modifier = Modifier.apiHelp(ApiTopic.FAVORITES))
                        }
                        PlatformLocation(catalog.provider, home)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (if (aggregateOnly) listOf(LibrarySource.AGGREGATE) else LibrarySource.entries).forEach { option ->
                                FilterChip((aggregateOnly && option == LibrarySource.AGGREGATE) || source == option, { source = option }, { Text(option.label) },
                                    modifier = Modifier.apiHelp(ApiTopic.LIBRARY))
                            }
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(sourceName, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = { preferencesOpen = true }, modifier = Modifier.apiHelp(ApiTopic.LIBRARY_PREFERENCES)) {
                        Icon(painterResource(R.drawable.ic_settings), "账号来源偏好")
                    }
                    IconButton(onClick = { sharedOpen = true }, modifier = Modifier.apiHelp(ApiTopic.SHARE_PLAYLIST)) {
                        Icon(painterResource(R.drawable.ic_link), "打开分享歌单")
                    }
                }
            }
            if (!favorites) item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!canCreate) Text("当前来源不可新建，可管理绑定或改用聚合曲库", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else Text("我的歌单", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    run {
                        IconButton(onClick = { form = false }, enabled = canCreate, modifier = Modifier.apiHelp(ApiTopic.NEW_PLAYLIST)) {
                            Icon(painterResource(R.drawable.ic_add), "新建歌单")
                        }
                        IconButton(onClick = { form = true }, modifier = Modifier.apiHelp(ApiTopic.IMPORT_PLAYLIST)) {
                            Icon(painterResource(R.drawable.ic_import), "导入歌单")
                        }
                    }
                }
            }
            if (effectiveSource == null) item {
                Column(Modifier.padding(20.dp)) {
                    if (preferenceError == null) CircularProgressIndicator(Modifier.size(24.dp))
                    else {
                        Status(preferenceError?.message ?: "来源偏好读取失败", true)
                        TextButton(onClick = { preferenceRetry++ }, modifier = Modifier.apiHelp(ApiTopic.LIBRARY_PREFERENCES)) { Text("重新读取来源") }
                    }
                }
            }
            lists?.let { pages ->
                item(key = "playlist-filter") {
                    OutlinedTextField(playlistQuery, { playlistQuery = it }, label = { Text("搜索我的歌单") },
                        singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                            .glassFinish(MaterialTheme.shapes.extraSmall))
                }
                val visibleLists = pages.rows.filter {
                    playlistQuery.isBlank() || it.name.contains(playlistQuery.trim(), ignoreCase = true)
                }
                items(visibleLists.chunked(columns), key = { it.first().id }) { row ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { playlist ->
                            PlaylistCard(playlist, Modifier.weight(1f)) { open(playlist) }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                item { LibraryFeedback(pages, "暂无歌单", ApiTopic.LIBRARY) { onBind(provider) } }
            }
            tracks?.let { pages ->
                items(pages.rows, key = Track::key) { track ->
                    TrackRow(track, { model.chooseFrom(track, pages.rows) }) {
                        val destination = requireNotNull(effectiveSource)
                        actions(it, destination)
                    }
                }
                item { LibraryFeedback(pages, "暂无收藏歌曲", ApiTopic.FAVORITES) { onBind(provider) } }
            }
        }
    }
    if (preferencesOpen) LibraryPreferencesDialog(client, { preferencesOpen = false }, onBind)

    form?.let { importing ->
        val target = requireNotNull(effectiveSource)
        PlaylistForm(importing, close = { changed ->
            form = null
            if (changed) listRevision++
        }, open = { playlist ->
            form = null
            open(playlist)
        }) { value, requestId ->
            if (importing) client.importPlaylist(value, requestId)
            else ImportedPlaylist(client.create(provider, target, value), 0)
        }
    }
}

@Composable
private fun PlaylistCard(playlist: CloudPlaylist, modifier: Modifier = Modifier, open: () -> Unit) {
    BoxWithConstraints(modifier.glassCard().helpClickable(ApiTopic.PLAYLIST_DETAIL, onClick = open).padding(9.dp)) {
        val coverSize = minOf(maxWidth, 180.dp)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Cover(playlist.cover, coverSize, Modifier.align(Alignment.CenterHorizontally))
            Text(playlist.name, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall)
            Text(listOfNotNull(playlist.sourceLabel, playlist.trackCount?.let { "$it 首" }).joinToString(" · "),
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PlaylistForm(importing: Boolean, close: (Boolean) -> Unit, open: (CloudPlaylist) -> Unit,
    submit: suspend (String, String) -> ImportedPlaylist) {
    val topic = if (importing) ApiTopic.IMPORT_PLAYLIST else ApiTopic.NEW_PLAYLIST
    var text by rememberSaveable { mutableStateOf("") }
    val requestId = rememberSaveable(text.trim()) { UUID.randomUUID().toString() }
    var result by remember { mutableStateOf<ImportedPlaylist?>(null) }
    val action = rememberAccountAction()
    val importResult = result
    AlertDialog(onDismissRequest = { if (!action.busy) close(importResult != null) },
        title = { Text(if (importResult != null) "导入完成" else if (importing) "导入歌单" else "新建歌单") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (importResult != null) {
                    Text(importResult.playlist.name, style = MaterialTheme.typography.titleMedium)
                    Text(if (importResult.skippedCount == 0) "已保存到流声聚合歌单" else "已保存到流声聚合歌单，跳过 ${importResult.skippedCount} 首不可导入的曲目")
                } else {
                    OutlinedTextField(text, { text = it.take(if (importing) 2048 else 60) },
                        label = { Text(if (importing) "完整歌单链接" else "歌单名称") }, enabled = !action.busy, singleLine = true)
                    AccountMessage(action)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !action.busy && (importResult != null || text.isNotBlank()), modifier = Modifier.apiHelp(topic), onClick = {
                if (importResult != null) open(importResult.playlist)
                else action.run {
                    val created = submit(text.trim(), requestId)
                    if (importing) result = created else open(created.playlist)
                    null
                }
            }) { Text(if (importResult != null) "查看歌单" else if (importing) "导入" else "创建") }
        },
        dismissButton = {
            TextButton(onClick = { close(importResult != null) }, enabled = !action.busy, modifier = Modifier.apiHelp(topic)) {
                Text(if (importResult == null) "取消" else "关闭")
            }
        })
}
