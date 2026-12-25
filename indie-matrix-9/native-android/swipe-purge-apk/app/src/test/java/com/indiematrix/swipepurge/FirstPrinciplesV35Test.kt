package com.indiematrix.swipepurge

import com.indiematrix.swipepurge.engine.GalleryCandidateSelector
import com.indiematrix.swipepurge.engine.ImageAnalyzer
import com.indiematrix.swipepurge.engine.MediaStoreScanner
import com.indiematrix.swipepurge.engine.RawCursorRow
import com.indiematrix.swipepurge.engine.VideoCompressor
import com.indiematrix.swipepurge.model.MediaType
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PhotoStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class FirstPrinciplesV35Test {

    private fun makePhoto(
        id: String,
        displayName: String = "DCIM_$id.jpg",
        mediaType: MediaType = MediaType.IMAGE,
        isScreenshot: Boolean = false,
        isSuspectedDocPhoto: Boolean = false,
        ocrAnalyzed: Boolean = false,
        isProtectedDoc: Boolean = false,
        compressedSizeBytes: Long = 0L,
        compressedOutputUri: String = "",
        timestampMs: Long = 1_700_000_000_000L,
        status: PhotoStatus = PhotoStatus.PENDING
    ): PhotoItem = PhotoItem(
        id = id,
        mediaStoreId = 1L,
        contentUri = null,
        displayName = displayName,
        yearMonth = "2024-03",
        monthLabel = "2024年03月",
        dateFormatted = "2024-03-01 12:00",
        dateTimestampMs = timestampMs,
        sizeBytes = 4_200_000L,
        width = 1080,
        height = 1920,
        relativePath = "DCIM/Camera/",
        isScreenshot = isScreenshot,
        isSandbox = false,
        mediaType = mediaType,
        ocrAnalyzed = ocrAnalyzed,
        isProtectedDoc = isProtectedDoc,
        compressedSizeBytes = compressedSizeBytes,
        compressedOutputUri = compressedOutputUri,
        status = status,
        isSuspectedDocPhoto = isSuspectedDocPhoto
    )

    @Test
    fun galleryCandidateSelector_keepsCrossYearDuplicatePairsAndLargestOldVideos() {
        // 100 images descending by date; indices 90 & 95 are old exact-size duplicates (12 MB each)
        val imageRows = (0 until 100).map { idx ->
            val size = if (idx == 90 || idx == 95) 12_000_000L else (1_000_000L + idx * 100L)
            RawCursorRow(index = idx, mediaId = idx.toLong(), sizeBytes = size, timestampMs = 1_000_000L - idx)
        }
        val pickedImages = GalleryCandidateSelector.selectOptimalImageIndices(imageRows, maxCount = 20)
        assertEquals(20, pickedImages.size)
        assertTrue("Old duplicate index 90 must be selected", 90 in pickedImages)
        assertTrue("Old duplicate index 95 must be selected", 95 in pickedImages)

        // 50 videos descending by date; index 49 is oldest but largest 4K clip (2 GB)
        val videoRows = (0 until 50).map { idx ->
            val size = if (idx == 49) 2_000_000_000L else (20_000_000L + idx * 1000L)
            RawCursorRow(index = idx, mediaId = idx.toLong(), sizeBytes = size, timestampMs = 2_000_000L - idx)
        }
        val pickedVideos = GalleryCandidateSelector.selectOptimalVideoIndices(videoRows, maxCount = 10)
        assertEquals(10, pickedVideos.size)
        assertTrue("Oldest largest 4K video index 49 must be selected", 49 in pickedVideos)
    }

    @Test
    fun photoItem_batchTrashGuardsAndAlreadySlimmedVideo() {
        val unscannedShot = makePhoto("s1", isScreenshot = true, ocrAnalyzed = false)
        assertTrue(unscannedShot.requiresOcrBeforeBatchTrash)
        assertFalse(unscannedShot.isEligibleForOneTapBatchTrash)

        val scannedSafeShot = unscannedShot.copy(ocrAnalyzed = true, isProtectedDoc = false)
        assertFalse(scannedSafeShot.requiresOcrBeforeBatchTrash)
        assertTrue(scannedSafeShot.isEligibleForOneTapBatchTrash)

        val scannedProtectedShot = unscannedShot.copy(ocrAnalyzed = true, isProtectedDoc = true)
        assertFalse(scannedProtectedShot.isEligibleForOneTapBatchTrash)

        val unscannedDocPhoto = makePhoto("d1", isScreenshot = false, isSuspectedDocPhoto = true, ocrAnalyzed = false)
        assertTrue(unscannedDocPhoto.requiresOcrBeforeBatchTrash)
        assertFalse(unscannedDocPhoto.isEligibleForOneTapBatchTrash)

        assertTrue(makePhoto("v1", displayName = "VID_2024_1080p.mp4", mediaType = MediaType.VIDEO).isAlreadySlimmedVideo)
        assertTrue(makePhoto("v2", displayName = "VID_2024_720P.MP4", mediaType = MediaType.VIDEO).isAlreadySlimmedVideo)
        assertTrue(makePhoto("v3", displayName = "VID_orig.mp4", mediaType = MediaType.VIDEO, compressedSizeBytes = 5_000_000L).isAlreadySlimmedVideo)
        assertFalse(makePhoto("v4", displayName = "VID_raw.mp4", mediaType = MediaType.VIDEO).isAlreadySlimmedVideo)
    }

    @Test
    fun documentHeuristic_distinguishesPaperTextFromColorfulLandscape() {
        // 100 pixels: 75% bright low-sat paper, 15% dark ink, 10% neutral mid-tone
        val docLuma = FloatArray(100) { i ->
            when {
                i < 75 -> 225f
                i < 90 -> 45f
                else -> 130f
            }
        }
        val docSat = FloatArray(100) { 0.04f }
        assertTrue(ImageAnalyzer.isLikelyDocumentLumaAndSat(docLuma, docSat))

        // Vivid outdoor landscape
        val sceneLuma = FloatArray(100) { i -> if (i < 50) 150f else 110f }
        val sceneSat = FloatArray(100) { 0.55f }
        assertFalse(ImageAnalyzer.isLikelyDocumentLumaAndSat(sceneLuma, sceneSat))
    }

    @Test
    fun videoTranscodePlan_handlesHdrAndHevcSafely() {
        // HDR (PQ=6) without HEVC hardware encoder -> refuse to avoid washed-out colors
        val hdrNoHw = VideoCompressor.planVideoTranscode("video/hevc", colorTransfer = 6, hasHevcHardwareEncoder = false)
        assertFalse(hdrNoHw.allowTranscode)
        assertTrue(hdrNoHw.rejectReason.contains("HDR"))

        // HDR (HLG=7) with HEVC hardware encoder -> keep H.265 with no H.264 fallback
        val hdrWithHw = VideoCompressor.planVideoTranscode("video/hevc", colorTransfer = 7, hasHevcHardwareEncoder = true)
        assertTrue(hdrWithHw.allowTranscode)
        assertEquals("video/hevc", hdrWithHw.preferredMimeType)
        assertNull(hdrWithHw.fallbackMimeType)

        // SDR HEVC with HEVC hardware encoder -> prefer H.265, allow H.264 fallback
        val sdrHevc = VideoCompressor.planVideoTranscode("video/hevc", colorTransfer = 3, hasHevcHardwareEncoder = true)
        assertTrue(sdrHevc.allowTranscode)
        assertEquals("video/hevc", sdrHevc.preferredMimeType)
        assertEquals("video/avc", sdrHevc.fallbackMimeType)
        assertNotNull(sdrHevc.fallbackMimeType)

        // Plain H.264 SDR video -> H.264
        val sdrAvc = VideoCompressor.planVideoTranscode("video/avc", colorTransfer = 3, hasHevcHardwareEncoder = true)
        assertTrue(sdrAvc.allowTranscode)
        assertEquals("video/avc", sdrAvc.preferredMimeType)
        assertNull(sdrAvc.fallbackMimeType)
    }

    @Test
    fun filterOnThisDay_matchesTimestampHelperAcrossMonthAndLeapYear() {
        val nowCal = Calendar.getInstance().apply { set(2026, Calendar.MARCH, 1, 12, 0, 0) }
        val nowMs = nowCal.timeInMillis
        val leapDayMs = Calendar.getInstance().apply { set(2024, Calendar.FEBRUARY, 29, 10, 0, 0) }.timeInMillis
        val feb27Ms = Calendar.getInstance().apply { set(2025, Calendar.FEBRUARY, 27, 10, 0, 0) }.timeInMillis
        val recentMs = Calendar.getInstance().apply { set(2026, Calendar.FEBRUARY, 28, 10, 0, 0) }.timeInMillis
        val unrelatedMs = Calendar.getInstance().apply { set(2024, Calendar.AUGUST, 15, 10, 0, 0) }.timeInMillis

        val items = listOf(
            makePhoto("leap", timestampMs = leapDayMs),
            makePhoto("feb27", timestampMs = feb27Ms),
            makePhoto("recent", timestampMs = recentMs),
            makePhoto("other", timestampMs = unrelatedMs)
        )
        val filteredIds = MediaStoreScanner.filterOnThisDay(items, nowMs).map { it.id }.toSet()
        val singleIds = items.filter { MediaStoreScanner.isOnThisDayTimestamp(it.dateTimestampMs, nowMs) }.map { it.id }.toSet()

        assertEquals(setOf("leap", "feb27"), filteredIds)
        assertEquals(singleIds, filteredIds)
    }
}
