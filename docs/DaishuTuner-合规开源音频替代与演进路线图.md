# 袋鼠调音（Daishu Tuner）合规开源音频替代与音乐品质演进路线图

- **日期**：2026-12-07
- **状态**：已落地后端干净室替代实现与校验工具；端侧 C++17 / Oboe 核心由并行架构升级分支推进
- **关联文档**：
  - [`DaishuTuner-对标分析与AI成长路径方案.md`](./DaishuTuner-对标分析与AI成长路径方案.md)
  - [`Guitar-Audio-Engine-V1.0-技术架构升级方案.md`](./Guitar-Audio-Engine-V1.0-%E6%8A%80%E6%9C%AF%E6%9E%B6%E6%9E%84%E5%8D%87%E7%BA%A7%E6%96%B9%E6%A1%88.md)

---

## 一、许可证排雷：去 Rubber Band（GPL）与去 madmom（CC BY-NC-SA）干净室替代方案

为确保袋鼠调音（Daishu Tuner）面向 Google Play 与国内应用商店的闭源商业分发 100% 合规，严禁引入传染性 GPL 组件及非商用预训练权重。本阶段在 `studio-backend/` 落地了两套自研干净室（Clean-Room）纯信号处理开源替代实现：

| 被替代组件 | 原许可风险 | 自研干净室替代模块 | 许可状态 | 核心算法与验收标准 |
|---|---|---|---|---|
| **Rubber Band** | `GPL`（闭源商用需另购授权） | [`studio-backend/audio_stretch.py`](../studio-backend/audio_stretch.py) | **Clean-Room MIT** | **Laroche & Dolson 相位锁定相位声码器 + 起音瞬态相位重置**：支持 `0.4x–2.0x` 不变调变速与 `±12` 半音不变速变调；并预留 `SIGNALSMITH_CLI` 钩子，后续可无缝切换至 C++ `Signalsmith Stretch (MIT)` |
| **madmom** | 预训练权重 `CC BY-NC-SA`（禁止商用） | [`studio-backend/beat_downbeat_tracker.py`](../studio-backend/beat_downbeat_tracker.py) | **Clean-Room MIT** | **SuperFlux 抗揉弦谱通量起音检测 + 梳状自相关 BPM 估计 + Ellis (2007) Viterbi DP 节拍追踪 + 低频重音/色度变化率联合强拍推断**：支持 `4/4` 与 `3/4` 拍号识别 |

### 已挂载服务接口（[`studio-backend/app.py`](../studio-backend/app.py)）
- `GET /api/audio/engine-compliance`：输出当前后端引擎合规矩阵，确认无 GPL / CC BY-NC-SA 依赖。
- `POST /api/audio/stretch-pitch`：上传 WAV 音频执行不变调变速与不变速变调。
- `POST /api/audio/analyze-beats`：分析 BPM、拍号（`4/4` / `3/4`）、节拍网格与强拍（Downbeat）时间戳。
- `POST /api/ai/humanize-groove`：调用 [`ai_groove_arranger.py`](../studio-backend/ai_groove_arranger.py) 生成带微时差与力度曲线的吉他律动伴奏。

---

## 二、并行开发防冲突与架构衔接说明

当前仓库存在两个互补推进的工作流，职责边界如下（互不覆盖彼此代码）：

| 工作流 | 负责目录 | 核心交付物 | 衔接契约 |
|---|---|---|---|
| **端侧引擎升级流（另一会话）** | `android-app/app/src/main/cpp/engine/`、`android-app/app/src/main/java/com/guitatuna/app/core/` | `GuitarAudioEngine` 统一接口、`OboeAudioDriver`（Apache-2.0）、C++17 `engine_core`、`WaveguideStringVoice`、`.gbank` v1 加载器 `SampleBank`、`MixingBus` | 定义 `GbankHeader (32B)` + `GbankZoneEntry (24B)` 二进制规范与 `GuitarAudioEngine` 抽象接口 |
| **后端合规 DSP & 资产工具流（本会话）** | `studio-backend/`、`docs/` | `audio_stretch.py`、`beat_downbeat_tracker.py`、`ai_groove_arranger.py`、`sample_pack_builder.py`、`pytest` 回归套件 | `sample_pack_builder.py` 严格按 `EngineTypes.h` 字节布局打包/校验 `.gbank` v1，并对采样清单做许可证白名单门控 |

**合入次序约定**：
1. 端侧引擎升级流完成 Wave 1（Oboe + `GuitarAudioEngine` 接口 + `SampleBank::loadGbankV1`）后，合入主干；
2. 随后将 `sample_pack_builder.py` 校验通过的 12 锚点真实木吉他 WAV 与 `.gbank` v1 打包资产写入 `android-app/app/src/main/assets/samples/acoustic/`。

---

## 三、短期（1–2 周内最高 ROI）：商用级真琴音色落地路径

在端侧低延迟底座就绪后，短期内通过以下两条兼容路径（二选一主攻或双轨并行）一耳朵消除“合成器感”：

### 路径 A：12 锚点 CC0 真琴 WAV + `.gbank` v1 Hybrid 混合音源（主线，体积 ~2.2–2.8 MB）
1. **资产标准**：使用 [`studio-backend/sample_pack_builder.py`](../studio-backend/sample_pack_builder.py) 执行入库前门禁检查：
   - 仅放行 `CC0` / `Public Domain` / `MIT` / `Apache-2.0` / `Original-Owned`，硬性拒绝任何 `GPL` / `CC BY-NC*` / 无授权来源素材；
   - 强制 48kHz、16-bit PCM 单声道，前沿静音 `≤ 5ms`，通过 NSDF 基频校验保证 `|cents_error| ≤ 2.0`；
   - 覆盖吉他 `midi_40`（E2）至 `midi_73`（C#5）每 3 半音 1 个锚点（12 个木吉他锚点），同步配套箱鼓 Kick / Snare / HiHat / Rim / Shaker 与电贝斯锚点。
2. **发声衔接**：端侧 **Oboe (`Apache-2.0`)** 接管低延迟输出，`SampleBank` 直接加载 `.gbank` v1 资产并与双极化 Thiran 波导协同（实录起音 + 波导长延音 + 技法调制）。

### 路径 B：TinySoundFont (`MIT`) + 精简 CC0 吉他/箱鼓 SF2 采样包（快速多乐器旁路，约 5–10 MB）
- **定位**：若端侧需要快速扩展钢琴、弦乐、电吉他、多套真实鼓组等多音色合奏，可在 `GuitarAudioEngine` 接口下挂载一个极轻量的单头文件 **TinySoundFont (`tsf.h`, MIT)** 渲染器，加载 5–10MB 精简裁剪后的 CC0 SF2（SoundFont 2）音色库。
- **与路径 A 关系**：路径 A 的 Hybrid 6 弦状态机负责主奏吉他与高表达力技法（推弦/滑音/击勾弦/闷音）；TinySoundFont SF2 可作为背景乐队声部（鼓组/贝斯/键盘铺底）的快速高质量补充方案。

---

## 四、中长期（阶段 2/3）：AI 原生音色与真歌伴奏体系

1. **后端真歌四轨分轨（Demucs `MIT` / BS-RoFormer `MIT`）**：
   - 升级 [`studio-backend/stem_separator.py`](../studio-backend/stem_separator.py)，在保留现有 CPU 级 HPSS 作为极速兜底的同时，接入开源可商用的 **Demucs (`MIT`)** 云端异步推理队列，输出广播级 `Vocals / Drums / Bass / Guitar` 分轨并配合 `track_beats_and_downbeats` 自动打轴。
2. **端/云不变调变速变调（Signalsmith Stretch `MIT`）**：
   - 将端侧 C++ Wave 4 与后端 `audio_stretch.py` 的原生加速通道统一接入 **Signalsmith Stretch (`MIT`)**，支持真实原曲伴奏在 `0.75x–1.5x` 无伪影慢放与移调。
3. **AI 人性化编配与自动扫弦律动生成（[`ai_groove_arranger.py`](../studio-backend/ai_groove_arranger.py) → 端侧 `ArrangementCompiler`）**：
   - 支持 `folk_strum` / `pop_chuck` / `fingerstyle_53231323` / `waltz_34` 等风格化织体自动生成，自动注入 ±5ms 微时差（Micro-timing）、上下扫力度包络、切音闷音（Chuck）及每 4 小节结尾加花（Fill-in），最终编译为端侧 `GPL1` 播放计划驱动真琴音源渲染。
