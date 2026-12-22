# 袋鼠调音（DaishuTuner `4.4.0-rc1`）技术架构与验证文档

**更新日期：** 2026-12-22  
**代码基线：** `com.daishu.tuner` · `versionCode 20` · `versionName 4.4.0-rc1`  
**平台合规：** `compileSdk 36` / `targetSdk 36` / `minSdk 24` / `NDK 28.2.13676358`（16 KB ELF 页对齐）/ Release **零 `android.permission.INTERNET`**、**零 `com.android.vending.BILLING`**  
**承接文档：** [`DAISHU-TUNER-4.3-TECHNICAL-ARCHITECTURE.md`](./DAISHU-TUNER-4.3-TECHNICAL-ARCHITECTURE.md)

---

## 一、`4.4.0-rc1` 闭环架构总览

```mermaid
flowchart TB
    subgraph UI["UI 交互与采集向导层"]
        SD["SongDetailScreen (2,414 行)\nWait-Mode 闭环 / 双坐标系标记"]
        SDC["SongDetailComponents (677 行)\nAuto-Capo 0..9 / 平滑瀑布流"]
        PF["ProfileScreen\nAcousticSignOffCaptureDialog / 原子备份"]
        VG["VirtualGuitarScreen\nTalkBack semantics"]
        LB["LibraryScreen\n有界读取与本地化错误提示"]
    end

    subgraph CORE["纯 Kotlin / Java 核心引擎 (零 UI 依赖)"]
        TH["ScoreTheoryEngine\n斜杠低音移调与级数转位"]
        CAPO["AdaptiveArrangementEngine\n诚实免横按集合 (移除伪开放/变根音)"]
        HW["NoteHighwayEngine\nPLUCK S*F* 逐音块生成"]
        CD["ChordDetectorEngine\n单次 GCNN2 / 22050Hz Goertzel 表 / 参考流+余振"]
        MK["ScoreInformedSustainMasker\nmaskSalienceAutoDt (真实 dtMs)"]
        IMP["OnDeviceTabFileImporter + ScoreTrustPolicy\n多 <part> 吉他优选 / ADVISORY vs BLOCKING"]
        MXML["MusicXmlExporter\nbass-step / type+dot / bend / down-up bow"]
        BAK["DaishuOfflineBackupManager (405 行)\nreadBoundedBytes / .stage_tmp + 回滚 + 孤儿对账"]
    end

    subgraph CROSS["跨端原生引擎与桥接层"]
        CPP["C++17 音频引擎 (11/11 ctest)"]
        IOS["ios-bridge/Package.swift\nCDaishuAudioEngine (8 shims) + SwiftPM (2/2)"]
    end

    SD --> HW
    SD --> CD
    SD --> MK
    SDC --> CAPO
    CAPO --> TH
    PF --> BAK
    LB --> IMP
    IMP --> MXML
    IOS --> CPP
```

---

## 二、四大工作流关键变更明细

| 工作流 | 涉及文件 | 关键实现 |
|---|---|---|
| **1. 乐理与跟弹闭环** | `ScoreTheoryEngine.java`、`AdaptiveArrangementEngine.kt`、`NoteHighwayEngine.kt`、`SongDetailScreen.kt`、`SongDetailComponents.kt` | `transformChord` 处理斜杠低音与级数（`F/A` → `D/F#`、`G/B` → `5/7`）；`BARRE_TO_OPEN` 仅保留 `F→Fmaj7`、`Bm→Bm7`、`B→B7`，`Fm7`/`F#m7`/`C#m7`/`Bbmaj7` 移入 `BARRE_CHORDS`；`NoteHighwayEngine` 对纯指弹生成 `StrokeAction.PLUCK`（`S*F*`）；Wait-Mode 串联 `onLoopBoundaryReached()` 2 小节渐快闭环与退出重置；录音标记对齐外显指法与发声和弦双坐标；`Capo 0..9`。 |
| **2. 声学物理与单次推理** | `ScoreInformedSustainMasker.java`、`ChordDetectorEngine.java`、`SongDetailScreen.kt` | `maskSalienceAutoDt` 使用真实墙钟 `dtMs`（`10..4000 ms`）并复用 `isPrevScratch`/`isCurScratch`；`ChordDetectorEngine` 静态预计算 `22050 Hz` Goertzel 三角函数表、每帧复用单次 `GCNN2` 推理、移除 `<= 12` 候选截断与扩展和弦 `dspScore * 0.85` 伪后验、提供 `verifyTargetChordWithReferenceAndSustainMask`。 |
| **3. 多轨优选、信任分级与 MusicXML 3.1** | `ScoreTrustPolicy.kt`、`OnDeviceTabFileImporter.kt`、`MusicXmlExporter.kt` | 多 `<part>` 自动优选吉他 TAB；区分 `ADVISORY`（放行跟弹/多轨伴奏，禁入公开曲库）与 `BLOCKING`（fail-closed）；同拍点保留 `maxOf(dur)`；`ChordPro` 保留行内歌词；导出 `<bass><bass-step>`、`<type>`+`<dot/>`、`<bend><bend-alter>2</bend-alter></bend>`、`<down-bow/>`/`<up-bow/>`。 |
| **4. 采集向导、原子备份、买断与 SwiftPM** | `DaishuOfflineBackupManager.kt`、`LifetimeBuyoutManager.kt`、`ProfileScreen.kt`、`LibraryScreen.kt`、`VirtualGuitarScreen.kt`、`values*/strings.xml`、`ios-bridge/` | `readBoundedBytes` 限制 `32 MB` 防 OOM + `friendlyErrorReason` 本地化报错；`.stage_tmp` + 回滚快照 + `recordings/practice_mic/` 孤儿清理 + `billing/license.dat` 持久化；`defaultBaseDir()` 避免 Android `/` 只读路径；`AcousticSignOffCaptureDialog` 实时采麦；TalkBack `semantics`；`ios-bridge/Package.swift` + 8 个单行 `#include` `*_shim.cpp`（避免匿名空间 `kPi` 符号重定义，零复制 C++ 源码）+ SwiftPM 单测。 |

---

## 三、测试覆盖与声学基准连续性

### 1. 新增专项单测（`ClosedLoopAuditFixesUnitTest.kt`）

1. `slashChordTranspositionAndDegreeConversionWorkForBassNote`
2. `honestBarreSimplificationNeverSubstitutesDifferentRootHarmony`
3. `noteHighwayBuildsRealPluckBlocksForChordlessFingerstyleTab`
4. `sustainMaskerAutoDtAndReferenceMaskPathOperateCleanly`
5. `multiPartMusicXmlSelectsGuitarTabAndExportsStrictMusicXml31Fields`
6. `backupBoundedReadOrphanReconciliationAndLicensePersistenceWork`

同时更新 `CommercialReleaseGateUnitTest.kt` 以对齐真实和弦规则（`Fm` 保持 `"Fm"`，不再误映射为 `"Fm7"`）。

### 2. GuitarSet 离线候选集基准与诚实真机边界

- 沿用 `4.3` 已落盘至 `assets/models/chord_calibration_v1.json`（`2,320` B）的候选集后验融合校准曲线：在未见 `holdout_player_05`（`n = 1,772`，平均候选数 `3.99`）上，Top-1 准确率 **`34.03%`（无约束） → `51.30%`（纯 DSP） → `53.39%`（`0.72 DSP + 0.28 P_CNN`）**，ECE **`0.0648 → 0.0424`**，Brier **`0.2093 → 0.2080`**。
- **诚实边界声明**：当前开发机未连接物理 Android 真机（无 `adb`），因此本文档**不包含任何伪造的真机声学指标或 30 分钟 XRun 压测数字**。真实设备 `S1/S2/S3` 签收 JSON 现可直接在手机端 **我的 → 导出真机声学签收报告** 的 `AcousticSignOffCaptureDialog` 向导中现场采麦生成。

---

## 四、`4.4.0-rc1` 验证矩阵与签名构建产物

| 检查项 | 实测结果 |
|---|---|
| Android `testDebugUnitTest` | **`167 / 167`** 通过（31 个测试类，0 失败 / 0 错误 / 0 跳过） |
| Android `testReleaseUnitTest` | **`167 / 167`** 通过（31 个测试类，0 失败 / 0 错误 / 0 跳过） |
| Android `lintRelease` | **`0 errors, 0 warnings`**（`No issues found.`） |
| C++17 宿主机测试（`ctest`） | **`11 / 11`** 通过 |
| macOS/iOS SwiftPM 桥接测试（Xcode `swift test`） | **`2 / 2`** 通过（含非 48 kHz 采样率离线渲染 & 并发控制/渲染无死锁） |
| 签名 APK（`app-release.apk`） | **`10,892,196`** 字节；SHA-256 `1e3b8263f89c3b5cc476da51f25326ec2715f10b0db065e58db451272d3b3852`；`zipalign -c -P 16 4` `Verification successful`；`apksigner` v2 **`true`**（`versionCode=20`, `versionName=4.4.0-rc1`, `minSdkVersion=24`, `targetSdkVersion=36`） |
| 签名 AAB（`app-release.aab`） | **`11,108,768`** 字节；SHA-256 `1df45d75cfa991b5863ae20ed96eb274ae8c5c8e7f7eddbb3ada7c565e443672`；`jarsigner -verify` **`jar 已验证。`** |
| 权限与关键资产合规 | **零 `android.permission.INTERNET`**、**零 `com.android.vending.BILLING`**；包含 `chord_verifier_v1.gcnn`（`112,096` B）、`chord_verifier_v2.gcnn`（`141,944` B）、`chord_calibration_v1.json`（`2,320` B）、`privacy_policy.html`（`7,549` B）、三架构 `libguitar_engine.so` |
| 64 位 ELF 16 KB 对齐 | 全部 8 个 64 位 `.so`（`arm64-v8a` / `x86_64`：`libc++_shared.so`、`libguitar_engine.so`、`libguitatuna_dsp.so`、`liboboe.so`）均满足 `PT_LOAD p_align=0x4000` **PASS** |
