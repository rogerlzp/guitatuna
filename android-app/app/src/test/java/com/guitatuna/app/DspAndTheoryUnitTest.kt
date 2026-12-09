package com.guitatuna.app

import com.guitatuna.app.core.AcousticGuitarSynthesizer
import com.guitatuna.app.core.AndroidGuitarAudioEngine
import com.guitatuna.app.core.ChordDetectorEngine
import com.guitatuna.app.core.PitchDspEngine
import com.guitatuna.app.core.ScoreTheoryEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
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

    private fun resample48kTo22050(pcm48k: FloatArray, startSec: Double, endSec: Double): ShortArray {
        val srIn = 48000
        val srOut = 22050
        val startIn = (startSec * srIn).toInt()
        val endIn = (endSec * srIn).toInt().coerceAtMost(pcm48k.size - 2)
        val outLen = ((endSec - startSec) * srOut).toInt()
        val ratio = srIn.toDouble() / srOut
        return ShortArray(outLen) { i ->
            val pos = startIn + i * ratio
            val idx = pos.toInt().coerceIn(startIn, endIn)
            val frac = (pos - idx).toFloat()
            val sample = pcm48k[idx] * (1f - frac) + pcm48k[idx + 1] * frac
            (sample * 32000f).roundToInt().coerceIn(-32767, 32767).toShort()
        }
    }

    @Test
    fun testReferencePluckPitchAccuracyAcrossFretboard() {
        data class NoteSpec(val strNum: Int, val note: String, val midi: Int, val hz: Double)
        val testNotes = listOf(
            NoteSpec(6, "E2", 40, 82.41),
            NoteSpec(5, "A2", 45, 110.00),
            NoteSpec(4, "D3", 50, 146.83),
            NoteSpec(3, "G3", 55, 196.00),
            NoteSpec(2, "B3", 59, 246.94),
            NoteSpec(1, "E4", 64, 329.63),
            NoteSpec(1, "E5", 76, 659.25)
        )
        val targets = testNotes.map { spec ->
            PitchDspEngine.TargetString(spec.strNum, spec.note, spec.note.filter { !it.isDigit() }, spec.midi, spec.hz)
        }

        for (spec in testNotes) {
            val synthesized = AcousticGuitarSynthesizer.synthesizeString(
                freqHz = spec.hz,
                durationSec = 0.65,
                gain = 0.85,
                toneWarmth = 0.22,
                isBass = false,
                exactPitch = true,
                sampleRate = 48000
            )
            assertTrue("Output for ${spec.note} must have no NaN or clipping", synthesized.all { !it.isNaN() && abs(it) <= 1.2f })

            val steady22k = resample48kTo22050(synthesized, 0.06, 0.36)
            val engine = PitchDspEngine(22050, 2048, 512)
            val singleTarget = listOf(
                PitchDspEngine.TargetString(spec.strNum, spec.note, spec.note.filter { !it.isDigit() }, spec.midi, spec.hz)
            )
            val res = engine.pushPcm16(steady22k, steady22k.size, singleTarget, null)
            assertFalse("Pitch detector should detect ${spec.note} (${spec.hz} Hz)", res.silent)
            val centsErr = abs(res.cents)
            assertTrue(
                "Pitch error for ${spec.note} (${spec.hz} Hz) was $centsErr cents (detected ${res.hz} Hz), expected < 1.5 cents",
                centsErr < 1.5
            )
        }
        assertEquals(7, targets.size)
    }

    @Test
    fun testSampleZoneBankHermitePitchShift() {
        AcousticGuitarSynthesizer.SampleZoneBank.clear()
        try {
            val sr = 48000
            val a4 = FloatArray(sr) { i -> sin(2.0 * PI * 440.0 * i / sr).toFloat() * 0.8f }
            AcousticGuitarSynthesizer.SampleZoneBank.registerSampleZone(69, a4, sr)

            val shifted = AcousticGuitarSynthesizer.SampleZoneBank.renderFromSampleBank(
                targetMidi = 70.0, // A#4 = 466.1638 Hz
                durationSec = 0.45,
                gain = 0.8,
                outputSampleRate = sr
            )
            assertNotNull(shifted)
            val buf = shifted!!
            assertTrue(buf.all { !it.isNaN() && abs(it) <= 1.0f })

            val pcm22k = resample48kTo22050(buf, 0.05, 0.35)
            val engine = PitchDspEngine(22050, 2048, 512)
            val res = engine.pushPcm16(
                pcm22k,
                pcm22k.size,
                listOf(PitchDspEngine.TargetString(1, "A#4", "A#", 70, 466.1638)),
                null
            )
            assertFalse(res.silent)
            assertTrue("Shifted sample cents error ${abs(res.cents)} should be < 2.0", abs(res.cents) < 2.0)
        } finally {
            AcousticGuitarSynthesizer.SampleZoneBank.clear()
        }
    }

    @Test
    fun testSampleAccurateMetronomeZeroDrift() {
        val sr = 48000
        val clock = AndroidGuitarAudioEngine.SampleAccurateMetronomeClock(sr)
        clock.start(120, 4)

        val beatIndices = ArrayList<Int>()
        val beatNumbers = ArrayList<Int>()
        for (s in 0 until (sr * 60)) {
            val b = clock.advanceSample()
            if (b > 0) {
                beatIndices.add(s)
                beatNumbers.add(b)
            }
        }
        assertEquals(120, beatIndices.size)
        assertEquals(1, beatNumbers[0])
        assertEquals(2, beatNumbers[1])
        assertEquals(3, beatNumbers[2])
        assertEquals(4, beatNumbers[3])
        assertEquals(1, beatNumbers[4])

        for (i in 1 until beatIndices.size) {
            val errSamples = abs((beatIndices[i] - beatIndices[i - 1]) - 24000)
            assertTrue("Single beat error $errSamples samples must be < 3", errSamples <= 2)
        }
        val expectedLast = 119 * 24000
        val totalDriftMs = abs(beatIndices.last() - expectedLast) * 1000.0 / sr
        assertTrue("Cumulative 60s drift $totalDriftMs ms must be < 0.1 ms", totalDriftMs < 0.1)

        // 非整数周期 137 BPM 检验
        clock.start(137, 3)
        val nonIntBeats = ArrayList<Int>()
        for (s in 0 until (sr * 10)) {
            if (clock.advanceSample() > 0) nonIntBeats.add(s)
        }
        val expectedPeriod = sr * 60.0 / 137.0
        for (i in nonIntBeats.indices) {
            val errMs = abs(nonIntBeats[i] - i * expectedPeriod) * 1000.0 / sr
            assertTrue("Non-integer BPM beat $i drift $errMs ms must be < 0.05 ms", errMs < 0.05)
        }
    }

    @Test
    fun testWavSampleParserLoadsPcm16Mono() {
        val sr = 48000
        val numSamples = 2400
        val dataSize = numSamples * 2
        val wav = ByteArray(44 + dataSize)
        fun putAscii(off: Int, s: String) {
            for (i in s.indices) wav[off + i] = s[i].code.toByte()
        }
        fun putLeInt(off: Int, v: Int) {
            wav[off] = (v and 0xFF).toByte()
            wav[off + 1] = ((v ushr 8) and 0xFF).toByte()
            wav[off + 2] = ((v ushr 16) and 0xFF).toByte()
            wav[off + 3] = ((v ushr 24) and 0xFF).toByte()
        }
        fun putLeShort(off: Int, v: Int) {
            wav[off] = (v and 0xFF).toByte()
            wav[off + 1] = ((v ushr 8) and 0xFF).toByte()
        }

        putAscii(0, "RIFF")
        putLeInt(4, 36 + dataSize)
        putAscii(8, "WAVE")
        putAscii(12, "fmt ")
        putLeInt(16, 16)
        putLeShort(20, 1) // PCM
        putLeShort(22, 1) // Mono
        putLeInt(24, sr)
        putLeInt(28, sr * 2)
        putLeShort(32, 2)
        putLeShort(34, 16)
        putAscii(36, "data")
        putLeInt(40, dataSize)

        for (i in 0 until numSamples) {
            val s = (sin(2.0 * PI * 440.0 * i / sr) * 20000.0).roundToInt().toShort()
            putLeShort(44 + i * 2, s.toInt())
        }

        val parsed = AcousticGuitarSynthesizer.WavSampleParser.parsePcm16MonoWav(wav)
        assertNotNull(parsed)
        val (pcm, parsedSr) = parsed!!
        assertEquals(sr, parsedSr)
        assertEquals(numSamples, pcm.size)

        AcousticGuitarSynthesizer.SampleZoneBank.clear()
        try {
            AcousticGuitarSynthesizer.SampleZoneBank.registerSampleZone(69, pcm, parsedSr)
            assertEquals(1, AcousticGuitarSynthesizer.SampleZoneBank.zoneCount())
        } finally {
            AcousticGuitarSynthesizer.SampleZoneBank.clear()
        }
    }

    @Test
    fun testScoreImportNeverSubstitutesHarmonyOrInventsDefaultChords() {
        assertEquals("F", ScoreTheoryEngine.transformChord("F", 0, true, false, "C"))
        assertEquals("C#m", ScoreTheoryEngine.transformChord("C#m", 0, true, false, "C"))
        assertEquals("Gm", ScoreTheoryEngine.transformChord("Gm", 0, true, false, "C"))
        assertEquals("F#m", ScoreTheoryEngine.transformChord("F#m", 0, true, false, "C"))

        val lyricsOnlyChords = arrayListOf<String>()
        val lyricsOnly = ScoreTheoryEngine.convertWebTextTabToChordPro(
            "只有歌词，没有和弦标记",
            "歌词测试",
            "测试作者",
            lyricsOnlyChords,
            IntArray(2)
        )
        assertTrue("Lyrics-only import must not fabricate a chord progression", lyricsOnlyChords.isEmpty())
        assertFalse("Lyrics-only import must not claim a guessed key", lyricsOnly.contains("{key:"))
        assertFalse("Lyrics-only import must not claim an unprovided tempo", lyricsOnly.contains("{tempo:"))

        val inlineChords = arrayListOf<String>()
        ScoreTheoryEngine.convertWebTextTabToChordPro(
            "[H7]未知和弦标记",
            "非法和弦测试",
            "测试作者",
            inlineChords,
            IntArray(2)
        )
        assertTrue("Unsupported inline chord token must not enter recognized harmony", inlineChords.isEmpty())

        val parsed = ScoreTheoryEngine.parseChordPro(
            "[H7]未识别 [C]有效和弦",
            0,
            false,
            false,
            "C"
        )
        assertEquals(listOf("C"), parsed.usedChords)
    }

}
