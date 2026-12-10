#include "AudioEngineCore.h"
#include "RealtimeGuard.h"

#include <array>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <thread>
#include <vector>

using namespace guitatuna::engine;

#define CHECK(x) do { if (!(x)) { std::fprintf(stderr, "[FAIL] %s:%d %s\n", __FILE__, __LINE__, #x); std::abort(); } } while (false)

namespace {
std::vector<uint8_t> makePlan(uint32_t eventCount, int32_t firstEventTick = 0) {
    Gpl1Header header{};
    header.magic = kGpl1Magic;
    header.version = 1;
    header.ppq = 960;
    header.bpm = 120;
    header.beatsPerBar = 4;
    header.totalBars = 1;
    header.totalTicks = 3840;
    header.eventCount = eventCount;
    std::vector<uint8_t> bytes(sizeof(header) + eventCount * sizeof(EventRecord));
    std::memcpy(bytes.data(), &header, sizeof(header));
    auto* events = reinterpret_cast<EventRecord*>(bytes.data() + sizeof(header));
    for (uint32_t i = 0; i < eventCount; ++i) {
        events[i] = EventRecord{
            firstEventTick + static_cast<int32_t>(i * 20u), 240,
            static_cast<uint8_t>(StemId::GUITAR), 0,
            static_cast<uint8_t>(60 + (i % 12)), 100,
            static_cast<uint8_t>(ArticulationId::NONE), 0, 0, 0
        };
    }
    return bytes;
}

bool waitUntilPrepared(AudioEngineCore& engine, uint64_t count) {
    for (int i = 0; i < 500; ++i) {
        if (engine.schedulerWorkerReady() && engine.schedulerPreparedCount() >= count) return true;
        std::this_thread::sleep_for(std::chrono::milliseconds(1));
    }
    return false;
}
}

int main() {
    {
        AudioEngineCore engine;
        const auto plan = makePlan(40);
        CHECK(engine.loadPlaybackPlanGpl1(plan.data(), plan.size(), 1, 1, 1.0, 0, 0));
        std::array<float, 512 * 2> output{};
        resetRealtimeAllocCount();
        engine.renderInterleavedStereo(output.data(), 512); // activation + look-ahead request; transport is gated
        CHECK(waitUntilPrepared(engine, 17));
        resetRealtimeAllocCount();
        engine.renderInterleavedStereo(output.data(), 512); // tick-zero event consumes its exact prepared slot
        CHECK(getRealtimeAllocCount() == 0);
        CHECK(engine.schedulerPreparedMissCount() == 0);
        bool audible = false;
        for (float sample : output) audible = audible || std::abs(sample) > 1.0e-8f;
        CHECK(audible);
    }

    {
        // End-to-end sample timing: compare the same prepared event at tick 0
        // and tick 10. The latter must be an exact 250-frame shift, not an
        // early trigger or a worker-induced transport delay.
        AudioEngineCore immediateEngine;
        AudioEngineCore delayedEngine;
        const auto immediatePlan = makePlan(1, 0);
        const auto delayedPlan = makePlan(1, 10); // 10 ticks = 250 samples at 48 kHz / 120 BPM.
        CHECK(immediateEngine.loadPlaybackPlanGpl1(
            immediatePlan.data(), immediatePlan.size(), 1, 1, 1.0, 0, 0));
        CHECK(delayedEngine.loadPlaybackPlanGpl1(
            delayedPlan.data(), delayedPlan.size(), 1, 1, 1.0, 0, 0));
        std::array<float, 512 * 2> immediateOutput{};
        std::array<float, 512 * 2> delayedOutput{};
        immediateEngine.renderInterleavedStereo(immediateOutput.data(), 512);
        delayedEngine.renderInterleavedStereo(delayedOutput.data(), 512);
        CHECK(waitUntilPrepared(immediateEngine, 1));
        CHECK(waitUntilPrepared(delayedEngine, 1));
        resetRealtimeAllocCount();
        immediateEngine.renderInterleavedStereo(immediateOutput.data(), 512);
        delayedEngine.renderInterleavedStereo(delayedOutput.data(), 512);
        CHECK(getRealtimeAllocCount() == 0);
        CHECK(immediateEngine.schedulerPreparedMissCount() == 0);
        CHECK(delayedEngine.schedulerPreparedMissCount() == 0);
        for (int32_t frame = 0; frame < 250; ++frame) {
            CHECK(std::abs(delayedOutput[frame * 2]) <= 1.0e-12f);
            CHECK(std::abs(delayedOutput[frame * 2 + 1]) <= 1.0e-12f);
        }
        for (int32_t frame = 0; frame < 512 - 250; ++frame) {
            CHECK(std::abs(delayedOutput[(frame + 250) * 2] - immediateOutput[frame * 2]) <= 1.0e-5f);
            CHECK(std::abs(delayedOutput[(frame + 250) * 2 + 1] - immediateOutput[frame * 2 + 1]) <= 1.0e-5f);
        }
    }

    {
        AudioEngineCore engine;
        const auto plan = makePlan(40);
        CHECK(engine.loadPlaybackPlanGpl1(plan.data(), plan.size(), 1, 1, 1.0, 0, 0));
        std::array<float, 512 * 2> output{};
        engine.renderInterleavedStereo(output.data(), 512);
        CHECK(waitUntilPrepared(engine, 17));
        engine.setSchedulerWorkerPausedForTest(true);
        resetRealtimeAllocCount();
        for (int i = 0; i < 25; ++i) {
            engine.renderInterleavedStereo(output.data(), 512);
        }
        CHECK(getRealtimeAllocCount() == 0);
        CHECK(engine.schedulerPreparedMissCount() > 0);
        CHECK(engine.schedulerLookAheadUnderrunCount() > 0);
    }
    return 0;
}
