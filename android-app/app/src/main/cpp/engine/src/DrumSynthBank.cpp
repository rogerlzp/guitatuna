#include "DrumSynthBank.h"
#include <algorithm>
#include <cmath>

namespace guitatuna::engine {

namespace {
constexpr double kPi = 3.14159265358979323846;

void applyBandPass(std::vector<float>& buf, double freqHz, double q, int32_t sr) {
    if (freqHz >= sr * 0.45) return;
    const double w0 = 2.0 * kPi * freqHz / sr;
    const double alpha = std::sin(w0) / (2.0 * q);
    const double cosw = std::cos(w0);
    const double a0 = 1.0 + alpha;
    const float b0 = static_cast<float>(alpha / a0);
    const float b2 = -b0;
    const float a1 = static_cast<float>((-2.0 * cosw) / a0);
    const float a2 = static_cast<float>((1.0 - alpha) / a0);
    float z1 = 0.0f, z2 = 0.0f;
    for (float& x : buf) {
        const float y = b0 * x + z1;
        z1 = -a1 * y + z2;
        z2 = b2 * x - a2 * y;
        x = y;
    }
}

void applyHighPass(std::vector<float>& buf, double freqHz, double q, int32_t sr) {
    if (freqHz >= sr * 0.45) return;
    const double w0 = 2.0 * kPi * freqHz / sr;
    const double alpha = std::sin(w0) / (2.0 * q);
    const double cosw = std::cos(w0);
    const double a0 = 1.0 + alpha;
    const float b0 = static_cast<float>((1.0 + cosw) * 0.5 / a0);
    const float b1 = static_cast<float>(-(1.0 + cosw) / a0);
    const float b2 = b0;
    const float a1 = static_cast<float>((-2.0 * cosw) / a0);
    const float a2 = static_cast<float>((1.0 - alpha) / a0);
    float z1 = 0.0f, z2 = 0.0f;
    for (float& x : buf) {
        const float y = b0 * x + z1;
        z1 = b1 * x - a1 * y + z2;
        z2 = b2 * x - a2 * y;
        x = y;
    }
}
} // namespace

void DrumSynthBank::prepare(int32_t sampleRate) {
    const int32_t sr = sampleRate > 0 ? sampleRate : kDefaultSampleRate;

    // KICK
    {
        const int32_t len = static_cast<int32_t>(sr * 0.18);
        auto& out = buffers_[static_cast<size_t>(DrumPieceId::KICK)];
        out.resize(len);
        double phase = 0.0, clickLp = 0.0;
        for (int32_t i = 0; i < len; ++i) {
            const double t = static_cast<double>(i) / sr;
            const double instFreq = 54.0 + 135.0 * std::exp(-t * 36.0);
            phase += (2.0 * kPi * instFreq) / sr;
            const double sub = std::exp(-t * 16.0) * std::sin(phase) * 0.56;
            const double punch = std::exp(-t * 45.0) * std::sin(2.0 * kPi * 185.0 * t) * 0.25;
            const double rawTap = std::exp(-t * 120.0) * std::sin(2.0 * kPi * 360.0 * t) * 0.18;
            clickLp += 0.25 * (rawTap - clickLp);
            const double att = (i < 28) ? (i / 28.0) : 1.0;
            out[i] = static_cast<float>((sub + punch + clickLp) * att);
        }
    }

    // SNARE
    {
        const int32_t len = static_cast<int32_t>(sr * 0.15);
        auto& wire = buffers_[static_cast<size_t>(DrumPieceId::SNARE)];
        wire.resize(len);
        uint64_t seed = 0x13579BDFULL;
        for (int32_t i = 0; i < len; ++i) {
            const double t = static_cast<double>(i) / sr;
            seed = seed * 6364136223846793005ULL + 1442695040888963407ULL;
            const double n = (static_cast<double>(seed >> 33) / 2147483647.0) * 2.0 - 1.0;
            wire[i] = static_cast<float>(std::exp(-t * 22.0) * n * 0.36);
        }
        applyBandPass(wire, 2150.0, 1.05, sr);
        double p1 = 0.0, p2 = 0.0;
        for (int32_t i = 0; i < len; ++i) {
            const double t = static_cast<double>(i) / sr;
            p1 += (2.0 * kPi * (188.0 + 48.0 * std::exp(-t * 44.0))) / sr;
            p2 += (2.0 * kPi * 332.0) / sr;
            const double shell = std::exp(-t * 25.0) * (0.28 * std::sin(p1) + 0.12 * std::sin(p2));
            const double att = (i < 24) ? (i / 24.0) : 1.0;
            wire[i] = static_cast<float>((shell + wire[i]) * att);
        }
    }

    // HIHAT
    {
        const int32_t len = static_cast<int32_t>(sr * 0.055);
        auto& hat = buffers_[static_cast<size_t>(DrumPieceId::HIHAT)];
        hat.resize(len);
        uint64_t seed = 0x2468ACE1ULL;
        for (int32_t i = 0; i < len; ++i) {
            const double t = static_cast<double>(i) / sr;
            seed = seed * 6364136223846793005ULL + 1442695040888963407ULL;
            const double air = ((static_cast<double>(seed >> 33) / 2147483647.0) * 2.0 - 1.0) * 0.58;
            const double shimmer = 0.22 * (std::sin(2.0 * kPi * 4480.0 * t) + std::sin(2.0 * kPi * 7120.0 * t));
            const double att = (i < 20) ? (i / 20.0) : 1.0;
            hat[i] = static_cast<float>(att * std::exp(-t * 60.0) * (air + shimmer) * 0.24);
        }
        applyHighPass(hat, 5800.0, 0.8, sr);
    }

    // RIM
    {
        const int32_t len = static_cast<int32_t>(sr * 0.055);
        auto& out = buffers_[static_cast<size_t>(DrumPieceId::RIM)];
        out.resize(len);
        for (int32_t i = 0; i < len; ++i) {
            const double t = static_cast<double>(i) / sr;
            const double att = (i < 18) ? (i / 18.0) : 1.0;
            const double wood = std::sin(2.0 * kPi * 860.0 * t) + 0.4 * std::sin(2.0 * kPi * 1490.0 * t);
            out[i] = static_cast<float>(att * std::exp(-t * 68.0) * wood * 0.30);
        }
    }

    // ACCENT & CLICK (Metronome woodblocks)
    for (int accent = 0; accent <= 1; ++accent) {
        const int32_t len = static_cast<int32_t>(sr * 0.068);
        auto& out = buffers_[static_cast<size_t>(accent ? DrumPieceId::ACCENT : DrumPieceId::CLICK)];
        out.resize(len);
        const double baseF = accent ? 1046.5 : 784.0;
        const double scale = accent ? 0.42 : 0.28;
        for (int32_t i = 0; i < len; ++i) {
            const double t = static_cast<double>(i) / sr;
            const double att = (i < 32) ? 0.5 * (1.0 - std::cos(kPi * i / 32.0)) : 1.0;
            const double env = std::exp(-t * 45.0);
            const double wood = std::sin(2.0 * kPi * baseF * t) +
                                0.22 * std::exp(-t * 90.0) * std::sin(2.0 * kPi * baseF * 2.42 * t);
            out[i] = static_cast<float>(att * env * wood * scale);
        }
    }

    // CHUCK (Guitar percussive mute slap)
    {
        const int32_t len = static_cast<int32_t>(sr * 0.075);
        auto& out = buffers_[static_cast<size_t>(DrumPieceId::CHUCK)];
        out.resize(len);
        uint64_t seed = 0x7A21B94CULL;
        for (int32_t i = 0; i < len; ++i) {
            const double t = static_cast<double>(i) / sr;
            seed = seed * 6364136223846793005ULL + 1442695040888963407ULL;
            const double noise = (static_cast<double>(seed >> 33) / 2147483647.0) * 2.0 - 1.0;
            const double woodBody = std::sin(2.0 * kPi * 185.0 * t) * std::exp(-t * 48.0) * 0.35;
            const double att = (i < 28) ? (i / 28.0) : 1.0;
            out[i] = static_cast<float>(att * (std::exp(-t * 58.0) * noise * 0.55 + woodBody) * 0.24);
        }
        applyBandPass(out, 1650.0, 0.85, sr);
    }

    // CHIME (Success lock chime)
    {
        const int32_t len = static_cast<int32_t>(sr * 0.36);
        auto& out = buffers_[static_cast<size_t>(DrumPieceId::CHIME)];
        out.resize(len);
        for (int32_t i = 0; i < len; ++i) {
            const double t = static_cast<double>(i) / sr;
            const double att = (i < 64) ? 0.5 * (1.0 - std::cos(kPi * i / 64.0)) : 1.0;
            const double env1 = std::exp(-t * 12.0);
            const double env2 = (t > 0.055) ? std::exp(-(t - 0.055) * 10.5) : 0.0;
            out[i] = static_cast<float>(att * (0.24 * env1 * std::sin(2 * kPi * 880.0 * t) +
                                                0.22 * env2 * std::sin(2 * kPi * 1318.5 * t)));
        }
    }
}

const std::vector<float>& DrumSynthBank::getBuffer(DrumPieceId piece) const noexcept {
    const size_t idx = static_cast<size_t>(piece);
    if (idx < buffers_.size() && !buffers_[idx].empty()) {
        return buffers_[idx];
    }
    return empty_;
}

void DrumPlaybackVoice::trigger(
    const std::vector<float>& pcm,
    float gain,
    float pan,
    int32_t startOffsetInBlock
) noexcept {
    if (pcm.empty()) {
        active_ = false;
        return;
    }
    buf_ = pcm.data();
    len_ = static_cast<int32_t>(pcm.size());
    cursor_ = 0;
    startOffset_ = std::max(0, startOffsetInBlock);
    const float clampedPan = std::clamp(pan, -1.0f, 1.0f);
    const double angle = kPi * 0.25 * (1.0 + static_cast<double>(clampedPan));
    gainL_ = static_cast<float>(std::cos(angle)) * gain;
    gainR_ = static_cast<float>(std::sin(angle)) * gain;
    active_ = true;
}

bool DrumPlaybackVoice::renderBlock(float* outL, float* outR, int32_t frameCount) noexcept {
    if (!active_ || !buf_) return false;
    const int32_t startIdx = std::min(startOffset_, frameCount);
    startOffset_ = 0;
    const int32_t avail = frameCount - startIdx;
    const int32_t rem = len_ - cursor_;
    const int32_t count = std::min(avail, rem);
    for (int32_t i = 0; i < count; ++i) {
        const float s = buf_[cursor_ + i];
        outL[startIdx + i] += s * gainL_;
        outR[startIdx + i] += s * gainR_;
    }
    cursor_ += count;
    if (cursor_ >= len_) {
        active_ = false;
        return false;
    }
    return true;
}

} // namespace guitatuna::engine
