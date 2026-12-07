package com.guitatuna.app.core

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.guitatuna.app.data.SongItem
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Wave 1 C++17 + Google Oboe 低延迟吉他音乐引擎实现。
 * - 所有发声、节拍调度、四轨伴奏时间轴与母带混音都在 Native 无锁回调内完成（0 GC / 0 阻塞）；
 * - 极轻量的主线程 16ms Transport 轮询仅在播放/发声期间唤醒，空闲自动 pause Oboe 流省电；
 * - 录音与麦克风拾音保留兼容策略（Wave 4 将合并入 Oboe 全双工流）。
 */
class NativeOboeAudioEngine(context: Context) : GuitarAudioEngine {

    override val engineName: String = "NativeOboeC++17"

    private val appContext: Context = context.applicationContext
    private var nativeHandle: Long = if (NativeGuitarEngineBridge.isNativeLoaded) {
        NativeGuitarEngineBridge.nativeCreate()
    } else 0L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val workerExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "GuitaTuna-NativeWorker").apply {
            priority = Thread.NORM_PRIORITY + 1
            isDaemon = true
        }
    }

    private val compiledPlanCache = ConcurrentHashMap<String, PlaybackPlanCompiler.CompiledSongPlan>()
    private val transportStats = LongArray(8)

    @Volatile
    private var streamStarted = false

    @Volatile
    private var streamPaused = false

    @Volatile
    private var speakerOptEnabled = true

    @Volatile
    private var manualSpeakerOverride = false

    @Volatile
    private var metronomeRunning = false

    @Volatile
    private var metronomeBeatListener: ((Int) -> Unit)? = null

    @Volatile
    private var songRunning = false

    @Volatile
    private var songProgressListener: ((Int, Int, String?) -> Unit)? = null

    @Volatile
    private var currentBarChords: List<String?> = emptyList()

    private var lastReportedMetroBeat = -1
    private var lastReportedSongBar = -1
    private var lastReportedSongBeat = -1
    private var idleQuietTicks = 0
    private var pollerScheduled = false

    @Volatile
    private var isRecording = false
    private var recordThread: Thread? = null

    @Volatile
    private var recordedTakePcm: ShortArray? = null

    @Volatile
    private var recordedTakeSampleRate: Int = 48000

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var deviceCallback: AudioDeviceCallback? = null

    private val transportPoller = object : Runnable {
        override fun run() {
            val h = nativeHandle
            if (h == 0L || !streamStarted) {
                pollerScheduled = false
                return
            }
            NativeGuitarEngineBridge.nativeReadTransport(h, transportStats)
            val curBar = transportStats[2].toInt()
            val curBeat = transportStats[3].toInt()
            val activeVoices = transportStats[4]
            val tailQuiet = transportStats[6] == 1L

            if (metronomeRunning && curBeat > 0 && curBeat != lastReportedMetroBeat) {
                lastReportedMetroBeat = curBeat
                metronomeBeatListener?.invoke(curBeat)
            }
            if (songRunning && (curBar != lastReportedSongBar || curBeat != lastReportedSongBeat)) {
                lastReportedSongBar = curBar
                lastReportedSongBeat = curBeat
                val chord = currentBarChords.getOrNull((curBar - 1).coerceAtLeast(0))
                songProgressListener?.invoke(curBar, curBeat, chord)
            }

            if (!metronomeRunning && !songRunning && activeVoices == 0L && tailQuiet) {
                idleQuietTicks += 1
                if (idleQuietTicks >= 32) { // ~500ms idle -> pause stream & stop polling
                    if (!streamPaused) {
                        NativeGuitarEngineBridge.nativePauseStream(h)
                        streamPaused = true
                    }
                    pollerScheduled = false
                    return
                }
            } else {
                idleQuietTicks = 0
            }

            mainHandler.postDelayed(this, 16L)
        }
    }

    init {
        registerAudioRoutingDetector()
    }

    private fun registerAudioRoutingDetector() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                syncRouteWithOutputDevice(am)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                syncRouteWithOutputDevice(am)
            }
        }
        deviceCallback = cb
        am.registerAudioDeviceCallback(cb, mainHandler)
        syncRouteWithOutputDevice(am)
    }

    private fun syncRouteWithOutputDevice(am: AudioManager) {
        if (manualSpeakerOverride || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val hasExternal = outs.any { dev ->
            dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                dev.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                dev.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        val autoSpeaker = !hasExternal
        speakerOptEnabled = autoSpeaker
        val h = nativeHandle
        if (h != 0L) {
            NativeGuitarEngineBridge.nativeSetSpeakerOptimization(h, autoSpeaker)
        }
    }

    fun ensureStarted(): Boolean {
        val h = nativeHandle
        if (h == 0L) return false
        if (!streamStarted) {
            streamStarted = NativeGuitarEngineBridge.nativeStartStream(h)
            streamPaused = false
            if (streamStarted) {
                NativeGuitarEngineBridge.nativeSetSpeakerOptimization(h, speakerOptEnabled)
            }
        } else if (streamPaused) {
            NativeGuitarEngineBridge.nativeResumeStream(h)
            streamPaused = false
        }
        return streamStarted
    }

    private fun wakeForAudio() {
        if (!ensureStarted()) return
        idleQuietTicks = 0
        if (!pollerScheduled) {
            pollerScheduled = true
            mainHandler.post(transportPoller)
        }
    }

    override fun hasRecordedTake(): Boolean = (recordedTakePcm?.size ?: 0) > 1024

    override fun getRecordedDurationSec(): Double {
        val len = recordedTakePcm?.size ?: 0
        val sr = recordedTakeSampleRate.coerceAtLeast(8000)
        return ((len.toDouble() / sr) * 10.0).roundToInt() / 10.0
    }

    override fun allNotesOff() {
        val h = nativeHandle
        if (h != 0L) NativeGuitarEngineBridge.nativeAllNotesOff(h)
    }

    override fun startMetronome(bpm: Int, beatsPerBar: Int, onBeat: (Int) -> Unit) {
        val h = nativeHandle
        if (h == 0L) return
        metronomeBeatListener = onBeat
        lastReportedMetroBeat = -1
        metronomeRunning = true
        wakeForAudio()
        NativeGuitarEngineBridge.nativeStartMetronome(h, bpm, beatsPerBar)
    }

    override fun updateMetronome(bpm: Int, beatsPerBar: Int) {
        val h = nativeHandle
        if (h != 0L) NativeGuitarEngineBridge.nativeUpdateMetronome(h, bpm, beatsPerBar)
    }

    override fun stopMetronome() {
        metronomeRunning = false
        metronomeBeatListener = null
        val h = nativeHandle
        if (h != 0L) NativeGuitarEngineBridge.nativeStopMetronome(h)
    }

    override fun setSpeakerOptimization(enabled: Boolean) {
        manualSpeakerOverride = true
        speakerOptEnabled = enabled
        val h = nativeHandle
        if (h != 0L) NativeGuitarEngineBridge.nativeSetSpeakerOptimization(h, enabled)
    }

    override fun isSpeakerOptimizationEnabled(): Boolean = speakerOptEnabled

    override fun prewarmSongAudio(song: SongItem, transpose: Int) {
        if (compiledPlanCache.containsKey(song.id)) return
        workerExecutor.execute {
            if (compiledPlanCache.size > 40) compiledPlanCache.clear()
            compiledPlanCache[song.id] = PlaybackPlanCompiler.compile(song)
        }
    }

    override fun startSongPlayback(
        song: SongItem,
        loopStartBar: Int,
        loopEndBar: Int,
        speed: Double,
        transpose: Int,
        mutedStems: Set<StemKind>,
        onProgress: (bar: Int, beat: Int, rawChord: String?) -> Unit
    ) {
        val h = nativeHandle
        if (h == 0L) return
        val plan = compiledPlanCache.getOrPut(song.id) { PlaybackPlanCompiler.compile(song) }
        currentBarChords = plan.barChords
        lastReportedSongBar = -1
        lastReportedSongBeat = -1
        songProgressListener = onProgress
        songRunning = true
        wakeForAudio()
        NativeGuitarEngineBridge.nativeStartSongPlan(
            h,
            plan.gpl1Bytes,
            loopStartBar,
            loopEndBar,
            speed,
            transpose,
            PlaybackPlanCompiler.muteMaskFromStems(mutedStems)
        )
    }

    override fun updateSongPlaybackParams(
        loopStartBar: Int,
        loopEndBar: Int,
        speed: Double,
        transpose: Int,
        mutedStems: Set<StemKind>
    ) {
        val h = nativeHandle
        if (h == 0L) return
        NativeGuitarEngineBridge.nativeUpdateSongParams(
            h,
            loopStartBar,
            loopEndBar,
            speed,
            transpose,
            PlaybackPlanCompiler.muteMaskFromStems(mutedStems)
        )
    }

    override fun stopSongPlayback() {
        songRunning = false
        songProgressListener = null
        val h = nativeHandle
        if (h != 0L) NativeGuitarEngineBridge.nativeStopSong(h)
    }

    override fun loadBundledSamplesAsync(context: Context) {
        val h = nativeHandle
        if (h == 0L) return
        workerExecutor.execute {
            try {
                val appCtx = context.applicationContext
                // 1. Prefer unified .gbank if present
                val rootAssets = appCtx.assets.list("samples") ?: emptyArray()
                if (rootAssets.contains("guitar_v1.gbank")) {
                    val bytes = appCtx.assets.open("samples/guitar_v1.gbank").use { it.readBytes() }
                    if (NativeGuitarEngineBridge.nativeLoadGbank(h, bytes)) {
                        return@execute
                    }
                }
                // 2. Fallback to individual WAV anchors
                val files = appCtx.assets.list("samples/acoustic") ?: return@execute
                for (name in files) {
                    val m = Regex("^midi_(\\d+)\\.wav$", RegexOption.IGNORE_CASE).matchEntire(name) ?: continue
                    val midi = m.groupValues[1].toIntOrNull() ?: continue
                    val bytes = appCtx.assets.open("samples/acoustic/$name").use { it.readBytes() }
                    val parsed = AcousticGuitarSynthesizer.WavSampleParser.parsePcm16MonoWav(bytes) ?: continue
                    NativeGuitarEngineBridge.nativeRegisterWavZone(
                        h, midi, parsed.first, parsed.first.size, parsed.second
                    )
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun inferGuitarStringChannel(midi: Int): Int = when {
        midi < 45 -> 6
        midi < 50 -> 5
        midi < 55 -> 4
        midi < 59 -> 3
        midi < 64 -> 2
        else -> 1
    }

    override fun pluckFrequency(freqHz: Double, durationSec: Double, gain: Double, brightness: Double) {
        val h = nativeHandle
        if (h == 0L) return
        wakeForAudio()
        val warmth = ((1.0 - brightness).coerceIn(0.002, 0.02) * 28.0).coerceIn(0.18, 0.30)
        val approxMidi = (69.0 + 12.0 * (ln(freqHz.coerceAtLeast(30.0) / 440.0) / ln(2.0))).roundToInt()
        val strCh = inferGuitarStringChannel(approxMidi)
        NativeGuitarEngineBridge.nativePluckNote(
            h, freqHz.toFloat(), durationSec.toFloat(), gain.toFloat(), warmth.toFloat(),
            strCh, isBass = false, exactPitch = true
        )
    }

    override fun pluckMidi(midi: Int, durationSec: Double, gain: Double) {
        val h = nativeHandle
        if (h == 0L) return
        wakeForAudio()
        val hz = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
        val strCh = inferGuitarStringChannel(midi)
        val warmth = if (midi < 48) 0.27 else if (midi < 60) 0.23 else 0.19
        NativeGuitarEngineBridge.nativePluckNote(
            h, hz.toFloat(), durationSec.toFloat(), gain.toFloat(), warmth.toFloat(),
            strCh, isBass = false, exactPitch = false
        )
    }

    override fun pluckLeadMidi(midi: Int, durationSec: Double, gain: Double) {
        val h = nativeHandle
        if (h == 0L) return
        wakeForAudio()
        val hz = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
        NativeGuitarEngineBridge.nativePluckNote(
            h, hz.toFloat(), durationSec.toFloat(), gain.toFloat(), 0.18f,
            8 + (midi and 3), isBass = false, exactPitch = false
        )
    }

    override fun playBassMidi(midi: Int, durationSec: Double, gain: Double) {
        val h = nativeHandle
        if (h == 0L) return
        wakeForAudio()
        val hz = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
        NativeGuitarEngineBridge.nativePluckNote(
            h, hz.toFloat(), durationSec.toFloat(), gain.toFloat(), 0.38f,
            7, isBass = true, exactPitch = false
        )
    }

    override fun strumMidiNotes(midis: List<Int>, gain: Double, upstroke: Boolean) {
        val h = nativeHandle
        if (h == 0L || midis.isEmpty()) return
        wakeForAudio()
        val arr = midis.take(6).toIntArray()
        NativeGuitarEngineBridge.nativeStrumChord(h, arr, arr.size, gain.toFloat(), upstroke)
    }

    override fun auditionCppFxRiff() {
        val riffMidis = listOf(40, 47, 52, 55, 59, 64, 67, 64)
        workerExecutor.execute {
            riffMidis.forEach { m ->
                pluckMidi(m, 1.25, 0.36)
                try {
                    Thread.sleep(240L)
                } catch (_: InterruptedException) {
                    return@execute
                }
            }
        }
    }

    override fun playSuccessChime() {
        val h = nativeHandle
        if (h == 0L) return
        wakeForAudio()
        NativeGuitarEngineBridge.nativePlayChime(h)
    }

    override fun playDrumHit(type: String) {
        val h = nativeHandle
        if (h == 0L) return
        wakeForAudio()
        val drumId = when (type.lowercase()) {
            "kick" -> 1
            "snare" -> 2
            "hihat" -> 3
            "rim" -> 4
            "accent" -> 5
            "click" -> 6
            "chuck" -> 7
            else -> 3
        }
        NativeGuitarEngineBridge.nativePlayDrum(h, drumId, 1.0f)
    }

    override fun generateSyntheticGuitarFrame(freqHz: Double, sr: Int, count: Int): ShortArray {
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
    private fun createCompatibleAudioRecord(sr: Int, bufferSize: Int, preferVoiceComm: Boolean = false): AudioRecord? {
        val sources = if (preferVoiceComm) {
            listOf(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.UNPROCESSED,
                MediaRecorder.AudioSource.MIC
            )
        } else {
            listOf(
                MediaRecorder.AudioSource.UNPROCESSED,
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.MIC
            )
        }
        for (src in sources) {
            try {
                val rec = AudioRecord(
                    src, sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufferSize
                )
                if (rec.state == AudioRecord.STATE_INITIALIZED) return rec
                rec.release()
            } catch (_: Throwable) {
            }
        }
        return null
    }

    @SuppressLint("MissingPermission")
    override fun startMicrophoneStream(
        sr: Int,
        enableAec: Boolean,
        onPcmFrame: (ShortArray, Int) -> Unit
    ): Boolean {
        stopMicrophoneStream()
        val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) return false
        val record = createCompatibleAudioRecord(sr, max(minBuf * 2, 4096), preferVoiceComm = enableAec) ?: return false
        val aec: AcousticEchoCanceler? = if (enableAec && AcousticEchoCanceler.isAvailable()) {
            try {
                AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true }
            } catch (_: Throwable) {
                null
            }
        } else null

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
                try { aec?.release() } catch (_: Throwable) {}
                try { record.stop() } catch (_: Throwable) {}
                record.release()
            }
        }, "GuitaTuna-NativeMicCapture").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
        return true
    }

    @SuppressLint("MissingPermission")
    override fun startFxPracticeRecorder(onLevelUpdate: (Float) -> Unit): Boolean {
        stopMicrophoneStream()
        val sr = 48000
        val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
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
                try { record.stop() } catch (_: Throwable) {}
                record.release()
                val rawBytes = byteOut.toByteArray()
                val shorts = ShortArray(rawBytes.size / 2) { idx ->
                    ((rawBytes[idx * 2].toInt() and 0xFF) or (rawBytes[idx * 2 + 1].toInt() shl 8)).toShort()
                }
                if (shorts.isNotEmpty()) recordedTakePcm = shorts
            }
        }, "GuitaTuna-NativeFxRecorder").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
        return true
    }

    override fun playLastRecordedTake() {
        val take = recordedTakePcm ?: return
        if (take.isEmpty()) return
        val h = nativeHandle
        if (h == 0L) return
        // Register recorded take temporarily or play via dedicated track in future Wave;
        // for Wave 1 play via AudioTrack fallback cleanly or register take zone
        val floats = FloatArray(take.size) { i -> (take[i] / 32768.0f) * 0.92f }
        workerExecutor.execute {
            val track = android.media.AudioTrack.Builder()
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(recordedTakeSampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(android.media.AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(take.size * 2)
                .build()
            try {
                track.write(take, 0, take.size)
                track.play()
                Thread.sleep((floats.size * 1000L) / recordedTakeSampleRate + 80L)
            } catch (_: Throwable) {
            } finally {
                try { track.stop() } catch (_: Throwable) {}
                track.release()
            }
        }
    }

    override fun stopMicrophoneStream() {
        isRecording = false
        try {
            recordThread?.join(280)
        } catch (_: Throwable) {
        }
        recordThread = null
    }

    override fun shutdown() {
        stopSongPlayback()
        stopMetronome()
        stopMicrophoneStream()
        mainHandler.removeCallbacks(transportPoller)
        pollerScheduled = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            deviceCallback?.let { cb ->
                try {
                    audioManager?.unregisterAudioDeviceCallback(cb)
                } catch (_: Throwable) {
                }
            }
        }
        deviceCallback = null
        val h = nativeHandle
        nativeHandle = 0L
        if (h != 0L) {
            NativeGuitarEngineBridge.nativeDestroy(h)
        }
        workerExecutor.shutdownNow()
    }
}
