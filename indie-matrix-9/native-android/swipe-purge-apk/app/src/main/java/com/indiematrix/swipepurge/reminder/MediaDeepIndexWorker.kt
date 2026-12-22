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
import com.indiematrix.swipepurge.model.PhotoItem
import java.util.concurrent.TimeUnit

/**
 * SP-04 纯 Kotlin 公平调度与指数退避策略（零 Android 依赖，可 JVM 单测）：
 * - 单项失败最多重试 `MAX_RETRY_ATTEMPTS` 次，超过后置 `FAILED` 隔离，绝不阻塞/饿死后续队列
 * - 退避时长 `15min * 2^(failCount-1)`，上限 24 小时
 * - 公平分片保证图片与视频配额平衡，任一队列空闲时将剩余预算让渡给另一队列
 */
object DeepIndexSchedulerPolicy {
    const val STATUS_PENDING = "PENDING"
    const val STATUS_DONE = "DONE"
    const val STATUS_FAILED = "FAILED"
    const val STATUS_SKIPPED = "SKIPPED"

    const val MAX_RETRY_ATTEMPTS = 3
    const val BASE_BACKOFF_MS = 15L * 60L * 1000L
    const val MAX_BACKOFF_MS = 24L * 60L * 60L * 1000L

    fun computeRetryAfterMs(failCount: Int, nowMs: Long): Long {
        if (failCount <= 0) return nowMs
        val shift = (failCount - 1).coerceIn(0, 10)
        val delay = (BASE_BACKOFF_MS shl shift).coerceAtMost(MAX_BACKOFF_MS)
        return nowMs + delay
    }

    fun nextStatusAfterFailure(newFailCount: Int): String {
        return if (newFailCount >= MAX_RETRY_ATTEMPTS) STATUS_FAILED else STATUS_PENDING
    }

    fun <T> selectFairBatch(
        images: List<T>,
        videos: List<T>,
        totalBudget: Int = 24,
        minVideoShare: Int = 8
    ): Pair<List<T>, List<T>> {
        if (totalBudget <= 0) return emptyList<T>() to emptyList()
        val safeVideoMin = minVideoShare.coerceIn(0, totalBudget)
        val takeVidInitial = minOf(videos.size, safeVideoMin)
        val takeImgInitial = minOf(images.size, totalBudget - takeVidInitial)
        val remaining = (totalBudget - takeVidInitial - takeImgInitial).coerceAtLeast(0)
        val extraImg = minOf((images.size - takeImgInitial).coerceAtLeast(0), remaining)
        val extraVid = minOf((videos.size - takeVidInitial).coerceAtLeast(0), (remaining - extraImg).coerceAtLeast(0))
        return images.take(takeImgInitial + extraImg) to videos.take(takeVidInitial + extraVid)
    }
}

/**
 * 充电空闲后台深度索引器（Wave B · SP-04 加固）：
 * - 强制 `NetworkType.NOT_REQUIRED`（绝对零联网）
 * - 先注册新增媒体占位行（绝不覆盖历史决策与失败计数），再从 Room 按退避到期时间公平抽取图片/视频批
 * - 温控过热 / 内存不足返回 `Result.retry()` 且不增加失败计数；尚有到期任务时返回 `Result.retry()` 续跑，
 *   绝不把单批成功或温控中断误标为“全库已完成”
 */
class MediaDeepIndexWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!hasSafeMemory() || isDeviceWarm()) return Result.retry()

        val repo = MediaIndexRepository(applicationContext)
        return try {
            val allRaw = MediaStoreScanner.scanSystemGallery(applicationContext, maxScanCount = 5000)
            if (allRaw.isEmpty()) return Result.success()

            val merged = repo.mergeWithCache(allRaw, isSandbox = false)
            repo.registerNewInventoryStubs(merged)
            val byId = merged.associateBy { it.id }

            val nowMs = System.currentTimeMillis()
            val pendingImgRows = repo.getPendingDeepImages(
                nowMs = nowMs,
                maxFails = DeepIndexSchedulerPolicy.MAX_RETRY_ATTEMPTS,
                targetEmbVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT,
                limit = 24
            )
            val pendingVidRows = repo.getPendingDeepVideos(
                nowMs = nowMs,
                maxFails = DeepIndexSchedulerPolicy.MAX_RETRY_ATTEMPTS,
                limit = 16
            )

            val (imgBatchRows, vidBatchRows) = DeepIndexSchedulerPolicy.selectFairBatch(
                images = pendingImgRows,
                videos = pendingVidRows,
                totalBudget = 24,
                minVideoShare = 8
            )

            if (imgBatchRows.isEmpty() && vidBatchRows.isEmpty()) {
                return Result.success()
            }

            val updatedDelta = ArrayList<PhotoItem>(imgBatchRows.size + vidBatchRows.size)
            var thermalPaused = false

            for (row in imgBatchRows) {
                if (isDeviceWarm() || !hasSafeMemory()) {
                    thermalPaused = true
                    break
                }
                val item = byId[row.id] ?: continue
                val bmp = runCatching {
                    MediaStoreScanner.loadBitmapForPhoto(applicationContext, item, targetMaxSide = 256)
                }.getOrNull()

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
                            analyzed = true,
                            deepIndexStatus = DeepIndexSchedulerPolicy.STATUS_DONE,
                            deepIndexFailCount = 0,
                            deepIndexRetryAfterMs = 0L,
                            lastModelFailure = OnDeviceEmbeddingEngine.lastModelFailure.orEmpty()
                        )
                    )
                } else {
                    val newFails = row.deepIndexFailCount + 1
                    updatedDelta.add(
                        item.copy(
                            deepIndexFailCount = newFails,
                            deepIndexRetryAfterMs = DeepIndexSchedulerPolicy.computeRetryAfterMs(newFails, System.currentTimeMillis()),
                            deepIndexStatus = DeepIndexSchedulerPolicy.nextStatusAfterFailure(newFails),
                            lastModelFailure = "BITMAP_DECODE_FAILED"
                        )
                    )
                }
            }

            if (!thermalPaused) {
                for (row in vidBatchRows) {
                    if (isDeviceWarm() || !hasSafeMemory()) {
                        thermalPaused = true
                        break
                    }
                    val video = byId[row.id] ?: continue
                    val vf = VideoIntelligenceEngine.analyzeVideoFrames(applicationContext, video)
                    val validBits = vf.validFrameMask.countOneBits()
                    when {
                        vf.frameError == "ZERO_DURATION" -> {
                            updatedDelta.add(
                                video.copy(
                                    validFrameMask = 0,
                                    videoFrameError = vf.frameError,
                                    videoAnalyzed = true,
                                    deepIndexStatus = DeepIndexSchedulerPolicy.STATUS_SKIPPED,
                                    deepIndexFailCount = 0,
                                    deepIndexRetryAfterMs = 0L
                                )
                            )
                        }
                        validBits >= VideoIntelligenceEngine.MIN_ALIGNED_VALID_FRAMES -> {
                            updatedDelta.add(
                                video.copy(
                                    videoHash0 = vf.hash0,
                                    videoHash1 = vf.hash1,
                                    videoHash2 = vf.hash2,
                                    validFrameMask = vf.validFrameMask,
                                    videoFrameError = vf.frameError,
                                    isAccidentalClip = vf.isAccidentalClip,
                                    accidentalReason = vf.accidentalReason,
                                    videoAnalyzed = true,
                                    deepIndexStatus = DeepIndexSchedulerPolicy.STATUS_DONE,
                                    deepIndexFailCount = 0,
                                    deepIndexRetryAfterMs = 0L
                                )
                            )
                        }
                        else -> {
                            val newFails = row.deepIndexFailCount + 1
                            updatedDelta.add(
                                video.copy(
                                    validFrameMask = vf.validFrameMask,
                                    videoFrameError = vf.frameError.ifBlank { "INSUFFICIENT_FRAMES" },
                                    videoAnalyzed = false,
                                    deepIndexFailCount = newFails,
                                    deepIndexRetryAfterMs = DeepIndexSchedulerPolicy.computeRetryAfterMs(newFails, System.currentTimeMillis()),
                                    deepIndexStatus = DeepIndexSchedulerPolicy.nextStatusAfterFailure(newFails)
                                )
                            )
                        }
                    }
                }
            }

            if (updatedDelta.isNotEmpty()) {
                repo.persistAnalysis(updatedDelta)
            }

            val stats = repo.getDeepIndexStats(
                nowMs = System.currentTimeMillis(),
                maxFails = DeepIndexSchedulerPolicy.MAX_RETRY_ATTEMPTS,
                targetEmbVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT
            )
            if (thermalPaused || stats.readyCount > 0) Result.retry() else Result.success()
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
