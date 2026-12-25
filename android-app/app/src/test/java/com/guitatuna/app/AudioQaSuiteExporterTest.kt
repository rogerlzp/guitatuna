package com.guitatuna.app

import com.guitatuna.app.core.AudioQaSuiteExporter
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

class AudioQaSuiteExporterTest {

    @Test
    fun catalogHas76UniqueItemsCoveringAllCategories() {
        val catalog = AudioQaSuiteExporter.buildCatalog()
        assertEquals(76, catalog.size)
        val ids = catalog.map { it.id }.toSet()
        assertEquals("All QA clip IDs must be unique", 76, ids.size)

        val byCat = catalog.groupingBy { it.category }.eachCount()
        assertEquals(18, byCat["steel_open"])
        assertEquals(10, byCat["steel_frets"])
        assertEquals(6, byCat["nylon_open"])
        assertEquals(4, byCat["electric_clean"])
        assertEquals(4, byCat["electric_drive"])
        assertEquals(4, byCat["bass_open"])
        assertEquals(4, byCat["ukulele_open"])
        assertEquals(9, byCat["chords_down"])
        assertEquals(4, byCat["chords_up"])
        assertEquals(7, byCat["tuner_ref"])
        assertEquals(6, byCat["percussion"])
    }

    @Test
    fun offlineExportProducesValidZipWithManifestAnd76Wavs() {
        val tmpZip = File.createTempFile("daishu_qa_suite_test_", ".zip")
        tmpZip.deleteOnExit()

        var progressCalls = 0
        val res = AudioQaSuiteExporter.exportSuiteToZipFile(
            outZip = tmpZip,
            deviceManufacturer = "UnitTest",
            deviceModel = "JVM",
            useNativeIfAvailable = false,
            onProgress = { done, total, _ ->
                progressCalls++
                assertEquals(76, total)
                assertTrue(done in 1..76)
            }
        )

        assertEquals(76, res.totalItems)
        assertEquals(76, progressCalls)
        assertEquals(0, res.clippedItems)
        assertTrue(res.zipFile.exists() && res.zipBytes > 100_000L)

        ZipFile(tmpZip).use { zf ->
            val manifestEntry = zf.getEntry("manifest.json")
            assertTrue("manifest.json must exist", manifestEntry != null)
            val manifestJson = JSONObject(zf.getInputStream(manifestEntry).bufferedReader().readText())
            assertEquals(1, manifestJson.getInt("schema_version"))
            assertEquals(76, manifestJson.getInt("total_items"))
            assertEquals(48000, manifestJson.getInt("sample_rate"))

            val items = manifestJson.getJSONArray("items")
            assertEquals(76, items.length())

            for (i in 0 until items.length()) {
                val obj = items.getJSONObject(i)
                val wavPath = obj.getString("wav_path")
                val wavEntry = zf.getEntry(wavPath)
                assertTrue("Missing WAV entry: $wavPath", wavEntry != null)
                val bytes = zf.getInputStream(wavEntry).readBytes()
                assertTrue("WAV too short: $wavPath", bytes.size > 44 + 4800)
                assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
                assertEquals("WAVE", String(bytes, 8, 4, Charsets.US_ASCII))
                val sr = ByteBuffer.wrap(bytes, 24, 4).order(ByteOrder.LITTLE_ENDIAN).int
                assertEquals(48000, sr)
                assertTrue("RMS must be audible for $wavPath", obj.getDouble("rms_dbfs") > -55.0)
            }
        }
    }
}
