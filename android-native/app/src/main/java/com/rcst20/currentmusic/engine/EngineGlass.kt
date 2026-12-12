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

@Composable
internal fun Modifier.engineBackdrop(): Modifier = background(MaterialTheme.colorScheme.background)

@Composable
internal fun Modifier.glassCard(shape: Shape = MaterialTheme.shapes.large): Modifier {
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
    if (Build.VERSION.SDK_INT >= 31 && source != null) {
        val context = LocalContext.current
        val request = remember(context, source) {
            ImageRequest.Builder(context).data(source).size(192).crossfade(false).build()
        }
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize().blur(36.dp).clearAndSetSemantics {}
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
    val glass = LocalGlassEnabled.current
    val hazeState = LocalHazeState.current
    val useRealGlass = glass && hazeState != null
    val tintColor = if (useRealGlass) {
        if (dark) Color(0xFF141720).copy(alpha = 0.44f) else Color.White.copy(alpha = 0.56f)
    } else {
        colors.surfaceContainerHigh
    }
    val edgeColor = if (dark) Color.White.copy(alpha = if (useRealGlass) 0.14f else 0.06f)
    else Color.Black.copy(alpha = if (useRealGlass) 0.06f else 0.07f)
    val glassModifier = if (useRealGlass) {
        val style = remember(shape) { GlassStyle.regular.then { shape(shape) } }
        Modifier
            .shadow(if (dark) 12.dp else 8.dp, shape, ambientColor = Color.Black.copy(alpha = 0.28f), spotColor = Color.Black.copy(alpha = 0.28f))
            .clip(shape)
            .hazeGlass(input = HazeInput.Sources(requireNotNull(hazeState)), style = style)
            .background(tintColor)
            .border(0.5.dp, edgeColor, shape)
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
    val glass = LocalGlassEnabled.current
    val hazeState = LocalHazeState.current
    val blurModifier = if (glass && hazeState != null) {
        val style = remember { HazeBlurStyle { blurRadius(22.dp) } }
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

@Composable
internal fun GlassPanel(
    modifier: Modifier = Modifier,
    artwork: String = "",
    shape: Shape = MaterialTheme.shapes.large,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalGlassEnabled.current
    val light = colors.background.luminance() >= 0.5f
    val border = if (light) Color.Black.copy(alpha = 0.055f) else Color.White.copy(alpha = 0.075f)
    val container = if (artwork.isNotBlank() && glass) colors.surfaceContainerLow.copy(alpha = 0.86f)
    else colors.surfaceContainerLow
    Box(
        modifier
            .let { if (light) it.shadow(3.dp, shape, ambientColor = Color.Black.copy(alpha = 0.05f), spotColor = Color.Black.copy(alpha = 0.05f)) else it }
            .clip(shape)
            .background(container)
            .border(0.5.dp, border, shape)
    ) {
        if (glass && artwork.isNotBlank()) ArtworkMist(artwork)
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlassSheet(onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colors.surfaceContainerLow,
        scrimColor = Color.Black.copy(alpha = 0.56f),
        tonalElevation = 0.dp
    ) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}
