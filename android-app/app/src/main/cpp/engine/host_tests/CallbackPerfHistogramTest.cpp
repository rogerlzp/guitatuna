#include "CallbackPerfHistogram.h"
#include <cstdio>

#define CHECK(expr) \
    do { \
        if (!(expr)) { \
            std::fprintf(stderr, "[FAIL] %s:%d: CHECK(%s) failed\n", \
                         __FILE__, __LINE__, #expr); \
            return 1; \
        } \
    } while (0)

using guitatuna::engine::CallbackPerfHistogram;

int main() {
    // 1. Bin index edge cases
    CHECK(CallbackPerfHistogram::binIndex(-10) == 0);
    CHECK(CallbackPerfHistogram::binIndex(0) == 0);
    CHECK(CallbackPerfHistogram::binIndex(49) == 0);
    CHECK(CallbackPerfHistogram::binIndex(50) == 1);
    CHECK(CallbackPerfHistogram::binIndex(1599) == 31);
    CHECK(CallbackPerfHistogram::binIndex(1600) == 32);
    CHECK(CallbackPerfHistogram::binIndex(4799) == 47);
    CHECK(CallbackPerfHistogram::binIndex(4800) == 48);
    CHECK(CallbackPerfHistogram::binIndex(19799) == 62);
    CHECK(CallbackPerfHistogram::binIndex(19800) == 63);
    CHECK(CallbackPerfHistogram::binIndex(50000) == 63);

    // 2. P99.9 convergence and deadline exceedance tracking (10,000 callbacks, period = 2000 us)
    CallbackPerfHistogram hist;
    constexpr int64_t kPeriodUs = 2000;
    for (int i = 0; i < 9984; ++i) {
        hist.record(420, kPeriodUs); // <= 50% (<= 1000 us)
    }
    for (int i = 0; i < 5; ++i) {
        hist.record(1150, kPeriodUs); // > 50%, <= 80% (cumulative 9989)
    }
    for (int i = 0; i < 7; ++i) {
        hist.record(1750, kPeriodUs); // > 80%, <= 100% (9990th sample is here -> [1600, 1800))
    }
    for (int i = 0; i < 4; ++i) {
        hist.record(3100, kPeriodUs); // > 100% (deadline miss)
    }

    const auto snap = hist.snapshot();
    CHECK(snap.count == 10000);
    CHECK(snap.maxUs == 3100);
    CHECK(snap.avgUs < 500);
    // 9990th sorted sample sits inside the [1600, 1800) us bucket (upper bound 1800 us)
    CHECK(snap.p999Us >= 1750 && snap.p999Us <= 1800);
    CHECK(snap.over50Pct == 16);
    CHECK(snap.over80Pct == 11);
    CHECK(snap.over100Pct == 4);

    // 3. Reset clears all metrics
    hist.reset();
    const auto cleared = hist.snapshot();
    CHECK(cleared.count == 0);
    CHECK(cleared.avgUs == 0);
    CHECK(cleared.maxUs == 0);
    CHECK(cleared.p999Us == 0);
    CHECK(cleared.over50Pct == 0);
    CHECK(cleared.over80Pct == 0);
    CHECK(cleared.over100Pct == 0);

    std::printf(
        "[PASS] W1-02 CallbackPerfHistogramTest: count=%lld avg=%lld p999=%lld max=%lld (>50=%lld >80=%lld >100=%lld)\n",
        static_cast<long long>(snap.count),
        static_cast<long long>(snap.avgUs),
        static_cast<long long>(snap.p999Us),
        static_cast<long long>(snap.maxUs),
        static_cast<long long>(snap.over50Pct),
        static_cast<long long>(snap.over80Pct),
        static_cast<long long>(snap.over100Pct)
    );
    return 0;
}
