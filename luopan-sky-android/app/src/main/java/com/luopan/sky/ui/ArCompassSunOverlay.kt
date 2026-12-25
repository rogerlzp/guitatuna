package com.luopan.sky.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.luopan.sky.engine.GLAZING_DOUBLE_CLEAR
import com.luopan.sky.engine.GLAZING_DOUBLE_LOWE
import com.luopan.sky.engine.GLAZING_NONE
import com.luopan.sky.engine.GLAZING_SINGLE_CLEAR
import com.luopan.sky.engine.GLAZING_TRIPLE_LOWE
import com.luopan.sky.engine.NormalizedBox
import com.luopan.sky.engine.PreviewViewportProjection
import com.luopan.sky.engine.buildArCameraView
import com.luopan.sky.engine.cardinalDirectionText
import com.luopan.sky.engine.glazingLabel
import com.luopan.sky.engine.projectArSunArcs
import com.luopan.sky.engine.tapeOffsetFraction
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val TAPE_SPAN_DEG = 120.0

@Composable
fun ArBearingTapeBar(
    trueBearingDeg: Double,
    declinationDeg: Double,
    elevationDeg: Double,
    isFlatPosture: Boolean,
    locked: Boolean,
    lockedWindowNormalAzDeg: Double? = null,
    manualBiasDeg: Double,
    magAnomalous: Boolean,
    showSunArc: Boolean,
    onDragBiasDelta: (Double) -> Unit,
    onResetBias: () -> Unit,
    onToggleLock: () -> Unit,
    onToggleSunArc: () -> Unit,
    onOpenCalibration: () -> Unit,
) {
    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 26f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
    }
    val degPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 20f
            textAlign = Paint.Align.CENTER
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // 顶部 120° AR 横向方位刻度带（可左右拖动微调偏置）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .background(Color(0x99080D18), RoundedCornerShape(8.dp))
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { _, dragAmount ->
                        val widthPx = size.width.toFloat().coerceAtLeast(1f)
                        val deltaDeg = (-dragAmount / widthPx) * TAPE_SPAN_DEG
                        onDragBiasDelta(deltaDeg)
                    }
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // 真北(金线)与磁北(红线)
                val trueNorthX = tapeOffsetFraction(0.0, trueBearingDeg, TAPE_SPAN_DEG).toFloat()
                if (trueNorthX in -0.02f..1.02f) {
                    drawLine(
                        color = Color(0xFFF7C548),
                        start = Offset(trueNorthX * w, 4f),
                        end = Offset(trueNorthX * w, h - 4f),
                        strokeWidth = 3f,
                    )
                }
                val magNorthX = tapeOffsetFraction(declinationDeg, trueBearingDeg, TAPE_SPAN_DEG).toFloat()
                if (magNorthX in -0.02f..1.02f && abs(declinationDeg) > 0.2) {
                    drawLine(
                        color = Color(0xCCFF6B35),
                        start = Offset(magNorthX * w, 8f),
                        end = Offset(magNorthX * w, h - 8f),
                        strokeWidth = 2f,
                    )
                }

                // 每 15° 刻线 + 方位汉字
                var b = 0
                while (b < 360) {
                    val x = tapeOffsetFraction(b.toDouble(), trueBearingDeg, TAPE_SPAN_DEG).toFloat()
                    if (x in -0.03f..1.03f) {
                        val px = x * w
                        val cardinal = when (b) {
                            0 -> "北"
                            90 -> "东"
                            180 -> "南"
                            270 -> "西"
                            else -> null
                        }
                        val isMajor = b % 45 == 0
                        drawLine(
                            color = if (cardinal != null) SkyWarm else Color(0xAAFFFFFF),
                            start = Offset(px, if (isMajor) h - 18f else h - 12f),
                            end = Offset(px, h - 2f),
                            strokeWidth = if (isMajor) 2.5f else 1.3f,
                        )
                        if (cardinal != null) {
                            labelPaint.color = android.graphics.Color.rgb(245, 176, 65)
                            drawContext.canvas.nativeCanvas.drawText(cardinal, px, 22f, labelPaint)
                        } else if (isMajor) {
                            drawContext.canvas.nativeCanvas.drawText("${b}°", px, 22f, degPaint)
                        }
                    }
                    b += 15
                }

                // 居中红/金 ▼ 指针
                val cx = w / 2f
                val pointer = Path().apply {
                    moveTo(cx, h - 20f)
                    lineTo(cx - 8f, h - 33f)
                    lineTo(cx + 8f, h - 33f)
                    close()
                }
                drawPath(pointer, color = if (locked) SkyHorizon else Color(0xFFFF6B35))
            }
        }

        // 实时真北读数 + 锁向 / 太阳轨迹 / 校准控制条
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (magAnomalous) Color(0xDD4D2C12) else Color(0xCC1E2942),
                modifier = Modifier.clickable {
                    if (abs(manualBiasDeg) >= 1.0) onResetBias()
                },
            ) {
                val postureTag = if (isFlatPosture) "平" else "仰${elevationDeg.roundToInt()}°"
                val biasTag = if (abs(manualBiasDeg) >= 1.0) "·微调${manualBiasDeg.roundToInt()}°↺" else ""
                val warnTag = if (magAnomalous) " [干扰]" else ""
                Text(
                    text = "真北 ${trueBearingDeg.roundToInt()}° ${cardinalDirectionText(trueBearingDeg)} · $postureTag$biasTag$warnTag",
                    color = if (magAnomalous) Color(0xFFFFB74D) else SkyWarm,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                )
            }
            Box(modifier = Modifier.weight(1f))
            Surface(
                shape = CircleShape,
                color = if (locked) SkyHorizon.copy(alpha = 0.72f) else Color(0xCC232623),
                modifier = Modifier.clickable(onClick = onToggleLock),
            ) {
                val lockLabel = if (locked && lockedWindowNormalAzDeg != null) {
                    "已锁窗向${lockedWindowNormalAzDeg.roundToInt()}°"
                } else if (locked) {
                    "已锁窗向"
                } else {
                    "锁定窗向"
                }
                Text(
                    text = lockLabel,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                )
            }
            Surface(
                shape = CircleShape,
                color = if (showSunArc) Color(0xCC4D3212) else Color(0xCC232623),
                modifier = Modifier.clickable(onClick = onToggleSunArc),
            ) {
                Text(
                    text = if (showSunArc) "日轨 开" else "日轨 关",
                    color = if (showSunArc) SkyWarm else SkyMuted,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                )
            }
            Surface(
                shape = CircleShape,
                color = if (magAnomalous) Color(0xDD8C4A10) else Color(0xCC2A3348),
                modifier = Modifier.clickable(onClick = onOpenCalibration),
            ) {
                Text(
                    text = "校准",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
fun WindowAlignmentGuideOverlay(
    viewport: PreviewViewportProjection,
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val left = viewport.contentLeftPx
        val top = viewport.contentTopPx
        val w = viewport.contentWidthPx.coerceAtLeast(1f)
        val h = viewport.contentHeightPx.coerceAtLeast(1f)
        val guideColor = Color.White.copy(alpha = 0.24f)
        val cx = left + w / 2f
        val cy = top + h / 2f
        val arm = 26f
        drawLine(guideColor, Offset(cx - arm, cy), Offset(cx + arm, cy), strokeWidth = 1.6f)
        drawLine(guideColor, Offset(cx, cy - arm), Offset(cx, cy + arm), strokeWidth = 1.6f)
        val leftX = left + w * 0.28f
        val rightX = left + w * 0.72f
        val topY = top + h * 0.24f
        val botY = top + h * 0.74f
        drawLine(guideColor, Offset(leftX, topY), Offset(leftX, botY), strokeWidth = 1.2f)
        drawLine(guideColor, Offset(rightX, topY), Offset(rightX, botY), strokeWidth = 1.2f)
    }
}

@Composable
fun WindowApertureBoxOverlay(
    viewport: PreviewViewportProjection,
    box: NormalizedBox,
    interactive: Boolean,
    onBoxChange: (NormalizedBox) -> Unit,
) {
    val currentBox by rememberUpdatedState(box)
    val currentOnChange by rememberUpdatedState(onBoxChange)
    var activeCorner by remember { mutableStateOf(-1) }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(interactive, viewport) {
                if (!interactive) return@pointerInput
                detectDragGestures(
                    onDragStart = { pos ->
                        val cw = viewport.contentWidthPx.coerceAtLeast(1f)
                        val ch = viewport.contentHeightPx.coerceAtLeast(1f)
                        val u = ((pos.x - viewport.contentLeftPx) / cw).toDouble().coerceIn(0.0, 1.0)
                        val v = ((pos.y - viewport.contentTopPx) / ch).toDouble().coerceIn(0.0, 1.0)
                        val nb = currentBox.normalized()
                        val corners = listOf(
                            nb.left to nb.top,
                            nb.right to nb.top,
                            nb.left to nb.bottom,
                            nb.right to nb.bottom,
                        )
                        val best = corners.withIndex().minByOrNull { (_, c) ->
                            val du = c.first - u
                            val dv = c.second - v
                            du * du + dv * dv
                        }
                        activeCorner = if (best != null &&
                            ((best.value.first - u) * (best.value.first - u) +
                                (best.value.second - v) * (best.value.second - v)) < 0.06
                        ) {
                            best.index
                        } else {
                            4 // drag whole box
                        }
                    },
                    onDragEnd = { activeCorner = -1 },
                    onDragCancel = { activeCorner = -1 },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val cw = viewport.contentWidthPx.coerceAtLeast(1f)
                        val ch = viewport.contentHeightPx.coerceAtLeast(1f)
                        val du = (dragAmount.x / cw).toDouble()
                        val dv = (dragAmount.y / ch).toDouble()
                        val nb = currentBox.normalized()
                        val updated = when (activeCorner) {
                            0 -> nb.copy(
                                left = (nb.left + du).coerceIn(0.04, nb.right - 0.10),
                                top = (nb.top + dv).coerceIn(0.04, nb.bottom - 0.10),
                            )
                            1 -> nb.copy(
                                right = (nb.right + du).coerceIn(nb.left + 0.10, 0.96),
                                top = (nb.top + dv).coerceIn(0.04, nb.bottom - 0.10),
                            )
                            2 -> nb.copy(
                                left = (nb.left + du).coerceIn(0.04, nb.right - 0.10),
                                bottom = (nb.bottom + dv).coerceIn(nb.top + 0.10, 0.96),
                            )
                            3 -> nb.copy(
                                right = (nb.right + du).coerceIn(nb.left + 0.10, 0.96),
                                bottom = (nb.bottom + dv).coerceIn(nb.top + 0.10, 0.96),
                            )
                            4 -> {
                                val bw = nb.right - nb.left
                                val bh = nb.bottom - nb.top
                                val nl = (nb.left + du).coerceIn(0.04, 0.96 - bw)
                                val nt = (nb.top + dv).coerceIn(0.04, 0.96 - bh)
                                NormalizedBox(nl, nt, nl + bw, nt + bh)
                            }
                            else -> nb
                        }
                        currentOnChange(updated)
                    },
                )
            },
    ) {
        val left = viewport.contentLeftPx
        val top = viewport.contentTopPx
        val cw = viewport.contentWidthPx.coerceAtLeast(1f)
        val ch = viewport.contentHeightPx.coerceAtLeast(1f)
        val nb = box.normalized()
        val x0 = left + (nb.left * cw).toFloat()
        val y0 = top + (nb.top * ch).toFloat()
        val x1 = left + (nb.right * cw).toFloat()
        val y1 = top + (nb.bottom * ch).toFloat()

        // Safe central low-distortion guide (75% central box)
        drawRect(
            color = Color.White.copy(alpha = 0.16f),
            topLeft = Offset(left + cw * 0.125f, top + ch * 0.125f),
            size = Size(cw * 0.75f, ch * 0.75f),
            style = Stroke(width = 1.2f),
        )
        drawRect(
            color = SkyWarm.copy(alpha = 0.14f),
            topLeft = Offset(x0, y0),
            size = Size((x1 - x0).coerceAtLeast(4f), (y1 - y0).coerceAtLeast(4f)),
        )
        drawRect(
            color = SkyWarm,
            topLeft = Offset(x0, y0),
            size = Size((x1 - x0).coerceAtLeast(4f), (y1 - y0).coerceAtLeast(4f)),
            style = Stroke(width = 3.5f),
        )
        for ((hx, hy) in listOf(x0 to y0, x1 to y0, x0 to y1, x1 to y1)) {
            drawCircle(color = Color.White, radius = 11f, center = Offset(hx, hy))
            drawCircle(color = SkyWarm, radius = 7f, center = Offset(hx, hy))
        }
    }
}

@Composable
fun ArSolarArcCanvas(
    trueAzDeg: Double,
    elDeg: Double,
    rollDeg: Double,
    viewport: PreviewViewportProjection,
    latDeg: Double,
    lonDeg: Double,
    tzOffsetMinutes: Int,
) {
    val textPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 24f
            textAlign = Paint.Align.LEFT
            isFakeBoldText = true
            setShadowLayer(4f, 0f, 1f, android.graphics.Color.BLACK)
        }
    }
    Canvas(modifier = Modifier.fillMaxSize()) {
        val left = viewport.contentLeftPx
        val top = viewport.contentTopPx
        val w = viewport.contentWidthPx.toInt().coerceAtLeast(1)
        val h = viewport.contentHeightPx.toInt().coerceAtLeast(1)
        val view = buildArCameraView(
            trueAzDeg = trueAzDeg,
            elDeg = elDeg,
            rollDeg = rollDeg,
            hfovDeg = viewport.displayHfovDeg,
            vfovDeg = viewport.displayVfovDeg,
            widthPx = w,
            heightPx = h,
        )
        val arcs = projectArSunArcs(
            latDeg = latDeg,
            lonDeg = lonDeg,
            tzOffsetMinutes = tzOffsetMinutes,
            year = 2026,
            view = view,
        )
        clipRect(
            left = left,
            top = top,
            right = left + viewport.contentWidthPx,
            bottom = top + viewport.contentHeightPx,
        ) {
            arcs.forEach { arc ->
                val color = Color(arc.colorArgb)
                if (arc.points.size >= 2) {
                    val path = Path()
                    path.moveTo(left + arc.points[0].x, top + arc.points[0].y)
                    for (i in 1 until arc.points.size) {
                        val prev = arc.points[i - 1]
                        val curr = arc.points[i]
                        val dx = curr.x - prev.x
                        val dy = curr.y - prev.y
                        if (dx * dx + dy * dy < (w * 0.45f) * (w * 0.45f)) {
                            path.lineTo(left + curr.x, top + curr.y)
                        } else {
                            path.moveTo(left + curr.x, top + curr.y)
                        }
                    }
                    drawPath(
                        path = path,
                        color = color.copy(alpha = 0.85f),
                        style = Stroke(width = 4f, cap = StrokeCap.Round),
                    )
                }
                arc.hourMarkers.forEach { mk ->
                    val mx = left + mk.x
                    val my = top + mk.y
                    drawCircle(color = Color.White, radius = 7f, center = Offset(mx, my))
                    drawCircle(color = color, radius = 5f, center = Offset(mx, my))
                    textPaint.color = arc.colorArgb.toInt()
                    val hr = mk.minuteOfDay / 60
                    val tag = if (arc.label == "冬至" || hr == 12) "${arc.label.take(1)}$hr" else "$hr"
                    drawContext.canvas.nativeCanvas.drawText(tag, mx + 10f, my - 6f, textPaint)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlazingGuideDialog(
    currentType: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val cards = listOf(
        Triple(GLAZING_SINGLE_CLEAR, "○ ○（2 个同色倒影）", "老小区常见单层玻璃 · 正射透光约 89%"),
        Triple(GLAZING_DOUBLE_CLEAR, "○○  ○○（4 个同色倒影）", "常见双层中空 · 中间宽黑隙 · 透光约 80%"),
        Triple(GLAZING_DOUBLE_LOWE, "○○  ●○（第2/3个偏绿/紫/粉）", "双层 Low-E 镀膜 · 隔热且光线柔和 · 透光约 68%"),
        Triple(GLAZING_TRIPLE_LOWE, "○○  ○○  ○○（6 个三对倒影）", "三玻两腔保温窗 · 两道黑隙 · 透光约 61%"),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("2 秒看重影辨玻璃") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "1. 把指尖、室内吸顶灯或另一部手机光点贴近玻璃，斜 45° 数倒影光斑；\n2. 若第 2 或第 3 个光斑明显偏绿/紫/粉，说明内腔有 Low-E 镀膜。",
                    style = MaterialTheme.typography.bodySmall,
                )
                cards.forEach { (type, pattern, desc) ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (currentType == type) SkyCardElevated else SkyCard,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(type) },
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                "${glazingLabel(type)}  $pattern",
                                style = MaterialTheme.typography.labelLarge,
                                color = SkyWarm,
                            )
                            Text(desc, style = MaterialTheme.typography.bodySmall, color = SkyMuted)
                        }
                    }
                }
                Text(
                    "注：夹胶玻璃两片之间折射率接近，倒影接近 2 个宽距光斑，可视作普通白玻。此项仅用于估光强，不改变几何照射时长。",
                    style = MaterialTheme.typography.bodySmall,
                    color = SkyMuted,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = { onSelect(GLAZING_NONE) }) {
                Text("不折算(纯几何)")
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@Composable
fun CalibrationGuideDialog(
    headingSource: String,
    fieldUt: Double,
    magAccuracy: Int,
    declinationDeg: Double,
    manualBiasDeg: Double,
    onResetBias: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sourceLabel = when (headingSource) {
        "rotvec" -> "系统 9 轴融合（推荐）"
        "accel+mag" -> "加速度+磁力计（硬件兜底）"
        else -> "仅陀螺相对方向（缺绝对磁北）"
    }
    val accLabel = when (magAccuracy) {
        3 -> "高 (3)"
        2 -> "中 (2)"
        1 -> "低 (1)"
        else -> "不可靠 (0)"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("方向传感状态与校准指南") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("当前传感通路：$sourceLabel", style = MaterialTheme.typography.bodySmall)
                Text(
                    "磁场强度：${String.format(Locale.US, "%.1f", fieldUt)} µT（正常 25–65 µT） · 精度：$accLabel",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "本地磁偏角：${String.format(Locale.US, "%+.1f", declinationDeg)}° · 手动微调：${String.format(Locale.US, "%+.1f", manualBiasDeg)}°",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "校准技巧：\n1. 握紧手机在空中画「∞」字 3 次，等待精度回到「中/高」；\n2. 窗边金属/钢筋若导致数字乱跳，先退后 1 米对准窗外点「锁定窗向」，再贴到玻璃上测；\n3. 也可直接在顶部横向刻度带左右滑动，手动对齐真实朝向。",
                    style = MaterialTheme.typography.bodySmall,
                    color = SkyMuted,
                )
                if (abs(manualBiasDeg) >= 0.5) {
                    FilterChip(
                        selected = false,
                        onClick = onResetBias,
                        label = { Text("清除手动微调偏置 (${manualBiasDeg.roundToInt()}°)") },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("知道了", color = SkyWarm) }
        },
    )
}
