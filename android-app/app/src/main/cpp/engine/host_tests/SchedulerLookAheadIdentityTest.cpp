#include "EventScheduler.h"

#include <array>
#include <cstdio>
#include <cstdlib>

using namespace guitatuna::engine;

#define CHECK(x) do { if (!(x)) { std::fprintf(stderr, "[FAIL] %s:%d %s\n", __FILE__, __LINE__, #x); std::abort(); } } while (false)

int main() {
    PlanSlot plan;
    plan.reserveMax();
    plan.header.ppq = 960;
    plan.header.bpm = 120;
    plan.header.beatsPerBar = 4;
    plan.header.totalBars = 1;
    plan.header.totalTicks = 3840;
    plan.activeCount = 2;
    plan.events[0] = EventRecord{0, 240, static_cast<uint8_t>(StemId::GUITAR), 1, 60, 100,
                                 static_cast<uint8_t>(ArticulationId::NONE), 0, 0, 0};
    plan.events[1] = EventRecord{10, 240, static_cast<uint8_t>(StemId::GUITAR), 2, 64, 100,
                                 static_cast<uint8_t>(ArticulationId::NONE), 0, 0, 0};
    plan.pendingLoopStartBar = 1;
    plan.pendingLoopEndBar = 1;
    plan.pendingSpeed = 1.0;

    EventScheduler scheduler;
    scheduler.activatePlan(&plan, 77);
    std::array<TriggeredEventItem, EventScheduler::kMaxTriggeredPerBlock> out{};
    const int32_t count = scheduler.advanceBlock(512, 48000, out.data(), static_cast<int32_t>(out.size()));
    CHECK(count == 2);
    CHECK(out[0].sampleOffsetInBlock == 0);
    CHECK(out[1].sampleOffsetInBlock == 250);
    CHECK(out[0].eventIndex == 0 && out[1].eventIndex == 1);
    CHECK(out[0].generation == 77 && out[1].generation == 77);
    CHECK(out[0].loopEpoch == 0 && out[1].loopEpoch == 0);
    CHECK(out[0].occurrenceId == 0 && out[1].occurrenceId == 1);

    bool observedSecondLoop = false;
    for (int i = 0; i < 16 && !observedSecondLoop; ++i) {
        const int32_t n = scheduler.advanceBlock(2048, 48000, out.data(), static_cast<int32_t>(out.size()));
        for (int32_t j = 0; j < n; ++j) {
            if (out[j].eventIndex == 0 && out[j].loopEpoch == 1) {
                CHECK(out[j].generation == 77);
                CHECK(out[j].occurrenceId == 2);
                observedSecondLoop = true;
                break;
            }
        }
    }
    CHECK(observedSecondLoop);
    return 0;
}
