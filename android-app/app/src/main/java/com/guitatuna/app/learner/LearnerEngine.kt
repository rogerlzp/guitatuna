package com.guitatuna.app.learner

import com.guitatuna.app.core.ScoreTheoryEngine
import com.guitatuna.app.core.AdaptiveArrangementEngine
import com.guitatuna.app.core.SongPlayLevel
import com.guitatuna.app.data.SongItem
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

object LearnerEngine {

    private const val DAY_MS = 86_400_000L
    private val REVIEW_INTERVAL_DAYS = intArrayOf(1, 3, 7, 14)

    val SKILL_GRAPH: List<SkillNode> = listOf(
        SkillNode("chord:Em", "Em 和弦", SkillCategory.CHORD, emptyList(), 1),
        SkillNode("chord:Am", "Am 和弦", SkillCategory.CHORD, listOf("chord:Em"), 1),
        SkillNode("chord:C", "C 和弦", SkillCategory.CHORD, emptyList(), 1),
        SkillNode("chord:G", "G 和弦", SkillCategory.CHORD, emptyList(), 1),
        SkillNode("chord:Dm", "Dm 和弦", SkillCategory.CHORD, listOf("chord:Am"), 1),
        SkillNode("chord:D", "D 和弦", SkillCategory.CHORD, emptyList(), 1),
        SkillNode("chord:D7", "D7 和弦", SkillCategory.CHORD, listOf("chord:D"), 1),
        SkillNode("chord:E7", "E7 和弦", SkillCategory.CHORD, listOf("chord:Em"), 1),
        SkillNode("chord:Fmaj7", "Fmaj7 和弦(免横按)", SkillCategory.CHORD, listOf("chord:C"), 1),
        SkillNode("chord:A", "A 和弦", SkillCategory.CHORD, emptyList(), 1),
        SkillNode("chord:E", "E 和弦", SkillCategory.CHORD, listOf("chord:Em"), 1),
        SkillNode("chord:G7", "G7 和弦", SkillCategory.CHORD, listOf("chord:G"), 1),
        SkillNode("chord:Bm7", "Bm7 和弦(免横按)", SkillCategory.CHORD, listOf("chord:Am"), 2),
        SkillNode("chord:B7", "B7 和弦", SkillCategory.CHORD, listOf("chord:Em"), 2),
        SkillNode("chord:Cadd9", "Cadd9 和弦", SkillCategory.CHORD, listOf("chord:G"), 2),
        SkillNode("chord:Em7", "Em7 和弦", SkillCategory.CHORD, listOf("chord:Em"), 2),
        SkillNode("chord:F_barre", "F 大横按", SkillCategory.CHORD, listOf("chord:Fmaj7"), 3),
        SkillNode("chord:Bm_barre", "Bm 大横按", SkillCategory.CHORD, listOf("chord:Bm7"), 3),

        SkillNode("change:Em>Am", "Em ⇄ Am 换把", SkillCategory.CHANGE, listOf("chord:Em", "chord:Am"), 1),
        SkillNode("change:C>G", "C ⇄ G 换把", SkillCategory.CHANGE, listOf("chord:C", "chord:G"), 1),
        SkillNode("change:C>Fmaj7", "C ⇄ Fmaj7 换把", SkillCategory.CHANGE, listOf("chord:C", "chord:Fmaj7"), 1),
        SkillNode("change:Am>Dm", "Am ⇄ Dm 换把", SkillCategory.CHANGE, listOf("chord:Am", "chord:Dm"), 1),
        SkillNode("change:G>D", "G ⇄ D 换把", SkillCategory.CHANGE, listOf("chord:G", "chord:D"), 1),
        SkillNode("change:G>C", "G ⇄ C 换把", SkillCategory.CHANGE, listOf("chord:G", "chord:C"), 1),
        SkillNode("change:Am>E7", "Am ⇄ E7 换把", SkillCategory.CHANGE, listOf("chord:Am", "chord:E7"), 2),
        SkillNode("change:D>A", "D ⇄ A 换把", SkillCategory.CHANGE, listOf("chord:D", "chord:A"), 2),

        SkillNode("rhythm:DDUUDU_8th", "民谣扫弦 下-下上-上下上", SkillCategory.RHYTHM, emptyList(), 1),
        SkillNode("pitch:sustain_hold", "延音稳定度 (±5c)", SkillCategory.PITCH, emptyList(), 1),
        SkillNode("pitch:bend_full", "推弦音准控制", SkillCategory.PITCH, listOf("pitch:sustain_hold"), 3)
    )

    private val SKILL_NODE_MAP: Map<String, SkillNode> = SKILL_GRAPH.associateBy { it.skillId }

    fun formatDateUtc8(timestampMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("GMT+8")
        return sdf.format(Date(timestampMs))
    }

    fun parseDateUtc8(dateStr: String): Long? {
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            sdf.timeZone = TimeZone.getTimeZone("GMT+8")
            sdf.parse(dateStr)?.time
        } catch (_: Throwable) {
            null
        }
    }

    fun addDaysToDate(dateStr: String, deltaDays: Int): String {
        val base = parseDateUtc8(dateStr) ?: return dateStr
        return formatDateUtc8(base + deltaDays * DAY_MS)
    }

    fun formatLocalDate(timestampMs: Long, tz: TimeZone = TimeZone.getDefault()): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = tz
        return sdf.format(Date(timestampMs))
    }

    fun parseLocalDate(dateStr: String, tz: TimeZone = TimeZone.getDefault()): Long? {
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            sdf.timeZone = tz
            sdf.parse(dateStr)?.time
        } catch (_: Throwable) {
            null
        }
    }

    fun addDaysToLocalDate(
        dateStr: String,
        deltaDays: Int,
        tz: TimeZone = TimeZone.getDefault()
    ): String {
        val base = parseLocalDate(dateStr, tz) ?: return dateStr
        val cal = Calendar.getInstance(tz).apply {
            timeInMillis = base
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, deltaDays)
        }
        return formatLocalDate(cal.timeInMillis, tz)
    }

    fun chordSymbolToSkillId(symbol: String): String {
        return when (symbol.trim()) {
            "F" -> "chord:F_barre"
            "Bm" -> "chord:Bm_barre"
            else -> "chord:${symbol.trim()}"
        }
    }

    fun skillIdToChordSymbol(skillId: String): String {
        return when (skillId) {
            "chord:F_barre" -> "F"
            "chord:Bm_barre" -> "Bm"
            else -> skillId.removePrefix("chord:")
        }
    }

    fun displaySkillName(skillId: String): String {
        SKILL_NODE_MAP[skillId]?.let { return it.displayName }
        return when {
            skillId.startsWith("chord:") -> "${skillIdToChordSymbol(skillId)} 和弦"
            skillId.startsWith("change:") -> "${skillId.removePrefix("change:").replace(">", " ⇄ ")} 换把"
            else -> skillId
        }
    }

    fun stageForMastery(mastery: Double, distinctDaysCount: Int): SkillStage {
        return when {
            mastery >= 0.85 && distinctDaysCount >= 3 -> SkillStage.MASTERED
            mastery >= 0.60 -> SkillStage.OK
            mastery >= 0.20 -> SkillStage.LEARNING
            else -> SkillStage.UNSEEN
        }
    }

    /**
     * 更新单个技能掌握度：
     * - 实测证据置信度 < 0.55 时拒收；
     * - 自报“我会了”属于弱证据，k 减半；
     * - 熟练 (MASTERED) 需 mastery >= 0.85 且在 >= 3 个不同日期练过；
     * - 间隔复习按 1 / 3 / 7 / 14 天递进。
     */
    fun updateSkillState(
        current: SkillState?,
        skillId: String,
        result: Double,
        confidence: Double,
        isSelfReport: Boolean,
        nowMs: Long,
        dateStr: String = formatDateUtc8(nowMs),
        changeLatencyMs: Int? = null,
        accuracy: Double? = null,
        timingStdMs: Double? = null
    ): SkillState {
        val base = current ?: SkillState(skillId = skillId)
        if (!isSelfReport && confidence < 0.55) {
            return base
        }

        val clampedResult = result.coerceIn(0.0, 1.0)
        val clampedConf = confidence.coerceIn(0.2, 1.0)
        val baseK = 0.35 * clampedConf
        val k = if (isSelfReport) baseK * 0.5 else baseK

        val nextMastery = (base.mastery + k * (clampedResult - base.mastery)).coerceIn(0.0, 1.0)
        val nextDays = LinkedHashSet(base.distinctDays).apply { add(dateStr) }
        val nextStage = stageForMastery(nextMastery, nextDays.size)

        // 退化信号：换把明显超时或准确率回退时，从已达档位回退一级
        val changeDegraded = changeLatencyMs != null && changeLatencyMs > 1050
        val accuracyDegraded = accuracy != null && accuracy < 0.70
        val degraded = changeDegraded || accuracyDegraded
        val nextReviewStep = when {
            clampedResult < 0.50 -> 0
            degraded && base.reviewStep >= 1 -> (base.reviewStep - 1).coerceAtLeast(0)
            clampedResult >= 0.70 -> (base.reviewStep + 1).coerceAtMost(REVIEW_INTERVAL_DAYS.lastIndex)
            else -> base.reviewStep.coerceIn(0, REVIEW_INTERVAL_DAYS.lastIndex)
        }
        val intervalDays = computeReviewIntervalDays(
            base = base,
            nextMastery = nextMastery,
            nextReviewStep = nextReviewStep,
            changeLatencyMs = changeLatencyMs,
            accuracy = accuracy
        )
        val nextReviewAtMs = nowMs + intervalDays.toLong() * DAY_MS

        val nextBestChange = when {
            changeLatencyMs == null || changeLatencyMs <= 0 -> base.bestChangeMs
            base.bestChangeMs == null -> changeLatencyMs
            else -> minOf(base.bestChangeMs, changeLatencyMs)
        }

        return base.copy(
            mastery = (nextMastery * 1000.0).roundToInt() / 1000.0,
            stage = nextStage,
            evidenceCount = base.evidenceCount + 1,
            distinctDays = nextDays,
            lastPracticedAtMs = nowMs,
            nextReviewAtMs = nextReviewAtMs,
            reviewStep = nextReviewStep,
            bestChangeMs = nextBestChange,
            accuracy = accuracy ?: base.accuracy,
            timingStdMs = timingStdMs ?: base.timingStdMs
        )
    }

    /**
     * 计算下次复习间隔（天）：
     * - 前 4 个常规档位严格保持 1 / 3 / 7 / 14 天，保证既有达标递进行为不变；
     * - 仅当「已经处在最高常规档」且掌握度 >= 0.90、换把延迟 <= 850ms、准确率未退化时，
     *   才以 1.5x~2.0x 的平滑倍率扩展稳定间隔（21~28 天）；
     * - 任何退化迹象（这里或调用方回退档位）都会落回常规间隔。
     */
    private fun computeReviewIntervalDays(
        base: SkillState,
        nextMastery: Double,
        nextReviewStep: Int,
        changeLatencyMs: Int?,
        accuracy: Double?
    ): Int {
        val step = nextReviewStep.coerceIn(0, REVIEW_INTERVAL_DAYS.lastIndex)
        val regular = REVIEW_INTERVAL_DAYS[step]
        val maxStep = REVIEW_INTERVAL_DAYS.lastIndex
        // 必须是在最高档「继续」复习，刚升到 3 档的那一次仍然走 14 天
        if (base.reviewStep < maxStep || step < maxStep) return regular
        if (nextMastery < 0.90) return regular
        if (changeLatencyMs != null && changeLatencyMs > 850) return regular
        if (accuracy != null && accuracy < 0.78) return regular

        val masteryBoost = ((nextMastery - 0.90) / 0.10).coerceIn(0.0, 1.0)
        val evidenceBoost = ((base.evidenceCount - 4).toDouble() / 6.0).coerceIn(0.0, 1.0)
        val multiplier = 1.5 + 0.5 * (0.6 * masteryBoost + 0.4 * evidenceBoost)
        return (regular * multiplier).roundToInt().coerceAtMost(28)
    }

    /**
     * 无状态纯函数：估算技能在 nowMs 时刻的「有效掌握度」。
     * 距离 nextReviewAtMs 逾期越久，记忆按约 12 天半衰期温和回落；
     * 渐近下限为 0.35 * mastery，避免把已掌握技能错判成未学。不修改传入的 SkillState。
     */
    fun computeEffectiveMastery(skill: SkillState, nowMs: Long): Double {
        val dueAt = skill.nextReviewAtMs
        if (dueAt <= 0L || nowMs <= dueAt) return skill.mastery
        val overdueDays = (nowMs - dueAt).toDouble() / DAY_MS
        val retention = 0.35 + 0.65 * exp(-overdueDays / 12.0)
        return (skill.mastery * retention).coerceIn(0.0, skill.mastery)
    }

    /**
     * 按遗忘程度排序到期复习目标：有效掌握度越低（越该巩固）越靠前。
     */
    fun rankDueReviewsByForgetting(
        skills: Collection<SkillState>,
        nowMs: Long
    ): List<SkillState> {
        return skills
            .filter { it.stage != SkillStage.UNSEEN && it.nextReviewAtMs > 0L && it.nextReviewAtMs <= nowMs }
            .sortedBy { computeEffectiveMastery(it, nowMs) }
    }

    fun seedSkillsForSelfLevel(
        level: SelfLevel,
        nowMs: Long,
        dateStr: String = formatDateUtc8(nowMs)
    ): Map<String, SkillState> {
        val seedChords: List<Pair<String, Double>> = when (level) {
            SelfLevel.UNSET, SelfLevel.BEGINNER -> emptyList()
            SelfLevel.FEW_CHORDS -> listOf("Em" to 0.65, "Am" to 0.65, "C" to 0.62, "G" to 0.55)
            SelfLevel.STRUM_SING -> listOf(
                "Em" to 0.78, "Am" to 0.78, "C" to 0.76, "G" to 0.75,
                "D" to 0.70, "Dm" to 0.66, "Fmaj7" to 0.68, "E7" to 0.65
            )
            SelfLevel.ADVANCED -> listOf(
                "Em" to 0.84, "Am" to 0.84, "C" to 0.84, "G" to 0.84,
                "D" to 0.82, "Dm" to 0.80, "Fmaj7" to 0.82, "E7" to 0.78,
                "D7" to 0.78, "A" to 0.78, "B7" to 0.72, "Bm7" to 0.74, "F" to 0.68
            )
        }
        val out = LinkedHashMap<String, SkillState>()
        seedChords.forEach { (sym, m) ->
            val sid = chordSymbolToSkillId(sym)
            val st = stageForMastery(m, 1)
            out[sid] = SkillState(
                skillId = sid,
                mastery = m,
                stage = st,
                evidenceCount = 1,
                distinctDays = setOf(dateStr),
                lastPracticedAtMs = nowMs,
                nextReviewAtMs = nowMs + 3 * DAY_MS,
                reviewStep = 1
            )
        }
        return out
    }

    fun extractSections(song: SongItem, skills: Map<String, SkillState>): List<SongSection> {
        val totalBars = song.tabMeasures.size.coerceAtLeast(1)
        val sections = ArrayList<SongSection>()

        if (totalBars <= 3) {
            sections.add(
                buildSection(
                    song = song,
                    sectionId = "sec_full",
                    label = "全曲主题段",
                    barStart = 1,
                    barEnd = totalBars,
                    skills = skills
                )
            )
            return sections
        }

        val chordProHeaders = song.chordPro
            .lines()
            .mapNotNull { line ->
                val t = line.trim()
                if (t.lowercase(Locale.US).startsWith("{section:")) {
                    t.substring(9, t.length - 1).trim()
                } else null
            }
            .filter { !it.contains("演奏指南") }

        val introEnd = if (totalBars >= 6) 2 else 1
        sections.add(
            buildSection(
                song = song,
                sectionId = "sec_intro",
                label = "前奏过渡",
                barStart = 1,
                barEnd = introEnd,
                skills = skills
            )
        )

        val bodyStart = introEnd + 1
        val bodyBars = totalBars - introEnd
        if (bodyBars >= 4) {
            val midEnd = bodyStart + (bodyBars / 2) - 1
            val verseLabel = chordProHeaders.getOrNull(0)?.take(10)?.ifEmpty { "主歌段" } ?: "主歌段"
            val chorusLabel = chordProHeaders.getOrNull(1)?.take(10)?.ifEmpty { "副歌段" } ?: "副歌段"
            sections.add(
                buildSection(
                    song = song,
                    sectionId = "sec_verse",
                    label = if (verseLabel.contains("主歌") || verseLabel.contains("Verse", true)) "主歌段" else verseLabel,
                    barStart = bodyStart,
                    barEnd = midEnd,
                    skills = skills
                )
            )
            sections.add(
                buildSection(
                    song = song,
                    sectionId = "sec_chorus",
                    label = if (chorusLabel.contains("副歌") || chorusLabel.contains("Chorus", true)) "副歌段" else chorusLabel,
                    barStart = midEnd + 1,
                    barEnd = totalBars,
                    skills = skills
                )
            )
        } else {
            sections.add(
                buildSection(
                    song = song,
                    sectionId = "sec_main",
                    label = "主歌弹唱段",
                    barStart = bodyStart,
                    barEnd = totalBars,
                    skills = skills
                )
            )
        }
        return sections
    }

    private fun buildSection(
        song: SongItem,
        sectionId: String,
        label: String,
        barStart: Int,
        barEnd: Int,
        skills: Map<String, SkillState>
    ): SongSection {
        val chordSeq = ArrayList<String>()
        for (b in barStart..barEnd) {
            val measure = song.tabMeasures.getOrNull(b - 1) ?: continue
            measure.events.forEach { ev ->
                val ch = ev.chord?.trim()
                if (!ch.isNullOrEmpty() && chordSeq.lastOrNull() != ch) {
                    chordSeq.add(ch)
                }
            }
        }
        val uniqueChords = if (chordSeq.isNotEmpty()) chordSeq.distinct() else song.chords
        val secSkills = LinkedHashSet<String>()
        uniqueChords.forEach { secSkills.add(chordSymbolToSkillId(it)) }

        var hardestChange: String? = null
        var lowestScore = Double.MAX_VALUE
        for (i in 1 until chordSeq.size) {
            val from = chordSeq[i - 1]
            val to = chordSeq[i]
            if (from == to) continue
            val changeId = "change:$from>$to"
            secSkills.add(changeId)
            val mChange = skills[changeId]?.mastery ?: 0.0
            val mTo = skills[chordSymbolToSkillId(to)]?.mastery ?: 0.0
            val score = mChange * 0.6 + mTo * 0.4
            if (score < lowestScore) {
                lowestScore = score
                hardestChange = "$from → $to"
            }
        }
        if (hardestChange == null && uniqueChords.size >= 2) {
            hardestChange = "${uniqueChords[0]} → ${uniqueChords[1]}"
        }

        return SongSection(
            sectionId = sectionId,
            label = label,
            barStart = barStart,
            barEnd = barEnd,
            sectionSkills = secSkills.toList(),
            hardestChange = hardestChange,
            chords = uniqueChords
        )
    }

    private val BARRE_CHORDS = setOf("F", "Bm", "B", "F#m", "C#m", "Cm", "Bb", "Gm")

    /**
     * 难度自适应改编：在原调和变调夹偏移 (-0..-7 半音) × 免横按简化 中搜索“未掌握和弦最少、无横按优先”的最优编配。
     */
    fun findBestArrangement(
        song: SongItem,
        knownChords: Set<String>,
        allowCapoSearch: Boolean = true
    ): AdaptiveArrangement {
        val baseChords = song.chords.ifEmpty { song.simplifiedChords }
        val baseUnknown = baseChords.count { it !in knownChords }
        val baseBarre = baseChords.count { it in BARRE_CHORDS }

        val maxCapoShift = if (allowCapoSearch && song.instrument == "guitar") 7 else 0
        var bestPenalty = Int.MAX_VALUE
        var bestCapoShift = 0
        var bestSimplify = false
        var bestChords = baseChords

        for (capoShift in 0..maxCapoShift) {
            val semitones = -capoShift
            for (simplify in listOf(false, true)) {
                val transformed = baseChords.map { raw ->
                    val transposed = ScoreTheoryEngine.transformChord(raw, semitones, false, false, song.arrangedKey)
                    if (simplify) {
                        AdaptiveArrangementEngine.simplifyChordForLevel(
                            transposed,
                            SongPlayLevel.L2_SIMPLE_OPEN_CHORD
                        )
                    } else {
                        transposed
                    }
                }.distinct()
                val unknownCount = transformed.count { it !in knownChords }
                val barreCount = transformed.count { it in BARRE_CHORDS }
                val penalty = unknownCount * 100 +
                    barreCount * 25 +
                    (if (capoShift == 0) 0 else 6 + capoShift) +
                    (if (simplify) 2 else 0)

                if (penalty < bestPenalty) {
                    bestPenalty = penalty
                    bestCapoShift = capoShift
                    bestSimplify = simplify
                    bestChords = transformed
                }
            }
        }

        val transposeSemitones = -bestCapoShift
        val effectiveCapo = (song.capo + bestCapoShift).coerceIn(0, 9)
        val isMinor = song.arrangedKey.endsWith("m")
        val effectiveKey = ScoreTheoryEngine.transformChord(
            song.arrangedKey.removeSuffix("m"),
            transposeSemitones,
            false,
            false,
            "C"
        ) + if (isMinor) "m" else ""

        val missingChords = bestChords.filter { it !in knownChords }
        val requiredSkills = bestChords.map { chordSymbolToSkillId(it) }
        val missingSkills = missingChords.map { chordSymbolToSkillId(it) }
        val bestBarre = bestChords.count { it in BARRE_CHORDS }

        val reason = buildString {
            if (bestCapoShift > 0 || bestSimplify) {
                val parts = ArrayList<String>()
                if (bestCapoShift > 0) parts.add("建议变调夹 ${effectiveCapo} 品")
                if (bestSimplify) parts.add("已开启免横按简化")
                if (missingChords.size < baseUnknown) {
                    parts.add("生词和弦从 ${baseUnknown} 个降至 ${missingChords.size} 个")
                } else if (bestBarre < baseBarre) {
                    parts.add("已消除大横按")
                }
                append(parts.joinToString(" · "))
            }
        }.ifEmpty { null }

        val source = if (song.category == "我的导入") "用户导入" else if (bestCapoShift > 0 || bestSimplify) "AI 改编" else "官方"
        val baseDiff = when {
            song.difficultyLabel.contains("进阶") || song.difficultyLabel.contains("挑战") -> 3
            song.difficultyLabel.contains("中级") -> 2
            else -> 1
        }
        val adaptedDiff = if (bestSimplify && baseDiff > 1) baseDiff - 1 else baseDiff

        return AdaptiveArrangement(
            arrangementId = "${song.id}_c${effectiveCapo}_s${if (bestSimplify) 1 else 0}",
            songId = song.id,
            type = if (song.tags.any { it.contains("指弹") }) "指弹" else "弹唱",
            difficulty = adaptedDiff,
            key = effectiveKey,
            capo = effectiveCapo,
            transposeSemitones = transposeSemitones,
            bpm = song.bpm,
            simplifyBarre = bestSimplify,
            chords = bestChords,
            requiredSkills = requiredSkills,
            missingSkills = missingSkills,
            license = song.license,
            source = source,
            adaptationReason = reason
        )
    }

    /**
     * 推荐引擎 v1：固定输出 3 张不重复卡片
     * 1. 现在就能弹（missing == 0，或零基础 <=3 开放和弦曲）
     * 2. 再学 1 个和弦就能弹（missing == 1，按解锁歌曲价值排序）
     * 3. 按你的偏好 / 热门
     */
    fun recommendTop3(
        songs: List<SongItem>,
        profile: LearnerProfile,
        skills: Map<String, SkillState>,
        recentSongIds: Set<String> = emptySet()
    ): List<RecommendationCard> {
        if (songs.isEmpty()) return emptyList()

        val knownChords = skills.values
            .filter { it.skillId.startsWith("chord:") && (it.stage == SkillStage.OK || it.stage == SkillStage.MASTERED) }
            .map { skillIdToChordSymbol(it.skillId) }
            .toSet()

        val effectiveLevel = if (profile.selfLevel == SelfLevel.UNSET) SelfLevel.BEGINNER else profile.selfLevel
        val isBeginnerColdStart = effectiveLevel == SelfLevel.BEGINNER && knownChords.isEmpty()

        val instrumentFiltered = songs.filter { it.instrument == profile.instrument }
            .ifEmpty { songs }

        data class Candidate(
            val song: SongItem,
            val arr: AdaptiveArrangement,
            val missingChords: List<String>,
            val unlockCount: Int,
            val baseScore: Double
        )

        val candidates = instrumentFiltered.map { song ->
            val arr = findBestArrangement(song, knownChords, allowCapoSearch = true)
            val missing = arr.chords.filter { it !in knownChords }
            val goalMatch = if (profile.targetSongId == song.id) 35.0
            else if (profile.goals.any { g -> song.tags.any { it.contains(g) } || song.summary.contains(g) }) 14.0
            else 4.0

            val targetDiff = when (effectiveLevel) {
                SelfLevel.BEGINNER, SelfLevel.UNSET -> 1
                SelfLevel.FEW_CHORDS -> 1
                SelfLevel.STRUM_SING -> 2
                SelfLevel.ADVANCED -> 3
            }
            val diffScore = (3 - abs(arr.difficulty - targetDiff)) * 10.0
            val popularity = if (song.id in listOf("pd_songbie", "pd_canon_full", "pd_molihua", "pd_kangdingqingge", "pd_ode_to_joy")) 10.0 else 5.0
            val diversityPenalty = if (song.id in recentSongIds) -12.0 else 0.0
            val chordCountBonus = if (isBeginnerColdStart && arr.chords.size <= 3 && !arr.chords.any { it in BARRE_CHORDS }) 30.0 else 0.0

            val unlockCount = if (missing.size == 1) {
                val newChord = missing[0]
                val expanded = knownChords + newChord
                instrumentFiltered.count { other ->
                    other.id != song.id && other.chords.all { it in expanded }
                }.coerceAtLeast(1)
            } else 0

            val playability = when (missing.size) {
                0 -> 45.0
                1 -> 28.0 + unlockCount * 2.5
                2 -> 12.0
                else -> 2.0
            }

            Candidate(
                song = song,
                arr = arr,
                missingChords = missing,
                unlockCount = unlockCount,
                baseScore = playability + goalMatch + diffScore + popularity + diversityPenalty + chordCountBonus
            )
        }

        val usedSongIds = HashSet<String>()
        val result = ArrayList<RecommendationCard>(3)

        // 卡 1：现在就能弹
        val slot1 = if (isBeginnerColdStart) {
            candidates
                .filter { it.arr.chords.size <= 3 && it.arr.chords.none { c -> c in BARRE_CHORDS } }
                .maxByOrNull { it.baseScore }
                ?: candidates.minByOrNull { it.arr.chords.size }
        } else {
            candidates
                .filter { it.missingChords.isEmpty() }
                .maxByOrNull { it.baseScore }
                ?: candidates.minByOrNull { it.missingChords.size * 100 - it.baseScore.toInt() }
        }
        if (slot1 != null) {
            usedSongIds.add(slot1.song.id)
            val reason = when {
                isBeginnerColdStart -> "仅需 ${slot1.arr.chords.joinToString("/")} ${slot1.arr.chords.size}个开放和弦，零基础今天就能弹"
                slot1.missingChords.isEmpty() -> "所需和弦（${slot1.arr.chords.joinToString("/")}）已全部掌握"
                else -> "当前最接近可弹，仅需练熟 ${slot1.missingChords.joinToString("/")}"
            }
            result.add(
                RecommendationCard(
                    slotType = RecommendationSlot.PLAY_NOW,
                    badge = "现在就能弹",
                    reason = reason,
                    song = slot1.song,
                    arrangement = slot1.arr,
                    missingChord = null,
                    unlockCount = 0,
                    score = slot1.baseScore
                )
            )
        }

        // 卡 2：再学 1 个和弦就能弹
        val remaining2 = candidates.filter { it.song.id !in usedSongIds }
        val slot2 = remaining2
            .filter { it.missingChords.size == 1 }
            .maxByOrNull { it.unlockCount * 8.0 + it.baseScore }
            ?: remaining2
                .filter { it.missingChords.isNotEmpty() }
                .minByOrNull { it.missingChords.size * 50 - it.baseScore.toInt() }
            ?: remaining2.maxByOrNull { it.baseScore }
        if (slot2 != null) {
            usedSongIds.add(slot2.song.id)
            val newChord = slot2.missingChords.firstOrNull()
            val reason = if (newChord != null) {
                "只需新学 [$newChord]，还能顺便多解锁 ${slot2.unlockCount} 首歌"
            } else {
                "经典热门编配，顺手巩固换和弦节奏"
            }
            result.add(
                RecommendationCard(
                    slotType = RecommendationSlot.LEARN_ONE,
                    badge = if (newChord != null) "再学 1 个和弦就能弹" else "巩固推荐",
                    reason = reason,
                    song = slot2.song,
                    arrangement = slot2.arr,
                    missingChord = newChord,
                    unlockCount = slot2.unlockCount,
                    score = slot2.baseScore
                )
            )
        }

        // 卡 3：按你的偏好 / 热门
        val remaining3 = candidates.filter { it.song.id !in usedSongIds }
        val slot3 = remaining3.maxByOrNull { c ->
            val prefBoost = if (profile.targetSongId == c.song.id) 100.0
            else if (c.song.id == "pd_canon_full" || c.song.id == "pd_songbie") 20.0
            else 0.0
            c.baseScore + prefBoost
        }
        if (slot3 != null) {
            usedSongIds.add(slot3.song.id)
            result.add(
                RecommendationCard(
                    slotType = RecommendationSlot.PREFERENCE_HOT,
                    badge = "按你的偏好 / 热门",
                    reason = slot3.arr.adaptationReason ?: "${slot3.song.category} · ${slot3.song.difficultyLabel}",
                    song = slot3.song,
                    arrangement = slot3.arr,
                    missingChord = slot3.missingChords.firstOrNull(),
                    unlockCount = slot3.unlockCount,
                    score = slot3.baseScore
                )
            )
        }

        return result
    }

    /**
     * 规则化单点诊断 + 1 分钟小练习处方：
     * - 幸存者偏差修复：高置信拨弦与弱起音（按弦闷/低清晰度）分开统计，弱起音按 0.5 权重计入准确率；
     * - 只有两类证据都不足（各 < 2）时才判为拾音信号不足，避免误报或虚高；
     * - 校准延迟补偿：rawOffsetMs - calibration.roundTripLatencyMs；
     * - 每次只输出 1 个最主要问题 + 1 个可立刻开练的 60 秒小练习。
     */
    fun diagnoseAttempt(
        events: List<ScoredChordEvent>,
        song: SongItem,
        section: SongSection,
        bpmRatio: Double,
        mode: PracticeMode,
        calibration: DeviceCalibration,
        nowMs: Long
    ): PracticeAttempt {
        val attemptId = "att_${nowMs}_${song.id}"

        // 高置信拨弦（>= 0.60）与弱起音（[0.42, 0.60)）分开，但都算「有效拨弦」
        val highConf = events.filter { it.confidence >= 0.60 }
        val weakOnset = events.filter { it.confidence >= 0.42 && it.confidence < 0.60 }
        val valid = highConf + weakOnset

        // 仅当两类证据都不够时，才归因为拾音问题；单条 0.42 事件仍走这里（兼容既有测试）
        if (highConf.size < 2 && weakOnset.size < 2) {
            val lowConfIssue = PracticeIssue(
                issueCode = "LOW_CONFIDENCE_CAPTURE",
                bar = null,
                title = "拾音信号偏弱，暂不做准确度定论",
                detail = "有效拨弦不足（高置信 ${highConf.size} 次、弱起音 ${weakOnset.size} 次），建议靠近手机麦克风或在安静环境重练一遍。",
                confidence = 0.35,
                drillTitle = "安静环境下用 60% 速度重新弹奏本段 1 分钟",
                drillChords = section.chords.take(2).ifEmpty { listOf("C", "G") },
                drillBpm = (song.bpm * 0.6).toInt().coerceIn(48, 80),
                drillDurationSec = 60
            )
            return PracticeAttempt(
                attemptId = attemptId,
                timestampMs = nowMs,
                songId = song.id,
                songTitle = song.title,
                arrangementId = song.id,
                sectionId = section.sectionId,
                sectionLabel = section.label,
                bpmRatio = bpmRatio,
                mode = mode,
                chordAccuracy = 0.0,
                changeLatencyMs = 0,
                timingMeanMs = 0.0,
                timingStdMs = 0.0,
                completion = 0.25,
                confidence = 0.35,
                primaryIssue = lowConfIssue,
                issues = listOf(lowConfIssue)
            )
        }

        // 加权准确率：高置信 1.0、弱起音 0.5，避免把闷弦误弹过滤后「虚高自嗨」
        val weightOf: (ScoredChordEvent) -> Double = { if (it.confidence >= 0.60) 1.0 else 0.5 }
        val totalWeight = valid.sumOf(weightOf)
        val hitWeight = valid.sumOf { if (it.detectedChord == it.targetChord) weightOf(it) else 0.0 }
        val accuracy = if (totalWeight > 0.0) hitWeight / totalWeight else 0.0
        val avgConf = valid.map { it.confidence }.average()
        val changeEvents = valid.filter { it.changeLatencyMs > 0 && !it.prevChord.isNullOrEmpty() && it.prevChord != it.targetChord }
        val avgChangeMs = if (changeEvents.isNotEmpty()) changeEvents.map { it.changeLatencyMs }.average().roundToInt() else 650

        val calibratedOffsets = valid.map { (it.rawOffsetMs - calibration.roundTripLatencyMs).toDouble() }
        val timingMean = calibratedOffsets.average()
        val timingStd = sqrt(calibratedOffsets.map { (it - timingMean).pow(2) }.average())

        val totalExpected = (section.barEnd - section.barStart + 1).coerceAtLeast(1)
        val completion = (valid.map { it.bar }.distinct().size.toDouble() / totalExpected).coerceIn(0.2, 1.0)

        val issues = ArrayList<PracticeIssue>()

        // 0. 闷弦/按不实占比过高：最底层的问题，优先给出针对性处方（已降权计入准确率）
        val weakRatio = if (valid.isEmpty()) 0.0 else weakOnset.size.toDouble() / valid.size
        if (weakOnset.size >= 2 && weakRatio >= 0.45) {
            val fretBpm = (song.bpm * bpmRatio * 0.6).toInt().coerceIn(44, 72)
            issues.add(
                PracticeIssue(
                    issueCode = "WEAK_FRETTING_OR_MUTED_STRINGS",
                    bar = weakOnset.firstOrNull()?.bar,
                    title = "按弦偏闷：${weakOnset.size} 次低清晰度拨弦",
                    detail = "有 ${weakOnset.size} 次拨弦清晰度偏低（占有效拨弦 ${(weakRatio * 100).roundToInt()}%），多半是指尖没立起来、邻近弦被碰闷；已按 0.5 权重计入命中率（当前 ${(accuracy * 100).roundToInt()}%）。先放慢到 $fretBpm BPM，逐根立起指尖按实再扫。",
                    confidence = avgConf,
                    drillTitle = "放慢速度 + 立起指尖按实 1 分钟（$fretBpm BPM）",
                    drillChords = section.chords.take(2).ifEmpty { listOf("C", "G") },
                    drillBpm = fretBpm,
                    drillDurationSec = 60
                )
            )
        }

        // 1. 优先定位最慢或错误最多的换和弦对
        val transitionGroups = valid
            .filter { !it.prevChord.isNullOrEmpty() && it.prevChord != it.targetChord }
            .groupBy { "${it.prevChord}>${it.targetChord}" }
        val worstTransition = transitionGroups.entries
            .map { (pairKey, grp) ->
                val pairAcc = grp.count { it.detectedChord == it.targetChord }.toDouble() / grp.size
                val pairLat = grp.map { it.changeLatencyMs }.filter { it > 0 }.let { if (it.isEmpty()) 600.0 else it.average() }
                val severity = (1.0 - pairAcc) * 1.4 + (pairLat - 800.0).coerceAtLeast(0.0) / 1500.0
                Triple(pairKey, pairAcc, pairLat) to severity
            }
            .maxByOrNull { it.second }

        val targetDrillBpm = (song.bpm * bpmRatio * 0.8).toInt().coerceIn(48, 82)
        if (worstTransition != null && (worstTransition.first.second < 0.78 || worstTransition.first.third > 1050.0)) {
            val (pairKey, pairAcc, pairLat) = worstTransition.first
            val parts = pairKey.split(">")
            val fromCh = parts[0]
            val toCh = parts.getOrElse(1) { fromCh }
            val latSec = ((pairLat / 100.0).roundToInt() / 10.0)
            val detailText = if (pairLat > 1050.0) {
                "$fromCh → $toCh 平均换把耗时约 ${latSec}s，先单练这组交替转换 1 分钟（$targetDrillBpm BPM）。"
            } else {
                "$fromCh → $toCh 命中率 ${(pairAcc * 100).roundToInt()}%，放慢到 $targetDrillBpm BPM 专攻这组转换 1 分钟。"
            }
            issues.add(
                PracticeIssue(
                    issueCode = "SLOW_OR_INACCURATE_CHANGE",
                    bar = valid.firstOrNull { "${it.prevChord}>${it.targetChord}" == pairKey }?.bar,
                    title = "$fromCh → $toCh 换和弦还不够稳",
                    detail = detailText,
                    confidence = avgConf,
                    drillTitle = "$fromCh ⇄ $toCh 慢速换把 1 分钟（$targetDrillBpm BPM）",
                    drillChords = listOf(fromCh, toCh),
                    drillBpm = targetDrillBpm,
                    drillDurationSec = 60
                )
            )
        }

        // 2. 整体节奏抢拍/拖拍或节拍漂移
        if (abs(timingMean) > 85.0 || timingStd > 95.0) {
            val direction = if (timingMean < -85.0) "略抢拍（平均早 ${abs(timingMean).roundToInt()}ms）"
            else if (timingMean > 85.0) "略拖拍（平均晚 ${timingMean.roundToInt()}ms）"
            else "节拍波动偏大（标准差 ${timingStd.roundToInt()}ms）"
            val steadyBpm = (song.bpm * 0.6).toInt().coerceIn(48, 76)
            issues.add(
                PracticeIssue(
                    issueCode = "TIMING_DRIFT",
                    bar = null,
                    title = "节奏$direction",
                    detail = "先降速到 $steadyBpm BPM 跟着节拍器重音拍单练 1 分钟，稳住右手下扫落点。",
                    confidence = avgConf,
                    drillTitle = "稳拍跟节拍器 1 分钟（$steadyBpm BPM）",
                    drillChords = section.chords.take(2).ifEmpty { listOf("C", "G") },
                    drillBpm = steadyBpm,
                    drillDurationSec = 60
                )
            )
        }

        // 3. 单一和弦按弦命中率偏低
        val worstChord = valid.groupBy { it.targetChord }
            .mapValues { (_, grp) -> grp.count { it.detectedChord == it.targetChord }.toDouble() / grp.size }
            .minByOrNull { it.value }
        if (worstChord != null && worstChord.value < 0.72) {
            issues.add(
                PracticeIssue(
                    issueCode = "CHORD_ACCURACY_LOW",
                    bar = valid.firstOrNull { it.targetChord == worstChord.key && it.detectedChord != it.targetChord }?.bar,
                    title = "${worstChord.key} 和弦命中率 ${(worstChord.value * 100).roundToInt()}%",
                    detail = "先停下来单练 ${worstChord.key} 和弦的按弦手型，确保每根弦按实再连贯扫弦。",
                    confidence = avgConf,
                    drillTitle = "${worstChord.key} 和弦定型拨响 1 分钟（55 BPM）",
                    drillChords = listOf(worstChord.key),
                    drillBpm = 55,
                    drillDurationSec = 60
                )
            )
        }

        // 4. 全部达标：给出提速建议
        if (issues.isEmpty()) {
            val nextSpeedPct = (nextSuggestedSpeed(bpmRatio) * 100).roundToInt()
            issues.add(
                PracticeIssue(
                    issueCode = "READY_TO_LEVEL_UP",
                    bar = null,
                    title = "本段表现达标（准确率 ${(accuracy * 100).roundToInt()}%）",
                    detail = "当前和弦与节奏都已稳住！建议直接挑战 ${nextSpeedPct}% 速度，或切到下一段落继续。",
                    confidence = avgConf,
                    drillTitle = "${nextSpeedPct}% 提速冲刺 1 分钟",
                    drillChords = section.chords.take(3).ifEmpty { listOf("C", "G") },
                    drillBpm = (song.bpm * nextSuggestedSpeed(bpmRatio)).toInt().coerceIn(50, 140),
                    drillDurationSec = 60
                )
            )
        }

        val primary = issues.first()
        return PracticeAttempt(
            attemptId = attemptId,
            timestampMs = nowMs,
            songId = song.id,
            songTitle = song.title,
            arrangementId = song.id,
            sectionId = section.sectionId,
            sectionLabel = section.label,
            bpmRatio = bpmRatio,
            mode = mode,
            chordAccuracy = (accuracy * 1000.0).roundToInt() / 1000.0,
            changeLatencyMs = avgChangeMs,
            timingMeanMs = (timingMean * 10.0).roundToInt() / 10.0,
            timingStdMs = (timingStd * 10.0).roundToInt() / 10.0,
            completion = completion,
            confidence = (avgConf * 1000.0).roundToInt() / 1000.0,
            primaryIssue = primary,
            issues = listOf(primary)
        )
    }

    fun nextSuggestedSpeed(currentRatio: Double): Double {
        return when {
            currentRatio < 0.65 -> 0.75
            currentRatio < 0.80 -> 0.85
            currentRatio < 0.95 -> 1.0
            else -> 1.0
        }
    }

    fun computeStreakDays(dailyLogs: Map<String, DailyLog>, todayStr: String): Int {
        var cursor = todayStr
        val todayLog = dailyLogs[cursor]
        if (todayLog == null || todayLog.minutes <= 0) {
            cursor = addDaysToDate(todayStr, -1)
        }
        var streak = 0
        while (true) {
            val log = dailyLogs[cursor]
            if (log != null && log.minutes > 0) {
                streak++
                cursor = addDaysToDate(cursor, -1)
            } else {
                break
            }
        }
        return streak
    }

    @JvmOverloads
    fun generateWeeklyReport(
        state: LearnerState,
        nowMs: Long,
        tz: TimeZone = TimeZone.getDefault()
    ): WeeklyReport {
        val todayStr = formatLocalDate(nowMs, tz)
        val weekDates = (0..6).map { addDaysToLocalDate(todayStr, -it, tz) }.toSet()
        val startStr = addDaysToLocalDate(todayStr, -6, tz)
        val weekStartMs = parseLocalDate(startStr, tz) ?: (nowMs - 7 * DAY_MS)

        val weekLogs = state.dailyLogs.values.filter { it.date in weekDates }
        val totalMinutes = weekLogs.sumOf { it.minutes }
        val activeDays = weekLogs.count { it.minutes > 0 }
        val streak = computeStreakDays(state.dailyLogs, todayStr)

        val weekSessions = state.sessions.filter { it.startedAtMs >= weekStartMs }
        val weekAttempts = weekSessions.flatMap { it.attempts }

        val newlyMastered = state.skills.values
            .filter {
                it.lastPracticedAtMs >= weekStartMs &&
                    (it.stage == SkillStage.OK || it.stage == SkillStage.MASTERED)
            }
            .sortedByDescending { it.mastery }
            .map { displaySkillName(it.skillId) }

        val songsPracticed = weekAttempts.map { it.songTitle }.distinct()
        val songsCompleted = weekAttempts
            .filter { it.completion >= 0.8 && it.chordAccuracy >= 0.8 }
            .map { it.songTitle }
            .distinct()

        // 统计最大进步项：对比同一曲目或整体早期 vs 近期换和弦延迟或准确率
        val bestImprovementText = computeBestImprovement(weekAttempts, state.skills)

        val nextWeekPlan = buildNextWeekPlan(state, nowMs)
        val narrative = if (totalMinutes <= 0 && weekAttempts.isEmpty()) {
            "本周还没有记录到练琴时长，先从调音后弹 5 分钟《送别》或《康定情歌》开始吧！"
        } else {
            "过去 7 天共练琴 $totalMinutes 分钟（活跃 $activeDays 天，连续打卡 $streak 天），" +
                if (newlyMastered.isNotEmpty()) "新掌握或巩固了 ${newlyMastered.take(3).joinToString("、")}。"
                else "已完成 ${weekAttempts.size} 次分段实测。"
        }

        return WeeklyReport(
            periodLabel = "$startStr ~ $todayStr",
            totalMinutes = totalMinutes,
            activeDays = activeDays,
            streakDays = streak,
            sessionsCount = weekSessions.size,
            newlyMasteredSkills = newlyMastered,
            bestImprovementText = bestImprovementText,
            songsPracticed = songsPracticed,
            songsCompleted = songsCompleted,
            nextWeekPlan = nextWeekPlan,
            narrativeSummary = narrative
        )
    }

    private fun computeBestImprovement(
        attempts: List<PracticeAttempt>,
        skills: Map<String, SkillState>
    ): String {
        val valid = attempts.filter { it.confidence >= 0.60 }.sortedBy { it.timestampMs }
        if (valid.size >= 2) {
            val first = valid.first()
            val last = valid.last()
            if (first.changeLatencyMs > 0 && last.changeLatencyMs > 0 && first.changeLatencyMs - last.changeLatencyMs >= 120) {
                val fSec = (first.changeLatencyMs / 100.0).roundToInt() / 10.0
                val lSec = (last.changeLatencyMs / 100.0).roundToInt() / 10.0
                return "换和弦响应速度从 ${fSec}s 提升到 ${lSec}s"
            }
            if (last.chordAccuracy - first.chordAccuracy >= 0.08) {
                val fPct = (first.chordAccuracy * 100).roundToInt()
                val lPct = (last.chordAccuracy * 100).roundToInt()
                return "分段命中率从 $fPct% 提升到 $lPct%"
            }
        }
        val bestSkill = skills.values
            .filter { it.stage != SkillStage.UNSEEN }
            .maxByOrNull { it.mastery }
        return if (bestSkill != null) {
            "${displaySkillName(bestSkill.skillId)} 掌握度达到 ${(bestSkill.mastery * 100).roundToInt()}%"
        } else {
            "等待首次完整分段测评分"
        }
    }

    private fun buildNextWeekPlan(state: LearnerState, nowMs: Long): List<String> {
        val plan = ArrayList<String>(3)
        // 到期复习按遗忘衰减排序：越久没练、有效掌握度越低的越优先巩固
        val due = rankDueReviewsByForgetting(state.skills.values, nowMs)
        if (due.isNotEmpty()) {
            plan.add("复习到期的 ${due.take(2).joinToString("、") { displaySkillName(it.skillId) }}，巩固间隔记忆")
        }
        val learning = state.skills.values
            .filter { it.stage == SkillStage.LEARNING }
            .sortedBy { it.mastery }
            .firstOrNull()
        if (learning != null) {
            plan.add("重点把 ${displaySkillName(learning.skillId)} 从在练推进到「会了」（≥60%）")
        } else {
            plan.add("每天完成 1 次 10 分钟慢速跟弹 + 1 分钟换和弦专项")
        }
        state.resumePointer?.let { rp ->
            plan.add("将《${rp.songTitle}》${rp.sectionLabel}从 ${(rp.lastBpmRatio * 100).roundToInt()}% 提速到 ${(rp.nextSuggestedBpmRatio * 100).roundToInt()}%")
        } ?: plan.add("挑 1 首新歌尝试「等你模式」全段零失误通关")
        return plan.take(3)
    }
}
