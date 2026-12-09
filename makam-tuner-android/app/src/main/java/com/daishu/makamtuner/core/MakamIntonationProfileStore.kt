package com.daishu.makamtuner.core

import android.content.Context
import org.json.JSONObject

/**
 * JSON codec and SharedPreferences store for [MakamIntonationProfile].
 * Never auto-promotes unverified or corrupted profiles; always falls back to [MakamIntonationProfile.THEORY_GRID].
 */
object MakamIntonationProfileStore {

    private const val PREFS_NAME = "makam_intonation_prefs"
    private const val KEY_ACTIVE_PROFILE_JSON = "active_intonation_profile_json"

    fun toJson(profile: MakamIntonationProfile): String {
        val root = JSONObject()
        root.put("id", profile.id)
        root.put("mode", profile.mode.name)
        root.put("sourceLabel", profile.sourceLabel)
        root.put("expertValidated", profile.expertValidated)
        if (!profile.sourceId.isNullOrBlank()) root.put("sourceId", profile.sourceId)
        if (!profile.instrument.isNullOrBlank()) root.put("instrument", profile.instrument)
        if (!profile.tradition.isNullOrBlank()) root.put("tradition", profile.tradition)
        root.put("sampleCount", profile.sampleCount)
        root.put("recordingConsentGranted", profile.recordingConsentGranted)
        if (!profile.expertValidationReference.isNullOrBlank()) {
            root.put("expertValidationReference", profile.expertValidationReference)
        }

        val offsetsObj = JSONObject()
        for ((scaleId, byDegree) in profile.offsetsCentsByScaleDegree) {
            val degObj = JSONObject()
            for ((degIdx, cents) in byDegree) {
                degObj.put(degIdx.toString(), cents)
            }
            offsetsObj.put(scaleId, degObj)
        }
        root.put("offsetsCentsByScaleDegree", offsetsObj)
        return root.toString()
    }

    fun fromJson(raw: String): MakamIntonationProfile {
        require(raw.isNotBlank()) { "Intonation profile JSON is blank" }
        val root = JSONObject(raw)
        val id = root.getString("id")
        val mode = MakamIntonationMode.valueOf(root.getString("mode"))
        val sourceLabel = root.getString("sourceLabel")
        val expertValidated = root.optBoolean("expertValidated", false)
        val sourceId = root.optString("sourceId", "").ifBlank { null }
        val instrument = root.optString("instrument", "").ifBlank { null }
        val tradition = root.optString("tradition", "").ifBlank { null }
        val sampleCount = root.optInt("sampleCount", 0)
        val consent = root.optBoolean("recordingConsentGranted", false)
        val expertRef = root.optString("expertValidationReference", "").ifBlank { null }

        val offsetsMap = linkedMapOf<String, Map<Int, Double>>()
        val offsetsObj = root.optJSONObject("offsetsCentsByScaleDegree")
        if (offsetsObj != null) {
            val scaleKeys = offsetsObj.keys()
            while (scaleKeys.hasNext()) {
                val scaleId = scaleKeys.next()
                val degObj = offsetsObj.getJSONObject(scaleId)
                val degMap = linkedMapOf<Int, Double>()
                val degKeys = degObj.keys()
                while (degKeys.hasNext()) {
                    val k = degKeys.next()
                    val degIndex = k.toIntOrNull()
                        ?: throw IllegalArgumentException("Invalid scale degree key: $k")
                    require(degIndex > 0) { "Scale degree index must be positive: $degIndex" }
                    degMap[degIndex] = degObj.getDouble(k)
                }
                offsetsMap[scaleId] = degMap
            }
        }

        return MakamIntonationProfile(
            id = id,
            mode = mode,
            sourceLabel = sourceLabel,
            offsetsCentsByScaleDegree = offsetsMap,
            expertValidated = expertValidated,
            sourceId = sourceId,
            instrument = instrument,
            tradition = tradition,
            sampleCount = sampleCount,
            recordingConsentGranted = consent,
            expertValidationReference = expertRef
        )
    }

    fun loadActiveProfile(context: Context): MakamIntonationProfile {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ACTIVE_PROFILE_JSON, null) ?: return MakamIntonationProfile.THEORY_GRID
        return try {
            fromJson(raw)
        } catch (_: Throwable) {
            MakamIntonationProfile.THEORY_GRID
        }
    }

    fun saveActiveProfile(context: Context, profile: MakamIntonationProfile) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_ACTIVE_PROFILE_JSON, toJson(profile)).apply()
    }

    fun resetToTheoryGrid(context: Context): MakamIntonationProfile {
        saveActiveProfile(context, MakamIntonationProfile.THEORY_GRID)
        return MakamIntonationProfile.THEORY_GRID
    }
}
