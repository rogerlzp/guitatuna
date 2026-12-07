package com.guitatuna.app

import com.guitatuna.app.core.PlaybackPlanCompiler
import com.guitatuna.app.data.CatalogRepository
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class Gpl1GoldenExportTest {

    private fun resolveCatalogFile(): File {
        val candidates = listOf(
            File("src/main/assets/catalog.json"),
            File("app/src/main/assets/catalog.json")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate catalog.json from cwd=${File(".").absolutePath}")
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    @Test
    fun exportAllCatalogSongsToGpl1Golden() {
        val catalogFile = resolveCatalogFile()
        val appDir = requireNotNull(catalogFile.canonicalFile.parentFile?.parentFile?.parentFile?.parentFile)
        val outDir = File(appDir, "build/gpl1-golden")
        outDir.mkdirs()

        val bundle = CatalogRepository.parseCatalogJson(catalogFile.readText(Charsets.UTF_8))
        assertTrue("Expected >= 60 legal songs in catalog.json, got ${bundle.songs.size}", bundle.songs.size >= 60)
        val chordMap = bundle.chords.associate { it.symbol to it.chroma }

        val songsManifest = JSONArray()
        bundle.songs.forEach { song ->
            val plan = PlaybackPlanCompiler.compile(song, chordMap)
            assertTrue("Song ${song.id} produced empty plan", plan.eventCount > 0)
            assertEquals(
                "Song ${song.id} byte length mismatch",
                PlaybackPlanCompiler.HEADER_BYTES + plan.eventCount * PlaybackPlanCompiler.RECORD_BYTES,
                plan.gpl1Bytes.size
            )

            File(outDir, "${song.id}.gpl1").writeBytes(plan.gpl1Bytes)

            songsManifest.put(
                JSONObject().apply {
                    put("id", song.id)
                    put("sha256", sha256Hex(plan.gpl1Bytes))
                    put("eventCount", plan.eventCount)
                    put("quality_tier", song.qualityTier)
                    put("bpm", song.bpm)
                    put("beats_per_bar", song.beatsPerBar)
                }
            )
        }

        val manifest = JSONObject().apply {
            put("count", bundle.songs.size)
            put("songs", songsManifest)
        }
        File(outDir, "manifest.json").writeText(manifest.toString(2), Charsets.UTF_8)
        assertTrue(File(outDir, "manifest.json").isFile)
    }
}
