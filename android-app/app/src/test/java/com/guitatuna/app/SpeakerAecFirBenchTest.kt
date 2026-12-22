package com.guitatuna.app

import com.guitatuna.app.core.ChordDetectorEngine
import com.guitatuna.app.core.SpeakerReferenceCanceller
import com.guitatuna.app.data.CatalogRepository
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

class SpeakerAecFirBenchTest {

    private val micSr = 22050
    private val refSr = 48000

    private fun loadChromaLookup(): Map<String, DoubleArray> {
        val candidates = listOf(
            File("src/main/assets/catalog.json"),
            File("app/src/main/assets/catalog.json"),
            File("android-app/app/src/main/assets/catalog.json")
        )
        val file = candidates.firstOrNull { it.exists() }
        if (file != null) {
            val bundle = CatalogRepository.parseCatalogJson(file.readText(Charsets.UTF_8))
            return CatalogRepository.buildChromaLookup(bundle.chords)
        }
        return mapOf(
            "C" to doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0),
            "G" to doubleArrayOf(0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0),
            "Am" to doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0),
            "Em" to doubleArrayOf(0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)
        )
    }

    private fun synthRef48k(durationSec: Double, midis: IntArray, amp: Double = 0.24): FloatArray {
        val n = (durationSec * refSr).roundToInt()
        val out = FloatArray(n)
        for (i in 0 until n) {
            val t = i.toDouble() / refSr
            var s = 0.0
            for (m in midis) {
                val f = 440.0 * Math.pow(2.0, (m - 69.0) / 12.0)
                s += sin(2.0 * PI * f * t) * 0.72 + sin(2.0 * PI * 2.0 * f * t) * 0.28
            }
            out[i] = (s / midis.size * amp).toFloat()
        }
        return out
    }

    private fun synthMultiTapSpeakerEchoAtMicSr(
        ref48k: FloatArray,
        latencyMs: Int,
        micLen: Int
    ): DoubleArray {
        val centerLag = latencyMs * (micSr / 1000.0)
        val taps = arrayOf(
            0.0 to 0.72,
            6.0 to 0.36,
            18.0 to 0.24,
            44.0 to 0.16
        )
        val ratio = refSr.toDouble() / micSr
        val out = DoubleArray(micLen)
        for (i in 0 until micLen) {
            var sum = 0.0
            for ((off, gain) in taps) {
                val refIdx = ((ref48k.size - 1) - (micLen - 1 - i + centerLag + off) * ratio).toInt()
                    .coerceIn(0, ref48k.size - 1)
                sum += ref48k[refIdx] * gain
            }
            out[i] = sum
        }
        return out
    }

    @Test
    fun testMultiTapFirCancelsReverberantSpeakerEchoAndProtectsDoubleTalk() {
        val chroma = loadChromaLookup()
        val ref48k = synthRef48k(0.45, intArrayOf(45, 52, 57, 60, 64), amp = 0.25)
        val micLen = 2048
        val latMs = 65
        val echo = synthMultiTapSpeakerEchoAtMicSr(ref48k, latMs, micLen)
        val echoPcm = ShortArray(micLen) { i ->
            (echo[i] * 32767.0).roundToInt().coerceIn(-32767, 32767).toShort()
        }

        val cancelEcho = SpeakerReferenceCanceller.cancel(
            echoPcm, micLen, micSr, ref48k, ref48k.size, refSr, latMs
        )
        assertTrue(
            "Multi-tap FIR AEC must suppress smeared speaker RIR echo > 20 dB (got ${cancelEcho.suppressionDb} dB)",
            cancelEcho.suppressionDb > 20.0
        )
        assertTrue("Reverberant pure speaker echo must trigger echoDominated", cancelEcho.echoDominated)

        val verifiedPureEcho = ChordDetectorEngine.verifyTargetChordWithReference(
            echoPcm, micLen, micSr, ref48k, ref48k.size, refSr,
            listOf("C", "G", "Am", "Em"), chroma, "Am", 0, latMs, 0.0
        )
        assertTrue(verifiedPureEcho.silent)
        assertFalse(verifiedPureEcho.targetMatched)

        // Double-talk: player plays C chord cleanly while speaker emits reverberant Am chord echo
        val cMidis = intArrayOf(48, 52, 55, 60, 64)
        val out = DoubleArray(micLen)
        for (i in 0 until micLen) {
            val t = i.toDouble() / micSr
            var s = 0.0
            for (m in cMidis) {
                val f = 440.0 * Math.pow(2.0, (m - 69.0) / 12.0)
                s += sin(2.0 * PI * f * t) * 0.70 + sin(2.0 * PI * 2.0 * f * t) * 0.30
            }
            out[i] = (s / cMidis.size) * 0.17 + echo[i] * 0.75
        }
        val mixedPcm = ShortArray(micLen) { i ->
            (out[i] * 32767.0).roundToInt().coerceIn(-32767, 32767).toShort()
        }

        val cancelDouble = SpeakerReferenceCanceller.cancel(
            mixedPcm, micLen, micSr, ref48k, ref48k.size, refSr, latMs
        )
        assertTrue("Double-talk suppression must stay positive (got ${cancelDouble.suppressionDb} dB)", cancelDouble.suppressionDb > 2.0)

        val verifiedDouble = ChordDetectorEngine.verifyTargetChordWithReference(
            mixedPcm, micLen, micSr, ref48k, ref48k.size, refSr,
            listOf("C", "G", "Am", "Em"), chroma, "C", 0, latMs, 0.0
        )
        assertEquals("C", verifiedDouble.detectedChord)
        assertTrue("Target C must match under reverberant Am speaker echo", verifiedDouble.targetMatched)
    }
}
