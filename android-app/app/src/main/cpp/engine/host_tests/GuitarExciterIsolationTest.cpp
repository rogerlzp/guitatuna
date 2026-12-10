#include "AudioEngineCore.h"
#include "RealtimeGuard.h"
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <vector>

#define CHECK(expr) \
    do { \
        if (!(expr)) { \
            std::fprintf(stderr, "[FAIL] %s:%d: CHECK(%s) failed\n", \
                         __FILE__, __LINE__, #expr); \
            return 1; \
        } \
    } while (0)

using namespace guitatuna::engine;

namespace {

constexpr double kPi = 3.14159265358979323846;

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

EventRecord makeGuitarNote(int32_t tick, uint8_t midi, uint8_t vel, uint8_t strCh) {
    EventRecord ev{};
    ev.tick = tick;
    ev.durationTicks = 480;
    ev.stem = static_cast<uint8_t>(StemId::GUITAR);
    ev.midiNote = midi;
    ev.stringChannel = strCh;
    ev.velocity = vel;
    ev.panQ7 = 0;
    return ev;
}

EventRecord makeBassNote(int32_t tick, uint8_t midi, uint8_t vel) {
    EventRecord ev{};
    ev.tick = tick;
    ev.durationTicks = 480;
    ev.stem = static_cast<uint8_t>(StemId::BASS);
    ev.midiNote = midi;
    ev.stringChannel = 7;
    ev.velocity = vel;
    ev.panQ7 = 0;
    return ev;
}

EventRecord makeDrumHit(int32_t tick, DrumPieceId piece, uint8_t vel) {
    EventRecord ev{};
    ev.tick = tick;
    ev.durationTicks = 120;
    ev.stem = static_cast<uint8_t>(StemId::DRUMS);
    ev.drumType = static_cast<uint8_t>(piece);
    ev.velocity = vel;
    ev.panQ7 = 0;
    return ev;
}

struct RunResult {
    ExciterDiagnostics exc{};
    float outPeak{0.0f};
    std::vector<float> audio;
};

RunResult renderScenario(const std::vector<EventRecord>& events, bool speakerOpt, int32_t frames = 24000) {
    AudioEngineCore eng;
    eng.prepare(48000);
    eng.setSpeakerOptimization(speakerOpt);
    eng.setDynamicsBypassForTest(true); // Fix overall gain / isolate linear vs harmonic behavior

    const auto gpl = buildGpl1Plan(120, 4, 2, events);
    const bool loaded = eng.loadPlaybackPlanGpl1(gpl.data(), gpl.size(), 1, 2, 1.0, 0, 0);
    RunResult res{};
    if (!loaded) return res;

    res.audio.assign(frames * 2, 0.0f);
    resetRealtimeAllocCount();
    for (int32_t off = 0; off < frames; off += 128) {
        eng.renderOfflineInterleavedStereo(res.audio.data() + off * 2, std::min(128, frames - off));
    }
    if (getRealtimeAllocCount() != 0) {
        res.outPeak = -1.0f;
        return res;
    }

    for (float s : res.audio) {
        if (!std::isfinite(s)) {
            res.outPeak = -2.0f;
            return res;
        }
        res.outPeak = std::max(res.outPeak, std::abs(s));
    }
    res.exc = eng.readExciterDiagnostics();
    return res;
}

double goertzelBandEnergy(const std::vector<float>& interleavedLR, int32_t sr, double fMinHz, double fMaxHz) {
    const int32_t n = static_cast<int32_t>(interleavedLR.size() / 2);
    if (n <= 0) return 0.0;
    std::vector<double> mono(n);
    for (int32_t i = 0; i < n; ++i) {
        const double win = 0.5 * (1.0 - std::cos(2.0 * kPi * static_cast<double>(i) / static_cast<double>(n - 1)));
        mono[i] = win * 0.5 * (static_cast<double>(interleavedLR[i * 2]) + static_cast<double>(interleavedLR[i * 2 + 1]));
    }
    const int32_t kMin = std::max(1, static_cast<int32_t>(std::floor(fMinHz * n / sr)));
    const int32_t kMax = std::min(n / 2 - 1, static_cast<int32_t>(std::ceil(fMaxHz * n / sr)));
    double energy = 0.0;
    for (int32_t bin = kMin; bin <= kMax; ++bin) {
        const double w = 2.0 * kPi * static_cast<double>(bin) / static_cast<double>(n);
        const double coeff = 2.0 * std::cos(w);
        double s1 = 0.0, s2 = 0.0;
        for (int32_t i = 0; i < n; ++i) {
            const double s0 = mono[i] + coeff * s1 - s2;
            s2 = s1;
            s1 = s0;
        }
        const double re = s1 - s2 * std::cos(w);
        const double im = s2 * std::sin(w);
        energy += (2.0 / static_cast<double>(n)) * (re * re + im * im);
    }
    return energy;
}

} // namespace

int main() {
    const std::vector<EventRecord> guitarOnly = {
        makeGuitarNote(0, 40, 120, 6),   // E2 (82.41 Hz)
        makeGuitarNote(240, 45, 112, 5)  // A2 (110.0 Hz)
    };
    const std::vector<EventRecord> bassOnly = {
        makeBassNote(0, 28, 127),        // E1 (41.20 Hz)
        makeBassNote(240, 33, 120)       // A1 (55.00 Hz)
    };
    const std::vector<EventRecord> kickOnly = {
        makeDrumHit(0, DrumPieceId::KICK, 127),
        makeDrumHit(240, DrumPieceId::KICK, 127)
    };

    std::vector<EventRecord> bassPlusGuitar = guitarOnly;
    bassPlusGuitar.insert(bassPlusGuitar.end(), bassOnly.begin(), bassOnly.end());

    std::vector<EventRecord> kickPlusGuitar = guitarOnly;
    kickPlusGuitar.insert(kickPlusGuitar.end(), kickOnly.begin(), kickOnly.end());

    std::vector<EventRecord> drumsPlusGuitar = guitarOnly;
    drumsPlusGuitar.push_back(makeDrumHit(0, DrumPieceId::KICK, 120));
    drumsPlusGuitar.push_back(makeDrumHit(240, DrumPieceId::SNARE, 115));
    drumsPlusGuitar.push_back(makeDrumHit(240, DrumPieceId::HIHAT, 100));

    // 1. Bass-only & Kick-only must NEVER stimulate the Guitar Speaker Exciter
    const RunResult bassRes = renderScenario(bassOnly, true);
    CHECK(bassRes.outPeak > 0.05f);
    CHECK(bassRes.exc.inputPeak == 0.0f);
    CHECK(bassRes.exc.outputPeak == 0.0f);
    CHECK(bassRes.exc.activeSamples == 0);

    const RunResult kickRes = renderScenario(kickOnly, true);
    CHECK(kickRes.outPeak > 0.05f);
    CHECK(kickRes.exc.inputPeak == 0.0f);
    CHECK(kickRes.exc.outputPeak == 0.0f);
    CHECK(kickRes.exc.activeSamples == 0);

    // 2. Guitar-only with SpeakerOpt OFF must bypass exciter
    const RunResult gtrHp = renderScenario(guitarOnly, false);
    CHECK(gtrHp.outPeak > 0.05f);
    CHECK(gtrHp.exc.outputPeak == 0.0f);

    // 3. Guitar-only with SpeakerOpt ON must activate exciter on guitar bus
    const RunResult gtrSpk = renderScenario(guitarOnly, true);
    CHECK(gtrSpk.outPeak > 0.05f);
    CHECK(gtrSpk.exc.inputPeak > 0.02f);
    CHECK(gtrSpk.exc.outputPeak > 1e-4f);
    CHECK(gtrSpk.exc.activeSamples > 1000);

    // 4. Bass+Guitar, Kick+Guitar, Drums+Guitar must keep exciter stimulus strictly identical to Guitar-only
    const RunResult bassGtrRes = renderScenario(bassPlusGuitar, true);
    CHECK(bassGtrRes.outPeak > gtrSpk.outPeak * 0.9f);
    CHECK(std::abs(bassGtrRes.exc.inputPeak - gtrSpk.exc.inputPeak) < 1e-5f);
    CHECK(std::abs(bassGtrRes.exc.outputPeak - gtrSpk.exc.outputPeak) < 1e-5f);
    CHECK(bassGtrRes.exc.activeSamples == gtrSpk.exc.activeSamples);

    const RunResult kickGtrRes = renderScenario(kickPlusGuitar, true);
    CHECK(kickGtrRes.outPeak > 0.05f);
    CHECK(std::abs(kickGtrRes.exc.inputPeak - gtrSpk.exc.inputPeak) < 1e-5f);
    CHECK(std::abs(kickGtrRes.exc.outputPeak - gtrSpk.exc.outputPeak) < 1e-5f);

    const RunResult drumsGtrRes = renderScenario(drumsPlusGuitar, true);
    CHECK(drumsGtrRes.outPeak > 0.05f);
    CHECK(std::abs(drumsGtrRes.exc.inputPeak - gtrSpk.exc.inputPeak) < 1e-5f);
    CHECK(std::abs(drumsGtrRes.exc.outputPeak - gtrSpk.exc.outputPeak) < 1e-5f);

    // 5. Direct MixingBus exciter-off vs exciter-on proves 220..680Hz missing-fundamental harmonic lift
    MixingBus busNoExc;
    MixingBus busWithExc;
    busNoExc.prepare(48000);
    busWithExc.prepare(48000);
    busNoExc.setSpeakerOptimization(true);
    busWithExc.setSpeakerOptimization(true);
    busNoExc.setDynamicsBypassForTest(true);
    busWithExc.setDynamicsBypassForTest(true);

    constexpr int32_t kN = 12000;
    std::vector<float> mixA(kN, 0.0f), mixB(kN, 0.0f), gtrL(kN, 0.0f), gtrR(kN, 0.0f);
    std::vector<float> outA(kN * 2, 0.0f), outB(kN * 2, 0.0f);
    for (int32_t i = 0; i < kN; ++i) {
        const float s = 0.42f * std::sin(2.0 * kPi * 82.41 * i / 48000.0);
        mixA[i] = s;
        mixB[i] = s;
        gtrL[i] = s;
        gtrR[i] = s;
    }
    busNoExc.processMasterBus(mixA.data(), mixB.data(), gtrL.data(), gtrR.data(), kN, nullptr, nullptr);
    for (int32_t i = 0; i < kN; ++i) {
        outA[i * 2] = mixA[i];
        outA[i * 2 + 1] = mixB[i];
        mixA[i] = gtrL[i];
        mixB[i] = gtrR[i];
    }
    busWithExc.processMasterBus(mixA.data(), mixB.data(), gtrL.data(), gtrR.data(), kN, gtrL.data(), gtrR.data());
    for (int32_t i = 0; i < kN; ++i) {
        outB[i * 2] = mixA[i];
        outB[i * 2 + 1] = mixB[i];
    }
    const double eHarmNoExc = goertzelBandEnergy(outA, 48000, 220.0, 420.0);
    const double eHarmWithExc = goertzelBandEnergy(outB, 48000, 220.0, 420.0);
    CHECK(eHarmWithExc > eHarmNoExc * 10.0 + 1e-4);

    // 6. Full polyphonic + rhythm mix with normal dynamics enabled stays under true-peak ceiling
    AudioEngineCore fullEng;
    fullEng.prepare(48000);
    fullEng.setSpeakerOptimization(true);
    std::vector<EventRecord> richMix = drumsPlusGuitar;
    richMix.insert(richMix.end(), bassOnly.begin(), bassOnly.end());
    richMix.push_back(makeGuitarNote(0, 52, 108, 4));
    richMix.push_back(makeGuitarNote(0, 59, 104, 2));
    const auto gplRich = buildGpl1Plan(120, 4, 2, richMix);
    CHECK(fullEng.loadPlaybackPlanGpl1(gplRich.data(), gplRich.size(), 1, 2, 1.0, 0, 0));
    std::vector<float> richOut(48000 * 2, 0.0f);
    resetRealtimeAllocCount();
    for (int32_t off = 0; off < 48000; off += 256) {
        fullEng.renderOfflineInterleavedStereo(richOut.data() + off * 2, std::min(256, 48000 - off));
    }
    CHECK(getRealtimeAllocCount() == 0);
    float richPeak = 0.0f;
    for (float s : richOut) {
        CHECK(std::isfinite(s));
        richPeak = std::max(richPeak, std::abs(s));
    }
    CHECK(richPeak > 0.04f && richPeak <= MixingBus::kSpkTruePeakCeiling + 1e-4f);

    std::printf(
        "[PASS] W0-04 GuitarExciterIsolationTest: bassExc=%.5f kickExc=%.5f gtrExc=(%.4f->%.4f) richPeak=%.4f\n",
        bassRes.exc.outputPeak, kickRes.exc.outputPeak,
        gtrSpk.exc.inputPeak, gtrSpk.exc.outputPeak, richPeak
    );
    return 0;
}
