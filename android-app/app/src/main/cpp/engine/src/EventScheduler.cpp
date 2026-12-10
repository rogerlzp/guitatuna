#include "EventScheduler.h"
#include <algorithm>
#include <cmath>

namespace guitatuna::engine {

void EventScheduler::applyLoopBars(int32_t loopStartBar, int32_t loopEndBar) noexcept {
    if (!activeSlot_) return;
    const int32_t totalBars = std::max<int32_t>(1, static_cast<int32_t>(activeSlot_->header.totalBars));
    const int32_t safeStart = std::clamp(loopStartBar, 1, totalBars);
    const int32_t safeEnd = std::clamp(loopEndBar, safeStart, totalBars);
    const double ticksPerBar = static_cast<double>(activeSlot_->header.ppq) *
                               static_cast<double>(std::max<uint16_t>(1, activeSlot_->header.beatsPerBar));
    loopStartTick_ = static_cast<double>(safeStart - 1) * ticksPerBar;
    double rawEnd = static_cast<double>(safeEnd) * ticksPerBar;
    if (activeSlot_->header.totalTicks > 0) {
        rawEnd = std::min(rawEnd, static_cast<double>(activeSlot_->header.totalTicks));
    }
    loopEndTick_ = std::max(loopStartTick_ + static_cast<double>(activeSlot_->header.ppq), rawEnd);
}

void EventScheduler::seekCursorToTick(double tick) noexcept {
    tickCursor_ = tick;
    if (!activeSlot_ || activeSlot_->activeCount == 0) {
        nextEventIdx_ = 0;
        return;
    }
    const int32_t target = static_cast<int32_t>(std::floor(tick - 1e-6));
    const EventRecord* begin = activeSlot_->events.data();
    const EventRecord* end = begin + activeSlot_->activeCount;
    const EventRecord* it = std::lower_bound(
        begin, end, target,
        [](const EventRecord& rec, int32_t val) { return rec.tick < val; }
    );
    nextEventIdx_ = static_cast<uint32_t>(it - begin);
}

void EventScheduler::activatePlan(const PlanSlot* slot, uint32_t generation) noexcept {
    activeSlot_ = slot;
    generation_ = generation;
    loopEpoch_ = 0;
    if (!slot || slot->activeCount == 0) {
        running_ = false;
        return;
    }
    speed_ = std::clamp(slot->pendingSpeed, 0.4, 1.5);
    transpose_ = std::clamp(slot->pendingTranspose, -12, 12);
    mutedStemMask_ = slot->pendingMuteMask;
    applyLoopBars(slot->pendingLoopStartBar, slot->pendingLoopEndBar);
    seekCursorToTick(loopStartTick_);
    running_ = true;
}

void EventScheduler::updateParams(
    int32_t loopStartBar,
    int32_t loopEndBar,
    double speed,
    int32_t transpose,
    uint8_t muteMask
) noexcept {
    if (!activeSlot_) return;
    speed_ = std::clamp(speed, 0.4, 1.5);
    transpose_ = std::clamp(transpose, -12, 12);
    mutedStemMask_ = muteMask;
    applyLoopBars(loopStartBar, loopEndBar);
    if (tickCursor_ < loopStartTick_ || tickCursor_ >= loopEndTick_) {
        ++loopEpoch_;
        seekCursorToTick(loopStartTick_);
    } else {
        // Parameter changes invalidate already prepared occurrences even when
        // the cursor remains inside the loop window.
        ++loopEpoch_;
    }
}

void EventScheduler::stop() noexcept {
    running_ = false;
}

int32_t EventScheduler::currentBar() const noexcept {
    if (!activeSlot_) return 1;
    const double ticksPerBar = static_cast<double>(activeSlot_->header.ppq) *
                               static_cast<double>(std::max<uint16_t>(1, activeSlot_->header.beatsPerBar));
    if (ticksPerBar <= 0.0) return 1;
    return static_cast<int32_t>(tickCursor_ / ticksPerBar) + 1;
}

int32_t EventScheduler::currentBeat() const noexcept {
    if (!activeSlot_) return 1;
    const double ppq = static_cast<double>(std::max<uint16_t>(1, activeSlot_->header.ppq));
    const double ticksPerBar = ppq * static_cast<double>(std::max<uint16_t>(1, activeSlot_->header.beatsPerBar));
    const double inBar = std::fmod(std::max(0.0, tickCursor_), ticksPerBar);
    return static_cast<int32_t>(inBar / ppq) + 1;
}

int32_t EventScheduler::advanceBlock(
    int32_t numFrames,
    int32_t sampleRate,
    TriggeredEventItem* outItems,
    int32_t maxOut
) noexcept {
    if (!running_ || !activeSlot_ || activeSlot_->activeCount == 0 || numFrames <= 0 || sampleRate <= 0) {
        return 0;
    }

    const double bpm = static_cast<double>(std::clamp<uint16_t>(activeSlot_->header.bpm, 40, 240));
    const double ppq = static_cast<double>(std::max<uint16_t>(1, activeSlot_->header.ppq));
    const double ticksPerSample = (bpm * speed_ * ppq) / (60.0 * static_cast<double>(sampleRate));
    const double blockTicks = ticksPerSample * static_cast<double>(numFrames);
    if (blockTicks <= 1e-9 || ticksPerSample <= 1e-12) {
        return 0;
    }

    const double loopSpan = std::max(1.0, loopEndTick_ - loopStartTick_);
    const uint32_t totalEvents = activeSlot_->activeCount;
    const EventRecord* events = activeSlot_->events.data();

    int32_t outCount = 0;
    double remainingTicks = blockTicks;
    double blockElapsedTicks = 0.0;

    while (remainingTicks > 1e-7) {
        const double segEnd = std::min(loopEndTick_, tickCursor_ + remainingTicks);
        const double segDur = std::max(0.0, segEnd - tickCursor_);

        while (nextEventIdx_ < totalEvents) {
            const EventRecord& ev = events[nextEventIdx_];
            const double evTick = static_cast<double>(ev.tick);
            if (evTick >= segEnd - 1e-6) {
                break;
            }
            if (evTick >= tickCursor_ - 1e-6) {
                const uint8_t stemBit = static_cast<uint8_t>(1u << (ev.stem & 3u));
                if ((mutedStemMask_ & stemBit) == 0 && outCount < maxOut) {
                    const double deltaTicks = blockElapsedTicks + std::max(0.0, evTick - tickCursor_);
                    const int32_t offset = std::clamp(
                        static_cast<int32_t>(deltaTicks / ticksPerSample),
                        0,
                        numFrames - 1
                    );
                    outItems[outCount].sampleOffsetInBlock = offset;
                    outItems[outCount].eventIndex = nextEventIdx_;
                    outItems[outCount].loopEpoch = loopEpoch_;
                    outItems[outCount].generation = generation_;
                    outItems[outCount].occurrenceId =
                        static_cast<uint64_t>(loopEpoch_) * totalEvents + nextEventIdx_;
                    outItems[outCount].event = ev;
                    ++outCount;
                }
            }
            ++nextEventIdx_;
        }

        blockElapsedTicks += segDur;
        remainingTicks -= segDur;
        tickCursor_ = segEnd;

        if (tickCursor_ >= loopEndTick_ - 1e-6) {
            ++loopEpoch_;
            seekCursorToTick(loopStartTick_);
            if (remainingTicks > loopSpan) {
                remainingTicks = std::fmod(remainingTicks, loopSpan);
            }
        }
    }

    return outCount;
}

} // namespace guitatuna::engine
