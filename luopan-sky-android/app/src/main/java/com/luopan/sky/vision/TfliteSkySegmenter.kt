package com.luopan.sky.vision

import android.content.res.AssetFileDescriptor
import android.graphics.Bitmap
import android.content.Context
import com.luopan.sky.engine.PanoResult
import com.luopan.sky.engine.mapCityscapesClass
import com.luopan.sky.engine.SEG_SKY
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.Closeable
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

class TfliteSkySegmenter(context: Context) : Closeable {
    private val interpreter: Interpreter
    private val inH: Int
    private val inW: Int
    private val inputType: DataType
    private val outputType: DataType
    private val outH: Int
    private val outW: Int
    private val outChannels: Int

    init {
        val afd = context.assets.openFd("sky_seg_cityscapes_uint8.tflite")
        val buffer = mapAsset(afd)
        interpreter = Interpreter(buffer, Interpreter.Options().setNumThreads(2))
        val inShape = interpreter.getInputTensor(0).shape()
        inH = inShape[1]
        inW = inShape[2]
        inputType = interpreter.getInputTensor(0).dataType()
        val outShape = interpreter.getOutputTensor(0).shape()
        outputType = interpreter.getOutputTensor(0).dataType()
        when (outShape.size) {
            3 -> {
                outH = outShape[1]
                outW = outShape[2]
                outChannels = 1
            }
            4 -> {
                outH = outShape[1]
                outW = outShape[2]
                outChannels = outShape[3]
            }
            else -> throw IllegalStateException("Unexpected output rank ${outShape.size}")
        }
    }

    fun segmentPanorama(pano: PanoResult): ByteArray? {
        synchronized(this) {
            return try {
                val scaled = Bitmap.createBitmap(pano.width, pano.height, Bitmap.Config.ARGB_8888)
                scaled.setPixels(pano.argb, 0, pano.width, 0, 0, pano.width, pano.height)
                val inputBmp = Bitmap.createScaledBitmap(scaled, inW, inH, true)
                scaled.recycle()

                val inputBytes = if (inputType == DataType.UINT8) inH * inW * 3 else 4 * inH * inW * 3
                val inputBuf = ByteBuffer.allocateDirect(inputBytes).order(ByteOrder.nativeOrder())
                fillInput(inputBuf, inputBmp)
                inputBmp.recycle()

                val classPlane = runInference(inputBuf)
                val mapped = ByteArray(outH * outW)
                for (i in mapped.indices) {
                    mapped[i] = mapCityscapesClass(classPlane[i])
                }
                val full = nearestResizeSeg(mapped, outW, outH, pano.width, pano.height)
                val covered = pano.coverageMask
                var skyCount = 0
                var covCount = 0
                for (i in full.indices) {
                    if (!covered[i]) continue
                    covCount++
                    if (full[i] == SEG_SKY) skyCount++
                }
                if (covCount > 0 && skyCount.toDouble() / covCount < 0.015) {
                    null
                } else {
                    full
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    override fun close() {
        synchronized(this) {
            interpreter.close()
        }
    }

    private fun fillInput(buf: ByteBuffer, bmp: Bitmap) {
        val pixels = IntArray(inW * inH)
        bmp.getPixels(pixels, 0, inW, 0, 0, inW, inH)
        if (inputType == DataType.UINT8) {
            for (p in pixels) {
                buf.put(((p shr 16) and 0xFF).toByte())
                buf.put(((p shr 8) and 0xFF).toByte())
                buf.put((p and 0xFF).toByte())
            }
        } else {
            for (p in pixels) {
                buf.putFloat(((p shr 16) and 0xFF) / 255f)
                buf.putFloat(((p shr 8) and 0xFF) / 255f)
                buf.putFloat((p and 0xFF) / 255f)
            }
        }
        buf.rewind()
    }

    private fun runInference(inputBuf: ByteBuffer): IntArray {
        val count = outH * outW
        return when {
            outChannels > 1 && (outputType == DataType.FLOAT32 || outputType == DataType.UINT8) -> {
                val bytesPer = if (outputType == DataType.UINT8) 1 else 4
                val outBuf = ByteBuffer.allocateDirect(bytesPer * outH * outW * outChannels).order(ByteOrder.nativeOrder())
                interpreter.run(inputBuf, outBuf)
                outBuf.rewind()
                val plane = IntArray(count)
                for (i in 0 until count) {
                    var bestC = 0
                    var bestV = Float.NEGATIVE_INFINITY
                    for (c in 0 until outChannels) {
                        val v = if (outputType == DataType.UINT8) {
                            (outBuf.get().toInt() and 0xFF).toFloat()
                        } else {
                            outBuf.float
                        }
                        if (v > bestV) {
                            bestV = v
                            bestC = c
                        }
                    }
                    plane[i] = bestC
                }
                plane
            }
            outputType == DataType.INT64 -> {
                val outBuf = ByteBuffer.allocateDirect(8 * count).order(ByteOrder.nativeOrder())
                interpreter.run(inputBuf, outBuf)
                outBuf.rewind()
                IntArray(count) { outBuf.long.toInt() }
            }
            else -> {
                val outBuf = ByteBuffer.allocateDirect(4 * count).order(ByteOrder.nativeOrder())
                interpreter.run(inputBuf, outBuf)
                outBuf.rewind()
                IntArray(count) { outBuf.int }
            }
        }
    }

    private fun nearestResizeSeg(
        src: ByteArray,
        srcW: Int,
        srcH: Int,
        dstW: Int,
        dstH: Int,
    ): ByteArray {
        val out = ByteArray(dstW * dstH)
        for (y in 0 until dstH) {
            val sy = (y * srcH) / dstH
            for (x in 0 until dstW) {
                val sx = (x * srcW) / dstW
                out[y * dstW + x] = src[sy * srcW + sx]
            }
        }
        return out
    }

    private fun mapAsset(afd: AssetFileDescriptor): MappedByteBuffer {
        FileInputStream(afd.fileDescriptor).use { fis ->
            val channel = fis.channel
            return channel.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.declaredLength)
        }
    }

    companion object {
        @Volatile
        private var shared: TfliteSkySegmenter? = null

        fun getShared(context: Context): TfliteSkySegmenter {
            val app = context.applicationContext
            shared?.let { return it }
            synchronized(TfliteSkySegmenter::class.java) {
                shared?.let { return it }
                return TfliteSkySegmenter(app).also { shared = it }
            }
        }
    }
}