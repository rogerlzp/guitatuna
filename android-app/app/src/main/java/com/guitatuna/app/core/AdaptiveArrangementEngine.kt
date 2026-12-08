package com.guitatuna.app.core

enum class SongPlayLevel(
    val levelIndex: Int,
    val shortLabel: String,
    val descZh: String
) {
    L1_ROOT_PULSE(1, "Lv.1 根音单拍", "只弹和弦根音单拍，先跟上节拍换弦"),
    L2_SIMPLE_OPEN_CHORD(2, "Lv.2 新手简按", "大横按自动降为开放按法（如 F→Fmaj7、Bm→Bm7）"),
    L3_STANDARD_RHYTHM(3, "Lv.3 标准伴奏", "标准四分/八分拍型，保留常用连接和弦"),
    L4_ORIGINAL_GROOVE(4, "Lv.4 原版律动", "原曲完整指法、切音与律动编配")
}

data class AdaptedChordEvent(
    val bar: Int,
    val originalChord: String,
    val displayChord: String,
    val rootBassNote: String,
    val pluckStyleHint: String
)

data class BottleneckRecommendation(
    val transitionKey: String,
    val fromChord: String,
    val toChord: String,
    val missCount: Int,
    val loopStartBar: Int,
    val loopEndBar: Int,
    val recommendedSpeed: Double,
    val recommendedMode: String
)

object AdaptiveArrangementEngine {

    private val BARRE_TO_OPEN = mapOf(
        "F" to "Fmaj7",
        "Fm" to "Fmaj7",
        "Bm" to "Bm7",
        "B" to "B7",
        "F#m" to "F#m7",
        "C#m" to "C#m7",
        "Bb" to "Bbmaj7",
        "G#m" to "Emaj7",
        "Cm" to "Am7"
    )

    fun extractBassRoot(chord: String): String {
        val trimmed = chord.trim()
        if (trimmed.isEmpty()) return "C"
        val slashIdx = trimmed.indexOf('/')
        val basePart = if (slashIdx in 1 until trimmed.lastIndex) {
            trimmed.substring(slashIdx + 1).trim()
        } else {
            trimmed
        }
        if (basePart.isEmpty()) return "C"
        val first = basePart[0].uppercaseChar()
        val accidental = if (basePart.length >= 2 && (basePart[1] == '#' || basePart[1] == 'b')) {
            basePart[1].toString()
        } else {
            ""
        }
        return "$first$accidental"
    }

    fun simplifyChordForLevel(chord: String, level: SongPlayLevel): String {
        val clean = chord.trim()
        if (clean.isEmpty()) return clean
        return when (level) {
            SongPlayLevel.L1_ROOT_PULSE -> "${extractBassRoot(clean)} (根音)"
            SongPlayLevel.L2_SIMPLE_OPEN_CHORD -> {
                val baseNoSlash = clean.substringBefore('/').trim()
                BARRE_TO_OPEN[baseNoSlash] ?: baseNoSlash
                    .replace("sus4", "")
                    .replace("add9", "")
                    .replace("11", "7")
                    .replace("13", "7")
            }
            SongPlayLevel.L3_STANDARD_RHYTHM -> {
                clean
                    .replace("add9", "")
                    .replace("maj9", "maj7")
                    .replace("13", "7")
            }
            SongPlayLevel.L4_ORIGINAL_GROOVE -> clean
        }
    }

    fun adaptProgression(
        barsWithChords: List<Pair<Int, String>>,
        level: SongPlayLevel
    ): List<AdaptedChordEvent> {
        val styleHint = when (level) {
            SongPlayLevel.L1_ROOT_PULSE -> "每小节第 1 拍轻拨根音弦即可"
            SongPlayLevel.L2_SIMPLE_OPEN_CHORD -> "全下扫基础拍，跳过复杂封闭大横按"
            SongPlayLevel.L3_STANDARD_RHYTHM -> "下-下-上 均匀扫弦，关注第 1 拍重音"
            SongPlayLevel.L4_ORIGINAL_GROOVE -> "完整还原原版制音、切音与扫弦展开"
        }
        return barsWithChords.map { (bar, chord) ->
            AdaptedChordEvent(
                bar = bar,
                originalChord = chord,
                displayChord = simplifyChordForLevel(chord, level),
                rootBassNote = extractBassRoot(chord),
                pluckStyleHint = styleHint
            )
        }
    }
}

/**
 * 追踪和弦转换失误或明显卡顿（换弦耗时 > 1400ms），当同一转换卡点累计失败/卡顿 >= 2 次时，
 * 自动推荐 2 小节微循环 + Wait-Mode（伴奏等你）+ 0.75x 减速突破。
 */
class TransitionBottleneckTracker {

    private data class TransitionStats(
        val fromChord: String,
        val toChord: String,
        var missCount: Int,
        var lastBar: Int
    )

    private val statsByKey = LinkedHashMap<String, TransitionStats>()

    @Synchronized
    fun reset() {
        statsByKey.clear()
    }

    @Synchronized
    fun recordTransition(
        bar: Int,
        fromChord: String?,
        toChord: String,
        hit: Boolean,
        changeLatencyMs: Int = 0,
        totalBars: Int = 16
    ): BottleneckRecommendation? {
        val cleanTo = toChord.trim()
        if (cleanTo.isEmpty()) return null
        val cleanFrom = fromChord?.trim().takeUnless { it.isNullOrEmpty() } ?: cleanTo
        val key = "$cleanFrom->$cleanTo"

        val isStruggle = !hit || changeLatencyMs > 1400
        val entry = statsByKey.getOrPut(key) { TransitionStats(cleanFrom, cleanTo, 0, bar) }
        entry.lastBar = bar
        if (isStruggle) {
            entry.missCount += 1
        } else if (changeLatencyMs in 1..850 && entry.missCount > 0) {
            entry.missCount -= 1
        }

        if (entry.missCount >= 2) {
            return buildRecommendation(entry, totalBars)
        }
        return null
    }

    @Synchronized
    fun currentTopBottleneck(totalBars: Int = 16): BottleneckRecommendation? {
        val top = statsByKey.values.filter { it.missCount >= 2 }.maxByOrNull { it.missCount } ?: return null
        return buildRecommendation(top, totalBars)
    }

    private fun buildRecommendation(st: TransitionStats, totalBars: Int): BottleneckRecommendation {
        val safeTotal = totalBars.coerceAtLeast(1)
        val startBar = (st.lastBar - 1).coerceIn(1, safeTotal)
        val endBar = (startBar + 1).coerceAtMost(safeTotal)
        return BottleneckRecommendation(
            transitionKey = "${st.fromChord}->${st.toChord}",
            fromChord = st.fromChord,
            toChord = st.toChord,
            missCount = st.missCount,
            loopStartBar = startBar,
            loopEndBar = endBar,
            recommendedSpeed = 0.75,
            recommendedMode = "WAIT"
        )
    }
}
