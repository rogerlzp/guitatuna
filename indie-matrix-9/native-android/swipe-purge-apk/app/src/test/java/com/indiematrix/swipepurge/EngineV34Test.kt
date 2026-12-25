package com.indiematrix.swipepurge

import com.indiematrix.swipepurge.engine.EmbeddingThresholds
import com.indiematrix.swipepurge.engine.ImageAnalyzer
import com.indiematrix.swipepurge.engine.OnDeviceEmbeddingEngine
import com.indiematrix.swipepurge.model.MediaType
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PhotoStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineV34Test {

    @Test
    fun isSemanticBurstMatch_nullCosine_usesHammingOnly() {
        assertTrue(ImageAnalyzer.isSemanticBurstMatch(10, null, 2))
        assertFalse(ImageAnalyzer.isSemanticBurstMatch(11, null, 2))
    }

    @Test
    fun isSemanticBurstMatch_hybridPath_boundary() {
        val ver = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT
        assertTrue(ImageAnalyzer.isSemanticBurstMatch(10, 0.80f, ver))
        assertFalse(ImageAnalyzer.isSemanticBurstMatch(10, 0.79f, ver))
    }

    @Test
    fun isSemanticBurstMatch_rescuePath_boundary() {
        val ver = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT
        assertTrue(ImageAnalyzer.isSemanticBurstMatch(18, 0.90f, ver))
        assertFalse(ImageAnalyzer.isSemanticBurstMatch(19, 0.90f, ver))
    }

    @Test
    fun embeddingThresholds_forVersion_returnsConsistentDefaults() {
        val v2 = EmbeddingThresholds.forVersion(2)
        val v1 = EmbeddingThresholds.forVersion(1)
        val vNeg = EmbeddingThresholds.forVersion(-1)
        val v0 = EmbeddingThresholds.forVersion(0)
        assertNotNull(v2)
        assertEquals(v2.hybridMaxHamming, ImageAnalyzer.SIMILAR_HAMMING_THRESHOLD)
        assertEquals(v2, v1)
        assertEquals(v2, vNeg)
        assertEquals(v2, v0)
    }

    private fun burstItem(
        id: String,
        tsMs: Long,
        dHash: Long
    ): PhotoItem = PhotoItem(
        id = id,
        mediaStoreId = null,
        contentUri = null,
        displayName = id,
        yearMonth = "2026-12",
        monthLabel = "2026年12月",
        dateFormatted = "2026-12-24",
        dateTimestampMs = tsMs,
        sizeBytes = 2_000_000L,
        width = 1080,
        height = 1920,
        relativePath = "DCIM/Camera/",
        isScreenshot = false,
        isSandbox = true,
        mediaType = MediaType.IMAGE,
        analyzed = true,
        dHash = dHash,
        sharpnessScore = 50f,
        qualityScore = 50f,
        status = PhotoStatus.PENDING
    )

    @Test
    fun applyClusterSnapshot_preservesGroupBetweenNonReclusterReads() {
        val ts = 1_735_000_000_000L
        val hashA = 0b1010_1111_0000_1100L
        val hashB = 0b1010_1111_0000_1101L
        val working = mutableListOf(
            burstItem("a", ts, hashA),
            burstItem("b", ts + 1000L, hashB),
            burstItem("c", ts + 60_000L, 0b1111_0000_1111_0000L)
        )
        val clustered = ImageAnalyzer.clusterSimilarBursts(working)
        ImageAnalyzer.applyClusterSnapshot(working, clustered)

        val groupIdAfterCluster = working[0].similarGroupId
        assertNotNull(groupIdAfterCluster)
        assertTrue(working[0].isBestInGroup || working[1].isBestInGroup)

        // Simulate Phase A chunk without recluster: only mutate a non-cluster field on item 0
        working[0] = working[0].copy(sharpnessScore = 99f)

        val snapshotWithoutRecluster = working.toList()
        assertEquals(groupIdAfterCluster, snapshotWithoutRecluster[0].similarGroupId)
        assertEquals(working[1].similarGroupId, snapshotWithoutRecluster[1].similarGroupId)
        assertEquals(working[1].isBestInGroup, snapshotWithoutRecluster[1].isBestInGroup)
    }
}