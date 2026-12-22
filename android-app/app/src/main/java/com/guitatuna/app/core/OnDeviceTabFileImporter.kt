package com.guitatuna.app.core

import com.guitatuna.app.data.ChordVoicing
import com.guitatuna.app.data.DrumStemEvent
import com.guitatuna.app.data.GuitarStemEvent
import com.guitatuna.app.data.LeadStemEvent
import com.guitatuna.app.data.BassStemEvent
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.data.SongStems
import com.guitatuna.app.data.TabEvent
import com.guitatuna.app.data.TabMeasure
import com.guitatuna.app.data.TabNote
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.ErrorHandler
import org.xml.sax.InputSource
import org.xml.sax.SAXParseException

/**
 * 纯端侧离线曲谱导入器：Guitar Pro .gp3/.gp4/.gp5 二进制与 MusicXML (.musicxml/.xml/.mxl)。
 * 零网络、零三方依赖，仅使用 JDK/Android 标准库。所有导入曲谱强制私有且遵守 ScoreTrustPolicy。
 */
object OnDeviceTabFileImporter {

    const val MAX_INPUT_BYTES = 8 * 1024 * 1024
    private const val MAX_ZIP_ENTRIES = 32
    private const val MAX_ZIP_UNCOMPRESSED_BYTES = 8 * 1024 * 1024
    const val MAX_SCORE_BARS = 256
    private const val MAX_GP_BARS = MAX_SCORE_BARS

    private val GP_HEADERS = listOf(
        "FICHIER GUITAR PRO v3.",
        "FICHIER GUITAR PRO v4.",
        "FICHIER GUITAR PRO v5."
    )
    private val NOTE_NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    private val STEP_SEMITONE = mapOf(
        "C" to 0, "D" to 2, "E" to 4, "F" to 5, "G" to 7, "A" to 9, "B" to 11
    )
    private val CHORD_KIND_SUFFIX = mapOf(
        "major" to "",
        "minor" to "m",
        "dominant" to "7",
        "dominant-seventh" to "7",
        "major-seventh" to "maj7",
        "minor-seventh" to "m7",
        "minor-major-seventh" to "m(maj7)",
        "major-sixth" to "6",
        "minor-sixth" to "m6",
        "dominant-ninth" to "9",
        "major-ninth" to "maj9",
        "minor-ninth" to "m9",
        "sus4" to "sus4",
        "sus2" to "sus2",
        "diminished" to "dim",
        "diminished-seventh" to "dim7",
        "augmented" to "aug",
        "power" to "5"
    )
    private val TYPE_TO_BEATS = mapOf(
        "whole" to 4.0,
        "half" to 2.0,
        "quarter" to 1.0,
        "eighth" to 0.5,
        "16th" to 0.25,
        "32nd" to 0.125
    )
    private val PRESET_TUNINGS = linkedMapOf(
        "guitar_standard" to listOf(64, 59, 55, 50, 45, 40),
        "guitar_drop_d" to listOf(64, 59, 55, 50, 45, 38),
        "guitar_half_down" to listOf(63, 58, 54, 49, 44, 39),
        "guitar_open_g" to listOf(62, 59, 55, 50, 43, 38),
        "guitar_dadgad" to listOf(62, 57, 55, 50, 45, 38),
        "ukulele_standard" to listOf(69, 64, 60, 67),
        "ukulele_low_g" to listOf(69, 64, 60, 55),
        "bass_standard_4" to listOf(43, 38, 33, 28)
    )

    private data class ParsedScore(
        val title: String,
        val artist: String,
        val bpm: Int,
        val beatsPerBar: Int,
        val beatType: Int,
        val capo: Int,
        val tuningMidiByString: Map<Int, Int>,
        val instrument: String,
        val tuningId: String,
        val arrangedKeyHint: String,
        val measures: List<TabMeasure>,
        val chords: List<String>,
        val sectionLabel: String,
        val warnings: List<String>
    )

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(HEX[(b.toInt() ushr 4) and 0x0f])
            sb.append(HEX[b.toInt() and 0x0f])
        }
        return sb.toString()
    }

    private val HEX = "0123456789abcdef".toCharArray()

    fun importFromBytes(
        rawBytes: ByteArray,
        fileName: String,
        chordCatalog: List<ChordVoicing> = emptyList()
    ): SongItem {
        if (rawBytes.size > MAX_INPUT_BYTES) {
            throw IllegalArgumentException("TAB_FILE_TOO_LARGE: ${rawBytes.size} > $MAX_INPUT_BYTES")
        }
        if (rawBytes.isEmpty()) {
            throw IllegalArgumentException("TAB_FILE_EMPTY")
        }
        val lowerName = fileName.lowercase(Locale.ROOT)
        if (isLegacyGpxBcfz(rawBytes) || lowerName.endsWith(".gpx")) {
            throw IllegalArgumentException("UNSUPPORTED_GPX_BCFZ: please export as .gp (GP7/8), .gp5, or .musicxml")
        }
        val gpVersion = detectGpVersion(rawBytes)
        if (gpVersion != null) {
            val parsed = parseGpBytes(rawBytes, fileName, gpVersion)
            return buildSongItem(parsed, rawBytes, isGp = true, chordCatalog = chordCatalog)
        }
        val isZipArchive = isMxlBytes(rawBytes) || lowerName.endsWith(".mxl") || lowerName.endsWith(".gp")
        if (isZipArchive) {
            val entries = extractSafeZipEntries(rawBytes)
            val gpifBytes = entries["Content/score.gpif"]
                ?: entries.entries.firstOrNull { it.key.endsWith(".gpif", ignoreCase = true) }?.value
            if (gpifBytes != null) {
                val gpifXml = String(gpifBytes, Charsets.UTF_8).replaceFirst("\uFEFF", "")
                val parsed = parseGpifXml(gpifXml, fileName)
                return buildSongItem(
                    parsed,
                    rawBytes,
                    isGp = true,
                    chordCatalog = chordCatalog,
                    parserVersionOverride = "gpif-kt-v1"
                )
            }
            val xmlText = selectMxlRootXml(entries)
            val parsed = parseMusicXml(xmlText, fileName)
            return buildSongItem(parsed, rawBytes, isGp = false, chordCatalog = chordCatalog)
        }
        val xmlText = String(rawBytes, Charsets.UTF_8).replaceFirst("\uFEFF", "")
        if (!looksLikeXml(xmlText, lowerName)) {
            throw IllegalArgumentException("UNSUPPORTED_TAB_FORMAT: $fileName")
        }
        val parsed = parseMusicXml(xmlText, fileName)
        return buildSongItem(parsed, rawBytes, isGp = false, chordCatalog = chordCatalog)
    }

    private fun isLegacyGpxBcfz(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val magic = String(bytes, 0, 4, Charsets.US_ASCII)
        return magic == "BCFZ" || magic == "BCFS"
    }

    private fun looksLikeXml(text: String, lowerName: String): Boolean {
        val trimmed = text.trimStart()
        return trimmed.startsWith("<") ||
            lowerName.endsWith(".musicxml") ||
            lowerName.endsWith(".xml")
    }

    private fun isMxlBytes(bytes: ByteArray): Boolean {
        return bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()
    }

    private fun detectGpVersion(bytes: ByteArray): Int? {
        val declaredLen = bytes[0].toInt() and 0xff
        if (declaredLen > 30 || bytes.size < 1 + declaredLen) return null
        val header = String(bytes, 1, declaredLen, Charsets.UTF_8).trim('\u0000', ' ')
        val major = when {
            GP_HEADERS.any { header.startsWith(it) } -> when {
                header.startsWith("FICHIER GUITAR PRO v3.") -> 3
                header.startsWith("FICHIER GUITAR PRO v4.") -> 4
                else -> 5
            }
            else -> return null
        }
        return major
    }

    // ------------------------------------------------------------------
    // MXL / GP7-8 (.gp) ZIP 安全解压
    // ------------------------------------------------------------------

    private fun extractSafeZipEntries(rawBytes: ByteArray): LinkedHashMap<String, ByteArray> {
        val entries = LinkedHashMap<String, ByteArray>()
        var entryCount = 0
        var uncompressedTotal = 0L
        ZipInputStream(ByteArrayInputStream(rawBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryCount++
                if (entryCount > MAX_ZIP_ENTRIES) {
                    throw IllegalArgumentException("MXL_ZIP_TOO_MANY_ENTRIES: > $MAX_ZIP_ENTRIES")
                }
                val rawName = entry.name.orEmpty()
                val normalized = rawName.replace('\\', '/')
                if (rawName.contains("..") || normalized.contains("..") ||
                    rawName.startsWith("/") || rawName.startsWith("\\") ||
                    normalized.startsWith("/") || Regex("^[A-Za-z]:").containsMatchIn(rawName)
                ) {
                    throw IllegalArgumentException("MXL_ZIPSLIP_REJECTED: $rawName")
                }
                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                var read = zis.read(chunk)
                while (read > 0) {
                    uncompressedTotal += read
                    if (uncompressedTotal > MAX_ZIP_UNCOMPRESSED_BYTES) {
                        throw IllegalArgumentException("MXL_ZIP_TOO_LARGE: > $MAX_ZIP_UNCOMPRESSED_BYTES")
                    }
                    buffer.write(chunk, 0, read)
                    read = zis.read(chunk)
                }
                if (!entry.isDirectory) {
                    entries[normalized] = buffer.toByteArray()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return entries
    }

    private fun selectMxlRootXml(entries: LinkedHashMap<String, ByteArray>): String {
        var rootPath: String? = null
        val container = entries["META-INF/container.xml"]
        if (container != null) {
            val doc = parseXmlSafely(String(container, Charsets.UTF_8))
            val rootfiles = doc.getElementsByTagName("rootfile")
            for (i in 0 until rootfiles.length) {
                val el = rootfiles.item(i) as? Element ?: continue
                val fullPath = el.getAttribute("full-path").trim()
                if (fullPath.isNotEmpty()) {
                    rootPath = fullPath.replace('\\', '/').removePrefix("/")
                    break
                }
            }
        }
        val selected = rootPath
            ?: entries.keys.firstOrNull { key ->
                !key.startsWith("META-INF/") &&
                    (key.endsWith(".musicxml", ignoreCase = true) || key.endsWith(".xml", ignoreCase = true))
            }
            ?: throw IllegalArgumentException("MXL_MISSING_ROOTFILE")
        val payload = entries[selected]
            ?: throw IllegalArgumentException("MXL_ROOTFILE_NOT_FOUND: $selected")
        return String(payload, Charsets.UTF_8).replaceFirst("\uFEFF", "")
    }

    // ------------------------------------------------------------------
    // Guitar Pro 7/8 (.gp -> Content/score.gpif XML) 解析器
    // ------------------------------------------------------------------

    private data class GpifNoteSpec(
        val stringIdx: Int,
        val fret: Int,
        val isTieDest: Boolean,
        val tech: String
    )

    private data class GpifBeatSpec(
        val rhythmRef: String,
        val noteIds: List<String>,
        val chordId: String?,
        val stroke: String,
        val lyric: String
    )

    private fun parseGpifXml(xml: String, fileName: String): ParsedScore {
        val doc = parseXmlSafely(xml)
        val root = doc.documentElement ?: throw IllegalArgumentException("GPIF_EMPTY_ROOT")
        if (!tagEquals(root, "GPIF")) {
            throw IllegalArgumentException("GPIF_EXPECTS_GPIF_ROOT: ${localName(root)}")
        }
        val fallbackTitle = fileName.substringBeforeLast('.', fileName)
        val scoreEl = childElement(root, "Score")
        val title = scoreEl?.let { childText(it, "Title") }?.ifEmpty { null } ?: fallbackTitle
        val artist = scoreEl?.let {
            childText(it, "Artist") ?: childText(it, "Words") ?: childText(it, "Music")
        }?.ifEmpty { null } ?: "Guitar Pro 导入"

        // Tempo from <MasterTrack><Automations><Automation><Type>Tempo</Type><Value>120 2</Value>
        var bpm = 120
        val masterTrackEl = childElement(root, "MasterTrack")
        val automationsEl = masterTrackEl?.let { childElement(it, "Automations") }
        if (automationsEl != null) {
            for (auto in directChildren(automationsEl).filter { tagEquals(it, "Automation") }) {
                if (childText(auto, "Type").equals("Tempo", ignoreCase = true)) {
                    val rawVal = childText(auto, "Value").orEmpty().trim()
                    val firstNum = rawVal.split(Regex("\\s+")).firstOrNull()?.toDoubleOrNull()
                    if (firstNum != null && firstNum > 0.0) {
                        bpm = firstNum.toInt().coerceIn(40, 220)
                        break
                    }
                }
            }
        }

        // Select first non-drum <Track>
        val tracksEl = childElement(root, "Tracks")
        val trackEls = tracksEl?.let { directChildren(it).filter { c -> tagEquals(c, "Track") } }.orEmpty()
        var selectedTrackPos = 0
        var selectedTrack: Element? = trackEls.firstOrNull()
        for ((idx, tr) in trackEls.withIndex()) {
            val midiConn = childElement(tr, "MidiConnection")
            val primaryCh = midiConn?.let { childText(it, "PrimaryChannel")?.toIntOrNull() }
            val instSet = childElement(tr, "InstrumentSet")
            val instType = instSet?.let { childText(it, "Type") }.orEmpty().lowercase(Locale.ROOT)
            val isDrums = primaryCh == 9 || instType == "drumkit"
            if (!isDrums) {
                selectedTrackPos = idx
                selectedTrack = tr
                break
            }
        }

        val instrumentHint = selectedTrack?.let { childText(it, "Name") }.orEmpty()
        var rawTuningPitches = listOf(40, 45, 50, 55, 59, 64)
        var capo = 0
        val chordNameById = LinkedHashMap<String, String>()

        fun extractChordNames(container: Element) {
            val items = container.getElementsByTagName("Item")
            for (i in 0 until items.length) {
                val el = items.item(i) as? Element ?: continue
                val id = el.getAttribute("id").trim()
                val name = el.getAttribute("name").trim().ifEmpty { el.getAttribute("Name").trim() }
                    .ifEmpty { childText(el, "Name").orEmpty() }
                if (id.isNotEmpty() && name.isNotEmpty()) {
                    chordNameById[id] = name
                }
            }
            val diagrams = container.getElementsByTagName("Diagram")
            for (i in 0 until diagrams.length) {
                val el = diagrams.item(i) as? Element ?: continue
                val id = el.getAttribute("id").trim()
                val name = el.getAttribute("name").trim().ifEmpty { el.getAttribute("Name").trim() }
                if (id.isNotEmpty() && name.isNotEmpty()) {
                    chordNameById[id] = name
                }
            }
        }

        selectedTrack?.let { tr ->
            val props = tr.getElementsByTagName("Property")
            for (i in 0 until props.length) {
                val prop = props.item(i) as? Element ?: continue
                when (prop.getAttribute("name")) {
                    "Tuning" -> {
                        val pitchesText = childText(prop, "Pitches").orEmpty()
                        val parsed = pitchesText.split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
                        if (parsed.size in 4..8) {
                            rawTuningPitches = parsed
                        }
                    }
                    "CapoFret" -> {
                        childText(prop, "Fret")?.toIntOrNull()?.let { capo = it.coerceIn(0, 12) }
                    }
                    "ChordCollection" -> extractChordNames(prop)
                }
            }
            childElement(tr, "Chords")?.let { extractChordNames(it) }
        }
        childElement(root, "Chords")?.let { extractChordNames(it) }

        val pitchesLowToHigh = rawTuningPitches.size >= 2 && rawTuningPitches.first() < rawTuningPitches.last()
        val highToLow = if (pitchesLowToHigh) rawTuningPitches.reversed() else rawTuningPitches
        val tuningMidi = standardTuningMap(highToLow)
        val nStrings = rawTuningPitches.size

        // Index Rhythms
        val rhythmQuarters = LinkedHashMap<String, Double>()
        childElement(root, "Rhythms")?.let { rhythmsEl ->
            for (r in directChildren(rhythmsEl).filter { tagEquals(it, "Rhythm") }) {
                val id = r.getAttribute("id").trim()
                if (id.isEmpty()) continue
                val noteValue = childText(r, "NoteValue").orEmpty().lowercase(Locale.ROOT)
                var q = when (noteValue) {
                    "whole" -> 4.0
                    "half" -> 2.0
                    "quarter" -> 1.0
                    "eighth" -> 0.5
                    "16th" -> 0.25
                    "32nd" -> 0.125
                    "64th" -> 0.0625
                    else -> 1.0
                }
                childElement(r, "AugmentationDot")?.let { dotEl ->
                    val cnt = dotEl.getAttribute("count").toIntOrNull() ?: 1
                    q *= when {
                        cnt >= 2 -> 1.75
                        cnt == 1 -> 1.5
                        else -> 1.0
                    }
                }
                childElement(r, "PrimaryTuplet")?.let { tupEl ->
                    val num = tupEl.getAttribute("num").toDoubleOrNull() ?: 0.0
                    val den = tupEl.getAttribute("den").toDoubleOrNull() ?: 0.0
                    if (num > 0.0 && den > 0.0) q *= (den / num)
                }
                rhythmQuarters[id] = q.coerceIn(0.0625, 16.0)
            }
        }

        // Index Notes
        val noteSpecs = LinkedHashMap<String, GpifNoteSpec>()
        childElement(root, "Notes")?.let { notesEl ->
            for (nEl in directChildren(notesEl).filter { tagEquals(it, "Note") }) {
                val id = nEl.getAttribute("id").trim()
                if (id.isEmpty()) continue
                var strIdx = -1
                var fret = 0
                var tech = ""
                val tieDest = childElement(nEl, "Tie")?.getAttribute("destination").equals("true", ignoreCase = true)
                val legatoOrigin = childElement(nEl, "Legato")?.getAttribute("origin").equals("true", ignoreCase = true)
                if (legatoOrigin) tech = "h"
                if (childElement(nEl, "Slide") != null) tech = "s"
                if (childElement(nEl, "Vibrato") != null) tech = "v"
                childElement(nEl, "Properties")?.let { propsEl ->
                    for (p in directChildren(propsEl).filter { tagEquals(it, "Property") }) {
                        when (p.getAttribute("name")) {
                            "String" -> childText(p, "String")?.toIntOrNull()?.let { strIdx = it }
                            "Fret" -> childText(p, "Fret")?.toIntOrNull()?.let { fret = it.coerceIn(0, 24) }
                            "Bended" -> tech = "b"
                            "Harmonic" -> tech = "<>"
                            "Slide" -> if (tech.isEmpty()) tech = "s"
                        }
                    }
                }
                if (strIdx in 0 until nStrings) {
                    noteSpecs[id] = GpifNoteSpec(strIdx, fret, tieDest, tech)
                }
            }
        }

        // Index Beats
        val beatSpecs = LinkedHashMap<String, GpifBeatSpec>()
        childElement(root, "Beats")?.let { beatsEl ->
            for (bEl in directChildren(beatsEl).filter { tagEquals(it, "Beat") }) {
                val id = bEl.getAttribute("id").trim()
                if (id.isEmpty()) continue
                val rhythmRef = childElement(bEl, "Rhythm")?.getAttribute("ref").orEmpty().trim()
                val noteIds = childText(bEl, "Notes").orEmpty().split(Regex("\\s+")).filter { it.isNotEmpty() && it != "-1" }
                val chordId = childText(bEl, "Chord")?.takeIf { it.isNotEmpty() && it != "-1" }
                val lyric = childText(bEl, "FreeText").orEmpty()
                var stroke = ""
                childElement(bEl, "Properties")?.let { propsEl ->
                    for (p in directChildren(propsEl).filter { tagEquals(it, "Property") }) {
                        if (p.getAttribute("name") == "Brush") {
                            val dir = childText(p, "Direction").orEmpty().lowercase(Locale.ROOT)
                            stroke = when {
                                dir.startsWith("down") -> "↓"
                                dir.startsWith("up") -> "↑"
                                else -> ""
                            }
                        }
                    }
                }
                beatSpecs[id] = GpifBeatSpec(rhythmRef, noteIds, chordId, stroke, lyric)
            }
        }

        // Index Voices
        val voiceBeatIds = LinkedHashMap<String, List<String>>()
        childElement(root, "Voices")?.let { voicesEl ->
            for (vEl in directChildren(voicesEl).filter { tagEquals(it, "Voice") }) {
                val id = vEl.getAttribute("id").trim()
                if (id.isEmpty()) continue
                voiceBeatIds[id] = childText(vEl, "Beats").orEmpty().split(Regex("\\s+")).filter { it.isNotEmpty() && it != "-1" }
            }
        }

        // Index Bars
        val barVoiceIds = LinkedHashMap<String, List<String>>()
        childElement(root, "Bars")?.let { barsEl ->
            for (barEl in directChildren(barsEl).filter { tagEquals(it, "Bar") }) {
                val id = barEl.getAttribute("id").trim()
                if (id.isEmpty()) continue
                barVoiceIds[id] = childText(barEl, "Voices").orEmpty().split(Regex("\\s+")).filter { it.isNotEmpty() && it != "-1" }
            }
        }

        val warnings = ArrayList<String>()
        val measures = ArrayList<TabMeasure>()
        val chordOrder = ArrayList<String>()
        var beats = 4
        var beatType = 4
        var multiVoiceConflict = false

        val masterBarsEl = childElement(root, "MasterBars")
        val masterBarEls = masterBarsEl?.let { directChildren(it).filter { c -> tagEquals(c, "MasterBar") } }.orEmpty()
        for ((mIdx, mb) in masterBarEls.withIndex()) {
            if (measures.size >= MAX_SCORE_BARS) {
                warnings.add("GPIF_TRUNCATED_AT_256_BARS")
                break
            }
            childText(mb, "Time")?.let { timeStr ->
                val parts = timeStr.split('/')
                if (parts.size == 2) {
                    parts[0].trim().toIntOrNull()?.let { beats = it.coerceIn(1, 16) }
                    parts[1].trim().toIntOrNull()?.let { beatType = it.coerceIn(1, 16) }
                }
            }
            val barIds = childText(mb, "Bars").orEmpty().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val barId = barIds.getOrNull(selectedTrackPos) ?: barIds.firstOrNull()
            val vIds = barId?.let { barVoiceIds[it] }.orEmpty()
            val beatScale = beatType / 4.0
            val drafts = ArrayList<XmlNoteDraft>()
            val measureMidis = ArrayList<Int>()

            for (vId in vIds) {
                val bIds = voiceBeatIds[vId].orEmpty()
                var quarterCursor = 0.0
                for (bId in bIds) {
                    val bSpec = beatSpecs[bId] ?: continue
                    val durQuarters = rhythmQuarters[bSpec.rhythmRef] ?: 1.0
                    val outBeat = round2(1.0 + quarterCursor * beatScale)
                    val outDur = round2(durQuarters * beatScale)
                    val parsedNotes = ArrayList<TabNote>()
                    val parsedMidis = ArrayList<Int>()
                    for (nId in bSpec.noteIds) {
                        val nSpec = noteSpecs[nId] ?: continue
                        if (nSpec.isTieDest) continue
                        val openMidi = rawTuningPitches.getOrElse(nSpec.stringIdx) { 64 }
                        val stringNum = if (pitchesLowToHigh) (nStrings - nSpec.stringIdx) else (nSpec.stringIdx + 1)
                        parsedNotes.add(TabNote(stringNum, nSpec.fret, nSpec.tech))
                        parsedMidis.add((openMidi + nSpec.fret).coerceIn(0, 127))
                    }
                    if (parsedNotes.isNotEmpty()) {
                        measureMidis.addAll(parsedMidis)
                        val chordSym = bSpec.chordId?.let { chordNameById[it] }
                        val existing = drafts.firstOrNull { kotlin.math.abs(it.beat - outBeat) < 0.02 }
                        if (existing != null) {
                            for ((tn, midi) in parsedNotes.zip(parsedMidis)) {
                                if (existing.notes.any { it.stringNum == tn.stringNum && it.fret != tn.fret }) {
                                    multiVoiceConflict = true
                                } else if (existing.notes.none { it.stringNum == tn.stringNum && it.fret == tn.fret }) {
                                    existing.notes.add(tn)
                                    existing.midis.add(midi)
                                }
                            }
                            if (existing.chord == null && !chordSym.isNullOrEmpty()) existing.chord = chordSym
                            if (existing.stroke.isEmpty() && bSpec.stroke.isNotEmpty()) existing.stroke = bSpec.stroke
                            if (existing.lyric.isEmpty() && bSpec.lyric.isNotEmpty()) existing.lyric = bSpec.lyric
                        } else {
                            drafts.add(
                                XmlNoteDraft(
                                    beat = outBeat,
                                    dur = outDur,
                                    notes = parsedNotes,
                                    midis = parsedMidis,
                                    chord = chordSym,
                                    stroke = bSpec.stroke,
                                    lyric = bSpec.lyric
                                )
                            )
                        }
                    }
                    quarterCursor += durQuarters
                }
            }

            drafts.sortBy { it.beat }
            if (drafts.isNotEmpty() && drafts.all { it.chord.isNullOrEmpty() }) {
                inferChordFromMidis(measureMidis)?.let { drafts[0].chord = it }
            }
            val events = drafts.map { d ->
                val sym = d.chord
                if (!sym.isNullOrEmpty() && sym !in chordOrder) chordOrder.add(sym)
                TabEvent(
                    bar = mIdx + 1,
                    beat = d.beat,
                    dur = d.dur,
                    notes = d.notes.toList(),
                    chord = sym,
                    stroke = d.stroke,
                    lyric = d.lyric
                )
            }
            measures.add(TabMeasure(events))
        }

        if (multiVoiceConflict) warnings.add("GPIF_MULTI_VOICE_CONFLICT")
        if (measures.isEmpty()) warnings.add("GPIF_NO_MEASURES")
        val (tuningId, instrument) = detectTuning(tuningMidi, instrumentHint)
        val resolvedKey = chordOrder.firstOrNull().orEmpty()
        return ParsedScore(
            title = title,
            artist = artist,
            bpm = bpm,
            beatsPerBar = beats,
            beatType = beatType,
            capo = capo,
            tuningMidiByString = tuningMidi,
            instrument = instrument,
            tuningId = tuningId,
            arrangedKeyHint = resolvedKey,
            measures = measures,
            chords = chordOrder,
            sectionLabel = "GP7/GP8 原版解析乐段",
            warnings = warnings
        )
    }

    // ------------------------------------------------------------------
    // XXE 安全 XML 解析
    // ------------------------------------------------------------------

    private fun parseXmlSafely(xml: String): Document {
        if (Regex("""<!\s*(DOCTYPE|ENTITY)\b""", RegexOption.IGNORE_CASE).containsMatchIn(xml)) {
            throw IllegalArgumentException("XXE_ENTITY_REJECTED")
        }
        val factory = DocumentBuilderFactory.newInstance()
        fun trySetFeature(feature: String, value: Boolean) {
            try {
                factory.setFeature(feature, value)
            } catch (_: Exception) {
                // Android / JVM 差异：不支持的 feature 以其他防护层兜底
            }
        }
        trySetFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        trySetFeature("http://xml.org/sax/features/external-general-entities", false)
        trySetFeature("http://xml.org/sax/features/external-parameter-entities", false)
        trySetFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        trySetFeature("http://javax.xml.XMLConstants/feature/secure-processing", true)
        try {
            factory.setXIncludeAware(false)
        } catch (_: Exception) {
        }
        try {
            factory.setExpandEntityReferences(false)
        } catch (_: Exception) {
        }
        factory.isNamespaceAware = false
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> InputSource(ByteArrayInputStream(ByteArray(0))) }
        builder.setErrorHandler(object : ErrorHandler {
            override fun warning(exception: SAXParseException) = Unit
            override fun error(exception: SAXParseException): Unit = throw exception
            override fun fatalError(exception: SAXParseException): Unit = throw exception
        })
        return try {
            builder.parse(InputSource(StringReader(xml)))
        } catch (e: Exception) {
            throw IllegalArgumentException("XML_PARSE_FAILED: ${e.message}")
        }
    }

    private fun localName(el: Element): String = el.tagName.substringAfter(':')

    private fun tagEquals(el: Element, tag: String): Boolean = localName(el).equals(tag, ignoreCase = true)

    private fun directChildren(node: Node): List<Element> {
        val out = ArrayList<Element>()
        val kids = node.childNodes
        for (i in 0 until kids.length) {
            val child = kids.item(i)
            if (child is Element) out.add(child)
        }
        return out
    }

    private fun childElement(parent: Element, tag: String): Element? =
        directChildren(parent).firstOrNull { tagEquals(it, tag) }

    private fun childText(parent: Element, tag: String): String? =
        childElement(parent, tag)?.textContent?.trim()?.takeIf { it.isNotEmpty() }

    private fun descendantText(parent: Element, tag: String): String? {
        val list = parent.getElementsByTagName(tag)
        if (list.length == 0) return null
        return list.item(0).textContent?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun round2(v: Double): Double = (v * 100.0).toLong() / 100.0

    // ------------------------------------------------------------------
    // MusicXML 解析
    // ------------------------------------------------------------------

    private class XmlNoteDraft(
        val beat: Double,
        var dur: Double,
        val notes: ArrayList<TabNote>,
        val midis: ArrayList<Int>,
        var chord: String?,
        var stroke: String,
        var lyric: String
    )

    private fun parseMusicXml(xml: String, fileName: String): ParsedScore {
        val doc = parseXmlSafely(xml)
        val root = doc.documentElement ?: throw IllegalArgumentException("MUSICXML_EMPTY_ROOT")
        if (!tagEquals(root, "score-partwise")) {
            throw IllegalArgumentException("MUSICXML_EXPECTS_SCORE_PARTWISE: ${localName(root)}")
        }
        val fallbackTitle = fileName.substringBeforeLast('.', fileName)
        val title = descendantText(root, "work-title")
            ?: descendantText(root, "movement-title")
            ?: fallbackTitle
        var artist = ""
        val creators = root.getElementsByTagName("creator")
        for (i in 0 until creators.length) {
            val el = creators.item(i) as? Element ?: continue
            val type = el.getAttribute("type").trim().lowercase(Locale.ROOT)
            val text = el.textContent?.trim().orEmpty()
            if (text.isEmpty()) continue
            if (type == "composer" && artist.isEmpty()) artist = text
            if (artist.isEmpty()) artist = text
        }
        if (artist.isEmpty()) artist = "MusicXML 导入"

        val partNameById = LinkedHashMap<String, String>()
        val scoreParts = root.getElementsByTagName("score-part")
        for (i in 0 until scoreParts.length) {
            val sp = scoreParts.item(i) as? Element ?: continue
            val id = sp.getAttribute("id").trim()
            val name = childText(sp, "part-name").orEmpty()
            if (id.isNotEmpty()) partNameById[id] = name
        }

        val parts = root.getElementsByTagName("part")
        var part: Element = if (parts.length > 0) parts.item(0) as Element else root
        var instrumentHint = ""
        if (parts.length > 0) {
            var bestPartScore = Int.MIN_VALUE
            for (i in 0 until parts.length) {
                val pEl = parts.item(i) as? Element ?: continue
                val pId = pEl.getAttribute("id").trim()
                val pName = partNameById[pId].orEmpty()
                val pLower = pName.lowercase(Locale.ROOT)
                val hasTabString = pEl.getElementsByTagName("string").length > 0
                val hasTabClef = run {
                    val signs = pEl.getElementsByTagName("sign")
                    (0 until signs.length).any { signs.item(it).textContent?.trim().equals("TAB", ignoreCase = true) }
                }
                var score = 0
                if (hasTabString || hasTabClef) score += 100
                if (Regex("guitar|gtr|acoustic|electric|ukulele|bass|lute|tab").containsMatchIn(pLower)) score += 40
                if (!hasTabString && !hasTabClef && Regex("vocal|voice|choir|drum|percussion|piano").containsMatchIn(pLower)) score -= 40
                if (score > bestPartScore) {
                    bestPartScore = score
                    part = pEl
                    instrumentHint = pName
                }
            }
        }
        if (instrumentHint.isEmpty()) {
            val partListNames = root.getElementsByTagName("part-name")
            if (partListNames.length > 0) instrumentHint = partListNames.item(0).textContent?.trim().orEmpty()
        }

        var divisions = 4.0
        var beats = 4
        var beatType = 4
        var bpm = 96
        var capo = 0
        var tuningMidi = standardTuningMap(PRESET_TUNINGS.getValue("guitar_standard"))
        var keyHint = ""
        val warnings = ArrayList<String>()
        val measures = ArrayList<TabMeasure>()
        val chordOrder = ArrayList<String>()

        val measureNodes = directChildren(part).filter { tagEquals(it, "measure") }
        for ((mIdx, measureNode) in measureNodes.withIndex()) {
            if (measures.size >= MAX_SCORE_BARS) {
                warnings.add("MUSICXML_TRUNCATED_AT_256_BARS")
                break
            }
            var beatCursor = 1.0
            var lastOnsetCursor = 1.0
            var lastOnsetDur = 1.0
            val drafts = ArrayList<XmlNoteDraft>()
            var pendingChord: String? = null
            var sameStringConflict = false
            var timelineCorrupt = false
            val voicesInMeasure = LinkedHashSet<String>()

            for (node in directChildren(measureNode)) {
                when {
                    tagEquals(node, "attributes") -> {
                        childText(node, "divisions")?.toDoubleOrNull()?.let {
                            if (it > 0.0) divisions = it
                        }
                        childElement(node, "time")?.let { timeEl ->
                            childText(timeEl, "beats")?.toIntOrNull()?.let { beats = it.coerceIn(1, 16) }
                            childText(timeEl, "beat-type")?.toIntOrNull()?.let { beatType = it.coerceIn(1, 16) }
                        }
                        childElement(node, "key")?.let { keyEl ->
                            val fifths = childText(keyEl, "fifths")?.toIntOrNull()
                            if (fifths != null) {
                                val pc = ((fifths * 7) % 12 + 12) % 12
                                keyHint = NOTE_NAMES[pc]
                            }
                        }
                        for (detail in directChildren(node).filter { tagEquals(it, "staff-details") }) {
                            val parsedTuning = parseStaffTuning(detail)
                            if (parsedTuning.isNotEmpty()) tuningMidi = parsedTuning
                            childText(detail, "capo")?.toIntOrNull()?.let { capo = it.coerceIn(0, 12) }
                            childText(detail, "staff-type")?.let { instrumentHint = "$instrumentHint $it" }
                        }
                    }
                    tagEquals(node, "direction") -> {
                        val sound = directChildren(node).firstOrNull { tagEquals(it, "sound") }
                        sound?.getAttribute("tempo")?.toDoubleOrNull()?.let {
                            if (it > 0.0) bpm = it.toInt().coerceIn(40, 220)
                        }
                        descendantText(node, "per-minute")?.toDoubleOrNull()?.let {
                            if (it > 0.0) bpm = it.toInt().coerceIn(40, 220)
                        }
                    }
                    tagEquals(node, "sound") -> {
                        node.getAttribute("tempo").toDoubleOrNull()?.let {
                            if (it > 0.0) bpm = it.toInt().coerceIn(40, 220)
                        }
                    }
                    tagEquals(node, "harmony") -> {
                        parseHarmonySymbol(node)?.let { pendingChord = it }
                    }
                    tagEquals(node, "backup") || tagEquals(node, "forward") -> {
                        val delta = childText(node, "duration")?.toDoubleOrNull()?.div(divisions) ?: 0.0
                        if (tagEquals(node, "backup")) {
                            val nextCursor = beatCursor - delta
                            if (nextCursor < 1.0 - 0.02) {
                                timelineCorrupt = true
                                beatCursor = 1.0
                            } else {
                                beatCursor = maxOf(1.0, nextCursor)
                            }
                        } else {
                            beatCursor += delta
                        }
                    }
                    tagEquals(node, "note") -> {
                        val kids = directChildren(node)
                        val isChord = kids.any { tagEquals(it, "chord") }
                        val isRest = kids.any { tagEquals(it, "rest") }
                        val typeBeats = childText(node, "type")?.let { TYPE_TO_BEATS[it] }
                        val dur = childText(node, "duration")?.toDoubleOrNull()?.div(divisions)
                            ?: (typeBeats ?: 1.0)
                        val safeDur = dur.coerceIn(0.0625, 16.0)
                        childText(node, "voice")?.let { voicesInMeasure.add(it) }

                        val beatScale = beatType / 4.0
                        val onsetCursor = if (isChord) lastOnsetCursor else beatCursor
                        val onsetDur = if (isChord) lastOnsetDur else safeDur
                        val outBeat = round2(1.0 + (onsetCursor - 1.0) * beatScale)
                        val outDur = round2(onsetDur * beatScale)

                        if (!isChord) {
                            lastOnsetCursor = beatCursor
                            lastOnsetDur = safeDur
                        }
                        if (isRest) {
                            if (!isChord) beatCursor += safeDur
                            continue
                        }

                        // 无损多声部归并：同拍点不同弦合并，仅在同拍点同弦异品或时间轴损坏时 fail-closed 告警
                        val sameBeatDraft = drafts.firstOrNull { kotlin.math.abs(it.beat - outBeat) < 0.02 }
                        val midi = parseNoteMidi(node)
                        val bowStroke = when {
                            descendantElement(node, "down-bow") != null -> "↓"
                            descendantElement(node, "up-bow") != null -> "↑"
                            else -> ""
                        }
                        if (sameBeatDraft != null) {
                            sameBeatDraft.dur = maxOf(sameBeatDraft.dur, outDur)
                            if (midi != null) {
                                val tabNote = parseTechnical(node, tuningMidi, detectTuning(tuningMidi, instrumentHint).second)
                                val hasConflict = sameBeatDraft.notes.any {
                                    it.stringNum == tabNote.stringNum && it.fret != tabNote.fret
                                }
                                if (hasConflict) {
                                    sameStringConflict = true
                                } else if (sameBeatDraft.notes.none { it.stringNum == tabNote.stringNum && it.fret == tabNote.fret }) {
                                    sameBeatDraft.notes.add(tabNote)
                                    sameBeatDraft.midis.add(midi)
                                }
                            }
                            if (sameBeatDraft.chord == null && pendingChord != null) {
                                sameBeatDraft.chord = pendingChord
                                pendingChord = null
                            }
                            if (sameBeatDraft.stroke.isEmpty() && bowStroke.isNotEmpty()) sameBeatDraft.stroke = bowStroke
                            val lyric = descendantText(node, "text")
                            if (!lyric.isNullOrEmpty() && sameBeatDraft.lyric.isEmpty()) sameBeatDraft.lyric = lyric
                        } else {
                            val fresh = XmlNoteDraft(
                                beat = outBeat,
                                dur = outDur,
                                notes = ArrayList(),
                                midis = ArrayList(),
                                chord = pendingChord,
                                stroke = bowStroke,
                                lyric = ""
                            )
                            if (fresh.chord != null) pendingChord = null
                            if (midi != null) {
                                fresh.notes.add(parseTechnical(node, tuningMidi, detectTuning(tuningMidi, instrumentHint).second))
                                fresh.midis.add(midi)
                            }
                            val lyric = descendantText(node, "text")
                            if (!lyric.isNullOrEmpty()) fresh.lyric = lyric
                            drafts.add(fresh)
                        }
                        if (!isChord) beatCursor += safeDur
                    }
                }
            }
            if (sameStringConflict || timelineCorrupt) {
                val w = "MUSICXML_MULTI_VOICE_CONFLICT"
                if (w !in warnings) warnings.add(w)
            }
            drafts.sortBy { it.beat }
            val events = drafts.map { d ->
                val sym = d.chord
                if (sym != null && sym !in chordOrder) chordOrder.add(sym)
                TabEvent(
                    bar = mIdx + 1,
                    beat = d.beat,
                    dur = d.dur,
                    notes = d.notes.toList(),
                    chord = sym,
                    stroke = d.stroke,
                    lyric = d.lyric
                )
            }
            measures.add(TabMeasure(events))
        }

        if (measures.isEmpty()) {
            warnings.add("MUSICXML_NO_MEASURES")
        }
        val (tuningId, instrument) = detectTuning(tuningMidi, instrumentHint)
        val resolvedKey = chordOrder.firstOrNull() ?: keyHint
        return ParsedScore(
            title = title,
            artist = artist,
            bpm = bpm,
            beatsPerBar = beats,
            beatType = beatType,
            capo = capo,
            tuningMidiByString = tuningMidi,
            instrument = instrument,
            tuningId = tuningId,
            arrangedKeyHint = resolvedKey,
            measures = measures,
            chords = chordOrder,
            sectionLabel = "MusicXML 原版解析乐段",
            warnings = warnings
        )
    }

    private fun parseStaffTuning(detail: Element): Map<Int, Int> {
        val out = LinkedHashMap<Int, Int>()
        for (st in directChildren(detail).filter { tagEquals(it, "staff-tuning") }) {
            val stringNum = childText(st, "string")?.toIntOrNull() ?: continue
            val step = childText(st, "tuning-step")?.uppercase(Locale.ROOT) ?: continue
            val alter = childText(st, "tuning-alter")?.toDoubleOrNull()?.toInt() ?: 0
            val octave = childText(st, "tuning-octave")?.toIntOrNull() ?: continue
            val base = STEP_SEMITONE[step] ?: continue
            if (stringNum in 1..8) {
                out[stringNum] = ((octave + 1) * 12 + base + alter).coerceIn(0, 127)
            }
        }
        return out
    }

    private fun parseNoteMidi(note: Element): Int? {
        val pitch = childElement(note, "pitch") ?: return null
        val step = childText(pitch, "step")?.uppercase(Locale.ROOT) ?: return null
        val base = STEP_SEMITONE[step] ?: return null
        val alter = childText(pitch, "alter")?.toDoubleOrNull()?.toInt() ?: 0
        val octave = childText(pitch, "octave")?.toIntOrNull() ?: return null
        return ((octave + 1) * 12 + base + alter).coerceIn(0, 127)
    }

    /** 优先使用 <technical> 的 string/fret，否则按当前调弦自动分配可弹把位。 */
    private fun parseTechnical(note: Element, tuningMidi: Map<Int, Int>, instrument: String): TabNote {
        val technical = descendantElement(note, "technical")
        var stringNum = technical?.let { childText(it, "string")?.toIntOrNull() }
        var fret = technical?.let { childText(it, "fret")?.toIntOrNull() }
        var tech = ""
        if (technical != null) {
            for (el in directChildren(technical)) {
                when (localName(el).lowercase(Locale.ROOT)) {
                    "hammer-on" -> tech = "h"
                    "pull-off" -> tech = "p"
                    "slide" -> tech = "s"
                    "bend" -> tech = "b"
                    "vibrato" -> tech = "v"
                    "harmonic" -> tech = "<>"
                }
            }
        }
        if (tech.isEmpty() && descendantElement(note, "bend") != null) tech = "b"
        val midi = parseNoteMidi(note)
        if (stringNum == null || fret == null || stringNum !in 1..8 || fret < 0 || fret > 24) {
            if (midi != null) {
                val auto = autoAssignTab(midi, tuningMidi, instrument)
                if (stringNum !in 1..8) stringNum = auto.stringNum
                if (fret == null || fret < 0 || fret > 24) fret = auto.fret
            } else {
                stringNum = stringNum?.coerceIn(1, 6) ?: 1
                fret = (fret ?: 0).coerceIn(0, 24)
            }
        }
        return TabNote(stringNum!!, fret!!, tech)
    }

    private fun descendantElement(parent: Element, tag: String): Element? {
        val list = parent.getElementsByTagName(tag)
        if (list.length == 0) return null
        return list.item(0) as? Element
    }

    private fun parseHarmonySymbol(harmony: Element): String? {
        val rootEl = childElement(harmony, "root") ?: harmony
        val rootStep = childText(rootEl, "root-step")?.uppercase(Locale.ROOT) ?: return null
        if (rootStep !in STEP_SEMITONE) return null
        val alter = childText(rootEl, "root-alter")?.toIntOrNull() ?: 0
        val root = rootStep + when {
            alter > 0 -> "#".repeat(alter.coerceAtMost(2))
            alter < 0 -> "b".repeat((-alter).coerceAtMost(2))
            else -> ""
        }
        val bassEl = childElement(harmony, "bass")
        val bassSuffix = bassEl?.let { be ->
            val bs = childText(be, "bass-step")?.uppercase(Locale.ROOT) ?: return@let ""
            if (bs !in STEP_SEMITONE) return@let ""
            val ba = childText(be, "bass-alter")?.toIntOrNull() ?: 0
            "/" + bs + when {
                ba > 0 -> "#".repeat(ba.coerceAtMost(2))
                ba < 0 -> "b".repeat((-ba).coerceAtMost(2))
                else -> ""
            }
        }.orEmpty()
        val kindEl = childElement(harmony, "kind") ?: return root + bassSuffix
        val kindTextAttr = kindEl.getAttribute("text").trim()
        if (kindTextAttr.isNotEmpty() && Regex("^[A-G][#b]?").containsMatchIn(kindTextAttr)) {
            return if (kindTextAttr.contains('/') || bassSuffix.isEmpty()) kindTextAttr else "$kindTextAttr$bassSuffix"
        }
        val kind = kindEl.textContent?.trim()?.lowercase(Locale.ROOT) ?: "major"
        return root + (CHORD_KIND_SUFFIX[kind] ?: "") + bassSuffix
    }

    private fun autoAssignTab(midi: Int, tuningMidi: Map<Int, Int>, instrument: String): TabNote {
        val strings = tuningMidi.entries.sortedByDescending { it.value }
        if (strings.isEmpty()) {
            val open = PRESET_TUNINGS.getValue("guitar_standard")
            return autoAssignTab(midi, standardTuningMap(open), "guitar")
        }
        var bestString = strings.last().key
        var bestFret = 0
        var bestScore = Int.MAX_VALUE
        for ((str, open) in strings) {
            val fret = midi - open
            if (fret in 0..24) {
                val score = fret * 2 + (if (instrument == "bass") -str else str)
                if (score < bestScore) {
                    bestScore = score
                    bestString = str
                    bestFret = fret
                }
            }
        }
        if (bestScore == Int.MAX_VALUE) {
            val nearest = strings.minByOrNull { kotlin.math.abs(midi - it.value) }!!
            bestString = nearest.key
            bestFret = (midi - nearest.value).coerceIn(0, 24)
        }
        return TabNote(bestString, bestFret)
    }

    private fun standardTuningMap(midisHighToLow: List<Int>): Map<Int, Int> {
        val out = LinkedHashMap<Int, Int>()
        // 列表从最高音弦（1 弦）到最低音弦
        midisHighToLow.forEachIndexed { idx, m -> out[idx + 1] = m }
        return out
    }

    private fun detectTuning(tuningMidi: Map<Int, Int>, hint: String): Pair<String, String> {
        val signature = tuningMidi.entries.sortedBy { it.key }.map { it.value }
        for ((id, preset) in PRESET_TUNINGS) {
            if (preset == signature) {
                val instrument = when {
                    id.startsWith("ukulele") -> "ukulele"
                    id.startsWith("bass") -> "bass"
                    else -> "guitar"
                }
                return id to instrument
            }
        }
        val hintLower = hint.lowercase(Locale.ROOT)
        return if (signature.size <= 4 &&
            ("bass" in hintLower || signature.maxOrNull()?.let { it < 52 } == true)
        ) {
            "bass_standard_4" to "bass"
        } else if (signature.size <= 4 && ("ukulele" in hintLower || "uku" in hintLower)) {
            "ukulele_standard" to "ukulele"
        } else {
            "guitar_standard" to "guitar"
        }
    }

    // ------------------------------------------------------------------
    // Guitar Pro .gp3/.gp4/.gp5 二进制解析（移植 studio-backend/gp_parser.py）
    // ------------------------------------------------------------------

    private class GpReader(private val data: ByteArray) {
        var pos: Int = 0
            private set
        var truncated: Boolean = false
            private set
        val length: Int = data.size

        fun skip(n: Int) {
            pos = minOf(length, pos + maxOf(0, n))
        }

        fun u8(): Int {
            if (pos >= length) {
                truncated = true
                return 0
            }
            return data[pos++].toInt() and 0xff
        }

        fun i8(): Int {
            val v = u8()
            return if (v >= 128) v - 256 else v
        }

        fun boolFlag(): Boolean = u8() != 0

        fun i16(): Int {
            if (pos + 2 > length) {
                truncated = true
                pos = length
                return 0
            }
            val v = (data[pos].toInt() and 0xff) or ((data[pos + 1].toInt() and 0xff) shl 8)
            pos += 2
            return if (v >= 0x8000) v - 0x10000 else v
        }

        fun i32(): Int {
            if (pos + 4 > length) {
                truncated = true
                pos = length
                return 0
            }
            val v = (data[pos].toInt() and 0xff) or
                ((data[pos + 1].toInt() and 0xff) shl 8) or
                ((data[pos + 2].toInt() and 0xff) shl 16) or
                ((data[pos + 3].toInt() and 0xff) shl 24)
            pos += 4
            return v
        }

        fun byteSizeString(maxLen: Int): String {
            val declared = u8()
            val rawLen = maxOf(0, minOf(maxLen, length - pos))
            val bytes = data.copyOfRange(pos, pos + rawLen)
            skip(maxLen)
            return String(bytes, 0, minOf(declared, rawLen), Charsets.UTF_8)
                .trim('\u0000', ' ')
        }

        fun intByteSizeString(): String {
            val totalBlock = i32()
            if (totalBlock <= 0 || totalBlock > 65536) return ""
            val declared = u8()
            val rawLen = maxOf(0, minOf(totalBlock - 1, length - pos))
            val bytes = data.copyOfRange(pos, pos + rawLen)
            skip(rawLen)
            return String(bytes, 0, minOf(declared, rawLen), Charsets.UTF_8)
                .trim('\u0000', ' ')
        }

        fun intSizeString(): String {
            val declared = i32()
            if (declared <= 0 || declared > 65536) return ""
            val rawLen = maxOf(0, minOf(declared, length - pos))
            val bytes = data.copyOfRange(pos, pos + rawLen)
            skip(rawLen)
            return String(bytes, Charsets.UTF_8).trim('\u0000', ' ')
        }
    }

    private class GpTrack(
        val name: String,
        val nStrings: Int,
        val tuningsHighToLow: List<Int>,
        val capo: Int,
        val isDrums: Boolean
    )

    private fun parseGpBytes(rawBytes: ByteArray, fileName: String, major: Int): ParsedScore {
        val r = GpReader(rawBytes)
        val declaredHeaderLen = r.u8()
        val headerStr = String(rawBytes, 1, minOf(declaredHeaderLen, maxOf(0, rawBytes.size - 1)), Charsets.UTF_8)
            .trim('\u0000', ' ')
        r.skip(30)

        val title = r.intByteSizeString().ifEmpty { fileName.substringBeforeLast('.', fileName) }
        r.intByteSizeString() // subtitle
        var artist = r.intByteSizeString().ifEmpty { "Guitar Pro 导入" }
        r.intByteSizeString() // album
        if (major >= 5) r.intByteSizeString() // words by
        val musicBy = r.intByteSizeString()
        if (artist == "Guitar Pro 导入" && musicBy.isNotEmpty()) artist = musicBy
        r.intByteSizeString() // copyright
        r.intByteSizeString() // tabber
        r.intByteSizeString() // instructions

        val notices = r.i32()
        for (i in 0 until maxOf(0, minOf(128, notices))) r.intByteSizeString()

        if (major < 5) r.boolFlag() // triplet feel

        if (major >= 4) {
            r.i32() // lyric track
            for (i in 0 until 5) {
                r.i32()
                r.intSizeString()
            }
        }
        if (major > 5) r.skip(19)
        if (major >= 5) {
            r.skip(30)
            for (i in 0 until 10) r.intByteSizeString()
        }

        if (major >= 5) r.intByteSizeString() // tempo name
        var bpm = r.i32()
        if (bpm < 30 || bpm > 300) bpm = 90
        bpm = bpm.coerceIn(40, 220)
        if (major > 5) r.boolFlag()

        r.i8() // key
        if (major >= 4) r.i32() else r.i8() // key octave
        r.skip(768) // 64 MIDI channels * 12
        if (major >= 5) r.skip(42) // musical directions + master reverb

        val measureCount = maxOf(1, minOf(256, r.i32()))
        val trackCount = maxOf(1, minOf(32, r.i32()))

        val measureTimeSigs = ArrayList<Pair<Int, Int>>(measureCount)
        var beatsPerBar = 4
        var beatType = 4
        for (mIdx in 0 until measureCount) {
            if (mIdx > 0 && major >= 5) r.skip(1)
            val flags = r.u8()
            if (flags and 0x01 != 0) beatsPerBar = maxOf(1, r.i8())
            if (flags and 0x02 != 0) beatType = maxOf(1, r.i8())
            if (flags and 0x08 != 0) r.i8()
            if (flags and 0x10 != 0) r.i8()
            if (flags and 0x20 != 0) {
                r.intByteSizeString()
                r.skip(4)
            }
            if (flags and 0x40 != 0) r.skip(2)
            if (major >= 5) {
                if (flags and 0x03 != 0) r.skip(4)
                if (flags and 0x10 == 0) r.skip(1)
                r.u8()
            }
            measureTimeSigs.add(beatsPerBar to beatType)
        }

        val tracks = ArrayList<GpTrack>(trackCount)
        for (tIdx in 0 until trackCount) {
            if (tIdx == 0 && major > 5) r.u8()
            r.u8() // track flags
            val tName = r.byteSizeString(40)
            val nStrings = maxOf(1, minOf(7, r.i32()))
            val tunings = (0 until 7).map { r.i32() }.take(nStrings)
            r.i32() // port
            val chan = r.i32()
            r.i32() // effect channel
            r.i32() // fret count
            val capo = maxOf(0, minOf(12, r.i32()))
            r.skip(4) // color
            if (major > 5) {
                r.skip(49)
                r.intByteSizeString()
                r.intByteSizeString()
            } else if (major == 5) {
                r.skip(44)
            }
            tracks.add(GpTrack(tName, nStrings, tunings, capo, chan == 10))
        }
        if (major >= 5) r.skip(if (major > 5) 1 else 2)

        val mainTrackIdx = tracks.indexOfFirst { !it.isDrums }.let { if (it >= 0) it else 0 }
        val mainTrack = tracks[mainTrackIdx]
        val warnings = ArrayList<String>()
        if (measureCount > MAX_GP_BARS) warnings.add("GP_TRUNCATED_AT_256_BARS")

        val measures = ArrayList<TabMeasure>()
        val chordOrder = ArrayList<String>()
        val parseLimit = minOf(measureCount, MAX_GP_BARS)
        val voices = if (major >= 5) 2 else 1
        var failed = false

        try {
            for (mIdx in 0 until measureCount) {
                for (tIdx in 0 until trackCount) {
                    val tr = tracks[tIdx]
                    val measureDrafts = ArrayList<XmlNoteDraft>()
                    var lastAttachedChord: String? = null
                    for (vIdx in 0 until voices) {
                        val nBeats = r.i32()
                        if (nBeats < 0 || nBeats > 128) {
                            failed = true
                            throw IllegalStateException("GP_INVALID_BEAT_COUNT")
                        }
                        var beatPos = 1.0
                        for (b in 0 until nBeats) {
                            val bFlags = r.u8()
                            if (bFlags and 0x40 != 0) r.u8() // beat status
                            val durCode = r.i8()
                            val exponent = (durCode + 2).coerceIn(0, 8)
                            var durBeats = 4.0 / (1 shl exponent).toDouble()
                            if (bFlags and 0x01 != 0) durBeats *= 1.5
                            var chordName: String? = null
                            if (bFlags and 0x02 != 0) chordName = skipGpChordDiagram(r, major)
                            var beatText = ""
                            if (bFlags and 0x04 != 0) beatText = r.intByteSizeString()
                            var stroke = ""
                            if (bFlags and 0x08 != 0) stroke = readGpBeatEffects(r, major)
                            if (bFlags and 0x10 != 0) {
                                val tempoChange = skipGpMixTableChange(r, major)
                                if (tempoChange in 40..220) bpm = tempoChange
                            }
                            val strBits = r.u8()
                            if (bFlags and 0x20 != 0) {
                                r.i32() // tuplet
                                if (tIdx == mainTrackIdx) {
                                    val w = "GP_COMPLEX_TUPLET_SIMPLIFIED"
                                    if (w !in warnings) warnings.add(w)
                                }
                            }
                            val notesOut = ArrayList<TabNote>()
                            val midisInBeat = ArrayList<Int>()
                            for (bit in 6 downTo 0) {
                                if (strBits and (1 shl bit) == 0) continue
                                val nFlags = r.u8()
                                var nType = 1
                                if (nFlags and 0x20 != 0) nType = r.u8()
                                if (major < 5 && nFlags and 0x01 != 0) r.skip(2)
                                if (nFlags and 0x10 != 0) r.i8() // velocity
                                val fret = if (nFlags and 0x20 != 0) r.i8() else 0
                                if (nFlags and 0x80 != 0) r.skip(2) // fingering
                                if (major >= 5) {
                                    if (nFlags and 0x01 != 0) r.skip(8)
                                    r.skip(1)
                                }
                                var tech = ""
                                if (nFlags and 0x08 != 0) tech = readGpNoteEffects(r, major)
                                val strNum = 7 - bit // 1..7，1 弦为最高音
                                if (strNum in 1..tr.nStrings && nType != 3 && fret >= 0) {
                                    val safeFret = fret.coerceAtMost(24)
                                    notesOut.add(TabNote(strNum, safeFret, tech))
                                    val openMidi = tr.tuningsHighToLow.getOrNull(strNum - 1) ?: 64
                                    midisInBeat.add((openMidi + safeFret).coerceIn(0, 127))
                                }
                            }
                            if (major >= 5) {
                                val bFlags2 = r.i16()
                                if (bFlags2 and 0x0800 != 0) r.u8()
                            }
                            if (tIdx == mainTrackIdx && mIdx < parseLimit && vIdx == 0 && notesOut.isNotEmpty()) {
                                val inferred = chordName?.takeIf { it.isNotEmpty() }
                                    ?: inferChordFromMidis(midisInBeat)
                                if (inferred != null && inferred !in chordOrder) chordOrder.add(inferred)
                                val attachChord = inferred?.takeIf { it != lastAttachedChord }
                                if (attachChord != null) lastAttachedChord = attachChord
                                measureDrafts.add(
                                    XmlNoteDraft(
                                        beat = round2(beatPos),
                                        dur = round2(maxOf(0.25, durBeats)),
                                        notes = notesOut,
                                        midis = midisInBeat,
                                        chord = attachChord,
                                        stroke = stroke,
                                        lyric = beatText
                                    )
                                )
                            } else if (tIdx == mainTrackIdx && mIdx < parseLimit && vIdx > 0 && notesOut.isNotEmpty()) {
                                val w = "GP_PARTIAL_PARSE"
                                if (w !in warnings) warnings.add(w)
                            }
                            beatPos += maxOf(0.25, durBeats)
                        }
                    }
                    if (major >= 5) r.u8() // line break
                    if (tIdx == mainTrackIdx && mIdx < parseLimit && measureDrafts.isNotEmpty()) {
                        measures.add(
                            TabMeasure(
                                measureDrafts.map { d ->
                                    TabEvent(
                                        bar = measures.size + 1,
                                        beat = d.beat,
                                        dur = d.dur,
                                        notes = d.notes.toList(),
                                        chord = d.chord,
                                        stroke = d.stroke,
                                        lyric = d.lyric
                                    )
                                }
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            failed = true
        }
        if (failed || r.truncated) {
            val w = "GP_PARTIAL_PARSE"
            if (w !in warnings) warnings.add(w)
        }
        if (measures.isEmpty()) {
            warnings.add("GP_NO_SOURCE_NOTES")
        }

        val (bpb, btype) = measureTimeSigs.firstOrNull() ?: (4 to 4)
        val tuningMap = LinkedHashMap<Int, Int>()
        mainTrack.tuningsHighToLow.forEachIndexed { idx, m -> tuningMap[idx + 1] = m }
        val (tuningId, instrument) = detectTuning(tuningMap, mainTrack.name)
        return ParsedScore(
            title = title,
            artist = artist,
            bpm = bpm,
            beatsPerBar = bpb,
            beatType = btype,
            capo = mainTrack.capo,
            tuningMidiByString = tuningMap,
            instrument = instrument,
            tuningId = tuningId,
            arrangedKeyHint = chordOrder.firstOrNull() ?: "",
            measures = measures,
            chords = chordOrder,
            sectionLabel = "Guitar Pro (${headerStr.takeLast(5)}) 原版解析乐段",
            warnings = warnings
        )
    }

    private fun skipGpBend(r: GpReader) {
        r.u8()
        r.i32()
        val numPoints = maxOf(0, minOf(64, r.i32()))
        for (i in 0 until numPoints) {
            r.i32()
            r.i32()
            r.u8()
        }
    }

    private fun skipGpChordDiagram(r: GpReader, major: Int): String {
        val hdr = r.u8()
        return if (hdr and 0x01 == 0) {
            val name = r.intByteSizeString()
            val firstFret = r.i32()
            if (firstFret != 0) repeat(6) { r.i32() }
            name
        } else {
            if (major >= 5) {
                r.skip(16)
                val name = r.byteSizeString(21)
                r.skip(4)
                r.i32()
                repeat(7) { r.i32() }
                r.skip(32)
                name
            } else {
                r.skip(25)
                val name = r.byteSizeString(34)
                r.i32()
                repeat(6) { r.i32() }
                r.skip(36)
                name
            }
        }
    }

    private fun readGpNoteEffects(r: GpReader, major: Int): String {
        val flags1 = r.u8()
        val flags2 = if (major >= 4) r.u8() else 0
        var tech = ""
        if (flags1 and 0x01 != 0) {
            skipGpBend(r)
            tech = "b"
        }
        if (flags1 and 0x10 != 0) {
            r.u8(); r.u8(); r.u8(); r.u8()
            if (major >= 5) r.u8()
        }
        if (flags1 and 0x02 != 0 && tech.isEmpty()) tech = "h"
        if (flags1 and 0x04 != 0 && tech.isEmpty()) tech = "s"
        if (major >= 4) {
            if (flags2 and 0x04 != 0) r.u8()
            if (flags2 and 0x08 != 0) {
                r.u8()
                if (tech.isEmpty()) tech = "s"
            }
            if (flags2 and 0x10 != 0) {
                val hType = r.u8()
                if (major >= 5) {
                    if (hType == 2) r.skip(3) else if (hType == 3) r.u8()
                }
                tech = "<>"
            }
            if (flags2 and 0x20 != 0) r.skip(2)
            if (flags2 and 0x40 != 0 && tech.isEmpty()) tech = "v"
        }
        return tech
    }

    private fun readGpBeatEffects(r: GpReader, major: Int): String {
        val flags1 = r.u8()
        val flags2 = if (major >= 4) r.u8() else 0
        var stroke = ""
        if (flags1 and 0x20 != 0) {
            r.u8()
            if (major < 4) r.i32()
        }
        if (flags1 and 0x40 != 0) {
            val down = r.u8()
            val up = r.u8()
            if (down > 0) stroke = "↓" else if (up > 0) stroke = "↑"
        }
        if (flags2 and 0x04 != 0) skipGpBend(r)
        if (flags2 and 0x02 != 0) {
            when (r.u8()) {
                1 -> if (stroke.isEmpty()) stroke = "↑"
                2 -> if (stroke.isEmpty()) stroke = "↓"
            }
        }
        return stroke
    }

    private fun skipGpMixTableChange(r: GpReader, major: Int): Int {
        r.i8()
        if (major >= 5) r.skip(16)
        repeat(6) { r.i8() }
        if (major >= 5) r.intByteSizeString()
        val tempoChange = r.i32()
        r.skip(6)
        if (major >= 5) {
            r.skip(2)
            if (major > 5) {
                r.intByteSizeString()
                r.intByteSizeString()
            }
        }
        return tempoChange
    }

    private fun inferChordFromMidis(midis: List<Int>): String? {
        if (midis.size < 2) return null
        val pcs = midis.map { ((it % 12) + 12) % 12 }.distinct().sorted()
        // 先找完整三和弦（含五音），再退化为根音+三音，避免 Am 被含 C 音的音级误判为 C
        for (requireFifth in listOf(true, false)) {
            for (root in pcs) {
                val rels = pcs.map { (it - root + 12) % 12 }.toSet()
                val major = 4 in rels && (!requireFifth || 7 in rels)
                val minor = 3 in rels && 4 !in rels && (!requireFifth || 7 in rels)
                if (major || minor) {
                    return NOTE_NAMES[root] + if (minor) "m" else ""
                }
            }
        }
        return NOTE_NAMES[pcs.first()]
    }

    // ------------------------------------------------------------------
    // 真实伴奏音轨 & 信任态组装
    // ------------------------------------------------------------------

    private fun buildStemsFromMeasures(
        measures: List<TabMeasure>,
        bpm: Int,
        beatsPerBar: Int,
        tuningMidi: Map<Int, Int>,
        instrument: String
    ): SongStems {
        val msPerBeat = 60000.0 / bpm.coerceIn(40, 220)
        val lead = ArrayList<LeadStemEvent>()
        val guitar = ArrayList<GuitarStemEvent>()
        val bass = ArrayList<BassStemEvent>()
        val drums = ArrayList<DrumStemEvent>()
        val fallbackTuning = standardTuningMap(PRESET_TUNINGS.getValue("guitar_standard"))

        fun midiOf(note: TabNote): Int {
            val open = tuningMidi[note.stringNum] ?: fallbackTuning[note.stringNum] ?: 64
            return (open + note.fret).coerceIn(0, 127)
        }

        measures.forEachIndexed { mIdx, measure ->
            measure.events.forEach { ev ->
                if (ev.notes.isEmpty()) return@forEach
                val ms = ((mIdx * beatsPerBar) + (ev.beat - 1.0)) * msPerBeat
                val eventMs = ms.toLong().coerceAtLeast(0L)
                val durMs = (ev.dur * msPerBeat).toLong().coerceIn(60L, 8000L)
                val midis = ev.notes.map { midiOf(it) }
                val sortedMidis = midis.distinct().sorted()

                guitar.add(
                    GuitarStemEvent(
                        ms = eventMs,
                        midis = sortedMidis,
                        chord = ev.chord.orEmpty(),
                        upstroke = ev.stroke == "↑",
                        isChuck = false,
                        velocity = 0.88,
                        durMs = durMs
                    )
                )
                val hasTech = ev.notes.any { it.tech.isNotEmpty() }
                if (midis.size == 1 || hasTech) {
                    val leadMidi = if (midis.size == 1) midis.first() else midis.maxOrNull()!!
                    lead.add(
                        LeadStemEvent(
                            ms = eventMs,
                            midis = listOf(leadMidi),
                            velocity = 0.90,
                            durMs = durMs
                        )
                    )
                }
                val lowest = sortedMidis.first()
                val bassMidi = if (instrument == "bass" || lowest <= 52) {
                    lowest
                } else {
                    36 + (lowest % 12)
                }
                bass.add(
                    BassStemEvent(
                        ms = eventMs,
                        midi = bassMidi,
                        velocity = 0.85,
                        durMs = durMs.coerceAtMost((msPerBeat * 3.5).toLong())
                    )
                )
            }
            val barStartMs = (mIdx * beatsPerBar * msPerBeat).toLong()
            val drumBeats = beatsPerBar.coerceIn(1, 12)
            for (b in 0 until drumBeats) {
                val type = when (b) {
                    0 -> "kick"
                    2, drumBeats / 2 -> "snare"
                    else -> "hihat"
                }
                drums.add(DrumStemEvent(ms = barStartMs + (b * msPerBeat).toLong(), type = type))
            }
        }
        return SongStems(lead, guitar, bass, drums)
    }

    private fun buildSongItem(
        parsed: ParsedScore,
        rawBytes: ByteArray,
        isGp: Boolean,
        chordCatalog: List<ChordVoicing>,
        parserVersionOverride: String? = null
    ): SongItem {
        val measures = parsed.measures

        val hasPlayableNotes = measures.any { m -> m.events.any { it.notes.isNotEmpty() } }
        val warnings = ArrayList(parsed.warnings.distinct())
        if (!hasPlayableNotes && "NO_SOURCE_TAB" !in warnings) {
            warnings.add("NO_SOURCE_TAB")
        }
        val clean = hasPlayableNotes && warnings.none { !ScoreTrustPolicy.isAdvisoryWarning(it) }
        val chordsInMeasures = ArrayList<String>()
        measures.forEach { m ->
            m.events.forEach { ev ->
                val c = ev.chord?.trim().orEmpty()
                if (c.isNotEmpty() && c !in chordsInMeasures) chordsInMeasures.add(c)
            }
        }
        parsed.chords.forEach { c -> if (c !in chordsInMeasures) chordsInMeasures.add(c) }
        val chords = chordsInMeasures.toList()
        val stems = if (hasPlayableNotes) {
            buildStemsFromMeasures(
                measures,
                parsed.bpm,
                parsed.beatsPerBar,
                parsed.tuningMidiByString,
                parsed.instrument
            )
        } else {
            SongStems(emptyList(), emptyList(), emptyList(), emptyList())
        }
        val msPerBeat = 60000.0 / parsed.bpm.coerceIn(40, 220)
        val totalMs = (measures.size * parsed.beatsPerBar * msPerBeat).toLong()
        val sha = sha256Hex(rawBytes)
        val timeSig = "${parsed.beatsPerBar}/${parsed.beatType}"
        val key = parsed.arrangedKeyHint.ifEmpty { chords.firstOrNull().orEmpty() }
        val chordPro = buildChordPro(parsed, measures, chords, key, timeSig)
        val hasBarre = chords.any { it in setOf("F", "Bm", "B", "F#m", "Gm", "Cm") }
        val tags = buildList {
            add("我的导入")
            add("私有导入")
            add(if (isGp) "GP 原谱" else "MusicXML 原谱")
            add(if (hasPlayableNotes) "SOURCE_TAB_PRESENT" else "NO_SOURCE_TAB")
            if (!clean) add("NEEDS_REVIEW")
        }
        val parserVersion = parserVersionOverride ?: if (isGp) "gp-kt-v1" else "musicxml-kt-v1"
        val sourceType = if (isGp) "user_gp" else "user_musicxml"
        return SongItem(
            id = "user_imp_${sha.take(16)}",
            title = parsed.title,
            artist = parsed.artist,
            category = "我的导入",
            license = "本地个人私有导谱（禁止公开分发）",
            instrument = parsed.instrument,
            tuningId = parsed.tuningId,
            arrangedKey = key,
            capo = parsed.capo,
            bpm = parsed.bpm,
            timeSignature = timeSig,
            beatsPerBar = parsed.beatsPerBar,
            difficultyLabel = "原谱导入",
            hasBarre = hasBarre,
            chords = chords,
            simplifiedChords = chords,
            tags = tags,
            summary = if (clean) {
                "端侧离线解析的私有原版六线谱（${if (isGp) "GP" else "MusicXML"}），未做伪造伴奏"
            } else {
                "端侧解析存在警告，已 fail-closed 禁止多轨伴奏与跟弹"
            },
            chordPro = chordPro,
            totalMs = totalMs,
            tabMeasures = measures,
            stems = stems,
            sourceType = sourceType,
            reviewState = if (clean) "PRIVATE_SOURCE_TAB" else "NEEDS_REVIEW",
            isPrivateImport = true,
            arrangementSource = if (hasPlayableNotes) "source_tab" else "none",
            arrangementStatus = if (hasPlayableNotes) "SOURCE_TAB_PRESENT" else "NO_SOURCE_TAB",
            confidenceStatus = if (clean) "SOURCE_TAB_PARSED" else "NEEDS_REVIEW",
            warnings = warnings,
            sourceSha256 = sha,
            parserVersion = parserVersion
        )
    }

    private fun buildChordPro(
        parsed: ParsedScore,
        measures: List<TabMeasure>,
        chords: List<String>,
        key: String,
        timeSig: String
    ): String {
        val lines = ArrayList<String>()
        lines.add("{title: ${parsed.title}}")
        lines.add("{artist: ${parsed.artist}}")
        lines.add("{key: $key}")
        lines.add("{capo: ${parsed.capo}}")
        lines.add("{tempo: ${parsed.bpm}}")
        lines.add("{time: $timeSig}")
        lines.add("")
        lines.add("{section: ${parsed.sectionLabel}}")
        measures.forEachIndexed { idx, measure ->
            val inlineParts = measure.events.mapNotNull { ev ->
                val ch = ev.chord?.takeIf { it.isNotBlank() }
                val ly = ev.lyric.takeIf { it.isNotBlank() }
                when {
                    ch != null && ly != null -> "[$ch]$ly"
                    ch != null -> "[$ch]"
                    ly != null -> ly
                    else -> null
                }
            }
            if (inlineParts.isNotEmpty()) {
                lines.add("| ${inlineParts.joinToString(" ")} |")
            } else {
                val barChord = chords.getOrNull(idx % maxOf(1, chords.size)).orEmpty()
                val label = if (barChord.isEmpty()) "无和弦标记" else barChord
                lines.add("| [$label] 第 ${idx + 1} 小节原版六线谱 |")
            }
        }
        return lines.joinToString("\n")
    }
}
