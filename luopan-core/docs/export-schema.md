# 结构化导出 schema（v1）

配套实现：`src/export/schema.ts`、`src/export/export.ts`、`src/export/index.ts`
门禁：`scripts/gate-export.mjs`　　测试：`test/export.test.ts`

---

## 0. 结论速览

| 项目 | 状态 |
|---|---|
| 导出种类 | 17 种，全部有 builder（门禁 A 覆盖 17/17） |
| 口径随结果导出 | 每个信封的 `conventions` 非空，缺则构建失败 |
| ΔT 可靠性随结果导出 | 逐条给出 `source` / `reliable` / `uncertaintySeconds`；不可靠时信封层给 `warning` |
| 数据来源与许可随结果导出 | `provenance` 非空；未核实的标 `unverified`，不掩盖 |
| 免责标注 | 4 条必需标注，每份导出原样携带 |
| 吉凶类字段拦截 | 导出边界按禁用键名表拦截（机械检查，非内容审核） |
| 个人信息 | `input.containsPersonalData` 显式标记；八字按准标识符处理 |
| 可复核性 | `generatedAtUtcMs` 由调用方传入 + 规范化 JSON，同输入逐字节相同 |
| 许可待核项 | 16 项未核实、1 项不可商用，见 §4 |

---

## 1. 信封结构

```ts
interface ExportEnvelope {
  schemaVersion: string;        // '1.0.0'，读取方按 major 判断兼容
  engine: string;               // 'luopan-core'
  kind: ExportKind;             // 17 种之一
  generatedAtUtcMs: number;     // 调用方传入，不取系统时钟
  input: ExportInput;           // 输入回显 + containsPersonalData
  conventions: Record<string, string|number|boolean|null>;  // 口径，非空
  deltaT: DeltaTExport;         // ΔT 块，适用与否都必须显式
  provenance: ProvenanceEntry[]; // 数据来源与许可，非空
  disclaimers: string[];        // 必需免责标注
  notes: string[];              // 本次计算触发的注意事项
  redacted: boolean;
  payload: unknown;             // 载荷，结构由 kind 决定
}
```

---

## 2. 三条硬约束

### 2.1 ΔT 必须显式

不涉及 ΔT 的种类（罗盘读数、WMM、月相、二十八宿、户型几何）也必须写明原因，
用 `deltaTNotApplicable(reason)` 构造；`reason` 为空会抛错。

涉及 ΔT 的种类用 `deltaTFromEntries(entries)`，空数组会抛错 —— 不允许用空数组冒充「不适用」。

### 2.2 来源许可逐条标注

`provenance` 里的每一条都带 `licence`、`commercialUse`、`note`。
`commercialUse` 三态：`cleared` / `not-cleared` / `unverified`。
**未核实的一律标 `unverified`，不允许默认当作可商用。**

### 2.3 导出边界拦截吉凶类字段

`FORBIDDEN_PAYLOAD_KEYS`（25 个词，中英各半）按子串、大小写不敏感地扫描 `payload` 与 `conventions` 的键名。
命中即校验失败。

**这是已知局限**：它拦不住改用中性键名承载吉凶判断的情况。
测试里如实写明了这一点（`{ score: 88, note: '大吉' }` 能通过校验），
它不能替代内容审核。

---

## 3. ΔT 口径

```ts
interface DeltaTEntry {
  label: string;                    // 该 ΔT 对应哪一项，如「立春」「排盘」
  seconds: number;                  // ΔT = TT − UT1
  source: 'usno-table' | 'iers-c04' | 'iers-usno-seam' | 'leap-second' | 'espenak-meeus' | 'fixed';
  reliable: boolean;
  uncertaintySeconds: number | null;  // 外推情形无依据时为 null
}
```

多时刻结果（如一年 24 节气）逐条列出。信封层汇总：

- `allReliable`：所有条目都可靠时为 true。
- `warning`：存在不可靠条目时给出告警，**不编造不确定性数字** —— 外推条目的 `uncertaintySeconds` 为 `null`，
  告警只陈述「无依据上界」。

实测：2026 年 24 节气全部可靠；1900 年 24 条全部不可靠，`warning` 触发。

实测表由两段来源拼成，因此表内来源标注有三种：

- `iers-c04`：1972-01 ~ 1973-01，由 IERS EOP 20 C04 的 UT1−UTC 与 Leap_Second.dat 的 TAI−UTC 推得（许可未核实）；
- `iers-usno-seam`：1973-01 → 1973-02 接缝月，插值跨 IERS 末行与 USNO 首行，两个来源混用；
- `usno-table`：1973-02 起，USNO 实测表。

前两者的 `uncertaintySeconds = 0.05`：**这不是严格不确定度**，而是「IERS 推得的 ΔT 与 USNO 表在 604 个可比月首点上的最大差 0.0437 秒」向上取整；IERS 自身的误差估计本次未取得，故不给更小的数字。

分段判定依据是**实际用于插值的那两行**属于哪一段，而不是拿十进制年去比区间端点 —— `decimalYearFromJd` 是线性近似（最大偏差约 0.002 年 ≈ 0.7 日），用端点比较会让标签在边界上漂移。

实测表下界额外放宽了 0.002 年：否则 1972-01-01T00:00Z 经近似后落在 1971.998，会退回多项式（reliable=false）。放宽后最早进入实测表的时刻为 1971-12-31T23:31Z，该窗口内 ΔT 与多项式相差约 0.02 秒。上界不放宽：表尾之后是闰秒推算分支，钳位外推并标成不确定性 0 等于给出无依据的精度承诺。

---

## 4. 来源登记表与许可待核项

`PROVENANCE` 共 35 条。按 id 取用，未登记的 id 会抛错（避免导出里出现凭空捏造的来源）。

其中 17 条是文化内容化（七十二候 / 传统节日）接入时新增的。**许可判断一律从保守**：
页面有版权声明但未取得明示授权的来源，无论本项目原先的文档怎么判断，一律标 `unverified`，
由门禁的待核清单逐项暴露给发布前的人工确认。

### 4.1 未核实可商用性（16 项）—— 发布前必须逐项确认

| id | 来源 | 说明 |
|---|---|---|
| `usno-deltat` | USNO ΔT 实测表 | 数据取自 USNO 公开页面，许可条款未核实 |
| `iers-eop-c04` | IERS EOP 20 C04（UT1−UTC） | 用于 1972-01 ~ 1973-01 的 13 个 ΔT 补点；文件头说明页返回 404，未取得使用条款原文 |
| `iers-leap-second` | IERS Leap_Second.dat（TAI−UTC） | 与 EOP C04 一起用于同一批补点；使用条款未核实 |
| `hko-lunar` | 香港天文台农历对照表与月相数据 | 仅作验证门禁基准，未进入引擎产物 |
| `zijinshan` | 紫金山天文台历书数据 | 仅作验证门禁基准，未进入引擎产物 |
| `niam` | 全国农业展览馆《二十四节气与七十二物候》 | 页面为「版权所有」且未取得明示授权；只取候名（规则性事实，候名本身是公有领域古籍短语） |
| `hd-gov` | 海淀区委老干部局七十二物候整理本 | 曾判断依《著作权法》第五条不适用著作权，但该条是否覆盖此类科普文章未核实；只取候名字形 |
| `ihchina-ccr` | 中国非物质文化遗产网 传统节日条目 | 只提取规则性事实，未复制原文段落；使用条款未核实 |
| `ihchina-hedong` | 中国非物质文化遗产网 河东地区条目 | 同上；含上巳「三月上旬第一个巳日」规则 |
| `cctv-xiaonian` | 央视网 小年日期口径 | 媒体文章，只提取规则性事实；展示引文须另行授权 |
| `gmw-xiaonian` | 光明网 小年日期口径 | 同上 |
| `kz-china` | 科普中国网 传统节日日期口径 | 同上；该站直连抓取受阻，内容经搜索引擎索引取得，建议人工复核 |
| `xinhua-runwu` | 新华社 端午节日期口径 | 媒体文章，只提取规则性事实 |
| `xinhua-runyue` | 新华社 端午/中秋日期口径 | 同上 |
| `rmrb-jieqi` | 人民日报客户端 节气与中秋口径 | 党报媒体，只引用事实与规则 |
| `rmrb-dongzhi` | 人民日报客户端 冬至口径 | 同上 |

### 4.2 不可商用（1 项）—— 不得随闭源 App 分发

| id | 来源 | 说明 |
|---|---|---|
| `stellarium` | Stellarium 中国星官表（GPL-2.0） | 不进入引擎产物、不作门禁基准；仅可作为需自备源文件的离线核对 |

### 4.3 需署名或保留声明的（已 cleared，但有附带义务）

- `hipparcos`：ESA 自由使用，**须注明来源**。
- `d3-celestial`：BSD-3-Clause，**再分发须保留版权声明与免责条款**。
- `bsc5`：公有领域，经 VizieR 访问需注明来源。
- `noaa-wmm2025`：系数取自 pygeomag 自带 `WMM_2025.COF`（MIT）；**不得暗示 NOAA 背书**（17 U.S.C. 403）。
- `lunar-js`：MIT，再分发须保留版权与许可声明。
- `liji-yueling`、`yizhou-dc`：古籍原文属公有领域，只取原文短语；**不得搬运页面译文、注释与题解**，建议标注书名与出处。
- `gov-795` / `gov-513` / `gov-2013`：国务院令等行政法规，依《著作权法》第五条第一项不适用著作权；只用于佐证节日的农历月日口径。

---

## 5. 各 kind 的 builder

| kind | builder | ΔT | 主要口径 |
|---|---|---|---|
| `compass-reading` | `exportCompassReading` | 不适用（写明原因） | 二十四山约定、磁偏角符号、模型有效区间 |
| `wmm` | `exportWmm` | 不适用 | 符号约定、单位 |
| `true-solar-time` | `exportTrueSolarTime` | 适用 | `timeBase`、经度、均时差来源 |
| `solar-terms` | `exportSolarTerms` | 适用（24 条） | 节气定义、视黄经来源 |
| `lunar-date` | `exportLunarDate` | 适用（定朔） | 朔日定月、冬至定岁、无中气置闰、中气归属、月首日界时钟 `dayBoundaryClock`、切换年 `lmtUntilYear`、节气日期时钟 `termDayBoundaryClock`、历史段依据 |
| `bazi` | `exportBazi` | 适用 | 直接透传 `BaziConventions` 全部 11 项（含 `dayBoundaryClock` / `lmtUntilYear`） |
| `moon-phase` | `exportMoonPhase` | 不适用（收 TT） | 视黄经差定义、月相命名、纬度处理 |
| `sun-times` | `exportSunTimes` | 适用 | 高度角阈值（−0.833° 与 0° 的区别）、极区处理 |
| `sun-horizontal` | `exportSunHorizontal` | 适用 | 方位角自正北顺时针、几何高度角不含折射 |
| `mansion` | `exportMansion` / `exportMansionExtents` | 不适用（收 TT） | 历元、参考系、分圆、古度出处、歧义阈值 |
| `floor-plan` | `exportFloorPlan` | 不适用 | 图面旋转口径、环绕方向、**只做几何不做 AR** |
| `wall-sunlight` | `exportWallSunlight` | 适用（**调用方传入**） | 采样步长、高度角阈值、只算几何受光 |
| `phenology` | `exportPhenology` | 适用（4 个候边界逐条） | 候的归属口径、划分口径、物候类别恒为 null、主形来源 |
| `festival` | `exportFestivals` | 适用（逐条节日；全跳过时显式不适用） | 朔日定月/冬至定岁/无中气置闰、闰月口径 `first-non-leap`、月首日界时钟 `dayBoundaryClock` 与节气日期时钟 `termDayBoundaryClock`（调用方未传农历口径时为 null 并附说明）、规则类型、是否含变体 |
| `liuyao` | `exportLiuyao` | 时间起卦适用（定朔）；数字/摇钱起卦不适用（写明原因） | 起卦取数与装卦口诀、卦宫、卦序、**只做起卦与装卦不做吉凶断言** |
| `luban` | `exportLuban` | 不适用（写明原因：分段刻度尺长度换算，不经 UTC→TT） | 尺制（鲁班尺/丁兰尺）、门派尺长、大格/小格尺寸与格名；**只做尺度换算不做吉凶断言** |
| `qimen` | `exportQimen` | 适用（定局取节气） | 定局法（`chaibu` 拆补 / `futou` 符头）、夜子时口径（`next-day` / `same-day`）、时间基准、中宫寄坤二、年/月界；**只做排局（定局 + 五层盘）不做格局吉凶、旺相休囚、门迫宫迫** |

---

## 6. 个人信息与脱敏

- `input.containsPersonalData` 显式标记该导出是否含个人信息。
- `redactExport(envelope)` 清除 `PERSONAL_INPUT_KEYS` 里的键。

### 6.1 八字是准标识符

**清除 `input` 不等于匿名化。** 四柱 + 农历日期足以把生辰反推到很窄的范围。
因此对 `QUASI_IDENTIFYING_KINDS`（当前只有 `bazi`），
`redactExport` 默认**抛错**，必须显式传 `acknowledgeQuasiIdentifying: true`；
确认后即使 `redacted=true`，`containsPersonalData` 仍为 `true`，并在 `notes` 里写明「仍属个人信息」。

---

## 7. 可复核性

- `generatedAtUtcMs` **由调用方传入**，不取系统时钟。
- `canonicalJson(value)`：对象键按字典序排序、值为 `undefined` 的属性省略、
  非有限数值（NaN/Infinity）抛错、不支持的类型抛错、嵌套超过 64 层抛错。
- 因此同一输入导出逐字节相同，调用方可自行哈希比对。
- 本模块不引入 `node:crypto`，以保持引擎可移植。

---

## 8. 已知缺口

| 缺口 | 影响 | 处置 |
|---|---|---|
| `wallSunlight` 接受 `deltaT` 选项但**不在结果里返回 ΔT** | 无法从结果自动构造可复核的 ΔT 块 | `exportWallSunlight` 要求调用方显式传入实际使用的 `DeltaTResult`；后续应让 `wallSunlight` 直接返回 ΔT |
| 禁用词表是键名机械检查 | 拦不住中性键名承载吉凶判断 | 已在测试与本文档中如实写明，不假装它能做内容审核 |
| 16 项来源许可未核实 | 发布前风险 | 门禁每次运行都输出待核清单，见 §4.1 |

---

## 9. 门禁与测试

```bash
node scripts/gate-export.mjs        # 7 项契约自洽性 + 许可待核项清单
node scripts/gate-all.mjs           # 汇总入口：一次跑完所有门禁（--with-slow 含慢门禁）
node --test test/export.test.ts     # 23 个测试
```

门禁项：

| # | 检查 | 实测 |
|---|---|---|
| A | 每种 kind 都有 builder | 17/17 |
| B | 信封校验 + JSON 往返后仍校验 | 18 个信封全部通过 |
| C | 免责标注齐全 | 4 条全部携带 |
| D | ΔT 显式且自洽 | 适用 11 个、不适用 7 个（均写明原因） |
| E | 来源登记完整 | 35 条，许可与说明均非空 |
| F | 禁用字段被拦截 | 7 个探测词全部拦截 |
| G | 导出确定性 | 同输入两次导出逐字节相同 |

测试另覆盖：规范化序列化的各项边界、ΔT 不可靠告警（1900 年）、
校验器逐项报错、脱敏的准标识符行为、口径扁平化。

---

## 10. 边界声明

本文件只描述数据封装与校验契约，不含任何吉凶判断。
许可部分为事实整理与风险标注，**不构成法律意见**。