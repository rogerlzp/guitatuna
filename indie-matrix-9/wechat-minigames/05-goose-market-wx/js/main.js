/**
 * 05 翻翻小卖部 · 童年杂货铺 — 微信/抖音小游戏全屏纯 Canvas 主引擎
 * 升级特性：
 * - 确定性种子关卡 + 多因子难度曲线 + 严格 3 倍数校验
 * - 限时倒计时 + 三星评价 + 暂存区硬限 3 格 + 限次颠筐与限次道具
 * - 街坊顾客订单与故事驱动经营 + 6大店铺设施 + 15级营业通行证
 */
'use strict';

var Adapter = require('./wx-adapter');
var ComplianceGate = require('./cn-compliance-gate');
var Core = require('./engine-core');
var Items = require('./items');
var roundRect = Adapter.drawRoundRect;

var env = Adapter.initScreenCanvas();
var canvas = env.canvas;
var ctx = env.ctx;
var sys = env.sys;

var SAVE_KEY = 'im9_05_wx_save_v3';

function loadSave() {
  var def = {
    level: 1,
    levelStars: {},
    themeId: 'school_shop',
    provinceId: 'gd',
    provContrib: {},
    coins: 60,
    vouchers: 0,
    totalTriplets: 0,
    totalClears: 0,
    facilities: {
      candy_counter: 0,
      rocking_car: 0,
      popsicle_freezer: 0,
      arcade_cabinet: 0,
      neon_goose_sign: 0,
      video_parlor: 0
    },
    offlineBank: 0,
    lastTickTs: Date.now(),
    passGold: false,
    passFreeClaimed: {},
    passGoldClaimed: {},
    completedOrders: [],
    orderProgress: {},
    trackedOrderId: '',
    cloudScores: {}
  };
  var saved = Adapter.getStorage(SAVE_KEY, null);
  if (saved && typeof saved === 'object') {
    var merged = Object.assign({}, def, saved);
    merged.facilities = Object.assign({}, def.facilities, saved.facilities || {});
    merged.levelStars = saved.levelStars || {};
    merged.provContrib = saved.provContrib || {};
    merged.passFreeClaimed = saved.passFreeClaimed || {};
    merged.passGoldClaimed = saved.passGoldClaimed || {};
    merged.completedOrders = Array.isArray(saved.completedOrders) ? saved.completedOrders : [];
    merged.orderProgress = saved.orderProgress || {};
    merged.cloudScores = saved.cloudScores || {};
    return merged;
  }
  return def;
}

var save = loadSave();

function persistSave() {
  save.lastTickTs = Date.now();
  Adapter.setStorage(SAVE_KEY, save);
}

var state = {
  scene: 'home', // 'home' | 'game' | 'shop'
  modal: null,   // null | 'province' | 'revive' | 'win' | 'simAd'
  shopTab: 'facilities', // 'facilities' | 'orders' | 'pass'
  shopScrollY: 0,
  cloudOnline: false,

  // 局内核心物理与挑战状态
  playing: false,
  activeLv: 1,
  levelSeed: 'LV1',
  seedVariant: 0,
  timeLimit: 65,
  timeLeft: 65,
  revivesUsed: 0,
  reviveReason: 'full', // 'full' | 'timeout'
  freeShakesLeft: 3,
  maxFreeShakes: 3,
  shakeSeq: 0,
  boosterUses: { moveOut: 1, autoMatch: 1, superToss: 2, revive: 1 },

  pileItems: [],
  flyingItems: [],
  slotItems: [],
  slotExplosions: [],
  stagedItems: [],
  particles: [],
  floatTexts: [],
  fingerTrail: [],
  confetti: [],

  combo: 0,
  lastMatchAt: 0,
  shakeCd: 0,
  shareAssistUsedThisLv: false,
  basketOffX: 0,
  basketOffY: 0,
  basketVx: 0,
  basketVy: 0,
  honkAnim: 0,

  runTriplets: 0,
  runCoins: 0,
  runOrdersDone: 0,
  winStars: 3,
  winBeforeRank: 1,
  winRivalName: '',

  simAdTitle: '',
  simAdStartMs: 0,
  simAdCallback: null,

  toastMsg: '',
  toastUntil: 0,

  basketCx: sys.width / 2,
  basketCy: sys.height * 0.45,
  basketR: Math.min(sys.width * 0.42, sys.height * 0.23),
  slotBarY: sys.height - sys.safeBottom - 122,
  slotBarH: 52,
  trayDipY: 0,
  trayDipVy: 0,
  longPressLabel: null,
  stagingY: sys.height - sys.safeBottom - 168,
  orderBarY: Math.max(sys.capsuleBottom + 38, 100)
};

(function calcInitialOfflineCoins() {
  var now = Date.now();
  var dtSec = Math.max(0, Math.min(28800, (now - (save.lastTickTs || now)) / 1000));
  var rate = getPassiveRatePerMin();
  if (rate > 0 && dtSec > 3) {
    save.offlineBank = Math.min(9999, (save.offlineBank || 0) + (rate / 60) * dtSec);
    persistSave();
  }
})();

var uiButtons = [];
function regBtn(id, x, y, w, h, fn) {
  uiButtons.push({ id: id, x: x, y: y, w: w, h: h, fn: fn });
}

function showToast(msg, ms) {
  state.toastMsg = msg;
  state.toastUntil = Date.now() + (ms || 1800);
}

function formatSec(sec) {
  var s = Math.max(0, Math.ceil(sec));
  var m = String(Math.floor(s / 60));
  var r = String(s % 60);
  if (m.length < 2) m = '0' + m;
  if (r.length < 2) r = '0' + r;
  return m + ':' + r;
}

// ==================== 小卖部特权、街坊订单与省份战力工具 ====================
function getFacLv(id) {
  return parseInt(save.facilities[id], 10) || 0;
}

function getFacCost(fac) {
  var lv = getFacLv(fac.id);
  if (lv >= fac.maxLv) return Infinity;
  return Math.round(fac.baseCost * Math.pow(fac.costScale, lv));
}

function getPassiveRatePerMin() {
  var sum = 0;
  for (var i = 0; i < Items.SHOP_FACILITIES.length; i++) {
    var f = Items.SHOP_FACILITIES[i];
    var lv = Math.min(f.maxLv, getFacLv(f.id));
    sum += f.incomePerMin[lv] || 0;
  }
  return sum;
}

function getShakeMaxCd() {
  return Math.max(1.4, 3.2 - getFacLv('rocking_car') * 0.35);
}

function getMaxFreeShakes() {
  return Core.DEFAULT_FREE_SHAKES + (getFacLv('rocking_car') >= 4 ? 1 : 0);
}

function getFreezerTimeBonusSec() {
  return getFacLv('popsicle_freezer') * 3;
}

function getComboWindowMs() {
  return 3400 + getFacLv('arcade_cabinet') * 650;
}

function getPassCurrentLv() {
  var lv = 0;
  for (var i = 0; i < Items.SEASON_PASS_TIERS.length; i++) {
    if (save.totalTriplets >= Items.SEASON_PASS_TIERS[i].need) {
      lv = Items.SEASON_PASS_TIERS[i].lv;
    }
  }
  return lv;
}

function getActiveTrackedOrder() {
  var active = Core.getActiveOrders(save.completedOrders);
  if (save.trackedOrderId) {
    for (var i = 0; i < active.length; i++) {
      if (active[i].id === save.trackedOrderId) return active[i];
    }
  }
  var picked = Core.pickPrimaryOrder(save.completedOrders, save.themeId);
  save.trackedOrderId = picked.id;
  persistSave();
  return picked;
}

function getOrderProg(orderId, itemId) {
  var map = save.orderProgress[orderId];
  return map ? (parseInt(map[itemId], 10) || 0) : 0;
}

function advanceOrdersOnMatch(itemId) {
  var active = Core.getActiveOrders(save.completedOrders);
  var changed = false;
  for (var i = 0; i < active.length; i++) {
    var ord = active[i];
    var prog = save.orderProgress[ord.id] || {};
    var matchedReq = false;
    var allDone = true;
    for (var r = 0; r < ord.requests.length; r++) {
      var rq = ord.requests[r];
      var cur = parseInt(prog[rq.itemId], 10) || 0;
      if (rq.itemId === itemId && cur < rq.triplets) {
        cur += 1;
        prog[rq.itemId] = cur;
        matchedReq = true;
        changed = true;
      }
      if (cur < rq.triplets) allDone = false;
    }
    if (matchedReq) {
      save.orderProgress[ord.id] = prog;
      if (allDone) {
        if (save.completedOrders.indexOf(ord.id) === -1) {
          save.completedOrders.push(ord.id);
        } else {
          save.orderProgress[ord.id] = {};
        }
        state.runOrdersDone += 1;
        var rewardC = Math.round(ord.rewardCoins * (1 + getFacLv('video_parlor') * 0.15));
        save.coins += rewardC;
        state.runCoins += rewardC;
        if (ord.rewardVouchers > 0) save.vouchers += ord.rewardVouchers;
        Adapter.AudioFX.coin();
        showToast(ord.avatar + ' 完成【' + ord.customerName + '】订单 +' + rewardC + '🪙！', 2400);
        if (save.trackedOrderId === ord.id) save.trackedOrderId = '';
      }
    }
  }
  if (changed) persistSave();
}

function getProvinceObj(id) {
  for (var i = 0; i < Items.PROVINCES_DB.length; i++) {
    if (Items.PROVINCES_DB[i].id === id) return Items.PROVINCES_DB[i];
  }
  return Items.PROVINCES_DB[0];
}

function getThemeObj(id) {
  for (var i = 0; i < Items.THEMES_DB.length; i++) {
    if (Items.THEMES_DB[i].id === id) return Items.THEMES_DB[i];
  }
  return Items.THEMES_DB[0];
}

function computeRankings() {
  var list = [];
  for (var i = 0; i < Items.PROVINCES_DB.length; i++) {
    var p = Items.PROVINCES_DB[i];
    var cVal = save.cloudScores[p.cloudName];
    var localAdd = save.provContrib[p.id] || 0;
    var score = typeof cVal === 'number' && cVal >= 1000 ? cVal : (p.base + localAdd);
    list.push({
      id: p.id,
      name: p.name,
      cloudName: p.cloudName,
      score: score,
      isMine: p.id === save.provinceId
    });
  }
  list.sort(function (a, b) {
    if (b.score !== a.score) return b.score - a.score;
    return a.isMine ? -1 : 1;
  });
  for (var r = 0; r < list.length; r++) list[r].rank = r + 1;
  return list;
}

function syncCloudRankings() {
  Adapter.requestCloudLeaderboard(function (entries) {
    if (Array.isArray(entries) && entries.length > 0) {
      state.cloudOnline = true;
      for (var i = 0; i < entries.length; i++) {
        var en = entries[i];
        if (en && en.entry_key) save.cloudScores[en.entry_key] = Number(en.score) || 0;
      }
      persistSave();
    }
  });
}

Adapter.initPassiveShareMenu(function () {
  var ranks = computeRankings();
  var mine = ranks[0];
  for (var i = 0; i < ranks.length; i++) {
    if (ranks[i].isMine) { mine = ranks[i]; break; }
  }
  return { provinceName: mine.name, rank: mine.rank, score: mine.score };
});

syncCloudRankings();

// ==================== 确定性种子关卡生成 + 严格 3 倍数校验 ====================
function recomputeLayoutGeometry() {
  var hudBottom = Math.max(sys.capsuleBottom + 36, 98);
  state.orderBarY = hudBottom + 4;
  var topReserved = state.orderBarY + 40;
  var bottomReserved = sys.safeBottom + 186;
  var availH = Math.max(200, sys.height - topReserved - bottomReserved);

  state.basketCx = sys.width / 2;
  state.basketCy = topReserved + availH * 0.5;
  state.basketR = Math.max(102, Math.min(sys.width * 0.43, availH * 0.45));
  state.stagingY = sys.height - sys.safeBottom - 166;
  state.slotBarY = sys.height - sys.safeBottom - 122;
}

function assertMultiplesStrict() {
  var all = [];
  var i;
  for (i = 0; i < state.pileItems.length; i++) all.push(state.pileItems[i].id);
  for (i = 0; i < state.flyingItems.length; i++) all.push(state.flyingItems[i].id);
  for (i = 0; i < state.slotItems.length; i++) all.push(state.slotItems[i].id);
  for (i = 0; i < state.stagedItems.length; i++) all.push(state.stagedItems[i].id);
  return Core.assertMultiplesOfThreeStrict(all);
}

function startLevel(lv, incrementVariant) {
  recomputeLayoutGeometry();
  if (incrementVariant) state.seedVariant = (state.seedVariant + 1) % 1000;

  state.scene = 'game';
  state.modal = null;
  state.playing = true;
  state.activeLv = lv || save.level;
  state.flyingItems = [];
  state.slotItems = [];
  state.slotExplosions = [];
  state.stagedItems = [];
  state.particles = [];
  state.floatTexts = [];
  state.fingerTrail = [];
  state.combo = 0;
  state.lastMatchAt = 0;
  state.shakeCd = 0;
  state.shareAssistUsedThisLv = false;
  state.runTriplets = 0;
  state.runCoins = 0;
  state.runOrdersDone = 0;
  state.revivesUsed = 0;
  state.shakeSeq = 0;
  state.maxFreeShakes = getMaxFreeShakes();
  state.freeShakesLeft = state.maxFreeShakes;
  state.boosterUses = {
    moveOut: Core.BOOSTER_LIMITS.moveOut,
    autoMatch: Core.BOOSTER_LIMITS.autoMatch,
    superToss: Core.BOOSTER_LIMITS.superToss,
    revive: Core.BOOSTER_LIMITS.revive
  };

  var theme = getThemeObj(save.themeId);
  var trackedOrder = getActiveTrackedOrder();
  var orderItemIds = [];
  for (var r = 0; r < trackedOrder.requests.length; r++) {
    orderItemIds.push(trackedOrder.requests[r].itemId);
  }

  var gen = Core.generateVerifiedLevel({
    levelNum: state.activeLv,
    themeId: save.themeId,
    themeCoreItems: theme.coreItems,
    basketCx: state.basketCx,
    basketCy: state.basketCy,
    basketR: state.basketR,
    orderItemIds: orderItemIds,
    seedVariant: state.seedVariant
  });

  state.levelSeed = gen.seed;
  state.timeLimit = gen.config.timeLimitSec + getFreezerTimeBonusSec();
  state.timeLeft = state.timeLimit;
  state.pileItems = gen.items;

  recomputeOcclusion();
  assertMultiplesStrict();
  Adapter.AudioFX.toss(false);
}

function recomputeOcclusion() {
  Core.computeOcclusionGraph(state.pileItems);
}

// ==================== 7 槽位三消与抛物线入槽 ====================
function getSlotX(slotIdx) {
  var pad = 16;
  var trayW = sys.width - pad * 2;
  var cellW = (trayW - 12) / 7;
  return {
    x: pad + 6 + cellW * (slotIdx + 0.5),
    y: state.slotBarY + state.slotBarH / 2,
    cellW: cellW
  };
}

function canAcceptSlot(itemId) {
  if (!state.playing || state.modal) return false;
  var counts = {};
  var raw = 0;
  for (var i = 0; i < state.slotItems.length; i++) {
    counts[state.slotItems[i].id] = (counts[state.slotItems[i].id] || 0) + 1;
    raw++;
  }
  for (var f = 0; f < state.flyingItems.length; f++) {
    counts[state.flyingItems[f].id] = (counts[state.flyingItems[f].id] || 0) + 1;
    raw++;
  }
  counts[itemId] = (counts[itemId] || 0) + 1;
  var net = 0;
  var ks = Object.keys(counts);
  for (var k = 0; k < ks.length; k++) net += counts[ks[k]] % 3;
  if (raw >= 7 && net >= 7) return false;
  return raw < 7 && net <= 7;
}

function findInsertIdx(itemId) {
  var last = -1;
  for (var i = 0; i < state.slotItems.length; i++) {
    if (state.slotItems[i].id === itemId) last = i;
  }
  return last !== -1 ? last + 1 : state.slotItems.length;
}

function launchToSlot(itemId, sx, sy, r) {
  var idx = Math.min(6, findInsertIdx(itemId));
  var target = getSlotX(idx);
  state.flyingItems.push({
    id: itemId,
    sx: sx,
    sy: sy,
    tx: target.x,
    ty: target.y,
    r: r || 24,
    p: 0
  });
}

function landInSlot(itemId) {
  var ins = findInsertIdx(itemId);
  var pos = getSlotX(Math.min(6, ins));
  state.slotItems.splice(ins, 0, {
    id: itemId,
    displayX: pos.x,
    scale: 1.22
  });

  var groups = {};
  for (var i = 0; i < state.slotItems.length; i++) {
    var it = state.slotItems[i];
    if (!groups[it.id]) groups[it.id] = [];
    groups[it.id].push(it);
  }
  var keys = Object.keys(groups);
  for (var k = 0; k < keys.length; k++) {
    var grp = groups[keys[k]];
    if (grp.length >= 3) {
      var trio = grp.slice(0, 3);
      var midX = trio[1].displayX;
      for (var m = 0; m < 3; m++) {
        var rIdx = state.slotItems.indexOf(trio[m]);
        if (rIdx !== -1) state.slotItems.splice(rIdx, 1);
        state.slotExplosions.push({ id: trio[m].id, x: trio[m].displayX, tx: midX, t: 0 });
      }
      onTripletCleared(keys[k], midX);
    }
  }

  checkSlotFullOrWin();
}

function onTripletCleared(itemId, burstX) {
  var now = Date.now();
  state.combo = (now - state.lastMatchAt < getComboWindowMs()) ? (state.combo + 1) : 1;
  state.lastMatchAt = now;

  save.totalTriplets += 1;
  state.runTriplets += 1;

  var gain = (itemId === 'goose_boss' ? 35 : 10) +
    getFacLv('candy_counter') * 3 +
    (state.combo >= 2 ? (state.combo - 1) * (2 + getFacLv('arcade_cabinet') * 2) : 0);

  save.coins += gain;
  state.runCoins += gain;
  persistSave();

  advanceOrdersOnMatch(itemId);

  Adapter.AudioFX.match(state.combo);
  Adapter.vibrateShort('light');

  spawnStars(burstX, state.slotBarY, itemId === 'goose_boss' ? 26 : 14);
  if (itemId === 'goose_boss') {
    Adapter.AudioFX.honk(true);
    spawnFloat(state.basketCx, state.basketCy, '🪿 找到招财鹅! +' + gain + '🪙', '#e63929', 18);
  } else {
    spawnFloat(burstX, state.slotBarY - 18, (state.combo >= 2 ? '连消x' + state.combo + ' ' : '进货 ') + '+' + gain + '🪙', '#e8590c', 13);
  }
}

function checkSlotFullOrWin() {
  if (!state.playing) return;
  if (
    state.pileItems.length === 0 &&
    state.stagedItems.length === 0 &&
    state.flyingItems.length === 0 &&
    state.slotItems.length === 0
  ) {
    state.playing = false;
    triggerWinCelebration();
    return;
  }
  if (state.slotItems.length >= 7 && state.flyingItems.length === 0 && !state.modal) {
    Adapter.AudioFX.blocked();
    Adapter.vibrateShort('heavy');
    state.reviveReason = 'full';
    state.modal = 'revive';
  }
}

function triggerWinCelebration() {
  Adapter.AudioFX.victory();
  state.winStars = Core.evaluateStars({
    timeLeft: state.timeLeft,
    timeLimit: state.timeLimit,
    revivesUsed: state.revivesUsed
  });
  var prevBest = parseInt(save.levelStars[state.activeLv], 10) || 0;
  if (state.winStars > prevBest) save.levelStars[state.activeLv] = state.winStars;

  var before = computeRankings();
  for (var i = 0; i < before.length; i++) {
    if (before[i].isMine) {
      state.winBeforeRank = before[i].rank;
      state.winRivalName = i > 0 ? before[i - 1].name : '';
      break;
    }
  }

  var myProv = getProvinceObj(save.provinceId);
  save.provContrib[save.provinceId] = (save.provContrib[save.provinceId] || 0) + 1;
  save.totalClears += 1;
  if (state.activeLv >= save.level) save.level = state.activeLv + 1;

  var starBonus = state.winStars * 15;
  var bonusCoins = 25 + starBonus + getFacLv('neon_goose_sign') * 35 + getFacLv('video_parlor') * 50;
  save.coins += bonusCoins;
  state.runCoins += bonusCoins;
  persistSave();

  Adapter.submitCloudProvinceScore(myProv.cloudName, 1, save.themeId, function (entries) {
    if (Array.isArray(entries)) {
      state.cloudOnline = true;
      for (var k = 0; k < entries.length; k++) {
        if (entries[k] && entries[k].entry_key) save.cloudScores[entries[k].entry_key] = Number(entries[k].score) || 0;
      }
      persistSave();
    }
  });

  var cols = ['#ff595e', '#ffca3a', '#8ac926', '#1982c4', '#ff924c'];
  state.confetti = [];
  for (var c = 0; c < 48; c++) {
    state.confetti.push({
      x: Math.random() * sys.width,
      y: -Math.random() * sys.height * 0.5,
      vx: (Math.random() - 0.5) * 60,
      vy: 90 + Math.random() * 130,
      color: cols[c % cols.length],
      rot: Math.random() * 6
    });
  }
  state.modal = 'win';
}

// ==================== 确定性限次颠筐与限次道具 ====================
function execToss(isSuper) {
  if (!state.playing || state.pileItems.length === 0) return;
  Adapter.AudioFX.toss(isSuper);
  Adapter.vibrateShort(isSuper ? 'heavy' : 'medium');
  state.shakeSeq += 1;
  state.basketVy = isSuper ? -16 : -10;
  state.basketVx = (state.shakeSeq % 2 === 0 ? 1 : -1) * 6;

  Core.simulateDeterministicShake(
    state.pileItems,
    state.basketCx,
    state.basketCy,
    state.basketR,
    state.levelSeed,
    state.shakeSeq,
    isSuper
  );
  for (var i = 0; i < state.pileItems.length; i++) {
    state.pileItems[i].hopZ = Math.max(state.pileItems[i].hopZ || 0, isSuper ? 26 : 14);
  }
  recomputeOcclusion();
  spawnStars(state.basketCx, state.basketCy, isSuper ? 22 : 10);
  spawnFloat(
    state.basketCx,
    state.basketCy - 24,
    isSuper ? '强力颠筐翻底！' : '👋 颠筐！剩 ' + state.freeShakesLeft + ' 次',
    '#d9480f',
    14
  );
}

Adapter.bindAccelerometerShake(function () {
  if (state.scene === 'game' && state.playing && !state.modal && state.shakeCd <= 0) {
    if (state.freeShakesLeft <= 0) {
      showToast('本关免费颠筐次数已用完！');
      return;
    }
    state.freeShakesLeft -= 1;
    state.shakeCd = getShakeMaxCd();
    execToss(false);
  }
});

function requestRewardAction(title, allowVoucher, onGranted) {
  if (allowVoucher && save.vouchers > 0) {
    save.vouchers -= 1;
    persistSave();
    Adapter.AudioFX.coin();
    showToast('🎟️ 已用通行证免广券秒发：【' + title + '】');
    onGranted();
    return;
  }

  Adapter.showRewardedVideoAd({
    title: title,
    onStartSimulatedAd: function (adTitle, doneCb) {
      state.modal = 'simAd';
      state.simAdTitle = adTitle;
      state.simAdStartMs = Date.now();
      state.simAdCallback = doneCb;
    },
    onReward: function () {
      if (state.modal === 'simAd') state.modal = null;
      Adapter.AudioFX.coin();
      onGranted();
    },
    onCancel: function () {
      showToast('完整观看激励视频即可免费领取道具哦~');
    }
  });
}

function moveSlotsSafely(maxMove) {
  var moved = 0;
  var toPile = 0;
  var keep = [];
  var baseR = state.activeLv === 1 ? Math.min(state.basketR * 0.25, 34) : Math.min(state.basketR * 0.185, 25.5);

  for (var i = 0; i < state.slotItems.length; i++) {
    if (moved < maxMove) {
      var id = state.slotItems[i].id;
      if (state.stagedItems.length < Core.MAX_STAGING_SLOTS) {
        state.stagedItems.push({ id: id });
      } else {
        var ang = i * 2.1 + 0.4;
        state.pileItems.push({
          uid: 80000 + state.pileItems.length + i,
          id: id,
          isBoss: id === 'goose_boss',
          x: state.basketCx + Math.cos(ang) * state.basketR * 0.35,
          y: state.basketCy + Math.sin(ang) * state.basketR * 0.35,
          vx: 0,
          vy: 0,
          r: id === 'goose_boss' ? baseR * 1.12 : baseR,
          depthOrder: state.pileItems.length,
          hopZ: 28,
          vz: 0,
          angle: 0,
          vAngle: 0,
          isBuried: false,
          coverAmount: 0,
          buryDepth: 0,
          coveredBy: [],
          pressScale: 1.06,
          wiggle: 0
        });
        toPile++;
      }
      moved++;
    } else {
      keep.push(state.slotItems[i]);
    }
  }
  state.slotItems = keep;
  if (toPile > 0) recomputeOcclusion();
  return moved;
}

function useBoosterMoveOut() {
  if (state.boosterUses.moveOut <= 0) {
    Adapter.AudioFX.blocked();
    showToast('本关「移出三格」次数已用完！');
    return;
  }
  var capLeft = Core.MAX_STAGING_SLOTS - state.stagedItems.length;
  if (capLeft <= 0) {
    Adapter.AudioFX.blocked();
    showToast('暂存区已满 3 格上限！');
    return;
  }
  if (state.slotItems.length === 0) {
    showToast('槽位现在是空的，先抓几个怀旧物件吧~');
    return;
  }
  requestRewardAction('移出三格', true, function () {
    state.boosterUses.moveOut = Math.max(0, state.boosterUses.moveOut - 1);
    var m = moveSlotsSafely(Math.min(3, Core.MAX_STAGING_SLOTS - state.stagedItems.length));
    assertMultiplesStrict();
    showToast('📤 已移出 ' + m + ' 格至暂存区（限3格）！');
  });
}

function useBoosterAutoMatch() {
  if (state.boosterUses.autoMatch <= 0) {
    Adapter.AudioFX.blocked();
    showToast('本关「自动凑三」次数已用完！');
    return;
  }
  if (state.flyingItems.length > 0) return;
  var targetId = null;
  if (state.slotItems.length > 0) targetId = state.slotItems[0].id;
  else if (state.pileItems.length > 0) {
    for (var i = 0; i < state.pileItems.length; i++) {
      if (!state.pileItems[i].isBoss) { targetId = state.pileItems[i].id; break; }
    }
    if (!targetId) targetId = state.pileItems[0].id;
  } else if (state.stagedItems.length > 0) {
    targetId = state.stagedItems[0].id;
  }
  if (!targetId) return;

  requestRewardAction('自动凑三', true, function () {
    state.boosterUses.autoMatch = Math.max(0, state.boosterUses.autoMatch - 1);
    var need = 3;
    var nextSlots = [];
    for (var i = 0; i < state.slotItems.length; i++) {
      if (state.slotItems[i].id === targetId && need > 0) need--;
      else nextSlots.push(state.slotItems[i]);
    }
    state.slotItems = nextSlots;

    var nextPile = [];
    for (var p = 0; p < state.pileItems.length; p++) {
      if (state.pileItems[p].id === targetId && need > 0) {
        spawnStars(state.pileItems[p].x, state.pileItems[p].y, 8);
        need--;
      } else {
        nextPile.push(state.pileItems[p]);
      }
    }
    state.pileItems = nextPile;

    var nextStage = [];
    for (var s = 0; s < state.stagedItems.length; s++) {
      if (state.stagedItems[s].id === targetId && need > 0) need--;
      else nextStage.push(state.stagedItems[s]);
    }
    state.stagedItems = nextStage;

    recomputeOcclusion();
    onTripletCleared(targetId, sys.width / 2);
    assertMultiplesStrict();
    checkSlotFullOrWin();
  });
}

function useBoosterSuperToss() {
  if (state.boosterUses.superToss <= 0) {
    Adapter.AudioFX.blocked();
    showToast('本关「强力颠筐」次数已用完！');
    return;
  }
  if (state.pileItems.length === 0) return;
  requestRewardAction('强力颠筐', true, function () {
    state.boosterUses.superToss = Math.max(0, state.boosterUses.superToss - 1);
    execToss(true);
  });
}

function executeReviveAction() {
  state.revivesUsed += 1;
  state.boosterUses.revive = Math.max(0, state.boosterUses.revive - 1);
  state.modal = null;
  if (state.reviveReason === 'timeout') {
    state.timeLeft = Math.max(state.timeLeft, 35);
    if (state.slotItems.length >= 6) moveSlotsSafely(2);
    showToast('⏱️ 续命成功！时间 +35 秒！', 2000);
  } else {
    moveSlotsSafely(3);
    showToast('💖 满血复活！已腾出 3 格槽位！', 2000);
  }
  assertMultiplesStrict();
}

function shareProvinceBragCard() {
  var ranks = computeRankings();
  var mine = ranks[0];
  for (var i = 0; i < ranks.length; i++) {
    if (ranks[i].isMine) { mine = ranks[i]; break; }
  }
  Adapter.shareForProvinceRevive({ provinceName: mine.name, rank: mine.rank, score: mine.score, mode: 'win' });
  showToast('📣 已生成【' + mine.name + '】战绩荣耀海报，分享给老乡一起玩！', 1800);
}

// ==================== 粒子与飘字 ====================
function spawnStars(x, y, cnt) {
  var cols = ['#ffd43b', '#ff6b6b', '#51cf66', '#4dabf7', '#ffffff'];
  for (var i = 0; i < cnt; i++) {
    var a = Math.random() * Math.PI * 2;
    var sp = 80 + Math.random() * 190;
    state.particles.push({
      x: x, y: y, vx: Math.cos(a) * sp, vy: Math.sin(a) * sp - 60,
      color: cols[i % cols.length], life: 0, max: 0.45 + Math.random() * 0.25
    });
  }
}

function spawnFloat(x, y, text, color, size) {
  state.floatTexts.push({
    x: Math.max(65, Math.min(sys.width - 65, x)),
    y: y, text: text, color: color || '#e63929', size: size || 14,
    life: 0, max: 0.95
  });
}

// ==================== 物理步进更新 ====================
var saveTimerAcc = 0;

function update(dt) {
  if (state.modal === 'simAd' && state.simAdCallback) {
    if (Date.now() - state.simAdStartMs >= 3000) {
      var cb = state.simAdCallback;
      state.simAdCallback = null;
      state.modal = null;
      cb();
    }
  }

  var rate = getPassiveRatePerMin();
  if (rate > 0) {
    save.offlineBank = Math.min(9999, (save.offlineBank || 0) + (rate / 60) * dt);
    saveTimerAcc += dt;
    if (saveTimerAcc >= 4) { saveTimerAcc = 0; persistSave(); }
  }

  if (state.honkAnim > 0) state.honkAnim = Math.max(0, state.honkAnim - dt * 2.4);
  if (state.scene !== 'game') return;

  if (state.shakeCd > 0) state.shakeCd = Math.max(0, state.shakeCd - dt);

  state.basketVx += (-state.basketOffX * 36 - state.basketVx * 8.5) * dt;
  state.basketVy += (-state.basketOffY * 36 - state.basketVy * 8.5) * dt;
  state.basketOffX += state.basketVx;
  state.basketOffY += state.basketVy;

  if (!state.modal && state.playing) {
    state.timeLeft = Math.max(0, state.timeLeft - dt);
    if (state.timeLeft <= 0) {
      Adapter.AudioFX.blocked();
      state.reviveReason = 'timeout';
      state.modal = 'revive';
      return;
    }

    var items = state.pileItems;
    var moved = false;
    for (var i = 0; i < items.length; i++) {
      var a = items[i];
      for (var j = i + 1; j < Math.min(items.length, i + 6); j++) {
        var b = items[j];
        var dx = b.x - a.x;
        var dy = b.y - a.y;
        var minD = (a.r + b.r) * 0.64;
        var d2 = dx * dx + dy * dy;
        if (d2 > 0.01 && d2 < minD * minD) {
          var d = Math.sqrt(d2);
          var push = (minD - d) * 180 * dt;
          a.vx -= (dx / d) * push; a.vy -= (dy / d) * push;
          b.vx += (dx / d) * push; b.vy += (dy / d) * push;
        }
      }

      var damp = Math.pow(0.05, dt);
      a.vx *= damp; a.vy *= damp;
      a.x += a.vx * dt; a.y += a.vy * dt;
      if (Math.abs(a.vx) > 2 || Math.abs(a.vy) > 2) moved = true;

      if (a.hopZ > 0 || a.vz !== 0) {
        a.vz -= 1200 * dt;
        a.hopZ += a.vz * dt;
        if (a.hopZ <= 0) {
          a.hopZ = 0;
          a.vz = Math.abs(a.vz) > 110 ? -a.vz * 0.26 : 0;
        }
        moved = true;
      }

      var cdx = a.x - state.basketCx;
      var cdy = a.y - state.basketCy;
      var maxR = state.basketR - a.r * 0.96;
      var cDist = Math.sqrt(cdx * cdx + cdy * cdy);
      if (cDist > maxR && cDist > 0.001) {
        var nx = cdx / cDist;
        var ny = cdy / cDist;
        a.x = state.basketCx + nx * maxR;
        a.y = state.basketCy + ny * maxR;
        var dot = a.vx * nx + a.vy * ny;
        if (dot > 0) { a.vx -= 1.4 * dot * nx; a.vy -= 1.4 * dot * ny; }
        moved = true;
      }

      a.pressScale += (1 - a.pressScale) * Math.min(1, dt * 14);
      if (a.wiggle > 0) a.wiggle = Math.max(0, a.wiggle - dt);
    }

    if (moved) recomputeOcclusion();

    for (var fi = state.flyingItems.length - 1; fi >= 0; fi--) {
      var fl = state.flyingItems[fi];
      fl.p += dt / 0.2;
      if (fl.p >= 1) {
        var lid = fl.id;
        state.flyingItems.splice(fi, 1);
        landInSlot(lid);
      }
    }

    for (var si = 0; si < state.slotItems.length; si++) {
      var tx = getSlotX(si).x;
    var slItem = state.slotItems[si];
    slItem.vx = (slItem.vx || 0) + (-420 * (slItem.displayX - tx) - 2 * 0.65 * Math.sqrt(420) * (slItem.vx || 0)) * dt;
    slItem.displayX += slItem.vx * dt;
    slItem.scaleVy = (slItem.scaleVy || 0) + (-420 * ((slItem.scaleY || 1) - 1) - 2 * 0.55 * Math.sqrt(420) * (slItem.scaleVy || 0)) * dt;
    slItem.scaleY = Math.max(0.76, Math.min(1.18, (slItem.scaleY || 1) + slItem.scaleVy * dt));
      state.slotItems[si].scale += (1 - state.slotItems[si].scale) * Math.min(1, dt * 14);
    }

    for (var ei = state.slotExplosions.length - 1; ei >= 0; ei--) {
      var ex = state.slotExplosions[ei];
      ex.t += dt;
      ex.x += (ex.tx - ex.x) * Math.min(1, dt * 20);
      if (ex.t >= 0.24) {
        state.slotExplosions.splice(ei, 1);
        checkSlotFullOrWin();
      }
    }
  }

  for (var ti = state.fingerTrail.length - 1; ti >= 0; ti--) {
    state.fingerTrail[ti].life += dt;
    if (state.fingerTrail[ti].life > 0.2) state.fingerTrail.splice(ti, 1);
  }

  for (var pi = state.particles.length - 1; pi >= 0; pi--) {
    var pt = state.particles[pi];
    pt.life += dt;
    if (pt.life >= pt.max) { state.particles.splice(pi, 1); continue; }
    pt.vy += 420 * dt; pt.x += pt.vx * dt; pt.y += pt.vy * dt;
  }

  for (var fti = state.floatTexts.length - 1; fti >= 0; fti--) {
    var ft = state.floatTexts[fti];
    ft.life += dt;
    ft.y -= 30 * dt;
    if (ft.life >= ft.max) state.floatTexts.splice(fti, 1);
  }
}

// ==================== 全屏纯 Canvas 渲染层 ====================
function drawPillButton(id, x, y, w, h, bg, borderCol, text, textCol, fontSize, onClick) {
  roundRect(ctx, x, y, w, h, h / 2);
  ctx.fillStyle = bg;
  ctx.fill();
  if (borderCol) {
    ctx.lineWidth = 2;
    ctx.strokeStyle = borderCol;
    ctx.stroke();
  }
  ctx.fillStyle = textCol || '#432512';
  ctx.font = 'bold ' + (fontSize || 12) + 'px sans-serif';
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText(text, x + w / 2, y + h / 2 + 0.5);
  if (onClick) regBtn(id, x, y, w, h, onClick);
}

function renderBackground() {
  var g = ctx.createLinearGradient(0, 0, 0, sys.height);
  g.addColorStop(0, '#ffefd2');
  g.addColorStop(0.55, '#ffe0ad');
  g.addColorStop(1, '#f7cb8b');
  ctx.fillStyle = g;
  ctx.fillRect(0, 0, sys.width, sys.height);
}

function renderHomeScene(timeSec) {
  var pad = 14;
  var topY = Math.max(sys.safeTop + 4, sys.capsuleBottom - 30);
  var ranks = computeRankings();
  var mine = ranks[0];
  for (var i = 0; i < ranks.length; i++) {
    if (ranks[i].isMine) { mine = ranks[i]; break; }
  }

  drawPillButton(
    'home_prov', pad, topY, 136, 30, '#fffaf0', '#c9823f',
    '🚩 ' + mine.name + ' #' + mine.rank + ' ▾', '#4a240b', 12,
    function () { Adapter.AudioFX.click(); state.modal = 'province'; }
  );

  drawPillButton(
    'home_coin', pad + 142, topY, 84, 30, '#ffe082', '#b86e0b',
    '🪙 ' + save.coins, '#4a2102', 12,
    function () { Adapter.AudioFX.click(); state.scene = 'shop'; state.shopTab = 'facilities'; state.shopScrollY = 0; }
  );

  drawPillButton(
    'home_snd', pad + 232, topY, 32, 30, '#fffaf0', '#c9823f',
    Adapter.isSoundEnabled() ? '🔊' : '🔇', '#4a240b', 13,
    function () {
      Adapter.setSoundEnabled(!Adapter.isSoundEnabled());
      if (Adapter.isSoundEnabled()) Adapter.AudioFX.click();
    }
  );

  var heroY = topY + 38;
  var heroH = Math.min(188, sys.height * 0.27);
  roundRect(ctx, pad, heroY, sys.width - pad * 2, heroH, 18);
  ctx.fillStyle = '#fff9ee';
  ctx.fill();
  ctx.lineWidth = 2.5;
  ctx.strokeStyle = '#d8934b';
  ctx.stroke();

  ctx.fillStyle = '#5a270c';
  ctx.font = 'bold 21px sans-serif';
  ctx.textAlign = 'center';
  ctx.fillText('翻翻小卖部 · 童年杂货铺', sys.width / 2, heroY + 26);

  var gooseY = heroY + heroH * 0.54;
  Items.drawMascotGoose(ctx, sys.width / 2, gooseY, Math.min(44, heroH * 0.24), timeSec, state.honkAnim);
  regBtn('mascot_tap', sys.width / 2 - 60, heroY + 38, 120, heroH - 76, function () {
    Adapter.AudioFX.honk(true);
    state.honkAnim = 1;
    showToast('嘎嘎！压箱底童年好货等你翻出来~', 1400);
  });

  var chipW = (sys.width - pad * 2 - 28) / 4;
  var chipY = heroY + heroH - 34;
  for (var t = 0; t < Items.THEMES_DB.length; t++) {
    (function (th, idx) {
      var cx = pad + 8 + idx * (chipW + 4);
      var active = th.id === save.themeId;
      roundRect(ctx, cx, chipY, chipW, 26, 8);
      ctx.fillStyle = active ? '#ffc947' : '#fff2dc';
      ctx.fill();
      ctx.lineWidth = 1.5;
      ctx.strokeStyle = active ? '#b8680a' : '#dfb37c';
      ctx.stroke();
      ctx.fillStyle = '#4d2408';
      ctx.font = 'bold 11px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText(th.emoji + th.shortName, cx + chipW / 2, chipY + 13.5);
      regBtn('th_' + th.id, cx, chipY, chipW, 26, function () {
        Adapter.AudioFX.click();
        save.themeId = th.id;
        persistSave();
      });
    })(Items.THEMES_DB[t], t);
  }

  var footBottom = sys.height - sys.safeBottom - 16;
  var startBtnH = 54;
  var startBtnY = footBottom - startBtnH;
  var shopBannerH = 50;
  var shopBannerY = startBtnY - shopBannerH - 8;

  var rankY = heroY + heroH + 8;
  var rankH = Math.max(120, shopBannerY - rankY - 8);
  roundRect(ctx, pad, rankY, sys.width - pad * 2, rankH, 16);
  ctx.fillStyle = '#fffaf0';
  ctx.fill();
  ctx.lineWidth = 2;
  ctx.strokeStyle = '#d8934b';
  ctx.stroke();

  ctx.fillStyle = '#55260c';
  ctx.font = 'bold 13px sans-serif';
  ctx.textAlign = 'left';
  ctx.fillText(
    '🏆 全国省份小卖部人气榜 (' + (state.cloudOnline ? '☁️实时云端' : '📦本地榜') + ')',
    pad + 12,
    rankY + 20
  );

  drawPillButton('chg_prov', sys.width - pad - 74, rankY + 8, 64, 22, '#ffecd0', '#d49655', '切换省份', '#7a3c12', 10, function () {
    Adapter.AudioFX.click();
    state.modal = 'province';
  });

  var rowStartY = rankY + 36;
  var maxRows = Math.max(3, Math.min(6, Math.floor((rankH - 42) / 28)));
  for (var r = 0; r < Math.min(maxRows, ranks.length); r++) {
    var item = ranks[r];
    var ry = rowStartY + r * 28;
    roundRect(ctx, pad + 10, ry, sys.width - pad * 2 - 20, 24, 7);
    ctx.fillStyle = item.isMine ? '#ffe394' : '#fff3df';
    ctx.fill();

    ctx.fillStyle = r === 0 ? '#d97706' : '#6e3d18';
    ctx.font = 'bold 11px sans-serif';
    ctx.textAlign = 'left';
    ctx.fillText('#' + item.rank + '  ' + item.name + (item.isMine ? ' (我家乡)' : ''), pad + 18, ry + 12.5);

    ctx.textAlign = 'right';
    ctx.fillStyle = '#9c3611';
    ctx.fillText(item.score + ' 🏪', sys.width - pad - 18, ry + 12.5);
  }

  roundRect(ctx, pad, shopBannerY, sys.width - pad * 2, shopBannerH, 14);
  ctx.fillStyle = '#ffd460';
  ctx.fill();
  ctx.lineWidth = 2.5;
  ctx.strokeStyle = '#a85907';
  ctx.stroke();

  ctx.fillStyle = '#4a2003';
  ctx.font = 'bold 14px sans-serif';
  ctx.textAlign = 'left';
  ctx.fillText('🏪 经营小卖部 · 🧾订单 ' + save.completedOrders.length + '/24 · 🎟️Lv.' + getPassCurrentLv(), pad + 12, shopBannerY + 18);

  ctx.fillStyle = '#783b08';
  ctx.font = '11px sans-serif';
  var pendingOff = Math.floor(save.offlineBank || 0);
  ctx.fillText(
    '自动产币 +' + getPassiveRatePerMin() + '/分 · 存钱罐 ' + pendingOff + '🪙 · 6大设施特权',
    pad + 12,
    shopBannerY + 36
  );

  roundRect(ctx, sys.width - pad - 76, shopBannerY + 11, 66, 28, 14);
  ctx.fillStyle = '#5c2808';
  ctx.fill();
  ctx.fillStyle = '#ffe8b3';
  ctx.font = 'bold 11px sans-serif';
  ctx.textAlign = 'center';
  ctx.fillText('进店经营▸', sys.width - pad - 43, shopBannerY + 25);

  regBtn('open_shop_home', pad, shopBannerY, sys.width - pad * 2, shopBannerH, function () {
    Adapter.AudioFX.click();
    state.scene = 'shop';
    state.shopTab = 'facilities';
    state.shopScrollY = 0;
  });

  roundRect(ctx, pad, startBtnY, sys.width - pad * 2, startBtnH, 16);
  ctx.fillStyle = '#e63c28';
  ctx.fill();
  ctx.lineWidth = 2.5;
  ctx.strokeStyle = '#961d0e';
  ctx.stroke();

  var lvCfg = Core.getLevelConfig(save.level);
  ctx.fillStyle = '#ffffff';
  ctx.font = 'bold 17px sans-serif';
  ctx.textAlign = 'center';
  ctx.fillText('🧺 开始翻找理货（第 ' + save.level + ' 关）', sys.width / 2, startBtnY + 21);
  ctx.fillStyle = '#ffe3d4';
  ctx.font = '11px sans-serif';
  ctx.fillText(
    lvCfg.totalItems + '件(' + lvCfg.uniqueKinds + '类) · 限时' + (lvCfg.timeLimitSec + getFreezerTimeBonusSec()) + 's · 为' + mine.name + '+1人气',
    sys.width / 2,
    startBtnY + 40
  );

  regBtn('start_game', pad, startBtnY, sys.width - pad * 2, startBtnH, function () {
    Adapter.AudioFX.click();
    startLevel(save.level, false);
  });

  ctx.fillStyle = 'rgba(90, 39, 12, 0.72)';
  ctx.font = '9.5px sans-serif';
  ctx.textAlign = 'center';
  ctx.fillText('适龄 8+ · 《健康游戏忠告》抵制不良游戏 适度游戏益脑', sys.width / 2, sys.height - sys.safeBottom - 4);
}

function renderGameScene() {
  var pad = 12;
  var hudY = Math.max(sys.safeTop + 4, sys.capsuleBottom - 30);
  var theme = getThemeObj(save.themeId);
  var remain = state.pileItems.length + state.stagedItems.length;

  drawPillButton('back_home', pad, hudY, 54, 30, '#fffaf0', '#c9823f', '🏠首页', '#4a240b', 11, function () {
    Adapter.AudioFX.click();
    state.playing = false;
    state.modal = null;
    state.scene = 'home';
    syncCloudRankings();
  });

  var timerCol = state.timeLeft <= 15 ? '#e03131' : (state.timeLeft <= 30 ? '#d97706' : '#6b300e');
  drawPillButton(
    'hud_info', pad + 58, hudY, 134, 30, '#fffaf0', '#c9823f',
    '第' + state.activeLv + '关 ⏱' + formatSec(state.timeLeft) + ' 剩' + remain, timerCol, 10.5, null
  );

  drawPillButton('hud_shop', pad + 196, hudY, 70, 30, '#ffe082', '#b86e0b', '🧾🪙' + save.coins, '#4a2102', 11, function () {
    Adapter.AudioFX.click();
    state.playing = false;
    state.scene = 'shop';
    state.shopTab = 'orders';
    state.shopScrollY = 0;
  });

  // 街坊顾客订单横条
  var ord = getActiveTrackedOrder();
  roundRect(ctx, pad, state.orderBarY, sys.width - pad * 2, 34, 10);
  ctx.fillStyle = '#fff9ee';
  ctx.fill();
  ctx.lineWidth = 1.5;
  ctx.strokeStyle = '#d99e5b';
  ctx.stroke();

  ctx.fillStyle = '#54280b';
  ctx.font = 'bold 11px sans-serif';
  ctx.textAlign = 'left';
  var reqSummary = [];
  for (var ri = 0; ri < ord.requests.length; ri++) {
    var rq = ord.requests[ri];
    var m = Items.ITEM_MAP[rq.itemId];
    reqSummary.push((m ? m.shortTag : rq.itemId) + Math.min(rq.triplets, getOrderProg(ord.id, rq.itemId)) + '/' + rq.triplets);
  }
  var rewardTxt = '+' + ord.rewardCoins + '币 ▸';
  var rewardW = ctx.measureText(rewardTxt).width + 18;
  var maxLeftW = Math.max(80, sys.width - pad * 2 - rewardW - 12);
  var leftTxt = ord.avatar + ' ' + ord.customerName + ': ' + reqSummary.join(' · ');
  while (leftTxt.length > 4 && ctx.measureText(leftTxt).width > maxLeftW) {
    leftTxt = leftTxt.slice(0, -1);
  }
  if (leftTxt.length < (ord.avatar + ' ' + ord.customerName + ': ' + reqSummary.join(' · ')).length) {
    leftTxt = leftTxt.slice(0, -1) + '…';
  }
  ctx.fillText(leftTxt, pad + 8, state.orderBarY + 17);
  ctx.textAlign = 'right';
  ctx.fillStyle = '#c94c14';
  ctx.fillText(rewardTxt, sys.width - pad - 8, state.orderBarY + 17);
  regBtn('order_bar', pad, state.orderBarY, sys.width - pad * 2, 34, function () {
    Adapter.AudioFX.click();
    state.playing = false;
    state.scene = 'shop';
    state.shopTab = 'orders';
    state.shopScrollY = 0;
  });

  // 2.5D 大竹筐 / 搪瓷盆底座
  var cx = state.basketCx + state.basketOffX;
  var cy = state.basketCy + state.basketOffY;
  var r = state.basketR;

  ctx.save();
  ctx.fillStyle = 'rgba(68, 32, 8, 0.22)';
  ctx.beginPath();
  ctx.arc(cx + 3, cy + 10, r + 13, 0, Math.PI * 2);
  ctx.fill();

  ctx.fillStyle = theme.rimOuter;
  ctx.beginPath();
  ctx.arc(cx, cy + 3, r + 13, 0, Math.PI * 2);
  ctx.fill();

  ctx.fillStyle = theme.rimInner;
  ctx.lineWidth = 3;
  ctx.strokeStyle = '#5c3010';
  ctx.beginPath();
  ctx.arc(cx, cy, r + 12, 0, Math.PI * 2);
  ctx.fill();
  ctx.stroke();

  var bgGrad = ctx.createRadialGradient(cx, cy - r * 0.2, r * 0.1, cx, cy, r);
  bgGrad.addColorStop(0, theme.basinFill[0]);
  bgGrad.addColorStop(1, theme.basinFill[1]);
  ctx.fillStyle = bgGrad;
  ctx.beginPath();
  ctx.arc(cx, cy, r, 0, Math.PI * 2);
  ctx.fill();

  // 老式玻璃木柜台斜向反光面 + 黄铜包角钉
  ctx.save();
  ctx.beginPath();
  ctx.arc(cx, cy, r - 1, 0, Math.PI * 2);
  ctx.clip();
  ctx.strokeStyle = 'rgba(72, 38, 16, 0.14)';
  ctx.lineWidth = 1.2;
  for (var gy = cy - r; gy <= cy + r; gy += 8) {
    ctx.beginPath();
    ctx.moveTo(cx - r, gy);
    ctx.quadraticCurveTo(cx, gy + (Math.round(gy) % 16 === 0 ? 3 : -3), cx + r, gy);
    ctx.stroke();
  }
  var glY = cy + r * 0.42;
  var glG = ctx.createLinearGradient(0, glY, 0, cy + r);
  glG.addColorStop(0, 'rgba(202, 232, 238, 0.24)');
  glG.addColorStop(1, 'rgba(90, 122, 130, 0.14)');
  ctx.fillStyle = glG;
  ctx.fillRect(cx - r, glY, r * 2, r);
  ctx.strokeStyle = 'rgba(255,255,255,0.40)';
  ctx.lineWidth = 1.5;
  ctx.beginPath();
  ctx.moveTo(cx - r, glY);
  ctx.lineTo(cx + r, glY);
  ctx.stroke();
  ctx.restore();
  var bPts = [[-0.68, -0.68], [0.68, -0.68], [-0.68, 0.68], [0.68, 0.68]];
  for (var bp = 0; bp < bPts.length; bp++) {
    ctx.fillStyle = '#C9A24D';
    ctx.strokeStyle = '#6B491A';
    ctx.lineWidth = 1;
    ctx.beginPath();
    ctx.arc(cx + bPts[bp][0] * (r + 11), cy + bPts[bp][1] * (r + 11), 3.8, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();
  }
  ctx.restore();

  var neonLv = getFacLv('neon_goose_sign');
  for (var i = 0; i < state.pileItems.length; i++) {
    var it = state.pileItems[i];
    var hopScale = 1 + it.hopZ * 0.0026;
    var sc = it.pressScale * hopScale;
    var dx = it.x + state.basketOffX * 0.65;
    var dy = it.y + state.basketOffY * 0.65 - it.hopZ * 0.34;
    var diam = it.r * 2.7 * sc;
    var wob = it.wiggle > 0 ? Math.sin(it.wiggle * 45) * 0.18 : 0;

    var asp = (Items.ITEM_ASPECT && Items.ITEM_ASPECT[it.id]) || [1, 1];
    ctx.save();
    ctx.translate(dx + 2, dy + 4 + it.hopZ * 0.18);
    ctx.rotate(it.angle + wob);
    ctx.fillStyle = 'rgba(38, 18, 5, 0.22)';
    ctx.beginPath();
    ctx.ellipse(0, 0, it.r * 0.86 * asp[0] * sc, it.r * 0.70 * asp[1] * sc, 0, 0, Math.PI * 2);
    ctx.fill();
    ctx.restore();

    if (it.isBoss && neonLv > 0) {
      ctx.strokeStyle = 'rgba(255, 196, 36, 0.8)';
      ctx.lineWidth = 3;
      ctx.beginPath();
      ctx.arc(dx, dy, it.r * 1.12 * sc, 0, Math.PI * 2);
      ctx.stroke();
    }

    var sp = Items.getItemSprite(it.id, it.isBuried);
    ctx.save();
    ctx.translate(dx, dy);
    ctx.rotate(it.angle + wob);
    ctx.drawImage(sp, -diam / 2, -diam / 2, diam, diam);
    ctx.restore();
  }

  if (state.fingerTrail.length > 1) {
    ctx.save();
    ctx.lineCap = 'round';
    for (var tr = 1; tr < state.fingerTrail.length; tr++) {
      var p0 = state.fingerTrail[tr - 1];
      var p1 = state.fingerTrail[tr];
      var al = Math.max(0, 1 - p1.life / 0.2);
      ctx.strokeStyle = 'rgba(255, 228, 120, ' + al * 0.75 + ')';
      ctx.lineWidth = 12 * al;
      ctx.beginPath();
      ctx.moveTo(p0.x, p0.y);
      ctx.lineTo(p1.x, p1.y);
      ctx.stroke();
    }
    ctx.restore();
  }

  // 限次轻颠筐按钮
  var shakeTxt = state.freeShakesLeft <= 0
    ? '颠筐0次'
    : (state.shakeCd > 0 ? state.shakeCd.toFixed(1) + 's' : '👋颠筐 ' + state.freeShakesLeft + '/' + state.maxFreeShakes);
  drawPillButton(
    'quick_shake',
    sys.width - pad - 86,
    state.stagingY - 34,
    86,
    28,
    state.freeShakesLeft <= 0 ? '#d8cbb8' : (state.shakeCd > 0 ? '#e5d3b8' : '#ffc947'),
    '#a86205',
    shakeTxt,
    '#4f2503',
    10.5,
    function () {
      if (state.freeShakesLeft <= 0) {
        Adapter.AudioFX.blocked();
        showToast('本关免费颠筐次数已用完（限 ' + state.maxFreeShakes + ' 次）！');
        return;
      }
      if (state.shakeCd > 0) return;
      state.freeShakesLeft -= 1;
      state.shakeCd = getShakeMaxCd();
      execToss(false);
    }
  );

  // 硬限 3 格临时暂存托盘
  roundRect(ctx, pad, state.stagingY, sys.width - pad * 2, 38, 10);
  ctx.fillStyle = 'rgba(255, 248, 233, 0.9)';
  ctx.fill();
  ctx.lineWidth = 1.5;
  ctx.strokeStyle = '#cf9254';
  ctx.stroke();

  ctx.fillStyle = '#6b3818';
  ctx.font = 'bold 10.5px sans-serif';
  ctx.textAlign = 'left';
  ctx.fillText('暂存 ' + state.stagedItems.length + '/3', pad + 8, state.stagingY + 19);

  var chipStart = pad + 66;
  for (var slotIdx = 0; slotIdx < Core.MAX_STAGING_SLOTS; slotIdx++) {
    var cellX = chipStart + slotIdx * 56;
    roundRect(ctx, cellX, state.stagingY + 3, 50, 32, 8);
    ctx.fillStyle = state.stagedItems[slotIdx] ? '#fffdf9' : 'rgba(255, 245, 224, 0.65)';
    ctx.fill();
    ctx.strokeStyle = '#c9823f';
    ctx.stroke();
    if (state.stagedItems[slotIdx]) {
      (function (stObj, sIdx, sx) {
        var sSp = Items.getItemSprite(stObj.id, false);
        ctx.drawImage(sSp, sx + 10, state.stagingY + 4, 30, 30);
        regBtn('stage_' + sIdx, sx, state.stagingY + 3, 50, 32, function () {
          if (!canAcceptSlot(stObj.id)) {
            Adapter.AudioFX.blocked();
            showToast('收集槽已满，先消除一组吧~');
            return;
          }
          state.stagedItems.splice(sIdx, 1);
          Adapter.AudioFX.pick();
          launchToSlot(stObj.id, sx + 25, state.stagingY + 18, 20);
        });
      })(state.stagedItems[slotIdx], slotIdx, cellX);
    }
  }

  // 7 槽位收集木托盘
  roundRect(ctx, pad, state.slotBarY, sys.width - pad * 2, state.slotBarH, 14);
  ctx.fillStyle = '#85461e';
  ctx.fill();
  ctx.lineWidth = 2.5;
  ctx.strokeStyle = state.slotItems.length >= 6 ? '#ff3b2f' : '#4d250b';
  ctx.stroke();

  for (var s = 0; s < 7; s++) {
    var scPos = getSlotX(s);
    var bw = Math.min(42, scPos.cellW - 4);
    roundRect(ctx, scPos.x - bw / 2, state.slotBarY + 5, bw, state.slotBarH - 10, 8);
    ctx.fillStyle = s === 6 ? 'rgba(255, 90, 70, 0.24)' : 'rgba(42, 18, 4, 0.38)';
    ctx.fill();
  }

  for (var si = 0; si < state.slotItems.length; si++) {
    var sl = state.slotItems[si];
    var slSp = Items.getItemSprite(sl.id, false);
    var sy = sl.scaleY || 1;
    var sx = 1 / Math.max(0.75, sy);
    var sz = 46 * sl.scale;
    ctx.save();
    ctx.translate(sl.displayX, state.slotBarY + state.slotBarH - 4);
    ctx.scale(sx, sy);
    ctx.drawImage(slSp, -sz / 2, -sz + 2, sz, sz);
    ctx.restore();
  }

  for (var ei = 0; ei < state.slotExplosions.length; ei++) {
    var ex = state.slotExplosions[ei];
    var exSp = Items.getItemSprite(ex.id, false);
    var esz = 54 * (1 - ex.t / 0.28);
    ctx.drawImage(exSp, ex.x - esz / 2, state.slotBarY + state.slotBarH / 2 - esz / 2, esz, esz);
  }

  for (var fi = 0; fi < state.flyingItems.length; fi++) {
    var fl = state.flyingItems[fi];
    var u = Math.min(1, fl.p);
    var fx = fl.sx + (fl.tx - fl.sx) * u;
    var fy = fl.sy + (fl.ty - fl.sy) * u - Math.sin(u * Math.PI) * 52;
    var fSp = Items.getItemSprite(fl.id, false);
    ctx.drawImage(fSp, fx - 26, fy - 26, 52, 52);
  }

  // 底部四大限次 IAA 道具栏
  var boostY = sys.height - sys.safeBottom - 60;
  var boostW = (sys.width - pad * 2 - 18) / 4;
  var vTag = save.vouchers > 0 ? '🎟️免广' : '🎬免费';
  var boosters = [
    { id: 'b_out', icon: '📤', name: '移出×' + state.boosterUses.moveOut, rem: state.boosterUses.moveOut, tag: state.boosterUses.moveOut > 0 ? vTag : '用完', fn: useBoosterMoveOut },
    { id: 'b_auto', icon: '🪄', name: '凑三×' + state.boosterUses.autoMatch, rem: state.boosterUses.autoMatch, tag: state.boosterUses.autoMatch > 0 ? vTag : '用完', fn: useBoosterAutoMatch },
    { id: 'b_toss', icon: '筐', name: '颠筐×' + state.boosterUses.superToss, rem: state.boosterUses.superToss, tag: state.boosterUses.superToss > 0 ? vTag : '用完', fn: useBoosterSuperToss },
    { id: 'b_share', icon: '📣', name: '炫耀战绩', rem: 1, tag: '本省海报', fn: shareProvinceBragCard }
  ];

  for (var bi = 0; bi < boosters.length; bi++) {
    var b = boosters[bi];
    var bx = pad + bi * (boostW + 6);
    roundRect(ctx, bx, boostY, boostW, 52, 12);
    ctx.fillStyle = b.rem > 0 ? '#fff5df' : '#e5d8c5';
    ctx.fill();
    ctx.lineWidth = 2;
    ctx.strokeStyle = b.rem > 0 ? '#c9803b' : '#b8a287';
    ctx.stroke();

    ctx.fillStyle = '#542a0f';
    ctx.font = '18px sans-serif';
    ctx.textAlign = 'center';
    ctx.fillText(b.icon, bx + boostW / 2, boostY + 20);
    ctx.font = 'bold 10.5px sans-serif';
    ctx.fillText(b.name, bx + boostW / 2, boostY + 40);

    roundRect(ctx, bx + boostW - 38, boostY - 5, 40, 14, 7);
    ctx.fillStyle = b.rem > 0 ? '#ff5840' : '#9c8b78';
    ctx.fill();
    ctx.fillStyle = '#fff';
    ctx.font = 'bold 8.5px sans-serif';
    ctx.fillText(b.tag, bx + boostW - 18, boostY + 2);

    regBtn(b.id, bx, boostY, boostW, 52, b.fn);
  }

  for (var pi = 0; pi < state.particles.length; pi++) {
    var pt = state.particles[pi];
    ctx.fillStyle = pt.color;
    ctx.beginPath();
    ctx.arc(pt.x, pt.y, 4.5, 0, Math.PI * 2);
    ctx.fill();
  }

  for (var fti = 0; fti < state.floatTexts.length; fti++) {
    var ft = state.floatTexts[fti];
    ctx.save();
    ctx.globalAlpha = Math.max(0, 1 - ft.life / ft.max);
    ctx.font = 'bold ' + ft.size + 'px sans-serif';
    ctx.textAlign = 'center';
    ctx.lineWidth = 3;
    ctx.strokeStyle = '#ffffff';
    ctx.strokeText(ft.text, ft.x, ft.y);
    ctx.fillStyle = ft.color;
    ctx.fillText(ft.text, ft.x, ft.y);
    ctx.restore();
  }
}

// ==================== 小卖部经营 / 街坊订单 / 营业通行证全屏面板 ====================
function renderShopScene() {
  var pad = 12;
  var topY = Math.max(sys.safeTop + 4, sys.capsuleBottom - 30);

  drawPillButton('shop_back', pad, topY, 54, 30, '#fffaf0', '#c9823f', '‹ 返回', '#4a240b', 11.5, function () {
    Adapter.AudioFX.click();
    state.scene = state.playing ? 'game' : 'home';
  });

  drawPillButton(
    'tab_fac', pad + 58, topY, 68, 30,
    state.shopTab === 'facilities' ? '#e63c28' : '#f3dfc3', '#b86e0b',
    '🏪装修', state.shopTab === 'facilities' ? '#fff' : '#6e3d18', 11.5,
    function () { Adapter.AudioFX.click(); state.shopTab = 'facilities'; state.shopScrollY = 0; }
  );

  drawPillButton(
    'tab_ord', pad + 130, topY, 68, 30,
    state.shopTab === 'orders' ? '#e63c28' : '#f3dfc3', '#b86e0b',
    '🧾订单', state.shopTab === 'orders' ? '#fff' : '#6e3d18', 11.5,
    function () { Adapter.AudioFX.click(); state.shopTab = 'orders'; state.shopScrollY = 0; }
  );

  drawPillButton(
    'tab_pass', pad + 202, topY, 68, 30,
    state.shopTab === 'pass' ? '#e63c28' : '#f3dfc3', '#b86e0b',
    '🎟️通行', state.shopTab === 'pass' ? '#fff' : '#6e3d18', 11.5,
    function () { Adapter.AudioFX.click(); state.shopTab = 'pass'; state.shopScrollY = 0; }
  );

  var walletY = topY + 38;
  roundRect(ctx, pad, walletY, sys.width - pad * 2, 64, 14);
  ctx.fillStyle = '#59240b';
  ctx.fill();

  ctx.fillStyle = '#ffe066';
  ctx.font = 'bold 13px sans-serif';
  ctx.textAlign = 'left';
  ctx.fillText(
    '🪙 怀旧币: ' + save.coins + '   ⚡ 产币: +' + getPassiveRatePerMin() + '/分   🎟️ 免广券: ' + save.vouchers,
    pad + 12,
    walletY + 20
  );

  var offCoins = Math.floor(save.offlineBank || 0);
  ctx.fillStyle = '#ffd8a8';
  ctx.font = '12px sans-serif';
  ctx.fillText('💰 营业存钱罐待领: ' + offCoins + ' 🪙', pad + 12, walletY + 46);

  drawPillButton('claim_off_1x', sys.width - pad - 138, walletY + 32, 56, 24, '#ffd43b', null, '领取', '#4a2003', 11, function () {
    var amt = Math.floor(save.offlineBank || 0);
    if (amt <= 0) { showToast('添置店铺设施后每分钟自动产币！'); return; }
    save.offlineBank -= amt;
    save.coins += amt;
    persistSave();
    Adapter.AudioFX.coin();
    showToast('💰 已领取 +' + amt + ' 🪙 怀旧币！');
  });

  drawPillButton('claim_off_2x', sys.width - pad - 76, walletY + 32, 66, 24, '#2f9e44', null, '🎬双倍领', '#fff', 11, function () {
    var amt = Math.floor(save.offlineBank || 0);
    if (amt <= 0) { showToast('存钱罐正在积累中~'); return; }
    requestRewardAction('存钱罐双倍收益', false, function () {
      save.offlineBank = Math.max(0, save.offlineBank - amt);
      save.coins += amt * 2;
      persistSave();
      showToast('🎉 双倍营业额到账 +' + amt * 2 + ' 🪙！');
    });
  });

  var listTop = walletY + 72;
  var listBottom = sys.height - sys.safeBottom - 10;
  var listH = listBottom - listTop;

  ctx.save();
  ctx.beginPath();
  ctx.rect(0, listTop, sys.width, listH);
  ctx.clip();

  if (state.shopTab === 'facilities') {
    var cardH = 68;
    var gap = 8;
    var maxScroll = Math.max(0, Items.SHOP_FACILITIES.length * (cardH + gap) - listH + 12);
    state.shopScrollY = Math.max(0, Math.min(maxScroll, state.shopScrollY));

    for (var i = 0; i < Items.SHOP_FACILITIES.length; i++) {
      (function (fac, idx) {
        var cy = listTop + idx * (cardH + gap) - state.shopScrollY;
        if (cy + cardH < listTop || cy > listBottom) return;

        var lv = getFacLv(fac.id);
        var isMax = lv >= fac.maxLv;
        var cost = getFacCost(fac);

        roundRect(ctx, pad, cy, sys.width - pad * 2, cardH, 13);
        ctx.fillStyle = lv > 0 ? '#fff6dc' : '#fffdf8';
        ctx.fill();
        ctx.lineWidth = 1.8;
        ctx.strokeStyle = lv > 0 ? '#d4882a' : '#dfb37c';
        ctx.stroke();

        ctx.font = '24px sans-serif';
        ctx.textAlign = 'center';
        ctx.fillText(fac.icon, pad + 26, cy + 28);
        ctx.fillStyle = '#8a4412';
        ctx.font = 'bold 10px sans-serif';
        ctx.fillText('Lv.' + lv + '/' + fac.maxLv, pad + 26, cy + 50);

        ctx.textAlign = 'left';
        ctx.fillStyle = '#4a2208';
        ctx.font = 'bold 13px sans-serif';
        var nextR = fac.incomePerMin[Math.min(fac.maxLv, lv + 1)];
        ctx.fillText(fac.order + '. ' + fac.name + ' (+' + (lv > 0 ? fac.incomePerMin[lv] : nextR) + '/分)', pad + 52, cy + 22);

        ctx.fillStyle = '#c93b18';
        ctx.font = 'bold 11px sans-serif';
        ctx.fillText('✨ ' + fac.perkText, pad + 52, cy + 44);

        var btnX = sys.width - pad - 78;
        var btnY = cy + 14;
        if (btnY >= listTop - 6 && btnY + 40 <= listBottom + 6) {
          drawPillButton(
            'upg_' + fac.id, btnX, btnY, 70, 40,
            isMax ? '#ffd43b' : (save.coins >= cost ? '#e63c28' : '#e5d0b5'), null,
            isMax ? '已满级' : '🪙' + cost,
            isMax ? '#4a2100' : (save.coins >= cost ? '#fff' : '#7d5b38'), 11,
            function () {
              if (isMax) return;
              if (save.coins < cost) {
                Adapter.AudioFX.blocked();
                showToast('怀旧币不足，去理货三消进货或完成订单吧！');
                return;
              }
              save.coins -= cost;
              save.facilities[fac.id] = lv + 1;
              persistSave();
              Adapter.AudioFX.coin();
              showToast('🎉 升级成功：【' + fac.name + ' Lv.' + (lv + 1) + '】！');
            }
          );
        }
      })(Items.SHOP_FACILITIES[i], i);
    }
  } else if (state.shopTab === 'orders') {
    var oCardH = 74;
    var oGap = 8;
    var activeOrders = Core.getActiveOrders(save.completedOrders);
    var tracked = getActiveTrackedOrder();
    var oList = activeOrders.concat(Core.CUSTOMER_ORDERS.slice(0, 8));
    var seenOrd = {};
    var uniqueOrders = [];
    for (var uo = 0; uo < oList.length; uo++) {
      if (!seenOrd[oList[uo].id]) { seenOrd[oList[uo].id] = true; uniqueOrders.push(oList[uo]); }
    }
    var maxOScroll = Math.max(0, uniqueOrders.length * (oCardH + oGap) - listH + 12);
    state.shopScrollY = Math.max(0, Math.min(maxOScroll, state.shopScrollY));

    for (var oi = 0; oi < uniqueOrders.length; oi++) {
      (function (ord, idx) {
        var cy = listTop + idx * (oCardH + oGap) - state.shopScrollY;
        if (cy + oCardH < listTop || cy > listBottom) return;
        var isTracked = ord.id === tracked.id;
        var isDone = save.completedOrders.indexOf(ord.id) !== -1;

        roundRect(ctx, pad, cy, sys.width - pad * 2, oCardH, 13);
        ctx.fillStyle = isTracked ? '#fff3cf' : (isDone ? '#f1f8ef' : '#fffdf8');
        ctx.fill();
        ctx.lineWidth = 1.8;
        ctx.strokeStyle = isTracked ? '#e67e22' : '#dfb37c';
        ctx.stroke();

        ctx.font = 'bold 13px sans-serif';
        ctx.fillStyle = '#4a2208';
        ctx.textAlign = 'left';
        ctx.fillText(ord.avatar + ' ' + ord.customerName + ' · ' + ord.roleTag, pad + 10, cy + 20);

        ctx.font = '11px sans-serif';
        ctx.fillStyle = '#78441c';
        var st = ord.story.length > 24 ? ord.story.slice(0, 24) + '...' : ord.story;
        ctx.fillText('“' + st + '”', pad + 10, cy + 40);

        var reqStr = [];
        for (var r = 0; r < ord.requests.length; r++) {
          var rq = ord.requests[r];
          var m = Items.ITEM_MAP[rq.itemId];
          var prog = isDone ? rq.triplets : Math.min(rq.triplets, getOrderProg(ord.id, rq.itemId));
          reqStr.push((m ? m.shortTag : rq.itemId) + prog + '/' + rq.triplets);
        }
        ctx.font = 'bold 10.5px sans-serif';
        ctx.fillStyle = '#c94c14';
        ctx.fillText(reqStr.join(' · ') + '  奖+' + ord.rewardCoins + '🪙', pad + 10, cy + 60);

        if (cy >= listTop - 6 && cy + oCardH <= listBottom + 6) {
          drawPillButton(
            'trk_' + ord.id, sys.width - pad - 72, cy + 20, 64, 30,
            isDone ? '#d3f9d8' : (isTracked ? '#2f9e44' : '#ff922b'), null,
            isDone ? '已完成' : (isTracked ? '追踪中' : '接单'),
            isDone ? '#1b6b2b' : '#ffffff', 10.5,
            function () {
              if (isDone) return;
              save.trackedOrderId = ord.id;
              persistSave();
              showToast('已优先追踪【' + ord.customerName + '】订单！');
            }
          );
        }
      })(uniqueOrders[oi], oi);
    }
  } else {
    var headH = 44;
    roundRect(ctx, pad, listTop, sys.width - pad * 2, headH, 11);
    ctx.fillStyle = '#ffe8bd';
    ctx.fill();
    ctx.fillStyle = '#5c2808';
    ctx.font = 'bold 12px sans-serif';
    ctx.textAlign = 'left';
    ctx.fillText('累计消除 ' + save.totalTriplets + ' 组 · 当前 Lv.' + getPassCurrentLv() + '/15', pad + 10, listTop + 22);

    drawPillButton(
      'unlock_gold_pass', sys.width - pad - 118, listTop + 8, 110, 28,
      save.passGold ? '#ffd43b' : '#2f9e44', null,
      save.passGold ? '👑黄金轨已开' : '🎬解锁黄金轨',
      save.passGold ? '#4a2000' : '#fff', 11,
      function () {
        if (save.passGold) return;
        requestRewardAction('解锁黄金通行证', false, function () {
          save.passGold = true;
          persistSave();
          showToast('👑 黄金通行证已永久激活！');
        });
      }
    );

    var tierStart = listTop + headH + 6;
    var tierH = listH - headH - 6;
    var rowH = 44;
    var maxPassScroll = Math.max(0, Items.SEASON_PASS_TIERS.length * (rowH + 6) - tierH + 10);
    state.shopScrollY = Math.max(0, Math.min(maxPassScroll, state.shopScrollY));

    ctx.save();
    ctx.beginPath();
    ctx.rect(0, tierStart, sys.width, tierH);
    ctx.clip();

    for (var p = 0; p < Items.SEASON_PASS_TIERS.length; p++) {
      (function (tier, pIdx) {
        var ry = tierStart + pIdx * (rowH + 6) - state.shopScrollY;
        if (ry + rowH < tierStart || ry > listBottom) return;

        var reached = save.totalTriplets >= tier.need;
        var fClaimed = !!save.passFreeClaimed[tier.lv];
        var gClaimed = !!save.passGoldClaimed[tier.lv];

        roundRect(ctx, pad, ry, sys.width - pad * 2, rowH, 10);
        ctx.fillStyle = reached ? '#fff4d6' : '#fffaf2';
        ctx.fill();
        ctx.strokeStyle = reached ? '#df9a28' : '#e2c59e';
        ctx.lineWidth = 1.4;
        ctx.stroke();

        ctx.fillStyle = '#5c2d0e';
        ctx.font = 'bold 11px sans-serif';
        ctx.textAlign = 'left';
        ctx.fillText('Lv.' + tier.lv + ' (' + tier.need + '组)', pad + 8, ry + 22);

        var fTxt = fClaimed ? '免费已领' : (reached ? '领 ' + tier.freeLabel : tier.freeLabel);
        if (ry >= tierStart - 4 && ry + rowH <= listBottom + 4) {
          drawPillButton(
            'pf_' + tier.lv, pad + 86, ry + 8, 106, 28,
            fClaimed ? '#e9dac4' : (reached ? '#2f9e44' : '#f3e5d0'), null,
            fTxt, fClaimed ? '#8c6947' : (reached ? '#fff' : '#8c6947'), 10.5,
            function () {
              if (fClaimed || !reached) return;
              save.passFreeClaimed[tier.lv] = true;
              save.coins += tier.freeCoins;
              persistSave();
              Adapter.AudioFX.coin();
              showToast('🎁 领取 Lv.' + tier.lv + ' 免费轨：+' + tier.freeCoins + '🪙');
            }
          );

          var gTxt = gClaimed ? '黄金已领' : (reached ? '👑' + tier.goldLabel : tier.goldLabel);
          drawPillButton(
            'pg_' + tier.lv, pad + 198, ry + 8, sys.width - pad * 2 - 204, 28,
            gClaimed ? '#e9dac4' : (reached ? '#f59f00' : '#f8eedb'), null,
            gTxt, gClaimed ? '#8c6947' : '#3b1a00', 10,
            function () {
              if (gClaimed || !reached) return;
              if (!save.passGold) {
                requestRewardAction('解锁黄金通行证', false, function () { save.passGold = true; persistSave(); });
                return;
              }
              save.passGoldClaimed[tier.lv] = true;
              save.coins += tier.goldCoins;
              save.vouchers += tier.goldVoucher;
              persistSave();
              Adapter.AudioFX.coin();
              showToast('👑 领取黄金大奖：+' + tier.goldCoins + '🪙 +' + tier.goldVoucher + '免广券！');
            }
          );
        }
      })(Items.SEASON_PASS_TIERS[p], p);
    }
    ctx.restore();
  }

  ctx.restore();
}

// ==================== 模态弹窗渲染 ====================
function renderModalOverlay(timeSec, dt) {
  if (!state.modal) return;

  ctx.fillStyle = 'rgba(28, 14, 5, 0.75)';
  ctx.fillRect(0, 0, sys.width, sys.height);

  var mw = sys.width - 36;
  var mx = 18;

  if (state.modal === 'province') {
    var mh = 340;
    var my = (sys.height - mh) / 2;
    roundRect(ctx, mx, my, mw, mh, 20);
    ctx.fillStyle = '#fffaf0';
    ctx.fill();
    ctx.strokeStyle = '#d48c46';
    ctx.lineWidth = 3;
    ctx.stroke();

    ctx.fillStyle = '#55260b';
    ctx.font = 'bold 16px sans-serif';
    ctx.textAlign = 'center';
    ctx.fillText('🚩 选择你的家乡小卖部战队', sys.width / 2, my + 28);

    var cols = 3;
    var cellW = (mw - 36) / cols;
    for (var i = 0; i < Items.PROVINCES_DB.length; i++) {
      (function (prov, idx) {
        var r = Math.floor(idx / cols);
        var c = idx % cols;
        var bx = mx + 12 + c * (cellW + 6);
        var by = my + 52 + r * 52;
        var sel = prov.id === save.provinceId;
        drawPillButton(
          'pick_p_' + prov.id, bx, by, cellW, 42,
          sel ? '#ffc947' : '#fff2dc', '#d49655', prov.name, '#4d2408', 12,
          function () {
            Adapter.AudioFX.click();
            save.provinceId = prov.id;
            persistSave();
            state.modal = null;
            showToast('🚩 已代表【' + prov.name + '】出战！');
          }
        );
      })(Items.PROVINCES_DB[i], i);
    }

    drawPillButton('close_prov', sys.width / 2 - 45, my + mh - 42, 90, 30, '#e9dac4', null, '关闭', '#5c3010', 12, function () {
      state.modal = null;
    });
    return;
  }

  if (state.modal === 'revive') {
    var canRevive = state.boosterUses.revive > 0;
    var rh = canRevive ? 290 : 210;
    var ry = (sys.height - rh) / 2;
    roundRect(ctx, mx, ry, mw, rh, 20);
    ctx.fillStyle = '#fffaf0';
    ctx.fill();
    ctx.strokeStyle = '#e03131';
    ctx.lineWidth = 3;
    ctx.stroke();

    ctx.fillStyle = '#c92a1d';
    ctx.font = 'bold 17px sans-serif';
    ctx.textAlign = 'center';
    ctx.fillText(
      state.reviveReason === 'timeout' ? '⏱️ 本关倒计时结束！' : '😱 7 个收集槽位已满！',
      sys.width / 2, ry + 34
    );

    ctx.fillStyle = '#6e3d18';
    ctx.font = '13px sans-serif';
    ctx.fillText(
      canRevive ? '每关限 1 次急救机会，别让好货溜走！' : '本关唯一 1 次复活机会已用完，重整货筐再来！',
      sys.width / 2, ry + 64
    );

    if (canRevive) {
      drawPillButton(
        'rev_ad', mx + 18, ry + 92, mw - 36, 46, '#2f9e44', '#1b662a',
        state.reviveReason === 'timeout' ? '🎬 看视频续命（+35 秒）' : '🎬 看视频复活（腾出 3 格）',
        '#ffffff', 14,
        function () {
          requestRewardAction('急救复活', true, function () {
            executeReviveAction();
          });
        }
      );
    }

    var subBtnY = canRevive ? ry + 154 : ry + 128;
    drawPillButton('rev_retry', mx + 24, subBtnY, (mw - 60) / 2, 34, '#f3dfc3', null, '重新开始', '#6e3d18', 12, function () {
      startLevel(state.activeLv, true);
    });

    drawPillButton('rev_home', mx + 36 + (mw - 60) / 2, subBtnY, (mw - 60) / 2, 34, '#f3dfc3', null, '返回首页', '#6e3d18', 12, function () {
      state.modal = null;
      state.scene = 'home';
    });
    return;
  }

  if (state.modal === 'win') {
    for (var ci = 0; ci < state.confetti.length; ci++) {
      var cf = state.confetti[ci];
      cf.x += cf.vx * dt;
      cf.y += cf.vy * dt;
      if (cf.y > sys.height) cf.y = -10;
      ctx.fillStyle = cf.color;
      ctx.fillRect(cf.x, cf.y, 7, 5);
    }

    var wh = 390;
    var wy = (sys.height - wh) / 2;
    roundRect(ctx, mx, wy, mw, wh, 22);
    ctx.fillStyle = '#fffaf0';
    ctx.fill();
    ctx.strokeStyle = '#f59f00';
    ctx.lineWidth = 3;
    ctx.stroke();

    ctx.fillStyle = '#d93829';
    ctx.font = 'bold 18px sans-serif';
    ctx.textAlign = 'center';
    ctx.fillText('🎉 货筐清仓大吉！理货成功！ 🎉', sys.width / 2, wy + 28);

    ctx.fillStyle = '#f59f00';
    ctx.font = 'bold 24px sans-serif';
    var starStr = '';
    for (var st = 0; st < 3; st++) starStr += st < state.winStars ? '★' : '☆';
    ctx.fillText(starStr, sys.width / 2, wy + 56);

    ctx.fillStyle = '#7a441d';
    ctx.font = '11px sans-serif';
    ctx.fillText('剩 ' + Math.ceil(state.timeLeft) + 's · #' + state.levelSeed, sys.width / 2, wy + 75);

    Items.drawMascotGoose(ctx, sys.width / 2, wy + 122, 34, timeSec * 1.3, 0.5);

    var ranks = computeRankings();
    var mine = ranks[0];
    for (var k = 0; k < ranks.length; k++) {
      if (ranks[k].isMine) { mine = ranks[k]; break; }
    }

    roundRect(ctx, mx + 16, wy + 160, mw - 32, 54, 12);
    ctx.fillStyle = '#fff0c2';
    ctx.fill();
    ctx.fillStyle = '#5c2808';
    ctx.font = 'bold 12.5px sans-serif';
    ctx.fillText('🚩 ' + mine.name + ' 人气 +1 🏪 · 全国第 #' + mine.rank + ' (' + mine.score + ')', sys.width / 2, wy + 180);
    ctx.fillStyle = '#c93b18';
    ctx.font = 'bold 12px sans-serif';
    ctx.fillText('🏪 进货+' + state.runTriplets + '组 · 赚取+' + state.runCoins + '🪙', sys.width / 2, wy + 200);

    drawPillButton('win_next', mx + 16, wy + 224, mw - 32, 48, '#e63c28', '#961d0e', '🧺 挑战第 ' + save.level + ' 关', '#fff', 15, function () {
      Adapter.AudioFX.click();
      startLevel(save.level, false);
    });

    drawPillButton('win_shop', mx + 16, wy + 280, mw - 32, 42, '#ffd43b', '#b86e00', '🏪 经营小卖部 / 订单（' + save.coins + ' 🪙）', '#4a2003', 13, function () {
      Adapter.AudioFX.click();
      state.modal = null;
      state.scene = 'shop';
      state.shopScrollY = 0;
    });

    drawPillButton('win_share', mx + 16, wy + 332, (mw - 42) / 2, 36, '#2f9e44', null, '📣 炫耀本省战绩', '#fff', 12, function () {
      Adapter.shareForProvinceRevive({ provinceName: mine.name, rank: mine.rank, score: mine.score, mode: 'win' });
    });

    drawPillButton('win_home', mx + 26 + (mw - 42) / 2, wy + 332, (mw - 42) / 2, 36, '#f3dfc3', null, '返回首页', '#5c3010', 12, function () {
      state.modal = null;
      state.scene = 'home';
    });
    return;
  }

  if (state.modal === 'simAd') {
    var elapsed = Date.now() - state.simAdStartMs;
    var remainSec = Math.max(1, Math.ceil((3000 - elapsed) / 1000));
    var pct = Math.min(1, elapsed / 3000);

    var ah = 210;
    var ay = (sys.height - ah) / 2;
    roundRect(ctx, mx + 10, ay, mw - 20, ah, 20);
    ctx.fillStyle = '#3d2414';
    ctx.fill();
    ctx.strokeStyle = '#ffbe2e';
    ctx.lineWidth = 3;
    ctx.stroke();

    ctx.fillStyle = '#ffe066';
    ctx.font = 'bold 13px sans-serif';
    ctx.textAlign = 'center';
    ctx.fillText('📺 童年小卖部剧场 · ' + remainSec + '秒后发奖', sys.width / 2, ay + 30);

    ctx.fillStyle = '#ffffff';
    ctx.font = 'bold 16px sans-serif';
    ctx.fillText('🍜 香脆干脆面 · 收集趣味闪卡！', sys.width / 2, ay + 84);
    ctx.fillStyle = '#ffd8a8';
    ctx.font = '12px sans-serif';
    ctx.fillText('正在发放奖励：【' + state.simAdTitle + '】', sys.width / 2, ay + 114);

    roundRect(ctx, mx + 34, ay + 146, mw - 68, 12, 6);
    ctx.fillStyle = 'rgba(255,255,255,0.2)';
    ctx.fill();
    roundRect(ctx, mx + 34, ay + 146, Math.max(12, (mw - 68) * pct), 12, 6);
    ctx.fillStyle = '#51cf66';
    ctx.fill();
  }
}

function renderToast() {
  if (!state.toastMsg || Date.now() > state.toastUntil) return;
  ctx.save();
  ctx.font = 'bold 12px sans-serif';
  var tw = Math.min(sys.width - 28, ctx.measureText(state.toastMsg).width + 28);
  var tx = (sys.width - tw) / 2;
  // 贴颠筐栏上方，彻底避开顶部街坊订单栏与颠筐按钮
  var ty = Math.max(state.orderBarY + 46, state.stagingY - 72);
  roundRect(ctx, tx, ty, tw, 32, 16);
  ctx.fillStyle = 'rgba(48, 22, 6, 0.92)';
  ctx.fill();
  ctx.strokeStyle = '#f0b467';
  ctx.lineWidth = 1.5;
  ctx.stroke();
  ctx.fillStyle = '#fff8eb';
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText(state.toastMsg, sys.width / 2, ty + 16);
  ctx.restore();
}

// ==================== 触摸交互分发 ====================
var touch = {
  down: false,
  startX: 0,
  startY: 0,
  lastX: 0,
  lastY: 0,
  moved: false,
  pressedPileItem: null,
  buriedHintItem: null
};

function hitTestPile(px, py) {
  var uncovered = null;
  var buried = null;
  for (var i = state.pileItems.length - 1; i >= 0; i--) {
    var it = state.pileItems[i];
    var asp = (Items.ITEM_ASPECT && Items.ITEM_ASPECT[it.id]) || [1, 1];
    var rawDx = px - it.x;
    var rawDy = py - (it.y - it.hopZ * 0.34);
    var cosA = Math.cos(-it.angle);
    var sinA = Math.sin(-it.angle);
    var ldx = rawDx * cosA - rawDy * sinA;
    var ldy = rawDx * sinA + rawDy * cosA;
    var rx = it.r * 1.08 * asp[0];
    var ry = it.r * 1.08 * asp[1];
    if ((ldx * ldx) / (rx * rx) + (ldy * ldy) / (ry * ry) <= 1) {
      if (!it.isBuried) { uncovered = it; break; }
      else if (!buried) buried = it;
    }
  }
  return { uncovered: uncovered, buried: buried };
}

function stirPileWithFinger(px, py, vx, vy) {
  var spd = Math.sqrt(vx * vx + vy * vy);
  if (spd < 1.2) return;
  var stirR = Math.max(56, state.basketR * 0.42);
  var stirR2 = stirR * stirR;
  var hitAny = false;

  for (var i = 0; i < state.pileItems.length; i++) {
    var it = state.pileItems[i];
    var dx = it.x - px;
    var dy = it.y - py;
    var d2 = dx * dx + dy * dy;
    if (d2 < stirR2) {
      var d = Math.max(8, Math.sqrt(d2));
      var fall = 1 - d / stirR;
      var factor = it.isBuried ? 0.28 : 1.05;
      it.vx += (vx * 9.2 * factor + (dx / d) * 140 * fall * factor) * fall;
      it.vy += (vy * 9.2 * factor + (dy / d) * 140 * fall * factor) * fall;
      if (!it.isBuried && it.hopZ < 10) it.vz = Math.max(it.vz, 70 * fall);
      hitAny = true;
    }
  }
  if (hitAny) {
    Adapter.AudioFX.rummage(Math.min(1, spd / 22));
    recomputeOcclusion();
  }
}

Adapter.bindTouchEvents({
  onStart: function (pt) {
    touch.down = true;
    touch.startX = pt.x;
    touch.startY = pt.y;
    touch.lastX = pt.x;
    touch.lastY = pt.y;
    touch.moved = false;
    touch.pressedPileItem = null;
    touch.buriedHintItem = null;

    if (state.scene === 'game' && state.playing && !state.modal) {
      var hit = hitTestPile(pt.x, pt.y);
      touch.pressedPileItem = hit.uncovered;
      touch.buriedHintItem = hit.buried;
      if (touch.pressedPileItem) touch.pressedPileItem.pressScale = 0.88;
    }
  },
  onMove: function (pt) {
    if (!touch.down) return;
    var dx = pt.x - touch.startX;
    var dy = pt.y - touch.startY;
    if (!touch.moved && (dx * dx + dy * dy) > 81) {
      touch.moved = true;
      if (touch.pressedPileItem) {
        touch.pressedPileItem.pressScale = 1;
        touch.pressedPileItem = null;
      }
    }

    var stepX = pt.x - touch.lastX;
    var stepY = pt.y - touch.lastY;

    if (touch.moved) {
      if (state.scene === 'shop' && !state.modal) {
        state.shopScrollY -= stepY;
      } else if (state.scene === 'game' && state.playing && !state.modal) {
        state.fingerTrail.push({ x: pt.x, y: pt.y, life: 0 });
        if (state.fingerTrail.length > 15) state.fingerTrail.shift();
        stirPileWithFinger(pt.x, pt.y, stepX, stepY);
      }
    }

    touch.lastX = pt.x;
    touch.lastY = pt.y;
  },
  onEnd: function (pt) {
    if (!touch.down) return;
    touch.down = false;
    var ex = pt ? pt.x : touch.lastX;
    var ey = pt ? pt.y : touch.lastY;

    if (!touch.moved) {
      if (ComplianceGate.handleOverlayTouch(ex, ey)) return;
      for (var i = uiButtons.length - 1; i >= 0; i--) {
        var b = uiButtons[i];
        if (ex >= b.x && ex <= b.x + b.w && ey >= b.y && ey <= b.y + b.h) {
          if (typeof b.fn === 'function') b.fn();
          return;
        }
      }

      if (state.scene === 'game' && state.playing && !state.modal) {
        if (touch.pressedPileItem && state.pileItems.indexOf(touch.pressedPileItem) !== -1 && !touch.pressedPileItem.isBuried) {
          touch.pressedPileItem.pressScale = 1;
          if (!canAcceptSlot(touch.pressedPileItem.id)) {
            Adapter.AudioFX.blocked();
            showToast('槽位将满！可用「移出三格」或凑三消~');
          } else {
            var it = touch.pressedPileItem;
            state.pileItems.splice(state.pileItems.indexOf(it), 1);
            recomputeOcclusion();
            Adapter.AudioFX.pick();
            if (it.id === 'goose_boss') Adapter.AudioFX.honk(false);
            launchToSlot(it.id, it.x, it.y, it.r);
          }
        } else if (touch.buriedHintItem) {
          touch.buriedHintItem.wiggle = 0.32;
          Adapter.AudioFX.blocked();
          spawnFloat(touch.buriedHintItem.x, touch.buriedHintItem.y - 16, '👆 按住划拉拨开上层~', '#b84318', 12);
        }
      }
    }
  }
});

var reqAnim = (typeof requestAnimationFrame !== 'undefined')
  ? requestAnimationFrame
  : function (cb) { return setTimeout(function () { cb(Date.now()); }, 16); };

var lastTs = 0;
function loop(ts) {
  var now = ts || Date.now();
  if (!lastTs) lastTs = now;
  var dt = Math.min(0.05, Math.max(0.001, (now - lastTs) / 1000));
  lastTs = now;
  var timeSec = now / 1000;

  update(dt);

  uiButtons.length = 0;
  ctx.save();
  ctx.scale(sys.dpr, sys.dpr);

  renderBackground();
  if (state.scene === 'home') renderHomeScene(timeSec);
  else if (state.scene === 'game') renderGameScene();
  else if (state.scene === 'shop') renderShopScene();

  renderModalOverlay(timeSec, dt);
  renderToast();
  ComplianceGate.drawOverlay(ctx, sys.width, sys.height, {
    x: 8,
    y: Math.max(4, sys.safeTop - 22)
  });

  ctx.restore();
  reqAnim(loop);
}

function startMainGame() {
  ComplianceGate.initSidebarAndComplianceOverlay({
    gameId: 'fanfan_market',
    gameTitle: '翻翻小卖部',
    onClaimSidebarGift: function () {
      save.coins = (save.coins || 0) + 60;
      persistSave();
      showToast('🎁 侧边栏礼：零花钱 +60', 2200);
    }
  });
  reqAnim(loop);
}

module.exports = {
  startMainGame: startMainGame
};
