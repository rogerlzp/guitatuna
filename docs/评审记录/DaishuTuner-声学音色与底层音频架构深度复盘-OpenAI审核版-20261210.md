# DaishuTuner 声学音色、真实采样管线与 Android 底层音频架构深度复盘（OpenAI 独立审核版）

> **文档日期**：2026-12-10  
> **适用仓库**：`rogerlzp/guitatuna`（分支 `main`）  
> **审核对象**：DaishuTuner 实时音频与声学合成引擎（C++17 + Google Oboe + Android Audio HAL + CC0 `.gbank` 采样管线）  
> **基线提交记录**：
> - `4e30ac81d129eb847ac39cb498c8bc61d8e31007` — *feat(audio): acoustic guitar realism DSP + CC0 V1.4 long-sustain sample pack*
> - `d81436da69e8b489d1f4beb48058707a75675d23` — *feat(audio,ux): acoustic guitar V1.5 DSP + Oboe HAL direct & playability V2*
> - `c904d45198c5ad9ebd972cb170b9134ca7fed85e` — 当前 `HEAD`（含 4-Tab 重构与 AI 琴伴卡片）

---

## 0. 文档目的与客观基线声明

本文档面向外部技术评审（OpenAI / ChatGPT / Codex 独立红队审核），系统整理 DaishuTuner 在解决 **「为什么弹出来的声音不像真实木吉他」** 这一核心痛点过程中，在以下五个维度的技术探索、已落地代码方案、权衡取舍（Tradeoffs）以及尚未解决的声学与硬件瓶颈：

1. **方案 A（物理建模与实时 DSP 混音链）**：C++17 混合采样周期捕获波导（Period-Capture Waveguide）、6 弦交感共鸣、零延迟木腔早反射与扬声器心理声学补偿。
2. **方案 B（100% CC0 真实多采样管线）**：`guitar_v1.gbank`（V1.4.0 内置包）与 `guitar_hd_v2.gbank`（可选高清包）的二进制布局、NSDF 音分校准与 Kotlin 降级解码器一致性修复。
3. **Android OS / 驱动 / 芯片链路分析**：从 App JNI 到 Oboe/AAudio/OpenSL ES、AudioFlinger、Vendor HAL、SmartPA 与手机微扬声器物理局限的全栈分析，以及「Android 端能否/如何自研声卡驱动」的可行性边界。
4. **红队自审（已知缺点与工程债务）**：坦诚暴露目前 DSP/采样架构中的短板，不将程序自测包装成商业声学认证。
5. **8 个定向开放评审问题**：供 OpenAI 给出针对性的重构建议与优先级裁决。

> **客观基线声明**：通过 V1.4 -> V1.5 的迭代，引擎相比早期“短采样 + 纯合成尾音 + 激进扬声器高通”版本在木吉他低频腔体感、起音瞬态和延音真实度上有显著改善；但受限于 **4-bit IMA-ADPCM 底噪、12 锚点变调共振峰偏移、以及未完成真机多机型双盲 ABX 与商业吉他录音棚光谱包络基准对比**，当前仍属于工程化高保真阶段，尚需声学层面与产品听感层面的进一步验证。

---

## 1. 问题根因复盘：为什么早期「弹起来不像木吉他」？

在对源码与声学频谱逐层排查后，我们定位了 5 个叠加导致“塑料/合成味”与“单薄感”的根因：

1. **真实采样过短导致的“半途塌陷”**：早期内置采样区长度约 1.15s，且缺少足够的延音能量；当音符超过约 0.9s 后被迫过早衰减并切换至简化波导尾音，出现明显的质感断层。
2. **扬声器模式过度切低频（误杀吉他基频与共鸣腔）**：Dreadnought 木吉他 6 弦空弦 E2 基频为 `82.41 Hz`，箱体空气 Helmholtz `T(1,1)` 共振在 `100–120 Hz` 附近。早期手机外放保护链路高通偏激进，直接削掉了木吉他最核心的“胸腔厚实感”。
3. **拨弦起音瞬态与静谧延音缺失活性**：缺失强力度拨片的瞬态边缘锐度（Pick Edge），拨单音后缺乏其他开放空弦随箱体振动产生的交感泛音共鸣（Sympathetic Resonance）。
4. **混响/箱体脉冲的块延迟梳状滤波陷阱**：早期研究若在原声吉他总线直接做 `512` 样本分块 FFT 卷积（48kHz 下约 `10.67 ms`），当干湿信号混合或响应含直达脉冲时极易引入 `~93.75 Hz` 周期的梳状 slapback 金属味。
5. **Kotlin fallback 引擎静音回退与 Android 系统劣化**：
   - Kotlin 回退引擎 `AndroidGuitarAudioEngine` 早期无法解码 `codec=2`（IMA-ADPCM）的 `guitar_v1.gbank`，在 JNI 未就绪设备或单元测试场景会静默退回纯合成声波。
   - Android 系统层 `AudioFlinger` 重采样（SRC）、厂商默认开启的 `Spatializer`/杜比全景声后处理、蓝牙 A2DP 编码延迟与手机 `1–2W` 微扬声器物理截止频率（`~180 Hz` 以下滚降），共同压缩了真实吉他的泛音动态。

---

## 2. 端到端实时音频架构总览

### 2.1 信号流与线程边界图

```mermaid
flowchart TD
    UI["Compose UI & GPL1 Compiler<br/>Play-Along / VirtualGuitar / Tuner"] --> Router{"AudioEngineFactory"}
    Router -->|"Primary (NDK Ready)"| NativeKt["NativeOboeAudioEngine.kt<br/>AudioDeviceCallback 路由检测"]
    Router -->|"Fallback / Robolectric"| LegacyKt["AndroidGuitarAudioEngine.kt<br/>IMA-ADPCM 解码 + AudioTrack"]

    NativeKt -->|"JNI (ReentrantReadWriteLock)"| Oboe["OboeAudioDriver.cpp<br/>AAudio/OpenSL ES LowLatency Exclusive->Shared"]
    Oboe -->|"RT Audio Callback (Zero Heap Alloc)"| Core["AudioEngineCore.cpp"]

    subgraph RT ["C++17 Real-Time Engine Core (48kHz)"]
        CmdQ["SPSC Cmd Queue &<br/>3-Slot Triple-Buffered GPL1"] --> Core
        SBank["SampleBank.cpp<br/>Atomic Pointer Swap + Epoch Reclamation<br/>guitar_v1.gbank / OTA active.gbank"] --> Voices["WaveguideStringVoice.cpp (Poly Voices)<br/>Branch A: Real Sample + Period-Capture WG<br/>Branch B: ExactPitch Pure WG (Tuner Ref)"]
        Core --> Symp["6-String Sympathetic Resonator<br/>E2 A2 D3 G3 B3 E4"]
        Voices --> Bus["MixingBus.cpp"]
        Symp --> Bus
        Bus -->|"Acoustic: 6-Tap Prime Early Refl + Schroeder AP<br/>Electric: 1024-pt Partitioned Cab IR + tanh"| Master["Master Bus<br/>Spk Exciter / 4x4 Hadamard FDN / K-Weight Servo / 4x OS Limiter"]
    end

    Master -->|"Stereo Float PCM"| HAL["Android Audio HAL / ADSP / SmartPA / USB DAC"]
```

### 2.2 核心音频模块与文件索引

| 层级 | 仓库相对路径 | 核心职责与实时约束 |
| :--- | :--- | :--- |
| **Android 音频驱动** | `android-app/app/src/main/cpp/engine/platform/android/OboeAudioDriver.cpp` | 管理 Oboe `Exclusive -> Shared` 流、断流自动重连、XRun 动态升缓冲、`framesPerBurst` 对齐与后台控流线程 |
| **JNI 安全桥接** | `android-app/app/src/main/cpp/engine/platform/android/GuitarEngineJni.cpp` | 暴露 C++ 生命周期、`.gbank` 载入、`GPL1` 二进制计划注入、音色模式/增益控制与 12 维诊断快照 |
| **引擎核心调度** | `android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp` | SPSC 无锁指令队列、三缓冲乐谱槽、扫弦微时序抖动、同弦 `14ms` choke、Hammer/Pull 连音复用与 6 弦交感共鸣 |
| **弦声物理合成器** | `android-app/app/src/main/cpp/engine/src/WaveguideStringVoice.cpp` | Hermite 插值采样回放、周期捕获（Period Capture）到双极化波导的 RMS 对齐切换、`PickEdge` 瞬态、PalmMute/Harmonic/Slide/Bend |
| **混音与母带总线** | `android-app/app/src/main/cpp/engine/src/MixingBus.cpp` | 原声木腔零延迟早反射、电吉他 2x12/4x12 分块 FFT 卷积箱体、Schroeder 全通立体声、4x4 FDN 混响、K 加权响度伺服与 4x 过采样真实峰值限制器 |
| **真实采样资产库** | `android-app/app/src/main/cpp/engine/src/SampleBank.cpp` | 解析 `GBNK` v1（`PCM16_LE` 与 `IMA_ADPCM`）、CRC32 校验、原子指针发布与 Epoch 延迟安全回收 |
| **数据结构契约** | `android-app/app/src/main/cpp/engine/include/EngineTypes.h` | `32B GbankHeader`、`24B GbankZoneEntry`、`32B EngineCommand`、`EngineDiagnosticsSnapshot` 严格 POD 静态断言 |
| **Kotlin 控制与路由** | `android-app/app/src/main/java/com/guitatuna/app/core/NativeOboeAudioEngine.kt` | `AudioDeviceCallback` 识别 USB DAC/有线/蓝牙/扬声器并自动控制 `SpeakerOpt`、懒启动 Oboe、500ms 静音省电休眠 |
| **Kotlin 回退引擎** | `android-app/app/src/main/java/com/guitatuna/app/core/AndroidGuitarAudioEngine.kt` | 纯 Kotlin `AudioTrack` 回退通道，补齐与 C++ 完全同算法的 `IMA-ADPCM` `.gbank` 解码器，消除音色断崖 |
| **CC0 打包工具链** | `data/scripts/build_cc0_gbank_v1.py` / `build_hd_gbank_v2.py` / `studio-backend/sample_pack_builder.py` | 强制许可证门禁（仅放行 CC0/PD/MIT/Apache-2.0）、NSDF 基频校音 `\|cents\| <= 2.0`、预均衡与 IMA-ADPCM 打包 |
| **离线宿主基准测试** | `android-app/app/src/main/cpp/engine/host_tests/EngineOfflineBenchTest.cpp` | 验证 RT 堆零分配（`RealtimeAllocHook`）、30 秒复音压测、音区全覆盖、频谱低频占比与延音 RMS 平滑度 |

---

## 3. 方案 A：C++17 声学物理建模与混音总线（V1.4 → V1.5）

### 3.1 混合采样 + 双极化波导 Period-Capture Handoff

早期“采样+合成混合”最大的问题在于交接处：直接切波导会出现音色与音量台阶，不切则在采样末尾直接截断。`WaveguideStringVoice` 的现行策略如下：

1. **真实采样阶段与 5ms 原生瞬态放行**：通过 4 点三次 Hermite 插值（`readSampleZoneHermite`）变调回放高保真采样；前 `5 ms`（`rawAttackPassSamples`）完全绕过单极点低通，原封不动保留真实拨片擦弦噪点。
2. **动态 Pick Edge 瞬态加强（V1.5）**：针对非闷音/非泛音的真实吉他拨弦，在进入包络前加入高通微分信号 `bodyMix += (bodyMix - pickEdgePrev_) * pickEdgeEnv_`，初值随力度 `velocity` 线性缩放（`0.08..0.28`，每样本按 `0.985` 指数衰减），凸显钢弦指弹/拨片击弦质感。
3. **周期捕获与 RMS 匹配平滑交接（Branch A）**：在 `V1.4` `160 ms` 尾部渐出启动之前（剩余帧 `230 ms` 到 `170 ms` 窗口），引擎持续把正在播放的真实采样写入垂直/水平双极化波导延迟环（`vert_.ring` / `horiz_.ring`）；进入 `[230ms, 170ms]` 交接窗口时锁存去直流偏移并执行 `60 ms` 余弦交叉淡入淡出，同时利用实时跟踪的 `realRmsSq_` 与 `wgRmsSq_` 动态计算响度匹配比例 `handoffScale_`（限幅 `[0.72, 1.65]`）。
4. **`exactPitch` 安全隔离（调音台参考音防漂移）**：当播放调音台标准音高参考音时，强制 `exactPitch = true`、`rr = 0`、`centsShift = 0.0`、关闭随机微颤音并走纯双极化波导 Branch B，保证调音基准频率 0 音分漂移。

核心实现片段（`android-app/app/src/main/cpp/engine/src/WaveguideStringVoice.cpp` L500–568）：

```cpp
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
```

### 3.2 6 根开放弦交感共鸣引擎（Sympathetic String Resonator）

真实木吉他每拨响一个音，琴桥都会把少量振动能量传给未按下的其他 5 根/6 根空弦，形成标志性的“箱体空气余韵”。我们在 `AudioEngineCore.cpp` 中为原声吉他总线并联了 6 条定频低阻尼波导环（`82.41, 110.0, 146.83, 196.0, 246.94, 329.63 Hz`），激励系数 `0.0022f`，再以 `0.11f` 比例伴随声像矩阵回混，电吉他模式下自动旁路（L808–828）：

```cpp
if (timbreMode_ != TIMBRE_ELECTRIC_CLEAN && timbreMode_ != TIMBRE_ELECTRIC_DRIVE) {
    static constexpr float kSympPanL[6] = {0.82f, 0.78f, 0.74f, 0.68f, 0.63f, 0.58f};
    static constexpr float kSympPanR[6] = {0.58f, 0.63f, 0.68f, 0.74f, 0.78f, 0.82f};
    for (int32_t i = 0; i < numFrames; ++i) {
        const float exc = (gtrBusL_[i] + gtrBusR_[i]) * 0.5f * 0.0022f;
        float sympL = 0.0f;
        float sympR = 0.0f;
        for (size_t s = 0; s < 6; ++s) {
            auto& st = sympStrings_[s];
            const float d = st.ring[st.pos];
            st.lp += 0.30f * (d - st.lp);
            st.ring[st.pos] = st.lp * st.decay + exc;
            st.pos = (st.pos + 1 >= st.delay) ? 0 : (st.pos + 1);
            sympL += d * kSympPanL[s];
            sympR += d * kSympPanR[s];
        }
        gtrBusL_[i] += 0.11f * sympL;
        gtrBusR_[i] += 0.11f * sympR;
    }
}
```

### 3.3 扫弦人声化与同弦物理约束

在 `AudioEngineCore::triggerStrum` 与 `allocateStringVoice` 中：
- **非线性扫弦时距与微抖动**：下扫从 `18 ms` 向高音弦平滑加速收窄（`std::max(0.010, 0.018 - idx * 0.0014)`），上扫仅扫高音 4 弦（`10 ms` 间隔）；叠加基于种子哈希的 `±1.8 ms` 时间微抖动与 `±4%` 力度微抖动，避免机械等距竖琴感。
- **同弦独占制音（14ms Choke）与击勾弦复用**：同一 `stringChannel`（1..6 弦）新音触发时触发前音 `14 ms` 制音衰减；`ArticulationId::HAMMER_PULL` 复用当前在响弦声音并执行 `4 ms` 平滑滑频与轻微指板敲击瞬态 `fretTapEnv_`。
- **主奏旋律动态闪避（Lead Ducking）**：伴奏吉他根据主音总线包络触发最多 `16%` 闪避，保证主旋律在多声部混音中清晰不糊。

### 3.4 零延迟木腔早反射、立体声成像与扬声器心理声学母带链

`MixingBus.cpp` 在原声吉他与母带链路上做出了多项关键工程决策：

1. **原声与电声分治**：
   - **电吉他模式（`ELECTRIC_CLEAN_2X12` / `ELECTRIC_DRIVE_4X12`）**：使用零动态内存分配的 `1024-pt`（2 个 `512` 分块）复数 FFT 卷积箱体 IR，并在 Drive 模式引入偏置双曲正切电子管过载与 860Hz 中频推动。
   - **原声吉他模式**：**刻意放弃了 512 样本分块 FFT 卷积**（避免 `10.67 ms` 块延迟带来的金属梳状反射），改用 6 个素数微延迟抽头（`0.65 ms–7.77 ms`：`kTapL={31,73,131,193,269,347}`、`kTapR={43,97,151,223,293,373}`）叠加经 `3.8 kHz` 木腔阻尼低通的早期反射，再通过单声道折叠兼容的两级 Schroeder 全通立体声扩散器拓宽声场。
2. **双路 EQ 防止“双重箱体浑浊”**：当 `realGuitarSamplesActive_ == true`（真实 CC0 录音本身已携带实录木吉他箱体共鸣）时，旁路 8 阶合成箱体共振滤波器组 `gtrBodyL_/R_`，仅做温和的 `280Hz/-1.0dB`、`720Hz/-1.8dB`（伴奏动态混入）和 `3600Hz/+0.5dB` 修整（L699–783）：

```cpp
const bool realActive = realGuitarSamplesActive_;
// 6 prime early-reflection taps (0.7ms..7.1ms, strictly zero 512-sample block lag -> zero comb slapback)
static constexpr int32_t kTapL[6] = {31, 73, 131, 193, 269, 347};
static constexpr int32_t kTapR[6] = {43, 97, 151, 223, 293, 373};
static constexpr float kTapW[6] = {0.26f, -0.22f, 0.18f, -0.15f, 0.12f, -0.09f};
...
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
```

3. **手机微扬声器“缺基频心理声学激励器” + ITU-R BS.1770 K-Weighted 响度伺服（V1.4–V1.5）**：
   - 将扬声器保护高通从激进截断重构为更保底气的级联保护，同时用 `170 Hz` 低通提取超低频能量，经 `std::tanh(lp2State_ * 1.35f)` 产生奇次谐波并经 `220 Hz–680 Hz` 带通叠回（`0.14f`），让手机小喇叭利用人耳“缺失基频听觉错觉”感知到 E2 的厚重感：
```cpp
if constexpr (SpkMode) {
    const float mono = 0.5f * (dryL + dryR);
    lp1State_ += bassLpCoeff_ * (mono - lp1State_);
    lp2State_ += bassLpCoeff_ * (lp1State_ - lp2State_);

    const float driven = std::tanh(lp2State_ * 1.35f);
    const float hp = excHpf_.process(driven);
    excLpState_ += excLpCoeff_ * (hp - excLpState_);

    const float spkL = spkHpf2L_.process(spkHpf1L_.process(dryL));
    const float spkR = spkHpf2R_.process(spkHpf1R_.process(dryR));

    const float harmonicLift = excLpState_ * 0.14f;
    dryL = spkPresL_.process(spkL + harmonicLift);
    dryR = spkPresR_.process(spkR + harmonicLift);
}
```
   - 尾部使用 4×4 Hadamard FDN 混响（`revSend` 经 `220 Hz` HPF 保持 Kick/Bass 全干不糊）、两级动态控制（`0.4 ms` 瞬态捕捉器 + `2.0:1` 胶水压缩）、以及 `O(1)` 单调队列 `4x` 多相 FIR 过采样 True-Peak 限制器（外放上限 `kSpkTruePeakCeiling`，耳机模式 `kTruePeakCeiling` 约 `-1.0 dBFS` `0.8913`）。外放模式下并行运行一对 ITU-R BS.1770 K 加权滤波参考支路，以伺服增益 `spkMatchGain_`（`[0.80, 1.45]`）稳住外放响度不因切超低而发虚。

---

## 4. 方案 B：100% CC0 真实多采样管线与 `.gbank` 架构

### 4.1 资产清单与授权合规

| 资产包 | 内置/可选 | 体积与编码 | 覆盖明细与合法开源来源 |
| :--- | :--- | :--- | :--- |
| **`guitar_v1.gbank` (V1.4.0)** | 内置 APK `assets/samples/` | `5,832,677 B` · 48kHz 单声道 4-bit IMA-ADPCM · `123` 音区 | **0 尼龙吉他 V1.4**：14 锚点 (`E2..G5`) × 2 校准力度层，`2.10–2.25s` 延音（`freepats/spanish-classical-guitar`，CC0-1.0）<br>**1 指弹贝斯 V1.4**：11 原生锚点 (`E1..A3`，最大变调 0 半音)，`1.45s`（`karoryfer.growlybass`，CC0-1.0）<br>**2 原声鼓组 V1.2**：12 音区（`sfzinstruments/virtuosity_drums`，CC0-1.0）<br>**3 钢弦吉他 V1.4**：12 锚点 × 3 校准力度 × 2 RR = `72` 音区，`2.15–2.40s` 延音（Meta Open Sound Steel Guitar，CC0-1.0） |
| **`guitar_hd_v2.gbank`** | 可选高清下载包（`build_hd_gbank_v2.py`） | 隔离于 `studio-backend/generated_packs/`，支持热载入 `ota_audio/active.gbank` | 扩展尼龙吉他至 24 锚点（0 半音变调），钢弦升级为 4 力度层（96 音区），新增电吉他清音（ID 4）与过载（ID 5）（`karoryfer.black-and-green-guitars`，CC0-1.0）含 `PALM_MUTE` 与 `FRET_NOISE` |

### 4.2 二进制格式、CRC 校验与 RT-Safe 热切换

`EngineTypes.h` 中定义了零拷贝 POD 二进制契约：
- **`GbankHeader`（32 bytes）**：`magic = 0x4B4E4247 ("GBNK")`, `version = 1`, `codec`（`0=PCM16_LE`, `2=IMA_ADPCM`）, `entryCount`, `sampleRate`, `payloadOffset`, `payloadBytes`, `flags`, `crc32`。
- **`GbankZoneEntry`（24 bytes）**：`instrumentId`, `midiNote`, `velMin..velMax`, `rrIndex`, `articulation`, `sampleRateOverride`, `dataOffset`, `dataBytes`, `frameCount`, `attackSamples`, `fineTuneCents`。

C++ 端 `SampleBank::loadGbankV1`（`SampleBank.cpp` L213–265）校验边界与 Payload `CRC32`，在非实时线程把全量 ADPCM 解码为 `std::vector<float>`，通过 `activeStorage_.exchange(next, std::memory_order_acq_rel)` 原子切换，旧 `SampleBankStorage` 通过 `rtEpoch_` 与至少 `10 秒` 安全时间窗在确认无任何声部或回调引用后释放，避免在 RT 音频线程持锁或 `delete`。

### 4.3 打包预校准与 Kotlin 回退引擎对齐

- **Python 构建门禁**（`data/scripts/build_cc0_gbank_v1.py`、`studio-backend/sample_pack_builder.py`）：
  - 许可证拦截器硬性拒绝任何 GPL / AGPL / CC BY-NC* 来源；
  - 裁剪前导静音但保留 `~1 ms`（48 样本）拨片/摩擦前沿，并用 Cubic Hermite 重采样精确校音至 NSDF 基频误差 `|cents| <= 2.0`。
- **Kotlin 回退解码补齐（Commit `4e30ac8`）**：修复了此前 `AndroidGuitarAudioEngine.kt` 只能加载旧版 WAV 或未解码 ADPCM 的缺口，在 `AndroidGuitarAudioEngine.decodeImaAdpcmBlock`（L392–433）按字节位严格对齐 C++ `decodeImaNibble`，并经 `AndroidGbankFallbackDecoderTest` 验证在无 NDK 环境下亦可真实解码 `guitar_v1.gbank` 发出真实钢弦/尼龙采样音色。

---

## 5. Android 系统栈、芯片/驱动限制与「自研声卡驱动」可行性边界

在工程演进中，我们针对用户提出的问题——*“能否从 Android 手机系统、芯片、硬件声卡驱动底层思考，自己结合一个声音驱动来逼近真吉他”*——进行了架构级梳理，现状与边界如下：

### 5.1 Android 音频 5 层链路与现行优化（已上线代码）

```
[App C++ DSP Core] -> [Oboe (AAudio MMAP / OpenSL ES)] -> [AudioFlinger] -> [Vendor Audio HAL + Hexagon ADSP] -> [Codec / SmartPA / 1.5W Micro-Speaker]
```

我们在 `OboeAudioDriver.cpp` 与 `NativeOboeAudioEngine.kt` 中已经把标准 NDK/HAL 通道打磨到接近官方低延迟上限：
1. **HAL 直通参数声明**（`OboeAudioDriver.cpp` L32–44）：
   - `PerformanceMode::LowLatency` + `SharingMode::Exclusive`（独占 MMAP 直通绕开部分混音缓冲，失败自动降级 `Shared`）；
   - `SampleRate = kUnspecified`（强制贴合设备 HAL 原生硬件时钟如 48kHz，规避 AudioFlinger 劣质软件 SRC）；
   - `Usage::Game` + `ContentType::Music` + **`SpatializationBehavior::Never`**（显式告知 Android 13+ 系统**禁止对吉他弹奏施加虚拟环绕/头部追踪染色**）；
   - `AudioDeviceCallback`（`NativeOboeAudioEngine.kt` L186–230）：实时监听插拔 `USB DAC / Audio Interface`、`Wired Headset`、`Bluetooth`、`Built-in Speaker`——接入 USB 声卡或有线耳机时自动关闭外放窄带补偿，让完整 82Hz 木腔能量直出。
2. **XRun 自适应调优与零空转省电**：初始化设定 `framesPerBurst × 2`（超低缓冲），回调检测到 XRun 时通过后台控制线程动态向 `burst × 6` 阶梯平滑扩容；空闲 `500 ms` 自动 `pause` Oboe 流以释放独占硬件与电量。

### 5.2 「自研声卡驱动」在非 Root 商业 Android 上的真实边界

| 技术路线 | 原理 | 非 Root 商业机可行性 | 对木吉他音色的真实收益与局限 |
| :--- | :--- | :--- | :--- |
| **1. 替换手机内置喇叭内核驱动 / ALSA / SmartPA** | 直接修改 `/dev/snd/pcm*` 或重写高通 QDSP6 / SmartPA 保护参数 | ❌ **不可行**（SELinux + `audio` 组权限隔离 + dm-verity 签名校验，且盲目旁路 SmartPA 温控会烧毁微型扬声器振膜） | 无法落地消费级 Play Store / 国内安卓商店分发 |
| **2. 自研用户态 USB Audio Class (UAC 1.0/2.0) 声卡驱动** | 通过 Android `UsbManager` 申请 USB Host 权限，在 C++ 用户态走 `USBDEVFS_SUBMITURB` 等时传输（Isochronous）直驱外置 USB-C 声卡 / 吉他声卡，**完全绕过 Android AudioFlinger / SRC / 厂商音效** | ✅ **技术上 100% 可行**（已有商业先例，如 Audio Evolution / USB Audio Player PRO） | 仅针对接了 USB-C DAC/声卡的进阶玩家有收益（24-bit/96kHz bit-perfect 零系统染色、超低往返延迟）；**无法改善纯手机外放音质**，且需维护大量厂商 USB 设备 Quirks |
| **3. 端侧硬件物理天花板 vs 声学模型重塑** | 接受手机微扬声器物理尺寸（`~180Hz` 以下声压急剧滚降）这一客观约束，集中优化上游音源真实度与心理声学 | ✅ **全机型普适、高 ROI** | 真正决定“像不像真吉他”的核心瓶颈：**不是驱动传输层丢了真吉他的味道，而是发声之前的“真实声源激励 × 箱体真实冲激响应 × 频段分配”还不够逼真** |

---

## 6. 客观优缺点与已知技术债（红队自审表）

以下清单直面当前实现中的工程弱点与声音瑕疵，供外部模型优先打击与给分评估：

| 维度 | 当前方案亮点 (Pros) | 客观短板与潜在缺陷 (Cons / Flaws) | 影响等级 |
| :--- | :--- | :--- | :--- |
| **采样编码格式** | `guitar_v1.gbank` 体积压至 `5.83 MB`，全包 123 音区；4-bit IMA-ADPCM 极简解压无外部库专利风险 | IMA-ADPCM 仅 4-bit 差分量化，在长延音（1.5s–2.4s）低电平尾段量化信噪比恶化明显，高音扫弦尾部可能存在轻微“沙沙/颗粒”量化底噪；目前全量解压常驻 float 内存也限制了进一步扩大高清包 | **High** |
| **木吉他箱体共振模型** | 刻意避开了 512 样本 FFT 块延迟梳状回声，采用 6 素数无延迟早反射抽头 | `6` 个素数延时抽头（`kTapL/R`）无法复现真实云杉面板/玫瑰木背侧板复杂密集模态分布（`100–600 Hz` 密集峰谷），其“木腔感”仍弱于真实吉他箱体冲激响应（Measured Dreadnought / OM Body IR）的**零延迟直达卷积** | **High** |
| **混合波导交接算法** | Period-Capture 让采样无缝注入波导环，RMS 伺服消除交接响度跳变 | 1）未在捕获窗口内对齐非谐波性（Inharmonicity）与基频零相位，部分和弦高音或揉弦状态下交接瞬间仍可能存在微小相位色散；<br>2）`WaveguideStringVoice` 当前在真实采样阶段把完全相同的 `realSample` 同时写入 `vert_.ring` 和 `horiz_.ring`（L512–515），导致交接后两路极化仅靠极微小的频差与系数区分，双极化拍频立体特征部分退化 | **Medium-High** |
| **变调锚点与共振峰偏移** | 12 锚点（每 3 半音 1 个）兼顾包体；比合成弦乐逼真大幅提升 | 在 `±1.5` 半音变调时（尤其钢弦向上/向下推 `1.5` 半音），**直接做时域重采样会连带移动真实录音里的吉他箱体共振峰（Formant Shift）**，导致某些音听起来像“小尺寸玩具琴”或“过大的大琴箱” | **Medium** |
| **交感共鸣固定化** | 实时 6 弦空弦物理共鸣提升连奏空气感 | 目前 6 根共鸣弦始终锁定为标准开放音高，**未感知和弦/指板实际按弦状态（Fret-Aware Damping）**：当左手闷掉某些弦或改用 Capo/特殊调弦（如 Drop D）时，开放弦仍按固定空弦频率响应，乐理与声学严谨度不足 | **Medium** |
| **小喇叭心理声学失真风险** | `tanh` 谐波激励有效增强 E2 低音在手机上的存在感 | 直接对 `170Hz` 低通信号做无分段 `tanh` 饱和后按固定 `0.14` 叠回主干，多根低音弦与 Kick 同时在扬声器模式发声时可能产生**互调失真（IMD）**，使混音下中频变浑浊 | **Medium** |
| **电吉他/贝斯支持与测试基准** | `guitar_hd_v2.gbank` 与 `MixingBus` 已经具备 Clean/Drive Cab 卷积架构 | 1）基础 APK 默认仍只带 Nylon/Steel/Bass/Drums，电吉他仅在外部下载包；<br>2）`EngineOfflineBenchTest` 目前主要验证了“不崩溃、零分配、低频占比 >= 8%、不削波”，**缺少与真实录音棚吉他（如 Martin D-28 / Taylor 814ce 干声+近场麦克风参考集）的客观声学距离指标（如 MCD / Spectral Envelope Distance / Multi-band T60）与真机多型号盲听 ABX 数据** | **High** |

---

## 7. 现有自动化测试与复现路径

### 7.1 Android Gradle 单元测试与包体构建

在 `/Users/zhengpingli/work/guitatuna/android-app` 执行：
```bash
JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-17.jdk/Contents/Home \
  ./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```
最近一次（Commit `c904d45`）完整跑通 **18 个测试类、76 项单元测试全部 PASS（0 failures, 0 skipped）**，核心音频相关覆盖包括：
- `AudioQualityUpgradeUnitTest`（3 项）
- `AndroidGbankFallbackDecoderTest`（3 项：验证 Kotlin 回退引擎逐比特复现 C++ IMA-ADPCM 解码及音区优先级选择）
- `GuitarAudioEngineContractTest`（5 项）
- `VirtualGuitarPlayabilityV2Test`（3 项）
- `TunerRegressionSuiteTest`（5 项）

### 7.2 C++ 宿主离线声学基准测试

源码位于 `android-app/app/src/main/cpp/engine/host_tests/EngineOfflineBenchTest.cpp`（包含 10 项全链路校验）：
- `testSampleAccurateDrumTiming`：验证 `GPL1` 事件跨不规则回调分块（`96/128/192/256/333`）样本级精准触发；
- `testThirtySecondZeroAllocPolyphonicAndExport`：验证 30 秒高并发复音渲染下 **实时线程堆分配计数 `getRealtimeAllocCount() == 0`**；
- `testElectricDualCabIrConvolution`：验证 Clean 2x12 与 Drive 4x12 卷积输出；
- `testSpeakerRefRingConcurrencyProtocol`：验证 SPSC 参考环并发一致性；
- `testAcousticRealismSpectralAndSustain`（配合 `--gbank android-app/app/src/main/assets/samples/guitar_v1.gbank`）：实测 Steel E2 (`82.41 Hz`) 外放与耳机模式下峰值 `0.04 < peak <= 0.8913`、`70–165 Hz` 低频木腔基频能量占比 `>= 8%`、且 `1.4s–1.7s` 延音有效值 `> 0.004` 与单步跃迁平滑（`< 0.08f`）。

---

## 8. 提请 OpenAI 重点审核的 8 个开放问题

请审核模型结合上方源码细节与架构权衡，对以下问题给出直接、可落地的架构级批示与优先级排序：

1. **零延迟真实木吉他箱体冲激响应（Zero-Latency Body IR）怎么上最好？**  
   目前原声吉他用 6 个素数抽头代替了分块 FFT 卷积以避免 512-sample 延迟。若引入开源 CC0 真实木吉他箱体 IR，应当采用 **零延迟非均匀分块卷积（Direct-Form 头 64–128 样本时域 FIR + 尾部更大块 FFT 卷积）**，还是用 **最小相位 IIR/二阶共振滤波器组拟合真实 IR**，哪条路在移动端 CPU 功耗与音色逼真度上性价比最高？
2. **关于 IMA-ADPCM 尾音底噪与采样包格式升级**：  
   当前包体为 `5.83 MB`（4-bit IMA-ADPCM）。为了彻底消除 `1.5s–2.4s` 长延音尾段量化底噪，同时不把基础 APK 撑爆，应选择 **Ogg Vorbis / Opus 流式预解码**、**仅对拨弦前 120ms 用无损 PCM16 + 尾段高质量压缩/波导接管**、还是 **分块自适应浮点缩放（Block-Normalized PCM8/ADPCM）**？
3. **解决 ±1.5 半音变调导致的箱体共振峰偏移（Formant Shift）**：  
   若不大幅增加锚点数到 24 个/全品格，是否值得将**输入 CC0 吉他样本先通过逆滤波提取“近似干弦激励”（去箱体共振）**再做音高重采样，最后统一送入同一个真实的木吉他 Body IR？这在工程上是否可行、会带来多大相位风险？
4. **重构 `WaveguideStringVoice` Period-Capture Handoff**：  
   针对“同一采样同时灌入 `vert_.ring` 和 `horiz_.ring` 导致双极化耦合退化”与潜在的捕获相位接缝，如何重构该捕获器以在不引入爆音前提下恢复真正的双极化拍频与自然泛音衰减？
5. **交互式吉他（弹奏/扫弦/Capo/Drop D）下的 Fret-Aware 交感共鸣**：  
   当前 6 弦交感共鸣是固定空弦频率。应如何在保持 RT 线程零分配和 O(1) 复杂度的前提下，根据当前和弦指法/调弦动态调整 6 根共鸣弦的目标频率与阻尼（如已按弦按在更高品位或手掌闷音）？
6. **微扬声器心理声学低频激励器的 IMD 控制**：  
   目前直接用宽带低通 `170Hz -> tanh -> 220..680Hz` 叠加产生泛音。在高密度伴奏下为抑制互调失真（IMD），是否应改用 **多带/追踪基频的精确 2 次+3 次谐波合成（或基于输入瞬时包络调制）** 替代静态 `tanh`？
7. **用户态 USB Audio Class (UAC) 驱动的 ROI 裁决**：  
   对于一个大众向个人吉他练习+调音 App，投入精力在 Android 端自研用户态 USB-C UAC 等时传输驱动的真实回报如何？还是应该优先完善 **Oboe 设备白名单 quirks（规避特定国产 Android 机型 `Exclusive` 模式爆音/无效采样率）**？
8. **商业级声学客观评测闭环怎么建？**  
   在没有专业录音棚人工团队的情况下，除了现有的 `EngineOfflineBenchTest`（仅测峰值与低频能量比），最值得纳入 CI Gate 的客观声学真实度基准是什么？（例如与 CC0 专业木吉他干声对照的 **Mel-Cepstral Distortion (MCD)、分频带 T60 衰减斜率曲线、非谐波性（Inharmonicity）包络拟合、瞬态起音锐度对比**？）
