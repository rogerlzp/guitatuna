#include "SampleBank.h"
#include <algorithm>
#include <cmath>
#include <cstring>

namespace guitatuna::engine {

SampleBank::SampleBank() {
    auto* empty = new SampleBankStorage();
    activeStorage_.store(empty, std::memory_order_release);
}

SampleBank::~SampleBank() {
    const SampleBankStorage* cur = activeStorage_.exchange(nullptr, std::memory_order_acq_rel);
    delete cur;
    for (SampleBankStorage* old : retiredStorages_) {
        delete old;
    }
    retiredStorages_.clear();
}

void SampleBank::publishBuilder() {
    auto* next = new SampleBankStorage();
    next->zones = builderZones_;
    const SampleBankStorage* prev = activeStorage_.exchange(next, std::memory_order_acq_rel);
    if (prev) {
        retiredStorages_.push_back(const_cast<SampleBankStorage*>(prev));
        // Retain recent retired snapshot(s) to avoid racing with a concurrent audio callback;
        // older ones beyond 4 swaps can be safely reclaimed on the non-RT thread.
        if (retiredStorages_.size() > 4) {
            delete retiredStorages_.front();
            retiredStorages_.erase(retiredStorages_.begin());
        }
    }
}

void SampleBank::clear() noexcept {
    builderZones_.clear();
    auto* empty = new SampleBankStorage();
    const SampleBankStorage* prev = activeStorage_.exchange(empty, std::memory_order_acq_rel);
    if (prev) {
        retiredStorages_.push_back(const_cast<SampleBankStorage*>(prev));
    }
}

bool SampleBank::registerPcmZone(
    uint8_t midiNote,
    const float* pcm,
    int32_t frames,
    int32_t sampleRate,
    uint8_t instrumentId,
    uint8_t rrIndex,
    uint8_t articulation,
    int16_t fineTuneCents
) {
    if (!pcm || frames < 16 || sampleRate <= 0) return false;
    SampleZoneData zone;
    zone.instrumentId = instrumentId;
    zone.midiNote = midiNote;
    zone.velMin = 0;
    zone.velMax = 127;
    zone.rrIndex = rrIndex;
    zone.articulation = articulation;
    zone.sampleRate = sampleRate;
    zone.attackSamples = static_cast<uint16_t>(std::min<int32_t>(frames, (sampleRate * 35) / 1000));
    zone.fineTuneCents = fineTuneCents;
    zone.pcmMono.assign(pcm, pcm + frames);

    // Replace existing zone with matching (instrument, midi, rr, articulation) if present
    auto it = std::find_if(builderZones_.begin(), builderZones_.end(), [&](const SampleZoneData& z) {
        return z.instrumentId == instrumentId && z.midiNote == midiNote &&
               z.rrIndex == rrIndex && z.articulation == articulation;
    });
    if (it != builderZones_.end()) {
        *it = std::move(zone);
    } else {
        builderZones_.push_back(std::move(zone));
    }
    publishBuilder();
    return true;
}

bool SampleBank::loadGbankV1(const uint8_t* data, size_t len) {
    if (!data || len < sizeof(GbankHeader)) return false;

    GbankHeader hdr{};
    std::memcpy(&hdr, data, sizeof(GbankHeader));
    if (hdr.magic != kGbankMagic || hdr.version != 1) return false;
    if (hdr.codec != GBANK_CODEC_PCM16_LE) return false; // Wave 1 supports PCM16_LE; Wave 2 adds Ogg
    if (hdr.entryCount == 0 || hdr.sampleRate == 0) return false;

    const size_t tableOffset = sizeof(GbankHeader);
    const size_t tableBytes = static_cast<size_t>(hdr.entryCount) * sizeof(GbankZoneEntry);
    if (tableOffset + tableBytes > len) return false;
    if (hdr.payloadOffset < tableOffset + tableBytes || hdr.payloadOffset > len) return false;
    if (static_cast<size_t>(hdr.payloadOffset) + hdr.payloadBytes > len) return false;

    std::vector<SampleZoneData> loaded;
    loaded.reserve(hdr.entryCount);

    for (uint32_t i = 0; i < hdr.entryCount; ++i) {
        GbankZoneEntry entry{};
        std::memcpy(&entry, data + tableOffset + i * sizeof(GbankZoneEntry), sizeof(GbankZoneEntry));

        const size_t dataStart = static_cast<size_t>(hdr.payloadOffset) + entry.dataOffset;
        if (dataStart + entry.dataBytes > len) return false;
        if (entry.frameCount < 16 || entry.dataBytes < static_cast<size_t>(entry.frameCount) * sizeof(int16_t)) {
            return false;
        }

        SampleZoneData zone;
        zone.instrumentId = entry.instrumentId;
        zone.midiNote = entry.midiNote;
        zone.velMin = entry.velMin;
        zone.velMax = entry.velMax;
        zone.rrIndex = entry.rrIndex;
        zone.articulation = entry.articulation;
        zone.sampleRate = entry.sampleRateOverride > 0 ? entry.sampleRateOverride : static_cast<int32_t>(hdr.sampleRate);
        zone.attackSamples = entry.attackSamples;
        zone.fineTuneCents = entry.fineTuneCents;
        zone.pcmMono.resize(entry.frameCount);

        const uint8_t* pcmPtr = data + dataStart;
        for (uint32_t f = 0; f < entry.frameCount; ++f) {
            const int16_t lo = pcmPtr[f * 2];
            const int16_t hi = pcmPtr[f * 2 + 1];
            const int16_t s = static_cast<int16_t>((lo & 0xFF) | ((hi & 0xFF) << 8));
            zone.pcmMono[f] = static_cast<float>(s) / 32768.0f;
        }
        loaded.push_back(std::move(zone));
    }

    builderZones_ = std::move(loaded);
    publishBuilder();
    return true;
}

const SampleZoneData* SampleBank::findZone(
    double targetMidi,
    uint8_t instrumentId,
    uint8_t rrSeed,
    uint8_t articulation,
    double maxDistSemitones
) const noexcept {
    const SampleBankStorage* storage = activeStorage_.load(std::memory_order_acquire);
    if (!storage || storage->zones.empty()) return nullptr;

    const SampleZoneData* best = nullptr;
    double bestScore = 1e9;

    for (const auto& z : storage->zones) {
        if (z.instrumentId != instrumentId) continue;
        const double dist = std::abs(static_cast<double>(z.midiNote) - targetMidi);
        if (dist > maxDistSemitones) continue;

        double score = dist;
        if (z.articulation != articulation) score += 0.25;
        if (z.rrIndex != (rrSeed & 3u)) score += 0.05;
        if (score < bestScore) {
            bestScore = score;
            best = &z;
        }
    }
    return best;
}

int32_t SampleBank::zoneCount() const noexcept {
    const SampleBankStorage* storage = activeStorage_.load(std::memory_order_acquire);
    return storage ? static_cast<int32_t>(storage->zones.size()) : 0;
}

} // namespace guitatuna::engine
