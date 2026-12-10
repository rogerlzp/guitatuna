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
double midiToHz(int midi) {
    return 440.0 * std::pow(2.0, (static_cast<double>(midi) - 69.0) / 12.0);
}

bool renderExact(AudioEngineCore& engine, int midi, std::vector<float>& output) {
    EngineCommand command = EngineCommand::makeEmpty(CmdType::PLUCK_NOTE);
    command.flags = CMD_FLAG_EXACT_PITCH;
    command.f0 = static_cast<float>(midiToHz(midi));
    command.f1 = 0.42f;
    command.f2 = 0.34f;
    command.channel = 1;
    if (!engine.enqueueCommand(command)) return false;
    std::fill(output.begin(), output.end(), 0.0f);
    engine.renderInterleavedStereo(output.data(), static_cast<int32_t>(output.size() / 2));
    return true;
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
        if (!renderExact(withoutBank, midi, a) || !renderExact(withBank, midi, b)) {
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

    std::cout << "ExactPitchWithLoadedGbankSuite passed: MIDI 40-88 is invariant to gbank presence\n";
    return 0;
}
