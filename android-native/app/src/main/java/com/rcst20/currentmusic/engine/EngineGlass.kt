package com.rcst20.currentmusic.engine

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal val LocalGlassEnabled = staticCompositionLocalOf { true }
internal val LocalCoverMistEnabled = staticCompositionLocalOf { true }

@Composable
internal fun Modifier.engineBackdrop(): Modifier {
    val colors = MaterialTheme.colorScheme
    return if (LocalGlassEnabled.current) background(Brush.linearGradient(listOf(
        colors.tertiaryContainer, colors.background, colors.primaryContainer
    ))) else background(colors.background)
}

@Composable
internal fun Modifier.glassCard(shape: Shape = MaterialTheme.shapes.large): Modifier {
    val colors = MaterialTheme.colorScheme
    val glass = LocalGlassEnabled.current
    return clip(shape)
        .background(colors.surfaceContainerLow.copy(alpha = if (glass) 0.78f else 1f))
        .border(1.dp, colors.outlineVariant.copy(alpha = 0.7f), shape)
}

/** Restrict blur to a small artwork copy. Interactive content stays in a separate, sharp layer. */
@Composable
internal fun BoxScope.ArtworkMist(artwork: String) {
    if (!LocalGlassEnabled.current || !LocalCoverMistEnabled.current) return
    val colors = MaterialTheme.colorScheme
    Box(Modifier.matchParentSize().background(Brush.linearGradient(
        listOf(colors.tertiaryContainer, colors.primaryContainer, colors.surface)
    )))
    val source = remember(artwork) {
        artwork.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isBlank() && it.password.isBlank() }?.toString()
    }
    if (Build.VERSION.SDK_INT >= 31 && source != null) {
        val context = LocalContext.current
        val request = remember(context, source) {
            ImageRequest.Builder(context).data(source).size(192).crossfade(false).build()
        }
        AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize().blur(32.dp).clearAndSetSemantics {})
    }
    Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
        colors.surface.copy(alpha = 0.74f), colors.surface.copy(alpha = 0.89f), colors.surface
    ))))
}

@Composable
internal fun GlassPanel(
    modifier: Modifier = Modifier,
    artwork: String = "",
    shape: Shape = MaterialTheme.shapes.extraLarge,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalGlassEnabled.current
    Box(modifier.clip(shape).background(colors.surface.copy(alpha = if (glass) 0.76f else 1f))
        .border(1.dp, colors.outlineVariant.copy(alpha = 0.8f), shape)) {
        if (glass) {
            if (artwork.isNotBlank()) ArtworkMist(artwork)
            else Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(
                colors.surfaceBright.copy(alpha = 0.45f), Color.Transparent,
                colors.tertiaryContainer.copy(alpha = 0.32f)
            ))))
        }
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlassSheet(onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismissRequest, sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = if (LocalGlassEnabled.current) colors.surfaceContainerLow.copy(alpha = 0.97f) else colors.surface,
        scrimColor = Color.Black.copy(alpha = 0.42f), tonalElevation = 0.dp) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}
