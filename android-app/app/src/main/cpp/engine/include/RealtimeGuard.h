#pragma once

#include <cstdint>

namespace guitatuna::engine {

#ifdef GUITAR_ENGINE_TEST_ALLOC_GUARD

extern thread_local bool g_inRealtimeAudioCallback;
uint64_t getRealtimeAllocCount() noexcept;
void resetRealtimeAllocCount() noexcept;

class RealtimeCallbackScope {
public:
    RealtimeCallbackScope() noexcept : prev_(g_inRealtimeAudioCallback) {
        g_inRealtimeAudioCallback = true;
    }
    ~RealtimeCallbackScope() noexcept {
        g_inRealtimeAudioCallback = prev_;
    }
    RealtimeCallbackScope(const RealtimeCallbackScope&) = delete;
    RealtimeCallbackScope& operator=(const RealtimeCallbackScope&) = delete;

private:
    bool prev_;
};

#else

class RealtimeCallbackScope {
public:
    RealtimeCallbackScope() noexcept = default;
    ~RealtimeCallbackScope() noexcept = default;
};

#endif

} // namespace guitatuna::engine
