package com.rcst20.currentmusic.engine

import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

class EngineApplication : Application(), ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
    internal val runtime by lazy { EngineRuntime(this) }
}

class MainActivity : ComponentActivity() {
    private var incomingAuthorization by mutableStateOf<AuthorizationRequest?>(null)
    private fun readAuthorization(intent: android.content.Intent) {
        incomingAuthorization = intent.dataString?.let { runCatching { AuthorizationRequest.parse(it) }.getOrNull() }
    }
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readAuthorization(intent)
    }
    override fun onStart() {
        super.onStart()
        (application as EngineApplication).runtime.setAppForeground(true)
    }
    override fun onStop() {
        (application as EngineApplication).runtime.setAppForeground(false)
        super.onStop()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        readAuthorization(intent)
        val model = ViewModelProvider(application as EngineApplication,
            ViewModelProvider.AndroidViewModelFactory.getInstance(application))[EngineViewModel::class.java]
        setContent { EngineScreen(model, incomingAuthorization) { incomingAuthorization = null } }
    }
}

private enum class MainTab(val label: String, val icon: Int) {
    HOME("首页", R.drawable.ic_home),
    DISCOVER("发现", R.drawable.ic_explore),
    LIBRARY("歌单", R.drawable.ic_library),
    PROFILE("我的", R.drawable.ic_user)
}

private enum class Subpage { SEARCH, DEVICES, SETTINGS, PLATFORM, ACCOUNT, WELCOME, FOOTPRINT, ASSETS, CLOUD, MEMBER_HUB }

private data class MusicDestination(val key: String, val depth: Int, val tabIndex: Int)

@Composable
internal fun MusicScreen(model: EngineViewModel, tv: OpenCtViewModel, incomingAuthorization: AuthorizationRequest?, consumeAuthorization: () -> Unit,
    changeMode: (AppMode) -> Unit, appearance: EngineAppearance) {
    val account by model.account.collectAsStateWithLifecycle()
    val catalog by model.catalog.collectAsStateWithLifecycle()
    val now by model.now.collectAsStateWithLifecycle()
    val qq by model.qq.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(MainTab.HOME) }
    var route by rememberSaveable { mutableStateOf<Subpage?>(null) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var showCommunity by rememberSaveable { mutableStateOf(false) }
    var devicesFromSettings by rememberSaveable { mutableStateOf(false) }
    var entry by remember { mutableStateOf<CatalogEntry?>(null) }
    var playlist by remember(account.revision) { mutableStateOf<CloudPlaylist?>(null) }
    var trackMenu by remember(account.revision) { mutableStateOf<Track?>(null) }
    var favoriteSource by remember(account.revision) { mutableStateOf("auto") }
    val libraryState = rememberSaveableStateHolder()
    val discoveryState = rememberSaveableStateHolder()
    val playerState = rememberSaveableStateHolder()
    var searchSeed by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf(AuthMode.PASSWORD) }
    var binding by rememberSaveable { mutableStateOf(Provider.NETEASE) }
    var accountInitial by rememberSaveable { mutableStateOf(AccountSection.OVERVIEW) }
    var authorization by remember { mutableStateOf<AuthorizationRequest?>(null) }
    val appContext = LocalContext.current.applicationContext
    val preferences = remember(appContext) { appContext.getSharedPreferences("engine_style", Context.MODE_PRIVATE) }
    val playerAppearance = remember(appContext) { PlayerAppearance(appContext) }
    val dark = when (appearance.theme) {
        ThemeChoice.DARK -> true
        ThemeChoice.LIGHT -> false
        ThemeChoice.SYSTEM -> isSystemInDarkTheme()
    }
    val window = (LocalContext.current as? ComponentActivity)?.window
    if (window != null) SideEffect {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }
    val back = {
        when {
            playerOpen -> playerOpen = false
            entry != null -> entry = null
            playlist != null -> playlist = null
            route == Subpage.WELCOME -> {
                account.user?.let { preferences.edit().putBoolean("welcome.${it.id}", true).apply() }
                route = null
            }
            route == Subpage.ACCOUNT -> { authorization = null; accountInitial = AccountSection.OVERVIEW; route = null }
            route == Subpage.DEVICES && devicesFromSettings -> {
                devicesFromSettings = false
                route = Subpage.SETTINGS
            }
            else -> route = null
        }
    }
    val login = {
        playerOpen = false
        route = null
        entry = null
        playlist = null
        tab = MainTab.PROFILE
    }
    val openSearch: (String) -> Unit = { word ->
        searchSeed = word
        route = Subpage.SEARCH
        if (word.isNotBlank()) model.search(word)
    }
    val openHome: () -> Unit = { route = null; entry = null; playlist = null; playerOpen = false; tab = MainTab.HOME }
    val trackActions: (Track) -> Unit = { track ->
        if (account.user == null) login() else {
            favoriteSource = "auto"
            trackMenu = track
        }
    }
    LaunchedEffect(incomingAuthorization) {
        if (incomingAuthorization != null) {
            authorization = incomingAuthorization
            accountInitial = AccountSection.AUTHORIZE
            playerOpen = false; entry = null; playlist = null
            if (account.user != null) route = Subpage.ACCOUNT else login()
            consumeAuthorization()
        }
    }
    LaunchedEffect(account.user?.id, account.revision, account.checking) {
        if (!account.checking) {
            val current = account.user
            if (current == null && route in listOf(Subpage.ACCOUNT, Subpage.WELCOME, Subpage.DEVICES, Subpage.PLATFORM)) login()
            else if (current != null && authorization != null) { accountInitial = AccountSection.AUTHORIZE; route = Subpage.ACCOUNT }
            else if (current != null && current.id > 0 && !preferences.getBoolean("welcome.${current.id}", false)) {
                playerOpen = false; entry = null; playlist = null; route = Subpage.WELCOME
            }
        }
    }
    val openAccount: () -> Unit = { accountInitial = AccountSection.OVERVIEW; route = Subpage.ACCOUNT }
    val finishWelcome: () -> Unit = {
        account.user?.let { preferences.edit().putBoolean("welcome.${it.id}", true).apply() }
        route = null; tab = MainTab.PROFILE
    }
    val subpage = route != null || entry != null || playlist != null

    LaunchedEffect(now.track, account.checking) {
        if (!account.checking && now.track == null) playerOpen = false
    }
    BackHandler(enabled = !playerOpen && subpage, onBack = back)

    MaterialTheme(colorScheme = if (dark) Dark else Light, shapes = EngineShapes, typography = EngineTypography) {
        val helpTopic = when {
            playerOpen -> ApiTopic.PLAYBACK
            route == Subpage.SEARCH -> ApiTopic.platform(catalog.provider)
            route == Subpage.ACCOUNT -> ApiTopic.ACCOUNT
            route == Subpage.WELCOME -> ApiTopic.WELCOME
            route == Subpage.DEVICES -> ApiTopic.DEVICES
            route == Subpage.PLATFORM -> if (binding == Provider.KUGOU) ApiTopic.KUGOU_BIND else ApiTopic.NCM_BIND
            route == Subpage.FOOTPRINT -> ApiTopic.FOOTPRINT
            route == Subpage.ASSETS -> ApiTopic.ASSETS
            route == Subpage.CLOUD -> ApiTopic.CLOUD
            route == Subpage.MEMBER_HUB -> ApiTopic.MEMBER_HUB
            route == Subpage.SETTINGS -> ApiTopic.OVERVIEW
            playlist != null -> if (playlist?.sharedView == true) ApiTopic.SHARE_PLAYLIST else ApiTopic.PLAYLIST_DETAIL
            entry != null -> ApiTopic.platform(requireNotNull(entry).provider)
            tab == MainTab.HOME -> ApiTopic.platform(catalog.provider)
            tab == MainTab.DISCOVER -> if (showCommunity) ApiTopic.COMMUNITY else ApiTopic.platform(catalog.provider)
            tab == MainTab.LIBRARY -> ApiTopic.LIBRARY
            else -> ApiTopic.auth(mode)
        }
        val hazeState = rememberHazeState()
        val density = LocalDensity.current
        val keyboardVisible = WindowInsets.ime.getBottom(density) > 0
        var headerHeightPx by remember { mutableIntStateOf(0) }
        var bottomHeightPx by remember { mutableIntStateOf(0) }
        val navBottomFallback = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val shellTop = with(density) { headerHeightPx.toDp() }
        val semanticColors = if (dark) DarkSemanticColors else LightSemanticColors
        val dockTabs = remember(catalog.provider) {
            MainTab.entries.map { destination ->
                DockTab(
                    id = destination.name,
                    label = destination.label,
                    icon = destination.icon,
                    helpTopic = when (destination) {
                        MainTab.HOME, MainTab.DISCOVER -> ApiTopic.platform(catalog.provider)
                        MainTab.LIBRARY -> ApiTopic.LIBRARY
                        MainTab.PROFILE -> ApiTopic.ACCOUNT
                    }
                )
            }
        }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val widthClass = windowWidthClass(maxWidth)
            val useRail = widthClass == WindowWidthClass.EXPANDED && !subpage && !playerOpen && !keyboardVisible
            val showBottomDock = !subpage && !playerOpen && !keyboardVisible && !useRail
            val showBottomArea = !playerOpen && !keyboardVisible && (!subpage || now.track != null) && (showBottomDock || now.track != null)
            val shellStart = if (useRail) EngineSpacing.NavRailWidth else 0.dp
            val shellBottom = if (showBottomArea) {
                with(density) { bottomHeightPx.toDp() }.coerceAtLeast(if (showBottomDock) 84.dp else 72.dp)
            } else navBottomFallback

            CompositionLocalProvider(
                LocalGlassEnabled provides appearance.glass,
                LocalCoverMistEnabled provides appearance.mist,
                LocalPlayerAppearance provides playerAppearance,
                LocalSemanticColors provides semanticColors,
                LocalWindowWidthClass provides widthClass,
                LocalHazeState provides hazeState,
                LocalShellPadding provides PaddingValues(start = shellStart, top = shellTop, bottom = shellBottom)
            ) {
            ApiHelpHost(helpTopic) {
                PlayerHost(
                    expanded = playerOpen && now.track != null,
                    player = {
                        BackHandler(onBack = back)
                        Surface(
                            Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.background,
                            contentColor = MaterialTheme.colorScheme.onBackground
                        ) {
                            playerState.SaveableStateProvider("player") {
                                NowPlayingScreen(now, model, account.user != null, qq.authorized, back, login, trackActions)
                            }
                        }
                    }
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize().imePadding(),
                        color = MaterialTheme.colorScheme.background,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            Box(Modifier.fillMaxSize().hazeSource(hazeState), contentAlignment = Alignment.TopCenter) {
                                val reduced = LocalReducedMotion.current
                                val catalogEntry = entry
                                val cloudPlaylist = playlist
                                val destination = remember(catalogEntry, cloudPlaylist, route, tab) {
                                    when {
                                        catalogEntry != null -> MusicDestination("catalog:${catalogEntry.id}:${catalogEntry.provider.name}", depth = 2, tabIndex = tab.ordinal)
                                        cloudPlaylist != null -> MusicDestination("cloud:${cloudPlaylist.id}:${cloudPlaylist.sharedView}", depth = 2, tabIndex = tab.ordinal)
                                        route != null -> MusicDestination("route:${route?.name}", depth = 1, tabIndex = tab.ordinal)
                                        else -> MusicDestination("tab:${tab.name}", depth = 0, tabIndex = tab.ordinal)
                                    }
                                }
                                AnimatedContent(
                                    targetState = destination,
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
                                    modifier = Modifier.widthIn(max = 900.dp).fillMaxSize(),
                                    label = "music-destination"
                                ) { target ->
                                    when {
                                        target.key.startsWith("catalog:") && catalogEntry != null ->
                                            CatalogDetailPage(catalogEntry, model, trackActions, login, open = { entry = it })
                                        target.key.startsWith("cloud:") && cloudPlaylist != null ->
                                            CloudDetailPage(cloudPlaylist, model, actions = { track ->
                                                if (account.user == null) login() else {
                                                    favoriteSource = if (cloudPlaylist.aggregate) "aggregate" else "native"
                                                    trackMenu = track
                                                }
                                            }, deleted = { playlist = null }, login = login)
                                        target.key == "route:SEARCH" -> SearchPanel(catalog, searchSeed, model, { entry = it }, trackActions, openHome)
                                        target.key == "route:ACCOUNT" -> account.user?.let { user ->
                                            AccountCenter(user, account.revision, model, accountInitial, authorization,
                                                welcome = { route = Subpage.WELCOME },
                                                authorizationDone = { authorization = null; accountInitial = AccountSection.OVERVIEW })
                                        }
                                        target.key == "route:WELCOME" -> account.user?.let { user ->
                                            WelcomePage(user, security = {
                                                preferences.edit().putBoolean("welcome.${user.id}", true).apply()
                                                accountInitial = AccountSection.SECURITY; route = Subpage.ACCOUNT
                                            }, complete = finishWelcome)
                                        }
                                        target.key == "route:DEVICES" -> DevicesPage(account.user, model)
                                        target.key == "route:PLATFORM" -> PlatformAccountPage(binding, account.user, model)
                                        target.key == "route:FOOTPRINT" -> FootprintPage(model, { entry = it }, trackActions, login)
                                        target.key == "route:ASSETS" -> MusicAssetsPage(model, trackActions, login)
                                        target.key == "route:CLOUD" -> MusicCloudPage(model, trackActions, login)
                                        target.key == "route:MEMBER_HUB" -> MusicMemberHubPage(model, login)
                                        target.key == "route:SETTINGS" -> UnifiedSettingsPage(
                                            activeMode = AppMode.OpenCM,
                                            tv = tv,
                                            music = model,
                                            user = account.user,
                                            appearance = appearance,
                                            openAccount = openAccount,
                                            openDevices = {
                                                devicesFromSettings = true
                                                route = Subpage.DEVICES
                                            },
                                            openPlatform = { binding = it; route = Subpage.PLATFORM }
                                        )
                                        target.key == "tab:HOME" -> HomePage(catalog.provider, account.user, model, { openSearch("") }, { entry = it },
                                            library = { tab = MainTab.LIBRARY }, discover = { showCommunity = false; tab = MainTab.DISCOVER },
                                            actions = trackActions)
                                        target.key == "tab:DISCOVER" -> Column(Modifier.fillMaxSize().padding(top = shellTop)) {
                                            CtTabs(
                                                labels = listOf("音乐", "动态"),
                                                selected = if (showCommunity) "动态" else "音乐",
                                                onSelect = { showCommunity = it == "动态" }
                                            )
                                            AnimatedContent(
                                                targetState = showCommunity,
                                                transitionSpec = {
                                                    EngineMotion.tabTransition(direction = if (targetState) 1 else -1, reduced = reduced)
                                                },
                                                label = "discover-sub"
                                            ) { communityActive ->
                                                if (communityActive) CommunityPage(account.user, model)
                                                else discoveryState.SaveableStateProvider("discover-${catalog.provider.name}") {
                                                    DiscoverPage(catalog.provider, model, openSearch, { entry = it }, openHome, login)
                                                }
                                            }
                                        }
                                        target.key == "tab:LIBRARY" -> libraryState.SaveableStateProvider("library-${account.user?.id ?: 0}") {
                                            CloudPage(account.user, model, login, { playlist = it }, home = openHome, openCatalog = { entry = it }, onBind = {
                                                binding = it
                                                route = Subpage.PLATFORM
                                            }, actions = { track, source ->
                                                favoriteSource = source
                                                trackMenu = track
                                            })
                                        }
                                        else -> Box(Modifier.fillMaxSize()) {
                                            AccountPanel(account, qq, mode, { model.clearChallenge(); mode = it }, model,
                                                accountCenter = openAccount,
                                                editProfile = { accountInitial = AccountSection.PROFILE; route = Subpage.ACCOUNT },
                                                library = { tab = MainTab.LIBRARY },
                                                devices = { devicesFromSettings = false; route = Subpage.DEVICES },
                                                platform = { binding = it; route = Subpage.PLATFORM },
                                                footprint = { route = Subpage.FOOTPRINT },
                                                assets = { route = Subpage.ASSETS },
                                                cloud = { route = Subpage.CLOUD },
                                                memberHub = { route = Subpage.MEMBER_HUB })
                                        }
                                    }
                                }
                            }

                            val title = when {
                                entry?.id?.startsWith("mv:") == true -> "MV 详情"
                                entry != null -> entry?.category?.label.orEmpty()
                                playlist != null -> if (playlist?.sharedView == true) "分享歌单" else "歌单"
                                route == Subpage.SEARCH -> "搜索"
                                route == Subpage.ACCOUNT -> "账号与安全"
                                route == Subpage.WELCOME -> "欢迎使用"
                                route == Subpage.DEVICES -> "设备管理"
                                route == Subpage.SETTINGS -> "设置"
                                route == Subpage.PLATFORM -> binding.label
                                route == Subpage.FOOTPRINT -> "听歌足迹与排行"
                                route == Subpage.ASSETS -> "音乐资产"
                                route == Subpage.CLOUD -> "音乐云盘"
                                route == Subpage.MEMBER_HUB -> "会员、服务与百科"
                                tab == MainTab.HOME -> stringResource(R.string.app_name)
                                else -> tab.label
                            }
                            ProgressiveBlurHeader(
                                Modifier.align(Alignment.TopCenter).onSizeChanged { headerHeightPx = it.height }
                            ) {
                                if (subpage) {
                                    IconButton(onClick = back, modifier = Modifier.engineFocusRing(CircleShape).apiHelp()) {
                                        Icon(painterResource(R.drawable.ic_back), "返回")
                                    }
                                }
                                if (!subpage) {
                                    ModePicker(AppMode.OpenCM, changeMode)
                                    Spacer(Modifier.weight(1f))
                                } else {
                                    Text(
                                        title,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (!subpage) {
                                    if (tab != MainTab.HOME) {
                                        IconButton(onClick = { openSearch("") }, modifier = Modifier.engineFocusRing(CircleShape).apiHelp(ApiTopic.platform(catalog.provider))) {
                                            Icon(painterResource(R.drawable.ic_search), "搜索")
                                        }
                                    }
                                    IconButton(onClick = { route = Subpage.SETTINGS }, modifier = Modifier.engineFocusRing(CircleShape).apiHelp(ApiTopic.THEME)) {
                                        Icon(painterResource(R.drawable.ic_settings), "设置")
                                    }
                                }
                            }

                            if (useRail) {
                                AdaptiveNavRail(
                                    tabs = dockTabs,
                                    selectedId = tab.name,
                                    onSelect = { picked ->
                                        if (!account.busy) model.clearChallenge()
                                        tab = MainTab.valueOf(picked.id)
                                    },
                                    modifier = Modifier.align(Alignment.CenterStart)
                                )
                            }

                            AnimatedVisibility(
                                visible = showBottomArea,
                                enter = EngineMotion.floatingBarEnter(LocalReducedMotion.current),
                                exit = EngineMotion.floatingBarExit(LocalReducedMotion.current),
                                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.fillMaxWidth().onSizeChanged { bottomHeightPx = it.height }
                                ) {
                                    if (now.track != null) {
                                        MiniPlayer(now, model, open = { playerOpen = true }, login = login,
                                            qqAuthorized = qq.authorized, loggedIn = account.user != null, withNavigation = showBottomDock)
                                    }
                                    if (showBottomDock) {
                                        FloatingNavDock(
                                            tabs = dockTabs,
                                            selectedId = tab.name,
                                            onSelect = { picked ->
                                                if (!account.busy) model.clearChallenge()
                                                tab = MainTab.valueOf(picked.id)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (qq.open) QqDialog(qq, model)
                trackMenu?.let { track -> TrackActions(track, model, favoriteSource) { trackMenu = null } }
            }
        }
        }
    }
}

/** Keep the browsing composition while animating player expand/collapse with position, scale, and clip mask. */
@Composable
private fun PlayerHost(expanded: Boolean, player: @Composable () -> Unit, browse: @Composable () -> Unit) {
    val reduced = LocalReducedMotion.current
    val progress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = EngineMotion.decelTween(EngineMotion.DurationSpatial, reduced),
        label = "player-host"
    )
    Layout(content = {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                if (progress > 0.001f) {
                    val scale = 1f - 0.045f * progress
                    scaleX = scale
                    scaleY = scale
                    alpha = 1f - 0.16f * progress
                    shape = RoundedCornerShape((24f * progress).dp)
                    clip = true
                }
            }
        ) { browse() }
        if (expanded || progress > 0.001f) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    translationY = size.height * (1f - progress)
                    val playerScale = 0.96f + 0.04f * progress
                    scaleX = playerScale
                    scaleY = playerScale
                    alpha = if (progress >= 0.999f) 1f else (progress * 1.4f).coerceIn(0f, 1f)
                    if (progress < 0.999f) {
                        shape = RoundedCornerShape((28f * (1f - progress)).dp)
                        clip = true
                    }
                }
            ) { player() }
        }
    }) { screens, constraints ->
        val showBrowse = progress < 0.999f
        val browsePlaceable = if (showBrowse) screens[0].measure(constraints) else null
        val playerPlaceable = if (screens.size > 1) screens[1].measure(constraints) else null
        val width = (playerPlaceable ?: browsePlaceable)?.width ?: constraints.maxWidth
        val height = (playerPlaceable ?: browsePlaceable)?.height ?: constraints.maxHeight
        layout(width, height) {
            browsePlaceable?.placeRelative(0, 0)
            playerPlaceable?.placeRelative(0, 0)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchPanel(
    state: CatalogState, seed: String, model: EngineViewModel,
    open: (CatalogEntry) -> Unit, actions: (Track) -> Unit, home: () -> Unit
) {
    val searchHistory by model.searchHistory.collectAsStateWithLifecycle()
    var keyword by rememberSaveable(seed) { mutableStateOf(seed.ifBlank { state.query }) }
    var submitted by rememberSaveable(seed) { mutableStateOf(seed.ifBlank { state.query }) }
    var category by rememberSaveable(state.provider) { mutableStateOf(Category.SONG) }
    var version by remember { mutableIntStateOf(0) }
    var suggestions by remember { mutableStateOf(emptyList<String>()) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { model.syncSearchHistory() }
    val submit: (String) -> Unit = { input ->
        val query = input.trim().take(state.provider.searchLimit)
        if (query.isNotEmpty()) {
            focus.clearFocus()
            keyword = query
            submitted = query
            version++
            model.recordSearchHistory(query)
            if (category == Category.SONG) model.search(query)
        }
    }
    LaunchedEffect(keyword, state.provider, submitted) {
        suggestions = emptyList()
        if (keyword.trim().length < 2 || keyword == submitted) return@LaunchedEffect
        delay(300)
        suggestions = try { model.suggestions(state.provider, keyword.trim()) }
            catch (e: CancellationException) { throw e }
            catch (_: ApiError) { emptyList() }
    }
    val shell = LocalShellPadding.current
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().padding(top = shell.calculateTopPadding())) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = keyword,
                onValueChange = { keyword = it.take(state.provider.searchLimit) },
                placeholder = { Text("搜索歌曲、歌手、专辑") },
                singleLine = true,
                shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colors.surfaceContainer,
                    unfocusedContainerColor = colors.surfaceContainerLow,
                    focusedBorderColor = colors.primary.copy(alpha = 0.55f),
                    unfocusedBorderColor = Color.Transparent
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit(keyword) }),
                modifier = Modifier.weight(1f).testTag("search-input")
            )
            FilledIconButton(
                onClick = { submit(keyword) },
                enabled = keyword.isNotBlank(),
                shape = CircleShape,
                modifier = Modifier.size(48.dp).apiHelp(ApiTopic.platform(state.provider))
            ) {
                Icon(painterResource(R.drawable.ic_search), "执行搜索")
            }
        }
        if (WindowInsets.ime.getBottom(LocalDensity.current) == 0) {
            PlatformLocation(state.provider, home)
            SearchCategories(state.provider, category) { selected ->
                category = selected
                if (selected == Category.SONG && submitted.isNotBlank() && state.query != submitted) model.search(submitted)
            }
        }
        if (suggestions.isNotEmpty()) {
            LazyColumn(
                Modifier.fillMaxSize().testTag("search-suggestions"),
                contentPadding = PaddingValues(bottom = shell.calculateBottomPadding() + 20.dp)
            ) {
                items(suggestions.take(8)) { word ->
                    ListItem(
                        headlineContent = { Text(word) },
                        leadingContent = { Icon(painterResource(R.drawable.ic_search), null) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.helpClickable { submit(word) }
                    )
                }
            }
            return@Column
        }
        if (category != Category.SONG) {
            CatalogSearchResults(submitted, state.provider, category, version, model, open)
            return@Column
        }
        if (submitted.isBlank() || (!state.searched && !state.busy)) {
            if (searchHistory.isNotEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = enginePagePadding(), vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CtSectionHeader("最近搜索") {
                        TextButton(onClick = { confirmClearHistory = true }) { Text("清空") }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        searchHistory.forEach { q ->
                            CtFilterPill(
                                label = q,
                                trailingIcon = R.drawable.ic_clear,
                                trailingDescription = "删除搜索记录 $q",
                                onTrailingClick = { model.removeSearchHistory(q) },
                                onClick = { submit(q) }
                            )
                        }
                    }
                }
            }
            if (confirmClearHistory) {
                CtConfirm(
                    "清空音乐搜索历史？",
                    "将删除当前账号的搜索记录，并在联网后同步清空。",
                    { confirmClearHistory = false }
                ) {
                    model.clearSearchHistory()
                    confirmClearHistory = false
                }
            }
            return@Column
        }
        if (!state.searched) return@Column
        LazyColumn(
            Modifier.fillMaxSize().testTag("search-results"),
            contentPadding = PaddingValues(bottom = shell.calculateBottomPadding() + 20.dp)
        ) {
            items(state.tracks, key = { "${it.provider}:${it.id}" }) { track ->
                TrackRow(track, { model.choose(track) }, actions)
            }
            item {
                when {
                    state.busy -> Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(28.dp))
                    }
                    state.error != null -> Column(Modifier.padding(horizontal = 16.dp)) {
                        Status(state.error, error = true)
                        TextButton(onClick = { model.search(state.query, more = state.nextOffset != null) }, modifier = Modifier.apiHelp(ApiTopic.platform(state.provider))) { Text("重试搜索") }
                    }
                    state.tracks.isEmpty() -> Box(Modifier.padding(16.dp)) { Status("未找到歌曲") }
                    state.nextOffset != null -> TextButton(onClick = { model.search(state.query, true) }, modifier = Modifier.apiHelp(ApiTopic.platform(state.provider))) { Text("加载更多") }
                }
            }
        }
    }
}

internal enum class AuthMode(val label: String) {
    PASSWORD("密码登录"), EMAIL("验证码登录"), REGISTER("注册"), RESET("找回密码")
}

@Composable
private fun QqDialog(state: QqState, model: EngineViewModel) {
    var channel by remember(state.channels) { mutableStateOf(state.channels.firstOrNull().orEmpty()) }
    val bitmap = remember(state.qr) {
        state.qr?.substringAfter(',')?.let {
            runCatching {
                val bytes = Base64.decode(it, Base64.NO_WRAP)
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                if (options.outWidth !in 1..1024 || options.outHeight !in 1..1024) null
                else BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }
    AlertDialog(onDismissRequest = model::closeQq, title = { Text("连接 QQ 音乐") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (bitmap != null) Image(bitmap, "QQ 音乐登录二维码", Modifier.size(200.dp).align(Alignment.CenterHorizontally))
            if (state.status.isNotBlank()) Status(state.status)
            if (!state.busy) state.channels.forEach {
                FilterChip(channel == it, { channel = it }, label = {
                    Text(when (it) { "qqmusic" -> "QQ 音乐"; "wechat" -> "微信"; "mobile" -> "手机"; else -> "QQ" })
                }, modifier = Modifier.apiHelp(ApiTopic.QQ_LOGIN))
            }
        }
    }, confirmButton = {
        if (state.channels.isNotEmpty() && !state.busy) {
            TextButton(onClick = { model.startQq(channel) }, modifier = Modifier.apiHelp(ApiTopic.QQ_LOGIN)) { Text("生成二维码") }
        }
    }, dismissButton = { TextButton(onClick = model::closeQq, modifier = Modifier.apiHelp(ApiTopic.QQ_LOGIN)) { Text("取消") } })
}

@Composable
internal fun Status(message: String, error: Boolean = false) {
    Text(message, style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}
