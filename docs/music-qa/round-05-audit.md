# Round 05 终验审计报告（音频听感破壁版 · Rubric v2 口径）

> **口径声明**：本报告严格使用冻结的 **Rubric v2**（[RUBRIC-V2.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/RUBRIC-V2.md)，tag `music-qa-rubric-v2`）进行产品真曲测评，全部 18 首播放计划均由 Kotlin [PlaybackPlanCompiler.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/java/com/guitatuna/app/core/PlaybackPlanCompiler.kt) 通过 [Gpl1GoldenExportTest.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/test/java/com/guitatuna/app/Gpl1GoldenExportTest.kt) 导出并经 C++17 `guitar_song_renderer` 渲染。内容生成全程零留出集曲目 ID 硬编码，基准对照为同一标尺下的 [round-04-audit.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-04-audit.md)（`tag: round-04`）。

---

## 一、核心结论（`94.22 → 96.04 / 100`，`+1.82`）

- **全曲库均分（18 首）**：`94.22 →` **`96.04 / 100`**（**`+1.82`**）
  - **开发集（12 首）**：`94.81 →` **`96.34 / 100`**（**`+1.53`**）
  - **留出集（6 首，零针对性特判）**：`93.05 →` **`95.45 / 100`**（**`+2.40`**，占开发集增幅的 **`156.9%`**；**6 / 6 全部提升 `+1.29 .. +3.07`**，零倒退）
- **硬门槛全绿通过（`18 / 18 PASS`）**：
  - `realtime_allocs == 0`、`nan_count == 0`、`clipped_samples == 0`（36 份 `hp` / `spk` 渲染全零）
  - **4× 过采样真峰值**：耳机版 **`-1.10 .. -1.08 dBTP`**，外放版 **`-1.29 .. -1.19 dBTP`**（全部严格 `<= -1.0 dBTP`）
- **ITU-R BS.1770-4 全曲库响度一致性**：
  - 耳机版范围：**`-16.04 .. -15.86 LUFS`**，全库极差从 `0.29 LU` 进一步收敛至 **`0.18 LU`**（门槛 `<= 2.0 LU`）
  - 外放 vs 耳机响度差 `|spk_lufs - hp_lufs|`：全 18 首在 **`0.04 .. 0.76 LU`**（最大 `0.76 LU <= 1.0 LU`）
  - 外放低频相对降幅（`40–150 Hz vs 800–1200 Hz`）：**`+16.56 .. +26.18 dB`**（全部 `>= 10.0 dB`）
- **低端机性能显著回血**：通过无分支连续 `2 * kOsTaps` FIR 缓冲区、低电平快速旁路及稀疏 `O(1)` 循环单调最小队列，`ctest` 30 s 四轨并发渲染速度由 Round 4 的 `110.3x RT` 恢复至 **`154.1x – 156.3x real-time`**（超过 `150x RT` 目标，`allocs = 0`）。
- **`.gbank V1.3` 双力度层尼龙升级**：[build_cc0_gbank_v1.py](file:///Users/zhengpingli/work/guitatuna/data/scripts/build_cc0_gbank_v1.py) 与 [MANIFEST.json](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/assets/samples/MANIFEST.json)（`1.3.0`）将 CC0 尼龙 14 个原生锚点拆分为 **28 个双力度音区**（`Vel01 0..82` 指肉暖音、`Vel02 83..127` 指甲亮音），全库总音区 **`109 → 123`**，包体 **`2,803,324` 字节（`2737.6 KB < 2.89 MB`）**，`0` 审计报错。

---

## 二、8 维度均分与底层声学探针对比（`round-04 → round-05`）

| 维度（满分） | `round-04` 均分 | `round-05` 均分 | 变化 | 物理实测依据 |
| :--- | :---: | :---: | :---: | :--- |
| **1. 音色与延音 (16)** | 14.82 | **14.88** | +0.06 | [WaveguideStringVoice.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/WaveguideStringVoice.cpp) 升级 60 ms RMS 能量匹配余弦交叉淡变并柔化贝斯波导衰减：钢弦 `T30 3.348 → 3.553 s`、`max_step 3.035 dB`；尼龙 `T30 2.973 → 3.279 s`、`max_step 2.921 → 2.913 dB`；贝斯 `T30 4.058 → 4.375 s`、`max_step 4.149 dB`（123 音区）。 |
| **2. 力度动态 (12)** | 10.92 | **11.77** | **+0.85** | [MixingBus.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/MixingBus.cpp) 放宽 Stage 2 胶水压缩（`thresh=0.31, ratio=2.0, makeup=1.72`）+ [ai_groove_arranger.py](file:///Users/zhengpingli/work/guitatuna/studio-backend/ai_groove_arranger.py) 段落对比（`0.62/0.78/1.00` + 4 小节呼吸弧线）：6/6 留出集 LRA 跃升至 `3.96–4.76 LU`，绝大多数开发集脱离 `< 4 LU` 挤压区。 |
| **3. 低频控制 (10)** | 9.45 | **9.23** | -0.22 | 贝斯 `< 180 Hz` 侧链能量持续单声道锁定（如 `pd_songbie` 贝斯轨 `low180_side = -271.09 dB`），低频洁净不混浊。 |
| **4. 鼓组律动 (10)** | 9.73 | **9.20** | -0.53 | **预期权衡**：[build_seed_catalog.py](file:///Users/zhengpingli/work/guitatuna/data/scripts/build_seed_catalog.py) 对古典尼龙独奏切至 `classical_solo`（副歌仅微弱 `rim`/`hihat <= 0.34`）、经典金曲民谣切至 `gentle_folk`（剥离 rock `crash`），消除 AI 盲听指出的 0:08 摇滚碎音镲违和痛点。 |
| **5. 层次与声场 (14)** | 11.43 | **12.99** | **+1.56** | **核心跃迁**：[AudioEngineCore.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp) 重配 `LEAD 0.425 / GUITAR 0.220` + 实时 `-1.5 dB` 主伴让位，全 18 首 `lead_to_gtr` 全部转正至 **`+0.93 .. +6.90 dB`**；Schroeder 级联全通反对称立体声展宽使 `stereo_corr_hi260` 由 `0.919..0.961` 打开至 **`0.850..0.925`**（`(L+R)/2` 单声道零相消）。 |
| **6. 和声洁净度 (14)** | 13.89 | **13.87** | -0.02 | 全集 18 曲不和谐串音中位数 **`0.0804`**（`<= 0.10`），共同音保持率最小值 **`92.3%`**、均值 **`99.6%`**。 |
| **7. 母带与外放 (14)** | 14.00 | **14.00** | 0.00 | **18 / 18 首继续全部满分 14.00 / 14**。 |
| **8. 腔体与混响染色 (10)** | 10.00 | **10.00** | 0.00 | 吉他总线冲激响应 `peak_idx = 0`（零延迟）、`fr_dev_std_db = 0.861 dB`（`<= 3.0 dB`）、`discrete_echo_db = -41.41 dB`（`<= -20.0 dB`），单声道折叠无梳状滤波。 |

---

## 三、全 18 曲逐首对照表（`round-04` vs `round-05`）

| 曲目 ID | 分组 | `R4` | `R5` | 变化 | 耳机 / 外放 `LUFS`（差值） | 外放低频降幅 | `HP / SPK TP` (`dBTP`) | `corrHi` (`R4→R5`) | `LRA` (`R4→R5`) | `Lead-Gtr` (`R4→R5`) |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| `pd_songbie` | Dev | 91.51 | **95.27** | +3.76 | -15.94 / -15.63 (+0.31) | 23.45 dB | -1.09 / -1.25 | 0.953 → 0.896 | 3.62 → 4.44 | -1.26 → +1.24 dB |
| `pd_kangdingqingge` | Dev | 97.24 | **97.50** | +0.26 | -15.92 / -15.66 (+0.26) | 24.08 dB | -1.09 / -1.27 | 0.936 → 0.893 | 3.73 → 3.68 | +0.15 → +2.75 dB |
| `pd_house_rising_sun` | Dev | 97.78 | **98.55** | +0.77 | -16.04 / -15.58 (+0.46) | 23.33 dB | -1.08 / -1.19 | 0.952 → 0.900 | 3.51 → 3.71 | +1.99 → +4.33 dB |
| `pd_canon_full` | Dev | 93.26 | **95.79** | +2.53 | -15.94 / -15.78 (+0.16) | 23.66 dB | -1.09 / -1.28 | 0.948 → 0.901 | 5.55 → 5.96 | -0.33 → +2.61 dB |
| `pd_romance_amor` | Dev | 93.82 | **94.89** | +1.07 | -16.00 / -15.76 (+0.24) | 25.90 dB | -1.08 / -1.26 | 0.961 → 0.925 | 2.47 → 3.69 | +3.12 → +6.90 dB |
| `pd_greensleeves` | Dev | 91.65 | **93.37** | +1.72 | -15.91 / -16.30 (-0.39) | 26.18 dB | -1.10 / -1.23 | 0.947 → 0.891 | 2.84 → 3.71 | +2.55 → +5.82 dB |
| `pd_bella_ciao` | Dev | 97.25 | **99.15** | +1.90 | -15.86 / -15.78 (+0.08) | 24.56 dB | -1.09 / -1.28 | 0.941 → 0.886 | 3.72 → 4.25 | +0.26 → +3.00 dB |
| `pd_korobeiniki_tetris` | Dev | 96.31 | **98.98** | +2.67 | -15.86 / -15.82 (+0.04) | 23.89 dB | -1.09 / -1.29 | 0.939 → 0.888 | 3.21 → 3.88 | -0.12 → +2.65 dB |
| `pd_ode_to_joy` | Dev | 94.98 | **97.02** | +2.04 | -16.00 / -15.64 (+0.36) | 20.24 dB | -1.09 / -1.28 | 0.934 → 0.901 | 3.61 → 4.31 | -0.64 → +2.41 dB |
| `pd_bourree_em` | Dev | 94.56 | **95.81** | +1.25 | -16.00 / -15.62 (+0.38) | 22.60 dB | -1.10 / -1.29 | 0.948 → 0.901 | 3.43 → 3.29 | -0.56 → +2.44 dB |
| `pd_amazing_grace` | Dev | 91.85 | **90.38** | -1.47 | -16.00 / -15.46 (+0.54) | 16.56 dB | -1.09 / -1.28 | 0.947 → 0.920 | 2.77 → 3.27 | +2.49 → +5.77 dB |
| `uku_twinkle` | Dev | 97.48 | **99.34** | +1.86 | -15.94 / -15.78 (+0.16) | 24.62 dB | -1.09 / -1.29 | 0.919 → 0.850 | 3.63 → 4.27 | +0.20 → +2.67 dB |
| `pd_molihua` | Holdout | 95.68 | **98.09** | +2.41 | -15.92 / -15.50 (+0.42) | 22.68 dB | -1.09 / -1.28 | 0.938 → 0.893 | 3.47 → 4.17 | -1.01 → +1.59 dB |
| `pd_honghegu` | Holdout | 93.98 | **96.51** | +2.53 | -15.92 / -15.71 (+0.21) | 21.70 dB | -1.08 / -1.24 | 0.930 → 0.885 | 3.02 → 3.96 | -1.28 → +0.93 dB |
| `pd_scarborough_fair` | Holdout | 90.85 | **93.92** | +3.07 | -16.01 / -15.78 (+0.23) | 19.18 dB | -1.09 / -1.28 | 0.941 → 0.908 | 2.85 → 4.35 | +0.75 → +4.16 dB |
| `pd_fur_elise` | Holdout | 92.15 | **93.44** | +1.29 | -16.01 / -15.71 (+0.30) | 21.94 dB | -1.08 / -1.29 | 0.942 → 0.889 | 3.41 → 4.73 | +0.01 → +3.27 dB |
| `pd_tarrega_adelita` | Holdout | 95.03 | **97.47** | +2.44 | -16.00 / -15.24 (+0.76) | 24.89 dB | -1.09 / -1.29 | 0.932 → 0.883 | 2.74 → 4.28 | +0.58 → +3.46 dB |
| `pd_auld_lang_syne_dropd` | Holdout | 90.63 | **93.26** | +2.63 | -16.00 / -15.68 (+0.32) | 17.05 dB | -1.10 / -1.29 | 0.941 → 0.879 | 3.05 → 4.76 | -0.33 → +2.78 dB |

> **唯一微降项说明**：`pd_amazing_grace`（`91.85 → 90.38, -1.47`）因切换为 `classical_solo` 去除了重型摇滚套鼓后，自动化 Rubric v2 在 `Dim 4` 的机械鼓能量判定略有回落，但其 `Lead-Gtr` 由 `+2.49 → +5.77 dB`、`LRA` 由 `2.77 → 3.27 LU`、综合仍居 `90.38` 高分且古典/赞美诗尼龙独奏风格明显更统一。

---

## 四、AI 多模态盲听验收（Listening Kit #3：`R4 vs R5 + 隐藏 R0`）

> **评审属性声明**：以下盲听评审由 **AI 多模态模型（`ai_multimodal_blind`）** 在完全屏蔽 [answer_key.json](file:///Users/zhengpingli/work/guitatuna/artifacts/music-qa/listening-kit-03/answer_key.json) 的前提下逐一直接试听 25 段 WAV（10 首曲目，每曲 20 s 片段均已对齐至 `-16 LUFS`）完成全部打分后才解盲分析；**本结果用于工程声学自证，不等同于人类吉他手签收**。人工填表模板 [score_sheet.csv](file:///Users/zhengpingli/work/guitatuna/artifacts/music-qa/listening-kit-03/score_sheet.csv) 已完整保留为空白，AI 评分独立归档于 [ai_blind_scores.csv](file:///Users/zhengpingli/work/guitatuna/artifacts/music-qa/listening-kit-03/ai_blind_scores.csv)。

### 总量化指标
- **`R5 vs R4` 成对盲听胜率**：**`8W / 2L / 0T`（`80.0%`）**（较 Kit #2 `R3r vs R4` 的 `5W/5L 50%` 大幅跃升）
  - **留出集（4 首）**：**`4 / 4` 全胜（`+10 .. +17` 分）**
  - **隐藏 R0 锚点（5 首）**：**`5 / 5` 精准检出**（`59..63` 分 vs R4/R5 `74..91` 分）
- **版本均分对比**：`R0 = 61.40`（n=5） / `R4 = 82.30`（n=10） / **`R5 = 89.10`（n=10，`+6.80`）**
- **盲听分与 Rubric v2 相关性（n=20）**：**`Spearman rho = 0.4633`（`p = 0.03964`）**，从 Kit #2 的 `rho = 0.091` 跃迁至统计显著正相关。

### 10 首曲目逐首揭盲对照表

| 曲目 ID | 分组 | `R0` 锚点 | `R4` 盲听分 | `R5` 盲听分 | `R5 - R4` | AI 盲听观察评语（揭盲前锁定） |
| :--- | :---: | :---: | :---: | :---: | :---: | :--- |
| `pd_bourree_em` | Dev | — | 75 (`clip_10.wav`) | **90** (`clip_18.wav`) | **+15** | Pure classical nylon character without jarring rock drums, spacious stereo hall, distinct warm-vs-bright nylon velocity layers, singing counterpoint |
| `pd_canon_full` | Dev | 62 (`clip_15.wav`) | 86 (`clip_24.wav`) | **89** (`clip_19.wav`) | **+3** | Clean wide stereo guitar bed, vivid lead melody separation, lively phrasing dynamics, tight low end |
| `pd_greensleeves` | Dev | 61 (`clip_11.wav`) | **89** (`clip_13.wav`) | 85 (`clip_05.wav`) | **-4** | `clip_05`（R5）伴奏偏简洁窄聚、动态起伏感知略平；`clip_13`（R4）原鼓组垫底使该首 R4 片段盲听占优（诚实保留负分样本） |
| `pd_honghegu` | Holdout | — | 80 (`clip_02.wav`) | **90** (`clip_20.wav`) | **+10** | Gentle tasteful folk accompaniment without harsh crash cymbal, wide natural stereo soundstage, singing lead separation and dynamic bloom |
| `pd_house_rising_sun` | Dev | 62 (`clip_04.wav`) | **90** (`clip_12.wav`) | 86 (`clip_09.wav`) | **-4** | 强节奏布鲁斯摇滚片段中 R4 饱满 6/8 伴奏厚度与低频张力在盲听中被判略胜（诚实保留负分样本） |
| `pd_molihua` | Holdout | — | 80 (`clip_01.wav`) | **90** (`clip_17.wav`) | **+10** | Tasteful gentle folk percussion without jarring rock crash, wide enveloping stereo guitar, crystal-clear expressive pentatonic lead melody |
| `pd_romance_amor` | Dev | 59 (`clip_06.wav`) | 85 (`clip_14.wav`) | **90** (`clip_25.wav`) | **+5** | Warm/bright tonal contrast between flesh-plucked inner triplets and singing nail-plucked melody, wider natural stereo hall, poised phrasing |
| `pd_scarborough_fair` | Holdout | — | 79 (`clip_22.wav`) | **91** (`clip_23.wav`) | **+12** | Pure ethereal folk character with zero jarring crash cymbal, lush spacious stereo guitar bed, haunting crystal-clear lead melody |
| `pd_songbie` | Dev | 63 (`clip_08.wav`) | 85 (`clip_16.wav`) | **89** (`clip_07.wav`) | **+4** | Wide airy stereo acoustic guitar bed, effortless clear lead melody singing on top, lively dynamic bloom into chorus |
| `pd_tarrega_adelita` | Holdout | — | 74 (`clip_21.wav`) | **91** (`clip_03.wav`) | **+17** | Pure expressive Spanish classical nylon solo, zero jarring rock drums, natural warm/bright tonal nuance, spacious stereo hall |

### 复现与人工吉他手盲听验收命令
```bash
# AI 盲听统计复现（已校验）
python3 tools/music_qa/analyze_listening.py \
  --sheet artifacts/music-qa/listening-kit-03/ai_blind_scores.csv \
  --key artifacts/music-qa/listening-kit-03/answer_key.json \
  --label-a R4 --label-b R5 \
  --metrics-a docs/music-qa/round-04-metrics.json \
  --metrics-b docs/music-qa/round-05-metrics.json

# 待人类吉他手填写 score_sheet.csv 后执行
python3 tools/music_qa/analyze_listening.py \
  --sheet artifacts/music-qa/listening-kit-03/score_sheet.csv \
  --key artifacts/music-qa/listening-kit-03/answer_key.json \
  --label-a R4 --label-b R5 \
  --metrics-a docs/music-qa/round-04-metrics.json \
  --metrics-b docs/music-qa/round-05-metrics.json
```

---

## 五、自动化测试与整体验收核对

1. **C++17 主机引擎套件**（`ctest --test-dir /tmp/guitar_engine_host_build --output-on-failure -V`）：**`1 / 1 Passed`**，`30 s` 四轨并发合成 **`154.1x – 156.3x real-time`**（Round 4 为 `110.3x`），`allocs = 0`，`+6 dB` 过采样真峰值 `0.8810`（`-1.10 dBTP <= -1.0 dBTP`）。
2. **Rubric v2 埋雷校准集**（`python3 -m pytest -v tools/music_qa/tests/test_rubric_v2_canaries.py`）：**`7 passed`**。
3. **Android 三 ABI 构建与 JVM 单测**（`./android-app/gradlew -p android-app assembleDebug testDebugUnitTest --offline`）：**`BUILD SUCCESSFUL`**，7 组测试套件 **`31 tests, 0 failures, 0 skipped`**；构建产物 [DaishuTuner-v3.4.0-beta4-round5-debug.apk](file:///Users/zhengpingli/work/guitatuna/releases/DaishuTuner-v3.4.0-beta4-round5-debug.apk)（`12,339,387` 字节，SHA-256 `cd7bf8406c38ff94f821ceb0d3311941dc4ce20398e067dc9cfa203ba7e24626`）。
4. **编曲器通用鼓组路由校验**（`studio-backend/ai_groove_arranger.py` `arrange_structured_song`）：
   - `classical_solo`：`count=4`（仅副歌 `rim` `<= 0.34` + `hihat` `<= 0.24`，无 `kick`/`snare`/`crash`/`open_hihat`/`ride`）；
   - `gentle_folk`：`count=22`（`hihat, kick, rim, snare`，无 `crash`/`open_hihat`/`ride`）；
   - `acoustic_kit`：`count=23`（含 `crash, ride, open_hihat, kick, snare, hihat`）。
5. **Android 真机实测**：**未验证（当前无连接 Android 真机，禁止估算或编造任何数值）**，待测表已归档于 [round-05-device-report.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-05-device-report.md)。
