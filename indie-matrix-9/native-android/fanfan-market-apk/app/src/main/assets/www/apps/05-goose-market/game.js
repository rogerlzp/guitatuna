/* global window, document, requestAnimationFrame */
(function () {
  'use strict';

  var Core = window.MarketCore;
  var Items = window.GooseItems;
  var AudioSys = window.GooseAudio;

  // ==================== LocalStorage 键名（统一 im9_05_ 前缀） ====================
  var LS_KEYS = {
    LEVEL: 'im9_05_level',
    LEVEL_STARS: 'im9_05_level_stars',
    THEME: 'im9_05_theme',
    PROVINCE: 'im9_05_province',
    PROV_CONTRIB: 'im9_05_prov_contrib',
    PROV_DATE: 'im9_05_prov_date',
    DEX: 'im9_05_dex',
    SKINS: 'im9_05_skins',
    EQUIPPED_SKIN: 'im9_05_equipped_skin',
    TOTAL_CLEARS: 'im9_05_total_clears',
    COINS: 'im9_05_coins',
    VOUCHERS: 'im9_05_vouchers',
    FACILITIES: 'im9_05_facilities',
    OFFLINE_BANK: 'im9_05_offline_bank',
    LAST_TICK_TS: 'im9_05_last_tick_ts',
    TOTAL_TRIPLETS: 'im9_05_total_triplets',
    PASS_GOLD: 'im9_05_pass_gold',
    PASS_CLAIMED_FREE: 'im9_05_pass_claimed_free',
    PASS_CLAIMED_GOLD: 'im9_05_pass_claimed_gold',
    ORDERS_COMPLETED: 'im9_05_orders_completed',
    ORDER_PROGRESS: 'im9_05_order_progress',
    TRACKED_ORDER: 'im9_05_tracked_order',
    CLOUD_LB_CACHE: 'im9_05_cloud_lb_cache',
    CLOUD_PENDING: 'im9_05_cloud_pending'
  };

  function lsGet(key, fallback) {
    try {
      var raw = window.localStorage.getItem(key);
      return raw !== null ? raw : fallback;
    } catch (e) {
      return fallback;
    }
  }

  function lsSet(key, val) {
    try {
      window.localStorage.setItem(key, String(val));
    } catch (e) {}
  }

  function lsGetJSON(key, fallback) {
    try {
      var raw = window.localStorage.getItem(key);
      if (!raw) return fallback;
      return JSON.parse(raw);
    } catch (e) {
      return fallback;
    }
  }

  function lsSetJSON(key, obj) {
    try {
      window.localStorage.setItem(key, JSON.stringify(obj));
    } catch (e) {}
  }

  function getTodayKey() {
    var d = new Date();
    var m = String(d.getMonth() + 1).padStart(2, '0');
    var day = String(d.getDate()).padStart(2, '0');
    return d.getFullYear() + '-' + m + '-' + day;
  }

  function formatTimeSec(sec) {
    var s = Math.max(0, Math.ceil(sec));
    var mm = String(Math.floor(s / 60)).padStart(2, '0');
    var ss = String(s % 60).padStart(2, '0');
    return mm + ':' + ss;
  }

  // ==================== 全局存档与游戏状态 ====================
  var state = {
    screen: 'home', // 'home' | 'game'
    level: Math.max(1, parseInt(lsGet(LS_KEYS.LEVEL, '1'), 10) || 1),
    levelStars: lsGetJSON(LS_KEYS.LEVEL_STARS, {}),
    themeId: lsGet(LS_KEYS.THEME, 'school_shop'),
    provinceId: lsGet(LS_KEYS.PROVINCE, 'gd'),
    provContrib: {},
    unlockedDex: lsGetJSON(LS_KEYS.DEX, ['goose_boss', 'crispy_noodle', 'rabbit_candy']),
    unlockedSkins: lsGetJSON(LS_KEYS.SKINS, ['classic']),
    equippedSkin: lsGet(LS_KEYS.EQUIPPED_SKIN, 'classic'),
    totalClears: parseInt(lsGet(LS_KEYS.TOTAL_CLEARS, '0'), 10) || 0,
    selectedDexId: 'goose_boss',

    // 混合休闲局外经营：小卖部装修进货 + 街坊订单 + 营业通行证 + 云端排行
    coins: parseInt(lsGet(LS_KEYS.COINS, '60'), 10) || 0,
    adVouchers: parseInt(lsGet(LS_KEYS.VOUCHERS, '0'), 10) || 0,
    facilities: Object.assign(
      {
        candy_counter: 0,
        rocking_car: 0,
        popsicle_freezer: 0,
        arcade_cabinet: 0,
        neon_goose_sign: 0,
        video_parlor: 0
      },
      lsGetJSON(LS_KEYS.FACILITIES, {})
    ),
    offlineBank: parseFloat(lsGet(LS_KEYS.OFFLINE_BANK, '0')) || 0,
    lastBankSaveAt: Date.now(),
    totalTriplets: parseInt(lsGet(LS_KEYS.TOTAL_TRIPLETS, '0'), 10) || 0,
    passGoldUnlocked: lsGet(LS_KEYS.PASS_GOLD, '0') === '1',
    passClaimedFree: lsGetJSON(LS_KEYS.PASS_CLAIMED_FREE, {}),
    passClaimedGold: lsGetJSON(LS_KEYS.PASS_CLAIMED_GOLD, {}),
    completedOrders: lsGetJSON(LS_KEYS.ORDERS_COMPLETED, []),
    orderProgress: lsGetJSON(LS_KEYS.ORDER_PROGRESS, {}),
    trackedOrderId: lsGet(LS_KEYS.TRACKED_ORDER, ''),
    shopActiveTab: 'shop',
    cloudScores: lsGetJSON(LS_KEYS.CLOUD_LB_CACHE, {}),
    pendingCloudDeltas: lsGetJSON(LS_KEYS.CLOUD_PENDING, {}),
    cloudOnline: false,

    // 本局统计与挑战状态
    runTriplets: 0,
    runCoinsEarned: 0,
    runOrdersDone: 0,
    levelSeed: 'LV1',
    levelVariant: 0,
    timeLimit: 65,
    timeLeft: 65,
    revivesUsed: 0,
    reviveReason: 'full', // 'full' | 'timeout'
    freeShakesLeft: 3,
    maxFreeShakes: 3,
    shakeSeq: 0,
    boosterUses: {
      moveOut: 1,
      autoMatch: 1,
      superToss: 2,
      revive: 1
    },

    // 局内运行态
    playing: false,
    pausedForModal: false,
    pileItems: [],
    flyingItems: [],
    slotItems: [],
    slotExplosions: [],
    stagedItems: [],
    trayDipY: 0,
    trayDipVy: 0,
    longPressLabel: null,
    particles: [],
    floatTexts: [],
    fingerTrail: [],
    newUnlockedThisRun: [],

    combo: 0,
    lastMatchAt: 0,
    quickShakeCooldown: 0,
    basketOffsetX: 0,
    basketOffsetY: 0,
    basketVelX: 0,
    basketVelY: 0,
    mascotHonkTimer: 0,

    // 画布几何
    dpr: Math.min(window.devicePixelRatio || 1, 2),
    canvasW: 360,
    canvasH: 380,
    basketCx: 180,
    basketCy: 190,
    basketR: 152,
    slotW: 350,
    slotH: 52,

    confetti: []
  };

  (function initDailyProvinceData() {
    var today = getTodayKey();
    var savedDate = lsGet(LS_KEYS.PROV_DATE, '');
    if (savedDate !== today) {
      lsSet(LS_KEYS.PROV_DATE, today);
      lsSetJSON(LS_KEYS.PROV_CONTRIB, {});
      state.provContrib = {};
    } else {
      state.provContrib = lsGetJSON(LS_KEYS.PROV_CONTRIB, {}) || {};
    }
  })();

  // ==================== DOM 引用缓存 ====================
  var els = {};
  function cacheDom() {
    var ids = [
      'homeScreen', 'gameScreen', 'btnProvincePick', 'homeProvinceName', 'homeProvinceRank',
      'btnHomeSound', 'mascotCanvas', 'mascotSpeech', 'homeThemeList', 'rankOvertakeHint',
      'homeRankList', 'btnChangeProvince2', 'btnOpenDex', 'homeDexCount', 'btnOpenSkins',
      'homeSkinCount', 'btnStartGame', 'startBtnSub', 'btnReplayLv1',
      'btnBackHome', 'btnGameTheme', 'hudThemeText', 'hudLevelText', 'hudStarsPreview',
      'hudTimerText', 'hudRemainCount', 'hudSeedTag',
      'btnGameDex', 'btnGameSound', 'basketStage', 'gameCanvas', 'hudProvinceTag',
      'orderBanner', 'orderAvatar', 'orderCustomerName', 'orderStoryMini', 'orderReqsWrap', 'orderRewardTag',
      'comboBanner', 'btnQuickShake', 'shakeUsesText', 'shakeCdText',
      'stagingBar', 'stagingCountBadge', 'stagingSlotsGrid', 'stagingPlaceholder', 'stagingItems',
      'slotTrayWrap', 'slotCanvas',
      'boosterMoveOut', 'boosterAutoMatch', 'boosterSuperToss', 'boosterRevive',
      'boosterMoveOutCount', 'boosterAutoMatchCount', 'boosterSuperTossCount', 'boosterReviveCount',
      'provinceModal', 'provinceGrid', 'themeModal', 'modalThemeList',
      'dexModal', 'tabBtnDex', 'tabBtnSkins', 'dexTabPanel', 'skinsTabPanel',
      'dexDetailBox', 'dexGrid', 'skinsGrid',
      'reviveModal', 'reviveModalBadge', 'reviveModalTitle', 'reviveRemainDesc',
      'reviveModalTip', 'btnWatchReviveAd', 'reviveBtnMain', 'reviveBtnSub',
      'btnGiveUpRetry', 'btnGiveUpHome',
      'winModal', 'confettiCanvas', 'winStarsRow', 'winTimeMeta', 'winGooseCanvas',
      'winUnlockBox', 'winProvinceLabel', 'winOvertakeBanner', 'winMiniRankList',
      'btnNextLevel', 'nextLevelMainText', 'nextLevelSubText', 'btnWinHome',
      'adModal', 'adCountdownBadge', 'adRetroIcon', 'adTitle', 'adDesc',
      'adProgressBar', 'adRewardTip', 'toastBox',
      'btnHomeCoinPill', 'homeCoinCount', 'cloudStatusBadge',
      'btnOpenShopHome', 'homePassBadge', 'homeShopSub', 'homeShopActionTag', 'homeShopRedDot',
      'btnHudShop', 'hudCoinCount',
      'winShopLootBox', 'winCloudSyncTag', 'btnWinOpenShop', 'winShopCoinBadge',
      'shopModal', 'tabBtnShop', 'tabBtnOrders', 'ordersTabBadge', 'tabBtnPass', 'passTabDot',
      'shopCoinVal', 'shopRateVal', 'shopVoucherVal',
      'shopTabPanel', 'shopSceneCanvas', 'offlineClaimBar', 'offlinePendingVal',
      'btnClaimOffline', 'btnClaimOffline2x', 'shopStockStrip', 'shopFacilitiesList',
      'ordersTabPanel', 'ordersSummaryStrip', 'ordersList',
      'passTabPanel', 'passCurrentLv', 'passExpSub', 'btnUnlockGoldPass',
      'passExpFill', 'btnClaimAllPass', 'passTiersList'
    ];
    for (var i = 0; i < ids.length; i++) {
      els[ids[i]] = document.getElementById(ids[i]);
    }
  }

  // ==================== 轻提示 Toast ====================
  var toastTimer = null;
  function showToast(msg, durationMs) {
    if (!els.toastBox) return;
    els.toastBox.textContent = msg;
    els.toastBox.classList.remove('hidden');
    if (toastTimer) clearTimeout(toastTimer);
    toastTimer = setTimeout(function () {
      els.toastBox.classList.add('hidden');
    }, durationMs || 1900);
  }

  // ==================== MatrixSDK 埋点与真·云端全国省份战力总榜 ====================
  function trackBiEvent(eventName, meta) {
    if (window.MatrixSDK && typeof window.MatrixSDK.track === 'function') {
      try {
        window.MatrixSDK.track(eventName, meta || {});
      } catch (e) {}
    }
  }

  function applyCloudEntriesToCache(entries) {
    if (!Array.isArray(entries)) return;
    var map = Object.assign({}, state.cloudScores || {});
    for (var i = 0; i < entries.length; i++) {
      var en = entries[i];
      if (en && en.entry_key) map[en.entry_key] = Number(en.score) || 0;
      if (en && en.display_name) map[en.display_name] = Number(en.score) || 0;
    }
    state.cloudScores = map;
    lsSetJSON(LS_KEYS.CLOUD_LB_CACHE, map);
  }

  function updateCloudBadgesUI() {
    if (els.cloudStatusBadge) {
      if (state.cloudOnline) {
        els.cloudStatusBadge.textContent = '☁️ 实时云榜';
        els.cloudStatusBadge.classList.remove('offline');
      } else {
        els.cloudStatusBadge.textContent = '本地缓存';
        els.cloudStatusBadge.classList.add('offline');
      }
    }
  }

  function syncCloudLeaderboard() {
    if (!window.MatrixSDK || typeof window.MatrixSDK.getLeaderboard !== 'function') {
      state.cloudOnline = false;
      updateCloudBadgesUI();
      return;
    }

    var pendingKeys = Object.keys(state.pendingCloudDeltas || {});
    var flushPromise = Promise.resolve();
    if (pendingKeys.length > 0 && typeof window.MatrixSDK.submitScore === 'function') {
      flushPromise = Promise.all(
        pendingKeys.map(function (provCloudName) {
          var delta = parseInt(state.pendingCloudDeltas[provCloudName], 10) || 0;
          if (delta <= 0) return Promise.resolve();
          return window.MatrixSDK.submitScore(
            '05-goose-market',
            provCloudName,
            provCloudName,
            delta,
            null,
            { theme: state.themeId, syncedFromOffline: true }
          ).then(function (res) {
            if (res && res.ok) {
              delete state.pendingCloudDeltas[provCloudName];
              lsSetJSON(LS_KEYS.CLOUD_PENDING, state.pendingCloudDeltas);
              if (Array.isArray(res.entries)) applyCloudEntriesToCache(res.entries);
            }
          });
        })
      ).catch(function () {});
    }

    flushPromise
      .then(function () {
        return window.MatrixSDK.getLeaderboard('05-goose-market');
      })
      .then(function (res) {
        if (res && res.ok && Array.isArray(res.entries)) {
          state.cloudOnline = true;
          applyCloudEntriesToCache(res.entries);
          updateCloudBadgesUI();
          if (state.screen === 'home') refreshHomeUI();
        }
      })
      .catch(function () {
        state.cloudOnline = false;
        updateCloudBadgesUI();
      });
  }

  function computeProvinceRankings() {
    var list = [];
    for (var i = 0; i < Items.PROVINCES_DB.length; i++) {
      var p = Items.PROVINCES_DB[i];
      var cloudVal = state.cloudScores[p.cloudName];
      if (typeof cloudVal !== 'number') cloudVal = state.cloudScores[p.name];
      var pendingDelta = state.pendingCloudDeltas[p.cloudName] || 0;
      var userAdd = state.provContrib[p.id] || 0;

      var baseScore;
      if (typeof cloudVal === 'number') {
        baseScore = cloudVal >= 1000 ? cloudVal : (p.base + cloudVal);
      } else {
        baseScore = p.base;
      }

      list.push({
        id: p.id,
        name: p.name,
        cloudName: p.cloudName,
        tag: p.tag,
        score: baseScore + pendingDelta,
        userAdd: userAdd,
        isMine: p.id === state.provinceId
      });
    }

    list.sort(function (a, b) {
      if (b.score !== a.score) return b.score - a.score;
      return a.isMine ? -1 : 1;
    });

    for (var r = 0; r < list.length; r++) list[r].rank = r + 1;
    return list;
  }

  // ==================== 🏪 小卖部经营、特权与街坊订单系统 ====================
  function getFacilityLevel(facId) {
    return parseInt(state.facilities[facId], 10) || 0;
  }

  function getFacilityUpgradeCost(fac) {
    var lv = getFacilityLevel(fac.id);
    if (lv >= fac.maxLv) return Infinity;
    return Math.round(fac.baseCost * Math.pow(fac.costScale, lv));
  }

  function getTotalPassiveRatePerMin() {
    var total = 0;
    for (var i = 0; i < Items.SHOP_FACILITIES.length; i++) {
      var f = Items.SHOP_FACILITIES[i];
      var lv = Math.min(f.maxLv, getFacilityLevel(f.id));
      total += f.incomePerMin[lv] || 0;
    }
    return total;
  }

  function getQuickShakeMaxCooldown() {
    var carLv = getFacilityLevel('rocking_car');
    return Math.max(1.4, 3.2 - carLv * 0.35);
  }

  function getMaxFreeShakesPerLevel() {
    var carLv = getFacilityLevel('rocking_car');
    return Core.DEFAULT_FREE_SHAKES + (carLv >= 4 ? 1 : 0);
  }

  function getFreezerTimeBonusSec() {
    return getFacilityLevel('popsicle_freezer') * 3;
  }

  function getComboWindowMs() {
    var arcLv = getFacilityLevel('arcade_cabinet');
    return 3400 + arcLv * 650;
  }

  function getCurrentPassLevel() {
    var lv = 0;
    for (var i = 0; i < Items.SEASON_PASS_TIERS.length; i++) {
      if (state.totalTriplets >= Items.SEASON_PASS_TIERS[i].need) {
        lv = Items.SEASON_PASS_TIERS[i].lv;
      }
    }
    return lv;
  }

  function countClaimablePassRewards() {
    var cnt = 0;
    for (var i = 0; i < Items.SEASON_PASS_TIERS.length; i++) {
      var t = Items.SEASON_PASS_TIERS[i];
      if (state.totalTriplets >= t.need) {
        if (!state.passClaimedFree[t.lv]) cnt++;
        if (state.passGoldUnlocked && !state.passClaimedGold[t.lv]) cnt++;
      }
    }
    return cnt;
  }

  function hasAffordableFacility() {
    for (var i = 0; i < Items.SHOP_FACILITIES.length; i++) {
      var f = Items.SHOP_FACILITIES[i];
      if (getFacilityLevel(f.id) < f.maxLv && state.coins >= getFacilityUpgradeCost(f)) return true;
    }
    return false;
  }

  function addCoins(amount) {
    if (!amount) return;
    state.coins = Math.max(0, Math.floor(state.coins + amount));
    lsSet(LS_KEYS.COINS, state.coins);
    syncCurrencyUI();
  }

  function addVouchers(amount) {
    if (!amount) return;
    state.adVouchers = Math.max(0, Math.floor(state.adVouchers + amount));
    lsSet(LS_KEYS.VOUCHERS, state.adVouchers);
    syncCurrencyUI();
  }

  function getActiveTrackedOrder() {
    var activeList = Core.getActiveOrders(state.completedOrders);
    if (state.trackedOrderId) {
      for (var i = 0; i < activeList.length; i++) {
        if (activeList[i].id === state.trackedOrderId) return activeList[i];
      }
    }
    var picked = Core.pickPrimaryOrder(state.completedOrders, state.themeId);
    state.trackedOrderId = picked.id;
    lsSet(LS_KEYS.TRACKED_ORDER, picked.id);
    return picked;
  }

  function getOrderItemProgress(orderId, itemId) {
    var map = state.orderProgress[orderId];
    return map ? (parseInt(map[itemId], 10) || 0) : 0;
  }

  function renderOrderBanner() {
    if (!els.orderBanner) return;
    var order = getActiveTrackedOrder();
    els.orderAvatar.textContent = order.avatar;
    els.orderCustomerName.textContent = order.customerName + ' · ' + order.roleTag;
    els.orderStoryMini.textContent = order.story;

    var parlorLv = getFacilityLevel('video_parlor');
    var tipCoins = Math.round(order.rewardCoins * (1 + parlorLv * 0.15));
    els.orderRewardTag.textContent = '+' + tipCoins + '币' + (order.rewardVouchers ? ' · 券' : '');

    els.orderReqsWrap.innerHTML = '';
    for (var i = 0; i < order.requests.length; i++) {
      var req = order.requests[i];
      var doneCnt = Math.min(req.triplets, getOrderItemProgress(order.id, req.itemId));
      var meta = Items.ITEM_MAP[req.itemId];
      var chip = document.createElement('span');
      chip.className = 'order-req-chip' + (doneCnt >= req.triplets ? ' done' : '');
      chip.textContent = (meta ? meta.shortTag : req.itemId) + ' ' + doneCnt + '/' + req.triplets;
      els.orderReqsWrap.appendChild(chip);
    }
  }

  function advanceOrdersOnMatch(itemId) {
    var activeList = Core.getActiveOrders(state.completedOrders);
    var changed = false;
    for (var i = 0; i < activeList.length; i++) {
      var ord = activeList[i];
      var prog = state.orderProgress[ord.id] || {};
      var matchedReq = false;
      var allDone = true;

      for (var r = 0; r < ord.requests.length; r++) {
        var req = ord.requests[r];
        var cur = parseInt(prog[req.itemId], 10) || 0;
        if (req.itemId === itemId && cur < req.triplets) {
          cur += 1;
          prog[req.itemId] = cur;
          matchedReq = true;
          changed = true;
        }
        if (cur < req.triplets) allDone = false;
      }

      if (matchedReq) {
        state.orderProgress[ord.id] = prog;
        if (allDone) {
          if (state.completedOrders.indexOf(ord.id) === -1) {
            state.completedOrders.push(ord.id);
            lsSetJSON(LS_KEYS.ORDERS_COMPLETED, state.completedOrders);
          } else {
            // 循环 VIP 复购单重置进度
            state.orderProgress[ord.id] = {};
          }
          state.runOrdersDone += 1;
          var parlorLv = getFacilityLevel('video_parlor');
          var rewardC = Math.round(ord.rewardCoins * (1 + parlorLv * 0.15));
          state.runCoinsEarned += rewardC;
          addCoins(rewardC);
          if (ord.rewardVouchers > 0) addVouchers(ord.rewardVouchers);
          AudioSys.playUpgrade();
          showToast(
            ord.avatar + ' 完成【' + ord.customerName + '】订单！' + ord.thankYou + ' +' + rewardC + '🪙',
            2600
          );
          if (state.trackedOrderId === ord.id) {
            state.trackedOrderId = '';
            lsSet(LS_KEYS.TRACKED_ORDER, '');
          }
        }
      }
    }

    if (changed) {
      lsSetJSON(LS_KEYS.ORDER_PROGRESS, state.orderProgress);
      renderOrderBanner();
      syncCurrencyUI();
    }
  }

  function syncBoosterCornerTags() {
    var btns = [els.boosterMoveOut, els.boosterAutoMatch, els.boosterSuperToss, els.boosterRevive];
    var keys = ['moveOut', 'autoMatch', 'superToss', 'revive'];
    var countEls = [
      els.boosterMoveOutCount,
      els.boosterAutoMatchCount,
      els.boosterSuperTossCount,
      els.boosterReviveCount
    ];
    for (var i = 0; i < btns.length; i++) {
      if (!btns[i]) continue;
      var rem = state.boosterUses[keys[i]] || 0;
      if (countEls[i]) countEls[i].textContent = '×' + rem;
      if (rem <= 0) btns[i].classList.add('exhausted');
      else btns[i].classList.remove('exhausted');

      var corner = btns[i].querySelector('.ad-corner');
      if (!corner) continue;
      if (rem <= 0) {
        corner.textContent = '已用完';
      } else if (state.adVouchers > 0) {
        corner.textContent = '🎟️免广';
      } else {
        corner.textContent = i === 3 ? '🎬救命' : '🎬免费';
      }
    }

    if (els.shakeUsesText) {
      els.shakeUsesText.textContent = state.freeShakesLeft + '/' + state.maxFreeShakes;
    }
    if (els.btnQuickShake) {
      if (state.freeShakesLeft <= 0) els.btnQuickShake.classList.add('exhausted');
      else els.btnQuickShake.classList.remove('exhausted');
    }
  }

  function syncCurrencyUI() {
    var rate = getTotalPassiveRatePerMin();
    var passLv = getCurrentPassLevel();
    var passReady = countClaimablePassRewards();
    var canUpg = hasAffordableFacility();
    var pendingOffline = Math.floor(state.offlineBank);

    if (els.homeCoinCount) els.homeCoinCount.textContent = state.coins.toLocaleString();
    if (els.hudCoinCount) els.hudCoinCount.textContent = state.coins.toLocaleString();
    if (els.winShopCoinBadge) els.winShopCoinBadge.textContent = '🪙 ' + state.coins.toLocaleString();
    if (els.shopCoinVal) els.shopCoinVal.textContent = state.coins.toLocaleString();
    if (els.shopRateVal) els.shopRateVal.textContent = '+' + rate + '/分';
    if (els.shopVoucherVal) els.shopVoucherVal.textContent = String(state.adVouchers);
    if (els.offlinePendingVal) els.offlinePendingVal.textContent = pendingOffline + ' 🪙';
    if (els.ordersTabBadge) {
      els.ordersTabBadge.textContent = state.completedOrders.length + '/' + Core.CUSTOMER_ORDERS.length;
    }

    if (els.homePassBadge) {
      els.homePassBadge.textContent = '通行证 Lv.' + passLv;
    }
    if (els.homeShopSub) {
      if (pendingOffline >= 10) {
        els.homeShopSub.textContent = '💰 存钱罐攒 ' + pendingOffline + ' 币 · 已接 ' + state.completedOrders.length + ' 单';
      } else {
        els.homeShopSub.textContent = '街坊订单 ' + state.completedOrders.length + '/' + Core.CUSTOMER_ORDERS.length + ' · 自动产币 +' + rate + '/分';
      }
    }
    if (els.homeShopActionTag) {
      if (passReady > 0) els.homeShopActionTag.textContent = '领奖(' + passReady + ') ▸';
      else if (canUpg) els.homeShopActionTag.textContent = '可升级 ▸';
      else els.homeShopActionTag.textContent = '进店经营 ▸';
    }
    if (els.homeShopRedDot) {
      if (passReady > 0 || canUpg || pendingOffline >= 15) els.homeShopRedDot.classList.remove('hidden');
      else els.homeShopRedDot.classList.add('hidden');
    }
    if (els.passTabDot) {
      if (passReady > 0) els.passTabDot.classList.remove('hidden');
      else els.passTabDot.classList.add('hidden');
    }

    syncBoosterCornerTags();
  }

  function initOfflineEarnings() {
    var now = Date.now();
    var lastTs = parseInt(lsGet(LS_KEYS.LAST_TICK_TS, String(now)), 10) || now;
    var elapsedSec = Math.max(0, Math.min(28800, (now - lastTs) / 1000));
    var ratePerMin = getTotalPassiveRatePerMin();
    if (ratePerMin > 0 && elapsedSec > 3) {
      var earned = (ratePerMin / 60) * elapsedSec;
      state.offlineBank = Math.min(9999, state.offlineBank + earned);
      lsSet(LS_KEYS.OFFLINE_BANK, state.offlineBank.toFixed(2));
    }
    lsSet(LS_KEYS.LAST_TICK_TS, now);
  }

  function getProvinceObj(provId) {
    for (var i = 0; i < Items.PROVINCES_DB.length; i++) {
      if (Items.PROVINCES_DB[i].id === provId) return Items.PROVINCES_DB[i];
    }
    return Items.PROVINCES_DB[0];
  }

  function getThemeObj(themeId) {
    for (var i = 0; i < Items.THEMES_DB.length; i++) {
      if (Items.THEMES_DB[i].id === themeId) return Items.THEMES_DB[i];
    }
    return Items.THEMES_DB[0];
  }

  function renderRankRows(container, rankings, limitAroundMine) {
    if (!container) return;
    container.innerHTML = '';
    var maxScore = rankings[0] ? rankings[0].score : 1;
    var minScore = rankings[rankings.length - 1] ? rankings[rankings.length - 1].score : 0;
    var span = Math.max(10, maxScore - minScore);

    var displayList = rankings;
    if (limitAroundMine) {
      var myIdx = 0;
      for (var k = 0; k < rankings.length; k++) {
        if (rankings[k].isMine) {
          myIdx = k;
          break;
        }
      }
      var start = Math.max(0, Math.min(myIdx - 1, rankings.length - 3));
      displayList = rankings.slice(start, start + 3);
    }

    for (var i = 0; i < displayList.length; i++) {
      var row = displayList[i];
      var div = document.createElement('div');
      div.className = 'rank-row' + (row.isMine ? ' is-mine' : '');

      var topCls = row.rank <= 3 ? ' top-' + row.rank : '';
      var pct = Math.round(38 + ((row.score - minScore) / span) * 62);
      var mineBadge = row.isMine ? '<span class="rank-mine-tag">我家乡</span>' : '';

      div.innerHTML =
        '<div class="rank-num' + topCls + '">' + row.rank + '</div>' +
        '<div class="rank-prov-name">' + row.name + mineBadge + '</div>' +
        '<div class="rank-bar-wrap"><div class="rank-bar-fill" style="width:' + pct + '%"></div></div>' +
        '<div class="rank-score">' + row.score.toLocaleString() + ' 分</div>';
      container.appendChild(div);
    }
  }

  // ==================== 首页与顶部 UI 同步 ====================
  function syncSoundButtons() {
    var icon = AudioSys.isEnabled() ? '音' : '静';
    if (els.btnHomeSound) els.btnHomeSound.textContent = icon;
    if (els.btnGameSound) els.btnGameSound.textContent = icon;
  }

  function getLevelPlan(lv) {
    return Core.getLevelConfig(lv);
  }

  function refreshHomeUI() {
    var rankings = computeProvinceRankings();
    var myRow = rankings[0];
    var myIdx = 0;
    for (var i = 0; i < rankings.length; i++) {
      if (rankings[i].isMine) {
        myRow = rankings[i];
        myIdx = i;
        break;
      }
    }

    els.homeProvinceName.textContent = myRow.name;
    els.homeProvinceRank.textContent = '全国 #' + myRow.rank;

    if (myIdx === 0) {
      var lead = myRow.score - rankings[1].score;
      els.rankOvertakeHint.textContent =
        '全国榜首 · 领先' + rankings[1].name + ' ' + Math.max(1, lead) + ' 分';
    } else {
      var prev = rankings[myIdx - 1];
      var diff = Math.max(1, prev.score - myRow.score);
      els.rankOvertakeHint.textContent =
        '🔥 距反超 #' + prev.rank + ' ' + prev.name + ' 仅差 ' + diff + ' 分（我已贡献 ' + myRow.userAdd + '）';
    }

    renderRankRows(els.homeRankList, rankings, false);

    els.homeThemeList.innerHTML = '';
    for (var t = 0; t < Items.THEMES_DB.length; t++) {
      (function (theme) {
        var btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'theme-chip' + (theme.id === state.themeId ? ' active' : '');
        btn.innerHTML =
          '<span class="chip-emoji">' + theme.emoji + '</span>' +
          '<span>' + theme.shortName + '</span>';
        btn.addEventListener('click', function () {
          AudioSys.playClick();
          state.themeId = theme.id;
          lsSet(LS_KEYS.THEME, theme.id);
          refreshHomeUI();
          showToast('已切换场景：' + theme.name);
        });
        els.homeThemeList.appendChild(btn);
      })(Items.THEMES_DB[t]);
    }

    els.homeDexCount.textContent = state.unlockedDex.length + '/' + Items.ITEMS_DB.length;
    els.homeSkinCount.textContent = state.unlockedSkins.length + '/' + Items.GOOSE_SKINS.length;

    var plan = getLevelPlan(state.level);
    els.startBtnSub.textContent = plan.label + ' · 限时 ' + plan.timeLimitSec + 's';
    if (state.level > 1) els.btnReplayLv1.classList.remove('hidden');
    else els.btnReplayLv1.classList.add('hidden');

    syncSoundButtons();
    updateCloudBadgesUI();
    syncCurrencyUI();
  }

  // ==================== 种子生成 + 严格 3 倍数校验 ====================
  function gatherAllInPlayItems() {
    var all = [];
    var i;
    for (i = 0; i < state.pileItems.length; i++) all.push(state.pileItems[i].id);
    for (i = 0; i < state.flyingItems.length; i++) all.push(state.flyingItems[i].id);
    for (i = 0; i < state.slotItems.length; i++) {
      if (!state.slotItems[i].removing) all.push(state.slotItems[i].id);
    }
    for (i = 0; i < state.stagedItems.length; i++) all.push(state.stagedItems[i].id);
    return all;
  }

  function assertMultiplesOfThree() {
    return Core.assertMultiplesOfThreeStrict(gatherAllInPlayItems());
  }

  function buildLevelItems(levelNum) {
    var theme = getThemeObj(state.themeId);
    var activeOrder = getActiveTrackedOrder();
    var orderItemIds = [];
    for (var r = 0; r < activeOrder.requests.length; r++) {
      orderItemIds.push(activeOrder.requests[r].itemId);
    }

    var generated = Core.generateVerifiedLevel({
      levelNum: levelNum,
      themeId: state.themeId,
      themeCoreItems: theme.coreItems,
      basketCx: state.basketCx,
      basketCy: state.basketCy,
      basketR: state.basketR,
      orderItemIds: orderItemIds,
      seedVariant: state.levelVariant
    });

    state.levelSeed = generated.seed;
    state.timeLimit = generated.config.timeLimitSec + getFreezerTimeBonusSec();
    state.timeLeft = state.timeLimit;
    state.pileItems = generated.items;
    recomputeOcclusion();
    assertMultiplesOfThree();
    return generated;
  }

  // ==================== 遮挡压叠计算（接入 Core.computeOcclusionGraph） ====================
  function recomputeOcclusion() {
    var items = state.pileItems;
    var prevBuried = {};
    for (var k = 0; k < items.length; k++) {
      prevBuried[items[k].uid] = !!items[k].isBuried;
    }
    Core.computeOcclusionGraph(items);
    for (var i = 0; i < items.length; i++) {
      var cur = items[i];
      if (prevBuried[cur.uid] && !cur.isBuried && cur.hopZ <= 0.5) {
        cur.pressScale = 1.09;
      }
    }
  }

  // ==================== 开启关卡与画布自适应测量 ====================
  function resizeGameCanvases() {
    state.dpr = Math.min(window.devicePixelRatio || 1, 2);
    if (els.basketStage && els.gameCanvas) {
      var rect = els.basketStage.getBoundingClientRect();
      var w = Math.max(280, Math.floor(rect.width));
      var h = Math.max(240, Math.floor(rect.height));
      var prevCx = state.basketCx;
      var prevCy = state.basketCy;

      state.canvasW = w;
      state.canvasH = h;
      els.gameCanvas.width = Math.floor(w * state.dpr);
      els.gameCanvas.height = Math.floor(h * state.dpr);

      state.basketCx = w / 2;
      state.basketCy = h / 2 - 4;
      state.basketR = Math.max(108, Math.min(w * 0.46, h * 0.44));

      if (state.pileItems.length > 0 && prevCx > 0) {
        var shiftX = state.basketCx - prevCx;
        var shiftY = state.basketCy - prevCy;
        for (var i = 0; i < state.pileItems.length; i++) {
          state.pileItems[i].x += shiftX;
          state.pileItems[i].y += shiftY;
        }
      }
    }

    if (els.slotTrayWrap && els.slotCanvas) {
      var sRect = els.slotTrayWrap.getBoundingClientRect();
      var sw = Math.max(280, Math.floor(sRect.width - 6));
      var sh = Math.max(40, Math.floor(sRect.height - 6));
      state.slotW = sw;
      state.slotH = sh;
      els.slotCanvas.width = Math.floor(sw * state.dpr);
      els.slotCanvas.height = Math.floor(sh * state.dpr);
    }
  }

  function nativeVibrate(ms) {
    try {
      if (window.MarketAndroidBridge && typeof window.MarketAndroidBridge.vibrate === 'function') {
        window.MarketAndroidBridge.vibrate(ms || 14);
        return;
      }
      if (navigator.vibrate) navigator.vibrate(ms || 14);
    } catch (_) {}
  }

  function startLevel(targetLv, incrementVariant) {
    var lv = targetLv || state.level;
    if (incrementVariant) state.levelVariant = (state.levelVariant + 1) % 1000;
    state.screen = 'game';
    els.homeScreen.classList.remove('active');
    els.gameScreen.classList.add('active');

    closeAllModals();
    resizeGameCanvases();

    if (state.winTimerId) {
      clearTimeout(state.winTimerId);
      state.winTimerId = null;
    }
    state.levelRunToken = (state.levelRunToken || 0) + 1;
    state.playing = true;
    state.pausedForModal = false;
    state.flyingItems = [];
    state.slotItems = [];
    state.slotExplosions = [];
    state.stagedItems = [];
    state.particles = [];
    state.floatTexts = [];
    state.fingerTrail = [];
    state.newUnlockedThisRun = [];
    state.combo = 0;
    state.lastMatchAt = 0;
    state.quickShakeCooldown = 0;
    state.runTriplets = 0;
    state.runCoinsEarned = 0;
    state.runOrdersDone = 0;
    state.revivesUsed = 0;
    state.shakeSeq = 0;
    state.maxFreeShakes = getMaxFreeShakesPerLevel();
    state.freeShakesLeft = state.maxFreeShakes;
    state.boosterUses = {
      moveOut: Core.BOOSTER_LIMITS.moveOut,
      autoMatch: Core.BOOSTER_LIMITS.autoMatch,
      superToss: Core.BOOSTER_LIMITS.superToss,
      revive: Core.BOOSTER_LIMITS.revive
    };

    els.comboBanner.classList.add('hidden');
    els.slotTrayWrap.classList.remove('danger-pulse');

    var gen = buildLevelItems(lv);
    state.activeLevelPlaying = lv;

    renderOrderBanner();
    updateHudInfo();
    renderStagingBar();
    syncCurrencyUI();
    AudioSys.playWokToss(false);

    var bonusT = getFreezerTimeBonusSec();
    var swipeHintEl = document.querySelector('.swipe-hint');
    if (swipeHintEl) {
      swipeHintEl.textContent = lv === 1
        ? '👆 按住划拉拨开杂物 · 凑齐3件交订单'
        : '第' + lv + '关 #' + gen.seed + ' · 限时' + Math.round(state.timeLimit) + 's' + (bonusT > 0 ? ' (+' + bonusT + 's)' : '');
    }
  }

  function updateHudInfo() {
    var theme = getThemeObj(state.themeId);
    var prov = getProvinceObj(state.provinceId);
    var lv = state.activeLevelPlaying || state.level;

    els.hudThemeText.textContent = theme.name;
    els.hudLevelText.textContent = '第 ' + lv + ' 关';

    var remainInPileAndStage = state.pileItems.length + state.stagedItems.length;
    els.hudRemainCount.textContent = String(remainInPileAndStage);
    els.hudProvinceTag.textContent = prov.name + ' · 冲榜中';
    if (els.hudSeedTag) els.hudSeedTag.textContent = '#' + state.levelSeed;

    if (els.hudTimerText) {
      els.hudTimerText.textContent = formatTimeSec(state.timeLeft);
      els.hudTimerText.classList.remove('warning', 'danger');
      if (state.timeLeft <= 15) els.hudTimerText.classList.add('danger');
      else if (state.timeLeft <= 30) els.hudTimerText.classList.add('warning');
    }

    if (els.hudStarsPreview) {
      var curStars = Core.evaluateStars({
        timeLeft: state.timeLeft,
        timeLimit: state.timeLimit,
        revivesUsed: state.revivesUsed
      });
      els.hudStarsPreview.textContent = '★'.repeat(curStars) + '☆'.repeat(3 - curStars);
    }
  }

  // ==================== 槽位坐标与自动归拢三消核心 ====================
  function getSlotCenter(slotIndex) {
    var padX = 8;
    var cellW = (state.slotW - padX * 2) / 7;
    return {
      x: padX + cellW * (slotIndex + 0.5),
      y: state.slotH / 2,
      cellW: cellW
    };
  }

  function getProjectedSlotItems(extraItemId) {
    var virtual = [];
    var i;
    for (i = 0; i < state.slotItems.length; i++) {
      if (!state.slotItems[i].removing) virtual.push(state.slotItems[i].id);
    }
    for (i = 0; i < state.flyingItems.length; i++) virtual.push(state.flyingItems[i].id);
    if (extraItemId) virtual.push(extraItemId);

    var counts = {};
    for (i = 0; i < virtual.length; i++) counts[virtual[i]] = (counts[virtual[i]] || 0) + 1;
    var netUsed = 0;
    var keys = Object.keys(counts);
    for (i = 0; i < keys.length; i++) netUsed += counts[keys[i]] % 3;
    return { rawTotal: virtual.length, netUsed: netUsed };
  }

  function canAcceptIntoSlot(itemId) {
    if (!state.playing || state.pausedForModal) return false;
    var proj = getProjectedSlotItems(itemId);
    var activeInBar = 0;
    for (var i = 0; i < state.slotItems.length; i++) {
      if (!state.slotItems[i].removing) activeInBar++;
    }
    var totalPending = activeInBar + state.flyingItems.length;
    if (totalPending >= 7 && proj.netUsed >= 7) return false;
    return proj.netUsed <= 7 && totalPending < 7;
  }

  function findGroupingInsertIndex(itemId) {
    var lastSame = -1;
    for (var i = 0; i < state.slotItems.length; i++) {
      if (!state.slotItems[i].removing && state.slotItems[i].id === itemId) lastSame = i;
    }
    return lastSame !== -1 ? lastSame + 1 : state.slotItems.length;
  }

  function pickPileItem(item) {
    if (!canAcceptIntoSlot(item.id)) {
      AudioSys.playBlocked();
      showToast('槽位快满啦！可使用「移出三格」或先凑三消~', 1400);
      return;
    }

    var idx = state.pileItems.indexOf(item);
    if (idx === -1) return;
    state.pileItems.splice(idx, 1);
    recomputeOcclusion();

    AudioSys.playPick();
    if (item.id === 'goose_boss') AudioSys.playGooseHonk(false);

    launchItemToSlot(item.id, item.x, item.y, item.r);
    updateHudInfo();
  }

  function launchItemToSlot(itemId, startCanvasX, startCanvasY, startR) {
    var gameRect = els.gameCanvas.getBoundingClientRect();
    var slotRect = els.slotCanvas.getBoundingClientRect();
    var approxIdx = Math.min(6, findGroupingInsertIndex(itemId));
    var slotPos = getSlotCenter(approxIdx);

    var endX = (slotRect.left - gameRect.left) + slotPos.x;
    var endY = (slotRect.top - gameRect.top) + slotPos.y;

    state.flyingItems.push({
      id: itemId,
      sx: startCanvasX,
      sy: startCanvasY,
      tx: endX,
      ty: endY,
      r: startR || 26,
      progress: 0,
      duration: 0.21
    });
  }

  function landItemIntoSlotBar(itemId) {
    var insertIdx = findGroupingInsertIndex(itemId);
    var slotCenter = getSlotCenter(insertIdx);
    state.slotItems.splice(insertIdx, 0, {
      id: itemId,
      displayX: slotCenter.x,
      vx: 0,
      scale: 1.18,
      scaleY: 0.86,
      scaleVy: 0,
      removing: false,
      removeTimer: 0,
      mergeTargetX: slotCenter.x
    });
    state.trayDipVy = 54;
    checkSlotTripletMatch();
    refreshSlotDangerState();
  }

  function refreshSlotDangerState() {
    var activeCount = 0;
    for (var i = 0; i < state.slotItems.length; i++) {
      if (!state.slotItems[i].removing) activeCount++;
    }
    if (activeCount >= 6) els.slotTrayWrap.classList.add('danger-pulse');
    else els.slotTrayWrap.classList.remove('danger-pulse');

    if (activeCount >= 7 && state.flyingItems.length === 0 && state.playing && !state.pausedForModal) {
      triggerFailModal('full');
    }
  }

  function checkSlotTripletMatch() {
    var mapByType = {};
    for (var i = 0; i < state.slotItems.length; i++) {
      var sItem = state.slotItems[i];
      if (!mapByType[sItem.id]) mapByType[sItem.id] = [];
      mapByType[sItem.id].push(sItem);
    }

    var ids = Object.keys(mapByType);
    for (var k = 0; k < ids.length; k++) {
      var group = mapByType[ids[k]];
      if (group.length >= 3) {
        var trio = group.slice(0, 3);
        var midIdx = state.slotItems.indexOf(trio[1]);
        var mergeX = getSlotCenter(Math.max(0, Math.min(6, midIdx))).x;

        for (var m = 0; m < 3; m++) {
          var rmIdx = state.slotItems.indexOf(trio[m]);
          if (rmIdx !== -1) state.slotItems.splice(rmIdx, 1);
          state.slotExplosions.push({
            id: trio[m].id,
            displayX: trio[m].displayX,
            mergeTargetX: mergeX,
            timer: 0
          });
        }

        onTripletMatched(ids[k], mergeX);
      }
    }
  }

  function unlockDexItem(itemId) {
    if (state.unlockedDex.indexOf(itemId) === -1) {
      state.unlockedDex.push(itemId);
      lsSetJSON(LS_KEYS.DEX, state.unlockedDex);
      state.newUnlockedThisRun.push(itemId);
    }
  }

  function onTripletMatched(itemId, slotCenterX) {
    var now = Date.now();
    if (now - state.lastMatchAt < getComboWindowMs()) state.combo += 1;
    else state.combo = 1;
    state.lastMatchAt = now;

    unlockDexItem(itemId);
    AudioSys.playMatch(state.combo);
    state.trayDipVy = Math.max(state.trayDipVy, 95);
    nativeVibrate(14);

    state.totalTriplets += 1;
    lsSet(LS_KEYS.TOTAL_TRIPLETS, state.totalTriplets);
    state.runTriplets += 1;

    var baseCoin = itemId === 'goose_boss' ? 35 : 10;
    var candyBonus = getFacilityLevel('candy_counter') * 3;
    var comboBonus = state.combo >= 2
      ? (state.combo - 1) * (2 + getFacilityLevel('arcade_cabinet') * 2)
      : 0;
    var gainCoins = baseCoin + candyBonus + comboBonus;
    state.runCoinsEarned += gainCoins;
    addCoins(gainCoins);

    // 推进街坊顾客订单
    advanceOrdersOnMatch(itemId);

    if (state.combo >= 2) {
      els.comboBanner.textContent = '🔥 连消 COMBO x' + state.combo + '!';
      els.comboBanner.classList.remove('hidden');
      els.comboBanner.style.animation = 'none';
      void els.comboBanner.offsetWidth;
      els.comboBanner.style.animation = '';
    }

    var gameRect = els.gameCanvas.getBoundingClientRect();
    var slotRect = els.slotCanvas.getBoundingClientRect();
    var burstX = (slotRect.left - gameRect.left) + slotCenterX;
    var burstY = state.canvasH - 10;

    spawnStarBurst(burstX, burstY, itemId === 'goose_boss' ? 34 : 20);

    var itemMeta = Items.ITEM_MAP[itemId];
    if (itemId === 'goose_boss') {
      AudioSys.playGooseHonk(true);
      spawnFloatText(state.basketCx, state.basketCy, '🪿 找到招财鹅！+' + gainCoins + '🪙', '#ff4d2e', 19);
    } else if (state.combo >= 2) {
      spawnFloatText(burstX, burstY - 28, (itemMeta ? itemMeta.shortTag : '') + ' x' + state.combo + ' · +' + gainCoins + '🪙', '#ff8811', 14);
    } else {
      spawnFloatText(burstX, burstY - 24, '进货 +' + gainCoins + '🪙', '#d97706', 13);
    }
  }

  function spawnStarBurst(x, y, count) {
    var colors = ['#ffd43b', '#ff6b6b', '#51cf66', '#4dabf7', '#ff922b', '#ffffff'];
    for (var i = 0; i < count; i++) {
      var ang = -Math.PI * 0.1 - Math.random() * Math.PI * 0.8;
      var spd = 110 + Math.random() * 240;
      state.particles.push({
        x: x,
        y: y,
        vx: Math.cos(ang) * spd + (Math.random() - 0.5) * 90,
        vy: Math.sin(ang) * spd - 40,
        size: 5 + Math.random() * 6,
        color: colors[i % colors.length],
        life: 0,
        maxLife: 0.48 + Math.random() * 0.32,
        rot: Math.random() * Math.PI * 2,
        vRot: (Math.random() - 0.5) * 8
      });
    }
  }

  function spawnFloatText(x, y, text, color, fontSize) {
    state.floatTexts.push({
      x: Math.max(70, Math.min(state.canvasW - 70, x)),
      y: y,
      text: text,
      color: color || '#ff5938',
      size: fontSize || 14,
      life: 0,
      maxLife: 1.05
    });
  }

  // ==================== 硬限 3 格临时暂存区渲染与取回 ====================
  function renderStagingBar() {
    if (!els.stagingItems) return;
    if (els.stagingCountBadge) {
      els.stagingCountBadge.textContent = '暂存 ' + state.stagedItems.length + '/' + Core.MAX_STAGING_SLOTS;
    }

    els.stagingItems.innerHTML = '';
    for (var i = 0; i < state.stagedItems.length; i++) {
      (function (stagedObj, idx) {
        var meta = Items.ITEM_MAP[stagedObj.id];
        var chip = document.createElement('button');
        chip.type = 'button';
        chip.className = 'staged-chip';

        var miniCvs = document.createElement('canvas');
        miniCvs.width = 56;
        miniCvs.height = 56;
        var mCtx = miniCvs.getContext('2d');
        var sp = Items.getItemSprite(stagedObj.id, false, state.equippedSkin);
        mCtx.drawImage(sp, 0, 0, 56, 56);

        chip.appendChild(miniCvs);

        chip.addEventListener('click', function () {
          if (!canAcceptIntoSlot(stagedObj.id)) {
            AudioSys.playBlocked();
            showToast('收集槽已满，先消除一组吧~', 1300);
            return;
          }
          state.stagedItems.splice(idx, 1);
          AudioSys.playPick();
          renderStagingBar();
          launchItemToSlot(stagedObj.id, state.basketCx, state.canvasH - 6, 24);
          updateHudInfo();
        });

        els.stagingItems.appendChild(chip);
      })(state.stagedItems[i], i);
    }
  }

  // ==================== 确定性物理颠筐（接入 Core.simulateDeterministicShake） ====================
  function execBasketToss(isSuper) {
    if (!state.playing || state.pausedForModal) return;
    var items = state.pileItems;
    if (items.length === 0) return;

    AudioSys.playWokToss(isSuper);
    nativeVibrate(isSuper ? 26 : 16);
    state.shakeSeq += 1;

    state.basketVelY = isSuper ? -18 : -11;
    state.basketVelX = (state.shakeSeq % 2 === 0 ? 1 : -1) * 7;

    Core.simulateDeterministicShake(
      state.pileItems,
      state.basketCx,
      state.basketCy,
      state.basketR,
      state.levelSeed,
      state.shakeSeq,
      isSuper
    );

    // 赋予弹性视觉抛起动画
    for (var i = 0; i < state.pileItems.length; i++) {
      state.pileItems[i].hopZ = Math.max(state.pileItems[i].hopZ || 0, isSuper ? 26 : 14);
    }

    recomputeOcclusion();
    spawnStarBurst(state.basketCx, state.basketCy, isSuper ? 26 : 12);
    spawnFloatText(
      state.basketCx,
      state.basketCy - 30,
      isSuper ? '强力颠筐！底层好物全翻面！' : '👋 哗啦颠筐！剩 ' + state.freeShakesLeft + ' 次~',
      '#e8590c',
      14
    );
    syncBoosterCornerTags();
  }

  // ==================== 四大限次 IAA 激励视频道具系统 ====================
  var adTimerInterval = null;

  function openSimulatedRewardedAd(rewardTitle, propKey, onComplete, allowVoucher) {
    if (allowVoucher && state.adVouchers > 0) {
      addVouchers(-1);
      AudioSys.playMatch(2);
      if (typeof onComplete === 'function') onComplete(true);
      return;
    }

    if (adTimerInterval) {
      clearInterval(adTimerInterval);
      adTimerInterval = null;
    }

    state.pausedForModal = true;
    var adClip = Items.RETRO_ADS[Math.floor(Math.random() * Items.RETRO_ADS.length)];
    els.adRetroIcon.textContent = adClip.icon;
    els.adTitle.textContent = adClip.title;
    els.adDesc.textContent = adClip.desc;
    els.adRewardTip.textContent = '观看完立即发放：【' + rewardTitle + '】';
    els.adProgressBar.style.width = '0%';
    els.adCountdownBadge.textContent = '3秒后发放奖励';
    els.adModal.classList.remove('hidden');

    var startMs = Date.now();
    var totalMs = 3000;

    adTimerInterval = setInterval(function () {
      var elapsed = Date.now() - startMs;
      var pct = Math.min(100, Math.round((elapsed / totalMs) * 100));
      var remainSec = Math.max(1, Math.ceil((totalMs - elapsed) / 1000));
      els.adProgressBar.style.width = pct + '%';
      els.adCountdownBadge.textContent = remainSec + '秒后发放奖励';

      if (elapsed >= totalMs) {
        clearInterval(adTimerInterval);
        adTimerInterval = null;
        els.adModal.classList.add('hidden');
        state.pausedForModal = false;
        AudioSys.playMatch(2);
        trackBiEvent('ad_watched', { prop: propKey || rewardTitle });
        if (typeof onComplete === 'function') onComplete(false);
      }
    }, 60);
  }

  // 将指定物品安全移到暂存区（硬限 3 格），超出部分弹回竹筐顶层以保持总件数严格 3 倍数
  function moveSlotItemsSafely(targetItemsList) {
    var toStage = 0;
    var toPile = 0;
    var cfg = getLevelPlan(state.activeLevelPlaying || state.level);
    var baseR = (state.activeLevelPlaying || state.level) === 1
      ? Math.min(state.basketR * 0.255, 36)
      : Math.min(state.basketR * 0.178, 27.5);

    for (var i = 0; i < targetItemsList.length; i++) {
      var itemId = targetItemsList[i].id;
      if (state.stagedItems.length < Core.MAX_STAGING_SLOTS) {
        state.stagedItems.push({ id: itemId });
        toStage++;
      } else {
        var ang = (i * 2.1) + 0.5;
        state.pileItems.push({
          uid: 80000 + state.pileItems.length + i + Math.floor(state.timeLeft * 10),
          id: itemId,
          isBoss: itemId === 'goose_boss',
          x: state.basketCx + Math.cos(ang) * state.basketR * 0.35,
          y: state.basketCy + Math.sin(ang) * state.basketR * 0.35,
          vx: 0,
          vy: 0,
          r: itemId === 'goose_boss' ? baseR * 1.12 : baseR,
          depthOrder: state.pileItems.length,
          hopZ: 34,
          vz: 0,
          angle: 0,
          vAngle: 0,
          isBuried: false,
          coverAmount: 0,
          buryDepth: 0,
          coveredBy: [],
          pressScale: 1.08,
          wiggleTimer: 0
        });
        toPile++;
      }
    }
    if (toPile > 0) recomputeOcclusion();
    return { toStage: toStage, toPile: toPile, totalBudgetUsed: cfg.triplets };
  }

  // 道具 1：📤 移出三格（每关限 1 次，暂存区硬限 3 格）
  function useBoosterMoveOut() {
    if (state.boosterUses.moveOut <= 0) {
      AudioSys.playBlocked();
      showToast('本关「移出三格」次数已用完！');
      return;
    }
    var stageSpace = Core.MAX_STAGING_SLOTS - state.stagedItems.length;
    if (stageSpace <= 0) {
      AudioSys.playBlocked();
      showToast('暂存区已满 3 格上限！请先消除或取回暂存物品~');
      return;
    }

    var validIndices = [];
    for (var i = 0; i < state.slotItems.length; i++) {
      if (!state.slotItems[i].removing) validIndices.push(i);
    }
    if (validIndices.length === 0) {
      showToast('收集槽现在是空的，先抓几个物件吧~');
      return;
    }

    openSimulatedRewardedAd('📤 移出三格', 'moveOut', function (usedVoucher) {
      state.boosterUses.moveOut = Math.max(0, state.boosterUses.moveOut - 1);
      var maxCanMove = Math.min(3, Core.MAX_STAGING_SLOTS - state.stagedItems.length);
      var moved = 0;
      var nextSlots = [];
      for (var k = 0; k < state.slotItems.length; k++) {
        var sIt = state.slotItems[k];
        if (!sIt.removing && moved < maxCanMove) {
          state.stagedItems.push({ id: sIt.id });
          moved++;
        } else {
          nextSlots.push(sIt);
        }
      }
      state.slotItems = nextSlots;
      renderStagingBar();
      refreshSlotDangerState();
      updateHudInfo();
      syncBoosterCornerTags();
      assertMultiplesOfThree();
      showToast((usedVoucher ? '🎟️ 免广抵扣！' : '📤 ') + '已将 ' + moved + ' 格移至暂存区（限3格）！');
    }, true);
  }

  // 道具 2：🪄 自动凑三（每关限 1 次）
  function useBoosterAutoMatch() {
    if (state.boosterUses.autoMatch <= 0) {
      AudioSys.playBlocked();
      showToast('本关「自动凑三」次数已用完！');
      return;
    }
    var totalLeft = state.pileItems.length + state.stagedItems.length + state.slotItems.length;
    if (totalLeft === 0 || state.flyingItems.length > 0) {
      showToast('请等飞行动画落定后再使用哦~');
      return;
    }

    openSimulatedRewardedAd('🪄 自动凑三', 'autoMatch', function (usedVoucher) {
      state.boosterUses.autoMatch = Math.max(0, state.boosterUses.autoMatch - 1);
      var slotCounts = {};
      var i;
      for (i = 0; i < state.slotItems.length; i++) {
        if (!state.slotItems[i].removing) {
          var sid = state.slotItems[i].id;
          slotCounts[sid] = (slotCounts[sid] || 0) + 1;
        }
      }

      var targetId = null;
      var sKeys = Object.keys(slotCounts);
      for (i = 0; i < sKeys.length; i++) {
        if (slotCounts[sKeys[i]] === 2) { targetId = sKeys[i]; break; }
      }
      if (!targetId && sKeys.length > 0) targetId = sKeys[0];
      if (!targetId) {
        for (i = 0; i < state.pileItems.length; i++) {
          if (!state.pileItems[i].isBoss) { targetId = state.pileItems[i].id; break; }
        }
      }
      if (!targetId && state.pileItems.length > 0) targetId = state.pileItems[0].id;
      if (!targetId && state.stagedItems.length > 0) targetId = state.stagedItems[0].id;
      if (!targetId) return;

      var removedFromSlot = 0;
      var remainSlot = [];
      for (i = 0; i < state.slotItems.length; i++) {
        if (!state.slotItems[i].removing && state.slotItems[i].id === targetId && removedFromSlot < 3) {
          removedFromSlot++;
        } else {
          remainSlot.push(state.slotItems[i]);
        }
      }
      state.slotItems = remainSlot;

      var stillNeed = 3 - removedFromSlot;
      if (stillNeed > 0) {
        var nextPile = [];
        for (i = 0; i < state.pileItems.length; i++) {
          var pIt = state.pileItems[i];
          if (pIt.id === targetId && stillNeed > 0) {
            spawnStarBurst(pIt.x, pIt.y, 10);
            stillNeed--;
          } else {
            nextPile.push(pIt);
          }
        }
        state.pileItems = nextPile;
      }

      if (stillNeed > 0) {
        var nextStaged = [];
        for (i = 0; i < state.stagedItems.length; i++) {
          if (state.stagedItems[i].id === targetId && stillNeed > 0) stillNeed--;
          else nextStaged.push(state.stagedItems[i]);
        }
        state.stagedItems = nextStaged;
      }

      recomputeOcclusion();
      renderStagingBar();
      refreshSlotDangerState();
      updateHudInfo();
      syncBoosterCornerTags();
      onTripletMatched(targetId, state.slotW / 2);
      spawnStarBurst(state.basketCx, state.basketCy, 24);
      var meta = Items.ITEM_MAP[targetId];
      showToast((usedVoucher ? '🎟️ 免广抵扣！' : '🪄 ') + '已从深处凑齐 3 个【' + (meta ? meta.name : '') + '】！');

      assertMultiplesOfThree();
      checkVictoryCondition();
    }, true);
  }

  // 道具 3：强力颠筐（每关限 2 次）
  function useBoosterSuperToss() {
    if (state.boosterUses.superToss <= 0) {
      AudioSys.playBlocked();
      showToast('本关「强力颠筐」次数已用完！');
      return;
    }
    if (state.pileItems.length === 0) {
      showToast('竹筐已经空空如也啦！');
      return;
    }
    openSimulatedRewardedAd('强力颠筐', 'superToss', function () {
      state.boosterUses.superToss = Math.max(0, state.boosterUses.superToss - 1);
      execBasketToss(true);
      syncBoosterCornerTags();
    }, true);
  }

  // 道具 4：💖 急救复活（每关总计限 1 次，支持满槽退3格 & 超时+35秒）
  function executeReviveMoveBack(reason) {
    state.revivesUsed += 1;
    state.boosterUses.revive = Math.max(0, state.boosterUses.revive - 1);
    var activeReason = reason || state.reviveReason || 'full';

    var counts = {};
    var i;
    for (i = 0; i < state.slotItems.length; i++) {
      if (!state.slotItems[i].removing) {
        var id = state.slotItems[i].id;
        counts[id] = (counts[id] || 0) + 1;
      }
    }

    var needMove = activeReason === 'timeout' ? (state.slotItems.length >= 6 ? 2 : 0) : 3;
    var removedList = [];
    var nextSlots = [];

    for (i = 0; i < state.slotItems.length; i++) {
      var it = state.slotItems[i];
      if (!it.removing && removedList.length < needMove && counts[it.id] === 1) {
        removedList.push(it);
      } else {
        nextSlots.push(it);
      }
    }
    if (removedList.length < needMove) {
      var secondPass = [];
      for (i = 0; i < nextSlots.length; i++) {
        var it2 = nextSlots[i];
        if (!it2.removing && removedList.length < needMove) removedList.push(it2);
        else secondPass.push(it2);
      }
      nextSlots = secondPass;
    }

    state.slotItems = nextSlots;
    var moveRes = moveSlotItemsSafely(removedList);

    if (activeReason === 'timeout') {
      state.timeLeft = Math.max(state.timeLeft, 35);
    }

    els.reviveModal.classList.add('hidden');
    state.pausedForModal = false;
    renderStagingBar();
    refreshSlotDangerState();
    updateHudInfo();
    syncBoosterCornerTags();
    assertMultiplesOfThree();

    if (activeReason === 'timeout') {
      showToast('⏱️ 急救续命成功！时间 +35 秒，继续冲刺！', 2200);
    } else {
      var extraNote = moveRes.toPile > 0 ? ('（暂存满3格，' + moveRes.toPile + '件已弹回筐顶）') : '';
      showToast('💖 满血复活！已腾出 ' + removedList.length + ' 格槽位' + extraNote, 2200);
    }
  }

  function useBoosterReviveToolbar() {
    if (state.boosterUses.revive <= 0) {
      AudioSys.playBlocked();
      showToast('每关仅限 1 次急救复活，本关已使用过啦！');
      return;
    }
    var activeCount = 0;
    for (var i = 0; i < state.slotItems.length; i++) {
      if (!state.slotItems[i].removing) activeCount++;
    }
    if (activeCount === 0 && state.timeLeft > 20) {
      showToast('槽位与时间充裕！危急时刻再点我急救~');
      return;
    }
    var reason = state.timeLeft <= 20 ? 'timeout' : 'full';
    openSimulatedRewardedAd('💖 急救护盾', 'reviveShield', function () {
      executeReviveMoveBack(reason);
    }, true);
  }

  function triggerFailModal(reason) {
    state.reviveReason = reason;
    state.pausedForModal = true;
    AudioSys.playFail();
    var leftTotal = state.pileItems.length + state.stagedItems.length + state.slotItems.length;
    var canRevive = state.boosterUses.revive > 0;

    if (reason === 'timeout') {
      els.reviveModalBadge.textContent = '⏱️ 本关倒计时结束！';
      els.reviveModalTitle.textContent = '差一点就能理清全部货筐啦！';
      els.reviveRemainDesc.textContent = '货筐还剩 ' + leftTotal + ' 件怀旧杂物，要不要加班 35 秒？';
      els.reviveModalTip.textContent = canRevive
        ? '观看 3 秒小卖部怀旧短片，立即续命 +35 秒继续理货（每关限 1 次）！'
        : '本关唯一 1 次复活机会已用完，重新整理货筐再来一局吧！';
      els.reviveBtnMain.textContent = canRevive ? '🎬 免费续命（+35 秒）' : '本关复活已用完';
      els.reviveBtnSub.textContent = canRevive ? '每关限 1 次 · 立马接着翻' : '点击下方重新开始本关';
    } else {
      els.reviveModalBadge.textContent = '😱 7 个收集槽位已满！';
      els.reviveModalTitle.textContent = '差一点就翻出压箱底好货啦！';
      els.reviveRemainDesc.textContent = '场上仅剩 ' + leftTotal + ' 件杂物，别让好货溜走！';
      els.reviveModalTip.textContent = canRevive
        ? '观看 3 秒小卖部怀旧短片，立即腾空 3 格继续挑战（每关限 1 次）！'
        : '本关唯一 1 次复活机会已用完，重新整理货筐再来一局吧！';
      els.reviveBtnMain.textContent = canRevive ? '🎬 免费复活（腾出 3 格）' : '本关复活已用完';
      els.reviveBtnSub.textContent = canRevive ? '每关限 1 次 · 立马接着翻' : '点击下方重新开始本关';
    }

    if (canRevive) els.btnWatchReviveAd.classList.remove('hidden');
    else els.btnWatchReviveAd.classList.add('hidden');

    els.reviveModal.classList.remove('hidden');
  }

  // ==================== 通关判定与三星庆典 ====================
  function checkVictoryCondition() {
    if (!state.playing) return;
    var activeSlot = 0;
    for (var i = 0; i < state.slotItems.length; i++) {
      if (!state.slotItems[i].removing) activeSlot++;
    }
    if (
      state.pileItems.length === 0 &&
      state.stagedItems.length === 0 &&
      state.flyingItems.length === 0 &&
      activeSlot === 0
    ) {
      state.playing = false;
      var runToken = state.levelRunToken;
      if (state.winTimerId) clearTimeout(state.winTimerId);
      state.winTimerId = setTimeout(function () {
        state.winTimerId = null;
        if (state.levelRunToken !== runToken || state.screen !== 'game') return;
        showVictoryCelebration();
      }, 260);
    }
  }

  function showVictoryCelebration() {
    AudioSys.playVictory();
    state.pausedForModal = true;

    var clearedLv = state.activeLevelPlaying || state.level;
    var stars = Core.evaluateStars({
      timeLeft: state.timeLeft,
      timeLimit: state.timeLimit,
      revivesUsed: state.revivesUsed
    });

    var prevBestStars = parseInt(state.levelStars[clearedLv], 10) || 0;
    if (stars > prevBestStars) {
      state.levelStars[clearedLv] = stars;
      lsSetJSON(LS_KEYS.LEVEL_STARS, state.levelStars);
    }

    if (els.winStarsRow) {
      els.winStarsRow.textContent = '★'.repeat(stars) + '☆'.repeat(3 - stars);
    }
    if (els.winTimeMeta) {
      var reviveNote = state.revivesUsed === 0 ? '无复活' : ('已复活' + state.revivesUsed + '次');
      els.winTimeMeta.textContent =
        '剩余 ' + Math.ceil(state.timeLeft) + ' 秒 · ' + reviveNote + ' · ' + stars + '星评价 · #' + state.levelSeed;
    }

    var beforeList = computeProvinceRankings();
    var beforeRank = 1;
    var rivalBefore = null;
    for (var i = 0; i < beforeList.length; i++) {
      if (beforeList[i].isMine) {
        beforeRank = beforeList[i].rank;
        if (i > 0) rivalBefore = beforeList[i - 1];
        break;
      }
    }

    var myProv = getProvinceObj(state.provinceId);
    var provCloudKey = myProv.cloudName || myProv.name;

    state.provContrib[state.provinceId] = (state.provContrib[state.provinceId] || 0) + 1;
    lsSetJSON(LS_KEYS.PROV_CONTRIB, state.provContrib);

    state.pendingCloudDeltas[provCloudKey] = (state.pendingCloudDeltas[provCloudKey] || 0) + 1;
    lsSetJSON(LS_KEYS.CLOUD_PENDING, state.pendingCloudDeltas);

    state.totalClears += 1;
    lsSet(LS_KEYS.TOTAL_CLEARS, state.totalClears);

    if (clearedLv >= state.level) {
      state.level = clearedLv + 1;
      lsSet(LS_KEYS.LEVEL, state.level);
    }

    trackBiEvent('aha_moment', {
      level: clearedLv,
      stars: stars,
      timeLeft: Math.round(state.timeLeft),
      seed: state.levelSeed,
      province: provCloudKey,
      theme: state.themeId,
      totalClears: state.totalClears
    });

    var starBonus = stars * 15;
    var clearBonusCoins = 25 + starBonus + getFacilityLevel('neon_goose_sign') * 35 + getFacilityLevel('video_parlor') * 50;
    state.runCoinsEarned += clearBonusCoins;
    addCoins(clearBonusCoins);

    if (els.winShopLootBox) {
      var orderTag = state.runOrdersDone > 0 ? (' · 🧾完单' + state.runOrdersDone + '笔') : '';
      els.winShopLootBox.innerHTML =
        '<span>🏪 进货+' + state.runTriplets + '组' + orderTag + ' · ★' + stars + '星奖+' + starBonus + '🪙</span>' +
        '<strong>🪙 +' + state.runCoinsEarned + ' 怀旧币</strong>';
    }

    var newlyUnlockedSkin = null;
    for (var s = 0; s < Items.GOOSE_SKINS.length; s++) {
      var sk = Items.GOOSE_SKINS[s];
      if (sk.unlockLv > 0 && state.totalClears >= sk.unlockLv && state.unlockedSkins.indexOf(sk.id) === -1) {
        state.unlockedSkins.push(sk.id);
        state.equippedSkin = sk.id;
        Items.clearGooseSpriteCache();
        lsSetJSON(LS_KEYS.SKINS, state.unlockedSkins);
        lsSet(LS_KEYS.EQUIPPED_SKIN, state.equippedSkin);
        newlyUnlockedSkin = sk;
        break;
      }
    }

    var featuredItemId = state.newUnlockedThisRun.length > 0
      ? state.newUnlockedThisRun[state.newUnlockedThisRun.length - 1]
      : Items.ITEMS_DB[state.totalClears % Items.ITEMS_DB.length].id;
    unlockDexItem(featuredItemId);
    var featuredMeta = Items.ITEM_MAP[featuredItemId] || Items.ITEMS_DB[0];

    if (newlyUnlockedSkin) {
      els.winUnlockBox.innerHTML =
        '<div>🎀 <strong>解锁新招财鹅装扮：【' + newlyUnlockedSkin.name + '】</strong>（已自动穿戴）</div>' +
        '<div style="margin-top:3px;">📖 怀旧图鉴【' + featuredMeta.name + '】：' + featuredMeta.desc + '</div>';
    } else {
      els.winUnlockBox.innerHTML =
        '<div>📖 <strong>收集图鉴【' + featuredMeta.name + '】</strong>（已收集 ' +
        state.unlockedDex.length + '/' + Items.ITEMS_DB.length + '）</div>' +
        '<div style="margin-top:3px;">“' + featuredMeta.desc + '”</div>';
    }

    function renderWinRankingsPanel() {
      var afterList = computeProvinceRankings();
      var afterRow = afterList[0];
      var afterIdx = 0;
      for (var k = 0; k < afterList.length; k++) {
        if (afterList[k].isMine) {
          afterRow = afterList[k];
          afterIdx = k;
          break;
        }
      }

      els.winProvinceLabel.textContent = '🚩 ' + afterRow.name + ' 人气 (' + afterRow.score.toLocaleString() + ')';
      if (afterRow.rank < beforeRank && rivalBefore) {
        els.winOvertakeBanner.textContent =
          '🚀 超车捷报！成功超越【' + rivalBefore.name + '】，升至全国第 #' + afterRow.rank + ' 名！';
      } else if (afterRow.rank === 1) {
        els.winOvertakeBanner.textContent =
          '👑 全国霸主！助力【' + afterRow.name + '】稳守全国云榜第 1 宝座！';
      } else {
        var nextRival = afterList[afterIdx - 1];
        var gap = Math.max(1, nextRival.score - afterRow.score);
        els.winOvertakeBanner.textContent =
          '🔥 排名冲刺！距反超 #' + nextRival.rank + '【' + nextRival.name + '】仅差 ' + gap + ' 分！';
      }

      renderRankRows(els.winMiniRankList, afterList, true);

      var nextPlan = getLevelPlan(state.level);
      els.nextLevelMainText.textContent = '🧺 继续挑战第 ' + state.level + ' 关';
      els.nextLevelSubText.textContent =
        nextPlan.totalItems + ' 件(' + nextPlan.uniqueKinds + '类) · ' + nextPlan.distractorPairs + '对干扰物 · 限时' + (nextPlan.timeLimitSec + getFreezerTimeBonusSec()) + 's';
    }

    renderWinRankingsPanel();

    if (els.winCloudSyncTag) els.winCloudSyncTag.textContent = '☁️ 正在同步云榜...';
    if (window.MatrixSDK && typeof window.MatrixSDK.submitScore === 'function') {
      var deltaToSend = state.pendingCloudDeltas[provCloudKey] || 1;
      window.MatrixSDK.submitScore(
        '05-goose-market',
        provCloudKey,
        provCloudKey,
        deltaToSend,
        null,
        { theme: state.themeId }
      )
        .then(function (res) {
          if (res && res.ok) {
            state.cloudOnline = true;
            delete state.pendingCloudDeltas[provCloudKey];
            lsSetJSON(LS_KEYS.CLOUD_PENDING, state.pendingCloudDeltas);
            if (Array.isArray(res.entries)) applyCloudEntriesToCache(res.entries);
            if (els.winCloudSyncTag) els.winCloudSyncTag.textContent = '☁️ 云端已实时+1';
            updateCloudBadgesUI();
            renderWinRankingsPanel();
            refreshHomeUI();
          }
        })
        .catch(function () {
          state.cloudOnline = false;
          if (els.winCloudSyncTag) els.winCloudSyncTag.textContent = '📦 离线已缓存+1';
          updateCloudBadgesUI();
        });
    } else if (els.winCloudSyncTag) {
      els.winCloudSyncTag.textContent = '📦 本地战力+1';
    }

    initWinConfetti();
    els.winModal.classList.remove('hidden');
    refreshHomeUI();
  }

  function initWinConfetti() {
    if (!els.confettiCanvas) return;
    var rect = els.winModal.getBoundingClientRect();
    var w = Math.max(320, rect.width || 380);
    var h = Math.max(560, rect.height || 680);
    els.confettiCanvas.width = w;
    els.confettiCanvas.height = h;

    var palette = ['#ff595e', '#ffca3a', '#8ac926', '#1982c4', '#ff924c', '#f15bb5'];
    state.confetti = [];
    for (var i = 0; i < 65; i++) {
      state.confetti.push({
        x: Math.random() * w,
        y: -Math.random() * h * 0.7,
        vx: (Math.random() - 0.5) * 70,
        vy: 90 + Math.random() * 140,
        w: 6 + Math.random() * 6,
        h: 4 + Math.random() * 5,
        rot: Math.random() * Math.PI * 2,
        vRot: (Math.random() - 0.5) * 6,
        color: palette[i % palette.length]
      });
    }
  }

  // ==================== 物理步进、倒计时与多层竹筐渲染循环 ====================
  function updatePhysics(dt) {
    // 0. 倒计时推进（开局有 1 秒入场缓冲）
    if (state.playing && !state.pausedForModal) {
      var prevCeil = Math.ceil(state.timeLeft);
      state.timeLeft = Math.max(0, state.timeLeft - dt);
      if (Math.ceil(state.timeLeft) !== prevCeil) {
        updateHudInfo();
      }
      if (state.timeLeft <= 0) {
        triggerFailModal('timeout');
        return;
      }
    }

    // 1. 限次颠筐按钮冷却
    if (state.quickShakeCooldown > 0) {
      state.quickShakeCooldown = Math.max(0, state.quickShakeCooldown - dt);
      if (state.quickShakeCooldown > 0) {
        els.btnQuickShake.classList.add('cooling');
        els.shakeCdText.textContent = state.quickShakeCooldown.toFixed(1) + 's';
      } else {
        els.btnQuickShake.classList.remove('cooling');
        els.shakeCdText.textContent = state.freeShakesLeft > 0 ? '摇一摇' : '已用完';
      }
    }

    // 竹筐弹性复位
    state.basketVelX += (-state.basketOffsetX * 38 - state.basketVelX * 9) * dt;
    state.basketVelY += (-state.basketOffsetY * 38 - state.basketVelY * 9) * dt;
    state.basketOffsetX += state.basketVelX;
    state.basketOffsetY += state.basketVelY;

    // 2. 筐内物件物理运动、同层轻度排斥与圆筐内壁反弹
    var items = state.pileItems;
    var movedAny = false;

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
          var push = (minD - d) * 7.5 * dt;
          var nx = dx / d;
          var ny = dy / d;
          a.vx -= nx * push * 28;
          a.vy -= ny * push * 28;
          b.vx += nx * push * 28;
          b.vy += ny * push * 28;
        }
      }

      var damp = Math.pow(0.045, dt);
      a.vx *= damp;
      a.vy *= damp;
      a.x += a.vx * dt;
      a.y += a.vy * dt;

      if (Math.abs(a.vx) > 2 || Math.abs(a.vy) > 2) movedAny = true;

      if (a.hopZ > 0 || a.vz !== 0) {
        a.vz -= 1250 * dt;
        a.hopZ += a.vz * dt;
        if (a.hopZ <= 0) {
          a.hopZ = 0;
          a.vz = Math.abs(a.vz) > 120 ? -a.vz * 0.28 : 0;
        }
        movedAny = true;
      }

      a.vAngle *= Math.pow(0.08, dt);
      a.angle += a.vAngle * dt;
      if (a.hopZ <= 1) {
        var clampedAng = Math.max(-0.34, Math.min(0.34, a.angle));
        a.angle += (clampedAng - a.angle) * Math.min(1, dt * 8);
      }

      var cdx = a.x - state.basketCx;
      var cdy = a.y - state.basketCy;
      var maxR = state.basketR - a.r * 0.96;
      var cDist = Math.sqrt(cdx * cdx + cdy * cdy);
      if (cDist > maxR && cDist > 0.001) {
        var unx = cdx / cDist;
        var uny = cdy / cDist;
        a.x = state.basketCx + unx * maxR;
        a.y = state.basketCy + uny * maxR;
        var dot = a.vx * unx + a.vy * uny;
        if (dot > 0) {
          a.vx -= 1.45 * dot * unx;
          a.vy -= 1.45 * dot * uny;
        }
        movedAny = true;
      }

      a.pressScale += (1 - a.pressScale) * Math.min(1, dt * 14);
      if (a.wiggleTimer > 0) a.wiggleTimer = Math.max(0, a.wiggleTimer - dt);
    }

    if (movedAny) recomputeOcclusion();

    for (var fi = state.flyingItems.length - 1; fi >= 0; fi--) {
      var fly = state.flyingItems[fi];
      fly.progress += dt / fly.duration;
      if (fly.progress >= 1) {
        var landedId = fly.id;
        state.flyingItems.splice(fi, 1);
        landItemIntoSlotBar(landedId);
      }
    }

    // 二阶弹簧驱动槽位横移 + 体积守恒底边挤压回弹 (k=420, ζ=0.55)
    for (var si = 0; si < state.slotItems.length; si++) {
      var sl = state.slotItems[si];
      var targetX = getSlotCenter(si).x;
      var kx = 420;
      var cx = 2 * 0.65 * Math.sqrt(kx);
      sl.vx = (sl.vx || 0) + (-kx * (sl.displayX - targetX) - cx * (sl.vx || 0)) * dt;
      sl.displayX += sl.vx * dt;

      var ky = 420;
      var cy = 2 * 0.55 * Math.sqrt(ky);
      sl.scaleVy = (sl.scaleVy || 0) + (-ky * ((sl.scaleY || 1) - 1) - cy * (sl.scaleVy || 0)) * dt;
      sl.scaleY = Math.max(0.76, Math.min(1.18, (sl.scaleY || 1) + sl.scaleVy * dt));
      sl.scale += (1 - sl.scale) * Math.min(1, dt * 16);
    }

    // 托盘整体下沉挤压弹簧
    var kt = 380;
    var ct = 2 * 0.58 * Math.sqrt(kt);
    state.trayDipVy = (state.trayDipVy || 0) + (-kt * (state.trayDipY || 0) - ct * (state.trayDipVy || 0)) * dt;
    state.trayDipY = Math.max(-2, Math.min(6, (state.trayDipY || 0) + state.trayDipVy * dt));
    if (els.slotTrayWrap) {
      els.slotTrayWrap.style.transform = Math.abs(state.trayDipY) > 0.08
        ? 'translateY(' + state.trayDipY.toFixed(2) + 'px)'
        : '';
    }

    var explosionFinished = false;
    for (var ei = state.slotExplosions.length - 1; ei >= 0; ei--) {
      var ex = state.slotExplosions[ei];
      ex.timer += dt;
      ex.displayX += (ex.mergeTargetX - ex.displayX) * Math.min(1, dt * 20);
      if (ex.timer >= 0.25) {
        state.slotExplosions.splice(ei, 1);
        explosionFinished = true;
      }
    }
    if (explosionFinished) {
      refreshSlotDangerState();
      checkVictoryCondition();
    }

    for (var ti = state.fingerTrail.length - 1; ti >= 0; ti--) {
      state.fingerTrail[ti].life += dt;
      if (state.fingerTrail[ti].life > 0.22) state.fingerTrail.splice(ti, 1);
    }

    for (var pi = state.particles.length - 1; pi >= 0; pi--) {
      var pt = state.particles[pi];
      pt.life += dt;
      if (pt.life >= pt.maxLife) {
        state.particles.splice(pi, 1);
        continue;
      }
      pt.vy += 460 * dt;
      pt.x += pt.vx * dt;
      pt.y += pt.vy * dt;
      pt.rot += pt.vRot * dt;
    }

    for (var fti = state.floatTexts.length - 1; fti >= 0; fti--) {
      var ft = state.floatTexts[fti];
      ft.life += dt;
      ft.y -= 32 * dt;
      if (ft.life >= ft.maxLife) state.floatTexts.splice(fti, 1);
    }
  }

  // 绘制立体大竹筐 / 大红牡丹搪瓷盆 / 夜市圆盆 / 猫窝筐底盘
  function drawVesselContainer(ctx) {
    var theme = getThemeObj(state.themeId);
    var cx = state.basketCx + state.basketOffsetX;
    var cy = state.basketCy + state.basketOffsetY;
    var r = state.basketR;

    ctx.save();

    ctx.fillStyle = 'rgba(72, 34, 8, 0.24)';
    ctx.beginPath();
    ctx.arc(cx + 3, cy + 12, r + 15, 0, Math.PI * 2);
    ctx.fill();

    ctx.fillStyle = theme.rimOuter;
    ctx.beginPath();
    ctx.arc(cx, cy + 4, r + 15, 0, Math.PI * 2);
    ctx.fill();

    ctx.fillStyle = theme.rimInner;
    ctx.lineWidth = 3.5;
    ctx.strokeStyle = '#5c3010';
    ctx.beginPath();
    ctx.arc(cx, cy, r + 14, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();

    var segs = 28;
    for (var i = 0; i < segs; i++) {
      var a1 = (Math.PI * 2 * i) / segs;
      var rx = cx + Math.cos(a1) * (r + 7);
      var ry = cy + Math.sin(a1) * (r + 7);
      ctx.save();
      ctx.translate(rx, ry);
      ctx.rotate(a1);
      if (theme.id === 'night_market') {
        ctx.fillStyle = i % 2 === 0 ? '#ffe066' : '#ff6b6b';
        ctx.beginPath();
        ctx.arc(0, 0, 3.5, 0, Math.PI * 2);
        ctx.fill();
      } else if (theme.id === 'grandma_table') {
        ctx.fillStyle = '#d63629';
        ctx.fillRect(-5, -2, 10, 4);
      } else {
        ctx.fillStyle = i % 2 === 0 ? 'rgba(130, 72, 22, 0.35)' : 'rgba(255, 240, 200, 0.45)';
        Items.roundRectPath(ctx, -6, -3.5, 12, 7, 3);
        ctx.fill();
      }
      ctx.restore();
    }

    var grad = ctx.createRadialGradient(cx, cy - r * 0.2, r * 0.1, cx, cy, r);
    grad.addColorStop(0, theme.basinFill[0]);
    grad.addColorStop(1, theme.basinFill[1]);
    ctx.fillStyle = grad;
    ctx.beginPath();
    ctx.arc(cx, cy, r, 0, Math.PI * 2);
    ctx.fill();

    ctx.save();
    ctx.beginPath();
    ctx.arc(cx, cy, r - 2, 0, Math.PI * 2);
    ctx.clip();

    ctx.strokeStyle = 'rgba(65, 30, 6, 0.22)';
    ctx.lineWidth = 12;
    ctx.beginPath();
    ctx.arc(cx, cy + 4, r + 2, 0, Math.PI * 2);
    ctx.stroke();

    if (theme.id === 'grandma_table') {
      // 搪瓷盆底大红牡丹吉庆纹
      ctx.fillStyle = 'rgba(220, 52, 42, 0.14)';
      ctx.beginPath();
      ctx.arc(cx, cy, r * 0.36, 0, Math.PI * 2);
      ctx.fill();
      ctx.font = '900 32px "PingFang SC", serif';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillStyle = 'rgba(214, 45, 35, 0.22)';
      ctx.fillText('福', cx, cy);
    } else if (theme.id === 'cat_underbed') {
      ctx.fillStyle = 'rgba(135, 80, 42, 0.15)';
      ctx.beginPath();
      ctx.arc(cx, cy + 8, 22, 0, Math.PI * 2);
      ctx.arc(cx - 20, cy - 16, 10, 0, Math.PI * 2);
      ctx.arc(cx, cy - 24, 10, 0, Math.PI * 2);
      ctx.arc(cx + 20, cy - 16, 10, 0, Math.PI * 2);
      ctx.fill();
    } else {
      // 老式小卖部玻璃木柜台托盘底纹与黄铜包角
      ctx.strokeStyle = 'rgba(72, 38, 16, 0.14)';
      ctx.lineWidth = 1.2;
      for (var gy = cy - r; gy <= cy + r; gy += 8) {
        ctx.beginPath();
        ctx.moveTo(cx - r, gy);
        ctx.quadraticCurveTo(cx, gy + (Math.round(gy) % 16 === 0 ? 3 : -3), cx + r, gy);
        ctx.stroke();
      }
      var glassY = cy + r * 0.42;
      var glGrad = ctx.createLinearGradient(0, glassY, 0, cy + r);
      glGrad.addColorStop(0, 'rgba(202, 232, 238, 0.24)');
      glGrad.addColorStop(1, 'rgba(90, 122, 130, 0.14)');
      ctx.fillStyle = glGrad;
      ctx.fillRect(cx - r, glassY, r * 2, r);
      ctx.strokeStyle = 'rgba(255, 255, 255, 0.40)';
      ctx.lineWidth = 1.5;
      ctx.beginPath();
      ctx.moveTo(cx - r, glassY);
      ctx.lineTo(cx + r, glassY);
      ctx.stroke();
    }

    ctx.restore();
    var brassPts = [
      [-0.68, -0.68], [0.68, -0.68], [-0.68, 0.68], [0.68, 0.68]
    ];
    for (var bp = 0; bp < brassPts.length; bp++) {
      ctx.fillStyle = '#C9A24D';
      ctx.strokeStyle = '#6B491A';
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.arc(cx + brassPts[bp][0] * (r + 12), cy + brassPts[bp][1] * (r + 12), 4.2, 0, Math.PI * 2);
      ctx.fill();
      ctx.stroke();
    }
    ctx.restore();
  }

  function renderStarShape(ctx, x, y, r, rot, color, alpha) {
    ctx.save();
    ctx.globalAlpha = alpha;
    ctx.translate(x, y);
    ctx.rotate(rot);
    ctx.fillStyle = color;
    ctx.beginPath();
    for (var i = 0; i < 5; i++) {
      var aOuter = (i * Math.PI * 2) / 5 - Math.PI / 2;
      var aInner = aOuter + Math.PI / 5;
      if (i === 0) ctx.moveTo(Math.cos(aOuter) * r, Math.sin(aOuter) * r);
      else ctx.lineTo(Math.cos(aOuter) * r, Math.sin(aOuter) * r);
      ctx.lineTo(Math.cos(aInner) * r * 0.45, Math.sin(aInner) * r * 0.45);
    }
    ctx.closePath();
    ctx.fill();
    ctx.restore();
  }

  function renderGameCanvas() {
    var ctx = els.gameCanvas.getContext('2d');
    ctx.save();
    ctx.scale(state.dpr, state.dpr);
    ctx.clearRect(0, 0, state.canvasW, state.canvasH);

    drawVesselContainer(ctx);

    var items = state.pileItems;
    for (var i = 0; i < items.length; i++) {
      var it = items[i];
      var hopScale = 1 + it.hopZ * 0.0028;
      var wiggleAng = it.wiggleTimer > 0 ? Math.sin(it.wiggleTimer * 48) * 0.18 : 0;
      var drawScale = it.pressScale * hopScale;

      var drawX = it.x + state.basketOffsetX * 0.65;
      var drawY = it.y + state.basketOffsetY * 0.65 - it.hopZ * 0.36;
      var sprite = Items.getItemSprite(it.id, it.isBuried, state.equippedSkin);
      var drawDiameter = it.r * 2.75 * drawScale;

      var asp = (Items.ITEM_ASPECT && Items.ITEM_ASPECT[it.id]) || [1, 1];
      ctx.save();
      var shadowOff = 4 + it.hopZ * 0.22;
      ctx.translate(drawX + shadowOff * 0.4, drawY + shadowOff);
      ctx.rotate(it.angle + wiggleAng);
      ctx.fillStyle = 'rgba(38, 18, 4, 0.22)';
      ctx.beginPath();
      ctx.ellipse(0, 0, it.r * 0.88 * asp[0] * drawScale, it.r * 0.72 * asp[1] * drawScale, 0, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();

      if (it.isBoss && getFacilityLevel('neon_goose_sign') > 0) {
        ctx.save();
        ctx.strokeStyle = 'rgba(255, 196, 36, 0.78)';
        ctx.lineWidth = 3.2;
        ctx.beginPath();
        ctx.arc(drawX, drawY, it.r * 1.12 * drawScale, 0, Math.PI * 2);
        ctx.stroke();
        ctx.restore();
      }

      ctx.save();
      ctx.translate(drawX, drawY);
      ctx.rotate(it.angle + wiggleAng);
      ctx.drawImage(sprite, -drawDiameter / 2, -drawDiameter / 2, drawDiameter, drawDiameter);
      ctx.restore();
    }

    if (state.fingerTrail.length > 1) {
      ctx.save();
      ctx.lineCap = 'round';
      ctx.lineJoin = 'round';
      for (var t = 1; t < state.fingerTrail.length; t++) {
        var p0 = state.fingerTrail[t - 1];
        var p1 = state.fingerTrail[t];
        var alpha = Math.max(0, 1 - p1.life / 0.22);
        ctx.strokeStyle = 'rgba(255, 232, 130, ' + (alpha * 0.72) + ')';
        ctx.lineWidth = 14 * alpha;
        ctx.beginPath();
        ctx.moveTo(p0.x, p0.y);
        ctx.lineTo(p1.x, p1.y);
        ctx.stroke();
      }
      ctx.restore();
    }

    for (var fi = 0; fi < state.flyingItems.length; fi++) {
      var fly = state.flyingItems[fi];
      var u = Math.min(1, fly.progress);
      var ease = 1 - Math.pow(1 - u, 2);
      var fx = fly.sx + (fly.tx - fly.sx) * ease;
      var fy = fly.sy + (fly.ty - fly.sy) * ease - Math.sin(u * Math.PI) * 58;
      var fr = (fly.r * (1 - u * 0.22)) * 2.75;
      var fSp = Items.getItemSprite(fly.id, false, state.equippedSkin);
      ctx.drawImage(fSp, fx - fr / 2, fy - fr / 2, fr, fr);
    }

    for (var pi = 0; pi < state.particles.length; pi++) {
      var pt = state.particles[pi];
      var pAlpha = Math.max(0, 1 - pt.life / pt.maxLife);
      renderStarShape(ctx, pt.x, pt.y, pt.size, pt.rot, pt.color, pAlpha);
    }

    for (var fti = 0; fti < state.floatTexts.length; fti++) {
      var ft = state.floatTexts[fti];
      var fAlpha = Math.max(0, 1 - ft.life / ft.maxLife);
      ctx.save();
      ctx.globalAlpha = fAlpha;
      ctx.font = '900 ' + ft.size + 'px "PingFang SC", "Microsoft YaHei", sans-serif';
      ctx.textAlign = 'center';
      ctx.lineWidth = 4;
      ctx.strokeStyle = '#ffffff';
      ctx.strokeText(ft.text, ft.x, ft.y);
      ctx.fillStyle = ft.color;
      ctx.fillText(ft.text, ft.x, ft.y);
      ctx.restore();
    }

    // 长按 380ms 复古小木牌名称兜底（默认筐内零汉字）
    if (state.longPressLabel) {
      var lp = state.longPressLabel;
      ctx.save();
      ctx.font = '800 12px "PingFang SC", "Microsoft YaHei", sans-serif';
      var tw = Math.max(58, ctx.measureText(lp.name).width + 20);
      var lx = Math.max(tw / 2 + 8, Math.min(state.canvasW - tw / 2 - 8, lp.x));
      var ly = Math.max(26, lp.y - 34);
      Items.roundRectPath(ctx, lx - tw / 2, ly - 13, tw, 26, 6);
      ctx.fillStyle = '#5C3010';
      ctx.fill();
      ctx.strokeStyle = '#E8C587';
      ctx.lineWidth = 1.5;
      ctx.stroke();
      ctx.fillStyle = '#FFF6E0';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillText(lp.name, lx, ly + 0.5);
      ctx.restore();
    }

    ctx.restore();
  }

  function renderSlotCanvas() {
    var ctx = els.slotCanvas.getContext('2d');
    ctx.save();
    ctx.scale(state.dpr, state.dpr);
    ctx.clearRect(0, 0, state.slotW, state.slotH);

    for (var s = 0; s < 7; s++) {
      var c = getSlotCenter(s);
      var boxW = Math.min(44, c.cellW - 4);
      var boxH = state.slotH - 8;
      Items.roundRectPath(ctx, c.x - boxW / 2, c.y - boxH / 2, boxW, boxH, 9);
      ctx.fillStyle = s === 6 ? 'rgba(255, 90, 70, 0.22)' : 'rgba(46, 20, 5, 0.36)';
      ctx.fill();
      ctx.lineWidth = 1.5;
      ctx.strokeStyle = s === 6 ? 'rgba(255, 160, 140, 0.55)' : 'rgba(225, 162, 98, 0.35)';
      ctx.stroke();
    }

    for (var i = 0; i < state.slotItems.length; i++) {
      var sl = state.slotItems[i];
      var sp = Items.getItemSprite(sl.id, false, state.equippedSkin);
      var sy = sl.scaleY || 1;
      var sx = 1 / Math.max(0.75, sy);
      var size = Math.min(46, state.slotH - 4) * sl.scale * 1.15;
      var bottomY = state.slotH - 4;
      ctx.save();
      ctx.translate(sl.displayX, bottomY);
      ctx.scale(sx, sy);
      ctx.drawImage(sp, -size / 2, -size + 2, size, size);
      ctx.restore();
    }

    for (var e = 0; e < state.slotExplosions.length; e++) {
      var ex = state.slotExplosions[e];
      var exSp = Items.getItemSprite(ex.id, false, state.equippedSkin);
      var p = ex.timer / 0.25;
      var exScale = p < 0.45 ? 1 + p * 0.9 : Math.max(0.08, 1.4 * (1 - (p - 0.45) / 0.55));
      var exSize = Math.min(46, state.slotH - 4) * exScale * 1.18;
      ctx.drawImage(exSp, ex.displayX - exSize / 2, state.slotH / 2 - exSize / 2, exSize, exSize);
    }

    ctx.restore();
  }

  function renderConfettiAndMascots(timeSec, dt) {
    if (state.mascotHonkTimer > 0) {
      state.mascotHonkTimer = Math.max(0, state.mascotHonkTimer - dt * 2.2);
    }

    if (state.screen === 'home' && els.mascotCanvas) {
      var mCtx = els.mascotCanvas.getContext('2d');
      Items.drawMascotGoose(
        mCtx,
        els.mascotCanvas.width,
        els.mascotCanvas.height,
        state.equippedSkin,
        timeSec,
        state.mascotHonkTimer
      );
    }

    if (els.shopModal && !els.shopModal.classList.contains('hidden') && state.shopActiveTab === 'shop' && els.shopSceneCanvas) {
      var sCtx = els.shopSceneCanvas.getContext('2d');
      Items.drawShopScene(
        sCtx,
        els.shopSceneCanvas.width,
        els.shopSceneCanvas.height,
        state.facilities,
        timeSec
      );
    }

    if (!els.winModal.classList.contains('hidden')) {
      if (els.winGooseCanvas) {
        var wCtx = els.winGooseCanvas.getContext('2d');
        Items.drawMascotGoose(
          wCtx,
          els.winGooseCanvas.width,
          els.winGooseCanvas.height,
          state.equippedSkin,
          timeSec * 1.4,
          Math.abs(Math.sin(timeSec * 4.5)) * 0.65
        );
      }
      if (els.confettiCanvas && state.confetti.length > 0) {
        var cCtx = els.confettiCanvas.getContext('2d');
        var cw = els.confettiCanvas.width;
        var ch = els.confettiCanvas.height;
        cCtx.clearRect(0, 0, cw, ch);
        for (var i = 0; i < state.confetti.length; i++) {
          var cf = state.confetti[i];
          cf.x += cf.vx * dt;
          cf.y += cf.vy * dt;
          cf.rot += cf.vRot * dt;
          if (cf.y > ch + 20) {
            cf.y = -15;
            cf.x = Math.random() * cw;
          }
          cCtx.save();
          cCtx.translate(cf.x, cf.y);
          cCtx.rotate(cf.rot);
          cCtx.fillStyle = cf.color;
          cCtx.fillRect(-cf.w / 2, -cf.h / 2, cf.w, cf.h);
          cCtx.restore();
        }
      }
    }
  }

  // ==================== 手指按住划拉翻找 + 点选拾取交互引擎 ====================
  var pointer = {
    active: false,
    id: null,
    startX: 0,
    startY: 0,
    lastX: 0,
    lastY: 0,
    dragging: false,
    pressedItem: null,
    blockedCandidate: null
  };

  function getCanvasLocalPoint(e) {
    var rect = els.gameCanvas.getBoundingClientRect();
    return { x: e.clientX - rect.left, y: e.clientY - rect.top };
  }

  function hitTestPile(px, py) {
    var topUncovered = null;
    var topBuried = null;
    for (var i = state.pileItems.length - 1; i >= 0; i--) {
      var it = state.pileItems[i];
      var asp = (Items.ITEM_ASPECT && Items.ITEM_ASPECT[it.id]) || [1, 1];
      var rawDx = px - it.x;
      var rawDy = py - (it.y - it.hopZ * 0.36);
      var cosA = Math.cos(-it.angle);
      var sinA = Math.sin(-it.angle);
      var ldx = rawDx * cosA - rawDy * sinA;
      var ldy = rawDx * sinA + rawDy * cosA;
      var rx = it.r * 1.08 * asp[0];
      var ry = it.r * 1.08 * asp[1];
      if ((ldx * ldx) / (rx * rx) + (ldy * ldy) / (ry * ry) <= 1) {
        if (!it.isBuried) {
          topUncovered = it;
          break;
        } else if (!topBuried) {
          topBuried = it;
        }
      }
    }
    return { uncovered: topUncovered, buried: topBuried };
  }

  function applyFingerStirForce(px, py, vx, vy) {
    var speed = Math.sqrt(vx * vx + vy * vy);
    if (speed < 1.5) return;

    var stirR = Math.max(58, state.basketR * 0.42);
    var stirR2 = stirR * stirR;
    var touchedCount = 0;

    for (var i = 0; i < state.pileItems.length; i++) {
      var it = state.pileItems[i];
      var dx = it.x - px;
      var dy = it.y - py;
      var d2 = dx * dx + dy * dy;
      if (d2 < stirR2) {
        var d = Math.max(8, Math.sqrt(d2));
        var falloff = 1 - d / stirR;
        var layerFactor = it.isBuried ? 0.28 : 1.05;
        var radialPush = 145 * falloff * layerFactor;

        it.vx += (vx * 9.5 * layerFactor + (dx / d) * radialPush) * falloff;
        it.vy += (vy * 9.5 * layerFactor + (dy / d) * radialPush) * falloff;
        if (!it.isBuried && it.hopZ < 10) it.vz = Math.max(it.vz, 75 * falloff);
        it.vAngle += ((Math.random() - 0.5) * 4.5) * falloff;
        touchedCount++;
      }
    }

    if (touchedCount > 0) {
      AudioSys.playRummage(Math.min(1, speed / 24));
      recomputeOcclusion();
    }
  }

  function bindCanvasInput() {
    var cvs = els.gameCanvas;
    if (!cvs) return;

    cvs.addEventListener('pointerdown', function (e) {
      if (!state.playing || state.pausedForModal) return;
      AudioSys.ensureCtx();
      tryRequestMotionPermission();

      var pt = getCanvasLocalPoint(e);
      pointer.active = true;
      pointer.id = e.pointerId;
      pointer.startX = pt.x;
      pointer.startY = pt.y;
      pointer.lastX = pt.x;
      pointer.lastY = pt.y;
      pointer.dragging = false;

      var hit = hitTestPile(pt.x, pt.y);
      pointer.pressedItem = hit.uncovered;
      pointer.blockedCandidate = hit.buried;
      if (pointer.pressedItem) pointer.pressedItem.pressScale = 0.88;
      var labelTarget = hit.uncovered || hit.buried;
      if (pointer.longPressTimer) clearTimeout(pointer.longPressTimer);
      state.longPressLabel = null;
      if (labelTarget) {
        pointer.longPressTimer = setTimeout(function () {
          if (pointer.active && !pointer.dragging) {
            var meta = Items.ITEM_MAP[labelTarget.id];
            if (meta) {
              state.longPressLabel = { name: meta.name, x: labelTarget.x, y: labelTarget.y };
            }
          }
        }, 380);
      }

      if (cvs.setPointerCapture) {
        try { cvs.setPointerCapture(e.pointerId); } catch (err) {}
      }
    });

    cvs.addEventListener('pointermove', function (e) {
      if (!pointer.active || e.pointerId !== pointer.id) return;
      if (!state.playing || state.pausedForModal) return;

      var pt = getCanvasLocalPoint(e);
      var totalDx = pt.x - pointer.startX;
      var totalDy = pt.y - pointer.startY;

      if (!pointer.dragging && (totalDx * totalDx + totalDy * totalDy) > 100) {
        pointer.dragging = true;
        if (pointer.longPressTimer) { clearTimeout(pointer.longPressTimer); pointer.longPressTimer = null; }
        state.longPressLabel = null;
        if (pointer.pressedItem) {
          pointer.pressedItem.pressScale = 1;
          pointer.pressedItem = null;
        }
      }

      if (pointer.dragging) {
        var stepVx = pt.x - pointer.lastX;
        var stepVy = pt.y - pointer.lastY;
        state.fingerTrail.push({ x: pt.x, y: pt.y, life: 0 });
        if (state.fingerTrail.length > 16) state.fingerTrail.shift();
        applyFingerStirForce(pt.x, pt.y, stepVx, stepVy);
      }

      pointer.lastX = pt.x;
      pointer.lastY = pt.y;
    });

    function finishPointer(e) {
      if (!pointer.active || (e && e.pointerId !== pointer.id)) return;
      if (pointer.longPressTimer) { clearTimeout(pointer.longPressTimer); pointer.longPressTimer = null; }
      state.longPressLabel = null;
      if (!pointer.dragging && state.playing && !state.pausedForModal) {
        if (pointer.pressedItem && state.pileItems.indexOf(pointer.pressedItem) !== -1 && !pointer.pressedItem.isBuried) {
          pointer.pressedItem.pressScale = 1;
          pickPileItem(pointer.pressedItem);
        } else if (pointer.blockedCandidate) {
          pointer.blockedCandidate.wiggleTimer = 0.34;
          AudioSys.playBlocked();
          spawnFloatText(
            pointer.blockedCandidate.x,
            pointer.blockedCandidate.y - 16,
            '👆 按住划拉拨开上面杂物~',
            '#b84318',
            12
          );
        }
      }
      pointer.active = false;
      pointer.dragging = false;
      pointer.pressedItem = null;
      pointer.blockedCandidate = null;
    }

    cvs.addEventListener('pointerup', finishPointer);
    cvs.addEventListener('pointercancel', finishPointer);
  }

  // ==================== 手机陀螺仪摇一摇颠筐支持（同步限次） ====================
  var motionPermRequested = false;
  var lastAccel = { x: 0, y: 0, z: 0, init: false };
  var lastMotionTriggerMs = 0;

  function tryRequestMotionPermission() {
    if (motionPermRequested) return;
    motionPermRequested = true;
    if (
      typeof window.DeviceMotionEvent !== 'undefined' &&
      typeof window.DeviceMotionEvent.requestPermission === 'function'
    ) {
      window.DeviceMotionEvent.requestPermission().catch(function () {});
    }
  }

  function bindDeviceMotion() {
    window.addEventListener('devicemotion', function (e) {
      if (state.screen !== 'game' || !state.playing || state.pausedForModal) return;
      var acc = e.accelerationIncludingGravity || e.acceleration;
      if (!acc || acc.x === null) return;

      if (!lastAccel.init) {
        lastAccel.x = acc.x;
        lastAccel.y = acc.y;
        lastAccel.z = acc.z;
        lastAccel.init = true;
        return;
      }

      var delta =
        Math.abs(acc.x - lastAccel.x) +
        Math.abs(acc.y - lastAccel.y) +
        Math.abs(acc.z - lastAccel.z);

      lastAccel.x = acc.x;
      lastAccel.y = acc.y;
      lastAccel.z = acc.z;

      var now = Date.now();
      if (delta > 22 && now - lastMotionTriggerMs > 1600 && state.quickShakeCooldown <= 0) {
        if (state.freeShakesLeft <= 0) {
          showToast('本关免费颠筐次数已用完，用手拨开或用强力颠筐！', 1400);
          return;
        }
        lastMotionTriggerMs = now;
        state.freeShakesLeft -= 1;
        state.quickShakeCooldown = getQuickShakeMaxCooldown();
        execBasketToss(false);
      }
    });
  }

  // ==================== 弹窗面板渲染 ====================
  function closeAllModals() {
    if (adTimerInterval) {
      clearInterval(adTimerInterval);
      adTimerInterval = null;
    }
    var modals = ['provinceModal', 'themeModal', 'dexModal', 'shopModal', 'reviveModal', 'winModal', 'adModal'];
    for (var i = 0; i < modals.length; i++) {
      if (els[modals[i]]) els[modals[i]].classList.add('hidden');
    }
    state.pausedForModal = false;
  }

  function openShopModal(defaultTab) {
    AudioSys.playClick();
    if (state.screen === 'game') state.pausedForModal = true;
    switchShopTab(defaultTab || 'shop');
    els.shopModal.classList.remove('hidden');
    syncCurrencyUI();
  }

  function switchShopTab(tab) {
    state.shopActiveTab = tab === 'pass' ? 'pass' : (tab === 'orders' ? 'orders' : 'shop');
    els.tabBtnShop.classList.toggle('active', state.shopActiveTab === 'shop');
    if (els.tabBtnOrders) els.tabBtnOrders.classList.toggle('active', state.shopActiveTab === 'orders');
    els.tabBtnPass.classList.toggle('active', state.shopActiveTab === 'pass');

    els.shopTabPanel.classList.toggle('hidden', state.shopActiveTab !== 'shop');
    if (els.ordersTabPanel) els.ordersTabPanel.classList.toggle('hidden', state.shopActiveTab !== 'orders');
    els.passTabPanel.classList.toggle('hidden', state.shopActiveTab !== 'pass');

    if (state.shopActiveTab === 'pass') renderSeasonPassPanel();
    else if (state.shopActiveTab === 'orders') renderOrdersPanel();
    else renderShopFacilitiesPanel();
  }

  function renderOrdersPanel() {
    if (!els.ordersList) return;
    if (els.ordersSummaryStrip) {
      els.ordersSummaryStrip.textContent =
        '🧾 已服务 ' + state.completedOrders.length + '/' + Core.CUSTOMER_ORDERS.length +
        ' 位街坊顾客 · 局内三消对应好物自动交付！';
    }

    var activeList = Core.getActiveOrders(state.completedOrders);
    var activeIds = {};
    for (var a = 0; a < activeList.length; a++) activeIds[activeList[a].id] = true;
    var tracked = getActiveTrackedOrder();

    els.ordersList.innerHTML = '';
    var doneSet = {};
    for (var d = 0; d < state.completedOrders.length; d++) doneSet[state.completedOrders[d]] = true;

    // 优先展示进行中的订单，再展示已完成订单
    var sorted = Core.CUSTOMER_ORDERS.slice().sort(function (x, y) {
      var xRank = x.id === tracked.id ? 0 : (activeIds[x.id] ? 1 : (doneSet[x.id] ? 3 : 2));
      var yRank = y.id === tracked.id ? 0 : (activeIds[y.id] ? 1 : (doneSet[y.id] ? 3 : 2));
      return xRank - yRank;
    });

    for (var i = 0; i < sorted.length; i++) {
      (function (ord) {
        var isDone = !!doneSet[ord.id];
        var isTracked = ord.id === tracked.id;
        var card = document.createElement('div');
        card.className = 'order-card' + (isTracked ? ' tracked' : '') + (isDone ? ' completed' : '');

        var reqChipsHtml = '';
        for (var r = 0; r < ord.requests.length; r++) {
          var rq = ord.requests[r];
          var meta = Items.ITEM_MAP[rq.itemId];
          var cur = isDone ? rq.triplets : Math.min(rq.triplets, getOrderItemProgress(ord.id, rq.itemId));
          reqChipsHtml +=
            '<span class="order-req-chip' + (cur >= rq.triplets ? ' done' : '') + '">' +
            (meta ? meta.shortTag : rq.itemId) + ' ' + cur + '/' + rq.triplets + '</span>';
        }

        var parlorLv = getFacilityLevel('video_parlor');
        var rewardC = Math.round(ord.rewardCoins * (1 + parlorLv * 0.15));
        var btnCls = 'order-track-btn' + (isDone ? ' done' : (isTracked ? ' active' : ''));
        var btnTxt = isDone ? '✓ 已交付' : (isTracked ? '★ 追踪中' : '优先追踪');

        card.innerHTML =
          '<div class="order-card-head">' +
            '<div class="order-card-who">' +
              '<span class="av">' + ord.avatar + '</span>' +
              '<div><h4>' + ord.customerName + '</h4><small>' + ord.roleTag + '</small></div>' +
            '</div>' +
            '<span class="order-reward-tag">+' + rewardC + '🪙' + (ord.rewardVouchers ? ' +🎟️' : '') + '</span>' +
          '</div>' +
          '<div class="order-card-story">' + (isDone ? '💬 “' + ord.thankYou + '”' : '“' + ord.story + '”') + '</div>' +
          '<div class="order-card-foot">' +
            '<div class="order-reqs">' + reqChipsHtml + '</div>' +
            '<button type="button" class="' + btnCls + '">' + btnTxt + '</button>' +
          '</div>';

        var btn = card.querySelector('button');
        btn.addEventListener('click', function () {
          if (isDone) return;
          AudioSys.playClick();
          state.trackedOrderId = ord.id;
          lsSet(LS_KEYS.TRACKED_ORDER, ord.id);
          renderOrderBanner();
          renderOrdersPanel();
          showToast('已优先追踪【' + ord.customerName + '】的订单！');
        });

        els.ordersList.appendChild(card);
      })(sorted[i]);
    }
  }

  function renderShopFacilitiesPanel() {
    if (!els.shopFacilitiesList) return;
    syncCurrencyUI();
    if (els.shopStockStrip) {
      els.shopStockStrip.textContent =
        '📦 累计进货 ' + state.totalTriplets + ' 组（点亮 ' + state.unlockedDex.length + '/' + Items.ITEMS_DB.length + ' 种童年货架）· 设施自动产币中';
    }

    els.shopFacilitiesList.innerHTML = '';
    for (var i = 0; i < Items.SHOP_FACILITIES.length; i++) {
      (function (fac) {
        var lv = getFacilityLevel(fac.id);
        var isMax = lv >= fac.maxLv;
        var cost = getFacilityUpgradeCost(fac);
        var canAfford = !isMax && state.coins >= cost;
        var curRate = fac.incomePerMin[lv] || 0;
        var nextRate = !isMax ? fac.incomePerMin[lv + 1] : curRate;

        var card = document.createElement('div');
        card.className = 'fac-card' + (lv > 0 ? ' unlocked' : '');

        var rateLabel = lv > 0
          ? ('+' + curRate + '/分' + (!isMax ? ' → +' + nextRate : ''))
          : ('解锁产 +' + nextRate + '/分');

        var btnCls = 'fac-upg-btn' + (isMax ? ' maxed' : (canAfford ? '' : ' disabled'));
        var btnHtml = isMax
          ? '<span>MAX</span><small>已满级</small>'
          : '<span>🪙 ' + cost + '</span><small>' + (lv === 0 ? '解锁添置' : '装修升级') + '</small>';

        card.innerHTML =
          '<div class="fac-icon-box">' +
            '<span>' + fac.icon + '</span>' +
            '<span class="fac-lv-pill">Lv.' + lv + '/' + fac.maxLv + '</span>' +
          '</div>' +
          '<div class="fac-body">' +
            '<div class="fac-title-row">' +
              '<h4>' + fac.order + '. ' + fac.name + '</h4>' +
              '<span class="fac-rate-tag">' + rateLabel + '</span>' +
            '</div>' +
            '<div class="fac-perk">✨ ' + fac.perkDetail(lv) + '</div>' +
            '<div class="fac-desc">' + fac.desc + '</div>' +
          '</div>' +
          '<button type="button" class="' + btnCls + '">' + btnHtml + '</button>';

        var upgBtn = card.querySelector('button');
        upgBtn.addEventListener('click', function () {
          if (isMax) {
            showToast('【' + fac.name + '】已达最高豪华等级！');
            return;
          }
          if (state.coins < cost) {
            AudioSys.playBlocked();
            showToast('怀旧币不足（还差 ' + (cost - state.coins) + ' 🪙），去翻找三消进货或完成订单吧！');
            return;
          }
          addCoins(-cost);
          state.facilities[fac.id] = lv + 1;
          lsSetJSON(LS_KEYS.FACILITIES, state.facilities);
          AudioSys.playUpgrade();
          renderShopFacilitiesPanel();
          refreshHomeUI();
          showToast('🎉 成功升级【' + fac.name + ' Lv.' + (lv + 1) + '】！永久特权与离线产币已提升！', 2200);
        });

        els.shopFacilitiesList.appendChild(card);
      })(Items.SHOP_FACILITIES[i]);
    }
  }

  function grantPassRewardObj(rewardObj) {
    if (!rewardObj) return '';
    var parts = [];
    if (rewardObj.coins) {
      addCoins(rewardObj.coins);
      parts.push('+' + rewardObj.coins + '🪙');
    }
    if (rewardObj.vouchers) {
      addVouchers(rewardObj.vouchers);
      parts.push('+' + rewardObj.vouchers + '张免广券');
    }
    if (rewardObj.skinId && state.unlockedSkins.indexOf(rewardObj.skinId) === -1) {
      state.unlockedSkins.push(rewardObj.skinId);
      state.equippedSkin = rewardObj.skinId;
      Items.clearGooseSpriteCache();
      lsSetJSON(LS_KEYS.SKINS, state.unlockedSkins);
      lsSet(LS_KEYS.EQUIPPED_SKIN, state.equippedSkin);
      parts.push('解锁限定招财鹅新装扮');
    }
    return parts.join('、');
  }

  function renderSeasonPassPanel() {
    if (!els.passTiersList) return;
    var curLv = getCurrentPassLevel();
    els.passCurrentLv.textContent = 'Lv.' + curLv;

    var nextTier = Items.SEASON_PASS_TIERS[Math.min(Items.SEASON_PASS_TIERS.length - 1, curLv)];
    var prevNeed = curLv > 0 ? Items.SEASON_PASS_TIERS[curLv - 1].need : 0;
    if (curLv >= 15) {
      els.passExpSub.textContent = '累计消除 ' + state.totalTriplets + ' 组 · 已圆满达成满级 Lv.15！';
      els.passExpFill.style.width = '100%';
    } else {
      var left = Math.max(1, nextTier.need - state.totalTriplets);
      var segPct = Math.max(0, Math.min(100, Math.round(((state.totalTriplets - prevNeed) / Math.max(1, nextTier.need - prevNeed)) * 100)));
      els.passExpSub.textContent =
        '累计消除 ' + state.totalTriplets + ' 组 · 再消 ' + left + ' 组升至 Lv.' + nextTier.lv;
      els.passExpFill.style.width = segPct + '%';
    }

    if (state.passGoldUnlocked) {
      els.btnUnlockGoldPass.textContent = '👑 黄金通行证已激活';
      els.btnUnlockGoldPass.classList.add('activated');
    } else {
      els.btnUnlockGoldPass.textContent = '🎬 免费看视频开黄金轨';
      els.btnUnlockGoldPass.classList.remove('activated');
    }

    els.passTiersList.innerHTML = '';
    for (var i = 0; i < Items.SEASON_PASS_TIERS.length; i++) {
      (function (tier) {
        var reached = state.totalTriplets >= tier.need;
        var freeClaimed = !!state.passClaimedFree[tier.lv];
        var goldClaimed = !!state.passClaimedGold[tier.lv];

        var row = document.createElement('div');
        row.className = 'pass-tier-row' + (reached ? ' reached' : '');

        var freeBtnCls = freeClaimed ? 'claimed' : (reached ? 'ready' : 'locked');
        var freeBtnTxt = freeClaimed ? '已领' : (reached ? '领取' : '未达标');

        var goldBtnCls, goldBtnTxt;
        if (goldClaimed) {
          goldBtnCls = 'claimed';
          goldBtnTxt = '已领';
        } else if (!reached) {
          goldBtnCls = 'locked';
          goldBtnTxt = '未达标';
        } else if (!state.passGoldUnlocked) {
          goldBtnCls = 'gold-locked';
          goldBtnTxt = '🎬解锁领';
        } else {
          goldBtnCls = 'ready';
          goldBtnTxt = '领取';
        }

        row.innerHTML =
          '<div class="pass-lv-col">' +
            '<span>Lv.' + tier.lv + '</span>' +
            '<small>' + tier.need + '组</small>' +
          '</div>' +
          '<div class="pass-reward-cell">' +
            '<span class="pass-reward-label">' + tier.free.label + '</span>' +
            '<button type="button" class="claim-pill ' + freeBtnCls + '" data-track="free">' + freeBtnTxt + '</button>' +
          '</div>' +
          '<div class="pass-reward-cell gold-cell">' +
            '<span class="pass-reward-label">' + tier.gold.label + '</span>' +
            '<button type="button" class="claim-pill ' + goldBtnCls + '" data-track="gold">' + goldBtnTxt + '</button>' +
          '</div>';

        var freeBtn = row.querySelector('[data-track="free"]');
        var goldBtn = row.querySelector('[data-track="gold"]');

        freeBtn.addEventListener('click', function () {
          if (freeClaimed || !reached) {
            if (!reached) showToast('累计消除满 ' + tier.need + ' 组即可领取 Lv.' + tier.lv + ' 奖励！');
            return;
          }
          state.passClaimedFree[tier.lv] = true;
          lsSetJSON(LS_KEYS.PASS_CLAIMED_FREE, state.passClaimedFree);
          var summary = grantPassRewardObj(tier.free);
          AudioSys.playCoin();
          renderSeasonPassPanel();
          refreshHomeUI();
          showToast('🎁 领取 Lv.' + tier.lv + ' 免费奖励：' + summary);
        });

        goldBtn.addEventListener('click', function () {
          if (goldClaimed) return;
          if (!reached) {
            showToast('累计消除满 ' + tier.need + ' 组即可领取 Lv.' + tier.lv + ' 黄金大奖！');
            return;
          }
          if (!state.passGoldUnlocked) {
            triggerUnlockGoldPass();
            return;
          }
          state.passClaimedGold[tier.lv] = true;
          lsSetJSON(LS_KEYS.PASS_CLAIMED_GOLD, state.passClaimedGold);
          var summary = grantPassRewardObj(tier.gold);
          AudioSys.playUpgrade();
          renderSeasonPassPanel();
          refreshHomeUI();
          showToast('👑 领取 Lv.' + tier.lv + ' 黄金特权奖励：' + summary);
        });

        els.passTiersList.appendChild(row);
      })(Items.SEASON_PASS_TIERS[i]);
    }
    syncCurrencyUI();
  }

  function triggerUnlockGoldPass() {
    if (state.passGoldUnlocked) {
      showToast('👑 黄金通行证已激活，达标等级可直接领取！');
      return;
    }
    openSimulatedRewardedAd('👑 激活小卖部黄金通行证', 'seasonPassGold', function () {
      state.passGoldUnlocked = true;
      lsSet(LS_KEYS.PASS_GOLD, '1');
      if (state.screen === 'game') state.pausedForModal = true;
      AudioSys.playUpgrade();
      renderSeasonPassPanel();
      refreshHomeUI();
      showToast('🎉 黄金通行证已永久解锁！快点击一键全领豪华大奖吧！', 2400);
    }, false);
  }

  function claimAllPassRewards() {
    var count = 0;
    var totalCoins = 0;
    var totalVouchers = 0;
    var skinUnlocked = false;

    for (var i = 0; i < Items.SEASON_PASS_TIERS.length; i++) {
      var t = Items.SEASON_PASS_TIERS[i];
      if (state.totalTriplets < t.need) continue;
      if (!state.passClaimedFree[t.lv]) {
        state.passClaimedFree[t.lv] = true;
        totalCoins += t.free.coins || 0;
        totalVouchers += t.free.vouchers || 0;
        count++;
      }
      if (state.passGoldUnlocked && !state.passClaimedGold[t.lv]) {
        state.passClaimedGold[t.lv] = true;
        totalCoins += t.gold.coins || 0;
        totalVouchers += t.gold.vouchers || 0;
        if (t.gold.skinId && state.unlockedSkins.indexOf(t.gold.skinId) === -1) {
          state.unlockedSkins.push(t.gold.skinId);
          state.equippedSkin = t.gold.skinId;
          Items.clearGooseSpriteCache();
          skinUnlocked = true;
        }
        count++;
      }
    }

    if (count === 0) {
      showToast('暂无可领取的通行证奖励，先去小卖部理货消除几组吧~');
      return;
    }

    lsSetJSON(LS_KEYS.PASS_CLAIMED_FREE, state.passClaimedFree);
    lsSetJSON(LS_KEYS.PASS_CLAIMED_GOLD, state.passClaimedGold);
    if (skinUnlocked) {
      lsSetJSON(LS_KEYS.SKINS, state.unlockedSkins);
      lsSet(LS_KEYS.EQUIPPED_SKIN, state.equippedSkin);
    }
    addCoins(totalCoins);
    addVouchers(totalVouchers);
    AudioSys.playUpgrade();
    renderSeasonPassPanel();
    refreshHomeUI();
    showToast('🎉 一键领取 ' + count + ' 项奖励：+' + totalCoins + '🪙' + (totalVouchers ? ' · +' + totalVouchers + '免广券' : '') + '！', 2400);
  }

  function openProvinceModal() {
    AudioSys.playClick();
    var rankings = computeProvinceRankings();
    var rankById = {};
    for (var r = 0; r < rankings.length; r++) rankById[rankings[r].id] = rankings[r];

    els.provinceGrid.innerHTML = '';
    for (var i = 0; i < Items.PROVINCES_DB.length; i++) {
      (function (prov) {
        var rInfo = rankById[prov.id];
        var btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'prov-option' + (prov.id === state.provinceId ? ' selected' : '');
        btn.innerHTML =
          '<div>' + prov.name + '</div>' +
          '<small>#' + (rInfo ? rInfo.rank : '-') + ' · ' + (rInfo ? rInfo.score.toLocaleString() : '') + '</small>';
        btn.addEventListener('click', function () {
          AudioSys.playClick();
          state.provinceId = prov.id;
          lsSet(LS_KEYS.PROVINCE, prov.id);
          els.provinceModal.classList.add('hidden');
          refreshHomeUI();
          updateHudInfo();
          showToast('🚩 已加入【' + prov.name + '】，通关即为家乡 +1 人气！');
        });
        els.provinceGrid.appendChild(btn);
      })(Items.PROVINCES_DB[i]);
    }
    els.provinceModal.classList.remove('hidden');
  }

  function openThemeModal() {
    AudioSys.playClick();
    state.pausedForModal = true;
    els.modalThemeList.innerHTML = '';

    for (var i = 0; i < Items.THEMES_DB.length; i++) {
      (function (theme) {
        var btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'modal-theme-item' + (theme.id === state.themeId ? ' active' : '');
        btn.innerHTML =
          '<div class="modal-theme-emoji">' + theme.emoji + '</div>' +
          '<div class="modal-theme-info">' +
            '<strong>' + theme.name + '（' + theme.vesselName + '）</strong>' +
            '<span>' + theme.desc + '</span>' +
          '</div>';
        btn.addEventListener('click', function () {
          AudioSys.playClick();
          state.themeId = theme.id;
          lsSet(LS_KEYS.THEME, theme.id);
          els.themeModal.classList.add('hidden');
          state.pausedForModal = false;
          refreshHomeUI();
          if (state.screen === 'game') startLevel(state.activeLevelPlaying || state.level, true);
        });
        els.modalThemeList.appendChild(btn);
      })(Items.THEMES_DB[i]);
    }

    els.themeModal.classList.remove('hidden');
  }

  function openDexAndSkinsModal(defaultTab) {
    AudioSys.playClick();
    if (state.screen === 'game') state.pausedForModal = true;
    switchDexTab(defaultTab || 'dex');
    els.dexModal.classList.remove('hidden');
  }

  function switchDexTab(tab) {
    if (tab === 'skins') {
      els.tabBtnSkins.classList.add('active');
      els.tabBtnDex.classList.remove('active');
      els.skinsTabPanel.classList.remove('hidden');
      els.dexTabPanel.classList.add('hidden');
      renderSkinsGrid();
    } else {
      els.tabBtnDex.classList.add('active');
      els.tabBtnSkins.classList.remove('active');
      els.dexTabPanel.classList.remove('hidden');
      els.skinsTabPanel.classList.add('hidden');
      renderDexGrid();
    }
  }

  function renderDexDetail(itemId) {
    var item = Items.ITEM_MAP[itemId] || Items.ITEMS_DB[0];
    var unlocked = state.unlockedDex.indexOf(item.id) !== -1;
    els.dexDetailBox.innerHTML = '';

    var cvs = document.createElement('canvas');
    cvs.width = 112;
    cvs.height = 112;
    var c = cvs.getContext('2d');
    var sp = Items.getItemSprite(item.id, !unlocked, state.equippedSkin);
    c.drawImage(sp, 0, 0, 112, 112);

    var info = document.createElement('div');
    info.className = 'dex-detail-text';
    info.innerHTML =
      '<h4>' + (unlocked ? item.name : '？？？· 未收集怀旧好物') + '</h4>' +
      '<p>' + (unlocked ? item.desc : '在竹筐里找到并消除 3 个该物件，即可点亮图鉴并解锁童年回忆故事！') + '</p>';

    els.dexDetailBox.appendChild(cvs);
    els.dexDetailBox.appendChild(info);
  }

  function renderDexGrid() {
    renderDexDetail(state.selectedDexId);
    els.dexGrid.innerHTML = '';

    for (var i = 0; i < Items.ITEMS_DB.length; i++) {
      (function (item) {
        var unlocked = state.unlockedDex.indexOf(item.id) !== -1;
        var cell = document.createElement('div');
        cell.className =
          'dex-cell' +
          (unlocked ? '' : ' locked') +
          (item.id === state.selectedDexId ? ' selected' : '');

        var cvs = document.createElement('canvas');
        cvs.width = 88;
        cvs.height = 88;
        var c = cvs.getContext('2d');
        var sp = Items.getItemSprite(item.id, !unlocked, state.equippedSkin);
        c.drawImage(sp, 0, 0, 88, 88);

        var nameSpan = document.createElement('span');
        nameSpan.textContent = unlocked ? item.shortTag : '未解锁';

        cell.appendChild(cvs);
        cell.appendChild(nameSpan);
        cell.addEventListener('click', function () {
          AudioSys.playClick();
          state.selectedDexId = item.id;
          renderDexGrid();
        });
        els.dexGrid.appendChild(cell);
      })(Items.ITEMS_DB[i]);
    }
  }

  function renderSkinsGrid() {
    els.skinsGrid.innerHTML = '';
    for (var i = 0; i < Items.GOOSE_SKINS.length; i++) {
      (function (sk) {
        var unlocked = state.unlockedSkins.indexOf(sk.id) !== -1;
        var isEq = state.equippedSkin === sk.id;

        var card = document.createElement('div');
        card.className =
          'skin-card' +
          (isEq ? ' equipped' : '') +
          (unlocked ? '' : ' locked');

        var cvs = document.createElement('canvas');
        cvs.width = 160;
        cvs.height = 128;
        var c = cvs.getContext('2d');
        Items.drawMascotGoose(c, 160, 128, sk.id, 0.5, 0);

        var badgeText = isEq
          ? '✓ 已穿戴中'
          : unlocked
            ? '点击换装'
            : '累计通关 ' + sk.unlockLv + ' 次解锁';

        var title = document.createElement('h4');
        title.textContent = sk.name;
        var desc = document.createElement('p');
        desc.textContent = sk.desc;
        var badge = document.createElement('span');
        badge.className = 'skin-badge';
        badge.textContent = badgeText;

        card.appendChild(cvs);
        card.appendChild(title);
        card.appendChild(desc);
        card.appendChild(badge);

        card.addEventListener('click', function () {
          if (!unlocked) {
            AudioSys.playBlocked();
            showToast('多理清几筐好货就能解锁这套新装扮啦！');
            return;
          }
          AudioSys.playGooseHonk(false);
          state.equippedSkin = sk.id;
          Items.clearGooseSpriteCache();
          lsSet(LS_KEYS.EQUIPPED_SKIN, sk.id);
          renderSkinsGrid();
          showToast('🎀 招财鹅已换上【' + sk.name + '】！');
        });

        els.skinsGrid.appendChild(card);
      })(Items.GOOSE_SKINS[i]);
    }
  }

  // ==================== 事件绑定与主循环启动 ====================
  function bindEvents() {
    function toggleSound() {
      AudioSys.setEnabled(!AudioSys.isEnabled());
      syncSoundButtons();
      if (AudioSys.isEnabled()) AudioSys.playClick();
    }
    els.btnHomeSound.addEventListener('click', toggleSound);
    els.btnGameSound.addEventListener('click', toggleSound);

    var gooseLines = [
      '嘎嘎！谁敢动小卖部镇店招财鹅！',
      '嘎—！底下压着闪卡和老磁带哦~',
      '快帮咱们省冲上全国小卖部人气第一！',
      '手指在竹筐里划拉拨开就能找到啦！'
    ];
    var lineIdx = 0;
    els.mascotCanvas.addEventListener('click', function () {
      AudioSys.ensureCtx();
      AudioSys.playGooseHonk(true);
      state.mascotHonkTimer = 1;
      lineIdx = (lineIdx + 1) % gooseLines.length;
      els.mascotSpeech.textContent = gooseLines[lineIdx];
    });

    els.btnProvincePick.addEventListener('click', openProvinceModal);
    els.btnChangeProvince2.addEventListener('click', openProvinceModal);

    els.btnOpenDex.addEventListener('click', function () { openDexAndSkinsModal('dex'); });
    els.btnOpenSkins.addEventListener('click', function () { openDexAndSkinsModal('skins'); });
    els.btnGameDex.addEventListener('click', function () { openDexAndSkinsModal('dex'); });
    els.tabBtnDex.addEventListener('click', function () { AudioSys.playClick(); switchDexTab('dex'); });
    els.tabBtnSkins.addEventListener('click', function () { AudioSys.playClick(); switchDexTab('skins'); });

    els.btnGameTheme.addEventListener('click', openThemeModal);

    var closeBtns = document.querySelectorAll('[data-close]');
    for (var i = 0; i < closeBtns.length; i++) {
      closeBtns[i].addEventListener('click', function (ev) {
        AudioSys.playClick();
        var targetId = ev.currentTarget.getAttribute('data-close');
        if (els[targetId]) els[targetId].classList.add('hidden');
        state.pausedForModal = false;
      });
    }

    els.btnStartGame.addEventListener('click', function () {
      AudioSys.ensureCtx();
      tryRequestMotionPermission();
      startLevel(state.level, false);
    });
    els.btnReplayLv1.addEventListener('click', function () {
      AudioSys.ensureCtx();
      tryRequestMotionPermission();
      startLevel(1, false);
    });

    function backToHome() {
      AudioSys.playClick();
      if (state.winTimerId) {
        clearTimeout(state.winTimerId);
        state.winTimerId = null;
      }
      state.levelRunToken = (state.levelRunToken || 0) + 1;
      closeAllModals();
      state.playing = false;
      state.screen = 'home';
      els.gameScreen.classList.remove('active');
      els.homeScreen.classList.add('active');
      refreshHomeUI();
      syncCloudLeaderboard();
    }
    els.btnBackHome.addEventListener('click', backToHome);
    els.btnGiveUpHome.addEventListener('click', backToHome);
    els.btnWinHome.addEventListener('click', backToHome);

    if (els.orderBanner) {
      els.orderBanner.addEventListener('click', function () {
        openShopModal('orders');
      });
    }

    if (els.btnOpenShopHome) {
      els.btnOpenShopHome.addEventListener('click', function () {
        openShopModal(countClaimablePassRewards() > 0 && !hasAffordableFacility() ? 'pass' : 'shop');
      });
    }
    if (els.btnHomeCoinPill) els.btnHomeCoinPill.addEventListener('click', function () { openShopModal('shop'); });
    if (els.btnHudShop) els.btnHudShop.addEventListener('click', function () { openShopModal('orders'); });
    if (els.btnWinOpenShop) {
      els.btnWinOpenShop.addEventListener('click', function () {
        els.winModal.classList.add('hidden');
        openShopModal('shop');
      });
    }
    if (els.tabBtnShop) els.tabBtnShop.addEventListener('click', function () { AudioSys.playClick(); switchShopTab('shop'); });
    if (els.tabBtnOrders) els.tabBtnOrders.addEventListener('click', function () { AudioSys.playClick(); switchShopTab('orders'); });
    if (els.tabBtnPass) els.tabBtnPass.addEventListener('click', function () { AudioSys.playClick(); switchShopTab('pass'); });

    if (els.btnClaimOffline) {
      els.btnClaimOffline.addEventListener('click', function () {
        var amt = Math.floor(state.offlineBank);
        if (amt <= 0) {
          showToast('先添置升级店铺设施，存钱罐就会每分钟自动产币啦！');
          return;
        }
        state.offlineBank -= amt;
        lsSet(LS_KEYS.OFFLINE_BANK, state.offlineBank.toFixed(2));
        addCoins(amt);
        AudioSys.playCoin();
        renderShopFacilitiesPanel();
        showToast('💰 已从营业存钱罐收取 +' + amt + ' 🪙 怀旧游戏币！');
      });
    }
    if (els.btnClaimOffline2x) {
      els.btnClaimOffline2x.addEventListener('click', function () {
        var amt = Math.floor(state.offlineBank);
        if (amt <= 0) {
          showToast('存钱罐正在积累中，稍后再来双倍领取吧~');
          return;
        }
        openSimulatedRewardedAd('💰 存钱罐营业收益双倍领', 'shopOfflineDouble', function () {
          var gain = amt * 2;
          state.offlineBank = Math.max(0, state.offlineBank - amt);
          lsSet(LS_KEYS.OFFLINE_BANK, state.offlineBank.toFixed(2));
          if (state.screen === 'game') state.pausedForModal = true;
          addCoins(gain);
          AudioSys.playUpgrade();
          renderShopFacilitiesPanel();
          showToast('🎉 双倍营业额到账：+' + gain + ' 🪙！');
        }, false);
      });
    }
    if (els.btnUnlockGoldPass) els.btnUnlockGoldPass.addEventListener('click', triggerUnlockGoldPass);
    if (els.btnClaimAllPass) els.btnClaimAllPass.addEventListener('click', claimAllPassRewards);

    // 限次轻颠筐按钮
    els.btnQuickShake.addEventListener('click', function () {
      AudioSys.ensureCtx();
      if (state.freeShakesLeft <= 0) {
        AudioSys.playBlocked();
        showToast('本关免费颠筐次数已用完（限 ' + state.maxFreeShakes + ' 次），请用手拨开或用强力颠筐！', 1600);
        return;
      }
      if (state.quickShakeCooldown > 0) {
        showToast('手腕休息一下，' + state.quickShakeCooldown.toFixed(1) + '秒后可再颠~', 1100);
        return;
      }
      state.freeShakesLeft -= 1;
      state.quickShakeCooldown = getQuickShakeMaxCooldown();
      execBasketToss(false);
    });

    els.boosterMoveOut.addEventListener('click', useBoosterMoveOut);
    els.boosterAutoMatch.addEventListener('click', useBoosterAutoMatch);
    els.boosterSuperToss.addEventListener('click', useBoosterSuperToss);
    els.boosterRevive.addEventListener('click', useBoosterReviveToolbar);

    els.btnWatchReviveAd.addEventListener('click', function () {
      if (state.boosterUses.revive <= 0) {
        showToast('本关唯一 1 次复活已使用，请重新开始本关~');
        return;
      }
      var title = state.reviveReason === 'timeout' ? '⏱️ 超时急救（+35秒）' : '💖 满槽复活（退回 3 格）';
      openSimulatedRewardedAd(title, 'reviveModal', function () {
        executeReviveMoveBack(state.reviveReason);
      }, true);
    });
    els.btnGiveUpRetry.addEventListener('click', function () {
      AudioSys.playClick();
      startLevel(state.activeLevelPlaying || state.level, true);
    });

    els.btnNextLevel.addEventListener('click', function () {
      AudioSys.playClick();
      startLevel(state.level, false);
    });

    window.addEventListener('resize', function () {
      if (state.screen === 'game') resizeGameCanvases();
    });

    bindCanvasInput();
    bindDeviceMotion();

    window.__marketHandleBack = function () {
      var modalIds = ['adModal', 'provinceModal', 'themeModal', 'dexModal', 'shopModal', 'reviveModal', 'winModal'];
      for (var i = 0; i < modalIds.length; i++) {
        var el = els[modalIds[i]];
        if (el && !el.classList.contains('hidden')) {
          closeAllModals();
          return true;
        }
      }
      if (state.screen === 'game') {
        if (state.winTimerId) {
          clearTimeout(state.winTimerId);
          state.winTimerId = null;
        }
        state.levelRunToken = (state.levelRunToken || 0) + 1;
        closeAllModals();
        state.playing = false;
        state.screen = 'home';
        els.gameScreen.classList.remove('active');
        els.homeScreen.classList.add('active');
        refreshHomeUI();
        syncCloudLeaderboard();
        return true;
      }
      return false;
    };
  }

  var lastFrameMs = 0;
  function mainLoop(ts) {
    if (!lastFrameMs) lastFrameMs = ts;
    var dt = Math.min(0.05, Math.max(0.001, (ts - lastFrameMs) / 1000));
    lastFrameMs = ts;
    var timeSec = ts / 1000;

    if (state.screen === 'game') {
      if (!state.pausedForModal) updatePhysics(dt);
      renderGameCanvas();
      renderSlotCanvas();
    }

    var ratePerMin = getTotalPassiveRatePerMin();
    if (ratePerMin > 0) {
      var prevFloor = Math.floor(state.offlineBank);
      state.offlineBank = Math.min(9999, state.offlineBank + (ratePerMin / 60) * dt);
      if (Math.floor(state.offlineBank) !== prevFloor) syncCurrencyUI();
      var nowMs = Date.now();
      if (nowMs - state.lastBankSaveAt > 3500) {
        state.lastBankSaveAt = nowMs;
        lsSet(LS_KEYS.OFFLINE_BANK, state.offlineBank.toFixed(2));
        lsSet(LS_KEYS.LAST_TICK_TS, nowMs);
      }
    }

    renderConfettiAndMascots(timeSec, dt);
    requestAnimationFrame(mainLoop);
  }

  function bootstrap() {
    if (window.MatrixSDK && typeof window.MatrixSDK.init === 'function') {
      window.MatrixSDK.init({
        appId: '05-goose-market',
        appName: '翻翻小卖部 · 童年杂货铺',
        accent: '#e84838',
        showFloatingPill: false
      });
    }

    cacheDom();
    initOfflineEarnings();
    bindEvents();
    refreshHomeUI();
    syncCloudLeaderboard();
    requestAnimationFrame(mainLoop);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', bootstrap);
  } else {
    bootstrap();
  }
})();
