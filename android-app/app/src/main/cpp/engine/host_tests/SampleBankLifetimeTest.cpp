#include "SampleBank.h"

#include <array>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <iostream>
#include <thread>

using namespace guitatuna::engine;

namespace {
bool waitForRetiredCount(SampleBank& bank, int32_t expected, int32_t timeoutMs) {
    const auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(timeoutMs);
    while (std::chrono::steady_clock::now() < deadline) {
        if (bank.retiredStorageCountForDiagnostics() == expected) return true;
        std::this_thread::sleep_for(std::chrono::milliseconds(5));
    }
    return bank.retiredStorageCountForDiagnostics() == expected;
}
}

int main() {
    SampleBank bank;
    std::array<float, 128> pcm{};
    for (std::size_t i = 0; i < pcm.size(); ++i) {
        pcm[i] = 0.25f * std::sin(static_cast<float>(i) * 0.17f);
    }

    if (!bank.registerPcmZone(60, pcm.data(), static_cast<int32_t>(pcm.size()),
                              48000, INSTR_NYLON_GUITAR, 0, 0, 0, 0, 1)) {
        std::cerr << "failed to register sample zone\n";
        return 1;
    }

    SampleZoneLease held = bank.acquireZone(60.0, INSTR_NYLON_GUITAR, 96, 0, 0, 2.5);
    if (!held || held->pcmMono.size() != pcm.size()) {
        std::cerr << "leased sample lookup failed\n";
        return 2;
    }
    const SampleZoneData* oldZone = held.get();

    // A single swap followed by no further bank mutation must remain safe and
    // must eventually reclaim after the final persistent lease is released.
    bank.clear(0, 0);
    std::this_thread::sleep_for(std::chrono::milliseconds(80));
    if (bank.retiredStorageCountForDiagnostics() != 1) {
        std::cerr << "retired storage reclaimed while a voice lease remained\n";
        return 3;
    }
    if (std::abs(oldZone->pcmMono[17] - pcm[17]) > 1e-7f) {
        std::cerr << "leased PCM changed after bank publication\n";
        return 4;
    }
    held.reset();
    if (!waitForRetiredCount(bank, 0, 1000)) {
        std::cerr << "background reclaimer did not reclaim after final lease release\n";
        return 5;
    }

    // Race repeated publication/reclamation against real-time-style lookups.
    // Every returned lease must keep its immutable PCM readable until release.
    std::atomic<bool> stop{false};
    std::atomic<int32_t> readErrors{0};
    std::thread reader([&] {
        while (!stop.load(std::memory_order_acquire)) {
            SampleZoneLease lease = bank.acquireZone(60.0, INSTR_NYLON_GUITAR, 96, 0, 0, 2.5);
            if (lease) {
                const auto& samples = lease->pcmMono;
                if (samples.size() != pcm.size() || !std::isfinite(samples[17])) {
                    readErrors.fetch_add(1, std::memory_order_relaxed);
                }
                // Hold across a scheduling point to overlap with publication.
                std::this_thread::yield();
            }
        }
    });

    for (int32_t i = 0; i < 400; ++i) {
        if ((i % 7) == 0) {
            bank.clear(static_cast<uint64_t>(i), static_cast<uint64_t>(i));
        } else {
            for (std::size_t j = 0; j < pcm.size(); ++j) {
                pcm[j] = 0.20f + 0.001f * static_cast<float>((i + static_cast<int32_t>(j)) % 20);
            }
            if (!bank.registerPcmZone(60, pcm.data(), static_cast<int32_t>(pcm.size()),
                                      48000, INSTR_NYLON_GUITAR, 0, 0, 0, 0,
                                      static_cast<uint64_t>(i), static_cast<uint64_t>(i))) {
                readErrors.fetch_add(1, std::memory_order_relaxed);
            }
        }
    }
    stop.store(true, std::memory_order_release);
    reader.join();

    if (readErrors.load(std::memory_order_relaxed) != 0) {
        std::cerr << "concurrent lookup/publication observed invalid PCM\n";
        return 6;
    }
    if (!waitForRetiredCount(bank, 0, 1500)) {
        std::cerr << "retired snapshots did not drain after concurrent readers stopped\n";
        return 7;
    }

    std::cout << "SampleBankLifetimeSuite passed: lease pinning, single-swap eventual reclaim, concurrent lookup/publication\n";
    return 0;
}
