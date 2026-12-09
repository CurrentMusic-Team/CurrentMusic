package com.rcst20.currentmusic.engine

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** A catalog item owns its metadata before any playback source has returned. */
@Composable
internal fun CtCatalogDetailPage(
    seed: CtVideo, tv: OpenCtViewModel, open: (CtVideo) -> Unit,
    onSources: () -> Unit, onSearch: (String) -> Unit
) {
    var subject by remember(seed.key) { mutableStateOf(seed) }
    var timings by remember(seed.key) { mutableStateOf(emptyMap<String, CtSourceTiming>()) }
    var rows by remember(seed.key) { mutableStateOf(emptyList<CtVideo>()) }
    var loading by remember(seed.key) { mutableStateOf(true) }
    var error by remember(seed.key) { mutableStateOf<String?>(null) }
    var attempt by remember(seed.key) { mutableIntStateOf(0) }
    var showSources by remember(seed.key) { mutableStateOf(false) }
    var footerHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(seed.key, attempt) {
        loading = true; error = null; rows = emptyList(); timings = emptyMap()
        val loadScope = this
        try {
            val result = tv.catalogSources(seed) { found -> loadScope.launch { rows = found } }
            rows = result.videos; timings = result.timings
            if (result.incomplete) error = "部分来源尚未返回，已保留可用条目"
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "暂时无法匹配播放来源" }
        finally { loading = false }
    }
    val available = rows.filter { ctSameWork(subject, it) }.distinctBy { it.key }
        .sortedByDescending { ctQualityRank(it.videoQuality) }
    val select: (CtVideo) -> Unit = { video ->
        showSources = false
        open(if (subject.subjectSite == "douban") ctWithSubject(video, subject) else video)
    }
    val bottomSpace = with(LocalDensity.current) { footerHeight.toDp() + 24.dp }.coerceAtLeast(96.dp)
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomSpace),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "hero") {
                Box(Modifier.fillMaxWidth().heightIn(min = 212.dp)) {
                    CtCoverAtmosphere(subject.cover)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page, vertical = 22.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(106.dp, 158.dp).clip(RoundedCornerShape(CtDimens.HeroRadius))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f), RoundedCornerShape(CtDimens.HeroRadius))
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_tv), null,
                                Modifier.align(Alignment.Center).size(30.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .42f)
                            )
                            AsyncImage(OpenCtApi.image(subject.cover), subject.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(subject.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            if (subject.meta.isNotBlank()) {
                                Text(subject.meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            item(key = "rating") {
                Box(Modifier.padding(horizontal = CtDimens.Page)) { CtDetailRatingSection(seed, tv) { subject = it } }
            }
            item(key = "sources-title") {
                Column(Modifier.padding(horizontal = CtDimens.Page), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CtSectionHeader("播放来源") {
                        Text(if (loading) "正在匹配…" else "${available.size} 个条目", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("选择来源后查看选集并播放", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            error?.let { message ->
                item(key = "error") {
                    Box(Modifier.padding(horizontal = CtDimens.Page)) { CtMessage(message, error = available.isEmpty()) { attempt++ } }
                }
            }
            items(available, key = { it.key }) { video ->
                Box(Modifier.padding(horizontal = CtDimens.Page)) { CtSourceResultRow(video) { select(video) } }
            }
            if (!loading && available.isEmpty()) item(key = "empty") {
                Column(Modifier.padding(horizontal = CtDimens.Page), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CtEmptyState(R.drawable.ic_search, "暂无匹配来源", "未找到这个版本的播放来源，可以重新匹配、调整源或手动搜索。", actionLabel = "重新匹配") { attempt++ }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                        OutlinedButton(onClick = onSources, shape = RoundedCornerShape(12.dp)) { Text("源管理") }
                        OutlinedButton(onClick = { onSearch(subject.title) }, shape = RoundedCornerShape(12.dp)) { Text("手动搜索") }
                    }
                }
            }
            if (subject.summary.isNotBlank()) item(key = "summary") {
                Column(Modifier.padding(horizontal = CtDimens.Page), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CtSectionHeader("简介")
                    CtExpandableText(subject.summary, 5)
                }
            }
        }
        GlassPanel(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { footerHeight = it.height },
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
        ) {
            Button(
                onClick = { if (available.size == 1) select(available.single()) else showSources = true },
                enabled = available.isNotEmpty(), shape = RoundedCornerShape(14.dp),
                modifier = Modifier.padding(horizontal = CtDimens.Page, vertical = 12.dp).fillMaxWidth().heightIn(min = 52.dp)
            ) {
                Icon(painterResource(R.drawable.ic_play), null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (available.isEmpty() && loading) "正在匹配播放来源" else "选择来源并播放")
            }
        }
    }
    if (showSources && available.isNotEmpty()) CtSearchSourceSheet(CtSearchGroup(subject.key, available, timings), select, { showSources = false }, tv::quarantined)
}

@Composable
internal fun CtSourceResultRow(video: CtVideo, onClick: () -> Unit) {
    CtSurfaceCard(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(ctSourceLabel(video.sourceName), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                CtMediaBadges(video.videoQuality, video.audioQuality)
                CtRatingBadge(video)
                if (video.meta.isNotBlank()) {
                    Text(video.meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(painterResource(R.drawable.ic_chevron), "查看选集", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
