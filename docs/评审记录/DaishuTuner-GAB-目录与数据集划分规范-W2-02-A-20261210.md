# DaishuTuner GAB 目录与数据集划分规范（W2-02-A）

- **版本**：v1.0
- **日期**：2026-12-10
- **仓库**：`rogerlzp/guitatuna`
- **性质**：**可执行规范（normative）**——本文件的规则由 `tools/gab/validate_gab_layout.py` 强制校验，违反即校验失败（非零退出码）
- **上游依据**：`docs/评审记录/DaishuTuner-GAB-数据与评测体系实施-TaskBook-20261210.md` W2-02-A
- **配套文档**：`docs/评审记录/DaishuTuner-GAB-数据集许可复核评审记录-20261210.md`
- **数据根**：`/Volumes/quantdata/guitatuna-data`（仓库外，可插拔卷）
- **执行器**：`tools/gab/validate_gab_layout.py`（校验）、`tools/gab/fetch_gab_datasets.py`（采集）、`tools/gab/normalize_gab.py`（标准化）

> 本规范的判定关键词：**必须（MUST）**、**禁止（MUST NOT）**、**应当（SHOULD）**。校验器只强制 MUST / MUST NOT 条款。

---

## 1. 目录拓扑（MUST）

数据根 `GAB_DATA_ROOT` 默认 `/Volumes/quantdata/guitatuna-data`，目录结构：

```
$GAB_DATA_ROOT/
├── commercial_cleared/        # 允许商用（CC BY / CC0）
│   └── <dataset_id>/          # 原始分发件（只读、不可变），直接存放
├── research_only/             # 仅研究（NC / ND / SA）
│   └── <dataset_id>/          # 原始分发件（只读、不可变）
├── manifests/
│   ├── datasets.json / datasets.yaml
│   ├── license-review.json / license-review.md
│   ├── files.sha256           # 原始件 SHA-256
│   ├── provenance.jsonl       # 逐文件来源/许可
│   ├── normalized.sha256      # 标准化件 SHA-256
│   └── frozen_test.lock       # 冻结测试集哈希锁
├── normalized/                # 标准化件（全局视图，按声道）
│   ├── mono/  stereo/  aligned/
├── benchmark/                 # 测试切片（按维度）
│   ├── pitch/ onset/ decay/ timbre/ articulation/ chord/ listening/
└── reports/
    ├── dataset-audit/ acoustic-regression/ listening-test/
```

**规则**：

- R1.1（MUST）`commercial_cleared/` 与 `research_only/` 必须同时存在且互不嵌套。
- R1.2（MUST）`<dataset_id>` 的取值必须来自 `manifests/datasets.json` 中声明的 `id`，禁止出现未登记目录。
- R1.3（MUST）原始分发件直接存放于 `<dataset_id>/`，不得被改写；标准化件一律产出到顶层 `normalized/`，禁止写回原始件目录。
- R1.4（MUST NOT）`research_only/` 下的任何文件不得出现在 `commercial_cleared/`、`benchmark/` 商用视图或任何商用报告中。

---

## 2. 文件命名规范（MUST）

### 2.1 原始件（raw）

- N2.1 原始件保留分发时的文件名，**不改名、不重编码**，直接存放于 `<pool>/<dataset_id>/`。
- N2.2 raw 文件名禁止包含空格与以下字符：`:`、`?`、`*`、`"`、`<`、`>`、`|`、`\`。如分发件含之，导入时用 `_` 替换并在 provenance 记录原名。

### 2.2 标准化件（normalized）

统一产出到顶层 `normalized/{mono|stereo|aligned}/`，命名为可重建标识：

```
normalized/<mono|stereo>/<dataset_id>__<source_relpath_sanitized>.wav
```

- `source_relpath_sanitized`：源文件相对 `<pool>/<dataset_id>/` 的路径，路径分隔符 `/` 替换为 `__`。
- N2.3（MUST）标准化件必须为 `.wav`，采样率 48000 Hz，位深 PCM16。
- N2.4（MUST）声道：源为单声道 → `normalized/mono/`；源为立体声 → `normalized/stereo/`；对齐多轨 → `normalized/aligned/`。立体声降混单声道须另存 `mono/` 并在清单标注 `downmix_from=stereo`。
- N2.5（MUST NOT）标准化过程不得改动画电平（不做响度归一化、不做峰值归一化）；响度匹配在评测阶段按 W2-02 规则单独应用。

### 2.3 测试切片（benchmark）

```
<dataset_id>__<group_key>__<index:05d>.wav
```

- N2.6（MUST）`index` 为定宽 5 位十进制，从 `00000` 起，同一 `(dataset_id, group_key)` 内连续递增。
- N2.7（MUST）切片边界须由切片定义（起止采样点）确定并记录于切片清单；禁止人工裁到“好听”的位置后再固定。

---

## 3. 切片规范（MUST）

- S3.1（MUST）每一切片必须登记：`slice_id`、`dataset_id`、`pool`、`group_key`、`dimension`（pitch/onset/decay/timbre/articulation/chord/listening 之一）、`source_relpath`、`start_s`、`end_s`、`sample_rate`、`peak_dbfs`、`rms_dbfs`、`file_sha256`。
- S3.2（MUST）切片长度：单音 ≥ 0.5 s 且覆盖完整起音 + 至少一段衰减；和弦/乐句按乐句边界切分，禁止跨乐句硬切。
- S3.3（SHOULD）切片应包含前置 50 ms 静音余量，便于起音对齐分析。
- S3.4（MUST）同一 `group_key` 的切片必须全部落在同一个划分集合内（见第 4 节）。

---

## 4. 训练 / 验证 / 冻结划分（MUST）

划分集合固定为三档：

| 划分 | 标识 | 用途 |
|---|---|---|
| 开发 / 调参 | `dev` | 允许反复用于调参 |
| 验证 | `validation` | 用于选型与早停，禁止用其结果反向调参到过拟合 |
| 冻结测试 | `frozen_test` | **只用于最终验收**，一经冻结禁止用于调参 |

### 4.1 分组键（group_key）

防止泄漏的关键单位是 `group_key`，其定义**按数据集**给定，必须是“同源不可分”的最小单位，优先级：

`performer/session > piece/song > instrument > take`

- G4.1（MUST）`group_key` 必须能唯一标识“同一演奏者的一次录音/同一作品”，使同源片段无法被拆散。
- G4.2（MUST）**同一 `group_key` 只能出现在 `dev` / `validation` / `frozen_test` 中的恰好一个**。校验器逐组校验，出现跨集合即失败。
- G4.3（MUST）划分按 `group_key` 整体分配，禁止先切片后随机打散。
- G4.4（MUST）`research_only` 数据不得进入任何商用结论所依赖的 `frozen_test`；如用于研究观察，须单列 `research` 划分并在报告标注。
- G4.5（SHOULD）划分比例目标：`dev:validation:frozen_test ≈ 60:20:20`（按 `group_key` 计数，非按切片计数）。

### 4.2 冻结与哈希锁

- F4.6（MUST）`frozen_test` 一经声明，其成员 `(slice_id, file_sha256)` 的排序哈希写入 `manifests/frozen_test.lock`。
- F4.7（MUST）校验器读取 `frozen_test.lock`：若当前 `frozen_test` 成员或内容哈希与锁不一致，校验失败（防止“看完结果再改测试集”）。
- F4.8（MUST NOT）在看 `frozen_test` 结果后调整任何引擎参数并用同一 `frozen_test` 自证；调整须用 `dev`/`validation`，最终验收须在**重新冻结**的新 `frozen_test` 或原锁未破的前提下进行。

### 4.3 划分声明文件

- 划分策略与成员声明文件：`tools/gab/gab_splits.yaml`（版本受控，随 PR 评审）。
- 结构见该文件头部注释。校验器默认读取此文件；`--splits` 可覆盖。

---

## 5. 可执行校验

```bash
# 校验目录拓扑 + 命名 + 划分完整性 + 冻结锁
python3 tools/gab/validate_gab_layout.py \
    --root /Volumes/quantdata/guitatuna-data \
    --splits tools/gab/gab_splits.yaml \
    --report /Volumes/quantdata/guitatuna-data/reports/dataset-audit/layout-audit.json

# 退出码：0 全部通过；1 存在违规；2 环境问题（根目录缺失等）
```

校验项与规范的对应：

| 校验项 | 对应条款 |
|---|---|
| 双池拓扑、数据集登记 | R1.1–R1.3 |
| 研究池不得进入商用视图 | R1.4 / G4.4 |
| 标准化件命名与格式声明 | N2.2–N2.4 |
| 切片命名与登记字段 | N2.6 / S3.1–S3.2 |
| 分组键跨集合泄漏 | G4.2–G4.3 |
| 划分比例告警 | G4.5 |
| 冻结测试哈希锁 | F4.6–F4.7 |

---

## 6. 版本与冻结策略

- 规范版本 `v1.0`；任何 MAY→MUST 的收紧视为小版本递增。
- `frozen_test` 的变更必须走独立 PR，并在报告记录：变更原因、旧锁、新锁、是否已用旧锁做过验收。
- 数据集版本升级（如 GuitarSet 换版）必须更新 `manifests/` 并重算 SHA-256，视为一次新的冻结事件。

---

## 7. 违规处置

| 违规级别 | 定义 | 处置 |
|---|---|---|
| BLOCKER | 跨池泄漏、冻结锁不一致、group_key 跨集合 | 立即停止评测，修复后重跑校验 |
| ERROR | 拓扑缺失、命名不合规、登记字段缺失 | 修复后方可产出报告 |
| WARN | 划分比例偏离目标 | 记录并在报告说明 |
