package com.daishu.makamtuner.core

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Low-latency microphone capture, hands-free repeat reference tone, lock chime,
 * Karar tonic drone & Eastern Usul Düm/Tek percussion synthesizer (pure Android Audio APIs).
 */
class MakamAudioIo {

    private val micLock = Any()
    private val micRunning = AtomicBoolean(false)
    private var micThread: Thread? = null

    @Volatile
    private var activeRecorder: AudioRecord? = null

    @Volatile
    private var micSuppressUntilMs: Long = 0L

    private val droneRunning = AtomicBoolean(false)
    private var droneThread: Thread? = null

    @Volatile
    private var droneFreqHz: Double = 220.0

    private val repeatPluckRunning = AtomicBoolean(false)
    private var repeatPluckThread: Thread? = null

    @Volatile
    private var repeatPluckFreqHz: Double = 293.66

    private val usulRunning = AtomicBoolean(false)
    private var usulThread: Thread? = null
    private val usulResetRequested = AtomicBoolean(false)

    private val demoRunning = AtomicBoolean(false)
    private var demoThread: Thread? = null

    @Volatile
    private var usulPattern: UsulPattern = MakamTheoryCatalog.USUL_PATTERNS.first()

    @Volatile
    private var usulBpm: Int = 120

    @SuppressLint("MissingPermission")
    fun startMicCapture(
        sampleRate: Int = 22050,
        onPcmFrame: (ShortArray, Int) -> Unit
    ): Boolean {
        stopRepeatPluck()
        stopUsulMetronome()
        stopDrone()
        stopMelodyDemo()
        synchronized(micLock) {
            if (micRunning.get() && activeRecorder?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                return true
            }
            stopMicCaptureLocked()

            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return false
            val bufBytes = maxOf(minBuf * 2, 4096)

            val recorder = createRecorderWithFallback(sampleRate, bufBytes) ?: return false
            val started = try {
                recorder.startRecording()
                recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING
            } catch (_: Throwable) {
                false
            }
            if (!started) {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                return false
            }

            activeRecorder = recorder
            micRunning.set(true)
            micThread = Thread({
                val buf = ShortArray(1024)
                try {
                    while (micRunning.get()) {
                        val read = recorder.read(buf, 0, buf.size)
                        if (read > 0 && System.currentTimeMillis() >= micSuppressUntilMs) {
                            onPcmFrame(buf, read)
                        }
                    }
                } catch (_: Throwable) {
                } finally {
                    runCatching { recorder.stop() }
                    runCatching { recorder.release() }
                    if (activeRecorder === recorder) {
                        activeRecorder = null
                    }
                    micRunning.set(false)
                }
            }, "Makam-Mic").apply {
                isDaemon = true
                start()
            }
            return true
        }
    }

    @SuppressLint("MissingPermission")
    private fun createRecorderWithFallback(sampleRate: Int, bufBytes: Int): AudioRecord? {
        // Prefer UNPROCESSED (API 24+) so system AGC/HPF do not attenuate low Oud Bam fundamentals (~69 Hz)
        val sources = intArrayOf(
            MediaRecorder.AudioSource.UNPROCESSED,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )
        for (src in sources) {
            val rec = try {
                AudioRecord(
                    src,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufBytes
                )
            } catch (_: Throwable) {
                null
            }
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                return rec
            }
            runCatching { rec?.release() }
        }
        return null
    }

    fun stopMicCapture() {
        synchronized(micLock) {
            stopMicCaptureLocked()
        }
    }

    private fun stopMicCaptureLocked() {
        micRunning.set(false)
        runCatching { activeRecorder?.stop() }
        val t = micThread
        micThread = null
        if (t != null && t !== Thread.currentThread()) {
            t.interrupt()
            runCatching { t.join(400L) }
        }
        activeRecorder = null
    }

    fun playPluck(freqHz: Double, durationSec: Double = 1.6) {
        if (freqHz <= 20.0 || !freqHz.isFinite()) return
        micSuppressUntilMs = System.currentTimeMillis() + (durationSec * 1000).toLong() + 120L
        Thread({
            playPluckBlocking(freqHz, durationSec)
        }, "Makam-Pluck").apply {
            isDaemon = true
            start()
        }
    }

    fun playLockChime() {
        micSuppressUntilMs = System.currentTimeMillis() + 340L
        Thread({
            val sr = 44100
            val totalSamples = (sr * 0.20).toInt()
            val pcm = ShortArray(totalSamples)
            for (i in 0 until totalSamples) {
                val t = i.toDouble() / sr
                val atk = if (t < 0.005) t / 0.005 else 1.0
                val env = exp(-16.0 * t)
                val v = 0.65 * sin(2.0 * PI * 880.0 * t) + 0.35 * sin(2.0 * PI * 1318.5 * t)
                pcm[i] = (atk * env * v * 11500.0).roundToInt().coerceIn(-32767, 32767).toShort()
            }
            playStaticPcm(sr, pcm, 220L)
        }, "Makam-LockChime").apply {
            isDaemon = true
            start()
        }
    }

    fun startRepeatPluck(freqHz: Double, intervalMs: Long = 2200L) {
        stopMicCapture()
        stopUsulMetronome()
        repeatPluckFreqHz = freqHz.coerceIn(50.0, 1200.0)
        if (repeatPluckRunning.get()) return
        repeatPluckRunning.set(true)
        repeatPluckThread = Thread({
            try {
                while (repeatPluckRunning.get()) {
                    val cycleStart = System.currentTimeMillis()
                    playPluckBlocking(repeatPluckFreqHz, durationSec = 1.45)
                    while (repeatPluckRunning.get() && (System.currentTimeMillis() - cycleStart) < intervalMs) {
                        Thread.sleep(60L)
                    }
                }
            } catch (_: Throwable) {
            }
        }, "Makam-RepeatPluck").apply {
            isDaemon = true
            start()
        }
    }

    fun updateRepeatPluckFreq(freqHz: Double) {
        if (freqHz > 20.0 && freqHz.isFinite()) {
            repeatPluckFreqHz = freqHz.coerceIn(50.0, 1200.0)
        }
    }

    fun stopRepeatPluck() {
        repeatPluckRunning.set(false)
        val t = repeatPluckThread
        repeatPluckThread = null
        if (t != null && t !== Thread.currentThread()) {
            t.interrupt()
            runCatching { t.join(250L) }
        }
    }

    fun isRepeatPluckRunning(): Boolean = repeatPluckRunning.get()

    fun startUsulMetronome(
        pattern: UsulPattern,
        bpm: Int,
        onBeat: (Int) -> Unit
    ) {
        stopMicCapture()
        stopRepeatPluck()
        stopDrone()
        usulPattern = pattern
        usulBpm = bpm.coerceIn(40, 220)
        usulResetRequested.set(false)
        if (usulRunning.get()) return
        usulRunning.set(true)
        usulThread = Thread({
            val sr = 44100
            val dumPcm = synthesizeDrumPcm(sr, isDum = true, scale = 1.0)
            val tekPcm = synthesizeDrumPcm(sr, isDum = false, scale = 1.0)
            val kaPcm = synthesizeDrumPcm(sr, isDum = false, scale = 0.55)
            val silencePcm = ShortArray(sr / 100)
            val track = createMonoTrack(sr, maxOf(dumPcm.size, tekPcm.size) * 2, AudioTrack.MODE_STREAM) ?: run {
                usulRunning.set(false)
                return@Thread
            }
            var beatIdx = 0
            try {
                track.play()
                while (usulRunning.get()) {
                    if (usulResetRequested.getAndSet(false)) {
                        beatIdx = 0
                    }
                    val activePattern = usulPattern
                    val beats = activePattern.beats
                    if (beats.isEmpty()) break
                    val idx = beatIdx % beats.size
                    val hit = beats[idx]
                    onBeat(idx)

                    val stepMs = if (activePattern.timeSignature.endsWith("/8")) {
                        (30_000.0 / usulBpm.coerceIn(40, 220)).roundToInt().toLong()
                    } else {
                        (60_000.0 / usulBpm.coerceIn(40, 220)).roundToInt().toLong()
                    }.coerceAtLeast(110L)

                    val stepStart = System.currentTimeMillis()
                    val pcm = when (hit) {
                        UsulHit.DUM -> dumPcm
                        UsulHit.TEK -> tekPcm
                        UsulHit.KA -> kaPcm
                        UsulHit.REST -> silencePcm
                    }
                    if (hit != UsulHit.REST) {
                        track.write(pcm, 0, pcm.size)
                    }
                    beatIdx++
                    while (usulRunning.get() && (System.currentTimeMillis() - stepStart) < stepMs) {
                        Thread.sleep(15L)
                    }
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { track.stop() }
                runCatching { track.release() }
            }
        }, "Makam-Usul").apply {
            isDaemon = true
            start()
        }
    }

    fun updateUsulParams(pattern: UsulPattern, bpm: Int) {
        if (pattern.id != usulPattern.id) {
            usulResetRequested.set(true)
        }
        usulPattern = pattern
        usulBpm = bpm.coerceIn(40, 220)
    }

    fun stopUsulMetronome() {
        usulRunning.set(false)
        val t = usulThread
        usulThread = null
        if (t != null && t !== Thread.currentThread()) {
            t.interrupt()
            runCatching { t.join(250L) }
        }
    }

    private fun playPluckBlocking(freqHz: Double, durationSec: Double, waitTailMs: Long = 60L) {
        val sr = 44100
        val totalSamples = (sr * durationSec).toInt().coerceIn(8000, 120000)
        val pcm = ShortArray(totalSamples)
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sr
            val atk = if (t < 0.008) t / 0.008 else 1.0
            val env1 = exp(-2.4 * t)
            val env2 = exp(-4.8 * t)
            val env3 = exp(-7.5 * t)
            val wave = 0.62 * env1 * sin(2.0 * PI * freqHz * t) +
                0.26 * env2 * sin(4.0 * PI * freqHz * t) +
                0.12 * env3 * sin(6.0 * PI * freqHz * t)
            pcm[i] = (atk * wave * 17000.0).roundToInt().coerceIn(-32767, 32767).toShort()
        }
        playStaticPcm(sr, pcm, (durationSec * 1000).toLong() + waitTailMs)
    }

    private fun playStaticPcm(sr: Int, pcm: ShortArray, sleepMs: Long) {
        val track = createMonoTrack(sr, pcm.size * 2, AudioTrack.MODE_STATIC) ?: return
        try {
            track.write(pcm, 0, pcm.size)
            track.play()
            Thread.sleep(sleepMs)
        } catch (_: Throwable) {
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private fun synthesizeDrumPcm(sr: Int, isDum: Boolean, scale: Double): ShortArray {
        val durationSec = if (isDum) 0.16 else 0.075
        val n = (sr * durationSec).toInt()
        val out = ShortArray(n)
        var phase = 0.0
        var lcg = 0x13579BDF
        for (i in 0 until n) {
            val t = i.toDouble() / sr
            val atk = if (t < 0.003) t / 0.003 else 1.0
            val sample = if (isDum) {
                val freq = 80.0 + 60.0 * exp(-28.0 * t)
                phase += 2.0 * PI * freq / sr
                val env = exp(-14.0 * t)
                (0.85 * sin(phase) + 0.15 * sin(phase * 2.0)) * env * 22000.0 * scale
            } else {
                lcg = lcg * 1664525 + 1013904223
                val noise = ((lcg shr 16) and 0xFFFF) / 32768.0 - 1.0
                val env = exp(-42.0 * t)
                val tone = 0.55 * sin(2.0 * PI * 640.0 * t) + 0.25 * sin(2.0 * PI * 1490.0 * t) + 0.20 * noise
                tone * env * 19500.0 * scale
            }
            out[i] = (atk * sample).roundToInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    fun startDrone(freqHz: Double) {
        stopMicCapture()
        stopRepeatPluck()
        stopUsulMetronome()
        droneFreqHz = freqHz.coerceIn(60.0, 880.0)
        if (droneRunning.get()) return
        droneRunning.set(true)
        droneThread = Thread({
            val sr = 44100
            val chunk = 2048
            val track = createMonoTrack(sr, chunk * 4, AudioTrack.MODE_STREAM) ?: run {
                droneRunning.set(false)
                return@Thread
            }
            val pcm = ShortArray(chunk)
            var phase1 = 0.0
            var phase5 = 0.0
            var fade = 0.0
            try {
                track.play()
                while (droneRunning.get()) {
                    val f = droneFreqHz
                    val f5 = f * 1.498307 // Just fifth (~700c) for warm tanpura/dem drone
                    val inc1 = 2.0 * PI * f / sr
                    val inc5 = 2.0 * PI * f5 / sr
                    for (i in 0 until chunk) {
                        if (fade < 1.0) fade = (fade + 0.0005).coerceAtMost(1.0)
                        val v = 0.65 * sin(phase1) + 0.25 * sin(phase1 * 2.0) + 0.22 * sin(phase5)
                        pcm[i] = (fade * v * 9500.0).roundToInt().coerceIn(-32767, 32767).toShort()
                        phase1 += inc1
                        phase5 += inc5
                        if (phase1 > 2.0 * PI) phase1 -= 2.0 * PI
                        if (phase5 > 2.0 * PI) phase5 -= 2.0 * PI
                    }
                    track.write(pcm, 0, chunk)
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { track.stop() }
                runCatching { track.release() }
            }
        }, "Makam-Drone").apply {
            isDaemon = true
            start()
        }
    }

    fun updateDroneFreq(freqHz: Double) {
        droneFreqHz = freqHz.coerceIn(60.0, 880.0)
    }

    fun stopDrone() {
        droneRunning.set(false)
        val t = droneThread
        droneThread = null
        if (t != null && t !== Thread.currentThread()) {
            t.interrupt()
            runCatching { t.join(250L) }
        }
    }

    fun release() {
        stopMicCapture()
        stopDrone()
        stopRepeatPluck()
        stopUsulMetronome()
        stopMelodyDemo()
    }

    fun playMelodyDemo(
        notes: List<MakamNoteEvent>,
        bpm: Int,
        usulPattern: UsulPattern? = null,
        kararHz: Double = 220.0,
        onNoteIndex: (Int) -> Unit,
        onFinished: () -> Unit
    ) {
        stopMicCapture()
        stopRepeatPluck()
        stopUsulMetronome()
        stopDrone()
        stopMelodyDemo()
        if (notes.isEmpty()) {
            onFinished()
            return
        }
        demoRunning.set(true)
        demoThread = Thread({
            val sr = 44100
            val chunk = 2048
            val track = createMonoTrack(sr, chunk * 4, AudioTrack.MODE_STREAM) ?: run {
                demoRunning.set(false)
                onFinished()
                return@Thread
            }
            val pcm = ShortArray(chunk)
            val safeBpm = bpm.coerceIn(40, 180)
            val samplesPerBeat = sr * 60.0 / safeBpm
            val totalBeats = notes.maxOf { it.beatStart + it.durationBeats } + 1.0
            val totalSamples = (totalBeats * samplesPerBeat).roundToInt().coerceAtLeast(sr)

            // Layer 1 prep: schedule melody note trigger samples
            val noteTriggers = notes.map { n ->
                (n.beatStart * samplesPerBeat).roundToInt() to n
            }.sortedBy { it.first }
            var nextNoteCursor = 0

            // Active pluck voices (max 4 simultaneous overlapping resonant strings)
            data class PluckVoice(
                val freqHz: Double,
                val startSample: Int,
                val durationSamples: Int
            )
            val activeVoices = ArrayList<PluckVoice>(6)

            // Layer 2 prep: Usul DÜM / TEK / KA percussion buffers & schedule
            val dumPcm = synthesizeDrumPcm(sr, isDum = true, scale = 0.90)
            val tekPcm = synthesizeDrumPcm(sr, isDum = false, scale = 0.85)
            val kaPcm = synthesizeDrumPcm(sr, isDum = false, scale = 0.45)
            val activeDrums = ArrayList<Pair<Int, ShortArray>>(4)
            var nextDrumBeat = 0.0
            var drumStepIdx = 0
            val stepBeats = if (usulPattern?.timeSignature?.endsWith("/8") == true) 0.5 else 1.0

            // Layer 3 prep: gentle low Karar tonic + fifth ensemble drone
            val bassDroneHz = (kararHz * 0.5).coerceIn(55.0, 220.0)
            val fifthDroneHz = bassDroneHz * 1.498307
            var phaseD1 = 0.0
            var phaseD5 = 0.0
            val incD1 = 2.0 * PI * bassDroneHz / sr
            val incD5 = 2.0 * PI * fifthDroneHz / sr

            try {
                track.play()
                var samplePos = 0
                while (demoRunning.get() && samplePos < totalSamples) {
                    val endSample = minOf(samplePos + chunk, totalSamples)
                    val len = endSample - samplePos

                    // Spawn Usul drum hits falling inside [samplePos, endSample)
                    if (usulPattern != null && usulPattern.beats.isNotEmpty()) {
                        while (true) {
                            val drumSample = (nextDrumBeat * samplesPerBeat).roundToInt()
                            if (drumSample >= endSample || nextDrumBeat >= totalBeats - 0.5) break
                            val hit = usulPattern.beats[drumStepIdx % usulPattern.beats.size]
                            when (hit) {
                                UsulHit.DUM -> activeDrums.add(drumSample to dumPcm)
                                UsulHit.TEK -> activeDrums.add(drumSample to tekPcm)
                                UsulHit.KA -> activeDrums.add(drumSample to kaPcm)
                                UsulHit.REST -> {}
                            }
                            nextDrumBeat += stepBeats
                            drumStepIdx++
                        }
                    }

                    // Spawn melody pluck voices inside [samplePos, endSample)
                    while (nextNoteCursor < noteTriggers.size && noteTriggers[nextNoteCursor].first < endSample) {
                        val (trigSample, note) = noteTriggers[nextNoteCursor]
                        val durSamples = ((note.durationBeats.coerceIn(0.45, 2.5) * 1.15) * (samplesPerBeat / sr) * sr)
                            .roundToInt().coerceIn(14000, sr * 2)
                        activeVoices.add(PluckVoice(note.targetHz, trigSample, durSamples))
                        onNoteIndex(note.index)
                        nextNoteCursor++
                    }

                    // Render chunk mixing Pluck + Usul Drum + subtle Karar Drone
                    for (i in 0 until len) {
                        val cur = samplePos + i
                        // 1. Melody pluck mix
                        var melodySum = 0.0
                        for (v in activeVoices) {
                            val rel = cur - v.startSample
                            if (rel in 0 until v.durationSamples) {
                                val t = rel.toDouble() / sr
                                val atk = if (t < 0.008) t / 0.008 else 1.0
                                val env1 = exp(-2.3 * t)
                                val env2 = exp(-4.8 * t)
                                val env3 = exp(-7.8 * t)
                                val w = 0.62 * env1 * sin(2.0 * PI * v.freqHz * t) +
                                    0.26 * env2 * sin(4.0 * PI * v.freqHz * t) +
                                    0.12 * env3 * sin(6.0 * PI * v.freqHz * t)
                                melodySum += atk * w * 13500.0
                            }
                        }

                        // 2. Usul drum mix
                        var drumSum = 0.0
                        for ((startS, buf) in activeDrums) {
                            val rel = cur - startS
                            if (rel in buf.indices) {
                                drumSum += buf[rel] * 0.55
                            }
                        }

                        // 3. Soft Karar ensemble drone with smooth fade-out on last 0.5s
                        val tailEnv = ((totalSamples - cur).toDouble() / (sr * 0.5)).coerceIn(0.0, 1.0)
                        val droneVal = (0.68 * sin(phaseD1) + 0.32 * sin(phaseD5)) * 2200.0 * tailEnv
                        phaseD1 += incD1
                        phaseD5 += incD5
                        if (phaseD1 > 2.0 * PI) phaseD1 -= 2.0 * PI
                        if (phaseD5 > 2.0 * PI) phaseD5 -= 2.0 * PI

                        pcm[i] = (melodySum + drumSum + droneVal).roundToInt().coerceIn(-32767, 32767).toShort()
                    }

                    activeVoices.removeAll { (endSample - it.startSample) >= it.durationSamples }
                    activeDrums.removeAll { (endSample - it.first) >= it.second.size }
                    track.write(pcm, 0, len)
                    samplePos = endSample
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { track.stop() }
                runCatching { track.release() }
                demoRunning.set(false)
                onFinished()
            }
        }, "Makam-Demo").apply {
            isDaemon = true
            start()
        }
    }

    fun stopMelodyDemo() {
        demoRunning.set(false)
        val t = demoThread
        demoThread = null
        if (t != null && t !== Thread.currentThread()) {
            t.interrupt()
            runCatching { t.join(250L) }
        }
    }

    private fun createMonoTrack(sr: Int, bufferSizeBytes: Int, mode: Int): AudioTrack? {
        return try {
            AudioTrack(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
                AudioFormat.Builder()
                    .setSampleRate(sr)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
                maxOf(
                    bufferSizeBytes,
                    AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                ),
                mode,
                AudioManager.AUDIO_SESSION_ID_GENERATE
            )
        } catch (_: Throwable) {
            null
        }
    }
}
