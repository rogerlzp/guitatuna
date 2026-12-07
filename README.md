# GuitaTuna v3.1 Pro 全栈音乐科技系统（Android 原生 C++ NDK 版 + 微信小程序版 + AI 分轨与 GP5 制谱工作台）

> **仓库双子项目导航（Repository Overview）**
> - **核心项目 A · GuitaTuna v3.1 Pro 全栈吉他科技系统**：[`android-app/`](./android-app/) · [`miniprogram/`](./miniprogram/) · [`studio-backend/`](./studio-backend/)（详见下方第一、二节）
> - **核心项目 B · Indie Matrix 9 v2.0 独立应用与小游戏工厂矩阵**：[`indie-matrix-9/`](./indie-matrix-9/README.md)（3 大赛道 × 3 款产品 = 9 款完整 Web/PWA 应用 + 3 套微信/抖音原生小游戏工程 + 2 套 Kotlin 原生系统权限 Android 工程，详见下方第三节及 [`indie-matrix-9/README.md`](./indie-matrix-9/README.md)）

本项目是一套对标国内外一线吉他应用（GuitarTuna / Ample Guitar / Guitar Pro RSE / Ultimate Guitar / Moises.ai / 有谱么）完整落地的三端同源系统：

1. **Android 原生版 (`v3.1.0 Pro`)**：Kotlin + Jetpack Compose Material 3 + **48kHz 原生立体声混合木吉他音源与母带软限幅引擎** + **C++17 NDK 原生电箱琴效果器 (`libguitatuna_dsp.so`)**，内置 **154 首中外知名必练曲库**、6 弦独立互斥止音与 Round-Robin 轮循、调音音高滚动轨迹与失踪基频重建、专业六线谱技法符号、抢拖拍与闷弦诊断、**7 天零基础闯关课程树**、**琴行老师微信群作业口令码**与 **1080P 练琴战报海报生成**。兼容 **Android 7.0 ~ Android 15** 全尺寸手机、折叠屏与平板。
2. **微信小程序版 (`v3.1`)**：内置全部 **154 首知名曲库**、211 字节 WebAssembly 调音算子、零底噪受限带宽混合木吉他波导 + 6 弦互斥止音 + 母带动态压缩器、7 天闯关与微信群分享战报，**全包总体积仅 ~1.07 MB**（远低于微信 2 MB 主包上限）。
3. **后台「AI 四轨分轨 + GP5/MusicXML/网谱解析 + 可视化制谱台」(`studio-backend/`)**：支持**真歌 AI 四轨分离（剥离原曲吉他生成纯伴奏轨，对标 Moises.ai）**、原生导入 **Guitar Pro (`.gp3/.gp4/.gp5`)** 二进制乐谱、导入 `MusicXML`、一键粘贴双行网谱及音频自动扒和弦打轴。

---

## 一、 v3.0 Pro 全景核心能力矩阵

| 模块领域 | 已落地的核心技术与产品能力 |
| :--- | :--- |
| **1. 工业级调音台** | `MPM (NSDF)` 抛物线亚采样插值 + **失踪基频重建（HPS 子谐波补偿，即使手机麦克风完全录不到 40~85Hz 基频也能靠 2f0/3f0 精准反推）** + **实时音分滚动轨迹波形带** + 延音稳定度 `%` + 防断弦松弦警报 |
| **2. 录音棚级木吉他音源与 C++ 效果器** | **受限带宽谐波模态波表 + 频率自适应物理波导 + 4 档 Round-Robin 轮循 + 6 弦独立互斥消音 + Martin 三段箱体共鸣 + 48kHz 立体声声场与 C1 母带软限制**；Android 内置 **C++17 NDK 分数插值合唱/过载/延迟/混响与 48kHz 高清内录回放** |
| **3. 154首曲库与全格式导谱** | 内置 9 大分类 **154 首中外知名金曲**（含从 `canon.gp5` 原生直解的《Canon Rock》）；支持**手机端一键粘贴双行网谱（中英文双宽自动对齐）**、后台导入 **`.gp3/.gp4/.gp5`** 及 **`.xml/.mxl` MusicXML** |
| **4. 专业六线谱与分轨跟弹** | 渲染 **击勾弦(`⌒h/⌒p`)、滑音(`/s`)、推弦(`⤴b`)、揉弦(`~`)、泛音(`◇`)与扫弦方向箭头(`↓↑`)**；支持 A-B 小节慢练循环、四轨独立静音混音、**毫秒级抢拖拍(`EARLY/PERFECT/LATE`)判定与逐弦闷音手型诊断** |
| **5. AI 真歌去吉他四轨分离** | 后台 `stem_separator.py` 基于 **HPSS 谐波打击乐中值滤波 + Mid/Side 声像共振峰掩码**，秒级将上传歌曲拆分为 `Vocals / Guitar / Bass / Drums` 及 **`去吉他纯伴奏轨`** |
| **6. 7天闯关与琴行增长飞轮** | **零基础 7 天弹出《平凡之路》闯关地图**；**琴行老师微信群作业口令码 (`GT3:...`)** 一键布置慢速免横按作业；一键生成 **1080×1440 高清练琴通关战报海报** 存入系统相册并唤起微信分享 |

---

## 二、 快速安装与启动指南

### 1. Android 手机直接安装 (`v3.1.0 Pro`)
* **正式签名全架构通用安装包**（内置 `arm64-v8a` / `armeabi-v7a` / `x86_64` 原生 C++ 动态库）：
  `releases/GuitaTuna-v3.1.0-pro-universal.apk`（可直接覆盖升级旧版本）
* **USB 命令行直装**：
  ```bash
  ~/Library/Android/sdk/platform-tools/adb install -r /Users/zhengpingli/work/guitatuna/releases/GuitaTuna-v3.1.0-pro-universal.apk
  ```

### 2. 微信小程序运行
使用**微信开发者工具**直接导入 `/Users/zhengpingli/work/guitatuna/miniprogram`，AppID 选择「测试号」即可编译预览或手机扫码真机体验。

### 3. 后台 AI 四轨分离与 GP5/MusicXML 制谱工作台
```bash
cd /Users/zhengpingli/work/guitatuna/studio-backend
/Users/zhengpingli/miniconda3/bin/uvicorn app:app --host 0.0.0.0 --port 8788
```
浏览器访问 **`http://127.0.0.1:8788`** 即可体验：
* **「🎛️ AI 去吉他四轨分离」**、**「🎸 导入 GP5」**、**「📄 导入 MusicXML」**、**「📋 粘贴网谱一键导入」** 与 **「✨ AI 听歌自动扒和弦打轴」**。

---

## 三、 Indie Matrix 9 v2.0 · 爆款应用与小游戏工厂矩阵（`indie-matrix-9/`）

对标 **Bending Spoons / 杭州睿琪软件 (Glority) / 海彼 Habby / Voodoo** 工业化架构打造的独立应用与小游戏赛马矩阵，集成了统一 SQLite 云端中台、高转化诊断式 Onboarding 与 A/B 付费墙 SDK、老板漏斗 BI 大盘，并同步产出 **微信/抖音原生小游戏工程** 与 **Android 系统底层权限原生工程**。

### 1. 三大赛道 9 款完整应用总览

| 编号 | 赛道归属 | 产品名称 | 对标竞品 / 需求来源 | 核心能力与 v2.0 工业化升级 | 交付形态 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **01** | 应用市场爆款 | **食安秒扫 SafeBite** | `Cal AI` / `Yuka` | 六维忌口画像（痛风/控糖/过敏原）+ 140+ 配料毒理库 + **EAN-13 条码云端秒查与用户众包补录飞轮** | Web / PWA ([`apps/01-diet-scanner`](./indie-matrix-9/apps/01-diet-scanner/)) |
| **02** | 应用市场爆款 | **硬核断网锁 BrickLock** | `Quittr` / `Brick` / `Opal` | 玄关物理信物 + 45字禁粘贴誓言锁 + 多巴胺戒断 5 阶段恢复进度 + **Android 无障碍真锁机 / `UsageStatsManager` / NFC 一碰解锁 / 桌面小组件** | Web + Android 原生 ([`apps/02-focus-brick`](./indie-matrix-9/apps/02-focus-brick/) / [`brick-lock-apk`](./indie-matrix-9/native-android/brick-lock-apk/)) |
| **03** | 应用市场爆款 | **滑滑清相册 SwipePurge** | `SwipeWipe` | 端侧 8×8 dHash 连拍聚类 + 拉普拉斯模糊检测 + 探探式左滑删废片 + **Android `MediaStore` 真机扫描与物理批量删图（零联网权限）** | Web + Android 原生 ([`apps/03-swipe-clean`](./indie-matrix-9/apps/03-swipe-clean/) / [`swipe-purge-apk`](./indie-matrix-9/native-android/swipe-purge-apk/)) |
| **04** | 超休闲小游戏 | **榫卯打螺丝 Screw Jam** | 微信《打螺丝》/ `Screw Jam` | 2D 刚体单钉摆动与坠落物理 + 逆向验证 50 关 + **「鲁班古建营造司」6 阶局外修缮养成** + 全服云榜 | Web + 微信/抖音原生包 ([`apps/04-luban-screw`](./indie-matrix-9/apps/04-luban-screw/) / [`04-luban-screw-wx`](./indie-matrix-9/wechat-minigames/04-luban-screw-wx/)) |
| **05** | 超休闲小游戏 | **抓大鹅·童年小卖部** | 《抓大鹅》/ `Goods Sort` | 多层立体杂物拨动翻找 + 陀螺仪摇一摇颠锅 + 30 种怀旧图鉴 + **90年代小卖部经营 & 15级通行证** + **全国省份战力云总榜** | Web + 微信/抖音原生包 ([`apps/05-goose-market`](./indie-matrix-9/apps/05-goose-market/) / [`05-goose-market-wx`](./indie-matrix-9/wechat-minigames/05-goose-market-wx/)) |
| **06** | 超休闲小游戏 | **工位背包保卫战** | 《花园特攻》/《背包乱斗》 | 5×5 异形多联骨牌旋转收纳 + 二合一升阶羁绊 + 职场弹幕割草 + **5 阶职级晋升天赋树 & 装备盲盒十连抽** | Web + 微信/抖音原生包 ([`apps/06-desk-backpack`](./indie-matrix-9/apps/06-desk-backpack/) / [`06-desk-backpack-wx`](./indie-matrix-9/wechat-minigames/06-desk-backpack-wx/)) |
| **07** | Reddit 痛点刚需 | **脑雾破冰 Unfreeze** | `r/ADHD` / `Goblin.tools` | 微信聊天流 Brain Dump 秒拆 + 5 级辣椒微步 + Time Timer 红色消逝圆盘 + 4 级渐进连环夺命提醒链 + 社恐语气判官 | Web / PWA ([`apps/07-adhd-unfreeze`](./indie-matrix-9/apps/07-adhd-unfreeze/)) |
| **08** | Reddit 痛点刚需 | **毛孩子喂药看板 PawSync** | `r/SomebodyMakeThis` | 多宠早中晚分组看板 + 2 小时防重喂强拦截 + 余药库存预警 + 一键宠托交接长图 + **6 位家庭房间码多机实时云同步** | Web + 云看板 ([`apps/08-pawsync-meds`](./indie-matrix-9/apps/08-pawsync-meds/)) |
| **09** | Reddit 痛点刚需 | **消课印章本 PunchPass** | `r/AppIdeas` | 零抽成独立私教台账 + Canvas 压感平滑签字与朱砂红章盖戳 + 咖啡集点卡 + **学员免安装云端实时核对链接 (`pass.html`)** | Web + 云核对页 ([`apps/09-lesson-ledger`](./indie-matrix-9/apps/09-lesson-ledger/)) |

### 2. v2.0 工业化三大基础设施亮点
1. **统一 SQLite 云端中台 + 高转化增长漏斗 SDK**：[`backend/cloud_api.py`](./indie-matrix-9/backend/cloud_api.py) 与 [`sdk/matrix-factory-sdk.js`](./indie-matrix-9/sdk/matrix-factory-sdk.js) 为 6 款工具接入 3 步痛点诊断 Onboarding、3 天免费试用时间轴 vs 终身买断 A/B 付费墙实验，并在总控台 [`portal/index.html`](./indie-matrix-9/portal/index.html) 提供老板漏斗 BI 赛马大盘及免安装云端协同页 [`portal/pass.html`](./indie-matrix-9/portal/pass.html)。
2. **混合休闲局外养成 + 微信/抖音原生直出工程**：3 款小游戏均补齐了长线 Meta-Game 养成，同时输出了单包体积仅 `107.7 ~ 129.0 KB`（远低于微信 2 MB 主包红线）、已封装 `wx.createRewardedVideoAd` 的原生小游戏包（[`indie-matrix-9/wechat-minigames/`](./indie-matrix-9/wechat-minigames/)）。
3. **Kotlin + Jetpack Compose 原生系统级权限工程**：[`native-android/swipe-purge-apk/`](./indie-matrix-9/native-android/swipe-purge-apk/)（`MediaStore` 物理删图）与 [`native-android/brick-lock-apk/`](./indie-matrix-9/native-android/brick-lock-apk/)（`AccessibilityService` 前台拦截 + `UsageStatsManager` + `NfcAdapter` 物理刷卡解锁 + 主屏幕小组件）。

### 3. 一键启动与验收

```bash
cd indie-matrix-9
python3 serve.py --port 9090
```
* 浏览器打开 `http://127.0.0.1:9090/portal/` 体验总控演播中心、老板漏斗 BI 与全部 9 款应用。
* 执行 `python3 verify_all.py` 可一键校验全部 JS 语法、微信小游戏包体红线、云端 SQLite 接口联调及签名状态。
* 完整矩阵架构、目录树与 Android APK 从源码构建说明请参见：[`indie-matrix-9/README.md`](./indie-matrix-9/README.md) 与 [`9款爆款与痛点应用_全景立项与变现手册.md`](./indie-matrix-9/docs/9%E6%AC%BE%E7%88%86%E6%AC%BE%E4%B8%8E%E7%97%9B%E7%82%B9%E5%BA%94%E7%94%A8_%E5%85%A8%E6%99%AF%E7%AB%8B%E9%A1%B9%E4%B8%8E%E5%8F%98%E7%8E%B0%E6%89%8B%E5%86%8C.md)。
