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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import org.json.JSONObject

internal object CtDimens {
    val Page = 16.dp
    val Section = 24.dp
    val Gap = 12.dp
    val PosterRadius = 14.dp
    val HeroRadius = 16.dp
    val PosterWidth = 140.dp
    val EpisodeHeight = 48.dp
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
        Text(text, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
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

/** Cinematic poster card: image, bottom scrim, title and optional resume progress. */
@Composable
internal fun CtPosterCard(
    video: CtVideo,
    click: () -> Unit,
    modifier: Modifier = Modifier,
    progress: JSONObject? = null,
    showSource: Boolean = true
) {
    val meta = listOfNotNull(
        video.meta.takeIf(String::isNotBlank),
        video.sourceName.takeIf { showSource && it.isNotBlank() }
    ).distinct().joinToString(" · ")
    Column(modifier.clip(RoundedCornerShape(CtDimens.PosterRadius))
        .clickable(onClick = click)
        .background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            Icon(painterResource(R.drawable.ic_tv), null, Modifier.align(Alignment.Center).size(36.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .55f))
            AsyncImage(model = OpenCtApi.image(video.cover), contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                Color.Transparent, Color.Transparent, Color.Black.copy(alpha = .88f)))))
            if (video.videoQuality.isNotBlank()) {
                Surface(color = Color.Black.copy(alpha = .58f), contentColor = Color.White,
                    shape = RoundedCornerShape(6.dp), modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                    Text(video.videoQuality, style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), maxLines = 1)
                }
            }
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(video.title, style = MaterialTheme.typography.titleSmall, color = Color.White,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = .76f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (progress != null) {
                val duration = progress.optLong("duration")
                val position = progress.optLong("position")
                if (duration > 0) {
                    LinearProgressIndicator(progress = { (position.toFloat() / duration).coerceIn(0f, 1f) },
                        modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.Black.copy(alpha = .35f))
                }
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
    Surface(onClick = onClick, modifier = modifier.heightIn(min = CtDimens.EpisodeHeight),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .65f))) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            Text(if (count == 1) "正片" else "第 ${index + 1} 集", style = MaterialTheme.typography.labelLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            LazyVerticalGrid(columns = GridCells.Adaptive(72.dp),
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
                label = { Text(label) }, shape = RoundedCornerShape(10.dp),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer))
        }
        trailing?.invoke()
    }
}
