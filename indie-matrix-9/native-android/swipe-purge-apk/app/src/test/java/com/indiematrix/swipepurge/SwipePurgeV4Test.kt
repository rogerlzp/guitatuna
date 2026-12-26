package com.indiematrix.swipepurge

import com.indiematrix.swipepurge.data.MediaIndexMigrations
import com.indiematrix.swipepurge.data.PurgeAuditExporter
import com.indiematrix.swipepurge.data.PurgeAuditLogEntity
import com.indiematrix.swipepurge.engine.MediaSourceClassifier
import com.indiematrix.swipepurge.engine.MotionPhotoStripper
import com.indiematrix.swipepurge.model.FilterMode
import com.indiematrix.swipepurge.model.MediaSourceBucket
import com.indiematrix.swipepurge.model.MediaType
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PhotoStatus
import com.indiematrix.swipepurge.model.PurgeBatchCoordinator
import com.indiematrix.swipepurge.model.PurgeMode
import com.indiematrix.swipepurge.model.SwipePurgeQueueSelector
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

class SwipePurgeV4Test {

    private fun item(
        id: String,
        sizeBytes: Long = 2_000_000L,
        dateAddedSec: Long = 1_765_000_000L,
        dateTimestampMs: Long = dateAddedSec * 1000L,
        sourceBucket: MediaSourceBucket = MediaSourceBucket.CAMERA,
        mediaType: MediaType = MediaType.IMAGE,
        status: PhotoStatus = PhotoStatus.PENDING,
        volumeName: String = "external_primary"
    ): PhotoItem = PhotoItem(
        id = id,
        mediaStoreId = null,
        contentUri = null,
        displayName = "$id.jpg",
        yearMonth = "2026-12",
        monthLabel = "2026年12月",
        dateFormatted = "2026-12-06 10:00",
        dateTimestampMs = dateTimestampMs,
        sizeBytes = sizeBytes,
        width = 1080,
        height = 1920,
        relativePath = "DCIM/Camera/",
        isScreenshot = sourceBucket == MediaSourceBucket.SCREENSHOTS,
        isSandbox = true,
        mediaType = mediaType,
        dateAddedSec = dateAddedSec,
        volumeName = volumeName,
        sourceBucket = sourceBucket,
        status = status
    )

    // ==================== 1. App Source Directory Triage ====================

    @Test
    fun mediaSourceClassifier_protectsCameraOriginalsAndHandlesChineseSocialPaths() {
        // Priority: DCIM/Camera NEVER misclassified as social even if displayName contains "wechat"
        assertEquals(
            MediaSourceBucket.CAMERA,
            MediaSourceClassifier.classify("DCIM/Camera/", "Camera", "wechat_friend_trip.jpg", isVideo = false)
        )
        assertEquals(
            MediaSourceBucket.WECHAT,
            MediaSourceClassifier.classify("Pictures/WeiXin/", "WeiXin", "mmexport123.jpg", isVideo = false)
        )
        assertEquals(
            MediaSourceBucket.WECHAT,
            MediaSourceClassifier.classify("tencent/MicroMsg/WeiXin/", "WeiXin", "a.jpg", isVideo = false)
        )
        assertEquals(
            MediaSourceBucket.QQ,
            MediaSourceClassifier.classify("Pictures/QQ_Images/", "QQ_Images", "q1.jpg", isVideo = false)
        )
        assertEquals(
            MediaSourceBucket.XIAOHONGSHU,
            MediaSourceClassifier.classify("Pictures/xiaohongshu/", "xiaohongshu", "x.jpg", isVideo = false)
        )
        assertEquals(
            MediaSourceBucket.DOUYIN,
            MediaSourceClassifier.classify("DCIM/Douyin/", "Douyin", "d.mp4", isVideo = true)
        )
        assertEquals(
            MediaSourceBucket.SCREENSHOTS,
            MediaSourceClassifier.classify("Pictures/Screenshots/", "Screenshots", "s.png", isVideo = false)
        )
        assertEquals(
            MediaSourceBucket.SCREEN_RECORDING,
            MediaSourceClassifier.classify("Movies/ScreenRecords/", "ScreenRecords", "rec.mp4", isVideo = true)
        )
        assertEquals(
            MediaSourceBucket.DOWNLOADS,
            MediaSourceClassifier.classify("Download/", "Download", "f.jpg", isVideo = false)
        )
        // Unknown directory MUST stay UNCATEGORIZED (never guess from displayName!)
        assertEquals(
            MediaSourceBucket.UNCATEGORIZED,
            MediaSourceClassifier.classify("Pictures/MyTrips/", "MyTrips", "douyin_download_wechat.jpg", isVideo = false)
        )
    }

    @Test
    fun mediaSourceClassifier_separatesRemovableSdVolumeBytes() {
        val primary = item("p1", sizeBytes = 10_000_000L, sourceBucket = MediaSourceBucket.WECHAT, volumeName = "external_primary")
        val sd = item("p2", sizeBytes = 4_000_000L, sourceBucket = MediaSourceBucket.WECHAT, volumeName = "1a2b-3c4d")
        val stats = MediaSourceClassifier.summarizeSources(listOf(primary, sd))
        assertEquals(1, stats.size)
        assertEquals(14_000_000L, stats[0].totalBytes)
        assertEquals(10_000_000L, stats[0].primaryBytes)
        assertEquals(4_000_000L, stats[0].removableBytes)
    }

    // ==================== 2. Weekly Inbox Zero & Queue Selector ====================

    @Test
    fun queueSelector_weeklyInboxUsesDateAddedAndFlagsOldTakenDate() {
        val nowMs = 1_766_000_000_000L
        val nowSec = nowMs / 1000L
        val oldPhotoSavedToday = item(
            id = "old_saved_now",
            sizeBytes = 5_000_000L,
            dateAddedSec = nowSec - 3600L,
            dateTimestampMs = nowMs - 365L * 86_400_000L,
            sourceBucket = MediaSourceBucket.WECHAT
        )
        val staleItem = item(
            id = "stale_8d",
            sizeBytes = 2_000_000L,
            dateAddedSec = nowSec - 8L * 86_400L
        )
        val staleLargeItem = item(
            id = "stale_large",
            sizeBytes = 12_000_000L,
            dateAddedSec = nowSec - 10L * 86_400L
        )
        val futureClockItem = item(
            id = "future_clock",
            sizeBytes = 9_000_000L,
            dateAddedSec = nowSec + 10L * 86_400L
        )

        val inbox = SwipePurgeQueueSelector.selectVisibleQueue(
            photos = listOf(oldPhotoSavedToday, staleItem, futureClockItem),
            activeFilter = FilterMode.WEEKLY_INBOX,
            selectedYearMonth = null,
            selectedSourceBucket = null,
            filterOnThisDayOnly = false,
            nowMs = nowMs
        )
        assertEquals(listOf("old_saved_now"), inbox.map { it.id })
        assertTrue(SwipePurgeQueueSelector.isAddedDateDifferentFromTaken(oldPhotoSavedToday))
        assertEquals(FilterMode.WEEKLY_INBOX, SwipePurgeQueueSelector.chooseInitialFilterMode(listOf(oldPhotoSavedToday, staleItem), nowMs))
        assertEquals(FilterMode.LARGE_VIDEO, SwipePurgeQueueSelector.chooseInitialFilterMode(listOf(staleLargeItem), nowMs))
        assertEquals(FilterMode.MONTH, SwipePurgeQueueSelector.chooseInitialFilterMode(listOf(staleItem), nowMs))
    }

    // ==================== 3. Single-Flight Trash Coordinator & Honest Audit ====================

    @Test
    fun purgeBatchCoordinator_blocksConcurrentLaunchesAndUsesHonestTrashLabels() {
        val targets = listOf(
            item("w1", sizeBytes = 3_000_000L, sourceBucket = MediaSourceBucket.WECHAT),
            item("w2", sizeBytes = 2_000_000L, sourceBucket = MediaSourceBucket.WECHAT),
            item("s1", sizeBytes = 1_000_000L, sourceBucket = MediaSourceBucket.SCREENSHOTS)
        )
        val (first, err1) = PurgeBatchCoordinator.tryBeginBatch(null, targets, PurgeMode.SAFE_TRASH_30D, 1000L) { "corr-1" }
        assertNotNull(first)
        assertNull(err1)
        assertEquals(6_000_000L, first!!.requestedBytes)
        assertTrue(first.sourceSummary.contains("微信保存:2"))

        // Second concurrent call MUST be rejected
        val (second, err2) = PurgeBatchCoordinator.tryBeginBatch(first, targets, PurgeMode.SAFE_TRASH_30D, 1005L) { "corr-2" }
        assertNull(second)
        assertNotNull(err2)

        // Honest copy check: NEVER claims 30-day trash is already freed!
        val trashedLabel = PurgeBatchCoordinator.formatAuditStatusLabel(PurgeBatchCoordinator.STATUS_CONFIRMED_TRASHED)
        assertTrue(trashedLabel.contains("回收站"))
        assertTrue(trashedLabel.contains("清空"))

        val exportedJson = PurgeAuditExporter.formatLocalReportJson(
            listOf(
                PurgeAuditLogEntity(
                    id = 1,
                    correlationId = "corr-1",
                    createdAtMs = 1000L,
                    updatedAtMs = 2000L,
                    actionType = "SAFE_TRASH_30D",
                    status = PurgeBatchCoordinator.STATUS_CONFIRMED_TRASHED,
                    requestedCount = 3,
                    confirmedCount = 3,
                    requestedBytes = 6_000_000L,
                    confirmedTrashedBytes = 6_000_000L,
                    sourceSummary = first.sourceSummary
                )
            )
        )
        assertTrue(exportedJson.contains("swipepurge.purge_audit.v1"))
        assertTrue(exportedJson.contains("清空系统回收站后才会实际释放"))
        assertFalse(exportedJson.contains("DCIM/Camera"))
    }

    @Test
    fun migration7To8_isPurelyAdditiveAndNonDestructive() {
        val sqls = MediaIndexMigrations.MIGRATION_7_8_SQL
        assertTrue(sqls.none { it.contains("DROP TABLE", ignoreCase = true) })
        assertTrue(sqls.any { it.contains("purge_audit_log") })
        assertTrue(sqls.any { it.contains("idx_audit_created_at") })
        assertTrue(sqls.any { it.contains("idx_audit_correlation") })
    }

    // ==================== 4. Fail-Closed Whitelist JPEG Motion Photo Stripper ====================

    private fun buildApp1Segment(prefix: ByteArray, body: ByteArray): ByteArray {
        val payloadLen = prefix.size + body.size + 2
        val out = ByteArrayOutputStream()
        out.write(0xFF)
        out.write(0xE1)
        out.write((payloadLen shr 8) and 0xFF)
        out.write(payloadLen and 0xFF)
        out.write(prefix)
        out.write(body)
        return out.toByteArray()
    }

    private fun buildFakeMp4(size: Int, magic: String = "ftyp"): ByteArray {
        val mp4 = ByteArray(size) { 0x42 }
        // Box size = 24 bytes big-endian
        mp4[0] = 0; mp4[1] = 0; mp4[2] = 0; mp4[3] = 24
        val m = magic.toByteArray(StandardCharsets.US_ASCII)
        System.arraycopy(m, 0, mp4, 4, 4)
        "mp42".toByteArray(StandardCharsets.US_ASCII).copyInto(mp4, 8)
        return mp4
    }

    private fun buildSyntheticMotionJpeg(xmpXml: String, mp4Bytes: ByteArray, embedFakeEoiInExif: Boolean = false): Pair<ByteArray, ByteArray> {
        val exifPayload = if (embedFakeEoiInExif) {
            byteArrayOf('I'.code.toByte(), 'I'.code.toByte(), 0x2A, 0x00, 0xFF.toByte(), 0xD9.toByte(), 0x01, 0x02, 0x03, 0x04)
        } else {
            byteArrayOf('I'.code.toByte(), 'I'.code.toByte(), 0x2A, 0x00, 0x10, 0x20, 0x30, 0x40)
        }
        val exifSeg = buildApp1Segment("Exif\u0000\u0000".toByteArray(StandardCharsets.ISO_8859_1), exifPayload)
        val xmpSeg = buildApp1Segment(
            "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(StandardCharsets.ISO_8859_1),
            xmpXml.toByteArray(StandardCharsets.UTF_8)
        )
        val scanAndEoi = byteArrayOf(
            0xFF.toByte(), 0xDA.toByte(), 0x00, 0x08, 0x01, 0x01, 0x00, 0x00, 0x3F, 0x00,
            0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77, 0x88.toByte(),
            0x99.toByte(), 0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(),
            0xFF.toByte(), 0xD9.toByte()
        )
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))
        out.write(exifSeg)
        out.write(xmpSeg)
        out.write(scanAndEoi)
        out.write(mp4Bytes)
        return out.toByteArray() to exifSeg
    }

    @Test
    fun motionPhotoStripper_stripsGoogleMotionPhotoV1AndMicroVideoV1VerbatimAndIdempotently() {
        val mp4Size = 150 * 1024
        val mp4 = buildFakeMp4(mp4Size)

        val xmpV1 = """<x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF><rdf:Description GCamera:MotionPhoto="1"><Container:Directory><Container:Item Item:Semantic="Primary" Item:Mime="image/jpeg"/><Container:Item Item:Semantic="MotionPhoto" Item:Mime="video/mp4" Item:Length="$mp4Size"/></Container:Directory></rdf:Description></rdf:RDF></x:xmpmeta>"""
        val (rawV1, exifV1) = buildSyntheticMotionJpeg(xmpV1, mp4, embedFakeEoiInExif = true)

        val resV1 = MotionPhotoStripper.stripToStillJpegBytes(rawV1)
        assertTrue(resV1.isSuccess)
        val (strippedV1, infoV1) = resV1.getOrThrow()
        assertEquals(MotionPhotoStripper.FORMAT_GOOGLE_MOTION_PHOTO_V1, infoV1.format)
        assertEquals(mp4Size.toLong(), infoV1.estimatedSavingsBytes)
        // Starts with FF D8, ends with FF D9
        assertEquals(0xFF, strippedV1[0].toInt() and 0xFF)
        assertEquals(0xD8, strippedV1[1].toInt() and 0xFF)
        assertEquals(0xFF, strippedV1[strippedV1.size - 2].toInt() and 0xFF)
        assertEquals(0xD9, strippedV1[strippedV1.size - 1].toInt() and 0xFF)
        // EXIF APP1 segment (including embedded fake FF D9) preserved verbatim!
        assertArrayEquals(exifV1, strippedV1.copyOfRange(2, 2 + exifV1.size))
        // Post-strip idempotence: re-inspecting MUST return Unsupported
        assertTrue(MotionPhotoStripper.inspectBytes(strippedV1) is MotionPhotoStripper.MotionPhotoInspection.Unsupported)

        // MicroVideo v1
        val xmpMicro = """<x:xmpmeta><rdf:RDF><rdf:Description GCamera:MicroVideo="1" GCamera:MicroVideoOffset="$mp4Size"/></rdf:RDF></x:xmpmeta>"""
        val (rawMicro, exifMicro) = buildSyntheticMotionJpeg(xmpMicro, mp4)
        val resMicro = MotionPhotoStripper.stripToStillJpegBytes(rawMicro)
        assertTrue(resMicro.isSuccess)
        val (strippedMicro, infoMicro) = resMicro.getOrThrow()
        assertEquals(MotionPhotoStripper.FORMAT_GOOGLE_MICRO_VIDEO_V1, infoMicro.format)
        assertArrayEquals(exifMicro, strippedMicro.copyOfRange(2, 2 + exifMicro.size))
        assertTrue(MotionPhotoStripper.inspectBytes(strippedMicro) is MotionPhotoStripper.MotionPhotoInspection.Unsupported)
    }

    @Test
    fun motionPhotoStripper_failsClosedOnHeicBadMagicBadOffsetSmallVideoAndUnknownOem() {
        val mp4 = buildFakeMp4(150 * 1024)
        val xmpValid = """<x:xmpmeta><rdf:RDF><rdf:Description GCamera:MicroVideo="1" GCamera:MicroVideoOffset="${mp4.size}"/></rdf:RDF></x:xmpmeta>"""

        // 1. HEIC / non-JPEG header rejected
        val heic = ByteArray(200) { 0x00 }.apply { "ftypheic".toByteArray().copyInto(this, 4) }
        assertTrue(MotionPhotoStripper.inspectBytes(heic) is MotionPhotoStripper.MotionPhotoInspection.Unsupported)

        // 2. Corrupt MP4 ftyp magic rejected
        val badMp4 = buildFakeMp4(150 * 1024, magic = "junk")
        val (rawBadMagic, _) = buildSyntheticMotionJpeg(xmpValid, badMp4)
        assertTrue(MotionPhotoStripper.inspectBytes(rawBadMagic) is MotionPhotoStripper.MotionPhotoInspection.Unsupported)

        // 3. Out-of-bounds offset rejected
        val xmpOob = """<x:xmpmeta><rdf:RDF><rdf:Description GCamera:MicroVideo="1" GCamera:MicroVideoOffset="99999999"/></rdf:RDF></x:xmpmeta>"""
        val (rawOob, _) = buildSyntheticMotionJpeg(xmpOob, mp4)
        assertTrue(MotionPhotoStripper.inspectBytes(rawOob) is MotionPhotoStripper.MotionPhotoInspection.Unsupported)

        // 4. Below MIN_SAVINGS_BYTES (<100 KB) rejected
        val smallMp4 = buildFakeMp4(40 * 1024)
        val xmpSmall = """<x:xmpmeta><rdf:RDF><rdf:Description GCamera:MicroVideo="1" GCamera:MicroVideoOffset="${smallMp4.size}"/></rdf:RDF></x:xmpmeta>"""
        val (rawSmall, _) = buildSyntheticMotionJpeg(xmpSmall, smallMp4)
        assertTrue(MotionPhotoStripper.inspectBytes(rawSmall) is MotionPhotoStripper.MotionPhotoInspection.Unsupported)

        // 5. Unknown vendor XMP rejected
        val xmpOem = """<x:xmpmeta><rdf:RDF><rdf:Description Samsung:MotionPhoto="1" Custom:Offset="${mp4.size}"/></rdf:RDF></x:xmpmeta>"""
        val (rawOem, _) = buildSyntheticMotionJpeg(xmpOem, mp4)
        assertTrue(MotionPhotoStripper.inspectBytes(rawOem) is MotionPhotoStripper.MotionPhotoInspection.Unsupported)
    }
}
