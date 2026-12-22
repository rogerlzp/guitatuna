# DaishuTuner 4.1.0-rc1 模型优化、多 AI 协同改造与发布验证报告

**日期：** 2026-12-22  
**版本基线：** `com.daishu.tuner` · `versionCode 17` · `versionName 4.1.0-rc1`（`targetSdk 36` / `compileSdk 36` / `NDK 28.2.13676358`）  
**目标原则：** 提高收益（命中率、和弦覆盖、首日留存与长记忆稳定性），减少回撤（误报、漏判、外放回声沉默流失、诊断幸存者偏差）

---

## 一、多 AI 协同评审与分工落实

| 协同方 | 负责范围 | 最终落地状态 |
|---|---|---|
| **Cursor** | DSP 七和弦物理诊断对齐、直播多帧平滑器与外放软降级引导 UX | 已完成源码与单测改动；末尾因远程断连遗留 `SongDetailScreen.kt` 一处局部函数前向引用，已由主控修复编译 |
| **CodeBuddy** | `LearnerEngine` 幸存者偏差修复、遗忘曲线衰减与稳定度感知间隔复习 | 已完成源码与 9 项单测；因非交互 CLI 工具权限未运行 Gradle，已由主控全量补测通过 |
| **MiniMax Code (`mcode`) & 主控接管** | `SpeakerReferenceCanceller` 外放回声消除（单标量 → 多抽头 FIR） | `mcode` 触发 Token Plan 配额上限（错误码 `2056`）退出，由主控直接接管实现并验证 |
| **主控（Antigravity）** | 问题诊断、`GCNN2` 重训与温度校准、Java 双版本接入、全量测试与签名打包 | 已全部完成并验证通过 |

---

## 二、核心模型升级详情

### 1. 端侧声学识别：`GCNN2` 校准模型 + DSP 扩展 + 时序平滑

1. **修复训练管线隐患并产出 `GCNN2`（`tools/train_chord_cnn_v2.py` → `android-app/app/src/main/assets/models/chord_verifier_v2.gcnn`，141,944 字节）**
   - **修复未训练类 Bug**：原 `tools/train_chord_cnn.py:198` 直接跳过了所有 `class 0 ("N")` 样本；`v2` 纳入真实 `"N"` 及合成房间底噪/闷拍负样本作为 `class 0`。
   - **消除低音半音混叠**：从 `2048` 点整数 FFT 边界改为 `4096` 点补零子带线性插值，解决 `MIDI 40 (E2)` 与 `MIDI 41 (F2)` 在 `_BAND_RANGES` 中塌缩进同一 bin 的问题，并补充半帧时序差分流通道（`IN_CHANNELS = 2`）。
   - **清除七和弦标签污染**：`v1` 将 7th/dim/sus/add9 强行压成大/小三和弦；`v2` 新增第 26 类 `"EXT"` 扩展和弦弃权类，避免三和弦权重被七和弦污染。
   - **实景域增强与温度校准**：训练阶段注入合成房间早期反射（RIR）、手机外放高通 EQ 滚降与音高抖动；选型指标采用 `0.45*comp + 0.35*xt_comp + 0.20*solo` 复合门禁，并在验证集（`player_04`）上拟合温度缩放系数 **`T = 1.525`**（预期校准误差 `ece = 0.0585`）。
   - **Holdout（`player_05`, 1,285 帧）离线对比指标**：
     - 干净伴奏三和弦准确率：`comp_triad_top1 = 57.26%`（`v1` `comp_top1 = 56.56%`）
     - `-10 dB` 串音：`comp_triad_top1 = 48.71%`（`v1` `47.25%`）
     - `RIR + 外放 EQ -10 dB` 混合应力：`comp_triad_top1 = 49.52%`，`ece = 0.0492`
     - 合成 `"N"` 类噪底/闷拍召回率：`92.67%`（注：GuitarSet 原始稀疏 `"N"` 切片含持续琴弦余音，`n_class_recall` 为 `0.0`；单音指弹 `solo_top1 = 8.68%` 证实单帧分类不适用指弹旋律，直播指弹仍以 DSP 与滑窗平滑为主）

2. **Java 端侧双版本支持与保守保护门**
   - `OnDeviceChordCnnVerifier.java` 同时兼容 `GCNN1`（25 类）与 `GCNN2`（26 类，4096 补零子带 + 半帧流特征），保留 `chord_verifier_v1.gcnn` 黄金回归基线；`GuitarAudioEngine.kt` 优先加载 `chord_verifier_v2.gcnn`，失败时回退至 `v1`。
   - `ChordDetectorEngine.java` 针对 `GCNN2` 启用已校准 `"N"`（`probs[0] >= 0.55`）与 `"EXT"`（`probs[25] >= 0.65`）保守降权门；新增 `D7 / E7 / G7 / Bm7 / B7` 期望音高及中英文闷弦诊断表，实现与 `LearnerEngine.SKILL_GRAPH` 的和弦域对齐。
   - 新增 `ChordDetectorEngine.TemporalChordSmoother`（4 帧滑窗 + 2-of-3 共识防抖）并接入 `SongDetailScreen.kt` 直播跟弹流，同时在连续 3 次及以上 `echoRejected` 时给出温和「静音伴奏 / 改戴有线耳机」软降级卡片。

### 2. 外放 AEC 内核升级：`SpeakerReferenceCanceller.java`

- 将单标量 `alpha` 减法升级为 **8 抽头多尺度正则化 FIR（offsets `{-2, -1, 0, 1, 2, 6, 18, 44}`）+ 双讲岭正则与过拟合保护门控**：
  - 低双讲（`bestCorr >= 0.65`）启用低岭正则拟合扬声器频响与桌面早期反射拖尾；
  - 强双讲（`bestCorr < 0.65`）提高偏置抽头正则强度并要求多抽头 MSE 相对单标量至少下降 `>= 28%`（`firResSq < 0.72 * scalarResSq`）才采用多抽头结果，避免在 `0 dB / -3 dB` 双讲中误消近端吉他泛音。

### 3. 学习自适应模型：`LearnerEngine.kt`

- **修复 `diagnoseAttempt()` 幸存者偏差**：区分高置信事件（`>= 0.60`，权重 `1.0`）与弱起音事件（`[0.42, 0.60)`，权重 `0.5`），防止按弦闷音被过滤后算出虚高命中率；当弱起音占比 `>= 45%` 且 `>= 2` 次时，输出 `WEAK_FRETTING_OR_MUTED_STRINGS` 诊断与放慢立起指尖按实的 1 分钟处方。
- **遗忘曲线与稳定度间隔扩展**：新增纯函数 `computeEffectiveMastery()`（超期后以 12 天半衰期平滑衰减，下限 `0.35 * mastery`）与 `rankDueReviewsByForgetting()`；`updateSkillState()` 在兼容前 3 档 `[1, 3, 7, 14]` 天的基础上，对稳定掌握且无延迟退化的高阶技能平滑扩展至 `21–28` 天，出现精度/换把退化则回退档位。

---

## 三、全量验证与签名构建产物

| 验证项目 | 实测结果 |
|---|---|
| Debug 单元测试（`./gradlew testDebugUnitTest`） | **121 / 121 通过**（0 失败，0 错误，0 跳过） |
| Release 单元测试（`./gradlew testReleaseUnitTest`） | **121 / 121 通过**（0 失败，0 错误，0 跳过） |
| 串音与混响基准（`Wave4RecognitionBenchTest` + `SpeakerAecFirBenchTest`） | 0 dB / -3 dB 串音识别率 **`63/66 (95%)`**；模拟 4-tap 混响外放抑制 `> 20 dB` 且纯回声 0 误触发 |
| `GCNN2` 端侧一致性（`GcnnV2ParityUnitTest`） | Java vs Python 黄金样本 logits 最大误差 `< 1e-2`，单帧耗时 `< 5 ms` |
| Release Lint（`./gradlew lintRelease`） | **`No issues found.`**（0 错误，0 警告） |
| 签名 APK（`android-app/app/build/outputs/apk/release/app-release.apk`） | **`10,856,799` 字节** · `sha256: 228a961aa9b1b2942f127f8f95979250ad052ad0dc37bf346544669bd0a041c4` |
| 签名 AAB（`android-app/app/build/outputs/bundle/release/app-release.aab`） | **`11,030,494` 字节** · `sha256: fa4c69f0efe1b69890f7c0a4f9a31133233d01c9b384b99847c88511938d93f6` |
| 16 KB 对齐与签名权限校验 | `zipalign -c -P 16 4` 通过；`apksigner verify`（v2）通过；`jarsigner -verify` 通过；APK 内含 `chord_verifier_v1.gcnn`、`chord_verifier_v2.gcnn` 与 `privacy_policy.html`，**无 `android.permission.INTERNET`** |

### 后续真机待办

- 按设备矩阵（低/中/高档真机 × 安静/客厅/反射环境 × 外放/有线耳机）采集 `S1/S2/S3` 真实标注音频，基于真实切片完成后续 `Isotonic / Platt` 概率标定并视实测决定是否继续调优 CNN 融合权重。
