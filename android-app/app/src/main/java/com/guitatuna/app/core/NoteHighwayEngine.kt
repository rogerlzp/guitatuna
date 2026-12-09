package com.guitatuna.app.core

import com.guitatuna.app.data.SongItem
import kotlin.math.roundToInt

enum class HighwayHitState {
    UPCOMING,
    ACTIVE,
    HIT_PERFECT,
    HIT_EARLY,
    HIT_LATE,
    MISSED
}

data class HighwayNoteBlock(
    val id: Int,
    val startBeat: Double,
    val durationBeats: Double,
    val chordSymbol: String,
    val label: String,
    val action: StrokeAction,
    val targetStringNum: Int,
    val barIndex: Int
)

data class AutoTempoState(
    val enabled: Boolean = false,
    val currentSpeed: Double = 0.70,
    val cleanLoopsStreak: Int = 0,
    val lastAdjustmentMessage: String = ""
)

/**
 * 第 3 牌 · Yousician 风格动态滚动节奏轨道 (Note Highway) + 真实播放相位偏移 + Auto-Tempo 引擎
 */
object NoteHighwayEngine {

    /**
     * 计算当前麦克风判定时刻相对于真实播放拍点锚定 (anchorBeatMs) 的带符号时间偏差 (ms)，
     * 区间严格落在 -beatMs/2 .. +beatMs/2：负值表示略抢拍 (EARLY)，正值表示略拖拍 (LATE)。
     */
    fun computeBeatPhaseOffsetMs(nowMs: Long, anchorBeatMs: Long, beatMs: Int): Int {
        val safeBeat = beatMs.coerceAtLeast(100)
        if (anchorBeatMs <= 0L) return 0
        val delta = ((nowMs - anchorBeatMs) % safeBeat.toLong() + safeBeat.toLong()) % safeBeat.toLong()
        val signed = if (delta > safeBeat / 2L) delta - safeBeat.toLong() else delta
        return signed.toInt()
    }

    /**
     * 将 SongItem 的 startBar..endBar 段落构建为按拍号连续排列的滚动轨道方块序列
     */
    fun buildSongHighway(
        song: SongItem,
        startBar: Int,
        endBar: Int,
        transpose: Int = 0,
        simplify: Boolean = false
    ): List<HighwayNoteBlock> {
        if (!ScoreTrustPolicy.canRunNoteHighwayOrFollow(song)) {
            return emptyList()
        }
        val beatsPerBar = song.beatsPerBar.coerceIn(2, 8).toDouble()
        val loBar = startBar.coerceAtLeast(1)
        val hiBar = endBar.coerceAtLeast(loBar)
        val out = ArrayList<HighwayNoteBlock>()
        var blockId = 0

        if (song.tabMeasures.isNotEmpty()) {
            for (barNum in loBar..hiBar) {
                val measure = song.tabMeasures.getOrNull(barNum - 1) ?: continue
                val chordEvents = measure.events.filter { !it.chord.isNullOrBlank() }
                if (chordEvents.isNotEmpty()) {
                    for (idx in chordEvents.indices) {
                        val ev = chordEvents[idx]
                        val rawCh = ev.chord!!
                        val adaptedCh = adaptChordForDisplay(rawCh, transpose, simplify)
                        val beatInBar = (ev.beat - 1.0).coerceIn(0.0, beatsPerBar - 0.25)
                        val nextBeat = chordEvents.getOrNull(idx + 1)?.let { (it.beat - 1.0).coerceAtLeast(beatInBar + 0.5) }
                            ?: beatsPerBar
                        val absBeat = (barNum - 1) * beatsPerBar + beatInBar
                        val action = if (ev.stroke == "↑") StrokeAction.STRUM_UP else StrokeAction.STRUM_DOWN
                        out.add(
                            HighwayNoteBlock(
                                id = blockId++,
                                startBeat = absBeat,
                                durationBeats = (nextBeat - beatInBar).coerceIn(0.5, beatsPerBar),
                                chordSymbol = adaptedCh,
                                label = if (ev.stroke.isNotBlank()) "${ev.stroke} $adaptedCh" else adaptedCh,
                                action = action,
                                targetStringNum = ev.notes.firstOrNull()?.stringNum ?: 5,
                                barIndex = barNum - 1
                            )
                        )
                    }
                }
            }
        }

        if (out.isEmpty()) {
            val pool = if (simplify && song.simplifiedChords.isNotEmpty()) song.simplifiedChords else song.chords
            if (pool.isEmpty()) return emptyList()
            for (barNum in loBar..hiBar) {
                val rawCh = pool[(barNum - 1) % pool.size]
                val adaptedCh = adaptChordForDisplay(rawCh, transpose, simplify)
                out.add(
                    HighwayNoteBlock(
                        id = blockId++,
                        startBeat = (barNum - 1) * beatsPerBar,
                        durationBeats = beatsPerBar,
                        chordSymbol = adaptedCh,
                        label = "↓ $adaptedCh",
                        action = StrokeAction.STRUM_DOWN,
                        targetStringNum = 5,
                        barIndex = barNum - 1
                    )
                )
            }
        }
        return out
    }

    /**
     * 将阶段 3 全屏虚拟吉他的 PlayAlongStep 序列转为轨道方块序列
     */
    fun buildPlayAlongHighway(steps: List<PlayAlongStep>, pattern: PlayAlongPattern): List<HighwayNoteBlock> {
        if (steps.isEmpty()) return emptyList()
        val beatsPerStep = pattern.beatsPerBar.toDouble() / pattern.stepsPerBar.coerceAtLeast(1)
        val out = ArrayList<HighwayNoteBlock>(steps.size)
        for ((idx, step) in steps.withIndex()) {
            if (step.action == StrokeAction.REST) continue
            out.add(
                HighwayNoteBlock(
                    id = idx,
                    startBeat = idx * beatsPerStep,
                    durationBeats = beatsPerStep,
                    chordSymbol = step.chordSymbol,
                    label = step.label,
                    action = step.action,
                    targetStringNum = step.targetStringNum,
                    barIndex = step.barIndex
                )
            )
        }
        return out
    }

    /**
     * 将乐拍时间投影到轨道画布横坐标：当 blockBeat == currentBeat 时精确落在 hitLineX
     */
    fun computeBlockScreenX(
        blockBeat: Double,
        currentBeat: Double,
        lookaheadBeats: Double,
        hitLineX: Float,
        widthPx: Float
    ): Float {
        val safeLook = lookaheadBeats.coerceAtLeast(1.0)
        val span = (widthPx - hitLineX).coerceAtLeast(1f)
        return hitLineX + (((blockBeat - currentBeat) / safeLook) * span).toFloat()
    }

    /**
     * Auto-Tempo 难段自动阶梯提速器：
     * - 循环命中率 >= 85%：自动 +0.15 倍速（70% -> 85% -> 100%）
     * - 循环命中率 < 60%：自动 -0.10 降速巩固（下限 60%）
     */
    fun evaluateLoopForAutoTempo(state: AutoTempoState, loopAccuracy: Double): AutoTempoState {
        if (!state.enabled) return state
        return when {
            loopAccuracy >= 0.85 -> {
                val nextSpd = ((state.currentSpeed + 0.15) * 100.0).roundToInt() / 100.0
                val clamped = nextSpd.coerceAtMost(1.00)
                val msg = if (clamped > state.currentSpeed + 0.01) {
                    "🚀 本轮 ${(loopAccuracy * 100).roundToInt()}%，Auto-Tempo 自动提速至 ${(clamped * 100).roundToInt()}%"
                } else {
                    "🏆 已稳居 100% 原速达标！"
                }
                state.copy(
                    currentSpeed = clamped,
                    cleanLoopsStreak = state.cleanLoopsStreak + 1,
                    lastAdjustmentMessage = msg
                )
            }
            loopAccuracy < 0.60 -> {
                val nextSpd = ((state.currentSpeed - 0.10) * 100.0).roundToInt() / 100.0
                val clamped = nextSpd.coerceAtLeast(0.60)
                state.copy(
                    currentSpeed = clamped,
                    cleanLoopsStreak = 0,
                    lastAdjustmentMessage = "🐢 本轮 ${(loopAccuracy * 100).roundToInt()}%，Auto-Tempo 自动回落至 ${(clamped * 100).roundToInt()}% 巩固"
                )
            }
            else -> {
                state.copy(
                    lastAdjustmentMessage = "稳住当前 ${(state.currentSpeed * 100).roundToInt()}% 节奏（达 85% 自动提速）"
                )
            }
        }
    }

    private fun adaptChordForDisplay(rawChord: String, transpose: Int, simplify: Boolean): String {
        if (!simplify && transpose == 0) return rawChord
        return ScoreTheoryEngine.transformChord(rawChord, transpose, simplify, false, "C")
    }
}
