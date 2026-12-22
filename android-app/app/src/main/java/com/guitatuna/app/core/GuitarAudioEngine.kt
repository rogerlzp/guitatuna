package com.guitatuna.app.core

import android.content.Context
import com.guitatuna.app.data.SongItem

/**
 * 音频引擎实时诊断与遥测快照 (AE-106 / Wave D)
 */
data class AudioEngineDiagnostics(
    val activeEngine: String,
    val isNativeActive: Boolean,
    val audioApi: String,
    val sharingMode: String,
    val streamState: String,
    val sampleRateHz: Int,
    val framesPerBurst: Int,
    val bufferSizeFrames: Int,
    val bufferCapacityFrames: Int,
    val xrunCount: Long,
    val bufferTuneCount: Long,
    val loadedZones: Int,
    val activeVoices: Int,
    val realSamplesActive: Boolean,
    val samplePackSource: String,
    val guitarTimbreMode: Int,
    val outputRoute: String,
    val callbackAvgUs: Long = 0L,
    val callbackMaxUs: Long = 0L,
    val activeDeviceId: Int = 0,
    val routeSource: String = "Unconfirmed",
    val performanceMode: String = "Unknown",
    val routeConfirmedAtMs: Long = 0L,
    val callbackCount: Long = 0L,
    val callbackP999Us: Long = 0L,
    val callbackPeriodUs: Long = 0L,
    val callbackOver50PctCount: Long = 0L,
    val callbackOver80PctCount: Long = 0L,
    val callbackOver100PctCount: Long = 0L,
    val estimatedLatencyMs: Double = 0.0,
    val exciterInputPeak: Float = 0f,
    val exciterOutputPeak: Float = 0f
)

/**
 * 统一吉他音频引擎接口契约：
 * 解耦 UI 业务层与底层音频实现，支持 C++/Oboe 原生引擎 ([NativeOboeAudioEngine]) 与
 * Kotlin AudioTrack 兜底实现 ([AndroidGuitarAudioEngine]) 运行时无缝切换、OTA 热更新与 A/B 对比。
 */
interface GuitarAudioEngine {
    val engineName: String

    fun hasRecordedTake(): Boolean
    fun getRecordedDurationSec(): Double
    fun allNotesOff()

    fun startMetronome(bpm: Int, beatsPerBar: Int, onBeat: (Int) -> Unit)
    fun updateMetronome(bpm: Int, beatsPerBar: Int)
    fun stopMetronome()

    fun setSpeakerOptimization(enabled: Boolean)
    fun isSpeakerOptimizationEnabled(): Boolean

    fun prewarmSongAudio(song: SongItem, transpose: Int)
    fun startSongPlayback(
        song: SongItem,
        loopStartBar: Int,
        loopEndBar: Int,
        speed: Double,
        transpose: Int,
        mutedStems: Set<StemKind>,
        onProgress: (bar: Int, beat: Int, rawChord: String?) -> Unit
    )
    fun updateSongPlaybackParams(
        loopStartBar: Int,
        loopEndBar: Int,
        speed: Double,
        transpose: Int,
        mutedStems: Set<StemKind>
    )
    fun stopSongPlayback()

    fun loadBundledSamplesAsync(context: Context)

    fun pluckFrequency(
        freqHz: Double,
        durationSec: Double = 1.55,
        gain: Double = 0.42,
        brightness: Double = 0.995
    )
    fun pluckMidi(midi: Int, durationSec: Double = 1.55, gain: Double = 0.38)
    fun pluckString(
        stringNum: Int,
        midi: Int,
        durationSec: Double = 1.65,
        gain: Double = 0.42,
        warmth: Double = 0.22,
        isBass: Boolean = false
    ) {
        if (isBass) playBassMidi(midi, durationSec, gain) else pluckMidi(midi, durationSec, gain)
    }
    fun pluckReferenceFrequency(
        stringNum: Int,
        freqHz: Double,
        durationSec: Double = 2.05,
        gain: Double = 0.46,
        warmth: Double = 0.22,
        isBass: Boolean = false
    ) {
        pluckFrequency(
            freqHz = freqHz,
            durationSec = durationSec,
            gain = gain,
            brightness = (1.0 - (warmth / 28.0)).coerceIn(0.98, 0.998)
        )
    }
    fun pluckLeadMidi(midi: Int, durationSec: Double = 1.15, gain: Double = 0.36)
    fun playBassMidi(midi: Int, durationSec: Double = 1.25, gain: Double = 0.36)
    fun strumMidiNotes(midis: List<Int>, gain: Double = 0.28, upstroke: Boolean = false)

    fun auditionCppFxRiff()
    fun playSuccessChime()
    fun playDrumHit(type: String = "click")

    fun generateSyntheticGuitarFrame(freqHz: Double, sr: Int = 22050, count: Int = 2560): ShortArray
    fun startMicrophoneStream(
        sr: Int = 22050,
        enableAec: Boolean = false,
        onError: ((String) -> Unit)? = null,
        onPcmFrame: (ShortArray, Int) -> Unit
    ): Boolean
    fun startFxPracticeRecorder(onLevelUpdate: (Float) -> Unit): Boolean
    fun playLastRecordedTake()
    fun stopMicrophoneStream()

    fun onAppBackgrounded() {}
    fun setGuitarTimbreMode(mode: Int) {}
    fun getGuitarTimbreMode(): Int = 0
    fun setMasterTrimDb(db: Float) {}
    fun readDiagnostics(): AudioEngineDiagnostics
    fun readRecentReferencePcm(outMono: FloatArray, maxFrames: Int = outMono.size): Int = 0
    fun referenceSampleRateHz(): Int = 48000
    fun switchEngineBackend(context: Context, preferNative: Boolean): Boolean = false
    fun syncOtaSamplePack(context: Context, studioBaseUrl: String): Result<String> =
        Result.failure(UnsupportedOperationException("OTA 仅原生引擎支持"))
    fun syncHdSamplePack(
        context: Context,
        studioBaseUrl: String,
        onProgress: (Int) -> Unit = {}
    ): Result<String> = Result.failure(UnsupportedOperationException("高清音色包仅原生引擎支持"))
    fun clearOtaSamplePackAndRestoreBundled(context: Context): Result<String> =
        Result.failure(UnsupportedOperationException("仅原生引擎支持"))
    fun isHdPackActive(): Boolean = false

    fun shutdown()
}

/**
 * 支持运行期 A/B 切换 NativeOboeAudioEngine 与 LegacyKotlinAudioTrack 的代理引擎容器
 */
class SwitchableGuitarAudioEngine(
    context: Context,
    preferNative: Boolean = true
) : GuitarAudioEngine {

    private val appContext = context.applicationContext

    init {
        if (OnDeviceChordCnnVerifier.getGlobalInstance() == null) {
            val loadedV2 = try {
                appContext.assets.open("models/chord_verifier_v2.gcnn").use { stream ->
                    OnDeviceChordCnnVerifier.installGlobalModel(stream)
                    true
                }
            } catch (_: Throwable) {
                false
            }
            if (!loadedV2) {
                try {
                    appContext.assets.open("models/chord_verifier_v1.gcnn").use { stream ->
                        OnDeviceChordCnnVerifier.installGlobalModel(stream)
                    }
                } catch (_: Throwable) {
                    // Model asset optional; fall back cleanly to pure DSP verifier
                }
            }
        }
        if (ChordConfidenceCalibrator.getGlobalInstance() == null) {
            try {
                appContext.assets.open("models/chord_calibration_v1.json").use { stream ->
                    ChordConfidenceCalibrator.installGlobalFromStream(stream)
                }
            } catch (_: Throwable) {
                // Calibrator optional; falls back cleanly to raw score
            }
        }
    }

    @Volatile
    private var activeImpl: GuitarAudioEngine = createBackend(appContext, preferNative)

    private fun createBackend(ctx: Context, preferNative: Boolean): GuitarAudioEngine {
        if (preferNative && NativeGuitarEngineBridge.isNativeLoaded) {
            val nativeEngine = NativeOboeAudioEngine(ctx)
            if (nativeEngine.isNativeReady()) {
                return nativeEngine
            }
            nativeEngine.shutdown()
        }
        return AndroidGuitarAudioEngine()
    }

    override val engineName: String
        get() = activeImpl.engineName

    @Synchronized
    override fun switchEngineBackend(context: Context, preferNative: Boolean): Boolean {
        val currentIsNative = activeImpl is NativeOboeAudioEngine
        if (currentIsNative == preferNative) return true
        val prev = activeImpl
        prev.stopSongPlayback()
        prev.stopMetronome()
        prev.stopMicrophoneStream()
        prev.allNotesOff()

        val next = createBackend(context.applicationContext, preferNative)
        next.loadBundledSamplesAsync(context.applicationContext)
        activeImpl = next
        prev.shutdown()
        return (activeImpl is NativeOboeAudioEngine) == preferNative
    }

    override fun hasRecordedTake(): Boolean = activeImpl.hasRecordedTake()
    override fun getRecordedDurationSec(): Double = activeImpl.getRecordedDurationSec()
    override fun allNotesOff() = activeImpl.allNotesOff()
    override fun startMetronome(bpm: Int, beatsPerBar: Int, onBeat: (Int) -> Unit) =
        activeImpl.startMetronome(bpm, beatsPerBar, onBeat)
    override fun updateMetronome(bpm: Int, beatsPerBar: Int) = activeImpl.updateMetronome(bpm, beatsPerBar)
    override fun stopMetronome() = activeImpl.stopMetronome()
    override fun setSpeakerOptimization(enabled: Boolean) = activeImpl.setSpeakerOptimization(enabled)
    override fun isSpeakerOptimizationEnabled(): Boolean = activeImpl.isSpeakerOptimizationEnabled()
    override fun prewarmSongAudio(song: SongItem, transpose: Int) = activeImpl.prewarmSongAudio(song, transpose)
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
            activeImpl.stopSongPlayback()
            return
        }
        activeImpl.startSongPlayback(song, loopStartBar, loopEndBar, speed, transpose, mutedStems, onProgress)
    }

    override fun updateSongPlaybackParams(
        loopStartBar: Int,
        loopEndBar: Int,
        speed: Double,
        transpose: Int,
        mutedStems: Set<StemKind>
    ) = activeImpl.updateSongPlaybackParams(loopStartBar, loopEndBar, speed, transpose, mutedStems)

    override fun stopSongPlayback() = activeImpl.stopSongPlayback()
    override fun loadBundledSamplesAsync(context: Context) = activeImpl.loadBundledSamplesAsync(context)
    override fun pluckFrequency(freqHz: Double, durationSec: Double, gain: Double, brightness: Double) =
        activeImpl.pluckFrequency(freqHz, durationSec, gain, brightness)
    override fun pluckMidi(midi: Int, durationSec: Double, gain: Double) = activeImpl.pluckMidi(midi, durationSec, gain)
    override fun pluckString(
        stringNum: Int,
        midi: Int,
        durationSec: Double,
        gain: Double,
        warmth: Double,
        isBass: Boolean
    ) = activeImpl.pluckString(stringNum, midi, durationSec, gain, warmth, isBass)
    override fun pluckReferenceFrequency(
        stringNum: Int,
        freqHz: Double,
        durationSec: Double,
        gain: Double,
        warmth: Double,
        isBass: Boolean
    ) = activeImpl.pluckReferenceFrequency(stringNum, freqHz, durationSec, gain, warmth, isBass)
    override fun pluckLeadMidi(midi: Int, durationSec: Double, gain: Double) = activeImpl.pluckLeadMidi(midi, durationSec, gain)
    override fun playBassMidi(midi: Int, durationSec: Double, gain: Double) = activeImpl.playBassMidi(midi, durationSec, gain)
    override fun strumMidiNotes(midis: List<Int>, gain: Double, upstroke: Boolean) =
        activeImpl.strumMidiNotes(midis, gain, upstroke)
    override fun auditionCppFxRiff() = activeImpl.auditionCppFxRiff()
    override fun playSuccessChime() = activeImpl.playSuccessChime()
    override fun playDrumHit(type: String) = activeImpl.playDrumHit(type)
    override fun generateSyntheticGuitarFrame(freqHz: Double, sr: Int, count: Int): ShortArray =
        activeImpl.generateSyntheticGuitarFrame(freqHz, sr, count)
    override fun startMicrophoneStream(
        sr: Int,
        enableAec: Boolean,
        onError: ((String) -> Unit)?,
        onPcmFrame: (ShortArray, Int) -> Unit
    ): Boolean = activeImpl.startMicrophoneStream(sr, enableAec, onError, onPcmFrame)
    override fun startFxPracticeRecorder(onLevelUpdate: (Float) -> Unit): Boolean =
        activeImpl.startFxPracticeRecorder(onLevelUpdate)
    override fun playLastRecordedTake() = activeImpl.playLastRecordedTake()
    override fun stopMicrophoneStream() = activeImpl.stopMicrophoneStream()
    override fun onAppBackgrounded() = activeImpl.onAppBackgrounded()
    override fun setGuitarTimbreMode(mode: Int) = activeImpl.setGuitarTimbreMode(mode)
    override fun getGuitarTimbreMode(): Int = activeImpl.getGuitarTimbreMode()
    override fun setMasterTrimDb(db: Float) = activeImpl.setMasterTrimDb(db)
    override fun readDiagnostics(): AudioEngineDiagnostics = activeImpl.readDiagnostics()
    override fun readRecentReferencePcm(outMono: FloatArray, maxFrames: Int): Int =
        activeImpl.readRecentReferencePcm(outMono, maxFrames)
    override fun referenceSampleRateHz(): Int = activeImpl.referenceSampleRateHz()
    override fun syncOtaSamplePack(context: Context, studioBaseUrl: String): Result<String> =
        activeImpl.syncOtaSamplePack(context, studioBaseUrl)
    override fun syncHdSamplePack(
        context: Context,
        studioBaseUrl: String,
        onProgress: (Int) -> Unit
    ): Result<String> = activeImpl.syncHdSamplePack(context, studioBaseUrl, onProgress)
    override fun clearOtaSamplePackAndRestoreBundled(context: Context): Result<String> =
        activeImpl.clearOtaSamplePackAndRestoreBundled(context)
    override fun isHdPackActive(): Boolean = activeImpl.isHdPackActive()
    override fun shutdown() = activeImpl.shutdown()
}

object GuitarAudioEngineFactory {
    fun create(context: Context, preferNative: Boolean = true): GuitarAudioEngine {
        return SwitchableGuitarAudioEngine(context.applicationContext, preferNative)
    }
}
