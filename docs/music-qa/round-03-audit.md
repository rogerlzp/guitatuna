# DaishuTuner 音乐引擎 Round 3 最终验收独立音乐专家评审报告（`round-03`）

- **评审身份**：独立音乐专家（职业吉他手 + 混音制作人 + 产品音乐品控官）
- **四轮演进总览**：[round-00-audit.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-00-audit.md)（`65.71 / 100`） → [round-01-audit.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-01-audit.md)（`73.90 / 100`） → [round-02-audit.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-02-audit.md)（`80.26 / 100`） → [round-03-metrics.json](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-03-metrics.json)（**`89.75 / 100`**，较 R2 **`+9.49`**，四轮净提升 **`+24.04`**）
- **审计覆盖**：Layer 1 C++17 DSP（[MixingBus.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/MixingBus.cpp) / [AudioEngineCore.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp) / [SampleBank.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/SampleBank.cpp)）、Layer 2 编译调度（[PlaybackPlanCompiler.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/java/com/guitatuna/app/core/PlaybackPlanCompiler.kt)）、Layer 3 `.gbank` 音色库（`2,547,572 B ≈ 2.43 MiB` / `109` 音区，采样检索半径 `4.5` 半音）、Layer 4 AI 编曲与 L3 谱面（[ai_groove_arranger.py](file:///Users/zhengpingli/work/guitatuna/studio-backend/ai_groove_arranger.py) / [l3_flagship_scores.py](file:///Users/zhengpingli/work/guitatuna/data/scripts/l3_flagship_scores.py)）
- **最终验收裁决**：**通过 V1.2 音乐品控验收**。全 6 首基准曲全面跨过 `83+` 分线，其中 3 首跃上 `90+`（《送别》`94.45`、《绿袖子》`91.78`、《日升之屋》`90.25`），全曲跨和弦串音（`Bleed`）与真实采样命中率分别达到 `0` 与 `100%`，保持 `0` 实时堆分配、`0` NaN、`0` 削波与 **`101.72x–186.85x RT`** 实时计算性能。

---

## 一、八维度四轮量化对比（`65.71 → 73.90 → 80.26 → 89.75 / 100`）

| 维度（满分） | R0 基线 | R1 | R2 | **R3 终验** | 四轮净增 | 专家最终定性 |
| :--- | :---: | :---: | :---: | :---: | :---: | :--- |
| **1. 吉他音色真实度与起音-延音连续性 (18)** | 11.79 | 11.53 | 13.16 | **14.95** | `+3.16` | 延音覆盖率由 `18.8%–39.5%` 跃升至 **`71.6%–90.5%`**；`MixingBus` 已改用 6 组质数延迟（31–373 采样）零延迟木箱早反射；《卡农》《康定》和弦泛音周期在自相关检测 `lag≈512` 触发 5 分扣减（非 DSP 块延迟）。 |
| **2. 力度动态与反机关枪自然度 (12)** | 8.68 | 8.94 | 11.64 | **11.81** | `+3.13` | 钢弦 `Vel01 / Vel02 / Vel03` 三层激活均衡（`35%–58%` / `19%–44%` / `19%–27%`）；Lead 乐句动态标准差 `7.92–10.10`。 |
| **3. 贝斯轮廓度与低频收紧 (12)** | 6.30 | 11.17 | 11.17 | **11.17** | **`+4.87`** | 贝斯严格单声道零混响直通，`low180_side_db = -262.45 ~ -266.24 dB`，34Hz HPF + 820Hz 拨弦清晰度干净紧实。 |
| **4. 原声鼓组真实度与律动弹性 (12)** | 7.37 | 9.72 | 9.74 | **9.94** | `+2.57` | 底鼓混响泄洪清零，Open Hi-Hat Choke 与立体声声像生效；《日升之屋》《康定》获满分 `12.0/12`。 |
| **5. 主旋律与伴奏层次 / 立体声场 (14)** | 8.26 | 7.96 | 9.09 | **11.43** | `+3.17` | `Lead-Gtr` 回调至 `+1.82 ~ +4.45 dB`（仅稀疏 6/8 《日升之屋》为 `+7.00 dB`）；单音旋律锁定 `stringChannel=8`。 |
| **6. L3 谱面还原度、声部进行与可弹度 (14)** | 9.46 | 9.46 | 10.43 | **13.40** | **`+3.94`** | 全 6 曲 `Bleed = 0`（基线高达 `275`）；全 L3 `tab_lead_parity_ok = true`；《爱的罗曼史》3/4 三连音织体到位。 |
| **7. 母带响度余量、混响洁净度与外放适配 (10)** | 5.87 | 7.13 | 7.04 | **9.05** | `+3.18` | 两级母带（0.4ms 峰值捕捉 + 10ms/105ms 胶水压缩 + C1 Limiter）将 `Crest` 收敛至 `15.05–18.12`，外放/耳机响度差 `<= 0.33 dB`，零削波。 |
| **8. 实时安全与零卡顿工程稳健性 (8)** | 8.00 | 8.00 | 8.00 | **8.00** | `0.00` | `realtime_allocs = 0`、`nan_count = 0`、`clipped_samples = 0`、渲染速度 `101.72x–186.85x RT`。 |
| **综合总分 (100)** | **65.71** | **73.90** | **80.26** | **89.75** | **`+24.04`** | **全曲商业可用度与听感质变验证通过** |

---

## 二、逐曲最终表现（Round 3）

| 曲目 | 四轮演进 (`R0→R1→R2→R3`) | `LUFS` (`HP / SPK`) | `Crest` | `Lead-Gtr` | `BassSide` | `Slap512` | `Sus%` | `Bleed` |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **`pd_songbie`** (送别) | `63.01 → 73.12 → 83.02 →` **`94.45`** | -16.71 / -16.44 | 15.70 | +3.85 dB | -263.5 dB | 0.0000 | 75.8% | **0** |
| **`pd_greensleeves`** (绿袖子) | `70.26 → 74.82 → 83.29 →` **`91.78`** | -17.14 / -17.34 | 15.62 | +3.32 dB | -264.8 dB | 0.0114 | 87.5% | **0** |
| **`pd_house_rising_sun`** (日升之屋) | `69.59 → 76.21 → 76.35 →` **`90.25`** | -18.73 / -18.40 | 18.12 | +7.00 dB | -262.5 dB | 0.0000 | 71.6% | **0** |
| **`pd_canon_full`** (卡农) | `62.67 → 72.40 → 77.69 →` **`89.40`** | -16.46 / -16.16 | 15.61 | +4.45 dB | -264.0 dB | *0.0906* | 73.5% | **0** |
| **`pd_kangdingqingge`** (康定情歌) | `64.26 → 72.88 → 78.60 →` **`89.10`** | -16.16 / -16.03 | 15.05 | +2.88 dB | -266.2 dB | *0.0511* | 81.0% | **0** |
| **`pd_romance_amor`** (爱的罗曼史) | `64.46 → 73.99 → 82.61 →` **`83.54`** | -19.14 / -19.15 | 17.98 | +1.82 dB | -266.2 dB | 0.0274 | 90.5% | **0** |

---

## 三、V1.3 商业一线追赶 Backlog（诚实差距清单）

1. **母带响度距 `-14.0 LUFS` 尚差 `2.2–5.1 dB`**：当前在 `-16.16 ~ -19.14 LUFS`，V1.3 可在两级压缩后加入温和电子管/磁带软饱和级以在不压扁吉他动态的前提下再抬升 `2–3 LU`。
2. **尼龙吉他扩展多力度采样层**：目前钢弦已有 3 力度 × 2 RR（72 音区），尼龙吉他为 14 音区单力度 + 滤波器包络，V1.3 OTA 可追加 Nylon Soft/Hard 双力度层。
3. **审计工具与独奏 Rubric 精细化**：将 `slapback_512_corr` 升级为 Dirac 脉冲直测以消除《卡农》《康定》真实和弦高次泛音自相关误判；针对古典独奏曲（《爱的罗曼史》）提供无套鼓权重模型。
4. **进一步放宽中高频立体声场（`>260Hz`）**：当前整体 `stereo_corr = 0.933–0.965`，V1.3 可针对 260Hz 以上伴奏双声道增加适度 Mid/Side 宽度拓展。
