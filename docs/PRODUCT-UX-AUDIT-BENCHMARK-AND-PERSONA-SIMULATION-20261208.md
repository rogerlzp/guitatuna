# 袋鼠调音（DaishuTuner `main @ 47d8740`）头部对标差距分析与 6 类真实用户沉浸式评测报告

- **评估日期**：2026-12-08
- **代码基线**：GitHub `main @ 47d8740`（已包含 Phase A / B / C 提交与本地测试 APK `releases/DaishuTuner-v3.9.2-phase-abc-debug.apk`）
- **外部数据底座（Mcode）**：15,905 条一手商店评论（美区 17 款头部 App `7,766` 条含 `2,704` 条 1–2★；中国区 7 款海外 App `1,884` 条；国内 13 款 App `6,255` 条）、30 个 App Store 页面、Google Play 详情及 78 份媒体/投诉/TOS 档案。
- **代码审计底座（Agent 实查）**：逐文件实查 [MainActivity.kt](../android-app/app/src/main/java/com/guitatuna/app/MainActivity.kt)、全 8 个 UI 页面、`CatalogRepository.kt`、`AndroidManifest.xml`、`build.gradle.kts` 及 Phase B/C 新增模块实际接线情况。

---

## 一、对标全球与国内头部：我们到底还差什么？（外部数据 × 代码真相）

### 1.1 头部阵营格局与差评结构（Mcode 一手数据）

- **美区教学/曲谱类 1–2★ 差评核心**：去重后 **`65%–77%`** 集中在 **价格/曲库/课程**（Ultimate Guitar **`77%`**、Yousician **`72%`**、Chordify **`72%`**、Songsterr **`70%`**、Simply Guitar **`65%`**）；按单主题计：订阅/价格 `36.0%`、曲库/歌单 `30.1%`、课程 `26.0%`、崩溃 `13.4%`、不值/骗局 `12.8%`、试用/退款 `10.4%`、识别不准 `6.7%`、音色/音质仅 **`1.0%`**。
- **美区免费纯调音器（Fender Tune `4.79/153K`、Simply Tune `4.79/109K`）**：无内购、无广告，价格/曲库差评降至 **`17%–19%`**，差评聚焦**识别不准与稳定性**（Fender Tune 甚至存在多条「提示往紧拧导致断弦」投诉）。
- **国内市场（来音系、弹琴吧、有谱么、AI音乐学园等）**：
  - 定价高度收敛在 `¥10–30/月`、`¥68–168/年`、`¥98–498/终身`；
  - 差评主轴是 **计费扣费 + 版权删谱 + 客服失联**（弹琴吧 1–3★ 达 `21.2%`，“终身 VIP 后再卖终身 SVIP”；有谱么近 12 个月 1–3★ 从 `41.4%` 飙升至 **`68.7%`**，因社区传谱被收费且 AI 篡改原谱）；
  - 唯一造成硬件损坏的失效类是 **调音器误判导致断弦**（如 吉他调音大师 `5` 条明确断弦差评、高精度版 `5` 条、AI音乐学园亦有反馈）。

### 1.2 八维能力对标矩阵（头部 vs 袋鼠调音当前实态）

| 对标维度 | 全球/国内头部做法 | 袋鼠调音当前代码真相（`main @ 47d8740`） | 差距定性 |
| :--- | :--- | :--- | :---: |
| **1. 调音器与安全** | GuitarTuna（Google Play `1亿+`）支持 100+ 调弦、频闪视图、多种 5 弦贝斯/12 弦/班卓；Fender Tune 零广告；但头部普遍缺防断弦护栏 | **优势**：静音礼仪、搓弦琴头+阻尼动画、音分波形+推弦/延音训练、4 层 `TunerSafetyGuard`。<br>**硬伤**：只有 **8 种预设调弦**；`MainActivity.kt:732` 将引导「贝斯」错映射为 `"bass_4_standard"`（目录实际为 `"bass_standard_4"`），致新手选贝斯静默回落 6 弦吉他；无左手琴翻转；`TunerSafetyGuard` 硬编码顺/逆时针拧向（3+3 琴头有一半弦钮方向相反）；无**错拧旁弦看门狗**和**越拧越偏方向拦截**；调 Capo/A4 后界面不即时刷新目标音（`TunerScreen.kt:169`）。 | **有核心亮点，但存在硬 Bug 与半数弦钮方向风险** |
| **2. 曲库与私有导谱** | UG/Songsterr 百万级谱（支持 GP5/GPX/MusicXML/PDF/YouTube 同步）；国内来音/有谱么数万谱 | **优势**：60 首公版曲目干净合规；曲库首屏已有「导入你自己的歌」高亮卡片；支持按「我已会的和弦」反向筛歌与自动算变调夹。<br>**硬伤**：60 首中仅 **5 首 L3 旗舰**、0 首贝斯谱；后端虽已写好 `/api/import/gp`、`/api/import/musicxml`、`/api/ai/transcribe`、分轨接口，但 **手机端完全未接**，只能粘贴双行纯文本/ChordPro；且 [CatalogRepository.kt](../android-app/app/src/main/java/com/guitatuna/app/data/CatalogRepository.kt) `:173-180` 给导入曲硬编码 **全曲 C 大调假六线谱/MIDI**，并在 `:217-241` 存盘时丢失 `tab_measures` 和 `stems`（二次打开无六线谱无伴奏）。 | **战略矛尖，当前手机端实测会“丢谱+假伴奏”** |
| **3. 跟弹练琴与降维** | Yousician 真实多声部音符瀑布流、Lv.1–Lv.10 分级编配、错音提示；AI音乐学园实时弹奏纠错好评最高 | **优势**：真实区分手机外放 vs 耳机（自动静音乐器+AEC+参考信号谱减抗串音）；支持 Wait-Mode 步进。<br>**硬伤**：[SongDetailScreen.kt](../android-app/app/src/main/java/com/guitatuna/app/ui/screens/SongDetailScreen.kt) 高达 **1,967 行**，看谱前堆叠 **9+ 排控制栏**；**`AdaptiveArrangementEngine` 导入（`:81`）但零调用**，点 `Lv.1–Lv.4` 只改 `simplify = lv <= 2`（导致 Lv.1≡Lv.2、Lv.3≡Lv.4）；Wait-Mode 下不调用 `bottleneckTracker` 也不点亮 `NoteHighway` 命中块；2 小节微循环重设时 `scoreFollower` 仍跑整段而不是只循环这 2 小节；无单音指弹判音；`NoteHighwayView.kt:75` 硬编码 4/4 拍小节号（3/4 与 6/8 曲小节号全错）。 | **架构已立，但 3 个核心交互处于半接线状态** |
| **4. AI 私教与可信度** | 头部常见痛点：Chordify 承认和弦识别不完美、Simply Guitar 噪音也判对、弹琴吧翻页误判 | **优势**：后端 `OnDeviceChordCnnVerifier`（`109.5 KB` `GCNN1`，Player 05 `comp_top3 = 76.02%`）已保守接入 `ChordDetectorEngine.java`，走候选约束+低置信拒报路径。<br>**硬伤**：[CoachPhrasingEngine.kt](../android-app/app/src/main/java/com/guitatuna/app/core/CoachPhrasingEngine.kt) 在 `src/main/` **零调用**，练完后弹窗仍显示 `LearnerEngine` 原始机器文案且无 `👍/👎` 纠错反馈；海报分数最低强行保底 `880` 分（`:1793`）、课程报告硬编码准确率 `92%`（`CourseScreen.kt:428`）——有损“不瞎报、诚实克制”的品牌定位。 | **L1 模型已通，L2 教练未接线、诚实度被假保底分稀释** |
| **5. 音色引擎与音频工程** | GarageBand/Tonebridge 多效果器；Moises 免费 5 首/月分轨；头部高清采样 | **优势**：C++17 Oboe 低延迟（0 堆分配）、TSan 0 竞争、`guitar_v1.gbank` V1.3（123 CC0 音区）、Dual-Cab IR、100% 本地 WAV 录制分享。<br>**硬伤**：`AndroidManifest.xml:22` 全局禁用明文 HTTP（`usesCleartextTraffic="false"`），导致 [ProfileScreen.kt](../android-app/app/src/main/java/com/guitatuna/app/ui/screens/ProfileScreen.kt) `:126` 默认 `http://10.0.2.2:8765` 的高清音色包下载在真机与 Release 下必然失败；C++ 效果器链被隐藏在 `ENABLE_DEV_TOOLS` 后（`ToolkitScreen.kt:373`），正式用户用不到；虚拟吉他导出 WAV 用低保真 Kotlin Karplus-Strong 合成，与实时 C++ 音色不一致；`SongDetailScreen` 无真实吉他麦克风录屏/回放比较。 | **底层极强，真机触达与成品通道被锁死** |
| **6. 工具箱与乐理训练** | Fender Tune 内置 **5,000+ 和弦（含 CAGED 把位）**、**音阶库**、**鼓机律动**、五度圈；国内吉他调音大师免费带和弦图表+节拍器 | **硬伤**：[ToolkitScreen.kt](../android-app/app/src/main/java/com/guitatuna/app/ui/screens/ToolkitScreen.kt) **首张置顶卡片是开发者工程诊断页**（`Audio Engine Diagnostics · Burst/XRun/µs`）；和弦字典只有 33 吉他 + 6 尤克里里、0 贝斯、**第 5 品以上截断（`:806` `for (f in 1..4)`，致 `C#m`/`Cm` 指法残缺错误）**；无音阶库、无五度圈、无鼓机伴奏槽、无练耳测试；「快速点按挑战」全靠手点无麦克风判音。 | **工具箱偏工程展示，基础乐理齐全度低于免费头部** |
| **7. 界面人机与消费打磨** | 明暗双主题（白天强光乐谱模式）、切页保活、空状态引导、零技术术语 | **硬伤**：全局仅深色主题（户外/窗边反光难看清）；切 Tab 销毁状态（搜索词/Capo/BPM 切换即丢）；[MainActivity.kt](../android-app/app/src/main/java/com/guitatuna/app/MainActivity.kt) `:147` 在 UI 主线程同步解析 `~1.1 MB` `catalog.json`；曲库搜不到歌直接白板 `"0 首知名金曲"` 无导入引导；拼音别名只覆盖 `18/60` 首；`CourseScreen.kt:334` 标题露出了 `"WorkManager"`，且新用户默认第 1 天已完成（`:141` `d == 1`）。 | **仍带较重“内测工程原型感”** |
| **8. 上架与基建闭环** | 双端商店在架、生产级 HTTPS 遥测、自动崩溃收集 | 0 在架渠道（Google Play 404、App Store 无包、无 iOS 工程、Release 缺签名 `signingConfig`）；Release 包 `OPS_HUB_URL` 为空，遥测默认静默丢弃；`catalog.json` 仍残余 4 个 `is_premium=true` 标记。 | **发行工程尚处于未上架草稿态** |

---

## 二、6 类真实用户时空场景沉浸式模拟（结合 Mcode × 代码走查）

### 场景 1：零基础小白（大三学生 · 22 岁）
- **时空背景与心态**：周二 `22:30`，大学宿舍熄灯前 30 分钟。刚花了 ¥399 买了一把入门民谣木吉他，兴冲冲又极其忐忑——**怕凌晨外放吵到已经上床的室友，更怕第一次调 1 弦就把琴弦拧断**。手机平时静音，手边没有有线耳机。
- **真实使用轨迹与源码对照**：
  1. **开屏**：打开 App，正慌张以为会有叮咚声响彻宿舍——结果 [WelcomeSplashOverlay.kt](../android-app/app/src/main/java/com/guitatuna/app/ui/screens/WelcomeSplashOverlay.kt) `:86-89` 检测了系统静音模式，**一丁点声音都没有发出**，还贴心提示静音保护文案。**（情绪 +10，瞬间建立信任）**
  2. **选乐器直达调音**：勾选「民谣吉他」直接进入 `TunerScreen`，没有强制登录、没有弹窗要充值、也没有一上来强索麦克风权限。他轻点底部说明弹窗后才授权麦克风，看着琴头拨响 6 弦试音或自己弹响 1 弦。
  3. **真实调弦护栏**：他小心拧 1 弦 `E4`，故意拧过 `+2.2` 半音时，安全条立刻变黄提示 `张力偏高，请逆时针轻微回松`；如果一下子拉过头，变红并震动警示。
  4. **第一次翻车（方向矛盾）**：因为买的是最常见的 `3+3` 左右对称民谣琴头，左侧 6/5/4 弦与右侧 3/2/1 弦旋钮拧紧的物理转动方向**正好相反**。他调右边 1 弦 `E4` 时按屏幕指示「顺时针微调」，如果按面对琴头的视角去拧，反而越拧越紧——此时 `TunerSafetyGuard` **没有检测出音高正在往反方向跑**（缺少方向背离警报），全靠到了 `+3.5` 半音红线才急停。另外万一他看错琴钮拧了旁边的 2 弦，App 会一直停留在“音偏低请微调”却不知道他在拧旁弦。
  5. **转去练琴**：打开曲库找《小星星》，点进 `SongDetailScreen`，看到**满屏 9 排按钮**（`L2/L3`、移调、节拍、A-B、四轨、等你、Lv.1–Lv.4、免横按简化、外放增强……）瞬间发懵；点 `Lv.1 根音单拍` 想从一根弦开始弹，却发现歌词上面的和弦与伴奏音轨**还是整首 F / Em 正常和弦，跟 Lv.2 没有任何区别**；再打开工具箱想查 `Cm` 大横按怎么简化，和弦图上 5/6 品的黑点全被截掉了，显示出一个按不响的错指法（`ToolkitScreen.kt:806`）。
- **结论**：开屏静默礼仪与零弹窗是极大惊喜；但进 `SongDetailScreen` 信息过载 + `Lv.1` 未生效 + 和弦图截断，容易在 15 分钟内挫败放弃。

---

### 场景 2：预算有限的学生党（高二学生 · 17 岁）
- **时空背景与心态**：周六 `15:00`，卧室写完作业摸鱼练半小时琴。之前下过 3 款练琴 App，全在调完第 1 根弦或试听第 2 课后弹出“7 天免费试用后自动扣费 ¥198–228/年”，已经被吓出应激反应。今天**只想找周杰伦某首流行歌免费跟弹 15 分钟**，手机外放，无声卡。
- **真实使用轨迹与源码对照**：
  1. **信任击穿防线**：看到开屏明确写着「无自动续费、无广告、无登录墙」，在个人中心与曲库也没有发现任何付费锁、倒计时或小红点，好感度直接拉满。
  2. **进曲库找歌**：在搜索栏输入想要的热歌拼音缩写或歌名，没找到——**页面空荡荡只显示 `"当前歌单共 0 首知名金曲"`，连一个「未找到？点此粘贴/导入你自己的谱」的空状态按钮都没有**（`LibraryScreen.kt:483`）。就算搜公版歌，60 首里也只有 18 首配了拼音首字母检索（`:52-71`）。
  3. **发现首屏导谱卡并尝试导谱**：返回顶部点击醒目的绿色横幅「🎵 导入你自己的歌（AI 私教陪练）」，看到了诚恳的「仅保存本机、绝不上传分发」声明。他在浏览器搜到一段《晴天》双行歌词谱粘贴进去，点击「解析入库并打开」：
     - **当场爽点**：马上生成了带歌词的页面并能调速；
     - **致命 Bug 现场**：伴奏放出来的全曲伴奏与六线谱全是硬编码的 **`C 大调假和弦指法（5弦3品、2弦1品 + C和弦 MIDI）`**（`CatalogRepository.kt:173-180`），不管他贴了多少 `Em / Am / F / G`，出来的永远是 C！而且只要退回曲库再点回来（`CatalogRepository.kt:217-241` 未持久化 `tab_measures` 与 `stems`），六线谱直接变空白、伴奏直接变哑巴！如果他手头有一份同学发来的 `.gp5` 或想用手机里的 MP3 扒谱，虽然我们后端写好了，**手机界面根本没有文件选择入口**。
  4. **用内置曲外放跟弹**：转回内置《送别》，外放打开「等你模式」，惊喜地发现 App **自动把伴奏里的吉他/主音静音，只留鼓点打拍，还提示启用了外放参考谱减防串音**（`SongDetailScreen.kt:555-593`），不会因为外放响了一声自己就算过关！但遇到 `C -> F` 连续按不出、想从头练第 1 课：点进「入门课程」却发现 **Day 1 莫名其妙已经显示“已完成”**（`CourseScreen.kt:141`）。
- **结论**：无套路体验和外放抗串音极好，但**私有导谱“假伴奏+二次打开丢谱”与无 `.gp5` 入口**会直接毁掉他留下来的核心理由。

---

### 场景 3：业余爱好者下班解压（互联网运营 · 31 岁）
- **时空背景与心态**：周四 `21:15`，加完班瘫在客厅沙发，想花 `15 分钟` 闭着眼睛舒服地扫两首抒情曲《安妮的仙境 / 爱的罗曼史》，顺便用手机录一段 `15 秒` 音频发给同好群友看进度。戴着头戴有线耳机。
- **真实使用轨迹与源码对照**：
  1. **戴耳机体验**：插入耳机后，`AudioDeviceCallback` 秒切为耳机直出模式，全 4 轨（主旋律+吉他+贝斯+鼓）自动全开（`SongDetailScreen.kt:93-108`），Wave 4.1 改进后的 Bossa / 抒情扫弦不再有刺耳中频声墙，听着挺润。
  2. **触发高清音色包失败**：听说有 `15.5 MB` HD 音色包想升级一下耳朵，点右上角头像进「我的琴房」，点击「⬇ 下载并切换到高清音色包」——结果发现默认服务器写死为 **`http://10.0.2.2:8765`**（`ProfileScreen.kt:126`），且 `AndroidManifest.xml:22` 全局禁止 HTTP 明文，**真机必报错失败**，普通用户根本不知道去哪里找本地电脑服务。
  3. **录音与诊断需求**：练《爱的罗曼史》第 7 小节卡壳了两次，发现页面跳出提示或切到「等你模式」练习：
     - **卡点微循环 Bug**：切换到「等你模式」弹错几次却没自动累计到瓶颈追踪器（`SongDetailScreen.kt:597-613`）；手动点微循环跳转后，底部的 `scoreFollower` 还是跑整段和弦序列而不是循环那 2 小节。
     - **诊断无温度**：练完结束弹窗给出的还是干巴巴的一行结构化提示（`CoachPhrasingEngine.kt` 尚未接进弹窗），而且明明他刚弹漏了好几拍，成就海报却强行保底显示 **880 分 / 5 连击**（`:1793`）。
     - **无法录真实琴声分享**：想在曲谱界面录一段自己刚练会的真实木吉他弹唱回放听听——`SongDetailScreen` 根本没有实琴录音与导出功能（实琴试录藏在「弹吉他」虚拟吉他页的对话框里，还不能保存成 WAV 分享，只有点虚拟屏幕才导出低保真合成音）。
- **结论**：音乐性与耳机多轨体验很讨喜，但缺实琴录制对比、HD 包无法真机下载、海报保底假分、微循环半吊子，15 分钟的沉浸心流会被细节打断。

---

### 场景 4：全职吉他/多乐器老师（琴行教研老师 · 36 岁）
- **时空背景与心态**：周日 `14:00`，琴行 40 平米教室，连续一拖一接 4 个学员：14:00 教民谣吉他，14:45 来了一位**左手持琴的左撇子学员**，15:30 是 8 岁尤克里里小朋友，16:15 是一位学 4 弦贝斯的成人。**工具用 10 寸 Android 平板横屏架在谱架上，教室顶灯+白墙较亮**。
- **真实使用轨迹与源码对照**：
  1. **平板横屏响应极佳**：平板自动切换侧边 `NavigationRail` 导航，调音界面左右双栏分栏、曲库两列卡片、和弦图 3–4 列排版非常舒展（`ResponsiveSpec.kt` + `MainActivity.kt`），横竖旋转不断音流。**（这是比来音系、弹琴吧更工程扎实的地方）**
  2. **教左手琴学员失败**：让左撇子学员去「我的琴房」切换为 `左手琴`（`ProfileScreen.kt:842`），切完回到调音台、和弦字典、虚拟指板——**所有琴头和指板图一动不动还是右手琴**，设置完全是个空壳。
  3. **教贝斯与尤克里里连连碰壁**：
     - 换贝斯学员重新走引导选「贝斯」：由于 `MainActivity.kt:732` `"bass_4_standard"` 拼写错位，直接进了 6 弦标准吉他调音；手切到贝斯调音后想去曲库找一首哪怕最简单的贝斯练习谱：**曲库 0 首贝斯谱**，和弦字典里 **0 个贝斯指法**。
     - 给尤克里里学员打开一首尤克里里谱，点歌词上方和弦弹窗想顺便展示按法——弹出来的竟是 **6 根弦的吉他和弦框**（`SongDetailScreen.kt:1373` 未按乐器过滤）。
  4. **专业工具深度与教室强光**：教室顶灯亮，全程暗黑背景的六线谱在平板反光下对比度偏低；想拿「工具箱」给学生讲五度圈、音阶把位或开个 Funk 鼓机伴奏——结果工具箱**最上面居然占着三大块「Audio Engine Diagnostics（Burst/Buffer/XRun/µs）测试工程师诊断卡」**（`ToolkitScreen.kt:172`），而老师真正需要的**五度圈、音阶图、CAGED 多把位指法、拍型细分（八分/十六分/三连音）、节拍器弱拍重音**全都没有。更不能把课后 1 分钟微循环作业导成一份带二维码/链接的家庭练习卡（无分享/协同，只支持自用 JSON）。
- **结论**：平板自适应工程质量高、无广告打扰课堂，但在多乐器真实可用性（左手/贝斯/尤克里里弹窗）、工具专业度（五度圈/音阶/高把位和弦）与工程诊断信息外露上，目前还不足以成为老师课堂主力工具。

---

### 场景 5：有经验的资深乐手（乐队吉他手 · 27 岁）
- **时空背景与心态**：周五 `19:30`，隔音不太好的商业排练房（隔壁屋偶尔漏出鼓声与底鼓低频），20:00 要排练。他只想花 **1 分钟做两件事**：快速把备用琴调到 `Drop D` 或自定义开放调弦（`DADGAD`），休息间隙顺便试听一下 App 里的电吉他失真音色与推弦音分稳定度。
- **真实使用轨迹与源码对照**：
  1. **调弦与推弦训验惊喜**：看到调音界面里的「实时音分滚动波形 + 推弦/延音稳定度模式」（`TunerScreen.kt:611`），直观能看出推大二度时音准稳不稳，这是 GuitarTuna 没有的极客小工具，很对胃口。
  2. **找不到特殊调弦与自定义槽**：点开调弦预设，总共只有 **8 种**（民谣只有标准/Drop D/Open G/DADGAD 等寥寥几种，无全降半音 `Eb Standard`、`Open D`、`Drop C`、7 弦、更**不支持像 Fender Tune 一样自定义某几根弦并保存预设**）。切到半音阶（Chromatic）时还算能调，但缺少更精细的 **±0.5 cent 频闪（Strobe）模式** 满足精调需求。
  3. **夹了变调夹试音的小失落**：夹上 `Capo 2` 之后拨动顶部变调夹减加按钮，指针下方显示的**目标音名和目标 Hz 没有即时随 Capo 变化**，必须先点一下某根琴弦才刷新（`TunerScreen.kt:169`）。
  4. **想调电琴过载音色被阻断**：他在工具箱找不到失真/合唱/延迟效果器踏板——原来真机 C++ 多效果器踏板代码写得很好，却被包在 `if (BuildConfig.ENABLE_DEV_TOOLS)` 里（`ToolkitScreen.kt:373`），正式发布用户永远看不到；切到「弹吉他」横屏页面倒是能选 `电琴清音 / 过载`，多指滑弦、Solo 推弦手感、4 小节 Looper 叠录挺惊艳，但选伴奏曲时清单在 UI 层被 `.take(40)` 截掉了后 20 首（`VirtualGuitarScreen.kt:1543`），导出 WAV 发群友听却发现音色退化成单薄的合成音，没用到内置 `Dual-Cab IR` 真声音色（`VirtualGuitarTakeStore.kt:173`）。
- **结论**：他能一眼看出这套底层音高算法、C++ Dual-Cab 和横屏指板的功底非常硬核，但因为效果器被锁、预设偏少、导出音色不匹配及 `Take(40)` 等工程边角未收口，会被当成一个“底子惊艳但还差临门打磨的半成品玩具”。

---

### 场景 6：银发/休闲兴趣新手（退休语文老师 · 56 岁）
- **时空背景与心态**：周三 `09:30`，家里朝阳大阳台，手机屏幕开到最亮仍有反光。刚报名社区老年大学尤克里里兴趣班，最怕三件事：**误触弹窗扣费（子女嘱咐过）、字太小或按钮太多找不到回家的路、以及刚换好弦怕调断不敢下手**。
- **真实使用轨迹与源码对照**：
  1. **安全感与无扣费焦虑**：没有任何红点催促、没有诱导试用的弹窗、没有复杂账号体系，开启「新换弦保护」后只要拉偏高一点就会温和警报「当前高于目标 +1.7 半音」，大幅缓解她不敢拧旋钮的恐惧。
  2. **阳台强光可读性与交互迷失**：
     - 全局是暗夜深蓝主题（`#0B0F17` / `#131A26`），在上午阳台强光下，**小号灰字（`10sp–11sp`、`#94A3B8`）非常吃力**，尤其曲库首屏说明和 `SongDetailScreen` 顶部密密麻麻 9 排功能小胶囊，几乎看不清哪个才是“让我跟着弹这一页”。
     - 底部点进 `SongDetailScreen` 时想开麦克风校验却没校准延迟，弹窗提示 `"点击开始 10 秒实测"`——当她此前还没开过录音权限时，点确认弹出系统权限，允许后竟然**直接跳进了练琴麦克风监听，而不是回来完成刚才的 4 拍校准**（`SongDetailScreen.kt:642`），她只好再退出来重找一次校准弹窗。
     - 打开「14天入门计划」想从今天第 1 天学起，屏幕告诉她 Day 1 早就绿色打勾完成了（`CourseScreen.kt:141`）；点开提醒开关时在 Android 13/14 手机上没有申请通知权限，导致提醒其实发不出来（`CourseScreen.kt:353`）。
- **结论**：情绪友好、无扣费恐惧非常契合银发群体；最大障碍是 **亮光可读性（缺日间亮色主题+小字号密集）**、**权限回调跳转断层** 与 **9 排操控条的认知迷失**。

---

## 三、跨角色共性总结：做得最好的 6 项资产 vs 必须优先修的问题

### 3.1 真正超越或足以抗衡头部的 6 大体验资产
1. **克制而有温度的零套路入场（静默礼仪 + 零登录 + 无羞耻留存语言）**：对比全行业 `65%–77%` 的价格/续费怨言与 GuitarTuna/Simply 强弹窗，我们把最干净的第一印象做对了。
2. **真机外放参考谱减抗串音（Speaker vs Headset 自适应）**：市面上大多数入门跟弹 App 外放时一放伴奏就“自己识别自己”瞎给分；我们接入 Oboe 参考环形缓冲做动态静音与谱减，在实测环境价值极高。
3. **跨屏幕/折叠屏/平板响应式框架（`ResponsiveSpec` + `NavigationRail` + 不断音 `configChanges`）**：代码质量明显优于国内一堆“拉大后界面崩坏”的琴行系 App（如恩雅音乐、弹琴吧）。
4. **琴头划弦试听 + 实时音分轨迹/推弦训练 + 4 层防断弦保护基础**：在 `TunerScreen` 上已形成了比纯静态指针调音器更立体的手感与安全识别护栏。
5. **诚实且具实测根基的端侧 1D-CNN 候选校验思路**：不盲目堆大模型瞎给评语，用 `109.5 KB` 纯 Java 模型做候选校验与串音否决，护住了“不瞎报”的护城河。
6. **横向全屏多指虚拟吉他舞台（带弯音/扫弦/4小节Looper）+ 「按已会和弦反查曲谱」**：兼具趣味性与学以致用的练琴起点。

### 3.2 按 ROI 排序的必须修复与优化清单（P0 / P1 / P2）

#### 【P0】已写但穿帮 / 会直接劝退真机用户（建议优先 1–3 天内清零）
1. **修通私有导谱闭环**（[CatalogRepository.kt](../android-app/app/src/main/java/com/guitatuna/app/data/CatalogRepository.kt)、[LibraryScreen.kt](../android-app/app/src/main/java/com/guitatuna/app/ui/screens/LibraryScreen.kt)）：修正导入和弦全硬编码成 C 大调的逻辑（按解析出的真实和弦查和弦库生成指法与伴奏 MIDI）；持久化 `tab_measures` 与 `stems` 防二次打开丢失；增加「空搜索引导直接导谱按钮」并补齐 60 首拼音索引。
2. **把半接线的 Phase B/C 核心能力真正接通**（[SongDetailScreen.kt](../android-app/app/src/main/java/com/guitatuna/app/ui/screens/SongDetailScreen.kt)）：
   - 让 `Lv.1–Lv.4` 真正调用 `AdaptiveArrangementEngine` 更新曲谱和弦、伴奏密度与判定目标，合并多余的 `"免横按简化"` 按钮；
   - 让 `CoachPhrasingEngine` 接管课后诊断卡并显示 `👍/👎` 纠错反馈按钮；
   - 让 `PracticeMode.WAIT` 调用 `bottleneckTracker` 并只按 `loopStartBar..loopEndBar` 构建微循环（同时在 WAIT 模式下锁住底部自由播放防冲突）。
3. **修 `MainActivity.kt:732` 贝斯引导 ID 拼写错误**：`"bass_4_standard"` → `"bass_standard_4"`。
4. **修 `TunerScreen` / `TunerSafetyGuard` 高危细节**：
   - 将 Capo / A4 变化加入 `LaunchedEffect` 依赖，改 Capo 即时刷新目标音与 Hz；
   - 把硬编码「顺时针/逆时针」改为中性安全的「调高（拉紧）/ 调低（放松）」并用音高变化曲线补上 **错拧旁弦看门狗 + 反向拧紧拦截**。
5. **修 `SongDetailScreen` 延迟校准权限回调跳转错位**（`:642` 允许权限后若由校准触发应回调 `startDelayCalibration()`）、尤克里里和弦弹窗过滤 `instrument`（`:1373`）、减调六线谱品格防归零塌缩（`:1507`）以及 `NoteHighwayView.kt:75` 按 `song.beatsPerBar` 计算小节号。
6. **修 `ToolkitScreen.kt:806` 和弦图 5+ 品截断 Bug**：按和弦最低品位动态计算起始把位框（例如 `C#m` 显示 `4fr` 起始 4–7 品），不再强写 `1..4` 截断高把位横按。
7. **清理开发/内测外露元素与虚假保底分**：
   - 将 `ToolkitScreen` 置顶的 `Audio Engine Diagnostics`、重复诊断面板与 `CourseScreen` 的 `"WorkManager"` 字样仅对 `ENABLE_DEV_TOOLS` 可见（或沉入个人中心底部「工程诊断」）；
   - 去掉 `SongDetailScreen:1793` 的 880 保底分与 `CourseScreen:428` 的 92% 硬编码假分数，去掉 Day 1 默认预打卡（`:141`），补上 Android 13+ 通知权限申请。
8. **修通或诚实隐去不可用网络入口（`AndroidManifest.xml:22` & `ProfileScreen:126`）**：无正式 HTTPS 域名或 CDN 前，Release 端默认隐藏 `10.0.2.2` 内网服务器输入框，待上线 HTTPS 静态资源包与 `/api/telemetry/events` 后再统一放开。

#### 【P1】真正拉近与头部差距的高杠杆升级（1–2 周）
1. **给 `SongDetailScreen` 减负（9 排 → 极简 2 排 + 折叠抽屉）**：首屏仅保留「模式（试听/慢速/等你/原速）+ 难度（Lv.1–4）+ 播放/开麦主控」，把移调、首调简谱、外放增强、四轨混音收进一个底部抽屉或右上角设置面板，一举解决小白和银发用户的“控制栏恐惧症”。
2. **手机端打通后端 GP5 / MusicXML / 音频辅助转谱能力**：提供文件选择器调用后端（或端侧）导入 `.gp5/.xml`，彻底撑起「你自己的歌」核心定位。
3. **补齐真工具箱高频刚需**：五度圈（Circle of Fifths）、常用音阶把位图（五声音阶/大调音阶）、CAGED 多把位和弦与搜和弦框、多种拍型鼓机（Pop/Folk/Blues/Bossa 细分节奏）、真实吉他练琴对比录音与导出分享，以及真正让 `handedness == "left"` 翻转琴头与和弦指板。
4. **增加「日间亮色/护眼乐谱主题」**：解决琴行灯下与家庭阳台反光场景。
5. **释放已写好的 C++ 效果器与原生导出能力**：将 `ENABLE_DEV_TOOLS` 下的效果器链打磨后向正式用户开放（成为电琴用户的差异化亮点），并将虚拟吉他导出接入 C++ 引擎渲染以保持音色一致。
6. **异步加载 `catalog.json` 并跨 Tab 保留页面状态**：用 `Dispatchers.IO` 加载曲库防止冷启动掉帧，用共享 `ViewModel` 或 `SaveableStateHolder` 保留用户搜索词、Capo 和 BPM。
7. **公版入门库扩充 `60 → 150–200 首`（优先四和弦 + 补齐贝斯基础槽位）**：先扫清最常见公共领域练习曲与简单贝斯线。

#### 【P2】长期品牌护城河与商业发版闭环
1. **完成发行基建**：配置 Play / 国内安卓 `signingConfig` Release 签名、接入生产 HTTPS 遥测后端、落地一次性买断/明确免费配额页面。
2. **完成真机 `S1/S2/S3` 录音回归与真人吉他手盲测回收**：用实机与真实玩家反馈驱动 GuitarSet CNN 的下一轮领域自适应与音色微调。

---

## 四、真机实测新增体验改进与 Phase D Bug 清零闭环台账

> 本节记录基于真机体验反馈与多角色审计清单落地完成的代码修复、设计参数及验证结果；**所有路径均使用仓库相对链接**。

### 4.1 针对真机体验的 2 项重点体验重构

1. **开屏视觉与 Cadd9 琶音节奏延长**（[WelcomeSplashOverlay.kt](../android-app/app/src/main/java/com/guitatuna/app/ui/screens/WelcomeSplashOverlay.kt)）
   - **原痛点**：旧版首次 `1.45s` / 复访 `0.95s` 过短，且四音交错间隔过急，用户尚未看清品牌标识与听清最后一个高音余韵即切入主页。
   - **新方案**：`SplashGuitarMotif.recommendedStageDurationMs(isFirstRun)` 调整为**首次启动 `2.8s`（`2800ms`）、复访启动 `2.2s`（`2200ms`）**；Cadd9 四音分音时刻舒展为 `180 / 380 / 590 / 820 ms`，末尾增加 **`320ms` 平滑淡出** 与底部「`轻触任意处立即进入`」点击跳过提示，兼顾仪式感与效率。

2. **虚拟吉他跟随演奏「零遮挡琴弦」重排**（[VirtualGuitarScreen.kt](../android-app/app/src/main/java/com/guitatuna/app/ui/screens/VirtualGuitarScreen.kt)）
   - **原痛点**：旧版 `GuitarBodyAndFretboardStage` 在指板内部叠放右上角状态角标、右侧大号绿色扫弦提醒卡与右下角 4 个悬浮快捷按钮，直接遮盖 1–3 弦高把位区。
   - **新方案**：
     - 彻底移除指板 `Box` 内的 3 处遮挡浮层，保证 **1–6 弦可视区域 100% 无遮挡**；
     - 在指板上方独立外置状态指示条 `VirtualGuitarStageCueStrip`（当前和弦、把位、跟弹方向提示、刚触响音名），在指板下方外置操控坞 `VirtualGuitarBottomActionDock`（切换把位、向下扫、向上扫、切音、全消音），横屏与竖屏均采用外置布局；
     - 跟弹方向指引箭头下沉至 Canvas **琴弦与音孔后层**（半透明翡翠绿 `0x3D34D399`），只做余光视觉引导；Play-Along 音符轨收薄至 `trackHeight = 40.dp`；
     - 同步修复选曲下拉 `.take(40)` 截断（完整展示全部 60 首），并在切换曲目/模式/进程/节奏型时清空 `playAlongHitStates`，快捷扫弦亦触发命中反馈。

### 4.2 Phase D P0 & UX 修复闭环清单

| 编号 | 修复项与根因解决 | 修改文件 |
| --- | --- | --- |
| P0-1 | 私有导谱不再硬编码成 C 大调；新增按真实和弦生成吉他/贝斯音轨的 `buildRealMeasuresAndStems` 与 `tab_measures`/`stems` 本地持久化；搜索无果增加一键贴谱 CTA | [CatalogRepository.kt](../android-app/app/src/main/java/com/guitatuna/app/data/CatalogRepository.kt), [LibraryScreen.kt](../android-app/app/src/main/java/com/guitatuna/app/ui/screens/LibraryScreen.kt) |
| P0-2 | 接通 `AdaptiveArrangementEngine.simplifyChordForLevel` 到曲谱显示与点击查和弦、`CoachPhrasingEngine.renderLocalTemplate` 与 `👍/👎` 反馈回传；Wait 模式接入 `bottleneckTracker`、仅循环 `loopStartBar..loopEndBar` 并锁定底部自由弹奏防冲突 | [OnlineScoreFollower.kt](../android-app/app/src/main/java/com/guitatuna/app/core/OnlineScoreFollower.kt), [NoteHighwayView.kt](../android-app/app/src/main/java/com/guitatuna/app/ui/components/NoteHighwayView.kt), [SongDetailScreen.kt](../android-app/app/src/main/java/com/guitatuna/app/ui/screens/SongDetailScreen.kt) |
| P0-3 | 修复引导页贝斯调音 ID `"bass" -> "bass_standard_4"`，古典吉他引导落盘默认尼龙弦音色，并向调音/工具箱透传左手习惯 `isLeftHanded` | [MainActivity.kt](../android-app/app/src/main/java/com/guitatuna/app/MainActivity.kt) |
| P0-4 | 防断弦去掉易误导 `3+3` 琴头的「顺/逆时针」写死文案，改为中性「调高/调低」并新增 **反向拧紧拦截**（>+0.5st 连升 3 帧）与 **错拧旁弦/打滑看门狗**（>=3.5s 停滞无变化）；Capo/A4 变更即时重算目标 Hz；左手琴头镜像 | [TunerSafetyGuard.kt](../android-app/app/src/main/java/com/guitatuna/app/core/TunerSafetyGuard.kt), [TunerScreen.kt](../android-app/app/src/main/java/com/guitatuna/app/ui/screens/TunerScreen.kt) |
| P0-5 | 修复延迟实测授权回调自动启动、歌词弹窗按 `song.instrument` 过滤指法图、减调六线谱品格防负值塌缩、移除重复外放角标与虚假 `880` / `combo=5` 保底值 | [SongDetailScreen.kt](../android-app/app/src/main/java/com/guitatuna/app/ui/screens/SongDetailScreen.kt) |
| P0-6 | 修复工具箱高把位和弦 `1..4` 截断（动态 `baseFret` + 左手翻转 + `第 X 品 (Fr)` 标注）；暴露全部 5 种音色；将底层 `Audio Engine Diagnostics` 沉入 `ENABLE_DEV_TOOLS` | [ToolkitScreen.kt](../android-app/app/src/main/java/com/guitatuna/app/ui/screens/ToolkitScreen.kt) |
| P0-7 | 清理 7 天训练营 `"WorkManager"` 开发词、取消 Day 1 默认预打卡、补齐 Android 13+ `POST_NOTIFICATIONS` 授权、移除海报硬编码 `92%`；隐藏 Release 非开发端 `10.0.2.2` 内网下载按钮 | [CourseScreen.kt](../android-app/app/src/main/java/com/guitatuna/app/ui/screens/CourseScreen.kt), [ProfileScreen.kt](../android-app/app/src/main/java/com/guitatuna/app/ui/screens/ProfileScreen.kt) |
| QA-1 | 同步更新防断弦回归用例并新增真实导入小节、2 小节微循环越界防护、开屏时长单测 | [TunerRegressionSuiteTest.kt](../android-app/app/src/test/java/com/guitatuna/app/TunerRegressionSuiteTest.kt), [PhaseBCoachFeaturesUnitTest.kt](../android-app/app/src/test/java/com/guitatuna/app/PhaseBCoachFeaturesUnitTest.kt) |

### 4.3 构建与回归验证结果（Phase D 最终输出）

- **Android 单元测试与构建**（`cd android-app && ./gradlew testDebugUnitTest assembleDebug`）：`13` 个测试套件、`53` 项测试 **全部通过**（`failures = 0`, `errors = 0`, `skipped = 0`）。
- **后端与音频管线测试**（`python3 -m pytest -v studio-backend/tests/`）：**`14 passed`**（`0 failed`, `0 skipped`）。
- **本地 Debug 安装包**：[releases/DaishuTuner-v3.9.3-phase-d-ux-debug.apk](../releases/DaishuTuner-v3.9.3-phase-d-ux-debug.apk)
  - 体积：`13M`
  - SHA-256：`d4823424ed28302dcddd266b2e560db7caa08d1d7ddd98ef3fbcaba4b5dc127c`
  - 内置资产核验：`assets/models/chord_verifier_v1.gcnn`（`112096 B`）、`assets/samples/guitar_v1.gbank`（`2803324 B`）、`libguitar_engine.so`（`arm64-v8a` / `armeabi-v7a` / `x86_64`）。

---

## 五、Phase 1 战略级高 ROI 升级与真机自动滚屏 Bug 修复（DaishuTuner 2.0 对齐）

> 对照 [DaishuTuner-2.0-Personal-Guitar-Performance-Platform-Product-Strategy.md](./DaishuTuner-2.0-Personal-Guitar-Performance-Platform-Product-Strategy.md) 的 Song-to-Skill Compiler 与 First Song Success 主路线，以及最新真机实测暴露的自动滚屏视口 Bug，本轮完成以下 3 项升级与修复：

### 5.1 Bug 修复：演奏自动滚屏带动整屏上滑（仅歌词区应滚动）

- **Bug 表现**：在 [SongDetailScreen.kt](../android-app/app/src/main/java/com/guitatuna/app/ui/screens/SongDetailScreen.kt) 弹唱模式下开启「自动滚屏」后，顶部导航条、练习模式、难度阶梯、Capo 提示以及控制栏一起被滚出屏幕上边界，用户暂停/切速/查调操作极其不便。
- **根因分析**：原布局将整个根 `Column` 挂在一个全局 `.verticalScroll(scrollState)` 上，且 `LaunchedEffect(autoScroll)` 直接调用 `scrollState.scrollTo(...)`，导致顶栏与控制区连同歌词正文一起被滚动位移。
- **修复方案（三段式固定视口架构）**：
  1. **Band 1 顶部固定控制区**：返回栏、极简 2 排主控、Capo 差异透明条、卡点微循环与折叠「⚙️ 编配/混音」抽屉均移出任何滚动容器，始终钉在屏幕顶部；
  2. **Band 2 中间独立视口（`Modifier.weight(1f)`）**：「弹唱词谱」卡片内部拆为「固定卡片标题 + 置顶点击查和弦指法弹窗 + 仅包裹 `parsedScore.blocks` 的独立 `.verticalScroll(lyricsScrollState)` 容器」；六线谱/四轨/听音打分亦各自持有独立 `ScrollState`；`LaunchedEffect(autoScroll)` 严格只驱动 `lyricsScrollState`，并新增「`↺ 回顶`」按钮与自动滚动开关；
  3. **Band 3 底部固定播放条**：作为根 `Column` 末位子项永久停驻底边，不随歌词滚动，也不遮挡歌词最后一行。

### 5.2 核心能力升级：确定性 Capo 约束求解编译器 + 差异透明卡

- **确定性求解器**（[AdaptiveArrangementEngine.kt](../android-app/app/src/main/java/com/guitatuna/app/core/AdaptiveArrangementEngine.kt)）：新增 `AdaptiveArrangementEngine.compileSongPlan(...)`，在保留原调实际音高与歌曲识别度前提下枚举 `capoShift ∈ 0..7`，结合用户已掌握和弦库与当前 `Lv.1–Lv.4` 目标，按「生词和弦数、残余大横按数、非开放和弦数、变音记号、把位跨度」惩罚函数搜索最优物理变调夹夹法，输出 `CompiledSongPlan`。
- **真夹 Capo 音高与手型解耦**（[SongDetailScreen.kt](../android-app/app/src/main/java/com/guitatuna/app/ui/screens/SongDetailScreen.kt)）：把伴奏/人声实际音高偏移 `transpose` 与夹变调夹导致的按弦手型偏移 `shapeSemitones = transpose - activeCapoShift` 彻底分离——例如原曲 `E - B - C#m - G#m` 应用推荐 `Capo 4` 后，谱面、和弦弹窗与六线谱自动转为开放手型 `C - G - Am - Em`，而四轨伴奏播放及麦克风和弦校验自动补偿 `+activeCapoShift` 回实音音高，做到「人手按简单型、耳机听原调声、打分准」。
- **差异透明度**：界面紧凑展示 `✨ 建议夹 Capo X 品 · 消除 N 个大横按 · 开放和弦占比 Y%` 与「`一键应用` / `差异明细 ▾`」展开面板，逐条写明 `原谱和弦 → 编译按法 + 音乐原因` 并附「`↺ 恢复原版原调`」，绝不将替代简化版伪装成原版。

### 5.3 主控界面瘦身：`SongDetailScreen` 9 排 → 首屏 2 排 + 折叠高级抽屉

- **第 1 排**：练习模式（`①试听 / ②慢速 / ③等你 / ④原速`）+ 视图切换（`词谱 / 六线 / 四轨 / 听音`）；
- **第 2 排**：4 级自适应编配（`Lv.1 根音单拍` ~ `Lv.4 原版律动`）+ 延迟校准徽章；
- **折叠抽屉**（「`⚙️ 编配/混音`」默认收起）：收拢段落切换、`Capo -/+`、升降调 `♭/♯`、级数谱、虚拟吉他试弹及全曲和弦点按试听条。

### 5.4 验证与新 APK 产物

- **新增单元测试**（[PhaseBCoachFeaturesUnitTest.kt](../android-app/app/src/test/java/com/guitatuna/app/PhaseBCoachFeaturesUnitTest.kt)）：`testCapoConstraintCompilerSolvesBarreKeyAndExplainsDiff` 验证 `E / B / C#m / G#m` 自动求出 `Capo 4 -> C / G / Am / Em`、完全消除大横按并输出清晰差异明细，同时验证原开放调不乱加 Capo、`Lv.4` 保持原版不动。
- **Android 全量单测与打包**（`cd android-app && ./gradlew testDebugUnitTest assembleDebug`）：`13` 个测试套件 / **`54` 项测试全部通过**（`failures = 0`, `errors = 0`, `skipped = 0`）。
- **最新本地 Debug APK**：[releases/DaishuTuner-v3.9.4-phase1-compiler-ux-debug.apk](../releases/DaishuTuner-v3.9.4-phase1-compiler-ux-debug.apk)
  - 体积：`13M`
  - SHA-256：`ad61d4fab9e4607c3a9cc2b3d0aa2b5294120e855fa50ec4bcc92ede4edec642`
  - 内置资产：`assets/models/chord_verifier_v1.gcnn`、`assets/samples/guitar_v1.gbank`、`libguitar_engine.so`（3 架构）。
