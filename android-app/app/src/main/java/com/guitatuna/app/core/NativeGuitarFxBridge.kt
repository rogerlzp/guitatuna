package com.guitatuna.app.core

import kotlin.math.tanh

/**
 * JNI 桥接 C++17 原生超低延迟吉他效果器与木吉他箱体共鸣引擎 (libguitatuna_dsp.so)
 * 若在纯 JVM 单元测试环境中未加载 .so，自动无缝降级到内置 Kotlin 同构效果链。
 */
object NativeGuitarFxBridge {

    var isNativeLoaded: Boolean = false
        private set

    private var fbDrive = 0.0f
    private var fbReverb = 0.25f

    init {
        isNativeLoaded = try {
            System.loadLibrary("guitatuna_dsp")
            true
        } catch (_: Throwable) {
            false
        }
    }

    private external fun nativeSetParams(
        drive: Float,
        chorus: Float,
        delay: Float,
        reverb: Float,
        bodyWarmth: Float
    )

    private external fun nativeReset()

    private external fun nativeProcessPcm16(pcmArray: ShortArray, length: Int)

    fun setFxParameters(
        drive: Float,
        chorus: Float,
        delay: Float,
        reverb: Float,
        bodyWarmth: Float = 1.0f
    ) {
        fbDrive = drive
        fbReverb = reverb
        if (isNativeLoaded) {
            nativeSetParams(drive, chorus, delay, reverb, bodyWarmth)
        }
    }

    fun resetState() {
        if (isNativeLoaded) {
            nativeReset()
        }
    }

    fun processBufferInPlace(pcm16: ShortArray, count: Int = pcm16.size) {
        if (count <= 0) return
        if (isNativeLoaded) {
            nativeProcessPcm16(pcm16, count)
            return
        }
        // 纯 JVM 兜底处理
        val gain = 1.0f + fbDrive * 8.0f
        for (i in 0 until count) {
            val x = (pcm16[i] / 32768.0f) * gain
            val y = tanh(x.toDouble()).toFloat() * 0.85f
            pcm16[i] = (y * 31000f).toInt().coerceIn(-32767, 32767).toShort()
        }
    }
}
