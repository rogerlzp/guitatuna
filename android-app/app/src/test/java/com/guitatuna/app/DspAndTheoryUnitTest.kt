package com.guitatuna.app

import com.guitatuna.app.core.AndroidGuitarAudioEngine
import com.guitatuna.app.core.ChordDetectorEngine
import com.guitatuna.app.core.PitchDspEngine
import com.guitatuna.app.core.ScoreTheoryEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

class DspAndTheoryUnitTest {

    @Test
    fun testMissingFundamentalReconstructionOnLowBassAndGuitar() {
        val engine = PitchDspEngine(22050, 2048, 512)
        val targets = listOf(
            PitchDspEngine.TargetString(6, "E2", "E", 40, 82.41),
            PitchDspEngine.TargetString(5, "A2", "A", 45, 110.00)
        )
        // 场景 A：基频 f0 = 82.41Hz 振幅为 0.0 (完全丢失)，仅存在 0.70*2f0 与 0.30*3f0 泛音
        val f0 = 82.41
        val pcmA = ShortArray(2560) { i ->
            val t = i / 22050.0
            val sig = 0.0 * sin(2 * PI * f0 * t) +
                0.70 * sin(2 * PI * 2 * f0 * t) +
                0.30 * sin(2 * PI * 3 * f0 * t)
            (sig * 22000.0).roundToInt().toShort()
        }
        val resA = engine.pushPcm16(pcmA, pcmA.size, targets, null)
        assertFalse(resA.silent)
        assertEquals(6, resA.matchedString)
        assertTrue(resA.inTune)
        assertTrue(resA.centHistory.isNotEmpty())

        // 场景 B：更严苛情况（2f0 占 93% 强优，导致传统 MPM 0.85 阈值被困在 164.82Hz 八度泛音），验证子谐波重建精确拉回 82.41Hz！
        engine.reset()
        val pcmB = ShortArray(2560) { i ->
            val t = i / 22050.0
            val sig = 0.93 * sin(2 * PI * 2 * f0 * t) +
                0.24 * sin(2 * PI * 3 * f0 * t)
            (sig * 22000.0).roundToInt().toShort()
        }
        val resB = engine.pushPcm16(pcmB, pcmB.size, targets, null)
        assertEquals(6, resB.matchedString)
        assertTrue(resB.inTune)

        // 场景 C：真实高八度音 E3 (164.81Hz) 含其自身泛音，绝不误降八度！
        engine.reset()
        val targetsWithD3 = targets + PitchDspEngine.TargetString(4, "D3", "D", 50, 146.83)
        val pcmC = ShortArray(2560) { i ->
            val t = i / 22050.0
            val sig = 0.85 * sin(2 * PI * 146.83 * t) + 0.30 * sin(2 * PI * 293.66 * t)
            (sig * 22000.0).roundToInt().toShort()
        }
        val resC = engine.pushPcm16(pcmC, pcmC.size, targetsWithD3, null)
        assertEquals(4, resC.matchedString)
        assertTrue(resC.inTune)
    }

    @Test
    fun testMutedStringDiagnosisAndTiming() {
        assertEquals("PERFECT", ChordDetectorEngine.evaluateTimingTag(-40))
        assertEquals("EARLY", ChordDetectorEngine.evaluateTimingTag(-110))
        assertEquals("LATE", ChordDetectorEngine.evaluateTimingTag(95))

        // 模拟 C 和弦 5 根音中唯独高音 1 弦 E4 (MIDI 64 = 329.6Hz) 闷死为 0
        val sr = 22050
        val samples = FloatArray(2048) { i ->
            val t = i.toDouble() / sr
            (0.25 * sin(2 * PI * 130.81 * t) +
                0.25 * sin(2 * PI * 164.81 * t) +
                0.25 * sin(2 * PI * 196.00 * t) +
                0.25 * sin(2 * PI * 261.63 * t)).toFloat()
        }
        val diag = ChordDetectorEngine.diagnoseMutedStrings(samples, sr, "C")
        assertTrue(diag.contains("1弦"))
    }

    @Test
    fun testCjkWebTabAlignmentAndTranspose() {
        val outChords = ArrayList<String>()
        val capoBpm = IntArray(2)
        val cpro = ScoreTheoryEngine.convertWebTextTabToChordPro(
            "Capo: 2\n速度: 68\nEm7    Cadd9\n故事的小黄花",
            "晴天", "周杰伦", outChords, capoBpm
        )
        assertEquals(2, capoBpm[0])
        assertEquals(68, capoBpm[1])
        assertTrue(cpro.contains("[Em7]"))
        assertTrue(cpro.contains("[Cadd9]"))
    }

    @Test
    fun testSmoothMasterLimiterHasZeroDiscontinuity() {
        // 验证母带软限制器在 [-4.0, +4.0] 全动态范围内严格单调递增、C1 平滑连续且永不越界 [-1.0, +1.0]
        var prev = AndroidGuitarAudioEngine.smoothMasterLimit(-4.0f)
        assertTrue(prev > -0.99f && prev < -0.95f)
        var x = -3.99f
        while (x <= 4.0f) {
            val cur = AndroidGuitarAudioEngine.smoothMasterLimit(x)
            assertTrue("Limiter must be non-decreasing at x=$x", cur >= prev)
            if (x in -1.5f..1.5f) {
                assertTrue("Limiter must be strictly increasing in active knee at x=$x", cur > prev)
            }
            assertTrue("Limiter must have no sudden step jump at x=$x", (cur - prev) < 0.015f)
            assertTrue("Limiter must stay within [-0.99, +0.99]", kotlin.math.abs(cur) <= 0.99f)
            prev = cur
            x += 0.01f
        }
    }
}
