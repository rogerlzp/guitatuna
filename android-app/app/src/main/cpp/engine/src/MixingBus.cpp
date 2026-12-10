#include "MixingBus.h"
#include <algorithm>
#include <cmath>
#include <cstring>

namespace guitatuna::engine {

namespace {
constexpr double kPi = 3.14159265358979323846;

// In-place radix-2 Cooley-Tukey complex FFT on N=1024 (zero heap allocations).
void fft1024(float* re, float* im, bool inverse) noexcept {
    constexpr int32_t N = MixingBus::kFftSize;

    // Bit-reversal permutation
    int32_t j = 0;
    for (int32_t i = 0; i < N; ++i) {
        if (i < j) {
            std::swap(re[i], re[j]);
            std::swap(im[i], im[j]);
        }
        int32_t m = N >> 1;
        while (m >= 1 && j >= m) {
            j -= m;
            m >>= 1;
        }
        j += m;
    }

    const double sign = inverse ? 1.0 : -1.0;
    for (int32_t len = 2; len <= N; len <<= 1) {
        const double ang = sign * 2.0 * kPi / static_cast<double>(len);
        const float wLenRe = static_cast<float>(std::cos(ang));
        const float wLenIm = static_cast<float>(std::sin(ang));
        const int32_t half = len >> 1;

        for (int32_t i = 0; i < N; i += len) {
            float wRe = 1.0f;
            float wIm = 0.0f;
            for (int32_t k = 0; k < half; ++k) {
                const int32_t i0 = i + k;
                const int32_t i1 = i0 + half;
                const float uRe = re[i0];
                const float uIm = im[i0];
                const float vRe = re[i1] * wRe - im[i1] * wIm;
                const float vIm = re[i1] * wIm + im[i1] * wRe;
                re[i0] = uRe + vRe;
                im[i0] = uIm + vIm;
                re[i1] = uRe - vRe;
                im[i1] = uIm - vIm;
                const float nextWRe = wRe * wLenRe - wIm * wLenIm;
                wIm = wRe * wLenIm + wIm * wLenRe;
                wRe = nextWRe;
            }
        }
    }

    if (inverse) {
        const float invN = 1.0f / static_cast<float>(N);
        for (int32_t i = 0; i < N; ++i) {
            re[i] *= invN;
            im[i] *= invN;
        }
    }
}

} // namespace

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

void BiquadFilter::setLowPass(double freqHz, double q, double sampleRate) noexcept {
    if (freqHz >= sampleRate * 0.45) return;
    const double w0 = 2.0 * kPi * freqHz / sampleRate;
    const double alpha = std::sin(w0) / (2.0 * q);
    const double cosw = std::cos(w0);
    const double a0 = 1.0 + alpha;
    b0 = static_cast<float>((1.0 - cosw) * 0.5 / a0);
    b1 = static_cast<float>((1.0 - cosw) / a0);
    b2 = b0;
    a1 = static_cast<float>((-2.0 * cosw) / a0);
    a2 = static_cast<float>((1.0 - alpha) / a0);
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

void BiquadFilter::setKWeightStage1(double sampleRate) noexcept {
    const double sr = sampleRate > 1000.0 ? sampleRate : 48000.0;
    constexpr double f0 = 1681.974450955533;
    constexpr double G = 3.999843853973347;
    constexpr double Q = 0.7071752369554196;
    const double K = std::tan(kPi * f0 / sr);
    const double Vh = std::pow(10.0, G / 20.0);
    const double Vb = std::pow(Vh, 0.4996667741545416);
    const double a0 = 1.0 + K / Q + K * K;
    b0 = static_cast<float>((Vh + Vb * K / Q + K * K) / a0);
    b1 = static_cast<float>(2.0 * (K * K - Vh) / a0);
    b2 = static_cast<float>((Vh - Vb * K / Q + K * K) / a0);
    a1 = static_cast<float>(2.0 * (K * K - 1.0) / a0);
    a2 = static_cast<float>((1.0 - K / Q + K * K) / a0);
}

void BiquadFilter::setKWeightStage2(double sampleRate) noexcept {
    const double sr = sampleRate > 1000.0 ? sampleRate : 48000.0;
    constexpr double f0 = 38.13547087602444;
    constexpr double Q = 0.5003270373238773;
    const double K = std::tan(kPi * f0 / sr);
    const double a0 = 1.0 + K / Q + K * K;
    b0 = 1.0f;
    b1 = -2.0f;
    b2 = 1.0f;
    a1 = static_cast<float>(2.0 * (K * K - 1.0) / a0);
    a2 = static_cast<float>((1.0 - K / Q + K * K) / a0);
}

void MixingBus::prepareBodyIrFft(double sampleRate) noexcept {
    // Synthesize a 1024-pt zero-latency Dreadnought wooden chamber IR with smooth onset ramp
    // (pure resonant wood reflections + XY mic decorrelation, zero delta impulse to prevent 512-sample comb slapback).
    struct TapMode { double freq; double decay; double amp; };
    static constexpr TapMode kModes[7] = {
        {118.0, 28.0, 0.14},   // Warm air Helmholtz T(1,1)
        {215.0, 34.0, 0.20},   // Spruce top plate resonance
        {392.0, 48.0, 0.18},   // Dipole bridge coupling
        {540.0, 62.0, 0.14},   // Back-plate sympathetic mode
        {1420.0, 95.0, 0.12},  // Upper bout wooden sparkle
        {2850.0, 140.0, 0.09}, // Pick-string presence reflection
        {4650.0, 185.0, 0.07}  // Satin high-end air
    };

    const int32_t onsetSamples = std::max<int32_t>(32, static_cast<int32_t>(sampleRate * 0.002));
    std::array<float, kIrLen> irL{};
    std::array<float, kIrLen> irR{};
    for (int32_t i = 0; i < kIrLen; ++i) {
        const double t = static_cast<double>(i) / sampleRate;
        const double fadeIn = (i < onsetSamples)
                                  ? 0.5 * (1.0 - std::cos(kPi * i / onsetSamples))
                                  : 1.0;
        const double fadeOut = (i >= kIrLen - 160)
                                   ? 0.5 * (1.0 + std::cos(kPi * (i - (kIrLen - 160)) / 160.0))
                                   : 1.0;
        const double win = fadeIn * fadeOut;
        double sumL = 0.0;
        double sumR = 0.0;

        for (size_t m = 0; m < 7; ++m) {
            const double env = std::exp(-t * kModes[m].decay);
            const double phL = 2.0 * kPi * kModes[m].freq * t + 0.35 * static_cast<double>(m);
            const double phR = phL + 0.42 * static_cast<double>(m + 1); // Wide XY mic phase decorrelation
            sumL += kModes[m].amp * env * std::sin(phL) * 0.11;
            sumR += kModes[m].amp * env * std::sin(phR) * 0.11;
        }
        // Soft diffused chamber early taps around 2.8ms and 5.6ms
        if (i >= static_cast<int32_t>(sampleRate * 0.0028) && i < static_cast<int32_t>(sampleRate * 0.0028) + 6) {
            sumL += 0.04;
            sumR -= 0.03;
        }
        if (i >= static_cast<int32_t>(sampleRate * 0.0056) && i < static_cast<int32_t>(sampleRate * 0.0056) + 8) {
            sumL -= 0.03;
            sumR += 0.04;
        }

        irL[i] = static_cast<float>(sumL * win);
        irR[i] = static_cast<float>(sumR * win);
    }

    // Energy normalize each channel to preserve consistent loudness
    auto normalizeIr = [](std::array<float, kIrLen>& ir) {
        double e = 0.0;
        for (float v : ir) e += static_cast<double>(v) * static_cast<double>(v);
        const double s = e > 1e-9 ? (1.0 / std::sqrt(e)) : 1.0;
        for (float& v : ir) v = static_cast<float>(v * s);
    };
    normalizeIr(irL);
    normalizeIr(irR);

    auto computePartition = [&](const float* halfIr, std::array<float, kFftSize>& outRe, std::array<float, kFftSize>& outIm) {
        std::fill(outRe.begin(), outRe.end(), 0.0f);
        std::fill(outIm.begin(), outIm.end(), 0.0f);
        for (int32_t i = 0; i < kPartLen; ++i) {
            outRe[i] = halfIr[i];
        }
        fft1024(outRe.data(), outIm.data(), false);
    };

    computePartition(irL.data(), irSpecLRe0_, irSpecLIm0_);
    computePartition(irL.data() + kPartLen, irSpecLRe1_, irSpecLIm1_);
    computePartition(irR.data(), irSpecRRe0_, irSpecRIm0_);
    computePartition(irR.data() + kPartLen, irSpecRRe1_, irSpecRIm1_);
}

void MixingBus::prepareElectricCabIrsFft(double sampleRate) noexcept {
    struct CabTapMode { double freq; double decay; double amp; };
    // American 2x12 open-back clean sparkle cab
    static constexpr CabTapMode kCleanModes[7] = {
        {126.0, 34.0, 0.22},
        {240.0, 44.0, 0.14},
        {430.0, 62.0, -0.07},
        {960.0, 74.0, 0.16},
        {2150.0, 108.0, 0.21},
        {3550.0, 145.0, 0.16},
        {5100.0, 195.0, 0.08}
    };
    // British 4x12 closed-back warm rock drive cab
    static constexpr CabTapMode kDriveModes[7] = {
        {106.0, 32.0, 0.25},
        {195.0, 42.0, 0.18},
        {740.0, 68.0, 0.21},
        {1480.0, 86.0, 0.17},
        {1960.0, 102.0, 0.23},
        {2980.0, 132.0, 0.18},
        {4150.0, 175.0, 0.08}
    };

    auto buildCabSet = [&](
        const CabTapMode (&modes)[7],
        double earlyTapMs,
        std::array<float, kFftSize>& outLRe0,
        std::array<float, kFftSize>& outLIm0,
        std::array<float, kFftSize>& outLRe1,
        std::array<float, kFftSize>& outLIm1,
        std::array<float, kFftSize>& outRRe0,
        std::array<float, kFftSize>& outRIm0,
        std::array<float, kFftSize>& outRRe1,
        std::array<float, kFftSize>& outRIm1
    ) {
        const int32_t onsetSamples = std::max<int32_t>(16, static_cast<int32_t>(sampleRate * 0.0006));
        std::array<float, kIrLen> irL{};
        std::array<float, kIrLen> irR{};
        const int32_t tapSample = std::clamp<int32_t>(
            static_cast<int32_t>(sampleRate * earlyTapMs), 8, kIrLen - 32
        );
        for (int32_t i = 0; i < kIrLen; ++i) {
            const double t = static_cast<double>(i) / sampleRate;
            const double fadeIn = (i < onsetSamples)
                ? 0.5 * (1.0 - std::cos(kPi * i / onsetSamples)) : 1.0;
            const double fadeOut = (i >= kIrLen - 160)
                ? 0.5 * (1.0 + std::cos(kPi * (i - (kIrLen - 160)) / 160.0)) : 1.0;
            const double win = fadeIn * fadeOut;
            double sumL = (i == 0) ? 0.24 : 0.0;
            double sumR = (i == 0) ? 0.22 : 0.0;
            for (size_t m = 0; m < 7; ++m) {
                const double env = std::exp(-t * modes[m].decay);
                const double phL = 2.0 * kPi * modes[m].freq * t + 0.22 * static_cast<double>(m);
                const double phR = phL + 0.31 * static_cast<double>(m + 1);
                sumL += modes[m].amp * env * std::cos(phL) * 0.14;
                sumR += modes[m].amp * env * std::cos(phR) * 0.14;
            }
            if (i >= tapSample && i < tapSample + 5) {
                sumL += 0.035;
                sumR -= 0.030;
            }
            irL[i] = static_cast<float>(sumL * win);
            irR[i] = static_cast<float>(sumR * win);
        }
        auto normalizeIr = [](std::array<float, kIrLen>& ir) {
            double e = 0.0;
            for (float v : ir) e += static_cast<double>(v) * static_cast<double>(v);
            const double s = e > 1e-9 ? (1.0 / std::sqrt(e)) : 1.0;
            for (float& v : ir) v = static_cast<float>(v * s);
        };
        normalizeIr(irL);
        normalizeIr(irR);

        auto computePartition = [&](const float* halfIr, std::array<float, kFftSize>& outRe, std::array<float, kFftSize>& outIm) {
            std::fill(outRe.begin(), outRe.end(), 0.0f);
            std::fill(outIm.begin(), outIm.end(), 0.0f);
            for (int32_t i = 0; i < kPartLen; ++i) outRe[i] = halfIr[i];
            fft1024(outRe.data(), outIm.data(), false);
        };
        computePartition(irL.data(), outLRe0, outLIm0);
        computePartition(irL.data() + kPartLen, outLRe1, outLIm1);
        computePartition(irR.data(), outRRe0, outRIm0);
        computePartition(irR.data() + kPartLen, outRRe1, outRIm1);
    };

    buildCabSet(
        kCleanModes, 0.0022,
        cabCleanIrSpecLRe0_, cabCleanIrSpecLIm0_, cabCleanIrSpecLRe1_, cabCleanIrSpecLIm1_,
        cabCleanIrSpecRRe0_, cabCleanIrSpecRIm0_, cabCleanIrSpecRRe1_, cabCleanIrSpecRIm1_
    );
    buildCabSet(
        kDriveModes, 0.0017,
        cabDriveIrSpecLRe0_, cabDriveIrSpecLIm0_, cabDriveIrSpecLRe1_, cabDriveIrSpecLIm1_,
        cabDriveIrSpecRRe0_, cabDriveIrSpecRIm0_, cabDriveIrSpecRRe1_, cabDriveIrSpecRIm1_
    );
}

void MixingBus::prepare(int32_t sampleRate) {
    sampleRate_ = sampleRate > 0 ? sampleRate : kDefaultSampleRate;
    const double sr = static_cast<double>(sampleRate_);

    // Guitar bus: 62Hz solo/full-band HPF / 55Hz comping HPF + gentle anti-mud strip + 720Hz mid carve
    gtrHpfL_.setHighPass(62.0, 0.707, sr);
    gtrHpfR_.setHighPass(62.0, 0.707, sr);
    gtrCompHpfL_.setHighPass(55.0, 0.707, sr);
    gtrCompHpfR_.setHighPass(55.0, 0.707, sr);
    gtrBoxCutL_.setPeakingEq(280.0, 1.6, -1.0, sr);
    gtrBoxCutR_.setPeakingEq(280.0, 1.6, -1.0, sr);
    gtrMidCarveL_.setPeakingEq(720.0, 1.1, -1.8, sr);
    gtrMidCarveR_.setPeakingEq(720.0, 1.1, -1.8, sr);
    gtrPresL_.setPeakingEq(3600.0, 0.85, 0.5, sr);
    gtrPresR_.setPeakingEq(3600.0, 0.85, 0.5, sr);
    gtrSideHpf_.setHighPass(300.0, 0.707, sr);
    struct ModalSpec { double freq, q, gainDb; };
    static constexpr ModalSpec kBodyModes[8] = {
        {98.0, 2.4, 1.2},
        {196.0, 2.2, 1.0},
        {390.0, 2.6, 1.1},
        {515.0, 2.8, 0.9},
        {700.0, 1.6, -2.4},
        {1380.0, 2.0, 1.3},
        {2750.0, 1.8, 1.8},
        {4800.0, 1.2, 1.6}
    };
    for (size_t m = 0; m < 8; ++m) {
        gtrBodyL_[m].setPeakingEq(kBodyModes[m].freq, kBodyModes[m].q, kBodyModes[m].gainDb, sr);
        gtrBodyR_[m].setPeakingEq(kBodyModes[m].freq, kBodyModes[m].q, kBodyModes[m].gainDb, sr);
    }

    // Lead vocal/melody strip (balanced presence so Lead sits +2..+4.5 dB over accompaniment without harshness)
    leadHpfL_.setHighPass(115.0, 0.707, sr);
    leadHpfR_.setHighPass(115.0, 0.707, sr);
    leadMudCutL_.setPeakingEq(280.0, 1.4, -1.4, sr);
    leadMudCutR_.setPeakingEq(280.0, 1.4, -1.4, sr);
    leadPresL_.setPeakingEq(2800.0, 1.1, 1.9, sr);
    leadPresR_.setPeakingEq(2800.0, 1.1, 1.9, sr);
    leadAirL_.setPeakingEq(6200.0, 0.9, 1.2, sr);
    leadAirR_.setPeakingEq(6200.0, 0.9, 1.2, sr);
    leadSideHpf_.setHighPass(650.0, 0.707, sr);

    // Zero-latency acoustic chamber gentle damping LPF (3.8 kHz warm wood reflections)
    chamberLpL_.setPeakingEq(3800.0, 0.7, -3.2, sr);
    chamberLpR_.setPeakingEq(3800.0, 0.7, -3.2, sr);

    // Bass tightener (34Hz sub cleanup + 240Hz boxiness carve + 820Hz finger pluck clarity)
    bassHpfL_.setHighPass(34.0, 0.707, sr);
    bassHpfR_.setHighPass(34.0, 0.707, sr);
    bassMudCutL_.setPeakingEq(240.0, 1.3, -2.4, sr);
    bassMudCutR_.setPeakingEq(240.0, 1.3, -2.4, sr);
    bassDefineL_.setPeakingEq(820.0, 1.2, 2.2, sr);
    bassDefineR_.setPeakingEq(820.0, 1.2, 2.2, sr);

    // Stereo reverb send HPF (220Hz keeps Kick & Bass completely dry and centered) + Speaker clarity shelf + 82Hz/55Hz HPF
    revHpfL_.setHighPass(220.0, 0.707, sr);
    revHpfR_.setHighPass(220.0, 0.707, sr);
    spkPresL_.setPeakingEq(3100.0, 0.80, 1.2, sr);
    spkPresR_.setPeakingEq(3100.0, 0.80, 1.2, sr);
    spkHpf1L_.setHighPass(82.0, 0.707, sr);
    spkHpf1R_.setHighPass(82.0, 0.707, sr);
    spkHpf2L_.setHighPass(55.0, 0.707, sr);
    spkHpf2R_.setHighPass(55.0, 0.707, sr);
    excHpf_.setHighPass(220.0, 0.707, sr);

    kRef1L_.setKWeightStage1(sr);
    kRef1R_.setKWeightStage1(sr);
    kOut1L_.setKWeightStage1(sr);
    kOut1R_.setKWeightStage1(sr);
    kRef2L_.setKWeightStage2(sr);
    kRef2R_.setKWeightStage2(sr);
    kOut2L_.setKWeightStage2(sr);
    kOut2R_.setKWeightStage2(sr);

    prepareBodyIrFft(sr);
    prepareElectricCabIrsFft(sr);

    cabHpfL_.setHighPass(82.0, 0.707, sr);
    cabHpfR_.setHighPass(82.0, 0.707, sr);
    cabMidPushL_.setPeakingEq(860.0, 0.9, 4.2, sr);
    cabMidPushR_.setPeakingEq(860.0, 0.9, 4.2, sr);
    cabDcL_.setHighPass(28.0, 0.707, sr);
    cabDcR_.setHighPass(28.0, 0.707, sr);
    cabCleanLpL_.setLowPass(5800.0, 0.75, sr);
    cabCleanLpR_.setLowPass(5800.0, 0.75, sr);
    cabDriveLpL_.setLowPass(4650.0, 0.80, sr);
    cabDriveLpR_.setLowPass(4650.0, 0.80, sr);

    bassLpCoeff_ = static_cast<float>(1.0 - std::exp(-2.0 * kPi * 170.0 / sr));
    excHpCoeff_ = static_cast<float>(1.0 / (1.0 + 2.0 * kPi * 200.0 / sr));
    excLpCoeff_ = static_cast<float>(1.0 - std::exp(-2.0 * kPi * 680.0 / sr));
    spkHpCoeff_ = static_cast<float>(1.0 / (1.0 + 2.0 * kPi * 165.0 / sr));
    spkLoudAlpha_ = static_cast<float>(1.0 - std::exp(-1.0 / (0.15 * sr)));
    spkServoStep_ = static_cast<float>(1.0 / (0.55 * sr));

    peakAttack_ = static_cast<float>(1.0 - std::exp(-1.0 / (0.0004 * sr)));
    peakRelease_ = static_cast<float>(1.0 - std::exp(-1.0 / (0.035 * sr)));
    compAttack_ = static_cast<float>(1.0 - std::exp(-1.0 / (0.010 * sr)));
    compRelease_ = static_cast<float>(1.0 - std::exp(-1.0 / (0.105 * sr)));
    masterTrimSmoothCoeff_ = static_cast<float>(1.0 - std::exp(-1.0 / (0.020 * sr)));
    limAtkCoeff_ = static_cast<float>(1.0 - std::exp(-1.0 / (0.00020 * sr)));
    limRelCoeff_ = static_cast<float>(1.0 - std::exp(-1.0 / (0.050 * sr)));

    // 4x polyphase FIR coefficients (phases +0.25, +0.50, +0.75 between tap k=5 and k=6)
    for (int32_t p = 0; p < 3; ++p) {
        const double frac = static_cast<double>(p + 1) * 0.25;
        double sumW = 0.0;
        for (int32_t k = 0; k < kOsTaps; ++k) {
            const double x = (5.0 + frac) - static_cast<double>(k);
            const double sinc = (std::abs(x) < 1e-9) ? 1.0 : std::sin(kPi * x) / (kPi * x);
            const double win = 0.5 - 0.5 * std::cos(2.0 * kPi * (static_cast<double>(k) + 0.5) / static_cast<double>(kOsTaps));
            const double c = sinc * win;
            tpFir_[p][k] = static_cast<float>(c);
            sumW += c;
        }
        const float inv = (std::abs(sumW) > 1e-9) ? static_cast<float>(1.0 / sumW) : 1.0f;
        for (int32_t k = 0; k < kOsTaps; ++k) {
            tpFir_[p][k] *= inv;
        }
    }

    static constexpr int32_t kBasePrimes[4] = {1129, 1487, 1933, 2411};
    for (size_t c = 0; c < 4; ++c) {
        fdnLengths_[c] = std::max<int32_t>(64, (kBasePrimes[c] * sampleRate_) / 48000);
        fdnBuffers_[c].assign(fdnLengths_[c], 0.0f);
        fdnPos_[c] = 0;
        fdnDamp_[c] = 0.0f;
    }

    resetState();
    prepared_ = true;
}

void MixingBus::syncSampleRate(int32_t sampleRate) {
    const int32_t safeSr = sampleRate > 0 ? sampleRate : kDefaultSampleRate;
    if (prepared_ && safeSr == sampleRate_) {
        return;
    }
    prepare(safeSr);
}

void MixingBus::resetState() noexcept {
    gtrHpfL_.reset();
    gtrHpfR_.reset();
    gtrCompHpfL_.reset();
    gtrCompHpfR_.reset();
    gtrBoxCutL_.reset();
    gtrBoxCutR_.reset();
    gtrMidCarveL_.reset();
    gtrMidCarveR_.reset();
    gtrPresL_.reset();
    gtrCompBlend_ = 0.0f;
    gtrPresR_.reset();
    gtrSideHpf_.reset();
    gtrAp1Buf_.fill(0.0f);
    gtrAp2Buf_.fill(0.0f);
    gtrAp1Pos_ = 0;
    gtrAp2Pos_ = 0;
    for (size_t m = 0; m < 8; ++m) {
        gtrBodyL_[m].reset();
        gtrBodyR_[m].reset();
    }
    leadHpfL_.reset();
    leadHpfR_.reset();
    leadMudCutL_.reset();
    leadMudCutR_.reset();
    leadPresL_.reset();
    leadPresR_.reset();
    leadAirL_.reset();
    leadAirR_.reset();
    leadSideHpf_.reset();
    leadApBuf_.fill(0.0f);
    leadApPos_ = 0;
    bassHpfL_.reset();
    bassHpfR_.reset();
    bassMudCutL_.reset();
    bassMudCutR_.reset();
    bassDefineL_.reset();
    bassDefineR_.reset();
    revHpfL_.reset();
    revHpfR_.reset();
    spkPresL_.reset();
    spkPresR_.reset();
    spkHpf1L_.reset();
    spkHpf1R_.reset();
    spkHpf2L_.reset();
    spkHpf2R_.reset();
    excHpf_.reset();
    chamberLpL_.reset();
    chamberLpR_.reset();
    std::fill(chamberBufL_.begin(), chamberBufL_.end(), 0.0f);
    std::fill(chamberBufR_.begin(), chamberBufR_.end(), 0.0f);
    chamberPos_ = 0;
    std::fill(convInL_.begin(), convInL_.end(), 0.0f);
    std::fill(convInR_.begin(), convInR_.end(), 0.0f);
    std::fill(convOutQueueL_.begin(), convOutQueueL_.end(), 0.0f);
    std::fill(convOutQueueR_.begin(), convOutQueueR_.end(), 0.0f);
    std::fill(convOverlapL_.begin(), convOverlapL_.end(), 0.0f);
    std::fill(convOverlapR_.begin(), convOverlapR_.end(), 0.0f);
    std::fill(prevInSpecLRe_.begin(), prevInSpecLRe_.end(), 0.0f);
    std::fill(prevInSpecLIm_.begin(), prevInSpecLIm_.end(), 0.0f);
    std::fill(prevInSpecRRe_.begin(), prevInSpecRRe_.end(), 0.0f);
    std::fill(prevInSpecRIm_.begin(), prevInSpecRIm_.end(), 0.0f);
    convPos_ = 0;

    cabHpfL_.reset();
    cabHpfR_.reset();
    cabMidPushL_.reset();
    cabMidPushR_.reset();
    cabDcL_.reset();
    cabDcR_.reset();
    cabCleanLpL_.reset();
    cabCleanLpR_.reset();
    cabDriveLpL_.reset();
    cabDriveLpR_.reset();

    lp1State_ = lp2State_ = excHpState_ = excHpPrevIn_ = excLpState_ = 0.0f;
    spkHpStateL_ = spkHpPrevL_ = spkHpStateR_ = spkHpPrevR_ = 0.0f;
    for (size_t c = 0; c < 4; ++c) {
        std::fill(fdnBuffers_[c].begin(), fdnBuffers_[c].end(), 0.0f);
        fdnPos_[c] = 0;
        fdnDamp_[c] = 0.0f;
    }
    peakEnv_ = 0.0f;
    compEnv_ = 0.0f;
    masterTrimTargetGain_ = 1.0f;
    masterTrimCurrentGain_ = 1.0f;
    tpHistL_.fill(0.0f);
    tpHistR_.fill(0.0f);
    tpHistPos_ = 0;
    limDelayL_.fill(0.0f);
    limDelayR_.fill(0.0f);
    limTpWin_.fill(0.0f);
    limPos_ = 0;
    limGain_ = 1.0f;
    limDequeSeq_.fill(0);
    limDequeVal_.fill(1.0f);
    limDequeHead_ = 0;
    limDequeTail_ = 0;
    limNearPeakHold_ = 0;
    limSampleSeq_ = 0;

    kRef1L_.reset();
    kRef1R_.reset();
    kRef2L_.reset();
    kRef2R_.reset();
    resetExciterDiagnostics();
    kOut1L_.reset();
    kOut1R_.reset();
    kOut2L_.reset();
    kOut2R_.reset();
    refPeakEnv_ = 0.0f;
    refCompEnv_ = 0.0f;
    spkRefPower_ = 0.01f;
    spkOutPower_ = 0.01f;
    spkMatchGain_ = 1.06f;
}

void MixingBus::setMasterTrimDb(float db, bool immediate) noexcept {
    const float clamped = std::clamp(db, -6.0f, 6.0f);
    const float gain = (std::abs(clamped) < 1e-6f) ? 1.0f : std::pow(10.0f, clamped / 20.0f);
    masterTrimTargetGain_ = gain;
    if (immediate) {
        masterTrimCurrentGain_ = gain;
    }
}

bool MixingBus::isTailQuiet() const noexcept {
    const float energy = std::abs(fdnDamp_[0]) + std::abs(fdnDamp_[1]) +
                         std::abs(fdnDamp_[2]) + std::abs(fdnDamp_[3]);
    return energy < 2e-5f && compEnv_ < 1e-4f;
}

float MixingBus::smoothMasterLimit(float x) noexcept {
    const float ax = std::abs(x);
    if (ax <= 0.80f) return x;
    const float compressed = 0.80f + 0.165f * std::tanh((ax - 0.80f) / 0.165f);
    return (x >= 0.0f) ? compressed : -compressed;
}

void MixingBus::processFftPartitionZeroAlloc(
    const std::array<float, kFftSize>& ir0LRe,
    const std::array<float, kFftSize>& ir0LIm,
    const std::array<float, kFftSize>& ir1LRe,
    const std::array<float, kFftSize>& ir1LIm,
    const std::array<float, kFftSize>& ir0RRe,
    const std::array<float, kFftSize>& ir0RIm,
    const std::array<float, kFftSize>& ir1RRe,
    const std::array<float, kFftSize>& ir1RIm
) noexcept {
    auto convolveChannel = [&](
        const std::array<float, kPartLen>& inBuf,
        std::array<float, kFftSize>& prevRe,
        std::array<float, kFftSize>& prevIm,
        const std::array<float, kFftSize>& ir0Re,
        const std::array<float, kFftSize>& ir0Im,
        const std::array<float, kFftSize>& ir1Re,
        const std::array<float, kFftSize>& ir1Im,
        std::array<float, kPartLen>& outQueue,
        std::array<float, kPartLen>& overlapTail
    ) {
        for (int32_t i = 0; i < kPartLen; ++i) {
            fftWorkRe_[i] = inBuf[i];
            fftWorkRe_[i + kPartLen] = 0.0f;
            fftWorkIm_[i] = 0.0f;
            fftWorkIm_[i + kPartLen] = 0.0f;
        }
        fft1024(fftWorkRe_.data(), fftWorkIm_.data(), false);

        for (int32_t k = 0; k < kFftSize; ++k) {
            const float curRe = fftWorkRe_[k];
            const float curIm = fftWorkIm_[k];
            const float pRe = prevRe[k];
            const float pIm = prevIm[k];

            fftAccRe_[k] = (curRe * ir0Re[k] - curIm * ir0Im[k]) + (pRe * ir1Re[k] - pIm * ir1Im[k]);
            fftAccIm_[k] = (curRe * ir0Im[k] + curIm * ir0Re[k]) + (pRe * ir1Im[k] + pIm * ir1Re[k]);

            prevRe[k] = curRe;
            prevIm[k] = curIm;
        }
        fft1024(fftAccRe_.data(), fftAccIm_.data(), true);

        for (int32_t i = 0; i < kPartLen; ++i) {
            outQueue[i] = fftAccRe_[i] + overlapTail[i];
            overlapTail[i] = fftAccRe_[i + kPartLen];
        }
    };

    convolveChannel(convInL_, prevInSpecLRe_, prevInSpecLIm_,
                    ir0LRe, ir0LIm, ir1LRe, ir1LIm,
                    convOutQueueL_, convOverlapL_);
    convolveChannel(convInR_, prevInSpecRRe_, prevInSpecRIm_,
                    ir0RRe, ir0RIm, ir1RRe, ir1RIm,
                    convOutQueueR_, convOverlapR_);
}

void MixingBus::processGuitarBus(float* gtrL, float* gtrR, int32_t frameCount, bool applyHpf, bool hasRhythmSection, bool isPolyComp) noexcept {
    if (frameCount <= 0) return;

    if (cabMode_ != GuitarCabMode::ACOUSTIC_BODY) {
        const bool isDrive = (cabMode_ == GuitarCabMode::ELECTRIC_DRIVE_4X12);
        const float driveBiasOff = std::tanh(0.14f * 3.4f);
        for (int32_t i = 0; i < frameCount; ++i) {
            float inL = applyHpf ? cabHpfL_.process(gtrL[i]) : gtrL[i];
            float inR = applyHpf ? cabHpfR_.process(gtrR[i]) : gtrR[i];
            if (isDrive) {
                inL = cabMidPushL_.process(inL);
                inR = cabMidPushR_.process(inR);
                inL = (std::tanh((inL * 1.45f + 0.14f) * 3.4f) - driveBiasOff) * 0.48f;
                inR = (std::tanh((inR * 1.45f + 0.14f) * 3.4f) - driveBiasOff) * 0.48f;
                inL = cabDcL_.process(inL);
                inR = cabDcR_.process(inR);
            } else {
                inL = std::tanh(inL * 1.15f) * 0.92f;
                inR = std::tanh(inR * 1.15f) * 0.92f;
            }

            convInL_[convPos_] = inL;
            convInR_[convPos_] = inR;
            const float cabOutL = convOutQueueL_[convPos_];
            const float cabOutR = convOutQueueR_[convPos_];
            ++convPos_;
            if (convPos_ >= kPartLen) {
                if (isDrive) {
                    processFftPartitionZeroAlloc(
                        cabDriveIrSpecLRe0_, cabDriveIrSpecLIm0_, cabDriveIrSpecLRe1_, cabDriveIrSpecLIm1_,
                        cabDriveIrSpecRRe0_, cabDriveIrSpecRIm0_, cabDriveIrSpecRRe1_, cabDriveIrSpecRIm1_
                    );
                } else {
                    processFftPartitionZeroAlloc(
                        cabCleanIrSpecLRe0_, cabCleanIrSpecLIm0_, cabCleanIrSpecLRe1_, cabCleanIrSpecLIm1_,
                        cabCleanIrSpecRRe0_, cabCleanIrSpecRIm0_, cabCleanIrSpecRRe1_, cabCleanIrSpecRIm1_
                    );
                }
                convPos_ = 0;
            }

            const float blendedL = 0.84f * cabOutL + 0.16f * inL;
            const float blendedR = 0.84f * cabOutR + 0.16f * inR;
            const float coneL = isDrive ? cabDriveLpL_.process(blendedL) : cabCleanLpL_.process(blendedL);
            const float coneR = isDrive ? cabDriveLpR_.process(blendedR) : cabCleanLpR_.process(blendedR);
            const float mid = 0.5f * (coneL + coneR);
            const float side = 0.5f * (coneL - coneR) * 1.18f;
            gtrL[i] = mid + side;
            gtrR[i] = mid - side;
        }
        return;
    }

    const bool realActive = realGuitarSamplesActive_;
    // 6 prime early-reflection taps (0.7ms..7.1ms, strictly zero 512-sample block lag -> zero comb slapback)
    static constexpr int32_t kTapL[6] = {31, 73, 131, 193, 269, 347};
    static constexpr int32_t kTapR[6] = {43, 97, 151, 223, 293, 373};
    static constexpr float kTapW[6] = {0.26f, -0.22f, 0.18f, -0.15f, 0.12f, -0.09f};

    const float targetCompBlend = isPolyComp ? 1.0f : 0.0f;
    const bool useLowCompHpf = (!hasRhythmSection && isPolyComp);
    for (int32_t i = 0; i < frameCount; ++i) {
        const float blendRate = (targetCompBlend > gtrCompBlend_) ? 0.002f : 0.0015f;
        gtrCompBlend_ += blendRate * (targetCompBlend - gtrCompBlend_);
        const float rawL = gtrL[i];
        const float rawR = gtrR[i];
        const float hpfBaseL = gtrHpfL_.process(rawL);
        const float hpfBaseR = gtrHpfR_.process(rawR);
        const float hpfLowL = gtrCompHpfL_.process(rawL);
        const float hpfLowR = gtrCompHpfR_.process(rawR);
        const float dryL = applyHpf
            ? (useLowCompHpf ? (hpfBaseL + gtrCompBlend_ * (hpfLowL - hpfBaseL)) : hpfBaseL)
            : rawL;
        const float dryR = applyHpf
            ? (useLowCompHpf ? (hpfBaseR + gtrCompBlend_ * (hpfLowR - hpfBaseR)) : hpfBaseR)
            : rawR;

        float baseL = dryL;
        float baseR = dryR;
        if (realActive) {
            const float boxL = gtrBoxCutL_.process(dryL);
            const float boxR = gtrBoxCutR_.process(dryR);
            const float carvedL = gtrMidCarveL_.process(boxL);
            const float carvedR = gtrMidCarveR_.process(boxR);
            const float mixCarveL = boxL + gtrCompBlend_ * (carvedL - boxL);
            const float mixCarveR = boxR + gtrCompBlend_ * (carvedR - boxR);
            baseL = gtrPresL_.process(mixCarveL);
            baseR = gtrPresR_.process(mixCarveR);
        } else {
            for (size_t m = 0; m < 8; ++m) {
                baseL = gtrBodyL_[m].process(baseL);
                baseR = gtrBodyR_[m].process(baseR);
            }
            baseL *= 0.76f;
            baseR *= 0.76f;
        }

        chamberBufL_[chamberPos_] = chamberLpL_.process(baseL);
        chamberBufR_[chamberPos_] = chamberLpR_.process(baseR);

        float earlyL = 0.0f;
        float earlyR = 0.0f;
        for (size_t k = 0; k < 6; ++k) {
            const float vL = chamberBufL_[(chamberPos_ - kTapL[k]) & (kChamberLen - 1)];
            const float vR = chamberBufR_[(chamberPos_ - kTapR[k]) & (kChamberLen - 1)];
            earlyL += (vL * 0.72f - vR * 0.28f) * kTapW[k];
            earlyR += (vR * 0.72f - vL * 0.28f) * kTapW[k];
        }
        chamberPos_ = (chamberPos_ + 1) & (kChamberLen - 1);

        float outGtrL, outGtrR;
        if (realActive) {
            outGtrL = 0.955f * baseL + 0.095f * earlyL;
            outGtrR = 0.955f * baseR + 0.095f * earlyR;
        } else {
            outGtrL = 0.84f * baseL + 0.24f * earlyL;
            outGtrR = 0.84f * baseR + 0.24f * earlyR;
        }

        // Mono-compatible Schroeder allpass acoustic stereo imager (zero comb in mono fold-down)
        const float gtrMid = 0.5f * (outGtrL + outGtrR);
        const float hiMid = gtrSideHpf_.process(gtrMid);
        const float ap1Old = gtrAp1Buf_[gtrAp1Pos_];
        const float ap1W = hiMid + 0.58f * ap1Old;
        gtrAp1Buf_[gtrAp1Pos_] = ap1W;
        gtrAp1Pos_ = (gtrAp1Pos_ + 1 >= kAp1Len) ? 0 : (gtrAp1Pos_ + 1);
        const float ap1Out = -0.58f * ap1W + ap1Old;

        const float ap2Old = gtrAp2Buf_[gtrAp2Pos_];
        const float ap2W = ap1Out - 0.52f * ap2Old;
        gtrAp2Buf_[gtrAp2Pos_] = ap2W;
        gtrAp2Pos_ = (gtrAp2Pos_ + 1 >= kAp2Len) ? 0 : (gtrAp2Pos_ + 1);
        const float ap2Out = 0.52f * ap2W + ap2Old;

        const float sideWidth = ap2Out * (realActive ? 0.22f : 0.30f);
        gtrL[i] = outGtrL + sideWidth;
        gtrR[i] = outGtrR - sideWidth;
    }
}

void MixingBus::processLeadBus(float* leadL, float* leadR, int32_t frameCount) noexcept {
    if (frameCount <= 0) return;
    for (int32_t i = 0; i < frameCount; ++i) {
        float l = leadHpfL_.process(leadL[i]);
        float r = leadHpfR_.process(leadR[i]);
        l = leadMudCutL_.process(l);
        r = leadMudCutR_.process(r);
        l = leadPresL_.process(l);
        r = leadPresR_.process(r);
        l = leadAirL_.process(l);
        r = leadAirR_.process(r);

        const float leadMid = 0.5f * (l + r);
        const float leadHi = leadSideHpf_.process(leadMid);
        const float lapOld = leadApBuf_[leadApPos_];
        const float lapW = leadHi + 0.50f * lapOld;
        leadApBuf_[leadApPos_] = lapW;
        leadApPos_ = (leadApPos_ + 1 >= kLeadApLen) ? 0 : (leadApPos_ + 1);
        const float lapOut = -0.50f * lapW + lapOld;
        const float leadAir = lapOut * 0.16f;
        leadL[i] = l + leadAir;
        leadR[i] = r - leadAir;
    }
}

void MixingBus::processBassBus(float* bassL, float* bassR, int32_t frameCount) noexcept {
    if (frameCount <= 0) return;
    for (int32_t i = 0; i < frameCount; ++i) {
        float l = bassHpfL_.process(bassL[i]);
        float r = bassHpfR_.process(bassR[i]);
        l = bassMudCutL_.process(l);
        r = bassMudCutR_.process(r);
        bassL[i] = bassDefineL_.process(l);
        bassR[i] = bassDefineR_.process(r);
    }
}

void MixingBus::resetExciterDiagnostics() noexcept {
    excInPeakBits_.store(0u, std::memory_order_relaxed);
    excOutPeakBits_.store(0u, std::memory_order_relaxed);
    excInLastRmsBits_.store(0u, std::memory_order_relaxed);
    excOutLastRmsBits_.store(0u, std::memory_order_relaxed);
    excActiveSamples_.store(0u, std::memory_order_relaxed);
}

ExciterDiagnostics MixingBus::readExciterDiagnostics() const noexcept {
    ExciterDiagnostics d{};
    const uint32_t inPBits = excInPeakBits_.load(std::memory_order_relaxed);
    const uint32_t outPBits = excOutPeakBits_.load(std::memory_order_relaxed);
    const uint32_t inRBits = excInLastRmsBits_.load(std::memory_order_relaxed);
    const uint32_t outRBits = excOutLastRmsBits_.load(std::memory_order_relaxed);
    std::memcpy(&d.inputPeak, &inPBits, sizeof(float));
    std::memcpy(&d.outputPeak, &outPBits, sizeof(float));
    std::memcpy(&d.lastBlockInputRms, &inRBits, sizeof(float));
    std::memcpy(&d.lastBlockOutputRms, &outRBits, sizeof(float));
    d.activeSamples = excActiveSamples_.load(std::memory_order_relaxed);
    return d;
}

void MixingBus::processMasterBus(float* mixL, float* mixR, int32_t frameCount) noexcept {
    processMasterBus(mixL, mixR, mixL, mixR, frameCount, nullptr, nullptr);
}

void MixingBus::processMasterBus(
    float* mixL,
    float* mixR,
    const float* revSendL,
    const float* revSendR,
    int32_t frameCount,
    const float* gtrExcL,
    const float* gtrExcR
) noexcept {
    if (speakerOptEnabled_) {
        processMasterBusImpl<true>(mixL, mixR, revSendL, revSendR, frameCount, gtrExcL, gtrExcR);
    } else {
        processMasterBusImpl<false>(mixL, mixR, revSendL, revSendR, frameCount, gtrExcL, gtrExcR);
    }
}

template <bool SpkMode>
void MixingBus::processMasterBusImpl(
    float* mixL,
    float* mixR,
    const float* revSendL,
    const float* revSendR,
    int32_t frameCount,
    const float* gtrExcL,
    const float* gtrExcR
) noexcept {
    if (frameCount <= 0 || !revSendL || !revSendR) return;
    constexpr float headroom = 1.54f;
    constexpr float fdnFeedback = 0.36f;
    constexpr float dampAlpha = 0.34f;
    constexpr float wetGain = SpkMode ? 0.12f : 0.15f;
    constexpr float tpCeiling = SpkMode ? kSpkTruePeakCeiling : kTruePeakCeiling;
    const bool bypassDynamics = dynamicsBypassForTest_;
    const bool hasGuitarExcFeed = (gtrExcL != nullptr && gtrExcR != nullptr);

    float blkExcInPeak = 0.0f;
    float blkExcOutPeak = 0.0f;
    float blkExcInSq = 0.0f;
    float blkExcOutSq = 0.0f;
    uint64_t blkExcActive = 0;

    for (int32_t i = 0; i < frameCount; ++i) {
        float dryL = mixL[i] * headroom;
        float dryR = mixR[i] * headroom;
        const float preSpkDryL = dryL;
        const float preSpkDryR = dryR;
        const float sendL = revHpfL_.process(revSendL[i] * headroom);
        const float sendR = revHpfR_.process(revSendR[i] * headroom);

        if constexpr (SpkMode) {
            // W0-04: Exciter strictly fed by Guitar-only excitation bus; Bass/Kick/Drums/Lead bypass tanh
            const float excMono = hasGuitarExcFeed ? (0.5f * (gtrExcL[i] + gtrExcR[i]) * headroom) : 0.0f;
            lp1State_ += bassLpCoeff_ * (excMono - lp1State_);
            lp2State_ += bassLpCoeff_ * (lp1State_ - lp2State_);

            const float driven = std::tanh(lp2State_ * 1.35f);
            const float hp = excHpf_.process(driven);
            excLpState_ += excLpCoeff_ * (hp - excLpState_);

            const float spkL = spkHpf2L_.process(spkHpf1L_.process(dryL));
            const float spkR = spkHpf2R_.process(spkHpf1R_.process(dryR));

            const float harmonicLift = excLpState_ * 0.14f;
            dryL = spkPresL_.process(spkL + harmonicLift);
            dryR = spkPresR_.process(spkR + harmonicLift);

            const float absExcIn = std::abs(excMono);
            const float absExcOut = std::abs(harmonicLift);
            blkExcInPeak = std::max(blkExcInPeak, absExcIn);
            blkExcOutPeak = std::max(blkExcOutPeak, absExcOut);
            blkExcInSq += excMono * excMono;
            blkExcOutSq += harmonicLift * harmonicLift;
            if (absExcIn > 1e-7f || absExcOut > 1e-7f) {
                ++blkExcActive;
            }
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

        fdnBuffers_[0][fdnPos_[0]] = sendL * 0.72f + sendR * 0.28f + h0 * fdnFeedback;
        fdnBuffers_[1][fdnPos_[1]] = sendR * 0.72f + sendL * 0.28f + h1 * fdnFeedback;
        fdnBuffers_[2][fdnPos_[2]] = sendL * 0.55f - sendR * 0.30f + h2 * fdnFeedback;
        fdnBuffers_[3][fdnPos_[3]] = sendR * 0.55f - sendL * 0.30f + h3 * fdnFeedback;

        for (size_t c = 0; c < 4; ++c) {
            int32_t p = fdnPos_[c] + 1;
            if (p >= fdnLengths_[c]) p = 0;
            fdnPos_[c] = p;
        }

        const float wetL = (x0 + x2) * wetGain;
        const float wetR = (x1 + x3) * wetGain;

        float sumL = dryL + wetL;
        float sumR = dryR + wetR;

        if (bypassDynamics) {
            mixL[i] = sumL;
            mixR[i] = sumR;
            continue;
        }

        // Pre-compressor smooth per-song loudness trim
        masterTrimCurrentGain_ += masterTrimSmoothCoeff_ * (masterTrimTargetGain_ - masterTrimCurrentGain_);
        sumL *= masterTrimCurrentGain_;
        sumR *= masterTrimCurrentGain_;

        // Parallel HP reference signal for speaker-mode differential K-weighted loudness parity
        float hpRefL = 0.0f;
        float hpRefR = 0.0f;
        if constexpr (SpkMode) {
            hpRefL = (preSpkDryL + (x0 + x2) * 0.22f) * masterTrimCurrentGain_;
            hpRefR = (preSpkDryR + (x1 + x3) * 0.22f) * masterTrimCurrentGain_;
            const float refAbs = std::max(std::abs(hpRefL), std::abs(hpRefR));
            const float refPCoeff = (refAbs > refPeakEnv_) ? peakAttack_ : peakRelease_;
            refPeakEnv_ += refPCoeff * (refAbs - refPeakEnv_);
            if (refPeakEnv_ > 0.58f) {
                const float fastGain = (0.58f + (refPeakEnv_ - 0.58f) / 4.2f) / refPeakEnv_;
                hpRefL *= fastGain;
                hpRefR *= fastGain;
            }
            const float refPost = std::max(std::abs(hpRefL), std::abs(hpRefR));
            const float refCCoeff = (refPost > refCompEnv_) ? compAttack_ : compRelease_;
            refCompEnv_ += refCCoeff * (refPost - refCompEnv_);
            const float refCompGain = (refCompEnv_ > 0.31f)
                                          ? ((0.31f + (refCompEnv_ - 0.31f) / 2.0f) / refCompEnv_) * 1.42f
                                          : 1.42f;
            hpRefL = std::clamp(hpRefL * refCompGain, -kTruePeakCeiling, kTruePeakCeiling);
            hpRefR = std::clamp(hpRefR * refCompGain, -kTruePeakCeiling, kTruePeakCeiling);
        }

        // Stage 1: Fast transparent transient catcher (0.4ms attack / 35ms release)
        const float absPeak = std::max(std::abs(sumL), std::abs(sumR));
        const float pCoeff = (absPeak > peakEnv_) ? peakAttack_ : peakRelease_;
        peakEnv_ += pCoeff * (absPeak - peakEnv_);
        if (peakEnv_ > 0.58f) {
            const float fastGain = (0.58f + (peakEnv_ - 0.58f) / 4.2f) / peakEnv_;
            sumL *= fastGain;
            sumR *= fastGain;
        }

        // Stage 2: Musical glue compressor (10ms attack / 105ms release, 2.0:1, relaxed threshold for LRA breathing)
        const float postPeak = std::max(std::abs(sumL), std::abs(sumR));
        const float coeff = (postPeak > compEnv_) ? compAttack_ : compRelease_;
        compEnv_ += coeff * (postPeak - compEnv_);

        constexpr float thresh = 0.31f;
        constexpr float ratio = 2.0f;
        constexpr float makeup = 1.42f;
        const float compGain = (compEnv_ > thresh)
                                   ? ((thresh + (compEnv_ - thresh) / ratio) / compEnv_) * makeup
                                   : makeup;

        sumL *= compGain;
        sumR *= compGain;

        if constexpr (SpkMode) {
            sumL *= spkMatchGain_;
            sumR *= spkMatchGain_;
        }

        // Stage 3: O(1) monotonic-deque 4x polyphase oversampled lookahead true-peak limiter
        if (std::max(std::abs(sumL), std::abs(sumR)) > 0.68f * tpCeiling) {
            limNearPeakHold_ = kOsTaps + 4;
        }

        tpHistL_[tpHistPos_] = sumL;
        tpHistL_[tpHistPos_ + kOsTaps] = sumL;
        tpHistR_[tpHistPos_] = sumR;
        tpHistR_[tpHistPos_ + kOsTaps] = sumR;

        const float centerL = tpHistL_[tpHistPos_ + 6];
        const float centerR = tpHistR_[tpHistPos_ + 6];
        float tp = std::max(std::abs(centerL), std::abs(centerR));

        if (limNearPeakHold_ > 0) {
            --limNearPeakHold_;
            const float* hL = tpHistL_.data() + tpHistPos_ + 1;
            const float* hR = tpHistR_.data() + tpHistPos_ + 1;
            for (int32_t p = 0; p < 3; ++p) {
                const float* c = tpFir_[p].data();
                float osL = 0.0f;
                float osR = 0.0f;
                for (int32_t k = 0; k < kOsTaps; ++k) {
                    osL += hL[k] * c[k];
                    osR += hR[k] * c[k];
                }
                tp = std::max(tp, std::max(std::abs(osL), std::abs(osR)));
            }
        }
        ++tpHistPos_;
        if (tpHistPos_ >= kOsTaps) tpHistPos_ = 0;

        const float outL = limDelayL_[limPos_];
        const float outR = limDelayR_[limPos_];
        const float delayedTp = limTpWin_[limPos_];

        limDelayL_[limPos_] = centerL;
        limDelayR_[limPos_] = centerR;
        limTpWin_[limPos_] = tp;
        ++limPos_;
        if (limPos_ >= kLimiterLookahead) limPos_ = 0;

        const int64_t seq = limSampleSeq_++;
        const int64_t expireBefore = seq - kLimiterLookahead;
        while (limDequeHead_ != limDequeTail_ && limDequeSeq_[limDequeHead_] <= expireBefore) {
            limDequeHead_ = (limDequeHead_ + 1) & (kDequeCap - 1);
        }
        if (tp > tpCeiling) {
            const float curReqGain = tpCeiling / tp;
            while (limDequeHead_ != limDequeTail_) {
                const int32_t back = (limDequeTail_ - 1) & (kDequeCap - 1);
                if (limDequeVal_[back] >= curReqGain) {
                    limDequeTail_ = back;
                } else {
                    break;
                }
            }
            limDequeSeq_[limDequeTail_] = seq;
            limDequeVal_[limDequeTail_] = curReqGain;
            limDequeTail_ = (limDequeTail_ + 1) & (kDequeCap - 1);
        }

        const float minWinGain = (limDequeHead_ == limDequeTail_) ? 1.0f : limDequeVal_[limDequeHead_];
        if (minWinGain < 1.0f || limGain_ < 0.99999f) {
            const float limCoeff = (minWinGain < limGain_) ? limAtkCoeff_ : limRelCoeff_;
            limGain_ += limCoeff * (minWinGain - limGain_);
            if (delayedTp > tpCeiling && delayedTp * limGain_ > tpCeiling) {
                limGain_ = tpCeiling / delayedTp;
            }
        } else {
            limGain_ = 1.0f;
        }

        const float finalL = std::clamp(outL * limGain_, -tpCeiling, tpCeiling);
        const float finalR = std::clamp(outR * limGain_, -tpCeiling, tpCeiling);
        mixL[i] = finalL;
        mixR[i] = finalR;

        if constexpr (SpkMode) {
            const float krL = kRef2L_.process(kRef1L_.process(hpRefL));
            const float krR = kRef2R_.process(kRef1R_.process(hpRefR));
            const float koL = kOut2L_.process(kOut1L_.process(finalL));
            const float koR = kOut2R_.process(kOut1R_.process(finalR));
            const float pRef = krL * krL + krR * krR;
            const float pOut = koL * koL + koR * koR;
            if (pRef > 1e-5f) {
                spkRefPower_ += spkLoudAlpha_ * (pRef - spkRefPower_);
                spkOutPower_ += spkLoudAlpha_ * (pOut - spkOutPower_);
                const float err = (spkRefPower_ - spkOutPower_) / (spkRefPower_ + spkOutPower_ + 1e-5f);
                spkMatchGain_ = std::clamp(spkMatchGain_ * (1.0f + spkServoStep_ * err), 0.80f, 1.45f);
            }
        }
    }

    if constexpr (SpkMode) {
        auto updatePeakMax = [](std::atomic<uint32_t>& dst, float blkPeak) noexcept {
            uint32_t curBits = dst.load(std::memory_order_relaxed);
            while (true) {
                float curVal = 0.0f;
                std::memcpy(&curVal, &curBits, sizeof(float));
                if (blkPeak <= curVal) break;
                uint32_t nextBits = 0u;
                std::memcpy(&nextBits, &blkPeak, sizeof(float));
                if (dst.compare_exchange_weak(curBits, nextBits, std::memory_order_relaxed)) {
                    break;
                }
            }
        };
        if (blkExcInPeak > 0.0f) updatePeakMax(excInPeakBits_, blkExcInPeak);
        if (blkExcOutPeak > 0.0f) updatePeakMax(excOutPeakBits_, blkExcOutPeak);
        if (blkExcActive > 0) {
            excActiveSamples_.fetch_add(blkExcActive, std::memory_order_relaxed);
        }
        const float invN = 1.0f / static_cast<float>(frameCount);
        const float inRms = std::sqrt(blkExcInSq * invN);
        const float outRms = std::sqrt(blkExcOutSq * invN);
        uint32_t inRmsBits = 0u, outRmsBits = 0u;
        std::memcpy(&inRmsBits, &inRms, sizeof(float));
        std::memcpy(&outRmsBits, &outRms, sizeof(float));
        excInLastRmsBits_.store(inRmsBits, std::memory_order_relaxed);
        excOutLastRmsBits_.store(outRmsBits, std::memory_order_relaxed);
    } else {
        excInLastRmsBits_.store(0u, std::memory_order_relaxed);
        excOutLastRmsBits_.store(0u, std::memory_order_relaxed);
    }
}

} // namespace guitatuna::engine
