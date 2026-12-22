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
 * SP-04 R-01/R-02 纯 Kotlin 游标生命周期与高水位增量追赶引擎（零 Android 依赖，可完整 JVM 单测）：
 * - 游标绑定 `permissionScope`（`FULL`/`PARTIAL`/`NONE`），授权范围变化自动开启新代次 `scanGeneration + 1`
 * - `PARTIAL` 模式下绝不推进可被 `FULL` 复用的全量游标；跨时间戳再次运行时重启新代次以捕获用户新勾选旧照
 * - `FULL` 完成后以 `highWaterDateAddedSec/highWaterMediaId` 为下界做多页增量追赶，不依赖固定 40/20 条 head scan
 * - `queryFailed` 或 `commitPage` 抛出异常时游标不前移，保证断点重启零漏扫
 */
object DeepIndexPaginationEngine {
    const val SCOPE_FULL = "FULL"
    const val SCOPE_PARTIAL = "PARTIAL"
    const val SCOPE_NONE = "NONE"
    const val FULL_RESWEEP_INTERVAL_MS = 7L * 24L * 60L * 60L * 1000L

    data class PaginationStepResult(
        val discovered: List<PhotoItem>,
        val hasMoreWork: Boolean,
        val queryFailed: Boolean,
        val updatedCursor: DeepIndexCursorEntity
    )

    fun isNewer(dateA: Long, idA: Long, dateB: Long, idB: Long): Boolean {
        return dateA > dateB || (dateA == dateB && idA > idB)
    }

    fun normalizeCursorForRun(
        stored: DeepIndexCursorEntity,
        currentScope: String,
        nowMs: Long,
        fullResweepIntervalMs: Long = FULL_RESWEEP_INTERVAL_MS
    ): DeepIndexCursorEntity {
        return when {
            stored.permissionScope != currentScope -> stored.copy(
                permissionScope = currentScope,
                scanGeneration = stored.scanGeneration + 1,
                cursorDateAddedSec = Long.MAX_VALUE,
                cursorMediaId = Long.MAX_VALUE,
                passCompleted = false,
                highWaterDateAddedSec = 0L,
                highWaterMediaId = 0L,
                deltaInProgress = false,
                deltaCursorDateAddedSec = Long.MAX_VALUE,
                deltaCursorMediaId = Long.MAX_VALUE,
                deltaTargetHighWaterDateAddedSec = 0L,
                deltaTargetHighWaterMediaId = 0L,
                lastFullPassCompletedAtMs = 0L,
                scannedInCurrentPass = 0
            )
            currentScope == SCOPE_PARTIAL && stored.passCompleted && nowMs > stored.lastScanAtMs -> stored.copy(
                scanGeneration = stored.scanGeneration + 1,
                cursorDateAddedSec = Long.MAX_VALUE,
                cursorMediaId = Long.MAX_VALUE,
                passCompleted = false,
                deltaInProgress = false,
                deltaCursorDateAddedSec = Long.MAX_VALUE,
                deltaCursorMediaId = Long.MAX_VALUE,
                deltaTargetHighWaterDateAddedSec = 0L,
                deltaTargetHighWaterMediaId = 0L,
                scannedInCurrentPass = 0
            )
            currentScope == SCOPE_FULL &&
                stored.passCompleted &&
                !stored.deltaInProgress &&
                (stored.highWaterDateAddedSec <= 0L ||
                    (stored.lastFullPassCompletedAtMs > 0L &&
                        nowMs - stored.lastFullPassCompletedAtMs >= fullResweepIntervalMs)) -> stored.copy(
                scanGeneration = stored.scanGeneration + 1,
                cursorDateAddedSec = Long.MAX_VALUE,
                cursorMediaId = Long.MAX_VALUE,
                passCompleted = false,
                highWaterDateAddedSec = 0L,
                highWaterMediaId = 0L,
                deltaInProgress = false,
                deltaCursorDateAddedSec = Long.MAX_VALUE,
                deltaCursorMediaId = Long.MAX_VALUE,
                deltaTargetHighWaterDateAddedSec = 0L,
                deltaTargetHighWaterMediaId = 0L,
                scannedInCurrentPass = 0
            )
            else -> stored
        }
    }

    suspend fun stepCollection(
        mediaType: String,
        currentScope: String,
        storedCursor: DeepIndexCursorEntity,
        nowMs: Long,
        pageSize: Int,
        fullResweepIntervalMs: Long = FULL_RESWEEP_INTERVAL_MS,
        fetchPage: suspend (
            cursorDate: Long?,
            cursorId: Long?,
            stopDate: Long?,
            stopId: Long?,
            limit: Int
        ) -> MediaStoreScanner.MediaPageResult,
        commitPage: suspend (items: List<PhotoItem>, nextCursor: DeepIndexCursorEntity) -> Unit
    ): PaginationStepResult {
        val cursor = normalizeCursorForRun(
            stored = storedCursor.copy(mediaType = mediaType),
            currentScope = currentScope,
            nowMs = nowMs,
            fullResweepIntervalMs = fullResweepIntervalMs
        )

        // Case 1: Backfill pass
        if (!cursor.passCompleted) {
            val isFirstPage = cursor.cursorDateAddedSec == Long.MAX_VALUE
            val page = fetchPage(
                cursor.cursorDateAddedSec.takeIf { it < Long.MAX_VALUE },
                cursor.cursorMediaId.takeIf { it < Long.MAX_VALUE },
                null,
                null,
                pageSize
            )
            if (page.queryFailed) {
                return PaginationStepResult(
                    discovered = emptyList(),
                    hasMoreWork = true,
                    queryFailed = true,
                    updatedCursor = cursor
                )
            }
            val hwDate = if (isFirstPage && page.firstDateAddedSec != null && page.firstMediaId != null) {
                page.firstDateAddedSec
            } else {
                cursor.highWaterDateAddedSec
            }
            val hwId = if (isFirstPage && page.firstDateAddedSec != null && page.firstMediaId != null) {
                page.firstMediaId
            } else {
                cursor.highWaterMediaId
            }
            val nextCursor = cursor.copy(
                permissionScope = currentScope,
                cursorDateAddedSec = page.nextCursorDateAddedSec ?: cursor.cursorDateAddedSec,
                cursorMediaId = page.nextCursorMediaId ?: cursor.cursorMediaId,
                passCompleted = !page.hasMore,
                highWaterDateAddedSec = hwDate,
                highWaterMediaId = hwId,
                lastFullPassCompletedAtMs = if (!page.hasMore && currentScope == SCOPE_FULL) {
                    nowMs
                } else {
                    cursor.lastFullPassCompletedAtMs
                },
                scannedInCurrentPass = cursor.scannedInCurrentPass + page.items.size,
                lastScanAtMs = nowMs
            )
            commitPage(page.items, nextCursor)
            return PaginationStepResult(
                discovered = page.items,
                hasMoreWork = page.hasMore,
                queryFailed = false,
                updatedCursor = nextCursor
            )
        }

        // Case 2: Bounded high-water incremental delta catch-up (FULL scope only)
        if (currentScope == SCOPE_FULL) {
            val upperDate = if (cursor.deltaInProgress) {
                cursor.deltaCursorDateAddedSec.takeIf { it < Long.MAX_VALUE }
            } else null
            val upperId = if (cursor.deltaInProgress) {
                cursor.deltaCursorMediaId.takeIf { it < Long.MAX_VALUE }
            } else null
            val page = fetchPage(
                upperDate,
                upperId,
                cursor.highWaterDateAddedSec,
                cursor.highWaterMediaId,
                pageSize
            )
            if (page.queryFailed) {
                return PaginationStepResult(
                    discovered = emptyList(),
                    hasMoreWork = true,
                    queryFailed = true,
                    updatedCursor = cursor
                )
            }
            if (page.items.isEmpty() && !cursor.deltaInProgress) {
                val nextCursor = cursor.copy(lastScanAtMs = nowMs)
                commitPage(emptyList(), nextCursor)
                return PaginationStepResult(
                    discovered = emptyList(),
                    hasMoreWork = false,
                    queryFailed = false,
                    updatedCursor = nextCursor
                )
            }
            val targetHwDate = if (!cursor.deltaInProgress && page.firstDateAddedSec != null && page.firstMediaId != null) {
                page.firstDateAddedSec
            } else {
                cursor.deltaTargetHighWaterDateAddedSec
            }
            val targetHwId = if (!cursor.deltaInProgress && page.firstDateAddedSec != null && page.firstMediaId != null) {
                page.firstMediaId
            } else {
                cursor.deltaTargetHighWaterMediaId
            }

            if (page.hasMore) {
                val nextCursor = cursor.copy(
                    deltaInProgress = true,
                    deltaCursorDateAddedSec = page.nextCursorDateAddedSec ?: cursor.deltaCursorDateAddedSec,
                    deltaCursorMediaId = page.nextCursorMediaId ?: cursor.deltaCursorMediaId,
                    deltaTargetHighWaterDateAddedSec = targetHwDate,
                    deltaTargetHighWaterMediaId = targetHwId,
                    scannedInCurrentPass = cursor.scannedInCurrentPass + page.items.size,
                    lastScanAtMs = nowMs
                )
                commitPage(page.items, nextCursor)
                return PaginationStepResult(
                    discovered = page.items,
                    hasMoreWork = true,
                    queryFailed = false,
                    updatedCursor = nextCursor
                )
            } else {
                val promoteNewHw = targetHwDate > 0L && isNewer(
                    targetHwDate,
                    targetHwId,
                    cursor.highWaterDateAddedSec,
                    cursor.highWaterMediaId
                )
                val finalHwDate = if (promoteNewHw) targetHwDate else cursor.highWaterDateAddedSec
                val finalHwId = if (promoteNewHw) targetHwId else cursor.highWaterMediaId
                val nextCursor = cursor.copy(
                    scanGeneration = cursor.scanGeneration + 1,
                    highWaterDateAddedSec = finalHwDate,
                    highWaterMediaId = finalHwId,
                    deltaInProgress = false,
                    deltaCursorDateAddedSec = Long.MAX_VALUE,
                    deltaCursorMediaId = Long.MAX_VALUE,
                    deltaTargetHighWaterDateAddedSec = 0L,
                    deltaTargetHighWaterMediaId = 0L,
                    scannedInCurrentPass = cursor.scannedInCurrentPass + page.items.size,
                    lastScanAtMs = nowMs
                )
                commitPage(page.items, nextCursor)
                return PaginationStepResult(
                    discovered = page.items,
                    hasMoreWork = false,
                    queryFailed = false,
                    updatedCursor = nextCursor
                )
            }
        }

        // Case 3: PARTIAL scope already completed at same timestamp
        return PaginationStepResult(
            discovered = emptyList(),
            hasMoreWork = false,
            queryFailed = false,
            updatedCursor = cursor
        )
    }
}

/**
 * 充电空闲后台深度索引器（Wave B · SP-04 R-01/R-02 游标生命周期完整整改）：
 * - 强制 `NetworkType.NOT_REQUIRED`（绝对零联网）
 * - 使用 `DeepIndexPaginationEngine` 绑定权限范围并执行高水位多页增量追赶，废除固定 40/20 条 head scan
 * - 分页结果与游标在 Room 事务内原子提交，**永不**对部分/分页扫描结果执行 stale 删除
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

            // 1. Scope-bound keyset pagination + high-water delta catch-up committed atomically
            val imgScope = perm.imageScope
            if (imgScope != null) {
                val imgStep = DeepIndexPaginationEngine.stepCollection(
                    mediaType = "IMAGE",
                    currentScope = imgScope,
                    storedCursor = repo.getCursor("IMAGE"),
                    nowMs = nowMs,
                    pageSize = 200,
                    fetchPage = { cDate, cId, sDate, sId, limit ->
                        MediaStoreScanner.scanCollectionPage(
                            context = applicationContext,
                            isVideo = false,
                            cursorDateAddedSec = cDate,
                            cursorMediaId = cId,
                            pageSize = limit,
                            stopAfterDateAddedSec = sDate,
                            stopAfterMediaId = sId
                        )
                    },
                    commitPage = { items, nextCursor ->
                        repo.commitScannedPage(items, nextCursor)
                    }
                )
                discovered.addAll(imgStep.discovered)
                imgCursorPending = imgStep.hasMoreWork
            }

            val vidScope = perm.videoScope
            if (vidScope != null) {
                val vidStep = DeepIndexPaginationEngine.stepCollection(
                    mediaType = "VIDEO",
                    currentScope = vidScope,
                    storedCursor = repo.getCursor("VIDEO"),
                    nowMs = nowMs,
                    pageSize = 100,
                    fetchPage = { cDate, cId, sDate, sId, limit ->
                        MediaStoreScanner.scanCollectionPage(
                            context = applicationContext,
                            isVideo = true,
                            cursorDateAddedSec = cDate,
                            cursorMediaId = cId,
                            pageSize = limit,
                            stopAfterDateAddedSec = sDate,
                            stopAfterMediaId = sId
                        )
                    },
                    commitPage = { items, nextCursor ->
                        repo.commitScannedPage(items, nextCursor)
                    }
                )
                discovered.addAll(vidStep.discovered)
                vidCursorPending = vidStep.hasMoreWork
            }

            val dedupedDiscovered = discovered.distinctBy { it.id }
            // STRICT SP-04 P1: NEVER prune stale rows from partial/paginated worker scans!
            val merged = repo.mergeWithCache(
                rawItems = dedupedDiscovered,
                isSandbox = false,
                allowPruneImages = false,
                allowPruneVideos = false
            )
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
