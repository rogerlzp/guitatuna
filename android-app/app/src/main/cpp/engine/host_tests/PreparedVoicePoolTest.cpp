#include "PreparedVoiceState.h"
#include <cassert>
#include <cstddef>

using guitatuna::engine::PreparedVoicePool;

int main() {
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

    // A released slot can be rebuilt and republished.
    auto* rebuilt = pool.acquireForBuild(&producerIndex);
    assert(rebuilt != nullptr);
    rebuilt->sampleRate = 48000;
    assert(pool.publishReady(producerIndex));
    consumed = pool.acquireReady(&consumerIndex);
    assert(consumed != nullptr);
    assert(consumed->sampleRate == 48000);
    assert(pool.releaseFromRealtime(consumerIndex));

    // Exhaustion is explicit and non-blocking.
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
    assert(pool.acquireForBuild() != nullptr);
    return 0;
}
