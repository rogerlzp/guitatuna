package com.guitatuna.app.data

import android.content.Context
import androidx.annotation.VisibleForTesting
import com.guitatuna.app.core.PitchDspEngine
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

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

data class CatalogPackMeta(
    val packId: String,
    val title: String,
    val songCount: Int,
    val sizeBytes: Int,
    val sha256: String
)

data class CatalogBundle(
    val tunings: List<TuningPreset>,
    val chords: List<ChordVoicing>,
    val songs: List<SongItem>
)

object CatalogRepository {

    private const val SYNC_CACHE_FILE = "synced_catalog.json"
    private const val USER_IMPORTED_FILE = "user_imported_songs.json"

    @Volatile
    var cachedChordChromaMap: Map<String, DoubleArray> = emptyMap()

    fun loadCatalog(context: Context): CatalogBundle {
        val baseBundle = run {
            val cachedFile = File(context.filesDir, SYNC_CACHE_FILE)
            if (cachedFile.exists()) {
                try {
                    return@run parseCatalogJson(cachedFile.readText(Charsets.UTF_8))
                } catch (_: Throwable) {
                }
            }
            val raw = context.assets.open("catalog.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseCatalogJson(raw)
        }
        val imported = loadUserImportedSongs(context)
        return if (imported.isEmpty()) baseBundle else baseBundle.copy(songs = imported + baseBundle.songs)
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

        try {
            val file = File(context.filesDir, USER_IMPORTED_FILE)
            val arr = if (file.exists()) JSONArray(file.readText(Charsets.UTF_8)) else JSONArray()
            val measuresJson = JSONArray().apply {
                measures.forEach { m ->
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
                put("lead", JSONArray())
                put("guitar", JSONArray().apply {
                    stems.guitar.forEach { g ->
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
                    stems.bass.forEach { b ->
                        put(JSONObject().apply {
                            put("ms", b.ms)
                            put("midi", b.midi)
                            put("velocity", b.velocity)
                            put("dur_ms", b.durMs)
                        })
                    }
                })
                put("drums", JSONArray().apply {
                    stems.drums.forEach { d ->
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
            }
            val nextArr = JSONArray().apply {
                put(obj)
                for (i in 0 until arr.length()) put(arr.getJSONObject(i))
            }
            file.writeText(nextArr.toString(), Charsets.UTF_8)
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

    /**
     * 从本地或局域网运行的 Web 制谱工作台热同步最新曲库 (Android 模拟器默认用 10.0.2.2 映射宿主机 127.0.0.1)
     */
    fun syncFromStudioUrl(context: Context, baseUrl: String): Result<CatalogBundle> {
        return try {
            val cleanUrl = baseUrl.trim().trimEnd('/') + "/api/catalog"
            val conn = (URL(cleanUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4500
                readTimeout = 4500
            }
            val code = conn.responseCode
            if (code != 200) {
                return Result.failure(IllegalStateException("HTTP $code"))
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val parsed = parseCatalogJson(body)
            File(context.filesDir, SYNC_CACHE_FILE).writeText(body, Charsets.UTF_8)
            Result.success(parsed)
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    /**
     * 方向 B1 增量曲包 OTA：获取服务端分包元数据列表
     */
    fun fetchCatalogPackMeta(baseUrl: String): Result<List<CatalogPackMeta>> {
        return try {
            val cleanUrl = baseUrl.trim().trimEnd('/') + "/api/catalog/pack/meta"
            val conn = (URL(cleanUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4500
                readTimeout = 4500
            }
            val code = conn.responseCode
            if (code != 200) return Result.failure(IllegalStateException("HTTP $code"))
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(body)
            val arr = root.optJSONArray("packs") ?: JSONArray()
            val list = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                CatalogPackMeta(
                    packId = o.optString("pack_id"),
                    title = o.optString("title", "曲包"),
                    songCount = o.optInt("song_count", 0),
                    sizeBytes = o.optInt("size_bytes", 0),
                    sha256 = o.optString("sha256", "")
                )
            }
            Result.success(list)
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    /**
     * 增量下载单个曲包并合入本地缓存（按 song.id 去重保留现有其他分包）
     */
    fun syncCatalogPackFromStudio(context: Context, baseUrl: String, packId: String): Result<CatalogBundle> {
        return try {
            val cleanUrl = baseUrl.trim().trimEnd('/') + "/api/catalog/pack/$packId"
            val conn = (URL(cleanUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4500
                readTimeout = 4500
            }
            val code = conn.responseCode
            if (code != 200) return Result.failure(IllegalStateException("HTTP $code"))
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val packJson = JSONObject(body)
            val incomingSongsArr = packJson.optJSONArray("songs") ?: JSONArray()
            val currentBaseJson = run {
                val cached = File(context.filesDir, SYNC_CACHE_FILE)
                if (cached.exists()) cached.readText(Charsets.UTF_8)
                else context.assets.open("catalog.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
            val mergedRoot = JSONObject(currentBaseJson)
            val existingArr = mergedRoot.optJSONArray("songs") ?: JSONArray()
            val byId = LinkedHashMap<String, JSONObject>()
            for (i in 0 until existingArr.length()) {
                val o = existingArr.getJSONObject(i)
                byId[o.optString("id")] = o
            }
            for (i in 0 until incomingSongsArr.length()) {
                val o = incomingSongsArr.getJSONObject(i)
                byId[o.optString("id")] = o
            }
            val nextSongsArr = JSONArray()
            byId.values.forEach { nextSongsArr.put(it) }
            mergedRoot.put("songs", nextSongsArr)
            val mergedStr = mergedRoot.toString()
            val parsed = parseCatalogJson(mergedStr)
            File(context.filesDir, SYNC_CACHE_FILE).writeText(mergedStr, Charsets.UTF_8)
            Result.success(parsed)
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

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

        val songs = (0 until songsArr.length()).map { i ->
            val o = songsArr.getJSONObject(i)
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
            } else if (reviewRequired || parsedWarnings.isNotEmpty() || parsedArrangementStatus == "NO_SOURCE_TAB") {
                "NEEDS_REVIEW"
            } else if (parsedSourceType == "builtin_pd") {
                "VERIFIED"
            } else {
                "UNVERIFIED"
            }
            val rawReviewState = if (o.has("review_state") && !o.isNull("review_state")) {
                o.optString("review_state", "")
            } else {
                ""
            }
            val parsedReviewState = when {
                reviewRequired || parsedConfidence.equals("NEEDS_REVIEW", ignoreCase = true) -> "NEEDS_REVIEW"
                rawReviewState.isNotBlank() -> {
                    if (rawReviewState == "VERIFIED" && (parsedWarnings.isNotEmpty() || !hasNotes)) {
                        "NEEDS_REVIEW"
                    } else {
                        rawReviewState
                    }
                }
                parsedWarnings.isNotEmpty() || !hasNotes || parsedSourceType != "builtin_pd" -> "NEEDS_REVIEW"
                else -> "VERIFIED"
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
                sourceReference = o.optString("source_reference", ""),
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
