package com.indiematrix.bricklock.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Cast-Iron Mechanical Safe Vault Palette (铸铁机械保险柜)
val ObsidianBg = Color(0xFF121211)       // deep vault recess
val ObsidianSurface = Color(0xFF1A1A1A)  // cast-iron plate #1A1A1A
val ObsidianElevated = Color(0xFF23211E) // stepped iron plate
val VelvetLiner = Color(0xFF3A2420)      // locked chamber velvet liner #3A2420
val VelvetLinerDeep = Color(0xFF261714)  // deep velvet shadow
val BrickGold = Color(0xFFA6843A)        // turned brass #A6843A
val BrickGoldBright = Color(0xFFC8A458)  // chamfered brass highlight
val BrickGoldDeep = Color(0xFF755A22)    // brass shadow
val BrickAmber = Color(0xFFB88E3D)
val BrickCrimson = Color(0xFFDF7A6A)     // iron-oxide lacquer red (WCAG AA on #1A1A1A/#3A2420)
val BrickEmerald = Color(0xFF758E6B)     // oxidized patina sage
val SteelTextPrimary = Color(0xFFEDE4D3) // aged ivory
val SteelTextSecondary = Color(0xFFB5ACA0) // pewter (WCAG AA+)
val SteelTextMuted = Color(0xFF9A9286)   // stamped iron (WCAG AA)
val SteelBorder = Color(0xFF33302B)      // plate seam

private val BrickDarkColorScheme = darkColorScheme(
    primary = BrickGold,
    onPrimary = Color(0xFF161107),
    secondary = BrickGoldBright,
    onSecondary = Color(0xFF161107),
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
    showRivets: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .drawWithContent {
                drawContent()
                if (showRivets) {
                    val inset = 7.dp.toPx()
                    val r = 2.6.dp.toPx()
                    val slot = 1.8.dp.toPx()
                    val pinColor = Color(0xFF3A352E)
                    val rimColor = Color(0xFF0E0D0B)
                    val slotColor = Color(0xFF1B1916)
                    val corners = listOf(
                        Offset(inset, inset),
                        Offset(size.width - inset, inset),
                        Offset(inset, size.height - inset),
                        Offset(size.width - inset, size.height - inset)
                    )
                    corners.forEach { center ->
                        drawCircle(color = rimColor, radius = r + 0.6.dp.toPx(), center = center)
                        drawCircle(color = pinColor, radius = r, center = center)
                        drawLine(
                            color = slotColor,
                            start = Offset(center.x - slot, center.y - slot * 0.55f),
                            end = Offset(center.x + slot, center.y + slot * 0.55f),
                            strokeWidth = 0.8.dp.toPx()
                        )
                    }
                }
            },
        shape = RoundedCornerShape(4.dp),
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
fun BrassNameplateCard(
    pledge: String,
    modifier: Modifier = Modifier,
    label: String = "BRASS PLEDGE // 铭牌誓言",
    highlightTitle: String? = null
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .drawWithContent {
                drawContent()
                // Double inner etched hairline
                val pad = 3.5.dp.toPx()
                drawRoundRect(
                    color = BrickGold.copy(alpha = 0.35f),
                    topLeft = Offset(pad, pad),
                    size = Size(size.width - pad * 2f, size.height - pad * 2f),
                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
                    style = Stroke(width = 0.8.dp.toPx())
                )
                // 4 corner brass pins
                val inset = 7.5.dp.toPx()
                val r = 2.2.dp.toPx()
                listOf(
                    Offset(inset, inset),
                    Offset(size.width - inset, inset),
                    Offset(inset, size.height - inset),
                    Offset(size.width - inset, size.height - inset)
                ).forEach { c ->
                    drawCircle(color = Color(0xFF141008), radius = r + 0.6.dp.toPx(), center = c)
                    drawCircle(color = BrickGoldBright, radius = r, center = c)
                }
            },
        shape = RoundedCornerShape(3.dp),
        color = Color(0xFF271F12),
        border = BorderStroke(1.dp, BrickGold)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawWithContent {
                    // Subtle brushed brass horizontal sheen
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF332816).copy(alpha = 0.5f),
                                Color(0xFF1E170C).copy(alpha = 0.65f)
                            )
                        )
                    )
                    drawContent()
                }
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VaultGlyph(
                    kind = VaultGlyphKind.BOLT_LOCK,
                    tint = BrickGoldBright,
                    size = 13.dp
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(
                    text = label,
                    color = BrickGoldBright,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            }
            if (!highlightTitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = highlightTitle,
                    color = SteelTextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 22.sp
                )
            }
            Spacer(modifier = Modifier.height(if (!highlightTitle.isNullOrBlank()) 4.dp else 5.dp))
            Text(
                text = "「$pledge」",
                color = BrickGoldBright.copy(alpha = 0.92f),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 18.sp
            )
        }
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
            .heightIn(min = 50.dp),
        shape = RoundedCornerShape(4.dp),
        border = if (enabled) BorderStroke(1.dp, BrickGoldBright) else BorderStroke(1.dp, SteelBorder),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = Color(0xFF161107),
            disabledContainerColor = Color(0xFF26231F),
            disabledContentColor = SteelTextMuted
        )
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.4.sp
        )
    }
}

enum class VaultGlyphKind {
    VAULT_WHEEL,
    BOLT_LOCK,
    BOLT_UNLOCK,
    APP_GRID,
    NFC_PLAQUE,
    STREAK_DIAL,
    SHIELD_GUARD,
    BREATHER_PAUSE
}

@Composable
fun VaultGlyph(
    kind: VaultGlyphKind,
    tint: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = (w * 0.085f).coerceAtLeast(1.3f)
        val cx = w / 2f
        val cy = h / 2f

        when (kind) {
            VaultGlyphKind.VAULT_WHEEL -> {
                val outerR = w * 0.42f
                val hubR = w * 0.14f
                drawCircle(color = tint, radius = outerR, style = Stroke(width = sw))
                drawCircle(color = tint, radius = hubR, style = Stroke(width = sw))
                for (i in 0 until 4) {
                    val rad = (i * 90.0 + 45.0) * PI / 180.0
                    val sx = cx + (hubR * cos(rad)).toFloat()
                    val sy = cy + (hubR * sin(rad)).toFloat()
                    val ex = cx + (outerR * cos(rad)).toFloat()
                    val ey = cy + (outerR * sin(rad)).toFloat()
                    drawLine(color = tint, start = Offset(sx, sy), end = Offset(ex, ey), strokeWidth = sw, cap = StrokeCap.Round)
                }
            }

            VaultGlyphKind.BOLT_LOCK -> {
                val bodyTop = h * 0.46f
                val bodyH = h * 0.42f
                val bodyW = w * 0.68f
                val bodyLeft = (w - bodyW) / 2f
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(bodyLeft, bodyTop),
                    size = Size(bodyW, bodyH),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = Stroke(width = sw)
                )
                drawArc(
                    color = tint,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.30f, h * 0.16f),
                    size = Size(w * 0.40f, h * 0.50f),
                    style = Stroke(width = sw, cap = StrokeCap.Square)
                )
                drawCircle(color = tint, radius = w * 0.065f, center = Offset(cx, bodyTop + bodyH * 0.44f))
                drawLine(
                    color = tint,
                    start = Offset(cx, bodyTop + bodyH * 0.48f),
                    end = Offset(cx, bodyTop + bodyH * 0.72f),
                    strokeWidth = sw * 0.9f,
                    cap = StrokeCap.Round
                )
            }

            VaultGlyphKind.BOLT_UNLOCK -> {
                val bodyTop = h * 0.46f
                val bodyH = h * 0.42f
                val bodyW = w * 0.68f
                val bodyLeft = (w - bodyW) / 2f
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(bodyLeft, bodyTop),
                    size = Size(bodyW, bodyH),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = Stroke(width = sw)
                )
                drawArc(
                    color = tint,
                    startAngle = 180f,
                    sweepAngle = 135f,
                    useCenter = false,
                    topLeft = Offset(w * 0.30f, h * 0.13f),
                    size = Size(w * 0.40f, h * 0.50f),
                    style = Stroke(width = sw, cap = StrokeCap.Square)
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.30f, h * 0.36f),
                    end = Offset(w * 0.30f, bodyTop),
                    strokeWidth = sw
                )
                drawCircle(color = tint, radius = w * 0.06f, center = Offset(cx, bodyTop + bodyH * 0.52f))
            }

            VaultGlyphKind.APP_GRID -> {
                val cell = w * 0.32f
                val gap = w * 0.12f
                val startX = (w - (cell * 2f + gap)) / 2f
                val startY = (h - (cell * 2f + gap)) / 2f
                for (r in 0..1) {
                    for (c in 0..1) {
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(startX + c * (cell + gap), startY + r * (cell + gap)),
                            size = Size(cell, cell),
                            cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
                            style = Stroke(width = sw)
                        )
                    }
                }
            }

            VaultGlyphKind.NFC_PLAQUE -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.16f),
                    size = Size(w * 0.72f, h * 0.68f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = Stroke(width = sw)
                )
                drawCircle(color = tint, radius = w * 0.05f, center = Offset(w * 0.30f, cy))
                drawArc(
                    color = tint,
                    startAngle = -45f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(w * 0.24f, h * 0.34f),
                    size = Size(w * 0.32f, h * 0.32f),
                    style = Stroke(width = sw * 0.9f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = tint,
                    startAngle = -45f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(w * 0.28f, h * 0.26f),
                    size = Size(w * 0.44f, h * 0.48f),
                    style = Stroke(width = sw * 0.9f, cap = StrokeCap.Round)
                )
            }

            VaultGlyphKind.STREAK_DIAL -> {
                val outerR = w * 0.41f
                drawCircle(color = tint, radius = outerR, style = Stroke(width = sw))
                for (i in 0 until 8) {
                    val rad = (i * 45.0) * PI / 180.0
                    val r0 = outerR * 0.76f
                    drawLine(
                        color = tint,
                        start = Offset(cx + (r0 * cos(rad)).toFloat(), cy + (r0 * sin(rad)).toFloat()),
                        end = Offset(cx + (outerR * cos(rad)).toFloat(), cy + (outerR * sin(rad)).toFloat()),
                        strokeWidth = sw * 0.75f
                    )
                }
                drawLine(
                    color = tint,
                    start = Offset(cx, cy),
                    end = Offset(cx + w * 0.16f, cy - h * 0.20f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
                drawCircle(color = tint, radius = w * 0.06f, center = Offset(cx, cy))
            }

            VaultGlyphKind.SHIELD_GUARD -> {
                val path = Path().apply {
                    moveTo(cx, h * 0.12f)
                    lineTo(w * 0.84f, h * 0.24f)
                    lineTo(w * 0.80f, h * 0.56f)
                    quadraticBezierTo(w * 0.74f, h * 0.78f, cx, h * 0.90f)
                    quadraticBezierTo(w * 0.26f, h * 0.78f, w * 0.20f, h * 0.56f)
                    lineTo(w * 0.16f, h * 0.24f)
                    close()
                }
                drawPath(path = path, color = tint, style = Stroke(width = sw, join = StrokeJoin.Miter))
                drawLine(
                    color = tint,
                    start = Offset(cx, h * 0.30f),
                    end = Offset(cx, h * 0.70f),
                    strokeWidth = sw * 0.85f
                )
            }

            VaultGlyphKind.BREATHER_PAUSE -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.14f),
                    size = Size(w * 0.72f, h * 0.72f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = Stroke(width = sw)
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.39f, h * 0.32f),
                    end = Offset(w * 0.39f, h * 0.68f),
                    strokeWidth = sw * 1.15f,
                    cap = StrokeCap.Square
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.61f, h * 0.32f),
                    end = Offset(w * 0.61f, h * 0.68f),
                    strokeWidth = sw * 1.15f,
                    cap = StrokeCap.Square
                )
            }
        }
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
