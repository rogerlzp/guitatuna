# 袋鼠调音（DaishuTuner `4.2.0-rc1`）功能规格文档

**包名：** `com.daishu.tuner` · **版本：** `4.2.0-rc1`（`versionCode 18`）  
**更新日期：** 2026-12-22  
**产品定位：** 无广告、零网络权限、离线优先——从安全调准琴弦，到自带乐谱降维跟弹与实琴复盘的精品练琴工作台。

---

## 一、四大主导航与核心功能矩阵

### Tab 1 · 调音台（`TunerScreen`）

- **精准多乐器检测**：支持民谣吉他、古典吉他、尤克里里与 4 弦贝斯，涵盖自动识弦、手动锁弦与半音阶模式（`chromatic`）；统一校准 `A4 (415–465 Hz) × Capo (0–7)` 到显示目标、DSP 检测基准与琴头参考音试听。
- **14 套内置调弦 + 自定义调弦**：
  - 吉他（10 套）：Standard、Drop D、Eb Standard、Open G、DADGAD、Open D、Open E、Double Drop D、Drop C、Nashville High-Strung；
  - 尤克里里（2 套）：High-G、Low-G；
  - 贝斯（2 套）：4-String Standard (E-A-D-G)、4-String Drop D (D-A-D-G)；
  - **自定义调弦（`CustomTuningStore`）**：调音选择器内支持新建/删除自定义调弦，逐弦 `- / +` 调节 MIDI（`24..88`）并实时预览音名与高张力告警（高于标准弦 `> +5` 半音时明确提示风险）；本机原子落盘，英文模式自动去中文防泄漏。
- **四层防断弦安全护栏（`TunerSafetyGuard`）**：
  1. 目标弦超张力分级提醒（新换弦模式收紧阈值）；
  2. `±12` 半音八度误判拦截；
  3. `WRONG_DIRECTION` 拧反方向看门狗（`> +0.5` 半音仍连升拦截）；
  4. `STALLED_PEG` 疑似拧错旁弦停滞检测（持续 ≥ 3.5 秒音高未变）；诚实声明 `3+3` 琴头旋向相反与老旧弦物理疲劳边界。
- **完成进度与续练衔接**：按真实弦数（`6/6`、`4/4`）判定完成，支持重置与跑音复拨提醒，调准后一键进入今日推荐曲目。

### Tab 2 · 弹琴（`VirtualGuitarScreen`）

- **内置 123 音区 CC0 采样与物理波导混合引擎**：支持钢弦、尼龙弦、电清音、电失真、尤克里里与贝斯 6 种音色模式，零开屏广告、低延迟拨弦/扫弦/切音与本地循环录制回放。

### Tab 3 · 曲库与练琴页（`LibraryScreen` + `SongDetailScreen`）

- **64 首全核验合规短练与公版曲目（`VERIFIED`）**：
  - 吉他 52 首公版/练习曲 + 尤克里里 6 首 + **新增 4 首原创贝斯律动练习** + **新增 2 首免横按七和弦分解练习**；
  - 和弦指法图扩展至 **46 个**（含 6 个贝斯根五八度基础把位）；
  - 全部曲目均附个体化 `source_reference` 版权台账（见 [`CATALOG-RIGHTS-LEDGER.md`](./CATALOG-RIGHTS-LEDGER.md)）。
- **端侧离线「自带谱私教」导入与导出（零网络、防安全风险）**：
  - 支持本机通过 `OpenDocument` 打开 **`.gp3 / .gp4 / .gp5` 二进制谱**、**`.musicxml / .xml` 乐谱**、**`.mxl` 压缩乐谱** 及 **粘贴双行词谱 / ChordPro**；
  - 全部私有导入强制 `isPrivateImport = true`（严禁公开发布）：若含真实可弹六线谱且无解析警告，标为 `PRIVATE_SOURCE_TAB / SOURCE_TAB_PARSED`，允许伴奏与跟弹；若含复杂连音/多声部删减警告或无音符，fail-closed 回退为 `NEEDS_REVIEW` 或 `NO_SOURCE_TAB`；
  - 支持将任意曲目一键 **导出为 MusicXML（`.musicxml`）** 并通过 `FileProvider` 本地分享。
- **练琴页核心体验升级**：
  - **实琴麦克风 WAV 录音与时间轴复盘（`PracticeMicRecorder` + `PracticeTakePlayer`）**：跟弹开启麦克风时异步零阻塞录下 `22050 Hz` PCM16 WAV，在判分触发瞬间按精确样本偏移记录 `RecordedJudgeMarker`（`Early / Perfect / Late` + 目标/识别和弦）；停麦后立即呈现紧凑复盘条，支持本地回放对齐高亮和弦标记与一键分享 WAV（自动保留最近 20 条）；
  - **日间浅色高对比谱面模式**：练琴页顶部一键切换 `☀ 浅色谱面 / 🌙 深色`，并持久化至 `LearnerProfile.themeMode`；
  - **直播多帧平滑与外放软降级**：`TemporalChordSmoother`（4 帧滑窗 + 2-of-3 共识）消减单帧抖动；连续 3 帧 `echoRejected` 时弹出温和「静音伴奏 / 改戴有线耳机」引导卡片。

### Tab 4 · 我的（`ProfileScreen`）

- 个人资料、今日续练、练习历史、偏好设置（音色、左手/右手琴、**深色琴房 / 日间浅色谱面**）；
- **零网络隐私认证徽章** + 本机离线双语隐私政策弹窗（`assets/privacy_policy.html`，零外链）；
- **真机声学与零 XRun 签收报告导出**：调用 `AcousticFieldSignOffEngine` 采集当前设备机型、后端（Oboe/Fallback）、`sampleRate`、`framesPerBurst` 与 `xrunDelta`，生成本机 JSON 并支持 `FileProvider` 分享；
- **永久免费核心与一次性买断透明承诺卡**：明示核心功能 100% 免费无广告无自动续费，未来可选高级包仅采用一次性终身买断（按币种本地化展示）。

---

## 二、学习引擎与商业边界

- **29 节点技能图谱**：18 和弦 + 8 换把 + 节奏 + 音准（支持 `D7 / E7 / G7 / Bm7 / B7` 等七和弦物理闷弦诊断对齐）。
- **无幸存者偏差诊断**：区分高置信（`>= 0.60`，权重 `1.0`）与弱起音（`[0.42, 0.60)`，权重 `0.5`），闷弦占比 `>= 45%` 时触发 `WEAK_FRETTING_OR_MUTED_STRINGS` 并给出放慢立指 1 分钟处方。
- **记忆遗忘曲线与稳定度间隔**：超期后以 12 天半衰期平滑衰减（不低于 `0.35 * mastery`），常规 `[1, 3, 7, 14]` 天达标后，高稳定度技能平滑扩展至 `21–28` 天，退化自动回档。
- **明确不做的事（Non-Goals）**：
  - 不卷百万级灰色版权 UGC 曲库；
  - 不做免费试用转自动续费订阅墙或开屏弹窗广告；
  - 不做重资产真人视频课大平台或云端 GPU 分轨服务；
  - 在没有真实来源谱面时，绝不伪造假六线谱/假伴奏欺骗用户。
