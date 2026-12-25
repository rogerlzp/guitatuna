package com.indiematrix.swipepurge.engine

import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PhotoStatus
import kotlin.math.abs

data class PreferenceRecommendation(
    val candidates: List<PhotoItem>,
    val basedOnTrashedCount: Int,
    val avgSimilarity: Float,
    val summaryReason: String
)

/**
 * 端侧在线偏好学习引擎（v3.3.0，纯 Kotlin 零依赖）：
 * - 取最近 20 张非受保护 TRASHED 照片计算 L2 归一化垃圾箱原型质心（防历史偏好漂移）
 * - 严格按 embeddingVer 分组隔离，严禁跨模型版本混算余弦相似度
 * - 防过拟合：要求来自 ≥2 个不同连拍组或跨度 ≥1 小时（防止删 1 组连拍误推整库）
 * - 护盾 & 留存负反馈：严格排除受保护文档、连拍最佳帧、原件及与 KEPT/FAVORITE 过于接近的照片
 */
object PreferenceLearner {

    const val MIN_TRASHED_TRIGGERS = 3
    private const val MAX_RECENT_TRASHED_WINDOW = 20
    private const val MAX_RECOMMENDATIONS = 30
    private const val MIN_TIME_SPAN_MS = 60L * 60L * 1000L

    fun recommendSimilarJunk(
        photos: List<PhotoItem>,
        dismissedIds: Set<String> = emptySet()
    ): PreferenceRecommendation? {
        val recentTrashed = photos
            .filter {
                it.status == PhotoStatus.TRASHED &&
                    !it.isProtectedDoc &&
                    it.embeddingVer != 0 &&
                    it.embeddingInt8 != null &&
                    it.embeddingInt8.bytes.isNotEmpty()
            }
            .sortedByDescending { maxOf(it.dateModifiedSec * 1000L, it.dateTimestampMs) }
            .take(MAX_RECENT_TRASHED_WINDOW)

        if (recentTrashed.size < MIN_TRASHED_TRIGGERS) return null

        // Select the largest compatible embedding version bucket (prefer LiteRT v2 on ties)
        val versionEntry = recentTrashed
            .groupBy { it.embeddingVer }
            .entries
            .filter { it.value.size >= MIN_TRASHED_TRIGGERS }
            .maxWithOrNull(
                compareBy<Map.Entry<Int, List<PhotoItem>>> { it.value.size }
                    .thenBy { it.key == OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT }
                    .thenBy { it.key }
            ) ?: return null

        val targetVer = versionEntry.key
        val trashed = versionEntry.value
        val t = EmbeddingThresholds.forVersion(targetVer)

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
        val centroidBytes = OnDeviceEmbeddingEngine.quantizeL2ToInt8(centroid, dim)

        val keepVectors = photos.mapNotNull {
            if ((it.status == PhotoStatus.KEPT || it.status == PhotoStatus.FAVORITE) &&
                it.embeddingVer == targetVer &&
                it.embeddingInt8 != null &&
                it.embeddingInt8.bytes.size == dim
            ) it.embeddingInt8.bytes else null
        }

        val scored = ArrayList<Pair<PhotoItem, Float>>()
        for (cand in photos) {
            if (cand.status != PhotoStatus.PENDING) continue
            if (cand.isProtectedFromBatchTrash) continue
            if (dismissedIds.contains(cand.id)) continue
            if (cand.embeddingVer != targetVer) continue
            val emb = cand.embeddingInt8?.bytes ?: continue
            if (emb.size != dim) continue

            val cosJunk = OnDeviceEmbeddingEngine.cosineSimilarityInt8(emb, centroidBytes)
            if (cosJunk < t.junkMinCosine) continue

            var maxKeep = 0f
            for (kv in keepVectors) {
                val c = OnDeviceEmbeddingEngine.cosineSimilarityInt8(emb, kv)
                if (c > maxKeep) maxKeep = c
            }
            if (maxKeep >= t.keepMaxCosine) continue
            if (keepVectors.isNotEmpty() && cosJunk < maxKeep + t.junkMarginOverKeep) continue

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
     * 离线「以图搜图 / 找相似图」：严格隔离 embeddingVer 后计算 128 维 Int8 余弦相似度返回 Top-K。
     */
    fun findVisuallySimilar(
        anchor: PhotoItem,
        photos: List<PhotoItem>,
        topK: Int = 20,
        minCosine: Float = -1f
    ): List<Pair<PhotoItem, Float>> {
        val anchorBytes = anchor.embeddingInt8?.bytes ?: return emptyList()
        if (anchor.embeddingVer == 0 || anchorBytes.isEmpty()) return emptyList()
        val threshold = if (minCosine < 0f) {
            EmbeddingThresholds.forVersion(anchor.embeddingVer).similarSearchMinCosine
        } else {
            minCosine
        }
        return photos.asSequence()
            .filter {
                it.id != anchor.id &&
                    OnDeviceEmbeddingEngine.areCompatibleEmbeddings(
                        anchor.embeddingVer,
                        anchor.embeddingInt8,
                        it.embeddingVer,
                        it.embeddingInt8
                    )
            }
            .map { it to OnDeviceEmbeddingEngine.cosineSimilarityInt8(anchorBytes, it.embeddingInt8!!.bytes) }
            .filter { it.second >= threshold }
            .sortedByDescending { it.second }
            .take(topK)
            .toList()
    }
}
