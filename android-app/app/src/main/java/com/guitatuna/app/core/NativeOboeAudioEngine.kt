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
import android.os.Handler
import android.os.Looper
import com.guitatuna.app.data.SongItem
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * C++17 + Google Oboe 低延迟吉他音乐引擎实现（Stabilization + V1.1）：
 * - 按需懒启动 Oboe 音频流：冷启动停留调音台 0 空转耗电；首次发声自动唤醒，静音 500ms 或切后台自动 pause；
 * - 使用 ReentrantReadWriteLock 严密守护 nativeHandle 与后台资产加载线程生命周期，彻底消除 JNI UAF；
 * - 优先加载 OTA 热更新包 `filesDir/ota_audio/active.gbank`，失败或未配置自动回退 APK 内置 `guitar_v1.gbank`；
 * - 全双工/诊断 Telemetry 对齐 `nativeReadDiagnostics` 实时输出。
 */
class NativeOboeAudioEngine(context: Context) : GuitarAudioEngine {

    override val engineName: String = "NativeOboeC++17"

    private val appContext: Context = context.applicationContext
    private val handleLock = ReentrantReadWriteLock()

    @Volatile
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
    private val diagStats = LongArray(12)
    private val streamStats = LongArray(4)
    private val v16DiagStats = LongArray(12)

    @Volatile
    private var streamStarted = false

    @Volatile
    private var streamPaused = false

    @Volatile
    private var speakerOptEnabled = true

    @Volatile
    private var manualSpeakerOverride = false

    @Volatile
    private var guitarTimbreMode = 0 // 0=Auto, 1=Nylon, 2=Steel

    @Volatile
    private var masterTrimDb = 0f

    @Volatile
    private var samplePackSource = "Pending"

    @Volatile
    private var outputRouteLabel = "待确认输出路由（保守直通）"

    @Volatile
    private var routeSourceLabel = RouteConfirmationSource.UNCONFIRMED_CONSERVATIVE.displayLabel

    @Volatile
    private var confirmedDeviceId = 0

    @Volatile
    private var routeConfirmedAtMs = 0L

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
    private val micLock = Any()

    @Volatile
    private var recordedTakePcm: ShortArray? = null

    @Volatile
    private var recordedTakeSampleRate: Int = 48000

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var deviceCallback: AudioDeviceCallback? = null

    private inline fun <T> withReadHandle(defaultValue: T, block: (Long) -> T): T {
        return handleLock.read {
            val h = nativeHandle
            if (h == 0L) defaultValue else block(h)
        }
    }

    fun isNativeReady(): Boolean = withReadHandle(false) { it != 0L }

    private val transportPoller = object : Runnable {
        override fun run() {
            var shouldStop = false
            withReadHandle(Unit) { h ->
                if (!streamStarted) {
                    shouldStop = true
                    return@withReadHandle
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
                        shouldStop = true
                    }
                } else {
                    idleQuietTicks = 0
                }
            }

            if (shouldStop) {
                pollerScheduled = false
                return
            }
            mainHandler.postDelayed(this, 16L)
        }
    }

    init {
        registerAudioRoutingDetector()
    }

    private fun registerAudioRoutingDetector() {
        val am = audioManager ?: return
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
        val candidates = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { dev ->
            OutputDeviceCandidate(
                id = dev.id,
                type = dev.type,
                productName = dev.productName?.toString().orEmpty()
            )
        }
        var streamDevId = 0
        if (streamStarted) {
            withReadHandle(Unit) { h ->
                NativeGuitarEngineBridge.nativeReadV16Diagnostics(h, v16DiagStats)
                streamDevId = v16DiagStats[0].toInt().coerceAtLeast(0)
            }
        }
        val resolved = AudioRouteResolver.resolve(candidates, streamDevId)
        outputRouteLabel = resolved.label
        routeSourceLabel = resolved.source.displayLabel
        confirmedDeviceId = resolved.confirmedDeviceId
        routeConfirmedAtMs = System.currentTimeMillis()

        if (manualSpeakerOverride) return
        val autoSpeaker = resolved.speakerOptRecommended
        speakerOptEnabled = autoSpeaker
        withReadHandle(Unit) { h ->
            NativeGuitarEngineBridge.nativeSetSpeakerOptimization(h, autoSpeaker)
        }
    }

    @Synchronized
    fun ensureStarted(): Boolean {
        var didOpenOrResume = false
        val ready = withReadHandle(false) { h ->
            if (!streamStarted) {
                streamStarted = NativeGuitarEngineBridge.nativeStartStream(h)
                streamPaused = false
                if (streamStarted) {
                    NativeGuitarEngineBridge.nativeSetSpeakerOptimization(h, speakerOptEnabled)
                    NativeGuitarEngineBridge.nativeSetGuitarTimbre(h, guitarTimbreMode)
                    NativeGuitarEngineBridge.nativeSetMasterTrimDb(h, masterTrimDb)
                    didOpenOrResume = true
                }
            } else if (streamPaused) {
                NativeGuitarEngineBridge.nativeResumeStream(h)
                streamPaused = false
                didOpenOrResume = true
            }
            streamStarted
        }
        if (didOpenOrResume) {
            audioManager?.let { syncRouteWithOutputDevice(it) }
        }
        return ready
    }

    private fun wakeForAudio() {
        if (!ensureStarted()) return
        idleQuietTicks = 0
        if (!pollerScheduled) {
            pollerScheduled = true
            mainHandler.post(transportPoller)
        }
    }

    override fun onAppBackgrounded() {
        stopMicrophoneStream()
        // 退后台后没有前台服务保活，必须停掉节拍器与正在播放的歌曲，杜绝后台持续发声。
        stopMetronome()
        stopSongPlayback()
        mainHandler.removeCallbacks(transportPoller)
        pollerScheduled = false
        withReadHandle(Unit) { h ->
            if (streamStarted && !streamPaused) {
                NativeGuitarEngineBridge.nativePauseStream(h)
                streamPaused = true
            }
        }
    }

    override fun setGuitarTimbreMode(mode: Int) {
        val safe = mode.coerceIn(0, 4)
        guitarTimbreMode = safe
        withReadHandle(Unit) { h ->
            NativeGuitarEngineBridge.nativeSetGuitarTimbre(h, safe)
        }
    }

    override fun getGuitarTimbreMode(): Int = guitarTimbreMode

    override fun setMasterTrimDb(db: Float) {
        val safe = db.coerceIn(-6f, 6f)
        masterTrimDb = safe
        withReadHandle(Unit) { h ->
            NativeGuitarEngineBridge.nativeSetMasterTrimDb(h, safe)
        }
    }

    override fun readDiagnostics(): AudioEngineDiagnostics {
        var filled = false
        withReadHandle(Unit) { h ->
            NativeGuitarEngineBridge.nativeReadDiagnostics(h, diagStats)
            NativeGuitarEngineBridge.nativeGetStreamStats(h, streamStats)
            NativeGuitarEngineBridge.nativeReadV16Diagnostics(h, v16DiagStats)
            filled = true
        }
        if (!filled) {
            return AudioEngineDiagnostics(
                activeEngine = engineName,
                isNativeActive = false,
                audioApi = "Unavailable",
                sharingMode = "Unknown",
                streamState = "Closed",
                sampleRateHz = 48000,
                framesPerBurst = 0,
                bufferSizeFrames = 0,
                bufferCapacityFrames = 0,
                xrunCount = 0L,
                bufferTuneCount = 0L,
                loadedZones = 0,
                activeVoices = 0,
                realSamplesActive = false,
                samplePackSource = samplePackSource,
                guitarTimbreMode = guitarTimbreMode,
                outputRoute = outputRouteLabel,
                routeSource = routeSourceLabel
            )
        }
        val latestDevId = v16DiagStats[0].toInt().coerceAtLeast(0)
        if (streamStarted && latestDevId > 0 && latestDevId != confirmedDeviceId) {
            audioManager?.let { syncRouteWithOutputDevice(it) }
        }
        val sharingStr = when (diagStats[5].toInt()) {
            0 -> "Exclusive"
            1 -> "Shared"
            else -> "Pending (Lazy)"
        }
        val apiStr = when (diagStats[6].toInt()) {
            1 -> "OpenSL ES"
            2 -> "AAudio"
            else -> if (streamStarted) "Oboe Auto" else "Standby (Lazy Open)"
        }
        val stateStr = when (diagStats[7].toInt()) {
            1 -> "Started"
            2 -> "Paused (Power-Save)"
            3 -> "Reconnecting"
            else -> "Standby (Closed)"
        }
        val perfStr = when (v16DiagStats[1].toInt()) {
            2 -> "LowLatency"
            1 -> "PowerSaving"
            else -> if (streamStarted) "None" else "Standby"
        }
        val srHz = diagStats[0].toInt().coerceAtLeast(8000)
        val bufFrames = diagStats[2].toInt()
        val latMs = if (bufFrames > 0) (bufFrames * 1000.0) / srHz.toDouble() else 0.0
        return AudioEngineDiagnostics(
            activeEngine = engineName,
            isNativeActive = true,
            audioApi = apiStr,
            sharingMode = sharingStr,
            streamState = stateStr,
            sampleRateHz = srHz,
            framesPerBurst = diagStats[1].toInt(),
            bufferSizeFrames = bufFrames,
            bufferCapacityFrames = diagStats[3].toInt(),
            xrunCount = diagStats[4],
            bufferTuneCount = diagStats[11],
            loadedZones = diagStats[8].toInt(),
            activeVoices = diagStats[9].toInt(),
            realSamplesActive = diagStats[10] != 0L,
            samplePackSource = samplePackSource,
            guitarTimbreMode = guitarTimbreMode,
            outputRoute = outputRouteLabel,
            callbackAvgUs = v16DiagStats[3],
            callbackMaxUs = v16DiagStats[4],
            activeDeviceId = confirmedDeviceId,
            routeSource = routeSourceLabel,
            performanceMode = perfStr,
            routeConfirmedAtMs = routeConfirmedAtMs,
            callbackCount = v16DiagStats[2],
            callbackP999Us = v16DiagStats[5],
            callbackPeriodUs = v16DiagStats[9],
            callbackOver50PctCount = v16DiagStats[6],
            callbackOver80PctCount = v16DiagStats[7],
            callbackOver100PctCount = v16DiagStats[8],
            estimatedLatencyMs = latMs,
            exciterInputPeak = v16DiagStats[10] / 1000f,
            exciterOutputPeak = v16DiagStats[11] / 1000f
        )
    }

    override fun readRecentReferencePcm(outMono: FloatArray, maxFrames: Int): Int {
        val req = maxFrames.coerceIn(0, outMono.size)
        if (req <= 0) return 0
        return withReadHandle(0) { h ->
            NativeGuitarEngineBridge.nativeReadReferenceMono(h, outMono, req)
        }
    }

    override fun referenceSampleRateHz(): Int {
        val sr = diagStats[0].toInt()
        return if (sr >= 8000) sr else 48000
    }

    override fun syncOtaSamplePack(context: Context, studioBaseUrl: String): Result<String> {
        return Result.failure(UnsupportedOperationException("Offline-only build: OTA network downloads disabled"))
    }

    override fun syncHdSamplePack(
        context: Context,
        studioBaseUrl: String,
        onProgress: (Int) -> Unit
    ): Result<String> {
        return Result.failure(UnsupportedOperationException("Offline-only build: OTA network downloads disabled"))
    }

    override fun clearOtaSamplePackAndRestoreBundled(context: Context): Result<String> {
        return try {
            val otaFile = File(context.applicationContext.filesDir, "ota_audio/active.gbank")
            if (otaFile.exists()) otaFile.delete()
            val bytes = context.applicationContext.assets.open("samples/guitar_v1.gbank").use { it.readBytes() }
            val ok = withReadHandle(false) { h ->
                NativeGuitarEngineBridge.nativeLoadGbank(h, bytes)
            }
            if (!ok) return Result.failure(IllegalStateException("内置音源恢复失败"))
            samplePackSource = "APK:guitar_v1.gbank (${bytes.size / 1024} KB)"
            val zones = readDiagnostics().loadedZones
            Result.success("已恢复内置轻量版（$zones 音区），空间已释放")
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    override fun isHdPackActive(): Boolean {
        val zones = readDiagnostics().loadedZones
        return zones >= 150 || samplePackSource.startsWith("HD:") ||
            File(appContext.filesDir, "ota_audio/active.gbank").let { it.exists() && it.length() > 6L * 1024L * 1024L }
    }

    override fun hasRecordedTake(): Boolean = (recordedTakePcm?.size ?: 0) > 1024

    override fun getRecordedDurationSec(): Double {
        val len = recordedTakePcm?.size ?: 0
        val sr = recordedTakeSampleRate.coerceAtLeast(8000)
        return ((len.toDouble() / sr) * 10.0).roundToInt() / 10.0
    }

    override fun allNotesOff() {
        withReadHandle(Unit) { h -> NativeGuitarEngineBridge.nativeAllNotesOff(h) }
    }

    override fun startMetronome(bpm: Int, beatsPerBar: Int, onBeat: (Int) -> Unit) {
        metronomeBeatListener = onBeat
        lastReportedMetroBeat = -1
        metronomeRunning = true
        wakeForAudio()
        withReadHandle(Unit) { h -> NativeGuitarEngineBridge.nativeStartMetronome(h, bpm, beatsPerBar) }
    }

    override fun updateMetronome(bpm: Int, beatsPerBar: Int) {
        withReadHandle(Unit) { h -> NativeGuitarEngineBridge.nativeUpdateMetronome(h, bpm, beatsPerBar) }
    }

    override fun stopMetronome() {
        metronomeRunning = false
        metronomeBeatListener = null
        withReadHandle(Unit) { h -> NativeGuitarEngineBridge.nativeStopMetronome(h) }
    }

    override fun setSpeakerOptimization(enabled: Boolean) {
        manualSpeakerOverride = true
        speakerOptEnabled = enabled
        withReadHandle(Unit) { h -> NativeGuitarEngineBridge.nativeSetSpeakerOptimization(h, enabled) }
    }

    override fun isSpeakerOptimizationEnabled(): Boolean = speakerOptEnabled

    override fun prewarmSongAudio(song: SongItem, transpose: Int) {
        if (compiledPlanCache.containsKey(song.id) || workerExecutor.isShutdown) return
        try {
            workerExecutor.execute {
                if (compiledPlanCache.size > 40) compiledPlanCache.clear()
                compiledPlanCache[song.id] = PlaybackPlanCompiler.compile(song)
            }
        } catch (_: Throwable) {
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
        if (!ScoreTrustPolicy.canPlayMultiTrackBacking(song)) {
            stopSongPlayback()
            return
        }
        val plan = compiledPlanCache.getOrPut(song.id) { PlaybackPlanCompiler.compile(song) }
        currentBarChords = plan.barChords
        lastReportedSongBar = -1
        lastReportedSongBeat = -1
        songProgressListener = onProgress
        songRunning = true
        setMasterTrimDb(song.loudnessTrimDb)
        wakeForAudio()
        withReadHandle(Unit) { h ->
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
    }

    override fun updateSongPlaybackParams(
        loopStartBar: Int,
        loopEndBar: Int,
        speed: Double,
        transpose: Int,
        mutedStems: Set<StemKind>
    ) {
        withReadHandle(Unit) { h ->
            NativeGuitarEngineBridge.nativeUpdateSongParams(
                h,
                loopStartBar,
                loopEndBar,
                speed,
                transpose,
                PlaybackPlanCompiler.muteMaskFromStems(mutedStems)
            )
        }
    }

    override fun stopSongPlayback() {
        songRunning = false
        songProgressListener = null
        setMasterTrimDb(0f)
        withReadHandle(Unit) { h -> NativeGuitarEngineBridge.nativeStopSong(h) }
    }

    override fun loadBundledSamplesAsync(context: Context) {
        if (!isNativeReady() || workerExecutor.isShutdown) return
        val appCtx = context.applicationContext
        try {
            workerExecutor.execute {
                try {
                    // 1. Prefer verified OTA .gbank if present
                    val otaFile = File(appCtx.filesDir, "ota_audio/active.gbank")
                    if (otaFile.exists() && otaFile.length() > 64L) {
                        val otaBytes = otaFile.readBytes()
                        val okOta = withReadHandle(false) { h ->
                            NativeGuitarEngineBridge.nativeLoadGbank(h, otaBytes)
                        }
                        if (okOta) {
                            samplePackSource = "OTA:active.gbank (${otaBytes.size / 1024} KB)"
                            return@execute
                        } else {
                            // Corrupt OTA fallback cleanup
                            otaFile.delete()
                        }
                    }

                    // 2. Fallback to bundled APK assets/samples/guitar_v1.gbank
                    val rootAssets = appCtx.assets.list("samples") ?: emptyArray()
                    if (rootAssets.contains("guitar_v1.gbank")) {
                        val bytes = appCtx.assets.open("samples/guitar_v1.gbank").use { it.readBytes() }
                        val okAsset = withReadHandle(false) { h ->
                            NativeGuitarEngineBridge.nativeLoadGbank(h, bytes)
                        }
                        if (okAsset) {
                            samplePackSource = "APK:guitar_v1.gbank (${bytes.size / 1024} KB)"
                            return@execute
                        }
                    }

                    // 3. Batch WAV fallback (single pointer swap via SampleBank::commitBatch)
                    val files = appCtx.assets.list("samples/acoustic") ?: return@execute
                    var registered = 0
                    withReadHandle(Unit) { h ->
                        NativeGuitarEngineBridge.nativeBeginWavBatch(h)
                    }
                    for (name in files) {
                        val m = Regex("^midi_(\\d+)\\.wav$", RegexOption.IGNORE_CASE).matchEntire(name) ?: continue
                        val midi = m.groupValues[1].toIntOrNull() ?: continue
                        val bytes = appCtx.assets.open("samples/acoustic/$name").use { it.readBytes() }
                        val parsed = AcousticGuitarSynthesizer.WavSampleParser.parsePcm16MonoWav(bytes) ?: continue
                        val added = withReadHandle(false) { h ->
                            NativeGuitarEngineBridge.nativeAddWavZoneBatch(
                                h, midi, parsed.first, parsed.first.size, parsed.second
                            )
                        }
                        if (added) registered += 1
                    }
                    withReadHandle(Unit) { h ->
                        NativeGuitarEngineBridge.nativeCommitWavBatch(h)
                    }
                    if (registered > 0) {
                        samplePackSource = "APK:acoustic_wav_batch ($registered zones)"
                    }
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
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
        if (!isNativeReady()) return
        wakeForAudio()
        val warmth = ((1.0 - brightness).coerceIn(0.002, 0.02) * 28.0).coerceIn(0.18, 0.30)
        val approxMidi = (69.0 + 12.0 * (ln(freqHz.coerceAtLeast(30.0) / 440.0) / ln(2.0))).roundToInt()
        val strCh = inferGuitarStringChannel(approxMidi)
        withReadHandle(Unit) { h ->
            NativeGuitarEngineBridge.nativePluckNote(
                h, freqHz.toFloat(), durationSec.toFloat(), gain.toFloat(), warmth.toFloat(),
                strCh, isBass = false, exactPitch = true
            )
        }
    }

    override fun pluckMidi(midi: Int, durationSec: Double, gain: Double) {
        if (!isNativeReady()) return
        wakeForAudio()
        val hz = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
        val strCh = inferGuitarStringChannel(midi)
        val warmth = if (midi < 48) 0.27 else if (midi < 60) 0.23 else 0.19
        withReadHandle(Unit) { h ->
            NativeGuitarEngineBridge.nativePluckNote(
                h, hz.toFloat(), durationSec.toFloat(), gain.toFloat(), warmth.toFloat(),
                strCh, isBass = false, exactPitch = false
            )
        }
    }

    override fun pluckString(
        stringNum: Int,
        midi: Int,
        durationSec: Double,
        gain: Double,
        warmth: Double,
        isBass: Boolean
    ) {
        if (!isNativeReady()) return
        wakeForAudio()
        val clampedMidi = midi.coerceIn(24, 96)
        val hz = 440.0 * 2.0.pow((clampedMidi - 69.0) / 12.0)
        val ch = if (isBass) 7 else stringNum.coerceIn(1, 6)
        val safeGain = gain.toFloat().coerceIn(0.05f, 0.95f)
        val safeWarmth = warmth.toFloat().coerceIn(0.08f, 0.55f)
        withReadHandle(Unit) { h ->
            NativeGuitarEngineBridge.nativePluckNote(
                h, hz.toFloat(), durationSec.toFloat(), safeGain, safeWarmth,
                ch, isBass = isBass, exactPitch = false
            )
        }
    }

    override fun pluckReferenceFrequency(
        stringNum: Int,
        freqHz: Double,
        durationSec: Double,
        gain: Double,
        warmth: Double,
        isBass: Boolean
    ) {
        if (!isNativeReady()) return
        wakeForAudio()
        val ch = if (isBass) 7 else stringNum.coerceIn(1, 6)
        val safeGain = gain.toFloat().coerceIn(0.05f, 0.95f)
        val safeWarmth = warmth.toFloat().coerceIn(0.08f, 0.55f)
        withReadHandle(Unit) { h ->
            NativeGuitarEngineBridge.nativePluckNote(
                h, freqHz.toFloat(), durationSec.toFloat(), safeGain, safeWarmth,
                ch, isBass = isBass, exactPitch = true
            )
        }
    }

    override fun pluckLeadMidi(midi: Int, durationSec: Double, gain: Double) {
        if (!isNativeReady()) return
        wakeForAudio()
        val hz = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
        withReadHandle(Unit) { h ->
            NativeGuitarEngineBridge.nativePluckNote(
                h, hz.toFloat(), durationSec.toFloat(), gain.toFloat(), 0.18f,
                8 + (midi and 3), isBass = false, exactPitch = false
            )
        }
    }

    override fun playBassMidi(midi: Int, durationSec: Double, gain: Double) {
        if (!isNativeReady()) return
        wakeForAudio()
        val hz = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
        withReadHandle(Unit) { h ->
            NativeGuitarEngineBridge.nativePluckNote(
                h, hz.toFloat(), durationSec.toFloat(), gain.toFloat(), 0.38f,
                7, isBass = true, exactPitch = false
            )
        }
    }

    override fun strumMidiNotes(midis: List<Int>, gain: Double, upstroke: Boolean) {
        if (midis.isEmpty() || !isNativeReady()) return
        wakeForAudio()
        val arr = midis.take(6).toIntArray()
        withReadHandle(Unit) { h ->
            NativeGuitarEngineBridge.nativeStrumChord(h, arr, arr.size, gain.toFloat(), upstroke)
        }
    }

    override fun auditionCppFxRiff() {
        if (workerExecutor.isShutdown) return
        val riffMidis = listOf(40, 47, 52, 55, 59, 64, 67, 64)
        try {
            workerExecutor.execute {
                riffMidis.forEach { m ->
                    if (!isNativeReady()) return@execute
                    pluckMidi(m, 1.25, 0.36)
                    try {
                        Thread.sleep(240L)
                    } catch (_: InterruptedException) {
                        return@execute
                    }
                }
            }
        } catch (_: Throwable) {
        }
    }

    override fun playSuccessChime() {
        if (!isNativeReady()) return
        wakeForAudio()
        withReadHandle(Unit) { h -> NativeGuitarEngineBridge.nativePlayChime(h) }
    }

    override fun playDrumHit(type: String) {
        if (!isNativeReady()) return
        wakeForAudio()
        val drumId = when (type.lowercase()) {
            "kick" -> 1
            "snare" -> 2
            "hihat", "closed_hihat" -> 3
            "rim", "crossstick" -> 4
            "accent" -> 5
            "click" -> 6
            "chuck" -> 7
            "chime" -> 8
            "open_hihat", "openhat" -> 9
            "crash" -> 10
            "ride" -> 11
            else -> 3
        }
        withReadHandle(Unit) { h -> NativeGuitarEngineBridge.nativePlayDrum(h, drumId, 1.0f) }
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
        onError: ((String) -> Unit)?,
        onPcmFrame: (ShortArray, Int) -> Unit
    ): Boolean = synchronized(micLock) {
        stopMicrophoneStreamLocked()
        val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) return@synchronized false
        val record = createCompatibleAudioRecord(sr, max(minBuf * 2, 4096), preferVoiceComm = enableAec)
            ?: return@synchronized false
        val aec: AcousticEchoCanceler? = if (enableAec && AcousticEchoCanceler.isAvailable()) {
            try {
                AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true }
            } catch (_: Throwable) {
                null
            }
        } else null

        val startedOk = try {
            record.startRecording()
            record.recordingState == AudioRecord.RECORDSTATE_RECORDING
        } catch (_: Throwable) {
            false
        }
        if (!startedOk) {
            try { aec?.release() } catch (_: Throwable) {}
            try { record.stop() } catch (_: Throwable) {}
            try { record.release() } catch (_: Throwable) {}
            return@synchronized false
        }

        isRecording = true
        recordThread = Thread({
            val readBuf = ShortArray(1024)
            try {
                while (isRecording) {
                    val read = record.read(readBuf, 0, readBuf.size)
                    if (read > 0) {
                        onPcmFrame(readBuf, read)
                    } else if (read < 0) {
                        isRecording = false
                        mainHandler.post { onError?.invoke("mic_read_error_$read") }
                        break
                    }
                }
            } catch (_: Throwable) {
                if (isRecording) {
                    isRecording = false
                    mainHandler.post { onError?.invoke("mic_exception") }
                }
            } finally {
                try { aec?.release() } catch (_: Throwable) {}
                try { record.stop() } catch (_: Throwable) {}
                record.release()
            }
        }, "GuitaTuna-NativeMicCapture").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
        true
    }

    @SuppressLint("MissingPermission")
    override fun startFxPracticeRecorder(onLevelUpdate: (Float) -> Unit): Boolean = synchronized(micLock) {
        stopMicrophoneStreamLocked()
        val sr = 48000
        val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) return@synchronized false
        val record = createCompatibleAudioRecord(sr, max(minBuf * 2, 8192)) ?: return@synchronized false
        val startedOk = try {
            record.startRecording()
            record.recordingState == AudioRecord.RECORDSTATE_RECORDING
        } catch (_: Throwable) {
            false
        }
        if (!startedOk) {
            try { record.stop() } catch (_: Throwable) {}
            try { record.release() } catch (_: Throwable) {}
            return@synchronized false
        }
        recordedTakeSampleRate = sr

        isRecording = true
        recordThread = Thread({
            val readBuf = ShortArray(1024)
            val byteOut = ByteArrayOutputStream(sr * 2 * 25)
            val maxSamples = sr * 25
            var captured = 0
            try {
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
                    } else if (n < 0) {
                        isRecording = false
                        break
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
        true
    }

    override fun playLastRecordedTake() {
        val take = recordedTakePcm ?: return
        if (take.isEmpty() || workerExecutor.isShutdown || !isNativeReady()) return
        val floats = FloatArray(take.size) { i -> (take[i] / 32768.0f) * 0.92f }
        try {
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
        } catch (_: Throwable) {
        }
    }

    override fun stopMicrophoneStream() {
        synchronized(micLock) {
            stopMicrophoneStreamLocked()
        }
    }

    private fun stopMicrophoneStreamLocked() {
        isRecording = false
        val t = recordThread
        recordThread = null
        if (t != null) {
            try {
                t.interrupt()
                t.join(320)
            } catch (_: Throwable) {
            }
        }
    }

    override fun shutdown() {
        stopSongPlayback()
        stopMetronome()
        stopMicrophoneStream()
        mainHandler.removeCallbacks(transportPoller)
        pollerScheduled = false
        deviceCallback?.let { cb ->
            try {
                audioManager?.unregisterAudioDeviceCallback(cb)
            } catch (_: Throwable) {
            }
        }
        deviceCallback = null

        workerExecutor.shutdown()
        try {
            workerExecutor.awaitTermination(350, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
        }
        workerExecutor.shutdownNow()

        val handleToDestroy = handleLock.write {
            val h = nativeHandle
            nativeHandle = 0L
            h
        }
        if (handleToDestroy != 0L) {
            NativeGuitarEngineBridge.nativeDestroy(handleToDestroy)
        }
    }

    companion object {
        @androidx.annotation.VisibleForTesting
        internal fun atomicReplaceFile(
            finalFile: File,
            bytes: ByteArray,
            renameAction: (File, File) -> Boolean = { src, dst -> src.renameTo(dst) }
        ): Boolean {
            val parent = finalFile.parentFile ?: return false
            if (!parent.exists() && !parent.mkdirs()) return false
            val tmpFile = File(parent, "${finalFile.name}.tmp")
            val bakFile = File(parent, "${finalFile.name}.bak")
            return try {
                tmpFile.writeBytes(bytes)
                var hadBackup = false
                if (finalFile.exists()) {
                    if (bakFile.exists() && !bakFile.delete()) {
                        tmpFile.delete()
                        return false
                    }
                    if (!renameAction(finalFile, bakFile)) {
                        tmpFile.delete()
                        return false
                    }
                    hadBackup = true
                }
                if (renameAction(tmpFile, finalFile)) {
                    if (hadBackup) bakFile.delete()
                    true
                } else {
                    if (hadBackup && bakFile.exists()) {
                        renameAction(bakFile, finalFile)
                    }
                    tmpFile.delete()
                    false
                }
            } catch (_: Throwable) {
                runCatching { tmpFile.delete() }
                false
            }
        }
    }
}
