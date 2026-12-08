#pragma once

#include <algorithm>
#include <array>
#include <atomic>
#include <cstdint>
#include <cstring>

namespace guitatuna::engine {

// Lock-free single-producer multi-consumer speaker reference ring (~682ms @ 48kHz).
// Uses atomic uint32_t sample slots + atomic uint64_t write cursor with wrap-guard verification
// so non-RT consumers never read torn snapshots or race on IEEE-754 float storage.
class SpeakerReferenceRing {
public:
    static constexpr int32_t kRingSize = 32768;
    static constexpr int32_t kRingMask = kRingSize - 1;
    static constexpr uint64_t kWrapGuard = 4096;

    static_assert((kRingSize & kRingMask) == 0, "kRingSize must be power of two");
    static_assert(kWrapGuard <= static_cast<uint64_t>(kRingSize / 4), "kWrapGuard must leave safe headroom");
    static_assert(std::atomic<uint32_t>::is_always_lock_free,
                  "32-bit atomic sample slot must be lock-free on target ABI");
    static_assert(std::atomic<uint64_t>::is_always_lock_free,
                  "64-bit atomic write index must be lock-free on target ABI");

    SpeakerReferenceRing() noexcept {
        reset();
    }

    void reset() noexcept {
        for (auto& slot : ringBits_) {
            slot.store(0u, std::memory_order_relaxed);
        }
        writeIndex_.store(0u, std::memory_order_release);
    }

    void writeStereoDownmix(const float* interleavedStereo, int32_t numFrames) noexcept {
        if (!interleavedStereo || numFrames <= 0) {
            return;
        }
        int32_t offset = 0;
        while (offset < numFrames) {
            const int32_t chunk = std::min(numFrames - offset, static_cast<int32_t>(kWrapGuard));
            const uint64_t w = writeIndex_.load(std::memory_order_relaxed);
            for (int32_t i = 0; i < chunk; ++i) {
                const int32_t frameIdx = offset + i;
                const float mono = 0.5f * (interleavedStereo[frameIdx * 2] + interleavedStereo[frameIdx * 2 + 1]);
                ringBits_[(w + static_cast<uint64_t>(i)) & static_cast<uint64_t>(kRingMask)]
                    .store(floatToBits(mono), std::memory_order_relaxed);
            }
            writeIndex_.store(w + static_cast<uint64_t>(chunk), std::memory_order_release);
            offset += chunk;
        }
    }

    void writeMono(const float* monoSamples, int32_t numFrames) noexcept {
        if (!monoSamples || numFrames <= 0) {
            return;
        }
        int32_t offset = 0;
        while (offset < numFrames) {
            const int32_t chunk = std::min(numFrames - offset, static_cast<int32_t>(kWrapGuard));
            const uint64_t w = writeIndex_.load(std::memory_order_relaxed);
            for (int32_t i = 0; i < chunk; ++i) {
                ringBits_[(w + static_cast<uint64_t>(i)) & static_cast<uint64_t>(kRingMask)]
                    .store(floatToBits(monoSamples[offset + i]), std::memory_order_relaxed);
            }
            writeIndex_.store(w + static_cast<uint64_t>(chunk), std::memory_order_release);
            offset += chunk;
        }
    }

    int32_t readRecentMono(float* outBuf, int32_t maxFrames) const noexcept {
        if (!outBuf || maxFrames <= 0) {
            return 0;
        }
        for (int attempt = 0; attempt < 4; ++attempt) {
            const uint64_t w1 = writeIndex_.load(std::memory_order_acquire);
            if (w1 == 0) {
                return 0;
            }
            const int32_t maxSafe = static_cast<int32_t>(
                std::min<uint64_t>(w1, static_cast<uint64_t>(kRingSize / 2)));
            const int32_t count = std::min(maxFrames, maxSafe);
            if (count <= 0) {
                return 0;
            }
            const uint64_t startIdx = w1 - static_cast<uint64_t>(count);
            for (int32_t i = 0; i < count; ++i) {
                const uint32_t bits =
                    ringBits_[(startIdx + static_cast<uint64_t>(i)) & static_cast<uint64_t>(kRingMask)]
                        .load(std::memory_order_relaxed);
                outBuf[i] = bitsToFloat(bits);
            }
            std::atomic_thread_fence(std::memory_order_acquire);
            const uint64_t w2 = writeIndex_.load(std::memory_order_acquire);
            if (w2 >= w1 && (w2 - startIdx) <= static_cast<uint64_t>(kRingSize - kWrapGuard)) {
                return count;
            }
        }
        std::fill_n(outBuf, maxFrames, 0.0f);
        return 0;
    }

    uint64_t writeIndex() const noexcept {
        return writeIndex_.load(std::memory_order_acquire);
    }

private:
    static inline uint32_t floatToBits(float v) noexcept {
        uint32_t bits = 0;
        std::memcpy(&bits, &v, sizeof(bits));
        return bits;
    }

    static inline float bitsToFloat(uint32_t bits) noexcept {
        float v = 0.0f;
        std::memcpy(&v, &bits, sizeof(v));
        return v;
    }

    std::array<std::atomic<uint32_t>, kRingSize> ringBits_{};
    std::atomic<uint64_t> writeIndex_{0};
};

} // namespace guitatuna::engine
