package com.rcst20.currentmusic.engine

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Unified obsidian dark layers and crisp light surfaces shared by OpenCT and OpenCM.
internal val Light = lightColorScheme(
    primary = Color(0xFF1A56A6), onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E7FA), onPrimaryContainer = Color(0xFF102A4F),
    inversePrimary = Color(0xFFD0D7E3),
    secondary = Color(0xFF4D5667), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE5ECF7), onSecondaryContainer = Color(0xFF162C4D),
    tertiary = Color(0xFF335CC2), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE3E9FA), onTertiaryContainer = Color(0xFF162C63),
    background = Color(0xFFF6F7FA), onBackground = Color(0xFF12151C),
    surface = Color(0xFFF6F7FA), onSurface = Color(0xFF12151C),
    surfaceVariant = Color(0xFFECEFF5), onSurfaceVariant = Color(0xFF5C6577),
    surfaceTint = Color(0xFF6B7487),
    surfaceBright = Color.White, surfaceDim = Color(0xFFE0E5EE),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFECEFF5), surfaceContainerHigh = Color(0xFFE3E7F0),
    surfaceContainerHighest = Color(0xFFD8DEE9),
    outline = Color(0xFF838C9E), outlineVariant = Color(0xFFDCE2EC),
    inverseSurface = Color(0xFF1E222B), inverseOnSurface = Color(0xFFF6F7FA),
    error = Color(0xFFBA1A1A), onError = Color.White,
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002)
)

internal val Dark = darkColorScheme(
    primary = Color(0xFF5DA9FF), onPrimary = Color(0xFF041A33),
    primaryContainer = Color(0xFF1A3252), onPrimaryContainer = Color(0xFFDFECFF),
    inversePrimary = Color(0xFF222836),
    secondary = Color(0xFFA6B0C3), onSecondary = Color(0xFF11151E),
    secondaryContainer = Color(0xFF1F2736), onSecondaryContainer = Color(0xFFE3EEFF),
    tertiary = Color(0xFF9EBCFF), onTertiary = Color(0xFF0E234E),
    tertiaryContainer = Color(0xFF1E2B48), onTertiaryContainer = Color(0xFFDCE6FF),
    background = Color(0xFF0A0B0E), onBackground = Color(0xFFF5F6FA),
    surface = Color(0xFF0A0B0E), onSurface = Color(0xFFF5F6FA),
    surfaceVariant = Color(0xFF1B1E26), onSurfaceVariant = Color(0xFF98A1B3),
    surfaceTint = Color(0xFF8A94A8),
    surfaceBright = Color(0xFF353B4B), surfaceDim = Color(0xFF0A0B0E),
    surfaceContainerLowest = Color(0xFF060709), surfaceContainerLow = Color(0xFF13151B),
    surfaceContainer = Color(0xFF1B1E26), surfaceContainerHigh = Color(0xFF242833),
    surfaceContainerHighest = Color(0xFF2F3442),
    outline = Color(0xFF5A6376), outlineVariant = Color(0xFF262B36),
    inverseSurface = Color(0xFFE7EAF2), inverseOnSurface = Color(0xFF141720),
    error = Color(0xFFFF8F85), onError = Color(0xFF4A0706),
    errorContainer = Color(0xFF751614), onErrorContainer = Color(0xFFFFDAD6)
)

internal val EngineShapes = Shapes(
    small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp)
)

internal val EngineTypography = Typography(
    displaySmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 35.sp, letterSpacing = (-0.4).sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 23.sp, lineHeight = 30.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 27.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 23.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, fontFeatureSettings = "tnum"),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp, fontFeatureSettings = "tnum")
)
