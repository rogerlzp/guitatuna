# GuitaTuna v3.4.0-beta1 音乐科技与工具矩阵系统（Android 原生版 + 微信小程序版 + 制谱工作台）

> **仓库双子项目导航（Repository Overview）**
> - **核心项目 A · GuitaTuna v3.4.0-beta1 吉他调音与练琴系统**：[`android-app/`](./android-app/) · [`miniprogram/`](./miniprogram/) · [`studio-backend/`](./studio-backend/)（详见下方第一、二节）
> - **核心项目 B · Indie Matrix 9 v2.0 独立应用与小游戏原型矩阵**：[`indie-matrix-9/`](./indie-matrix-9/README.md)（3 大赛道 × 3 款产品 = 9 款 Web/PWA 应用原型 + 3 套微信兼容小游戏工程 + 2 套 Kotlin 原生 Android 工程，详见下方第三节及 [`indie-matrix-9/README.md`](./indie-matrix-9/README.md)）

本项目是一套围绕吉他调音与练琴场景构建的三端同源原型系统（目标对标 GuitarTuna / Ample Guitar / Guitar Pro 等产品体验；**当前为技术原型与本地构建物，尚未上线应用商店，未接入真实广告与线上用户数据**）：

1. **Android 原生版 (`v3.4.0-beta1`)**：Kotlin + Jetpack Compose Material 3 + **C++17 / Google Oboe 低延迟混音内核 (`libguitar_engine.so`) + `GPL1` 960-PPQ 调度器 + 1024-pt Short Body IR 卷积 + CC0-1.0 `.gbank` V1.1 采样库（107 音区：3 力度层钢弦吉他 + 古典尼龙 + 原生指弹贝斯 + 真实原声鼓组）** + **C++17 NDK 效果器 (`libguitatuna_dsp.so`)**，内置 **18 首纯净公有领域曲库**（含 5 首 L3 逐音精修旗舰曲）、**Audio Engine Diagnostics 诊断面板 & OTA 热更新通道**、**7 天零基础闯关课程树**与 **1080P 练琴战报海报生成**。
2. **微信小程序版 (`v3.2`)**：内置 **19 首纯净公有领域曲库**、WebAssembly 调音算子、分数延迟双极化木吉他合成 + 6 弦互斥止音 + 动态压缩器、7 天闯关与分享战报，全包体积约 ~1.0 MB（低于微信 2 MB 主包上限）。
3. **后台「传统信号处理分轨 + GP5/MusicXML/网谱解析 + 制谱台」(`studio-backend/`)**：基于 **HPSS 谐波打击乐分离与声像共振峰掩码** 的四轨分离（传统 DSP 方法，非深度学习模型），支持导入 **Guitar Pro (`.gp3/.gp4/.gp5`)**、**MusicXML** 与双行网谱解析。

---

## 一、 v3.2 核心技术能力清单

| 模块领域 | 代码已落地的核心技术与产品能力 |
| :--- | :--- |
| **1. 高精度调音台** | `MPM (NSDF)` 抛物线亚采样插值 + **失踪基频重建（HPS 子谐波补偿，改善手机麦克风低频衰减场景）** + **实时音分滚动轨迹波形带** + 延音稳定度 `%` + 防断弦松弦警报 |
| **2. v3.2 混合木吉他音源与 C++ 效果器** | **1 阶 Thiran 全通分数延迟波导（全指板音准误差 < 0.5 音分）+ 双极化耦合琴弦模型 + 带通拨片摩擦瞬态 + 8 模态 Dreadnought 箱体共鸣滤波组 + 多采样插槽**；Android 内置 C++17 NDK 分数插值合唱/过载/延迟/混响 |
| **3. 19 首公版曲库与多格式导谱** | 默认构建仅保留 **19 首纯净公有领域传统曲目**（规避未授权版权歌风险）；支持手机端粘贴双行网谱（个人本地练习）、后台导入 `.gp3/.gp4/.gp5` 及 `.xml/.mxl` |
| **4. 六线谱与分轨跟弹** | 渲染击勾弦(`⌒h/⌒p`)、滑音(`/s`)、推弦(`⤴b`)、揉弦(`~`)、泛音(`◇`)与扫弦方向箭头(`↓↑`)；支持 A-B 小节慢练循环、四轨独立静音混音、抢拖拍判定与逐弦闷音诊断 |
| **5. 传统信号处理四轨分离 (HPSS)** | 后台 `stem_separator.py` 基于 **HPSS 谐波打击乐中值滤波 + Mid/Side 声像共振峰掩码** 将歌曲拆分为 `Vocals / Guitar / Bass / Drums` 及去吉他伴奏轨（传统信号处理方案，非 AI 模型） |
| **6. 7天闯关与作业分享** | **零基础 7 天弹出《卡农 Canon in D》公版闯关地图**；老师作业口令码 (`GT3#...`) 一键布置慢速免横按作业；生成 1080×1440 练琴战报海报 |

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

### 3. 后台 HPSS 分轨与 GP5/MusicXML 制谱工作台
```bash
cd /Users/zhengpingli/work/guitatuna/studio-backend
/Users/zhengpingli/miniconda3/bin/uvicorn app:app --host 0.0.0.0 --port 8788
```
浏览器访问 **`http://127.0.0.1:8788`** 即可体验：
* **「🎛️ HPSS 去吉他四轨分离」**、**「🎸 导入 GP5」**、**「📄 导入 MusicXML」**、**「📋 粘贴网谱一键导入」** 与 **「✨ 和弦打轴辅助」**。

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
