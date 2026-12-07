# DaishuTuner Round 5 执行计划（音频破壁）与后续产品方向 B 路线图

- **制定时间**：2026-12-07
- **基准基线**：tag `round-04`（[round-04-metrics.json](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-04-metrics.json)，Rubric v2 全集 `94.22 / 100`，开发集 `94.81`，留出集 `93.05`）及 AI 盲听诊断 [round-04-ai-blind-listening.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-04-ai-blind-listening.md)
- **约束红线**：不修改、不还原、不暂存 `indie-matrix-9/` 与 `docs/DaishuTuner-对标分析与AI成长路径方案.{md,pdf}`；不修改已冻结的 Rubric v2（`tools/music_expert_audit.py`、`tools/music_qa/**`）；任何调参脚本严禁硬编码留出集 ID；严禁 `git push`。

---

## 第一部分：Round 5 音频听感破壁版（当前优先执行）

针对 Round 4 AI 真盲听挖出的 4 个直接可听痛点与低端机 CPU 余量问题，制定 4 项跨层改造：

### R5-1 · Layer 1（C++17 引擎）：立体声声场、主伴动态让位、动态释放、`O(1)` 限幅与无缝延音

| 子项 | 修改文件与方案 | 验收标准 |
| :--- | :--- | :--- |
| **立体声双麦空气感展宽** | [MixingBus.h](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/include/MixingBus.h)、[MixingBus.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/MixingBus.cpp)：在 `processGuitarBus` 与 `processLeadBus` 末级加入零分配高通+级联 Schroeder 全通反对称立体声扩展（Side 与 Mid 正交，`L+R` 单声道折叠零相消、零梳状染色）。 | 全 18 首 `stereo_corr_hi260` 落入 `0.65..0.89`；Dim 8 IR 保持 `10.00 / 10`（`peak_idx=0`）。 |
| **主旋律突出 + 实时让位** | [AudioEngineCore.h](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/include/AudioEngineCore.h)、[AudioEngineCore.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp)：`LEAD` 增益 `0.37 → 0.425`、`GUITAR` 增益 `0.25 → 0.220`；同时当 `hasLeadSignal && hasAcousticGuitarSignal` 时由主旋律包络平顺触发至多 `1.5 dB` 伴奏动态闪避（纯分轨渲染 `hasLeadSignal=false` 时零影响）。 | 大多数曲目 `lead_to_gtr` 进入 `+1.5..+5.0 dB` 黄金区；`Dim 5 >= 13.0 / 14`。 |
| **释放胶水压缩 + `O(1)` 单调队列限幅** | [MixingBus.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/MixingBus.cpp)：Stage 2 阈值放宽至 `0.31`、压缩比 `2.0:1`、补偿 `1.72`（耳机与外放参考路完全一致）；Stage 3 前瞻最小值改环形数组 `O(1)` 单调队列 + 低电平快速旁路。 | 30 s 四轨并发渲染恢复 `>= 150x RT`（目标 `170–210x RT`），`allocs=0`，真峰值 `<= -1.0 dBTP`。 |
| **能量匹配 60 ms 波导衔接** | [WaveguideStringVoice.h](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/include/WaveguideStringVoice.h)、[WaveguideStringVoice.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/WaveguideStringVoice.cpp)：把采样→波导交叉淡变拉长至 `60 ms`，跟踪双侧平滑 RMS 比例自动补偿衔接增益并柔化贝斯波导衰减。 | `steel / nylon / bass` 探针 `max_step_db` 较 Round 4 明显下降（目标吉他 `<= 2.0 dB`）。 |

### R5-2 · Layer 3（`.gbank V1.3`）：补齐尼龙吉他双力度层

- **修改文件**：[build_cc0_gbank_v1.py](file:///Users/zhengpingli/work/guitatuna/data/scripts/build_cc0_gbank_v1.py)
- **方案**：基于已审计 CC0 `freepats/spanish-classical-guitar` 14 个原生锚点拆分为 **2 个力度层 × 14 音区 = 28 尼龙音区**（`Vel01 0..82` 温暖指肉泛音衰减伴奏层 + `Vel02 83..127` 清晰指甲领奏层），总音区由 `109 → 123`，体积严格控制在 `2,890,000` 字节以内且全部满足音高误差 `<= 2.0` 音分与 CC0 溯源审计。

### R5-3 · Layer 4（通用编曲规则与动态弧线重整，严格不触碰留出集特判）

- **修改文件**：[ai_groove_arranger.py](file:///Users/zhengpingli/work/guitatuna/studio-backend/ai_groove_arranger.py)、[build_seed_catalog.py](file:///Users/zhengpingli/work/guitatuna/data/scripts/build_seed_catalog.py)、[l3_flagship_scores.py](file:///Users/zhengpingli/work/guitatuna/data/scripts/l3_flagship_scores.py)
- **方案**：
  1. **通用鼓组轮廓路由**：在 `build_seed_catalog.py` 里按“是否古典尼龙 (`prefer_nylon && "古典" in category`)”和“抒情民谣 (`not prefer_nylon && "经典金曲" in category`)”自动匹配 `classical_solo` / `gentle_folk` / `acoustic_kit`（消除古典指弹曲 0:08 处突兀的流行摇滚 Crash 镲片，零留出集曲名硬编码）。
  2. **段落与 4 小节呼吸弧线**：放宽 Intro/Verse/Chorus 动态反差（`0.62 / 0.78 / 1.00` + 4 小节呼吸微起落），让全库 `LRA` 脱离 `< 4.0 LU` 挤压感。
  3. 重算 `loudness_trims.json`（[compute_loudness_trim.py](file:///Users/zhengpingli/work/guitatuna/data/scripts/compute_loudness_trim.py)）并重新生成 Kotlin Golden 与 `3.4.0-beta4` 测试 APK。

### R5-4 · 终验、真盲听包 #3（R4 vs R5 + R0）与交付

1. `ctest`（`>= 150x RT`、`allocs=0`、`<= -1.0 dBTP`）、`test_rubric_v2_canaries.py`（7/7）、`gradlew assembleDebug testDebugUnitTest --offline`（31/31）。
2. `python3 tools/music_expert_audit.py --round round-05 --set all --strict-exit`：18/18 硬门槛 PASS，开发集与留出集全面提升，`Dim 5`、`corrHi`、`LRA` 明显改善且无留出集倒退。
3. 生成盲听包 #3（`R4 vs R5 + R0`，10 首 / 25 段，`artifacts/music-qa/listening-kit-03/`），在不查看 `answer_key.json` 的前提下由 AI 多模态盲听验收（目标对 R4 胜率 `>= 80%`），通过后写报告、打包并打 tag `round-05`。

---

## 第二部分：Round 5 完工后的下一阶段计划——方向 B（产品增长与 AI 核心壁垒）

Round 5 完成并封版 `tag: round-05` 后，工程主线立刻从“底层音质打磨”全面切换至产品增长与核心护城河建设，按以下三个里程碑顺序/并行推进：

### B1 · 合法曲库规模化流水线（18 首 → 100–200+ 首）
- **核心问题**：`LearnerEngine.recommendTop3`（“现在就能弹 / 再学 1 个和弦就能弹”）依赖充足曲库供给；当前仅 18 首内置曲无法撑起日活与多样化曲风推荐。
- **实施规划**：
  1. 梳理可扩展的 **公有领域 / CC0 / 原创和声框架** 曲库清单（民谣弹唱、古典指弹、流行常用进行、尤克里里专项、不同调式与难度分级 L1–L3）。
  2. 打造一键批量入库脚本：编配 → 四轨生成 → 自动跑 Kotlin GPL1 导出 + `compute_loudness_trim.py` 响度统一 → 自动过 Rubric v2 硬门槛（`allocs=0`、`tp <= -1.0 dBTP`、`bleed <= 0.12`、`LUFS in [-17, -15]`）。
  3. 补齐增量 OTA 曲包下发/校验（衔接 `studio-backend` 与客户端缓存），避免 App 体积随曲库膨胀。

### B2 · Wave 4 外放参考谱减与端侧识别升级（“边放伴奏边弹”真实可用）
- **核心问题**：用户用手机机身外放伴奏并同时拿真吉他跟弹（等待模式 `OnlineScoreFollower` 或即时单点纠错）时，麦克风会录进扬声器发出的伴奏声导致误触发/漏判。
- **实施规划**：
  1. 利用 Oboe 播放回调已渲染信号或已知时间对齐的伴奏基准波形，在输入特征帧层面实现轻量 **外放参考声学回声/谱减与置信度门控**，在静音/伴奏自响段压制误检。
  2. 构建真实吉他干声+伴奏混叠合成评估集，验证 `TunerRegressionSuiteTest` 与跟谱模块在高伴奏声压下的精确率与延迟。
  3. 推进端侧轻量 CNN 多音识别模型量化部署与 A/B 基准对比，替代易受泛音干扰的纯启发式和弦校验。

### B3 · Android `WorkManager` 复习召回与内测发布基建
- **核心问题**：当前间隔复习（1/3/7/14 天）仅在 App 内展示，缺乏系统级次日召回能力与真机可观测内测闭环。
- **实施规划**：
  1. 接入 Android `WorkManager` 精确非打扰时段定时复习调度，结合学习者记忆衰减曲线触发本地通知并深链直达 `ResumePointer` 断点练习。
  2. 完善内测埋点（关键漏斗事件 + Oboe `nativeGetStreamStats` 崩溃/XRun 上报面板）及多机真机矩阵（旗舰机 + `<= 4 GB` 低端机 + 蓝牙 A2DP）回归签收清单。
  3. 对齐微信端订阅消息模版与账号体系同步接口，完成全量内测灰度的工程准备。
