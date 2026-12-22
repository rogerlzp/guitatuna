# DaishuTuner GAB 数据集许可复核评审记录

- **版本**：v1.0
- **日期**：2026-12-10
- **仓库**：`rogerlzp/guitatuna`
- **适用子系统**：Guitar Acoustic Benchmark（GAB，W2-02）
- **数据根**：`/Volumes/quantdata/guitatuna-data`（仓库外，可插拔外部卷）
- **复核对象**：本轮纳入 GAB 的 7 个开源数据集
- **上游依据**：`docs/评审记录/DaishuTuner-Audio-V1.6-实时引擎与声学真实性整改-TaskBook-20261210.md` 第 6 节 W2-02
- **配套机器可读件**：`manifests/license-review.json`、`manifests/datasets.json`、`manifests/files.sha256`、`manifests/provenance.jsonl`
- **可执行采集器**：`tools/gab/fetch_gab_datasets.py`
- **状态**：复核完成；分级结论已落地为物理隔离的两个数据池

> 本记录是 GAB 数据集许可与商用可用性的**正式评审依据**。数据卷 `/Volumes/quantdata` 为可插拔外部卷，规范性以本仓库文档为准，数据卷内 `manifests/license-review.md` 为其镜像。

---

## 1. 复核范围与方法

本轮复核覆盖 GAB 计划纳入的 7 个数据集：NSynth、Slakh2100、EGFxSet、GuitarSet、IDMT-SMT-GUITAR、GAPS、MedleyDB。

复核方法与证据来源：

1. 以数据集**官方分发记录**（Zenodo record 元数据 API、项目主页）为准，核对许可字段与授权文本。
2. 核对**分发件**（文件体积、源 md5、是否需申请、是否仅含元数据）。
3. 区分**代码许可**与**数据/音频许可**——不把仓库级或代码级许可标签套用到音频素材。
4. 以“**是否允许商业产品研发/训练/发布/基准宣传**”为分级唯一标准，而非是否“可下载”。
5. 全部结论与源字段在 `manifests/` 留痕，可复算。

**复核日期锚点**：2026-12-10。许可条款可能变更，见第 6 节复核触发条件。

---

## 2. 分级原则与两个数据池

DaishuTuner 为商业产品，数据按商用可用性物理隔离为两池：

| 数据池 | 判定 | 允许用途 | 禁止用途 |
|---|---|---|---|
| `commercial_cleared/` | 许可明确允许商用（CC BY / CC0 等） | 商业研发、模型训练、产品交付、基准宣传（需署名） | 超出署名/再分发条件的用途 |
| `research_only/` | NC / ND / SA / 授权不明 | 明确允许的非商业研究 | 商业训练、交付、发布、商用基准宣传 |

**红线**：

- NC / ND / SA 数据**不得**进入 `commercial_cleared/`。
- 数据池之间不得做无记录的交叉拷贝；任何跨池移动必须留痕并更新本记录。
- 商用池内资产须可追溯到单文件来源、许可与 SHA-256。
- 评测报告必须标明所用数据的授权类别。

---

## 3. 逐数据集复核结论

| 数据集 | 分发来源 | 声明许可 | 数据池 | 商用 | 复核依据 | 条件/备注 |
|---|---|---|---|---|---|---|
| NSynth | magenta.tensorflow.org | CC BY 4.0 | commercial_cleared | ✅ | 官方数据集页与分发件 | 非吉他专用；仅作辅助音色/音高源 |
| Slakh2100 | Zenodo 4599666 / slakh.com | CC BY 4.0 | commercial_cleared | ✅ | Zenodo 记录元数据 | 采样音源合成，**非真实吉他音色基准**；单文件 ~97 GB，large tier |
| EGFxSet | Zenodo 7044411 / egfxset.github.io | CC BY 4.0 | commercial_cleared | ⚠️ 条件性 | Zenodo 记录 + 主页 “full open-access rights” | **须先核验分发包内 `LICENSE` 文本**再定商用 |
| GuitarSet | Zenodo 1302060 / guitarset.weebly.com | CC BY-NC 4.0 | research_only | ❌ | Zenodo 记录元数据 | 仅研究；不得作为商用验收无条件依据 |
| IDMT-SMT-GUITAR | Zenodo 7544110 / idmt.fraunhofer.de | CC BY-NC-ND 4.0 | research_only | ❌ | Zenodo 记录元数据 | 非商业 + 禁衍生；不得用于商业模型训练 |
| GAPS | Zenodo 17152440（仅元数据）/ HF `xavriley/GAPS` | CC BY-NC-SA 4.0 | research_only | ❌ | 项目官方条款 | HF 数据卡标 MIT **仅指代码**；音频受官方非商业条款约束 |
| MedleyDB | medleydb.weebly.com | CC BY-NC-SA 4.0 | research_only | ❌ | 官方站点 | 非商业；**需申请访问**，第二批 |

### 3.1 明细与判定说明

**NSynth（CC BY 4.0 → commercial_cleared）**
大规模单音数据，含音高/音色/包络标签。并非吉他专用，用法限定为辅助音色嵌入、包络分析与预训练，**不得**作为“吉他音色真实性”基准。可商用，需保留署名与来源记录。

**Slakh2100（CC BY 4.0 → commercial_cleared，large tier）**
2,100 首多轨合成音乐，适合评测混音场景下的吉他声部检测/音符分离。它是采样音源合成的音乐，**不是真实吉他音色参考**。单文件约 97.2 GB，当前数据卷剩余空间约 109 GB，默认不自动下载，需 `--include-large` 显式放开并先确认磁盘余量。

**EGFxSet（CC BY 4.0 → commercial_cleared，条件性）**
8,970 段真实电吉他与真实硬件效果器录音。Zenodo 记录标 CC BY 4.0、主页称开放获取，但**商用纳入前必须核验分发包内 `LICENSE` 文本与授权范围**。在核验完成前，其状态标记为“条件性商用”，采集脚本已置 `verify_license_inside_package` 标志。

**GuitarSet（CC BY-NC 4.0 → research_only）**
真实原声吉他，含音高轨迹、弦/品、和弦、六通道拾音。非商业限制，即使“仅内部评测”也不能自动视为可商用；是否允许特定商业研发用途**须依据授权文本或提供方确认**。

**IDMT-SMT-GUITAR（CC BY-NC-ND 4.0 → research_only）**
含指弹、拨片、闷音、滑音、推弦、颤音、泛音、死音等演奏技法。**非商业 + 禁止衍生**，两条限制叠加，最严格。隔离使用，绝不进入商业模型训练或衍生数据。

**GAPS（CC BY-NC-SA 4.0 → research_only）**
古典吉他演奏 + 音符级 MIDI 对齐。Zenodo 记录仅托管元数据/MIDI，音频需按官方条款另行获取。**关键陷阱**：HF 数据卡显示 MIT，但该 MIT **只覆盖代码**，音频素材受官方“仅限非商业研究、不得向第三方分发”约束——不得据此认定音频可商用。

**MedleyDB（CC BY-NC-SA 4.0 → research_only，需申请）**
真实多轨音乐，含部分乐器 stem，作为后续混音场景测试。非商业；完整数据需官方申请访问，授予条款与日期须记入 `provenance.jsonl` 后方可使用。

---

## 4. 关键发现与风险

1. **代码/元数据/音频许可分离**：GAPS 的 HF `MIT` 标签不能套用到音频。凡“仓库有许可标签”不等于“音频可商用”，一律以音频素材自身的授权文本为准。
2. **“Open / 可下载” ≠ “可商用”**：GuitarSet、IDMT、GAPS、MedleyDB 均可公开下载，但受 NC/ND/SA 限制。
3. **“仅内部评测”不豁免 NC**：NC 限制不因使用场景为内部而自动失效；商用用途需授权文本或提供方确认。
4. **条件性商用资产**：EGFxSet 需件内许可复核，未复核前不得作为商用训练的确定性授权依据。
5. **数据卷可插拔**：正式记录以本仓库文档为准；数据卷镜像仅供就地查阅。
6. **禁止“测试集调参后自证”**：固定 `FROZEN_TEST`，调参只用 `DEV`/`VALIDATION`；NC 数据不得悄悄流入商用池，评测报告须标注数据授权类别。

---

## 5. 数据池隔离落地

数据根 `/Volumes/quantdata/guitatuna-data/` 目录约定：

```
guitatuna-data/
├── commercial_cleared/    # 允许商用（NSynth、Slakh2100、EGFxSet）
├── research_only/         # 仅研究（GuitarSet、IDMT、GAPS、MedleyDB）
├── manifests/             # datasets / license-review / files.sha256 / provenance
├── normalized/            # 由原始件可重建的标准化件（mono/stereo/aligned）
├── benchmark/             # pitch/onset/decay/timbre/articulation/chord/listening
└── reports/               # dataset-audit / acoustic-regression / listening-test
```

**原始文件只读**：不覆盖、不重编码；标准化件由脚本按固定参数从原件重建。

---

## 6. 复核触发条件

出现以下任一情况须重新复核并更新本记录：

1. 数据提供方发布新版本或变更许可条款。
2. 拟将 `research_only/` 数据用于任何商业用途。
3. EGFxSet 件内许可文本核验完成或被拒。
4. 新增未列入本轮的数据集。
5. 产品商业化范围或数据使用方式发生实质变化。

---

## 7. 证据链（可复算）

| 证据 | 位置 |
|---|---|
| 数据集目录与许可分级 | `manifests/datasets.json` / `datasets.yaml` |
| 许可复核机器可读表 | `manifests/license-review.json` |
| 本地文件 SHA-256 | `manifests/files.sha256` |
| 逐文件来源/许可/校验溯源 | `manifests/provenance.jsonl` |
| 采集与校验脚本 | `tools/gab/fetch_gab_datasets.py` |

采集脚本对每个文件执行：源 md5 校验（源提供时）+ 本地 SHA-256 计算 + provenance 记录；完成即落盘，可断点续传与幂等重跑。

---

## 8. 未决项

| 项 | 说明 | 处置 |
|---|---|---|
| EGFxSet 件内许可 | 分发包 `LICENSE` 文本未逐一核验 | 核验前标记“条件性商用” |
| MedleyDB 访问申请 | 需官方申请 | 第二批，授予条款记入 provenance |
| GAPS 音频获取 | Zenodo 仅元数据 | 按官方条款另行获取，仅研究池 |
| Slakh2100 下载 | ~97 GB，接近数据卷容量 | 仅 `--include-large`，先确认磁盘 |

---

## 9. 签核

- 复核人：GAB 数据治理（自动采集 + 人工复核）
- 复核日期：2026-12-10
- 结论：**分级完成，两池隔离生效**。`commercial_cleared/` 可用于商用研发与训练（EGFxSet 待件内许可复核）；`research_only/` 仅限非商业研究，禁止进入商业训练、交付、发布或商用基准宣传。

> 本记录不构成任何数据集条款的法律解释；商用使用前如存疑，须以数据提供方授权文本或书面确认为准。
