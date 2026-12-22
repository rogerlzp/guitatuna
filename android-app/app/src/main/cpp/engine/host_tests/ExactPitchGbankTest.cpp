#include "AudioEngineCore.h"

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <fstream>
#include <iostream>
#include <iterator>
#include <vector>

using namespace guitatuna::engine;

namespace {
double midiToHz(int midi, double a4Hz = 440.0) {
    return a4Hz * std::pow(2.0, (static_cast<double>(midi) - 69.0) / 12.0);
}

bool renderExact(AudioEngineCore& engine, double hz, bool isBass, std::vector<float>& output) {
    EngineCommand command = EngineCommand::makeEmpty(CmdType::PLUCK_NOTE);
    command.flags = CMD_FLAG_EXACT_PITCH | (isBass ? CMD_FLAG_IS_BASS : 0u);
    command.f0 = static_cast<float>(hz);
    command.f1 = 0.70f;
    command.f2 = 0.45f;
    command.channel = isBass ? 7 : 1;
    if (!engine.enqueueCommand(command)) return false;
    std::fill(output.begin(), output.end(), 0.0f);
    engine.renderInterleavedStereo(output.data(), static_cast<int32_t>(output.size() / 2));
    return true;
}

// Measure steady-state fundamental frequency using NSDF + parabolic interpolation
double estimateSteadyStateHz(const std::vector<float>& stereo, int sampleRate, int startFrame, int winFrames, double expectedHz) {
    std::vector<double> mono(winFrames, 0.0);
    double mean = 0.0;
    for (int i = 0; i < winFrames; ++i) {
        const std::size_t idx = static_cast<std::size_t>(startFrame + i) * 2;
        mono[i] = 0.5 * (stereo[idx] + stereo[idx + 1]);
        mean += mono[i];
    }
    mean /= winFrames;
    for (int i = 0; i < winFrames; ++i) mono[i] -= mean;

    const double expectedTau = static_cast<double>(sampleRate) / expectedHz;
    const int tauMin = std::max(8, static_cast<int>(std::floor(expectedTau * 0.85)));
    const int tauMax = std::min(winFrames - 4, static_cast<int>(std::ceil(expectedTau * 1.15)));

    std::vector<double> nsdf(tauMax + 2, 0.0);
    int bestTau = -1;
    double bestVal = -1.0;
    for (int tau = tauMin; tau <= tauMax; ++tau) {
        double acf = 0.0;
        double norm = 1e-12;
        const int lim = winFrames - tau;
        for (int j = 0; j < lim; ++j) {
            acf += mono[j] * mono[j + tau];
            norm += mono[j] * mono[j] + mono[j + tau] * mono[j + tau];
        }
        nsdf[tau] = (2.0 * acf) / norm;
        if (nsdf[tau] > bestVal) {
            bestVal = nsdf[tau];
            bestTau = tau;
        }
    }
    if (bestTau <= tauMin || bestTau >= tauMax) return 0.0;
    const double y0 = nsdf[bestTau - 1];
    const double y1 = nsdf[bestTau];
    const double y2 = nsdf[bestTau + 1];
    const double denom = 2.0 * (2.0 * y1 - y0 - y2);
    double refinedTau = static_cast<double>(bestTau);
    if (std::abs(denom) > 1e-12) {
        refinedTau += (y2 - y0) / denom;
    }
    return static_cast<double>(sampleRate) / refinedTau;
}
} // namespace

int main(int argc, char** argv) {
    if (argc != 2) {
        std::cerr << "usage: exact_pitch_gbank_test <guitar_v1.gbank>\n";
        return 2;
    }

    std::ifstream input(argv[1], std::ios::binary);
    if (!input) {
        std::cerr << "could not open bundled gbank\n";
        return 3;
    }
    std::vector<uint8_t> bytes(
        (std::istreambuf_iterator<char>(input)),
        std::istreambuf_iterator<char>());
    if (bytes.empty()) {
        std::cerr << "gbank is empty\n";
        return 4;
    }

    AudioEngineCore withoutBank;
    AudioEngineCore withBank;
    if (!withBank.loadGbankV1(bytes.data(), bytes.size())) {
        std::cerr << "real gbank failed to load\n";
        return 5;
    }
    if (withBank.loadedZoneCount() <= 0 || !withBank.isRealSamplesActiveSnapshot()) {
        std::cerr << "gbank load did not publish sample-bank state\n";
        return 6;
    }

    std::vector<float> a(4096 * 2);
    std::vector<float> b(4096 * 2);
    for (int midi = 40; midi <= 88; ++midi) {
        const double hz = midiToHz(midi);
        if (!renderExact(withoutBank, hz, false, a) || !renderExact(withBank, hz, false, b)) {
            std::cerr << "ExactPitch enqueue failed at MIDI " << midi << "\n";
            return 7;
        }
        float maxDifference = 0.0f;
        float peak = 0.0f;
        for (std::size_t i = 0; i < a.size(); ++i) {
            maxDifference = std::max(maxDifference, std::abs(a[i] - b[i]));
            peak = std::max(peak, std::abs(b[i]));
        }
        if (peak < 1e-6f || maxDifference > 1e-6f) {
            std::cerr << "ExactPitch changed with gbank loaded at MIDI " << midi
                      << " peak=" << peak << " maxDiff=" << maxDifference << "\n";
            return 8;
        }
    }

    // Verify steady-state pitch accuracy across A4 calibration values and Guitar/Bass strings
    const double a4Values[] = {415.0, 432.0, 440.0, 442.0, 465.0};
    struct StringCase { int midi; bool isBass; const char* label; };
    const StringCase cases[] = {
        {40, false, "Guitar E2"},
        {45, false, "Guitar A2"},
        {64, false, "Guitar E4"},
        {28, true,  "Bass E1"},
    };
    const int totalFrames = 24000; // 0.5s @ 48kHz
    std::vector<float> buf(totalFrames * 2);
    for (double a4 : a4Values) {
        for (const auto& sc : cases) {
            AudioEngineCore eng;
            eng.loadGbankV1(bytes.data(), bytes.size());
            const double targetHz = midiToHz(sc.midi, a4);
            if (!renderExact(eng, targetHz, sc.isBass, buf)) {
                std::cerr << "Calibration enqueue failed for " << sc.label << " A4=" << a4 << "\n";
                return 9;
            }
            const double measuredHz = estimateSteadyStateHz(buf, 48000, 4800, 12000, targetHz);
            if (measuredHz <= 0.0) {
                std::cerr << "Failed to measure frequency for " << sc.label << " A4=" << a4 << "\n";
                return 10;
            }
            const double centsErr = std::abs(1200.0 * std::log2(measuredHz / targetHz));
            if (centsErr >= 2.0) {
                std::cerr << "Pitch calibration error >= 2 cents for " << sc.label
                          << " A4=" << a4 << " target=" << targetHz
                          << " measured=" << measuredHz << " err=" << centsErr << "c\n";
                return 11;
            }
        }
    }

    std::cout << "ExactPitchWithLoadedGbankSuite passed: MIDI 40-88 invariant & A4 calibration (415-465 Hz) < 2.0 cents\n";
    return 0;
}
