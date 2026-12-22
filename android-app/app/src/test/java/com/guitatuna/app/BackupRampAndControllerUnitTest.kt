package com.guitatuna.app

import com.guitatuna.app.core.AutoTempoState
import com.guitatuna.app.core.DaishuOfflineBackupManager
import com.guitatuna.app.core.PracticeMicRecorder
import com.guitatuna.app.core.RecordedJudgeMarker
import com.guitatuna.app.core.SongPracticeController
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.data.SongStems
import com.guitatuna.app.data.TabEvent
import com.guitatuna.app.data.TabMeasure
import com.guitatuna.app.data.TabNote
import com.guitatuna.app.learner.LearnerProfile
import com.guitatuna.app.learner.LearnerSerializer
import com.guitatuna.app.learner.LearnerState
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.PI
import kotlin.math.sin

class BackupRampAndControllerUnitTest {

    @Test
    fun backupExportRestoreRoundTripsAllArtifactsAndSanitizesPrivateFlag() {
        val src = Files.createTempDirectory("daishu_bak_src").toFile()
        val dst = Files.createTempDirectory("daishu_bak_dst").toFile()
        try {
            File(src, "daishu_learner_state.json").writeText(
                LearnerSerializer.toJson(LearnerState(profile = LearnerProfile(learnerId = "ds_test"))),
                Charsets.UTF_8
            )
            File(src, "custom_tunings_v1.json").writeText("""[{"id":"custom_open_f","name":"Open F"}]""", Charsets.UTF_8)
            // Deliberately store is_private_import=false to prove sanitizer forces true on restore
            File(src, "user_imported_songs.json").writeText(
                """[{"id":"user_1","title":"My Tab","is_private_import":false}]""",
                Charsets.UTF_8
            )
            File(src, "virtual_guitar_takes.json").writeText("""[{"id":"vg_1","name":"Riff"}]""", Charsets.UTF_8)
            val micDir = File(src, "recordings/practice_mic").apply { mkdirs() }
            File(micDir, "take_1.json").writeText("""{"take_id":"take_1"}""", Charsets.UTF_8)
            val wav = File(micDir, "take_1.wav")
            val header = PracticeMicRecorder.writeWavHeader(200)
            wav.writeBytes(header + ByteArray(200) { 1 })

            val (archive, exportSummary) = DaishuOfflineBackupManager.exportToBytes(src, "4.3.0-rc1")
            assertEquals(1, exportSummary.importedSongCount)
            assertEquals(1, exportSummary.customTuningCount)
            assertEquals(1, exportSummary.virtualTakeCount)
            assertEquals(1, exportSummary.micTakeCount)

            val restoredSummary = DaishuOfflineBackupManager.restoreFromBytes(archive, dst)
            assertEquals(exportSummary.entryCount, restoredSummary.entryCount)
            assertTrue(File(dst, "daishu_learner_state.json").isFile)
            assertTrue(File(dst, "custom_tunings_v1.json").isFile)
            assertTrue(File(dst, "virtual_guitar_takes.json").isFile)
            assertTrue(File(dst, "recordings/practice_mic/take_1.wav").isFile)

            val restoredSongs = JSONArray(File(dst, "user_imported_songs.json").readText(Charsets.UTF_8))
            assertTrue(
                "Restored imported song must force is_private_import=true",
                restoredSongs.getJSONObject(0).getBoolean("is_private_import")
            )
        } finally {
            src.deleteRecursively()
            dst.deleteRecursively()
        }
    }

    @Test
    fun backupRejectsTamperedChecksumAndZipSlipWithZeroPartialWrites() {
        val dst = Files.createTempDirectory("daishu_bak_bad").toFile()
        try {
            // 1) Tampered SHA-256
            val fakeContent = """[{"id":"t1"}]""".toByteArray(Charsets.UTF_8)
            val manifest = JSONObject().apply {
                put("magic", DaishuOfflineBackupManager.MAGIC)
                put("format_version", DaishuOfflineBackupManager.FORMAT_VERSION)
                put("entries", JSONArray().put(
                    JSONObject().apply {
                        put("path", "custom_tunings_v1.json")
                        put("sha256", "0".repeat(64))
                        put("size", fakeContent.size)
                    }
                ))
            }.toString().toByteArray(Charsets.UTF_8)

            val tamperedZip = ByteArrayOutputStream().also { bos ->
                ZipOutputStream(bos).use { zos ->
                    zos.putNextEntry(ZipEntry("manifest.json")); zos.write(manifest); zos.closeEntry()
                    zos.putNextEntry(ZipEntry("custom_tunings_v1.json")); zos.write(fakeContent); zos.closeEntry()
                }
            }.toByteArray()

            try {
                DaishuOfflineBackupManager.restoreFromBytes(tamperedZip, dst)
                fail("Expected checksum mismatch")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message.orEmpty().contains("BACKUP_CHECKSUM_MISMATCH"))
            }
            assertEquals(0, dst.listFiles()?.size ?: 0)

            // 2) ZipSlip path rejection
            val slipZip = ByteArrayOutputStream().also { bos ->
                ZipOutputStream(bos).use { zos ->
                    zos.putNextEntry(ZipEntry("../evil.json")); zos.write("{}".toByteArray()); zos.closeEntry()
                }
            }.toByteArray()
            try {
                DaishuOfflineBackupManager.restoreFromBytes(slipZip, dst)
                fail("Expected ZipSlip rejection")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message.orEmpty().contains("BACKUP_PATH_REJECTED"))
            }
            assertEquals(0, dst.listFiles()?.size ?: 0)
        } finally {
            dst.deleteRecursively()
        }
    }

    @Test
    fun controllerMissedBarRampAndProgressiveTempoWorkDeterministically() {
        val allPerfect = listOf(
            RecordedJudgeMarker(500L, 1, "C", "C", true, 0.9, "PERFECT"),
            RecordedJudgeMarker(1500L, 2, "G", "G", true, 0.88, "PERFECT")
        )
        assertNull(SongPracticeController.planMissedBarRamp(allPerfect, 8))

        val markers = listOf(
            RecordedJudgeMarker(500L, 1, "C", "C", true, 0.9, "PERFECT"),
            RecordedJudgeMarker(1500L, 2, "G", "G", true, 0.8, "LATE"),
            RecordedJudgeMarker(2500L, 5, "F", "C", false, 0.4, "LATE"),
            RecordedJudgeMarker(3500L, 6, "Bm", "Am", false, 0.45, "EARLY")
        )
        val plan = SongPracticeController.planMissedBarRamp(markers, 8)
        assertNotNull(plan)
        assertEquals(5, plan!!.loopStartBar)
        assertEquals(6, plan.loopEndBar)
        assertEquals(listOf("F", "Bm"), plan.focusChords)
        assertEquals(0.70, plan.initialSpeed, 1e-6)

        var st = AutoTempoState(enabled = true, currentSpeed = 0.70, cleanLoopsStreak = 0)
        st = SongPracticeController.evaluateProgressiveRampLoop(st, 0.90)
        assertEquals(0.70, st.currentSpeed, 1e-6)
        assertEquals(1, st.cleanLoopsStreak)
        st = SongPracticeController.evaluateProgressiveRampLoop(st, 0.92)
        assertEquals(0.70, st.currentSpeed, 1e-6)
        assertEquals(2, st.cleanLoopsStreak)
        st = SongPracticeController.evaluateProgressiveRampLoop(st, 0.88)
        assertEquals(0.80, st.currentSpeed, 1e-6)
        assertEquals(0, st.cleanLoopsStreak)
        st = SongPracticeController.evaluateProgressiveRampLoop(st, 0.50)
        assertEquals(0.70, st.currentSpeed, 1e-6)
        assertEquals(0, st.cleanLoopsStreak)
    }

    @Test
    fun controllerWavEnvelopeAndBarMidiExtractionAreAccurate() {
        val wav = Files.createTempFile("daishu_env_", ".wav").toFile()
        try {
            val n = 2205
            val pcmBytes = ByteArray(n * 2)
            for (i in 0 until n) {
                val amp = if (i < n / 2) 1000.0 else 16000.0
                val s = (sin(2.0 * PI * 440.0 * i / 22050.0) * amp).toInt().toShort().toInt()
                pcmBytes[i * 2] = (s and 0xFF).toByte()
                pcmBytes[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
            }
            wav.writeBytes(PracticeMicRecorder.writeWavHeader(pcmBytes.size) + pcmBytes)
            val env = SongPracticeController.computeWavRmsEnvelope(wav, 16)
            assertEquals(16, env.size)
            assertTrue("Second half should be louder than first half", env[12] > env[2] * 5f)
            assertTrue(env.all { it in 0f..1f })
        } finally {
            wav.delete()
        }

        val song = SongItem(
            id = "midi_test", title = "T", artist = "A", category = "C", license = "PD",
            instrument = "guitar", tuningId = "guitar_standard", arrangedKey = "C",
            capo = 0, bpm = 100, timeSignature = "4/4", beatsPerBar = 4,
            difficultyLabel = "L1", hasBarre = false, chords = listOf("C"),
            simplifiedChords = emptyList(), tags = emptyList(), summary = "", chordPro = "",
            totalMs = 2000L,
            tabMeasures = listOf(TabMeasure(listOf(TabEvent(1, 1.0, 4.0, listOf(TabNote(5, 3), TabNote(4, 2)), "C")))),
            stems = SongStems(emptyList(), emptyList(), emptyList(), emptyList())
        )
        val midis = SongPracticeController.extractBarExpectedMidis(song, 1, listOf(64, 59, 55, 50, 45, 40), 0)
        assertEquals(listOf(48, 52), midis.toList())
    }
}
