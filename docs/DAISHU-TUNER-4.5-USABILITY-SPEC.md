# 袋鼠调音（DaishuTuner `v4.5`）第一性原理易用性重构与 Cursor 联合评审记录

> **日期**：2026-12-25  
> **联合参与**：Antigravity × Cursor (`agent --mode=ask`)  
> **目标基线**：承接 `v4.4.x-rc1`（`com.daishu.tuner`），保持零 `INTERNET` 权限、零广告、全功能离线优先与全部历史测试兼容不变。

---

## 一、第一性原理物理约束（一切交互减法的唯一标尺）

抱吉他使用手机的真实条件只有三条：
1. **双手被琴占用**：没有多余的手去点小按钮、翻多层抽屉、滑列表找开关。
2. **手机在 50–80 cm 外（谱架 / 桌面 / 大腿）**：`10–13sp` 的辅助文字与工程指标根本看不清。
3. **新手不懂工程词与乐理黑话**：不懂 `cents / Hz / Capo / WAIT / Oboe / XRun / MusicXML / SHA-256`。

---

## 二、已落地的 P0 + P1 核心改造清单

| 优先级 | 改造项 | 落地文件 | 关键变更 |
| :---: | :--- | :--- | :--- |
| **P0** | 冷启动固定进调音台 | `MainActivity.kt` · `UsabilityPolicy.kt` | 常规冷启动统一落到 `tuner`，强化「点开就能调」肌肉记忆 |
| **P0** | 首次引导压成一屏直选乐器 | `WelcomeSplashOverlay.kt` | 取消 2.8 秒强制舞台动画与二次意图问卷；选完乐器即进调音（回放欢迎保留舞台动画；`recommendedStageDurationMs` 兼容单测不变） |
| **P0** | 调音页零点按自动听音 + 70 cm 大字 | `TunerScreen.kt` · `MainActivity.kt` | 新增 `isActiveForeground = !showSplash`，Splash 关闭与 `ON_RESUME` 时已授权自动开麦；取消外层预确认弹窗；主指令字号升至 `19sp` ExtraBold、下一弦提示 `14sp` Bold；默认隐藏 `cents / Hz` 到高级设置；安全卡片仅在真实触发风险时展开 |
| **P0** | 曲库点歌默认慢速等你 + 移除强制校准墙 | `LibraryScreen.kt` · `SongDetailScreen.kt` | 曲库默认 `0.75x + WAIT`；进入等你模式且有权限时自动 `startGameMic()`，`ON_RESUME` 自动恢复；移除开麦前的强制延迟校准拦截 |
| **P0** | 练琴页谱架大字号 + 真白底纸感 + 可视化指法图 | `SongDetailScreen.kt` · `SongDetailComponents.kt` | 返回键扩大至舒适热区（`15sp` + `12dp` 纵距）；顶栏移出 `MusicXML` 导出；歌词 `20–22sp`、和弦 `17sp` ExtraBold；修复 `lyrics / tab / stems / game` 与伴奏标题硬编码深色/白字，实现真白底黑字；点和弦弹可视化 `ChordDiagramMiniView` 指板图（取代弦品数组文本） |
| **P0** | 虚拟吉他默认竖屏 + 大触控区 + 中文底栏 | `MainActivity.kt` · `VirtualGuitarScreen.kt` | `guitarPreferLandscape` 默认改 `false`（不再在谱架上强制横屏翻机）；调式键升至 `44×36dp`、和弦块 `68×44dp`；底栏 `↓ ↑ 🤜 ✋` 改为 `↓ 下扫 / ↑ 上扫 / 🤜 切音 / ✋ 止音`（`44dp` 高）；扫弦步误点单弦给出明确滑动方向提示 |
| **P0** | 研发工具收进 5 连击开发者门 + 乐器同步定弦 | `ProfileScreen.kt` · `MainActivity.kt` | 偏好页移除 `Oboe · outputRoute`；`JSON 签收` 与 `76 WAV QA` 移入 `devDiagUnlocked`；普通设置只留白话「校准手机麦克风（16 秒）」且隐藏 `S1/S2/S3/Soak` 与 JSON 分享；偏好改乐器同步更新 `selectedTuningId` 与 `guitarInstrument` |
| **P1** | 曲库默认按用户乐器筛选 + 补贝斯芯片 + 精选/试弹闭环 | `LibraryScreen.kt` · `UsabilityPolicy.kt` | 默认按 `guitar / ukulele / bass` 筛选并补齐贝斯芯片；精选区随当前乐器动态显示；列表行内真正绘出 `📱` 试弹直达虚拟吉他按钮；精选与主列表统一走 `0.75x + WAIT` |
| **P1** | 「等你模式」底部主按钮改为实用「听一下和弦」 | `SongDetailScreen.kt` | 不再是仅弹 Toast 的假死按钮 |
| **P1** | 左手模式真正接入虚拟吉他 + 把位窗口正名 | `VirtualGuitarScreen.kt` · `UsabilityPolicy.kt` | `isLeftHanded` 真正镜像弦序（绘制/触控/扫弦/高亮同步）；`startFret = 0` 的窗口标签修正为 `"0–5"` |

---

## 三、Antigravity × Cursor Peer Code Review（互评互审闭环）

首轮代码落盘后，邀请 **Cursor (`agent --mode=ask`)** 对 9 个变动文件执行严格只读审查，共命中 **7 个真实缺陷（全部已逐一核实并修复）**：

| 编号 | 严重度 | Cursor 命中问题 | 核实与修复动作 |
| :---: | :---: | :--- | :--- |
| **R1** | **P0** | `SongDetailScreen.kt` 伴奏页卡片已改白底 `sheetCardColor`，但标题仍写死 `Color.White`（白字白底看不见） | **已修复**：改为 `sheetPrimaryText` |
| **R2** | **P1** | `TunerScreen.kt` 首启 `LaunchedEffect(Unit)` 被 Splash 盖住，走完引导后不再触发自动开麦 | **已修复**：增加 `isActiveForeground = !showSplash` 传入，改为 `LaunchedEffect(isActiveForeground)` |
| **R3** | **P1** | `SongDetailScreen.kt` 等你模式未自动开麦，且 `ON_STOP` 停麦后缺 `ON_RESUME` 自动恢复 | **已修复**：新增 `LaunchedEffect(song.id, viewMode, practiceMode, canFollow)` + `ON_RESUME` 恢复 |
| **R4** | **P1** | `LibraryScreen.kt` 中 `onOpenVirtual` 传给了 `LibrarySongListRow` 但从未渲染按钮 | **已修复**：行内增加 `📱` 试弹按钮直接呼出虚拟吉他 |
| **R5** | **P1** | `LibraryScreen.kt` 缺 `"bass"` 芯片，且默认 `"guitar"` 过滤导致精选区块被隐藏 | **已修复**：补齐贝斯芯片；精选区随当前乐器展示并统一 `0.75x + WAIT` |
| **R6** | **P1** | `ProfileScreen.kt` 普通校准入口仍打开带 `S1/S2/S3/Soak` 和自动分享 JSON 的签收对话框 | **已修复**：`AcousticSignOffCaptureDialog` 新增 `developerMode: Boolean`，普通用户隐藏工程场景且关闭自动 JSON 分享 |
| **R7** | **P1** | `VirtualGuitarScreen.kt` 传入的 `isLeftHanded` 为死参数 | **已修复**：按 `isLeftHanded` 统一镜像 `stringsLowToHigh`，联动绘制、触控与扫弦 |
| **B1** | 编译 | `SongDetailComponents.kt` 缺 `import androidx.compose.foundation.layout.width` | **已修复**：补齐 import |

---

## 四、70 cm 椅背真机验收清单

1. **零点按调音**：手机放 70 cm 外椅子上、双手抱琴，已授麦克风权限时冷启动 → 直接拨弦出读数（**0 次必须点击**）。
2. **远距一眼可读**：70 cm 外不凑近，能一眼看清「该拨第几弦 / 拧紧还是放松 / 当前要按什么和弦」。
3. **5 秒开练**：曲库点开入门曲 → 5 秒内已处于 `0.75x + 等你弹第一个和弦 + 麦克风已开启`，不弹窗逼校准。
4. **真白底谱面**：切浅色模式后，词谱、六线、伴奏、跟弹全部为高对比白底深字，无白字白底。
5. **设置页清爽**：普通用户浏览 4 个 Tab 无 `Oboe / XRun / JSON / 76 WAV` 噪点；连点版本号 5 次后全部研发工具正常可用。

---

## 五、后续可选 P2 收口项

- ~~`TunerScreen` 手动暂停状态跨 Tab 持久化（上提到 `MainActivity`）~~（**已在 §六 完成**）；
- `SongDetailScreen` 浅色模式下剩余次级灰/黄提示字进一步拉高对比度；
- `SongDetailScreen` 顶栏/次级抽屉下沉更多进阶开关，以及 `LibraryScreen` 的「粘贴谱」收进「我的导入」。

---

## 六、枫木与乌木制琴工台视觉系统 & 零滚动单屏调音升级（Antigravity × Cursor 二轮联合闭环）

### 6.1 与 `MakamTuner` 的 Apple 4.3 视觉隔离 & 70–80 cm 对比度核验

新增 [`DaishuLuthierPalette.kt`](../android-app/app/src/main/java/com/guitatuna/app/ui/DaishuLuthierPalette.kt)，采用冷炭乌木 + 象牙白 + 镍银硬件 + 枫木蜂蜜色系，彻底告别 `#0B0F17` / `#10B981` 深蓝灰 AI 模板味，并与 `MakamTuner` 的暖红褐胡桃木/羊皮纸/黄铜体系拉开明确行业与产品差异：

| 维度 | `DaishuTuner`（枫木乌木工台） | `MakamTuner`（乌德琴坊） |
| :--- | :--- | :--- |
| 背景 / 卡片 | 冷炭乌木 `#121110 / #201D1B`（边框 `#6B5848`） | 暖胡桃木 `#1A100A / #2A1910`（边框 `#523522`） |
| 主字 / 辅字 | 象牙白 `#F5EFE6`（~14.7:1）/ 镍银 `#C5C9CE`（~10.1:1）/ 灰 `#A89D91` | 羊皮纸 `#F3E6CA` / `#D7C39E` / `#A38C6B` |
| 五金强调 | 枫木蜂蜜 `#D7B48A`（~8.6:1）+ 镍银空心轴环 | 车削黄铜 `#C9A24D` + 黄铜实心轴帽 |
| 准音 / 警戒 | 松针绿 `#2F9E66`（弧）/ `#47C284`（字，~7.5:1）；朱红 `#C83E2B`（弧）/ `#F06E58`（字） | 青玉 `#2F9E77` / `#4CC39A`；朱漆 `#C23B2B` / `#E05D4B` |
| 下半区签名模块 | 拟真吉他琴头 + 可划拨振动琴弦 + 左右弦钮 | 横滑弦组胶囊 + Holdrian Koma / 频闪条 |
| 矢量图标 | `DaishuInstrumentGlyph` / `DaishuWorkbenchGearGlyph` / `DaishuMicGlyph` / `DaishuAlertGlyph` | `LuthierTabGlyph` |

> **护栏**：`GuitaLightColorScheme` 与 `SongDetailScreen` 浅色白纸谱面（`#F8FAFC` / `#FFFFFF` / `#CBD5E1` / `#0F172A`）严格保持不变；`SplashGuitarMotif` API 与 `LearnerModels` 默认头像 `🎸` 均未改动。

### 6.2 零滚动单屏架构与高度/字号缩放预算

- 移除 `TunerScreen` 根布局 `verticalScroll`，顶栏合并为单行 `44dp` 工具条（乐器/调弦选择 + 拾音/去设置按钮 + 齿轮设置图标配非默认状态小圆点）。
- `ResponsiveSpec.kt` 新增纯 JVM `computeResponsiveSpec(widthDp, heightDp, fontScale)` 分档：
  - `360×640dp`（紧凑高度）：`tunerNoteFontSp = 64`、`headstockCanvasHeight = 112dp`、`headstockPegMinHeight = 38dp`；
  - `390×844dp`（主流竖屏）：`tunerNoteFontSp = 72`、`headstockCanvasHeight = 164dp`、`headstockPegMinHeight = 44dp`；
  - `fontScale >= 1.2f`：自动降级为紧凑高度并按比例收敛主音名字号，琴头弦钮隐藏 Hz 仅保留 `✓`；
  - 横屏/折叠屏/平板（`isTwoPaneTuner`）：表盘与琴头左右双栏并排，无纵向裁切。
- 指针阻尼升级为油阻尼弹簧 `spring(dampingRatio = 0.85f, stiffness = 280f)`；表盘内置 `+15c..+50c` 朱红过张力危险弧（与刻度 `292.7°..345.6°` 像素对齐）及 `>= 18c` 轻震动阻尼墙（`1200ms` 冷却）。
- 状态槽互斥防堆叠：风险提示取代单行状态字，全弦调准条原地替换新手提示行（不额外撑高）。

### 6.3 Antigravity × Cursor 二轮 Peer Code Review 闭环

代码完成后由 **Cursor (`cursor-agent --mode ask`)** 执行严格只读审查，共命中 **9 项真实缺陷，已全部核实修复**：

| 编号 | 严重度 | Cursor 命中问题 | 修复动作 |
| :---: | :---: | :--- | :--- |
| **C1** | **P1** | 全弦调准完成条的长歌名 CTA 无 `weight` 约束，会挤压/裁切左侧文案与「重调」按钮 | 左侧 `weight(0.95f)`、主 CTA `weight(1.05f)` 省略号截断，副按钮与重调 `wrapContentWidth()` |
| **C2** | **P1** | `gaugeCard` 整体挂 `64f` **px** 水平滑动切弦手势，轻触 CTA/重调易误触发拨弦与 `1500ms` 静音 | 手势限缩至表盘 `Box`，阈值改为 dp（`64.dp.toPx()`） |
| **C3** | **P1** | `computeResponsiveSpec` 未纳入 `fontScale`，`360×640 @ 1.3×` 时表盘被挤压、曲线叠加层遮挡弧线 | 纳入 `fontScale` 分档与字号收敛；紧凑屏隐藏叠加轨迹；高字号下弦钮加宽至 `74dp` 并隐藏 Hz |
| **C4** | **P1** | 左手模式下仅调换左右弦钮列，琴头画布与滑弦命中未镜像，导致弦钮与琴弦错位 | 画布绘制与 `pointerInput` 滑弦命中同步按 `isLeftHanded` 镜像索引 `n - 1 - idx` |
| **C5** | **P1** | 浅色模式下自定义调弦弹窗 `OutlinedTextField` 未指定配色，出现深底黑字 | 显式传入 `OutlinedTextFieldDefaults.colors(...)` 乌木底象牙白字 |
| **C6** | **P2** | `micPermissionDenied` 仅用 `remember`，切 Tab 返回后丢失「去设置开启」状态 | 改为 `rememberSaveable` |
| **C7** | **P2** | 乐器选择与调音设置全屏 `Dialog` 缺失 `statusBarsPadding()` / `navigationBarsPadding()` | 在两个 Dialog 根 `Column` 补齐系统栏 insets |
| **C8** | **P2** | `LibraryScreen` 筛选计数与行箭头仍用 `#64748B`（乌木底约 `3.5:1`） | 切换为 `DaishuLuthierPalette.NickelMuted` |
| **C9** | **P2** | `WelcomeSplashOverlay` 与 `LibraryScreen` 残留裸 Emoji 与旧翡翠色，与 `MakamTuner` 拉距不足 | 替换为 `DaishuInstrumentGlyph` 与 `MapleHoney` / `PineBright` / `EbonyInk` 色系 |

### 6.4 构建与测试验证证据

- **单元测试**：`./gradlew testDebugUnitTest testReleaseUnitTest` → `33 suites, 182/182 tests, 0 failures, 0 errors, 0 skipped`（含新增 `computeResponsiveSpec` 高度与 `fontScale` 分档单测）。
- **签名 Release 构建**：`./gradlew testReleaseUnitTest assembleRelease bundleRelease` → `BUILD SUCCESSFUL in 2m 23s`（R8 混淆与 `lintVitalRelease` 均通过）。
- **产物哈希与权限**：见 [`PLAY-STORE-RELEASE-PACK.md`](PLAY-STORE-RELEASE-PACK.md) §6（`aapt2` 复核仍为 **ZERO `android.permission.INTERNET`**）。
