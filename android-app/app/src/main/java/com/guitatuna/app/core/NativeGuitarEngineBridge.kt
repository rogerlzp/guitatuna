package com.guitatuna.app.core

/**
 * JNI 桥接 C++17 / Oboe 原生吉他音乐引擎 (libguitar_engine.so)
 */
object NativeGuitarEngineBridge {

    val isNativeLoaded: Boolean = try {
        System.loadLibrary("guitar_engine")
        true
    } catch (_: Throwable) {
        false
    }

    external fun nativeCreate(): Long
    external fun nativeDestroy(handle: Long)
    external fun nativeStartStream(handle: Long): Boolean
    external fun nativePauseStream(handle: Long)
    external fun nativeResumeStream(handle: Long)

    external fun nativePluckNote(
        handle: Long,
        freqHz: Float,
        durationSec: Float,
        gain: Float,
        warmth: Float,
        stringChannel: Int,
        isBass: Boolean,
        exactPitch: Boolean
    )

    external fun nativeStrumChord(
        handle: Long,
        midis: IntArray,
        len: Int,
        gain: Float,
        upstroke: Boolean
    )

    external fun nativePlayDrum(handle: Long, drumId: Int, gain: Float)
    external fun nativePlayChime(handle: Long)
    external fun nativeAllNotesOff(handle: Long)

    external fun nativeStartMetronome(handle: Long, bpm: Int, beatsPerBar: Int)
    external fun nativeUpdateMetronome(handle: Long, bpm: Int, beatsPerBar: Int)
    external fun nativeStopMetronome(handle: Long)

    external fun nativeStartSongPlan(
        handle: Long,
        gpl1Bytes: ByteArray,
        loopStartBar: Int,
        loopEndBar: Int,
        speed: Double,
        transpose: Int,
        muteMask: Int
    ): Boolean

    external fun nativeUpdateSongParams(
        handle: Long,
        loopStartBar: Int,
        loopEndBar: Int,
        speed: Double,
        transpose: Int,
        muteMask: Int
    )

    external fun nativeStopSong(handle: Long)
    external fun nativeSetSpeakerOptimization(handle: Long, enabled: Boolean)
    external fun nativeSetGuitarTimbre(handle: Long, mode: Int)
    external fun nativeSetMasterTrimDb(handle: Long, db: Float)
    // [0]=xrunCount, [1]=framesPerBurst, [2]=avgCallbackUs, [3]=maxCallbackUs
    external fun nativeGetStreamStats(handle: Long, outStats4: LongArray)

    external fun nativeRegisterWavZone(
        handle: Long,
        midiNote: Int,
        pcmMono: FloatArray,
        frames: Int,
        sampleRate: Int
    ): Boolean

    external fun nativeBeginWavBatch(handle: Long)
    external fun nativeAddWavZoneBatch(
        handle: Long,
        midiNote: Int,
        pcmMono: FloatArray,
        frames: Int,
        sampleRate: Int
    ): Boolean
    external fun nativeCommitWavBatch(handle: Long)

    external fun nativeLoadGbank(handle: Long, gbankBytes: ByteArray): Boolean

    // [0]=sampleCounter, [1]=currentTick, [2]=currentBar, [3]=currentBeat,
    // [4]=activeVoices, [5]=xrunCount, [6]=tailQuiet, [7]=streamSampleRate
    external fun nativeReadTransport(handle: Long, outStats8: LongArray)

    // [0]=sampleRate, [1]=framesPerBurst, [2]=bufferSizeInFrames, [3]=bufferCapacityInFrames,
    // [4]=xrunCount, [5]=sharingMode(0=Excl,1=Shared), [6]=audioApi(0=Unspec,1=OpenSL,2=AAudio),
    // [7]=streamState(0=Closed,1=Started,2=Paused,3=Reconnecting), [8]=loadedZoneCount,
    // [9]=activeVoices, [10]=realSamplesActive, [11]=bufferTuneCount
    external fun nativeReadDiagnostics(handle: Long, outDiag12: LongArray)

    // [0]=deviceId, [1]=perfMode(0=None,1=PowerSave,2=LowLat), [2]=cbCount, [3]=avgUs, [4]=maxUs,
    // [5]=p999Us, [6]=over50Pct, [7]=over80Pct, [8]=over100Pct, [9]=periodUs,
    // [10]=excInPeakMilli, [11]=excOutPeakMilli
    external fun nativeReadV16Diagnostics(handle: Long, outV16: LongArray)

    // Wave 4: read lock-free mono speaker reference PCM from OboeAudioDriver
    external fun nativeReadReferenceMono(handle: Long, outMono: FloatArray, maxFrames: Int): Int

    // Isolated offline Audio QA Suite renderer (never touches live Oboe stream)
    external fun nativeOfflineCreate(sampleRate: Int): Long
    external fun nativeOfflineDestroy(handle: Long)
    external fun nativeOfflineLoadGbank(handle: Long, gbankBytes: ByteArray): Boolean
    external fun nativeOfflineConfigure(handle: Long, timbreMode: Int, speakerOpt: Boolean)
    external fun nativeOfflineRenderPluckPcm16(
        handle: Long,
        freqHz: Float,
        durationSec: Float,
        gain: Float,
        warmth: Float,
        stringChannel: Int,
        isBass: Boolean,
        exactPitch: Boolean,
        renderSec: Float
    ): ShortArray
    external fun nativeOfflineRenderStrumPcm16(
        handle: Long,
        midis: IntArray,
        gain: Float,
        upstroke: Boolean,
        renderSec: Float
    ): ShortArray
    external fun nativeOfflineRenderDrumPcm16(
        handle: Long,
        drumId: Int,
        gain: Float,
        renderSec: Float
    ): ShortArray
}
