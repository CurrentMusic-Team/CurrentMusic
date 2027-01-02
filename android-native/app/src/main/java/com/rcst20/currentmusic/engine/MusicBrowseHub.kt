package com.rcst20.currentmusic.engine

import androidx.activity.compose.BackHandler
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal enum class DiscoverHub(val label: String) {
    ARTISTS("歌手分类"),
    FOLLOWED("我的关注"),
    ALBUMS("新碟上架"),
    RADIO("电台与 FM"),
    KUGOU_PODCAST("酷狗有声节目")
}

@Composable
private fun HubHeader(title: String, back: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = back, modifier = Modifier.size(EngineSpacing.MinTouchTarget)) {
            Icon(painterResource(R.drawable.ic_back), "返回发现")
        }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
    }
}

@Composable
internal fun ArtistsDirectoryPage(model: EngineViewModel, open: (CatalogEntry) -> Unit, back: () -> Unit) {
    BackHandler(onBack = back)
    val account by model.account.collectAsStateWithLifecycle()
    val catalog = remember(account.revision) { model.musicCatalog() }
    val types = remember { linkedMapOf("-1" to "全部", "1" to "男歌手", "2" to "女歌手", "3" to "乐队") }
    val areas = remember { linkedMapOf("-1" to "全部", "7" to "华语", "96" to "欧美", "8" to "日本", "16" to "韩国", "0" to "其他") }
    val initials = remember { linkedMapOf("-1" to "热门") + ('A'..'Z').associate { it.toString() to it.toString() } }
    var type by rememberSaveable { mutableStateOf("-1") }
    var area by rememberSaveable { mutableStateOf("-1") }
    var initial by rememberSaveable { mutableStateOf("-1") }
    var offset by remember(type, area, initial) { mutableIntStateOf(0) }
    var rows by remember(type, area, initial) { mutableStateOf(emptyList<CatalogEntry>()) }
    var next by remember(type, area, initial) { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }

    LaunchedEffect(type, area, initial, offset, retry) {
        busy = true; error = null
        try {
            val page = catalog.artistDirectory(type, area, initial, offset)
            rows = if (offset == 0) page.items else (rows + page.items).distinctBy { it.id }
            next = page.next
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "歌手列表加载失败" }
        finally { busy = false }
    }

    Column(Modifier.fillMaxSize()) {
        HubHeader("歌手分类", back)
        CtFilterRow {
            types.forEach { (id, label) -> CtFilterPill(label, selected = type == id) { type = id } }
        }
        CtFilterRow {
            areas.forEach { (id, label) -> CtFilterPill(label, selected = area == id) { area = id } }
            CtChoiceMenu("首字母", initials, initial) { initial = it }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize(),
                contentPadding = PaddingValues(start = enginePagePadding(), end = enginePagePadding(), top = 10.dp, bottom = LocalShellPadding.current.calculateBottomPadding() + 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (busy && rows.isEmpty()) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                error?.let { msg -> item { CtMessage(msg, error = true) { retry++ } } }
                items(rows, key = { it.id }) { artist -> CatalogRow(artist, open) }
                if (!busy && rows.isEmpty() && error == null) item { CtEmptyState(R.drawable.ic_user, "暂无歌手", "试试更换筛选条件。") }
                if (next != null) item { MoreButton { offset = next ?: offset } }
            }
        }
    }
}

@Composable
internal fun FollowedArtistsPage(model: EngineViewModel, open: (CatalogEntry) -> Unit, login: () -> Unit, back: () -> Unit) {
    BackHandler(onBack = back)
    val account by model.account.collectAsStateWithLifecycle()
    val catalog = remember(account.revision) { model.musicCatalog() }
    var retry by remember { mutableIntStateOf(0) }
    val state = if (account.user != null) Load(account.revision, retry) { catalog.followedArtists() } else null
    Column(Modifier.fillMaxSize()) {
        HubHeader("我的关注", back)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize(),
                contentPadding = PaddingValues(start = enginePagePadding(), end = enginePagePadding(), top = 10.dp, bottom = LocalShellPadding.current.calculateBottomPadding() + 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (account.user == null) {
                    item { CtEmptyState(R.drawable.ic_login, "请先登录", "登录后可查看并管理已关注的网易云歌手。", actionLabel = "去登录", onAction = login) }
                } else if (state != null) {
                    if (state.pending || state.error != null) item { LoadNotice(state.pending, state.error) { retry++ } }
                    items(state.data.orEmpty(), key = { it.id }) { artist -> CatalogRow(artist, open) }
                    if (!state.pending && state.error == null && state.data.isNullOrEmpty()) {
                        item { CtEmptyState(R.drawable.ic_heart, "还没有关注歌手", "在歌手详情页点击关注后，会展示在这里。") }
                    }
                }
            }
        }
    }
}

@Composable
internal fun NewAlbumsPage(model: EngineViewModel, open: (CatalogEntry) -> Unit, back: () -> Unit) {
    BackHandler(onBack = back)
    val account by model.account.collectAsStateWithLifecycle()
    val catalog = remember(account.revision) { model.musicCatalog() }
    val areas = remember { linkedMapOf("ALL" to "全部", "ZH" to "华语", "EA" to "欧美", "KR" to "韩国", "JP" to "日本") }
    var tab by rememberSaveable { mutableStateOf("新碟上架") }
    var area by rememberSaveable { mutableStateOf("ALL") }
    val mode = when (tab) {
        "最新专辑" -> "NEWEST"
        "收藏专辑" -> "SUB"
        else -> "NEW"
    }
    var offset by remember(mode, area) { mutableIntStateOf(0) }
    var rows by remember(mode, area) { mutableStateOf(emptyList<CatalogEntry>()) }
    var next by remember(mode, area) { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }

    LaunchedEffect(mode, area, offset, retry) {
        busy = true; error = null
        try {
            val page = catalog.newAlbums(mode, area, offset)
            rows = if (offset == 0) page.items else (rows + page.items).distinctBy { it.id }
            next = page.next
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "专辑加载失败" }
        finally { busy = false }
    }

    Column(Modifier.fillMaxSize()) {
        HubHeader("新碟与专辑", back)
        CtTabs(listOf("新碟上架", "最新专辑", "收藏专辑"), tab) { tab = it }
        if (mode == "NEW") CtFilterRow {
            areas.forEach { (id, label) -> CtFilterPill(label, selected = area == id) { area = id } }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize(),
                contentPadding = PaddingValues(start = enginePagePadding(), end = enginePagePadding(), top = 10.dp, bottom = LocalShellPadding.current.calculateBottomPadding() + 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (busy && rows.isEmpty()) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                error?.let { msg -> item { CtMessage(msg, error = true) { retry++ } } }
                items(rows, key = { it.id }) { album -> CatalogRow(album, open) }
                if (!busy && rows.isEmpty() && error == null) item { CtEmptyState(R.drawable.ic_disc, "暂无专辑", "可尝试切换地区或稍后重试。") }
                if (next != null) item { MoreButton { offset = next ?: offset } }
            }
        }
    }
}

@Composable
internal fun RadioPodcastPage(model: EngineViewModel, login: () -> Unit, back: () -> Unit) {
    val account by model.account.collectAsStateWithLifecycle()
    val catalog = remember(account.revision) { model.musicCatalog() }
    val scope = rememberCoroutineScope()
    var selectedRadio by remember { mutableStateOf<RadioShow?>(null) }
    if (selectedRadio != null) {
        BackHandler { selectedRadio = null }
        RadioDetailView(selectedRadio!!, catalog, model, login) { selectedRadio = null }
        return
    }
    BackHandler(onBack = back)
    var tab by rememberSaveable { mutableStateOf("推荐") }
    var cateId by rememberSaveable { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }
    var fmBusy by remember { mutableStateOf(false) }
    var fmTracks by remember { mutableStateOf(emptyList<Track>()) }
    var fmError by remember { mutableStateOf<String?>(null) }

    val recommendState = Load(tab == "推荐", retry) { if (tab == "推荐") catalog.radioRecommend() else emptyList() }
    val catsState = Load(tab == "分类", retry) {
        if (tab == "分类") catalog.radioCategories() else emptyList()
    }
    LaunchedEffect(catsState.data) {
        if (cateId.isBlank() && !catsState.data.isNullOrEmpty()) cateId = catsState.data!!.first().id
    }
    var catOffset by remember(cateId) { mutableIntStateOf(0) }
    var catRows by remember(cateId) { mutableStateOf(emptyList<RadioShow>()) }
    var catNext by remember(cateId) { mutableStateOf<Int?>(null) }
    var catBusy by remember(cateId) { mutableStateOf(false) }
    var catError by remember(cateId) { mutableStateOf<String?>(null) }
    LaunchedEffect(tab, cateId, catOffset, retry) {
        if (tab != "分类" || cateId.isBlank()) return@LaunchedEffect
        catBusy = true; catError = null
        try {
            val page = catalog.radioByCategory(cateId, catOffset)
            catRows = if (catOffset == 0) page.items else (catRows + page.items).distinctBy { it.id }
            catNext = page.next
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { catError = e.message ?: "电台加载失败" }
        finally { catBusy = false }
    }
    val subState = if (tab == "我的订阅" && account.user != null) Load(account.revision, retry) { catalog.subscribedRadios(0) } else null

    Column(Modifier.fillMaxSize()) {
        HubHeader("电台与私人 FM", back)
        CtTabs(listOf("推荐", "分类", "我的订阅", "私人 FM"), tab) { tab = it }
        if (tab == "分类" && !catsState.data.isNullOrEmpty()) {
            CtFilterRow {
                catsState.data!!.forEach { c ->
                    CtFilterPill(c.name, selected = cateId == c.id) { cateId = c.id }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize(),
                contentPadding = PaddingValues(start = enginePagePadding(), end = enginePagePadding(), top = 10.dp, bottom = LocalShellPadding.current.calculateBottomPadding() + 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (tab) {
                    "推荐" -> {
                        if (recommendState.pending || recommendState.error != null) item { LoadNotice(recommendState.pending, recommendState.error) { retry++ } }
                        items(recommendState.data.orEmpty(), key = { it.id }) { show -> RadioRow(show) { selectedRadio = show } }
                    }
                    "分类" -> {
                        if (catBusy && catRows.isEmpty()) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                        catError?.let { msg -> item { CtMessage(msg, error = true) { retry++ } } }
                        items(catRows, key = { it.id }) { show -> RadioRow(show) { selectedRadio = show } }
                        if (catNext != null) item { MoreButton { catOffset = catNext ?: catOffset } }
                    }
                    "我的订阅" -> {
                        if (account.user == null) {
                            item { CtEmptyState(R.drawable.ic_login, "请先登录", "登录后查看订阅的网易云播客电台。", actionLabel = "去登录", onAction = login) }
                        } else if (subState != null) {
                            if (subState.pending || subState.error != null) item { LoadNotice(subState.pending, subState.error) { retry++ } }
                            items(subState.data?.items.orEmpty(), key = { it.id }) { show -> RadioRow(show) { selectedRadio = show } }
                            if (!subState.pending && subState.error == null && subState.data?.items.isNullOrEmpty()) {
                                item { CtEmptyState(R.drawable.ic_library, "暂无订阅电台", "在推荐或分类中打开电台即可订阅。") }
                            }
                        }
                    }
                    else -> {
                        item(key = "fm-card") {
                            CtSurfaceCard(shape = RoundedCornerShape(22.dp)) {
                                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("私人 FM", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    Text("按你的网易云听歌偏好连续推送个性化曲目，直接接入播放器队列。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Button(
                                        enabled = !fmBusy,
                                        onClick = {
                                            if (account.user == null) { login(); return@Button }
                                            fmBusy = true; fmError = null
                                            scope.launch {
                                                try {
                                                    val tracks = catalog.personalFm()
                                                    fmTracks = tracks
                                                    if (tracks.isNotEmpty()) model.chooseFrom(tracks.first(), tracks)
                                                    else fmError = "暂未获取到私人 FM 曲目"
                                                } catch (e: CancellationException) { throw e }
                                                catch (e: Exception) { fmError = e.message ?: "私人 FM 加载失败" }
                                                finally { fmBusy = false }
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = EngineSpacing.MinTouchTarget),
                                        shape = CircleShape
                                    ) {
                                        Icon(painterResource(R.drawable.ic_play), null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (fmBusy) "正在获取…" else if (fmTracks.isEmpty()) "开启私人 FM" else "换一批并播放")
                                    }
                                    fmError?.let { CtMessage(it, error = true) }
                                }
                            }
                        }
                        items(fmTracks, key = { "fm:${it.key}" }) { track ->
                            TrackRow(track, { model.chooseFrom(track, fmTracks) }) {}
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RadioRow(show: RadioShow, onClick: () -> Unit) {
    CtSurfaceCard(onClick = onClick, shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(show.cover, 56.dp, shape = RoundedCornerShape(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(show.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOf(show.creator, show.category, show.programCount.takeIf { it > 0 }?.let { "$it 期" }.orEmpty()).filter(String::isNotBlank).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                if (show.desc.isNotBlank()) Text(show.desc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RadioDetailView(
    seed: RadioShow,
    catalog: MusicCatalog,
    model: EngineViewModel,
    login: () -> Unit,
    onBack: () -> Unit
) {
    val account by model.account.collectAsStateWithLifecycle()
    val now by model.now.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var subOverride by remember(seed.id) { mutableStateOf<Boolean?>(null) }
    var subBusy by remember(seed.id) { mutableStateOf(false) }
    var feedback by remember(seed.id) { mutableStateOf<String?>(null) }
    var offset by remember(seed.id) { mutableIntStateOf(0) }
    var rows by remember(seed.id) { mutableStateOf(emptyList<Track>()) }
    var next by remember(seed.id) { mutableStateOf<Int?>(null) }
    var busy by remember(seed.id) { mutableStateOf(false) }
    var error by remember(seed.id) { mutableStateOf<String?>(null) }
    val detailState = Load(seed.id, 0) { catalog.radioDetail(seed.id) }
    val show = detailState.data ?: seed
    val subscribed = subOverride ?: show.subscribed

    LaunchedEffect(seed.id, offset) {
        busy = true; error = null
        try {
            val page = catalog.radioPrograms(seed.id, offset)
            rows = if (offset == 0) page.items else (rows + page.items).distinctBy { it.key }
            next = page.next
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "节目加载失败" }
        finally { busy = false }
    }

    Column(Modifier.fillMaxSize()) {
        HubHeader(show.name, onBack)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize(),
                contentPadding = PaddingValues(start = enginePagePadding(), end = enginePagePadding(), top = 10.dp, bottom = LocalShellPadding.current.calculateBottomPadding() + 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "head") {
                    CtSurfaceCard(shape = RoundedCornerShape(22.dp)) {
                        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Cover(show.cover, 76.dp, shape = RoundedCornerShape(14.dp))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(show.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2)
                                    Text(listOf(show.creator, show.category).filter(String::isNotBlank).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (show.subCount > 0) Text("${show.subCount} 订阅 · ${show.programCount} 期", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (show.desc.isNotBlank()) CtExpandableText(show.desc, collapsedLines = 3)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    enabled = rows.isNotEmpty(),
                                    onClick = { model.chooseFrom(rows.first(), rows) },
                                    modifier = Modifier.weight(1f).heightIn(min = EngineSpacing.MinTouchTarget),
                                    shape = CircleShape
                                ) { Text("播放最新") }
                                FilledTonalButton(
                                    enabled = !subBusy,
                                    onClick = {
                                        if (account.user == null) { login(); return@FilledTonalButton }
                                        val target = !subscribed
                                        subBusy = true; subOverride = target; feedback = null
                                        scope.launch {
                                            try {
                                                catalog.setRadioSubscribed(show.id, target)
                                                feedback = if (target) "已订阅电台" else "已取消订阅"
                                            } catch (e: CancellationException) { throw e }
                                            catch (e: Exception) {
                                                subOverride = !target
                                                feedback = e.message ?: "订阅失败"
                                            } finally { subBusy = false }
                                        }
                                    },
                                    modifier = Modifier.heightIn(min = EngineSpacing.MinTouchTarget),
                                    shape = CircleShape
                                ) { Text(if (subscribed) "已订阅" else "订阅") }
                            }
                            feedback?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
                if (busy && rows.isEmpty()) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                error?.let { msg -> item { CtMessage(msg, error = true) } }
                itemsIndexed(rows, key = { _, t -> t.key }) { idx, track ->
                    PlaylistSongRow(track, idx + 1, now.track?.key == track.key, { model.chooseFrom(track, rows) }) {}
                }
                if (next != null) item { MoreButton { offset = next ?: offset } }
            }
        }
    }
}

@Composable
internal fun KugouPodcastHubPage(model: EngineViewModel, open: (CatalogEntry) -> Unit, back: () -> Unit) {
    BackHandler(onBack = back)
    var retry by remember { mutableIntStateOf(0) }
    val state = Load(Unit, retry) { model.kugouPodcasts() }
    Column(Modifier.fillMaxSize()) {
        HubHeader("酷狗有声节目", back)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize(),
                contentPadding = PaddingValues(start = enginePagePadding(), end = enginePagePadding(), top = 10.dp, bottom = LocalShellPadding.current.calculateBottomPadding() + 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.pending || state.error != null) item { LoadNotice(state.pending, state.error) { retry++ } }
                items(state.data.orEmpty(), key = { it.id }) { show -> CatalogRow(show, open) }
                if (!state.pending && state.error == null && state.data.isNullOrEmpty()) {
                    item { CtEmptyState(R.drawable.ic_library, "暂无有声节目", "上游未返回可浏览的酷狗有声栏目。") }
                }
            }
        }
    }
}
