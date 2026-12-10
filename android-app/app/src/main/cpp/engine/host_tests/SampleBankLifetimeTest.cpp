#include "SampleBank.h"
#include "DrumSynthBank.h"
#include "WaveguideStringVoice.h"

#include <array>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <iostream>
#include <thread>
#include <utility>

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

    // Exercise the actual guitar voice owner: its PCM lease survives a bank
    // swap and is released automatically when the voice completes.
    {
        SampleBank voiceBank;
        std::vector<float> longPcm(12000, 0.15f);
        if (!voiceBank.registerPcmZone(60, longPcm.data(), static_cast<int32_t>(longPcm.size()),
                                       48000, INSTR_NYLON_GUITAR, 0, 0, 0, 0, 1)) return 8;
        SampleZoneLease voiceLease = voiceBank.acquireZone(
            60.0, INSTR_NYLON_GUITAR, 96, 0, 0, 2.5);
        if (!voiceLease) return 9;
        WaveguideStringVoice voice;
        voice.noteOn(261.6256, 0.20, 0.4f, 0.22f, 0.0f, 3, StemId::GUITAR,
                     ArticulationId::NONE, false, false, 48000, 0, 0,
                     std::move(voiceLease), 96);
        voiceBank.clear();
        // Repeated publications must not invalidate the first-generation lease.
        for (uint8_t note = 61; note <= 63; ++note) {
            if (!voiceBank.registerPcmZone(note, longPcm.data(), static_cast<int32_t>(longPcm.size()),
                                           48000, INSTR_NYLON_GUITAR, 0, 0, 0, 0, note)) return 10;
        }
        std::this_thread::sleep_for(std::chrono::milliseconds(80));
        if (voiceBank.retiredStorageCountForDiagnostics() != 1) return 11;
        std::array<float, 256> left{}, right{};
        while (voice.isActive()) {
            left.fill(0.0f);
            right.fill(0.0f);
            voice.renderBlock(left.data(), right.data(), static_cast<int32_t>(left.size()));
        }
        if (!waitForRetiredCount(voiceBank, 0, 1000)) return 13;
    }

    // A rejected voice-install path must not leak the lease it was handed.
    {
        SampleBank rejectBank;
        std::vector<float> rejectPcm(128, 0.1f);
        if (!rejectBank.registerPcmZone(60, rejectPcm.data(), static_cast<int32_t>(rejectPcm.size()),
                                        48000, INSTR_NYLON_GUITAR, 0, 0, 0, 0, 1)) return 12;
        SampleZoneLease rejectLease = rejectBank.acquireZone(
            60.0, INSTR_NYLON_GUITAR, 96, 0, 0, 2.5);
        if (!rejectLease) return 14;
        WaveguideStringVoice rejectedVoice;
        rejectedVoice.noteOn(261.6256, 0.1, 0.4f, 0.22f, 0.0f, 3, StemId::GUITAR,
                             ArticulationId::FRET_NOISE, false, false, 48000, 0, 0,
                             std::move(rejectLease), 96);
        if (rejectedVoice.isActive()) return 15;
        rejectBank.clear();
        if (!waitForRetiredCount(rejectBank, 0, 1000)) return 17;
    }

    // Percussion samples have a separate voice owner. Verify that its lease is
    // retained while DrumPlaybackVoice reads the vector and released at EOF.
    {
        SampleBank drumBank;
        std::vector<float> drumPcm(256, 0.2f);
        const auto piece = DrumPieceId::SNARE;
        if (!drumBank.registerPcmZone(static_cast<uint8_t>(piece), drumPcm.data(),
                                      static_cast<int32_t>(drumPcm.size()), 48000,
                                      INSTR_PERCUSSION, 0, 0, 0, 0, 1)) return 16;
        SampleZoneLease drumLease = drumBank.acquireZone(
            static_cast<double>(piece), INSTR_PERCUSSION, 100, 0, 0, 0.4);
        if (!drumLease) return 18;
        DrumPlaybackVoice voice;
        const std::vector<float>& leasedDrumPcm = drumLease->pcmMono;
        voice.trigger(leasedDrumPcm, piece, 0.8f, 0.0f, 0, std::move(drumLease));
        drumBank.clear();
        // Repeated bank generations must leave the playing percussion snapshot pinned.
        for (uint8_t note = 40; note <= 42; ++note) {
            if (!drumBank.registerPcmZone(note, drumPcm.data(), static_cast<int32_t>(drumPcm.size()),
                                          48000, INSTR_PERCUSSION, 0, 0, 0, 0, note)) return 19;
        }
        std::this_thread::sleep_for(std::chrono::milliseconds(80));
        if (drumBank.retiredStorageCountForDiagnostics() != 1) return 20;
        std::array<float, 64> left{}, right{};
        while (voice.isActive()) {
            left.fill(0.0f);
            right.fill(0.0f);
            voice.renderBlock(left.data(), right.data(), static_cast<int32_t>(left.size()));
        }
        if (!waitForRetiredCount(drumBank, 0, 1000)) return 21;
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
                                      48000, INSTR_NYLON_GUITAR, 0, 0, 0,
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
