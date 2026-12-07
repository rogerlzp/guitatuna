# 榫卯打螺丝 · 鲁班古建营造司（微信/抖音原生小游戏直出包）

本工程为 **100% 遵循微信小游戏与抖音小游戏官方原生规范** 的零构建直出工程包，总体积约 **100 KB**（远低于 300 KB 目标与微信 2 MB 主包上限），无需任何 Webpack / Vite 编译步骤，开箱即跑！

---

## 一、微信开发者工具 / 抖音开发者工具一键导入运行指南

### 1. 微信开发者工具（WeChat DevTools）
1. 打开 **微信开发者工具** -> 选择 **「小游戏」** -> 点击 **「导入」**。
2. **目录** 选择本文件夹：
   `indie-matrix-9/wechat-minigames/04-luban-screw-wx/`
3. **AppID**：
   - 本地免配置预览可直接保持默认 `touristappid`（游客测试号），`project.config.json` 已预置好 `compileType: "game"`、ES6 转译与 `urlCheck: false` 开发配置。
   - 如已有正式微信小游戏账号，填入正式小游戏 AppID 即可。
4. 点击 **「导入」**，模拟器将立即以竖屏高清帧率加载运行《榫卯打螺丝 · 鲁班古建营造司》！

### 2. 抖音开发者工具（ByteDance / Douyin DevTools）
1. 打开 **抖音开发者工具** -> 选择 **「小游戏」** -> **「导入项目」**，选择本目录。
2. `js/wx-adapter.js` 内置了 `wx` / `tt` 双宿主自动探测兼容层（画布、触摸、安全区、震动、存储、激励视频与好友分享全自动桥接），无需改一行代码即可直接运行。

---

## 二、替换真实微信流量主激励视频 `adUnitId` 说明

正式开通微信小游戏「流量主」或抖音小游戏广告位后，仅需修改 **1 行配置**：

1. 打开 [`js/wx-adapter.js`](./js/wx-adapter.js) 第 15 行：
   ```javascript
   // 将占位 ID 替换为微信公众平台后台「流量主 -> 广告管理 -> 激励视频广告」生成的真实单元 ID
   var REWARDED_AD_UNIT_ID = 'adunit-8a9b0c1d2e3f4g5h';
   ```
2. **智能双模兜底机制**：
   - 当 `REWARDED_AD_UNIT_ID` 为默认 `'adunit-xxxx'`（游客测试号阶段）或线上广告暂时无填充报错（`onError`）时，引擎会自动无缝切换为 **Canvas 内置 3 秒模拟激励视频播放器**，确保开发调试与提审阶段所有道具链路（➕扩充孔位、🔨鲁班神锤、🧹清空暂存、🎬通关双倍领楠木&图纸）100% 可闭环测试。
   - 填入真实 `adUnitId` 后，将优先拉起官方原生 `wx.createRewardedVideoAd` 组件并在完整观看（`res.isEnded === true`）后精准发放奖励。

---

## 三、目录结构清单

```text
04-luban-screw-wx/
├── game.json             # 竖屏方向 portrait 与超时标准配置
├── project.config.json   # 微信小游戏工程配置（touristappid 开箱即跑）
├── game.js               # 小游戏官方启动入口
├── README.md             # 导入与商业化变现配置说明
└── js/
    ├── wx-adapter.js     # wx/tt 双平台兼容层（Canvas/安全区避让胶囊/震动/存储/激励广告/分享复活/合成音效）
    ├── physics.js        # 2D 异形板材 SDF 遮挡与单钉阻尼摆动物理引擎
    ├── levels.js         # 50 关确定性生成与真实物理逆向可解验证器
    └── main.js           # 纯 Canvas 全屏 UI、拆螺丝核心循环与 6 阶「鲁班古建营造司」全景养成
```
