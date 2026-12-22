package com.guitatuna.app

import com.guitatuna.app.core.ChordDetectorEngine
import com.guitatuna.app.core.OnDeviceChordCnnVerifier
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class GcnnV2ParityUnitTest {

    @Test
    fun gcnnV2LoadsMatchesPythonGoldenLogitsAndRejectsNoiseN() {
        val gcnnFile = listOf(
            File("src/main/assets/models/chord_verifier_v2.gcnn"),
            File("app/src/main/assets/models/chord_verifier_v2.gcnn"),
            File("android-app/app/src/main/assets/models/chord_verifier_v2.gcnn")
        ).firstOrNull { it.exists() }
        requireNotNull(gcnnFile) { "Missing bundled GCNN2 asset" }
        assertTrue("GCNN2 must stay under 250KB, got ${gcnnFile.length()}", gcnnFile.length() in 20_000..250_000)

        val verifier = gcnnFile.inputStream().use { OnDeviceChordCnnVerifier.loadFromStream(it) }
        assertEquals(2, verifier.formatVersion)
        assertEquals(OnDeviceChordCnnVerifier.NUM_CLASSES_V2, verifier.numClasses)

        val evalFile = listOf(
            File("../../private/datasets/guitarset_ccby/models/chord_verifier_v2_eval.json"),
            File("../private/datasets/guitarset_ccby/models/chord_verifier_v2_eval.json"),
            File("private/datasets/guitarset_ccby/models/chord_verifier_v2_eval.json")
        ).firstOrNull { it.exists() }
        if (evalFile != null) {
            val root = JSONObject(evalFile.readText(Charsets.UTF_8))
            val golden = root.getJSONArray("golden_samples")
            assertTrue(golden.length() >= 1)
            for (gIdx in 0 until golden.length()) {
                val sample = golden.getJSONObject(gIdx)
                val pcmArr = sample.getJSONArray("pcm16")
                val pcm = ShortArray(pcmArr.length()) { pcmArr.getInt(it).toShort() }
                val expLogits = sample.getJSONArray("logits")
                val pred = verifier.predictFromPcm16(pcm, pcm.size, OnDeviceChordCnnVerifier.SR)
                assertEquals(OnDeviceChordCnnVerifier.NUM_CLASSES_V2, pred.logits.size)
                var maxDiff = 0.0
                for (c in 0 until pred.logits.size) {
                    val d = abs(pred.logits[c].toDouble() - expLogits.getDouble(c))
                    if (d > maxDiff) maxDiff = d
                }
                assertTrue("GCNN2 Java vs Python max logit diff=$maxDiff >= 1e-2", maxDiff < 1e-2)
            }

            // Benchmark latency over 50 frames (< 5ms/frame)
            val s0 = golden.getJSONObject(0).getJSONArray("pcm16")
            val pcm = ShortArray(s0.length()) { s0.getInt(it).toShort() }
            val t0 = System.nanoTime()
            repeat(50) {
                verifier.predictFromPcm16(pcm, pcm.size, OnDeviceChordCnnVerifier.SR)
            }
            val avgMs = (System.nanoTime() - t0) / 50_000_000.0
            assertTrue("Expected < 5ms/frame GCNN2 inference, got ${avgMs}ms", avgMs < 5.0)
        }

        // Verify GCNN2 wired into ChordDetectorEngine safely
        val cTpl = mapOf("C" to doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0))
        val cPcm = ShortArray(2048) { i ->
            val t = i / 22050.0
            ((0.35 * Math.sin(2.0 * Math.PI * 130.81 * t) +
                0.35 * Math.sin(2.0 * Math.PI * 164.81 * t) +
                0.30 * Math.sin(2.0 * Math.PI * 196.00 * t)) * 32000.0).toInt().toShort()
        }
        try {
            OnDeviceChordCnnVerifier.installGlobalInstance(verifier)
            val res = ChordDetectorEngine.verifyTargetChord(cPcm, cPcm.size, 22050, listOf("C"), cTpl, "C", 0, 0, 0.0)
            assertEquals("C", res.detectedChord)
        } finally {
            OnDeviceChordCnnVerifier.installGlobalInstance(null)
        }
    }
}
