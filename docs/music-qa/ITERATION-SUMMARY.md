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
