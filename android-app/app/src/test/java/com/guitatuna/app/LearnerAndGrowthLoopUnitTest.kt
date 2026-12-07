package com.guitatuna.app

import com.guitatuna.app.core.ChordDetectorEngine
import com.guitatuna.app.core.OnlineScoreFollower
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.data.SongStems
import com.guitatuna.app.data.TabEvent
import com.guitatuna.app.data.TabMeasure
import com.guitatuna.app.data.TabNote
import com.guitatuna.app.learner.DailyLog
import com.guitatuna.app.learner.DeviceCalibration
import com.guitatuna.app.learner.LearnerEngine
import com.guitatuna.app.learner.LearnerProfile
import com.guitatuna.app.learner.LearnerSerializer
import com.guitatuna.app.learner.LearnerState
import com.guitatuna.app.learner.PracticeMode
import com.guitatuna.app.learner.RecommendationSlot
import com.guitatuna.app.learner.ResumePointer
import com.guitatuna.app.learner.ScoredChordEvent
import com.guitatuna.app.learner.SelfLevel
import com.guitatuna.app.learner.SkillStage
import com.guitatuna.app.learner.SkillState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

class LearnerAndGrowthLoopUnitTest {

    private fun makeTestSong(
        id: String,
        title: String,
        key: String,
        chords: List<String>,
        difficultyLabel: String = "新手必练",
        hasBarre: Boolean = false,
        capo: Int = 0
    ): SongItem {
        val measures = chords.mapIndexed { idx, ch ->
            TabMeasure(
                events = listOf(
                    TabEvent(idx + 1, 1.0, 4.0, listOf(TabNote(5, 3)), ch, "↓", "")
                )
            )
        }
        return SongItem(
            id = id,
            title = title,
            artist = "传统公版",
            category = "经典金曲",
            license = "Public Domain",
            instrument = "guitar",
            tuningId = "guitar_standard",
            arrangedKey = key,
            capo = capo,
            bpm = 80,
            timeSignature = "4/4",
            beatsPerBar = 4,
            difficultyLabel = difficultyLabel,
            hasBarre = hasBarre,
            chords = chords,
            simplifiedChords = chords.map { if (it == "F") "Fmaj7" else if (it == "Bm") "Bm7" else it },
            tags = listOf("弹唱", "经典金曲"),
            summary = "测试曲目",
            chordPro = "{section: 主歌}\n[C]测试歌词",
            totalMs = measures.size * 3000L,
            tabMeasures = measures,
            stems = SongStems(emptyList(), emptyList(), emptyList(), emptyList())
        )
    }

    @Test
    fun testMasteryUpdateConfidenceGatingAndSpacedRepetition() {
        val dayMs = 86_400_000L
        val t0 = 1_765_000_000_000L

        // 1. 低置信证据 (< 0.55) 不入账
        val ignored = LearnerEngine.updateSkillState(
            current = null,
            skillId = "chord:C",
            result = 1.0,
            confidence = 0.40,
            isSelfReport = false,
            nowMs = t0,
            dateStr = "2026-12-01"
        )
        assertEquals(0.0, ignored.mastery, 1e-6)
        assertEquals(SkillStage.UNSEEN, ignored.stage)

        // 2. 自报“我会了”属于弱证据（k 减半）
        val selfRep = LearnerEngine.updateSkillState(
            current = null,
            skillId = "chord:C",
            result = 1.0,
            confidence = 0.80,
            isSelfReport = true,
            nowMs = t0,
            dateStr = "2026-12-01"
        )
        val measuredFirst = LearnerEngine.updateSkillState(
            current = null,
            skillId = "chord:C",
            result = 1.0,
            confidence = 0.80,
            isSelfReport = false,
            nowMs = t0,
            dateStr = "2026-12-01"
        )
        assertTrue("Self-report mastery ${selfRep.mastery} must be smaller than measured ${measuredFirst.mastery}", selfRep.mastery < measuredFirst.mastery)

        // 3. 仅在同一天练到 >=0.85，不能直接升到 MASTERED，必须满足 >=3 个不同日期
        var st = SkillState("chord:C", mastery = 0.80, stage = SkillStage.OK, distinctDays = setOf("2026-12-01"))
        st = LearnerEngine.updateSkillState(st, "chord:C", 1.0, 0.95, false, t0 + 10_000L, "2026-12-01")
        assertTrue(st.mastery >= 0.85)
        assertEquals("Same-day high mastery stays OK until 3 distinct days", SkillStage.OK, st.stage)

        st = LearnerEngine.updateSkillState(st, "chord:C", 1.0, 0.95, false, t0 + dayMs, "2026-12-02")
        assertEquals(SkillStage.OK, st.stage)
        assertEquals(2, st.reviewStep)
        assertEquals(t0 + dayMs + 7 * dayMs, st.nextReviewAtMs)
    }

    @Test
    fun testMasteryThreeDistinctDaysUnlocksMasteredAndSpacedIntervals() {
        val dayMs = 86_400_000L
        val t0 = 1_765_000_000_000L
        var st: SkillState? = SkillState(
            skillId = "chord:Am",
            mastery = 0.82,
            stage = SkillStage.OK,
            distinctDays = setOf("2026-12-01", "2026-12-02"),
            reviewStep = 0
        )
        st = LearnerEngine.updateSkillState(st, "chord:Am", 1.0, 0.95, false, t0, "2026-12-03")
        assertTrue(st.mastery >= 0.85)
        assertEquals(3, st.distinctDays.size)
        assertEquals(SkillStage.MASTERED, st.stage)
        assertEquals(1, st.reviewStep)
        assertEquals(t0 + 3 * dayMs, st.nextReviewAtMs)

        // 再练达标一次 -> reviewStep=2 (7天)
        val st2 = LearnerEngine.updateSkillState(st, "chord:Am", 0.95, 0.95, false, t0 + dayMs, "2026-12-04")
        assertEquals(2, st2.reviewStep)
        assertEquals(t0 + dayMs + 7 * dayMs, st2.nextReviewAtMs)

        // 再练达标一次 -> reviewStep=3 (14天)
        val st3 = LearnerEngine.updateSkillState(st2, "chord:Am", 0.95, 0.95, false, t0 + 2 * dayMs, "2026-12-05")
        assertEquals(3, st3.reviewStep)
        assertEquals(t0 + 2 * dayMs + 14 * dayMs, st3.nextReviewAtMs)
    }

    @Test
    fun testAdaptiveArrangementCapoAndSimplifySearch() {
        // 歌曲需要 D, A, Bm, G，但用户只会 C, G, Am, Em, Fmaj7；若降 2 半音（变调夹 2 品）+ 免横按：
        // D->C, A->G, Bm->Am, G->F->Fmaj7，陌生和弦从 3 个直接降为 0 个！
        val song = makeTestSong(
            id = "test_d_song",
            title = "测试 D 调歌",
            key = "D",
            chords = listOf("D", "A", "Bm", "G"),
            hasBarre = true
        )
        val known = setOf("C", "G", "Am", "Em", "Fmaj7")
        val adapted = LearnerEngine.findBestArrangement(song, known, allowCapoSearch = true)
        assertEquals(2, adapted.capo)
        assertEquals(-2, adapted.transposeSemitones)
        assertTrue(adapted.simplifyBarre)
        assertTrue(adapted.missingSkills.isEmpty())
        assertNotNull(adapted.adaptationReason)
    }

    @Test
    fun testRecommendationEngineFixedThreeCardsAndColdStart() {
        val songs = listOf(
            makeTestSong("pd_kangdingqingge", "康定情歌", "C", listOf("Am", "Dm", "Em"), "新手必练"),
            makeTestSong("pd_songbie", "送别", "C", listOf("C", "G", "Fmaj7", "Am", "Em"), "新手必练"),
            makeTestSong("pd_honghegu", "红河谷", "G", listOf("G", "C", "D7"), "新手必练"),
            makeTestSong("pd_canon_full", "卡农", "C", listOf("C", "G", "Am", "Em", "Fmaj7", "Dm"), "进阶热歌", capo = 2)
        )

        // 冷启动零基础
        val coldProfile = LearnerProfile(learnerId = "ds_1", selfLevel = SelfLevel.BEGINNER)
        val coldRecs = LearnerEngine.recommendTop3(songs, coldProfile, emptyMap())
        assertEquals(3, coldRecs.size)
        assertEquals(RecommendationSlot.PLAY_NOW, coldRecs[0].slotType)
        assertEquals(RecommendationSlot.LEARN_ONE, coldRecs[1].slotType)
        assertEquals(RecommendationSlot.PREFERENCE_HOT, coldRecs[2].slotType)
        assertEquals(3, coldRecs.map { it.song.id }.distinct().size)
        assertTrue("Cold start PLAY_NOW should have <= 3 chords", coldRecs[0].arrangement.chords.size <= 3)

        // 掌握 Am, Dm, Em, C, G 时，送别缺 Fmaj7 (1个)，可解锁
        val known = mapOf(
            "chord:Am" to SkillState("chord:Am", 0.75, SkillStage.OK),
            "chord:Dm" to SkillState("chord:Dm", 0.75, SkillStage.OK),
            "chord:Em" to SkillState("chord:Em", 0.75, SkillStage.OK),
            "chord:C" to SkillState("chord:C", 0.75, SkillStage.OK),
            "chord:G" to SkillState("chord:G", 0.75, SkillStage.OK)
        )
        val recs = LearnerEngine.recommendTop3(songs, coldProfile.copy(selfLevel = SelfLevel.FEW_CHORDS), known)
        assertEquals(3, recs.size)
        assertEquals("pd_kangdingqingge", recs[0].song.id)
        assertEquals(RecommendationSlot.LEARN_ONE, recs[1].slotType)
        assertNotNull(recs[1].missingChord)
    }

    @Test
    fun testScoreAwareChordVerificationAndLatencyCompensation() {
        val sr = 22050
        val templates = mapOf(
            "C" to doubleArrayOf(0.5774, 0.0, 0.0, 0.0, 0.5774, 0.0, 0.0, 0.5774, 0.0, 0.0, 0.0, 0.0),
            "Am" to doubleArrayOf(0.5774, 0.0, 0.0, 0.0, 0.5774, 0.0, 0.0, 0.0, 0.0, 0.5774, 0.0, 0.0),
            "G" to doubleArrayOf(0.0, 0.0, 0.5774, 0.0, 0.0, 0.0, 0.0, 0.5774, 0.0, 0.0, 0.0, 0.5774)
        )

        // 合成 C 和弦 (C3=130.81, E3=164.81, G3=196.00, C4=261.63, E4=329.63)
        val cMidis = listOf(130.81, 164.81, 196.00, 261.63, 329.63)
        val pcmC = ShortArray(2048) { i ->
            val t = i.toDouble() / sr
            val sum = cMidis.sumOf { f -> 0.16 * sin(2 * PI * f * t) }
            (sum * 26000.0).roundToInt().coerceIn(-32767, 32767).toShort()
        }

        // rawBeatOffsetMs = +95ms，但设备延迟为 80ms -> 补偿后为 +15ms -> PERFECT!
        val resC = ChordDetectorEngine.verifyTargetChord(
            pcmC, pcmC.size, sr, listOf("C", "Am", "G"), templates,
            "C", 95, 80, 0.0
        )
        assertFalse(resC.silent)
        assertEquals("C", resC.detectedChord)
        assertTrue(resC.targetMatched)
        assertTrue(resC.confidence >= 0.65)
        assertEquals(15, resC.calibratedOffsetMs)
        assertEquals("PERFECT", resC.timingTag)

        // 静音拒识
        val silentPcm = ShortArray(2048) { 0 }
        val resSilent = ChordDetectorEngine.verifyTargetChord(
            silentPcm, silentPcm.size, sr, listOf("C", "Am", "G"), templates,
            "C", 0, 80, 0.0
        )
        assertTrue(resSilent.silent)
        assertFalse(resSilent.targetMatched)
    }

    @Test
    fun testSinglePointDiagnosisAndOneMinuteDrillPrescription() {
        val song = makeTestSong("pd_songbie", "送别", "C", listOf("C", "G", "Fmaj7", "Am"))
        val sec = LearnerEngine.extractSections(song, emptyMap()).first()
        val cal = DeviceCalibration(inputLatencyMs = 45, outputLatencyMs = 35, isCalibrated = true)

        // 1. 有效事件不足 -> 触发低置信兜底，不乱下诊断
        val lowEvents = listOf(
            ScoredChordEvent(1, "C", null, "C", 0.42, 80, 500)
        )
        val lowAttempt = LearnerEngine.diagnoseAttempt(lowEvents, song, sec, 0.75, PracticeMode.SLOW, cal, 1_765_000_000_000L)
        assertEquals("LOW_CONFIDENCE_CAPTURE", lowAttempt.primaryIssue?.issueCode)

        // 2. C -> G 换把明显偏慢 (1650ms) 且命中率低 -> 应精准输出单一主问题 + 1分钟 C⇄G 处方
        val slowChangeEvents = listOf(
            ScoredChordEvent(1, "C", null, "C", 0.88, 85, 500),
            ScoredChordEvent(2, "G", "C", "C", 0.84, 90, 1650),
            ScoredChordEvent(3, "G", "C", "G", 0.85, 80, 1500),
            ScoredChordEvent(4, "Am", "G", "Am", 0.90, 75, 520)
        )
        val attempt = LearnerEngine.diagnoseAttempt(slowChangeEvents, song, sec, 0.75, PracticeMode.SLOW, cal, 1_765_000_000_000L)
        assertEquals(1, attempt.issues.size)
        assertEquals("SLOW_OR_INACCURATE_CHANGE", attempt.primaryIssue?.issueCode)
        assertTrue(attempt.primaryIssue!!.drillChords.containsAll(listOf("C", "G")))
        assertEquals(60, attempt.primaryIssue!!.drillDurationSec)
    }

    @Test
    fun testOnlineScoreFollowerWaitModeProgression() {
        val song = makeTestSong("pd_kd", "康定情歌", "C", listOf("Am", "Dm", "Em"))
        val sec = LearnerEngine.extractSections(song, emptyMap()).first()
        val follower = OnlineScoreFollower.buildForSection(song, sec, 0, false, "C")
        assertEquals(3, follower.steps.size)
        assertEquals("Am", follower.currentStep()?.expectedChord)

        // 弹错和弦不推进
        val wrong = ChordDetectorEngine.VerifiedChordResult(false, true, "C", false, 0.85, 0.3, "PERFECT", 0, 0.05)
        val resWrong = follower.onVerifiedChord(wrong, nowMs = 1000L, minHoldMs = 0L)
        assertFalse(resWrong.advanced)
        assertEquals(0, follower.currentStepIndex)

        // 依次弹准 Am -> Dm -> Em
        val okAm = ChordDetectorEngine.VerifiedChordResult(false, true, "Am", true, 0.88, 0.3, "PERFECT", 10, 0.05)
        val res1 = follower.onVerifiedChord(okAm, nowMs = 1500L, minHoldMs = 0L)
        assertTrue(res1.advanced)
        assertEquals("Dm", res1.currentTargetChord)

        val okDm = ChordDetectorEngine.VerifiedChordResult(false, true, "Dm", true, 0.88, 0.3, "PERFECT", 5, 0.05)
        val res2 = follower.onVerifiedChord(okDm, nowMs = 2400L, minHoldMs = 0L)
        assertTrue(res2.advanced)
        assertEquals("Em", res2.currentTargetChord)

        val okEm = ChordDetectorEngine.VerifiedChordResult(false, true, "Em", true, 0.90, 0.3, "PERFECT", -5, 0.05)
        val res3 = follower.onVerifiedChord(okEm, nowMs = 3100L, minHoldMs = 0L)
        assertTrue(res3.advanced)
        assertTrue(res3.completed)
        assertEquals(3, follower.events().size)
    }

    @Test
    fun testWeeklyReportDerivationAndStreakCalculation() {
        val nowMs = LearnerEngine.parseDateUtc8("2026-12-07")!! + 12 * 3600_000L
        val daily = mapOf(
            "2026-12-05" to DailyLog("2026-12-05", 12, 1, true),
            "2026-12-06" to DailyLog("2026-12-06", 15, 2, true),
            "2026-12-07" to DailyLog("2026-12-07", 18, 1, true)
        )
        val state = LearnerState(
            profile = LearnerProfile(learnerId = "ds_test", selfLevel = SelfLevel.FEW_CHORDS),
            skills = mapOf(
                "chord:C" to SkillState("chord:C", 0.78, SkillStage.OK, 3, setOf("2026-12-05", "2026-12-07"), nowMs - 1000L)
            ),
            dailyLogs = daily,
            resumePointer = ResumePointer("pd_songbie", "送别", "pd_songbie", "sec_main", "主歌段", 0.75, 0.85, PracticeMode.SLOW, 0, false, nowMs)
        )

        val report = LearnerEngine.generateWeeklyReport(state, nowMs)
        assertEquals(45, report.totalMinutes)
        assertEquals(3, report.activeDays)
        assertEquals(3, report.streakDays)
        assertTrue(report.newlyMasteredSkills.any { it.contains("C") })
        assertTrue(report.nextWeekPlan.isNotEmpty())
    }

    @Test
    fun testLearnerSerializerRoundTrip() {
        val original = LearnerState(
            profile = LearnerProfile(
                learnerId = "ds_abc123",
                instrument = "guitar",
                selfLevel = SelfLevel.FEW_CHORDS,
                goals = listOf("弹唱", "指弹"),
                weeklyTargetMinutes = 90,
                handedness = "right",
                targetSongId = "pd_songbie",
                createdAtMs = 1765000000000L,
                reminderEnabled = true,
                onboardingAnswered = true
            ),
            skills = mapOf(
                "chord:C" to SkillState(
                    skillId = "chord:C",
                    mastery = 0.72,
                    stage = SkillStage.OK,
                    evidenceCount = 4,
                    distinctDays = setOf("2026-12-06", "2026-12-07"),
                    lastPracticedAtMs = 1765000050000L,
                    nextReviewAtMs = 1765259250000L,
                    reviewStep = 1,
                    bestChangeMs = 680,
                    accuracy = 0.9,
                    timingStdMs = 42.5
                )
            ),
            resumePointer = ResumePointer(
                songId = "pd_songbie",
                songTitle = "送别 (长亭外\"古道边\")",
                arrangementId = "pd_songbie_c0_s0",
                sectionId = "sec_verse",
                sectionLabel = "主歌段",
                lastBpmRatio = 0.75,
                nextSuggestedBpmRatio = 0.85,
                lastMode = PracticeMode.WAIT,
                transposeSemitones = -2,
                simplifyBarre = true,
                updatedAtMs = 1765000090000L
            ),
            dailyLogs = mapOf(
                "2026-12-07" to DailyLog("2026-12-07", 20, 2, true)
            ),
            calibration = DeviceCalibration(
                inputLatencyMs = 48,
                outputLatencyMs = 36,
                audioRoute = "speaker",
                micGainProfile = 1.0,
                calibratedAtMs = 1765000010000L,
                isCalibrated = true
            )
        )

        val json = LearnerSerializer.toJson(original)
        val decoded = LearnerSerializer.fromJson(json)
        assertEquals(original, decoded)
    }
}
