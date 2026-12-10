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
    // Reader leases are acquired before a zone pointer escapes the bank and
    // released only after the consuming voice has stopped reading its PCM.
    std::atomic<uint32_t> readers{0};
    std::vector<SampleZoneData> zones;
};

struct SampleZoneHandle {
    const SampleZoneData* zone{nullptr};
    SampleBankStorage* storage{nullptr};
    explicit operator bool() const noexcept { return zone != nullptr && storage != nullptr; }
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

    // Non-RT reclamation. Retired storage is deleted only after every lookup
    // acquisition window and every long-lived voice lease has drained.
    void reclaimRetired(uint64_t currentSampleCounter = 0, int32_t activeVoices = 0,
                        int32_t sampleRate = kDefaultSampleRate, uint64_t currentRtEpoch = 0) noexcept;

    // RT-safe lookup. The returned handle owns a lease; the caller must release
    // it on the RT thread after its final PCM read, or immediately if unused.
    SampleZoneHandle acquireZone(
        double targetMidi, uint8_t instrumentId, uint8_t velocity, uint8_t rrSeed,
        uint8_t articulation = 0, double maxDistSemitones = 2.5
    ) const noexcept;
    void releaseReadLeaseFromRealtime(SampleBankStorage* storage) const noexcept;

    bool hasInstrument(uint8_t instrumentId) const noexcept;
    int32_t zoneCount() const noexcept;
    uint32_t activeLeaseCount() const noexcept { return activeLeaseCount_.load(std::memory_order_relaxed); }
    size_t retiredStorageCountForTest() const noexcept { return retiredStorages_.size(); }

private:
    SampleBankStorage* acquireActiveStorage() const noexcept;
    static const SampleZoneData* findZoneInStorage(
        const SampleBankStorage* storage, double targetMidi, uint8_t instrumentId,
        uint8_t velocity, uint8_t rrSeed, uint8_t articulation, double maxDistSemitones
    ) noexcept;
    void publishBuilder(uint64_t currentSampleCounter, uint64_t currentRtEpoch = 0);

    std::atomic<const SampleBankStorage*> activeStorage_{nullptr};
    // Protects the tiny load-active/increment-storage-ref acquisition window.
    // SC ordering makes publication/reclamation safe even if a swap races lookup.
    mutable std::atomic<uint32_t> acquiringReaders_{0};
    mutable std::atomic<uint32_t> activeLeaseCount_{0};
    std::vector<SampleZoneData> builderZones_;
    std::vector<SampleBankStorage*> retiredStorages_;
};

} // namespace guitatuna::engine
