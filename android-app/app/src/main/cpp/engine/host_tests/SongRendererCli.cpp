#include "AudioEngineCore.h"
#include "RealtimeGuard.h"
#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

using namespace guitatuna::engine;

namespace {

bool readBinaryFile(const std::string& path, std::vector<uint8_t>& out) {
    FILE* f = std::fopen(path.c_str(), "rb");
    if (!f) return false;
    std::fseek(f, 0, SEEK_END);
    const long sz = std::ftell(f);
    std::fseek(f, 0, SEEK_SET);
    if (sz <= 0) {
        std::fclose(f);
        return false;
    }
    out.resize(static_cast<size_t>(sz));
    const size_t n = std::fread(out.data(), 1, out.size(), f);
    std::fclose(f);
    return n == out.size();
}

bool writeWavStereoPcm16(const std::string& path, const std::vector<float>& interleavedLR, int32_t sampleRate) {
    FILE* f = std::fopen(path.c_str(), "wb");
    if (!f) return false;
    const uint32_t frames = static_cast<uint32_t>(interleavedLR.size() / 2);
    const uint32_t dataBytes = frames * 4;
    const uint32_t riffSize = 36 + dataBytes;

    auto writeU32 = [&](uint32_t v) { std::fwrite(&v, 4, 1, f); };
    auto writeU16 = [&](uint16_t v) { std::fwrite(&v, 2, 1, f); };

    std::fwrite("RIFF", 1, 4, f);
    writeU32(riffSize);
    std::fwrite("WAVE", 1, 4, f);
    std::fwrite("fmt ", 1, 4, f);
    writeU32(16);
    writeU16(1);
    writeU16(2);
    writeU32(static_cast<uint32_t>(sampleRate));
    writeU32(static_cast<uint32_t>(sampleRate) * 4);
    writeU16(4);
    writeU16(16);
    std::fwrite("data", 1, 4, f);
    writeU32(dataBytes);

    std::vector<int16_t> pcm(interleavedLR.size());
    for (size_t i = 0; i < interleavedLR.size(); ++i) {
        const double s = std::clamp(static_cast<double>(interleavedLR[i]), -1.0, 1.0);
        pcm[i] = static_cast<int16_t>(std::llround(s * 32767.0));
    }
    std::fwrite(pcm.data(), sizeof(int16_t), pcm.size(), f);
    std::fclose(f);
    return true;
}

} // namespace

int main(int argc, char** argv) {
    std::string gpl1Path;
    std::string gbankPath;
    std::string outWavPath;
    std::string metricsJsonPath;
    bool speakerOpt = false;
    bool impulseTest = false;
    bool bypassDynamics = false;
    double masterTrimDb = 0.0;
    int32_t timbreMode = static_cast<int32_t>(TIMBRE_AUTO);
    int32_t muteMask = 0;
    double seconds = 0.0;
    int32_t sampleRate = kDefaultSampleRate;

    for (int i = 1; i + 1 < argc; ++i) {
        const std::string arg = argv[i];
        if (arg == "--gpl1") gpl1Path = argv[++i];
        else if (arg == "--gbank") gbankPath = argv[++i];
        else if (arg == "--out-wav") outWavPath = argv[++i];
        else if (arg == "--metrics-json") metricsJsonPath = argv[++i];
        else if (arg == "--speaker") speakerOpt = (std::atoi(argv[++i]) != 0);
        else if (arg == "--timbre") timbreMode = std::clamp(std::atoi(argv[++i]), 0, 2);
        else if (arg == "--mute-mask") muteMask = std::clamp(std::atoi(argv[++i]), 0, 15);
        else if (arg == "--seconds") seconds = std::atof(argv[++i]);
        else if (arg == "--sample-rate") sampleRate = std::clamp(std::atoi(argv[++i]), 16000, 96000);
        else if (arg == "--impulse-test") impulseTest = (std::atoi(argv[++i]) != 0);
        else if (arg == "--bypass-dynamics") bypassDynamics = (std::atoi(argv[++i]) != 0);
        else if (arg == "--master-trim-db") masterTrimDb = std::atof(argv[++i]);
    }

    if (outWavPath.empty() || (!impulseTest && gpl1Path.empty())) {
        std::fprintf(stderr, "Usage: guitar_song_renderer [--gpl1 <plan.gpl1> | --impulse-test 1] --out-wav <out.wav> [--gbank <gbank>] [--speaker 0|1] [--timbre 0|1|2] [--mute-mask 0..15] [--seconds S] [--bypass-dynamics 0|1] [--master-trim-db DB] [--metrics-json <metrics.json>]\n");
        return 2;
    }

    if (std::abs(masterTrimDb) > 1e-4) {
        std::fprintf(stderr, "[warn] --master-trim-db=%.3f ignored until C2b lands\n", masterTrimDb);
    }

    Gpl1Header hdr{};
    std::vector<uint8_t> gplBytes;
    double targetSec = (seconds > 0.1) ? seconds : 1.0;

    if (!impulseTest) {
        if (!readBinaryFile(gpl1Path, gplBytes) || gplBytes.size() < sizeof(Gpl1Header)) {
            std::fprintf(stderr, "Failed to read valid GPL1 file: %s\n", gpl1Path.c_str());
            return 3;
        }
        std::memcpy(&hdr, gplBytes.data(), sizeof(Gpl1Header));
        if (hdr.magic != kGpl1Magic || hdr.version != 1) {
            std::fprintf(stderr, "Invalid GPL1 header in: %s\n", gpl1Path.c_str());
            return 4;
        }
        const double bpm = static_cast<double>(std::clamp<uint16_t>(hdr.bpm, 40, 240));
        const double ppq = static_cast<double>(hdr.ppq > 0 ? hdr.ppq : kDefaultPpq);
        const double songSec = static_cast<double>(hdr.totalTicks) * 60.0 / (bpm * ppq);
        targetSec = (seconds > 0.1) ? std::min(seconds, songSec) : songSec;
    }

    AudioEngineCore engine;
    engine.prepare(sampleRate);
    engine.setSpeakerOptimization(speakerOpt);
    engine.setGuitarTimbreMode(static_cast<uint8_t>(timbreMode));
    engine.setDynamicsBypassForTest(bypassDynamics);

    if (!gbankPath.empty()) {
        std::vector<uint8_t> gbankBytes;
        if (!readBinaryFile(gbankPath, gbankBytes) || !engine.loadGbankV1(gbankBytes.data(), gbankBytes.size())) {
            std::fprintf(stderr, "Failed to load .gbank file: %s\n", gbankPath.c_str());
            return 5;
        }
    }

    if (!impulseTest) {
        const int32_t totalBars = std::max<int32_t>(1, static_cast<int32_t>(hdr.totalBars));
        if (!engine.loadPlaybackPlanGpl1(gplBytes.data(), gplBytes.size(), 1, totalBars, 1.0, 0, static_cast<uint8_t>(muteMask))) {
            std::fprintf(stderr, "Failed to load GPL1 plan into AudioEngineCore\n");
            return 6;
        }
    }

    const int32_t totalFrames = std::max<int32_t>(sampleRate, static_cast<int32_t>(std::llround(targetSec * sampleRate)));
    std::vector<float> out(static_cast<size_t>(totalFrames) * 2, 0.0f);

    constexpr int32_t kBlock = 256;
    resetRealtimeAllocCount();
    const auto t0 = std::chrono::steady_clock::now();
    if (impulseTest) {
        const float amp = bypassDynamics ? 0.25f : 0.01f;
        engine.renderGuitarBusImpulseResponse(out.data(), totalFrames, amp);
    } else {
        for (int32_t off = 0; off < totalFrames; off += kBlock) {
            const int32_t chunk = std::min(kBlock, totalFrames - off);
            engine.renderInterleavedStereo(out.data() + static_cast<size_t>(off) * 2, chunk);
        }
    }
    const auto t1 = std::chrono::steady_clock::now();
    const uint64_t allocs = getRealtimeAllocCount();

    float peak = 0.0f;
    double sumSq = 0.0;
    uint64_t clipped = 0;
    uint64_t nanCount = 0;
    for (float s : out) {
        if (std::isnan(s) || std::isinf(s)) {
            ++nanCount;
            continue;
        }
        const float a = std::abs(s);
        peak = std::max(peak, a);
        if (a >= 0.999f) ++clipped;
        sumSq += static_cast<double>(s) * static_cast<double>(s);
    }
    const double rms = std::sqrt(sumSq / std::max<size_t>(1, out.size()));
    const double renderMs = std::chrono::duration<double, std::milli>(t1 - t0).count();
    const double xRealtime = (static_cast<double>(totalFrames) / sampleRate * 1000.0) / std::max(0.01, renderMs);

    if (!writeWavStereoPcm16(outWavPath, out, sampleRate)) {
        std::fprintf(stderr, "Failed to write WAV: %s\n", outWavPath.c_str());
        return 7;
    }

    if (!metricsJsonPath.empty()) {
        FILE* jf = std::fopen(metricsJsonPath.c_str(), "w");
        if (jf) {
            std::fprintf(
                jf,
                "{\n"
                "  \"sample_rate\": %d,\n"
                "  \"total_frames\": %d,\n"
                "  \"duration_sec\": %.4f,\n"
                "  \"bpm\": %u,\n"
                "  \"total_bars\": %u,\n"
                "  \"event_count\": %u,\n"
                "  \"speaker_opt\": %s,\n"
                "  \"timbre_mode\": %d,\n"
                "  \"mute_mask\": %d,\n"
                "  \"loaded_zones\": %d,\n"
                "  \"real_samples_active\": %s,\n"
                "  \"realtime_allocs\": %llu,\n"
                "  \"nan_count\": %llu,\n"
                "  \"clipped_samples\": %llu,\n"
                "  \"peak\": %.6f,\n"
                "  \"rms\": %.6f,\n"
                "  \"render_ms\": %.3f,\n"
                "  \"x_realtime\": %.2f\n"
                "}\n",
                sampleRate,
                totalFrames,
                static_cast<double>(totalFrames) / sampleRate,
                hdr.bpm,
                hdr.totalBars,
                hdr.eventCount,
                speakerOpt ? "true" : "false",
                timbreMode,
                muteMask,
                engine.loadedZoneCount(),
                engine.isRealSamplesActiveSnapshot() ? "true" : "false",
                static_cast<unsigned long long>(allocs),
                static_cast<unsigned long long>(nanCount),
                static_cast<unsigned long long>(clipped),
                peak,
                rms,
                renderMs,
                xRealtime
            );
            std::fclose(jf);
        }
    }

    return (allocs == 0 && nanCount == 0) ? 0 : 8;
}
