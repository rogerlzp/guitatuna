package com.guitatuna.app.data

import android.content.Context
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

data class TabNote(val stringNum: Int, val fret: Int)

data class TabEvent(
    val bar: Int,
    val beat: Double,
    val dur: Double,
    val notes: List<TabNote>,
    val chord: String?,
    val lyric: String
)

data class TabMeasure(val events: List<TabEvent>)

data class LeadStemEvent(val ms: Long, val midis: List<Int>)
data class GuitarStemEvent(val ms: Long, val midis: List<Int>, val chord: String)
data class BassStemEvent(val ms: Long, val midi: Int)
data class DrumStemEvent(val ms: Long, val type: String)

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
    val stems: SongStems
)

data class CatalogBundle(
    val tunings: List<TuningPreset>,
    val chords: List<ChordVoicing>,
    val songs: List<SongItem>
)

object CatalogRepository {

    private const val SYNC_CACHE_FILE = "synced_catalog.json"

    fun loadCatalog(context: Context): CatalogBundle {
        val cachedFile = File(context.filesDir, SYNC_CACHE_FILE)
        if (cachedFile.exists()) {
            try {
                return parseCatalogJson(cachedFile.readText(Charsets.UTF_8))
            } catch (_: Throwable) {
            }
        }
        val raw = context.assets.open("catalog.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parseCatalogJson(raw)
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

    fun buildChromaLookup(chords: List<ChordVoicing>): Map<String, DoubleArray> {
        val map = mutableMapOf<String, DoubleArray>()
        for (c in chords) {
            if (!map.containsKey(c.symbol) && c.chroma.size == 12) {
                map[c.symbol] = c.chroma
            }
        }
        return map
    }

    private fun parseCatalogJson(jsonStr: String): CatalogBundle {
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
                        TabNote(no.optInt("string", 1), no.optInt("fret", 0))
                    }
                    TabEvent(
                        bar = eo.optInt("bar", mIdx + 1),
                        beat = eo.optDouble("beat", 1.0),
                        dur = eo.optDouble("dur", 1.0),
                        notes = notes,
                        chord = if (eo.isNull("chord")) null else eo.optString("chord").takeIf { it.isNotEmpty() },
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
                    LeadStemEvent(lo.optLong("ms", 0L), jsonIntList(lo.optJSONArray("midis")))
                },
                guitar = (0 until guitarArr.length()).map { k ->
                    val go = guitarArr.getJSONObject(k)
                    GuitarStemEvent(go.optLong("ms", 0L), jsonIntList(go.optJSONArray("midis")), go.optString("chord", "C"))
                },
                bass = (0 until bassArr.length()).map { k ->
                    val bo = bassArr.getJSONObject(k)
                    BassStemEvent(bo.optLong("ms", 0L), bo.optInt("midi", 40))
                },
                drums = (0 until drumsArr.length()).map { k ->
                    val dro = drumsArr.getJSONObject(k)
                    DrumStemEvent(dro.optLong("ms", 0L), dro.optString("type", "hihat"))
                }
            )

            SongItem(
                id = o.optString("id"),
                title = o.optString("title", "未命名"),
                artist = o.optString("artist", ""),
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
                stems = stems
            )
        }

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
