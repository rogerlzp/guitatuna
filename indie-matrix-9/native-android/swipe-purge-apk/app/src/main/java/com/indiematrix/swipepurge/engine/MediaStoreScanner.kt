package com.indiematrix.swipepurge.engine

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import com.indiematrix.swipepurge.model.DeviceStorageInfo
import com.indiematrix.swipepurge.model.MediaType
import com.indiematrix.swipepurge.model.MonthBucket
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PhotoStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

object MediaStoreScanner {

    @Volatile
    var lastTotalMediaInStore: Int = 0

    private data class RawMediaRecord(
        val mediaId: Long,
        val displayName: String,
        val timestampMs: Long,
        val modSec: Long,
        val sizeBytes: Long,
        val width: Int,
        val height: Int,
        val durationMs: Long,
        val bucketName: String,
        val relPath: String
    )

    private val bitmapCache: LruCache<String, Bitmap> by lazy {
        val maxMemKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        val cacheSizeKb = (maxMemKb / 6).coerceIn(8 * 1024, 48 * 1024)
        object : LruCache<String, Bitmap>(cacheSizeKb) {
            override fun sizeOf(key: String, value: Bitmap): Int {
                return value.byteCount / 1024
            }
        }
    }

    fun queryDeviceStorage(): DeviceStorageInfo {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.blockSizeLong * stat.blockCountLong
            val avail = stat.blockSizeLong * stat.availableBlocksLong
            val used = (total - avail).coerceAtLeast(0L)
            DeviceStorageInfo(totalBytes = total, usedBytes = used, freeBytes = avail)
        } catch (_: Throwable) {
            val fallbackTotal = 128L * 1024L * 1024L * 1024L
            val fallbackUsed = 109L * 1024L * 1024L * 1024L
            DeviceStorageInfo(
                totalBytes = fallbackTotal,
                usedBytes = fallbackUsed,
                freeBytes = fallbackTotal - fallbackUsed
            )
        }
    }

    fun hasImageReadPermission(context: Context): Boolean {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) ==
                    PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                    ) == PackageManager.PERMISSION_GRANTED
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) ==
                    PackageManager.PERMISSION_GRANTED
            }
            else -> {
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                    PackageManager.PERMISSION_GRANTED
            }
        }
    }

    fun hasVideoReadPermission(context: Context): Boolean {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) ==
                    PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                    ) == PackageManager.PERMISSION_GRANTED
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) ==
                    PackageManager.PERMISSION_GRANTED
            }
            else -> {
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                    PackageManager.PERMISSION_GRANTED
            }
        }
    }

    /**
     * 真机 MediaStore 系统级相册 + 视频扫描引擎（v3.3.0）：
     * 1. 图片与视频独立配额（防止大量照片饿死大视频扫描）
     * 2. 精确按权限查询对应表（兼容 API 33/34 单类授权）
     * 3. 排序改用 DATE_TAKEN DESC, DATE_ADDED DESC，防止导入旧图打乱时间线
     * 4. contentUri 直接基于查询集合 collection 构造，消除 VOLUME_EXTERNAL 混用
     */
    private fun resolveCursorRowLimit(context: Context): Int {
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            if (am == null) return@runCatching 50_000
            val info = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            if (am.isLowRamDevice || info.availMem < 400L * 1024L * 1024L) 20_000 else 50_000
        }.getOrDefault(50_000)
    }

    suspend fun scanSystemGallery(
        context: Context,
        maxImageCount: Int = 6000,
        maxVideoCount: Int = 2000
    ): List<PhotoItem> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val cursorLimit = resolveCursorRowLimit(context)
        val (images, imgTotalRows) = if (hasImageReadPermission(context) && maxImageCount > 0) {
            queryMediaCollectionWithCount(
                resolver = resolver,
                isVideo = false,
                maxCount = maxImageCount,
                maxCursorRows = cursorLimit
            )
        } else {
            emptyList<PhotoItem>() to 0
        }
        val (videos, vidTotalRows) = if (hasVideoReadPermission(context) && maxVideoCount > 0) {
            queryMediaCollectionWithCount(
                resolver = resolver,
                isVideo = true,
                maxCount = maxVideoCount,
                maxCursorRows = cursorLimit
            )
        } else {
            emptyList<PhotoItem>() to 0
        }
        lastTotalMediaInStore = imgTotalRows + vidTotalRows
        (images + videos).sortedByDescending { it.dateTimestampMs }
    }

    /**
     * 全历史「历史上的今天」极速游标扫描：
     * 在构造 PhotoItem 之前先按真实跨月 ±2 天区间筛选，突破 1500/2400 首屏配额截断，
     * 可覆盖多年 50,000 条历史记录而耗时极低。
     */
    suspend fun scanOnThisDayGallery(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
        maxCursorRowsPerTable: Int = 50_000
    ): List<PhotoItem> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val images = if (hasImageReadPermission(context)) {
            queryMediaCollection(
                resolver = resolver,
                isVideo = false,
                maxCount = 500,
                maxCursorRows = maxCursorRowsPerTable,
                timestampFilter = { ts -> isOnThisDayTimestamp(ts, nowMs) }
            )
        } else {
            emptyList()
        }
        val videos = if (hasVideoReadPermission(context)) {
            queryMediaCollection(
                resolver = resolver,
                isVideo = true,
                maxCount = 200,
                maxCursorRows = maxCursorRowsPerTable,
                timestampFilter = { ts -> isOnThisDayTimestamp(ts, nowMs) }
            )
        } else {
            emptyList()
        }
        (images + videos).sortedByDescending { it.dateTimestampMs }
    }

    suspend fun queryItemsByIds(
        context: Context,
        mediaStoreIds: List<Long>,
        isVideo: Boolean
    ): List<PhotoItem> = withContext(Dispatchers.IO) {
        if (mediaStoreIds.isEmpty()) return@withContext emptyList()
        val hasPermission = if (isVideo) hasVideoReadPermission(context) else hasImageReadPermission(context)
        if (!hasPermission) return@withContext emptyList()

        val resolver = context.contentResolver
        val collection: Uri = if (isVideo) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
        }

        val projectionList = mutableListOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME
        )
        if (isVideo) {
            projectionList.add(MediaStore.Video.Media.DURATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projectionList.add(MediaStore.MediaColumns.RELATIVE_PATH)
        } else {
            @Suppress("DEPRECATION")
            projectionList.add(MediaStore.MediaColumns.DATA)
        }
        val projection = projectionList.toTypedArray()
        val ymFmt = SimpleDateFormat("yyyy-MM", Locale.US)
        val monthLabelFmt = SimpleDateFormat("yyyy年MM月", Locale.CHINA)
        val fullDateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val trashedClause = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            " AND ${MediaStore.MediaColumns.IS_TRASHED} = 0"
        } else {
            ""
        }

        val result = ArrayList<PhotoItem>()
        val idChunks = mediaStoreIds.distinct().chunked(400)
        for (idChunk in idChunks) {
            if (idChunk.isEmpty()) continue
            val placeholders = idChunk.joinToString(",") { "?" }
            val selection = "${MediaStore.MediaColumns._ID} IN ($placeholders)$trashedClause"
            val selectionArgs = idChunk.map { it.toString() }.toTypedArray()
            try {
                val cursor = resolver.query(collection, projection, selection, selectionArgs, null)
                cursor?.use { c ->
                    val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameCol = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                    val dateTakenCol = c.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
                    val dateAddedCol = c.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                    val dateModCol = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                    val sizeCol = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
                    val widthCol = c.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                    val heightCol = c.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
                    val bucketCol = c.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                    val durCol = if (isVideo) c.getColumnIndex(MediaStore.Video.Media.DURATION) else -1
                    val pathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                    } else {
                        @Suppress("DEPRECATION")
                        c.getColumnIndex(MediaStore.MediaColumns.DATA)
                    }

                    while (c.moveToNext()) {
                        val takenMs = if (dateTakenCol >= 0) c.getLong(dateTakenCol) else 0L
                        val addedSec = if (dateAddedCol >= 0) c.getLong(dateAddedCol) else 0L
                        val modSec = if (dateModCol >= 0) c.getLong(dateModCol) else addedSec
                        val timestampMs = when {
                            takenMs > 946684800000L -> takenMs
                            addedSec > 946684800L -> addedSec * 1000L
                            else -> System.currentTimeMillis()
                        }

                        val mediaId = c.getLong(idCol)
                        val contentUri = ContentUris.withAppendedId(collection, mediaId)
                        val defaultExt = if (isVideo) "VID_$mediaId.mp4" else "IMG_$mediaId.jpg"
                        val rawName = if (nameCol >= 0) c.getString(nameCol) else null
                        val displayName = rawName?.takeIf { it.isNotBlank() } ?: defaultExt

                        val fallbackSize = if (isVideo) 18_500_000L else 1_850_000L
                        val sizeBytes = (if (sizeCol >= 0) c.getLong(sizeCol) else 0L)
                            .let { if (it > 0L) it else fallbackSize }
                        val width = (if (widthCol >= 0) c.getInt(widthCol) else 0)
                            .let { if (it > 0) it else 1080 }
                        val height = (if (heightCol >= 0) c.getInt(heightCol) else 0)
                            .let { if (it > 0) it else 1920 }
                        val durationMs = if (isVideo && durCol >= 0) c.getLong(durCol).coerceAtLeast(0L) else 0L

                        val bucketName = (if (bucketCol >= 0) c.getString(bucketCol) else null).orEmpty()
                        val relPath = (if (pathCol >= 0) c.getString(pathCol) else null)
                            ?.takeIf { it.isNotBlank() }
                            ?: bucketName.ifBlank { "DCIM/Camera/" }

                        val dateObj = Date(timestampMs)
                        val yearMonth = ymFmt.format(dateObj)
                        val monthLabel = monthLabelFmt.format(dateObj)
                        val dateFormatted = fullDateFmt.format(dateObj)

                        val combinedLower = "$relPath/$bucketName/$displayName".lowercase(Locale.ROOT)
                        val isScreenshot = !isVideo && (
                            combinedLower.contains("screenshot") ||
                                combinedLower.contains("screen_shot") ||
                                combinedLower.contains("截屏") ||
                                combinedLower.contains("截图")
                            )

                        val idPrefix = if (isVideo) "vid" else "img"
                        result.add(
                            PhotoItem(
                                id = "${idPrefix}_$mediaId",
                                mediaStoreId = mediaId,
                                contentUri = contentUri,
                                displayName = displayName,
                                yearMonth = yearMonth,
                                monthLabel = monthLabel,
                                dateFormatted = dateFormatted,
                                dateTimestampMs = timestampMs,
                                sizeBytes = sizeBytes,
                                width = width,
                                height = height,
                                relativePath = relPath,
                                isScreenshot = isScreenshot,
                                isSandbox = false,
                                mediaType = if (isVideo) MediaType.VIDEO else MediaType.IMAGE,
                                durationMs = durationMs,
                                dateModifiedSec = modSec
                            )
                        )
                    }
                }
            } catch (_: SecurityException) {
                continue
            } catch (_: Throwable) {
                continue
            }
        }
        result
    }

    private fun queryMediaCollection(
        resolver: android.content.ContentResolver,
        isVideo: Boolean,
        maxCount: Int,
        maxCursorRows: Int = maxCount,
        timestampFilter: ((Long) -> Boolean)? = null
    ): List<PhotoItem> = queryMediaCollectionWithCount(
        resolver = resolver,
        isVideo = isVideo,
        maxCount = maxCount,
        maxCursorRows = maxCursorRows,
        timestampFilter = timestampFilter
    ).first

    private fun queryMediaCollectionWithCount(
        resolver: android.content.ContentResolver,
        isVideo: Boolean,
        maxCount: Int,
        maxCursorRows: Int = maxCount,
        timestampFilter: ((Long) -> Boolean)? = null
    ): Pair<List<PhotoItem>, Int> {
        val result = ArrayList<PhotoItem>()
        val collection: Uri = if (isVideo) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
        }

        val projectionList = mutableListOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME
        )
        if (isVideo) {
            projectionList.add(MediaStore.Video.Media.DURATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projectionList.add(MediaStore.MediaColumns.RELATIVE_PATH)
        } else {
            @Suppress("DEPRECATION")
            projectionList.add(MediaStore.MediaColumns.DATA)
        }

        val sortOrder = "${MediaStore.MediaColumns.DATE_TAKEN} DESC, ${MediaStore.MediaColumns.DATE_ADDED} DESC"
        val fallbackSortOrder = "${MediaStore.MediaColumns.DATE_ADDED} DESC"
        val projection = projectionList.toTypedArray()
        val ymFmt = SimpleDateFormat("yyyy-MM", Locale.US)
        val monthLabelFmt = SimpleDateFormat("yyyy年MM月", Locale.CHINA)
        val fullDateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

        val selectionPrimary = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            "${MediaStore.MediaColumns.IS_TRASHED} = 0"
        } else {
            null
        }

        fun runQuery(selection: String?, order: String): android.database.Cursor? {
            return resolver.query(collection, projection, selection, null, order)
        }

        fun buildPhotoItem(rec: RawMediaRecord): PhotoItem {
            val contentUri = ContentUris.withAppendedId(collection, rec.mediaId)
            val dateObj = Date(rec.timestampMs)
            val yearMonth = ymFmt.format(dateObj)
            val monthLabel = monthLabelFmt.format(dateObj)
            val dateFormatted = fullDateFmt.format(dateObj)
            val combinedLower = "${rec.relPath}/${rec.bucketName}/${rec.displayName}".lowercase(Locale.ROOT)
            val isScreenshot = !isVideo && (
                combinedLower.contains("screenshot") ||
                    combinedLower.contains("screen_shot") ||
                    combinedLower.contains("截屏") ||
                    combinedLower.contains("截图")
                )
            val idPrefix = if (isVideo) "vid" else "img"
            return PhotoItem(
                id = "${idPrefix}_${rec.mediaId}",
                mediaStoreId = rec.mediaId,
                contentUri = contentUri,
                displayName = rec.displayName,
                yearMonth = yearMonth,
                monthLabel = monthLabel,
                dateFormatted = dateFormatted,
                dateTimestampMs = rec.timestampMs,
                sizeBytes = rec.sizeBytes,
                width = rec.width,
                height = rec.height,
                relativePath = rec.relPath,
                isScreenshot = isScreenshot,
                isSandbox = false,
                mediaType = if (isVideo) MediaType.VIDEO else MediaType.IMAGE,
                durationMs = rec.durationMs,
                dateModifiedSec = rec.modSec
            )
        }

        var totalSeenRows = 0
        try {
            val cursor = try {
                runQuery(selectionPrimary, sortOrder)
            } catch (_: IllegalArgumentException) {
                try {
                    runQuery(null, sortOrder)
                } catch (_: IllegalArgumentException) {
                    runQuery(null, fallbackSortOrder)
                }
            }
            cursor?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val dateTakenCol = c.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
                val dateAddedCol = c.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                val dateModCol = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val sizeCol = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val widthCol = c.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                val heightCol = c.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
                val bucketCol = c.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                val durCol = if (isVideo) c.getColumnIndex(MediaStore.Video.Media.DURATION) else -1
                val pathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else {
                    @Suppress("DEPRECATION")
                    c.getColumnIndex(MediaStore.MediaColumns.DATA)
                }

                if (timestampFilter != null) {
                    while (c.moveToNext() && result.size < maxCount && totalSeenRows < maxCursorRows) {
                        totalSeenRows++
                        val takenMs = if (dateTakenCol >= 0) c.getLong(dateTakenCol) else 0L
                        val addedSec = if (dateAddedCol >= 0) c.getLong(dateAddedCol) else 0L
                        val modSec = if (dateModCol >= 0) c.getLong(dateModCol) else addedSec
                        val timestampMs = when {
                            takenMs > 946684800000L -> takenMs
                            addedSec > 946684800L -> addedSec * 1000L
                            else -> System.currentTimeMillis()
                        }
                        if (!timestampFilter(timestampMs)) continue

                        val mediaId = c.getLong(idCol)
                        val defaultExt = if (isVideo) "VID_$mediaId.mp4" else "IMG_$mediaId.jpg"
                        val rawName = if (nameCol >= 0) c.getString(nameCol) else null
                        val displayName = rawName?.takeIf { it.isNotBlank() } ?: defaultExt
                        val fallbackSize = if (isVideo) 18_500_000L else 1_850_000L
                        val sizeBytes = (if (sizeCol >= 0) c.getLong(sizeCol) else 0L)
                            .let { if (it > 0L) it else fallbackSize }
                        val width = (if (widthCol >= 0) c.getInt(widthCol) else 0)
                            .let { if (it > 0) it else 1080 }
                        val height = (if (heightCol >= 0) c.getInt(heightCol) else 0)
                            .let { if (it > 0) it else 1920 }
                        val durationMs = if (isVideo && durCol >= 0) c.getLong(durCol).coerceAtLeast(0L) else 0L
                        val bucketName = (if (bucketCol >= 0) c.getString(bucketCol) else null).orEmpty()
                        val relPath = (if (pathCol >= 0) c.getString(pathCol) else null)
                            ?.takeIf { it.isNotBlank() }
                            ?: bucketName.ifBlank { "DCIM/Camera/" }

                        result.add(
                            buildPhotoItem(
                                RawMediaRecord(
                                    mediaId = mediaId,
                                    displayName = displayName,
                                    timestampMs = timestampMs,
                                    modSec = modSec,
                                    sizeBytes = sizeBytes,
                                    width = width,
                                    height = height,
                                    durationMs = durationMs,
                                    bucketName = bucketName,
                                    relPath = relPath
                                )
                            )
                        )
                    }
                } else {
                    // Single forward pass over Cursor without moveToPosition backward seeks
                    val rawRecords = ArrayList<RawMediaRecord>(minOf(maxCount * 2, 4096))
                    val selectorRows = ArrayList<RawCursorRow>(minOf(maxCount * 2, 4096))
                    val nowFallback = System.currentTimeMillis()
                    while (c.moveToNext() && totalSeenRows < maxCursorRows) {
                        val rowIdx = totalSeenRows
                        totalSeenRows++
                        val takenMs = if (dateTakenCol >= 0) c.getLong(dateTakenCol) else 0L
                        val addedSec = if (dateAddedCol >= 0) c.getLong(dateAddedCol) else 0L
                        val modSec = if (dateModCol >= 0) c.getLong(dateModCol) else addedSec
                        val timestampMs = when {
                            takenMs > 946684800000L -> takenMs
                            addedSec > 946684800L -> addedSec * 1000L
                            else -> nowFallback
                        }
                        val mediaId = c.getLong(idCol)
                        val defaultExt = if (isVideo) "VID_$mediaId.mp4" else "IMG_$mediaId.jpg"
                        val rawName = if (nameCol >= 0) c.getString(nameCol) else null
                        val displayName = rawName?.takeIf { it.isNotBlank() } ?: defaultExt
                        val fallbackSize = if (isVideo) 18_500_000L else 1_850_000L
                        val sizeBytes = (if (sizeCol >= 0) c.getLong(sizeCol) else 0L)
                            .let { if (it > 0L) it else fallbackSize }
                        val width = (if (widthCol >= 0) c.getInt(widthCol) else 0)
                            .let { if (it > 0) it else 1080 }
                        val height = (if (heightCol >= 0) c.getInt(heightCol) else 0)
                            .let { if (it > 0) it else 1920 }
                        val durationMs = if (isVideo && durCol >= 0) c.getLong(durCol).coerceAtLeast(0L) else 0L
                        val bucketName = (if (bucketCol >= 0) c.getString(bucketCol) else null).orEmpty()
                        val relPath = (if (pathCol >= 0) c.getString(pathCol) else null)
                            ?.takeIf { it.isNotBlank() }
                            ?: bucketName.ifBlank { "DCIM/Camera/" }

                        rawRecords.add(
                            RawMediaRecord(
                                mediaId = mediaId,
                                displayName = displayName,
                                timestampMs = timestampMs,
                                modSec = modSec,
                                sizeBytes = sizeBytes,
                                width = width,
                                height = height,
                                durationMs = durationMs,
                                bucketName = bucketName,
                                relPath = relPath
                            )
                        )
                        selectorRows.add(
                            RawCursorRow(
                                index = rowIdx,
                                mediaId = mediaId,
                                sizeBytes = sizeBytes,
                                timestampMs = timestampMs
                            )
                        )
                    }
                    val chosen = if (isVideo) {
                        GalleryCandidateSelector.selectOptimalVideoIndices(selectorRows, maxCount)
                    } else {
                        GalleryCandidateSelector.selectOptimalImageIndices(selectorRows, maxCount)
                    }
                    for (recIdx in rawRecords.indices) {
                        if (recIdx in chosen) {
                            result.add(buildPhotoItem(rawRecords[recIdx]))
                        }
                    }
                }
            }
        } catch (_: SecurityException) {
            return emptyList<PhotoItem>() to totalSeenRows
        } catch (_: Throwable) {
            return result to totalSeenRows
        }

        return result to totalSeenRows
    }

    /**
     * Precomputes the cross-month/leap-year ±2 day (MONTH, DAY_OF_MONTH) window once
     * so callers scanning thousands of items never allocate a Calendar per photo.
     */
    fun buildOnThisDayMonthDaySet(
        nowMs: Long = System.currentTimeMillis()
    ): Set<Pair<Int, Int>> {
        val validMonthDays = HashSet<Pair<Int, Int>>(6)
        for (offset in -2..2) {
            val c = Calendar.getInstance().apply {
                timeInMillis = nowMs
                add(Calendar.DAY_OF_YEAR, offset)
            }
            validMonthDays.add(c.get(Calendar.MONTH) to c.get(Calendar.DAY_OF_MONTH))
        }
        if ((Calendar.FEBRUARY to 28) in validMonthDays) {
            validMonthDays.add(Calendar.FEBRUARY to 29)
        }
        return validMonthDays
    }

    /**
     * 纯 Kotlin 跨月/跨年/闰年「历史上的今天」时间戳判定：
     * - 至少早于当前约 10 个月（300 天），确保 1 月 1 日绝不会把昨天 12 月 31 日误判为往年今日
     * - 真实日历 ±2 天窗口自动覆盖跨月边界（1/1 ↔ 12/30–31、3/1 ↔ 2/27–29）
     */
    fun isOnThisDayTimestamp(
        itemTimestampMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (nowMs - itemTimestampMs < 300L * 86_400_000L) return false
        val validMonthDays = buildOnThisDayMonthDaySet(nowMs)
        val itemCal = Calendar.getInstance().apply { timeInMillis = itemTimestampMs }
        return (itemCal.get(Calendar.MONTH) to itemCal.get(Calendar.DAY_OF_MONTH)) in validMonthDays
    }

    /**
     * 怀旧留存钩子：筛选「历史上的今天」（往年同一月日 ±2 天跨月窗口内的待处理回忆）
     */
    fun filterOnThisDay(
        photos: List<PhotoItem>,
        nowMs: Long = System.currentTimeMillis()
    ): List<PhotoItem> {
        val validMonthDays = buildOnThisDayMonthDaySet(nowMs)
        val itemCal = Calendar.getInstance()
        val minAgeMs = 300L * 86_400_000L
        return photos.filter { item ->
            if (item.status != PhotoStatus.PENDING) return@filter false
            if (nowMs - item.dateTimestampMs < minAgeMs) return@filter false
            itemCal.timeInMillis = item.dateTimestampMs
            (itemCal.get(Calendar.MONTH) to itemCal.get(Calendar.DAY_OF_MONTH)) in validMonthDays
        }
    }

    /**
     * 按拍摄年月聚合分组统计
     */
    fun groupPhotosByMonth(photos: List<PhotoItem>): List<MonthBucket> {
        return photos
            .groupBy { it.yearMonth }
            .entries
            .sortedByDescending { it.key }
            .map { (ym, items) ->
                MonthBucket(
                    yearMonth = ym,
                    monthLabel = items.first().monthLabel,
                    totalCount = items.size,
                    pendingCount = items.count { it.status == PhotoStatus.PENDING },
                    totalBytes = items.sumOf { it.sizeBytes }
                )
            }
    }

    /**
     * 高速加载卡片预览与端侧视觉采样 Bitmap（带 LruCache 缓存）
     */
    suspend fun loadBitmapForPhoto(
        context: Context,
        photo: PhotoItem,
        targetMaxSide: Int = 720
    ): Bitmap? = withContext(Dispatchers.IO) {
        val bucketSide = when {
            targetMaxSide <= 360 -> 256
            targetMaxSide <= 960 -> 800
            else -> 1600
        }
        val cacheKey = "${photo.id}_$bucketSide"
        bitmapCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }

        val loaded: Bitmap? = if (photo.isSandbox) {
            val (w, h) = when (bucketSide) {
                256 -> 180 to 240
                800 -> 540 to 720
                else -> 900 to 1200
            }
            renderSandboxBitmap(photo.sandboxSceneIndex, w, h)
        } else {
            val uri = photo.contentUri ?: return@withContext null
            decodeMediaUriBitmap(context, uri, bucketSide, photo.mediaType)
        }

        if (loaded != null && !loaded.isRecycled) {
            bitmapCache.put(cacheKey, loaded)
        }
        loaded
    }

    /**
     * 卡片切牌零闪烁预取：提前将接下来 3 张图解码进 LruCache
     */
    suspend fun preloadBitmaps(
        context: Context,
        photos: List<PhotoItem>,
        targetMaxSide: Int = 800
    ) = withContext(Dispatchers.IO) {
        photos.take(3).forEach { item ->
            runCatching { loadBitmapForPhoto(context, item, targetMaxSide) }
        }
    }

    private fun applyExifOrientation(context: Context, uri: Uri, raw: Bitmap): Bitmap {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return raw
        }
        return runCatching {
            val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
            if (rotated !== raw) raw.recycle()
            rotated
        }.getOrDefault(raw)
    }

    private fun decodeMediaUriBitmap(
        context: Context,
        uri: Uri,
        maxSide: Int,
        mediaType: MediaType
    ): Bitmap? {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && (maxSide <= 960 || mediaType == MediaType.VIDEO)) {
            try {
                return resolver.loadThumbnail(uri, Size(maxSide, maxSide), null)
            } catch (_: Throwable) {
                // Fallback below
            }
        }

        if (mediaType == MediaType.VIDEO) {
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(context, uri)
                val frame = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L)
                frame?.let { bmp ->
                    val maxDim = max(bmp.width, bmp.height).coerceAtLeast(1)
                    if (maxDim > maxSide) {
                        val scale = maxSide.toFloat() / maxDim.toFloat()
                        val scaled = Bitmap.createScaledBitmap(
                            bmp,
                            max(1, (bmp.width * scale).toInt()),
                            max(1, (bmp.height * scale).toInt()),
                            true
                        )
                        if (scaled !== bmp) bmp.recycle()
                        scaled
                    } else {
                        bmp
                    }
                }
            } catch (_: Throwable) {
                null
            } finally {
                try {
                    retriever.release()
                } catch (_: Throwable) {
                }
            }
        }

        return try {
            val boundsOpts = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            val srcW = boundsOpts.outWidth
            val srcH = boundsOpts.outHeight
            if (srcW <= 0 || srcH <= 0) return null

            var sampleSize = 1
            while ((srcW / sampleSize) > maxSide * 2 || (srcH / sampleSize) > maxSide * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
            decoded?.let { applyExifOrientation(context, uri, it) }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * 🧪 沙盒模拟 24 张演示照片生成器：
     * 包含真实像素绘制的 3 组连拍相似照（共10张）、5 张失焦手抖模糊照、5 张手机截屏与 4 张高清风光精选照，
     * 在空相册模拟器或未授权状态下也能 100% 跑通真实 dHash + 拉普拉斯清晰度分析与滑屏清理全流程！
     */
    fun generateSandbox24Photos(): List<PhotoItem> {
        data class Spec(
            val index: Int,
            val name: String,
            val ym: String,
            val monthLbl: String,
            val dateStr: String,
            val tsMs: Long,
            val sizeMb: Float,
            val w: Int,
            val h: Int,
            val path: String,
            val screenshot: Boolean,
            val mediaType: MediaType = MediaType.IMAGE,
            val durationMs: Long = 0L
        )

        val ymFmt = SimpleDateFormat("yyyy-MM", Locale.US)
        val mlFmt = SimpleDateFormat("yyyy年MM月", Locale.CHINA)
        val fullFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val oneYearAgo = Calendar.getInstance().apply { add(Calendar.YEAR, -1) }.timeInMillis
        val twoYearsAgo = Calendar.getInstance().apply { add(Calendar.YEAR, -2) }.timeInMillis

        val baseTs = 1765020000000L
        val specs = listOf(
            // Large Sandbox Videos (24..27) totaling ~480 MB for immediate Video/Large Aha demo
            Spec(24, "VID_20261206_4K海边延时摄影.mp4", "2026-12", "2026年12月", "2026-12-06 17:52", baseTs + 86_400_000L, 186.4f, 3840, 2160, "DCIM/Camera/", false, MediaType.VIDEO, 102_000L),
            Spec(25, "ScreenRecord_20261204_手游录屏废片.mp4", "2026-12", "2026年12月", "2026-12-04 22:15", baseTs - 60_000_000L, 142.0f, 1080, 2400, "Movies/ScreenRecords/", false, MediaType.VIDEO, 138_000L),
            Spec(26, "VID_20261128_口袋误触黑屏录像.mp4", "2026-11", "2026年11月", "2026-11-28 14:20", baseTs - 760_000_000L, 94.5f, 1920, 1080, "DCIM/Camera/", false, MediaType.VIDEO, 47_000L),
            Spec(27, "VID_20261119_橘猫翻跟头抓拍.mp4", "2026-11", "2026年11月", "2026-11-19 19:08", baseTs - 1_510_000_000L, 58.2f, 1920, 1080, "DCIM/Camera/", false, MediaType.VIDEO, 19_000L),

            // Burst Group A (0..3): Sunset Ocean 4-shot burst (2026-12)
            Spec(0, "IMG_20261205_海边落日连拍_01.JPG", "2026-12", "2026年12月", "2026-12-05 17:48", baseTs - 10_000L, 5.1f, 4032, 3024, "DCIM/Camera/", false),
            Spec(1, "IMG_20261205_海边落日连拍_02_最佳.JPG", "2026-12", "2026年12月", "2026-12-05 17:48", baseTs - 20_000L, 5.6f, 4032, 3024, "DCIM/Camera/", false),
            Spec(2, "IMG_20261205_海边落日连拍_03.JPG", "2026-12", "2026年12月", "2026-12-05 17:48", baseTs - 30_000L, 4.9f, 4032, 3024, "DCIM/Camera/", false),
            Spec(3, "IMG_20261205_海边落日连拍_04.JPG", "2026-12", "2026年12月", "2026-12-05 17:48", baseTs - 40_000L, 4.8f, 4032, 3024, "DCIM/Camera/", false),

            // Screenshots in 2026-12 (4..5)
            Spec(4, "Screenshot_20261204_丰巢取件码8492.png", "2026-12", "2026年12月", "2026-12-04 19:15", baseTs - 90_000_000L, 1.6f, 1080, 2400, "Pictures/Screenshots/", true),
            Spec(5, "Screenshot_20261203_外卖神券过期截屏.png", "2026-12", "2026年12月", "2026-12-03 12:06", baseTs - 160_000_000L, 2.2f, 1080, 2400, "Pictures/Screenshots/", true),

            // Blurry shots in 2026-12 (6..7)
            Spec(6, "IMG_20261202_夜跑手抖虚影废片.JPG", "2026-12", "2026年12月", "2026-12-02 21:33", baseTs - 240_000_000L, 5.4f, 4032, 3024, "DCIM/Camera/", false),
            Spec(7, "IMG_20261201_口袋误触失焦黑糊.JPG", "2026-12", "2026年12月", "2026-12-01 09:12", baseTs - 320_000_000L, 3.7f, 4032, 3024, "DCIM/Camera/", false),

            // Burst Group B (8..10): Portrait 3-shot burst (2026-12) — shot 8 sharp but blinking, shot 9 open-eyed smiling!
            Spec(8, "IMG_20261201_闺蜜海边合影_01_闭眼糊.JPG", "2026-12", "2026年12月", "2026-12-01 08:20", baseTs - 350_000_000L, 4.5f, 3024, 4032, "DCIM/Camera/", false),
            Spec(9, "IMG_20261201_闺蜜海边合影_02_睁眼微笑最佳.JPG", "2026-12", "2026年12月", "2026-12-01 08:20", baseTs - 351_000_000L, 4.1f, 3024, 4032, "DCIM/Camera/", false),
            Spec(10, "IMG_20261201_闺蜜海边合影_03_普通.JPG", "2026-12", "2026年12月", "2026-12-01 08:20", baseTs - 352_000_000L, 4.0f, 3024, 4032, "DCIM/Camera/", false),

            // Crisp Scenic in 2026-12 (11)
            Spec(11, "RAW_20261201_川西雪山银河延时.JPG", "2026-12", "2026年12月", "2026-12-01 01:05", baseTs - 390_000_000L, 8.6f, 4032, 3024, "DCIM/Camera/", false),

            // Burst Group C (12..14): Cyberpunk Neon Night Street 3-shot burst (2026-11)
            Spec(12, "IMG_20261124_赛博霓虹街拍_01.JPG", "2026-11", "2026年11月", "2026-11-24 20:44", baseTs - 1_100_000_000L, 6.4f, 3024, 4032, "DCIM/Camera/", false),
            Spec(13, "IMG_20261124_赛博霓虹街拍_02_最佳.JPG", "2026-11", "2026年11月", "2026-11-24 20:44", baseTs - 1_100_010_000L, 6.9f, 3024, 4032, "DCIM/Camera/", false),
            Spec(14, "IMG_20261124_赛博霓虹街拍_03.JPG", "2026-11", "2026年11月", "2026-11-24 20:44", baseTs - 1_100_020_000L, 6.2f, 3024, 4032, "DCIM/Camera/", false),

            // Blurry & Screenshots in 2026-11 (15..19)
            Spec(15, "IMG_20261120_车窗失焦路灯重影.JPG", "2026-11", "2026年11月", "2026-11-20 22:18", baseTs - 1_400_000_000L, 4.8f, 4032, 3024, "DCIM/Camera/", false),
            Spec(16, "IMG_20261118_聚餐抓拍手抖糊片.JPG", "2026-11", "2026年11月", "2026-11-18 19:50", baseTs - 1_600_000_000L, 5.2f, 4032, 3024, "DCIM/Camera/", false),
            Spec(17, "Screenshot_20261116_电子发票与转账回执.png", "2026-11", "2026年11月", "2026-11-16 15:22", baseTs - 1_750_000_000L, 2.7f, 1080, 2400, "Pictures/Screenshots/", true),
            Spec(18, "Screenshot_20261112_高铁候补车次详情.png", "2026-11", "2026年11月", "2026-11-12 10:08", baseTs - 2_050_000_000L, 1.9f, 1080, 2400, "Pictures/Screenshots/", true),
            Spec(19, "IMG_20261108_手冲拿铁拉花特写.JPG", "2026-11", "2026年11月", "2026-11-08 14:30", baseTs - 2_400_000_000L, 4.3f, 3024, 4032, "DCIM/Camera/", false),

            // 2026-10 Archive (20..23)
            Spec(20, "IMG_20261026_电梯对焦失败模糊.JPG", "2026-10", "2026年10月", "2026-10-26 18:05", baseTs - 3_500_000_000L, 3.9f, 3024, 4032, "DCIM/Camera/", false),
            Spec(21, "Screenshot_20261021_银行卡备用密码.png", "2026-10", "2026年10月", "2026-10-21 21:14", baseTs - 3_900_000_000L, 1.3f, 1080, 2400, "Pictures/Screenshots/", true),
            Spec(22, "IMG_去年今日_深秋银杏大道阳光.JPG", ymFmt.format(Date(oneYearAgo)), mlFmt.format(Date(oneYearAgo)), fullFmt.format(Date(oneYearAgo)), oneYearAgo, 6.5f, 4032, 3024, "DCIM/Camera/", false),
            Spec(23, "IMG_前年今日_Livehouse摇滚现场.JPG", ymFmt.format(Date(twoYearsAgo)), mlFmt.format(Date(twoYearsAgo)), fullFmt.format(Date(twoYearsAgo)), twoYearsAgo, 6.0f, 4032, 3024, "DCIM/Camera/", false),
            // Exact byte-duplicate demo copies (same sandboxSceneIndex & sizeBytes as index 1 and index 27)
            Spec(1, "IMG_20261205_海边落日_微信重复保存.JPG", "2026-12", "2026年12月", "2026-12-05 18:10", baseTs + 12_000L, 5.6f, 4032, 3024, "Pictures/WeiXin/", false),
            Spec(27, "VID_20261119_橘猫翻跟头_转发副本.mp4", "2026-11", "2026年11月", "2026-11-19 21:40", baseTs - 1_500_000_000L, 58.2f, 1920, 1080, "Download/", false, MediaType.VIDEO, 19_000L),
            // Visual-only re-encoded video copy of scene 24 (different size & duration -> caught by 3-frame video dedup, NOT SHA-256!)
            Spec(24, "VID_20261206_海边延时_微信压缩版.mp4", "2026-12", "2026年12月", "2026-12-06 18:22", baseTs + 88_000_000L, 48.2f, 1280, 720, "Pictures/WeiXin/", false, MediaType.VIDEO, 101_000L),
            // Extra expired disposable screenshots (28..29) so preference learner & expiry radar shine in sandbox
            Spec(28, "Screenshot_20261102_菜鸟驿站取件码.png", "2026-11", "2026年11月", "2026-11-02 18:02", baseTs - 2_900_000_000L, 1.4f, 1080, 2400, "Pictures/Screenshots/", true),
            Spec(29, "Screenshot_20261029_优惠券已失效.png", "2026-10", "2026年10月", "2026-10-29 13:18", baseTs - 3_250_000_000L, 1.7f, 1080, 2400, "Pictures/Screenshots/", true)
        )

        return specs.mapIndexed { listIdx, s ->
            PhotoItem(
                id = String.format(Locale.US, "sandbox_%02d", listIdx + 1),
                mediaStoreId = null,
                contentUri = null,
                displayName = s.name,
                yearMonth = s.ym,
                monthLabel = s.monthLbl,
                dateFormatted = s.dateStr,
                dateTimestampMs = s.tsMs,
                sizeBytes = (s.sizeMb * 1024f * 1024f).toLong(),
                width = s.w,
                height = s.h,
                relativePath = s.path,
                isScreenshot = s.screenshot,
                isSandbox = true,
                sandboxSceneIndex = s.index,
                mediaType = s.mediaType,
                durationMs = s.durationMs,
                dateModifiedSec = s.tsMs / 1000L
            )
        }
    }

    /**
     * 使用 Android 原生 Canvas 实时渲染 24 张风格逼真的合成照片：
     * - 连拍组共享主构图但带有微距位移与清晰度差异（令真实 9x8 dHash 汉明距离 <= 4，且最佳帧清晰度最高）
     * - 模糊废片仅使用低频柔和径向渐变并进行盒式平滑（令真实拉普拉斯边缘方差显著低于阈值）
     * - 手机截图包含逼真顶栏状态栏、二维码/取件码框或群聊气泡
     */
    fun renderSandboxBitmap(sceneIndex: Int, width: Int, height: Int): Bitmap {
        val w = max(64, width)
        val h = max(64, height)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val wf = w.toFloat()
        val hf = h.toFloat()

        when (sceneIndex) {
            // Burst Group A: Sunset Ocean (0..3), #1 is sharpest
            in 0..3 -> {
                val shiftX = (sceneIndex - 1) * wf * 0.012f
                val shiftY = (sceneIndex % 2) * hf * 0.008f
                paint.shader = LinearGradient(
                    0f, 0f, 0f, hf,
                    intArrayOf(
                        Color.rgb(42, 18, 85),
                        Color.rgb(198, 56, 102),
                        Color.rgb(253, 160, 68),
                        Color.rgb(22, 34, 72)
                    ),
                    floatArrayOf(0f, 0.38f, 0.56f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, wf, hf, paint)
                paint.shader = null

                // Glowing sun on left-center
                paint.color = Color.rgb(255, 238, 170)
                canvas.drawCircle(wf * 0.34f + shiftX, hf * 0.46f + shiftY, wf * 0.13f, paint)

                // Sea horizon & dark cliff on right
                paint.color = Color.rgb(14, 22, 50)
                canvas.drawRect(0f, hf * 0.56f, wf, hf, paint)
                val cliff = Path().apply {
                    moveTo(wf * 0.58f + shiftX, hf * 0.56f)
                    lineTo(wf * 0.78f + shiftX, hf * 0.34f)
                    lineTo(wf, hf * 0.40f)
                    lineTo(wf, hf * 0.62f)
                    close()
                }
                paint.color = Color.rgb(18, 12, 32)
                canvas.drawPath(cliff, paint)

                // Crisp ocean shimmer lines (extra sharp on index 1!)
                val rippleCount = if (sceneIndex == 1) 26 else 12
                paint.strokeWidth = max(1.5f, wf * 0.005f)
                for (i in 0 until rippleCount) {
                    paint.color = if (i % 2 == 0) Color.rgb(255, 210, 125) else Color.rgb(255, 140, 90)
                    val ry = hf * (0.58f + i * 0.014f)
                    val halfSpan = wf * (0.16f - i * 0.004f).coerceAtLeast(0.03f)
                    val cx = wf * 0.34f + shiftX
                    canvas.drawLine(cx - halfSpan, ry, cx + halfSpan, ry, paint)
                }
            }

            // Screenshots: 4, 5, 17, 18, 21, 28, 29 (distinct UI layouts so non-burst screenshots never collide in dHash)
            4, 5, 17, 18, 21, 28, 29 -> {
                val isDarkUi = (sceneIndex == 5 || sceneIndex == 18 || sceneIndex == 29)
                canvas.drawColor(if (isDarkUi) Color.rgb(15, 20, 34) else Color.rgb(242, 245, 250))

                // Top status bar
                paint.color = if (isDarkUi) Color.rgb(8, 10, 18) else Color.rgb(30, 41, 59)
                canvas.drawRect(0f, 0f, wf, hf * 0.055f, paint)

                val accent = when (sceneIndex) {
                    4 -> Color.rgb(16, 185, 129)    // Pickup code green
                    5 -> Color.rgb(244, 63, 94)     // Dark-mode two-column coupon red
                    17 -> Color.rgb(59, 130, 246)   // Left/Right alternating chat bubbles
                    18 -> Color.rgb(129, 140, 248)  // Dark train itinerary split card
                    else -> Color.rgb(245, 158, 11) // WiFi QR card
                }
                paint.color = accent
                canvas.drawRect(0f, hf * 0.055f, wf, hf * 0.15f, paint)

                val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                if (sceneIndex == 5) {
                    // Two-column e-commerce coupon layout (high bright-left / dark-right contrast)
                    for (r in 0..3) {
                        val top = hf * (0.19f + r * 0.19f)
                        cardPaint.color = Color.rgb(254, 226, 226)
                        canvas.drawRoundRect(RectF(wf * 0.06f, top, wf * 0.48f, top + hf * 0.15f), 14f, 14f, cardPaint)
                        cardPaint.color = Color.rgb(30, 41, 59)
                        canvas.drawRoundRect(RectF(wf * 0.52f, top, wf * 0.94f, top + hf * 0.15f), 14f, 14f, cardPaint)
                    }
                } else {
                    for (row in 0..4) {
                        val top = hf * (0.19f + row * 0.145f)
                        val left = when {
                            sceneIndex == 17 && row % 2 == 0 -> wf * 0.06f
                            sceneIndex == 17 -> wf * 0.34f
                            sceneIndex == 18 && row % 2 == 1 -> wf * 0.28f
                            else -> wf * 0.08f
                        }
                        val right = when {
                            sceneIndex == 17 && row % 2 == 0 -> wf * 0.66f
                            sceneIndex == 18 && row % 2 == 0 -> wf * 0.72f
                            else -> wf * 0.92f
                        }
                        cardPaint.color = if (isDarkUi) Color.rgb(38, 50, 78) else Color.WHITE
                        canvas.drawRoundRect(RectF(left, top, right, top + hf * 0.105f), 16f, 16f, cardPaint)

                        cardPaint.color = if (row == 0) accent else Color.rgb(100, 116, 139)
                        canvas.drawRect(left + wf * 0.05f, top + hf * 0.028f, right - wf * 0.18f, top + hf * 0.048f, cardPaint)
                    }
                }

                if (sceneIndex == 4 || sceneIndex == 21) {
                    val qrSize = wf * 0.38f
                    val qx = if (sceneIndex == 4) wf * 0.12f else wf * 0.50f
                    val qy = if (sceneIndex == 4) hf * 0.46f else hf * 0.28f
                    cardPaint.color = Color.rgb(15, 23, 42)
                    val cell = qrSize / 7f
                    for (r in 0 until 7) {
                        for (c in 0 until 7) {
                            if ((r + c + sceneIndex) % 2 == 0 || r == 0 || r == 6 || c == 0 || c == 6) {
                                canvas.drawRect(qx + c * cell, qy + r * cell, qx + (c + 0.85f) * cell, qy + (r + 0.85f) * cell, cardPaint)
                            }
                        }
                    }
                }
            }

            // Blurry / Out-of-focus / Motion-shaken ruined shots: 6, 7, 15, 16, 20
            6, 7, 15, 16, 20 -> {
                // Distinct directional smooth gradients so dHashes differ (>20 bits) while 2nd-derivative Laplacian stays near 0!
                val gradSpec = when (sceneIndex) {
                    6 -> floatArrayOf(0f, 0f, wf, hf * 0.4f) to intArrayOf(Color.rgb(225, 150, 180), Color.rgb(85, 45, 95), Color.rgb(20, 18, 42))
                    7 -> floatArrayOf(wf, 0f, 0f, hf * 0.5f) to intArrayOf(Color.rgb(195, 165, 135), Color.rgb(65, 42, 35), Color.rgb(14, 12, 16))
                    15 -> floatArrayOf(0f, hf, wf, 0f) to intArrayOf(Color.rgb(235, 195, 115), Color.rgb(70, 90, 120), Color.rgb(18, 28, 48))
                    16 -> floatArrayOf(wf, hf, 0f, 0f) to intArrayOf(Color.rgb(230, 160, 120), Color.rgb(110, 68, 52), Color.rgb(36, 22, 20))
                    else -> floatArrayOf(0f, 0f, wf, hf) to intArrayOf(Color.rgb(48, 54, 66), Color.rgb(165, 175, 190), Color.rgb(52, 58, 70))
                }
                val (coords, palette) = gradSpec
                paint.shader = LinearGradient(
                    coords[0], coords[1], coords[2], coords[3],
                    palette,
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, wf, hf, paint)

                val spotX = when (sceneIndex) {
                    6 -> 0.22f
                    7 -> 0.78f
                    15 -> 0.26f
                    16 -> 0.74f
                    else -> 0.50f
                }
                val spotY = if (sceneIndex == 15 || sceneIndex == 7) 0.72f else 0.30f
                val radius = wf * 0.44f
                paint.shader = RadialGradient(
                    wf * spotX, hf * spotY, radius,
                    intArrayOf(
                        Color.argb(135, 255, 230, 185),
                        Color.argb(55, 255, 190, 140),
                        Color.argb(0, 0, 0, 0)
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(wf * spotX, hf * spotY, radius, paint)
                paint.shader = null
            }

            // Burst Group B: Ginger Cat Portrait (8..10), #8 is sharpest
            in 8..10 -> {
                val dx = (sceneIndex - 9) * wf * 0.011f
                paint.shader = LinearGradient(
                    0f, 0f, wf, hf,
                    intArrayOf(Color.rgb(68, 38, 28), Color.rgb(124, 72, 46), Color.rgb(38, 24, 22)),
                    null,
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, wf, hf, paint)
                paint.shader = null

                val cx = wf * 0.52f + dx
                val cy = hf * 0.54f
                val headR = wf * 0.27f

                // Cat ears
                paint.color = Color.rgb(234, 138, 56)
                val ears = Path().apply {
                    moveTo(cx - headR * 0.85f, cy - headR * 0.2f)
                    lineTo(cx - headR * 0.95f, cy - headR * 1.25f)
                    lineTo(cx - headR * 0.2f, cy - headR * 0.78f)
                    moveTo(cx + headR * 0.85f, cy - headR * 0.2f)
                    lineTo(cx + headR * 0.95f, cy - headR * 1.25f)
                    lineTo(cx + headR * 0.2f, cy - headR * 0.78f)
                    close()
                }
                canvas.drawPath(ears, paint)

                // Cat head & bright chest
                canvas.drawCircle(cx, cy, headR, paint)
                paint.color = Color.rgb(252, 236, 212)
                canvas.drawOval(RectF(cx - headR * 0.7f, cy + headR * 0.75f, cx + headR * 0.7f, hf), paint)

                // Crisp eyes & whiskers (extra crisp contrast on #8)
                paint.color = Color.rgb(24, 32, 20)
                canvas.drawCircle(cx - headR * 0.36f, cy - headR * 0.1f, headR * 0.13f, paint)
                canvas.drawCircle(cx + headR * 0.36f, cy - headR * 0.1f, headR * 0.13f, paint)
                paint.color = Color.WHITE
                canvas.drawCircle(cx - headR * 0.39f, cy - headR * 0.14f, headR * 0.045f, paint)
                canvas.drawCircle(cx + headR * 0.33f, cy - headR * 0.14f, headR * 0.045f, paint)

                paint.strokeWidth = if (sceneIndex == 8) max(2.2f, wf * 0.006f) else max(1.2f, wf * 0.003f)
                paint.color = if (sceneIndex == 8) Color.WHITE else Color.argb(170, 255, 240, 220)
                for (wIdx in -1..1) {
                    val wy = cy + headR * (0.18f + wIdx * 0.11f)
                    canvas.drawLine(cx - headR * 0.25f, wy, cx - headR * 1.18f, wy + wIdx * 8f, paint)
                    canvas.drawLine(cx + headR * 0.25f, wy, cx + headR * 1.18f, wy + wIdx * 8f, paint)
                }
            }

            // Burst Group C: Cyberpunk Neon Night Street (12..14), #13 is sharpest
            in 12..14 -> {
                val dx = (sceneIndex - 13) * wf * 0.010f
                canvas.drawColor(Color.rgb(11, 9, 26))

                // Left & right perspective buildings
                paint.color = Color.rgb(22, 18, 48)
                canvas.drawRect(0f, 0f, wf * 0.32f + dx, hf * 0.75f, paint)
                canvas.drawRect(wf * 0.68f + dx, 0f, wf, hf * 0.75f, paint)

                // Neon signboards
                val neonColors = intArrayOf(
                    Color.rgb(236, 72, 153),
                    Color.rgb(6, 182, 212),
                    Color.rgb(168, 85, 247),
                    Color.rgb(250, 204, 21)
                )
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = if (sceneIndex == 13) max(2.8f, wf * 0.008f) else max(1.6f, wf * 0.004f)
                val signCount = if (sceneIndex == 13) 10 else 6
                for (i in 0 until signCount) {
                    paint.color = neonColors[i % neonColors.size]
                    val isLeft = i % 2 == 0
                    val left = if (isLeft) wf * 0.06f + dx else wf * 0.72f + dx
                    val top = hf * (0.10f + (i / 2) * 0.12f)
                    canvas.drawRoundRect(RectF(left, top, left + wf * 0.21f, top + hf * 0.075f), 8f, 8f, paint)
                }
                paint.style = Paint.Style.FILL

                // Wet asphalt neon reflections
                for (r in 0..14) {
                    paint.color = neonColors[r % neonColors.size]
                    val ry = hf * (0.76f + r * 0.015f)
                    canvas.drawRect(wf * (0.18f + (r % 3) * 0.15f) + dx, ry, wf * 0.78f + dx, ry + 3f, paint)
                }
            }

            // Crisp Standalone Keepers: 11 (Snow Peak Galaxy), 19 (Latte Art), 22 (Autumn Ginkgo), 23 (Livehouse)
            else -> {
                when (sceneIndex) {
                    11 -> {
                        paint.shader = LinearGradient(
                            0f, 0f, 0f, hf,
                            intArrayOf(Color.rgb(6, 10, 30), Color.rgb(30, 27, 75), Color.rgb(15, 23, 42)),
                            null,
                            Shader.TileMode.CLAMP
                        )
                        canvas.drawRect(0f, 0f, wf, hf, paint)
                        paint.shader = null
                        // Crisp stars
                        paint.color = Color.WHITE
                        for (s in 1..60) {
                            val sx = ((s * 73) % 97) / 97f * wf
                            val sy = ((s * 41) % 53) / 53f * (hf * 0.55f)
                            canvas.drawCircle(sx, sy, if (s % 5 == 0) 3.2f else 1.8f, paint)
                        }
                        // Snow mountain peaks
                        val mtn = Path().apply {
                            moveTo(0f, hf)
                            lineTo(0f, hf * 0.68f)
                            lineTo(wf * 0.28f, hf * 0.42f)
                            lineTo(wf * 0.52f, hf * 0.60f)
                            lineTo(wf * 0.78f, hf * 0.33f)
                            lineTo(wf, hf * 0.58f)
                            lineTo(wf, hf)
                            close()
                        }
                        paint.color = Color.rgb(226, 232, 240)
                        canvas.drawPath(mtn, paint)
                    }

                    19 -> {
                        canvas.drawColor(Color.rgb(46, 30, 22))
                        paint.color = Color.rgb(241, 245, 249)
                        canvas.drawCircle(wf * 0.5f, hf * 0.5f, wf * 0.40f, paint)
                        paint.color = Color.rgb(154, 92, 50)
                        canvas.drawCircle(wf * 0.5f, hf * 0.5f, wf * 0.34f, paint)
                        // Crisp rosetta latte leaf rings
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = max(3f, wf * 0.01f)
                        paint.color = Color.rgb(255, 248, 235)
                        for (k in 1..6) {
                            val r = wf * (0.05f * k)
                            canvas.drawArc(
                                RectF(wf * 0.5f - r, hf * (0.56f - k * 0.03f) - r, wf * 0.5f + r, hf * (0.56f - k * 0.03f) + r),
                                200f, 140f, false, paint
                            )
                        }
                    }

                    22 -> {
                        paint.shader = LinearGradient(
                            0f, 0f, wf, hf,
                            intArrayOf(Color.rgb(56, 189, 248), Color.rgb(250, 204, 21), Color.rgb(217, 119, 6)),
                            null,
                            Shader.TileMode.CLAMP
                        )
                        canvas.drawRect(0f, 0f, wf, hf, paint)
                        paint.shader = null
                        for (leaf in 0..38) {
                            paint.color = if (leaf % 2 == 0) Color.rgb(254, 240, 138) else Color.rgb(234, 88, 12)
                            val lx = ((leaf * 67) % 100) / 100f * wf
                            val ly = ((leaf * 53) % 100) / 100f * hf
                            canvas.drawCircle(lx, ly, wf * 0.042f, paint)
                        }
                    }

                    24 -> {
                        // 4K Sunset Timelapse Video Frame
                        paint.shader = LinearGradient(
                            0f, 0f, 0f, hf,
                            intArrayOf(Color.rgb(20, 24, 62), Color.rgb(186, 62, 118), Color.rgb(251, 146, 60)),
                            floatArrayOf(0f, 0.48f, 1f),
                            Shader.TileMode.CLAMP
                        )
                        canvas.drawRect(0f, 0f, wf, hf, paint)
                        paint.shader = null
                        paint.color = Color.rgb(255, 224, 130)
                        canvas.drawCircle(wf * 0.5f, hf * 0.46f, wf * 0.16f, paint)
                        paint.color = Color.argb(110, 10, 12, 26)
                        canvas.drawRect(0f, hf * 0.84f, wf, hf, paint)
                        paint.color = Color.rgb(244, 63, 94)
                        canvas.drawRect(wf * 0.08f, hf * 0.90f, wf * 0.62f, hf * 0.92f, paint)
                        paint.color = Color.argb(180, 255, 255, 255)
                        canvas.drawCircle(wf * 0.62f, hf * 0.91f, wf * 0.025f, paint)
                    }

                    25 -> {
                        // ScreenRecord Gaming Video Frame
                        paint.shader = LinearGradient(
                            0f, 0f, wf, hf,
                            intArrayOf(Color.rgb(15, 23, 42), Color.rgb(59, 7, 100), Color.rgb(12, 74, 110)),
                            null,
                            Shader.TileMode.CLAMP
                        )
                        canvas.drawRect(0f, 0f, wf, hf, paint)
                        paint.shader = null
                        paint.color = Color.rgb(56, 189, 248)
                        canvas.drawRoundRect(wf * 0.1f, hf * 0.28f, wf * 0.9f, hf * 0.68f, 20f, 20f, paint)
                        paint.color = Color.rgb(15, 23, 42)
                        canvas.drawRoundRect(wf * 0.13f, hf * 0.31f, wf * 0.87f, hf * 0.65f, 14f, 14f, paint)
                        paint.color = Color.rgb(244, 114, 182)
                        canvas.drawCircle(wf * 0.32f, hf * 0.48f, wf * 0.09f, paint)
                        paint.color = Color.rgb(250, 204, 21)
                        canvas.drawCircle(wf * 0.68f, hf * 0.48f, wf * 0.07f, paint)
                    }

                    26 -> {
                        // Pocket Dark Recording Video Frame
                        paint.shader = RadialGradient(
                            wf * 0.42f, hf * 0.56f, wf * 0.58f,
                            intArrayOf(Color.rgb(42, 34, 48), Color.rgb(12, 10, 18), Color.rgb(4, 3, 8)),
                            null,
                            Shader.TileMode.CLAMP
                        )
                        canvas.drawRect(0f, 0f, wf, hf, paint)
                        paint.shader = null
                        paint.color = Color.argb(60, 255, 255, 255)
                        canvas.drawCircle(wf * 0.48f, hf * 0.44f, wf * 0.2f, paint)
                    }

                    27 -> {
                        // Cat Play Video Frame
                        paint.shader = LinearGradient(
                            0f, 0f, 0f, hf,
                            intArrayOf(Color.rgb(254, 215, 170), Color.rgb(217, 119, 6), Color.rgb(120, 53, 15)),
                            null,
                            Shader.TileMode.CLAMP
                        )
                        canvas.drawRect(0f, 0f, wf, hf, paint)
                        paint.shader = null
                        paint.color = Color.rgb(249, 115, 22)
                        canvas.drawCircle(wf * 0.5f, hf * 0.48f, wf * 0.22f, paint)
                        paint.color = Color.rgb(255, 247, 237)
                        canvas.drawCircle(wf * 0.42f, hf * 0.44f, wf * 0.04f, paint)
                        canvas.drawCircle(wf * 0.58f, hf * 0.44f, wf * 0.04f, paint)
                    }

                    else -> {
                        canvas.drawColor(Color.rgb(12, 8, 24))
                        paint.strokeWidth = max(3f, wf * 0.008f)
                        for (beam in 0..9) {
                            val angle = (beam / 9.0) * Math.PI
                            paint.color = if (beam % 2 == 0) Color.rgb(192, 132, 252) else Color.rgb(45, 212, 191)
                            canvas.drawLine(
                                wf * 0.5f,
                                hf * 0.08f,
                                (wf * 0.5f + cos(angle) * wf * 0.7f).toFloat(),
                                (hf * 0.08f + sin(angle) * hf * 0.9f).toFloat(),
                                paint
                            )
                        }
                    }
                }
            }
        }

        return bmp
    }
}
