package com.indiematrix.swipepurge.model

import android.net.Uri
import java.util.Locale

enum class MediaType {
    IMAGE,
    VIDEO
}

enum class GalleryAccessLevel {
    NONE,
    PARTIAL,
    FULL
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

enum class FilterMode(val label: String, val emoji: String) {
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
    // Offline ML Kit Chinese OCR screenshot shield & disposable expiry radar
    val isProtectedDoc: Boolean = false,
    val protectedReason: String = "",
    val ocrText: String = "",
    val isDisposableExpired: Boolean = false,
    val disposableReason: String = "",
    val ocrAnalyzed: Boolean = false,
    // Wave A: Video 3-frame intelligence (accidental recording + cross-reencode visual dup)
    val videoHash0: Long = 0L,
    val videoHash1: Long = 0L,
    val videoHash2: Long = 0L,
    val isAccidentalClip: Boolean = false,
    val accidentalReason: String = "",
    val videoDupGroupId: Int? = null,
    val videoDupGroupSize: Int = 1,
    val isCanonicalInVideoDup: Boolean = false,
    val videoAnalyzed: Boolean = false,
    // Wave B: Non-portrait composition/aesthetic score + 128-d Int8 LiteRT visual embedding
    val aestheticScore: Float = -1f,
    val embeddingInt8: Int8Embedding? = null,
    val embeddingVer: Int = 0,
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
    val checkedInTrash: Boolean = true,
    val systemTrashedAtMs: Long = 0L,
    // In-memory hint for camera photos resembling documents/receipts (not persisted in Room v5)
    val isSuspectedDocPhoto: Boolean = false
) {
    val isProtectedFromBatchTrash: Boolean
        get() = isProtectedDoc || isBestInGroup || isCanonicalInDup || isCanonicalInVideoDup

    val requiresOcrBeforeBatchTrash: Boolean
        get() = (isScreenshot || isSuspectedDocPhoto) && !ocrAnalyzed

    val isEligibleForOneTapBatchTrash: Boolean
        get() = !isProtectedFromBatchTrash && !requiresOcrBeforeBatchTrash

    val isAlreadySlimmedVideo: Boolean
        get() = mediaType == MediaType.VIDEO && (
            compressedSizeBytes > 0L ||
                compressedOutputUri.isNotBlank() ||
                displayName.endsWith("_1080p.mp4", ignoreCase = true) ||
                displayName.endsWith("_720p.mp4", ignoreCase = true)
            )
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
