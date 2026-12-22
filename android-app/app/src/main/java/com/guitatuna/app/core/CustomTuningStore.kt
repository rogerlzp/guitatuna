package com.guitatuna.app.core

import android.content.Context
import com.guitatuna.app.data.TuningPreset
import com.guitatuna.app.data.TuningStringItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class CustomTuningValidation(
    val isValid: Boolean,
    val errors: List<String> = emptyList(),
    val warning: String? = null
)

object CustomTuningStore {

    private const val STORE_FILENAME = "custom_tunings_v1.json"

    private val STANDARD_REFERENCE_MIDI: Map<String, List<Int>> = mapOf(
        "guitar" to listOf(40, 45, 50, 55, 59, 64),
        "ukulele" to listOf(67, 60, 64, 69),
        "bass" to listOf(28, 33, 38, 43)
    )

    private val INSTRUMENT_NAME_ZH: Map<String, String> = mapOf(
        "guitar" to "民谣/电吉他",
        "ukulele" to "尤克里里",
        "bass" to "四弦贝斯"
    )

    private val CJK_REGEX = Regex("\\p{Script=Han}")

    fun serializePresetsToJson(presets: List<TuningPreset>): String {
        val arr = JSONArray()
        for (p in presets) {
            val stringsArr = JSONArray()
            for (s in p.strings) {
                stringsArr.put(
                    JSONObject().apply {
                        put("string_num", s.stringNum)
                        put("note", s.note)
                        put("pitch_class", s.pitchClass)
                        put("midi", s.midi)
                        put("hz", s.hz)
                    }
                )
            }
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("instrument", p.instrument)
                    put("instrument_name", p.instrumentName)
                    put("name", p.name)
                    put("description", p.description)
                    put("strings", stringsArr)
                }
            )
        }
        return JSONObject().apply { put("version", 1); put("presets", arr) }.toString()
    }

    fun parsePresetsFromJson(rawJson: String): List<TuningPreset> {
        if (rawJson.isBlank()) return emptyList()
        return try {
            val root = JSONObject(rawJson)
            val arr = root.optJSONArray("presets") ?: JSONArray(rawJson)
            val out = ArrayList<TuningPreset>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val stringsArr = obj.optJSONArray("strings") ?: JSONArray()
                val strings = ArrayList<TuningStringItem>(stringsArr.length())
                for (j in 0 until stringsArr.length()) {
                    val so = stringsArr.optJSONObject(j) ?: continue
                    strings.add(
                        TuningStringItem(
                            stringNum = so.optInt("string_num", 1),
                            note = so.optString("note", "E2"),
                            pitchClass = so.optString("pitch_class", "E"),
                            midi = so.optInt("midi", 40).coerceIn(24, 88),
                            hz = so.optDouble("hz", 82.41)
                        )
                    )
                }
                out.add(
                    TuningPreset(
                        id = obj.optString("id", "custom_$i"),
                        instrument = obj.optString("instrument", "guitar"),
                        instrumentName = obj.optString("instrument_name", ""),
                        name = obj.optString("name", ""),
                        description = obj.optString("description", ""),
                        strings = strings
                    )
                )
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun loadPresets(context: Context): List<TuningPreset> {
        val f = File(context.filesDir, STORE_FILENAME)
        if (!f.isFile) return emptyList()
        return parsePresetsFromJson(f.readText(Charsets.UTF_8))
    }

    fun savePresetsAtomically(targetFile: File, presets: List<TuningPreset>) {
        val tmp = File(targetFile.parentFile, "${targetFile.name}.tmp")
        tmp.writeText(serializePresetsToJson(presets), Charsets.UTF_8)
        if (!tmp.renameTo(targetFile)) {
            targetFile.writeText(serializePresetsToJson(presets), Charsets.UTF_8)
            tmp.delete()
        }
    }

    fun savePresets(context: Context, presets: List<TuningPreset>) {
        savePresetsAtomically(File(context.filesDir, STORE_FILENAME), presets)
    }

    fun upsertPreset(context: Context, preset: TuningPreset): List<TuningPreset> {
        val updated = (listOf(preset) + loadPresets(context).filterNot { it.id == preset.id })
        savePresets(context, updated)
        return updated
    }

    fun deletePreset(context: Context, presetId: String): List<TuningPreset> {
        val updated = loadPresets(context).filterNot { it.id == presetId }
        savePresets(context, updated)
        return updated
    }

    fun createCustomTuning(
        instrument: String,
        displayNameZh: String,
        displayNameEn: String,
        midiNotes: List<Int>
    ): TuningPreset {
        val stringCount = expectedStringCount(instrument) ?: midiNotes.size
        val count = minOf(stringCount, midiNotes.size)
        val strings = ArrayList<TuningStringItem>(count)
        for (i in 0 until count) {
            val stringNum = count - i
            val midi = midiNotes[i].coerceIn(24, 88)
            strings.add(midiToStringItem(stringNum, midi))
        }
        return TuningPreset(
            id = "custom_${UUID.randomUUID()}",
            instrument = instrument,
            instrumentName = INSTRUMENT_NAME_ZH[instrument] ?: instrument,
            name = displayNameZh.ifBlank { displayNameEn.ifBlank { "自定义调弦" } },
            description = displayNameEn,
            strings = strings
        )
    }

    fun validateCustomTuning(preset: TuningPreset): CustomTuningValidation {
        val errors = mutableListOf<String>()
        val expected = expectedStringCount(preset.instrument)
        if (expected == null) {
            errors.add("Unknown instrument: ${preset.instrument}")
        } else if (preset.strings.size != expected) {
            errors.add("Expected $expected strings for ${preset.instrument}, got ${preset.strings.size}")
        }
        for (s in preset.strings) {
            if (s.midi !in 24..88) {
                errors.add("MIDI ${s.midi} on string ${s.stringNum} out of range 24..88")
            }
        }
        val warning = buildTensionWarning(preset)
        return CustomTuningValidation(
            isValid = errors.isEmpty(),
            errors = errors,
            warning = warning
        )
    }

    fun englishDisplayName(preset: TuningPreset): String {
        val enFromDesc = preset.description.trim()
        if (enFromDesc.isNotEmpty() && !CJK_REGEX.containsMatchIn(enFromDesc)) {
            return enFromDesc
        }
        val notes = preset.strings.sortedByDescending { it.stringNum }.joinToString("-") { it.note }
        val instrumentLabel = when (preset.instrument) {
            "guitar" -> "Guitar"
            "ukulele" -> "Ukulele"
            "bass" -> "Bass"
            else -> preset.instrument.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
        return "Custom $instrumentLabel ($notes)"
    }

    private fun expectedStringCount(instrument: String): Int? = when (instrument) {
        "guitar" -> 6
        "ukulele", "bass" -> 4
        else -> null
    }

    private fun midiToStringItem(stringNum: Int, midi: Int): TuningStringItem {
        val note = VirtualGuitarEngine.midiToNoteName(midi)
        val pitchClass = note.dropLast(1)
        val hz = VirtualGuitarEngine.midiToHz(midi)
        return TuningStringItem(stringNum, note, pitchClass, midi, hz)
    }

    private fun buildTensionWarning(preset: TuningPreset): String? {
        val standard = STANDARD_REFERENCE_MIDI[preset.instrument] ?: return null
        val ordered = preset.strings.sortedByDescending { it.stringNum }
        if (ordered.size != standard.size) return null
        val hotStrings = mutableListOf<String>()
        for (i in ordered.indices) {
            val delta = ordered[i].midi - standard[i]
            if (delta > 5) {
                hotStrings.add("string ${ordered[i].stringNum} (+$delta semitones)")
            }
        }
        if (hotStrings.isEmpty()) return null
        return "High tension warning: ${hotStrings.joinToString(", ")} exceeds standard tuning by more than 5 semitones."
    }
}