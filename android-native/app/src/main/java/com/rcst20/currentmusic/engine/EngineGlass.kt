package com.rcst20.currentmusic.engine

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal val LocalGlassEnabled = staticCompositionLocalOf { true }
internal val LocalCoverMistEnabled = staticCompositionLocalOf { true }
internal val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }
internal val LocalShellPadding = staticCompositionLocalOf { PaddingValues(0.dp) }

@Composable
internal fun shellContentPadding(
    horizontal: Dp = 0.dp,
    extraTop: Dp = 0.dp,
    extraBottom: Dp = 16.dp
): PaddingValues {
    val shell = LocalShellPadding.current
    val dir = LocalLayoutDirection.current
    return PaddingValues(
        start = shell.calculateStartPadding(dir) + horizontal,
        end = shell.calculateEndPadding(dir) + horizontal,
        top = shell.calculateTopPadding() + extraTop,
        bottom = shell.calculateBottomPadding() + extraBottom
    )
}

// Keep legacy cover blur and app installation available below Android 11.
@Composable
internal fun liquidEnabled(): Boolean = Build.VERSION.SDK_INT >= 30 && LocalGlassEnabled.current

@Composable
internal fun glassContainer(solid: Color): Color = if (liquidEnabled()) Color.Transparent else solid

@Composable
internal fun Modifier.engineBackdrop(): Modifier {
    if (!liquidEnabled()) return this
    val colors = MaterialTheme.colorScheme
    return background(remember(colors.primary, colors.tertiary) {
        Brush.linearGradient(listOf(colors.primary.copy(alpha = .13f), Color.Transparent,
            colors.tertiary.copy(alpha = .10f)))
    })
}

// Inline surfaces live *inside* the screen's Haze source. Sampling that source here
// would feed the card back into its own capture, and multiply blur work while scrolling.
@Composable
internal fun Modifier.glassFinish(shape: Shape, tint: Color? = null, night: Boolean? = null): Modifier {
    if (!liquidEnabled()) return this
    val colors = MaterialTheme.colorScheme
    val dark = night ?: (colors.background.luminance() < .5f)
    val base = tint ?: colors.surfaceContainerLow.copy(alpha = if (dark) .69f else .66f)
    val sheen = remember(dark, colors.primary) {
        Brush.linearGradient(0f to Color.White.copy(alpha = if (dark) .10f else .47f),
            .34f to Color.Transparent, .78f to colors.primary.copy(alpha = .046f),
            1f to Color.White.copy(alpha = if (dark) .035f else .16f))
    }
    val edge = remember(dark) {
        Brush.linearGradient(0f to Color.White.copy(alpha = if (dark) .38f else .96f),
            .32f to Color.White.copy(alpha = .10f), .68f to Color.Black.copy(alpha = .09f),
            1f to Color.White.copy(alpha = if (dark) .24f else .80f))
    }
    return clip(shape).background(base).background(sheen).border(1.dp, edge, shape)
}

@Composable
private fun Modifier.backdropBlur(source: HazeState, radius: Dp): Modifier {
    // Haze 2.2 disables blur by default below API 31. Opt into its RenderScript
    // delegate on API 30 only, with the tinted surface still present on fallback.
    val style = remember(radius) {
        HazeBlurStyle {
            blurEnabled(true)
            blurRadius(radius)
        }
    }
    return hazeBlur(input = HazeInput.Sources(source), style = style)
}

@Composable
private fun Modifier.liquidLens(source: HazeState, shape: RoundedCornerShape): Modifier {
    if (Build.VERSION.SDK_INT == 30) return backdropBlur(source, 12.dp)
    val style = remember(shape) { GlassStyle.regular.then { shape(shape) } }
    return hazeGlass(input = HazeInput.Sources(source), style = style)
}

internal val LocalStageHaze = staticCompositionLocalOf<HazeState?> { null }

@Composable
internal fun Modifier.stageLens(immersive: Boolean): Modifier {
    val source = LocalStageHaze.current ?: return this
    val dark = immersive || MaterialTheme.colorScheme.background.luminance() < .5f
    val tint = if (dark) Color(0xFF10131B).copy(alpha = .54f) else Color.White.copy(alpha = .58f)
    return clip(CircleShape).liquidLens(source, CircleShape).glassFinish(CircleShape, tint, dark)
}

@Composable
internal fun Modifier.glassCard(shape: Shape = MaterialTheme.shapes.large): Modifier {
    if (liquidEnabled()) return glassFinish(shape)
    val colors = MaterialTheme.colorScheme
    val light = colors.background.luminance() >= 0.5f
    val border = if (light) Color.Black.copy(alpha = 0.055f) else Color.White.copy(alpha = 0.07f)
    return (if (light) shadow(3.dp, shape, ambientColor = Color.Black.copy(alpha = 0.05f), spotColor = Color.Black.copy(alpha = 0.06f)) else this)
        .clip(shape)
        .background(colors.surfaceContainerLow)
        .border(0.5.dp, border, shape)
}

/** Restrict blur to a small artwork copy. Interactive content stays in a separate, sharp layer. */
@Composable
internal fun BoxScope.ArtworkMist(artwork: String) {
    if (!LocalGlassEnabled.current || !LocalCoverMistEnabled.current) return
    val colors = MaterialTheme.colorScheme
    val source = remember(artwork) {
        artwork.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isBlank() && it.password.isBlank() }?.toString()
    }
    if (Build.VERSION.SDK_INT >= 30 && source != null) {
        val context = LocalContext.current
        val request = remember(context, source) {
            ImageRequest.Builder(context).data(source).size(192).crossfade(false)
                .apply { if (Build.VERSION.SDK_INT == 30) allowHardware(false).transformations(BackdropBlur(10)) }
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize().then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(36.dp) else Modifier).clearAndSetSemantics {}
        )
    } else {
        Box(
            Modifier.matchParentSize().background(
                Brush.linearGradient(listOf(colors.tertiaryContainer.copy(alpha = 0.45f), colors.surfaceContainerLow))
            )
        )
    }
    Box(
        Modifier.matchParentSize().background(
            Brush.verticalGradient(
                listOf(
                    colors.surface.copy(alpha = 0.68f),
                    colors.surface.copy(alpha = 0.86f),
                    colors.surface.copy(alpha = 0.96f)
                )
            )
        )
    )
}

/** Real refractive liquid-glass capsule powered by Haze 2.2 when glass is enabled and a HazeState source exists. */
@Composable
internal fun LiquidGlassCapsule(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = CircleShape,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    val hazeState = LocalHazeState.current
    val useRealGlass = liquidEnabled() && hazeState != null
    val tintColor = if (useRealGlass) {
        if (dark) Color(0xFF141720).copy(alpha = 0.44f) else Color.White.copy(alpha = 0.56f)
    } else {
        colors.surfaceContainerHigh
    }
    val edgeColor = if (dark) Color.White.copy(alpha = .06f) else Color.Black.copy(alpha = .07f)
    val glassModifier = if (useRealGlass) {
        Modifier
            .shadow(if (dark) 12.dp else 8.dp, shape, ambientColor = Color.Black.copy(alpha = 0.28f), spotColor = Color.Black.copy(alpha = 0.28f))
            .clip(shape)
            .liquidLens(requireNotNull(hazeState), shape)
            .glassFinish(shape, tintColor, dark)
    } else {
        Modifier
            .shadow(if (dark) 8.dp else 6.dp, shape, ambientColor = Color.Black.copy(alpha = 0.2f), spotColor = Color.Black.copy(alpha = 0.2f))
            .clip(shape)
            .background(tintColor)
            .border(0.5.dp, edgeColor, shape)
    }
    Box(modifier.then(glassModifier), content = content)
}

/** Edge-to-edge progressive blur top bar so scrolling posters dissolve smoothly beneath the header. */
@Composable
internal fun ProgressiveBlurHeader(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val glass = liquidEnabled()
    val hazeState = LocalHazeState.current
    val blurModifier = if (glass && hazeState != null) {
        Modifier.backdropBlur(hazeState, if (Build.VERSION.SDK_INT == 30) 12.dp else 22.dp)
    } else Modifier
    val scrim = Brush.verticalGradient(
        listOf(
            colors.background.copy(alpha = if (glass && hazeState != null) 0.84f else 0.96f),
            colors.background.copy(alpha = if (glass && hazeState != null) 0.54f else 0.90f),
            Color.Transparent
        )
    )
    Box(modifier.fillMaxWidth()) {
        Box(Modifier.matchParentSize().then(blurModifier).background(scrim))
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

internal data class DockTab(
    val id: String,
    val label: String,
    val icon: Int,
    val helpTopic: ApiTopic? = null
)

/** Shared floating liquid-glass bottom dock for both OpenCT and OpenCM. */
@Composable
internal fun FloatingNavDock(
    tabs: List<DockTab>,
    selectedId: String,
    onSelect: (DockTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    val reduced = LocalReducedMotion.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        LiquidGlassCapsule(
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().height(62.dp),
            shape = CircleShape
        ) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { tab ->
                    val active = tab.id == selectedId
                    val pillColor by animateColorAsState(
                        targetValue = if (active) colors.primary.copy(alpha = if (dark) 0.20f else 0.14f) else Color.Transparent,
                        animationSpec = EngineMotion.microSpring(reduced),
                        label = "dock-pill"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (active) colors.primary else colors.onSurfaceVariant,
                        animationSpec = EngineMotion.microSpring(reduced),
                        label = "dock-fg"
                    )
                    val interaction = remember { MutableInteractionSource() }
                    val itemModifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .engineFocusRing(CircleShape)
                        .enginePressScale(interaction, 0.96f)
                        .clip(CircleShape)
                        .background(pillColor)
                        .semantics { this.selected = active }
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelect(tab) }
                        )
                        .let { base -> if (tab.helpTopic != null) base.apiHelp(tab.helpTopic) else base }
                    Column(
                        modifier = itemModifier,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            painterResource(tab.icon),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = contentColor
                        )
                        Text(
                            tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun GlassPanel(
    modifier: Modifier = Modifier,
    artwork: String = "",
    shape: Shape = MaterialTheme.shapes.large,
    content: @Composable BoxScope.() -> Unit
) {
    val glass = LocalGlassEnabled.current
    Box(modifier.glassCard(shape)) {
        if (glass && artwork.isNotBlank()) ArtworkMist(artwork)
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlassSheet(onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ModalBottomSheet(
        modifier = Modifier.glassFinish(shape, colors.surfaceContainerLow.copy(alpha = .92f)),
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = shape,
        containerColor = glassContainer(colors.surfaceContainerLow),
        contentColor = colors.onSurface,
        scrimColor = Color.Black.copy(alpha = 0.56f),
        tonalElevation = 0.dp
    ) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}
