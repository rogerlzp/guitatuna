/*
 * Cross-platform C-ABI bridge host test (iOS-facing contract).
 *
 * Verifies, through the pure extern "C" surface in AudioEngineCBridge.h only:
 * - engine create/destroy via opaque DaishuEngineHandle*;
 * - pluck note command flow;
 * - 4096-frame render through the realtime callback path with the alloc hook
 *   armed: zero heap allocations during render, finite non-silent output.
 *
 * Links RealtimeAllocHook.cpp (GUITAR_ENGINE_TEST_ALLOC_GUARD=1) so any
 * heap allocation performed while RealtimeCallbackScope is active is counted.
 */

#include "AudioEngineCBridge.h"
#include "RealtimeGuard.h"

#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <vector>

using guitatuna::engine::RealtimeCallbackScope;

#define CHECK(x) do { if (!(x)) { std::fprintf(stderr, "[FAIL] %s:%d %s\n", __FILE__, __LINE__, #x); std::abort(); } } while (false)

int main() {
    constexpr int32_t kSampleRate = 48000;

    DaishuEngineHandle* engine = daishu_engine_create(kSampleRate);
    CHECK(engine != nullptr);
    CHECK(daishu_engine_get_xrun_count(engine) >= 0);

    // NULL-safety on every entry point.
    daishu_engine_destroy(nullptr);
    daishu_engine_render_interleaved_f32(nullptr, nullptr, 0);
    CHECK(daishu_engine_load_gbank(engine, nullptr, 0) == 0);
    CHECK(daishu_engine_load_plan_gpl1(engine, nullptr, 0, 1, 1, 1.0, 0, 0) == 0);
    CHECK(daishu_engine_pluck_note(nullptr, 0, 60, 100.0f, 0, 440.0f, 0) == 0);

    // Pluck a note (midi-based path, auto timbre).
    CHECK(daishu_engine_pluck_note(engine, 1, 64, 110.0f, 0, 0.0f, 0) == 1);
    // Pluck a second note (exact-pitch path), nylon timbre preference.
    CHECK(daishu_engine_pluck_note(engine, 2, 67, 90.0f, 1, 392.0f, 1) == 1);

    // Transport controls are fire-and-forget through the command queue.
    daishu_engine_set_playing(engine, 1);
    daishu_engine_set_playing(engine, 0);

    // Render 4096 frames through the realtime callback path. The alloc hook
    // must observe zero heap allocations while the scope is armed.
    constexpr int32_t kFrames = 4096;
    std::vector<float> out(static_cast<size_t>(kFrames) * 2u, 0.0f);

    guitatuna::engine::resetRealtimeAllocCount();
    {
        RealtimeCallbackScope rtScope;
        daishu_engine_render_interleaved_f32(engine, out.data(), kFrames);
    }
    CHECK(guitatuna::engine::getRealtimeAllocCount() == 0);

    float peak = 0.0f;
    bool allFinite = true;
    bool anyNonZero = false;
    for (float s : out) {
        allFinite = allFinite && std::isfinite(s);
        const float a = std::fabs(s);
        if (a > 0.0f) anyNonZero = true;
        if (a > peak) peak = a;
    }
    CHECK(allFinite);
    CHECK(anyNonZero);
    CHECK(peak > 1e-6f && peak < 1.0f);

    CHECK(daishu_engine_get_xrun_count(engine) >= 0);

    daishu_engine_destroy(engine);

    std::printf("CAbiIosBridgeSuite passed: create/pluck/set_playing, 4096-frame render, "
                "rt heap allocs=0, peak=%.6f\n", static_cast<double>(peak));
    return 0;
}
