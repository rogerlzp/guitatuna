#include "AudioEngineCore.h"
#include "RealtimeGuard.h"
#include "SpeakerReferenceRing.h"
#include <algorithm>
#include <cstdlib>

#define CHECK(expr) \
    do { \
        if (!(expr)) { \
            std::fprintf(stderr, "[FAIL] %s:%d: CHECK(%s) failed\n", \
                         __FILE__, __LINE__, #expr); \
            std::abort(); \
        } \
    } while (0)
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <string>
#include <thread>
#include <atomic>
#include <vector>

using namespace guitatuna::engine;

namespace {

constexpr double kPi = 3.14159265358979323846;

bool writeWavStereoPcm16(const std::string& path, const std::vector<float>& interleavedLR, int32_t sampleRate) {
    FILE* f = std::fopen(path.c_str(), "wb");
    if (!f) return false;
    const uint32_t frames = static_cast<uint32_t>(interleavedLR.size() / 2);
    const uint32_t dataBytes = frames * 4;
    const uint32_t riffSize = 36 + dataBytes;

    auto writeU32 = [&](uint32_t v) { std::fwrite(&v, 4, 1, f); };
    auto writeU16 = [&](uint16_t v) { std::fwrite(&v, 2, 1, f); };

    std::fwrite("RIFF", 1, 4, f);
    writeU32(riffSize);
    std::fwrite("WAVE", 1, 4, f);
    std::fwrite("fmt ", 1, 4, f);
    writeU32(16);
    writeU16(1); // PCM
    writeU16(2); // Stereo
    writeU32(static_cast<uint32_t>(sampleRate));
    writeU32(static_cast<uint32_t>(sampleRate) * 4);
    writeU16(4);
    writeU16(16);
    std::fwrite("data", 1, 4, f);
    writeU32(dataBytes);

    std::vector<int16_t> pcm(interleavedLR.size());
    for (size_t i = 0; i < interleavedLR.size(); ++i) {
        const double s = std::clamp(static_cast<double>(interleavedLR[i]), -1.0, 1.0);
        pcm[i] = static_cast<int16_t>(std::llround(s * 32767.0));
    }
    std::fwrite(pcm.data(), sizeof(int16_t), pcm.size(), f);
    std::fclose(f);
    return true;
}

std::vector<uint8_t> buildGpl1Plan(
    uint16_t bpm,
    uint16_t beatsPerBar,
    uint32_t totalBars,
    const std::vector<EventRecord>& events
) {
    Gpl1Header hdr{};
    hdr.magic = kGpl1Magic;
    hdr.version = 1;
    hdr.ppq = kDefaultPpq;
    hdr.bpm = bpm;
    hdr.beatsPerBar = beatsPerBar;
    hdr.totalBars = totalBars;
    hdr.totalTicks = totalBars * beatsPerBar * kDefaultPpq;
    hdr.eventCount = static_cast<uint32_t>(events.size());
    hdr.loopStartTick = 0;
    hdr.loopEndTick = hdr.totalTicks;

    std::vector<uint8_t> bytes(sizeof(Gpl1Header) + events.size() * sizeof(EventRecord));
    std::memcpy(bytes.data(), &hdr, sizeof(Gpl1Header));
    if (!events.empty()) {
        std::memcpy(bytes.data() + sizeof(Gpl1Header), events.data(), events.size() * sizeof(EventRecord));
    }
    return bytes;
}

double estimateFreqZeroCross(const float* buf, int32_t start, int32_t count, int32_t sampleRate) {
    int32_t firstCross = -1;
    int32_t lastCross = -1;
    int32_t crossings = 0;
    for (int32_t i = start + 1; i < start + count; ++i) {
        if (buf[i - 1] <= 0.0f && buf[i] > 0.0f) {
            if (firstCross < 0) firstCross = i;
            lastCross = i;
            ++crossings;
        }
    }
    if (crossings <= 2 || lastCross <= firstCross) return 0.0;
    const double avgPeriod = static_cast<double>(lastCross - firstCross) / static_cast<double>(crossings - 1);
    return static_cast<double>(sampleRate) / avgPeriod;
}

void testSampleAccurateDrumTiming() {
    AudioEngineCore engine;
    engine.prepare(48000);
    engine.setSpeakerOptimization(false);

    // 120 BPM => 1 beat = 0.5s = 24000 samples. 2 bars of 4/4 = 4.0s = 192000 samples.
    std::vector<EventRecord> events;
    for (int32_t b = 0; b < 8; ++b) {
        EventRecord ev{};
        ev.tick = b * kDefaultPpq;
        ev.durationTicks = 240;
        ev.stem = static_cast<uint8_t>(StemId::DRUMS);
        ev.drumType = static_cast<uint8_t>(DrumPieceId::RIM);
        ev.velocity = 127;
        ev.panQ7 = 0;
        events.push_back(ev);
    }

    const auto gpl = buildGpl1Plan(120, 4, 2, events);
    CHECK(engine.loadPlaybackPlanGpl1(gpl.data(), gpl.size(), 1, 2, 1.0, 0, 0));

    // Render across irregular callback sizes to prove sample-accurate scheduling across block boundaries
    const int32_t blockPattern[] = {96, 128, 192, 256, 333};
    const int32_t totalFrames = 48000 * 8; // 2 full loops = 16 beats
    std::vector<float> out(totalFrames * 2, 0.0f);

    resetRealtimeAllocCount();
    int32_t rendered = 0;
    int32_t pIdx = 0;
    while (rendered < totalFrames) {
        const int32_t chunk = std::min(blockPattern[pIdx % 5], totalFrames - rendered);
        engine.renderOfflineInterleavedStereo(out.data() + rendered * 2, chunk);
        rendered += chunk;
        ++pIdx;
    }
    CHECK(getRealtimeAllocCount() == 0);

    // Detect onset of each beat impulse (RIM has an 18-sample attack ramp; sample 0 is 0, sample 1 is non-zero)
    std::vector<int32_t> detectedStarts;
    int32_t cooldown = 0;
    for (int32_t i = 0; i < totalFrames; ++i) {
        if (cooldown > 0) {
            --cooldown;
            continue;
        }
        const float mag = std::abs(out[i * 2]);
        if (mag > 0.0015f) {
            detectedStarts.push_back(i);
            cooldown = 16000;
        }
    }

    CHECK(detectedStarts.size() == 16);
    const int32_t attackRiseOffset = detectedStarts[0];
    CHECK(attackRiseOffset <= MixingBus::kLimiterLookahead + 10);
    for (size_t b = 0; b < detectedStarts.size(); ++b) {
        const int32_t expected = static_cast<int32_t>(b) * 24000 + attackRiseOffset;
        const int32_t errSamples = std::abs(detectedStarts[b] - expected);
        if (errSamples > 1) {
            std::fprintf(stderr, "Beat %zu: detected=%d expected=%d err=%d\n",
                         b, detectedStarts[b], expected, errSamples);
        }
        CHECK(errSamples <= 1);
    }
    std::printf("[PASS] Sample-accurate scheduling across irregular blocks (16 beats, riseOffset=%d, max err <= 1 sample, allocs=0)\n",
                attackRiseOffset);
}

void testThirtySecondZeroAllocPolyphonicAndExport(const std::string& outWavPath) {
    AudioEngineCore engine;
    engine.prepare(48000);
    engine.setSpeakerOptimization(true);

    // Build a realistic 4-stem folk guitar arrangement (4 bars @ 120 BPM = 8 seconds)
    std::vector<EventRecord> events;
    const uint8_t chords[4][5] = {
        {48, 52, 55, 60, 64}, // C
        {43, 47, 50, 55, 59}, // G
        {45, 52, 57, 60, 64}, // Am
        {41, 48, 53, 57, 60}  // F
    };
    const uint8_t bassRoots[4] = {36, 43, 45, 41};
    const uint8_t leadNotes[8] = {64, 67, 69, 67, 64, 62, 60, 64};

    for (int32_t bar = 0; bar < 4; ++bar) {
        const int32_t barTick = bar * 4 * kDefaultPpq;

        // Guitar strum downbeat + chuck + upstroke
        for (int s = 0; s < 5; ++s) {
            EventRecord g{};
            g.tick = barTick + s * 28;
            g.durationTicks = kDefaultPpq * 2;
            g.stem = static_cast<uint8_t>(StemId::GUITAR);
            g.stringChannel = static_cast<uint8_t>(6 - s);
            g.midiNote = chords[bar][s];
            g.velocity = 112;
            g.panQ7 = static_cast<int8_t>(-30 + s * 12);
            events.push_back(g);
        }
        {
            EventRecord chuck{};
            chuck.tick = barTick + kDefaultPpq;
            chuck.durationTicks = 120;
            chuck.stem = static_cast<uint8_t>(StemId::GUITAR);
            chuck.articulation = static_cast<uint8_t>(ArticulationId::CHUCK);
            chuck.velocity = 90;
            events.push_back(chuck);
        }
        for (int s = 0; s < 3; ++s) {
            EventRecord up{};
            up.tick = barTick + (kDefaultPpq * 3) / 2 + s * 18;
            up.durationTicks = kDefaultPpq;
            up.stem = static_cast<uint8_t>(StemId::GUITAR);
            up.stringChannel = static_cast<uint8_t>(s + 1);
            up.midiNote = chords[bar][4 - s];
            up.velocity = 84;
            up.articulation = static_cast<uint8_t>(ArticulationId::UPSTROKE);
            up.panQ7 = static_cast<int8_t>(10 - s * 8);
            events.push_back(up);
        }

        // Bass
        for (int b = 0; b < 2; ++b) {
            EventRecord bs{};
            bs.tick = barTick + b * kDefaultPpq * 2;
            bs.durationTicks = kDefaultPpq * 2;
            bs.stem = static_cast<uint8_t>(StemId::BASS);
            bs.stringChannel = 7;
            bs.midiNote = bassRoots[bar];
            bs.velocity = 118;
            events.push_back(bs);
        }

        // Lead melody with slide / hammer-on / vibrato
        for (int l = 0; l < 2; ++l) {
            EventRecord ld{};
            ld.tick = barTick + l * kDefaultPpq * 2;
            ld.durationTicks = kDefaultPpq * 2;
            ld.stem = static_cast<uint8_t>(StemId::LEAD);
            ld.stringChannel = 8;
            ld.midiNote = leadNotes[(bar * 2 + l) % 8];
            ld.velocity = 108;
            ld.panQ7 = 24;
            ld.articulation = static_cast<uint8_t>(
                (l == 1) ? ArticulationId::HAMMER_PULL : ((bar == 1) ? ArticulationId::SLIDE : ArticulationId::VIBRATO)
            );
            events.push_back(ld);
        }

        // Drums
        for (int beat = 0; beat < 4; ++beat) {
            EventRecord dr{};
            dr.tick = barTick + beat * kDefaultPpq;
            dr.durationTicks = 120;
            dr.stem = static_cast<uint8_t>(StemId::DRUMS);
            dr.drumType = static_cast<uint8_t>(
                beat == 0 ? DrumPieceId::KICK : (beat == 2 ? DrumPieceId::SNARE : DrumPieceId::HIHAT)
            );
            dr.velocity = 115;
            dr.panQ7 = (beat % 2 == 1) ? 28 : 0;
            events.push_back(dr);
        }
    }

    std::sort(events.begin(), events.end(), [](const EventRecord& a, const EventRecord& b) {
        return a.tick < b.tick;
    });

    const auto gpl = buildGpl1Plan(120, 4, 4, events);
    CHECK(engine.loadPlaybackPlanGpl1(gpl.data(), gpl.size(), 1, 4, 1.0, 0, 0));

    constexpr int32_t kTotalSeconds = 30;
    constexpr int32_t kBlock = 256;
    constexpr int32_t kTotalFrames = 48000 * kTotalSeconds;
    std::vector<float> out(kTotalFrames * 2, 0.0f);

    resetRealtimeAllocCount();
    const auto t0 = std::chrono::steady_clock::now();

    for (int32_t off = 0; off < kTotalFrames; off += kBlock) {
        const int32_t chunk = std::min(kBlock, kTotalFrames - off);
        if (off == 48000 * 10) {
            // Exercise live speed & transpose change mid-playback
            EngineCommand upd = EngineCommand::makeEmpty(CmdType::UPDATE_PLAYBACK_PARAMS);
            upd.f0 = 1.15f;
            upd.f1 = 1.0f;
            upd.i0 = 4;
            upd.transpose = 2;
            upd.muteMask = 0;
            engine.enqueueCommand(upd);
        }
        engine.renderOfflineInterleavedStereo(out.data() + off * 2, chunk);
    }

    const auto t1 = std::chrono::steady_clock::now();
    const uint64_t allocs = getRealtimeAllocCount();
    CHECK(allocs == 0);

    float peak = 0.0f;
    double sumSq = 0.0;
    for (float s : out) {
        CHECK(!std::isnan(s) && !std::isinf(s));
        peak = std::max(peak, std::abs(s));
        sumSq += static_cast<double>(s) * static_cast<double>(s);
    }
    const double rms = std::sqrt(sumSq / static_cast<double>(out.size()));
    CHECK(peak <= 0.99f);
    CHECK(rms > 0.02);

    const double renderMs = std::chrono::duration<double, std::milli>(t1 - t0).count();
    const double xRealtime = (kTotalSeconds * 1000.0) / std::max(0.01, renderMs);
    std::printf("[PASS] 30s dense 4-stem render: allocs=%llu peak=%.4f rms=%.4f time=%.1fms (%.1fx real-time)\n",
                static_cast<unsigned long long>(allocs), peak, rms, renderMs, xRealtime);

    if (!outWavPath.empty()) {
        // Export first 12 seconds preview WAV
        std::vector<float> preview(out.begin(), out.begin() + 48000 * 12 * 2);
        const bool ok = writeWavStereoPcm16(outWavPath, preview, 48000);
        CHECK(ok);
        std::printf("[INFO] Wrote offline preview WAV: %s\n", outWavPath.c_str());
    }
}

void testRoundRobinAndExactPitchAndGbank() {
    AudioEngineCore engine;
    engine.prepare(48000);
    engine.setSpeakerOptimization(false);

    auto renderSinglePluck = [&](bool exactPitch, double freqHz) {
        EngineCommand cmd = EngineCommand::makeEmpty(CmdType::PLUCK_NOTE);
        cmd.f0 = static_cast<float>(freqHz);
        cmd.f1 = 0.8f;
        cmd.f2 = 0.6f;
        cmd.i0 = static_cast<int32_t>(0.22f * 65536.0f);
        cmd.channel = 1;
        if (exactPitch) cmd.flags |= CMD_FLAG_EXACT_PITCH;
        CHECK(engine.enqueueCommand(cmd));
        std::vector<float> buf(48000 * 2, 0.0f);
        for (int32_t off = 0; off < 48000; off += 256) {
            engine.renderOfflineInterleavedStereo(buf.data() + off * 2, std::min(256, 48000 - off));
        }
        return buf;
    };

    // Anti-machine-gun: two consecutive non-exact plucks must differ
    const auto p1 = renderSinglePluck(false, 329.63);
    const auto p2 = renderSinglePluck(false, 329.63);
    float maxDiff = 0.0f;
    for (size_t i = 0; i < 4096; ++i) {
        maxDiff = std::max(maxDiff, std::abs(p1[i] - p2[i]));
    }
    CHECK(maxDiff > 1e-3f);

    // Exact pitch tuner reference E4 = 329.63 Hz
    const auto ref = renderSinglePluck(true, 329.63);
    std::vector<float> mono(48000);
    for (int i = 0; i < 48000; ++i) mono[i] = ref[i * 2];
    const double detHz = estimateFreqZeroCross(mono.data(), 4800, 14400, 48000);
    const double centsErr = std::abs(1200.0 * std::log2(detHz / 329.63));
    CHECK(detHz > 300.0 && centsErr < 2.0);

    // .gbank v1 PCM16_LE loading & pitch-shift playback test (MIDI 69 -> MIDI 70)
    GbankHeader gh{};
    gh.magic = kGbankMagic;
    gh.version = 1;
    gh.codec = GBANK_CODEC_PCM16_LE;
    gh.entryCount = 1;
    gh.sampleRate = 48000;
    gh.payloadOffset = sizeof(GbankHeader) + sizeof(GbankZoneEntry);
    constexpr uint32_t kZoneFrames = 24000;
    gh.payloadBytes = kZoneFrames * 2;

    GbankZoneEntry ze{};
    ze.instrumentId = 0;
    ze.midiNote = 69;
    ze.velMin = 0;
    ze.velMax = 127;
    ze.rrIndex = 0;
    ze.articulation = 0;
    ze.dataOffset = 0;
    ze.dataBytes = kZoneFrames * 2;
    ze.frameCount = kZoneFrames;
    ze.attackSamples = 1600;

    std::vector<uint8_t> gbank(gh.payloadOffset + gh.payloadBytes);
    std::memcpy(gbank.data(), &gh, sizeof(gh));
    std::memcpy(gbank.data() + sizeof(gh), &ze, sizeof(ze));
    int16_t* pcmDst = reinterpret_cast<int16_t*>(gbank.data() + gh.payloadOffset);
    for (uint32_t i = 0; i < kZoneFrames; ++i) {
        pcmDst[i] = static_cast<int16_t>(std::llround(std::sin(2.0 * kPi * 440.0 * i / 48000.0) * 24000.0));
    }

    CHECK(engine.loadGbankV1(gbank.data(), gbank.size()));
    const auto gbankOut = renderSinglePluck(false, 466.1638); // MIDI 70
    float gbankPeak = 0.0f;
    for (float s : gbankOut) {
        CHECK(!std::isnan(s));
        gbankPeak = std::max(gbankPeak, std::abs(s));
    }
    CHECK(gbankPeak > 0.03f && gbankPeak <= 0.99f);

    // Regression: ExactPitch must remain deterministic after a real sample bank
    // has been published. It must not enter sample-attack / waveguide-handoff.
    const auto exactWithGbank = renderSinglePluck(true, 329.63);
    for (int i = 0; i < 48000; ++i) mono[i] = exactWithGbank[i * 2];
    const double exactWithBankHz = estimateFreqZeroCross(mono.data(), 4800, 14400, 48000);
    const double exactWithBankCentsErr =
        std::abs(1200.0 * std::log2(exactWithBankHz / 329.63));
    CHECK(exactWithBankHz > 300.0 && exactWithBankCentsErr < 2.0);

    std::printf("[PASS] Anti-machine-gun diff=%.4f, Exact-pitch E4 err=%.2f cents, GBNK v1 pitch-shift peak=%.4f\n",
                maxDiff, centsErr, gbankPeak);
}

void testRealBundledGbankAssetIfPresent(const std::string& gbankPath) {
    if (gbankPath.empty()) return;
    FILE* f = std::fopen(gbankPath.c_str(), "rb");
    if (!f) {
        std::fprintf(stderr, "Missing bundled gbank at: %s\n", gbankPath.c_str());
        CHECK(false);
        return;
    }
    std::fseek(f, 0, SEEK_END);
    const long sz = std::ftell(f);
    std::fseek(f, 0, SEEK_SET);
    const bool isHdPack = (gbankPath.find("_hd_") != std::string::npos || gbankPath.find("hd_v") != std::string::npos);
    CHECK(sz > 32 && sz < (isHdPack ? 28000000L : 6900000L));
    std::vector<uint8_t> bytes(static_cast<size_t>(sz));
    const size_t readN = std::fread(bytes.data(), 1, bytes.size(), f);
    std::fclose(f);
    CHECK(readN == bytes.size());

    AudioEngineCore engine;
    engine.prepare(48000);
    CHECK(engine.loadGbankV1(bytes.data(), bytes.size()));

    // Trigger Steel Guitar chord strum (timbre Steel) + Nylon pluck + bass + acoustic drums (including OpenHat/Crash/Ride)
    engine.setGuitarTimbreMode(static_cast<uint8_t>(TIMBRE_STEEL));
    EngineCommand strum = EngineCommand::makeEmpty(CmdType::STRUM_CHORD);
    const uint8_t cNotes[5] = {48, 52, 55, 60, 64};
    strum.noteCount = 5;
    std::memcpy(strum.notes, cNotes, 5);
    strum.f2 = 0.40f;
    CHECK(engine.enqueueCommand(strum));

    EngineCommand nylonPluck = EngineCommand::makeEmpty(CmdType::PLUCK_NOTE);
    nylonPluck.f0 = 329.63f; // E4
    nylonPluck.f1 = 0.8f;
    nylonPluck.f2 = 0.35f;
    nylonPluck.flags = CMD_FLAG_PREFER_NYLON;
    CHECK(engine.enqueueCommand(nylonPluck));

    EngineCommand bass = EngineCommand::makeEmpty(CmdType::PLUCK_NOTE);
    bass.f0 = 65.41f; // C2
    bass.f1 = 0.8f;
    bass.f2 = 0.4f;
    bass.channel = 7;
    bass.flags = CMD_FLAG_IS_BASS;
    CHECK(engine.enqueueCommand(bass));

    const uint8_t drumPieces[7] = {1, 2, 3, 4, 9, 10, 11};
    for (uint8_t d : drumPieces) {
        EngineCommand drm = EngineCommand::makeEmpty(CmdType::PLAY_DRUM);
        drm.drumPiece = d;
        drm.f2 = 0.85f;
        CHECK(engine.enqueueCommand(drm));
    }

    std::vector<float> buf(48000 * 2, 0.0f);
    resetRealtimeAllocCount();
    for (int32_t off = 0; off < 48000; off += 256) {
        engine.renderOfflineInterleavedStereo(buf.data() + off * 2, std::min(256, 48000 - off));
    }
    CHECK(getRealtimeAllocCount() == 0);

    float peak = 0.0f;
    for (float s : buf) {
        CHECK(!std::isnan(s) && !std::isinf(s));
        peak = std::max(peak, std::abs(s));
    }
    CHECK(peak > 0.05f && peak <= 0.99f);
    std::printf("[PASS] Real CC0 V1.1 guitar_v1.gbank (%ld bytes, %d zones) rendered cleanly: allocs=0 peak=%.4f\n",
                sz, engine.loadedZoneCount(), peak);

    // Hot-reload & same-SR reconnect & rapid plan-switch stress test (Wave A stabilization verification)
    for (int iter = 0; iter < 12; ++iter) {
        CHECK(engine.loadGbankV1(bytes.data(), bytes.size()));
        engine.syncSampleRateIfNeeded(48000);
        engine.renderOfflineInterleavedStereo(buf.data(), 512);
    }
    std::vector<EventRecord> fastPlanEvents(2);
    fastPlanEvents[0].tick = 0;
    fastPlanEvents[0].durationTicks = 480;
    fastPlanEvents[0].stem = static_cast<uint8_t>(StemId::GUITAR);
    fastPlanEvents[0].midiNote = 60;
    fastPlanEvents[0].velocity = 95;
    fastPlanEvents[1].tick = 480;
    fastPlanEvents[1].durationTicks = 480;
    fastPlanEvents[1].stem = static_cast<uint8_t>(StemId::DRUMS);
    fastPlanEvents[1].drumType = static_cast<uint8_t>(DrumPieceId::CRASH);
    fastPlanEvents[1].velocity = 110;
    const auto fastGpl = buildGpl1Plan(120, 4, 1, fastPlanEvents);
    for (int p = 0; p < 10; ++p) {
        CHECK(engine.loadPlaybackPlanGpl1(fastGpl.data(), fastGpl.size(), 1, 1, 1.0, 0, 0));
        engine.renderOfflineInterleavedStereo(buf.data(), 256);
    }
    std::printf("[PASS] Wave A hot-reload, same-SR sync, and rapid PlanSlot rotation stress test\n");
}

void testTruePeakLimiterAndMasterTrim() {
    // 1. Verify setMasterTrimDb(0.0f) is bit-exact with default path
    auto renderBrief = [](bool callTrimZero, float trimDb) {
        AudioEngineCore eng;
        eng.prepare(48000);
        eng.setSpeakerOptimization(false);
        if (callTrimZero) {
            eng.setMasterTrimDb(trimDb);
        }
        std::vector<EventRecord> evs(1);
        evs[0].tick = 0;
        evs[0].durationTicks = 960;
        evs[0].stem = static_cast<uint8_t>(StemId::GUITAR);
        evs[0].midiNote = 60;
        evs[0].velocity = 110;
        const auto gpl = buildGpl1Plan(120, 4, 1, evs);
        CHECK(eng.loadPlaybackPlanGpl1(gpl.data(), gpl.size(), 1, 1, 1.0, 0, 0));
        std::vector<float> out(48000 * 2, 0.0f);
        resetRealtimeAllocCount();
        for (int32_t off = 0; off < 48000; off += 256) {
            eng.renderOfflineInterleavedStereo(out.data() + off * 2, std::min(256, 48000 - off));
        }
        CHECK(getRealtimeAllocCount() == 0);
        return out;
    };
    const auto baseOut = renderBrief(false, 0.0f);
    const auto zeroOut = renderBrief(true, 0.0f);
    CHECK(baseOut == zeroOut);

    // 2. Verify +6 dB master trim + intersample 12kHz sr/4 45deg canary + white noise bursts stay <= -1.0 dBTP
    MixingBus bus;
    bus.prepare(48000);
    bus.setSpeakerOptimization(false);
    bus.setMasterTrimDb(6.0f, true);

    constexpr int32_t kN = 4800;
    std::vector<float> mixL(kN, 0.0f), mixR(kN, 0.0f), rev(kN, 0.0f);
    uint64_t seed = 0x123456789ABCDEFULL;
    for (int32_t i = 0; i < kN; ++i) {
        if (i >= 400 && i < 1600) {
            // 12kHz sr/4 sine @ 45 deg phase (huge intersample overs)
            const float s = 1.6f * std::sin(0.5 * kPi * i + kPi * 0.25);
            mixL[i] = s;
            mixR[i] = s;
        } else if (i >= 2000 && i < 3200) {
            seed = seed * 6364136223846793005ULL + 1442695040888963407ULL;
            const float u = static_cast<float>((static_cast<double>(seed >> 33) / 2147483647.0) * 2.0 - 1.0);
            mixL[i] = u * 1.4f;
            mixR[i] = u * 1.4f;
        }
    }
    resetRealtimeAllocCount();
    for (int32_t off = 0; off < kN; off += 256) {
        const int32_t c = std::min(256, kN - off);
        bus.processMasterBus(mixL.data() + off, mixR.data() + off, rev.data() + off, rev.data() + off, c);
    }
    CHECK(getRealtimeAllocCount() == 0);

    // Offline 4x sinc-interpolated true-peak verification <= -1.0 dBTP (0.89125f)
    float osPeak = 0.0f;
    for (int32_t i = 6; i < kN - 6; ++i) {
        osPeak = std::max(osPeak, std::max(std::abs(mixL[i]), std::abs(mixR[i])));
        for (int32_t p = 1; p <= 3; ++p) {
            const double frac = p * 0.25;
            double accL = 0.0, accR = 0.0, sumW = 0.0;
            for (int32_t k = -5; k <= 6; ++k) {
                const double x = frac - static_cast<double>(k);
                const double sinc = (std::abs(x) < 1e-9) ? 1.0 : std::sin(kPi * x) / (kPi * x);
                const double win = 0.5 - 0.5 * std::cos(2.0 * kPi * (k + 5.5) / 12.0);
                const double w = sinc * win;
                accL += mixL[i + k] * w;
                accR += mixR[i + k] * w;
                sumW += w;
            }
            osPeak = std::max(osPeak, static_cast<float>(std::max(std::abs(accL / sumW), std::abs(accR / sumW))));
        }
    }
    const float osPeakDb = 20.0f * std::log10(std::max(osPeak, 1e-9f));
    CHECK(osPeak <= 0.8913f); // <= -1.0 dBTP
    std::printf("[PASS] 4x polyphase lookahead true-peak limiter + masterTrimDb (0dB exact, +6dB OS peak=%.4f / %.2f dBTP <= -1.0 dBTP, allocs=0)\n",
                osPeak, osPeakDb);
}

void testElectricDualCabIrConvolution() {
    for (uint8_t mode : {static_cast<uint8_t>(TIMBRE_ELECTRIC_CLEAN), static_cast<uint8_t>(TIMBRE_ELECTRIC_DRIVE)}) {
        AudioEngineCore eng;
        eng.prepare(48000);
        eng.setSpeakerOptimization(false);
        eng.setGuitarTimbreMode(mode);

        std::vector<EventRecord> evs(4);
        const uint8_t chord[4] = {45, 52, 57, 61};
        for (int i = 0; i < 4; ++i) {
            evs[i].tick = i * 40;
            evs[i].durationTicks = 960;
            evs[i].stem = static_cast<uint8_t>(StemId::GUITAR);
            evs[i].stringChannel = static_cast<uint8_t>(5 - i);
            evs[i].midiNote = chord[i];
            evs[i].velocity = 105;
        }
        const auto gpl = buildGpl1Plan(120, 4, 2, evs);
        CHECK(eng.loadPlaybackPlanGpl1(gpl.data(), gpl.size(), 1, 2, 1.0, 0, 0));

        const int32_t frames = 48000;
        std::vector<float> out(frames * 2, 0.0f);
        resetRealtimeAllocCount();
        for (int32_t off = 0; off < frames; off += 256) {
            eng.renderOfflineInterleavedStereo(out.data() + off * 2, std::min(256, frames - off));
        }
        CHECK(getRealtimeAllocCount() == 0);

        float peak = 0.0f;
        for (float s : out) {
            CHECK(std::isfinite(s));
            peak = std::max(peak, std::abs(s));
        }
        CHECK(peak > 0.04f && peak <= 0.8913f);
        std::printf("[PASS] Electric Dual-Cab IR Convolver mode=%u (peak=%.4f <= -1.0 dBTP, allocs=0)\n",
                    static_cast<unsigned>(mode), peak);
    }
}

void testSpeakerRefRingConcurrencyProtocol() {
    auto ring = std::make_unique<SpeakerReferenceRing>();

    // 1. Verify chunked writeStereoDownmix handles frames > kWrapGuard safely
    {
        constexpr int32_t kBigFrames = 5000;
        std::vector<float> bigStereo(kBigFrames * 2, 0.0f);
        for (int32_t i = 0; i < kBigFrames; ++i) {
            bigStereo[i * 2] = static_cast<float>(i + 1);
            bigStereo[i * 2 + 1] = static_cast<float>(i + 1);
        }
        ring->writeStereoDownmix(bigStereo.data(), kBigFrames);
        std::vector<float> out(kBigFrames, 0.0f);
        const int32_t got = ring->readRecentMono(out.data(), kBigFrames);
        CHECK(got == kBigFrames);
        for (int32_t i = 0; i < kBigFrames; ++i) {
            CHECK(out[i] == static_cast<float>(i + 1));
        }
        ring->reset();
    }

    // 2. Multi-wrap producer/consumer collision stress test with synchronized start barrier
    std::atomic<int> ready{0};
    std::atomic<bool> start{false};
    std::atomic<bool> done{false};

    std::thread writer([&]() {
        ready.fetch_add(1, std::memory_order_acq_rel);
        while (!start.load(std::memory_order_acquire)) {
            std::this_thread::yield();
        }
        uint64_t seq = 0;
        std::vector<float> stereoBlock(192 * 2, 0.0f);
        while (seq < 320000) {
            for (int32_t i = 0; i < 192; ++i) {
                const float val = static_cast<float>(seq + static_cast<uint64_t>(i));
                stereoBlock[i * 2] = val;
                stereoBlock[i * 2 + 1] = val;
            }
            ring->writeStereoDownmix(stereoBlock.data(), 192);
            seq += 192;
        }
        done.store(true, std::memory_order_release);
    });

    std::vector<float> snap(8192, 0.0f);
    int32_t validSnapshots = 0;
    ready.fetch_add(1, std::memory_order_acq_rel);
    while (ready.load(std::memory_order_acquire) < 2) {
        std::this_thread::yield();
    }
    start.store(true, std::memory_order_release);

    while (!done.load(std::memory_order_acquire) || validSnapshots < 80) {
        const int32_t got = ring->readRecentMono(snap.data(), 8192);
        if (got > 1) {
            for (int32_t i = 1; i < got; ++i) {
                CHECK(snap[i] == snap[i - 1] + 1.0f);
            }
            ++validSnapshots;
        }
    }
    writer.join();
    CHECK(validSnapshots >= 80);
    std::printf("[PASS] Production SpeakerReferenceRing barrier multi-wrap stress (%d untorn snapshots, 320k frames)\n",
                validSnapshots);
}

void testSampleBankExhaustiveZoneRouting(const std::string& gbankPath) {
    if (gbankPath.empty()) return;
    FILE* f = std::fopen(gbankPath.c_str(), "rb");
    CHECK(f != nullptr);
    std::fseek(f, 0, SEEK_END);
    long sz = std::ftell(f);
    std::fseek(f, 0, SEEK_SET);
    CHECK(sz > 32);
    std::vector<uint8_t> bytes(static_cast<size_t>(sz));
    CHECK(std::fread(bytes.data(), 1, bytes.size(), f) == bytes.size());
    std::fclose(f);

    SampleBank bank;
    CHECK(bank.loadGbankV1(bytes.data(), bytes.size(), 0, 0));
    const int32_t zc = bank.zoneCount();
    CHECK(zc == 123 || zc == 389);

    const uint8_t vels[] = {32, 76, 118};
    const double midis[] = {40.0, 45.0, 52.0, 57.0, 64.0, 67.0, 71.0};
    for (double m : midis) {
        for (uint8_t vel : vels) {
            for (uint8_t rr = 0; rr < 4; ++rr) {
                auto z = bank.acquireZone(
                    m, INSTR_STEEL_GUITAR, vel, rr, static_cast<uint8_t>(ArticulationId::NONE), 2.5);
                CHECK(static_cast<bool>(z));
                CHECK(z->instrumentId == INSTR_STEEL_GUITAR);
                CHECK(z->articulation == static_cast<uint8_t>(ArticulationId::NONE));

                // Acoustic steel must ignore PALM_MUTE (8) zones and fall back safely to sustained (0)
                auto zPmAcoustic = bank.acquireZone(
                    m, INSTR_STEEL_GUITAR, vel, rr, static_cast<uint8_t>(ArticulationId::PALM_MUTE), 2.5);
                CHECK(static_cast<bool>(zPmAcoustic));
                CHECK(zPmAcoustic->articulation == static_cast<uint8_t>(ArticulationId::NONE));
            }
        }
    }

    if (zc == 389) {
        auto zFret = bank.acquireZone(
            52.0, INSTR_STEEL_GUITAR, 70, 0, static_cast<uint8_t>(ArticulationId::FRET_NOISE), 2.5);
        CHECK(static_cast<bool>(zFret) && zFret->articulation == static_cast<uint8_t>(ArticulationId::FRET_NOISE));

        for (uint8_t elecInstr : {INSTR_ELECTRIC_CLEAN, INSTR_ELECTRIC_DRIVE}) {
            CHECK(bank.hasInstrument(elecInstr));
            auto zElec = bank.acquireZone(
                52.0, elecInstr, 95, 1, static_cast<uint8_t>(ArticulationId::NONE), 2.5);
            CHECK(static_cast<bool>(zElec) && zElec->articulation == static_cast<uint8_t>(ArticulationId::NONE));

            auto zElecPm = bank.acquireZone(
                45.0, elecInstr, 95, 1, static_cast<uint8_t>(ArticulationId::PALM_MUTE), 2.5);
            CHECK(static_cast<bool>(zElecPm) && zElecPm->articulation == static_cast<uint8_t>(ArticulationId::PALM_MUTE));

            auto zElecFret = bank.acquireZone(
                52.0, elecInstr, 70, 0, static_cast<uint8_t>(ArticulationId::FRET_NOISE), 2.5);
            CHECK(static_cast<bool>(zElecFret) && zElecFret->articulation == static_cast<uint8_t>(ArticulationId::FRET_NOISE));
        }
    }
    std::printf("[PASS] SampleBank exhaustive zone routing (%d zones, %s)\n", zc, gbankPath.c_str());
}

void testWave41ArticulationsAndDynamics(const std::string& gbankPath) {
    AudioEngineCore eng;
    eng.prepare(48000);
    eng.setSpeakerOptimization(false);
    if (!gbankPath.empty()) {
        FILE* f = std::fopen(gbankPath.c_str(), "rb");
        if (f) {
            std::fseek(f, 0, SEEK_END);
            long sz = std::ftell(f);
            std::fseek(f, 0, SEEK_SET);
            if (sz > 32) {
                std::vector<uint8_t> bytes(static_cast<size_t>(sz));
                if (std::fread(bytes.data(), 1, bytes.size(), f) == bytes.size()) {
                    CHECK(eng.loadGbankV1(bytes.data(), bytes.size()));
                }
            }
            std::fclose(f);
        }
    }

    // Exercise short 85ms palm mute + fret noise + sustained solo note
    std::vector<EventRecord> evs;
    EventRecord pm{};
    pm.tick = 0;
    pm.durationTicks = 160; // ~83ms @ 120 BPM
    pm.stem = static_cast<uint8_t>(StemId::GUITAR);
    pm.stringChannel = 6;
    pm.midiNote = 40;
    pm.velocity = 95;
    pm.articulation = static_cast<uint8_t>(ArticulationId::PALM_MUTE);
    evs.push_back(pm);

    EventRecord fn{};
    fn.tick = 480;
    fn.durationTicks = 220;
    fn.stem = static_cast<uint8_t>(StemId::GUITAR);
    fn.stringChannel = 0;
    fn.midiNote = 45;
    fn.velocity = 44;
    fn.articulation = static_cast<uint8_t>(ArticulationId::FRET_NOISE);
    evs.push_back(fn);

    EventRecord solo{};
    solo.tick = 960;
    solo.durationTicks = 1440;
    solo.stem = static_cast<uint8_t>(StemId::GUITAR);
    solo.stringChannel = 1;
    solo.midiNote = 64;
    solo.velocity = 108;
    evs.push_back(solo);

    const auto gpl = buildGpl1Plan(120, 4, 2, evs);
    CHECK(eng.loadPlaybackPlanGpl1(gpl.data(), gpl.size(), 1, 2, 1.0, 0, 0));

    std::vector<float> out(48000 * 2 * 2, 0.0f);
    resetRealtimeAllocCount();
    for (int32_t off = 0; off < 48000 * 2; off += 256) {
        eng.renderOfflineInterleavedStereo(out.data() + off * 2, std::min(256, 48000 * 2 - off));
    }
    CHECK(getRealtimeAllocCount() == 0);
    float peak = 0.0f;
    for (float s : out) {
        CHECK(std::isfinite(s));
        peak = std::max(peak, std::abs(s));
    }
    CHECK(peak > 0.02f && peak <= 0.8913f);
    std::printf("[PASS] Wave 4.1 short PALM_MUTE + FRET_NOISE + sustained solo (peak=%.4f, allocs=0)\n", peak);
}

void testAcousticRealismSpectralAndSustain(const std::string& gbankPath) {
    if (gbankPath.empty()) {
        std::printf("[SKIP] testAcousticRealismSpectralAndSustain (no --gbank provided)\n");
        return;
    }
    FILE* f = std::fopen(gbankPath.c_str(), "rb");
    if (!f) {
        std::fprintf(stderr, "Missing gbank at: %s\n", gbankPath.c_str());
        CHECK(false);
        return;
    }
    std::fseek(f, 0, SEEK_END);
    const long sz = std::ftell(f);
    std::fseek(f, 0, SEEK_SET);
    CHECK(sz > 32);
    std::vector<uint8_t> bytes(static_cast<size_t>(sz));
    const size_t readN = std::fread(bytes.data(), 1, bytes.size(), f);
    std::fclose(f);
    CHECK(readN == bytes.size());

    auto runE2Case = [&](bool spkMode, float& outPeak, double& outLowRatio, double& outSustainRms, float& outSustainMaxStep) {
        AudioEngineCore eng;
        eng.prepare(48000);
        CHECK(eng.loadGbankV1(bytes.data(), bytes.size()));
        eng.setSpeakerOptimization(spkMode);
        eng.setGuitarTimbreMode(static_cast<uint8_t>(TIMBRE_STEEL));

        EngineCommand cmd = EngineCommand::makeEmpty(CmdType::PLUCK_NOTE);
        cmd.f0 = 82.41f; // Steel E2
        cmd.f1 = 2.0f;   // 2.0s
        cmd.f2 = 0.44f;  // gain
        cmd.i0 = static_cast<int32_t>(0.20f * 65536.0f); // toneWarmth = 0.20f
        cmd.channel = 6;
        CHECK(eng.enqueueCommand(cmd));

        constexpr int32_t kFrames = 48000 * 2;
        std::vector<float> buf(kFrames * 2, 0.0f);
        resetRealtimeAllocCount();
        for (int32_t off = 0; off < kFrames; off += 256) {
            eng.renderOfflineInterleavedStereo(buf.data() + off * 2, std::min(256, kFrames - off));
        }
        CHECK(getRealtimeAllocCount() == 0);

        outPeak = 0.0f;
        for (float s : buf) {
            CHECK(std::isfinite(s));
            outPeak = std::max(outPeak, std::abs(s));
        }
        CHECK(outPeak > 0.04f && outPeak <= 0.8913f);

        // Compute low-body fundamental/cavity energy (70..165 Hz) via exact DFT bins over first 0.5s (N=24000, df=2 Hz)
        constexpr int32_t kSpecFrames = 24000;
        double totalEnergy = 0.0;
        std::vector<double> monoSpec(kSpecFrames);
        for (int32_t i = 0; i < kSpecFrames; ++i) {
            const double m = 0.5 * (static_cast<double>(buf[i * 2]) + static_cast<double>(buf[i * 2 + 1]));
            monoSpec[i] = m;
            totalEnergy += m * m;
        }
        CHECK(totalEnergy > 1e-6);

        double lowBodyEnergy = 0.0;
        for (int32_t bin = 35; bin <= 82; ++bin) { // 70 Hz .. 164 Hz (within 70-165 Hz)
            const double w = 2.0 * kPi * static_cast<double>(bin) / static_cast<double>(kSpecFrames);
            const double coeff = 2.0 * std::cos(w);
            double s1 = 0.0;
            double s2 = 0.0;
            for (int32_t n = 0; n < kSpecFrames; ++n) {
                const double s0 = monoSpec[n] + coeff * s1 - s2;
                s2 = s1;
                s1 = s0;
            }
            const double re = s1 - s2 * std::cos(w);
            const double im = s2 * std::sin(w);
            lowBodyEnergy += (2.0 / static_cast<double>(kSpecFrames)) * (re * re + im * im);
        }
        outLowRatio = lowBodyEnergy / totalEnergy;

        // Sustain at t = 1.4s..1.7s
        constexpr int32_t kSusStart = static_cast<int32_t>(48000 * 1.4);
        constexpr int32_t kSusEnd = static_cast<int32_t>(48000 * 1.7);
        double susSq = 0.0;
        outSustainMaxStep = 0.0f;
        float prevM = 0.5f * (buf[(kSusStart - 1) * 2] + buf[(kSusStart - 1) * 2 + 1]);
        for (int32_t i = kSusStart; i < kSusEnd; ++i) {
            const float m = 0.5f * (buf[i * 2] + buf[i * 2 + 1]);
            susSq += static_cast<double>(m) * static_cast<double>(m);
            outSustainMaxStep = std::max(outSustainMaxStep, std::abs(m - prevM));
            prevM = m;
        }
        outSustainRms = std::sqrt(susSq / static_cast<double>(kSusEnd - kSusStart));
    };

    float peakSpk = 0.0f, peakHp = 0.0f;
    double lowRatioSpk = 0.0, lowRatioHp = 0.0;
    double susRmsSpk = 0.0, susRmsHp = 0.0;
    float susStepSpk = 0.0f, susStepHp = 0.0f;

    runE2Case(true, peakSpk, lowRatioSpk, susRmsSpk, susStepSpk);
    runE2Case(false, peakHp, lowRatioHp, susRmsHp, susStepHp);

    CHECK(lowRatioSpk >= 0.08);
    CHECK(susRmsSpk > 0.004 && susRmsHp > 0.004);
    CHECK(susStepSpk < 0.08f && susStepHp < 0.08f);

    std::printf("[PASS] Acoustic realism Steel E2: Spk(peak=%.4f, 70-165Hz=%.1f%%, susRms=%.5f, maxStep=%.5f) "
                "HP(peak=%.4f, 70-165Hz=%.1f%%, susRms=%.5f, maxStep=%.5f)\n",
                peakSpk, lowRatioSpk * 100.0, susRmsSpk, susStepSpk,
                peakHp, lowRatioHp * 100.0, susRmsHp, susStepHp);
}

void testElectricTimbreModeSnapshotAndRenderDistinctFromSteel() {
    auto renderMode = [&](uint8_t mode, uint8_t& outTimbreSnap) {
        AudioEngineCore eng;
        eng.prepare(48000);
        eng.setSpeakerOptimization(false);
        eng.setGuitarTimbreMode(mode);
        CHECK(eng.requestedGuitarTimbreModeSnapshot() == mode);

        EngineCommand cmd = EngineCommand::makeEmpty(CmdType::PLUCK_NOTE);
        cmd.f0 = 196.0f;
        cmd.f1 = 0.6f;
        cmd.f2 = 0.45f;
        cmd.i0 = static_cast<int32_t>(0.22f * 65536.0f);
        cmd.channel = 3;
        CHECK(eng.enqueueCommand(cmd));

        std::vector<float> buf(48000 / 2 * 2, 0.0f);
        resetRealtimeAllocCount();
        for (size_t off = 0; off < buf.size() / 2; off += 256) {
            const int32_t n = static_cast<int32_t>(std::min<size_t>(256, buf.size() / 2 - off));
            eng.renderOfflineInterleavedStereo(buf.data() + off * 2, n);
        }
        CHECK(getRealtimeAllocCount() == 0);
        outTimbreSnap = eng.guitarTimbreModeSnapshot();

        float peak = 0.0f;
        for (float s : buf) {
            CHECK(std::isfinite(s));
            peak = std::max(peak, std::abs(s));
        }
        CHECK(peak > 0.01f);
        return buf;
    };

    uint8_t snapSteel = 0, snapClean = 0, snapDrive = 0;
    const auto steelBuf = renderMode(static_cast<uint8_t>(TIMBRE_STEEL), snapSteel);
    const auto cleanBuf = renderMode(static_cast<uint8_t>(TIMBRE_ELECTRIC_CLEAN), snapClean);
    const auto driveBuf = renderMode(static_cast<uint8_t>(TIMBRE_ELECTRIC_DRIVE), snapDrive);

    CHECK(snapSteel == static_cast<uint8_t>(TIMBRE_STEEL));
    CHECK(snapClean == static_cast<uint8_t>(TIMBRE_ELECTRIC_CLEAN));
    CHECK(snapDrive == static_cast<uint8_t>(TIMBRE_ELECTRIC_DRIVE));

    auto rmsDiff = [](const std::vector<float>& a, const std::vector<float>& b) {
        double sq = 0.0;
        for (size_t i = 0; i < a.size(); ++i) {
            const double d = static_cast<double>(a[i]) - static_cast<double>(b[i]);
            sq += d * d;
        }
        return std::sqrt(sq / static_cast<double>(a.size()));
    };
    CHECK(rmsDiff(steelBuf, cleanBuf) > 1e-4);
    CHECK(rmsDiff(steelBuf, driveBuf) > 1e-4);
    CHECK(rmsDiff(cleanBuf, driveBuf) > 1e-4);
    std::printf("[PASS] Electric timbre modes (3=Clean, 4=Drive) snapshot and cab render verified\n");
}

} // namespace

int main(int argc, char** argv) {
    std::string outWavPath;
    std::string gbankPath;
    for (int i = 1; i + 1 < argc; ++i) {
        if (std::string(argv[i]) == "--out-wav") {
            outWavPath = argv[i + 1];
        } else if (std::string(argv[i]) == "--gbank") {
            gbankPath = argv[i + 1];
        }
    }

    testSampleAccurateDrumTiming();
    testRoundRobinAndExactPitchAndGbank();
    testThirtySecondZeroAllocPolyphonicAndExport(outWavPath);
    testRealBundledGbankAssetIfPresent(gbankPath);
    testTruePeakLimiterAndMasterTrim();
    testElectricDualCabIrConvolution();
    testSpeakerRefRingConcurrencyProtocol();
    testSampleBankExhaustiveZoneRouting(gbankPath);
    testWave41ArticulationsAndDynamics(gbankPath);
    testAcousticRealismSpectralAndSustain(gbankPath);
    testElectricTimbreModeSnapshotAndRenderDistinctFromSteel();
    std::printf("ALL GUITAR ENGINE HOST BENCH TESTS PASSED\n");
    return 0;
}
