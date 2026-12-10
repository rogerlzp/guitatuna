#pragma once

#include <array>
#include <atomic>
#include <cstddef>
#include <cstdint>

namespace guitatuna::engine {

// Producer writes this payload before publishReady(). After acquireReady(), the
// audio thread exclusively owns it and may mutate the delay rings while rendering.
// It deliberately contains no SampleZoneData pointer: sample-bank ownership is
// handled by W0-03, not smuggled into prepared state.
struct PreparedVoiceModeState {
    static constexpr int32_t kMaxDelayLine = 2048;
    std::array<float, kMaxDelayLine> ring{};
    int32_t intDelay{100};
    int32_t pos{0};
    float eta{0.0f};
    float lpAlpha{0.2f};
    float loopDecay{0.996f};
    float lpPrev{0.0f};
    float apX1{0.0f};
    float apY1{0.0f};
};

struct PreparedVoiceState {
    static constexpr int32_t kMaxTransientLen = 1024;
    PreparedVoiceModeState vertical{};
    PreparedVoiceModeState horizontal{};
    std::array<float, kMaxTransientLen> transient{};
    int32_t transientLen{0};
    int32_t sampleRate{48000};
    int32_t totalSamples{0};
    int32_t attackSamples{0};
    int32_t releaseSamples{0};
    double baseFreqHz{0.0};
    double toneWarmth{0.0};
    float gain{0.0f};
    float gainL{0.70710678f};
    float gainR{0.70710678f};
    float palmMuteDecay{1.0f};
    float sampleLpAlpha{0.0f};
    uint32_t rrSeed{0};
    uint8_t articulation{0};
    uint8_t flags{0};
};

// Fixed-capacity ownership-transfer pool. One non-RT producer and one RT
// consumer. No allocation, mutex, wait, or payload copy in the RT methods.
// The consumer scans a fixed number of slots, so acquisition is bounded.
template <std::size_t Capacity>
class PreparedVoicePool {
    static_assert(Capacity > 1, "PreparedVoicePool needs at least two slots");
    enum class State : uint8_t { Free, Building, Ready, RtOwned };

    struct Slot {
        std::atomic<State> state{State::Free};
        PreparedVoiceState payload{};
    };

public:
    PreparedVoicePool() = default;
    PreparedVoicePool(const PreparedVoicePool&) = delete;
    PreparedVoicePool& operator=(const PreparedVoicePool&) = delete;

    // Non-RT producer only. Returned memory remains exclusively producer-owned
    // until publishReady() succeeds.
    PreparedVoiceState* acquireForBuild(std::size_t* outIndex = nullptr) noexcept {
        for (std::size_t i = 0; i < Capacity; ++i) {
            State expected = State::Free;
            if (slots_[i].state.compare_exchange_strong(
                    expected, State::Building, std::memory_order_acquire,
                    std::memory_order_relaxed)) {
                if (outIndex) *outIndex = i;
                return &slots_[i].payload;
            }
        }
        return nullptr;
    }

    // Non-RT producer only. Release-publishes all payload writes.
    bool publishReady(std::size_t index) noexcept {
        if (index >= Capacity) return false;
        State expected = State::Building;
        return slots_[index].state.compare_exchange_strong(
            expected, State::Ready, std::memory_order_release,
            std::memory_order_relaxed);
    }

    // RT consumer only. Claim the exact slot associated with the command.
    PreparedVoiceState* acquireReadyAt(std::size_t index) noexcept {
        if (index >= Capacity) return nullptr;
        State expected = State::Ready;
        if (!slots_[index].state.compare_exchange_strong(
                expected, State::RtOwned, std::memory_order_acquire,
                std::memory_order_relaxed)) {
            return nullptr;
        }
        return &slots_[index].payload;
    }

    // Non-RT producer only. Cancel a build when command enqueue fails.
    bool cancelBuild(std::size_t index) noexcept {
        if (index >= Capacity) return false;
        State expected = State::Building;
        return slots_[index].state.compare_exchange_strong(
            expected, State::Free, std::memory_order_release,
            std::memory_order_relaxed);
    }

    // Non-RT producer only. Cancel a published item if its command cannot
    // be queued. This is safe only before the RT consumer claims the slot.
    bool cancelReady(std::size_t index) noexcept {
        if (index >= Capacity) return false;
        State expected = State::Ready;
        return slots_[index].state.compare_exchange_strong(
            expected, State::Free, std::memory_order_acq_rel,
            std::memory_order_relaxed);
    }

    // RT consumer only. Discard a ready item whose event became stale before
    // its scheduled sample offset. This never touches an RT-owned payload.
    bool discardReadyFromRealtime(std::size_t index) noexcept {
        if (index >= Capacity) return false;
        State expected = State::Ready;
        return slots_[index].state.compare_exchange_strong(
            expected, State::Free, std::memory_order_acq_rel,
            std::memory_order_relaxed);
    }

    // RT consumer only. Bounded scan; returned payload is exclusively RT-owned
    // (including mutable delay rings) until releaseFromRealtime().
    PreparedVoiceState* acquireReady(std::size_t* outIndex = nullptr) noexcept {
        for (std::size_t i = 0; i < Capacity; ++i) {
            State expected = State::Ready;
            if (slots_[i].state.compare_exchange_strong(
                    expected, State::RtOwned, std::memory_order_acquire,
                    std::memory_order_relaxed)) {
                if (outIndex) *outIndex = i;
                return &slots_[i].payload;
            }
        }
        return nullptr;
    }

    // RT consumer only. Producer may reuse the slot after this release.
    bool releaseFromRealtime(std::size_t index) noexcept {
        if (index >= Capacity) return false;
        State expected = State::RtOwned;
        return slots_[index].state.compare_exchange_strong(
            expected, State::Free, std::memory_order_release,
            std::memory_order_relaxed);
    }

    static constexpr std::size_t capacity() noexcept { return Capacity; }

private:
    std::array<Slot, Capacity> slots_{};
};

} // namespace guitatuna::engine
