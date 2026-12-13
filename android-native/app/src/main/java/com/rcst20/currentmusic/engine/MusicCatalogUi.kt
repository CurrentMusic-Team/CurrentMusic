@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.rcst20.currentmusic.engine

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.launch

@Composable
internal fun PlaylistDirectory(model: EngineViewModel, open: (CatalogEntry) -> Unit, back: () -> Unit) {
    val account by model.account.collectAsStateWithLifecycle()
    val client = remember(account.revision) { model.musicCatalog() }
    var tab by rememberSaveable { mutableStateOf("分类") }
    var tag by rememberSaveable { mutableStateOf("全部") }
    var retry by remember { mutableIntStateOf(0) }
    val tags = Load(client to tab, retry) { client.tags(tab) }
    val pages = libraryPages(listOf(client, tab, tag), CatalogEntry::id) { offset ->
        client.directory(tab, tag, offset)
    }
    val shell = LocalShellPadding.current
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = back) { Text("‹ 返回") }
            Text("歌单广场", style = MaterialTheme.typography.titleLarge)
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf("分类", "热门", "精品", "收藏")) { option ->
                FilterChip(tab == option, { tab = option; tag = "全部" }, { Text(option) })
            }
        }
        if (tab != "收藏") key(tab) {
            if (tags.error != null) TextButton(onClick = { retry++ }) { Text("重新加载分类") }
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(tags.data.orEmpty()) { name ->
                    SuggestionChip({ tag = name }, { Text(if (tag == name) "✓ $name" else name) })
                }
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val columns = (maxWidth / 148.dp).toInt().coerceIn(2, 6)
            key(tab, tag) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(
                    start = 12.dp, end = 12.dp, bottom = shell.calculateBottomPadding() + 20.dp)) {
                    items(pages.rows.chunked(columns), key = { it.first().id }) { group ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            group.forEach { card -> DiscoveryCard(card, Modifier.weight(1f), open) }
                            repeat(columns - group.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    item { LibraryFeedback(pages, if (tab == "收藏") "暂无收藏，需绑定网易云账号" else "暂无歌单", ApiTopic.DISCOVER) }
                }
            }
        }
    }
}

@Composable
internal fun PublicPlaylistPage(entry: CatalogEntry, model: EngineViewModel, actions: (Track) -> Unit, login: () -> Unit) {
    val account by model.account.collectAsStateWithLifecycle()
    val client = remember(account.revision) { model.musicCatalog() }
    var retry by remember(entry) { mutableIntStateOf(0) }
    val source = Load(client to entry.id, retry) { client.snapshot(entry) }
    val snapshot = source.data
    if (snapshot == null) {
        Column(Modifier.fillMaxSize().padding(shellContentPadding())) {
            CoverHeader(entry.name, entry.description, entry.artwork)
            LoadNotice(source.pending, source.error) { retry++ }
        }
        return
    }
    key(client, entry.id, retry) {
        PlaylistBody(snapshot, client, model, actions, login, account) { retry++ }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaylistBody(snapshot: PlaylistSnapshot, client: MusicCatalog, model: EngineViewModel,
    actions: (Track) -> Unit, login: () -> Unit, account: AccountState, reload: () -> Unit) {
    val entry = snapshot.entry
    val context = LocalContext.current
    val now by model.now.collectAsStateWithLifecycle()
    val pages = libraryPages(snapshot, Track::key) { client.songs(snapshot, it) }
    var filter by rememberSaveable { mutableStateOf("") }
    var order by rememberSaveable { mutableStateOf(PlaylistViewOrder.ORIGINAL) }
    var comments by rememberSaveable { mutableStateOf(false) }
    val mutation = rememberLibraryMutation()
    var saved by remember { mutableStateOf<Boolean?>(null) }
    var collectionError by remember { mutableStateOf<String?>(null) }
    var check by remember { mutableIntStateOf(0) }
    LaunchedEffect(check) {
        if (account.user != null) try {
            saved = client.collected(entry)
            collectionError = null
        } catch (e: ApiError) { collectionError = e.message }
    }
    val visible = remember(pages.rows, filter, order) { presentPlaylist(pages.rows, filter, order) }
    val alternate = remember(entry.artwork, pages.rows) { pages.rows.firstArtwork(entry.artwork) }
    val activeIndex = visible.indexOfFirst { it.key == now.track?.key }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val shell = LocalShellPadding.current
    var loadAll by remember { mutableStateOf(false) }
    var playWhenLoaded by remember { mutableStateOf(false) }
    val complete = pages.next == null && !pages.busy && pages.error == null
    LaunchedEffect(pages.next, pages.busy, pages.error, loadAll, filter.isNotBlank(), order, playWhenLoaded) {
        if (pages.busy) return@LaunchedEffect
        if (pages.error != null) { playWhenLoaded = false; return@LaunchedEffect }
        if (complete && playWhenLoaded) {
            playWhenLoaded = false
            visible.firstOrNull()?.let { model.chooseFrom(it, visible) }
        } else if (!complete && (playWhenLoaded || loadAll || filter.isNotBlank() || order != PlaylistViewOrder.ORIGINAL)) {
            pages.more()
        }
    }
    if (comments) MusicCommentsSheet(entry.name, 2, entry.id, model, account, login) { comments = false }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 680.dp
        val headerWidth = minOf(maxWidth * 0.41f, 384.dp)
        val header: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth()) {
                CoverHeader(entry.name, listOf(snapshot.creator, entry.description).filter { it.isNotBlank() }.joinToString(" · "), entry.artwork, fallback = alternate)
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text("${snapshot.total} 首 · ${snapshot.saves} 次收藏", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = {
                            if (account.user == null) login() else if (saved == null) check++
                            else mutation.run {
                                saved = client.collected(entry, saved != true)
                                if (saved == true) "已收藏到网易云" else "已取消收藏"
                            }
                        }, enabled = !mutation.busy) { Text(when (saved) {
                            true -> "已收藏"
                            false -> "收藏"
                            null -> if (account.user == null) "登录收藏" else "读取收藏状态"
                        }) }
                        TextButton(onClick = { comments = true }) { Text("评论") }
                        TextButton(onClick = {
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, "${entry.name}\nhttps://music.163.com/playlist?id=${entry.id}")
                            context.startActivity(Intent.createChooser(send, "分享歌单"))
                        }) { Text("分享") }
                        TextButton(onClick = reload) { Text("刷新") }
                    }
                    collectionError?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    LibraryMutationMessage(mutation)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = {
                            if (account.user == null) login() else playWhenLoaded = !playWhenLoaded
                        }, enabled = pages.error == null && (visible.isNotEmpty() || !complete)) {
                            Text(if (playWhenLoaded) "取消待播" else if (filter.isBlank()) "播放全部" else "播放筛选结果")
                        }
                        if (activeIndex >= 0) TextButton(onClick = {
                            scope.launch { list.animateScrollToItem(activeIndex + if (wide) 0 else 1) }
                        }) { Text("定位当前") }
                        else if (!complete && !loadAll) TextButton(onClick = { loadAll = true }) { Text("加载全单") }
                    }
                }
                Box(Modifier.padding(horizontal = 16.dp)) {
                    PlaylistViewControls(filter, { filter = it }, order, { order = it }, pages.rows.size, complete)
                }
                if (pages.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (complete && pages.rows.size < snapshot.total)
                    Text("已取得 ${pages.rows.size} 首可用曲目", Modifier.padding(horizontal = 16.dp))
            }
        }
        Row(Modifier.fillMaxSize().padding(shell)) {
            if (wide) Column(Modifier.width(headerWidth).verticalScroll(rememberScrollState())) { header() }
            LazyColumn(Modifier.weight(1f).fillMaxHeight(), state = list, contentPadding = PaddingValues(bottom = 20.dp)) {
                if (!wide) item("header") { header() }
                itemsIndexed(visible, key = { _, song -> song.key }) { index, song ->
                    PlaylistSongRow(song, index + 1, song.key == now.track?.key, {
                        playWhenLoaded = false
                        if (account.user == null) login() else model.chooseFrom(song, visible)
                    }, actions)
                }
                if (complete && visible.isEmpty() && filter.isNotEmpty()) item { Text("未找到匹配曲目", Modifier.padding(20.dp)) }
                item { LibraryFeedback(pages, "歌单暂无可用曲目", ApiTopic.PLAYLIST_DETAIL) }
            }
        }
    }
}

@Composable
internal fun VideoDetail(entry: CatalogEntry, model: EngineViewModel) {
    val id = entry.id.removePrefix("mv:")
    val account by model.account.collectAsStateWithLifecycle()
    val client = remember(account.revision) { model.musicCatalog() }
    var retry by remember(id) { mutableIntStateOf(0) }
    val detail = Load(id to client, retry) { client.video(id) }
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val player = remember(id, client) { ExoPlayer.Builder(context).build() }
    var failed by remember(id) { mutableStateOf(false) }
    DisposableEffect(player, owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) player.pause() }
        owner.lifecycle.addObserver(observer)
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) { failed = true }
            override fun onIsPlayingChanged(isPlaying: Boolean) { if (isPlaying) model.pause() }
        })
        onDispose { owner.lifecycle.removeObserver(observer); player.release() }
    }
    val play = rememberLibraryMutation()
    Column(Modifier.fillMaxSize().padding(LocalShellPadding.current).verticalScroll(rememberScrollState())) {
        val item = detail.data
        if (item == null) LoadNotice(detail.pending, detail.error) { retry++ }
        else {
            CoverHeader(item.title, item.artist, item.cover)
            AndroidView(factory = { PlayerView(it) }, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9),
                update = { it.player = player })
            Button(onClick = {
                play.run {
                    val url = client.videoUrl(id)
                    failed = false
                    model.pause()
                    player.setMediaItem(MediaItem.fromUri(url))
                    player.prepare()
                    player.play()
                    null
                }
            }, enabled = !play.busy, modifier = Modifier.padding(16.dp)) { Text(if (failed) "播放失败，重试" else "播放 MV") }
            LibraryMutationMessage(play)
            Text(item.description, Modifier.padding(16.dp))
        }
    }
}
