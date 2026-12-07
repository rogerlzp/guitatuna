package com.guitatuna.app.core

import android.content.Context
import com.guitatuna.app.data.SongItem

/**
 * 统一吉他音频引擎接口契约：
 * 解耦 UI 业务层与底层音频实现，支持 C++/Oboe 原生引擎 ([NativeOboeAudioEngine]) 与
 * Kotlin AudioTrack 兜底实现 ([AndroidGuitarAudioEngine]) 无缝切换与 A/B 对比。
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
        onPcmFrame: (ShortArray, Int) -> Unit
    ): Boolean
    fun startFxPracticeRecorder(onLevelUpdate: (Float) -> Unit): Boolean
    fun playLastRecordedTake()
    fun stopMicrophoneStream()

    fun shutdown()
}

object GuitarAudioEngineFactory {
    fun create(context: Context, preferNative: Boolean = true): GuitarAudioEngine {
        if (preferNative && NativeGuitarEngineBridge.isNativeLoaded) {
            val nativeEngine = NativeOboeAudioEngine(context.applicationContext)
            if (nativeEngine.ensureStarted()) {
                return nativeEngine
            }
            nativeEngine.shutdown()
        }
        return AndroidGuitarAudioEngine()
    }
}
