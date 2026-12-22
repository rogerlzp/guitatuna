package com.indiematrix.swipepurge.engine

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import com.indiematrix.swipepurge.model.MediaType
import com.indiematrix.swipepurge.model.PhotoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

data class VideoFrameAnalysis(
    val hash0: Long,
    val hash1: Long,
    val hash2: Long,
    val validFrameMask: Int,
    val frameError: String,
    val isAccidentalClip: Boolean,
    val accidentalReason: String
)

data class VideoPairMatch(
    val alignedValidFrames: Int,
    val meanHamming: Double,
    val durationRatio: Double,
    val isConfirmed: Boolean,
    val isCandidate: Boolean
)

/**
 * 视频三帧视觉智能引擎（SP-01 反链式确定性聚类 + SP-02 逐帧有效性治理）：
 * - 采样 10% / 50% / 90% 位置；每个采样点以 `validFrameMask` 位掩码独立标记解码有效性
 * - 失败帧绝不写入假亮度/锐度/零哈希污染比对；有效帧 < 2 时拒绝给出重复或误录判断
 * - 彻底移除 Union-Find 传递闭包，采用按 `id` 排序的确定性 Complete-Linkage 聚类：
 *   - 高置信确认重复组 (`videoDupGroupId`)：时长差 ≤4% 且对齐有效判别帧均距 ≤6.0，可进建议清理
 *   - 宽松相似候选组 (`videoDupCandidateGroupId`)：时长差 ≤8% 且均距 ≤10.0，仅提示人工复核，绝不进批量删
 */
object VideoIntelligenceEngine {

    const val FRAME_BIT_0 = 1
    const val FRAME_BIT_1 = 2
    const val FRAME_BIT_2 = 4
    const val ALL_FRAMES_MASK = FRAME_BIT_0 or FRAME_BIT_1 or FRAME_BIT_2
    const val MIN_ALIGNED_VALID_FRAMES = 2

    const val CONFIRMED_DURATION_TOLERANCE = 0.04
    const val CONFIRMED_MEAN_HAMMING = 6.0
    const val CANDIDATE_DURATION_TOLERANCE = 0.08
    const val CANDIDATE_MEAN_HAMMING = 10.0

    private const val DARK_LUMA_THRESHOLD = 16f
    private const val BLUR_SHARP_THRESHOLD = 12f
    private const val MAX_ACCIDENTAL_BLUR_MS = 35_000L

    private fun isDiscriminativeHash(hash: Long): Boolean = hash.countOneBits() in 1..63

    private fun hashAt(item: PhotoItem, slot: Int): Long = when (slot) {
        0 -> item.videoHash0
        1 -> item.videoHash1
        else -> item.videoHash2
    }

    /**
     * 纯 Kotlin 视频健康度评估（SP-02）：
     * 仅统计 `validFrameMask` 中置位的有效帧；有效帧不足 2 帧时保持不确定 (`false to ""`)。
     */
    fun evaluateVideoHealth(
        durationMs: Long,
        frameLumas: FloatArray,
        frameSharpnesses: FloatArray,
        frameHashes: LongArray,
        validFrameMask: Int = ALL_FRAMES_MASK
    ): Pair<Boolean, String> {
        val validIndices = (0 until minOf(3, frameLumas.size, frameSharpnesses.size, frameHashes.size))
            .filter { i ->
                (validFrameMask and (1 shl i)) != 0 &&
                    frameLumas[i].isFinite() &&
                    frameSharpnesses[i].isFinite()
            }
        if (validIndices.size < MIN_ALIGNED_VALID_FRAMES) return false to ""

        val darkFrames = validIndices.count { frameLumas[it] < DARK_LUMA_THRESHOLD }
        if (darkFrames >= 2) {
            return true to "画面过暗（疑似口袋误录）"
        }

        if (validIndices.all { frameSharpnesses[it] < BLUR_SHARP_THRESHOLD } &&
            durationMs in 1L..MAX_ACCIDENTAL_BLUR_MS
        ) {
            return true to "全程严重模糊短片段"
        }

        if (durationMs >= 6_000L) {
            val hashValid = validIndices.filter { isDiscriminativeHash(frameHashes[it]) }
            if (hashValid.size >= MIN_ALIGNED_VALID_FRAMES) {
                var maxPair = 0
                for (a in hashValid.indices) {
                    for (b in (a + 1) until hashValid.size) {
                        val d = ImageAnalyzer.hammingDistance(frameHashes[hashValid[a]], frameHashes[hashValid[b]])
                        if (d > maxPair) maxPair = d
                    }
                }
                val meanValidLuma = validIndices.map { frameLumas[it].toDouble() }.average()
                if (maxPair <= 2 && meanValidLuma < 32.0) {
                    return true to "暗场几乎静止（疑似误触）"
                }
            }
        }
        return false to ""
    }

    /**
     * 纯 Kotlin 对齐有效帧成对匹配（SP-01 + SP-02）：
     * 只对比双方在同一采样位置均有效且具备判别力（非全 0 / 非全 1）的帧。
     */
    fun computeAlignedVideoMatch(a: PhotoItem, b: PhotoItem): VideoPairMatch? {
        if (a.durationMs <= 0L || b.durationMs <= 0L) return null
        val commonMask = a.validFrameMask and b.validFrameMask
        if (commonMask.countOneBits() < MIN_ALIGNED_VALID_FRAMES) return null

        var alignedCount = 0
        var distSum = 0
        for (slot in 0 until 3) {
            val bit = 1 shl slot
            if ((commonMask and bit) == 0) continue
            val ha = hashAt(a, slot)
            val hb = hashAt(b, slot)
            if (!isDiscriminativeHash(ha) || !isDiscriminativeHash(hb)) continue
            distSum += ImageAnalyzer.hammingDistance(ha, hb)
            alignedCount++
        }
        if (alignedCount < MIN_ALIGNED_VALID_FRAMES) return null

        val meanH = distSum.toDouble() / alignedCount.toDouble()
        val maxDur = max(a.durationMs, b.durationMs).toDouble()
        val durRatio = abs(a.durationMs - b.durationMs).toDouble() / maxDur

        val confirmed = durRatio <= CONFIRMED_DURATION_TOLERANCE && meanH <= CONFIRMED_MEAN_HAMMING
        val candidate = durRatio <= CANDIDATE_DURATION_TOLERANCE && meanH <= CANDIDATE_MEAN_HAMMING
        return VideoPairMatch(
            alignedValidFrames = alignedCount,
            meanHamming = meanH,
            durationRatio = durRatio,
            isConfirmed = confirmed,
            isCandidate = candidate
        )
    }

    /**
     * 选出视频组内建议保留的主原件（优先 DCIM/Camera -> 更高像素面积 -> 更大体积 -> 最早 id）。
     */
    fun pickCanonicalVideo(group: List<PhotoItem>): PhotoItem {
        return group.maxWith(
            compareBy<PhotoItem> {
                val p = it.relativePath.lowercase(Locale.ROOT)
                when {
                    p.contains("dcim/camera") -> 3
                    p.contains("weixin") || p.contains("wechat") || p.contains("download") -> 1
                    else -> 2
                }
            }
                .thenBy { it.width.toLong() * it.height.toLong() }
                .thenBy { it.sizeBytes }
                .thenByDescending { it.id }
        )
    }

    /**
     * 确定性反链式视频重复聚类（SP-01）：
     * 1. 输入按 `id` 字典序规范化，保证扫描顺序打乱后结果完全一致；
     * 2. Complete-Linkage：新视频必须与簇内**所有**既有成员满足阈值才允许入簇，彻底阻断 A~B~C 链式串联；
     * 3. 拆分「高置信确认重复 (`videoDupGroupId`)」与「视觉相似候选 (`videoDupCandidateGroupId`)」。
     */
    fun groupVisualDuplicateVideos(items: List<PhotoItem>): List<PhotoItem> {
        val working = items.map {
            it.copy(
                videoDupGroupId = null,
                videoDupCandidateGroupId = null,
                videoDupConfidence = ""
            )
        }.toMutableList()

        val eligibleIndices = working.indices
            .filter { idx ->
                val it = working[idx]
                it.mediaType == MediaType.VIDEO &&
                    it.videoAnalyzed &&
                    it.durationMs > 0L &&
                    it.validFrameMask.countOneBits() >= MIN_ALIGNED_VALID_FRAMES
            }
            .sortedBy { working[it].id }

        if (eligibleIndices.size < 2) return working

        val confirmedGroups = buildCompleteLinkageGroups(
            working = working,
            candidates = eligibleIndices,
            predicate = { match -> match.isConfirmed }
        )
        val assignedToConfirmed = confirmedGroups.flatten().toHashSet()

        val sortedConfirmed = confirmedGroups.sortedBy { group ->
            pickCanonicalVideo(group.map { working[it] }).id
        }
        var confirmedGid = 1
        for (group in sortedConfirmed) {
            val gid = confirmedGid++
            val canonical = pickCanonicalVideo(group.map { working[it] })
            for (idx in group) {
                val item = working[idx]
                val evidence = if (item.id == canonical.id) {
                    "确认重复原件 · 组 #$gid"
                } else {
                    val match = computeAlignedVideoMatch(item, canonical)
                    if (match != null) {
                        String.format(
                            Locale.US,
                            "确认重复 · %d/3帧 均距%.1f 时长差%.1f%%",
                            match.alignedValidFrames,
                            match.meanHamming,
                            match.durationRatio * 100.0
                        )
                    } else {
                        "确认重复 · 组 #$gid"
                    }
                }
                working[idx] = item.copy(
                    videoDupGroupId = gid,
                    videoDupConfidence = evidence
                )
            }
        }

        val remaining = eligibleIndices.filterNot { assignedToConfirmed.contains(it) }
        if (remaining.size >= 2) {
            val candidateGroups = buildCompleteLinkageGroups(
                working = working,
                candidates = remaining,
                predicate = { match -> match.isCandidate }
            ).sortedBy { group ->
                working[group.minBy { working[it].id }].id
            }

            var candidateGid = 1
            for (group in candidateGroups) {
                val gid = candidateGid++
                val anchor = working[group.first()]
                for (idx in group) {
                    val item = working[idx]
                    val match = if (item.id == anchor.id) null else computeAlignedVideoMatch(item, anchor)
                    val evidence = if (match != null) {
                        String.format(
                            Locale.US,
                            "视觉相似候选（需复核） · %d/3帧 均距%.1f",
                            match.alignedValidFrames,
                            match.meanHamming
                        )
                    } else {
                        "视觉相似候选（需复核） · 组 #$gid"
                    }
                    working[idx] = item.copy(
                        videoDupCandidateGroupId = gid,
                        videoDupConfidence = evidence
                    )
                }
            }
        }

        return working
    }

    private fun buildCompleteLinkageGroups(
        working: List<PhotoItem>,
        candidates: List<Int>,
        predicate: (VideoPairMatch) -> Boolean
    ): List<List<Int>> {
        val groups = ArrayList<MutableList<Int>>()
        for (idx in candidates) {
            val item = working[idx]
            var bestGroup: MutableList<Int>? = null
            var bestMeanH = Double.MAX_VALUE
            var bestGroupAnchorId = ""

            for (group in groups) {
                var allMatch = true
                var sumMeanH = 0.0
                for (memberIdx in group) {
                    val m = computeAlignedVideoMatch(item, working[memberIdx])
                    if (m == null || !predicate(m)) {
                        allMatch = false
                        break
                    }
                    sumMeanH += m.meanHamming
                }
                if (!allMatch) continue

                val avgH = sumMeanH / group.size.toDouble()
                val anchorId = working[group.first()].id
                if (avgH < bestMeanH - 1e-6 || (abs(avgH - bestMeanH) <= 1e-6 && anchorId < bestGroupAnchorId)) {
                    bestMeanH = avgH
                    bestGroup = group
                    bestGroupAnchorId = anchorId
                }
            }

            if (bestGroup != null) {
                bestGroup.add(idx)
            } else {
                groups.add(mutableListOf(idx))
            }
        }
        return groups.filter { it.size >= 2 }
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

                if (durMs <= 0L) {
                    return@withContext VideoFrameAnalysis(
                        hash0 = 0L,
                        hash1 = 0L,
                        hash2 = 0L,
                        validFrameMask = 0,
                        frameError = "ZERO_DURATION",
                        isAccidentalClip = false,
                        accidentalReason = ""
                    )
                }

                val fractions = doubleArrayOf(0.10, 0.50, 0.90)
                val hashes = LongArray(3)
                val lumas = FloatArray(3) { Float.NaN }
                val sharps = FloatArray(3) { Float.NaN }
                var validMask = 0

                for (i in fractions.indices) {
                    val timeUs = (durMs * 1000.0 * fractions[i]).toLong().coerceAtLeast(0L)
                    val frame = runCatching {
                        retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    }.getOrNull()
                    if (frame != null && !frame.isRecycled && frame.width >= 8 && frame.height >= 8) {
                        val scaled = scaleMaxSide(frame, 128)
                        try {
                            hashes[i] = ImageAnalyzer.computeDHash64(scaled)
                            lumas[i] = computeMeanLuma(scaled)
                            sharps[i] = ImageAnalyzer.computeLaplacianSharpness(scaled)
                            validMask = validMask or (1 shl i)
                        } finally {
                            if (scaled !== frame && !scaled.isRecycled) scaled.recycle()
                            if (!frame.isRecycled) frame.recycle()
                        }
                    }
                }

                val validCount = validMask.countOneBits()
                val frameError = when {
                    validCount == 0 -> "DECODE_FAILED"
                    validCount < MIN_ALIGNED_VALID_FRAMES -> "INSUFFICIENT_FRAMES"
                    else -> ""
                }
                val (isAccidental, reason) = evaluateVideoHealth(durMs, lumas, sharps, hashes, validMask)
                VideoFrameAnalysis(
                    hash0 = hashes[0],
                    hash1 = hashes[1],
                    hash2 = hashes[2],
                    validFrameMask = validMask,
                    frameError = frameError,
                    isAccidentalClip = isAccidental,
                    accidentalReason = reason
                )
            } catch (_: SecurityException) {
                VideoFrameAnalysis(0L, 0L, 0L, 0, "PERMISSION_DENIED", false, "")
            } catch (_: Throwable) {
                VideoFrameAnalysis(0L, 0L, 0L, 0, "MEDIA_ERROR", false, "")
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
                    validFrameMask = ALL_FRAMES_MASK,
                    frameError = "",
                    isAccidentalClip = true,
                    accidentalReason = "画面过暗（疑似口袋误录）"
                )
            }
            item.displayName.contains("海边") || item.sandboxSceneIndex == 24 || item.sandboxSceneIndex == 25 -> {
                VideoFrameAnalysis(
                    hash0 = 0x3C7E_FF81_81FF_7E3CL,
                    hash1 = 0x3C7E_FF81_81FF_7E3EL,
                    hash2 = 0x1C7E_FF81_81FF_7E3CL,
                    validFrameMask = ALL_FRAMES_MASK,
                    frameError = "",
                    isAccidentalClip = false,
                    accidentalReason = ""
                )
            }
            else -> {
                val base = (item.id.hashCode().toLong() * 0x9E3779B9L) or 1L
                VideoFrameAnalysis(base, base xor 0xFFL, base xor 0xF0F0L, ALL_FRAMES_MASK, "", false, "")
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
        if (pixels.isEmpty()) return Float.NaN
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
