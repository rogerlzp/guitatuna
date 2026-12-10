#include "WaveguideStringVoice.h"

#include <array>
#include <cstdlib>
#include <cstdio>
#include <cmath>
#include <cstdint>

using namespace guitatuna::engine;

#define CHECK(condition) do { if (!(condition)) { \
    std::fprintf(stderr, "[FAIL] %s:%d: %s\n", __FILE__, __LINE__, #condition); \
    std::abort(); \
} } while (false)


namespace {
void comparePreparedAndInline(
    double frequency,
    ArticulationId articulation,
    bool isBass,
    bool exactPitch,
    uint32_t seed,
    uint8_t velocity
) {
    constexpr int32_t kFrames = 8192;
    PreparedVoiceState preparedState{};
    WaveguideStringVoice::prepareNoteOn(
        preparedState, frequency, 0.17, 0.48f, 0.22f, -0.15f, 3,
        StemId::GUITAR, articulation, isBass, exactPitch, 48000, seed, velocity
    );

    WaveguideStringVoice inlineVoice;
    WaveguideStringVoice preparedVoice;
    inlineVoice.noteOn(
        frequency, 0.17, 0.48f, 0.22f, -0.15f, 3, StemId::GUITAR,
        articulation, isBass, exactPitch, 48000, seed, 0, SampleZoneLease{}, velocity
    );
    preparedVoice.noteOn(
        frequency, 0.17, 0.48f, 0.22f, -0.15f, 3, StemId::GUITAR,
        articulation, isBass, exactPitch, 48000, seed, 0, SampleZoneLease{}, velocity,
        &preparedState
    );

    std::array<float, kFrames> inlineL{};
    std::array<float, kFrames> inlineR{};
    std::array<float, kFrames> preparedL{};
    std::array<float, kFrames> preparedR{};
    const bool inlineActive = inlineVoice.renderBlock(inlineL.data(), inlineR.data(), kFrames);
    const bool preparedActive = preparedVoice.renderBlock(preparedL.data(), preparedR.data(), kFrames);
    CHECK(inlineActive == preparedActive);

    for (int32_t i = 0; i < kFrames; ++i) {
        CHECK(std::abs(inlineL[i] - preparedL[i]) <= 1.0e-7f);
        CHECK(std::abs(inlineR[i] - preparedR[i]) <= 1.0e-7f);
    }
}
} // namespace

int main() {
    comparePreparedAndInline(82.41, ArticulationId::NONE, false, false, 11, 96);
    comparePreparedAndInline(440.0, ArticulationId::NONE, false, true, 23, 110);
    comparePreparedAndInline(55.0, ArticulationId::PALM_MUTE, true, false, 31, 82);
    comparePreparedAndInline(659.25, ArticulationId::HARMONIC, false, true, 7, 100);
    comparePreparedAndInline(196.0, ArticulationId::SLIDE, false, false, 19, 88);
    return 0;
}
