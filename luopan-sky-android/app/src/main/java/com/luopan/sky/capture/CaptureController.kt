package com.luopan.sky.capture

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.SystemClock
import androidx.exifinterface.media.ExifInterface
import com.luopan.sky.engine.Coverage
import com.luopan.sky.engine.SCENE_INDOOR_WINDOW
import com.luopan.sky.engine.coverageForScene
import com.luopan.sky.engine.rollDeg
import com.luopan.sky.engine.vecToAzEl
import com.luopan.sky.engine.worldAxes
import com.luopan.sky.engine.wrapDeg180
import com.luopan.sky.sensors.SensorSnapshot
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

data class GuidanceState(
    val canAutoTrigger: Boolean,
    val hintText: String,
    val elDeg: Double,
    val rollDeg: Double,
    val relYawDeg: Double,
    val angularSpeedDegS: Double,
)

data class CapturePose(
    val relYawDeg: Double,
    val elDeg: Double,
    val rollDeg: Double,
    val capturedAtUtcMs: Long,
    val gameR: FloatArray?,
    val absR: FloatArray? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CapturePose) return false
        return relYawDeg == other.relYawDeg &&
            elDeg == other.elDeg &&
            rollDeg == other.rollDeg &&
            capturedAtUtcMs == other.capturedAtUtcMs &&
            gameR.contentEquals(other.gameR) &&
            absR.contentEquals(other.absR)
    }

    override fun hashCode(): Int {
        var result = relYawDeg.hashCode()
        result = 31 * result + elDeg.hashCode()
        result = 31 * result + rollDeg.hashCode()
        result = 31 * result + capturedAtUtcMs.hashCode()
        result = 31 * result + (gameR?.contentHashCode() ?: 0)
        result = 31 * result + (absR?.contentHashCode() ?: 0)
        return result
    }
}

data class CapturedPhotoMeta(
    val index: Int,
    val fileName: String,
    val relYawDeg: Double,
    val displayRotation: Int,
    val poseBefore: CapturePose,
    val poseAfter: CapturePose,
    val widthPx: Int,
    val heightPx: Int,
    val orientationWarning: Boolean,
    val hfovDeg: Double? = null,
    val vfovDeg: Double? = null,
    val zoomRatio: Float = 1.0f,
    val cameraId: String = "",
    val captureStage: String = "outdoor_skyline",
)

data class ProcessedImageInfo(
    val widthPx: Int,
    val heightPx: Int,
    val orientationWarning: Boolean,
)

class CaptureController {
    var yaw0GameDeg: Double = 0.0
        private set
    var startAbsForwardAzDeg: Double = 0.0
        private set
    var hfovDeg: Double = 70.0
        private set
    var vfovDeg: Double = 52.0
        private set

    fun updateFov(hfov: Double, vfov: Double) {
        hfovDeg = hfov
        vfovDeg = vfov
    }

    // 采集覆盖区间随场景变化（见 coverageForScene），故此处用 var，在 beginSession 里按场景重建。
    var coverage: Coverage = Coverage()
        private set
    private val photos = mutableListOf<CapturedPhotoMeta>()

    var autoScanning: Boolean = false

    private var stableSinceElapsedMs: Long = 0L
    private var wasStable = false

    fun beginSession(
        yaw0Game: Double,
        startAbsForwardAz: Double,
        hfov: Double,
        vfov: Double,
        sceneType: String = SCENE_INDOOR_WINDOW,
    ) {
        yaw0GameDeg = yaw0Game
        startAbsForwardAzDeg = startAbsForwardAz
        hfovDeg = hfov
        vfovDeg = vfov
        photos.clear()
        coverage = coverageForScene(sceneType)
        coverage.reset()
        stableSinceElapsedMs = 0L
        wasStable = false
    }

    fun resetSession() {
        photos.clear()
        coverage.reset()
        stableSinceElapsedMs = 0L
        wasStable = false
        autoScanning = false
    }

    fun capturedPhotos(): List<CapturedPhotoMeta> = photos.toList()

    fun evaluateGuidance(
        snapshot: SensorSnapshot,
        displayRotation: Int,
        hfovDeg: Double,
    ): GuidanceState {
        val gameR = snapshot.gameR
        if (gameR == null) {
            return GuidanceState(
                canAutoTrigger = false,
                hintText = "等待传感器就绪",
                elDeg = 0.0,
                rollDeg = 0.0,
                relYawDeg = 0.0,
                angularSpeedDegS = snapshot.angularSpeedDegS,
            )
        }
        val frame = worldAxes(gameR, displayRotation)
        val azEl = vecToAzEl(frame.forward)
        val elDeg = azEl.elDeg
        val roll = rollDeg(frame)
        val relYawDeg = wrapDeg180(azEl.azDeg - yaw0GameDeg)
        val speed = snapshot.angularSpeedDegS

        val now = SystemClock.elapsedRealtime()
        val speedOk = speed < 5.0
        if (speedOk) {
            if (!wasStable) {
                stableSinceElapsedMs = now
                wasStable = true
            }
        } else {
            wasStable = false
            stableSinceElapsedMs = 0L
            return GuidanceState(
                canAutoTrigger = false,
                hintText = "慢一点，保持稳定",
                elDeg = elDeg,
                rollDeg = roll,
                relYawDeg = relYawDeg,
                angularSpeedDegS = speed,
            )
        }
        val stableMs = now - stableSinceElapsedMs
        if (stableMs < 300L) {
            return GuidanceState(
                canAutoTrigger = false,
                hintText = "慢一点，保持稳定",
                elDeg = elDeg,
                rollDeg = roll,
                relYawDeg = relYawDeg,
                angularSpeedDegS = speed,
            )
        }
        if (elDeg < 0.0) {
            return GuidanceState(
                canAutoTrigger = false,
                hintText = "手机稍微抬高一点",
                elDeg = elDeg,
                rollDeg = roll,
                relYawDeg = relYawDeg,
                angularSpeedDegS = speed,
            )
        }
        if (elDeg > 40.0) {
            return GuidanceState(
                canAutoTrigger = false,
                hintText = "手机稍微放低一点",
                elDeg = elDeg,
                rollDeg = roll,
                relYawDeg = relYawDeg,
                angularSpeedDegS = speed,
            )
        }
        if (kotlin.math.abs(roll) >= 15.0) {
            return GuidanceState(
                canAutoTrigger = false,
                hintText = "请将手机端平",
                elDeg = elDeg,
                rollDeg = roll,
                relYawDeg = relYawDeg,
                angularSpeedDegS = speed,
            )
        }

        val canCapture = autoScanning && coverage.wouldCapture(relYawDeg, hfovDeg)
        val hint = if (canCapture) "保持稳定，即将拍摄" else "继续缓慢转动覆盖视野"
        return GuidanceState(
            canAutoTrigger = canCapture,
            hintText = hint,
            elDeg = elDeg,
            rollDeg = roll,
            relYawDeg = relYawDeg,
            angularSpeedDegS = speed,
        )
    }

    fun poseFromSnapshot(snapshot: SensorSnapshot, displayRotation: Int): CapturePose? {
        val gameR = snapshot.gameR ?: return null
        val frame = worldAxes(gameR, displayRotation)
        val azEl = vecToAzEl(frame.forward)
        return CapturePose(
            relYawDeg = wrapDeg180(azEl.azDeg - yaw0GameDeg),
            elDeg = azEl.elDeg,
            rollDeg = rollDeg(frame),
            capturedAtUtcMs = System.currentTimeMillis(),
            gameR = gameR.copyOf(),
            absR = snapshot.absR?.copyOf(),
        )
    }

    fun recordCapturedPhoto(
        fileName: String,
        relYawDeg: Double,
        displayRotation: Int,
        poseBefore: CapturePose,
        poseAfter: CapturePose,
        processed: ProcessedImageInfo,
        force: Boolean = false,
        zoomRatio: Float = 1.0f,
        cameraId: String = "",
    ): CapturedPhotoMeta? {
        if (force) {
            coverage.recordShot(relYawDeg, hfovDeg)
        } else if (!coverage.shouldCapture(relYawDeg, hfovDeg)) {
            return null
        }
        val meta = CapturedPhotoMeta(
            index = photos.size + 1,
            fileName = fileName,
            relYawDeg = relYawDeg,
            displayRotation = displayRotation,
            poseBefore = poseBefore,
            poseAfter = poseAfter,
            widthPx = processed.widthPx,
            heightPx = processed.heightPx,
            orientationWarning = processed.orientationWarning,
            hfovDeg = hfovDeg,
            vfovDeg = vfovDeg,
            zoomRatio = zoomRatio,
            cameraId = cameraId,
            captureStage = "outdoor_skyline",
        )
        photos.add(meta)
        return meta
    }

    fun processCapturedImage(sourceFile: File, destFile: File): ProcessedImageInfo {
        val exif = ExifInterface(sourceFile.absolutePath)
        val orientation = exif.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
        )
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
        var width = bounds.outWidth
        var height = bounds.outHeight

        val decodeOpts = BitmapFactory.Options()
        var bitmap = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOpts)
            ?: throw IllegalStateException("无法解码照片")

        bitmap = applyExifOrientation(bitmap, orientation)
        width = bitmap.width
        height = bitmap.height

        val longSide = max(width, height)
        if (longSide > 2000) {
            val scale = 2000.0 / longSide
            val newW = (width * scale).toInt().coerceAtLeast(1)
            val newH = (height * scale).toInt().coerceAtLeast(1)
            bitmap = Bitmap.createScaledBitmap(bitmap, newW, newH, true)
            width = newW
            height = newH
        }

        destFile.parentFile?.mkdirs()
        FileOutputStream(destFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
        }
        bitmap.recycle()
        sourceFile.delete()

        return ProcessedImageInfo(
            widthPx = width,
            heightPx = height,
            orientationWarning = width < height,
        )
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }
}