#pragma once

#include <algorithm>
#include <array>
#include <atomic>
#include <cstddef>
#include <cstdint>

namespace guitatuna::engine {

struct CallbackPerfSnapshot {
    int64_t count{0};
    int64_t avgUs{0};
    int64_t maxUs{0};
    int64_t p999Us{0};
    int64_t over50Pct{0};
    int64_t over80Pct{0};
    int64_t over100Pct{0};
};

// Lock-free, heap-allocation-free 64-bin microsecond histogram for audio callback deadlines (W1-02).
class CallbackPerfHistogram {
public:
    static constexpr size_t kNumBins = 64;

    void record(int64_t elapsedUs, int64_t periodUs) noexcept {
        const int64_t safeUs = std::max<int64_t>(0, elapsedUs);
        count_.fetch_add(1, std::memory_order_relaxed);
        totalUs_.fetch_add(safeUs, std::memory_order_relaxed);

        int64_t prevMax = maxUs_.load(std::memory_order_relaxed);
        while (safeUs > prevMax &&
               !maxUs_.compare_exchange_weak(prevMax, safeUs, std::memory_order_relaxed)) {
        }

        bins_[binIndex(safeUs)].fetch_add(1, std::memory_order_relaxed);

        if (periodUs > 0) {
            if (safeUs * 100 > periodUs * 50) {
                over50Pct_.fetch_add(1, std::memory_order_relaxed);
            }
            if (safeUs * 100 > periodUs * 80) {
                over80Pct_.fetch_add(1, std::memory_order_relaxed);
            }
            if (safeUs > periodUs) {
                over100Pct_.fetch_add(1, std::memory_order_relaxed);
            }
        }
    }

    CallbackPerfSnapshot snapshot() const noexcept {
        CallbackPerfSnapshot out{};
        const int64_t cnt = count_.load(std::memory_order_relaxed);
        const int64_t tot = totalUs_.load(std::memory_order_relaxed);
        const int64_t mx = maxUs_.load(std::memory_order_relaxed);
        out.count = cnt;
        out.avgUs = (cnt > 0) ? (tot / cnt) : 0;
        out.maxUs = mx;
        out.over50Pct = over50Pct_.load(std::memory_order_relaxed);
        out.over80Pct = over80Pct_.load(std::memory_order_relaxed);
        out.over100Pct = over100Pct_.load(std::memory_order_relaxed);

        if (cnt > 0) {
            // ceil(cnt * 0.999) in integer arithmetic: (cnt * 999 + 999) / 1000
            const int64_t targetRank = std::max<int64_t>(1, (cnt * 999 + 999) / 1000);
            int64_t cum = 0;
            int64_t p999Upper = mx;
            for (size_t b = 0; b < kNumBins; ++b) {
                cum += bins_[b].load(std::memory_order_relaxed);
                if (cum >= targetRank) {
                    const int64_t ub = binUpperUs(b);
                    p999Upper = (ub > 0 && mx > 0) ? std::min(ub, mx) : mx;
                    break;
                }
            }
            out.p999Us = p999Upper;
        }
        return out;
    }

    void reset() noexcept {
        count_.store(0, std::memory_order_relaxed);
        totalUs_.store(0, std::memory_order_relaxed);
        maxUs_.store(0, std::memory_order_relaxed);
        over50Pct_.store(0, std::memory_order_relaxed);
        over80Pct_.store(0, std::memory_order_relaxed);
        over100Pct_.store(0, std::memory_order_relaxed);
        for (auto& b : bins_) {
            b.store(0, std::memory_order_relaxed);
        }
    }

    static size_t binIndex(int64_t us) noexcept {
        if (us < 0) return 0;
        if (us < 1600) {
            return static_cast<size_t>(us / 50); // 0..31 (50 us buckets)
        }
        if (us < 4800) {
            return 32 + static_cast<size_t>((us - 1600) / 200); // 32..47 (200 us buckets)
        }
        if (us < 19800) {
            return 48 + static_cast<size_t>((us - 4800) / 1000); // 48..62 (1000 us buckets)
        }
        return kNumBins - 1; // 63: >= 19800 us
    }

    static int64_t binUpperUs(size_t b) noexcept {
        if (b < 32) return static_cast<int64_t>((b + 1) * 50);
        if (b < 48) return 1600 + static_cast<int64_t>((b - 31) * 200);
        if (b < 63) return 4800 + static_cast<int64_t>((b - 47) * 1000);
        return -1; // unbounded top bin -> caller falls back to maxUs
    }

private:
    std::atomic<int64_t> count_{0};
    std::atomic<int64_t> totalUs_{0};
    std::atomic<int64_t> maxUs_{0};
    std::atomic<int64_t> over50Pct_{0};
    std::atomic<int64_t> over80Pct_{0};
    std::atomic<int64_t> over100Pct_{0};
    std::array<std::atomic<int64_t>, kNumBins> bins_{};
};

} // namespace guitatuna::engine
