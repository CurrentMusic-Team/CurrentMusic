package com.rcst20.currentmusic.engine

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal enum class WindowWidthClass { COMPACT, MEDIUM, EXPANDED }

internal fun windowWidthClass(width: Dp): WindowWidthClass = when {
    width >= 840.dp -> WindowWidthClass.EXPANDED
    width >= 600.dp -> WindowWidthClass.MEDIUM
    else -> WindowWidthClass.COMPACT
}

internal object EngineSpacing {
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp
    val PageCompact = 20.dp
    val PageExpanded = 28.dp
    val Section = 24.dp
    val MinTouchTarget = 48.dp
    val NavRailWidth = 84.dp
    val MaxFormWidth = 560.dp
    val MaxListWidth = 860.dp
    val MaxGridWidth = 1240.dp
}

@Immutable
internal data class SemanticColors(
    val ratingGold: Color,
    val rankGoldBg: Color,
    val rankGoldFg: Color,
    val rankSilverBg: Color,
    val rankSilverFg: Color,
    val rankBronzeBg: Color,
    val rankBronzeFg: Color,
    val rankGoldText: Color,
    val rankSilverText: Color,
    val rankBronzeText: Color,
    val statusOk: Color,
    val statusWarn: Color,
    val chorusAccent: Color,
    val favoritePink: Color,
    val cardBorder: Color,
    val glassBase: Color
)

internal val DarkSemanticColors = SemanticColors(
    ratingGold = Color(0xFFF2C46D),
    rankGoldBg = Color(0xFFE5AB35),
    rankGoldFg = Color(0xFF1A1200),
    rankSilverBg = Color(0xFFB4BFCE),
    rankSilverFg = Color(0xFF10151C),
    rankBronzeBg = Color(0xFFCA834E),
    rankBronzeFg = Color(0xFF1C0E04),
    rankGoldText = Color(0xFFE9BE79),
    rankSilverText = Color(0xFFB7C2D1),
    rankBronzeText = Color(0xFFD59B6B),
    statusOk = Color(0xFF6CD499),
    statusWarn = Color(0xFFF0C16B),
    chorusAccent = Color(0xFFFFD166),
    favoritePink = Color(0xFFFF5E7E),
    cardBorder = Color.White.copy(alpha = 0.07f),
    glassBase = Color(0xFF10131C)
)

internal val LightSemanticColors = SemanticColors(
    ratingGold = Color(0xFF9A610C),
    rankGoldBg = Color(0xFFE5AB35),
    rankGoldFg = Color(0xFF1A1200),
    rankSilverBg = Color(0xFFB4BFCE),
    rankSilverFg = Color(0xFF10151C),
    rankBronzeBg = Color(0xFFCA834E),
    rankBronzeFg = Color(0xFF1C0E04),
    rankGoldText = Color(0xFFB57409),
    rankSilverText = Color(0xFF5D6A7B),
    rankBronzeText = Color(0xFF9C5926),
    statusOk = Color(0xFF1E7E49),
    statusWarn = Color(0xFFA66A0A),
    chorusAccent = Color(0xFFD69A12),
    favoritePink = Color(0xFFE13A5E),
    cardBorder = Color.Black.copy(alpha = 0.06f),
    glassBase = Color.White
)

internal val LocalSemanticColors = staticCompositionLocalOf { DarkSemanticColors }
internal val LocalWindowWidthClass = staticCompositionLocalOf { WindowWidthClass.COMPACT }

@Composable
internal fun enginePagePadding(): Dp =
    if (LocalWindowWidthClass.current == WindowWidthClass.EXPANDED) EngineSpacing.PageExpanded else EngineSpacing.PageCompact
