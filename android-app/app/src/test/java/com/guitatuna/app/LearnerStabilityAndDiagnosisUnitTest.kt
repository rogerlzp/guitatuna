package com.guitatuna.app

import com.guitatuna.app.data.SongItem
import com.guitatuna.app.data.SongStems
import com.guitatuna.app.data.TabEvent
import com.guitatuna.app.data.TabMeasure
import com.guitatuna.app.data.TabNote
import com.guitatuna.app.learner.DeviceCalibration
import com.guitatuna.app.learner.LearnerEngine
import com.guitatuna.app.learner.PracticeMode
import com.guitatuna.app.learner.ScoredChordEvent
import com.guitatuna.app.learner.SkillStage
import com.guitatuna.app.learner.SkillState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ROI Batch 1 · 学习自适应模型升级：
 * 诊断幸存者偏差修复 + 难度/稳定性感知的间隔复习 + 遗忘曲线衰减。
 */
class LearnerStabilityAndDiagnosisUnitTest {

    private val dayMs = 86_400_000L
    private val now = 1_765_000_000_000L

    private fun makeTestSong(): SongItem {
        val chords = listOf("C", "G")
        val measures = chords.mapIndexed { idx, ch ->
            TabMeasure(
                events = listOf(
                    TabEvent(idx + 1, 1.0, 4.0, listOf(TabNote(5, 3)), ch, "↓", "")
                )
            )
        }
        return SongItem(
            id = "pd_stability_test",
            title = "稳定性测试曲",
            artist = "传统公版",
            category = "经典金曲",
            license = "Public Domain",
            instrument = "guitar",
            tuningId = "guitar_standard",
            arrangedKey = "C",
            capo = 0,
            bpm = 80,
            timeSignature = "4/4",
            beatsPerBar = 4,
            difficultyLabel = "新手必练",
            hasBarre = false,
            chords = chords,
            simplifiedChords = chords,
            tags = listOf("弹唱"),
            summary = "测试曲目",
            chordPro = "{section: 主歌}\n[C]测试歌词",
            totalMs = measures.size * 3000L,
            tabMeasures = measures,
            stems = SongStems(emptyList(), emptyList(), emptyList(), emptyList())
        )
    }

    private fun ev(
        bar: Int,
        target: String,
        detected: String,
        confidence: Double,
        prev: String? = null,
        rawOffsetMs: Int = 80,
        changeLatencyMs: Int = 500
    ) = ScoredChordEvent(bar, target, prev, detected, confidence, rawOffsetMs, changeLatencyMs)

    private fun diagnose(events: List<ScoredChordEvent>) = LearnerEngine.diagnoseAttempt(
        events = events,
        song = makeTestSong(),
        section = LearnerEngine.extractSections(makeTestSong(), emptyMap()).first(),
        bpmRatio = 0.75,
        mode = PracticeMode.SLOW,
        calibration = DeviceCalibration(inputLatencyMs = 45, outputLatencyMs = 35),
        nowMs = now
    )

    // ---------------- 遗忘曲线衰减 ----------------

    @Test
    fun testEffectiveMasteryIsNoOpBeforeDueOrWithoutDueDate() {
        val skill = SkillState("chord:C", 0.90, SkillStage.MASTERED, nextReviewAtMs = now + 3 * dayMs)
        assertEquals(0.90, LearnerEngine.computeEffectiveMastery(skill, now), 1e-9)
        assertEquals(0.90, LearnerEngine.computeEffectiveMastery(skill, now - 5 * dayMs), 1e-9)

        val noDue = skill.copy(nextReviewAtMs = 0L)
        assertEquals(0.90, LearnerEngine.computeEffectiveMastery(noDue, now + 60 * dayMs), 1e-9)
    }

    @Test
    fun testEffectiveMasteryDecaysSmoothlyAndNeverBelowFloor() {
        val due = now - 1000L
        val skill = SkillState("chord:G", 0.90, SkillStage.MASTERED, nextReviewAtMs = due)

        val at0 = LearnerEngine.computeEffectiveMastery(skill, due)
        val at7 = LearnerEngine.computeEffectiveMastery(skill, due + 7 * dayMs)
        val at30 = LearnerEngine.computeEffectiveMastery(skill, due + 30 * dayMs)
        val at365 = LearnerEngine.computeEffectiveMastery(skill, due + 365 * dayMs)

        assertTrue("刚到期应几乎无衰减: $at0", at0 <= 0.90 && at0 > 0.89)
        assertTrue("7 天后应温和回落: $at7", at7 < at0 && at7 > 0.35 * 0.90)
        assertTrue("30 天应低于 7 天: $at30", at30 < at7)
        assertEquals("长期未练应收敛到 0.35*mastery 下限", 0.35 * 0.90, at365, 1e-3)
        assertTrue("不得低于下限", at365 >= 0.35 * 0.90 - 1e-9)
    }

    @Test
    fun testForgettingRankingPutsMostForgottenDueSkillFirst() {
        val mostForgotten = SkillState("chord:A", 0.90, SkillStage.MASTERED, nextReviewAtMs = now - 40 * dayMs)
        val recentlyDue = SkillState("chord:B", 0.90, SkillStage.MASTERED, nextReviewAtMs = now - 2 * dayMs)
        val notDue = SkillState("chord:C", 0.90, SkillStage.MASTERED, nextReviewAtMs = now + 2 * dayMs)
        val unseen = SkillState("chord:D", 0.90, SkillStage.UNSEEN, nextReviewAtMs = now - 100 * dayMs)

        val ranked = LearnerEngine.rankDueReviewsByForgetting(
            listOf(recentlyDue, unseen, notDue, mostForgotten), now
        )
        assertEquals(listOf("chord:A", "chord:B"), ranked.map { it.skillId })
    }

    // ---------------- 稳定间隔扩展 / 退化回退 ----------------

    @Test
    fun testTopStepStableMasteryExtendsIntervalTo21To28Days() {
        val stable = SkillState(
            skillId = "chord:C",
            mastery = 0.94,
            stage = SkillStage.MASTERED,
            evidenceCount = 10,
            distinctDays = setOf("d1", "d2", "d3"),
            reviewStep = 3,
            nextReviewAtMs = now
        )
        val practicedAt = now + dayMs
        val updated = LearnerEngine.updateSkillState(
            stable, "chord:C", 0.93, 0.90, false, practicedAt, "d4"
        )
        assertEquals(3, updated.reviewStep)
        val intervalDays = ((updated.nextReviewAtMs - practicedAt) / dayMs).toInt()
        assertTrue("稳定熟练应扩展间隔到 21~28 天，实际 $intervalDays", intervalDays in 21..28)

        val veryStable = stable.copy(mastery = 0.99, evidenceCount = 20)
        val updated2 = LearnerEngine.updateSkillState(
            veryStable, "chord:C", 0.99, 0.90, false, practicedAt, "d4"
        )
        val interval2 = ((updated2.nextReviewAtMs - practicedAt) / dayMs).toInt()
        assertTrue("极稳定技能应逼近 28 天，实际 $interval2", interval2 in 27..28)
    }

    @Test
    fun testDegradationFallsBackAndBlocksStableExtension() {
        val base = SkillState(
            skillId = "change:C>G",
            mastery = 0.95,
            stage = SkillStage.MASTERED,
            evidenceCount = 12,
            distinctDays = setOf("d1", "d2", "d3"),
            reviewStep = 3,
            nextReviewAtMs = now
        )
        val practicedAt = now + dayMs

        val accDown = LearnerEngine.updateSkillState(
            base, "change:C>G", 0.80, 0.90, false, practicedAt, "d4", accuracy = 0.55
        )
        assertEquals("准确率退化应回退档位", 2, accDown.reviewStep)
        assertEquals(7 * dayMs, accDown.nextReviewAtMs - practicedAt)

        val slowChange = LearnerEngine.updateSkillState(
            base, "change:C>G", 0.85, 0.90, false, practicedAt, "d4", changeLatencyMs = 1300
        )
        assertEquals("换把明显超时应回退档位", 2, slowChange.reviewStep)
        assertEquals(7 * dayMs, slowChange.nextReviewAtMs - practicedAt)

        val mildLatency = LearnerEngine.updateSkillState(
            base, "change:C>G", 0.90, 0.90, false, practicedAt, "d4", changeLatencyMs = 900
        )
        assertEquals("轻度延迟不回退档位", 3, mildLatency.reviewStep)
        assertEquals("轻度延迟不可扩展间隔，应保持 14 天", 14 * dayMs, mildLatency.nextReviewAtMs - practicedAt)

        val failed = LearnerEngine.updateSkillState(
            base, "change:C>G", 0.30, 0.90, false, practicedAt, "d4"
        )
        assertEquals("不达标应重置到第 1 档", 0, failed.reviewStep)
        assertEquals(dayMs, failed.nextReviewAtMs - practicedAt)
    }

    @Test
    fun testFirstThreeReviewIntervalsRemain1Days3Days7DaysAnd14Days() {
        var st = SkillState("chord:Em", 0.60, SkillStage.OK, distinctDays = setOf("d0"), reviewStep = 0)
        st = LearnerEngine.updateSkillState(st, "chord:Em", 0.80, 0.90, false, now, "d1")
        assertEquals(1, st.reviewStep)
        assertEquals(3 * dayMs, st.nextReviewAtMs - now)

        st = LearnerEngine.updateSkillState(st, "chord:Em", 0.80, 0.90, false, now + dayMs, "d2")
        assertEquals(2, st.reviewStep)
        assertEquals(7 * dayMs, st.nextReviewAtMs - (now + dayMs))

        st = LearnerEngine.updateSkillState(st, "chord:Em", 0.80, 0.90, false, now + 2 * dayMs, "d3")
        assertEquals(3, st.reviewStep)
        assertEquals(14 * dayMs, st.nextReviewAtMs - (now + 2 * dayMs))
    }

    // ---------------- 诊断幸存者偏差 ----------------

    @Test
    fun testLowConfidenceFallbackRequiresBothEvidenceTypesInsufficient() {
        val oneWeak = diagnose(listOf(ev(1, "C", "C", 0.42)))
        assertEquals("LOW_CONFIDENCE_CAPTURE", oneWeak.primaryIssue?.issueCode)

        val twoWeak = diagnose(listOf(ev(1, "C", "C", 0.50), ev(2, "G", "G", 0.52)))
        assertFalse(
            "两条弱起音已足够，不应再误报拾音不足",
            twoWeak.primaryIssue?.issueCode == "LOW_CONFIDENCE_CAPTURE"
        )
    }

    @Test
    fun testWeakOnsetsAreDownweightedInsteadOfDiscarded() {
        val attempt = diagnose(
            listOf(
                ev(1, "C", "C", 0.88),
                ev(2, "C", "C", 0.82),
                ev(3, "C", "Am", 0.50),
                ev(4, "C", "Am", 0.48),
                ev(5, "C", "G", 0.52)
            )
        )

        val issue = attempt.primaryIssue!!
        assertEquals("WEAK_FRETTING_OR_MUTED_STRINGS", issue.issueCode)
        assertEquals(60, issue.drillDurationSec)
        assertTrue("处方应包含立起指尖按实指引", issue.drillTitle.contains("立起指尖") || issue.detail.contains("立起指尖"))

        // 高置信全命中会给出 100%，但 3 条闷弦误弹按 0.5 降权后应为 2 / 3.5 ≈ 0.571
        assertEquals(2.0 / 3.5, attempt.chordAccuracy, 1e-3)
        assertTrue("降权后准确率应显著低于虚高的 100%", attempt.chordAccuracy < 0.70)
    }

    @Test
    fun testHighMutedRatioStillTriggersFrettingPrescriptionWhenHitsLookPerfect() {
        val attempt = diagnose(
            listOf(
                ev(1, "G", "G", 0.90),
                ev(2, "G", "G", 0.88),
                ev(3, "G", "G", 0.50),
                ev(4, "G", "G", 0.52),
                ev(5, "G", "G", 0.48)
            )
        )

        assertEquals(1.0, attempt.chordAccuracy, 1e-6)
        val issue = attempt.primaryIssue!!
        assertEquals("WEAK_FRETTING_OR_MUTED_STRINGS", issue.issueCode)
        assertTrue("处方速度应已放慢", issue.drillBpm in 44..72)
        assertTrue("处方应指向真实曲目和弦", issue.drillChords.isNotEmpty())
    }

    @Test
    fun testFewWeakOnsetsDoNotTriggerMutedStringDiagnosis() {
        val attempt = diagnose(
            listOf(
                ev(1, "C", "C", 0.88),
                ev(2, "C", "C", 0.84),
                ev(3, "C", "Am", 0.50)
            )
        )

        assertFalse(attempt.primaryIssue?.issueCode == "LOW_CONFIDENCE_CAPTURE")
        assertFalse(attempt.primaryIssue?.issueCode == "WEAK_FRETTING_OR_MUTED_STRINGS")
        // 1 条弱起音误弹按 0.5 降权：2 / 2.5 = 0.8
        assertEquals(0.8, attempt.chordAccuracy, 1e-3)
    }
}
