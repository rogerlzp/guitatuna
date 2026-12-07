# DaishuTuner 音乐引擎 Round 0 基线独立音乐专家评审报告（`round-00-baseline`）

- **评审身份**：独立音乐专家（职业吉他手 + 混音制作人 + 产品音乐品控官）
- **审计范围**：[round-00-baseline-metrics.json](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-00-baseline-metrics.json)、Layer 1 C++17 DSP（[MixingBus.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/MixingBus.cpp) / [WaveguideStringVoice.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/WaveguideStringVoice.cpp) / [AudioEngineCore.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp) / [SampleBank.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/SampleBank.cpp) / [DrumSynthBank.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/DrumSynthBank.cpp)）、Layer 2 编译调度（[PlaybackPlanCompiler.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/java/com/guitatuna/app/core/PlaybackPlanCompiler.kt)）、Layer 3 `.gbank` 音色库（[build_cc0_gbank_v1.py](file:///Users/zhengpingli/work/guitatuna/data/scripts/build_cc0_gbank_v1.py)，1.20 MiB / 107 音区）、Layer 4 编曲与 L3 谱面（[ai_groove_arranger.py](file:///Users/zhengpingli/work/guitatuna/studio-backend/ai_groove_arranger.py) / [l3_flagship_scores.py](file:///Users/zhengpingli/work/guitatuna/data/scripts/l3_flagship_scores.py)）
- **基线总分**：**`65.71 / 100`**（工程稳定性满分 `8.00/8`，但音色延音、低频混响隔离、主旋律层次、跨和弦止音与母带响度存在系统性短板）

---

## 一、Round 0 总体听感与 8 维度量化诊断

| 维度 | 基线均值 / 满分 | 得分率 | 核心病灶与代码级根因定位 |
| :--- | :---: | :---: | :--- |
| **1. 吉他音色真实度与起音-延音连续性** | **11.79 / 18** | 65.5% | ① 钢弦采样有效纯洁时长仅 ~0.31s，`sustain_coverage_pct` 仅 `18.8%–39.5%`；② `MixingBus` 512 采样 FFT 卷积未对齐直达声，产生 `slapback_512_corr = 0.1295` 梳状滤波；③ 缺少 `E5 (MIDI 76)`/`G5` 高音原生尼龙锚点。 |
| **2. 力度动态与反机关枪自然度** | **8.68 / 12** | 72.3% | ① `Vel01` 上限仅 `55` 导致轻扫层几乎全休眠（`0.0%–1.1%`）；② Lead 仅 3 档段级硬编码（`lead_vel_std = 3.65–4.60`）。 |
| **3. 贝斯轮廓度与低频收紧** | **6.30 / 12** | 52.5% | Bass 灌入 Master 立体声 FDN 混响（`bass_reverb_side_db = -14.8 ~ -16.2 dB`），且 98/196Hz 箱体 EQ 过度叠加。 |
| **4. 原声鼓组真实度与律动弹性** | **7.37 / 12** | 61.4% | Kick 灌入 FDN 混响（`drums_low_side_db = -15.1 ~ -17.2 dB`）；缺失 Open Hi-Hat Choke；Chuck 走粗糙白噪合成。 |
| **5. 主旋律与伴奏层次 / 立体声场** | **8.26 / 14** | 59.0% | 4/6 首曲目 **Lead 被伴奏吉他淹没**（`lead_to_gtr_db = -3.08 ~ -0.46 dB`）；Lead 哈希通道 `8+(m&3)` 破坏连奏；声场偏窄（`stereo_corr = 0.915–0.932`）。 |
| **6. L3 谱面还原度、声部进行与可弹度** | **9.46 / 14** | 67.6% | 跨和弦串音爆炸（《送别》`275` / 《卡农》`269`）；《爱的罗曼史》缺 3/4 三连音（9 音/小节）。 |
| **7. 母带响度余量、混响洁净度与外放适配** | **5.87 / 10** | 58.7% | `headroom = 0.68` 过低导致响度仅 `-23.2 ~ -26.6 LUFS`；外放模式响度不升反跌 ~0.9 dB。 |
| **8. 实时安全与零卡顿工程稳健性** | **8.00 / 8** | 100% | `realtime_allocs = 0`、`nan = 0`、`clip = 0`、`73x–115x RT`。 |

---

## 二、逐曲成绩单（Baseline）

| 曲目 | 总分 | `LUFS` | `Crest` | `Lead-Gtr` | `BassSide` | `Slap512` | `Sus%` | `Bleed` |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| `pd_songbie` (送别) | 63.01 | -23.6 | 19.0 | -1.51 dB | -16.2 dB | **0.1295** | 19.6% | **275** |
| `pd_canon_full` (卡农) | 62.67 | -23.4 | 18.7 | -0.87 dB | -15.7 dB | **0.1046** | 18.8% | **269** |
| `pd_romance_amor` (爱的罗曼史) | 64.46 | -26.6 | 14.6 | **-3.08 dB** | -15.0 dB | 0.0000 | 37.2% | 28 |
| `pd_greensleeves` (绿袖子) | 70.26 | -23.9 | 18.5 | +0.98 dB | -14.8 dB | 0.0000 | 39.5% | 68 |
| `pd_house_rising_sun` (日升之屋) | 69.59 | -25.6 | 21.2 | +1.38 dB | -15.5 dB | 0.0000 | 20.2% | 58 |
| `pd_kangdingqingge` (L2 康定情歌) | 64.26 | -23.2 | 18.8 | -0.46 dB | -16.0 dB | 0.0173 | 23.9% | 68 |

---

## 三、跨层整改工单（Round 1 -> Round 2 路线）

- **P0-1 `[Layer 1 C++ DSP]`**：消除 `MixingBus` 512 采样 FFT 卷积直达冲激引起的 Slapback 梳状滤波（目标 `< 0.03`）；重调吉他箱体 EQ 去 240Hz 浑浊并新增专用 `LeadBus` 与 `BassBus` 处理链。
- **P0-2 `[Layer 1 C++ DSP]`**：混响 Send 与低频隔离（`220Hz` 混响高通 + `Bass`/`Kick` 零混响直通），实现 `Open Hi-Hat Choke`，优化主旋律增益抬升（目标 `Lead-Gtr = +1.5 ~ +5.0 dB`），将 `findZone` 搜索半径扩至 `4.5` 半音。
- **P0-3 `[Layer 1 C++ DSP]`**：母带响度与胶水压缩器校准（目标 `-15.5 ~ -11.5 LUFS`、`clipped_samples == 0`），优化 `Speaker Opt` 谐波激励与中频清晰度补偿。
- **P0-4 `[Layer 3 .gbank V1.2]`**：充分利用 2.6MB 预算，延长钢弦/尼龙/贝斯/钹真实采样延音（目标 `sustain_coverage_pct >= 80%`），重调钢弦三层力度门限 `Vel01 (0..74) / Vel02 (75..102) / Vel03 (103..127)` 唤醒轻扫层，补齐尼龙 `E5 (MIDI 76)` 与 `G5 (MIDI 79)` 高音锚点。
- **P0-5 & P1-1/P1-2 `[Layer 2 + Layer 4]`（Round 2 实施）**：和弦边界止音消除 `Bleed -> 0`、Lead 单声道 `stringChannel=8` 连奏修复、鼓组立体声声像扩展、《爱的罗曼史》3/4 三连音 `romance_triplet_34` 与全曲精细旋律动态弧线。
