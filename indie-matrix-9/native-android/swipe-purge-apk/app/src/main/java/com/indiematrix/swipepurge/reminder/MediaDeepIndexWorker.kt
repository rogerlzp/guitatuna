package com.indiematrix.swipepurge.reminder

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.indiematrix.swipepurge.data.DeepIndexCursorEntity
import com.indiematrix.swipepurge.data.MediaIndexRepository
import com.indiematrix.swipepurge.engine.ImageAnalyzer
import com.indiematrix.swipepurge.engine.MediaStoreScanner
import com.indiematrix.swipepurge.engine.OnDeviceEmbeddingEngine
import com.indiematrix.swipepurge.engine.VideoIntelligenceEngine
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.evaluateGalleryPermissionState
import java.util.concurrent.TimeUnit

/**
 * SP-04 纯 Kotlin 公平调度、指数退避与续跑决策策略（零 Android 依赖，可 JVM 单测）：
 * - 单项失败最多重试 `MAX_RETRY_ATTEMPTS` 次，超过后置 `FAILED` 隔离，绝不阻塞/饿死后续队列
 * - 退避时长 `15min * 2^(failCount-1)`，上限 24 小时
 * - 公平分片保证图片与视频配额平衡，任一队列空闲时将剩余预算让渡给另一队列
 * - 仅处于退避窗口时精准预约 `SCHEDULE_BACKOFF_WAKEUP`，不再受 24 小时周期任务拖延
 */
object DeepIndexSchedulerPolicy {
    const val STATUS_PENDING = "PENDING"
    const val STATUS_DONE = "DONE"
    const val STATUS_FAILED = "FAILED"
    const val STATUS_SKIPPED = "SKIPPED"

    const val MAX_RETRY_ATTEMPTS = 3
    const val BASE_BACKOFF_MS = 15L * 60L * 1000L
    const val MAX_BACKOFF_MS = 24L * 60L * 60L * 1000L
    const val MIN_WAKEUP_DELAY_MS = 60_000L

    enum class WorkerOutcome {
        RETRY_IMMEDIATE,
        SCHEDULE_BACKOFF_WAKEUP,
        COMPLETE
    }

    fun computeRetryAfterMs(failCount: Int, nowMs: Long): Long {
        if (failCount <= 0) return nowMs
        val shift = (failCount - 1).coerceIn(0, 10)
        val delay = (BASE_BACKOFF_MS shl shift).coerceAtMost(MAX_BACKOFF_MS)
        return nowMs + delay
    }

    fun nextStatusAfterFailure(newFailCount: Int): String {
        return if (newFailCount >= MAX_RETRY_ATTEMPTS) STATUS_FAILED else STATUS_PENDING
    }

    fun decideNextAction(
        thermalOrMemPaused: Boolean,
        readyCount: Int,
        cursorsPending: Boolean,
        backoffCount: Int,
        earliestRetryAfterMs: Long?,
        nowMs: Long
    ): Pair<WorkerOutcome, Long> {
        return when {
            thermalOrMemPaused || readyCount > 0 || cursorsPending ->
                WorkerOutcome.RETRY_IMMEDIATE to 0L
            backoffCount > 0 && earliestRetryAfterMs != null ->
                WorkerOutcome.SCHEDULE_BACKOFF_WAKEUP to
                    (earliestRetryAfterMs - nowMs).coerceIn(MIN_WAKEUP_DELAY_MS, MAX_BACKOFF_MS)
            else ->
                WorkerOutcome.COMPLETE to 0L
        }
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
 * 充电空闲后台深度索引器（Wave B · SP-04 P1/P2 完全整改）：
 * - 强制 `NetworkType.NOT_REQUIRED`（绝对零联网）
 * - 使用 Room `deep_index_cursor` 按 `DATE_ADDED DESC, _ID DESC` keyset 分页独立推进图片/视频
 * - **永不**对部分/分页扫描结果执行 stale 删除，彻底根除 >5000 媒体丢失历史决策风险
 * - 退避到期后通过 `scheduleBackoffWakeup` 精准唤醒，不依赖 24 小时周期任务兜底
 */
class MediaDeepIndexWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!hasSafeMemory() || isDeviceWarm()) return Result.retry()

        val perm = evaluateGalleryPermissionState(
            sdkInt = Build.VERSION.SDK_INT,
            imgGranted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.READ_MEDIA_IMAGES
            ) == PackageManager.PERMISSION_GRANTED,
            vidGranted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.READ_MEDIA_VIDEO
            ) == PackageManager.PERMISSION_GRANTED,
            partialGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ContextCompat.checkSelfPermission(
                    applicationContext,
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                ) == PackageManager.PERMISSION_GRANTED
            } else false,
            legacyStorageGranted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        )
        if (!perm.hasAnyAccess) return Result.success()

        val repo = MediaIndexRepository(applicationContext)
        return try {
            val nowMs = System.currentTimeMillis()
            val discovered = ArrayList<PhotoItem>()
            var imgCursorPending = false
            var vidCursorPending = false

            // 1. Small head scan catches newly captured media without starving historical cursor
            if (perm.canReadImages) {
                val headImgs = MediaStoreScanner.scanCollectionPage(
                    applicationContext, isVideo = false, pageSize = 40
                )
                discovered.addAll(headImgs.items)
                val imgCursor = repo.getCursor("IMAGE")
                if (!imgCursor.passCompleted) {
                    val page = MediaStoreScanner.scanCollectionPage(
                        context = applicationContext,
                        isVideo = false,
                        cursorDateAddedSec = imgCursor.cursorDateAddedSec.takeIf { it < Long.MAX_VALUE },
                        cursorMediaId = imgCursor.cursorMediaId.takeIf { it < Long.MAX_VALUE },
                        pageSize = 200
                    )
                    discovered.addAll(page.items)
                    if (!page.queryFailed) {
                        repo.upsertCursor(
                            DeepIndexCursorEntity(
                                mediaType = "IMAGE",
                                cursorDateAddedSec = page.nextCursorDateAddedSec ?: imgCursor.cursorDateAddedSec,
                                cursorMediaId = page.nextCursorMediaId ?: imgCursor.cursorMediaId,
                                passCompleted = !page.hasMore,
                                scannedInCurrentPass = imgCursor.scannedInCurrentPass + page.items.size,
                                lastScanAtMs = nowMs
                            )
                        )
                        imgCursorPending = page.hasMore
                    } else {
                        imgCursorPending = true
                    }
                }
            }

            if (perm.canReadVideos) {
                val headVids = MediaStoreScanner.scanCollectionPage(
                    applicationContext, isVideo = true, pageSize = 20
                )
                discovered.addAll(headVids.items)
                val vidCursor = repo.getCursor("VIDEO")
                if (!vidCursor.passCompleted) {
                    val page = MediaStoreScanner.scanCollectionPage(
                        context = applicationContext,
                        isVideo = true,
                        cursorDateAddedSec = vidCursor.cursorDateAddedSec.takeIf { it < Long.MAX_VALUE },
                        cursorMediaId = vidCursor.cursorMediaId.takeIf { it < Long.MAX_VALUE },
                        pageSize = 100
                    )
                    discovered.addAll(page.items)
                    if (!page.queryFailed) {
                        repo.upsertCursor(
                            DeepIndexCursorEntity(
                                mediaType = "VIDEO",
                                cursorDateAddedSec = page.nextCursorDateAddedSec ?: vidCursor.cursorDateAddedSec,
                                cursorMediaId = page.nextCursorMediaId ?: vidCursor.cursorMediaId,
                                passCompleted = !page.hasMore,
                                scannedInCurrentPass = vidCursor.scannedInCurrentPass + page.items.size,
                                lastScanAtMs = nowMs
                            )
                        )
                        vidCursorPending = page.hasMore
                    } else {
                        vidCursorPending = true
                    }
                }
            }

            val dedupedDiscovered = discovered.distinctBy { it.id }
            // STRICT SP-04 P1: NEVER prune stale rows from partial/paginated worker scans!
            val merged = repo.mergeWithCache(
                rawItems = dedupedDiscovered,
                isSandbox = false,
                allowPruneImages = false,
                allowPruneVideos = false
            )
            repo.registerNewInventoryStubs(merged)
            val byId = merged.associateBy { it.id }

            // 2. Fairly pull pending work from Room (independent of current scan page)
            val pendingImgRows = if (perm.canReadImages) {
                repo.getPendingDeepImages(
                    nowMs = nowMs,
                    maxFails = DeepIndexSchedulerPolicy.MAX_RETRY_ATTEMPTS,
                    targetEmbVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT,
                    limit = 24
                )
            } else emptyList()

            val pendingVidRows = if (perm.canReadVideos) {
                repo.getPendingDeepVideos(
                    nowMs = nowMs,
                    maxFails = DeepIndexSchedulerPolicy.MAX_RETRY_ATTEMPTS,
                    limit = 16
                )
            } else emptyList()

            val (imgBatchRows, vidBatchRows) = DeepIndexSchedulerPolicy.selectFairBatch(
                images = pendingImgRows,
                videos = pendingVidRows,
                totalBudget = 24,
                minVideoShare = 8
            )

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

            val endNow = System.currentTimeMillis()
            val stats = repo.getDeepIndexStats(
                nowMs = endNow,
                maxFails = DeepIndexSchedulerPolicy.MAX_RETRY_ATTEMPTS,
                targetEmbVer = OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT
            )
            val (outcome, wakeupDelayMs) = DeepIndexSchedulerPolicy.decideNextAction(
                thermalOrMemPaused = thermalPaused,
                readyCount = stats.readyCount,
                cursorsPending = imgCursorPending || vidCursorPending,
                backoffCount = stats.backoffCount,
                earliestRetryAfterMs = stats.earliestRetryAfterMs,
                nowMs = endNow
            )
            when (outcome) {
                DeepIndexSchedulerPolicy.WorkerOutcome.RETRY_IMMEDIATE -> Result.retry()
                DeepIndexSchedulerPolicy.WorkerOutcome.SCHEDULE_BACKOFF_WAKEUP -> {
                    DeepIndexScheduler.scheduleBackoffWakeup(applicationContext, wakeupDelayMs)
                    Result.success()
                }
                DeepIndexSchedulerPolicy.WorkerOutcome.COMPLETE -> Result.success()
            }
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
    private const val BACKOFF_WAKEUP_WORK_NAME = "swipepurge_deep_index_backoff_wakeup"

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

    fun scheduleBackoffWakeup(context: Context, delayMs: Long) {
        val safeDelay = delayMs.coerceIn(
            DeepIndexSchedulerPolicy.MIN_WAKEUP_DELAY_MS,
            DeepIndexSchedulerPolicy.MAX_BACKOFF_MS
        )
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .build()

        val request = OneTimeWorkRequestBuilder<MediaDeepIndexWorker>()
            .setInitialDelay(safeDelay, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            BACKOFF_WAKEUP_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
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
