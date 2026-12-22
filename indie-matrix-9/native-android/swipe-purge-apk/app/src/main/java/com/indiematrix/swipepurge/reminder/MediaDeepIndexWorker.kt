package com.indiematrix.swipepurge.reminder

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.indiematrix.swipepurge.data.MediaIndexRepository
import com.indiematrix.swipepurge.engine.ImageAnalyzer
import com.indiematrix.swipepurge.engine.MediaStoreScanner
import com.indiematrix.swipepurge.engine.OnDeviceEmbeddingEngine
import com.indiematrix.swipepurge.engine.VideoIntelligenceEngine
import com.indiematrix.swipepurge.model.MediaType
import java.util.concurrent.TimeUnit

/**
 * 充电空闲后台深度索引器（Wave B）：
 * - 强制 NetworkType.NOT_REQUIRED（绝对零联网）
 * - 周期任务要求充电 + 非低电量；每批执行前检测温控状态与可用内存，防发热防 OOM
 * - 分批计算 LiteRT MobileNetV3-Small 128 维 Int8 向量与视频 3 帧指纹并回写 Room v4
 */
class MediaDeepIndexWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!hasSafeMemory()) return Result.retry()
        if (isDeviceWarm()) return Result.success()

        val repo = MediaIndexRepository(applicationContext)
        return try {
            val allRaw = MediaStoreScanner.scanSystemGallery(applicationContext, maxScanCount = 3000)
            if (allRaw.isEmpty()) return Result.success()
            val merged = repo.mergeWithCache(allRaw, isSandbox = false)

            val pendingImages = merged.filter {
                it.mediaType == MediaType.IMAGE && it.embeddingVer <= 0
            }.take(24)

            val pendingVideos = merged.filter {
                it.mediaType == MediaType.VIDEO && !it.videoAnalyzed
            }.take(12)

            if (pendingImages.isEmpty() && pendingVideos.isEmpty()) {
                return Result.success()
            }

            val updatedDelta = ArrayList<com.indiematrix.swipepurge.model.PhotoItem>(
                pendingImages.size + pendingVideos.size
            )

            for (item in pendingImages) {
                if (isDeviceWarm() || !hasSafeMemory()) break
                val bmp = MediaStoreScanner.loadBitmapForPhoto(applicationContext, item, targetMaxSide = 256)
                if (bmp != null && !bmp.isRecycled) {
                    val emb = OnDeviceEmbeddingEngine.extractEmbedding(applicationContext, bmp)
                    val aesthetic = ImageAnalyzer.computeAestheticScore(bmp)
                    val (sharp, qual) = ImageAnalyzer.computeQualityMetrics(bmp)
                    updatedDelta.add(
                        item.copy(
                            sharpnessScore = if (item.analyzed) item.sharpnessScore else sharp,
                            qualityScore = if (item.analyzed) item.qualityScore else qual,
                            aestheticScore = aesthetic,
                            embeddingInt8 = emb.embedding,
                            embeddingVer = emb.version,
                            analyzed = true
                        )
                    )
                }
            }

            for (video in pendingVideos) {
                if (isDeviceWarm() || !hasSafeMemory()) break
                val vf = VideoIntelligenceEngine.analyzeVideoFrames(applicationContext, video)
                updatedDelta.add(
                    video.copy(
                        videoHash0 = vf.hash0,
                        videoHash1 = vf.hash1,
                        videoHash2 = vf.hash2,
                        isAccidentalClip = vf.isAccidentalClip,
                        accidentalReason = vf.accidentalReason,
                        videoAnalyzed = true
                    )
                )
            }

            if (updatedDelta.isNotEmpty()) {
                repo.persistAnalysis(updatedDelta)
            }
            Result.success()
        } catch (_: Throwable) {
            Result.retry()
        } finally {
            OnDeviceEmbeddingEngine.close()
        }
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
            ExistingPeriodicWorkPolicy.KEEP,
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
