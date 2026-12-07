#pragma once

#include "EngineTypes.h"
#include <array>
#include <vector>

namespace guitatuna::engine {

class DrumSynthBank {
public:
    void prepare(int32_t sampleRate);

    const std::vector<float>& getBuffer(DrumPieceId piece) const noexcept;

private:
    static constexpr size_t kPieceCount = 9;
    std::array<std::vector<float>, kPieceCount> buffers_;
    std::vector<float> empty_;
};

class DrumPlaybackVoice {
public:
    void reset() noexcept {
        active_ = false;
        buf_ = nullptr;
        len_ = 0;
        cursor_ = 0;
        startOffset_ = 0;
    }

    void trigger(const std::vector<float>& pcm, float gain, float pan, int32_t startOffsetInBlock) noexcept;
    bool isActive() const noexcept { return active_; }
    bool renderBlock(float* outL, float* outR, int32_t frameCount) noexcept;

private:
    bool active_{false};
    const float* buf_{nullptr};
    int32_t len_{0};
    int32_t cursor_{0};
    int32_t startOffset_{0};
    float gainL_{0.707f};
    float gainR_{0.707f};
};

} // namespace guitatuna::engine
