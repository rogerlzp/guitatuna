package com.daishu.makamtuner

import com.daishu.makamtuner.core.MakamIntonationMode
import com.daishu.makamtuner.core.MakamIntonationProfile
import com.daishu.makamtuner.core.MakamIntonationProfileStore
import com.daishu.makamtuner.core.MakamOfflineDatasetEvaluator
import com.daishu.makamtuner.core.MakamTheoryCatalog
import com.daishu.makamtuner.core.MicrotonalSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

class MakamOfflineEvaluatorAndStoreUnitTest {

    private fun synthesizeRichPcm16Wav(freqHz: Double, durationSec: Double = 0.65, sampleRate: Int = 22050): ByteArray {
        val frameCount = (durationSec * sampleRate).toInt()
        val dataBytes = frameCount * 2
        val buf = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(36 + dataBytes)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16)
        buf.putShort(1)
        buf.putShort(1)
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * 2)
        buf.putShort(2)
        buf.putShort(16)
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataBytes)
        for (i in 0 until frameCount) {
            val t = i.toDouble() / sampleRate
            val env = if (i < 400) i / 400.0 else 1.0
            val sample = env * (
                0.70 * sin(2.0 * PI * freqHz * t) +
                    0.20 * sin(2.0 * PI * 2.0 * freqHz * t) +
                    0.08 * sin(2.0 * PI * 3.0 * freqHz * t)
                )
            val pcm = (sample.coerceIn(-1.0, 1.0) * 26000.0).roundToInt().toShort()
            buf.putShort(pcm)
        }
        return buf.array()
    }

    @Test
    fun offlineWavEvaluatorMeasuresTurkishRast53TetAcrossCohort() {
        val rast = MakamTheoryCatalog.MAKAM_SCALES.first { it.id == "rast" }
        val targets = rast.targetDegreesHz(kararMidi = 57, a4Hz = 440.0, system = MicrotonalSystem.TURKISH_53_TET)
        // Take the middle octave (7 degrees, indices 7..13 in -1..1 octave sweep, or match by label without arrows)
        val mainOctaveTargets = targets.filter { !it.label.contains("↓") && !it.label.contains("↑") }
        assertEquals(7, mainOctaveTargets.size)

        val wavMap = LinkedHashMap<String, ByteArray>()
        val csvRows = ArrayList<String>()
        csvRows.add("sample_id,wav_rel_path,split,performer_id,recording_session_id,instrument_id,tradition_id,tuning_preset_id,scale_id,degree_index,reference_mode,target_hz,window_start_ms,window_end_ms")

        mainOctaveTargets.forEachIndexed { idx, tgt ->
            val degIndex = idx + 1
            val relPath = "synth/rast_deg_${degIndex}.wav"
            wavMap[relPath] = synthesizeRichPcm16Wav(tgt.targetHz)
            val sessId = if (degIndex <= 4) "sess_hold_a" else "sess_hold_b"
            csvRows.add(
                "s_$degIndex,$relPath,holdout,perf_1,$sessId,baglama_short,istanbul_classical,baglama_kisa_duzen,rast,$degIndex,THEORY_GRID,${tgt.targetHz},0,650"
            )
        }
        // Add an isolated calibration row on a distinct session & performer
        csvRows.add(
            "cal_1,synth/rast_deg_1.wav,calibration,perf_0,sess_cal_0,baglama_short,istanbul_classical,baglama_kisa_duzen,rast,1,THEORY_GRID,${mainOctaveTargets.first().targetHz},0,650"
        )

        val entries = MakamOfflineDatasetEvaluator.parseManifestCsv(csvRows.joinToString("\n"))
        val reports = MakamOfflineDatasetEvaluator.evaluateCohortFromBytes(
            entries = entries,
            wavLoader = { path -> wavMap.getValue(path) },
            splitFilter = "holdout",
            minClarity = 0.50,
            toleranceCents = 5.0,
            requirePerformerIsolation = true
        )

        assertEquals(1, reports.size)
        val report = reports.values.first()
        assertEquals(7, report.sampleCount)
        assertEquals(0, report.rejectedSampleCount)
        assertEquals(2, report.recordingSessionCount)
        assertEquals(100.0, report.withinTolerancePercent, 0.01)
        assertTrue(report.meanAbsoluteErrorCents < 2.0)
        assertTrue(report.byScaleDegree.containsKey("rast#3"))
        assertTrue(report.byScaleDegree.containsKey("rast#7"))

        val md = MakamOfflineDatasetEvaluator.formatMarkdownReport(reports)
        assertTrue(md.contains("baglama_short"))
        assertTrue(md.contains("rast#3"))
        assertTrue(md.contains("Expert musician sign-off is tracked separately"))
    }

    @Test
    fun holdoutSplitRejectsSessionAndPerformerLeakage() {
        val sharedSessionCsv = """
            sample_id,wav_rel_path,split,performer_id,recording_session_id,instrument_id,tradition_id,tuning_preset_id,scale_id,degree_index,reference_mode,target_hz,window_start_ms,window_end_ms
            c1,a.wav,calibration,p1,sess_shared,baglama_short,central_anatolia,baglama_kisa_duzen,rast,1,THEORY_GRID,220.0,0,500
            h1,b.wav,holdout,p2,sess_shared,baglama_short,central_anatolia,baglama_kisa_duzen,rast,1,THEORY_GRID,220.0,0,500
        """.trimIndent()
        val entries1 = MakamOfflineDatasetEvaluator.parseManifestCsv(sharedSessionCsv)
        var sessionFailed = false
        try {
            MakamOfflineDatasetEvaluator.validateHoldoutSplit(entries1)
        } catch (_: IllegalArgumentException) {
            sessionFailed = true
        }
        assertTrue(sessionFailed)

        val sharedPerformerCsv = """
            sample_id,wav_rel_path,split,performer_id,recording_session_id,instrument_id,tradition_id,tuning_preset_id,scale_id,degree_index,reference_mode,target_hz,window_start_ms,window_end_ms
            c1,a.wav,calibration,p_shared,sess_1,baglama_short,central_anatolia,baglama_kisa_duzen,rast,1,THEORY_GRID,220.0,0,500
            h1,b.wav,holdout,p_shared,sess_2,baglama_short,central_anatolia,baglama_kisa_duzen,rast,1,THEORY_GRID,220.0,0,500
        """.trimIndent()
        val entries2 = MakamOfflineDatasetEvaluator.parseManifestCsv(sharedPerformerCsv)
        var performerFailed = false
        try {
            MakamOfflineDatasetEvaluator.validateHoldoutSplit(entries2, requirePerformerIsolation = true)
        } catch (_: IllegalArgumentException) {
            performerFailed = true
        }
        assertTrue(performerFailed)
    }

    @Test
    fun intonationProfileStoreRoundTripsAndRejectsForgedExpertValidation() {
        val theoryJson = MakamIntonationProfileStore.toJson(MakamIntonationProfile.THEORY_GRID)
        val decodedTheory = MakamIntonationProfileStore.fromJson(theoryJson)
        assertEquals(MakamIntonationMode.THEORY_GRID, decodedTheory.mode)
        assertFalse(decodedTheory.expertValidated)

        val performer = MakamIntonationProfile.performerCalibrated(
            id = "performer-anatolia-1",
            sourceLabel = "Anatolia Baglama Session 1",
            offsetsCentsByScaleDegree = mapOf("rast" to mapOf(3 to -6.5, 7 to -4.0)),
            sourceId = "sess_1",
            instrument = "baglama_short",
            tradition = "central_anatolia",
            sampleCount = 35,
            recordingConsentGranted = true,
            expertValidated = false
        )
        val perfDecoded = MakamIntonationProfileStore.fromJson(MakamIntonationProfileStore.toJson(performer))
        assertEquals(MakamIntonationMode.PERFORMER_CALIBRATED, perfDecoded.mode)
        assertEquals(-6.5, perfDecoded.offsetCents("rast", 3), 0.001)
        assertEquals("baglama_short", perfDecoded.instrument)
        assertFalse(perfDecoded.expertValidated)

        val custom = MakamIntonationProfile.custom(
            id = "custom-1",
            sourceLabel = "Personal Preset",
            offsetsCentsByScaleDegree = mapOf("hicaz" to mapOf(2 to 8.0))
        )
        val customDecoded = MakamIntonationProfileStore.fromJson(MakamIntonationProfileStore.toJson(custom))
        assertEquals(MakamIntonationMode.CUSTOM, customDecoded.mode)
        assertEquals(8.0, customDecoded.offsetCents("hicaz", 2), 0.001)

        // Forged expertValidated=true without expertValidationReference must be rejected
        val forgedJson = """
            {
              "id": "forged",
              "mode": "PERFORMER_CALIBRATED",
              "sourceLabel": "Forged",
              "expertValidated": true,
              "sourceId": "s1",
              "instrument": "baglama_short",
              "tradition": "central_anatolia",
              "sampleCount": 10,
              "recordingConsentGranted": true,
              "offsetsCentsByScaleDegree": {"rast": {"3": -5.0}}
            }
        """.trimIndent()
        var rejected = false
        try {
            MakamIntonationProfileStore.fromJson(forgedJson)
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue(rejected)
    }

    @Test
    fun exportTheoryAuditCsvCoversAllMakamDegreesAsPending() {
        val csv = MakamOfflineDatasetEvaluator.exportTheoryAuditCsv()
        val lines = csv.trim().lines()
        val expectedDegreeRows = MakamTheoryCatalog.MAKAM_SCALES.sumOf { it.degrees.size }
        assertEquals(1 + expectedDegreeRows, lines.size)
        assertTrue(lines.first().startsWith("scale_id,name_tr,name_en,degree_index,degree_name"))
        assertTrue(lines.drop(1).all { it.contains(",PENDING,") })

        val repoCsv = listOf(
            File("docs/评审记录/makam-validation-kit/makam-theory-53tet-24tet-expert-audit-sheet.csv"),
            File("../docs/评审记录/makam-validation-kit/makam-theory-53tet-24tet-expert-audit-sheet.csv")
        ).firstOrNull { it.exists() }
        if (repoCsv != null) {
            assertEquals(csv.trim(), repoCsv.readText(Charsets.UTF_8).replace("\r\n", "\n").trim())
        }
    }
}
