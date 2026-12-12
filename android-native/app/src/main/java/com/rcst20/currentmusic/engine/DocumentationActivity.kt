package com.rcst20.currentmusic.engine

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay

/** Public documentation only. This Activity receives no account token, cookie or media URL. */
class DocumentationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val topic = ApiTopic.entries.firstOrNull { it.name == intent.getStringExtra("topic") } ?: ApiTopic.OVERVIEW
        setContent {
            val choice = remember { getSharedPreferences("engine_style", MODE_PRIVATE).getString("theme", "SYSTEM") }
            val dark = when (choice) { "DARK" -> true; "LIGHT" -> false; else -> isSystemInDarkTheme() }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            val reduced = rememberReducedMotion()
            MaterialTheme(colorScheme = if (dark) Dark else Light, shapes = EngineShapes, typography = EngineTypography) {
                val glass = remember { getSharedPreferences("engine_style", MODE_PRIVATE).getBoolean("glass_effects", true) }
                CompositionLocalProvider(LocalReducedMotion provides reduced, LocalGlassEnabled provides glass) {
                    DocumentationPage(topic, ::finish)
                }
            }
        }
    }
}

private fun isDocumentUrl(value: String): Boolean {
    val uri = Uri.parse(value)
    return uri.scheme == "https" && uri.host == "music.20110208.xyz" &&
        uri.port in listOf(-1, 443) && uri.userInfo == null &&
        (uri.path == "/api-docs" || uri.path?.startsWith("/api-docs/") == true)
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun DocumentationPage(topic: ApiTopic, close: () -> Unit) {
    val context = LocalContext.current
    var localChapter by rememberSaveable { mutableStateOf(topic.local.isNotBlank()) }
    var forceSummary by rememberSaveable { mutableStateOf(false) }
    var currentUrl by rememberSaveable { mutableStateOf(topic.url) }
    var progress by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var stalled by remember { mutableStateOf(false) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var web by remember { mutableStateOf<WebView?>(null) }
    val openExternal: (String) -> Unit = { value ->
        val uri = Uri.parse(value)
        if (uri.scheme == "https" && uri.userInfo == null) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)) }
                .onFailure { error = "没有可打开此链接的浏览器" }
        }
    }
    LaunchedEffect(localChapter, currentUrl, reloadNonce) {
        stalled = false
        if (!localChapter && error == null) {
            delay(6_000)
            if (progress < 90) stalled = true
        }
    }
    val back: () -> Unit = {
        when {
            forceSummary -> forceSummary = false
            !localChapter && web?.canGoBack() == true -> { error = null; stalled = false; web?.goBack() }
            !localChapter && topic.local.isNotBlank() -> localChapter = true
            else -> close()
        }
    }
    BackHandler(onBack = back)
    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = back, modifier = Modifier.engineFocusRing(CircleShape)) {
                        Icon(painterResource(R.drawable.ic_back), "返回")
                    }
                    Column(Modifier.weight(1f)) {
                        Text(topic.title, maxLines = 1, style = MaterialTheme.typography.titleMedium)
                        Text("流声引擎 · 开发者文档", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { forceSummary = !forceSummary }, modifier = Modifier.engineFocusRing(CircleShape)) {
                        Icon(painterResource(R.drawable.ic_book), if (forceSummary) "返回在线文档" else "离线可读摘要")
                    }
                    IconButton(onClick = {
                        error = null; stalled = false; forceSummary = false
                        if (localChapter) {
                            currentUrl = ApiTopic.ENDPOINTS.url
                            localChapter = false
                        } else {
                            reloadNonce++
                            web?.loadUrl(ApiTopic.ENDPOINTS.url)
                        }
                    }, modifier = Modifier.engineFocusRing(CircleShape)) { Icon(painterResource(R.drawable.ic_library), "全部接口索引") }
                    IconButton(onClick = { openExternal(if (localChapter) topic.url else currentUrl) }, modifier = Modifier.engineFocusRing(CircleShape)) {
                        Icon(painterResource(R.drawable.ic_explore), "在浏览器打开")
                    }
                    if (!localChapter && !forceSummary) IconButton(
                        onClick = { error = null; stalled = false; reloadNonce++; web?.reload() },
                        modifier = Modifier.engineFocusRing(CircleShape)
                    ) {
                        Icon(painterResource(R.drawable.ic_refresh), "重新加载")
                    }
                }
            }
            if (localChapter || forceSummary) {
                LocalClientChapter(topic) {
                    forceSummary = false
                    currentUrl = topic.url
                    localChapter = false
                    reloadNonce++
                }
            } else {
                if (progress < 100 && error == null && !stalled) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                Box(Modifier.weight(1f)) {
                    AndroidView(modifier = Modifier.fillMaxSize(),
                        onRelease = { browser ->
                            browser.stopLoading()
                            browser.destroy()
                            if (web === browser) web = null
                        }, factory = { viewContext ->
                        WebView(viewContext).apply {
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                allowFileAccess = false
                                allowContentAccess = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                javaScriptCanOpenWindowsAutomatically = false
                                setSupportMultipleWindows(false)
                                safeBrowsingEnabled = true
                                builtInZoomControls = true
                                displayZoomControls = false
                            }
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView, newProgress: Int) {
                                    progress = newProgress
                                    if (newProgress >= 90) stalled = false
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val value = request.url.toString()
                                    if (isDocumentUrl(value)) return false
                                    if (request.isForMainFrame && request.hasGesture()) openExternal(value)
                                    return true
                                }
                                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                                    if (isDocumentUrl(url)) { currentUrl = url; error = null; stalled = false }
                                    else { view.stopLoading(); error = "此链接不属于 API 文档，请在浏览器打开" }
                                }
                                override fun onPageFinished(view: WebView, url: String) {
                                    view.evaluateJavascript(
                                        "(function(){return !!(document.body&&document.body.innerText.indexOf('正在加载接口文档')!==-1&&document.querySelectorAll('.markdown-section h1,.markdown-section h2').length===0);})()"
                                    ) { raw ->
                                        if (raw == "true") stalled = true
                                    }
                                }
                                override fun onReceivedError(view: WebView, request: WebResourceRequest, failure: WebResourceError) {
                                    if (request.isForMainFrame) error = "文档暂时无法加载，请检查网络后重试"
                                }
                                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                                    if (request.isForMainFrame) error = "文档服务返回 ${response.statusCode}，请稍后重试"
                                }
                            }
                            web = this
                            loadUrl(currentUrl.takeIf(::isDocumentUrl) ?: topic.url)
                        }
                    })
                    val fallbackNotice = error ?: if (stalled) "在线文档脚本未就绪，已保留离线可读摘要与功能入口。" else null
                    fallbackNotice?.let { message ->
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            Column(
                                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(painterResource(R.drawable.ic_book), null)
                                Text(topic.title, style = MaterialTheme.typography.titleLarge)
                                Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(localTopicSummary(topic), style = MaterialTheme.typography.bodyMedium)
                                Button(
                                    onClick = { error = null; stalled = false; reloadNonce++; web?.loadUrl(currentUrl) },
                                    modifier = Modifier.engineFocusRing(CircleShape)
                                ) { Text("重试") }
                                FilledTonalButton(
                                    onClick = { forceSummary = true },
                                    modifier = Modifier.engineFocusRing(CircleShape)
                                ) { Text("阅读本机摘要") }
                                TextButton(
                                    onClick = { error = null; stalled = false; reloadNonce++; web?.loadUrl(ApiTopic.ENDPOINTS.url) },
                                    modifier = Modifier.engineFocusRing(CircleShape)
                                ) { Text("打开完整接口索引") }
                                TextButton(
                                    onClick = { openExternal(currentUrl) },
                                    modifier = Modifier.engineFocusRing(CircleShape)
                                ) { Text("在浏览器打开") }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun localTopicSummary(topic: ApiTopic): String = when (topic.local) {
    "spatial-audio" -> "平台支持的杜比音轨优先由系统处理，无对应能力时可使用 OpenJOC 软件双耳渲染。臻音全景声使用 AV3A 原生软件解码，首次需要下载并校验运行资源，再下载压缩音轨准备索引（上限 96 MB），因此准备时间较长；失败时会提示并恢复兼容音质。播放、通知和进度均由同一个后台服务管理。软件双耳渲染不代表 Dolby 认证或与平台空间效果完全一致。"
    "queue" -> "播放队列由 Android 播放服务统一管理，应用、通知、锁屏与蓝牙共享队列及控制状态。支持列表循环、单曲循环、顺序和随机模式，以及加歌、下一首播放、移除、清空和排序。这些操作没有独立的服务端控制接口。第三方客户端可用 Media3 Player 的播放列表及对应模式/跳曲接口实现；播放源按歌曲 provider 与 id 重新取流。队列按流声账号 ID 保存曲目标识、进度、模式和音质，恢复后保持暂停；不保存临时媒体 URL 或明文凭据。退出账号清除其保存队列，关闭恢复开关同样删除保存的队列。"
    "sleep" -> "定时关闭由 Android 播放运行层计时，支持 1–1440 分钟、取消及到时等待当前歌曲结束。使用单调时间计算截止点，播放页面关闭后仍由后台播放服务负责暂停。第三方客户端可以在后台服务中维护截止点，并在到时调用 Player.pause()；等待本曲结束时在结束事件中暂停并阻止自动跳曲。此操作没有独立服务端 API。进程结束或服务重建会取消未完成的定时，不在恢复队列后自动恢复计时。"
    "heart" -> "点击播放顺序按钮依次切换普通顺序与心动模式，长按直接开关心动续播。网易云先读取本人绑定 /ncmbind，再从 /ncm/user/playlist 找到 specialType=5 的本人我喜欢歌单，以其真实上游 ID 调用 /ncm/playmode/intelligence/list（id、sid、pid、count）。酷狗使用 /kugou/v1/roaming.songs。续播由后台服务负责，去重后加入现有队列，队列快结束时补充；同一种子至少间隔 30 秒，连续三次失败暂停取歌。QQ 和 B 站无此接口，不伪造推荐。偏好按流声账号保存；取消、换号和暂停不会被迟到的推荐恢复播放。"
    "player-background" -> "播放背景属于本机外观设置：流动背景、封面毛玻璃、自定义图片与纯色。速度、雾化、模式以及背景音乐律动（开关、幅度、敏感度、透明度与水平/垂直位置）存入应用偏好；平板默认以屏幕中心为锚点，可在设置中调整或恢复居中。图片经系统文档选择器读取，限 20 MB 并缩小到最长边 1600px，保存在应用私有目录，不上传。暂停或系统禁用动画时停止流动。Android 8–11 使用有界低分辨率模糊，较新系统使用图形模糊。没有对应服务端写入 API。"
    "theme" -> "跟随系统、浅色、深色以及毛玻璃与封面雾化属于客户端本地设置，不会修改流声账号，也没有对应的服务端 API。第三方 Android 客户端可用系统深色模式和本地偏好存储实现；所有网络接口继续使用相同的账号认证约定。"
    "updates" -> "OpenCT 更新源：默认服务器源 GET https://music.20110208.xyz/app/engine-android.json（下载地址为 /cm/download/{fileName} 与 /app/engine-download/{fileName}），并可在设置与更新弹窗内切换国内加速源（currentmusic.geekertao.com）、备用服务器源（cm.bileizhen.top）或 GitHub Releases。元数据字段包括 packageName、versionCode、versionName、fileName、size、sha256 和可选的纯文本 changelog（最多 1200 字符）、githubUrl。无论选择哪个更新源，安装前都会校验文件大小、SHA-256、包名、递增版本和原签名，再交由 Android 系统安装器确认。该更新源独立于 WebView 客户端版本接口。"
    else -> "当前章节「${topic.title}」对应在线开发者文档：${topic.url}。若离线或文档脚本未能加载，可点击「在浏览器打开」直接查看原网页，或查看「全部接口索引」定位相关路由与参数说明。"
}

@Composable
private fun LocalClientChapter(topic: ApiTopic, related: () -> Unit) {
    val text = localTopicSummary(topic)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Icon(painterResource(R.drawable.ic_book), null)
        Text(topic.title, style = MaterialTheme.typography.headlineSmall)
        Text(text, style = MaterialTheme.typography.bodyLarge)
        Button(onClick = related, modifier = Modifier.engineFocusRing(CircleShape)) { Text("查看在线 API 文档") }
    }
}
