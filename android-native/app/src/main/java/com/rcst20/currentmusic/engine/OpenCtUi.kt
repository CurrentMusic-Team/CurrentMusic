package com.rcst20.currentmusic.engine

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

private enum class CtTab(val label: String, val icon: Int) {
    HOME("首页", R.drawable.ic_home), DISCOVER("发现", R.drawable.ic_explore), FAVORITES("收藏", R.drawable.ic_library), MINE("我的", R.drawable.ic_user)
}

@Composable
internal fun OpenCtScreen(
    tv: OpenCtViewModel, music: EngineViewModel, account: AccountState,
    changeMode: (AppMode) -> Unit, appearance: EngineAppearance
) {
    val state by tv.state.collectAsStateWithLifecycle()
    val qq by music.qq.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val dark = appearance.theme == ThemeChoice.DARK ||
        (appearance.theme != ThemeChoice.LIGHT && isSystemInDarkTheme())
    val window = (context as? androidx.activity.ComponentActivity)?.window
    SideEffect {
        window?.let {
            androidx.core.view.WindowCompat.getInsetsController(it, it.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    var tab by rememberSaveable { mutableStateOf(CtTab.HOME) }
    var route by rememberSaveable { mutableStateOf("") }
    var searchSubjectRaw by rememberSaveable { mutableStateOf("") }
    val searchSubject = remember(searchSubjectRaw) {
        runCatching { CtVideo.parse(JSONObject(searchSubjectRaw)) }.getOrNull()
    }
    val clearSearchSubject = { searchSubjectRaw = ""; tv.clearSourceSwitch() }
    var details by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val selected = details.lastOrNull()
    val shellCover = remember(selected) {
        selected?.let { runCatching { CtVideo.parse(JSONObject(it)).cover }.getOrNull() }.orEmpty()
    }
    var screenOwner by rememberSaveable { mutableLongStateOf(state.owner) }
    var profile by rememberSaveable { mutableStateOf("") }
    var authMode by rememberSaveable { mutableStateOf(AuthMode.PASSWORD) }
    val saved = rememberSaveableStateHolder()
    val search: (String) -> Unit = { word -> clearSearchSubject(); route = "search"; details = emptyList(); if (word.isNotBlank()) tv.search(word) }
    val open: (CtVideo) -> Unit = { video ->
        val film = tv.restoreSubject(video, searchSubject.takeIf { route == "search" })
        tv.rememberSubject(film)
        val raw = film.toJson().toString()
        if (details.lastOrNull() != raw) details = details + raw
        profile = ""
    }
    val back: () -> Unit = { when { selected != null -> details = details.dropLast(1); profile.isNotBlank() -> profile = ""; else -> route = "" } }
    LaunchedEffect(state.owner) {
        if (screenOwner != state.owner) { details = emptyList(); profile = ""; route = ""; searchSubjectRaw = ""; screenOwner = state.owner }
        if (state.owner > 0) { runCatching { tv.sources() }.onFailure { tv.message(it.message) }; tv.syncNow() }
    }
    // Login and registration share the Current account. Offer CurrentTV cloud sync once per account,
    // and let the existing consent dialog collect the actual scope grant or cancellation.
    LaunchedEffect(account.user?.id, account.checking, state.owner, state.connected) {
        val user = account.user ?: return@LaunchedEffect
        val store = tv.store ?: return@LaunchedEffect
        if (account.checking || state.owner != user.id || state.connected) return@LaunchedEffect
        if (store.setting("syncPrompted", false)) return@LaunchedEffect
        store.setSetting("syncPrompted", true)
        tv.connect()
    }
    LaunchedEffect(tv.switchQuery) {
        if (tv.switchQuery.isNotBlank()) {
            val query = tv.switchQuery
            searchSubjectRaw = tv.switchSubject?.toJson()?.toString().orEmpty()
            route = "search"; details = emptyList(); profile = ""
            tv.search(query); tv.switchQuery = ""
        }
    }
    BackHandler(selected != null || route.isNotBlank() || profile.isNotBlank(), back)
    MaterialTheme(colorScheme = ctCinemaColors(dark), shapes = EngineShapes, typography = EngineTypography) {
        CompositionLocalProvider(LocalGlassEnabled provides appearance.glass, LocalCoverMistEnabled provides appearance.mist) {
            ApiHelpHost(ApiTopic.OVERVIEW) {
                val subpage = route.isNotBlank() || selected != null || profile.isNotBlank()
                OpenCtScaffold(
                    modifier = Modifier.background(MaterialTheme.colorScheme.background).imePadding(),
                    bottomBar = {
                        if (!subpage && account.user != null && WindowInsets.ime.getBottom(LocalDensity.current) == 0) {
                            GlassPanel(Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
                                NavigationBar(containerColor = Color.Transparent, windowInsets = WindowInsets(0, 0, 0, 0)) {
                                    CtTab.entries.forEach { item ->
                                        NavigationBarItem(
                                            selected = tab == item,
                                            onClick = { tab = item },
                                            icon = { Icon(painterResource(item.icon), null) },
                                            label = { Text(item.label, style = MaterialTheme.typography.labelMedium, fontWeight = if (tab == item) FontWeight.SemiBold else FontWeight.Normal) },
                                            colors = NavigationBarItemDefaults.colors(
                                                indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                                                selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                ) { padding ->
                    Column(Modifier.fillMaxSize().padding(padding)) {
                        GlassPanel(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            artwork = OpenCtApi.image(shellCover)
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(start = if (subpage) 4.dp else 12.dp, end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (subpage) IconButton(onClick = back) { Icon(painterResource(R.drawable.ic_back), "返回") }
                                ModePicker(AppMode.OpenCT, changeMode)
                                Spacer(Modifier.weight(1f))
                                if (account.user != null) {
                                    if (route != "search" || selected != null || profile.isNotBlank()) {
                                        IconButton(onClick = { search("") }) { Icon(painterResource(R.drawable.ic_search), "搜索影视") }
                                    }
                                    if (route != "settings" || selected != null || profile.isNotBlank()) {
                                        IconButton(onClick = { route = "settings"; details = emptyList(); profile = "" }) {
                                            Icon(painterResource(R.drawable.ic_settings), "OpenCT 设置")
                                        }
                                    }
                                }
                            }
                        }
                        if (account.checking || (account.user != null && (state.owner != account.user.id || screenOwner != state.owner))) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        } else if (account.user == null) {
                            Box(Modifier.fillMaxSize()) {
                                AccountPanel(
                                    account, qq, authMode, { music.clearChallenge(); authMode = it }, music,
                                    devices = {}, platform = {}, accountCenter = {}, editProfile = {}, library = {}, brand = "OpenCT"
                                )
                            }
                        } else key(state.owner) {
                            when {
                                selected != null -> {
                                    val video = tv.restoreSubject(CtVideo.parse(JSONObject(selected)))
                                    if (video.isCatalog) CtCatalogDetailPage(
                                        video, tv, open,
                                        onSources = { details = emptyList(); route = "sources" }, onSearch = search
                                    )
                                    else CtDetailPage(video, tv)
                                }
                                profile.isNotBlank() -> CtUserPage(profile, tv, open)
                                route == "search" -> CtSearchPage(tv, open, sources = { route = "sources" }, subject = searchSubject, clearSubject = clearSearchSubject)
                                route == "sources" -> CtSourcesPage(tv)
                                route == "live" -> CtLivePage(tv)
                                route == "history" -> CtHistoryPage(tv, open)
                                route == "settings" -> CtSettingsPage(tv, music, account.user, appearance, sources = { route = "sources" }, history = { route = "history" })
                                tab == CtTab.HOME -> saved.SaveableStateProvider("home-${state.owner}") {
                                    CtHomePage(tv, account.user, open, live = { route = "live" }, sources = { route = "sources" }, history = { route = "history" }, discover = { tab = CtTab.DISCOVER })
                                }
                                tab == CtTab.DISCOVER -> saved.SaveableStateProvider("discover-${state.owner}") { CtDiscoverPage(tv, open) { profile = it } }
                                tab == CtTab.FAVORITES -> CtFavoritesPage(tv, open)
                                else -> CtMinePage(tv, account.user, history = { route = "history" }, live = { route = "live" }, sources = { route = "sources" }, settings = { route = "settings" }, profile = { profile = it })
                            }
                        }
                    }
                }
                state.consent?.let { consent ->
                    AlertDialog(
                        onDismissRequest = tv::dismissConsent,
                        title = { Text("连接 CurrentTV 云同步") },
                        text = {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                Text("${consent.optJSONObject("app")?.value("name").orEmpty()} 申请使用当前账号：")
                                consent.optJSONArray("scopes")?.objects().orEmpty().forEach { s ->
                                    Text(s.value("label").ifBlank { s.value("scope") }, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                                    Text(s.value("desc"), style = MaterialTheme.typography.bodySmall)
                                }
                                Text("连接后同步收藏、进度、直播源、搜索历史和停用源。", modifier = Modifier.padding(top = 12.dp))
                                state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                        },
                        confirmButton = { TextButton(onClick = { tv.connect(true) }, enabled = !state.busy) { Text("同意并连接") } },
                        dismissButton = { TextButton(onClick = tv::dismissConsent, enabled = !state.busy) { Text("取消") } }
                    )
                }
            }
        }
    }
}

@Composable
internal fun CtBody(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = CtDimens.Page, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp), content = content
    )
}

@Composable
internal fun CtMessage(text: String, error: Boolean = false, retry: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (error) colors.errorContainer else colors.surfaceContainerLow,
        contentColor = if (error) colors.onErrorContainer else colors.onSurface,
        border = BorderStroke(0.75.dp, if (error) colors.error.copy(alpha = .35f) else colors.outlineVariant.copy(alpha = .5f))
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }
            )
            retry?.let { TextButton(onClick = it) { Text("重试") } }
        }
    }
}

@Composable
private fun CtQuickEntryTile(icon: Int, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    CtSurfaceCard(modifier = modifier, onClick = onClick, shape = RoundedCornerShape(16.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(shape = CircleShape, color = colors.secondaryContainer.copy(alpha = .85f)) {
                Icon(
                    painterResource(icon), null,
                    Modifier.padding(9.dp).size(18.dp),
                    tint = colors.onSecondaryContainer
                )
            }
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun CtContinueCard(video: CtVideo, progress: JSONObject, onClick: () -> Unit) {
    val duration = progress.optLong("duration")
    val position = progress.optLong("position")
    val ratio = if (duration > 0) (position.toDouble() / duration.toDouble()).toFloat().coerceIn(0f, 1f) else 0f
    CtSurfaceCard(modifier = Modifier.width(240.dp), onClick = onClick, shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.width(62.dp).height(92.dp).clip(RoundedCornerShape(11.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f), RoundedCornerShape(11.dp))
            ) {
                Icon(painterResource(R.drawable.ic_tv), null, Modifier.align(Alignment.Center).size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .45f))
                AsyncImage(OpenCtApi.image(video.cover), video.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(video.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("第 ${progress.optInt("index") + 1} 集", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                if (duration > 0) {
                    Text(
                        "${ctTime(position)} / ${ctTime(duration)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                } else if (video.sourceName.isNotBlank()) {
                    Text(ctSourceLabel(video.sourceName), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun CtHomePage(
    tv: OpenCtViewModel, user: User, open: (CtVideo) -> Unit,
    live: () -> Unit, sources: () -> Unit, history: () -> Unit, discover: () -> Unit
) {
    val state by tv.state.collectAsStateWithLifecycle()
    val store = tv.store
    val recent = remember(state.revision) { store?.map("watch").orEmpty().take(10) }
    val entries = listOf(
        Triple(R.drawable.ic_explore, "发现榜单", discover),
        Triple(R.drawable.ic_tv, "电视直播", live),
        Triple(R.drawable.ic_chart, "点播源", sources),
        Triple(R.drawable.ic_clock, "观看历史", history)
    )
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item(key = "welcome") {
            Column(Modifier.padding(horizontal = CtDimens.Page), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("你好，${user.name}", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Text("今天想看点什么？", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item(key = "shortcuts") {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page)) {
                val twoRows = maxWidth < 360.dp || LocalDensity.current.fontScale > 1.25f
                if (twoRows) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        entries.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                pair.forEach { (icon, label, action) -> CtQuickEntryTile(icon, label, action, Modifier.weight(1f)) }
                            }
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        entries.forEach { (icon, label, action) -> CtQuickEntryTile(icon, label, action, Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (!state.connected) item(key = "sync-banner") {
            CtSurfaceCard(Modifier.padding(horizontal = CtDimens.Page)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("开启 CurrentTV 云同步", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("跨设备同步收藏、观看进度与常用源。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FilledTonalButton(onClick = { tv.connect() }, enabled = !state.busy, shape = RoundedCornerShape(12.dp)) {
                        Text(if (state.busy) "连接中…" else "连接")
                    }
                }
            }
        }
        state.message?.let { message ->
            item(key = "message") {
                Box(Modifier.padding(horizontal = CtDimens.Page)) { CtMessage(message) }
            }
        }
        if (recent.isNotEmpty()) {
            item(key = "continue") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CtSectionHeader("继续观看", Modifier.padding(horizontal = CtDimens.Page)) {
                        TextButton(onClick = history) { Text("查看全部") }
                    }
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap),
                        contentPadding = PaddingValues(horizontal = CtDimens.Page)
                    ) {
                        items(recent, key = { CtVideo.parse(it).key }) { row ->
                            val video = CtVideo.parse(row)
                            CtContinueCard(video, row) { open(video) }
                        }
                    }
                }
            }
        }
        item(key = "hot") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CtSectionHeader("热门电影", Modifier.padding(horizontal = CtDimens.Page)) {
                    TextButton(onClick = discover) { Text("查看全部") }
                }
                CtChartPreview(tv, open)
            }
        }
    }
}

@Composable
internal fun CtVideoRow(video: CtVideo, progress: JSONObject? = null, click: () -> Unit, remove: (() -> Unit)? = null) {
    CtSurfaceCard(onClick = click, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                Modifier.width(64.dp).height(96.dp).clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f), RoundedCornerShape(10.dp))
            ) {
                Icon(painterResource(R.drawable.ic_tv), null, Modifier.align(Alignment.Center).size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .45f))
                AsyncImage(OpenCtApi.image(video.cover), video.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(video.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (video.sourceName.isNotBlank()) {
                    Text(ctSourceLabel(video.sourceName), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                progress?.let { p ->
                    val duration = p.optLong("duration")
                    val position = p.optLong("position")
                    Text(
                        if (duration > 0) "第 ${p.optInt("index") + 1} 集 · ${ctTime(position)} / ${ctTime(duration)}" else "第 ${p.optInt("index") + 1} 集",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary
                    )
                    if (duration > 0) {
                        LinearProgressIndicator(
                            progress = { (position.toDouble() / duration.toDouble()).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    }
                }
            }
            remove?.let {
                IconButton(onClick = it) {
                    Icon(painterResource(R.drawable.ic_clear), "删除${video.title}", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun CtPoster(video: CtVideo, click: () -> Unit, qualities: Boolean = false) {
    CtPosterCard(video, click, Modifier.fillMaxWidth(), showSource = !qualities)
}

@Composable
private fun CtFavoritesPage(tv: OpenCtViewModel, open: (CtVideo) -> Unit) {
    val state by tv.state.collectAsStateWithLifecycle()
    val favorites = remember(state.revision) { tv.store?.map("favorites").orEmpty().map(CtVideo::parse) }
    var managing by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf<CtVideo?>(null) }
    LaunchedEffect(favorites.isEmpty()) { if (favorites.isEmpty()) managing = false }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("收藏与追剧", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    if (managing) "点击海报右上角移除收藏" else "共 ${favorites.size} 部 · 长按海报可快速移出",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (favorites.isNotEmpty()) {
                FilledTonalButton(onClick = { managing = !managing }, shape = RoundedCornerShape(12.dp)) {
                    Text(if (managing) "完成" else "管理")
                }
            }
        }
        if (favorites.isEmpty()) {
            Box(Modifier.padding(horizontal = CtDimens.Page, vertical = 8.dp)) {
                CtEmptyState(R.drawable.ic_heart, "还没有收藏影片", "在影片详情或播放页点击收藏，会在这里保留片源与选集入口。")
            }
        } else {
            BoxWithConstraints(Modifier.weight(1f)) {
                LazyVerticalGrid(
                    GridCells.Fixed(ctPosterColumns(maxWidth)),
                    contentPadding = PaddingValues(horizontal = CtDimens.Page, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(favorites, key = { it.key }) { video ->
                        CtPosterCard(
                            video = video,
                            click = { if (managing) tv.toggleFavorite(video) else open(video) },
                            modifier = Modifier.fillMaxWidth(),
                            onLongClick = { removing = video },
                            topEndOverlay = if (managing) {
                                {
                                    Surface(
                                        onClick = { tv.toggleFavorite(video) },
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(28.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(painterResource(R.drawable.ic_clear), "取消收藏 ${video.title}", Modifier.size(14.dp))
                                        }
                                    }
                                }
                            } else null
                        )
                    }
                }
            }
        }
    }
    removing?.let { film ->
        CtConfirm("取消收藏？", "将《${film.title}》移出收藏列表。", { removing = null }) {
            tv.toggleFavorite(film); removing = null
        }
    }
}

@Composable
private fun CtHistoryPage(tv: OpenCtViewModel, open: (CtVideo) -> Unit) {
    val state by tv.state.collectAsStateWithLifecycle()
    val rows = remember(state.revision) { tv.store?.map("watch").orEmpty() }
    var clear by remember { mutableStateOf(false) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = CtDimens.Page, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("观看历史", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    Text("共 ${rows.size} 条记录", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (rows.isNotEmpty()) TextButton(onClick = { clear = true }) { Text("清空") }
            }
        }
        if (rows.isEmpty()) item(key = "empty") {
            CtEmptyState(R.drawable.ic_clock, "还没有观看记录", "播放影片后，这里会自动保存当前集数与观看进度。")
        }
        items(rows, key = { "${it.value("sourceKey")}/${it.value("vodId")}" }) { row ->
            val video = CtVideo.parse(row)
            CtVideoRow(video, row, { open(video) }) { tv.remove("watch", video.key) }
        }
    }
    if (clear) CtConfirm("清空观看历史？", "本机观看进度将清空，并在连接云同步后同步删除。", { clear = false }) { tv.clear("watch"); clear = false }
}

@Composable
private fun CtMinePage(
    tv: OpenCtViewModel, user: User, history: () -> Unit, live: () -> Unit,
    sources: () -> Unit, settings: () -> Unit, profile: (String) -> Unit
) {
    val state by tv.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val favCount = remember(state.revision) { tv.store?.map("favorites")?.size ?: 0 }
    val watchCount = remember(state.revision) { tv.store?.map("watch")?.size ?: 0 }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = CtDimens.Page, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item(key = "profile") {
            CtSurfaceCard(shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        CtAvatar(json("nickname" to user.name, "avatar" to user.avatar, "avatarDecoration" to user.avatarDecoration), 66)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(user.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (user.bio.isNotBlank()) {
                                Text(user.bio, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            } else {
                                Text("OpenCT 影视模式", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(favCount.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("收藏追剧", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box(Modifier.width(1.dp).height(28.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f)))
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(watchCount.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("观看记录", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (state.connected) {
                        FilledTonalButton(
                            onClick = {
                                scope.launch {
                                    try {
                                        val me = tv.api.call("/users/me", token = tv.syncToken())
                                        profile(me.optJSONObject("user")?.value("sub").orEmpty())
                                    } catch (e: CancellationException) { throw e }
                                    catch (e: Exception) { tv.message(e.message) }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("查看我的观影主页") }
                    }
                }
            }
        }
        item(key = "sync") {
            CtSurfaceCard {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        CtStatusBadge(if (state.connected) "云同步已连接" else "仅本机保存", if (state.connected) CtStatusTone.OK else CtStatusTone.NEUTRAL)
                        Text(state.sync, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!state.connected) {
                        Button(onClick = { tv.connect() }, enabled = !state.busy, shape = RoundedCornerShape(12.dp)) {
                            Text(if (state.busy) "连接中…" else "连接云同步")
                        }
                    } else {
                        FilledTonalButton(onClick = { scope.launch { tv.syncNow() } }, shape = RoundedCornerShape(12.dp)) {
                            Text("立即同步")
                        }
                    }
                }
            }
        }
        state.message?.let { message ->
            item(key = "message") { CtMessage(message) }
        }
        item(key = "menu") {
            CtSettingsGroup("常用功能") {
                CtSettingsRow("观看历史", "继续观看并管理播放进度", R.drawable.ic_clock, onClick = history)
                HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .4f))
                CtSettingsRow("电视直播", "管理自定义 M3U 源与频道探活", R.drawable.ic_tv, onClick = live)
                HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .4f))
                CtSettingsRow("点播源管理", "启用来源、测速与恢复隔离源", R.drawable.ic_chart, onClick = sources)
                HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .4f))
                CtSettingsRow("设置与数据管理", "外观、同步、备份与记录清理", R.drawable.ic_settings, onClick = settings)
            }
        }
    }
}

@Composable
internal fun CtConfirm(title: String, description: String, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss, title = { Text(title) }, text = { Text(description) },
        confirmButton = { TextButton(onClick = confirm) { Text("确认") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("取消") } }
    )
}

internal fun ctTime(seconds: Long): String {
    val value = seconds.coerceAtLeast(0)
    return if (value >= 3600) "%d:%02d:%02d".format(value / 3600, value / 60 % 60, value % 60) else "%d:%02d".format(value / 60, value % 60)
}
