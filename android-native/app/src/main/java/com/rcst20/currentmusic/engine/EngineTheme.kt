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

internal val Light = lightColorScheme(
    primary = Color(0xFF226B57), onPrimary = Color.White,
    primaryContainer = Color(0xFFD1EEDD), onPrimaryContainer = Color(0xFF103D2E),
    inversePrimary = Color(0xFF9DD5BB),
    secondary = Color(0xFF50665B), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0EBE2), onSecondaryContainer = Color(0xFF243D30),
    tertiary = Color(0xFF965445), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFADDD2), onTertiaryContainer = Color(0xFF5F2D22),
    background = Color(0xFFF8FAF5), onBackground = Color(0xFF1B211D),
    surface = Color(0xFFF8FAF5), onSurface = Color(0xFF1B211D),
    surfaceVariant = Color(0xFFDEE6DD), onSurfaceVariant = Color(0xFF526057),
    surfaceTint = Color(0xFF226B57),
    surfaceBright = Color(0xFFF8FAF5), surfaceDim = Color(0xFFD8DED6),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF1F5EE),
    surfaceContainer = Color(0xFFEBF0E8), surfaceContainerHigh = Color(0xFFE5EBE2),
    surfaceContainerHighest = Color(0xFFDEE5DC),
    outline = Color(0xFF77877C), outlineVariant = Color(0xFFC6D2C7),
    inverseSurface = Color(0xFF2D352F), inverseOnSurface = Color(0xFFF0F5ED),
    error = Color(0xFFBA1A1A), onError = Color.White,
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002)
)

internal val Dark = darkColorScheme(
    primary = Color(0xFF9DD5BB), onPrimary = Color(0xFF073B29),
    primaryContainer = Color(0xFF24513E), onPrimaryContainer = Color(0xFFBCEBD0),
    inversePrimary = Color(0xFF226B57),
    secondary = Color(0xFFB8CCBD), onSecondary = Color(0xFF24392D),
    secondaryContainer = Color(0xFF354B3E), onSecondaryContainer = Color(0xFFD8E9DB),
    tertiary = Color(0xFFF2B5A3), onTertiary = Color(0xFF592C20),
    tertiaryContainer = Color(0xFF723F32), onTertiaryContainer = Color(0xFFFFDCD0),
    background = Color(0xFF101712), onBackground = Color(0xFFE1E9DF),
    surface = Color(0xFF101712), onSurface = Color(0xFFE1E9DF),
    surfaceVariant = Color(0xFF404D43), onSurfaceVariant = Color(0xFFB9C6BA),
    surfaceTint = Color(0xFF9DD5BB),
    surfaceBright = Color(0xFF354037), surfaceDim = Color(0xFF101712),
    surfaceContainerLowest = Color(0xFF0C120E), surfaceContainerLow = Color(0xFF182019),
    surfaceContainer = Color(0xFF1D271F), surfaceContainerHigh = Color(0xFF283229),
    surfaceContainerHighest = Color(0xFF333E34),
    outline = Color(0xFF84978A), outlineVariant = Color(0xFF3F5044),
    inverseSurface = Color(0xFFE1E9DF), inverseOnSurface = Color(0xFF2B342D),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6)
)

internal val EngineShapes = Shapes(
    small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp)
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
