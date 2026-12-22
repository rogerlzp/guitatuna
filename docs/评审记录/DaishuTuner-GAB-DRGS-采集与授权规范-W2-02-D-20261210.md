# DaishuTuner GAB DRGS 采集与授权规范（W2-02-D）

- **版本**：v1.0
- **日期**：2026-12-10
- **仓库**：`rogerlzp/guitatuna`
- **性质**：**可执行规范（normative）**——采集、授权与入库三项交付物均以本文档为准；关键词 **必须（MUST）** / **禁止（MUST NOT）** / **应当（SHOULD）**
- **上游依据**：`docs/评审记录/DaishuTuner-GAB-数据与评测体系实施-TaskBook-20261210.md` W2-02-D
- **配套文档**：
  - `docs/评审记录/DaishuTuner-GAB-目录与数据集划分规范-W2-02-A-20261210.md`（目录与划分，本文档的登记字段遵循之）
  - `docs/评审记录/DaishuTuner-GAB-数据集许可复核评审记录-20261210.md`（外部数据集许可分级）
  - `docs/评审记录/DaishuTuner-GAB-盲听与版本回归门禁-W2-02-E-20261210.md`（冻结基线消费方）
- **执行器**：`tools/gab/validate_gab_layout.py`（入库后校验目录/划分/冻结锁）
- **数据根**：`/Volumes/quantdata/guitatuna-data`（仓库外，可插拔卷）

> **DRGS**（DaishuTuner Reference Guitar Set）是自有参考录音集：受书面授权约束、可商用、可长期作为验收基准。它是**唯一**与 `commercial_cleared/` 并列可用于商用验收结论的数据来源（见 TaskBook 第 2/4 节）。本规范冻结采集、授权、入库三件事的判定口径。

---

## 1. 定位与覆盖范围

### 1.1 为什么单独建 DRGS

外部数据集即使许可允许商用，仍存在两个根本缺口：**（a）与 DaishuTuner 目标音色的分布不一致；（b）无法作为“真实吉他”上限的真值**。DRGS 用于回答“这一版引擎是否更接近真实吉他”，因此必须由自己掌握采集链、授权链与元数据。

### 1.2 分阶段覆盖（D1.1 MUST）

| 阶段 | 对象 | 与其它阶段的关系 | 关键内容 |
|---|---|---|---|
| 第一阶段 | 钢弦木吉他 | 基准阶段 | ≥2 把不同品牌/琴体、≥2 名演奏者；单弦逐音覆盖低/中/高音区；轻/中/强力度；指弹/拨片/闷音/泛音/滑音/颤音；开放/封闭和弦、扫弦、分解和弦；尽量同时记录 DI、麦克风与独立琴弦信号 |
| 第二阶段 | 尼龙弦古典吉他 | 独立建集，**禁止**与钢弦混合统计 | 指甲/指腹音色变化、自然衰减 |
| 第三阶段 | 电吉他 | 独立建集，**禁止**与木吉他共用音色验收阈值 | 干声 DI 基线 + 真实效果器链路 |

- D1.2（MUST）三个阶段在 `manifests/` 中必须以独立 `group_key` 前缀区分（见 5.2），禁止跨阶段合并统计或共用阈值。
- D1.3（MUST）每把琴、每位演奏者的授权须独立可查（见第 4 节），任一缺席则该会话数据不得进入商用验收集。
- D1.4（SHOULD）每个阶段先做一个最小可用子集（每琴每演奏者一条完整单音 + 一条和弦），跑通全链路后再规模化。

---

## 2. 采集（录音）规范

### 2.1 最小技术参数（D2.x MUST）

- D2.1（MUST）**原始归档格式**：无损，采样率 **≥ 48000 Hz**，位深 **≥ 24-bit**；归档保留采集时的原生采样率，不得在归档层降采样。
- D2.2（MUST）标准化件（供评测消费）按 W2-02-A N2.3 产出：**48000 Hz / PCM16 / `.wav`**；标准化件与原始件并存，原件只读不可变。
- D2.3（MUST）**多路录制**：每会话尽量同时保留至少一路麦克风与一路 DI；具备独立琴弦（hex pickup / 分弦）能力时须单独保留分弦轨。
- D2.4（MUST）**通道标注**：每轨必须标注信号类型（`mic` / `di` / `string_hex`）、麦克风型号与摆位、前置/接口型号与增益档位；禁止只给一个未标注的混音文件。
- D2.5（MUST）**静音余量**：每段录音前后保留 **≥ 500 ms** 静音（自然房间噪声，不做降噪），用于起音对齐与底噪估计；**禁止**施加降噪、去齿音、动态压缩、EQ、混响等任何后期处理。
- D2.6（MUST）**增益纪律**：峰值出现在 **-12 dBFS ~ -3 dBFS** 区间；禁止削波（峰值 = 0 dBFS 即视为该段作废）。
- D2.7（SHOULD）同一会话内保持**房间、麦克风摆位、增益档位不变**；任何一项改变须记为一次新的会话（`session_id`）。
- D2.8（SHOULD）房间须记录基本声学信息（房间类型、大致尺寸、是否做过声学处理、背景噪声水平），以便区分“干声”与“房间混入”。

### 2.2 演奏内容矩阵（D2.9 MUST）

每一「琴 × 演奏者 × 会话」应尽量覆盖：

- **单音**：逐弦逐品覆盖低/中/高音区；每音 **轻/中/强** 三档。
- **技法**：指弹、拨片、闷音（palm mute）、自然/人工泛音、滑音、颤音（vibrato）、击勾弦。
- **和声**：开放和弦、封闭（大横按）和弦、扫弦（上/下/交替）、分解和弦（arpeggio）。

- D2.10（MUST）同一技法至少 **3 次** 连拍（take），便于评测报告给出分布而非单点。
- D2.11（MUST）**禁止**在采集后挑“好听”的那条替换坏 take；坏 take 如实保留并在元数据标 `quality_flag`，由评测按规则排除。

---

## 3. 演奏元数据（normative 字段）

每段录音必须登记下列字段（以 JSONL 行为单位，一行一段）。字段名冻结如下，禁止别名：

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `recording_id` | string | ✅ | 全局唯一，建议 `<stage>_<session_id>_<index:04d>` |
| `stage` | enum | ✅ | `steel_acoustic` / `nylon_classical` / `electric` |
| `session_id` | string | ✅ | 同一房间/摆位/增益下的连续采集批次 |
| `performer_id` | string | ✅ | 匿名化 ID（不得含真实姓名，真实身份存授权附件） |
| `instrument_id` | string | ✅ | 匿名化 ID；品牌/琴体/型号记录见 `instrument_spec` |
| `instrument_spec` | object | ✅ | `brand`、`body_type`、`model`、`scale_length_in`、`year` |
| `strings` | object | ✅ | `brand`、`gauge`、`material`、`age_days` |
| `tuning` | string | ✅ | 如 `EADGBE`、`DADGAD`、`openG`；非标准调弦须显式记录 |
| `capo_fret` | int | ✅ | 无则 `0` |
| `pitch_note` | string | 条件 | 单音必填（如 `E2`/`C#4`），和弦留空 |
| `chord_symbol` | string | 条件 | 和弦必填（如 `Am`/`Cadd9`），单音留空 |
| `register` | enum | ✅ | `low` / `mid` / `high` |
| `intensity` | enum | ✅ | `light` / `medium` / `strong` |
| `articulation` | enum | ✅ | `fingerstyle` / `pick` / `palm_mute` / `harmonic` / `slide` / `vibrato` / `hammer_pull` / `strum` / `arpeggio` / `chord` |
| `take_index` | int | ✅ | 同一条件下的第几次连续录制，从 `1` 起 |
| `signal_paths` | object | ✅ | `mic` / `di` / `string_hex` 各自的相对路径与通道说明 |
| `mic_spec` | object | ✅ | `model`、`position`（如 `12th_fret_20cm`）、`polar_pattern` |
| `interface_gain_db` | number | ✅ | 采集增益档位 |
| `sample_rate` | int | ✅ | 原生采样率 |
| `bit_depth` | int | ✅ | 原生动位 |
| `room` | object | ✅ | `type`、`treatment`、`approx_dims_m`、`noise_floor_dbfs` |
| `recorded_at` | string | ✅ | ISO-8601（带时区） |
| `operator_id` | string | ✅ | 采集操作者匿名 ID |
| `quality_flag` | enum | ✅ | `ok` / `clipped` / `noise` / `retake_kept` / `aborted` |
| `license_ref` | string | ✅ | 指向该记录的授权登记项 ID（见第 4 节） |
| `notes` | string | | 自由文本 |

- MD3.1（MUST）字段缺失或取值越界（如 `intensity` 非枚举值）的记录不得进入评测集，须先补齐。
- MD3.2（MUST）`pitch_note` 与 `chord_symbol` **至少填一个**，且与 `articulation` 一致（`chord`/`strum`/`arpeggio` 走 `chord_symbol`）。
- MD3.3（MUST）`performer_id` / `instrument_id` / `operator_id` 为匿名假名；真实身份仅存于授权附件，禁止写入元数据。
- MD3.4（MUST）元数据与音频文件一并入库，`recording_id` 与文件 `file_sha256` 双向可查。

---

## 4. 书面授权（授权链）

### 4.1 授权主体与范围（AL4.x MUST）

- AL4.1（MUST）每位**演奏者**须签署演奏者授权书，明确允许 DaishuTuner **商业软件研发、测试、发布、基准宣传**，并**明确覆盖未来所需的模型训练**。
- AL4.2（MUST）**乐器**若非自有，须取得持有人许可；自有亦须在登记中声明归属。
- AL4.3（MUST）**内容权利**：所选曲目/片段须为公有领域、自有创作或已获授权；**禁止**采集受版权保护的商业录音作品旋律/乐段。
- AL4.4（MUST）授权书须写明：**授予权利的具体用途**、**是否独家**、**是否可再分发**、**署名方式**、**授权期限**、**撤回条件与撤回后的数据处理**。
- AL4.5（MUST）若采集现场有人声、观众或第三方环境音，须一并取得相应同意，否则该段不得入库。
- AL4.6（MUST）**署名**：每次对外发布/宣传用到 DRGS 时，须按授权书约定署名；署名清单随数据集维护。
- AL4.7（MUST）授权文件（PDF/扫描件）原件存放于**仓库外**的受控位置，仓库内仅登记**授权登记项**（见 4.3），禁止把含个人身份的原始授权书提交进 git。

### 4.2 授权书模板

见本文档**附录 A**。模板为最低要求，实际签署文件不得弱于模板条款。

### 4.3 授权登记项（AL4.8 MUST）

`manifests/license-review.json` 的 DRGS 部分（或在 `manifests/drgs-authorizations.json`）为每条授权登记：

```json
{
  "authorization_id": "drgs-auth-performer-0003",
  "subject_type": "performer",
  "subject_pseudo_id": "performer-0003",
  "grant": ["commercial_dev", "testing", "release", "benchmark_promotion", "model_training"],
  "exclusive": false,
  "redistributable": false,
  "attribution": "required",
  "term": "perpetual",
  "revocable": true,
  "revocation_policy": "撤回后停止使用并删除派生件",
  "signed_on": "2026-12-10",
  "document_ref": "sec://drgs-auth/drgs-auth-performer-0003.pdf",
  "registered_at": "2026-12-10"
}
```

- AL4.9（MUST）`document_ref` 只记录**受控位置的引用**（如内部保管路径/密级标识），禁止内联个人身份信息。
- AL4.10（MUST）任一会话所涉授权项缺失或 `grant` 不覆盖所需用途时，该会话数据**禁止**进入 `commercial_cleared/`，只能以 `quality_flag=aborted` 归档或删除。
- AL4.11（MUST）授权被撤回时，按 `revocation_policy` 处理，并更新登记、重算受影响资产清单、在评测报告中标注。

---

## 5. 入库登记（DRGS 如何进入 GAB）

### 5.1 数据池与目录

- RG5.1（MUST）DRGS 属于自有、授权可商用，**必须**归入 `commercial_cleared/`，`dataset_id = drgs`，目录为 `commercial_cleared/drgs/`。
- RG5.2（MUST）原始件按 W2-02-A N2.1/N2.2 命名并只读存放；标准化件按 N2.3/N2.4 产出到 `normalized/`。
- RG5.3（MUST）`manifests/datasets.json` 须登记 DRGS 条目：`id: drgs`、`pool: commercial_cleared`、`license: "self-owned (see authorizations)"`、`license_ref` 指向授权登记项集合。

### 5.2 分组键与划分

- RG5.4（MUST）DRGS 的 `group_key` 定义为 **`<stage>:<performer_id>:<session_id>`**（同源不可分的最小单位）。
- RG5.5（MUST）遵守 W2-02-A G4.2：同一 `group_key` 只能出现在 `dev` / `validation` / `frozen_test` 之一；划分按 `group_key` 整体分配。
- RG5.6（SHOULD）划分比例目标 `dev:validation:frozen_test ≈ 60:20:20`（按 `group_key` 计数）。
- RG5.7（MUST）进入商用验收结论的冻结测试集只能由 `commercial_cleared/`（含 DRGS）构成，其成员写入 `manifests/frozen_test.lock`。
- RG5.8（MUST）DRGS 的 `gab_splits.yaml` 条目须登记 `group_key`、`dimension`、`split`，供 `validate_gab_layout.py` 校验。

### 5.3 入库校验

入库后必须运行并通过：

```bash
python3 tools/gab/validate_gab_layout.py \
    --root /Volumes/quantdata/guitatuna-data \
    --splits tools/gab/gab_splits.yaml
# 退出码：0 通过；1 违规；2 环境问题
```

- RG5.9（MUST）授权链、目录拓扑、命名、划分、冻结锁任一不通过，DRGS 该批次**禁止**用于任何商用验收结论。

---

## 6. 与其它任务的衔接

| 任务 | 关系 |
|---|---|
| W2-02-A | 提供目录/命名/切片/划分/冻结锁规则；DRGS 入库字段遵循之 |
| W2-02-B | 提供外部数据集；DRGS 是其在真实录音维度的自有补充 |
| W2-02-C | `tools/gab/guitar_quality.py` 消费 DRGS 标准化件，产出 `GAB_ACOUSTIC_EVALUATION_REPORT` |
| W2-02-E | 把 DRGS 冻结子集作为盲听与版本回归门禁的**冻结基线**；阈值在 E 中预先声明 |

- 衔接1（MUST）DRGS 集的任何新增/替换视为一次**新的冻结事件**，须重算 SHA-256 并更新 `frozen_test.lock`（W2-02-A F4.6）。
- 衔接2（MUST）评测报告中的「真实录音对照」结论只能取自 DRGS 或 `commercial_cleared/`。

---

## 7. 合规红线（BLOCKER）

1. 未经书面授权（或授权不覆盖所需用途）的演奏者/乐器/内容数据进入 `commercial_cleared/`。
2. 采集后对音频施加降噪/压缩/EQ/混响等后期处理后再冒充“原始参考”。
3. 采集受版权保护的商业录音作品内容。
4. 元数据写入可识别个人身份的信息（真实姓名/证件/联系方式）。
5. 同一 `group_key` 跨划分集合，或 `frozen_test` 冻结后被改动而未走重冻结流程。
6. 用挑“好听”take 替换坏 take 以美化基准。

以上任一发生即**立即停止**相关数据用于商用验收，修复并重跑校验后方可恢复。

---

## 8. 状态与后续

| 交付物 | 状态 |
|---|---|
| DRGS 采集规范（本文档第 2/3 节） | ✅ 完成（规范冻结） |
| 演奏者与素材书面授权模板（附录 A）与登记规范（4.3） | ✅ 完成（**模板**；实际签署待执行） |
| DRGS 入库登记规范（第 5 节，含 datasets/splits/冻结锁衔接） | ✅ 完成（规范冻结） |
| 实际采集会话 | ⬜ 未开始（待授权与场地安排） |
| 授权登记实条目 `manifests/drgs-authorizations.json` | ⬜ 未开始（待签署） |

**验收门槛（TaskBook W2-02-D）**：授权链完整、可长期作商用验收基准。当前规范已冻结；**实际数据尚未采集**，故 W2-02-D 的合规验收在首批授权签署 + 首批会话入库并通过 `validate_gab_layout.py` 后达成。

---

## 附录 A：演奏者授权书模板（最低要求）

> 使用说明：本模板为最低要求，最终签署文件不得弱于下列条款；`【】` 为待填项。

```
DaishuTuner 参考录音集（DRGS）演奏者授权书

授权方（演奏者）：【真实姓名 / 证件/联系方式（仅存于本文件，禁止进入数据集元数据）】
被授权方：DaishuTuner 【运营主体全称】

一、授权标的
  演奏者在【日期】【地点】的录音，涉及乐器【品牌/型号/编号】，
  演奏者匿名 ID：【performer-XXXX】。

二、授予权利（逐项勾选，未勾选者视为未授权）
  [ ] 用于 DaishuTuner 商业软件的研发与调试
  [ ] 用于商业软件的测试与内部评测
  [ ] 用于商业软件的发布与对外宣传、基准展示
  [ ] 用于模型训练（含将来所需的训练与微调）
  [ ] 允许将录音以【可/不可】再分发形式提供给第三方

三、限制
  1. 被授权方不得将本次录音用于与本授权无关的用途。
  2. 录音内容来源为【公有领域 / 授权方原创 / 已获授权】，不含受版权保护的第三方作品。
  3. 署名方式：【署名 / 不署名 / 指定化名】；对外发布时的署名形式：【】。
  4. 独家性：【独家 / 非独家】。
  5. 授权期限：【永久 / 至 YYYY-MM-DD】。

四、撤回
  授权方可书面撤回；撤回后被授权方应在【N】日内停止使用并删除派生件，
  已发布物按【约定处理】。撤回不影响撤回前已合法产生的用途。

五、其他
  本授权自双方签署之日起生效。未尽事宜以双方书面补充为准。

授权方签字：____________   日期：________
被授权方签字：__________   日期：________
```

- 附录A（MUST）「乐器」「内容来源」「再分发」"署名"四项不得空白；空白即视为未授权。

---

## 附录 B：最小可用会话清单（示范）

一次最小可用 DRGS 会话（用于跑通全链路）应至少包含：

1. 同一琴同一演奏者，标准调弦，房间/摆位/增益固定。
2. 单音：低音区/中音区/高音区各 1 音，轻/中/强各 3 take。
3. 技法：指弹、拨片、闷音、泛音、颤音各 1 音 × 3 take。
4. 和声：1 个开放和弦、1 个封闭和弦，扫弦与分解各 3 take。
5. 每段 ≥500 ms 前后静音；峰值 -12~-3 dBFS；同时保留 mic 与 DI。
6. 全部段落登记为附录 A/第 3 节规定的元数据，并挂接授权登记项。
