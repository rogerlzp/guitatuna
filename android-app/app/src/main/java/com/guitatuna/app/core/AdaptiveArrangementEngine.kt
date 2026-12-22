package com.guitatuna.app.core

import androidx.annotation.StringRes
import com.guitatuna.app.R

enum class SongPlayLevel(
    val levelIndex: Int,
    val shortLabel: String,
    val descZh: String,
    @StringRes val shortLabelRes: Int,
    @StringRes val descRes: Int
) {
    L1_ROOT_PULSE(1, "Lv.1 根音单拍", "只弹和弦根音单拍，先跟上节拍换弦",
        R.string.play_level_l1_short, R.string.play_level_l1_desc),
    L2_SIMPLE_OPEN_CHORD(2, "Lv.2 新手简按", "大横按自动降为开放按法（如 F→Fmaj7、Bm→Bm7）",
        R.string.play_level_l2_short, R.string.play_level_l2_desc),
    L3_STANDARD_RHYTHM(3, "Lv.3 标准伴奏", "标准四分/八分拍型，保留常用连接和弦",
        R.string.play_level_l3_short, R.string.play_level_l3_desc),
    L4_ORIGINAL_GROOVE(4, "Lv.4 原版律动", "原曲完整指法、切音与律动编配",
        R.string.play_level_l4_short, R.string.play_level_l4_desc)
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

data class ChordDiffEntry(
    val originalChord: String,
    val compiledChord: String,
    val reasonZh: String
)

data class CompiledArrangementPlan(
    val recommendedCapo: Int,
    val capoShift: Int,
    val transposeSemitones: Int,
    val playLevel: SongPlayLevel,
    val originalChords: List<String>,
    val compiledChords: List<String>,
    val diffEntries: List<ChordDiffEntry>,
    val openChordRatio: Double,
    val knownChordRatio: Double,
    val eliminatedBarreCount: Int,
    val recognizabilityPreserved: Boolean,
    val summaryHeadlineZh: String,
    val transparencyNoteZh: String
)

object AdaptiveArrangementEngine {

    private val BARRE_TO_OPEN = mapOf(
        "F" to "Fmaj7",
        "Fm" to "Fm7",
        "Bm" to "Bm7",
        "B" to "B7",
        "F#m" to "F#m7",
        "C#m" to "C#m7",
        "Bb" to "Bbmaj7",
        "G#m" to "Emaj7",
        "Cm" to "Am7"
    )

    private val OPEN_FRIENDLY_CHORDS = setOf(
        "C", "Cmaj7", "C7", "Cadd9",
        "D", "Dm", "Dm7", "D7", "Dsus2", "Dsus4",
        "E", "Em", "Em7", "E7", "Emaj7",
        "Fmaj7", "Fm7",
        "G", "G7", "Gmaj7", "G6",
        "A", "Am", "Am7", "A7", "Asus2", "Asus4",
        "Bm7", "B7"
    )

    private val BARRE_CHORDS = setOf(
        "F", "Fm", "F#", "F#m", "Bm", "B", "Bb", "Bbm",
        "C#", "C#m", "Eb", "Ebm", "Cm", "Gm", "G#", "G#m", "Ab"
    )

    val DEFAULT_BEGINNER_KNOWN_CHORDS = setOf("C", "G", "Am", "Em", "D", "A", "E", "Dm")

    /**
     * 端侧一键免横按变调夹建议：仅当歌曲包含大横按且 Capo 0..7 + L2 简化能真实消灭 >= 1 个横按时返回方案。
     */
    fun recommendBeginnerCapoSimplification(
        originalChords: List<String>,
        baseKey: String,
        baseCapo: Int,
        knownChords: Set<String> = emptySet(),
        instrument: String = "guitar"
    ): CompiledArrangementPlan? {
        if (instrument != "guitar") return null
        val clean = originalChords.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (clean.isEmpty()) return null
        val hasBarre = clean.any { it.substringBefore('/').trim() in BARRE_CHORDS }
        if (!hasBarre) return null
        val plan = compileSongPlan(
            originalChords = clean,
            baseKey = baseKey,
            baseCapo = baseCapo,
            knownChords = knownChords,
            level = SongPlayLevel.L2_SIMPLE_OPEN_CHORD,
            instrument = instrument,
            allowCapoSearch = true
        )
        return plan.takeIf { it.eliminatedBarreCount > 0 }
    }

    /** 生成双语安全的紧凑和弦映射字符串（如 "F→C · Bb→F"），零 CJK 字符。 */
    fun formatCompactChordDiff(plan: CompiledArrangementPlan, maxItems: Int = 4): String {
        val pairs = ArrayList<String>()
        for (i in plan.originalChords.indices) {
            val orig = plan.originalChords[i]
            val comp = plan.compiledChords.getOrNull(i) ?: continue
            if (orig != comp) {
                pairs.add("$orig→$comp")
                if (pairs.size >= maxItems.coerceAtLeast(1)) break
            }
        }
        return pairs.joinToString(" · ")
    }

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

    @JvmOverloads
    fun simplifyChordForLevel(
        chord: String,
        level: SongPlayLevel,
        rootSuffix: String = " (根音)"
    ): String {
        val clean = chord.trim()
        if (clean.isEmpty()) return clean
        return when (level) {
            SongPlayLevel.L1_ROOT_PULSE -> "${extractBassRoot(clean)}$rootSuffix"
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

    /**
     * 确定性 Capo + 用户能力约束编译器（Phase 1 Song-to-Skill Compiler）：
     * 在保持原调音高、歌曲识别度与和声走向的前提下，枚举 0..7 品变调夹与当前阶梯降难组合，
     * 找出「开放和弦比例最高、已会和弦覆盖最多、消除大横按最多」的可行方案，并给出完整差异透明度明细。
     */
    fun compileSongPlan(
        originalChords: List<String>,
        baseKey: String,
        baseCapo: Int,
        knownChords: Set<String>,
        level: SongPlayLevel,
        instrument: String = "guitar",
        allowCapoSearch: Boolean = true
    ): CompiledArrangementPlan {
        val safeBaseKey = baseKey.trim().ifEmpty { "C" }
        val cleanOriginals = originalChords.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanOriginals.isEmpty() || level == SongPlayLevel.L4_ORIGINAL_GROOVE) {
            return CompiledArrangementPlan(
                recommendedCapo = baseCapo.coerceIn(0, 9),
                capoShift = 0,
                transposeSemitones = 0,
                playLevel = level,
                originalChords = cleanOriginals,
                compiledChords = cleanOriginals,
                diffEntries = emptyList(),
                openChordRatio = if (cleanOriginals.isEmpty()) 1.0 else cleanOriginals.count { it in OPEN_FRIENDLY_CHORDS }.toDouble() / cleanOriginals.size,
                knownChordRatio = if (cleanOriginals.isEmpty() || knownChords.isEmpty()) 1.0 else cleanOriginals.count { it in knownChords }.toDouble() / cleanOriginals.size,
                eliminatedBarreCount = 0,
                recognizabilityPreserved = true,
                summaryHeadlineZh = "原版编配（保留全部原谱和弦与律动）",
                transparencyNoteZh = "当前为原版指法，未做变调夹或和弦替代"
            )
        }

        val activeKnown = knownChords.ifEmpty { DEFAULT_BEGINNER_KNOWN_CHORDS }
        val maxCapo = if (allowCapoSearch && instrument == "guitar") 7 else 0
        val baseBarreCount = cleanOriginals.count { it.substringBefore('/') in BARRE_CHORDS }

        var bestPenalty = Int.MAX_VALUE
        var bestCapoShift = 0
        var bestShapes = cleanOriginals

        val evalShapeLevel = if (level == SongPlayLevel.L1_ROOT_PULSE) {
            SongPlayLevel.L2_SIMPLE_OPEN_CHORD
        } else {
            level
        }

        for (capoShift in 0..maxCapo) {
            val semitones = -capoShift
            val shiftedRaw = cleanOriginals.map { raw ->
                ScoreTheoryEngine.transformChord(raw, semitones, false, false, safeBaseKey)
            }
            val candidateShapes = shiftedRaw.map { simplifyChordForLevel(it, evalShapeLevel) }
            val unknownCount = candidateShapes.count { it !in activeKnown }
            val barreCount = candidateShapes.count { it.substringBefore('/') in BARRE_CHORDS }
            val nonOpenCount = candidateShapes.count { it.substringBefore('/') !in OPEN_FRIENDLY_CHORDS }
            val accidentalCount = candidateShapes.count { '#' in it || 'b' in it }
            val penalty = unknownCount * 80 +
                barreCount * 45 +
                nonOpenCount * 30 +
                accidentalCount * 20 +
                (if (capoShift == 0) 0 else 8 + capoShift * 2)

            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestCapoShift = capoShift
                bestShapes = candidateShapes
            }
        }

        val transposeSemitones = -bestCapoShift
        val recommendedCapo = (baseCapo + bestCapoShift).coerceIn(0, 9)
        val compiledList = ArrayList<String>(cleanOriginals.size)
        val diffs = ArrayList<ChordDiffEntry>()

        cleanOriginals.forEach { orig ->
            val transposed = ScoreTheoryEngine.transformChord(orig, transposeSemitones, false, false, safeBaseKey)
            val compiled = simplifyChordForLevel(transposed, level)
            compiledList.add(compiled)

            val origBase = orig.substringBefore('/')
            val transBase = transposed.substringBefore('/')
            val wasSimplified = compiled != transposed
            if (compiled != orig || bestCapoShift > 0) {
                val reason = buildString {
                    if (bestCapoShift > 0) {
                        append("夹 Capo $recommendedCapo 品转为 $transposed 指型（原调音高不变）")
                    }
                    if (wasSimplified) {
                        if (isNotEmpty()) append("；")
                        when (level) {
                            SongPlayLevel.L1_ROOT_PULSE -> append("Lv.1 仅弹根音单拍")
                            SongPlayLevel.L2_SIMPLE_OPEN_CHORD -> {
                                if (transBase in BARRE_CHORDS || origBase in BARRE_CHORDS) {
                                    append("将封闭大横按改为开放手型")
                                } else {
                                    append("省去高阶扩展音，保留基本三和弦")
                                }
                            }
                            SongPlayLevel.L3_STANDARD_RHYTHM -> append("简化装饰扩展音，保留稳定节奏骨架")
                            SongPlayLevel.L4_ORIGINAL_GROOVE -> Unit
                        }
                    }
                }.ifEmpty { "保持原调开放按法" }
                diffs.add(ChordDiffEntry(originalChord = orig, compiledChord = compiled, reasonZh = reason))
            }
        }

        val remainingBarres = bestShapes.count { it.substringBefore('/') in BARRE_CHORDS }
        val eliminatedBarres = (baseBarreCount - remainingBarres).coerceAtLeast(0)
        val openRatio = bestShapes.count { it.substringBefore('/') in OPEN_FRIENDLY_CHORDS }.toDouble() / cleanOriginals.size
        val knownRatio = bestShapes.count { it in activeKnown }.toDouble() / cleanOriginals.size

        val headline = buildString {
            if (bestCapoShift > 0) {
                append("建议夹 Capo $recommendedCapo 品")
            } else {
                append("原把位 ${level.shortLabel}")
            }
            if (eliminatedBarres > 0) {
                append(" · 消除 $eliminatedBarres 个大横按")
            }
            val pct = (openRatio * 100).toInt()
            append(" · 开放和弦占比 $pct%")
        }

        val transparency = if (diffs.isEmpty()) {
            "当前编配与原谱一致，无和弦改写"
        } else {
            "已保留原调根音与和声功能（非强行乱改和弦），可随时点「查看差异」核对每处替换并恢复原版"
        }

        return CompiledArrangementPlan(
            recommendedCapo = recommendedCapo,
            capoShift = bestCapoShift,
            transposeSemitones = transposeSemitones,
            playLevel = level,
            originalChords = cleanOriginals,
            compiledChords = compiledList,
            diffEntries = diffs,
            openChordRatio = openRatio,
            knownChordRatio = knownRatio,
            eliminatedBarreCount = eliminatedBarres,
            recognizabilityPreserved = true,
            summaryHeadlineZh = headline,
            transparencyNoteZh = transparency
        )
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
