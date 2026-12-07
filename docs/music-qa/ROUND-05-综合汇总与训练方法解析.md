# DaishuTuner 音乐引擎 Round 0–5 综合汇总、训练方法解析与 B 阶段路线图

> **文档范围与口径说明**
> - 本汇总严格整合 [ROUND-05-PLAN.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/ROUND-05-PLAN.md)、[round-04-ai-blind-listening.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-04-ai-blind-listening.md)、[round-05-audit.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-05-audit.md)、[round-05-device-report.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-05-device-report.md) 与 [ITERATION-SUMMARY.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/ITERATION-SUMMARY.md)，并结合 [RUBRIC-V2.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/RUBRIC-V2.md) 与 [THREE-SYSTEM-WORKFLOW.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/THREE-SYSTEM-WORKFLOW.md) 的评测与协同协议。
> - **标尺口径**：Round 0–3 使用 **Rubric v1**，Round 4 起切换至更严格的 **Rubric v2**（`music-qa-rubric-v2`），两套标尺分数**不可直接跨口径比较**。
> - **评审与真机状态**：Blind Listening Kit #1/#2/#3 均为 **AI 多模态盲听评审（非人类吉他手真耳签收）**；Android 真机 Oboe 回调与 XRun 实测状态为 **未验证**（当前无连接 Android 真机，禁止估算或编造任何实测数字）。

---

## 一、文档总览与核心结论速览

### 1.1 五份源文档定位与核心结论

| 源文档 | 核心定位 | 关键结论 / 当前状态 |
| :--- | :--- | :--- |
| `ROUND-05-PLAN.md` | Round 5 执行方案与 B 阶段路线图 | 围绕 R4 盲听挖出的 4 项听感痛点与低端机性能制定 R5-1~R5-4 跨层改造，并规划封版 `round-05` 后的方向 B（B1/B2/B3） |
| `round-04-ai-blind-listening.md` | Round 4 AI 多模态双盲听评审报告 | Kit #1（R3 vs R0）`6W/0L (100%)`；Kit #2（R4 vs R3r）`5W/5L (50%)`，`rho=0.091`，精准定位 R4 的 4 处真实听感天花板 |
| `round-05-audit.md` | Round 5 终验审计报告（Rubric v2） | 全集 18 首 `94.22 → 96.04`（`+1.82`），留出集 `93.05 → 95.45`（`+2.40`），`18/18` 硬门槛 PASS，Kit #3 盲听 `8W/2L (80%)` |
| `round-05-device-report.md` | Round 5 真机 Oboe 回调与 XRun 清单 | 安装包 `3.4.0-beta4`（`12,339,387` 字节）已就绪；主机 `154.1x–156.3x RT`，**真机实测尚未执行（未验证）** |
| `ITERATION-SUMMARY.md` | 四层迭代与三系统协同总结报告 | 串联 R0–R3（`65.71 → 89.75`）、R3r→R4（`83.63 → 94.22`）及 R4→R5（`94.22 → 96.04`）全链路资产与下一阶段主线 |

### 1.2 全周期核心指标总表（`tag: round-05`，`3.4.0-beta4`）

**Rubric v1 时代（6 首基准曲，不可与 v2 直接对比）**：

| 轮次 | 核心工程动作 | `.gbank` 规格 | 综合得分 | 关键声学突破 |
| :--- | :--- | :---: | :---: | :--- |
| **Round 0** | 基线体检 | 1.20 MiB / 107 区 | **65.71** | 暴露 512 采样 Slapback、Bass 灌入混响、Lead 被淹没、Bleed 275 处、延音仅 0.31s |
| **Round 1** | 分总线去混响 / Open Hat Choke / V1.2 | 2.14 MiB / 109 区 | **73.90** (`+8.19`) | `BassSide -15.5 → -257 dB`；`Sus 19% → 70.8%`；`LUFS +5 LU` |
| **Round 2** | 连奏 / 声像 / 三连音 / 乐句呼吸 | 2.14 MiB / 109 区 | **80.26** (`+6.36`) | `Vel01` 轻扫激活至 `35%–55%`；Lead 单声道连奏修复；`lead_vel_std 3.8 → 9.4` |
| **Round 3** | 零延迟木箱腔体 + 混音重平衡 + 两级母带 | 2.43 MiB / 109 区 | **89.75** (`+9.49`) | `pd_songbie 94.45`、全曲 `Bleed=0`、`Lead-Gtr` 黄金区间、`196x RT` 零分配 |

**Rubric v2 时代（全曲库 18 首真曲 GPL1 + 4× 过采样真峰值 + ITU-R BS.1770-4）**：

| 阶段 / 基线 | 全集 (18 首) | 开发集 (12 首) | 留出集 (6 首) | 硬门槛通过率 | 耳机响度极差 | 主机渲染速度 | AI 多模态盲听对比 |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| **`round-03r` 基线** | 83.63 | 83.51 | 83.89 | `0 / 18` FAIL (`-0.48..+0.01 dBTP`) | `3.72 LU` | — | Kit #1（R3 vs R0）`6W/0L (100%)` |
| **`round-04`** | 94.22 (`+10.59`) | 94.81 | 93.05 | `18 / 18` PASS (`<= -1.08 dBTP`) | `0.29 LU` | `110.3x RT` | Kit #2（R4 vs R3r）`5W/5L (50%)`, `rho=0.091` |
| **`round-05` 终版** | **96.04** (`+1.82`) | **96.34** (`+1.53`) | **95.45** (`+2.40`) | **`18 / 18` PASS** (`<= -1.08 dBTP`) | **`0.18 LU`** | **`154.1–156.3x RT`** | **Kit #3（R5 vs R4）`8W/2L (80%)`, `rho=0.4633`** |

---

## 二、核心专题：看清楚是如何来“训练”的（四层音频引擎 AI 闭环迭代方法论）

### 2.1 架构本质澄清：不是端到端训练神经网络，而是“工程闭环优化”

很多人看到“AI 成长 / 多轮迭代 / 开发集与留出集 / 盲听对齐”，容易误以为当前版本是在训练深度学习模型权重。实际上，**截至 Round 5，DaishuTuner 音频引擎并没有通过梯度下降或反向传播训练神经网络参数**；它是一套直接借鉴机器学习训练范式构建的 **“四层工程闭环迭代优化（Closed-Loop Optimization）”系统**：

- **被“训练/更新的参数”究竟在哪里？**
  1. **Layer 1（C++17 DSP & Oboe 引擎）**：混音总线增益、多级压缩阈值/压缩比/补偿、Schroeder 全通立体声展宽系数、主伴实时闪避深度、60 ms 波导交叉淡变 RMS 能量匹配参数、`O(1)` 环形单调队列前瞻限幅器等算法与 DSP 参数。
  2. **Layer 2（Kotlin 编译器）**：`PlaybackPlanCompiler.kt` 中的和声感知 `let-ring` 规则（共同音跨和弦延续、非共同音截断边界）、声像与连奏编译、逐曲响度补偿 `loudnessTrimDb` 接入。
  3. **Layer 3（`.gbank` 商用音色库）**：CC0 采样音区切分（`107 → 109 → 123` 音区）、双力度层拆分（`Vel01 0..82` 指肉暖音 / `Vel02 83..127` 指甲亮音）、NSDF 音准校准（`<= 2.0` 音分）。
  4. **Layer 4（编曲规则与离线响度参数）**：`ai_groove_arranger.py` 与 `build_seed_catalog.py` 中的通用鼓组轮廓路由（`classical_solo` / `gentle_folk` / `acoustic_kit`）、段落与 4 小节呼吸弧线，以及 `compute_loudness_trim.py` 迭代求解的逐曲 `loudness_trims.json`。

### 2.2 完整闭环迭代流程（Round N → Round N+1）

```text
[1. 真实产物编译与渲染]
  Kotlin PlaybackPlanCompiler (Gpl1GoldenExportTest) 导出真实 .gpl1 播放计划
        │
        ▼
  C++17 guitar_song_renderer 渲染耳机版 (*_hp.wav)、外放版 (*_spk.wav) 与 4 轨分轨

[2. 双重评价（客观标尺 + 主观偏好）]
        ├──► A. Rubric v2 客观体检 (tools/music_expert_audit.py)
        │       • 4 项一票否决硬门槛（0 allocs / 0 NaN / 0 clip / 4x 过采样 <= -1.0 dBTP）
        │       • 8 维度 100 分制声学直测（12 首 Dev + 6 首 Holdout）
        │       • 7 项埋雷 Canary 单测先校准确认裁判不失灵
        │
        └──► B. AI 多模态双盲听评审 (listening-kit-01/02/03)
                • 屏蔽 answer_key.json + 归一化至 -16.0 LUFS + 混入隐藏 R0 锚点
                • 先锁定 0–100 打分与评语，再由 analyze_listening.py 解盲统计胜率与相关性

[3. 诊断开单与三系统并行更新（严格文件锁 + Dev/Holdout 隔离）]
        ▼
  mcode（独立 QA）定位客观盲区与听感短板 ──► 签发跨层工单（严禁硬编码留出集 ID）
        ├──► Antigravity：修改 Layer 1 (C++ DSP) + Layer 3 (.gbank 音色库)
        └──► Cursor：     修改 Layer 2 (Kotlin 编译器) + Layer 4 (通用编曲与曲库)

[4. 数值定标、全回归验证与封版]
        ▼
  compute_loudness_trim.py 离线迭代求取逐曲响度补偿
        │
        ▼
  ctest (性能/零分配) + pytest (7/7 Canary) + gradlew (31/31 单测) + strict-exit 全绿 ──► 封版 Tag
```

### 2.3 与机器学习训练范式的 6 大核心机制对照

| ML 训练要素 | 本项目中的工程等价实现 | 关键设计原则与防作弊机制 |
| :--- | :--- | :--- |
| **1. 优化器与裁判分离**<br>（Actor vs Evaluator） | **三系统文件所有权锁**：Antigravity（Layer 1/3）+ Cursor（Layer 2/4）扮演“参数更新器”；**mcode** 独立负责 Rubric v2 审计、渲染与签发工单。 | 自 Round 4 起，L3 谱面修改权从 mcode 剥离给 Cursor，彻底消除“既改题目/参数又当裁判打分”的作弊风险。 |
| **2. 数据集划分与泛化**<br>（Train / Holdout Split） | 18 首曲库拆分为 **12 首开发集（Dev）** + **6 首留出集（Holdout）**。 | 调参与工单**只允许引用开发集**，严禁在代码或规则中硬编码任何留出集曲目 ID。Round 5 中留出集提升 `+2.40`（为开发集 `+1.53` 的 **`156.9%`**），`6/6` 零倒退，证明优化具备真实泛化力而非死记硬背。 |
| **3. 损失 / 奖励函数与自检**<br>（Objective + Unit Tests） | **Rubric v2**（4 项硬门槛 + 8 维物理指标）+ **7 项 Canary 埋雷测试**（`test_rubric_v2_canaries.py`）。 | 冻结标尺（`tag: music-qa-rubric-v2`）前先用 7 个已知缺陷（4 dB 延音台阶、跨和弦串音、共同音截断、45° 样本间真峰值、`-23 LUFS` 校准、512 采样回声峰等）校验评测代码本身不会漏检或误判。 |
| **4. 偏好对齐纠偏**<br>（类比 RLHF / Blind Test） | **AI 多模态双盲听**（`make_listening_kit.py` 生成混淆片段 + 隐藏 R0 锚点，盲打分后用 `analyze_listening.py` 解盲）。 | 解决“高分低听感”问题：R4 在 Rubric v2 拿 `94.22`，但 Kit #2 盲听胜率仅 `50%`（`rho=0.091`），从而倒逼出 R5 对立体声宽度、主伴让位、动态起伏和古典鼓型的定向修复，使 R5 盲听胜率升至 **`80%`**、`rho = 0.4633`（`p = 0.03964`）。 |
| **5. 数值求解与部署约束**<br>（Solver + Latency/Mem） | `compute_loudness_trim.py` 离线迭代求解逐曲响度补偿；DSP 侧采用 `O(1)` 环形单调最小队列限幅、无分支 `2 * kOsTaps` FIR 与零堆分配。 | 在硬件预算约束下优化听感：将全库耳机响度极差压缩至 **`0.18 LU`**，同时让 30 s 四轨并发渲染速度从 R4 的 `110.3x RT` 恢复至 **`154.1x – 156.3x RT`**、`realtime_allocs == 0`。 |
| **6. 真正的深度学习模型**<br>（Neural Network Training） | **规划在 B 阶段 B2（Wave 4）启动**：构建“真实吉他干声 + 伴奏混叠”合成评估集，训练/量化部署**端侧轻量 CNN 多音识别模型**并做 A/B 对比。 | 用于替代易受泛音干扰的纯启发式和弦校验，配合外放参考谱减实现“边放伴奏边弹”实时可用；**截至 Round 5 尚未进入该阶段训练，属下一阶段规划**。 |

---

## 三、Round 0–4 演进脉络与 Round 4 AI 盲听诊断复盘

### 3.1 Round 0–4 关键工程跃迁
- **Round 0 → Round 3（Rubric v1：`65.71 → 89.75`）**：完成分总线低频隔离（`BassSide -15.5 → -257 dB`）、Open Hi-Hat Choke、连奏修复与三连音呼吸感、用零延迟木箱腔体替代 512 采样 FFT 梳状回声，消除全曲跨和弦串音（`Bleed = 0`）。
- **Round 3r → Round 4（Rubric v2：`83.63 → 94.22`）**：落地 4× 多相 FIR 48 采样前瞻真峰值限幅器（`18/18` 通过 `<= -1.0 dBTP`）、外放 4 阶 `165 Hz` 高通与差分 BS.1770 响度匹配伺服（外放与耳机响度差 `<= 0.58 LU`，低频降 `+21.3..+25.9 dB`）、采样-波导零相移周期捕获衔接、`compute_loudness_trim.py` 拉齐曲库响度极差（`3.72 → 0.29 LU`）、Kotlin `PlaybackPlanCompiler` 和声感知 `let-ring` 及 Oboe `nativeGetStreamStats` 遥测。

### 3.2 Round 4 AI 多模态盲听评审（Kit #1 & Kit #2）

> **身份声明**：盲听员在**完全未读取 `answer_key.json`** 的前提下，直接试听归一化至 `-16.0 LUFS` 的全部 **37 段 20 s 立体声 WAV**（Kit #1 `12` 段 + Kit #2 `25` 段），锁定 CSV 后再由 `analyze_listening.py` 解盲。人类空白表 `score_sheet.csv` 原样保留。

1. **盲听包 #1（`R0` vs `R3`，6 首 / 12 段）→ `6 胜 0 负（100.0%）`**
   - 逐曲全面大胜（`+15` 到 `+28` 分：`pd_romance_amor 56→84`、`pd_songbie 63→85`、`pd_canon_full 61→82`、`pd_house_rising_sun 64→83`、`pd_kangdingqingge 62→81`、`pd_greensleeves 65→80`）。
   - 混入 Kit #2 的 **5 个隐藏 `R0` 锚点全部被稳定识别**并打出最低分段（`56–65` 分 vs R3r/R4 `80–87` 分）。
2. **盲听包 #2（`R3r` vs `R4` + 隐藏 `R0`，10 首 / 25 段）→ `5 胜 5 负（50.0%`，`Spearman rho = 0.0913, p = 0.7017`）**
   - **5 胜样本（均偏慢速分解/长延音曲）**：`pd_greensleeves (+3)`、`pd_songbie (+2)`、`pd_house_rising_sun (+2)`、`pd_canon_full (+2)`、`pd_scarborough_fair (+3)`——`let-ring` 与波导延音衔接更顺滑。
   - **5 负样本（均偏密集织体或独奏动态敏感曲）**：`pd_romance_amor (-3)`、`pd_bourree_em (-4)`、`pd_honghegu (-2)`、`pd_molihua (-2)`、`pd_tarrega_adelita (-2)`。
3. **盲听暴露的 4 项真实听感天花板（直接成为 Round 5 靶向目标）**：
   - **原因解释**：R4 最大进步在“曲库响度拉齐”与“外放高通防破音”，这两项在“单段归一化 `-16 LUFS` 耳机试听”中刻意剥离，暴露了 4 处耳机听感短板：
   1. **立体声偏窄偏干（`corrHi = 0.92–0.96`）**：高频近似单声道居中，缺乏双麦箱琴房间空气宽度。
   2. **`let-ring` 后伴奏掩蔽主旋律（`lead_to_gtr` 跌至 `-1.28 .. +0.26 dB`）**：慢曲胜出，但快曲/密集扫弦时伴奏声墙变厚反盖住领奏。
   3. **段落动态偏平（11/12 Dev `LRA < 4.0 LU`）+ 尼龙单力度层**：主副歌起伏不足，尼龙轻弹与重拨音色一致。
   4. **古典独奏编曲突兀重音**：`build_seed_catalog.py` 对古典指弹默认套用 `acoustic_kit` 鼓型，导致 0:08 进副歌处出现突兀的流行摇滚 Crash 镲片。

---

## 四、Round 5 音频破壁执行方案与终验成果（`94.22 → 96.04`）

### 4.1 R5-1 ~ R5-4 跨层改造要点

- **R5-1 · Layer 1（C++17 引擎）**：
  - `MixingBus.{h,cpp}`：在吉他与主旋律总线末级加入零分配高通 + 级联 Schroeder 全通反对称立体声扩展（Side 与 Mid 正交，`L+R` 单声道折叠零相消、零梳状染色）；Stage 2 胶水压缩放宽（`thresh=0.31, ratio=2.0, makeup=1.72`）；Stage 3 前瞻限幅改用无分支连续 `2 * kOsTaps` FIR 缓冲、低电平快速旁路及稀疏 `O(1)` 循环单调最小队列。
  - `AudioEngineCore.{h,cpp}`：`LEAD` 增益 `0.37 → 0.425`、`GUITAR` 增益 `0.25 → 0.220`，并在主旋律与吉他同时存在时触发平顺的至多 `1.5 dB` 伴奏动态闪避（纯分轨渲染零影响）。
  - `WaveguideStringVoice.{h,cpp}`：采样→波导交叉淡变拉长至 `60 ms`、双侧平滑 RMS 比例能量匹配并柔化贝斯波导衰减。
- **R5-2 · Layer 3（`.gbank V1.3`）**：
  - `build_cc0_gbank_v1.py` 与 `MANIFEST.json`（`1.3.0`）：将已审计 CC0 `freepats/spanish-classical-guitar` 14 个原生锚点拆分为 **2 力度层 × 14 = 28 尼龙音区**（`Vel01 0..82` 温暖指肉泛音衰减伴奏层 + `Vel02 83..127` 清晰指甲领奏层），总音区 `109 → 123`，包体 **`2,803,324` 字节**（`2737.6 KB < 2.89 MB`），`0` 审计报错。
- **R5-3 · Layer 4（通用编曲规则，零留出集特判）**：
  - `build_seed_catalog.py` / `ai_groove_arranger.py` / `l3_flagship_scores.py`：按 `prefer_nylon && "古典" in category` 与 `not prefer_nylon && "经典金曲" in category` 自动路由 `classical_solo`（仅副歌微弱 `rim <= 0.34` + `hihat <= 0.24`，无 kick/snare/crash） / `gentle_folk`（无 crash/ride/open_hihat） / `acoustic_kit`；放宽 Intro/Verse/Chorus 动态反差（`0.62 / 0.78 / 1.00` + 4 小节呼吸微起落），并重算 `loudness_trims.json`（`compute_loudness_trim.py`）重新生成 Kotlin Golden 与 `3.4.0-beta4` APK。

### 4.2 Rubric v2 8 维度均分与物理实测对比（`round-04 → round-05`）

| 维度（满分） | `round-04` | `round-05` | 变化 | 核心物理实测依据 |
| :--- | :---: | :---: | :---: | :--- |
| **1. 音色与延音 (16)** | 14.82 | **14.88** | +0.06 | 60 ms RMS 淡变：钢弦 `T30 3.348→3.553 s`、尼龙 `2.973→3.279 s`、贝斯 `4.058→4.375 s`（123 音区） |
| **2. 力度动态 (12)** | 10.92 | **11.77** | **+0.85** | 压缩放宽 + 段落/4小节呼吸：6/6 留出集 `LRA` 升至 `3.96–4.76 LU`，绝大多数开发集脱离 `< 4 LU` 挤压区 |
| **3. 低频控制 (10)** | 9.45 | **9.23** | -0.22 | 贝斯 `< 180 Hz` 侧链持续单声道锁定（如 `pd_songbie` `low180_side = -271.09 dB`） |
| **4. 鼓组律动 (10)** | 9.73 | **9.20** | -0.53 | **预期权衡**：古典与抒情民谣剥离摇滚 Crash 后，自动化鼓组能量指标略降，但消除了 0:08 违和痛点 |
| **5. 层次与声场 (14)** | 11.43 | **12.99** | **+1.56** | **核心跃迁**：全 18 首 `lead_to_gtr` 全部转正至 `+0.93..+6.90 dB`；`corrHi` 由 `0.919..0.961` 打开至 `0.850..0.925` |
| **6. 和声洁净度 (14)** | 13.89 | **13.87** | -0.02 | 全集不和谐串音中位数 `0.0804`（`<= 0.10`），共同音保持率均值 `99.6%`（最小 `92.3%`） |
| **7. 母带与外放 (14)** | 14.00 | **14.00** | 0.00 | 18 / 18 全部满分；耳机 `-16.04..-15.86 LUFS`（极差 `0.18 LU`）；外放与耳机差 `0.04..0.76 LU` |
| **8. 腔体与混响染色 (10)** | 10.00 | **10.00** | 0.00 | 冲激响应 `peak_idx=0`、`fr_dev_std_db=0.861 dB`、`discrete_echo_db=-41.41 dB`（单声道折叠无梳状滤波） |

### 4.3 全 18 首曲目核心结果概览（开发集 +1.53，留出集 +2.40）

- **开发集（12 首，均分 `94.81 → 96.34`）**：11 首提升、1 首因预期去重型摇滚鼓而微降：
  - 显著提升代表：`pd_songbie`（`91.51 → 95.27, +3.76`）、`pd_korobeiniki_tetris`（`96.31 → 98.98, +2.67`）、`pd_canon_full`（`93.26 → 95.79, +2.53`）、`pd_ode_to_joy`（`94.98 → 97.02, +2.04`）、`pd_bella_ciao`（`97.25 → 99.15, +1.90`）、`uku_twinkle`（`97.48 → 99.34, +1.86`）、`pd_greensleeves`（`91.65 → 93.37, +1.72`）。
  - 其余提升：`pd_bourree_em`（`94.56 → 95.81, +1.25`）、`pd_romance_amor`（`93.82 → 94.89, +1.07`）、`pd_house_rising_sun`（`97.78 → 98.55, +0.77`）、`pd_kangdingqingge`（`97.24 → 97.50, +0.26`）。
  - 唯一微降项：`pd_amazing_grace`（`91.85 → 90.38, -1.47`），原因系切换 `classical_solo` 去除重型摇滚套鼓后 `Dim 4` 机械鼓能量判定回落，但其 `Lead-Gtr` 由 `+2.49 → +5.77 dB`、`LRA` 由 `2.77 → 3.27 LU`，风格更统一。
- **留出集（6 首，均分 `93.05 → 95.45`，6 / 6 全面提升且零特判）**：
  - `pd_scarborough_fair`（`90.85 → 93.92, +3.07`）、`pd_auld_lang_syne_dropd`（`90.63 → 93.26, +2.63`）、`pd_honghegu`（`93.98 → 96.51, +2.53`）、`pd_tarrega_adelita`（`95.03 → 97.47, +2.44`）、`pd_molihua`（`95.68 → 98.09, +2.41`）、`pd_fur_elise`（`92.15 → 93.44, +1.29`）。
- **硬门槛全绿（18/18 PASS）**：`realtime_allocs == 0`、`nan_count == 0`、`clipped_samples == 0`；4× 真峰值耳机 `-1.10 .. -1.08 dBTP`、外放 `-1.29 .. -1.19 dBTP`；外放低频降幅 `+16.56 .. +26.18 dB`。

### 4.4 AI 多模态盲听验收（Listening Kit #3：`R4 vs R5 + 隐藏 R0`，10 首 / 25 段）

> **属性声明**：本评审由 **AI 多模态模型（`ai_multimodal_blind`）** 在屏蔽 `answer_key.json` 下完成全部打分后解盲统计，用于工程声学自证，不等同于人类吉他手签收；人工空白表 [score_sheet.csv](file:///Users/zhengpingli/work/guitatuna/artifacts/music-qa/listening-kit-03/score_sheet.csv) 保留空白待人类填写。

- **总体指标**：
  - **`R5 vs R4` 盲听胜率**：**`8W / 2L / 0T`（`80.0%`）**（对比 Kit #2 的 `50.0%`）；留出集 **`4 / 4` 全胜（`+10 .. +17` 分）**。
  - **隐藏 `R0` 锚点**：**`5 / 5` 精准检出**（`59..63` 分 vs R4/R5 `74..91` 分）。
  - **版本均分**：`R0 = 61.40`（n=5）/ `R4 = 82.30`（n=10）/ **`R5 = 89.10`（n=10，`+6.80`）**。
  - **盲听分与 Rubric v2 相关性（n=20）**：**`Spearman rho = 0.4633`（`p = 0.03964`）**，由 `rho = 0.091` 跃迁至统计显著正相关。
- **胜负分布明细**：
  - **8 胜曲目**：`pd_tarrega_adelita`（Holdout, `74→91, +17`）、`pd_bourree_em`（Dev, `75→90, +15`）、`pd_scarborough_fair`（Holdout, `79→91, +12`）、`pd_honghegu`（Holdout, `80→90, +10`）、`pd_molihua`（Holdout, `80→90, +10`）、`pd_romance_amor`（Dev, `85→90, +5`）、`pd_songbie`（Dev, `85→89, +4`）、`pd_canon_full`（Dev, `86→89, +3`）。
  - **2 负样本（诚实保留）**：`pd_greensleeves`（Dev, `89→85, -4`，R5 伴奏偏简洁窄聚而 R4 原鼓垫底片段占优）与 `pd_house_rising_sun`（Dev, `90→86, -4`，布鲁斯摇滚高潮中 R4 饱满 6/8 伴奏厚度与低频张力被判略胜）。

### 4.5 自动化测试与交付产物核对
1. **C++17 主机引擎（`ctest`）**：`1 / 1 Passed`，30 s 四轨并发 **`154.1x – 156.3x real-time`**（R4 为 `110.3x`），`allocs = 0`，真峰值 `-1.10 dBTP`。
2. **Rubric v2 埋雷校准集（`pytest`）**：**`7 passed`**。
3. **Android 构建与 JVM 单测（`gradlew assembleDebug testDebugUnitTest --offline`）**：`BUILD SUCCESSFUL`，**`31 tests, 0 failures, 0 skipped`**。
4. **交付物**：[DaishuTuner-v3.4.0-beta4-round5-debug.apk](file:///Users/zhengpingli/work/guitatuna/releases/DaishuTuner-v3.4.0-beta4-round5-debug.apk)（`12,339,387` 字节，SHA-256 `cd7bf8406c38ff94f821ceb0d3311941dc4ce20398e067dc9cfa203ba7e24626`）与 [music-qa-round05-audition-bundle.zip](file:///Users/zhengpingli/work/guitatuna/releases/music-qa-round05-audition-bundle.zip)。

---

## 五、真机 Oboe 回调与 XRun 验证现状（待执行清单）

> **状态声明**：**未验证（当前无连接 Android 真机，禁止估算或编造任何实测数字）**。

- **待测安装包**：`3.4.0-beta4`（`versionCode = 10`），涵盖 `arm64-v8a` / `armeabi-v7a` / `x86_64` 三 ABI，内嵌 `.gbank V1.3`（123 音区，`2,803,324` 字节），通过 `NativeGuitarEngineBridge.nativeGetStreamStats()` 在 `ToolkitScreen` 实时输出 `RT Callback (Avg/Max)`、`XRun Count`、`Frames/Burst`、`Sample Rate`。
- **三大真机重点核查项**：
  1. **低端机 CPU 余量**：在 `<= 4 GB` Cortex-A53/A55 低端机上实测确认 `maxCallbackUs` 显著低于单次 `framesPerBurst` 预算、全曲 `XRun Count <= 1`（旗舰机要求 `= 0`）。
  2. **耳机立体声 → 外放单声道切换**：试听 `pd_songbie` 与 `pd_tarrega_adelita`，确认立体声展宽自然且运行时切换外放后无空洞相消、无音色发薄或响度跳变爆音。
  3. **尼龙双力度层与古典去 Crash**：播放 `pd_tarrega_adelita` 与 `pd_romance_amor`，确认 0:08 处无突兀摇滚碎音镲，指肉内声部温暖与指甲主旋律清亮独立。
- **待测设备矩阵（共 5 组，当前全部为“未验证”）**：旗舰机（有线耳机 / 机身外放）、低端机 `<= 4 GB`（有线耳机 / 机身外放）、蓝牙耳机（Bluetooth A2DP 播放 `pd_house_rising_sun`），完整记录表见 [round-05-device-report.md](file:///Users/zhengpingli/work/guitatuna/docs/music-qa/round-05-device-report.md)。

---

## 六、下一阶段产品方向 B 路线图（产品增长与 AI 核心壁垒）

Round 5 封版 `tag: round-05` 后，工程主线将由底层音质打磨切换至方向 B 的三个里程碑（顺序/并行推进）：

| 里程碑 | 核心痛点 | 关键实施规划 |
| :--- | :--- | :--- |
| **B1 · 合法曲库规模化流水线**<br>（18 首 → 100–200+ 首） | `LearnerEngine.recommendTop3` 依赖充足曲库供给，当前 18 首无法支撑日活与多样曲风 | 1. 梳理公有领域 / CC0 / 原创和声框架曲库（民谣/古典/流行/尤克里里/L1–L3 分级）；<br>2. 一键批量入库脚本：编配 → 四轨生成 → 自动 Kotlin GPL1 导出 + `compute_loudness_trim.py` → 自动过 Rubric v2 硬门槛；<br>3. 补齐 `studio-backend` 增量 OTA 曲包下发与客户端缓存校验，控制包体积。 |
| **B2 · Wave 4 外放参考谱减与端侧识别升级** | 机身外放伴奏同时用真吉他跟弹时，麦克风会录进扬声器伴奏导致 `OnlineScoreFollower` 误触发/漏判 | 1. 利用 Oboe 播放回调已渲染信号或已知时间对齐伴奏波形，在特征帧层实现轻量**外放参考声学回声/谱减与置信度门控**；<br>2. 构建**真实吉他干声 + 伴奏混叠合成评估集**，验证高伴奏声压下的精确率与延迟；<br>3. 推进**端侧轻量 CNN 多音识别模型量化部署与 A/B 基准对比**，替代纯启发式和弦校验。 |
| **B3 · Android `WorkManager` 复习召回与内测基建** | 当前 1/3/7/14 天间隔复习仅 App 内展示，缺乏系统级次日召回与可观测内测闭环 | 1. 接入 `WorkManager` 非打扰时段定时复习调度，结合记忆衰减曲线触发通知并深链直达 `ResumePointer`；<br>2. 完善漏斗埋点与 Oboe `nativeGetStreamStats` 崩溃/XRun 上报，完成旗舰+低端+蓝牙真机矩阵签收；<br>3. 对齐微信端订阅消息模版与账号体系同步接口，完成全量内测灰度准备。 |

---

## 七、端侧轻量 CNN 多音识别与外放消除：Mac 本地 GPU 训练、量化及开源模型选型（供多 AI 综合评审）

> 本章整理自 [DaishuTuner-对标分析与AI成长路径方案.md](file:///Users/zhengpingli/work/guitatuna/docs/DaishuTuner-对标分析与AI成长路径方案.md)（4.7 节）、[DaishuTuner-V2.0-Implementation-Task-Book.md](file:///Users/zhengpingli/work/guitatuna/docs/DaishuTuner-V2.0-Implementation-Task-Book.md) 与当前 Mac 本机实测硬件环境，作为方向 B · B2（Wave 4）启动前的多 AI 综合评审基线。

### 7.1 任务定位与 Go / No-Go 门禁

- **模型定位**：不是开放域大型通用扒谱模型，而是 **“谱面约束校验型轻量 CNN”**（已知目标和弦，重点识别 `Am / G / F / 按闷 / 漏弹根音` 等常见偏差）：
  - **声学输入**：对 `16 kHz / 22.05 kHz` 麦克风 PCM 滑窗提取 **CQT（常数 Q 变换）频谱图**（天然对齐吉他 `82 Hz–1.2 kHz` 半音网格）。
  - **模型规模与输出**：参数量 **`200K–600K`**，量化后体积 **`1–3 MB`**；多任务输出 **`12 维 Pitch-Class (Chroma) + 起音 Onset + 弦/闷音干净度`**。
  - **端侧运行约束**：运行在独立低优先级推理线程（每 `32–50 ms` 滑动推理 1 帧，单帧 **`2–5 ms`**），**严禁阻塞 Oboe 实时音频回调**；输出接入 `OnlineScoreFollower` 候选集比对，严格沿用 `< 0.55` 不入账、`< 0.62` 不判定命中的置信度门控。
- **Go / No-Go 硬门禁**：先在固定 **GuitarSet Hold-out** 与 **真实手机录音集** 上跑通并锁定当前规则版 `ChordDetectorEngine.verifyTargetChord` 的准确率/误报率基线；只有在固定测试集上验证 `DSP + CNN` 较纯规则基线有显著增益时，才准许进入产品上线（无增益则不强行上线 CNN）。

### 7.2 Mac（Apple M2 Pro GPU）本地训练与量化部署链路

- **硬件可行性实测**：当前开发机为 **Apple M2 Pro**（统一内存 + Metal / MPS GPU）。针对 `200K–600K` 参数量的轻量频谱 CNN，M2 Pro GPU 完全胜任全部离线训练与消融实验（单轮通常仅需数十分钟至数小时，无需租用云端大卡）。
- **本地环境注意事项**：实测系统默认 `python3` 当前安装的 `torch 2.0.1` 显示 `mps=False`；正式启动训练前需切换至原生 **`arm64` Python（3.10/3.11）+ PyTorch `2.4+`**（搭配 `nnAudio` / `torchaudio`），确认 `torch.backends.mps.is_available() == True`。
- **端侧量化导出路线（二选一，严禁同时引入两套推理栈）**：
  - **路线 A（跨端同源优先）**：PyTorch（MPS 训练） → ONNX → `onnxruntime` INT8 / FP16 量化 → **ONNX Runtime Mobile**（Android 端与微信小程序 WASM 可同源复用）。
  - **路线 B（Android 集成成熟）**：PyTorch → `ai-edge-torch` / `onnx2tf` → **LiteRT（原 TFLite）** INT8 / FP16 量化与 Delegate 加速。

### 7.3 商业合规开源模型与骨干选型对照

> **版权与许可证红线**：全库严禁引入 GPL（如 Rubber Band）、AGPL（如 JUCE）及非商用权重（如 `madmom` 权重为 `CC BY-NC-SA`，不可商用；`PESTO` 为 `LGPL-3.0`，仅可参考论文思路、不得直接引入源码或权重）。

| 模型 / 骨架 | 开源协议 | 体积与推理特点 | 在本项目中的推荐定位 |
| :--- | :---: | :--- | :--- |
| **Spotify `basic-pitch`** | **Apache-2.0** | Harmonic-CQT + 轻量 2D-CNN（原始 ~2 MB，量化后 `<1 MB`），支持多音 + 起音 + 弯音，官方自带 ONNX / TFLite / CoreML 导出 | **首选基线与前端参考**：先直接跑 GuitarSet Hold-out 测上限，再借鉴其 Harmonic-CQT 前端以 PyTorch 重写为短窗/因果卷积版本适配 `32–50 ms` 实时跟弹 |
| **`TabCNN`**<br>（NYU MARL） | **MIT** | 专为木吉他设计的 CQT + 3 层轻量 Conv2D（直接输出 6 弦×品位多音），与 GuitarSet 数据格式天然对齐 | **本地快速 PoC 验证**：代码极简，可在 M2 Pro 上数分钟跑通训练闭环；PoC 验证后将标准 Conv2D 替换为深度可分离卷积 + 1 层小 GRU |
| **`BC-ResNet`**<br>（Broadcasted ResNet） | **MIT / Apache-2.0**<br>（易自研复现） | 频率轴 2D 卷积 + 时间轴广播 1D 卷积的超轻端侧骨干，参数 **`50K–300K`**，手机 CPU 单帧 **`1–3 ms`** | **首选自研生产骨架**：最适合承接 `12 维 Pitch-Class + Onset + 弦/闷音干净度` 多任务输出，轻松压在 `1–2 MB` 且适配低端机 |
| **`DTLN-aec`** | **MIT** | 双输入（麦克风 + 本机外放参考波形）实时轻量声学回声/伴奏消除网络（~1–2 MB，支持 TFLite / ONNX） | **Wave 4 外放跟弹增强备选**：当纯 DSP 外放参考谱减在高声压外放合奏下抑制不足时，可叠加作为端侧轻量神经参考伴奏消除 |

- **单音模型边界说明**：`CREPE`（`MIT`，`tiny` 约 ~2 MB）与 `FCPE`（`MIT`）属于单音基频提取（F0）模型，仅可作单音旋律/调音辅助，**不能替代多音与和弦校验**。

### 7.4 三层数据金字塔与待多 AI 综合评审议题

- **三层数据集金字塔**：
  1. **L1 公开基准层（冷启动）**：`GuitarSet`（360 段真实木吉他六弦分轨，`CC BY 4.0`，先严格划出永不参与训练的 Hold-out 测试集）、`IDMT-SMT-Guitar`、`EGDB`（使用前逐项核实许可证与商业边界）。
  2. **L2 本仓库合成数据工厂（低成本主力）**：复用本仓库 **C++17 + `.gbank V1.3`**（`154x RT`）离线批量渲染数万条毫秒级精确真值样本，刻意注入漏弦、按闷、抢拍，并做房间 RIR、手机麦频响、环境噪声与**本机外放伴奏串音**的领域随机化。
  3. **L3 真实手机数据与飞轮**：内部高中低端 Android 真机实录 `10–20 小时`真实练琴（弥合 Sim-to-Real 域偏移）+ 上线后用户独立明示授权回传的困难样本（重点回收「👎 这条不对」纠错片段）。
- **提请其他 AI 综合评审的 4 项核心技术议题**：
  1. **骨干路线取舍**：基于 `basic-pitch` 做因果短窗改造 vs 基于 `BC-ResNet` 自研多任务骨架，哪条路线的精度/延迟/开发周期 ROI 最优？
  2. **端侧推理栈选型**：结合 Android Oboe 低端机（`<= 4 GB`）与微信小程序端需求，最终锁定 **ONNX Runtime Mobile** 还是 **LiteRT（TFLite）**？
  3. **Wave 4 外放跟弹架构**：优先验证纯 DSP 参考谱减 + 置信度门控，还是直接前置 `DTLN-aec` + 谱面约束 CNN 串联？
  4. **Sim-to-Real 控制**：L2 合成数据占主导时，如何设计声学域随机化与 L1/L3 混合采样比例，防止模型在真实手机外放环境下过拟合合成音色？

---

## 八、当前待闭环事项与仓库约束红线

1. **人类吉他手真耳盲听签收**：人工填写 [artifacts/music-qa/listening-kit-03/score_sheet.csv](file:///Users/zhengpingli/work/guitatuna/artifacts/music-qa/listening-kit-03/score_sheet.csv) 后运行 `analyze_listening.py` 完成最终人耳核验。
2. **Android 真机实测签收**：使用 `adb install -r releases/DaishuTuner-v3.4.0-beta4-round5-debug.apk` 在旗舰机、低端机及蓝牙耳机上补齐 `round-05-device-report.md` 遥测表。
3. **方向 B 首优先级与多 AI 评审确认**：结合第七章多 AI 评审结论，拍板 B1 / B2 / B3 启动顺序与端侧 CNN 推理栈选型。
4. **约束红线**：不修改、不还原、不暂存 `indie-matrix-9/` 与 `docs/DaishuTuner-对标分析与AI成长路径方案.{md,pdf}`；不修改已冻结的 Rubric v2（`tools/music_expert_audit.py`、`tools/music_qa/**`）；严禁硬编码留出集 ID；未核对基线前不强推 `main` 主干。
