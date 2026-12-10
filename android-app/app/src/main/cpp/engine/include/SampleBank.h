#pragma once

#include "EngineTypes.h"
#include <atomic>
#include <cstdint>
#include <mutex>
#include <thread>
#include <vector>

namespace guitatuna::engine {

static_assert(std::atomic<uint32_t>::is_always_lock_free,
              "SampleBank lease counters must be lock-free on the audio target");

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
    std::atomic<uint32_t> leaseCount{0};
    std::vector<SampleZoneData> zones;
};

static_assert(std::atomic<SampleBankStorage*>::is_always_lock_free,
              "SampleBank active snapshot pointer must be lock-free on the audio target");

// Move-only pin. A voice keeps this object for as long as it reads the zone.
// Releasing a lease is an atomic decrement and is safe on the audio thread.
class SampleZoneLease {
public:
    SampleZoneLease() noexcept = default;
    ~SampleZoneLease() { reset(); }
    SampleZoneLease(const SampleZoneLease&) = delete;
    SampleZoneLease& operator=(const SampleZoneLease&) = delete;

    SampleZoneLease(SampleZoneLease&& other) noexcept
        : storage_(other.storage_), zone_(other.zone_) {
        other.storage_ = nullptr;
        other.zone_ = nullptr;
    }
    SampleZoneLease& operator=(SampleZoneLease&& other) noexcept {
        if (this != &other) {
            reset();
            storage_ = other.storage_;
            zone_ = other.zone_;
            other.storage_ = nullptr;
            other.zone_ = nullptr;
        }
        return *this;
    }

    const SampleZoneData* get() const noexcept { return zone_; }
    const SampleZoneData& operator*() const noexcept { return *zone_; }
    const SampleZoneData* operator->() const noexcept { return zone_; }
    explicit operator bool() const noexcept { return zone_ != nullptr; }
    void reset() noexcept {
        if (storage_) storage_->leaseCount.fetch_sub(1, std::memory_order_seq_cst);
        storage_ = nullptr;
        zone_ = nullptr;
    }

private:
    friend class SampleBank;
    SampleZoneLease(SampleBankStorage* storage, const SampleZoneData* zone) noexcept
        : storage_(storage), zone_(zone) {}
    SampleBankStorage* storage_{nullptr};
    const SampleZoneData* zone_{nullptr};
};

class SampleBank {
public:
    SampleBank();
    ~SampleBank();
    SampleBank(const SampleBank&) = delete;
    SampleBank& operator=(const SampleBank&) = delete;

    void clear(uint64_t currentSampleCounter = 0, uint64_t currentRtEpoch = 0) noexcept;
    void beginBatch();
    bool addPcmZoneToBatch(
        uint8_t midiNote, const float* pcm, int32_t frames, int32_t sampleRate,
        uint8_t instrumentId = 0, uint8_t velMin = 0, uint8_t velMax = 127,
        uint8_t rrIndex = 0, uint8_t articulation = 0, int16_t fineTuneCents = 0);
    void commitBatch(uint64_t currentSampleCounter, uint64_t currentRtEpoch = 0);

    bool registerPcmZone(
        uint8_t midiNote, const float* pcm, int32_t frames, int32_t sampleRate,
        uint8_t instrumentId = 0, uint8_t rrIndex = 0, uint8_t articulation = 0,
        int16_t fineTuneCents = 0, uint64_t currentSampleCounter = 0,
        uint64_t currentRtEpoch = 0);
    bool loadGbankV1(const uint8_t* data, size_t len,
                     uint64_t currentSampleCounter = 0, uint64_t currentRtEpoch = 0);

    // Safe from any thread. The returned lease pins the exact immutable snapshot.
    SampleZoneLease acquireZone(
        double targetMidi, uint8_t instrumentId, uint8_t velocity, uint8_t rrSeed,
        uint8_t articulation = 0, double maxDistSemitones = 2.5) const noexcept;

    // Compatibility diagnostics; these pin the snapshot while scanning it.
    bool hasInstrument(uint8_t instrumentId) const noexcept;
    int32_t zoneCount() const noexcept;

    // Non-RT only. Reclaims retired snapshots only after acquisition readers and
    // all persistent voice leases have drained. The worker calls this periodically.
    void reclaimRetired(uint64_t currentSampleCounter = 0, int32_t activeVoices = 0,
                        int32_t sampleRate = kDefaultSampleRate,
                        uint64_t currentRtEpoch = 0) noexcept;
    int32_t retiredStorageCountForDiagnostics() const noexcept;

private:
    void publishBuilder(uint64_t currentSampleCounter, uint64_t currentRtEpoch = 0);
    void reclaimerLoop() noexcept;
    SampleBankStorage* pinActiveStorage() const noexcept;
    void unpinStorage(SampleBankStorage* storage) const noexcept;

    std::atomic<SampleBankStorage*> activeStorage_{nullptr};
    mutable std::atomic<uint32_t> acquiringReaders_{0};
    std::vector<SampleZoneData> builderZones_;
    mutable std::mutex retiredMutex_;
    std::vector<SampleBankStorage*> retiredStorages_;
    std::atomic<bool> stopReclaimer_{false};
    std::thread reclaimerThread_;
};

} // namespace guitatuna::engine
