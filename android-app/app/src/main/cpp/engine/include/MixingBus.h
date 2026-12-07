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
 * - Guitar Bus: 95Hz HPF (clears room for bass/kick) + 1024-pt zero-alloc partitioned FFT
 *               Dreadnought Short Body IR Convolver (stereo XY early wood resonance) + 8-modal EQ.
 * - Master Bus: Mobile Speaker psychoacoustic bass exciter (optional), 4-ch Hadamard FDN Reverb,
 *               2.5:1 glue compressor, C1 smooth soft-knee limiter.
 */
class MixingBus {
public:
    static constexpr int32_t kIrLen = 1024;
    static constexpr int32_t kPartLen = 512;
    static constexpr int32_t kFftSize = 1024;
    static constexpr int32_t kFftBins = kFftSize / 2 + 1;

    void prepare(int32_t sampleRate);
    void syncSampleRate(int32_t sampleRate);
    void resetState() noexcept;

    // Must ONLY be called on the RT audio thread (e.g. via AudioEngineCore command handling).
    void setSpeakerOptimization(bool enabled) noexcept { speakerOptEnabled_ = enabled; }
    bool isSpeakerOptimizationEnabled() const noexcept { return speakerOptEnabled_; }
    void setRealGuitarSamplesActive(bool active) noexcept { realGuitarSamplesActive_ = active; }
    bool isRealGuitarSamplesActive() const noexcept { return realGuitarSamplesActive_; }
    void setDynamicsBypassForTest(bool bypass) noexcept { dynamicsBypassForTest_ = bypass; }
    bool isDynamicsBypassedForTest() const noexcept { return dynamicsBypassForTest_; }

    bool isTailQuiet() const noexcept;

    void processGuitarBus(float* gtrL, float* gtrR, int32_t frameCount, bool applyHpf) noexcept;
    void processLeadBus(float* leadL, float* leadR, int32_t frameCount) noexcept;
    void processBassBus(float* bassL, float* bassR, int32_t frameCount) noexcept;
    void processMasterBus(float* mixL, float* mixR, int32_t frameCount) noexcept;
    void processMasterBus(
        float* mixL,
        float* mixR,
        const float* revSendL,
        const float* revSendR,
        int32_t frameCount
    ) noexcept;

    static float smoothMasterLimit(float x) noexcept;

private:
    void prepareBodyIrFft(double sampleRate) noexcept;
    void processFftPartitionZeroAlloc() noexcept;

    bool prepared_{false};
    int32_t sampleRate_{kDefaultSampleRate};
    bool speakerOptEnabled_{true};
    bool realGuitarSamplesActive_{false};
    bool dynamicsBypassForTest_{false};

    // Guitar stereo body bus filters (8 modal + 105Hz HPF + studio EQ strip)
    BiquadFilter gtrHpfL_, gtrHpfR_;
    BiquadFilter gtrBoxCutL_, gtrBoxCutR_;
    BiquadFilter gtrPresL_, gtrPresR_;
    std::array<BiquadFilter, 8> gtrBodyL_;
    std::array<BiquadFilter, 8> gtrBodyR_;

    // Lead melody vocal-presence strip (115Hz HPF + 280Hz mud cut + 2.8kHz presence + 6.2kHz air)
    BiquadFilter leadHpfL_, leadHpfR_;
    BiquadFilter leadMudCutL_, leadMudCutR_;
    BiquadFilter leadPresL_, leadPresR_;
    BiquadFilter leadAirL_, leadAirR_;

    // Bass bus tightener (34Hz HPF + 240Hz mud cut + 820Hz finger definition)
    BiquadFilter bassHpfL_, bassHpfR_;
    BiquadFilter bassMudCutL_, bassMudCutR_;
    BiquadFilter bassDefineL_, bassDefineR_;

    // Reverb send low-end isolation (220Hz HPF keeps Kick & Bass mono-punchy) & speaker presence
    BiquadFilter revHpfL_, revHpfR_;
    BiquadFilter spkPresL_, spkPresR_;

    // Zero-latency acoustic guitar stereo wood chamber (replaces 512-sample FFT block lag on guitar bus)
    static constexpr int32_t kChamberLen = 512;
    std::array<float, kChamberLen> chamberBufL_{};
    std::array<float, kChamberLen> chamberBufR_{};
    int32_t chamberPos_{0};
    BiquadFilter chamberLpL_, chamberLpR_;

    // Pre-allocated partitioned FFT Body IR Convolver (kept for offline parity / zero runtime heap allocations)
    // Partitions: P=2 (512 * 2 = 1024 taps)
    std::array<float, kFftSize> irSpecLRe0_{}, irSpecLIm0_{};
    std::array<float, kFftSize> irSpecLRe1_{}, irSpecLIm1_{};
    std::array<float, kFftSize> irSpecRRe0_{}, irSpecRIm0_{};
    std::array<float, kFftSize> irSpecRIm1_{}, irSpecRRe1_{};

    std::array<float, kPartLen> convInL_{}, convInR_{};
    std::array<float, kPartLen> convOutQueueL_{}, convOutQueueR_{};
    std::array<float, kPartLen> convOverlapL_{}, convOverlapR_{};
    std::array<float, kFftSize> prevInSpecLRe_{}, prevInSpecLIm_{};
    std::array<float, kFftSize> prevInSpecRRe_{}, prevInSpecRIm_{};
    std::array<float, kFftSize> fftWorkRe_{}, fftWorkIm_{};
    std::array<float, kFftSize> fftAccRe_{}, fftAccIm_{};
    int32_t convPos_{0};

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

    // 2-stage transparent mastering: fast peak catcher + bus glue compressor
    float peakEnv_{0.0f};
    float peakAttack_{0.0f};
    float peakRelease_{0.0f};
    float compEnv_{0.0f};
    float compAttack_{0.0f};
    float compRelease_{0.0f};
};

} // namespace guitatuna::engine
