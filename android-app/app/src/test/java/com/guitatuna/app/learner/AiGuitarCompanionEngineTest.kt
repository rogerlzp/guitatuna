package com.guitatuna.app.learner

import com.guitatuna.app.data.SongItem
import com.guitatuna.app.data.SongStems
import com.guitatuna.app.data.TabEvent
import com.guitatuna.app.data.TabMeasure
import com.guitatuna.app.data.TabNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiGuitarCompanionEngineTest {

    private val nowMs = 1_765_000_000_000L // fixed deterministic timestamp

    private fun makeSong(
        id: String,
        title: String,
        chords: List<String> = listOf("C", "G", "Am", "Em"),
        difficultyLabel: String = "新手必练"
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
            arrangedKey = "C",
            capo = 0,
            bpm = 80,
            timeSignature = "4/4",
            beatsPerBar = 4,
            difficultyLabel = difficultyLabel,
            hasBarre = false,
            chords = chords,
            simplifiedChords = chords,
            tags = listOf("弹唱", "经典金曲"),
            summary = "测试曲目",
            chordPro = "{section: 主歌}\n[C]测试",
            totalMs = measures.size * 3000L,
            tabMeasures = measures,
            stems = SongStems(emptyList(), emptyList(), emptyList(), emptyList())
        )
    }

    private fun makeSession(
        sessionId: String = "sess_1",
        startedAtMs: Long = nowMs - 3_600_000L,
        songId: String = "pd_songbie",
        songTitle: String = "送别"
    ): PracticeSession {
        return PracticeSession(
            sessionId = sessionId,
            startedAtMs = startedAtMs,
            durationSec = 300,
            entry = "library",
            attempts = listOf(
                PracticeAttempt(
                    attemptId = "att_1",
                    timestampMs = startedAtMs + 60_000L,
                    songId = songId,
                    songTitle = songTitle,
                    arrangementId = songId,
                    sectionId = "sec_verse",
                    sectionLabel = "主歌 A",
                    bpmRatio = 0.75,
                    mode = PracticeMode.SLOW,
                    chordAccuracy = 0.85,
                    changeLatencyMs = 620,
                    timingMeanMs = 15.0,
                    timingStdMs = 28.0,
                    completion = 0.9,
                    confidence = 0.88,
                    primaryIssue = null,
                    issues = emptyList()
                )
            )
        )
    }

    @Test
    fun priority1_resumePointer_returnsResumeSongWhenSongExists() {
        val today = LearnerEngine.formatDateUtc8(nowMs)
        val yesterday = LearnerEngine.addDaysToDate(today, -1)
        val song = makeSong(id = "pd_songbie", title = "送别")
        val state = LearnerState(
            profile = LearnerProfile(learnerId = "u1"),
            skills = mapOf(
                "chord:C" to SkillState(
                    skillId = "chord:C",
                    mastery = 0.72,
                    stage = SkillStage.OK,
                    nextReviewAtMs = nowMs - 10_000L // even with a due skill, resume pointer wins
                )
            ),
            sessions = listOf(makeSession()),
            resumePointer = ResumePointer(
                songId = "pd_songbie",
                songTitle = "送别",
                arrangementId = "pd_songbie_c0_s0",
                sectionId = "sec_chorus",
                sectionLabel = "副歌 B",
                lastBpmRatio = 0.75,
                nextSuggestedBpmRatio = 0.85,
                lastMode = PracticeMode.SLOW,
                updatedAtMs = nowMs - 60_000L
            ),
            dailyLogs = mapOf(
                yesterday to DailyLog(yesterday, minutes = 10, sessions = 1, goalMet = false),
                today to DailyLog(today, minutes = 15, sessions = 1, goalMet = true)
            )
        )

        val insight = AiGuitarCompanionEngine.buildInsight(
            learnerState = state,
            songs = listOf(song),
            savedTakesCount = 3,
            outputRouteLabel = "手机扬声器",
            completedCourseDays = 2,
            nowMs = nowMs
        )

        assertEquals("✨ AI 琴伴 · 断点续练", insight.badge)
        assertEquals("接着练《送别》", insight.title)
        assertTrue(insight.detail.contains("sec_chorus"))
        assertTrue(insight.detail.contains("副歌 B"))
        assertTrue(insight.detail.contains("2 天"))
        assertTrue(insight.detail.contains("3 条"))
        assertEquals("继续上次练习", insight.primaryCtaLabel)
        assertEquals(CompanionActionTarget.RESUME_SONG, insight.actionTarget)
        assertEquals("pd_songbie", insight.targetSongId)
    }

    @Test
    fun priority1_resumePointer_fallsThroughWhenSongMissingFromCatalog() {
        val state = LearnerState(
            profile = LearnerProfile(learnerId = "u1"),
            resumePointer = ResumePointer(
                songId = "deleted_song",
                songTitle = "已删除曲目",
                arrangementId = "arr_1",
                sectionId = "sec_1",
                sectionLabel = "主歌",
                lastBpmRatio = 0.7,
                nextSuggestedBpmRatio = 0.8,
                lastMode = PracticeMode.SLOW,
                updatedAtMs = nowMs - 10_000L
            )
        )

        val insight = AiGuitarCompanionEngine.buildInsight(
            learnerState = state,
            songs = listOf(makeSong("pd_songbie", "送别")),
            savedTakesCount = 0,
            outputRouteLabel = "Speaker",
            completedCourseDays = 0,
            nowMs = nowMs
        )

        assertEquals(CompanionActionTarget.OPEN_TUNER, insight.actionTarget)
        assertEquals("✨ AI 琴伴 · 新手起步", insight.badge)
    }

    @Test
    fun priority2_dueReviewSkill_triggersWhenNoResumePointerAndSkillIsDue() {
        val today = LearnerEngine.formatDateUtc8(nowMs)
        val state = LearnerState(
            profile = LearnerProfile(learnerId = "u1"),
            skills = mapOf(
                "chord:Fmaj7" to SkillState(
                    skillId = "chord:Fmaj7",
                    mastery = 0.52,
                    stage = SkillStage.LEARNING,
                    lastPracticedAtMs = nowMs - 2 * 86_400_000L,
                    nextReviewAtMs = nowMs - 1_000L
                ),
                "chord:C" to SkillState(
                    skillId = "chord:C",
                    mastery = 0.90,
                    stage = SkillStage.MASTERED,
                    nextReviewAtMs = nowMs + 86_400_000L // not due yet
                )
            ),
            sessions = listOf(makeSession()),
            dailyLogs = mapOf(
                today to DailyLog(today, minutes = 18, sessions = 2, goalMet = true)
            )
        )

        val insight = AiGuitarCompanionEngine.buildInsight(
            learnerState = state,
            songs = listOf(makeSong("pd_songbie", "送别")),
            savedTakesCount = 4,
            outputRouteLabel = "有线耳机",
            completedCourseDays = 5,
            nowMs = nowMs
        )

        assertEquals("✨ AI 琴伴 · 遗忘曲线提醒", insight.badge)
        assertEquals("建议复习：${LearnerEngine.displaySkillName("chord:Fmaj7")}", insight.title)
        assertTrue(insight.detail.contains("18 分钟"))
        assertTrue(insight.detail.contains("1 天"))
        assertEquals("去自由弹练习", insight.primaryCtaLabel)
        assertEquals(CompanionActionTarget.OPEN_PLAY, insight.actionTarget)
        assertNull(insight.targetSongId)
    }

    @Test
    fun priority3_beginnerOnboarding_zeroCourseDaysOpensTuner() {
        val state = LearnerState(
            profile = LearnerProfile(learnerId = "u1"),
            skills = mapOf(
                "chord:Em" to SkillState(
                    skillId = "chord:Em",
                    mastery = 0.0,
                    stage = SkillStage.UNSEEN,
                    nextReviewAtMs = 0L
                )
            ),
            sessions = emptyList()
        )

        val insight = AiGuitarCompanionEngine.buildInsight(
            learnerState = state,
            songs = listOf(makeSong("pd_songbie", "送别")),
            savedTakesCount = 0,
            outputRouteLabel = "扬声器",
            completedCourseDays = 0,
            nowMs = nowMs
        )

        assertEquals("✨ AI 琴伴 · 新手起步", insight.badge)
        assertEquals("先把琴弦调准，再开启 7 天速通", insight.title)
        assertTrue(insight.detail.contains("0/7"))
        assertEquals("打开智能调音台", insight.primaryCtaLabel)
        assertEquals(CompanionActionTarget.OPEN_TUNER, insight.actionTarget)
        assertNull(insight.targetSongId)
    }

    @Test
    fun priority3_beginnerOnboarding_partialCourseDaysOpensCourse() {
        val state = LearnerState(
            profile = LearnerProfile(learnerId = "u1"),
            sessions = emptyList()
        )

        val insight = AiGuitarCompanionEngine.buildInsight(
            learnerState = state,
            songs = listOf(makeSong("pd_songbie", "送别")),
            savedTakesCount = 1,
            outputRouteLabel = "USB Audio",
            completedCourseDays = 3,
            nowMs = nowMs
        )

        assertEquals("✨ AI 琴伴 · 新手起步", insight.badge)
        assertTrue(insight.detail.contains("3/7"))
        assertTrue(insight.detail.contains("1 条"))
        assertEquals("继续 7 天速通 (已完成 3/7 天)", insight.primaryCtaLabel)
        assertEquals(CompanionActionTarget.OPEN_COURSE, insight.actionTarget)
        assertNull(insight.targetSongId)
    }

    @Test
    fun priority4_weeklySummaryWithRecommendation_recommendsTopSong() {
        val today = LearnerEngine.formatDateUtc8(nowMs)
        val yesterday = LearnerEngine.addDaysToDate(today, -1)
        val songs = listOf(
            makeSong("pd_kangdingqingge", "康定情歌", chords = listOf("Em", "Am")),
            makeSong("pd_songbie", "送别", chords = listOf("C", "G", "Am", "Em"))
        )
        val state = LearnerState(
            profile = LearnerProfile(learnerId = "u1", selfLevel = SelfLevel.FEW_CHORDS),
            skills = mapOf(
                "chord:Em" to SkillState("chord:Em", mastery = 0.8, stage = SkillStage.OK, nextReviewAtMs = nowMs + 86_400_000L),
                "chord:Am" to SkillState("chord:Am", mastery = 0.75, stage = SkillStage.OK, nextReviewAtMs = nowMs + 86_400_000L)
            ),
            sessions = listOf(makeSession(songId = "pd_other", songTitle = "其他曲目")),
            dailyLogs = mapOf(
                yesterday to DailyLog(yesterday, minutes = 12, sessions = 1, goalMet = false),
                today to DailyLog(today, minutes = 20, sessions = 1, goalMet = true)
            )
        )

        val insight = AiGuitarCompanionEngine.buildInsight(
            learnerState = state,
            songs = songs,
            savedTakesCount = 6,
            outputRouteLabel = "Bluetooth",
            completedCourseDays = 7,
            nowMs = nowMs
        )

        assertEquals("✨ AI 琴伴 · 本周练琴洞察", insight.badge)
        assertTrue(insight.title.contains("32 分钟"))
        assertTrue(insight.title.contains("《康定情歌》"))
        assertTrue(insight.detail.contains("6 条"))
        assertEquals("弹奏推荐曲目", insight.primaryCtaLabel)
        assertEquals(CompanionActionTarget.RESUME_SONG, insight.actionTarget)
        assertEquals("pd_kangdingqingge", insight.targetSongId)
    }

    @Test
    fun priority4_weeklySummaryWithoutSongs_opensLibrary() {
        val today = LearnerEngine.formatDateUtc8(nowMs)
        val state = LearnerState(
            profile = LearnerProfile(learnerId = "u1"),
            sessions = listOf(makeSession()),
            dailyLogs = mapOf(today to DailyLog(today, minutes = 25, sessions = 2, goalMet = true))
        )

        val insight = AiGuitarCompanionEngine.buildInsight(
            learnerState = state,
            songs = emptyList(),
            savedTakesCount = 2,
            outputRouteLabel = "手机扬声器",
            completedCourseDays = 7,
            nowMs = nowMs
        )

        assertEquals("✨ AI 琴伴 · 本周练琴洞察", insight.badge)
        assertEquals("本周已累计 25 分钟 · 1 天打卡", insight.title)
        assertEquals("浏览精选曲库", insight.primaryCtaLabel)
        assertEquals(CompanionActionTarget.OPEN_LIBRARY, insight.actionTarget)
        assertNull(insight.targetSongId)
    }

    @Test
    fun hardwareHints_coverAllFourOutputRoutes() {
        val emptyState = LearnerState(profile = LearnerProfile(learnerId = "u1"))

        val usb = AiGuitarCompanionEngine.buildInsight(emptyState, emptyList(), 0, "usb audio interface", 0, nowMs)
        assertEquals("🔌 已连接 USB 外置声卡，推荐 48kHz 原声监听", usb.hardwareHint)

        val wiredZh = AiGuitarCompanionEngine.buildInsight(emptyState, emptyList(), 0, "有线耳机", 0, nowMs)
        assertEquals("🎧 已连接有线耳机，低延迟与抗啸叫状态良好", wiredZh.hardwareHint)

        val wiredEn = AiGuitarCompanionEngine.buildInsight(emptyState, emptyList(), 0, "Wired Headset", 0, nowMs)
        assertEquals("🎧 已连接有线耳机，低延迟与抗啸叫状态良好", wiredEn.hardwareHint)

        val btZh = AiGuitarCompanionEngine.buildInsight(emptyState, emptyList(), 0, "蓝牙音频", 0, nowMs)
        assertEquals("📶 蓝牙音频存在无线延迟，跟弹建议改用有线或扬声器", btZh.hardwareHint)

        val btEn = AiGuitarCompanionEngine.buildInsight(emptyState, emptyList(), 0, "Bluetooth A2DP", 0, nowMs)
        assertEquals("📶 蓝牙音频存在无线延迟，跟弹建议改用有线或扬声器", btEn.hardwareHint)

        val speaker = AiGuitarCompanionEngine.buildInsight(emptyState, emptyList(), 0, "手机扬声器", 0, nowMs)
        assertEquals("🔊 当前使用手机扬声器，拨弦后建议靠近麦克风收音", speaker.hardwareHint)
    }

    @Test
    fun englishLocaleInsight_containsNoCjkAndAvoidsOpenCourse() {
        val cjkRegex = Regex("[\u4e00-\u9fff]")
        val emptyState = LearnerState(profile = LearnerProfile(learnerId = "u_en"))
        val onboardingEn = AiGuitarCompanionEngine.buildInsight(
            learnerState = emptyState,
            songs = emptyList(),
            savedTakesCount = 0,
            outputRouteLabel = "Wired Headset",
            completedCourseDays = 3,
            nowMs = nowMs,
            preferEnglish = true
        )
        assertFalse(cjkRegex.containsMatchIn(onboardingEn.badge))
        assertFalse(cjkRegex.containsMatchIn(onboardingEn.title))
        assertFalse(cjkRegex.containsMatchIn(onboardingEn.detail))
        assertFalse(cjkRegex.containsMatchIn(onboardingEn.hardwareHint))
        assertFalse(cjkRegex.containsMatchIn(onboardingEn.primaryCtaLabel))
        assertEquals(CompanionActionTarget.OPEN_LIBRARY, onboardingEn.actionTarget)
    }
}
