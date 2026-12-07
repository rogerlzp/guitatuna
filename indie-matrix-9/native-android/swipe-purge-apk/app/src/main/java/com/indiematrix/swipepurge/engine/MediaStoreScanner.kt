package com.indiematrix.swipepurge.engine

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import com.indiematrix.swipepurge.model.DeviceStorageInfo
import com.indiematrix.swipepurge.model.MonthBucket
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PhotoStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

object MediaStoreScanner {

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

    /**
     * 真机 MediaStore 系统级相册扫描引擎：
     * 查询 EXTERNAL_CONTENT_URI，读取真实 ContentUri、文件名、拍摄年月、字节体积、分辨率与 Screenshots 路径标记，
     * 并支持按月份分组返回。
     */
    suspend fun scanSystemGallery(
        context: Context,
        maxScanCount: Int = 360
    ): List<PhotoItem> = withContext(Dispatchers.IO) {
        val result = ArrayList<PhotoItem>()
        val resolver = context.contentResolver
        val collection: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val projectionList = mutableListOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projectionList.add(MediaStore.Images.Media.RELATIVE_PATH)
        } else {
            @Suppress("DEPRECATION")
            projectionList.add(MediaStore.Images.Media.DATA)
        }

        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"
        val ymFmt = SimpleDateFormat("yyyy-MM", Locale.US)
        val monthLabelFmt = SimpleDateFormat("yyyy年MM月", Locale.CHINA)
        val fullDateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

        try {
            resolver.query(
                collection,
                projectionList.toTypedArray(),
                null,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
                val dateTakenCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
                val dateAddedCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_ADDED)
                val sizeCol = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
                val widthCol = cursor.getColumnIndex(MediaStore.Images.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Images.Media.HEIGHT)
                val bucketCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                val pathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
                } else {
                    @Suppress("DEPRECATION")
                    cursor.getColumnIndex(MediaStore.Images.Media.DATA)
                }

                while (cursor.moveToNext() && result.size < maxScanCount) {
                    val mediaId = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        mediaId
                    )
                    val rawName = if (nameCol >= 0) cursor.getString(nameCol) else null
                    val displayName = rawName?.takeIf { it.isNotBlank() } ?: "IMG_$mediaId.jpg"

                    val takenMs = if (dateTakenCol >= 0) cursor.getLong(dateTakenCol) else 0L
                    val addedSec = if (dateAddedCol >= 0) cursor.getLong(dateAddedCol) else 0L
                    val timestampMs = when {
                        takenMs > 946684800000L -> takenMs
                        addedSec > 946684800L -> addedSec * 1000L
                        else -> System.currentTimeMillis()
                    }

                    val sizeBytes = (if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L)
                        .let { if (it > 0L) it else 1_850_000L }
                    val width = (if (widthCol >= 0) cursor.getInt(widthCol) else 0)
                        .let { if (it > 0) it else 1080 }
                    val height = (if (heightCol >= 0) cursor.getInt(heightCol) else 0)
                        .let { if (it > 0) it else 1920 }

                    val bucketName = (if (bucketCol >= 0) cursor.getString(bucketCol) else null).orEmpty()
                    val relPath = (if (pathCol >= 0) cursor.getString(pathCol) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: bucketName.ifBlank { "DCIM/Camera/" }

                    val dateObj = Date(timestampMs)
                    val yearMonth = ymFmt.format(dateObj)
                    val monthLabel = monthLabelFmt.format(dateObj)
                    val dateFormatted = fullDateFmt.format(dateObj)

                    val combinedLower = "$relPath/$bucketName/$displayName".lowercase(Locale.ROOT)
                    val isScreenshot = combinedLower.contains("screenshot") ||
                        combinedLower.contains("screen_shot") ||
                        combinedLower.contains("截屏") ||
                        combinedLower.contains("截图")

                    result.add(
                        PhotoItem(
                            id = "media_$mediaId",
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
                            isSandbox = false
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
            return@withContext emptyList()
        } catch (_: Throwable) {
            return@withContext result
        }

        result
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
        val bucketSide = if (targetMaxSide <= 256) 256 else 800
        val cacheKey = "${photo.id}_$bucketSide"
        bitmapCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }

        val loaded: Bitmap? = if (photo.isSandbox) {
            val w = if (bucketSide <= 256) 180 else 540
            val h = if (bucketSide <= 256) 240 else 720
            renderSandboxBitmap(photo.sandboxSceneIndex, w, h)
        } else {
            val uri = photo.contentUri ?: return@withContext null
            decodeMediaUriBitmap(context, uri, bucketSide)
        }

        if (loaded != null && !loaded.isRecycled) {
            bitmapCache.put(cacheKey, loaded)
        }
        loaded
    }

    private fun decodeMediaUriBitmap(context: Context, uri: Uri, maxSide: Int): Bitmap? {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                return resolver.loadThumbnail(uri, Size(maxSide, maxSide), null)
            } catch (_: Throwable) {
                // Fallback to stream BitmapFactory below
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
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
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
            val screenshot: Boolean
        )

        val baseTs = 1765020000000L
        val specs = listOf(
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

            // Burst Group B (8..10): Ginger Cat 3-shot burst (2026-12)
            Spec(8, "IMG_20261201_橘猫打哈欠抓拍_01.JPG", "2026-12", "2026年12月", "2026-12-01 08:20", baseTs - 350_000_000L, 4.5f, 3024, 4032, "DCIM/Camera/", false),
            Spec(9, "IMG_20261201_橘猫打哈欠抓拍_02.JPG", "2026-12", "2026年12月", "2026-12-01 08:20", baseTs - 351_000_000L, 4.1f, 3024, 4032, "DCIM/Camera/", false),
            Spec(10, "IMG_20261201_橘猫打哈欠抓拍_03.JPG", "2026-12", "2026年12月", "2026-12-01 08:20", baseTs - 352_000_000L, 4.0f, 3024, 4032, "DCIM/Camera/", false),

            // Crisp Scenic in 2026-12 (11)
            Spec(11, "RAW_20261201_川西雪山银河延时.JPG", "2026-12", "2026年12月", "2026-12-01 01:05", baseTs - 390_000_000L, 8.6f, 4032, 3024, "DCIM/Camera/", false),

            // Burst Group C (12..14): Cyberpunk Neon Night Street 3-shot burst (2026-11)
            Spec(12, "IMG_20261124_赛博霓虹街拍_01.JPG", "2026-11", "2026年11月", "2026-11-24 20:44", baseTs - 1_100_000_000L, 6.4f, 3024, 4032, "DCIM/Camera/", false),
            Spec(13, "IMG_20261124_赛博霓虹街拍_02_最佳.JPG", "2026-11", "2026年11月", "2026-11-24 20:44", baseTs - 1_100_010_000L, 6.9f, 3024, 4032, "DCIM/Camera/", false),
            Spec(14, "IMG_20261124_赛博霓虹街拍_03.JPG", "2026-11", "2026年11月", "2026-11-24 20:44", baseTs - 1_100_020_000L, 6.2f, 3024, 4032, "DCIM/Camera/", false),

            // Blurry & Screenshots in 2026-11 (15..19)
            Spec(15, "IMG_20261120_车窗失焦路灯重影.JPG", "2026-11", "2026年11月", "2026-11-20 22:18", baseTs - 1_400_000_000L, 4.8f, 4032, 3024, "DCIM/Camera/", false),
            Spec(16, "IMG_20261118_聚餐抓拍手抖糊片.JPG", "2026-11", "2026年11月", "2026-11-18 19:50", baseTs - 1_600_000_000L, 5.2f, 4032, 3024, "DCIM/Camera/", false),
            Spec(17, "Screenshot_20261116_工作群长聊天截屏.png", "2026-11", "2026年11月", "2026-11-16 15:22", baseTs - 1_750_000_000L, 2.7f, 1080, 2400, "Pictures/Screenshots/", true),
            Spec(18, "Screenshot_20261112_高铁候补车次详情.png", "2026-11", "2026年11月", "2026-11-12 10:08", baseTs - 2_050_000_000L, 1.9f, 1080, 2400, "Pictures/Screenshots/", true),
            Spec(19, "IMG_20261108_手冲拿铁拉花特写.JPG", "2026-11", "2026年11月", "2026-11-08 14:30", baseTs - 2_400_000_000L, 4.3f, 3024, 4032, "DCIM/Camera/", false),

            // 2026-10 Archive (20..23)
            Spec(20, "IMG_20261026_电梯对焦失败模糊.JPG", "2026-10", "2026年10月", "2026-10-26 18:05", baseTs - 3_500_000_000L, 3.9f, 3024, 4032, "DCIM/Camera/", false),
            Spec(21, "Screenshot_20261021_酒店临时WiFi密码.png", "2026-10", "2026年10月", "2026-10-21 21:14", baseTs - 3_900_000_000L, 1.3f, 1080, 2400, "Pictures/Screenshots/", true),
            Spec(22, "IMG_20261015_深秋银杏大道阳光.JPG", "2026-10", "2026年10月", "2026-10-15 16:12", baseTs - 4_400_000_000L, 6.5f, 4032, 3024, "DCIM/Camera/", false),
            Spec(23, "IMG_20261006_Livehouse摇滚现场.JPG", "2026-10", "2026年10月", "2026-10-06 21:40", baseTs - 5_100_000_000L, 6.0f, 4032, 3024, "DCIM/Camera/", false)
        )

        return specs.map { s ->
            PhotoItem(
                id = String.format(Locale.US, "sandbox_%02d", s.index + 1),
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
                sandboxSceneIndex = s.index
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

            // Screenshots: 4, 5, 17, 18, 21 (distinct UI layouts so non-burst screenshots never collide in dHash)
            4, 5, 17, 18, 21 -> {
                val isDarkUi = (sceneIndex == 5 || sceneIndex == 18)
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
