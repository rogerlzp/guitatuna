# luopan-core

罗盘 / 历法核心引擎第一版：**核心引擎 + 验证门禁**。界面在同级目录 `luopan-web/`（Vite + React + TypeScript，直接打包本引擎）。

- 语言：TypeScript，Node 原生直接运行 .ts（import 写 .ts 扩展名，package.json 为 type: module）
- 运行时零依赖：dependencies 为空；astronomia / lunar-javascript / astronomy-engine 只在 devDependencies，仅供门禁对拍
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
| ② 天文历法化 | src/astro/*、src/cal/* | gate-terms-hko、gate-lunar-hko、gate-lunar-dayboundary、gate-moon-ganzhi、gate-mansions、gate-jieqi（慢）、gate-bazi（慢） |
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
| 二十八宿参考系 frame | true / mean | true | 距星表 |
| 二十八宿分圆 circle | modern-360 / ancient-365.25 | modern-360 | — |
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

## 验收快照（2026-12-08，ΔT 13 点并入之后）

一次跑完 `node scripts/gate-all.mjs --with-slow`：14 个门禁全部执行，退出码均为 0。

| 类别 | 数量 | 含义 |
|---|---|---|
| 判定型 | 9 | 有通过/失败判定，本次全部通过 |
| 测量型 | 5 | 只输出差异统计；退出码 0 **不等于**「无差异」 |

判定型（9）：gate-engine、gate-compass、gate-export、gate-culture、gate-mansions、gate-lunar-hko、gate-lunar-hko-lmt、gate-lunar-hko-best、gate-terms-hko。

测量型（5）：gate-lunar-dayboundary、gate-moon-ganzhi、gate-sunrise、gate-jieqi、gate-bazi。

本轮实跑得到的关键数字：

- 测试：162 项全部通过（新增 4 项 ΔT IERS 段与接缝用例）。
- ΔT 13 点并入（用户裁定）：`gate-terms-hko`、`gate-lunar-hko`、`gate-export`、`gate-engine` 判定型全部通过，`gate-lunar-dayboundary` 退出码 0；两个冻结偏差清单内容未变化，无需重新推导。详见 docs/gate-data-sources.md §9.3。
- gate-lunar-dayboundary：比对 2463 个月；`utc+8` 月首偏移 3；`beijing-lmt` 偏移 19 且月名不一致 2；`historical` 切换年 1921 / 1929 / 1933 各偏移 1（1906 四月在任何口径下都差一天）。
- gate-terms-hko 与三个 gate-lunar-hko 变体：判定型通过意味着**双向一致**——冻结清单之外的偏差为 0，清单内的偏差也没有消失（清单内容见 test/fixtures 下两个 known-deviations 文件）。
- gate-jieqi（1900–2100）：多项式 ΔT 段 3521 个时刻平均差 −8.68 秒（最大 26.91 秒 @2052 清明）；USNO 表段 1206 个平均 +0.37 秒（最大 3.69 秒 @2019 寒露）；闰秒段 97 个平均 −1.46 秒。
- gate-bazi（2000–2030，步长 3）：sect=1 与 sect=2 各比对 15128 个时刻，年/月/日/时四柱均 0 不一致。

未闭合项与待用户裁定事项见上一节与 docs/gate-data-sources.md；**所有默认口径均未经用户确认**。
