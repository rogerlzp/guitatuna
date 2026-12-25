package com.luopan.sky.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Architectural Heliometer & Optical Daylight Survey (建筑测绘日晷仪)
val SkyBg = Color(0xFF141514)
val SkyWarm = Color(0xFFDBA54B)
val SkyCard = Color(0xFF1E201E)
val SkyCardElevated = Color(0xFF282B28)
val SkyMuted = Color(0xFFA8A399)
val SkyOnWarm = Color(0xFF191307)
val SkyHorizon = Color(0xFF5B9E8E)
val SkyAlert = Color(0xFFE07862)
val SkyInk = Color(0xFFF0ECE3)
val SkyBorder = Color(0xFF3A3E3A)

private val SkyColorScheme = darkColorScheme(
    primary = SkyWarm,
    onPrimary = SkyOnWarm,
    background = SkyBg,
    onBackground = SkyInk,
    surface = SkyCard,
    onSurface = SkyInk,
    surfaceVariant = SkyCardElevated,
    onSurfaceVariant = SkyMuted,
    secondary = SkyHorizon,
    onSecondary = SkyBg,
    outline = SkyBorder,
)

private val SkyTypography = Typography(
    headlineMedium = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Medium),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun SkyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SkyColorScheme,
        typography = SkyTypography,
        content = content,
    )
}