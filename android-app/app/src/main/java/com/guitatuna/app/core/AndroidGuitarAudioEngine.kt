package com.guitatuna.app.core

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * 全安卓版本兼容 (Android 7.0 API 24 ~ Android 15 API 35) 低延迟流式多音混音与拾音引擎：
 *   1. 播放端采用单一常驻流式 AudioTrack (MODE_STREAM) + 无锁并发复音混音队列，
 *      彻底杜绝华为/小米/OPPO/vivo/三星多音快速扫弦时触发 AudioFlinger 32 音轨上限崩溃问题！
 *   2. 拾音端采用三级自适应回退 (UNPROCESSED -> VOICE_RECOGNITION -> MIC)，兼顾旗舰原生无损拾音与千元机硬件兼容。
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

    init {
        startPersistentMixer()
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

            try {
                track.play()
                while (mixerRunning) {
                    while (true) {
                        val incoming = voiceQueue.poll() ?: break
                        if (activeVoices.size >= 28) {
                            activeVoices.removeAt(0)
                        }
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
                        if (v.cursor >= v.pcm.size) {
                            iter.remove()
                        }
                    }

                    // 柔和软限幅防爆音 (Soft Limiter)
                    for (i in 0 until blockFrames) {
                        var x = mixFloat[i]
                        if (x > 1.0f) x = 1.0f - 1.0f / (1.0f + (x - 1.0f))
                        else if (x < -1.0f) x = -1.0f + 1.0f / (1.0f - (x + 1.0f))
                        outShort[i] = (x * 29000f).roundToInt().coerceIn(-32767, 32767).toShort()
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
     * Karplus-Strong 物理弦建模合成单音拨弦
     */
    fun pluckFrequency(
        freqHz: Double,
        durationSec: Double = 1.30,
        gain: Double = 0.42,
        brightness: Double = 0.994
    ) {
        val total = max(512, (sampleRate * durationSec).toInt())
        val period = max(2, (sampleRate / max(32.0, freqHz)).roundToInt())
        val ring = FloatArray(period) { Random.nextDouble(-1.0, 1.0).toFloat() }
        for (i in 1 until period - 1) {
            ring[i] = 0.25f * ring[i - 1] + 0.5f * ring[i] + 0.25f * ring[i + 1]
        }

        val out = FloatArray(total)
        val g = gain.toFloat()
        val br = brightness.toFloat()
        var p = 0
        for (i in 0 until total) {
            out[i] = ring[p] * g
            val nxt = (p + 1) % period
            ring[p] = br * 0.5f * (ring[p] + ring[nxt])
            p = nxt
        }
        enqueueVoice(out)
    }

    fun pluckMidi(midi: Int, durationSec: Double = 1.30, gain: Double = 0.38) {
        val hz = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
        val bright = if (midi < 45) 0.996 else 0.993
        pluckFrequency(hz, durationSec, gain, bright)
    }

    /**
     * 合成多弦错位琶音扫弦 (20ms 弦间延迟)
     */
    fun strumMidiNotes(midis: List<Int>, gain: Double = 0.28) {
        if (midis.isEmpty()) return
        val durationSec = 1.45
        val total = (sampleRate * durationSec).toInt()
        val mix = FloatArray(total)
        val g = gain.toFloat()

        midis.forEachIndexed { idx, midi ->
            val hz = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
            val period = max(2, (sampleRate / max(32.0, hz)).roundToInt())
            val ring = FloatArray(period) { Random.nextDouble(-1.0, 1.0).toFloat() }
            for (k in 1 until period - 1) {
                ring[k] = 0.25f * ring[k - 1] + 0.5f * ring[k] + 0.25f * ring[k + 1]
            }
            val startIdx = (idx * 0.020 * sampleRate).toInt()
            var p = 0
            for (i in startIdx until total) {
                mix[i] += ring[p] * g
                val nxt = (p + 1) % period
                ring[p] = 0.993f * 0.5f * (ring[p] + ring[nxt])
                p = nxt
            }
        }
        enqueueVoice(mix)
    }

    fun playSuccessChime() {
        val len = (sampleRate * 0.30).toInt()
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

    fun playDrumHit(type: String = "click") {
        val dur = when (type) {
            "kick", "accent" -> 0.11
            "snare" -> 0.10
            else -> 0.045
        }
        val len = (sampleRate * dur).toInt()
        val out = FloatArray(len)
        for (i in 0 until len) {
            val t = i.toDouble() / sampleRate
            val s = when (type) {
                "accent" -> exp(-t * 28.0) * sin(2 * PI * 1050.0 * t) * 0.45
                "kick" -> {
                    val f = 140.0 * exp(-t * 18.0) + 42.0
                    exp(-t * 22.0) * sin(2 * PI * f * t) * 0.52
                }
                "snare" -> exp(-t * 30.0) * Random.nextDouble(-1.0, 1.0) * 0.32
                else -> exp(-t * 45.0) * sin(2 * PI * 760.0 * t) * 0.32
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

    /**
     * 三级音源兼容回退：UNPROCESSED -> VOICE_RECOGNITION -> MIC
     */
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
                if (rec.state == AudioRecord.STATE_INITIALIZED) {
                    return rec
                }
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
            sr,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return false
        val bufferSize = max(minBuf * 2, 4096)

        val record = createCompatibleAudioRecord(sr, bufferSize) ?: return false

        isRecording = true
        recordThread = Thread({
            val readBuf = ShortArray(1024)
            try {
                record.startRecording()
                while (isRecording) {
                    val read = record.read(readBuf, 0, readBuf.size)
                    if (read > 0) {
                        onPcmFrame(readBuf, read)
                    }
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

    fun stopMicrophoneStream() {
        isRecording = false
        try {
            recordThread?.join(250)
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
