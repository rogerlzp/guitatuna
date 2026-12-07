package com.guitatuna.app

import com.guitatuna.app.core.PlaybackPlanCompiler
import com.guitatuna.app.data.BassStemEvent
import com.guitatuna.app.data.GuitarStemEvent
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.data.SongStems
import com.guitatuna.app.data.TabEvent
import com.guitatuna.app.data.TabMeasure
import com.guitatuna.app.data.TabNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt

class LetRingCompilerTest {

    private data class DecodedEvent(
        val tick: Int,
        val durationTicks: Int,
        val stem: Int,
        val stringChannel: Int,
        val midiNote: Int
    )

    private fun decodeEvents(bytes: ByteArray): List<DecodedEvent> {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(20)
        val count = buf.getInt()
        buf.position(PlaybackPlanCompiler.HEADER_BYTES)
        return (0 until count).map {
            val tick = buf.getInt()
            val dur = buf.getInt()
            val stem = buf.get().toInt() and 0xFF
            val ch = buf.get().toInt() and 0xFF
            val midi = buf.get().toInt() and 0xFF
            buf.position(buf.position() + 5) // velocity, art, drum, pan, flags
            DecodedEvent(tick, dur, stem, ch, midi)
        }
    }

    @Test
    fun testCommonTonesLetRingWhileNonCommonStopsAtChordPlus25msAndBassStopsAtChord() {
        // 120 BPM => 1 beat = 500 ms = 960 ticks; 1 ms = 1.92 ticks; 25 ms = 48 ticks.
        val chordChroma = mapOf(
            "C" to doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0),   // C, E, G
            "Am" to doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0)   // A, C, E
        )

        val measures = listOf(
            TabMeasure(listOf(TabEvent(1, 1.0, 4.0, listOf(TabNote(5, 3)), chord = "C"))),
            TabMeasure(listOf(TabEvent(2, 1.0, 4.0, listOf(TabNote(5, 0)), chord = "Am")))
        )
        // Bar 2 starts at ms = 2000 (tick = 3840)
        val guitar = listOf(
            GuitarStemEvent(ms = 500L, midis = listOf(55), chord = "C", durMs = 2500L),  // G3 (non-common -> C+25ms)
            GuitarStemEvent(ms = 1000L, midis = listOf(60), chord = "C", durMs = 2500L), // C4 (common -> let-ring)
            GuitarStemEvent(ms = 1250L, midis = listOf(64), chord = "C", durMs = 2500L), // E4 (common -> let-ring)
            GuitarStemEvent(ms = 1500L, midis = listOf(60), chord = "C", durMs = 2500L)  // C4 again on same string (must NOT trim earlier C4 at 1000ms)
        )
        val bass = listOf(
            BassStemEvent(ms = 0L, midi = 36, durMs = 3000L) // C2 -> stops at C (tick 3840)
        )
        val song = SongItem(
            id = "test_let_ring",
            title = "Test Let Ring",
            artist = "Test",
            category = "Test",
            license = "CC0",
            instrument = "guitar",
            tuningId = "guitar_standard",
            arrangedKey = "C",
            capo = 0,
            bpm = 120,
            timeSignature = "4/4",
            beatsPerBar = 4,
            difficultyLabel = "L3",
            hasBarre = false,
            chords = listOf("C", "Am"),
            simplifiedChords = listOf("C", "Am"),
            tags = emptyList(),
            summary = "",
            chordPro = "",
            totalMs = 4000L,
            tabMeasures = measures,
            stems = SongStems(emptyList(), guitar, bass, emptyList())
        )

        val plan = PlaybackPlanCompiler.compile(song, chordChroma)
        val events = decodeEvents(plan.gpl1Bytes)
        val cChangeTick = 3840
        val tail25Ticks = 48 // 25ms @ 120bpm, ppq=960

        val gEvent = events.first { it.stem == 1 && it.midiNote == 55 }
        val gEngineEndTick = gEvent.tick + (gEvent.durationTicks * 1.06).roundToInt()
        assertTrue(
            "Non-common G3 should end at C+25ms ($cChangeTick+$tail25Ticks=${cChangeTick + tail25Ticks}), got $gEngineEndTick",
            abs(gEngineEndTick - (cChangeTick + tail25Ticks)) <= 15
        )

        val cFirstEvent = events.first { it.stem == 1 && it.midiNote == 60 && it.tick == 1920 }
        val cEngineEndTick = cFirstEvent.tick + (cFirstEvent.durationTicks * 1.06).roundToInt()
        assertTrue(
            "Common C4 should let-ring past C+25ms (${cChangeTick + tail25Ticks}) and ignore same-string later note, got $cEngineEndTick",
            cEngineEndTick > cChangeTick + tail25Ticks + 200
        )

        val eEvent = events.first { it.stem == 1 && it.midiNote == 64 }
        val eEngineEndTick = eEvent.tick + (eEvent.durationTicks * 1.06).roundToInt()
        assertTrue(
            "Common E4 should let-ring past C+25ms, got $eEngineEndTick",
            eEngineEndTick > cChangeTick + tail25Ticks + 200
        )

        val bEvent = events.first { it.stem == 2 && it.midiNote == 36 }
        val bEngineEndTick = bEvent.tick + (bEvent.durationTicks * 1.06).roundToInt()
        assertTrue(
            "Bass should stop at chord change ($cChangeTick), got $bEngineEndTick",
            abs(bEngineEndTick - cChangeTick) <= 15
        )
        assertEquals(0, bEvent.tick)
    }
}
