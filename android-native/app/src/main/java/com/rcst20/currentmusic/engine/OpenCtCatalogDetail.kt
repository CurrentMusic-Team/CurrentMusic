package com.rcst20.currentmusic.engine

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** A catalog item owns its metadata before any playback source has returned. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CtCatalogDetailPage(
    seed: CtVideo, tv: OpenCtViewModel, open: (CtVideo) -> Unit,
    onSources: () -> Unit, onSearch: (String) -> Unit, onBack: () -> Unit = {}
) {
    var subject by remember(seed.key) { mutableStateOf(seed) }
    var timings by remember(seed.key) { mutableStateOf(emptyMap<String, CtSourceTiming>()) }
    var rows by remember(seed.key) { mutableStateOf(emptyList<CtVideo>()) }
    var loading by remember(seed.key) { mutableStateOf(true) }
    var error by remember(seed.key) { mutableStateOf<String?>(null) }
    var attempt by remember(seed.key) { mutableIntStateOf(0) }
    var showSources by remember(seed.key) { mutableStateOf(false) }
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

    CtMediaDetailScaffold(
        title = subject.title,
        cover = subject.cover,
        onBack = onBack,
        topEndAction = {
            val searchInteraction = remember { MutableInteractionSource() }
            Box(Modifier.size(EngineSpacing.MinTouchTarget), contentAlignment = Alignment.Center) {
                LiquidGlassCapsule(
                    Modifier
                        .size(42.dp)
                        .engineFocusRing(CircleShape)
                        .enginePressScale(searchInteraction, 0.94f)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = searchInteraction,
                            indication = LocalIndication.current,
                            role = Role.Button,
                            onClickLabel = "手动搜索",
                            onClick = { onSearch(subject.title) }
                        ),
                    shape = CircleShape
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_search), "手动搜索", Modifier.size(19.dp))
                    }
                }
            }
        },
        heroMeta = {
            Text(subject.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (subject.meta.isNotBlank()) {
                Text(subject.meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
        },
        primaryActions = { mod ->
            Button(
                onClick = { if (available.size == 1) select(available.single()) else showSources = true },
                enabled = available.isNotEmpty(),
                shape = CircleShape,
                modifier = mod.fillMaxWidth().height(52.dp).engineFocusRing(CircleShape)
            ) {
                Icon(painterResource(R.drawable.ic_play), null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (available.isEmpty() && loading) "正在匹配播放来源…" else "选择来源并播放",
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        ratingSection = { CtDetailRatingSection(seed, tv) { subject = it } },
        showFloatingCta = available.isNotEmpty(),
        floatingCta = {
            Button(
                onClick = { if (available.size == 1) select(available.single()) else showSources = true },
                shape = CircleShape,
                modifier = Modifier.padding(8.dp).fillMaxWidth().height(EngineSpacing.MinTouchTarget)
            ) {
                Icon(painterResource(R.drawable.ic_play), null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("选择来源并播放")
            }
        }
    ) { stickyClearance, isStickyIndex ->
        stickyHeader(key = "sources-title") {
            CtDetailStickyHeader(stuck = isStickyIndex(3), clearance = stickyClearance) {
                CtSectionHeader("播放来源") {
                    Text(
                        if (loading) "正在匹配…" else "${available.size} 个条目",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                    OutlinedButton(onClick = onSources, shape = CircleShape) { Text("源管理") }
                    OutlinedButton(onClick = { onSearch(subject.title) }, shape = CircleShape) { Text("手动搜索") }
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

    if (showSources && available.isNotEmpty()) CtSearchSourceSheet(CtSearchGroup(subject.key, available, timings), select, { showSources = false }, tv::quarantined)
}

@Composable
internal fun CtSourceResultRow(video: CtVideo, onClick: () -> Unit) {
    CtSurfaceCard(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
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
