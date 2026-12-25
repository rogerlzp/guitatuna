package com.guitatuna.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * DaishuTuner Maple & Ebony Luthier Workbench Palette.
 *
 * Distinct from MakamTuner's warm walnut/parchment/brass system:
 * cooler charcoal ebony surfaces, crisp ivory ink, nickel-silver hardware,
 * maple honey wood accent, pine in-tune indicator, and vermilion tension arc.
 */
object DaishuLuthierPalette {
    val EbonyBg = Color(0xFF121110)
    val EbonyBar = Color(0xFF191716)
    val EbonyCard = Color(0xFF201D1B)
    val EbonyElevated = Color(0xFF2A2623)
    val EbonyWell = Color(0xFF151312)

    val MapleSeam = Color(0xFF6B5848)
    val MapleSeamSubtle = Color(0xFF3E342C)

    val IvoryPrimary = Color(0xFFF5EFE6)
    val NickelSilver = Color(0xFFC5C9CE)
    val NickelMuted = Color(0xFFA89D91)

    val MapleHoney = Color(0xFFD7B48A)
    val MapleTint = Color(0x2AD7B48A)

    val AmberFill = Color(0xFFC4782A)
    val AmberBright = Color(0xFFE6A85C)
    val AmberTint = Color(0x28C4782A)
    val EbonyInk = Color(0xFF16120E)

    val PineInTune = Color(0xFF2F9E66)
    val PineBright = Color(0xFF47C284)
    val PineTint = Color(0x282F9E66)

    val VermilionDanger = Color(0xFFC83E2B)
    val VermilionBright = Color(0xFFF06E58)
    val VermilionSurface = Color(0xFF3A1510)
    val CautionSurface = Color(0xFF36220D)
}

/**
 * Minimalist guitar/workshop line-art glyph replacing raw emojis in DaishuTuner.
 */
@Composable
fun DaishuInstrumentGlyph(
    instrumentKey: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val key = instrumentKey.lowercase()
        when {
            key.contains("ukulele") -> {
                // Compact figure-eight soprano ukulele silhouette
                drawCircle(
                    color = tint,
                    radius = w * 0.20f,
                    center = Offset(w * 0.42f, h * 0.68f),
                    style = stroke
                )
                drawCircle(
                    color = tint,
                    radius = w * 0.14f,
                    center = Offset(w * 0.49f, h * 0.48f),
                    style = stroke
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.56f, h * 0.37f),
                    end = Offset(w * 0.72f, h * 0.18f),
                    strokeWidth = w * 0.09f,
                    cap = StrokeCap.Round
                )
                drawCircle(color = tint, radius = w * 0.05f, center = Offset(w * 0.44f, h * 0.63f))
            }

            key.contains("bass") -> {
                // Long-scale 4-string bass neck + inline 4 pegs + offset body
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.54f),
                    size = Size(w * 0.38f, h * 0.30f),
                    cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                    style = stroke
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.44f, h * 0.58f),
                    end = Offset(w * 0.78f, h * 0.20f),
                    strokeWidth = w * 0.10f,
                    cap = StrokeCap.Round
                )
                // 4 inline tuning pegs
                for (i in 0..3) {
                    val f = i / 3f
                    drawCircle(
                        color = tint,
                        radius = w * 0.042f,
                        center = Offset(w * (0.70f + f * 0.13f), h * (0.14f + f * 0.08f))
                    )
                }
            }

            key.contains("electric") -> {
                // Double-cutaway electric silhouette with pickup bars
                val body = Path().apply {
                    moveTo(w * 0.18f, h * 0.72f)
                    lineTo(w * 0.28f, h * 0.50f)
                    lineTo(w * 0.46f, h * 0.42f)
                    lineTo(w * 0.54f, h * 0.54f)
                    lineTo(w * 0.44f, h * 0.80f)
                    close()
                }
                drawPath(path = body, color = tint, style = stroke)
                drawLine(
                    color = tint,
                    start = Offset(w * 0.48f, h * 0.46f),
                    end = Offset(w * 0.80f, h * 0.16f),
                    strokeWidth = w * 0.09f,
                    cap = StrokeCap.Round
                )
                // Bolt/pickup line
                drawLine(
                    color = tint,
                    start = Offset(w * 0.29f, h * 0.64f),
                    end = Offset(w * 0.41f, h * 0.72f),
                    strokeWidth = w * 0.08f,
                    cap = StrokeCap.Round
                )
            }

            key.contains("nylon") || key.contains("classical") -> {
                // Classical guitar with wide soundhole ring + slotted headstock hint
                drawCircle(
                    color = tint,
                    radius = w * 0.25f,
                    center = Offset(w * 0.36f, h * 0.68f),
                    style = stroke
                )
                drawCircle(
                    color = tint,
                    radius = w * 0.09f,
                    center = Offset(w * 0.40f, h * 0.62f),
                    style = Stroke(width = w * 0.065f)
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.50f, h * 0.50f),
                    end = Offset(w * 0.79f, h * 0.21f),
                    strokeWidth = w * 0.095f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.73f, h * 0.15f),
                    end = Offset(w * 0.85f, h * 0.27f),
                    strokeWidth = w * 0.07f,
                    cap = StrokeCap.Round
                )
            }

            else -> {
                // Acoustic steel-string dreadnought silhouette
                drawCircle(
                    color = tint,
                    radius = w * 0.26f,
                    center = Offset(w * 0.36f, h * 0.68f),
                    style = stroke
                )
                drawCircle(color = tint, radius = w * 0.075f, center = Offset(w * 0.41f, h * 0.62f))
                drawLine(
                    color = tint,
                    start = Offset(w * 0.52f, h * 0.48f),
                    end = Offset(w * 0.80f, h * 0.18f),
                    strokeWidth = w * 0.095f,
                    cap = StrokeCap.Round
                )
                drawCircle(color = tint, radius = w * 0.055f, center = Offset(w * 0.74f, h * 0.14f))
                drawCircle(color = tint, radius = w * 0.055f, center = Offset(w * 0.85f, h * 0.24f))
            }
        }
    }
}

/**
 * Precision 6-tooth gear/rosette icon for workbench settings (replaces ⚙️ emoji).
 */
@Composable
fun DaishuWorkbenchGearGlyph(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val innerR = w * 0.26f
        val outerR = w * 0.42f
        drawCircle(
            color = tint,
            radius = innerR,
            center = Offset(cx, cy),
            style = Stroke(width = w * 0.11f)
        )
        for (i in 0 until 6) {
            val angle = i * (PI / 3.0)
            drawLine(
                color = tint,
                start = Offset(cx + (cos(angle) * (innerR + w * 0.04f)).toFloat(), cy + (sin(angle) * (innerR + w * 0.04f)).toFloat()),
                end = Offset(cx + (cos(angle) * outerR).toFloat(), cy + (sin(angle) * outerR).toFloat()),
                strokeWidth = w * 0.12f,
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Crisp condenser microphone vector glyph (replaces 🎙️ emoji).
 */
@Composable
fun DaishuMicGlyph(
    active: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.105f, cap = StrokeCap.Round)
        val capsuleTopLeft = Offset(w * 0.32f, h * 0.12f)
        val capsuleSize = Size(w * 0.36f, h * 0.50f)
        if (active) {
            drawRoundRect(
                color = tint,
                topLeft = capsuleTopLeft,
                size = capsuleSize,
                cornerRadius = CornerRadius(w * 0.18f, w * 0.18f)
            )
        } else {
            drawRoundRect(
                color = tint,
                topLeft = capsuleTopLeft,
                size = capsuleSize,
                cornerRadius = CornerRadius(w * 0.18f, w * 0.18f),
                style = stroke
            )
        }
        drawArc(
            color = tint,
            startAngle = 15f,
            sweepAngle = 150f,
            useCenter = false,
            topLeft = Offset(w * 0.18f, h * 0.30f),
            size = Size(w * 0.64f, h * 0.44f),
            style = stroke
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.50f, h * 0.74f),
            end = Offset(w * 0.50f, h * 0.90f),
            strokeWidth = w * 0.105f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.32f, h * 0.90f),
            end = Offset(w * 0.68f, h * 0.90f),
            strokeWidth = w * 0.105f,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Clean warning triangle glyph (replaces ⚠️ emoji).
 */
@Composable
fun DaishuAlertGlyph(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(14.dp)) {
        val w = size.width
        val h = size.height
        val tri = Path().apply {
            moveTo(w * 0.50f, h * 0.10f)
            lineTo(w * 0.92f, h * 0.88f)
            lineTo(w * 0.08f, h * 0.88f)
            close()
        }
        drawPath(
            path = tri,
            color = tint,
            style = Stroke(width = w * 0.10f, join = StrokeJoin.Round)
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.50f, h * 0.38f),
            end = Offset(w * 0.50f, h * 0.62f),
            strokeWidth = w * 0.10f,
            cap = StrokeCap.Round
        )
        drawCircle(color = tint, radius = w * 0.055f, center = Offset(w * 0.50f, h * 0.76f))
    }
}
