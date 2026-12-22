# DaishuTuner GAB 盲听与版本回归门禁规范（W2-02-E）

- **版本**：v1.0
- **日期**：2026-12-10
- **仓库**：`rogerlzp/guitatuna`
- **性质**：**可执行规范（normative）**——盲听协议与回归门禁判定以本文档为准；关键词 **必须（MUST）** / **禁止（MUST NOT）** / **应当（SHOULD）**
- **上游依据**：`docs/评审记录/DaishuTuner-GAB-数据与评测体系实施-TaskBook-20261210.md` W2-02-E（对应上游 W2-03）
- **配套文档**：
  - `docs/评审记录/DaishuTuner-GAB-目录与数据集划分规范-W2-02-A-20261210.md`（冻结测试哈希锁）
  - `docs/评审记录/DaishuTuner-GAB-DRGS-采集与授权规范-W2-02-D-20261210.md`（自有参考录音，冻结基线来源）
- **执行器**：
  - `tools/gab/guitar_quality.py`（产出 `GAB_ACOUSTIC_EVALUATION_REPORT`，W2-02-C）
  - `tools/gab/regression_gate.py`（消费候选/基线报告，按本规范判定，W2-02-E）
  - 规则模板：`tools/gab/gate_rules.yaml`
- **数据根**：`/Volumes/quantdata/guitatuna-data`（仓库外，可插拔卷）

> 本规范回答一个问题：**每次引擎修改，究竟有没有让吉他声音更像真实吉他。** 为防止“看完结果再改标准”，所有样本量、统计方法、排除规则与通过阈值**必须在测试开始前声明并冻结**，测试开始后**禁止**修改。

---

## 0. 三条不可违背的原则

- P0.1（MUST）**阈值预声明**：样本量、统计方法、排除规则、通过阈值在 `gate_rules.yaml` 与盲听预声明表中声明并冻结；测试开始后修改即作废本轮结果。
- P0.2（MUST）**不给单一总分**：无论自动评测还是盲听，均按维度分别报告；禁止把多个指标压成一个“总分”来决定通过与否。
- P0.3（MUST）**报告所有结果**：必须报告无显著差异与负面结果，禁止只报正面结论（选择性报告）。

---

## 1. 盲听 / ABX 协议

### 1.1 试听维度（L1.1 MUST）

每个测试样本按四个维度分别评判，四维独立记录、独立统计：

| 维度 | 标识 | 角色 | 问题（对听者） |
|---|---|---|---|
| 更像真实吉他 | `more_realistic` | **主要判据** | 哪一个更像真实的原声吉他？ |
| 更悦耳 | `more_pleasant` | 支持证据 | 哪一个更好听？ |
| 更清晰 | `more_clear` | 支持证据 | 哪一个更清晰、层次更分明？ |
| 更适合练习 | `more_practice_fit` | 支持证据 | 哪一个更适合日常练习使用？ |

- L1.2（MUST）`more_realistic` 为**唯一主要判据**，其结果决定本维度通过与否；其余三维为支持证据，只报告不单独否决。
- L1.3（MUST）四个维度须分轮次单独进行；禁止在同一试次里同时问多个维度（避免污染）。

### 1.2 响度匹配（L1.4 MUST）

- L1.4（MUST）盲测前对所有 A/B/X 样本做**响度匹配**，口径二选一并全程固定：`-23 LUFS ±0.2 LU`（集成响度）或 `RMS ±0.2 dB`。
- L1.5（MUST）匹配方法与实测差异须记录在盲听报告；**禁止**在试听中让听者自行调音量来补偿。
- L1.6（MUST）匹配只作用于试听副本，**禁止**回写源资产（与 W2-02-A N2.5 一致）。

### 1.3 盲法与随机化（L1.7 MUST）

- L1.7（MUST）采用 **ABX** 设计：A、B 固定为「冻结基线」与「候选版」，X 随机取自 A 或 B，听者只判断 X 与 A/B 中哪一个相同/更好。
- L1.8（MUST）X 归属按 **1:1** 随机，由脚本生成并记录 `random_seed`；禁止人为安排顺序。
- L1.9（MUST）试次中禁止出现可泄露答案的元信息（文件名、时长差、明显电平差、UI 提示）。
- L1.10（SHOULD）同一听者在不同维度、不同样本间打散顺序，避免连续同源样本。

### 1.4 样本量与设计（预声明，L1.11 MUST）

| 项 | 预声明值 | 说明 |
|---|---|---|
| 每位听者每维度试次 | **20** | 二项试验单位 |
| 最少有效听者数 | **5** | 合并统计需 ≥5 人 × 20 试次 = 100 试次 |
| 测试材料 | DRGS 冻结子集 + `commercial_cleared/` 冻结切片 | 见 W2-02-A/W2-02-D |
| 每样本条件 | 覆盖单音/和弦、轻/中/强力度、指弹/拨片/闷音 | 与 W2-02-C 指标条件对齐 |

### 1.5 统计方法与通过阈值（预声明，L1.12 MUST）

- L1.12（MUST）采用**精确二项检验**（exact binomial，单侧），零假设 `正确率 = 0.5`。
- L1.13（MUST）**主要维度判定**：合并 ≥5 名听者、≥100 试次后，需同时满足
  - 显著性：`p < 0.05`（单侧精确二项），且
  - 效应量：合并正确率 **≥ 60%**。
  两者同时满足判为「显著更像真实吉他」；否则判为「无显著改善」。
- L1.14（MUST）给定 `n = 20` 时，单人通过阈值为 **正确 ≥ 15/20**（精确二项单侧 `p ≈ 0.021`，见附录 C）；该阈值仅作单人参考，最终以合并统计为准。
- L1.15（MUST）支持维度只报告正确率、样本数与 95% 置信区间，不设否决阈值。
- L1.16（MUST）**禁止**在事后更换统计方法（如改 t 检验、改单/双侧）来“凑显著”。

### 1.6 排除规则（预声明，L1.17 MUST）

以下情形允许排除，且必须在测试前声明、测试后据实记录：

- L1.18（MUST）设备故障、音频未播放完整的试次 → 作废并**补足**到预声明数量。
- L1.19（MUST）听者中途退出 → 该听者**整体排除**，禁止部分保留其试次。
- L1.20（MUST）事先声明的听力医疗状况 → 若声明，按预声明处理（排除或单列）。
- L1.21（MUST NOT）禁止因“结果不理想”而排除任何听者或试次；所有排除须有客观依据（故障/退出/预声明）。

### 1.7 播放链路覆盖（L1.22 MUST）

同一批样本必须在下列链路分别完成盲听，**分链单列报告**：

| 链路 | 标识 | 是否作主要判据 |
|---|---|---|
| 手机扬声器 | `phone_speaker` | 是（独立报告） |
| 有线/USB 耳机或 DAC | `wired_headphone_dac` | 是（独立报告） |
| 蓝牙 | `bluetooth` | **否**，单列并标注传输链路影响（编解码延迟/频响削顶） |

- L1.23（MUST）蓝牙链路结果须显式标注“受传输链路影响”，不得单独用于宣布通过。
- L1.24（SHOULD）各链路使用同一批已响度匹配的试听副本，链路间仅更换播放设备。

### 1.8 流程与记录（L1.25 MUST）

流程：冻结样本 → 生成响度匹配副本 → 生成 ABX 试次与 `random_seed` → 逐链路/逐维度收集作答 → 计算统计 → 出报告。

- L1.25（MUST）记录：听者匿名 ID、链路、维度、每试次结果、时间戳、`random_seed`、匹配增益。
- L1.26（MUST）原始作答数据与统计脚本一并归档到 `reports/listening-test/`，可复算。

---

## 2. 版本回归门禁

### 2.1 基线与候选（G2.1 MUST）

- G2.1（MUST）**基线**必须来自 `frozen_test`（W2-02-A F4.6 冻结锁）的 `GAB_ACOUSTIC_EVALUATION_REPORT`；候选版为同一冻结测试集上产出的新报告。
- G2.2（MUST）基线与候选报告必须声明同一 `dataset_version`；不一致即门禁环境错误（退出码 2）。
- G2.3（MUST）基线报告一经用于验收，其 `frozen_test.lock` 不得变动；如需变动须走 W2-02-A 第 6 节的重冻结流程。

### 2.2 指标、方向与阈值（预声明，G2.4 MUST）

门禁规则写在 `tools/gab/gate_rules.yaml`（版本受控），每指标声明：

| 字段 | 含义 |
|---|---|
| `metric` | 与 `GAB_ACOUSTIC_EVALUATION_REPORT` 的键一致（如 `pitch.fundamental_error_cents`） |
| `direction` | `up`=越高越好；`down`=越低越好 |
| `min_improvement` | 相对基线均值**至少要改善**的量（0 表示只要没变差即可） |
| `max_regression` | 允许的**最大恶化**量，超过即判回归 |
| `role` | `primary`=主要判据；`secondary`=非回归检查 |

- G2.4（MUST）`role: primary` 的指标在测试开始前声明并冻结，测试开始后**禁止**增删或改阈值。
- G2.5（MUST）`role: secondary` 指标只做非回归检查（不得出现超 `max_regression` 的恶化）。

### 2.3 逐指标判定（G2.6 MUST）

设 `delta = 候选均值 − 基线均值`，`improvement = delta`（`direction=up`）或 `−delta`（`direction=down`）：

| 判定 | 条件 |
|---|---|
| `improved` | `improvement ≥ min_improvement` |
| `acceptable` | `−max_regression ≤ improvement < min_improvement` |
| `regressed` | `improvement < −max_regression` |

- G2.7（MUST）**统计可解释**定义为：候选 95% CI 与基线 95% CI 在改善方向上**不重叠**。`improved` 且统计可解释才计入“显著改善”。
- G2.8（MUST）未测得的指标（`n=0` 或 `unavailable`）须显式标记为 `not_measured`，不得静默当作通过。

### 2.4 门禁结论（G2.9 MUST）

| 结论 | 条件 | 退出码 |
|---|---|---|
| `FAIL` | 任一指标 `regressed` | 1 |
| `PASS` | 无 `regressed`，且所有 `primary` 指标均 `improved` 且统计可解释 | 0 |
| `INCONCLUSIVE` | 无 `regressed`，但 primary 未全部“显著改善”（含无显著差异） | 3 |
| 环境错误 | 报告缺失/格式不符/`dataset_version` 不一致 | 2 |

- G2.10（MUST）`INCONCLUSIVE` 在报告中必须如实写明“**无显著改善**”，禁止措辞为“改善不显著但可用”。
- G2.11（MUST）门禁结论不替代盲听结论：两者都通过才算该版本在“真实性”维度通过；任一未通过须记录原因。

### 2.5 可执行（G2.12 MUST）

```bash
python3 tools/gab/regression_gate.py \
    --baseline  reports/acoustic-regression/baseline.json \
    --candidate reports/acoustic-regression/candidate.json \
    --rules     tools/gab/gate_rules.yaml \
    --out       reports/acoustic-regression/gate-result.json
# 退出码：0 PASS；1 FAIL；2 环境错误；3 INCONCLUSIVE
```

- G2.12（MUST）门禁结果为机器可读 JSON：逐指标 `improvement/delta/verdict/significant`，以及总 `gate_result`；**不含单一总分**。
- G2.13（MUST）`gate_rules.yaml` 的每次修改视为一次新门禁轮次，须在报告中记录改动与原因（与 W2-02-A 冻结策略同源）。

---

## 3. 报告格式（含负面结果）

每个候选版本产出一份 `GAB Release Evaluation`，盲听与门禁分文件：

- `V1.6-Blind-Listening-Report.md`：逐链路、逐维度、逐听者的正确率 + 样本数 + 95% CI + 精确二项 `p` 值；**必须包含无显著差异与负面结果**。
- `V1.6-Release-Gate-Checklist.md`：逐指标 `baseline/candidate/delta/verdict/significant`，以及 `gate_result`（PASS/FAIL/INCONCLUSIVE）。
- `V1.6-Acoustic-Reference-Benchmark.md`：W2-02-C 的分布报告（数据版本、样本数、置信区间、失败样本）。

- R3.1（MUST）三份报告均须标注：数据集版本、样本数、测试条件、执行日期、执行人（匿名 ID）。
- R3.2（MUST）报告须附 `frozen_test.lock` 摘要（旧锁/新锁）与 `gate_rules.yaml` 版本，可复算。
- R3.3（MUST）若结论为 `INCONCLUSIVE` 或盲听未达显著，报告标题与摘要中不得出现“提升/更真实”等正面断言。

---

## 4. 合规与红线（BLOCKER）

1. 测试开始后修改阈值、样本量、统计方法或排除规则。
2. 用 `research_only/` 数据支撑商用盲听/门禁结论（须取自 `commercial_cleared/` 与 DRGS）。
3. 只报告正面结果，隐藏无显著差异或负面结果。
4. 用单一总分决定版本是否通过。
5. 冻结测试集在“看结果”后被改动而未重冻结。
6. 蓝牙链路单独用于宣布通过。

---

## 5. 状态与后续

| 交付物 | 状态 |
|---|---|
| 盲听/ABX 协议（响度匹配、随机化、四维度、样本量、统计、排除、播放链路） | ✅ 完成（规范冻结，见第 1 节） |
| 版本回归门禁规范（基线/指标/判定/结论） | ✅ 完成（规范冻结，见第 2 节） |
| 可执行门禁 `tools/gab/regression_gate.py` + `gate_rules.yaml` | ✅ 完成 |
| 预声明清单（附录 C） | ✅ 完成（模板） |
| 实际盲听执行 | ⬜ 未开始（待 DRGS 冻结子集就绪） |
| 冻结基线报告与 `gate_rules.yaml` 实值 | ⬜ 未开始（待首批 W2-02-C 报告） |

**验收门槛（TaskBook W2-02-E）**：候选版在预先声明的主要指标上达成统计上可解释的改善；否则如实标注“无显著改善”。当前协议与门禁判定已冻结并可执行；实际盲听与首轮门禁在 DRGS 冻结子集与基线报告就绪后达成。

---

## 附录 A：`gate_rules.yaml` 字段与示例

```yaml
version: 1
# 预先声明的门禁规则；测试后禁止修改（改动须走独立 PR 并记录）。
baseline:
  require_same_dataset_version: true
policy:
  # 主要判据：必须全部达成“改善”
  primary:
    - metric: pitch.fundamental_error_cents
      direction: down
      min_improvement: 0.0
      max_regression: 2.0
    - metric: decay.slope_db_per_second
      direction: up
      min_improvement: 0.0
      max_regression: 0.5
  # 次要：仅非回归
  secondary:
    - metric: timbre.octave_band_mean_abs_delta_db
      direction: down
      min_improvement: 0.0
      max_regression: 0.5
    - metric: attack.attack_time_ms
      direction: down
      min_improvement: 0.0
      max_regression: 3.0
```

指标键须与 `tools/gab/guitar_quality.py` 的报告键一致（含 `pitch.`/`attack.`/`decay.`/`timbre.` 前缀）。

---

## 附录 B：盲听结果表模板

| 链路 | 维度 | 听者数 | 试次 | 正确数 | 正确率 | 95% CI | 精确二项 p | 结论 |
|---|---|---|---|---|---|---|---|---|
| phone_speaker | more_realistic | 5 | 100 |  |  |  |  |  |
| phone_speaker | more_pleasant | 5 | 100 |  |  |  |  |  |
| wired_headphone_dac | more_realistic | 5 | 100 |  |  |  |  |  |
| bluetooth | more_realistic | 5 | 100 |  |  |  | （受链路影响，单列） |  |

---

## 附录 C：预声明清单（测试前须逐项确认并冻结）

- [ ] 数据：DRGS 冻结子集 + `commercial_cleared/` 冻结切片，版本号已固定
- [ ] 响度匹配口径（LUFS 或 RMS）与容差已固定
- [ ] `random_seed` 已生成并记录
- [ ] 每听者每维度试次 = 20；最少听者 = 5
- [ ] 主要维度 = `more_realistic`；通过阈值 = `p<0.05` 且正确率 ≥ 60%
- [ ] 单人参考阈值 = 15/20（n=20 单侧 p≈0.021）
- [ ] 排除规则已声明（故障补足 / 退出整体排除 / 预声明听力情形）
- [ ] 播放链路 = 手机扬声器 + 有线/DAC + 蓝牙（蓝牙单列）
- [ ] `gate_rules.yaml` 的 primary/secondary 指标与阈值已冻结
- [ ] 门禁结论口径（PASS/FAIL/INCONCLUSIVE）与退出码已确认
