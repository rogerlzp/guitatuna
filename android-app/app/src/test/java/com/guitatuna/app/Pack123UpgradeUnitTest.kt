package com.guitatuna.app

import com.guitatuna.app.core.AutoTempoState
import com.guitatuna.app.core.InstrumentPreset
import com.guitatuna.app.core.NoteHighwayEngine
import com.guitatuna.app.core.OnlineScoreFollower
import com.guitatuna.app.core.RecordedPluckEvent
import com.guitatuna.app.core.VirtualGuitarEngine
import com.guitatuna.app.core.VirtualGuitarLooperEngine
import com.guitatuna.app.data.CatalogRepository
import com.guitatuna.app.learner.DailyLog
import com.guitatuna.app.learner.EvidenceSource
import com.guitatuna.app.learner.LearnerProfile
import com.guitatuna.app.learner.LearnerSerializer
import com.guitatuna.app.learner.LearnerState
import com.guitatuna.app.learner.PracticeAttempt
import com.guitatuna.app.learner.PracticeMode
import com.guitatuna.app.learner.PracticeSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第 1/2/3 牌升级验证单测：
 * 1. 真实播放相位时间差计算 (computeBeatPhaseOffsetMs) 与 SIMULATED 证据源隔离；
 * 2. 电吉他 Clean/Overdrive 预设、指板推弦半音 (Pitch Bend) 与 4 小节 Looper 循环叠录；
 * 3. Yousician 风格 Note Highway 构建/投影坐标与 Auto-Tempo 阶梯提速算法。
 */
class Pack123UpgradeUnitTest {

    private fun loadCatalog() = run {
        val f = listOf(File("src/main/assets/catalog.json"), File("app/src/main/assets/catalog.json"))
            .firstOrNull { it.isFile } ?: error("catalog.json not found")
        CatalogRepository.parseCatalogJson(f.readText(Charsets.UTF_8))
    }

    @Test
    fun testBeatPhaseOffsetAndSimulatedEvidenceTagging() {
        // beatMs = 500ms, anchor = 1000L
        assertEquals(0, NoteHighwayEngine.computeBeatPhaseOffsetMs(1000L, 1000L, 500))
        assertEquals(0, NoteHighwayEngine.computeBeatPhaseOffsetMs(2500L, 1000L, 500))
        // +80ms after beat -> LATE (+80)
        assertEquals(80, NoteHighwayEngine.computeBeatPhaseOffsetMs(1580L, 1000L, 500))
        // 75ms before next beat (1925ms vs 2000ms) -> EARLY (-75)
        assertEquals(-75, NoteHighwayEngine.computeBeatPhaseOffsetMs(1925L, 1000L, 500))

        val follower = OnlineScoreFollower(
            steps = listOf(
                OnlineScoreFollower.ScoreStep(0, 1, 1.0, "C", null),
                OnlineScoreFollower.ScoreStep(1, 2, 1.0, "G", "C")
            ),
            startTimeMs = 1000L
        )
        val adv = follower.confirmCurrentStep(nowMs = 1600L)
        assertTrue(adv.advanced)
        assertEquals(EvidenceSource.SIMULATED, adv.recordedEvent?.evidenceSource)

        // Verify LearnerSerializer round-trips evidenceSource & virtualGuitarMinutes cleanly
        val state = LearnerState(
            profile = LearnerProfile(learnerId = "ds_u_test"),
            dailyLogs = mapOf("2026-12-07" to DailyLog("2026-12-07", minutes = 12, sessions = 2, goalMet = true, virtualGuitarMinutes = 5)),
            sessions = listOf(
                PracticeSession(
                    sessionId = "s1",
                    startedAtMs = 1000L,
                    durationSec = 90,
                    entry = "virtual_guitar_stage",
                    attempts = listOf(
                        PracticeAttempt(
                            attemptId = "a1",
                            timestampMs = 2000L,
                            songId = "pd_canon_full",
                            songTitle = "卡农",
                            arrangementId = "vg",
                            sectionId = "sec_1",
                            sectionLabel = "主歌",
                            bpmRatio = 1.0,
                            mode = PracticeMode.WAIT,
                            chordAccuracy = 0.92,
                            changeLatencyMs = 0,
                            timingMeanMs = 0.0,
                            timingStdMs = 0.0,
                            completion = 1.0,
                            confidence = 1.0,
                            primaryIssue = null,
                            issues = emptyList(),
                            evidenceSource = EvidenceSource.VIRTUAL_GUITAR
                        )
                    )
                )
            )
        )
        val restored = LearnerSerializer.fromJson(LearnerSerializer.toJson(state))
        assertEquals(5, restored.dailyLogs["2026-12-07"]?.virtualGuitarMinutes)
        assertEquals(EvidenceSource.VIRTUAL_GUITAR, restored.sessions.first().attempts.first().evidenceSource)
    }

    @Test
    fun testElectricPresetsPitchBendAndLooperOverdub() {
        assertEquals("guitar", InstrumentPreset.ELECTRIC_CLEAN.instrumentKey)
        assertEquals("guitar", InstrumentPreset.ELECTRIC_DRIVE.instrumentKey)
        assertEquals(6, InstrumentPreset.ELECTRIC_DRIVE.stringCount)

        // Pitch bend deadzone < 0.28 spacing returns 0.0, full pull returns 2.0 semitones
        assertEquals(0.0, VirtualGuitarEngine.computePitchBendSemitones(5f, 40f), 0.001)
        val midBend = VirtualGuitarEngine.computePitchBendSemitones(34f, 40f)
        assertTrue("Expected positive mid-bend, got $midBend", midBend in 0.8..1.3)
        assertEquals(2.0, VirtualGuitarEngine.computePitchBendSemitones(70f, 40f), 0.001)

        // 4-bar Looper at 120 BPM (500ms/beat * 16 beats = 8000ms)
        val dur = VirtualGuitarLooperEngine.loopDurationMs(bpm = 120, bars = 4, beatsPerBar = 4)
        assertEquals(8000L, dur)
        assertEquals(450L, VirtualGuitarLooperEngine.normalizeEventOffsetForLoop(8450L, dur))

        val base = listOf(RecordedPluckEvent(1000L, 5, 3, 48, 0.4, 0.25, false, "C"))
        val overdub = listOf(RecordedPluckEvent(8500L, 1, 8, 72, 0.35, 0.18, false, null))
        val merged = VirtualGuitarLooperEngine.mergeOverdub(base, overdub, dur)
        assertEquals(2, merged.size)
        // Wrapped 8500ms -> 500ms sorts before 1000ms
        assertEquals(500L, merged[0].offsetMs)
        assertEquals(1000L, merged[1].offsetMs)
    }

    @Test
    fun testNoteHighwayProjectionAndAutoTempoRamp() {
        val bundle = loadCatalog()
        val canon = bundle.songs.first { it.id == "pd_canon_full" }
        val blocks = NoteHighwayEngine.buildSongHighway(canon, startBar = 1, endBar = 4)
        assertTrue("Highway blocks must not be empty", blocks.isNotEmpty())

        // At blockBeat == currentBeat, screen X must equal hitLineX exactly
        val hitX = 220f
        val width = 1000f
        assertEquals(
            hitX,
            NoteHighwayEngine.computeBlockScreenX(4.0, 4.0, 4.0, hitX, width),
            0.01f
        )
        // 4 beats ahead -> right edge
        assertEquals(
            width,
            NoteHighwayEngine.computeBlockScreenX(8.0, 4.0, 4.0, hitX, width),
            0.01f
        )

        // Auto-Tempo ramp: 0.70 -> 0.85 -> 1.00, and drops back on < 60%
        var auto = AutoTempoState(enabled = true, currentSpeed = 0.70)
        auto = NoteHighwayEngine.evaluateLoopForAutoTempo(auto, 0.90)
        assertEquals(0.85, auto.currentSpeed, 0.001)
        auto = NoteHighwayEngine.evaluateLoopForAutoTempo(auto, 0.88)
        assertEquals(1.00, auto.currentSpeed, 0.001)
        auto = NoteHighwayEngine.evaluateLoopForAutoTempo(auto, 0.45)
        assertEquals(0.90, auto.currentSpeed, 0.001)
    }
}
