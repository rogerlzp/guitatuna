package com.indiematrix.swipepurge.engine

import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PhotoStatus
import kotlin.math.abs
import kotlin.math.sqrt

data class PreferenceRecommendation(
    val candidates: List<PhotoItem>,
    val basedOnTrashedCount: Int,
    val avgSimilarity: Float,
    val summaryReason: String
)

/**
 * 端侧在线偏好学习引擎（Wave B，纯 Kotlin 零依赖）：
 * - 当用户连续移入回收站 ≥3 张视觉相近照片时，计算 L2 归一化垃圾箱原型质心
 * - 防过拟合：要求来自 ≥2 个不同连拍组或跨度 ≥1 小时（防止删 1 组连拍误推整库）
 * - 护盾 & 留存负反馈：严格排除受保护文档、连拍最佳帧以及与 KEPT/FAVORITE 过于接近的照片
 */
object PreferenceLearner {

    const val MIN_TRASHED_TRIGGERS = 3
    private const val MIN_JUNK_COSINE = 0.84f
    private const val MAX_KEEP_COSINE = 0.86f
    private const val MIN_MARGIN_OVER_KEEP = 0.06f
    private const val MAX_RECOMMENDATIONS = 30
    private const val MIN_TIME_SPAN_MS = 60L * 60L * 1000L

    fun recommendSimilarJunk(
        photos: List<PhotoItem>,
        dismissedIds: Set<String> = emptySet()
    ): PreferenceRecommendation? {
        val seedVersion = photos.firstOrNull {
            it.status == PhotoStatus.TRASHED &&
                !it.isEffectivelyProtected &&
                !it.isBatchCleanBlockedByOcr &&
                (it.embeddingVer == OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT ||
                    it.embeddingVer == OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK) &&
                it.embeddingInt8?.bytes?.size == OnDeviceEmbeddingEngine.EMBEDDING_DIM
        }?.embeddingVer ?: return null
        val trashed = photos.filter {
            it.status == PhotoStatus.TRASHED &&
                !it.isEffectivelyProtected &&
                !it.isBatchCleanBlockedByOcr &&
                it.embeddingVer == seedVersion &&
                it.embeddingInt8?.bytes?.size == OnDeviceEmbeddingEngine.EMBEDDING_DIM
        }
        if (trashed.size < MIN_TRASHED_TRIGGERS) return null

        // Anti-overfit: require diversity across groups or time (unless pure sandbox demo)
        val distinctGroupBuckets = trashed.map { it.similarGroupId ?: it.id.hashCode() }.toSet().size
        val minTs = trashed.minOf { it.dateTimestampMs }
        val maxTs = trashed.maxOf { it.dateTimestampMs }
        val hasTimeDiversity = abs(maxTs - minTs) >= MIN_TIME_SPAN_MS
        val isAllSandbox = trashed.all { it.isSandbox }
        if (distinctGroupBuckets < 2 && !hasTimeDiversity && !isAllSandbox) return null

        val dim = trashed.first().embeddingInt8!!.bytes.size
        val centroid = FloatArray(dim)
        for (item in trashed) {
            val vec = item.embeddingInt8!!.bytes
            if (vec.size != dim) continue
            for (i in 0 until dim) {
                centroid[i] += vec[i].toFloat()
            }
        }
        val centroidBytes = runCatching {
            OnDeviceEmbeddingEngine.quantizeL2ToInt8(centroid, dim)
        }.getOrNull() ?: return null

        val keepVectors = photos.mapNotNull {
            if ((it.status == PhotoStatus.KEPT || it.status == PhotoStatus.FAVORITE) &&
                it.embeddingVer == seedVersion &&
                    it.embeddingInt8?.bytes?.size == dim
            ) it.embeddingInt8.bytes else null
        }

        val scored = ArrayList<Pair<PhotoItem, Float>>()
        for (cand in photos) {
            if (cand.status != PhotoStatus.PENDING) continue
            if (cand.isEffectivelyProtected || cand.isBatchCleanBlockedByOcr || cand.isBestInGroup) continue
            if (dismissedIds.contains(cand.id)) continue
            if (cand.embeddingVer != seedVersion) continue
            val emb = cand.embeddingInt8?.bytes ?: continue
            if (emb.size != dim) continue

            val cosJunk = OnDeviceEmbeddingEngine.cosineSimilarityInt8(emb, centroidBytes)
            if (cosJunk < MIN_JUNK_COSINE) continue

            var maxKeep = 0f
            for (kv in keepVectors) {
                val c = OnDeviceEmbeddingEngine.cosineSimilarityInt8(emb, kv)
                if (c > maxKeep) maxKeep = c
            }
            if (maxKeep >= MAX_KEEP_COSINE) continue
            if (keepVectors.isNotEmpty() && cosJunk < maxKeep + MIN_MARGIN_OVER_KEEP) continue

            scored.add(cand to cosJunk)
        }

        if (scored.size < 2) return null
        val top = scored.sortedByDescending { it.second }.take(MAX_RECOMMENDATIONS)
        val avgSim = top.map { it.second }.average().toFloat()
        return PreferenceRecommendation(
            candidates = top.map { it.first },
            basedOnTrashedCount = trashed.size,
            avgSimilarity = avgSim,
            summaryReason = "与刚清理的 ${trashed.size} 项视觉特征高度一致（平均 ${(avgSim * 100).toInt()}%）"
        )
    }

    /**
     * 离线「以图搜图 / 找相似图」：基于 128 维 Int8 余弦相似度返回 Top-K。
     */
    fun findVisuallySimilar(
        anchor: PhotoItem,
        photos: List<PhotoItem>,
        topK: Int = 20,
        minCosine: Float = 0.72f
    ): List<Pair<PhotoItem, Float>> {
        val anchorBytes = anchor.embeddingInt8?.bytes ?: return emptyList()
        val anchorValidVer = anchor.embeddingVer == OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT ||
            anchor.embeddingVer == OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK
        if (!anchorValidVer || anchorBytes.size != OnDeviceEmbeddingEngine.EMBEDDING_DIM) return emptyList()
        return photos.asSequence()
            .filter {
                it.id != anchor.id &&
                    it.embeddingVer == anchor.embeddingVer &&
                    it.embeddingInt8?.bytes?.size == anchorBytes.size
            }
            .map { it to OnDeviceEmbeddingEngine.cosineSimilarityInt8(anchorBytes, it.embeddingInt8!!.bytes) }
            .filter { it.second >= minCosine }
            .sortedByDescending { it.second }
            .take(topK)
            .toList()
    }
}
