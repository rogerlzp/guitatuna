"use strict";

/**
 * 06 工位背包保卫战 — 微信/抖音原生小游戏主入口 (game.js)
 * 启动前严格执行：48字《健康游戏忠告》+ CADPA 8+ 闪屏 + 《用户隐私保护指引》前置同意门禁
 */

const Adapter = require("./js/wx-adapter.js");
const ComplianceGate = require("./js/cn-compliance-gate.js");

ComplianceGate.runPreBootGate({
  gameId: "gongwei_backpack",
  gameTitle: "工位背包保卫战",
  companyName: "上海岱数科技有限公司",
  getCanvasEnv: function () {
    return Adapter.createMainCanvas();
  },
  onApproved: function () {
    const Main = require("./js/main.js");
    Main.boot();
  }
});
