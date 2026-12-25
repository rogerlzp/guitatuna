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

- `TunerScreen` 手动暂停状态跨 Tab 持久化（上提到 `MainActivity`）；
- `SongDetailScreen` 浅色模式下剩余次级灰/黄提示字进一步拉高对比度；
- `SongDetailScreen` 顶栏/次级抽屉下沉更多进阶开关，以及 `LibraryScreen` 的「粘贴谱」收进「我的导入」。
