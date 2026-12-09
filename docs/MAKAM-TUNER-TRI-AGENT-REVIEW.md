# Makam Tuner（`makam-tuner-android`）三方只读联合评审报告（Cursor × MCode × CodeBuddy）

> **评审时间**：2026-12-08  
> **参评工具**：`cursor-agent`（ask 模式）、`mcode exec`、`codebuddy -p`（plan 只读模式）  
> **代码零篡改核验**：`git diff --stat -- makam-tuner-android/ ...` 为空，三方均严格只读未修改任何项目文件。

---

## 一、三方总体结论对比

| 评审方 | 总体结论 | 命中核心 P0 数 | 独到发现焦点 |
|---|---|---:|---|
| **Cursor (`cursor-agent`)** | **BLOCK_MUST_FIX** | 2 | `MakamScalesScreen` Drone + Mic 无回声隔离、`AudioRecord` 停麦无 `join`、`MakamEntitlementPolicy` 键值脱节 |
| **MCode (`mcode`)** | **BLOCK_MUST_FIX** | 2 | **切 Tab 重置调音移调状态导致按错目标拧弦断弦**、`AudioRecord` 异常吞没、`Tekne Boyu 42cm+ -5` 破坏四五度定弦关系 |
| **CodeBuddy (`codebuddy`)** | **BLOCK_MUST_FIX** | 3 | **`WRONG_PEG_NO_CHANGE` 队列上限 36 条在 43fps 下仅存 0.84 秒（生产环境死代码）**、Auto 模式邻弦跳变掩盖过张力、`VOICE_RECOGNITION` 损伤低音与 TalkBack 43Hz 刷屏 |

> **联合裁定**：**BLOCK_MUST_FIX（必须先修完下列 5 个已核实的 P0，再推进下一步真机实测 / Google Play 封闭测试）**。

---

## 二、经源码逐行核实确认的 P0 阻塞项（必须修复）

### P0-1｜`WRONG_PEG_NO_CHANGE` 看门狗在生产环境是“死代码”（单测假阳性）
- **提出方**：CodeBuddy（P0-1）｜**源码核实**：[MakamSafetyGuard.kt](file:///Users/zhengpingli/work/guitatuna/makam-tuner-android/app/src/main/java/com/daishu/makamtuner/core/MakamSafetyGuard.kt) & [MicrotonalPitchEngine.kt](file:///Users/zhengpingli/work/guitatuna/makam-tuner-android/app/src/main/java/com/daishu/makamtuner/core/MicrotonalPitchEngine.kt)
- **原因**：实时音频帧率为 `22050 / 512 ≈ 43 fps`，而 `MakamSafetyGuard` 的 `history` 队列上限为 **36 条**（`if (history.size >= 36) history.removeFirst()`）。队列最多只覆盖 **~0.84 秒**，`nowMs - history.first().tsMs >= 3500L` **永远无法成立**。此前单测只喂了 4 个稀疏样本（`1000L..4600L`），绕过了队列截断从而假通过。
- **修复要求**：对历史采样按时间降采样（如每 200ms 保留 1 个点或将时间窗口与条数容量扩大到 ≥ 250 条 / 6 秒），并用真实 43fps 连续样本测试回归。

### P0-2｜切换底部 Tab 会丢失调音移调/新弦/A4 状态，造成“按错误音高继续拧紧”的断弦隐患
- **提出方**：MCode（P0-1）｜**源码核实**：[MainActivity.kt](file:///Users/zhengpingli/work/guitatuna/makam-tuner-android/app/src/main/java/com/daishu/makamtuner/MainActivity.kt) & [MakamTunerScreen.kt](file:///Users/zhengpingli/work/guitatuna/makam-tuner-android/app/src/main/java/com/daishu/makamtuner/ui/MakamTunerScreen.kt)
- **原因**：`a4Hz`、`kararTranspose`、`customCentOffset`、`solfegeFirst`、`isNewStringMode`、`mode` 均用 `remember {}` 保存在 `MakamTunerScreen` 内。切去 Usul 或 Makam 页面后再切回，`when (currentTab)` 重建调音台并全部归零（比如 `40–41cm Do (-2)` 或 `42cm+ La (-5)` 瞬间跳回 `Re (0)`，用户继续照提示拧紧就可能直接拉断弦）。
- **修复要求**：将全部调音会话状态上提到 `MainActivity` 级（或 `rememberSaveable` / 共享状态对象），保证跨 Tab 与配置变更存活。

### P0-3｜Auto 自动选弦模式下，邻弦仅差 2 半音会使过张力保护失效（误报 SAFE）
- **提出方**：CodeBuddy（P0-2）｜**源码核实**：[MakamTunerScreen.kt](file:///Users/zhengpingli/work/guitatuna/makam-tuner-android/app/src/main/java/com/daishu/makamtuner/ui/MakamTunerScreen.kt) & [MicrotonalPitchEngine.kt](file:///Users/zhengpingli/work/guitatuna/makam-tuner-android/app/src/main/java/com/daishu/makamtuner/core/MicrotonalPitchEngine.kt)
- **原因**：Kısa Sap 的 `Orta Tel (G3=196Hz)` 与 `Üst Tel (A3=220Hz)` 仅相距 **2 个半音**。默认 `mode = "auto"` 下，若用户拧紧 G3 到 `+3 st (233 Hz)`，`resolveTarget()` 2 帧后会自动跳成 A3，导致 `MakamSafetyGuard` 用 A3（`+1.0 st`、`isThinSteel=false`）判定为 `SAFE/CAUTION`，完全掩盖原弦的过张力断弦风险。
- **修复要求**：一旦用户连续调音期间开始出现高于当前激活弦的上升趋势（或进入拧弦锁定安全保护），应冻结 `activeCourse` 直到静音复位，或直接将 `New String Mode` / `Bağlama` 预设的防呆切换滞回大幅提高（避免顺延到更高音弦）。

### P0-4｜`AudioRecord` 停麦无 `join()/interrupt()` 且吞掉异常，快速开麦/切 Tab 产生双实例抢麦与假监听
- **提出方**：Cursor（P0-2）+ MCode（P0-2）+ CodeBuddy（P0-3）**【三方一致命中】**｜**源码核实**：[MakamAudioIo.kt](file:///Users/zhengpingli/work/guitatuna/makam-tuner-android/app/src/main/java/com/daishu/makamtuner/core/MakamAudioIo.kt)
- **原因**：`stopMicCapture()` 仅置 `micRunning.set(false); micThread = null`，线程仍在阻塞 `recorder.read()`。快速关麦→开麦或切 Tab 回来时，`startMicCapture()` 提前 `micRunning.set(true)` 并新开 `AudioRecord` 线程，旧线程永不退出且两实例抢占麦克风；且后台线程 `startRecording()` 失败异常被吞，UI 仍显示 `Listening`。
- **修复要求**：对 `micThread` 执行 `interrupt()` + `join(400L)`，用同步锁保护启停状态，并校验 `recordingState == RECORDSTATE_RECORDING` 后再通过回调反馈真实监听状态。

### P0-5｜`MakamScalesScreen` 同时开启 Karar Drone 与 Live Mic 无停麦/防回灌保护
- **提出方**：Cursor（P0-1）｜**源码核实**：[MakamScalesScreen.kt](file:///Users/zhengpingli/work/guitatuna/makam-tuner-android/app/src/main/java/com/daishu/makamtuner/ui/MakamScalesScreen.kt)
- **原因**：音频引擎为 `playPluck` / `playLockChime` / `startRepeatPluck` / `startUsulMetronome` 做了互斥或 `micSuppressUntilMs`，但唯独 `MakamScalesScreen` 允许 `droneActive` 与 `micActive` 同时运行，外放环境下 Drone 基频+五度泛音会直接回灌麦克风导致音准指示乱锁。
- **修复要求**：外放场景默认将 Drone 与 Live Mic 互斥（或显式提供仅限戴耳机 `Headphone Monitor Mode` 开关确认，开启 Drone 时默认暂停 Mic 并提示用户）。

---

## 三、三方共识的 P1 重要改进项（强烈建议一并收口）

1. **Tekne Boyu 定弦逻辑修正**（MCode P1-4 + Cursor P1-4）：`42cm+ → La (-5)` 对 Kısa Sap 统一 `-5` 半音会变成不真实的 `A3-C3-D3`；应区分 Kısa Sap 常用范围内安全降调（`0 / -1 / -2 / -3 / -4`）并在需要 `La Karar` 时自动推荐或切换为长颈 `Kara Düzen`。
2. **隐私与 GDPR 遥测开关真实生效**（Cursor P1-2 + MCode P1-11 + CodeBuddy P1-5 **三方共识**）：`MakamTelemetryClient` 当前 `optInFlag` 默认为 `true`，导致冷启动尚未征得同意即触发 `app_launch` 上报；对于含德国等 GDPR 市场，应默认 `false`（或弹窗确认后才允许上报）。
3. **TalkBack 无障碍降噪与全覆盖**（CodeBuddy P1-3/P1-4 + Cursor P1-6 + MCode P1-7 **三方共识**）：
   - `MakamTunerScreen` 主表盘 43Hz 刷新都会触发 `LiveRegionMode.Polite` 播报导致刷屏并淹没安全警报，应仅在**锁定状态变化、目标音切换或安全级别变化**时节流（≥ 2s）播报，且全量使用本地化字符串；
   - 所有可点击的 `Text + .clickable` 补 `Role.Button`；为 `MakamUsulScreen` 和 `MakamScalesScreen` 补齐语义（替换裸 emoji 底栏标签与播报）。
4. **`Handler(Looper.getMainLooper())` 内存复用与取消**（Cursor P1-1 + MCode P1-3 + CodeBuddy P2 **三方共识**）：每帧/每拍不再 `new Handler(...)`，改为 `remember { Handler(Looper.getMainLooper()) }` 并在 `DisposableEffect.onDispose` 中 `removeCallbacksAndMessages(null)`。
5. **计费与权益机制收口**（Cursor P1-3/P1-7 + MCode P1-9/P1-10）：
   - 让 `MakamEntitlementSnapshot.ALWAYS_FREE_CORE` 真正对齐运行时 ID（`baglama_kisa_duzen`、`rast`、`aksak_9_8` 等）并参与 `canUseTuning/Scale/Usul` 断言；
   - Google Play 付费墙补充明确的**订阅自动续费与 Play 取消条款披露**；区分地区动态价格尚未拉取前的提示（避免误导展示）。
6. **音频与 Usul 细节**（CodeBuddy P1-1/P1-2 + Cursor P1-5 + MCode P1-6）：
   - `AudioRecord` 改用 `AudioSource.UNPROCESSED`（minSdk 24 原生支持，回退 `VOICE_RECOGNITION`），避免系统 AGC/高通滤波削弱 Oud `C#2 (69.3 Hz)` 基频；
   - `MakamAudioIo.updateUsulParams()` 切换 Usul 时把 `beatIdx` 归零，从第 1 拍 `DÜM` 重新起拍，并在 UI 标明 `/8` 拍以八分音符计速（`♪ = BPM`）；
   - Usul 与 `MakamScalesScreen` 也补齐 `nameEn` / `titleEn` 按 locale 自适应，避免阿拉伯语/德语页面直接露出土耳其语名称与未对齐的 `comma` 单位。
7. **补全单元测试**：按真实 43fps 帧率测 `WRONG_PEG_NO_CHANGE`、Auto 邻弦防呆锁、手动锁定 `lockedTargetId`、Usul 切换重排复位及 `ALWAYS_FREE_CORE` 约束。

---

## 四、三方共同认可的亮点
- **微音程与 Makam 乐理准确度高**：53-TET Holdrian comma（22.64c/koma）和 24-TET 8 个 Makam 音阶音程、7 弦 Bağlama（`3+2+2`）、Oud `C#2` 缺失基频 HPS/Goertzel 兜底、以及 Usul 重音结构（`9/8 2+2+2+3`、`7/8 3+2+2` 等）获三方一致高度评价。
- **痛点驱动工程架构扎实**：133 键四语 1:1 对齐、无广告承诺与代码级免费核心策略结构清晰。

---

## 五、推进建议与 P0/P1 修复闭环状态（2026-12-08）

> **闭环结果**：已全部完成 **5 项 P0 + 全部核实 P1 改进项** 修复并重跑单测与签名校验：
- **P0-1 修复**：`MakamSafetyGuard` 历史窗口容量由 `36` 扩充至 `260` 条（覆盖 `43fps × ~6s`），新增 **43fps 连续 165 帧实速率测试**验证 `WRONG_PEG_NO_CHANGE` 真实触发，并避免无 Bam 弦乐器误判高八度。
- **P0-2 修复**：将 `selectedPresetId`、`a4Hz`、`kararTranspose`、`customCentOffset`、`solfegeFirst`、`mode`、`isNewStringMode`、`lockedCourseIndex` 全量上提至 `MainActivity` `rememberSaveable` 状态中，彻底消除切 Tab / 旋转丢失移调目标引发断弦的风险。
- **P0-3 修复**：`MicrotonalPitchEngine.resolveTarget()` 在自动选弦模式检测到“当前活跃弦向高音连续拉紧（`hz > currentObj.targetHz` 且在 `+4.5 st` 内）”时锁定当前弦，不再在 `G3 -> A3` 邻弦交界处跳转从而掩盖过张力风险。
- **P0-4 修复**：`MakamAudioIo.stopMicCapture()` 改为同步加锁 + `activeRecorder.stop()` + `interrupt()` + `join(400L)`；`startMicCapture()` 优先选用 `AudioSource.UNPROCESSED`（降级 `VOICE_RECOGNITION`/`MIC`）并在返回前验证 `RECORDSTATE_RECORDING`。
- **P0-5 修复**：`MakamAudioIo.startDrone()` 自动停麦，且 `MakamScalesScreen` UI 层互斥提示与切换，防止外放 Drone 回灌麦克风。
- **P1 同步收口**：`MakamTelemetryClient` 默认 `optIn = false`；Tekne `42cm+` 推荐切入真实 `Uzun Sap · Kara Düzen`；复用单 `Handler` 并在 `onDispose` 清理；TalkBack 改为状态变化+2s 节流播报且补全 `Role.Button` / 去除 emoji 读屏噪音；`Usul` 切模式复位第 1 拍并标注 `/8` 八分音符计速；`ALWAYS_FREE_CORE` ID 对齐并在 `canUseTuning/Scale/Usul` 强制兜底；付费墙补齐 Play 自动续期条款；`allowBackup="false"` 与 `targetSdk = 35` 固定。
