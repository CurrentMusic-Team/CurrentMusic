package com.rcst20.currentmusic.engine

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.draw.shadow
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
    val CardRadius = 20.dp
    val PosterRadius = 14.dp
    val HeroRadius = 16.dp
    val PosterWidth = 132.dp
    val EpisodeHeight = 46.dp
}

/** Pure obsidian dark cinema canvas and clean light canvas; borderless tonal hierarchy. */
internal fun ctCinemaColors(dark: Boolean): ColorScheme = if (dark) Dark.copy(
    primary = Color(0xFF5DA9FF), onPrimary = Color(0xFF041A33),
    primaryContainer = Color(0xFF1A3252), onPrimaryContainer = Color(0xFFDFECFF),
    secondaryContainer = Color(0xFF1F2736), onSecondaryContainer = Color(0xFFE3EEFF),
    background = Color(0xFF0A0B0E), surface = Color(0xFF0A0B0E),
    surfaceContainerLowest = Color(0xFF060709), surfaceContainerLow = Color(0xFF13151B),
    surfaceContainer = Color(0xFF1B1E26), surfaceContainerHigh = Color(0xFF242833),
    surfaceContainerHighest = Color(0xFF2F3442), surfaceBright = Color(0xFF353B4B),
    onSurface = Color(0xFFF5F6FA), onSurfaceVariant = Color(0xFF98A1B3), outlineVariant = Color(0xFF262B36)
) else Light.copy(
    primary = Color(0xFF1A56A6), onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E7FA), onPrimaryContainer = Color(0xFF102A4F),
    secondaryContainer = Color(0xFFE5ECF7), onSecondaryContainer = Color(0xFF162C4D),
    background = Color(0xFFF6F7FA), surface = Color(0xFFF6F7FA),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFECEFF5), surfaceContainerHigh = Color(0xFFE3E7F0),
    surfaceContainerHighest = Color(0xFFD8DEE9),
    onSurface = Color(0xFF12151C), onSurfaceVariant = Color(0xFF5C6577), outlineVariant = Color(0xFFDCE2EC)
)

internal fun ctRatingColor(dark: Boolean): Color = if (dark) Color(0xFFF2C46D) else Color(0xFF9A610C)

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

/** Borderless cinema surface card using tonal elevation and subtle hairline depth. */
@Composable
internal fun CtSurfaceCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(CtDimens.CardRadius),
    elevated: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val light = colors.background.luminance() >= .5f
    val container = glassContainer(if (elevated) colors.surfaceContainer else colors.surfaceContainerLow)
    val borderColor = if (light) Color.Black.copy(alpha = .055f) else Color.White.copy(alpha = .07f)
    val baseModifier = if (light) {
        modifier.shadow(3.dp, shape, ambientColor = Color.Black.copy(alpha = .05f), spotColor = Color.Black.copy(alpha = .06f))
    } else modifier
    val panel = baseModifier.glassFinish(shape)
    if (onClick != null) {
        val interaction = remember { MutableInteractionSource() }
        Surface(
            onClick = onClick,
            interactionSource = interaction,
            modifier = panel.engineFocusRing(shape).enginePressScale(interaction, 0.985f),
            shape = shape,
            color = container,
            contentColor = colors.onSurface,
            border = if (liquidEnabled()) null else BorderStroke(0.5.dp, borderColor)
        ) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    } else {
        Surface(
            modifier = panel,
            shape = shape,
            color = container,
            contentColor = colors.onSurface,
            border = if (liquidEnabled()) null else BorderStroke(0.5.dp, borderColor)
        ) {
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
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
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
                FilledTonalButton(onClick = onAction, modifier = Modifier.padding(top = 4.dp), shape = CircleShape) {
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
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = modifier.fillMaxWidth().glassFinish(CircleShape),
        singleLine = true,
        shape = CircleShape,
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
            focusedContainerColor = glassContainer(colors.surfaceContainer),
            unfocusedContainerColor = glassContainer(colors.surfaceContainerLow),
            focusedBorderColor = colors.primary.copy(alpha = .55f),
            unfocusedBorderColor = Color.Transparent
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
        ImageRequest.Builder(context).data(OpenCtApi.image(cover)).size(256).crossfade(false)
            .apply {
                if (android.os.Build.VERSION.SDK_INT == 30) allowHardware(false).transformations(BackdropBlur(12))
            }.build()
    }
    AsyncImage(
        image, null,
        Modifier.matchParentSize()
            .then(if (android.os.Build.VERSION.SDK_INT >= 31) Modifier.blur(44.dp) else Modifier)
            .alpha(if (dark) .46f else .18f),
        contentScale = ContentScale.Crop
    )
    Box(
        Modifier.matchParentSize().background(
            Brush.verticalGradient(
                0f to colors.background.copy(alpha = .24f),
                0.55f to colors.background.copy(alpha = .72f),
                1f to colors.background
            )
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
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
internal fun CtExpandableText(text: String, collapsedLines: Int = 4) {
    val reduced = LocalReducedMotion.current
    var expanded by remember(text) { mutableStateOf(false) }
    var canExpand by remember(text) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().animateContentSize(animationSpec = EngineMotion.microSpring(reduced))) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 25.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (expanded) Int.MAX_VALUE else collapsedLines,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) canExpand = it.hasVisualOverflow }
        )
        if (canExpand || expanded) {
            TextButton(
                onClick = { expanded = !expanded },
                modifier = Modifier.engineFocusRing(RoundedCornerShape(10.dp)),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
            ) {
                Text(if (expanded) "收起" else "展开", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Borderless cinema poster card with soft shadow, crisp metadata, and bottom progress ribbon. */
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
    val interaction = remember { MutableInteractionSource() }
    val indication = LocalIndication.current
    val clickModifier = if (onLongClick != null) {
        Modifier.combinedClickable(interactionSource = interaction, indication = indication, onClick = click, onLongClick = onLongClick)
    } else Modifier.clickable(interactionSource = interaction, indication = indication, onClick = click)
    val posterShape = RoundedCornerShape(CtDimens.PosterRadius)
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    val borderColor = if (dark) Color.White.copy(alpha = .08f) else Color.Black.copy(alpha = .06f)
    Column(
        modifier
            .engineFocusRing(posterShape)
            .enginePressScale(interaction, 0.975f)
            .clip(posterShape)
            .glassFinish(posterShape)
            .then(clickModifier)
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .shadow(6.dp, posterShape, ambientColor = Color.Black.copy(alpha = .28f), spotColor = Color.Black.copy(alpha = .28f))
                .clip(posterShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .border(0.5.dp, borderColor, posterShape)
        ) {
            Icon(
                painterResource(R.drawable.ic_tv), null,
                Modifier.align(Alignment.Center).size(28.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .36f)
            )
            AsyncImage(OpenCtApi.image(video.cover), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            val badge = rank?.let { "#$it" } ?: progress?.let { "第 ${it.optInt("index") + 1} 集" }
            badge?.let {
                val (badgeBg, badgeFg) = when (rank) {
                    1 -> Color(0xFFE5AB35) to Color(0xFF1A1200)
                    2 -> Color(0xFFB4BFCE) to Color(0xFF10151C)
                    3 -> Color(0xFFCA834E) to Color(0xFF1C0E04)
                    else -> Color.Black.copy(alpha = .66f) to Color.White
                }
                Surface(
                    color = badgeBg, contentColor = badgeFg, shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.align(Alignment.TopStart).padding(7.dp)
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
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(20.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .62f))))
                )
                LinearProgressIndicator(
                    progress = { (progress.optDouble("position") / progress.optDouble("duration")).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                    color = MaterialTheme.colorScheme.primary, trackColor = Color.White.copy(alpha = .22f)
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = if (liquidEnabled()) 8.dp else 2.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                video.title,
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp, lineHeight = 19.sp),
                fontWeight = FontWeight.SemiBold,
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
        fontWeight = FontWeight.SemiBold,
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
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    label, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
internal fun CtPosterSkeleton(modifier: Modifier = Modifier) {
    // Calm tonal placeholder keeps the viewport free of multi-card shimmer flicker.
    val fill = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f)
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
    val reduced = LocalReducedMotion.current
    val interaction = remember { MutableInteractionSource() }
    val cellShape = RoundedCornerShape(12.dp)
    val bgColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else glassContainer(MaterialTheme.colorScheme.surfaceContainer),
        animationSpec = EngineMotion.microSpring(reduced),
        label = "episode-bg"
    )
    val fgColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        animationSpec = EngineMotion.microSpring(reduced),
        label = "episode-fg"
    )
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        modifier = modifier
            .heightIn(min = CtDimens.EpisodeHeight)
            .engineFocusRing(cellShape)
            .glassFinish(cellShape)
            .enginePressScale(interaction, 0.96f)
            .semantics {
                this.selected = selected
                contentDescription = if (count == 1) "播放正片" else "播放第 ${index + 1} 集"
            },
        shape = cellShape,
        color = bgColor,
        contentColor = fgColor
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
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("共 $count 集", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(14.dp))
            val grid = rememberLazyGridState(initialFirstVisibleItemIndex = selected.coerceIn(0, (count - 1).coerceAtLeast(0)))
            LazyVerticalGrid(
                columns = GridCells.Adaptive(76.dp), state = grid,
                modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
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
