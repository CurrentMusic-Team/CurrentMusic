package com.rcst20.currentmusic.engine

import android.animation.ValueAnimator
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import org.json.JSONObject

internal object CtDimens {
    val Page = 20.dp
    val Section = 24.dp
    val Gap = 12.dp
    val CardRadius = 18.dp
    val PosterRadius = 14.dp
    val HeroRadius = 16.dp
    val PosterWidth = 136.dp
    val EpisodeHeight = 46.dp
}

/** A quiet cinema canvas with clear light/dark contrast; the music theme remains independent. */
internal fun ctCinemaColors(dark: Boolean): ColorScheme = if (dark) Dark.copy(
    primary = Color(0xFF9AC2FF), onPrimary = Color(0xFF0E2543),
    primaryContainer = Color(0xFF213754), onPrimaryContainer = Color(0xFFDFECFF),
    secondaryContainer = Color(0xFF283A52), onSecondaryContainer = Color(0xFFE3EEFF),
    background = Color(0xFF101319), surface = Color(0xFF101319),
    surfaceContainerLowest = Color(0xFF0B0E13), surfaceContainerLow = Color(0xFF181D26),
    surfaceContainer = Color(0xFF1F2631), surfaceContainerHigh = Color(0xFF27303D),
    surfaceContainerHighest = Color(0xFF313B4B), surfaceBright = Color(0xFF343E4E),
    onSurfaceVariant = Color(0xFFAAB4C4), outlineVariant = Color(0xFF2F3A4A)
) else Light.copy(
    primary = Color(0xFF1F4D84), onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E7FA), onPrimaryContainer = Color(0xFF132D4F),
    secondaryContainer = Color(0xFFD8E5F8), onSecondaryContainer = Color(0xFF15345C),
    background = Color(0xFFF6F8FB), surface = Color(0xFFF6F8FB),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFECEFF5),
    surfaceContainer = Color(0xFFE4E9F1), surfaceContainerHigh = Color(0xFFDCE3EE),
    surfaceContainerHighest = Color(0xFFD3DCE9),
    onSurfaceVariant = Color(0xFF5A6475), outlineVariant = Color(0xFFCCD5E3)
)

internal fun ctRatingColor(dark: Boolean): Color = if (dark) Color(0xFFE9BE79) else Color(0xFF9A610C)

internal enum class CtStatusTone { OK, WARN, ERROR, NEUTRAL }

@Composable
internal fun CtStatusBadge(label: String, tone: CtStatusTone, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    val dot = when (tone) {
        CtStatusTone.OK -> if (dark) Color(0xFF6CD499) else Color(0xFF1E7E49)
        CtStatusTone.WARN -> if (dark) Color(0xFFF0C16B) else Color(0xFFA66A0A)
        CtStatusTone.ERROR -> MaterialTheme.colorScheme.error
        CtStatusTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = dot.copy(alpha = if (dark) .16f else .11f)
    ) {
        Row(
            Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(dot))
            Text(label, style = MaterialTheme.typography.labelSmall, color = dot, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Unified cinema surface card that respects the global glass toggle. */
@Composable
internal fun CtSurfaceCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(CtDimens.CardRadius),
    elevated: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalGlassEnabled.current
    val base = if (elevated) colors.surfaceContainer else colors.surfaceContainerLow
    val container = if (glass) base.copy(alpha = if (colors.background.luminance() < .5f) .82f else .88f) else base
    val border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = if (glass) .62f else .48f))
    if (onClick != null) {
        Surface(onClick = onClick, modifier = modifier, shape = shape, color = container, border = border) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    } else {
        Surface(modifier = modifier, shape = shape, color = container, border = border) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Composable
internal fun CtEmptyState(
    icon: Int,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    CtSurfaceCard(modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = .75f)) {
                Icon(
                    painterResource(icon), null,
                    Modifier.padding(14.dp).size(26.dp),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            if (description.isNotBlank()) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            if (actionLabel != null && onAction != null) {
                FilledTonalButton(onClick = onAction, modifier = Modifier.padding(top = 4.dp), shape = RoundedCornerShape(12.dp)) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
internal fun CtSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalGlassEnabled.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, Modifier.size(19.dp), tint = colors.onSurfaceVariant) },
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (value.isNotEmpty()) {
                    IconButton(onClick = onClear) {
                        Icon(painterResource(R.drawable.ic_clear), "清空", Modifier.size(18.dp))
                    }
                }
                IconButton(onClick = onSubmit) {
                    Icon(painterResource(R.drawable.ic_search), "搜索", Modifier.size(19.dp), tint = colors.primary)
                }
            }
        },
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colors.surfaceContainerLow.copy(alpha = if (glass) .86f else 1f),
            unfocusedContainerColor = colors.surfaceContainerLow.copy(alpha = if (glass) .76f else 1f),
            focusedBorderColor = colors.primary.copy(alpha = .75f),
            unfocusedBorderColor = colors.outlineVariant.copy(alpha = .65f)
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() })
    )
}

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
    if (!LocalGlassEnabled.current || !LocalCoverMistEnabled.current || cover.isBlank()) return
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .5f
    val context = LocalContext.current
    val image = remember(context, cover) {
        ImageRequest.Builder(context).data(OpenCtApi.image(cover)).size(224).crossfade(false).build()
    }
    AsyncImage(
        image, null,
        Modifier.matchParentSize()
            .then(if (android.os.Build.VERSION.SDK_INT >= 31) Modifier.blur(40.dp) else Modifier)
            .alpha(if (dark) .34f else .14f),
        contentScale = ContentScale.Crop
    )
    Box(
        Modifier.matchParentSize().background(
            Brush.verticalGradient(listOf(colors.background.copy(alpha = .32f), colors.background.copy(alpha = .66f), colors.background))
        )
    )
}

@Composable
internal fun CtTopBar(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    leading: @Composable RowScope.() -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), "返回") }
        }
        leading()
        Spacer(Modifier.weight(1f))
        actions()
    }
}

@Composable
internal fun CtSectionHeader(title: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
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
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 26.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (expanded) Int.MAX_VALUE else collapsedLines,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) canExpand = it.hasVisualOverflow }
        )
        if (canExpand || expanded) {
            TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)) {
                Text(if (expanded) "收起" else "展开", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Keep the full poster readable and put the name on the page, as in a media library. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CtPosterCard(
    video: CtVideo,
    click: () -> Unit,
    modifier: Modifier = Modifier,
    progress: JSONObject? = null,
    showSource: Boolean = true,
    rank: Int? = null,
    sourceCount: Int? = null,
    showQualities: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    topEndOverlay: (@Composable BoxScope.() -> Unit)? = null
) {
    val meta = if (showSource && video.sourceName.isNotBlank()) ctSourceLabel(video.sourceName)
    else video.meta.replace(Regex("评分[ ]*[0-9]+(?:[.][0-9]+)?"), "").trim(' ', '·')
    val clickModifier = if (onLongClick != null) {
        Modifier.combinedClickable(onClick = click, onLongClick = onLongClick)
    } else Modifier.clickable(onClick = click)
    Column(modifier.clip(RoundedCornerShape(CtDimens.PosterRadius)).then(clickModifier)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(CtDimens.PosterRadius))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f), RoundedCornerShape(CtDimens.PosterRadius))
        ) {
            Icon(
                painterResource(R.drawable.ic_tv), null,
                Modifier.align(Alignment.Center).size(30.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .42f)
            )
            AsyncImage(OpenCtApi.image(video.cover), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            val badge = rank?.let { "#$it" } ?: progress?.let { "第 ${it.optInt("index") + 1} 集" }
            badge?.let {
                val (badgeBg, badgeFg) = when (rank) {
                    1 -> Color(0xFFD99B26) to Color(0xFF1A1200)
                    2 -> Color(0xFF9EA9B8) to Color(0xFF10151C)
                    3 -> Color(0xFFC17D47) to Color(0xFF1C0E04)
                    else -> Color.Black.copy(alpha = .68f) to Color.White
                }
                Surface(
                    color = badgeBg, contentColor = badgeFg, shape = RoundedCornerShape(7.dp),
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                ) {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (rank != null && rank <= 3) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }
            topEndOverlay?.invoke(this)
            if (progress != null && progress.optLong("duration") > 0) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(18.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .55f))))
                )
                LinearProgressIndicator(
                    progress = { (progress.optDouble("position") / progress.optDouble("duration")).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                    color = MaterialTheme.colorScheme.primary, trackColor = Color.White.copy(alpha = .24f)
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                video.title,
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp, lineHeight = 20.sp),
                minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            if (sourceCount != null) Text(
                if (sourceCount > 1) "$sourceCount 个来源" else ctSourceLabel(video.sourceName),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary
            )
            CtRatingBadge(video)
            if (showQualities) CtMediaBadges(video.videoQuality, video.audioQuality)
            if (meta.isNotBlank()) Text(
                meta,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Ratings retain their provenance; a generic source score is never renamed to Douban. */
@Composable
internal fun CtRatingBadge(video: CtVideo) {
    if (ctRatingValue(video.rating).isBlank()) return
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    Text(
        "★ ${video.ratingSource} ${video.rating}",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Medium,
        color = ctRatingColor(dark)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CtMediaBadges(video: String, audio: String, actual: Boolean = false) {
    val labels = listOfNotNull(
        ctKnownLabel(video).takeIf(String::isNotBlank)?.let { "${if (actual) "画质" else "片源画质"} $it" },
        ctKnownLabel(audio).takeIf(String::isNotBlank)?.let { "音频 $it" }
    )
    if (labels.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEach { label ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(7.dp),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
            ) {
                Text(
                    label, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
internal fun CtPosterSkeleton(modifier: Modifier = Modifier) {
    val animate = remember { ValueAnimator.areAnimatorsEnabled() }
    val pulse = if (animate) {
        val transition = rememberInfiniteTransition(label = "poster-skeleton")
        transition.animateFloat(
            initialValue = 0.52f, targetValue = 0.92f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
            label = "poster-skeleton-alpha"
        ).value
    } else 0.78f
    val fill = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = pulse)
    Column(modifier) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(CtDimens.PosterRadius))
                .background(fill)
        )
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth(.82f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(fill))
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth(.55f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(fill))
    }
}

@Composable
internal fun CtEpisodeCell(
    index: Int, count: Int, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = CtDimens.EpisodeHeight).semantics {
            this.selected = selected
            contentDescription = if (count == 1) "播放正片" else "播放第 ${index + 1} 集"
        },
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        border = if (selected) null else BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selected) Icon(painterResource(R.drawable.ic_play), null, Modifier.size(12.dp))
            Text(
                if (count == 1) "正片" else (index + 1).toString().padStart(2, '0'),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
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
        Column(Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("共 $count 集", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(14.dp))
            val grid = rememberLazyGridState(initialFirstVisibleItemIndex = selected.coerceIn(0, (count - 1).coerceAtLeast(0)))
            LazyVerticalGrid(
                columns = GridCells.Adaptive(76.dp), state = grid,
                modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                items(count, key = { it }) { index ->
                    CtEpisodeCell(index, count, index == selected, { onSelect(index) }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** A single-row, horizontally scrolling filter strip that never stacks multiple chip rows. */
@Composable
internal fun CtChipStrip(
    options: Map<String, String>, value: String, change: (String) -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
    CtFilterRow {
        options.forEach { (id, label) -> CtFilterPill(label, selected = value == id) { if (id != value) change(id) } }
        trailing?.invoke()
    }
}
