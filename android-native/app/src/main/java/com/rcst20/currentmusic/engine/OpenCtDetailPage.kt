package com.rcst20.currentmusic.engine

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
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
    var showBiliAccount by remember { mutableStateOf(false) }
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
    val canPlayBili = state.bangumiPlayback || (state.biliLocalConnected && state.biliDirectPreferred)
    val play: (Int, Long) -> Unit = { index, position ->
        if (film.source == CT_BILI_SOURCE && !canPlayBili) ctOpenBili(context, seasonId = film.id.removePrefix("ss:").toLongOrNull())
        else if (count > 0) OpenCtPlayerActivity.open(context, film, index, position, state.owner)
    }
    val changeSource = { tv.beginSourceSwitch(film, resume.first) }
    val bottomSpace = with(LocalDensity.current) { footerHeight.toDp() + 24.dp }.coerceAtLeast(100.dp)
    val pageSize = 20
    val pageCount = if (count > 0) (count + pageSize - 1) / pageSize else 0
    var episodePage by remember(video.key, count) { mutableIntStateOf((resume.first / pageSize).coerceIn(0, (pageCount - 1).coerceAtLeast(0))) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomSpace),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "hero") {
                Box(Modifier.fillMaxWidth().heightIn(min = 216.dp)) {
                    CtCoverAtmosphere(film.cover)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page, vertical = 22.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.width(106.dp).height(158.dp).clip(RoundedCornerShape(CtDimens.HeroRadius))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f), RoundedCornerShape(CtDimens.HeroRadius))
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_tv), null,
                                Modifier.align(Alignment.Center).size(30.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .42f)
                            )
                            AsyncImage(OpenCtApi.image(film.cover), film.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                film.title,
                                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, lineHeight = 32.sp),
                                fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis
                            )
                            val tags = film.meta.split(" · ").map(String::trim).filter(String::isNotBlank).take(3)
                            if (tags.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    tags.forEach { label ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = .82f),
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
                                        ) {
                                            Text(
                                                label, style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                            Text(
                                listOf(ctSourceLabel(film.sourceName), if (data != null) "$count 集" else "正在读取选集")
                                    .filter(String::isNotBlank).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (record != null) {
                                Text(
                                    "上次看到第 ${record.optInt("index") + 1} 集 · ${ctTime(record.optLong("position"))}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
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
                val direct = state.biliLocalConnected && state.biliDirectPreferred
                CtSurfaceCard(Modifier.padding(horizontal = CtDimens.Page)) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CtStatusBadge(if (direct) "本机 B 站直连" else "流声引擎通道", if (direct) CtStatusTone.OK else CtStatusTone.NEUTRAL)
                            Spacer(Modifier.weight(1f))
                            TextButton(
                                onClick = { ctOpenBili(context, seasonId = film.id.removePrefix("ss:").toLongOrNull()) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) { Text("B 站打开 ↗", style = MaterialTheme.typography.labelMedium) }
                        }
                        Text(
                            if (direct) "当前使用本机已绑定的 B 站账号（${state.biliLocalName}）直连播放；受会员或 DRM 限制时可前往官方页面。"
                            else "遇到海外服务器地区限制时，可绑定本机 B 站账号使用手机本地网络直连播放，或前往官方页面。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FilledTonalButton(
                            onClick = { showBiliAccount = true },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(if (state.biliLocalConnected) "管理本机 B 站直连" else "绑定本机 B 站直连", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            if (data == null && error == null) item(key = "loading") {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page))
            }
            error?.let { message ->
                item(key = "error") {
                    Box(Modifier.padding(horizontal = CtDimens.Page)) { CtMessage(message, error = true) { retry++ } }
                }
            }
            if (data != null && count == 0) item(key = "empty") {
                Box(Modifier.padding(horizontal = CtDimens.Page)) {
                    CtEmptyState(R.drawable.ic_tv, "暂无可用播放地址", "这个来源暂无播放地址，可以切换来源查找。", actionLabel = "切换来源", onAction = changeSource)
                }
            }
            if (ctKnownLabel(film.videoQuality).isNotBlank() || ctKnownLabel(film.audioQuality).isNotBlank()) item(key = "source-quality") {
                Box(Modifier.padding(horizontal = CtDimens.Page)) { CtMediaBadges(film.videoQuality, film.audioQuality) }
            }
            if (count > 0) item(key = "episodes") {
                Column(Modifier.padding(horizontal = CtDimens.Page), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CtSectionHeader("选集") {
                        Text("共 $count 集", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (count > 12) TextButton(onClick = { showAll = true }) { Text("全部") }
                    }
                    if (pageCount > 1) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            (0 until pageCount).forEach { seg ->
                                val from = seg * pageSize + 1
                                val to = minOf(count, (seg + 1) * pageSize)
                                CtFilterPill("$from–$to", selected = episodePage == seg) { episodePage = seg }
                            }
                        }
                    }
                    BoxWithConstraints {
                        val columns = if (maxWidth < 340.dp && LocalDensity.current.fontScale > 1.15f) 3 else if (maxWidth >= 600.dp) 6 else 4
                        val first = (episodePage * pageSize).coerceIn(0, (count - 1).coerceAtLeast(0))
                        val indices = (first until minOf(count, first + pageSize)).toList()
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            indices.chunked(columns).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    row.forEach { index ->
                                        CtEpisodeCell(index, count, index == resume.first, { play(index, 0) }, Modifier.weight(1f))
                                    }
                                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
            (data?.description?.takeIf(String::isNotBlank) ?: film.summary.takeIf(String::isNotBlank))?.let { synopsis ->
                item(key = "synopsis") {
                    Column(Modifier.padding(horizontal = CtDimens.Page), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CtSectionHeader("简介")
                        CtExpandableText(synopsis, collapsedLines = 5)
                    }
                }
            }
        }
        GlassPanel(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { footerHeight = it.height },
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { play(resume.first, resume.second) }, enabled = count > 0,
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp), shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(painterResource(R.drawable.ic_play), null, Modifier.size(21.dp))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            if (film.source == CT_BILI_SOURCE && !canPlayBili) "官方打开"
                            else if (record != null) "继续播放" else "开始播放",
                            maxLines = 1
                        )
                        if (count > 1) Text("第 ${resume.first + 1} 集", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
                FilledTonalIconButton(
                    onClick = { tv.toggleFavorite(film) }, enabled = data != null,
                    modifier = Modifier.size(52.dp), shape = RoundedCornerShape(14.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (favorite) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                ) {
                    Icon(painterResource(R.drawable.ic_heart), if (favorite) "取消追剧" else "收藏追剧")
                }
                OutlinedIconButton(
                    onClick = changeSource,
                    modifier = Modifier.size(52.dp), shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .7f))
                ) {
                    Icon(painterResource(R.drawable.ic_refresh), "切换来源")
                }
            }
        }
    }
    if (showAll && count > 0) CtEpisodeSheet(
        "${film.title} · 选集", count, resume.first,
        onSelect = { showAll = false; play(it, 0) }, onDismiss = { showAll = false }
    )
    if (showBiliAccount) CtBiliAccountSheet(tv, onDismiss = { showBiliAccount = false })
}
