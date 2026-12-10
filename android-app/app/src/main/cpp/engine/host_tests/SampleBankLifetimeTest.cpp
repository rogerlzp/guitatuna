#include "AudioEngineCore.h"
#include "RealtimeGuard.h"

#include <array>
#include <atomic>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <thread>
#include <vector>

using namespace guitatuna::engine;

#define CHECK(condition) do { if (!(condition)) { \
    std::fprintf(stderr, "[FAIL] %s:%d: %s\\n", __FILE__, __LINE__, #condition); \
    std::abort(); \
} } while (false)

namespace {
void testLeaseSurvivesRepeatedHotSwap() {
    SampleBank bank;
    std::vector<float> oldPcm(512, 0.25f);
    std::vector<float> newPcm(512, -0.5f);
    CHECK(bank.registerPcmZone(60, oldPcm.data(), static_cast<int32_t>(oldPcm.size()),
                               48000, INSTR_NYLON_GUITAR));
    SampleZoneHandle held = bank.acquireZone(60.0, INSTR_NYLON_GUITAR, 100, 0, 0, 2.5);
    CHECK(held);
    CHECK(held.zone->pcmMono[17] == 0.25f);
    CHECK(bank.activeLeaseCount() == 1);

    for (int i = 0; i < 64; ++i) {
        const auto& pcm = (i & 1) ? oldPcm : newPcm;
        CHECK(bank.registerPcmZone(60, pcm.data(), static_cast<int32_t>(pcm.size()),
                                   48000, INSTR_NYLON_GUITAR));
        bank.reclaimRetired();
        CHECK(held.zone->pcmMono[17] == 0.25f);
    }
    CHECK(bank.retiredStorageCountForTest() > 0);
    CHECK(bank.activeLeaseCount() == 1);

    bank.releaseReadLeaseFromRealtime(held.storage);
    held = {};
    CHECK(bank.activeLeaseCount() == 0);
    bank.reclaimRetired();
    CHECK(bank.retiredStorageCountForTest() == 0);
}

void testEngineVoicePinsZoneAcrossClear() {
    AudioEngineCore engine;
    std::vector<float> pcm(24000, 0.2f);
    CHECK(engine.registerWavZone(60, pcm.data(), static_cast<int32_t>(pcm.size()), 48000));
    EngineCommand note = EngineCommand::makeEmpty(CmdType::PLUCK_NOTE);
    note.f0 = 261.6256f;
    note.f1 = 0.25f;
    note.f2 = 0.38f;
    note.channel = 3;
    CHECK(engine.enqueueCommand(note));

    std::array<float, 128 * 2> block{};
    resetRealtimeAllocCount();
    engine.renderInterleavedStereo(block.data(), 128);
    CHECK(getRealtimeAllocCount() == 0);
    CHECK(engine.sampleBankLeaseCountForTest() >= 1);

    engine.clearSampleBank();
    CHECK(engine.loadedZoneCount() == 0);
    resetRealtimeAllocCount();
    engine.renderInterleavedStereo(block.data(), 128);
    CHECK(getRealtimeAllocCount() == 0);
    // The old snapshot remains leased while the active voice still reads PCM.
    CHECK(engine.sampleBankLeaseCountForTest() >= 1);

    std::vector<float> tail(16000 * 2);
    resetRealtimeAllocCount();
    engine.renderInterleavedStereo(tail.data(), 16000);
    CHECK(getRealtimeAllocCount() == 0);
    CHECK(engine.sampleBankLeaseCountForTest() == 0);
}

void testDrumVoicePinsZoneAcrossClear() {
    SampleBank bank;
    std::vector<float> pcm(2048, 0.15f);
    CHECK(bank.registerPcmZone(static_cast<uint8_t>(DrumPieceId::SNARE), pcm.data(),
                               static_cast<int32_t>(pcm.size()), 48000, INSTR_PERCUSSION));
    SampleZoneHandle handle = bank.acquireZone(
        static_cast<double>(DrumPieceId::SNARE), INSTR_PERCUSSION, 100, 0, 0, 0.4);
    CHECK(handle);
    DrumPlaybackVoice voice;
    voice.trigger(handle.zone->pcmMono, DrumPieceId::SNARE, 0.8f, 0.0f, 0, handle.storage);
    handle = {};
    bank.clear();
    CHECK(bank.activeLeaseCount() == 1);
    std::array<float, 256> left{};
    std::array<float, 256> right{};
    while (voice.isActive()) voice.renderBlock(left.data(), right.data(), 256);
    SampleBankStorage* lease = voice.detachSampleStorageLease();
    CHECK(lease != nullptr);
    bank.releaseReadLeaseFromRealtime(lease);
    CHECK(bank.activeLeaseCount() == 0);
    bank.reclaimRetired();
    CHECK(bank.retiredStorageCountForTest() == 0);
}

void testConcurrentLookupAndPublication() {
    SampleBank bank;
    std::vector<float> pcmA(256, 0.125f);
    std::vector<float> pcmB(256, -0.375f);
    CHECK(bank.registerPcmZone(64, pcmA.data(), static_cast<int32_t>(pcmA.size()),
                               48000, INSTR_NYLON_GUITAR));
    std::atomic<bool> done{false};
    std::atomic<uint64_t> reads{0};
    std::atomic<bool> invalidSample{false};

    std::thread reader([&] {
        while (!done.load(std::memory_order_acquire)) {
            SampleZoneHandle handle = bank.acquireZone(
                64.0, INSTR_NYLON_GUITAR, 96, 0, 0, 2.5);
            if (handle) {
                const float value = handle.zone->pcmMono[31];
                if (value != 0.125f && value != -0.375f) {
                    invalidSample.store(true, std::memory_order_relaxed);
                }
                reads.fetch_add(1, std::memory_order_relaxed);
                bank.releaseReadLeaseFromRealtime(handle.storage);
            }
        }
    });

    // Ensure the reader has actually pinned and inspected the initial snapshot
    // before the writer starts replacing it.
    while (reads.load(std::memory_order_acquire) == 0) std::this_thread::yield();

    for (int i = 0; i < 4000; ++i) {
        const auto& pcm = (i & 1) ? pcmA : pcmB;
        CHECK(bank.registerPcmZone(64, pcm.data(), static_cast<int32_t>(pcm.size()),
                                   48000, INSTR_NYLON_GUITAR));
        if ((i % 7) == 0) bank.reclaimRetired();
    }
    done.store(true, std::memory_order_release);
    reader.join();
    bank.reclaimRetired();
    CHECK(reads.load(std::memory_order_relaxed) > 0);
    CHECK(!invalidSample.load(std::memory_order_relaxed));
    CHECK(bank.activeLeaseCount() == 0);
    CHECK(bank.retiredStorageCountForTest() == 0);
}
} // namespace

int main() {
    testLeaseSurvivesRepeatedHotSwap();
    testEngineVoicePinsZoneAcrossClear();
    testDrumVoicePinsZoneAcrossClear();
    testConcurrentLookupAndPublication();
    return 0;
}
