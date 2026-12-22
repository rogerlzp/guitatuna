package com.guitatuna.app

import com.guitatuna.app.core.ChordConfidenceCalibrator
import com.guitatuna.app.core.ChordDetectorEngine
import com.guitatuna.app.core.OnDeviceChordCnnVerifier
import com.guitatuna.app.core.ScoreInformedSustainMasker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

class CandidatePosteriorAndSustainMaskUnitTest {

    private fun resolveAsset(relPath: String): File {
        val f = listOf(
            File("src/main/assets/$relPath"),
            File("app/src/main/assets/$relPath"),
            File("android-app/app/src/main/assets/$relPath")
        ).firstOrNull { it.isFile }
        return requireNotNull(f) { "Missing asset: $relPath" }
    }

    private fun synthChordPcm(midis: List<Int>, length: Int = 2048, sr: Int = 22050, amp: Double = 0.22): ShortArray {
        val pcm = ShortArray(length)
        for (i in 0 until length) {
            var v = 0.0
            for (m in midis) {
                val freq = 440.0 * Math.pow(2.0, (m - 69.0) / 12.0)
                val t = i.toDouble() / sr
                v += sin(2.0 * PI * freq * t) + 0.35 * sin(4.0 * PI * freq * t)
            }
            val scaled = (v / midis.size.coerceAtLeast(1)) * amp * 32767.0
            pcm[i] = scaled.toInt().coerceIn(-32767, 32767).toShort()
        }
        return pcm
    }

    @Test
    fun conditionalPosteriorFormsValidSimplexAndFocusesOnAllowedCandidates() {
        val gcnnFile = resolveAsset("models/chord_verifier_v2.gcnn")
        val cnn = gcnnFile.inputStream().use { OnDeviceChordCnnVerifier.loadFromStream(it) }
        val pcm = synthChordPcm(listOf(48, 52, 55, 60, 64)) // C major
        val samples = FloatArray(pcm.size) { pcm[it] / 32768.0f }

        val fullPred = cnn.predictFromFloatSamples(samples, samples.size, 22050)
        val cands = listOf("C", "G", "Am", "F", "Dm7")
        val cond = ChordDetectorEngine.computeCandidateConditionalPosterior(cnn, samples, samples.size, 22050, cands)

        assertTrue(cond.containsKey("N"))
        assertTrue(cond.containsKey("EXT"))
        assertTrue(cond.containsKey("C"))
        assertTrue(cond.containsKey("G"))
        assertTrue(cond.containsKey("Am"))
        assertTrue(cond.containsKey("F"))
        assertFalse("Extended chord Dm7 must not occupy a triad slot", cond.containsKey("Dm7"))
        assertFalse("Out-of-candidate chord E must be excluded", cond.containsKey("E"))

        val sum = cond.values.sum()
        assertEquals(1.0, sum, 1e-6)

        val cIdx = OnDeviceChordCnnVerifier.canonicalClassForSymbol("C")
        assertTrue(
            "Masked posterior for in-song chord C (${cond["C"]}) should be >= unconstrained 26-way prob (${fullPred.probs[cIdx]})",
            cond.getValue("C") + 1e-9 >= fullPred.probs[cIdx]
        )
    }

    @Test
    fun calibratorLoadsCandidateRestrictedCurveMonotonically() {
        val assetFile = resolveAsset("models/chord_calibration_v1.json")
        val json = assetFile.readText(Charsets.UTF_8)
        assertTrue(json.contains("candidate_restricted_fusion"))

        val cal = ChordConfidenceCalibrator.fromJson(json)
        var prev = -1.0
        for (i in 0..20) {
            val x = i / 20.0
            val p = cal.calibrateCandidateConditioned(x, true)
            assertTrue(p in 0.0..1.0)
            assertTrue("Candidate fusion curve must be non-decreasing: $prev -> $p", p + 1e-9 >= prev)
            prev = p
        }
    }

    @Test
    fun sustainMaskerSuppressesBassBleedWithoutSuppressingFreshTrebleOrRepluck() {
        val masker = ScoreInformedSustainMasker()
        val bassIdx = 40 - ScoreInformedSustainMasker.MIDI_MIN // E2
        val trebleIdx = 64 - ScoreInformedSustainMasker.MIDI_MIN // E4

        // Beat 1: strong bass E2
        val beat1 = DoubleArray(ScoreInformedSustainMasker.NUM_BINS)
        beat1[bassIdx] = 1.0
        masker.maskSalience(beat1, IntArray(0), intArrayOf(40), 250L)

        // Beat 2: decaying bass E2 bleed + fresh treble E4
        val beat2 = DoubleArray(ScoreInformedSustainMasker.NUM_BINS)
        beat2[bassIdx] = 0.70
        beat2[trebleIdx] = 0.90
        val masked = masker.maskSalience(beat2, intArrayOf(40), intArrayOf(64), 250L)
        assertTrue("Expected >50% suppression on decaying bass bleed, got ${masked[bassIdx]}", masked[bassIdx] < 0.35)
        assertEquals(0.90, masked[trebleIdx], 1e-9)

        // Genuine strong re-pluck of bass E2 (> 1.28x predicted ring) must pass untouched
        val maskerRepluck = ScoreInformedSustainMasker()
        val initRing = DoubleArray(ScoreInformedSustainMasker.NUM_BINS)
        initRing[bassIdx] = 0.40
        maskerRepluck.maskSalience(initRing, IntArray(0), intArrayOf(40), 250L)
        val repluck = DoubleArray(ScoreInformedSustainMasker.NUM_BINS)
        repluck[bassIdx] = 0.95
        val maskedRepluck = maskerRepluck.maskSalience(repluck, intArrayOf(40), intArrayOf(40), 400L)
        assertEquals(0.95, maskedRepluck[bassIdx], 1e-9)
    }

    @Test
    fun verifyFingerstyleStepMatchesFreshTargetAndReportsBleedSuppression() {
        val masker = ScoreInformedSustainMasker()
        val step1Pcm = synthChordPcm(listOf(40, 47)) // E2 + B2 bass sustain
        masker.verifyFingerstyleStep(step1Pcm, step1Pcm.size, 22050, IntArray(0), intArrayOf(40, 47), 200L)

        // Step 2: E2 bleeding faintly + fresh E4 + G4 treble attack
        val step2Pcm = synthChordPcm(listOf(40, 64, 67), amp = 0.25)
        val res = masker.verifyFingerstyleStep(step2Pcm, step2Pcm.size, 22050, intArrayOf(40), intArrayOf(64, 67), 250L)
        assertTrue("Expected fingerstyle step to match E4+G4", res.matched)
        assertTrue(res.confidence >= 0.55)
        assertTrue(res.suppressedBleedRatio > 0.1)
    }
}
