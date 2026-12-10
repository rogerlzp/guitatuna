#pragma once

#include "EngineTypes.h"
#include <vector>
#include <atomic>

namespace guitatuna::engine {

struct PlanSlot {
    Gpl1Header header{};
    std::vector<EventRecord> events; // Pre-allocated up to kMaxPlanEvents on init
    uint32_t activeCount{0};
    int32_t pendingLoopStartBar{1};
    int32_t pendingLoopEndBar{4};
    double pendingSpeed{1.0};
    int32_t pendingTranspose{0};
    uint8_t pendingMuteMask{0};
    bool hasRhythmSection{false};
    bool isCompingPlan{false};
    std::atomic<uint32_t> workerReaders{0};
    uint32_t generation{0};

    void reserveMax() {
        events.resize(kMaxPlanEvents);
        activeCount = 0;
    }
};

struct TriggeredEventItem {
    int32_t sampleOffsetInBlock{0};
    uint32_t eventIndex{0};
    uint32_t loopEpoch{0};
    uint32_t generation{0};
    uint64_t occurrenceId{0};
    EventRecord event{};
};

class EventScheduler {
public:
    static constexpr int32_t kMaxTriggeredPerBlock = 256;

    void activatePlan(const PlanSlot* slot, uint32_t generation = 0) noexcept;
    void updateParams(int32_t loopStartBar, int32_t loopEndBar, double speed, int32_t transpose, uint8_t muteMask) noexcept;
    void stop() noexcept;

    bool isRunning() const noexcept { return running_; }
    bool activePlanHasRhythmSection() const noexcept { return activeSlot_ && activeSlot_->hasRhythmSection; }
    bool activePlanIsComping() const noexcept { return activeSlot_ && activeSlot_->isCompingPlan; }
    int32_t transpose() const noexcept { return transpose_; }
    double speed() const noexcept { return speed_; }
    uint16_t activeBpm() const noexcept { return activeSlot_ ? activeSlot_->header.bpm : 80; }
    uint16_t activePpq() const noexcept { return (activeSlot_ && activeSlot_->header.ppq > 0) ? activeSlot_->header.ppq : kDefaultPpq; }
    uint32_t activeEventCount() const noexcept { return activeSlot_ ? activeSlot_->activeCount : 0; }
    uint32_t generation() const noexcept { return generation_; }
    uint32_t loopEpoch() const noexcept { return loopEpoch_; }
    int64_t currentTick() const noexcept { return static_cast<int64_t>(tickCursor_); }
    int32_t currentBar() const noexcept;
    int32_t currentBeat() const noexcept;

    // Advances numFrames at sampleRate, appending triggered events up to maxOut.
    // Returns number of triggered items written. Zero heap allocations.
    int32_t advanceBlock(int32_t numFrames, int32_t sampleRate, TriggeredEventItem* outItems, int32_t maxOut) noexcept;

private:
    void seekCursorToTick(double tick) noexcept;
    void applyLoopBars(int32_t loopStartBar, int32_t loopEndBar) noexcept;

    const PlanSlot* activeSlot_{nullptr};
    bool running_{false};
    double tickCursor_{0.0};
    uint32_t nextEventIdx_{0};
    double loopStartTick_{0.0};
    double loopEndTick_{3840.0};
    double speed_{1.0};
    int32_t transpose_{0};
    uint8_t mutedStemMask_{0};
    uint32_t generation_{0};
    uint32_t loopEpoch_{0};
};

} // namespace guitatuna::engine
