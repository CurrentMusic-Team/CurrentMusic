package com.rcst20.currentmusic.engine

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import coil.request.ImageRequest
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import org.json.JSONObject

internal object CtDimens {
    val Page = 20.dp
    val Section = 24.dp
    val Gap = 12.dp
    val PosterRadius = 14.dp
    val HeroRadius = 16.dp
    val PosterWidth = 140.dp
    val EpisodeHeight = 48.dp
}

/** A quiet cinema canvas; the music theme and its glass controls remain independent. */
internal fun ctCinemaColors(dark: Boolean): ColorScheme = if (dark) Dark.copy(
    background = Color(0xFF101319), surface = Color(0xFF101319),
    surfaceContainerLowest = Color(0xFF0C0F14), surfaceContainerLow = Color(0xFF191E27),
    surfaceContainer = Color(0xFF202631), surfaceContainerHigh = Color(0xFF272F3B),
    surfaceContainerHighest = Color(0xFF313B49), surfaceBright = Color(0xFF343C48),
    onSurfaceVariant = Color(0xFFAFB8C7), outlineVariant = Color(0xFF343E4D)
) else Light.copy(background = Color(0xFFF7F8FB), surface = Color(0xFFF7F8FB),
    surfaceContainerLow = Color(0xFFEDF0F5), surfaceContainer = Color(0xFFE7EBF2),
    outlineVariant = Color(0xFFDCE2EC))

/** Three posters on a normal phone; larger type automatically receives wider cells. */
@Composable
internal fun ctPosterColumns(width: androidx.compose.ui.unit.Dp): Int {
    val scale = LocalDensity.current.fontScale
    return when {
        width < 340.dp || scale > 1.35f -> if (width >= 600.dp) 3 else 2
        width < 600.dp -> 3
        width < 840.dp -> 4
        else -> 5
    }
}

@Composable
internal fun BoxScope.CtCoverAtmosphere(cover: String) {
    if (!LocalGlassEnabled.current || cover.isBlank()) return
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .5f
    val context = LocalContext.current
    val image = remember(context, cover) { ImageRequest.Builder(context).data(OpenCtApi.image(cover))
        .size(224).crossfade(false).build() }
    AsyncImage(image, null, Modifier.matchParentSize()
        .then(if (android.os.Build.VERSION.SDK_INT >= 31) Modifier.blur(40.dp) else Modifier)
        .alpha(if (dark) .34f else .14f), contentScale = ContentScale.Crop)
    Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
        colors.background.copy(alpha = .32f), colors.background.copy(alpha = .65f), colors.background))))
}

@Composable
internal fun CtTopBar(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    leading: @Composable RowScope.() -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), "返回") }
        }
        leading()
        Spacer(Modifier.weight(1f))
        actions()
    }
}

@Composable
internal fun CtSectionHeader(title: String, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
internal fun CtExpandableText(text: String, collapsedLines: Int = 4) {
    var expanded by remember(text) { mutableStateOf(false) }
    var canExpand by remember(text) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Text(text, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 26.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (expanded) Int.MAX_VALUE else collapsedLines,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) canExpand = it.hasVisualOverflow })
        if (canExpand || expanded) {
            TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)) {
                Text(if (expanded) "收起" else "展开", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Keep the full poster readable and put the name on the page, as in a media library. */
@Composable
internal fun CtPosterCard(video: CtVideo, click: () -> Unit, modifier: Modifier = Modifier,
    progress: JSONObject? = null, showSource: Boolean = true, rank: Int? = null,
    sourceCount: Int? = null, showQualities: Boolean = false) {
    val meta = if (showSource && video.sourceName.isNotBlank()) ctSourceLabel(video.sourceName)
        else video.meta.replace(Regex("评分[ ]*[0-9]+(?:[.][0-9]+)?"), "").trim(' ', '·')
    Column(modifier.clip(RoundedCornerShape(CtDimens.PosterRadius)).clickable(onClick = click)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(CtDimens.PosterRadius))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)) {
            Icon(painterResource(R.drawable.ic_tv), null, Modifier.align(Alignment.Center).size(30.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .45f))
            AsyncImage(OpenCtApi.image(video.cover), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            val badge = rank?.let { "#${it}" } ?: progress?.let { "第 ${it.optInt("index") + 1} 集" }
            badge?.let {
                Surface(color = Color.Black.copy(alpha = .65f), contentColor = Color.White, shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)) {
                    Text(it, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                }
            }
            if (progress != null && progress.optLong("duration") > 0) LinearProgressIndicator(
                progress = { (progress.optDouble("position") / progress.optDouble("duration")).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                color = MaterialTheme.colorScheme.primary, trackColor = Color.Black.copy(alpha = .35f))
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(video.title, style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp, lineHeight = 20.sp),
                minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (sourceCount != null) Text(if (sourceCount > 1) "$sourceCount 个来源" else ctSourceLabel(video.sourceName),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            CtRatingBadge(video)
            if (showQualities) CtMediaBadges(video.videoQuality, video.audioQuality)
            if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Ratings retain their provenance; a generic source score is never renamed to Douban. */
@Composable
internal fun CtRatingBadge(video: CtVideo) {
    if (ctRatingValue(video.rating).isBlank()) return
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    Text("★ ${video.ratingSource} ${video.rating}", style = MaterialTheme.typography.labelMedium,
        color = if (dark) Color(0xFFE9BE79) else Color(0xFF8F5B10))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CtMediaBadges(video: String, audio: String, actual: Boolean = false) {
    val labels = listOfNotNull(ctKnownLabel(video).takeIf(String::isNotBlank)?.let { "${if (actual) "画质" else "片源画质"} $it" },
        ctKnownLabel(audio).takeIf(String::isNotBlank)?.let { "音频 $it" })
    if (labels.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEach { label ->
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(7.dp)) {
                Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp))
            }
        }
    }
}

@Composable
internal fun CtPosterSkeleton(modifier: Modifier = Modifier) {
    Column(modifier) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(CtDimens.PosterRadius))
            .background(MaterialTheme.colorScheme.surfaceContainer))
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth(.82f).height(12.dp).clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer))
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth(.55f).height(10.dp).clip(RoundedCornerShape(5.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer))
    }
}

@Composable
internal fun CtEpisodeCell(
    index: Int, count: Int, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier
) {
    Surface(onClick = onClick, modifier = modifier.heightIn(min = CtDimens.EpisodeHeight).semantics {
        this.selected = selected
        contentDescription = if (count == 1) "播放正片" else "播放第 ${index + 1} 集"
    }, shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically) {
            if (selected) Icon(painterResource(R.drawable.ic_play), null, Modifier.size(12.dp))
            Text(if (count == 1) "正片" else (index + 1).toString().padStart(2, '0'),
                style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
internal fun CtEpisodeGrid(count: Int, selected: Int, columns: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        (0 until count).chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { index ->
                    CtEpisodeCell(index, count, index == selected, { onSelect(index) }, Modifier.weight(1f))
                }
                repeat((columns - row.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CtEpisodeSheet(
    title: String, count: Int, selected: Int, onSelect: (Int) -> Unit, onDismiss: () -> Unit
) {
    GlassSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            val grid = rememberLazyGridState(initialFirstVisibleItemIndex = selected.coerceIn(0, (count - 1).coerceAtLeast(0)))
            LazyVerticalGrid(columns = GridCells.Adaptive(76.dp), state = grid,
                modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 20.dp)) {
                items(count, key = { it }) { index ->
                    CtEpisodeCell(index, count, index == selected, { onSelect(index) }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** A single-row, horizontally scrolling filter strip that never stacks multiple chip rows. */
@Composable
internal fun CtChipStrip(options: Map<String, String>, value: String, change: (String) -> Unit,
    trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        .padding(horizontal = CtDimens.Page, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        options.forEach { (id, label) ->
            FilterChip(selected = value == id, onClick = { if (id != value) change(id) },
                label = { Text(label) }, shape = RoundedCornerShape(10.dp), border = null,
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = Color.Transparent, labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = .14f),
                    selectedLabelColor = MaterialTheme.colorScheme.primary))
        }
        trailing?.invoke()
    }
}
