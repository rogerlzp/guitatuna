package com.luopan.sky.capture

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraFilter
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.max
import kotlin.math.tan

data class CameraIntrinsics(
    val cameraId: String,
    val focalLengthMm: Double,
    val sensorWidthMm: Double,
    val sensorHeightMm: Double,
    val hfovDeg: Double,
    val vfovDeg: Double,
    val fovSource: String,
)

data class CameraLensEntry(
    val cameraId: String,
    val nativeLongFovDeg: Double,
    val nativeShortFovDeg: Double,
    val equivZoom: Float,
    val intrinsics: CameraIntrinsics,
)

data class CameraLensCatalog(
    val mainCameraId: String,
    val mainIntrinsics: CameraIntrinsics,
    val standaloneUltraWide: CameraLensEntry?,
)

@OptIn(ExperimentalCamera2Interop::class)
fun readCameraIntrinsics(context: Context, cameraInfo: CameraInfo): CameraIntrinsics {
    return try {
        val camId = Camera2CameraInfo.from(cameraInfo).cameraId
        readCameraIntrinsicsById(context, camId)
    } catch (_: Exception) {
        fallbackIntrinsics("unknown")
    }
}

fun readCameraIntrinsicsById(context: Context, camId: String): CameraIntrinsics {
    return try {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val chars = cm.getCameraCharacteristics(camId)
        val focalLengths = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
        val physical = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        if (focalLengths == null || focalLengths.isEmpty() || physical == null || focalLengths[0] <= 0f) {
            fallbackIntrinsics(camId)
        } else {
            val f = focalLengths[0].toDouble()
            var sensorW = physical.width.toDouble()
            var sensorH = physical.height.toDouble()
            val pixelArr = chars.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
            val activeArr = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            if (pixelArr != null && activeArr != null && pixelArr.width > 0 && pixelArr.height > 0) {
                sensorW *= activeArr.width().toDouble() / pixelArr.width.toDouble()
                sensorH *= activeArr.height().toDouble() / pixelArr.height.toDouble()
            }
            val sensorLong = max(sensorW, sensorH)
            val sensorShort = kotlin.math.min(sensorW, sensorH)
            val hfov = 2.0 * atan(sensorLong / (2.0 * f)) * 180.0 / PI
            val vfov = 2.0 * atan(sensorShort / (2.0 * f)) * 180.0 / PI
            CameraIntrinsics(
                cameraId = camId,
                focalLengthMm = f,
                sensorWidthMm = sensorW,
                sensorHeightMm = sensorH,
                hfovDeg = hfov.coerceIn(20.0, 145.0),
                vfovDeg = vfov.coerceIn(15.0, 140.0),
                fovSource = "camera2",
            )
        }
    } catch (_: Exception) {
        fallbackIntrinsics(camId)
    }
}

@OptIn(ExperimentalCamera2Interop::class)
fun discoverBackCameraLensCatalog(
    context: Context,
    availableCameraInfos: List<CameraInfo>,
    defaultMainInfo: CameraInfo,
): CameraLensCatalog {
    val mainId = try {
        Camera2CameraInfo.from(defaultMainInfo).cameraId
    } catch (_: Exception) {
        "0"
    }
    val mainIntrinsics = readCameraIntrinsicsById(context, mainId)
    val cm = try {
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    } catch (_: Exception) {
        null
    } ?: return CameraLensCatalog(mainId, mainIntrinsics, null)

    var bestUw: CameraLensEntry? = null
    for (info in availableCameraInfos) {
        val camId = try {
            Camera2CameraInfo.from(info).cameraId
        } catch (_: Exception) {
            continue
        }
        if (camId == mainId) continue
        val chars = try {
            cm.getCameraCharacteristics(camId)
        } catch (_: Exception) {
            continue
        }
        val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: continue
        if (facing != CameraMetadata.LENS_FACING_BACK) continue

        val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
        if (!caps.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE)) continue

        val streamMap = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: continue
        val jpegSizes = streamMap.getOutputSizes(ImageFormat.JPEG) ?: continue
        val maxJpegW = jpegSizes.maxOfOrNull { max(it.width, it.height) } ?: 0
        if (maxJpegW < 2000) continue

        val intrinsics = readCameraIntrinsicsById(context, camId)
        if (intrinsics.fovSource != "camera2" || intrinsics.hfovDeg < 92.0) continue

        val rawEquiv = tan(mainIntrinsics.hfovDeg * PI / 360.0) / tan(intrinsics.hfovDeg * PI / 360.0)
        val equivZoom = rawEquiv.toFloat().coerceIn(0.45f, 0.78f)
        if (bestUw == null || intrinsics.hfovDeg > bestUw.nativeLongFovDeg) {
            bestUw = CameraLensEntry(
                cameraId = camId,
                nativeLongFovDeg = intrinsics.hfovDeg,
                nativeShortFovDeg = intrinsics.vfovDeg,
                equivZoom = equivZoom,
                intrinsics = intrinsics,
            )
        }
    }

    return CameraLensCatalog(
        mainCameraId = mainId,
        mainIntrinsics = mainIntrinsics,
        standaloneUltraWide = bestUw,
    )
}

@OptIn(ExperimentalCamera2Interop::class)
fun cameraSelectorForId(cameraId: String): CameraSelector =
    CameraSelector.Builder()
        .addCameraFilter(
            CameraFilter { infos ->
                infos.filter { info ->
                    try {
                        Camera2CameraInfo.from(info).cameraId == cameraId
                    } catch (_: Exception) {
                        false
                    }
                }
            },
        )
        .build()

fun effectiveFovForZoom(base: CameraIntrinsics, zoomRatio: Float): Pair<Double, Double> {
    if (zoomRatio <= 0f) {
        return base.hfovDeg to base.vfovDeg
    }
    val z = zoomRatio.toDouble()
    var hfov = 2.0 * atan(tan(base.hfovDeg * PI / 360.0) / z) * 180.0 / PI
    var vfov = 2.0 * atan(tan(base.vfovDeg * PI / 360.0) / z) * 180.0 / PI
    hfov = kotlin.math.min(hfov, 140.0)
    vfov = kotlin.math.min(vfov, 140.0)
    return hfov to vfov
}

private fun fallbackIntrinsics(cameraId: String): CameraIntrinsics =
    CameraIntrinsics(
        cameraId = cameraId,
        focalLengthMm = 0.0,
        sensorWidthMm = 0.0,
        sensorHeightMm = 0.0,
        hfovDeg = 70.0,
        vfovDeg = 52.0,
        fovSource = "fallback",
    )
