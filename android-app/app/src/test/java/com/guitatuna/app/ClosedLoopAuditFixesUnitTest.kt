package com.guitatuna.app

import com.guitatuna.app.core.AdaptiveArrangementEngine
import com.guitatuna.app.core.ChordDetectorEngine
import com.guitatuna.app.core.DaishuOfflineBackupManager
import com.guitatuna.app.core.MusicXmlExporter
import com.guitatuna.app.core.NoteHighwayEngine
import com.guitatuna.app.core.OnDeviceTabFileImporter
import com.guitatuna.app.core.ScoreInformedSustainMasker
import com.guitatuna.app.core.ScoreTheoryEngine
import com.guitatuna.app.core.ScoreTrustPolicy
import com.guitatuna.app.core.StrokeAction
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.data.SongStems
import com.guitatuna.app.data.TabEvent
import com.guitatuna.app.data.TabMeasure
import com.guitatuna.app.data.TabNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import kotlin.math.PI
import kotlin.math.sin

class ClosedLoopAuditFixesUnitTest {

    @Test
    fun slashChordTranspositionAndDegreeConversionWorkForBassNote() {
        assertEquals("D/F#", ScoreTheoryEngine.transformChord("F/A", -3, false, false, "F"))
        assertEquals("A/C#", ScoreTheoryEngine.transformChord("G/B", 2, false, false, "G"))
        assertEquals("5/7", ScoreTheoryEngine.transformChord("G/B", 0, false, true, "C"))
        assertEquals("1/3", ScoreTheoryEngine.transformChord("C/E", 0, false, true, "C"))
    }

    @Test
    fun honestBarreSimplificationNeverSubstitutesDifferentRootHarmony() {
        // Cm must not be falsely substituted to Am7; instead Capo 3 transforms Cm -> Am
        val plan = AdaptiveArrangementEngine.recommendBeginnerCapoSimplification(
            originalChords = listOf("Cm", "Fm", "G", "Bb"),
            baseKey = "Cm",
            baseCapo = 0,
            knownChords = setOf("Am", "Dm", "Em", "C", "G", "D", "A", "E"),
            instrument = "guitar"
        )
        assertTrue("Expected Capo plan for Cm/Fm/G/Bb", plan != null)
        assertTrue(plan!!.recommendedCapo in 1..7)
        assertTrue(plan.eliminatedBarreCount >= 2)
        assertFalse("Must never map Cm directly to Am7", plan.compiledChords.contains("Am7"))

        // Fm7 must be treated truthfully as a barre chord
        val fm7Plan = AdaptiveArrangementEngine.recommendBeginnerCapoSimplification(
            originalChords = listOf("Fm7", "C"),
            baseKey = "C",
            baseCapo = 0,
            knownChords = setOf("Em7", "Am", "C", "G"),
            instrument = "guitar"
        )
        assertTrue("Fm7 is a barre chord and should trigger Capo suggestion", fm7Plan != null)
    }

    @Test
    fun noteHighwayBuildsRealPluckBlocksForChordlessFingerstyleTab() {
        val song = SongItem(
            id = "fingerstyle_no_chords", title = "Etude", artist = "Anon", category = "Classical",
            license = "PD", instrument = "guitar", tuningId = "guitar_standard", arrangedKey = "E",
            capo = 0, bpm = 90, timeSignature = "4/4", beatsPerBar = 4, difficultyLabel = "L2",
            hasBarre = false, chords = listOf("Em"), simplifiedChords = emptyList(), tags = emptyList(),
            summary = "", chordPro = "", totalMs = 2600L,
            tabMeasures = listOf(
                TabMeasure(
                    listOf(
                        TabEvent(1, 1.0, 1.0, listOf(TabNote(6, 0)), chord = null),
                        TabEvent(1, 2.0, 1.0, listOf(TabNote(3, 0, "h")), chord = null),
                        TabEvent(1, 3.0, 1.0, listOf(TabNote(2, 0)), chord = null),
                        TabEvent(1, 4.0, 1.0, listOf(TabNote(1, 0)), chord = null)
                    )
                )
            ),
            stems = SongStems(emptyList(), emptyList(), emptyList(), emptyList())
        )
        val blocks = NoteHighwayEngine.buildSongHighway(song, 1, 1)
        assertEquals(4, blocks.size)
        assertTrue(blocks.all { it.action == StrokeAction.PLUCK })
        assertEquals(listOf(6, 3, 2, 1), blocks.map { it.targetStringNum })
        assertEquals("S3F0h", blocks[1].label)
    }

    @Test
    fun sustainMaskerAutoDtAndReferenceMaskPathOperateCleanly() {
        val masker = ScoreInformedSustainMasker()
        val bassIdx = 40 - ScoreInformedSustainMasker.MIDI_MIN
        val sal = DoubleArray(ScoreInformedSustainMasker.NUM_BINS)
        sal[bassIdx] = 1.0
        masker.maskSalienceAutoDt(sal, IntArray(0), intArrayOf(40), 1_000_000_000L)

        val decayShort = DoubleArray(ScoreInformedSustainMasker.NUM_BINS)
        decayShort[bassIdx] = 0.85
        val maskedShort = masker.maskSalienceAutoDt(decayShort, intArrayOf(40), intArrayOf(64), 1_000_000_050L)
        assertTrue("Short 50ms frame should apply strong bass sustain mask, got ${maskedShort[bassIdx]}", maskedShort[bassIdx] < 0.35)

        // Verify speaker-reference + sustain mask combined API works end-to-end
        val n = 2048
        val pcm = ShortArray(n) { i ->
            (sin(2.0 * PI * 261.63 * i / 22050.0) * 12000.0).toInt().toShort()
        }
        val ref = FloatArray(n) { i ->
            (sin(2.0 * PI * 110.0 * i / 22050.0) * 0.05).toFloat()
        }
        val templates = mapOf(
            "C" to doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0),
            "G" to doubleArrayOf(0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)
        )
        val res = ChordDetectorEngine.verifyTargetChordWithReferenceAndSustainMask(
            pcm, n, 22050, ref, ref.size, 22050,
            listOf("C", "G"), templates, "C", 0, 0, 0.01, true,
            ScoreInformedSustainMasker(), intArrayOf(40), intArrayOf(48, 52, 55), 1_700_000_000_000L
        )
        assertTrue(res != null)
    }

    @Test
    fun multiPartMusicXmlSelectsGuitarTabAndExportsStrictMusicXml31Fields() {
        val multiPartXml = """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="3.1">
  <part-list>
    <score-part id="P1"><part-name>Vocal Melody</part-name></score-part>
    <score-part id="P2"><part-name>Acoustic Guitar</part-name></score-part>
  </part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>4</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
      <note><pitch><step>C</step><octave>5</octave></pitch><duration>16</duration><type>whole</type></note>
    </measure>
  </part>
  <part id="P2">
    <measure number="1">
      <attributes><divisions>4</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
      <harmony><root><root-step>G</root-step></root><kind>major</kind><bass><bass-step>B</bass-step></bass></harmony>
      <note><pitch><step>B</step><octave>2</octave></pitch><duration>6</duration><type>quarter</type><dot/>
        <notations><technical><string>5</string><fret>2</fret><down-bow/><bend><bend-alter>2</bend-alter></bend></technical></notations>
        <lyric><text>hello</text></lyric></note>
      <note><pitch><step>G</step><octave>3</octave></pitch><duration>10</duration><type>half</type>
        <notations><technical><string>3</string><fret>0</fret><up-bow/></technical></notations></note>
    </measure>
  </part>
</score-partwise>""".trimIndent()

        val imported = OnDeviceTabFileImporter.importFromBytes(multiPartXml.toByteArray(Charsets.UTF_8), "multipart.musicxml")
        assertEquals(listOf("G/B"), imported.chords)
        assertEquals("↓", imported.tabMeasures[0].events[0].stroke)
        assertEquals("↑", imported.tabMeasures[0].events[1].stroke)
        assertEquals("b", imported.tabMeasures[0].events[0].notes[0].tech)
        assertTrue(imported.chordPro.contains("hello"))

        val exported = MusicXmlExporter.exportToMusicXml(imported)
        assertTrue(exported.contains("<bass><bass-step>B</bass-step></bass>"))
        assertTrue(exported.contains("<type>quarter</type>\n        <dot/>"))
        assertTrue(exported.contains("<bend><bend-alter>2</bend-alter></bend>"))
        assertTrue(exported.contains("<down-bow/>"))
        assertTrue(exported.contains("<up-bow/>"))

        // Advisory warning allows playback/follow; blocking warning still fails closed
        val advisorySong = imported.copy(warnings = listOf("GP_COMPLEX_TUPLET_SIMPLIFIED"))
        assertFalse(ScoreTrustPolicy.needsReview(advisorySong))
        assertTrue(ScoreTrustPolicy.canPlayMultiTrackBacking(advisorySong))
        assertFalse(ScoreTrustPolicy.canPublishToPublicCatalog(advisorySong))

        val blockingSong = imported.copy(warnings = listOf("MUSICXML_MULTI_VOICE_CONFLICT"))
        assertTrue(ScoreTrustPolicy.needsReview(blockingSong))
        assertFalse(ScoreTrustPolicy.canPlayMultiTrackBacking(blockingSong))
    }

    @Test
    fun backupBoundedReadOrphanReconciliationAndLicensePersistenceWork() {
        val bigData = ByteArray(4096) { 7 }
        try {
            DaishuOfflineBackupManager.readBoundedBytes(ByteArrayInputStream(bigData), 1024, "BACKUP_TOO_LARGE")
            fail("Expected bounded stream overflow exception")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("BACKUP_TOO_LARGE"))
        }

        val src = Files.createTempDirectory("daishu_44_src").toFile()
        val dst = Files.createTempDirectory("daishu_44_dst").toFile()
        try {
            File(src, "custom_tunings_v1.json").writeText("""[{"id":"c1"}]""", Charsets.UTF_8)
            File(src, "billing").apply { mkdirs() }
            File(src, "billing/license.dat").writeText("DAISHU-LIC/v1\nproductId=pro_lifetime\n", Charsets.UTF_8)

            // Seed orphan WAV-less mic take on target device
            val dstMic = File(dst, "recordings/practice_mic").apply { mkdirs() }
            File(dstMic, "orphan_take.json").writeText("{}", Charsets.UTF_8)

            val (archive, _) = DaishuOfflineBackupManager.exportToBytes(src, "4.4.0-rc1")
            DaishuOfflineBackupManager.restoreFromBytes(archive, dst)

            assertTrue("billing/license.dat must persist across migration", File(dst, "billing/license.dat").isFile)
            assertFalse("Orphan mic take must be reconciled away", File(dstMic, "orphan_take.json").exists())
        } finally {
            src.deleteRecursively()
            dst.deleteRecursively()
        }
    }
}
