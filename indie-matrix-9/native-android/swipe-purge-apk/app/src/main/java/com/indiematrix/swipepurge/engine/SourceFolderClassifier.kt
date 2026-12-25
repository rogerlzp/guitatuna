package com.indiematrix.swipepurge.engine

import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PhotoStatus
import java.util.Locale

data class SourceFolderBucket(
    val key: String,
    val label: String,
    val count: Int,
    val totalBytes: Long
)

object SourceFolderClassifier {

    fun classifySourceFolder(relativePath: String, isScreenshot: Boolean): Pair<String, String> {
        val path = relativePath.lowercase(Locale.ROOT)
        return when {
            path.contains("weixin") || path.contains("wechat") || path.contains("micromsg") ->
                "WECHAT" to "微信"
            path.contains("screenrecord") || path.contains("screen_record") || path.contains("录屏") ->
                "SCREEN_REC" to "录屏"
            isScreenshot ||
                path.contains("screenshot") ||
                path.contains("截屏") ||
                path.contains("截图") ->
                "SCREENSHOT" to "截屏"
            path.contains("download") || path.contains("下载") ->
                "DOWNLOAD" to "下载"
            path.contains("dcim/camera") ||
                path.startsWith("camera/") ||
                path.contains("/camera/") ||
                path == "camera" ->
                "CAMERA" to "相机"
            else -> "OTHER" to "其他"
        }
    }

    fun groupBySourceFolder(photos: List<PhotoItem>): List<SourceFolderBucket> {
        val labelsByKey = mutableMapOf<String, String>()
        val grouped = LinkedHashMap<String, MutableList<PhotoItem>>()
        photos
            .filter { it.status == PhotoStatus.PENDING }
            .forEach { photo ->
                val (key, label) = classifySourceFolder(photo.relativePath, photo.isScreenshot)
                labelsByKey.putIfAbsent(key, label)
                grouped.getOrPut(key) { mutableListOf() }.add(photo)
            }
        return grouped.map { (key, items) ->
            SourceFolderBucket(
                key = key,
                label = labelsByKey[key] ?: "其他",
                count = items.size,
                totalBytes = items.sumOf { it.sizeBytes }
            )
        }.sortedWith(
            compareByDescending<SourceFolderBucket> { it.count }
                .thenByDescending { it.totalBytes }
        )
    }
}