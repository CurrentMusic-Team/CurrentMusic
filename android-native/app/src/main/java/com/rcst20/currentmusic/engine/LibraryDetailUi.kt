package com.rcst20.currentmusic.engine

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun CloudDetailPage(playlist: CloudPlaylist, model: EngineViewModel, actions: (Track) -> Unit,
    deleted: () -> Unit, login: () -> Unit) {
    val account by model.account.collectAsStateWithLifecycle()
    val client = remember(account.revision) { model.libraryClient() }
    var details by remember(playlist.id, playlist.sharedView, client) { mutableStateOf(playlist) }
    var edit by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var managing by remember(playlist.id) { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var remove by remember { mutableStateOf(false) }
    var order by remember { mutableStateOf<CloudPlaylistDetail?>(null) }
    val preparation = rememberLibraryMutation()
    val pages = libraryPages(listOf(playlist.id, playlist.sharedView, client), Track::key) { offset ->
        val response = client.detail(playlist, offset)
        if (offset > 0 && details.version != response.playlist.version)
            throw ApiError(409, "revision_conflict", null, "歌单已在其他设备修改，请刷新后继续")
        details = response.playlist
        response.tracks
    }
    val cover = details.cover.ifBlank { playlist.cover }
    val alternate = remember(cover, pages.rows) { pages.rows.firstArtwork(cover) }
    val ready = !pages.busy && pages.error == null && !preparation.busy
    val now by model.now.collectAsStateWithLifecycle()
    var filter by remember(playlist.id) { mutableStateOf("") }
    var viewOrder by remember(playlist.id) { mutableStateOf(PlaylistViewOrder.ORIGINAL) }
    val scroll = rememberLazyListState()
    var target by remember(playlist.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(pages, filter.isNotBlank(), viewOrder, target, pages.next, pages.busy, pages.error) {
        if (!pages.busy && pages.error == null && (filter.isNotBlank() || viewOrder != PlaylistViewOrder.ORIGINAL || target != null)) pages.more()
    }
    val visibleRows = remember(pages.rows, filter, viewOrder) { presentPlaylist(pages.rows, filter, viewOrder) }
    val refresh = { selected = emptySet(); selecting = false; preparation.reset(); pages.refresh() }
    val saved: (CloudPlaylist) -> Unit = { result ->
        details = result; edit = false; sharing = false; order = null; refresh()
    }
    val shell = LocalShellPadding.current
    val reduced = LocalReducedMotion.current
    val actionControls: @Composable (Modifier) -> Unit = { mod ->
        Column(mod.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(listOfNotNull(details.sourceLabel, details.trackCount?.let { "$it 首" },
                if (details.sharedView) "他人分享 · 只读" else if (!details.canEdit) "只读歌单" else null).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { if (account.user == null) login() else preparation.run {
                    val complete = client.allTracks(details)
                    val ordered = presentPlaylist(complete.tracks.items, filter, viewOrder)
                    if (ordered.isNotEmpty()) model.chooseFrom(ordered.first(), ordered)
                    if (ordered.isEmpty()) "暂无匹配曲目" else null
                } }, enabled = ready && pages.rows.isNotEmpty(), modifier = Modifier.apiHelp(ApiTopic.PLAYBACK)) {
                    ActionLabel(if (account.user == null) R.drawable.ic_login else R.drawable.ic_play,
                        if (account.user == null) "登录后播放" else if (filter.isBlank()) "播放全部" else "播放筛选结果")
                }
                if (now.track != null) TextButton(onClick = {
                    filter = ""
                    target = now.track?.key
                }) { Text("定位当前") }
                TextButton(onClick = refresh, enabled = !pages.busy && !preparation.busy,
                    modifier = Modifier.apiHelp(ApiTopic.PLAYLIST_DETAIL)) { ActionLabel(R.drawable.ic_refresh, "刷新") }
                if (details.canEdit) {
                    TextButton(onClick = { managing = !managing; if (!managing) { selecting = false; selected = emptySet() } }) { Text(if (managing) "收起管理" else "管理") }
                }
            }
            if (details.canEdit && managing) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { edit = true }, enabled = ready, modifier = Modifier.apiHelp(ApiTopic.EDIT_PLAYLIST)) {
                        ActionLabel(R.drawable.ic_more, "编辑资料")
                    }
                    TextButton(onClick = { selecting = !selecting; selected = emptySet() }, enabled = ready,
                        modifier = Modifier.apiHelp(ApiTopic.REMOVE_TRACKS)) { ActionLabel(R.drawable.ic_clear, if (selecting) "结束多选" else "批量移除") }
                    TextButton(onClick = { preparation.run {
                        val complete = client.allTracks(details)
                        if (!complete.playlist.canEdit) throw ApiError(403, "not_editable", null, "歌单已变为只读")
                        order = complete; null
                    } }, enabled = ready && pages.rows.isNotEmpty(), modifier = Modifier.apiHelp(ApiTopic.ORDER_PLAYLIST)) {
                        ActionLabel(R.drawable.ic_library, "调整曲序")
                    }
                    if (details.aggregate) TextButton(onClick = { sharing = true }, enabled = ready,
                        modifier = Modifier.apiHelp(ApiTopic.SHARE_PLAYLIST)) { ActionLabel(R.drawable.ic_link, if (details.shared) "分享管理" else "开启分享") }
                    TextButton(onClick = { delete = true }, enabled = ready, modifier = Modifier.apiHelp(ApiTopic.DELETE_PLAYLIST)) {
                        ActionLabel(R.drawable.ic_clear, "删除歌单")
                    }
                }
            }
            LibraryMutationMessage(preparation, refresh)
            PlaylistViewControls(filter, { filter = it }, viewOrder, { viewOrder = it }, pages.rows.size,
                pages.next == null && !pages.busy)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wideSplit = maxWidth >= 680.dp
        LaunchedEffect(target, visibleRows, pages.busy, pages.next) {
            val key = target ?: return@LaunchedEffect
            val index = visibleRows.indexOfFirst { it.key == key }
            if (index >= 0) {
                val offset = (if (wideSplit) 0 else 2) + (if (selecting) 1 else 0)
                scroll.animateScrollToItem(index + offset)
                target = null
            } else if (pages.next == null && !pages.busy) target = null
        }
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
                    CoverHeader(details.name, details.description.ifBlank { details.sourceLabel }, cover, fallback = alternate)
                    actionControls(Modifier.padding(horizontal = 16.dp))
                }
                LazyColumn(
                    Modifier.weight(1f).fillMaxHeight(), state = scroll,
                    contentPadding = PaddingValues(top = shell.calculateTopPadding() + 6.dp, bottom = shell.calculateBottomPadding() + 24.dp)
                ) {
                    if (selecting && details.canEdit) item {
                        GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Column(Modifier.padding(12.dp)) {
                                Text("已选 ${selected.size} / 50 首", style = MaterialTheme.typography.titleSmall)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = { selected = pages.rows.take(50).map { it.key }.toSet() }, enabled = ready,
                                        modifier = Modifier.apiHelp(ApiTopic.REMOVE_TRACKS)) { Text("选择已加载前 50 首") }
                                    TextButton(onClick = { selected = emptySet() }, enabled = ready,
                                        modifier = Modifier.apiHelp(ApiTopic.REMOVE_TRACKS)) { Text("清除选择") }
                                    TextButton(onClick = { remove = true }, enabled = ready && selected.isNotEmpty(),
                                        modifier = Modifier.apiHelp(ApiTopic.REMOVE_TRACKS)) { ActionLabel(R.drawable.ic_clear, "移除所选") }
                                }
                            }
                        }
                    }
                    itemsIndexed(visibleRows, key = { _, track -> track.key }) { index, track ->
                        if (selecting && details.canEdit) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).glassCard()
                                .helpClickable(ApiTopic.REMOVE_TRACKS) {
                                    if (ready) selected = if (track.key in selected) selected - track.key
                                        else if (selected.size < 50) selected + track.key else selected
                                }.padding(8.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Checkbox(track.key in selected, onCheckedChange = { checked ->
                                    selected = if (!checked) selected - track.key else if (selected.size < 50) selected + track.key else selected
                                }, enabled = ready && (track.key in selected || selected.size < 50), modifier = Modifier.apiHelp(ApiTopic.REMOVE_TRACKS))
                                Cover(track.artwork, 40.dp)
                                Column(Modifier.weight(1f)) {
                                    Text(track.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(track.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        } else PlaylistSongRow(track, index + 1, now.track?.key == track.key,
                            { if (account.user == null) login() else model.chooseFrom(track, visibleRows) }, actions)
                    }
                    item { LibraryFeedback(pages, "歌单暂无曲目", if (details.sharedView) ApiTopic.SHARE_PLAYLIST else ApiTopic.PLAYLIST_DETAIL) }
                }
            }
        } else {
            val listState = scroll
            val headerScrollPx by remember(listState) {
                derivedStateOf {
                    if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else 600f
                }
            }
            val barStuck by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex >= 1 } }
            val stickyTopPad by animateDpAsState(
                targetValue = if (barStuck) shell.calculateTopPadding() else 0.dp,
                animationSpec = EngineMotion.decelTween(EngineMotion.DurationTab, reduced),
                label = "cloud-sticky-top"
            )
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = shellContentPadding(extraTop = 4.dp, extraBottom = 24.dp)
            ) {
                item(key = "cover") {
                    Box(Modifier.clipToBounds().graphicsLayer {
                        if (!reduced) {
                            translationY = headerScrollPx * 0.22f
                            alpha = (1f - headerScrollPx / 520f).coerceIn(0.4f, 1f)
                        }
                    }) {
                        CoverHeader(details.name, details.description.ifBlank { details.sourceLabel }, cover, fallback = alternate)
                    }
                }
                item(key = "actions") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background.copy(alpha = if (barStuck) 0.95f else 0f))
                            .padding(top = stickyTopPad, bottom = 6.dp)
                    ) {
                        actionControls(Modifier.padding(horizontal = 16.dp))
                        if (barStuck) HorizontalDivider(Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .24f))
                    }
                }
                if (selecting && details.canEdit) item {
                    GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Column(Modifier.padding(12.dp)) {
                            Text("已选 ${selected.size} / 50 首", style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { selected = pages.rows.take(50).map { it.key }.toSet() }, enabled = ready,
                                    modifier = Modifier.apiHelp(ApiTopic.REMOVE_TRACKS)) { Text("选择已加载前 50 首") }
                                TextButton(onClick = { selected = emptySet() }, enabled = ready,
                                    modifier = Modifier.apiHelp(ApiTopic.REMOVE_TRACKS)) { Text("清除选择") }
                                TextButton(onClick = { remove = true }, enabled = ready && selected.isNotEmpty(),
                                    modifier = Modifier.apiHelp(ApiTopic.REMOVE_TRACKS)) { ActionLabel(R.drawable.ic_clear, "移除所选") }
                            }
                        }
                    }
                }
                itemsIndexed(visibleRows, key = { _, track -> track.key }) { index, track ->
                    if (selecting && details.canEdit) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).glassCard()
                            .helpClickable(ApiTopic.REMOVE_TRACKS) {
                                if (ready) selected = if (track.key in selected) selected - track.key
                                    else if (selected.size < 50) selected + track.key else selected
                            }.padding(8.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Checkbox(track.key in selected, onCheckedChange = { checked ->
                                selected = if (!checked) selected - track.key else if (selected.size < 50) selected + track.key else selected
                            }, enabled = ready && (track.key in selected || selected.size < 50), modifier = Modifier.apiHelp(ApiTopic.REMOVE_TRACKS))
                            Cover(track.artwork, 40.dp)
                            Column(Modifier.weight(1f)) {
                                Text(track.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(track.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    } else PlaylistSongRow(track, index + 1, now.track?.key == track.key,
                        { if (account.user == null) login() else model.chooseFrom(track, visibleRows) }, actions)
                }
                item { LibraryFeedback(pages, "歌单暂无曲目", if (details.sharedView) ApiTopic.SHARE_PLAYLIST else ApiTopic.PLAYLIST_DETAIL) }
            }
        }
    }
    if (edit) EditPlaylistDialog(details, client, { edit = false }, refresh, saved)
    if (delete) LibraryConfirmDialog("删除歌单？", "将删除「${details.name}」及其曲序，此操作无法撤销。不会删除音乐平台上的歌曲文件。",
        ApiTopic.DELETE_PLAYLIST, { delete = false }, refresh) { client.delete(details); deleted() }
    if (remove) LibraryConfirmDialog("移除 ${selected.size} 首曲目？", "从此歌单移除所选曲目，不影响其他歌单和收藏。",
        ApiTopic.REMOVE_TRACKS, { remove = false }, refresh) {
        details = client.remove(details, pages.rows.filter { it.key in selected }); refresh()
    }
    if (sharing) PlaylistShareDialog(details, client, { sharing = false }, refresh, saved)
    order?.let { snapshot -> PlaylistOrderSheet(snapshot, client, { order = null }, refresh, saved) }
}
