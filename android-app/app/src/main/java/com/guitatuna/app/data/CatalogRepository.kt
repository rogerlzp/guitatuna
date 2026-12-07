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
    val isPrivateImport: Boolean = false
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

    fun importPastedWebTab(context: Context, rawText: String, title: String, artist: String): SongItem {
        val chordsOut = ArrayList<String>()
        val capoBpm = IntArray(2)
        val chordPro = com.guitatuna.app.core.ScoreTheoryEngine.convertWebTextTabToChordPro(
            rawText, title, artist, chordsOut, capoBpm
        )
        val capo = capoBpm[0]
        val bpm = capoBpm[1].coerceIn(40, 220)
        val key = chordsOut.firstOrNull()?.replace(Regex("(?:7|add9|maj7)"), "") ?: "C"
        val msPerBeat = 60000.0 / bpm
        val barChords = chordsOut.take(8).ifEmpty { listOf("C", "G", "Am", "Fmaj7") }

        val measures = barChords.mapIndexed { idx, ch ->
            TabMeasure(
                events = listOf(
                    TabEvent(idx + 1, 1.0, 2.0, listOf(TabNote(5, 3), TabNote(2, 1)), ch, stroke = "↓", lyric = ""),
                    TabEvent(idx + 1, 3.0, 2.0, listOf(TabNote(3, 0), TabNote(1, 0)), null, stroke = "↑", lyric = "")
                )
            )
        }
        val guitarStems = barChords.mapIndexed { idx, ch ->
            GuitarStemEvent((idx * 4 * msPerBeat).toLong(), listOf(48, 52, 55, 60, 64), ch)
        }
        val drumStems = (0 until barChords.size * 4).map { b ->
            val t = if (b % 4 == 0) "kick" else if (b % 4 == 2) "snare" else "hihat"
            DrumStemEvent((b * msPerBeat).toLong(), t)
        }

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
            hasBarre = chordsOut.any { it in listOf("F", "Bm", "B", "F#m") },
            chords = chordsOut,
            simplifiedChords = chordsOut.map { if (it == "F") "Fmaj7" else if (it == "Bm") "Bm7" else it },
            tags = listOf("我的导入", "双行网谱", "私有草稿"),
            summary = "手机本地一键解析入库 · ${key}调 · Capo ${capo}品（支持真琴跟弹与全屏虚拟弹奏）",
            chordPro = chordPro,
            totalMs = (barChords.size * 4 * msPerBeat).toLong(),
            tabMeasures = measures,
            stems = SongStems(emptyList(), guitarStems, emptyList(), drumStems),
            sourceType = "user_text_tab",
            reviewState = "PRIVATE_DRAFT",
            isPrivateImport = true
        )

        try {
            val file = File(context.filesDir, USER_IMPORTED_FILE)
            val arr = if (file.exists()) JSONArray(file.readText(Charsets.UTF_8)) else JSONArray()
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
                put("source_type", song.sourceType)
                put("review_state", song.reviewState)
                put("is_private_import", true)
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
    internal fun parseCatalogJson(jsonStr: String): CatalogBundle {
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
                        chord = go.optString("chord", "C"),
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

            SongItem(
                id = o.optString("id"),
                title = o.optString("title", "未命名"),
                artist = o.optString("artist", ""),
                category = o.optString("category", "精选"),
                license = o.optString("license", "Public Domain"),
                instrument = o.optString("instrument", "guitar"),
                tuningId = o.optString("tuning_id", "guitar_standard"),
                arrangedKey = o.optString("arranged_key", "C"),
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
                totalMs = o.optLong("total_ms", 8000L),
                tabMeasures = measures,
                stems = stems,
                qualityTier = o.optString("quality_tier", "L2"),
                preferNylon = o.optBoolean("prefer_nylon", false),
                sourceReference = o.optString("source_reference", ""),
                loudnessTrimDb = o.optDouble("loudness_trim_db", 0.0).toFloat().coerceIn(-6f, 6f),
                sourceType = o.optString("source_type", "builtin_pd"),
                reviewState = o.optString("review_state", "VERIFIED"),
                isPrivateImport = o.optBoolean("is_private_import", false) ||
                    o.optString("review_state", "VERIFIED") == "PRIVATE_DRAFT"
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
