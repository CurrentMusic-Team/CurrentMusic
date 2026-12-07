package com.rcst20.currentmusic.engine

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout

/** PGC catalog navigation deliberately never enters the MacCMS detail/player route. */
@Composable
internal fun CtBiliBangumiPage(video: CtVideo, tv: OpenCtViewModel) {
    val state by tv.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val seasonId = video.id.removePrefix("ss:").toIntOrNull()?.takeIf { it > 0 }
    var episodes by remember(video.key) { mutableStateOf(emptyList<CtBiliPart>()) }
    var loading by remember(video.key) { mutableStateOf(true) }
    var error by remember(video.key) { mutableStateOf<String?>(null) }
    var retry by remember(video.key) { mutableIntStateOf(0) }
    val openOfficial: (String) -> Unit = { id ->
        // Construct a trusted URL from a numeric catalog identifier, never from an upstream URL.
        if (id.matches(Regex("(?:ss|ep)[1-9][0-9]*"))) {
            try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.bilibili.com/bangumi/play/$id"))) }
            catch (_: ActivityNotFoundException) { error = "没有可打开 B 站链接的应用，请安装浏览器后重试" }
        }
    }
    LaunchedEffect(video.key, retry) {
        loading = true; error = null
        try {
            require(seasonId != null) { "番剧标识无效" }
            episodes = withTimeout(15_000) { tv.biliEpisodes(seasonId) }
        } catch (e: Exception) {
            if (e is CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
            error = if (e is kotlinx.coroutines.TimeoutCancellationException) "分集加载超时，请重试" else e.message ?: "分集加载失败"
        } finally { loading = false }
    }
    val favorite = remember(state.revision, video.key) { tv.store?.entry("favorites", video.key) != null }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(CtDimens.Page), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                AsyncImage(OpenCtApi.image(video.cover), video.title, Modifier.width(110.dp).height(156.dp), contentScale = ContentScale.Crop)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(video.title, style = MaterialTheme.typography.headlineSmall)
                    if (video.meta.isNotBlank()) Text(video.meta, style = MaterialTheme.typography.bodyMedium)
                    Text("在线目录 · 打开 B 站", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { tv.toggleFavorite(video) }) { Text(if (favorite) "取消收藏" else "收藏番剧") }
                }
            }
        }
        item {
            Button(onClick = { seasonId?.let { openOfficial("ss$it") } }, enabled = seasonId != null, modifier = Modifier.fillMaxWidth()) { Text("在哔哩哔哩打开") }
        }
        item { CtMessage("目录由流声引擎提供。播放将在哔哩哔哩官方页面打开，由官方处理账号、会员与地区限制。") }
        if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        error?.let { message -> item { CtMessage(message) { retry++ } } }
        item { CtSectionHeader("分集 · ${episodes.size}") {} }
        if (!loading && error == null && episodes.isEmpty()) item { CtMessage("暂未返回分集，可在官方页面查看。") }
        items(episodes.distinctBy { it.id }, key = { it.id }) { episode ->
            Card(onClick = { openOfficial("ep${episode.id.removePrefix("ep:")}") }, modifier = Modifier.fillMaxWidth()) {
                ListItem(headlineContent = { Text(episode.title.ifBlank { "第 ${episode.page} 集" }) }, supportingContent = { Text("在哔哩哔哩打开") })
            }
        }
    }
}
