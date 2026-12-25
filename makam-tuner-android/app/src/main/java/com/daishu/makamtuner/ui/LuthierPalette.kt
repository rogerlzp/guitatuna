package com.daishu.makamtuner.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * Oud Luthier Workshop Palette:
 * Walnut, cedar, aged parchment, turned brass, Anatolian jade, and cinnabar lacquer.
 */
object LuthierPalette {
    val WalnutBg = Color(0xFF1A100A)
    val WalnutBar = Color(0xFF23150D)
    val WalnutCard = Color(0xFF2A1910)
    val WalnutElevated = Color(0xFF382216)
    val CedarBorder = Color(0xFF523522)

    val ParchmentPrimary = Color(0xFFF3E6CA)
    val ParchmentSecondary = Color(0xFFD7C39E)
    val ParchmentMuted = Color(0xFFA38C6B)

    val BrassGold = Color(0xFFC9A24D)
    val BrassLight = Color(0xFFE7CA82)
    val BrassInk = Color(0xFF1D1108)
    val BrassTint = Color(0x28C9A24D)

    val JadeInTune = Color(0xFF2F9E77)
    val JadeBright = Color(0xFF4CC39A)
    val JadeTint = Color(0x282F9E77)

    val LacquerDanger = Color(0xFFC23B2B)
    val LacquerBright = Color(0xFFE05D4B)
    val LacquerSurface = Color(0xFF3D130E)

    val CautionSurface = Color(0xFF3B220B)
    val BamSurface = Color(0xFF34240D)
    val LooseSurface = Color(0xFF1E201E)
}

@Composable
fun LuthierTabGlyph(
    tabKey: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Round)
        when (tabKey) {
            "tuner" -> {
                drawArc(
                    color = tint,
                    startAngle = 190f,
                    sweepAngle = 160f,
                    useCenter = false,
                    topLeft = Offset(w * 0.12f, h * 0.22f),
                    size = Size(w * 0.76f, h * 0.76f),
                    style = stroke
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.5f, h * 0.76f),
                    end = Offset(w * 0.66f, h * 0.30f),
                    strokeWidth = w * 0.09f,
                    cap = StrokeCap.Round
                )
                drawCircle(color = tint, radius = w * 0.09f, center = Offset(w * 0.5f, h * 0.76f))
            }

            "play" -> {
                drawLine(
                    color = tint,
                    start = Offset(w * 0.38f, h * 0.72f),
                    end = Offset(w * 0.38f, h * 0.22f),
                    strokeWidth = w * 0.09f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.38f, h * 0.22f),
                    end = Offset(w * 0.78f, h * 0.32f),
                    strokeWidth = w * 0.11f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.78f, h * 0.32f),
                    end = Offset(w * 0.78f, h * 0.66f),
                    strokeWidth = w * 0.09f,
                    cap = StrokeCap.Round
                )
                drawCircle(color = tint, radius = w * 0.13f, center = Offset(w * 0.28f, h * 0.73f))
                drawCircle(color = tint, radius = w * 0.12f, center = Offset(w * 0.68f, h * 0.66f))
            }

            "scales" -> {
                val ys = floatArrayOf(0.74f, 0.56f, 0.42f, 0.26f)
                val xs = floatArrayOf(0.18f, 0.38f, 0.58f, 0.78f)
                for (i in ys.indices) {
                    drawLine(
                        color = tint,
                        start = Offset(w * xs[i], h * 0.84f),
                        end = Offset(w * xs[i], h * ys[i]),
                        strokeWidth = w * 0.095f,
                        cap = StrokeCap.Round
                    )
                    drawCircle(color = tint, radius = w * 0.065f, center = Offset(w * xs[i], h * ys[i]))
                }
            }

            "usul" -> {
                drawCircle(
                    color = tint,
                    radius = w * 0.38f,
                    center = Offset(w * 0.5f, h * 0.5f),
                    style = stroke
                )
                drawCircle(color = tint, radius = w * 0.11f, center = Offset(w * 0.5f, h * 0.5f))
                drawCircle(color = tint, radius = w * 0.06f, center = Offset(w * 0.5f, h * 0.13f))
                drawCircle(color = tint, radius = w * 0.06f, center = Offset(w * 0.84f, h * 0.5f))
            }

            else -> {
                val rows = floatArrayOf(0.28f, 0.52f, 0.76f)
                val knobs = floatArrayOf(0.68f, 0.34f, 0.60f)
                for (i in rows.indices) {
                    val y = h * rows[i]
                    drawLine(
                        color = tint,
                        start = Offset(w * 0.14f, y),
                        end = Offset(w * 0.86f, y),
                        strokeWidth = w * 0.075f,
                        cap = StrokeCap.Round
                    )
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(w * knobs[i] - w * 0.08f, y - h * 0.08f),
                        size = Size(w * 0.16f, h * 0.16f),
                        cornerRadius = CornerRadius(w * 0.05f, w * 0.05f)
                    )
                }
            }
        }
    }
}
