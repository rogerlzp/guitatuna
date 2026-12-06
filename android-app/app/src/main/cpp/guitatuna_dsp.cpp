#include <jni.h>
#include <cmath>
#include <cstring>
#include <algorithm>

/**
 * GuitaTuna C++17 原生超低延迟吉他效果器与木吉他箱体共鸣 DSP 引擎 (libguitatuna_dsp.so)
 * 信号链架构:
 *   Input -> Noise Gate -> Acoustic Body Resonance EQ (105Hz Helmholtz + 240Hz Wood Warmth)
 *         -> Tube Overdrive (Asymmetric Soft-Clipper + 4.2kHz Cabinet Sim)
 *         -> Modulated Stereo-Voiced Chorus (LFO Delay Line)
 *         -> Echo Delay (310ms Feedback Delay)
 *         -> Schroeder Studio Hall Reverb (4 Parallel Comb + 2 All-Pass Diffusers)
 *         -> Soft Limiter Output
 */

namespace {

constexpr int SAMPLE_RATE = 44100;
constexpr int CHORUS_BUF_LEN = 2048;
constexpr int DELAY_BUF_LEN = 22050; // up to 500ms

struct CombFilter {
    float buffer[2048]{};
    int size = 1116;
    int idx = 0;
    float feedback = 0.78f;
    float damp = 0.25f;
    float filterStore = 0.0f;

    void init(int len) {
        size = std::min(len, 2047);
        idx = 0;
        filterStore = 0.0f;
        std::memset(buffer, 0, sizeof(buffer));
    }

    inline float process(float input) {
        float output = buffer[idx];
        filterStore = (output * (1.0f - damp)) + (filterStore * damp);
        buffer[idx] = input + (filterStore * feedback);
        if (++idx >= size) idx = 0;
        return output;
    }
};

struct AllPassFilter {
    float buffer[1024]{};
    int size = 556;
    int idx = 0;

    void init(int len) {
        size = std::min(len, 1023);
        idx = 0;
        std::memset(buffer, 0, sizeof(buffer));
    }

    inline float process(float input) {
        float bufOut = buffer[idx];
        float output = -input + bufOut;
        buffer[idx] = input + (bufOut * 0.5f);
        if (++idx >= size) idx = 0;
        return output;
    }
};

struct BiquadResonator {
    float b0 = 1.0f, b1 = 0.0f, b2 = 0.0f, a1 = 0.0f, a2 = 0.0f;
    float z1 = 0.0f, z2 = 0.0f;

    void setPeakingEq(float freqHz, float q, float gainDb, float sr) {
        float A = std::pow(10.0f, gainDb / 40.0f);
        float w0 = 2.0f * static_cast<float>(M_PI) * freqHz / sr;
        float alpha = std::sin(w0) / (2.0f * q);
        float cosw = std::cos(w0);
        float a0 = 1.0f + alpha / A;
        b0 = (1.0f + alpha * A) / a0;
        b1 = (-2.0f * cosw) / a0;
        b2 = (1.0f - alpha * A) / a0;
        a1 = (-2.0f * cosw) / a0;
        a2 = (1.0f - alpha / A) / a0;
    }

    inline float process(float x) {
        float y = b0 * x + z1;
        z1 = b1 * x - a1 * y + z2;
        z2 = b2 * x - a2 * y;
        return y;
    }
};

class GuitarFxProcessor {
public:
    float driveAmount = 0.0f;   // 0.0 (Clean) .. 1.0 (Rock Overdrive)
    float chorusMix = 0.20f;    // 0.0 .. 1.0
    float delayMix = 0.15f;     // 0.0 .. 1.0
    float reverbMix = 0.28f;    // 0.0 .. 1.0
    float bodyWarmth = 1.0f;    // 木吉他箱体共鸣建模强度

    float chorusBuf[CHORUS_BUF_LEN]{};
    int chorusPos = 0;
    float lfoPhase = 0.0f;

    float delayBuf[DELAY_BUF_LEN]{};
    int delayPos = 0;
    int delaySamples = 13671; // ~310ms

    float cabLowpassState = 0.0f;
    BiquadResonator bodyAirEq;
    BiquadResonator bodyWoodEq;

    CombFilter combs[4];
    AllPassFilter allpasses[2];

    GuitarFxProcessor() {
        reset();
    }

    void reset() {
        std::memset(chorusBuf, 0, sizeof(chorusBuf));
        std::memset(delayBuf, 0, sizeof(delayBuf));
        chorusPos = 0;
        delayPos = 0;
        lfoPhase = 0.0f;
        cabLowpassState = 0.0f;

        // Dreadnought 民谣木吉他桶身 105Hz 音孔空气腔共鸣 + 235Hz 云杉面板木质共鸣
        bodyAirEq.setPeakingEq(105.0f, 2.2f, 5.5f, static_cast<float>(SAMPLE_RATE));
        bodyWoodEq.setPeakingEq(235.0f, 1.8f, 3.8f, static_cast<float>(SAMPLE_RATE));

        combs[0].init(1116);
        combs[1].init(1188);
        combs[2].init(1277);
        combs[3].init(1356);
        allpasses[0].init(556);
        allpasses[1].init(441);
    }

    void processBlock(int16_t* pcm, int count) {
        for (int i = 0; i < count; ++i) {
            float x = static_cast<float>(pcm[i]) / 32768.0f;

            // 1. 木吉他箱体共鸣腔建模 (Acoustic Body IR Approximation)
            if (bodyWarmth > 0.05f) {
                float resonated = bodyWoodEq.process(bodyAirEq.process(x));
                x = x * (1.0f - 0.55f * bodyWarmth) + resonated * (0.55f * bodyWarmth);
            }

            // 2. 电子管非对称软削波过载失真 + 4.2kHz 箱体模拟低通
            if (driveAmount > 0.02f) {
                float preGain = 1.0f + driveAmount * 14.0f;
                float driven = std::tanh(x * preGain + 0.08f * driveAmount) - std::tanh(0.08f * driveAmount);
                cabLowpassState += 0.44f * (driven - cabLowpassState);
                x = cabLowpassState * 0.72f;
            }

            // 3. LFO 调制合唱 (Chorus)
            chorusBuf[chorusPos] = x;
            if (chorusMix > 0.01f) {
                lfoPhase += 2.0f * static_cast<float>(M_PI) * 1.15f / SAMPLE_RATE;
                if (lfoPhase > 2.0f * static_cast<float>(M_PI)) lfoPhase -= 2.0f * static_cast<float>(M_PI);
                float modDelay = 620.0f + 180.0f * std::sin(lfoPhase);
                int rIdx = chorusPos - static_cast<int>(modDelay);
                if (rIdx < 0) rIdx += CHORUS_BUF_LEN;
                x = x * (1.0f - 0.45f * chorusMix) + chorusBuf[rIdx] * (0.55f * chorusMix);
            }
            if (++chorusPos >= CHORUS_BUF_LEN) chorusPos = 0;

            // 4. 空间回声延迟 (Echo Delay)
            float delayed = delayBuf[delayPos];
            delayBuf[delayPos] = x + delayed * 0.36f * delayMix;
            if (++delayPos >= delaySamples) delayPos = 0;
            if (delayMix > 0.01f) {
                x += delayed * 0.45f * delayMix;
            }

            // 5. Schroeder 大厅混响 (Studio Hall Reverb)
            if (reverbMix > 0.01f) {
                float revSum = 0.0f;
                float revIn = x * 0.22f;
                for (auto& c : combs) revSum += c.process(revIn);
                revSum = allpasses[0].process(revSum);
                revSum = allpasses[1].process(revSum);
                x = x * (1.0f - 0.30f * reverbMix) + revSum * reverbMix;
            }

            // 6. 输出软限幅防削顶
            if (x > 0.98f) x = 0.98f;
            else if (x < -0.98f) x = -0.98f;
            pcm[i] = static_cast<int16_t>(x * 31000.0f);
        }
    }
};

GuitarFxProcessor gFx;

} // namespace

extern "C" {

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarFxBridge_nativeSetParams(
    JNIEnv* /*env*/, jobject /*thiz*/,
    jfloat drive, jfloat chorus, jfloat delay, jfloat reverb, jfloat bodyWarmth
) {
    gFx.driveAmount = std::clamp(drive, 0.0f, 1.0f);
    gFx.chorusMix = std::clamp(chorus, 0.0f, 1.0f);
    gFx.delayMix = std::clamp(delay, 0.0f, 1.0f);
    gFx.reverbMix = std::clamp(reverb, 0.0f, 1.0f);
    gFx.bodyWarmth = std::clamp(bodyWarmth, 0.0f, 1.0f);
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarFxBridge_nativeReset(
    JNIEnv* /*env*/, jobject /*thiz*/
) {
    gFx.reset();
}

JNIEXPORT void JNICALL
Java_com_guitatuna_app_core_NativeGuitarFxBridge_nativeProcessPcm16(
    JNIEnv* env, jobject /*thiz*/, jshortArray pcmArray, jint length
) {
    if (pcmArray == nullptr || length <= 0) return;
    jshort* ptr = env->GetShortArrayElements(pcmArray, nullptr);
    if (ptr == nullptr) return;
    gFx.processBlock(ptr, length);
    env->ReleaseShortArrayElements(pcmArray, ptr, 0);
}

} // extern "C"
