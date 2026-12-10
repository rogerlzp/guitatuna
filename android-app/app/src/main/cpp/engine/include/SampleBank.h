#pragma once

#include "EngineTypes.h"
#include <atomic>
#include <vector>

namespace guitatuna::engine {

struct SampleZoneData {
    uint8_t instrumentId{0};
    uint8_t midiNote{0};
    uint8_t velMin{0};
    uint8_t velMax{127};
    uint8_t rrIndex{0};
    uint8_t articulation{0};
    int32_t sampleRate{kDefaultSampleRate};
    uint16_t attackSamples{1600};
    int16_t fineTuneCents{0};
    std::vector<float> pcmMono;
};

struct SampleBankStorage {
    uint64_t retiredAtSample{0};
    uint64_t retiredAtEpoch{0};
    std::vector<SampleZoneData> zones;
};

class SampleBank {
public:
    SampleBank();
    ~SampleBank();

    // Non-RT operations: append/replace zones and atomically publish a new snapshot.
    void clear(uint64_t currentSampleCounter = 0, uint64_t currentRtEpoch = 0) noexcept;
    void beginBatch();
    bool addPcmZoneToBatch(
        uint8_t midiNote,
        const float* pcm,
        int32_t frames,
        int32_t sampleRate,
        uint8_t instrumentId = 0,
        uint8_t velMin = 0,
        uint8_t velMax = 127,
        uint8_t rrIndex = 0,
        uint8_t articulation = 0,
        int16_t fineTuneCents = 0
    );
    void commitBatch(uint64_t currentSampleCounter, uint64_t currentRtEpoch = 0);

    bool registerPcmZone(
        uint8_t midiNote,
        const float* pcm,
        int32_t frames,
        int32_t sampleRate,
        uint8_t instrumentId = 0,
        uint8_t rrIndex = 0,
        uint8_t articulation = 0,
        int16_t fineTuneCents = 0,
        uint64_t currentSampleCounter = 0,
        uint64_t currentRtEpoch = 0
    );
    bool loadGbankV1(const uint8_t* data, size_t len, uint64_t currentSampleCounter = 0, uint64_t currentRtEpoch = 0);

    // Safe non-RT reclamation of retired snapshots after >=10s horizon and >=2 RT epochs pass.
    void reclaimRetired(uint64_t currentSampleCounter, int32_t activeVoices, int32_t sampleRate, uint64_t currentRtEpoch = 0) noexcept;

    // RT-safe read-only lookup (lock-free atomic pointer acquire).
    const SampleZoneData* findZone(
        double targetMidi,
        uint8_t instrumentId,
        uint8_t velocity,
        uint8_t rrSeed,
        uint8_t articulation = 0,
        double maxDistSemitones = 2.5
    ) const noexcept;

    bool hasInstrument(uint8_t instrumentId) const noexcept;
    int32_t zoneCount() const noexcept;

    // Non-RT diagnostic; callers must serialize with bank mutations.
    int32_t retiredStorageCountForDiagnostics() const noexcept {
        return static_cast<int32_t>(retiredStorages_.size());
    }

private:
    void publishBuilder(uint64_t currentSampleCounter, uint64_t currentRtEpoch = 0);

    std::atomic<const SampleBankStorage*> activeStorage_{nullptr};
    std::vector<SampleZoneData> builderZones_;
    std::vector<SampleBankStorage*> retiredStorages_;
};

} // namespace guitatuna::engine
