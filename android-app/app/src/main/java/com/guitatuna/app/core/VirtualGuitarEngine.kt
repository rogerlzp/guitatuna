package com.guitatuna.app.core

import com.guitatuna.app.data.ChordVoicing
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.data.TuningPreset
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 拟真吉他演奏台与乐器音色预设（阶段 1/2/3 共用纯 Kotlin 内核）
 */
enum class InstrumentPreset(
    val id: String,
    val labelZh: String,
    val icon: String,
    val instrumentKey: String,
    val defaultTuningId: String,
    val timbreMode: Int,
    val isBass: Boolean,
    val stringCount: Int
) {
    STEEL_GUITAR("steel_guitar", "民谣钢弦", "🎸", "guitar", "guitar_standard", 2, false, 6),
    NYLON_GUITAR("nylon_guitar", "古典尼龙", "🌿", "guitar", "guitar_standard", 1, false, 6),
    ELECTRIC_CLEAN("electric_clean", "电琴清音", "⚡", "guitar", "guitar_standard", 3, false, 6),
    ELECTRIC_DRIVE("electric_drive", "电琴过载", "🔥", "guitar", "guitar_standard", 4, false, 6),
    UKULELE("ukulele", "尤克里里", "🏝️", "ukulele", "ukulele_standard", 1, false, 4),
    BASS("bass", "四弦贝斯", "🔊", "bass", "bass_standard_4", 0, true, 4);

    companion object {
        fun byId(id: String): InstrumentPreset =
            entries.firstOrNull { it.id == id } ?: STEEL_GUITAR

        fun fromTuning(tuning: TuningPreset?, currentTimbreMode: Int = 2): InstrumentPreset {
            return when (tuning?.instrument) {
                "ukulele" -> UKULELE
                "bass" -> BASS
                else -> when (currentTimbreMode) {
                    1 -> NYLON_GUITAR
                    3 -> ELECTRIC_CLEAN
                    4 -> ELECTRIC_DRIVE
                    else -> STEEL_GUITAR
                }
            }
        }
    }
}

enum class StrokeAction {
    PLUCK,
    STRUM_DOWN,
    STRUM_UP,
    REST
}

enum class PlayAlongMode(val labelZh: String) {
    WAIT_STEP("等你连拨"),
    TEMPO_FLOW("节拍跟弹")
}

enum class PlayAlongHitGrade {
    PERFECT,
    GOOD,
    MISS
}

data class PatternStepSpec(
    val action: StrokeAction,
    /** 0 = 动态取当前和弦最低有效根音弦；1..6 = 对应物理弦号 */
    val stringSlot: Int,
    val label: String
)

data class PlayAlongPattern(
    val id: String,
    val nameZh: String,
    val beatsPerBar: Int,
    val stepsPerBar: Int,
    val description: String,
    val stepSpecs: List<PatternStepSpec>
)

data class PlayAlongStep(
    val globalIndex: Int,
    val barIndex: Int,
    val stepInBar: Int,
    val chordSymbol: String,
    val nextBarChord: String,
    val action: StrokeAction,
    val targetStringNum: Int,
    val label: String,
    val chordFretsLowToHigh: List<Int>
)

data class PlayAlongSessionStats(
    val currentStepIndex: Int = 0,
    val totalAttempts: Int = 0,
    val totalHits: Int = 0,
    val combo: Int = 0,
    val bestCombo: Int = 0,
    val completedLoops: Int = 0
) {
    val hitRatePercent: Int
        get() = if (totalAttempts <= 0) 100 else ((totalHits.toDouble() / totalAttempts) * 100.0).roundToInt().coerceIn(0, 100)
}

object VirtualGuitarEngine {

    private val NOTE_NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    private val FALLBACK_GUITAR_CHORDS: Map<String, List<Int>> = mapOf(
        "C" to listOf(-1, 3, 2, 0, 1, 0),
        "Dm" to listOf(-1, -1, 0, 2, 3, 1),
        "Em" to listOf(0, 2, 2, 0, 0, 0),
        "Em7" to listOf(0, 2, 2, 0, 3, 0),
        "F" to listOf(1, 3, 3, 2, 1, 1),
        "Fmaj7" to listOf(-1, -1, 3, 2, 1, 0),
        "G" to listOf(3, 2, 0, 0, 0, 3),
        "G7" to listOf(3, 2, 0, 0, 0, 1),
        "Am" to listOf(-1, 0, 2, 2, 1, 0),
        "A" to listOf(-1, 0, 2, 2, 2, 0),
        "A7" to listOf(-1, 0, 2, 0, 2, 0),
        "D" to listOf(-1, -1, 0, 2, 3, 2),
        "D7" to listOf(-1, -1, 0, 2, 1, 2),
        "E" to listOf(0, 2, 2, 1, 0, 0),
        "E7" to listOf(0, 2, 0, 1, 0, 0),
        "Bm" to listOf(-1, 2, 4, 4, 3, 2),
        "Bm7" to listOf(-1, 2, 0, 2, 0, 2),
        "B7" to listOf(-1, 2, 1, 2, 0, 2),
        "Cadd9" to listOf(-1, 3, 2, 0, 3, 0),
        "F#m" to listOf(2, 4, 4, 2, 2, 2),
        "C#m" to listOf(-1, 4, 6, 6, 5, 4)
    )

    private val FALLBACK_UKULELE_CHORDS: Map<String, List<Int>> = mapOf(
        "C" to listOf(0, 0, 0, 3),
        "Dm" to listOf(2, 2, 1, 0),
        "Em" to listOf(0, 4, 3, 2),
        "Em7" to listOf(0, 2, 0, 2),
        "F" to listOf(2, 0, 1, 0),
        "Fmaj7" to listOf(2, 4, 1, 3),
        "G" to listOf(0, 2, 3, 2),
        "G7" to listOf(0, 2, 1, 2),
        "Am" to listOf(2, 0, 0, 0),
        "A" to listOf(2, 1, 0, 0),
        "A7" to listOf(0, 1, 0, 0),
        "D" to listOf(2, 2, 2, 0),
        "D7" to listOf(2, 2, 2, 3),
        "E" to listOf(1, 4, 0, 2),
        "E7" to listOf(1, 2, 0, 2),
        "Bm" to listOf(4, 2, 2, 2),
        "Bm7" to listOf(2, 2, 2, 2),
        "Cadd9" to listOf(0, 2, 0, 3)
    )

    private val BASS_ROOT_FRETS: Map<String, List<Int>> = mapOf(
        "E" to listOf(0, -1, -1, -1),
        "Em" to listOf(0, -1, -1, -1),
        "Em7" to listOf(0, -1, -1, -1),
        "E7" to listOf(0, -1, -1, -1),
        "F" to listOf(1, -1, -1, -1),
        "Fmaj7" to listOf(1, -1, -1, -1),
        "F#m" to listOf(2, -1, -1, -1),
        "G" to listOf(3, -1, -1, -1),
        "G7" to listOf(3, -1, -1, -1),
        "A" to listOf(-1, 0, -1, -1),
        "A7" to listOf(-1, 0, -1, -1),
        "Am" to listOf(-1, 0, -1, -1),
        "Bm" to listOf(-1, 2, -1, -1),
        "Bm7" to listOf(-1, 2, -1, -1),
        "B7" to listOf(-1, 2, -1, -1),
        "C" to listOf(-1, 3, -1, -1),
        "Cadd9" to listOf(-1, 3, -1, -1),
        "C#m" to listOf(-1, 4, -1, -1),
        "D" to listOf(-1, -1, 0, -1),
        "D7" to listOf(-1, -1, 0, -1),
        "Dm" to listOf(-1, -1, 0, -1)
    )

    val ALL_PATTERNS: List<PlayAlongPattern> = listOf(
        PlayAlongPattern(
            id = "arp_53231323",
            nameZh = "民谣分解 53231323",
            beatsPerBar = 4,
            stepsPerBar = 8,
            description = "最经典八分音符分解：根音 → 3弦 → 2弦 → 3弦 → 1弦 → 3弦 → 2弦 → 3弦",
            stepSpecs = listOf(
                PatternStepSpec(StrokeAction.PLUCK, 0, "根音"),
                PatternStepSpec(StrokeAction.PLUCK, 3, "3弦"),
                PatternStepSpec(StrokeAction.PLUCK, 2, "2弦"),
                PatternStepSpec(StrokeAction.PLUCK, 3, "3弦"),
                PatternStepSpec(StrokeAction.PLUCK, 1, "1弦"),
                PatternStepSpec(StrokeAction.PLUCK, 3, "3弦"),
                PatternStepSpec(StrokeAction.PLUCK, 2, "2弦"),
                PatternStepSpec(StrokeAction.PLUCK, 3, "3弦")
            )
        ),
        PlayAlongPattern(
            id = "strum_pop_44",
            nameZh = "流行扫弦 ↓·↓↑·↑↓↑",
            beatsPerBar = 4,
            stepsPerBar = 8,
            description = "4/4 流行弹唱万能切分扫弦律动",
            stepSpecs = listOf(
                PatternStepSpec(StrokeAction.STRUM_DOWN, 0, "↓ 下扫"),
                PatternStepSpec(StrokeAction.REST, 0, "·"),
                PatternStepSpec(StrokeAction.STRUM_DOWN, 0, "↓ 下扫"),
                PatternStepSpec(StrokeAction.STRUM_UP, 0, "↑ 上挑"),
                PatternStepSpec(StrokeAction.REST, 0, "·"),
                PatternStepSpec(StrokeAction.STRUM_UP, 0, "↑ 上挑"),
                PatternStepSpec(StrokeAction.STRUM_DOWN, 0, "↓ 下扫"),
                PatternStepSpec(StrokeAction.STRUM_UP, 0, "↑ 上挑")
            )
        ),
        PlayAlongPattern(
            id = "strum_folk_44",
            nameZh = "民谣稳扫 ↓·↓·↓↑↓↑",
            beatsPerBar = 4,
            stepsPerBar = 8,
            description = "稳重开阔的民谣抒情扫弦节奏型",
            stepSpecs = listOf(
                PatternStepSpec(StrokeAction.STRUM_DOWN, 0, "↓ 下扫"),
                PatternStepSpec(StrokeAction.REST, 0, "·"),
                PatternStepSpec(StrokeAction.STRUM_DOWN, 0, "↓ 下扫"),
                PatternStepSpec(StrokeAction.REST, 0, "·"),
                PatternStepSpec(StrokeAction.STRUM_DOWN, 0, "↓ 下扫"),
                PatternStepSpec(StrokeAction.STRUM_UP, 0, "↑ 上挑"),
                PatternStepSpec(StrokeAction.STRUM_DOWN, 0, "↓ 下扫"),
                PatternStepSpec(StrokeAction.STRUM_UP, 0, "↑ 上挑")
            )
        ),
        PlayAlongPattern(
            id = "arp_waltz_34",
            nameZh = "3/4 华尔兹分解",
            beatsPerBar = 3,
            stepsPerBar = 6,
            description = "三拍子抒情独奏/弹唱：根音 → 3 → 2 → 1 → 2 → 3",
            stepSpecs = listOf(
                PatternStepSpec(StrokeAction.PLUCK, 0, "根音"),
                PatternStepSpec(StrokeAction.PLUCK, 3, "3弦"),
                PatternStepSpec(StrokeAction.PLUCK, 2, "2弦"),
                PatternStepSpec(StrokeAction.PLUCK, 1, "1弦"),
                PatternStepSpec(StrokeAction.PLUCK, 2, "2弦"),
                PatternStepSpec(StrokeAction.PLUCK, 3, "3弦")
            )
        ),
        PlayAlongPattern(
            id = "uku_island",
            nameZh = "海岛律动 ↓·↓↑·↑↓↑",
            beatsPerBar = 4,
            stepsPerBar = 8,
            description = "尤克里里 / 轻快木吉他最常用的 Island Strum",
            stepSpecs = listOf(
                PatternStepSpec(StrokeAction.STRUM_DOWN, 0, "↓ 下扫"),
                PatternStepSpec(StrokeAction.REST, 0, "·"),
                PatternStepSpec(StrokeAction.STRUM_DOWN, 0, "↓ 下扫"),
                PatternStepSpec(StrokeAction.STRUM_UP, 0, "↑ 上挑"),
                PatternStepSpec(StrokeAction.REST, 0, "·"),
                PatternStepSpec(StrokeAction.STRUM_UP, 0, "↑ 上挑"),
                PatternStepSpec(StrokeAction.STRUM_DOWN, 0, "↓ 下扫"),
                PatternStepSpec(StrokeAction.STRUM_UP, 0, "↑ 上挑")
            )
        )
    )

    val BUILTIN_PROGRESSIONS: List<Pair<String, List<String>>> = listOf(
        "经典卡农进行 (C-G-Am-Em-F-C-Dm-G)" to listOf("C", "G", "Am", "Em", "F", "C", "Dm", "G"),
        "万能四和弦 (C-G-Am-F)" to listOf("C", "G", "Am", "F"),
        "暖心抒情 (G-D-Em-C)" to listOf("G", "D", "Em", "C"),
        "布鲁斯 12 小节框架 (E-A-E-B7)" to listOf("E", "E", "A", "E", "B7", "A", "E", "B7")
    )

    private val patternNamesEn = mapOf(
        "arp_53231323" to "Folk Arpeggio 5-3-2-3-1-3-2-3",
        "strum_pop_44" to "Pop Strum ↓·↓↑·↑↓↑",
        "strum_folk_44" to "Folk Steady ↓·↓·↓↑↓↑",
        "arp_waltz_34" to "3/4 Waltz Arpeggio",
        "uku_island" to "Island Strum ↓·↓↑·↑↓↑"
    )

    private val progressionTitlesEn = listOf(
        "Canon Progression (C-G-Am-Em-F-C-Dm-G)",
        "4-Chord Pop Loop (C-G-Am-F)",
        "Warm Folk Ballad (G-D-Em-C)",
        "12-Bar Blues Frame (E-A-E-B7)"
    )

    fun localizedPatternName(pattern: PlayAlongPattern, preferEnglish: Boolean): String =
        if (preferEnglish) patternNamesEn[pattern.id] ?: pattern.nameZh else pattern.nameZh

    fun localizedProgressionTitle(index: Int, preferEnglish: Boolean): String {
        val safeIdx = index.coerceIn(0, BUILTIN_PROGRESSIONS.lastIndex)
        return if (preferEnglish) progressionTitlesEn[safeIdx] else BUILTIN_PROGRESSIONS[safeIdx].first
    }

    fun midiForStringFret(openMidi: Int, fret: Int, capo: Int = 0): Int =
        (openMidi + capo.coerceIn(0, 12) + fret.coerceIn(0, 24)).coerceIn(24, 96)

    fun midiToHz(midi: Int, a4Hz: Double = 440.0): Double =
        a4Hz.coerceIn(415.0, 465.0) * 2.0.pow((midi.coerceIn(24, 96) - 69.0) / 12.0)

    fun midiToNoteName(midi: Int): String {
        val clamped = midi.coerceIn(0, 127)
        val pc = NOTE_NAMES[clamped % 12]
        val octave = (clamped / 12) - 1
        return "$pc$octave"
    }

    /**
     * 拨弦水平位置映射音色暖度：靠琴颈(0.0)更温暖圆润，靠琴桥(1.0)更清亮锋利
     */
    fun warmthForPluckPosition(normBridgeRatio: Float, isNylon: Boolean, isBass: Boolean): Double {
        val ratio = normBridgeRatio.coerceIn(0f, 1f).toDouble()
        if (isBass) return 0.44 - 0.08 * ratio
        val baseWarm = if (isNylon) 0.35 else 0.27
        val baseBright = if (isNylon) 0.19 else 0.12
        return (baseWarm + (baseBright - baseWarm) * ratio).coerceIn(0.10, 0.45)
    }

    /**
     * 滑动速度 (px/s) 映射扫弦音量，保证轻扫温柔、快扫饱满但不爆音
     */
    fun gainFromSwipeSpeed(pxPerSec: Float): Double {
        val norm = ((pxPerSec.coerceIn(120f, 3800f) - 120f) / (3800f - 120f)).toDouble()
        return (0.24 + 0.34 * norm).coerceIn(0.22, 0.60)
    }

    fun chordBankForKey(key: String, instrumentKey: String): List<String> {
        val cleanKey = key.trim().uppercase()
        if (instrumentKey == "bass") {
            return when (cleanKey) {
                "G" -> listOf("G", "D", "Em", "C", "Am", "Bm", "G7", "D7")
                "D" -> listOf("D", "A", "Bm", "G", "Em", "F#m", "A7", "D7")
                "A" -> listOf("A", "E", "F#m", "D", "Bm", "C#m", "E7", "A7")
                "E" -> listOf("E", "B7", "C#m", "A", "F#m", "G", "E7", "A7")
                else -> listOf("C", "G", "Am", "F", "Dm", "Em", "G7", "Cadd9")
            }
        }
        return when (cleanKey) {
            "G" -> listOf("G", "Em", "C", "D", "Am", "Bm7", "D7", "G7")
            "D" -> listOf("D", "Bm", "G", "A", "Em", "F#m", "A7", "D7")
            "A" -> listOf("A", "F#m", "D", "E", "Bm", "C#m", "E7", "A7")
            "E" -> listOf("E", "C#m", "A", "B7", "F#m", "E7", "A7", "G")
            else -> listOf("C", "Dm", "Em", "Fmaj7", "F", "G", "Am", "G7")
        }
    }

    /**
     * 解析和弦品位列表（从低音弦到高音弦，顺序与 TuningPreset.strings 一致）：
     * -1 表示闷音/不弹，0 表示空弦，>0 表示品格数。
     */
    fun resolveChordFrets(
        symbol: String,
        instrumentKey: String,
        stringCount: Int,
        catalogChords: List<ChordVoicing>
    ): List<Int> {
        val cleanSymbol = symbol.trim()
        if (instrumentKey == "bass") {
            val base = BASS_ROOT_FRETS[cleanSymbol]
                ?: BASS_ROOT_FRETS[cleanSymbol.take(2)]
                ?: BASS_ROOT_FRETS[cleanSymbol.take(1)]
                ?: listOf(0, -1, -1, -1)
            return normalizeFretList(base, stringCount)
        }

        val fromCatalog = catalogChords.firstOrNull {
            it.instrument == instrumentKey && it.symbol.equals(cleanSymbol, ignoreCase = true)
        }?.frets
        if (fromCatalog != null && fromCatalog.size == stringCount) {
            return fromCatalog
        }

        val fallback = if (instrumentKey == "ukulele") {
            FALLBACK_UKULELE_CHORDS[cleanSymbol] ?: FALLBACK_UKULELE_CHORDS["C"]!!
        } else {
            FALLBACK_GUITAR_CHORDS[cleanSymbol]
                ?: catalogChords.firstOrNull { it.instrument == "guitar" && it.symbol.equals(cleanSymbol, ignoreCase = true) }?.frets
                ?: FALLBACK_GUITAR_CHORDS["C"]!!
        }
        return normalizeFretList(fallback, stringCount)
    }

    private fun normalizeFretList(frets: List<Int>, stringCount: Int): List<Int> {
        if (frets.size == stringCount) return frets
        if (frets.size > stringCount) return frets.takeLast(stringCount)
        return List(stringCount - frets.size) { -1 } + frets
    }

    /**
     * 查找当前和弦最低有效根音所在的索引（0 为最粗弦）
     */
    fun bassRootStringIndex(chordFretsLowToHigh: List<Int>): Int {
        val idx = chordFretsLowToHigh.indexOfFirst { it >= 0 }
        return if (idx >= 0) idx else 0
    }

    fun extractChordProgressionFromSong(song: SongItem): List<String> {
        val barChords = mutableListOf<String>()
        for (m in song.tabMeasures) {
            val ch = m.events.firstNotNullOfOrNull { it.chord?.takeIf { s -> s.isNotBlank() } }
            if (ch != null) {
                barChords.add(ch)
            } else if (barChords.isNotEmpty()) {
                barChords.add(barChords.last())
            }
        }
        if (barChords.isNotEmpty()) {
            return barChords.take(24)
        }
        val stemChords = song.stems.guitar.mapNotNull { it.chord.takeIf { s -> s.isNotBlank() } }
        if (stemChords.isNotEmpty()) {
            val compact = mutableListOf<String>()
            for (c in stemChords) {
                if (compact.isEmpty() || compact.last() != c || compact.size % 2 == 1) {
                    compact.add(c)
                }
            }
            return compact.take(24)
        }
        return song.chords.filter { it.isNotBlank() }.ifEmpty { listOf("C", "G", "Am", "F") }
    }

    fun buildPlayAlongSteps(
        chordProgression: List<String>,
        pattern: PlayAlongPattern,
        tuning: TuningPreset,
        catalogChords: List<ChordVoicing>,
        instrumentKey: String
    ): List<PlayAlongStep> {
        val chords = chordProgression.ifEmpty { listOf("C", "G", "Am", "F") }
        val stringsLowToHigh = tuning.strings
        val stringCount = stringsLowToHigh.size.coerceAtLeast(1)
        val out = ArrayList<PlayAlongStep>(chords.size * pattern.stepSpecs.size)
        var globalIdx = 0

        for (barIdx in chords.indices) {
            val curChord = chords[barIdx]
            val nextChord = chords[(barIdx + 1) % chords.size]
            val frets = resolveChordFrets(curChord, instrumentKey, stringCount, catalogChords)
            val rootIdx = bassRootStringIndex(frets)
            val rootStringNum = stringsLowToHigh[rootIdx].stringNum

            for ((stepIdx, spec) in pattern.stepSpecs.withIndex()) {
                val resolvedStringNum = if (spec.action == StrokeAction.PLUCK) {
                    if (spec.stringSlot == 0) {
                        rootStringNum
                    } else {
                        spec.stringSlot.coerceIn(1, stringCount)
                    }
                } else {
                    rootStringNum
                }
                val displayLabel = if (spec.action == StrokeAction.PLUCK && spec.stringSlot == 0) {
                    "${resolvedStringNum}弦(根)"
                } else {
                    spec.label
                }
                out.add(
                    PlayAlongStep(
                        globalIndex = globalIdx++,
                        barIndex = barIdx,
                        stepInBar = stepIdx,
                        chordSymbol = curChord,
                        nextBarChord = nextChord,
                        action = spec.action,
                        targetStringNum = resolvedStringNum,
                        label = displayLabel,
                        chordFretsLowToHigh = frets
                    )
                )
            }
        }
        return out
    }

    fun evaluateUserAction(
        step: PlayAlongStep,
        playedStringNum: Int? = null,
        playedStrumDown: Boolean = false,
        playedStrumUp: Boolean = false
    ): Boolean {
        return when (step.action) {
            StrokeAction.PLUCK -> playedStringNum != null && playedStringNum == step.targetStringNum
            StrokeAction.STRUM_DOWN -> playedStrumDown
            StrokeAction.STRUM_UP -> playedStrumUp
            StrokeAction.REST -> false
        }
    }

    fun advanceWaitStep(
        stats: PlayAlongSessionStats,
        steps: List<PlayAlongStep>,
        playedStringNum: Int? = null,
        playedStrumDown: Boolean = false,
        playedStrumUp: Boolean = false
    ): Pair<PlayAlongSessionStats, Boolean> {
        if (steps.isEmpty()) return stats to false
        var idx = stats.currentStepIndex.coerceIn(0, steps.lastIndex)
        // Skip REST steps automatically in Wait-Step mode
        var guard = 0
        while (steps[idx].action == StrokeAction.REST && guard < steps.size) {
            idx = (idx + 1) % steps.size
            guard++
        }
        val step = steps[idx]
        val hit = evaluateUserAction(step, playedStringNum, playedStrumDown, playedStrumUp)
        return if (hit) {
            var nextIdx = (idx + 1) % steps.size
            var loopInc = if (idx + 1 >= steps.size) 1 else 0
            var rGuard = 0
            while (steps[nextIdx].action == StrokeAction.REST && rGuard < steps.size) {
                if (nextIdx + 1 >= steps.size) loopInc++
                nextIdx = (nextIdx + 1) % steps.size
                rGuard++
            }
            val nextCombo = stats.combo + 1
            stats.copy(
                currentStepIndex = nextIdx,
                totalAttempts = stats.totalAttempts + 1,
                totalHits = stats.totalHits + 1,
                combo = nextCombo,
                bestCombo = maxOf(stats.bestCombo, nextCombo),
                completedLoops = stats.completedLoops + loopInc
            ) to true
        } else {
            stats.copy(
                currentStepIndex = idx,
                totalAttempts = stats.totalAttempts + 1,
                combo = 0
            ) to false
        }
    }

    /**
     * 等高琴弦车道映射 + 迟滞防抖：手指在当前弦车道上下超出 [hysteresisFraction * laneH] 才切换目标弦
     */
    fun resolveStringIndexWithHysteresis(
        y: Float,
        topPad: Float,
        botPad: Float,
        stringsCount: Int,
        currentStringIdx: Int?,
        hysteresisFraction: Float = 0.16f
    ): Int {
        val count = stringsCount.coerceAtLeast(1)
        if (count == 1) return 0
        val laneH = ((botPad - topPad) / count).coerceAtLeast(1f)
        val rawIdx = ((y - topPad) / laneH).toInt().coerceIn(0, count - 1)
        if (currentStringIdx != null && currentStringIdx in 0 until count) {
            val laneTop = topPad + currentStringIdx * laneH
            val laneBottom = laneTop + laneH
            val hystPx = hysteresisFraction.coerceAtLeast(0f) * laneH
            if (y >= laneTop - hystPx && y <= laneBottom + hystPx) {
                return currentStringIdx
            }
        }
        return rawIdx
    }

    /**
     * 跟弹模式磁吸辅助：点击位置落入目标弦中心 [magnetRadiusLanes * laneH] 范围内时吸附到目标弦
     */
    fun applyPlayAlongMagneticAssist(
        rawStringIdx: Int,
        y: Float,
        topPad: Float,
        botPad: Float,
        stringsCount: Int,
        targetStringIdx: Int?,
        magnetRadiusLanes: Float = 0.85f
    ): Int {
        val count = stringsCount.coerceAtLeast(1)
        if (targetStringIdx != null && targetStringIdx in 0 until count) {
            val laneH = ((botPad - topPad) / count).coerceAtLeast(1f)
            val centerY = topPad + (targetStringIdx + 0.5f) * laneH
            if (abs(y - centerY) <= magnetRadiusLanes.coerceAtLeast(0f) * laneH) {
                return targetStringIdx
            }
        }
        return rawStringIdx
    }

    /**
     * 带邻弦容错的跟弹动作判定：精确命中返回 PERFECT，单弦拨弦擦响相邻 ±1 弦返回 GOOD，其余返回 MISS
     */
    fun evaluateUserActionWithTolerance(
        step: PlayAlongStep,
        playedStringNum: Int? = null,
        playedStrumDown: Boolean = false,
        playedStrumUp: Boolean = false,
        allowAdjacentStringGood: Boolean = true
    ): PlayAlongHitGrade {
        if (evaluateUserAction(step, playedStringNum, playedStrumDown, playedStrumUp)) {
            return PlayAlongHitGrade.PERFECT
        }
        if (step.action == StrokeAction.PLUCK &&
            allowAdjacentStringGood &&
            playedStringNum != null &&
            abs(playedStringNum - step.targetStringNum) == 1
        ) {
            return PlayAlongHitGrade.GOOD
        }
        return PlayAlongHitGrade.MISS
    }

    /**
     * 带容错分级的 Wait-Step 步进：PERFECT 或 GOOD 均可推进下一步并累加连击
     */
    fun advanceWaitStepWithGrade(
        stats: PlayAlongSessionStats,
        steps: List<PlayAlongStep>,
        playedStringNum: Int? = null,
        playedStrumDown: Boolean = false,
        playedStrumUp: Boolean = false,
        allowAdjacentStringGood: Boolean = true
    ): Triple<PlayAlongSessionStats, PlayAlongHitGrade, Boolean> {
        if (steps.isEmpty()) return Triple(stats, PlayAlongHitGrade.MISS, false)
        var idx = stats.currentStepIndex.coerceIn(0, steps.lastIndex)
        var guard = 0
        while (steps[idx].action == StrokeAction.REST && guard < steps.size) {
            idx = (idx + 1) % steps.size
            guard++
        }
        val step = steps[idx]
        val grade = evaluateUserActionWithTolerance(
            step = step,
            playedStringNum = playedStringNum,
            playedStrumDown = playedStrumDown,
            playedStrumUp = playedStrumUp,
            allowAdjacentStringGood = allowAdjacentStringGood
        )
        val hit = grade != PlayAlongHitGrade.MISS
        return if (hit) {
            var nextIdx = (idx + 1) % steps.size
            var loopInc = if (idx + 1 >= steps.size) 1 else 0
            var rGuard = 0
            while (steps[nextIdx].action == StrokeAction.REST && rGuard < steps.size) {
                if (nextIdx + 1 >= steps.size) loopInc++
                nextIdx = (nextIdx + 1) % steps.size
                rGuard++
            }
            val nextCombo = stats.combo + 1
            Triple(
                stats.copy(
                    currentStepIndex = nextIdx,
                    totalAttempts = stats.totalAttempts + 1,
                    totalHits = stats.totalHits + 1,
                    combo = nextCombo,
                    bestCombo = maxOf(stats.bestCombo, nextCombo),
                    completedLoops = stats.completedLoops + loopInc
                ),
                grade,
                true
            )
        } else {
            Triple(
                stats.copy(
                    currentStepIndex = idx,
                    totalAttempts = stats.totalAttempts + 1,
                    combo = 0
                ),
                grade,
                false
            )
        }
    }

    /**
     * 指板推弦半音计算：垂直拉动超过 28% 弦距死区后，线性过渡至最大 +2.0 半音（大二度推弦）
     */
    fun computePitchBendSemitones(deltaY: Float, stringSpacingPx: Float): Double {
        val spacing = stringSpacingPx.coerceAtLeast(24f)
        val ratio = abs(deltaY) / spacing
        if (ratio <= 0.28f) return 0.0
        val norm = ((ratio - 0.28f) / (1.35f - 0.28f)).coerceIn(0f, 1f).toDouble()
        return ((norm * 2.0) * 100.0).roundToInt() / 100.0
    }
}

data class LooperTrack(
    val bpm: Int,
    val bars: Int = 4,
    val beatsPerBar: Int = 4,
    val events: List<RecordedPluckEvent> = emptyList()
)

object VirtualGuitarLooperEngine {
    fun loopDurationMs(bpm: Int, bars: Int = 4, beatsPerBar: Int = 4): Long {
        val safeBpm = bpm.coerceIn(45, 180)
        val beatMs = 60_000.0 / safeBpm
        return (beatMs * bars.coerceIn(1, 16) * beatsPerBar.coerceIn(2, 8)).roundToInt().toLong()
    }

    fun normalizeEventOffsetForLoop(rawOffsetMs: Long, loopDurationMs: Long): Long {
        val dur = loopDurationMs.coerceAtLeast(400L)
        return ((rawOffsetMs % dur) + dur) % dur
    }

    fun mergeOverdub(
        existing: List<RecordedPluckEvent>,
        incoming: List<RecordedPluckEvent>,
        loopDurationMs: Long
    ): List<RecordedPluckEvent> {
        val dur = loopDurationMs.coerceAtLeast(400L)
        val wrapped = incoming.map { ev ->
            ev.copy(offsetMs = normalizeEventOffsetForLoop(ev.offsetMs, dur))
        }
        return (existing + wrapped).sortedBy { it.offsetMs }
    }
}
