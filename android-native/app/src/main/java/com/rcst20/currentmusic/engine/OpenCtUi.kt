package com.rcst20.currentmusic.engine

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

private enum class CtTab(val label: String, val icon: Int) {
    HOME("首页", R.drawable.ic_home),
    DISCOVER("发现", R.drawable.ic_explore),
    FAVORITES("收藏", R.drawable.ic_library),
    MINE("我的", R.drawable.ic_user)
}

private data class CtDestination(val key: String, val depth: Int, val tabIndex: Int)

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
    var screenOwner by rememberSaveable { mutableLongStateOf(state.owner) }
    var profile by rememberSaveable { mutableStateOf("") }
    var authMode by rememberSaveable { mutableStateOf(AuthMode.PASSWORD) }
    var accountInitial by rememberSaveable { mutableStateOf(AccountSection.OVERVIEW) }
    var devicesFromSettings by rememberSaveable { mutableStateOf(false) }
    val saved = rememberSaveableStateHolder()
    val search: (String) -> Unit = { word -> clearSearchSubject(); route = "search"; details = emptyList(); if (word.isNotBlank()) tv.search(word) }
    val open: (CtVideo) -> Unit = { video ->
        val film = tv.restoreSubject(video, searchSubject.takeIf { route == "search" })
        tv.rememberSubject(film)
        val raw = film.toJson().toString()
        if (details.lastOrNull() != raw) details = details + raw
        profile = ""
    }
    val back: () -> Unit = {
        when {
            selected != null -> details = details.dropLast(1)
            profile.isNotBlank() -> profile = ""
            route == "account" -> { accountInitial = AccountSection.OVERVIEW; route = "settings" }
            route == "devices" && devicesFromSettings -> { devicesFromSettings = false; route = "settings" }
            else -> route = ""
        }
    }
    LaunchedEffect(state.owner) {
        if (screenOwner != state.owner) { details = emptyList(); profile = ""; route = ""; searchSubjectRaw = ""; screenOwner = state.owner }
        if (state.owner > 0) { runCatching { tv.sources() }.onFailure { tv.message(it.message) }; tv.syncNow() }
    }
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
        val hazeState = rememberHazeState()
        val density = LocalDensity.current
        val keyboardVisible = WindowInsets.ime.getBottom(density) > 0
        val subpage = route.isNotBlank() || selected != null || profile.isNotBlank()
        var headerHeightPx by remember { mutableIntStateOf(0) }
        var dockHeightPx by remember { mutableIntStateOf(0) }
        val navBottomFallback = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val shellTop = with(density) { headerHeightPx.toDp() }
        val dockTabs = remember {
            CtTab.entries.map { DockTab(it.name, it.label, it.icon) }
        }
        val semanticColors = if (dark) DarkSemanticColors else LightSemanticColors

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val widthClass = windowWidthClass(maxWidth)
            val useRail = widthClass == WindowWidthClass.EXPANDED && !subpage && account.user != null && !keyboardVisible
            val showDock = !subpage && account.user != null && !keyboardVisible && !useRail
            val shellStart = if (useRail) EngineSpacing.NavRailWidth else 0.dp
            val shellBottom = if (showDock) with(density) { dockHeightPx.toDp() }.coerceAtLeast(88.dp) else navBottomFallback

            CompositionLocalProvider(
                LocalGlassEnabled provides appearance.glass,
                LocalCoverMistEnabled provides appearance.mist,
                LocalSemanticColors provides semanticColors,
                LocalWindowWidthClass provides widthClass,
                LocalHazeState provides hazeState,
                LocalShellPadding provides PaddingValues(start = shellStart, top = shellTop, bottom = shellBottom)
            ) {
                ApiHelpHost(ApiTopic.OVERVIEW) {
                    Surface(
                        modifier = Modifier.fillMaxSize().imePadding(),
                        color = MaterialTheme.colorScheme.background,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ) {
                        val reduced = LocalReducedMotion.current
                        val detailKey = if (account.user != null && !account.checking) selected else null
                        AnimatedContent(
                            targetState = detailKey,
                            contentKey = { it ?: "__main__" },
                            transitionSpec = {
                                EngineMotion.pageTransition(enteringSubpage = targetState != null, reduced = reduced)
                            },
                            modifier = Modifier.fillMaxSize(),
                            label = "ct-detail-host"
                        ) { activeSelected ->
                            if (activeSelected != null) {
                                key(state.owner, activeSelected) {
                                    val video = tv.restoreSubject(CtVideo.parse(JSONObject(activeSelected)))
                                    if (video.isCatalog) CtCatalogDetailPage(
                                        video, tv, open,
                                        onSources = { details = emptyList(); route = "sources" },
                                        onSearch = search,
                                        onBack = back
                                    )
                                    else CtDetailPage(video, tv, onBack = back)
                                }
                            } else {
                                Box(Modifier.fillMaxSize()) {
                                    Box(Modifier.fillMaxSize().hazeSource(hazeState), contentAlignment = Alignment.TopCenter) {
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
                                            val ctDest = remember(profile, route, tab) {
                                                when {
                                                    profile.isNotBlank() -> CtDestination("profile:$profile", depth = 1, tabIndex = tab.ordinal)
                                                    route.isNotBlank() -> CtDestination("route:$route", depth = 1, tabIndex = tab.ordinal)
                                                    else -> CtDestination("tab:${tab.name}", depth = 0, tabIndex = tab.ordinal)
                                                }
                                            }
                                            AnimatedContent(
                                                targetState = ctDest,
                                                contentKey = { it.key },
                                                transitionSpec = {
                                                    when {
                                                        targetState.depth != initialState.depth ->
                                                            EngineMotion.pageTransition(enteringSubpage = targetState.depth > initialState.depth, reduced = reduced)
                                                        targetState.depth == 0 ->
                                                            EngineMotion.tabTransition(direction = targetState.tabIndex - initialState.tabIndex, reduced = reduced)
                                                        else ->
                                                            EngineMotion.pageTransition(enteringSubpage = true, reduced = reduced)
                                                    }
                                                },
                                                modifier = Modifier.fillMaxSize(),
                                                label = "ct-main-dest"
                                            ) { target ->
                                                when {
                                                    target.key.startsWith("profile:") -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                                        Box(Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize()) {
                                                            CtUserPage(profile, tv, open)
                                                        }
                                                    }
                                                    target.key == "route:search" -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                                        Box(Modifier.widthIn(max = EngineSpacing.MaxGridWidth).fillMaxSize()) {
                                                            CtSearchPage(tv, open, sources = { route = "sources" }, subject = searchSubject, clearSubject = clearSearchSubject)
                                                        }
                                                    }
                                                    target.key == "route:sources" -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                                        Box(Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize()) {
                                                            CtSourcesPage(tv)
                                                        }
                                                    }
                                                    target.key == "route:live" -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                                        Box(Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize()) {
                                                            CtLivePage(tv)
                                                        }
                                                    }
                                                    target.key == "route:history" -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                                        Box(Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize()) {
                                                            CtHistoryPage(tv, open)
                                                        }
                                                    }
                                                    target.key == "route:account" -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                                        Box(Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize()) {
                                                            AccountCenter(account.user, account.revision, music, accountInitial, null,
                                                                welcome = { route = "settings" },
                                                                authorizationDone = { accountInitial = AccountSection.OVERVIEW })
                                                        }
                                                    }
                                                    target.key == "route:devices" -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                                        Box(Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize()) {
                                                            DevicesPage(account.user, music)
                                                        }
                                                    }
                                                    target.key == "route:settings" -> UnifiedSettingsPage(
                                                        activeMode = AppMode.OpenCT,
                                                        tv = tv,
                                                        music = music,
                                                        user = account.user,
                                                        appearance = appearance,
                                                        openAccount = { accountInitial = AccountSection.OVERVIEW; route = "account" },
                                                        openDevices = { devicesFromSettings = true; route = "devices" },
                                                        openSources = { route = "sources" },
                                                        openHistory = { route = "history" }
                                                    )
                                                    target.key == "tab:HOME" -> saved.SaveableStateProvider("home-${state.owner}") {
                                                        CtHomePage(tv, account.user, open, live = { route = "live" }, sources = { route = "sources" }, history = { route = "history" }, discover = { tab = CtTab.DISCOVER })
                                                    }
                                                    target.key == "tab:DISCOVER" -> saved.SaveableStateProvider("discover-${state.owner}") {
                                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                                            Box(Modifier.widthIn(max = EngineSpacing.MaxGridWidth).fillMaxSize()) {
                                                                CtDiscoverPage(tv, open) { profile = it }
                                                            }
                                                        }
                                                    }
                                                    target.key == "tab:FAVORITES" -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                                        Box(Modifier.widthIn(max = EngineSpacing.MaxGridWidth).fillMaxSize()) {
                                                            CtFavoritesPage(tv, open)
                                                        }
                                                    }
                                                    else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                                        Box(Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize()) {
                                                            CtMinePage(tv, account.user, history = { route = "history" }, live = { route = "live" }, sources = { route = "sources" }, settings = { route = "settings" }, profile = { profile = it })
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    val subpageTitle = when {
                                        profile.isNotBlank() -> "观影主页"
                                        route == "search" -> "搜索"
                                        route == "sources" -> "点播源管理"
                                        route == "live" -> "电视直播"
                                        route == "history" -> "观看历史"
                                        route == "settings" -> "设置"
                                        route == "account" -> "账号与安全"
                                        route == "devices" -> "设备管理"
                                        else -> ""
                                    }
                                    ProgressiveBlurHeader(
                                        Modifier.align(Alignment.TopCenter).onSizeChanged { headerHeightPx = it.height }
                                    ) {
                                        if (subpage) {
                                            IconButton(onClick = back, modifier = Modifier.engineFocusRing(CircleShape)) {
                                                Icon(painterResource(R.drawable.ic_back), "返回")
                                            }
                                            Text(
                                                subpageTitle,
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                        } else {
                                            ModePicker(AppMode.OpenCT, changeMode)
                                            Spacer(Modifier.weight(1f))
                                        }
                                        if (account.user != null && !subpage) {
                                            IconButton(onClick = { search("") }, modifier = Modifier.engineFocusRing(CircleShape)) {
                                                Icon(painterResource(R.drawable.ic_search), "搜索影视")
                                            }
                                            IconButton(
                                                onClick = { route = "settings"; details = emptyList(); profile = "" },
                                                modifier = Modifier.engineFocusRing(CircleShape)
                                            ) {
                                                Icon(painterResource(R.drawable.ic_settings), "设置")
                                            }
                                        }
                                    }

                                    if (useRail) {
                                        AdaptiveNavRail(
                                            tabs = dockTabs,
                                            selectedId = tab.name,
                                            onSelect = { picked -> tab = CtTab.valueOf(picked.id) },
                                            modifier = Modifier.align(Alignment.CenterStart)
                                        )
                                    }

                                    AnimatedVisibility(
                                        visible = showDock,
                                        enter = EngineMotion.floatingBarEnter(reduced),
                                        exit = EngineMotion.floatingBarExit(reduced),
                                        modifier = Modifier.align(Alignment.BottomCenter)
                                    ) {
                                        FloatingNavDock(
                                            tabs = dockTabs,
                                            selectedId = tab.name,
                                            onSelect = { picked -> tab = CtTab.valueOf(picked.id) },
                                            modifier = Modifier.onSizeChanged { dockHeightPx = it.height }
                                        )
                                    }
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
}

@Composable
internal fun CtBody(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(shellContentPadding(horizontal = CtDimens.Page, extraTop = 12.dp, extraBottom = 24.dp)),
        verticalArrangement = Arrangement.spacedBy(14.dp), content = content
    )
}

@Composable
internal fun CtMessage(text: String, error: Boolean = false, retry: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (error) colors.errorContainer else colors.surfaceContainerLow,
        contentColor = if (error) colors.onErrorContainer else colors.onSurface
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
private fun CtQuickShortcutPill(icon: Int, label: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .5f
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        modifier = Modifier.engineFocusRing(CircleShape).enginePressScale(interaction, 0.965f),
        shape = CircleShape,
        color = colors.surfaceContainerLow,
        border = BorderStroke(0.5.dp, if (dark) Color.White.copy(alpha = .08f) else Color.Black.copy(alpha = .06f))
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(icon), null, Modifier.size(16.dp), tint = colors.primary)
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
private fun CtHeroBanner(
    items: List<JSONObject>?,
    error: String?,
    onRetry: () -> Unit,
    listState: LazyListState,
    open: (CtVideo) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .5f
    val reduced = LocalReducedMotion.current
    val bannerHeight = 356.dp
    if (items == null && error == null) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(bannerHeight)
                .background(colors.surfaceContainerLow)
        )
        return
    }
    val featured = items.orEmpty().take(5).map { ctChartItem(it, "豆瓣") }
    if (featured.isEmpty()) return
    val pagerState = rememberPagerState(pageCount = { featured.size })
    val scope = rememberCoroutineScope()
    LaunchedEffect(featured.size, reduced, pagerState.isScrollInProgress) {
        if (reduced || featured.size <= 1 || pagerState.isScrollInProgress) return@LaunchedEffect
        while (true) {
            delay(6_000)
            if (!pagerState.isScrollInProgress) {
                pagerState.animateScrollToPage((pagerState.currentPage + 1) % featured.size)
            }
        }
    }
    val heroScrollPx by remember(listState) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else 1200f
        }
    }
    Box(Modifier.fillMaxWidth().height(bannerHeight).clipToBounds()) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val video = featured[page]
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .fillMaxSize()
                    .engineFocusRing(RectangleShape)
                    .clickable(interactionSource = interaction, indication = LocalIndication.current) { open(video) }
            ) {
                AsyncImage(
                    model = OpenCtApi.image(video.cover),
                    contentDescription = video.title,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        if (!reduced) {
                            translationY = heroScrollPx * 0.36f
                            val zoom = 1f + (heroScrollPx / 1800f).coerceIn(0f, 0.055f)
                            scaleX = zoom
                            scaleY = zoom
                        }
                    },
                    contentScale = ContentScale.Crop
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to colors.background.copy(alpha = if (dark) .56f else .72f),
                                0.34f to Color.Transparent,
                                0.65f to colors.background.copy(alpha = .76f),
                                1f to colors.background
                            )
                        )
                )
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .graphicsLayer {
                            if (!reduced) {
                                alpha = (1f - heroScrollPx / 720f).coerceIn(0.15f, 1f)
                                translationY = -heroScrollPx * 0.10f
                            }
                        }
                        .padding(horizontal = CtDimens.Page, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = colors.primary.copy(alpha = if (dark) .22f else .14f),
                            contentColor = colors.primary,
                            shape = CircleShape
                        ) {
                            Text(
                                "本周热映 #${page + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        CtRatingBadge(video)
                    }
                    Text(
                        video.title,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { open(video) },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Icon(painterResource(R.drawable.ic_play), null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("查看详情", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        }
                        if (video.year.isNotBlank()) {
                            Text(
                                video.year,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        if (featured.size > 1) {
            Row(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = CtDimens.Page, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(featured.size) { index ->
                    val selected = pagerState.currentPage == index
                    val dotWidth by animateDpAsState(
                        targetValue = if (selected) 16.dp else 6.dp,
                        animationSpec = EngineMotion.microSpring(reduced),
                        label = "ct-hero-dot-w"
                    )
                    val dotColor by animateColorAsState(
                        targetValue = if (selected) colors.primary else colors.onSurfaceVariant.copy(alpha = .45f),
                        animationSpec = EngineMotion.microSpring(reduced),
                        label = "ct-hero-dot-c"
                    )
                    Box(
                        Modifier
                            .size(width = 28.dp, height = 40.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Tab, onClickLabel = "切换到第 ${index + 1} 部精选") {
                                scope.launch { pagerState.animateScrollToPage(index) }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier
                                .width(dotWidth)
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CtContinueCard(video: CtVideo, progress: JSONObject, onClick: () -> Unit) {
    val duration = progress.optLong("duration")
    val position = progress.optLong("position")
    val ratio = if (duration > 0) (position.toDouble() / duration.toDouble()).toFloat().coerceIn(0f, 1f) else 0f
    val posterShape = RoundedCornerShape(12.dp)
    CtSurfaceCard(modifier = Modifier.width(248.dp), onClick = onClick, shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.width(62.dp).height(92.dp)
                    .shadow(6.dp, posterShape, ambientColor = Color.Black.copy(alpha = .24f))
                    .clip(posterShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                Icon(painterResource(R.drawable.ic_tv), null, Modifier.align(Alignment.Center).size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .42f))
                AsyncImage(OpenCtApi.image(video.cover), video.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = .58f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(painterResource(R.drawable.ic_play), null, Modifier.size(13.dp), tint = Color.White)
                }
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
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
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

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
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
    var hotData by remember { mutableStateOf<List<JSONObject>?>(null) }
    var hotTvData by remember { mutableStateOf<List<JSONObject>?>(null) }
    var hotError by remember { mutableStateOf<String?>(null) }
    var hotRetry by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(hotRetry) {
        hotError = null
        try {
            hotData = tv.api.call("/api/hot-list", mapOf("id" to "douban_movie_weekly"))
                .optJSONArray("items")?.objects().orEmpty().take(15)
            hotTvData = runCatching {
                tv.api.call("/api/hot-list", mapOf("id" to "douban_tv_chinese"))
                    .optJSONArray("items")?.objects().orEmpty().take(12)
            }.getOrNull()
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { hotError = e.message }
        finally { refreshing = false }
    }
    val shell = LocalShellPadding.current
    val pagePad = enginePagePadding()
    val reduced = LocalReducedMotion.current
    val listState = rememberLazyListState()
    val shortcutsStuck by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex >= 1 } }
    val stickyTopPad by animateDpAsState(
        targetValue = if (shortcutsStuck) shell.calculateTopPadding() else 0.dp,
        animationSpec = EngineMotion.decelTween(EngineMotion.DurationTab, reduced),
        label = "ct-home-sticky-top"
    )
    val stickyBgAlpha = if (shortcutsStuck) 0.94f else 0f
    val hotShelf = remember(hotData) {
        val list = hotData.orEmpty()
        if (list.size > 5) list.drop(5) else list
    }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { refreshing = true; hotRetry++ },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = shell.calculateLeftPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
                top = 0.dp,
                bottom = shell.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "hero") {
                CtHeroBanner(hotData, hotError, { hotRetry++ }, listState, open)
            }
            stickyHeader(key = "shortcuts") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = stickyBgAlpha))
                        .padding(top = stickyTopPad)
                ) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = pagePad, vertical = if (shortcutsStuck) 8.dp else 0.dp)
                    ) {
                        items(entries, key = { it.second }) { (icon, label, action) ->
                            CtQuickShortcutPill(icon, label, action)
                        }
                    }
                    if (shortcutsStuck) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .28f))
                    }
                }
            }
            if (!state.connected) item(key = "sync-banner") {
                CtSurfaceCard(Modifier.padding(horizontal = pagePad)) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("开启 CurrentTV 云同步", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("跨设备同步收藏、观看进度与常用源（${user.name}）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FilledTonalButton(onClick = { tv.connect() }, enabled = !state.busy, shape = CircleShape) {
                            Text(if (state.busy) "连接中…" else "连接")
                        }
                    }
                }
            }
            state.message?.let { message ->
                item(key = "message") {
                    Box(Modifier.padding(horizontal = pagePad)) { CtMessage(message) }
                }
            }
            if (recent.isNotEmpty()) {
                item(key = "continue") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CtSectionHeader("继续观看", Modifier.padding(horizontal = pagePad)) {
                            TextButton(onClick = history) { Text("查看全部") }
                        }
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap),
                            contentPadding = PaddingValues(horizontal = pagePad)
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
                    CtSectionHeader("更多热门电影", Modifier.padding(horizontal = pagePad)) {
                        TextButton(onClick = discover) { Text("查看全部") }
                    }
                    hotError?.let {
                        Box(Modifier.padding(horizontal = pagePad)) { CtMessage(it, error = true) { hotRetry++ } }
                    }
                    if (hotData == null && hotError == null) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap),
                            contentPadding = PaddingValues(horizontal = pagePad)
                        ) {
                            items(4) { CtPosterSkeleton(Modifier.width(CtDimens.PosterWidth)) }
                        }
                    }
                    if (hotShelf.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap),
                            contentPadding = PaddingValues(horizontal = pagePad)
                        ) {
                            val rankOffset = if ((hotData?.size ?: 0) > 5) 6 else 1
                            itemsIndexed(hotShelf, key = { _, it -> it.value("id") + it.value("title") }) { index, item ->
                                val video = ctChartItem(item, "豆瓣")
                                CtPosterCard(
                                    video, { open(video) },
                                    Modifier.width(CtDimens.PosterWidth), showSource = false, rank = index + rankOffset
                                )
                            }
                        }
                    }
                }
            }
            val tvRows = hotTvData.orEmpty()
            if (tvRows.isNotEmpty()) {
                item(key = "hot-tv") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CtSectionHeader("热门剧集", Modifier.padding(horizontal = pagePad)) {
                            TextButton(onClick = discover) { Text("发现更多") }
                        }
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap),
                            contentPadding = PaddingValues(horizontal = pagePad)
                        ) {
                            itemsIndexed(tvRows, key = { _, it -> "tv:" + it.value("id") + it.value("title") }) { index, item ->
                                val video = ctChartItem(item, "豆瓣")
                                CtPosterCard(
                                    video, { open(video) },
                                    Modifier.width(CtDimens.PosterWidth), showSource = false, rank = index + 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CtVideoRow(video: CtVideo, progress: JSONObject? = null, click: () -> Unit, remove: (() -> Unit)? = null) {
    val posterShape = RoundedCornerShape(10.dp)
    CtSurfaceCard(onClick = click, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                Modifier.width(64.dp).height(96.dp)
                    .shadow(4.dp, posterShape, ambientColor = Color.Black.copy(alpha = .2f))
                    .clip(posterShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                Icon(painterResource(R.drawable.ic_tv), null, Modifier.align(Alignment.Center).size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .42f))
                AsyncImage(OpenCtApi.image(video.cover), video.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(video.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    }
                }
            }
            remove?.let {
                IconButton(onClick = it, modifier = Modifier.engineFocusRing(CircleShape)) {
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
    val rawFavorites = remember(state.revision) {
        tv.store?.map("favorites").orEmpty().map { row ->
            CtVideo.parse(row) to (row.value("watchStatus").takeIf { it in setOf("want", "watching", "watched") } ?: "want")
        }
    }
    var statusFilter by rememberSaveable { mutableStateOf("all") }
    var managing by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf<CtVideo?>(null) }
    var statusEditing by remember { mutableStateOf<CtVideo?>(null) }
    val wantCount = rawFavorites.count { it.second == "want" }
    val watchingCount = rawFavorites.count { it.second == "watching" }
    val watchedCount = rawFavorites.count { it.second == "watched" }
    val favorites = remember(rawFavorites, statusFilter) {
        if (statusFilter == "all") rawFavorites else rawFavorites.filter { it.second == statusFilter }
    }
    val shell = LocalShellPadding.current
    LaunchedEffect(rawFavorites.isEmpty()) { if (rawFavorites.isEmpty()) managing = false }
    Column(Modifier.fillMaxSize().padding(top = shell.calculateTopPadding())) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("收藏与追剧", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    if (managing) "点击海报右上角移除收藏" else "共 ${rawFavorites.size} 部 · 长按海报切换状态或移出",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (rawFavorites.isNotEmpty()) {
                FilledTonalButton(onClick = { managing = !managing }, shape = CircleShape) {
                    Text(if (managing) "完成" else "管理")
                }
            }
        }
        if (rawFavorites.isNotEmpty()) {
            CtFilterRow {
                CtFilterPill("全部 (${rawFavorites.size})", selected = statusFilter == "all") { statusFilter = "all" }
                CtFilterPill("想看 ($wantCount)", selected = statusFilter == "want") { statusFilter = "want" }
                CtFilterPill("在看 ($watchingCount)", selected = statusFilter == "watching") { statusFilter = "watching" }
                CtFilterPill("已看 ($watchedCount)", selected = statusFilter == "watched") { statusFilter = "watched" }
            }
        }
        if (favorites.isEmpty()) {
            Box(Modifier.padding(horizontal = CtDimens.Page, vertical = 8.dp)) {
                CtEmptyState(
                    R.drawable.ic_heart,
                    if (rawFavorites.isEmpty()) "还没有收藏影片" else "当前分组暂无影片",
                    if (rawFavorites.isEmpty()) "在影片详情或播放页点击收藏，会在这里保留片源与选集入口。" else "试试切换到其他追剧状态分组。"
                )
            }
        } else {
            BoxWithConstraints(Modifier.weight(1f)) {
                LazyVerticalGrid(
                    GridCells.Fixed(ctPosterColumns(maxWidth)),
                    contentPadding = PaddingValues(
                        start = CtDimens.Page, end = CtDimens.Page,
                        top = 8.dp, bottom = shell.calculateBottomPadding() + 20.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(favorites, key = { it.first.key }) { (video, status) ->
                        val statusLabel = when (status) {
                            "watching" -> "在看"
                            "watched" -> "已看"
                            else -> "想看"
                        }
                        CtPosterCard(
                            video = video,
                            click = { if (managing) tv.toggleFavorite(video) else open(video) },
                            modifier = Modifier.fillMaxWidth(),
                            onLongClick = { statusEditing = video },
                            topEndOverlay = if (managing) {
                                {
                                    Box(
                                        Modifier
                                            .align(Alignment.TopEnd)
                                            .size(EngineSpacing.MinTouchTarget)
                                            .clip(CircleShape)
                                            .clickable(role = Role.Button, onClickLabel = "取消收藏 ${video.title}") {
                                                tv.toggleFavorite(video)
                                            },
                                        contentAlignment = Alignment.TopEnd
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.errorContainer,
                                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(6.dp).size(28.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(painterResource(R.drawable.ic_clear), "取消收藏 ${video.title}", Modifier.size(14.dp))
                                            }
                                        }
                                    }
                                }
                            } else {
                                {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = .85f),
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                                    ) {
                                        Text(statusLabel, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
    statusEditing?.let { film ->
        val currentStatus = tv.favoriteStatus(film)
        AlertDialog(
            onDismissRequest = { statusEditing = null },
            title = { Text(film.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("设置追剧状态（将随 CurrentTV 云同步）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("want" to "想看", "watching" to "在看", "watched" to "已看").forEach { (k, label) ->
                            FilterChip(selected = currentStatus == k, onClick = {
                                tv.setFavoriteStatus(film, k); statusEditing = null
                            }, label = { Text(label) })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { statusEditing = null; removing = film },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Text("取消收藏")
                }
            },
            dismissButton = { TextButton(onClick = { statusEditing = null }) { Text("关闭") } }
        )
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
        contentPadding = shellContentPadding(horizontal = CtDimens.Page, extraTop = 10.dp, extraBottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("观看历史", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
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
        contentPadding = shellContentPadding(horizontal = CtDimens.Page, extraTop = 10.dp, extraBottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item(key = "profile") {
            CtSurfaceCard(shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        CtAvatar(json("nickname" to user.name, "avatar" to user.avatar, "avatarDecoration" to user.avatarDecoration), 66)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(user.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (user.bio.isNotBlank()) {
                                Text(user.bio, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            } else {
                                Text("OpenCT 影视模式", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .24f))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(favCount.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("收藏追剧", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box(Modifier.width(1.dp).height(28.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = .24f)))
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
                            shape = CircleShape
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
                        Button(onClick = { tv.connect() }, enabled = !state.busy, shape = CircleShape) {
                            Text(if (state.busy) "连接中…" else "连接云同步")
                        }
                    } else {
                        FilledTonalButton(onClick = { scope.launch { tv.syncNow() } }, shape = CircleShape) {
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
                CtSettingsDivider()
                CtSettingsRow("电视直播", "管理自定义 M3U 源与频道探活", R.drawable.ic_tv, onClick = live)
                CtSettingsDivider()
                CtSettingsRow("点播源管理", "启用来源、测速与恢复隔离源", R.drawable.ic_chart, onClick = sources)
                CtSettingsDivider()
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
