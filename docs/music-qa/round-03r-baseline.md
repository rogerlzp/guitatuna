# Round 03r 基线验收报告（Rubric v2 首测）

> **口径声明**：本报告使用冻结的 **Rubric v2**（[RUBRIC-V2.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/RUBRIC-V2.md)，tag `music-qa-rubric-v2`）对 `round-03` 引擎与曲库进行全量 18 曲重测。**Rubric v2 分数与此前 R0–R3 的 Rubric v1 分数不可直接比较**；Round 4 的全部声音改进效果均以本基线 `round-03r` 为唯一对照基准。

---

## 一、总体结果与硬门槛

- **数据来源**：全部 18 首播放计划均由 Kotlin `PlaybackPlanCompiler`（[Gpl1GoldenExportTest.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/test/java/com/guitatuna/app/Gpl1GoldenExportTest.kt)）编译导出，C++17 `guitar_song_renderer` 渲染。
- **综合评分（Rubric v2）**：
  - **全集（18 首）**：**`83.63 / 100`**
  - **开发集（12 首）**：**`83.51 / 100`**
  - **留出集（6 首）**：**`83.89 / 100`**
- **硬门槛状态**：**`FAIL`（0/18 通过真峰值门槛）**
  - `realtime_allocs == 0`（全部通过）
  - `nan_count == 0`（全部通过）
  - `clipped_samples == 0`（全部通过）
  - **真峰值 `<= -1.0 dBTP`（全曲未过）**：耳机版分布 `-0.48 .. -0.07 dBTP`，外放版分布 `-0.41 .. +0.01 dBTP`（`pd_bourree_em` 外放版存在 `+0.01 dBTP` 采样间过零削波）。
- **全曲库响度跨度（严格 ITU-R BS.1770-4）**：耳机版 `-16.0` 至 `-12.3 LUFS`，**跨度 `3.72 LU`**（v1 误算均值导致读数偏低约 3.0 dB）。
- **Kotlin vs Python 编译器字节一致性**：`0 / 18` 逐字节一致（字节长度相同，因浮点舍入存在 ±1 tick 偏差并触发同拍事件重排，印证了“必须直接消费 Kotlin Golden”的必要性）。

---

## 二、8 维度均分与关键实物测量

| 维度（满分） | 18 首均分 | 核心实测数据与发现 |
| :--- | :---: | :--- |
| **1. 音色与延音 (16)** | **9.24** | 探针实测揭示钢弦 `T30 = 1.354s`、`max_step_db = 8.959 dB`；尼龙 `T30 = 1.233s`、`max_step_db = 7.447 dB`；贝斯 `T30 = 2.363s`、`max_step_db = 4.935 dB`（采样结束向波导衔接处存在明显电平跌落）。 |
| **2. 力度动态 (12)** | **10.84** | 计划侧力度离散度与耳机版 3 s LRA 整体健康。 |
| **3. 低频控制 (10)** | **9.44** | 贝斯超低频侧链干净（`< -260 dB`），个别抒情曲贝斯偏重。 |
| **4. 鼓组律动 (10)** | **9.73** | 17 首套鼓曲均达 7.87–10.0（`pd_romance_amor` 无套鼓按 N/A 重加权）。 |
| **5. 层次与声场 (14)** | **11.73** | 多数曲目层次良好，但开发集 `pd_bourree_em`（`+9.2`）、`pd_greensleeves`（`+5.2`）、`pd_amazing_grace`（`+0.5`）的最高声部力度优势不足 `+10`。 |
| **6. 和声洁净度 (14)** | **13.89** | 开发集音频实测 `median_dissonant_ratio = 0.060 .. 0.097`、`common_tone_retain_rate = 91.7% .. 100.0%`（注：R3 全曲尚未出现剧烈共同音跌落，但仍按和弦边界硬截断至 `1.06x` 之前）。 |
| **7. 母带与外放 (14)** | **8.85** | **两处显著短板**：① 真峰值全部超出 `-1.0 dBTP`；② 外放版 `40–150 Hz vs 800–1200 Hz` 较耳机版仅衰减 **`0.4 .. 0.8 dB`**（远低于 10 dB 目标，现行 75 Hz 一阶高通对手机小喇叭几乎无效）。 |
| **8. 腔体与混响染色 (10)** | **10.00** | 冲激响应实测 `peak_idx = 0`、`fr_dev_std_db = 0.859 dB`（`<= 3.0 dB`）、`discrete_echo_db = -41.89 dB`（`<= -20.0 dB`），零延迟木箱腔体与 FDN 扩散合格，**C2d 无需改动**。 |

---

## 三、开发集逐曲基线明细（12 首）

| 曲目 ID | 总分 | 硬门槛 (`HP/SPK tp`) | 耳机/外放 LUFS | 串音中位 / 共同音保持 | 外放低频相对降幅 | 最高声部力度差 |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| `pd_songbie` | 80.60 | FAIL (`-0.17/-0.10`) | -13.6 / -13.4 | 0.084 / 95.8% | +0.7 dB | +10.9 |
| `pd_kangdingqingge` | 85.34 | FAIL (`-0.22/-0.18`) | -13.3 / -13.1 | 0.070 / 100.0% | +0.7 dB | +5.3 |
| `pd_house_rising_sun` | 88.10 | FAIL (`-0.28/-0.25`) | -15.8 / -15.4 | 0.064 / 91.7% | +0.6 dB | +4.7 |
| `pd_canon_full` | 81.98 | FAIL (`-0.24/-0.22`) | -13.4 / -13.1 | 0.097 / 100.0% | +0.7 dB | +10.8 |
| `pd_romance_amor` | 84.21 | FAIL (`-0.48/-0.41`) | -16.0 / -16.0 | 0.080 / 100.0% | +0.4 dB | +31.2 |
| `pd_greensleeves` | 80.46 | FAIL (`-0.32/-0.32`) | -14.1 / -14.3 | 0.082 / 100.0% | +0.5 dB | +5.2 |
| `pd_bella_ciao` | 83.45 | FAIL (`-0.24/-0.08`) | -12.3 / -12.1 | 0.080 / 100.0% | +0.7 dB | -0.8 |
| `pd_korobeiniki_tetris` | 82.83 | FAIL (`-0.30/-0.25`) | -12.4 / -12.2 | 0.084 / 100.0% | +0.7 dB | +3.5 |
| `pd_ode_to_joy` | 84.99 | FAIL (`-0.30/-0.28`) | -13.7 / -13.7 | 0.080 / 100.0% | +0.7 dB | +11.0 |
| `pd_bourree_em` | 81.80 | FAIL (`-0.07/+0.01`) | -12.6 / -12.7 | 0.071 / 100.0% | +0.7 dB | +9.2 |
| `pd_amazing_grace` | 81.90 | FAIL (`-0.28/-0.26`) | -14.6 / -14.5 | 0.060 / 100.0% | +0.7 dB | +0.5 |
| `uku_twinkle` | 86.44 | FAIL (`-0.20/-0.19`) | -14.0 / -13.4 | 0.071 / 100.0% | +0.8 dB | +2.6 |

> 留出集（6 首）基线均分 `83.89 / 100`（数据已冻结在 [round-03r-metrics.json](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-03r-metrics.json) 中，工单不引用留出集曲目）。

---

## 四、盲听包 #1（R0 vs R3）

- 已生成至 `artifacts/music-qa/listening-kit-01/`：包含 12 段统一归一化至 `-16.0 LUFS`、随机乱序命名的 20 s 试听片段（覆盖 R0 与 R3 共有的 6 首基准曲），以及打分表 `artifacts/music-qa/listening-kit-01/score_sheet.csv` 与盲解密钥 `answer_key.json`。
- 待 2–3 位吉他手完成盲听填表后，执行：
  ```bash
  python3 tools/music_qa/analyze_listening.py \
    --sheet artifacts/music-qa/listening-kit-01/score_sheet.csv \
    --key artifacts/music-qa/listening-kit-01/answer_key.json \
    --label-a R0 --label-b R3
  ```

---

## 五、Phase C 跨层优化工单（仅引用开发集）

1. **`[Layer 1 -> Antigravity]` C2a 真峰值限幅器**：全部 18 首（如 `pd_bourree_em` `+0.01 dBTP`、`pd_songbie` `-0.17 dBTP`）未过 `-1.0 dBTP` 硬门槛，须在 `MixingBus` 落地 4× 多相过采样 1 ms 前瞻限幅器，严格守住 `<= -1.0 dBTP`。
2. **`[Layer 1 -> Antigravity]` C2b 主音量补偿 API**：落地 `AudioEngineCore::setMasterTrimDb`、`GuitarEngineJni.cpp` 的 `nativeSetMasterTrimDb` 与渲染器 `--master-trim-db`，以支持将 `-12.3 LUFS`（`pd_bella_ciao`）至 `-16.0 LUFS`（`pd_romance_amor`）的全库响度统一到 `-16.0 ± 1.0 LUFS`。
3. **`[Layer 1 -> Antigravity]` C2c 外放高通与谐波增强**：当前外放模式仅衰减 `0.4–0.8 dB`（40–150 Hz vs 800–1200 Hz），须升级为 180 Hz Q=0.707 二阶高通 + 200–700 Hz 谐波补偿，达成外放低频相对降幅 `>= 10 dB` 且响度差 `<= 1.0 LU`。
4. **`[Layer 1 -> Antigravity]` C2d 腔体染色检查结论**：冲激响应已达 `10.0/10`（`fr_dev_std=0.859 dB`、`discrete_echo=-41.89 dB`），**无需修改**。
5. **`[Layer 2 -> Cursor]` C1 let-ring 按弦止音编译**：替换 `PlaybackPlanCompiler.kt` 换和弦硬截断，确保 `pd_songbie`、`pd_canon_full`、`pd_romance_amor`、`pd_greensleeves`、`pd_amazing_grace` 等分解和弦保持自然共鸣且跨和弦串音维持 `<= 0.10`。
6. **`[Layer 4 -> Cursor]` C3 独奏高声部重音 & C4 响度补偿**：强化 `pd_bourree_em` 等开发集独奏曲最高声部力度差（`>= +10`）；待 C2a–C2c 定稿后跑 `compute_loudness_trim.py` 消除 `3.72 LU` 跨度。
7. **（待规划模型评审增补）采样-波导延音衔接问题**：探针实测发现钢弦/尼龙在采样尾部（~0.8–1.0 s）向波导衔接处存在 `7.4–9.0 dB`（单音分段衰减达 `19 dB`）电平台阶跌落，建议在进入 Phase C 前确认是否纳入 Waveguide 尾段增益匹配修复。
