/**
 * 05 翻翻小卖部 · 童年杂货铺 — 微信/抖音小游戏主入口 (game.js)
 * 启动前严格执行：48字《健康游戏忠告》+ CADPA 8+ 闪屏 + 《用户隐私保护指引》前置同意门禁
 */
'use strict';

var Adapter = require('./js/wx-adapter');
var ComplianceGate = require('./js/cn-compliance-gate');

ComplianceGate.runPreBootGate({
  gameId: 'fanfan_market',
  gameTitle: '翻翻小卖部',
  companyName: '上海岱数科技有限公司',
  getCanvasEnv: function () {
    var env = Adapter.initScreenCanvas();
    return {
      canvas: env.canvas,
      ctx: env.ctx,
      width: env.sys.width,
      height: env.sys.height,
      dpr: env.sys.dpr,
      safeTop: env.sys.safeTop
    };
  },
  onApproved: function () {
    var Main = require('./js/main');
    Main.startMainGame();
  }
});
