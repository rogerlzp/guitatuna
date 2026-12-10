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
std::vector<uint8_t> makePlan(uint32_t eventCount) {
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
            static_cast<int32_t>(i * 20u), 240,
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
