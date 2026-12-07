# DaishuTuner Round 4 执行计划：评分可信度优先（Rubric v2）

> **一句话目标**：先把评分工具改成量真实产物、测不准时会报错，再改声音；Round 4 的结论要能同时经得起留出集和人耳盲听的检验。
>
> **分数口径变化**：Round 4 起用 **Rubric v2**，和 R0–R3 的 v1 分数**不能直接比**。当前代码（R3 声音）先在 v2 下重新打分，记为 `round-03r` 基线，Round 4 的所有提升都和 `round-03r` 比。

---

## 0. 原则（三方都必须遵守）

1. **只测真实产品产物**：播放计划一律来自 Kotlin `PlaybackPlanCompiler`（App 里实际在用的编译器），音频一律来自 C++ `guitar_song_renderer`。审计脚本里的 Python 镜像编译器不再参与打分。
2. **指标从音频里测，不从配置推**：串音、延音、回声、真峰值、响度都从渲染出的 WAV 里测量。
3. **每个指标都要有埋雷测试（canary）**：用人工造出缺陷的信号去测，指标必须能报出来，否则这个指标不许上线。
4. **评分阈值冻结**：Phase A 结束时打 tag `music-qa-rubric-v2`。之后 Antigravity 和 Cursor 一律不许改审计工具；mcode 只能修 bug，并且每次要写进 `RUBRIC-V2.md` 的 changelog。
5. **留出集防过拟合**：18 首歌分成开发集 12 首和留出集 6 首。工单和调参**不许引用留出集的歌**。
6. **人耳一票否决**：盲听不通过，分数再高这一轮也不算通过。
7. **不变的约束**：`indie-matrix-9/` 不许碰；GPL/AGPL/CC BY-NC 素材硬拦截；音频回调里零堆分配；不 push。

### 曲目划分

| 集合 | 曲目 ID |
| :--- | :--- |
| **开发集（12）** | `pd_songbie`, `pd_kangdingqingge`, `pd_house_rising_sun`, `pd_canon_full`, `pd_romance_amor`, `pd_greensleeves`, `pd_bella_ciao`, `pd_korobeiniki_tetris`, `pd_ode_to_joy`, `pd_bourree_em`, `pd_amazing_grace`, `uku_twinkle` |
| **留出集（6）** | `pd_molihua`, `pd_honghegu`, `pd_scarborough_fair`, `pd_fur_elise`, `pd_tarrega_adelita`, `pd_auld_lang_syne_dropd` |

---

## 1. Round 4 所有权调整

| 系统 | 独占路径（Round 4） | 相比 R3 的变化 |
| :--- | :--- | :--- |
| **Antigravity** | `android-app/app/src/main/cpp/engine/**`、`android-app/app/src/main/cpp/engine/platform/android/GuitarEngineJni.cpp`（JNI 原生侧）、`data/scripts/build_cc0_gbank_v1.py`、`android-app/app/src/main/assets/samples/**`、`.github/workflows/audio-engine-ci.yml` | 新增 JNI 原生侧 `GuitarEngineJni.cpp` 的明确归属 |
| **Cursor** | `android-app/app/src/main/java/**`、`android-app/app/src/test/**`、`android-app/app/build.gradle.kts`、`studio-backend/ai_groove_arranger.py`、`studio-backend/app.py`、**`data/scripts/l3_flagship_scores.py`**、**`data/scripts/build_seed_catalog.py`**、新增 `data/scripts/compute_loudness_trim.py` | **L3 谱面内容从 mcode 移交给 Cursor**（职责分离：打分的人不改被打分的内容） |
| **mcode** | `tools/music_expert_audit.py`（**Round 4 起由 mcode 负责**）、新增 `tools/music_qa/**`、`docs/music-qa/**`、`.gitignore` 里新增的 `artifacts/` 一行 | 拿到审计工具的修改权；不再改谱面 |

跨层 API 变更顺序：**Antigravity 先落地原生实现和 JNI → Cursor 再接 Kotlin 侧**。`external fun` 在原生实现落地之前不许调用。

---

## 2. 阶段与依赖

```mermaid
flowchart TD
  P0["Phase 0 · 分层提交 R1-R3 并打 tag round-03"] --> A1["A1 Cursor · Kotlin 编译器导出 GPL1 golden"]
  P0 --> A2["A2 Antigravity · 渲染器冲激测试 / 主音量补偿参数"]
  P0 --> A3["A3 mcode · Rubric v2 + 埋雷测试"]
  A1 --> B["Phase B · mcode 跑 round-03r 基线（18 首）+ 盲听 #1"]
  A2 --> B
  A3 --> B
  B --> C1["C1 Cursor · let-ring 按弦止音编译"]
  B --> C2["C2 Antigravity · 真峰值限幅 / 主音量补偿 API / 外放链路 / 腔体染色"]
  B --> C3["C3 Cursor · 独奏曲最高声部重音"]
  C2 --> C4["C4 Cursor · 按曲响度补偿流水线"]
  C1 --> D["Phase D · round-04 审计 + 盲听 #2 + 真机验证"]
  C3 --> D
  C4 --> D
  D --> E["Phase E · 分层提交 + tag round-04 + 归档"]
```

---

## 3. Phase 0：冻结起点（负责人：Antigravity 作为协调方，需用户批准）

- 把 R1–R3 未提交的改动按层分成 4 个 commit，**不 push**：
  1. `engine(L1): zero-latency body ER, bus isolation, 2-stage master`：`cpp/engine/**`
  2. `gbank(L3): V1.2 109 zones sustain extension`：`build_cc0_gbank_v1.py`、`assets/samples/**`
  3. `app(L2/L4): compiler durMs/legato/pan, arranger phrasing, 3.4.0-beta2`：`java/**`、`build.gradle.kts`、`studio-backend/**`、`data/scripts/l3_flagship_scores.py`、`data/scripts/build_seed_catalog.py`、`assets/catalog.json`
  4. `qa: music expert audit v1, renderer CLI, round 0-3 reports`：`tools/**`、`docs/music-qa/**`、`host_tests/SongRendererCli.cpp`
- 打 tag `round-03`。提交前先跑 `git status`，确认 `indie-matrix-9/` 里没有任何文件被暂存。
- 把本文件第 1 节的所有权调整同步到 [THREE-SYSTEM-WORKFLOW.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/THREE-SYSTEM-WORKFLOW.md) 的第 1 节表格，以及三份 prompts。
- **验收**：`git status` 只剩下 Round 4 的新文件；`git tag` 里有 `round-03`。

---

## 4. Phase A：修好评分工具（三方并行）

### A1 · Cursor：Kotlin 编译器导出 GPL1 golden

| 项 | 内容 |
| :--- | :--- |
| 文件 | [CatalogRepository.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/java/com/guitatuna/app/data/CatalogRepository.kt)：`parseCatalogJson` 由 `private` 改成 `internal`，并加 `@VisibleForTesting`<br>[build.gradle.kts](file:///Users/zhengpingli/work/guitatuna/android-app/app/build.gradle.kts)：`testImplementation("org.json:json:20240303")`（JVM 单测里 `org.json` 是空壳，需要真实实现）<br>新增 `android-app/app/src/test/java/com/guitatuna/app/Gpl1GoldenExportTest.kt` |
| 行为 | 读取 `src/main/assets/catalog.json`（单测的工作目录是 `android-app/app`），用 `PlaybackPlanCompiler.compile()` 编译全部 18 首，写出 `build/gpl1-golden/<id>.gpl1`，以及 `build/gpl1-golden/manifest.json`（字段：`id`、`sha256`、`eventCount`、`quality_tier`、`bpm`、`beats_per_bar`）。断言 18 首都编译成功且 `eventCount > 0` |
| 命令 | `./android-app/gradlew -p android-app testDebugUnitTest --tests '*Gpl1GoldenExportTest*' --offline` |
| 验收 | 生成 18 个 `.gpl1` 文件和 manifest；原有 28 个单测仍然全绿 |
| 注意 | 本地 Gradle 缓存里没有 `org.json`，需要先**联网跑一次** Gradle（要用户批准）把依赖缓存下来，之后再用 `--offline`。如果联网失败，交回协调方，不要自己手写 JSON 解析器绕过去 |

### A2 · Antigravity：渲染器新增测试参数

| 项 | 内容 |
| :--- | :--- |
| 文件 | [SongRendererCli.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/host_tests/SongRendererCli.cpp)、[MixingBus.h](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/include/MixingBus.h) / [MixingBus.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/MixingBus.cpp)、[AudioEngineCore.h](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/include/AudioEngineCore.h) / [AudioEngineCore.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp) |
| 新参数 | `--impulse-test 1`：向吉他总线的干声和混响送出各注入一个幅度 0.01 的单位冲激，输出 1.0 s 立体声冲激响应 WAV（写到 `--out-wav`）<br>`--bypass-dynamics 1`：仅测试用，绕过母带两级压缩和限幅，对应新增 `MixingBus::setDynamicsBypassForTest(bool)`<br>`--master-trim-db X`：调用 C2b 的 `setMasterTrimDb`（C2b 落地前，这个参数可以先接受但不起作用，同时打印警告） |
| 验收 | `ctest` 全绿；`--impulse-test 1 --bypass-dynamics 1` 输出的 WAV 首样本出现在第 0–2 个样本以内（证明零延迟）；不加新参数时，渲染结果和 R3 **逐字节一致**（新增代码不能改变默认路径） |

### A3 · mcode：Rubric v2 与埋雷测试

**文件**：[music_expert_audit.py](file:///Users/zhengpingli/work/guitatuna/tools/music_expert_audit.py)、新增 `tools/music_qa/metrics_v2.py`、`tools/music_qa/tests/test_rubric_v2_canaries.py`、`docs/music-qa/RUBRIC-V2.md`、`.gitignore` 加一行 `artifacts/`。

**审计流程改造**

- 新增 `--gpl1-dir`，默认 `android-app/app/build/gpl1-golden`；按 `EngineTypes.h` 的布局解码 GPL1（32 字节头 `<IHHHHIIIII`，每条事件 16 字节 `<iiBBBBBBbB`），用解码出的事件做所有基于计划的统计。缺少 golden 文件时直接报错退出，并提示先跑 A1。
- Python 版 `compile_song_to_gpl1` 只在 `--legacy-python-compiler` 模式下保留，用来复现 R0–R3。另提供 `--parity-check`，逐首对比 Python 和 Kotlin 编译结果的字节，只报告、不计分。
- 新增 `--set dev|holdout|all`（默认 `all`），开发集和留出集名单写死，与第 0 节一致。
- 试听音频输出目录从 `/tmp/guitatuna_qa` 改到仓库内的 `artifacts/music-qa/<round>/`（已加入 gitignore）。
- 输出 `docs/music-qa/<round>-metrics.json`，带 `"rubric_version": "v2"`，并分别给出开发集、留出集、全集的均分。
- 读取 catalog 里每首歌的 `loudness_trim_db`（没有就当 0），渲染时传给 `--master-trim-db`。

**硬门槛（不计分，任何一条不过，这一轮直接判失败）**：`realtime_allocs == 0`、`nan_count == 0`、`clipped_samples == 0`、**真峰值 ≤ −1.0 dBTP**（耳机版和外放版都算；用 `scipy.signal.resample_poly` 做 4 倍过采样后取峰值）。

**v2 计分维度（共 100 分；没有鼓的歌，第 4 维记为 N/A，把它的 10 分按其余维度的权重比例重新分配）**

| 维度 | 分值 | 测量方法（全部基于真实产物） | 满分阈值 |
| :--- | :---: | :--- | :--- |
| 1. 音色与延音 | 16 | **单音探针**：mcode 自己生成探针 GPL1（钢弦/尼龙/贝斯，在 E2、A2、D3、G3、B3、E4、A4、E5、G5 上各弹一个 6 s 的单音，velocity 取 60/90/115），送渲染器。测 T30（从峰值衰减 30 dB 所需时间），以及起音 50 ms 之后 10 ms 帧 RMS 的最大跳变（用来抓循环点和接缝台阶）；采样区命中率最多给 3 分 | 钢弦 T30：E2–G3 ≥ 2.5 s，B3–A4 ≥ 1.8 s，E5 以上 ≥ 1.0 s；帧间跳变 ≤ 1.5 dB |
| 2. 力度动态 | 12 | 计划侧：Lead 和 Guitar 的 velocity 标准差（取自 Kotlin GPL1）；音频侧：耳机混音的短时响度范围（3 s 窗口，取 10%–95% 分位差） | velocity 标准差 ≥ 8（MIDI 单位）；响度范围在 4–12 LU |
| 3. 低频 | 10 | Bass 分轨 180 Hz 以下 side/mid；Bass 与 Guitar 的电平差；混音 200–400 Hz 能量占比（浑浊度） | side/mid ≤ −30 dB 即给满（再低不加分）；电平差在 −7.5 到 +1.5 dB |
| 4. 鼓组 | 10 | 沿用 v1 的 kick 干净度、律动和声像三项，按 10 分重新缩放 | — |
| 5. 层次与声场 | 14 | Lead 与 Guitar 的电平差（分轨）；260 Hz 以上频段的左右相关系数；**独奏曲**（没有鼓，或 `prefer_nylon`）额外看最高声部的 velocity 差：同一拍内最高音和其他音的平均 velocity 差 | 电平差 +1.5 到 +5 dB；相关系数 0.5–0.9；独奏曲最高声部差 ≥ +10 |
| 6. 和声洁净度 | 14 | **从音频测串音**：Guitar+Bass 分轨混合，用 4096 点 STFT 折叠成 12 维音级能量（chroma）。在每次换和弦后 120–400 ms 的窗口里算 `dissonant_residual_ratio`，即"旧和弦有、新和弦没有"的音级能量占总能量的比例（和弦音级取自 `catalog.json` 里 `chords[].chroma`）。**同音保持（共同音延续）**：新旧和弦共有的音级，换和弦后窗口的能量相对换和弦前 200 ms 窗口的跌幅。另外 `tab_lead_parity_ok` 仍要求为 true | 串音比例中位数 ≤ 0.10，p90 ≤ 0.20；在 ≥ 80% 的换和弦处，共同音跌幅 ≤ 12 dB（专门惩罚硬截断） |
| 7. 母带与外放 | 14 | 自实现 BS.1770 积分响度（需通过下面的校准用例）；真峰值；外放版 40–150 Hz 与 800–1200 Hz 的能量差，和耳机版同一差值相比的差距；外放版 1.5–5 kHz 存在感 | 耳机版 −16.0 ± 1.0 LUFS；外放版与耳机版响度差在 ±1.0 LU 内；外放版低频比耳机版至少再低 10 dB |
| 8. 腔体与混响染色 | 10 | 用 A2 的 `--impulse-test 1 --bypass-dynamics 1` 得到冲激响应，测 200 Hz–8 kHz 范围 1/3 倍频程平滑后的频响偏差标准差，以及 10 ms 之后高于扩散包络的离散回声峰 | 频响偏差 ≤ 3 dB；离散回声峰 ≤ −20 dB（相对直达声） |

**全曲库级指标（单独报告，不进单曲分）**：18 首耳机版响度的最大值减最小值。

**埋雷测试 `test_rubric_v2_canaries.py`（全部用 numpy 合成信号，不依赖渲染器）**

1. 串音：在新和弦窗口里人为保留旧和弦的非共同音（C → Am 时保留 G）→ 串音比例 > 0.3，且第 6 维扣分。
2. 硬截断：换和弦时把共同音 E 截断 → 共同音跌幅 > 20 dB，且第 6 维扣分。
3. 真峰值：采样率 1/4 频率的正弦、相位 45°，样本峰值为 −0.5 dBFS，但真峰值 > 0 dBTP → 硬门槛判失败。
4. 响度校准：按 EBU Tech 3341 的用例，双声道 1 kHz、−23 dBFS 正弦 → −23.0 ± 0.1 LUFS。
5. 离散回声：冲激响应在 512 个样本处放一个 −10 dB 的回声 → 第 8 维扣分。
6. 延音台阶：衰减包络中途突然掉 4 dB → 第 1 维扣分。
7. 正常对照：干净信号在每一项上都必须拿满或接近满分（防止阈值太严）。

**验收**：`python3 -m pytest -v tools/music_qa/tests/test_rubric_v2_canaries.py` 全部通过；`RUBRIC-V2.md` 写清每个指标的公式、阈值和对应的埋雷用例；打 tag `music-qa-rubric-v2`。

> 环境注意：沙箱里直接调用 `/Users/zhengpingli/miniconda3/bin/python3` 可能会报 `operation not permitted`，需要时按沙箱规则申请权限。

---

## 5. Phase B：v2 基线 `round-03r`（负责人：mcode）

1. 在 tag `round-03` 对应的声音代码上（只合入 A1、A2、A3，不含任何声音改动）运行：`python3 tools/music_expert_audit.py --round round-03r --set all`。
2. 写 `docs/music-qa/round-03r-baseline.md`：给出开发集、留出集、全集的分数，8 个维度的分项，以及硬门槛结果。**R3 预计会挂在真峰值门槛上，以及第 6 维的同音保持上，这是正常现象**，要如实记录。
3. **盲听 #1（验证评分方向）**：用 `tools/music_qa/make_listening_kit.py` 生成盲听包。每首取 20 s 片段，所有片段统一归一化到 −16 LUFS，随机命名，不暴露版本；对比 R0 和 R3，每首各取一段，开发集和留出集都覆盖。请 2–3 位吉他手按 0–100 打分，结果填 CSV。`tools/music_qa/analyze_listening.py` 计算人耳分数和 v2 分数的 Spearman 相关系数。
4. 只给 Antigravity 和 Cursor 开工单，而且**只许引用开发集的歌**。

**验收**：`round-03r-metrics.json` 和基线报告已生成；盲听 #1 的 Spearman ≥ 0.5。如果低于 0.5，先修评分工具，不要进入 Phase C。

---

## 6. Phase C：声音改进

### C1 · Cursor：let-ring 按弦止音（替换"换和弦 1.06 倍截断"）

| 项 | 内容 |
| :--- | :--- |
| 文件 | [PlaybackPlanCompiler.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/java/com/guitatuna/app/core/PlaybackPlanCompiler.kt)（替换现有的 `clampDurationTicks`，见第 114–119 行附近）；新增 `android-app/app/src/test/java/com/guitatuna/app/LetRingCompilerTest.kt` |
| 规则 | **Guitar 声部**：音符的目标结束时间按下面的规则计算。<br>① 先取原始时值（`durMs`）。<br>② 同一根弦上的下一个音交给引擎处理：`AudioEngineCore::allocateStringVoice` 已经会对同一弦通道的旧音做 choke，编译器这里不再额外截断。<br>③ 遇到之后的第一个换和弦点 C：如果这个音的音级属于新和弦（优先用 catalog 的 `chords[].chroma`；没有时退化为 C 之后第一拍内吉他实际弹到的音级），就继续响（let-ring），最多跨 2 个换和弦点；否则结束于 **C + 25 ms**（和引擎约 29 ms 的释音衔接，不留空洞）。<br>**Bass 声部**：结束时间取 `min(原始时值, C)`，不再留 40 ms 间隔。<br>**Lead 和切音（articulation == 2）**：不变。<br>**编码**：引擎在 [AudioEngineCore.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp) 第 551 行会把时值乘以 1.06，所以写入 `durationTicks = 目标 ticks × 100 / 106`。新增常量 `ENGINE_DURATION_STRETCH = 1.06` 并写注释，**不要**去改引擎 |
| 单测 | 构造 C → Am 的分解和弦样例：E 和 C 是共同音，要跨过换和弦点继续响；G 必须在 C + 25 ms（±1 tick）结束；Bass 结束于 C；同一根弦上的后续音不改变前一个音的 `durationTicks` |
| 验收 | 单测全绿；在 round-04 审计里，开发集的分解和弦曲（songbie、canon、romance、greensleeves、amazing_grace）第 6 维两项都达到满分阈值 |

### C2 · Antigravity：母带、外放与腔体

| 子项 | 文件与改动 | 验收 |
| :--- | :--- | :--- |
| **C2a 真峰值限幅** | [MixingBus.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/MixingBus.cpp)：用前瞻限幅器替换 `smoothMasterLimit`（tanh 软削波）。前瞻 48 个样本（1 ms）；峰值检测用 4 相 × 12 抽头的固定多相 FIR 做 4 倍过采样；上限 −1.0 dBTP；释放 50 ms；所有缓冲区固定大小，零分配 | `EngineOfflineBenchTest` 新增用例：用白噪声突发加真峰值埋雷信号渲染，离线 4 倍过采样测得 ≤ −1.0 dBTP；`allocs == 0`；30 s 四轨渲染 ≥ 100x RT |
| **C2b 主音量补偿 API** | `AudioEngineCore::setMasterTrimDb(float)`：原子量，20 ms 平滑，作用在母带压缩**之前**，钳制在 [−6, +6] dB；JNI `nativeSetMasterTrimDb` 写在 `GuitarEngineJni.cpp`；渲染器 `--master-trim-db` 正式生效 | 单测：+6 dB 补偿下限幅器仍守住 −1.0 dBTP；设为 0 dB 时输出和不调用时逐样本一致 |
| **C2c 外放链路** | `MixingBus` 外放模式：把 75 Hz 一阶高通（`spkHpCoeff_`）换成 180 Hz、Q = 0.707 的二阶高通（用现有的 `BiquadFilter::setHighPass`）；谐波补偿频段从 165–460 Hz 调到 200–700 Hz，让手机喇叭上的低音感保留下来 | v2 第 7 维的外放子项满分（外放版低频比耳机版至少再低 10 dB，外放版与耳机版响度差在 ±1 LU 内） |
| **C2d 腔体染色** | 先看 `round-03r` 第 8 维的结果。只有频响偏差 > 3 dB 或存在离散回声峰时才动手：在 6 个早反射抽头（`kTapR`）后面加 2 级全通扩散，或者调整抽头增益 | 第 8 维 ≥ 8/10 |

**不在本轮范围**：尼龙吉他双力度层（推到 Round 5）。

### C3 · Cursor：独奏曲最高声部重音

| 项 | 内容 |
| :--- | :--- |
| 文件 | [l3_flagship_scores.py](file:///Users/zhengpingli/work/guitatuna/data/scripts/l3_flagship_scores.py)，改完后用 [build_seed_catalog.py](file:///Users/zhengpingli/work/guitatuna/data/scripts/build_seed_catalog.py) 重新生成 `assets/catalog.json` |
| 范围 | **只改开发集**里的独奏曲：`pd_romance_amor`、`pd_bourree_em`。旋律音（Romance 是每组三连音里 1 弦上的第一个音）velocity 提高 0.08–0.12（0–1 刻度），其余分解音降低 0.03。**不许碰留出集**（例如 `pd_tarrega_adelita`、`pd_fur_elise`） |
| 验收 | 第 5 维独奏子项"最高声部 velocity 差 ≥ +10"达标；`tab_lead_parity_ok` 仍为 true；studio-backend 的 pytest 全绿 |

### C4 · Cursor：按曲响度补偿流水线（依赖 C2a、C2b、C2c 全部定稿）

| 项 | 内容 |
| :--- | :--- |
| 文件 | 新增 [compute_loudness_trim.py](file:///Users/zhengpingli/work/guitatuna/data/scripts/compute_loudness_trim.py)：读取 golden GPL1，调用渲染器，复用 `tools/music_qa/metrics_v2.py` 的 LUFS 函数，迭代 2 次把耳机版逼近 −16.0 LUFS，补偿值钳制在 [−6, +6] dB，写回谱面源数据，再由 `build_seed_catalog.py` 生成 `catalog.json` 里每首歌的 `loudness_trim_db`<br>Kotlin 侧：`SongItem` 新增 `loudnessTrimDb`（由 `CatalogRepository` 解析，缺省为 0）；`GuitarAudioEngine` 接口新增 `setMasterTrimDb(db: Float)`，`NativeGuitarEngineBridge` 增加对应的 `external fun`，`AndroidGuitarAudioEngine` 这个回退实现里直接乘增益；开始播放一首歌时调用 |
| 验收 | 18 首耳机版都在 −16.0 ± 1.0 LUFS；全曲库最大最小差 ≤ 2.0 LU；新增 Kotlin 单测验证解析缺省值和调用时机 |

---

## 7. Phase D：终验（mcode 负责审计和盲听，Cursor 负责真机）

1. 先重跑 A1 导出 golden，再运行 `python3 tools/music_expert_audit.py --round round-04 --set all`。
2. **盲听 #2**：对比 R3r 和 R4，R0 作为隐藏的低质锚点，所有片段统一归一化到 −16 LUFS 并随机命名，开发集和留出集各至少 3 首。
3. **真机验证（Cursor，必要时由 Antigravity 补 JNI）**：Antigravity 提供 `nativeGetStreamStats()`，返回 Oboe `getXRunCount()`、`framesPerBurst`、回调耗时的平均值和最大值（µs）；Cursor 在 `ToolkitScreen` 诊断面板里展示。至少 2 台设备（1 台旗舰、1 台 ≤ 4 GB 内存的 A53/A55 级低端机），每台播放 3 首完整曲目，耳机和外放各一遍，再加一次蓝牙耳机抽查。结果写进 `docs/music-qa/round-04-device-report.md`。**没有设备就标"未验证"，不许估计数字**。
4. mcode 写 `docs/music-qa/round-04-audit.md`。

---

## 8. Round 4 整体验收线（全部满足才算通过）

| # | 项 | 阈值 |
| :---: | :--- | :--- |
| 1 | 硬门槛 | 18 首 × 耳机/外放：`allocs = 0`、`nan = 0`、`clip = 0`、真峰值 ≤ −1.0 dBTP |
| 2 | 测试 | `ctest`、studio-backend `pytest`、埋雷测试 `pytest`、`gradlew testDebugUnitTest`（含新增单测）全绿 |
| 3 | 响度 | 18 首耳机版在 −16.0 ± 1.0 LUFS；全曲库差 ≤ 2.0 LU；外放版与耳机版差在 ±1.0 LU 内 |
| 4 | 和声 | 全集串音比例中位数 ≤ 0.10；分解和弦曲同音保持达标率 ≥ 80% |
| 5 | 分数提升 | 开发集 v2 均分比 `round-03r` 提高 ≥ +5；留出集提高 ≥ 开发集提升量的 50%，且留出集里没有任何一首比 `round-03r` 低 2 分以上 |
| 6 | 盲听 | R4 在 ≥ 70% 的成对比较中胜过 R3r；没有任何一首的中位分下降 > 5；人耳与 v2 的 Spearman ≥ 0.6（未达到时仍可发布，但要开 Rubric v3 工单） |
| 7 | 真机 | 旗舰机 0 次 xrun；低端机每首 ≤ 1 次；或者明确标为"未验证" |
| 8 | 性能 | 主机 30 s 四轨渲染 ≥ 100x RT |

---

## 9. Phase E：收尾

- 按层分 commit：`qa: rubric v2`、`engine(L1): true-peak limiter, master trim, speaker HPF`、`app(L2): let-ring compiler, loudness trim`、`content(L4): top-voice accents, loudness metadata`。打 tag `round-04`，**不 push**。
- `artifacts/music-qa/` 下的 `round-00-baseline`、`round-03r`、`round-04` 三套 WAV 打包成 zip，放进 `releases/`（已被 gitignore）。
- 更新 [ITERATION-SUMMARY.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/ITERATION-SUMMARY.md)：新增 v2 口径一节，并注明 v1 分数和 v2 分数不能直接比较。
- 再次确认 `indie-matrix-9/` 没有被改动。

---

## 10. 可直接复制给三方的启动指令

- **Antigravity**：「读 `docs/music-qa/ROUND-04-PLAN.md`。你负责 Phase 0、A2、C2a–C2d，以及 Phase D 里的 `nativeGetStreamStats`。只改第 1 节列出的你的独占路径；每完成一项都跑 `ctest`，并对照该项的验收列自检。」
- **Cursor**：「读 `docs/music-qa/ROUND-04-PLAN.md`。你负责 A1、C1、C3、C4，以及 Phase D 的真机验证。C4 必须等 Antigravity 的 C2a–C2c 合入之后再做；C3 不许碰留出集。每完成一项都跑 `gradlew testDebugUnitTest --offline` 和 studio-backend 的 `pytest`。」
- **mcode**：「读 `docs/music-qa/ROUND-04-PLAN.md`。你负责 A3、Phase B、Phase D 的审计与盲听。Phase A 结束后打 tag 冻结评分工具；工单只许引用开发集的歌；你不再改谱面内容。」

---

## 11. 出现以下情况时停下来交回协调方，不要自己硬改

- `org.json` 测试依赖下载不下来，导致 A1 无法在 JVM 单测里解析 catalog。
- 埋雷测试里的正常对照拿不到满分（说明阈值或公式有问题），或者盲听 #1 的 Spearman < 0.5。
- 真峰值限幅器让 30 s 四轨渲染低于 100x RT，或者引入了实时堆分配。
- let-ring 之后串音比例反而变差（中位数 > 0.10）：说明和弦音级的数据源不可靠，需要重新设计。
- C4 算出某首歌需要的补偿值超出 ±6 dB：说明那首歌的编曲或混音本身有问题，不能靠补偿掩盖。
