package com.guitatuna.app

import com.guitatuna.app.core.ChordDetectorEngine
import com.guitatuna.app.core.OnlineScoreFollower
import com.guitatuna.app.core.SpeakerReferenceCanceller
import com.guitatuna.app.data.CatalogRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * 方向 B2 · Wave 4 外放参考谱减 + 多音谐波增强和弦校验量化回归基准
 * 覆盖：
 *   1. 纯外放串音泄露（无真琴输入）：0% 误触发率，OnlineScoreFollower 零误推进；
 *   2. 强外放干扰（SIR = 0 dB 与 -3 dB，声学延迟 45/65/95 ms）：>= 92% 目标和弦准确率；
 *   3. 近亲易混和弦（C vs Am、G vs Em）及分解琶音谱减后无混淆。
 */
class Wave4RecognitionBenchTest {

    private val micSr = 22050
    private val refSr = 48000

    private val chordMidis = mapOf(
        "C" to intArrayOf(48, 52, 55, 60, 64),
        "G" to intArrayOf(43, 47, 50, 55, 59, 67),
        "Am" to intArrayOf(45, 52, 57, 60, 64),
        "Em" to intArrayOf(40, 47, 52, 55, 59, 64),
        "Fmaj7" to intArrayOf(53, 57, 60, 64),
        "D" to intArrayOf(50, 57, 62, 66),
        "Dm" to intArrayOf(50, 57, 62, 65),
        "A" to intArrayOf(45, 52, 57, 61, 64),
        "E7" to intArrayOf(40, 47, 50, 56, 59, 64),
        "Cadd9" to intArrayOf(48, 52, 55, 62, 67),
        "Em7" to intArrayOf(40, 47, 52, 55, 62, 67)
    )

    private fun loadChromaLookup(): Map<String, DoubleArray> {
        val candidates = listOf(
            File("src/main/assets/catalog.json"),
            File("app/src/main/assets/catalog.json")
        )
        val catFile = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate catalog.json")
        val bundle = CatalogRepository.parseCatalogJson(catFile.readText(Charsets.UTF_8))
        return CatalogRepository.buildChromaLookup(bundle.chords)
    }

    private fun synthesizeChordSignal(midis: IntArray, sr: Int, numSamples: Int, arp: Boolean, amp: Double, phaseOffset: Double = 0.0): DoubleArray {
        val out = DoubleArray(numSamples)
        for ((idx, midi) in midis.withIndex()) {
            val hz = 440.0 * Math.pow(2.0, (midi - 69.0) / 12.0)
            val delaySec = if (arp) idx * 0.014 else idx * 0.003
            for (i in 0 until numSamples) {
                val t = i.toDouble() / sr - delaySec
                if (t < 0.0) continue
                val env = (1.0 - exp(-t / 0.005)) * exp(-t / 1.4)
                val ph = 2.0 * PI * hz * t + phaseOffset + idx * 0.17
                out[i] += env * (0.62 * sin(ph) + 0.26 * sin(2.0 * ph) + 0.12 * sin(3.0 * ph))
            }
        }
        val rms = kotlin.math.sqrt(out.map { it * it }.average()).coerceAtLeast(1e-9)
        val scale = amp / rms
        for (i in 0 until numSamples) out[i] *= scale
        return out
    }

    private fun synthesizeBackingRef48k(durationSec: Double, interferingMidis: IntArray, amp: Double): FloatArray {
        val n = (refSr * durationSec).toInt()
        val sig = synthesizeChordSignal(interferingMidis, refSr, n, arp = false, amp = amp, phaseOffset = 0.4)
        return FloatArray(n) { i -> sig[i].toFloat() }
    }

    private fun extractEchoAtMicSr(ref48k: FloatArray, latencyMs: Int, echoGain: Double, micLen: Int): DoubleArray {
        // Compute reference sample corresponding to end of current mic frame shifted backward by acoustic latency
        val lagSamples48 = (latencyMs * (refSr / 1000.0)).roundToInt()
        val endRef48 = ref48k.size - lagSamples48
        val step = refSr.toDouble() / micSr
        val out = DoubleArray(micLen)
        val startRef = endRef48 - micLen * step
        for (i in 0 until micLen) {
            val pos = (startRef + i * step).coerceIn(0.0, (ref48k.size - 2).toDouble())
            val idx = pos.toInt()
            val frac = pos - idx
            val v = ref48k[idx] + frac * (ref48k[idx + 1] - ref48k[idx])
            out[i] = v * echoGain
        }
        return out
    }

    @Test
    fun testPureSpeakerLeakageZeroFalseTrigger() {
        val chroma = loadChromaLookup()
        val ref48k = synthesizeBackingRef48k(0.45, chordMidis.getValue("Am"), amp = 0.25)
        val micLen = 2048
        val steps = listOf(
            OnlineScoreFollower.ScoreStep(0, 1, 1.0, "Am", null),
            OnlineScoreFollower.ScoreStep(1, 2, 1.0, "C", "Am"),
            OnlineScoreFollower.ScoreStep(2, 3, 1.0, "G", "C")
        )
        val follower = OnlineScoreFollower(steps, startTimeMs = 0L)
        val pool = listOf("C", "G", "Am", "Em", "Fmaj7", "D")

        var falseTriggers = 0
        val latencies = listOf(45, 65, 95)
        val refTail = if (ref48k.size > 16384) ref48k.copyOfRange(ref48k.size - 16384, ref48k.size) else ref48k

        for ((idx, latMs) in latencies.withIndex()) {
            val echo = extractEchoAtMicSr(ref48k, latMs, echoGain = 0.85, micLen = micLen)
            val pcm = ShortArray(micLen) { i -> (echo[i] * 32767.0).roundToInt().coerceIn(-32767, 32767).toShort() }
            val cancel = SpeakerReferenceCanceller.cancel(pcm, micLen, micSr, refTail, refTail.size, refSr, latMs)
            assertTrue("Pure speaker echo must trigger echoDominated gate", cancel.echoDominated)
            assertTrue("Pure speaker echo suppression must exceed 18 dB (got ${cancel.suppressionDb} dB)", cancel.suppressionDb > 18.0)
            val res = ChordDetectorEngine.verifyTargetChordWithReference(
                pcm, micLen, micSr, refTail, refTail.size, refSr,
                pool, chroma, "Am", 0, latMs, 0.0
            )
            if (!res.silent && res.targetMatched) falseTriggers++
            val adv = follower.onVerifiedChord(res, nowMs = 500L + idx * 400L)
            assertFalse("Pure speaker echo must NEVER advance Wait-Mode follower", adv.advanced)
        }
        assertEquals("Pure speaker leakage false triggers must be 0", 0, falseTriggers)
        assertEquals(0, follower.currentStepIndex)
    }

    @Test
    fun testHighInterferenceChordAccuracyAndArpeggioDiscrimination() {
        val chroma = loadChromaLookup()
        val rng = Random(202606)
        val micLen = 2048
        val pool = chordMidis.keys.toList()
        val interferingOptions = listOf("G", "Em", "Dm", "Fmaj7", "A")
        val sirLevels = listOf(1.0, 1.41) // SIR = 0 dB and -3 dB interference-to-guitar ratio
        val latencies = listOf(45, 65, 95)

        var totalCases = 0
        var correctCases = 0

        for ((cIdx, entry) in chordMidis.entries.withIndex()) {
            val chord = entry.key
            val midis = entry.value
            val interfererName = interferingOptions.first { it != chord && !(chord == "C" && it == "Am") }
            val guitarAmp = 0.14
            val guitarPcm = synthesizeChordSignal(midis, micSr, micLen, arp = (cIdx % 2 == 1), amp = guitarAmp)

            for (echoScale in sirLevels) {
                for (latMs in latencies) {
                    val ref48k = synthesizeBackingRef48k(0.45, chordMidis.getValue(interfererName), amp = guitarAmp)
                    val echoMic = extractEchoAtMicSr(ref48k, latMs, echoGain = echoScale, micLen = micLen)
                    val mixed = ShortArray(micLen) { i ->
                        val noise = rng.nextDouble(-0.004, 0.004)
                        val v = guitarPcm[i] + echoMic[i] + noise
                        (v * 32767.0).roundToInt().coerceIn(-32767, 32767).toShort()
                    }
                    val refTail = if (ref48k.size > 16384) ref48k.copyOfRange(ref48k.size - 16384, ref48k.size) else ref48k
                    val cancel = SpeakerReferenceCanceller.cancel(mixed, micLen, micSr, refTail, refTail.size, refSr, latMs)
                    assertTrue(
                        "Canceller must identify & attenuate double-talk interference (got supp=${cancel.suppressionDb} dB, alpha=${cancel.alpha})",
                        cancel.suppressionDb > 1.8 && cancel.alpha > 0.5
                    )

                    val verified = ChordDetectorEngine.verifyTargetChordWithReference(
                        mixed, micLen, micSr, refTail, refTail.size, refSr,
                        pool, chroma, chord, 10, latMs, 0.0
                    )
                    totalCases++
                    if (verified.targetMatched && verified.detectedChord == chord) {
                        correctCases++
                    }
                }
            }
        }

        val accuracy = correctCases.toDouble() / totalCases.coerceAtLeast(1)
        println("Wave4RecognitionBench accuracy=$correctCases/$totalCases (${(accuracy * 100).roundToInt()}%)")
        assertTrue(
            "Wave 4 verified accuracy under 0dB/-3dB speaker interference must be >= 92%, got ${(accuracy * 100).roundToInt()}% ($correctCases/$totalCases)",
            accuracy >= 0.92
        )

        // Specific close-relative discrimination check: C vs Am & G vs Em with arpeggio
        for ((target, distractor) in listOf("C" to "Am", "Am" to "C", "G" to "Em", "Em" to "G")) {
            val guitar = synthesizeChordSignal(chordMidis.getValue(target), micSr, micLen, arp = true, amp = 0.16)
            val ref48k = synthesizeBackingRef48k(0.45, chordMidis.getValue(distractor), amp = 0.12)
            val echo = extractEchoAtMicSr(ref48k, 65, echoGain = 1.0, micLen = micLen)
            val mixed = ShortArray(micLen) { i ->
                ((guitar[i] + echo[i]) * 32767.0).roundToInt().coerceIn(-32767, 32767).toShort()
            }
            val refTail = if (ref48k.size > 16384) ref48k.copyOfRange(ref48k.size - 16384, ref48k.size) else ref48k
            val res = ChordDetectorEngine.verifyTargetChordWithReference(
                mixed, micLen, micSr, refTail, refTail.size, refSr,
                listOf(target, distractor, "D", "Fmaj7"), chroma, target, 0, 65, 0.0
            )
            assertEquals("Expected $target instead of $distractor", target, res.detectedChord)
            assertTrue("Expected targetMatched=true for $target vs $distractor (conf=${res.confidence})", res.targetMatched)
        }
    }
}
