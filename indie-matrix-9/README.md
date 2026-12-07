# Indie Matrix 9 v2.0 · 头部应用工厂工业化完全体矩阵

对标 **Bending Spoons / 杭州睿琪软件 (Glority) / 海彼 Habby / Voodoo** 工业化架构打造的 **“统一云中台 + 高转化增长漏斗 SDK + 9 款完全体应用 + 3 款微信/抖音原生小游戏工程 + 2 款打穿 Android 系统底层权限正式签名 APK”** 全栈产品矩阵。

---

## 一、 一键启动总控演播中心 + 云端实时 API 中台

```bash
cd /Users/zhengpingli/work/guitatuna/indie-matrix-9
python3 serve.py --port 9090
```
- **💻 总控演播台（含 9 款真机舱 + 老板漏斗 BI 赛马大盘 + 多端交付仓）**：`http://127.0.0.1:9090/portal/`
- **☁️ 免安装学员实时消课核对卡示例**：`http://127.0.0.1:9090/portal/pass.html?code=PASS88`
- **🐾 免安装多宠家庭实时喂药云看板示例**：`http://127.0.0.1:9090/portal/pass.html?code=DEMO88`

### 运行全栈自动化验收（JS 语法 + 微信包体红线 + Android `apksigner` 验签 + 云 API 联调）
```bash
python3 verify_all.py
```

---

## 二、 三阶工业化升级全景产物清单

### 🚀 升级一：应用工厂共享增长 SDK + SQLite 实时云端 API 中台
- **共享增长与 A/B 付费墙 SDK** (`sdk/matrix-factory-sdk.js` / `.css`)：为全部 6 款工具植入 3 步垂直痛点情绪唤醒问卷 $\rightarrow$ 定制方案生成动画 $\rightarrow$ 3 天免费试用时间轴硬付费墙（A 组年卡 vs B 组终身买断实时对比），全链路埋点自动上报。
- **老板视角漏斗 BI 与 9 进 2 赛马大盘** (`portal/index.html`)：实时汇总激活、Onboarding 完成率、核心 Aha 达成率、D1/D7 留存（对比 Voodoo 15% 生死线）与变现转化，自动加冕 Top 2 建议重点投流冠军单品。
- **云端数据飞轮** (`backend/cloud_api.py`)：
  - `01 食安秒扫`：新增 **EAN-13 超市条码秒查 + 未收录商品用户众包补录永久入库**；
  - `08 毛孩子喂药`：新增 **6 位家庭房间码多手机实时双向云同步**；
  - `09 消课印章本`：新增 **一键生成学员免安装云端实时消课核对链接**。

### 🎮 升级二：3 款混合休闲完全体（局外长线养成）+ 微信/抖音原生小游戏直出工程
1. **04 榫卯打螺丝** (`apps/04-luban-screw/` & `wechat-minigames/04-luban-screw-wx/` · **129.0 KB**)
   - 新增 **「🏯 鲁班古建营造司」6 阶局外修缮养成**（掉落楠木与图纸点亮须弥座、斗拱、飞檐、锦鲤泮池并赋予局内永久特权）+ 全网大师闯关榜。
2. **05 抓大鹅·童年小卖部** (`apps/05-goose-market/` & `wechat-minigames/05-goose-market-wx/` · **107.7 KB**)
   - 新增 **「🏪 90年代校门口小卖部」6 大设施进货装修经营线 + 15 级抓鹅赛季通行证** + 真·云端全国省份战力总榜累加。
3. **06 工位背包保卫战** (`apps/06-desk-backpack/` & `wechat-minigames/06-desk-backpack-wx/` · **125.9 KB**)
   - 新增 **「💼 5阶打工人职级晋升天赋树 + 🎁 茶水间装备盲盒十连抽」** + 全服最高坚守波次云排行榜。
- **微信/抖音开发者工具直接导入**：打开微信开发者工具 $\rightarrow$ 小游戏 $\rightarrow$ 导入 `wechat-minigames/` 下任一子目录（测试号开箱即跑，均已封装 `wx.createRewardedVideoAd` 流量主激励视频接口与裂变分享卡）。

### 📱 升级三：2 款打穿 Android 系统底层权限的正式签名原生安装包（Kotlin + Jetpack Compose）
1. **滑滑清相册原生版 `SwipePurge-Native-v2.0.0-release.apk`** (`releases/` · **5.74 MB**)
   - 真调用 Android `MediaStore` 扫描本机真实照片 + 端侧 Kotlin 64-bit dHash 连拍聚类与拉普拉斯模糊检测 + Android 11+ `MediaStore.createDeleteRequest` **从手机闪存真正物理删除废片释放空间**（Manifest 零联网权限保障绝对隐私）。
   - USB 一键安装：`~/Library/Android/sdk/build-tools/../platform-tools/adb install -r releases/SwipePurge-Native-v2.0.0-release.apk`
2. **硬核断网锁原生版 `BrickLock-Native-v2.0.0-release.apk`** (`releases/` · **5.75 MB**)
   - 真调用 `UsageStatsManager` 统计本机今日真实屏幕使用时长 + `AccessibilityService` **无障碍服务毫秒级拦截封锁应用** + `NfcAdapter` **刷真实公交卡/门禁卡/NFC 贴纸物理一碰解锁** + **Android 主屏幕原生桌面小组件 (`AppWidgetProvider`)**。
   - USB 一键安装：`~/Library/Android/sdk/build-tools/../platform-tools/adb install -r releases/BrickLock-Native-v2.0.0-release.apk`
