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
    val ObsidianBg = Color(0xFF090714)
    val DeepSurface = Color(0xFF120E24)
    val CardSurface = Color(0xFF1A1433)
    val CardElevated = Color(0xFF241C44)
    val CardBorder = Color(0xFF362A63)

    val ElectricViolet = Color(0xFF8B5CF6)
    val NeonPurple = Color(0xFFA855F7)
    val IndigoGlow = Color(0xFF6366F1)
    val NeonMagenta = Color(0xFFEC4899)
    val CyberCyan = Color(0xFF06B6D4)

    val PurgeRose = Color(0xFFF43F5E)
    val PurgeRoseDark = Color(0xFFBE123C)
    val KeepEmerald = Color(0xFF10B981)
    val StarAmber = Color(0xFFF59E0B)

    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFFC4B5FD)
    val TextMuted = Color(0xFF94A3B8)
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
