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

// Neutral surfaces and restrained contrast, informed by shadcn/ui's visual language.
internal val Light = lightColorScheme(
    primary = Color(0xFF18181B), onPrimary = Color.White,
    primaryContainer = Color(0xFFE8EBF2), onPrimaryContainer = Color(0xFF202534),
    inversePrimary = Color(0xFFD4D4D8),
    secondary = Color(0xFF52525B), onSecondary = Color.White,
    secondaryContainer = Color(0xFFF0F1F4), onSecondaryContainer = Color(0xFF27272A),
    tertiary = Color(0xFF345DC7), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE5EBFC), onTertiaryContainer = Color(0xFF173468),
    background = Color(0xFFFAFAFB), onBackground = Color(0xFF18181B),
    surface = Color(0xFFFAFAFB), onSurface = Color(0xFF18181B),
    surfaceVariant = Color(0xFFF0F0F3), onSurfaceVariant = Color(0xFF65656F),
    surfaceTint = Color(0xFF71717A),
    surfaceBright = Color.White, surfaceDim = Color(0xFFE1E1E6),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF5F5F7),
    surfaceContainer = Color(0xFFF0F0F3), surfaceContainerHigh = Color(0xFFEAEAEF),
    surfaceContainerHighest = Color(0xFFE2E2E8),
    outline = Color(0xFF85858F), outlineVariant = Color(0xFFE1E1E7),
    inverseSurface = Color(0xFF27272A), inverseOnSurface = Color(0xFFFAFAFA),
    error = Color(0xFFBA1A1A), onError = Color.White,
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002)
)

internal val Dark = darkColorScheme(
    primary = Color(0xFFFAFAFA), onPrimary = Color(0xFF18181B),
    primaryContainer = Color(0xFF2B3040), onPrimaryContainer = Color(0xFFE2E7F4),
    inversePrimary = Color(0xFF27272A),
    secondary = Color(0xFFA1A1AA), onSecondary = Color(0xFF18181B),
    secondaryContainer = Color(0xFF26262D), onSecondaryContainer = Color(0xFFE4E4E7),
    tertiary = Color(0xFFACC4FF), onTertiary = Color(0xFF12295A),
    tertiaryContainer = Color(0xFF23385D), onTertiaryContainer = Color(0xFFDCE6FF),
    background = Color(0xFF111114), onBackground = Color(0xFFF4F4F5),
    surface = Color(0xFF111114), onSurface = Color(0xFFF4F4F5),
    surfaceVariant = Color(0xFF28282F), onSurfaceVariant = Color(0xFFA6A6B0),
    surfaceTint = Color(0xFFA1A1AA),
    surfaceBright = Color(0xFF38383F), surfaceDim = Color(0xFF111114),
    surfaceContainerLowest = Color(0xFF0C0C0E), surfaceContainerLow = Color(0xFF19191E),
    surfaceContainer = Color(0xFF212127), surfaceContainerHigh = Color(0xFF292930),
    surfaceContainerHighest = Color(0xFF34343C),
    outline = Color(0xFF8A8A96), outlineVariant = Color(0xFF32323B),
    inverseSurface = Color(0xFFE4E4E7), inverseOnSurface = Color(0xFF27272A),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6)
)

internal val EngineShapes = Shapes(
    small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(24.dp)
)

internal val EngineTypography = Typography(
    headlineMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 36.sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 23.sp, lineHeight = 31.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 29.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 24.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 25.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 19.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp)
)
