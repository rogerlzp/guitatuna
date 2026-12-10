#include "SampleBank.h"
#include <cassert>
#include <algorithm>
#include <array>
#include <cmath>
#include <cstring>
#include <chrono>
#include <utility>

namespace guitatuna::engine {

namespace {

constexpr int32_t kImaIndexTable[16] = {
    -1, -1, -1, -1, 2, 4, 6, 8,
    -1, -1, -1, -1, 2, 4, 6, 8
};

constexpr int32_t kImaStepTable[89] = {
    7, 8, 9, 10, 11, 12, 13, 14, 16, 17,
    19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
    50, 55, 60, 66, 73, 80, 88, 97, 107, 118,
    130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
    337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
    876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
    2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358,
    5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
    15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767
};

uint32_t computeCrc32(const uint8_t* data, size_t len) noexcept {
    uint32_t crc = 0xFFFFFFFFu;
    for (size_t i = 0; i < len; ++i) {
        crc ^= static_cast<uint32_t>(data[i]);
        for (int b = 0; b < 8; ++b) {
            const uint32_t mask = static_cast<uint32_t>(-(static_cast<int32_t>(crc & 1u)));
            crc = (crc >> 1) ^ (0xEDB88320u & mask);
        }
    }
    return crc ^ 0xFFFFFFFFu;
}

inline int16_t decodeImaNibble(uint8_t nibble, int32_t& predictor, int32_t& stepIdx) noexcept {
    const int32_t step = kImaStepTable[stepIdx];
    int32_t diff = step >> 3;
    if (nibble & 1u) diff += (step >> 2);
    if (nibble & 2u) diff += (step >> 1);
    if (nibble & 4u) diff += step;
    if (nibble & 8u) {
        predictor -= diff;
    } else {
        predictor += diff;
    }
    predictor = std::clamp<int32_t>(predictor, -32768, 32767);
    stepIdx = std::clamp<int32_t>(stepIdx + kImaIndexTable[nibble & 0x0Fu], 0, 88);
    return static_cast<int16_t>(predictor);
}

bool decodeImaAdpcmBlock(const uint8_t* src, size_t srcBytes, uint32_t frameCount, std::vector<float>& outPcm) {
    if (frameCount < 1 || srcBytes < 4) return false;
    const uint32_t remFrames = frameCount - 1;
    const size_t neededBytes = 4 + (static_cast<size_t>(remFrames) + 1) / 2;
    if (srcBytes < neededBytes) return false;

    int32_t predictor = static_cast<int16_t>((src[0] & 0xFF) | ((src[1] & 0xFF) << 8));
    int32_t stepIdx = std::clamp<int32_t>(src[2], 0, 88);

    outPcm.resize(frameCount);
    outPcm[0] = static_cast<float>(predictor) / 32768.0f;

    uint32_t outIdx = 1;
    const uint8_t* nibPtr = src + 4;
    const size_t pairBytes = srcBytes - 4;
    for (size_t b = 0; b < pairBytes && outIdx < frameCount; ++b) {
        const uint8_t packed = nibPtr[b];
        const int16_t s0 = decodeImaNibble(packed & 0x0Fu, predictor, stepIdx);
        outPcm[outIdx++] = static_cast<float>(s0) / 32768.0f;
        if (outIdx < frameCount) {
            const int16_t s1 = decodeImaNibble((packed >> 4) & 0x0Fu, predictor, stepIdx);
            outPcm[outIdx++] = static_cast<float>(s1) / 32768.0f;
        }
    }
    return outIdx == frameCount;
}

} // namespace

SampleBank::SampleBank() {
    activeStorage_.store(new SampleBankStorage(), std::memory_order_seq_cst);
    reclaimerThread_ = std::thread(&SampleBank::reclaimerLoop, this);
}

SampleBank::~SampleBank() {
    {
        std::lock_guard<std::mutex> lock(retiredMutex_);
        stopReclaimer_.store(true, std::memory_order_release);
    }
    retiredCv_.notify_all();
    if (reclaimerThread_.joinable()) reclaimerThread_.join();

    // AudioEngineCore destroys its voices before SampleBank. No lease may
    // outlive its owning bank; this assertion-by-contract is checked in tests.
    SampleBankStorage* current = activeStorage_.exchange(nullptr, std::memory_order_seq_cst);
    assert(!current || current->leaseCount.load(std::memory_order_seq_cst) == 0);
    delete current;
    std::lock_guard<std::mutex> lock(retiredMutex_);
    while (retiredHead_) {
        SampleBankStorage* old = retiredHead_;
        retiredHead_ = old->retiredNext;
        assert(old->leaseCount.load(std::memory_order_seq_cst) == 0);
        delete old;
    }
    retiredCount_ = 0;
}

SampleBankStorage* SampleBank::pinActiveStorage() const noexcept {
    // The gate closes the load-pointer / increment-refcount reclamation race.
    // seq_cst gives the exchange, gate and lease-count operations one total order.
    acquiringReaders_.fetch_add(1, std::memory_order_seq_cst);
    SampleBankStorage* storage = activeStorage_.load(std::memory_order_seq_cst);
    if (storage) storage->leaseCount.fetch_add(1, std::memory_order_seq_cst);
    acquiringReaders_.fetch_sub(1, std::memory_order_seq_cst);
    return storage;
}

void SampleBank::unpinStorage(SampleBankStorage* storage) const noexcept {
    if (storage) storage->leaseCount.fetch_sub(1, std::memory_order_seq_cst);
}

void SampleBank::reclaimRetired() noexcept {
    if (acquiringReaders_.load(std::memory_order_seq_cst) != 0) return;
    std::lock_guard<std::mutex> lock(retiredMutex_);
    if (acquiringReaders_.load(std::memory_order_seq_cst) != 0) return;
    SampleBankStorage** link = &retiredHead_;
    while (*link) {
        SampleBankStorage* old = *link;
        if (old->leaseCount.load(std::memory_order_seq_cst) == 0 &&
            acquiringReaders_.load(std::memory_order_seq_cst) == 0) {
            *link = old->retiredNext;
            delete old;
            --retiredCount_;
        } else {
            link = &old->retiredNext;
        }
    }
}

void SampleBank::reclaimerLoop() noexcept {
    while (true) {
        {
            std::unique_lock<std::mutex> lock(retiredMutex_);
            if (stopReclaimer_.load(std::memory_order_acquire)) break;
            if (!retiredHead_) {
                retiredCv_.wait(lock, [this]() noexcept {
                    return stopReclaimer_.load(std::memory_order_acquire) || retiredHead_ != nullptr;
                });
                if (stopReclaimer_.load(std::memory_order_acquire)) break;
            } else {
                retiredCv_.wait_for(lock, std::chrono::milliseconds(20), [this]() noexcept {
                    return stopReclaimer_.load(std::memory_order_acquire);
                });
                if (stopReclaimer_.load(std::memory_order_acquire)) break;
            }
        }
        reclaimRetired();
    }
}

int32_t SampleBank::retiredStorageCountForDiagnostics() const noexcept {
    std::lock_guard<std::mutex> lock(retiredMutex_);
    return retiredCount_;
}

void SampleBank::publishBuilder(uint64_t currentSampleCounter, uint64_t currentRtEpoch) {
    auto* next = new SampleBankStorage();
    next->zones = builderZones_;
    SampleBankStorage* prev = activeStorage_.exchange(next, std::memory_order_seq_cst);
    if (prev) {
        prev->retiredAtSample = currentSampleCounter;
        prev->retiredAtEpoch = currentRtEpoch;
        {
            std::lock_guard<std::mutex> lock(retiredMutex_);
            prev->retiredNext = retiredHead_;
            retiredHead_ = prev;
            ++retiredCount_;
        }
        retiredCv_.notify_one();
    }
}

void SampleBank::clear(uint64_t currentSampleCounter, uint64_t currentRtEpoch) noexcept {
    builderZones_.clear();
    auto* empty = new SampleBankStorage();
    SampleBankStorage* prev = activeStorage_.exchange(empty, std::memory_order_seq_cst);
    if (prev) {
        prev->retiredAtSample = currentSampleCounter;
        prev->retiredAtEpoch = currentRtEpoch;
        {
            std::lock_guard<std::mutex> lock(retiredMutex_);
            prev->retiredNext = retiredHead_;
            retiredHead_ = prev;
            ++retiredCount_;
        }
        retiredCv_.notify_one();
    }
}

void SampleBank::beginBatch() {
    builderZones_.clear();
}

bool SampleBank::addPcmZoneToBatch(
    uint8_t midiNote,
    const float* pcm,
    int32_t frames,
    int32_t sampleRate,
    uint8_t instrumentId,
    uint8_t velMin,
    uint8_t velMax,
    uint8_t rrIndex,
    uint8_t articulation,
    int16_t fineTuneCents
) {
    if (!pcm || frames < 16 || sampleRate <= 0) return false;
    SampleZoneData zone;
    zone.instrumentId = instrumentId;
    zone.midiNote = midiNote;
    zone.velMin = std::min(velMin, velMax);
    zone.velMax = std::max(velMin, velMax);
    zone.rrIndex = rrIndex;
    zone.articulation = articulation;
    zone.sampleRate = sampleRate;
    zone.attackSamples = static_cast<uint16_t>(std::min<int32_t>(frames, (sampleRate * 35) / 1000));
    zone.fineTuneCents = fineTuneCents;
    zone.pcmMono.assign(pcm, pcm + frames);

    auto it = std::find_if(builderZones_.begin(), builderZones_.end(), [&](const SampleZoneData& z) {
        return z.instrumentId == instrumentId &&
               z.midiNote == midiNote &&
               z.velMin == zone.velMin &&
               z.velMax == zone.velMax &&
               z.rrIndex == rrIndex &&
               z.articulation == articulation;
    });
    if (it != builderZones_.end()) {
        *it = std::move(zone);
    } else {
        builderZones_.push_back(std::move(zone));
    }
    return true;
}

void SampleBank::commitBatch(uint64_t currentSampleCounter, uint64_t currentRtEpoch) {
    publishBuilder(currentSampleCounter, currentRtEpoch);
}

bool SampleBank::registerPcmZone(
    uint8_t midiNote,
    const float* pcm,
    int32_t frames,
    int32_t sampleRate,
    uint8_t instrumentId,
    uint8_t rrIndex,
    uint8_t articulation,
    int16_t fineTuneCents,
    uint64_t currentSampleCounter,
    uint64_t currentRtEpoch
) {
    if (!addPcmZoneToBatch(midiNote, pcm, frames, sampleRate, instrumentId, 0, 127, rrIndex, articulation, fineTuneCents)) {
        return false;
    }
    publishBuilder(currentSampleCounter, currentRtEpoch);
    return true;
}

bool SampleBank::loadGbankV1(const uint8_t* data, size_t len, uint64_t currentSampleCounter, uint64_t currentRtEpoch) {
    if (!data || len < sizeof(GbankHeader)) return false;

    GbankHeader hdr{};
    std::memcpy(&hdr, data, sizeof(GbankHeader));
    if (hdr.magic != kGbankMagic || hdr.version != 1) return false;
    if (hdr.codec != GBANK_CODEC_PCM16_LE && hdr.codec != GBANK_CODEC_IMA_ADPCM) return false;
    if (hdr.entryCount == 0 || hdr.sampleRate == 0) return false;

    const size_t tableOffset = sizeof(GbankHeader);
    const size_t tableBytes = static_cast<size_t>(hdr.entryCount) * sizeof(GbankZoneEntry);
    if (tableOffset + tableBytes > len) return false;
    if (hdr.payloadOffset < tableOffset + tableBytes || hdr.payloadOffset > len) return false;
    if (static_cast<size_t>(hdr.payloadOffset) + hdr.payloadBytes > len) return false;

    if (hdr.crc32 != 0 && hdr.payloadBytes > 0) {
        const uint32_t actualCrc = computeCrc32(data + hdr.payloadOffset, hdr.payloadBytes);
        if (actualCrc != hdr.crc32) {
            return false;
        }
    }

    std::vector<SampleZoneData> loaded;
    loaded.reserve(hdr.entryCount);

    for (uint32_t i = 0; i < hdr.entryCount; ++i) {
        GbankZoneEntry entry{};
        std::memcpy(&entry, data + tableOffset + i * sizeof(GbankZoneEntry), sizeof(GbankZoneEntry));

        if (static_cast<size_t>(entry.dataOffset) + entry.dataBytes > hdr.payloadBytes) return false;
        const size_t dataStart = static_cast<size_t>(hdr.payloadOffset) + entry.dataOffset;
        if (dataStart + entry.dataBytes > len) return false;
        if (entry.frameCount < 16) return false;

        SampleZoneData zone;
        zone.instrumentId = entry.instrumentId;
        zone.midiNote = entry.midiNote;
        zone.velMin = std::min(entry.velMin, entry.velMax);
        zone.velMax = std::max(entry.velMin, entry.velMax);
        zone.rrIndex = entry.rrIndex;
        zone.articulation = entry.articulation;
        zone.sampleRate = entry.sampleRateOverride > 0 ? entry.sampleRateOverride : static_cast<int32_t>(hdr.sampleRate);
        zone.attackSamples = entry.attackSamples;
        zone.fineTuneCents = entry.fineTuneCents;

        const uint8_t* zonePtr = data + dataStart;
        if (hdr.codec == GBANK_CODEC_PCM16_LE) {
            if (entry.dataBytes < static_cast<size_t>(entry.frameCount) * sizeof(int16_t)) {
                return false;
            }
            zone.pcmMono.resize(entry.frameCount);
            for (uint32_t f = 0; f < entry.frameCount; ++f) {
                const int16_t lo = zonePtr[f * 2];
                const int16_t hi = zonePtr[f * 2 + 1];
                const int16_t s = static_cast<int16_t>((lo & 0xFF) | ((hi & 0xFF) << 8));
                zone.pcmMono[f] = static_cast<float>(s) / 32768.0f;
            }
        } else {
            if (!decodeImaAdpcmBlock(zonePtr, entry.dataBytes, entry.frameCount, zone.pcmMono)) {
                return false;
            }
            if (zone.instrumentId != INSTR_PERCUSSION &&
                zone.articulation != static_cast<uint8_t>(ArticulationId::FRET_NOISE) &&
                !zone.pcmMono.empty()) {
                const double srSafe = static_cast<double>(std::max(16000, zone.sampleRate));
                const float smoothAlpha = static_cast<float>(std::exp(-2.0 * 3.14159265358979323846 * 12500.0 / srSafe));
                float prevY = zone.pcmMono[0];
                for (size_t f = 1; f < zone.pcmMono.size(); ++f) {
                    prevY = (1.0f - smoothAlpha) * zone.pcmMono[f] + smoothAlpha * prevY;
                    zone.pcmMono[f] = prevY;
                }
            }
        }
        loaded.push_back(std::move(zone));
    }

    builderZones_ = std::move(loaded);
    publishBuilder(currentSampleCounter, currentRtEpoch);
    return true;
}

SampleZoneLease SampleBank::acquireZone(
    double targetMidi,
    uint8_t instrumentId,
    uint8_t velocity,
    uint8_t rrSeed,
    uint8_t articulation,
    double maxDistSemitones
) const noexcept {
    SampleBankStorage* storage = pinActiveStorage();
    if (!storage) return {};
    const SampleZoneData* best = nullptr;
    double bestScore = 1e9;
    const uint8_t desiredRr = static_cast<uint8_t>(rrSeed & 3u);
    const uint8_t desiredRr2 = static_cast<uint8_t>(rrSeed & 1u);
    const bool wantsFretNoise = (articulation == static_cast<uint8_t>(ArticulationId::FRET_NOISE));
    const bool isElectricInstr =
        (instrumentId == INSTR_ELECTRIC_CLEAN) || (instrumentId == INSTR_ELECTRIC_DRIVE);
    const bool wantsNativePalmMute =
        (articulation == static_cast<uint8_t>(ArticulationId::PALM_MUTE)) && isElectricInstr;

    for (const auto& z : storage->zones) {
        if (z.instrumentId != instrumentId) continue;
        if (wantsFretNoise && z.articulation != static_cast<uint8_t>(ArticulationId::FRET_NOISE)) continue;
        if (!wantsFretNoise && z.articulation == static_cast<uint8_t>(ArticulationId::FRET_NOISE)) continue;
        if (!wantsNativePalmMute && z.articulation == static_cast<uint8_t>(ArticulationId::PALM_MUTE)) continue;
        const double dist = std::abs(static_cast<double>(z.midiNote) - targetMidi);
        const double effMaxDist = wantsFretNoise ? 12.0 : (wantsNativePalmMute ? std::max(maxDistSemitones, 7.0) : maxDistSemitones);
        if (dist > effMaxDist) continue;
        double velPenalty = 0.0;
        if (velocity < z.velMin) velPenalty = static_cast<double>(z.velMin - velocity) * 0.06;
        else if (velocity > z.velMax) velPenalty = static_cast<double>(velocity - z.velMax) * 0.06;
        double score = dist + velPenalty;
        if (z.articulation != articulation) score += wantsNativePalmMute ? 4.50 : 0.25;
        const uint8_t rrMatch = (z.rrIndex >= 2) ? desiredRr : desiredRr2;
        if ((z.rrIndex & 3u) != rrMatch && (z.rrIndex & 1u) != desiredRr2) score += 0.12;
        else if (z.rrIndex != rrMatch) score += 0.05;
        if (score < bestScore) { bestScore = score; best = &z; }
    }
    return SampleZoneLease(storage, best);
}

bool SampleBank::hasInstrument(uint8_t instrumentId) const noexcept {
    SampleBankStorage* storage = pinActiveStorage();
    if (!storage) return false;
    bool found = false;
    for (const auto& z : storage->zones) {
        if (z.instrumentId == instrumentId) { found = true; break; }
    }
    unpinStorage(storage);
    return found;
}

int32_t SampleBank::zoneCount() const noexcept {
    SampleBankStorage* storage = pinActiveStorage();
    if (!storage) return 0;
    const int32_t count = static_cast<int32_t>(storage->zones.size());
    unpinStorage(storage);
    return count;
}

} // namespace guitatuna::engine
