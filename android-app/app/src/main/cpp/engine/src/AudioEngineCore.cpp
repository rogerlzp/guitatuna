#include "AudioEngineCore.h"
#include "RealtimeGuard.h"
#include <algorithm>
#include <cmath>
#include <cstring>
#include <chrono>
#include <thread>
#include <utility>

namespace guitatuna::engine {

#ifdef GUITAR_ENGINE_TEST_ALLOC_GUARD
thread_local bool g_inRealtimeAudioCallback = false;
#endif

namespace {

inline double midiToHz(int32_t midi) noexcept {
    return 440.0 * std::pow(2.0, (static_cast<double>(midi) - 69.0) / 12.0);
}

inline int32_t hzToApproxMidi(double hz) noexcept {
    return static_cast<int32_t>(std::llround(69.0 + 12.0 * std::log2(std::max(25.0, hz) / 440.0)));
}

inline int32_t inferGuitarStringChannel(int32_t midi) noexcept {
    if (midi < 45) return 6;
    if (midi < 50) return 5;
    if (midi < 55) return 4;
    if (midi < 59) return 3;
    if (midi < 64) return 2;
    return 1;
}

inline uint8_t velocityFromGain(float gain) noexcept {
    const int32_t v = static_cast<int32_t>(std::llround(std::clamp(gain / 0.38f, 0.30f, 1.0f) * 127.0f));
    return static_cast<uint8_t>(std::clamp(v, 38, 127));
}

} // namespace

AudioEngineCore::AudioEngineCore() {
    for (auto& slot : planSlots_) {
        slot.reserveMax();
    }
    prepare(kDefaultSampleRate);
    schedulerWorkerThread_ = std::thread([this] { schedulerLookAheadWorker(); });
}

AudioEngineCore::~AudioEngineCore() {
    {
        std::lock_guard<std::mutex> lk(schedulerWakeMutex_);
        stopSchedulerWorker_.store(true, std::memory_order_release);
    }
    schedulerWakeCv_.notify_all();
    if (schedulerWorkerThread_.joinable()) schedulerWorkerThread_.join();
}

void AudioEngineCore::wakeSchedulerWorker(bool armPlan) noexcept {
    {
        std::lock_guard<std::mutex> lk(schedulerWakeMutex_);
        if (armPlan) {
            schedulerPlanArmed_.store(true, std::memory_order_release);
        }
    }
    schedulerWakeCv_.notify_all();
}

void AudioEngineCore::prepare(int32_t sampleRate) {
    std::lock_guard<std::mutex> lock(nonRtMutex_);
    sampleRate_ = sampleRate > 0 ? sampleRate : kDefaultSampleRate;
    clock_.setSampleRate(sampleRate_);
    drumBank_.prepare(sampleRate_);
    mixingBus_.prepare(sampleRate_);
    for (auto& v : stringVoices_) { releasePreparedVoice(v); v.reset(); }
    for (auto& d : drumVoices_) d.reset();
    initSympatheticStrings(sampleRate_);
    leadDuckEnv_ = 0.0f;
    leadDuckAtk_ = static_cast<float>(1.0 - std::exp(-1.0 / (0.012 * sampleRate_)));
    leadDuckRel_ = static_cast<float>(1.0 - std::exp(-1.0 / (0.140 * sampleRate_)));
    snapSampleRate_.store(sampleRate_, std::memory_order_relaxed);
    prepared_ = true;
    schedulerReadyGeneration_.store(0, std::memory_order_release);
    schedulerScheduleRevision_.fetch_add(1, std::memory_order_acq_rel);
}

void AudioEngineCore::resetOfflineState() noexcept {
    std::lock_guard<std::mutex> lock(nonRtMutex_);
    std::lock_guard<std::mutex> producerLock(preparedProducerMutex_);
    EngineCommand staleCmd{};
    while (cmdQueue_.pop(staleCmd)) {
        // Discard any pending offline command before starting an isolated clip render.
    }
    scheduler_.stop();
    for (auto& v : stringVoices_) {
        releasePreparedVoice(v);
        v.reset();
    }
    for (auto& d : drumVoices_) {
        d.reset();
    }
    for (auto& st : sympStrings_) {
        st.ring.fill(0.0f);
        st.pos = 0;
        st.lp = 0.0f;
    }
    mixingBus_.resetState();
    leadDuckEnv_ = 0.0f;
    rhythmHoldSamples_ = 0;
    compHoldSamples_ = 0;
    voiceTriggerSeq_ = 1;
    rrSeedCounter_ = 0;
    snapSampleCounter_.store(0, std::memory_order_relaxed);
    snapActiveVoices_.store(0, std::memory_order_relaxed);
    snapTailQuiet_.store(1, std::memory_order_relaxed);
}

void AudioEngineCore::syncSampleRateIfNeeded(int32_t sampleRate) {
    const int32_t safeSr = sampleRate > 0 ? sampleRate : kDefaultSampleRate;
    std::lock_guard<std::mutex> lock(nonRtMutex_);
    if (prepared_ && safeSr == sampleRate_) {
        return;
    }
    sampleRate_ = safeSr;
    clock_.setSampleRate(sampleRate_);
    drumBank_.prepare(sampleRate_);
    mixingBus_.syncSampleRate(sampleRate_);
    initSympatheticStrings(sampleRate_);
    snapSampleRate_.store(sampleRate_, std::memory_order_relaxed);
    prepared_ = true;
    schedulerReadyGeneration_.store(0, std::memory_order_release);
    schedulerScheduleRevision_.fetch_add(1, std::memory_order_acq_rel);
}

bool AudioEngineCore::enqueueCommand(const EngineCommand& input) noexcept {
    std::lock_guard<std::mutex> lock(nonRtMutex_);
    std::lock_guard<std::mutex> producerLock(preparedProducerMutex_);
    EngineCommand cmd = input;
    cmd.reserved = kNoPreparedVoiceSlot;
    std::size_t preparedIndex = 0;
    bool hasPrepared = false;
    if (static_cast<CmdType>(cmd.cmdType) == CmdType::STRUM_CHORD) {
        const int32_t noteCount = std::clamp<int32_t>(cmd.noteCount, 0, 6);
        if (noteCount == 0) return false;
        uint8_t sorted[6]{};
        uint8_t ordered[6]{};
        for (int32_t i = 0; i < noteCount; ++i) sorted[i] = cmd.notes[i];
        std::sort(sorted, sorted + noteCount);
        const bool upstroke = (cmd.flags & CMD_FLAG_UPSTROKE) != 0;
        const int32_t playCount = upstroke ? std::min<int32_t>(4, noteCount) : noteCount;
        for (int32_t i = 0; i < playCount; ++i) {
            ordered[i] = upstroke ? sorted[noteCount - 1 - i] : sorted[i];
        }

        // All-or-nothing batch: a chord must never consume only a subset of
        // prepared slots and then silently fall back note-by-note on the RT thread.
        std::array<std::size_t, 6> indices{};
        int32_t acquiredCount = 0;
        const float baseGain = cmd.f2 > 0.0f ? cmd.f2 : 0.28f;
        const uint8_t baseVel = velocityFromGain(baseGain);
        const uint32_t batchSeed = 0x5354524Du ^ static_cast<uint32_t>(ordered[0]) ^
                                   (static_cast<uint32_t>(playCount) << 16);
        for (int32_t idx = 0; idx < playCount; ++idx) {
            const uint32_t h = (batchSeed + static_cast<uint32_t>(idx) * 131u) * 2654435761u ^
                               ((batchSeed + static_cast<uint32_t>(idx) * 131u) * 2654435761u >> 16);
            const float jitterGain = 1.0f +
                ((static_cast<float>((h >> 16) & 0xFFFFu) / 32767.5f) - 1.0f) * 0.04f;
            const int32_t midi = ordered[idx];
            const int32_t channel = upstroke ? std::clamp(idx + 1, 1, 6) : std::clamp(6 - idx, 1, 6);
            float noteGain = baseGain * jitterGain;
            if (upstroke) noteGain *= 0.72f * (1.0f - idx * 0.05f);
            else noteGain *= (idx == 0) ? 1.04f : ((idx == playCount - 1) ? 0.84f : 0.92f);
            const float warmth = upstroke ? 0.15f : std::clamp(0.21f - idx * 0.010f, 0.14f, 0.22f);
            const float pan = std::clamp(-0.48f + (6 - channel) * 0.175f, -0.50f, 0.42f);
            const uint32_t noteSeed = static_cast<uint32_t>(idx & 3);
            PreparedVoiceState* state = preparedVoicePool_.acquireForBuild(&indices[idx]);
            if (!state || indices[idx] >= kNoPreparedVoiceSlot) break;
            ++acquiredCount;
            WaveguideStringVoice::prepareNoteOn(
                *state, midiToHz(midi), 1.95, noteGain, warmth, pan, channel,
                StemId::GUITAR, upstroke ? ArticulationId::UPSTROKE : ArticulationId::NONE,
                false, false, sampleRate_, noteSeed, baseVel
            );
        }
        if (acquiredCount != playCount) {
            for (int32_t i = 0; i < acquiredCount; ++i) preparedVoicePool_.cancelBuild(indices[i]);
            return false;
        }
        uint32_t packedSlots = 0;
        for (int32_t i = 0; i < playCount; ++i) {
            if (!preparedVoicePool_.publishReady(indices[i])) {
                for (int32_t j = 0; j < playCount; ++j) {
                    preparedVoicePool_.cancelReady(indices[j]);
                    preparedVoicePool_.cancelBuild(indices[j]);
                }
                return false;
            }
            packedSlots |= (static_cast<uint32_t>(indices[i]) & 0x1Fu) << (i * 5);
        }
        cmd.i0 = static_cast<int32_t>(packedSlots);
        cmd.transpose = static_cast<int8_t>(0x40u | static_cast<uint8_t>(playCount));
        hasPrepared = true;
    } else if (static_cast<CmdType>(cmd.cmdType) == CmdType::PLUCK_NOTE) {
        PreparedVoiceState* state = preparedVoicePool_.acquireForBuild(&preparedIndex);
        if (!state || preparedIndex >= kNoPreparedVoiceSlot) return false;
        const bool isBass = (cmd.flags & CMD_FLAG_IS_BASS) != 0;
        const double hz = cmd.f0 > 1.0f ? static_cast<double>(cmd.f0) : midiToHz(cmd.notes[0]);
        const double dur = cmd.f1 > 0.05f ? static_cast<double>(cmd.f1) : 1.55;
        const float gain = cmd.f2 > 0.0f ? cmd.f2 : 0.38f;
        const float warmth = cmd.i0 > 0 ? (static_cast<float>(cmd.i0) / 65536.0f) : 0.24f;
        const int32_t midi = hzToApproxMidi(hz);
        const int32_t channel = cmd.channel > 0 ? static_cast<int32_t>(cmd.channel) : (isBass ? 7 : inferGuitarStringChannel(midi));
        const float pan = isBass ? 0.0f : std::clamp(-0.18f + (6 - channel) * 0.06f, -0.25f, 0.25f);
        const bool exactPitch = (cmd.flags & CMD_FLAG_EXACT_PITCH) != 0;
        const uint32_t prepareSeed = exactPitch
            ? 0u : externalPreparedSeed_.fetch_add(1, std::memory_order_relaxed);
        WaveguideStringVoice::prepareNoteOn(*state, hz, dur, gain, warmth, pan, channel,
            (channel >= 8) ? StemId::LEAD : (isBass ? StemId::BASS : StemId::GUITAR),
            static_cast<ArticulationId>(cmd.articulation), isBass, exactPitch,
            sampleRate_, prepareSeed, velocityFromGain(gain));
        if (!preparedVoicePool_.publishReady(preparedIndex)) {
            preparedVoicePool_.cancelBuild(preparedIndex);
            return false;
        }
        cmd.reserved = static_cast<uint8_t>(preparedIndex);
        hasPrepared = true;
    }
    if (cmdQueue_.push(cmd)) return true;
    if (hasPrepared) {
        if (static_cast<CmdType>(cmd.cmdType) == CmdType::STRUM_CHORD) {
            const int32_t count = cmd.transpose & 0x07;
            const uint32_t packed = static_cast<uint32_t>(cmd.i0);
            for (int32_t i = 0; i < count; ++i) {
                preparedVoicePool_.cancelReady((packed >> (i * 5)) & 0x1Fu);
            }
        } else {
            preparedVoicePool_.cancelReady(preparedIndex);
        }
    }
    return false;
}

void AudioEngineCore::setSpeakerOptimization(bool enabled) noexcept {
    EngineCommand cmd = EngineCommand::makeEmpty(CmdType::SET_SPEAKER_OPT);
    if (enabled) cmd.flags |= CMD_FLAG_ENABLED;
    enqueueCommand(cmd);
}

void AudioEngineCore::setGuitarTimbreMode(uint8_t mode) noexcept {
    const uint8_t clamped = std::min<uint8_t>(mode, static_cast<uint8_t>(TIMBRE_ELECTRIC_DRIVE));
    requestedTimbreMode_.store(clamped, std::memory_order_relaxed);
    EngineCommand cmd = EngineCommand::makeEmpty(CmdType::SET_GUITAR_TIMBRE);
    cmd.channel = clamped;
    enqueueCommand(cmd);
}

void AudioEngineCore::setMasterTrimDb(float db) noexcept {
    masterTrimDb_.store(std::clamp(db, -6.0f, 6.0f), std::memory_order_relaxed);
}

bool AudioEngineCore::loadPlaybackPlanGpl1(
    const uint8_t* data,
    size_t len,
    int32_t loopStartBar,
    int32_t loopEndBar,
    double speed,
    int32_t transpose,
    uint8_t muteMask
) {
    if (!data || len < sizeof(Gpl1Header)) return false;

    Gpl1Header hdr{};
    std::memcpy(&hdr, data, sizeof(Gpl1Header));
    if (hdr.magic != kGpl1Magic || hdr.version != 1) return false;
    if (hdr.eventCount > kMaxPlanEvents) return false;
    const size_t expectedBytes = sizeof(Gpl1Header) + static_cast<size_t>(hdr.eventCount) * sizeof(EventRecord);
    if (len < expectedBytes) return false;

    std::lock_guard<std::mutex> lock(nonRtMutex_);
    const int32_t activeIdx = activePlanSlot_.load(std::memory_order_acquire);
    int32_t pendingIdx = pendingPlanSlot_.load(std::memory_order_acquire);
    if (pendingIdx >= 0 && pendingIdx != activeIdx) return false;
    if (pendingIdx == activeIdx) {
        pendingPlanSlot_.store(-1, std::memory_order_release);
        pendingIdx = -1;
    }
    int32_t chosen = -1;
    for (int32_t attempt = 0; attempt < kPlanSlotCount; ++attempt) {
        const int32_t candidate = (nextWritePlanSlot_ + attempt) % kPlanSlotCount;
        if (candidate != activeIdx && candidate != pendingIdx &&
            planSlots_[candidate].workerReaders.load(std::memory_order_acquire) == 0) {
            chosen = candidate;
            break;
        }
    }
    if (chosen < 0) return false;
    nextWritePlanSlot_ = (chosen + 1) % kPlanSlotCount;
    pendingPlanSlot_.store(chosen, std::memory_order_release);

    PlanSlot& slot = planSlots_[chosen];
    slot.header = hdr;
    slot.generation = nextPlanGeneration_++;
    if (slot.generation == 0) slot.generation = nextPlanGeneration_++;
    slot.activeCount = hdr.eventCount;
    if (hdr.eventCount > 0) {
        std::memcpy(slot.events.data(), data + sizeof(Gpl1Header),
                    static_cast<size_t>(hdr.eventCount) * sizeof(EventRecord));
    }
    slot.pendingLoopStartBar = loopStartBar;
    slot.pendingLoopEndBar = loopEndBar;
    slot.pendingSpeed = speed;
    slot.pendingTranspose = transpose;
    slot.pendingMuteMask = muteMask;
    bool hasRhythm = false;
    const double bpmSafe = static_cast<double>(std::clamp<uint16_t>(hdr.bpm, 40, 240));
    const double ppqSafe = static_cast<double>(hdr.ppq > 0 ? hdr.ppq : kDefaultPpq);
    const int32_t ticks65ms = std::max<int32_t>(1, static_cast<int32_t>(std::llround((bpmSafe * ppqSafe * 0.065) / 60.0)));
    int32_t totalClusters = 0;
    int32_t chordClusters = 0;
    int32_t clStartTick = -1;
    uint32_t clStrMask = 0;
    auto popcountMask = [](uint32_t mask) noexcept {
        int32_t c = 0;
        while (mask) {
            c += static_cast<int32_t>(mask & 1u);
            mask >>= 1u;
        }
        return c;
    };
    for (uint32_t i = 0; i < hdr.eventCount; ++i) {
        const EventRecord& ev = slot.events[i];
        const auto st = static_cast<StemId>(ev.stem);
        if (st == StemId::BASS ||
            (st == StemId::DRUMS && ev.drumType == static_cast<uint8_t>(DrumPieceId::KICK))) {
            hasRhythm = true;
        }
        if (st == StemId::GUITAR &&
            ev.articulation != static_cast<uint8_t>(ArticulationId::CHUCK) &&
            ev.articulation != static_cast<uint8_t>(ArticulationId::FRET_NOISE)) {
            const uint32_t chBit = (ev.stringChannel >= 1 && ev.stringChannel <= 6)
                ? (1u << (ev.stringChannel - 1))
                : (1u << (ev.midiNote % 6));
            if (clStartTick < 0 || (ev.tick - clStartTick) > ticks65ms) {
                if (clStartTick >= 0) {
                    ++totalClusters;
                    if (popcountMask(clStrMask) >= 3) ++chordClusters;
                }
                clStartTick = ev.tick;
                clStrMask = chBit;
            } else {
                clStrMask |= chBit;
            }
        }
    }
    if (clStartTick >= 0) {
        ++totalClusters;
        if (popcountMask(clStrMask) >= 3) ++chordClusters;
    }
    slot.hasRhythmSection = hasRhythm;
    slot.isCompingPlan = (chordClusters >= 4) && (chordClusters * 100 >= totalClusters * 15);

    EngineCommand cmd = EngineCommand::makeEmpty(CmdType::ACTIVATE_PLAN);
    cmd.channel = static_cast<uint8_t>(chosen);
    if (!cmdQueue_.push(cmd)) {
        int32_t expectedPending = chosen;
        pendingPlanSlot_.compare_exchange_strong(expectedPending, -1, std::memory_order_acq_rel);
        return false;
    }
    wakeSchedulerWorker(/*armPlan=*/true);
    return true;
}

void AudioEngineCore::pushSampleStatusCommandLocked() noexcept {
    const bool hasRealGuitar =
        sampleBank_.hasInstrument(INSTR_NYLON_GUITAR) ||
        sampleBank_.hasInstrument(INSTR_STEEL_GUITAR) ||
        sampleBank_.hasInstrument(INSTR_ELECTRIC_CLEAN) ||
        sampleBank_.hasInstrument(INSTR_ELECTRIC_DRIVE);
    snapLoadedZones_.store(sampleBank_.zoneCount(), std::memory_order_relaxed);
    snapRealSamplesActive_.store(hasRealGuitar ? 1 : 0, std::memory_order_relaxed);

    EngineCommand cmd = EngineCommand::makeEmpty(CmdType::SET_REAL_SAMPLES_ACTIVE);
    if (hasRealGuitar) cmd.flags |= CMD_FLAG_ENABLED;
    cmdQueue_.push(cmd);

    sampleBank_.reclaimRetired();
}

bool AudioEngineCore::loadGbankV1(const uint8_t* data, size_t len) {
    std::lock_guard<std::mutex> lock(nonRtMutex_);
    const uint64_t curCounter = static_cast<uint64_t>(std::max<int64_t>(0, snapSampleCounter_.load(std::memory_order_relaxed)));
    const uint64_t curEpoch = rtEpoch_.load(std::memory_order_acquire);
    const bool ok = sampleBank_.loadGbankV1(data, len, curCounter, curEpoch);
    if (ok) {
        schedulerReadyGeneration_.store(0, std::memory_order_release);
        schedulerScheduleRevision_.fetch_add(1, std::memory_order_acq_rel);
        pushSampleStatusCommandLocked();
    }
    return ok;
}

bool AudioEngineCore::registerWavZone(uint8_t midiNote, const float* pcmMono, int32_t frames, int32_t sampleRate) {
    std::lock_guard<std::mutex> lock(nonRtMutex_);
    const uint64_t curCounter = static_cast<uint64_t>(std::max<int64_t>(0, snapSampleCounter_.load(std::memory_order_relaxed)));
    const uint64_t curEpoch = rtEpoch_.load(std::memory_order_acquire);
    const bool ok = sampleBank_.registerPcmZone(midiNote, pcmMono, frames, sampleRate, INSTR_NYLON_GUITAR, 0, 0, 0, curCounter, curEpoch);
    if (ok) {
        schedulerReadyGeneration_.store(0, std::memory_order_release);
        schedulerScheduleRevision_.fetch_add(1, std::memory_order_acq_rel);
        pushSampleStatusCommandLocked();
    }
    return ok;
}

void AudioEngineCore::beginWavBatch() {
    std::lock_guard<std::mutex> lock(nonRtMutex_);
    sampleBank_.beginBatch();
}

bool AudioEngineCore::addWavZoneBatch(
    uint8_t midiNote,
    const float* pcmMono,
    int32_t frames,
    int32_t sampleRate,
    uint8_t instrumentId,
    uint8_t velMin,
    uint8_t velMax,
    uint8_t rrIndex,
    uint8_t articulation
) {
    std::lock_guard<std::mutex> lock(nonRtMutex_);
    return sampleBank_.addPcmZoneToBatch(
        midiNote, pcmMono, frames, sampleRate, instrumentId, velMin, velMax, rrIndex, articulation, 0
    );
}

void AudioEngineCore::commitWavBatch() {
    std::lock_guard<std::mutex> lock(nonRtMutex_);
    const uint64_t curCounter = static_cast<uint64_t>(std::max<int64_t>(0, snapSampleCounter_.load(std::memory_order_relaxed)));
    const uint64_t curEpoch = rtEpoch_.load(std::memory_order_acquire);
    sampleBank_.commitBatch(curCounter, curEpoch);
    schedulerReadyGeneration_.store(0, std::memory_order_release);
    schedulerScheduleRevision_.fetch_add(1, std::memory_order_acq_rel);
    pushSampleStatusCommandLocked();
}

void AudioEngineCore::clearSampleBank() {
    std::lock_guard<std::mutex> lock(nonRtMutex_);
    const uint64_t curCounter = static_cast<uint64_t>(std::max<int64_t>(0, snapSampleCounter_.load(std::memory_order_relaxed)));
    const uint64_t curEpoch = rtEpoch_.load(std::memory_order_acquire);
    sampleBank_.clear(curCounter, curEpoch);
    schedulerReadyGeneration_.store(0, std::memory_order_release);
    schedulerScheduleRevision_.fetch_add(1, std::memory_order_acq_rel);
    pushSampleStatusCommandLocked();
}

TransportSnapshot AudioEngineCore::readTransportSnapshot() const noexcept {
    TransportSnapshot snap{};
    snap.sampleCounter = snapSampleCounter_.load(std::memory_order_relaxed);
    snap.currentTick = snapCurrentTick_.load(std::memory_order_relaxed);
    snap.currentBar = snapCurrentBar_.load(std::memory_order_relaxed);
    snap.currentBeat = snapCurrentBeat_.load(std::memory_order_relaxed);
    snap.activeVoices = snapActiveVoices_.load(std::memory_order_relaxed);
    snap.xrunCount = xrunCount_.load(std::memory_order_relaxed);
    snap.tailQuiet = snapTailQuiet_.load(std::memory_order_relaxed);
    snap.streamSampleRate = snapSampleRate_.load(std::memory_order_relaxed);
    return snap;
}

uint8_t AudioEngineCore::resolveGuitarInstrumentLockedOrRt(bool preferNylon) const noexcept {
    const GuitarTimbreMode mode = timbreMode_.load(std::memory_order_relaxed);
    if (mode == TIMBRE_NYLON) {
        return sampleBank_.hasInstrument(INSTR_NYLON_GUITAR) ? INSTR_NYLON_GUITAR : INSTR_STEEL_GUITAR;
    }
    if (mode == TIMBRE_STEEL) {
        return sampleBank_.hasInstrument(INSTR_STEEL_GUITAR) ? INSTR_STEEL_GUITAR : INSTR_NYLON_GUITAR;
    }
    if (mode == TIMBRE_ELECTRIC_CLEAN) {
        if (sampleBank_.hasInstrument(INSTR_ELECTRIC_CLEAN)) return INSTR_ELECTRIC_CLEAN;
        return sampleBank_.hasInstrument(INSTR_STEEL_GUITAR) ? INSTR_STEEL_GUITAR : INSTR_NYLON_GUITAR;
    }
    if (mode == TIMBRE_ELECTRIC_DRIVE) {
        if (sampleBank_.hasInstrument(INSTR_ELECTRIC_DRIVE)) return INSTR_ELECTRIC_DRIVE;
        if (sampleBank_.hasInstrument(INSTR_ELECTRIC_CLEAN)) return INSTR_ELECTRIC_CLEAN;
        return sampleBank_.hasInstrument(INSTR_STEEL_GUITAR) ? INSTR_STEEL_GUITAR : INSTR_NYLON_GUITAR;
    }
    if (preferNylon && sampleBank_.hasInstrument(INSTR_NYLON_GUITAR)) {
        return INSTR_NYLON_GUITAR;
    }
    return sampleBank_.hasInstrument(INSTR_STEEL_GUITAR) ? INSTR_STEEL_GUITAR : INSTR_NYLON_GUITAR;
}

void AudioEngineCore::releasePreparedVoice(WaveguideStringVoice& voice) noexcept {
    const uint8_t index = voice.preparedSlotIndex();
    if (index != kNoPreparedVoiceSlot) {
        preparedVoicePool_.releaseFromRealtime(index);
        voice.detachPreparedState();
    }
}
WaveguideStringVoice* AudioEngineCore::allocateStringVoice(
    int32_t stringChannel,
    ArticulationId articulation,
    bool* outReuseLegato
) noexcept {
    *outReuseLegato = false;

    if (stringChannel > 0) {
        WaveguideStringVoice* activeOnChannel = nullptr;
        for (auto& v : stringVoices_) {
            if (v.isActive() && v.stringChannel() == stringChannel && !v.isChoking()) {
                activeOnChannel = &v;
                break;
            }
        }
        if (activeOnChannel) {
            if (articulation == ArticulationId::HAMMER_PULL) {
                *outReuseLegato = true;
                return activeOnChannel;
            }
            activeOnChannel->beginChoke();
        }
    }

    for (auto& v : stringVoices_) {
        if (!v.isActive()) {
            return &v;
        }
    }

    WaveguideStringVoice* oldestChoking = nullptr;
    WaveguideStringVoice* oldestAny = &stringVoices_[0];
    for (auto& v : stringVoices_) {
        if (v.isChoking() && (!oldestChoking || v.age() < oldestChoking->age())) {
            oldestChoking = &v;
        }
        if (v.age() < oldestAny->age()) {
            oldestAny = &v;
        }
    }
    return oldestChoking ? oldestChoking : oldestAny;
}

void AudioEngineCore::triggerNote(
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
    uint8_t preparedSlotIndex,
    bool requirePreparedForNoSample
) noexcept {
    PreparedVoiceState* preparedState = nullptr;
    if (preparedSlotIndex != kNoPreparedVoiceSlot) {
        preparedState = preparedVoicePool_.acquireReadyAt(preparedSlotIndex);
        if (!preparedState && !requirePreparedForNoSample) return;
        if (preparedState && preparedState->sampleRate != sampleRate_) {
            preparedVoicePool_.releaseFromRealtime(preparedSlotIndex);
            preparedState = nullptr;
            if (!requirePreparedForNoSample) return;
        }
    }

    // Scheduler fallback preparation is used only when no playable sample zone
    // exists. Preserve the established sample RR sequence for sample-backed
    // events; the deterministic event-derived seed is used only by the
    // waveguide-only path that consumes the prepared ring/transient.
    const uint32_t sampleLookupSeed = requirePreparedForNoSample
        ? (exactPitch ? 0u : rrSeedCounter_++)
        : (preparedState ? preparedState->rrSeed : (exactPitch ? 0u : rrSeedCounter_++));
    const double approxMidi = 69.0 + 12.0 * std::log2(std::max(25.0, freqHz) / 440.0);
    const uint8_t instr = isBass ? INSTR_FINGER_BASS : resolveGuitarInstrumentLockedOrRt(preferNylon);
    const uint8_t effRr = exactPitch ? 0u : static_cast<uint8_t>(sampleLookupSeed);
    SampleZoneLease zoneLease;
    if (!exactPitch) {
        zoneLease = sampleBank_.acquireZone(
            approxMidi, instr, velocity, effRr,
            static_cast<uint8_t>(articulation), 2.5
        );
        if (!zoneLease) {
            zoneLease = sampleBank_.acquireZone(
                approxMidi, instr, velocity, effRr,
                static_cast<uint8_t>(articulation), 4.5
            );
        }
    }
    const SampleZoneData* zone = zoneLease.get();

    uint32_t rrSeed = sampleLookupSeed;
    if (articulation == ArticulationId::FRET_NOISE && zone == nullptr) {
        if (preparedState && preparedSlotIndex != kNoPreparedVoiceSlot)
            preparedVoicePool_.releaseFromRealtime(preparedSlotIndex);
        return;
    }
    if (requirePreparedForNoSample) {
        if (zone == nullptr) {
            if (!preparedState) {
                schedulerPreparedMissCount_.fetch_add(1, std::memory_order_relaxed);
                schedulerLookAheadUnderrunCount_.fetch_add(1, std::memory_order_relaxed);
                return;
            }
            rrSeed = preparedState->rrSeed;
        } else {
            const double sampleDuration = zone->sampleRate > 0
                ? static_cast<double>(zone->pcmMono.size()) / zone->sampleRate : 0.0;
            const double fastPathThreshold = 0.230 +
                static_cast<double>(WaveguideStringVoice::kMaxDelayLine - 4) /
                std::max(1, sampleRate_);
            if (sampleDuration <= fastPathThreshold && !preparedState) {
                // A short sample cannot safely initialize the waveguide handoff
                // on the callback. Treat a missing look-ahead slot as a miss.
                schedulerPreparedMissCount_.fetch_add(1, std::memory_order_relaxed);
                schedulerLookAheadUnderrunCount_.fetch_add(1, std::memory_order_relaxed);
                return;
            }
            if (sampleDuration > fastPathThreshold && preparedState) {
                // Long sample attacks can initialize the ring through capture.
                preparedVoicePool_.releaseFromRealtime(preparedSlotIndex);
                preparedState = nullptr;
                preparedSlotIndex = kNoPreparedVoiceSlot;
            }
            // Short sample attacks retain the prepared payload so noteOn() never
            // constructs rings or transients on the callback.
        }
    }

    bool reuseLegato = false;
    WaveguideStringVoice* voice = allocateStringVoice(stringChannel, articulation, &reuseLegato);
    if (!voice) {
        if (preparedSlotIndex != kNoPreparedVoiceSlot && preparedState) {
            preparedVoicePool_.releaseFromRealtime(preparedSlotIndex);
        }
        return;
    }

    if (reuseLegato) {
        if (preparedSlotIndex != kNoPreparedVoiceSlot && preparedState) {
            preparedVoicePool_.releaseFromRealtime(preparedSlotIndex);
        }
        voice->legatoTo(freqHz, gain, articulation, startOffsetInBlock);
        return;
    }

    if (voice->isActive()) releasePreparedVoice(*voice);
    if (isBass) rhythmHoldSamples_ = sampleRate_ * 2;

    voice->setTriggerOrder(voiceTriggerSeq_++);
    voice->noteOn(
        freqHz,
        durationSec,
        gain,
        toneWarmth,
        pan,
        stringChannel,
        stem,
        articulation,
        isBass,
        exactPitch,
        sampleRate_,
        rrSeed,
        startOffsetInBlock,
        std::move(zoneLease),
        velocity,
        preparedState,
        preparedState ? preparedSlotIndex : kNoPreparedVoiceSlot
    );
    if (!voice->isActive()) releasePreparedVoice(*voice);
}

void AudioEngineCore::triggerStrum(
    const uint8_t* midis,
    int32_t count,
    float gain,
    bool upstroke,
    bool preferNylon,
    int32_t startOffsetInBlock,
    uint32_t packedPreparedSlots,
    bool hasPreparedBatch
) noexcept {
    if (!midis || count <= 0) return;
    compHoldSamples_ = sampleRate_ * 2;
    uint8_t sorted[6]{};
    const int32_t n = std::min<int32_t>(count, 6);
    for (int32_t i = 0; i < n; ++i) sorted[i] = midis[i];
    std::sort(sorted, sorted + n);

    int32_t playCount = n;
    uint8_t ordered[6]{};
    if (upstroke) {
        playCount = std::min<int32_t>(4, n);
        for (int32_t i = 0; i < playCount; ++i) {
            ordered[i] = sorted[n - 1 - i];
        }
    } else {
        for (int32_t i = 0; i < playCount; ++i) {
            ordered[i] = sorted[i];
        }
    }

    double delayAccSec = 0.0;
    const uint8_t baseVel = velocityFromGain(gain);
    const uint32_t strumSeed = rrSeedCounter_++;
    for (int32_t idx = 0; idx < playCount; ++idx) {
        uint32_t h = (strumSeed + static_cast<uint32_t>(idx) * 131u) * 2654435761u;
        h ^= (h >> 16);
        const double jitterTime = ((static_cast<double>(h & 0xFFFFu) / 32767.5) - 1.0) * 0.0018;
        const float jitterGain = 1.0f + ((static_cast<float>((h >> 16) & 0xFFFFu) / 32767.5f) - 1.0f) * 0.04f;

        const int32_t midi = ordered[idx];
        const double hz = midiToHz(midi);
        const int32_t strCh = upstroke ? std::clamp(idx + 1, 1, 6) : std::clamp(6 - idx, 1, 6);
        float noteGain = gain * jitterGain;
        if (upstroke) {
            noteGain *= 0.72f * (1.0f - idx * 0.05f);
        } else {
            const float curve = (idx == 0) ? 1.04f : ((idx == playCount - 1) ? 0.84f : 0.92f);
            noteGain *= curve;
        }
        const float warmth = upstroke ? 0.15f : std::clamp(0.21f - idx * 0.010f, 0.14f, 0.22f);
        const float pan = std::clamp(-0.48f + (6 - strCh) * 0.175f, -0.50f, 0.42f);
        const double noteDelaySec = std::max(0.0, delayAccSec + jitterTime);
        const int32_t offset = std::max(
            startOffsetInBlock,
            startOffsetInBlock + static_cast<int32_t>(noteDelaySec * sampleRate_)
        );

        const uint8_t preparedSlot = hasPreparedBatch
            ? static_cast<uint8_t>((packedPreparedSlots >> (idx * 5)) & 0x1Fu)
            : kNoPreparedVoiceSlot;
        triggerNote(hz, 1.95, noteGain, warmth, pan, strCh, StemId::GUITAR,
                    upstroke ? ArticulationId::UPSTROKE : ArticulationId::NONE,
                    false, false, baseVel, preferNylon, offset, preparedSlot);
        delayAccSec += upstroke ? 0.010 : std::max(0.010, 0.018 - idx * 0.0014);
    }
}

void AudioEngineCore::initSympatheticStrings(int32_t sampleRate) noexcept {
    static constexpr double kOpenHz[6] = {82.41, 110.0, 146.83, 196.0, 246.94, 329.63};
    const double sr = static_cast<double>(sampleRate > 0 ? sampleRate : kDefaultSampleRate);
    for (size_t s = 0; s < 6; ++s) {
        auto& st = sympStrings_[s];
        st.delay = std::clamp(static_cast<int32_t>(std::llround(sr / kOpenHz[s])), 16, 2044);
        st.ring.fill(0.0f);
        st.pos = 0;
        st.lp = 0.0f;
        st.decay = static_cast<float>(std::exp(-1.0 / (0.90 * kOpenHz[s])));
    }
}

void AudioEngineCore::triggerDrum(DrumPieceId piece, float gain, float pan, int32_t startOffsetInBlock) noexcept {
    if (piece == DrumPieceId::KICK) {
        rhythmHoldSamples_ = sampleRate_ * 2;
    }
    // Realistic Open Hi-Hat Choke when Closed Hi-Hat strikes
    if (piece == DrumPieceId::HIHAT) {
        for (auto& dv : drumVoices_) {
            if (dv.isActive() && dv.piece() == DrumPieceId::OPEN_HIHAT && !dv.isChoking()) {
                dv.beginChoke(sampleRate_);
            }
        }
    }

    const uint8_t vel = velocityFromGain(gain);
    SampleZoneLease drumLease = sampleBank_.acquireZone(
        static_cast<double>(piece), INSTR_PERCUSSION, vel,
        static_cast<uint8_t>(rrSeedCounter_++), 0, 0.4
    );
    const bool usingSampleBankZone = drumLease && !drumLease->pcmMono.empty();
    const std::vector<float>* pcm = usingSampleBankZone
        ? &drumLease->pcmMono : &drumBank_.getBuffer(piece);
    if (pcm->empty()) return;
    if (!usingSampleBankZone) drumLease.reset();

    DrumPlaybackVoice* target = nullptr;
    DrumPlaybackVoice* oldest = &drumVoices_[0];
    for (auto& dv : drumVoices_) {
        if (!dv.isActive()) {
            target = &dv;
            break;
        }
        if (dv.age() < oldest->age()) {
            oldest = &dv;
        }
    }
    if (!target) target = oldest;
    target->setTriggerOrder(voiceTriggerSeq_++);
    target->trigger(*pcm, piece, gain, pan, startOffsetInBlock, std::move(drumLease));
}

void AudioEngineCore::handleCommand(const EngineCommand& cmd) noexcept {
    switch (static_cast<CmdType>(cmd.cmdType)) {
        case CmdType::PLUCK_NOTE: {
            const bool isBass = (cmd.flags & CMD_FLAG_IS_BASS) != 0;
            const bool exactPitch = (cmd.flags & CMD_FLAG_EXACT_PITCH) != 0;
            const bool preferNylon = (cmd.flags & CMD_FLAG_PREFER_NYLON) != 0;
            const double hz = cmd.f0 > 1.0f ? static_cast<double>(cmd.f0) : midiToHz(cmd.notes[0]);
            const double dur = cmd.f1 > 0.05f ? static_cast<double>(cmd.f1) : 1.55;
            const float gain = cmd.f2 > 0.0f ? cmd.f2 : 0.38f;
            const float warmth = cmd.i0 > 0 ? (static_cast<float>(cmd.i0) / 65536.0f) : 0.24f;
            const int32_t approxMidi = hzToApproxMidi(hz);
            const int32_t ch = cmd.channel > 0 ? static_cast<int32_t>(cmd.channel)
                                               : (isBass ? 7 : inferGuitarStringChannel(approxMidi));
            const float pan = isBass ? 0.0f : std::clamp(-0.18f + (6 - ch) * 0.06f, -0.25f, 0.25f);
            triggerNote(
                hz, dur, gain, warmth, pan, ch,
                (ch >= 8) ? StemId::LEAD : (isBass ? StemId::BASS : StemId::GUITAR),
                static_cast<ArticulationId>(cmd.articulation),
                isBass, exactPitch, velocityFromGain(gain), preferNylon, 0, cmd.reserved
            );
            break;
        }
        case CmdType::STRUM_CHORD: {
            const bool upstroke = (cmd.flags & CMD_FLAG_UPSTROKE) != 0;
            const bool preferNylon = (cmd.flags & CMD_FLAG_PREFER_NYLON) != 0;
            const float gain = cmd.f2 > 0.0f ? cmd.f2 : 0.28f;
            const bool hasPreparedBatch = (static_cast<uint8_t>(cmd.transpose) & 0x40u) != 0;
            triggerStrum(cmd.notes, static_cast<int32_t>(cmd.noteCount), gain, upstroke, preferNylon, 0,
                         hasPreparedBatch ? static_cast<uint32_t>(cmd.i0) : 0u, hasPreparedBatch);
            break;
        }
        case CmdType::PLAY_DRUM: {
            const auto piece = static_cast<DrumPieceId>(std::clamp<int32_t>(cmd.drumPiece, 0, kMaxDrumPieceId));
            const float pan = (piece == DrumPieceId::HIHAT || piece == DrumPieceId::OPEN_HIHAT || piece == DrumPieceId::RIDE)
                                  ? 0.22f
                                  : ((piece == DrumPieceId::CRASH) ? -0.18f
                                  : ((piece == DrumPieceId::SNARE) ? -0.05f : 0.0f));
            const float gain = cmd.f2 > 0.0f ? cmd.f2 : 1.0f;
            triggerDrum(piece, gain, pan, 0);
            break;
        }
        case CmdType::PLAY_CHIME: {
            triggerDrum(DrumPieceId::CHIME, 1.0f, 0.0f, 0);
            break;
        }
        case CmdType::ALL_NOTES_OFF: {
            for (auto& v : stringVoices_) {
                if (v.isActive()) v.beginChoke();
            }
            break;
        }
        case CmdType::START_METRONOME: {
            const int32_t bpm = static_cast<int32_t>(cmd.f0);
            const int32_t bpb = cmd.i0 > 0 ? cmd.i0 : 4;
            clock_.startMetronome(bpm, bpb);
            break;
        }
        case CmdType::UPDATE_METRONOME: {
            const int32_t bpm = static_cast<int32_t>(cmd.f0);
            const int32_t bpb = cmd.i0 > 0 ? cmd.i0 : 4;
            clock_.updateMetronome(bpm, bpb);
            break;
        }
        case CmdType::STOP_METRONOME: {
            clock_.stopMetronome();
            break;
        }
        case CmdType::ACTIVATE_PLAN: {
            const int32_t slotIdx = static_cast<int32_t>(cmd.channel) % kPlanSlotCount;
            activePlanSlot_.store(slotIdx, std::memory_order_release);
            int32_t expectedPending = slotIdx;
            pendingPlanSlot_.compare_exchange_strong(expectedPending, -1, std::memory_order_acq_rel);
            activePlanGeneration_.store(planSlots_[slotIdx].generation, std::memory_order_release);
            schedulerReadyGeneration_.store(0, std::memory_order_release);
            schedulerScheduleRevision_.fetch_add(1, std::memory_order_acq_rel);
            scheduler_.activatePlan(&planSlots_[slotIdx], planSlots_[slotIdx].generation);
            break;
        }
        case CmdType::UPDATE_PLAYBACK_PARAMS: {
            const int32_t startBar = static_cast<int32_t>(cmd.f1);
            const int32_t endBar = cmd.i0;
            scheduler_.updateParams(startBar, endBar, static_cast<double>(cmd.f0),
                                    static_cast<int32_t>(cmd.transpose), cmd.muteMask);
            schedulerReadyGeneration_.store(0, std::memory_order_release);
            schedulerScheduleRevision_.fetch_add(1, std::memory_order_acq_rel);
            break;
        }
        case CmdType::STOP_PLAYBACK: {
            scheduler_.stop();
            schedulerPlanArmed_.store(false, std::memory_order_release);
            activePlanSlot_.store(-1, std::memory_order_release);
            pendingPlanSlot_.store(-1, std::memory_order_release);
            activePlanGeneration_.store(0, std::memory_order_release);
            schedulerReadyGeneration_.store(0, std::memory_order_release);
            schedulerScheduleRevision_.fetch_add(1, std::memory_order_acq_rel);
            for (auto& v : stringVoices_) {
                if (v.isActive()) v.beginChoke();
            }
            break;
        }
        case CmdType::SET_SPEAKER_OPT: {
            mixingBus_.setSpeakerOptimization((cmd.flags & CMD_FLAG_ENABLED) != 0);
            break;
        }
        case CmdType::SET_REAL_SAMPLES_ACTIVE: {
            mixingBus_.setRealGuitarSamplesActive((cmd.flags & CMD_FLAG_ENABLED) != 0);
            break;
        }
        case CmdType::SET_GUITAR_TIMBRE: {
            const uint8_t m = std::min<uint8_t>(cmd.channel, static_cast<uint8_t>(TIMBRE_ELECTRIC_DRIVE));
            timbreMode_.store(static_cast<GuitarTimbreMode>(m), std::memory_order_relaxed);
            schedulerReadyGeneration_.store(0, std::memory_order_release);
            schedulerScheduleRevision_.fetch_add(1, std::memory_order_acq_rel);
            if (timbreMode_ == TIMBRE_ELECTRIC_CLEAN) {
                mixingBus_.setGuitarCabMode(static_cast<uint8_t>(GuitarCabMode::ELECTRIC_CLEAN_2X12));
            } else if (timbreMode_ == TIMBRE_ELECTRIC_DRIVE) {
                mixingBus_.setGuitarCabMode(static_cast<uint8_t>(GuitarCabMode::ELECTRIC_DRIVE_4X12));
            } else {
                mixingBus_.setGuitarCabMode(static_cast<uint8_t>(GuitarCabMode::ACOUSTIC_BODY));
            }
            break;
        }
        default:
            break;
    }
}

void AudioEngineCore::processPendingCommands() noexcept {
    EngineCommand cmd{};
    while (cmdQueue_.pop(cmd)) {
        handleCommand(cmd);
    }
}

void AudioEngineCore::renderSubBlock(float* outInterleavedLR, int32_t numFrames) noexcept {
    processPendingCommands();
    publishSchedulerLookAheadSnapshot(numFrames);
    drainPreparedSchedulerEvents();
    const float trimDb = masterTrimDb_.load(std::memory_order_relaxed);
    mixingBus_.setMasterTrimDb(trimDb, !masterTrimAppliedOnce_);
    masterTrimAppliedOnce_ = true;

    // 1. Advance sample-accurate song scheduler
    if (scheduler_.isRunning() && schedulerWorkerReady()) {
        const int32_t triggeredCount = scheduler_.advanceBlock(
            numFrames, sampleRate_, triggeredScratch_.data(), EventScheduler::kMaxTriggeredPerBlock
        );
        const int32_t tr = scheduler_.transpose();
        const double bpm = static_cast<double>(std::clamp<uint16_t>(scheduler_.activeBpm(), 40, 240));
        const double ppq = static_cast<double>(scheduler_.activePpq());
        const double secPerTick = 60.0 / (bpm * std::max(0.4, scheduler_.speed()) * ppq);

        for (int32_t t = 0; t < triggeredCount; ++t) {
            const EventRecord& ev = triggeredScratch_[t].event;
            const int32_t off = triggeredScratch_[t].sampleOffsetInBlock;
            const float velGain = std::clamp(static_cast<float>(ev.velocity) / 127.0f, 0.05f, 1.0f);
            const float pan = static_cast<float>(ev.panQ7) / 127.0f;
            const auto stem = static_cast<StemId>(ev.stem);
            const auto art = static_cast<ArticulationId>(ev.articulation);
            const bool preferNylon = (ev.flags & EVENT_FLAG_PREFER_NYLON) != 0;
            const double rawDur = (ev.durationTicks > 0) ? (static_cast<double>(ev.durationTicks) * secPerTick * 1.06) : 1.45;

            switch (stem) {
                case StemId::LEAD: {
                    const int32_t m = std::clamp(static_cast<int32_t>(ev.midiNote) + tr, 28, 96);
                    const int32_t ch = ev.stringChannel > 0 ? ev.stringChannel : 8;
                    const double dur = std::clamp(rawDur, 0.28, 6.0);
                    triggerNote(midiToHz(m), dur, 0.425f * velGain, 0.16f, pan, ch,
                                StemId::LEAD, art, false, false, ev.velocity, preferNylon, off,
                                takePreparedSchedulerEvent(triggeredScratch_[t]), true);
                    break;
                }
                case StemId::GUITAR: {
                    const bool isPolyCompBlock = scheduler_.activePlanIsComping() || (compHoldSamples_ > 0);
                    int32_t activeGtrVoices = 0;
                    for (const auto& sv : stringVoices_) {
                        if (sv.isActive() && !sv.isChoking() && sv.stem() == StemId::GUITAR) {
                            ++activeGtrVoices;
                        }
                    }
                    const float polyScale = (isPolyCompBlock && activeGtrVoices >= 3)
                        ? std::clamp(1.0f / (1.0f + 0.075f * static_cast<float>(activeGtrVoices - 2)), 0.76f, 1.0f)
                        : 1.0f;
                    const float polyWarmthAdd = (isPolyCompBlock && activeGtrVoices >= 3) ? 0.045f : 0.0f;

                    if (art == ArticulationId::CHUCK) {
                        triggerDrum(DrumPieceId::CHUCK, 0.54f * velGain, -0.10f, off);
                    } else if (art == ArticulationId::FRET_NOISE) {
                        const int32_t m = std::clamp(static_cast<int32_t>(ev.midiNote) + tr, 36, 84);
                        const double dur = std::clamp(rawDur, 0.065, 0.32);
                        triggerNote(midiToHz(m), dur, 0.135f * velGain, 0.20f, pan, 0,
                                    StemId::GUITAR, art, false, false, ev.velocity, preferNylon, off,
                                    takePreparedSchedulerEvent(triggeredScratch_[t]), true);
                    } else if (art == ArticulationId::PALM_MUTE) {
                        const int32_t m = std::clamp(static_cast<int32_t>(ev.midiNote) + tr, 28, 88);
                        const int32_t ch = ev.stringChannel > 0 ? ev.stringChannel : inferGuitarStringChannel(m);
                        const double dur = std::clamp(rawDur, 0.060, 0.45);
                        triggerNote(midiToHz(m), dur, 0.215f * velGain * polyScale, 0.40f + polyWarmthAdd, pan, ch,
                                    StemId::GUITAR, art, false, false, ev.velocity, preferNylon, off,
                                    takePreparedSchedulerEvent(triggeredScratch_[t]), true);
                    } else {
                        const int32_t m = std::clamp(static_cast<int32_t>(ev.midiNote) + tr, 28, 88);
                        const int32_t ch = ev.stringChannel > 0 ? ev.stringChannel : inferGuitarStringChannel(m);
                        const float baseWarmth = (art == ArticulationId::UPSTROKE) ? 0.19f : 0.24f;
                        const double minDur = isPolyCompBlock ? 0.085 : 0.22;
                        const double dur = std::clamp(rawDur, minDur, 6.0);
                        triggerNote(midiToHz(m), dur, 0.220f * velGain * polyScale, baseWarmth + polyWarmthAdd, pan, ch,
                                    StemId::GUITAR, art, false, false, ev.velocity, preferNylon, off,
                                    takePreparedSchedulerEvent(triggeredScratch_[t]), true);
                    }
                    break;
                }
                case StemId::BASS: {
                    const int32_t m = std::clamp(static_cast<int32_t>(ev.midiNote) + tr, 24, 68);
                    const double dur = std::clamp(rawDur, 0.22, 6.0);
                    triggerNote(midiToHz(m), dur, 0.38f * velGain, 0.34f, 0.0f, 7,
                                StemId::BASS, art, true, false, ev.velocity, false, off,
                                takePreparedSchedulerEvent(triggeredScratch_[t]), true);
                    break;
                }
                case StemId::DRUMS: {
                    const auto piece = static_cast<DrumPieceId>(std::clamp<int32_t>(ev.drumType, 0, kMaxDrumPieceId));
                    float drumTrim = 0.62f;
                    switch (piece) {
                        case DrumPieceId::KICK: drumTrim = 0.78f; break;
                        case DrumPieceId::SNARE: drumTrim = 0.72f; break;
                        case DrumPieceId::RIM: drumTrim = 0.56f; break;
                        case DrumPieceId::HIHAT: drumTrim = 0.52f; break;
                        case DrumPieceId::OPEN_HIHAT: drumTrim = 0.50f; break;
                        case DrumPieceId::CRASH: drumTrim = 0.58f; break;
                        case DrumPieceId::RIDE: drumTrim = 0.52f; break;
                        default: break;
                    }
                    triggerDrum(piece, velGain * drumTrim, pan, off);
                    break;
                }
            }
        }
    }

    // 2. Advance sample-accurate metronome clock
    for (int32_t i = 0; i < numFrames; ++i) {
        const int32_t beat = clock_.advanceSample();
        if (beat > 0) {
            triggerDrum(beat == 1 ? DrumPieceId::ACCENT : DrumPieceId::CLICK, 1.0f, 0.0f, i);
        }
    }

    // 3. Clear isolated stem accumulators + reverb send bus
    std::fill_n(leadBusL_.data(), numFrames, 0.0f);
    std::fill_n(leadBusR_.data(), numFrames, 0.0f);
    std::fill_n(gtrBusL_.data(), numFrames, 0.0f);
    std::fill_n(gtrBusR_.data(), numFrames, 0.0f);
    std::fill_n(gtrExcL_.data(), numFrames, 0.0f);
    std::fill_n(gtrExcR_.data(), numFrames, 0.0f);
    std::fill_n(bassBusL_.data(), numFrames, 0.0f);
    std::fill_n(bassBusR_.data(), numFrames, 0.0f);
    std::fill_n(exactBusL_.data(), numFrames, 0.0f);
    std::fill_n(exactBusR_.data(), numFrames, 0.0f);
    std::fill_n(drumRevL_.data(), numFrames, 0.0f);
    std::fill_n(drumRevR_.data(), numFrames, 0.0f);
    std::fill_n(revSendL_.data(), numFrames, 0.0f);
    std::fill_n(revSendR_.data(), numFrames, 0.0f);
    std::fill_n(masterBusL_.data(), numFrames, 0.0f);
    std::fill_n(masterBusR_.data(), numFrames, 0.0f);

    int32_t activeCount = 0;
    bool hasLeadSignal = false;
    bool hasAcousticGuitarSignal = false;
    bool hasBassSignal = false;
    bool hasExactPitchSignal = false;

    for (auto& v : stringVoices_) {
        if (!v.isActive()) continue;
        ++activeCount;
        if (v.stem() == StemId::BASS) {
            v.renderBlock(bassBusL_.data(), bassBusR_.data(), numFrames);
            hasBassSignal = true;
        } else if (v.isExactPitch()) {
            v.renderBlock(exactBusL_.data(), exactBusR_.data(), numFrames);
            hasExactPitchSignal = true;
        } else if (v.stem() == StemId::LEAD) {
            v.renderBlock(leadBusL_.data(), leadBusR_.data(), numFrames);
            hasLeadSignal = true;
        } else {
            v.renderBlock(gtrBusL_.data(), gtrBusR_.data(), numFrames);
            hasAcousticGuitarSignal = true;
        }
        if (!v.isActive()) releasePreparedVoice(v);
    }

    if (hasLeadSignal) {
        mixingBus_.processLeadBus(leadBusL_.data(), leadBusR_.data(), numFrames);
        for (int32_t i = 0; i < numFrames; ++i) {
            masterBusL_[i] += leadBusL_[i];
            masterBusR_[i] += leadBusR_[i];
            revSendL_[i] += leadBusL_[i] * 0.28f;
            revSendR_[i] += leadBusR_[i] * 0.28f;
        }
    }
    const bool hasRhythm = hasBassSignal || (rhythmHoldSamples_ > 0) || scheduler_.activePlanHasRhythmSection();
    rhythmHoldSamples_ = std::max(0, rhythmHoldSamples_ - numFrames);

    const bool isPolyComp = scheduler_.activePlanIsComping() || (compHoldSamples_ > 0);
    compHoldSamples_ = std::max(0, compHoldSamples_ - numFrames);

    if (hasAcousticGuitarSignal) {
        if (timbreMode_ != TIMBRE_ELECTRIC_CLEAN && timbreMode_ != TIMBRE_ELECTRIC_DRIVE) {
            static constexpr float kSympPanL[6] = {0.82f, 0.78f, 0.74f, 0.68f, 0.63f, 0.58f};
            static constexpr float kSympPanR[6] = {0.58f, 0.63f, 0.68f, 0.74f, 0.78f, 0.82f};
            for (int32_t i = 0; i < numFrames; ++i) {
                const float exc = (gtrBusL_[i] + gtrBusR_[i]) * 0.5f * 0.0022f;
                float sympL = 0.0f;
                float sympR = 0.0f;
                for (size_t s = 0; s < 6; ++s) {
                    auto& st = sympStrings_[s];
                    const float d = st.ring[st.pos];
                    st.lp += 0.30f * (d - st.lp);
                    st.ring[st.pos] = st.lp * st.decay + exc;
                    st.pos = (st.pos + 1 >= st.delay) ? 0 : (st.pos + 1);
                    sympL += d * kSympPanL[s];
                    sympR += d * kSympPanR[s];
                }
                gtrBusL_[i] += 0.11f * sympL;
                gtrBusR_[i] += 0.11f * sympR;
            }
        }
        mixingBus_.processGuitarBus(gtrBusL_.data(), gtrBusR_.data(), numFrames, true, hasRhythm, isPolyComp);
        for (int32_t i = 0; i < numFrames; ++i) {
            float duckGain = 1.0f;
            if (hasLeadSignal) {
                const float leadMag = std::max(std::abs(leadBusL_[i]), std::abs(leadBusR_[i]));
                const float dc = (leadMag > leadDuckEnv_) ? leadDuckAtk_ : leadDuckRel_;
                leadDuckEnv_ += dc * (leadMag - leadDuckEnv_);
                duckGain = 1.0f - std::clamp((leadDuckEnv_ - 0.03f) * 1.4f, 0.0f, 0.16f);
            } else {
                leadDuckEnv_ *= (1.0f - leadDuckRel_);
            }
            const float gL = gtrBusL_[i] * duckGain;
            const float gR = gtrBusR_[i] * duckGain;
            gtrExcL_[i] = gL;
            gtrExcR_[i] = gR;
            masterBusL_[i] += gL;
            masterBusR_[i] += gR;
            revSendL_[i] += gL * 0.22f;
            revSendR_[i] += gR * 0.22f;
        }
    } else if (!hasLeadSignal) {
        for (int32_t i = 0; i < numFrames; ++i) {
            leadDuckEnv_ *= (1.0f - leadDuckRel_);
        }
    }
    if (hasBassSignal) {
        mixingBus_.processBassBus(bassBusL_.data(), bassBusR_.data(), numFrames);
        for (int32_t i = 0; i < numFrames; ++i) {
            // Bass stays 100% dry & centered on master bus (0 reverb leak)
            masterBusL_[i] += bassBusL_[i];
            masterBusR_[i] += bassBusR_[i];
        }
    }
    if (hasExactPitchSignal) {
        for (int32_t i = 0; i < numFrames; ++i) {
            masterBusL_[i] += exactBusL_[i] * 0.88f;
            masterBusR_[i] += exactBusR_[i] * 0.88f;
        }
    }

    bool hasDrumRevSignal = false;
    for (auto& dv : drumVoices_) {
        if (!dv.isActive()) continue;
        ++activeCount;
        const DrumPieceId p = dv.piece();
        const bool keepDry = (p == DrumPieceId::KICK || p == DrumPieceId::ACCENT ||
                              p == DrumPieceId::CLICK || p == DrumPieceId::CHIME);
        if (keepDry) {
            dv.renderBlock(masterBusL_.data(), masterBusR_.data(), numFrames);
        } else {
            dv.renderBlock(drumRevL_.data(), drumRevR_.data(), numFrames);
            hasDrumRevSignal = true;
        }
    }
    if (hasDrumRevSignal) {
        for (int32_t i = 0; i < numFrames; ++i) {
            masterBusL_[i] += drumRevL_[i];
            masterBusR_[i] += drumRevR_[i];
            revSendL_[i] += drumRevL_[i] * 0.22f;
            revSendR_[i] += drumRevR_[i] * 0.22f;
        }
    }

    // 4. Master bus (Isolated reverb send + Guitar-only Speaker exciter + FDN reverb + glue compressor + C1 limiter)
    mixingBus_.processMasterBus(
        masterBusL_.data(),
        masterBusR_.data(),
        revSendL_.data(),
        revSendR_.data(),
        numFrames,
        hasAcousticGuitarSignal ? gtrExcL_.data() : nullptr,
        hasAcousticGuitarSignal ? gtrExcR_.data() : nullptr
    );

    for (int32_t i = 0; i < numFrames; ++i) {
        outInterleavedLR[i * 2] = masterBusL_[i];
        outInterleavedLR[i * 2 + 1] = masterBusR_[i];
    }

    // 5. Lock-free telemetry snapshot update
    snapSampleCounter_.store(clock_.sampleCounter(), std::memory_order_relaxed);
    snapCurrentTick_.store(scheduler_.currentTick(), std::memory_order_relaxed);
    snapCurrentBar_.store(scheduler_.currentBar(), std::memory_order_relaxed);
    snapCurrentBeat_.store(
        clock_.isMetronomeRunning() ? clock_.currentBeat() : scheduler_.currentBeat(),
        std::memory_order_relaxed
    );
    snapActiveVoices_.store(activeCount, std::memory_order_relaxed);
    snapTailQuiet_.store(
        (activeCount == 0 && !clock_.isMetronomeRunning() && !scheduler_.isRunning() && mixingBus_.isTailQuiet()) ? 1 : 0,
        std::memory_order_relaxed
    );
}

void AudioEngineCore::renderInterleavedStereo(float* outInterleavedLR, int32_t numFrames) noexcept {
    RealtimeCallbackScope guard;
    if (!outInterleavedLR || numFrames <= 0) return;

    int32_t offset = 0;
    while (offset < numFrames) {
        const int32_t chunk = std::min<int32_t>(kSubBlockFrames, numFrames - offset);
        renderSubBlock(outInterleavedLR + offset * 2, chunk);
        offset += chunk;
    }
    rtEpoch_.fetch_add(1, std::memory_order_release);
}


void AudioEngineCore::renderOfflineInterleavedStereo(float* outInterleavedLR, int32_t numFrames) noexcept {
    // This entry point is for deterministic offline renderers only. It is
    // deliberately separate from the real-time callback and may wait here.
    if (!outInterleavedLR || numFrames <= 0) return;
    processPendingCommands();
    if (scheduler_.isRunning() || activePlanSlot_.load(std::memory_order_acquire) >= 0) {
        wakeSchedulerWorker(/*armPlan=*/true);
    }
    int32_t offset = 0;
    while (offset < numFrames) {
        const int32_t chunk = std::min<int32_t>(kSubBlockFrames, numFrames - offset);
        if (scheduler_.isRunning()) {
            uint64_t target = schedulerPublishedSequence_.load(std::memory_order_acquire);
            bool published = false;
            for (int32_t retry = 0; retry < 5000 && !published; ++retry) {
                const uint64_t before = schedulerPublishedSequence_.load(std::memory_order_acquire);
                published = publishSchedulerLookAheadSnapshot(chunk);
                target = schedulerPublishedSequence_.load(std::memory_order_acquire);
                if (!published || target == before) std::this_thread::sleep_for(std::chrono::milliseconds(1));
            }
            for (int32_t waitMs = 0; waitMs < 5000; ++waitMs) {
                if (published && schedulerCompletedSequence_.load(std::memory_order_acquire) >= target &&
                    schedulerWorkerReady()) break;
                std::this_thread::sleep_for(std::chrono::milliseconds(1));
            }
        }
        renderInterleavedStereo(outInterleavedLR + static_cast<size_t>(offset) * 2, chunk);
        offset += chunk;
    }
}

void AudioEngineCore::renderGuitarBusImpulseResponse(float* outInterleavedLR, int32_t numFrames, float amplitude) noexcept {
    RealtimeCallbackScope guard;
    if (!outInterleavedLR || numFrames <= 0) return;

    processPendingCommands();

    int32_t offset = 0;
    while (offset < numFrames) {
        const int32_t chunk = std::min<int32_t>(kSubBlockFrames, numFrames - offset);
        std::fill_n(gtrBusL_.data(), chunk, 0.0f);
        std::fill_n(gtrBusR_.data(), chunk, 0.0f);
        std::fill_n(masterBusL_.data(), chunk, 0.0f);
        std::fill_n(masterBusR_.data(), chunk, 0.0f);
        std::fill_n(revSendL_.data(), chunk, 0.0f);
        std::fill_n(revSendR_.data(), chunk, 0.0f);

        if (offset == 0) {
            gtrBusL_[0] = amplitude;
            gtrBusR_[0] = amplitude;
        }

        mixingBus_.processGuitarBus(gtrBusL_.data(), gtrBusR_.data(), chunk, true);
        for (int32_t i = 0; i < chunk; ++i) {
            masterBusL_[i] = gtrBusL_[i];
            masterBusR_[i] = gtrBusR_[i];
            revSendL_[i] = gtrBusL_[i] * 0.22f;
            revSendR_[i] = gtrBusR_[i] * 0.22f;
        }
        mixingBus_.processMasterBus(masterBusL_.data(), masterBusR_.data(),
                                    revSendL_.data(), revSendR_.data(), chunk,
                                    gtrBusL_.data(), gtrBusR_.data());
        for (int32_t i = 0; i < chunk; ++i) {
            outInterleavedLR[(offset + i) * 2] = masterBusL_[i];
            outInterleavedLR[(offset + i) * 2 + 1] = masterBusR_[i];
        }
        offset += chunk;
    }
}


bool AudioEngineCore::publishSchedulerLookAheadSnapshot(int32_t blockFrames) noexcept {
    if (!scheduler_.isRunning()) return false;
    const int32_t slotIndex = activePlanSlot_.load(std::memory_order_acquire);
    if (slotIndex < 0 || slotIndex >= kPlanSlotCount) return false;

    PlanSlot& slot = planSlots_[slotIndex];
    slot.workerReaders.fetch_add(1, std::memory_order_acq_rel);
    LookAheadSnapshot snapshot{};
    snapshot.scheduler = scheduler_;
    snapshot.generation = scheduler_.generation();
    snapshot.scheduleRevision = schedulerScheduleRevision_.load(std::memory_order_acquire);
    snapshot.sequence = schedulerPublishedSequence_.load(std::memory_order_relaxed) + 1;
    snapshot.sampleRate = sampleRate_;
    snapshot.blockFrames = std::max<int32_t>(1, blockFrames);
    snapshot.planSlotIndex = slotIndex;
    if (!lookAheadSnapshots_.push(snapshot)) {
        slot.workerReaders.fetch_sub(1, std::memory_order_release);
        schedulerLookAheadUnderrunCount_.fetch_add(1, std::memory_order_relaxed);
        return false;
    }
    schedulerPublishedSequence_.store(snapshot.sequence, std::memory_order_release);
    return true;
}

void AudioEngineCore::discardPreparedSchedulerEvent(const PreparedSchedulerEvent& event) noexcept {
    if (event.slotIndex != kNoPreparedVoiceSlot) {
        preparedVoicePool_.discardReadyFromRealtime(event.slotIndex);
    }
}

void AudioEngineCore::drainPreparedSchedulerEvents() noexcept {
    PreparedSchedulerEvent event{};
    const uint32_t activeGeneration = activePlanGeneration_.load(std::memory_order_acquire);
    const uint32_t activeLoopEpoch = scheduler_.loopEpoch();
    while (preparedSchedulerEvents_.pop(event)) {
        if (event.generation != activeGeneration ||
            event.scheduleRevision != schedulerScheduleRevision_.load(std::memory_order_acquire) ||
            event.loopEpoch < activeLoopEpoch ||
            preparedSchedulerCacheCount_ >= static_cast<int32_t>(preparedSchedulerCache_.size())) {
            discardPreparedSchedulerEvent(event);
            continue;
        }
        preparedSchedulerCache_[preparedSchedulerCacheCount_++] = event;
    }

    for (int32_t i = 0; i < preparedSchedulerCacheCount_;) {
        const auto& cached = preparedSchedulerCache_[i];
        if (cached.generation != activeGeneration ||
            cached.scheduleRevision != schedulerScheduleRevision_.load(std::memory_order_acquire) ||
            cached.loopEpoch < activeLoopEpoch) {
            discardPreparedSchedulerEvent(cached);
            preparedSchedulerCache_[i] = preparedSchedulerCache_[--preparedSchedulerCacheCount_];
        } else {
            ++i;
        }
    }
}

uint8_t AudioEngineCore::takePreparedSchedulerEvent(const TriggeredEventItem& event) noexcept {
    for (int32_t i = 0; i < preparedSchedulerCacheCount_;) {
        const PreparedSchedulerEvent cached = preparedSchedulerCache_[i];
        if (cached.generation != event.generation ||
            cached.scheduleRevision != schedulerScheduleRevision_.load(std::memory_order_acquire) ||
            cached.loopEpoch < event.loopEpoch ||
            (cached.loopEpoch == event.loopEpoch && cached.occurrenceId < event.occurrenceId)) {
            discardPreparedSchedulerEvent(cached);
            preparedSchedulerCache_[i] = preparedSchedulerCache_[--preparedSchedulerCacheCount_];
            continue;
        }
        if (cached.occurrenceId == event.occurrenceId && cached.eventIndex == event.eventIndex) {
            preparedSchedulerCache_[i] = preparedSchedulerCache_[--preparedSchedulerCacheCount_];
            return cached.slotIndex;
        }
        ++i;
    }
    return kNoPreparedVoiceSlot;
}

void AudioEngineCore::schedulerLookAheadWorker() noexcept {
    constexpr int32_t kLookAheadBlocks = 16;
    constexpr int32_t kWorkerPollMs = 1;
    uint32_t lastGeneration = 0;
    uint32_t lastScheduleRevision = 0;
    uint64_t lastProducedOccurrence = 0;
    bool hasLastProducedOccurrence = false;
    std::array<TriggeredEventItem, EventScheduler::kMaxTriggeredPerBlock> scratch{};

    while (!stopSchedulerWorker_.load(std::memory_order_acquire)) {
        if (schedulerWorkerPausedForTest_.load(std::memory_order_acquire)) {
            std::this_thread::sleep_for(std::chrono::milliseconds(kWorkerPollMs));
            continue;
        }

        LookAheadSnapshot snapshot{};
        if (!lookAheadSnapshots_.pop(snapshot)) {
            if (!schedulerPlanArmed_.load(std::memory_order_acquire) &&
                activePlanSlot_.load(std::memory_order_acquire) < 0 &&
                pendingPlanSlot_.load(std::memory_order_acquire) < 0) {
                std::unique_lock<std::mutex> lk(schedulerWakeMutex_);
                schedulerWakeCv_.wait(lk, [this]() noexcept {
                    return stopSchedulerWorker_.load(std::memory_order_acquire) ||
                           schedulerPlanArmed_.load(std::memory_order_acquire) ||
                           activePlanSlot_.load(std::memory_order_acquire) >= 0 ||
                           pendingPlanSlot_.load(std::memory_order_acquire) >= 0;
                });
            } else {
                std::this_thread::sleep_for(std::chrono::milliseconds(kWorkerPollMs));
            }
            continue;
        }

        // Prefer the freshest cursor snapshot. Older snapshots are no longer
        // useful for look-ahead and are released without touching their plans.
        LookAheadSnapshot newer{};
        while (lookAheadSnapshots_.pop(newer)) {
            if (snapshot.planSlotIndex >= 0 && snapshot.planSlotIndex < kPlanSlotCount) {
                planSlots_[snapshot.planSlotIndex].workerReaders.fetch_sub(1, std::memory_order_release);
            }
            snapshot = newer;
        }

        if (snapshot.planSlotIndex < 0 || snapshot.planSlotIndex >= kPlanSlotCount) {
            schedulerCompletedSequence_.store(snapshot.sequence, std::memory_order_release);
            continue;
        }
        PlanSlot& plan = planSlots_[snapshot.planSlotIndex];
        if (snapshot.generation != activePlanGeneration_.load(std::memory_order_acquire) ||
            snapshot.scheduleRevision != schedulerScheduleRevision_.load(std::memory_order_acquire)) {
            plan.workerReaders.fetch_sub(1, std::memory_order_release);
            schedulerCompletedSequence_.store(snapshot.sequence, std::memory_order_release);
            continue;
        }
        if (snapshot.generation != lastGeneration || snapshot.scheduleRevision != lastScheduleRevision) {
            lastGeneration = snapshot.generation;
            lastScheduleRevision = snapshot.scheduleRevision;
            lastProducedOccurrence = 0;
            hasLastProducedOccurrence = false;
        }

        EventScheduler future = snapshot.scheduler;
        bool stopLookAhead = false;
        for (int32_t block = 0; block < kLookAheadBlocks && !stopLookAhead; ++block) {
            const int32_t count = future.advanceBlock(
                snapshot.blockFrames, snapshot.sampleRate, scratch.data(),
                EventScheduler::kMaxTriggeredPerBlock
            );
            for (int32_t i = 0; i < count; ++i) {
                const TriggeredEventItem& item = scratch[i];
                if (snapshot.scheduleRevision != schedulerScheduleRevision_.load(std::memory_order_acquire)) {
                    stopLookAhead = true;
                    break;
                }
                if (item.generation != snapshot.generation ||
                    (hasLastProducedOccurrence && item.occurrenceId <= lastProducedOccurrence)) continue;

                const EventRecord& ev = item.event;
                const StemId stem = static_cast<StemId>(ev.stem);
                const ArticulationId articulation = static_cast<ArticulationId>(ev.articulation);
                if (stem == StemId::DRUMS ||
                    (stem == StemId::GUITAR && articulation == ArticulationId::CHUCK)) {
                    lastProducedOccurrence = item.occurrenceId;
                    hasLastProducedOccurrence = true;
                    continue;
                }

                int32_t midi = static_cast<int32_t>(ev.midiNote) + future.transpose();
                bool isBass = false;
                int32_t channel = 0;
                switch (stem) {
                    case StemId::LEAD:
                        midi = std::clamp(midi, 28, 96);
                        channel = ev.stringChannel > 0 ? ev.stringChannel : 8;
                        break;
                    case StemId::GUITAR:
                        midi = std::clamp(midi, 28, 88);
                        channel = ev.stringChannel > 0 ? ev.stringChannel : inferGuitarStringChannel(midi);
                        break;
                    case StemId::BASS:
                        midi = std::clamp(midi, 24, 68);
                        channel = 7;
                        isBass = true;
                        break;
                    default:
                        lastProducedOccurrence = item.occurrenceId;
                        hasLastProducedOccurrence = true;
                        continue;
                }

                const uint32_t seedMix = snapshot.generation * 0x9E3779B9u ^
                    item.loopEpoch * 0x85EBCA6Bu ^ item.eventIndex * 0xC2B2AE35u;
                const uint32_t rrSeed = (seedMix ^ (seedMix >> 16)) & 3u;
                float prepareWarmth = 0.24f;
                if (stem == StemId::LEAD) prepareWarmth = 0.16f;
                else if (isBass) prepareWarmth = 0.34f;
                else if (articulation == ArticulationId::PALM_MUTE) prepareWarmth = 0.40f;
                else if (articulation == ArticulationId::UPSTROKE) prepareWarmth = 0.19f;

                bool hasMatchingSample = false;
                bool sampleNeedsPreparedHandoff = false;
                {
                    std::lock_guard<std::mutex> nonRtLock(nonRtMutex_);
                    const bool preferNylon = (ev.flags & EVENT_FLAG_PREFER_NYLON) != 0;
                    const uint8_t instrument = isBass ? INSTR_FINGER_BASS : resolveGuitarInstrumentLockedOrRt(preferNylon);
                    for (uint8_t sampleRr = 0; sampleRr < 4 && !hasMatchingSample; ++sampleRr) {
                        auto zoneLease = sampleBank_.acquireZone(
                            static_cast<double>(midi), instrument, ev.velocity, sampleRr,
                            static_cast<uint8_t>(articulation), 2.5);
                        if (!zoneLease) {
                            zoneLease = sampleBank_.acquireZone(
                                static_cast<double>(midi), instrument, ev.velocity, sampleRr,
                                static_cast<uint8_t>(articulation), 4.5);
                        }
                        if (zoneLease) {
                            hasMatchingSample = true;
                            const double sampleDuration = zoneLease->sampleRate > 0
                                ? static_cast<double>(zoneLease->pcmMono.size()) / zoneLease->sampleRate : 0.0;
                            const double fastPathThreshold = 0.230 +
                                static_cast<double>(WaveguideStringVoice::kMaxDelayLine - 4) /
                                std::max(1, snapshot.sampleRate);
                            sampleNeedsPreparedHandoff = sampleDuration <= fastPathThreshold;
                        }
                    }
                }
                // Long sample attacks can fill the waveguide ring before handoff.
                // Short samples must carry a prepared ring/transient into the RT callback.
                if (hasMatchingSample && !sampleNeedsPreparedHandoff) {
                    lastProducedOccurrence = item.occurrenceId;
                    hasLastProducedOccurrence = true;
                    continue;
                }

                std::lock_guard<std::mutex> producerLock(preparedProducerMutex_);
                if (snapshot.generation != activePlanGeneration_.load(std::memory_order_acquire) ||
                    snapshot.scheduleRevision != schedulerScheduleRevision_.load(std::memory_order_acquire)) {
                    stopLookAhead = true;
                    break;
                }
                std::size_t slotIndex = 0;
                PreparedVoiceState* state = preparedVoicePool_.acquireForBuild(&slotIndex);
                if (!state || slotIndex >= kNoPreparedVoiceSlot) {
                    schedulerLookAheadUnderrunCount_.fetch_add(1, std::memory_order_relaxed);
                    stopLookAhead = true;
                    break;
                }

                // Ring excitation depends on pitch, articulation and RR seed.
                // Runtime gain/pan/duration/polyphony scalars are recomputed by
                // noteOn() at the exact event offset; no future voice-state guess
                // is baked into the prepared payload.
                WaveguideStringVoice::prepareNoteOn(
                    *state, midiToHz(midi), 1.0, 0.30f, prepareWarmth, 0.0f, channel,
                    stem, articulation, isBass, false, snapshot.sampleRate,
                    rrSeed, ev.velocity
                );

                if (snapshot.generation != activePlanGeneration_.load(std::memory_order_acquire) ||
                    snapshot.scheduleRevision != schedulerScheduleRevision_.load(std::memory_order_acquire)) {
                    preparedVoicePool_.cancelBuild(slotIndex);
                    stopLookAhead = true;
                    break;
                }
                if (!preparedVoicePool_.publishReady(slotIndex)) {
                    preparedVoicePool_.cancelBuild(slotIndex);
                    schedulerLookAheadUnderrunCount_.fetch_add(1, std::memory_order_relaxed);
                    stopLookAhead = true;
                    break;
                }

                PreparedSchedulerEvent prepared{};
                prepared.generation = item.generation;
                prepared.scheduleRevision = snapshot.scheduleRevision;
                prepared.eventIndex = item.eventIndex;
                prepared.loopEpoch = item.loopEpoch;
                prepared.occurrenceId = item.occurrenceId;
                prepared.slotIndex = static_cast<uint8_t>(slotIndex);
                if (!preparedSchedulerEvents_.push(prepared)) {
                    preparedVoicePool_.cancelReady(slotIndex);
                    schedulerLookAheadUnderrunCount_.fetch_add(1, std::memory_order_relaxed);
                    stopLookAhead = true;
                    break;
                }
                schedulerPreparedCount_.fetch_add(1, std::memory_order_relaxed);
                lastProducedOccurrence = item.occurrenceId;
                hasLastProducedOccurrence = true;
            }
        }

        if (snapshot.generation == activePlanGeneration_.load(std::memory_order_acquire) &&
            snapshot.scheduleRevision == schedulerScheduleRevision_.load(std::memory_order_acquire)) {
            schedulerReadyRevision_.store(snapshot.scheduleRevision, std::memory_order_release);
            schedulerReadyGeneration_.store(snapshot.generation, std::memory_order_release);
        }
        plan.workerReaders.fetch_sub(1, std::memory_order_release);
        schedulerCompletedSequence_.store(snapshot.sequence, std::memory_order_release);
    }

    LookAheadSnapshot pending{};
    while (lookAheadSnapshots_.pop(pending)) {
        if (pending.planSlotIndex >= 0 && pending.planSlotIndex < kPlanSlotCount) {
            planSlots_[pending.planSlotIndex].workerReaders.fetch_sub(1, std::memory_order_release);
        }
    }
}

} // namespace guitatuna::engine
