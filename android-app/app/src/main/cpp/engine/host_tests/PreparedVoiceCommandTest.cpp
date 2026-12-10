#include "AudioEngineCore.h"

#include <array>
#include <cstdlib>
#include <cstdio>

using namespace guitatuna::engine;

#define CHECK(condition) do { if (!(condition)) { \
    std::fprintf(stderr, "[FAIL] %s:%d: %s\n", __FILE__, __LINE__, #condition); \
    std::abort(); \
} } while (false)

namespace {
bool enqueuePreparedBatch(AudioEngineCore& engine, bool exactPitch) {
    for (int i = 0; i < static_cast<int>(kPreparedVoicePoolCapacity); ++i) {
        EngineCommand cmd = EngineCommand::makeEmpty(CmdType::PLUCK_NOTE);
        cmd.flags = exactPitch ? CMD_FLAG_EXACT_PITCH : 0;
        cmd.f0 = 180.0f + static_cast<float>(i) * 7.0f;
        cmd.f1 = 0.06f;
        cmd.f2 = 0.38f;
        cmd.channel = static_cast<uint8_t>(i % 6 + 1);
        CHECK(engine.enqueueCommand(cmd));
    }
    EngineCommand overflow = EngineCommand::makeEmpty(CmdType::PLUCK_NOTE);
    overflow.flags = exactPitch ? CMD_FLAG_EXACT_PITCH : 0;
    overflow.f0 = 440.0f;
    overflow.f1 = 0.06f;
    overflow.f2 = 0.38f;
    CHECK(!engine.enqueueCommand(overflow));
    return true;
}
} // namespace

int main() {
    std::array<float, 4096 * 2> output{};

    AudioEngineCore engine;
    CHECK(enqueuePreparedBatch(engine, true));
    engine.renderInterleavedStereo(output.data(), 4096);
    CHECK(enqueuePreparedBatch(engine, true));
    engine.renderInterleavedStereo(output.data(), 4096);

    // Ordinary non-ExactPitch PLUCK_NOTE must use the same off-RT prepared pool.
    AudioEngineCore ordinaryPluckEngine;
    CHECK(enqueuePreparedBatch(ordinaryPluckEngine, false));
    ordinaryPluckEngine.renderInterleavedStereo(output.data(), 4096);
    CHECK(enqueuePreparedBatch(ordinaryPluckEngine, false));
    ordinaryPluckEngine.renderInterleavedStereo(output.data(), 4096);

    // Every declared articulation must recycle its prepared slot, including
    // the no-sample FRET_NOISE miss path.
    AudioEngineCore articulationEngine;
    for (uint8_t articulation = 0; articulation <=
         static_cast<uint8_t>(ArticulationId::FRET_NOISE); ++articulation) {
        EngineCommand cmd = EngineCommand::makeEmpty(CmdType::PLUCK_NOTE);
        cmd.f0 = 196.0f + static_cast<float>(articulation) * 3.0f;
        cmd.f1 = 0.12f;
        cmd.f2 = 0.32f;
        cmd.channel = static_cast<uint8_t>(articulation % 6 + 1);
        cmd.articulation = articulation;
        CHECK(articulationEngine.enqueueCommand(cmd));
        articulationEngine.renderInterleavedStereo(output.data(), 1024);
    }

    // Five six-note chords consume 30 slots. The sixth must fail atomically
    // rather than publish a partial chord; after rendering, all slots recycle.
    AudioEngineCore strumEngine;
    auto makeStrum = [] {
        EngineCommand cmd = EngineCommand::makeEmpty(CmdType::STRUM_CHORD);
        cmd.noteCount = 6;
        cmd.notes[0] = 40; cmd.notes[1] = 45; cmd.notes[2] = 50;
        cmd.notes[3] = 55; cmd.notes[4] = 59; cmd.notes[5] = 64;
        cmd.f2 = 0.28f;
        return cmd;
    };
    for (int i = 0; i < 5; ++i) CHECK(strumEngine.enqueueCommand(makeStrum()));
    CHECK(!strumEngine.enqueueCommand(makeStrum()));
    strumEngine.renderInterleavedStereo(output.data(), 4096);
    CHECK(strumEngine.enqueueCommand(makeStrum()));
    strumEngine.renderInterleavedStereo(output.data(), 4096);
    return 0;
}