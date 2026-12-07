# Round 04 终验审计报告（Rubric v2 口径）

> **口径声明**：本报告严格使用冻结的 **Rubric v2**（[RUBRIC-V2.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/RUBRIC-V2.md)，tag `music-qa-rubric-v2`）进行产品真曲测评，全部 18 首播放计划均由 Kotlin [PlaybackPlanCompiler.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/java/com/guitatuna/app/core/PlaybackPlanCompiler.kt) 通过 [Gpl1GoldenExportTest.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/test/java/com/guitatuna/app/Gpl1GoldenExportTest.kt) 导出并经 C++17 `guitar_song_renderer` 渲染。**Rubric v2 分数与 Round 0–3 的 Rubric v1 分数不可直接比较**；所有对比基线均为同一把标尺下的 [round-03r-baseline.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-03r-baseline.md)。

---

## 一、核心结论与硬门槛翻转（`83.63 → 94.22 / 100`）

- **全曲库均分（18 首）**：`83.63 →` **`94.22 / 100`**（**`+10.59`**）
  - **开发集（12 首）**：`83.51 →` **`94.81 / 100`**（**`+11.30`**，达标线 `>= +5.0`）
  - **留出集（6 首，零针对性调参）**：`83.89 →` **`93.05 / 100`**（**`+9.17`**，占开发集增幅的 **`81.2%`**，远高于 `>= 50%` 要求；留出集单曲最低提升 **`+7.68`**，无任何倒退）
- **硬门槛全绿翻转**：`round-03r` `0 / 18 FAIL`（全部卡在真峰值超 `-1.0 dBTP`）→ `round-04` **`18 / 18 PASS`**
  - `realtime_allocs == 0`、`nan_count == 0`、`clipped_samples == 0`（36 份 `hp` / `spk` 渲染全零）
  - **4× 过采样真峰值**：耳机版 **`-1.10 .. -1.08 dBTP`**，外放版 **`-1.29 .. -1.18 dBTP`**（全部 `<= -1.0 dBTP`）
- **ITU-R BS.1770-4 全曲库响度一致性**：
  - 耳机版范围：**`-16.01 .. -15.72 LUFS`**，全库极差 **`0.29 LU`**（`round-03r` 为 `3.72 LU`，门槛要求 `[-17, -15] LUFS` 且极差 `<= 2.0 LU`）
  - 外放 vs 耳机响度差 `|spk_lufs - hp_lufs|`：全 18 首在 **`0.01 .. 0.58 LU`**（最大 `0.58 LU`，全数 `<= 1.0 LU`）
  - 外放低频相对降幅（`40–150 Hz vs 800–1200 Hz`）：**`+21.29 .. +25.89 dB`**（`round-03r` 仅 `+0.4..+0.8 dB`，要求 `>= 10 dB`）

---

## 二、8 维度均分与底层声学探针对比（`round-03r → round-04`）

| 维度（满分） | `round-03r` 均分 | `round-04` 均分 | 变化 | 物理实测依据 |
| :--- | :---: | :---: | :---: | :--- |
| **1. 音色与延音 (16)** | 9.24 | **14.82** | **+5.58** | [WaveguideStringVoice.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/WaveguideStringVoice.cpp) 周期捕获零相移衔接 + 引擎时值上限延至 `6.0 s`：钢弦 `T30 1.354s → 3.348s`、`max_step 8.959 → 3.035 dB`；尼龙 `T30 1.233s → 2.973s`、`max_step 7.447 → 2.921 dB`；贝斯 `T30 2.363s → 4.058s`、`max_step 4.935 → 4.149 dB`（109 音区命中 100%）。 |
| **2. 力度动态 (12)** | 10.84 | **10.92** | +0.08 | 保持乐句力度离散度与 `4–12 LU` 自然 3 s LRA，无过度压缩挤压。 |
| **3. 低频控制 (10)** | 9.44 | **9.45** | +0.01 | 贝斯 `< 180 Hz` 侧链持续保持 `< -260 dB` 单声道锁定，低中频不浑浊。 |
| **4. 鼓组律动 (10)** | 9.73 | **9.73** | 0.00 | 17 首套鼓曲稳定（无鼓独奏 `pd_romance_amor` 按 N/A 重加权）。 |
| **5. 层次与声场 (14)** | 11.72 | **11.43** | -0.29 | 开发集独奏曲 C3 强化后：`pd_romance_amor` 最高声部力度差 `+31.17 → +40.39`、`pd_bourree_em` `+9.19 → +13.39`（跨过 `+10` 门槛）、`pd_greensleeves` `+5.20 → +6.50`；全集均分微降主要因 C4 响度压降后压缩器工作点轻微下移导致部分曲目 `lead_to_gtr` 轻微波动。 |
| **6. 和声洁净度 (14)** | 13.89 | **13.89** | 0.00 | `PlaybackPlanCompiler.kt` 换用和声感知 let-ring（共同音最多跨 2 个和弦，非共同音至 `C + 25 ms`）后，全 18 曲串音比例中位数 **`0.0797`**（`<= 0.10`），共同音保持率最小值 **`92.3%`**、均值 **`99.3%`**（5 首开发集分解和弦曲达 `95.8%–100.0%`，零违约串音）。 |
| **7. 母带与外放 (14)** | 8.85 | **14.00** | **+5.15** | **18/18 首全部满分 14.00/14**！[MixingBus.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/MixingBus.cpp) 落地 4× 多相 FIR 48 采样前瞻限幅器 + 逐曲 `loudness_trim_db` + 外放 4 阶 `165 Hz` 高通 + 差分 BS.1770 K 加权响度伺服，全部达标。 |
| **8. 腔体与混响染色 (10)** | 10.00 | **10.00** | 0.00 | 吉他总线冲激响应 `peak_idx = 0`（零延迟）、`fr_dev_std_db = 0.859 dB`（`<= 3.0 dB`）、`discrete_echo_db = -41.89 dB`（`<= -20.0 dB`），C2d 按计划保持零改动。 |

---

## 三、全 18 曲逐首对照表（`round-03r` vs `round-04`）

| 曲目 ID | 分组 | `R3r` | `R4` | 变化 | 耳机 / 外放 `LUFS`（差值） | 外放低频降幅 | `HP / SPK` 真峰值 (`dBTP`) | 串音中位 / 共同音保持 |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| `pd_songbie` | Dev | 80.60 | **91.51** | +10.91 | -15.89 / -15.69 (+0.20) | 22.98 dB | -1.09 / -1.27 | 0.0837 / 95.8% |
| `pd_kangdingqingge` | Dev | 85.34 | **97.24** | +11.90 | -15.83 / -15.59 (+0.24) | 23.21 dB | -1.09 / -1.28 | 0.0693 / 100.0% |
| `pd_house_rising_sun` | Dev | 88.10 | **97.78** | +9.68 | -16.01 / -15.48 (+0.53) | 23.26 dB | -1.09 / -1.18 | 0.0640 / 92.3% |
| `pd_canon_full` | Dev | 81.98 | **93.26** | +11.28 | -15.88 / -15.76 (+0.12) | 23.44 dB | -1.09 / -1.28 | 0.0949 / 100.0% |
| `pd_romance_amor` | Dev | 84.21 | **93.82** | +9.61 | -16.00 / -15.75 (+0.25) | 25.89 dB | -1.09 / -1.27 | 0.0831 / 100.0% |
| `pd_greensleeves` | Dev | 80.46 | **91.65** | +11.19 | -15.85 / -16.19 (-0.34) | 25.57 dB | -1.10 / -1.23 | 0.0843 / 100.0% |
| `pd_bella_ciao` | Dev | 83.45 | **97.25** | +13.80 | -15.76 / -15.72 (+0.04) | 24.50 dB | -1.09 / -1.28 | 0.0797 / 100.0% |
| `pd_korobeiniki_tetris` | Dev | 82.83 | **96.31** | +13.48 | -15.76 / -15.70 (+0.06) | 23.51 dB | -1.09 / -1.29 | 0.0841 / 100.0% |
| `pd_ode_to_joy` | Dev | 84.99 | **94.98** | +9.99 | -15.84 / -15.73 (+0.11) | 23.78 dB | -1.09 / -1.19 | 0.0803 / 100.0% |
| `pd_bourree_em` | Dev | 81.80 | **94.56** | +12.76 | -15.72 / -15.71 (+0.01) | 25.79 dB | -1.09 / -1.29 | 0.0734 / 100.0% |
| `pd_amazing_grace` | Dev | 81.90 | **91.85** | +9.95 | -15.87 / -15.42 (+0.45) | 23.50 dB | -1.09 / -1.20 | 0.0599 / 100.0% |
| `uku_twinkle` | Dev | 86.44 | **97.48** | +11.04 | -15.88 / -15.66 (+0.22) | 24.07 dB | -1.09 / -1.28 | 0.0721 / 100.0% |
| `pd_molihua` | Holdout | 85.13 | **95.68** | +10.55 | -15.88 / -15.55 (+0.33) | 22.48 dB | -1.08 / -1.26 | 0.0531 / 100.0% |
| `pd_honghegu` | Holdout | 83.43 | **93.98** | +10.55 | -15.88 / -15.55 (+0.33) | 21.29 dB | -1.09 / -1.25 | 0.1569 / 100.0% |
| `pd_scarborough_fair` | Holdout | 82.44 | **90.85** | +8.41 | -15.91 / -15.84 (+0.07) | 23.39 dB | -1.09 / -1.19 | 0.0585 / 100.0% |
| `pd_fur_elise` | Holdout | 84.47 | **92.15** | +7.68 | -15.91 / -15.70 (+0.21) | 24.52 dB | -1.09 / -1.18 | 0.0797 / 100.0% |
| `pd_tarrega_adelita` | Holdout | 86.73 | **95.03** | +8.30 | -15.93 / -15.35 (+0.58) | 25.31 dB | -1.08 / -1.21 | 0.0786 / 100.0% |
| `pd_auld_lang_syne_dropd` | Holdout | 81.11 | **90.63** | +9.52 | -15.89 / -15.67 (+0.22) | 21.39 dB | -1.09 / -1.20 | 0.1020 / 100.0% |

---

## 四、自动化测试验证结果（全部基于最终代码运行）

1. **C++17 主机引擎套件**（`ctest --test-dir /tmp/guitar_engine_host_build --output-on-failure -V`）：**`1 / 1 Passed`**，`30 s` 四轨并发合成耗时 `271.9 ms`（**`110.3x real-time`**，`allocs=0`），`+6 dB` 补偿下 `12 kHz sr/4 45°` 真峰值埋雷实测 `-1.10 dBTP <= -1.0 dBTP`，`setMasterTrimDb(0)` 逐样本全等。
2. **Rubric v2 埋雷校准集**（`python3 -m pytest -v tools/music_qa/tests/test_rubric_v2_canaries.py`）：**`7 passed in 1.31s`**（EBU Tech 3341 `-22.99 LUFS`、串音、截断、采样间过零、离散回声、延音台阶、满分对照全绿）。
3. **Android 三 ABI 构建与 JVM 单测**（`./android-app/gradlew -p android-app assembleDebug testDebugUnitTest --offline`）：**`BUILD SUCCESSFUL`**，7 组测试套件共 **`31 tests, 0 failures, 0 skipped`**（含 [LetRingCompilerTest.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/test/java/com/guitatuna/app/LetRingCompilerTest.kt)、[Gpl1GoldenExportTest.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/test/java/com/guitatuna/app/Gpl1GoldenExportTest.kt) 及 [GuitarAudioEngineContractTest.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/test/java/com/guitatuna/app/GuitarAudioEngineContractTest.kt) 新增 `loudnessTrimDb` 合同测试）。
4. **`studio-backend`**：较 `round-03`（7/7 passed）**零改动**（`git diff round-03 -- studio-backend/` 为空；当前系统 `python3` 未装 `python-multipart` 未重复收集运行）。

---

## 五、Round 4 整体验收线核对（8 项）

| # | 验收项 | 阈值 | 当前状态与实测结果 |
| :-: | :--- | :--- | :--- |
| 1 | 硬门槛 | 18 首 × HP/SPK：`allocs=0`、`nan=0`、`clip=0`、`tp <= -1.0 dBTP` | **PASS**（`18/18` 通过，`hp_tp=-1.10..-1.08`，`spk_tp=-1.29..-1.18 dBTP`） |
| 2 | 自动化测试 | `ctest`、埋雷 `pytest`、`gradlew testDebugUnitTest`（studio-backend 无改动） | **PASS**（`ctest 1/1`、`canaries 7/7`、`Gradle 31/31`；`studio-backend` 与 `round-03` 零差异） |
| 3 | 响度与外放 | 耳机 `-16 ± 1 LUFS`；全库极差 `<= 2 LU`；外放差 `±1 LU`；低频降 `>= 10 dB` | **PASS**（耳机 `-16.01..-15.72` 极差 `0.29 LU`；`|spk-hp| <= 0.58 LU`；降幅 `+21.29..+25.89 dB`） |
| 4 | 和声 | 全集串音中位 `<= 0.10`；共同音保持率 `>= 80%` | **PASS**（串音中位 `0.0797`；最低保持率 `92.3%`，均值 `99.3%`） |
| 5 | 分数提升 | Dev `>= +5`；Holdout `>= 50% Dev` 且无单曲下降 `> 2` | **PASS**（Dev `+11.30`，Holdout `+9.17` 占比 `81.2%`，最小单曲 `+7.68`） |
| 6 | 人工盲听 | 盲听包 #1（R0 vs R3）Spearman `>= 0.5`；盲听包 #2（R3r vs R4）胜率 `>= 70%` | **待人工执行**（盲听包已就绪：`artifacts/music-qa/listening-kit-01/` 12 段、`listening-kit-02/` 25 段，无编造人耳分） |
| 7 | 真机验证 | 旗舰 0 xrun；低端每首 `<= 1` xrun；或明标“未验证” | **未验证**（无连接真机，清单已备于 [round-04-device-report.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-04-device-report.md)） |
| 8 | 渲染性能 | 主机 30 s 四轨并发渲染 `>= 100x RT` | **PASS**（实测 `110.3x real-time`，`allocs=0`） |

---

## 六、人工盲听验收命令（待吉他手填表后运行）

```bash
# 盲听 #1（R0 vs R3，12 段）
python3 tools/music_qa/analyze_listening.py \
  --sheet artifacts/music-qa/listening-kit-01/score_sheet.csv \
  --key artifacts/music-qa/listening-kit-01/answer_key.json \
  --label-a R0 --label-b R3

# 盲听 #2（R3r vs R4 + 隐藏 R0 锚点，25 段）
python3 tools/music_qa/analyze_listening.py \
  --sheet artifacts/music-qa/listening-kit-02/score_sheet.csv \
  --key artifacts/music-qa/listening-kit-02/answer_key.json \
  --label-a R3r --label-b R4 \
  --metrics-json docs/music-qa/round-04-metrics.json
```
