# luopan-core

罗盘 / 历法核心引擎第一版：**核心引擎 + 验证门禁**。界面在同级目录 `luopan-web/`（Vite + React + TypeScript，直接打包本引擎）。

- 语言：TypeScript，Node 原生直接运行 .ts（import 写 .ts 扩展名，package.json 为 type: module）
- 运行时零依赖：dependencies 为空；astronomia / lunar-javascript / astronomy-engine / iztro / qimen-dunjia 只在 devDependencies，仅供门禁对拍
- 合规红线：引擎只做计算，不做吉凶断言、预测、改运；导出边界按 FORBIDDEN_PAYLOAD_KEYS 机械拦截

## 快速开始

    npm install            # 只装 devDependencies（门禁对拍用）
    npm test               # node --test "test/*.test.ts"
    npm run gate:all       # 汇总门禁（慢门禁默认跳过）
    npm run gate:all:slow  # 含 gate-jieqi 1900-2100 与 gate-bazi 2000-2030

统一入口：`src/index.ts`

    import { dailyAlmanac, luopanReading, bazi, exportBazi } from './src/index.ts';

## 五条路径

| 路径 | 模块 | 门禁 |
|---|---|---|
| ① 测量仪器化 | src/compass/luopan.ts、src/wmm/wmm.ts | gate-compass |
| ② 天文历法化 | src/astro/*、src/cal/*、src/ziwei/ziwei.ts、src/liuyao/liuyao.ts、src/luban/luban.ts、src/qimen/qimen.ts | gate-terms-hko、gate-lunar-hko、gate-lunar-dayboundary、gate-moon-ganzhi、gate-mansions、gate-jieqi（慢）、gate-bazi（慢）、gate-ziwei、gate-liuyao、gate-luban、gate-qimen |
| ③ 建筑环境化 | src/astro/horizontal.ts、src/geo/floorplan.ts | gate-sunrise |
| ④ 专业用户化 | src/export/* | gate-export |
| ⑤ 文化内容化 | src/culture/* | gate-culture |

另有 `scripts/gate-engine.mjs`：统一入口、零运行时依赖、默认口径冻结、门面不改变行为。

## 每日一节气

    const a = dailyAlmanac(Date.UTC(2026, 5, 15, 6, 30, 0));
    a.hou.solarTerm   // 当前节气
    a.hou.houIndex    // 第几候
    a.lunar           // 农历日期
    a.festivals       // 当天节日（主口径 + 变体）
    a.moonPhase       // 月相
    a.sunMansion      // 太阳所在宿
    a.conventions     // 本次实际生效的全部口径（含引擎默认值）
    a.notes           // 歧义、口径冲突、ΔT 不可靠提示

口径一律从 options 透传，门面不替调用方选；`conventions` 同时给出「调用方所选」与「本月实际生效」两套值。

## 紫微斗数排盘

    import { ziweiFromSolar } from './src/index.ts';
    const z = ziweiFromSolar(Date.UTC(2000, 7, 15, 19, 0, 0)); // 北京 2000-8-16 03:00（寅时）
    z.soulIndex           // 命宫索引（0 = 寅，顺时针至 11 = 丑）
    z.fiveElementsClass   // 五行局
    z.palaces             // 十二宫（宫干、宫支、主星及其亮度/四化）
    z.soul, z.body        // 命主（以命宫地支）/ 身主（以生年支）

`src/ziwei/ziwei.ts` 为**运行时零依赖**的原生实现：安命身宫、定寅首（五虎遁）、纳音五行局、起紫微、
紫微/天府两系十四主星、十天干四化、主星十二宫亮度、命主身主。口径含年界（chunjie/lichun）、
闰月修正（fixLeap）与晚子时归次日。**v1 未含**辅星杂曜、大限小限流年（故本版不接收性别参数）。
`gate-ziwei` 以 iztro 2.6.5（MIT，仅 devDependency）为对拍基准，做结构不变量、冻结锚点与全量对拍。

## 六爻 / 梅花易数起卦

    import { liuyaoFromSolar, castByNumbers, castByCoins } from './src/index.ts';
    const r = liuyaoFromSolar(Date.UTC(2026, 5, 15, 6, 30, 0) - 8 * 3600 * 1000); // 北京 2026-06-15 06:30
    r.cast.original.name  // 本卦名（风天小畜）
    r.cast.movingLines    // 动爻（1-6）
    r.installation.lines  // 装卦：纳甲干支 / 五行 / 六亲 / 六神 / 世应 / 伏神
    r.meihua              // 梅花：体用、互卦、变卦（单动爻时非 null）

    castByNumbers(1, 5);              // 数字起卦
    castByCoins([3, 0, 1, 2, 1, 3]);  // 摇钱起卦（自初爻至上爻，各次「背」数 0-3）

`src/liuyao/liuyao.ts` 为**运行时零依赖**的原生实现：先天八卦数、摇钱法、梅花时间/数字起卦、
京房纳甲、六亲、世应、六神、伏神，以及梅花体用/互卦/变卦。**只做起卦与装卦**，不做吉凶断言、
不做卦辞爻辞解读、不做应期推断（见红线段）。`gate-liuyao` 的做法：起卦**输入**（农历月/日、年支、时支）
与 lunar-javascript 全量对拍（lunar-javascript 无六爻纳甲，其 `getLiuYao()` 是「六曜」，不能作装卦基准），
装卦则靠口诀表逐条核对 + 手工核对的冻结锚点。

## 鲁班尺 / 丁兰尺

    import { lubanMeasure, rulerScale, RULERS } from './src/index.ts';
    const m = lubanMeasure(1080, { ruler: 'luban', school: 'zheng-ying-460.8' });
    m.conventions            // 本次实际生效的口径（尺制/门派/尺长/格数/小格尺寸…）全量回显
    m.hit.mark               // 大格名（如「离」）
    m.hit.subMark            // 小格名（如「失脱」）
    m.cycles                 // 已跨越的整尺数
    m.remainderMm            // 余长（落在当前尺内的长度）

`src/luban/luban.ts` 为**运行时零依赖**的原生实现，提供 **鲁班尺（门公尺 / 文公尺：8 大格 32 小格）**
与 **丁兰尺（阴尺：10 大格 40 小格）** 两种分段刻度尺。尺长门派显式可切换（鲁班尺 460.8 / 429 / 504 mm，
丁兰尺 387.8 / 390 mm），本次实际生效的口径全部写在结果 `conventions` 里回显。
**只做尺度换算**：格名（财/病/离/义…）作为「传统文化刻度事实」原样输出（`mark` / `subMark`），
**不做吉凶断言、不输出任何吉/凶判定字段**（见红线段）。落格区间取左闭右开 `[start, end)`，
恰好落在小格边界上的长度归入右邻小格。**不含立极尺**（放线立极用的极坐标定位工具，无分段刻度名，不属本节范畴）。
`gate-luban` 五段：A 数据不变量 + B 落格自洽（刻度展开连续无缝、扫描全尺整毫米点、循环移位、换门派）
+ C 口诀表核对（格名与尺长）+ D 冻结锚点 + E 合规（无吉凶判定字段）。

## 奇门遁甲排局

    import { qimenFromSolar, qimenChart, calculateJuByChaibu, calculateJuByFutou } from './src/index.ts';
    const r = qimenFromSolar(Date.UTC(2024, 0, 15, 10, 0, 0) - 8 * 3600 * 1000); // 北京 2024-01-15 10:00
    r.ju                  // 定局：局数 / 阴阳 / 三元 / 节气 / 定局法 / 节后天数（符头法另有符头、超接、闰局）
    r.pillars             // 四柱（年/月/日/时）
    r.chart.diPan         // 地盘（三奇六仪，洛书九宫序）
    r.chart.tianPan       // 天盘（天干飞布）
    r.chart.nineStars     // 九星（飞布）
    r.chart.tianMen       // 天门（八门飞布）；diMen 为八门本位
    r.chart.eightGods     // 八神（飞布，阴阳遁异名）
    r.chart.xunHead       // 旬首；fuShou 符首；zhiFuStar / zhiShiDoor 值符值使
    r.chart.voids         // 四柱旬空与孤虚
    r.conventions         // 本次实际生效的口径（定局法/夜子时/基准…）全量回显

`src/qimen/qimen.ts` 为**运行时零依赖**的原生实现：定局（**拆补法**按节气交接时刻每 5 日一元 /
**符头法**超神接气置闰）、六甲符首与旬空、九星本位与飞布、八门本位与飞布、阴阳八神，
五层盘（三奇六仪 / 九星 / 八门 / 八神 + 四柱）全部落表。**只做排局**：不做格局吉凶（青龙返首、
飞鸟跌穴等）、不做旺相休囚、不做门迫宫迫、不做改运建议（见红线段）。
`gate-qimen` 五段：A 数据不变量 + B 排局对拍（拆补整盘逐字段 vs qimen-dunjia；符头法定局对拍）
+ C 口诀表核对 + D 冻结锚点 + E 合规（无吉凶判定字段）。

**对拍基准 qimen-dunjia（MIT，仅 devDependency）**：其 `patterns.js`（格局/旺相）本身即吉凶判定，
本引擎一概不引用，只取其 `generateChartByDatetime` / `chartToObject` 作**排局**对拍。
**口径两轴**：定局法 `juMethod`（`chaibu` 拆补 / `futou` 符头，默认 `chaibu`）、夜子时 `lateZiSchool`
（`next-day` / `same-day`，默认次日）；两派各给一张盘，均在 `conventions` 如实回显。

## 口径轴一览

| 口径 | 取值 | 默认 | 外部基准 |
|---|---|---|---|
| 农历月首日界时钟 dayBoundaryClock | utc+8 / beijing-lmt / historical | utc+8 | HKO 1901–2100 全量对拍 |
| 节气日期日界时钟 termDayBoundaryClock | 同上；不传则沿用月首 | 沿用月首 | HKO 4779 条节气日期 |
| historical 切换年 lmtUntilYear | 年号 | 1929（第三方实现，未获一手确认） | 扫描显示 1921–1933 均可 |
| 中气归属 zhongqiRule | instant / beijing-day | beijing-day | HKO 闰月 |
| 朔日歧义阈值 ambiguitySeconds | 秒 | 农历 30；八字 60（未透传给农历） | — |
| 八字时间基准 timeBase | beijing / mean-solar / true-solar | true-solar | — |
| 八字年界 yearBoundary | lichun / chunjie | lichun | — |
| 八字日界 dayBoundary | midnight / zi-hour | midnight | — |
| 晚子时天干 lateZiStem | same-day / next-day | next-day | lunar-javascript sect=2 |
| 候归属 orderSystem | common / shixunjie-received | common | 无外部基准 |
| 候划分 division | solar-longitude / equal-duration / five-days | solar-longitude | 无外部基准 |
| 紫微年界 yearBoundary | chunjie / lichun | chunjie | iztro 默认 normal（正月初一） |
| 紫微闰月修正 fixLeap | true / false | true | iztro 默认 fixLeap=true |
| 二十八宿参考系 frame | true / mean | true | 距星表 |
| 二十八宿分圆 circle | modern-360 / ancient-365.25 | modern-360 | — |
| 鲁班尺门派 school | zheng-ying-460.8 / modern-429 / modern-504 | modern-429 | 古籍与民间通行本（无官方基准） |
| 丁兰尺门派 school | tai-chi-387.8 / common-390 | common-390 | 古籍与民间通行本（无官方基准） |
| ΔT | auto / usno-table / espenak-meeus / fixed | auto | 实测表（USNO 1973-02 起 + IERS 补点 1972-01 ~ 1973-01） |

**默认值均为引擎自选，尚未取得用户确认。** `gate-engine` 的 F 项只冻结「不被悄悄改动」，不代表已获授权。

## 已知偏差与未闭合项

- HKO 月首偏差清单：`test/fixtures/hko-monthstart-known-deviations.json`
- HKO 节气日期偏差清单：`test/fixtures/hko-termdate-known-deviations.json`（utc+8 六条；beijing-lmt 故意不冻结）
- 1906 四月、1912 小雪、1913 秋分、1979 大寒在任何口径下与 HKO 差一天，无外部求证途径
- ΔT 实测表覆盖 1972-01 ~ 2023-05（USNO 604 点 + IERS 补点 13 点，许可未核实）；1962–1971 缺权威 TAI−UTC，无法补实测（docs/gate-data-sources.md §9）
- 八字 ambiguitySeconds=60 未透传给内部农历，影响随日界时钟而变（docs/gate-data-sources.md §8.3）
- 八宫各辖三山的名录对应未取得可核对的一手页面，门禁只固化几何不变量（§8.4）
- 来源许可：`gate-export` 会打印 unverified / not-cleared 清单；Stellarium 古度列为 GPL-2.0，不得随闭源 App 分发
- HKO 1967 年文件残缺（仅覆盖 1967-01-01 ~ 1967-02-13，44 天），本引擎 1967-03-11 ~ 1967-12-31 的 11 个月首**没有 HKO 基准**，不在 2463 个比对月之内

## 目录

    src/astro      时间、VSOP87、章动岁差、太阳、节气、真太阳时、月球、二十八宿、ΔT 表
    src/cal        农历、干支八字、地支藏干
    src/ziwei      紫微斗数安星（零依赖原生实现，iztro 仅作门禁对拍）
    src/liuyao     六爻 / 梅花易数起卦与装卦（零依赖原生实现）
    src/luban      鲁班尺 / 丁兰尺分段刻度尺（零依赖原生实现，仅做尺度换算）
    src/compass    罗盘与二十四山
    src/wmm        WMM2025
    src/geo        户型几何与墙面日照
    src/culture    七十二候与传统节日
    src/export     结构化导出 schema 与 builder
    src/index.ts   统一入口 + ENGINE_MANIFEST + dailyAlmanac
    scripts/       门禁 gate-*、探针 probe-*、诊断 diag-*、生成 gen-*
    test/          node:test 用例与 fixtures
    docs/          规则来源、门禁数据源、导出 schema
    ../luopan-web/  界面（Vite + React + TS）；`npm run dev` 或 `npm run build && npm run preview`

## 文档

- docs/lunar-rules-sources.md：农历规则来源、日界时钟与节气日期口径
- docs/phenology-festivals-sources.md：七十二候与传统节日来源
- docs/mansions-28-sources.md：二十八宿距星与宿度
- docs/export-schema.md：导出 schema
- docs/gate-data-sources.md：门禁数据源、容差依据、未获取清单、ΔT 探测

## 验收快照（2026-12-09，鲁班尺 / 丁兰尺模块之后）

一次跑完 `node scripts/gate-all.mjs --with-slow`：17 个门禁全部执行，退出码均为 0。

| 类别 | 数量 | 含义 |
|---|---|---|
| 判定型 | 12 | 有通过/失败判定，本次全部通过 |
| 测量型 | 5 | 只输出差异统计；退出码 0 **不等于**「无差异」 |

判定型（12）：gate-engine、gate-compass、gate-export、gate-culture、gate-ziwei、gate-liuyao、gate-luban、gate-mansions、gate-lunar-hko、gate-lunar-hko-lmt、gate-lunar-hko-best、gate-terms-hko。

测量型（5）：gate-lunar-dayboundary、gate-moon-ganzhi、gate-sunrise、gate-jieqi、gate-bazi。

本轮实跑得到的关键数字：

- 测试：189 项全部通过（较上轮 +10：鲁班尺 10 项）。
- gate-luban（新增）：A 数据不变量 + B 落格自洽（刻度展开连续无缝铺满循环；扫描 2175 个整毫米点、循环移位与换门派均自洽）+ C 口诀表核对（鲁班尺 8 格 32 小格、丁兰尺 10 格 40 小格、门派尺长逐条一致）+ D 10 组冻结锚点 + E 合规（结果 26 个键名无任何吉凶判定字段）。尺制（鲁班尺 / 丁兰尺）与门派尺长可切换并在 `conventions` 回显。
- gate-liuyao：结构不变量 + 起卦输入对拍 + 口诀表核对 + 冻结锚点；2015–2024（步长 17 天）× 小时 [0,5,12,23] 共 880 个时刻的农历月/日与干支与 lunar-javascript 全部一致，口诀表与 6 组锚点全部命中（装卦无第三方基准，靠口诀逐条回显 + 手工锚点）。
- gate-ziwei：结构不变量 + 冻结锚点 + 与 iztro 2.6.5 全量对拍；2010–2019（步长 91 天）650 盘、1970–2035（步长 30 天）11,154 盘，全部 0 不一致。
- **农历月号修复**：`buildLunarMonths` 原按「冬至时刻」回溯选首月，当冬至时刻早于同一北京日内的朔时刻时首月被取成十月，且偏移随调用区间而变，令同一农历月在公历跨年两侧被编成两个月号（如 2015-12-31 → 十一月、2016-01-01 → 十二月）。已按中气归属口径改为取「冬至日期」所在月作首月，回归用例见 `test/lunar.test.ts`。全区间闰月比对（1901–2100 对 HKO）仍逐条一致。
- ΔT 实测表覆盖 1972-01 ~ 2023-05；`gate-lunar-hko` 三个变体与 `gate-terms-hko` 判定型通过意味着**双向一致**（冻结清单外的偏差为 0，清单内偏差也未消失）。
