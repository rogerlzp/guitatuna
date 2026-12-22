package com.guitatuna.app

import com.guitatuna.app.core.CustomTuningStore
import com.guitatuna.app.core.PracticeMicRecorder
import com.guitatuna.app.core.PracticeMicRecorder.Companion.activeMarkerAt
import com.guitatuna.app.core.PracticeMicRecorder.Companion.parseTakeSummary
import com.guitatuna.app.core.PracticeMicRecorder.Companion.serializeTakeSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.pow

class PracticeRecorderAndCustomTuningUnitTest {

    private fun tempRecordingsDir(): File {
        val dir = File.createTempFile("pm_rec_", "").apply { delete(); mkdirs() }
        return dir
    }

    private fun sineFrame(samples: Int, phase: Int = 0): ShortArray {
        val out = ShortArray(samples)
        for (i in out.indices) {
            val t = (phase + i) * 0.05
            out[i] = (kotlin.math.sin(t) * 8000).toInt().toShort()
        }
        return out
    }

    @Test
    fun asyncWavRecording_headerSamplesAndDurationAlign() {
        val dir = tempRecordingsDir()
        val recorder = PracticeMicRecorder(dir)
        assertTrue(recorder.startSession("song_a", "Test Song"))

        val frameSize = 2205 // 100 ms @ 22050 Hz
        repeat(10) {
            recorder.onPcmFrame(sineFrame(frameSize), frameSize)
        }
        Thread.sleep(200)
        val summary = recorder.stopAndFinalize()
        assertNotNull(summary)
        requireNotNull(summary)

        val wav = File(summary.wavPath)
        assertTrue(wav.isFile)
        assertEquals((44 + frameSize * 10 * 2).toLong(), wav.length())

        val header = ByteArray(44)
        RandomAccessFile(wav, "r").use { it.readFully(header) }
        assertEquals("RIFF", String(header, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(header, 8, 4, Charsets.US_ASCII))
        val dataSize = (header[40].toInt() and 0xFF) or
            ((header[41].toInt() and 0xFF) shl 8) or
            ((header[42].toInt() and 0xFF) shl 16) or
            ((header[43].toInt() and 0xFF) shl 24)
        assertEquals(frameSize * 10 * 2, dataSize)
        assertEquals(1000L, summary.durationMs)
        assertEquals(PracticeMicRecorder.SAMPLE_RATE, summary.sampleRate)
    }

    @Test
    fun recordMarkerTimelineAndActiveMarkerAt() {
        val dir = tempRecordingsDir()
        val recorder = PracticeMicRecorder(dir)
        recorder.startSession("song_b", "Markers")

        val frame = 22050 // exactly 1 second of audio
        recorder.onPcmFrame(sineFrame(frame), frame)
        recorder.recordMarker(1, "C", "C", true, 0.92, "on_beat")
        recorder.onPcmFrame(sineFrame(frame), frame)
        recorder.recordMarker(2, "G", "Gmaj7", false, 0.55, "late")
        Thread.sleep(150)
        val summary = recorder.stopAndFinalize()!!
        assertEquals(2, summary.markers.size)
        assertEquals(1000L, summary.markers[0].offsetMs)
        assertEquals(2000L, summary.markers[1].offsetMs)
        assertEquals(1, summary.hitCount)

        val activeAt500 = activeMarkerAt(summary.markers, 500L)
        assertEquals("C", activeAt500?.targetChord)
        assertNull(activeMarkerAt(summary.markers, 50L))
        val activeAt1500 = activeMarkerAt(summary.markers, 1500L)
        assertEquals("G", activeAt1500?.targetChord)
    }

    @Test
    fun stopAndFinalizeIsIdempotent() {
        val dir = tempRecordingsDir()
        val recorder = PracticeMicRecorder(dir)
        recorder.startSession("song_c", "Idempotent")
        recorder.onPcmFrame(sineFrame(4410), 4410)
        Thread.sleep(120)
        val first = recorder.stopAndFinalize()
        val second = recorder.stopAndFinalize()
        assertNotNull(first)
        assertEquals(first, second)
        assertEquals(1, dir.listFiles { f -> f.name.endsWith(".json") }?.size)
    }

    @Test
    fun retainsOnlyTwentyMostRecentTakes() {
        val dir = tempRecordingsDir()
        repeat(22) { idx ->
            val recorder = PracticeMicRecorder(dir)
            assertTrue(recorder.startSession("song_$idx", "Take $idx"))
            recorder.onPcmFrame(sineFrame(1102), 1102)
            Thread.sleep(30)
            recorder.stopAndFinalize()
            Thread.sleep(5)
        }
        val takes = PracticeMicRecorder.loadTakes(dir)
        assertEquals(20, takes.size)
        val wavCount = dir.listFiles { f -> f.name.endsWith(".wav") }?.size ?: 0
        val jsonCount = dir.listFiles { f -> f.name.endsWith(".json") }?.size ?: 0
        assertEquals(20, wavCount)
        assertEquals(20, jsonCount)
    }

    @Test
    fun loadTakesAndDeleteTakePersistence() {
        val dir = tempRecordingsDir()
        val recorder = PracticeMicRecorder(dir)
        recorder.startSession("pd_song", "Persistence")
        recorder.onPcmFrame(sineFrame(2205), 2205)
        Thread.sleep(100)
        val saved = recorder.stopAndFinalize()!!

        val loaded = PracticeMicRecorder.loadTakes(dir)
        assertEquals(1, loaded.size)
        assertEquals(saved.takeId, loaded[0].takeId)

        val roundTrip = parseTakeSummary(serializeTakeSummary(saved))
        assertNotNull(roundTrip)
        assertEquals(saved.durationMs, roundTrip!!.durationMs)
        assertEquals(saved.markers.size, roundTrip.markers.size)

        PracticeMicRecorder.deleteTake(dir, saved.takeId)
        assertTrue(PracticeMicRecorder.loadTakes(dir).isEmpty())
        assertFalse(File(saved.wavPath).exists())
    }

    @Test
    fun customTuningCreateValidateAtomicEnglishAndTensionWarning() {
        val preset = CustomTuningStore.createCustomTuning(
            instrument = "guitar",
            displayNameZh = "测试高强度",
            displayNameEn = "High Tension Test",
            midiNotes = listOf(46, 45, 50, 55, 59, 64) // string 6 = +6 semitones vs E2
        )
        assertTrue(preset.id.startsWith("custom_"))
        assertEquals(6, preset.strings.size)
        assertEquals(46, preset.strings.first { it.stringNum == 6 }.midi)
        assertTrue(abs(preset.strings.first { it.stringNum == 6 }.hz - 82.41 * 2.0.pow(6.0 / 12.0)) < 1.0)

        val validation = CustomTuningStore.validateCustomTuning(preset)
        assertTrue(validation.isValid)
        assertNotNull(validation.warning)
        assertTrue(validation.warning!!.contains("High tension"))

        val en = CustomTuningStore.englishDisplayName(preset)
        assertFalse(containsCjk(en))
        assertEquals("High Tension Test", en)

        val zhFallback = CustomTuningStore.createCustomTuning(
            instrument = "ukulele",
            displayNameZh = "我的尤克",
            displayNameEn = "自定义英文含中文故障",
            midiNotes = listOf(67, 60, 64, 69)
        )
        val enFallback = CustomTuningStore.englishDisplayName(zhFallback)
        assertFalse(containsCjk(enFallback))
        assertTrue(enFallback.startsWith("Custom Ukulele"))

        val bad = CustomTuningStore.createCustomTuning(
            instrument = "guitar",
            displayNameZh = "Bad",
            displayNameEn = "Bad",
            midiNotes = listOf(40, 45, 50, 55, 59) // only 5 strings
        )
        val badVal = CustomTuningStore.validateCustomTuning(bad)
        assertFalse(badVal.isValid)

        val storeFile = File.createTempFile("custom_tunings_", ".json")
        val presets = listOf(preset, zhFallback)
        CustomTuningStore.savePresetsAtomically(storeFile, presets)
        assertTrue(storeFile.isFile)
        val parsed = CustomTuningStore.parsePresetsFromJson(storeFile.readText(Charsets.UTF_8))
        assertEquals(2, parsed.size)
        assertEquals(preset.id, parsed.first { it.id == preset.id }.id)
    }

    private fun containsCjk(text: String): Boolean =
        Regex("\\p{Script=Han}").containsMatchIn(text)
}