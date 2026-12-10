#include "WaveguideStringVoice.h"
#include <utility>
#include <algorithm>
#include <cmath>

namespace guitatuna::engine {

namespace {
constexpr double kPi = 3.14159265358979323846;
}

void WaveguideStringVoice::reset() noexcept {
    active_ = false;
    preparedState_ = nullptr;
    preparedSlotIndex_ = kNoPreparedVoiceSlot;
    vert_.ring = vert_.ownedRing.data();
    horiz_.ring = horiz_.ownedRing.data();
    transientData_ = ownedTransient_.data();
    choking_ = false;
    chokeGain_ = 1.0f;
    zoneLease_.reset();
    zone_ = nullptr;
    hasLegatoJumped_ = false;
    legatoSamplesRem_ = 0;
    fretTapEnv_ = 0.0f;
    sampleLpState_ = 0.0f;
    sampleEnvTrack_ = 0.0f;
    handoffLatched_ = false;
    realRmsSq_ = 0.0f;
    wgRmsSq_ = 0.0f;
    handoffScale_ = 1.0f;
    disableWaveguideHandoff_ = false;
    isFretNoise_ = false;
    allowOrganicVibrato_ = false;
    palmMuteEnv_ = 1.0f;
    palmMuteDecay_ = 1.0f;
    pickEdgeEnv_ = 0.0f;
    pickEdgePrev_ = 0.0f;
    vibPhaseOffset_ = 0.0;
    vibRateHz_ = 4.7;
}

void WaveguideStringVoice::beginChoke() noexcept {
    if (active_) {
        choking_ = true;
    }
}

void WaveguideStringVoice::buildTransient(double pickBeta, double fActual, bool isBass, int32_t rr) noexcept {
    transientLen_ = std::min<int32_t>(kMaxTransientLen, std::max<int32_t>(64, (sampleRate_ * 16) / 1000));
    std::array<float, kMaxTransientLen> noiseBurst{};
    const int32_t burstSamples = std::min<int32_t>(transientLen_, std::max<int32_t>(32, (sampleRate_ * 8) / 1000));

    uint64_t seed = 0x51A7F321ULL + static_cast<uint64_t>(rr) * 7919ULL;
    for (int32_t i = 0; i < burstSamples; ++i) {
        seed = seed * 6364136223846793005ULL + 1442695040888963407ULL;
        const double u = (static_cast<double>(seed >> 33) / 2147483647.0) * 2.0 - 1.0;
        const double env = std::exp(-static_cast<double>(i) / (static_cast<double>(sampleRate_) * 0.0022));
        noiseBurst[i] = static_cast<float>(u * env);
    }

    // 2nd-order Bandpass filter in-place
    const double centerHz = isBass ? 950.0 : 2450.0;
    const double w0 = 2.0 * kPi * centerHz / static_cast<double>(sampleRate_);
    const double alpha = std::sin(w0) / (2.0 * 0.9);
    const double cosw = std::cos(w0);
    const double a0 = 1.0 + alpha;
    const float b0 = static_cast<float>(alpha / a0);
    const float b2 = -b0;
    const float a1 = static_cast<float>((-2.0 * cosw) / a0);
    const float a2 = static_cast<float>((1.0 - alpha) / a0);
    float z1 = 0.0f, z2 = 0.0f;
    for (int32_t i = 0; i < transientLen_; ++i) {
        const float x = noiseBurst[i];
        const float y = b0 * x + z1;
        z1 = -a1 * y + z2;
        z2 = b2 * x - a2 * y;
        noiseBurst[i] = y;
    }

    const int32_t combDelay = std::clamp(
        static_cast<int32_t>(std::llround((pickBeta * sampleRate_) / std::max(30.0, fActual))),
        1,
        transientLen_ / 2
    );
    const float combGain = isBass ? 0.08f : 0.16f;
    const double thumpGain = isBass ? 0.12 : 0.07;

    for (int32_t i = 0; i < transientLen_; ++i) {
        const float delayed = (i >= combDelay) ? noiseBurst[i - combDelay] : 0.0f;
        const float comb = (noiseBurst[i] - 0.82f * delayed) * combGain;
        const double bridgeTap = std::exp(-static_cast<double>(i) / (sampleRate_ * 0.006)) *
                                 std::sin(2.0 * kPi * 125.0 * i / sampleRate_) * thumpGain;
        transientData_[i] = comb + static_cast<float>(bridgeTap);
    }
}

void WaveguideStringVoice::updateModePitchOnly(ModeState& mode, double fMode) noexcept {
    const double safeF = std::clamp(fMode, 28.0, 2600.0);
    const double exactPeriod = static_cast<double>(sampleRate_) / safeF;
    const double targetDelay = std::clamp(exactPeriod - static_cast<double>(mode.lpAlpha), 2.2, static_cast<double>(kMaxDelayLine - 4));
    const int32_t newIntDelay = std::clamp(static_cast<int32_t>(std::floor(targetDelay - 0.15)), 2, kMaxDelayLine - 4);
    const double fracDelay = std::clamp(targetDelay - static_cast<double>(newIntDelay), 0.15, 1.15);
    mode.eta = static_cast<float>((1.0 - fracDelay) / (1.0 + fracDelay));

    if (newIntDelay != mode.intDelay) {
        if (newIntDelay > mode.intDelay) {
            for (int32_t i = mode.intDelay; i < newIntDelay; ++i) {
                mode.ring[i] = mode.ring[mode.intDelay - 1] * 0.5f;
            }
        }
        mode.intDelay = newIntDelay;
        if (mode.pos >= mode.intDelay) {
            mode.pos %= mode.intDelay;
        }
    }
}

void WaveguideStringVoice::setupModeParameters(
    ModeState& mode,
    double fMode,
    double lpAlpha,
    double tauSec,
    bool initRing,
    double pickBeta,
    int32_t rr,
    bool isBass,
    double phaseOffset
) noexcept {
    const double exactPeriod = static_cast<double>(sampleRate_) / std::clamp(fMode, 28.0, 2600.0);
    const double targetDelay = std::clamp(exactPeriod - lpAlpha, 2.2, static_cast<double>(kMaxDelayLine - 4));
    const int32_t intDelay = std::clamp(static_cast<int32_t>(std::floor(targetDelay - 0.15)), 2, kMaxDelayLine - 4);
    const double fracDelay = std::clamp(targetDelay - static_cast<double>(intDelay), 0.15, 1.15);

    mode.intDelay = intDelay;
    mode.eta = static_cast<float>((1.0 - fracDelay) / (1.0 + fracDelay));
    mode.lpAlpha = static_cast<float>(lpAlpha);
    mode.loopDecay = std::clamp(
        static_cast<float>(std::exp(-1.0 / std::max(15.0, tauSec * fMode))),
        0.960f,
        0.9997f
    );

    if (!initRing) return;

    mode.pos = 0;
    mode.lpPrev = 0.0f;
    mode.apX1 = 0.0f;
    mode.apY1 = 0.0f;
    std::fill_n(mode.ring, intDelay, 0.0f);

    const int32_t maxHarmonic = std::min<int32_t>(
        isBass ? 12 : 28,
        std::max<int32_t>(1, static_cast<int32_t>((sampleRate_ * 0.42) / fMode))
    );
    const double rollPower = isBass ? 2.15 : 1.62;
    const double fingerSoftness = isBass ? 0.038 : 0.009;

    for (int32_t k = 1; k <= maxHarmonic; ++k) {
        const double amp = (std::sin(k * kPi * pickBeta) / std::pow(static_cast<double>(k), rollPower)) *
                           std::exp(-fingerSoftness * k * k);
        const double dispersionPhase = 0.11 * k * k + rr * 0.37 + phaseOffset;
        for (int32_t n = 0; n < intDelay; ++n) {
            mode.ring[n] += static_cast<float>(amp * std::sin((2.0 * kPi * k * n) / exactPeriod + dispersionPhase));
        }
    }

    float mean = 0.0f;
    for (int32_t n = 0; n < intDelay; ++n) mean += mode.ring[n];
    mean /= static_cast<float>(intDelay);

    float peak = 1e-5f;
    for (int32_t n = 0; n < intDelay; ++n) {
        mode.ring[n] -= mean;
        peak = std::max(peak, std::abs(mode.ring[n]));
    }
    const float normScale = 0.90f / peak;
    for (int32_t n = 0; n < intDelay; ++n) {
        mode.ring[n] *= normScale;
    }
}

float WaveguideStringVoice::stepMode(ModeState& mode) noexcept {
    const int32_t p = mode.pos;
    const float delayed = mode.ring[p];

    const float lpOut = (1.0f - mode.lpAlpha) * delayed + mode.lpAlpha * mode.lpPrev;
    mode.lpPrev = delayed;

    const float apOut = mode.eta * lpOut + mode.apX1 - mode.eta * mode.apY1;
    mode.apX1 = lpOut;
    mode.apY1 = apOut;

    mode.ring[p] = mode.loopDecay * apOut;
    mode.pos = (p + 1 >= mode.intDelay) ? 0 : (p + 1);
    return delayed;
}

float WaveguideStringVoice::readSampleZoneHermite(double pos) const noexcept {
    if (!zone_ || zone_->pcmMono.empty()) return 0.0f;
    const int32_t sz = static_cast<int32_t>(zone_->pcmMono.size());
    const int32_t idx = static_cast<int32_t>(std::floor(pos));
    if (idx >= sz - 1) return 0.0f;

    const float t = static_cast<float>(pos - idx);
    const float* src = zone_->pcmMono.data();
    const float p0 = src[std::clamp(idx - 1, 0, sz - 1)];
    const float p1 = src[std::clamp(idx, 0, sz - 1)];
    const float p2 = src[std::clamp(idx + 1, 0, sz - 1)];
    const float p3 = src[std::clamp(idx + 2, 0, sz - 1)];

    const float c0 = p1;
    const float c1 = 0.5f * (p2 - p0);
    const float c2 = p0 - 2.5f * p1 + 2.0f * p2 - 0.5f * p3;
    const float c3 = 0.5f * (p3 - p0) + 1.5f * (p1 - p2);
    return ((c3 * t + c2) * t + c1) * t + c0;
}

void WaveguideStringVoice::prepareNoteOn(
    PreparedVoiceState& out,
    double freqHz,
    double durationSec,
    float gain,
    float toneWarmth,
    float pan,
    int32_t stringChannel,
    StemId stem,
    ArticulationId articulation,
    bool isBass,
    bool exactPitch,
    int32_t sampleRate,
    uint32_t rrSeed,
    uint8_t velocity
) noexcept {
    // Build through the canonical implementation off the audio thread, then
    // transfer only the prepared DSP buffers and their scalar mode parameters.
    // No SampleZone pointer is captured; W0-03 owns that lifetime contract.
    WaveguideStringVoice builder;
    builder.noteOn(freqHz, durationSec, gain, toneWarmth, pan, stringChannel,
                   stem, articulation, isBass, exactPitch, sampleRate, rrSeed,
                   0, SampleZoneLease{}, velocity, nullptr);

    auto copyMode = [](PreparedVoiceModeState& dst, const ModeState& src) noexcept {
        std::copy_n(src.ring, kMaxDelayLine, dst.ring.data());
        dst.intDelay = src.intDelay;
        dst.pos = src.pos;
        dst.eta = src.eta;
        dst.lpAlpha = src.lpAlpha;
        dst.loopDecay = src.loopDecay;
        dst.lpPrev = src.lpPrev;
        dst.apX1 = src.apX1;
        dst.apY1 = src.apY1;
    };
    copyMode(out.vertical, builder.vert_);
    copyMode(out.horizontal, builder.horiz_);
    std::copy_n(builder.transientData_, kMaxTransientLen, out.transient.data());
    out.transientLen = builder.transientLen_;
    out.sampleRate = builder.sampleRate_;
    out.totalSamples = builder.totalSamples_;
    out.attackSamples = builder.attackSamples_;
    out.releaseSamples = builder.releaseSamples_;
    out.baseFreqHz = builder.baseFreqHz_;
    out.toneWarmth = builder.toneWarmth_;
    out.gain = builder.gain_;
    out.gainL = builder.gainL_;
    out.gainR = builder.gainR_;
    out.palmMuteDecay = builder.palmMuteDecay_;
    out.sampleLpAlpha = builder.sampleLpAlpha_;
    out.rrSeed = rrSeed;
    out.articulation = static_cast<uint8_t>(articulation);
}

void WaveguideStringVoice::noteOn(
    double freqHz,
    double durationSec,
    float gain,
    float toneWarmth,
    float pan,
    int32_t stringChannel,
    StemId stem,
    ArticulationId articulation,
    bool isBass,
    bool exactPitch,
    int32_t sampleRate,
    uint32_t rrSeed,
    int32_t startOffsetInBlock,
    SampleZoneLease sampleLease,
    uint8_t velocity,
    PreparedVoiceState* preparedState,
    uint8_t preparedSlotIndex
) noexcept {
    vert_.ring = vert_.ownedRing.data();
    horiz_.ring = horiz_.ownedRing.data();
    transientData_ = ownedTransient_.data();
    preparedState_ = preparedState;
    preparedSlotIndex_ = preparedState ? preparedSlotIndex : kNoPreparedVoiceSlot;
    zoneLease_ = std::move(sampleLease);
    zone_ = zoneLease_.get();
    sampleRate_ = sampleRate > 0 ? sampleRate : kDefaultSampleRate;
    stringChannel_ = stringChannel;
    stem_ = stem;
    articulation_ = articulation;
    isBass_ = isBass;
    exactPitch_ = exactPitch;
    choking_ = false;
    chokeGain_ = 1.0f;
    chokeStep_ = 1.0f / std::max(1.0f, static_cast<float>(sampleRate_) * 0.014f);
    startOffset_ = std::max(0, startOffsetInBlock);
    legatoSamplesRem_ = 0;
    fretTapEnv_ = 0.0f;

    const float clampedPan = std::clamp(pan, -1.0f, 1.0f);
    const double angle = kPi * 0.25 * (1.0 + static_cast<double>(clampedPan));
    gainL_ = static_cast<float>(std::cos(angle));
    gainR_ = static_cast<float>(std::sin(angle));

    const int32_t rr = exactPitch ? 0 : static_cast<int32_t>(rrSeed & 3u);
    static constexpr double kPickBetas[4] = {0.145, 0.178, 0.210, 0.162};
    static constexpr double kDetuneCents[4] = {-0.6, 0.5, -0.3, 0.7};
    static constexpr double kVelHuman[4] = {1.00, 0.96, 1.03, 0.98};

    const double beta = isBass ? 0.24 : kPickBetas[rr];
    const double centsShift = exactPitch ? 0.0 : kDetuneCents[rr];
    double effFreq = std::clamp(freqHz, 28.0, 2400.0) * std::pow(2.0, centsShift / 1200.0);
    double effDuration = std::max(0.055, durationSec);
    double effWarmth = static_cast<double>(toneWarmth);

    if (articulation == ArticulationId::HARMONIC) {
        effFreq = std::clamp(effFreq * 2.0, 40.0, 2600.0);
        effDuration *= 1.15;
        effWarmth = 0.08;
    }

    baseFreqHz_ = effFreq;
    targetFreqHz_ = effFreq;
    currentModFreqHz_ = effFreq;
    toneWarmth_ = effWarmth;
    gain_ = gain * static_cast<float>(exactPitch ? 1.0 : kVelHuman[rr]);

    totalSamples_ = std::max<int32_t>(384, static_cast<int32_t>(sampleRate_ * effDuration));
    renderedSamples_ = 0;

    const float velNorm = std::clamp((static_cast<float>(velocity) - 30.0f) / 92.0f, 0.0f, 1.0f);
    if (articulation == ArticulationId::HARMONIC) {
        attackSamples_ = std::min<int32_t>(totalSamples_ / 4, (sampleRate_ * 25) / 1000);
    } else if (articulation == ArticulationId::HAMMER_PULL) {
        attackSamples_ = std::min<int32_t>(totalSamples_ / 4, (sampleRate_ * 16) / 1000);
    } else if (articulation == ArticulationId::PALM_MUTE) {
        attackSamples_ = std::max<int32_t>(56, static_cast<int32_t>(std::llround(sampleRate_ * (0.0026 - 0.0010 * velNorm))));
    } else {
        attackSamples_ = 72;
    }
    releaseSamples_ = (articulation == ArticulationId::PALM_MUTE)
        ? std::min<int32_t>(640, std::max<int32_t>(160, totalSamples_ / 3))
        : std::min<int32_t>(1400, totalSamples_ / 5);

    double adaptiveAlpha = std::clamp(effWarmth * std::pow(180.0 / effFreq, 0.35), 0.06, 0.34);
    double verticalTau = isBass ? 1.85 : (2.25 - std::clamp((effFreq - 80.0) / 850.0, 0.0, 0.90));
    const double velSustainBoost = 0.78 + 0.42 * static_cast<double>(velNorm);
    verticalTau *= velSustainBoost;
    if (articulation == ArticulationId::PALM_MUTE) {
        adaptiveAlpha = std::min(0.46, adaptiveAlpha * 1.9);
        verticalTau *= 0.28;
    }
    const double effLoopAlpha = isBass ? (adaptiveAlpha * 0.55) : adaptiveAlpha;

    if (preparedState != nullptr) {
        auto installMode = [](ModeState& dst, PreparedVoiceModeState& src) noexcept {
            dst.ring = src.ring.data();
            dst.intDelay = src.intDelay;
            dst.pos = src.pos;
            dst.eta = src.eta;
            dst.lpAlpha = src.lpAlpha;
            dst.loopDecay = src.loopDecay;
            dst.lpPrev = src.lpPrev;
            dst.apX1 = src.apX1;
            dst.apY1 = src.apY1;
        };
        installMode(vert_, preparedState->vertical);
        installMode(horiz_, preparedState->horizontal);
        // Recompute inexpensive scalar coefficients from the actual callback
        // parameters. Prepared rings/transient are independent of gain, pan,
        // duration and warmth; this keeps dynamic comping/polyphony scalars exact.
        auto updatePreparedMode = [this, beta, rr, isBass](ModeState& mode, double fMode,
                                                              double lpAlpha, double tauSec) noexcept {
            const int32_t preparedDelay = mode.intDelay;
            setupModeParameters(mode, fMode, lpAlpha, tauSec, false, beta, rr, isBass, 0.0);
            // Keep the ring's prepared length; recompute the fractional delay
            // coefficient against the exact runtime damping coefficient.
            mode.intDelay = preparedDelay;
            const double exactPeriod = static_cast<double>(sampleRate_) /
                std::clamp(fMode, 28.0, 2600.0);
            const double targetDelay = std::clamp(exactPeriod - lpAlpha, 2.2,
                                                   static_cast<double>(kMaxDelayLine - 4));
            const double fracDelay = std::clamp(targetDelay - preparedDelay, 0.15, 1.15);
            mode.eta = static_cast<float>((1.0 - fracDelay) / (1.0 + fracDelay));
        };
        updatePreparedMode(vert_, effFreq, effLoopAlpha, verticalTau);
        const double preparedHorizFreq = exactPitch ? effFreq : effFreq * std::pow(2.0, 0.75 / 1200.0);
        updatePreparedMode(horiz_, preparedHorizFreq, std::clamp(effLoopAlpha * 0.85, 0.04, 0.30),
                           verticalTau * 1.32);
        transientData_ = preparedState->transient.data();
        transientLen_ = preparedState->transientLen;
    } else if (zone_ != nullptr && zone_->sampleRate > 0 &&
               (static_cast<double>(zone_->pcmMono.size()) / zone_->sampleRate) >
                   (0.230 + static_cast<double>(kMaxDelayLine - 4) / sampleRate_)) {
        // Sample-backed voices capture a complete real-sample period into both
        // rings before the later waveguide handoff. Their initial harmonic
        // excitation and noise transient are overwritten/unused, so only the
        // scalar mode coefficients are needed on the callback.
        setupModeParameters(vert_, effFreq, effLoopAlpha, verticalTau, false, beta, rr, isBass, 0.0);
        const double horizFreq = exactPitch ? effFreq : effFreq * std::pow(2.0, 0.75 / 1200.0);
        setupModeParameters(horiz_, horizFreq, std::clamp(effLoopAlpha * 0.85, 0.04, 0.30),
                            verticalTau * 1.32, false, beta, rr, isBass, 0.65);
        // The first sample-capture pass writes sequentially from ring index 0.
        // Reset cursors/filter history without clearing or synthesizing ring data.
        vert_.pos = horiz_.pos = 0;
        vert_.lpPrev = horiz_.lpPrev = 0.0f;
        vert_.apX1 = horiz_.apX1 = 0.0f;
        vert_.apY1 = horiz_.apY1 = 0.0f;
        transientLen_ = 0;
    } else {
        setupModeParameters(vert_, effFreq, effLoopAlpha, verticalTau, true, beta, rr, isBass, 0.0);
        const double horizFreq = exactPitch ? effFreq : effFreq * std::pow(2.0, 0.75 / 1200.0);
        setupModeParameters(horiz_, horizFreq, std::clamp(effLoopAlpha * 0.85, 0.04, 0.30),
                            verticalTau * 1.32, true, beta, rr, isBass, 0.65);
        if (articulation == ArticulationId::HARMONIC || articulation == ArticulationId::FRET_NOISE) {
            transientLen_ = 0;
        } else {
            buildTransient(beta, effFreq, isBass, rr);
        }
    }

    // Real sample hybrid setup (exactPitch keeps rr=0, centsShift=0, kVelHuman=1.0, allowOrganicVibrato_=false)
    zonePos_ = 0.0;
    hybridSampleAttack_ = false;
    hasLegatoJumped_ = false;
    sampleLpState_ = 0.0f;
    sampleEnvTrack_ = 0.0f;
    handoffLatched_ = false;
    realRmsSq_ = 0.0f;
    wgRmsSq_ = 0.0f;
    handoffScale_ = 1.0f;
    disableWaveguideHandoff_ = false;
    isFretNoise_ = false;
    allowOrganicVibrato_ = false;
    vibRateHz_ = 4.5 + 0.20 * static_cast<double>(rr);
    vibPhaseOffset_ = 0.7 * static_cast<double>(rr);
    palmMuteEnv_ = 1.0f;
    palmMuteDecay_ = 1.0f;
    pickEdgeEnv_ = 0.0f;
    pickEdgePrev_ = 0.0f;
    if (zone_ != nullptr && !isBass &&
        articulation != ArticulationId::HARMONIC &&
        articulation != ArticulationId::HAMMER_PULL &&
        articulation != ArticulationId::FRET_NOISE &&
        articulation != ArticulationId::PALM_MUTE) {
        pickEdgeEnv_ = std::clamp(0.10f + 0.16f * velNorm, 0.08f, 0.28f);
    }

    const float brightFactor = std::clamp(gain * 2.5f, 0.35f, 1.0f);
    sampleLpAlpha_ = std::clamp(
        (1.0f - brightFactor) * 0.14f + std::max(0.0f, static_cast<float>(toneWarmth_) - 0.22f) * 0.18f,
        0.0f, 0.26f
    );

    if (articulation == ArticulationId::FRET_NOISE) {
        isFretNoise_ = true;
        disableWaveguideHandoff_ = true;
        if (zone_ && zone_->articulation == static_cast<uint8_t>(ArticulationId::FRET_NOISE)) {
            zoneBaseRatio_ = (static_cast<double>(zone_->sampleRate) / static_cast<double>(sampleRate_)) *
                             (0.94 + 0.04 * static_cast<double>(rr));
            attackSamples_ = std::min<int32_t>(totalSamples_ / 4, (sampleRate_ * 6) / 1000);
            releaseSamples_ = std::min<int32_t>(totalSamples_ / 3, (sampleRate_ * 35) / 1000);
            sampleLpAlpha_ = 0.14f;
            hybridSampleAttack_ = true;
        } else {
            active_ = false;
            zoneLease_.reset();
            zone_ = nullptr;
            return;
        }
    } else if (articulation == ArticulationId::PALM_MUTE) {
        disableWaveguideHandoff_ = true;
        const bool nativePmZone = (zone_ != nullptr && zone_->articulation == static_cast<uint8_t>(ArticulationId::PALM_MUTE));
        const double tauPm = nativePmZone ? 0.85 : std::clamp(0.165 - (effFreq - 82.0) * 0.00010, 0.115, 0.175);
        palmMuteDecay_ = static_cast<float>(std::exp(-1.0 / (tauPm * static_cast<double>(sampleRate_))));
        if (!nativePmZone) {
            sampleLpAlpha_ = std::clamp(sampleLpAlpha_ + 0.22f, 0.40f, 0.72f);
        } else {
            gain_ *= 1.85f;
        }
        releaseSamples_ = std::min<int32_t>(640, std::max<int32_t>(160, totalSamples_ / 3));
        if (zone_) {
            const double approxMidi = 69.0 + 12.0 * std::log2(effFreq / 440.0);
            const double fineSemi = static_cast<double>(zone_->fineTuneCents) / 100.0;
            zoneBaseRatio_ = (static_cast<double>(zone_->sampleRate) / static_cast<double>(sampleRate_)) *
                             std::pow(2.0, (approxMidi - (static_cast<double>(zone_->midiNote) + fineSemi)) / 12.0);
            hybridSampleAttack_ = true;
        }
    } else if (zone_) {
        const double approxMidi = 69.0 + 12.0 * std::log2(effFreq / 440.0);
        const double fineSemi = static_cast<double>(zone_->fineTuneCents) / 100.0;
        zoneBaseRatio_ = (static_cast<double>(zone_->sampleRate) / static_cast<double>(sampleRate_)) *
                         std::pow(2.0, (approxMidi - (static_cast<double>(zone_->midiNote) + fineSemi)) / 12.0);
        hybridSampleAttack_ = true;
        if (articulation != ArticulationId::HARMONIC && articulation != ArticulationId::HAMMER_PULL) {
            attackSamples_ = 8;
        }
    }

    active_ = true;
}

void WaveguideStringVoice::legatoTo(
    double targetFreqHz,
    float gain,
    ArticulationId articulation,
    int32_t startOffsetInBlock
) noexcept {
    if (!active_ || choking_) return;
    legatoStartFreq_ = currentModFreqHz_;
    targetFreqHz_ = std::clamp(targetFreqHz, 28.0, 2400.0);
    baseFreqHz_ = targetFreqHz_;
    legatoTotalSamples_ = std::max<int32_t>(64, (sampleRate_ * 4) / 1000);
    legatoSamplesRem_ = legatoTotalSamples_;
    hasLegatoJumped_ = true;
    articulation_ = articulation;
    fretTapEnv_ = 0.08f;
    startOffset_ = std::max(0, startOffsetInBlock);
    gain_ = std::max(gain_ * 0.85f, gain * 0.90f);
    // Extend sustain slightly so hammer-on/pull-off rings cleanly
    totalSamples_ = std::max(totalSamples_, renderedSamples_ + static_cast<int32_t>(sampleRate_ * 0.85));
}

bool WaveguideStringVoice::renderBlock(float* outL, float* outR, int32_t frameCount) noexcept {
    if (!active_) return false;

    const int32_t startIdx = std::min(startOffset_, frameCount);
    startOffset_ = 0;
    const int32_t availInBlock = frameCount - startIdx;
    const int32_t rem = totalSamples_ - renderedSamples_;
    const int32_t count = std::min(availInBlock, rem);

    if (count <= 0) {
        if (rem <= 0) {
            active_ = false;
            zoneLease_.reset();
            zone_ = nullptr;
            return false;
        }
        return true;
    }

    const int32_t releaseStart = totalSamples_ - releaseSamples_;
    const int32_t rawAttackPassSamples = (sampleRate_ * 5) / 1000;
    const double slideEnd = sampleRate_ * 0.090;
    const double bendEnd = sampleRate_ * 0.140;
    const double vibStart = sampleRate_ * 0.120;

    for (int32_t i = 0; i < count; ++i) {
        const int32_t sIdx = renderedSamples_ + i;

        // Continuous pitch evolution for Legato, Slide, Bend, Vibrato
        double semiShift = 0.0;
        if (legatoSamplesRem_ > 0) {
            const double t = 1.0 - static_cast<double>(legatoSamplesRem_) / static_cast<double>(legatoTotalSamples_);
            currentModFreqHz_ = legatoStartFreq_ + (targetFreqHz_ - legatoStartFreq_) * t;
            --legatoSamplesRem_;
            updateModePitchOnly(vert_, currentModFreqHz_);
            updateModePitchOnly(horiz_, exactPitch_ ? currentModFreqHz_ : currentModFreqHz_ * std::pow(2.0, 0.75 / 1200.0));
        } else if (articulation_ == ArticulationId::SLIDE) {
            semiShift = (sIdx < slideEnd) ? -2.0 * (1.0 - sIdx / slideEnd) : 0.0;
        } else if (articulation_ == ArticulationId::BEND) {
            semiShift = (sIdx < bendEnd) ? 1.5 * (sIdx / bendEnd) : 1.5;
        } else if (articulation_ == ArticulationId::VIBRATO && sIdx > vibStart) {
            const double tVib = (sIdx - vibStart) / static_cast<double>(sampleRate_);
            const double ramp = std::min(1.0, tVib / 0.10);
            semiShift = 0.18 * ramp * std::sin(2.0 * kPi * 5.4 * tVib);
        } else if (allowOrganicVibrato_ && sIdx > sampleRate_ * 0.24) {
            const double tVib = (sIdx - sampleRate_ * 0.24) / static_cast<double>(sampleRate_);
            const double ramp = std::min(1.0, tVib / 0.22);
            semiShift = 0.036 * ramp * std::sin(2.0 * kPi * vibRateHz_ * tVib + vibPhaseOffset_);
        }

        if (semiShift != 0.0) {
            const double fMod = baseFreqHz_ * std::pow(2.0, semiShift / 12.0);
            currentModFreqHz_ = fMod;
            updateModePitchOnly(vert_, fMod);
            updateModePitchOnly(horiz_, exactPitch_ ? fMod : fMod * std::pow(2.0, 0.75 / 1200.0));
        }

        auto finalizeCapture = [](ModeState& m) noexcept {
            if (m.intDelay <= 0) return;
            float mean = 0.0f;
            for (int32_t k = 0; k < m.intDelay; ++k) {
                mean += m.ring[k];
            }
            mean /= static_cast<float>(m.intDelay);
            for (int32_t k = 0; k < m.intDelay; ++k) {
                m.ring[k] -= mean;
            }
            const int32_t prevPos = (m.pos + m.intDelay - 1) % m.intDelay;
            const float last = m.ring[prevPos];
            m.lpPrev = last;
            m.apX1 = last;
            m.apY1 = last;
        };

        float bodyMix = 0.0f;
        if (hybridSampleAttack_ && zone_) {
            const int32_t zoneFrames = static_cast<int32_t>(zone_->pcmMono.size());
            const double remFrames = static_cast<double>(zoneFrames - 4) - zonePos_;
            auto filterRealSample = [&](float rawSample) noexcept -> float {
                if (sIdx < rawAttackPassSamples) {
                    sampleLpState_ = rawSample;
                    return rawSample;
                }
                sampleLpState_ += (1.0f - sampleLpAlpha_) * (rawSample - sampleLpState_);
                return sampleLpState_;
            };

            if (disableWaveguideHandoff_) {
                if (remFrames > 8.0) {
                    const float rawSample = readSampleZoneHermite(zonePos_);
                    bodyMix = isFretNoise_ ? rawSample : filterRealSample(rawSample);
                    zonePos_ += zoneBaseRatio_;
                }
            } else {
                // Branch A: period-capture real sample directly into waveguide rings with 60ms RMS-matched crossfade
                // strictly before V1.4 160ms tail cosine fadeout
                const double zSr = static_cast<double>(zone_->sampleRate > 0 ? zone_->sampleRate : kDefaultSampleRate);
                const double kFadeStartRem = zSr * 0.230;
                const double kFadeEndRem = zSr * 0.170;

                if (!hasLegatoJumped_ && remFrames >= kFadeStartRem) {
                    const float realSample = filterRealSample(readSampleZoneHermite(zonePos_));
                    realRmsSq_ += 0.0025f * (realSample * realSample - realRmsSq_);
                    zonePos_ += zoneBaseRatio_ * std::pow(2.0, semiShift / 12.0);

                    vert_.ring[vert_.pos] = realSample;
                    vert_.pos = (vert_.pos + 1 >= vert_.intDelay) ? 0 : (vert_.pos + 1);
                    horiz_.ring[horiz_.pos] = realSample;
                    horiz_.pos = (horiz_.pos + 1 >= horiz_.intDelay) ? 0 : (horiz_.pos + 1);
                    bodyMix = realSample;
                } else if (!hasLegatoJumped_ && remFrames >= kFadeEndRem) {
                    if (!handoffLatched_) {
                        finalizeCapture(vert_);
                        finalizeCapture(horiz_);
                        wgRmsSq_ = std::max(realRmsSq_, 1e-8f);
                        handoffLatched_ = true;
                    }
                    const float realSample = filterRealSample(readSampleZoneHermite(zonePos_));
                    zonePos_ += zoneBaseRatio_ * std::pow(2.0, semiShift / 12.0);

                    const float rawWg = 0.82f * stepMode(vert_) + 0.18f * stepMode(horiz_);
                    wgRmsSq_ += 0.006f * (rawWg * rawWg - wgRmsSq_);
                    const float targetScale = std::clamp(
                        std::sqrt((realRmsSq_ + 1e-8f) / (wgRmsSq_ + 1e-8f)), 0.72f, 1.65f
                    );
                    handoffScale_ += 0.015f * (targetScale - handoffScale_);

                    const float u = static_cast<float>(
                        std::clamp((remFrames - kFadeEndRem) / (kFadeStartRem - kFadeEndRem), 0.0, 1.0)
                    );
                    const float fade = static_cast<float>(0.5 * (1.0 - std::cos(kPi * static_cast<double>(u))));
                    bodyMix = realSample * fade + (rawWg * handoffScale_) * (1.0f - fade);
                } else {
                    if (!handoffLatched_) {
                        if (sIdx >= std::max(vert_.intDelay, horiz_.intDelay)) {
                            finalizeCapture(vert_);
                            finalizeCapture(horiz_);
                        }
                        handoffLatched_ = true;
                    }
                    bodyMix = (0.82f * stepMode(vert_) + 0.18f * stepMode(horiz_)) * handoffScale_;
                }
            }
        } else {
            // Branch B: pure waveguide synthesis (exactPitch or fallback)
            const float vSample = stepMode(vert_);
            const float hSample = stepMode(horiz_);
            const float trans = (sIdx < transientLen_) ? transientData_[sIdx] : 0.0f;
            bodyMix = 0.62f * vSample + 0.38f * hSample + trans;
        }

        if (articulation_ == ArticulationId::PALM_MUTE) {
            bodyMix *= palmMuteEnv_;
            palmMuteEnv_ *= palmMuteDecay_;
        }
        if (pickEdgeEnv_ > 1e-4f) {
            const float hpTransient = bodyMix - pickEdgePrev_;
            pickEdgePrev_ = bodyMix;
            bodyMix += hpTransient * pickEdgeEnv_;
            pickEdgeEnv_ *= 0.985f;
        }

        if (fretTapEnv_ > 1e-4f) {
            bodyMix += fretTapEnv_ * std::sin(static_cast<float>(sIdx) * 0.18f);
            fretTapEnv_ *= 0.94f;
        }

        float env = 1.0f;
        if (sIdx < attackSamples_) {
            env = static_cast<float>(0.5 * (1.0 - std::cos(kPi * sIdx / attackSamples_)));
        } else if (sIdx >= releaseStart && releaseSamples_ > 0) {
            const double relPos = static_cast<double>(sIdx - releaseStart) / releaseSamples_;
            env = static_cast<float>(0.5 * (1.0 + std::cos(kPi * relPos)));
        }

        float sample = bodyMix * gain_ * env;
        if (choking_) {
            chokeGain_ = std::max(0.0f, chokeGain_ - chokeStep_);
            sample *= chokeGain_;
        }

        outL[startIdx + i] += sample * gainL_;
        outR[startIdx + i] += sample * gainR_;
    }

    renderedSamples_ += count;
    if (renderedSamples_ >= totalSamples_ || (choking_ && chokeGain_ <= 0.0001f)) {
        active_ = false;
        zoneLease_.reset();
        zone_ = nullptr;
        return false;
    }
    return true;
}

} // namespace guitatuna::engine
