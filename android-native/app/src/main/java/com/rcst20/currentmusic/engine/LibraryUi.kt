package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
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
    var compact by rememberSaveable { mutableStateOf(false) }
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
    val pageKey = listOf(client, provider, source, effectiveSource, libraryRevision)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cardWidth = 156.dp * LocalDensity.current.fontScale.coerceIn(1f, 2f)
        val gridCount = (maxWidth / cardWidth).toInt().coerceIn(1, 6)
        val columns = if (compact) 1 else gridCount
        val lists = if (!favorites && effectiveSource != null) libraryPages(pageKey to listRevision, CloudPlaylist::id) { offset ->
            client.playlists(provider, requireNotNull(effectiveSource), offset)
        } else null
        val tracks = if (favorites && effectiveSource != null) libraryPages(pageKey to revision, Track::key) { offset ->
            client.favorites(provider, requireNotNull(effectiveSource), offset)
        } else null
        LaunchedEffect(lists, playlistQuery.isNotBlank(), lists?.next, lists?.busy, lists?.error) {
            if (lists != null && playlistQuery.isNotBlank() && !lists.busy && lists.error == null) lists.more()
        }
        val visibleLists = remember(lists?.rows, playlistQuery) {
            val query = playlistQuery.trim()
            lists?.rows.orEmpty().filter { it.name.contains(query, ignoreCase = true) }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = shellContentPadding(extraTop = 4.dp, extraBottom = 24.dp)) {
            item(key = "library-navigation") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!favorites, { favorites = false }, { ActionLabel(R.drawable.ic_library, "我的歌单") },
                            modifier = Modifier.apiHelp(ApiTopic.LIBRARY))
                        FilterChip(favorites, { favorites = true }, { ActionLabel(R.drawable.ic_heart, "我喜欢") },
                            modifier = Modifier.apiHelp(ApiTopic.FAVORITES))
                        if (catalog.provider == Provider.NETEASE)
                            TextButton(onClick = { plaza = true }) { Text("歌单广场 ›") }
                    }
                    var chooseSource by remember { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            TextButton(onClick = { chooseSource = true }, modifier = Modifier.apiHelp(ApiTopic.LIBRARY)) {
                                Text("$sourceName ▾", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            DropdownMenu(expanded = chooseSource, onDismissRequest = { chooseSource = false }) {
                                if (!aggregateOnly) LibrarySource.entries.forEach { option ->
                                    DropdownMenuItem(text = { Text(if (source == option) "✓ ${option.label}" else option.label) },
                                        onClick = { source = option; chooseSource = false })
                                }
                                DropdownMenuItem(text = { Text("切换音源 · ${catalog.provider.label}") },
                                    onClick = { chooseSource = false; home() })
                                DropdownMenuItem(text = { Text("账号来源偏好") }, modifier = Modifier.apiHelp(ApiTopic.LIBRARY_PREFERENCES),
                                    onClick = { chooseSource = false; preferencesOpen = true })
                            }
                        }
                        IconButton(onClick = { sharedOpen = true }, modifier = Modifier.apiHelp(ApiTopic.SHARE_PLAYLIST)) {
                            Icon(painterResource(R.drawable.ic_link), "打开分享歌单")
                        }
                        if (!favorites) {
                            IconButton(onClick = { form = true }, enabled = effectiveSource != null,
                                modifier = Modifier.apiHelp(ApiTopic.IMPORT_PLAYLIST)) {
                                Icon(painterResource(R.drawable.ic_import), "导入歌单")
                            }
                            FilledTonalIconButton(onClick = { form = false }, enabled = canCreate && effectiveSource != null,
                                modifier = Modifier.apiHelp(ApiTopic.NEW_PLAYLIST)) {
                                Icon(painterResource(R.drawable.ic_add), "新建歌单")
                            }
                        }
                    }
                    if (!favorites && !canCreate && effectiveSource != null)
                        Text("当前来源只读，可在来源菜单中切换曲库或管理绑定。", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(playlistQuery, { playlistQuery = it },
                            placeholder = { Text("搜索歌单", maxLines = 1) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                            trailingIcon = { if (playlistQuery.isNotEmpty()) IconButton(onClick = { playlistQuery = "" }) {
                                Icon(painterResource(R.drawable.ic_clear), "清空搜索")
                            } }, shape = CircleShape, singleLine = true, modifier = Modifier.weight(1f))
                        if (gridCount > 1) TextButton(onClick = { compact = !compact }) { Text(if (compact) "网格" else "列表") }
                    }
                    if (playlistQuery.isNotBlank() && pages.rows.isNotEmpty()) {
                        Text(if (visibleLists.isEmpty() && !pages.busy && pages.next == null) "没有匹配的歌单"
                            else "已匹配 ${visibleLists.size} 个歌单", modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(visibleLists.chunked(columns), key = { it.first().id }) { row ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { playlist ->
                            key(playlist.id, client, libraryRevision) {
                                PlaylistCard(playlist, client, libraryRevision, columns == 1, Modifier.weight(1f)) { open(playlist) }
                            }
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
        if (importing) {
            LibraryImportSheet(
                initialProvider = catalog.provider,
                client = client,
                model = model,
                onBind = onBind,
                onImported = { playlist ->
                    form = null
                    listRevision++
                    open(playlist)
                },
                onDismiss = { changed ->
                    form = null
                    if (changed) listRevision++
                }
            )
        } else {
            val target = requireNotNull(effectiveSource)
            PlaylistForm(false, close = { changed ->
                form = null
                if (changed) listRevision++
            }, open = { playlist ->
                form = null
                open(playlist)
            }) { value, _ ->
                ImportedPlaylist(client.create(provider, target, value), 0)
            }
        }
    }
}

@Composable
private fun PlaylistCard(playlist: CloudPlaylist, client: LibraryClient, revision: Int,
    compact: Boolean, modifier: Modifier, open: () -> Unit) {
    var missing by remember(playlist.cover) { mutableStateOf(playlist.cover.isBlank()) }
    val alternate by produceState("", playlist, missing) {
        value = ""
        if (missing && playlist.trackCount != 0) {
            kotlinx.coroutines.delay(120) // Avoid requests for rows flung past before they settle.
            value = try { client.previewArtwork(playlist, revision) } catch (_: ApiError) { "" }
        }
    }
    val metadata = listOfNotNull(playlist.sourceLabel, playlist.trackCount?.let { "$it 首" },
        if (playlist.shared) "已分享" else null).joinToString(" · ")
    val cover: @Composable (Dp) -> Unit = { size ->
        Box(Modifier.size(size).clip(RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            if (!missing || alternate.isNotBlank()) {
                Cover(if (missing) alternate else playlist.cover, size, onFailure = { missing = true })
            } else {
                val colors = MaterialTheme.colorScheme
                Box(Modifier.matchParentSize().background(Brush.linearGradient(
                    listOf(colors.primaryContainer, colors.tertiaryContainer))))
                Icon(painterResource(if (playlist.liked) R.drawable.ic_heart_filled else R.drawable.ic_library),
                    null, Modifier.size(size * .36f), tint = colors.onPrimaryContainer)
            }
            if (!compact && playlist.trackCount != null) {
                Surface(Modifier.align(Alignment.BottomEnd).padding(7.dp), shape = CircleShape,
                    color = Color.Black.copy(alpha = .62f), contentColor = Color.White) {
                    Text("${playlist.trackCount} 首", Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
    val card = modifier.clip(RoundedCornerShape(18.dp)).helpClickable(ApiTopic.PLAYLIST_DETAIL, onClick = open)
    if (compact) {
        Row(card.padding(6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            cover(64.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(playlist.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(metadata, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(painterResource(R.drawable.ic_chevron), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else BoxWithConstraints(card.padding(4.dp)) {
        val side = maxWidth
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            cover(side)
            Text(playlist.name, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall)
            Text(if (playlist.shared) "${playlist.sourceLabel} · 已分享" else playlist.sourceLabel,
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
