/**
 * 榫卯打螺丝 · 鲁班古建营造司 — 微信小游戏 / 抖音小游戏官方标准主包入口 (game.js)
 * 启动前严格执行：48字《健康游戏忠告》+ CADPA 8+ 闪屏 + 《用户隐私保护指引》前置同意门禁
 */
'use strict';

var Adapter = require('./js/wx-adapter');
var ComplianceGate = require('./js/cn-compliance-gate');

ComplianceGate.runPreBootGate({
  gameId: 'sunmao_screw',
  gameTitle: '榫卯打螺丝',
  companyName: '上海岱数科技有限公司',
  getCanvasEnv: function () {
    var canvas = Adapter.getMainCanvas();
    var vp = Adapter.getViewportInfo();
    return {
      canvas: canvas,
      ctx: canvas && canvas.getContext ? canvas.getContext('2d') : null,
      width: vp.width,
      height: vp.height,
      dpr: vp.dpr,
      safeTop: vp.safeTop
    };
  },
  onApproved: function () {
    var Main = require('./js/main');
    Main.bootMiniGame();
  }
});
