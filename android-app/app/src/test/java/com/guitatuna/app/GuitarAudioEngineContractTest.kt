package com.guitatuna.app

import com.guitatuna.app.core.AndroidGuitarAudioEngine
import com.guitatuna.app.core.AudioEngineDiagnostics
import com.guitatuna.app.core.GuitarAudioEngine
import com.guitatuna.app.core.NativeGuitarEngineBridge
import com.guitatuna.app.core.PlaybackPlanCompiler
import com.guitatuna.app.core.StemKind
import com.guitatuna.app.core.SwitchableGuitarAudioEngine
import com.guitatuna.app.data.BassStemEvent
import com.guitatuna.app.data.CatalogRepository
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
import java.nio.ByteBuffer
import java.nio.ByteOrder

class GuitarAudioEngineContractTest {

    private fun buildTestSong(): SongItem {
        val lead = listOf(
            LeadStemEvent(0L, listOf(64)),
            LeadStemEvent(500L, listOf(67)),
            LeadStemEvent(1000L, listOf(69))
        )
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
            TabMeasure(listOf(TabEvent(1, 1.0, 1.0, listOf(TabNote(1, 0, "s")), "C", "↓", ""))),
            TabMeasure(listOf(TabEvent(2, 1.0, 1.0, listOf(TabNote(1, 3, "h")), "G", "↑", "")))
        )
        return SongItem(
            id = "contract_test_song",
            title = "Contract Test",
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
    fun testPlaybackPlanCompilerGpl1BinaryFormatAndOrdering() {
        val song = buildTestSong()
        val plan = PlaybackPlanCompiler.compile(song)

        assertEquals(
            PlaybackPlanCompiler.HEADER_BYTES + plan.eventCount * PlaybackPlanCompiler.RECORD_BYTES,
            plan.gpl1Bytes.size
        )
        assertTrue(plan.eventCount >= 20)
        assertEquals(listOf("C", "G"), plan.barChords)

        val buf = ByteBuffer.wrap(plan.gpl1Bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(PlaybackPlanCompiler.GPL1_MAGIC, buf.getInt())
        assertEquals(1.toShort(), buf.getShort()) // version
        assertEquals(960.toShort(), buf.getShort()) // ppq
        assertEquals(120.toShort(), buf.getShort()) // bpm
        assertEquals(4.toShort(), buf.getShort()) // beatsPerBar
        assertEquals(2, buf.getInt()) // totalBars
        assertEquals(7680, buf.getInt()) // totalTicks
        assertEquals(plan.eventCount, buf.getInt())
        assertEquals(0, buf.getInt()) // loopStartTick
        assertEquals(7680, buf.getInt()) // loopEndTick

        var prevTick = -1
        var sawSlideLead = false
        var sawChuck = false
        var sawUpstroke = false
        for (i in 0 until plan.eventCount) {
            val tick = buf.getInt()
            buf.getInt() // durationTicks
            val stem = buf.get().toInt() and 0xFF
            buf.get() // stringChannel
            buf.get() // midiNote
            buf.get() // velocity
            val articulation = buf.get().toInt() and 0xFF
            buf.get() // drumType
            buf.get() // panQ7
            buf.get() // flags

            assertTrue("Events must be non-decreasing by tick", tick >= prevTick)
            prevTick = tick
            if (stem == 0 && articulation == 3) sawSlideLead = true
            if (stem == 1 && articulation == 2) sawChuck = true
            if (stem == 1 && articulation == 1) sawUpstroke = true
        }

        assertTrue("Expected slide technique on lead stem", sawSlideLead)
        assertTrue("Expected folk chuck enrichment on guitar stem", sawChuck)
        assertTrue("Expected upstroke enrichment on guitar stem", sawUpstroke)
    }

    @Test
    fun testMuteMaskAndInterfaceCompatibility() {
        assertEquals(0, PlaybackPlanCompiler.muteMaskFromStems(emptySet()))
        assertEquals(0b1010, PlaybackPlanCompiler.muteMaskFromStems(setOf(StemKind.GUITAR, StemKind.DRUMS)))
        assertEquals(0b1111, PlaybackPlanCompiler.muteMaskFromStems(StemKind.entries.toSet()))

        // Pure JVM should safely report native library unavailable without crashing
        assertFalse(NativeGuitarEngineBridge.isNativeLoaded)
        // Native, Legacy, and Switchable proxy all implement GuitarAudioEngine
        assertTrue(GuitarAudioEngine::class.java.isAssignableFrom(AndroidGuitarAudioEngine::class.java))
        assertTrue(
            GuitarAudioEngine::class.java.isAssignableFrom(
                com.guitatuna.app.core.NativeOboeAudioEngine::class.java
            )
        )
        assertTrue(GuitarAudioEngine::class.java.isAssignableFrom(SwitchableGuitarAudioEngine::class.java))
        assertEquals(AudioEngineDiagnostics::class.java.simpleName, "AudioEngineDiagnostics")
    }

    @Test
    fun testV11NylonPreferenceDurationTicksAndAcousticDrumMapping() {
        val lead = listOf(LeadStemEvent(0L, listOf(64), velocity = 0.9, durMs = 1000L))
        val drums = listOf(
            DrumStemEvent(0L, "open_hihat"),
            DrumStemEvent(250L, "crash"),
            DrumStemEvent(500L, "ride")
        )
        val song = SongItem(
            id = "v11_test",
            title = "V11 Test",
            artist = "Test",
            category = "古典指弹",
            license = "Public Domain",
            instrument = "guitar",
            tuningId = "guitar_standard",
            arrangedKey = "Em",
            capo = 0,
            bpm = 120,
            timeSignature = "4/4",
            beatsPerBar = 4,
            difficultyLabel = "L3",
            hasBarre = false,
            chords = listOf("Em"),
            simplifiedChords = listOf("Em"),
            tags = emptyList(),
            summary = "",
            chordPro = "",
            totalMs = 2000L,
            tabMeasures = listOf(TabMeasure(listOf(TabEvent(1, 1.0, 2.0, listOf(TabNote(1, 0, "")), "Em")))),
            stems = SongStems(lead, emptyList(), emptyList(), drums),
            qualityTier = "L3",
            preferNylon = true,
            sourceReference = "Unit Test"
        )
        val plan = PlaybackPlanCompiler.compile(song)
        val buf = ByteBuffer.wrap(plan.gpl1Bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(PlaybackPlanCompiler.HEADER_BYTES)

        val drumIds = mutableSetOf<Int>()
        var saw1920Lead = false
        var sawPreferNylonFlag = false
        for (i in 0 until plan.eventCount) {
            buf.getInt() // tick
            val durTicks = buf.getInt()
            val stem = buf.get().toInt() and 0xFF
            buf.get()
            buf.get()
            buf.get()
            buf.get()
            val drumType = buf.get().toInt() and 0xFF
            buf.get()
            val flags = buf.get().toInt() and 0xFF
            if (stem == 0 && durTicks == 1920) saw1920Lead = true
            if (stem == 0 && (flags and 1) == 1) sawPreferNylonFlag = true
            if (stem == 3) drumIds.add(drumType)
        }
        assertTrue(saw1920Lead)
        assertTrue(sawPreferNylonFlag)
        assertTrue(drumIds.containsAll(listOf(9, 10, 11)))
    }

    @Test
    fun testPreArrangedArpeggioAndChuckPlanCompilation() {
        val guitar = listOf(
            GuitarStemEvent(0L, listOf(48), "C", upstroke = false, isChuck = false, velocity = 0.88, durMs = 450L),
            GuitarStemEvent(250L, listOf(55), "C", upstroke = false, isChuck = false, velocity = 0.72, durMs = 450L),
            GuitarStemEvent(500L, emptyList(), "C", upstroke = false, isChuck = true, velocity = 0.60),
            GuitarStemEvent(750L, listOf(55, 60, 64), "C", upstroke = true, isChuck = false, velocity = 0.78, durMs = 450L)
        )
        val song = SongItem(
            id = "prearranged_test",
            title = "PreArranged",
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
            chords = listOf("C"),
            simplifiedChords = listOf("C"),
            tags = emptyList(),
            summary = "",
            chordPro = "",
            totalMs = 2000L,
            tabMeasures = listOf(TabMeasure(listOf(TabEvent(1, 1.0, 4.0, listOf(TabNote(5, 3)), "C")))),
            stems = SongStems(
                lead = listOf(LeadStemEvent(0L, listOf(64), velocity = 0.9, durMs = 500L)),
                guitar = guitar,
                bass = listOf(BassStemEvent(0L, 36, velocity = 0.90, durMs = 900L)),
                drums = listOf(
                    DrumStemEvent(0L, "kick", velocity = 0.92),
                    DrumStemEvent(500L, "ride", velocity = 0.75)
                )
            )
        )
        val plan = PlaybackPlanCompiler.compile(song)
        assertTrue(plan.eventCount >= 9)
        val buf = ByteBuffer.wrap(plan.gpl1Bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(PlaybackPlanCompiler.HEADER_BYTES)
        var monoLeadCh8 = false
        var rideRightPan = false
        for (i in 0 until plan.eventCount) {
            buf.getInt() // tick
            buf.getInt() // durationTicks
            val stem = buf.get().toInt() and 0xFF
            val ch = buf.get().toInt() and 0xFF
            buf.get() // midi
            buf.get() // vel
            buf.get() // art
            val drumType = buf.get().toInt() and 0xFF
            val panQ7 = buf.get().toInt()
            buf.get() // flags
            if (stem == 0 && ch == 8) monoLeadCh8 = true
            if (stem == 3 && drumType == 11 && panQ7 >= 50) rideRightPan = true
        }
        assertTrue("Monophonic lead must target channel 8", monoLeadCh8)
        assertTrue("Ride cymbal should pan stereo right", rideRightPan)
    }

    @Test
    fun testCatalogLoudnessTrimParsingAndFallbackTrimClamping() {
        val json = """
            {
              "tunings": [],
              "chords": [],
              "songs": [
                {"id": "s_with_trim", "source_type": "builtin_pd", "source_reference": "Unit Test Verified Fixture", "review_state": "VERIFIED", "confidence_status": "VERIFIED", "loudness_trim_db": -3.25, "tab_measures": [{"events": [{"bar": 1, "beat": 1.0, "dur": 4.0, "chord": "C", "notes": [{"string": 5, "fret": 3}]}]}], "stems": {"lead": [], "guitar": [{"ms": 0, "midis": [48, 52, 55], "chord": "C"}], "bass": [], "drums": []}},
                {"id": "s_clamp_hi", "loudness_trim_db": 12.0},
                {"id": "s_default"}
              ]
            }
        """.trimIndent()
        val bundle = CatalogRepository.parseCatalogJson(json)
        assertEquals(3, bundle.songs.size)
        assertEquals(-3.25f, bundle.songs[0].loudnessTrimDb, 1e-4f)
        assertEquals(6.0f, bundle.songs[1].loudnessTrimDb, 1e-4f)
        assertEquals(0.0f, bundle.songs[2].loudnessTrimDb, 1e-4f)

        val engine = AndroidGuitarAudioEngine()
        try {
            engine.setMasterTrimDb(-9.5f)
            assertEquals(-6.0f, engine.getMasterTrimDbForTest(), 1e-4f)
            engine.startSongPlayback(bundle.songs[0], 1, 1, 1.0, 0, emptySet()) { _, _, _ -> }
            assertEquals(-3.25f, engine.getMasterTrimDbForTest(), 1e-4f)
            engine.stopSongPlayback()
            assertEquals(0.0f, engine.getMasterTrimDbForTest(), 1e-4f)
        } finally {
            engine.shutdown()
        }
    }
}
