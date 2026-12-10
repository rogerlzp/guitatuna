#include "SampleBank.h"

#include <array>
#include <cmath>
#include <cstdint>
#include <iostream>

using namespace guitatuna::engine;

int main() {
    SampleBank bank;
    std::array<float, 64> pcm{};
    for (std::size_t i = 0; i < pcm.size(); ++i) {
        pcm[i] = 0.25f * std::sin(static_cast<float>(i) * 0.17f);
    }

    if (!bank.registerPcmZone(60, pcm.data(), static_cast<int32_t>(pcm.size()),
                              48000, INSTR_NYLON_GUITAR, 0, 0, 0, 0, 1)) {
        std::cerr << "failed to register sample zone\n";
        return 1;
    }

    bank.reclaimRetired(48000ULL * 11ULL, 0, 48000, 3);
    if (bank.retiredStorageCountForDiagnostics() != 0) {
        std::cerr << "initial empty storage was not reclaimed\n";
        return 2;
    }

    const SampleZoneData* oldZone = bank.findZone(
        60.0, INSTR_NYLON_GUITAR, 96, 0, 0, 2.5);
    if (!oldZone || oldZone->pcmMono.size() != pcm.size()) {
        std::cerr << "sample lookup failed before swap\n";
        return 3;
    }

    bank.clear(0, 10);
    if (bank.retiredStorageCountForDiagnostics() != 1) {
        std::cerr << "old sample storage was not retired\n";
        return 4;
    }

    // Active voices must pin the retired snapshot beyond both grace conditions.
    bank.reclaimRetired(48000ULL * 11ULL, 1, 48000, 12);
    if (bank.retiredStorageCountForDiagnostics() != 1) {
        std::cerr << "retired storage reclaimed while a voice is active\n";
        return 5;
    }
    if (std::abs(oldZone->pcmMono[17] - pcm[17]) > 1e-7f) {
        std::cerr << "old voice sample data changed during bank retirement\n";
        return 6;
    }

    bank.reclaimRetired(48000ULL * 11ULL, 0, 48000, 12);
    if (bank.retiredStorageCountForDiagnostics() != 0) {
        std::cerr << "retired storage was not reclaimed after quiescence\n";
        return 7;
    }

    std::cout << "SampleBankLifetimeSuite passed\n";
    return 0;
}
