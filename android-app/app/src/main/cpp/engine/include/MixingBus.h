#pragma once

#include "EngineTypes.h"
#include <array>
#include <vector>

namespace guitatuna::engine {

struct BiquadFilter {
    float b0{1.0f}, b1{0.0f}, b2{0.0f}, a1{0.0f}, a2{0.0f};
    float z1{0.0f}, z2{0.0f};

    void reset() noexcept { z1 = 0.0f; z2 = 0.0f; }
    void setPeakingEq(double freqHz, double q, double gainDb, double sampleRate) noexcept;
    void setHighPass(double freqHz, double q, double sampleRate) noexcept;

    inline float process(float x) noexcept {
        const float y = b0 * x + z1;
        z1 = b1 * x - a1 * y + z2;
        z2 = b2 * x - a2 * y;
        return y;
    }
};

/**
 * Multi-bus mastering and guitar body bus processor.
 * - Guitar Bus: 95Hz HPF (clears room for bass/kick) + 8-modal Dreadnought body IR filter cascade (stereo)
 * - Master Bus: Mobile Speaker psychoacoustic bass exciter (optional), 4-ch Hadamard FDN Reverb,
 *               2.5:1 glue compressor, C1 smooth soft-knee limiter.
 */
class MixingBus {
public:
    void prepare(int32_t sampleRate);
    void resetState() noexcept;

    void setSpeakerOptimization(bool enabled) noexcept { speakerOptEnabled_ = enabled; }
    bool isSpeakerOptimizationEnabled() const noexcept { return speakerOptEnabled_; }
    void setRealGuitarSamplesActive(bool active) noexcept { realGuitarSamplesActive_ = active; }

    bool isTailQuiet() const noexcept;

    void processGuitarBus(float* gtrL, float* gtrR, int32_t frameCount, bool applyHpf) noexcept;
    void processMasterBus(float* mixL, float* mixR, int32_t frameCount) noexcept;

    static float smoothMasterLimit(float x) noexcept;

private:
    int32_t sampleRate_{kDefaultSampleRate};
    bool speakerOptEnabled_{true};
    bool realGuitarSamplesActive_{false};

    // Guitar stereo body bus filters (8 modal + 95Hz HPF)
    BiquadFilter gtrHpfL_, gtrHpfR_;
    std::array<BiquadFilter, 8> gtrBodyL_;
    std::array<BiquadFilter, 8> gtrBodyR_;

    // Speaker psychoacoustic bass exciter & protection HPF
    float lp1State_{0.0f};
    float lp2State_{0.0f};
    float excHpState_{0.0f};
    float excHpPrevIn_{0.0f};
    float excLpState_{0.0f};

    float spkHpStateL_{0.0f}, spkHpPrevL_{0.0f};
    float spkHpStateR_{0.0f}, spkHpPrevR_{0.0f};

    float bassLpCoeff_{0.0f};
    float excHpCoeff_{0.0f};
    float excLpCoeff_{0.0f};
    float spkHpCoeff_{0.0f};

    // 4-channel Hadamard FDN reverb
    std::array<int32_t, 4> fdnLengths_{1129, 1487, 1933, 2411};
    std::array<std::vector<float>, 4> fdnBuffers_;
    std::array<int32_t, 4> fdnPos_{0, 0, 0, 0};
    std::array<float, 4> fdnDamp_{0.0f, 0.0f, 0.0f, 0.0f};

    // Bus glue compressor
    float compEnv_{0.0f};
    float compAttack_{0.0f};
    float compRelease_{0.0f};
};

} // namespace guitatuna::engine
