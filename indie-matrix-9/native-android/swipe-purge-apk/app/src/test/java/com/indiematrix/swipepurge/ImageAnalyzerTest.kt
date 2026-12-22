package com.indiematrix.swipepurge

import com.indiematrix.swipepurge.data.DeepIndexCursorEntity
import com.indiematrix.swipepurge.data.MediaIndexMigrations
import com.indiematrix.swipepurge.engine.ExactDuplicateDetector
import com.indiematrix.swipepurge.engine.ImageAnalyzer
import com.indiematrix.swipepurge.engine.MediaStoreScanner
import com.indiematrix.swipepurge.engine.OnDeviceEmbeddingEngine
import com.indiematrix.swipepurge.engine.PreferenceLearner
import com.indiematrix.swipepurge.engine.ScreenshotShieldClassifier
import com.indiematrix.swipepurge.engine.VideoCompressor
import com.indiematrix.swipepurge.engine.VideoIntelligenceEngine
import com.indiematrix.swipepurge.model.GalleryAccessMode
import com.indiematrix.swipepurge.model.Int8Embedding
import com.indiematrix.swipepurge.model.OcrShieldState
import com.indiematrix.swipepurge.model.decideResumePermissionAction
import com.indiematrix.swipepurge.model.evaluateGalleryPermissionState
import com.indiematrix.swipepurge.model.filterSafeBatchTrashCandidates
import com.indiematrix.swipepurge.reminder.DeepIndexPaginationEngine
import com.indiematrix.swipepurge.reminder.DeepIndexSchedulerPolicy
import kotlinx.coroutines.runBlocking
import com.indiematrix.swipepurge.model.MediaType
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PhotoStatus
import com.indiematrix.swipepurge.model.StorageFormatter
import com.indiematrix.swipepurge.reminder.ReminderScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ImageAnalyzerTest {
    private fun makeTestItem(
        id: String,
        tsMs: Long,
        ym: String = "2026-12",
        dHash: Long = 0b1010_1111_0000_1100L,
        sharpness: Float = 40f,
        quality: Float = 40f,
        sizeBytes: Long = 3_000_000L,
        mediaType: MediaType = MediaType.IMAGE,
        analyzed: Boolean = true,
        status: PhotoStatus = PhotoStatus.PENDING
    ): PhotoItem {
        return PhotoItem(
            id = id,
            mediaStoreId = null,
            contentUri = null,
            displayName = id,
            yearMonth = ym,
            monthLabel = ym,
            dateFormatted = ym,
            dateTimestampMs = tsMs,
            sizeBytes = sizeBytes,
            width = 1080,
            height = 1920,
            relativePath = "DCIM/Camera/",
            isScreenshot = false,
            isSandbox = true,
            mediaType = mediaType,
            analyzed = analyzed,
            dHash = dHash,
            sharpnessScore = sharpness,
            qualityScore = quality,
            status = status
        )
    }

    @Test
    fun hammingDistance_computesExactBitDifference() {
        val h1 = 0b1010_1111_0000L
        val h2 = 0b1010_0000_0001L
        assertEquals(5, ImageAnalyzer.hammingDistance(h1, h2))
        assertTrue(ImageAnalyzer.hammingDistance(h1, h2) <= ImageAnalyzer.SIMILAR_HAMMING_THRESHOLD)
    }

    @Test
    fun storageFormatter_formatsMbAndGbAccurately() {
        assertEquals("5.5 MB", StorageFormatter.formatSize((5.5 * 1024 * 1024).toLong()))
        assertEquals("1.50 GB", StorageFormatter.formatSize((1.5 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun storageFormatter_formatsDurationMmSsAndHours() {
        assertEquals("00:47", StorageFormatter.formatDuration(47_000L))
        assertEquals("02:18", StorageFormatter.formatDuration(138_000L))
        assertEquals("1:02:05", StorageFormatter.formatDuration((3600 + 120 + 5) * 1000L))
    }

    @Test
    fun clusterSimilarBursts_groupsBurstsAndPicksHighestQualityIgnoringVideos() {
        val baseTs = 1_765_000_000_000L
        val items = listOf(
            makeTestItem("p1", baseTs, dHash = 0x1234_5678_9ABC_0001L, sharpness = 60f, quality = 52f),
            makeTestItem("p2", baseTs - 3_000L, dHash = 0x1234_5678_9ABC_0003L, sharpness = 48f, quality = 88f),
            makeTestItem("p3", baseTs - 6_000L, dHash = 0x1234_5678_9ABC_0007L, sharpness = 55f, quality = 45f),
            makeTestItem("v1", baseTs - 2_000L, dHash = 0x1234_5678_9ABC_0001L, mediaType = MediaType.VIDEO),
            makeTestItem("u1", baseTs - 9_000L, dHash = 0x1234_5678_9ABC_0001L, analyzed = false)
        )
        val clustered = ImageAnalyzer.clusterSimilarBursts(items)
        val byId = clustered.associateBy { it.id }

        assertNotNull(byId["p1"]?.similarGroupId)
        assertEquals(byId["p1"]?.similarGroupId, byId["p2"]?.similarGroupId)
        assertEquals(byId["p1"]?.similarGroupId, byId["p3"]?.similarGroupId)
        assertEquals(3, byId["p2"]?.similarGroupSize)
        assertTrue(byId["p2"]?.isBestInGroup == true)
        assertFalse(byId["p1"]?.isBestInGroup == true)
        assertNull(byId["v1"]?.similarGroupId)
        assertNull(byId["u1"]?.similarGroupId)
    }

    @Test
    fun clusterSimilarBursts_twoThousandPhotosCompletesFast() {
        val baseTs = 1_765_000_000_000L
        val items = (0 until 2000).map { i ->
            val group = i / 4
            val hash = ((group.toLong() + 1L) * 0x9E3779B97F4A7C15UL.toLong()) xor (i % 4).toLong()
            makeTestItem(
                id = "img_$i",
                tsMs = baseTs - i * 20_000L,
                ym = "2026-12",
                dHash = hash,
                sharpness = 40f + (i % 4) * 5f,
                quality = 40f + (i % 4) * 5f
            )
        }
        val t0 = System.nanoTime()
        val clustered = ImageAnalyzer.clusterSimilarBursts(items)
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
        assertTrue("Expected < 500ms for 2000 items, got ${elapsedMs}ms", elapsedMs < 500L)
        assertTrue(clustered.any { it.similarGroupId != null })
    }

    @Test
    fun filterOnThisDay_matchesPriorYearsWithinTwoDays() {
        val today = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 19, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val lastYearMatch = Calendar.getInstance().apply {
            set(2025, Calendar.DECEMBER, 18, 12, 0, 0)
        }.timeInMillis
        val twoYearsMatch = Calendar.getInstance().apply {
            set(2024, Calendar.DECEMBER, 21, 12, 0, 0)
        }.timeInMillis
        val sameYearIgnored = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 19, 8, 0, 0)
        }.timeInMillis
        val farDayIgnored = Calendar.getInstance().apply {
            set(2025, Calendar.DECEMBER, 10, 12, 0, 0)
        }.timeInMillis

        val items = listOf(
            makeTestItem("match1", lastYearMatch),
            makeTestItem("match2", twoYearsMatch),
            makeTestItem("sameYear", sameYearIgnored),
            makeTestItem("farDay", farDayIgnored),
            makeTestItem("alreadyKept", lastYearMatch, status = PhotoStatus.KEPT)
        )
        val result = MediaStoreScanner.filterOnThisDay(items, today).map { it.id }.toSet()
        assertEquals(setOf("match1", "match2"), result)
    }

    @Test
    fun clusterSimilarBursts_portraitBurstPrioritizesOpenEyesAndSmileOverSharpBlink() {
        val baseTs = 1_765_000_000_000L
        val blinkSharp = makeTestItem(
            id = "blink_sharp",
            tsMs = baseTs,
            dHash = 0x5555_AAAA_1111_0001L,
            sharpness = 92f,
            quality = 90f
        ).copy(
            faceCount = 2,
            eyesOpenProb = 0.12f,
            smileProb = 0.30f,
            faceScore = ImageAnalyzer.computeFaceScore(0.12f, 0.30f, 92f),
            faceAnalyzed = true
        )
        val openSmile = makeTestItem(
            id = "open_smile",
            tsMs = baseTs - 2_000L,
            dHash = 0x5555_AAAA_1111_0003L,
            sharpness = 58f,
            quality = 56f
        ).copy(
            faceCount = 2,
            eyesOpenProb = 0.96f,
            smileProb = 0.91f,
            faceScore = ImageAnalyzer.computeFaceScore(0.96f, 0.91f, 58f),
            faceAnalyzed = true
        )
        val neutral = makeTestItem(
            id = "neutral",
            tsMs = baseTs - 4_000L,
            dHash = 0x5555_AAAA_1111_0007L,
            sharpness = 68f,
            quality = 65f
        ).copy(
            faceCount = 2,
            eyesOpenProb = 0.80f,
            smileProb = 0.20f,
            faceScore = ImageAnalyzer.computeFaceScore(0.80f, 0.20f, 68f),
            faceAnalyzed = true
        )

        val clustered = ImageAnalyzer.clusterSimilarBursts(listOf(blinkSharp, openSmile, neutral))
            .associateBy { it.id }

        assertTrue(clustered["open_smile"]?.isBestInGroup == true)
        assertFalse(clustered["blink_sharp"]?.isBestInGroup == true)
        assertFalse(clustered["neutral"]?.isBestInGroup == true)
    }

    @Test
    fun screenshotShieldClassifier_protectsSensitiveDocsAndIgnoresDisposableCodes() {
        val invoice = ScreenshotShieldClassifier.classify("增值税电子发票 发票号码 123456")
        assertTrue(invoice.isProtected)
        assertEquals("发票/财务", invoice.category)

        val idCard = ScreenshotShieldClassifier.classify("居民身份证 公民身份号码 110101...")
        assertTrue(idCard.isProtected)
        assertEquals("证件/身份", idCard.category)

        val receipt = ScreenshotShieldClassifier.classify("转账成功 电子回执 交易单号 8889")
        assertTrue(receipt.isProtected)
        assertEquals("转账/回执", receipt.category)

        val password = ScreenshotShieldClassifier.classify("请妥善保存恢复密钥与备用密码")
        assertTrue(password.isProtected)
        assertEquals("密码/密钥", password.category)

        val pickupCode = ScreenshotShieldClassifier.classify("丰巢取件码 8492 验证码 123456 请及时提货")
        assertFalse(pickupCode.isProtected)

        val coupon = ScreenshotShieldClassifier.classify("外卖满 30 减 15 神券已过期")
        assertFalse(coupon.isProtected)

        // 同时含干扰词与重要凭证时，仍必须保护
        val mixed = ScreenshotShieldClassifier.classify("订单取件码 9912 附带电子发票")
        assertTrue(mixed.isProtected)
    }

    @Test
    fun reminderScheduler_computesDelayForSameDayAndNextDay() {
        val morning = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 22, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val sameDayDelay = ReminderScheduler.computeInitialDelayMs(20, 30, morning)
        val expected11h30m = (11L * 60L + 30L) * 60L * 1000L
        assertEquals(expected11h30m, sameDayDelay)

        val lateNight = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 22, 22, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val nextDayDelay = ReminderScheduler.computeInitialDelayMs(20, 30, lateNight)
        val expected22h30m = (22L * 60L + 30L) * 60L * 1000L
        assertEquals(expected22h30m, nextDayDelay)
    }

    @Test
    fun exactDuplicateDetector_groupsIdenticalHashesAndPrefersCameraPath() {
        val baseTs = 1_765_000_000_000L
        val sharedHash = "a1b2c3d4e5f60000111122223333444455556666777788889999aaaabbbbcccc"
        val cameraOriginal = makeTestItem(
            id = "cam_orig",
            tsMs = baseTs - 10_000L,
            sizeBytes = 4_200_000L
        ).copy(relativePath = "DCIM/Camera/", fullHashHex = sharedHash)
        val wechatCopy = makeTestItem(
            id = "wx_copy",
            tsMs = baseTs,
            sizeBytes = 4_200_000L
        ).copy(relativePath = "Pictures/WeiXin/", fullHashHex = sharedHash)
        val sameSizeDifferentHash = makeTestItem(
            id = "diff_hash",
            tsMs = baseTs - 5_000L,
            sizeBytes = 4_200_000L
        ).copy(relativePath = "DCIM/Camera/", fullHashHex = "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff")
        val noHashItem = makeTestItem(
            id = "no_hash",
            tsMs = baseTs - 1_000L,
            sizeBytes = 4_200_000L
        )

        val grouped = ExactDuplicateDetector.groupExactDuplicates(
            listOf(wechatCopy, cameraOriginal, sameSizeDifferentHash, noHashItem)
        ).associateBy { it.id }

        assertNotNull(grouped["cam_orig"]?.duplicateGroupId)
        assertEquals(grouped["cam_orig"]?.duplicateGroupId, grouped["wx_copy"]?.duplicateGroupId)
        assertEquals(2, grouped["cam_orig"]?.duplicateGroupSize)
        assertTrue(grouped["cam_orig"]?.isCanonicalInDup == true)
        assertFalse(grouped["wx_copy"]?.isCanonicalInDup == true)
        assertNull(grouped["diff_hash"]?.duplicateGroupId)
        assertNull(grouped["no_hash"]?.duplicateGroupId)
    }

    @Test
    fun videoCompressor_shouldKeepCompressedOutputRejectsMinimalSavings() {
        val original = 100L * 1024L * 1024L
        assertTrue(VideoCompressor.shouldKeepCompressedOutput(original, 45L * 1024L * 1024L))
        assertTrue(VideoCompressor.shouldKeepCompressedOutput(original, 92L * 1024L * 1024L))
        assertFalse(VideoCompressor.shouldKeepCompressedOutput(original, 95L * 1024L * 1024L))
        assertFalse(VideoCompressor.shouldKeepCompressedOutput(original, original))
        assertFalse(VideoCompressor.shouldKeepCompressedOutput(original, 0L))
        assertFalse(VideoCompressor.shouldKeepCompressedOutput(0L, 10L))

        // Portrait 4K (2160x3840) -> 1080p short side => height 1920
        assertEquals(1920, VideoCompressor.computeTargetHeightForShortSide(2160, 3840, 1080))
        // Landscape 4K (3840x2160) -> 1080p short side => height 1080
        assertEquals(1080, VideoCompressor.computeTargetHeightForShortSide(3840, 2160, 1080))
        // Smaller than target (720x1280) -> never upscale
        assertEquals(1280, VideoCompressor.computeTargetHeightForShortSide(720, 1280, 1080))
    }

    @Test
    fun clusterSimilarBursts_preventsTransitiveChainingDrift() {
        val baseTs = 1_765_000_000_000L
        // A -> B differs by 8 bits, B -> C differs by 8 bits, but A -> C differs by 16 bits (> 10!)
        val a = makeTestItem("a", baseTs, dHash = 0x0000_0000_0000_00FFL)
        val b = makeTestItem("b", baseTs - 5_000L, dHash = 0x0000_0000_0000_FFFFL)
        val c = makeTestItem("c", baseTs - 10_000L, dHash = 0x0000_0000_00FF_FFFFL)

        val clustered = ImageAnalyzer.clusterSimilarBursts(listOf(a, b, c)).associateBy { it.id }
        // A & B can group, but C must NOT be chained into A's group!
        assertNotNull(clustered["a"]?.similarGroupId)
        assertEquals(clustered["a"]?.similarGroupId, clustered["b"]?.similarGroupId)
        assertNull(clustered["c"]?.similarGroupId)
    }

    @Test
    fun clusterSimilarBursts_semanticEmbeddingRescuesCrossAngleBurst() {
        val baseTs = 1_765_000_000_000L
        val embA = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(0)
        val embB = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(1)
        // dHash differs by 14 bits (> 10), but semantic cosine >= 0.90 rescues it into the same burst!
        val p1 = makeTestItem("angle1", baseTs, dHash = 0x0000_0000_0000_0001L)
            .copy(embeddingInt8 = embA, embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT)
        val p2 = makeTestItem("angle2", baseTs - 4_000L, dHash = 0x0000_0000_0000_7FFFL)
            .copy(embeddingInt8 = embB, embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT)
        assertEquals(14, ImageAnalyzer.hammingDistance(p1.dHash, p2.dHash))

        val clustered = ImageAnalyzer.clusterSimilarBursts(listOf(p1, p2)).associateBy { it.id }
        assertNotNull(clustered["angle1"]?.similarGroupId)
        assertEquals(clustered["angle1"]?.similarGroupId, clustered["angle2"]?.similarGroupId)

        // Legacy v1 block-averaged vectors must NOT participate in semantic rescue
        val legacy1 = p1.copy(embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LEGACY_BLOCK_AVG)
        val legacy2 = p2.copy(embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LEGACY_BLOCK_AVG)
        assertFalse(ImageAnalyzer.areBurstSimilar(legacy1, legacy2))
    }

    @Test
    fun faceScore_penalizesBlurryFacePoseAndSingleBlinkInGroup() {
        val sharpOpenFront = ImageAnalyzer.computeFaceScore(0.95f, 0.85f, faceSharpness = 82f, qualityScore = 80f, posePenalty = 0f)
        val sharpBgBlurryFace = ImageAnalyzer.computeFaceScore(0.95f, 0.85f, faceSharpness = 22f, qualityScore = 95f, posePenalty = 0f)
        val sideTurned = ImageAnalyzer.computeFaceScore(0.95f, 0.85f, faceSharpness = 82f, qualityScore = 80f, posePenalty = 16f)
        val oneBlinked = ImageAnalyzer.computeFaceScore(0.20f, 0.85f, faceSharpness = 85f, qualityScore = 85f, posePenalty = 0f)

        assertTrue(sharpOpenFront > sharpBgBlurryFace)
        assertTrue(sharpOpenFront > sideTurned)
        assertTrue(sharpOpenFront - oneBlinked > 40f)
    }

    @Test
    fun aestheticScore_ranksBalancedRuleOfThirdsAboveFlatGray() {
        val side = 32
        val flatLuma = FloatArray(side * side) { 0.5f }
        val flatSat = FloatArray(side * side) { 0.01f }
        val flatScore = ImageAnalyzer.computeAestheticFromLumaAndSat(flatLuma, flatSat, side)

        val niceLuma = FloatArray(side * side) { 0.35f }
        val niceSat = FloatArray(side * side) { 0.35f }
        // Place high-contrast subject centered around rule-of-thirds anchor (1/3, 1/3)
        val ax = side / 3
        val ay = side / 3
        for (y in (ay - 4)..(ay + 4)) {
            for (x in (ax - 4)..(ax + 4)) {
                niceLuma[y * side + x] = if ((x + y) % 2 == 0) 0.92f else 0.12f
                niceSat[y * side + x] = 0.65f
            }
        }
        val niceScore = ImageAnalyzer.computeAestheticFromLumaAndSat(niceLuma, niceSat, side)
        assertTrue("Expected balanced composition ($niceScore) > flat gray ($flatScore)", niceScore > flatScore + 20f)
    }

    @Test
    fun disposableExpiryRadar_flagsExpiredCodesAndRespectsProtectedShield() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 22, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val twentyDaysAgo = now - 20L * 86_400_000L

        val oldPickup = ScreenshotShieldClassifier.classifyDisposable("丰巢取件码 8492 请及时取件", "", twentyDaysAgo, now)
        assertTrue(oldPickup.isDisposable)
        assertTrue(oldPickup.isExpired)
        assertTrue(oldPickup.reason.contains("20"))

        val expiredDateCoupon = ScreenshotShieldClassifier.classifyDisposable("满30减15 优惠券 有效期至 2026-11-01", "", now, now)
        assertTrue(expiredDateCoupon.isDisposable)
        assertTrue(expiredDateCoupon.isExpired)

        // Protected invoice containing expired marketing word must NEVER be flagged as expired disposable!
        val protectedInvoice = ScreenshotShieldClassifier.classifyDisposable("增值税电子发票 已过期活动宣传", "", twentyDaysAgo, now)
        assertFalse(protectedInvoice.isDisposable)
        assertFalse(protectedInvoice.isExpired)
    }

    @Test
    fun videoIntelligence_detectsAccidentalClipsAndVisualDuplicatesAcrossReencode() {
        val (isDark, darkReason) = VideoIntelligenceEngine.evaluateVideoHealth(
            durationMs = 15_000L,
            frameLumas = floatArrayOf(8f, 10f, 55f),
            frameSharpnesses = floatArrayOf(30f, 30f, 30f),
            frameHashes = longArrayOf(1L, 2L, 3L)
        )
        assertTrue(isDark)
        assertTrue(darkReason.contains("过暗"))

        val (isBlurShort, _) = VideoIntelligenceEngine.evaluateVideoHealth(
            durationMs = 12_000L,
            frameLumas = floatArrayOf(80f, 80f, 80f),
            frameSharpnesses = floatArrayOf(6f, 8f, 9f),
            frameHashes = longArrayOf(1L, 2L, 3L)
        )
        assertTrue(isBlurShort)

        val baseTs = 1_765_000_000_000L
        val vOrig = makeTestItem("v_orig", baseTs, sizeBytes = 180_000_000L, mediaType = MediaType.VIDEO)
            .copy(
                durationMs = 100_000L,
                videoHash0 = 0x3C7E_FF81L,
                videoHash1 = 0x3C7E_FF83L,
                videoHash2 = 0x1C7E_FF81L,
                validFrameMask = VideoIntelligenceEngine.ALL_FRAMES_MASK,
                videoAnalyzed = true
            )
        val vReencode = makeTestItem("v_wx", baseTs + 60_000L, sizeBytes = 42_000_000L, mediaType = MediaType.VIDEO)
            .copy(
                durationMs = 99_000L,
                videoHash0 = 0x3C7E_FF80L,
                videoHash1 = 0x3C7E_FF82L,
                videoHash2 = 0x1C7E_FF83L,
                validFrameMask = VideoIntelligenceEngine.ALL_FRAMES_MASK,
                videoAnalyzed = true
            )
        val vOther = makeTestItem("v_cat", baseTs, sizeBytes = 42_000_000L, mediaType = MediaType.VIDEO)
            .copy(
                durationMs = 20_000L,
                videoHash0 = 0xFFFF_0000L,
                videoHash1 = 0x00FF_FF00L,
                videoHash2 = 0xF0F0_0F0FL,
                validFrameMask = VideoIntelligenceEngine.ALL_FRAMES_MASK,
                videoAnalyzed = true
            )

        val grouped = VideoIntelligenceEngine.groupVisualDuplicateVideos(listOf(vOrig, vReencode, vOther)).associateBy { it.id }
        assertNotNull(grouped["v_orig"]?.videoDupGroupId)
        assertEquals(grouped["v_orig"]?.videoDupGroupId, grouped["v_wx"]?.videoDupGroupId)
        assertNull(grouped["v_cat"]?.videoDupGroupId)
    }

    @Test
    fun videoIntelligence_preventsTransitiveChainingAndIsOrderDeterministic() {
        val baseTs = 1_765_000_000_000L
        // A-B differ by 5 bits per frame (confirmed), B-C differ by 5 bits per frame (confirmed),
        // but A-C differ by 10 bits per frame (> confirmed 6.0!).
        val vA = makeTestItem("v_a", baseTs, mediaType = MediaType.VIDEO).copy(
            durationMs = 60_000L,
            videoHash0 = 0x0000_0000_0000_001FL,
            videoHash1 = 0x0000_0000_0000_001FL,
            videoHash2 = 0x0000_0000_0000_001FL,
            validFrameMask = VideoIntelligenceEngine.ALL_FRAMES_MASK,
            videoAnalyzed = true
        )
        val vB = makeTestItem("v_b", baseTs + 1000L, mediaType = MediaType.VIDEO).copy(
            durationMs = 60_000L,
            videoHash0 = 0x0000_0000_0000_03FFL,
            videoHash1 = 0x0000_0000_0000_03FFL,
            videoHash2 = 0x0000_0000_0000_03FFL,
            validFrameMask = VideoIntelligenceEngine.ALL_FRAMES_MASK,
            videoAnalyzed = true
        )
        val vC = makeTestItem("v_c", baseTs + 2000L, mediaType = MediaType.VIDEO).copy(
            durationMs = 60_000L,
            videoHash0 = 0x0000_0000_0000_7FFFL,
            videoHash1 = 0x0000_0000_0000_7FFFL,
            videoHash2 = 0x0000_0000_0000_7FFFL,
            validFrameMask = VideoIntelligenceEngine.ALL_FRAMES_MASK,
            videoAnalyzed = true
        )

        val forward = VideoIntelligenceEngine.groupVisualDuplicateVideos(listOf(vA, vB, vC)).associateBy { it.id }
        val reversed = VideoIntelligenceEngine.groupVisualDuplicateVideos(listOf(vC, vB, vA)).associateBy { it.id }

        assertNotNull(forward["v_a"]?.videoDupGroupId)
        assertEquals(forward["v_a"]?.videoDupGroupId, forward["v_b"]?.videoDupGroupId)
        assertNull("C must NOT chain into confirmed group (A,B)!", forward["v_c"]?.videoDupGroupId)
        // Deterministic regardless of input order
        assertEquals(forward["v_a"]?.videoDupGroupId, reversed["v_a"]?.videoDupGroupId)
        assertEquals(forward["v_b"]?.videoDupGroupId, reversed["v_b"]?.videoDupGroupId)
        assertEquals(forward["v_c"]?.videoDupGroupId, reversed["v_c"]?.videoDupGroupId)
    }

    @Test
    fun videoIntelligence_separatesLooseCandidatesAndRejectsLargeDurationDrift() {
        val baseTs = 1_765_000_000_000L
        // Mean Hamming = 8 bits (between 6.0 confirmed and 10.0 candidate)
        val v1 = makeTestItem("v_cand1", baseTs, mediaType = MediaType.VIDEO).copy(
            durationMs = 60_000L,
            videoHash0 = 0x0000_0000_0000_00FFL,
            videoHash1 = 0x0000_0000_0000_00FFL,
            videoHash2 = 0x0000_0000_0000_00FFL,
            validFrameMask = VideoIntelligenceEngine.ALL_FRAMES_MASK,
            videoAnalyzed = true
        )
        val v2 = makeTestItem("v_cand2", baseTs, mediaType = MediaType.VIDEO).copy(
            durationMs = 60_000L,
            videoHash0 = 0x0000_0000_0000_FFFFL,
            videoHash1 = 0x0000_0000_0000_FFFFL,
            videoHash2 = 0x0000_0000_0000_FFFFL,
            validFrameMask = VideoIntelligenceEngine.ALL_FRAMES_MASK,
            videoAnalyzed = true
        )
        // Same hashes but duration differs by > 8%
        val vShort = makeTestItem("v_short", baseTs, mediaType = MediaType.VIDEO).copy(
            durationMs = 45_000L,
            videoHash0 = 0x0000_0000_0000_00FFL,
            videoHash1 = 0x0000_0000_0000_00FFL,
            videoHash2 = 0x0000_0000_0000_00FFL,
            validFrameMask = VideoIntelligenceEngine.ALL_FRAMES_MASK,
            videoAnalyzed = true
        )

        val grouped = VideoIntelligenceEngine.groupVisualDuplicateVideos(listOf(v1, v2, vShort)).associateBy { it.id }
        assertNull(grouped["v_cand1"]?.videoDupGroupId)
        assertNotNull(grouped["v_cand1"]?.videoDupCandidateGroupId)
        assertEquals(grouped["v_cand1"]?.videoDupCandidateGroupId, grouped["v_cand2"]?.videoDupCandidateGroupId)
        assertNull(grouped["v_short"]?.videoDupGroupId)
        assertNull(grouped["v_short"]?.videoDupCandidateGroupId)
    }

    @Test
    fun videoIntelligence_enforcesPerFrameValidityAndIgnoresZeroHashes() {
        val baseTs = 1_765_000_000_000L
        // Non-overlapping valid frames (0b011 vs 0b110 => only slot 1 overlaps, < 2!)
        val a = makeTestItem("v_mask_a", baseTs, mediaType = MediaType.VIDEO).copy(
            durationMs = 50_000L,
            videoHash0 = 0x1234L,
            videoHash1 = 0x5678L,
            videoHash2 = 0L,
            validFrameMask = 0b011,
            videoAnalyzed = true
        )
        val b = makeTestItem("v_mask_b", baseTs, mediaType = MediaType.VIDEO).copy(
            durationMs = 50_000L,
            videoHash0 = 0L,
            videoHash1 = 0x5678L,
            videoHash2 = 0x9ABCL,
            validFrameMask = 0b110,
            videoAnalyzed = true
        )
        assertNull(VideoIntelligenceEngine.computeAlignedVideoMatch(a, b))

        // Zero-hash placeholder frames must never match even if mask claims valid
        val z1 = makeTestItem("v_zero1", baseTs, mediaType = MediaType.VIDEO).copy(
            durationMs = 50_000L, videoHash0 = 0L, videoHash1 = 0L, videoHash2 = 0L,
            validFrameMask = VideoIntelligenceEngine.ALL_FRAMES_MASK, videoAnalyzed = true
        )
        val z2 = makeTestItem("v_zero2", baseTs, mediaType = MediaType.VIDEO).copy(
            durationMs = 50_000L, videoHash0 = 0L, videoHash1 = 0L, videoHash2 = 0L,
            validFrameMask = VideoIntelligenceEngine.ALL_FRAMES_MASK, videoAnalyzed = true
        )
        assertNull(VideoIntelligenceEngine.computeAlignedVideoMatch(z1, z2))

        // Only 1 valid dark frame must NOT be judged accidental (uncertain!)
        val (accidentalInsufficient, _) = VideoIntelligenceEngine.evaluateVideoHealth(
            durationMs = 15_000L,
            frameLumas = floatArrayOf(5f, Float.NaN, Float.NaN),
            frameSharpnesses = floatArrayOf(3f, Float.NaN, Float.NaN),
            frameHashes = longArrayOf(1L, 0L, 0L),
            validFrameMask = 0b001
        )
        assertFalse(accidentalInsufficient)
    }

    @Test
    fun sparseJlProjection_isDeterministicRejectsBadContractsAndPreservesCosine() {
        val v1 = FloatArray(1024) { i -> kotlin.math.sin(i * 0.13).toFloat() }
        val v2 = FloatArray(1024) { i -> kotlin.math.sin(i * 0.13 + 0.08).toFloat() }
        val vOrtho = FloatArray(1024) { i -> kotlin.math.cos(i * 1.37).toFloat() }

        val p1a = OnDeviceEmbeddingEngine.quantizeL2ToInt8(OnDeviceEmbeddingEngine.projectModelOutputTo128(v1), 128)
        val p1b = OnDeviceEmbeddingEngine.quantizeL2ToInt8(OnDeviceEmbeddingEngine.projectModelOutputTo128(v1), 128)
        val p2 = OnDeviceEmbeddingEngine.quantizeL2ToInt8(OnDeviceEmbeddingEngine.projectModelOutputTo128(v2), 128)
        val p3 = OnDeviceEmbeddingEngine.quantizeL2ToInt8(OnDeviceEmbeddingEngine.projectModelOutputTo128(vOrtho), 128)

        assertTrue("Sparse JL projection must be deterministic", p1a.contentEquals(p1b))
        val simClose = OnDeviceEmbeddingEngine.cosineSimilarityInt8(p1a, p2)
        val simFar = OnDeviceEmbeddingEngine.cosineSimilarityInt8(p1a, p3)
        assertTrue("Expected JL close cosine > 0.88, got $simClose", simClose > 0.88f)
        assertTrue("Expected JL orthogonal cosine < 0.45, got $simFar", simFar < 0.45f)

        // Reject wrong dims (including mistaken 128-d raw model output), NaN, zero norm
        assertTrue(runCatching { OnDeviceEmbeddingEngine.projectModelOutputTo128(FloatArray(128) { 1f }) }.isFailure)
        assertTrue(runCatching { OnDeviceEmbeddingEngine.projectModelOutputTo128(FloatArray(512) { 1f }) }.isFailure)
        assertTrue(runCatching { OnDeviceEmbeddingEngine.projectModelOutputTo128(FloatArray(1024) { if (it == 3) Float.POSITIVE_INFINITY else 1f }) }.isFailure)
        assertTrue(runCatching { OnDeviceEmbeddingEngine.projectModelOutputTo128(FloatArray(1024)) }.isFailure)
    }

    @Test
    fun deepIndexSchedulerPolicy_handlesExponentialBackoffTerminalFailureAndFairSplit() {
        val now = 1_000_000_000L
        val r1 = DeepIndexSchedulerPolicy.computeRetryAfterMs(1, now)
        val r2 = DeepIndexSchedulerPolicy.computeRetryAfterMs(2, now)
        val r3 = DeepIndexSchedulerPolicy.computeRetryAfterMs(3, now)
        val rCap = DeepIndexSchedulerPolicy.computeRetryAfterMs(20, now)

        assertEquals(now + 15L * 60_000L, r1)
        assertEquals(now + 30L * 60_000L, r2)
        assertEquals(now + 60L * 60_000L, r3)
        assertEquals(now + 24L * 3600_000L, rCap)

        assertEquals("PENDING", DeepIndexSchedulerPolicy.nextStatusAfterFailure(1))
        assertEquals("PENDING", DeepIndexSchedulerPolicy.nextStatusAfterFailure(2))
        assertEquals("FAILED", DeepIndexSchedulerPolicy.nextStatusAfterFailure(DeepIndexSchedulerPolicy.MAX_RETRY_ATTEMPTS))

        // Fair split guarantees video share when both queues are full
        val imgs = (1..30).toList()
        val vids = (1..20).toList()
        val (selI, selV) = DeepIndexSchedulerPolicy.selectFairBatch(imgs, vids, totalBudget = 24, minVideoShare = 8)
        assertEquals(16, selI.size)
        assertEquals(8, selV.size)

        // Surplus reallocation when videos are scarce
        val (selI2, selV2) = DeepIndexSchedulerPolicy.selectFairBatch(imgs, listOf(1, 2), totalBudget = 24, minVideoShare = 8)
        assertEquals(22, selI2.size)
        assertEquals(2, selV2.size)

        // Surplus reallocation when images are scarce
        val (selI3, selV3) = DeepIndexSchedulerPolicy.selectFairBatch(listOf(1, 2, 3), vids, totalBudget = 24, minVideoShare = 8)
        assertEquals(3, selI3.size)
        assertEquals(20, selV3.size)
    }

    @Test
    fun deepIndexSchedulerPolicy_schedulesBackoffWakeupAndContinuesOnPendingCursors() {
        val now = 1_000_000_000L
        val (retryOnCursor, _) = DeepIndexSchedulerPolicy.decideNextAction(
            thermalOrMemPaused = false,
            readyCount = 0,
            cursorsPending = true,
            backoffCount = 0,
            earliestRetryAfterMs = null,
            nowMs = now
        )
        assertEquals(DeepIndexSchedulerPolicy.WorkerOutcome.RETRY_IMMEDIATE, retryOnCursor)

        val (wakeup, delayMs) = DeepIndexSchedulerPolicy.decideNextAction(
            thermalOrMemPaused = false,
            readyCount = 0,
            cursorsPending = false,
            backoffCount = 2,
            earliestRetryAfterMs = now + 15L * 60_000L,
            nowMs = now
        )
        assertEquals(DeepIndexSchedulerPolicy.WorkerOutcome.SCHEDULE_BACKOFF_WAKEUP, wakeup)
        assertEquals(15L * 60_000L, delayMs)

        val (complete, _) = DeepIndexSchedulerPolicy.decideNextAction(
            thermalOrMemPaused = false,
            readyCount = 0,
            cursorsPending = false,
            backoffCount = 0,
            earliestRetryAfterMs = null,
            nowMs = now
        )
        assertEquals(DeepIndexSchedulerPolicy.WorkerOutcome.COMPLETE, complete)
    }

    @Test
    fun stalePruningGuard_blocksPruningOnTruncatedOrPartialPermissionScan() {
        assertTrue(MediaIndexMigrations.shouldPruneCollection(isFullPermission = true, hasMore = false, queryFailed = false))
        assertFalse(MediaIndexMigrations.shouldPruneCollection(isFullPermission = true, hasMore = true, queryFailed = false))
        assertFalse(MediaIndexMigrations.shouldPruneCollection(isFullPermission = false, hasMore = false, queryFailed = false))
        assertFalse(MediaIndexMigrations.shouldPruneCollection(isFullPermission = true, hasMore = false, queryFailed = true))
    }

    @Test
    fun mediaIndexMigrations_sqlScriptsCoverV1ToV7WithoutDestructiveOps() {
        val allSql = MediaIndexMigrations.MIGRATION_1_2_SQL +
            MediaIndexMigrations.MIGRATION_2_3_SQL +
            MediaIndexMigrations.MIGRATION_3_4_SQL +
            MediaIndexMigrations.MIGRATION_4_5_SQL +
            MediaIndexMigrations.MIGRATION_5_6_SQL +
            MediaIndexMigrations.MIGRATION_6_7_SQL
        assertTrue(allSql.size >= 35)
        assertTrue(allSql.none { it.contains("DROP TABLE", ignoreCase = true) })
        assertTrue(MediaIndexMigrations.MIGRATION_5_6_SQL.any { it.contains("deep_index_cursor") })
        assertTrue(MediaIndexMigrations.MIGRATION_5_6_SQL.any { it.contains("ocrShieldState") })
        assertTrue(MediaIndexMigrations.MIGRATION_5_6_SQL.any { it.contains("userProtectionOverride") })
        assertTrue(MediaIndexMigrations.MIGRATION_6_7_SQL.any { it.contains("permissionScope") })
        assertTrue(MediaIndexMigrations.MIGRATION_6_7_SQL.any { it.contains("scanGeneration") })
        assertTrue(MediaIndexMigrations.MIGRATION_6_7_SQL.any { it.contains("highWaterDateAddedSec") })
        assertTrue(MediaIndexMigrations.MIGRATION_6_7_SQL.any { it.contains("idx_media_size_head") })
        assertTrue(MediaIndexMigrations.MIGRATION_6_7_SQL.any { it.contains("idx_media_emb_ver") })
        assertTrue(MediaIndexMigrations.MIGRATION_6_7_SQL.any { it.contains("idx_media_deep_queue") })
    }

    @Test
    fun ocrShield_marksEmptyAndFailedOcrAsUncertainAndBlocksBatchClean() {
        val emptyEval = ScreenshotShieldClassifier.evaluateScreenshot(ocrText = "   ", ocrSucceeded = true)
        assertEquals(OcrShieldState.UNKNOWN_UNCERTAIN, emptyEval.state)
        assertFalse(emptyEval.isDisposableExpired)

        val failEval = ScreenshotShieldClassifier.evaluateScreenshot(ocrText = "", ocrSucceeded = false)
        assertEquals(OcrShieldState.OCR_FAILED, failEval.state)

        val uncertainItem = makeTestItem("sc_unknown", 1_765_000_000_000L).copy(
            isScreenshot = true,
            ocrAnalyzed = true,
            ocrShieldState = OcrShieldState.UNKNOWN_UNCERTAIN
        )
        assertTrue(uncertainItem.isBatchCleanBlockedByOcr)

        val failedItem = uncertainItem.copy(id = "sc_fail", ocrAnalyzed = false, ocrShieldState = OcrShieldState.OCR_FAILED)
        assertTrue(failedItem.isBatchCleanBlockedByOcr)

        val clearItem = uncertainItem.copy(id = "sc_clear", ocrShieldState = OcrShieldState.CLEAR_NORMAL)
        assertFalse(clearItem.isBatchCleanBlockedByOcr)
    }

    @Test
    fun ocrShield_manualUserProtectionOverridesAlgorithmAndPreferenceLearner() {
        val baseTs = 1_765_000_000_000L
        val lockedNormal = makeTestItem("sc_locked", baseTs).copy(
            isScreenshot = true,
            ocrAnalyzed = true,
            ocrShieldState = OcrShieldState.DISPOSABLE_EXPIRED,
            isDisposableExpired = true,
            userProtectionOverride = 1,
            embeddingInt8 = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(28),
            embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK
        )
        assertTrue(lockedNormal.isEffectivelyProtected)
        assertTrue(lockedNormal.isBatchCleanBlockedByOcr)

        val trashed = (0 until 3).map { idx ->
            makeTestItem("t_$idx", baseTs - idx * 7_200_000L, status = PhotoStatus.TRASHED).copy(
                embeddingInt8 = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(4 + idx),
                embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK
            )
        }
        val normalJunk1 = makeTestItem("j1", baseTs - 30_000_000L).copy(
            embeddingInt8 = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(28),
            embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK
        )
        val normalJunk2 = makeTestItem("j2", baseTs - 35_000_000L).copy(
            embeddingInt8 = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(29),
            embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK
        )
        val rec = PreferenceLearner.recommendSimilarJunk(trashed + lockedNormal + normalJunk1 + normalJunk2)
        assertNotNull(rec)
        val recIds = rec!!.candidates.map { it.id }.toSet()
        assertFalse("Manually locked item must never be recommended by PreferenceLearner", recIds.contains("sc_locked"))
        assertTrue(recIds.contains("j1"))
    }

    private data class FakeMediaRow(
        val id: String,
        val mediaId: Long,
        val dateAddedSec: Long,
        val item: PhotoItem
    )

    private fun fakeQueryPage(
        rows: List<FakeMediaRow>,
        cursorDate: Long?,
        cursorId: Long?,
        stopDate: Long?,
        stopId: Long?,
        limit: Int
    ): MediaStoreScanner.MediaPageResult {
        val sorted = rows.sortedWith(
            compareByDescending<FakeMediaRow> { it.dateAddedSec }.thenByDescending { it.mediaId }
        )
        val filtered = sorted.filter { r ->
            val okUpper = if (cursorDate != null && cursorId != null) {
                r.dateAddedSec < cursorDate || (r.dateAddedSec == cursorDate && r.mediaId < cursorId)
            } else true
            val okLower = if (stopDate != null && stopId != null) {
                r.dateAddedSec > stopDate || (r.dateAddedSec == stopDate && r.mediaId > stopId)
            } else true
            okUpper && okLower
        }
        val page = filtered.take(limit)
        val hasMore = filtered.size > limit
        return MediaStoreScanner.MediaPageResult(
            items = page.map { it.item },
            nextCursorDateAddedSec = page.lastOrNull()?.dateAddedSec,
            nextCursorMediaId = page.lastOrNull()?.mediaId,
            hasMore = hasMore,
            queryFailed = false,
            firstDateAddedSec = page.firstOrNull()?.dateAddedSec,
            firstMediaId = page.firstOrNull()?.mediaId
        )
    }

    @Test
    fun paginationEngine_backfillsLargeLibraryWithSameTimestampTieBreakZeroLossZeroDup() = runBlocking {
        // 520 items with frequent same DATE_ADDED ties straddling pageSize=50 boundaries
        val store = (1..520).map { i ->
            val dateSec = 1_700_000_000L + (i / 7) * 10L
            FakeMediaRow("img_$i", i.toLong(), dateSec, makeTestItem("img_$i", dateSec * 1000L))
        }
        val persisted = LinkedHashSet<String>()
        var cursor = DeepIndexCursorEntity(mediaType = "IMAGE")
        var pages = 0
        while (true) {
            val step = DeepIndexPaginationEngine.stepCollection(
                mediaType = "IMAGE",
                currentScope = DeepIndexPaginationEngine.SCOPE_FULL,
                storedCursor = cursor,
                nowMs = 10_000L + pages,
                pageSize = 50,
                fetchPage = { cD, cI, sD, sI, lim -> fakeQueryPage(store, cD, cI, sD, sI, lim) },
                commitPage = { items, next ->
                    items.forEach { assertTrue("Duplicate item ${it.id}", persisted.add(it.id)) }
                    cursor = next
                }
            )
            pages++
            if (!step.hasMoreWork) break
            assertTrue("Pagination loop exceeded expected bound", pages <= 20)
        }
        assertEquals(520, persisted.size)
        assertTrue(cursor.passCompleted)
        assertEquals(DeepIndexPaginationEngine.SCOPE_FULL, cursor.permissionScope)
        assertEquals(11, pages)
    }

    @Test
    fun paginationEngine_deltaCatchUpDiscoversAll100NewItemsAfterCompletedPass() = runBlocking {
        val initial = (1..40).map { i ->
            FakeMediaRow("img_$i", i.toLong(), 1_700_000_000L + i, makeTestItem("img_$i", (1_700_000_000L + i) * 1000L))
        }
        val persisted = LinkedHashSet<String>()
        var cursor = DeepIndexCursorEntity(mediaType = "IMAGE")

        // Complete initial backfill
        var done = false
        while (!done) {
            val step = DeepIndexPaginationEngine.stepCollection(
                mediaType = "IMAGE",
                currentScope = DeepIndexPaginationEngine.SCOPE_FULL,
                storedCursor = cursor,
                nowMs = 100_000L,
                pageSize = 30,
                fetchPage = { cD, cI, sD, sI, lim -> fakeQueryPage(initial, cD, cI, sD, sI, lim) },
                commitPage = { items, next ->
                    items.forEach { persisted.add(it.id) }
                    cursor = next
                }
            )
            done = !step.hasMoreWork
        }
        assertEquals(40, persisted.size)
        val genBeforeDelta = cursor.scanGeneration
        assertEquals(1_700_000_040L, cursor.highWaterDateAddedSec)

        // Add 100 brand-new photos including same-second ties straddling pageSize=30
        val newItems = (41..140).map { i ->
            val dateSec = 1_700_000_041L + (i / 5)
            FakeMediaRow("img_$i", i.toLong(), dateSec, makeTestItem("img_$i", dateSec * 1000L))
        }
        val expanded = initial + newItems
        var fetchCalls = 0
        var deltaPages = 0
        var deltaDone = false
        while (!deltaDone) {
            val step = DeepIndexPaginationEngine.stepCollection(
                mediaType = "IMAGE",
                currentScope = DeepIndexPaginationEngine.SCOPE_FULL,
                storedCursor = cursor,
                nowMs = 200_000L + deltaPages,
                pageSize = 30,
                fetchPage = { cD, cI, sD, sI, lim ->
                    fetchCalls++
                    fakeQueryPage(expanded, cD, cI, sD, sI, lim)
                },
                commitPage = { items, next ->
                    items.forEach { assertTrue("Delta re-scanned existing ${it.id}", persisted.add(it.id)) }
                    cursor = next
                }
            )
            deltaPages++
            deltaDone = !step.hasMoreWork
            assertTrue("Delta loop runaway", deltaPages <= 10)
        }
        assertEquals(140, persisted.size)
        assertEquals(4, deltaPages)
        assertTrue(cursor.scanGeneration > genBeforeDelta)
        assertFalse(cursor.deltaInProgress)
        assertEquals(expanded.maxBy { it.dateAddedSec * 10000L + it.mediaId }.mediaId, cursor.highWaterMediaId)
    }

    @Test
    fun paginationEngine_partialToFullResetsCursorAndDiscoversPreviouslyHiddenMedia() = runBlocking {
        val fullStore = (1..120).map { i ->
            FakeMediaRow("img_$i", i.toLong(), 1_700_000_000L + i, makeTestItem("img_$i", (1_700_000_000L + i) * 1000L))
        }
        // User initially picks only 10 newest items in PARTIAL mode
        val partialStore = fullStore.takeLast(10)
        val persisted = LinkedHashSet<String>()
        var cursor = DeepIndexCursorEntity(mediaType = "IMAGE")

        val pStep = DeepIndexPaginationEngine.stepCollection(
            mediaType = "IMAGE",
            currentScope = DeepIndexPaginationEngine.SCOPE_PARTIAL,
            storedCursor = cursor,
            nowMs = 10_000L,
            pageSize = 50,
            fetchPage = { cD, cI, sD, sI, lim -> fakeQueryPage(partialStore, cD, cI, sD, sI, lim) },
            commitPage = { items, next ->
                items.forEach { persisted.add(it.id) }
                cursor = next
            }
        )
        assertEquals(10, persisted.size)
        assertTrue(pStep.updatedCursor.passCompleted)
        val partialGen = cursor.scanGeneration

        // User later re-selects additional OLDER items while staying in PARTIAL at a later timestamp
        val partialExpanded = fullStore.take(5) + partialStore
        DeepIndexPaginationEngine.stepCollection(
            mediaType = "IMAGE",
            currentScope = DeepIndexPaginationEngine.SCOPE_PARTIAL,
            storedCursor = cursor,
            nowMs = 20_000L,
            pageSize = 50,
            fetchPage = { cD, cI, sD, sI, lim -> fakeQueryPage(partialExpanded, cD, cI, sD, sI, lim) },
            commitPage = { items, next ->
                items.forEach { persisted.add(it.id) }
                cursor = next
            }
        )
        assertEquals(15, persisted.size)
        assertTrue("PARTIAL re-selection must bump scanGeneration", cursor.scanGeneration > partialGen)
        val genBeforeFull = cursor.scanGeneration

        // User expands permission to FULL: cursor must NOT skip the older 105 hidden items!
        var done = false
        while (!done) {
            val step = DeepIndexPaginationEngine.stepCollection(
                mediaType = "IMAGE",
                currentScope = DeepIndexPaginationEngine.SCOPE_FULL,
                storedCursor = cursor,
                nowMs = 30_000L,
                pageSize = 40,
                fetchPage = { cD, cI, sD, sI, lim -> fakeQueryPage(fullStore, cD, cI, sD, sI, lim) },
                commitPage = { items, next ->
                    items.forEach { persisted.add(it.id) }
                    cursor = next
                }
            )
            done = !step.hasMoreWork
        }
        assertEquals(120, persisted.size)
        assertEquals(DeepIndexPaginationEngine.SCOPE_FULL, cursor.permissionScope)
        assertTrue(cursor.scanGeneration > genBeforeFull)
    }

    @Test
    fun paginationEngine_queryFailureAndCommitCrashNeverAdvanceCursor() = runBlocking {
        val store = (1..60).map { i ->
            FakeMediaRow("img_$i", i.toLong(), 1_700_000_000L + i, makeTestItem("img_$i", (1_700_000_000L + i) * 1000L))
        }
        val persisted = LinkedHashSet<String>()
        var cursor = DeepIndexCursorEntity(mediaType = "IMAGE")

        // Page 1 succeeds (items 60..41)
        val first = DeepIndexPaginationEngine.stepCollection(
            mediaType = "IMAGE",
            currentScope = DeepIndexPaginationEngine.SCOPE_FULL,
            storedCursor = cursor,
            nowMs = 1_000L,
            pageSize = 20,
            fetchPage = { cD, cI, sD, sI, lim -> fakeQueryPage(store, cD, cI, sD, sI, lim) },
            commitPage = { items, next ->
                items.forEach { persisted.add(it.id) }
                cursor = next
            }
        )
        assertEquals(20, persisted.size)
        val savedCursorAfterP1 = first.updatedCursor

        // Page 2 query fails -> cursor must remain unchanged
        val failed = DeepIndexPaginationEngine.stepCollection(
            mediaType = "IMAGE",
            currentScope = DeepIndexPaginationEngine.SCOPE_FULL,
            storedCursor = cursor,
            nowMs = 2_000L,
            pageSize = 20,
            fetchPage = { _, _, _, _, _ ->
                MediaStoreScanner.MediaPageResult(emptyList(), null, null, hasMore = false, queryFailed = true)
            },
            commitPage = { _, _ -> throw AssertionError("commitPage must NOT run on queryFailed") }
        )
        assertTrue(failed.queryFailed)
        assertTrue(failed.hasMoreWork)
        assertEquals(savedCursorAfterP1, cursor)

        // Page 2 commit crashes midway -> simulated DB rollback leaves cursor unchanged
        val crashed = runCatching {
            DeepIndexPaginationEngine.stepCollection(
                mediaType = "IMAGE",
                currentScope = DeepIndexPaginationEngine.SCOPE_FULL,
                storedCursor = cursor,
                nowMs = 3_000L,
                pageSize = 20,
                fetchPage = { cD, cI, sD, sI, lim -> fakeQueryPage(store, cD, cI, sD, sI, lim) },
                commitPage = { _, _ -> throw RuntimeException("Simulated process death inside tx") }
            )
        }
        assertTrue(crashed.isFailure)
        assertEquals(savedCursorAfterP1, cursor)

        // Worker restarts and finishes all remaining pages with 100% coverage
        var done = false
        while (!done) {
            val step = DeepIndexPaginationEngine.stepCollection(
                mediaType = "IMAGE",
                currentScope = DeepIndexPaginationEngine.SCOPE_FULL,
                storedCursor = cursor,
                nowMs = 4_000L,
                pageSize = 20,
                fetchPage = { cD, cI, sD, sI, lim -> fakeQueryPage(store, cD, cI, sD, sI, lim) },
                commitPage = { items, next ->
                    items.forEach { assertTrue("Retry duplicated ${it.id}", persisted.add(it.id)) }
                    cursor = next
                }
            )
            done = !step.hasMoreWork
        }
        assertEquals(60, persisted.size)
    }

    @Test
    fun filterSafeBatchTrashCandidates_blocksProtectedAndUnknownOcrCentrally() {
        val baseTs = 1_765_000_000_000L
        val doc = makeTestItem("doc", baseTs).copy(isScreenshot = true, isProtectedDoc = true, ocrAnalyzed = true, ocrShieldState = OcrShieldState.PROTECTED)
        val locked = makeTestItem("locked", baseTs).copy(userProtectionOverride = 1)
        val unknown = makeTestItem("unknown", baseTs).copy(isScreenshot = true, ocrAnalyzed = true, ocrShieldState = OcrShieldState.UNKNOWN_UNCERTAIN)
        val failed = makeTestItem("failed", baseTs).copy(isScreenshot = true, ocrAnalyzed = false, ocrShieldState = OcrShieldState.OCR_FAILED)
        val expired = makeTestItem("expired", baseTs).copy(isScreenshot = true, ocrAnalyzed = true, ocrShieldState = OcrShieldState.DISPOSABLE_EXPIRED, isDisposableExpired = true)
        val clear = makeTestItem("clear", baseTs).copy(isScreenshot = true, ocrAnalyzed = true, ocrShieldState = OcrShieldState.CLEAR_NORMAL)
        val unlocked = makeTestItem("unlocked", baseTs).copy(isScreenshot = true, ocrAnalyzed = true, ocrShieldState = OcrShieldState.UNKNOWN_UNCERTAIN, userProtectionOverride = -1)
        val normalVideo = makeTestItem("vid", baseTs, mediaType = MediaType.VIDEO)

        val res = filterSafeBatchTrashCandidates(listOf(doc, locked, unknown, failed, expired, clear, unlocked, normalVideo))
        assertEquals(setOf("expired", "clear", "unlocked", "vid"), res.safeCandidates.map { it.id }.toSet())
        assertEquals(2, res.blockedProtectedCount)
        assertEquals(2, res.blockedUnknownOcrCount)
        assertEquals(4, res.totalBlockedCount)
    }

    @Test
    fun galleryPermissionState_modelsAllAndroid13And14CombinationsAccurately() {
        val full14 = evaluateGalleryPermissionState(34, true, true, false, false)
        assertEquals(GalleryAccessMode.FULL_ALL, full14.mode)
        assertEquals("FULL", full14.imageScope)
        assertEquals("FULL", full14.videoScope)

        val fullImgPartialVid = evaluateGalleryPermissionState(34, true, false, true, false)
        assertEquals(GalleryAccessMode.FULL_IMAGES_PARTIAL_VIDEOS, fullImgPartialVid.mode)
        assertTrue(fullImgPartialVid.canReadImages && fullImgPartialVid.canReadVideos)
        assertEquals("FULL", fullImgPartialVid.imageScope)
        assertEquals("PARTIAL", fullImgPartialVid.videoScope)
        assertTrue(fullImgPartialVid.summaryLabel.contains("视频"))

        val fullVidPartialImg = evaluateGalleryPermissionState(34, false, true, true, false)
        assertEquals(GalleryAccessMode.FULL_VIDEOS_PARTIAL_IMAGES, fullVidPartialImg.mode)
        assertTrue(fullVidPartialImg.canReadImages && fullVidPartialImg.canReadVideos)
        assertEquals("PARTIAL", fullVidPartialImg.imageScope)
        assertEquals("FULL", fullVidPartialImg.videoScope)
        assertTrue(fullVidPartialImg.summaryLabel.contains("图片"))

        val partialOnly = evaluateGalleryPermissionState(34, false, false, true, false)
        assertEquals(GalleryAccessMode.PARTIAL_USER_SELECTED, partialOnly.mode)
        assertEquals("PARTIAL", partialOnly.imageScope)
        assertEquals("PARTIAL", partialOnly.videoScope)

        val none14 = evaluateGalleryPermissionState(34, false, false, false, false)
        assertEquals(GalleryAccessMode.NONE, none14.mode)
        assertNull(none14.imageScope)
        assertNull(none14.videoScope)

        val img33 = evaluateGalleryPermissionState(33, true, false, false, false)
        assertEquals(GalleryAccessMode.IMAGES_ONLY, img33.mode)
        assertEquals("FULL", img33.imageScope)
        assertNull(img33.videoScope)

        val vid33 = evaluateGalleryPermissionState(33, false, true, false, false)
        assertEquals(GalleryAccessMode.VIDEOS_ONLY, vid33.mode)
        assertNull(vid33.imageScope)
        assertEquals("FULL", vid33.videoScope)

        assertEquals(GalleryAccessMode.FULL_ALL, evaluateGalleryPermissionState(33, true, true, false, false).mode)
        assertEquals(GalleryAccessMode.FULL_ALL, evaluateGalleryPermissionState(32, false, false, false, true).mode)
        assertEquals(GalleryAccessMode.NONE, evaluateGalleryPermissionState(32, false, false, false, false).mode)
    }

    @Test
    fun resumePermissionAction_refreshesAndroid14PartialSelectionEvenWhenGrantsUnchanged() {
        val partialOnly = evaluateGalleryPermissionState(34, false, false, true, false)
        val hybridImgFullVidPartial = evaluateGalleryPermissionState(34, true, false, true, false)
        val fullAll = evaluateGalleryPermissionState(34, true, true, false, false)
        val none = evaluateGalleryPermissionState(34, false, false, false, false)

        // Cold start: no redundant reset/rescan when grants didn't change
        val coldPartial = decideResumePermissionAction(
            prev = partialOnly,
            latest = partialOnly,
            returnedFromBackground = false,
            inRealGalleryUi = true
        )
        assertFalse(coldPartial.shouldResetCursors)
        assertFalse(coldPartial.shouldRescanGallery)
        assertFalse(coldPartial.shouldFallbackToSandbox)

        // Return from background in PARTIAL_USER_SELECTED: refresh even when booleans match
        val bgPartial = decideResumePermissionAction(
            prev = partialOnly,
            latest = partialOnly,
            returnedFromBackground = true,
            inRealGalleryUi = true
        )
        assertTrue(bgPartial.shouldResetCursors)
        assertTrue(bgPartial.shouldRescanGallery)
        assertFalse(bgPartial.shouldFallbackToSandbox)

        // Return from background in hybrid FULL_IMAGES_PARTIAL_VIDEOS: refresh partial videos
        val bgHybrid = decideResumePermissionAction(
            prev = hybridImgFullVidPartial,
            latest = hybridImgFullVidPartial,
            returnedFromBackground = true,
            inRealGalleryUi = true
        )
        assertTrue(bgHybrid.shouldResetCursors)
        assertTrue(bgHybrid.shouldRescanGallery)

        // Return from background in FULL_ALL: no unnecessary cursor reset
        val bgFull = decideResumePermissionAction(
            prev = fullAll,
            latest = fullAll,
            returnedFromBackground = true,
            inRealGalleryUi = true
        )
        assertFalse(bgFull.shouldResetCursors)
        assertFalse(bgFull.shouldRescanGallery)
        assertFalse(bgFull.shouldFallbackToSandbox)

        // Revocation FULL_ALL -> NONE: reset cursors and fall back to sandbox
        val revoked = decideResumePermissionAction(
            prev = fullAll,
            latest = none,
            returnedFromBackground = true,
            inRealGalleryUi = true
        )
        assertTrue(revoked.shouldResetCursors)
        assertFalse(revoked.shouldRescanGallery)
        assertTrue(revoked.shouldFallbackToSandbox)
    }

    @Test
    fun embeddingQuantization_preservesCosineSimilarityInInt8() {
        val v1 = FloatArray(128) { i -> kotlin.math.sin(i * 0.25).toFloat() }
        val v2 = FloatArray(128) { i -> kotlin.math.sin(i * 0.25 + 0.1).toFloat() }
        val vOrtho = FloatArray(128) { i -> kotlin.math.cos(i * 1.9).toFloat() }

        val q1 = OnDeviceEmbeddingEngine.quantizeL2ToInt8(v1, 128)
        val q2 = OnDeviceEmbeddingEngine.quantizeL2ToInt8(v2, 128)
        val q3 = OnDeviceEmbeddingEngine.quantizeL2ToInt8(vOrtho, 128)

        assertEquals(128, q1.size)
        val simClose = OnDeviceEmbeddingEngine.cosineSimilarityInt8(q1, q2)
        val simFar = OnDeviceEmbeddingEngine.cosineSimilarityInt8(q1, q3)
        assertTrue("Expected close cosine > 0.90, got $simClose", simClose > 0.90f)
        assertTrue("Expected orthogonal cosine < 0.40, got $simFar", simFar < 0.40f)
    }


    @Test
    fun embeddingQuantization_rejectsWrongDimensionNonFiniteAndZeroVectors() {
        val wrongDimension = runCatching {
            OnDeviceEmbeddingEngine.quantizeL2ToInt8(FloatArray(256) { 1f }, 128)
        }
        assertTrue(wrongDimension.isFailure)

        val nonFinite = runCatching {
            OnDeviceEmbeddingEngine.quantizeL2ToInt8(FloatArray(128) { if (it == 0) Float.NaN else 1f })
        }
        assertTrue(nonFinite.isFailure)

        val zeroVector = runCatching {
            OnDeviceEmbeddingEngine.quantizeL2ToInt8(FloatArray(128))
        }
        assertTrue(zeroVector.isFailure)
    }

    @Test
    fun burstSimilarity_doesNotCompareEmbeddingsFromDifferentModelVersions() {
        val baseTs = 1_765_000_000_000L
        val embedding = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(0)
        val modelV1 = makeTestItem("model_v1", baseTs).copy(
            embeddingInt8 = embedding,
            embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT
        )
        val fallback = makeTestItem(
            "fallback",
            baseTs - 1_000L,
            dHash = -1L
        ).copy(
            embeddingInt8 = embedding,
            embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK
        )
        assertFalse(ImageAnalyzer.areBurstSimilar(modelV1, fallback))
    }


    @Test
    fun preferenceLearner_doesNotMixDifferentEmbeddingVersions() {
        val baseTs = 1_765_000_000_000L
        val v1 = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(4)
        val trashed = (0 until 3).map { index ->
            makeTestItem("trashed_$index", baseTs - index * 7_200_000L, status = PhotoStatus.TRASHED)
                .copy(embeddingInt8 = v1, embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT)
        }
        val sameVersionCandidate = makeTestItem("candidate_v1", baseTs - 20_000_000L)
            .copy(embeddingInt8 = v1, embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT)
        val secondSameVersionCandidate = makeTestItem("candidate_v1_second", baseTs - 22_000_000L)
            .copy(embeddingInt8 = v1, embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT)
        val incompatibleCandidate = makeTestItem("candidate_fallback", baseTs - 25_000_000L)
            .copy(embeddingInt8 = v1, embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK)

        val recommendation = PreferenceLearner.recommendSimilarJunk(
            trashed + sameVersionCandidate + secondSameVersionCandidate + incompatibleCandidate
        )
        assertNotNull(recommendation)
        val ids = recommendation!!.candidates.map { it.id }.toSet()
        assertTrue(ids.contains("candidate_v1"))
        assertFalse(ids.contains("candidate_fallback"))
    }

    @Test
    fun preferenceLearner_recommendsSimilarJunkWithAntiOverfitAndShieldGuards() {
        val baseTs = 1_765_000_000_000L
        val trashed1 = makeTestItem("t1", baseTs, status = PhotoStatus.TRASHED)
            .copy(embeddingInt8 = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(4), embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK)
        val trashed2 = makeTestItem("t2", baseTs - 7_200_000L, status = PhotoStatus.TRASHED)
            .copy(embeddingInt8 = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(5), embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK)
        val trashed3 = makeTestItem("t3", baseTs - 14_400_000L, status = PhotoStatus.TRASHED)
            .copy(embeddingInt8 = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(18), embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK)

        val pendingSimilar1 = makeTestItem("p_junk1", baseTs - 20_000_000L)
            .copy(embeddingInt8 = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(28), embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK)
        val pendingSimilar2 = makeTestItem("p_junk2", baseTs - 25_000_000L)
            .copy(embeddingInt8 = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(29), embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK)
        val pendingProtected = makeTestItem("p_shield", baseTs - 30_000_000L)
            .copy(isProtectedDoc = true, embeddingInt8 = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(28), embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK)
        val pendingUnrelated = makeTestItem("p_scenic", baseTs - 35_000_000L)
            .copy(embeddingInt8 = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(11), embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK)

        val rec = PreferenceLearner.recommendSimilarJunk(
            listOf(trashed1, trashed2, trashed3, pendingSimilar1, pendingSimilar2, pendingProtected, pendingUnrelated)
        )
        assertNotNull(rec)
        val recIds = rec!!.candidates.map { it.id }.toSet()
        assertTrue(recIds.contains("p_junk1"))
        assertTrue(recIds.contains("p_junk2"))
        assertFalse(recIds.contains("p_shield"))
        assertFalse(recIds.contains("p_scenic"))
    }
}
