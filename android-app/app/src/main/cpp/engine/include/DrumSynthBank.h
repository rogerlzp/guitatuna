#pragma once

#include "EngineTypes.h"
#include "SampleBank.h"
#include <array>
#include <vector>

namespace guitatuna::engine {

class DrumSynthBank {
public:
    void prepare(int32_t sampleRate);

    const std::vector<float>& getBuffer(DrumPieceId piece) const noexcept;

private:
    static constexpr size_t kPieceCount = kMaxDrumPieceId + 1;
    std::array<std::vector<float>, kPieceCount> buffers_;
    std::vector<float> empty_;
};

class DrumPlaybackVoice {
public:
    void reset() noexcept {
        active_ = false;
        choking_ = false;
        chokeGain_ = 1.0f;
        piece_ = DrumPieceId::NONE;
        buf_ = nullptr;
        sampleStorageLease_ = nullptr;
        len_ = 0;
        cursor_ = 0;
        startOffset_ = 0;
    }

    void trigger(
        const std::vector<float>& pcm,
        DrumPieceId piece,
        float gain,
        float pan,
        int32_t startOffsetInBlock,
        SampleBankStorage* sampleStorageLease = nullptr
    ) noexcept;
    void beginChoke(int32_t sampleRate = kDefaultSampleRate) noexcept;
    bool isActive() const noexcept { return active_; }
    bool isChoking() const noexcept { return choking_; }
    SampleBankStorage* detachSampleStorageLease() noexcept {
        auto* lease = sampleStorageLease_;
        sampleStorageLease_ = nullptr;
        return lease;
    }
    DrumPieceId piece() const noexcept { return piece_; }
    uint64_t age() const noexcept { return triggerOrder_; }
    void setTriggerOrder(uint64_t order) noexcept { triggerOrder_ = order; }
    bool renderBlock(float* outL, float* outR, int32_t frameCount) noexcept;

private:
    bool active_{false};
    bool choking_{false};
    float chokeGain_{1.0f};
    float chokeStep_{1.0f / 288.0f};
    DrumPieceId piece_{DrumPieceId::NONE};
    uint64_t triggerOrder_{0};
    const float* buf_{nullptr};
    SampleBankStorage* sampleStorageLease_{nullptr};
    int32_t len_{0};
    int32_t cursor_{0};
    int32_t startOffset_{0};
    float gainL_{0.707f};
    float gainR_{0.707f};
};

} // namespace guitatuna::engine
