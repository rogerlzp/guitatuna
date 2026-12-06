package com.guitatuna.app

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
    fun testMpmPitchRejectsOctaveHarmonicJump() {
        val engine = PitchDspEngine(22050, 2048, 512)
        val targets = listOf(
            PitchDspEngine.TargetString(6, "E2", "E", 40, 82.41),
            PitchDspEngine.TargetString(5, "A2", "A", 45, 110.00)
        )
        // 构造二次谐波幅值(0.65)大于基频(0.35)的真实木吉他 6弦 E2 信号
        val f0 = 82.41
        val pcm = ShortArray(2560) { i ->
            val t = i / 22050.0
            val sig = 0.35 * sin(2 * PI * f0 * t) +
                0.65 * sin(2 * PI * 2 * f0 * t) +
                0.25 * sin(2 * PI * 3 * f0 * t)
            (sig * 20000.0).roundToInt().toShort()
        }
        val res = engine.pushPcm16(pcm, pcm.size, targets, null)
        assertFalse(res.silent)
        assertEquals(6, res.matchedString)
        assertTrue(res.inTune)
        assertEquals(0, res.cents)
    }

    @Test
    fun testScoreTransposeSimplifyAndDegree() {
        val simplified = ScoreTheoryEngine.transformChord("F", 0, true, false, "C")
        assertEquals("Fmaj7", simplified)

        val deg = ScoreTheoryEngine.transformChord("Am", 0, false, true, "C")
        assertEquals("6m", deg)

        val transposed = ScoreTheoryEngine.transformChord("C", 2, false, false, "C")
        assertEquals("D", transposed)
    }
}
