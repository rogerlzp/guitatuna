package com.guitatuna.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitatuna.app.core.AutoTempoState
import com.guitatuna.app.core.HighwayHitState
import com.guitatuna.app.core.HighwayNoteBlock
import com.guitatuna.app.R
import com.guitatuna.app.core.NoteHighwayEngine
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * 第 3 牌 · Yousician 风格横版动态滚动节奏轨道 (Note Highway)
 * 音符/和弦块从右向左精准滑过判定线，配合实时命中色块与 Auto-Tempo 提示条。
 */
@Composable
fun NoteHighwayView(
    blocks: List<HighwayNoteBlock>,
    currentBeat: Double,
    modifier: Modifier = Modifier,
    hitStates: Map<Int, HighwayHitState> = emptyMap(),
    lookaheadBeats: Double = 4.0,
    trackHeight: Dp = 66.dp,
    beatsPerBar: Int = 4,
    autoTempoState: AutoTempoState? = null,
    onToggleAutoTempo: (() -> Unit)? = null,
    compact: Boolean = false
) {
    val outerCorner = if (compact) 7.dp else 10.dp
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(outerCorner))
            .background(Color(0xFF0A111D))
            .border(1.dp, Color(0xFF1F2D45), RoundedCornerShape(outerCorner))
            .padding(horizontal = if (compact) 4.dp else 8.dp, vertical = if (compact) 2.dp else 5.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)
    ) {
        if (autoTempoState != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val safeBpb = beatsPerBar.coerceAtLeast(1).toDouble()
                Text(
                    text = stringResource(R.string.highway_title),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF93C5FD)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (autoTempoState.lastAdjustmentMessage.isNotBlank()) {
                        Text(
                            text = autoTempoState.lastAdjustmentMessage,
                            fontSize = 9.sp,
                            color = Color(0xFFFDE68A),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (onToggleAutoTempo != null) {
                        Text(
                            text = if (autoTempoState.enabled) {
                                stringResource(
                                    R.string.highway_auto_tempo_on,
                                    (autoTempoState.currentSpeed * 100).roundToInt()
                                )
                            } else {
                                stringResource(R.string.highway_auto_tempo_off)
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (autoTempoState.enabled) Color(0xFF042F2E) else Color(0xFF94A3B8),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (autoTempoState.enabled) Color(0xFF10B981) else Color(0xFF172236))
                                .clickable(onClick = onToggleAutoTempo)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(if (compact) 6.dp else 8.dp))
                .background(Color(0xFF070B13))
        ) {
            val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val hitLineFraction = 0.22f
            val hitLineX = widthPx * hitLineFraction

            val visibleBlocks = blocks.filter {
                val endBeat = it.startBeat + it.durationBeats
                endBeat >= currentBeat - 1.2 && it.startBeat <= currentBeat + lookaheadBeats + 0.5
            }

            Canvas(modifier = Modifier.fillMaxSize()) {
                // 轨道背景渐层
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color(0xFF0D1B2A), Color(0xFF09101C), Color(0xFF060A12))
                    ),
                    size = Size(size.width, size.height)
                )

                // 未来拍网格线
                val firstBeatLine = floor(currentBeat).toInt()
                val lastBeatLine = ceil(currentBeat + lookaheadBeats).toInt()
                for (b in firstBeatLine..lastBeatLine) {
                    val bx = NoteHighwayEngine.computeBlockScreenX(
                        blockBeat = b.toDouble(),
                        currentBeat = currentBeat,
                        lookaheadBeats = lookaheadBeats,
                        hitLineX = hitLineX,
                        widthPx = size.width
                    )
                    if (bx in 0f..size.width) {
                        val isBarLine = (b % 4) == 0
                        drawLine(
                            color = if (isBarLine) Color(0x5593C5FD) else Color(0x2264748B),
                            start = Offset(bx, 0f),
                            end = Offset(bx, size.height),
                            strokeWidth = if (isBarLine) 2.2f else 1.2f
                        )
                    }
                }

                // 绘制滚动音符/和弦块
                for (blk in visibleBlocks) {
                    val xStart = NoteHighwayEngine.computeBlockScreenX(
                        blockBeat = blk.startBeat,
                        currentBeat = currentBeat,
                        lookaheadBeats = lookaheadBeats,
                        hitLineX = hitLineX,
                        widthPx = size.width
                    )
                    val xEnd = NoteHighwayEngine.computeBlockScreenX(
                        blockBeat = blk.startBeat + blk.durationBeats,
                        currentBeat = currentBeat,
                        lookaheadBeats = lookaheadBeats,
                        hitLineX = hitLineX,
                        widthPx = size.width
                    )
                    val rawW = (xEnd - xStart - 6f).coerceAtLeast(38f)
                    val blockState = hitStates[blk.id] ?: when {
                        currentBeat in blk.startBeat..(blk.startBeat + blk.durationBeats) -> HighwayHitState.ACTIVE
                        else -> HighwayHitState.UPCOMING
                    }
                    val fillCol = when (blockState) {
                        HighwayHitState.HIT_PERFECT -> Color(0xFF10B981)
                        HighwayHitState.HIT_EARLY, HighwayHitState.HIT_LATE -> Color(0xFF38BDF8)
                        HighwayHitState.MISSED -> Color(0xFFF43F5E)
                        HighwayHitState.ACTIVE -> Color(0xFFF59E0B)
                        HighwayHitState.UPCOMING -> Color(0xFF1E3A5F)
                    }
                    val padY = if (compact) 3f else 8f
                    val boxH = (size.height - padY * 2f).coerceAtLeast(14f)
                    val blockCorner = if (compact) 7f else 12f
                    drawRoundRect(
                        color = fillCol.copy(alpha = if (blockState == HighwayHitState.UPCOMING) 0.85f else 0.96f),
                        topLeft = Offset(xStart, padY),
                        size = Size(rawW, boxH),
                        cornerRadius = CornerRadius(blockCorner, blockCorner)
                    )
                }

                // 左侧发光判定线 (Hit Line)
                drawLine(
                    color = Color(0x5534D399),
                    start = Offset(hitLineX, 0f),
                    end = Offset(hitLineX, size.height),
                    strokeWidth = 10f
                )
                drawLine(
                    color = Color(0xFF34D399),
                    start = Offset(hitLineX, 0f),
                    end = Offset(hitLineX, size.height),
                    strokeWidth = 3f
                )
            }

            // 叠加块内和弦与动作文本标签
            val density = androidx.compose.ui.platform.LocalDensity.current
            visibleBlocks.forEach { blk ->
                val xStart = NoteHighwayEngine.computeBlockScreenX(
                    blockBeat = blk.startBeat,
                    currentBeat = currentBeat,
                    lookaheadBeats = lookaheadBeats,
                    hitLineX = hitLineX,
                    widthPx = widthPx
                )
                val xEnd = NoteHighwayEngine.computeBlockScreenX(
                    blockBeat = blk.startBeat + blk.durationBeats,
                    currentBeat = currentBeat,
                    lookaheadBeats = lookaheadBeats,
                    hitLineX = hitLineX,
                    widthPx = widthPx
                )
                val blockWPx = (xEnd - xStart - 6f).coerceAtLeast(38f)
                val blockWDp = with(density) { blockWPx.toDp() }
                val blockState = hitStates[blk.id] ?: if (currentBeat in blk.startBeat..(blk.startBeat + blk.durationBeats)) {
                    HighwayHitState.ACTIVE
                } else {
                    HighwayHitState.UPCOMING
                }
                val textColor = if (blockState == HighwayHitState.ACTIVE || blockState == HighwayHitState.HIT_PERFECT) {
                    Color(0xFF042F2E)
                } else {
                    Color.White
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset { IntOffset(xStart.roundToInt(), 0) }
                        .width(blockWDp)
                        .height(trackHeight)
                        .padding(horizontal = 3.dp)
                ) {
                    if (compact) {
                        val inlineText = if (blk.label != blk.chordSymbol) {
                            "${blk.chordSymbol} ${blk.label}"
                        } else {
                            blk.chordSymbol
                        }
                        Text(
                            text = inlineText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = textColor,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = blk.chordSymbol,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                color = textColor,
                                maxLines = 1
                            )
                            if (blk.label != blk.chordSymbol) {
                                Text(
                                    text = blk.label,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = textColor.copy(alpha = 0.88f),
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // 判定线顶部标签（紧凑模式隐藏以节省高度）
            if (!compact) {
                Text(
                    text = stringResource(R.string.highway_hit_line),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF34D399),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = with(androidx.compose.ui.platform.LocalDensity.current) { (hitLineX - 18f).coerceAtLeast(2f).toDp() }, top = 1.dp)
                )
            }
        }
    }
}
