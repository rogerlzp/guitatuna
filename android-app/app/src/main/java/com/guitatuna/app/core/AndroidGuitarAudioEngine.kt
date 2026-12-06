package com.guitatuna.app.core

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

/**
 * v3.1 Studio 级 48kHz 原生立体声混合木吉他音源 + 6弦独立互斥消音 + 母带级软限幅混音引擎
 *
 * 对标头部产品 (Ample Guitar / Guitar Pro RSE / Ultimate Guitar) 核心升级：
 *   1. 彻底根除沙哑破音：采用 48000Hz 原生双声道立体声 + 充裕抗抖动缓冲 + C1 连续平滑 tanh 母带限制器，
 *      消除旧版限幅公式在 >1.0 处的断崖折叠失真与 44.1kHz 单声道欠载颗粒声。
 *   2. 零底噪谐波模态波表 + 频率自适应物理波导混合合成：抛弃粗糙白噪声与折线锯齿激励，
 *      以受限带宽真实拨弦傅里叶谐波分布 + 琴弦刚度微色散初相 + 4 档 Round-Robin 触弦位置轮循驱动波导，
 *      音色温润清透、无任何铁丝毛刺与静电底噪。
 *   3. 真实 6 弦独立通道互斥消音 (Per-String Monophonic Choke)：同一根弦换品发音时旧音在 14ms 内自然包络止音，
 *      彻底告别多音无限叠加导致的浑浊发糊；专设温暖指弹贝斯通道 (Channel 7)。
 *   4. 真实扫弦动力学 (Strum Humanization) 与相位积分滤波原声鼓组：区分下扫 ↓ 全弦加速与上挑 ↑ 高音弦轻扫，
 *      底鼓采用严格瞬时相位积分，军鼓/踩镲经二阶双二阶带通/高通滤波，干净利落。
 *   5. 立体声声场摆位与阻尼板式空间混响：主音、扫弦吉他、贝斯、踩镲自然分布于立体声场，配低通阻尼双互质延迟空间尾音。
 */
class AndroidGuitarAudioEngine {

    private class StereoVoice(
        val pcmMono: FloatArray,
        val pan: Float,
        val stringChannel: Int, // 0=不互斥(鼓/提示音), 1..6=吉他1~6弦, 7=贝斯弦, 8..11=主音轮循轨
        var cursor: Int = 0,
        var isChoking: Boolean = false,
        var chokeGain: Float = 1.0f
    ) {
        val gainL: Float
        val gainR: Float

        init {
            val clampedPan = pan.coerceIn(-1.0f, 1.0f)
            val angle = (PI * 0.25 * (1.0 + clampedPan)).toFloat()
            gainL = cos(angle.toDouble()).toFloat()
            gainR = sin(angle.toDouble()).toFloat()
        }
    }

    private val voiceQueue = ConcurrentLinkedQueue<StereoVoice>()
    private val sampleRate = 48000
    private val roundRobinCounter = AtomicInteger(0)

    @Volatile
    private var stopAllRequested = false

    @Volatile
    private var mixerRunning = false
    private var mixerThread: Thread? = null

    @Volatile
    private var isRecording = false
    private var recordThread: Thread? = null

    @Volatile
    private var recordedTakePcm: ShortArray? = null

    @Volatile
    private var recordedTakeSampleRate: Int = 48000

    init {
        startPersistentStereoMixer()
    }

    fun hasRecordedTake(): Boolean = (recordedTakePcm?.size ?: 0) > 1024

    fun getRecordedDurationSec(): Double {
        val len = recordedTakePcm?.size ?: 0
        val sr = recordedTakeSampleRate.coerceAtLeast(8000)
        return ((len.toDouble() / sr) * 10.0).roundToInt() / 10.0
    }

    fun allNotesOff() {
        stopAllRequested = true
    }

    companion object {
        /**
         * C1 连续平滑母带级软膝限制器 (Smooth Mastering Limiter)：
         * |x| <= 0.72 时 100% 线性无失真；超出部分按连续可导 tanh 柔和收敛至 0.985，绝不折叠破音！
         */
        fun smoothMasterLimit(x: Float): Float {
            val ax = abs(x)
            if (ax <= 0.72f) return x
            val compressed = 0.72f + 0.265f * tanh((ax - 0.72f) / 0.265f)
            return if (x >= 0f) compressed else -compressed
        }
    }

    private fun startPersistentStereoMixer() {
        if (mixerRunning) return
        mixerRunning = true
        mixerThread = Thread({
            val minBufBytes = max(
                4096,
                AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
            )
            // 预留 4 倍硬件环形缓冲 (约 80ms 容量)，配合 512 帧小分块写入，兼顾 ~10ms 极速响应与零欠载破音！
            val targetBufBytes = max(16384, minBufBytes * 4)

            val track = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(targetBufBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            } catch (_: Throwable) {
                @Suppress("DEPRECATION")
                AudioTrack(
                    AudioManager.STREAM_MUSIC,
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    targetBufBytes,
                    AudioTrack.MODE_STREAM
                )
            }

            val blockFrames = 512
            val mixL = FloatArray(blockFrames)
            val mixR = FloatArray(blockFrames)
            val outInterleaved = ShortArray(blockFrames * 2)
            val activeVoices = ArrayList<StereoVoice>(32)

            // 互质双通道低通阻尼温暖板式空间早期反射 (L=33.5ms, R=44.0ms, 2.2kHz 暖阻尼)，彻底消除铁皮管梳状声
            val revBufL = FloatArray(1607)
            val revBufR = FloatArray(2111)
            var revPosL = 0
            var revPosR = 0
            var dampStateL = 0f
            var dampStateR = 0f

            // 14ms 同弦平滑止音衰减步长 (672 samples @ 48kHz)
            val chokeStep = 1.0f / 672.0f

            try {
                track.play()
                while (mixerRunning) {
                    if (stopAllRequested) {
                        stopAllRequested = false
                        for (v in activeVoices) v.isChoking = true
                    }

                    while (true) {
                        val incoming = voiceQueue.poll() ?: break
                        // 同弦互斥消音 (Same-String Choke)：同一根物理琴弦弹响新音时，平滑止住该弦残余旧音
                        if (incoming.stringChannel > 0) {
                            for (existing in activeVoices) {
                                if (existing.stringChannel == incoming.stringChannel) {
                                    existing.isChoking = true
                                }
                            }
                        }
                        if (activeVoices.size >= 32) {
                            activeVoices[0].isChoking = true
                            if (activeVoices.size >= 40) activeVoices.removeAt(0)
                        }
                        activeVoices.add(incoming)
                    }

                    if (activeVoices.isEmpty() && abs(dampStateL) < 1e-5f && abs(dampStateR) < 1e-5f) {
                        outInterleaved.fill(0)
                        track.write(outInterleaved, 0, outInterleaved.size)
                        continue
                    }

                    mixL.fill(0f)
                    mixR.fill(0f)

                    val iter = activeVoices.iterator()
                    while (iter.hasNext()) {
                        val v = iter.next()
                        val rem = v.pcmMono.size - v.cursor
                        val count = min(blockFrames, rem)
                        for (i in 0 until count) {
                            var s = v.pcmMono[v.cursor + i]
                            if (v.isChoking) {
                                v.chokeGain = max(0f, v.chokeGain - chokeStep)
                                s *= v.chokeGain
                            }
                            mixL[i] += s * v.gainL
                            mixR[i] += s * v.gainR
                        }
                        v.cursor += count
                        if (v.cursor >= v.pcmMono.size || (v.isChoking && v.chokeGain <= 0.0001f)) {
                            iter.remove()
                        }
                    }

                    // 母带预留动态余量 + 交叉阻尼立体声空间感 + C1 平滑软限制输出
                    val masterHeadroom = 0.68f
                    for (i in 0 until blockFrames) {
                        val dryL = mixL[i] * masterHeadroom
                        val dryR = mixR[i] * masterHeadroom

                        val tapL = revBufL[revPosL]
                        val tapR = revBufR[revPosR]
                        dampStateL += 0.25f * (tapL - dampStateL)
                        dampStateR += 0.25f * (tapR - dampStateR)

                        revBufL[revPosL] = dryR * 0.5f + dampStateL * 0.15f
                        revBufR[revPosR] = dryL * 0.5f + dampStateR * 0.15f
                        if (++revPosL >= revBufL.size) revPosL = 0
                        if (++revPosR >= revBufR.size) revPosR = 0

                        val outL = smoothMasterLimit(dryL + dampStateL * 0.10f)
                        val outR = smoothMasterLimit(dryR + dampStateR * 0.10f)

                        outInterleaved[i * 2] = (outL * 32200f).roundToInt().coerceIn(-32767, 32767).toShort()
                        outInterleaved[i * 2 + 1] = (outR * 32200f).roundToInt().coerceIn(-32767, 32767).toShort()
                    }

                    track.write(outInterleaved, 0, outInterleaved.size)
                }
            } catch (_: Throwable) {
            } finally {
                try {
                    track.stop()
                } catch (_: Throwable) {
                }
                track.release()
            }
        }, "GuitaTuna-StereoMasterMixer").apply {
            priority = Thread.MAX_PRIORITY
            isDaemon = true
            start()
        }
    }

    private fun enqueueVoice(samples: FloatArray, pan: Float = 0.0f, stringChannel: Int = 0) {
        if (!mixerRunning) startPersistentStereoMixer()
        voiceQueue.offer(StereoVoice(samples, pan, stringChannel))
    }

    /**
     * 双二阶 Biquad 原地滤波器辅助函数 (Peaking / Bandpass / Highpass / Lowpass)
     */
    private fun runBiquadInPlace(
        buf: FloatArray,
        b0: Float, b1: Float, b2: Float,
        a1: Float, a2: Float
    ) {
        var z1 = 0f
        var z2 = 0f
        for (i in buf.indices) {
            val x = buf[i]
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            buf[i] = y
        }
    }

    private fun applyPeakingEq(buf: FloatArray, freqHz: Double, q: Double, gainDb: Double) {
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freqHz / sampleRate
        val alpha = sin(w0) / (2.0 * q)
        val cosw = cos(w0)
        val a0 = 1.0 + alpha / a
        runBiquadInPlace(
            buf,
            ((1.0 + alpha * a) / a0).toFloat(),
            ((-2.0 * cosw) / a0).toFloat(),
            ((1.0 - alpha * a) / a0).toFloat(),
            ((-2.0 * cosw) / a0).toFloat(),
            ((1.0 - alpha / a) / a0).toFloat()
        )
    }

    private fun applyBandPass(buf: FloatArray, freqHz: Double, q: Double) {
        val w0 = 2.0 * PI * freqHz / sampleRate
        val alpha = sin(w0) / (2.0 * q)
        val cosw = cos(w0)
        val a0 = 1.0 + alpha
        runBiquadInPlace(
            buf,
            (alpha / a0).toFloat(),
            0f,
            (-alpha / a0).toFloat(),
            ((-2.0 * cosw) / a0).toFloat(),
            ((1.0 - alpha) / a0).toFloat()
        )
    }

    private fun applyHighPass(buf: FloatArray, freqHz: Double, q: Double = 0.707) {
        val w0 = 2.0 * PI * freqHz / sampleRate
        val alpha = sin(w0) / (2.0 * q)
        val cosw = cos(w0)
        val a0 = 1.0 + alpha
        val b0 = (1.0 + cosw) * 0.5 / a0
        val b1 = -(1.0 + cosw) / a0
        val b2 = (1.0 + cosw) * 0.5 / a0
        runBiquadInPlace(
            buf,
            b0.toFloat(), b1.toFloat(), b2.toFloat(),
            ((-2.0 * cosw) / a0).toFloat(),
            ((1.0 - alpha) / a0).toFloat()
        )
    }

    /**
     * Martin D-28 风格三段式木吉他腔体共鸣滤波 + 增益补偿：
     *   1. 98Hz 音孔亥姆霍兹空气腔低频支撑 (+3.2dB)
     *   2. 218Hz 云杉面板温暖木质感 (+2.6dB)
     *   3. 690Hz 鼻音盒式共鸣削减 (-2.2dB)，让声音通透不闷不刺耳
     */
    private fun applyDreadnoughtBodyIr(buf: FloatArray) {
        applyPeakingEq(buf, 98.0, 2.0, 3.2)
        applyPeakingEq(buf, 218.0, 1.7, 2.6)
        applyPeakingEq(buf, 690.0, 1.5, -2.2)
        for (i in buf.indices) {
            buf[i] *= 0.76f
        }
    }

    /**
     * 核心混合木吉他琴弦合成器：
     * 受限带宽真实拨弦谐波模态波表 (Zero-Hiss Harmonic-Modal Wavetable) + Round-Robin 触弦轮循 + 频率自适应阻尼波导
     */
    private fun synthesizeStudioAcousticString(
        freqHz: Double,
        durationSec: Double,
        gain: Double,
        toneWarmth: Double = 0.24, // 越低越清亮 (指弹高音 0.19, 民谣扫弦 0.25, 温暖指腹 0.34)
        isBass: Boolean = false
    ): FloatArray {
        val rr = roundRobinCounter.getAndIncrement() and 3
        val pickBetas = doubleArrayOf(0.145, 0.178, 0.210, 0.162)
        val detuneCents = doubleArrayOf(-0.6, 0.5, -0.3, 0.7)
        val velHuman = doubleArrayOf(1.00, 0.96, 1.03, 0.98)

        val beta = if (isBass) 0.24 else pickBetas[rr]
        val fActual = freqHz.coerceIn(30.0, 1900.0) * 2.0.pow(detuneCents[rr] / 1200.0)
        val total = max(512, (sampleRate * durationSec).toInt())

        val exactPeriod = sampleRate / fActual
        val period = max(4, exactPeriod.roundToInt())

        // 严格低于奈奎斯特频率的拨弦物理傅里叶谐波初态 + 钢弦刚度微色散初相（零白噪毛刺！）
        val maxHarmonic = min(if (isBass) 12 else 26, ((sampleRate * 0.40) / fActual).toInt().coerceAtLeast(1))
        val rollPower = if (isBass) 2.15 else 1.68
        val fingerSoftness = if (isBass) 0.040 else 0.011

        val ring = FloatArray(period)
        for (k in 1..maxHarmonic) {
            val amp = (sin(k * PI * beta) / k.toDouble().pow(rollPower)) * exp(-fingerSoftness * k * k)
            val dispersionPhase = 0.13 * k * k + rr * 0.37
            for (n in 0 until period) {
                ring[n] += (amp * sin((2.0 * PI * k * n) / period + dispersionPhase)).toFloat()
            }
        }

        // 去直流并归一化波表峰值，保证不同音高音量均匀饱满
        var mean = 0f
        for (v in ring) mean += v
        mean /= period
        var peak = 1e-5f
        for (n in 0 until period) {
            ring[n] -= mean
            val av = abs(ring[n])
            if (av > peak) peak = av
        }
        val normScale = 0.92f / peak
        for (n in 0 until period) ring[n] *= normScale

        // 频率自适应延音衰减因子：高音弦不再秒死，低音弦浑厚有度
        val targetTauSec = if (isBass) 1.55 else (1.45 - ((fActual - 80.0) / 900.0).coerceIn(0.0, 0.55))
        val loopDecay = exp(-1.0 / max(15.0, targetTauSec * fActual)).toFloat().coerceIn(0.985f, 0.9996f)
        val lpAlpha = toneWarmth.coerceIn(0.12, 0.48).toFloat()
        val lpOneMinus = 1.0f - lpAlpha

        val out = FloatArray(total)
        val finalGain = (gain * velHuman[rr]).toFloat()
        val attackSamples = 72 // 1.5ms 余弦柔化起音消除咔哒声
        val releaseSamples = min(1400, total / 5)
        val releaseStart = total - releaseSamples

        var p = 0
        for (i in 0 until total) {
            // 极轻微真实的木质面板触弦瞬态 (Wood Thump 165Hz + Warm Nail Touch 1950Hz)，完全不含粗糙白噪
            val transient = if (i < 190) {
                val woodTap = exp(-i / 52.0) * sin(2.0 * PI * 165.0 * i / sampleRate) * (if (isBass) 0.10 else 0.065)
                val nailTouch = if (isBass) 0.0 else exp(-i / 30.0) * sin(2.0 * PI * 1920.0 * i / sampleRate) * 0.032
                (woodTap + nailTouch).toFloat()
            } else 0f

            var env = 1.0f
            if (i < attackSamples) {
                env = (0.5 * (1.0 - cos(PI * i / attackSamples))).toFloat()
            } else if (i >= releaseStart) {
                val relPos = (i - releaseStart).toDouble() / releaseSamples
                env = (0.5 * (1.0 + cos(PI * relPos))).toFloat()
            }

            out[i] = (ring[p] + transient) * finalGain * env

            val nxt = (p + 1) % period
            ring[p] = loopDecay * (lpOneMinus * ring[p] + lpAlpha * ring[nxt])
            p = nxt
        }

        if (!isBass) {
            applyDreadnoughtBodyIr(out)
        } else {
            applyPeakingEq(out, 88.0, 1.5, 3.0)
        }
        return out
    }

    private fun inferGuitarStringChannel(midi: Int): Int {
        return when {
            midi < 45 -> 6
            midi < 50 -> 5
            midi < 55 -> 4
            midi < 59 -> 3
            midi < 64 -> 2
            else -> 1
        }
    }

    fun pluckFrequency(
        freqHz: Double,
        durationSec: Double = 1.55,
        gain: Double = 0.42,
        brightness: Double = 0.995
    ) {
        val warmth = (1.0 - brightness).coerceIn(0.002, 0.02) * 28.0
        val samples = synthesizeStudioAcousticString(freqHz, durationSec, gain, warmth.coerceIn(0.18, 0.30), false)
        val approxMidi = (69.0 + 12.0 * (kotlin.math.ln(freqHz.coerceAtLeast(30.0) / 440.0) / kotlin.math.ln(2.0))).roundToInt()
        val strCh = inferGuitarStringChannel(approxMidi)
        val pan = (-0.18f + (6 - strCh) * 0.06f).coerceIn(-0.25f, 0.25f)
        enqueueVoice(samples, pan, strCh)
    }

    fun pluckMidi(midi: Int, durationSec: Double = 1.55, gain: Double = 0.38) {
        val hz = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
        val strCh = inferGuitarStringChannel(midi)
        val warmth = if (midi < 48) 0.27 else if (midi < 60) 0.23 else 0.19
        val pan = (-0.20f + (6 - strCh) * 0.07f).coerceIn(-0.25f, 0.22f)
        enqueueVoice(synthesizeStudioAcousticString(hz, durationSec, gain, warmth, false), pan, strCh)
    }

    /**
     * 主旋律独奏吉他声部：声像略偏右侧 (+0.18)，音色清亮歌唱感强，4 通道轮循避免主旋律快速连音截断
     */
    fun pluckLeadMidi(midi: Int, durationSec: Double = 1.15, gain: Double = 0.36) {
        val hz = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
        val leadCh = 8 + (midi and 3)
        enqueueVoice(synthesizeStudioAcousticString(hz, durationSec, gain, 0.18, false), 0.18f, leadCh)
    }

    /**
     * 独立温暖指弹原声/电贝斯声部：居中稳固锚定低频，Channel 7 单音自动止音干净不糊
     */
    fun playBassMidi(midi: Int, durationSec: Double = 1.25, gain: Double = 0.36) {
        val hz = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
        enqueueVoice(synthesizeStudioAcousticString(hz, durationSec, gain, 0.38, true), 0.0f, 7)
    }

    /**
     * 对标 Ample Guitar Strummer 的人性化扫弦动力学引擎：
     *   - 下扫 (↓, upstroke=false)：从低音弦扫向高音弦，弦间时差由 18ms 渐快至 11ms，根音饱满、高音柔和不刺耳；
     *   - 上挑 (↑, upstroke=true)：聚焦高音 3~4 根弦从 1 弦挑向 4 弦，时差 10ms，力度自动减轻 28% 且音色更轻快；
     *   - 每根弦进入各自独立的 1~6 弦通道触发 14ms 同弦旧音互斥止音，并自带 XY 双麦立体声宽度！
     */
    fun strumMidiNotes(midis: List<Int>, gain: Double = 0.28, upstroke: Boolean = false) {
        if (midis.isEmpty()) return
        val sortedLowToHigh = midis.sorted()
        val notesToPlay = if (upstroke) {
            sortedLowToHigh.takeLast(min(4, sortedLowToHigh.size)).reversed()
        } else {
            sortedLowToHigh
        }

        var delayAccSec = 0.0
        notesToPlay.forEachIndexed { idx, midi ->
            val hz = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
            val strCh = if (upstroke) (idx + 1).coerceIn(1, 6) else (6 - idx).coerceIn(1, 6)

            val noteGain = if (upstroke) {
                gain * 0.72 * (1.0 - idx * 0.05)
            } else {
                val curve = when (idx) {
                    0 -> 1.04 // 根音扎实饱满
                    notesToPlay.lastIndex -> 0.84 // 1弦柔化防刺耳
                    else -> 0.92
                }
                gain * curve
            }

            val warmth = if (upstroke) 0.20 else (0.26 - idx * 0.012).coerceIn(0.19, 0.28)
            val rawNote = synthesizeStudioAcousticString(hz, 1.55, noteGain, warmth, false)

            val offsetSamples = (delayAccSec * sampleRate).toInt()
            val delayedBuf = if (offsetSamples > 0) {
                FloatArray(offsetSamples + rawNote.size).also { dst ->
                    System.arraycopy(rawNote, 0, dst, offsetSamples, rawNote.size)
                }
            } else rawNote

            // 模拟琴桥+音孔 XY 立体声拾音：低音弦略偏左 (-0.26)，高音弦居中偏右 (+0.06)
            val pan = (-0.26f + (6 - strCh) * 0.064f).coerceIn(-0.28f, 0.10f)
            enqueueVoice(delayedBuf, pan, strCh)

            delayAccSec += if (upstroke) 0.010 else (0.018 - idx * 0.0014).coerceAtLeast(0.010)
        }
    }

    /**
     * 试听一段经过 C++17 NDK 效果器实时渲染的吉他 Riff（48kHz 高清无拉链噪声版本）
     */
    fun auditionCppFxRiff() {
        val riffMidis = listOf(40, 47, 52, 55, 59, 64, 67, 64) // Em9 acoustic-electric riff
        val totalSec = 2.7
        val total = (sampleRate * totalSec).toInt()
        val floatMix = FloatArray(total)

        riffMidis.forEachIndexed { idx, m ->
            val hz = 440.0 * 2.0.pow((m - 69.0) / 12.0)
            val noteBuf = synthesizeStudioAcousticString(hz, 1.25, 0.36, 0.21, false)
            val offset = (idx * 0.24 * sampleRate).toInt()
            val len = min(noteBuf.size, total - offset)
            for (k in 0 until len) floatMix[offset + k] += noteBuf[k]
        }

        val pcm16 = ShortArray(total) { i ->
            (smoothMasterLimit(floatMix[i]) * 26000f).roundToInt().coerceIn(-32767, 32767).toShort()
        }
        NativeGuitarFxBridge.processBufferInPlace(pcm16, pcm16.size)
        val processedFloat = FloatArray(total) { i -> pcm16[i] / 32768.0f }
        enqueueVoice(processedFloat, 0.0f, 0)
    }

    fun playSuccessChime() {
        val len = (sampleRate * 0.36).toInt()
        val out = FloatArray(len)
        for (i in 0 until len) {
            val t = i.toDouble() / sampleRate
            val att = if (i < 64) 0.5 * (1.0 - cos(PI * i / 64.0)) else 1.0
            val env1 = exp(-t * 12.0)
            val env2 = if (t > 0.055) exp(-(t - 0.055) * 10.5) else 0.0
            val sample = att * (0.24 * env1 * sin(2 * PI * 880.0 * t) +
                0.22 * env2 * sin(2 * PI * 1318.5 * t))
            out[i] = sample.toFloat()
        }
        enqueueVoice(out, 0.0f, 0)
    }

    /**
     * 录音棚级无毛刺原声鼓组与木鱼节拍器：
     *   - Kick：真实瞬时相位累加积分 (Phase Integration)，浑厚干净无负频反转杂音；
     *   - Snare：双模态木腔共鸣 + 二阶双二阶带通滤波响弦 (1850Hz)，彻底滤除刺耳白噪；
     *   - HiHat：6500Hz 二阶高通丝滑铜镲泛音，轻巧不抢戏；
     *   - Accent/Click：红木梆子圆润起音节拍声。
     */
    fun playDrumHit(type: String = "click") {
        when (type) {
            "kick" -> {
                val len = (sampleRate * 0.17).toInt()
                val out = FloatArray(len)
                var phase = 0.0
                var clickLp = 0.0
                for (i in 0 until len) {
                    val t = i.toDouble() / sampleRate
                    val instFreq = 46.0 + 118.0 * exp(-t * 34.0)
                    phase += (2.0 * PI * instFreq) / sampleRate
                    val sub = exp(-t * 17.0) * sin(phase) * 0.52
                    // 毡槌柔和低频敲击瞬态 (经一阶低通平滑)
                    val rawTap = exp(-t * 110.0) * sin(2.0 * PI * 320.0 * t) * 0.18
                    clickLp += 0.25 * (rawTap - clickLp)
                    val att = if (i < 32) i / 32.0 else 1.0
                    out[i] = ((sub + clickLp) * att).toFloat()
                }
                enqueueVoice(out, 0.0f, 0)
            }
            "snare" -> {
                val len = (sampleRate * 0.145).toInt()
                val wireNoise = FloatArray(len) { i ->
                    val t = i.toDouble() / sampleRate
                    (exp(-t * 24.0) * Random.nextDouble(-1.0, 1.0) * 0.34).toFloat()
                }
                // 二阶带通滤波 (1950Hz, Q=1.15) 将粗糙白噪转化为真实军鼓/箱鼓沙响弦质感！
                applyBandPass(wireNoise, 1950.0, 1.15)

                var phase1 = 0.0
                var phase2 = 0.0
                for (i in 0 until len) {
                    val t = i.toDouble() / sampleRate
                    val f1 = 182.0 + 45.0 * exp(-t * 45.0)
                    phase1 += (2.0 * PI * f1) / sampleRate
                    phase2 += (2.0 * PI * 318.0) / sampleRate
                    val shell = exp(-t * 26.0) * (0.26 * sin(phase1) + 0.10 * sin(phase2))
                    val att = if (i < 24) i / 24.0 else 1.0
                    wireNoise[i] = ((shell + wireNoise[i]) * att).toFloat()
                }
                enqueueVoice(wireNoise, -0.05f, 0)
            }
            "accent", "click" -> {
                val isAccent = type == "accent"
                val len = (sampleRate * 0.075).toInt()
                val baseF = if (isAccent) 1046.5 else 784.0
                val out = FloatArray(len)
                for (i in 0 until len) {
                    val t = i.toDouble() / sampleRate
                    val att = if (i < 36) 0.5 * (1.0 - cos(PI * i / 36.0)) else 1.0
                    val env = exp(-t * 42.0)
                    val wood = sin(2.0 * PI * baseF * t) + 0.22 * exp(-t * 85.0) * sin(2.0 * PI * baseF * 2.42 * t)
                    out[i] = (att * env * wood * (if (isAccent) 0.34 else 0.23)).toFloat()
                }
                enqueueVoice(out, 0.0f, 0)
            }
            else -> {
                // 丝滑高通铜镲踩镲 (Closed Hi-Hat / Acoustic Shaker)
                val len = (sampleRate * 0.055).toInt()
                val hat = FloatArray(len) { i ->
                    val t = i.toDouble() / sampleRate
                    val shimmer = 0.25 * (sin(2.0 * PI * 4320.0 * t) + sin(2.0 * PI * 6890.0 * t) + sin(2.0 * PI * 9310.0 * t))
                    val air = Random.nextDouble(-0.55, 0.55)
                    val att = if (i < 24) i / 24.0 else 1.0
                    (att * exp(-t * 62.0) * (shimmer + air) * 0.22).toFloat()
                }
                applyHighPass(hat, 6200.0, 0.8)
                enqueueVoice(hat, 0.24f, 0)
            }
        }
    }

    fun generateSyntheticGuitarFrame(freqHz: Double, sr: Int = 22050, count: Int = 2560): ShortArray {
        return ShortArray(count) { i ->
            val t = i.toDouble() / sr
            val sig = 0.48 * sin(2 * PI * freqHz * t) +
                0.36 * sin(2 * PI * freqHz * 2.0 * t) +
                0.14 * sin(2 * PI * freqHz * 3.0 * t) +
                Random.nextDouble(-0.01, 0.01)
            (sig * 24000.0).roundToInt().coerceIn(-32767, 32767).toShort()
        }
    }

    @SuppressLint("MissingPermission")
    private fun createCompatibleAudioRecord(sr: Int, bufferSize: Int): AudioRecord? {
        val sources = listOf(
            MediaRecorder.AudioSource.UNPROCESSED,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )
        for (src in sources) {
            try {
                val rec = AudioRecord(
                    src,
                    sr,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
                if (rec.state == AudioRecord.STATE_INITIALIZED) return rec
                rec.release()
            } catch (_: Throwable) {
            }
        }
        return null
    }

    @SuppressLint("MissingPermission")
    fun startMicrophoneStream(sr: Int = 22050, onPcmFrame: (ShortArray, Int) -> Unit): Boolean {
        stopMicrophoneStream()
        val minBuf = AudioRecord.getMinBufferSize(
            sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return false
        val record = createCompatibleAudioRecord(sr, max(minBuf * 2, 4096)) ?: return false

        isRecording = true
        recordThread = Thread({
            val readBuf = ShortArray(1024)
            try {
                record.startRecording()
                while (isRecording) {
                    val read = record.read(readBuf, 0, readBuf.size)
                    if (read > 0) onPcmFrame(readBuf, read)
                }
            } catch (_: Throwable) {
            } finally {
                try {
                    record.stop()
                } catch (_: Throwable) {
                }
                record.release()
            }
        }, "GuitaTuna-AudioRecord").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
        return true
    }

    /**
     * 48kHz 原生高清练琴内录 + C++17 效果器染色录制（零阶梯混叠重采样，最长录制 25 秒）
     */
    @SuppressLint("MissingPermission")
    fun startFxPracticeRecorder(onLevelUpdate: (Float) -> Unit): Boolean {
        stopMicrophoneStream()
        val sr = sampleRate // 48000Hz 1:1 对齐混音总线，回放零重采样失真
        val minBuf = AudioRecord.getMinBufferSize(
            sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return false
        val record = createCompatibleAudioRecord(sr, max(minBuf * 2, 8192)) ?: return false
        recordedTakeSampleRate = sr

        isRecording = true
        recordThread = Thread({
            val readBuf = ShortArray(1024)
            val byteOut = ByteArrayOutputStream(sr * 2 * 25)
            val maxSamples = sr * 25
            var captured = 0
            try {
                record.startRecording()
                while (isRecording && captured < maxSamples) {
                    val n = record.read(readBuf, 0, readBuf.size)
                    if (n > 0) {
                        NativeGuitarFxBridge.processBufferInPlace(readBuf, n)
                        var sq = 0.0
                        for (i in 0 until n) {
                            val s = readBuf[i].toInt()
                            byteOut.write(s and 0xFF)
                            byteOut.write((s shr 8) and 0xFF)
                            sq += (s / 32768.0) * (s / 32768.0)
                        }
                        captured += n
                        onLevelUpdate(sqrt(sq / n).toFloat())
                    }
                }
            } catch (_: Throwable) {
            } finally {
                try {
                    record.stop()
                } catch (_: Throwable) {
                }
                record.release()
                val rawBytes = byteOut.toByteArray()
                val shorts = ShortArray(rawBytes.size / 2) { idx ->
                    ((rawBytes[idx * 2].toInt() and 0xFF) or (rawBytes[idx * 2 + 1].toInt() shl 8)).toShort()
                }
                if (shorts.isNotEmpty()) recordedTakePcm = shorts
            }
        }, "GuitaTuna-FxRecorder").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
        return true
    }

    fun playLastRecordedTake() {
        val take = recordedTakePcm ?: return
        if (take.isEmpty()) return
        val floats = FloatArray(take.size) { i -> (take[i] / 32768.0f) * 0.92f }
        enqueueVoice(floats, 0.0f, 0)
    }

    fun stopMicrophoneStream() {
        isRecording = false
        try {
            recordThread?.join(280)
        } catch (_: Throwable) {
        }
        recordThread = null
    }

    fun shutdown() {
        stopMicrophoneStream()
        mixerRunning = false
        voiceQueue.clear()
    }
}
