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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
internal fun OpenCtScreen(tv: OpenCtViewModel, music: EngineViewModel, account: AccountState, changeMode: (AppMode) -> Unit) {
    val state by tv.state.collectAsStateWithLifecycle()
    val qq by music.qq.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("engine_style", Context.MODE_PRIVATE) }
    val theme = prefs.getString("theme", "SYSTEM")
    val dark = theme == "DARK" || (theme != "LIGHT" && isSystemInDarkTheme())
    val window = (context as? androidx.activity.ComponentActivity)?.window
    SideEffect {
        window?.let { androidx.core.view.WindowCompat.getInsetsController(it, it.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        } }
    }
    var tab by rememberSaveable { mutableStateOf(CtTab.HOME) }
    var route by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var profile by rememberSaveable { mutableStateOf("") }
    var authMode by rememberSaveable { mutableStateOf(AuthMode.PASSWORD) }
    val saved = rememberSaveableStateHolder()
    val scope = rememberCoroutineScope()
    val search: (String) -> Unit = { word -> route = "search"; selected = null; if (word.isNotBlank()) tv.search(word) }
    val open: (CtVideo) -> Unit = { video ->
        if (video.source.isBlank() || video.id.isBlank()) search(video.title)
        else { selected = video.toJson().toString(); profile = "" }
    }
    val back: () -> Unit = { when { selected != null -> selected = null; profile.isNotBlank() -> profile = ""; else -> route = "" } }
    val pageTitle = when {
        profile.isNotBlank() -> "用户"
        route == "search" -> "搜索"
        route == "sources" -> "点播源"
        route == "live" -> "电视直播"
        route == "history" -> "观看历史"
        route == "settings" -> "设置"
        else -> "OpenCT"
    }
    LaunchedEffect(state.owner) {
        selected = null; profile = ""; route = ""
        if (state.owner > 0) { runCatching { tv.sources() }.onFailure { tv.message(it.message) }; tv.syncNow() }
    }
    LaunchedEffect(tv.switchQuery) {
        if (tv.switchQuery.isNotBlank()) { search(tv.switchQuery); tv.switchQuery = "" }
    }
    BackHandler(selected != null || route.isNotBlank() || profile.isNotBlank(), back)
    MaterialTheme(colorScheme = if (dark) Dark else Light, shapes = EngineShapes, typography = EngineTypography) {
        CompositionLocalProvider(LocalGlassEnabled provides prefs.getBoolean("glass_effects", true)) {
            ApiHelpHost(ApiTopic.OVERVIEW) {
                val subpage = route.isNotBlank() || selected != null || profile.isNotBlank()
                OpenCtScaffold(modifier = Modifier.engineBackdrop().imePadding(),
                    bottomBar = {
                        if (!subpage && account.user != null && WindowInsets.ime.getBottom(LocalDensity.current) == 0) {
                            Box(Modifier.fillMaxWidth().navigationBarsPadding(), contentAlignment = Alignment.Center) {
                                GlassPanel(Modifier.widthIn(max = 640.dp).fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp)) {
                                    NavigationBar(containerColor = Color.Transparent, tonalElevation = 0.dp,
                                        windowInsets = WindowInsets(0, 0, 0, 0), modifier = Modifier.heightIn(min = 64.dp)) {
                                        CtTab.entries.forEach { item -> NavigationBarItem(selected = tab == item,
                                            onClick = { tab = item }, icon = { Icon(painterResource(item.icon), null) },
                                            label = { Text(item.label) },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant)) }
                                    }
                                }
                            }
                        }
                    }) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                        Column(Modifier.widthIn(max = 1100.dp).fillMaxWidth().fillMaxHeight()) {
                            if (selected == null) {
                                CtTopBar(
                                    modifier = Modifier.background(Brush.verticalGradient(listOf(
                                        MaterialTheme.colorScheme.surface.copy(alpha = .55f), Color.Transparent))),
                                    onBack = if (subpage) back else null,
                                    leading = {
                                        if (subpage) Text(pageTitle, style = MaterialTheme.typography.titleLarge,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 8.dp))
                                        else ModePicker(AppMode.OpenCT, changeMode)
                                    },
                                    actions = {
                                        if (account.user != null) {
                                            IconButton(onClick = { search("") }) {
                                                Icon(painterResource(R.drawable.ic_search), "搜索影视")
                                            }
                                            IconButton(onClick = { route = "settings"; selected = null; profile = "" }) {
                                                Icon(painterResource(R.drawable.ic_settings), "OpenCT 设置")
                                            }
                                        }
                                    })
                            }
                            Box(Modifier.fillMaxSize()) {
                                if (account.checking || (account.user != null && state.owner != account.user.id)) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                                } else if (account.user == null) {
                                    Box(Modifier.padding(horizontal = 16.dp)) {
                                        AccountPanel(account, qq, authMode, { music.clearChallenge(); authMode = it }, music,
                                            devices = {}, platform = {}, accountCenter = {}, editProfile = {}, library = {}, brand = "OpenCT")
                                    }
                                } else key(state.owner) {
                                    when {
                                        selected != null -> CtDetailPage(CtVideo.parse(JSONObject(selected!!)), tv, search, back)
                                        profile.isNotBlank() -> CtUserPage(profile, tv, open)
                                        route == "search" -> CtSearchPage(tv, open, sources = { route = "sources" })
                                        route == "sources" -> CtSourcesPage(tv)
                                        route == "live" -> CtLivePage(tv)
                                        route == "history" -> CtHistoryPage(tv, open)
                                        route == "settings" -> CtSettingsPage(tv, music, account.user, sources = { route = "sources" }, history = { route = "history" })
                                        tab == CtTab.HOME -> saved.SaveableStateProvider("home-${state.owner}") {
                                            CtHomePage(tv, account.user, search, open, live = { route = "live" }, sources = { route = "sources" }, history = { route = "history" }, discover = { tab = CtTab.DISCOVER })
                                        }
                                        tab == CtTab.DISCOVER -> saved.SaveableStateProvider("discover-${state.owner}") { CtDiscoverPage(tv, search) { profile = it } }
                                        tab == CtTab.FAVORITES -> CtFavoritesPage(tv, open)
                                        else -> CtMinePage(tv, account.user, history = { route = "history" }, live = { route = "live" }, settings = { route = "settings" }, profile = { profile = it })
                                    }
                                }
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
private fun CtHomePage(tv: OpenCtViewModel, user: User, search: (String) -> Unit, open: (CtVideo) -> Unit,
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
        CtChartPreview(tv, search)
    }
}

@Composable
internal fun CtVideoRow(video: CtVideo, progress: JSONObject? = null, click: () -> Unit, remove: (() -> Unit)? = null) {
    Card(onClick = click, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AsyncImage(OpenCtApi.image(video.cover), video.title, Modifier.width(60.dp).height(84.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(video.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(video.sourceName.ifBlank { video.meta }, style = MaterialTheme.typography.bodySmall)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CtSearchPage(tv: OpenCtViewModel, open: (CtVideo) -> Unit, sources: () -> Unit) {
    val state by tv.state.collectAsStateWithLifecycle()
    var word by rememberSaveable { mutableStateOf(state.query) }
    val prefs = LocalContext.current.getSharedPreferences("engine_style", Context.MODE_PRIVATE)
    var qualitySort by rememberSaveable { mutableStateOf(prefs.getBoolean("openct_quality_sort", false)) }
    var source by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(state.query) { word = state.query }
    val focus = LocalFocusManager.current
    val submit = { focus.clearFocus(); source = ""; tv.search(word) }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(word, { word = it }, label = { Text("搜索影视") }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { submit() }),
            trailingIcon = { IconButton(onClick = submit, enabled = word.isNotBlank()) { Icon(painterResource(R.drawable.ic_search), "搜索") } })
        Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!qualitySort, { qualitySort = false; prefs.edit().putBoolean("openct_quality_sort", false).apply() }, { Text("综合排序") })
            FilterChip(qualitySort, { qualitySort = true; prefs.edit().putBoolean("openct_quality_sort", true).apply() }, { Text("画质降序") })
            AssistChip(onClick = sources, label = { Text("源管理") })
        }
        if (!state.searched) {
            CtBody {
                Text("搜索历史", style = MaterialTheme.typography.titleLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tv.store?.list("searchHistory").orEmpty().forEach { q -> SuggestionChip(onClick = { word = q; tv.search(q) }, label = { Text(q) }) }
                }
                TextButton(onClick = tv::clearSearchHistory) { Text("清空搜索历史") }
            }
        } else {
            if (state.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(source.isEmpty(), { source = "" }, { Text("全部来源") })
                state.videos.distinctBy { it.source }.forEach { v -> FilterChip(source == v.source, { source = v.source }, { Text(v.sourceName.ifBlank { v.source }) }) }
            }
            Text("${state.videos.size} 条结果 · ${state.videos.map { it.source }.distinct().size} 个来源${if (state.searching) " · 搜索中" else ""}",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            state.message?.let { CtMessage(it) { tv.search(state.query) } }
            if (state.failures.isNotEmpty()) Text("${state.failures.size} 个来源未成功返回，可在源管理检测。", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
            val results = remember(state.videos, state.query, source, qualitySort) {
                state.videos.filter { source.isBlank() || it.source == source }.sortedWith(
                    if (qualitySort) compareByDescending<CtVideo> { ctQualityScore(it.videoQuality) }.thenBy { it.title }
                    else compareByDescending<CtVideo> { it.title.equals(state.query, ignoreCase = true) }.thenByDescending { ctQualityScore(it.videoQuality) })
            }
            if (!state.searching && results.isEmpty() && state.message == null) CtMessage("没有找到影片，请更换关键词或启用其它来源。")
            LazyVerticalGrid(GridCells.Adaptive(140.dp), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(results, key = { it.key }) { video -> CtPoster(video, { open(video) }, true) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CtDetailPage(video: CtVideo, tv: OpenCtViewModel, search: (String) -> Unit, back: () -> Unit) {
    val state by tv.state.collectAsStateWithLifecycle()
    var detail by remember(video.key) { mutableStateOf<CtDetail?>(null) }
    var error by remember(video.key) { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var allEpisodes by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val wantedEpisode = remember(video.key) { tv.switchIndex.also { tv.switchIndex = -1 } }
    LaunchedEffect(video.key, retry) {
        error = null
        try { detail = tv.detail(video) }
        catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message ?: "加载失败" }
    }
    val data = detail
    val display = data?.video ?: video
    val episodes = data?.episodes.orEmpty()
    val record = tv.store?.entry("watch", video.key)
    val resume = if (data != null && episodes.isNotEmpty()) {
        if (wantedEpisode >= 0) wantedEpisode.coerceIn(0, episodes.lastIndex) to 0L else ctResume(record, episodes.size)
    } else 0 to 0L
    val favorite = remember(video.key) { mutableStateOf(tv.store?.entry("favorites", video.key) != null) }
    val isFavorite = favorite.value
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item(key = "hero") {
                Box(Modifier.fillMaxWidth().height(300.dp)) {
                    AsyncImage(OpenCtApi.image(display.cover), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .28f)))
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                        Color.Black.copy(alpha = .62f), Color.Transparent, MaterialTheme.colorScheme.background))))
                    Row(Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Box(Modifier.width(112.dp).height(168.dp).clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer), contentAlignment = Alignment.Center) {
                            Icon(painterResource(R.drawable.ic_tv), null, Modifier.size(32.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .55f))
                            AsyncImage(OpenCtApi.image(display.cover), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(display.title, style = MaterialTheme.typography.headlineSmall,
                                maxLines = 3, overflow = TextOverflow.Ellipsis)
                            if (display.meta.isNotBlank()) Text(display.meta, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(
                                display.sourceName.takeIf(String::isNotBlank),
                                episodes.size.takeIf { it > 0 }?.let { "$it 集" }
                            ).joinToString(" · "), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            item(key = "actions") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = {
                        OpenCtPlayerActivity.open(context, display, resume.first, resume.second, state.owner)
                    }, enabled = episodes.isNotEmpty(), modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Icon(painterResource(R.drawable.ic_play), null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (record != null) "继续播放 · 第 ${resume.first + 1} 集" else "播放")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { favorite.value = !favorite.value; tv.toggleFavorite(display) },
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp)) {
                            Icon(painterResource(R.drawable.ic_heart), null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (isFavorite) "已收藏" else "收藏追剧")
                        }
                        OutlinedButton(onClick = {
                            tv.switchIndex = resume.first
                            search(display.title)
                        }, modifier = Modifier.weight(1f).heightIn(min = 44.dp)) {
                            Icon(painterResource(R.drawable.ic_refresh), null)
                            Spacer(Modifier.width(6.dp))
                            Text("换源")
                        }
                    }
                }
            }
            if (error != null) item(key = "error") {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CtMessage(error!!, error = true) { retry++ }
                    OutlinedButton(onClick = { search(display.title) }, modifier = Modifier.fillMaxWidth()) {
                        Text("搜索其它来源")
                    }
                }
            }
            if (data == null && error == null) item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            if (data != null) {
                if (episodes.isNotEmpty()) item(key = "episodes") {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        CtSectionHeader("选集 · ${episodes.size}") {
                            if (episodes.size > 24) TextButton(onClick = { allEpisodes = true }) { Text("全部") }
                        }
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val columns = if (maxWidth >= 600.dp) 6 else 4
                            CtEpisodeGrid(minOf(episodes.size, 24), resume.first.coerceIn(0, episodes.lastIndex), columns) { index ->
                                OpenCtPlayerActivity.open(context, data.video, index, 0, state.owner)
                            }
                        }
                    }
                } else item(key = "no-episodes") {
                    Box(Modifier.padding(horizontal = 16.dp)) { CtMessage("这个来源没有提供播放地址，可尝试换源。", error = true) }
                }
                if (data.description.isNotBlank()) item(key = "synopsis") {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        CtSectionHeader("简介")
                        CtExpandableText(data.description)
                    }
                }
            }
        }
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            CtTopBar(Modifier.align(Alignment.TopCenter).background(Brush.verticalGradient(listOf(
                Color.Black.copy(alpha = .7f), Color.Transparent))),
                onBack = back,
                leading = {
                    Text(display.title, style = MaterialTheme.typography.titleLarge, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 8.dp))
                })
        }
    }
    if (allEpisodes && data != null) {
        CtEpisodeSheet(title = "${display.title} · 选集", count = episodes.size, selected = resume.first,
            onSelect = { index -> allEpisodes = false; OpenCtPlayerActivity.open(context, data.video, index, 0, state.owner) },
            onDismiss = { allEpisodes = false })
    }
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
private fun ctQualityScore(value: String): Int = when {
    value.contains("2160") || value.contains("4K", true) -> 4
    value.contains("1080") -> 3
    value.contains("720") -> 2
    value.contains("480") -> 1
    else -> 0
}
