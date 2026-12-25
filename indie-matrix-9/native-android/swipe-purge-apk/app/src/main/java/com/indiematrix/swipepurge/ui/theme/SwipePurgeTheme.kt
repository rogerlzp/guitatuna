package com.indiematrix.swipepurge.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object NeonPalette {
    // Darkroom Lightbox Palette (achromatic neutral dark + warm photo paper + safelight sage + terracotta)
    // Property names retained for backward compatibility across UI components.
    val ObsidianBg = Color(0xFF121212)
    val DeepSurface = Color(0xFF1A1A1A)
    val CardSurface = Color(0xFF222222)
    val CardElevated = Color(0xFF2C2C2C)
    val CardBorder = Color(0xFF3A3A3A)

    val ElectricViolet = Color(0xFF3E6A50)
    val NeonPurple = Color(0xFF528768)
    val IndigoGlow = Color(0xFF24332A)
    val NeonMagenta = Color(0xFFD48C46)
    val CyberCyan = Color(0xFFD8CFC0)

    val PurgeRose = Color(0xFFC84B31)
    val PurgeRoseDark = Color(0xFF9C3723)
    val KeepEmerald = Color(0xFF457D5B)
    val StarAmber = Color(0xFFD9A441)

    val TextPrimary = Color(0xFFF3EEE6)
    val TextSecondary = Color(0xFFC9C2B8)
    val TextMuted = Color(0xFF8E8880)
}

private val SwipePurgeDarkColorScheme = darkColorScheme(
    primary = NeonPalette.ElectricViolet,
    onPrimary = Color.White,
    primaryContainer = NeonPalette.CardElevated,
    onPrimaryContainer = NeonPalette.TextSecondary,
    secondary = NeonPalette.NeonMagenta,
    onSecondary = Color.White,
    tertiary = NeonPalette.CyberCyan,
    background = NeonPalette.ObsidianBg,
    onBackground = NeonPalette.TextPrimary,
    surface = NeonPalette.DeepSurface,
    onSurface = NeonPalette.TextPrimary,
    surfaceVariant = NeonPalette.CardSurface,
    onSurfaceVariant = NeonPalette.TextMuted,
    error = NeonPalette.PurgeRose,
    onError = Color.White
)

private val SwipePurgeTypography = Typography(
    headlineLarge = TextStyle(
        fontWeight = FontWeight.ExtraBold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun SwipePurgeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SwipePurgeDarkColorScheme,
        typography = SwipePurgeTypography,
        content = content
    )
}
