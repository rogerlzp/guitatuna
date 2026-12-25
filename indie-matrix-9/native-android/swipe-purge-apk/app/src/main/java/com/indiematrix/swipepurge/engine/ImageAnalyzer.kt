package com.indiematrix.swipepurge.engine

import android.content.Context
import android.graphics.Bitmap
import com.indiematrix.swipepurge.model.MediaType
import com.indiematrix.swipepurge.model.PhotoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 端侧原生 Kotlin 计算机视觉分拣引擎 (`ImageAnalyzer.kt` · v3.2 Wave A+B 升级)：
 * 1. 64-bit dHash 感知哈希 + 中心加权拉普拉斯清晰度 + 非人像三分法构图美学分
 * 2. 反链式星形/Medoid 连拍聚类（杜绝并查集传递漂移；融合 LiteRT 128 维语义向量拯救跨角度连拍）
 * 3. 人像连拍：脸域 ROI 局部锐度 + 欧拉姿态惩罚 + 全员最低睁眼约束
 * 4. 截屏 OCR：护盾优先 + 过期短命码雷达；视频：3 帧视觉重复 & 误录检测
 */
object ImageAnalyzer {

    const val SIMILAR_HAMMING_THRESHOLD = 10
    const val SEMANTIC_RESCUE_COSINE = 0.90f
    const val SEMANTIC_HYBRID_MIN_COSINE = 0.80f
    const val MAX_BURST_CLUSTER_SIZE = 12
    const val BLURRY_SHARPNESS_THRESHOLD = 18.0f
    const val LARGE_FILE_THRESHOLD_BYTES = 5L * 1024L * 1024L
    private const val SLIDING_WINDOW_SIZE = 24
    private const val BURST_TIME_WINDOW_MS = 15L * 60L * 1000L
    private const val FOREGROUND_EMBED_LIMIT = 120
    private const val FOREGROUND_VIDEO_FRAME_LIMIT = 40

    suspend fun analyzePhotos(
        context: Context,
        rawPhotos: List<PhotoItem>,
        onProgress: (analyzed: Int, total: Int) -> Unit = { _, _ -> }
    ): List<PhotoItem> {
        var latest = rawPhotos
        analyzeIncremental(
            context = context,
            items = rawPhotos,
            batchSize = 24
        ) { updated, _, done, total ->
            latest = updated
            onProgress(done, total)
        }
        return latest
    }

    suspend fun analyzeIncremental(
        context: Context,
        items: List<PhotoItem>,
        batchSize: Int = 24,
        onBatchAnalyzed: suspend (
            updatedAll: List<PhotoItem>,
            analyzedDelta: List<PhotoItem>,
            done: Int,
            totalToAnalyze: Int
        ) -> Unit
    ) = withContext(Dispatchers.Default) {
        if (items.isEmpty()) return@withContext

        val working = items.toMutableList()
        val videoDelta = ArrayList<PhotoItem>()
        val pendingIndices = ArrayList<Int>()

        for (i in working.indices) {
            val it = working[i]
            if (it.mediaType == MediaType.VIDEO) {
                if (!it.analyzed) {
                    val ready = it.copy(analyzed = true, isBlurry = false)
                    working[i] = ready
                    videoDelta.add(ready)
                }
            } else if (!it.analyzed) {
                pendingIndices.add(i)
            }
        }

        if (videoDelta.isNotEmpty() || pendingIndices.isEmpty()) {
            val clustered = clusterSimilarBursts(working)
            applyClusterSnapshot(working, clustered)
            onBatchAnalyzed(working.toList(), videoDelta, 0, pendingIndices.size)
            if (pendingIndices.isEmpty()) return@withContext
        }

        val total = pendingIndices.size
        var done = 0
        var embeddedThisRun = 0
        val safeBatch = batchSize.coerceAtLeast(1)
        val chunks = pendingIndices.chunked(safeBatch)

        suspend fun runOcrPass(targetIndices: List<Int>) {
            if (targetIndices.isEmpty()) return
            for (ocrChunk in targetIndices.chunked(20)) {
                val ocrDelta = ArrayList<PhotoItem>(ocrChunk.size)
                for (idx in ocrChunk) {
                    val item = working[idx]
                    if (item.ocrAnalyzed) continue
                    val ocrText: String
                    val ocrSucceeded: Boolean
                    if (item.isSandbox) {
                        ocrText = sandboxMockOcrText(item.sandboxSceneIndex)
                        ocrSucceeded = true
                    } else {
                        val bmp = MediaStoreScanner.loadBitmapForPhoto(context, item, targetMaxSide = 800)
                        if (bmp != null && !bmp.isRecycled) {
                            ocrText = OnDeviceVisionKit.recognizeScreenshotText(bmp)
                            ocrSucceeded = true
                        } else {
                            ocrText = ""
                            ocrSucceeded = false
                        }
                    }
                    // Fail-closed: never mark ocrAnalyzed = true if bitmap failed to load
                    if (!ocrSucceeded) continue
                    val shield = ScreenshotShieldClassifier.classify(ocrText, item.displayName)
                    val radar = ScreenshotShieldClassifier.classifyDisposable(
                        ocrText = ocrText,
                        displayName = item.displayName,
                        photoTimestampMs = item.dateTimestampMs
                    )
                    val sanitizedOcr = ScreenshotShieldClassifier.sanitizeOcrForPersistence(ocrText, shield.isProtected)
                    val updatedItem = item.copy(
                        isProtectedDoc = shield.isProtected,
                        protectedReason = if (shield.isProtected) "${shield.category}·${shield.matchedKeyword}" else "",
                        ocrText = sanitizedOcr,
                        isDisposableExpired = radar.isExpired,
                        disposableReason = if (radar.isDisposable) radar.reason else "",
                        ocrAnalyzed = true
                    )
                    working[idx] = updatedItem
                    ocrDelta.add(updatedItem)
                }
                if (ocrDelta.isNotEmpty()) {
                    val clusteredAfterOcr = clusterSimilarBursts(working)
                    applyClusterSnapshot(working, clusteredAfterOcr)
                    onBatchAnalyzed(working.toList(), ocrDelta, done, total)
                }
            }
        }

        chunks.forEachIndexed { chunkIdx, chunk ->
            val delta = ArrayList<PhotoItem>(chunk.size)
            for (idx in chunk) {
                val item = working[idx]
                val sampleBmp = MediaStoreScanner.loadBitmapForPhoto(
                    context = context,
                    photo = item,
                    targetMaxSide = 256
                )

                val dHash: Long
                val sharpness: Float
                val quality: Float
                val aesthetic: Float
                var isDocLike = false
                var emb = item.embeddingInt8
                var embVer = item.embeddingVer

                if (sampleBmp != null && !sampleBmp.isRecycled) {
                    dHash = computeDHash64(sampleBmp)
                    val (sharp, qual, docHint) = analyzeQualityAndDocHint(sampleBmp)
                    sharpness = sharp
                    quality = qual
                    isDocLike = !item.isScreenshot && docHint
                    aesthetic = computeAestheticScore(sampleBmp)
                    if (item.isSandbox) {
                        emb = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(item.sandboxSceneIndex)
                        embVer = OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK
                    } else if (embVer in 0 until OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT &&
                        embeddedThisRun < FOREGROUND_EMBED_LIMIT
                    ) {
                        val out = OnDeviceEmbeddingEngine.extractEmbedding(context, sampleBmp)
                        emb = out.embedding
                        embVer = out.version
                        embeddedThisRun++
                    }
                } else {
                    dHash = item.id.hashCode().toLong() * 2654435761L
                    sharpness = 42f
                    quality = 42f
                    aesthetic = 50f
                    if (item.isSandbox) {
                        emb = OnDeviceEmbeddingEngine.computeSandboxSyntheticEmbedding(item.sandboxSceneIndex)
                        embVer = OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK
                    }
                }

                val hexStr = java.lang.Long.toUnsignedString(dHash, 16).padStart(16, '0')
                val isBlurry = !item.isScreenshot && sharpness < BLURRY_SHARPNESS_THRESHOLD
                val updatedItem = item.copy(
                    dHash = dHash,
                    dHashHex = hexStr,
                    sharpnessScore = sharpness,
                    qualityScore = quality,
                    aestheticScore = aesthetic,
                    embeddingInt8 = emb,
                    embeddingVer = embVer,
                    isBlurry = isBlurry,
                    isSuspectedDocPhoto = isDocLike,
                    analyzed = true
                )
                working[idx] = updatedItem
                delta.add(updatedItem)
                done++
            }
            val shouldRecluster = chunkIdx == 0 || chunkIdx == chunks.lastIndex || (chunkIdx % 4 == 0)
            if (shouldRecluster) {
                val clustered = clusterSimilarBursts(working)
                applyClusterSnapshot(working, clustered)
            }
            onBatchAnalyzed(working.toList(), delta, done, total)

            // Prioritize screenshot OCR shield right after the first 24-item batch
            if (chunkIdx == 0) {
                val earlyScreenshots = working.indices.filter { idx ->
                    val it = working[idx]
                    it.mediaType == MediaType.IMAGE && it.isScreenshot && !it.ocrAnalyzed
                }.take(160)
                runOcrPass(earlyScreenshots)
            }
        }

        // Phase B: Remaining screenshots + blurry suspected document photos (camera shots of IDs/invoices/contracts)
        val remainingOcrTargets = working.indices.filter { idx ->
            val it = working[idx]
            it.mediaType == MediaType.IMAGE &&
                !it.ocrAnalyzed &&
                (it.isScreenshot || (it.isSuspectedDocPhoto && it.isBlurry))
        }.take(80)
        runOcrPass(remainingOcrTargets)

        // Phase C: Offline ML Kit ACCURATE Face Detection ONLY for multi-photo burst groups
        val clusteredNow = clusterSimilarBursts(working)
        for (i in clusteredNow.indices) {
            working[i] = clusteredNow[i]
        }
        val faceTargets = working.indices.filter { idx ->
            val it = working[idx]
            it.mediaType == MediaType.IMAGE && it.similarGroupId != null && !it.faceAnalyzed
        }
        if (faceTargets.isNotEmpty()) {
            val faceDelta = ArrayList<PhotoItem>(faceTargets.size)
            for (idx in faceTargets) {
                val item = working[idx]
                val eval = if (item.isSandbox) {
                    sandboxMockFaceEval(item.sandboxSceneIndex, item.sharpnessScore)
                } else {
                    val bmp = MediaStoreScanner.loadBitmapForPhoto(context, item, targetMaxSide = 512)
                    if (bmp != null && !bmp.isRecycled) {
                        OnDeviceVisionKit.evaluateFace(bmp, item.sharpnessScore)
                    } else {
                        FaceEvalResult(0, -1f, -1f, 0f)
                    }
                }
                val updatedItem = item.copy(
                    faceCount = eval.faceCount,
                    eyesOpenProb = eval.eyesOpenProb,
                    smileProb = eval.smileProb,
                    faceScore = eval.faceScore,
                    faceSharpness = eval.faceSharpness,
                    facePosePenalty = eval.facePosePenalty,
                    faceAnalyzed = true
                )
                working[idx] = updatedItem
                faceDelta.add(updatedItem)
            }
            val reclustered = clusterSimilarBursts(working)
            onBatchAnalyzed(reclustered, faceDelta, total, total)
        }

        // Phase D: Video 3-frame health & cross-reencode visual duplicate check (capped foreground)
        val videoTargets = working.indices.filter { idx ->
            val it = working[idx]
            it.mediaType == MediaType.VIDEO && !it.videoAnalyzed
        }.take(FOREGROUND_VIDEO_FRAME_LIMIT)
        if (videoTargets.isNotEmpty()) {
            val vidDelta = ArrayList<PhotoItem>(videoTargets.size)
            for (idx in videoTargets) {
                val item = working[idx]
                val vf = VideoIntelligenceEngine.analyzeVideoFrames(context, item)
                val updatedItem = item.copy(
                    videoHash0 = vf.hash0,
                    videoHash1 = vf.hash1,
                    videoHash2 = vf.hash2,
                    isAccidentalClip = vf.isAccidentalClip,
                    accidentalReason = vf.accidentalReason,
                    videoAnalyzed = true
                )
                working[idx] = updatedItem
                vidDelta.add(updatedItem)
            }
            val withVideoDups = VideoIntelligenceEngine.groupVisualDuplicateVideos(clusterSimilarBursts(working))
            onBatchAnalyzed(withVideoDups, vidDelta, total, total)
        }
    }

    /**
     * 人像连拍综合评分（纯 Kotlin，可单测 · Wave A 升级）：
     * - 全员最低睁眼概率占 42%、微笑占 18%、人脸 ROI 局部锐度占 25%、整图质量占 15%
     * - 闭眼 (< 0.50) 扣 32 分；侧脸/俯仰 posePenalty 额外扣分
     */
    fun computeFaceScore(
        eyesOpenProb: Float,
        smileProb: Float,
        faceSharpness: Float,
        qualityScore: Float = faceSharpness,
        posePenalty: Float = 0f
    ): Float {
        val eyes = if (eyesOpenProb >= 0f) eyesOpenProb.coerceIn(0f, 1f) else 0.7f
        val smile = if (smileProb >= 0f) smileProb.coerceIn(0f, 1f) else 0.3f
        val fSharpNorm = (faceSharpness / 100f).coerceIn(0f, 1f)
        val qNorm = (qualityScore / 100f).coerceIn(0f, 1f)
        val blinkPenalty = if (eyesOpenProb in 0f..0.499f) 32f else 0f
        return (100f * (0.42f * eyes + 0.18f * smile + 0.25f * fSharpNorm + 0.15f * qNorm) - blinkPenalty - posePenalty)
            .coerceIn(0f, 100f)
    }

    private fun sandboxMockOcrText(sceneIndex: Int): String = when (sceneIndex) {
        4 -> "丰巢取件码 8492 请及时取件"
        5 -> "外卖满减神券已过期 满30减15"
        17 -> "电子发票 发票号码 26001122 转账成功 电子回执"
        18 -> "高铁候补车次详情 2026-10-01 已核销"
        21 -> "银行卡备用密码与恢复密钥 请勿外泄"
        28 -> "菜鸟驿站 取件码 3-2-1048"
        29 -> "限时优惠券已失效 代金券 满100减20"
        else -> ""
    }

    private fun sandboxMockFaceEval(sceneIndex: Int, sharpness: Float): FaceEvalResult = when (sceneIndex) {
        // Burst Group B (8..10): Shot 8 sharpest overall but blinking & side-turned; shot 9 smiling open-eyed best!
        8 -> FaceEvalResult(2, 0.12f, 0.35f, computeFaceScore(0.12f, 0.35f, 52f, sharpness, 9f), 52f, 9f)
        9 -> FaceEvalResult(2, 0.96f, 0.91f, computeFaceScore(0.96f, 0.91f, 78f, sharpness, 1f), 78f, 1f)
        10 -> FaceEvalResult(2, 0.80f, 0.22f, computeFaceScore(0.80f, 0.22f, 64f, sharpness, 3f), 64f, 3f)
        else -> FaceEvalResult(0, -1f, -1f, 0f)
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
     * 拉普拉斯算子清晰度评分 (0..100)
     */
    fun computeLaplacianSharpness(source: Bitmap): Float {
        return computeQualityMetrics(source).first
    }

    /**
     * Pure Kotlin heuristic identifying paper/screen document photos from luminance and saturation.
     */
    fun isLikelyDocumentLumaAndSat(luma255: FloatArray, sat01: FloatArray): Boolean {
        val n = minOf(luma255.size, sat01.size)
        if (n < 64) return false
        var bright = 0
        var dark = 0
        var satSum = 0.0
        for (i in 0 until n) {
            val l = luma255[i]
            if (l > 172f) bright++
            else if (l < 92f) dark++
            satSum += sat01[i].toDouble()
        }
        val brightRatio = bright.toFloat() / n.toFloat()
        val darkRatio = dark.toFloat() / n.toFloat()
        val meanSat = satSum / n.toDouble()
        return brightRatio >= 0.45f && darkRatio in 0.015f..0.40f && meanSat <= 0.18
    }

    /**
     * 中心加权拉普拉斯清晰度 + 曝光均衡综合评分（单次遍历同时产出文档翻拍初筛提示）
     */
    fun computeQualityMetrics(source: Bitmap): Pair<Float, Float> {
        val (sharp, qual, _) = analyzeQualityAndDocHint(source)
        return sharp to qual
    }

    private fun analyzeQualityAndDocHint(source: Bitmap): Triple<Float, Float, Boolean> {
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
        val sat = FloatArray(side * side)
        var lumaSum = 0.0
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val l = 0.299f * r + 0.587f * g + 0.114f * b
            gray[i] = l
            lumaSum += l
            val maxC = maxOf(r, maxOf(g, b))
            val minC = minOf(r, minOf(g, b))
            sat[i] = if (maxC > 0) (maxC - minC).toFloat() / maxC.toFloat() else 0f
        }
        val isDocLike = isLikelyDocumentLumaAndSat(gray, sat)
        val meanLuma = lumaSum / pixels.size

        var globalSum = 0.0
        var globalSumSq = 0.0
        var globalCount = 0
        var centerSum = 0.0
        var centerSumSq = 0.0
        var centerCount = 0

        val cMin = (side * 0.2f).toInt()
        val cMax = (side * 0.8f).toInt()

        for (y in 1 until (side - 1)) {
            val row = y * side
            val inCenterY = y in cMin..cMax
            for (x in 1 until (side - 1)) {
                val center = gray[row + x]
                val lap = gray[row - side + x] +
                    gray[row + side + x] +
                    gray[row + x - 1] +
                    gray[row + x + 1] -
                    4f * center
                val v = lap.toDouble()
                globalSum += v
                globalSumSq += v * v
                globalCount++
                if (inCenterY && x in cMin..cMax) {
                    centerSum += v
                    centerSumSq += v * v
                    centerCount++
                }
            }
        }

        if (globalCount == 0) return Triple(50f, 50f, isDocLike)
        val gMean = globalSum / globalCount
        val gVar = (globalSumSq / globalCount - gMean * gMean).coerceAtLeast(0.0)
        val gSharp = (sqrt(gVar).toFloat() * 1.65f).coerceIn(1.0f, 99.5f)

        val cSharp = if (centerCount > 0) {
            val cMean = centerSum / centerCount
            val cVar = (centerSumSq / centerCount - cMean * cMean).coerceAtLeast(0.0)
            (sqrt(cVar).toFloat() * 1.65f).coerceIn(1.0f, 99.5f)
        } else {
            gSharp
        }

        val exposurePenalty = when {
            meanLuma < 28.0 -> 0.72f
            meanLuma > 238.0 -> 0.76f
            else -> 1.0f
        }
        val weightedQuality = ((cSharp * 0.65f + gSharp * 0.35f) * exposurePenalty).coerceIn(1.0f, 99.5f)
        return Triple(gSharp, weightedQuality, isDocLike)
    }

    /**
     * 人脸框等任意 ROI 局部拉普拉斯清晰度（降采样至最大 96px 兼顾速度与精度）。
     */
    fun computeRegionLaplacianSharpness(
        source: Bitmap,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ): Float {
        if (source.isRecycled || source.width < 4 || source.height < 4) return 40f
        val x0 = left.coerceIn(0, source.width - 2)
        val y0 = top.coerceIn(0, source.height - 2)
        val x1 = right.coerceIn(x0 + 2, source.width)
        val y1 = bottom.coerceIn(y0 + 2, source.height)
        val w = x1 - x0
        val h = y1 - y0
        return runCatching {
            val crop = Bitmap.createBitmap(source, x0, y0, w, h)
            val maxSide = max(crop.width, crop.height)
            val scaled = if (maxSide > 96) {
                val ratio = 96f / maxSide.toFloat()
                Bitmap.createScaledBitmap(
                    crop,
                    (crop.width * ratio).toInt().coerceAtLeast(8),
                    (crop.height * ratio).toInt().coerceAtLeast(8),
                    true
                )
            } else {
                crop
            }
            val sharp = computeQualityMetrics(scaled).first
            if (scaled !== crop) scaled.recycle()
            if (crop !== source) crop.recycle()
            sharp
        }.getOrDefault(40f)
    }

    /**
     * 非人像轻量构图美学评分（三分法梯度质心 + 色彩饱和度层次 + 前后景分离度）。
     */
    fun computeAestheticScore(source: Bitmap): Float {
        val side = 64
        val scaled = if (source.width == side && source.height == side) {
            source
        } else {
            Bitmap.createScaledBitmap(source, side, side, true)
        }
        val pixels = IntArray(side * side)
        scaled.getPixels(pixels, 0, side, 0, 0, side, side)
        if (scaled !== source) scaled.recycle()

        val luma = FloatArray(side * side)
        val sat = FloatArray(side * side)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = ((c shr 16) and 0xFF) / 255f
            val g = ((c shr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            luma[i] = 0.299f * r + 0.587f * g + 0.114f * b
            val maxC = maxOf(r, maxOf(g, b))
            val minC = minOf(r, minOf(g, b))
            sat[i] = if (maxC > 0.001f) (maxC - minC) / maxC else 0f
        }
        return computeAestheticFromLumaAndSat(luma, sat, side)
    }

    /**
     * 纯 Kotlin 美学打分核心函数（可直接 JVM 单测）。
     */
    fun computeAestheticFromLumaAndSat(luma: FloatArray, sat: FloatArray, side: Int): Float {
        if (side < 6 || luma.size != side * side || sat.size != side * side) return 50f
        var energySum = 0.0
        var cxSum = 0.0
        var cySum = 0.0
        var centerEnergy = 0.0
        var borderEnergy = 0.0
        var centerCount = 0
        var borderCount = 0

        val cMin = side / 4
        val cMax = side - cMin
        for (y in 1 until (side - 1)) {
            val row = y * side
            for (x in 1 until (side - 1)) {
                val gx = abs(luma[row + x + 1] - luma[row + x - 1])
                val gy = abs(luma[row + side + x] - luma[row - side + x])
                val e = (gx + gy).toDouble()
                energySum += e
                cxSum += e * (x.toDouble() / side)
                cySum += e * (y.toDouble() / side)
                if (x in cMin..cMax && y in cMin..cMax) {
                    centerEnergy += e
                    centerCount++
                } else {
                    borderEnergy += e
                    borderCount++
                }
            }
        }

        // Flat gray / dead image guard
        val avgEnergy = energySum / ((side - 2) * (side - 2)).coerceAtLeast(1)
        val thirdsScore = if (energySum > 1e-4) {
            val cx = cxSum / energySum
            val cy = cySum / energySum
            val anchors = arrayOf(
                1.0 / 3.0 to 1.0 / 3.0,
                2.0 / 3.0 to 1.0 / 3.0,
                1.0 / 3.0 to 2.0 / 3.0,
                2.0 / 3.0 to 2.0 / 3.0
            )
            val dMin = anchors.minOf { (ax, ay) ->
                sqrt((cx - ax) * (cx - ax) + (cy - ay) * (cy - ay))
            }
            exp(-dMin / 0.22).toFloat().coerceIn(0f, 1f)
        } else {
            0.15f
        }

        // Saturation mean & variance balance
        val satMean = sat.average().toFloat()
        var satVar = 0.0
        for (s in sat) {
            val d = (s - satMean).toDouble()
            satVar += d * d
        }
        val satStd = sqrt(satVar / sat.size).toFloat()
        val colorScore = when {
            satStd < 0.03f && satMean < 0.06f -> 0.20f // flat gray
            satMean > 0.85f -> 0.50f // oversaturated neon
            else -> (0.45f * (satStd / 0.25f).coerceIn(0f, 1f) + 0.55f * (1f - abs(satMean - 0.35f) / 0.55f).coerceIn(0f, 1f))
                .coerceIn(0.2f, 1f)
        }

        // Subject-background separation
        val cAvg = centerEnergy / centerCount.coerceAtLeast(1)
        val bAvg = borderEnergy / borderCount.coerceAtLeast(1)
        val sepScore = if (avgEnergy < 0.015) {
            0.20f
        } else {
            ((cAvg / (bAvg + 0.01)) / 2.2).toFloat().coerceIn(0.25f, 1f)
        }

        return (100f * (0.40f * thirdsScore + 0.35f * colorScore + 0.25f * sepScore)).coerceIn(1f, 99.5f)
    }

    /**
     * 判断两张照片是否属于同一连拍候选对（融合 dHash 与 128 维语义向量）：
     * - 都有向量时：dHash<=10 且 cos>=0.80（防同布局异物误聚） OR cos>=0.90 且 dHash<=18（拯救跨角度连拍）
     * - 无向量时：退化为严格 dHash<=10
     */
    fun isSemanticBurstMatch(hamming: Int, cosine: Float?, embeddingVer: Int): Boolean {
        if (cosine == null) return hamming <= SIMILAR_HAMMING_THRESHOLD
        val t = EmbeddingThresholds.forVersion(embeddingVer)
        return (hamming <= t.hybridMaxHamming && cosine >= t.hybridMinCosine) ||
            (cosine >= t.rescueMinCosine && hamming <= t.rescueMaxHamming)
    }

    fun areBurstSimilar(a: PhotoItem, b: PhotoItem): Boolean {
        val h = hammingDistance(a.dHash, b.dHash)
        return if (OnDeviceEmbeddingEngine.areCompatibleEmbeddings(
                a.embeddingVer,
                a.embeddingInt8,
                b.embeddingVer,
                b.embeddingInt8
            )
        ) {
            val cos = OnDeviceEmbeddingEngine.cosineSimilarityInt8(
                a.embeddingInt8!!.bytes,
                b.embeddingInt8!!.bytes
            )
            isSemanticBurstMatch(h, cos, a.embeddingVer)
        } else {
            isSemanticBurstMatch(h, null, 0)
        }
    }

    /**
     * Copies cluster metadata from [clustered] back into [working] by index so partial
     * recluster intervals retain burst group fields between Phase A chunks.
     */
    fun applyClusterSnapshot(working: MutableList<PhotoItem>, clustered: List<PhotoItem>) {
        val n = min(working.size, clustered.size)
        for (i in 0 until n) {
            working[i] = clustered[i]
        }
    }

    /**
     * 反链式星形 / Medoid 连拍聚类（Wave A+B 升级）：
     * - 严格移除旧版「同月相邻 8 张」松散传递 union，杜绝 A~B~C~D 链式漂移
     * - 候选必须满足 |Δt| ≤ 15 分钟且最多 12 张/组
     * - 新成员入组必须同时匹配簇 Anchor 以及 ≥75% 既有成员（小簇 ≤4 要求 100% complete-linkage）
     * - 收尾重算 Medoid 并剔除离群点
     */
    fun clusterSimilarBursts(items: List<PhotoItem>): List<PhotoItem> {
        val updated = items.map { item ->
            item.copy(
                similarGroupId = null,
                similarGroupSize = 1,
                hammingToBest = 0,
                isBestInGroup = false
            )
        }.toMutableList()

        val candidates = updated.indices.filter { idx ->
            val it = updated[idx]
            if (it.mediaType != MediaType.IMAGE || !it.analyzed) return@filter false
            val bits = it.dHash.countOneBits()
            bits in 1..63
        }.sortedByDescending { updated[it].dateTimestampMs }

        val m = candidates.size
        if (m < 2) return updated

        val clusters = ArrayList<MutableList<Int>>()
        for (i in 0 until m) {
            val idxI = candidates[i]
            val itemI = updated[idxI]
            var matchedCluster: MutableList<Int>? = null
            var bestAnchorDist = Int.MAX_VALUE

            // Scan recent active clusters inside sliding window
            val startCluster = (clusters.size - SLIDING_WINDOW_SIZE).coerceAtLeast(0)
            for (cIdx in (clusters.size - 1) downTo startCluster) {
                val group = clusters[cIdx]
                if (group.size >= MAX_BURST_CLUSTER_SIZE) continue
                val anchor = updated[group.first()]
                if (abs(itemI.dateTimestampMs - anchor.dateTimestampMs) > BURST_TIME_WINDOW_MS) continue
                if (!areBurstSimilar(itemI, anchor)) continue

                val requiredMatches = if (group.size <= 4) group.size else ((group.size * 3) + 3) / 4
                val matchCount = group.count { memberIdx -> areBurstSimilar(itemI, updated[memberIdx]) }
                if (matchCount < requiredMatches) continue

                val hDist = hammingDistance(itemI.dHash, anchor.dHash)
                if (hDist < bestAnchorDist) {
                    bestAnchorDist = hDist
                    matchedCluster = group
                }
            }

            if (matchedCluster != null) {
                matchedCluster.add(idxI)
            } else {
                clusters.add(mutableListOf(idxI))
            }
        }

        // Recompute medoid & kick outliers
        val refinedGroups = ArrayList<List<Int>>()
        for (group in clusters) {
            if (group.size < 2) continue
            val medoidIdx = group.minByOrNull { cand ->
                group.sumOf { other -> hammingDistance(updated[cand].dHash, updated[other].dHash) }
            } ?: group.first()
            val cleaned = group.filter { idx -> idx == medoidIdx || areBurstSimilar(updated[idx], updated[medoidIdx]) }
            if (cleaned.size >= 2) {
                refinedGroups.add(cleaned)
            }
        }

        var nextGroupId = 1
        val multiGroups = refinedGroups.sortedByDescending { indices -> indices.maxOf { updated[it].dateTimestampMs } }

        for (indices in multiGroups) {
            val gid = nextGroupId++
            val hasPortrait = indices.any { updated[it].faceCount > 0 }
            val bestIdx = if (hasPortrait) {
                indices.maxWithOrNull(
                    compareBy<Int> { updated[it].eyesOpenProb >= 0.50f }
                        .thenBy { updated[it].faceScore }
                        .thenBy { updated[it].faceSharpness }
                        .thenBy { updated[it].qualityScore }
                        .thenBy { updated[it].sizeBytes }
                ) ?: indices.first()
            } else {
                indices.maxWithOrNull(
                    compareBy<Int> {
                        val aes = if (updated[it].aestheticScore >= 0f) updated[it].aestheticScore else updated[it].qualityScore
                        0.55f * updated[it].qualityScore + 0.45f * aes
                    }
                        .thenBy { updated[it].sharpnessScore }
                        .thenBy { updated[it].sizeBytes }
                ) ?: indices.first()
            }
            val bestHash = updated[bestIdx].dHash

            for (idx in indices) {
                val dist = hammingDistance(updated[idx].dHash, bestHash)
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
