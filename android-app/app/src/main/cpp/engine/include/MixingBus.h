#pragma once

#include "EngineTypes.h"
#include <array>
#include <atomic>
#include <vector>

namespace guitatuna::engine {

struct BiquadFilter {
    float b0{1.0f}, b1{0.0f}, b2{0.0f}, a1{0.0f}, a2{0.0f};
    float z1{0.0f}, z2{0.0f};

    void reset() noexcept { z1 = 0.0f; z2 = 0.0f; }
    void setPeakingEq(double freqHz, double q, double gainDb, double sampleRate) noexcept;
    void setLowPass(double freqHz, double q, double sampleRate) noexcept;
    void setHighPass(double freqHz, double q, double sampleRate) noexcept;
    void setKWeightStage1(double sampleRate) noexcept;
    void setKWeightStage2(double sampleRate) noexcept;

    inline float process(float x) noexcept {
        const float y = b0 * x + z1;
        z1 = b1 * x - a1 * y + z2;
        z2 = b2 * x - a2 * y;
        return y;
    }
};

enum class GuitarCabMode : uint8_t {
    ACOUSTIC_BODY = 0,
    ELECTRIC_CLEAN_2X12 = 1,
    ELECTRIC_DRIVE_4X12 = 2
};

struct ExciterDiagnostics {
    float inputPeak{0.0f};
    float outputPeak{0.0f};
    float lastBlockInputRms{0.0f};
    float lastBlockOutputRms{0.0f};
    uint64_t activeSamples{0};
};

/**
 * Multi-bus mastering and guitar body/cabinet bus processor.
 * - Acoustic Guitar Bus: 108Hz HPF + zero-latency stereo wood chamber + 8-modal EQ + stereo imager.
 * - Electric Guitar Bus: preamp + optional asymmetric tube drive + zero-alloc 1024-pt partitioned FFT
 *                        2x12 Clean / 4x12 Drive Cabinet IR Convolver + speaker cone LPF.
 * - Master Bus: Mobile Speaker psychoacoustic bass exciter (optional), 4-ch Hadamard FDN Reverb,
 *               2.5:1 glue compressor, 4x polyphase lookahead true-peak limiter.
 */
class MixingBus {
public:
    static constexpr int32_t kIrLen = 1024;
    static constexpr int32_t kPartLen = 512;
    static constexpr int32_t kFftSize = 1024;
    static constexpr int32_t kFftBins = kFftSize / 2 + 1;
    static constexpr int32_t kLimiterLookahead = 48;
    static constexpr int32_t kOsTaps = 12;
    static constexpr float kTruePeakCeiling = 0.881f; // -1.10 dBTP (leaves 0.10 dB margin under -1.0 dBTP)
    static constexpr float kSpkTruePeakCeiling = 0.861f; // -1.30 dBTP (speaker 2.2kHz shelf intersample margin)

    void prepare(int32_t sampleRate);
    void syncSampleRate(int32_t sampleRate);
    void resetState() noexcept;

    // Must ONLY be called on the RT audio thread (e.g. via AudioEngineCore command handling).
    void setSpeakerOptimization(bool enabled) noexcept { speakerOptEnabled_ = enabled; }
    bool isSpeakerOptimizationEnabled() const noexcept { return speakerOptEnabled_; }
    void setRealGuitarSamplesActive(bool active) noexcept { realGuitarSamplesActive_ = active; }
    bool isRealGuitarSamplesActive() const noexcept { return realGuitarSamplesActive_; }
    void setGuitarCabMode(uint8_t mode) noexcept {
        cabMode_ = (mode <= static_cast<uint8_t>(GuitarCabMode::ELECTRIC_DRIVE_4X12))
            ? static_cast<GuitarCabMode>(mode)
            : GuitarCabMode::ACOUSTIC_BODY;
    }
    uint8_t getGuitarCabMode() const noexcept { return static_cast<uint8_t>(cabMode_); }
    void setDynamicsBypassForTest(bool bypass) noexcept { dynamicsBypassForTest_ = bypass; }
    bool isDynamicsBypassedForTest() const noexcept { return dynamicsBypassForTest_; }
    void setMasterTrimDb(float db, bool immediate = false) noexcept;

    bool isTailQuiet() const noexcept;

    void processGuitarBus(float* gtrL, float* gtrR, int32_t frameCount, bool applyHpf, bool hasRhythmSection = true, bool isPolyComp = false) noexcept;
    void processLeadBus(float* leadL, float* leadR, int32_t frameCount) noexcept;
    void processBassBus(float* bassL, float* bassR, int32_t frameCount) noexcept;
    void processMasterBus(float* mixL, float* mixR, int32_t frameCount) noexcept;
    void processMasterBus(
        float* mixL,
        float* mixR,
        const float* revSendL,
        const float* revSendR,
        int32_t frameCount,
        const float* gtrExcL = nullptr,
        const float* gtrExcR = nullptr
    ) noexcept;

    ExciterDiagnostics readExciterDiagnostics() const noexcept;
    void resetExciterDiagnostics() noexcept;

    static float smoothMasterLimit(float x) noexcept;

private:
    template <bool SpkMode>
    void processMasterBusImpl(
        float* mixL,
        float* mixR,
        const float* revSendL,
        const float* revSendR,
        int32_t frameCount,
        const float* gtrExcL,
        const float* gtrExcR
    ) noexcept;
    void prepareBodyIrFft(double sampleRate) noexcept;
    void prepareElectricCabIrsFft(double sampleRate) noexcept;
    void processFftPartitionZeroAlloc(
        const std::array<float, kFftSize>& ir0LRe,
        const std::array<float, kFftSize>& ir0LIm,
        const std::array<float, kFftSize>& ir1LRe,
        const std::array<float, kFftSize>& ir1LIm,
        const std::array<float, kFftSize>& ir0RRe,
        const std::array<float, kFftSize>& ir0RIm,
        const std::array<float, kFftSize>& ir1RRe,
        const std::array<float, kFftSize>& ir1RIm
    ) noexcept;

    bool prepared_{false};
    int32_t sampleRate_{kDefaultSampleRate};
    bool speakerOptEnabled_{true};
    bool realGuitarSamplesActive_{false};
    bool dynamicsBypassForTest_{false};
    GuitarCabMode cabMode_{GuitarCabMode::ACOUSTIC_BODY};

    // Guitar stereo body bus filters (8 modal + dynamic solo/comp HPF & mid carve + studio EQ strip)
    BiquadFilter gtrHpfL_, gtrHpfR_;
    BiquadFilter gtrCompHpfL_, gtrCompHpfR_;
    BiquadFilter gtrBoxCutL_, gtrBoxCutR_;
    BiquadFilter gtrMidCarveL_, gtrMidCarveR_;
    BiquadFilter gtrPresL_, gtrPresR_;
    float gtrCompBlend_{0.0f};
    BiquadFilter gtrSideHpf_;
    static constexpr int32_t kAp1Len = 29;
    static constexpr int32_t kAp2Len = 67;
    std::array<float, kAp1Len> gtrAp1Buf_{};
    std::array<float, kAp2Len> gtrAp2Buf_{};
    int32_t gtrAp1Pos_{0};
    int32_t gtrAp2Pos_{0};
    std::array<BiquadFilter, 8> gtrBodyL_;
    std::array<BiquadFilter, 8> gtrBodyR_;

    // Lead melody vocal-presence strip (115Hz HPF + 280Hz mud cut + 2.8kHz presence + 6.2kHz air + stereo shimmer)
    BiquadFilter leadHpfL_, leadHpfR_;
    BiquadFilter leadMudCutL_, leadMudCutR_;
    BiquadFilter leadPresL_, leadPresR_;
    BiquadFilter leadAirL_, leadAirR_;
    BiquadFilter leadSideHpf_;
    static constexpr int32_t kLeadApLen = 43;
    std::array<float, kLeadApLen> leadApBuf_{};
    int32_t leadApPos_{0};

    // Bass bus tightener (34Hz HPF + 240Hz mud cut + 820Hz finger definition)
    BiquadFilter bassHpfL_, bassHpfR_;
    BiquadFilter bassMudCutL_, bassMudCutR_;
    BiquadFilter bassDefineL_, bassDefineR_;

    // Reverb send low-end isolation (220Hz HPF keeps Kick & Bass mono-punchy) & speaker presence + 4th-order 180Hz speaker HPF
    BiquadFilter revHpfL_, revHpfR_;
    BiquadFilter spkPresL_, spkPresR_;
    BiquadFilter spkHpf1L_, spkHpf1R_;
    BiquadFilter spkHpf2L_, spkHpf2R_;
    BiquadFilter excHpf_;

    // Zero-latency acoustic guitar stereo wood chamber (replaces 512-sample FFT block lag on guitar bus)
    static constexpr int32_t kChamberLen = 512;
    std::array<float, kChamberLen> chamberBufL_{};
    std::array<float, kChamberLen> chamberBufR_{};
    int32_t chamberPos_{0};
    BiquadFilter chamberLpL_, chamberLpR_;

    // Pre-allocated partitioned FFT Body / Electric Dual-Cab IR Convolver (strictly zero heap allocations)
    // Partitions: P=2 (512 * 2 = 1024 taps)
    std::array<float, kFftSize> irSpecLRe0_{}, irSpecLIm0_{};
    std::array<float, kFftSize> irSpecLRe1_{}, irSpecLIm1_{};
    std::array<float, kFftSize> irSpecRRe0_{}, irSpecRIm0_{};
    std::array<float, kFftSize> irSpecRIm1_{}, irSpecRRe1_{};

    std::array<float, kFftSize> cabCleanIrSpecLRe0_{}, cabCleanIrSpecLIm0_{};
    std::array<float, kFftSize> cabCleanIrSpecLRe1_{}, cabCleanIrSpecLIm1_{};
    std::array<float, kFftSize> cabCleanIrSpecRRe0_{}, cabCleanIrSpecRIm0_{};
    std::array<float, kFftSize> cabCleanIrSpecRRe1_{}, cabCleanIrSpecRIm1_{};

    std::array<float, kFftSize> cabDriveIrSpecLRe0_{}, cabDriveIrSpecLIm0_{};
    std::array<float, kFftSize> cabDriveIrSpecLRe1_{}, cabDriveIrSpecLIm1_{};
    std::array<float, kFftSize> cabDriveIrSpecRRe0_{}, cabDriveIrSpecRIm0_{};
    std::array<float, kFftSize> cabDriveIrSpecRRe1_{}, cabDriveIrSpecRIm1_{};

    BiquadFilter cabHpfL_, cabHpfR_;
    BiquadFilter cabMidPushL_, cabMidPushR_;
    BiquadFilter cabDcL_, cabDcR_;
    BiquadFilter cabCleanLpL_, cabCleanLpR_;
    BiquadFilter cabDriveLpL_, cabDriveLpR_;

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

    // Per-song master loudness trim (pre-compressor, smoothed over 20ms)
    float masterTrimTargetGain_{1.0f};
    float masterTrimCurrentGain_{1.0f};
    float masterTrimSmoothCoeff_{0.0f};

    // Zero-alloc 4x oversampled polyphase lookahead true-peak limiter with O(1) monotonic min-deque
    static constexpr int32_t kDequeCap = 64;
    std::array<std::array<float, kOsTaps>, 3> tpFir_{};
    std::array<float, kOsTaps * 2> tpHistL_{};
    std::array<float, kOsTaps * 2> tpHistR_{};
    int32_t tpHistPos_{0};
    std::array<float, kLimiterLookahead> limDelayL_{};
    std::array<float, kLimiterLookahead> limDelayR_{};
    std::array<float, kLimiterLookahead> limTpWin_{};
    int32_t limPos_{0};
    float limGain_{1.0f};
    float limAtkCoeff_{0.0f};
    float limRelCoeff_{0.0f};
    std::array<int64_t, kDequeCap> limDequeSeq_{};
    std::array<float, kDequeCap> limDequeVal_{};
    int32_t limDequeHead_{0};
    int32_t limDequeTail_{0};
    int32_t limNearPeakHold_{0};
    int64_t limSampleSeq_{0};

    // Speaker-mode differential BS.1770 K-weighted loudness parity servo (zero-alloc)
    BiquadFilter kRef1L_, kRef1R_, kRef2L_, kRef2R_;
    BiquadFilter kOut1L_, kOut1R_, kOut2L_, kOut2R_;
    float refPeakEnv_{0.0f};
    float refCompEnv_{0.0f};
    float spkRefPower_{0.01f};
    float spkOutPower_{0.01f};
    float spkMatchGain_{1.18f};
    float spkLoudAlpha_{0.0f};
    float spkServoStep_{0.0f};

    // Lock-free Guitar-only Speaker Exciter diagnostics (W0-04)
    std::atomic<uint32_t> excInPeakBits_{0};
    std::atomic<uint32_t> excOutPeakBits_{0};
    std::atomic<uint32_t> excInLastRmsBits_{0};
    std::atomic<uint32_t> excOutLastRmsBits_{0};
    std::atomic<uint64_t> excActiveSamples_{0};
};

} // namespace guitatuna::engine
