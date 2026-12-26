package com.indiematrix.swipepurge.model

import android.net.Uri
import java.util.Locale

enum class MediaType {
    IMAGE,
    VIDEO
}

enum class GalleryAccessMode {
    NONE,
    PARTIAL_USER_SELECTED,
    IMAGES_ONLY,
    VIDEOS_ONLY,
    FULL_IMAGES_PARTIAL_VIDEOS,
    FULL_VIDEOS_PARTIAL_IMAGES,
    FULL_ALL
}

data class GalleryPermissionState(
    val hasFullImages: Boolean,
    val hasFullVideos: Boolean,
    val hasPartialVisual: Boolean
) {
    val mode: GalleryAccessMode
        get() = when {
            hasFullImages && hasFullVideos -> GalleryAccessMode.FULL_ALL
            hasFullImages && hasPartialVisual -> GalleryAccessMode.FULL_IMAGES_PARTIAL_VIDEOS
            hasFullVideos && hasPartialVisual -> GalleryAccessMode.FULL_VIDEOS_PARTIAL_IMAGES
            hasFullImages -> GalleryAccessMode.IMAGES_ONLY
            hasFullVideos -> GalleryAccessMode.VIDEOS_ONLY
            hasPartialVisual -> GalleryAccessMode.PARTIAL_USER_SELECTED
            else -> GalleryAccessMode.NONE
        }

    val imageScope: String?
        get() = when {
            hasFullImages -> "FULL"
            hasPartialVisual -> "PARTIAL"
            else -> null
        }

    val videoScope: String?
        get() = when {
            hasFullVideos -> "FULL"
            hasPartialVisual -> "PARTIAL"
            else -> null
        }

    val canReadImages: Boolean
        get() = imageScope != null

    val canReadVideos: Boolean
        get() = videoScope != null

    val hasAnyAccess: Boolean
        get() = hasFullImages || hasFullVideos || hasPartialVisual

    val summaryLabel: String
        get() = when (mode) {
            GalleryAccessMode.FULL_ALL -> "完整媒体授权"
            GalleryAccessMode.FULL_IMAGES_PARTIAL_VIDEOS -> "全部图片 + 部分已选视频 · 补充完整视频"
            GalleryAccessMode.FULL_VIDEOS_PARTIAL_IMAGES -> "全部视频 + 部分已选图片 · 补充完整图片"
            GalleryAccessMode.IMAGES_ONLY -> "仅图片授权 · 点此补充视频"
            GalleryAccessMode.VIDEOS_ONLY -> "仅视频授权 · 点此补充图片"
            GalleryAccessMode.PARTIAL_USER_SELECTED -> "仅已选部分媒体 · 添加更多"
            GalleryAccessMode.NONE -> "未授权媒体读取"
        }
}

/**
 * Pure-Kotlin Android 7–14+ media permission state evaluator (SP-08).
 * Never collapses IMAGES_ONLY or VIDEOS_ONLY into FULL_ALL on API 33+.
 */
fun evaluateGalleryPermissionState(
    sdkInt: Int,
    imgGranted: Boolean,
    vidGranted: Boolean,
    partialGranted: Boolean,
    legacyStorageGranted: Boolean
): GalleryPermissionState {
    return when {
        sdkInt >= 34 -> GalleryPermissionState(
            hasFullImages = imgGranted,
            hasFullVideos = vidGranted,
            hasPartialVisual = partialGranted && !(imgGranted && vidGranted)
        )
        sdkInt >= 33 -> GalleryPermissionState(
            hasFullImages = imgGranted,
            hasFullVideos = vidGranted,
            hasPartialVisual = false
        )
        else -> GalleryPermissionState(
            hasFullImages = legacyStorageGranted,
            hasFullVideos = legacyStorageGranted,
            hasPartialVisual = false
        )
    }
}

data class ResumePermissionAction(
    val shouldResetCursors: Boolean,
    val shouldRescanGallery: Boolean,
    val shouldFallbackToSandbox: Boolean
)

/**
 * SP-08 R-05 P2: Handles ON_RESUME permission and Android 14 partial-selection refresh.
 * When returning from background while holding `hasPartialVisual`, the user may have modified
 * the selected media set without changing grant booleans (`prev == latest`), so cursors must
 * be reset and the visible media refreshed.
 */
fun decideResumePermissionAction(
    prev: GalleryPermissionState,
    latest: GalleryPermissionState,
    returnedFromBackground: Boolean,
    inRealGalleryUi: Boolean
): ResumePermissionAction {
    val stateChanged = latest != prev
    val partialSelectionMayHaveChanged = returnedFromBackground && latest.hasPartialVisual
    val shouldReset = stateChanged || partialSelectionMayHaveChanged
    val shouldRescan = inRealGalleryUi && shouldReset && latest.hasAnyAccess
    val shouldFallback = inRealGalleryUi && stateChanged && prev.hasAnyAccess && !latest.hasAnyAccess
    return ResumePermissionAction(
        shouldResetCursors = shouldReset,
        shouldRescanGallery = shouldRescan,
        shouldFallbackToSandbox = shouldFallback
    )
}

enum class OcrShieldState {
    PROTECTED,
    DISPOSABLE_EXPIRED,
    DISPOSABLE_ACTIVE,
    CLEAR_NORMAL,
    UNKNOWN_UNCERTAIN,
    OCR_FAILED
}

enum class VideoCompressPreset(val label: String, val shortSidePx: Int, val desc: String) {
    BALANCED_1080P("高清 1080p（推荐）", 1080, "画质几乎无损，体积通常减少 50%–75%"),
    COMPACT_720P("省空间 720p", 720, "适合录屏与日常记录，体积可减少 75%+")
}

enum class PurgeMode {
    SAFE_TRASH_30D,
    PERMANENT_DELETE
}

enum class PhotoStatus {
    PENDING,
    KEPT,
    FAVORITE,
    TRASHED
}

enum class MediaSourceBucket(val label: String, val emoji: String) {
    CAMERA("相机原拍", "📷"),
    WECHAT("微信保存", "💬"),
    QQ("QQ保存", "🐧"),
    XIAOHONGSHU("小红书", "📕"),
    DOUYIN("抖音/快手", "🎵"),
    SCREENSHOTS("系统截屏", "📱"),
    SCREEN_RECORDING("系统录屏", "⏺️"),
    DOWNLOADS("浏览器/下载", "⬇️"),
    UNCATEGORIZED("其他/未分类", "📁")
}

enum class FilterMode(val label: String, val emoji: String) {
    WEEKLY_INBOX("本周新增", "📥"),
    SOURCE_TRIAGE("来源分诊", "🗂️"),
    EXACT_DUP("100%重复", "📋"),
    LARGE_VIDEO("视频瘦身", "🎬"),
    SIMILAR("连拍对比", "👯"),
    MONTH("按月整理", "📅"),
    BLURRY("模糊照", "🌫️"),
    SCREENSHOT("截屏", "📱"),
    FAVORITE("收藏", "⭐")
}

enum class SwipeActionType {
    DELETE_LEFT,
    KEEP_RIGHT,
    FAVORITE_UP
}

/**
 * Lightweight immutable wrapper for Int8 L2-normalized visual embeddings so PhotoItem
 * keeps value equality without overriding equals/hashCode for all 40+ fields.
 */
class Int8Embedding(val bytes: ByteArray) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Int8Embedding) return false
        return bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int = bytes.contentHashCode()
}

data class PhotoItem(
    val id: String,
    val mediaStoreId: Long?,
    val contentUri: Uri?,
    val displayName: String,
    val yearMonth: String,
    val monthLabel: String,
    val dateFormatted: String,
    val dateTimestampMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val relativePath: String,
    val isScreenshot: Boolean,
    val isSandbox: Boolean,
    val sandboxSceneIndex: Int = -1,
    val mediaType: MediaType = MediaType.IMAGE,
    val durationMs: Long = 0L,
    val dateModifiedSec: Long = 0L,
    val dateAddedSec: Long = 0L,
    val bucketDisplayName: String = "",
    val volumeName: String = "external_primary",
    val sourceBucket: MediaSourceBucket = MediaSourceBucket.UNCATEGORIZED,
    val isMotionPhotoCandidate: Boolean = false,
    val motionPhotoEstimatedSavingsBytes: Long = 0L,
    val analyzed: Boolean = false,
    val qualityScore: Float = 50f,
    // Offline ML Kit face detection (for portrait bursts)
    val faceCount: Int = 0,
    val eyesOpenProb: Float = -1f,
    val smileProb: Float = -1f,
    val faceScore: Float = 0f,
    val faceSharpness: Float = -1f,
    val facePosePenalty: Float = 0f,
    val faceAnalyzed: Boolean = false,
    // Offline ML Kit Chinese OCR screenshot shield & disposable expiry radar (SP-07 3-state + manual lock)
    val isProtectedDoc: Boolean = false,
    val protectedReason: String = "",
    val ocrText: String = "",
    val isDisposableExpired: Boolean = false,
    val disposableReason: String = "",
    val ocrShieldState: OcrShieldState = OcrShieldState.UNKNOWN_UNCERTAIN,
    val userProtectionOverride: Int = 0, // 0 = AUTO, 1 = USER_PROTECTED, -1 = USER_UNPROTECTED
    val ocrAnalyzed: Boolean = false,
    // Wave A: Video 3-frame intelligence (SP-01 anti-chaining + SP-02 per-frame validity)
    val videoHash0: Long = 0L,
    val videoHash1: Long = 0L,
    val videoHash2: Long = 0L,
    val validFrameMask: Int = 0,
    val videoFrameError: String = "",
    val isAccidentalClip: Boolean = false,
    val accidentalReason: String = "",
    val videoDupGroupId: Int? = null,
    val videoDupCandidateGroupId: Int? = null,
    val videoDupConfidence: String = "",
    val videoAnalyzed: Boolean = false,
    // Wave B: Non-portrait composition/aesthetic score + 128-d Int8 LiteRT visual embedding
    val aestheticScore: Float = -1f,
    val embeddingInt8: Int8Embedding? = null,
    val embeddingVer: Int = 0,
    // SP-04: Resumable deep index queue state & SP-03 diagnostics
    val deepIndexStatus: String = "PENDING",
    val deepIndexFailCount: Int = 0,
    val deepIndexRetryAfterMs: Long = 0L,
    val lastModelFailure: String = "",
    // 3-stage exact byte duplicate detection (distinct from perceptual dHash bursts)
    val headHashHex: String = "",
    val fullHashHex: String = "",
    val duplicateGroupId: Int? = null,
    val duplicateGroupSize: Int = 1,
    val isCanonicalInDup: Boolean = false,
    // Offline Media3 Transformer video compression metadata
    val compressedOutputUri: String = "",
    val compressedSizeBytes: Long = 0L,
    // End-side CV metrics (populated by ImageAnalyzer)
    val dHash: Long = 0L,
    val dHashHex: String = "0000000000000000",
    val sharpnessScore: Float = 50f,
    val isBlurry: Boolean = false,
    val similarGroupId: Int? = null,
    val similarGroupSize: Int = 1,
    val hammingToBest: Int = 0,
    val isBestInGroup: Boolean = false,
    // Interactive review state
    val status: PhotoStatus = PhotoStatus.PENDING,
    val checkedInTrash: Boolean = true
) {
    /** User manual lock strictly outranks algorithmic classification (SP-07). */
    val isEffectivelyProtected: Boolean
        get() = when {
            userProtectionOverride > 0 -> true
            userProtectionOverride < 0 -> false
            else -> isProtectedDoc || (isScreenshot && ocrShieldState == OcrShieldState.PROTECTED)
        }

    /** Screenshots with protected, unknown/low-info, or failed OCR are excluded from batch clean. */
    val isBatchCleanBlockedByOcr: Boolean
        get() = isEffectivelyProtected || (
            userProtectionOverride == 0 &&
                isScreenshot &&
                (!ocrAnalyzed ||
                    ocrShieldState == OcrShieldState.UNKNOWN_UNCERTAIN ||
                    ocrShieldState == OcrShieldState.OCR_FAILED)
            )
}

data class BatchTrashFilterResult(
    val safeCandidates: List<PhotoItem>,
    val blockedProtectedCount: Int,
    val blockedUnknownOcrCount: Int
) {
    val totalBlockedCount: Int get() = blockedProtectedCount + blockedUnknownOcrCount
}

/**
 * SP-07 R-04 Centralized last-line defense for batch trash operations.
 * Guarantees protected docs, manual locks, and unknown/failed OCR screenshots can never be
 * accidentally batch-moved to trash regardless of caller path.
 */
fun filterSafeBatchTrashCandidates(candidates: List<PhotoItem>): BatchTrashFilterResult {
    val safe = ArrayList<PhotoItem>(candidates.size)
    var protectedBlocked = 0
    var unknownOcrBlocked = 0
    for (item in candidates) {
        when {
            item.isEffectivelyProtected -> protectedBlocked++
            item.isBatchCleanBlockedByOcr -> unknownOcrBlocked++
            else -> safe.add(item)
        }
    }
    return BatchTrashFilterResult(safe, protectedBlocked, unknownOcrBlocked)
}

data class MonthBucket(
    val yearMonth: String,
    val monthLabel: String,
    val totalCount: Int,
    val pendingCount: Int,
    val totalBytes: Long
)

data class SwipeHistoryRecord(
    val photoId: String,
    val previousStatus: PhotoStatus,
    val newStatus: PhotoStatus
)

data class DeviceStorageInfo(
    val totalBytes: Long,
    val usedBytes: Long,
    val freeBytes: Long
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) {
            (usedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0.76f
        }
}

data class PurgeBattleReport(
    val purgedCount: Int,
    val freedBytes: Long,
    val cumulativeFreedBytes: Long,
    val reviewedCount: Int,
    val favoriteCount: Int,
    val isSystemPhysicalPurge: Boolean,
    val timestampLabel: String,
    val purgeMode: PurgeMode = PurgeMode.SAFE_TRASH_30D,
    val videoCount: Int = 0
)

object StorageFormatter {
    fun formatSize(bytes: Long): String {
        val safeBytes = bytes.coerceAtLeast(0L)
        val mb = safeBytes.toDouble() / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format(Locale.US, "%.2f GB", mb / 1024.0)
        } else {
            String.format(Locale.US, "%.1f MB", mb)
        }
    }

    fun formatSizeNumberAndUnit(bytes: Long): Pair<String, String> {
        val safeBytes = bytes.coerceAtLeast(0L)
        val mb = safeBytes.toDouble() / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format(Locale.US, "%.2f", mb / 1024.0) to "GB"
        } else {
            String.format(Locale.US, "%.1f", mb) to "MB"
        }
    }

    fun estimate4KVideoMinutes(bytes: Long): String {
        // Approx 360 MB per minute for mobile 4K 30fps HEVC video
        val mins = bytes.coerceAtLeast(0L).toDouble() / (360.0 * 1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f", mins)
    }

    fun formatDuration(durationMs: Long): String {
        val totalSec = (durationMs.coerceAtLeast(0L) / 1000L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }
}
