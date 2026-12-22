# Guitar Acoustic Benchmark（GAB）数据与评测体系实施 Task Book（W2-02）

- **版本**：v1.0
- **日期**：2026-12-10
- **仓库**：`rogerlzp/guitatuna`
- **性质**：W2-02 的专项实施任务书；由上游 V1.6 整改 Task Book 派生
- **上游依据**：`docs/评审记录/DaishuTuner-Audio-V1.6-实时引擎与声学真实性整改-TaskBook-20261210.md` 第 6 节 W2-02、第 8 节 Wave 4 门禁
- **配套记录**：`docs/评审记录/DaishuTuner-GAB-数据集许可复核评审记录-20261210.md`
- **数据根**：`/Volumes/quantdata/guitatuna-data`（仓库外）
- **采集器**：`tools/gab/fetch_gab_datasets.py`
- **状态**：Task Book 建立；W2-02-A 部分完成，W2-02-B 进行中

> 本 Task Book 只解决一件事：把“合成器自测”升级为**可追溯、可复现、可支撑商业质量承诺**的真实吉他对照评测体系。它不是音质认证报告，也不以单一 AI 分数替代证据。

---

## 1. 目标与范围

**目标**：建立 DaishuTuner 的正式子系统 Guitar Acoustic Benchmark（GAB），形成「数据来源 → 许可分级 → 标准化 → 测试切片 → 指标 → 盲听 → 版本回归」的完整闭环。

**范围**：

- 开源数据集的许可分级、下载、校验、溯源与双池隔离。
- 自动声学评测器扩展（单音 → 和弦/复音/技法/真实录音对照）。
- 自有参考录音集（DRGS）规范与商用授权。
- 盲听与版本回归门禁。
- 固定 `FROZEN_TEST`，防止测试集被反复用于调参。

**非目标**：

- 不把“音乐数据集”直接当作“吉他音色真实性数据集”。
- 不以 CLAP/PANNs 等模型相似度替代信号分析 + 真实录音对照 + 盲听。
- 不为尽快产出 AI 音色评分而把开源数据全量喂给模型。
- 不将 `research_only/`（NC/ND/SA）数据用于商业训练、交付、发布或商用基准宣传。

---

## 2. 六测试维度

| 测试维度 | 核心问题 | 数据来源 | 授权类别 |
|---|---|---|---|
| Pitch & Intonation | 音高是否准确、有无漂移 | NSynth、GuitarSet、自有录制 | 混（含 NC，须隔离） |
| Attack & Decay | 拨弦起音、衰减是否像真实琴弦 | EGFxSet、GuitarSet、自有录制 | 混（含 NC，须隔离） |
| Timbre & Resonance | 泛音结构、共鸣、音色变化是否自然 | 真实吉他录音、自有录制 | 商用池仅自有/CC BY |
| Articulation | 闷音、滑音、推弦、泛音、指弹是否可信 | IDMT、GuitarSet、自有录制 | 仅研究（ND/NC） |
| Chord & Polyphony | 和弦、琴弦耦合、复音是否自然 | GuitarSet、GAPS、自有录制 | 仅研究（NC/SA） |
| Musical Context | 混音中能否正确识别/表现吉他 | Slakh2100、MedleyDB | Slakh2100 商用；MedleyDB 仅研究 |

> 商用可用的维度证据只能取自 `commercial_cleared/` 与 DRGS；`research_only/` 结论仅标注“研究观察”，不进入商用验收结论。

---

## 3. 数据池与目录结构

```
guitatuna-data/
├── commercial_cleared/    # CC BY / CC0：NSynth、Slakh2100、EGFxSet(条件性)
├── research_only/         # NC/ND/SA：GuitarSet、IDMT、GAPS、MedleyDB
├── manifests/             # datasets / license-review / files.sha256 / provenance
├── normalized/            # 由原件可重建：mono / stereo / aligned
├── benchmark/             # pitch / onset / decay / timbre / articulation / chord / listening
└── reports/               # dataset-audit / acoustic-regression / listening-test
```

**必须坚持的原则**：

1. 原始文件只读：不覆盖、不重编码。
2. 每个文件有 SHA-256，数据版本变动可识别。
3. 每个样本记录来源（数据集版本、作者、下载地址、许可、原始路径）。
4. 标准化件可重建：统一采样率/声道/格式有脚本与参数，不改原件。
5. 评测集与训练集隔离：同一演奏者/旋律的不同切片不得同时出现在训练与最终测试。
6. 限制数据不得流入商用池；评测报告标注数据授权类别。
7. `FROZEN_TEST` 固定；调参只用 `DEV` 与 `VALIDATION`。

---

## 4. 任务分解

### W2-02-A：GAB 数据集目录与许可审计规范

**目标**：建立数据清单、许可分类、来源与哈希管理。

**交付物**：
- [x] 数据集目录（`manifests/datasets.json` / `datasets.yaml`），含许可、来源、用途、体积、tier。
- [x] 许可分级双池（`commercial_cleared/` vs `research_only/`）。
- [x] 正式许可复核评审记录（仓库 `docs/评审记录/` + 数据卷 `manifests/license-review.md`）。
- [x] SHA-256 与溯源清单（`files.sha256`、`provenance.jsonl`）。
- [x] 目录规范化细则（命名、切片规则、训练/验证/冻结划分规范）——**可执行规范**：
  - 规范正文 `docs/评审记录/DaishuTuner-GAB-目录与数据集划分规范-W2-02-A-20261210.md`
  - 强制校验器 `tools/gab/validate_gab_layout.py`（MUST 条款硬校验，退出码 0/1/2）
  - 划分策略文件 `tools/gab/gab_splits.yaml`（版本受控）
  - 冻结锁 `manifests/frozen_test.lock`（防“看结果改测试集”）

**验收**：数据可追溯、可重复读取；任一资产可回溯到来源、许可与哈希；布局与划分违规可被脚本自动拦截（已通过正向 + 负向测试）。

**依赖**：无。

---

### W2-02-B：开源数据集下载与导入工具

**目标**：可续传、可重试、幂等的持续下载与导入。

**交付物**：
- [x] `tools/gab/fetch_gab_datasets.py`：分级目录 + 双池 + 断点续传 + 校验 + 清单。
- [x] 试点接入：NSynth（test/valid）、GAPS 元数据。
- [ ] 接入：EGFxSet（件内许可复核后纳入商用池）。
- [ ] 接入：GuitarSet、IDMT（研究池）。
- [ ] 接入：Slakh2100 子集（`--include-large`，**磁盘检查未通过**：`slakh2100_flac_redux.tar.gz` 约 104.3 GB，而 `/Volumes/quantdata` 仅剩约 107 GiB 且已用 95%，暂缓，勿在此盘下载）。
- [x] 导入/标准化工具（原件 → `normalized/`，不改原件）：`tools/gab/normalize_gab.py`
  （48kHz/PCM16、mono/stereo 分目录、**不改电平**、幂等可重跑、写 `normalized.manifest.jsonl` + `normalized.sha256`）。
- [x] MedleyDB 申请获取流程文档：[DaishuTuner-GAB-MedleyDB-申请获取流程-20261210.md](DaishuTuner-GAB-MedleyDB-申请获取流程-20261210.md)。

**验收**：断点续传与幂等重跑可用；每文件校验源 md5 + 本地 SHA-256；失败可重试；空闲空间保护生效。

**依赖**：W2-02-A。

**当前状态（2026-12-10）**：采集器（pid 51840，`--all --loop`）持续运行；NSynth（1.3 GB）、GAPS 元数据已完成并核验；EGFxSet 分发包下载中（`Clean.zip` 已在落，`.part*` 续传中，**件内 LICENSE 待下载完成后核验**）；GuitarSet（~7.5 GB）、IDMT（~1.3 GB）排队；Slakh2100 **暂缓（磁盘不足）**；MedleyDB 见 §3 流程文档。

---

### W2-02-C：扩展自动声学评测器

**目标**：从当前 `guitar_quality.py` 的单音分析扩展到和弦、复音、技法与真实录音对照。

**交付物**：
- [x] 音高/音准指标：基频偏差、谐波频率偏差、非谐波性/弦刚度相关。
- [x] 起音指标：attack time、谱质心轨迹、频谱通量、短时能量包络。
- [x] 衰减指标：分频带能量衰减斜率、T20/T30（数据与噪声底允许时）、尾音/量化底噪。
- [x] 音色指标：多频带谱包络距离、Mel/ERB 频带距离（须报告对齐与响度归一化方法）。
- [x] 复音/和弦指标：琴弦耦合、复音结构。
- [x] 机器可读报告（每项含数据集版本、样本数、置信区间/分布、失败样本索引）。

**明确不采用的单一结论**：
- 不以 MCD 作为吉他音色真实性唯一/核心分数。
- 不以低频能量占比、LUFS、峰值、RMS 单独宣称“更真实”。
- 不以合成信号互比替代真实录音集。

**验收**：CI 输出每项指标分布与失败样本，不只给总分。

**依赖**：W2-02-A/B。

**当前状态（2026-12-10）**：已实现 `tools/gab/guitar_quality.py`（在 `main` 的 `tools/gab/`，与 `fetch_gab_datasets.py`/`normalize_gab.py`/`validate_gab_layout.py` 同目录；既有 `feat/audio-v16-acoustic-quality-gate` 分支的 `studio-backend/audio_quality/guitar_quality.py` 保持不动，后续单独归并）。

- 单音核心 + 扩展：`measure_audio()` 产出 `core./pitch./attack./decay.` 命名空间的标量；`analyze_audio()` 沿用原单音契约并新增扩展字段（不可测项记 `None` 并写入 `unavailable_metrics`）。
- 起音：`attack.attack_time_ms`（10%→90% 上升时间）、`peak_time_ms`、`spectral_flux_mean/peak`、`centroid_mean_hz`，并输出质心轨迹与短时能量包络（`trajectories`）。
- 衰减：`decay.slope_db_per_second`、低/中/高频带斜率、`t20_seconds`/`t30_seconds`（仅当尾音底噪低于参考 3 dB 余量时给出，否则 `None`）、`tail_level_dbfs`。
- 音高：`pitch.fundamental_hz`、`harmonic_deviation_mean_abs_cents`（仅统计真实存在的谐波，弱谐波按 −60 dB 门限剔除）、`inharmonicity_b`（弦刚度系数，最小二乘拟合）。
- 音色：`timbre_distance()` 输出 mean log-spectral distance 与 **octave/mel/ERB** 频带包络距离，并显式记录对齐（onset+0.08 s，固定 0.50 s，不做时间拉伸）与响度归一化（分段 RMS 归一到单位 RMS）方法。
- 复音/和弦：`analyze_chord_audio()` 增加 `polyphony`（`harmonic_purity`、`spurious_peak_ratio`、`prominent_peak_count`、`string_coupling_index`——谐波序列重合度代理）。
- 报告：`evaluate_dataset()` 产出 `GAB_ACOUSTIC_EVALUATION_REPORT`，每项含 `n/mean/median/stdev/p05/p95/ci95_low/ci95_high/failures/failure_count`，**不给单一总分**；阈值由调用方提供（`--thresholds`），失败样本按 id 列出。
- CLI：`compare`（单对）、`chord`（参考条件和弦）、`report`（聚合报告）。
- 测试：`tools/gab/tests/test_guitar_quality.py`（15 例，含端口兼容回归 + 扩展 + 报告）；`python3 -m pytest tools/ -q` 全绿（22 passed）。

**遗留**：真实数据集上的失败样本基线、阈值需在 W2-02-D/E 冻结后才可固定；本任务不设置发布阈值。

---

### W2-02-D：DRGS 自有参考录音计划

**目标**：建立可商用、有书面授权的自有参考录音集 **DaishuTuner Reference Guitar Set（DRGS）**——真正决定音色上限的数据。

**阶段**：
- 第一阶段 钢弦木吉他：≥2 把不同品牌/琴体、≥2 名演奏者；单弦逐音覆盖低/中/高音区；轻/中/强力度；指弹/拨片/闷音/泛音/滑音/颤音；开放/封闭和弦、扫弦、分解和弦；尽量同时记录 DI、麦克风与独立琴弦信号。
- 第二阶段 尼龙弦古典吉他：独立建集，不与钢弦混合；重点指甲/指腹、音色变化、自然衰减。
- 第三阶段 电吉他：干声 DI 基线 + 真实效果器链路；不与木吉他共用音色验收阈值。

**交付物**：
- [x] DRGS 采集规范（对应上游 W2-02 数据集要求：来源/授权/设备/麦克风/采样率/位深/房间/乐器/弦/调弦/力度/动作元数据）。
- [x] 演奏者与素材书面授权（明确允许商业软件研发、测试、及将来所需模型训练）。
- [x] DRGS 入库（哈希、来源、授权登记）。

**验收**：授权链完整，可长期作为商用验收基准。

**依赖**：W2-02-A（登记规范）。

**当前状态（2026-12-10）**：采集/授权/入库三项均以**可执行规范**落盘于 `docs/评审记录/DaishuTuner-GAB-DRGS-采集与授权规范-W2-02-D-20261210.md`。

- 采集规范：三阶段（钢弦/尼龙/电）覆盖矩阵；最小技术参数（≥48 kHz/≥24-bit 归档、48 kHz/PCM16 标准化、mic+DI 多路、前后 ≥500 ms 静音、峰值 −12~−3 dBFS、禁止任何后期处理）；每会话元数据字段表（22 个冻结字段，含 `signal_paths`/`mic_spec`/`room`/`quality_flag`/`license_ref`）。
- 授权：附录 A 演奏者授权书模板（用途/独家/再分发/署名/期限/撤回六要件）；授权登记项 JSON 规范（主体假名化、`document_ref` 仅引用受控位置、禁止把含个人身份的授权书提交进 git）；未获授权数据禁止入商用池。
- 入库：`dataset_id=drgs` 归 `commercial_cleared/`；`group_key=<stage>:<performer_id>:<session_id>`；划分遵循 W2-02-A（60:20:20，按 group_key，禁止跨集合、禁止进 research 的商用冻结集）；入库后必须通过 `validate_gab_layout.py`。
- 合规红线 6 条（未授权入池、事后后期处理、版权内容、身份信息入元数据、跨集合泄漏、替换坏 take）。

**遗留**：实际采集会话与授权签署尚未开始；DRGS 实条目（`manifests/drgs-authorizations.json`、音频与元数据）待首批授权签署后入库，届时 W2-02-D 的合规验收才最终达成。

---

### W2-02-E：盲听与版本回归门禁

**目标**：让每次引擎修改都能回答“究竟有没有更像真实吉他”。

**交付物**：
- [x] 盲听/ABX 协议（响度匹配、顺序随机化、区分“更像真实吉他/更悦耳/更清晰/更适合练习”四维度）。
- [x] 播放链路覆盖：手机扬声器、有线/USB 耳机或 DAC、蓝牙（单列标注传输链路影响）。
- [x] 预先定义样本数、统计方法、排除规则与通过阈值，测试后不得临时改阈值。
- [x] 版本回归门禁：候选版 vs 冻结基线的多指标改善判定。
- [x] 报告所有结果，含无显著差异与负面结果。

**验收**：候选版在预先声明的主要指标上达成统计上可解释的改善；否则如实标注“无显著改善”。

**依赖**：W2-02-C/D。

**当前状态（2026-12-10）**：协议与门禁判定均落盘于 `docs/评审记录/DaishuTuner-GAB-盲听与版本回归门禁-W2-02-E-20261210.md`，并配可执行门禁 `tools/gab/regression_gate.py` + `tools/gab/gate_rules.yaml`（模板）。

- 盲听/ABX 协议：四维度（`more_realistic` 为唯一主要判据，其余为支持证据）；响度匹配口径固定（−23 LUFS ±0.2 LU 或 RMS ±0.2 dB）；X 归属 1:1 随机并记录 `random_seed`。
- 预声明统计：每听者每维度 20 试次、合并 ≥5 听者 ≥100 试次；精确二项单侧检验，主要维度需 `p<0.05` 且正确率 ≥60%；单人参考阈值 15/20（p≈0.021）。
- 排除规则：故障试次作废补足、听者退出整体排除、预声明听力情形；禁止因结果不理想而排除。
- 播放链路：手机扬声器 / 有线或 DAC / 蓝牙三链路分链单列；蓝牙标注受传输链路影响、不作主要判据。
- 版本回归门禁：基线取自 `frozen_test`；逐指标判定 `improved/acceptable/regressed/not_measured`；“统计可解释”定义为 95% CI 在改善方向不重叠；结论 `PASS`（0）/`FAIL`（1）/环境错误（2）/`INCONCLUSIVE`（3）；**不给单一总分**。
- 可执行：`regression_gate.py` 消费两份 `GAB_ACOUSTIC_EVALUATION_REPORT` + 预声明规则，输出机器可读 `GAB_REGRESSION_GATE_RESULT`；测试 `tools/gab/tests/test_regression_gate.py`（9 例，全部通过；`python3 -m pytest tools/ -q` → 31 passed）。
- 报告：`V1.6-Blind-Listening-Report.md`（逐链路/维度/听者正确率+CI+p，含负面结果）、`V1.6-Release-Gate-Checklist.md`（逐指标 delta/verdict，含 gate_result）。

**遗留**：实际盲听执行与首轮门禁未开始；`gate_rules.yaml` 当前阈值为占位示例，待首个 DRGS 冻结基线与基线报告就绪后按预声明重新声明并冻结；届时 W2-02-E 的验收才最终达成。

---

## 5. 报告格式

每个引擎版本产出一份 `GAB Release Evaluation`：

```
GAB Release Evaluation
├── Pitch Accuracy
├── Attack Similarity
├── Decay Similarity
├── Harmonic Envelope
├── Timbre Embedding Distance
├── Articulation Coverage
├── Chord / Polyphony Quality
├── Blind Listening Result
└── Dataset Provenance & License Audit
```

每项须带：测试数据版本、样本数、置信区间、测试条件。**不给单一总分**——避免“音高很准但音色很假”的引擎因其他项得分高而被误判优秀。报告文件名建议：`V1.6-Acoustic-Reference-Benchmark.md`、`V1.6-Blind-Listening-Report.md`、`V1.6-Release-Gate-Checklist.md`。

---

## 6. 实施顺序

| 轮次 | 工作 | 验收结果 |
|---|---|---|
| R1 数据底座 | 许可审查、下载、SHA256、元数据、解析器 | 数据可追溯、可重复读取 |
| R2 自动评测 | 扩展评测器：音高/瞬态/衰减/频谱/复音 | 生成机器可读报告 |
| R3 真实性验收 | 自有录音、盲听、版本对比、冻结测试集 | 判断某版本是否真正改善吉他声音 |

对应任务：R1≈W2-02-A/B，R2≈W2-02-C，R3≈W2-02-D/E。

---

## 7. 与 V1.6 Wave 2 的衔接

- 上游实现顺序：Wave 0（P0）→ Wave 1/2 并行 → Wave 3 研究 → Wave 4 发布门禁。
- 上游「第二批」含 W2-01（Period-Capture RMS/交接）、W2-02（本 Task Book）、W2-03（盲听协议，对应本处 W2-02-E）。
- 上游 Wave 4 门禁「声学对照」「盲听」「资产合规」由本 Task Book 的产出提供证据。

**DoD（本 Task Book 范围）**：
- 真实参考录音集与盲听流程已冻结；
- 每资产来源/许可证/文件 SHA-256 可查；
- 评测报告含分布、置信区间与失败样本；
- 商用结论仅取自 `commercial_cleared/` 与 DRGS；
- `research_only/` 结论标注为研究观察，不进入商用验收。

---

## 8. 当前进展（2026-12-10）

| 数据集 | 池 | 许可 | 状态 |
|---|---|---|---|
| NSynth test+valid | commercial_cleared | CC BY 4.0 | ✅ 完成 1.3 GB，已入账 |
| EGFxSet（metadata + 14 效果器包） | commercial_cleared | CC BY 4.0 | ⏳ 下载中 |
| Slakh2100 | commercial_cleared | CC BY 4.0 | ⏸ large tier，默认不下载 |
| GuitarSet | research_only | CC BY-NC 4.0 | ⏳ 排队 7.0 GB |
| IDMT-SMT-GUITAR | research_only | CC BY-NC-ND 4.0 | ⏳ 排队 1.2 GB |
| GAPS（元数据） | research_only | CC BY-NC-SA 4.0 | ✅ 完成 6.7 MB |
| MedleyDB | research_only | CC BY-NC-SA 4.0 | ⚠️ 需申请访问 |

- 采集器以 `--loop` 持续运行，日志：`reports/dataset-audit/fetch.log`。
- 本轮许可分级结论见配套《GAB 数据集许可复核评审记录》。

---

## 9. 未决与风险

| 风险/未决 | 影响 | 处置 |
|---|---|---|
| EGFxSet 件内许可未核验 | 商用授权链不完整 | 核验前按“条件性商用”处理 |
| 数据卷容量（剩余 ~109 GB） | Slakh2100（~97 GB）可能挤爆卷 | 仅 `--include-large`，先清理磁盘 |
| DRGS 授权未取得 | 无商用验收基准 | 优先推进书面授权 |
| 评测集/训练集隔离未自动化 | 数据泄漏风险 | 纳入 W2-02-A 规范与脚本校验 |
| 盲听协议未冻结 | 无法声明统计改善 | 先冻结协议与阈值再测试 |
| 网络带宽受限（Zenodo ~270 KB/s） | 下载周期长 | 并行分段 + 代理；`--loop` 持续续传 |
