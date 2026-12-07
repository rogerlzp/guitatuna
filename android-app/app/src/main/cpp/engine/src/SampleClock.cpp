#include "SampleClock.h"
#include <algorithm>

namespace guitatuna::engine {

SampleClock::SampleClock(int32_t sampleRate) noexcept
    : sampleRate_(sampleRate > 0 ? sampleRate : kDefaultSampleRate) {}

void SampleClock::setSampleRate(int32_t sampleRate) noexcept {
    sampleRate_ = sampleRate > 0 ? sampleRate : kDefaultSampleRate;
}

void SampleClock::startMetronome(int32_t bpm, int32_t beatsPerBar) noexcept {
    bpm_ = std::clamp(bpm, 40, 220);
    beatsPerBar_ = std::max(1, beatsPerBar);
    currentBeat_ = 0;
    samplesUntilNextBeat_ = 0.0;
    metroRunning_ = true;
}

void SampleClock::updateMetronome(int32_t bpm, int32_t beatsPerBar) noexcept {
    bpm_ = std::clamp(bpm, 40, 220);
    beatsPerBar_ = std::max(1, beatsPerBar);
}

void SampleClock::stopMetronome() noexcept {
    metroRunning_ = false;
    currentBeat_ = 0;
    samplesUntilNextBeat_ = 0.0;
}

int32_t SampleClock::advanceSample() noexcept {
    ++sampleCounter_;
    if (!metroRunning_) {
        return 0;
    }
    if (samplesUntilNextBeat_ <= 0.0) {
        currentBeat_ = (currentBeat_ % beatsPerBar_) + 1;
        samplesUntilNextBeat_ += (static_cast<double>(sampleRate_) * 60.0) / static_cast<double>(bpm_);
        samplesUntilNextBeat_ -= 1.0;
        return currentBeat_;
    }
    samplesUntilNextBeat_ -= 1.0;
    return 0;
}

} // namespace guitatuna::engine
