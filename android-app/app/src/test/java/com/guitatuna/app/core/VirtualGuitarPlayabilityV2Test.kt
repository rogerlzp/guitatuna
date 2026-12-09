package com.guitatuna.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Playability V2 琴弦迟滞车道、跟弹磁吸与邻弦容错分级单元测试
 */
class VirtualGuitarPlayabilityV2Test {

    @Test
    fun testResolveStringIndexWithHysteresisEqualLanesAndAntiChatter() {
        // 6 equal lanes across [40f, 640f] -> laneH = 100f
        // Lane 0: [40, 140), Lane 1: [140, 240), ..., Lane 5: [540, 640)
        val topPad = 40f
        val botPad = 640f
        val stringsCount = 6

        // Initial touch (no previous string) maps cleanly into equal-height lanes
        assertEquals(0, VirtualGuitarEngine.resolveStringIndexWithHysteresis(50f, topPad, botPad, stringsCount, null))
        assertEquals(1, VirtualGuitarEngine.resolveStringIndexWithHysteresis(190f, topPad, botPad, stringsCount, null))
        assertEquals(5, VirtualGuitarEngine.resolveStringIndexWithHysteresis(635f, topPad, botPad, stringsCount, null))

        // Clamp above topPad / below botPad
        assertEquals(0, VirtualGuitarEngine.resolveStringIndexWithHysteresis(0f, topPad, botPad, stringsCount, null))
        assertEquals(5, VirtualGuitarEngine.resolveStringIndexWithHysteresis(700f, topPad, botPad, stringsCount, null))

        // Hysteresis band around lane 2 ([240, 340), hysteresis = 0.16 * 100 = 16f):
        // Crossing slightly above 240 (e.g. 226f >= 224f) or slightly below 340 (e.g. 354f <= 356f) stays on lane 2
        assertEquals(2, VirtualGuitarEngine.resolveStringIndexWithHysteresis(226f, topPad, botPad, stringsCount, currentStringIdx = 2))
        assertEquals(2, VirtualGuitarEngine.resolveStringIndexWithHysteresis(354f, topPad, botPad, stringsCount, currentStringIdx = 2))

        // Crossing beyond hysteresis threshold switches cleanly to adjacent lane 1 or 3
        assertEquals(1, VirtualGuitarEngine.resolveStringIndexWithHysteresis(220f, topPad, botPad, stringsCount, currentStringIdx = 2))
        assertEquals(3, VirtualGuitarEngine.resolveStringIndexWithHysteresis(360f, topPad, botPad, stringsCount, currentStringIdx = 2))
    }

    @Test
    fun testApplyPlayAlongMagneticAssistSnapsNearMissAndPreservesFarTap() {
        // 6 lanes across [40f, 640f] -> laneH = 100f
        // Target lane 3 centerY = 40 + 3.5 * 100 = 390f; magnet radius 0.85 * 100 = 85f -> [305f, 475f]
        val topPad = 40f
        val botPad = 640f
        val stringsCount = 6

        // Near-miss tap in lane 2 (y = 320f, distance 70f <= 85f) snaps to target lane 3
        val snappedUp = VirtualGuitarEngine.applyPlayAlongMagneticAssist(
            rawStringIdx = 2,
            y = 320f,
            topPad = topPad,
            botPad = botPad,
            stringsCount = stringsCount,
            targetStringIdx = 3,
            magnetRadiusLanes = 0.85f
        )
        assertEquals(3, snappedUp)

        // Near-miss tap in lane 4 (y = 460f, distance 70f <= 85f) snaps to target lane 3
        val snappedDown = VirtualGuitarEngine.applyPlayAlongMagneticAssist(
            rawStringIdx = 4,
            y = 460f,
            topPad = topPad,
            botPad = botPad,
            stringsCount = stringsCount,
            targetStringIdx = 3,
            magnetRadiusLanes = 0.85f
        )
        assertEquals(3, snappedDown)

        // Far tap in lane 1 (y = 180f, distance 210f > 85f) remains rawStringIdx = 1
        val farTap = VirtualGuitarEngine.applyPlayAlongMagneticAssist(
            rawStringIdx = 1,
            y = 180f,
            topPad = topPad,
            botPad = botPad,
            stringsCount = stringsCount,
            targetStringIdx = 3,
            magnetRadiusLanes = 0.85f
        )
        assertEquals(1, farTap)
    }

    @Test
    fun testEvaluateUserActionWithToleranceAndAdvanceWaitStepWithGrade() {
        val pluckStep = PlayAlongStep(
            globalIndex = 0,
            barIndex = 0,
            stepInBar = 0,
            chordSymbol = "C",
            nextBarChord = "G",
            action = StrokeAction.PLUCK,
            targetStringNum = 3,
            label = "3弦",
            chordFretsLowToHigh = listOf(-1, 3, 2, 0, 1, 0)
        )
        val restStep = pluckStep.copy(globalIndex = 1, stepInBar = 1, action = StrokeAction.REST, label = "·")
        val strumDownStep = pluckStep.copy(globalIndex = 2, stepInBar = 2, action = StrokeAction.STRUM_DOWN, label = "↓ 下扫")
        val steps = listOf(pluckStep, restStep, strumDownStep)

        // Direct evaluation grades
        assertEquals(PlayAlongHitGrade.PERFECT, VirtualGuitarEngine.evaluateUserActionWithTolerance(pluckStep, playedStringNum = 3))
        assertEquals(PlayAlongHitGrade.GOOD, VirtualGuitarEngine.evaluateUserActionWithTolerance(pluckStep, playedStringNum = 2))
        assertEquals(PlayAlongHitGrade.GOOD, VirtualGuitarEngine.evaluateUserActionWithTolerance(pluckStep, playedStringNum = 4))
        assertEquals(PlayAlongHitGrade.MISS, VirtualGuitarEngine.evaluateUserActionWithTolerance(pluckStep, playedStringNum = 2, allowAdjacentStringGood = false))
        assertEquals(PlayAlongHitGrade.MISS, VirtualGuitarEngine.evaluateUserActionWithTolerance(pluckStep, playedStringNum = 1))
        assertEquals(PlayAlongHitGrade.PERFECT, VirtualGuitarEngine.evaluateUserActionWithTolerance(strumDownStep, playedStrumDown = true))
        assertEquals(PlayAlongHitGrade.MISS, VirtualGuitarEngine.evaluateUserActionWithTolerance(strumDownStep, playedStrumUp = true))

        // Wait-step progression with adjacent string forgiveness + REST skipping
        val initialStats = PlayAlongSessionStats()

        // Distant miss does not advance and keeps combo at 0
        val (afterMiss, missGrade, missHit) = VirtualGuitarEngine.advanceWaitStepWithGrade(
            stats = initialStats,
            steps = steps,
            playedStringNum = 6
        )
        assertEquals(PlayAlongHitGrade.MISS, missGrade)
        assertFalse(missHit)
        assertEquals(0, afterMiss.currentStepIndex)
        assertEquals(0, afterMiss.combo)
        assertEquals(1, afterMiss.totalAttempts)

        // Adjacent string (±1) yields GOOD, advances past REST (index 1) directly to index 2, and increments combo
        val (afterGood, goodGrade, goodHit) = VirtualGuitarEngine.advanceWaitStepWithGrade(
            stats = afterMiss,
            steps = steps,
            playedStringNum = 4
        )
        assertEquals(PlayAlongHitGrade.GOOD, goodGrade)
        assertTrue(goodHit)
        assertEquals(2, afterGood.currentStepIndex)
        assertEquals(1, afterGood.combo)
        assertEquals(1, afterGood.totalHits)

        // Wrong strum direction on STRUM_DOWN yields MISS and resets combo
        val (afterWrongStrum, wrongStrumGrade, wrongStrumHit) = VirtualGuitarEngine.advanceWaitStepWithGrade(
            stats = afterGood,
            steps = steps,
            playedStrumUp = true
        )
        assertEquals(PlayAlongHitGrade.MISS, wrongStrumGrade)
        assertFalse(wrongStrumHit)
        assertEquals(2, afterWrongStrum.currentStepIndex)
        assertEquals(0, afterWrongStrum.combo)

        // Correct STRUM_DOWN yields PERFECT, wraps to 0, increments completedLoops
        val (afterPerfectStrum, perfectGrade, perfectHit) = VirtualGuitarEngine.advanceWaitStepWithGrade(
            stats = afterWrongStrum,
            steps = steps,
            playedStrumDown = true
        )
        assertEquals(PlayAlongHitGrade.PERFECT, perfectGrade)
        assertTrue(perfectHit)
        assertEquals(0, afterPerfectStrum.currentStepIndex)
        assertEquals(1, afterPerfectStrum.completedLoops)
    }
}
