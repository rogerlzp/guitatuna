# DaishuTuner GAB — MedleyDB 申请获取流程

- **版本**：v1.0
- **日期**：2026-12-10
- **对应任务**：W2-02-B「开源数据集下载与导入工具」收尾项
- **关联文档**：
  - [数据集许可复核评审记录](DaishuTuner-GAB-数据集许可复核评审记录-20261210.md)
  - [目录与数据集划分规范 W2-02-A](DaishuTuner-GAB-目录与数据集划分规范-W2-02-A-20261210.md)
  - [GAB 数据与评测体系实施 TaskBook](DaishuTuner-GAB-数据与评测体系实施-TaskBook-20261210.md)
- **性质**：流程规范。本文件不构成任何授权；授权以官方（NYU MARL / MedleyDB 项目组）书面授予条款为准。

---

## 1. 目的

MedleyDB 音频**不可直接自动下载**，须向发布方申请访问。本文件固定从「申请 → 审批 → 获取 → 入库 → 登记」的流程与合规要求，确保：

1. 只在**获批条款范围内**使用，且条款、日期、渠道可追溯；
2. 数据只落在 `research_only/`（CC BY-NC-SA 4.0），**绝不进入 `commercial_cleared/`**；
3. 获取行动前先完成合规前检查，避免「下载即违规」。

---

## 2. 数据集基本信息

| 项 | 内容 |
|---|---|
| 名称 | MedleyDB |
| 发布方 | NYU Music and Audio Research Lab（MARL）/ MedleyDB 项目组 |
| 官方站点 | https://medleydb.weebly.com/ （以官网为准） |
| 许可 | CC BY-NC-SA 4.0（署名-非商业-相同方式共享） |
| 内容 | 真实多轨音乐，含按乐器拆分的 stem（含吉他等多种乐器） |
| GAB 用途 | 后续**混音场景**下的吉他 stem 检测 / 干扰与分离测试 |
| 数据池 | `research_only/` |
| 获取方式 | 官方申请访问（非自动下载） |
| 批次 | 第二批（晚于核心集） |

> 说明：完整曲目数量、版本号（如 1.0 / 2.0）与文件清单以官方答复为准，本文件不预设具体数值。

---

## 3. 申请前置条件（先做合规判断）

在提交申请前，必须确认并记录：

1. **使用目的限于研究**：GAB 用途为引擎声学真实性与混音场景的研究评测，不涉及把 MedleyDB 音频用于商用模型训练、商用软件分发或再分发。
2. **不得再分发**：不得把音频或其衍生再分发给第三方，不得上传到公共仓库/CDN。
3. **SA（相同方式共享）**：任何基于该数据的**公开发布衍生**须以相同许可发布；内部评测产物按 [许可复核评审记录](DaishuTuner-GAB-数据集许可复核评审记录-20261210.md) 的隔离规则处理。
4. **不与商用池混用**：不得把 MedleyDB 音频、stem、切片放入 `commercial_cleared/`，不得作为商用训练的确定性授权依据。

若上述任一条无法满足，**停止申请与获取**。

---

## 4. 申请步骤

> 下列信息项为提交申请时通常需要准备的内容；具体表单/邮箱以官网当前指引为准。

1. **访问官网**：打开 https://medleydb.weebly.com/ ，定位「Access / Download / Request」入口。
2. **填写访问申请**，准备以下信息：
   - 姓名 / 所属机构（或独立研究者身份）；
   - 联系邮箱；
   - 使用目的：一句话说明为「吉他声学真实性 / 混音场景研究评测」，非商业；
   - 拟用范围：内部研究评测，不再分发；
   - 同意遵守 CC BY-NC-SA 4.0 及官方附加条款。
3. **提交并等待审批**：记录提交日期与渠道。
4. **保存授予依据**：收到批准后，保存回复正文/授权文本（含条款、有效期、允许范围、下载链接与任何附加限制），存入本地不可变证据目录（与 `provenance.jsonl` 同源可追溯）。

---

## 5. 审批后的获取与入库

获批后按既有 W2-02-B 工具链执行，保持与其它数据集一致的哈希与溯源纪律：

1. **获取**：按官方提供的链接/凭据下载到数据根（`$GAB_DATA_ROOT`，默认 `/Volumes/quantdata/guitatuna-data`）下的临时区。
2. **放置**：解包后归入 `research_only/medleydb/`，不得放入其它池。
3. **登记 `provenance.jsonl`**（每文件一行，字段建议）：
   - `dataset_id`: `medleydb`
   - `pool`: `research_only`
   - `license`: `CC BY-NC-SA 4.0`
   - `source_url` / `access_channel`: 官方授予的下载渠道
   - `granted_terms`: 授权条款摘要
   - `access_granted_date`: 批准日期
   - `file_sha256`: 本地计算的 SHA-256
   - `file_size`: 字节数
   - `retrieved_at`: 获取时间（UTC）
4. **登记 `manifests/datasets.json`**：更新 `medleydb` 条目的 `files[]` 与状态，保持与 `fetch_gab_datasets.py` 的 CATALOG 一致。
5. **哈希与校验**：`normalized.manifest.jsonl` / `files.sha256` 由现有工具生成（`tools/gab/normalize_gab.py`）。原件只读，不改电平（N2.5）。
6. **划分**：按 [W2-02-A 规范](DaishuTuner-GAB-目录与数据集划分规范-W2-02-A-20261210.md) 只允许进入 `dev` / `validation` / `research`，**禁止进入 `frozen_test`**；`group_key` 严禁跨集合。

---

## 6. 合规约束摘要（硬性）

| 约束 | 要求 |
|---|---|
| 非商业（NC） | 仅研究评测；不得用于商用模型训练/商用分发 |
| 相同方式共享（SA） | 公开发布的衍生以相同许可发布 |
| 署名（BY） | 保留出处与许可声明 |
| 不再分发 | 不得把音频/stem/切片传给第三方或上传公共平台 |
| 池隔离 | 仅 `research_only/`；`validate_gab_layout.py` 强制校验 |
| 溯源 | 授权条款 + 批准日期必须记入 `provenance.jsonl` |

---

## 7. 状态与后续

- **当前状态（2026-12-10）**：**未申请**。`fetch_gab_datasets.py` 中 `medleydb` 条目 `files: []` 且标注 `manual`，采集器不会自动拉取。
- **触发条件**：进入混音场景评测（对应 TaskBook 中段的混音/干扰测试）时启动申请。
- **完成标志**：`research_only/medleydb/` 有数据、`provenance.jsonl` 记入授权条款与日期、`files.sha256` 已生成。

---

## 8. 关联登记位置

| 内容 | 位置 |
|---|---|
| 本流程 | 本文件（仓库内为准） |
| 许可分级 | `docs/评审记录/DaishuTuner-GAB-数据集许可复核评审记录-20261210.md` |
| 池/目录约定 | [W2-02-A 规范](DaishuTuner-GAB-目录与数据集划分规范-W2-02-A-20261210.md) |
| 采集目录 | `tools/gab/fetch_gab_datasets.py`（`medleydb` 条目） |
| 就地镜像 | `$GAB_DATA_ROOT/manifests/`（授权与溯源文件） |
