package com.rcst20.currentmusic.engine

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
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
internal fun OpenCtScreen(tv: OpenCtViewModel, music: EngineViewModel, account: AccountState,
    changeMode: (AppMode) -> Unit, appearance: EngineAppearance) {
    val state by tv.state.collectAsStateWithLifecycle()
    val qq by music.qq.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val dark = appearance.theme == ThemeChoice.DARK ||
        (appearance.theme != ThemeChoice.LIGHT && isSystemInDarkTheme())
    val window = (context as? androidx.activity.ComponentActivity)?.window
    SideEffect {
        window?.let { androidx.core.view.WindowCompat.getInsetsController(it, it.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        } }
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
    val scope = rememberCoroutineScope()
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
                OpenCtScaffold(modifier = Modifier.background(MaterialTheme.colorScheme.background).imePadding(),
                    bottomBar = {
                        if (!subpage && account.user != null && WindowInsets.ime.getBottom(LocalDensity.current) == 0) {
                            GlassPanel(Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
                                NavigationBar(containerColor = androidx.compose.ui.graphics.Color.Transparent, windowInsets = WindowInsets(0, 0, 0, 0)) {
                                    CtTab.entries.forEach { item -> NavigationBarItem(selected = tab == item,
                                        onClick = { tab = item }, icon = { Icon(painterResource(item.icon), null) }, label = { Text(item.label, style = MaterialTheme.typography.labelMedium) },
                                        colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                                            selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant)) }
                                }
                            }
                        }
                    }) { padding ->
                    Column(Modifier.fillMaxSize().padding(padding)) {
                        GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            artwork = OpenCtApi.image(shellCover)) {
                            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (subpage) IconButton(onClick = back) { Icon(painterResource(R.drawable.ic_back), "返回") }
                                ModePicker(AppMode.OpenCT, changeMode)
                                Spacer(Modifier.weight(1f))
                                if (account.user != null) {
                                    IconButton(onClick = { search("") }) { Icon(painterResource(R.drawable.ic_search), "搜索影视") }
                                    IconButton(onClick = { route = "settings"; details = emptyList(); profile = "" }) { Icon(painterResource(R.drawable.ic_settings), "OpenCT 设置") }
                                }
                            }
                        }
                        if (account.checking || (account.user != null && (state.owner != account.user.id || screenOwner != state.owner))) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        } else if (account.user == null) {
                            Box(Modifier.fillMaxSize()) {
                                AccountPanel(account, qq, authMode, { music.clearChallenge(); authMode = it }, music,
                                    devices = {}, platform = {}, accountCenter = {}, editProfile = {}, library = {}, brand = "OpenCT")
                            }
                        } else key(state.owner) {
                            when {
                                selected != null -> {
                                    val video = tv.restoreSubject(CtVideo.parse(JSONObject(selected)))
                                    if (video.source == CT_BILI_SOURCE) CtBiliBangumiPage(video, tv)
                                    else if (video.isCatalog) CtCatalogDetailPage(video, tv, open,
                                        onSources = { details = emptyList(); route = "sources" }, onSearch = search)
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
                                else -> CtMinePage(tv, account.user, history = { route = "history" }, live = { route = "live" }, settings = { route = "settings" }, profile = { profile = it })
                            }
                        }
                    }
                }
                state.consent?.let { consent ->
                    AlertDialog(onDismissRequest = tv::dismissConsent,
                        title = { Text("连接 CurrentTV 云同步") }, text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                            Text("${consent.optJSONObject("app")?.value("name").orEmpty()} 申请使用当前账号：")
                            consent.optJSONArray("scopes")?.objects().orEmpty().forEach { s ->
                                Text(s.value("label").ifBlank { s.value("scope") }, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                                Text(s.value("desc"), style = MaterialTheme.typography.bodySmall)
                            }
                            Text("连接后同步收藏、进度、直播源、搜索历史和停用源。", modifier = Modifier.padding(top = 12.dp))
                            state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        } }, confirmButton = { TextButton(onClick = { tv.connect(true) }, enabled = !state.busy) { Text("同意并连接") } },
                        dismissButton = { TextButton(onClick = tv::dismissConsent, enabled = !state.busy) { Text("取消") } })
                }
            }
        }
    }
}

@Composable
internal fun CtBody(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
internal fun CtMessage(text: String, error: Boolean = false, retry: (() -> Unit)? = null) {
    Surface(shape = RoundedCornerShape(16.dp),
        color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            retry?.let { TextButton(onClick = it) { Text("重试") } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CtHomePage(tv: OpenCtViewModel, user: User, open: (CtVideo) -> Unit,
    live: () -> Unit, sources: () -> Unit, history: () -> Unit, discover: () -> Unit) {
    val state by tv.state.collectAsStateWithLifecycle()
    val store = tv.store
    CtBody {
        Text("你好，${user.name}", style = MaterialTheme.typography.headlineMedium)
        Text("今天想看点什么？", color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = discover, label = { Text("发现与榜单") }, leadingIcon = { Icon(painterResource(R.drawable.ic_explore), null) })
            AssistChip(onClick = live, label = { Text("电视直播") }, leadingIcon = { Icon(painterResource(R.drawable.ic_tv), null) })
            AssistChip(onClick = sources, label = { Text("点播源") })
            AssistChip(onClick = history, label = { Text("观看历史") })
        }
        if (!state.connected) CtMessage("连接 CurrentTV 云同步，继续观看并同步收藏。")
        state.message?.let { CtMessage(it) }
        val recent = remember(state.revision) { store?.map("watch").orEmpty().take(10) }
        if (recent.isNotEmpty()) {
            CtSectionHeader("继续观看") { TextButton(onClick = history) { Text("查看全部") } }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap),
                contentPadding = PaddingValues(end = CtDimens.Page)) {
                items(recent, key = { CtVideo.parse(it).key }) { row ->
                    val video = CtVideo.parse(row)
                    CtPosterCard(video, { open(video) }, Modifier.width(CtDimens.PosterWidth), progress = row)
                }
            }
        }
        CtSectionHeader("热门电影") { TextButton(onClick = discover) { Text("查看全部") } }
        CtChartPreview(tv, open)
    }
}

@Composable
internal fun CtVideoRow(video: CtVideo, progress: JSONObject? = null, click: () -> Unit, remove: (() -> Unit)? = null) {
    Card(onClick = click, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AsyncImage(OpenCtApi.image(video.cover), video.title, Modifier.width(60.dp).height(84.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(video.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(ctSourceLabel(video.sourceName), style = MaterialTheme.typography.bodySmall)
                progress?.let { p ->
                    Text("第 ${p.optInt("index") + 1} 集 · ${ctTime(p.optLong("position"))} / ${ctTime(p.optLong("duration"))}", style = MaterialTheme.typography.bodySmall)
                    if (p.optLong("duration") > 0) LinearProgressIndicator(progress = { (p.optDouble("position") / p.optDouble("duration")).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                }
            }
            remove?.let { IconButton(onClick = it) { Icon(painterResource(R.drawable.ic_clear), "删除${video.title}") } }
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
    Column(Modifier.fillMaxSize()) {
        Text("收藏与追剧 · ${favorites.size} 部", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(16.dp))
        if (favorites.isEmpty()) CtMessage("收藏影片后，会在这里保留片源与选集入口。")
        LazyVerticalGrid(GridCells.Adaptive(140.dp), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(favorites, key = { it.key }) { video -> Column { CtPoster(video, { open(video) }); TextButton(onClick = { tv.toggleFavorite(video) }) { Text("取消收藏") } } }
        }
    }
}

@Composable
private fun CtHistoryPage(tv: OpenCtViewModel, open: (CtVideo) -> Unit) {
    val state by tv.state.collectAsStateWithLifecycle()
    val rows = remember(state.revision) { tv.store?.map("watch").orEmpty() }
    var clear by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Row(verticalAlignment = Alignment.CenterVertically) { Text("观看历史", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f)); TextButton(onClick = { clear = true }, enabled = rows.isNotEmpty()) { Text("清空") } } }
        if (rows.isEmpty()) item { CtMessage("还没有观看记录。") }
        items(rows, key = { "${it.value("sourceKey")}/${it.value("vodId")}" }) { row ->
            val video = CtVideo.parse(row)
            CtVideoRow(video, row, { open(video) }) { tv.remove("watch", video.key) }
        }
    }
    if (clear) CtConfirm("清空观看历史？", "本机观看进度将清空，并在连接云同步后同步删除。", { clear = false }) { tv.clear("watch"); clear = false }
}

@Composable
private fun CtMinePage(tv: OpenCtViewModel, user: User, history: () -> Unit, live: () -> Unit, settings: () -> Unit, profile: (String) -> Unit) {
    val state by tv.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    CtBody {
        CtAvatar(json("nickname" to user.name, "avatar" to user.avatar, "avatarDecoration" to user.avatarDecoration), 72)
        Text(user.name, style = MaterialTheme.typography.headlineMedium)
        if (user.bio.isNotBlank()) Text(user.bio)
        Text("${tv.store?.map("favorites")?.size ?: 0} 部收藏 · ${tv.store?.map("watch")?.size ?: 0} 部看过", style = MaterialTheme.typography.titleMedium)
        CtMessage(state.sync)
        if (!state.connected) Button(onClick = { tv.connect() }, enabled = !state.busy) { Text(if (state.busy) "正在连接…" else "连接 CurrentTV 云同步") }
        else Button(onClick = { scope.launch { tv.syncNow() } }) { Text("立即同步") }
        state.message?.let { CtMessage(it) }
        OutlinedButton(onClick = history, modifier = Modifier.fillMaxWidth()) { ActionLabel(R.drawable.ic_clock, "观看历史") }
        OutlinedButton(onClick = live, modifier = Modifier.fillMaxWidth()) { ActionLabel(R.drawable.ic_tv, "电视直播") }
        OutlinedButton(onClick = settings, modifier = Modifier.fillMaxWidth()) { ActionLabel(R.drawable.ic_settings, "设置与数据管理") }
        if (state.connected) TextButton(onClick = { scope.launch {
            try { val me = tv.api.call("/users/me", token = tv.syncToken()); profile(me.optJSONObject("user")?.value("sub").orEmpty()) }
            catch (e: CancellationException) { throw e } catch (e: Exception) { tv.message(e.message) }
        } }) { Text("我的观影主页") }
    }
}

@Composable
internal fun CtConfirm(title: String, description: String, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) }, text = { Text(description) },
        confirmButton = { TextButton(onClick = confirm) { Text("确认") } }, dismissButton = { TextButton(onClick = dismiss) { Text("取消") } })
}
internal fun ctTime(seconds: Long): String {
    val value = seconds.coerceAtLeast(0)
    return if (value >= 3600) "%d:%02d:%02d".format(value / 3600, value / 60 % 60, value % 60) else "%d:%02d".format(value / 60, value % 60)
}
