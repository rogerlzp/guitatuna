package com.guitatuna.app.data

import android.content.Context
import androidx.annotation.VisibleForTesting
import com.guitatuna.app.BuildConfig
import com.guitatuna.app.core.PitchDspEngine
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class TuningStringItem(
    val stringNum: Int,
    val note: String,
    val pitchClass: String,
    val midi: Int,
    val hz: Double
) {
    fun toDspTarget() = PitchDspEngine.TargetString(stringNum, note, pitchClass, midi, hz)
}

data class TuningPreset(
    val id: String,
    val instrument: String,
    val instrumentName: String,
    val name: String,
    val description: String,
    val strings: List<TuningStringItem>
)

data class ChordVoicing(
    val id: String,
    val instrument: String,
    val symbol: String,
    val nameZh: String,
    val frets: List<Int>,
    val fingers: List<Int>,
    val isBarre: Boolean,
    val simplifiedTo: String?,
    val midiNotes: List<Int>,
    val chroma: DoubleArray,
    val description: String
)

data class TabNote(
    val stringNum: Int,
    val fret: Int,
    val tech: String = ""
)

data class TabEvent(
    val bar: Int,
    val beat: Double,
    val dur: Double,
    val notes: List<TabNote>,
    val chord: String?,
    val stroke: String = "",
    val lyric: String = ""
)

data class TabMeasure(val events: List<TabEvent>)

data class LeadStemEvent(
    val ms: Long,
    val midis: List<Int>,
    val velocity: Double = 0.92,
    val durMs: Long = 0L
)
data class GuitarStemEvent(
    val ms: Long,
    val midis: List<Int>,
    val chord: String,
    val upstroke: Boolean = false,
    val isChuck: Boolean = false,
    val velocity: Double = 0.92,
    val durMs: Long = 0L
)
data class BassStemEvent(val ms: Long, val midi: Int, val velocity: Double = 0.92, val durMs: Long = 0L)
data class DrumStemEvent(val ms: Long, val type: String, val velocity: Double = 0.90)

data class SongStems(
    val lead: List<LeadStemEvent>,
    val guitar: List<GuitarStemEvent>,
    val bass: List<BassStemEvent>,
    val drums: List<DrumStemEvent>
)

data class SongItem(
    val id: String,
    val title: String,
    val artist: String,
    val category: String,
    val license: String,
    val instrument: String,
    val tuningId: String,
    val arrangedKey: String,
    val capo: Int,
    val bpm: Int,
    val timeSignature: String,
    val beatsPerBar: Int,
    val difficultyLabel: String,
    val hasBarre: Boolean,
    val chords: List<String>,
    val simplifiedChords: List<String>,
    val tags: List<String>,
    val summary: String,
    val chordPro: String,
    val totalMs: Long,
    val tabMeasures: List<TabMeasure>,
    val stems: SongStems,
    val qualityTier: String = "L2",
    val preferNylon: Boolean = false,
    val sourceReference: String = "",
    val loudnessTrimDb: Float = 0f,
    val sourceType: String = "builtin_pd",
    val reviewState: String = "VERIFIED",
    val isPrivateImport: Boolean = false,
    val arrangementSource: String = "source_tab",
    val arrangementStatus: String = "SOURCE_TAB_PRESENT",
    val confidenceStatus: String = "VERIFIED",
    val warnings: List<String> = emptyList(),
    val sourceSha256: String = "",
    val parserVersion: String = ""
)

data class CatalogBundle(
    val tunings: List<TuningPreset>,
    val chords: List<ChordVoicing>,
    val songs: List<SongItem>
)

object CatalogRepository {

    private const val SYNC_CACHE_FILE = "synced_catalog.json"
    private const val USER_IMPORTED_FILE = "user_imported_songs.json"
    private val QUARANTINED_SONG_IDS = setOf("pd_kangdingqingge", "pd_exp_uku_happy_birthday")

    @Volatile
    var cachedChordChromaMap: Map<String, DoubleArray> = emptyMap()

    /**
     * 轻量冷启动预设（零 JSON 解析，主线程瞬时就绪），供首帧渲染调音台与欢迎页；
     * 完整曲库由后台 IO 线程异步加载替换。
     */
    fun bootstrapTuningsOnly(): CatalogBundle {
        val tunings = listOf(
            TuningPreset(
                id = "guitar_standard",
                instrument = "guitar",
                instrumentName = "民谣/电吉他",
                name = "标准调弦 (Standard)",
                description = "吉他通用标准定弦 E-A-D-G-B-E，适用 95% 弹唱与指弹曲目",
                strings = listOf(
                    TuningStringItem(6, "E2", "E", 40, 82.41),
                    TuningStringItem(5, "A2", "A", 45, 110.0),
                    TuningStringItem(4, "D3", "D", 50, 146.83),
                    TuningStringItem(3, "G3", "G", 55, 196.0),
                    TuningStringItem(2, "B3", "B", 59, 246.94),
                    TuningStringItem(1, "E4", "E", 64, 329.63)
                )
            ),
            TuningPreset(
                id = "guitar_drop_d",
                instrument = "guitar",
                instrumentName = "民谣/电吉他",
                name = "Drop D 调弦",
                description = "6弦降低全音至 D2，低音浑厚共鸣极佳，常用于指弹与摇滚 Riff",
                strings = listOf(
                    TuningStringItem(6, "D2", "D", 38, 73.42),
                    TuningStringItem(5, "A2", "A", 45, 110.0),
                    TuningStringItem(4, "D3", "D", 50, 146.83),
                    TuningStringItem(3, "G3", "G", 55, 196.0),
                    TuningStringItem(2, "B3", "B", 59, 246.94),
                    TuningStringItem(1, "E4", "E", 64, 329.63)
                )
            ),
            TuningPreset(
                id = "guitar_half_down",
                instrument = "guitar",
                instrumentName = "民谣/电吉他",
                name = "降半音调弦 (Eb Standard)",
                description = "全弦降低半音，张力更柔和且降低高音演唱压力",
                strings = listOf(
                    TuningStringItem(6, "D#2", "D#", 39, 77.78),
                    TuningStringItem(5, "G#2", "G#", 44, 103.83),
                    TuningStringItem(4, "C#3", "C#", 49, 138.59),
                    TuningStringItem(3, "F#3", "F#", 54, 185.0),
                    TuningStringItem(2, "A#3", "A#", 58, 233.08),
                    TuningStringItem(1, "D#4", "D#", 63, 311.13)
                )
            ),
            TuningPreset(
                id = "guitar_open_g",
                instrument = "guitar",
                instrumentName = "民谣/电吉他",
                name = "Open G 开放调弦",
                description = "空弦扫弦即构成完整 G 大三和弦，滑棒布鲁斯经典定弦",
                strings = listOf(
                    TuningStringItem(6, "D2", "D", 38, 73.42),
                    TuningStringItem(5, "G2", "G", 43, 98.0),
                    TuningStringItem(4, "D3", "D", 50, 146.83),
                    TuningStringItem(3, "G3", "G", 55, 196.0),
                    TuningStringItem(2, "B3", "B", 59, 246.94),
                    TuningStringItem(1, "D4", "D", 62, 293.66)
                )
            ),
            TuningPreset(
                id = "guitar_dadgad",
                instrument = "guitar",
                instrumentName = "民谣/电吉他",
                name = "DADGAD 凯尔特指弹",
                description = "押尾光太郎等指弹大师常用空灵定弦",
                strings = listOf(
                    TuningStringItem(6, "D2", "D", 38, 73.42),
                    TuningStringItem(5, "A2", "A", 45, 110.0),
                    TuningStringItem(4, "D3", "D", 50, 146.83),
                    TuningStringItem(3, "G3", "G", 55, 196.0),
                    TuningStringItem(2, "A3", "A", 57, 220.0),
                    TuningStringItem(1, "D4", "D", 62, 293.66)
                )
            ),
            TuningPreset(
                id = "ukulele_standard",
                instrument = "ukulele",
                instrumentName = "尤克里里",
                name = "尤克里里标准 (High-G)",
                description = "标准高音 G4-C4-E4-A4 定弦，音色欢快明亮",
                strings = listOf(
                    TuningStringItem(4, "G4", "G", 67, 392.0),
                    TuningStringItem(3, "C4", "C", 60, 261.63),
                    TuningStringItem(2, "E4", "E", 64, 329.63),
                    TuningStringItem(1, "A4", "A", 69, 440.0)
                )
            ),
            TuningPreset(
                id = "ukulele_low_g",
                instrument = "ukulele",
                instrumentName = "尤克里里",
                name = "尤克里里低音 G (Low-G)",
                description = "4弦更换低八度 G3 缠弦，拓展旋律低音域适合指弹独奏",
                strings = listOf(
                    TuningStringItem(4, "G3", "G", 55, 196.0),
                    TuningStringItem(3, "C4", "C", 60, 261.63),
                    TuningStringItem(2, "E4", "E", 64, 329.63),
                    TuningStringItem(1, "A4", "A", 69, 440.0)
                )
            ),
            TuningPreset(
                id = "bass_standard_4",
                instrument = "bass",
                instrumentName = "电贝斯",
                name = "四弦贝斯标准 (E-A-D-G)",
                description = "标准 4 弦电贝斯低频定弦（最低 E1 = 41.2Hz）",
                strings = listOf(
                    TuningStringItem(4, "E1", "E", 28, 41.2),
                    TuningStringItem(3, "A1", "A", 33, 55.0),
                    TuningStringItem(2, "D2", "D", 38, 73.42),
                    TuningStringItem(1, "G2", "G", 43, 98.0)
                )
            )
        )
        return CatalogBundle(tunings = tunings, chords = emptyList(), songs = emptyList())
    }

    fun loadCatalog(context: Context): CatalogBundle {
        val baseBundle = run {
            val cachedFile = File(context.filesDir, SYNC_CACHE_FILE)
            if (cachedFile.exists()) {
                try {
                    val cachedStr = cachedFile.readText(Charsets.UTF_8)
                    val root = JSONObject(cachedStr)
                    if (root.optInt("bundle_version_code", -1) == BuildConfig.VERSION_CODE) {
                        return@run parseCatalogJson(cachedStr)
                    } else {
                        cachedFile.delete()
                    }
                } catch (_: Throwable) {
                    runCatching { cachedFile.delete() }
                }
            }
            val raw = context.assets.open("catalog.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseCatalogJson(raw)
        }
        val imported = loadUserImportedSongs(context)
        val customTunings = runCatching {
            com.guitatuna.app.core.CustomTuningStore.loadPresets(context)
        }.getOrDefault(emptyList())
        val mergedTunings = if (customTunings.isEmpty()) baseBundle.tunings else baseBundle.tunings + customTunings
        val mergedSongs = if (imported.isEmpty()) baseBundle.songs else imported + baseBundle.songs
        return baseBundle.copy(tunings = mergedTunings, songs = mergedSongs)
    }

    private fun chordRootSemitone(chordSymbol: String): Int {
        val base = chordSymbol.substringBefore('/').trim()
        if (base.isEmpty()) return 0
        var pc = when (base[0].uppercaseChar()) {
            'C' -> 0
            'D' -> 2
            'E' -> 4
            'F' -> 5
            'G' -> 7
            'A' -> 9
            'B' -> 11
            else -> 0
        }
        if (base.length >= 2) {
            when (base[1]) {
                '#' -> pc = (pc + 1) % 12
                'b' -> pc = (pc + 11) % 12
            }
        }
        return pc
    }

    fun resolveChordMidiAndTabNotes(
        chordSymbol: String,
        chordCatalog: List<ChordVoicing> = emptyList()
    ): Pair<List<Int>, List<TabNote>> {
        val clean = chordSymbol.trim()
        val matched = chordCatalog.firstOrNull {
            it.instrument == "guitar" && it.symbol.equals(clean, ignoreCase = true)
        } ?: chordCatalog.firstOrNull {
            it.instrument == "guitar" && it.symbol.equals(clean.substringBefore('/'), ignoreCase = true)
        }
        if (matched != null && matched.midiNotes.isNotEmpty()) {
            val notes = matched.frets.mapIndexedNotNull { idx, fret ->
                if (fret >= 0) TabNote(stringNum = 6 - idx, fret = fret) else null
            }.ifEmpty { listOf(TabNote(5, 0), TabNote(3, 0)) }
            return matched.midiNotes to notes
        }
        val pc = chordRootSemitone(clean)
        val bass = 40 + ((pc - 4 + 12) % 12) // E2..D#3 range
        val lower = clean.lowercase()
        val thirdOffset = when {
            lower.contains("sus4") -> 5
            lower.contains("sus2") -> 2
            lower.contains("m") && !lower.contains("maj") -> 3
            else -> 4
        }
        val midis = buildList {
            add(bass)
            add(bass + 7)
            add(bass + 12)
            add(bass + 12 + thirdOffset)
            add(bass + 19)
            if (lower.contains("maj7")) add(bass + 23)
            else if (lower.contains("7")) add(bass + 22)
        }
        val openFrets = (pc % 5)
        val tabNotes = listOf(TabNote(5, openFrets), TabNote(3, (openFrets + 2).coerceAtMost(5)), TabNote(2, openFrets))
        return midis to tabNotes
    }

    fun buildRealMeasuresAndStems(
        chordsOut: List<String>,
        bpm: Int,
        chordCatalog: List<ChordVoicing> = emptyList()
    ): Pair<List<TabMeasure>, SongStems> {
        if (chordsOut.isEmpty()) {
            return emptyList<TabMeasure>() to SongStems(emptyList(), emptyList(), emptyList(), emptyList())
        }
        val msPerBeat = 60000.0 / bpm.coerceIn(40, 220)
        val barChords = chordsOut

        val measures = ArrayList<TabMeasure>(barChords.size)
        val guitarStems = ArrayList<GuitarStemEvent>(barChords.size * 2)
        val bassStems = ArrayList<BassStemEvent>(barChords.size)
        val drumStems = ArrayList<DrumStemEvent>(barChords.size * 4)

        barChords.forEachIndexed { idx, ch ->
            val (midis, tabNotes) = resolveChordMidiAndTabNotes(ch, chordCatalog)
            val highNotes = tabNotes.takeLast(3.coerceAtMost(tabNotes.size))
            measures.add(
                TabMeasure(
                    events = listOf(
                        TabEvent(idx + 1, 1.0, 2.0, tabNotes, ch, stroke = "↓", lyric = ""),
                        TabEvent(idx + 1, 3.0, 2.0, highNotes, null, stroke = "↑", lyric = "")
                    )
                )
            )
            val barStartMs = (idx * 4 * msPerBeat).toLong()
            guitarStems.add(
                GuitarStemEvent(
                    ms = barStartMs,
                    midis = midis,
                    chord = ch,
                    upstroke = false,
                    isChuck = false,
                    velocity = 0.88,
                    durMs = (1.8 * msPerBeat).toLong()
                )
            )
            guitarStems.add(
                GuitarStemEvent(
                    ms = barStartMs + (2.0 * msPerBeat).toLong(),
                    midis = midis.takeLast(minOf(4, midis.size)),
                    chord = ch,
                    upstroke = true,
                    isChuck = false,
                    velocity = 0.72,
                    durMs = (1.6 * msPerBeat).toLong()
                )
            )
            val bassPc = chordRootSemitone(ch.substringAfter('/', ch))
            val bassMidi = 36 + bassPc // C2..B2
            bassStems.add(
                BassStemEvent(
                    ms = barStartMs,
                    midi = bassMidi,
                    velocity = 0.85,
                    durMs = (3.5 * msPerBeat).toLong()
                )
            )
            for (b in 0 until 4) {
                val t = if (b == 0) "kick" else if (b == 2) "snare" else "hihat"
                drumStems.add(DrumStemEvent(ms = barStartMs + (b * msPerBeat).toLong(), type = t))
            }
        }
        return measures to SongStems(emptyList(), guitarStems, bassStems, drumStems)
    }

    fun importPastedWebTab(
        context: Context,
        rawText: String,
        title: String,
        artist: String,
        chordCatalog: List<ChordVoicing> = emptyList()
    ): SongItem {
        val chordsOut = ArrayList<String>()
        val capoBpm = IntArray(2)
        val chordPro = com.guitatuna.app.core.ScoreTheoryEngine.convertWebTextTabToChordPro(
            rawText, title, artist, chordsOut, capoBpm
        )
        val capo = capoBpm[0]
        val bpm = capoBpm[1].coerceIn(40, 220)
        val key = Regex("\\{key:\\s*([^}]+)\\}").find(chordPro)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val cleanChords = chordsOut.distinct()
        val warnings = buildList {
            add("仅包含歌词/和弦图，不含来源六线谱；未自动生成指法或伴奏")
            if (cleanChords.isEmpty()) {
                add("未识别到有效和弦标记，请人工复核原谱")
            }
        }
        val reviewState = if (cleanChords.isEmpty()) "NEEDS_REVIEW" else "PRIVATE_DRAFT"
        val confidenceStatus = if (cleanChords.isEmpty()) "NEEDS_REVIEW" else "USER_IMPORTED_UNVERIFIED"
        val measures = emptyList<TabMeasure>()
        val stems = SongStems(emptyList(), emptyList(), emptyList(), emptyList())

        val song = SongItem(
            id = "user_imp_${System.currentTimeMillis()}",
            title = title,
            artist = artist,
            category = "我的导入",
            license = "本地个人私有导谱（禁止公开分发）",
            instrument = "guitar",
            tuningId = "guitar_standard",
            arrangedKey = key,
            capo = capo,
            bpm = bpm,
            timeSignature = "4/4",
            beatsPerBar = 4,
            difficultyLabel = "自定义导谱",
            hasBarre = cleanChords.any { it in listOf("F", "Bm", "B", "F#m") },
            chords = cleanChords,
            simplifiedChords = cleanChords,
            tags = listOf("我的导入", "双行网谱", "私有草稿", "NO_SOURCE_TAB"),
            summary = "手机本地私有草稿（仅歌词/和弦图，无来源六线谱，未自动伪造伴奏）",
            chordPro = chordPro,
            totalMs = 0L,
            tabMeasures = measures,
            stems = stems,
            sourceType = "user_text_tab",
            reviewState = reviewState,
            isPrivateImport = true,
            arrangementSource = "none",
            arrangementStatus = "NO_SOURCE_TAB",
            confidenceStatus = confidenceStatus,
            warnings = warnings
        )

        return saveImportedSong(context, song)
    }

    /** Atomically persist any private imported SongItem (text/ChordPro, GP3-5, or MusicXML/MXL). */
    fun saveImportedSong(context: Context, song: SongItem): SongItem {
        try {
            val file = File(context.filesDir, USER_IMPORTED_FILE)
            val arr = if (file.exists()) JSONArray(file.readText(Charsets.UTF_8)) else JSONArray()
            val measuresJson = JSONArray().apply {
                song.tabMeasures.forEach { m ->
                    put(JSONObject().apply {
                        put("events", JSONArray().apply {
                            m.events.forEach { ev ->
                                put(JSONObject().apply {
                                    put("bar", ev.bar)
                                    put("beat", ev.beat)
                                    put("dur", ev.dur)
                                    put("chord", ev.chord ?: JSONObject.NULL)
                                    put("stroke", ev.stroke)
                                    put("lyric", ev.lyric)
                                    put("notes", JSONArray().apply {
                                        ev.notes.forEach { n ->
                                            put(JSONObject().apply {
                                                put("string", n.stringNum)
                                                put("fret", n.fret)
                                                put("tech", n.tech)
                                            })
                                        }
                                    })
                                })
                            }
                        })
                    })
                }
            }
            val stemsJson = JSONObject().apply {
                put("lead", JSONArray().apply {
                    song.stems.lead.forEach { l ->
                        put(JSONObject().apply {
                            put("ms", l.ms)
                            put("midis", JSONArray(l.midis))
                            put("velocity", l.velocity)
                            put("dur_ms", l.durMs)
                        })
                    }
                })
                put("guitar", JSONArray().apply {
                    song.stems.guitar.forEach { g ->
                        put(JSONObject().apply {
                            put("ms", g.ms)
                            put("midis", JSONArray(g.midis))
                            put("chord", g.chord)
                            put("upstroke", g.upstroke)
                            put("is_chuck", g.isChuck)
                            put("velocity", g.velocity)
                            put("dur_ms", g.durMs)
                        })
                    }
                })
                put("bass", JSONArray().apply {
                    song.stems.bass.forEach { b ->
                        put(JSONObject().apply {
                            put("ms", b.ms)
                            put("midi", b.midi)
                            put("velocity", b.velocity)
                            put("dur_ms", b.durMs)
                        })
                    }
                })
                put("drums", JSONArray().apply {
                    song.stems.drums.forEach { d ->
                        put(JSONObject().apply {
                            put("ms", d.ms)
                            put("type", d.type)
                            put("velocity", d.velocity)
                        })
                    }
                })
            }
            val obj = JSONObject().apply {
                put("id", song.id)
                put("title", song.title)
                put("artist", song.artist)
                put("category", song.category)
                put("license", song.license)
                put("instrument", song.instrument)
                put("tuning_id", song.tuningId)
                put("arranged_key", song.arrangedKey)
                put("capo", song.capo)
                put("bpm", song.bpm)
                put("time_signature", song.timeSignature)
                put("beats_per_bar", song.beatsPerBar)
                put("difficulty_label", song.difficultyLabel)
                put("has_barre", song.hasBarre)
                put("chords", JSONArray(song.chords))
                put("simplified_chords", JSONArray(song.simplifiedChords))
                put("tags", JSONArray(song.tags))
                put("summary", song.summary)
                put("chordpro", song.chordPro)
                put("total_ms", song.totalMs)
                put("tab_measures", measuresJson)
                put("stems", stemsJson)
                put("source_type", song.sourceType)
                put("review_state", song.reviewState)
                put("is_private_import", true)
                put("arrangement_source", song.arrangementSource)
                put("arrangement_status", song.arrangementStatus)
                put("confidence_status", song.confidenceStatus)
                put("warnings", JSONArray(song.warnings))
                put("source_sha256", song.sourceSha256)
                put("parser_version", song.parserVersion)
            }
            val nextArr = JSONArray().apply {
                put(obj)
                for (i in 0 until arr.length()) {
                    val prev = arr.getJSONObject(i)
                    if (prev.optString("id") != song.id) put(prev)
                }
            }
            val tmpFile = File(context.filesDir, "$USER_IMPORTED_FILE.tmp")
            tmpFile.writeText(nextArr.toString(), Charsets.UTF_8)
            if (!tmpFile.renameTo(file)) {
                file.writeText(nextArr.toString(), Charsets.UTF_8)
                tmpFile.delete()
            }
        } catch (_: Throwable) {
        }
        return song
    }

    fun deleteUserImportedSong(context: Context, songId: String): Boolean {
        val file = File(context.filesDir, USER_IMPORTED_FILE)
        if (!file.exists()) return false
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val nextArr = JSONArray()
            var removed = false
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("id") == songId) {
                    removed = true
                } else {
                    nextArr.put(obj)
                }
            }
            if (removed) {
                file.writeText(nextArr.toString(), Charsets.UTF_8)
            }
            removed
        } catch (_: Throwable) {
            false
        }
    }

    private fun loadUserImportedSongs(context: Context): List<SongItem> {
        val file = File(context.filesDir, USER_IMPORTED_FILE)
        if (!file.exists()) return emptyList()
        return try {
            val wrapper = JSONObject().apply {
                put("songs", JSONArray(file.readText(Charsets.UTF_8)))
            }
            parseCatalogJson(wrapper.toString()).songs
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /** Offline build: remote catalog sync & incremental OTA pack endpoints disabled. */

    fun buildChromaLookup(chords: List<ChordVoicing>): Map<String, DoubleArray> {
        val map = mutableMapOf<String, DoubleArray>()
        for (c in chords) {
            if (!map.containsKey(c.symbol) && c.chroma.size == 12) {
                map[c.symbol] = c.chroma
            }
        }
        return map
    }

    @VisibleForTesting
    fun parseCatalogJson(jsonStr: String): CatalogBundle {
        val root = JSONObject(jsonStr)
        val tuningsArr = root.optJSONArray("tunings") ?: JSONArray()
        val chordsArr = root.optJSONArray("chords") ?: JSONArray()
        val songsArr = root.optJSONArray("songs") ?: JSONArray()

        val tunings = (0 until tuningsArr.length()).map { i ->
            val o = tuningsArr.getJSONObject(i)
            val sArr = o.optJSONArray("strings") ?: JSONArray()
            val strings = (0 until sArr.length()).map { k ->
                val so = sArr.getJSONObject(k)
                TuningStringItem(
                    stringNum = so.optInt("string", 6 - k),
                    note = so.optString("note", "E2"),
                    pitchClass = so.optString("pitch_class", "E"),
                    midi = so.optInt("midi", 40),
                    hz = so.optDouble("hz", 82.41)
                )
            }
            TuningPreset(
                id = o.optString("id"),
                instrument = o.optString("instrument", "guitar"),
                instrumentName = o.optString("instrument_name", "吉他"),
                name = o.optString("name", "标准调弦"),
                description = o.optString("description", ""),
                strings = strings
            )
        }

        val chords = (0 until chordsArr.length()).map { i ->
            val o = chordsArr.getJSONObject(i)
            val fretsArr = o.optJSONArray("frets") ?: JSONArray()
            val fingersArr = o.optJSONArray("fingers") ?: JSONArray()
            val midisArr = o.optJSONArray("midi_notes") ?: JSONArray()
            val chromaArr = o.optJSONArray("chroma") ?: JSONArray()
            ChordVoicing(
                id = o.optString("id"),
                instrument = o.optString("instrument", "guitar"),
                symbol = o.optString("symbol", "C"),
                nameZh = o.optString("name_zh", ""),
                frets = (0 until fretsArr.length()).map { fretsArr.optInt(it, 0) },
                fingers = (0 until fingersArr.length()).map { fingersArr.optInt(it, 0) },
                isBarre = o.optBoolean("is_barre", false),
                simplifiedTo = if (o.isNull("simplified_to")) null else o.optString("simplified_to"),
                midiNotes = (0 until midisArr.length()).map { midisArr.optInt(it, 60) },
                chroma = DoubleArray(12) { idx -> chromaArr.optDouble(idx, 0.0) },
                description = o.optString("description", "")
            )
        }

        val songs = (0 until songsArr.length()).mapNotNull { i ->
            val o = songsArr.getJSONObject(i)
            val songId = o.optString("id")
            if (songId in QUARANTINED_SONG_IDS) return@mapNotNull null
            val chList = jsonStringList(o.optJSONArray("chords"))
            val simpList = jsonStringList(o.optJSONArray("simplified_chords")).ifEmpty { chList }
            val tagList = jsonStringList(o.optJSONArray("tags"))

            val tmArr = o.optJSONArray("tab_measures") ?: JSONArray()
            val measures = (0 until tmArr.length()).map { mIdx ->
                val mo = tmArr.getJSONObject(mIdx)
                val evArr = mo.optJSONArray("events") ?: JSONArray()
                val events = (0 until evArr.length()).map { eIdx ->
                    val eo = evArr.getJSONObject(eIdx)
                    val nArr = eo.optJSONArray("notes") ?: JSONArray()
                    val notes = (0 until nArr.length()).map { nIdx ->
                        val no = nArr.getJSONObject(nIdx)
                        TabNote(
                            stringNum = no.optInt("string", 1),
                            fret = no.optInt("fret", 0),
                            tech = no.optString("tech", "")
                        )
                    }
                    TabEvent(
                        bar = eo.optInt("bar", mIdx + 1),
                        beat = eo.optDouble("beat", 1.0),
                        dur = eo.optDouble("dur", 1.0),
                        notes = notes,
                        chord = if (eo.isNull("chord")) null else eo.optString("chord").takeIf { it.isNotEmpty() },
                        stroke = eo.optString("stroke", ""),
                        lyric = eo.optString("lyric", "")
                    )
                }
                TabMeasure(events)
            }

            val stemsObj = o.optJSONObject("stems") ?: JSONObject()
            val leadArr = stemsObj.optJSONArray("lead") ?: JSONArray()
            val guitarArr = stemsObj.optJSONArray("guitar") ?: JSONArray()
            val bassArr = stemsObj.optJSONArray("bass") ?: JSONArray()
            val drumsArr = stemsObj.optJSONArray("drums") ?: JSONArray()

            val stems = SongStems(
                lead = (0 until leadArr.length()).map { k ->
                    val lo = leadArr.getJSONObject(k)
                    LeadStemEvent(
                        ms = lo.optLong("ms", 0L),
                        midis = jsonIntList(lo.optJSONArray("midis")),
                        velocity = lo.optDouble("velocity", 0.92).coerceIn(0.2, 1.0),
                        durMs = lo.optLong("dur_ms", 0L)
                    )
                },
                guitar = (0 until guitarArr.length()).map { k ->
                    val go = guitarArr.getJSONObject(k)
                    GuitarStemEvent(
                        ms = go.optLong("ms", 0L),
                        midis = jsonIntList(go.optJSONArray("midis")),
                        chord = go.optString("chord", ""),
                        upstroke = go.optBoolean("upstroke", false),
                        isChuck = go.optBoolean("is_chuck", false),
                        velocity = go.optDouble("velocity", 0.92).coerceIn(0.2, 1.0),
                        durMs = go.optLong("dur_ms", 0L)
                    )
                },
                bass = (0 until bassArr.length()).map { k ->
                    val bo = bassArr.getJSONObject(k)
                    BassStemEvent(
                        ms = bo.optLong("ms", 0L),
                        midi = bo.optInt("midi", 40),
                        velocity = bo.optDouble("velocity", 0.92).coerceIn(0.2, 1.0),
                        durMs = bo.optLong("dur_ms", 0L)
                    )
                },
                drums = (0 until drumsArr.length()).map { k ->
                    val dro = drumsArr.getJSONObject(k)
                    DrumStemEvent(
                        ms = dro.optLong("ms", 0L),
                        type = dro.optString("type", "hihat"),
                        velocity = dro.optDouble("velocity", 0.90).coerceIn(0.2, 1.0)
                    )
                }
            )

            val hasNotes = measures.any { m -> m.events.any { it.notes.isNotEmpty() } }
            val provenanceObj = o.optJSONObject("provenance")
            val parsedWarnings = jsonStringList(o.optJSONArray("warnings"))
            val parsedSourceType = o.optString("source_type", "builtin_pd")
            val parsedSourceReference = o.optString("source_reference", "").trim()
            val hasValidProvenance = parsedSourceType in setOf("builtin_pd", "original_drill") &&
                parsedSourceReference.isNotBlank() &&
                !parsedSourceReference.equals("Public Domain Archive / Traditional Score", ignoreCase = true)
            val parsedArrangementSource = o.optString(
                "arrangement_source",
                if (hasNotes) "source_tab" else "none"
            )
            val parsedArrangementStatus = o.optString(
                "arrangement_status",
                if (hasNotes) "SOURCE_TAB_PRESENT" else "NO_SOURCE_TAB"
            )
            val rawConfidence = o.optString(
                "confidence_status",
                provenanceObj?.optString("confidence_status", "") ?: ""
            )
            val reviewRequired = o.optBoolean("review_required", false)
            val parsedConfidence = if (rawConfidence.isNotBlank()) {
                rawConfidence
            } else {
                "NEEDS_REVIEW"
            }
            val rawReviewState = if (o.has("review_state") && !o.isNull("review_state")) {
                o.optString("review_state", "")
            } else {
                ""
            }
            val parsedReviewState = when {
                reviewRequired || parsedConfidence.equals("NEEDS_REVIEW", ignoreCase = true) -> "NEEDS_REVIEW"
                rawReviewState.equals("VERIFIED", ignoreCase = true) && hasNotes && parsedWarnings.isEmpty() && hasValidProvenance -> "VERIFIED"
                rawReviewState.isNotBlank() && !rawReviewState.equals("VERIFIED", ignoreCase = true) -> rawReviewState
                else -> "NEEDS_REVIEW"
            }
            val parsedSha256 = o.optString(
                "source_sha256",
                provenanceObj?.optString("source_sha256", "") ?: ""
            )
            val parsedParserVersion = o.optString(
                "parser_version",
                provenanceObj?.optString("parser_version", "") ?: ""
            )

            SongItem(
                id = o.optString("id"),
                title = o.optString("title", "未命名"),
                artist = o.optString("artist", ""),
                category = o.optString("category", "精选"),
                license = o.optString("license", "Public Domain"),
                instrument = o.optString("instrument", "guitar"),
                tuningId = o.optString("tuning_id", "guitar_standard"),
                arrangedKey = o.optString("arranged_key", ""),
                capo = o.optInt("capo", 0),
                bpm = o.optInt("bpm", 80),
                timeSignature = o.optString("time_signature", "4/4"),
                beatsPerBar = o.optInt("beats_per_bar", 4),
                difficultyLabel = o.optString("difficulty_label", "入门"),
                hasBarre = o.optBoolean("has_barre", false),
                chords = chList,
                simplifiedChords = simpList,
                tags = tagList,
                summary = o.optString("summary", ""),
                chordPro = o.optString("chordpro", ""),
                totalMs = o.optLong("total_ms", if (hasNotes) 8000L else 0L),
                tabMeasures = measures,
                stems = stems,
                qualityTier = o.optString("quality_tier", "L2"),
                preferNylon = o.optBoolean("prefer_nylon", false),
                sourceReference = parsedSourceReference,
                loudnessTrimDb = o.optDouble("loudness_trim_db", 0.0).toFloat().coerceIn(-6f, 6f),
                sourceType = parsedSourceType,
                reviewState = parsedReviewState,
                isPrivateImport = o.optBoolean("is_private_import", false) ||
                    parsedReviewState == "PRIVATE_DRAFT" ||
                    parsedReviewState == "NEEDS_REVIEW",
                arrangementSource = parsedArrangementSource,
                arrangementStatus = parsedArrangementStatus,
                confidenceStatus = parsedConfidence,
                warnings = parsedWarnings,
                sourceSha256 = parsedSha256,
                parserVersion = parsedParserVersion
            )
        }

        cachedChordChromaMap = chords.associate { it.symbol to it.chroma }
        return CatalogBundle(tunings, chords, songs)
    }

    private fun jsonStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotEmpty() } }
    }

    private fun jsonIntList(arr: JSONArray?): List<Int> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { arr.optInt(it, 60) }
    }
}

object CatalogLocalization {
    private val tuningNamesEn = mapOf(
        "guitar_standard" to "Standard (E-A-D-G-B-E)",
        "guitar_drop_d" to "Drop D",
        "guitar_half_down" to "Eb Standard (Half-Step Down)",
        "guitar_open_g" to "Open G",
        "guitar_dadgad" to "DADGAD Celtic Fingerstyle",
        "ukulele_standard" to "Ukulele Standard (High-G)",
        "ukulele_low_g" to "Ukulele Low-G",
        "bass_standard_4" to "4-String Bass (E-A-D-G)",
        "guitar_open_d" to "Open D (D-A-D-F#-A-D)",
        "guitar_open_e" to "Open E (E-B-E-G#-B-E)",
        "guitar_double_drop_d" to "Double Drop D (D-A-D-G-B-D)",
        "guitar_drop_c" to "Drop C (C-G-C-F-A-D)",
        "guitar_nashville" to "Nashville High-Strung",
        "bass_drop_d_4" to "4-String Bass Drop D (D-A-D-G)"
    )

    private val categoryEn = mapOf(
        "古典指弹" to "Classical & Fingerstyle",
        "和弦转换练习" to "Chord Transition Drills",
        "尤克里里专区" to "Ukulele",
        "贝斯律动专区" to "Bass Groove Drills",
        "欧美经典" to "Western Classics",
        "经典金曲" to "Timeless Classics"
    )

    private val difficultyEn = mapOf(
        "L3 · 原版指弹" to "L3 · Original Fingerstyle",
        "L3 · 古典精修" to "L3 · Classical Mastery",
        "L3 · 新手精修" to "L3 · Beginner Polish",
        "L3 · 民谣乐队" to "L3 · Folk Ensemble",
        "L3 · 鲁特精修" to "L3 · Lute Arrangement",
        "原版指弹" to "Original Fingerstyle",
        "新手必练" to "Beginner Essential",
        "进阶热歌" to "Intermediate"
    )

    private val songTitlesEn = mapOf(
        "pd_songbie" to "Farewell (Songbie)",
        "pd_molihua" to "Jasmine Flower (Mo Li Hua)",
        "pd_honghegu" to "Red River Valley",
        "pd_house_rising_sun" to "House of the Rising Sun",
        "pd_bella_ciao" to "Bella Ciao (Italian Folk)",
        "pd_korobeiniki_tetris" to "Korobeiniki (Russian Folk)",
        "pd_canon_full" to "Canon in D (Pachelbel)",
        "pd_romance_amor" to "Romance de Amor",
        "pd_greensleeves" to "Greensleeves",
        "pd_scarborough_fair" to "Scarborough Fair",
        "pd_ode_to_joy" to "Ode to Joy",
        "pd_fur_elise" to "Für Elise (Guitar Arrangement)",
        "pd_bourree_em" to "Bourrée in E Minor (Bach)",
        "pd_tarrega_adelita" to "Adelita (Tárrega Mazurka)",
        "pd_amazing_grace" to "Amazing Grace",
        "pd_auld_lang_syne_dropd" to "Auld Lang Syne (Drop D Fingerstyle)",
        "uku_twinkle" to "Twinkle Twinkle Little Star (Ukulele)",
        "pd_exp_horse_no_name_groove" to "Em–D6 Two-Finger Groove Drill",
        "pd_exp_ten_little_indians" to "Ten Little Indians (2-Chord Drill)",
        "pd_exp_frere_jacques" to "Frère Jacques",
        "pd_exp_skip_to_my_lou" to "Skip to My Lou",
        "pd_exp_three_chord_campfire" to "C–G–Am–Fmaj7 Campfire Loop",
        "pd_exp_g_canon_campfire" to "G–D–Em–C Pop Progression",
        "pd_exp_d_a_g_country_road" to "G–C–D Country Strum Drill",
        "pd_exp_kumbaya" to "Kumbaya (Campfire Folk)",
        "pd_exp_mary_lamb_finger" to "Mary Had a Little Lamb (Melody + Chords)",
        "pd_exp_yankee_doodle_gtr" to "Yankee Doodle (Arpeggio)",
        "pd_exp_o_susanna" to "Oh! Susanna",
        "pd_exp_camptown_races" to "Camptown Races",
        "pd_exp_a_d_e_rock_starter" to "A–D–E Open Rock Triad Drill",
        "pd_exp_em_am_b7_minor_walk" to "Em–Am–B7 Minor Progression",
        "pd_exp_am_dm_e7_flamenco" to "Am–Dm–E7 Minor Arpeggio",
        "pd_exp_d_a_bm7_g_modern" to "D–A–Bm7–G Modern Progression",
        "pd_exp_12bar_blues_a" to "12-Bar Blues in A",
        "pd_exp_12bar_blues_e" to "12-Bar Acoustic Blues in E",
        "pd_exp_red_river_waltz" to "3/4 Waltz Arpeggio",
        "pd_exp_my_bonnie_34" to "My Bonnie Lies Over the Ocean",
        "pd_exp_danny_boy_ballad" to "Londonderry Air (Danny Boy)",
        "pd_exp_shenandoah" to "Shenandoah",
        "pd_exp_whiskey_jar_folk" to "Whiskey in the Jar (Folk Rhythm)",
        "pd_exp_drunken_sailor_68" to "Drunken Sailor (6/8 Rhythm)",
        "pd_exp_londonderry_68" to "6/8 Harbor Breeze Arpeggio",
        "pd_exp_jasmine_dropd" to "Tea-Picking Song (Drop D Pentatonic)",
        "pd_exp_country_walk_slash" to "Slash-Bass Walk (C–G/B–Am–Am/G)",
        "pd_exp_fengyang_drum" to "Fengyang Flower Drum (Major Groove)",
        "pd_exp_bach_minuet_g" to "Minuet in G, BWV Anh. 114 (Bach)",
        "pd_exp_carulli_andante" to "Andante in C (Carulli)",
        "pd_exp_sor_study_op60" to "Study Op. 60 No. 1 (Fernando Sor)",
        "pd_exp_giuliani_arpeggio" to "Right-Hand Arpeggio Op. 1 (Giuliani)",
        "pd_exp_tarrega_lagrima" to "Lágrima (Tárrega Prelude)",
        "pd_exp_spanish_folia" to "La Folia Theme",
        "pd_exp_paganini_romance_e" to "Romance Theme (Paganini)",
        "pd_exp_brahms_lullaby_nylon" to "Brahms' Lullaby (Nylon Guitar)",
        "pd_exp_uku_row_boat" to "Row, Row, Row Your Boat (Ukulele)",
        "pd_exp_uku_ode_to_joy" to "Ode to Joy (Ukulele)",
        "pd_exp_uku_jingle_bells" to "Jingle Bells (Ukulele)",
        "pd_exp_uku_oh_susanna" to "Oh! Susanna (Ukulele)",
        "pd_exp_uku_aloha_oe" to "Aloha ʻOe (Ukulele)",
        "orig_bass_root_eighth_groove" to "Bass Root Eighth-Note Groove",
        "orig_bass_root_fifth_alternation" to "Bass Root-Fifth Alternating Line",
        "orig_bass_12bar_walking_a" to "12-Bar Walking Bass in A",
        "orig_bass_pop_octave_pocket" to "Pop Octave Syncopation Bass Drill",
        "orig_gtr_seventh_turnaround_g" to "Dominant 7th Turnaround (G-E7-Am-D7)",
        "orig_gtr_bossa_maj7_arpeggio" to "Smooth Seventh-Chord Arpeggio Drill"
    )

    fun tuningName(preset: TuningPreset, preferEnglish: Boolean): String {
        if (!preferEnglish) return preset.name.replace("调弦", "").trim()
        if (preset.id.startsWith("custom_")) {
            return com.guitatuna.app.core.CustomTuningStore.englishDisplayName(preset)
        }
        return tuningNamesEn[preset.id] ?: preset.name
    }

    fun songTitle(song: SongItem, preferEnglish: Boolean): String {
        if (!preferEnglish) return song.title
        return songTitlesEn[song.id] ?: song.title
    }

    fun songCategory(song: SongItem, preferEnglish: Boolean): String {
        if (!preferEnglish) return song.category
        return categoryEn[song.category] ?: song.category
    }

    fun songDifficulty(song: SongItem, preferEnglish: Boolean): String {
        if (!preferEnglish) return song.difficultyLabel
        return difficultyEn[song.difficultyLabel] ?: song.difficultyLabel
    }

    fun songArtist(song: SongItem, preferEnglish: Boolean): String {
        if (!preferEnglish || song.artist.isBlank()) return song.artist
        val a = song.artist
        if (a.none { it in '\u4e00'..'\u9fff' }) return a
        return when {
            "Pachelbel" in a || "帕赫贝尔" in a -> "Johann Pachelbel (Public Domain)"
            "Ordway" in a -> "J.P. Ordway / Li Shutong (1915)"
            "Tárrega" in a || "Tarrega" in a || "塔雷加" in a -> "Francisco Tárrega (Public Domain)"
            "Bach" in a || "巴赫" in a -> "J.S. Bach (Public Domain)"
            "贝多芬" in a || "Beethoven" in a -> "Ludwig van Beethoven (Public Domain)"
            "西班牙" in a -> "Traditional Spanish Classical (Public Domain)"
            "英格兰" in a -> "Traditional English Folk (Public Domain)"
            "苏格兰" in a -> "Traditional Scottish Folk (Public Domain)"
            "爱尔兰" in a -> "Traditional Irish Folk (Public Domain)"
            "俄罗斯" in a -> "Traditional Russian Folk (Public Domain)"
            "意大利" in a -> "Traditional Italian Folk (Public Domain)"
            "法国" in a -> "Traditional French Folk (Public Domain)"
            "江南" in a || "浙江" in a || "安徽" in a -> "Traditional Chinese Folk (Public Domain)"
            "美国" in a || "北美" in a -> "Traditional North American Folk (Public Domain)"
            "灵歌" in a -> "Traditional Spiritual (Public Domain)"
            "航海" in a -> "Traditional Sea Shanty (Public Domain)"
            "儿歌" in a || "童谣" in a -> "Traditional Children's Song (Public Domain)"
            "Lili'uokalani" in a -> "Queen Liliʻuokalani (1878, Public Domain)"
            "袋鼠教研原创" in a -> "Daishu Studio Original"
            else -> a
                .replace("(公版)", "(Public Domain)")
                .replace("公版)", "Public Domain)")
                .replace("公版", "Public Domain")
                .trim()
                .let { if (it.any { ch -> ch in '\u4e00'..'\u9fff' }) "Traditional / Public Domain" else it }
        }
    }

    fun chordName(chord: ChordVoicing, preferEnglish: Boolean): String {
        if (!preferEnglish) return chord.nameZh
        val base = chord.symbol
        if (chord.instrument == "bass") {
            return "$base (Bass Root-Fifth)"
        }
        return when {
            "大横按" in chord.nameZh -> "$base (Barre)"
            "二品横按" in chord.nameZh -> "$base (2nd Fret Barre)"
            "免横按" in chord.nameZh -> "$base (Easy Open)"
            chord.isBarre -> "$base (Barre)"
            base.endsWith("maj7") -> "${base.removeSuffix("maj7")} Major 7"
            base.endsWith("m7") -> "${base.removeSuffix("m7")} Minor 7"
            base.endsWith("7") -> "${base.removeSuffix("7")} Dom 7"
            base.endsWith("m") -> "${base.removeSuffix("m")} Minor"
            "add9" in base || "sus" in base || "/" in base -> base
            else -> "$base Major"
        }
    }
}
