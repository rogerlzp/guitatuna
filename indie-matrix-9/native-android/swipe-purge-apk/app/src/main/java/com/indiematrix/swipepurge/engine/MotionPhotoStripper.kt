package com.indiematrix.swipepurge.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.indiematrix.swipepurge.model.PhotoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/**
 * Fail-closed Whitelist JPEG Motion Photo Still Extractor (v4.0 Experimental).
 *
 * Strict invariants (from /local-mumo 3-lab review):
 * - JPEG ONLY (`FF D8`). HEIC/HEIF/proprietary vendor containers are rejected immediately.
 * - Structured JPEG segment walk (NEVER global `FF D9` search!).
 * - Whitelist ONLY: Google MotionPhoto v1 (`Item:Semantic="MotionPhoto"` + `Item:Length`)
 *   and Google MicroVideo v1 (`MicroVideo="1"` + `MicroVideoOffset`).
 * - Verifies exact `FF D9` EOI immediately before `videoStart` AND valid ISO BMFF `ftyp` box magic.
 * - Zero JPEG re-encoding: preserves SOI, APP0, EXIF APP1, ICC APP2, MakerNotes, DQT/DHT/SOS verbatim.
 * - Scrubs MotionPhoto/MicroVideo XMP markers and re-verifies post-strip output returns `Unsupported`.
 * - Two-phase MediaStore `IS_PENDING` copy with `StatFs` guard & `BitmapFactory` decode check.
 * - API < 30 strictly export-only (original untouched — never promises 30-day trash!).
 */
object MotionPhotoStripper {
    const val MIN_SAVINGS_BYTES = 100 * 1024
    const val FREE_SPACE_SAFETY_BUFFER_BYTES = 50L * 1024L * 1024L
    const val FORMAT_GOOGLE_MOTION_PHOTO_V1 = "GOOGLE_MOTION_PHOTO_V1"
    const val FORMAT_GOOGLE_MICRO_VIDEO_V1 = "GOOGLE_MICRO_VIDEO_V1"

    private val XMP_PREFIX = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(StandardCharsets.ISO_8859_1)

    sealed class MotionPhotoInspection {
        data class Supported(
            val format: String,
            val videoStartOffset: Int,
            val videoLengthBytes: Int,
            val estimatedSavingsBytes: Long,
            val xmpSegmentStart: Int,
            val xmpSegmentEnd: Int,
            val xmpXml: String
        ) : MotionPhotoInspection()

        data class Unsupported(val reason: String) : MotionPhotoInspection()
    }

    sealed class MotionPhotoExportResult {
        data class Success(
            val outputUri: Uri,
            val outputDisplayName: String,
            val format: String,
            val originalBytes: Long,
            val outputBytes: Long,
            val savedBytes: Long,
            val canOfferSystemTrashForOriginal: Boolean
        ) : MotionPhotoExportResult()

        data class Failed(val reason: String) : MotionPhotoExportResult()
    }

    private val MOTION_PHOTO_ITEM_LENGTH_REGEX = Regex(
        """<[^>]*Item\b[^>]*Semantic\s*=\s*["']MotionPhoto["'][^>]*Length\s*=\s*["'](\d+)["'][^>]*/?>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val MOTION_PHOTO_ITEM_LENGTH_REV_REGEX = Regex(
        """<[^>]*Item\b[^>]*Length\s*=\s*["'](\d+)["'][^>]*Semantic\s*=\s*["']MotionPhoto["'][^>]*/?>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val MOTION_PHOTO_FLAG_REGEX = Regex(
        """(?:GCamera:)?MotionPhoto\s*=\s*["']1["']""",
        RegexOption.IGNORE_CASE
    )
    private val MICRO_VIDEO_FLAG_REGEX = Regex(
        """(?:GCamera:)?MicroVideo\s*=\s*["']1["']""",
        RegexOption.IGNORE_CASE
    )
    private val MICRO_VIDEO_OFFSET_REGEX = Regex(
        """(?:GCamera:)?MicroVideoOffset\s*=\s*["'](\d+)["']""",
        RegexOption.IGNORE_CASE
    )

    fun inspectBytes(data: ByteArray): MotionPhotoInspection {
        // Gate 1: Strict JPEG SOI
        if (data.size < 64) return MotionPhotoInspection.Unsupported("FILE_TOO_SMALL")
        if (u8(data, 0) != 0xFF || u8(data, 1) != 0xD8) {
            return MotionPhotoInspection.Unsupported("NOT_JPEG")
        }

        // Gate 2: Structured JPEG segment walk stopping at SOS (FF DA)
        var pos = 2
        var xmpStart = -1
        var xmpEnd = -1
        var xmpXml = ""

        while (pos + 4 <= data.size) {
            if (u8(data, pos) != 0xFF) break
            // Skip fill bytes 0xFF
            while (pos + 1 < data.size && u8(data, pos + 1) == 0xFF) {
                pos++
            }
            if (pos + 2 > data.size) break
            val marker = u8(data, pos + 1)
            if (marker == 0xDA || marker == 0xD9) {
                // Reached Start Of Scan or EOI — stop structured metadata walk
                break
            }
            if (marker == 0x01 || marker in 0xD0..0xD7) {
                pos += 2
                continue
            }
            if (pos + 4 > data.size) break
            val segLen = u16be(data, pos + 2)
            if (segLen < 2 || pos + 2 + segLen > data.size) {
                return MotionPhotoInspection.Unsupported("CORRUPT_JPEG_SEGMENT")
            }
            val payloadStart = pos + 4
            val segEnd = pos + 2 + segLen

            if (marker == 0xE1 && startsWith(data, payloadStart, segEnd, XMP_PREFIX)) {
                val xmlStart = payloadStart + XMP_PREFIX.size
                xmpStart = pos
                xmpEnd = segEnd
                xmpXml = String(data, xmlStart, segEnd - xmlStart, StandardCharsets.UTF_8)
                break
            }
            pos = segEnd
        }

        if (xmpStart < 0 || xmpXml.isEmpty()) {
            return MotionPhotoInspection.Unsupported("NO_XMP_APP1")
        }

        // Gate 3: Whitelist XMP parsing
        val (format, videoLength) = parseWhitelistOffset(xmpXml)
            ?: return MotionPhotoInspection.Unsupported("NOT_IN_WHITELIST")

        if (videoLength < MIN_SAVINGS_BYTES) {
            return MotionPhotoInspection.Unsupported("SAVINGS_BELOW_THRESHOLD")
        }
        if (videoLength >= data.size) {
            return MotionPhotoInspection.Unsupported("OFFSET_OUT_OF_BOUNDS")
        }

        val videoStart = data.size - videoLength
        if (videoStart <= xmpEnd + 16 || videoStart >= data.size - 16) {
            return MotionPhotoInspection.Unsupported("INVALID_VIDEO_START")
        }

        // Gate 4: Verify exact JPEG EOI right before videoStart AND ISO BMFF 'ftyp' box magic
        if (u8(data, videoStart - 2) != 0xFF || u8(data, videoStart - 1) != 0xD9) {
            return MotionPhotoInspection.Unsupported("MISSING_EOI_BEFORE_VIDEO")
        }
        val boxSize = u32be(data, videoStart)
        val hasFtyp = data[videoStart + 4] == 'f'.code.toByte() &&
            data[videoStart + 5] == 't'.code.toByte() &&
            data[videoStart + 6] == 'y'.code.toByte() &&
            data[videoStart + 7] == 'p'.code.toByte()
        if (!hasFtyp || boxSize < 16L || boxSize > 256L || boxSize > videoLength.toLong()) {
            return MotionPhotoInspection.Unsupported("INVALID_MP4_FTYP_BOX")
        }

        return MotionPhotoInspection.Supported(
            format = format,
            videoStartOffset = videoStart,
            videoLengthBytes = videoLength,
            estimatedSavingsBytes = videoLength.toLong(),
            xmpSegmentStart = xmpStart,
            xmpSegmentEnd = xmpEnd,
            xmpXml = xmpXml
        )
    }

    private fun parseWhitelistOffset(xmp: String): Pair<String, Int>? {
        val hasMotionFlag = MOTION_PHOTO_FLAG_REGEX.containsMatchIn(xmp)
        if (hasMotionFlag) {
            val allMatches = MOTION_PHOTO_ITEM_LENGTH_REGEX.findAll(xmp).toList() +
                MOTION_PHOTO_ITEM_LENGTH_REV_REGEX.findAll(xmp).toList()
            val lengths = allMatches.mapNotNull { it.groupValues[1].toLongOrNull() }.distinct()
            if (lengths.size == 1 && lengths[0] > 0L && lengths[0] <= Int.MAX_VALUE.toLong()) {
                return FORMAT_GOOGLE_MOTION_PHOTO_V1 to lengths[0].toInt()
            }
            return null // Ambiguous or missing MotionPhoto Item length -> fail closed
        }
        if (MICRO_VIDEO_FLAG_REGEX.containsMatchIn(xmp)) {
            val offMatch = MICRO_VIDEO_OFFSET_REGEX.find(xmp) ?: return null
            val len = offMatch.groupValues[1].toLongOrNull() ?: return null
            if (len > 0L && len <= Int.MAX_VALUE.toLong()) {
                return FORMAT_GOOGLE_MICRO_VIDEO_V1 to len.toInt()
            }
        }
        return null
    }

    private fun scrubMotionPhotoXmp(xml: String): String {
        var out = xml
        // Flip MotionPhoto / MicroVideo flags to 0 and remove offset/presentation attributes & container directory
        out = out.replace(Regex("""((?:GCamera:)?MotionPhoto\s*=\s*["'])1(["'])""", RegexOption.IGNORE_CASE), "$10$2")
        out = out.replace(Regex("""((?:GCamera:)?MicroVideo\s*=\s*["'])1(["'])""", RegexOption.IGNORE_CASE), "$10$2")
        out = out.replace(Regex("""\s*(?:GCamera:)?MicroVideoOffset\s*=\s*["']\d+["']""", RegexOption.IGNORE_CASE), "")
        out = out.replace(Regex("""\s*(?:GCamera:)?MotionPhotoPresentationTimestampUs\s*=\s*["']-?\d+["']""", RegexOption.IGNORE_CASE), "")
        out = out.replace(Regex("""\s*(?:GCamera:)?MicroVideoPresentationTimestampUs\s*=\s*["']-?\d+["']""", RegexOption.IGNORE_CASE), "")
        out = out.replace(
            Regex("""<Container:Directory\b.*?</Container:Directory>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
            ""
        )
        return out
    }

    fun stripToStillJpegBytes(data: ByteArray): Result<Pair<ByteArray, MotionPhotoInspection.Supported>> {
        val info = when (val res = inspectBytes(data)) {
            is MotionPhotoInspection.Supported -> res
            is MotionPhotoInspection.Unsupported ->
                return Result.failure(IllegalStateException("UNSUPPORTED_MOTION_PHOTO:${res.reason}"))
        }

        val scrubbedXmlBytes = scrubMotionPhotoXmp(info.xmpXml).toByteArray(StandardCharsets.UTF_8)
        val payloadLen = XMP_PREFIX.size + scrubbedXmlBytes.size
        val segLenField = payloadLen + 2
        if (segLenField > 65535) {
            return Result.failure(IllegalStateException("SCRUBBED_XMP_TOO_LARGE"))
        }

        val out = ByteArrayOutputStream(info.videoStartOffset)
        // 1. Verbatim SOI..before XMP APP1 (preserves APP0, EXIF APP1, ICC APP2, MakerNotes byte-for-byte!)
        out.write(data, 0, info.xmpSegmentStart)
        // 2. Scrubbed XMP APP1 segment with updated big-endian length
        out.write(0xFF)
        out.write(0xE1)
        out.write((segLenField shr 8) and 0xFF)
        out.write(segLenField and 0xFF)
        out.write(XMP_PREFIX)
        out.write(scrubbedXmlBytes)
        // 3. Verbatim DQT/DHT/SOF/SOS/scan/EOI up to videoStart (ZERO re-encoding!)
        out.write(data, info.xmpSegmentEnd, info.videoStartOffset - info.xmpSegmentEnd)

        val stripped = out.toByteArray()

        // Post-strip self-verification invariants
        if (stripped.size >= data.size) {
            return Result.failure(IllegalStateException("NO_SPACE_SAVED"))
        }
        if (u8(stripped, 0) != 0xFF || u8(stripped, 1) != 0xD8 ||
            u8(stripped, stripped.size - 2) != 0xFF || u8(stripped, stripped.size - 1) != 0xD9
        ) {
            return Result.failure(IllegalStateException("INVALID_OUTPUT_JPEG_BOUNDS"))
        }
        if (inspectBytes(stripped) !is MotionPhotoInspection.Unsupported) {
            return Result.failure(IllegalStateException("MOTION_MARKER_STILL_PRESENT"))
        }
        val strippedStr = String(stripped, info.xmpSegmentStart, payloadLen + 4, StandardCharsets.UTF_8)
        if (MOTION_PHOTO_FLAG_REGEX.containsMatchIn(strippedStr) ||
            MICRO_VIDEO_FLAG_REGEX.containsMatchIn(strippedStr)
        ) {
            return Result.failure(IllegalStateException("MOTION_FLAG_NOT_SCRUBBED"))
        }

        return Result.success(stripped to info)
    }

    /**
     * Two-phase safe export on Android:
     * - StatFs free-space check
     * - Never overwrites original file
     * - Writes new JPEG under IS_PENDING=1 (API 29+), verifies BitmapFactory decode bounds & EXIF orientation
     * - Cleans up orphan IS_PENDING entry on any failure
     * - API < 30 sets canOfferSystemTrashForOriginal = false (export-only, original untouched!)
     */
    suspend fun exportStillCopySafely(
        context: Context,
        source: PhotoItem
    ): MotionPhotoExportResult = withContext(Dispatchers.IO) {
        val srcUri = source.contentUri ?: return@withContext MotionPhotoExportResult.Failed("无有效文件 URI")
        if (source.isSandbox) return@withContext MotionPhotoExportResult.Failed("沙盒演示项不支持真实文件导出")

        // Invariant 1: Free-space check
        val freeBytes = runCatching {
            val stat = StatFs(Environment.getExternalStorageDirectory().path)
            stat.availableBlocksLong * stat.blockSizeLong
        }.getOrDefault(0L)
        if (freeBytes < source.sizeBytes + FREE_SPACE_SAFETY_BUFFER_BYTES) {
            return@withContext MotionPhotoExportResult.Failed("可用空间不足（需至少预留原图大小 + 50 MB）")
        }

        val resolver = context.contentResolver
        val rawBytes = runCatching {
            resolver.openInputStream(srcUri)?.use { it.readBytes() }
        }.getOrNull() ?: return@withContext MotionPhotoExportResult.Failed("无法读取原文件（请检查权限）")

        val srcOrientation = runCatching {
            rawBytes.inputStream().use { ExifInterface(it).getAttribute(ExifInterface.TAG_ORIENTATION) }
        }.getOrNull()
        val srcDateTime = runCatching {
            rawBytes.inputStream().use { ExifInterface(it).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) }
        }.getOrNull()

        val (strippedBytes, info) = stripToStillJpegBytes(rawBytes).getOrElse { err ->
            val msg = err.message.orEmpty()
            val human = when {
                msg.contains("NOT_JPEG") -> "仅支持白名单 JPEG 动态照片（不支持 HEIC/非 JPG 格式）"
                msg.contains("NOT_IN_WHITELIST") || msg.contains("NO_XMP_APP1") -> "未检测到标准 Google MotionPhoto/MicroVideo 标记（已跳过，绝不硬猜）"
                msg.contains("SAVINGS_BELOW_THRESHOLD") -> "内嵌视频体积小于 100 KB，无需静态化"
                else -> "动态照片校验未通过（已安全跳过）：$msg"
            }
            return@withContext MotionPhotoExportResult.Failed(human)
        }

        val baseName = source.displayName.substringBeforeLast('.').ifBlank { "photo_${source.mediaStoreId ?: 0}" }
        val newDisplayName = "${baseName}_still.jpg"
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, newDisplayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, source.relativePath.ifBlank { "DCIM/Camera/" })
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        var outUri: Uri? = null
        try {
            outUri = resolver.insert(collection, values)
                ?: return@withContext MotionPhotoExportResult.Failed("无法在相册创建新副本")
            resolver.openOutputStream(outUri)?.use { os ->
                os.write(strippedBytes)
                os.flush()
            } ?: throw IllegalStateException("OPEN_OUTPUT_FAILED")

            // Verify exported image decodes cleanly
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(outUri)?.use { ins ->
                BitmapFactory.decodeStream(ins, null, opts)
            }
            if (opts.outWidth <= 0 || opts.outHeight <= 0) {
                throw IllegalStateException("OUTPUT_DECODE_FAILED")
            }

            // Verify EXIF Orientation & DateTimeOriginal preserved if present on source
            if (srcOrientation != null || srcDateTime != null) {
                resolver.openInputStream(outUri)?.use { ins ->
                    val exif = ExifInterface(ins)
                    if (srcOrientation != null && exif.getAttribute(ExifInterface.TAG_ORIENTATION) != srcOrientation) {
                        throw IllegalStateException("EXIF_ORIENTATION_MISMATCH")
                    }
                    if (srcDateTime != null && exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) != srcDateTime) {
                        throw IllegalStateException("EXIF_DATETIME_MISMATCH")
                    }
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val publish = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(outUri, publish, null, null)
            }

            MotionPhotoExportResult.Success(
                outputUri = outUri,
                outputDisplayName = newDisplayName,
                format = info.format,
                originalBytes = rawBytes.size.toLong(),
                outputBytes = strippedBytes.size.toLong(),
                savedBytes = (rawBytes.size - strippedBytes.size).toLong(),
                canOfferSystemTrashForOriginal = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
            )
        } catch (t: Throwable) {
            outUri?.let { orphan -> runCatching { resolver.delete(orphan, null, null) } }
            MotionPhotoExportResult.Failed("导出校验失败（已清理临时文件，原片完好）：${t.message ?: "未知错误"}")
        }
    }

    private fun u8(data: ByteArray, offset: Int): Int = data[offset].toInt() and 0xFF
    private fun u16be(data: ByteArray, offset: Int): Int = (u8(data, offset) shl 8) or u8(data, offset + 1)
    private fun u32be(data: ByteArray, offset: Int): Long =
        ((u8(data, offset).toLong()) shl 24) or
            ((u8(data, offset + 1).toLong()) shl 16) or
            ((u8(data, offset + 2).toLong()) shl 8) or
            u8(data, offset + 3).toLong()

    private fun startsWith(data: ByteArray, start: Int, end: Int, prefix: ByteArray): Boolean {
        if (end - start < prefix.size) return false
        for (i in prefix.indices) {
            if (data[start + i] != prefix[i]) return false
        }
        return true
    }
}
