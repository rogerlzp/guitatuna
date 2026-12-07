# 05 抓大鹅·童年小卖部（微信/抖音原生小游戏直出工程）

本工程为 **100% 符合微信小游戏与抖音小游戏官方规范、零第三方库依赖、纯 Canvas 离屏矢量直出** 的商业化混合休闲（Hybrid-Casual）原生小游戏包。全包体积不足 **100 KB**（远低于微信/抖音 4MB/2MB 首包极速秒开红线）。

---

## 一、目录结构说明

```text
05-goose-market-wx/
├── game.js                 # 小游戏官方标准入口文件
├── game.json               # 竖屏锁定与网络超时配置
├── project.config.json     # 微信开发者工具工程配置 (compileType: "game", appid: "touristappid")
├── js/
│   ├── wx-adapter.js       # 微信 wx / 抖音 tt 双端兼容层（Canvas、触摸、陀螺仪摇一摇、真实激励广告与3秒兜底、5:4裂变分享卡、WebAudio合成音效）
│   ├── items.js            # 童年小卖部图鉴离屏纹理生成器、6大店铺设施与15级抓鹅通行证配置
│   └── main.js             # 2.5D 竹筐物理拨动翻找、7槽三消、局外小卖部经营与通行证全屏状态机
└── README.md               # 导入预览与流量主商业化上线指南
```

---

## 二、微信开发者工具直接导入与真机预览步骤

1. 打开 **微信开发者工具** -> 选择 **「小游戏」** -> 点击 **「导入项目」**。
2. 项目目录选择本目录：`wechat-minigames/05-goose-market-wx/`。
3. AppID 可直接使用默认的测试号/`touristappid` 开箱运行，或填入已注册的微信小游戏 AppID。
4. 导入后即可在模拟器与 **「真机调试」** 中体验：
   - **手指按住滑动拨弄**：物理推开上层五毛零食与铁皮玩具，寻找压箱底的镇店大白鹅。
   - **手机摇一摇颠筐**：已原生接入 `wx.onAccelerometerChange` 陀螺仪加速度监听与短震动反馈。
   - **90年代校门口小卖部经营 + 抓鹅通行证**：三消自动转化为怀旧币，升级 6 大设施解锁永久局内特权与离线收益。
   - **裂变分享助力卡**：满槽复活或通关时点击「拉人助力 / 炫耀战绩」，自动通过离屏 Canvas 实时绘制 **“为XX省战队拉人助力复活”** 5:4 精美卡片并唤起 `wx.shareAppMessage`。

### 抖音开发者工具导入说明
1. 打开 **抖音开发者工具** -> 导入小游戏工程 -> 选择本目录。
2. `js/wx-adapter.js` 会自动识别全局 `tt` 对象并无缝切换至抖音 API（`tt.createCanvas`、`tt.createRewardedVideoAd`、`tt.shareAppMessage`）。

---

## 三、流量主激励视频广告（IAA）与云排行榜正式上线配置

1. **绑定真实流量主激励视频广告单元 (`adUnitId`)**：
   - 登录 [微信公众平台](https://mp.weixin.qq.com/)（或抖音开放平台），进入 **「推广 -> 流量主 -> 广告管理」** 新建 **激励视频广告位**。
   - 打开 `js/wx-adapter.js`，将获取到的广告单元 ID 填入 `AD_UNIT_IDS`：
     ```javascript
     var AD_UNIT_IDS = {
       wechat: 'adunit-xxxxxxxxxxxxxxxx', // 填入微信激励视频广告位 ID
       douyin: 'xxxxxxxxxxxxxx'           // 填入抖音激励视频广告位 ID
     };
     ```
   - 未填写或处于 `touristappid` 开发态时，系统自动启用内置 **3 秒童年小卖部电视剧场模拟广告** 兜底，确保所有道具（移出三格、自动凑三、强力颠锅、满槽复活、黄金通行证、存钱罐双倍）100% 闭环可测。

2. **配置全国省份抓鹅战力云端总榜合法域名**：
   - 开发联调阶段：在开发者工具右上角 **「详情 -> 本地设置」** 勾选 *“不校验合法域名、web-view（业务域名）、TLS 版本以及 HTTPS 证书”*，并启动根目录 `python3 serve.py` 即可直连本地 SQLite 云榜。
   - 正式提审上线：将 `js/wx-adapter.js` 中的 `CLOUD_API_BASE` 替换为您的线上 HTTPS 域名（如 `https://api.yourdomain.com/api/v1`），并在小程序后台 **「开发管理 -> 服务器域名 -> request 合法域名」** 中添加该域名。网络不可用时会自动平滑降级至本地 `Storage` 缓存。
