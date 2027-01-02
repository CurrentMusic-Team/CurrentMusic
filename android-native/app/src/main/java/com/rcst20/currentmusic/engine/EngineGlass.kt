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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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

@Composable
internal fun Modifier.engineBackdrop(): Modifier = background(MaterialTheme.colorScheme.background)

@Composable
internal fun Modifier.glassCard(shape: Shape = MaterialTheme.shapes.large): Modifier {
    val colors = MaterialTheme.colorScheme
    val light = colors.background.luminance() >= 0.5f
    val border = LocalSemanticColors.current.cardBorder
    return (if (light) shadow(3.dp, shape, ambientColor = Color.Black.copy(alpha = 0.05f), spotColor = Color.Black.copy(alpha = 0.06f)) else this)
        .clip(shape)
        .background(colors.surfaceContainerLow)
        .border(0.5.dp, border, shape)
}

/** Restrict blur to a small artwork copy. Interactive content stays in a separate, sharp layer. */
@Composable
internal fun BoxScope.ArtworkMist(artwork: String) {
    if (!LocalCoverMistEnabled.current) return
    val colors = MaterialTheme.colorScheme
    val source = remember(artwork) {
        artwork.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isBlank() && it.password.isBlank() }?.toString()
    }
    if (source != null) {
        val context = LocalContext.current
        val request = remember(context, source) {
            ImageRequest.Builder(context).data(source).size(192).crossfade(false)
                .apply { if (Build.VERSION.SDK_INT < 31) allowHardware(false).transformations(BackdropBlur(10)) }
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

@Composable
internal fun glassControlsEnabled() = Build.VERSION.SDK_INT >= 30 && LocalGlassEnabled.current

/** Only call on controls outside their capture layer, never on a sheet or its window. */
@Composable
internal fun Modifier.controlGlass(
    source: HazeState?,
    shape: RoundedCornerShape,
    dark: Boolean,
    interaction: MutableInteractionSource? = null
): Modifier {
    if (source == null || !glassControlsEnabled()) return this
    val base = if (dark) DarkSemanticColors.glassBase else LightSemanticColors.glassBase
    val surface = clip(shape)
    if (Build.VERSION.SDK_INT == 30) {
        // Glass optics need newer graphics APIs. Haze's API 30 blur is opt-in.
        val blur = remember { HazeBlurStyle { blurEnabled(true); blurRadius(12.dp) } }
        return surface.hazeBlur(input = HazeInput.Sources(source), style = blur)
            .background(base.copy(alpha = .72f))
            .border(.5.dp, (if (dark) Color.White else Color.Black).copy(alpha = .12f), shape)
    }
    val reduced = LocalReducedMotion.current
    val style = remember(shape, base, reduced) {
        GlassStyle.regular.then {
            shape(shape)
            backgroundColor(base)
            tint(base.copy(alpha = .43f))
            fallbackColor(base.copy(alpha = .82f))
            if (!reduced) pressed {
                lightingIntensity(.65f)
                refractionMultiplier(1.18f)
            }
        }
    }
    return surface.hazeGlass(input = HazeInput.Sources(source), style = style, interactionSource = interaction)
}

@Composable
internal fun LiquidGlassCapsule(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = CircleShape,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .5f
    val source = LocalHazeState.current
    val frame = modifier.shadow(if (dark) 10.dp else 7.dp, shape,
        ambientColor = Color.Black.copy(alpha = .20f), spotColor = Color.Black.copy(alpha = .20f))
    val panel = if (glassControlsEnabled() && source != null) frame.controlGlass(source, shape, dark)
        else frame.clip(shape).background(colors.surfaceContainerHigh)
    Box(panel, content = content)
}

/** Edge-to-edge progressive blur top bar so scrolling posters dissolve smoothly beneath the header. */
@Composable
internal fun ProgressiveBlurHeader(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val glass = glassControlsEnabled()
    val hazeState = LocalHazeState.current
    val blurModifier = if (glass && hazeState != null) {
        val style = remember { HazeBlurStyle { blurEnabled(true); blurRadius(if (Build.VERSION.SDK_INT == 30) 12.dp else 22.dp) } }
        Modifier.hazeBlur(input = HazeInput.Sources(hazeState), style = style)
    } else Modifier
    val scrim = Brush.verticalGradient(
        listOf(
            colors.background.copy(alpha = if (glass && hazeState != null) 0.84f else 0.96f),
            colors.background.copy(alpha = if (glass && hazeState != null) 0.54f else 0.90f),
            colors.background.copy(alpha = if (glass && hazeState != null) 0f else 0f)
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

/** Vertical floating liquid-glass rail for Expanded (tablet/desktop >=840dp) viewports. */
@Composable
internal fun AdaptiveNavRail(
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
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 12.dp, top = 76.dp, bottom = 20.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        LiquidGlassCapsule(
            modifier = Modifier.width(EngineSpacing.NavRailWidth - 12.dp),
            shape = RoundedCornerShape(28.dp)
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                tabs.forEach { tab ->
                    val active = tab.id == selectedId
                    val pillColor by animateColorAsState(
                        targetValue = if (active) colors.primary.copy(alpha = if (dark) 0.22f else 0.14f) else Color.Transparent,
                        animationSpec = EngineMotion.microSpring(reduced),
                        label = "rail-pill"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (active) colors.primary else colors.onSurfaceVariant,
                        animationSpec = EngineMotion.microSpring(reduced),
                        label = "rail-fg"
                    )
                    val interaction = remember { MutableInteractionSource() }
                    val itemModifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .engineFocusRing(RoundedCornerShape(18.dp))
                        .enginePressScale(interaction, 0.96f)
                        .clip(RoundedCornerShape(18.dp))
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
                        modifier = itemModifier.padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
                    ) {
                        Icon(
                            painterResource(tab.icon),
                            contentDescription = null,
                            modifier = Modifier.size(21.dp),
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
    val colors = MaterialTheme.colorScheme
    val mist = LocalCoverMistEnabled.current
    val light = colors.background.luminance() >= 0.5f
    val border = LocalSemanticColors.current.cardBorder
    val container = if (artwork.isNotBlank() && mist) colors.surfaceContainerLow.copy(alpha = 0.86f)
    else colors.surfaceContainerLow
    Box(
        modifier
            .let { if (light) it.shadow(3.dp, shape, ambientColor = Color.Black.copy(alpha = 0.05f), spotColor = Color.Black.copy(alpha = 0.05f)) else it }
            .clip(shape)
            .background(container)
            .border(0.5.dp, border, shape)
    ) {
        if (mist && artwork.isNotBlank()) ArtworkMist(artwork)
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlassSheet(onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Material owns the sheet offset and shape. An outer background would stay at
    // the top of the window while the content slides up from the bottom.
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colors.surfaceContainerLow.copy(alpha = 1f),
        contentColor = colors.onSurface,
        scrimColor = Color.Black.copy(alpha = 0.56f),
        tonalElevation = 0.dp
    ) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}
