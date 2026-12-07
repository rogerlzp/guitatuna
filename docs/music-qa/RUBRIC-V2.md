# DaishuTuner Music Quality Rubric v2（`music-qa-rubric-v2`）

> **口径说明**：Rubric v2 全部基于 **Kotlin `PlaybackPlanCompiler` 编译的真实 GPL1** 与 **C++17 `guitar_song_renderer` 渲染的真实 WAV**。v2 分数与历史 R0–R3 的 v1 分数**不可直接比较**。

---

## 一、四项硬门槛（不计分，任何一条不通过即判本轮失败）

| 门槛 | 判定规则 |
| :--- | :--- |
| 零实时分配 | 耳机（`speaker=0`）与外放（`speaker=1`）均有 `realtime_allocs == 0` |
| 零数值异常 | `nan_count == 0` |
| 零样本削波 | `clipped_samples == 0` |
| **真峰值上限** | `scipy.signal.resample_poly(..., 4, 1)` 4× 过采样真峰值 `<= -1.0 dBTP`（耳机版与外放版均须满足） |

---

## 二、8 维度计分体系（满分 100）

> **无套鼓独奏曲重加权**：若事件中不含 Kick（`drum_type=1`）和 Snare（`drum_type=2`），则第 4 维记为 `null`，总分按其余 7 维总分 × `100 / 90` 等比缩放。

| 维度 | 权重 | 真实测量公式与满分阈值 | 对应埋雷用例 |
| :--- | :---: | :--- | :--- |
| **1. 音色与延音** | 16 | 单音探针（E2..G5 × 3 力度，6 s 持音，动态旁路）30 ms Hann 窗测 T30（`<=G3 >= 2.5s`、`<=A4 >= 1.8s`、`>=E5 >= 1.0s`）与起音 50 ms 后最大 30 ms 跨步跳变 `<= 1.5 dB`；音区命中率占 3 分 | Canary #6（4 dB 延音台阶） |
| **2. 力度动态** | 12 | 计划侧 Lead/Guitar MIDI 力度标准差均值 `>= 8`；音频侧耳机混音 BS.1770 3 s 短时响度范围 LRA（10%–95% 分位，`-20 LU` 门控）位于 `[4, 12] LU` | — |
| **3. 低频控制** | 10 | Bass 分轨 `<180 Hz` side/mid `<= -30 dB`（再低不加分）；`Bass - Guitar` 有效 RMS 差位于 `[-7.5, +1.5] dB`；混音 `200–400 Hz` 占比 `<= -5 dB` | — |
| **4. 鼓组律动** | 10 | `<180 Hz` side/mid、鼓件数与力度跨度、立体声扩展（套鼓曲计分；无套鼓曲 `null`） | — |
| **5. 层次与声场** | 14 | `Lead - Guitar` 有效 RMS 差 `[+1.5, +5.0] dB`；`>=260 Hz` 左右互相关 `[0.50, 0.90]`；独奏曲（`prefer_nylon` 或无套鼓）额外看同拍最高声部平均力度差 `>= +10` | — |
| **6. 和声洁净度** | 14 | `Guitar + Bass` 4096 点 Hann STFT（8192 FFT）折叠 12 维音级能量。换和弦后 `[+120, +400] ms` 窗口中旧和弦非共同音能量占比 `median <= 0.10` 且 `p90 <= 0.20`；共同音较换和弦前 `[-200, -20] ms` 跌幅 `<= 12 dB` 的转调比例 `>= 80%`；L3 `tab_lead_parity_ok == true` | Canary #1（跨和弦串音）、Canary #2（共同音硬截断） |
| **7. 母带与外放** | 14 | 严格 ITU-R BS.1770-4（双声道功率**相加**）：耳机版 `-16.0 ± 1.0 LUFS`；真峰值 `<= -1.0 dBTP`；外放与耳机响度差 `<= 1.0 LU`；外放比耳机 `40–150 Hz vs 800–1200 Hz` 相对能量至少低 `10 dB`；外放 `1.5–5 kHz > -16 dB` | Canary #3（真峰值）、Canary #4（EBU Tech 3341 `-23 LUFS` 校准） |
| **8. 腔体与混响染色** | 10 | `--impulse-test 1 --bypass-dynamics 1` 冲激响应：`200 Hz–8 kHz` 1/3 倍频程平滑频响标准差 `<= 3.0 dB`；`>10 ms` 超过 65 点中值包络 `3×` 的离散回声峰 `<= -20 dB` | Canary #5（512 采样 `-10 dB` 回声峰） |

**全曲库级补充指标（不入单曲分）**：18 首耳机版 BS.1770 响度 `max - min`（`catalog_lufs_spread_lu`）。

---

## 三、开发集与留出集划分（18 首）

| 集合 | 曲目 ID | 约束 |
| :--- | :--- | :--- |
| **开发集（12）** | `pd_songbie`, `pd_kangdingqingge`, `pd_house_rising_sun`, `pd_canon_full`, `pd_romance_amor`, `pd_greensleeves`, `pd_bella_ciao`, `pd_korobeiniki_tetris`, `pd_ode_to_joy`, `pd_bourree_em`, `pd_amazing_grace`, `uku_twinkle` | 调参与工单只允许引用开发集 |
| **留出集（6）** | `pd_molihua`, `pd_honghegu`, `pd_scarborough_fair`, `pd_fur_elise`, `pd_tarrega_adelita`, `pd_auld_lang_syne_dropd` | 仅用于验收回归检验 |

---

## 四、7 个埋雷测试用例（`tools/music_qa/tests/test_rubric_v2_canaries.py`）

1. `test_canary_1_cross_chord_bleed`：C → Am 窗口保留 G → `median_dissonant_ratio > 0.30` 且 Dim 6 扣分。
2. `test_canary_2_hard_cutoff_common_tone`：E → Am 切断共同音 E → `median_common_drop_db > 20 dB` 且 Dim 6 扣分。
3. `test_canary_3_true_peak_intersample`：`sr/4` 正弦 45° 相位（样本峰值 `-0.5 dBFS`）→ `true_peak_dbtp > 0` 且硬门槛失败。
4. `test_canary_4_ebu_tech_3341_loudness_calibration`：1 kHz 双声道 `-23 dBFS` → `-23.0 ± 0.1 LUFS`。
5. `test_canary_5_discrete_echo_in_impulse_response`：512 采样处 `-10 dB` 回声 → `discrete_echo_db > -12 dB` 且 Dim 8 扣分。
6. `test_canary_6_sustain_discontinuity_step`：1.5 s 处骤降 4 dB → `max_step_db >= 3.5 dB` 且 Dim 1 扣分。
7. `test_canary_7_clean_control_scores_full`：干净合成全套信号 → 硬门槛通过且总分 `>= 95.0`。

---

## 五、Changelog

- **v2.0.0**（`music-qa-rubric-v2`）：初始冻结版本。引入 Kotlin GPL1 Golden 输入、音频直测串音/共同音延续、单音探针 T30/跳变检测、ITU-R BS.1770-4 双声道相加校准、4× 过采样 dBTP 硬门槛与冲激响应频响/回声检测。
