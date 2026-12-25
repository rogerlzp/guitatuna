package com.indiematrix.swipepurge.engine

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.indiematrix.swipepurge.model.MediaType
import com.indiematrix.swipepurge.model.PhotoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 真机阈值标定：只提取并持久化数值特征（dHash / 128 维 Int8 向量 / 拍摄时间 / 尺寸），
 * 绝不保存照片像素、文件名或 content URI，App 全程无联网权限。
 */
object CalibrationExporter {

    data class CalibGroup(
        val groupId: Int,
        val label: CalibLabel,
        val images: List<CalibImage>
    )

    private fun sessionFile(context: Context): File = File(context.filesDir, "calib/session.json")

    fun loadSession(context: Context): List<CalibGroup> {
        val file = sessionFile(context)
        if (!file.exists()) return emptyList()
        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val arr = root.optJSONArray("groups") ?: return@runCatching emptyList<CalibGroup>()
            val result = ArrayList<CalibGroup>(arr.length())
            for (i in 0 until arr.length()) {
                val g = arr.getJSONObject(i)
                val label = CalibLabel.valueOf(g.optString("label", CalibLabel.BURST.name))
                val imagesArr = g.optJSONArray("images") ?: continue
                val images = ArrayList<CalibImage>(imagesArr.length())
                for (j in 0 until imagesArr.length()) {
                    val im = imagesArr.getJSONObject(j)
                    images.add(
                        CalibImage(
                            groupId = g.optInt("groupId", i + 1),
                            label = label,
                            index = im.optInt("index", j),
                            dHash = im.optLong("dHash", 0L),
                            timestampMs = im.optLong("timestampMs", 0L),
                            timestampSource = im.optString("timestampSource", "none"),
                            embV2 = decodeBase64OrNull(im.optString("embV2Base64", "")),
                            embV2Ver = im.optInt("embV2Ver", 0),
                            embFallback = decodeBase64OrNull(im.optString("embFallbackBase64", "")),
                            width = im.optInt("width", 0),
                            height = im.optInt("height", 0)
                        )
                    )
                }
                if (images.isNotEmpty()) {
                    result.add(CalibGroup(g.optInt("groupId", i + 1), label, images))
                }
            }
            result
        }.getOrDefault(emptyList())
    }

    fun saveSession(context: Context, groups: List<CalibGroup>) {
        val file = sessionFile(context)
        file.parentFile?.mkdirs()
        val root = JSONObject().apply {
            put("schema", "swipepurge-calib-session/1")
            put("groups", JSONArray().apply {
                for (g in groups) {
                    put(JSONObject().apply {
                        put("groupId", g.groupId)
                        put("label", g.label.name)
                        put("images", JSONArray().apply {
                            for (im in g.images) {
                                put(JSONObject().apply {
                                    put("index", im.index)
                                    put("dHash", im.dHash)
                                    put("timestampMs", im.timestampMs)
                                    put("timestampSource", im.timestampSource)
                                    put("embV2Ver", im.embV2Ver)
                                    put("embV2Base64", im.embV2?.let {
                                        Base64.encodeToString(it, Base64.NO_WRAP)
                                    } ?: JSONObject.NULL)
                                    put("embFallbackBase64", im.embFallback?.let {
                                        Base64.encodeToString(it, Base64.NO_WRAP)
                                    } ?: JSONObject.NULL)
                                    put("width", im.width)
                                    put("height", im.height)
                                })
                            }
                        })
                    })
                }
            })
        }
        file.writeText(root.toString(), Charsets.UTF_8)
    }

    fun clearSession(context: Context) {
        sessionFile(context).delete()
    }

    suspend fun computeGroup(
        context: Context,
        groupId: Int,
        label: CalibLabel,
        uris: List<Uri>
    ): List<CalibImage> = withContext(Dispatchers.IO) {
        val images = ArrayList<CalibImage>(uris.size)
        for ((idx, uri) in uris.withIndex()) {
            val photo = PhotoItem(
                id = "calib_${uri.hashCode()}_${idx}",
                mediaStoreId = null,
                contentUri = uri,
                displayName = "",
                yearMonth = "",
                monthLabel = "",
                dateFormatted = "",
                dateTimestampMs = 0L,
                sizeBytes = 0L,
                width = 0,
                height = 0,
                relativePath = "",
                isScreenshot = false,
                isSandbox = false,
                mediaType = MediaType.IMAGE
            )
            val bmp: Bitmap = MediaStoreScanner.loadBitmapForPhoto(context, photo, targetMaxSide = 256)
                ?: continue
            val dHash = ImageAnalyzer.computeDHash64(bmp)
            val embOut = OnDeviceEmbeddingEngine.extractEmbedding(context, bmp)
            val fallback = OnDeviceEmbeddingEngine.computeFallbackVisualEmbedding(bmp)
            val (timestampMs, timestampSource) = readTimestamp(context, uri)
            val width = bmp.width
            val height = bmp.height
            images.add(
                CalibImage(
                    groupId = groupId,
                    label = label,
                    index = idx,
                    dHash = dHash,
                    timestampMs = timestampMs,
                    timestampSource = timestampSource,
                    embV2 = embOut.embedding.bytes,
                    embV2Ver = embOut.version,
                    embFallback = fallback,
                    width = width,
                    height = height
                )
            )
        }
        images
    }

    private fun readTimestamp(context: Context, uri: Uri): Pair<Long, String> {
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.Images.Media.DATE_TAKEN, "datetaken"),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val col = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
                        .takeIf { it >= 0 }
                        ?: cursor.getColumnIndex("datetaken")
                    if (col >= 0) {
                        val value = cursor.getLong(col)
                        if (value > 0L) return value to "mediastore"
                    }
                }
            }
        }
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val dateStr = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                if (!dateStr.isNullOrBlank()) {
                    val parsed = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(dateStr)
                    if (parsed != null && parsed.time > 0L) return parsed.time to "exif"
                }
            }
        }
        return 0L to "none"
    }

    private fun decodeBase64OrNull(value: String?): ByteArray? {
        if (value.isNullOrEmpty()) return null
        return runCatching { Base64.decode(value, Base64.NO_WRAP) }.getOrNull()
    }

    private fun dHashToHex(hash: Long): String = java.lang.Long.toUnsignedString(hash, 16).padStart(16, '0')

    fun exportAndShare(context: Context, groups: List<CalibGroup>): File {
        val allImages = groups.flatMap { it.images }
        val pairs = CalibrationMath.buildPairs(allImages)
        val summary = CalibrationMath.evaluate(pairs)
        val t = EmbeddingThresholds.forVersion(OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT)
        val pm = context.packageManager
        val pkgInfo = pm.getPackageInfo(context.packageName, 0)
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode.toLong()
        }

        val root = JSONObject().apply {
            put("schema", "swipepurge-calib/1")
            put("exportedAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date()))
            put("appVersionName", pkgInfo.versionName ?: "")
            put("appVersionCode", versionCode)
            put("device", JSONObject().apply {
                put("manufacturer", Build.MANUFACTURER)
                put("model", Build.MODEL)
                put("sdkInt", Build.VERSION.SDK_INT)
            })
            put("embeddingModelVersion", OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT)
            put("calibrationTag", EmbeddingThresholds.CALIBRATION_TAG)
            put("currentThresholds", JSONObject().apply {
                put("hybridMaxHamming", t.hybridMaxHamming)
                put("hybridMinCosine", t.hybridMinCosine.toDouble())
                put("rescueMaxHamming", t.rescueMaxHamming)
                put("rescueMinCosine", t.rescueMinCosine.toDouble())
                put("junkMinCosine", t.junkMinCosine.toDouble())
                put("keepMaxCosine", t.keepMaxCosine.toDouble())
                put("junkMarginOverKeep", t.junkMarginOverKeep.toDouble())
                put("similarSearchMinCosine", t.similarSearchMinCosine.toDouble())
            })
            put("groups", JSONArray().apply {
                for (g in groups) {
                    put(JSONObject().apply {
                        put("groupId", g.groupId)
                        put("label", g.label.name)
                        put("images", JSONArray().apply {
                            for (im in g.images) {
                                put(JSONObject().apply {
                                    put("index", im.index)
                                    put("dHashHex", dHashToHex(im.dHash))
                                    put("timestampMs", im.timestampMs)
                                    put("timestampSource", im.timestampSource)
                                    put("embV2Ver", im.embV2Ver)
                                    put("embV2Base64", im.embV2?.let {
                                        Base64.encodeToString(it, Base64.NO_WRAP)
                                    } ?: JSONObject.NULL)
                                    put("embFallbackBase64", im.embFallback?.let {
                                        Base64.encodeToString(it, Base64.NO_WRAP)
                                    } ?: JSONObject.NULL)
                                    put("width", im.width)
                                    put("height", im.height)
                                })
                            }
                        })
                    })
                }
            })
            put("pairs", JSONArray().apply {
                for (p in pairs) {
                    put(JSONObject().apply {
                        put("kind", p.kind.name)
                        put("hamming", p.hamming)
                        put("cosV2", p.cosV2?.toDouble() ?: JSONObject.NULL)
                        put("cosFallback", p.cosFallback?.toDouble() ?: JSONObject.NULL)
                        put("deltaMs", p.deltaMs)
                        put("predictedMerge", p.predictedMerge)
                    })
                }
            })
            put("summary", JSONObject().apply {
                put("positives", summary.positives)
                put("hardNegatives", summary.hardNegatives)
                put("easyNegatives", summary.easyNegatives)
                put("recall", summary.recall.toDouble())
                put("hardFalseMergeRate", summary.hardFalseMergeRate.toDouble())
                put("easyFalseMergeRate", summary.easyFalseMergeRate.toDouble())
            })
        }

        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val outDir = File(context.cacheDir, "calib").apply { mkdirs() }
        val file = File(outDir, "swipepurge_calib_$stamp.json")
        file.writeText(root.toString(2), Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri("swipepurge_calib", uri)
        }
        val chooser = Intent.createChooser(share, "导出真机阈值标定数据（仅数字特征）")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(chooser) }
        return file
    }
}
