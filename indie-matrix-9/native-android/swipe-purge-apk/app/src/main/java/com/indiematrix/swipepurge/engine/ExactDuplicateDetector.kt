package com.indiematrix.swipepurge.engine

import android.content.Context
import android.net.Uri
import com.indiematrix.swipepurge.model.PhotoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.Locale

/**
 * 三段式零误判「100% 完全重复文件」去重引擎（独立于 dHash 感知相似连拍）：
 * - Stage 0: 按 exact sizeBytes 分桶，唯一文件体积零磁盘 I/O
 * - Stage 1: 同体积候选仅计算头 64KiB + 尾 64KiB 的 SHA-256（headHashHex）
 * - Stage 2: 同 (sizeBytes, headHashHex) 冲突候选再流式计算全文件 SHA-256（fullHashHex）
 * 只有字节完全一致才归入重复组；保留原相机路径与最早拍摄时间为 canonical 原件。
 */
object ExactDuplicateDetector {

    private const val CHUNK_SIZE = 64 * 1024

    fun groupExactDuplicates(items: List<PhotoItem>): List<PhotoItem> {
        val cleared = items.map {
            it.copy(
                duplicateGroupId = null,
                duplicateGroupSize = 1,
                isCanonicalInDup = false
            )
        }.toMutableList()

        val groups = cleared.indices
            .filter { idx ->
                val it = cleared[idx]
                it.sizeBytes > 0L && it.fullHashHex.isNotBlank()
            }
            .groupBy { idx -> cleared[idx].sizeBytes to cleared[idx].fullHashHex }
            .values
            .filter { it.size >= 2 }
            .sortedByDescending { indices ->
                val sampleSize = cleared[indices.first()].sizeBytes
                sampleSize * (indices.size - 1)
            }

        var gid = 1
        for (indices in groups) {
            val canonicalIdx = indices.maxWithOrNull(
                compareBy<Int> { pathPriority(cleared[it].relativePath) }
                    .thenByDescending { -cleared[it].dateTimestampMs }
                    .thenByDescending { cleared[it].id }
            ) ?: indices.first()

            val groupId = gid++
            val groupSize = indices.size
            for (idx in indices) {
                cleared[idx] = cleared[idx].copy(
                    duplicateGroupId = groupId,
                    duplicateGroupSize = groupSize,
                    isCanonicalInDup = (idx == canonicalIdx)
                )
            }
        }
        return cleared
    }

    private fun pathPriority(relativePath: String): Int {
        val p = relativePath.lowercase(Locale.ROOT)
        return when {
            p.contains("dcim/camera") -> 3
            p.contains("weixin") || p.contains("wechat") || p.contains("download") || p.contains("screenshot") -> 1
            else -> 2
        }
    }

    suspend fun detectExactDuplicates(
        context: Context,
        items: List<PhotoItem>
    ): Pair<List<PhotoItem>, List<PhotoItem>> = withContext(Dispatchers.IO) {
        if (items.size < 2) return@withContext groupExactDuplicates(items) to emptyList()

        val working = items.toMutableList()
        val deltaMap = HashMap<String, PhotoItem>()

        // Stage 0: bucket by exact sizeBytes
        val sizeCandidates = working.indices
            .filter { working[it].sizeBytes > 0L }
            .groupBy { working[it].sizeBytes }
            .values
            .filter { it.size >= 2 }
            .flatten()

        // Stage 1: head+tail 64KiB SHA-256
        for (idx in sizeCandidates) {
            currentCoroutineContext().ensureActive()
            val item = working[idx]
            if (item.headHashHex.isNotBlank()) continue
            val headHex = if (item.isSandbox) {
                sandboxSyntheticHash(item)
            } else {
                computePartialSha256(context, item.contentUri)
            }
            if (headHex.isNotBlank()) {
                val updated = item.copy(headHashHex = headHex)
                working[idx] = updated
                deltaMap[updated.id] = updated
            }
        }

        // Stage 2: full streaming SHA-256 only for (sizeBytes, headHashHex) collisions
        val headCollisions = sizeCandidates
            .filter { working[it].headHashHex.isNotBlank() }
            .groupBy { working[it].sizeBytes to working[it].headHashHex }
            .values
            .filter { it.size >= 2 }
            .flatten()

        for (idx in headCollisions) {
            currentCoroutineContext().ensureActive()
            val item = working[idx]
            if (item.fullHashHex.isNotBlank()) continue
            val fullHex = if (item.isSandbox) {
                sandboxSyntheticHash(item)
            } else {
                computeFullSha256(context, item.contentUri)
            }
            if (fullHex.isNotBlank()) {
                val updated = item.copy(fullHashHex = fullHex)
                working[idx] = updated
                deltaMap[updated.id] = updated
            }
        }

        groupExactDuplicates(working) to deltaMap.values.toList()
    }

    private fun sandboxSyntheticHash(item: PhotoItem): String {
        val seed = "sandbox_dup_${item.sandboxSceneIndex}_${item.sizeBytes}"
        return sha256Hex(seed.toByteArray())
    }

    private fun computePartialSha256(context: Context, uri: Uri?): String {
        if (uri == null) return ""
        return runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return ""
            pfd.use { fd ->
                java.io.FileInputStream(fd.fileDescriptor).use { fis ->
                    val buf = ByteArray(CHUNK_SIZE)
                    val headRead = fis.read(buf)
                    if (headRead > 0) md.update(buf, 0, headRead)

                    val channel = fis.channel
                    val totalSize = channel.size()
                    if (totalSize > CHUNK_SIZE) {
                        val tailStart = (totalSize - CHUNK_SIZE).coerceAtLeast(CHUNK_SIZE.toLong())
                        channel.position(tailStart)
                        val tailRead = fis.read(buf)
                        if (tailRead > 0) md.update(buf, 0, tailRead)
                    }
                }
            }
            bytesToHex(md.digest())
        }.getOrDefault("")
    }

    private fun computeFullSha256(context: Context, uri: Uri?): String {
        if (uri == null) return ""
        return runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val buf = ByteArray(CHUNK_SIZE)
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
            } ?: return ""
            bytesToHex(md.digest())
        }.getOrDefault("")
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return bytesToHex(md.digest(bytes))
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val chars = "0123456789abcdef".toCharArray()
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = chars[v ushr 4]
            out[i * 2 + 1] = chars[v and 0x0F]
        }
        return String(out)
    }
}
