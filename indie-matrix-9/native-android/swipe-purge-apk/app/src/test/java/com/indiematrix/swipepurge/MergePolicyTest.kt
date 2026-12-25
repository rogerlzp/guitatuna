package com.indiematrix.swipepurge

import com.indiematrix.swipepurge.data.MediaIndexEntity
import com.indiematrix.swipepurge.data.MergePolicy
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PhotoStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MergePolicyTest {

    private fun sampleItem(
        id: String = "img_1",
        sizeBytes: Long = 2_000_000L,
        dateModSec: Long = 1000L
    ): PhotoItem = PhotoItem(
        id = id,
        mediaStoreId = 1L,
        contentUri = null,
        displayName = "IMG_1.jpg",
        yearMonth = "2026-12",
        monthLabel = "2026年12月",
        dateFormatted = "2026-12-01 10:00",
        dateTimestampMs = 1000_000L,
        sizeBytes = sizeBytes,
        width = 1080,
        height = 1920,
        relativePath = "DCIM/Camera/",
        isScreenshot = false,
        isSandbox = false,
        dateModifiedSec = dateModSec
    )

    private fun sampleEntity(
        id: String = "img_1",
        sizeBytes: Long = 2_000_000L,
        dateModSec: Long = 1000L,
        status: String = PhotoStatus.KEPT.name,
        systemTrashedAtMs: Long = 0L
    ): MediaIndexEntity = MediaIndexEntity(
        id = id,
        mediaStoreId = 1L,
        mediaType = "IMAGE",
        isSandbox = false,
        dateModifiedSec = dateModSec,
        sizeBytes = sizeBytes,
        durationMs = 0L,
        dHash = 0x1234L,
        dHashHex = "0000000000001234",
        sharpnessScore = 77f,
        qualityScore = 82f,
        isBlurry = false,
        analyzed = true,
        faceSharpness = 66f,
        facePosePenalty = 3f,
        embeddingBlob = byteArrayOf(1, 2, 3),
        embeddingVer = 2,
        status = status,
        systemTrashedAtMs = systemTrashedAtMs,
        updatedAtMs = 5000L
    )

    private fun stubToEntity(item: PhotoItem, now: Long): MediaIndexEntity =
        sampleEntity(id = item.id, sizeBytes = item.sizeBytes, dateModSec = item.dateModifiedSec, status = item.status.name)
            .copy(analyzed = false, dHash = 0L, updatedAtMs = now)

    @Test
    fun unchangedMeta_restoresFullCachedAnalysisAndDecision() {
        val out = MergePolicy.mergeCached(
            item = sampleItem(),
            cached = sampleEntity(status = PhotoStatus.FAVORITE.name),
            isSandbox = false,
            nowMs = 9999L,
            toEntity = ::stubToEntity
        )
        assertNull(out.newEntity)
        assertNull(out.restorePatch)
        assertTrue(out.item.analyzed)
        assertEquals(0x1234L, out.item.dHash)
        assertEquals(66f, out.item.faceSharpness, 0.001f)
        assertEquals(3f, out.item.facePosePenalty, 0.001f)
        assertEquals(2, out.item.embeddingVer)
        assertEquals(PhotoStatus.FAVORITE, out.item.status)
    }

    @Test
    fun changedMeta_dropsStaleAnalysisButPreservesUserStatus() {
        val out = MergePolicy.mergeCached(
            item = sampleItem(sizeBytes = 3_500_000L, dateModSec = 2000L),
            cached = sampleEntity(status = PhotoStatus.KEPT.name),
            isSandbox = false,
            nowMs = 9999L,
            toEntity = ::stubToEntity
        )
        assertFalse(out.item.analyzed)
        assertEquals(0L, out.item.dHash)
        assertEquals(PhotoStatus.KEPT, out.item.status)
    }

    @Test
    fun systemTrashedItemReappearing_resetsToPendingAndKeepsCache() {
        val out = MergePolicy.mergeCached(
            item = sampleItem(),
            cached = sampleEntity(status = PhotoStatus.TRASHED.name, systemTrashedAtMs = 123456L),
            isSandbox = false,
            nowMs = 9999L,
            toEntity = ::stubToEntity
        )
        assertEquals(PhotoStatus.PENDING, out.item.status)
        assertEquals(0L, out.item.systemTrashedAtMs)
        assertTrue(out.item.analyzed)
        assertEquals(0x1234L, out.item.dHash)
        assertNotNull(out.restorePatch)
        assertEquals(PhotoStatus.PENDING.name, out.restorePatch?.status)
    }

    @Test
    fun newRealItem_producesNewEntityWhileSandboxDoesNot() {
        val realOut = MergePolicy.mergeCached(
            item = sampleItem(id = "img_new"),
            cached = null,
            isSandbox = false,
            nowMs = 9999L,
            toEntity = ::stubToEntity
        )
        assertNotNull(realOut.newEntity)
        assertEquals("img_new", realOut.newEntity?.id)

        val sandOut = MergePolicy.mergeCached(
            item = sampleItem(id = "sandbox_01"),
            cached = null,
            isSandbox = true,
            nowMs = 9999L,
            toEntity = ::stubToEntity
        )
        assertNull(sandOut.newEntity)
    }
}
