#include "MixingBus.h"
#include <algorithm>
#include <cmath>

namespace guitatuna::engine {

namespace {
constexpr double kPi = 3.14159265358979323846;
}

void BiquadFilter::setPeakingEq(double freqHz, double q, double gainDb, double sampleRate) noexcept {
    if (freqHz >= sampleRate * 0.45) return;
    const double a = std::pow(10.0, gainDb / 40.0);
    const double w0 = 2.0 * kPi * freqHz / sampleRate;
    const double alpha = std::sin(w0) / (2.0 * q);
    const double cosw = std::cos(w0);
    const double a0 = 1.0 + alpha / a;
    b0 = static_cast<float>((1.0 + alpha * a) / a0);
    b1 = static_cast<float>((-2.0 * cosw) / a0);
    b2 = static_cast<float>((1.0 - alpha * a) / a0);
    a1 = static_cast<float>((-2.0 * cosw) / a0);
    a2 = static_cast<float>((1.0 - alpha / a) / a0);
}

void BiquadFilter::setHighPass(double freqHz, double q, double sampleRate) noexcept {
    if (freqHz >= sampleRate * 0.45) return;
    const double w0 = 2.0 * kPi * freqHz / sampleRate;
    const double alpha = std::sin(w0) / (2.0 * q);
    const double cosw = std::cos(w0);
    const double a0 = 1.0 + alpha;
    b0 = static_cast<float>((1.0 + cosw) * 0.5 / a0);
    b1 = static_cast<float>(-(1.0 + cosw) / a0);
    b2 = b0;
    a1 = static_cast<float>((-2.0 * cosw) / a0);
    a2 = static_cast<float>((1.0 - alpha) / a0);
}

void MixingBus::prepare(int32_t sampleRate) {
    sampleRate_ = sampleRate > 0 ? sampleRate : kDefaultSampleRate;
    const double sr = static_cast<double>(sampleRate_);

    // Guitar bus 95Hz HPF + 8-modal Dreadnought body resonance cascade
    gtrHpfL_.setHighPass(95.0, 0.707, sr);
    gtrHpfR_.setHighPass(95.0, 0.707, sr);
    struct ModalSpec { double freq, q, gainDb; };
    static constexpr ModalSpec kBodyModes[8] = {
        {98.0, 2.4, 3.2},
        {196.0, 2.2, 2.8},
        {390.0, 2.6, 1.4},
        {515.0, 2.8, 1.1},
        {700.0, 1.6, -2.6},
        {1380.0, 2.0, 1.3},
        {2750.0, 1.8, 1.6},
        {4500.0, 1.4, 1.2}
    };
    for (size_t m = 0; m < 8; ++m) {
        gtrBodyL_[m].setPeakingEq(kBodyModes[m].freq, kBodyModes[m].q, kBodyModes[m].gainDb, sr);
        gtrBodyR_[m].setPeakingEq(kBodyModes[m].freq, kBodyModes[m].q, kBodyModes[m].gainDb, sr);
    }

    bassLpCoeff_ = static_cast<float>(1.0 - std::exp(-2.0 * kPi * 150.0 / sr));
    excHpCoeff_ = static_cast<float>(1.0 / (1.0 + 2.0 * kPi * 165.0 / sr));
    excLpCoeff_ = static_cast<float>(1.0 - std::exp(-2.0 * kPi * 460.0 / sr));
    spkHpCoeff_ = static_cast<float>(1.0 / (1.0 + 2.0 * kPi * 75.0 / sr));

    compAttack_ = static_cast<float>(1.0 - std::exp(-1.0 / (0.008 * sr)));
    compRelease_ = static_cast<float>(1.0 - std::exp(-1.0 / (0.120 * sr)));

    static constexpr int32_t kBasePrimes[4] = {1129, 1487, 1933, 2411};
    for (size_t c = 0; c < 4; ++c) {
        fdnLengths_[c] = std::max<int32_t>(64, (kBasePrimes[c] * sampleRate_) / 48000);
        fdnBuffers_[c].assign(fdnLengths_[c], 0.0f);
        fdnPos_[c] = 0;
        fdnDamp_[c] = 0.0f;
    }

    resetState();
}

void MixingBus::resetState() noexcept {
    gtrHpfL_.reset();
    gtrHpfR_.reset();
    for (size_t m = 0; m < 8; ++m) {
        gtrBodyL_[m].reset();
        gtrBodyR_[m].reset();
    }
    lp1State_ = lp2State_ = excHpState_ = excHpPrevIn_ = excLpState_ = 0.0f;
    spkHpStateL_ = spkHpPrevL_ = spkHpStateR_ = spkHpPrevR_ = 0.0f;
    for (size_t c = 0; c < 4; ++c) {
        std::fill(fdnBuffers_[c].begin(), fdnBuffers_[c].end(), 0.0f);
        fdnPos_[c] = 0;
        fdnDamp_[c] = 0.0f;
    }
    compEnv_ = 0.0f;
}

bool MixingBus::isTailQuiet() const noexcept {
    const float energy = std::abs(fdnDamp_[0]) + std::abs(fdnDamp_[1]) +
                         std::abs(fdnDamp_[2]) + std::abs(fdnDamp_[3]);
    return energy < 2e-5f && compEnv_ < 1e-4f;
}

float MixingBus::smoothMasterLimit(float x) noexcept {
    const float ax = std::abs(x);
    if (ax <= 0.72f) return x;
    const float compressed = 0.72f + 0.265f * std::tanh((ax - 0.72f) / 0.265f);
    return (x >= 0.0f) ? compressed : -compressed;
}

void MixingBus::processGuitarBus(float* gtrL, float* gtrR, int32_t frameCount, bool applyHpf) noexcept {
    if (frameCount <= 0) return;
    for (int32_t i = 0; i < frameCount; ++i) {
        const float dryL = applyHpf ? gtrHpfL_.process(gtrL[i]) : gtrL[i];
        const float dryR = applyHpf ? gtrHpfR_.process(gtrR[i]) : gtrR[i];
        float wetL = dryL;
        float wetR = dryR;
        for (size_t m = 0; m < 8; ++m) {
            wetL = gtrBodyL_[m].process(wetL);
            wetR = gtrBodyR_[m].process(wetR);
        }
        if (realGuitarSamplesActive_) {
            gtrL[i] = (0.68f * dryL + 0.32f * (wetL * 0.68f));
            gtrR[i] = (0.68f * dryR + 0.32f * (wetR * 0.68f));
        } else {
            gtrL[i] = wetL * 0.68f;
            gtrR[i] = wetR * 0.68f;
        }
    }
}

void MixingBus::processMasterBus(float* mixL, float* mixR, int32_t frameCount) noexcept {
    if (frameCount <= 0) return;
    const bool spkMode = speakerOptEnabled_;
    constexpr float headroom = 0.68f;
    constexpr float fdnFeedback = 0.34f;
    constexpr float dampAlpha = 0.30f;
    const float wetGain = spkMode ? 0.14f : 0.18f;

    for (int32_t i = 0; i < frameCount; ++i) {
        float dryL = mixL[i] * headroom;
        float dryR = mixR[i] * headroom;

        if (spkMode) {
            const float mono = 0.5f * (dryL + dryR);
            lp1State_ += bassLpCoeff_ * (mono - lp1State_);
            lp2State_ += bassLpCoeff_ * (lp1State_ - lp2State_);

            const float driven = std::tanh(lp2State_ * 2.4f) + 0.35f * lp2State_ * lp2State_;
            const float hp = excHpCoeff_ * (excHpState_ + driven - excHpPrevIn_);
            excHpPrevIn_ = driven;
            excHpState_ = hp;
            excLpState_ += excLpCoeff_ * (hp - excLpState_);

            const float spkL = spkHpCoeff_ * (spkHpStateL_ + dryL - spkHpPrevL_);
            spkHpPrevL_ = dryL;
            spkHpStateL_ = spkL;

            const float spkR = spkHpCoeff_ * (spkHpStateR_ + dryR - spkHpPrevR_);
            spkHpPrevR_ = dryR;
            spkHpStateR_ = spkR;

            const float harmonicLift = excLpState_ * 0.28f;
            dryL = spkL + harmonicLift;
            dryR = spkR + harmonicLift;
        }

        const float d0 = fdnBuffers_[0][fdnPos_[0]];
        const float d1 = fdnBuffers_[1][fdnPos_[1]];
        const float d2 = fdnBuffers_[2][fdnPos_[2]];
        const float d3 = fdnBuffers_[3][fdnPos_[3]];

        fdnDamp_[0] += dampAlpha * (d0 - fdnDamp_[0]);
        fdnDamp_[1] += dampAlpha * (d1 - fdnDamp_[1]);
        fdnDamp_[2] += dampAlpha * (d2 - fdnDamp_[2]);
        fdnDamp_[3] += dampAlpha * (d3 - fdnDamp_[3]);

        const float x0 = fdnDamp_[0], x1 = fdnDamp_[1], x2 = fdnDamp_[2], x3 = fdnDamp_[3];
        const float h0 = 0.5f * (x0 + x1 + x2 + x3);
        const float h1 = 0.5f * (x0 - x1 + x2 - x3);
        const float h2 = 0.5f * (x0 + x1 - x2 - x3);
        const float h3 = 0.5f * (x0 - x1 - x2 + x3);

        fdnBuffers_[0][fdnPos_[0]] = dryL * 0.65f + dryR * 0.35f + h0 * fdnFeedback;
        fdnBuffers_[1][fdnPos_[1]] = dryR * 0.65f + dryL * 0.35f + h1 * fdnFeedback;
        fdnBuffers_[2][fdnPos_[2]] = dryL * 0.50f - dryR * 0.25f + h2 * fdnFeedback;
        fdnBuffers_[3][fdnPos_[3]] = dryR * 0.50f - dryL * 0.25f + h3 * fdnFeedback;

        for (size_t c = 0; c < 4; ++c) {
            int32_t p = fdnPos_[c] + 1;
            if (p >= fdnLengths_[c]) p = 0;
            fdnPos_[c] = p;
        }

        const float wetL = (x0 + x2) * wetGain;
        const float wetR = (x1 + x3) * wetGain;

        float sumL = dryL + wetL;
        float sumR = dryR + wetR;

        const float peak = std::max(std::abs(sumL), std::abs(sumR));
        const float coeff = (peak > compEnv_) ? compAttack_ : compRelease_;
        compEnv_ += coeff * (peak - compEnv_);

        const float compGain = (compEnv_ > 0.52f)
                                   ? ((0.52f + (compEnv_ - 0.52f) / 2.5f) / compEnv_) * 1.12f
                                   : 1.12f;

        sumL *= compGain;
        sumR *= compGain;

        mixL[i] = smoothMasterLimit(sumL);
        mixR[i] = smoothMasterLimit(sumR);
    }
}

} // namespace guitatuna::engine
