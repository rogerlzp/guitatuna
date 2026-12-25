/**
 * 榫卯打螺丝 · 鲁班古建营造司 — 微信/抖音原生小游戏纯 Canvas 全屏主循环 (js/main.js)
 * 特性：
 * 1. 100% 纯 Canvas 2D 绘制全套 UI、弹窗、激励视频兜底播放器与 6 阶古建筑营造全景图（零 DOM 依赖）
 * 2. 自动避让刘海屏与微信右上角官方胶囊按钮（MenuButtonBoundingClientRect）
 * 3. 多层半透明木纹/亚克力刚体单摆物理 + Planck.js 视觉碰撞掉落 + 520 关求解器验证关卡
 * 4. 完整接入 wx.vibrateShort 触感、wx.createRewardedVideoAd 流量主激励广告（已移除分享复活奖励）
 * 5. wx.getStorageSync / wx.setStorageSync 持久化关卡星级与古建工坊 6 阶修缮进度
 */
'use strict';

var Adapter = require('./wx-adapter');
var ComplianceGate = require('./cn-compliance-gate');
var Physics = require('./physics');
var FallingPhysics = require('./falling-physics');
var Levels = require('./levels');

var STAGE_W = 390;
var STAGE_H = 608;

var STORE_KEYS = {
  UNLOCKED: 'im9_04_wx_unlocked',
  CURRENT: 'im9_04_wx_current',
  CLEARED: 'im9_04_wx_cleared',
  SOUND: 'im9_04_wx_sound',
  META: 'im9_04_wx_meta_v2'
};

var COURTYARD_STAGES = [
  { stage: 1, shortName: '须弥座', name: '1. 青石须弥座地基', woodCost: 18,  bpCost: 1,  buffText: '永久增益：每关开局额外赏银 +30', summaryTag: '开局+30银' },
  { stage: 2, shortName: '楠木柱', name: '2. 楠木金柱立架',   woodCost: 42,  bpCost: 2,  buffText: '永久增益：连消封箱得分 +30%',   summaryTag: '连击+30%' },
  { stage: 3, shortName: '重昂拱', name: '3. 七踩重昂斗拱',   woodCost: 75,  bpCost: 3,  buffText: '永久增益：每日免费神锤 +1 次',  summaryTag: '免广神锤×1' },
  { stage: 4, shortName: '歇山檐', name: '4. 琉璃歇山飞檐',   woodCost: 115, bpCost: 5,  buffText: '永久增益：金丝楠木掉落 +40%',   summaryTag: '楠木+40%' },
  { stage: 5, shortName: '鎏金匾', name: '5. 御笔鎏金牌匾',   woodCost: 165, bpCost: 7,  buffText: '永久增益：每日神锤2次 & 连击+65%', summaryTag: '免广神锤×2' },
  { stage: 6, shortName: '锦鲤池', name: '6. 锦鲤荷花泮池',   woodCost: 230, bpCost: 10, buffText: '宗师赐福：每关开局自带 6 备用孔', summaryTag: '开局6孔' }
];

var FAKE_ADS = [
  { title: '《鲁班大师速成班》', slogan: '开局一把小木锤，千年榫卯全靠敲！智商 +180！' },
  { title: '《营造天工录》', slogan: '攒齐金丝楠木与秘传图纸，点亮七踩重昂斗拱！' },
  { title: '《皇家紫檀工坊》', slogan: '看准颜色顺序一秒封箱，98%的人卡在最后两块板！' }
];

function getTodayStr() {
  var d = new Date();
  var m = String(d.getMonth() + 1).padStart(2, '0');
  var day = String(d.getDate()).padStart(2, '0');
  return d.getFullYear() + '-' + m + '-' + day;
}

function roundRectPath(ctx, x, y, w, h, r) {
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
}

function createWoodBackboard(w, h) {
  var off = Adapter.createOffscreenCanvas(w, h);
  if (!off) return null;
  var octx = off.getContext('2d');
  var bgGrad = octx.createLinearGradient(0, 0, 0, h);
  bgGrad.addColorStop(0, '#5a3922');
  bgGrad.addColorStop(0.5, '#4c2f1b');
  bgGrad.addColorStop(1, '#3d2414');
  octx.fillStyle = bgGrad;
  octx.fillRect(0, 0, w, h);

  octx.strokeStyle = 'rgba(28, 15, 7, 0.22)';
  octx.lineWidth = 1.2;
  for (var y = 6; y < h; y += 9) {
    octx.beginPath();
    for (var x = 0; x <= w; x += 18) {
      var wave = Math.sin(x * 0.025 + y * 0.11) * 2.8;
      if (x === 0) octx.moveTo(x, y + wave);
      else octx.lineTo(x, y + wave);
    }
    octx.stroke();
  }
  return off;
}

/**
 * 绘制 6 阶中式古建筑动态全景图（供小游戏纯 Canvas 弹窗内嵌渲染）
 */
function drawPavilionScene(ctx, ox, oy, w, h, builtStage, animTime, previewStage) {
  ctx.save();
  roundRectPath(ctx, ox, oy, w, h, 12);
  ctx.clip();
  ctx.translate(ox, oy);

  var sky = ctx.createLinearGradient(0, 0, 0, h);
  sky.addColorStop(0, '#161124');
  sky.addColorStop(0.5, '#331c24');
  sky.addColorStop(0.85, '#5a2f1b');
  sky.addColorStop(1, '#261710');
  ctx.fillStyle = sky;
  ctx.fillRect(0, 0, w, h);

  var glow = ctx.createRadialGradient(w * 0.5, 62, 6, w * 0.5, 62, 86);
  glow.addColorStop(0, 'rgba(254, 240, 138, 0.34)');
  glow.addColorStop(1, 'rgba(245, 158, 11, 0)');
  ctx.fillStyle = glow;
  ctx.fillRect(0, 0, w, h);

  ctx.beginPath();
  ctx.arc(w * 0.8, 32, 11, 0, Math.PI * 2);
  ctx.fillStyle = 'rgba(254, 249, 195, 0.85)';
  ctx.fill();

  // 远山
  ctx.beginPath();
  ctx.moveTo(0, 126);
  ctx.quadraticCurveTo(56, 90, 118, 116);
  ctx.quadraticCurveTo(186, 82, 248, 114);
  ctx.lineTo(w, 120);
  ctx.lineTo(w, h);
  ctx.lineTo(0, h);
  ctx.closePath();
  ctx.fillStyle = 'rgba(30, 27, 46, 0.65)';
  ctx.fill();

  ctx.fillStyle = '#241811';
  ctx.fillRect(0, 126, w, h - 126);

  var cx = w * 0.5;

  function drawLayer(stageNum, builtFn, blueprintFn) {
    if (builtStage >= stageNum) {
      ctx.save();
      builtFn();
      ctx.restore();
    } else {
      ctx.save();
      var isTarget = previewStage === stageNum;
      ctx.strokeStyle = isTarget ? 'rgba(253, 224, 71, 0.58)' : 'rgba(186, 230, 253, 0.2)';
      ctx.lineWidth = isTarget ? 1.4 : 1;
      ctx.setLineDash([3, 3]);
      blueprintFn();
      ctx.restore();
    }
  }

  // 1阶: 青石须弥座地基
  drawLayer(
    1,
    function () {
      ctx.fillStyle = '#475569';
      ctx.strokeStyle = '#94a3b8';
      ctx.lineWidth = 1.1;
      ctx.fillRect(cx - 98, 120, 196, 13);
      ctx.strokeRect(cx - 98, 120, 196, 13);
      ctx.fillStyle = '#64748b';
      ctx.fillRect(cx - 88, 112, 176, 9);
      ctx.strokeRect(cx - 88, 112, 176, 9);
      ctx.fillStyle = '#cbd5e1';
      ctx.beginPath();
      ctx.moveTo(cx - 20, 112);
      ctx.lineTo(cx + 20, 112);
      ctx.lineTo(cx + 25, 134);
      ctx.lineTo(cx - 25, 134);
      ctx.closePath();
      ctx.fill();
    },
    function () {
      ctx.strokeRect(cx - 96, 112, 192, 21);
    }
  );

  // 2阶: 楠木金柱立架
  drawLayer(
    2,
    function () {
      ctx.fillStyle = '#5c1d0c';
      ctx.fillRect(cx - 72, 72, 144, 40);
      for (var bay = -1; bay <= 1; bay++) {
        var bx = cx + bay * 34;
        ctx.fillStyle = 'rgba(254, 240, 138, 0.28)';
        ctx.fillRect(bx - 11, 78, 22, 32);
        ctx.strokeStyle = '#b91c1c';
        ctx.strokeRect(bx - 11, 78, 22, 32);
      }
      ctx.fillStyle = '#0f766e';
      ctx.fillRect(cx - 78, 70, 156, 6);
      var cols = [-74, -44, -16, 16, 44, 74];
      for (var i = 0; i < cols.length; i++) {
        ctx.fillStyle = '#d97706';
        ctx.fillRect(cx + cols[i] - 3.4, 70, 6.8, 42);
        ctx.fillStyle = '#fde68a';
        ctx.fillRect(cx + cols[i] - 4.6, 109.5, 9.2, 2.5);
      }
    },
    function () {
      ctx.strokeRect(cx - 76, 70, 152, 42);
    }
  );

  // 3阶: 七踩重昂斗拱
  drawLayer(
    3,
    function () {
      ctx.fillStyle = '#92400e';
      ctx.fillRect(cx - 86, 59, 172, 11);
      for (var dx = -72; dx <= 72; dx += 24) {
        ctx.fillStyle = '#fbbf24';
        ctx.fillRect(cx + dx - 7, 62, 14, 4);
        ctx.fillStyle = '#dc2626';
        ctx.fillRect(cx + dx - 9.5, 58.5, 19, 3.5);
      }
    },
    function () {
      ctx.strokeRect(cx - 86, 59, 172, 11);
    }
  );

  // 4阶: 琉璃歇山飞檐
  drawLayer(
    4,
    function () {
      ctx.beginPath();
      ctx.moveTo(cx - 82, 48);
      ctx.lineTo(cx + 82, 48);
      ctx.quadraticCurveTo(cx + 100, 58, cx + 114, 54);
      ctx.lineTo(cx + 104, 60);
      ctx.lineTo(cx - 104, 60);
      ctx.lineTo(cx - 114, 54);
      ctx.quadraticCurveTo(cx - 100, 58, cx - 82, 48);
      ctx.closePath();
      ctx.fillStyle = '#d97706';
      ctx.fill();
      ctx.strokeStyle = '#fef08a';
      ctx.lineWidth = 1.1;
      ctx.stroke();

      ctx.beginPath();
      ctx.moveTo(cx - 44, 24);
      ctx.lineTo(cx + 44, 24);
      ctx.quadraticCurveTo(cx + 72, 42, cx + 98, 38);
      ctx.lineTo(cx + 88, 47);
      ctx.lineTo(cx - 88, 47);
      ctx.lineTo(cx - 98, 38);
      ctx.quadraticCurveTo(cx - 72, 42, cx - 44, 24);
      ctx.closePath();
      var rg = ctx.createLinearGradient(cx, 24, cx, 47);
      rg.addColorStop(0, '#fde047');
      rg.addColorStop(1, '#b45309');
      ctx.fillStyle = rg;
      ctx.fill();
      ctx.stroke();

      ctx.beginPath();
      ctx.arc(cx, 18, 4, 0, Math.PI * 2);
      ctx.fillStyle = '#fde047';
      ctx.fill();
    },
    function () {
      ctx.beginPath();
      ctx.moveTo(cx - 44, 24);
      ctx.lineTo(cx + 44, 24);
      ctx.lineTo(cx + 106, 59);
      ctx.lineTo(cx - 106, 59);
      ctx.closePath();
      ctx.stroke();
    }
  );

  // 5阶: 御笔鎏金牌匾与宫灯
  drawLayer(
    5,
    function () {
      ctx.fillStyle = '#1c1917';
      ctx.fillRect(cx - 26, 46, 52, 13);
      ctx.strokeStyle = '#facc15';
      ctx.lineWidth = 1.4;
      ctx.strokeRect(cx - 26, 46, 52, 13);
      ctx.fillStyle = '#fde047';
      ctx.font = 'bold 8.5px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('天工开物', cx, 55.5);

      var swing = Math.sin(animTime * 2.5) * 2;
      var lxs = [-88, -52, 52, 88];
      for (var li = 0; li < lxs.length; li++) {
        var lx = cx + lxs[li] + swing;
        ctx.beginPath();
        ctx.arc(lx, 69, 4, 0, Math.PI * 2);
        ctx.fillStyle = '#ef4444';
        ctx.fill();
        ctx.strokeStyle = '#fde047';
        ctx.lineWidth = 0.8;
        ctx.stroke();
      }
    },
    function () {
      ctx.strokeRect(cx - 26, 46, 52, 13);
    }
  );

  // 6阶: 锦鲤荷花泮池
  drawLayer(
    6,
    function () {
      ctx.beginPath();
      ctx.ellipse(cx, 150, 114, 14, 0, 0, Math.PI * 2);
      ctx.fillStyle = '#0f766e';
      ctx.fill();
      ctx.strokeStyle = '#cbd5e1';
      ctx.lineWidth = 1.6;
      ctx.stroke();

      for (var k = 0; k < 3; k++) {
        var ph = animTime * (0.9 + k * 0.22) + k * 2.1;
        var kx = cx + Math.cos(ph) * (50 - k * 10);
        var ky = 150 + Math.sin(ph * 1.4) * 5;
        ctx.beginPath();
        ctx.ellipse(kx, ky, 5.2, 2.2, 0, 0, Math.PI * 2);
        ctx.fillStyle = k === 1 ? '#fbbf24' : '#fb7185';
        ctx.fill();
      }

      var pads = [cx - 76, cx + 68];
      for (var p = 0; p < pads.length; p++) {
        ctx.beginPath();
        ctx.ellipse(pads[p], 149, 8, 4.2, 0, 0, Math.PI * 2);
        ctx.fillStyle = '#10b981';
        ctx.fill();
        ctx.beginPath();
        ctx.arc(pads[p], 146, 3.2, 0, Math.PI * 2);
        ctx.fillStyle = '#f472b6';
        ctx.fill();
      }
    },
    function () {
      ctx.beginPath();
      ctx.ellipse(cx, 150, 112, 13, 0, 0, Math.PI * 2);
      ctx.stroke();
    }
  );

  ctx.restore();
  roundRectPath(ctx, ox, oy, w, h, 12);
  ctx.strokeStyle = 'rgba(251, 191, 36, 0.5)';
  ctx.lineWidth = 1.5;
  ctx.stroke();
}

function bootMiniGame() {
  // 1. 严格首先创建主屏 Canvas，再创建离屏木纹 Canvas
  var canvas = Adapter.getMainCanvas();
  if (!canvas) return;
  var ctx = canvas.getContext('2d');
  var woodBgCanvas = createWoodBackboard(356, 424);

  Adapter.initShareSystem();
  var sound = Adapter.createSoundEngine(STORE_KEYS.SOUND);

  // 2. 读取微信持久化存档
  var clearedMap = Adapter.getStorage(STORE_KEYS.CLEARED, {}) || {};
  var unlockedLevel = Physics.clamp(Number(Adapter.getStorage(STORE_KEYS.UNLOCKED, 1)) || 1, 1, Levels.TOTAL_LEVELS);
  var currentLevelNum = Physics.clamp(Number(Adapter.getStorage(STORE_KEYS.CURRENT, 1)) || 1, 1, unlockedLevel);

  var meta = Object.assign(
    {
      wood: 10,
      blueprints: 0,
      coins: 20,
      totalScore: 0,
      pavilionStage: 0,
      dailyDate: '',
      freeHammerLeft: 0
    },
    Adapter.getStorage(STORE_KEYS.META, {}) || {}
  );

  function saveMeta() {
    Adapter.setStorage(STORE_KEYS.META, meta);
  }

  ComplianceGate.initSidebarAndComplianceOverlay({
    gameId: 'sunmao_screw',
    gameTitle: '榫卯打螺丝',
    onClaimSidebarGift: function () {
      meta.coins += 60;
      meta.wood += 12;
      saveMeta();
      showToast('🎁 侧边栏礼：赏银 +60 · 金丝楠木 +12', 2.4);
    }
  });

  function getBuffs() {
    var s = meta.pavilionStage || 0;
    return {
      startCoins: s >= 6 ? 60 : s >= 1 ? 30 : 0,
      comboScoreMul: s >= 5 ? 1.65 : s >= 2 ? 1.3 : 1.0,
      dailyFreeHammers: s >= 5 ? 2 : s >= 3 ? 1 : 0,
      woodDropMul: s >= 4 ? 1.4 : 1.0,
      startBufferCap: s >= 6 ? 6 : 5
    };
  }

  function refreshDailyProps() {
    var today = getTodayStr();
    if (meta.dailyDate !== today) {
      meta.dailyDate = today;
      meta.freeHammerLeft = getBuffs().dailyFreeHammers;
      saveMeta();
    }
  }
  refreshDailyProps();
  saveMeta();

  // 3. 屏幕布局度量与可点击热区表
  var layout = {
    winW: 390,
    winH: 844,
    dpr: 2,
    topHudY: 44,
    metaBarY: 86,
    stageTop: 120,
    dockY: 752,
    stageScale: 1,
    stageOffsetX: 0,
    stageOffsetY: 120
  };
  var uiHitBoxes = [];

  function registerHitBox(id, x, y, w, h, onTap) {
    uiHitBoxes.push({ id: id, x: x, y: y, w: w, h: h, onTap: onTap });
  }

  function applyViewport(vp) {
    layout.winW = vp.width;
    layout.winH = vp.height;
    layout.dpr = vp.dpr;
    canvas.width = Math.round(vp.width * vp.dpr);
    canvas.height = Math.round(vp.height * vp.dpr);

    // 若右上角有微信官方胶囊按钮，HUD 放在胶囊下沿或与其齐平避让右侧
    var hudTop = vp.capsuleBottom > 0 ? vp.capsuleBottom + 6 : Math.max(24, vp.safeTop + 4);
    layout.topHudY = hudTop;
    layout.metaBarY = hudTop + 40;
    layout.stageTop = layout.metaBarY + 34;

    var dockH = 74;
    layout.dockY = vp.height - Math.max(10, vp.safeBottom) - dockH;

    var availW = vp.width;
    var availH = Math.max(320, layout.dockY - layout.stageTop - 4);
    var sc = Math.min(availW / STAGE_W, availH / STAGE_H);
    layout.stageScale = sc;
    layout.stageOffsetX = (availW - STAGE_W * sc) * 0.5;
    layout.stageOffsetY = layout.stageTop + (availH - STAGE_H * sc) * 0.5;
  }

  // 4. 核心游戏运行态
  var state = {
    levelSpec: null,
    baseHoles: [],
    boxQueue: [],
    activeBoxIdx: 0,
    outgoingBoxes: [],
    bufferCapacity: 5,
    bufferSlots: [null, null, null, null, null, null, null],
    externalTray: [],
    flyingScrews: [],
    slidingPins: [],
    particles: [],
    shards: [],
    floatingTexts: [],
    hammerMode: false,
    adsUsedThisLevel: 0,
    adRevivesUsed: 0,
    coinRevivesUsed: 0,
    hardFailed: false,
    clearUsesThisLevel: 0,
    hammerUsesThisLevel: 0,
    pendingWood: 0,
    pendingBp: 0,
    levelPage: 0,
    comboCount: 0,
    comboTimer: 0,
    levelScore: 0,
    levelStartTime: 0,
    winTriggered: false,
    modal: null, // null | 'crisis' | 'win' | 'courtyard' | 'levels' | 'sim_ad'
    adSession: null,
    lastWinLoot: { wood: 0, bp: 0, coins: 0, elapsed: '0.0', stars: 3, doubled: false, isFirstClear: true },
    selectedCyStage: 1,
    animTime: 0,
    shakeTime: 0,
    shakeMag: 0,
    toastMsg: '',
    toastTimer: 0
  };

  function showToast(msg, sec) {
    state.toastMsg = msg;
    state.toastTimer = sec || 1.8;
  }

  function triggerShake(mag, sec) {
    state.shakeMag = Math.max(state.shakeMag, mag);
    state.shakeTime = Math.max(state.shakeTime, sec);
  }

  var fallingWorld = FallingPhysics.createFallingWorld({
    width: STAGE_W,
    playBottom: 594,
    onCollision: function (cx, cy, impulse) {
      sound.playPlateCollide(impulse);
      spawnDustBurst(Physics.clamp(cx, 36, STAGE_W - 36), Physics.clamp(cy, 200, 588), 3);
    }
  });

  var physicsWorld = Physics.createPhysicsWorld({
    width: STAGE_W,
    playBottom: 594,
    occlusionThreshold: 3.5,
    fallingAdapter: fallingWorld,
    onBoardSwingStart: function (plate, pivotScrew) {
      sound.playSwingStart();
      spawnFloatingText(pivotScrew.x, pivotScrew.y - 18, '单钉摆动!', '#fde68a', 11);
    },
    onBoardImpactDrop: function (plate) {
      sound.playBoardDrop(plate.layer);
      Adapter.vibrateShort('medium');
      triggerShake(3.5, 0.14);
      spawnDustBurst(Physics.clamp(plate.x, 48, 342), 584, 9);
    }
  });

  var ACTIVE_BOX_RECT = { x: 22, y: 10, w: 204, h: 70 };
  var NEXT_BOX_RECT = { x: 238, y: 18, w: 134, h: 56 };

  function getActiveBoxSlotPos(slotIdx) {
    return { x: ACTIVE_BOX_RECT.x + 56 + slotIdx * 46, y: ACTIVE_BOX_RECT.y + 44 };
  }

  function getBufferSlotPos(slotIdx) {
    return { x: 44 + slotIdx * 50.3, y: 112 };
  }

  function getExternalTraySlotPos(idx, totalCount) {
    var n = Math.max(1, totalCount);
    var step = Math.min(28, 290 / Math.max(1, n));
    var startX = 195 - ((n - 1) * step) * 0.5;
    return { x: startX + idx * step, y: 154 };
  }

  function startLevel(lvNum) {
    var targetLv = Physics.clamp(Math.floor(lvNum) || 1, 1, Levels.TOTAL_LEVELS);
    if (targetLv > unlockedLevel) {
      showToast('🔒 请先通关第 ' + unlockedLevel + ' 关解锁！', 1.8);
      return false;
    }
    currentLevelNum = targetLv;
    Adapter.setStorage(STORE_KEYS.CURRENT, currentLevelNum);
    refreshDailyProps();

    var buffs = getBuffs();
    var spec = Levels.getLevel(currentLevelNum);
    state.levelSpec = spec;
    physicsWorld.loadLevel(spec);

    state.baseHoles = [];
    for (var i = 0; i < spec.screws.length; i++) {
      state.baseHoles.push({ x: spec.screws[i].x, y: spec.screws[i].y });
    }

    state.boxQueue = [];
    for (var b = 0; b < spec.boxQueue.length; b++) {
      state.boxQueue.push({ color: spec.boxQueue[b], assigned: 0, filled: 0, slideOffset: 0 });
    }
    state.activeBoxIdx = 0;
    state.outgoingBoxes = [];
    state.bufferCapacity = buffs.startBufferCap;
    state.bufferSlots = [null, null, null, null, null, null, null];
    state.externalTray = [];
    state.flyingScrews = [];
    state.particles = [];
    state.shards = [];
    state.floatingTexts = [];
    state.hammerMode = false;
    state.adsUsedThisLevel = 0;
    state.adRevivesUsed = 0;
    state.coinRevivesUsed = 0;
    state.hardFailed = false;
    state.clearUsesThisLevel = 0;
    state.hammerUsesThisLevel = 0;
    state.pendingWood = 0;
    state.pendingBp = 0;
    state.comboCount = 0;
    state.comboTimer = 0;
    state.levelScore = 0;
    state.levelStartTime = Adapter.nowMs();
    if (state.winTimerId) {
      clearTimeout(state.winTimerId);
      state.winTimerId = null;
    }
    state.levelRunToken = (state.levelRunToken || 0) + 1;
    state.winTriggered = false;
    state.modal = null;
    state.shakeTime = 0;
    return true;
  }

  function canAffordNextStage() {
    if (meta.pavilionStage >= COURTYARD_STAGES.length) return false;
    var nextCfg = COURTYARD_STAGES[meta.pavilionStage];
    return meta.wood >= nextCfg.woodCost && meta.blueprints >= nextCfg.bpCost;
  }

  // ==========================================================================
  // 螺丝飞行与三消封箱核心流转
  // ==========================================================================
  function spawnFlyingScrew(color, fromX, fromY, toX, toY, duration, onArrive) {
    var midX = (fromX + toX) * 0.5 + (fromX < toX ? -18 : 18);
    var midY = Math.min(fromY, toY) - 48;
    state.flyingScrews.push({
      color: color,
      x0: fromX,
      y0: fromY,
      cx: midX,
      cy: midY,
      x1: toX,
      y1: toY,
      x: fromX,
      y: fromY,
      t: 0,
      duration: duration || 0.24,
      spin: 0,
      scale: 1.15,
      onArrive: onArrive
    });
  }

  function findEmptyBufferSlot() {
    for (var i = 0; i < state.bufferCapacity; i++) {
      if (state.bufferSlots[i] === null) return i;
    }
    return -1;
  }

  function countOccupiedBuffer() {
    var c = 0;
    for (var i = 0; i < state.bufferCapacity; i++) {
      if (state.bufferSlots[i] !== null) c++;
    }
    return c;
  }

  function autoDrainMatchingToActiveBox() {
    if (state.activeBoxIdx >= state.boxQueue.length) return;
    var activeBox = state.boxQueue[state.activeBoxIdx];
    if (!activeBox || activeBox.assigned >= 3) return;

    for (var i = 0; i < state.bufferCapacity && activeBox.assigned < 3; i++) {
      var bItem = state.bufferSlots[i];
      if (bItem && bItem.state === 'landed' && bItem.color === activeBox.color) {
        var slotIdx = activeBox.assigned++;
        state.bufferSlots[i] = null;
        var fromPos = getBufferSlotPos(i);
        var toPos = getActiveBoxSlotPos(slotIdx);
        (function (box) {
          spawnFlyingScrew(bItem.color, fromPos.x, fromPos.y, toPos.x, toPos.y, 0.22, function () {
            onScrewArriveInBox(box);
          });
        })(activeBox);
      }
    }

    for (var t = 0; t < state.externalTray.length && activeBox.assigned < 3; ) {
      var tItem = state.externalTray[t];
      if (tItem && tItem.state === 'landed' && tItem.color === activeBox.color) {
        var fromTray = getExternalTraySlotPos(t, state.externalTray.length);
        state.externalTray.splice(t, 1);
        var bSlot = activeBox.assigned++;
        var dest = getActiveBoxSlotPos(bSlot);
        (function (box) {
          spawnFlyingScrew(tItem.color, fromTray.x, fromTray.y, dest.x, dest.y, 0.24, function () {
            onScrewArriveInBox(box);
          });
        })(activeBox);
      } else {
        t++;
      }
    }
  }

  function onScrewArriveInBox(box) {
    box.filled++;
    var slotPos = getActiveBoxSlotPos(Math.min(2, box.filled - 1));
    spawnSparkBurst(slotPos.x, slotPos.y, Levels.SCREW_COLORS[box.color].light, 7);
    sound.playScrewInBox(box.filled);

    if (box.filled >= 3 && state.boxQueue[state.activeBoxIdx] === box) {
      completeCurrentActiveBox();
    } else {
      evaluateCrisisOrVictory();
    }
  }

  function completeCurrentActiveBox() {
    var finishedBox = state.boxQueue[state.activeBoxIdx];
    if (!finishedBox) return;

    var buffs = getBuffs();
    state.comboCount = state.comboTimer > 0 ? state.comboCount + 1 : 1;
    state.comboTimer = 3.5;
    sound.playBoxSeal(state.comboCount);
    Adapter.vibrateShort('medium');

    var gainedScore = Math.round(90 * state.comboCount * buffs.comboScoreMul);
    state.levelScore += gainedScore;
    var sealWood = state.comboCount >= 2 ? 2 : 1;
    state.pendingWood += sealWood;

    spawnSparkBurst(124, 45, Levels.SCREW_COLORS[finishedBox.color].hex, 16);
    spawnFloatingText(124, 38, '封箱 +' + gainedScore + '分 +🪵' + sealWood, '#fde68a', 12);

    state.outgoingBoxes.push({
      color: finishedBox.color,
      x: ACTIVE_BOX_RECT.x,
      y: ACTIVE_BOX_RECT.y,
      vx: -250,
      vy: -130,
      scale: 1.04,
      alpha: 1
    });

    state.activeBoxIdx++;
    if (state.activeBoxIdx < state.boxQueue.length) {
      var nextActive = state.boxQueue[state.activeBoxIdx];
      nextActive.slideOffset = 140;
      if (nextActive.filled >= 3) {
        completeCurrentActiveBox();
        return;
      }
      autoDrainMatchingToActiveBox();
    }
    evaluateCrisisOrVictory();
  }

  function evaluateCrisisOrVictory() {
    if (state.winTriggered) return;

    if (state.activeBoxIdx >= state.boxQueue.length && state.flyingScrews.length === 0) {
      state.winTriggered = true;
      var expectedToken = state.levelRunToken;
      if (state.winTimerId) clearTimeout(state.winTimerId);
      state.winTimerId = setTimeout(function () {
        state.winTimerId = null;
        if (state.levelRunToken !== expectedToken || !state.winTriggered) return;
        onLevelWin();
      }, 340);
      return;
    }

    if (state.flyingScrews.length > 0) return;
    autoDrainMatchingToActiveBox();
    if (state.flyingScrews.length > 0) return;

    var landed = 0;
    for (var i = 0; i < state.bufferCapacity; i++) {
      if (state.bufferSlots[i] && state.bufferSlots[i].state === 'landed') landed++;
    }
    if (landed >= state.bufferCapacity && state.modal !== 'crisis') {
      sound.playSlotFullAlarm();
      Adapter.vibrateLong();
      triggerShake(5.2, 0.25);
      state.hardFailed = state.adRevivesUsed >= 1 && state.coinRevivesUsed >= 1;
      state.modal = 'crisis';
    }
  }

  function onLevelWin() {
    sound.playVictory();
    Adapter.vibrateShort('heavy');
    for (var k = 0; k < 3; k++) {
      spawnSparkBurst(85 + k * 110, 240, Levels.SCREW_COLORS[k % 7].hex, 20);
    }

    var lv = state.levelSpec.level;
    var isFirstClear = !clearedMap[lv];
    var stars = state.adsUsedThisLevel === 0 ? 3 : 2;
    clearedMap[lv] = Math.max(clearedMap[lv] || 0, stars);
    Adapter.setStorage(STORE_KEYS.CLEARED, clearedMap);

    if (lv >= unlockedLevel && lv < Levels.TOTAL_LEVELS) {
      unlockedLevel = lv + 1;
      Adapter.setStorage(STORE_KEYS.UNLOCKED, unlockedLevel);
    }

    var buffs = getBuffs();
    var tierMul = state.levelSpec.rewardMul || 1.0;
    var dropWood = 0;
    var dropBp = 0;
    var dropCoins = 0;

    if (isFirstClear) {
      dropWood = Math.round((13 + lv * 1.4) * tierMul * buffs.woodDropMul) + state.pendingWood;
      dropBp = 1 + (state.levelSpec.isSuperHard ? 2 : state.levelSpec.isHard ? 1 : 0) + state.pendingBp;
      dropCoins = Math.round((28 + Math.min(80, lv * 2) + (stars === 3 ? 12 : 0)) * tierMul) + buffs.startCoins;
      meta.totalScore += state.levelScore + lv * 100;
    } else {
      dropWood = 3;
    }

    meta.wood += dropWood;
    meta.blueprints += dropBp;
    meta.coins += dropCoins;
    state.pendingWood = 0;
    state.pendingBp = 0;
    state.levelScore = 0;
    saveMeta();

    state.lastWinLoot = {
      wood: dropWood,
      bp: dropBp,
      coins: dropCoins,
      elapsed: ((Adapter.nowMs() - state.levelStartTime) / 1000).toFixed(1),
      stars: stars,
      doubled: false,
      isFirstClear: isFirstClear
    };
    state.modal = 'win';
  }

  // ==========================================================================
  // 激励视频与分享复活道具逻辑
  // ==========================================================================
  function requestProp(propType) {
    sound.unlock();
    if (state.winTriggered && propType !== 'double_loot') return;

    if (propType === 'expand') {
      if (state.bufferCapacity >= 7) {
        showToast('备用孔已扩至上限 7 孔！', 1.5);
        return;
      }
    } else if (propType === 'hammer') {
      if (state.hammerUsesThisLevel >= 2) {
        showToast('🔨 本关神锤限用 2 次！', 1.5);
        return;
      }
      if (state.hammerMode) {
        showToast('🔨 神锤已就绪，请点击要敲碎的木板！', 1.5);
        return;
      }
      if (physicsWorld.getRemainingPlateCount() <= 0) return;
      if (meta.freeHammerLeft > 0) {
        meta.freeHammerLeft--;
        state.hammerUsesThisLevel++;
        saveMeta();
        sound.playPropGrant();
        Adapter.vibrateShort('medium');
        state.hammerMode = true;
        showToast('🏯 已启用古建免费神锤（剩余 ' + meta.freeHammerLeft + ' 次）', 2.0);
        return;
      }
    } else if (propType === 'clear') {
      if (state.clearUsesThisLevel >= 1) {
        showToast('🧹 本关底部清空暂存限用 1 次！', 1.5);
        return;
      }
      if (countOccupiedBuffer() === 0) {
        showToast('备用孔为空，无需清空！', 1.4);
        return;
      }
    } else if (propType === 'crisis_clear') {
      if (state.adRevivesUsed >= 1) return;
    }

    // 优先调用微信/抖音真实激励视频组件，无广告位时自动回退至画布 3 秒模拟视频
    Adapter.showRewardedVideoAd({
      onReward: function () {
        grantPropReward(propType);
      },
      onCancel: function () {
        showToast('需完整观看激励视频才可领取道具哦', 1.6);
      },
      onFallbackSim: function () {
        var adInfo = FAKE_ADS[(state.adsUsedThisLevel + currentLevelNum) % FAKE_ADS.length];
        state.adSession = {
          propType: propType,
          prevModal: state.modal,
          elapsed: 0,
          duration: 3.0,
          title: adInfo.title,
          slogan: adInfo.slogan
        };
        state.modal = 'sim_ad';
      }
    });
  }

  function grantPropReward(propType) {
    sound.playPropGrant();
    Adapter.vibrateShort('medium');

    if (propType === 'double_loot') {
      if (state.lastWinLoot.isFirstClear && !state.lastWinLoot.doubled) {
        state.lastWinLoot.doubled = true;
        meta.wood += state.lastWinLoot.wood;
        meta.blueprints += state.lastWinLoot.bp;
        meta.coins += state.lastWinLoot.coins;
        saveMeta();
        state.modal = 'win';
        showToast('🎉 双倍楠木与秘传图纸已入库！', 1.8);
      }
      return;
    }

    state.modal = null;
    state.adsUsedThisLevel++;

    if (propType === 'expand') {
      state.bufferCapacity = Math.min(7, state.bufferCapacity + 1);
      showToast('🎉 成功扩充至 ' + state.bufferCapacity + ' 个备用螺丝孔位！', 1.8);
      evaluateCrisisOrVictory();
    } else if (propType === 'hammer') {
      state.hammerUsesThisLevel++;
      state.hammerMode = true;
      showToast('🔨 鲁班神锤就绪：点击任意挡路木板直接敲碎！', 2.2);
    } else if (propType === 'clear') {
      state.clearUsesThisLevel++;
      executeClearBufferToTray();
    } else if (propType === 'crisis_clear') {
      state.adRevivesUsed++;
      executeClearBufferToTray();
    }
  }

  function executeClearBufferToTray() {
    var moved = 0;
    for (var i = 0; i < state.bufferCapacity; i++) {
      var item = state.bufferSlots[i];
      if (item) {
        var fromPos = getBufferSlotPos(i);
        state.bufferSlots[i] = null;
        var trayEntry = { color: item.color, state: 'flying' };
        state.externalTray.push(trayEntry);
        var toPos = getExternalTraySlotPos(state.externalTray.length - 1, state.externalTray.length);
        (function (entry) {
          spawnFlyingScrew(entry.color, fromPos.x, fromPos.y, toPos.x, toPos.y, 0.24, function () {
            entry.state = 'landed';
            autoDrainMatchingToActiveBox();
            evaluateCrisisOrVictory();
          });
        })(trayEntry);
        moved++;
      }
    }
    if (moved > 0) showToast('🧹 已移走 ' + moved + ' 颗螺丝，备用孔全空！', 1.8);
  }

  function executeHammerOnPlate(plate) {
    state.hammerMode = false;
    var px = plate.x;
    var py = plate.y;
    var mat = Levels.LAYER_MATERIALS[plate.layer % Levels.LAYER_MATERIALS.length];
    var res = physicsWorld.smashPlate(plate.id);
    if (!res) return;

    sound.playHammerSmash();
    Adapter.vibrateShort('heavy');
    triggerShake(7.0, 0.24);
    spawnPlateShards(px, py, mat.fill, mat.edge, 14);
    state.pendingWood += 3;
    spawnFloatingText(px, py - 12, '🔨 神锤碎板 +🪵3(暂存)', '#fde68a', 13);

    for (var i = 0; i < res.releasedScrews.length; i++) {
      var s = res.releasedScrews[i];
      var activeBox = state.boxQueue[state.activeBoxIdx];
      if (activeBox && s.color === activeBox.color && activeBox.assigned < 3) {
        var slotIdx = activeBox.assigned++;
        var dest = getActiveBoxSlotPos(slotIdx);
        (function (box) {
          spawnFlyingScrew(s.color, s.x, s.y, dest.x, dest.y, 0.26, function () {
            onScrewArriveInBox(box);
          });
        })(activeBox);
      } else {
        var trayEntry = { color: s.color, state: 'flying' };
        state.externalTray.push(trayEntry);
        var destTray = getExternalTraySlotPos(state.externalTray.length - 1, state.externalTray.length);
        (function (entry) {
          spawnFlyingScrew(s.color, s.x, s.y, destTray.x, destTray.y, 0.28, function () {
            entry.state = 'landed';
            autoDrainMatchingToActiveBox();
            evaluateCrisisOrVictory();
          });
        })(trayEntry);
      }
    }
    if (res.releasedScrews.length === 0) evaluateCrisisOrVictory();
  }

  function upgradeCourtyardStage() {
    if (meta.pavilionStage >= COURTYARD_STAGES.length) return;
    var cfg = COURTYARD_STAGES[meta.pavilionStage];
    if (meta.wood < cfg.woodCost || meta.blueprints < cfg.bpCost) {
      showToast('建材不足，拆螺丝与通关均可掉落！', 1.6);
      return;
    }
    var prevFree = getBuffs().dailyFreeHammers;
    meta.wood -= cfg.woodCost;
    meta.blueprints -= cfg.bpCost;
    meta.pavilionStage += 1;
    var nextFree = getBuffs().dailyFreeHammers;
    if (nextFree > prevFree) meta.freeHammerLeft += (nextFree - prevFree);
    if (meta.pavilionStage >= 6 && state.bufferCapacity < 6) state.bufferCapacity = 6;

    saveMeta();
    sound.playBuildUpgrade();
    Adapter.vibrateShort('heavy');
    state.selectedCyStage = Math.min(6, meta.pavilionStage + 1);
    showToast('🏯 恭喜落成「' + cfg.shortName + '」！增益永久生效！', 2.2);
  }

  // ==========================================================================
  // 触摸事件分发
  // ==========================================================================
  function handleScreenTouch(sx, sy) {
    if (ComplianceGate.handleOverlayTouch(sx, sy)) return;
    sound.unlock();

    // 1. 优先命中当前帧注册的顶层 UI 按钮热区（逆序确保弹窗按钮高于底层按钮）
    for (var i = uiHitBoxes.length - 1; i >= 0; i--) {
      var b = uiHitBoxes[i];
      if (sx >= b.x && sx <= b.x + b.w && sy >= b.y && sy <= b.y + b.h) {
        if (b.onTap) b.onTap();
        return;
      }
    }

    // 若有弹窗打开，拦截底层舞台点击
    if (state.modal || state.winTriggered) return;

    // 2. 映射至 390×608 逻辑舞台坐标
    var lx = (sx - layout.stageOffsetX) / layout.stageScale;
    var ly = (sy - layout.stageOffsetY) / layout.stageScale;
    if (lx < 0 || lx > STAGE_W || ly < 0 || ly > STAGE_H) return;

    // 快捷点击备用孔右侧 + 号扩孔
    if (ly >= 88 && ly <= 136 && state.bufferCapacity < 7) {
      for (var exp = state.bufferCapacity; exp < 7; exp++) {
        var sp = getBufferSlotPos(exp);
        if (Math.hypot(lx - sp.x, ly - sp.y) <= 20) {
          requestProp('expand');
          return;
        }
      }
    }

    if (state.hammerMode) {
      var targetPlate = physicsWorld.pickTopPlateAt(lx, ly);
      if (!targetPlate) {
        showToast('🔨 请点击场上要敲碎的木板！', 1.4);
        return;
      }
      executeHammerOnPlate(targetPlate);
      return;
    }

    var screw = physicsWorld.pickScrewAt(lx, ly, 28);
    if (!screw) return;

    if (screw.occluded) {
      screw.shakeTimer = 0.34;
      if (screw.occludingPlateId && physicsWorld.plateById[screw.occludingPlateId]) {
        physicsWorld.plateById[screw.occludingPlateId].hoverHighlight = 0.72;
      }
      sound.playBlocked();
      Adapter.vibrateShort('light');
      triggerShake(2.2, 0.09);
      return;
    }

    attemptUnscrew(screw);
  }

  function attemptUnscrew(screw) {
    var activeBox = state.boxQueue[state.activeBoxIdx];
    var nextBox = state.boxQueue[state.activeBoxIdx + 1];

    if (activeBox && screw.color === activeBox.color && activeBox.assigned < 3) {
      var slotIdx = activeBox.assigned++;
      detachScrewWithLoot(screw);
      var dest = getActiveBoxSlotPos(slotIdx);
      spawnFlyingScrew(screw.color, screw.x, screw.y, dest.x, dest.y, 0.25, function () {
        onScrewArriveInBox(activeBox);
      });
      return;
    }

    if (activeBox && activeBox.assigned >= 3 && nextBox && screw.color === nextBox.color && nextBox.assigned < 3) {
      var nextSlot = nextBox.assigned++;
      detachScrewWithLoot(screw);
      var nextDest = getActiveBoxSlotPos(nextSlot);
      spawnFlyingScrew(screw.color, screw.x, screw.y, nextDest.x, nextDest.y, 0.32, function () {
        onScrewArriveInBox(nextBox);
      });
      return;
    }

    var bufIdx = findEmptyBufferSlot();
    if (bufIdx === -1) {
      sound.playSlotFullAlarm();
      Adapter.vibrateLong();
      evaluateCrisisOrVictory();
      return;
    }

    var bufEntry = { color: screw.color, state: 'flying' };
    state.bufferSlots[bufIdx] = bufEntry;
    detachScrewWithLoot(screw);
    var bufPos = getBufferSlotPos(bufIdx);
    spawnFlyingScrew(screw.color, screw.x, screw.y, bufPos.x, bufPos.y, 0.23, function () {
      if (state.bufferSlots[bufIdx] === bufEntry) {
        bufEntry.state = 'landed';
        sound.playBufferLand(bufIdx);
      }
      evaluateCrisisOrVictory();
    });
  }

  function getMortiseSlotAngle(screw, plate) {
    if (!plate || !plate.holes || plate.holes.length < 2) return 0;
    var h0 = plate.holes[0];
    var h1 = plate.holes[1];
    return plate.angle + Math.atan2(h0.ly - h1.ly, h0.lx - h1.lx);
  }

  function isMortisePin(screw, plate) {
    if (currentLevelNum < 2 || !plate || plate.layer < 1 || !plate.holes || plate.holes.length < 2) {
      return false;
    }
    var mat = Levels.LAYER_MATERIALS[plate.layer % Levels.LAYER_MATERIALS.length];
    if (!mat || mat.kind !== 'wood') return false;
    return screw.id === plate.holes[0].screwId || screw.holeIndex === 0;
  }

  function detachScrewWithLoot(screw) {
    var plate = physicsWorld.plateById[screw.plateId];
    if (isMortisePin(screw, plate)) {
      var slotAng = getMortiseSlotAngle(screw, plate);
      sound.playMortiseSlide();
      state.slidingPins.push({
        x: screw.x,
        y: screw.y,
        angle: slotAng,
        color: screw.color,
        radius: screw.radius,
        t: 0,
        duration: 0.11
      });
      spawnSparkBurst(screw.x + Math.cos(slotAng) * 8, screw.y + Math.sin(slotAng) * 8, '#e8cfa0', 6);
    } else {
      sound.playUnscrew();
      spawnSparkBurst(screw.x, screw.y, Levels.SCREW_COLORS[screw.color].light, 8);
    }
    Adapter.vibrateShort('light');

    var buffs = getBuffs();
    var woodGain = buffs.woodDropMul > 1.2 && screw.id % 2 === 0 ? 2 : 1;
    state.pendingWood += woodGain;

    var res = physicsWorld.detachScrew(screw.id);
    if (res && res.plate && res.plate.state === 'falling' && res.plate.layer >= 3 && res.plate.id % 4 === 0) {
      state.pendingBp += 1;
      spawnFloatingText(screw.x, screw.y - 18, '+🪵' + woodGain + ' +📜图纸(通关入库)', '#fde047', 11);
    } else {
      spawnFloatingText(screw.x, screw.y - 14, '+🪵' + woodGain, '#fcd34d', 10.5);
    }
  }

  // ==========================================================================
  // 粒子与特效生成
  // ==========================================================================
  function spawnSparkBurst(x, y, color, count) {
    for (var i = 0; i < count; i++) {
      var ang = (Math.PI * 2 * i) / count + Math.random() * 0.5;
      var spd = 45 + Math.random() * 110;
      state.particles.push({
        x: x,
        y: y,
        vx: Math.cos(ang) * spd,
        vy: Math.sin(ang) * spd - 24,
        r: 2.2 + Math.random() * 2.4,
        color: color,
        life: 0.36 + Math.random() * 0.2,
        maxLife: 0.56
      });
    }
  }

  function spawnDustBurst(x, y, count) {
    for (var i = 0; i < count; i++) {
      state.particles.push({
        x: x + (Math.random() - 0.5) * 56,
        y: y,
        vx: (Math.random() - 0.5) * 85,
        vy: -35 - Math.random() * 60,
        r: 2.4 + Math.random() * 2.8,
        color: 'rgba(226, 188, 140, 0.85)',
        life: 0.35 + Math.random() * 0.18,
        maxLife: 0.53
      });
    }
  }

  function spawnPlateShards(x, y, fill, edge, count) {
    for (var i = 0; i < count; i++) {
      var ang = (Math.PI * 2 * i) / count + (Math.random() - 0.5) * 0.35;
      var spd = 90 + Math.random() * 175;
      state.shards.push({
        x: x,
        y: y,
        vx: Math.cos(ang) * spd,
        vy: Math.sin(ang) * spd - 55,
        rot: Math.random() * Math.PI * 2,
        omega: (Math.random() - 0.5) * 12,
        w: 12 + Math.random() * 12,
        h: 8 + Math.random() * 9,
        fill: fill,
        edge: edge,
        life: 0.56 + Math.random() * 0.18
      });
    }
  }

  function spawnFloatingText(x, y, text, color, size) {
    state.floatingTexts.push({
      x: Physics.clamp(x, 60, STAGE_W - 60),
      y: y,
      text: text,
      color: color || '#fff',
      size: size || 12,
      life: 0.85,
      maxLife: 0.85
    });
  }

  // ==========================================================================
  // 纯 Canvas 2D 全屏绘制管线
  // ==========================================================================
  function drawButton(id, x, y, w, h, radius, bgTop, bgBot, borderCol, label, textCol, fontSize, onTap) {
    var grad = ctx.createLinearGradient(x, y, x, y + h);
    grad.addColorStop(0, bgTop);
    grad.addColorStop(1, bgBot);
    roundRectPath(ctx, x, y, w, h, radius);
    ctx.fillStyle = grad;
    ctx.fill();
    if (borderCol) {
      ctx.strokeStyle = borderCol;
      ctx.lineWidth = 1.2;
      ctx.stroke();
    }
    ctx.fillStyle = textCol || '#fff';
    ctx.font = 'bold ' + (fontSize || 13) + 'px sans-serif';
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillText(label, x + w * 0.5, y + h * 0.5 + 0.5);
    ctx.textBaseline = 'alphabetic';
    if (onTap) registerHitBox(id, x, y, w, h, onTap);
  }

  function drawMetallicScrew(x, y, radius, colorIdx, spinAngle, isOccluded) {
    var col = Levels.SCREW_COLORS[colorIdx % Levels.SCREW_COLORS.length];
    ctx.save();
    ctx.translate(x, y);
    if (isOccluded) ctx.globalAlpha = 0.52;

    ctx.beginPath();
    ctx.arc(0, 2, radius + 1.1, 0, Math.PI * 2);
    ctx.fillStyle = 'rgba(0,0,0,0.42)';
    ctx.fill();

    ctx.beginPath();
    ctx.arc(0, 0, radius, 0, Math.PI * 2);
    ctx.fillStyle = col.rim;
    ctx.fill();

    var grad = ctx.createRadialGradient(-radius * 0.34, -radius * 0.36, radius * 0.1, 0, 0, radius * 0.95);
    grad.addColorStop(0, col.light);
    grad.addColorStop(0.48, col.hex);
    grad.addColorStop(1, col.dark);
    ctx.beginPath();
    ctx.arc(0, 0, radius * 0.88, 0, Math.PI * 2);
    ctx.fillStyle = grad;
    ctx.fill();

    ctx.save();
    ctx.rotate(spinAngle || 0);
    ctx.strokeStyle = 'rgba(22, 10, 6, 0.74)';
    ctx.fillStyle = 'rgba(22, 10, 6, 0.74)';
    ctx.lineWidth = Math.max(2, radius * 0.2);
    ctx.lineCap = 'round';
    var sr = radius * 0.44;
    if (col.drive === 'cross') {
      ctx.beginPath();
      ctx.moveTo(-sr, 0); ctx.lineTo(sr, 0);
      ctx.moveTo(0, -sr); ctx.lineTo(0, sr);
      ctx.stroke();
    } else if (col.drive === 'hex') {
      ctx.beginPath();
      for (var h = 0; h < 6; h++) {
        var ha = (Math.PI / 3) * h;
        if (h === 0) ctx.moveTo(Math.cos(ha) * sr, Math.sin(ha) * sr);
        else ctx.lineTo(Math.cos(ha) * sr, Math.sin(ha) * sr);
      }
      ctx.closePath();
      ctx.fill();
    } else if (col.drive === 'star') {
      for (var st = 0; st < 3; st++) {
        var sa = (Math.PI / 3) * st;
        ctx.beginPath();
        ctx.moveTo(-Math.cos(sa) * sr, -Math.sin(sa) * sr);
        ctx.lineTo(Math.cos(sa) * sr, Math.sin(sa) * sr);
        ctx.stroke();
      }
    } else if (col.drive === 'square') {
      ctx.fillRect(-sr * 0.72, -sr * 0.72, sr * 1.44, sr * 1.44);
    } else if (col.drive === 'tri') {
      ctx.beginPath();
      ctx.moveTo(0, -sr);
      ctx.lineTo(sr * 0.88, sr * 0.62);
      ctx.lineTo(-sr * 0.88, sr * 0.62);
      ctx.closePath();
      ctx.fill();
    } else {
      ctx.beginPath();
      ctx.arc(0, 0, sr * 0.68, 0, Math.PI * 2);
      ctx.stroke();
    }
    ctx.restore();

    if (isOccluded) {
      ctx.globalAlpha = 0.8;
      ctx.setLineDash([2.5, 2.5]);
      ctx.beginPath();
      ctx.arc(0, 0, radius + 1.4, 0, Math.PI * 2);
      ctx.strokeStyle = 'rgba(255,255,255,0.55)';
      ctx.lineWidth = 1.1;
      ctx.stroke();
    }
    ctx.restore();
  }

  function renderStageContent() {
    // 1. 顶部收纳目标盒导轨
    roundRectPath(ctx, 14, 6, 362, 78, 14);
    ctx.fillStyle = 'rgba(22, 13, 8, 0.62)';
    ctx.fill();
    ctx.strokeStyle = 'rgba(246, 198, 126, 0.2)';
    ctx.lineWidth = 1;
    ctx.stroke();

    var nextBox = state.boxQueue[state.activeBoxIdx + 1];
    var remBoxes = Math.max(0, state.boxQueue.length - state.activeBoxIdx - 2);
    if (nextBox) {
      var nCol = Levels.SCREW_COLORS[nextBox.color];
      roundRectPath(ctx, NEXT_BOX_RECT.x, NEXT_BOX_RECT.y, NEXT_BOX_RECT.w, NEXT_BOX_RECT.h, 11);
      ctx.fillStyle = 'rgba(38, 24, 15, 0.85)';
      ctx.fill();
      ctx.strokeStyle = nCol.hex;
      ctx.lineWidth = 1.5;
      ctx.stroke();

      ctx.fillStyle = 'rgba(255, 240, 218, 0.82)';
      ctx.font = 'bold 10px sans-serif';
      ctx.textAlign = 'left';
      ctx.fillText('下一盒·' + nCol.name, NEXT_BOX_RECT.x + 9, NEXT_BOX_RECT.y + 16);
      if (remBoxes > 0) {
        ctx.fillStyle = '#fde68a';
        ctx.textAlign = 'right';
        ctx.fillText('+' + remBoxes + '盒', NEXT_BOX_RECT.x + NEXT_BOX_RECT.w - 8, NEXT_BOX_RECT.y + 16);
      }

      for (var ns = 0; ns < 3; ns++) {
        var sx = NEXT_BOX_RECT.x + 32 + ns * 35;
        var sy = NEXT_BOX_RECT.y + 37;
        ctx.beginPath();
        ctx.arc(sx, sy, 9.5, 0, Math.PI * 2);
        ctx.fillStyle = 'rgba(12, 7, 4, 0.68)';
        ctx.fill();
        if (ns < nextBox.filled) drawMetallicScrew(sx, sy, 8.5, nextBox.color, 0, false);
      }
    }

    var activeBox = state.boxQueue[state.activeBoxIdx];
    if (activeBox) {
      var slideX = activeBox.slideOffset || 0;
      var bx = ACTIVE_BOX_RECT.x + slideX;
      var by = ACTIVE_BOX_RECT.y;
      var aCol = Levels.SCREW_COLORS[activeBox.color];

      roundRectPath(ctx, bx, by + 3, ACTIVE_BOX_RECT.w, ACTIVE_BOX_RECT.h, 13);
      ctx.fillStyle = aCol.rim;
      ctx.fill();

      var bGrad = ctx.createLinearGradient(bx, by, bx, by + ACTIVE_BOX_RECT.h);
      bGrad.addColorStop(0, aCol.hex);
      bGrad.addColorStop(1, aCol.dark);
      roundRectPath(ctx, bx, by, ACTIVE_BOX_RECT.w, ACTIVE_BOX_RECT.h, 13);
      ctx.fillStyle = bGrad;
      ctx.fill();
      ctx.strokeStyle = aCol.light;
      ctx.lineWidth = 1.7;
      ctx.stroke();

      ctx.fillStyle = '#fff';
      ctx.font = 'bold 11px sans-serif';
      ctx.textAlign = 'left';
      ctx.fillText('目标盒：' + aCol.name, bx + 12, by + 18);
      ctx.textAlign = 'right';
      ctx.fillStyle = '#fef08a';
      ctx.fillText(activeBox.filled + ' / 3', bx + ACTIVE_BOX_RECT.w - 12, by + 18);

      for (var s = 0; s < 3; s++) {
        var pos = getActiveBoxSlotPos(s);
        ctx.beginPath();
        ctx.arc(pos.x + slideX, pos.y, 15, 0, Math.PI * 2);
        ctx.fillStyle = 'rgba(15, 8, 4, 0.58)';
        ctx.fill();
        if (s < activeBox.filled) drawMetallicScrew(pos.x + slideX, pos.y, 13, activeBox.color, s * 0.5, false);
      }
    }

    // 2. 备用孔位横梁
    var occupied = countOccupiedBuffer();
    var nearFull = occupied >= state.bufferCapacity - 1;
    roundRectPath(ctx, 16, 90, 358, 44, 12);
    ctx.fillStyle = nearFull ? 'rgba(127, 29, 29, 0.75)' : 'rgba(52, 31, 18, 0.9)';
    ctx.fill();
    ctx.strokeStyle = nearFull ? '#f87171' : 'rgba(246, 198, 126, 0.36)';
    ctx.lineWidth = 1.4;
    ctx.stroke();

    for (var bi = 0; bi < 7; bi++) {
      var bPos = getBufferSlotPos(bi);
      if (bi < state.bufferCapacity) {
        ctx.beginPath();
        ctx.arc(bPos.x, bPos.y, 15, 0, Math.PI * 2);
        ctx.fillStyle = '#180e08';
        ctx.fill();
        ctx.strokeStyle = nearFull ? '#fca5a5' : '#d97706';
        ctx.lineWidth = 1.8;
        ctx.stroke();

        var bItem = state.bufferSlots[bi];
        if (bItem && bItem.state === 'landed') {
          drawMetallicScrew(bPos.x, bPos.y, 13, bItem.color, bi * 0.4, false);
        }
      } else {
        ctx.save();
        ctx.setLineDash([3, 3]);
        ctx.beginPath();
        ctx.arc(bPos.x, bPos.y, 14, 0, Math.PI * 2);
        ctx.strokeStyle = 'rgba(251, 191, 36, 0.5)';
        ctx.stroke();
        ctx.restore();
        ctx.fillStyle = '#fde68a';
        ctx.font = 'bold 13px sans-serif';
        ctx.textAlign = 'center';
        ctx.fillText('+', bPos.x, bPos.y + 4.5);
      }
    }

    // 3. 场外托盘与引导条
    roundRectPath(ctx, 22, 139, 346, 26, 8);
    ctx.fillStyle = state.externalTray.length > 0 ? 'rgba(120, 53, 15, 0.62)' : 'rgba(26, 15, 9, 0.45)';
    ctx.fill();
    if (state.externalTray.length > 0) {
      for (var t = 0; t < state.externalTray.length; t++) {
        if (state.externalTray[t].state === 'landed') {
          var tp = getExternalTraySlotPos(t, state.externalTray.length);
          drawMetallicScrew(tp.x, tp.y - 2, 10.5, state.externalTray[t].color, t * 0.3, false);
        }
      }
    } else if (state.hammerMode || nearFull) {
      ctx.fillStyle = nearFull ? '#fca5a5' : '#fde68a';
      ctx.font = 'bold 10.5px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText(
        state.hammerMode
          ? '🔨 点击木板敲碎'
          : '⚠️ 备用孔将满',
        195,
        156
      );
    } else {
      ctx.strokeStyle = 'rgba(210, 174, 124, 0.16)';
      ctx.lineWidth = 1;
      for (var tx = 44; tx <= 346; tx += 18) {
        ctx.beginPath();
        ctx.moveTo(tx, 149);
        ctx.lineTo(tx, tx % 36 === 0 ? 156 : 153);
        ctx.stroke();
      }
    }

    // 4. 实木底板与螺丝底孔
    roundRectPath(ctx, 14, 168, 362, 432, 18);
    ctx.fillStyle = '#1b0f08';
    ctx.fill();
    if (woodBgCanvas) {
      ctx.save();
      roundRectPath(ctx, 17, 171, 356, 424, 15);
      ctx.clip();
      ctx.drawImage(woodBgCanvas, 17, 171, 356, 424);
      ctx.restore();
    } else {
      roundRectPath(ctx, 17, 171, 356, 424, 15);
      ctx.fillStyle = '#4c2f1b';
      ctx.fill();
    }
    roundRectPath(ctx, 17, 171, 356, 424, 15);
    ctx.strokeStyle = '#855834';
    ctx.lineWidth = 2.4;
    ctx.stroke();

    for (var hi = 0; hi < state.baseHoles.length; hi++) {
      var bh = state.baseHoles[hi];
      ctx.beginPath();
      ctx.arc(bh.x, bh.y, 8.5, 0, Math.PI * 2);
      ctx.fillStyle = '#140b06';
      ctx.fill();
    }

    // 5. 多层异形板材与螺丝按层交替绘制
    var maxLayer = 0;
    for (var pi = 0; pi < physicsWorld.plates.length; pi++) {
      if (physicsWorld.plates[pi].layer > maxLayer) maxLayer = physicsWorld.plates[pi].layer;
    }
    for (var layer = 0; layer <= maxLayer; layer++) {
      for (var pIdx = 0; pIdx < physicsWorld.plates.length; pIdx++) {
        var plate = physicsWorld.plates[pIdx];
        if (plate.layer !== layer || plate.state === 'gone') continue;
        drawSinglePlate(plate);
      }
      for (var sIdx = 0; sIdx < physicsWorld.screws.length; sIdx++) {
        var sc = physicsWorld.screws[sIdx];
        if (sc.layer !== layer || sc.state !== 'pinned') continue;
        var sPlate = physicsWorld.plateById[sc.plateId];
        if (isMortisePin(sc, sPlate)) {
          var mAngle = getMortiseSlotAngle(sc, sPlate);
          var kick = sc.shakeTimer > 0 ? Math.sin(sc.shakeTimer * 52) * 4.5 : 0;
          drawMortisePin(
            sc.x + Math.cos(mAngle) * kick,
            sc.y + Math.sin(mAngle) * kick,
            sc.radius,
            sc.color,
            mAngle,
            sc.occluded
          );
        } else {
          var skX = sc.shakeTimer > 0 ? Math.sin(sc.shakeTimer * 62) * 4 : 0;
          drawMetallicScrew(sc.x + skX, sc.y, sc.radius, sc.color, sc.spinAngle, sc.occluded);
        }
      }
    }

    // 6. 碎片、飞行螺丝、粒子、飘字
    for (var shIdx = 0; shIdx < state.shards.length; shIdx++) {
      var sh = state.shards[shIdx];
      ctx.save();
      ctx.globalAlpha = Math.min(1, sh.life * 2);
      ctx.translate(sh.x, sh.y);
      ctx.rotate(sh.rot);
      ctx.fillStyle = sh.fill;
      ctx.fillRect(-sh.w * 0.5, -sh.h * 0.5, sh.w, sh.h);
      ctx.restore();
    }
    for (var spIdx = 0; spIdx < state.slidingPins.length; spIdx++) {
      var sp = state.slidingPins[spIdx];
      var ease = 1 - Math.pow(1 - Math.min(1, sp.t), 3);
      ctx.save();
      ctx.globalAlpha = Math.max(0, 1 - sp.t * 0.85);
      drawMortisePin(
        sp.x + Math.cos(sp.angle) * (ease * 22),
        sp.y + Math.sin(sp.angle) * (ease * 22),
        sp.radius,
        sp.color,
        sp.angle,
        false
      );
      ctx.restore();
    }
    for (var f = 0; f < state.flyingScrews.length; f++) {
      var fs = state.flyingScrews[f];
      ctx.save();
      ctx.translate(fs.x, fs.y);
      ctx.scale(fs.scale, fs.scale);
      drawMetallicScrew(0, 0, 13.5, fs.color, fs.spin, false);
      ctx.restore();
    }
    for (var ptIdx = 0; ptIdx < state.particles.length; ptIdx++) {
      var pt = state.particles[ptIdx];
      ctx.save();
      ctx.globalAlpha = Math.max(0, pt.life / pt.maxLife);
      ctx.beginPath();
      ctx.arc(pt.x, pt.y, pt.r, 0, Math.PI * 2);
      ctx.fillStyle = pt.color;
      ctx.fill();
      ctx.restore();
    }
    for (var ftIdx = 0; ftIdx < state.floatingTexts.length; ftIdx++) {
      var ft = state.floatingTexts[ftIdx];
      ctx.save();
      ctx.globalAlpha = Math.max(0, Math.min(1, (ft.life / ft.maxLife) * 1.4));
      ctx.font = 'bold ' + ft.size + 'px sans-serif';
      ctx.textAlign = 'center';
      ctx.lineWidth = 3;
      ctx.strokeStyle = 'rgba(15,8,4,0.88)';
      ctx.strokeText(ft.text, ft.x, ft.y);
      ctx.fillStyle = ft.color;
      ctx.fillText(ft.text, ft.x, ft.y);
      ctx.restore();
    }

    renderTutorialOverlay();
  }

  function findFirstPinnedScrew(predicate) {
    for (var i = physicsWorld.screws.length - 1; i >= 0; i--) {
      var s = physicsWorld.screws[i];
      if (s.state === 'pinned' && predicate(s)) return s;
    }
    return null;
  }

  function renderTutorialOverlay() {
    if (currentLevelNum > 3 || state.winTriggered || state.hammerMode || state.modal) return;
    var targetScrew = null;
    var blockedScrew = null;
    var mainText = '';
    var subText = '';
    var arrowTarget = null;
    var useSpotlight = false;
    var activeBox = state.boxQueue[state.activeBoxIdx];
    var wantCol = activeBox ? activeBox.color : -1;
    var removedCount = state.levelSpec.screws.length - physicsWorld.getRemainingScrewCount();

    if (currentLevelNum === 1) {
      blockedScrew = findFirstPinnedScrew(function (s) { return s.occluded; });
      targetScrew = findFirstPinnedScrew(function (s) { return !s.occluded && s.color === wantCol; }) ||
        findFirstPinnedScrew(function (s) { return !s.occluded; });
      if (state.activeBoxIdx === 0 && removedCount === 0) {
        useSpotlight = true;
        arrowTarget = getActiveBoxSlotPos(0);
        mainText = '👆 点一下这颗【红螺丝】，装进上方红盒子！';
        subText = '凑满 3 颗自动封箱 · 把所有木板拆光就过关';
      } else if (state.activeBoxIdx === 0) {
        arrowTarget = getActiveBoxSlotPos(Math.min(2, activeBox ? activeBox.assigned : 0));
        mainText = '👆 继续点剩下的【红螺丝】，拆掉顶层木板！';
        subText = '还差 ' + Math.max(1, 3 - (activeBox ? activeBox.assigned : 0)) + ' 颗红螺丝就能封箱';
      } else if (state.activeBoxIdx === 1) {
        arrowTarget = getActiveBoxSlotPos(Math.min(2, activeBox ? activeBox.assigned : 0));
        mainText = '🎉 顶板掉了！点 3 颗【蓝螺丝】装进蓝盒子！';
        subText = '上层板掉走后，原本压住的螺丝就会解锁';
      } else {
        arrowTarget = getActiveBoxSlotPos(Math.min(2, activeBox ? activeBox.assigned : 0));
        mainText = '✨ 最后一步：点 3 颗【绿螺丝】拆光全部木板！';
        subText = '凑满这盒即刻通关';
      }
    } else if (currentLevelNum === 2) {
      var topBar = physicsWorld.plateById[4];
      var screw6 = physicsWorld.screwById[6];
      if (topBar && topBar.state === 'pinned') {
        targetScrew = findFirstPinnedScrew(function (s) { return s.plateId === 4 && !s.occluded; });
        blockedScrew = screw6 && screw6.state === 'pinned' && screw6.occluded ? screw6 : null;
        mainText = '👆 点这颗【红螺丝】，看木板单钉下垂摆动！';
        subText = '木板只剩 1 颗钉时会自动摆开，露出下面螺丝';
      } else if (topBar && topBar.state === 'swinging' && !topBar.swingSettled) {
        mainText = '⏳ 观察单钉摆动！木板停稳后露出下方红螺丝';
        subText = '摆动过程中先别急着点被扫过的区域';
      } else if (screw6 && screw6.state === 'pinned' && !screw6.occluded) {
        targetScrew = screw6;
        arrowTarget = getActiveBoxSlotPos(Math.min(2, activeBox ? activeBox.assigned : 0));
        mainText = '🎉 木板摆开了！快点露出来的这颗【红螺丝】！';
        subText = '装满上方红盒子即可继续';
      } else {
        targetScrew = findFirstPinnedScrew(function (s) { return !s.occluded && s.color === wantCol; }) ||
          findFirstPinnedScrew(function (s) { return !s.occluded; });
        mainText = '✨ 跟着顶部目标盒颜色，把剩余木板拆光！';
        subText = '只剩 1 颗钉的板会自动让开位置';
      }
    } else if (currentLevelNum === 3) {
      var topTri = physicsWorld.plateById[4];
      if (topTri && topTri.state !== 'gone' && topTri.state !== 'falling') {
        targetScrew = findFirstPinnedScrew(function (s) { return s.plateId === 4 && !s.occluded; });
        arrowTarget = getBufferSlotPos(Math.min(countOccupiedBuffer(), state.bufferCapacity - 1));
        mainText = '👆 蓝螺丝被挡住了！先点【红螺丝】暂存到圆孔';
        subText = '不同色螺丝会先放进中间 5 个圆孔，塞满 5 颗会失败';
      } else {
        targetScrew = findFirstPinnedScrew(function (s) { return !s.occluded && s.color === wantCol; }) ||
          findFirstPinnedScrew(function (s) { return !s.occluded; });
        mainText = '✨ 蓝盒凑满 3 颗后，圆孔里的红螺丝会自动飞上去！';
        subText = '先点蓝螺丝给蓝盒子封箱';
      }
    }

    if (!mainText) return;
    var pulse = 0.5 + 0.5 * Math.sin(state.animTime * 6);

    if (useSpotlight && targetScrew) {
      ctx.save();
      ctx.fillStyle = 'rgba(8, 4, 2, 0.56)';
      ctx.beginPath();
      ctx.rect(0, 0, STAGE_W, STAGE_H);
      ctx.rect(ACTIVE_BOX_RECT.x - 4, ACTIVE_BOX_RECT.y - 4, ACTIVE_BOX_RECT.w + 8, ACTIVE_BOX_RECT.h + 8);
      ctx.moveTo(targetScrew.x + 28, targetScrew.y);
      ctx.arc(targetScrew.x, targetScrew.y, 28, 0, Math.PI * 2, true);
      ctx.fill('evenodd');
      ctx.restore();
    }

    if (blockedScrew) {
      ctx.save();
      ctx.setLineDash([4, 3]);
      ctx.beginPath();
      ctx.arc(blockedScrew.x, blockedScrew.y, 17 + pulse * 3, 0, Math.PI * 2);
      ctx.strokeStyle = 'rgba(248, 113, 113, 0.9)';
      ctx.lineWidth = 2;
      ctx.stroke();
      ctx.restore();
    }
    if (arrowTarget && targetScrew) {
      ctx.save();
      ctx.setLineDash([6, 4]);
      ctx.lineDashOffset = -(state.animTime * 28) % 20;
      ctx.beginPath();
      ctx.moveTo(targetScrew.x, targetScrew.y - 16);
      ctx.quadraticCurveTo(
        (targetScrew.x + arrowTarget.x) * 0.5 - 48,
        (targetScrew.y + arrowTarget.y) * 0.5,
        arrowTarget.x,
        arrowTarget.y + 18
      );
      ctx.strokeStyle = 'rgba(245, 232, 200, 0.85)';
      ctx.lineWidth = 2.2;
      ctx.stroke();
      ctx.restore();
    }
    if (targetScrew) {
      ctx.save();
      ctx.beginPath();
      ctx.arc(targetScrew.x, targetScrew.y, 17 + pulse * 4, 0, Math.PI * 2);
      ctx.strokeStyle = 'rgba(245, 232, 200, 0.90)';
      ctx.lineWidth = 2.2;
      ctx.stroke();
      ctx.setLineDash([4, 4]);
      ctx.beginPath();
      ctx.arc(targetScrew.x, targetScrew.y, 23 + pulse * 5, 0, Math.PI * 2);
      ctx.strokeStyle = 'rgba(245, 232, 200, 0.55)';
      ctx.lineWidth = 1.4;
      ctx.stroke();
      ctx.restore();
    }
  }

  function drawMortisePin(x, y, radius, colorIdx, slotAngle, isOccluded) {
    var col = Levels.SCREW_COLORS[colorIdx % Levels.SCREW_COLORS.length];
    ctx.save();
    ctx.translate(x, y);
    ctx.rotate(slotAngle);
    if (isOccluded) ctx.globalAlpha = 0.52;

    roundRectPath(ctx, -radius * 0.85, -radius * 0.62 + 2.2, radius * 2.15, radius * 1.24, 4);
    ctx.fillStyle = 'rgba(10, 5, 2, 0.42)';
    ctx.fill();

    var wGrad = ctx.createLinearGradient(0, -radius * 0.62, 0, radius * 0.62);
    wGrad.addColorStop(0, '#DFBE8C');
    wGrad.addColorStop(0.55, '#B78852');
    wGrad.addColorStop(1, '#7A512B');
    roundRectPath(ctx, -radius * 0.85, -radius * 0.62, radius * 2.15, radius * 1.24, 4);
    ctx.fillStyle = wGrad;
    ctx.fill();
    ctx.strokeStyle = '#5B3A1D';
    ctx.lineWidth = 1.2;
    ctx.stroke();

    roundRectPath(ctx, -radius * 0.58, -radius * 0.38, radius * 1.16, radius * 0.76, 3);
    ctx.fillStyle = col.hex;
    ctx.fill();
    ctx.strokeStyle = col.light;
    ctx.lineWidth = 1.1;
    ctx.stroke();

    ctx.beginPath();
    ctx.moveTo(radius * 0.78, -radius * 0.28);
    ctx.lineTo(radius * 1.05, 0);
    ctx.lineTo(radius * 0.78, radius * 0.28);
    ctx.strokeStyle = '#F7E7C6';
    ctx.lineWidth = 1.6;
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    ctx.stroke();

    if (isOccluded) {
      ctx.globalAlpha = 0.78;
      ctx.setLineDash([2.5, 2.5]);
      roundRectPath(ctx, -radius * 0.96, -radius * 0.74, radius * 2.36, radius * 1.48, 5);
      ctx.strokeStyle = 'rgba(255,255,255,0.58)';
      ctx.lineWidth = 1.1;
      ctx.stroke();
    }
    ctx.restore();
  }

  function drawSinglePlate(plate) {
    var mat = Levels.LAYER_MATERIALS[plate.layer % Levels.LAYER_MATERIALS.length];
    ctx.save();
    if (plate.state === 'falling' && typeof plate.fallAlpha === 'number') {
      ctx.globalAlpha = Math.max(0, plate.fallAlpha);
    }

    function traceWithHoles() {
      ctx.beginPath();
      plate.geom.traceContour(ctx);
      for (var i = 0; i < plate.holes.length; i++) {
        var h = plate.holes[i];
        ctx.moveTo(h.lx + 9.2, h.ly);
        ctx.arc(h.lx, h.ly, 9.2, 0, Math.PI * 2, true);
      }
    }

    ctx.save();
    ctx.translate(plate.x, plate.y + 4 + plate.layer * 1.5);
    ctx.rotate(plate.angle);
    traceWithHoles();
    ctx.fillStyle = 'rgba(8, 4, 2, 0.34)';
    ctx.fill('evenodd');
    ctx.restore();

    ctx.save();
    ctx.translate(plate.x, plate.y + 3);
    ctx.rotate(plate.angle);
    traceWithHoles();
    ctx.fillStyle = mat.edge;
    ctx.fill('evenodd');
    ctx.restore();

    ctx.translate(plate.x, plate.y);
    ctx.rotate(plate.angle);
    traceWithHoles();
    ctx.fillStyle = mat.fill;
    ctx.fill('evenodd');

    ctx.beginPath();
    plate.geom.traceContour(ctx);
    if (plate.hoverHighlight > 0) {
      ctx.strokeStyle = '#f87171';
      ctx.lineWidth = 3.2;
    } else {
      ctx.strokeStyle = state.hammerMode ? '#fde047' : mat.highlight;
      ctx.lineWidth = state.hammerMode ? 2.4 : 1.5;
    }
    ctx.stroke();
    for (var k = 0; k < plate.holes.length; k++) {
      var hole = plate.holes[k];
      if (currentLevelNum >= 2 && mat.kind === 'wood' && plate.layer >= 1 && plate.holes.length >= 2 && k === 0) {
        var gAng = Math.atan2(hole.ly - plate.holes[1].ly, hole.lx - plate.holes[1].lx);
        ctx.save();
        ctx.translate(hole.lx, hole.ly);
        ctx.rotate(gAng);
        roundRectPath(ctx, -10, -5.5, 28, 11, 4);
        ctx.fillStyle = 'rgba(28, 15, 7, 0.56)';
        ctx.fill();
        ctx.strokeStyle = 'rgba(232, 200, 150, 0.32)';
        ctx.lineWidth = 1;
        ctx.stroke();
        ctx.restore();
      }
    }
    ctx.restore();
  }

  function renderHudAndDock() {
    var w = layout.winW;
    var hy = layout.topHudY;

    // 顶栏导航条
    ctx.fillStyle = 'rgba(45, 28, 17, 0.94)';
    ctx.fillRect(0, hy, w, 38);

    drawButton('btn_levels', 10, hy + 5, 62, 28, 14, '#634024', '#462b17', 'rgba(246,198,126,0.4)', '☰ 选关', '#fde8c8', 11.5, function () {
      state.levelPage = Math.floor((currentLevelNum - 1) / 40);
      state.modal = 'levels';
    });

    ctx.fillStyle = '#ffe5b4';
    ctx.font = 'bold 14px sans-serif';
    ctx.textAlign = 'center';
    var bossMark = state.levelSpec && state.levelSpec.isSuperHard
      ? ' · 💀超难×2'
      : state.levelSpec && state.levelSpec.isHard
        ? ' · 🔥困难×1.5'
        : state.levelSpec && state.levelSpec.isRelief
          ? ' · ✨解压'
          : '';
    ctx.fillText('第 ' + currentLevelNum + ' 关' + bossMark, w * 0.5, hy + 24);

    drawButton('btn_sound', w - 74, hy + 5, 28, 28, 14, '#5d3b21', '#402715', 'rgba(246,198,126,0.35)', sound.isEnabled() ? '🔊' : '🔇', '#ffe8c4', 12, function () {
      sound.toggle();
    });
    drawButton('btn_restart', w - 38, hy + 5, 28, 28, 14, '#5d3b21', '#402715', 'rgba(246,198,126,0.35)', '↻', '#ffe8c4', 13, function () {
      startLevel(currentLevelNum);
      showToast('↻ 已重开第 ' + currentLevelNum + ' 关', 1.2);
    });

    // 局外养成资源与「🏯 古建工坊」入口条
    var my = layout.metaBarY;
    ctx.fillStyle = 'rgba(30, 18, 10, 0.96)';
    ctx.fillRect(0, my, w, 32);

    ctx.fillStyle = '#fde68a';
    ctx.font = 'bold 11px sans-serif';
    ctx.textAlign = 'left';
    ctx.fillText('🪵' + meta.wood + '   📜' + meta.blueprints + '   🪙' + meta.coins, 12, my + 20);

    var cyPct = Math.round((meta.pavilionStage / 6) * 100);
    var cyBtnW = 126;
    drawButton(
      'btn_courtyard',
      w - cyBtnW - 10,
      my + 4,
      cyBtnW,
      24,
      12,
      '#b45309',
      '#78350f',
      '#fbbf24',
      '🏯 古建工坊 ' + cyPct + '%',
      '#fef3c7',
      11,
      function () {
        state.selectedCyStage = Math.min(6, meta.pavilionStage + 1);
        state.modal = 'courtyard';
      }
    );
    if (canAffordNextStage()) {
      ctx.beginPath();
      ctx.arc(w - 12, my + 6, 4.5, 0, Math.PI * 2);
      ctx.fillStyle = '#ef4444';
      ctx.fill();
    }

    // 底部三大 IAA 救命道具栏
    var dy = layout.dockY;
    ctx.fillStyle = 'rgba(32, 19, 12, 0.97)';
    ctx.fillRect(0, dy - 4, w, layout.winH - dy + 4);

    var gap = 8;
    var padX = 10;
    var bw = (w - padX * 2 - gap * 2) / 3;
    var bh = 58;

    var expLabel = state.bufferCapacity >= 7 ? '➕ 已满7孔' : '➕ 扩孔(' + state.bufferCapacity + '/7)';
    var hamLabel = meta.freeHammerLeft > 0 ? '🔨 免广×' + meta.freeHammerLeft : '🔨 鲁班神锤';
    drawButton('prop_expand', padX, dy, bw, bh, 13, '#5b3920', '#3d2514', 'rgba(245,194,118,0.4)', expLabel, '#ffedd5', 12, function () {
      requestProp('expand');
    });
    drawButton('prop_hammer', padX + bw + gap, dy, bw, bh, 13, '#784517', '#4d2a0d', '#fbbf24', hamLabel, '#fef3c7', 12, function () {
      requestProp('hammer');
    });
    drawButton('prop_clear', padX + (bw + gap) * 2, dy, bw, bh, 13, '#5b3920', '#3d2514', 'rgba(245,194,118,0.4)', '🧹 清空暂存', '#ffedd5', 12, function () {
      requestProp('clear');
    });

    ctx.fillStyle = 'rgba(253, 230, 138, 0.56)';
    ctx.font = '9.5px sans-serif';
    ctx.textAlign = 'center';
    ctx.fillText('适龄 8+ · 《健康游戏忠告》抵制不良游戏 适度游戏益脑', w * 0.5, dy + 69);
  }

  function renderModals() {
    if (!state.modal) return;
    var w = layout.winW;
    var h = layout.winH;

    ctx.fillStyle = 'rgba(10, 6, 3, 0.8)';
    ctx.fillRect(0, 0, w, h);

    var cw = Math.min(344, w - 24);
    var cx = (w - cw) * 0.5;

    // 1. 卡位危机 / 硬失败弹窗（每关限 1 次广告复活 + 1 次赏银复活，无分享复活）
    if (state.modal === 'crisis') {
      var ch = 286;
      var cy = (h - ch) * 0.5;
      roundRectPath(ctx, cx, cy, cw, ch, 20);
      ctx.fillStyle = '#382213';
      ctx.fill();
      ctx.strokeStyle = state.hardFailed ? '#ef4444' : '#f59e0b';
      ctx.lineWidth = 2;
      ctx.stroke();

      var totalS = state.levelSpec.screws.length;
      var remS = physicsWorld.getRemainingScrewCount();
      var pct = Math.round(((totalS - remS) / Math.max(1, totalS)) * 100);
      var adLeft = Math.max(0, 1 - state.adRevivesUsed);
      var coinLeft = Math.max(0, 1 - state.coinRevivesUsed);
      var canRevive = adLeft > 0 || coinLeft > 0;

      ctx.fillStyle = '#fca5a5';
      ctx.font = 'bold 12px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText(canRevive ? '⚠️ 备用孔位已满 · 本关复活 广告' + adLeft + '/1 赏银' + coinLeft + '/1' : '💥 挑战失败 · 复活次数已耗尽', w * 0.5, cy + 28);

      ctx.fillStyle = '#fff3d6';
      ctx.font = 'bold 19px sans-serif';
      ctx.fillText('真实完成度 ' + pct + '%', w * 0.5, cy + 56);

      roundRectPath(ctx, cx + 20, cy + 70, cw - 40, 18, 9);
      ctx.fillStyle = '#180e08';
      ctx.fill();
      if (pct > 0) {
        roundRectPath(ctx, cx + 20, cy + 70, (cw - 40) * (pct / 100), 18, 9);
        ctx.fillStyle = '#22c55e';
        ctx.fill();
      }

      if (adLeft > 0) {
        drawButton('crisis_clear', cx + 18, cy + 106, cw - 36, 42, 12, '#22c55e', '#15803d', null, '🎬 看广告复活（清空暂存 · 限1次）', '#fff', 13, function () {
          requestProp('crisis_clear');
        });
      }
      if (coinLeft > 0) {
        var canPay = meta.coins >= 90;
        drawButton(
          'crisis_coin',
          cx + 18,
          cy + 158,
          cw - 36,
          42,
          12,
          canPay ? '#0284c7' : '#475569',
          canPay ? '#0369a1' : '#334155',
          null,
          canPay ? '🪙 90赏银复活（清空暂存 · 限1次）' : '🪙 需90赏银复活（当前' + meta.coins + '）',
          '#f0f9ff',
          12.5,
          function () {
            if (state.coinRevivesUsed >= 1) return;
            if (meta.coins < 90) {
              showToast('🪙 赏银不足 90！', 1.5);
              return;
            }
            meta.coins -= 90;
            state.coinRevivesUsed++;
            saveMeta();
            state.modal = null;
            sound.playPropGrant();
            executeClearBufferToTray();
          }
        );
      }
      drawButton('crisis_retry', cx + 40, cy + (canRevive ? 222 : 148), cw - 80, 40, 10, '#78350f', '#451a03', '#fbbf24', canRevive ? '↻ 放弃复活并重开' : '↻ 重新挑战本关', '#fde68a', 13, function () {
        startLevel(currentLevelNum);
      });
      return;
    }

    // 2. 通关胜利结算弹窗（含古建知识卡与防刷限制）
    if (state.modal === 'win') {
      var wh = 368;
      var wy = (h - wh) * 0.5;
      roundRectPath(ctx, cx, wy, cw, wh, 20);
      ctx.fillStyle = '#3a2314';
      ctx.fill();
      ctx.strokeStyle = '#fbbf24';
      ctx.lineWidth = 2;
      ctx.stroke();

      var loot = state.lastWinLoot;
      var mul = loot.doubled ? 2 : 1;

      ctx.fillStyle = '#fbbf24';
      ctx.font = 'bold 22px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText(loot.stars === 3 ? '★★★' : '★★☆', w * 0.5, wy + 30);

      ctx.fillStyle = '#fff3d6';
      ctx.font = 'bold 17.5px sans-serif';
      ctx.fillText('🏆 第 ' + currentLevelNum + ' 关通过！', w * 0.5, wy + 56);

      ctx.fillStyle = 'rgba(255,237,213,0.8)';
      ctx.font = '11.5px sans-serif';
      ctx.fillText('用时 ' + loot.elapsed + ' 秒 · 总分 ' + meta.totalScore, w * 0.5, wy + 76);

      roundRectPath(ctx, cx + 16, wy + 86, cw - 32, 46, 11);
      ctx.fillStyle = 'rgba(18,10,5,0.6)';
      ctx.fill();
      ctx.fillStyle = '#fef08a';
      ctx.font = 'bold 12px sans-serif';
      ctx.fillText(
        loot.isFirstClear
          ? '首通掉落: 🪵+' + loot.wood * mul + '   📜+' + loot.bp * mul + '   🪙+' + loot.coins * mul
          : '练习模式: 🪵+' + loot.wood + '（已通关卡无重复赏银）',
        w * 0.5,
        wy + 113
      );

      var kCard = state.levelSpec.knowledgeCard;
      if (kCard) {
        roundRectPath(ctx, cx + 16, wy + 140, cw - 32, 62, 10);
        ctx.fillStyle = 'rgba(26, 15, 9, 0.72)';
        ctx.fill();
        ctx.strokeStyle = 'rgba(251, 191, 36, 0.32)';
        ctx.lineWidth = 1;
        ctx.stroke();
        ctx.fillStyle = '#fde68a';
        ctx.font = 'bold 11.5px sans-serif';
        ctx.textAlign = 'left';
        ctx.fillText('🏯 古建卡 · ' + kCard.title + '（' + kCard.era + '）', cx + 24, wy + 160);
        ctx.fillStyle = 'rgba(255, 237, 213, 0.86)';
        ctx.font = '10.5px sans-serif';
        ctx.fillText(kCard.summary.slice(0, 26), cx + 24, wy + 178);
        if (kCard.summary.length > 26) {
          ctx.fillText(kCard.summary.slice(26, 52), cx + 24, wy + 193);
        }
        ctx.textAlign = 'center';
      }

      if (loot.isFirstClear && !loot.doubled) {
        drawButton('win_double', cx + 18, wy + 212, cw - 36, 38, 12, '#22c55e', '#15803d', null, '🎬 看视频双倍领取楠木与图纸 ×2', '#fff', 12.5, function () {
          requestProp('double_loot');
        });
      }
      drawButton(
        'win_next',
        cx + 18,
        wy + 258,
        cw - 36,
        42,
        12,
        '#fbbf24',
        '#d97706',
        null,
        currentLevelNum < Levels.TOTAL_LEVELS ? '下一关（第 ' + (currentLevelNum + 1) + ' 关）▶' : '回顾第 1 关 ▶',
        '#271303',
        14,
        function () {
          startLevel(currentLevelNum < Levels.TOTAL_LEVELS ? currentLevelNum + 1 : 1);
        }
      );
      drawButton('win_cy', cx + 18, wy + 308, cw - 36, 36, 10, '#57361d', '#3b2312', '#fbbf24', '🏯 前往鲁班古建工坊修缮', '#fde68a', 12, function () {
        state.selectedCyStage = Math.min(6, meta.pavilionStage + 1);
        state.modal = 'courtyard';
      });
      return;
    }

    // 3. 「🏯 鲁班古建营造司」6 阶全景修缮弹窗
    if (state.modal === 'courtyard') {
      var cyH = 446;
      var cyY = (h - cyH) * 0.5;
      roundRectPath(ctx, cx, cyY, cw, cyH, 20);
      ctx.fillStyle = '#362012';
      ctx.fill();
      ctx.strokeStyle = '#fbbf24';
      ctx.lineWidth = 2;
      ctx.stroke();

      ctx.fillStyle = '#ffe8bd';
      ctx.font = 'bold 15.5px sans-serif';
      ctx.textAlign = 'left';
      ctx.fillText('🏯 鲁班古建营造司 (' + Math.round((meta.pavilionStage / 6) * 100) + '%)', cx + 14, cyY + 27);

      drawButton('cy_close', cx + cw - 38, cyY + 10, 26, 26, 13, '#24140b', '#180d07', 'rgba(255,224,178,0.3)', '✕', '#fde8c8', 12, function () {
        state.modal = null;
      });

      drawPavilionScene(ctx, cx + 12, cyY + 42, cw - 24, 172, meta.pavilionStage, state.animTime, state.selectedCyStage);

      // 6 阶切换丸
      var tabW = (cw - 24 - 5 * 4) / 6;
      for (var s = 0; s < 6; s++) {
        var stCfg = COURTYARD_STAGES[s];
        var tx = cx + 12 + s * (tabW + 4);
        var ty = cyY + 222;
        var built = meta.pavilionStage >= stCfg.stage;
        var sel = state.selectedCyStage === stCfg.stage;
        (function (stNum) {
          drawButton(
            'cy_tab_' + stNum,
            tx,
            ty,
            tabW,
            30,
            7,
            built ? '#059669' : '#26160c',
            built ? '#065f46' : '#180d07',
            sel ? '#fde047' : 'rgba(246,198,126,0.28)',
            (built ? '✓' : stNum + '.') + stCfg.shortName.slice(0, 2),
            '#fff7ed',
            10,
            function () {
              state.selectedCyStage = stNum;
            }
          );
        })(stCfg.stage);
      }

      var selCfg = COURTYARD_STAGES[state.selectedCyStage - 1] || COURTYARD_STAGES[0];
      roundRectPath(ctx, cx + 12, cyY + 260, cw - 24, 68, 10);
      ctx.fillStyle = 'rgba(18, 10, 5, 0.65)';
      ctx.fill();

      ctx.fillStyle = '#fff3d6';
      ctx.font = 'bold 13.5px sans-serif';
      ctx.textAlign = 'left';
      ctx.fillText(selCfg.name, cx + 22, cyY + 282);

      ctx.fillStyle = '#fef08a';
      ctx.font = 'bold 11px sans-serif';
      ctx.textAlign = 'right';
      ctx.fillText('需: 🪵' + selCfg.woodCost + ' 📜' + selCfg.bpCost, cx + cw - 22, cyY + 282);

      ctx.fillStyle = '#6ee7b7';
      ctx.textAlign = 'left';
      ctx.fillText(selCfg.buffText, cx + 22, cyY + 302);
      ctx.fillStyle = 'rgba(253,230,195,0.75)';
      ctx.font = '10.5px sans-serif';
      ctx.fillText('库存: 🪵' + meta.wood + ' · 📜' + meta.blueprints + ' · 🪙' + meta.coins, cx + 22, cyY + 320);

      var isNextToBuild = selCfg.stage === meta.pavilionStage + 1;
      var canBuild = isNextToBuild && meta.wood >= selCfg.woodCost && meta.blueprints >= selCfg.bpCost;
      var upText = meta.pavilionStage >= selCfg.stage
        ? '✓ 本阶建筑已点亮落成'
        : isNextToBuild
          ? canBuild
            ? '🔨 立即消耗建材点亮本阶！'
            : '⏳ 建材筹集中（拆钉/过关掉落）'
          : '🔒 请先修缮第 ' + (meta.pavilionStage + 1) + ' 阶';

      drawButton(
        'cy_upgrade',
        cx + 12,
        cyY + 338,
        cw - 24,
        42,
        12,
        canBuild ? '#fbbf24' : '#574333',
        canBuild ? '#d97706' : '#3d2e22',
        null,
        upText,
        canBuild ? '#271303' : '#d6d3d1',
        13,
        function () {
          if (isNextToBuild) upgradeCourtyardStage();
        }
      );

      drawButton('cy_pack', cx + 12, cyY + 388, cw - 24, 34, 9, '#0369a1', '#075985', 'rgba(125,211,252,0.4)', '🪙 花费 80 赏银兑建材包 (+16🪵 +1📜)', '#e0f2fe', 11.5, function () {
        if (meta.coins < 80) {
          showToast('🪙 赏银不足 80，通关即可获取赏银！', 1.5);
          return;
        }
        meta.coins -= 80;
        meta.wood += 16;
        meta.blueprints += 1;
        saveMeta();
        sound.playPropGrant();
        showToast('📦 已兑建材包：+16🪵 +1📜！', 1.6);
      });
      return;
    }

    // 4. 520 关分页选关弹窗（严格按通关解锁，绝不跳关）
    if (state.modal === 'levels') {
      var lh = 446;
      var ly = (h - lh) * 0.5;
      roundRectPath(ctx, cx, ly, cw, lh, 20);
      ctx.fillStyle = '#362012';
      ctx.fill();
      ctx.strokeStyle = '#fbbf24';
      ctx.lineWidth = 2;
      ctx.stroke();

      var perPage = 40;
      var totalPages = Math.max(1, Math.ceil(Levels.TOTAL_LEVELS / perPage));
      state.levelPage = Physics.clamp(state.levelPage, 0, totalPages - 1);
      var startLv = state.levelPage * perPage + 1;
      var endLv = Math.min(Levels.TOTAL_LEVELS, startLv + perPage - 1);

      ctx.fillStyle = '#ffe8bd';
      ctx.font = 'bold 14.5px sans-serif';
      ctx.textAlign = 'left';
      ctx.fillText('榫卯图谱 · 已解锁 ' + unlockedLevel + '/' + Levels.TOTAL_LEVELS, cx + 14, ly + 28);

      drawButton('lv_close', cx + cw - 38, ly + 10, 26, 26, 13, '#24140b', '#180d07', 'rgba(255,224,178,0.3)', '✕', '#fde8c8', 12, function () {
        state.modal = null;
      });

      drawButton('lv_prev', cx + 14, ly + 42, 72, 26, 8, '#462b17', '#2c1b0e', 'rgba(251,191,36,0.4)', '◀ 上一页', '#fde68a', 11, function () {
        if (state.levelPage > 0) state.levelPage--;
      });
      ctx.fillStyle = '#fde68a';
      ctx.font = 'bold 12px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('第 ' + startLv + ' - ' + endLv + ' 关', cx + cw * 0.5, ly + 59);
      drawButton('lv_next', cx + cw - 86, ly + 42, 72, 26, 8, '#462b17', '#2c1b0e', 'rgba(251,191,36,0.4)', '下一页 ▶', '#fde68a', 11, function () {
        if (state.levelPage < totalPages - 1) state.levelPage++;
      });

      var cols = 5;
      var cellGap = 5;
      var cellW = (cw - 24 - cellGap * (cols - 1)) / cols;
      var cellH = 38;
      for (var lv = startLv; lv <= endLv; lv++) {
        var idx = lv - startLv;
        var r = Math.floor(idx / cols);
        var c = idx % cols;
        var gx = cx + 12 + c * (cellW + cellGap);
        var gy = ly + 78 + r * (cellH + cellGap);
        var isCur = lv === currentLevelNum;
        var isClr = Boolean(clearedMap[lv]);
        var isUnl = lv <= unlockedLevel;
        var lMeta = Levels.getLevelMeta(lv);
        var tierTag = lMeta.tier === 'super_hard' ? '💀' : lMeta.tier === 'hard' ? '🔥' : '';
        var cellLabel = isUnl ? (String(lv) + (isClr ? '★' : tierTag)) : (String(lv) + '🔒');
        (function (targetLv, unlocked) {
          drawButton(
            'lv_' + targetLv,
            gx,
            gy,
            cellW,
            cellH,
            7,
            isCur ? '#d97706' : isClr ? '#059669' : isUnl ? '#24140b' : '#160d07',
            isCur ? '#92400e' : isClr ? '#065f46' : isUnl ? '#180d07' : '#0f0804',
            isCur ? '#fde047' : lMeta.tier === 'super_hard' ? '#ef4444' : lMeta.tier === 'hard' ? '#f97316' : 'rgba(246,198,126,0.28)',
            cellLabel,
            isUnl ? '#fff7ed' : '#78716c',
            11,
            function () {
              if (!unlocked) {
                showToast('🔒 请先通关第 ' + unlockedLevel + ' 关解锁！', 1.6);
                return;
              }
              startLevel(targetLv);
            }
          );
        })(lv, isUnl);
      }
      return;
    }

    // 5. 模拟激励视频兜底播放器（当未配置真实流量主 adUnitId 时自动启用）
    if (state.modal === 'sim_ad' && state.adSession) {
      var ad = state.adSession;
      var remSec = Math.max(0, Math.ceil(ad.duration - ad.elapsed));
      var adH = 260;
      var adY = (h - adH) * 0.5;

      roundRectPath(ctx, cx, adY, cw, adH, 20);
      ctx.fillStyle = '#1e1b4b';
      ctx.fill();
      ctx.strokeStyle = '#a78bfa';
      ctx.lineWidth = 2;
      ctx.stroke();

      ctx.fillStyle = '#fde68a';
      ctx.font = 'bold 12px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('🎬 模拟激励视频 · ' + remSec + 's 后自动发奖', w * 0.5, adY + 30);

      ctx.fillStyle = '#fef08a';
      ctx.font = 'bold 19px sans-serif';
      ctx.fillText(ad.title, w * 0.5, adY + 76);

      ctx.fillStyle = '#e0e7ff';
      ctx.font = '12.5px sans-serif';
      ctx.fillText(ad.slogan, w * 0.5, adY + 106);

      var prog = Math.min(1, ad.elapsed / ad.duration);
      roundRectPath(ctx, cx + 22, adY + 132, cw - 44, 10, 5);
      ctx.fillStyle = 'rgba(0,0,0,0.45)';
      ctx.fill();
      roundRectPath(ctx, cx + 22, adY + 132, (cw - 44) * prog, 10, 5);
      ctx.fillStyle = '#34d399';
      ctx.fill();

      drawButton('ad_skip', cx + 22, adY + 162, cw - 44, 40, 12, '#f59e0b', '#d97706', null, '⏩ 跳过演示并立即领取奖励', '#1f1206', 13, function () {
        var pt = ad.propType;
        state.adSession = null;
        grantPropReward(pt);
      });
      drawButton('ad_cancel', cx + 40, adY + 212, cw - 80, 32, 8, 'rgba(0,0,0,0)', 'rgba(0,0,0,0)', null, '✕ 放弃本次道具', 'rgba(255,255,255,0.6)', 11.5, function () {
        var prev = ad.prevModal;
        state.adSession = null;
        state.modal = prev === 'crisis' || prev === 'win' ? prev : null;
      });
    }
  }

  function renderToastOverlay() {
    if (state.toastTimer <= 0 || !state.toastMsg) return;
    ctx.save();
    var tw = Math.min(layout.winW - 28, Math.max(180, state.toastMsg.length * 13 + 28));
    var tx = (layout.winW - tw) * 0.5;
    var ty = layout.stageTop + 116;
    roundRectPath(ctx, tx, ty, tw, 32, 16);
    ctx.fillStyle = 'rgba(20, 13, 9, 0.94)';
    ctx.fill();
    ctx.strokeStyle = 'rgba(251, 191, 36, 0.6)';
    ctx.lineWidth = 1.2;
    ctx.stroke();
    ctx.fillStyle = '#fef3c7';
    ctx.font = 'bold 12px sans-serif';
    ctx.textAlign = 'center';
    ctx.fillText(state.toastMsg, layout.winW * 0.5, ty + 20.5);
    ctx.restore();
  }

  // ==========================================================================
  // 帧更新与主循环
  // ==========================================================================
  function update(dt) {
    state.animTime += dt;
    if (state.toastTimer > 0) state.toastTimer = Math.max(0, state.toastTimer - dt);

    if (state.modal === 'sim_ad' && state.adSession) {
      state.adSession.elapsed += dt;
      if (state.adSession.elapsed >= state.adSession.duration) {
        var pt = state.adSession.propType;
        state.adSession = null;
        grantPropReward(pt);
      }
      return;
    }

    physicsWorld.step(dt);

    for (var hp = 0; hp < physicsWorld.plates.length; hp++) {
      if (physicsWorld.plates[hp].hoverHighlight > 0) {
        physicsWorld.plates[hp].hoverHighlight = Math.max(0, physicsWorld.plates[hp].hoverHighlight - dt);
      }
    }

    if (state.comboTimer > 0) state.comboTimer = Math.max(0, state.comboTimer - dt);
    if (state.shakeTime > 0) state.shakeTime = Math.max(0, state.shakeTime - dt);

    var activeBox = state.boxQueue[state.activeBoxIdx];
    if (activeBox && activeBox.slideOffset > 0) {
      activeBox.slideOffset = Math.max(0, activeBox.slideOffset - dt * 680);
    }

    for (var spUp = state.slidingPins.length - 1; spUp >= 0; spUp--) {
      var spItem = state.slidingPins[spUp];
      spItem.t += dt / spItem.duration;
      if (spItem.t >= 1) state.slidingPins.splice(spUp, 1);
    }

    for (var i = state.flyingScrews.length - 1; i >= 0; i--) {
      var fs = state.flyingScrews[i];
      fs.t += dt / fs.duration;
      fs.spin -= dt * 18;
      if (fs.t >= 1) {
        state.flyingScrews.splice(i, 1);
        if (fs.onArrive) fs.onArrive();
      } else {
        var u = 1 - fs.t;
        fs.x = u * u * fs.x0 + 2 * u * fs.t * fs.cx + fs.t * fs.t * fs.x1;
        fs.y = u * u * fs.y0 + 2 * u * fs.t * fs.cy + fs.t * fs.t * fs.y1;
        fs.scale = 1 + Math.sin(fs.t * Math.PI) * 0.26;
      }
    }

    for (var p = state.particles.length - 1; p >= 0; p--) {
      var ptItem = state.particles[p];
      ptItem.vy += 260 * dt;
      ptItem.x += ptItem.vx * dt;
      ptItem.y += ptItem.vy * dt;
      ptItem.life -= dt;
      if (ptItem.life <= 0) state.particles.splice(p, 1);
    }

    for (var s = state.shards.length - 1; s >= 0; s--) {
      var sh = state.shards[s];
      sh.vy += 620 * dt;
      sh.x += sh.vx * dt;
      sh.y += sh.vy * dt;
      sh.rot += sh.omega * dt;
      sh.life -= dt;
      if (sh.life <= 0) state.shards.splice(s, 1);
    }

    for (var t = state.floatingTexts.length - 1; t >= 0; t--) {
      var ft = state.floatingTexts[t];
      ft.y -= 28 * dt;
      ft.life -= dt;
      if (ft.life <= 0) state.floatingTexts.splice(t, 1);
    }
  }

  function render() {
    uiHitBoxes.length = 0;
    ctx.setTransform(layout.dpr, 0, 0, layout.dpr, 0, 0);

    var bg = ctx.createLinearGradient(0, 0, 0, layout.winH);
    bg.addColorStop(0, '#3c2618');
    bg.addColorStop(0.45, '#2b1b11');
    bg.addColorStop(1, '#1d110a');
    ctx.fillStyle = bg;
    ctx.fillRect(0, 0, layout.winW, layout.winH);

    var skX = 0;
    var skY = 0;
    if (state.shakeTime > 0) {
      var amp = state.shakeMag * (state.shakeTime / 0.25);
      skX = (Math.random() - 0.5) * 2 * amp;
      skY = (Math.random() - 0.5) * 2 * amp;
    }

    ctx.save();
    ctx.translate(layout.stageOffsetX + skX, layout.stageOffsetY + skY);
    ctx.scale(layout.stageScale, layout.stageScale);
    renderStageContent();
    ctx.restore();

    renderHudAndDock();
    renderModals();
    renderToastOverlay();
    ComplianceGate.drawOverlay(ctx, layout.winW, layout.winH, {
      x: 8,
      y: Math.max(4, layout.safeTop - 22)
    });
  }

  applyViewport(Adapter.getViewportInfo());
  Adapter.onResize(applyViewport);
  Adapter.onTouchStart(handleScreenTouch);

  startLevel(currentLevelNum);

  var lastTime = Adapter.nowMs();
  function frame(now) {
    var ts = typeof now === 'number' ? now : Adapter.nowMs();
    var dt = Math.min(0.05, Math.max(0.001, (ts - lastTime) / 1000));
    lastTime = ts;
    update(dt);
    render();
    Adapter.requestFrame(frame);
  }
  Adapter.requestFrame(frame);
}

module.exports = {
  bootMiniGame: bootMiniGame
};
