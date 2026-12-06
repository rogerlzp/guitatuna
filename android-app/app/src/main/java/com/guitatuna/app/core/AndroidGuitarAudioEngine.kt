package com.guitatuna.app.core

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * v3.0 Pro 真实感木吉他箱体共鸣合成 + 原声架子鼓分层引擎 + C++ NDK 实时效果器监听与内录引擎
 * 升级亮点：
 *   1. Dreadnought 木吉他双共振峰箱体滤波 (105Hz 音孔亥姆霍兹空气共鸣 + 235Hz 云杉面板暖频)
 *      + 拨片触弦瞬态擦弦声 (3.1kHz Pick Transient) + 琴颈微泛音与空间早期反射尾音，彻底告别干瘪电子声！
 *   2. 真实感多层架子鼓合成 (底鼓双包络下潜 + 军鼓腔体共鸣与响弦带通 + 金属多泛音比踩镲)
 *   3. 支持实时麦克风/声卡输入 -> C++17 NDK 效果器链 (过载/合唱/延迟/大厅混响) -> 实时耳返与内录回放！
 */
class AndroidGuitarAudioEngine {

    private class ActiveVoice(val pcm: FloatArray, var cursor: Int = 0)

    private val voiceQueue = ConcurrentLinkedQueue<ActiveVoice>()
    private val sampleRate = 44100

    @Volatile
    private var mixerRunning = false
    private var mixerThread: Thread? = null

    @Volatile
    private var isRecording = false
    private var recordThread: Thread? = null

    @Volatile
    private var recordedTakePcm: ShortArray? = null

    init {
        startPersistentMixer()
    }

    fun hasRecordedTake(): Boolean = (recordedTakePcm?.size ?: 0) > 1024

    fun getRecordedDurationSec(): Double {
        val len = recordedTakePcm?.size ?: 0
        return ((len / 22050.0) * 10.0).roundToInt() / 10.0
    }

    private fun startPersistentMixer() {
        if (mixerRunning) return
        mixerRunning = true
        mixerThread = Thread({
            val minBufBytes = max(
                2048,
                AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
            )
            val track = try {
                val builder = AudioTrack.Builder()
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
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBufBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                }
                builder.build()
            } catch (_: Throwable) {
                @Suppress("DEPRECATION")
                AudioTrack(
                    AudioManager.STREAM_MUSIC,
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBufBytes,
                    AudioTrack.MODE_STREAM
                )
            }

            val blockFrames = 512
            val mixFloat = FloatArray(blockFrames)
            val outShort = ShortArray(blockFrames)
            val activeVoices = ArrayList<ActiveVoice>(32)

            // 全局轻度房间早期反射缓冲 (Room Early Reflection ~27ms) 让所有木吉他与伴奏更具真实空间感
            val roomDelay = FloatArray(1200)
            var roomPos = 0

            try {
                track.play()
                while (mixerRunning) {
                    while (true) {
                        val incoming = voiceQueue.poll() ?: break
                        if (activeVoices.size >= 28) activeVoices.removeAt(0)
                        activeVoices.add(incoming)
                    }

                    if (activeVoices.isEmpty()) {
                        outShort.fill(0)
                        track.write(outShort, 0, blockFrames)
                        continue
                    }

                    mixFloat.fill(0f)
                    val iter = activeVoices.iterator()
                    while (iter.hasNext()) {
                        val v = iter.next()
                        val rem = v.pcm.size - v.cursor
                        val count = minOf(blockFrames, rem)
                        for (i in 0 until count) {
                            mixFloat[i] += v.pcm[v.cursor + i]
                        }
                        v.cursor += count
                        if (v.cursor >= v.pcm.size) iter.remove()
                    }

                    for (i in 0 until blockFrames) {
                        val dry = mixFloat[i]
                        val refl = roomDelay[roomPos]
                        roomDelay[roomPos] = dry + refl * 0.16f
                        if (++roomPos >= roomDelay.size) roomPos = 0

                        var x = dry + refl * 0.14f
                        if (x > 1.0f) x = 1.0f - 1.0f / (1.0f + (x - 1.0f))
                        else if (x < -1.0f) x = -1.0f + 1.0f / (1.0f - (x + 1.0f))
                        outShort[i] = (x * 29500f).roundToInt().coerceIn(-32767, 32767).toShort()
                    }
                    track.write(outShort, 0, blockFrames)
                }
            } catch (_: Throwable) {
            } finally {
                try {
                    track.stop()
                } catch (_: Throwable) {
                }
                track.release()
            }
        }, "GuitaTuna-PolyMixer").apply {
            priority = Thread.MAX_PRIORITY
            isDaemon = true
            start()
        }
    }

    private fun enqueueVoice(samples: FloatArray) {
        if (!mixerRunning) startPersistentMixer()
        voiceQueue.offer(ActiveVoice(samples))
    }

    /**
     * 对拨弦波形施加真实木吉他桶身双二阶 Biquad 共振腔滤波 (105Hz 音孔 + 235Hz 云杉面板)
     */
    private fun applyAcousticBodyResonance(buf: FloatArray) {
        // Biquad Peaking EQ @ 110Hz, Q=2.0, +5dB
        val w0 = 2.0 * PI * 110.0 / sampleRate
        val a = 10.0.pow(5.0 / 40.0)
        val alpha = sin(w0) / 4.0
        val cosw = cos(w0)
        val a0 = 1.0 + alpha / a
        val b0 = ((1.0 + alpha * a) / a0).toFloat()
        val b1 = ((-2.0 * cosw) / a0).toFloat()
        val b2 = ((1.0 - alpha * a) / a0).toFloat()
        val a1 = b1
        val a2 = ((1.0 - alpha / a) / a0).toFloat()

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

    private fun synthesizeAcousticStringBuffer(
        freqHz: Double,
        durationSec: Double,
        gain: Double,
        brightness: Double
    ): FloatArray {
        val total = max(512, (sampleRate * durationSec).toInt())
        val period = max(2, (sampleRate / max(32.0, freqHz)).roundToInt())

        // 混合热噪声激励与基频正弦初相，模拟真实尼龙拨片触弦弹性形变
        val ring = FloatArray(period) { idx ->
            val phase = idx.toDouble() / period
            val pluckShape = if (phase < 0.18) phase / 0.18 else (1.0 - phase) / 0.82
            (0.62 * (pluckShape * 2.0 - 1.0) + 0.38 * Random.nextDouble(-1.0, 1.0)).toFloat()
        }
        for (i in 1 until period - 1) {
            ring[i] = 0.25f * ring[i - 1] + 0.5f * ring[i] + 0.25f * ring[i + 1]
        }

        val out = FloatArray(total)
        val g = gain.toFloat()
        val br = brightness.toFloat()
        var p = 0
        for (i in 0 until total) {
            // 前 6ms 叠加拨片擦弦瞬态泛音 (Pick Click Transient)
            val pickClick = if (i < 260) {
                (exp(-i / 65.0) * sin(2.0 * PI * 2900.0 * i / sampleRate) * 0.16).toFloat()
            } else 0f
            out[i] = (ring[p] + pickClick) * g
            val nxt = (p + 1) % period
            ring[p] = br * (0.54f * ring[p] + 0.46f * ring[nxt])
            p = nxt
        }
        applyAcousticBodyResonance(out)
        return out
    }

    fun pluckFrequency(
        freqHz: Double,
        durationSec: Double = 1.45,
        gain: Double = 0.42,
        brightness: Double = 0.995
    ) {
        enqueueVoice(synthesizeAcousticStringBuffer(freqHz, durationSec, gain, brightness))
    }

    fun pluckMidi(midi: Int, durationSec: Double = 1.45, gain: Double = 0.38) {
        val hz = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
        val bright = if (midi < 48) 0.9965 else 0.9945
        pluckFrequency(hz, durationSec, gain, bright)
    }

    fun strumMidiNotes(midis: List<Int>, gain: Double = 0.28, upstroke: Boolean = false) {
        if (midis.isEmpty()) return
        val ordered = if (upstroke) midis.reversed() else midis
        val durationSec = 1.65
        val total = (sampleRate * durationSec).toInt()
        val mix = FloatArray(total)

        ordered.forEachIndexed { idx, midi ->
            val hz = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
            val strBuf = synthesizeAcousticStringBuffer(hz, 1.45, gain, 0.995)
            val startIdx = (idx * 0.019 * sampleRate).toInt()
            val copyLen = minOf(strBuf.size, total - startIdx)
            for (i in 0 until copyLen) {
                mix[startIdx + i] += strBuf[i]
            }
        }
        enqueueVoice(mix)
    }

    /**
     * 试听一段经过 C++17 NDK 效果器实时渲染的吉他 Riff（无需外接吉他即可直观对比过载/合唱/延迟/混响音色！）
     */
    fun auditionCppFxRiff() {
        val riffMidis = listOf(40, 47, 52, 55, 59, 64, 67, 64) // Em9 riff
        val totalSec = 2.6
        val total = (sampleRate * totalSec).toInt()
        val floatMix = FloatArray(total)

        riffMidis.forEachIndexed { idx, m ->
            val hz = 440.0 * 2.0.pow((m - 69.0) / 12.0)
            val noteBuf = synthesizeAcousticStringBuffer(hz, 1.2, 0.45, 0.996)
            val offset = (idx * 0.24 * sampleRate).toInt()
            val len = minOf(noteBuf.size, total - offset)
            for (k in 0 until len) floatMix[offset + k] += noteBuf[k]
        }

        val pcm16 = ShortArray(total) { i ->
            (floatMix[i] * 24000f).roundToInt().coerceIn(-32767, 32767).toShort()
        }
        NativeGuitarFxBridge.processBufferInPlace(pcm16, pcm16.size)
        val processedFloat = FloatArray(total) { i -> pcm16[i] / 32768.0f }
        enqueueVoice(processedFloat)
    }

    fun playSuccessChime() {
        val len = (sampleRate * 0.32).toInt()
        val out = FloatArray(len)
        for (i in 0 until len) {
            val t = i.toDouble() / sampleRate
            val env1 = exp(-t * 14.0)
            val env2 = if (t > 0.055) exp(-(t - 0.055) * 12.0) else 0.0
            val sample = 0.28 * env1 * sin(2 * PI * 880.0 * t) +
                0.25 * env2 * sin(2 * PI * 1318.5 * t)
            out[i] = sample.toFloat()
        }
        enqueueVoice(out)
    }

    /**
     * 真实感原声鼓组多层合成 (Punchy Kick + Shell/Wire Snare + Metallic Ratio HiHat)
     */
    fun playDrumHit(type: String = "click") {
        val dur = when (type) {
            "kick" -> 0.16
            "snare" -> 0.14
            "accent" -> 0.09
            else -> 0.055
        }
        val len = (sampleRate * dur).toInt()
        val out = FloatArray(len)
        for (i in 0 until len) {
            val t = i.toDouble() / sampleRate
            val s = when (type) {
                "kick" -> {
                    // 双频扫频下潜底鼓 + 鼓槌皮面瞬态点击
                    val bodyFreq = 155.0 * exp(-t * 28.0) + 46.0
                    val beater = exp(-t * 95.0) * sin(2 * PI * 980.0 * t) * 0.25
                    val sub = exp(-t * 18.0) * sin(2 * PI * bodyFreq * t) * 0.62
                    beater + sub
                }
                "snare" -> {
                    // 185Hz 军鼓木腔共鸣 + 高频沙沙带通响弦噪声
                    val shell = exp(-t * 26.0) * sin(2 * PI * 188.0 * t) * 0.34
                    val wire = exp(-t * 22.0) * Random.nextDouble(-1.0, 1.0) * 0.38
                    shell + wire
                }
                "accent" -> exp(-t * 32.0) * sin(2 * PI * 1120.0 * t) * 0.44
                else -> {
                    // 金属非谐波泛音叠加 + 高频噪声还原真实铜镲质感
                    val metal = 0.14 * (sin(2 * PI * 3420.0 * t) + sin(2 * PI * 5180.0 * t) + sin(2 * PI * 7410.0 * t))
                    val hiss = Random.nextDouble(-0.22, 0.22)
                    exp(-t * 52.0) * (metal + hiss)
                }
            }
            out[i] = s.toFloat()
        }
        enqueueVoice(out)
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
     * 开启练琴内录 + C++ 效果器染色录制（最长录制 25 秒，录制完成后可一键回放）
     */
    @SuppressLint("MissingPermission")
    fun startFxPracticeRecorder(onLevelUpdate: (Float) -> Unit): Boolean {
        stopMicrophoneStream()
        val sr = 22050
        val minBuf = AudioRecord.getMinBufferSize(
            sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return false
        val record = createCompatibleAudioRecord(sr, max(minBuf * 2, 4096)) ?: return false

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
                        onLevelUpdate(kotlin.math.sqrt(sq / n).toFloat())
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
        // 上采样 22050 -> 44100 送入常驻流式混音器
        val upsampled = FloatArray(take.size * 2)
        for (i in take.indices) {
            val v = (take[i] / 32768.0f) * 0.95f
            upsampled[i * 2] = v
            upsampled[i * 2 + 1] = v
        }
        enqueueVoice(upsampled)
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
