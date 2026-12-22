# 袋鼠调音（DaishuTuner `4.4.1-rc1`）功能规格文档

**包名：** `com.daishu.tuner` · **版本：** `4.4.1-rc1`（`versionCode 21`）  
**更新日期：** 2026-12-22  
**承接基线：** [`DAISHU-TUNER-4.3-FUNCTIONAL-SPEC.md`](./DAISHU-TUNER-4.3-FUNCTIONAL-SPEC.md)  
**产品定位：** 无广告、零网络权限、离线优先——围绕「乐理准确、指弹可跟、声学可信、换机稳妥、跨端可测」完成 `4.4` 质量闭环。

---

## 一、`4.4.0-rc1` 四大质量闭环工作流

### 1. 乐理与跟弹交互闭环（Note Highway、Wait-Mode 渐快、Auto-Capo）

- **斜杠转位和弦精准移调与级数转换**：
  - `ScoreTheoryEngine.transformChord` 同步移调低音根音（如 `F/A` `-3` → `D/F#`、`G/B` `+2` → `A/C#`），并支持级数转位表达（如在 `C` 调下 `G/B` → `5/7`、`C/E` → `1/3`）。
- **诚实免横按降维（`Capo 0..9`）**：
  - 移除会篡改根音或伪装开放指法的错误映射（如 `Cm → Am7`、`Fm → Fm7`），将 `Fm7`、`F#m7`、`C#m7`、`Bbmaj7` 等如实归入大横按集合；
  - 仅保留真实可开放的简化映射（`F → Fmaj7`、`Bm → Bm7`、`B → B7`），其余横按优先通过真实 `Capo` 移调消灭，练琴页支持 `Capo 0..9` 范围。
- **无和弦纯指弹 `S*F*` 逐音块瀑布流**：
  - 对 `chord == null` 的纯指弹事件，`NoteHighwayEngine` 生成 `StrokeAction.PLUCK` 单音块（标签如 `S3F0h`），携带 `targetStringNum`、`targetFret`、`tech` 与 `eventIndex`，配合亚小节 `blockKey` 判分与平滑插值渲染。
- **「等你模式」2 小节卡点渐快闭环与双坐标系对齐**：
  - Wait-Mode 下到达循环边界自动触发 `onLoopBoundaryReached()`，与 `0.7x → 1.0x` 2 小节渐快状态机打通，退出分段/全曲循环时干净重置提速状态；
  - 实琴录音复盘标记点统一区分「外显指法（受 Capo 影响）」与「实际发声和弦」双坐标系，避免录音回放标注错位。

### 2. 声学物理与单次推理优化

- **外放伴奏回声抵消路径串联余振掩蔽**：
  - 在 `ChordDetectorEngine.verifyTargetChordWithReferenceAndSustainMask` 中将 `ScoreInformedSustainMasker` 接入外放参考流回声抵消管线，并直接接入 `SongDetailScreen` 跟弹检测。
- **真实帧间隔自适应衰减**：
  - 新增 `ScoreInformedSustainMasker.maskSalienceAutoDt`，使用真实单调帧间隔 `dtMs`（限制在 `10..4000 ms`）而非固定节拍时长 `beatMs` 计算低/高音弦衰减，并复用布尔临时数组降低 GC 抖动。
- **无候选截断、单次推理与 trig 预计算**：
  - 移除候选集合 `<= 12` 截断上限，消除扩展和弦自引用 `dspScore * 0.85` 伪后验路径；
  - 每帧复用单次 `GCNN2` 推理结果，并静态预计算 `22050 Hz` Goertzel 三角函数表以降低实时线程开销。

### 3. 多轨吉他优选、分级信任门禁与 MusicXML 3.1 无损互通

- **多 `<part>` 乐谱智能优选吉他 TAB 轨**：
  - 导入包含人声旋律、贝斯与吉他等多声部乐谱时，`OnDeviceTabFileImporter` 按吉他特征打分自动优选最匹配的吉他 TAB 声部。
- **分级信任门禁（`ADVISORY` vs `BLOCKING`）**：
  - `ScoreTrustPolicy` 区分提示性警告（如 `GP_COMPLEX_TUPLET_SIMPLIFIED`、`GP_TRUNCATED_AT_256_BARS`）与阻断性冲突（如 `MUSICXML_MULTI_VOICE_CONFLICT`）；
  - 提示性警告仍允许离线跟弹与多轨伴奏（不进入公开曲库），仅真正的同弦异品冲突或时间轴损坏 fail-closed 拦截。
- **时值保留、ChordPro 行内歌词与 MusicXML 3.1 导出**：
  - 同拍点多声部音符保留 `maxOf(dur)` 时值不截断短音；
  - `ChordPro` 生成保留行内歌词（如 `<lyric><text>`）；
  - `MusicXmlExporter` 严格输出 `<bass><bass-step>`、精确 `<type>` + `<dot/>`、`<bend><bend-alter>2</bend-alter></bend>` 与 `<down-bow/>`/`<up-bow/>`，支持与外部制谱软件双向往返。

### 4. 真机声学采集团队向导、原子对账换机备份、买断透明与跨端桥接

- **16 秒引导式真机声学标定与本机声学画像（`4.4.1-rc1` / `schema_version = 2`）**：
  - 「我的 → 导出真机声学与零 XRun 签收报告」中的 `AcousticSignOffCaptureDialog` 升级为两阶段引导流程：
    - **阶段 0（0–2 秒）**：安静底噪采样 + 双脉冲声学往返延迟探测（外放模式下自动发射 2 次鼓点脉冲）；
    - **阶段 1–4（2–16 秒）**：屏幕依次提示弹奏 `C → G → Am → F`（每和弦 3.5 秒），实时调用 `ChordDetectorEngine` 显示识别和弦与置信度；在 **`S3` 外放伴奏双讲场景** 下自动播放吉他+鼓点参考伴奏并接入 `SpeakerReferenceCanceller` 记录真实回声抑制分贝（P50/P95 dB）。
  - 采集完成后自动保存 `signoff_*.json`（含 `per_chord_stats` 与 `calibration_samples`），同时在**本机写入绑定机型的声学画像**（`noiseFloorDbfs`、`recommendedRmsGate`、`measuredRoundTripLatencyMs`、`calibratedDeviceModel`），立即适配该手机的静音门限与延迟补偿；通过 `.daishu` 迁移至其他机型时自动回退默认值避免误配。
  - 配套离线重校准脚本 `tools/recalibrate_from_device_signoff.py`（纯 NumPy），可将真机导出的 `signoff_*.json` 通过经验贝叶斯加权 PAVA 等渗回归融合进 `chord_calibration_v1.json`。
- **防 OOM 有界流读取与 `.daishu` 原子对账备份**：
  - `DaishuOfflineBackupManager.readBoundedBytes` 限制读取上限（`32 MB`），防止超大文件引发 OOM，并提供本地化错误原因文案 `friendlyErrorReason`；
  - 恢复过程采用 `.stage_tmp` 暂存 + 回滚快照机制，支持 `billing/license.dat` 持久化迁移，并在落盘后自动清理 `recordings/practice_mic/` 中的孤儿元数据文件。
- **买断状态透明、TalkBack 无障碍与可构建 iOS SwiftPM 桥接**：
  - `LifetimeBuyoutManager` 改为 Android 安全的 `defaultBaseDir()` 并提供 `forFilesDir`；界面文案明确展示 `v4.4` 全功能 100% 免费开放；
  - `VirtualGuitarScreen` 补齐 TalkBack 无障碍 `semantics` 标签；
  - `ios-bridge/` 补齐独立 `Package.swift`、C-ABI 头文件、8 个单行 `#include` C++ shim 与 SwiftPM 单元测试，修正采样率不匹配与实时渲染非阻塞锁语义。
