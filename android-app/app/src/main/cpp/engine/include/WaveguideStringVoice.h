#pragma once

#include "EngineTypes.h"
#include "SampleBank.h"
#include "PreparedVoiceState.h"
#include <array>

namespace guitatuna::engine {

/**
 * Stateful, zero-allocation real-time string synthesizer & sample hybrid voice.
 * Supports:
 * - Dual-polarization waveguide with 1st-order Thiran fractional delay + 2-tap FIR damping
 * - SampleZone playback with 4-point Hermite cubic interpolation (Hybrid attack + waveguide sustain)
 * - Continuous Legato (Hammer-on/Pull-off), Slide, Bend, Vibrato, Palm Mute, Natural Harmonics
 * - 14ms click-free voice choke
 */
class WaveguideStringVoice {
public:
    static constexpr int32_t kMaxDelayLine = 2048;
    static constexpr int32_t kMaxTransientLen = 1024;

    void reset() noexcept;

    void noteOn(
        double freqHz,
        double durationSec,
        float gain,
        float toneWarmth,
        float pan,
        int32_t stringChannel,
        StemId stem,
        ArticulationId articulation,
        bool isBass,
        bool exactPitch,
        int32_t sampleRate,
        uint32_t rrSeed,
        int32_t startOffsetInBlock,
        const SampleZoneData* sampleZone,
        uint8_t velocity = 96,
        PreparedVoiceState* preparedState = nullptr,
        uint8_t preparedSlotIndex = kNoPreparedVoiceSlot,
        SampleBankStorage* sampleStorageLease = nullptr
    ) noexcept;

    // Non-RT only: build the expensive waveguide rings and transient into caller-owned
    // storage. The storage must remain alive and exclusively owned by this voice
    // until the voice has finished rendering.
    static void prepareNoteOn(
        PreparedVoiceState& out,
        double freqHz,
        double durationSec,
        float gain,
        float toneWarmth,
        float pan,
        int32_t stringChannel,
        StemId stem,
        ArticulationId articulation,
        bool isBass,
        bool exactPitch,
        int32_t sampleRate,
        uint32_t rrSeed,
        uint8_t velocity = 96
    ) noexcept;

    // Smoothly transitions pitch on an already vibrating string (Hammer-on / Pull-off)
    void legatoTo(double targetFreqHz, float gain, ArticulationId articulation, int32_t startOffsetInBlock) noexcept;

    void beginChoke() noexcept;

    bool isActive() const noexcept { return active_; }
    // Non-owning handle used by the engine to return the prepared slot only
    // after this voice has stopped rendering. The slot must outlive the voice.
    PreparedVoiceState* preparedState() noexcept { return preparedState_; }
    uint8_t preparedSlotIndex() const noexcept { return preparedSlotIndex_; }
    SampleBankStorage* sampleStorageLease() const noexcept { return sampleStorageLease_; }
    SampleBankStorage* detachSampleStorageLease() noexcept {
        auto* lease = sampleStorageLease_;
        sampleStorageLease_ = nullptr;
        return lease;
    }
    void detachPreparedState() noexcept {
        preparedState_ = nullptr;
        preparedSlotIndex_ = kNoPreparedVoiceSlot;
        vert_.ring = vert_.ownedRing.data();
        horiz_.ring = horiz_.ownedRing.data();
        transientData_ = ownedTransient_.data();
    }
    bool isChoking() const noexcept { return choking_; }
    bool isExactPitch() const noexcept { return exactPitch_; }
    int32_t stringChannel() const noexcept { return stringChannel_; }
    StemId stem() const noexcept { return stem_; }
    uint64_t age() const noexcept { return triggerOrder_; }
    void setTriggerOrder(uint64_t order) noexcept { triggerOrder_ = order; }

    // Renders up to frameCount frames into stem stereo accumulators.
    // Returns false if voice finished during this block.
    bool renderBlock(
        float* outL,
        float* outR,
        int32_t frameCount
    ) noexcept;

private:
    struct ModeState {
        std::array<float, kMaxDelayLine> ownedRing{};
        float* ring{ownedRing.data()};
        int32_t intDelay{100};
        int32_t pos{0};
        float eta{0.0f};
        float lpAlpha{0.2f};
        float loopDecay{0.996f};
        float lpPrev{0.0f};
        float apX1{0.0f};
        float apY1{0.0f};
    };

    void setupModeParameters(ModeState& mode, double fMode, double lpAlpha, double tauSec, bool initRing,
                             double pickBeta, int32_t rr, bool isBass, double phaseOffset) noexcept;
    void updateModePitchOnly(ModeState& mode, double fMode) noexcept;
    float stepMode(ModeState& mode) noexcept;
    void buildTransient(double pickBeta, double fActual, bool isBass, int32_t rr) noexcept;
    float readSampleZoneHermite(double pos) const noexcept;

    bool active_{false};
    bool choking_{false};
    float chokeGain_{1.0f};
    float chokeStep_{1.0f / 672.0f};

    int32_t sampleRate_{kDefaultSampleRate};
    int32_t stringChannel_{0};
    StemId stem_{StemId::GUITAR};
    ArticulationId articulation_{ArticulationId::NONE};
    bool isBass_{false};
    bool exactPitch_{false};

    double baseFreqHz_{82.41};
    double targetFreqHz_{82.41};
    double currentModFreqHz_{82.41};
    float gain_{0.38f};
    float gainL_{0.707f};
    float gainR_{0.707f};
    double toneWarmth_{0.24};
    int32_t totalSamples_{72000};
    int32_t renderedSamples_{0};
    int32_t startOffset_{0};
    int32_t attackSamples_{72};
    int32_t releaseSamples_{1400};
    uint64_t triggerOrder_{0};

    // Waveguide modes
    ModeState vert_;
    ModeState horiz_;
    std::array<float, kMaxTransientLen> ownedTransient_{};
    float* transientData_{ownedTransient_.data()};
    int32_t transientLen_{0};
    PreparedVoiceState* preparedState_{nullptr};
    uint8_t preparedSlotIndex_{kNoPreparedVoiceSlot};
    SampleBankStorage* sampleStorageLease_{nullptr};

    // Optional real sample playback state (attack/hybrid or full zone)
    const SampleZoneData* zone_{nullptr};
    double zonePos_{0.0};
    double zoneBaseRatio_{1.0};
    bool hybridSampleAttack_{false};
    bool hasLegatoJumped_{false};
    float sampleLpAlpha_{0.24f};
    float sampleLpState_{0.0f};
    float sampleEnvTrack_{0.0f};
    bool handoffLatched_{false};
    float realRmsSq_{0.0f};
    float wgRmsSq_{0.0f};
    float handoffScale_{1.0f};

    // Wave 4.1 expressive behavior state
    bool disableWaveguideHandoff_{false};
    bool isFretNoise_{false};
    bool allowOrganicVibrato_{false};
    float palmMuteEnv_{1.0f};
    float palmMuteDecay_{1.0f};
    float pickEdgeEnv_{0.0f};
    float pickEdgePrev_{0.0f};
    double vibPhaseOffset_{0.0};
    double vibRateHz_{4.7};

    // Legato glide state
    double legatoStartFreq_{0.0};
    int32_t legatoSamplesRem_{0};
    int32_t legatoTotalSamples_{168};
    float fretTapEnv_{0.0f};
};

} // namespace guitatuna::engine
