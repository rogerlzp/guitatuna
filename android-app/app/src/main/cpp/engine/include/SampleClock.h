#pragma once

#include "EngineTypes.h"
#include <cstdint>

namespace guitatuna::engine {

class SampleClock {
public:
    explicit SampleClock(int32_t sampleRate = 48000) noexcept;

    void setSampleRate(int32_t sampleRate) noexcept;
    int32_t sampleRate() const noexcept { return sampleRate_; }

    void startMetronome(int32_t bpm, int32_t beatsPerBar) noexcept;
    void updateMetronome(int32_t bpm, int32_t beatsPerBar) noexcept;
    void stopMetronome() noexcept;
    bool isMetronomeRunning() const noexcept { return metroRunning_; }

    // Advances one sample; returns beat index (1..beatsPerBar) if a beat fires, else 0.
    int32_t advanceSample() noexcept;

    int64_t sampleCounter() const noexcept { return sampleCounter_; }
    int32_t currentBeat() const noexcept { return currentBeat_; }

private:
    int32_t sampleRate_{48000};
    int64_t sampleCounter_{0};
    bool metroRunning_{false};
    int32_t bpm_{90};
    int32_t beatsPerBar_{4};
    int32_t currentBeat_{0};
    double samplesUntilNextBeat_{0.0};
};

} // namespace guitatuna::engine
