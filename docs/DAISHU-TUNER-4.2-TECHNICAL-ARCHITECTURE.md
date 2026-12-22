# 袋鼠调音（DaishuTuner `4.2.0-rc1`）技术架构与验证文档

**更新日期：** 2026-12-22  
**代码基线：** `com.daishu.tuner` · `versionCode 18` · `versionName 4.2.0-rc1`  
**平台合规：** `compileSdk 36` / `targetSdk 36` / `minSdk 24` / `NDK 28.2.13676358`（16 KB ELF 页对齐）/ Release **零 `android.permission.INTERNET`**

---

## 一、总体分层架构

```mermaid
flowchart TB
    subgraph UI["Jetpack Compose UI 层 (4 Tab)"]
        T1["TunerScreen\n14内置+自定义调弦 / 安全护栏"]
        T2["VirtualGuitarScreen\n演奏台 / 录音循环"]
        T3["LibraryScreen & SongDetailScreen\n64曲 / 离线GP3-5&MusicXML / 浅色谱面 / 实琴WAV复盘"]
        T4["ProfileScreen\n主题 / 签收JSON导出 / 买断承诺"]
    end

    subgraph CORE["端侧业务与解析层 (Kotlin/Java)"]
        DSP["PitchDspEngine\nMPM + HPS + 八度确认"]
        AEC["SpeakerReferenceCanceller\n8抽头多尺度FIR + 双讲保护"]
        CHORD["ChordDetectorEngine + TemporalChordSmoother\nGCNN2 (26类) + PAVA Isotonic Calibrator"]
        IMP["OnDeviceTabFileImporter & MusicXmlExporter\nGP3-5二进制 / MXL ZipSlip+XXE防护"]
        TRUST["ScoreTrustPolicy\n来源/审核/伴奏/发布门控"]
        REC["PracticeMicRecorder & PracticeTakePlayer\n22050Hz 异步队列WAV + 判分时间轴"]
        LEARN["LearnerEngine\n无幸存者偏差诊断 / 12d半衰期衰减"]
        SIGN["AcousticFieldSignOffEngine\nS1/S2/S3 & 30min XRun JSON导出"]
        BILL["EntitlementPolicy & LifetimeBuyoutManager\n零网络免费默认 + 多币种买断抽象"]
    end

    subgraph NATIVE["跨端 C++17 实时音频内核"]
        CORE_CPP["AudioEngineCore.cpp\nWaveguide / 123音区CC0 gbank / 960PPQ无锁调度"]
        OBOE["Android: OboeAudioDriver + JNI"]
        CABI["iOS: AudioEngineCBridge (C-ABI)\n+ ios-bridge/DaishuAudioEngineBridge.swift"]
    end

    UI --> CORE
    CORE --> NATIVE
```

---

## 二、声学识别、AEC 与概率校准管线

1. **单音调音（`PitchDspEngine.java`）**：MPM(NSDF) + 抛物线亚采样插值 + HPS 失踪基频重建 + 3×滚动底噪自适应门限 + 起音跳过 + 5 帧中值 + 3 帧八度确认 + 滞回切弦。
2. **8 抽头多尺度 FIR 外放回声消除（`SpeakerReferenceCanceller.java`）**：
   - 在 `±35 ms` 互相关精搜 `bestLag` 后，以抽头偏移 `{-2, -1, 0, 1, 2, 6, 18, 44}` 求解 `8×8` 正规方程；
   - 低双讲（`bestCorr >= 0.65`）低岭正则吸收桌面早期反射与扬声器频响拖尾；
   - 强双讲（`bestCorr < 0.65`）提高偏置抽头正则并要求 `firResSq < 0.72 * scalarResSq` 才采用 FIR，杜绝误消近端实琴泛音。
3. **26 类校准和弦模型（`GCNN2` + `OnDeviceChordCnnVerifier.java`）**：
   - `chord_verifier_v2.gcnn`（`141,944` 字节）：`4096` 补零子带线性插值（消除 E2/F2 整数 FFT 混叠）+ 稳定半帧时序流通道（`IN_CHANNELS = 2`）；`26` 类涵盖真实 `"N"` 类、`24` 大小三和弦与 `"EXT"` 扩展和弦弃权类；温度缩放系数 `T = 1.525`。
   - `GuitarAudioEngine.kt` 启动时优先加载 `chord_verifier_v2.gcnn`（失败无缝回退 `v1`），并加载 `assets/models/chord_calibration_v1.json`。
4. **分层单调 PAVA 等渗概率校准（`tools/calibrate_chord_probabilities.py` → `ChordConfidenceCalibrator.java`）**：
   - 训练集 `val_player_04` 分层覆盖 `clean` 与 `RIR + 高通外放 EQ + -10 dB 串音`，在未见过的 `holdout_player_05` 实测效果如下：
     - **`triad_with_cnn`（`n = 1,772`）**：ECE **`0.2434 → 0.0349`**（下降 `85.7%`），Brier **`0.2118 → 0.1514`**；
     - **`dsp_only_extended`（`n = 2,030`）**：ECE **`0.2337 → 0.0423`**（下降 `81.9%`），Brier **`0.2154 → 0.1596`**。
   - **重要工程边界**：因当前构建环境未连接物理 Android 真机（`adb` 不可用），以上指标均为 GuitarSet 离线基准与 JVM/Host 仿真验证结果，**绝不冒充真机数据**。真机 `S1/S2/S3` 及 30 分钟零 XRun 验收可通过 App 内 `AcousticFieldSignOffEngine` 导出 JSON 报告完成，后续亦可热加载真机再标定曲线 JSON。

---

## 三、离线导谱引擎与信任状态机

- **安全硬约束（`OnDeviceTabFileImporter.kt`）**：
  - 单文件硬上限 `8 MB`；`.mxl` 压缩包限制条目 `≤ 32`、累计解压 `≤ 8 MB`、拦截 `..` / `/` / `\`（防 ZipSlip）；
  - XML 显式拦截 `<!DOCTYPE` / `<!ENTITY` 并禁用 DTD/外部实体（防 XXE）；
  - 文件读取与解析全程在 `Dispatchers.IO` 执行，零阻塞 UI 线程。
- **格式与双向往返（`MusicXmlExporter.kt`）**：
  - 支持 `.gp3 / .gp4 / .gp5` 二进制读取（最高 64 小节主音轨，识别 `h/p/s/b/<>/v` 技法与 `↓/↑` 扫弦）；
  - 支持 `<score-partwise>` MusicXML 读取与完整实体转义导出（`<clef><sign>TAB</sign>`、`<staff-details>`、`<harmony>`、`<pitch>`、`<technical><string>/<fret>`）。
- **信任态不变量（`ScoreTrustPolicy.kt`）**：
  - 私有导入永远 `isPrivateImport = true`（`canPublishToPublicCatalog == false`）；
  - 有真实音符且无解析 warning 时为 `PRIVATE_SOURCE_TAB / SOURCE_TAB_PARSED`（允许跟弹与伴奏）；
  - 若出现复杂连音/多声部删减 warning 或无音符，自动 fail-closed 降为 `NEEDS_REVIEW` 或 `NO_SOURCE_TAB`。

---

## 四、异步实琴录音与跨端 iOS C-ABI 桥接

1. **实时无阻塞录音（`PracticeMicRecorder.kt`）**：
   - 音频回调仅执行 `pcm16.copyOf(length)` 投入有界队列 `LinkedBlockingQueue(256)`，由单后台线程 `daishu-wav-writer` 写盘；
   - `recordedSamples` 原子计数生成精确媒体时间偏移 `currentOffsetMs()`，在 `mainHandler.post` 之前为 `RecordedJudgeMarker` 打点，避免 UI 调度漂移；
   - `stopAndFinalize()` 幂等执行：回填 44 字节 RIFF/WAVE 头、落盘 `.json` 元数据并裁剪超限旧文件（保留最新 20 条）；`PracticeTakePlayer` 以 `playbackHeadPosition` 对齐回放高亮。
2. **跨端 C++17 iOS 桥接（`AudioEngineCBridge.h/.cpp` + `ios-bridge/DaishuAudioEngineBridge.swift`）**：
   - 纯 `extern "C"` 不透明句柄 `DaishuEngineHandle*` 隔离所有 Android/JNI/Oboe 依赖；
   - 宿主测试 `CAbiIosBridgeZeroAllocSuite`（链接 `RealtimeAllocHook.cpp`）验证 `daishu_engine_render_interleaved_f32` 渲染 `4,096` 帧期间 **堆分配次数 = `0`**（`peak = 0.860389`）；
   - `ios-bridge/DaishuAudioEngineBridge.swift` 提供 `AVAudioEngine / AVAudioSourceNode` 实时绑定蓝图，待引入 Xcode 工程后直接挂载。

---

## 五、离线商业化架构与合规基建

- **零网络权限与零第三方计费 SDK**：`AndroidManifest.xml` 及 Release 合并清单均**不含 `android.permission.INTERNET` 与 `com.android.vending.BILLING`**。
- **一次性买断抽象（`EntitlementPolicy.kt` + `LifetimeBuyoutManager.kt`）**：
  - `PAYWALL_ENABLED_IN_4_0 = false` 保持全免费运行；
  - `BuyoutOfferCatalog` 内置多币种一次性买断报价（`CNY ¥68 首发 / ¥128 标准`、`USD $9.99`、`EUR €9.99`、`JPY ¥1,500`、`GBP £8.99`），强约束 `isOneTimeLifetime = true, autoRenewing = false`；
  - `shouldPresentSoftBuyoutOffer()` 拦截前 7 天与低完成会话的软提示，避免首日流失。

---

## 六、验证矩阵与签名构建产物

| 检查项 | 实测结果 |
|---|---|
| C++17 宿主测试（含 `CAbiIosBridgeZeroAllocSuite`） | `11 / 11` 通过（100%，render 期间 0 堆分配） |
| Debug / Release JVM 单元测试 | `testDebugUnitTest`: `148 / 148` 通过（0 失败 / 0 错误 / 0 跳过）；`testReleaseUnitTest`: `148 / 148` 通过（0 失败 / 0 错误 / 0 跳过） |
| Release Lint（`./gradlew lintRelease`） | `0 errors, 0 warnings`（`No issues found.`） |
| 签名 APK（`app-release.apk`） | `10,852,604` 字节；SHA-256 `069edb83ba5a8e74df36460d6c859bb73c4802283e23b544e4d5aced31e6ef6a`；`zipalign -c -P 16 4` OK；`apksigner` v2 校验通过（`versionCode=18`, `versionName=4.2.0-rc1`, `targetSdkVersion=36`） |
| 签名 AAB（`app-release.aab`） | `11,054,552` 字节；SHA-256 `f06e2a9e49731506b670f34b9d7e577664a5c2b4d67711de112d6aa61bc35a58`；`jarsigner -verify` 通过 |
| 16 KB ELF 对齐与权限检查 | 全部 8 个 64 位 `.so`（`arm64-v8a` / `x86_64`：`libc++_shared.so`、`libguitar_engine.so`、`libguitatuna_dsp.so`、`liboboe.so`）均满足 `PT_LOAD p_align=0x4000`；`aapt2 dump permissions` 确认**零 `android.permission.INTERNET`**、**零 `com.android.vending.BILLING`**；内置 `chord_verifier_v1.gcnn`、`chord_verifier_v2.gcnn`、`chord_calibration_v1.json`、`privacy_policy.html` 齐全 |
