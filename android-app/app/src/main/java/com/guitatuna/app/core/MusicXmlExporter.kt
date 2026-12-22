package com.guitatuna.app.core

import com.guitatuna.app.data.SongItem
import com.guitatuna.app.data.TabEvent
import com.guitatuna.app.data.TabNote
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 端侧 MusicXML 3.1 导出器：将 SongItem 的真实六线谱导出为 TAB 记谱 MusicXML，
 * 保证与 [OnDeviceTabFileImporter.importFromBytes] 往返一致（小节、音符、BPM、拍号、和弦）。
 */
object MusicXmlExporter {

    private const val DIVISIONS = 4

    private val PRESET_TUNINGS = mapOf(
        "guitar_standard" to listOf(64, 59, 55, 50, 45, 40),
        "guitar_drop_d" to listOf(64, 59, 55, 50, 45, 38),
        "guitar_half_down" to listOf(63, 58, 54, 49, 44, 39),
        "guitar_open_g" to listOf(62, 59, 55, 50, 43, 38),
        "guitar_dadgad" to listOf(62, 57, 55, 50, 45, 38),
        "ukulele_standard" to listOf(69, 64, 60, 67),
        "ukulele_low_g" to listOf(69, 64, 60, 55),
        "bass_standard_4" to listOf(43, 38, 33, 28)
    )

    private val SEMITONE_STEPS = listOf(
        "C" to 0, "C" to 1, "D" to 0, "D" to 1,
        "E" to 0, "F" to 0, "F" to 1, "G" to 0,
        "G" to 1, "A" to 0, "A" to 1, "B" to 0
    )

    private val SUFFIX_TO_KIND = mapOf(
        "" to "major",
        "m" to "minor",
        "7" to "dominant",
        "maj7" to "major-seventh",
        "m7" to "minor-seventh",
        "m(maj7)" to "minor-major-seventh",
        "6" to "major-sixth",
        "m6" to "minor-sixth",
        "9" to "dominant-ninth",
        "maj9" to "major-ninth",
        "m9" to "minor-ninth",
        "sus4" to "sus4",
        "sus2" to "sus2",
        "dim" to "diminished",
        "dim7" to "diminished-seventh",
        "aug" to "augmented",
        "5" to "power"
    )

    fun exportToMusicXml(song: SongItem): String {
        val tuning = tuningMidis(song)
        val beats = song.beatsPerBar.coerceIn(1, 16)
        val beatType = parseBeatType(song.timeSignature)
        val bpm = song.bpm.coerceIn(40, 220)
        val quarterBeatsPerBar = beats * 4.0 / beatType
        // SongItem 的 beat/dur 以「每小节 beatsPerBar 拍」为单位，导出转为四分音符拍
        val exportScale = quarterBeatsPerBar / beats.coerceAtLeast(1)
        val barDivisions = max(1, (quarterBeatsPerBar * DIVISIONS).roundToInt())

        val sb = StringBuilder(4096)
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<score-partwise version=\"3.1\">\n")
        sb.append("  <work>\n    <work-title>").append(escapeXml(song.title)).append("</work-title>\n  </work>\n")
        sb.append("  <movement-title>").append(escapeXml(song.title)).append("</movement-title>\n")
        sb.append("  <identification>\n    <creator type=\"composer\">")
        sb.append(escapeXml(song.artist.ifEmpty { "DaishuTuner" }))
        sb.append("</creator>\n  </identification>\n")
        sb.append("  <part-list>\n    <score-part id=\"P1\">\n")
        sb.append("      <part-name>").append(escapeXml(partName(song))).append("</part-name>\n")
        sb.append("      <part-abbreviation>").append(escapeXml(partName(song).take(6))).append("</part-abbreviation>\n")
        sb.append("    </score-part>\n  </part-list>\n")
        sb.append("  <part id=\"P1\">\n")

        song.tabMeasures.forEachIndexed { mIdx, measure ->
            sb.append("    <measure number=\"").append(mIdx + 1).append("\">\n")
            if (mIdx == 0) {
                appendAttributes(sb, song, tuning, beats, beatType, bpm)
            }
            val grouped = groupEvents(measure.events, exportScale)
            var cursorDiv = 0
            for (group in grouped) {
                val posDiv = (group.beatOffsetQuarters * DIVISIONS).roundToInt().coerceAtLeast(0)
                val durDiv = max(1, (group.durQuarters * DIVISIONS).roundToInt())
                if (posDiv > cursorDiv) {
                    appendRest(sb, posDiv - cursorDiv)
                    cursorDiv = posDiv
                }
                val writePos = max(posDiv, cursorDiv)
                if (writePos > cursorDiv) {
                    appendRest(sb, writePos - cursorDiv)
                    cursorDiv = writePos
                }
                group.event.chord?.trim()?.takeIf { it.isNotEmpty() }?.let { chord ->
                    appendHarmony(sb, chord)
                }
                if (group.event.notes.isEmpty()) {
                    appendRest(sb, durDiv)
                } else {
                    appendNotes(sb, group.event, tuning, durDiv)
                }
                cursorDiv += durDiv
            }
            if (cursorDiv < barDivisions) {
                appendRest(sb, barDivisions - cursorDiv)
            }
            sb.append("    </measure>\n")
        }
        if (song.tabMeasures.isEmpty()) {
            sb.append("    <measure number=\"1\">\n")
            appendAttributes(sb, song, tuning, beats, beatType, bpm)
            appendRest(sb, barDivisions)
            sb.append("    </measure>\n")
        }
        sb.append("  </part>\n")
        sb.append("</score-partwise>\n")
        return sb.toString()
    }

    private class EventGroup(
        val beatOffsetQuarters: Double,
        val durQuarters: Double,
        val event: TabEvent
    )

    private fun groupEvents(events: List<TabEvent>, exportScale: Double): List<EventGroup> {
        val byPosition = LinkedHashMap<Int, MutableList<TabEvent>>()
        for (ev in events.sortedBy { it.beat }) {
            val pos = ((ev.beat - 1.0) * exportScale * DIVISIONS).roundToInt().coerceAtLeast(0)
            byPosition.getOrPut(pos) { ArrayList() }.add(ev)
        }
        return byPosition.entries.sortedBy { it.key }.map { (pos, list) ->
            val notes = ArrayList<TabNote>()
            val seen = HashSet<String>()
            var chord: String? = null
            var stroke = ""
            var lyric = ""
            list.forEach { ev ->
                ev.notes.forEach { n ->
                    val key = "${n.stringNum}:${n.fret}:${n.tech}"
                    if (seen.add(key)) notes.add(n)
                }
                if (chord == null) chord = ev.chord
                if (stroke.isEmpty()) stroke = ev.stroke
                if (lyric.isEmpty()) lyric = ev.lyric
            }
            val durQuarters = (list.maxOfOrNull { it.dur } ?: 1.0) * exportScale
            EventGroup(
                beatOffsetQuarters = pos.toDouble() / DIVISIONS,
                durQuarters = durQuarters,
                event = TabEvent(
                    bar = list.first().bar,
                    beat = list.first().beat,
                    dur = list.maxOfOrNull { it.dur } ?: 1.0,
                    notes = notes,
                    chord = chord,
                    stroke = stroke,
                    lyric = lyric
                )
            )
        }
    }

    private fun appendAttributes(
        sb: StringBuilder,
        song: SongItem,
        tuning: List<Int>,
        beats: Int,
        beatType: Int,
        bpm: Int
    ) {
        sb.append("      <attributes>\n")
        sb.append("        <divisions>").append(DIVISIONS).append("</divisions>\n")
        sb.append("        <time><beats>").append(beats)
            .append("</beats><beat-type>").append(beatType).append("</beat-type></time>\n")
        sb.append("        <clef><sign>TAB</sign><line>5</line></clef>\n")
        sb.append("        <staff-details>\n")
        sb.append("          <staff-type>tab</staff-type>\n")
        sb.append("          <staff-lines>").append(tuning.size).append("</staff-lines>\n")
        tuning.forEachIndexed { idx, openMidi ->
            val (step, alter, octave) = midiToPitch(openMidi)
            sb.append("          <staff-tuning>\n")
            sb.append("            <string>").append(idx + 1).append("</string>\n")
            sb.append("            <tuning-step>").append(step).append("</tuning-step>\n")
            if (alter != 0) {
                sb.append("            <tuning-alter>").append(alter).append("</tuning-alter>\n")
            }
            sb.append("            <tuning-octave>").append(octave).append("</tuning-octave>\n")
            sb.append("          </staff-tuning>\n")
        }
        if (song.capo > 0) {
            sb.append("          <capo>").append(song.capo).append("</capo>\n")
        }
        sb.append("        </staff-details>\n")
        sb.append("      </attributes>\n")
        sb.append("      <direction placement=\"above\">\n")
        sb.append("        <direction-type>\n")
        sb.append("          <metronome><beat-unit>quarter</beat-unit><per-minute>")
            .append(bpm).append("</per-minute></metronome>\n")
        sb.append("        </direction-type>\n")
        sb.append("        <sound tempo=\"").append(bpm).append("\"/>\n")
        sb.append("      </direction>\n")
    }

    private fun appendHarmony(sb: StringBuilder, symbol: String) {
        val trimmed = symbol.trim()
        val slashIdx = trimmed.indexOf('/')
        val clean = if (slashIdx >= 0) trimmed.substring(0, slashIdx).trim() else trimmed
        val bassPart = if (slashIdx in 0 until trimmed.lastIndex) trimmed.substring(slashIdx + 1).trim() else ""
        val match = Regex("^([A-Ga-g])([#b]?)(.*)$").find(clean)
        val step = match?.groupValues?.get(1)?.uppercase() ?: "C"
        val alter = when (match?.groupValues?.get(2)) {
            "#" -> 1
            "b" -> -1
            else -> 0
        }
        val suffix = match?.groupValues?.get(3).orEmpty()
        val kind = SUFFIX_TO_KIND[suffix] ?: "major"
        val textAttr = if (SUFFIX_TO_KIND[suffix] != null && "$step${match?.groupValues?.get(2).orEmpty()}$suffix" == clean) {
            ""
        } else {
            " text=\"${escapeXml(trimmed)}\""
        }
        sb.append("      <harmony>\n")
        sb.append("        <root><root-step>").append(step).append("</root-step>")
        if (alter != 0) {
            sb.append("<root-alter>").append(alter).append("</root-alter>")
        }
        sb.append("</root>\n")
        sb.append("        <kind").append(textAttr).append(">").append(kind).append("</kind>\n")
        if (bassPart.isNotEmpty()) {
            val bm = Regex("^([A-Ga-g])([#b]?)$").find(bassPart)
            if (bm != null) {
                val bStep = bm.groupValues[1].uppercase()
                val bAlter = when (bm.groupValues[2]) {
                    "#" -> 1
                    "b" -> -1
                    else -> 0
                }
                sb.append("        <bass><bass-step>").append(bStep).append("</bass-step>")
                if (bAlter != 0) {
                    sb.append("<bass-alter>").append(bAlter).append("</bass-alter>")
                }
                sb.append("</bass>\n")
            }
        }
        sb.append("      </harmony>\n")
    }

    private fun appendNotes(sb: StringBuilder, ev: TabEvent, tuning: List<Int>, durDiv: Int) {
        val (typeName, isDotted) = noteTypeAndDot(durDiv)
        ev.notes.forEachIndexed { idx, note ->
            val open = tuning.getOrNull(note.stringNum - 1) ?: 64
            val (step, alter, octave) = midiToPitch(open + note.fret)
            sb.append("      <note>\n")
            if (idx > 0) sb.append("        <chord/>\n")
            sb.append("        <pitch><step>").append(step).append("</step>")
            if (alter != 0) sb.append("<alter>").append(alter).append("</alter>")
            sb.append("<octave>").append(octave).append("</octave></pitch>\n")
            sb.append("        <duration>").append(durDiv).append("</duration>\n")
            sb.append("        <voice>1</voice>\n")
            sb.append("        <type>").append(typeName).append("</type>\n")
            if (isDotted) {
                sb.append("        <dot/>\n")
            }
            sb.append("        <notations>\n")
            sb.append("          <technical>\n")
            sb.append("            <string>").append(note.stringNum.coerceIn(1, 8)).append("</string>\n")
            sb.append("            <fret>").append(note.fret.coerceAtLeast(0)).append("</fret>\n")
            if (note.tech == "b") {
                sb.append("            <bend><bend-alter>2</bend-alter></bend>\n")
            }
            if (idx == 0) {
                when (ev.stroke) {
                    "↓" -> sb.append("            <down-bow/>\n")
                    "↑" -> sb.append("            <up-bow/>\n")
                }
            }
            when (note.tech) {
                "h" -> sb.append("            <hammer-on type=\"start\"/>\n")
                "p" -> sb.append("            <pull-off type=\"start\"/>\n")
                "s" -> sb.append("            <slide type=\"start\"/>\n")
                "v" -> sb.append("            <vibrato type=\"start\"/>\n")
                "<>" -> sb.append("            <harmonic/>\n")
            }
            sb.append("          </technical>\n")
            sb.append("        </notations>\n")
            if (idx == 0 && ev.lyric.isNotBlank()) {
                sb.append("        <lyric><text>").append(escapeXml(ev.lyric)).append("</text></lyric>\n")
            }
            sb.append("      </note>\n")
        }
    }

    private fun appendRest(sb: StringBuilder, durDiv: Int) {
        val (typeName, isDotted) = noteTypeAndDot(durDiv)
        sb.append("      <note>\n")
        sb.append("        <rest/>\n")
        sb.append("        <duration>").append(durDiv).append("</duration>\n")
        sb.append("        <voice>1</voice>\n")
        sb.append("        <type>").append(typeName).append("</type>\n")
        if (isDotted) {
            sb.append("        <dot/>\n")
        }
        sb.append("      </note>\n")
    }

    private fun midiToPitch(midi: Int): Triple<String, Int, Int> {
        val safe = midi.coerceIn(0, 127)
        val (step, alter) = SEMITONE_STEPS[safe % 12]
        return Triple(step, alter, safe / 12 - 1)
    }

    private fun noteTypeAndDot(durDiv: Int): Pair<String, Boolean> = when {
        durDiv >= 16 -> "whole" to false
        durDiv >= 12 -> "half" to true
        durDiv >= 8 -> "half" to false
        durDiv >= 6 -> "quarter" to true
        durDiv >= 4 -> "quarter" to false
        durDiv >= 3 -> "eighth" to true
        durDiv >= 2 -> "eighth" to false
        durDiv >= 1 -> "16th" to false
        else -> "32nd" to false
    }

    private fun parseBeatType(timeSignature: String): Int {
        val parts = timeSignature.trim().split('/')
        return parts.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..16 } ?: 4
    }

    private fun tuningMidis(song: SongItem): List<Int> {
        return PRESET_TUNINGS[song.tuningId] ?: when (song.instrument) {
            "bass" -> PRESET_TUNINGS.getValue("bass_standard_4")
            "ukulele" -> PRESET_TUNINGS.getValue("ukulele_standard")
            else -> PRESET_TUNINGS.getValue("guitar_standard")
        }
    }

    private fun partName(song: SongItem): String = when (song.instrument) {
        "bass" -> "Bass TAB"
        "ukulele" -> "Ukulele TAB"
        else -> "Guitar TAB"
    }

    fun escapeXml(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> {
                    if (ch.code < 0x20 && ch != '\n' && ch != '\r' && ch != '\t') {
                        sb.append(' ')
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }
}
