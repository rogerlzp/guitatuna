package com.guitatuna.app

import com.guitatuna.app.data.CatalogRepository
import com.guitatuna.app.learner.LearnerEngine
import com.guitatuna.app.learner.LearnerProfile
import com.guitatuna.app.learner.LearnerState
import com.guitatuna.app.learner.RecommendationSlot
import com.guitatuna.app.learner.ResumePointer
import com.guitatuna.app.learner.ReviewReminderScheduler
import com.guitatuna.app.learner.SelfLevel
import com.guitatuna.app.learner.SkillStage
import com.guitatuna.app.learner.SkillState
import com.guitatuna.app.learner.PracticeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Calendar
import java.util.TimeZone

/**
 * 方向 B3 + B1 · WorkManager 提醒调度逻辑、深链 Payload 与 60 首曲库推荐多样性基准测试
 */
class DirectionBUnitTest {

    private val tz = TimeZone.getTimeZone("GMT+8")

    private fun timeAt(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        return Calendar.getInstance(tz).apply {
            set(year, month - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun triggerHourOf(nowMs: Long, delayMs: Long): Int {
        return Calendar.getInstance(tz).apply { timeInMillis = nowMs + delayMs }.get(Calendar.HOUR_OF_DAY)
    }

    @Test
    fun testReminderSchedulingDndQuietWindowAndDueSkills() {
        val sampleDue = listOf(
            SkillState(
                skillId = "change:C>G",
                mastery = 0.72,
                stage = SkillStage.OK,
                nextReviewAtMs = 1000L,
                reviewStep = 1
            )
        )

        // 1. 白天 10:00 无到期技能，偏好 20:00 -> 当晚 20:00 触发（10小时后）
        val day10 = timeAt(2026, 12, 7, 10, 0)
        val delayNoDue = ReviewReminderScheduler.computeNextTriggerDelayMs(day10, 20, emptyList(), tz)
        assertEquals(10 * 3600_000L, delayNoDue)
        assertEquals(20, triggerHourOf(day10, delayNoDue))

        // 2. 白天 10:00 有到期技能 -> 日间 30 分钟内柔和提醒且在 08..21 时段内
        val delayDayDue = ReviewReminderScheduler.computeNextTriggerDelayMs(day10, 20, sampleDue, tz)
        assertEquals(30 * 60_000L, delayDayDue)
        assertTrue(triggerHourOf(day10, delayDayDue) in 8..21)

        // 3. 深夜 23:30 免打扰窗口（有到期技能）-> 顺延至次日 08:30
        val night2330 = timeAt(2026, 12, 7, 23, 30)
        val delayNightDue = ReviewReminderScheduler.computeNextTriggerDelayMs(night2330, 20, sampleDue, tz)
        assertEquals(9 * 3600_000L, delayNightDue)
        assertEquals(8, triggerHourOf(night2330, delayNightDue))

        // 4. 清晨 06:00 免打扰窗口（无到期技能，偏好 20:00）-> 20:00 触发（不进静默窗）
        val early0600 = timeAt(2026, 12, 8, 6, 0)
        val delayEarly = ReviewReminderScheduler.computeNextTriggerDelayMs(early0600, 20, emptyList(), tz)
        assertEquals(14 * 3600_000L, delayEarly)
        assertEquals(20, triggerHourOf(early0600, delayEarly))

        // 5. 极晚 21:45（30分钟后将跨入 22:15 静默窗）-> 不可在 22..07 点触发
        val late2145 = timeAt(2026, 12, 7, 21, 45)
        val delayLate = ReviewReminderScheduler.computeNextTriggerDelayMs(late2145, 20, sampleDue, tz)
        val hr = triggerHourOf(late2145, delayLate)
        assertTrue("Trigger hour must avoid DND 22:00-08:00, got $hr", hr in 8..21)
    }

    @Test
    fun testBuildReminderPayloadIncludesDeepLinkAndDueSkills() {
        val now = timeAt(2026, 12, 7, 19, 0)
        val state = LearnerState(
            profile = LearnerProfile(learnerId = "ds_test", reminderEnabled = true, reminderHour = 20),
            skills = mapOf(
                "change:C>G" to SkillState("change:C>G", 0.72, SkillStage.OK, nextReviewAtMs = now - 3600_000L),
                "chord:Fmaj7" to SkillState("chord:Fmaj7", 0.65, SkillStage.OK, nextReviewAtMs = now - 1000L)
            ),
            resumePointer = ResumePointer(
                songId = "pd_songbie",
                songTitle = "送别 (长亭外古道边)",
                arrangementId = "arr_pd_songbie",
                sectionId = "sec_chorus",
                sectionLabel = "副歌高潮",
                lastBpmRatio = 0.75,
                nextSuggestedBpmRatio = 0.85,
                lastMode = PracticeMode.WAIT,
                updatedAtMs = now - 86_400_000L
            )
        )
        val payload = ReviewReminderScheduler.buildReminderPayload(state, now)
        assertEquals("pd_songbie", payload.targetSongId)
        assertEquals("sec_chorus", payload.targetSectionId)
        assertEquals(0.85, payload.targetSpeed ?: 0.0, 0.001)
        assertEquals(2, payload.dueSkillCount)
        assertTrue(payload.title.contains("到期复习"))
        assertTrue(payload.body.contains("送别"))
    }

    @Test
    fun testScaled60SongCatalogRecommendationsAcrossSkillLevels() {
        val candidates = listOf(File("src/main/assets/catalog.json"), File("app/src/main/assets/catalog.json"))
        val catFile = candidates.firstOrNull { it.isFile } ?: error("catalog.json not found")
        val bundle = CatalogRepository.parseCatalogJson(catFile.readText(Charsets.UTF_8))
        assertTrue("Expected >= 60 songs in catalog.json", bundle.songs.size >= 60)

        val now = 1_765_100_000_000L
        for (level in listOf(SelfLevel.BEGINNER, SelfLevel.FEW_CHORDS, SelfLevel.STRUM_SING, SelfLevel.ADVANCED)) {
            val skills = LearnerEngine.seedSkillsForSelfLevel(level, now, "2026-12-07")
            val state = LearnerState(
                profile = LearnerProfile("ds_$level", selfLevel = level, instrument = "guitar"),
                skills = skills
            )
            val cards = LearnerEngine.recommendTop3(bundle.songs, state.profile, state.skills)
            assertEquals("Expect 3 top recommendation cards for $level", 3, cards.size)
            assertFalse("Top recommendation ids should be non-empty for $level", cards.any { it.song.id.isBlank() })
            if (level != SelfLevel.BEGINNER) {
                assertTrue(
                    "Should recommend at least one PLAY_NOW or LEARN_ONE song for $level",
                    cards.any { it.slotType == RecommendationSlot.PLAY_NOW || it.slotType == RecommendationSlot.LEARN_ONE }
                )
            }
        }
    }
}
