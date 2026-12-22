#include "AudioEngineCBridge.h"

#include "AudioEngineCore.h"

#include <algorithm>
#include <cmath>
#include <new>

using guitatuna::engine::AudioEngineCore;
using guitatuna::engine::CmdType;
using guitatuna::engine::EngineCommand;
using guitatuna::engine::kDefaultSampleRate;

namespace {

inline AudioEngineCore* coreFrom(DaishuEngineHandle* handle) {
    return reinterpret_cast<AudioEngineCore*>(handle);
}

inline const AudioEngineCore* coreFrom(const DaishuEngineHandle* handle) {
    return reinterpret_cast<const AudioEngineCore*>(handle);
}

inline float midiToHz(int32_t midiNote) {
    return static_cast<float>(440.0 * std::pow(2.0, (static_cast<double>(midiNote) - 69.0) / 12.0));
}

} // namespace

extern "C" {

DaishuEngineHandle* daishu_engine_create(int32_t sample_rate) {
    auto* engine = new (std::nothrow) AudioEngineCore();
    if (!engine) return nullptr;
    engine->prepare(sample_rate > 0 ? sample_rate : kDefaultSampleRate);
    return reinterpret_cast<DaishuEngineHandle*>(engine);
}

void daishu_engine_destroy(DaishuEngineHandle* handle) {
    delete coreFrom(handle);
}

int32_t daishu_engine_load_gbank(DaishuEngineHandle* handle, const uint8_t* data, size_t len) {
    AudioEngineCore* engine = coreFrom(handle);
    if (!engine || !data || len == 0) return 0;
    return engine->loadGbankV1(data, len) ? 1 : 0;
}

int32_t daishu_engine_load_plan_gpl1(
    DaishuEngineHandle* handle,
    const uint8_t* data,
    size_t len,
    int32_t loop_start,
    int32_t loop_end,
    double speed,
    int32_t transpose,
    uint8_t mute_mask
) {
    AudioEngineCore* engine = coreFrom(handle);
    if (!engine || !data || len == 0) return 0;
    return engine->loadPlaybackPlanGpl1(
        data, len, loop_start, loop_end, speed, transpose, mute_mask
    ) ? 1 : 0;
}

int32_t daishu_engine_pluck_note(
    DaishuEngineHandle* handle,
    int32_t string_idx,
    int32_t midi_note,
    float velocity,
    int32_t timbre_mode,
    float target_hz,
    int32_t exact_pitch
) {
    AudioEngineCore* engine = coreFrom(handle);
    if (!engine) return 0;

    const bool exact = exact_pitch != 0;
    EngineCommand cmd = EngineCommand::makeEmpty(CmdType::PLUCK_NOTE);
    cmd.f0 = exact ? target_hz : midiToHz(midi_note);
    cmd.f1 = 0.70f;  // durationSec，与宿主测试基准一致
    const float vel = std::clamp(velocity, 0.0f, 127.0f);
    cmd.f2 = vel > 0.0f ? vel / 127.0f : 0.60f;  // gain
    cmd.i0 = static_cast<int32_t>(0.45f * 65536.0f);  // toneWarmth 定点
    cmd.channel = static_cast<uint8_t>(std::clamp(string_idx, 0, 15));
    if (exact) cmd.flags |= guitatuna::engine::CMD_FLAG_EXACT_PITCH;
    if (timbre_mode == 1) cmd.flags |= guitatuna::engine::CMD_FLAG_PREFER_NYLON;
    return engine->enqueueCommand(cmd) ? 1 : 0;
}

void daishu_engine_set_playing(DaishuEngineHandle* handle, int32_t playing) {
    AudioEngineCore* engine = coreFrom(handle);
    if (!engine) return;
    if (playing != 0) {
        EngineCommand cmd = EngineCommand::makeEmpty(CmdType::ACTIVATE_PLAN);
        engine->enqueueCommand(cmd);
    } else {
        engine->enqueueCommand(EngineCommand::makeEmpty(CmdType::STOP_PLAYBACK));
        engine->enqueueCommand(EngineCommand::makeEmpty(CmdType::ALL_NOTES_OFF));
    }
}

void daishu_engine_render_interleaved_f32(DaishuEngineHandle* handle, float* out_stereo, int32_t num_frames) {
    AudioEngineCore* engine = coreFrom(handle);
    if (!engine || !out_stereo || num_frames <= 0) return;
    engine->renderInterleavedStereo(out_stereo, num_frames);
}

int64_t daishu_engine_get_xrun_count(const DaishuEngineHandle* handle) {
    const AudioEngineCore* engine = coreFrom(handle);
    if (!engine) return -1;
    return engine->readTransportSnapshot().xrunCount;
}

} // extern "C"
