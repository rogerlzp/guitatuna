package com.indiematrix.swipepurge.engine

import kotlin.math.abs

enum class CalibLabel { BURST, NOT_BURST }

enum class CalibPairKind { POSITIVE, HARD_NEGATIVE, EASY_NEGATIVE }

data class CalibImage(
    val groupId: Int,
    val label: CalibLabel,
    val index: Int,
    val dHash: Long,
    val timestampMs: Long,
    val timestampSource: String = "none",
    val embV2: ByteArray? = null,
    val embV2Ver: Int = 0,
    val embFallback: ByteArray? = null,
    val width: Int = 0,
    val height: Int = 0
)

data class CalibPair(
    val kind: CalibPairKind,
    val hamming: Int,
    val cosV2: Float?,
    val cosFallback: Float?,
    val deltaMs: Long,
    val predictedMerge: Boolean
)

data class CalibSummary(
    val positives: Int,
    val hardNegatives: Int,
    val easyNegatives: Int,
    val recall: Float,
    val hardFalseMergeRate: Float,
    val easyFalseMergeRate: Float
)

object CalibrationMath {
    const val MAX_EASY_NEGATIVE_PAIRS = 2000

    fun buildPairs(images: List<CalibImage>): List<CalibPair> {
        val groups = images.groupBy { it.groupId }.toSortedMap()
        val pairs = ArrayList<CalibPair>()
        val burstFirst = ArrayList<CalibImage>()

        for ((_, members) in groups) {
            if (members.isEmpty()) continue
            if (members.first().label == CalibLabel.BURST) {
                burstFirst.add(members.first())
            }
            val kind = when (members.first().label) {
                CalibLabel.BURST -> CalibPairKind.POSITIVE
                CalibLabel.NOT_BURST -> CalibPairKind.HARD_NEGATIVE
            }
            for (i in members.indices) {
                for (j in i + 1 until members.size) {
                    pairs.add(makePair(kind, members[i], members[j]))
                }
            }
        }

        var easyCount = 0
        for (i in burstFirst.indices) {
            for (j in i + 1 until burstFirst.size) {
                if (easyCount >= MAX_EASY_NEGATIVE_PAIRS) return pairs
                pairs.add(makePair(CalibPairKind.EASY_NEGATIVE, burstFirst[i], burstFirst[j]))
                easyCount++
            }
        }
        return pairs
    }

    private fun makePair(kind: CalibPairKind, a: CalibImage, b: CalibImage): CalibPair {
        val hamming = ImageAnalyzer.hammingDistance(a.dHash, b.dHash)
        val aV2 = a.embV2
        val bV2 = b.embV2
        val cosV2 = if (
            aV2 != null && bV2 != null &&
            a.embV2Ver != 0 && a.embV2Ver == b.embV2Ver &&
            aV2.isNotEmpty() && aV2.size == bV2.size
        ) {
            OnDeviceEmbeddingEngine.cosineSimilarityInt8(aV2, bV2)
        } else {
            null
        }
        val aFb = a.embFallback
        val bFb = b.embFallback
        val cosFallback = if (aFb != null && bFb != null && aFb.isNotEmpty() && aFb.size == bFb.size) {
            OnDeviceEmbeddingEngine.cosineSimilarityInt8(aFb, bFb)
        } else {
            null
        }
        val deltaMs = if (a.timestampMs > 0L && b.timestampMs > 0L) {
            abs(a.timestampMs - b.timestampMs)
        } else {
            -1L
        }
        val predictedMerge = if (cosV2 != null) {
            ImageAnalyzer.isSemanticBurstMatch(hamming, cosV2, a.embV2Ver)
        } else {
            ImageAnalyzer.isSemanticBurstMatch(hamming, null, 0)
        }
        return CalibPair(kind, hamming, cosV2, cosFallback, deltaMs, predictedMerge)
    }

    fun evaluate(pairs: List<CalibPair>): CalibSummary {
        var positives = 0
        var hardNegatives = 0
        var easyNegatives = 0
        var hits = 0
        var hardFalseMerges = 0
        var easyFalseMerges = 0
        for (pair in pairs) {
            when (pair.kind) {
                CalibPairKind.POSITIVE -> {
                    positives++
                    if (pair.predictedMerge) hits++
                }
                CalibPairKind.HARD_NEGATIVE -> {
                    hardNegatives++
                    if (pair.predictedMerge) hardFalseMerges++
                }
                CalibPairKind.EASY_NEGATIVE -> {
                    easyNegatives++
                    if (pair.predictedMerge) easyFalseMerges++
                }
            }
        }
        return CalibSummary(
            positives = positives,
            hardNegatives = hardNegatives,
            easyNegatives = easyNegatives,
            recall = if (positives == 0) 0f else hits.toFloat() / positives.toFloat(),
            hardFalseMergeRate = if (hardNegatives == 0) 0f else hardFalseMerges.toFloat() / hardNegatives.toFloat(),
            easyFalseMergeRate = if (easyNegatives == 0) 0f else easyFalseMerges.toFloat() / easyNegatives.toFloat()
        )
    }
}
