package com.indiematrix.swipepurge.engine

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import com.indiematrix.swipepurge.model.MediaType
import com.indiematrix.swipepurge.model.PhotoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

data class VideoFrameAnalysis(
    val hash0: Long,
    val hash1: Long,
    val hash2: Long,
    val isAccidentalClip: Boolean,
    val accidentalReason: String
)

/**
 * 视频三帧视觉智能引擎（Wave A）：
 * - 提取 10% / 50% / 90% 关键帧计算 dHash64、平均亮度与拉普拉斯锐度
 * - 识别口袋黑屏误录、全程严重模糊短片段、暗场几乎静止误触视频
 * - 跨二次压缩/重编码的视觉重复视频分组（不依赖字节哈希或文件体积完全一致）
 */
object VideoIntelligenceEngine {

    private const val DARK_LUMA_THRESHOLD = 16f
    private const val BLUR_SHARP_THRESHOLD = 12f
    private const val MAX_ACCIDENTAL_BLUR_MS = 35_000L
    private const val DUP_DURATION_TOLERANCE = 0.06
    private const val DUP_MEAN_HAMMING_THRESHOLD = 8.0

    /**
     * 纯 Kotlin 视频健康度评估（可单测）。
     */
    fun evaluateVideoHealth(
        durationMs: Long,
        frameLumas: FloatArray,
        frameSharpnesses: FloatArray,
        frameHashes: LongArray
    ): Pair<Boolean, String> {
        if (frameLumas.isEmpty()) return false to ""

        val darkFrames = frameLumas.count { it < DARK_LUMA_THRESHOLD }
        if (darkFrames >= 2) {
            return true to "画面过暗（疑似口袋误录）"
        }

        if (frameSharpnesses.isNotEmpty() &&
            frameSharpnesses.all { it < BLUR_SHARP_THRESHOLD } &&
            durationMs in 1L..MAX_ACCIDENTAL_BLUR_MS
        ) {
            return true to "全程严重模糊短片段"
        }

        if (frameHashes.size >= 3 && durationMs >= 6_000L) {
            val h01 = ImageAnalyzer.hammingDistance(frameHashes[0], frameHashes[1])
            val h12 = ImageAnalyzer.hammingDistance(frameHashes[1], frameHashes[2])
            val h02 = ImageAnalyzer.hammingDistance(frameHashes[0], frameHashes[2])
            val maxPair = maxOf(h01, maxOf(h12, h02))
            if (maxPair <= 2 && frameLumas.average() < 32.0) {
                return true to "暗场几乎静止（疑似误触）"
            }
        }
        return false to ""
    }

    /**
     * 纯 Kotlin：按时长误差 ≤6% 且三帧平均汉明距离 ≤8 聚类跨二次压缩的视觉重复视频。
     */
    fun groupVisualDuplicateVideos(items: List<PhotoItem>): List<PhotoItem> {
        val working = items.map { it.copy(videoDupGroupId = null) }.toMutableList()
        val videoIndices = working.indices.filter { idx ->
            val it = working[idx]
            it.mediaType == MediaType.VIDEO &&
                it.videoAnalyzed &&
                (it.videoHash0 != 0L || it.videoHash1 != 0L || it.videoHash2 != 0L)
        }
        if (videoIndices.size < 2) return working

        val parent = IntArray(videoIndices.size) { it }
        fun find(x: Int): Int {
            var cur = x
            while (parent[cur] != cur) {
                parent[cur] = parent[parent[cur]]
                cur = parent[cur]
            }
            return cur
        }
        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[rb] = ra
        }

        for (i in videoIndices.indices) {
            val a = working[videoIndices[i]]
            for (j in (i + 1) until videoIndices.size) {
                val b = working[videoIndices[j]]
                val maxDur = max(a.durationMs, b.durationMs).coerceAtLeast(1L)
                val durRatio = abs(a.durationMs - b.durationMs).toDouble() / maxDur.toDouble()
                if (durRatio > DUP_DURATION_TOLERANCE) continue

                val meanH = (
                    ImageAnalyzer.hammingDistance(a.videoHash0, b.videoHash0) +
                        ImageAnalyzer.hammingDistance(a.videoHash1, b.videoHash1) +
                        ImageAnalyzer.hammingDistance(a.videoHash2, b.videoHash2)
                    ) / 3.0
                if (meanH <= DUP_MEAN_HAMMING_THRESHOLD) {
                    union(i, j)
                }
            }
        }

        val clusters = HashMap<Int, MutableList<Int>>()
        for (i in videoIndices.indices) {
            clusters.getOrPut(find(i)) { mutableListOf() }.add(videoIndices[i])
        }

        var nextGid = 1
        for (group in clusters.values.filter { it.size >= 2 }) {
            val gid = nextGid++
            for (idx in group) {
                working[idx] = working[idx].copy(videoDupGroupId = gid)
            }
        }
        return working
    }

    suspend fun analyzeVideoFrames(context: Context, item: PhotoItem): VideoFrameAnalysis =
        withContext(Dispatchers.IO) {
            if (item.isSandbox || item.contentUri == null) {
                return@withContext sandboxMockVideoAnalysis(item)
            }

            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, item.contentUri)
                val durMs = item.durationMs.takeIf { it > 0L }
                    ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()
                    ?: 0L
                val fractions = doubleArrayOf(0.10, 0.50, 0.90)
                val hashes = LongArray(3)
                val lumas = FloatArray(3)
                val sharps = FloatArray(3)

                for (i in fractions.indices) {
                    val timeUs = (durMs * 1000.0 * fractions[i]).toLong().coerceAtLeast(0L)
                    val frame = runCatching {
                        retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    }.getOrNull()
                    if (frame != null && !frame.isRecycled) {
                        val scaled = scaleMaxSide(frame, 128)
                        hashes[i] = ImageAnalyzer.computeDHash64(scaled)
                        lumas[i] = computeMeanLuma(scaled)
                        sharps[i] = ImageAnalyzer.computeLaplacianSharpness(scaled)
                        if (scaled !== frame) scaled.recycle()
                        frame.recycle()
                    } else {
                        lumas[i] = 64f
                        sharps[i] = 40f
                    }
                }

                val (isAccidental, reason) = evaluateVideoHealth(durMs, lumas, sharps, hashes)
                VideoFrameAnalysis(
                    hash0 = hashes[0],
                    hash1 = hashes[1],
                    hash2 = hashes[2],
                    isAccidentalClip = isAccidental,
                    accidentalReason = reason
                )
            } catch (_: Throwable) {
                VideoFrameAnalysis(0L, 0L, 0L, false, "")
            } finally {
                runCatching { retriever.release() }
            }
        }

    private fun sandboxMockVideoAnalysis(item: PhotoItem): VideoFrameAnalysis {
        return when {
            item.displayName.contains("口袋") || item.displayName.contains("Pocket") || item.sandboxSceneIndex == 26 -> {
                VideoFrameAnalysis(
                    hash0 = 0x0101_0101_0101_0101L,
                    hash1 = 0x0101_0101_0101_0101L,
                    hash2 = 0x0101_0101_0101_0103L,
                    isAccidentalClip = true,
                    accidentalReason = "画面过暗（疑似口袋误录）"
                )
            }
            item.displayName.contains("海边") || item.sandboxSceneIndex == 24 || item.sandboxSceneIndex == 25 -> {
                VideoFrameAnalysis(
                    hash0 = 0x3C7E_FF81_81FF_7E3CL,
                    hash1 = 0x3C7E_FF81_81FF_7E3EL,
                    hash2 = 0x1C7E_FF81_81FF_7E3CL,
                    isAccidentalClip = false,
                    accidentalReason = ""
                )
            }
            else -> {
                val base = (item.id.hashCode().toLong() * 0x9E3779B9L) or 1L
                VideoFrameAnalysis(base, base xor 0xFFL, base xor 0xF0F0L, false, "")
            }
        }
    }

    private fun scaleMaxSide(src: Bitmap, maxSide: Int): Bitmap {
        val m = max(src.width, src.height)
        if (m <= maxSide || m <= 0) return src
        val ratio = maxSide.toFloat() / m.toFloat()
        val w = (src.width * ratio).toInt().coerceAtLeast(16)
        val h = (src.height * ratio).toInt().coerceAtLeast(16)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    private fun computeMeanLuma(src: Bitmap): Float {
        val pixels = IntArray(src.width * src.height)
        src.getPixels(pixels, 0, src.width, 0, 0, src.width, src.height)
        if (pixels.isEmpty()) return 64f
        var sum = 0.0
        for (c in pixels) {
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            sum += 0.299 * r + 0.587 * g + 0.114 * b
        }
        return (sum / pixels.size).toFloat()
    }
}
