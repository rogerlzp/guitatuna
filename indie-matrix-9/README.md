# Indie Matrix 9 v2.0 · 头部应用工厂工业化完全体矩阵

对标 **Bending Spoons / 杭州睿琪软件 (Glority) / 海彼 Habby / Voodoo** 工业化架构打造的 **“统一云中台 + 高转化增长漏斗 SDK + 9 款完全体应用 + 3 款微信/抖音原生小游戏工程 + 5 款 Android 原生 Release 工程（5 APK + 1 出海 AAB）”** 全栈产品矩阵。

---

## 一、 一键启动总控演播中心 + 云端实时 API 中台

```bash
cd indie-matrix-9
# 默认仅监听本机 127.0.0.1；若需局域网手机真机预览可追加 --host 0.0.0.0
python3 serve.py --port 9090
```
- **💻 总控演播台（含 9 款真机舱 + 老板漏斗 BI 赛马大盘 + 多端交付仓）**：`http://127.0.0.1:9090/portal/`
- **☁️ 免安装学员实时消课核对卡示例**：`http://127.0.0.1:9090/portal/pass.html?code=PASS88`
- **🐾 免安装多宠家庭实时喂药云看板示例**：`http://127.0.0.1:9090/portal/pass.html?code=DEMO88`

### 运行全栈自动化验收与四阶段 QA 门禁
```bash
python3 verify_all.py
python3 tools/05_qa/run_qa_all.py
```

---

## 二、 三大赛道 3×3 完整产品矩阵

| 编号 | 赛道归属 | 产品名称 | 应用目录 | 对标竞品 / 社区痛点 | 核心能力与 v2.0 工业化升级 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **01** | 应用市场爆款 | **食安秒扫 SafeBite** | [`apps/01-diet-scanner/`](./apps/01-diet-scanner/) | `Cal AI` / `Yuka` | 六维忌口画像（痛风/控糖/过敏原）+ 140+ 词条毒理库 + **EAN-13 条码秒查与众包补录飞轮** + A/B 诊断漏斗 |
| **02** | 应用市场爆款 | **硬核断网锁 BrickLock** | [`apps/02-focus-brick/`](./apps/02-focus-brick/) | `Quittr` / `Brick` / `Opal` | 玄关物理二维码 + 45 字禁粘贴誓言锁 + 多巴胺 5 阶段恢复进度 + **Android 无障碍真锁死 / NFC 一碰解锁 / 桌面小组件** |
| **03** | 应用市场爆款 | **滑滑清相册 SwipePurge** | [`apps/03-swipe-clean/`](./apps/03-swipe-clean/) | `SwipeWipe` | 端侧 8×8 dHash 连拍聚类 + 拉普拉斯模糊检测 + 探探式左滑删除 + **Android `MediaStore` 真机物理删图释放闪存** |
| **04** | 超休闲小游戏 | **榫卯打螺丝 Screw Jam** | [`apps/04-luban-screw/`](./apps/04-luban-screw/) | 微信《打螺丝》/ `Screw Jam` | 2D 刚体单钉摆动与坠落物理 + 逆向可解 **520 关** + **「鲁班古建营造司」6 阶局外修缮养成** + CN APK & Global AAB |
| **05** | 超休闲小游戏 | **翻翻小卖部·童年杂货铺** | [`apps/05-goose-market/`](./apps/05-goose-market/) | 头部物理翻找三消 + 订单经营 | 限时三星与限次道具挑战 + 3格暂存 + 相似度可控 36 种原创怀旧物 + **街坊订单经营 & 营业通行证** + 云端省份榜 + 微信原生包 |
| **06** | 超休闲小游戏 | **工位背包保卫战** | [`apps/06-desk-backpack/`](./apps/06-desk-backpack/) | 《花园特攻》/《背包乱斗》 | 5×5 异形骨牌旋转收纳 + 二合一升阶羁绊 + 10 波割草 + **5 阶职级天赋树 & 装备盲盒十连抽** + 微信原生包 (`125.9 KB`) |
| **07** | Reddit 痛点刚需 | **脑雾破冰 Unfreeze** | [`apps/07-adhd-unfreeze/`](./apps/07-adhd-unfreeze/) | `r/ADHD` / `Goblin.tools` | 聊天流 Brain Dump 秒拆 + 1～5 级辣椒微步骤 + Time Timer 红色时间圆盘 + 4 级渐进连环夺命提醒链 + 社恐语气判官 |
| **08** | Reddit 痛点刚需 | **毛孩子喂药看板 PawSync** | [`apps/08-pawsync-meds/`](./apps/08-pawsync-meds/) | `r/SomebodyMakeThis` | 多宠早中晚用药分组 + 2 小时防重喂强拦截 + 余药库存预警 + 宠托交接长图 + **6 位家庭房间码多机实时云同步** |
| **09** | Reddit 痛点刚需 | **消课印章本 PunchPass** | [`apps/09-lesson-ledger/`](./apps/09-lesson-ledger/) | `r/AppIdeas` | 零抽成独立私教台账 + Canvas 压感平滑手写签字与朱砂红章盖戳 + 集点卡 + **学员免安装实时云核对链接** |

---

## 三、 目录结构说明

```text
indie-matrix-9/
├── portal/                 # 总控演播中心（9款真机模拟器 + 老板漏斗 BI 大盘 + 多端交付仓 + pass.html 免装云看板）
├── sdk/                    # 应用工厂共享增长 SDK（3步痛点诊断 Onboarding + A/B 动态时间轴硬付费墙 + 埋点上报）
├── backend/                # 轻量零依赖 SQLite WAL 云端 API（漏斗统计、EAN-13 条码众包库、房间云同步、排行榜）
├── apps/
│   ├── 01-diet-scanner/    # 食安秒扫 SafeBite
│   ├── 02-focus-brick/     # 硬核断网锁 BrickLock
│   ├── 03-swipe-clean/     # 滑滑清相册 SwipePurge
│   ├── 04-luban-screw/     # 榫卯打螺丝（含鲁班古建工坊）
│   ├── 05-goose-market/    # 翻翻小卖部·童年杂货铺（含街坊订单经营 + 通行证 + 省份云榜）
│   ├── 06-desk-backpack/   # 工位背包保卫战（含职级天赋树 + 盲盒抽卡）
│   ├── 07-adhd-unfreeze/   # 脑雾破冰 Unfreeze
│   ├── 08-pawsync-meds/    # 毛孩子喂药看板 PawSync
│   └── 09-lesson-ledger/   # 消课印章本 PunchPass
├── wechat-minigames/       # 3 套零构建微信/抖音小游戏原生工程（均 < 130 KB，已封装 wx.createRewardedVideoAd）
│   ├── 04-luban-screw-wx/
│   ├── 05-goose-market-wx/
│   └── 06-desk-backpack-wx/
├── native-android/         # 5 套 Android 原生源码工程（2 款系统底层权限工具 + 3 款爆款游戏原生壳）
│   ├── swipe-purge-apk/    # MediaStore 扫描与物理删除 + 端侧 dHash 聚类（零联网权限）
│   ├── brick-lock-apk/     # UsageStatsManager + AccessibilityService 拦截 + NFC 刷卡解锁 + 桌面小组件
│   ├── luban-screw-apk/    # 榫卯打螺丝国内 CN APK + 出海 Global AAB（自动同步 Web 资产）
│   ├── fanfan-market-apk/  # 翻翻小卖部·童年杂货铺原生壳（安全区 + 返回键弹窗拦截）
│   └── desk-backpack-apk/  # 工位背包保卫战原生壳（确定性战斗引擎离线直载）
├── docs/                   # 商业化拆解与立项变现手册
├── manifest.json           # 矩阵产品元数据清单
├── serve.py                # 演播中心 + 云端 SQLite API 一体化本地/局域网服务
└── verify_all.py           # 全栈自动化校验脚本
```

---

## 四、 三阶工业化升级详情

### 🚀 升级一：应用工厂共享增长 SDK + SQLite 实时云端 API 中台
- **共享增长与 A/B 付费墙 SDK**（[`sdk/matrix-factory-sdk.js`](./sdk/matrix-factory-sdk.js) / [`.css`](./sdk/matrix-factory-sdk.css)）：为全部 6 款工具植入 3 步垂直痛点情绪唤醒问卷 → 定制方案生成动画 → 3 天免费试用时间轴硬付费墙（A 组年卡 vs B 组终身买断实时对比），全链路埋点自动上报。
- **老板视角漏斗 BI 与 9 进 2 赛马大盘**（[`portal/index.html`](./portal/index.html)）：实时汇总激活、Onboarding 完成率、核心 Aha 达成率、D1/D7 留存（对比 Voodoo 15% 生死线）与变现转化，自动加冕 Top 2 建议重点投流冠军单品。
- **云端数据飞轮**（[`backend/cloud_api.py`](./backend/cloud_api.py)）：支撑条码众包库、6 位房间码多机同步、免安装学员核对页与全服云端排行榜。

### 🎮 升级二：3 款混合休闲完全体 + 微信/抖音原生小游戏直出工程
- **微信/抖音开发者工具直接导入**：打开微信开发者工具 → 小游戏 → 导入 `wechat-minigames/` 下任一子目录（测试号开箱即跑，已封装 `wx.createRewardedVideoAd` 流量主激励视频接口与裂变分享卡，单包体积仅 `107.7 ~ 129.0 KB`，远低于微信 2 MB 主包上限）。

### 📱 升级三：5 款 Android 原生工程（5 正式签名 APK + 1 出海 AAB）
1. **滑滑清相册原生版 `SwipePurge`**（[`native-android/swipe-purge-apk/`](./native-android/swipe-purge-apk/)）
   - 调用 Android `MediaStore` 扫描本机真实照片 + 端侧 Kotlin 64-bit dHash 连拍聚类与拉普拉斯模糊检测 + Android 11+ `MediaStore.createDeleteRequest` **从手机闪存真正物理删除废片释放空间**（Manifest 零联网权限保障绝对隐私）。
2. **硬核断网锁原生版 `BrickLock`**（[`native-android/brick-lock-apk/`](./native-android/brick-lock-apk/)）
   - 调用 `UsageStatsManager` 统计本机今日真实屏幕使用时长 + `AccessibilityService` **无障碍服务毫秒级拦截封锁应用** + `NfcAdapter` **刷真实公交卡/门禁卡/NFC 贴纸物理一碰解锁** + **Android 主屏幕原生桌面小组件 (`AppWidgetProvider`)**。
3. **三款超休闲爆款游戏原生壳**（`luban-screw-apk`、`fanfan-market-apk`、`desk-backpack-apk`）
   - 接入 `WebViewAssetLoader` 安全隔离域、`syncWebAssets` Gradle 编译期自动同步任务、刘海屏安全区与系统返回键拦截闭环，产出 `LubanScrew-CN-v2.0.0-release.apk`、`MortiseScrew-Global-v2.0.0-release.aab`、`FanfanMarket-CN-v2.0.0-release.apk` 与 `DeskBackpack-CN-v2.0.0-release.apk`。

#### 从源码构建 Android 安装包
> 为保障仓库安全与轻量化，签名私钥（`keystore/*.jks` / `keystore/keystore.properties`）、`local.properties`、Gradle 构建缓存及编译产出的 `releases/*.apk`、`*.aab` 均已通过 `.gitignore` 排除。全新克隆后可按如下方式本地编译：

```bash
# 1. 在对应工程配置本地 local.properties 与 keystore/keystore.properties
echo "sdk.dir=/你的/Android/sdk/路径" > native-android/swipe-purge-apk/local.properties

# 2. 直接编译可安装调试的 Debug APK（无需任何 keystore）
cd native-android/swipe-purge-apk && ./gradlew assembleDebug --no-daemon

# 3. 正式 Release 签名打包：通过 keystore/keystore.properties 或环境变量传入签名口令
#    LubanScrew 国内 APK + Google Play 出海 AAB：
cd ../luban-screw-apk && ./gradlew assembleCnRelease bundleGlobalRelease --no-daemon

# 4. USB 安装到真机
adb install -r releases/SwipePurge-Native-v2.0.0-release.apk
```

---

## 五、 商业化拆解与多端上架指南
详见 [docs/9款爆款与痛点应用_全景立项与变现手册.md](./docs/9%E6%AC%BE%E7%88%86%E6%AC%BE%E4%B8%8E%E7%97%9B%E7%82%B9%E5%BA%94%E7%94%A8_%E5%85%A8%E6%99%AF%E7%AB%8B%E9%A1%B9%E4%B8%8E%E5%8F%98%E7%8E%B0%E6%89%8B%E5%86%8C.md)。
