package com.guitatuna.app

import com.guitatuna.app.core.InstrumentPreset
import com.guitatuna.app.core.OpsTelemetryClient
import com.guitatuna.app.learner.LearnerProfile
import com.guitatuna.app.learner.LearnerSerializer
import com.guitatuna.app.learner.LearnerState
import com.guitatuna.app.ui.screens.SplashGuitarMotif
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 体验、个人中心与克制留存埋点单元测试：
 * 1. LearnerProfile 新字段序列化往返与旧版 JSON 向后兼容；
 * 2. SplashGuitarMotif 清脆 Cadd9 音型及系统静音模式尊重逻辑；
 * 3. OpsTelemetryClient 留存天数计算与隐私退出（analyticsOptIn=false）队列清零。
 */
class ExperienceAndRetentionUnitTest {

    @Test
    fun testLearnerProfileSerializationRoundTripAndLegacyFallback() {
        val state = LearnerState(
            profile = LearnerProfile(
                learnerId = "ds_exp_01",
                instrument = "classical",
                displayName = "夜弹琴友",
                avatarEmoji = "🌙",
                splashSoundEnabled = false,
                analyticsOptIn = false,
                hasCompletedWelcome = true,
                lastActiveTab = "library",
                sessionCount = 7,
                preferredTimbreMode = 1,
                preferredPlayLevel = 2
            )
        )
        val json = LearnerSerializer.toJson(state)
        val parsed = LearnerSerializer.fromJson(json)
        assertEquals("夜弹琴友", parsed.profile.displayName)
        assertEquals("🌙", parsed.profile.avatarEmoji)
        assertFalse(parsed.profile.splashSoundEnabled)
        assertFalse(parsed.profile.analyticsOptIn)
        assertTrue(parsed.profile.hasCompletedWelcome)
        assertEquals("library", parsed.profile.lastActiveTab)
        assertEquals(7, parsed.profile.sessionCount)
        assertEquals(1, parsed.profile.preferredTimbreMode)
        assertEquals(2, parsed.profile.preferredPlayLevel)

        // Legacy JSON missing all 8 new profile fields
        val legacyJson = """
            {
              "profile": {
                "learnerId": "ds_legacy",
                "instrument": "guitar",
                "selfLevel": "BEGINNER",
                "goals": ["弹唱"],
                "weeklyTargetMinutes": 60,
                "handedness": "right",
                "targetSongId": null,
                "createdAtMs": 1700000000000,
                "accountId": null,
                "reminderEnabled": false,
                "reminderHour": 20,
                "onboardingAnswered": false
              },
              "calibration": {
                "inputLatencyMs": 45,
                "outputLatencyMs": 35,
                "audioRoute": "speaker",
                "micGainProfile": 1.0,
                "calibratedAtMs": 0,
                "isCalibrated": false
              },
              "resumePointer": null,
              "skills": [],
              "dailyLogs": [],
              "sessions": []
            }
        """.trimIndent()
        val legacyParsed = LearnerSerializer.fromJson(legacyJson)
        assertEquals("ds_legacy", legacyParsed.profile.learnerId)
        assertEquals("琴友", legacyParsed.profile.displayName)
        assertEquals("🎸", legacyParsed.profile.avatarEmoji)
        assertTrue(legacyParsed.profile.splashSoundEnabled)
        assertTrue(legacyParsed.profile.analyticsOptIn)
        assertFalse(legacyParsed.profile.hasCompletedWelcome)
        assertEquals("tuner", legacyParsed.profile.lastActiveTab)
        assertEquals(0, legacyParsed.profile.sessionCount)
        assertEquals(0, legacyParsed.profile.preferredTimbreMode)
        assertEquals(4, legacyParsed.profile.preferredPlayLevel)
    }

    @Test
    fun testSplashGuitarMotifAndRingerRespect() {
        val notes = SplashGuitarMotif.CRISP_CADD9_NOTES
        assertEquals(4, notes.size)
        assertEquals(listOf(60, 67, 74, 76), notes.map { it.midi })
        for (i in 1 until notes.size) {
            assertTrue("Delay must strictly increase", notes[i].delayMs > notes[i - 1].delayMs)
        }
        assertTrue(notes.all { it.gain in 0.2..0.75 })

        // AudioManager.RINGER_MODE_NORMAL == 2, SILENT == 0, VIBRATE == 1
        assertTrue(SplashGuitarMotif.shouldPlaySplashAudio(userEnabled = true, ringerMode = 2))
        assertFalse(SplashGuitarMotif.shouldPlaySplashAudio(userEnabled = true, ringerMode = 0))
        assertFalse(SplashGuitarMotif.shouldPlaySplashAudio(userEnabled = true, ringerMode = 1))
        assertFalse(SplashGuitarMotif.shouldPlaySplashAudio(userEnabled = false, ringerMode = 2))
    }

    @Test
    fun testRetentionMetricsAndPrivacyOptOut() {
        assertEquals(0, OpsTelemetryClient.computeDaysSinceInstall(0L, 1700000000000L))
        assertEquals(0, OpsTelemetryClient.computeDaysSinceInstall(1700000000000L, 1700000000000L))
        assertEquals(3, OpsTelemetryClient.computeDaysSinceInstall(1000L, 1000L + 3 * 86_400_000L + 3600_000L))

        val base = OpsTelemetryClient.buildRetentionBaseProps("ds_u1", 1000L, 4, nowMs = 1000L + 7 * 86_400_000L)
        assertEquals("ds_u1", base["learner_id"])
        assertEquals(7, base["days_since_install"])
        assertEquals(4, base["session_index"])

        OpsTelemetryClient.resetForTest(optIn = true)
        OpsTelemetryClient.track("test_event_1", mapOf("k" to "v"))
        assertTrue(OpsTelemetryClient.getPendingQueueCount() >= 1)

        // Opting out immediately clears pending queue and suppresses further tracking
        OpsTelemetryClient.setAnalyticsOptIn(false)
        assertEquals(0, OpsTelemetryClient.getPendingQueueCount())
        OpsTelemetryClient.track("test_event_suppressed", mapOf("k" to "v"))
        assertEquals(0, OpsTelemetryClient.getPendingQueueCount())

        OpsTelemetryClient.resetForTest(optIn = true)
    }

    @Test
    fun testElectricDualCabTimbreAndProfilePersistence() {
        assertEquals(3, InstrumentPreset.ELECTRIC_CLEAN.timbreMode)
        assertEquals(4, InstrumentPreset.ELECTRIC_DRIVE.timbreMode)
        assertEquals(InstrumentPreset.ELECTRIC_CLEAN, InstrumentPreset.fromTuning(null, 3))
        assertEquals(InstrumentPreset.ELECTRIC_DRIVE, InstrumentPreset.fromTuning(null, 4))

        for (mode in 0..4) {
            val st = LearnerState(
                profile = LearnerProfile(
                    learnerId = "ds_cab_$mode",
                    preferredTimbreMode = mode
                )
            )
            val parsed = LearnerSerializer.fromJson(LearnerSerializer.toJson(st))
            assertEquals(mode, parsed.profile.preferredTimbreMode)
        }
    }
}
