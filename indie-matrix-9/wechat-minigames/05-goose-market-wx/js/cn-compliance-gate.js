'use strict';

/**
 * 国内小游戏（抖音 / 微信）统一前置合规门禁与侧边栏复访模块
 * 职责：
 * 1. 首屏《健康游戏忠告》（完整48字）+ CADPA 8+ 适龄提示闪屏（2.0s 自动进入或点击跳过）
 * 2. 《用户隐私保护指引》前置同意门禁：未同意前绝不初始化游戏主逻辑、存档、音效与广告 SDK
 * 3. 不同意时安全调用 exitMiniProgram 退出（模拟器不支持时给予清晰提示）
 * 4. 抖音侧边栏复访闭环：tt.checkScene / tt.navigateToScene / 启动参数及 onShow scene=021036 识别领礼
 * 5. 游戏内右上/安全区只读「隐私」与「侧边栏礼」浮层按钮与弹窗
 */

var HEALTH_NOTICE_LINES = [
  '抵制不良游戏，拒绝盗版游戏。',
  '注意自我保护，谨防受骗上当。',
  '适度游戏益脑，沉迷游戏伤身。',
  '合理安排时间，享受健康生活。'
];

var PRIVACY_SUMMARY_LINES = [
  '欢迎使用本小游戏！本软件由上海岱数科技有限公司开发，',
  '遵循「纯免费无内购、广告全自愿」原则，重视您的隐私安全。',
  '',
  '在您点击「同意并进入游戏」前，我们不会初始化存档、音效',
  '或任何广告能力。同意后仅在必要范围内使用以下信息：',
  '1. 本地进度存储：用于保存关卡进度、分数与音效开关；',
  '2. 平台基础运行信息：用于屏幕安全区适配与震动反馈；',
  '3. 自愿激励视频：仅在您主动点击奖励按钮时触发平台广告。',
  '',
  '本软件不收集姓名、手机号、通讯录、精确地理位置或支付信息。',
  '您可在游戏内点击「隐私」入口随时重新查阅完整指引。'
];

var PRIVACY_DETAIL_LINES = [
  '《用户隐私保护指引》全文（摘要版）',
  '更新日期：2026-12-25 · 主体：上海岱数科技有限公司',
  '',
  '一、信息收集范围',
  '• 关卡进度与偏好：仅保存在宿主提供的本地存储空间，',
  '  卸载或清除缓存后即删除。',
  '• 设备显示参数：窗口宽高、像素比与安全区，仅用于界面适配。',
  '• 广告组件交互：由抖音/微信官方流量主组件按平台规则处理，',
  '  本软件不会擅自读取广告账户或个人身份资料。',
  '',
  '二、未成年人保护',
  '• 本软件适用 CADPA 8+ 适龄提示，不含充值入口、无付费抽卡、',
  '  无实物赌博或现金提现功能，请合理安排游戏时间。',
  '',
  '三、您的权利',
  '• 若不同意本指引，可点击「不同意并退出」立即停止使用。',
  '• 隐私咨询联系邮箱：support@cozygridgames.com'
];

var gateState = {
  gameId: 'game',
  gameTitle: '休闲小游戏',
  companyName: '上海岱数科技有限公司',
  rt: null,
  isDouyin: false,
  consentKey: 'cn_privacy_consent_v1_game',
  sidebarDateKey: 'cn_sidebar_gift_date_v1_game',
  sidebarSupported: false,
  launchedFromSidebar: false,
  overlayModal: null, // null | 'sidebar' | 'privacy'
  overlayHits: [],
  pillBounds: null,
  onClaimSidebarGift: null,
  toastText: '',
  toastUntil: 0,
  lastExitNotice: ''
};

function detectRuntime() {
  if (typeof tt !== 'undefined' && tt && typeof tt.createCanvas === 'function') {
    return { api: tt, isDouyin: true };
  }
  if (typeof wx !== 'undefined' && wx && typeof wx.createCanvas === 'function') {
    return { api: wx, isDouyin: false };
  }
  return { api: null, isDouyin: false };
}

function getTodayIso() {
  var d = new Date();
  var m = String(d.getMonth() + 1);
  var day = String(d.getDate());
  if (m.length < 2) m = '0' + m;
  if (day.length < 2) day = '0' + day;
  return d.getFullYear() + '-' + m + '-' + day;
}

function readConsent(api, key) {
  try {
    if (api && typeof api.getStorageSync === 'function') {
      return api.getStorageSync(key) === '1';
    }
    if (typeof localStorage !== 'undefined') {
      return localStorage.getItem(key) === '1';
    }
  } catch (e) {}
  return false;
}

function writeConsent(api, key) {
  try {
    if (api && typeof api.setStorageSync === 'function') {
      api.setStorageSync(key, '1');
      return;
    }
    if (typeof localStorage !== 'undefined') {
      localStorage.setItem(key, '1');
    }
  } catch (e) {}
}

function readStringKey(api, key) {
  try {
    if (api && typeof api.getStorageSync === 'function') {
      return String(api.getStorageSync(key) || '');
    }
    if (typeof localStorage !== 'undefined') {
      return String(localStorage.getItem(key) || '');
    }
  } catch (e) {}
  return '';
}

function writeStringKey(api, key, val) {
  try {
    if (api && typeof api.setStorageSync === 'function') {
      api.setStorageSync(key, val);
      return;
    }
    if (typeof localStorage !== 'undefined') {
      localStorage.setItem(key, val);
    }
  } catch (e) {}
}

function drawRoundedBox(ctx, x, y, w, h, r, fill, stroke, lw) {
  var cr = Math.min(r, w * 0.5, h * 0.5);
  ctx.beginPath();
  ctx.moveTo(x + cr, y);
  ctx.lineTo(x + w - cr, y);
  ctx.arcTo(x + w, y, x + w, y + cr, cr);
  ctx.lineTo(x + w, y + h - cr);
  ctx.arcTo(x + w, y + h, x + w - cr, y + h, cr);
  ctx.lineTo(x + cr, y + h);
  ctx.arcTo(x, y + h, x, y + h - cr, cr);
  ctx.lineTo(x, y + cr);
  ctx.arcTo(x, y, x + cr, y, cr);
  ctx.closePath();
  if (fill) {
    ctx.fillStyle = fill;
    ctx.fill();
  }
  if (stroke) {
    ctx.strokeStyle = stroke;
    ctx.lineWidth = lw || 1.2;
    ctx.stroke();
  }
}

function isSidebarLaunchOptions(opts) {
  if (!opts || typeof opts !== 'object') return false;
  var sceneStr = String(opts.scene || '');
  if (sceneStr === '021036') return true;
  if (opts.launch_from === 'homepage' && opts.location === 'sidebar_card') return true;
  return false;
}

function exitMiniGameSafe(api, onSimulatorBlocked) {
  if (api && typeof api.exitMiniProgram === 'function') {
    try {
      api.exitMiniProgram({
        fail: function () {
          if (onSimulatorBlocked) onSimulatorBlocked();
        }
      });
      return;
    } catch (e) {}
  }
  if (onSimulatorBlocked) onSimulatorBlocked();
}

function runPreBootGate(opts) {
  opts = opts || {};
  var detected = detectRuntime();
  var api = detected.api;
  gateState.rt = api;
  gateState.isDouyin = detected.isDouyin;
  gateState.gameId = opts.gameId || 'game';
  gateState.gameTitle = opts.gameTitle || '休闲小游戏';
  gateState.companyName = opts.companyName || '上海岱数科技有限公司';
  gateState.consentKey = 'cn_privacy_consent_v1_' + gateState.gameId;
  gateState.sidebarDateKey = 'cn_sidebar_gift_date_v1_' + gateState.gameId;

  var env = typeof opts.getCanvasEnv === 'function' ? opts.getCanvasEnv() : null;
  if (!env || !env.canvas || !env.ctx) {
    if (typeof opts.onApproved === 'function') opts.onApproved();
    return;
  }

  var canvas = env.canvas;
  var ctx = env.ctx;
  var W = env.width || 390;
  var H = env.height || 844;
  var dpr = env.dpr || 1;
  var safeTop = env.safeTop || 28;
  var alreadyConsented = readConsent(api, gateState.consentKey);

  var phase = 'splash'; // 'splash' | 'privacy' | 'done'
  var showFullPrivacy = false;
  var splashStartedAt = Date.now();
  var activeHits = [];
  var rafId = null;

  var touchListener = function (res) {
    var pt = (res && res.touches && res.touches[0]) || (res && res.changedTouches && res.changedTouches[0]);
    if (!pt) return;
    handleGateTap(typeof pt.clientX === 'number' ? pt.clientX : pt.x, typeof pt.clientY === 'number' ? pt.clientY : pt.y);
  };

  var domListener = function (ev) {
    if (!canvas.getBoundingClientRect) return;
    var rect = canvas.getBoundingClientRect();
    handleGateTap(ev.clientX - rect.left, ev.clientY - rect.top);
  };

  function cleanupAndLaunch() {
    phase = 'done';
    if (rafId && typeof cancelAnimationFrame === 'function') {
      cancelAnimationFrame(rafId);
    }
    if (api && typeof api.offTouchStart === 'function') {
      try {
        api.offTouchStart(touchListener);
      } catch (e) {}
    } else if (canvas && typeof canvas.removeEventListener === 'function') {
      try {
        canvas.removeEventListener('pointerdown', domListener);
      } catch (e) {}
    }
    if (typeof opts.onApproved === 'function') {
      opts.onApproved();
    }
  }

  function advanceFromSplash() {
    if (alreadyConsented) {
      cleanupAndLaunch();
    } else {
      phase = 'privacy';
    }
  }

  function handleGateTap(x, y) {
    for (var i = activeHits.length - 1; i >= 0; i--) {
      var b = activeHits[i];
      if (x >= b.x && x <= b.x + b.w && y >= b.y && y <= b.y + b.h) {
        b.fn();
        return;
      }
    }
  }

  if (api && typeof api.onTouchStart === 'function') {
    api.onTouchStart(touchListener);
  } else if (canvas && typeof canvas.addEventListener === 'function') {
    canvas.addEventListener('pointerdown', domListener);
  }

  function drawGateFrame() {
    if (phase === 'done') return;
    activeHits = [];
    if (typeof ctx.setTransform === 'function') {
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    }

    var bg = ctx.createLinearGradient(0, 0, 0, H);
    bg.addColorStop(0, '#101828');
    bg.addColorStop(1, '#1d2939');
    ctx.fillStyle = bg;
    ctx.fillRect(0, 0, W, H);

    if (phase === 'splash') {
      var elapsed = Date.now() - splashStartedAt;
      if (elapsed >= 2000) {
        advanceFromSplash();
        if (phase === 'done') return;
      } else {
        drawRoundedBox(ctx, W * 0.5 - 44, safeTop + 26, 88, 30, 8, '#15803d', '#86efac', 1.4);
        ctx.textAlign = 'center';
        ctx.textBaseline = 'middle';
        ctx.fillStyle = '#ffffff';
        ctx.font = 'bold 13px sans-serif';
        ctx.fillText('CADPA 8+', W * 0.5, safeTop + 41);

        ctx.fillStyle = '#fef3c7';
        ctx.font = 'bold 26px sans-serif';
        ctx.fillText(gateState.gameTitle, W * 0.5, H * 0.34);

        ctx.fillStyle = '#A89D8E';
        ctx.font = '12px sans-serif';
        ctx.fillText('著作权人：' + gateState.companyName + ' · 纯免费无内购', W * 0.5, H * 0.34 + 34);

        var cardW = Math.min(340, W - 36);
        var cardX = (W - cardW) * 0.5;
        var cardY = H * 0.48;
        drawRoundedBox(ctx, cardX, cardY, cardW, 138, 14, 'rgba(30,41,59,0.9)', 'rgba(251,191,36,0.45)', 1.2);
        ctx.fillStyle = '#fde68a';
        ctx.font = 'bold 14px sans-serif';
        ctx.fillText('健康游戏忠告', W * 0.5, cardY + 24);
        ctx.fillStyle = '#F7F1E6';
        ctx.font = '13px sans-serif';
        for (var i = 0; i < HEALTH_NOTICE_LINES.length; i++) {
          ctx.fillText(HEALTH_NOTICE_LINES[i], W * 0.5, cardY + 52 + i * 21);
        }

        var btnW = 160;
        var btnH = 40;
        var btnX = (W - btnW) * 0.5;
        var btnY = cardY + 158;
        drawRoundedBox(ctx, btnX, btnY, btnW, btnH, 10, '#2563eb', '#93c5fd', 1.2);
        ctx.fillStyle = '#ffffff';
        ctx.font = 'bold 13.5px sans-serif';
        ctx.fillText('进入游戏', W * 0.5, btnY + btnH * 0.5);
        activeHits.push({ x: btnX, y: btnY, w: btnW, h: btnH, fn: advanceFromSplash });
      }
    }

    if (phase === 'privacy') {
      var pw = Math.min(346, W - 28);
      var ph = showFullPrivacy ? Math.min(540, H - safeTop - 40) : 400;
      var px = (W - pw) * 0.5;
      var py = Math.max(safeTop + 12, (H - ph) * 0.5);
      drawRoundedBox(ctx, px, py, pw, ph, 16, '#1B1815', '#C49A45', 1.5);

      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillStyle = '#F7F1E6';
      ctx.font = 'bold 16px sans-serif';
      ctx.fillText('用户隐私保护提示', W * 0.5, py + 28);

      var lines = showFullPrivacy ? PRIVACY_DETAIL_LINES : PRIVACY_SUMMARY_LINES;
      ctx.textAlign = 'left';
      ctx.fillStyle = '#E8DFD1';
      ctx.font = showFullPrivacy ? '11px sans-serif' : '12px sans-serif';
      var lineH = showFullPrivacy ? 18 : 20;
      for (var j = 0; j < lines.length; j++) {
        ctx.fillText(lines[j], px + 16, py + 58 + j * lineH);
      }

      if (gateState.lastExitNotice) {
        ctx.textAlign = 'center';
        ctx.fillStyle = '#fca5a5';
        ctx.font = '11px sans-serif';
        ctx.fillText(gateState.lastExitNotice, W * 0.5, py + ph - 118);
      }

      var linkY = py + ph - 96;
      drawRoundedBox(ctx, px + 24, linkY, pw - 48, 28, 7, '#26211C', '#5E5448', 1);
      ctx.textAlign = 'center';
      ctx.fillStyle = '#7dd3fc';
      ctx.font = '12px sans-serif';
      ctx.fillText(showFullPrivacy ? '返回隐私摘要' : '查看《用户隐私保护指引》详情', W * 0.5, linkY + 14);
      activeHits.push({
        x: px + 24,
        y: linkY,
        w: pw - 48,
        h: 28,
        fn: function () {
          showFullPrivacy = !showFullPrivacy;
        }
      });

      var halfW = (pw - 42) * 0.5;
      var actionY = py + ph - 58;
      drawRoundedBox(ctx, px + 16, actionY, halfW, 42, 10, '#3A332B', '#7C7163', 1);
      ctx.fillStyle = '#E8DFD1';
      ctx.font = 'bold 12.5px sans-serif';
      ctx.fillText('不同意并退出', px + 16 + halfW * 0.5, actionY + 21);
      activeHits.push({
        x: px + 16,
        y: actionY,
        w: halfW,
        h: 42,
        fn: function () {
          exitMiniGameSafe(api, function () {
            gateState.lastExitNotice = '需同意隐私指引后方可使用（当前环境不支持自动退出）';
          });
        }
      });

      drawRoundedBox(ctx, px + 26 + halfW, actionY, halfW, 42, 10, '#16a34a', '#86efac', 1.2);
      ctx.fillStyle = '#ffffff';
      ctx.font = 'bold 12.5px sans-serif';
      ctx.fillText('同意并进入游戏', px + 26 + halfW * 1.5, actionY + 21);
      activeHits.push({
        x: px + 26 + halfW,
        y: actionY,
        w: halfW,
        h: 42,
        fn: function () {
          writeConsent(api, gateState.consentKey);
          cleanupAndLaunch();
        }
      });
    }

    var req = typeof requestAnimationFrame === 'function'
      ? requestAnimationFrame
      : function (cb) { return setTimeout(cb, 32); };
    rafId = req(drawGateFrame);
  }

  drawGateFrame();
}

function initSidebarAndComplianceOverlay(opts) {
  opts = opts || {};
  var detected = detectRuntime();
  gateState.rt = detected.api;
  gateState.isDouyin = detected.isDouyin;
  if (opts.gameId) {
    gateState.gameId = opts.gameId;
    gateState.consentKey = 'cn_privacy_consent_v1_' + gateState.gameId;
    gateState.sidebarDateKey = 'cn_sidebar_gift_date_v1_' + gateState.gameId;
  }
  if (opts.gameTitle) gateState.gameTitle = opts.gameTitle;
  gateState.onClaimSidebarGift = opts.onClaimSidebarGift || null;

  var api = gateState.rt;
  if (gateState.isDouyin && api) {
    try {
      if (typeof api.checkScene === 'function') {
        api.checkScene({
          scene: 'sidebar',
          success: function (res) {
            gateState.sidebarSupported = !!(res && res.isExist);
          },
          fail: function () {
            gateState.sidebarSupported = false;
          }
        });
      }
      if (typeof api.getLaunchOptionsSync === 'function') {
        var launchOpts = api.getLaunchOptionsSync();
        if (isSidebarLaunchOptions(launchOpts)) {
          gateState.launchedFromSidebar = true;
        }
      }
      if (typeof api.onShow === 'function') {
        api.onShow(function (showOpts) {
          if (isSidebarLaunchOptions(showOpts)) {
            gateState.launchedFromSidebar = true;
            gateState.toastText = '已从抖音侧边栏进入，点击「侧边栏礼」领取今日奖励';
            gateState.toastUntil = Date.now() + 3000;
          }
        });
      }
    } catch (e) {}
  }
}

function isSidebarGiftClaimedToday() {
  return readStringKey(gateState.rt, gateState.sidebarDateKey) === getTodayIso();
}

function drawOverlay(ctx, W, H, opts) {
  opts = opts || {};
  var y = typeof opts.y === 'number' ? opts.y : (opts.safeTop || 28) + 4;
  var x = typeof opts.x === 'number' ? opts.x : 8;
  gateState.overlayHits = [];

  var curX = x;
  if (gateState.sidebarSupported) {
    var claimed = isSidebarGiftClaimedToday();
    var sw = 74;
    drawRoundedBox(ctx, curX, y, sw, 22, 11, claimed ? 'rgba(30,41,59,0.78)' : '#d97706', '#fde68a', 1);
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillStyle = '#fff';
    ctx.font = 'bold 10px sans-serif';
    ctx.fillText(claimed ? '侧边栏已领' : '🎁侧边栏礼', curX + sw * 0.5, y + 11);
    gateState.overlayHits.push({
      x: curX,
      y: y,
      w: sw,
      h: 22,
      fn: function () {
        gateState.overlayModal = 'sidebar';
      }
    });
    curX += sw + 6;
  }

  var pw = 42;
  drawRoundedBox(ctx, curX, y, pw, 22, 11, 'rgba(15,23,42,0.72)', 'rgba(148,163,184,0.45)', 1);
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillStyle = '#cbd5e1';
  ctx.font = '10px sans-serif';
  ctx.fillText('隐私', curX + pw * 0.5, y + 11);
  gateState.overlayHits.push({
    x: curX,
    y: y,
    w: pw,
    h: 22,
    fn: function () {
      gateState.overlayModal = 'privacy';
    }
  });

  if (gateState.toastText && Date.now() < gateState.toastUntil) {
    var tw = Math.min(310, W - 24);
    drawRoundedBox(ctx, (W - tw) * 0.5, H - 96, tw, 30, 10, 'rgba(15,23,42,0.92)', '#fbbf24', 1);
    ctx.textAlign = 'center';
    ctx.fillStyle = '#fef3c7';
    ctx.font = '11px sans-serif';
    ctx.fillText(gateState.toastText, W * 0.5, H - 81);
  }

  if (!gateState.overlayModal) return;

  ctx.fillStyle = 'rgba(2, 6, 23, 0.82)';
  ctx.fillRect(0, 0, W, H);
  // 屏蔽底层弹窗点击
  gateState.overlayHits = [
    { x: 0, y: 0, w: W, h: H, fn: function () {} }
  ];

  if (gateState.overlayModal === 'privacy') {
    var mw = Math.min(344, W - 24);
    var mh = Math.min(460, H - 64);
    var mx = (W - mw) * 0.5;
    var my = (H - mh) * 0.5;
    drawRoundedBox(ctx, mx, my, mw, mh, 16, '#1B1815', '#C49A45', 1.4);
    ctx.textAlign = 'center';
    ctx.fillStyle = '#F7F1E6';
    ctx.font = 'bold 15px sans-serif';
    ctx.fillText('用户隐私保护指引（只读）', W * 0.5, my + 26);

    ctx.textAlign = 'left';
    ctx.fillStyle = '#E8DFD1';
    ctx.font = '11px sans-serif';
    for (var i = 0; i < PRIVACY_DETAIL_LINES.length; i++) {
      ctx.fillText(PRIVACY_DETAIL_LINES[i], mx + 14, my + 54 + i * 19);
    }

    drawRoundedBox(ctx, mx + 60, my + mh - 48, mw - 120, 34, 9, '#2563eb', '#93c5fd', 1);
    ctx.textAlign = 'center';
    ctx.fillStyle = '#fff';
    ctx.font = 'bold 12.5px sans-serif';
    ctx.fillText('我知道了', W * 0.5, my + mh - 31);
    gateState.overlayHits.push({
      x: mx + 60,
      y: my + mh - 48,
      w: mw - 120,
      h: 34,
      fn: function () {
        gateState.overlayModal = null;
      }
    });
    return;
  }

  if (gateState.overlayModal === 'sidebar') {
    var swBox = Math.min(336, W - 28);
    var shBox = 236;
    var sx = (W - swBox) * 0.5;
    var sy = (H - shBox) * 0.5;
    drawRoundedBox(ctx, sx, sy, swBox, shBox, 16, '#26211C', '#f59e0b', 1.5);
    ctx.textAlign = 'center';
    ctx.fillStyle = '#fde68a';
    ctx.font = 'bold 16px sans-serif';
    ctx.fillText('🎁 抖音侧边栏每日复访礼', W * 0.5, sy + 32);

    ctx.fillStyle = '#E8DFD1';
    ctx.font = '12px sans-serif';
    ctx.fillText('从抖音首页左滑进入「侧边栏」卡片重返本游戏', W * 0.5, sy + 68);
    ctx.fillText('每日可免费领取游戏内货币/道具奖励 ×1（零充值）', W * 0.5, sy + 92);

    var giftClaimed = isSidebarGiftClaimedToday();
    var canClaimNow = gateState.launchedFromSidebar && !giftClaimed;
    var btnLabel = giftClaimed ? '今日复访礼已领取' : (canClaimNow ? '立即领取今日复访礼' : '前往抖音侧边栏');
    drawRoundedBox(ctx, sx + 28, sy + 122, swBox - 56, 40, 10, giftClaimed ? '#5E5448' : '#d97706', '#fde68a', 1.2);
    ctx.fillStyle = '#fff';
    ctx.font = 'bold 13px sans-serif';
    ctx.fillText(btnLabel, W * 0.5, sy + 142);
    gateState.overlayHits.push({
      x: sx + 28,
      y: sy + 122,
      w: swBox - 56,
      h: 40,
      fn: function () {
        if (giftClaimed) {
          gateState.overlayModal = null;
          return;
        }
        if (canClaimNow) {
          writeStringKey(gateState.rt, gateState.sidebarDateKey, getTodayIso());
          gateState.overlayModal = null;
          if (typeof gateState.onClaimSidebarGift === 'function') {
            gateState.onClaimSidebarGift();
          }
          gateState.toastText = '🎁 侧边栏每日复访礼已到账！';
          gateState.toastUntil = Date.now() + 2600;
          return;
        }
        var api = gateState.rt;
        if (api && typeof api.navigateToScene === 'function') {
          try {
            api.navigateToScene({ scene: 'sidebar' });
          } catch (e) {}
        }
        gateState.overlayModal = null;
      }
    });

    drawRoundedBox(ctx, sx + 92, sy + 178, swBox - 184, 34, 8, '#3A332B', '#7C7163', 1);
    ctx.fillStyle = '#cbd5e1';
    ctx.font = '12px sans-serif';
    ctx.fillText('关闭', W * 0.5, sy + 195);
    gateState.overlayHits.push({
      x: sx + 92,
      y: sy + 178,
      w: swBox - 184,
      h: 34,
      fn: function () {
        gateState.overlayModal = null;
      }
    });
  }
}

function handleOverlayTouch(x, y) {
  for (var i = gateState.overlayHits.length - 1; i >= 0; i--) {
    var b = gateState.overlayHits[i];
    if (x >= b.x && x <= b.x + b.w && y >= b.y && y <= b.y + b.h) {
      b.fn();
      return true;
    }
  }
  return Boolean(gateState.overlayModal);
}

module.exports = {
  HEALTH_NOTICE_LINES: HEALTH_NOTICE_LINES,
  runPreBootGate: runPreBootGate,
  initSidebarAndComplianceOverlay: initSidebarAndComplianceOverlay,
  drawOverlay: drawOverlay,
  handleOverlayTouch: handleOverlayTouch,
  isOverlayOpen: function () { return Boolean(gateState.overlayModal); }
};
