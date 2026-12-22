package com.indiematrix.swipepurge.engine

import android.graphics.Bitmap
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.min

data class FaceEvalResult(
    val faceCount: Int,
    val eyesOpenProb: Float,
    val smileProb: Float,
    val faceScore: Float,
    val faceSharpness: Float = -1f,
    val facePosePenalty: Float = 0f
)

/**
 * 端侧完全离线 ML Kit 视觉封装（Wave A 升级）：
 * - 人脸检测（仅连拍组触发）：ACCURATE + LANDMARK_ALL + CLASSIFICATION_ALL
 *   - 采用「全员最低睁眼概率」（防止多人合照一人闭眼被面积加权均值掩盖）
 *   - 计算人脸框外扩 10% ROI 的局部拉普拉斯锐度（告别“背景清人脸糊”）
 *   - 叠加欧拉偏航/俯仰姿态惩罚
 * - 中文 OCR：仅针对 Screenshots 触发以节省电量与算力
 */
object OnDeviceVisionKit {

    private val faceDetector: FaceDetector by lazy {
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setMinFaceSize(0.08f)
            .build()
        FaceDetection.getClient(options)
    }

    private val chineseRecognizer: TextRecognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    suspend fun evaluateFace(bitmap: Bitmap, fullSharpness: Float): FaceEvalResult {
        if (bitmap.isRecycled) return FaceEvalResult(0, -1f, -1f, 0f)
        return runCatching {
            val image = InputImage.fromBitmap(bitmap, 0)
            val faces: List<Face> = faceDetector.process(image).awaitResult()
            if (faces.isEmpty()) {
                return@runCatching FaceEvalResult(0, -1f, -1f, 0f)
            }

            var minEyesOpen = 1.0f
            var hasAnyEyeProb = false
            var smileSum = 0.0
            var smileValidWeight = 0.0
            var faceSharpSum = 0.0
            var faceSharpWeight = 0.0
            var maxPosePenalty = 0f

            for (face in faces) {
                val box = face.boundingBox
                val areaWeight = (box.width().coerceAtLeast(1) * box.height().coerceAtLeast(1)).toDouble()

                val leftEye = face.leftEyeOpenProbability
                val rightEye = face.rightEyeOpenProbability
                val faceEye = when {
                    leftEye != null && rightEye != null -> min(leftEye, rightEye)
                    leftEye != null -> leftEye
                    rightEye != null -> rightEye
                    else -> null
                }
                if (faceEye != null) {
                    hasAnyEyeProb = true
                    if (faceEye < minEyesOpen) minEyesOpen = faceEye
                }

                val smile = face.smilingProbability
                if (smile != null) {
                    smileSum += smile.toDouble() * areaWeight
                    smileValidWeight += areaWeight
                }

                // Expand face bbox by 10% for local ROI Laplacian sharpness
                val padX = (box.width() * 0.10f).toInt()
                val padY = (box.height() * 0.10f).toInt()
                val roiSharp = ImageAnalyzer.computeRegionLaplacianSharpness(
                    source = bitmap,
                    left = box.left - padX,
                    top = box.top - padY,
                    right = box.right + padX,
                    bottom = box.bottom + padY
                )
                faceSharpSum += roiSharp.toDouble() * areaWeight
                faceSharpWeight += areaWeight

                // Euler pose penalty: penalize heavy side turn (yaw) or pitch
                val yawPenalty = 12f * (abs(face.headEulerAngleY) / 28f).coerceIn(0f, 1f)
                val pitchPenalty = 8f * (abs(face.headEulerAngleX) / 22f).coerceIn(0f, 1f)
                val totalPose = yawPenalty + pitchPenalty
                if (totalPose > maxPosePenalty) maxPosePenalty = totalPose
            }

            val eyesOpen = if (hasAnyEyeProb) minEyesOpen.coerceIn(0f, 1f) else -1f
            val smileProb = if (smileValidWeight > 0.0) (smileSum / smileValidWeight).toFloat().coerceIn(0f, 1f) else -1f
            val faceSharp = if (faceSharpWeight > 0.0) (faceSharpSum / faceSharpWeight).toFloat() else fullSharpness
            val score = ImageAnalyzer.computeFaceScore(
                eyesOpenProb = eyesOpen,
                smileProb = smileProb,
                faceSharpness = faceSharp,
                qualityScore = fullSharpness,
                posePenalty = maxPosePenalty
            )
            FaceEvalResult(
                faceCount = faces.size,
                eyesOpenProb = eyesOpen,
                smileProb = smileProb,
                faceScore = score,
                faceSharpness = faceSharp,
                facePosePenalty = maxPosePenalty
            )
        }.getOrDefault(FaceEvalResult(0, -1f, -1f, 0f))
    }

    data class OcrRawResult(
        val succeeded: Boolean,
        val text: String,
        val error: String = ""
    )

    suspend fun recognizeScreenshotTextDetailed(bitmap: Bitmap): OcrRawResult {
        if (bitmap.isRecycled) {
            return OcrRawResult(succeeded = false, text = "", error = "BITMAP_RECYCLED")
        }
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val visionText = chineseRecognizer.process(image).awaitResult()
            OcrRawResult(succeeded = true, text = visionText.text)
        } catch (err: Throwable) {
            OcrRawResult(
                succeeded = false,
                text = "",
                error = err::class.java.simpleName
            )
        }
    }

    suspend fun recognizeScreenshotText(bitmap: Bitmap): String {
        return recognizeScreenshotTextDetailed(bitmap).text
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { exc ->
            if (cont.isActive) cont.resumeWithException(exc)
        }
        addOnCanceledListener {
            if (cont.isActive) cont.cancel()
        }
    }
}
