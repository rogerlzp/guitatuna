#include "PreparedVoiceState.h"
#include <atomic>
#include <chrono>
#include <cstdio>
#include <cassert>
#include <cstddef>
#include <cstdint>
#include <thread>

using guitatuna::engine::PreparedVoicePool;

namespace {
void testSingleThreadOwnershipAndExhaustion() {
    PreparedVoicePool<4> pool;
    std::size_t producerIndex = 99;
    auto* state = pool.acquireForBuild(&producerIndex);
    assert(state != nullptr);
    assert(producerIndex < pool.capacity());
    state->sampleRate = 44100;
    state->baseFreqHz = 440.0;
    state->vertical.ring[17] = 0.25f;
    assert(pool.publishReady(producerIndex));

    std::size_t consumerIndex = 99;
    const auto* consumed = pool.acquireReady(&consumerIndex);
    assert(consumed != nullptr);
    assert(consumerIndex == producerIndex);
    assert(consumed->sampleRate == 44100);
    assert(consumed->baseFreqHz == 440.0);
    assert(consumed->vertical.ring[17] == 0.25f);
    assert(pool.releaseFromRealtime(consumerIndex));

    auto* rebuilt = pool.acquireForBuild(&producerIndex);
    assert(rebuilt != nullptr);
    rebuilt->sampleRate = 48000;
    assert(pool.publishReady(producerIndex));
    consumed = pool.acquireReady(&consumerIndex);
    assert(consumed != nullptr);
    assert(consumed->sampleRate == 48000);
    assert(pool.releaseFromRealtime(consumerIndex));

    std::size_t held[4]{};
    for (int i = 0; i < 4; ++i) {
        auto* p = pool.acquireForBuild(&held[i]);
        assert(p != nullptr);
        assert(pool.publishReady(held[i]));
    }
    assert(pool.acquireForBuild() == nullptr);
    for (int i = 0; i < 4; ++i) {
        std::size_t idx = 99;
        assert(pool.acquireReady(&idx) != nullptr);
        assert(pool.releaseFromRealtime(idx));
    }
    std::size_t reusableIndex = 99;
    assert(pool.acquireForBuild(&reusableIndex) != nullptr);
    // Return the final test slot through the normal ownership protocol.
    assert(pool.publishReady(reusableIndex));
    std::size_t finalIndex = 99;
    assert(pool.acquireReady(&finalIndex) != nullptr);
    assert(pool.releaseFromRealtime(finalIndex));
}

// Exercise release/acquire publication across real producer/consumer threads.
// The payload sequence and checksum detect stale, torn, or prematurely reused
// slots; the pool contract intentionally remains SPSC.
void testConcurrentPublication() {
    constexpr uint64_t kIterations = 100000;
    PreparedVoicePool<8> pool;
    std::atomic<bool> producerDone{false};
    std::atomic<uint64_t> consumedCount{0};
    std::atomic<uint64_t> publishedCount{0};
    std::atomic<bool> timedOut{false};
    std::atomic<uint64_t> checksum{0};
    const auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(10);
    std::array<std::atomic<uint8_t>, kIterations + 1> seen{};

    std::thread producer([&] {
        for (uint64_t seq = 1; seq <= kIterations && !timedOut.load(std::memory_order_relaxed);) {
            if (std::chrono::steady_clock::now() >= deadline) {
                timedOut.store(true, std::memory_order_relaxed);
                break;
            }
            std::size_t index = 0;
            auto* payload = pool.acquireForBuild(&index);
            if (!payload) {
                std::this_thread::yield();
                continue;
            }
            payload->rrSeed = static_cast<uint32_t>(seq);
            payload->sampleRate = static_cast<int32_t>(seq % 48000u) + 8000;
            payload->baseFreqHz = static_cast<double>(seq) * 0.25;
            payload->vertical.ring[0] = static_cast<float>(seq);
            payload->horizontal.ring[17] = static_cast<float>(seq ^ 0x5a5aU);
            assert(pool.publishReady(index));
            publishedCount.fetch_add(1, std::memory_order_relaxed);
            ++seq;
        }
        producerDone.store(true, std::memory_order_release);
    });

    std::thread consumer([&] {
        while (consumedCount.load(std::memory_order_relaxed) < kIterations &&
               !timedOut.load(std::memory_order_relaxed)) {
            if (std::chrono::steady_clock::now() >= deadline) {
                timedOut.store(true, std::memory_order_relaxed);
                break;
            }
            std::size_t index = 0;
            const auto* payload = pool.acquireReady(&index);
            if (!payload) {
                if (producerDone.load(std::memory_order_acquire) &&
                    consumedCount.load(std::memory_order_relaxed) == kIterations) break;
                std::this_thread::yield();
                continue;
            }
            const uint64_t seq = payload->rrSeed;
            assert(seq >= 1 && seq <= kIterations);
            assert(seen[seq].exchange(1, std::memory_order_relaxed) == 0);
            assert(payload->sampleRate == static_cast<int32_t>(seq % 48000u) + 8000);
            assert(payload->baseFreqHz == static_cast<double>(seq) * 0.25);
            assert(payload->vertical.ring[0] == static_cast<float>(seq));
            assert(payload->horizontal.ring[17] == static_cast<float>(seq ^ 0x5a5aU));
            checksum.fetch_add(seq, std::memory_order_relaxed);
            assert(pool.releaseFromRealtime(index));
            consumedCount.fetch_add(1, std::memory_order_relaxed);
        }
    });

    producer.join();
    consumer.join();
    if (timedOut.load(std::memory_order_relaxed)) {
        std::fprintf(stderr,
            "[FAIL] PreparedVoicePool timed out: published=%llu consumed=%llu/%llu\\n",
            static_cast<unsigned long long>(publishedCount.load(std::memory_order_relaxed)),
            static_cast<unsigned long long>(consumedCount.load(std::memory_order_relaxed)),
            static_cast<unsigned long long>(kIterations));
    }
    assert(!timedOut.load(std::memory_order_relaxed));
    assert(publishedCount.load(std::memory_order_relaxed) == kIterations);
    assert(consumedCount.load(std::memory_order_relaxed) == kIterations);
    assert(checksum.load(std::memory_order_relaxed) ==
           (kIterations * (kIterations + 1)) / 2);
    for (uint64_t seq = 1; seq <= kIterations; ++seq) {
        assert(seen[seq].load(std::memory_order_relaxed) == 1);
    }
}
} // namespace

int main() {
    testSingleThreadOwnershipAndExhaustion();
    testConcurrentPublication();
    return 0;
}
