#include "RealtimeGuard.h"
#include <atomic>
#include <cstdlib>
#include <new>

namespace {
std::atomic<uint64_t> g_rtAllocCounter{0};
}

namespace guitatuna::engine {

uint64_t getRealtimeAllocCount() noexcept {
    return g_rtAllocCounter.load(std::memory_order_relaxed);
}

void resetRealtimeAllocCount() noexcept {
    g_rtAllocCounter.store(0, std::memory_order_relaxed);
}

} // namespace guitatuna::engine

void* operator new(std::size_t size) {
    if (guitatuna::engine::g_inRealtimeAudioCallback) {
        g_rtAllocCounter.fetch_add(1, std::memory_order_relaxed);
    }
    if (void* ptr = std::malloc(size == 0 ? 1 : size)) {
        return ptr;
    }
    throw std::bad_alloc();
}

void* operator new[](std::size_t size) {
    return ::operator new(size);
}

void* operator new(std::size_t size, const std::nothrow_t&) noexcept {
    if (guitatuna::engine::g_inRealtimeAudioCallback) {
        g_rtAllocCounter.fetch_add(1, std::memory_order_relaxed);
    }
    return std::malloc(size == 0 ? 1 : size);
}

void* operator new[](std::size_t size, const std::nothrow_t& nt) noexcept {
    return ::operator new(size, nt);
}

void operator delete(void* ptr) noexcept {
    std::free(ptr);
}

void operator delete[](void* ptr) noexcept {
    std::free(ptr);
}

void operator delete(void* ptr, std::size_t) noexcept {
    std::free(ptr);
}

void operator delete[](void* ptr, std::size_t) noexcept {
    std::free(ptr);
}
