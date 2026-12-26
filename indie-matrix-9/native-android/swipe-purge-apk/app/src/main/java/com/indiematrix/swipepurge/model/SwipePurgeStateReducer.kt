package com.indiematrix.swipepurge.model

import com.indiematrix.swipepurge.engine.ImageAnalyzer
import com.indiematrix.swipepurge.engine.MediaStoreScanner
import kotlin.math.abs

/**
 * Pure-Kotlin v4.0 state reducer, shared Weekly Inbox / Source Triage queue selector,
 * and single-flight Trash batch coordinator (zero Android Context references, JVM-testable).
 */
object SwipePurgeQueueSelector {
    const val WEEKLY_INBOX_WINDOW_MS = 7L * 24L * 60L * 60L * 1000L
    private const val VALID_EPOCH_FLOOR_SEC = 946_684_800L // 2000-01-01
    private const val FUTURE_CLOCK_TOLERANCE_MS = 3_600_000L // 1 hour

    fun effectiveAddedMs(item: PhotoItem): Long {
        return if (item.dateAddedSec > VALID_EPOCH_FLOOR_SEC) {
            item.dateAddedSec * 1000L
        } else {
            item.dateTimestampMs
        }
    }

    /**
     * Weekly Inbox uses DATE_ADDED primarily (so newly saved old photos show up),
     * and rejects future-clock-corrupted or stale (>7d) entries.
     */
    fun isInWeeklyInbox(item: PhotoItem, nowMs: Long): Boolean {
        val addedMs = effectiveAddedMs(item)
        return addedMs in (nowMs - WEEKLY_INBOX_WINDOW_MS)..(nowMs + FUTURE_CLOCK_TOLERANCE_MS)
    }

    fun isAddedDateDifferentFromTaken(item: PhotoItem): Boolean {
        if (item.dateAddedSec <= VALID_EPOCH_FLOOR_SEC) return false
        return abs(item.dateAddedSec * 1000L - item.dateTimestampMs) > 2L * 24L * 3_600_000L
    }

    fun selectVisibleQueue(
        photos: List<PhotoItem>,
        activeFilter: FilterMode,
        selectedYearMonth: String?,
        selectedSourceBucket: MediaSourceBucket?,
        filterOnThisDayOnly: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): List<PhotoItem> {
        return when (activeFilter) {
            FilterMode.WEEKLY_INBOX -> {
                photos
                    .filter { item ->
                        item.status == PhotoStatus.PENDING &&
                            isInWeeklyInbox(item, nowMs) &&
                            (selectedSourceBucket == null || item.sourceBucket == selectedSourceBucket)
                    }
                    .sortedWith(
                        compareByDescending<PhotoItem> { it.sizeBytes }
                            .thenByDescending { effectiveAddedMs(it) }
                    )
            }
            FilterMode.SOURCE_TRIAGE -> {
                val base = if (selectedSourceBucket != null) {
                    photos.filter { it.status == PhotoStatus.PENDING && it.sourceBucket == selectedSourceBucket }
                } else {
                    val nonCamera = photos.filter {
                        it.status == PhotoStatus.PENDING && it.sourceBucket != MediaSourceBucket.CAMERA
                    }
                    if (nonCamera.isNotEmpty()) nonCamera else photos.filter { it.status == PhotoStatus.PENDING }
                }
                base.sortedWith(
                    compareByDescending<PhotoItem> { it.sizeBytes }
                        .thenByDescending { effectiveAddedMs(it) }
                )
            }
            FilterMode.EXACT_DUP -> {
                photos.filter { it.status == PhotoStatus.PENDING && it.duplicateGroupId != null }
            }
            FilterMode.LARGE_VIDEO -> {
                photos.filter {
                    it.status == PhotoStatus.PENDING &&
                        (it.mediaType == MediaType.VIDEO || it.sizeBytes >= ImageAnalyzer.LARGE_FILE_THRESHOLD_BYTES)
                }.sortedByDescending { it.sizeBytes }
            }
            FilterMode.MONTH -> {
                if (filterOnThisDayOnly) {
                    MediaStoreScanner.filterOnThisDay(photos, nowMs)
                } else {
                    photos.filter {
                        it.status == PhotoStatus.PENDING &&
                            (selectedYearMonth == null || it.yearMonth == selectedYearMonth)
                    }
                }
            }
            FilterMode.SIMILAR -> {
                photos.filter { it.status == PhotoStatus.PENDING && it.similarGroupId != null }
            }
            FilterMode.BLURRY -> {
                photos.filter { it.status == PhotoStatus.PENDING && it.isBlurry }
            }
            FilterMode.SCREENSHOT -> {
                photos.filter { it.status == PhotoStatus.PENDING && it.isScreenshot }
            }
            FilterMode.FAVORITE -> {
                photos.filter { it.status == PhotoStatus.FAVORITE }
            }
        }
    }

    /**
     * Low-fatigue default landing filter: Weekly Inbox Zero when non-empty,
     * falling back to highest-ROI deterministic filters.
     */
    fun chooseInitialFilterMode(
        photos: List<PhotoItem>,
        nowMs: Long = System.currentTimeMillis()
    ): FilterMode {
        val hasWeekly = photos.any { it.status == PhotoStatus.PENDING && isInWeeklyInbox(it, nowMs) }
        val hasExactDups = photos.any { it.status == PhotoStatus.PENDING && it.duplicateGroupId != null }
        val hasLargeOrVideo = photos.any {
            it.status == PhotoStatus.PENDING &&
                (it.mediaType == MediaType.VIDEO || it.sizeBytes >= ImageAnalyzer.LARGE_FILE_THRESHOLD_BYTES)
        }
        return when {
            hasWeekly -> FilterMode.WEEKLY_INBOX
            hasExactDups -> FilterMode.EXACT_DUP
            hasLargeOrVideo -> FilterMode.LARGE_VIDEO
            else -> FilterMode.MONTH
        }
    }
}

data class ActivePurgeBatch(
    val correlationId: String,
    val itemIds: Set<String>,
    val requestedBytes: Long,
    val mode: PurgeMode,
    val sourceSummary: String,
    val createdAtMs: Long
)

/**
 * Single-flight coordinator ensuring at most ONE active createTrashRequest/deleteRequest batch
 * exists at a time (prevents double submission across recomposition, rotation, or rapid taps).
 */
object PurgeBatchCoordinator {
    const val STATUS_REQUESTED = "REQUESTED"
    const val STATUS_CONFIRMED_TRASHED = "CONFIRMED_TRASHED"
    const val STATUS_CONFIRMED_DELETED = "CONFIRMED_DELETED"
    const val STATUS_EXPORTED_ORIGINAL_KEPT = "EXPORTED_ORIGINAL_KEPT"
    const val STATUS_CANCELLED = "CANCELLED"
    const val STATUS_FAILED = "FAILED"

    fun buildNonPiiSourceSummary(targets: List<PhotoItem>): String {
        return targets
            .groupingBy { it.sourceBucket.label }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .joinToString(", ") { "${it.key}:${it.value}" }
    }

    fun tryBeginBatch(
        currentActive: ActivePurgeBatch?,
        targets: List<PhotoItem>,
        mode: PurgeMode,
        nowMs: Long,
        uuidProvider: () -> String
    ): Pair<ActivePurgeBatch?, String?> {
        if (currentActive != null) {
            return null to "已有待确认的回收站请求正在进行，请先完成当前系统弹窗"
        }
        if (targets.isEmpty()) {
            return null to "没有可处理的目标项目"
        }
        val batch = ActivePurgeBatch(
            correlationId = uuidProvider(),
            itemIds = targets.map { it.id }.toSet(),
            requestedBytes = targets.sumOf { it.sizeBytes },
            mode = mode,
            sourceSummary = buildNonPiiSourceSummary(targets),
            createdAtMs = nowMs
        )
        return batch to null
    }

    /**
     * Honest audit status labels — NEVER claims 30-day trash bytes are already freed from disk.
     */
    fun formatAuditStatusLabel(status: String): String {
        return when (status) {
            STATUS_REQUESTED -> "等待系统确认"
            STATUS_CONFIRMED_TRASHED -> "已移入系统 30 天回收站（清空回收站后释放空间）"
            STATUS_CONFIRMED_DELETED -> "已确认永久删除"
            STATUS_EXPORTED_ORIGINAL_KEPT -> "已导出纯静态图副本（原片保留或待确认）"
            STATUS_CANCELLED -> "用户已取消，未改动文件"
            STATUS_FAILED -> "系统请求失败，未改动文件"
            else -> status
        }
    }
}
