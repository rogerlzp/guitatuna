#pragma once

#include <atomic>
#include <cstddef>

namespace guitatuna::engine {

/**
 * Single-Producer Single-Consumer lock-free ring buffer.
 * Capacity must be a power of two. Zero heap allocations.
 */
template <typename T, size_t Capacity>
class SpscRingBuffer {
    static_assert((Capacity & (Capacity - 1)) == 0 && Capacity > 1,
                  "Capacity must be a power of two > 1");

public:
    SpscRingBuffer() = default;

    bool push(const T& item) noexcept {
        const size_t w = writeIdx_.load(std::memory_order_relaxed);
        const size_t next = (w + 1) & (Capacity - 1);
        if (next == readIdx_.load(std::memory_order_acquire)) {
            return false;
        }
        buffer_[w] = item;
        writeIdx_.store(next, std::memory_order_release);
        return true;
    }

    bool pop(T& out) noexcept {
        const size_t r = readIdx_.load(std::memory_order_relaxed);
        if (r == writeIdx_.load(std::memory_order_acquire)) {
            return false;
        }
        out = buffer_[r];
        readIdx_.store((r + 1) & (Capacity - 1), std::memory_order_release);
        return true;
    }

    void clear() noexcept {
        readIdx_.store(writeIdx_.load(std::memory_order_acquire), std::memory_order_release);
    }

private:
    alignas(64) std::atomic<size_t> writeIdx_{0};
    alignas(64) std::atomic<size_t> readIdx_{0};
    T buffer_[Capacity]{};
};

} // namespace guitatuna::engine
