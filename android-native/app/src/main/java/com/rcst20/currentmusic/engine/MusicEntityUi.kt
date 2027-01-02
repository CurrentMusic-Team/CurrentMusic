package com.rcst20.currentmusic.engine

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun ArtistDetailPage(
    entry: CatalogEntry,
    model: EngineViewModel,
    open: (CatalogEntry) -> Unit,
    actions: (Track) -> Unit,
    login: () -> Unit
) {
    val account by model.account.collectAsStateWithLifecycle()
    val now by model.now.collectAsStateWithLifecycle()
    val catalog = remember(account.revision) { model.musicCatalog() }
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable(entry.id) { mutableStateOf("热门歌曲") }
    var retry by remember(entry.id) { mutableIntStateOf(0) }
    var followedOverride by remember(entry.id, account.revision) { mutableStateOf<Boolean?>(null) }
    var followBusy by remember(entry.id) { mutableStateOf(false) }
    var feedback by remember(entry.id) { mutableStateOf<String?>(null) }

    val profileState = Load(entry.id to account.revision, retry) { catalog.artistProfile(entry.id) }
    var songPages by remember(entry.id) { mutableIntStateOf(1) }
    val songsState = Load(entry.id to songPages, retry) { loadPages(songPages) { model.detail(entry, it) } }
    var albumOffset by remember(entry.id) { mutableIntStateOf(0) }
    var albumRows by remember(entry.id) { mutableStateOf(emptyList<CatalogEntry>()) }
    var albumNext by remember(entry.id) { mutableStateOf<Int?>(null) }
    var albumBusy by remember(entry.id) { mutableStateOf(false) }
    var albumError by remember(entry.id) { mutableStateOf<String?>(null) }

    var mvOffset by remember(entry.id) { mutableIntStateOf(0) }
    var mvRows by remember(entry.id) { mutableStateOf(emptyList<CatalogEntry>()) }
    var mvNext by remember(entry.id) { mutableStateOf<Int?>(null) }
    var mvBusy by remember(entry.id) { mutableStateOf(false) }
    var mvError by remember(entry.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(tab, entry.id, albumOffset, retry) {
        if (tab != "专辑") return@LaunchedEffect
        albumBusy = true; albumError = null
        try {
            val page = catalog.artistAlbums(entry.id, albumOffset)
            albumRows = if (albumOffset == 0) page.items else (albumRows + page.items).distinctBy { it.id }
            albumNext = page.next
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { albumError = e.message ?: "专辑加载失败" }
        finally { albumBusy = false }
    }
    LaunchedEffect(tab, entry.id, mvOffset, retry) {
        if (tab != "MV") return@LaunchedEffect
        mvBusy = true; mvError = null
        try {
            val page = catalog.artistMvs(entry.id, mvOffset)
            mvRows = if (mvOffset == 0) page.items else (mvRows + page.items).distinctBy { it.id }
            mvNext = page.next
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { mvError = e.message ?: "MV 加载失败" }
        finally { mvBusy = false }
    }

    val profile = profileState.data
    val followed = followedOverride ?: profile?.followed == true
    val pagePad = enginePagePadding()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize(),
            contentPadding = shellContentPadding(horizontal = pagePad, extraTop = 10.dp, extraBottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "header") {
                CtSurfaceCard(shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Cover(profile?.avatar?.ifBlank { entry.artwork } ?: entry.artwork, 80.dp, shape = CircleShape)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(profile?.name?.ifBlank { entry.name } ?: entry.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if ((profile?.fansCount ?: 0) > 0) {
                                    Text("${profile?.fansCount} 位关注者", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    val songs = songsState.data?.items.orEmpty()
                                    if (songs.isNotEmpty()) model.chooseFrom(songs.first(), songs)
                                },
                                enabled = !songsState.data?.items.isNullOrEmpty(),
                                shape = CircleShape,
                                modifier = Modifier.weight(1f).heightIn(min = EngineSpacing.MinTouchTarget)
                            ) {
                                Icon(painterResource(R.drawable.ic_play), null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("播放热门")
                            }
                            FilledTonalButton(
                                enabled = !followBusy,
                                onClick = {
                                    if (account.user == null) { login(); return@FilledTonalButton }
                                    val target = !followed
                                    followBusy = true
                                    feedback = null
                                    followedOverride = target
                                    scope.launch {
                                        try {
                                            catalog.setArtistFollow(
                                                entry.id, target,
                                                profile?.name?.ifBlank { entry.name } ?: entry.name,
                                                profile?.avatar?.ifBlank { entry.artwork } ?: entry.artwork
                                            )
                                            feedback = if (target) "已关注歌手" else "已取消关注"
                                        } catch (e: CancellationException) { throw e }
                                        catch (e: Exception) {
                                            followedOverride = !target
                                            feedback = e.message ?: "关注状态更新失败"
                                        } finally { followBusy = false }
                                    }
                                },
                                shape = CircleShape,
                                modifier = Modifier.heightIn(min = EngineSpacing.MinTouchTarget)
                            ) {
                                Icon(painterResource(if (followed) R.drawable.ic_heart_filled else R.drawable.ic_heart), null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (followed) "已关注" else "关注")
                            }
                        }
                        feedback?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
            item(key = "tabs") {
                CtTabs(listOf("热门歌曲", "专辑", "MV", "简介"), tab) { tab = it }
            }
            when (tab) {
                "热门歌曲" -> {
                    if (songsState.pending || songsState.error != null) item { LoadNotice(songsState.pending, songsState.error) { retry++ } }
                    songsState.data?.let { page ->
                        itemsIndexed(page.items, key = { _, t -> t.key }) { idx, track ->
                            PlaylistSongRow(track, idx + 1, now.track?.key == track.key, { model.chooseFrom(track, page.items) }, actions)
                        }
                        if (page.next != null) item { MoreButton { songPages++ } }
                    }
                }
                "专辑" -> {
                    if (albumBusy && albumRows.isEmpty()) item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                    albumError?.let { msg -> item { CtMessage(msg, error = true) { retry++ } } }
                    items(albumRows, key = { "al:${it.id}" }) { album -> CatalogRow(album, open) }
                    if (!albumBusy && albumRows.isEmpty() && albumError == null) item { CtEmptyState(R.drawable.ic_disc, "暂无专辑", "上游未返回该歌手的专辑列表。") }
                    if (albumNext != null) item { MoreButton { albumOffset = albumNext ?: albumOffset } }
                }
                "MV" -> {
                    if (mvBusy && mvRows.isEmpty()) item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                    mvError?.let { msg -> item { CtMessage(msg, error = true) { retry++ } } }
                    items(mvRows, key = { "mv:${it.id}" }) { mv -> CatalogRow(mv, open) }
                    if (!mvBusy && mvRows.isEmpty() && mvError == null) item { CtEmptyState(R.drawable.ic_tv, "暂无 MV", "上游未返回该歌手的 MV。") }
                    if (mvNext != null) item { MoreButton { mvOffset = mvNext ?: mvOffset } }
                }
                else -> {
                    item(key = "bio") {
                        val brief = profile?.briefDesc.orEmpty()
                        val sections = profile?.sections.orEmpty()
                        if (brief.isBlank() && sections.isEmpty()) {
                            CtEmptyState(R.drawable.ic_book, "暂无简介", "上游未提供该歌手的详细介绍。")
                        } else {
                            CtSurfaceCard {
                                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    if (brief.isNotBlank()) CtExpandableText(brief, collapsedLines = 6)
                                    sections.forEach { (ti, txt) ->
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            if (ti.isNotBlank()) Text(ti, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                            if (txt.isNotBlank()) CtExpandableText(txt, collapsedLines = 5)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AlbumDetailPage(
    entry: CatalogEntry,
    model: EngineViewModel,
    open: (CatalogEntry) -> Unit,
    actions: (Track) -> Unit,
    login: () -> Unit
) {
    val account by model.account.collectAsStateWithLifecycle()
    val now by model.now.collectAsStateWithLifecycle()
    val catalog = remember(account.revision) { model.musicCatalog() }
    val scope = rememberCoroutineScope()
    var retry by remember(entry.id) { mutableIntStateOf(0) }
    var collectedOverride by remember(entry.id, account.revision) { mutableStateOf<Boolean?>(null) }
    var busy by remember(entry.id) { mutableStateOf(false) }
    var comments by remember(entry.id) { mutableStateOf(false) }
    var feedback by remember(entry.id) { mutableStateOf<String?>(null) }

    val state = Load(entry.id to account.revision, retry) { catalog.albumDetail(entry.id) }
    val album = state.data
    val collected = collectedOverride ?: album?.collected == true
    val dateLabel = remember(album?.publishTime) {
        val ts = album?.publishTime ?: 0L
        if (ts > 0L) SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(ts)) else ""
    }
    val pagePad = enginePagePadding()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize(),
            contentPadding = shellContentPadding(horizontal = pagePad, extraTop = 10.dp, extraBottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "header") {
                CtSurfaceCard(shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Cover(album?.cover?.ifBlank { entry.artwork } ?: entry.artwork, 96.dp, shape = RoundedCornerShape(14.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(album?.name?.ifBlank { entry.name } ?: entry.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (!album?.artistName.isNullOrBlank()) {
                                    Text(
                                        album!!.artistName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.clickable(enabled = album.artistId.isNotBlank()) {
                                            open(CatalogEntry(Provider.NETEASE, Category.ARTIST, album.artistId, album.artistName, "", ""))
                                        }
                                    )
                                }
                                val meta = listOf(dateLabel, album?.company.orEmpty(), album?.tracks?.size?.takeIf { it > 0 }?.let { "$it 首" }.orEmpty())
                                    .filter(String::isNotBlank).joinToString(" · ")
                                if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val tracks = album?.tracks.orEmpty()
                                    if (tracks.isNotEmpty()) model.chooseFrom(tracks.first(), tracks)
                                },
                                enabled = !album?.tracks.isNullOrEmpty(),
                                shape = CircleShape,
                                modifier = Modifier.weight(1f).heightIn(min = EngineSpacing.MinTouchTarget)
                            ) {
                                Icon(painterResource(R.drawable.ic_play), null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("播放全部")
                            }
                            FilledTonalButton(
                                enabled = !busy && album != null,
                                onClick = {
                                    if (account.user == null) { login(); return@FilledTonalButton }
                                    val target = !collected
                                    busy = true; feedback = null; collectedOverride = target
                                    scope.launch {
                                        try {
                                            collectedOverride = catalog.setAlbumCollected(entry.id, target, album!!.name, album.cover)
                                            feedback = if (collectedOverride == true) "已收藏专辑" else "已取消收藏"
                                        } catch (e: CancellationException) { throw e }
                                        catch (e: Exception) {
                                            collectedOverride = !target
                                            feedback = e.message ?: "收藏状态更新失败"
                                        } finally { busy = false }
                                    }
                                },
                                shape = CircleShape,
                                modifier = Modifier.heightIn(min = EngineSpacing.MinTouchTarget)
                            ) {
                                Icon(painterResource(if (collected) R.drawable.ic_heart_filled else R.drawable.ic_heart), null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (collected) "已收藏" else "收藏")
                            }
                            FilledTonalIconButton(
                                onClick = { comments = true },
                                modifier = Modifier.size(EngineSpacing.MinTouchTarget)
                            ) {
                                Icon(painterResource(R.drawable.ic_messages), "专辑评论")
                            }
                        }
                        feedback?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
            if (state.pending || state.error != null) item { LoadNotice(state.pending, state.error) { retry++ } }
            album?.description?.takeIf(String::isNotBlank)?.let { desc ->
                item(key = "desc") {
                    CtSurfaceCard {
                        Box(Modifier.padding(16.dp)) { CtExpandableText(desc, collapsedLines = 4) }
                    }
                }
            }
            itemsIndexed(album?.tracks.orEmpty(), key = { _, t -> t.key }) { idx, track ->
                PlaylistSongRow(track, idx + 1, now.track?.key == track.key, { model.chooseFrom(track, album!!.tracks) }, actions)
            }
        }
    }
    if (comments) MusicCommentsSheet(album?.name?.ifBlank { entry.name } ?: entry.name, 3, entry.id, model, account, login) { comments = false }
}

@Composable
internal fun StyleDetailPage(
    entry: CatalogEntry,
    model: EngineViewModel,
    open: (CatalogEntry) -> Unit,
    actions: (Track) -> Unit
) {
    val account by model.account.collectAsStateWithLifecycle()
    val catalog = remember(account.revision) { model.musicCatalog() }
    val tagId = entry.id.removePrefix("style:")
    var tab by rememberSaveable(entry.id) { mutableStateOf("歌曲") }
    var songPages by remember(entry.id) { mutableIntStateOf(1) }
    var retry by remember(entry.id) { mutableIntStateOf(0) }
    val songsState = Load(entry.id to songPages, retry) { loadPages(songPages) { model.detail(entry, it) } }
    val kind = when (tab) {
        "歌单" -> "playlist"
        "歌手" -> "artist"
        "专辑" -> "album"
        else -> "song"
    }
    var cardCursor by remember(kind, entry.id) { mutableIntStateOf(0) }
    var cardRows by remember(kind, entry.id) { mutableStateOf(emptyList<CatalogEntry>()) }
    var cardNext by remember(kind, entry.id) { mutableStateOf<Int?>(null) }
    var cardBusy by remember(kind, entry.id) { mutableStateOf(false) }
    var cardError by remember(kind, entry.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(kind, entry.id, cardCursor, retry) {
        if (kind == "song") return@LaunchedEffect
        cardBusy = true; cardError = null
        try {
            val page = catalog.styleEntries(tagId, kind, cardCursor)
            cardRows = if (cardCursor == 0) page.items else (cardRows + page.items).distinctBy { it.id }
            cardNext = page.next
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { cardError = e.message ?: "曲风内容加载失败" }
        finally { cardBusy = false }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize(),
            contentPadding = shellContentPadding(horizontal = enginePagePadding(), extraTop = 10.dp, extraBottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "title") {
                CtSurfaceCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(entry.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        if (entry.description.isNotBlank()) Text(entry.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item(key = "tabs") { CtTabs(listOf("歌曲", "歌单", "歌手", "专辑"), tab) { tab = it } }
            if (kind == "song") {
                if (songsState.pending || songsState.error != null) item { LoadNotice(songsState.pending, songsState.error) { retry++ } }
                songsState.data?.let { page ->
                    items(page.items, key = Track::key) { track ->
                        TrackRow(track, { model.chooseFrom(track, page.items) }, actions)
                    }
                    if (page.next != null) item { MoreButton { songPages++ } }
                }
            } else {
                if (cardBusy && cardRows.isEmpty()) item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                cardError?.let { msg -> item { CtMessage(msg, error = true) { retry++ } } }
                items(cardRows, key = { "$kind:${it.id}" }) { item -> CatalogRow(item, open) }
                if (!cardBusy && cardRows.isEmpty() && cardError == null) item { CtEmptyState(R.drawable.ic_explore, "暂无内容", "当前曲风分类暂未返回条目。") }
                if (cardNext != null) item { MoreButton { cardCursor = cardNext ?: cardCursor } }
            }
        }
    }
}

@Composable
internal fun SongDetailSheet(
    track: Track,
    model: EngineViewModel,
    onComments: () -> Unit,
    onDismiss: () -> Unit
) {
    val account by model.account.collectAsStateWithLifecycle()
    val catalog = remember(account.revision) { model.musicCatalog() }
    var retry by remember(track.key) { mutableIntStateOf(0) }
    val state = Load(track.key, retry) { catalog.songWiki(track) }
    val info = state.data
    GlassSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            Modifier.fillMaxWidth().heightIn(max = 600.dp),
            contentPadding = PaddingValues(horizontal = CtDimens.Page, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "head") {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(track.artwork, 64.dp, shape = RoundedCornerShape(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(track.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(listOf(track.artist, track.album).filter(String::isNotBlank).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                    }
                    if (track.provider == Provider.NETEASE) {
                        FilledTonalIconButton(onClick = { onDismiss(); onComments() }, modifier = Modifier.size(EngineSpacing.MinTouchTarget)) {
                            Icon(painterResource(R.drawable.ic_messages), "评论")
                        }
                    }
                }
            }
            if (state.pending) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.error?.let { msg -> item { CtMessage(msg, error = true) { retry++ } } }
            if (info != null && info.facts.isNotEmpty()) {
                item(key = "facts") {
                    CtSurfaceCard {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("歌曲百科", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            info.facts.forEach { (k, v) ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(k, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.widthIn(min = 64.dp))
                                    Text(v, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
            if (info != null && info.similarSongs.isNotEmpty()) {
                item(key = "simi-title") { CtSectionHeader("相似歌曲") }
                items(info.similarSongs, key = { "simi:${it.key}" }) { simi ->
                    CtSurfaceCard(onClick = { model.chooseFrom(simi, info.similarSongs); onDismiss() }, shape = RoundedCornerShape(14.dp)) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Cover(simi.artwork, 42.dp, shape = RoundedCornerShape(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(simi.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(simi.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                            Icon(painterResource(R.drawable.ic_play), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }
}
