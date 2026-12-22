package com.guitatuna.app.core

import com.guitatuna.app.learner.LearnerSerializer
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class BackupSummary(
    val entryCount: Int,
    val totalBytes: Long,
    val importedSongCount: Int,
    val customTuningCount: Int,
    val virtualTakeCount: Int,
    val micTakeCount: Int
)

/**
 * 100% offline device-migration backup manager (`.daishu` ZIP archive with SHA-256 manifest).
 *
 * Security & trust invariants:
 * - Zero network permissions; pure JDK zip/digest/JSON.
 * - Strict relative path allowlist rejecting ZipSlip, absolute paths, and unlisted entries.
 * - Full SHA-256 checksum & schema verification before any atomic temp-file swap.
 * - Restored imported songs are always forced to `is_private_import = true`.
 */
object DaishuOfflineBackupManager {

    const val MAGIC = "DAISHU_BACKUP_V1"
    const val FORMAT_VERSION = 1
    const val MAX_ARCHIVE_BYTES = 32 * 1024 * 1024
    const val MAX_ENTRIES = 64
    const val MAX_UNCOMPRESSED_BYTES = 48 * 1024 * 1024

    private const val MANIFEST_NAME = "manifest.json"
    private const val LEARNER_FILE = "daishu_learner_state.json"
    private const val CUSTOM_TUNINGS_FILE = "custom_tunings_v1.json"
    private const val IMPORTED_SONGS_FILE = "user_imported_songs.json"
    private const val VIRTUAL_TAKES_FILE = "virtual_guitar_takes.json"
    private const val MIC_DIR_REL = "recordings/practice_mic"
    private const val MAX_MIC_TAKES_IN_BACKUP = 5
    private const val MAX_EXPORT_WAV_BUDGET_BYTES = 20L * 1024L * 1024L

    private val ROOT_ALLOWLIST = setOf(
        LEARNER_FILE,
        CUSTOM_TUNINGS_FILE,
        IMPORTED_SONGS_FILE,
        VIRTUAL_TAKES_FILE
    )
    private val MIC_ENTRY_REGEX = Regex("^recordings/practice_mic/[A-Za-z0-9_.-]+\\.(json|wav)$")
    private val HEX = "0123456789abcdef".toCharArray()

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(HEX[(b.toInt() ushr 4) and 0x0F])
            sb.append(HEX[b.toInt() and 0x0F])
        }
        return sb.toString()
    }

    private fun isAllowedRelativePath(path: String): Boolean {
        if (path.isBlank() || path.contains("..") || path.contains('\\') || path.startsWith('/')) {
            return false
        }
        if (path in ROOT_ALLOWLIST) return true
        return MIC_ENTRY_REGEX.matches(path)
    }

    fun exportToBytes(
        filesDir: File,
        appVersion: String = "4.3.0-rc1",
        nowMs: Long = System.currentTimeMillis()
    ): Pair<ByteArray, BackupSummary> {
        val payloads = LinkedHashMap<String, ByteArray>()
        var importedSongCount = 0
        var customTuningCount = 0
        var virtualTakeCount = 0
        var micTakeCount = 0

        for (name in ROOT_ALLOWLIST) {
            val f = File(filesDir, name)
            if (f.isFile && f.length() > 0L) {
                val bytes = f.readBytes()
                payloads[name] = bytes
                when (name) {
                    IMPORTED_SONGS_FILE -> importedSongCount = countJsonArray(bytes)
                    CUSTOM_TUNINGS_FILE -> customTuningCount = countJsonArray(bytes)
                    VIRTUAL_TAKES_FILE -> virtualTakeCount = countJsonArray(bytes)
                }
            }
        }

        val micDir = File(filesDir, MIC_DIR_REL)
        if (micDir.isDirectory) {
            val jsonFiles = micDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
                ?.sortedByDescending { it.lastModified() }
                ?.take(MAX_MIC_TAKES_IN_BACKUP)
                .orEmpty()
            var wavBudget = MAX_EXPORT_WAV_BUDGET_BYTES
            for (jf in jsonFiles) {
                val relJson = "$MIC_DIR_REL/${jf.name}"
                if (!isAllowedRelativePath(relJson)) continue
                payloads[relJson] = jf.readBytes()
                micTakeCount++
                val wf = File(micDir, jf.name.removeSuffix(".json") + ".wav")
                val relWav = "$MIC_DIR_REL/${wf.name}"
                if (wf.isFile && isAllowedRelativePath(relWav) && wf.length() <= wavBudget) {
                    val wb = wf.readBytes()
                    payloads[relWav] = wb
                    wavBudget -= wb.size.toLong()
                }
            }
        }

        val entriesArr = JSONArray()
        var totalPayloadBytes = 0L
        for ((relPath, bytes) in payloads) {
            totalPayloadBytes += bytes.size.toLong()
            entriesArr.put(
                JSONObject().apply {
                    put("path", relPath)
                    put("sha256", sha256Hex(bytes))
                    put("size", bytes.size)
                }
            )
        }

        val manifestJson = JSONObject().apply {
            put("magic", MAGIC)
            put("format_version", FORMAT_VERSION)
            put("app_version", appVersion)
            put("created_at_ms", nowMs)
            put("entries", entriesArr)
        }.toString(2).toByteArray(Charsets.UTF_8)

        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            zos.putNextEntry(ZipEntry(MANIFEST_NAME))
            zos.write(manifestJson)
            zos.closeEntry()
            for ((relPath, bytes) in payloads) {
                zos.putNextEntry(ZipEntry(relPath))
                zos.write(bytes)
                zos.closeEntry()
            }
        }

        val summary = BackupSummary(
            entryCount = payloads.size,
            totalBytes = totalPayloadBytes,
            importedSongCount = importedSongCount,
            customTuningCount = customTuningCount,
            virtualTakeCount = virtualTakeCount,
            micTakeCount = micTakeCount
        )
        return bos.toByteArray() to summary
    }

    fun restoreFromBytes(rawArchiveBytes: ByteArray, targetFilesDir: File): BackupSummary {
        if (rawArchiveBytes.isEmpty()) {
            throw IllegalArgumentException("BACKUP_EMPTY")
        }
        if (rawArchiveBytes.size > MAX_ARCHIVE_BYTES) {
            throw IllegalArgumentException("BACKUP_TOO_LARGE: ${rawArchiveBytes.size} > $MAX_ARCHIVE_BYTES")
        }

        val extracted = LinkedHashMap<String, ByteArray>()
        var entryCount = 0
        var uncompressedTotal = 0L
        ZipInputStream(ByteArrayInputStream(rawArchiveBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryCount++
                if (entryCount > MAX_ENTRIES) {
                    throw IllegalArgumentException("BACKUP_TOO_MANY_ENTRIES: > $MAX_ENTRIES")
                }
                val rawName = entry.name.orEmpty()
                if (rawName != MANIFEST_NAME && !isAllowedRelativePath(rawName)) {
                    throw IllegalArgumentException("BACKUP_PATH_REJECTED: $rawName")
                }
                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                var read = zis.read(chunk)
                while (read > 0) {
                    uncompressedTotal += read
                    if (uncompressedTotal > MAX_UNCOMPRESSED_BYTES) {
                        throw IllegalArgumentException("BACKUP_UNCOMPRESSED_TOO_LARGE")
                    }
                    buffer.write(chunk, 0, read)
                    read = zis.read(chunk)
                }
                if (!entry.isDirectory) {
                    extracted[rawName] = buffer.toByteArray()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val manifestBytes = extracted[MANIFEST_NAME]
            ?: throw IllegalArgumentException("BACKUP_MISSING_MANIFEST")
        val manifestObj = try {
            JSONObject(String(manifestBytes, Charsets.UTF_8))
        } catch (e: Exception) {
            throw IllegalArgumentException("BACKUP_INVALID_MANIFEST_JSON: ${e.message}")
        }
        if (manifestObj.optString("magic") != MAGIC) {
            throw IllegalArgumentException("BACKUP_INVALID_MAGIC")
        }
        if (manifestObj.optInt("format_version", -1) != FORMAT_VERSION) {
            throw IllegalArgumentException("BACKUP_UNSUPPORTED_VERSION")
        }

        val entriesArr = manifestObj.optJSONArray("entries")
            ?: throw IllegalArgumentException("BACKUP_INVALID_MANIFEST_ENTRIES")
        val expectedPaths = LinkedHashSet<String>()
        val validatedPayloads = LinkedHashMap<String, ByteArray>()
        var totalBytes = 0L

        for (i in 0 until entriesArr.length()) {
            val e = entriesArr.optJSONObject(i) ?: throw IllegalArgumentException("BACKUP_INVALID_ENTRY")
            val relPath = e.optString("path", "")
            val expectedSha = e.optString("sha256", "").lowercase()
            val expectedSize = e.optInt("size", -1)
            if (!isAllowedRelativePath(relPath)) {
                throw IllegalArgumentException("BACKUP_PATH_REJECTED: $relPath")
            }
            val bytes = extracted[relPath]
                ?: throw IllegalArgumentException("BACKUP_MISSING_ENTRY: $relPath")
            if (expectedSize >= 0 && bytes.size != expectedSize) {
                throw IllegalArgumentException("BACKUP_CHECKSUM_MISMATCH: size mismatch for $relPath")
            }
            val actualSha = sha256Hex(bytes)
            if (actualSha != expectedSha) {
                throw IllegalArgumentException("BACKUP_CHECKSUM_MISMATCH: sha256 mismatch for $relPath")
            }
            expectedPaths.add(relPath)
            validatedPayloads[relPath] = bytes
            totalBytes += bytes.size.toLong()
        }

        for (zipKey in extracted.keys) {
            if (zipKey != MANIFEST_NAME && zipKey !in expectedPaths) {
                throw IllegalArgumentException("BACKUP_UNLISTED_ENTRY: $zipKey")
            }
        }

        // Schema & trust validation BEFORE touching targetFilesDir
        var importedSongCount = 0
        var customTuningCount = 0
        var virtualTakeCount = 0
        var micTakeCount = 0

        validatedPayloads[LEARNER_FILE]?.let { bytes ->
            LearnerSerializer.fromJson(String(bytes, Charsets.UTF_8))
        }
        validatedPayloads[CUSTOM_TUNINGS_FILE]?.let { bytes ->
            val arr = JSONArray(String(bytes, Charsets.UTF_8))
            customTuningCount = arr.length()
        }
        validatedPayloads[VIRTUAL_TAKES_FILE]?.let { bytes ->
            val arr = JSONArray(String(bytes, Charsets.UTF_8))
            virtualTakeCount = arr.length()
        }
        validatedPayloads[IMPORTED_SONGS_FILE]?.let { bytes ->
            val arr = JSONArray(String(bytes, Charsets.UTF_8))
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                // Never allow restored backups to smuggle fake public VERIFIED songs
                obj.put("is_private_import", true)
            }
            importedSongCount = arr.length()
            validatedPayloads[IMPORTED_SONGS_FILE] = arr.toString().toByteArray(Charsets.UTF_8)
        }
        for (relPath in validatedPayloads.keys) {
            if (relPath.startsWith("$MIC_DIR_REL/") && relPath.endsWith(".json")) {
                micTakeCount++
            }
        }

        // Atomic write via temp files
        targetFilesDir.mkdirs()
        for ((relPath, bytes) in validatedPayloads) {
            val dest = File(targetFilesDir, relPath)
            dest.parentFile?.mkdirs()
            val tmp = File(dest.parentFile, "${dest.name}.tmp")
            tmp.writeBytes(bytes)
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
        }

        return BackupSummary(
            entryCount = validatedPayloads.size,
            totalBytes = totalBytes,
            importedSongCount = importedSongCount,
            customTuningCount = customTuningCount,
            virtualTakeCount = virtualTakeCount,
            micTakeCount = micTakeCount
        )
    }

    private fun countJsonArray(bytes: ByteArray): Int = runCatching {
        JSONArray(String(bytes, Charsets.UTF_8)).length()
    }.getOrDefault(0)
}
