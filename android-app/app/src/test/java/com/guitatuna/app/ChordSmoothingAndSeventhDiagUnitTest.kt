package com.guitatuna.app

import com.guitatuna.app.core.ChordDetectorEngine
import com.guitatuna.app.core.ChordDetectorEngine.VerifiedChordResult
import com.guitatuna.app.core.OnDeviceChordCnnVerifier
import com.guitatuna.app.data.CatalogRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

class ChordSmoothingAndSeventhDiagUnitTest {

    private fun frame(
        silent: Boolean = false,
        detected: String = "",
        matched: Boolean = false,
        conf: Double = 0.0,
        echoRejected: Boolean = false
    ): VerifiedChordResult {
        return VerifiedChordResult(
            silent,
            !silent,
            detected,
            matched,
            conf,
            0.08,
            "PERFECT",
            0,
            if (silent) 0.01 else 0.04,
            "",
            echoRejected
        )
    }

    @Test
    fun skillGraphSeventhChordsExposeDiagnosticsWithoutCrash() {
        val sevenths = listOf("D7", "E7", "G7", "Bm7", "B7")
        val quiet = FloatArray(2048) { 0.0001f }
        for (sym in sevenths) {
            val zh = ChordDetectorEngine.diagnoseMutedStrings(quiet, 22050, sym)
            val en = ChordDetectorEngine.diagnoseMutedStrings(quiet, 22050, sym, true)
            assertTrue("zh diag for $sym", zh.isNotBlank())
            assertTrue("en diag for $sym", en.isNotBlank())
            assertFalse(OnDeviceChordCnnVerifier.isSupportedCanonicalTriad(sym))
        }
    }

    @Test
    fun seventhChordWeakTrebleProducesStringSpecificTip() {
        val d7WeakHigh = FloatArray(2048) { i ->
            val t = i.toDouble() / 22050.0
            (0.42 * sin(2 * PI * 146.83 * t) +
                0.35 * sin(2 * PI * 220.0 * t) +
                0.08 * sin(2 * PI * 369.99 * t)).toFloat()
        }
        val tip = ChordDetectorEngine.diagnoseMutedStrings(d7WeakHigh, 22050, "D7")
        assertTrue("Expected D7 treble mute tip, got: $tip", tip.contains("闷弦诊断") || tip.contains("1弦"))
    }

    @Test
    fun temporalSmootherEchoPassthroughAndReset() {
        val smoother = ChordDetectorEngine.TemporalChordSmoother()
        val echo = frame(echoRejected = true)
        val out = smoother.smooth(echo, "G")
        assertTrue(out.echoRejected)
        smoother.reset()
        val glitch = frame(detected = "Am", matched = false, conf = 0.71)
        val afterReset = smoother.smooth(glitch, "G")
        assertEquals("Am", afterReset.detectedChord)
        assertFalse(afterReset.targetMatched)
    }

    @Test
    fun temporalSmootherTwoOfThreeMatchDebouncesSingleGlitch() {
        val smoother = ChordDetectorEngine.TemporalChordSmoother()
        smoother.smooth(frame(detected = "C", matched = true, conf = 0.78), "C")
        smoother.smooth(frame(detected = "C", matched = true, conf = 0.80), "C")
        val debounced = smoother.smooth(frame(detected = "Am", matched = false, conf = 0.66), "C")
        assertTrue(debounced.targetMatched)
        assertEquals("C", debounced.detectedChord)
        assertTrue(debounced.confidence >= 0.70)
    }

    @Test
    fun temporalSmootherDoesNotInventMatchFromLoneSpike() {
        val smoother = ChordDetectorEngine.TemporalChordSmoother()
        val lone = smoother.smooth(frame(detected = "G", matched = true, conf = 0.88), "G")
        assertTrue(lone.targetMatched)
        val miss = smoother.smooth(frame(detected = "Am", matched = false, conf = 0.55), "G")
        assertFalse(miss.targetMatched)
    }

    @Test
    fun verifyTargetChordRemainsStatelessForEmVersusF() {
        val catFile = listOf(
            File("src/main/assets/catalog.json"),
            File("app/src/main/assets/catalog.json"),
            File("android-app/app/src/main/assets/catalog.json")
        ).firstOrNull { it.isFile } ?: error("catalog.json not found")
        val bundle = CatalogRepository.parseCatalogJson(catFile.readText(Charsets.UTF_8))
        val chroma = CatalogRepository.buildChromaLookup(bundle.chords)
        val emPcm = ShortArray(2048) { i ->
            val t = i.toDouble() / 22050.0
            val v = 0.35 * sin(2 * PI * 82.41 * t) + 0.25 * sin(2 * PI * 164.81 * t) +
                0.20 * sin(2 * PI * 196.00 * t) + 0.20 * sin(2 * PI * 246.94 * t)
            (v * 32000.0).roundToInt().coerceIn(-32767, 32767).toShort()
        }
        val res = ChordDetectorEngine.verifyTargetChord(
            emPcm, emPcm.size, 22050, listOf("Em", "F"), chroma, "Em", 0, 0, 0.0
        )
        assertEquals("Em", res.detectedChord)
        assertTrue(res.targetMatched)
    }
}