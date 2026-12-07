package com.indiematrix.swipepurge.model

import android.net.Uri
import java.util.Locale

enum class PhotoStatus {
    PENDING,
    KEPT,
    FAVORITE,
    TRASHED
}

enum class FilterMode(val label: String, val emoji: String) {
    MONTH("按月闯关", "📅"),
    SIMILAR("连拍相似组", "👯"),
    BLURRY("疑似模糊照", "🌫️"),
    SCREENSHOT("截图专区", "📱"),
    FAVORITE("收藏精选", "⭐")
}

enum class SwipeActionType {
    DELETE_LEFT,
    KEEP_RIGHT,
    FAVORITE_UP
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
)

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
    val timestampLabel: String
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
}
