package com.indiematrix.swipepurge.engine

import android.content.Context
import android.graphics.Bitmap
import com.indiematrix.swipepurge.model.PhotoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

/**
 * 端侧原生 Kotlin 计算机视觉分拣引擎 (`ImageAnalyzer.kt`)：
 * 1. 提取 9×8 灰度像素矩阵计算 64-bit dHash (Difference Hash) 感知哈希
 * 2. 汉明距离 <= 10 自动聚合为「👯 连拍相似组」，并在组内选出拉普拉斯边缘最清晰的「👑 最佳推荐保留照」
 * 3. 计算 3×3 拉普拉斯边缘二阶导数清晰度评分，精准识别「🌫️ 疑似手抖模糊照」
 */
object ImageAnalyzer {

    const val SIMILAR_HAMMING_THRESHOLD = 10
    const val BLURRY_SHARPNESS_THRESHOLD = 18.0f

    suspend fun analyzePhotos(
        context: Context,
        rawPhotos: List<PhotoItem>,
        onProgress: (analyzed: Int, total: Int) -> Unit = { _, _ -> }
    ): List<PhotoItem> = withContext(Dispatchers.Default) {
        if (rawPhotos.isEmpty()) return@withContext emptyList()

        val total = rawPhotos.size
        val step1List = ArrayList<PhotoItem>(total)

        rawPhotos.forEachIndexed { idx, item ->
            val sampleBmp = MediaStoreScanner.loadBitmapForPhoto(
                context = context,
                photo = item,
                targetMaxSide = 256
            )

            val (dHash, sharpness) = if (sampleBmp != null && !sampleBmp.isRecycled) {
                val hash = computeDHash64(sampleBmp)
                val sharp = computeLaplacianSharpness(sampleBmp)
                hash to sharp
            } else {
                // Deterministic fallback if unreadable corrupted file
                (item.id.hashCode().toLong() * 2654435761L) to 42f
            }

            val hexStr = java.lang.Long.toUnsignedString(dHash, 16).padStart(16, '0')
            // Flat UI screenshots often have large solid white areas; exclude screenshots from camera-shake blur tag
            val isBlurry = !item.isScreenshot && sharpness < BLURRY_SHARPNESS_THRESHOLD

            step1List.add(
                item.copy(
                    dHash = dHash,
                    dHashHex = hexStr,
                    sharpnessScore = sharpness,
                    isBlurry = isBlurry
                )
            )
            onProgress(idx + 1, total)
        }

        clusterSimilarBursts(step1List)
    }

    /**
     * 64-bit dHash 感知哈希：
     * 缩放为 9×8 像素 -> ITU-R BT.601 亮度灰度 -> 比较同行相邻 8 对像素梯度生成 64 位指纹
     */
    fun computeDHash64(source: Bitmap): Long {
        val scaled = if (source.width == 9 && source.height == 8) {
            source
        } else {
            Bitmap.createScaledBitmap(source, 9, 8, true)
        }

        val pixels = IntArray(9 * 8)
        scaled.getPixels(pixels, 0, 9, 0, 0, 9, 8)
        if (scaled !== source) {
            scaled.recycle()
        }

        val luma = FloatArray(9 * 8)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            luma[i] = 0.299f * r + 0.587f * g + 0.114f * b
        }

        var hash = 0L
        var bitIndex = 0
        for (row in 0 until 8) {
            val rowOffset = row * 9
            for (col in 0 until 8) {
                if (luma[rowOffset + col] > luma[rowOffset + col + 1]) {
                    hash = hash or (1L shl bitIndex)
                }
                bitIndex++
            }
        }
        return hash
    }

    /**
     * 64-bit 汉明距离：统计异或结果的置位比特数 (0..64)
     */
    fun hammingDistance(hashA: Long, hashB: Long): Int {
        return (hashA xor hashB).countOneBits()
    }

    /**
     * 拉普拉斯算子 (3×3 Laplacian Kernel [0,1,0; 1,-4,1; 0,1,0]) 边缘方差清晰度评分 (0..100)
     */
    fun computeLaplacianSharpness(source: Bitmap): Float {
        val side = 128
        val scaled = if (source.width == side && source.height == side) {
            source
        } else {
            Bitmap.createScaledBitmap(source, side, side, true)
        }

        val pixels = IntArray(side * side)
        scaled.getPixels(pixels, 0, side, 0, 0, side, side)
        if (scaled !== source) {
            scaled.recycle()
        }

        val gray = FloatArray(side * side)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            gray[i] = 0.299f * r + 0.587f * g + 0.114f * b
        }

        var sum = 0.0
        var sumSq = 0.0
        var count = 0
        for (y in 1 until (side - 1)) {
            val row = y * side
            for (x in 1 until (side - 1)) {
                val center = gray[row + x]
                val lap = gray[row - side + x] +
                    gray[row + side + x] +
                    gray[row + x - 1] +
                    gray[row + x + 1] -
                    4f * center
                val v = lap.toDouble()
                sum += v
                sumSq += v * v
                count++
            }
        }

        if (count == 0) return 50f
        val mean = sum / count
        val variance = (sumSq / count - mean * mean).coerceAtLeast(0.0)
        // Map Laplacian standard deviation onto intuitive 1..99 sharpness index
        return (sqrt(variance).toFloat() * 1.65f).coerceIn(1.0f, 99.5f)
    }

    /**
     * 使用并查集将汉明距离 <= 10 的近似/连拍照片聚合为「👯 连拍相似组」
     */
    private fun clusterSimilarBursts(items: List<PhotoItem>): List<PhotoItem> {
        val n = items.size
        if (n < 2) return items

        val parent = IntArray(n) { it }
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

        for (i in 0 until n) {
            // Skip clustering pure flat zero-gradient frames against everything
            val bitsI = items[i].dHash.countOneBits()
            if (bitsI == 0 || bitsI == 64) continue

            for (j in (i + 1) until n) {
                val bitsJ = items[j].dHash.countOneBits()
                if (bitsJ == 0 || bitsJ == 64) continue

                // Group photos within the same month or nearby capture sequence when Hamming <= 10
                if (items[i].yearMonth == items[j].yearMonth) {
                    val dist = hammingDistance(items[i].dHash, items[j].dHash)
                    if (dist <= SIMILAR_HAMMING_THRESHOLD) {
                        union(i, j)
                    }
                }
            }
        }

        val clusters = HashMap<Int, MutableList<Int>>()
        for (i in 0 until n) {
            clusters.getOrPut(find(i)) { mutableListOf() }.add(i)
        }

        val updated = items.toMutableList()
        var nextGroupId = 1

        // Sort multi-photo groups by most recent capture timestamp
        val multiGroups = clusters.values
            .filter { it.size >= 2 }
            .sortedByDescending { indices -> indices.maxOf { items[it].dateTimestampMs } }

        for (indices in multiGroups) {
            val gid = nextGroupId++
            val bestIdx = indices.maxWithOrNull(
                compareBy<Int> { items[it].sharpnessScore }
                    .thenBy { items[it].sizeBytes }
            ) ?: indices.first()
            val bestHash = items[bestIdx].dHash

            for (idx in indices) {
                val dist = hammingDistance(items[idx].dHash, bestHash)
                updated[idx] = updated[idx].copy(
                    similarGroupId = gid,
                    similarGroupSize = indices.size,
                    hammingToBest = dist,
                    isBestInGroup = (idx == bestIdx)
                )
            }
        }

        return updated
    }
}
