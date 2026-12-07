package com.indiematrix.bricklock.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val ObsidianBg = Color(0xFF090A0D)
val ObsidianSurface = Color(0xFF12151C)
val ObsidianElevated = Color(0xFF1A1F2B)
val BrickGold = Color(0xFFD4AF37)
val BrickGoldBright = Color(0xFFF5C451)
val BrickGoldDeep = Color(0xFF9A7B1C)
val BrickAmber = Color(0xFFF59E0B)
val BrickCrimson = Color(0xFFEF4444)
val BrickEmerald = Color(0xFF10B981)
val SteelTextPrimary = Color(0xFFF8FAFC)
val SteelTextSecondary = Color(0xFF94A3B8)
val SteelTextMuted = Color(0xFF64748B)
val SteelBorder = Color(0xFF252C3B)

private val BrickDarkColorScheme = darkColorScheme(
    primary = BrickGold,
    onPrimary = Color(0xFF0A0B0E),
    secondary = BrickGoldBright,
    onSecondary = Color(0xFF0A0B0E),
    tertiary = BrickEmerald,
    background = ObsidianBg,
    onBackground = SteelTextPrimary,
    surface = ObsidianSurface,
    onSurface = SteelTextPrimary,
    surfaceVariant = ObsidianElevated,
    onSurfaceVariant = SteelTextSecondary,
    error = BrickCrimson
)

@Composable
fun BrickLockTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BrickDarkColorScheme,
        content = content
    )
}

@Composable
fun IndustrialCard(
    modifier: Modifier = Modifier,
    borderColor: Color = SteelBorder,
    backgroundColor: Color = ObsidianSurface,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = backgroundColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun GoldPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = BrickGold
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = Color(0xFF0B0C10),
            disabledContainerColor = Color(0xFF2A303D),
            disabledContentColor = Color(0xFF64748B)
        )
    ) {
        Text(
            text = text,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.5.sp
        )
    }
}

/**
 * 禁用粘贴弹窗菜单的自定义 TextToolbar，强制用户在 45 字清醒誓言模式逐字手打
 */
object DisabledPasteTextToolbar : TextToolbar {
    override val status: TextToolbarStatus = TextToolbarStatus.Hidden

    override fun hide() = Unit

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?
    ) {
        // 严格屏蔽系统剪贴板粘贴菜单弹出
    }
}
