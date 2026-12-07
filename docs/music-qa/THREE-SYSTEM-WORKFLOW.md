# DaishuTuner 音乐引擎四层协同演进与三系统闭环协议（Antigravity × Cursor × mcode）

> **目标**：让 **Antigravity**、**Cursor** 与 **mcode（MiniMax Code）** 在同一仓库 `/Users/zhengpingli/work/guitatuna` 内无冲突并行推进四层音乐引擎升级，并固定由 **mcode 担任独立“音乐专家 + 真实产品试听 QA（Music Expert Producer）”**，围绕可量化声学指标与 100 分制音乐听感量表执行多轮 `Audit -> Fix -> Re-render` 闭环。

---

## 1. 四层解耦架构与三系统文件所有权锁矩阵（Zero Merge Conflicts）

| 引擎层级 | 负责系统 | 独占修改路径（Ownership Lock） | 核心职责 |
| :--- | :--- | :--- | :--- |
| **Layer 1 · C++17 DSP & Oboe 内核** | **Antigravity** | `android-app/app/src/main/cpp/engine/**`<br>`android-app/app/src/main/cpp/engine/platform/android/GuitarEngineJni.cpp`<br>`.github/workflows/audio-engine-ci.yml` | 实时零分配混合声波引擎、`MixingBus` 多轨母带/厢体 IR/人声导引、Open Hi-Hat Choke、Sample-to-Waveguide 衔接、Oboe 回调稳定性与 JNI 原生桥接 |
| **Layer 3 · `.gbank` 商用音色库** | **Antigravity** | `data/scripts/build_cc0_gbank_v1.py`<br>`android-app/app/src/main/assets/samples/**`<br>`studio-backend/sample_pack_builder.py` | CC0-1.0 音区扩展、多力度分层、NSDF `\|cents\| <= 2.0` 音准校准、IMA-ADPCM 4:1 打包、许可证/溯源门控 |
| **Layer 2 · Android 客户端、编译器与诊断** | **Cursor** | `android-app/app/src/main/java/com/guitatuna/app/**`<br>`android-app/app/src/test/**`<br>`android-app/app/build.gradle.kts` | `PlaybackPlanCompiler` (`GPL1`)、真机 Oboe 生命周期与防打断、OTA `.gbank` 热更新与 `CatalogRepository`、`ToolkitScreen` 诊断面板、外放跟弹体验 |
| **Layer 4 上游 · Studio 工作台、律动与 L3 谱面** | **Cursor** | `studio-backend/app.py`<br>`studio-backend/ai_groove_arranger.py`<br>`data/scripts/l3_flagship_scores.py`<br>`data/scripts/build_seed_catalog.py`<br>`data/scripts/compute_loudness_trim.py`<br>`miniprogram/**` | FastAPI `/api/audio/sample-pack/*` & `/api/catalog`、AI 人性化扫弦/三连音琶音/切音编排、L3 谱面编排与按曲响度补偿流水线（Round 4 起由 Cursor 接管 L3 谱面以实现与打分方职责分离） |
| **Music Expert QA · 音乐专家与 Rubric v2** | **mcode (MiniMax Code)** | `docs/music-qa/**`<br>`tools/music_expert_audit.py`<br>`tools/music_qa/**`<br>`.gitignore`（仅 `artifacts/`） | **真正作为音乐制作人/吉他手使用产品**：维护 Rubric v2 审计与埋雷测试、调用 Kotlin Golden + `guitar_song_renderer` 渲染真曲 WAV 至 `artifacts/music-qa/`、组织盲听并签发 Round-N 跨层优化工单（不再改动谱面内容） |

> [!CAUTION]
> **严格隔离区**：三个系统均 **严禁** 修改、暂存（`git add`）、清理或还原 `indie-matrix-9/` 目录下的任何文件；`GPL` / `AGPL` / `CC BY-NC*` 代码与采样一律硬拦截。

---

## 2. 音乐专家 8 维度 100 分制听感与声学评审量表（Music Quality Rubric）

每次迭代均基于**真实渲染产出的 WAV 音频**（6 首基准曲：5 首 L3 旗舰曲 `pd_songbie`、`pd_canon_full`、`pd_romance_amor`、`pd_greensleeves`、`pd_house_rising_sun` + 1 首 L2 流行切音对照曲；每首含耳机模式 `_hp.wav`、外放模式 `_spk.wav` 与 4 轨分轨 `Lead/Guitar/Bass/Drums`）按下列 8 个维度打分（满分 100）：

| 维度 | 权重 | 音乐专家试听重点 | 关键声学参考指标 |
| :--- | :---: | :--- | :--- |
| **1. 吉他音色真实度与起音-延音连续性** | **18** | 真实钢弦/尼龙音色质感；高音区（E5/G5）是否出现合成器落差；是否存在 FFT 512 采样回声梳状滤波；延音尾段切换是否无台阶感 | `sample_zone_hit_pct >= 99%`、`sustain_coverage_pct >= 85%`、`slapback_512_corr < 0.05` |
| **2. 力度动态与反机关枪自然度** | **12** | 扫弦强弱拍对比、分解与轻扫（Vel01）是否细腻温暖、重扫（Vel03）是否明亮张力足；RR 交替是否自然不机械 | `steel_vel_dist`（Vel01/02/03 均活跃）、`lead_vel_std >= 0.06` |
| **3. 贝斯轮廓度与低频收紧** | **12** | 贝斯拨弦清晰度、与伴奏吉他低频是否打架（250Hz 浑浊）、是否误入立体声混响导致低频糊 | `bass_reverb_side_db <= -30 dB`、`bass_to_gtr_db` 合理区间 |
| **4. 原声鼓组真实度与律动弹性 (Pocket)** | **12** | Kick 是否干燥拳击感、Snare/Rim 定位是否自然、Closed Hi-Hat 是否干脆切停 Open Hi-Hat（Open Hat Choke）、Crash 进副歌高潮是否有呼吸空间 | `drums_low_side_db <= -28 dB`、Open Hat Choke 生效 |
| **5. 主旋律与伴奏层次 / 立体声场** | **14** | Lead 主旋律能否稳稳浮在伴奏吉他之上；Guitar/Lead/Drum 声像左右分布是否舒展、无偏听或单声道挤作一团 | `lead_to_gtr_db` 建议 `+1.5 .. +5.0 dB`、`stereo_corr in [0.25, 0.88]` |
| **6. L3 谱面还原度、声部进行与吉他可弹度** | **14** | 词曲拍位契合度、斜杠和弦低音阶梯下行、《爱的罗曼史》3/4 三连音韵律、跨和弦不串音（无不谐和延音碰撞）、Tab-to-Lead 100% 一致 | `tab_lead_parity_ok == true`、`cross_chord_bleed_count == 0` |
| **7. 母带响度余量、混响洁净度与外放适配** | **10** | 耳机版细腻空间感、手机外放（Speaker Opt）中低频心理声学饱满而不刺耳、零削波失真 | `approx_lufs in [-16.0, -11.5]`、`crest_db in [10.5, 17.5]`、`clipped_samples == 0` |
| **8. 实时安全与零卡顿工程稳健性** | **8** | 音频回调 0 堆分配、0 NaN/Inf、高倍速实时余量、变调/变速/声轨静音即时响应 | `realtime_allocs == 0`、`nan_count == 0`、`x_realtime >= 40x` |

---

## 3. 标准闭环迭代节拍（Round N -> N+1）

1. **Step A（生成待测产品波形与体检表 — 任一系统或 mcode 执行）**：
   ```bash
   cmake --build /tmp/guitar_engine_host_build -j
   /Users/zhengpingli/miniconda3/bin/python3 tools/music_expert_audit.py --round round-0N
   ```
   产物：
   - 试听音频 `/tmp/guitatuna_qa/round-0N/*.wav`（耳机/外放/分轨，仅存于 `/tmp` 不污染仓库）
   - 量化报告 `docs/music-qa/round-0N-metrics.json`
2. **Step B（mcode 音乐专家验收与开单）**：
   - mcode 试听 `/tmp/guitatuna_qa/round-0N/*_hp.wav`、`_spk.wav` 与分轨 WAV，结合 `round-0N-metrics.json` 写出 `docs/music-qa/round-0N-audit.md`。
   - 对每个问题标注 `[Layer 1 -> Antigravity]` / `[Layer 2 -> Cursor]` / `[Layer 3 -> Antigravity]` / `[Layer 4 -> Cursor or mcode-L3]` 与明确验收阈值。
3. **Step C（Antigravity + Cursor 并行改造，严守文件锁）**：
   - Antigravity 处理 Layer 1 (C++ DSP) + Layer 3 (`.gbank`)，跑 `ctest`。
   - Cursor 处理 Layer 2 (Kotlin `PlaybackPlanCompiler` / UI) + Layer 4 (`ai_groove_arranger.py` / Studio OTA)，跑 `pytest` + `./android-app/gradlew -p android-app testDebugUnitTest --offline`。
   - mcode 精修 `l3_flagship_scores.py`（如有谱面工单）并重跑 `build_seed_catalog.py`。
4. **Step D（回归审计与归档）**：
   - 再次运行 `tools/music_expert_audit.py --round round-0(N+1)`，确认新分数严格提升且零 `allocs` / 零 `clip` / `L3 parity = True`。

---

## 4. 配套角色启动提示词（可直接复制给三个系统）

- Antigravity 提示词：[antigravity-dsp-layer1-3.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/prompts/antigravity-dsp-layer1-3.md)
- Cursor 提示词：[cursor-app-layer2-4.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/prompts/cursor-app-layer2-4.md)
- mcode 音乐专家提示词：[mcode-music-expert-qa.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/prompts/mcode-music-expert-qa.md)
