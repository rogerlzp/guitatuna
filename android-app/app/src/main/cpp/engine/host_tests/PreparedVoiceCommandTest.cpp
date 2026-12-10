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
bool enqueuePreparedBatch(AudioEngineCore& engine) {
    for (int i = 0; i < static_cast<int>(kPreparedVoicePoolCapacity); ++i) {
        EngineCommand cmd = EngineCommand::makeEmpty(CmdType::PLUCK_NOTE);
        cmd.flags = CMD_FLAG_EXACT_PITCH;
        cmd.f0 = 180.0f + static_cast<float>(i) * 7.0f;
        cmd.f1 = 0.06f;
        cmd.f2 = 0.38f;
        cmd.channel = static_cast<uint8_t>(i % 6 + 1);
        CHECK(engine.enqueueCommand(cmd));
    }
    EngineCommand overflow = EngineCommand::makeEmpty(CmdType::PLUCK_NOTE);
    overflow.flags = CMD_FLAG_EXACT_PITCH;
    overflow.f0 = 440.0f;
    overflow.f1 = 0.06f;
    overflow.f2 = 0.38f;
    CHECK(!engine.enqueueCommand(overflow));
    return true;
}
} // namespace

int main() {
    AudioEngineCore engine;
    CHECK(enqueuePreparedBatch(engine));
    std::array<float, 4096 * 2> output{};
    engine.renderInterleavedStereo(output.data(), 4096);
    CHECK(enqueuePreparedBatch(engine));
    engine.renderInterleavedStereo(output.data(), 4096);
    return 0;
}