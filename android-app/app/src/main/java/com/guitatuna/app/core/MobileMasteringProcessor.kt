package com.guitatuna.app.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh

/**
 * 手机外放 & 耳机双通路母带总线处理器（48kHz 纯 Kotlin，零 Android 依赖）：
 * - Stage A：心理声学低音谐波激励（MaxxBass 原理，为手机小扬声器补足 165-460Hz 低音听感）+ 75Hz 扬声器保护高通；
 * - Stage B：4 通道正交 Hadamard FDN 立体声木质房间混响（互质延迟线 + 独立高频阻尼，消除铁皮梳状染色）；
 * - Stage C：总线胶合压缩器（2.5:1 柔和胶合）+ C1 平滑软膝限制器。
 */
class MobileMasteringProcessor(private val sampleRate: Int = 48000) {

    @Volatile
    var speakerOptimizationEnabled: Boolean = true

    // Stage A 状态（低频提取 + 非对称激励 + 带通提取谐波 + 75Hz 外放保护高通）
    private var lp1State = 0f
    private var lp2State = 0f
    private var excHpState = 0f
    private var excHpPrevIn = 0f
    private var excLpState = 0f

    private var spkHpStateL = 0f
    private var spkHpPrevL = 0f
    private var spkHpStateR = 0f
    private var spkHpPrevR = 0f

    // Stage B：4 通道 Hadamard FDN（互质长度，48kHz 下约 23.5ms / 31.0ms / 40.3ms / 50.2ms）
    private val fdnLengths = intArrayOf(
        max(64, (1129 * sampleRate) / 48000),
        max(64, (1487 * sampleRate) / 48000),
        max(64, (1933 * sampleRate) / 48000),
        max(64, (2411 * sampleRate) / 48000)
    )
    private val fdnBuffers = Array(4) { idx -> FloatArray(fdnLengths[idx]) }
    private val fdnPos = IntArray(4)
    private val fdnDamp = FloatArray(4)

    // Stage C：总线胶合压缩器包络
    private var compEnv = 0f
    private val compAttack = (1.0f - exp(-1.0 / (0.008 * sampleRate))).toFloat()
    private val compRelease = (1.0f - exp(-1.0 / (0.120 * sampleRate))).toFloat()

    // 滤波器系数
    private val bassLpCoeff = (1.0 - exp(-2.0 * PI * 150.0 / sampleRate)).toFloat()
    private val excHpCoeff = (1.0 / (1.0 + 2.0 * PI * 165.0 / sampleRate)).toFloat()
    private val excLpCoeff = (1.0 - exp(-2.0 * PI * 460.0 / sampleRate)).toFloat()
    private val spkHpCoeff = (1.0 / (1.0 + 2.0 * PI * 75.0 / sampleRate)).toFloat()

    companion object {
        /**
         * C1 连续平滑母带级软膝限制器：|x| <= 0.72 线性无失真，超出部分平滑收敛至 0.985
         */
        fun smoothMasterLimit(x: Float): Float {
            val ax = abs(x)
            if (ax <= 0.72f) return x
            val compressed = 0.72f + 0.265f * tanh((ax - 0.72f) / 0.265f)
            return if (x >= 0f) compressed else -compressed
        }
    }

    fun reset() {
        lp1State = 0f
        lp2State = 0f
        excHpState = 0f
        excHpPrevIn = 0f
        excLpState = 0f
        spkHpStateL = 0f
        spkHpPrevL = 0f
        spkHpStateR = 0f
        spkHpPrevR = 0f
        for (c in 0 until 4) {
            fdnBuffers[c].fill(0f)
            fdnPos[c] = 0
            fdnDamp[c] = 0f
        }
        compEnv = 0f
    }

    fun isTailQuiet(): Boolean {
        var energy = 0f
        for (c in 0 until 4) {
            energy += abs(fdnDamp[c])
        }
        return energy < 2e-5f && compEnv < 1e-4f
    }

    fun processBlock(mixL: FloatArray, mixR: FloatArray, frameCount: Int) {
        val count = min(frameCount, min(mixL.size, mixR.size))
        if (count <= 0) return

        val spkMode = speakerOptimizationEnabled
        val headroom = 0.68f
        val fdnFeedback = 0.34f
        val dampAlpha = 0.30f
        val wetGain = if (spkMode) 0.14f else 0.18f

        for (i in 0 until count) {
            var dryL = mixL[i] * headroom
            var dryR = mixR[i] * headroom

            // Stage A：手机外放心理声学低音谐波激励 + 75Hz 保护高通
            if (spkMode) {
                val mono = 0.5f * (dryL + dryR)
                lp1State += bassLpCoeff * (mono - lp1State)
                lp2State += bassLpCoeff * (lp1State - lp2State)

                val driven = tanh(lp2State * 2.4f) + 0.35f * lp2State * lp2State
                val hp = excHpCoeff * (excHpState + driven - excHpPrevIn)
                excHpPrevIn = driven
                excHpState = hp
                excLpState += excLpCoeff * (hp - excLpState)

                val spkL = spkHpCoeff * (spkHpStateL + dryL - spkHpPrevL)
                spkHpPrevL = dryL
                spkHpStateL = spkL

                val spkR = spkHpCoeff * (spkHpStateR + dryR - spkHpPrevR)
                spkHpPrevR = dryR
                spkHpStateR = spkR

                val harmonicLift = excLpState * 0.28f
                dryL = spkL + harmonicLift
                dryR = spkR + harmonicLift
            }

            // Stage B：4 通道 Hadamard FDN 立体声房间混响
            val d0 = fdnBuffers[0][fdnPos[0]]
            val d1 = fdnBuffers[1][fdnPos[1]]
            val d2 = fdnBuffers[2][fdnPos[2]]
            val d3 = fdnBuffers[3][fdnPos[3]]

            fdnDamp[0] += dampAlpha * (d0 - fdnDamp[0])
            fdnDamp[1] += dampAlpha * (d1 - fdnDamp[1])
            fdnDamp[2] += dampAlpha * (d2 - fdnDamp[2])
            fdnDamp[3] += dampAlpha * (d3 - fdnDamp[3])

            val x0 = fdnDamp[0]
            val x1 = fdnDamp[1]
            val x2 = fdnDamp[2]
            val x3 = fdnDamp[3]

            // 正交 4x4 Hadamard 矩阵 (1/2 * H4)
            val h0 = 0.5f * (x0 + x1 + x2 + x3)
            val h1 = 0.5f * (x0 - x1 + x2 - x3)
            val h2 = 0.5f * (x0 + x1 - x2 - x3)
            val h3 = 0.5f * (x0 - x1 - x2 + x3)

            fdnBuffers[0][fdnPos[0]] = dryL * 0.65f + dryR * 0.35f + h0 * fdnFeedback
            fdnBuffers[1][fdnPos[1]] = dryR * 0.65f + dryL * 0.35f + h1 * fdnFeedback
            fdnBuffers[2][fdnPos[2]] = dryL * 0.50f - dryR * 0.25f + h2 * fdnFeedback
            fdnBuffers[3][fdnPos[3]] = dryR * 0.50f - dryL * 0.25f + h3 * fdnFeedback

            for (c in 0 until 4) {
                var p = fdnPos[c] + 1
                if (p >= fdnLengths[c]) p = 0
                fdnPos[c] = p
            }

            val wetL = (x0 + x2) * wetGain
            val wetR = (x1 + x3) * wetGain

            var sumL = dryL + wetL
            var sumR = dryR + wetR

            // Stage C：总线胶合压缩器 (Threshold=0.52, Ratio=2.5:1, Makeup=1.12)
            val peak = max(abs(sumL), abs(sumR))
            val coeff = if (peak > compEnv) compAttack else compRelease
            compEnv += coeff * (peak - compEnv)

            val compGain = if (compEnv > 0.52f) {
                val over = compEnv - 0.52f
                val target = 0.52f + over / 2.5f
                (target / compEnv) * 1.12f
            } else {
                1.12f
            }

            sumL *= compGain
            sumR *= compGain

            mixL[i] = smoothMasterLimit(sumL)
            mixR[i] = smoothMasterLimit(sumR)
        }
    }
}
