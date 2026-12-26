package com.indiematrix.swipepurge.engine

import com.indiematrix.swipepurge.model.MediaSourceBucket
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PhotoStatus
import java.util.Locale

/**
 * Pure-Kotlin read-only App Source Directory Triage classifier (v4.0).
 *
 * Strict invariants (from /local-mumo 3-lab review):
 * - Read-only filter hint ONLY — NEVER auto-selects or triggers deletion.
 * - DCIM/Camera originals are protected with Priority 1 so camera shots are never mislabeled as social junk.
 * - Unknown paths fall back to UNCATEGORIZED (never guess social origin from displayName alone).
 * - Removable SD volumes are tracked separately from internal primary storage.
 */
object MediaSourceClassifier {
    const val RULES_VERSION = 1

    data class SourceBucketStat(
        val bucket: MediaSourceBucket,
        val pendingCount: Int,
        val totalBytes: Long,
        val primaryBytes: Long,
        val removableBytes: Long
    )

    fun isExternalRemovableVolume(volumeName: String): Boolean {
        val norm = volumeName.trim().lowercase(Locale.ROOT)
        return norm.isNotEmpty() && norm != "external_primary" && norm != "external"
    }

    fun classify(
        relativePath: String,
        bucketDisplayName: String,
        @Suppress("UNUSED_PARAMETER") displayName: String,
        isVideo: Boolean,
        @Suppress("UNUSED_PARAMETER") volumeName: String = "external_primary"
    ): MediaSourceBucket {
        val normPath = relativePath
            .replace('\\', '/')
            .trim()
            .trimStart('/')
            .lowercase(Locale.ROOT)
        val normBucket = bucketDisplayName.trim().lowercase(Locale.ROOT)
        val combinedDir = "$normPath/$normBucket"

        // Priority 1: Screenshots / Screen recordings explicitly checked before generic camera prefixes
        if (!isVideo && containsAny(combinedDir, "screenshots", "screen_shot", "截屏", "截图")) {
            return MediaSourceBucket.SCREENSHOTS
        }
        if (isVideo && containsAny(
                combinedDir,
                "screenrecorder",
                "screen_record",
                "screenrecords",
                "movies/screenrecords",
                "dcim/screenrecorder",
                "录屏",
                "屏幕录制"
            )
        ) {
            return MediaSourceBucket.SCREEN_RECORDING
        }

        // Priority 2: Protect Camera originals (never misclassify DCIM/Camera as social junk!)
        if (normPath.startsWith("dcim/camera") ||
            normPath.startsWith("dcim/100andro") ||
            normPath.startsWith("dcim/100media") ||
            normPath.startsWith("dcim/open_camera") ||
            normBucket == "camera" ||
            normBucket == "相机"
        ) {
            return MediaSourceBucket.CAMERA
        }

        // Priority 3..7: Social & download directories (path/bucket only, never displayName!)
        if (containsAny(
                combinedDir,
                "micromsg",
                "pictures/weixin",
                "dcim/weixin",
                "tencent/micromsg",
                "weixin",
                "wechat",
                "微信"
            )
        ) {
            return MediaSourceBucket.WECHAT
        }
        if (containsAny(
                combinedDir,
                "qq_images",
                "qq_favorite",
                "qqfile_recv",
                "tencent/qq",
                "pictures/qq",
                "tim_images"
            )
        ) {
            return MediaSourceBucket.QQ
        }
        if (containsAny(combinedDir, "xiaohongshu", "xhs", "rednote", "小红书")) {
            return MediaSourceBucket.XIAOHONGSHU
        }
        if (containsAny(combinedDir, "douyin", "aweme", "tiktok", "kuaishou", "gifshow", "抖音", "快手")) {
            return MediaSourceBucket.DOUYIN
        }
        if (normPath.startsWith("download/") ||
            normPath.startsWith("downloads/") ||
            normBucket == "download" ||
            normBucket == "downloads" ||
            containsAny(combinedDir, "browser", "quark", "ucdownloads", "浏览器", "下载")
        ) {
            return MediaSourceBucket.DOWNLOADS
        }

        return MediaSourceBucket.UNCATEGORIZED
    }

    fun summarizeSources(items: List<PhotoItem>): List<SourceBucketStat> {
        return items
            .filter { it.status == PhotoStatus.PENDING }
            .groupBy { it.sourceBucket }
            .map { (bucket, list) ->
                var primary = 0L
                var removable = 0L
                for (item in list) {
                    if (isExternalRemovableVolume(item.volumeName)) {
                        removable += item.sizeBytes
                    } else {
                        primary += item.sizeBytes
                    }
                }
                SourceBucketStat(
                    bucket = bucket,
                    pendingCount = list.size,
                    totalBytes = primary + removable,
                    primaryBytes = primary,
                    removableBytes = removable
                )
            }
            .sortedByDescending { it.totalBytes }
    }

    private fun containsAny(haystack: String, vararg needles: String): Boolean {
        for (n in needles) {
            if (haystack.contains(n)) return true
        }
        return false
    }
}
