package com.guitatuna.app

import com.guitatuna.app.core.PitchDspEngine
import com.guitatuna.app.core.TunerSafetyAlertLevel
import com.guitatuna.app.core.TunerSafetyGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * 袋鼠调音离线量化回归测试套件（对应评审 P0 要求）：
 *   1. 10dB SNR 下首次稳定读数时间 p90 <= 400ms
 *   2. 延音段八度错误率 < 1%
 *   3. 延音段平均音分误差 <= 1.0 音分
 *   4. 纯白噪 / 低频风扇噪 / 模拟人声误锁 = 0
 *   5. 快速扫频经过 0 音分不得误锁；稳定保持 >= 0.5s 才锁定
 *   6. 自发声屏蔽窗内不得产生识别或误锁
 */
class TunerRegressionSuiteTest {

    private val sampleRate = 22050
    private val windowSize = 2048
    private val hopSize = 512

    private val standardTargets = listOf(
        PitchDspEngine.TargetString(6, "E2", "E", 40, 82.41),
        PitchDspEngine.TargetString(5, "A2", "A", 45, 110.00),
        PitchDspEngine.TargetString(4, "D3", "D", 50, 146.83),
        PitchDspEngine.TargetString(3, "G3", "G", 55, 196.00),
        PitchDspEngine.TargetString(2, "B3", "B", 59, 246.94),
        PitchDspEngine.TargetString(1, "E4", "E", 64, 329.63)
    )

    /**
     * 构造含起音瞬态偏高 (+7 cents, 90ms) + 真实谐波衰减 + 指定 SNR 宽带噪声的吉他拨弦 PCM 流
     */
    private fun synthesizeRealisticPluckWithNoise(
        targetHz: Double,
        durationSec: Double,
        snrDb: Double,
        seed: Int
    ): ShortArray {
        val total = (sampleRate * durationSec).toInt()
        val rng = Random(seed)
        val clean = DoubleArray(total)
        var phase = 0.0
        for (i in 0 until total) {
            val t = i.toDouble() / sampleRate
            // 起音前 90ms 模拟拨弦张力微上冲 +7 音分
            val onsetCents = if (t < 0.09) 7.0 * (1.0 - t / 0.09) else 0.0
            val instF = targetHz * Math.pow(2.0, onsetCents / 1200.0)
            phase += (2.0 * PI * instF) / sampleRate
            val env = (1.0 - exp(-t / 0.006)) * exp(-t / 1.8)
            val sig = env * (
                0.55 * sin(phase) +
                    0.30 * sin(2.0 * phase + 0.2) +
                    0.15 * sin(3.0 * phase + 0.5) +
                    0.07 * sin(4.0 * phase)
                )
            clean[i] = sig
        }
        val sigRms = kotlin.math.sqrt(clean.map { it * it }.average())
        val noiseRmsTarget = sigRms / Math.pow(10.0, snrDb / 20.0)
        val noiseRaw = DoubleArray(total) { rng.nextDouble(-1.0, 1.0) }
        val rawRms = kotlin.math.sqrt(noiseRaw.map { it * it }.average()).coerceAtLeast(1e-9)
        val nScale = noiseRmsTarget / rawRms

        return ShortArray(total) { i ->
            val v = clean[i] + noiseRaw[i] * nScale
            (v * 20000.0).roundToInt().coerceIn(-32767, 32767).toShort()
        }
    }

    @Test
    fun testTenDbSnrLatencyOctaveAndCentsRegression() {
        val acquisitionMsList = ArrayList<Long>()
        var sustainFrames = 0
        var octaveErrors = 0
        var centsAbsSum = 0.0
        var lockedStrings = 0

        for ((idx, target) in standardTargets.withIndex()) {
            val engine = PitchDspEngine(sampleRate, windowSize, hopSize)
            val pcm = synthesizeRealisticPluckWithNoise(target.hz, 1.35, snrDb = 10.0, seed = 100 + idx)

            var firstStableMs: Long = -1L
            var gotLocked = false
            val chunk = ShortArray(hopSize)
            var offset = 0
            var frameIdx = 0

            while (offset + hopSize <= pcm.size) {
                System.arraycopy(pcm, offset, chunk, 0, hopSize)
                val res = engine.pushPcm16(chunk, hopSize, standardTargets, null)
                offset += hopSize
                if (res != null) {
                    frameIdx++
                    val curMs = (offset * 1000L) / sampleRate
                    if (!res.silent && curMs >= 160 && firstStableMs < 0L
                        && res.matchedString == target.stringNum && abs(res.cents) <= 5) {
                        firstStableMs = curMs
                    }
                    if (!res.silent && curMs in 220..1150) {
                        sustainFrames++
                        val semiFromTarget = abs(12.0 * kotlin.math.ln(res.hz / target.hz) / kotlin.math.ln(2.0))
                        if (semiFromTarget > 6.0) {
                            octaveErrors++
                        } else {
                            centsAbsSum += abs(res.cents)
                        }
                    }
                    if (res.locked && res.matchedString == target.stringNum) {
                        gotLocked = true
                    }
                }
            }

            assertTrue("String ${target.note} must reach stable reading within 400ms (got $firstStableMs ms)", firstStableMs in 1..400)
            assertTrue("String ${target.note} should achieve >=0.5s lock within 1.35s", gotLocked)
            acquisitionMsList.add(firstStableMs)
            if (gotLocked) lockedStrings++
        }

        acquisitionMsList.sort()
        val p90Idx = ((acquisitionMsList.size - 1) * 0.9).roundToInt()
        val p90Ms = acquisitionMsList[p90Idx]
        val octaveErrorRate = octaveErrors.toDouble() / sustainFrames.coerceAtLeast(1)
        val meanCentsError = centsAbsSum / (sustainFrames - octaveErrors).coerceAtLeast(1)

        assertTrue("10dB SNR p90 acquisition $p90Ms ms must be <= 400 ms", p90Ms <= 400L)
        assertTrue("Octave error rate $octaveErrorRate must be < 0.01", octaveErrorRate < 0.01)
        assertTrue("Mean sustain cents error $meanCentsError must be <= 1.0", meanCentsError <= 1.0)
        assertEquals(standardTargets.size, lockedStrings)
    }

    @Test
    fun testNoiseFanAndSpeechZeroFalseLock() {
        val rng = Random(42)
        val total = sampleRate * 2 // 2 秒负样本

        // 1. 纯白噪声
        val whiteNoise = ShortArray(total) { (rng.nextDouble(-0.35, 0.35) * 32767.0).roundToInt().toShort() }
        // 2. 低频风扇轰鸣 (50Hz + 100Hz + 宽带风噪，未对齐任何吉他目标弦)
        val fanNoise = ShortArray(total) { i ->
            val t = i.toDouble() / sampleRate
            val hum = 0.16 * sin(2 * PI * 50.0 * t) + 0.09 * sin(2 * PI * 100.0 * t) + rng.nextDouble(-0.08, 0.08)
            (hum * 22000.0).roundToInt().coerceIn(-32767, 32767).toShort()
        }
        // 3. 模拟人声语调滑音 (135Hz..215Hz 连续起伏说话)
        val speechLike = ShortArray(total) { i ->
            val t = i.toDouble() / sampleRate
            val f0 = 175.0 + 40.0 * sin(2 * PI * 2.4 * t)
            val env = 0.5 + 0.5 * sin(2 * PI * 3.1 * t)
            val sig = env * (0.5 * sin(2 * PI * f0 * t) + 0.3 * sin(2 * PI * 2.0 * f0 * t))
            (sig * 18000.0).roundToInt().coerceIn(-32767, 32767).toShort()
        }

        for ((label, clip) in listOf("white" to whiteNoise, "fan" to fanNoise, "speech" to speechLike)) {
            val engine = PitchDspEngine(sampleRate, windowSize, hopSize)
            val chunk = ShortArray(hopSize)
            var off = 0
            while (off + hopSize <= clip.size) {
                System.arraycopy(clip, off, chunk, 0, hopSize)
                val res = engine.pushPcm16(chunk, hopSize, standardTargets, null)
                if (res != null) {
                    assertFalse("Negative clip [$label] must never lock", res.locked)
                }
                off += hopSize
            }
        }
    }

    @Test
    fun testQuickPegSweepDoesNotFalseLockUntilHeldHalfSecond() {
        val engine = PitchDspEngine(sampleRate, windowSize, hopSize)
        // 0.45 秒快速拧弦扫过 A2 (110Hz)：从 98Hz 线性扫到 124Hz，经过 110Hz 不应锁定
        val sweepLen = (sampleRate * 0.45).toInt()
        var phase = 0.0
        val sweep = ShortArray(sweepLen) { i ->
            val frac = i.toDouble() / sweepLen
            val f = 98.0 + 26.0 * frac
            phase += (2.0 * PI * f) / sampleRate
            ((0.6 * sin(phase) + 0.25 * sin(2 * phase)) * 22000.0).roundToInt().toShort()
        }

        val chunk = ShortArray(hopSize)
        var off = 0
        while (off + hopSize <= sweep.size) {
            System.arraycopy(sweep, off, chunk, 0, hopSize)
            val res = engine.pushPcm16(chunk, hopSize, standardTargets, null)
            if (res != null) {
                assertFalse("Rapid sweep across 0 cents must not false lock", res.locked)
            }
            off += hopSize
        }

        // 接着稳定保持 110Hz 0.70 秒，应当顺利锁定
        val steady = synthesizeRealisticPluckWithNoise(110.0, 0.75, snrDb = 20.0, seed = 7)
        off = 0
        var lockedReached = false
        while (off + hopSize <= steady.size) {
            System.arraycopy(steady, off, chunk, 0, hopSize)
            val res = engine.pushPcm16(chunk, hopSize, standardTargets, null)
            if (res != null && res.locked && res.matchedString == 5) {
                lockedReached = true
            }
            off += hopSize
        }
        assertTrue("Holding steady on A2 for >0.5s should lock", lockedReached)
    }

    @Test
    fun testSelfPlaybackMuteWindowBlocksDetection() {
        val engine = PitchDspEngine(sampleRate, windowSize, hopSize)
        val pcm = synthesizeRealisticPluckWithNoise(196.0, 0.6, snrDb = 25.0, seed = 9)
        engine.muteDetectionForFrames(10)

        val chunk = ShortArray(hopSize)
        var off = 0
        var mutedChecks = 0
        while (off + hopSize <= pcm.size && mutedChecks < 8) {
            System.arraycopy(pcm, off, chunk, 0, hopSize)
            val res = engine.pushPcm16(chunk, hopSize, standardTargets, null)
            off += hopSize
            if (res != null) {
                mutedChecks++
                assertTrue("Frames inside mute window must return silent", res.silent)
                assertFalse(res.locked)
            }
        }
        assertTrue(mutedChecks > 0)
    }

    @Test
    fun testFourLayerAntiStringBreakSafetyGuard() {
        val guard = TunerSafetyGuard()
        val targetE4 = 329.63

        // Layer 1: Standard over-tension thresholds (+2.0 st caution, +3.5 st danger)
        val cautionRes = guard.evaluate(
            detectedHz = targetE4 * Math.pow(2.0, 2.2 / 12.0),
            targetHz = targetE4,
            isNewStringMode = false,
            nowMs = 1000L
        )
        assertEquals(TunerSafetyAlertLevel.CAUTION_HIGH_TENSION, cautionRes.level)
        assertFalse(cautionRes.triggerHapticWarning)

        val dangerRes = guard.evaluate(
            detectedHz = targetE4 * Math.pow(2.0, 3.8 / 12.0),
            targetHz = targetE4,
            isNewStringMode = false,
            nowMs = 3000L
        )
        assertEquals(TunerSafetyAlertLevel.DANGER_OVER_TARGET, dangerRes.level)
        assertTrue(dangerRes.triggerHapticWarning)
        assertTrue(dangerRes.turnDirection.contains("调低"))

        // Layer 2: Octave confusion detection (+12 st harmonic)
        guard.reset()
        val octHigh = guard.evaluate(
            detectedHz = targetE4 * 2.0,
            targetHz = targetE4,
            isNewStringMode = false,
            nowMs = 4000L
        )
        assertEquals(TunerSafetyAlertLevel.OCTAVE_CONFUSION, octHigh.level)
        assertTrue(octHigh.triggerHapticWarning)

        // Layer 3: Rapid tension rate-of-change (> +2.5 st inside 1.5s while > +0.8 st above target)
        guard.reset()
        guard.evaluate(
            detectedHz = targetE4 * Math.pow(2.0, -1.5 / 12.0),
            targetHz = targetE4,
            isNewStringMode = false,
            nowMs = 5000L
        )
        val rapidRes = guard.evaluate(
            detectedHz = targetE4 * Math.pow(2.0, 1.4 / 12.0), // +2.9 st delta inside 800ms!
            targetHz = targetE4,
            isNewStringMode = false,
            nowMs = 5800L
        )
        assertEquals(TunerSafetyAlertLevel.DANGER_OVER_TARGET, rapidRes.level)
        assertTrue(rapidRes.triggerHapticWarning)

        // Layer 4: New-string tight threshold (+1.5 caution, +2.5 danger) & honest physical disclaimer
        guard.reset()
        val newStrDanger = guard.evaluate(
            detectedHz = targetE4 * Math.pow(2.0, 2.7 / 12.0),
            targetHz = targetE4,
            isNewStringMode = true,
            nowMs = 8000L
        )
        assertEquals(TunerSafetyAlertLevel.DANGER_OVER_TARGET, newStrDanger.level)
        assertTrue(newStrDanger.warningBody.contains("无法直接测量"))

        // Layer 3b: Wrong-direction guard (3 ascending samples already > +0.5 st)
        guard.reset()
        guard.evaluate(targetE4 * Math.pow(2.0, 0.6 / 12.0), targetE4, false, nowMs = 1000L)
        guard.evaluate(targetE4 * Math.pow(2.0, 0.9 / 12.0), targetE4, false, nowMs = 1400L)
        val wrongDirRes = guard.evaluate(targetE4 * Math.pow(2.0, 1.2 / 12.0), targetE4, false, nowMs = 1800L)
        assertEquals(TunerSafetyAlertLevel.DANGER_OVER_TARGET, wrongDirRes.level)
        assertTrue(wrongDirRes.triggerHapticWarning)
        assertTrue(wrongDirRes.warningTitle.contains("拧反"))
        assertTrue(wrongDirRes.turnDirection.contains("相反"))

        // Layer 3c: Stalled-pitch / wrong-peg watchdog (>= 4 flat samples >= 3.5s at -2.0 st)
        guard.reset()
        val stalledHz = targetE4 * Math.pow(2.0, -2.0 / 12.0)
        guard.evaluate(stalledHz, targetE4, false, nowMs = 0L)
        guard.evaluate(stalledHz, targetE4, false, nowMs = 1200L)
        guard.evaluate(stalledHz, targetE4, false, nowMs = 2400L)
        val stalledRes = guard.evaluate(stalledHz, targetE4, false, nowMs = 3800L)
        assertEquals(TunerSafetyAlertLevel.CAUTION_HIGH_TENSION, stalledRes.level)
        assertTrue(stalledRes.triggerHapticWarning)
        assertTrue(stalledRes.warningTitle.contains("拧错"))
    }
}
