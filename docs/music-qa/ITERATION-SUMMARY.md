# DaishuTuner 音乐引擎四层迭代与三系统协同总结报告

## 一、三系统（Antigravity × Cursor × mcode）协同闭环架构

本项目将音频产品工程划分为四层解耦资产，并建立无冲突文件所有权矩阵与共享离线验收工具链：
1. **Antigravity（Layer 1 C++17 DSP/Oboe + Layer 3 `.gbank` 音色库）**：负责 [MixingBus.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/MixingBus.cpp)、[AudioEngineCore.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp)、[WaveguideStringVoice.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/WaveguideStringVoice.cpp)、[DrumSynthBank.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/DrumSynthBank.cpp) 与 [build_cc0_gbank_v1.py](file:///Users/zhengpingli/work/guitatuna/data/scripts/build_cc0_gbank_v1.py)。
2. **Cursor（Layer 2 Android/Compiler/诊断 + Layer 4 上游律动与 Studio）**：负责 [PlaybackPlanCompiler.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/java/com/guitatuna/app/core/PlaybackPlanCompiler.kt)、[CatalogRepository.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/java/com/guitatuna/app/data/CatalogRepository.kt)、[ai_groove_arranger.py](file:///Users/zhengpingli/work/guitatuna/studio-backend/ai_groove_arranger.py) 与 Studio OTA。
3. **mcode（独立音乐专家 & 产品试听 QA）**：使用 [SongRendererCli.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/host_tests/SongRendererCli.cpp) + [music_expert_audit.py](file:///Users/zhengpingli/work/guitatuna/tools/music_expert_audit.py) 对产品真曲渲染输出进行 8 维度 100 分制听感打分与开单，并精修 [l3_flagship_scores.py](file:///Users/zhengpingli/work/guitatuna/data/scripts/l3_flagship_scores.py)。

协作协议与启动提示词归档于：[THREE-SYSTEM-WORKFLOW.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/THREE-SYSTEM-WORKFLOW.md)、[antigravity-dsp-layer1-3.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/prompts/antigravity-dsp-layer1-3.md)、[cursor-app-layer2-4.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/prompts/cursor-app-layer2-4.md)、[mcode-music-expert-qa.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/prompts/mcode-music-expert-qa.md)。

---

## 二、四轮闭环迭代总战报（`65.71 → 89.75 / 100`，`+24.04` 分）

| 迭代轮次 | 核心动作 | `.gbank` 规格 | 综合得分 | 关键声学跃迁 |
| :--- | :--- | :---: | :---: | :--- |
| **Round 0** ([round-00-audit.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-00-audit.md)) | 基线体检 | 1.20 MiB / 107 区 | **65.71** | 暴露 512 采样 Slapback、Bass 灌入混响、Lead 被淹没、Bleed 275 处、延音仅 0.31s |
| **Round 1** ([round-01-audit.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-01-audit.md)) | Layer 1 分总线去混响/Open Hat Choke + Layer 3 V1.2 109 音区 | 2.14 MiB / 109 区 | **73.90** (`+8.19`) | `BassSide -15.5 → -257 dB`；`Sus 19%→70.8%`；`LUFS +5 LU` |
| **Round 2** ([round-02-audit.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-02-audit.md)) | Layer 2 连奏/声像/时长编译 + Layer 4 三连音与乐句呼吸弧线 | 2.14 MiB / 109 区 | **80.26** (`+6.36`) | `Vel01` 轻扫激活至 `35%–55%`；`Lead` 单声道连奏修复；`lead_vel_std 3.8→9.4` |
| **Round 3** ([round-03-audit.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-03-audit.md)) | Layer 1 零延迟木箱腔体 + 混音重平衡 + 两级母带 + `.gbank` 延音终调 | **2.43 MiB / 109 区** | **89.75** (`+9.49`) | **`pd_songbie 94.45`、全曲 `Bleed=0`、`Lead-Gtr` 黄金区间、`196x RT` 零分配** |

---

## 三、试听对照音频路径（`/tmp/guitatuna_qa/`）

- Round 0 基线试听目录：`/tmp/guitatuna_qa/round-00-baseline/`（含 `*_hp.wav`, `*_spk.wav`, `*_lead/guitar/bass/drums.wav`）
- Round 1 试听目录：`/tmp/guitatuna_qa/round-01/`
- Round 2 试听目录：`/tmp/guitatuna_qa/round-02/`
- **Round 3 终版试听目录**：`/tmp/guitatuna_qa/round-03/`（可直接 AB 对比 `round-00-baseline/pd_songbie_hp.wav` 与 `round-03/pd_songbie_hp.wav`）

---

## 四、Round 4（Rubric v2 口径）：`round-03r → round-04` 实证跃迁（`83.63 → 94.22 / 100`）

> **重要口径说明**：自 Round 4 起全面启用更严格的 **Rubric v2**（[RUBRIC-V2.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/RUBRIC-V2.md)，tag `music-qa-rubric-v2`），全部 18 首曲目直接由 Kotlin `PlaybackPlanCompiler` 导出真曲 `.gpl1` 并修正 ITU-R BS.1770-4 双声道求和与 4× 过采样真峰值检测。**Rubric v1（Round 0–3 的 `65.71 → 89.75`）与 Rubric v2 使用两把不同标尺，分数不可直接跨口径比较。**

| 阶段 / 数据集 | 全集 (18 首) | 开发集 (12 首) | 留出集 (6 首) | 硬门槛通过率 | 耳机响度极差 | 外放 vs 耳机响度差 (`max`) |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| **`round-03r` 基线** ([round-03r-baseline.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-03r-baseline.md)) | 83.63 | 83.51 | 83.89 | `0 / 18` FAIL (`-0.48..+0.01 dBTP`) | `3.72 LU` (`-16.0..-12.3`) | `<= 0.6 LU`（但无有效低频高通） |
| **`round-04` 终版** ([round-04-audit.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-04-audit.md)) | **94.22** (`+10.59`) | **94.81** (`+11.30`) | **93.05** (`+9.17`) | **`18 / 18` PASS** (`<= -1.08 / -1.18 dBTP`) | **`0.29 LU`** (`-16.01..-15.72`) | **`0.58 LU`**（4 阶 165 Hz HPF 降低频 `+21.3..+25.9 dB`） |

### Round 4 四层核心落地动作

1. **Layer 1（C++17 引擎）**：落地 4× 多相 FIR 48 采样前瞻真峰值限幅器（耳机 `-1.10 dBTP` / 外放 `-1.30 dBTP` 上限）、原子级 20 ms 平滑 `setMasterTrimDb` + JNI、外放 4 阶 `165 Hz` 高通 + 零分配差分 BS.1770 K 加权响度匹配伺服、采样-波导零相移周期捕获无缝延音衔接（钢弦 `T30 1.354s → 3.348s`、`max_step 8.959 → 3.035 dB`）与 Oboe `nativeGetStreamStats` 回调遥测。
2. **Layer 2（Kotlin 编译器 & 诊断 UI）**：`PlaybackPlanCompiler` 引入和声感知 `let-ring`（共同音最多跨 2 个换和弦点，非共同音至 `C + 25 ms`，去除了跨和弦 1.06× 粗暴截断）、接入 `loudnessTrimDb` 并在 `ToolkitScreen` 诊断面板展示 `RT Callback (Avg/Max)`（µs）与 `XRun Count`。
3. **Layer 4（谱面与响度元数据，严格隔离留出集）**：仅强化开发集独奏曲（`pd_romance_amor` `+40.39`、`pd_bourree_em` `+13.39`、`pd_greensleeves` `+6.50`）最高声部力度差；新增 [compute_loudness_trim.py](file:///Users/zhengpingli/work/guitatuna/data/scripts/compute_loudness_trim.py) 离线迭代计算逐曲补偿并写入 [catalog.json](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/assets/catalog.json)。
4. **QA 与试听交付资产**：
   - 执行方案与口径：[ROUND-04-PLAN.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/ROUND-04-PLAN.md)、[RUBRIC-V2.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/RUBRIC-V2.md)
   - 真机待测清单：[round-04-device-report.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-04-device-report.md)（当前无连接真机，标记“未验证”）
   - 测试安装包：[DaishuTuner-v3.4.0-beta3-round4-debug.apk](file:///Users/zhengpingli/work/guitatuna/releases/DaishuTuner-v3.4.0-beta3-round4-debug.apk)
   - 盲听与整曲试听包：[music-qa-round04-audition-bundle.zip](file:///Users/zhengpingli/work/guitatuna/releases/music-qa-round04-audition-bundle.zip)（含 `round-00-baseline`、`round-03r`、`round-04` 及 `listening-kit-01` / `listening-kit-02`）

---

## 五、Round 5（音频听感破壁版，Rubric v2 口径）：`round-04 → round-05`（`94.22 → 96.04 / 100`）

> 继 Round 4 将客观 Rubric v2 推至 `94.22` 后，团队通过独立 AI 多模态盲听（Kit #1 6W/0L、Kit #2 5W/5L）定位出客观指标尚未充分暴露的 4 项真实听感短板（声场偏窄、let-ring 下主伴黏连、LRA 动态偏平/单层尼龙、古典独奏 0:08 突兀摇滚碎音镲），在 Round 5 完成定向破壁优化与低端机 `O(1)` 性能回血，随后经由 **100% 盲听 Kit #3（`R4 vs R5 + 隐藏 R0`，25 段 / 10 首）** 交叉验收通过。

| 阶段 / 数据集 | 全集 (18 首) | 开发集 (12 首) | 留出集 (6 首) | 硬门槛通过率 | 耳机响度极差 | 主机渲染速度 | AI 多模态盲听对比 |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **`round-03r` 基线** ([round-03r-baseline.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-03r-baseline.md)) | 83.63 | 83.51 | 83.89 | `0 / 18` FAIL | `3.72 LU` | — | — |
| **`round-04`** ([round-04-audit.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-04-audit.md)) | 94.22 | 94.81 | 93.05 | `18 / 18` PASS | `0.29 LU` | `110.3x RT` | Kit #2 `5W / 5L (50%)`, `rho=0.091` |
| **`round-05` 终版** ([round-05-audit.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-05-audit.md)) | **96.04** (`+1.82`) | **96.34** (`+1.53`) | **95.45** (`+2.40`) | **`18 / 18` PASS** | **`0.18 LU`** | **`154–156x RT`** | **Kit #3 `8W / 2L (80%)`, `rho=0.4633` (`p=0.03964`)** |

### Round 5 四大听感修复与性能回血
1. **Layer 1（C++17 引擎）**：[MixingBus.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/MixingBus.cpp) 新增单声道零相消 Schroeder 全通反对称立体声展宽（`stereo_corr_hi260 0.919..0.961 → 0.850..0.925`）、放宽 Stage 2 胶水压缩并重塑稀疏 `O(1)` 循环单调队列限幅 + 无分支连续 FIR 缓冲区（`110.3x → 154–156x RT`，`allocs=0`）；[AudioEngineCore.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp) 重调主伴比例与实时 `-1.5 dB` 主旋律闪避让位（全 18 曲 `Lead-Gtr` 全面转正至 `+0.93..+6.90 dB`，`Dim 5: 11.43 → 12.99`）；[WaveguideStringVoice.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/WaveguideStringVoice.cpp) 落地 60 ms RMS 匹配余弦衔接与柔化贝斯衰减（钢弦 `T30 3.553s`、尼龙 `3.279s`、贝斯 `4.375s`）。
2. **Layer 3（`.gbank V1.3`）**：[build_cc0_gbank_v1.py](file:///Users/zhengpingli/work/guitatuna/data/scripts/build_cc0_gbank_v1.py) 扩充为 **123 个 CC0 音区**（`2,803,324` 字节，`2737.6 KB < 2.89 MB`），尼龙升级为 14 锚点 × 双力度层（指肉暖音 / 指甲亮音）。
3. **Layer 4（编曲规则与动态弧线）**：[build_seed_catalog.py](file:///Users/zhengpingli/work/guitatuna/data/scripts/build_seed_catalog.py) 按分类/乐器通用路由 `classical_solo` / `gentle_folk` / `acoustic_kit` 鼓组轮廓（消除古典 0:08 摇滚碎音镲违和感，零留出集特判）；[ai_groove_arranger.py](file:///Users/zhengpingli/work/guitatuna/studio-backend/ai_groove_arranger.py) 扩展段落对比与 4 小节呼吸弧线，并重算 [loudness_trims.json](file:///Users/zhengpingli/work/guitatuna/data/catalog/loudness_trims.json)。
4. **交付与归档资产**：
   - 执行与下一阶段路线图：[ROUND-05-PLAN.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/ROUND-05-PLAN.md)
   - Round 4 AI 盲听诊断报告：[round-04-ai-blind-listening.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-04-ai-blind-listening.md)
   - Round 5 终验报告与数据：[round-05-audit.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-05-audit.md)、[round-05-metrics.json](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-05-metrics.json)
   - 盲听包 #3 与 AI 盲听表：[listening-kit-03/ai_blind_scores.csv](file:///Users/zhengpingli/work/guitatuna/artifacts/music-qa/listening-kit-03/ai_blind_scores.csv)（AI 多模态盲听评审；人类待填表 [score_sheet.csv](file:///Users/zhengpingli/work/guitatuna/artifacts/music-qa/listening-kit-03/score_sheet.csv) 保留空白）
   - 真机待测清单：[round-05-device-report.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-05-device-report.md)（未验证）
   - 测试安装包：[DaishuTuner-v3.4.0-beta4-round5-debug.apk](file:///Users/zhengpingli/work/guitatuna/releases/DaishuTuner-v3.4.0-beta4-round5-debug.apk)（Android JVM `31/31` 全绿）
   - 试听交付压缩包：[music-qa-round05-audition-bundle.zip](file:///Users/zhengpingli/work/guitatuna/releases/music-qa-round05-audition-bundle.zip)（含 `round-04`、`round-05` 全曲耳机/外放与 `listening-kit-03`）

### 下一步主线切换：方向 B（产品增长与 AI 核心壁垒）
Round 5 封版（`tag: round-05`）后，后续工程将从音频底层转向 [ROUND-05-PLAN.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/ROUND-05-PLAN.md) 第二部分规划的 **方向 B**（待选定首优先级后启动）：
- **B1**：合法曲库规模化流水线（18 首 → 100–200+ 首 + 自动 `loudness_trim` + Rubric v2 门禁）；
- **B2**：Wave 4 外放参考谱减 + 端侧轻量 CNN 多音识别升级（边放伴奏边弹不误判）；
- **B3**：Android `WorkManager` 间隔复习提醒与召回/内测基建。
