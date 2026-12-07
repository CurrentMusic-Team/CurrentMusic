package com.rcst20.currentmusic.engine

import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.SystemClock
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    HOME("首页", R.drawable.ic_home), DISCOVER("发现", R.drawable.ic_explore),
    LIBRARY("歌单", R.drawable.ic_library), PROFILE("我的", R.drawable.ic_user)
}

private enum class Subpage { SEARCH, DEVICES, SETTINGS, PLATFORM, ACCOUNT, WELCOME }

@Composable
internal fun MusicScreen(model: EngineViewModel, incomingAuthorization: AuthorizationRequest?, consumeAuthorization: () -> Unit,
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
    val playerState = rememberSaveableStateHolder()
    var searchSeed by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf(AuthMode.PASSWORD) }
    var binding by rememberSaveable { mutableStateOf(Provider.NETEASE) }
    var accountInitial by rememberSaveable { mutableStateOf(AccountSection.OVERVIEW) }
    var authorization by remember { mutableStateOf<AuthorizationRequest?>(null) }
    val appContext = LocalContext.current.applicationContext
    val preferences = remember(appContext) { appContext.getSharedPreferences("engine_style", Context.MODE_PRIVATE) }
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
            route == Subpage.SETTINGS -> ApiTopic.OVERVIEW
            playlist != null -> if (playlist?.sharedView == true) ApiTopic.SHARE_PLAYLIST else ApiTopic.PLAYLIST_DETAIL
            entry != null -> ApiTopic.platform(requireNotNull(entry).provider)
            tab == MainTab.HOME -> ApiTopic.platform(catalog.provider)
            tab == MainTab.DISCOVER -> if (showCommunity) ApiTopic.COMMUNITY else ApiTopic.platform(catalog.provider)
            tab == MainTab.LIBRARY -> ApiTopic.LIBRARY
            else -> ApiTopic.auth(mode)
        }
        CompositionLocalProvider(LocalGlassEnabled provides appearance.glass, LocalCoverMistEnabled provides appearance.mist) {
            ApiHelpHost(helpTopic) {
                Scaffold(
                    modifier = Modifier.engineBackdrop().imePadding(),
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    bottomBar = {
                        val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                        if (!playerOpen && !keyboardVisible && (!subpage || now.track != null)) Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            if (now.track != null) {
                                MiniPlayer(now, model, open = { playerOpen = true }, login = login,
                                    qqAuthorized = qq.authorized, loggedIn = account.user != null, withNavigation = !subpage)
                            }
                            if (!subpage) {
                                GlassPanel(Modifier.navigationBarsPadding().widthIn(max = 640.dp).fillMaxWidth()
                                    .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                                    artwork = now.track?.artwork.orEmpty()) {
                                    NavigationBar(containerColor = Color.Transparent, tonalElevation = 0.dp,
                                        windowInsets = WindowInsets(0, 0, 0, 0), modifier = Modifier.heightIn(min = 64.dp)) {
                                        MainTab.entries.forEach { destination ->
                                            NavigationBarItem(
                                                selected = tab == destination,
                                                onClick = {
                                                    if (!account.busy) model.clearChallenge()
                                                    tab = destination
                                                },
                                                icon = { Icon(painterResource(destination.icon), null) },
                                                label = { Text(destination.label) },
                                                colors = NavigationBarItemDefaults.colors(
                                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant),
                                                modifier = Modifier.apiHelp(when (destination) {
                                                    MainTab.HOME, MainTab.DISCOVER -> ApiTopic.platform(catalog.provider)
                                                    MainTab.LIBRARY -> ApiTopic.LIBRARY
                                                    MainTab.PROFILE -> ApiTopic.ACCOUNT
                                                }))
                                        }
                                    }
                                }
                            }
                        }
                    }
                ) { padding ->
                    PlayerHost(expanded = playerOpen && now.track != null, player = {
                        BackHandler(onBack = back)
                        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                            playerState.SaveableStateProvider("player") {
                                NowPlayingScreen(now, model, account.user != null, qq.authorized, back, login, trackActions)
                            }
                        }
                    }) {
                        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                            Column(Modifier.widthIn(max = 900.dp).fillMaxSize()) {
                                val title = when {
                                    entry != null -> entry?.category?.label.orEmpty()
                                    playlist != null -> if (playlist?.sharedView == true) "分享歌单" else "歌单"
                                    route == Subpage.SEARCH -> "搜索"
                                    route == Subpage.ACCOUNT -> "账号与安全"
                                    route == Subpage.WELCOME -> "欢迎使用"
                                    route == Subpage.DEVICES -> "设备管理"
                                    route == Subpage.SETTINGS -> "设置"
                                    route == Subpage.PLATFORM -> binding.label
                                    tab == MainTab.HOME -> stringResource(R.string.app_name)
                                    else -> tab.label
                                }
                                GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                                    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 3.dp, bottom = 3.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (subpage) FilledTonalIconButton(onClick = back, modifier = Modifier.apiHelp()) { Icon(painterResource(R.drawable.ic_back), "返回") }
                                        if (!subpage && tab == MainTab.HOME) ModePicker(AppMode.OpenCM, changeMode, Modifier.weight(1f))
                                        else Text(title, style = MaterialTheme.typography.titleLarge,
                                            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (!subpage) {
                                            if (tab != MainTab.HOME) FilledTonalIconButton(onClick = { openSearch("") }, modifier = Modifier.apiHelp(ApiTopic.platform(catalog.provider))) { Icon(painterResource(R.drawable.ic_search), "搜索") }
                                            IconButton(onClick = { route = Subpage.SETTINGS }, modifier = Modifier.apiHelp(ApiTopic.THEME)) { Icon(painterResource(R.drawable.ic_settings), "设置") }
                                        }
                                    }
                                }
                                val catalogEntry = entry
                                val cloudPlaylist = playlist
                                when {
                                    catalogEntry != null -> CatalogDetailPage(catalogEntry, model, trackActions)
                                    cloudPlaylist != null -> CloudDetailPage(cloudPlaylist, model, actions = { track ->
                                        if (account.user == null) login() else {
                                            favoriteSource = if (cloudPlaylist.aggregate) "aggregate" else "native"
                                            trackMenu = track
                                        }
                                    }, deleted = { playlist = null }, login = login)
                                    route == Subpage.SEARCH -> SearchPanel(catalog, searchSeed, model, { entry = it }, trackActions, openHome)
                                    route == Subpage.ACCOUNT -> account.user?.let { user ->
                                        AccountCenter(user, account.revision, model, accountInitial, authorization,
                                            welcome = { route = Subpage.WELCOME },
                                            authorizationDone = { authorization = null; accountInitial = AccountSection.OVERVIEW })
                                    }
                                    route == Subpage.WELCOME -> account.user?.let { user ->
                                        WelcomePage(user, security = {
                                            preferences.edit().putBoolean("welcome.${user.id}", true).apply()
                                            accountInitial = AccountSection.SECURITY; route = Subpage.ACCOUNT
                                        }, complete = finishWelcome)
                                    }
                                    route == Subpage.DEVICES -> DevicesPage(account.user, model)
                                    route == Subpage.PLATFORM -> PlatformAccountPage(binding, account.user, model)
                                    route == Subpage.SETTINGS -> SettingsPage(model, appearance.theme, {
                                        appearance.theme(it)
                                    }, glass = appearance.glass, changeGlass = {
                                        appearance.glass(it)
                                    }, mist = appearance.mist, changeMist = {
                                        appearance.mist(it)
                                    }, signedIn = account.user != null, openAccount = openAccount, openDevices = {
                                        devicesFromSettings = true
                                        route = Subpage.DEVICES
                                    }, openPlatform = { binding = it; route = Subpage.PLATFORM })
                                    tab == MainTab.HOME -> HomePage(catalog.provider, account.user, model, { openSearch("") }, { entry = it },
                                        library = { tab = MainTab.LIBRARY }, discover = { showCommunity = false; tab = MainTab.DISCOVER },
                                        actions = trackActions)
                                    tab == MainTab.DISCOVER -> Column(Modifier.fillMaxSize()) {
                                        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            FilterChip(!showCommunity, { showCommunity = false },
                                                { ActionLabel(R.drawable.ic_explore, "音乐") }, modifier = Modifier.apiHelp(ApiTopic.platform(catalog.provider)))
                                            FilterChip(showCommunity, { showCommunity = true },
                                                { ActionLabel(R.drawable.ic_messages, "动态") }, modifier = Modifier.apiHelp(ApiTopic.COMMUNITY))
                                        }
                                        if (showCommunity) CommunityPage(account.user, model)
                                        else DiscoverPage(catalog.provider, model, openSearch, { entry = it }, openHome)
                                    }
                                    tab == MainTab.LIBRARY -> libraryState.SaveableStateProvider("library-${account.user?.id ?: 0}") {
                                        CloudPage(account.user, model, login, { playlist = it }, home = openHome, onBind = {
                                            binding = it
                                            route = Subpage.PLATFORM
                                        }, actions = { track, source ->
                                            favoriteSource = source
                                            trackMenu = track
                                        })
                                    }
                                    tab == MainTab.PROFILE -> Box(Modifier.fillMaxSize()) {
                                        AccountPanel(account, qq, mode, { model.clearChallenge(); mode = it }, model,
                                            accountCenter = openAccount,
                                            editProfile = { accountInitial = AccountSection.PROFILE; route = Subpage.ACCOUNT },
                                            library = { tab = MainTab.LIBRARY },
                                            devices = { devicesFromSettings = false; route = Subpage.DEVICES },
                                            platform = { binding = it; route = Subpage.PLATFORM })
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

/** Keep the browsing composition (including loaded pages) while only placing the visible screen. */
@Composable
private fun PlayerHost(expanded: Boolean, player: @Composable () -> Unit, browse: @Composable () -> Unit) {
    Layout(content = {
        Box(Modifier.fillMaxSize()) { browse() }
        if (expanded) Box(Modifier.fillMaxSize()) { player() }
    }) { screens, constraints ->
        val visible = screens.last().measure(constraints)
        layout(visible.width, visible.height) { visible.placeRelative(0, 0) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsPage(model: EngineViewModel, theme: ThemeChoice, change: (ThemeChoice) -> Unit,
    glass: Boolean, changeGlass: (Boolean) -> Unit, mist: Boolean, changeMist: (Boolean) -> Unit,
    signedIn: Boolean, openDevices: () -> Unit, openAccount: () -> Unit,
    openPlatform: (Provider) -> Unit) {
    val context = LocalContext.current
    val playback by model.queueState.collectAsStateWithLifecycle()
    val account by model.account.collectAsStateWithLifecycle()
    var libraryPreferences by remember(account.revision) { mutableStateOf(false) }
    val libraryClient = remember(account.revision) { model.libraryClient() }
    if (libraryPreferences && signedIn) LibraryPreferencesDialog(libraryClient, { libraryPreferences = false }, openPlatform)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SectionTitle("外观")
        GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            Column {
                FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeChoice.entries.forEach { option ->
                        FilterChip(theme == option, { change(option) }, { Text(option.label) }, modifier = Modifier.apiHelp(ApiTopic.THEME))
                    }
                }
                ListItem(headlineContent = { Text("毛玻璃效果") },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    supportingContent = { Text("面板、弹层与播放器使用半透明背景") },
                    leadingContent = { Icon(painterResource(R.drawable.ic_disc), null) },
                    trailingContent = {
                        androidx.compose.material3.Switch(glass, changeGlass, modifier = Modifier.apiHelp(ApiTopic.THEME))
                    })
                ListItem(headlineContent = { Text("封面雾化") },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    supportingContent = { Text("使用当前封面生成模糊背景；关闭后保持纯色") },
                    leadingContent = { Icon(painterResource(R.drawable.ic_tv), null) },
                    trailingContent = {
                        androidx.compose.material3.Switch(mist, changeMist, modifier = Modifier.apiHelp(ApiTopic.THEME))
                    })
            }
        }
        SectionTitle("播放")
        ListItem(headlineContent = { Text("恢复播放队列") },
            supportingContent = { Text("按账号保存队列与进度，重开应用后点击播放继续") },
            leadingContent = { Icon(painterResource(R.drawable.ic_library), null) },
            trailingContent = { androidx.compose.material3.Switch(playback.restoreEnabled, model::setRestoreEnabled,
                enabled = signedIn, modifier = Modifier.apiHelp(ApiTopic.QUEUE)) },
            modifier = Modifier.helpClickable(ApiTopic.QUEUE) { if (signedIn) model.setRestoreEnabled(!playback.restoreEnabled) })
        if (signedIn) {
            SectionTitle("曲库")
            AccountEntry("歌单与收藏来源", "自动、平台歌单或流声聚合，跨端保存", R.drawable.ic_library,
                ApiTopic.LIBRARY_PREFERENCES) { libraryPreferences = true }
        }
        SectionTitle("应用")
        UpdateEntry()
        SectionTitle("开发者")
        ListItem(headlineContent = { Text("流声引擎完整 API 文档") },
            supportingContent = { Text("接入指南、全部接口、参数与调用示例") },
            leadingContent = { Icon(painterResource(R.drawable.ic_book), null) },
            trailingContent = { Icon(painterResource(R.drawable.ic_chevron), null) },
            modifier = Modifier.helpClickable(ApiTopic.OVERVIEW) { context.openApiDocs() })
        Text("长按功能入口，选择「如何调用它？」可直达对应章节。",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
        if (signedIn) {
            SectionTitle("账户与安全")
            AccountEntry("账号与安全", "资料、密码、登录保护与应用授权", R.drawable.ic_shield, ApiTopic.ACCOUNT, openAccount)
            ListItem(colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                headlineContent = { Text("设备管理") },
                leadingContent = { Icon(painterResource(R.drawable.ic_devices), null) },
                trailingContent = { Icon(painterResource(R.drawable.ic_chevron), null) },
                modifier = Modifier.helpClickable(ApiTopic.DEVICES, onClick = openDevices))
        }
    }
}

@Composable
private fun SearchPanel(
    state: CatalogState, seed: String, model: EngineViewModel,
    open: (CatalogEntry) -> Unit, actions: (Track) -> Unit, home: () -> Unit
) {
    var keyword by rememberSaveable(seed) { mutableStateOf(seed.ifBlank { state.query }) }
    var submitted by rememberSaveable(seed) { mutableStateOf(seed.ifBlank { state.query }) }
    var category by rememberSaveable(state.provider) { mutableStateOf(Category.SONG) }
    var version by remember { mutableStateOf(0) }
    var suggestions by remember { mutableStateOf(emptyList<String>()) }
    val focus = LocalFocusManager.current
    val submit: (String) -> Unit = { input ->
        val query = input.trim().take(state.provider.searchLimit)
        if (query.isNotEmpty()) {
            focus.clearFocus()
            keyword = query
            submitted = query
            version++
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
    GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = keyword, onValueChange = { keyword = it.take(state.provider.searchLimit) },
                placeholder = { Text("搜索歌曲、歌手、专辑") }, singleLine = true,
                shape = RoundedCornerShape(28.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit(keyword) }),
                modifier = Modifier.weight(1f).testTag("search-input"))
            FilledIconButton(onClick = { submit(keyword) }, enabled = keyword.isNotBlank(), modifier = Modifier.apiHelp(ApiTopic.platform(state.provider))) {
                Icon(painterResource(R.drawable.ic_search), "执行搜索")
            }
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
        LazyColumn(Modifier.fillMaxSize().testTag("search-suggestions")) {
            items(suggestions.take(8)) { word ->
                ListItem(headlineContent = { Text(word) }, leadingContent = { Icon(painterResource(R.drawable.ic_search), null) },
                    modifier = Modifier.helpClickable { submit(word) })
            }
        }
        return
    }
    if (category != Category.SONG) {
        CatalogSearchResults(submitted, state.provider, category, version, model, open)
        return
    }
    if (!state.searched) return
    LazyColumn(Modifier.fillMaxSize().testTag("search-results")) {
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
