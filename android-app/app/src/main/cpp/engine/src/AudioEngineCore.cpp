#include "AudioEngineCore.h"
#include "RealtimeGuard.h"
#include <algorithm>
#include <cmath>
#include <cstring>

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

} // namespace

AudioEngineCore::AudioEngineCore() {
    for (auto& slot : planSlots_) {
        slot.reserveMax();
    }
    prepare(kDefaultSampleRate);
}

void AudioEngineCore::prepare(int32_t sampleRate) {
    std::lock_guard<std::mutex> lock(nonRtMutex_);
    sampleRate_ = sampleRate > 0 ? sampleRate : kDefaultSampleRate;
    clock_.setSampleRate(sampleRate_);
    drumBank_.prepare(sampleRate_);
    mixingBus_.prepare(sampleRate_);
    for (auto& v : stringVoices_) v.reset();
    for (auto& d : drumVoices_) d.reset();
    snapSampleRate_.store(sampleRate_, std::memory_order_relaxed);
}

bool AudioEngineCore::enqueueCommand(const EngineCommand& cmd) noexcept {
    std::lock_guard<std::mutex> lock(nonRtMutex_);
    return cmdQueue_.push(cmd);
}

void AudioEngineCore::setSpeakerOptimization(bool enabled) noexcept {
    EngineCommand cmd = EngineCommand::makeEmpty(CmdType::SET_SPEAKER_OPT);
    if (enabled) cmd.flags |= CMD_FLAG_ENABLED;
    enqueueCommand(cmd);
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
    const int32_t slotIdx = nextWritePlanSlot_;
    nextWritePlanSlot_ = (nextWritePlanSlot_ + 1) % kPlanSlotCount;

    PlanSlot& slot = planSlots_[slotIdx];
    slot.header = hdr;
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

    EngineCommand cmd = EngineCommand::makeEmpty(CmdType::ACTIVATE_PLAN);
    cmd.channel = static_cast<uint8_t>(slotIdx);
    return cmdQueue_.push(cmd);
}

bool AudioEngineCore::loadGbankV1(const uint8_t* data, size_t len) {
    std::lock_guard<std::mutex> lock(nonRtMutex_);
    const bool ok = sampleBank_.loadGbankV1(data, len);
    if (ok) {
        mixingBus_.setRealGuitarSamplesActive(sampleBank_.findZone(52.0, 0, 0, 0, 24.0) != nullptr);
    }
    return ok;
}

bool AudioEngineCore::registerWavZone(uint8_t midiNote, const float* pcmMono, int32_t frames, int32_t sampleRate) {
    std::lock_guard<std::mutex> lock(nonRtMutex_);
    const bool ok = sampleBank_.registerPcmZone(midiNote, pcmMono, frames, sampleRate);
    if (ok) {
        mixingBus_.setRealGuitarSamplesActive(sampleBank_.findZone(52.0, 0, 0, 0, 24.0) != nullptr);
    }
    return ok;
}

void AudioEngineCore::clearSampleBank() {
    std::lock_guard<std::mutex> lock(nonRtMutex_);
    sampleBank_.clear();
    mixingBus_.setRealGuitarSamplesActive(false);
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

WaveguideStringVoice* AudioEngineCore::allocateStringVoice(
    int32_t stringChannel,
    ArticulationId articulation,
    bool* outReuseLegato
) noexcept {
    *outReuseLegato = false;

    // 1. Check same-channel active voice for legato reuse or choke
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

    // 2. Find an idle slot
    for (auto& v : stringVoices_) {
        if (!v.isActive()) {
            return &v;
        }
    }

    // 3. Steal oldest choking voice first, otherwise oldest active voice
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
    int32_t startOffsetInBlock
) noexcept {
    bool reuseLegato = false;
    WaveguideStringVoice* voice = allocateStringVoice(stringChannel, articulation, &reuseLegato);
    if (!voice) return;

    if (reuseLegato) {
        voice->legatoTo(freqHz, gain, articulation, startOffsetInBlock);
        return;
    }

    const uint32_t rrSeed = rrSeedCounter_++;
    const double approxMidi = 69.0 + 12.0 * std::log2(std::max(25.0, freqHz) / 440.0);
    const SampleZoneData* zone = nullptr;
    if (!exactPitch) {
        const uint8_t instr = isBass ? 1 : 0;
        // Neighbor-zone borrowing on odd RR seeds reduces machine-gun repetition when multiple zones exist
        zone = sampleBank_.findZone(approxMidi, instr, static_cast<uint8_t>(rrSeed),
                                    static_cast<uint8_t>(articulation), 2.5);
    }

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
        zone
    );
}

void AudioEngineCore::triggerStrum(
    const uint8_t* midis,
    int32_t count,
    float gain,
    bool upstroke,
    int32_t startOffsetInBlock
) noexcept {
    if (!midis || count <= 0) return;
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
    for (int32_t idx = 0; idx < playCount; ++idx) {
        const int32_t midi = ordered[idx];
        const double hz = midiToHz(midi);
        const int32_t strCh = upstroke ? std::clamp(idx + 1, 1, 6) : std::clamp(6 - idx, 1, 6);
        float noteGain = gain;
        if (upstroke) {
            noteGain *= 0.72f * (1.0f - idx * 0.05f);
        } else {
            const float curve = (idx == 0) ? 1.04f : ((idx == playCount - 1) ? 0.84f : 0.92f);
            noteGain *= curve;
        }
        const float warmth = upstroke ? 0.20f : std::clamp(0.26f - idx * 0.012f, 0.19f, 0.28f);
        const float pan = std::clamp(-0.26f + (6 - strCh) * 0.064f, -0.28f, 0.10f);
        const int32_t offset = startOffsetInBlock + static_cast<int32_t>(delayAccSec * sampleRate_);

        triggerNote(hz, 1.55, noteGain, warmth, pan, strCh, StemId::GUITAR,
                    upstroke ? ArticulationId::UPSTROKE : ArticulationId::NONE,
                    false, false, offset);
        delayAccSec += upstroke ? 0.010 : std::max(0.010, 0.018 - idx * 0.0014);
    }
}

void AudioEngineCore::triggerDrum(DrumPieceId piece, float gain, float pan, int32_t startOffsetInBlock) noexcept {
    const SampleZoneData* drumZone = sampleBank_.findZone(
        static_cast<double>(piece), 2, static_cast<uint8_t>(rrSeedCounter_++), 0, 0.4
    );
    const std::vector<float>& pcm = (drumZone && !drumZone->pcmMono.empty())
                                        ? drumZone->pcmMono
                                        : drumBank_.getBuffer(piece);
    if (pcm.empty()) return;

    DrumPlaybackVoice* target = nullptr;
    for (auto& dv : drumVoices_) {
        if (!dv.isActive()) {
            target = &dv;
            break;
        }
    }
    if (!target) target = &drumVoices_[0];
    target->trigger(pcm, gain, pan, startOffsetInBlock);
}

void AudioEngineCore::handleCommand(const EngineCommand& cmd) noexcept {
    switch (static_cast<CmdType>(cmd.cmdType)) {
        case CmdType::PLUCK_NOTE: {
            const bool isBass = (cmd.flags & CMD_FLAG_IS_BASS) != 0;
            const bool exactPitch = (cmd.flags & CMD_FLAG_EXACT_PITCH) != 0;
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
                isBass, exactPitch, 0
            );
            break;
        }
        case CmdType::STRUM_CHORD: {
            const bool upstroke = (cmd.flags & CMD_FLAG_UPSTROKE) != 0;
            const float gain = cmd.f2 > 0.0f ? cmd.f2 : 0.28f;
            triggerStrum(cmd.notes, static_cast<int32_t>(cmd.noteCount), gain, upstroke, 0);
            break;
        }
        case CmdType::PLAY_DRUM: {
            const auto piece = static_cast<DrumPieceId>(cmd.drumPiece);
            const float pan = (piece == DrumPieceId::HIHAT) ? 0.22f
                              : ((piece == DrumPieceId::SNARE) ? -0.05f : 0.0f);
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
            scheduler_.activatePlan(&planSlots_[slotIdx]);
            break;
        }
        case CmdType::UPDATE_PLAYBACK_PARAMS: {
            const int32_t startBar = static_cast<int32_t>(cmd.f1);
            const int32_t endBar = cmd.i0;
            scheduler_.updateParams(startBar, endBar, static_cast<double>(cmd.f0),
                                    static_cast<int32_t>(cmd.transpose), cmd.muteMask);
            break;
        }
        case CmdType::STOP_PLAYBACK: {
            scheduler_.stop();
            for (auto& v : stringVoices_) {
                if (v.isActive()) v.beginChoke();
            }
            break;
        }
        case CmdType::SET_SPEAKER_OPT: {
            mixingBus_.setSpeakerOptimization((cmd.flags & CMD_FLAG_ENABLED) != 0);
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

    // 1. Advance sample-accurate song scheduler
    if (scheduler_.isRunning()) {
        const int32_t triggeredCount = scheduler_.advanceBlock(
            numFrames, sampleRate_, triggeredScratch_.data(), EventScheduler::kMaxTriggeredPerBlock
        );
        const int32_t tr = scheduler_.transpose();
        for (int32_t t = 0; t < triggeredCount; ++t) {
            const EventRecord& ev = triggeredScratch_[t].event;
            const int32_t off = triggeredScratch_[t].sampleOffsetInBlock;
            const float velGain = std::clamp(static_cast<float>(ev.velocity) / 127.0f, 0.05f, 1.0f);
            const float pan = static_cast<float>(ev.panQ7) / 127.0f;
            const auto stem = static_cast<StemId>(ev.stem);
            const auto art = static_cast<ArticulationId>(ev.articulation);

            switch (stem) {
                case StemId::LEAD: {
                    const int32_t m = std::clamp(static_cast<int32_t>(ev.midiNote) + tr, 28, 96);
                    const int32_t ch = ev.stringChannel > 0 ? ev.stringChannel : (8 + (m & 3));
                    triggerNote(midiToHz(m), 1.08, 0.35f * velGain, 0.18f, pan, ch,
                                StemId::LEAD, art, false, false, off);
                    break;
                }
                case StemId::GUITAR: {
                    if (art == ArticulationId::CHUCK) {
                        triggerDrum(DrumPieceId::CHUCK, 0.90f * velGain, -0.05f, off);
                    } else {
                        const int32_t m = std::clamp(static_cast<int32_t>(ev.midiNote) + tr, 28, 88);
                        const int32_t ch = ev.stringChannel > 0 ? ev.stringChannel : inferGuitarStringChannel(m);
                        const float warmth = (art == ArticulationId::UPSTROKE) ? 0.19f : 0.24f;
                        triggerNote(midiToHz(m), 1.45, 0.25f * velGain, warmth, pan, ch,
                                    StemId::GUITAR, art, false, false, off);
                    }
                    break;
                }
                case StemId::BASS: {
                    const int32_t m = std::clamp(static_cast<int32_t>(ev.midiNote) + tr, 24, 68);
                    triggerNote(midiToHz(m), 1.25, 0.36f * velGain, 0.36f, 0.0f, 7,
                                StemId::BASS, art, true, false, off);
                    break;
                }
                case StemId::DRUMS: {
                    const auto piece = static_cast<DrumPieceId>(ev.drumType);
                    triggerDrum(piece, velGain, pan, off);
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

    // 3. Clear bus accumulators
    std::fill_n(gtrBusL_.data(), numFrames, 0.0f);
    std::fill_n(gtrBusR_.data(), numFrames, 0.0f);
    std::fill_n(exactBusL_.data(), numFrames, 0.0f);
    std::fill_n(exactBusR_.data(), numFrames, 0.0f);
    std::fill_n(masterBusL_.data(), numFrames, 0.0f);
    std::fill_n(masterBusR_.data(), numFrames, 0.0f);

    int32_t activeCount = 0;
    bool hasAcousticGuitarSignal = false;
    bool hasExactPitchSignal = false;

    for (auto& v : stringVoices_) {
        if (!v.isActive()) continue;
        ++activeCount;
        if (v.stem() == StemId::BASS) {
            v.renderBlock(masterBusL_.data(), masterBusR_.data(), numFrames);
        } else if (v.isExactPitch()) {
            v.renderBlock(exactBusL_.data(), exactBusR_.data(), numFrames);
            hasExactPitchSignal = true;
        } else {
            v.renderBlock(gtrBusL_.data(), gtrBusR_.data(), numFrames);
            hasAcousticGuitarSignal = true;
        }
    }

    if (hasAcousticGuitarSignal) {
        mixingBus_.processGuitarBus(gtrBusL_.data(), gtrBusR_.data(), numFrames, true);
        for (int32_t i = 0; i < numFrames; ++i) {
            masterBusL_[i] += gtrBusL_[i];
            masterBusR_[i] += gtrBusR_[i];
        }
    }
    if (hasExactPitchSignal) {
        for (int32_t i = 0; i < numFrames; ++i) {
            masterBusL_[i] += exactBusL_[i] * 0.68f;
            masterBusR_[i] += exactBusR_[i] * 0.68f;
        }
    }

    for (auto& dv : drumVoices_) {
        if (!dv.isActive()) continue;
        ++activeCount;
        dv.renderBlock(masterBusL_.data(), masterBusR_.data(), numFrames);
    }

    // 4. Master bus (Speaker exciter + FDN reverb + glue compressor + C1 limiter)
    mixingBus_.processMasterBus(masterBusL_.data(), masterBusR_.data(), numFrames);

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
}

} // namespace guitatuna::engine
