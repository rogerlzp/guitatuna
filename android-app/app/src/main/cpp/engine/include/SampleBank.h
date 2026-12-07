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
    std::vector<SampleZoneData> zones;
};

class SampleBank {
public:
    SampleBank();
    ~SampleBank();

    // Non-RT operations: append/replace zones and atomically publish a new snapshot.
    void clear() noexcept;
    bool registerPcmZone(uint8_t midiNote, const float* pcm, int32_t frames, int32_t sampleRate,
                         uint8_t instrumentId = 0, uint8_t rrIndex = 0, uint8_t articulation = 0,
                         int16_t fineTuneCents = 0);
    bool loadGbankV1(const uint8_t* data, size_t len);

    // RT-safe read-only lookup (lock-free atomic pointer acquire).
    const SampleZoneData* findZone(double targetMidi, uint8_t instrumentId, uint8_t rrSeed,
                                   uint8_t articulation = 0, double maxDistSemitones = 2.5) const noexcept;

    int32_t zoneCount() const noexcept;

private:
    void publishBuilder();

    std::atomic<const SampleBankStorage*> activeStorage_{nullptr};
    std::vector<SampleZoneData> builderZones_;
    std::vector<SampleBankStorage*> retiredStorages_;
};

} // namespace guitatuna::engine
