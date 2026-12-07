package com.guitatuna.app

import com.guitatuna.app.core.InstrumentPreset
import com.guitatuna.app.core.PlayAlongSessionStats
import com.guitatuna.app.core.RecordedPluckEvent
import com.guitatuna.app.core.StrokeAction
import com.guitatuna.app.core.VirtualGuitarEngine
import com.guitatuna.app.core.VirtualGuitarTake
import com.guitatuna.app.core.VirtualGuitarTakeStore
import com.guitatuna.app.data.CatalogBundle
import com.guitatuna.app.data.CatalogRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 阶段 1 + 阶段 2 + 阶段 3 拟真吉他演奏台、乐器预设、录音/WAV 导出与连续演奏引擎单元测试
 */
class VirtualGuitarStageUnitTest {

    private fun loadCatalog(): CatalogBundle {
        val candidates = listOf(File("src/main/assets/catalog.json"), File("app/src/main/assets/catalog.json"))
        val catFile = candidates.firstOrNull { it.isFile } ?: error("catalog.json not found")
        return CatalogRepository.parseCatalogJson(catFile.readText(Charsets.UTF_8))
    }

    @Test
    fun testInstrumentPresetPitchCapoAndToneHelpers() {
        // 6弦标准调弦空弦 E2=40，按 5 品 + Capo 2 = MIDI 47 (B2)
        val midiB2 = VirtualGuitarEngine.midiForStringFret(openMidi = 40, fret = 5, capo = 2)
        assertEquals(47, midiB2)
        assertEquals("B2", VirtualGuitarEngine.midiToNoteName(midiB2))

        // A4 = 440Hz
        assertEquals(440.0, VirtualGuitarEngine.midiToHz(69, 440.0), 0.01)
        // E1 bass (MIDI 28) ~ 41.20 Hz
        assertEquals(41.20, VirtualGuitarEngine.midiToHz(28, 440.0), 0.05)

        // Bridge position produces brighter (lower) warmth than neck position
        val warmNeck = VirtualGuitarEngine.warmthForPluckPosition(0.05f, isNylon = false, isBass = false)
        val brightBridge = VirtualGuitarEngine.warmthForPluckPosition(0.95f, isNylon = false, isBass = false)
        assertTrue("Neck warmth ($warmNeck) must exceed bridge warmth ($brightBridge)", warmNeck > brightBridge)

        // Swipe velocity maps monotonically within safe gain bounds
        val soft = VirtualGuitarEngine.gainFromSwipeSpeed(180f)
        val hard = VirtualGuitarEngine.gainFromSwipeSpeed(3200f)
        assertTrue(soft in 0.20..0.60)
        assertTrue(hard in 0.20..0.60)
        assertTrue(hard > soft)

        val bundle = loadCatalog()
        val ukuPreset = InstrumentPreset.fromTuning(bundle.tunings.first { it.id == "ukulele_standard" })
        val bassPreset = InstrumentPreset.fromTuning(bundle.tunings.first { it.id == "bass_standard_4" })
        val nylonPreset = InstrumentPreset.fromTuning(bundle.tunings.first { it.id == "guitar_standard" }, currentTimbreMode = 1)
        assertEquals(InstrumentPreset.UKULELE, ukuPreset)
        assertEquals(InstrumentPreset.BASS, bassPreset)
        assertEquals(InstrumentPreset.NYLON_GUITAR, nylonPreset)
    }

    @Test
    fun testChordBankAndVoicingResolutionAcrossInstruments() {
        val bundle = loadCatalog()

        val cBank = VirtualGuitarEngine.chordBankForKey("C", "guitar")
        assertTrue(cBank.containsAll(listOf("C", "Dm", "Em", "F", "G", "Am")))

        val guitarC = VirtualGuitarEngine.resolveChordFrets("C", "guitar", 6, bundle.chords)
        assertEquals(listOf(-1, 3, 2, 0, 1, 0), guitarC)
        // C chord bass root is on string index 1 -> 5th string (A string, 3rd fret)
        assertEquals(1, VirtualGuitarEngine.bassRootStringIndex(guitarC))

        val ukuC = VirtualGuitarEngine.resolveChordFrets("C", "ukulele", 4, bundle.chords)
        assertEquals(4, ukuC.size)
        assertEquals(listOf(0, 0, 0, 3), ukuC)

        val bassG = VirtualGuitarEngine.resolveChordFrets("G", "bass", 4, bundle.chords)
        assertEquals(4, bassG.size)
        assertEquals(3, bassG[0]) // E string fret 3 = G1
    }

    @Test
    fun testTakeStoreSerializationAndWavRender() {
        val sampleTake = VirtualGuitarTake(
            id = "vg_test_01",
            name = "民谣钢弦 · 测试录音",
            createdAtMs = 1_765_100_000_000L,
            instrumentId = InstrumentPreset.STEEL_GUITAR.id,
            tuningId = "guitar_standard",
            capo = 2,
            timbreMode = 2,
            durationMs = 1400L,
            events = listOf(
                RecordedPluckEvent(0L, 5, 3, 50, 0.45, 0.25, false, "C"),
                RecordedPluckEvent(240L, 3, 0, 57, 0.40, 0.22, false, "C"),
                RecordedPluckEvent(480L, 2, 1, 62, 0.38, 0.20, false, "C")
            )
        )

        val json = VirtualGuitarTakeStore.serializeTakesToJson(listOf(sampleTake))
        val restored = VirtualGuitarTakeStore.parseTakesFromJson(json)
        assertEquals(1, restored.size)
        assertEquals(sampleTake.id, restored[0].id)
        assertEquals(sampleTake.capo, restored[0].capo)
        assertEquals(3, restored[0].events.size)
        assertEquals("C", restored[0].events[0].chordSymbol)

        val pcm = VirtualGuitarTakeStore.renderTakeToPcm16(sampleTake, sampleRate = 22050)
        assertTrue("Rendered PCM should not be silent", pcm.any { it.toInt() != 0 })
        val wav = VirtualGuitarTakeStore.encodePcm16ToWavBytes(pcm, sampleRate = 22050)
        assertEquals(44 + pcm.size * 2, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
    }

    @Test
    fun testStage3PlayAlongStepsAll60SongsAndWaitStepProgression() {
        val bundle = loadCatalog()
        assertTrue("Expected >= 60 songs in catalog.json", bundle.songs.size >= 60)

        val guitarTuning = bundle.tunings.first { it.id == "guitar_standard" }
        val ukuTuning = bundle.tunings.first { it.id == "ukulele_standard" }
        val arpPattern = VirtualGuitarEngine.ALL_PATTERNS.first { it.id == "arp_53231323" }
        val strumPattern = VirtualGuitarEngine.ALL_PATTERNS.first { it.id == "strum_pop_44" }

        // Every one of the 60 catalog songs must yield a valid continuous Play-Along step list
        for (song in bundle.songs) {
            val prog = VirtualGuitarEngine.extractChordProgressionFromSong(song)
            assertTrue("Progression must not be empty for ${song.id}", prog.isNotEmpty())
            val tuning = if (song.instrument == "ukulele") ukuTuning else guitarTuning
            val steps = VirtualGuitarEngine.buildPlayAlongSteps(prog, arpPattern, tuning, bundle.chords, song.instrument)
            assertEquals(prog.size * arpPattern.stepsPerBar, steps.size)
        }

        // Verify Wait-Step mode advances accurately on matching string/strum and holds on wrong input
        val canonSteps = VirtualGuitarEngine.buildPlayAlongSteps(
            listOf("C", "G", "Am", "F"),
            arpPattern,
            guitarTuning,
            bundle.chords,
            "guitar"
        )
        assertEquals(5, canonSteps[0].targetStringNum) // C chord root = 5th string
        assertEquals(3, canonSteps[1].targetStringNum) // next step = 3rd string
        // Bar 1 (G chord) root = 6th string
        assertEquals(6, canonSteps[arpPattern.stepsPerBar].targetStringNum)

        var stats = PlayAlongSessionStats()
        // Wrong string must not advance and resets combo
        val (afterMiss, hitMiss) = VirtualGuitarEngine.advanceWaitStep(stats, canonSteps, playedStringNum = 1)
        assertFalse(hitMiss)
        assertEquals(0, afterMiss.currentStepIndex)
        assertEquals(0, afterMiss.combo)

        // Correct 5th string then 3rd string advances cleanly and builds combo
        val (afterHit1, hit1) = VirtualGuitarEngine.advanceWaitStep(afterMiss, canonSteps, playedStringNum = 5)
        assertTrue(hit1)
        assertEquals(1, afterHit1.currentStepIndex)
        assertEquals(1, afterHit1.combo)

        val (afterHit2, hit2) = VirtualGuitarEngine.advanceWaitStep(afterHit1, canonSteps, playedStringNum = 3)
        assertTrue(hit2)
        assertEquals(2, afterHit2.currentStepIndex)
        assertEquals(2, afterHit2.combo)

        // Verify strum pattern skips REST automatically in Wait-Step mode
        val strumSteps = VirtualGuitarEngine.buildPlayAlongSteps(
            listOf("C", "G"),
            strumPattern,
            guitarTuning,
            bundle.chords,
            "guitar"
        )
        assertEquals(StrokeAction.STRUM_DOWN, strumSteps[0].action)
        assertEquals(StrokeAction.REST, strumSteps[1].action)
        val (afterStrum1, strumHit1) = VirtualGuitarEngine.advanceWaitStep(
            PlayAlongSessionStats(),
            strumSteps,
            playedStrumDown = true
        )
        assertTrue(strumHit1)
        // Step 1 is REST, so next playable step must skip directly to index 2 (STRUM_DOWN)
        assertEquals(2, afterStrum1.currentStepIndex)
    }
}
