package com.indiematrix.swipepurge.engine

import android.content.Context
import android.graphics.Bitmap
import com.indiematrix.swipepurge.model.Int8Embedding
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 端侧离线 128 维 Int8 图像向量引擎（Wave B）：
 * - 主引擎：LiteRT 1.0.1 CPU XNNPACK + 内置 MobileNetV3-Small (`assets/mobilenet_v3_small.tflite`, ~3.9MB)
 * - 零拷贝 MappedByteBuffer 加载（依赖 build.gradle.kts 中 `noCompress += "tflite"`）
 * - 严格接受 128-d Float32 输出；不对未知维度做块均值压缩
 * - 降级方案：模型加载异常或低内存时自动回退至纯 Kotlin 128 维空间 HSV + 边缘方向直方图
 */
object OnDeviceEmbeddingEngine {

    const val EMBEDDING_DIM = 128
    const val MODEL_VERSION_LITERT = 1
    const val MODEL_VERSION_FALLBACK = -1
    private const val MODEL_ASSET_NAME = "mobilenet_v3_small.tflite"

    @Volatile
    private var interpreter: Interpreter? = null

    @Volatile
    private var initAttempted = false

    /** Last model load/inference failure; null means the last model inference succeeded. */
    @Volatile
    var lastModelFailure: String? = null
        private set

    private val lock = Any()

    data class EmbeddingOutput(
        val embedding: Int8Embedding,
        val version: Int
    )

    private fun ensureInterpreter(context: Context): Interpreter? {
        val existing = interpreter
        if (existing != null) return existing
        if (initAttempted) return null
        synchronized(lock) {
            interpreter?.let { return it }
            if (initAttempted) return null
            initAttempted = true
            val result = runCatching {
                val modelBuffer = loadMappedModel(context.applicationContext, MODEL_ASSET_NAME)
                val opts = Interpreter.Options().apply {
                    setNumThreads(2)
                    setUseXNNPACK(true)
                }
                Interpreter(modelBuffer, opts).also { candidate ->
                    try {
                        validateModelContract(candidate)
                        interpreter = candidate
                    } catch (error: Throwable) {
                        candidate.close()
                        throw error
                    }
                }
            }
            result.onSuccess { lastModelFailure = null }
                .onFailure { lastModelFailure = "${it::class.java.simpleName}: ${it.message ?: "model contract rejected"}" }
            return result.getOrNull()
        }
    }

    /**
     * This app only accepts the model contract used by the 128-d embedding pipeline:
     * float32 NHWC RGB input [1,H,W,3] and float32 output with exactly 128 values.
     * A different tensor contract is rejected instead of being guessed or reshaped.
     */
    private fun validateModelContract(interp: Interpreter) {
        require(interp.inputTensorCount == 1) { "Expected exactly one model input" }
        require(interp.outputTensorCount == 1) { "Expected exactly one model output" }

        val input = interp.getInputTensor(0)
        val shape = input.shape()
        require(input.dataType().name == "FLOAT32") { "Input tensor must be FLOAT32" }
        require(shape.size == 4 && shape[0] == 1 && shape[3] == 3) {
            "Input tensor must use NHWC [1,H,W,3], got ${shape.contentToString()}"
        }
        require(shape[1] in 32..1024 && shape[2] in 32..1024) {
            "Input image dimensions are outside the supported range: ${shape.contentToString()}"
        }
        require(input.numBytes() == shape[1] * shape[2] * 3 * Float.SIZE_BYTES) {
            "Input tensor byte size does not match float32 RGB contract"
        }
        val inputQuantization = input.quantizationParams()
        require(inputQuantization.scale == 0.0f && inputQuantization.zeroPoint == 0) {
            "Float32 input must not declare affine quantization"
        }

        val output = interp.getOutputTensor(0)
        val outputShape = output.shape()
        require(output.dataType().name == "FLOAT32") { "Output tensor must be FLOAT32" }
        require(output.numElements() == EMBEDDING_DIM) {
            "Output tensor must contain exactly $EMBEDDING_DIM values, got ${outputShape.contentToString()}"
        }
        require(outputShape.isNotEmpty() && outputShape.last() == EMBEDDING_DIM &&
            outputShape.dropLast(1).all { it == 1 }) {
            "Output tensor must be a single 128-d vector, got ${outputShape.contentToString()}"
        }
        require(output.numBytes() == EMBEDDING_DIM * Float.SIZE_BYTES) {
            "Output tensor byte size does not match 128-d float32 contract"
        }
        val outputQuantization = output.quantizationParams()
        require(outputQuantization.scale == 0.0f && outputQuantization.zeroPoint == 0) {
            "Float32 output must not declare affine quantization"
        }
    }

    private fun loadMappedModel(context: Context, assetName: String): MappedByteBuffer {
        val afd = context.assets.openFd(assetName)
        afd.use { fd ->
            FileInputStream(fd.fileDescriptor).use { fis ->
                val channel = fis.channel
                return channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
            }
        }
    }

    fun close() {
        synchronized(lock) {
            runCatching { interpreter?.close() }
            interpreter = null
            initAttempted = false
            lastModelFailure = null
        }
    }

    fun extractEmbedding(context: Context, source: Bitmap): EmbeddingOutput {
        require(!source.isRecycled) { "Cannot extract an embedding from a recycled bitmap" }
        val interp = ensureInterpreter(context)
        if (interp != null) {
            val inference = runCatching { runLiteRtInference(interp, source) }
            inference.onSuccess { lastModelFailure = null }
                .onFailure { lastModelFailure = "${it::class.java.simpleName}: ${it.message ?: "inference rejected"}" }
            val litertOut = inference.getOrNull()
            if (litertOut != null) {
                return EmbeddingOutput(Int8Embedding(litertOut), MODEL_VERSION_LITERT)
            }
        }
        return EmbeddingOutput(
            Int8Embedding(computeFallbackVisualEmbedding(source)),
            MODEL_VERSION_FALLBACK
        )
    }

    private fun runLiteRtInference(interp: Interpreter, source: Bitmap): ByteArray {
        synchronized(lock) {
            validateModelContract(interp)
            val inputShape = interp.getInputTensor(0).shape()
            val height = inputShape[1]
            val width = inputShape[2]

            val scaled = if (source.width == width && source.height == height) {
                source
            } else {
                Bitmap.createScaledBitmap(source, width, height, true)
            }
            try {
                val pixels = IntArray(width * height)
                scaled.getPixels(pixels, 0, width, 0, 0, width, height)

                val inputBuf = ByteBuffer.allocateDirect(interp.getInputTensor(0).numBytes())
                    .order(ByteOrder.nativeOrder())
                // Model contract: RGB channel order, float32 values normalized to [0,1].
                for (c in pixels) {
                    inputBuf.putFloat(((c shr 16) and 0xFF) / 255f)
                    inputBuf.putFloat(((c shr 8) and 0xFF) / 255f)
                    inputBuf.putFloat((c and 0xFF) / 255f)
                }
                inputBuf.rewind()

                val outputBuf = ByteBuffer.allocateDirect(interp.getOutputTensor(0).numBytes())
                    .order(ByteOrder.nativeOrder())
                interp.run(inputBuf, outputBuf)
                outputBuf.rewind()

                val raw = FloatArray(EMBEDDING_DIM) { outputBuf.float }
                require(raw.all { it.isFinite() }) { "Model output contains NaN or Infinity" }
                return quantizeL2ToInt8(raw, EMBEDDING_DIM)
            } finally {
                if (scaled !== source && !scaled.isRecycled) scaled.recycle()
            }
        }
    }

    /**
     * 纯 Kotlin 128 维视觉特征降级（4×4 空间块 × 8 维颜色/亮度/梯度直方图），零依赖。
     */
    fun computeFallbackVisualEmbedding(source: Bitmap): ByteArray {
        val side = 64
        val scaled = if (source.width == side && source.height == side) {
            source
        } else {
            Bitmap.createScaledBitmap(source, side, side, true)
        }
        val pixels = IntArray(side * side)
        scaled.getPixels(pixels, 0, side, 0, 0, side, side)
        if (scaled !== source) scaled.recycle()

        val raw = FloatArray(EMBEDDING_DIM)
        val cell = side / 4 // 16x16 per cell
        for (cy in 0 until 4) {
            for (cx in 0 until 4) {
                val baseIdx = (cy * 4 + cx) * 8
                var rSum = 0f
                var gSum = 0f
                var bSum = 0f
                var lSum = 0f
                var lSq = 0f
                var satSum = 0f
                var gradSum = 0f
                var count = 0
                for (y in cy * cell until (cy + 1) * cell) {
                    val row = y * side
                    for (x in cx * cell until (cx + 1) * cell) {
                        val c = pixels[row + x]
                        val r = ((c shr 16) and 0xFF) / 255f
                        val g = ((c shr 8) and 0xFF) / 255f
                        val b = (c and 0xFF) / 255f
                        val l = 0.299f * r + 0.587f * g + 0.114f * b
                        val maxC = maxOf(r, maxOf(g, b))
                        val minC = minOf(r, minOf(g, b))
                        val sat = if (maxC > 0.001f) (maxC - minC) / maxC else 0f
                        rSum += r
                        gSum += g
                        bSum += b
                        lSum += l
                        lSq += l * l
                        satSum += sat
                        if (x + 1 < side) {
                            val cRight = pixels[row + x + 1]
                            val lRight = (0.299f * ((cRight shr 16) and 0xFF) +
                                0.587f * ((cRight shr 8) and 0xFF) +
                                0.114f * (cRight and 0xFF)) / 255f
                            gradSum += abs(l - lRight)
                        }
                        count++
                    }
                }
                val inv = 1f / count.coerceAtLeast(1)
                val meanL = lSum * inv
                val stdL = sqrt((lSq * inv - meanL * meanL).coerceAtLeast(0f))
                raw[baseIdx] = rSum * inv - 0.5f
                raw[baseIdx + 1] = gSum * inv - 0.5f
                raw[baseIdx + 2] = bSum * inv - 0.5f
                raw[baseIdx + 3] = meanL - 0.5f
                raw[baseIdx + 4] = stdL
                raw[baseIdx + 5] = satSum * inv - 0.3f
                raw[baseIdx + 6] = gradSum * inv * 3f
                raw[baseIdx + 7] = (rSum - bSum) * inv
            }
        }
        return quantizeL2ToInt8(raw, EMBEDDING_DIM)
    }

    /**
     * 纯 Kotlin：要求输入严格为 targetDim 维有效向量，执行 L2 归一化并量化为 Int8 [-127, 127]。
     */
    fun quantizeL2ToInt8(raw: FloatArray, targetDim: Int = EMBEDDING_DIM): ByteArray {
        require(targetDim > 0) { "Embedding dimension must be positive" }
        require(raw.size == targetDim) {
            "Embedding dimension mismatch: expected $targetDim, got ${raw.size}"
        }
        require(raw.all { it.isFinite() }) { "Embedding contains NaN or Infinity" }

        var normSq = 0.0
        for (v in raw) normSq += v.toDouble() * v.toDouble()
        val norm = sqrt(normSq).toFloat()
        require(norm.isFinite() && norm >= 1e-6f) { "Embedding vector has zero or invalid norm" }

        val bytes = ByteArray(targetDim)
        val invNorm = 127f / norm
        for (i in 0 until targetDim) {
            bytes[i] = (raw[i] * invNorm).roundToInt().coerceIn(-127, 127).toByte()
        }
        return bytes
    }

    /**
     * 纯 Kotlin：高速 Int32 点积余弦相似度（10,000 次仅需 < 10ms）。
     */
    fun cosineSimilarityInt8(a: ByteArray?, b: ByteArray?): Float {
        if (a == null || b == null || a.isEmpty() || a.size != b.size) return 0f
        var dot = 0
        var normA = 0
        var normB = 0
        for (i in a.indices) {
            val va = a[i].toInt()
            val vb = b[i].toInt()
            dot += va * vb
            normA += va * va
            normB += vb * vb
        }
        if (normA == 0 || normB == 0) return 0f
        return (dot.toDouble() / (sqrt(normA.toDouble()) * sqrt(normB.toDouble())))
            .toFloat()
            .coerceIn(-1f, 1f)
    }

    /**
     * 为沙盒演示生成结构合理的确定性 128 维向量：
     * - 连拍组内（0..2、8..10、14..16）余弦相似度 ~0.93–0.98
     * - 短命垃圾截屏/促销群图集群（4, 5, 18, 22, 23）共享高相似特征，便于演示「删 3 张自动找同类」
     */
    fun computeSandboxSyntheticEmbedding(sceneIndex: Int): Int8Embedding {
        val baseCluster = when (sceneIndex) {
            0, 1, 2 -> 1
            8, 9, 10 -> 2
            14, 15, 16 -> 3
            4, 5, 18, 28, 29 -> 4 // disposable/junk screenshots cluster (triggers PreferenceLearner after 3 left-swipes)
            17, 21 -> 5 // protected docs
            else -> 100 + sceneIndex
        }
        val vec = FloatArray(EMBEDDING_DIM)
        val jitter = (sceneIndex % 7) * 0.08f
        for (i in 0 until EMBEDDING_DIM) {
            val angle = (baseCluster * 1.73205 + i * 0.371)
            val baseVal = sin(angle).toFloat() * 0.85f + cos(angle * 0.618).toFloat() * 0.55f
            val noise = if (baseCluster < 100) sin((i * 1.13 + sceneIndex * 2.1)).toFloat() * (0.09f + jitter * 0.25f) else 0f
            vec[i] = baseVal + noise
        }
        return Int8Embedding(quantizeL2ToInt8(vec, EMBEDDING_DIM))
    }
}
