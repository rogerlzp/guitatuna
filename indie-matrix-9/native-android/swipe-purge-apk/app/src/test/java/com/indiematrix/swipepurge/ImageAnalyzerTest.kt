package com.indiematrix.swipepurge

import com.indiematrix.swipepurge.engine.ExactDuplicateDetector
import com.indiematrix.swipepurge.engine.ImageAnalyzer
import com.indiematrix.swipepurge.engine.MediaStoreScanner
import com.indiematrix.swipepurge.engine.OnDeviceEmbeddingEngine
import com.indiematrix.swipepurge.engine.PreferenceLearner
import com.indiematrix.swipepurge.engine.ScreenshotShieldClassifier
import com.indiematrix.swipepurge.engine.VideoCompressor
import com.indiematrix.swipepurge.engine.VideoIntelligenceEngine
import com.indiematrix.swipepurge.model.Int8Embedding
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
        val p1 = makeTestItem("angle1", baseTs, dHash = 0x0000_0000_0000_0001L).copy(embeddingInt8 = embA, embeddingVer = 1)
        val p2 = makeTestItem("angle2", baseTs - 4_000L, dHash = 0x0000_0000_0000_7FFFL).copy(embeddingInt8 = embB, embeddingVer = 1)
        assertEquals(14, ImageAnalyzer.hammingDistance(p1.dHash, p2.dHash))

        val clustered = ImageAnalyzer.clusterSimilarBursts(listOf(p1, p2)).associateBy { it.id }
        assertNotNull(clustered["angle1"]?.similarGroupId)
        assertEquals(clustered["angle1"]?.similarGroupId, clustered["angle2"]?.similarGroupId)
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
            .copy(durationMs = 100_000L, videoHash0 = 0x3C7E_FF81L, videoHash1 = 0x3C7E_FF83L, videoHash2 = 0x1C7E_FF81L, videoAnalyzed = true)
        val vReencode = makeTestItem("v_wx", baseTs + 60_000L, sizeBytes = 42_000_000L, mediaType = MediaType.VIDEO)
            .copy(durationMs = 99_000L, videoHash0 = 0x3C7E_FF80L, videoHash1 = 0x3C7E_FF82L, videoHash2 = 0x1C7E_FF83L, videoAnalyzed = true)
        val vOther = makeTestItem("v_cat", baseTs, sizeBytes = 42_000_000L, mediaType = MediaType.VIDEO)
            .copy(durationMs = 20_000L, videoHash0 = 0xFFFF_0000L, videoHash1 = 0x00FF_FF00L, videoHash2 = 0xF0F0_0F0FL, videoAnalyzed = true)

        val grouped = VideoIntelligenceEngine.groupVisualDuplicateVideos(listOf(vOrig, vReencode, vOther)).associateBy { it.id }
        assertNotNull(grouped["v_orig"]?.videoDupGroupId)
        assertEquals(grouped["v_orig"]?.videoDupGroupId, grouped["v_wx"]?.videoDupGroupId)
        assertNull(grouped["v_cat"]?.videoDupGroupId)
    }

    @Test
    fun embeddingQuantization_preservesCosineSimilarityInInt8() {
        val v1 = FloatArray(256) { i -> kotlin.math.sin(i * 0.25).toFloat() }
        val v2 = FloatArray(256) { i -> kotlin.math.sin(i * 0.25 + 0.1).toFloat() }
        val vOrtho = FloatArray(256) { i -> kotlin.math.cos(i * 1.9).toFloat() }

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
    fun preferenceLearner_recommendsSimilarJunkWithAntiOverfitAndShieldGuards() {
        val baseTs = 1_765_000_000_000L
        val sandVer = OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK
        val trashed1 = makeTestItem("t1", baseTs, status = PhotoStatus.TRASHED)
            .copy(embeddingInt8 = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(4), embeddingVer = sandVer)
        val trashed2 = makeTestItem("t2", baseTs - 7_200_000L, status = PhotoStatus.TRASHED)
            .copy(embeddingInt8 = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(5), embeddingVer = sandVer)
        val trashed3 = makeTestItem("t3", baseTs - 14_400_000L, status = PhotoStatus.TRASHED)
            .copy(embeddingInt8 = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(18), embeddingVer = sandVer)

        val pendingSimilar1 = makeTestItem("p_junk1", baseTs - 20_000_000L)
            .copy(embeddingInt8 = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(28), embeddingVer = sandVer)
        val pendingSimilar2 = makeTestItem("p_junk2", baseTs - 25_000_000L)
            .copy(embeddingInt8 = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(29), embeddingVer = sandVer)
        val pendingProtected = makeTestItem("p_shield", baseTs - 30_000_000L)
            .copy(isProtectedDoc = true, embeddingInt8 = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(28), embeddingVer = sandVer)
        val pendingUnrelated = makeTestItem("p_scenic", baseTs - 35_000_000L)
            .copy(embeddingInt8 = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(11), embeddingVer = sandVer)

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

    @Test
    fun videoDuplicateGrouping_elects4kCameraOriginalAsCanonicalAndProtectsFromBatchTrash() {
        val baseTs = 1_765_000_000_000L
        val v4kCamera = makeTestItem("v_4k", baseTs, sizeBytes = 180_000_000L, mediaType = MediaType.VIDEO)
            .copy(
                width = 3840,
                height = 2160,
                relativePath = "DCIM/Camera/",
                durationMs = 100_000L,
                videoHash0 = 0x3C7E_FF81L,
                videoHash1 = 0x3C7E_FF83L,
                videoHash2 = 0x1C7E_FF81L,
                videoAnalyzed = true
            )
        val vWxCompressed = makeTestItem("v_wx", baseTs + 60_000L, sizeBytes = 42_000_000L, mediaType = MediaType.VIDEO)
            .copy(
                width = 1280,
                height = 720,
                relativePath = "Pictures/WeiXin/",
                durationMs = 99_000L,
                videoHash0 = 0x3C7E_FF80L,
                videoHash1 = 0x3C7E_FF82L,
                videoHash2 = 0x1C7E_FF83L,
                videoAnalyzed = true
            )
        val grouped = VideoIntelligenceEngine.groupVisualDuplicateVideos(listOf(vWxCompressed, v4kCamera))
            .associateBy { it.id }

        assertEquals(2, grouped["v_4k"]?.videoDupGroupSize)
        assertTrue(grouped["v_4k"]?.isCanonicalInVideoDup == true)
        assertTrue(grouped["v_4k"]?.isProtectedFromBatchTrash == true)
        assertFalse(grouped["v_wx"]?.isCanonicalInVideoDup == true)
        assertFalse(grouped["v_wx"]?.isProtectedFromBatchTrash == true)
    }

    @Test
    fun videoDuplicateGrouping_preventsTransitiveChainingDrift() {
        val baseTs = 1_765_000_000_000L
        // Non-zero base hash so va isn't filtered out as blank frames.
        // A->B mean hamming = 7 (<=8), B->C mean hamming = 7 (<=8), A->C mean hamming = 14 (>8)
        val va = makeTestItem("va", baseTs, mediaType = MediaType.VIDEO).copy(
            durationMs = 60_000L, videoHash0 = 0x10000L, videoHash1 = 0x10000L, videoHash2 = 0x10000L, videoAnalyzed = true
        )
        val vb = makeTestItem("vb", baseTs - 1_000L, mediaType = MediaType.VIDEO).copy(
            durationMs = 59_500L, videoHash0 = 0x1007FL, videoHash1 = 0x1007FL, videoHash2 = 0x1007FL, videoAnalyzed = true
        )
        val vc = makeTestItem("vc", baseTs - 2_000L, mediaType = MediaType.VIDEO).copy(
            durationMs = 59_000L, videoHash0 = 0x13FFFL, videoHash1 = 0x13FFFL, videoHash2 = 0x13FFFL, videoAnalyzed = true
        )
        val grouped = VideoIntelligenceEngine.groupVisualDuplicateVideos(listOf(va, vb, vc))
            .associateBy { it.id }
        assertNotNull(grouped["va"]?.videoDupGroupId)
        assertEquals(grouped["va"]?.videoDupGroupId, grouped["vb"]?.videoDupGroupId)
        assertNull(grouped["vc"]?.videoDupGroupId)
    }

    @Test
    fun filterOnThisDay_handlesCrossMonthNewYearBoundaryAndRejectsYesterdayDec31() {
        val jan1_2027 = Calendar.getInstance().apply {
            set(2027, Calendar.JANUARY, 1, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val yesterdayDec31_2026 = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 31, 18, 0, 0)
        }.timeInMillis
        val priorYearDec30_2025 = Calendar.getInstance().apply {
            set(2025, Calendar.DECEMBER, 30, 12, 0, 0)
        }.timeInMillis
        val priorYearJan3_2025 = Calendar.getInstance().apply {
            set(2025, Calendar.JANUARY, 3, 12, 0, 0)
        }.timeInMillis

        assertFalse(MediaStoreScanner.isOnThisDayTimestamp(yesterdayDec31_2026, jan1_2027))
        assertTrue(MediaStoreScanner.isOnThisDayTimestamp(priorYearDec30_2025, jan1_2027))
        assertTrue(MediaStoreScanner.isOnThisDayTimestamp(priorYearJan3_2025, jan1_2027))

        val filtered = MediaStoreScanner.filterOnThisDay(
            listOf(
                makeTestItem("yesterday", yesterdayDec31_2026),
                makeTestItem("dec30_2025", priorYearDec30_2025),
                makeTestItem("jan3_2025", priorYearJan3_2025)
            ),
            jan1_2027
        ).map { it.id }.toSet()
        assertEquals(setOf("dec30_2025", "jan3_2025"), filtered)
    }

    @Test
    fun embeddingVersionIsolation_preventsCrossSpaceComparisonBetweenLiteRtV2AndFallback() {
        val emb = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(0)
        assertFalse(
            OnDeviceEmbeddingEngine.areCompatibleEmbeddings(
                OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT, emb,
                OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK, emb
            )
        )
        assertFalse(
            OnDeviceEmbeddingEngine.areCompatibleEmbeddings(
                OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT, emb,
                OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT_V1, emb
            )
        )
        assertFalse(OnDeviceEmbeddingEngine.areCompatibleEmbeddings(0, emb, 0, emb))
        assertTrue(
            OnDeviceEmbeddingEngine.areCompatibleEmbeddings(
                OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT, emb,
                OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT, emb
            )
        )

        // Identical bytes but incompatible embeddingVer must NOT rescue a 14-bit dHash pair
        val baseTs = 1_765_000_000_000L
        val p1 = makeTestItem("p1", baseTs, dHash = 0x0000_0000_0000_0001L)
            .copy(embeddingInt8 = emb, embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT)
        val p2 = makeTestItem("p2", baseTs - 3_000L, dHash = 0x0000_0000_0000_7FFFL)
            .copy(embeddingInt8 = emb, embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK)
        assertFalse(ImageAnalyzer.areBurstSimilar(p1, p2))
    }

    @Test
    fun embeddingCenteredSignProjection_removesPositiveDcBiasAndPreservesSimilarity() {
        // Two orthogonal patterns shifted by a large positive DC offset (simulating Hard-Swish bias)
        val vA = FloatArray(1024) { i -> 10.0f + if (i % 2 == 0) 1.0f else -1.0f }
        val vANear = FloatArray(1024) { i -> 10.0f + if (i % 2 == 0) 0.95f else -0.95f }
        val vB = FloatArray(1024) { i -> 10.0f + if ((i / 2) % 2 == 0) 1.0f else -1.0f }

        val qA = OnDeviceEmbeddingEngine.projectAndQuantizeL2ToInt8(vA, 128)
        val qANear = OnDeviceEmbeddingEngine.projectAndQuantizeL2ToInt8(vANear, 128)
        val qB = OnDeviceEmbeddingEngine.projectAndQuantizeL2ToInt8(vB, 128)

        val simSame = OnDeviceEmbeddingEngine.cosineSimilarityInt8(qA, qANear)
        val simOrtho = OnDeviceEmbeddingEngine.cosineSimilarityInt8(qA, qB)
        assertTrue("Expected near cosine > 0.95, got $simSame", simSame > 0.95f)
        assertTrue("Expected orthogonal cosine < 0.35 after DC removal, got $simOrtho", kotlin.math.abs(simOrtho) < 0.35f)
    }

    @Test
    fun videoCompressor_resolveDisplayDimensionsSwaps90And270PortraitVideos() {
        val (w90, h90) = VideoCompressor.resolveDisplayDimensions(3840, 2160, 90)
        assertEquals(2160, w90)
        assertEquals(3840, h90)
        assertEquals(1920, VideoCompressor.computeTargetHeightForShortSide(w90, h90, 1080))

        val (w270, h270) = VideoCompressor.resolveDisplayDimensions(1920, 1080, 270)
        assertEquals(1080, w270)
        assertEquals(1920, h270)
        assertEquals(1280, VideoCompressor.computeTargetHeightForShortSide(w270, h270, 720))

        val (w0, h0) = VideoCompressor.resolveDisplayDimensions(3840, 2160, 0)
        assertEquals(3840, w0)
        assertEquals(2160, h0)
    }

    @Test
    fun screenshotShield_sanitizesProtectedOcrForPersistenceAndTightensDateExpiry() {
        assertEquals("", ScreenshotShieldClassifier.sanitizeOcrForPersistence("助记词 apple banana", isProtected = true))
        val scrubbed = ScreenshotShieldClassifier.sanitizeOcrForPersistence("卡号 6222021234567890123 取件码 8492", isProtected = false)
        assertFalse(scrubbed.contains("6222021234567890123"))
        assertTrue(scrubbed.contains("[已脱敏]"))

        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 23, 12, 0, 0)
        }.timeInMillis
        // Ordinary note mentioning a past date without disposable category or validity keyword must NOT be flagged
        val diary = ScreenshotShieldClassifier.classifyDisposable("2025-05-01 旅行备忘录 买机票", "", now, now)
        assertFalse(diary.isDisposable)
        assertFalse(diary.isExpired)
    }

    @Test
    fun preferenceLearner_isolatesEmbeddingVersionsAndSkipsProtectedBatchItems() {
        val baseTs = 1_765_000_000_000L
        val junkEmb = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(4)
        val t1 = makeTestItem("t1", baseTs, status = PhotoStatus.TRASHED)
            .copy(embeddingInt8 = junkEmb, embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT)
        val t2 = makeTestItem("t2", baseTs - 7_200_000L, status = PhotoStatus.TRASHED)
            .copy(embeddingInt8 = junkEmb, embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT)
        val t3 = makeTestItem("t3", baseTs - 14_400_000L, status = PhotoStatus.TRASHED)
            .copy(embeddingInt8 = junkEmb, embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT)

        val compat1 = makeTestItem("c1", baseTs - 20_000_000L)
            .copy(embeddingInt8 = junkEmb, embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT)
        val compat2 = makeTestItem("c2", baseTs - 21_000_000L)
            .copy(embeddingInt8 = junkEmb, embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT)
        val wrongVer = makeTestItem("wv", baseTs - 22_000_000L)
            .copy(embeddingInt8 = junkEmb, embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK)
        val bestFrame = makeTestItem("bf", baseTs - 23_000_000L)
            .copy(embeddingInt8 = junkEmb, embeddingVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT, isBestInGroup = true)

        val rec = PreferenceLearner.recommendSimilarJunk(listOf(t1, t2, t3, compat1, compat2, wrongVer, bestFrame))
        assertNotNull(rec)
        val ids = rec!!.candidates.map { it.id }.toSet()
        assertEquals(setOf("c1", "c2"), ids)
    }

    @Test
    fun sandboxGenerator_produces33ItemsWithExpectedMetadata() {
        val sandbox = MediaStoreScanner.generateSandbox24Photos()
        assertEquals(33, sandbox.size)
        assertTrue(sandbox.any { it.mediaType == MediaType.VIDEO })
        assertTrue(sandbox.any { it.isScreenshot })
    }
}
