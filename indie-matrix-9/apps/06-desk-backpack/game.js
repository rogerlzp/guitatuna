(function () {
  "use strict";

  const SAVE_KEY = "im9_06_save_v1";
  const BEST_WAVE_KEY = "im9_06_best_wave";
  const META_SAVE_KEY = "im9_06_meta_v2";

  const WEAPONS_DB = window.WEAPONS_DB;
  const WEAPONS_ORDER = window.WEAPONS_ORDER;
  const TIER_INFO = window.TIER_INFO;
  const ENEMIES_DB = window.ENEMIES_DB;
  const PERKS_DB = window.PERKS_DB;
  const SPONSOR_ADS = window.SPONSOR_ADS;
  const CORP_RANKS = window.CORP_RANKS;
  const TALENTS_DB = window.TALENTS_DB;
  const MetaHelper = window.MetaHelper;
  const GridMath = window.GridMath;
  const DeskAudio = window.DeskAudio;

  /* ==================== MatrixSDK 增长埋点与云端排行榜初始化 ==================== */
  if (window.MatrixSDK) {
    window.MatrixSDK.init({
      appId: "06-desk-backpack",
      appName: "工位背包保卫战",
      accent: "#f59e0b",
      showFloatingPill: false
    });
  }

  function trackAhaMoment(trigger, extra) {
    if (window.MatrixSDK && typeof window.MatrixSDK.track === "function") {
      window.MatrixSDK.track(
        "aha_moment",
        Object.assign({ trigger: trigger || "gameplay" }, extra || {})
      );
    }
  }

  function trackAdWatched(placement) {
    if (window.MatrixSDK && typeof window.MatrixSDK.track === "function") {
      window.MatrixSDK.track("ad_watched", {
        placement: placement || "rewarded_video",
        wave: state ? state.wave : 1
      });
    }
  }

  /* ==================== DOM 引用 ==================== */
  const elApp = document.getElementById("app");
  const elBattleSection = document.getElementById("battle-section");
  const canvas = document.getElementById("battle-canvas");
  const ctx = canvas.getContext("2d");

  const elWaveBadge = document.getElementById("wave-badge");
  const elRankHudBtn = document.getElementById("rank-hud-btn");
  const elEnemyCounter = document.getElementById("enemy-counter");
  const elGoldPill = document.getElementById("gold-pill");
  const elGoldVal = document.getElementById("gold-val");
  const elSpeedBtn = document.getElementById("speed-btn");
  const elLeaderboardHudBtn = document.getElementById("leaderboard-hud-btn");
  const elCodexBtn = document.getElementById("codex-btn");
  const elSoundBtn = document.getElementById("sound-btn");

  const elMetaCurrencyStrip = document.getElementById("meta-currency-strip");
  const elHudVoucherVal = document.getElementById("hud-voucher-val");
  const elHudDiamondVal = document.getElementById("hud-diamond-val");
  const elHudPowerVal = document.getElementById("hud-power-val");

  const elBossBarWrap = document.getElementById("boss-bar-wrap");
  const elBossTitle = document.getElementById("boss-title");
  const elBossHpFill = document.getElementById("boss-hp-fill");
  const elBattleBanner = document.getElementById("battle-banner");

  const elHpText = document.getElementById("hp-text");
  const elHpFill = document.getElementById("hp-fill");
  const elShieldFill = document.getElementById("shield-fill");
  const elShieldPill = document.getElementById("shield-pill");

  const elBackpackSection = document.getElementById("backpack-section");
  const elSlotCount = document.getElementById("slot-count");
  const elExpandTokenBtn = document.getElementById("expand-token-btn");
  const elExpandTokenVal = document.getElementById("expand-token-val");
  const elOpenMetaBtn = document.getElementById("open-meta-btn");
  const elMetaRedDot = document.getElementById("meta-red-dot");
  const elAdExpandBtn = document.getElementById("ad-expand-btn");
  const elSmartHintBtn = document.getElementById("smart-hint-btn");

  const elGridStage = document.getElementById("grid-stage");
  const elBackpackGrid = document.getElementById("backpack-grid");
  const elItemsLayer = document.getElementById("items-layer");
  const elPreviewLayer = document.getElementById("preview-layer");

  const elInspName = document.getElementById("insp-name");
  const elInspDesc = document.getElementById("insp-desc");
  const elInspBuffs = document.getElementById("insp-buffs");
  const elRotateSelectedBtn = document.getElementById("rotate-selected-btn");
  const elRecycleZone = document.getElementById("recycle-zone");
  const elRecycleText = document.getElementById("recycle-text");

  const elShopSlots = document.getElementById("shop-slots");
  const elRefreshShopBtn = document.getElementById("refresh-shop-btn");
  const elRefreshCostText = document.getElementById("refresh-cost-text");
  const elAdEpicShopBtn = document.getElementById("ad-epic-shop-btn");
  const elStartWaveBtn = document.getElementById("start-wave-btn");
  const elStartWaveLabel = document.getElementById("start-wave-label");
  const elStartWaveSub = document.getElementById("start-wave-sub");

  const elDragGhost = document.getElementById("drag-ghost");
  const elToast = document.getElementById("toast");

  const elPerkModal = document.getElementById("perk-modal");
  const elPerkList = document.getElementById("perk-list");

  const elAdModal = document.getElementById("ad-modal");
  const elAdTimerPill = document.getElementById("ad-timer-pill");
  const elAdVisualIcon = document.getElementById("ad-visual-icon");
  const elAdSlogan = document.getElementById("ad-slogan");
  const elAdRewardPreview = document.getElementById("ad-reward-preview");
  const elAdProgressFill = document.getElementById("ad-progress-fill");
  const elAdClaimBtn = document.getElementById("ad-claim-btn");
  const elAdCancelBtn = document.getElementById("ad-cancel-btn");

  const elGameoverModal = document.getElementById("gameover-modal");
  const elGameoverDesc = document.getElementById("gameover-desc");
  const elGameoverMetaBox = document.getElementById("gameover-meta-box");
  const elAdReviveBtn = document.getElementById("ad-revive-btn");
  const elGameoverMetaBtn = document.getElementById("gameover-meta-btn");
  const elRestartBtn = document.getElementById("restart-btn");

  const elVictoryModal = document.getElementById("victory-modal");
  const elVictoryDesc = document.getElementById("victory-desc");
  const elVictoryMetaBox = document.getElementById("victory-meta-box");
  const elEndlessBtn = document.getElementById("endless-btn");
  const elVictoryMetaBtn = document.getElementById("victory-meta-btn");
  const elVictoryRestartBtn = document.getElementById("victory-restart-btn");

  const elCodexModal = document.getElementById("codex-modal");
  const elCodexCloseBtn = document.getElementById("codex-close-btn");
  const elCodexGrid = document.getElementById("codex-grid");
  const elBestRecordText = document.getElementById("best-record-text");
  const elHardResetBtn = document.getElementById("hard-reset-btn");

  const elMetaModal = document.getElementById("meta-modal");
  const elMetaCloseBtn = document.getElementById("meta-close-btn");
  const elMetaVoucherVal = document.getElementById("meta-voucher-val");
  const elMetaDiamondVal = document.getElementById("meta-diamond-val");
  const elMetaPowerVal = document.getElementById("meta-power-val");
  const elMetaTabs = document.getElementById("meta-tabs");
  const elMetaPaneTalent = document.getElementById("meta-pane-talent");
  const elMetaPaneGacha = document.getElementById("meta-pane-gacha");
  const elMetaPaneLeaderboard = document.getElementById("meta-pane-leaderboard");
  const elRankStepper = document.getElementById("rank-stepper");
  const elRankCurLabel = document.getElementById("rank-cur-label");
  const elRankNextLabel = document.getElementById("rank-next-label");
  const elRankProgFill = document.getElementById("rank-prog-fill");
  const elTalentList = document.getElementById("talent-list");
  const elGachaResultTray = document.getElementById("gacha-result-tray");
  const elGachaAdBtn = document.getElementById("gacha-ad-btn");
  const elGachaOneBtn = document.getElementById("gacha-one-btn");
  const elGachaTenBtn = document.getElementById("gacha-ten-btn");
  const elUpgradeAllWeaponsBtn = document.getElementById("upgrade-all-weapons-btn");
  const elWeaponMasteryGrid = document.getElementById("weapon-mastery-grid");
  const elLbNicknameInput = document.getElementById("lb-nickname-input");
  const elLbSyncBtn = document.getElementById("lb-sync-btn");
  const elLbMyBanner = document.getElementById("lb-my-banner");
  const elLbList = document.getElementById("lb-list");

  /* ==================== 核心状态 ==================== */
  let nextUid = 100;
  function genId() {
    nextUid += 1;
    return "wp_" + nextUid + "_" + Math.floor(Math.random() * 9999);
  }

  function createInitialUnlocked() {
    // 5x5 网格，初始激活正中央 3x3 (r:1..3, c:1..3)，周围 16 格为灰色待解锁槽
    const g = [];
    for (let r = 0; r < 5; r++) {
      const row = [];
      for (let c = 0; c < 5; c++) {
        row.push(r >= 1 && r <= 3 && c >= 1 && c <= 3);
      }
      g.push(row);
    }
    return g;
  }

  function createDefaultMeta() {
    const stars = {};
    const shards = {};
    for (let i = 0; i < WEAPONS_ORDER.length; i++) {
      stars[WEAPONS_ORDER[i]] = 1;
      shards[WEAPONS_ORDER[i]] = 0;
    }
    const randCode = Math.floor(1000 + Math.random() * 9000);
    return {
      vouchers: 35,
      diamonds: 600,
      playerKey: "desk_u_" + Date.now().toString(36) + "_" + randCode,
      nickname: "工位战神#" + randCode,
      firstMergeDone: false,
      talents: {
        init_gold: 0,
        max_shield: 0,
        crit_dmg: 0,
        lucky_merge: 0,
        coffee_aura: 0,
        free_refresh: 0
      },
      weaponStars: stars,
      weaponShards: shards
    };
  }

  let meta = createDefaultMeta();

  function saveMeta() {
    try {
      localStorage.setItem(META_SAVE_KEY, JSON.stringify(meta));
    } catch (e) {}
  }

  function loadMeta() {
    try {
      const raw = localStorage.getItem(META_SAVE_KEY);
      if (!raw) return;
      const d = JSON.parse(raw);
      if (!d || typeof d !== "object") return;
      if (typeof d.vouchers === "number") meta.vouchers = d.vouchers;
      if (typeof d.diamonds === "number") meta.diamonds = d.diamonds;
      if (d.playerKey) meta.playerKey = d.playerKey;
      if (d.nickname) meta.nickname = d.nickname;
      meta.firstMergeDone = !!d.firstMergeDone;
      if (d.talents && typeof d.talents === "object") {
        meta.talents = Object.assign(meta.talents, d.talents);
      }
      if (d.weaponStars && typeof d.weaponStars === "object") {
        meta.weaponStars = Object.assign(meta.weaponStars, d.weaponStars);
      }
      if (d.weaponShards && typeof d.weaponShards === "object") {
        meta.weaponShards = Object.assign(meta.weaponShards, d.weaponShards);
      }
    } catch (e) {}
  }

  function createDefaultState() {
    const initGoldBonus = ((meta && meta.talents && meta.talents.init_gold) || 0) * 30;
    const bonusHp = ((meta && meta.talents && meta.talents.max_shield) || 0) * 15;
    const freeRef = (meta && meta.talents && meta.talents.free_refresh) || 0;
    const starterItems = [
      {
        id: genId(),
        type: "americano",
        level: 1,
        r: 2,
        c: 1,
        rotation: 0,
        investedGold: 10
      },
      {
        id: genId(),
        type: "keyboard",
        level: 1,
        r: 2,
        c: 2,
        rotation: 0,
        investedGold: 16
      }
    ];
    return {
      wave: 1,
      endlessMode: false,
      gold: 42 + initGoldBonus,
      hp: 100 + bonusHp,
      maxHp: 100 + bonusHp,
      shield: 0,
      speedMul: 1,
      expandTokens: 0,
      refreshCount: 0,
      freeRefreshesLeft: freeRef,
      firstMergeInRun: false,
      unlocked: createInitialUnlocked(),
      items: starterItems,
      shop: [
        { type: "americano", level: 1, price: 10, rotation: 0, sold: false },
        { type: "cactus", level: 1, price: 11, rotation: 0, sold: false },
        { type: "charger", level: 1, price: 15, rotation: 0, sold: false }
      ],
      perks: {}
    };
  }

  let state = createDefaultState();
  let bestWave = parseInt(localStorage.getItem(BEST_WAVE_KEY) || "1", 10) || 1;
  let selectedItemId = null;
  let hintState = { ids: [], layout: null, expiresAt: 0 };
  let synergyMap = {};
  let gridGeom = { innerSize: 202, gap: 3, cell: 38, step: 41 };

  // 战斗运行时状态
  const battle = {
    active: false,
    paused: false,
    elapsed: 0,
    plan: null,
    spawnIdx: 0,
    enemies: [],
    bullets: [],
    shockwaves: [],
    bombs: [],
    floatTexts: [],
    particles: [],
    weaponTimers: {},
    shakeTime: 0,
    shakeMag: 0
  };

  /* ==================== 本地存档 ==================== */
  function saveGame() {
    try {
      const payload = {
        wave: state.wave,
        endlessMode: state.endlessMode,
        gold: state.gold,
        hp: state.hp,
        maxHp: state.maxHp,
        expandTokens: state.expandTokens,
        refreshCount: state.refreshCount,
        freeRefreshesLeft: state.freeRefreshesLeft || 0,
        firstMergeInRun: !!state.firstMergeInRun,
        unlocked: state.unlocked,
        items: state.items,
        shop: state.shop,
        perks: state.perks
      };
      localStorage.setItem(SAVE_KEY, JSON.stringify(payload));
      if (state.wave > bestWave) {
        bestWave = state.wave;
        localStorage.setItem(BEST_WAVE_KEY, String(bestWave));
      }
    } catch (e) {}
  }

  function loadGame() {
    try {
      const raw = localStorage.getItem(SAVE_KEY);
      if (!raw) return;
      const data = JSON.parse(raw);
      if (!data || !Array.isArray(data.unlocked) || !Array.isArray(data.items)) return;
      state.wave = Math.max(1, data.wave || 1);
      state.endlessMode = !!data.endlessMode;
      state.gold = typeof data.gold === "number" ? data.gold : 42;
      const minMaxHp = 100 + ((meta && meta.talents && meta.talents.max_shield) || 0) * 15;
      state.maxHp = Math.max(minMaxHp, data.maxHp || 100);
      state.hp = Math.max(1, Math.min(state.maxHp, data.hp || state.maxHp));
      state.shield = 0;
      state.expandTokens = data.expandTokens || 0;
      state.refreshCount = data.refreshCount || 0;
      state.freeRefreshesLeft =
        typeof data.freeRefreshesLeft === "number"
          ? data.freeRefreshesLeft
          : (meta.talents && meta.talents.free_refresh) || 0;
      state.firstMergeInRun = !!data.firstMergeInRun;
      state.unlocked = data.unlocked;
      state.items = data.items;
      state.shop = Array.isArray(data.shop) && data.shop.length === 3 ? data.shop : state.shop;
      state.perks = data.perks || {};
    } catch (e) {}
  }

  /* ==================== UI 轻提示与横幅 ==================== */
  let toastTimer = null;
  function showToast(msg, durationMs) {
    elToast.textContent = msg;
    elToast.classList.remove("hidden");
    if (toastTimer) clearTimeout(toastTimer);
    toastTimer = setTimeout(function () {
      elToast.classList.add("hidden");
    }, durationMs || 2100);
  }

  let bannerTimer = null;
  function showBattleBanner(msg, durationMs) {
    elBattleBanner.textContent = msg;
    elBattleBanner.classList.remove("hidden");
    if (bannerTimer) clearTimeout(bannerTimer);
    bannerTimer = setTimeout(function () {
      elBattleBanner.classList.add("hidden");
    }, durationMs || 1900);
  }

  function bumpGoldAnim() {
    elGoldPill.classList.remove("bump");
    void elGoldPill.offsetWidth;
    elGoldPill.classList.add("bump");
  }

  /* ==================== 尺寸自适应 ==================== */
  let canvasW = 360;
  let canvasH = 260;

  function resizeAll() {
    // 计算下半屏可分配给 5x5 背包矩阵的最佳正方形边长
    const bpRect = elBackpackSection.getBoundingClientRect();
    const toolbarH = 28;
    const shopH = elShopSlots.offsetHeight || 76;
    const ctrlH = 44;
    const paddingsAndGaps = 30;
    const availH = Math.max(152, bpRect.height - toolbarH - shopH - ctrlH - paddingsAndGaps);
    const availW = Math.max(152, bpRect.width - 122);
    const gridPx = Math.floor(Math.min(availH, availW, 248));
    document.documentElement.style.setProperty("--grid-size", gridPx + "px");

    const innerSize = gridPx - 12; // 2px border*2 + 4px padding*2
    const gap = 3;
    const cell = (innerSize - gap * 4) / 5;
    gridGeom = {
      innerSize: innerSize,
      gap: gap,
      cell: cell,
      step: cell + gap
    };

    // 设置战场 Canvas 高清分辨率
    const bRect = elBattleSection.getBoundingClientRect();
    canvasW = Math.max(280, Math.floor(bRect.width));
    canvasH = Math.max(180, Math.floor(bRect.height));
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    canvas.width = Math.floor(canvasW * dpr);
    canvas.height = Math.floor(canvasH * dpr);
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

    renderAll();
  }

  /* ==================== 网格辅助与校验逻辑 ==================== */
  function countUnlockedSlots() {
    let n = 0;
    for (let r = 0; r < 5; r++) {
      for (let c = 0; c < 5; c++) {
        if (state.unlocked[r][c]) n++;
      }
    }
    return n;
  }

  function isCellUnlockableCandidate(r, c) {
    if (state.unlocked[r][c]) return false;
    const dirs = [
      [-1, 0],
      [1, 0],
      [0, -1],
      [0, 1]
    ];
    for (let i = 0; i < dirs.length; i++) {
      const nr = r + dirs[i][0];
      const nc = c + dirs[i][1];
      if (nr >= 0 && nr < 5 && nc >= 0 && nc < 5 && state.unlocked[nr][nc]) {
        return true;
      }
    }
    return false;
  }

  function unlockSmartAdjacentCells(count) {
    let unlockedNow = 0;
    for (let step = 0; step < count; step++) {
      const candidates = [];
      for (let r = 0; r < 5; r++) {
        for (let c = 0; c < 5; c++) {
          if (isCellUnlockableCandidate(r, c)) {
            // 优先解锁靠近中心、能凑齐矩形的格子
            let adjActive = 0;
            if (r > 0 && state.unlocked[r - 1][c]) adjActive++;
            if (r < 4 && state.unlocked[r + 1][c]) adjActive++;
            if (c > 0 && state.unlocked[r][c - 1]) adjActive++;
            if (c < 4 && state.unlocked[r][c + 1]) adjActive++;
            const distCenter = Math.abs(r - 2) + Math.abs(c - 2);
            candidates.push({ r: r, c: c, score: adjActive * 10 - distCenter });
          }
        }
      }
      if (candidates.length === 0) break;
      candidates.sort(function (a, b) {
        return b.score - a.score;
      });
      const pick = candidates[0];
      state.unlocked[pick.r][pick.c] = true;
      unlockedNow++;
    }
    return unlockedNow;
  }

  function buildGridItemMap(ignoreItemId) {
    const map = [
      [null, null, null, null, null],
      [null, null, null, null, null],
      [null, null, null, null, null],
      [null, null, null, null, null],
      [null, null, null, null, null]
    ];
    for (let i = 0; i < state.items.length; i++) {
      const it = state.items[i];
      if (it.id === ignoreItemId) continue;
      const coords = GridMath.getItemOccupiedCoords(it);
      for (let k = 0; k < coords.length; k++) {
        const rr = coords[k][0];
        const cc = coords[k][1];
        if (rr >= 0 && rr < 5 && cc >= 0 && cc < 5) {
          map[rr][cc] = it;
        }
      }
    }
    return map;
  }

  function getItemAtCell(r, c) {
    if (r < 0 || r >= 5 || c < 0 || c >= 5) return null;
    const map = buildGridItemMap(null);
    return map[r][c];
  }

  function checkPlacement(typeId, level, rotation, anchorR, anchorC, ignoreItemId, hoverR, hoverC) {
    const relCells = GridMath.getRotatedCells(typeId, rotation);
    const map = buildGridItemMap(ignoreItemId);

    // 1) 优先检测手指直接悬停处是否触发同种同等级二合一！
    if (hoverR >= 0 && hoverR < 5 && hoverC >= 0 && hoverC < 5) {
      const hoveredItem = map[hoverR][hoverC];
      if (
        hoveredItem &&
        hoveredItem.type === typeId &&
        hoveredItem.level === level &&
        hoveredItem.level < 5
      ) {
        return {
          mode: "merge",
          targetItem: hoveredItem,
          cells: GridMath.getItemOccupiedCoords(hoveredItem)
        };
      }
    }

    // 2) 检测多联骨牌占用的所有目标格
    const absCells = [];
    let allInBoundsAndUnlocked = true;
    const overlappedItemsMap = {};

    for (let i = 0; i < relCells.length; i++) {
      const rr = anchorR + relCells[i][0];
      const cc = anchorC + relCells[i][1];
      absCells.push([rr, cc]);
      if (rr < 0 || rr >= 5 || cc < 0 || cc >= 5 || !state.unlocked[rr][cc]) {
        allInBoundsAndUnlocked = false;
      } else if (map[rr][cc]) {
        overlappedItemsMap[map[rr][cc].id] = map[rr][cc];
      }
    }

    const overlappedList = Object.keys(overlappedItemsMap).map(function (k) {
      return overlappedItemsMap[k];
    });

    // 若唯一重叠一件同种同等级装备，同样判定为丝滑二合一！
    if (
      overlappedList.length === 1 &&
      overlappedList[0].type === typeId &&
      overlappedList[0].level === level &&
      overlappedList[0].level < 5
    ) {
      return {
        mode: "merge",
        targetItem: overlappedList[0],
        cells: GridMath.getItemOccupiedCoords(overlappedList[0])
      };
    }

    if (allInBoundsAndUnlocked && overlappedList.length === 0) {
      return {
        mode: "place",
        anchorR: anchorR,
        anchorC: anchorC,
        cells: absCells
      };
    }

    // 3) 若从背包内部拖拽且仅压住 1 件其他装备，检测能否一键互换位置
    if (allInBoundsAndUnlocked && ignoreItemId && overlappedList.length === 1) {
      const movingOrig = state.items.find(function (x) {
        return x.id === ignoreItemId;
      });
      const other = overlappedList[0];
      if (movingOrig) {
        const swapPos = findSwapSpotForOther(other, movingOrig, anchorR, anchorC, rotation);
        if (swapPos) {
          return {
            mode: "swap",
            anchorR: anchorR,
            anchorC: anchorC,
            otherItem: other,
            otherNewR: swapPos.r,
            otherNewC: swapPos.c,
            cells: absCells
          };
        }
      }
    }

    return {
      mode: "invalid",
      cells: absCells
    };
  }

  function findSwapSpotForOther(otherItem, movingItem, newMoveR, newMoveC, newMoveRot) {
    // 构造放好 movingItem 后的占用表，看 otherItem 能否放入原附近空位
    const blocked = {};
    for (let i = 0; i < state.items.length; i++) {
      const it = state.items[i];
      if (it.id === movingItem.id || it.id === otherItem.id) continue;
      const cs = GridMath.getItemOccupiedCoords(it);
      for (let k = 0; k < cs.length; k++) {
        blocked[cs[k][0] + "," + cs[k][1]] = true;
      }
    }
    const moveCells = GridMath.getRotatedCells(movingItem.type, newMoveRot);
    for (let k = 0; k < moveCells.length; k++) {
      blocked[newMoveR + moveCells[k][0] + "," + (newMoveC + moveCells[k][1])] = true;
    }

    const otherRel = GridMath.getRotatedCells(otherItem.type, otherItem.rotation);
    // 优先尝试 movingItem 的旧锚点，再扫描全图可用锚点
    const candidates = [{ r: movingItem.r, c: movingItem.c }];
    for (let r = 0; r < 5; r++) {
      for (let c = 0; c < 5; c++) {
        candidates.push({ r: r, c: c });
      }
    }
    for (let idx = 0; idx < candidates.length; idx++) {
      const cand = candidates[idx];
      let ok = true;
      for (let k = 0; k < otherRel.length; k++) {
        const rr = cand.r + otherRel[k][0];
        const cc = cand.c + otherRel[k][1];
        if (rr < 0 || rr >= 5 || cc < 0 || cc >= 5 || !state.unlocked[rr][cc] || blocked[rr + "," + cc]) {
          ok = false;
          break;
        }
      }
      if (ok) return cand;
    }
    return null;
  }

  function tryRotatePlacedItem(item) {
    if (battle.active) {
      showToast("⚔️ 迎战中无法调整，本波结束即可整理！");
      return false;
    }
    if (!GridMath.isRotatable(item.type)) {
      showToast("💡 该装备为对称造型，无需旋转");
      return false;
    }
    const nextRot = ((item.rotation || 0) + 1) % 4;
    const rel = GridMath.getRotatedCells(item.type, nextRot);
    const map = buildGridItemMap(item.id);

    // 先测原锚点，再测周围偏移，保证靠边装备也能丝滑 90° 旋转！
    const offsets = [
      [0, 0],
      [0, -1],
      [-1, 0],
      [0, 1],
      [1, 0],
      [-1, -1],
      [-1, 1],
      [1, -1],
      [1, 1]
    ];
    for (let i = 0; i < offsets.length; i++) {
      const tr = item.r + offsets[i][0];
      const tc = item.c + offsets[i][1];
      let valid = true;
      for (let k = 0; k < rel.length; k++) {
        const rr = tr + rel[k][0];
        const cc = tc + rel[k][1];
        if (rr < 0 || rr >= 5 || cc < 0 || cc >= 5 || !state.unlocked[rr][cc] || map[rr][cc]) {
          valid = false;
          break;
        }
      }
      if (valid) {
        item.rotation = nextRot;
        item.r = tr;
        item.c = tc;
        DeskAudio.playRotate();
        saveGame();
        renderAll();
        return true;
      }
    }
    DeskAudio.playError();
    showToast("周围格子已满，拖出空位或合成后再旋转");
    return false;
  }

  function getSellValue(item) {
    const base = item.investedGold || WEAPONS_DB[item.type].price * Math.pow(2, item.level - 1);
    return Math.max(5, Math.round(base * 0.72));
  }

  /* ==================== 商店生成与刷新 ==================== */
  function getRefreshCost() {
    if ((state.freeRefreshesLeft || 0) > 0) return 0;
    const raw = 5 + Math.min(6, Math.floor(state.wave / 3));
    return state.perks.shopDiscount ? Math.max(1, Math.floor(raw * 0.5)) : raw;
  }

  function hasAnyMetaActionAvailable() {
    for (let i = 0; i < TALENTS_DB.length; i++) {
      const t = TALENTS_DB[i];
      const lv = (meta.talents && meta.talents[t.id]) || 0;
      if (lv < t.maxLv && meta.vouchers >= t.costs[lv]) return true;
    }
    if (meta.diamonds >= 60) return true;
    for (let i = 0; i < WEAPONS_ORDER.length; i++) {
      const wId = WEAPONS_ORDER[i];
      const st = MetaHelper.getWeaponMetaStar(wId, meta);
      const cost = MetaHelper.getShardCostForNextStar(st);
      if (st < 10 && (meta.weaponShards[wId] || 0) >= cost) return true;
    }
    return false;
  }

  function getMaxShieldCap() {
    const shLv = (meta && meta.talents && meta.talents.max_shield) || 0;
    return Math.round(state.maxHp * (1.25 + shLv * 0.35));
  }

  function applyMergeUpgradeToTarget(target) {
    const luckyLv = (meta && meta.talents && meta.talents.lucky_merge) || 0;
    const jumpChance = luckyLv * 0.1;
    let jumped = false;
    if (target.level <= 3 && jumpChance > 0 && Math.random() < jumpChance) {
      target.level = Math.min(5, target.level + 2);
      jumped = true;
    } else {
      target.level = Math.min(5, target.level + 1);
    }
    target._justMerged = true;

    if (!meta.firstMergeDone || !state.firstMergeInRun) {
      meta.firstMergeDone = true;
      state.firstMergeInRun = true;
      saveMeta();
      trackAhaMoment("first_merge", { weapon: target.type, newLevel: target.level });
    }
    return jumped;
  }

  function rollShopSlots(forceEpicFree) {
    const slots = [];
    for (let i = 0; i < 3; i++) {
      let type = WEAPONS_ORDER[Math.floor(Math.random() * WEAPONS_ORDER.length)];
      if (forceEpicFree && i === 0) {
        // 必出史诗优先挑选主力输出或控制神装
        const epicPool = ["keyboard", "pan", "headphones", "printer", "americano", "cactus"];
        type = epicPool[Math.floor(Math.random() * epicPool.length)];
        slots.push({
          type: type,
          level: 4,
          price: 0,
          isFreeEpic: true,
          rotation: 0,
          sold: false
        });
        continue;
      }

      let level = 1;
      const r = Math.random();
      if (forceEpicFree && i === 1) {
        level = 3;
      } else if (state.wave >= 6 && r < 0.14) {
        level = 3;
      } else if (state.wave >= 3 && r < 0.34) {
        level = 2;
      }

      const basePrice = WEAPONS_DB[type].price * Math.pow(1.85, level - 1);
      const price = forceEpicFree && i === 1 ? Math.round(basePrice * 0.6) : Math.round(basePrice);
      slots.push({
        type: type,
        level: level,
        price: price,
        rotation: 0,
        sold: false
      });
    }
    state.shop = slots;
    saveGame();
    renderShop();
  }

  /* ==================== DOM 渲染系统 ==================== */
  function renderTopHud() {
    if (state.endlessMode || state.wave > 10) {
      elWaveBadge.textContent = "🔥 无尽 第 " + state.wave + " 波";
    } else {
      elWaveBadge.textContent = "第 " + state.wave + "/10 波" + (state.wave % 5 === 0 ? " · BOSS" : "");
    }

    if (battle.active) {
      const remain =
        (battle.plan ? battle.plan.spawns.length - battle.spawnIdx : 0) + battle.enemies.length;
      elEnemyCounter.textContent = "👾 剩余 " + Math.max(0, remain);
    } else {
      elEnemyCounter.textContent = "🛠️ 整备阶段";
    }

    elGoldVal.textContent = String(state.gold);
    elSpeedBtn.textContent = state.speedMul + "x";
    elSpeedBtn.classList.toggle("fast", state.speedMul === 2);
    elSoundBtn.textContent = DeskAudio.enabled ? "🔊" : "🔇";

    const rankInfo = MetaHelper.getCorpRankInfo(meta);
    if (elRankHudBtn) {
      elRankHudBtn.textContent = rankInfo.current.icon + " " + rankInfo.current.name;
    }
    if (elHudVoucherVal) elHudVoucherVal.textContent = String(meta.vouchers);
    if (elHudDiamondVal) elHudDiamondVal.textContent = String(meta.diamonds);
    if (elHudPowerVal) elHudPowerVal.textContent = String(MetaHelper.calcMetaPower(meta));
    if (elMetaRedDot) {
      elMetaRedDot.classList.toggle("hidden", !hasAnyMetaActionAvailable());
    }

    const hpPct = Math.max(0, Math.min(100, (state.hp / state.maxHp) * 100));
    const shPct = Math.max(0, Math.min(100, (state.shield / getMaxShieldCap()) * 100));
    elHpText.textContent = Math.ceil(state.hp) + " / " + state.maxHp;
    elHpFill.style.width = hpPct + "%";
    elShieldFill.style.width = shPct + "%";
    elShieldPill.textContent = "🛡️ " + Math.round(state.shield);

    const unlockedNum = countUnlockedSlots();
    elSlotCount.textContent = unlockedNum + "/25";

    if (state.expandTokens > 0 && unlockedNum < 25) {
      elExpandTokenBtn.classList.remove("hidden");
      elExpandTokenVal.textContent = String(state.expandTokens);
    } else {
      elExpandTokenBtn.classList.add("hidden");
    }

    if (unlockedNum >= 25) {
      elAdExpandBtn.textContent = "🎁 领60金币";
    } else {
      elAdExpandBtn.textContent = "🎁 扩容2格";
    }

    const refCost = getRefreshCost();
    if ((state.freeRefreshesLeft || 0) > 0) {
      elRefreshCostText.textContent = "免费(" + state.freeRefreshesLeft + ")";
    } else {
      elRefreshCostText.textContent = "💰" + refCost;
    }
    elRefreshShopBtn.disabled = battle.active;
    elAdEpicShopBtn.disabled = battle.active;

    if (battle.active) {
      elStartWaveBtn.classList.add("in-battle");
      elStartWaveLabel.textContent = "⚔️ 迎战中 · 点击切倍速";
      elStartWaveSub.textContent = "当前 " + state.speedMul + "x 倍速自动倾泻弹幕";
    } else {
      elStartWaveBtn.classList.remove("in-battle");
      elStartWaveLabel.textContent =
        state.wave % 5 === 0 ? "👹 迎战本波 BOSS！" : "⚔️ 开始本波迎战";
      elStartWaveSub.textContent =
        "第 " + state.wave + " 波 · 支持 " + state.speedMul + "x 倍速";
    }
  }

  function computeSelectedSynergyCells(sourceType, level, anchorR, anchorC) {
    const speedSet = {};
    const dmgSet = {};
    if (sourceType === "americano") {
      const dirs = [
        [-1, 0],
        [1, 0],
        [0, -1],
        [0, 1]
      ];
      for (let i = 0; i < dirs.length; i++) {
        const rr = anchorR + dirs[i][0];
        const cc = anchorC + dirs[i][1];
        if (rr >= 0 && rr < 5 && cc >= 0 && cc < 5 && state.unlocked[rr][cc]) {
          speedSet[rr + "," + cc] = true;
        }
      }
    } else if (sourceType === "charger") {
      for (let i = 0; i < 5; i++) {
        if (i !== anchorC && state.unlocked[anchorR][i]) dmgSet[anchorR + "," + i] = true;
        if (i !== anchorR && state.unlocked[i][anchorC]) dmgSet[i + "," + anchorC] = true;
      }
    }
    return { speedSet: speedSet, dmgSet: dmgSet };
  }

  function renderGridCells() {
    synergyMap = GridMath.computeSynergies(state.items, state.perks, meta);
    const unlockedNum = countUnlockedSlots();
    const selItem = state.items.find(function (x) {
      return x.id === selectedItemId;
    });
    const hl = selItem
      ? computeSelectedSynergyCells(selItem.type, selItem.level, selItem.r, selItem.c)
      : { speedSet: {}, dmgSet: {} };

    elBackpackGrid.innerHTML = "";
    for (let r = 0; r < 5; r++) {
      for (let c = 0; c < 5; c++) {
        const div = document.createElement("div");
        const isUnl = state.unlocked[r][c];
        div.className = "grid-cell " + (isUnl ? "active" : "locked");
        div.dataset.r = String(r);
        div.dataset.c = String(c);

        if (!isUnl && state.expandTokens > 0 && unlockedNum < 25 && isCellUnlockableCandidate(r, c)) {
          div.classList.add("unlockable");
          div.textContent = "+🧩";
        } else if (!isUnl) {
          div.textContent = "🔒";
        } else {
          if (hl.speedSet[r + "," + c]) div.classList.add("synergy-speed");
          if (hl.dmgSet[r + "," + c]) div.classList.add("synergy-dmg");
        }
        elBackpackGrid.appendChild(div);
      }
    }
  }

  function buildPolyominoElement(item, cellSize, gap, isGhost) {
    const def = WEAPONS_DB[item.type];
    const relCells = GridMath.getRotatedCells(item.type, item.rotation || 0);
    const step = cellSize + gap;
    const cellSet = {};
    for (let i = 0; i < relCells.length; i++) {
      cellSet[relCells[i][0] + "," + relCells[i][1]] = true;
    }

    const wrap = document.createElement("div");
    wrap.className = "poly-item";
    if (!isGhost) {
      wrap.dataset.id = item.id;
      if (item.id === selectedItemId) wrap.classList.add("selected");
      if (hintState.ids.indexOf(item.id) !== -1 && Date.now() < hintState.expiresAt) {
        wrap.classList.add("hint-pulse");
      }
      if (item._justMerged) {
        wrap.classList.add("merge-pop");
        delete item._justMerged;
      }
    }

    const baseR = isGhost ? 0 : item.r;
    const baseC = isGhost ? 0 : item.c;

    for (let i = 0; i < relCells.length; i++) {
      const dr = relCells[i][0];
      const dc = relCells[i][1];
      const hasTop = !!cellSet[dr - 1 + "," + dc];
      const hasBot = !!cellSet[dr + 1 + "," + dc];
      const hasLeft = !!cellSet[dr + "," + (dc - 1)];
      const hasRight = !!cellSet[dr + "," + (dc + 1)];

      const cellDiv = document.createElement("div");
      cellDiv.className = "poly-cell tier-" + item.level;

      const leftPx = (baseC + dc) * step;
      const topPx = (baseR + dr) * step;
      const wPx = cellSize + (hasRight ? gap : 0);
      const hPx = cellSize + (hasBot ? gap : 0);

      cellDiv.style.left = leftPx + "px";
      cellDiv.style.top = topPx + "px";
      cellDiv.style.width = wPx + "px";
      cellDiv.style.height = hPx + "px";
      cellDiv.style.borderStyle = "solid";
      cellDiv.style.borderTopWidth = hasTop ? "0px" : "2px";
      cellDiv.style.borderBottomWidth = hasBot ? "0px" : "2px";
      cellDiv.style.borderLeftWidth = hasLeft ? "0px" : "2px";
      cellDiv.style.borderRightWidth = hasRight ? "0px" : "2px";

      const tl = !hasTop && !hasLeft ? "7px" : "0px";
      const tr = !hasTop && !hasRight ? "7px" : "0px";
      const br = !hasBot && !hasRight ? "7px" : "0px";
      const bl = !hasBot && !hasLeft ? "7px" : "0px";
      cellDiv.style.borderRadius = tl + " " + tr + " " + br + " " + bl;

      if (!isGhost) {
        const sweep = document.createElement("div");
        sweep.className = "cd-sweep";
        cellDiv.appendChild(sweep);
      }
      wrap.appendChild(cellDiv);
    }

    const hub = GridMath.getHubCell(relCells);
    const hubDiv = document.createElement("div");
    hubDiv.className = "poly-hub";
    hubDiv.style.left = (baseC + hub[1]) * step + "px";
    hubDiv.style.top = (baseR + hub[0]) * step + "px";
    hubDiv.style.width = cellSize + "px";
    hubDiv.style.height = cellSize + "px";

    const emo = document.createElement("span");
    emo.className = "poly-emoji";
    emo.textContent = def.emoji;
    hubDiv.appendChild(emo);

    const lvl = document.createElement("span");
    lvl.className = "poly-lvl lvl-" + item.level;
    lvl.textContent = item.level >= 5 ? "MAX" : "Lv." + item.level;
    hubDiv.appendChild(lvl);

    if (!isGhost && synergyMap[item.id]) {
      const st = synergyMap[item.id];
      if (st.americanoLinks > 0 || st.chargerLinks > 0) {
        const dots = document.createElement("div");
        dots.className = "poly-buff-dots";
        dots.textContent =
          (st.americanoLinks > 0 ? "⚡" : "") + (st.chargerLinks > 0 ? "🔋" : "");
        hubDiv.appendChild(dots);
      }
    }

    wrap.appendChild(hubDiv);
    return wrap;
  }

  function renderPlacedItems() {
    elItemsLayer.innerHTML = "";
    for (let i = 0; i < state.items.length; i++) {
      const it = state.items[i];
      const node = buildPolyominoElement(it, gridGeom.cell, gridGeom.gap, false);
      elItemsLayer.appendChild(node);
    }
  }

  function renderInspector() {
    const sel = state.items.find(function (x) {
      return x.id === selectedItemId;
    });
    if (!sel) {
      elInspName.textContent = "👆 点击/拖拽神装";
      elInspDesc.textContent = "同种同阶拖一起二合一升阶；点击背包或商店内异形神装可 90° 旋转！";
      elInspBuffs.innerHTML = "";
      elRotateSelectedBtn.classList.add("hidden");
      return;
    }

    const def = WEAPONS_DB[sel.type];
    const tier = TIER_INFO[sel.level];
    const metaStar = MetaHelper.getWeaponMetaStar(sel.type, meta);
    const metaMul = MetaHelper.getWeaponMetaMul(sel.type, meta);
    const syn = synergyMap[sel.id] || { speedBonus: 0, dmgBonus: 0 };
    elInspName.textContent =
      def.emoji + " " + def.shortName + " · Lv." + sel.level + (metaStar > 1 ? " ★" + metaStar : "");
    elInspDesc.textContent = def.desc;

    elInspBuffs.innerHTML = "";
    if (def.baseDamage > 0) {
      const finalDmg = Math.round(def.baseDamage * tier.dmgMul * metaMul * (1 + syn.dmgBonus));
      const dmgChip = document.createElement("span");
      dmgChip.className = "buff-chip dmg";
      dmgChip.textContent = "⚔️伤害 " + finalDmg;
      elInspBuffs.appendChild(dmgChip);
    } else if (sel.type === "luckycat") {
      const goldChip = document.createElement("span");
      goldChip.className = "buff-chip dmg";
      goldChip.textContent = "🧧每波+" + GridMath.getLuckyCatPayout(sel.level, state.perks, meta) + "💰";
      elInspBuffs.appendChild(goldChip);
    }
    if (metaStar > 1) {
      const starChip = document.createElement("span");
      starChip.className = "buff-chip";
      starChip.textContent = "★专精+" + Math.round((metaMul - 1) * 100) + "%";
      elInspBuffs.appendChild(starChip);
    }

    if (syn.speedBonus > 0) {
      const spChip = document.createElement("span");
      spChip.className = "buff-chip";
      spChip.textContent = "☕攻速+" + Math.round(syn.speedBonus * 100) + "%";
      elInspBuffs.appendChild(spChip);
    }
    if (syn.dmgBonus > 0 && def.baseDamage > 0) {
      const bChip = document.createElement("span");
      bChip.className = "buff-chip dmg";
      bChip.textContent = "🔋增伤+" + Math.round(syn.dmgBonus * 100) + "%";
      elInspBuffs.appendChild(bChip);
    }

    if (GridMath.isRotatable(sel.type) && !battle.active) {
      elRotateSelectedBtn.classList.remove("hidden");
    } else {
      elRotateSelectedBtn.classList.add("hidden");
    }
  }

  function renderShop() {
    elShopSlots.innerHTML = "";
    for (let idx = 0; idx < state.shop.length; idx++) {
      const slot = state.shop[idx];
      const def = WEAPONS_DB[slot.type];
      const card = document.createElement("div");
      card.className = "shop-card tier-" + slot.level;
      if (slot.sold) card.classList.add("sold");
      if (!slot.sold && state.gold < slot.price) card.classList.add("cant-afford");
      card.dataset.shopIdx = String(idx);

      // 顶部：等级与可旋转角标
      const top = document.createElement("div");
      top.className = "shop-card-top";
      const tag = document.createElement("span");
      tag.className = "shop-lvl-tag tier-" + slot.level;
      tag.textContent =
        slot.level === 4 ? "史诗Lv.4" : slot.level === 3 ? "稀有Lv.3" : "Lv." + slot.level;
      top.appendChild(tag);

      if (GridMath.isRotatable(slot.type)) {
        const rot = document.createElement("span");
        rot.className = "shop-rot-hint";
        rot.textContent = "↻可转";
        top.appendChild(rot);
      }
      card.appendChild(top);

      // 中部：图标 + 迷你格子形状预览
      const mid = document.createElement("div");
      mid.className = "shop-card-mid";
      const emo = document.createElement("span");
      emo.className = "shop-emoji";
      emo.textContent = def.emoji;
      mid.appendChild(emo);

      const relCells = GridMath.getRotatedCells(slot.type, slot.rotation || 0);
      const bounds = GridMath.getShapeBounds(relCells);
      const mini = document.createElement("div");
      mini.className = "mini-shape";
      mini.style.gridTemplateColumns = "repeat(" + bounds.cols + ", 7px)";
      mini.style.gridTemplateRows = "repeat(" + bounds.rows + ", 7px)";
      const setMap = {};
      for (let k = 0; k < relCells.length; k++) {
        setMap[relCells[k][0] + "," + relCells[k][1]] = true;
      }
      for (let r = 0; r < bounds.rows; r++) {
        for (let c = 0; c < bounds.cols; c++) {
          const d = document.createElement("span");
          d.className = "mini-shape-dot" + (setMap[r + "," + c] ? " on" : "");
          mini.appendChild(d);
        }
      }
      mid.appendChild(mini);
      card.appendChild(mid);

      // 底部：名称 + 价格
      const bot = document.createElement("div");
      bot.className = "shop-card-bot";
      const nm = document.createElement("span");
      nm.className = "shop-name";
      nm.textContent = def.shortName;
      bot.appendChild(nm);

      const pr = document.createElement("span");
      pr.className = "shop-price" + (slot.price === 0 ? " free" : "");
      pr.textContent = slot.sold ? "已上阵" : slot.price === 0 ? "免费0💰" : "💰" + slot.price;
      bot.appendChild(pr);
      card.appendChild(bot);

      elShopSlots.appendChild(card);
    }
  }

  function renderAll() {
    renderGridCells();
    renderPlacedItems();
    renderInspector();
    renderShop();
    renderTopHud();
  }

  /* ==================== 拖拽、旋转、二合一、回收交互 ==================== */
  let dragCtx = null;

  function clearDragPreview() {
    elPreviewLayer.innerHTML = "";
    elDragGhost.classList.add("hidden");
    elDragGhost.innerHTML = "";
    elRecycleZone.classList.remove("drag-ready", "drag-over");
    elRecycleText.innerHTML = "拖入回收<br /><span>折算金币</span>";
    const draggingNodes = elItemsLayer.querySelectorAll(".dragging-source");
    for (let i = 0; i < draggingNodes.length; i++) {
      draggingNodes[i].classList.remove("dragging-source");
    }
  }

  function buildDragGhostDom(d) {
    const rel = GridMath.getRotatedCells(d.type, d.rotation);
    const bounds = GridMath.getShapeBounds(rel);
    const ghostW = bounds.cols * gridGeom.cell + (bounds.cols - 1) * gridGeom.gap;
    const ghostH = bounds.rows * gridGeom.cell + (bounds.rows - 1) * gridGeom.gap;
    elDragGhost.style.width = ghostW + "px";
    elDragGhost.style.height = ghostH + "px";
    elDragGhost.innerHTML = "";
    const poly = buildPolyominoElement(
      { type: d.type, level: d.level, rotation: d.rotation, r: 0, c: 0 },
      gridGeom.cell,
      gridGeom.gap,
      true
    );
    elDragGhost.appendChild(poly);
    elDragGhost.classList.remove("hidden");
    d.ghostW = ghostW;
    d.ghostH = ghostH;
  }

  function isOverElement(clientX, clientY, el) {
    const rect = el.getBoundingClientRect();
    return (
      clientX >= rect.left - 8 &&
      clientX <= rect.right + 8 &&
      clientY >= rect.top - 8 &&
      clientY <= rect.bottom + 8
    );
  }

  function updateActiveDrag(clientX, clientY) {
    if (!dragCtx || !dragCtx.started) return;

    const liftY = dragCtx.isTouch ? -24 : 0;
    const gx = clientX - dragCtx.grabOffsetX;
    const gy = clientY - dragCtx.grabOffsetY + liftY;
    elDragGhost.style.transform = "translate3d(" + gx + "px, " + gy + "px, 0)";

    // 检测是否拖到回收区（仅背包已有装备可回收）
    if (dragCtx.source === "grid") {
      const overRecycle = isOverElement(clientX, clientY, elRecycleZone);
      elRecycleZone.classList.toggle("drag-over", overRecycle);
      if (overRecycle) {
        elPreviewLayer.innerHTML = "";
        dragCtx.lastOutcome = { mode: "recycle" };
        return;
      }
    }

    // 计算手指在网格上的投影格与锚点格
    const stageRect = elItemsLayer.getBoundingClientRect();
    const pointerRelX = clientX - stageRect.left;
    const pointerRelY = clientY + liftY - stageRect.top;

    if (
      pointerRelX < -gridGeom.cell * 0.7 ||
      pointerRelY < -gridGeom.cell * 0.7 ||
      pointerRelX > stageRect.width + gridGeom.cell * 0.7 ||
      pointerRelY > stageRect.height + gridGeom.cell * 0.7
    ) {
      elPreviewLayer.innerHTML = "";
      dragCtx.lastOutcome = null;
      return;
    }

    const hoverC = Math.floor(pointerRelX / gridGeom.step);
    const hoverR = Math.floor(pointerRelY / gridGeom.step);

    const anchorCenterX = gx + gridGeom.cell * 0.5 - stageRect.left;
    const anchorCenterY = gy + gridGeom.cell * 0.5 - stageRect.top;
    const anchorC = Math.round((anchorCenterX - gridGeom.cell * 0.5) / gridGeom.step);
    const anchorR = Math.round((anchorCenterY - gridGeom.cell * 0.5) / gridGeom.step);

    const outcome = checkPlacement(
      dragCtx.type,
      dragCtx.level,
      dragCtx.rotation,
      anchorR,
      anchorC,
      dragCtx.source === "grid" ? dragCtx.item.id : null,
      hoverR,
      hoverC
    );
    dragCtx.lastOutcome = outcome;

    elPreviewLayer.innerHTML = "";

    // 如果正在拖拽冰美式或快充头且落点有效，实时绘制十字/邻格羁绊辐射带！
    if (outcome.mode === "place" || outcome.mode === "swap") {
      const synPreview = computeSelectedSynergyCells(
        dragCtx.type,
        dragCtx.level,
        outcome.anchorR,
        outcome.anchorC
      );
      const allBeamKeys = Object.keys(synPreview.speedSet).concat(Object.keys(synPreview.dmgSet));
      for (let i = 0; i < allBeamKeys.length; i++) {
        const parts = allBeamKeys[i].split(",");
        const br = parseInt(parts[0], 10);
        const bc = parseInt(parts[1], 10);
        const beam = document.createElement("div");
        beam.className = "preview-cell synergy-beam";
        beam.style.left = bc * gridGeom.step + "px";
        beam.style.top = br * gridGeom.step + "px";
        beam.style.width = gridGeom.cell + "px";
        beam.style.height = gridGeom.cell + "px";
        elPreviewLayer.appendChild(beam);
      }
    }

    const cls =
      outcome.mode === "merge"
        ? "merge"
        : outcome.mode === "place" || outcome.mode === "swap"
        ? "valid"
        : "invalid";

    for (let i = 0; i < outcome.cells.length; i++) {
      const rr = outcome.cells[i][0];
      const cc = outcome.cells[i][1];
      if (rr < 0 || rr >= 5 || cc < 0 || cc >= 5) continue;
      const pv = document.createElement("div");
      pv.className = "preview-cell " + cls;
      pv.style.left = cc * gridGeom.step + "px";
      pv.style.top = rr * gridGeom.step + "px";
      pv.style.width = gridGeom.cell + "px";
      pv.style.height = gridGeom.cell + "px";
      elPreviewLayer.appendChild(pv);
    }
  }

  function startPointerInteraction(e, source, payload) {
    DeskAudio.unlock();
    if (battle.active) {
      showToast("⚔️ 正在激烈迎战中，波次结束即可调整背包！");
      return;
    }
    if (e.button !== undefined && e.button !== 0) return;

    dragCtx = {
      pointerId: e.pointerId,
      isTouch: e.pointerType === "touch",
      startX: e.clientX,
      startY: e.clientY,
      lastX: e.clientX,
      lastY: e.clientY,
      started: false,
      source: source,
      item: payload.item || null,
      shopIdx: payload.shopIdx !== undefined ? payload.shopIdx : -1,
      shopSlot: payload.shopSlot || null,
      type: payload.type,
      level: payload.level,
      rotation: payload.rotation || 0,
      grabOffsetX: payload.grabOffsetX || gridGeom.cell * 0.5,
      grabOffsetY: payload.grabOffsetY || gridGeom.cell * 0.5,
      lastOutcome: null
    };
  }

  // 网格区域按下：点击解锁格子 或 选中/旋转/拖拽已放置武器
  elGridStage.addEventListener("pointerdown", function (e) {
    DeskAudio.unlock();
    const stageRect = elItemsLayer.getBoundingClientRect();
    const rx = e.clientX - stageRect.left;
    const ry = e.clientY - stageRect.top;
    const c = Math.floor(rx / gridGeom.step);
    const r = Math.floor(ry / gridGeom.step);
    if (r < 0 || r >= 5 || c < 0 || c >= 5) return;

    // 若点击待点亮扩容灰格
    if (!state.unlocked[r][c]) {
      if (battle.active) {
        showToast("⚔️ 本波结束后即可点亮扩容格！");
        return;
      }
      if (state.expandTokens > 0) {
        if (isCellUnlockableCandidate(r, c)) {
          state.unlocked[r][c] = true;
          state.expandTokens -= 1;
          DeskAudio.playUnlock();
          showToast("🧩 成功点亮工位新格子！(" + countUnlockedSlots() + "/25)");
          saveGame();
          renderAll();
        } else {
          showToast("🧩 请优先点亮与现有工位相邻的发光灰格！");
        }
      } else {
        showToast("🔒 通关波次获取扩容拼图块，或点「🎁免费扩容2格」！");
      }
      return;
    }

    const hitItem = getItemAtCell(r, c);
    if (!hitItem) {
      selectedItemId = null;
      renderGridCells();
      renderPlacedItems();
      renderInspector();
      return;
    }

    e.preventDefault();
    const itemLeft = stageRect.left + hitItem.c * gridGeom.step;
    const itemTop = stageRect.top + hitItem.r * gridGeom.step;

    startPointerInteraction(e, "grid", {
      item: hitItem,
      type: hitItem.type,
      level: hitItem.level,
      rotation: hitItem.rotation || 0,
      grabOffsetX: e.clientX - itemLeft,
      grabOffsetY: e.clientY - itemTop
    });
  });

  // 商店卡片按下：点击旋转预览 或 拖入工位背包
  elShopSlots.addEventListener("pointerdown", function (e) {
    const card = e.target.closest(".shop-card");
    if (!card) return;
    const idx = parseInt(card.dataset.shopIdx, 10);
    const slot = state.shop[idx];
    if (!slot || slot.sold) return;
    e.preventDefault();

    const rel = GridMath.getRotatedCells(slot.type, slot.rotation || 0);
    const bounds = GridMath.getShapeBounds(rel);
    const gw = bounds.cols * gridGeom.cell + (bounds.cols - 1) * gridGeom.gap;
    const gh = bounds.rows * gridGeom.cell + (bounds.rows - 1) * gridGeom.gap;

    startPointerInteraction(e, "shop", {
      shopIdx: idx,
      shopSlot: slot,
      type: slot.type,
      level: slot.level,
      rotation: slot.rotation || 0,
      grabOffsetX: gw * 0.5,
      grabOffsetY: gh * 0.5
    });
  });

  window.addEventListener(
    "pointermove",
    function (e) {
      if (!dragCtx || e.pointerId !== dragCtx.pointerId) return;
      dragCtx.lastX = e.clientX;
      dragCtx.lastY = e.clientY;
      const dist = Math.hypot(e.clientX - dragCtx.startX, e.clientY - dragCtx.startY);

      if (!dragCtx.started && dist > 7) {
        if (dragCtx.source === "shop" && state.gold < dragCtx.shopSlot.price) {
          DeskAudio.playError();
          showToast("💰 金币不足！迎战杀怪或回收旧装备获取金币");
          dragCtx = null;
          return;
        }
        dragCtx.started = true;
        hintState.ids = [];
        buildDragGhostDom(dragCtx);

        if (dragCtx.source === "grid") {
          const domNode = elItemsLayer.querySelector('[data-id="' + dragCtx.item.id + '"]');
          if (domNode) domNode.classList.add("dragging-source");
          const refund = getSellValue(dragCtx.item);
          elRecycleZone.classList.add("drag-ready");
          elRecycleText.innerHTML = "松手回收<br /><span>+💰" + refund + "</span>";
        }
      }

      if (dragCtx && dragCtx.started) {
        e.preventDefault();
        updateActiveDrag(e.clientX, e.clientY);
      }
    },
    { passive: false }
  );

  function finishPointerInteraction(e) {
    if (!dragCtx || e.pointerId !== dragCtx.pointerId) return;
    const d = dragCtx;
    dragCtx = null;

    // 未发生拖拽位移：视为轻触点击（Tap）！
    if (!d.started) {
      if (d.source === "grid" && d.item) {
        const wasSelected = selectedItemId === d.item.id;
        selectedItemId = d.item.id;
        if (GridMath.isRotatable(d.item.type)) {
          tryRotatePlacedItem(d.item);
        } else {
          DeskAudio.playSnap();
          renderGridCells();
          renderPlacedItems();
          renderInspector();
          if (wasSelected && d.item.type === "americano") {
            showToast("☕ 冰美式羁绊：使上下左右相邻装备攻速提升！");
          } else if (wasSelected && d.item.type === "charger") {
            showToast("🔋 快充头羁绊：使同行与同列所有武器伤害提升！");
          }
        }
      } else if (d.source === "shop" && d.shopSlot) {
        if (GridMath.isRotatable(d.shopSlot.type)) {
          d.shopSlot.rotation = ((d.shopSlot.rotation || 0) + 1) % 4;
          DeskAudio.playRotate();
          renderShop();
          showToast("↻ 已旋转商店神装方向，按住拖入工位即可！");
        } else {
          showToast("👆 按住【" + WEAPONS_DB[d.shopSlot.type].shortName + "】拖入上方工位格装备！");
        }
      }
      clearDragPreview();
      return;
    }

    // 处理拖拽松手结果
    const out = d.lastOutcome;
    clearDragPreview();

    if (!out) {
      renderAll();
      return;
    }

    if (out.mode === "recycle" && d.source === "grid") {
      const refund = getSellValue(d.item);
      state.items = state.items.filter(function (x) {
        return x.id !== d.item.id;
      });
      state.gold += refund;
      if (selectedItemId === d.item.id) selectedItemId = null;
      DeskAudio.playCoin();
      bumpGoldAnim();
      showToast("♻️ 已回收【" + WEAPONS_DB[d.item.type].shortName + "】获得 +" + refund + "💰");
      saveGame();
      renderAll();
      return;
    }

    if (out.mode === "merge") {
      const target = out.targetItem;
      if (d.source === "shop") {
        if (state.gold < d.shopSlot.price) {
          DeskAudio.playError();
          return;
        }
        state.gold -= d.shopSlot.price;
        d.shopSlot.sold = true;
        target.investedGold = (target.investedGold || 0) + d.shopSlot.price;
      } else if (d.source === "grid") {
        state.items = state.items.filter(function (x) {
          return x.id !== d.item.id;
        });
        target.investedGold = (target.investedGold || 0) + (d.item.investedGold || 0);
      }
      const jumped = applyMergeUpgradeToTarget(target);
      selectedItemId = target.id;
      DeskAudio.playMerge(target.level);
      spawnCanvasCelebration(TIER_INFO[target.level].color);
      showToast(
        (jumped ? "⚡ 越级跳阶连升2级！【" : "✨ 二合一升阶！【") +
          WEAPONS_DB[target.type].shortName +
          "】进化至 Lv." +
          target.level +
          " " +
          TIER_INFO[target.level].name +
          "！"
      );
      saveGame();
      renderAll();
      return;
    }

    if (out.mode === "place") {
      if (d.source === "shop") {
        if (state.gold < d.shopSlot.price) {
          DeskAudio.playError();
          return;
        }
        state.gold -= d.shopSlot.price;
        d.shopSlot.sold = true;
        const newItem = {
          id: genId(),
          type: d.type,
          level: d.level,
          r: out.anchorR,
          c: out.anchorC,
          rotation: d.rotation,
          investedGold: d.shopSlot.price || WEAPONS_DB[d.type].price
        };
        state.items.push(newItem);
        selectedItemId = newItem.id;
        DeskAudio.playSnap();
      } else if (d.source === "grid") {
        d.item.r = out.anchorR;
        d.item.c = out.anchorC;
        d.item.rotation = d.rotation;
        selectedItemId = d.item.id;
        DeskAudio.playSnap();
      }
      saveGame();
      renderAll();
      return;
    }

    if (out.mode === "swap" && d.source === "grid") {
      out.otherItem.r = out.otherNewR;
      out.otherItem.c = out.otherNewC;
      d.item.r = out.anchorR;
      d.item.c = out.anchorC;
      d.item.rotation = d.rotation;
      selectedItemId = d.item.id;
      DeskAudio.playSnap();
      saveGame();
      renderAll();
      return;
    }

    DeskAudio.playError();
    renderAll();
  }

  window.addEventListener("pointerup", finishPointerInteraction);
  window.addEventListener("pointercancel", finishPointerInteraction);

  // 支持桌面端拖拽时按 R 或空格键实时 90° 旋转！
  window.addEventListener("keydown", function (e) {
    if (dragCtx && dragCtx.started && (e.key === "r" || e.key === "R" || e.key === " ")) {
      if (GridMath.isRotatable(dragCtx.type)) {
        e.preventDefault();
        dragCtx.rotation = (dragCtx.rotation + 1) % 4;
        DeskAudio.playRotate();
        buildDragGhostDom(dragCtx);
        updateActiveDrag(dragCtx.lastX, dragCtx.lastY);
      }
    }
  });

  /* ==================== 工具栏按钮事件 ==================== */
  elRotateSelectedBtn.addEventListener("click", function () {
    const sel = state.items.find(function (x) {
      return x.id === selectedItemId;
    });
    if (sel) tryRotatePlacedItem(sel);
  });

  elExpandTokenBtn.addEventListener("click", function () {
    if (battle.active) return;
    if (state.expandTokens > 0 && countUnlockedSlots() < 25) {
      const done = unlockSmartAdjacentCells(1);
      if (done > 0) {
        state.expandTokens -= 1;
        DeskAudio.playUnlock();
        showToast("🧩 已自动点亮 1 格工位空间！(" + countUnlockedSlots() + "/25)");
        saveGame();
        renderAll();
      }
    }
  });

  // 一键智能理包提示 / 自动整理
  elSmartHintBtn.addEventListener("click", function () {
    DeskAudio.unlock();
    if (battle.active) {
      showToast("⚔️ 迎战中无法理包，本波胜利后再整理！");
      return;
    }
    if (state.items.length === 0) {
      showToast("🛒 背包空空如也，快从下方商店拖入神装吧！");
      return;
    }

    // 1) 检查背包内是否有可直接二合一的同种同等级神装
    const pair = GridMath.findMergePair(state.items);
    if (pair) {
      const now = Date.now();
      const samePairActive =
        now < hintState.expiresAt &&
        hintState.ids.indexOf(pair[0].id) !== -1 &&
        hintState.ids.indexOf(pair[1].id) !== -1;

      if (samePairActive) {
        // 第二次点击：直接为强迫症玩家自动完成二合一！
        const keep = pair[0];
        const remove = pair[1];
        state.items = state.items.filter(function (x) {
          return x.id !== remove.id;
        });
        const jumped = applyMergeUpgradeToTarget(keep);
        keep.investedGold = (keep.investedGold || 0) + (remove.investedGold || 0);
        selectedItemId = keep.id;
        hintState = { ids: [], layout: null, expiresAt: 0 };
        DeskAudio.playMerge(keep.level);
        spawnCanvasCelebration(TIER_INFO[keep.level].color);
        showToast(
          (jumped ? "⚡ 越级跳阶合成【" : "✨ 已自动二合一升阶【") +
            WEAPONS_DB[keep.type].shortName +
            " Lv." +
            keep.level +
            "】！"
        );
        saveGame();
        renderAll();
        return;
      }

      hintState = {
        ids: [pair[0].id, pair[1].id],
        layout: null,
        expiresAt: now + 4500
      };
      DeskAudio.playSnap();
      renderPlacedItems();
      showToast(
        "💡 发现两件同阶【" +
          WEAPONS_DB[pair[0].type].shortName +
          "】可二合一！（再点一次自动合成）",
        3000
      );
      return;
    }

    // 2) 检查最优羁绊与紧凑空间排布
    const now = Date.now();
    if (hintState.layout && now < hintState.expiresAt) {
      state.items = hintState.layout;
      hintState = { ids: [], layout: null, expiresAt: 0 };
      DeskAudio.playUnlock();
      saveGame();
      renderAll();
      showToast("✨ 一键智能理包完成！羁绊最大化并腾出连续空位！");
      return;
    }

    const solved = GridMath.solveSmartLayout(state.unlocked, state.items, state.perks, meta);
    if (solved) {
      hintState = {
        ids: state.items.map(function (x) {
          return x.id;
        }),
        layout: solved.layout,
        expiresAt: now + 4500
      };
      DeskAudio.playSnap();
      renderPlacedItems();
      showToast("💡 检测到更优羁绊收纳阵型！再点一次【一键自动排布】", 3000);
    } else {
      DeskAudio.playSnap();
      showToast("✨ 当前工位收纳已是强迫症满分最优解！");
    }
  });

  // 金币/免单特权刷新商店
  elRefreshShopBtn.addEventListener("click", function () {
    DeskAudio.unlock();
    if (battle.active) return;
    if ((state.freeRefreshesLeft || 0) > 0) {
      state.freeRefreshesLeft -= 1;
      state.refreshCount += 1;
      DeskAudio.playSnap();
      rollShopSlots(false);
      renderTopHud();
      showToast("🔄 已使用职级免单刷新！（剩余 " + state.freeRefreshesLeft + " 次）");
      return;
    }
    const cost = getRefreshCost();
    if (state.gold < cost) {
      DeskAudio.playError();
      showToast("💰 金币不足刷新！可点右侧「🎬必出史诗」免费刷神装");
      return;
    }
    state.gold -= cost;
    state.refreshCount += 1;
    DeskAudio.playSnap();
    rollShopSlots(false);
    renderTopHud();
  });

  elSpeedBtn.addEventListener("click", function () {
    DeskAudio.unlock();
    state.speedMul = state.speedMul === 1 ? 2 : 1;
    DeskAudio.playSnap();
    renderTopHud();
    showToast("⏩ 战斗速度已切换为 " + state.speedMul + "x");
  });

  elSoundBtn.addEventListener("click", function () {
    const on = DeskAudio.toggle();
    elSoundBtn.textContent = on ? "🔊" : "🔇";
    showToast(on ? "🔊 职场音效已开启" : "🔇 静音摸鱼模式已开启");
  });

  /* ==================== 图鉴与重置 ==================== */
  function populateCodex() {
    elCodexGrid.innerHTML = "";
    for (let i = 0; i < WEAPONS_ORDER.length; i++) {
      const def = WEAPONS_DB[WEAPONS_ORDER[i]];
      const row = document.createElement("div");
      row.className = "codex-item";
      row.innerHTML =
        '<div class="codex-ico">' +
        def.emoji +
        "</div>" +
        '<div><div class="codex-item-title">' +
        def.name +
        '<span class="codex-item-shape">[' +
        def.shapeLabel +
        "]</span></div>" +
        '<div class="codex-item-desc">' +
        def.desc +
        "</div></div>";
      elCodexGrid.appendChild(row);
    }
    elBestRecordText.textContent = "🏆 历史最高防线纪录：第 " + bestWave + " 波";
  }

  elCodexBtn.addEventListener("click", function () {
    DeskAudio.unlock();
    populateCodex();
    battle.paused = true;
    elCodexModal.classList.remove("hidden");
  });

  elCodexCloseBtn.addEventListener("click", function () {
    elCodexModal.classList.add("hidden");
    battle.paused = false;
  });

  function resetWholeRun() {
    battle.active = false;
    battle.paused = false;
    battle.enemies = [];
    battle.bullets = [];
    battle.shockwaves = [];
    battle.bombs = [];
    elBossBarWrap.classList.add("hidden");
    elGameoverModal.classList.add("hidden");
    elVictoryModal.classList.add("hidden");
    elCodexModal.classList.add("hidden");
    state = createDefaultState();
    selectedItemId = null;
    saveGame();
    renderAll();
    showToast("🆕 新的一天打卡成功！开始整理你的工位背包吧！");
  }

  elHardResetBtn.addEventListener("click", resetWholeRun);
  elRestartBtn.addEventListener("click", resetWholeRun);
  elVictoryRestartBtn.addEventListener("click", resetWholeRun);

  elEndlessBtn.addEventListener("click", function () {
    elVictoryModal.classList.add("hidden");
    state.endlessMode = true;
    state.wave = 11;
    state.gold += 50;
    rollShopSlots(false);
    saveGame();
    renderAll();
    showBattleBanner("🔥 无尽加班模式开启！冲击极限波次！", 2400);
  });

  /* ==================== IAA 3秒模拟激励视频广告闭环 ==================== */
  let adTimerId = null;
  let pendingAdCallback = null;
  let pendingAdPlacement = "rewarded_video";

  function openRewardedAd(rewardDesc, onComplete, placementTag) {
    DeskAudio.unlock();
    if (adTimerId) clearInterval(adTimerId);
    battle.paused = true;
    pendingAdCallback = onComplete;
    pendingAdPlacement = placementTag || "rewarded_video";

    const ad = SPONSOR_ADS[Math.floor(Math.random() * SPONSOR_ADS.length)];
    elAdVisualIcon.textContent = ad.icon;
    elAdSlogan.textContent = ad.slogan;
    elAdRewardPreview.textContent = "即将解锁奖励：" + rewardDesc;
    elAdProgressFill.style.width = "0%";
    elAdTimerPill.textContent = "3s 后发奖";
    elAdClaimBtn.disabled = true;
    elAdClaimBtn.textContent = "⏳ 正在播放赞助短片 (3s)...";
    elAdModal.classList.remove("hidden");

    const startMs = performance.now();
    const totalMs = 3000;

    adTimerId = setInterval(function () {
      const elapsed = performance.now() - startMs;
      const pct = Math.min(100, (elapsed / totalMs) * 100);
      elAdProgressFill.style.width = pct + "%";
      const remainSec = Math.max(0, Math.ceil((totalMs - elapsed) / 1000));

      if (elapsed < totalMs) {
        elAdTimerPill.textContent = remainSec + "s 后发奖";
        elAdClaimBtn.textContent = "⏳ 正在播放赞助短片 (" + remainSec + "s)...";
      } else {
        clearInterval(adTimerId);
        adTimerId = null;
        elAdTimerPill.textContent = "✅ 已完成";
        elAdClaimBtn.disabled = false;
        elAdClaimBtn.textContent = "🎁 广告完毕 · 立即领取奖励！";
        DeskAudio.playCoin();
      }
    }, 80);
  }

  function closeAdModal() {
    if (adTimerId) {
      clearInterval(adTimerId);
      adTimerId = null;
    }
    elAdModal.classList.add("hidden");
    battle.paused = false;
  }

  elAdClaimBtn.addEventListener("click", function () {
    const cb = pendingAdCallback;
    const plc = pendingAdPlacement;
    pendingAdCallback = null;
    closeAdModal();
    trackAdWatched(plc);
    if (cb) cb();
  });

  elAdCancelBtn.addEventListener("click", function () {
    pendingAdCallback = null;
    closeAdModal();
    showToast("已取消观看赞助广告");
  });

  // IAA 1：免费扩容 2 格（满格后奖励 60 金币）
  elAdExpandBtn.addEventListener("click", function () {
    if (battle.active) {
      showToast("⚔️ 本波迎战结束后即可免费扩容！");
      return;
    }
    const unlockedNum = countUnlockedSlots();
    const label = unlockedNum >= 25 ? "🎁 免费领取 60 加班金币" : "🎁 免费点亮扩容 2 格工位";
    openRewardedAd(
      label,
      function () {
        if (countUnlockedSlots() >= 25) {
          state.gold += 60;
          DeskAudio.playCoin();
          bumpGoldAnim();
          showToast("🎉 获得赞助商补贴 +60💰！");
        } else {
          const added = unlockSmartAdjacentCells(2);
          if (added < 2) {
            state.gold += (2 - added) * 30;
          }
          DeskAudio.playUnlock();
          spawnCanvasCelebration("#facc15");
          showToast("🎉 成功免费扩容 +" + added + " 格工位！(" + countUnlockedSlots() + "/25)");
        }
        saveGame();
        renderAll();
      },
      "expand_grid"
    );
  });

  // IAA 2：必出史诗刷新商店（第一槽位必出 Lv.4 史诗紫且 0 金币免费上阵！）
  elAdEpicShopBtn.addEventListener("click", function () {
    if (battle.active) {
      showToast("⚔️ 本波迎战结束后即可刷新史诗神装！");
      return;
    }
    openRewardedAd(
      "🔄 必出 Lv.4 史诗紫神装（0金币免费领！）",
      function () {
        rollShopSlots(true);
        DeskAudio.playMerge(4);
        spawnCanvasCelebration("#c084fc");
        showToast("🟣 史诗紫神装已就位！第1槽位 0 金币免费拖入工位！", 3000);
        renderTopHud();
      },
      "epic_shop_refresh"
    );
  });

  // IAA 3：战败满血复活并全屏清怪一次
  elAdReviveBtn.addEventListener("click", function () {
    openRewardedAd(
      "⚡ 满血复活 + 60%护盾 + 全屏清怪冲击波",
      function () {
        elGameoverModal.classList.add("hidden");
        state.hp = state.maxHp;
        state.shield = Math.round(state.maxHp * 0.6);
        battle.active = true;
        battle.paused = false;

      // 全屏金色冲击波清场（小怪直接蒸发爆金币，Boss受重创并大幅震退）
      battle.shockwaves.push({
        x: canvasW * 0.5,
        y: canvasH - 36,
        r: 12,
        maxR: Math.hypot(canvasW, canvasH),
        color: "#fde047",
        alpha: 1
      });
      battle.shakeTime = 0.35;
      battle.shakeMag = 7;
      DeskAudio.playExplosion();
      DeskAudio.playVictory();

      const survivors = [];
      for (let i = 0; i < battle.enemies.length; i++) {
        const en = battle.enemies[i];
        if (en.isBoss) {
          const bossDmg = Math.round(en.maxHp * 0.35);
          en.hp = Math.max(1, en.hp - bossDmg);
          en.y = Math.max(54, en.y - 95);
          addFloatText(en.x, en.y, "⚡神威 -" + bossDmg, "#fde047", true);
          survivors.push(en);
        } else {
          state.gold += en.gold;
          spawnExplosionParticles(en.x, en.y, "#fde047", 7);
        }
      }
      battle.enemies = survivors;
      renderTopHud();
      showBattleBanner("⚡ 满血复活！全屏需求已清空！", 2200);
    }, "revive_full_clear");
  });

  /* ==================== 肉鸽词条三选一系统 ==================== */
  function shouldOfferPerkAfterWave(clearedWave) {
    if (clearedWave <= 10) {
      // 第 1、3、5、7、9 波胜利后弹出肉鸽词条三选一！
      return clearedWave % 2 === 1;
    }
    return clearedWave % 2 === 0;
  }

  function openPerkModal() {
    const candidates = PERKS_DB.filter(function (p) {
      if (p.once && p.id === "double_americano" && state.perks.doubleAmericano) return false;
      if (p.once && p.id === "shop_discount" && state.perks.shopDiscount) return false;
      return true;
    });

    // 洗牌抽 3 项
    const shuffled = candidates.slice();
    for (let i = shuffled.length - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1));
      const tmp = shuffled[i];
      shuffled[i] = shuffled[j];
      shuffled[j] = tmp;
    }
    const picks = shuffled.slice(0, 3);

    elPerkList.innerHTML = "";
    for (let i = 0; i < picks.length; i++) {
      (function (perk) {
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = "perk-option";
        btn.innerHTML =
          '<div class="perk-ico">' +
          perk.icon +
          "</div>" +
          '<div><div class="perk-info-title">' +
          perk.title +
          '</div><div class="perk-info-desc">' +
          perk.desc +
          "</div></div>";
        btn.addEventListener("click", function () {
          perk.apply(state.perks, state);
          elPerkModal.classList.add("hidden");
          DeskAudio.playMerge(3);
          saveGame();
          renderAll();
          showToast("✨ 已激活肉鸽词条：【" + perk.title + "】！");
        });
        elPerkList.appendChild(btn);
      })(picks[i]);
    }
    elPerkModal.classList.remove("hidden");
  }

  /* ==================== 上半屏 Canvas 职场弹幕割草战斗引擎 ==================== */
  function getDeskLineY() {
    return canvasH - 36;
  }

  function getWeaponTurretPosition(idx, total) {
    const margin = 34;
    const usableW = Math.max(80, canvasW - margin * 2);
    const x = total <= 1 ? canvasW * 0.5 : margin + (usableW * idx) / (total - 1);
    return { x: x, y: getDeskLineY() - 6 };
  }

  function addFloatText(x, y, text, color, isBig) {
    if (battle.floatTexts.length > 42) battle.floatTexts.shift();
    battle.floatTexts.push({
      x: x + (Math.random() - 0.5) * 12,
      y: y,
      vy: isBig ? -44 : -30,
      text: text,
      color: color || "#ffffff",
      big: !!isBig,
      life: isBig ? 0.82 : 0.58,
      maxLife: isBig ? 0.82 : 0.58
    });
  }

  function spawnExplosionParticles(x, y, color, count, isPaper) {
    if (battle.particles.length > 140) {
      battle.particles.splice(0, count);
    }
    for (let i = 0; i < count; i++) {
      const ang = Math.random() * Math.PI * 2;
      const spd = 28 + Math.random() * 78;
      battle.particles.push({
        x: x,
        y: y,
        vx: Math.cos(ang) * spd,
        vy: Math.sin(ang) * spd,
        color: color,
        paper: !!isPaper,
        rot: Math.random() * 6.28,
        life: 0.35 + Math.random() * 0.3,
        maxLife: 0.65
      });
    }
  }

  function spawnCanvasCelebration(color) {
    spawnExplosionParticles(canvasW * 0.5, canvasH * 0.55, color || "#fde047", 22, false);
  }

  function startWaveBattle() {
    DeskAudio.unlock();
    if (battle.active) {
      // 迎战中点击主按钮快速切换 1x / 2x 倍速！
      state.speedMul = state.speedMul === 1 ? 2 : 1;
      DeskAudio.playSnap();
      renderTopHud();
      showToast("⏩ 战斗倍速已切换至 " + state.speedMul + "x");
      return;
    }

    const attackCapable = state.items.some(function (it) {
      return WEAPONS_DB[it.type].baseDamage > 0 || it.type === "charger";
    });
    if (!attackCapable) {
      DeskAudio.playError();
      showToast("⚠️ 背包里还没有攻击武器！请先从商店拖入至少1件神装！");
      return;
    }

    synergyMap = GridMath.computeSynergies(state.items, state.perks, meta);
    battle.active = true;
    battle.paused = false;
    battle._defeatSubsidyGiven = false;
    battle.elapsed = 0;
    battle.plan = GridMath.buildWavePlan(state.wave);
    battle.spawnIdx = 0;
    battle.enemies = [];
    battle.bullets = [];
    battle.shockwaves = [];
    battle.bombs = [];
    battle.weaponTimers = {};

    const metaStartShield = ((meta && meta.talents && meta.talents.max_shield) || 0) * 15;
    state.shield = Math.min(getMaxShieldCap(), (state.perks.startShield || 0) + metaStartShield);

    for (let i = 0; i < state.items.length; i++) {
      // 错开初始装填进度，让开战第一秒就火力全开！
      const it = state.items[i];
      battle.weaponTimers[it.id] = WEAPONS_DB[it.type].cooldown * (0.55 + (i % 3) * 0.14);
    }

    if (battle.plan.isBossWave) {
      DeskAudio.playBossWarn();
      showBattleBanner("⚠️ 第 " + state.wave + " 波：周五晚八点紧急需求王来袭！", 2500);
    } else {
      DeskAudio.playSnap();
      showBattleBanner("⚔️ 第 " + state.wave + " 波需求涌入！工位火力全开！", 1600);
    }

    renderAll();
  }

  elStartWaveBtn.addEventListener("click", startWaveBattle);

  function spawnEnemy(typeId, hpScale, customX, customY) {
    const def = ENEMIES_DB[typeId];
    const margin = def.radius + 14;
    const x =
      customX !== undefined
        ? Math.max(margin, Math.min(canvasW - margin, customX))
        : margin + Math.random() * Math.max(40, canvasW - margin * 2);
    const y = customY !== undefined ? customY : 26;
    const maxHp = Math.round(def.hp * hpScale);

    const enemy = {
      uid: genId(),
      type: typeId,
      name: def.name,
      emoji: def.emoji,
      x: x,
      y: y,
      hp: maxHp,
      maxHp: maxHp,
      speed: def.speed,
      radius: def.radius,
      damage: def.damage,
      gold: def.gold,
      color: def.color,
      dasher: !!def.dasher,
      splitter: !!def.splitter,
      isBoss: !!def.isBoss,
      phase: Math.random() * 6.28,
      poisonTimer: 0,
      poisonDps: 0,
      poisonTickAcc: 0,
      slowTimer: 0,
      slowFactor: 0,
      deskHitCd: 0,
      summonTimer: 3.6
    };
    battle.enemies.push(enemy);

    if (enemy.isBoss) {
      elBossTitle.textContent = "👹 " + enemy.name + " (Lv." + state.wave + ")";
      elBossHpFill.style.width = "100%";
      elBossBarWrap.classList.remove("hidden");
    }
  }

  function findNearestEnemy(fromX, fromY) {
    let best = null;
    let bestDist = Infinity;
    for (let i = 0; i < battle.enemies.length; i++) {
      const en = battle.enemies[i];
      const d = Math.hypot(en.x - fromX, en.y - fromY);
      if (d < bestDist) {
        bestDist = d;
        best = en;
      }
    }
    return best;
  }

  function findFrontmostEnemy() {
    let best = null;
    let maxY = -Infinity;
    for (let i = 0; i < battle.enemies.length; i++) {
      if (battle.enemies[i].y > maxY) {
        maxY = battle.enemies[i].y;
        best = battle.enemies[i];
      }
    }
    return best;
  }

  function findDenseClusterTarget() {
    if (battle.enemies.length === 0) return null;
    let best = battle.enemies[0];
    let bestScore = -1;
    for (let i = 0; i < battle.enemies.length; i++) {
      const a = battle.enemies[i];
      let neighbors = 0;
      for (let j = 0; j < battle.enemies.length; j++) {
        if (Math.hypot(battle.enemies[j].x - a.x, battle.enemies[j].y - a.y) < 68) {
          neighbors += battle.enemies[j].isBoss ? 3 : 1;
        }
      }
      if (neighbors > bestScore) {
        bestScore = neighbors;
        best = a;
      }
    }
    return best;
  }

  function rollDamageAndCrit(item, def) {
    const tierMul = TIER_INFO[item.level].dmgMul;
    const metaMul = MetaHelper.getWeaponMetaMul(item.type, meta);
    const syn = synergyMap[item.id] || { dmgBonus: 0 };
    const rawDmg = def.baseDamage * tierMul * metaMul * (1 + syn.dmgBonus);
    const metaCritRate = ((meta && meta.talents && meta.talents.crit_dmg) || 0) * 0.03;
    const metaCritDmg = ((meta && meta.talents && meta.talents.crit_dmg) || 0) * 0.25;
    const critChance = Math.min(
      0.95,
      (def.critRate || 0.08) + (state.perks.bonusCrit || 0) + metaCritRate
    );
    const isCrit = Math.random() < critChance;
    const critMul = 2.0 + (state.perks.bonusCritDmg || 0) + metaCritDmg;
    return {
      dmg: Math.max(1, Math.round(isCrit ? rawDmg * critMul : rawDmg)),
      isCrit: isCrit
    };
  }

  function applyDamageToEnemy(en, dmg, isCrit, colorOverride) {
    if (en.hp <= 0) return;
    en.hp -= dmg;
    if (isCrit) {
      addFloatText(en.x, en.y - en.radius, "暴击! " + dmg, "#fde047", true);
    } else {
      addFloatText(en.x, en.y - en.radius * 0.8, "-" + dmg, colorOverride || "#f8fafc", false);
    }

    if (en.isBoss) {
      const pct = Math.max(0, (en.hp / en.maxHp) * 100);
      elBossHpFill.style.width = pct + "%";
    }

    if (en.hp <= 0) {
      handleEnemyDeath(en);
    }
  }

  function handleEnemyDeath(en) {
    state.gold += en.gold;
    spawnExplosionParticles(en.x, en.y, en.color, en.isBoss ? 26 : 8, false);

    // 连环夺命语音：死亡分裂出 2 只高速未读语音小怪！
    if (en.splitter) {
      const miniScale = Math.max(1, en.maxHp / ENEMIES_DB.voice.hp);
      spawnEnemy("voice_mini", miniScale, en.x - 14, en.y);
      spawnEnemy("voice_mini", miniScale, en.x + 14, en.y);
    }

    // 绿植生态圈词条：中毒怪死亡向周围传染毒爆！
    if (en.poisonTimer > 0 && state.perks.poisonExplode) {
      const splashDmg = Math.max(8, Math.round(en.poisonDps * 1.4));
      battle.shockwaves.push({
        x: en.x,
        y: en.y,
        r: 6,
        maxR: 48,
        color: "#4ade80",
        alpha: 0.85
      });
      for (let i = 0; i < battle.enemies.length; i++) {
        const other = battle.enemies[i];
        if (other.uid !== en.uid && other.hp > 0 && Math.hypot(other.x - en.x, other.y - en.y) < 48) {
          other.poisonTimer = Math.max(other.poisonTimer, 3.2);
          other.poisonDps = Math.max(other.poisonDps, en.poisonDps);
          applyDamageToEnemy(other, splashDmg, false, "#86efac");
        }
      }
    }

    if (en.isBoss) {
      DeskAudio.playCoin();
      elBossBarWrap.classList.add("hidden");
      addFloatText(en.x, en.y, "💰BOSS赏金 +" + en.gold, "#fbbf24", true);
    }
  }

  function flashBackpackWeaponDom(itemId) {
    const node = elItemsLayer.querySelector('[data-id="' + itemId + '"]');
    if (!node) return;
    node.classList.add("firing");
    setTimeout(function () {
      node.classList.remove("firing");
    }, 105);
  }

  function fireWeapon(item, idx, totalItems) {
    const def = WEAPONS_DB[item.type];
    const origin = getWeaponTurretPosition(idx, totalItems);
    item._recoil = 1.0;
    flashBackpackWeaponDom(item.id);

    // 招财猫：摇爪撒吉祥金星
    if (item.type === "luckycat") {
      spawnExplosionParticles(origin.x, origin.y - 6, "#fbbf24", 4, false);
      addFloatText(origin.x, origin.y - 12, "🧧招财~", "#fde68a", false);
      return;
    }

    // 快充头：释放一道轻快超频电弧电击最近怪
    if (item.type === "charger") {
      const target = findNearestEnemy(origin.x, origin.y);
      if (target) {
        const zapDmg = Math.round(
          9 * TIER_INFO[item.level].dmgMul * MetaHelper.getWeaponMetaMul("charger", meta)
        );
        battle.shockwaves.push({
          x: target.x,
          y: target.y,
          r: 4,
          maxR: 22,
          color: "#facc15",
          alpha: 0.9
        });
        applyDamageToEnemy(target, zapDmg, false, "#fef08a");
      }
      return;
    }

    if (battle.enemies.length === 0) return;

    const extraPierce = state.perks.bonusPierce || 0;

    if (item.type === "americano") {
      // 冰美式：3 颗（双倍词条 5 颗）高频散射水弹
      const target = findNearestEnemy(origin.x, origin.y) || { x: origin.x, y: 40 };
      const baseAng = Math.atan2(target.y - origin.y, target.x - origin.x);
      const count = state.perks.doubleAmericano ? 5 : 3;
      const spread = 0.16;
      for (let k = 0; k < count; k++) {
        const ang = baseAng + (k - (count - 1) / 2) * spread;
        const roll = rollDamageAndCrit(item, def);
        battle.bullets.push({
          kind: "ice",
          x: origin.x,
          y: origin.y,
          vx: Math.cos(ang) * 285,
          vy: Math.sin(ang) * 285,
          r: 4.5,
          dmg: roll.dmg,
          isCrit: roll.isCrit,
          pierce: 1 + extraPierce,
          hitIds: {},
          color: "#38bdf8"
        });
      }
      DeskAudio.playAmericano();
      return;
    }

    if (item.type === "keyboard") {
      // 青轴键盘：高速键帽穿透弹 + 高暴击敲击声！
      const target = findNearestEnemy(origin.x, origin.y);
      if (!target) return;
      const ang = Math.atan2(target.y - origin.y, target.x - origin.x);
      const roll = rollDamageAndCrit(item, def);
      const keys = ["ESC", "CTRL", "Z", "DEL", "F5", "TAB"];
      battle.bullets.push({
        kind: "keycap",
        label: keys[Math.floor(Math.random() * keys.length)],
        x: origin.x,
        y: origin.y,
        vx: Math.cos(ang) * 370,
        vy: Math.sin(ang) * 370,
        r: 7,
        dmg: roll.dmg,
        isCrit: roll.isCrit,
        pierce: (def.pierce || 2) + extraPierce,
        hitIds: {},
        color: roll.isCrit ? "#fde047" : "#93c5fd"
      });
      if (roll.isCrit) {
        DeskAudio.playKeyCrit();
      } else {
        DeskAudio.playKeyShot();
      }
      return;
    }

    if (item.type === "pan") {
      // 不粘甩锅盾：发射大型回旋平底锅 + 恢复工位护盾！
      const shieldAdd = Math.round(
        def.shieldGain *
          TIER_INFO[item.level].dmgMul *
          MetaHelper.getWeaponMetaMul("pan", meta) *
          (1 + (state.perks.shieldBoost || 0))
      );
      state.shield = Math.min(getMaxShieldCap(), state.shield + shieldAdd);
      addFloatText(origin.x, origin.y - 10, "+🛡️" + shieldAdd, "#38bdf8", false);

      const target = findDenseClusterTarget() || { x: origin.x, y: 55 };
      const ang = Math.atan2(42 - origin.y, target.x - origin.x);
      const roll = rollDamageAndCrit(item, def);
      battle.bullets.push({
        kind: "pan",
        x: origin.x,
        y: origin.y,
        originX: origin.x,
        originY: origin.y,
        vx: Math.cos(ang) * 215,
        vy: Math.sin(ang) * 215,
        returning: false,
        spin: 0,
        r: 17,
        dmg: roll.dmg,
        isCrit: roll.isCrit,
        pierce: 999,
        hitIds: {},
        color: "#34d399"
      });
      DeskAudio.playPan();
      return;
    }

    if (item.type === "cactus") {
      // 仙人掌：追踪毒刺 + 持续掉血 DoT
      const target = findNearestEnemy(origin.x, origin.y);
      if (!target) return;
      const ang = Math.atan2(target.y - origin.y, target.x - origin.x);
      const roll = rollDamageAndCrit(item, def);
      const poisonDps = Math.round(
        def.poisonDps *
          TIER_INFO[item.level].dmgMul *
          MetaHelper.getWeaponMetaMul("cactus", meta) *
          (1 + (synergyMap[item.id] ? synergyMap[item.id].dmgBonus : 0)) *
          (1 + (state.perks.poisonBoost || 0))
      );
      battle.bullets.push({
        kind: "cactus",
        targetUid: target.uid,
        x: origin.x,
        y: origin.y,
        vx: Math.cos(ang) * 245,
        vy: Math.sin(ang) * 245,
        r: 5,
        dmg: roll.dmg,
        isCrit: roll.isCrit,
        poisonDps: poisonDps,
        pierce: 1 + extraPierce,
        hitIds: {},
        color: "#4ade80"
      });
      DeskAudio.playCactus();
      return;
    }

    if (item.type === "headphones") {
      // 降噪耳机力场：前排声波震退减速圈！
      const front = findFrontmostEnemy();
      if (!front) return;
      const radius = Math.round(86 * (1 + (state.perks.bassBoost || 0)));
      const kb = def.knockback * (1 + (state.perks.bassBoost || 0));
      const roll = rollDamageAndCrit(item, def);

      battle.shockwaves.push({
        x: front.x,
        y: front.y,
        r: 8,
        maxR: radius,
        color: "#c084fc",
        alpha: 0.95
      });

      for (let i = battle.enemies.length - 1; i >= 0; i--) {
        const en = battle.enemies[i];
        if (Math.hypot(en.x - front.x, en.y - front.y) <= radius + en.radius) {
          en.slowTimer = 2.5;
          en.slowFactor = state.perks.bassBoost ? 0.6 : def.slowFactor;
          const pushMul = en.isBoss ? 0.25 : 1;
          en.y = Math.max(28, en.y - kb * pushMul);
          applyDamageToEnemy(en, roll.dmg, roll.isCrit, "#e9d5ff");
        }
      }
      DeskAudio.playHeadphones();
      return;
    }

    if (item.type === "printer") {
      // 暴走打印机：抛投巨型 A4 纸炸弹！
      const cluster = findDenseClusterTarget();
      if (!cluster) return;
      const roll = rollDamageAndCrit(item, def);
      battle.bombs.push({
        startX: origin.x,
        startY: origin.y,
        targetX: cluster.x,
        targetY: cluster.y,
        t: 0,
        duration: 0.48,
        dmg: roll.dmg,
        isCrit: roll.isCrit,
        blastR: Math.round(def.blastRadius * (1 + (state.perks.blastBoost || 0)))
      });
      return;
    }
  }

  let cdDomSyncAcc = 0;

  function updateBattle(rawDt) {
    if (!battle.active || battle.paused) return;
    const dt = Math.min(0.05, rawDt) * state.speedMul;
    battle.elapsed += dt;

    if (battle.shakeTime > 0) {
      battle.shakeTime = Math.max(0, battle.shakeTime - rawDt);
    }

    // 1. 按波次时间表刷怪
    while (
      battle.plan &&
      battle.spawnIdx < battle.plan.spawns.length &&
      battle.elapsed >= battle.plan.spawns[battle.spawnIdx].delay
    ) {
      const sp = battle.plan.spawns[battle.spawnIdx];
      spawnEnemy(sp.type, sp.hpScale);
      battle.spawnIdx += 1;
    }

    // 2. 背包武器冷却推进与自动开火
    const globalSpd = state.perks.globalSpeed || 0;
    for (let i = 0; i < state.items.length; i++) {
      const it = state.items[i];
      const def = WEAPONS_DB[it.type];
      const syn = synergyMap[it.id] || { speedBonus: 0 };
      const rate = 1 + syn.speedBonus + globalSpd;
      battle.weaponTimers[it.id] = (battle.weaponTimers[it.id] || 0) + dt * rate;
      if (it._recoil > 0) {
        it._recoil = Math.max(0, it._recoil - rawDt * 6);
      }

      if (battle.weaponTimers[it.id] >= def.cooldown) {
        battle.weaponTimers[it.id] -= def.cooldown;
        fireWeapon(it, i, state.items.length);
      }
    }

    // 同步下屏背包格子里的冷却遮罩高度
    cdDomSyncAcc += rawDt;
    if (cdDomSyncAcc >= 0.045) {
      cdDomSyncAcc = 0;
      for (let i = 0; i < state.items.length; i++) {
        const it = state.items[i];
        const def = WEAPONS_DB[it.type];
        const pct = Math.min(100, Math.max(0, ((battle.weaponTimers[it.id] || 0) / def.cooldown) * 100));
        const node = elItemsLayer.querySelector('[data-id="' + it.id + '"]');
        if (node) {
          const sweeps = node.querySelectorAll(".cd-sweep");
          for (let k = 0; k < sweeps.length; k++) {
            sweeps[k].style.height = pct + "%";
          }
        }
      }
    }

    // 3. 更新抛投 A4 炸弹
    for (let i = battle.bombs.length - 1; i >= 0; i--) {
      const b = battle.bombs[i];
      b.t += dt / b.duration;
      if (b.t >= 1) {
        battle.bombs.splice(i, 1);
        DeskAudio.playExplosion();
        battle.shakeTime = 0.16;
        battle.shakeMag = 4;
        battle.shockwaves.push({
          x: b.targetX,
          y: b.targetY,
          r: 8,
          maxR: b.blastR,
          color: "#fb923c",
          alpha: 1
        });
        spawnExplosionParticles(b.targetX, b.targetY, "#f8fafc", 12, true);
        for (let k = battle.enemies.length - 1; k >= 0; k--) {
          const en = battle.enemies[k];
          if (Math.hypot(en.x - b.targetX, en.y - b.targetY) <= b.blastR + en.radius) {
            applyDamageToEnemy(en, b.dmg, b.isCrit, "#fdba74");
          }
        }
      }
    }

    // 4. 更新直射/追踪/回旋弹幕
    for (let i = battle.bullets.length - 1; i >= 0; i--) {
      const bl = battle.bullets[i];

      if (bl.kind === "cactus") {
        // 追踪毒刺自动微调朝向目标怪
        let target = null;
        for (let m = 0; m < battle.enemies.length; m++) {
          if (battle.enemies[m].uid === bl.targetUid) {
            target = battle.enemies[m];
            break;
          }
        }
        if (!target) target = findNearestEnemy(bl.x, bl.y);
        if (target) {
          const desired = Math.atan2(target.y - bl.y, target.x - bl.x);
          const cur = Math.atan2(bl.vy, bl.vx);
          let diff = desired - cur;
          while (diff > Math.PI) diff -= Math.PI * 2;
          while (diff < -Math.PI) diff += Math.PI * 2;
          const nextAng = cur + diff * Math.min(1, dt * 8.5);
          const spd = Math.hypot(bl.vx, bl.vy);
          bl.vx = Math.cos(nextAng) * spd;
          bl.vy = Math.sin(nextAng) * spd;
        }
      } else if (bl.kind === "pan") {
        bl.spin += dt * 15;
        if (!bl.returning && (bl.y <= 38 || bl.x <= 18 || bl.x >= canvasW - 18)) {
          bl.returning = true;
          bl.hitIds = {}; // 回程可再次横扫一轮伤害！
        }
        if (bl.returning) {
          const ang = Math.atan2(bl.originY - bl.y, bl.originX - bl.x);
          bl.vx = Math.cos(ang) * 245;
          bl.vy = Math.sin(ang) * 245;
          if (Math.hypot(bl.originX - bl.x, bl.originY - bl.y) < 18) {
            battle.bullets.splice(i, 1);
            continue;
          }
        }
      }

      bl.x += bl.vx * dt;
      bl.y += bl.vy * dt;

      if (bl.x < -30 || bl.x > canvasW + 30 || bl.y < -35 || bl.y > canvasH + 35) {
        battle.bullets.splice(i, 1);
        continue;
      }

      // 碰撞检测
      let removed = false;
      for (let k = battle.enemies.length - 1; k >= 0; k--) {
        const en = battle.enemies[k];
        if (en.hp <= 0 || bl.hitIds[en.uid]) continue;
        if (Math.hypot(en.x - bl.x, en.y - bl.y) <= en.radius + bl.r) {
          bl.hitIds[en.uid] = true;
          if (bl.kind === "cactus") {
            en.poisonTimer = 4.0;
            en.poisonDps = Math.max(en.poisonDps, bl.poisonDps);
          }
          applyDamageToEnemy(en, bl.dmg, bl.isCrit, bl.color);
          bl.pierce -= 1;
          if (bl.pierce <= 0) {
            battle.bullets.splice(i, 1);
            removed = true;
            break;
          }
        }
      }
      if (removed) continue;
    }

    // 5. 更新怪物推进、中毒结算、Boss召唤与撞击工位防线
    const deskY = getDeskLineY();
    for (let i = battle.enemies.length - 1; i >= 0; i--) {
      const en = battle.enemies[i];
      if (en.hp <= 0) {
        battle.enemies.splice(i, 1);
        continue;
      }

      // 持续中毒掉血
      if (en.poisonTimer > 0) {
        en.poisonTimer -= dt;
        en.poisonTickAcc += dt;
        if (en.poisonTickAcc >= 0.5) {
          en.poisonTickAcc -= 0.5;
          const tickDmg = Math.max(1, Math.round(en.poisonDps * 0.5));
          applyDamageToEnemy(en, tickDmg, false, "#4ade80");
          if (en.hp <= 0) {
            battle.enemies.splice(i, 1);
            continue;
          }
        }
      }

      if (en.slowTimer > 0) {
        en.slowTimer = Math.max(0, en.slowTimer - dt);
      }
      if (en.deskHitCd > 0) {
        en.deskHitCd = Math.max(0, en.deskHitCd - dt);
      }

      // Boss 定期召唤临时改稿小怪与乱码 Bug
      if (en.isBoss) {
        en.summonTimer -= dt;
        if (en.summonTimer <= 0) {
          en.summonTimer = 4.6;
          const minionScale = Math.pow(1.2, state.wave - 1);
          spawnEnemy("bug", minionScale, en.x - 28, en.y + 14);
          spawnEnemy("doc", minionScale, en.x + 28, en.y + 14);
          addFloatText(en.x, en.y - 30, "📢今晚必须上线!", "#fda4af", true);
        }
      }

      const spdMul = en.slowTimer > 0 ? 1 - en.slowFactor : 1;
      en.phase += dt * 5;
      if (en.dasher) {
        en.x += Math.sin(en.phase * 1.4) * 42 * dt * spdMul;
        en.x = Math.max(en.radius + 6, Math.min(canvasW - en.radius - 6, en.x));
      }
      en.y += en.speed * spdMul * dt;

      // 抵达工位防线造成伤害并被防线弹开
      if (en.y + en.radius >= deskY) {
        en.y = deskY - en.radius - (en.isBoss ? 12 : 28);
        if (en.deskHitCd <= 0) {
          en.deskHitCd = 1.05;
          let dmgLeft = en.damage;
          if (state.shield > 0) {
            const absorbed = Math.min(state.shield, dmgLeft);
            state.shield -= absorbed;
            dmgLeft -= absorbed;
            addFloatText(en.x, deskY - 12, "🛡️抵挡-" + absorbed, "#38bdf8", false);
          }
          if (dmgLeft > 0) {
            state.hp = Math.max(0, state.hp - dmgLeft);
            battle.shakeTime = 0.18;
            battle.shakeMag = 5;
            DeskAudio.playError();
            addFloatText(en.x, deskY - 14, "💔-" + dmgLeft, "#f87171", true);
          }

          if (state.hp <= 0) {
            triggerDefeat();
            return;
          }
        }
      }
    }

    // 6. 检查本波是否全部歼灭！
    if (
      battle.plan &&
      battle.spawnIdx >= battle.plan.spawns.length &&
      battle.enemies.length === 0
    ) {
      completeCurrentWave();
      return;
    }

    renderTopHud();
  }

  function updateVisualEffects(rawDt) {
    for (let i = battle.shockwaves.length - 1; i >= 0; i--) {
      const sw = battle.shockwaves[i];
      sw.r += (sw.maxR - sw.r) * Math.min(1, rawDt * 11) + 45 * rawDt;
      sw.alpha -= rawDt * 2.4;
      if (sw.alpha <= 0 || sw.r >= sw.maxR) {
        battle.shockwaves.splice(i, 1);
      }
    }

    for (let i = battle.particles.length - 1; i >= 0; i--) {
      const p = battle.particles[i];
      p.x += p.vx * rawDt;
      p.y += p.vy * rawDt;
      p.life -= rawDt;
      if (p.life <= 0) battle.particles.splice(i, 1);
    }

    for (let i = battle.floatTexts.length - 1; i >= 0; i--) {
      const ft = battle.floatTexts[i];
      ft.y += ft.vy * rawDt;
      ft.life -= rawDt;
      if (ft.life <= 0) battle.floatTexts.splice(i, 1);
    }
  }

  function triggerDefeat() {
    battle.active = false;
    battle.paused = true;
    if (!battle._defeatSubsidyGiven) {
      battle._defeatSubsidyGiven = true;
      meta.vouchers += 8;
      meta.diamonds += 15;
      saveMeta();
    }
    if (elGameoverMetaBox) {
      elGameoverMetaBox.innerHTML =
        "🎁 本局打卡补贴已入账：<strong>📄 绩效期权券 +8 · 💎 摸鱼钻石 +15</strong>";
    }
    renderTopHud();
    elGameoverDesc.textContent =
      "你在第 " + state.wave + " 波被汹涌的临时需求攻破了工位防线！可看3秒广告满血清屏复活，或先去职级晋升变强！";
    elGameoverModal.classList.remove("hidden");
  }

  function completeCurrentWave() {
    battle.active = false;
    battle.bullets = [];
    battle.bombs = [];
    elBossBarWrap.classList.add("hidden");

    // 重置武器冷却遮罩高度为 0%
    const sweeps = elItemsLayer.querySelectorAll(".cd-sweep");
    for (let i = 0; i < sweeps.length; i++) {
      sweeps[i].style.height = "0%";
    }

    const clearedWave = state.wave;
    const isBoss = clearedWave % 5 === 0;
    const goldMul = 1 + (state.perks.goldBoost ? state.perks.goldBoost * 0.35 : 0);
    const waveGold = Math.round((battle.plan ? battle.plan.clearGold : 20) * goldMul);

    // 结算背包内所有「🧧 摸鱼招财猫」加班补贴！
    let catGold = 0;
    for (let i = 0; i < state.items.length; i++) {
      if (state.items[i].type === "luckycat") {
        catGold += GridMath.getLuckyCatPayout(state.items[i].level, state.perks, meta);
      }
    }
    state.gold += waveGold + catGold;
    state.hp = Math.min(state.maxHp, state.hp + 15);
    state.shield = 0;

    // Boss 波恢复 1 次免费刷新特权
    if (isBoss && (meta.talents.free_refresh || 0) > 0) {
      state.freeRefreshesLeft = Math.min(
        meta.talents.free_refresh,
        (state.freeRefreshesLeft || 0) + 1
      );
    }

    // 掉落局外「📄 绩效期权券」与「💎 摸鱼钻石」！
    let dropVouchers = 12 + clearedWave * 3 + (isBoss ? 18 : 0);
    let dropDiamonds = 25 + clearedWave * 5 + (isBoss ? 45 : 0);
    if (clearedWave === 10 && !state.endlessMode) {
      dropVouchers += 80;
      dropDiamonds += 180;
    }
    meta.vouchers += dropVouchers;
    meta.diamonds += dropDiamonds;
    saveMeta();

    // 记录并上报 Aha Moment 与全服云端最高波次排行
    if (clearedWave > bestWave) {
      bestWave = clearedWave;
      try {
        localStorage.setItem(BEST_WAVE_KEY, String(bestWave));
      } catch (e) {}
    }
    trackAhaMoment("wave_clear", { wave: clearedWave, bestWave: bestWave });
    submitScoreToCloud(bestWave);

    // 奖励扩容拼图块（每波送 2 格待点亮拼图块；若已满 25 格则折算额外金币！）
    let bonusExpandMsg = "";
    if (countUnlockedSlots() < 25) {
      state.expandTokens += 2;
      bonusExpandMsg = " · 🧩×2";
    } else {
      state.gold += 20;
    }

    DeskAudio.playVictory();
    bumpGoldAnim();
    spawnCanvasCelebration("#4ade80");

    addFloatText(
      canvasW * 0.5,
      canvasH * 0.42,
      "🎁 掉落 📄+" + dropVouchers + " · 💎+" + dropDiamonds,
      "#38bdf8",
      true
    );
    if (catGold > 0) {
      addFloatText(canvasW * 0.5, canvasH * 0.58, "🧧招财猫补贴 +" + catGold + "💰", "#fbbf24", true);
    }

    // 第 10 波完整章节通关弹窗！
    if (clearedWave === 10 && !state.endlessMode) {
      state.wave = 10;
      saveGame();
      renderAll();
      if (elVictoryMetaBox) {
        elVictoryMetaBox.innerHTML =
          "🎊 章节通关豪礼入账：<strong>📄 期权券 +" +
          dropVouchers +
          " · 💎 摸鱼钻石 +" +
          dropDiamonds +
          "</strong>";
      }
      elVictoryDesc.textContent =
        "成功击溃第 10 波周五晚八点紧急需求王！获得 +" +
        (waveGold + catGold) +
        "💰！快去茶水间盲盒十连抽或挑战无尽模式！";
      elVictoryModal.classList.remove("hidden");
      return;
    }

    state.wave += 1;
    rollShopSlots(false);
    saveGame();
    renderAll();

    showBattleBanner(
      "🎉 第" +
        clearedWave +
        "波胜！+" +
        (waveGold + catGold) +
        "💰 · 📄+" +
        dropVouchers +
        " 💎+" +
        dropDiamonds +
        bonusExpandMsg,
      2600
    );

    if (shouldOfferPerkAfterWave(clearedWave)) {
      setTimeout(function () {
        if (!battle.active) openPerkModal();
      }, 520);
    }
  }

  /* ==================== Canvas 战场绘制 ==================== */
  function drawBattlefield() {
    ctx.save();
    if (battle.shakeTime > 0) {
      const dx = (Math.random() - 0.5) * battle.shakeMag * 2;
      const dy = (Math.random() - 0.5) * battle.shakeMag * 2;
      ctx.translate(dx, dy);
    }

    ctx.clearRect(-10, -10, canvasW + 20, canvasH + 20);

    // 1. 职场工位地板透视网格线
    ctx.strokeStyle = "rgba(56, 189, 248, 0.08)";
    ctx.lineWidth = 1;
    const stepX = 38;
    for (let x = 0; x <= canvasW; x += stepX) {
      ctx.beginPath();
      ctx.moveTo(x, 30);
      ctx.lineTo(x, canvasH);
      ctx.stroke();
    }
    for (let y = 40; y < canvasH; y += 34) {
      ctx.beginPath();
      ctx.moveTo(0, y);
      ctx.lineTo(canvasW, y);
      ctx.stroke();
    }

    // 2. 工位桌面防线与护盾能量障壁
    const deskY = getDeskLineY();
    ctx.fillStyle = "rgba(30, 41, 59, 0.92)";
    ctx.fillRect(0, deskY, canvasW, canvasH - deskY);

    ctx.beginPath();
    ctx.moveTo(0, deskY);
    ctx.lineTo(canvasW, deskY);
    ctx.lineWidth = state.shield > 0 ? 3.5 : 2;
    ctx.strokeStyle = state.shield > 0 ? "#38bdf8" : "rgba(74, 222, 128, 0.72)";
    ctx.stroke();

    // 绘制工位上已装备神装的迷你炮台阵列
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    for (let i = 0; i < state.items.length; i++) {
      const it = state.items[i];
      const def = WEAPONS_DB[it.type];
      const pos = getWeaponTurretPosition(i, state.items.length);
      const kickY = (it._recoil || 0) * 5;

      ctx.beginPath();
      ctx.arc(pos.x, pos.y + kickY, 10, 0, Math.PI * 2);
      ctx.fillStyle = "rgba(15, 23, 42, 0.85)";
      ctx.fill();
      ctx.lineWidth = 1.6;
      ctx.strokeStyle = TIER_INFO[it.level].color;
      ctx.stroke();

      ctx.font = "13px sans-serif";
      ctx.fillText(def.emoji, pos.x, pos.y + kickY + 0.5);
    }

    // 3. 声波/爆炸冲击波圆环
    for (let i = 0; i < battle.shockwaves.length; i++) {
      const sw = battle.shockwaves[i];
      ctx.save();
      ctx.globalAlpha = Math.max(0, sw.alpha);
      ctx.beginPath();
      ctx.arc(sw.x, sw.y, sw.r, 0, Math.PI * 2);
      ctx.lineWidth = 3;
      ctx.strokeStyle = sw.color;
      ctx.stroke();
      ctx.fillStyle = sw.color;
      ctx.globalAlpha = Math.max(0, sw.alpha * 0.16);
      ctx.fill();
      ctx.restore();
    }

    // 4. 绘制职场怪群与 Boss
    for (let i = 0; i < battle.enemies.length; i++) {
      const en = battle.enemies[i];
      ctx.save();

      // 怪物底座光环（中毒显绿光，减速显紫冰光，Boss显红警光）
      ctx.beginPath();
      ctx.arc(en.x, en.y, en.radius + 2, 0, Math.PI * 2);
      if (en.isBoss) {
        ctx.fillStyle = "rgba(239, 68, 68, 0.28)";
        ctx.strokeStyle = "#ef4444";
      } else if (en.poisonTimer > 0) {
        ctx.fillStyle = "rgba(74, 222, 128, 0.26)";
        ctx.strokeStyle = "#4ade80";
      } else if (en.slowTimer > 0) {
        ctx.fillStyle = "rgba(192, 132, 252, 0.26)";
        ctx.strokeStyle = "#c084fc";
      } else {
        ctx.fillStyle = "rgba(15, 23, 42, 0.62)";
        ctx.strokeStyle = "rgba(148, 163, 184, 0.45)";
      }
      ctx.lineWidth = en.isBoss ? 2.4 : 1.3;
      ctx.fill();
      ctx.stroke();

      ctx.font = Math.round(en.radius * 1.45) + "px sans-serif";
      ctx.fillText(en.emoji, en.x, en.y + 1);

      // 小怪头顶迷你血条
      if (!en.isBoss && en.hp < en.maxHp) {
        const bw = en.radius * 1.9;
        const bh = 3.5;
        const bx = en.x - bw * 0.5;
        const by = en.y - en.radius - 7;
        ctx.fillStyle = "rgba(15, 23, 42, 0.85)";
        ctx.fillRect(bx, by, bw, bh);
        ctx.fillStyle = en.poisonTimer > 0 ? "#4ade80" : "#f43f5e";
        ctx.fillRect(bx, by, bw * Math.max(0, en.hp / en.maxHp), bh);
      }
      ctx.restore();
    }

    // 5. 绘制弹幕（冰美式水滴、键帽穿透弹、回旋平底锅、仙人掌毒刺）
    for (let i = 0; i < battle.bullets.length; i++) {
      const bl = battle.bullets[i];
      ctx.save();
      if (bl.kind === "pan") {
        ctx.translate(bl.x, bl.y);
        ctx.rotate(bl.spin);
        ctx.beginPath();
        ctx.arc(0, 0, bl.r, 0, Math.PI * 2);
        ctx.strokeStyle = "rgba(52, 211, 153, 0.65)";
        ctx.lineWidth = 2;
        ctx.stroke();
        ctx.font = "21px sans-serif";
        ctx.fillText("🍳", 0, 0);
      } else if (bl.kind === "keycap") {
        ctx.translate(bl.x, bl.y);
        ctx.fillStyle = bl.isCrit ? "#f59e0b" : "#1e3a8a";
        ctx.strokeStyle = bl.color;
        ctx.lineWidth = 1.5;
        ctx.beginPath();
        ctx.roundRect ? ctx.roundRect(-10, -6.5, 20, 13, 3) : ctx.rect(-10, -6.5, 20, 13);
        ctx.fill();
        ctx.stroke();
        ctx.fillStyle = "#ffffff";
        ctx.font = "bold 7.5px monospace";
        ctx.fillText(bl.label || "KEY", 0, 0.5);
      } else if (bl.kind === "cactus") {
        const ang = Math.atan2(bl.vy, bl.vx);
        ctx.translate(bl.x, bl.y);
        ctx.rotate(ang);
        ctx.fillStyle = "#4ade80";
        ctx.beginPath();
        ctx.moveTo(8, 0);
        ctx.lineTo(-5, -3.5);
        ctx.lineTo(-5, 3.5);
        ctx.closePath();
        ctx.fill();
      } else {
        ctx.beginPath();
        ctx.arc(bl.x, bl.y, bl.r, 0, Math.PI * 2);
        ctx.fillStyle = bl.color;
        ctx.fill();
        ctx.beginPath();
        ctx.arc(bl.x - 1, bl.y - 1, bl.r * 0.45, 0, Math.PI * 2);
        ctx.fillStyle = "#ffffff";
        ctx.fill();
      }
      ctx.restore();
    }

    // 6. 绘制抛投飞行中的 A4 纸炸弹与落点预警圈
    for (let i = 0; i < battle.bombs.length; i++) {
      const b = battle.bombs[i];
      ctx.save();
      ctx.beginPath();
      ctx.arc(b.targetX, b.targetY, b.blastR * 0.45, 0, Math.PI * 2);
      ctx.strokeStyle = "rgba(251, 146, 60, 0.5)";
      ctx.setLineDash([4, 4]);
      ctx.stroke();
      ctx.setLineDash([]);

      const curX = b.startX + (b.targetX - b.startX) * b.t;
      const arcLift = Math.sin(b.t * Math.PI) * 46;
      const curY = b.startY + (b.targetY - b.startY) * b.t - arcLift;
      ctx.translate(curX, curY);
      ctx.rotate(b.t * 9);
      ctx.font = "20px sans-serif";
      ctx.fillText("📄", 0, 0);
      ctx.restore();
    }

    // 7. 爆炸粒子与飞舞 A4 纸屑
    for (let i = 0; i < battle.particles.length; i++) {
      const p = battle.particles[i];
      ctx.save();
      ctx.globalAlpha = Math.max(0, p.life / p.maxLife);
      ctx.fillStyle = p.color;
      if (p.paper) {
        ctx.translate(p.x, p.y);
        ctx.rotate(p.rot + p.life * 8);
        ctx.fillRect(-3.5, -2.5, 7, 5);
      } else {
        ctx.beginPath();
        ctx.arc(p.x, p.y, 2.5, 0, Math.PI * 2);
        ctx.fill();
      }
      ctx.restore();
    }

    // 8. 整备阶段空场引导文案
    if (!battle.active) {
      ctx.save();
      ctx.fillStyle = "rgba(226, 232, 240, 0.72)";
      ctx.font = "bold 12.5px -apple-system, PingFang SC, sans-serif";
      ctx.fillText(
        "🛠️ 整备阶段：拖拽整理下方工位神装，点击「开始迎战」倾泻弹幕！",
        canvasW * 0.5,
        canvasH * 0.48
      );
      ctx.restore();
    }

    // 9. 飘字伤害与暴击大字
    for (let i = 0; i < battle.floatTexts.length; i++) {
      const ft = battle.floatTexts[i];
      ctx.save();
      ctx.globalAlpha = Math.min(1, (ft.life / ft.maxLife) * 1.4);
      ctx.font = ft.big
        ? "900 14.5px -apple-system, PingFang SC, sans-serif"
        : "800 11px -apple-system, PingFang SC, sans-serif";
      ctx.lineWidth = 3;
      ctx.strokeStyle = "rgba(11, 16, 32, 0.9)";
      ctx.strokeText(ft.text, ft.x, ft.y);
      ctx.fillStyle = ft.color;
      ctx.fillText(ft.text, ft.x, ft.y);
      ctx.restore();
    }

    ctx.restore();
  }

  /* ==================== 海彼式「💼 职级晋升 & 🎁 茶水间盲盒 & 🏆 全服排行」系统 ==================== */
  let currentMetaTab = "talent";

  const BASELINE_RIVALS = [
    { entry_key: "npc_1", display_name: "海淀青轴剑圣", score: 26, rank: "🐉摸鱼合伙人" },
    { entry_key: "npc_2", display_name: "冰美式永动机", score: 21, rank: "👑部门总监" },
    { entry_key: "npc_3", display_name: "周五准点溜神", score: 17, rank: "👑部门总监" },
    { entry_key: "npc_4", display_name: "带薪如厕王者", score: 14, rank: "🎖️资深专家" },
    { entry_key: "npc_5", display_name: "张江甩锅大师", score: 11, rank: "🎖️资深专家" },
    { entry_key: "npc_6", display_name: "茶水间欧皇阿琳", score: 8, rank: "💼专员" },
    { entry_key: "npc_7", display_name: "新入职小透明", score: 4, rank: "🌱实习生" }
  ];

  function switchMetaTab(tabName) {
    currentMetaTab = tabName;
    const tabBtns = elMetaTabs.querySelectorAll(".meta-tab");
    for (let i = 0; i < tabBtns.length; i++) {
      tabBtns[i].classList.toggle("active", tabBtns[i].dataset.tab === tabName);
    }
    elMetaPaneTalent.classList.toggle("hidden", tabName !== "talent");
    elMetaPaneGacha.classList.toggle("hidden", tabName !== "gacha");
    elMetaPaneLeaderboard.classList.toggle("hidden", tabName !== "leaderboard");
    renderMetaModal();
    if (tabName === "leaderboard") {
      refreshCloudLeaderboard();
    }
  }

  function openMetaModal(defaultTab) {
    DeskAudio.unlock();
    battle.paused = true;
    elMetaModal.classList.remove("hidden");
    switchMetaTab(defaultTab || currentMetaTab || "talent");
  }

  function closeMetaModal() {
    elMetaModal.classList.add("hidden");
    if (
      elGameoverModal.classList.contains("hidden") &&
      elVictoryModal.classList.contains("hidden") &&
      elCodexModal.classList.contains("hidden")
    ) {
      battle.paused = false;
    }
    renderAll();
  }

  function renderMetaWallet() {
    elMetaVoucherVal.textContent = String(meta.vouchers);
    elMetaDiamondVal.textContent = String(meta.diamonds);
    elMetaPowerVal.textContent = String(MetaHelper.calcMetaPower(meta));
  }

  function renderTalentPane() {
    const rankInfo = MetaHelper.getCorpRankInfo(meta);
    elRankStepper.innerHTML = "";
    for (let i = 0; i < CORP_RANKS.length; i++) {
      const r = CORP_RANKS[i];
      const div = document.createElement("div");
      let cls = "rank-node";
      if (r.id === rankInfo.current.id) cls += " current";
      else if (rankInfo.totalLv >= r.minLv) cls += " reached";
      div.className = cls;
      div.innerHTML = '<span class="rank-node-ico">' + r.icon + "</span><span>" + r.name + "</span>";
      elRankStepper.appendChild(div);
    }

    elRankCurLabel.textContent =
      "当前：" +
      rankInfo.current.icon +
      " " +
      rankInfo.current.name +
      "（全局伤害 +" +
      Math.round(rankInfo.globalDmgBonus * 100) +
      "%）";

    if (rankInfo.next) {
      const need = Math.max(0, rankInfo.next.minLv - rankInfo.totalLv);
      elRankNextLabel.textContent = "再升 " + need + " 级晋升【" + rankInfo.next.name + "】";
      const prevMin = rankInfo.current.minLv;
      const span = Math.max(1, rankInfo.next.minLv - prevMin);
      const pct = Math.min(100, Math.round(((rankInfo.totalLv - prevMin) / span) * 100));
      elRankProgFill.style.width = pct + "%";
    } else {
      elRankNextLabel.textContent = "👑 已达职场巅峰【摸鱼合伙人】！";
      elRankProgFill.style.width = "100%";
    }

    elTalentList.innerHTML = "";
    for (let i = 0; i < TALENTS_DB.length; i++) {
      (function (t) {
        const lv = (meta.talents && meta.talents[t.id]) || 0;
        const isMax = lv >= t.maxLv;
        const cost = isMax ? 0 : t.costs[lv];
        const canAfford = !isMax && meta.vouchers >= cost;

        const row = document.createElement("div");
        row.className = "talent-row";
        row.innerHTML =
          '<div class="talent-left">' +
          '<div class="talent-ico">' +
          t.icon +
          "</div>" +
          "<div>" +
          '<div class="talent-title">' +
          t.name +
          '<span class="talent-lv-tag">Lv.' +
          lv +
          "/" +
          t.maxLv +
          "</span></div>" +
          '<div class="talent-eff">' +
          t.shortEffect(lv) +
          (isMax ? " (已满级)" : " → 下一级 " + t.shortEffect(lv + 1)) +
          "</div>" +
          '<div class="talent-desc">' +
          t.desc +
          "</div>" +
          "</div></div>";

        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = "talent-up-btn";
        btn.disabled = !canAfford;
        btn.textContent = isMax ? "MAX满级" : "📄" + cost + " 升阶";
        btn.addEventListener("click", function () {
          upgradeTalent(t.id);
        });
        row.appendChild(btn);
        elTalentList.appendChild(row);
      })(TALENTS_DB[i]);
    }
  }

  function upgradeTalent(talentId) {
    const def = TALENTS_DB.find(function (x) {
      return x.id === talentId;
    });
    if (!def) return;
    const lv = (meta.talents && meta.talents[talentId]) || 0;
    if (lv >= def.maxLv) return;
    const cost = def.costs[lv];
    if (meta.vouchers < cost) {
      DeskAudio.playError();
      showToast("📄 绩效期权券不足！通关每波迎战均可掉落期权券");
      return;
    }

    const oldRank = MetaHelper.getCorpRankInfo(meta).current.id;
    meta.vouchers -= cost;
    meta.talents[talentId] = lv + 1;

    // 即时将养成增益回馈到当前局内！
    if (talentId === "init_gold") {
      state.gold += 30;
    } else if (talentId === "max_shield") {
      state.maxHp += 15;
      state.hp += 15;
    } else if (talentId === "free_refresh") {
      state.freeRefreshesLeft = (state.freeRefreshesLeft || 0) + 1;
    }

    saveMeta();
    saveGame();
    const newRankInfo = MetaHelper.getCorpRankInfo(meta);
    if (newRankInfo.current.id !== oldRank) {
      DeskAudio.playPromote();
      spawnCanvasCelebration("#fde047");
      showToast(
        "🎊 恭喜晋升新职级：【" +
          newRankInfo.current.icon +
          " " +
          newRankInfo.current.name +
          "】全局伤害 +" +
          Math.round(newRankInfo.globalDmgBonus * 100) +
          "%！",
        3200
      );
      submitScoreToCloud(bestWave);
    } else {
      DeskAudio.playUnlock();
      showToast("✨ 天赋升级：【" + def.name + " Lv." + meta.talents[talentId] + "】已生效！");
    }
    renderMetaModal();
    renderAll();
  }

  function rollBlindboxes(boxCount, guaranteedJackpots) {
    const drops = [];
    for (let i = 0; i < boxCount; i++) {
      const wId = WEAPONS_ORDER[Math.floor(Math.random() * WEAPONS_ORDER.length)];
      const isJackpot = i < (guaranteedJackpots || 0) || Math.random() < 0.22;
      const count = isJackpot
        ? 6 + Math.floor(Math.random() * 3)
        : 3 + Math.floor(Math.random() * 3);
      meta.weaponShards[wId] = (meta.weaponShards[wId] || 0) + count;
      drops.push({ wId: wId, count: count, jackpot: isJackpot });
    }
    saveMeta();
    DeskAudio.playGacha(boxCount >= 10);
    spawnCanvasCelebration("#c084fc");

    elGachaResultTray.innerHTML = "";
    elGachaResultTray.classList.remove("hidden");
    for (let i = 0; i < drops.length; i++) {
      const d = drops[i];
      const def = WEAPONS_DB[d.wId];
      const chip = document.createElement("div");
      chip.className = "gacha-drop-chip" + (d.jackpot ? " jackpot" : "");
      chip.innerHTML =
        '<span style="font-size:17px">' +
        def.emoji +
        "</span>" +
        "<span>" +
        def.shortName +
        "</span>" +
        "<span>🧩×" +
        d.count +
        "</span>";
      elGachaResultTray.appendChild(chip);
    }
    renderMetaModal();
    renderAll();
  }

  function upgradeSingleWeaponMastery(wId) {
    const curStar = MetaHelper.getWeaponMetaStar(wId, meta);
    if (curStar >= 10) return false;
    const cost = MetaHelper.getShardCostForNextStar(curStar);
    if ((meta.weaponShards[wId] || 0) < cost) return false;
    meta.weaponShards[wId] -= cost;
    meta.weaponStars[wId] = curStar + 1;
    return true;
  }

  function renderGachaPane() {
    elWeaponMasteryGrid.innerHTML = "";
    let anyCanUp = false;
    for (let i = 0; i < WEAPONS_ORDER.length; i++) {
      (function (wId) {
        const def = WEAPONS_DB[wId];
        const star = MetaHelper.getWeaponMetaStar(wId, meta);
        const isMax = star >= 10;
        const shards = meta.weaponShards[wId] || 0;
        const cost = MetaHelper.getShardCostForNextStar(star);
        const canUp = !isMax && shards >= cost;
        if (canUp) anyCanUp = true;

        const pct = isMax ? 100 : Math.min(100, Math.round((shards / cost) * 100));
        const bonusPct = Math.round((MetaHelper.getWeaponMetaMul(wId, meta) - 1) * 100);

        const card = document.createElement("div");
        card.className = "mastery-card" + (canUp ? " can-up" : "");
        card.innerHTML =
          '<div class="mc-top">' +
          "<span>" +
          def.emoji +
          " " +
          def.shortName +
          "</span>" +
          '<span class="mc-star">★' +
          star +
          "阶</span>" +
          "</div>" +
          '<div class="mc-bonus">' +
          (wId === "luckycat"
            ? "局外招财 +" + (star - 1) * 20 + "%"
            : wId === "charger"
            ? "超频增伤 +" + (star - 1) * 6 + "%"
            : "面板伤害 +" + bonusPct + "%") +
          "</div>" +
          '<div class="mc-bot">' +
          '<div class="shard-bar">' +
          '<div class="shard-fill" style="width:' +
          pct +
          '%"></div>' +
          '<div class="shard-txt">' +
          (isMax ? "MAX" : shards + "/" + cost + " 碎片") +
          "</div>" +
          "</div>" +
          "</div>";

        const botRow = card.querySelector(".mc-bot");
        const upBtn = document.createElement("button");
        upBtn.type = "button";
        upBtn.className = "mc-up-btn";
        upBtn.disabled = !canUp;
        upBtn.textContent = isMax ? "满阶" : "⬆️升阶";
        upBtn.addEventListener("click", function () {
          if (upgradeSingleWeaponMastery(wId)) {
            saveMeta();
            DeskAudio.playPromote();
            showToast(
              "🌟 【" +
                def.shortName +
                "】晋升至 ★" +
                meta.weaponStars[wId] +
                "阶！局内伤害永久暴涨！"
            );
            renderMetaModal();
            renderAll();
          }
        });
        botRow.appendChild(upBtn);
        elWeaponMasteryGrid.appendChild(card);
      })(WEAPONS_ORDER[i]);
    }
    elUpgradeAllWeaponsBtn.disabled = !anyCanUp;
  }

  async function submitScoreToCloud(scoreWave) {
    if (!window.MatrixSDK || typeof window.MatrixSDK.submitScore !== "function") return null;
    const rankInfo = MetaHelper.getCorpRankInfo(meta);
    try {
      return await window.MatrixSDK.submitScore(
        "06-desk-backpack",
        meta.playerKey,
        meta.nickname || "工位战神",
        0,
        Math.max(1, scoreWave || bestWave),
        {
          rank: rankInfo.current.icon + rankInfo.current.name,
          power: MetaHelper.calcMetaPower(meta)
        }
      );
    } catch (_) {
      return null;
    }
  }

  async function refreshCloudLeaderboard() {
    elLbNicknameInput.value = meta.nickname || "";
    const rankInfo = MetaHelper.getCorpRankInfo(meta);
    elLbMyBanner.textContent =
      "我的最高坚守：第 " +
      bestWave +
      " 波 · " +
      rankInfo.current.icon +
      rankInfo.current.name +
      " · 战力 " +
      MetaHelper.calcMetaPower(meta);

    let cloudEntries = [];
    if (window.MatrixSDK && typeof window.MatrixSDK.getLeaderboard === "function") {
      try {
        const res = await window.MatrixSDK.getLeaderboard("06-desk-backpack");
        if (res && Array.isArray(res.entries)) {
          cloudEntries = res.entries;
        }
      } catch (_) {}
    }

    const mergedMap = {};
    for (let i = 0; i < BASELINE_RIVALS.length; i++) {
      const b = BASELINE_RIVALS[i];
      mergedMap[b.entry_key] = {
        entry_key: b.entry_key,
        display_name: b.display_name,
        score: b.score,
        rank: b.rank
      };
    }

    for (let i = 0; i < cloudEntries.length; i++) {
      const c = cloudEntries[i];
      let extra = {};
      try {
        extra = typeof c.extra_json === "string" ? JSON.parse(c.extra_json) : c.extra_json || {};
      } catch (_) {}
      mergedMap[c.entry_key] = {
        entry_key: c.entry_key,
        display_name: c.display_name,
        score: c.score,
        rank: extra.rank || "💼打工人"
      };
    }

    // 确保玩家本人始终显示在排行榜中
    const myExisting = mergedMap[meta.playerKey];
    mergedMap[meta.playerKey] = {
      entry_key: meta.playerKey,
      display_name: meta.nickname || "我",
      score: Math.max(bestWave, myExisting ? myExisting.score : 1),
      rank: rankInfo.current.icon + rankInfo.current.name
    };

    const list = Object.keys(mergedMap)
      .map(function (k) {
        return mergedMap[k];
      })
      .sort(function (a, b) {
        return b.score - a.score;
      })
      .slice(0, 15);

    elLbList.innerHTML = "";
    for (let i = 0; i < list.length; i++) {
      const rowData = list[i];
      const isMe = rowData.entry_key === meta.playerKey;
      const medal = i === 0 ? "🥇" : i === 1 ? "🥈" : i === 2 ? "🥉" : String(i + 1);
      const row = document.createElement("div");
      row.className = "lb-row" + (isMe ? " me" : "");
      row.innerHTML =
        '<span class="lb-rank-num">' +
        medal +
        "</span>" +
        '<div class="lb-name-wrap">' +
        '<span class="lb-name">' +
        rowData.display_name +
        (isMe ? " (我)" : "") +
        "</span>" +
        '<span class="lb-title-chip">' +
        (rowData.rank || "💼专员") +
        "</span>" +
        "</div>" +
        '<span class="lb-score">坚守第 ' +
        rowData.score +
        " 波</span>";
      elLbList.appendChild(row);
    }
  }

  function renderMetaModal() {
    renderMetaWallet();
    if (currentMetaTab === "talent") {
      renderTalentPane();
    } else if (currentMetaTab === "gacha") {
      renderGachaPane();
    }
  }

  // 绑定局外养成舱与排行榜所有交互按钮
  elOpenMetaBtn.addEventListener("click", function () {
    openMetaModal("talent");
  });
  elRankHudBtn.addEventListener("click", function () {
    openMetaModal("talent");
  });
  elMetaCurrencyStrip.addEventListener("click", function () {
    openMetaModal("gacha");
  });
  elLeaderboardHudBtn.addEventListener("click", function () {
    openMetaModal("leaderboard");
  });
  elGameoverMetaBtn.addEventListener("click", function () {
    elGameoverModal.classList.add("hidden");
    openMetaModal("talent");
  });
  elVictoryMetaBtn.addEventListener("click", function () {
    openMetaModal("gacha");
  });
  elMetaCloseBtn.addEventListener("click", closeMetaModal);

  elMetaTabs.addEventListener("click", function (e) {
    const btn = e.target.closest(".meta-tab");
    if (!btn) return;
    DeskAudio.playSnap();
    switchMetaTab(btn.dataset.tab);
  });

  elGachaAdBtn.addEventListener("click", function () {
    openRewardedAd(
      "🎁 免费开启茶水间盲盒 ×1 + 额外 10 期权券",
      function () {
        meta.vouchers += 10;
        rollBlindboxes(1, 0);
        showToast("🎉 免费盲盒开启！额外获赠 📄期权券 +10！");
      },
      "blindbox_free_draw"
    );
  });

  elGachaOneBtn.addEventListener("click", function () {
    if (meta.diamonds < 60) {
      DeskAudio.playError();
      showToast("💎 摸鱼钻石不足60！可点左侧「🎬免费单抽」或迎战掉落钻石");
      return;
    }
    meta.diamonds -= 60;
    rollBlindboxes(1, 0);
    showToast("🎁 茶水间盲盒开启成功！");
  });

  elGachaTenBtn.addEventListener("click", function () {
    if (meta.diamonds < 540) {
      DeskAudio.playError();
      showToast("💎 摸鱼钻石不足540！通关波次与Boss波掉落大量摸鱼钻石！");
      return;
    }
    meta.diamonds -= 540;
    rollBlindboxes(10, 2);
    showToast("🎊 豪华十连大暴击！快点击下方「✨一键全部升阶」强化神装！", 3200);
  });

  elUpgradeAllWeaponsBtn.addEventListener("click", function () {
    let upgradedCount = 0;
    let changed = true;
    while (changed) {
      changed = false;
      for (let i = 0; i < WEAPONS_ORDER.length; i++) {
        if (upgradeSingleWeaponMastery(WEAPONS_ORDER[i])) {
          upgradedCount += 1;
          changed = true;
        }
      }
    }
    if (upgradedCount > 0) {
      saveMeta();
      DeskAudio.playPromote();
      spawnCanvasCelebration("#4ade80");
      showToast("✨ 一键升阶完成！共提升 " + upgradedCount + " 次神装专精阶位！");
      renderMetaModal();
      renderAll();
    } else {
      showToast("💡 当前神装碎片暂未达到升阶门槛，快抽盲盒收集吧！");
    }
  });

  elLbSyncBtn.addEventListener("click", async function () {
    const val = (elLbNicknameInput.value || "").trim();
    if (val) {
      meta.nickname = val.slice(0, 12);
      saveMeta();
    }
    DeskAudio.playSnap();
    await submitScoreToCloud(bestWave);
    await refreshCloudLeaderboard();
    showToast("☁️ 已将最高坚守纪录（第 " + bestWave + " 波）同步至全服排行榜！");
  });

  /* ==================== 主循环启动 ==================== */
  let lastFrameMs = performance.now();
  function mainLoop(nowMs) {
    const rawDt = Math.min(0.08, Math.max(0.001, (nowMs - lastFrameMs) / 1000));
    lastFrameMs = nowMs;

    updateBattle(rawDt);
    updateVisualEffects(rawDt);
    drawBattlefield();

    requestAnimationFrame(mainLoop);
  }

  window.addEventListener("resize", resizeAll);

  // 初始化加载局外养成与局内存档并启动
  loadMeta();
  state = createDefaultState();
  loadGame();
  resizeAll();
  submitScoreToCloud(bestWave);
  requestAnimationFrame(mainLoop);
})();
