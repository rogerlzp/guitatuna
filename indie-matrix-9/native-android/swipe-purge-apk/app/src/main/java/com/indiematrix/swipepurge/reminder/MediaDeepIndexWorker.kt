package com.indiematrix.swipepurge.reminder

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.indiematrix.swipepurge.data.MediaIndexEntity
import com.indiematrix.swipepurge.data.MediaIndexRepository
import com.indiematrix.swipepurge.engine.ImageAnalyzer
import com.indiematrix.swipepurge.engine.MediaStoreScanner
import com.indiematrix.swipepurge.engine.OnDeviceEmbeddingEngine
import com.indiematrix.swipepurge.engine.OnDeviceVisionKit
import com.indiematrix.swipepurge.engine.ScreenshotShieldClassifier
import com.indiematrix.swipepurge.engine.VideoIntelligenceEngine
import com.indiematrix.swipepurge.model.MediaType
import com.indiematrix.swipepurge.model.PhotoItem
import java.util.concurrent.TimeUnit

/**
 * 充电空闲后台深度索引器（v3.3.0）：
 * - 强制 NetworkType.NOT_REQUIRED（绝对零联网）
 * - 主路径直连 `dao.getPendingDeepIndex`，避免每次周期扫描 3000 行 MediaStore
 * - 同步计算 `dHash / dHashHex / isBlurry` 并自愈历史上 `analyzed=1 && dHash=0` 的脏行
 * - 写入仅走 `persistAnalysisEntities`（绝不覆盖用户 `status`）
 * - 充电且温控/内存安全时单次多批循环推进（最多 10 批 × 28 项 / ~3.3 分钟）
 * - 不在正常结束时强关全局 LiteRT Interpreter（仅低内存时释放），消除前台 use-after-close 竞态
 */
class MediaDeepIndexWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!hasSafeMemory()) return Result.retry()
        if (isDeviceWarm()) return Result.success()

        val repo = MediaIndexRepository(applicationContext)
        val deadlineMs = SystemClock.elapsedRealtime() + MAX_WALL_CLOCK_MS
        val retryFallbackBeforeMs = System.currentTimeMillis() - 7L * 86_400_000L

        return try {
            var expandedSeedDone = false
            // Cold-start seeding when DB has no real entries yet
            if (repo.countRealEntries() == 0) {
                val seededRaw = MediaStoreScanner.scanSystemGallery(
                    applicationContext,
                    maxImageCount = 15_000,
                    maxVideoCount = 4_000
                )
                expandedSeedDone = true
                if (seededRaw.isEmpty()) return Result.success()
                repo.mergeWithCache(seededRaw, isSandbox = false)
            }

            var batchCount = 0
            while (batchCount < MAX_BATCHES_PER_RUN &&
                !isStopped &&
                SystemClock.elapsedRealtime() < deadlineMs &&
                !isDeviceWarm() &&
                hasSafeMemory()
            ) {
                val pending = repo.getPendingDeepIndex(
                    currentEmbVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT,
                    retryFallbackBeforeMs = retryFallbackBeforeMs,
                    limit = BATCH_SIZE
                )
                if (pending.isEmpty()) {
                    if (!expandedSeedDone) {
                        expandedSeedDone = true
                        val expandedRaw = MediaStoreScanner.scanSystemGallery(
                            applicationContext,
                            maxImageCount = 15_000,
                            maxVideoCount = 4_000
                        )
                        if (expandedRaw.isNotEmpty()) {
                            repo.mergeWithCache(expandedRaw, isSandbox = false)
                            continue
                        }
                    }
                    break
                }

                val imageStoreIds = pending
                    .filter { it.mediaType == MediaType.IMAGE.name }
                    .mapNotNull { it.mediaStoreId }
                val videoStoreIds = pending
                    .filter { it.mediaType == MediaType.VIDEO.name }
                    .mapNotNull { it.mediaStoreId }
                val metadataById = (
                    MediaStoreScanner.queryItemsByIds(applicationContext, imageStoreIds, isVideo = false) +
                        MediaStoreScanner.queryItemsByIds(applicationContext, videoStoreIds, isVideo = true)
                    ).associateBy { it.id }

                val updatedEntities = ArrayList<MediaIndexEntity>(pending.size)
                val failedIds = ArrayList<String>()
                for (entity in pending) {
                    if (isStopped || SystemClock.elapsedRealtime() >= deadlineMs || isDeviceWarm() || !hasSafeMemory()) {
                        break
                    }
                    if (entity.mediaStoreId == null) {
                        failedIds.add(entity.id)
                        continue
                    }
                    val realItem = metadataById[entity.id]
                    if (realItem == null) {
                        failedIds.add(entity.id)
                        continue
                    }
                    val updated = processSingleEntity(entity, realItem)
                    if (updated != null) {
                        updatedEntities.add(updated)
                    } else {
                        failedIds.add(entity.id)
                    }
                }

                if (updatedEntities.isNotEmpty()) {
                    repo.persistAnalysisEntities(updatedEntities)
                }
                if (failedIds.isNotEmpty()) {
                    repo.touchUpdatedAt(failedIds)
                }
                batchCount++
            }
            Result.success()
        } catch (_: Throwable) {
            Result.retry()
        } finally {
            if (!hasSafeMemory()) {
                OnDeviceEmbeddingEngine.close()
            }
        }
    }

    private suspend fun processSingleEntity(
        entity: MediaIndexEntity,
        realItem: PhotoItem
    ): MediaIndexEntity? {
        val isVideo = entity.mediaType == MediaType.VIDEO.name

        return if (isVideo) {
            val vf = VideoIntelligenceEngine.analyzeVideoFrames(applicationContext, realItem)
            entity.copy(
                videoHash0 = vf.hash0,
                videoHash1 = vf.hash1,
                videoHash2 = vf.hash2,
                isAccidentalClip = vf.isAccidentalClip,
                accidentalReason = vf.accidentalReason,
                videoAnalyzed = true,
                analyzed = true
            )
        } else {
            val bmp = MediaStoreScanner.loadBitmapForPhoto(applicationContext, realItem, targetMaxSide = 256)
            if (bmp == null || bmp.isRecycled) {
                return null
            }
            val dHash = if (entity.dHash != 0L) entity.dHash else ImageAnalyzer.computeDHash64(bmp)
            val dHashHex = java.lang.Long.toUnsignedString(dHash, 16).padStart(16, '0')
            val (sharp, qual) = ImageAnalyzer.computeQualityMetrics(bmp)
            val aesthetic = ImageAnalyzer.computeAestheticScore(bmp)
            val emb = OnDeviceEmbeddingEngine.extractEmbedding(applicationContext, bmp)
            val keepOldSharp = entity.analyzed && entity.dHash != 0L
            var updated = entity.copy(
                dHash = dHash,
                dHashHex = dHashHex,
                sharpnessScore = if (keepOldSharp) entity.sharpnessScore else sharp,
                qualityScore = if (keepOldSharp) entity.qualityScore else qual,
                isBlurry = if (keepOldSharp) entity.isBlurry else (sharp < ImageAnalyzer.BLURRY_SHARPNESS_THRESHOLD),
                aestheticScore = aesthetic,
                embeddingBlob = emb.embedding.bytes,
                embeddingVer = emb.version,
                analyzed = true
            )
            if (realItem.isScreenshot && !entity.ocrAnalyzed) {
                updated = applyScreenshotOcr(updated, realItem, bmp)
            }
            updated
        }
    }

    private suspend fun applyScreenshotOcr(
        entity: MediaIndexEntity,
        realItem: PhotoItem,
        analysisBmp: Bitmap
    ): MediaIndexEntity {
        val ocrBmp = if (analysisBmp.width >= 400 && analysisBmp.height >= 400) {
            analysisBmp
        } else {
            MediaStoreScanner.loadBitmapForPhoto(applicationContext, realItem, targetMaxSide = 800)
                ?: analysisBmp
        }
        val ocrText = if (!ocrBmp.isRecycled) {
            OnDeviceVisionKit.recognizeScreenshotText(ocrBmp)
        } else {
            ""
        }
        val shield = ScreenshotShieldClassifier.classify(ocrText, realItem.displayName)
        val radar = ScreenshotShieldClassifier.classifyDisposable(
            ocrText = ocrText,
            displayName = realItem.displayName,
            photoTimestampMs = realItem.dateTimestampMs
        )
        val sanitizedOcr = ScreenshotShieldClassifier.sanitizeOcrForPersistence(ocrText, shield.isProtected)
        return entity.copy(
            isProtectedDoc = shield.isProtected,
            protectedReason = if (shield.isProtected) "${shield.category}·${shield.matchedKeyword}" else "",
            ocrText = sanitizedOcr,
            isDisposableExpired = radar.isExpired,
            disposableReason = if (radar.isDisposable) radar.reason else "",
            ocrAnalyzed = true
        )
    }

    private fun isDeviceWarm(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return runCatching {
            val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm != null && pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
        }.getOrDefault(false)
    }

    private fun hasSafeMemory(): Boolean {
        return runCatching {
            val am = applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return true
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            info.availMem >= 300L * 1024L * 1024L
        }.getOrDefault(true)
    }

    companion object {
        private const val BATCH_SIZE = 28
        private const val MAX_BATCHES_PER_RUN = 10
        private const val MAX_WALL_CLOCK_MS = 200_000L
    }
}

object DeepIndexScheduler {
    private const val PERIODIC_WORK_NAME = "swipepurge_deep_index_periodic"
    private const val ONE_TIME_WORK_NAME = "swipepurge_deep_index_manual"

    fun scheduleChargingIdleIndex(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiresCharging(true)
            .setRequiresBatteryNotLow(true)
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .build()

        val request = PeriodicWorkRequestBuilder<MediaDeepIndexWorker>(24, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun triggerOneTimeDeepIndex(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .build()

        val request = OneTimeWorkRequestBuilder<MediaDeepIndexWorker>()
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            ONE_TIME_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }
}