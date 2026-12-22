package com.guitatuna.app

import com.guitatuna.app.core.MusicXmlExporter
import com.guitatuna.app.core.OnDeviceTabFileImporter
import com.guitatuna.app.core.ScoreTrustPolicy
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
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OnDeviceTabImportExportUnitTest {

    private fun sampleSong(): SongItem {
        val measures = listOf(
            TabMeasure(
                listOf(
                    TabEvent(
                        bar = 1, beat = 1.0, dur = 2.0,
                        notes = listOf(TabNote(5, 3, "h"), TabNote(4, 2), TabNote(3, 0)),
                        chord = "C", stroke = "↓", lyric = "la"
                    ),
                    TabEvent(
                        bar = 1, beat = 3.0, dur = 2.0,
                        notes = listOf(TabNote(5, 2), TabNote(4, 0), TabNote(3, 0), TabNote(2, 1)),
                        chord = "Am", stroke = "↑"
                    )
                )
            ),
            TabMeasure(
                listOf(
                    TabEvent(
                        bar = 2, beat = 1.0, dur = 2.0,
                        notes = listOf(TabNote(5, 0), TabNote(4, 2), TabNote(3, 0), TabNote(1, 2)),
                        chord = "D7", stroke = "↓"
                    ),
                    TabEvent(
                        bar = 2, beat = 3.0, dur = 2.0,
                        notes = listOf(TabNote(6, 1), TabNote(4, 3), TabNote(3, 2), TabNote(2, 1), TabNote(1, 0)),
                        chord = "Fmaj7", stroke = "↑"
                    )
                )
            ),
            TabMeasure(
                listOf(
                    TabEvent(
                        bar = 3, beat = 1.0, dur = 2.0,
                        notes = listOf(TabNote(5, 2), TabNote(4, 4), TabNote(3, 4), TabNote(2, 3)),
                        chord = "Bm7", stroke = "↓"
                    ),
                    TabEvent(
                        bar = 3, beat = 3.0, dur = 2.0,
                        notes = listOf(TabNote(5, 3), TabNote(4, 2), TabNote(3, 0), TabNote(2, 1)),
                        chord = "C", stroke = "↑"
                    )
                )
            )
        )
        return SongItem(
            id = "sample_export",
            title = "Roundtrip & <Special> \"Song\"",
            artist = "A & B",
            category = "精选",
            license = "Public Domain",
            instrument = "guitar",
            tuningId = "guitar_standard",
            arrangedKey = "C",
            capo = 2,
            bpm = 96,
            timeSignature = "4/4",
            beatsPerBar = 4,
            difficultyLabel = "入门",
            hasBarre = false,
            chords = listOf("C", "Am", "D7", "Fmaj7", "Bm7"),
            simplifiedChords = emptyList(),
            tags = emptyList(),
            summary = "sample",
            chordPro = "",
            totalMs = 7500L,
            tabMeasures = measures,
            stems = SongStems(emptyList(), emptyList(), emptyList(), emptyList())
        )
    }

    private fun buildZip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            entries.forEach { (name, payload) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(payload)
                zos.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    private fun buildMxl(scoreXml: String, rootPath: String = "scores/main.musicxml"): ByteArray {
        val container = """<?xml version="1.0" encoding="UTF-8"?>
<container><rootfiles><rootfile full-path="$rootPath"/></rootfiles></container>""".toByteArray(Charsets.UTF_8)
        return buildZip(
            "META-INF/container.xml" to container,
            rootPath to scoreXml.toByteArray(Charsets.UTF_8)
        )
    }

    @Test
    fun musicXmlExportImportRoundTripPreservesBarsNotesBpmTimeSignatureAndChords() {
        val original = sampleSong()
        val xml = MusicXmlExporter.exportToMusicXml(original)
        assertTrue(xml.contains("<score-partwise version=\"3.1\""))
        assertTrue(xml.contains("Roundtrip &amp; &lt;Special&gt; &quot;Song&quot;"))
        assertTrue(xml.contains("<clef><sign>TAB</sign><line>5</line></clef>"))

        val imported = OnDeviceTabFileImporter.importFromBytes(xml.toByteArray(Charsets.UTF_8), "roundtrip.musicxml")

        assertEquals(original.title, imported.title)
        assertEquals(original.artist, imported.artist)
        assertEquals(original.bpm, imported.bpm)
        assertEquals(original.timeSignature, imported.timeSignature)
        assertEquals(original.beatsPerBar, imported.beatsPerBar)
        assertEquals(original.capo, imported.capo)
        assertEquals(original.tabMeasures.size, imported.tabMeasures.size)

        val srcNotes = original.tabMeasures.flatMap { m -> m.events.flatMap { it.notes } }
        val dstNotes = imported.tabMeasures.flatMap { m -> m.events.flatMap { it.notes } }
        assertEquals(srcNotes.size, dstNotes.size)
        srcNotes.forEachIndexed { idx, expect ->
            assertEquals(expect.stringNum, dstNotes[idx].stringNum)
            assertEquals(expect.fret, dstNotes[idx].fret)
            assertEquals(expect.tech, dstNotes[idx].tech)
        }
        val srcEvents = original.tabMeasures.flatMap { it.events }
        val dstEvents = imported.tabMeasures.flatMap { it.events }
        assertEquals(srcEvents.size, dstEvents.size)
        srcEvents.forEachIndexed { idx, expect ->
            assertEquals(expect.beat, dstEvents[idx].beat, 0.001)
            assertEquals(expect.dur, dstEvents[idx].dur, 0.001)
            assertEquals(expect.chord, dstEvents[idx].chord)
        }
        assertEquals(listOf("C", "Am", "D7", "Fmaj7", "Bm7"), imported.chords)
        assertTrue(imported.chordPro.contains("{title: ${original.title}}"))
        assertTrue(imported.chordPro.contains("{tempo: 96}"))
        assertTrue(imported.chordPro.contains("{time: 4/4}"))
        assertTrue(imported.chordPro.contains("[Bm7]"))

        assertEquals(64, imported.sourceSha256.length)
        assertEquals(OnDeviceTabFileImporter.sha256Hex(xml.toByteArray(Charsets.UTF_8)), imported.sourceSha256)
        assertEquals("user_musicxml", imported.sourceType)
        assertEquals("musicxml-kt-v1", imported.parserVersion)
        assertTrue(imported.isPrivateImport)
        assertEquals("PRIVATE_SOURCE_TAB", imported.reviewState)
        assertEquals("SOURCE_TAB_PARSED", imported.confidenceStatus)
        assertEquals("source_tab", imported.arrangementSource)
        assertEquals("SOURCE_TAB_PRESENT", imported.arrangementStatus)
        assertTrue(imported.warnings.isEmpty())
        assertTrue(ScoreTrustPolicy.canPlayMultiTrackBacking(imported))
        assertTrue(ScoreTrustPolicy.canRunNoteHighwayOrFollow(imported))
        assertFalse(ScoreTrustPolicy.canPublishToPublicCatalog(imported))
        assertTrue(imported.stems.guitar.isNotEmpty())
        assertTrue(imported.stems.bass.isNotEmpty())
        assertTrue(imported.stems.drums.isNotEmpty())
    }

    @Test
    fun mxlZipImportUsesContainerRootfileAndPreservesScore() {
        val xml = MusicXmlExporter.exportToMusicXml(sampleSong())
        val mxl = buildMxl(xml, "scores/nested/song.musicxml")
        val imported = OnDeviceTabFileImporter.importFromBytes(mxl, "song.mxl")
        assertEquals(3, imported.tabMeasures.size)
        assertEquals(96, imported.bpm)
        assertEquals("C", imported.chords.first())
        assertEquals("PRIVATE_SOURCE_TAB", imported.reviewState)
        assertTrue(imported.warnings.isEmpty())
        assertTrue(ScoreTrustPolicy.canPlayMultiTrackBacking(imported))
    }

    @Test
    fun mxlZipSlipAndSizeGuardsAreRejected() {
        for (evilPath in listOf("../evil.musicxml", "/abs/evil.musicxml", "..\\win.musicxml")) {
            val zip = buildZip(evilPath to "<score-partwise/>".toByteArray(Charsets.UTF_8))
            try {
                OnDeviceTabFileImporter.importFromBytes(zip, "evil.mxl")
                fail("Expected ZipSlip rejection for $evilPath")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message.orEmpty().contains("ZIPSLIP"))
            }
        }
        val tooManyEntries = buildZip(
            *(0..32).map { "f$it.xml" to "<score-partwise/>".toByteArray(Charsets.UTF_8) }.toTypedArray()
        )
        try {
            OnDeviceTabFileImporter.importFromBytes(tooManyEntries, "many.mxl")
            fail("Expected entry count rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("TOO_MANY_ENTRIES"))
        }
        val bomb = buildZip("score.xml" to ByteArray(8 * 1024 * 1024 + 16))
        try {
            OnDeviceTabFileImporter.importFromBytes(bomb, "bomb.mxl")
            fail("Expected uncompressed size rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("TOO_LARGE"))
        }
        try {
            OnDeviceTabFileImporter.importFromBytes(ByteArray(8 * 1024 * 1024 + 1), "huge.musicxml")
            fail("Expected input size rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("TAB_FILE_TOO_LARGE"))
        }
    }

    @Test
    fun xxeExternalEntityIsRejected() {
        val xxe = """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE score-partwise [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
<score-partwise version="3.1"><work><work-title>&xxe;</work-title></work></score-partwise>""".trimIndent()
        try {
            OnDeviceTabFileImporter.importFromBytes(xxe.toByteArray(Charsets.UTF_8), "xxe.musicxml")
            fail("Expected XXE rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("XXE"))
        }
    }

    @Test
    fun multiVoicePolyphonicFingerstyleMergesCleanlyAndAllowsPlayback() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="3.1">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>4</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
      <harmony><root><root-step>G</root-step></root><kind>major</kind></harmony>
      <note><pitch><step>G</step><octave>3</octave></pitch><duration>4</duration><type>quarter</type>
        <notations><technical><string>3</string><fret>0</fret></technical></notations></note>
      <note><pitch><step>B</step><octave>3</octave></pitch><duration>4</duration><type>quarter</type>
        <notations><technical><string>2</string><fret>3</fret></technical></notations></note>
      <backup><duration>8</duration></backup>
      <note><pitch><step>G</step><octave>2</octave></pitch><duration>4</duration><type>quarter</type>
        <notations><technical><string>6</string><fret>3</fret></technical></notations></note>
      <note><rest/><duration>4</duration><type>quarter</type></note>
    </measure>
  </part>
</score-partwise>""".trimIndent()

        val imported = OnDeviceTabFileImporter.importFromBytes(xml.toByteArray(Charsets.UTF_8), "fingerstyle_2voice.musicxml")
        assertTrue(imported.warnings.isEmpty())
        assertEquals("PRIVATE_SOURCE_TAB", imported.reviewState)
        assertEquals("SOURCE_TAB_PARSED", imported.confidenceStatus)
        assertEquals("SOURCE_TAB_PRESENT", imported.arrangementStatus)
        assertTrue(imported.isPrivateImport)
        assertTrue(ScoreTrustPolicy.canPlayMultiTrackBacking(imported))
        assertTrue(ScoreTrustPolicy.canRunNoteHighwayOrFollow(imported))
        assertFalse(ScoreTrustPolicy.canPublishToPublicCatalog(imported))
        val beat1Notes = imported.tabMeasures.first().events.first().notes
        assertEquals(2, beat1Notes.size)
        assertEquals(setOf(3, 6), beat1Notes.map { it.stringNum }.toSet())
    }

    @Test
    fun multiVoiceSameStringCollisionTriggersNeedsReviewAndFailClosed() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="3.1">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>4</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
      <note><pitch><step>B</step><octave>3</octave></pitch><duration>4</duration><type>quarter</type>
        <notations><technical><string>2</string><fret>0</fret></technical></notations></note>
      <backup><duration>4</duration></backup>
      <note><pitch><step>D</step><octave>4</octave></pitch><duration>4</duration><type>quarter</type>
        <notations><technical><string>2</string><fret>3</fret></technical></notations></note>
    </measure>
  </part>
</score-partwise>""".trimIndent()

        val imported = OnDeviceTabFileImporter.importFromBytes(xml.toByteArray(Charsets.UTF_8), "conflict.musicxml")
        assertTrue("MUSICXML_MULTI_VOICE_CONFLICT" in imported.warnings)
        assertEquals("NEEDS_REVIEW", imported.reviewState)
        assertEquals("NEEDS_REVIEW", imported.confidenceStatus)
        assertFalse(ScoreTrustPolicy.canPlayMultiTrackBacking(imported))
        assertFalse(ScoreTrustPolicy.canRunNoteHighwayOrFollow(imported))
        assertFalse(ScoreTrustPolicy.canPublishToPublicCatalog(imported))
    }

    @Test
    fun gp7Gp8GpifZipParsesPitchesRhythmsTechniquesAndTrustState() {
        val gpif = """<?xml version="1.0" encoding="UTF-8"?>
<GPIF>
  <Score><Title>Modern GP8 Riff</Title><Artist>Daishu Lab</Artist></Score>
  <MasterTrack>
    <Automations>
      <Automation><Type>Tempo</Type><Value>118 2</Value></Automation>
    </Automations>
  </MasterTrack>
  <Tracks>
    <Track id="0">
      <Name>Steel Acoustic</Name>
      <MidiConnection><PrimaryChannel>0</PrimaryChannel></MidiConnection>
      <InstrumentSet><Type>steelGuitar</Type></InstrumentSet>
      <Properties>
        <Property name="Tuning"><Pitches>40 45 50 55 59 64</Pitches></Property>
        <Property name="CapoFret"><Fret>2</Fret></Property>
        <Property name="ChordCollection">
          <Items><Item id="0" name="C"/></Items>
        </Property>
      </Properties>
    </Track>
  </Tracks>
  <MasterBars>
    <MasterBar><Time>4/4</Time><Bars>0</Bars></MasterBar>
    <MasterBar><Time>4/4</Time><Bars>1</Bars></MasterBar>
  </MasterBars>
  <Bars>
    <Bar id="0"><Voices>0 -1</Voices></Bar>
    <Bar id="1"><Voices>1 -1</Voices></Bar>
  </Bars>
  <Voices>
    <Voice id="0"><Beats>0 1</Beats></Voice>
    <Voice id="1"><Beats>2</Beats></Voice>
  </Voices>
  <Beats>
    <Beat id="0"><Rhythm ref="0"/><Notes>0 1</Notes><Chord>0</Chord><Properties><Property name="Brush"><Direction>Down</Direction></Property></Properties></Beat>
    <Beat id="1"><Rhythm ref="1"/><Notes>2</Notes></Beat>
    <Beat id="2"><Rhythm ref="2"/><Notes>3 4</Notes></Beat>
  </Beats>
  <Notes>
    <Note id="0"><Properties><Property name="String"><String>1</String></Property><Property name="Fret"><Fret>3</Fret></Property></Properties></Note>
    <Note id="1"><Properties><Property name="String"><String>2</String></Property><Property name="Fret"><Fret>2</Fret></Property></Properties></Note>
    <Note id="2"><Legato origin="true"/><Properties><Property name="String"><String>5</String></Property><Property name="Fret"><Fret>0</Fret></Property></Properties></Note>
    <Note id="3"><Properties><Property name="String"><String>0</String></Property><Property name="Fret"><Fret>3</Fret></Property></Properties></Note>
    <Note id="4"><Tie destination="true"/><Properties><Property name="String"><String>1</String></Property><Property name="Fret"><Fret>3</Fret></Property></Properties></Note>
  </Notes>
  <Rhythms>
    <Rhythm id="0"><NoteValue>Quarter</NoteValue></Rhythm>
    <Rhythm id="1"><NoteValue>Eighth</NoteValue><AugmentationDot count="1"/></Rhythm>
    <Rhythm id="2"><NoteValue>Half</NoteValue></Rhythm>
  </Rhythms>
</GPIF>""".trimIndent()
        val gpArchive = buildZip("Content/score.gpif" to gpif.toByteArray(Charsets.UTF_8))
        val song = OnDeviceTabFileImporter.importFromBytes(gpArchive, "modern.gp")

        assertEquals("Modern GP8 Riff", song.title)
        assertEquals("Daishu Lab", song.artist)
        assertEquals(118, song.bpm)
        assertEquals(2, song.capo)
        assertEquals("gpif-kt-v1", song.parserVersion)
        assertEquals("user_gp", song.sourceType)
        assertEquals("PRIVATE_SOURCE_TAB", song.reviewState)
        assertEquals("SOURCE_TAB_PARSED", song.confidenceStatus)
        assertTrue(song.isPrivateImport)
        assertTrue(song.warnings.isEmpty())
        assertEquals(2, song.tabMeasures.size)
        // stringIdx 1 (A string in low->high) maps to stringNum=5, stringIdx 2 -> 4, stringIdx 5 -> 1, stringIdx 0 -> 6
        val beat0 = song.tabMeasures[0].events[0]
        assertEquals("C", beat0.chord)
        assertEquals("↓", beat0.stroke)
        assertEquals(listOf(5, 4), beat0.notes.map { it.stringNum })
        val beat1 = song.tabMeasures[0].events[1]
        assertEquals(1, beat1.notes.first().stringNum)
        assertEquals("h", beat1.notes.first().tech)
        assertEquals(0.75, beat1.dur, 0.01) // dotted eighth = 0.5 * 1.5
        // Tie destination note 4 is skipped on attack
        val bar2Notes = song.tabMeasures[1].events.flatMap { it.notes }
        assertEquals(1, bar2Notes.size)
        assertEquals(6, bar2Notes[0].stringNum)
        assertTrue(ScoreTrustPolicy.canPlayMultiTrackBacking(song))
        assertFalse(ScoreTrustPolicy.canPublishToPublicCatalog(song))
    }

    @Test
    fun legacyGpxBcfzIsCleanlyRejected() {
        val fakeGpx = "BCFZ\u0000\u0001\u0002\u0003".toByteArray(Charsets.US_ASCII)
        try {
            OnDeviceTabFileImporter.importFromBytes(fakeGpx, "old.gpx")
            fail("Expected GPX BCFZ rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("UNSUPPORTED_GPX_BCFZ"))
        }
    }

    @Test
    fun longScoreUpTo256BarsImportsWithoutTruncation() {
        val measuresXml = (1..120).joinToString("\n") { m ->
            """    <measure number="$m">
      ${if (m == 1) "<attributes><divisions>4</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>" else ""}
      <note><pitch><step>E</step><octave>4</octave></pitch><duration>16</duration><type>whole</type>
        <notations><technical><string>1</string><fret>0</fret></technical></notations></note>
    </measure>"""
        }
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="3.1"><part id="P1">
$measuresXml
</part></score-partwise>""".trimIndent()
        val imported = OnDeviceTabFileImporter.importFromBytes(xml.toByteArray(Charsets.UTF_8), "long120.musicxml")
        assertEquals(120, imported.tabMeasures.size)
        assertTrue(imported.warnings.isEmpty())
        assertEquals("PRIVATE_SOURCE_TAB", imported.reviewState)
    }

    @Test
    fun autoCapoBeginnerSimplifierEliminatesBarreChordsNonDestructively() {
        val plan = com.guitatuna.app.core.AdaptiveArrangementEngine.recommendBeginnerCapoSimplification(
            originalChords = listOf("F", "Bb", "C", "Dm"),
            baseKey = "F",
            baseCapo = 0,
            knownChords = setOf("C", "G", "Am", "Em", "D", "A", "E", "Dm"),
            instrument = "guitar"
        )
        assertTrue(plan != null)
        assertTrue(plan!!.eliminatedBarreCount >= 1)
        assertTrue(plan.recommendedCapo in 1..7)
        val diff = com.guitatuna.app.core.AdaptiveArrangementEngine.formatCompactChordDiff(plan)
        assertTrue(diff.contains("→"))
    }

    @Test
    fun musicXmlWithoutPlayableNotesFailsClosed() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="3.1"><part id="P1"><measure number="1">
  <attributes><divisions>4</divisions></attributes>
  <note><rest/><duration>16</duration><type>whole</type></note>
</measure></part></score-partwise>""".trimIndent()
        val imported = OnDeviceTabFileImporter.importFromBytes(xml.toByteArray(Charsets.UTF_8), "rest.musicxml")
        assertEquals("NO_SOURCE_TAB", imported.arrangementStatus)
        assertEquals("none", imported.arrangementSource)
        assertEquals("NEEDS_REVIEW", imported.reviewState)
        assertEquals("NEEDS_REVIEW", imported.confidenceStatus)
        assertTrue(imported.stems.guitar.isEmpty())
        assertFalse(ScoreTrustPolicy.hasPlayableSourceTab(imported))
        assertFalse(ScoreTrustPolicy.canPlayMultiTrackBacking(imported))
    }

    @Test
    fun syntheticGp5BinaryParsesAndEnforcesPrivateSourceTabTrustState() {
        val gp5 = buildMinimalGp5()
        val song = OnDeviceTabFileImporter.importFromBytes(gp5, "TestSong.gp5")

        assertEquals("GP5 Test Song", song.title)
        assertEquals("Test Composer", song.artist)
        assertEquals(112, song.bpm)
        assertEquals("4/4", song.timeSignature)
        assertEquals(4, song.beatsPerBar)
        assertEquals(2, song.tabMeasures.size)
        assertEquals(listOf("C", "Am"), song.chords)
        val notes = song.tabMeasures.flatMap { it.events.flatMap { e -> e.notes } }
        assertEquals(14, notes.size)
        assertTrue(notes.all { it.fret >= 0 && it.stringNum in 1..6 })
        assertTrue("↓" in song.tabMeasures.flatMap { it.events }.map { it.stroke })
        assertEquals(listOf(48, 52, 55), song.stems.guitar.first().midis)
        assertEquals(48, song.stems.bass.first().midi)
        assertTrue(song.stems.drums.isNotEmpty())
        assertEquals(OnDeviceTabFileImporter.sha256Hex(gp5), song.sourceSha256)
        assertTrue(song.chordPro.contains("{title: GP5 Test Song}"))
        assertTrue(song.chordPro.contains("{tempo: 112}"))
        assertTrue(song.chordPro.contains("[C]"))

        assertEquals("user_gp", song.sourceType)
        assertEquals("gp-kt-v1", song.parserVersion)
        assertTrue(song.isPrivateImport)
        assertEquals("PRIVATE_SOURCE_TAB", song.reviewState)
        assertEquals("SOURCE_TAB_PARSED", song.confidenceStatus)
        assertEquals("source_tab", song.arrangementSource)
        assertEquals("SOURCE_TAB_PRESENT", song.arrangementStatus)
        assertTrue(song.warnings.isEmpty())
        assertTrue(ScoreTrustPolicy.canPlayMultiTrackBacking(song))
        assertTrue(ScoreTrustPolicy.canRunNoteHighwayOrFollow(song))
        assertFalse(ScoreTrustPolicy.canPublishToPublicCatalog(song))
    }

    @Test
    fun sha256HexMatchesKnownVectorAndGpHeaderIsVerified() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            OnDeviceTabFileImporter.sha256Hex("abc".toByteArray(Charsets.UTF_8))
        )
        val fakeGp = "NOT A GUITAR PRO FILE".toByteArray(Charsets.UTF_8)
        try {
            OnDeviceTabFileImporter.importFromBytes(fakeGp, "fake.gp5")
            fail("Expected invalid format rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("UNSUPPORTED_TAB_FORMAT"))
        }
    }

    /** 按 studio-backend/gp_parser.py 的 GP5.0 字节布局构造最小合法二进制（2 小节，6 弦标准调弦，1 主音轨）。 */
    private fun buildMinimalGp5(): ByteArray {
        val w = GpWriter()
        w.ascii("FICHIER GUITAR PRO v5.0", 30)
        w.intByteSizeString("GP5 Test Song")
        w.intByteSizeString("")
        w.intByteSizeString("Test Composer")
        w.intByteSizeString("")
        w.intByteSizeString("")
        w.intByteSizeString("")
        w.intByteSizeString("")
        w.intByteSizeString("")
        w.intByteSizeString("")
        w.i32(0) // notices
        w.i32(1) // lyric track
        repeat(5) { w.i32(0); w.intSizeString("") }
        w.zero(30)
        repeat(10) { w.intByteSizeString("") }
        w.intByteSizeString("") // tempo name
        w.i32(112) // bpm
        w.i8(0) // key
        w.i32(0) // key octave
        w.zero(768) // 64 MIDI channels
        w.zero(42) // directions + reverb
        w.i32(2) // measure count
        w.i32(1) // track count

        // measure headers
        w.u8(0x03); w.i8(4); w.i8(4); w.zero(4); w.u8(0); w.u8(0)
        w.u8(0x00); w.u8(0); w.u8(0); w.u8(0)

        // track header
        w.u8(0)
        w.ascii("Lead Guitar", 40)
        w.i32(6)
        listOf(64, 59, 55, 50, 45, 40).forEach { w.i32(it) }
        w.i32(0) // 7th tuning slot
        w.i32(0) // port
        w.i32(1) // channel non-drum
        w.i32(0) // effect channel
        w.i32(24) // frets
        w.i32(0) // capo
        w.zero(4) // color
        w.zero(44) // GP5.0 extra
        w.zero(2) // before note data

        val beatFrets = listOf(
            mapOf(5 to 3, 4 to 2, 3 to 0),
            mapOf(5 to 0, 4 to 2, 3 to 2, 2 to 1)
        )
        repeat(2) { mIdx ->
            // voice 0
            w.i32(2)
            repeat(2) {
                w.u8(0x08) // beat effects
                w.i8(0) // quarter note
                w.u8(0x40) // stroke flags1
                w.u8(0x00) // flags2
                w.u8(1) // down stroke
                w.u8(0)
                var strBits = 0
                for (str in 1..6) {
                    if (beatFrets[mIdx][str] != null) {
                        strBits = strBits or (1 shl (7 - str))
                    }
                }
                w.u8(strBits)
                for (bit in 6 downTo 0) {
                    if (strBits and (1 shl bit) == 0) continue
                    val str = 7 - bit
                    w.u8(0x28) // fret present + note effects
                    w.u8(1) // note type normal
                    w.i8(beatFrets[mIdx][str]!!)
                    w.u8(0x00) // GP5 extra note byte (reader skip(1))
                    w.u8(0x02) // note effects flags1: hammer-on
                    w.u8(0x00) // note effects flags2
                }
                w.i16(0) // beat flags2
            }
            // voice 1 (empty)
            w.i32(0)
            w.u8(0) // line break
        }
        return w.toByteArray()
    }

    private class GpWriter {
        private val out = ByteArrayOutputStream()
        fun u8(v: Int) { out.write(v and 0xff) }
        fun i8(v: Int) = u8(v)
        fun i16(v: Int) { u8(v); u8(v shr 8) }
        fun i32(v: Int) { u8(v); u8(v shr 8); u8(v shr 16); u8(v shr 24) }
        fun zero(n: Int) { repeat(n) { u8(0) } }
        fun ascii(text: String, pad: Int) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            u8(bytes.size.coerceAtMost(pad))
            out.write(bytes.copyOf(pad))
        }
        fun intByteSizeString(text: String) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            i32(bytes.size + 1)
            u8(bytes.size)
            out.write(bytes)
        }
        fun intSizeString(text: String) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            i32(bytes.size)
            out.write(bytes)
        }
        fun toByteArray(): ByteArray = out.toByteArray()
    }
}
