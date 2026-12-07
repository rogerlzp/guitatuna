# DaishuTuner 音乐引擎 Round 1 独立音乐专家评审报告（`round-01`）

- **评审身份**：独立音乐专家（职业吉他手 + 混音制作人 + 产品音乐品控官）
- **对比基线**：[round-00-audit.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-00-audit.md)（`65.71 / 100`） → [round-01-metrics.json](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-01-metrics.json)（**`73.90 / 100`**，**`+8.19`**）
- **核心结论**：Round 1（Layer 1 DSP 初改 + Layer 3 `.gbank V1.2` 扩容至 `2.14 MiB / 109 音区`）成功根治了**低频混响泄洪**（贝斯与底鼓彻底收紧干爽）和**外放模式音量反跌**两大顽疾，但在混音与延音链路中暴露了三项待收口问题：**Lead 压倒伴奏（`+6.2 ~ +10.5 dB`）**、**512 采样 FFT 卷积块延迟尚未彻底替换为零延迟结构**、**母带峰值顶棚但 LUFS 仍偏低（`-18.7 ~ -21.9 LUFS`）**，且 Layer 2/4 的**跨和弦串音（275 处）**与**单声道连奏通道**待 Round 2 解决。

---

## 一、Round 0 → Round 1 八维度量化对比

| 维度 | Round 0 | Round 1 | 净变化 | 专家听感与代码级诊断 |
| :--- | :---: | :---: | :---: | :--- |
| **1. 吉他音色真实度与起音-延音连续性 (18)** | 11.79 | **11.53** | `-0.26` | 延音覆盖率由 `18.8%–39.5%` 大幅提升至 **`40.1%–70.8%`**；但 `processGuitarBus` 仍走 512 采样延迟 FFT 卷积，且检测窗未隔离开 95Hz 吉他基频。 |
| **2. 力度动态与反机关枪自然度 (12)** | 8.68 | **8.94** | `+0.26` | 全曲动态范围增至 `9.3–15.2 dB`；但审计工具 `vel01` 边界未同步 V1.2（仍按 `<=70` 判定），且 Lead 仍为 3 档硬编码。 |
| **3. 贝斯轮廓度与低频收紧 (12)** | 6.30 | **11.17** | **`+4.87`** | **本轮最大胜利**：Bass 零混响直通，`bass_reverb_side_db` 由 `-15 dB` 骤降至 **`-256 ~ -260 dB`**。 |
| **4. 原声鼓组真实度与律动弹性 (12)** | 7.37 | **9.72** | **`+2.35`** | Kick 零混响直通使 `drums_low_side_db` 降至 **`-39.3 ~ -58.9 dB`**，Open Hi-Hat Choke 落地；鼓组立体声声像可进一步拉宽。 |
| **5. 主旋律与伴奏层次 / 立体声场 (14)** | 8.26 | **7.96** | `-0.30` | Lead 从被淹没反向超调至 **`+6.19 ~ +10.46 dB`**；伴奏退缩过深且 `Lead` 占 4 哈希通道。 |
| **6. L3 谱面还原度、声部进行与可弹度 (14)** | 9.46 | **9.46** | `0.00` | Round 2 范围：《送别》`275` /《卡农》`269` 跨和弦串音与《爱的罗曼史》3/4 三连音待治。 |
| **7. 母带响度余量、混响洁净度与外放适配 (10)** | 5.87 | **7.13** | **`+1.26`** | 削波 `0`、`Speaker Opt` 外放响度与清晰度修复；但 `approx_lufs` 仅 `-18.7 ~ -21.9 LUFS`（因 8ms 起音放过瞬态顶棚）。 |
| **8. 实时安全与零卡顿工程稳健性 (8)** | 8.00 | **8.00** | `0.00` | `realtime_allocs = 0`、`nan_count = 0`、`clipped_samples = 0`、`72x–107x RT`。 |

---

## 二、Round 2（Layer 2 + Layer 4）与 Round 3（Layer 1 + Layer 3 终调）行动工单

### Round 2 工单（Layer 2 编译与 Layer 4 编曲/L3 精修）
- **R2-1 `[Layer 2: PlaybackPlanCompiler.kt & music_expert_audit.py]`**：按 `tab_measures` 和弦切分点严格截断 `guitar` / `bass` 的 `durationTicks`（预留 35ms 换把间隙），透传事件 `durMs`，消灭跨和弦串音（目标 `Bleed -> 0`）。
- **R2-2 `[Layer 2: PlaybackPlanCompiler.kt]`**：单音旋律统一使用 `stringChannel = 8` 修复 `HAMMER_PULL` 连奏；拓展鼓组立体声声像（Crash `-44`, Rim `-24`, Snare `-12`, ClosedHat `+38`, OpenHat `+44`, Ride `+50`）。
- **R2-3 `[Layer 4: ai_groove_arranger.py]`**：为《爱的罗曼史》新增标准 3/4 拍 9 音三连音织体 `romance_triplet_34`；在 `arrange_structured_song` 中输出严格防串音 `dur_ms`；拉开强弱扫弦/分解动态（`0.40–0.96`）充分激活 `Vel01` 轻弹层。
- **R2-4 `[Layer 4: l3_flagship_scores.py]`**：重编《卡农》前 2 小节 Lead 避开 Bass 低音撞车；替换 3 档硬编码为连续乐句呼吸力度弧线（目标 `lead_vel_std >= 7.0`），保持 `tab_lead_parity_ok == true`。

### Round 3 工单（Layer 1 零延迟 DSP + 母带两级限幅 + Layer 3 终调）
- **R3-1 `[Layer 1: MixingBus.cpp]`**：将 `processGuitarBus` 中存在 512 采样延迟的 FFT 卷积替换为 **零延迟时域短腔体早反射（100% Zero-Delay Wood Chamber）**，彻清 10.67ms 梳状滤波。
- **R3-2 `[Layer 1: AudioEngineCore.cpp & MixingBus.cpp]`**：混音比例回调至黄金区（`Lead: 0.46 -> 0.34`, `Guitar: 0.21 -> 0.27`, `Bass: 0.33 -> 0.38`, `Kick: 0.86 -> 0.78`），确保 `Lead-Gtr` 落在 `+2.0 ~ +4.5 dB` 舒适区间；拉宽伴奏立体声像。
- **R3-3 `[Layer 1: MixingBus.cpp]`**：母带串联 **0.5ms 快起透明峰值抑制器 + 5ms/90ms 3:1 胶水压缩 + Soft-Knee C1 Limiter**，推升响度至 **`-15.0 ~ -12.5 LUFS`** 且 `clipped_samples == 0`。
- **R3-4 `[Layer 3 & 审计对齐]`**：利用 `.gbank` 剩余约 410 KB 空间延长钢弦延音；校准 `tools/music_expert_audit.py` 的 `vel01 <= 74` 区间、跨行 `findZone` 搜索半径匹配及 `>1.5kHz` Slapback 检测。
