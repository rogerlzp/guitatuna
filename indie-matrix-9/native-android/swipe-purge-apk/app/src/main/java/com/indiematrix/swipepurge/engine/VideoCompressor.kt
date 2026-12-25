package com.indiematrix.swipepurge.engine

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodecList
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.VideoCompressPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import kotlin.coroutines.resume

data class VideoCompressResult(
    val success: Boolean,
    val outputUri: Uri?,
    val originalBytes: Long,
    val compressedBytes: Long,
    val savedBytes: Long,
    val message: String
)

data class VideoTranscodePlan(
    val allowTranscode: Boolean,
    val preferredMimeType: String,
    val fallbackMimeType: String?,
    val rejectReason: String = ""
)

private data class VideoMetadataProbe(
    val width: Int,
    val height: Int,
    val mimeType: String?,
    val colorTransfer: Int
)

/**
 * 纯离线 Media3 Transformer 视频瘦身压缩引擎（不删除原片！）：
 * 1. 严格串行互斥锁 + 独立 HandlerThread Looper 避免主线程卡顿与多任务争用硬编码器
 * 2. 先输出至 cacheDir 临时文件，验证压缩后体积 ≤ 原体积 92% 才写入 MediaStore
 * 3. MediaStore 写入采用 IS_PENDING=1 -> 复制字节 -> IS_PENDING=0，并保留原片 DATE_TAKEN 与 RELATIVE_PATH
 * 4. 任何失败/取消均自动清理临时文件与 pending 行，绝不触碰原视频
 */
@UnstableApi
object VideoCompressor {

    private val transcodeMutex = Mutex()

    fun shouldKeepCompressedOutput(originalBytes: Long, compressedBytes: Long): Boolean {
        return originalBytes > 0L &&
            compressedBytes > 0L &&
            compressedBytes <= (originalBytes.toDouble() * 0.92).toLong()
    }

    /**
     * Normalizes encoded video dimensions using rotation metadata (90°/270° swaps width & height)
     * so portrait clips recorded by mobile cameras are never squashed to the wrong target short side.
     */
    fun resolveDisplayDimensions(
        encodedWidth: Int,
        encodedHeight: Int,
        rotationDegrees: Int
    ): Pair<Int, Int> {
        val normRot = ((rotationDegrees % 360) + 360) % 360
        return if (normRot == 90 || normRot == 270) {
            encodedHeight to encodedWidth
        } else {
            encodedWidth to encodedHeight
        }
    }

    fun planVideoTranscode(
        sourceMime: String?,
        colorTransfer: Int,
        hasHevcHardwareEncoder: Boolean
    ): VideoTranscodePlan {
        // MediaFormat.COLOR_TRANSFER_ST2084 = 6 (PQ), COLOR_TRANSFER_HLG = 7
        val isHdr = colorTransfer == 6 || colorTransfer == 7
        return when {
            isHdr && !hasHevcHardwareEncoder -> VideoTranscodePlan(
                allowTranscode = false,
                preferredMimeType = MimeTypes.VIDEO_H265,
                fallbackMimeType = null,
                rejectReason = "该视频为 10-bit HDR 画质，当前设备不支持 HEVC 硬编码，为避免转码后色彩发灰已保留原片"
            )
            isHdr && hasHevcHardwareEncoder -> VideoTranscodePlan(
                allowTranscode = true,
                preferredMimeType = MimeTypes.VIDEO_H265,
                fallbackMimeType = null
            )
            !isHdr && sourceMime.equals("video/hevc", ignoreCase = true) && hasHevcHardwareEncoder -> VideoTranscodePlan(
                allowTranscode = true,
                preferredMimeType = MimeTypes.VIDEO_H265,
                fallbackMimeType = MimeTypes.VIDEO_H264
            )
            else -> VideoTranscodePlan(
                allowTranscode = true,
                preferredMimeType = MimeTypes.VIDEO_H264,
                fallbackMimeType = null
            )
        }
    }

    private fun hasHardwareHevcEncoder(): Boolean {
        return runCatching {
            val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            codecList.codecInfos.any { info ->
                info.isEncoder &&
                    info.supportedTypes.any { it.equals(MimeTypes.VIDEO_H265, ignoreCase = true) } &&
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        info.isHardwareAccelerated
                    } else {
                        !info.name.startsWith("OMX.google.", ignoreCase = true) &&
                            !info.name.startsWith("c2.android.", ignoreCase = true)
                    })
            }
        }.getOrDefault(false)
    }

    private fun probeVideoMetadata(
        context: Context,
        uri: Uri,
        fallbackW: Int,
        fallbackH: Int
    ): VideoMetadataProbe {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull()?.takeIf { it > 0 } ?: fallbackW
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull()?.takeIf { it > 0 } ?: fallbackH
            val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            val (dispW, dispH) = resolveDisplayDimensions(w, h, rot)
            val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
            val transfer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COLOR_TRANSFER)
                    ?.toIntOrNull() ?: 0
            } else {
                0
            }
            VideoMetadataProbe(dispW, dispH, mime, transfer)
        } catch (_: Throwable) {
            VideoMetadataProbe(fallbackW, fallbackH, null, 0)
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Media3 1.4.1 兼容：根据旋转归一化后的视频宽高与目标短边计算 Presentation.createForHeight 的偶数高度（避免放大）。
     */
    fun computeTargetHeightForShortSide(width: Int, height: Int, shortSidePx: Int): Int {
        if (width <= 0 || height <= 0 || shortSidePx <= 0) return shortSidePx.coerceAtLeast(2)
        val rawHeight = if (width >= height) {
            minOf(height, shortSidePx)
        } else {
            if (width <= shortSidePx) height
            else (height.toDouble() * shortSidePx.toDouble() / width.toDouble()).toInt()
        }
        return (rawHeight - (rawHeight % 2)).coerceAtLeast(2)
    }

    suspend fun compressVideoSafely(
        context: Context,
        item: PhotoItem,
        preset: VideoCompressPreset,
        onProgress: (Float) -> Unit
    ): VideoCompressResult = transcodeMutex.withLock {
        if (item.isSandbox || item.contentUri == null) {
            return@withLock runSandboxSimulation(item, preset, onProgress)
        }

        val appCtx = context.applicationContext
        val tempFile = File(appCtx.cacheDir, "sp_compress_${System.currentTimeMillis()}.mp4")
        val thread = HandlerThread("SwipePurgeTranscoder").apply { start() }
        val handler = Handler(thread.looper)

        try {
            val probe = withContext(Dispatchers.IO) {
                probeVideoMetadata(appCtx, item.contentUri, item.width, item.height)
            }
            val plan = planVideoTranscode(
                sourceMime = probe.mimeType,
                colorTransfer = probe.colorTransfer,
                hasHevcHardwareEncoder = hasHardwareHevcEncoder()
            )
            if (!plan.allowTranscode) {
                return@withLock VideoCompressResult(
                    success = false,
                    outputUri = null,
                    originalBytes = item.sizeBytes,
                    compressedBytes = 0L,
                    savedBytes = 0L,
                    message = plan.rejectReason
                )
            }

            val targetHeight = computeTargetHeightForShortSide(probe.width, probe.height, preset.shortSidePx)
            var transcodeError = runMedia3Transcode(
                context = appCtx,
                sourceUri = item.contentUri,
                outputFile = tempFile,
                targetHeightPx = targetHeight,
                videoMimeType = plan.preferredMimeType,
                handler = handler,
                onProgress = onProgress
            )
            if (transcodeError != null && plan.fallbackMimeType != null) {
                runCatching { if (tempFile.exists()) tempFile.delete() }
                transcodeError = runMedia3Transcode(
                    context = appCtx,
                    sourceUri = item.contentUri,
                    outputFile = tempFile,
                    targetHeightPx = targetHeight,
                    videoMimeType = plan.fallbackMimeType,
                    handler = handler,
                    onProgress = onProgress
                )
            }
            if (transcodeError != null) {
                return@withLock VideoCompressResult(
                    success = false,
                    outputUri = null,
                    originalBytes = item.sizeBytes,
                    compressedBytes = 0L,
                    savedBytes = 0L,
                    message = "离线压缩失败：$transcodeError（原视频完好未动）"
                )
            }

            val newSize = if (tempFile.exists()) tempFile.length() else 0L
            if (!shouldKeepCompressedOutput(item.sizeBytes, newSize)) {
                return@withLock VideoCompressResult(
                    success = false,
                    outputUri = null,
                    originalBytes = item.sizeBytes,
                    compressedBytes = newSize,
                    savedBytes = 0L,
                    message = "该视频已高度压缩，继续转码收益很小，已为您保留原片"
                )
            }

            val savedUri = withContext(Dispatchers.IO) {
                saveCompressedVideoToMediaStore(appCtx, item, preset, tempFile)
            } ?: return@withLock VideoCompressResult(
                success = false,
                outputUri = null,
                originalBytes = item.sizeBytes,
                compressedBytes = newSize,
                savedBytes = 0L,
                message = "保存瘦身视频到相册失败（原视频完好未动）"
            )

            onProgress(1f)
            val savedBytes = (item.sizeBytes - newSize).coerceAtLeast(0L)
            VideoCompressResult(
                success = true,
                outputUri = savedUri,
                originalBytes = item.sizeBytes,
                compressedBytes = newSize,
                savedBytes = savedBytes,
                message = "瘦身副本已保存至相册，原视频仍完好保留"
            )
        } finally {
            runCatching { if (tempFile.exists()) tempFile.delete() }
            runCatching { thread.quitSafely() }
        }
    }

    private suspend fun runSandboxSimulation(
        item: PhotoItem,
        preset: VideoCompressPreset,
        onProgress: (Float) -> Unit
    ): VideoCompressResult {
        for (step in 1..12) {
            delay(100)
            onProgress(step / 12f)
        }
        val ratio = if (preset == VideoCompressPreset.COMPACT_720P) 0.22 else 0.30
        val newBytes = (item.sizeBytes * ratio).toLong().coerceAtLeast(1024L * 1024L)
        return VideoCompressResult(
            success = true,
            outputUri = null,
            originalBytes = item.sizeBytes,
            compressedBytes = newBytes,
            savedBytes = (item.sizeBytes - newBytes).coerceAtLeast(0L),
            message = "沙盒演练：已模拟生成 ${preset.shortSidePx}p 瘦身副本（原视频完好保留）"
        )
    }

    private suspend fun runMedia3Transcode(
        context: Context,
        sourceUri: Uri,
        outputFile: File,
        targetHeightPx: Int,
        videoMimeType: String,
        handler: Handler,
        onProgress: (Float) -> Unit
    ): String? = suspendCancellableCoroutine { cont ->
        var transformerRef: Transformer? = null
        val progressHolder = ProgressHolder()
        val pollRunnable = object : Runnable {
            override fun run() {
                val t = transformerRef ?: return
                if (!cont.isActive) return
                val state = t.getProgress(progressHolder)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onProgress((progressHolder.progress / 100f).coerceIn(0f, 0.98f))
                }
                handler.postDelayed(this, 250L)
            }
        }

        cont.invokeOnCancellation {
            handler.post {
                handler.removeCallbacks(pollRunnable)
                runCatching { transformerRef?.cancel() }
            }
        }

        handler.post {
            runCatching {
                val transformer = Transformer.Builder(context)
                    .setLooper(handler.looper)
                    .setVideoMimeType(videoMimeType)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            handler.removeCallbacks(pollRunnable)
                            if (cont.isActive) cont.resume(null)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            handler.removeCallbacks(pollRunnable)
                            if (cont.isActive) cont.resume(exportException.localizedMessage ?: exportException.errorCodeName)
                        }
                    })
                    .build()

                transformerRef = transformer
                val effects = Effects(
                    emptyList(),
                    listOf(Presentation.createForHeight(targetHeightPx))
                )
                val edited = EditedMediaItem.Builder(MediaItem.fromUri(sourceUri))
                    .setEffects(effects)
                    .build()

                transformer.start(edited, outputFile.absolutePath)
                handler.postDelayed(pollRunnable, 250L)
            }.onFailure { exc ->
                handler.removeCallbacks(pollRunnable)
                if (cont.isActive) cont.resume(exc.localizedMessage ?: "无法启动视频编码器")
            }
        }
    }

    private fun saveCompressedVideoToMediaStore(
        context: Context,
        source: PhotoItem,
        preset: VideoCompressPreset,
        tempFile: File
    ): Uri? {
        val resolver = context.contentResolver
        val baseName = source.displayName.substringBeforeLast('.', source.displayName)
        val outName = "${baseName}_${preset.shortSidePx}p.mp4"
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, outName)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (source.dateTimestampMs > 0L) {
                put(MediaStore.MediaColumns.DATE_TAKEN, source.dateTimestampMs)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val rel = source.relativePath.takeIf { it.isNotBlank() && it.contains("/") } ?: "Movies/SwipePurge/"
                put(MediaStore.MediaColumns.RELATIVE_PATH, if (rel.endsWith("/")) rel else "$rel/")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

        var insertedUri: Uri? = null
        return try {
            insertedUri = resolver.insert(collection, values) ?: return null
            resolver.openOutputStream(insertedUri)?.use { out ->
                FileInputStream(tempFile).use { input ->
                    input.copyTo(out, 64 * 1024)
                }
            } ?: throw IllegalStateException("无法打开目标写入流")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val doneValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(insertedUri, doneValues, null, null)
            }
            insertedUri
        } catch (_: Throwable) {
            insertedUri?.let { uri -> runCatching { resolver.delete(uri, null, null) } }
            null
        }
    }
}
