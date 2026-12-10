#include "OboeAudioDriver.h"
#include <jni.h>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>

using guitatuna::engine::CmdFlags;
using guitatuna::engine::CmdType;
using guitatuna::engine::EngineCommand;
using guitatuna::engine::EngineDiagnosticsSnapshot;
using guitatuna::engine::TransportSnapshot;
using guitatuna::engine::kMaxDrumPieceId;
using guitatuna::engine::android::OboeAudioDriver;

namespace {
inline OboeAudioDriver* fromHandle(jlong handle) {
    return reinterpret_cast<OboeAudioDriver*>(handle);
}
} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeCreate(JNIEnv*, jobject) {
    auto* driver = new OboeAudioDriver();
    return reinterpret_cast<jlong>(driver);
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeDestroy(JNIEnv*, jobject, jlong handle) {
    auto* driver = fromHandle(handle);
    if (!driver) return;
    driver->stopAndClose();
    delete driver;
}

JNIEXPORT jboolean JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeStartStream(JNIEnv*, jobject, jlong handle) {
    auto* driver = fromHandle(handle);
    return (driver && driver->start()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativePauseStream(JNIEnv*, jobject, jlong handle) {
    if (auto* driver = fromHandle(handle)) driver->pause();
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeResumeStream(JNIEnv*, jobject, jlong handle) {
    if (auto* driver = fromHandle(handle)) driver->resume();
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativePluckNote(
    JNIEnv*, jobject, jlong handle,
    jfloat freqHz, jfloat durationSec, jfloat gain, jfloat warmth,
    jint stringChannel, jboolean isBass, jboolean exactPitch
) {
    auto* driver = fromHandle(handle);
    if (!driver) return;
    EngineCommand cmd = EngineCommand::makeEmpty(CmdType::PLUCK_NOTE);
    cmd.f0 = freqHz;
    cmd.f1 = durationSec;
    cmd.f2 = gain;
    cmd.i0 = static_cast<int32_t>(std::clamp(warmth, 0.02f, 0.9f) * 65536.0f);
    cmd.channel = static_cast<uint8_t>(std::clamp(stringChannel, 0, 15));
    if (isBass == JNI_TRUE) cmd.flags |= CmdFlags::CMD_FLAG_IS_BASS;
    if (exactPitch == JNI_TRUE) cmd.flags |= CmdFlags::CMD_FLAG_EXACT_PITCH;
    driver->core().enqueueCommand(cmd);
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeStrumChord(
    JNIEnv* env, jobject, jlong handle,
    jintArray midis, jint len, jfloat gain, jboolean upstroke
) {
    auto* driver = fromHandle(handle);
    if (!driver || !midis || len <= 0) return;
    const jint count = std::min<jint>(len, 6);
    jint buf[6]{};
    env->GetIntArrayRegion(midis, 0, count, buf);

    EngineCommand cmd = EngineCommand::makeEmpty(CmdType::STRUM_CHORD);
    cmd.noteCount = static_cast<uint8_t>(count);
    for (jint i = 0; i < count; ++i) {
        cmd.notes[i] = static_cast<uint8_t>(std::clamp(buf[i], 0, 127));
    }
    cmd.f2 = gain;
    if (upstroke == JNI_TRUE) cmd.flags |= CmdFlags::CMD_FLAG_UPSTROKE;
    driver->core().enqueueCommand(cmd);
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativePlayDrum(
    JNIEnv*, jobject, jlong handle, jint drumId, jfloat gain
) {
    auto* driver = fromHandle(handle);
    if (!driver) return;
    EngineCommand cmd = EngineCommand::makeEmpty(CmdType::PLAY_DRUM);
    cmd.drumPiece = static_cast<uint8_t>(std::clamp<jint>(drumId, 0, kMaxDrumPieceId));
    cmd.f2 = gain;
    driver->core().enqueueCommand(cmd);
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativePlayChime(JNIEnv*, jobject, jlong handle) {
    if (auto* driver = fromHandle(handle)) {
        driver->core().enqueueCommand(EngineCommand::makeEmpty(CmdType::PLAY_CHIME));
    }
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeAllNotesOff(JNIEnv*, jobject, jlong handle) {
    if (auto* driver = fromHandle(handle)) {
        driver->core().enqueueCommand(EngineCommand::makeEmpty(CmdType::ALL_NOTES_OFF));
    }
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeStartMetronome(
    JNIEnv*, jobject, jlong handle, jint bpm, jint beatsPerBar
) {
    auto* driver = fromHandle(handle);
    if (!driver) return;
    EngineCommand cmd = EngineCommand::makeEmpty(CmdType::START_METRONOME);
    cmd.f0 = static_cast<float>(bpm);
    cmd.i0 = beatsPerBar;
    driver->core().enqueueCommand(cmd);
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeUpdateMetronome(
    JNIEnv*, jobject, jlong handle, jint bpm, jint beatsPerBar
) {
    auto* driver = fromHandle(handle);
    if (!driver) return;
    EngineCommand cmd = EngineCommand::makeEmpty(CmdType::UPDATE_METRONOME);
    cmd.f0 = static_cast<float>(bpm);
    cmd.i0 = beatsPerBar;
    driver->core().enqueueCommand(cmd);
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeStopMetronome(JNIEnv*, jobject, jlong handle) {
    if (auto* driver = fromHandle(handle)) {
        driver->core().enqueueCommand(EngineCommand::makeEmpty(CmdType::STOP_METRONOME));
    }
}

JNIEXPORT jboolean JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeStartSongPlan(
    JNIEnv* env, jobject, jlong handle,
    jbyteArray gpl1Bytes, jint loopStartBar, jint loopEndBar,
    jdouble speed, jint transpose, jint muteMask
) {
    auto* driver = fromHandle(handle);
    if (!driver || !gpl1Bytes) return JNI_FALSE;
    const jsize len = env->GetArrayLength(gpl1Bytes);
    if (len <= 0) return JNI_FALSE;
    jbyte* ptr = env->GetByteArrayElements(gpl1Bytes, nullptr);
    if (!ptr) return JNI_FALSE;

    const bool ok = driver->core().loadPlaybackPlanGpl1(
        reinterpret_cast<const uint8_t*>(ptr),
        static_cast<size_t>(len),
        loopStartBar,
        loopEndBar,
        speed,
        transpose,
        static_cast<uint8_t>(muteMask & 0x0F)
    );
    env->ReleaseByteArrayElements(gpl1Bytes, ptr, JNI_ABORT);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeUpdateSongParams(
    JNIEnv*, jobject, jlong handle,
    jint loopStartBar, jint loopEndBar, jdouble speed, jint transpose, jint muteMask
) {
    auto* driver = fromHandle(handle);
    if (!driver) return;
    EngineCommand cmd = EngineCommand::makeEmpty(CmdType::UPDATE_PLAYBACK_PARAMS);
    cmd.f0 = static_cast<float>(speed);
    cmd.f1 = static_cast<float>(loopStartBar);
    cmd.i0 = loopEndBar;
    cmd.transpose = static_cast<int8_t>(std::clamp(transpose, -12, 12));
    cmd.muteMask = static_cast<uint8_t>(muteMask & 0x0F);
    driver->core().enqueueCommand(cmd);
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeStopSong(JNIEnv*, jobject, jlong handle) {
    if (auto* driver = fromHandle(handle)) {
        driver->core().enqueueCommand(EngineCommand::makeEmpty(CmdType::STOP_PLAYBACK));
    }
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeSetSpeakerOptimization(
    JNIEnv*, jobject, jlong handle, jboolean enabled
) {
    if (auto* driver = fromHandle(handle)) {
        driver->core().setSpeakerOptimization(enabled == JNI_TRUE);
    }
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeSetGuitarTimbre(
    JNIEnv*, jobject, jlong handle, jint mode
) {
    if (auto* driver = fromHandle(handle)) {
        driver->core().setGuitarTimbreMode(static_cast<uint8_t>(std::clamp(mode, 0, 2)));
    }
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeSetMasterTrimDb(
    JNIEnv*, jobject, jlong handle, jfloat db
) {
    if (auto* driver = fromHandle(handle)) {
        driver->core().setMasterTrimDb(db);
    }
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeGetStreamStats(
    JNIEnv* env, jobject, jlong handle, jlongArray outStats4
) {
    auto* driver = fromHandle(handle);
    if (!driver || !outStats4 || env->GetArrayLength(outStats4) < 4) return;
    int64_t stats[4]{};
    driver->readStreamStats(stats);
    jlong vals[4] = {stats[0], stats[1], stats[2], stats[3]};
    env->SetLongArrayRegion(outStats4, 0, 4, vals);
}

JNIEXPORT jboolean JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeRegisterWavZone(
    JNIEnv* env, jobject, jlong handle,
    jint midiNote, jfloatArray pcmMono, jint frames, jint sampleRate
) {
    auto* driver = fromHandle(handle);
    if (!driver || !pcmMono || frames <= 0) return JNI_FALSE;
    jfloat* ptr = env->GetFloatArrayElements(pcmMono, nullptr);
    if (!ptr) return JNI_FALSE;
    const bool ok = driver->core().registerWavZone(
        static_cast<uint8_t>(std::clamp(midiNote, 0, 127)),
        ptr, frames, sampleRate
    );
    env->ReleaseFloatArrayElements(pcmMono, ptr, JNI_ABORT);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeBeginWavBatch(JNIEnv*, jobject, jlong handle) {
    if (auto* driver = fromHandle(handle)) {
        driver->core().beginWavBatch();
    }
}

JNIEXPORT jboolean JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeAddWavZoneBatch(
    JNIEnv* env, jobject, jlong handle,
    jint midiNote, jfloatArray pcmMono, jint frames, jint sampleRate
) {
    auto* driver = fromHandle(handle);
    if (!driver || !pcmMono || frames <= 0) return JNI_FALSE;
    jfloat* ptr = env->GetFloatArrayElements(pcmMono, nullptr);
    if (!ptr) return JNI_FALSE;
    const bool ok = driver->core().addWavZoneBatch(
        static_cast<uint8_t>(std::clamp(midiNote, 0, 127)),
        ptr, frames, sampleRate
    );
    env->ReleaseFloatArrayElements(pcmMono, ptr, JNI_ABORT);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeCommitWavBatch(JNIEnv*, jobject, jlong handle) {
    if (auto* driver = fromHandle(handle)) {
        driver->core().commitWavBatch();
    }
}

JNIEXPORT jboolean JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeLoadGbank(
    JNIEnv* env, jobject, jlong handle, jbyteArray gbankBytes
) {
    auto* driver = fromHandle(handle);
    if (!driver || !gbankBytes) return JNI_FALSE;
    const jsize len = env->GetArrayLength(gbankBytes);
    if (len <= 0) return JNI_FALSE;
    jbyte* ptr = env->GetByteArrayElements(gbankBytes, nullptr);
    if (!ptr) return JNI_FALSE;
    const bool ok = driver->core().loadGbankV1(
        reinterpret_cast<const uint8_t*>(ptr),
        static_cast<size_t>(len)
    );
    env->ReleaseByteArrayElements(gbankBytes, ptr, JNI_ABORT);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeReadTransport(
    JNIEnv* env, jobject, jlong handle, jlongArray outStats8
) {
    auto* driver = fromHandle(handle);
    if (!driver || !outStats8 || env->GetArrayLength(outStats8) < 8) return;
    const TransportSnapshot snap = driver->core().readTransportSnapshot();
    jlong vals[8] = {
        snap.sampleCounter,
        snap.currentTick,
        snap.currentBar,
        snap.currentBeat,
        snap.activeVoices,
        snap.xrunCount,
        snap.tailQuiet,
        snap.streamSampleRate
    };
    env->SetLongArrayRegion(outStats8, 0, 8, vals);
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeReadDiagnostics(
    JNIEnv* env, jobject, jlong handle, jlongArray outDiag12
) {
    auto* driver = fromHandle(handle);
    if (!driver || !outDiag12 || env->GetArrayLength(outDiag12) < 12) return;
    EngineDiagnosticsSnapshot d{};
    driver->readDiagnostics(d);
    jlong vals[12] = {
        d.sampleRate,
        d.framesPerBurst,
        d.bufferSizeInFrames,
        d.bufferCapacityInFrames,
        d.xrunCount,
        d.sharingMode,
        d.audioApi,
        d.streamState,
        d.loadedZoneCount,
        d.activeVoices,
        d.realSamplesActive,
        d.bufferTuneCount
    };
    env->SetLongArrayRegion(outDiag12, 0, 12, vals);
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeReadV16Diagnostics(
    JNIEnv* env, jobject, jlong handle, jlongArray outV16
) {
    auto* driver = fromHandle(handle);
    if (!driver || !outV16 || env->GetArrayLength(outV16) < 12) return;
    int64_t valsNative[12]{};
    driver->readV16Diagnostics(valsNative);
    jlong vals[12]{};
    for (int i = 0; i < 12; ++i) vals[i] = valsNative[i];
    env->SetLongArrayRegion(outV16, 0, 12, vals);
}

JNIEXPORT jint JNICALL
Java_com_guitatuna_app_core_NativeGuitarEngineBridge_nativeReadReferenceMono(
    JNIEnv* env, jobject, jlong handle, jfloatArray outMono, jint maxFrames
) {
    auto* driver = fromHandle(handle);
    if (!driver || !outMono || maxFrames <= 0) return 0;
    const jsize arrLen = env->GetArrayLength(outMono);
    const int32_t req = std::min<int32_t>(static_cast<int32_t>(arrLen), static_cast<int32_t>(maxFrames));
    if (req <= 0) return 0;
    constexpr int32_t kStackCap = 16384;
    float stackBuf[kStackCap];
    const int32_t capped = std::min(req, kStackCap);
    const int32_t n = driver->readReferenceMono(stackBuf, capped);
    if (n > 0) {
        env->SetFloatArrayRegion(outMono, 0, n, stackBuf);
    }
    return n;
}

} // extern "C"
