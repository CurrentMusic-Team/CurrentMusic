package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CtDetailPage(video: CtVideo, tv: OpenCtViewModel) {
    val state by tv.state.collectAsStateWithLifecycle()
    var detail by remember(video.key) { mutableStateOf<CtDetail?>(null) }
    var error by remember(video.key) { mutableStateOf<String?>(null) }
    var enriched by remember(video.key) { mutableStateOf<CtVideo?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var showAll by remember { mutableStateOf(false) }
    var footerHeight by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val wanted = remember(video.key) { tv.switchIndex.also { tv.switchIndex = -1 } }
    LaunchedEffect(video.key, retry) {
        error = null
        try { detail = tv.detail(video) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "影片加载失败" }
    }
    val data = detail
    val base = data?.video ?: video
    val film = enriched?.let { ctWithSubject(base, it) } ?: base
    val count = data?.episodes?.size ?: 0
    val record = tv.store?.entry("watch", video.key)
    val resume = if (wanted >= 0 && count > 0) wanted.coerceIn(0, count - 1) to 0L else ctResume(record, count)
    val favorite = tv.store?.entry("favorites", video.key) != null
    val play: (Int, Long) -> Unit = { index, position ->
        if (film.source == CT_BILI_SOURCE && !state.bangumiPlayback) ctOpenBili(context, seasonId = film.id.removePrefix("ss:").toLongOrNull())
        else if (count > 0) OpenCtPlayerActivity.open(context, film, index, position, state.owner)
    }
    val changeSource = { tv.beginSourceSwitch(film, resume.first) }
    val bottomSpace = with(LocalDensity.current) { footerHeight.toDp() + 24.dp }.coerceAtLeast(100.dp)
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomSpace),
            verticalArrangement = Arrangement.spacedBy(22.dp)) {
            item(key = "hero") {
                Box(Modifier.fillMaxWidth().heightIn(min = 220.dp)) {
                    CtCoverAtmosphere(film.cover)
                    Row(Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page, vertical = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(OpenCtApi.image(film.cover), film.title,
                            Modifier.width(104.dp).height(156.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(film.title, style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, lineHeight = 32.sp),
                                fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                film.meta.split(" · ").map(String::trim).filter(String::isNotBlank).take(3).forEach { label ->
                                    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = .75f),
                                        shape = RoundedCornerShape(7.dp)) {
                                        Text(label, style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp), maxLines = 1)
                                    }
                                }
                            }
                            Text(listOf(ctSourceLabel(film.sourceName), if (data != null) "${count} 集" else "正在读取选集")
                                .filter(String::isNotBlank).joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (record != null) Text("上次看到第 ${record.optInt("index") + 1} 集 · ${ctTime(record.optLong("position"))}",
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            item(key = "rating") {
                Box(Modifier.padding(horizontal = CtDimens.Page)) {
                    CtDetailRatingSection(data?.video ?: video, tv) { enriched = it }
                }
            }
            if (film.source == CT_BILI_SOURCE) item(key = "bili-official") {
                Column(Modifier.padding(horizontal = CtDimens.Page), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("番剧由流声引擎提供 App 内播放；不可播放时可前往官方页面。", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { ctOpenBili(context, seasonId = film.id.removePrefix("ss:").toLongOrNull()) }) {
                        Text("在哔哩哔哩打开")
                    }
                }
            }
            if (data == null && error == null) item(key = "loading") {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page))
            }
            error?.let { message -> item(key = "error") {
                Box(Modifier.padding(horizontal = CtDimens.Page)) { CtMessage(message, error = true) { retry++ } }
            } }
            if (data != null && count == 0) item(key = "empty") {
                Box(Modifier.padding(horizontal = CtDimens.Page)) { CtMessage("这个来源暂无播放地址，可以切换来源查找。") }
            }
            if (ctKnownLabel(film.videoQuality).isNotBlank() || ctKnownLabel(film.audioQuality).isNotBlank()) item(key = "source-quality") {
                Box(Modifier.padding(horizontal = CtDimens.Page)) { CtMediaBadges(film.videoQuality, film.audioQuality) }
            }
            if (count > 0) item(key = "episodes") {
                Column(Modifier.padding(horizontal = CtDimens.Page), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CtSectionHeader("选集") {
                        Text("共 $count 集", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (count > 12) TextButton(onClick = { showAll = true }) { Text("全部") }
                    }
                    BoxWithConstraints {
                        val columns = if (maxWidth < 340.dp && LocalDensity.current.fontScale > 1.15f) 3 else if (maxWidth >= 600.dp) 6 else 4
                        val first = if (count > 12) resume.first / 12 * 12 else 0
                        val indices = (first until minOf(count, first + 12)).toList()
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            indices.chunked(columns).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { index -> CtEpisodeCell(index, count, index == resume.first, { play(index, 0) }, Modifier.weight(1f)) }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            } }
                        }
                    }
                }
            }
            (data?.description?.takeIf(String::isNotBlank) ?: film.summary.takeIf(String::isNotBlank))?.let { synopsis -> item(key = "synopsis") {
                Column(Modifier.padding(horizontal = CtDimens.Page), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CtSectionHeader("简介")
                    CtExpandableText(synopsis, collapsedLines = 5)
                }
            } }
        }
        Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { footerHeight = it.height },
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp), tonalElevation = 2.dp) {
            Row(Modifier.padding(horizontal = CtDimens.Page, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { play(resume.first, resume.second) }, enabled = count > 0,
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp), shape = RoundedCornerShape(14.dp)) {
                    Icon(painterResource(R.drawable.ic_play), null, Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(if (film.source == CT_BILI_SOURCE && !state.bangumiPlayback) "官方打开" else if (record != null) "继续播放" else "开始播放", maxLines = 1)
                        if (count > 1) Text("第 ${resume.first + 1} 集", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
                FilledTonalIconButton(onClick = { tv.toggleFavorite(film) }, enabled = data != null,
                    modifier = Modifier.size(52.dp), shape = RoundedCornerShape(14.dp)) {
                    Icon(painterResource(R.drawable.ic_heart), if (favorite) "取消追剧" else "收藏追剧",
                        tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedIconButton(onClick = changeSource, modifier = Modifier.size(52.dp), shape = RoundedCornerShape(14.dp)) {
                    Icon(painterResource(R.drawable.ic_refresh), "切换来源")
                }
            }
        }
    }
    if (showAll && count > 0) CtEpisodeSheet("${film.title} · 选集", count, resume.first,
        onSelect = { showAll = false; play(it, 0) }, onDismiss = { showAll = false })
}
