#pragma once

#include "DrumSynthBank.h"
#include "EngineTypes.h"
#include "EventScheduler.h"
#include "MixingBus.h"
#include "SampleBank.h"
#include "SampleClock.h"
#include "SpscRingBuffer.h"
#include "WaveguideStringVoice.h"
#include <array>
#include <atomic>
#include <mutex>

namespace guitatuna::engine {

class AudioEngineCore {
public:
    AudioEngineCore();

    void prepare(int32_t sampleRate);

    // Non-RT thread-safe control methods
    bool enqueueCommand(const EngineCommand& cmd) noexcept;
    bool loadPlaybackPlanGpl1(
        const uint8_t* data,
        size_t len,
        int32_t loopStartBar,
        int32_t loopEndBar,
        double speed,
        int32_t transpose,
        uint8_t muteMask
    );
    bool loadGbankV1(const uint8_t* data, size_t len);
    bool registerWavZone(uint8_t midiNote, const float* pcmMono, int32_t frames, int32_t sampleRate);
    void clearSampleBank();

    void setSpeakerOptimization(bool enabled) noexcept;
    void notifyXrun() noexcept { xrunCount_.fetch_add(1, std::memory_order_relaxed); }
    TransportSnapshot readTransportSnapshot() const noexcept;

    // Real-time audio callback entry: zero locks, zero heap allocations.
    void renderInterleavedStereo(float* outInterleavedLR, int32_t numFrames) noexcept;

private:
    void renderSubBlock(float* outInterleavedLR, int32_t numFrames) noexcept;
    void processPendingCommands() noexcept;
    void handleCommand(const EngineCommand& cmd) noexcept;
    void triggerNote(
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
        int32_t startOffsetInBlock
    ) noexcept;
    void triggerStrum(const uint8_t* midis, int32_t count, float gain, bool upstroke, int32_t startOffsetInBlock) noexcept;
    void triggerDrum(DrumPieceId piece, float gain, float pan, int32_t startOffsetInBlock) noexcept;
    WaveguideStringVoice* allocateStringVoice(int32_t stringChannel, ArticulationId articulation, bool* outReuseLegato) noexcept;

    int32_t sampleRate_{kDefaultSampleRate};
    std::mutex nonRtMutex_;

    SpscRingBuffer<EngineCommand, 1024> cmdQueue_;
    std::array<PlanSlot, kPlanSlotCount> planSlots_;
    int32_t nextWritePlanSlot_{0};

    SampleClock clock_;
    EventScheduler scheduler_;
    SampleBank sampleBank_;
    DrumSynthBank drumBank_;
    MixingBus mixingBus_;

    std::array<WaveguideStringVoice, kMaxStringVoices> stringVoices_;
    std::array<DrumPlaybackVoice, kMaxDrumVoices> drumVoices_;
    uint64_t voiceTriggerSeq_{1};
    uint32_t rrSeedCounter_{0};

    // Pre-allocated scratch buffers for sub-block rendering (size = kSubBlockFrames)
    std::array<TriggeredEventItem, EventScheduler::kMaxTriggeredPerBlock> triggeredScratch_{};
    std::array<float, kSubBlockFrames> gtrBusL_{};
    std::array<float, kSubBlockFrames> gtrBusR_{};
    std::array<float, kSubBlockFrames> exactBusL_{};
    std::array<float, kSubBlockFrames> exactBusR_{};
    std::array<float, kSubBlockFrames> masterBusL_{};
    std::array<float, kSubBlockFrames> masterBusR_{};

    // Atomic transport telemetry
    std::atomic<int64_t> snapSampleCounter_{0};
    std::atomic<int64_t> snapCurrentTick_{0};
    std::atomic<int64_t> snapCurrentBar_{1};
    std::atomic<int64_t> snapCurrentBeat_{0};
    std::atomic<int64_t> snapActiveVoices_{0};
    std::atomic<int64_t> xrunCount_{0};
    std::atomic<int64_t> snapTailQuiet_{1};
    std::atomic<int64_t> snapSampleRate_{kDefaultSampleRate};
};

} // namespace guitatuna::engine
