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
#include <condition_variable>
#include <mutex>
#include <thread>

namespace guitatuna::engine {

class AudioEngineCore {
public:
    AudioEngineCore();
    ~AudioEngineCore();

    void prepare(int32_t sampleRate);
    void syncSampleRateIfNeeded(int32_t sampleRate);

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
    void beginWavBatch();
    bool addWavZoneBatch(
        uint8_t midiNote,
        const float* pcmMono,
        int32_t frames,
        int32_t sampleRate,
        uint8_t instrumentId = 0,
        uint8_t velMin = 0,
        uint8_t velMax = 127,
        uint8_t rrIndex = 0,
        uint8_t articulation = 0
    );
    void commitWavBatch();
    void clearSampleBank();

    void setSpeakerOptimization(bool enabled) noexcept;
    void setGuitarTimbreMode(uint8_t mode) noexcept;
    void setMasterTrimDb(float db) noexcept;
    void setDynamicsBypassForTest(bool bypass) noexcept { mixingBus_.setDynamicsBypassForTest(bypass); }

    void notifyXrun() noexcept { xrunCount_.fetch_add(1, std::memory_order_relaxed); }
    void addXruns(int64_t delta) noexcept {
        if (delta > 0) xrunCount_.fetch_add(delta, std::memory_order_relaxed);
    }

    TransportSnapshot readTransportSnapshot() const noexcept;
    ExciterDiagnostics readExciterDiagnostics() const noexcept { return mixingBus_.readExciterDiagnostics(); }
    void resetExciterDiagnostics() noexcept { mixingBus_.resetExciterDiagnostics(); }
    uint8_t guitarTimbreModeSnapshot() const noexcept { return static_cast<uint8_t>(timbreMode_.load(std::memory_order_relaxed)); }
    uint8_t requestedGuitarTimbreModeSnapshot() const noexcept { return requestedTimbreMode_.load(std::memory_order_relaxed); }
    int32_t loadedZoneCount() const noexcept { return snapLoadedZones_.load(std::memory_order_relaxed); }
    bool isRealSamplesActiveSnapshot() const noexcept { return snapRealSamplesActive_.load(std::memory_order_relaxed) != 0; }
    uint64_t schedulerPreparedCount() const noexcept { return schedulerPreparedCount_.load(std::memory_order_relaxed); }
    uint64_t schedulerPreparedMissCount() const noexcept { return schedulerPreparedMissCount_.load(std::memory_order_relaxed); }
    uint64_t schedulerLookAheadUnderrunCount() const noexcept { return schedulerLookAheadUnderrunCount_.load(std::memory_order_relaxed); }
    bool schedulerWorkerReady() const noexcept {
        const uint32_t revisionBefore = schedulerScheduleRevision_.load(std::memory_order_acquire);
        const uint32_t gen = activePlanGeneration_.load(std::memory_order_acquire);
        const uint32_t readyRevision = schedulerReadyRevision_.load(std::memory_order_acquire);
        const uint32_t readyGeneration = schedulerReadyGeneration_.load(std::memory_order_acquire);
        const uint32_t revisionAfter = schedulerScheduleRevision_.load(std::memory_order_acquire);
        return gen != 0 && revisionBefore == revisionAfter &&
            readyGeneration == gen && readyRevision == revisionAfter;
    }
    void setSchedulerWorkerPausedForTest(bool paused) noexcept {
        {
            std::lock_guard<std::mutex> lk(schedulerWakeMutex_);
            schedulerWorkerPausedForTest_.store(paused, std::memory_order_release);
        }
        schedulerWakeCv_.notify_all();
    }

    // Real-time audio callback entry: zero locks, zero heap allocations.
    void renderInterleavedStereo(float* outInterleavedLR, int32_t numFrames) noexcept;
    // Offline-only driver: primes and waits for the bounded worker outside the callback.
    void renderOfflineInterleavedStereo(float* outInterleavedLR, int32_t numFrames) noexcept;
    // Offline-only helper: clears active voices, sympathetic rings, mixing bus state,
    // and queued commands while preserving the loaded SampleBank and timbre configuration.
    void resetOfflineState() noexcept;

    // Host test helper: inject an impulse into guitar bus and render dry+reverb response.
    void renderGuitarBusImpulseResponse(float* outInterleavedLR, int32_t numFrames, float amplitude) noexcept;

private:
    void renderSubBlock(float* outInterleavedLR, int32_t numFrames) noexcept;
    void processPendingCommands() noexcept;
    void handleCommand(const EngineCommand& cmd) noexcept;
    void pushSampleStatusCommandLocked() noexcept;
    uint8_t resolveGuitarInstrumentLockedOrRt(bool preferNylon) const noexcept;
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
        uint8_t velocity,
        bool preferNylon,
        int32_t startOffsetInBlock,
        uint8_t preparedSlotIndex = kNoPreparedVoiceSlot,
        bool requirePreparedForNoSample = false
    ) noexcept;
    void triggerStrum(const uint8_t* midis, int32_t count, float gain, bool upstroke, bool preferNylon,
                      int32_t startOffsetInBlock, uint32_t packedPreparedSlots = 0,
                      bool hasPreparedBatch = false) noexcept;
    void triggerDrum(DrumPieceId piece, float gain, float pan, int32_t startOffsetInBlock) noexcept;
    WaveguideStringVoice* allocateStringVoice(int32_t stringChannel, ArticulationId articulation, bool* outReuseLegato) noexcept;
    void releasePreparedVoice(WaveguideStringVoice& voice) noexcept;
    struct PreparedSchedulerEvent {
        uint32_t generation{0};
        uint32_t scheduleRevision{0};
        uint32_t eventIndex{0};
        uint32_t loopEpoch{0};
        uint64_t occurrenceId{0};
        uint8_t slotIndex{kNoPreparedVoiceSlot};
    };
    struct LookAheadSnapshot {
        EventScheduler scheduler{};
        uint32_t generation{0};
        uint32_t scheduleRevision{0};
        uint64_t sequence{0};
        int32_t sampleRate{kDefaultSampleRate};
        int32_t blockFrames{kSubBlockFrames};
        int32_t planSlotIndex{-1};
    };
    void schedulerLookAheadWorker() noexcept;
    void wakeSchedulerWorker(bool armPlan = false) noexcept;
    bool publishSchedulerLookAheadSnapshot(int32_t blockFrames) noexcept;
    void drainPreparedSchedulerEvents() noexcept;
    uint8_t takePreparedSchedulerEvent(const TriggeredEventItem& event) noexcept;
    void discardPreparedSchedulerEvent(const PreparedSchedulerEvent& event) noexcept;

    bool prepared_{false};
    int32_t sampleRate_{kDefaultSampleRate};
    std::mutex nonRtMutex_;
    std::mutex preparedProducerMutex_;
    std::atomic<uint32_t> externalPreparedSeed_{0};
    std::mutex schedulerWakeMutex_;
    std::condition_variable schedulerWakeCv_;
    std::atomic<bool> schedulerPlanArmed_{false};
    std::atomic<bool> stopSchedulerWorker_{false};
    std::atomic<bool> schedulerWorkerPausedForTest_{false};
    std::thread schedulerWorkerThread_;
    SpscRingBuffer<LookAheadSnapshot, 8> lookAheadSnapshots_;
    SpscRingBuffer<PreparedSchedulerEvent, 64> preparedSchedulerEvents_;
    std::array<PreparedSchedulerEvent, 64> preparedSchedulerCache_{};
    int32_t preparedSchedulerCacheCount_{0};

    SpscRingBuffer<EngineCommand, 1024> cmdQueue_;
    std::array<PlanSlot, kPlanSlotCount> planSlots_;
    int32_t nextWritePlanSlot_{0};
    std::atomic<int32_t> pendingPlanSlot_{-1};
    std::atomic<int32_t> activePlanSlot_{-1};
    uint32_t nextPlanGeneration_{1};
    std::atomic<uint32_t> activePlanGeneration_{0};
    std::atomic<uint32_t> schedulerReadyGeneration_{0};
    // Readiness is revision-scoped as well as plan-scoped. A non-RT sample-bank
    // or timbre update can race the worker's final publish; generation alone
    // must never make an obsolete preparation snapshot look ready.
    std::atomic<uint32_t> schedulerReadyRevision_{0};
    std::atomic<uint32_t> schedulerScheduleRevision_{1};
    std::atomic<uint64_t> schedulerPublishedSequence_{0};
    std::atomic<uint64_t> schedulerCompletedSequence_{0};
    std::atomic<uint64_t> schedulerPreparedCount_{0};
    std::atomic<uint64_t> schedulerPreparedMissCount_{0};
    std::atomic<uint64_t> schedulerLookAheadUnderrunCount_{0};

    SampleClock clock_;
    EventScheduler scheduler_;
    SampleBank sampleBank_;
    DrumSynthBank drumBank_;
    MixingBus mixingBus_;

    std::array<WaveguideStringVoice, kMaxStringVoices> stringVoices_;
    PreparedVoicePool<kPreparedVoicePoolCapacity> preparedVoicePool_;
    std::array<DrumPlaybackVoice, kMaxDrumVoices> drumVoices_;
    struct SympatheticString {
        std::array<float, 2048> ring{};
        int32_t delay{100};
        int32_t pos{0};
        float lp{0.0f};
        float decay{0.993f};
    };
    std::array<SympatheticString, 6> sympStrings_{};
    void initSympatheticStrings(int32_t sampleRate) noexcept;
    uint64_t voiceTriggerSeq_{1};
    uint32_t rrSeedCounter_{0};
    std::atomic<GuitarTimbreMode> timbreMode_{TIMBRE_AUTO};
    std::atomic<uint8_t> requestedTimbreMode_{static_cast<uint8_t>(TIMBRE_AUTO)};

    // Pre-allocated scratch buffers for sub-block rendering (size = kSubBlockFrames)
    std::array<TriggeredEventItem, EventScheduler::kMaxTriggeredPerBlock> triggeredScratch_{};
    std::array<float, kSubBlockFrames> leadBusL_{};
    std::array<float, kSubBlockFrames> leadBusR_{};
    std::array<float, kSubBlockFrames> gtrBusL_{};
    std::array<float, kSubBlockFrames> gtrBusR_{};
    std::array<float, kSubBlockFrames> gtrExcL_{};
    std::array<float, kSubBlockFrames> gtrExcR_{};
    std::array<float, kSubBlockFrames> bassBusL_{};
    std::array<float, kSubBlockFrames> bassBusR_{};
    std::array<float, kSubBlockFrames> exactBusL_{};
    std::array<float, kSubBlockFrames> exactBusR_{};
    std::array<float, kSubBlockFrames> drumRevL_{};
    std::array<float, kSubBlockFrames> drumRevR_{};
    std::array<float, kSubBlockFrames> revSendL_{};
    std::array<float, kSubBlockFrames> revSendR_{};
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
    std::atomic<int32_t> snapLoadedZones_{0};
    std::atomic<uint64_t> rtEpoch_{0};
    std::atomic<int32_t> snapRealSamplesActive_{0};
    std::atomic<float> masterTrimDb_{0.0f};
    bool masterTrimAppliedOnce_{false};
    float leadDuckEnv_{0.0f};
    float leadDuckAtk_{0.0f};
    float leadDuckRel_{0.0f};
    int32_t rhythmHoldSamples_{0};
    int32_t compHoldSamples_{0};
};

} // namespace guitatuna::engine
