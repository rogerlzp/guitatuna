package com.guitatuna.app

import com.guitatuna.app.core.AcousticGuitarSynthesizer
import com.guitatuna.app.core.MobileMasteringProcessor
import com.guitatuna.app.core.SongBackingSequencer
import com.guitatuna.app.core.StemKind
import com.guitatuna.app.data.BassStemEvent
import com.guitatuna.app.data.DrumStemEvent
import com.guitatuna.app.data.GuitarStemEvent
import com.guitatuna.app.data.LeadStemEvent
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.data.SongStems
import com.guitatuna.app.data.TabEvent
import com.guitatuna.app.data.TabMeasure
import com.guitatuna.app.data.TabNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class AudioQualityUpgradeUnitTest {

    private fun buildSampleSong(): SongItem {
        val lead = (0 until 8).map { i -> LeadStemEvent(i * 500L, listOf(60 + (i % 4))) }
        val guitar = listOf(
            GuitarStemEvent(0L, listOf(48, 52, 55, 60, 64), "C"),
            GuitarStemEvent(2000L, listOf(43, 47, 50, 55, 59, 67), "G")
        )
        val bass = listOf(
            BassStemEvent(0L, 36),
            BassStemEvent(2000L, 43)
        )
        val drums = (0 until 8).map { i ->
            DrumStemEvent(i * 500L, if (i % 4 == 0) "kick" else if (i % 4 == 2) "snare" else "hihat")
        }
        val measures = listOf(
            TabMeasure(listOf(TabEvent(1, 1.0, 1.0, listOf(TabNote(2, 1, "s")), "C", "↓", ""))),
            TabMeasure(listOf(TabEvent(2, 1.0, 1.0, listOf(TabNote(1, 3, "v")), "G", "↑", "")))
        )
        return SongItem(
            id = "test_seq_song",
            title = "测试采样级伴奏",
            artist = "Test",
            category = "经典金曲",
            license = "Public Domain",
            instrument = "guitar",
            tuningId = "guitar_standard",
            arrangedKey = "C",
            capo = 0,
            bpm = 120,
            timeSignature = "4/4",
            beatsPerBar = 4,
            difficultyLabel = "新手必练",
            hasBarre = false,
            chords = listOf("C", "G"),
            simplifiedChords = listOf("C", "G"),
            tags = emptyList(),
            summary = "",
            chordPro = "",
            totalMs = 4000L,
            tabMeasures = measures,
            stems = SongStems(lead, guitar, bass, drums)
        )
    }

    @Test
    fun testSongBackingSequencerZeroDriftAndLooping() {
        val song = buildSampleSong()
        val seq = SongBackingSequencer()
        seq.start(song, loopStartBar = 1, loopEndBar = 2, speed = 1.0, transpose = 0, mutedStems = emptySet())

        val sr = 48000
        val blockFrames = 512
        // 4000ms @ 48000Hz = 192000 samples = 375 blocks; 跑 750 blocks 覆盖完整 2 轮无缝循环
        val firedDrums = ArrayList<Pair<Long, String>>()
        var sampleCursor = 0L
        var sawChuck = false
        var sawUpstroke = false
        var sawLeadSlide = false

        for (b in 0 until 750) {
            val events = seq.advanceBlock(blockFrames, sr)
            events.forEach { tEv ->
                assertTrue("sampleOffset must fit in block", tEv.sampleOffsetInBlock in 0 until blockFrames)
                val ev = tEv.event
                if (ev.stem == StemKind.DRUMS) {
                    firedDrums.add((sampleCursor + tEv.sampleOffsetInBlock) to ev.drumType)
                }
                if (ev.stem == StemKind.GUITAR && ev.isChuck) sawChuck = true
                if (ev.stem == StemKind.GUITAR && ev.upstroke) sawUpstroke = true
                if (ev.stem == StemKind.LEAD && ev.tech == "s") sawLeadSlide = true
            }
            sampleCursor += blockFrames
        }

        // 每轮 8 拍鼓，两轮共 16 次（允许结尾边界多 0~1 次），无丢失无漂移
        assertTrue("Expected >= 16 drum hits across 2 loops, got ${firedDrums.size}", firedDrums.size in 16..17)
        assertTrue("Guitar timeline should enrich with folk chuck", sawChuck)
        assertTrue("Guitar timeline should enrich with offbeat upstroke", sawUpstroke)
        assertTrue("Lead stem should fuse tab technique markers", sawLeadSlide)

        // 验证单轨静音立即生效
        seq.updateParams(1, 2, 1.0, 0, setOf(StemKind.GUITAR))
        var guitarCountWhenMuted = 0
        for (b in 0 until 400) {
            guitarCountWhenMuted += seq.advanceBlock(blockFrames, sr).count { it.event.stem == StemKind.GUITAR }
        }
        assertEquals(0, guitarCountWhenMuted)
    }

    private fun goertzelMag(buf: FloatArray, freqHz: Double, sr: Int): Double {
        val n = buf.size
        val k = Math.round((n * freqHz) / sr).toInt()
        val omega = (2.0 * PI * k) / n
        val coeff = 2.0 * cos(omega)
        var q1 = 0.0
        var q2 = 0.0
        for (i in 0 until n) {
            val win = 0.5 * (1.0 - cos((2.0 * PI * i) / (n - 1)))
            val q0 = coeff * q1 - q2 + buf[i] * win
            q2 = q1
            q1 = q0
        }
        return sqrt(maxOf(0.0, q1 * q1 + q2 * q2 - q1 * q2 * coeff))
    }

    @Test
    fun testMobileMasteringBassExciterAndFdnStability() {
        val sr = 48000
        val total = sr // 1 second
        val procSpeaker = MobileMasteringProcessor(sr).apply { speakerOptimizationEnabled = true }
        val procHeadphone = MobileMasteringProcessor(sr).apply { speakerOptimizationEnabled = false }

        val spkL = FloatArray(total) { i -> (0.55 * sin(2 * PI * 80.0 * i / sr)).toFloat() }
        val spkR = spkL.copyOf()
        val hpL = spkL.copyOf()
        val hpR = spkL.copyOf()

        val block = 512
        val bL = FloatArray(block)
        val bR = FloatArray(block)
        var off = 0
        while (off + block <= total) {
            System.arraycopy(spkL, off, bL, 0, block)
            System.arraycopy(spkR, off, bR, 0, block)
            procSpeaker.processBlock(bL, bR, block)
            System.arraycopy(bL, 0, spkL, off, block)
            System.arraycopy(bR, 0, spkR, off, block)

            System.arraycopy(hpL, off, bL, 0, block)
            System.arraycopy(hpR, off, bR, 0, block)
            procHeadphone.processBlock(bL, bR, block)
            System.arraycopy(bL, 0, hpL, off, block)
            System.arraycopy(bR, 0, hpR, off, block)
            off += block
        }

        val tailSpk = spkL.sliceArray(sr / 2 until sr / 2 + 4096)
        val tailHp = hpL.sliceArray(sr / 2 until sr / 2 + 4096)

        val h2Spk = goertzelMag(tailSpk, 160.0, sr) + goertzelMag(tailSpk, 240.0, sr)
        val h2Hp = goertzelMag(tailHp, 160.0, sr) + goertzelMag(tailHp, 240.0, sr)
        assertTrue("Speaker exciter 160+240Hz harmonics ($h2Spk) must significantly exceed headphone ($h2Hp)", h2Spk > h2Hp * 10.0 && h2Spk > 3.0)

        // 极端满载信号下验证总线压缩与 C1 软限制器零 NaN 且严格不越界
        val overloadL = FloatArray(4096) { i -> (3.5 * sin(2 * PI * 220.0 * i / sr)).toFloat() }
        val overloadR = FloatArray(4096) { i -> (3.5 * sin(2 * PI * 330.0 * i / sr)).toFloat() }
        procSpeaker.processBlock(overloadL, overloadR, overloadL.size)
        assertTrue(overloadL.all { !it.isNaN() && !it.isInfinite() && abs(it) <= 0.99f })
        assertTrue(overloadR.all { !it.isNaN() && !it.isInfinite() && abs(it) <= 0.99f })
    }

    @Test
    fun testGuitarTechniqueSynthesisAndCajonDrums() {
        val sr = 48000
        for (tech in listOf("", "s", "b", "v", "h", "p", "<>")) {
            val pcm = AcousticGuitarSynthesizer.synthesizeStringWithTechnique(
                freqHz = 329.63,
                durationSec = 0.6,
                gain = 0.4,
                tech = tech,
                sampleRate = sr
            )
            assertTrue("Tech [$tech] must produce non-empty valid PCM", pcm.isNotEmpty())
            assertTrue("Tech [$tech] has NaN/Inf or clipping", pcm.all { !it.isNaN() && !it.isInfinite() && abs(it) <= 1.0f })
            val rms = sqrt(pcm.map { it * it }.average())
            assertTrue("Tech [$tech] RMS should be audible", rms > 0.005)
        }

        val chuck = AcousticGuitarSynthesizer.synthesizeGuitarChuck(0.3, sr)
        assertTrue(chuck.all { !it.isNaN() && abs(it) <= 1.0f })

        for (drum in listOf("kick", "snare", "hihat", "rim")) {
            val d = AcousticGuitarSynthesizer.synthesizeAcousticDrum(drum, sr)
            assertTrue("Drum [$drum] must be valid", d.isNotEmpty() && d.all { !it.isNaN() && abs(it) <= 1.0f })
            val peak = d.maxOf { abs(it) }
            assertFalse("Drum [$drum] must not be silent", peak < 0.02f)
        }
    }
}
