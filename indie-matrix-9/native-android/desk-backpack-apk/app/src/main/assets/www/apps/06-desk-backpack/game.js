(function () {
  "use strict";

  const SAVE_KEY = "im9_06_save_v1";
  const BEST_WAVE_KEY = "im9_06_best_wave";
  const META_SAVE_KEY = "im9_06_meta_v2";

  const WEAPONS_DB = window.WEAPONS_DB;
  const WEAPONS_ORDER = window.WEAPONS_ORDER;
  const SHOP_POOL_ORDER = window.SHOP_POOL_ORDER;
  const TAGS_DB = window.TAGS_DB;
  const RARITIES_DB = window.RARITIES_DB;
  const EVOLUTION_RECIPES = window.EVOLUTION_RECIPES;
  const ROLES_DB = window.ROLES_DB;
  const ROLES_ORDER = window.ROLES_ORDER;
  const GACHA_RATES = window.GACHA_RATES;
  const TIER_INFO = window.TIER_INFO;
  const ENEMIES_DB = window.ENEMIES_DB;
  const PERKS_DB = window.PERKS_DB;
  const SPONSOR_ADS = window.SPONSOR_ADS;
  const CORP_RANKS = window.CORP_RANKS;
  const TALENTS_DB = window.TALENTS_DB;
  const MetaHelper = window.MetaHelper;
  const GridMath = window.GridMath;
  const DeskSim = window.DeskSim;
  const DeskDiagnostics = window.DeskDiagnostics;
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
  const elRoleHudBtn = document.getElementById("role-hud-btn");
  const elRankHudBtn = document.getElementById("rank-hud-btn");
  const elEnemyCounter = document.getElementById("enemy-counter");
  const elGoldPill = document.getElementById("gold-pill");
  const elGoldVal = document.getElementById("gold-val");
  const elSpeedBtn = document.getElementById("speed-btn");
  const elReportHudBtn = document.getElementById("report-hud-btn");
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
  const elGameoverDiagBox = document.getElementById("gameover-diag-box");
  const elGameoverReportBtn = document.getElementById("gameover-report-btn");
  const elAdReviveBtn = document.getElementById("ad-revive-btn");
  const elGameoverMetaBtn = document.getElementById("gameover-meta-btn");
  const elRestartBtn = document.getElementById("restart-btn");

  const elVictoryModal = document.getElementById("victory-modal");
  const elVictoryDesc = document.getElementById("victory-desc");
  const elVictoryMetaBox = document.getElementById("victory-meta-box");
  const elVictoryDiagBox = document.getElementById("victory-diag-box");
  const elVictoryReportBtn = document.getElementById("victory-report-btn");
  const elEndlessBtn = document.getElementById("endless-btn");
  const elVictoryMetaBtn = document.getElementById("victory-meta-btn");
  const elVictoryRestartBtn = document.getElementById("victory-restart-btn");

  const elCodexModal = document.getElementById("codex-modal");
  const elCodexCloseBtn = document.getElementById("codex-close-btn");
  const elCodexTagFilters = document.getElementById("codex-tag-filters");
  const elCodexEvoStrip = document.getElementById("codex-evo-strip");
  const elCodexGrid = document.getElementById("codex-grid");
  const elBestRecordText = document.getElementById("best-record-text");
  const elHardResetBtn = document.getElementById("hard-reset-btn");

  const elReportModal = document.getElementById("report-modal");
  const elReportCloseBtn = document.getElementById("report-close-btn");
  const elReportDiagBox = document.getElementById("report-diag-box");
  const elReportHashRow = document.getElementById("report-hash-row");
  const elReportCategoryBars = document.getElementById("report-category-bars");
  const elReportItemList = document.getElementById("report-item-list");
  const elReplayWaveBtn = document.getElementById("replay-wave-btn");

  const elRoleModal = document.getElementById("role-modal");
  const elRoleCloseBtn = document.getElementById("role-close-btn");
  const elRoleGrid = document.getElementById("role-grid");
  const elGachaRatesBox = document.getElementById("gacha-rates-box");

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
        const ks = Object.keys(d.weaponStars);
        for (let i = 0; i < ks.length; i++) {
          const wId = ks[i];
          if (meta.weaponStars[wId] !== undefined) {
            meta.weaponStars[wId] = Math.min(MetaHelper.MAX_WEAPON_STAR, Math.max(1, d.weaponStars[wId] || 1));
          }
        }
      }
      if (d.weaponShards && typeof d.weaponShards === "object") {
        meta.weaponShards = Object.assign(meta.weaponShards, d.weaponShards);
      }
      if (d.talents && typeof d.talents === "object") {
        const tk = Object.keys(meta.talents);
        for (let i = 0; i < tk.length; i++) {
          meta.talents[tk[i]] = Math.min(5, Math.max(0, meta.talents[tk[i]] || 0));
        }
      }
    } catch (e) {}
  }

  function createDefaultState(roleIdArg) {
    const roleId = ROLES_DB[roleIdArg] ? roleIdArg : "coder";
    const roleDef = ROLES_DB[roleId];
    const initGoldBonus = Math.min(5, (meta && meta.talents && meta.talents.init_gold) || 0) * 6;
    const bonusHp =
      Math.min(5, (meta && meta.talents && meta.talents.max_shield) || 0) * 6 +
      (roleId === "qa" ? 20 : 0);
    const freeRef = Math.min(3, Math.ceil((((meta && meta.talents && meta.talents.free_refresh) || 0) * 0.6)));
    const starterItems = roleDef.starterItems.map(function (st) {
      return {
        id: genId(),
        type: st.type,
        level: st.level,
        r: st.r,
        c: st.c,
        rotation: st.rotation || 0,
        investedGold: WEAPONS_DB[st.type] ? WEAPONS_DB[st.type].price : 12
      };
    });
    return {
      wave: 1,
      roleId: roleId,
      endlessMode: false,
      gold: roleDef.startGold + initGoldBonus,
      hp: 100 + bonusHp,
      maxHp: 100 + bonusHp,
      shield: 0,
      speedMul: 1,
      expandTokens: roleDef.extraExpandTokens || 0,
      refreshCount: 0,
      freeRefreshesLeft: freeRef,
      firstMergeInRun: false,
      revivesUsed: 0,
      defeated: false,
      inBattle: false,
      activeBattleSeed: null,
      defeatSubsidyClaimedWave: 0,
      unlocked: createInitialUnlocked(),
      items: starterItems,
      shop: [
        {
          type: roleDef.starterItems[0].type,
          level: roleDef.starterItems[0].level || 1,
          price: WEAPONS_DB[roleDef.starterItems[0].type].price,
          rotation: 0,
          sold: false
        },
        { type: "cactus", level: 1, price: WEAPONS_DB.cactus.price, rotation: 0, sold: false },
        { type: "charger", level: 1, price: WEAPONS_DB.charger.price, rotation: 0, sold: false }
      ],
      perks: {}
    };
  }

  function safeReadBestWave() {
    try {
      return parseInt(localStorage.getItem(BEST_WAVE_KEY) || "1", 10) || 1;
    } catch (_) {
      return 1;
    }
  }

  function nativeVibrate(ms) {
    try {
      if (window.DeskAndroidBridge && typeof window.DeskAndroidBridge.vibrate === "function") {
        window.DeskAndroidBridge.vibrate(ms || 14);
        return;
      }
      if (navigator.vibrate) navigator.vibrate(ms || 14);
    } catch (_) {}
  }

  let state = createDefaultState("coder");
  let bestWave = safeReadBestWave();
  let selectedItemId = null;
  let hintState = { ids: [], layout: null, expiresAt: 0 };
  let synergyMap = {};
  let synergyBundle = { byItemId: {}, tagCounts: {}, activeSets: [] };
  let gridGeom = { innerSize: 202, gap: 3, cell: 38, step: 41 };
  let lastBattleReport = null;
  let lastBattleSnapshot = null;
  let activeCodexTag = "all";

  // 战斗运行时状态（由 DeskSim 确定性 30Hz 内核驱动）
  const battle = {
    active: false,
    replayMode: false,
    paused: false,
    sim: null,
    simAcc: 0,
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

  /* ==================== 本地存档（含防刷新 SL / 防刷补贴保护） ==================== */
  function saveGame() {
    try {
      const payload = {
        wave: state.wave,
        roleId: state.roleId || "coder",
        endlessMode: state.endlessMode,
        gold: state.gold,
        hp: state.hp,
        maxHp: state.maxHp,
        expandTokens: state.expandTokens,
        refreshCount: state.refreshCount,
        freeRefreshesLeft: state.freeRefreshesLeft || 0,
        firstMergeInRun: !!state.firstMergeInRun,
        revivesUsed: state.revivesUsed || 0,
        defeated: !!state.defeated,
        inBattle: !!state.inBattle,
        activeBattleSeed: state.activeBattleSeed || null,
        defeatSubsidyClaimedWave: state.defeatSubsidyClaimedWave || 0,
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
      state.roleId = ROLES_DB[data.roleId] ? data.roleId : "coder";
      state.endlessMode = !!data.endlessMode;
      state.gold = typeof data.gold === "number" ? data.gold : 42;
      const minMaxHp =
        100 +
        Math.min(5, (meta && meta.talents && meta.talents.max_shield) || 0) * 6 +
        (state.roleId === "qa" ? 20 : 0);
      state.maxHp = Math.max(minMaxHp, data.maxHp || 100);
      state.defeated = !!data.defeated;
      state.inBattle = !!data.inBattle;
      state.activeBattleSeed = data.activeBattleSeed || null;
      state.revivesUsed = Math.max(0, data.revivesUsed || 0);
      state.defeatSubsidyClaimedWave = data.defeatSubsidyClaimedWave || 0;

      if (state.defeated) {
        state.hp = 0;
      } else {
        state.hp = Math.max(1, Math.min(state.maxHp, data.hp || state.maxHp));
        if (state.inBattle) {
          // 防中途刷新 SL 逃避战败：扣除 25% 最大 SAN，归零直接判负
          const penalty = Math.max(15, Math.round(state.maxHp * 0.25));
          state.hp = Math.max(0, state.hp - penalty);
          state.inBattle = false;
          if (state.hp <= 0) {
            state.defeated = true;
          }
        }
      }

      state.shield = 0;
      state.expandTokens = data.expandTokens || 0;
      state.refreshCount = data.refreshCount || 0;
      state.freeRefreshesLeft =
        typeof data.freeRefreshesLeft === "number"
          ? data.freeRefreshesLeft
          : Math.min(3, Math.ceil((((meta.talents && meta.talents.free_refresh) || 0) * 0.6)));
      state.firstMergeInRun = !!data.firstMergeInRun;
      state.unlocked = data.unlocked;
      state.items = data.items.filter(function (it) {
        return it && WEAPONS_DB[it.type];
      });
      state.shop =
        Array.isArray(data.shop) && data.shop.length === 3
          ? data.shop.map(function (s) {
              return WEAPONS_DB[s.type] ? s : { type: "stapler", level: 1, price: 10, rotation: 0, sold: false };
            })
          : state.shop;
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
    // 动态实测非网格子栏高度，确保网格在任何屏高下均与顶栏/回收条/商店零重叠
    const bpRect = elBackpackSection.getBoundingClientRect();
    const bpStyle = window.getComputedStyle(elBackpackSection);
    const bpPadV = (parseFloat(bpStyle.paddingTop) || 0) + (parseFloat(bpStyle.paddingBottom) || 0);
    const bpGap = parseFloat(bpStyle.rowGap || bpStyle.gap) || 4;
    const workspaceRow = elGridStage ? elGridStage.parentElement : null;
    let siblingsH = 0;
    let visibleCount = 0;
    Array.from(elBackpackSection.children).forEach(function (ch) {
      if (ch === workspaceRow) return;
      const cs = window.getComputedStyle(ch);
      if (cs.display === "none") return;
      visibleCount += 1;
      let chH = ch.getBoundingClientRect().height || ch.offsetHeight || 0;
      if (ch.id === "shop-container" && chH < 70) chH = 70;
      if (ch.classList.contains("grid-toolbar") && chH < 24) chH = 24;
      if (ch.classList.contains("bottom-controls") && chH < 42) chH = 42;
      if (ch.classList.contains("desk-compliance-bar") && chH < 32) chH = 32;
      siblingsH += chH;
    });
    const bpGapsTotal = bpGap * visibleCount; // visibleCount siblings + 1 workspaceRow
    let wsExtraH = 52;
    if (workspaceRow) {
      const wsStyle = window.getComputedStyle(workspaceRow);
      const wsPadV = (parseFloat(wsStyle.paddingTop) || 0) + (parseFloat(wsStyle.paddingBottom) || 0);
      const wsGap = parseFloat(wsStyle.rowGap || wsStyle.gap) || 6;
      const spEl = workspaceRow.querySelector(".side-panel");
      const spH = spEl ? Math.max(spEl.getBoundingClientRect().height || 0, 32) : 32;
      const spMarginTop = spEl ? (parseFloat(window.getComputedStyle(spEl).marginTop) || 0) : 2;
      wsExtraH = wsPadV + wsGap + spH + spMarginTop + 10;
    }
    const availH = Math.max(180, bpRect.height - bpPadV - siblingsH - bpGapsTotal - wsExtraH);
    const availW = Math.floor(bpRect.width * 0.90);
    const gridPx = Math.floor(Math.min(availH, availW, 344));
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

    // 1) 优先检测手指直接悬停处是否触发「进阶合成」或「二合一」！
    if (hoverR >= 0 && hoverR < 5 && hoverC >= 0 && hoverC < 5) {
      const hoveredItem = map[hoverR][hoverC];
      if (hoveredItem) {
        const evoRec = GridMath.findEvolutionRecipe(typeId, hoveredItem.type);
        if (evoRec) {
          return {
            mode: "evolve",
            recipe: evoRec,
            targetItem: hoveredItem,
            cells: GridMath.getItemOccupiedCoords(hoveredItem)
          };
        }
        if (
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

    // 若唯一重叠一件可进阶合成组合，判定为进阶！
    if (overlappedList.length === 1) {
      const evoRec = GridMath.findEvolutionRecipe(typeId, overlappedList[0].type);
      if (evoRec) {
        return {
          mode: "evolve",
          recipe: evoRec,
          targetItem: overlappedList[0],
          cells: GridMath.getItemOccupiedCoords(overlappedList[0])
        };
      }
    }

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
    const shLv = Math.min(5, (meta && meta.talents && meta.talents.max_shield) || 0);
    return Math.round(state.maxHp * (1.25 + shLv * 0.1));
  }

  function applyMergeUpgradeToTarget(target) {
    const luckyLv = Math.min(5, (meta && meta.talents && meta.talents.lucky_merge) || 0);
    const jumpChance = luckyLv * 0.03;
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

  function pickWeightedShopType() {
    const rarities = RARITIES_DB || {};
    let totalW = 0;
    const weights = [];
    for (let i = 0; i < SHOP_POOL_ORDER.length; i++) {
      const tId = SHOP_POOL_ORDER[i];
      const def = WEAPONS_DB[tId];
      const rw = (rarities[def.rarity] && rarities[def.rarity].shopWeight) || 20;
      totalW += rw;
      weights.push(totalW);
    }
    const r = Math.random() * totalW;
    for (let i = 0; i < SHOP_POOL_ORDER.length; i++) {
      if (r <= weights[i]) return SHOP_POOL_ORDER[i];
    }
    return SHOP_POOL_ORDER[0];
  }

  function rollShopSlots(forceEpicFree) {
    const slots = [];
    for (let i = 0; i < 3; i++) {
      let type = pickWeightedShopType();
      if (forceEpicFree && i === 0) {
        const epicPool = ["keyboard", "pan", "headphones", "printer", "shredder", "bluetooth_spk", "expense_form"];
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
    elSoundBtn.textContent = DeskAudio.enabled ? "音" : "静";

    const rankInfo = MetaHelper.getCorpRankInfo(meta);
    if (elRankHudBtn) {
      elRankHudBtn.textContent = rankInfo.current.name;
    }
    if (elRoleHudBtn && ROLES_DB[state.roleId]) {
      const rDef = ROLES_DB[state.roleId];
      elRoleHudBtn.textContent = rDef.name;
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
    elShieldPill.textContent = "盾 " + Math.round(state.shield);

    const unlockedNum = countUnlockedSlots();
    elSlotCount.textContent = unlockedNum + "/25";

    if (state.expandTokens > 0 && unlockedNum < 25) {
      elExpandTokenBtn.classList.remove("hidden");
      elExpandTokenVal.textContent = String(state.expandTokens);
    } else {
      elExpandTokenBtn.classList.add("hidden");
    }

    if (unlockedNum >= 25) {
      elAdExpandBtn.textContent = "领60经费";
    } else {
      elAdExpandBtn.textContent = "扩容2格";
    }

    const refCost = getRefreshCost();
    if ((state.freeRefreshesLeft || 0) > 0) {
      elRefreshCostText.textContent = "免费(" + state.freeRefreshesLeft + ")";
    } else {
      elRefreshCostText.textContent = "经费 " + refCost;
    }
    elRefreshShopBtn.disabled = battle.active;
    elAdEpicShopBtn.disabled = battle.active;

    if (battle.active) {
      elStartWaveBtn.classList.add("in-battle");
      elStartWaveLabel.textContent = "迎战中 · 点切倍速";
      elStartWaveSub.textContent = "当前 " + state.speedMul + "x 倍速";
    } else {
      elStartWaveBtn.classList.remove("in-battle");
      elStartWaveLabel.textContent =
        state.wave % 5 === 0 ? "迎战本波 BOSS" : "开始本波迎战";
      elStartWaveSub.textContent =
        "第 " + state.wave + " 波 · " + state.speedMul + "x 倍速";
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
    synergyBundle = GridMath.computeSynergyBundle(state.items, state.perks, meta, state.roleId);
    synergyMap = synergyBundle.byItemId;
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
          div.textContent = "";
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
      } else if (item._justLanded) {
        wrap.classList.add("just-landed");
        delete item._justLanded;
      }
    }

    const baseR = isGhost ? 0 : item.r;
    const baseC = isGhost ? 0 : item.c;

    // Anchor squash/stretch to this item's own bottom-center rather than the whole 5x5 grid
    if (!isGhost && relCells.length > 0) {
      let minX = Infinity, maxX = -Infinity, maxY = -Infinity;
      for (let i = 0; i < relCells.length; i++) {
        const lx = (baseC + relCells[i][1]) * step;
        const ly = (baseR + relCells[i][0]) * step;
        if (lx < minX) minX = lx;
        if (lx + cellSize > maxX) maxX = lx + cellSize;
        if (ly + cellSize > maxY) maxY = ly + cellSize;
      }
      wrap.style.transformOrigin = ((minX + maxX) * 0.5).toFixed(1) + "px " + maxY.toFixed(1) + "px";
    }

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

    const bounds = GridMath.getShapeBounds(relCells);
    const hubDiv = document.createElement("div");
    hubDiv.className = "poly-hub";
    hubDiv.style.left = baseC * step + "px";
    hubDiv.style.top = baseR * step + "px";
    hubDiv.style.width = (bounds.cols * cellSize + (bounds.cols - 1) * gap) + "px";
    hubDiv.style.height = (bounds.rows * cellSize + (bounds.rows - 1) * gap) + "px";

    const thumbUrl = window.DeskArt && window.DeskArt.getThumbDataUrl
      ? window.DeskArt.getThumbDataUrl(item.type, 76, item.level)
      : "";
    if (thumbUrl) {
      const img = document.createElement("img");
      img.className = "poly-art-img";
      img.src = thumbUrl;
      img.alt = def.shortName;
      hubDiv.appendChild(img);
    } else {
      const emo = document.createElement("span");
      emo.className = "poly-emoji";
      emo.textContent = def.emoji;
      hubDiv.appendChild(emo);
    }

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
      elInspName.textContent = "拖上桌摆好";
      elInspDesc.textContent = "两件同款叠一起升级 · 轻点旋转";
      elInspBuffs.innerHTML = "";
      elRotateSelectedBtn.classList.add("hidden");
      return;
    }

    const def = WEAPONS_DB[sel.type];
    const tier = TIER_INFO[sel.level];
    const metaStar = MetaHelper.getWeaponMetaStar(sel.type, meta);
    const metaMul = MetaHelper.getEffectiveMetaDamageMul(sel.type, meta);
    const syn = synergyMap[sel.id] || { speedBonus: 0, dmgBonus: 0 };
    const rDef = RARITIES_DB && RARITIES_DB[def.rarity];
    const tagStr = (def.tags || [])
      .map(function (tId) {
        return TAGS_DB[tId] ? TAGS_DB[tId].icon + TAGS_DB[tId].name : tId;
      })
      .join(" ");
    elInspName.textContent =
      def.emoji +
      " " +
      def.shortName +
      " · Lv." +
      sel.level +
      (rDef ? " [" + rDef.name + "]" : "") +
      (metaStar > 1 ? " ★" + metaStar : "");
    elInspDesc.textContent = (tagStr ? "[" + tagStr + "] " : "") + def.desc;

    elInspBuffs.innerHTML = "";
    if (def.baseDamage > 0) {
      const finalDmg = Math.round(def.baseDamage * tier.dmgMul * metaMul * (1 + syn.dmgBonus));
      const dmgChip = document.createElement("span");
      dmgChip.className = "buff-chip dmg";
      dmgChip.textContent = "⚔️伤害 " + finalDmg;
      elInspBuffs.appendChild(dmgChip);
    }
    if (def.goldPerWave) {
      const goldChip = document.createElement("span");
      goldChip.className = "buff-chip dmg";
      goldChip.textContent =
        "每波 +" + GridMath.getEconomyWavePayout(sel, state.perks, meta, state.roleId);
      elInspBuffs.appendChild(goldChip);
    }
    if (metaMul > 1) {
      const starChip = document.createElement("span");
      starChip.className = "buff-chip";
      starChip.textContent = "★局外+" + Math.round((metaMul - 1) * 100) + "%";
      elInspBuffs.appendChild(starChip);
    }

    if (syn.speedBonus > 0) {
      const spChip = document.createElement("span");
      spChip.className = "buff-chip";
      spChip.textContent = "攻速 +" + Math.round(syn.speedBonus * 100) + "%";
      elInspBuffs.appendChild(spChip);
    }
    if (syn.dmgBonus > 0 && def.baseDamage > 0) {
      const bChip = document.createElement("span");
      bChip.className = "buff-chip dmg";
      bChip.textContent = "🔋增伤+" + Math.round(syn.dmgBonus * 100) + "%";
      elInspBuffs.appendChild(bChip);
    }
    if (syn.critBonus > 0) {
      const cChip = document.createElement("span");
      cChip.className = "buff-chip";
      cChip.textContent = "💥暴击+" + Math.round(syn.critBonus * 100) + "%";
      elInspBuffs.appendChild(cChip);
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
      if (!slot.sold && idx === 0 && state.wave === 1 && !state.firstMergeInRun) {
        card.classList.add("first-merge-pulse");
      }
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
      const shopThumb = window.DeskArt && window.DeskArt.getThumbDataUrl
        ? window.DeskArt.getThumbDataUrl(slot.type, 64, slot.level)
        : "";
      if (shopThumb) {
        const simg = document.createElement("img");
        simg.className = "shop-art-img";
        simg.src = shopThumb;
        simg.alt = def.shortName;
        mid.appendChild(simg);
      } else {
        const emo = document.createElement("span");
        emo.className = "shop-emoji";
        emo.textContent = def.emoji;
        mid.appendChild(emo);
      }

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
      pr.textContent = slot.sold ? "已上阵" : slot.price === 0 ? "免费" : "费 " + slot.price;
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
      outcome.mode === "evolve"
        ? "evolve-ok"
        : outcome.mode === "merge"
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
        showToast("通关波次可扩容，或点「扩容2格」");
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

    if (out.mode === "evolve") {
      const target = out.targetItem;
      const rec = out.recipe;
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
      target.type = rec.result;
      target.level = Math.max(target.level, d.level);
      target._justMerged = true;
      selectedItemId = target.id;
      DeskAudio.playEvolve();
      spawnCanvasCelebration("#B8862D");
      showToast("合成好了：" + WEAPONS_DB[rec.result].name, 2600);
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
      nativeVibrate(target.level >= 4 ? 24 : 14);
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
          investedGold: d.shopSlot.price || WEAPONS_DB[d.type].price,
          _justLanded: true
        };
        state.items.push(newItem);
        selectedItemId = newItem.id;
        DeskAudio.playSnap();
      } else if (d.source === "grid") {
        d.item.r = out.anchorR;
        d.item.c = out.anchorC;
        d.item.rotation = d.rotation;
        d.item._justLanded = true;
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
      out.otherItem._justLanded = true;
      d.item.r = out.anchorR;
      d.item.c = out.anchorC;
      d.item.rotation = d.rotation;
      d.item._justLanded = true;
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

    // 1) 优先检查背包内是否有可直接进阶合成的组合
    const evoPair = GridMath.findEvolutionPair(state.items);
    if (evoPair) {
      const now = Date.now();
      const sameEvoActive =
        now < hintState.expiresAt &&
        hintState.ids.indexOf(evoPair.baseItem.id) !== -1 &&
        hintState.ids.indexOf(evoPair.catalystItem.id) !== -1;

      if (sameEvoActive) {
        const keep = evoPair.baseItem;
        const remove = evoPair.catalystItem;
        state.items = state.items.filter(function (x) {
          return x.id !== remove.id;
        });
        keep.type = evoPair.recipe.result;
        keep.level = Math.max(keep.level, remove.level);
        keep.investedGold = (keep.investedGold || 0) + (remove.investedGold || 0);
        keep._justMerged = true;
        selectedItemId = keep.id;
        hintState = { ids: [], layout: null, expiresAt: 0 };
        DeskAudio.playEvolve();
        spawnCanvasCelebration("#C4782A");
        showToast("自动进阶合成：" + WEAPONS_DB[keep.type].name, 2600);
        saveGame();
        renderAll();
        return;
      }

      hintState = {
        ids: [evoPair.baseItem.id, evoPair.catalystItem.id],
        layout: null,
        expiresAt: now + 4500
      };
      DeskAudio.playSnap();
      renderPlacedItems();
      showToast(
        "🧬 发现可进化组合！【" +
          WEAPONS_DB[evoPair.catalystItem.type].shortName +
          "】+【" +
          WEAPONS_DB[evoPair.baseItem.type].shortName +
          "】→【" +
          evoPair.recipe.name +
          "】（再点一次自动进化）",
        3400
      );
      return;
    }

    // 2) 检查背包内是否有可直接二合一的同种同等级神装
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
        nativeVibrate(keep.level >= 4 ? 24 : 14);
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

    const solved = GridMath.solveSmartLayout(state.unlocked, state.items, state.perks, meta, state.roleId);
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
      showToast("可优化摆法 · 再点「理包」自动排好", 2800);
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
    elSoundBtn.textContent = on ? "音" : "静";
    showToast(on ? "🔊 职场音效已开启" : "🔇 静音摸鱼模式已开启");
  });

  /* ==================== 图鉴（标签筛选+进化配方）、战报诊断、职位选择 ==================== */
  function populateCodex() {
    if (elCodexTagFilters) {
      elCodexTagFilters.innerHTML = "";
      const filterIds = ["all"].concat(Object.keys(TAGS_DB || {}));
      for (let i = 0; i < filterIds.length; i++) {
        (function (tagId) {
          const btn = document.createElement("button");
          btn.type = "button";
          btn.className = "tag-filter-btn" + (activeCodexTag === tagId ? " active" : "");
          btn.textContent =
            tagId === "all"
              ? "全部(" + WEAPONS_ORDER.length + ")"
              : TAGS_DB[tagId].icon + " " + TAGS_DB[tagId].name;
          btn.addEventListener("click", function () {
            activeCodexTag = tagId;
            populateCodex();
          });
          elCodexTagFilters.appendChild(btn);
        })(filterIds[i]);
      }
    }

    if (elCodexEvoStrip) {
      elCodexEvoStrip.innerHTML = "";
      const titleSpan = document.createElement("span");
      titleSpan.textContent = "🧬 进化配方：";
      titleSpan.style.fontWeight = "800";
      elCodexEvoStrip.appendChild(titleSpan);
      for (let i = 0; i < EVOLUTION_RECIPES.length; i++) {
        const rec = EVOLUTION_RECIPES[i];
        const chip = document.createElement("span");
        chip.textContent =
          WEAPONS_DB[rec.base].emoji +
          "+" +
          WEAPONS_DB[rec.catalyst].emoji +
          "→" +
          WEAPONS_DB[rec.result].emoji +
          rec.name;
        elCodexEvoStrip.appendChild(chip);
      }
    }

    elCodexGrid.innerHTML = "";
    for (let i = 0; i < WEAPONS_ORDER.length; i++) {
      const def = WEAPONS_DB[WEAPONS_ORDER[i]];
      if (activeCodexTag !== "all" && (!def.tags || def.tags.indexOf(activeCodexTag) === -1)) {
        continue;
      }
      const rDef = RARITIES_DB && RARITIES_DB[def.rarity];
      const tagText = (def.tags || [])
        .map(function (tId) {
          return TAGS_DB[tId] ? TAGS_DB[tId].icon + TAGS_DB[tId].name : tId;
        })
        .join(" ");
      const row = document.createElement("div");
      row.className = "codex-item";

      const ico = document.createElement("div");
      ico.className = "codex-ico";
      ico.textContent = def.emoji;
      row.appendChild(ico);

      const info = document.createElement("div");
      const titleDiv = document.createElement("div");
      titleDiv.className = "codex-item-title";
      titleDiv.textContent = def.name + " ";
      const shapeSpan = document.createElement("span");
      shapeSpan.className = "codex-item-shape";
      shapeSpan.textContent = "[" + def.shapeLabel + (rDef ? " · " + rDef.name : "") + "]";
      titleDiv.appendChild(shapeSpan);
      info.appendChild(titleDiv);

      const descDiv = document.createElement("div");
      descDiv.className = "codex-item-desc";
      descDiv.textContent = (tagText ? "[" + tagText + "] " : "") + def.desc;
      info.appendChild(descDiv);

      row.appendChild(info);
      elCodexGrid.appendChild(row);
    }
    elBestRecordText.textContent = "🏆 历史最高防线纪录：第 " + bestWave + " 波";
  }

  function renderReportModal() {
    if (!elReportModal) return;
    if (!lastBattleReport) {
      elReportDiagBox.textContent = "暂无本局战斗记录，先点击「开始迎战」打一场吧！";
      elReportHashRow.textContent = "记录号：--";
      elReportCategoryBars.innerHTML = "";
      elReportItemList.innerHTML = "";
      if (elReplayWaveBtn) elReplayWaveBtn.disabled = true;
      return;
    }

    const r = lastBattleReport;
    elReportDiagBox.textContent =
      (r.outcome === "victory" ? "✅ 第 " + r.wave + " 波胜利 · " : "🚨 第 " + r.wave + " 波失守 · ") +
      r.diagnosis.summaryText;
    elReportHashRow.textContent =
      "第 " + r.wave + " 波 · 记录号 " + r.eventHash;

    elReportCategoryBars.innerHTML = "";
    const cats = [
      { label: "单体输出", pct: r.diagnosis.breakdownPct.single },
      { label: "范围爆破", pct: r.diagnosis.breakdownPct.aoe },
      { label: "持续毒伤", pct: r.diagnosis.breakdownPct.dot },
      { label: "控制震退", pct: r.diagnosis.breakdownPct.control }
    ];
    for (let i = 0; i < cats.length; i++) {
      const row = document.createElement("div");
      row.className = "report-bar-row";
      const lbl = document.createElement("span");
      lbl.textContent = cats[i].label;
      const track = document.createElement("div");
      track.className = "report-bar-track";
      const fill = document.createElement("div");
      fill.className = "report-bar-fill";
      fill.style.width = Math.min(100, Math.max(0, cats[i].pct)) + "%";
      track.appendChild(fill);
      const val = document.createElement("span");
      val.textContent = cats[i].pct + "%";
      row.appendChild(lbl);
      row.appendChild(track);
      row.appendChild(val);
      elReportCategoryBars.appendChild(row);
    }

    elReportItemList.innerHTML = "";
    const list = r.diagnosis.itemStatsList || [];
    for (let i = 0; i < list.length; i++) {
      const it = list[i];
      const row = document.createElement("div");
      row.className = "report-item-row";
      const left = document.createElement("span");
      left.textContent =
        it.emoji +
        " " +
        it.name +
        " Lv." +
        it.level +
        (it.kills > 0 ? " (击杀" + it.kills + ")" : "") +
        (it.shield > 0 ? " (盾+" + it.shield + ")" : "");
      const right = document.createElement("strong");
      right.textContent = it.total + " 伤 (" + it.pct + "%)";
      row.appendChild(left);
      row.appendChild(right);
      elReportItemList.appendChild(row);
    }
    if (elReplayWaveBtn) elReplayWaveBtn.disabled = !lastBattleSnapshot || battle.active;
  }

  function openReportModal() {
    DeskAudio.playReport();
    renderReportModal();
    elReportModal.classList.remove("hidden");
  }

  function renderRoleModal() {
    if (!elRoleGrid) return;
    elRoleGrid.innerHTML = "";
    const locked = battle.active || state.wave > 1;
    for (let i = 0; i < ROLES_ORDER.length; i++) {
      (function (roleId) {
        const rDef = ROLES_DB[roleId];
        const card = document.createElement("button");
        card.type = "button";
        card.className = "role-card" + (state.roleId === roleId ? " active" : "");

        const head = document.createElement("div");
        head.className = "role-card-head";
        const nameSpan = document.createElement("span");
        nameSpan.textContent = rDef.icon + " " + rDef.name + " · " + rDef.passiveName;
        const badgeSpan = document.createElement("span");
        badgeSpan.textContent =
          state.roleId === roleId ? "当前使用" : locked ? "重开生效" : "点击切换";
        head.appendChild(nameSpan);
        head.appendChild(badgeSpan);

        const desc = document.createElement("div");
        desc.className = "role-card-desc";
        const starterNames = rDef.starterItems
          .map(function (st) {
            return WEAPONS_DB[st.type].emoji + WEAPONS_DB[st.type].shortName;
          })
          .join(" + ");
        desc.textContent =
          "初始：" + starterNames + " · 💰" + rDef.startGold + " | 被动：" + rDef.passiveDesc;

        card.appendChild(head);
        card.appendChild(desc);
        card.addEventListener("click", function () {
          if (battle.active) {
            showToast("⚔️ 战斗中无法切换职位");
            return;
          }
          if (state.wave > 1) {
            state = createDefaultState(roleId);
            selectedItemId = null;
            saveGame();
            renderAll();
            elRoleModal.classList.add("hidden");
            showToast("💼 已以【" + rDef.name + "】职位重新开局！");
            return;
          }
          state = createDefaultState(roleId);
          selectedItemId = null;
          saveGame();
          renderAll();
          elRoleModal.classList.add("hidden");
          DeskAudio.playSnap();
          showToast("💼 已切换为【" + rDef.name + "】初始套装！");
        });
        elRoleGrid.appendChild(card);
      })(ROLES_ORDER[i]);
    }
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
    battle.replayMode = false;
    battle.paused = false;
    battle.sim = null;
    battle.enemies = [];
    battle.bullets = [];
    battle.shockwaves = [];
    battle.bombs = [];
    lastBattleReport = null;
    lastBattleSnapshot = null;
    elBossBarWrap.classList.add("hidden");
    elGameoverModal.classList.add("hidden");
    elVictoryModal.classList.add("hidden");
    elCodexModal.classList.add("hidden");
    if (elReportModal) elReportModal.classList.add("hidden");
    state = createDefaultState(state.roleId || "coder");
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

  // IAA 3：战败满血复活并全屏清怪（每局限 1 次）
  function updateReviveButtonUi() {
    if (!elAdReviveBtn) return;
    const remain = Math.max(0, MetaHelper.MAX_REVIVES_PER_RUN - (state.revivesUsed || 0));
    elAdReviveBtn.disabled = remain <= 0;
    elAdReviveBtn.textContent =
      remain > 0
        ? "⚡ 满血复活并全屏清怪 (本局剩余 " + remain + "/" + MetaHelper.MAX_REVIVES_PER_RUN + " 次)"
        : "🚫 本局复活次数已用尽 (上限 " + MetaHelper.MAX_REVIVES_PER_RUN + " 次)";
  }

  elAdReviveBtn.addEventListener("click", function () {
    if ((state.revivesUsed || 0) >= MetaHelper.MAX_REVIVES_PER_RUN) {
      DeskAudio.playError();
      showToast("🚫 本局复活次数已用尽，请重新开局挑战！");
      updateReviveButtonUi();
      return;
    }
    openRewardedAd(
      "⚡ 满血复活 + 60%护盾 + 全屏清怪冲击波",
      function () {
        if ((state.revivesUsed || 0) >= MetaHelper.MAX_REVIVES_PER_RUN) return;
        state.revivesUsed = (state.revivesUsed || 0) + 1;
        state.defeated = false;
        state.inBattle = true;
        elGameoverModal.classList.add("hidden");
        state.hp = state.maxHp;
        state.shield = Math.round(state.maxHp * 0.6);

        if (!battle.sim) {
          const snap = buildBattleSnapshot(state.activeBattleSeed || Date.now());
          battle.sim = DeskSim.createBattleSim(snap, { recordEvents: true });
          battle.processedEventCount = 0;
        }
        const simSt = battle.sim.state;
        simSt.finished = false;
        simSt.outcome = "running";
        simSt.hp = state.maxHp;
        simSt.shield = state.shield;

        const survivors = [];
        for (let i = 0; i < simSt.enemies.length; i++) {
          const en = simSt.enemies[i];
          const p = worldToCanvas(en.x, en.y);
          if (en.isBoss) {
            const bossDmg = Math.round(en.maxHp * 0.35);
            en.hp = Math.max(1, en.hp - bossDmg);
            en.y = Math.max(54, en.y - 95);
            addFloatText(p.x, p.y, "⚡神威 -" + bossDmg, "#fde047", true);
            survivors.push(en);
          } else {
            state.gold += en.gold;
            spawnExplosionParticles(p.x, p.y, "#fde047", 7);
          }
        }
        simSt.enemies = survivors;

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
        battle.active = true;
        battle.paused = false;
        saveGame();
        renderTopHud();
        updateReviveButtonUi();
        showBattleBanner("⚡ 满血复活！全屏需求已清空！", 2200);
      },
      "revive_full_clear"
    );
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

  /* ==================== 上半屏 Canvas 职场弹幕割草战斗引擎（DeskSim 30Hz 确定性内核） ==================== */
  function worldToCanvas(wx, wy) {
    return {
      x: (wx / DeskSim.WORLD_W) * canvasW,
      y: (wy / DeskSim.WORLD_H) * canvasH
    };
  }

  function worldScale(r) {
    return r * Math.min(canvasW / DeskSim.WORLD_W, canvasH / DeskSim.WORLD_H);
  }

  function getDeskLineY() {
    return Math.min((DeskSim.DESK_LINE_Y / DeskSim.WORLD_H) * canvasH, canvasH - 44);
  }

  function getWeaponTurretPosition(idx, total) {
    const p = DeskSim.getTurretPosition(idx, total);
    const pt = worldToCanvas(p.x, p.y);
    return { x: pt.x, y: Math.min(pt.y, canvasH - 38) };
  }

  function addFloatText(x, y, text, color, isBig) {
    if (battle.floatTexts.length > 42) battle.floatTexts.shift();
    battle.floatTexts.push({
      x: x + (Math.random() - 0.5) * 10,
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

  function buildBattleSnapshot(seedOverride) {
    return {
      version: 1,
      wave: state.wave,
      seed: seedOverride || state.activeBattleSeed || ((Date.now() ^ (state.wave * 9973)) >>> 0) || 1,
      roleId: state.roleId || "coder",
      hp: state.hp,
      maxHp: state.maxHp,
      shield: 0,
      items: state.items.map(function (it) {
        return {
          id: it.id,
          type: it.type,
          level: it.level,
          r: it.r,
          c: it.c,
          rotation: it.rotation || 0
        };
      }),
      perks: JSON.parse(JSON.stringify(state.perks || {})),
      meta: {
        talents: Object.assign({}, meta.talents || {}),
        weaponStars: Object.assign({}, meta.weaponStars || {})
      }
    };
  }

  function flashBackpackWeaponDom(itemId) {
    const node = elItemsLayer.querySelector('[data-id="' + itemId + '"]');
    if (!node) return;
    node.classList.add("firing");
    setTimeout(function () {
      node.classList.remove("firing");
    }, 105);
  }

  function startWaveBattle(replaySnapshot) {
    DeskAudio.unlock();
    const isReplay = !!(replaySnapshot && replaySnapshot.items);
    if (!isReplay && battle.active) {
      state.speedMul = state.speedMul === 1 ? 2 : 1;
      DeskAudio.playSnap();
      renderTopHud();
      showToast("⏩ 战斗倍速已切换至 " + state.speedMul + "x");
      return;
    }

    if (!isReplay && (state.defeated || state.hp <= 0)) {
      DeskAudio.playError();
      updateReviveButtonUi();
      elGameoverModal.classList.remove("hidden");
      showToast("🚨 当前工位已失守，请先复活或重新开局！");
      return;
    }

    if (!isReplay) {
      const attackCapable = state.items.some(function (it) {
        return WEAPONS_DB[it.type] && WEAPONS_DB[it.type].baseDamage > 0;
      });
      if (!attackCapable) {
        DeskAudio.playError();
        showToast("⚠️ 背包里还没有攻击武器！请先从商店拖入至少1件神装！");
        return;
      }
    }

    const snap = isReplay
      ? JSON.parse(JSON.stringify(replaySnapshot))
      : buildBattleSnapshot(state.activeBattleSeed);
    if (!isReplay) {
      state.activeBattleSeed = snap.seed;
      state.inBattle = true;
      lastBattleSnapshot = snap;
      saveGame();
    }

    synergyBundle = GridMath.computeSynergyBundle(snap.items, snap.perks, snap.meta, snap.roleId);
    synergyMap = synergyBundle.byItemId;

    battle.active = true;
    battle.replayMode = isReplay;
    battle.paused = false;
    battle.sim = DeskSim.createBattleSim(snap, { recordEvents: true });
    battle.simAcc = 0;
    battle.processedEventCount = 0;
    battle.plan = battle.sim.plan;
    battle.shockwaves = [];
    battle.floatTexts = [];
    battle.particles = [];
    battle.shakeTime = 0;
    battle.shakeMag = 0;

    if (!isReplay) {
      state.shield = battle.sim.state.shield;
    }

    if (isReplay) {
      DeskAudio.playSnap();
      showBattleBanner("▶️ 回放模式：第 " + snap.wave + " 波 (Seed: " + snap.seed + ")", 2200);
    } else if (battle.plan.isBossWave) {
      DeskAudio.playBossWarn();
      showBattleBanner("⚠️ 第 " + state.wave + " 波：周五晚八点紧急需求王来袭！", 2500);
    } else {
      DeskAudio.playSnap();
      showBattleBanner("⚔️ 第 " + state.wave + " 波需求涌入！工位火力全开！", 1600);
    }

    renderAll();
  }

  elStartWaveBtn.addEventListener("click", function () {
    startWaveBattle(null);
  });

  function consumeSimEvent(ev) {
    const pos = ev.x !== undefined && ev.y !== undefined ? worldToCanvas(ev.x, ev.y) : null;
    if (ev.type === "spawn" && ev.kind === "boss") {
      elBossTitle.textContent = "👹 " + ENEMIES_DB.boss.name + " (Lv." + (battle.sim ? battle.sim.plan.wave : state.wave) + ")";
      elBossHpFill.style.width = "100%";
      elBossBarWrap.classList.remove("hidden");
    } else if (ev.type === "fire") {
      flashBackpackWeaponDom(ev.itemId);
      if (ev.kind === "americano" || ev.kind === "cold_brew_cannon") DeskAudio.playAmericano();
      else if (ev.kind === "keyboard" || ev.kind === "quantum_keyboard") DeskAudio.playKeyShot();
      else if (ev.kind === "pan" || ev.kind === "titanium_wok") DeskAudio.playPan();
      else if (ev.kind === "cactus" || ev.kind === "venus_desk_trap" || ev.kind === "pothos") DeskAudio.playCactus();
      else if (ev.kind === "headphones" || ev.kind === "subwoofer_array" || ev.kind === "bluetooth_spk") DeskAudio.playHeadphones();
    } else if ((ev.type === "hit" || ev.type === "dot") && pos) {
      if (ev.kind === "crit") {
        addFloatText(pos.x, pos.y - 10, "暴击! " + ev.dmg, "#fde047", true);
        if (ev.itemId) DeskAudio.playKeyCrit();
      } else {
        addFloatText(pos.x, pos.y - 8, "-" + ev.dmg, ev.type === "dot" ? "#4ade80" : "#f8fafc", false);
      }
      if (battle.sim) {
        const boss = battle.sim.state.enemies.find(function (e) { return e.isBoss; });
        if (boss) {
          elBossHpFill.style.width = Math.max(0, (boss.hp / boss.maxHp) * 100) + "%";
        }
      }
    } else if (ev.type === "kill" && pos) {
      if (!battle.replayMode) {
        state.gold += ev.dmg || 0;
      }
      spawnExplosionParticles(pos.x, pos.y, ev.kind === "boss" ? "#ef4444" : "#cbd5e1", ev.kind === "boss" ? 24 : 8, false);
      if (ev.kind === "boss") {
        DeskAudio.playCoin();
        elBossBarWrap.classList.add("hidden");
        addFloatText(pos.x, pos.y, "💰BOSS赏金 +" + ev.dmg, "#fbbf24", true);
      }
    } else if (ev.type === "shockwave" && pos) {
      battle.shockwaves.push({
        x: pos.x,
        y: pos.y,
        r: 6,
        maxR: worldScale(ev.dmg || 60),
        color: ev.kind === "arc" ? "#facc15" : ev.kind === "poison_splash" ? "#4ade80" : "#c084fc",
        alpha: 0.92
      });
    } else if (ev.type === "explosion" && pos) {
      DeskAudio.playExplosion();
      battle.shakeTime = 0.16;
      battle.shakeMag = 4;
      battle.shockwaves.push({
        x: pos.x,
        y: pos.y,
        r: 8,
        maxR: worldScale(ev.dmg || 62),
        color: "#fb923c",
        alpha: 1
      });
      spawnExplosionParticles(pos.x, pos.y, "#f8fafc", 12, true);
    } else if (ev.type === "shield" && pos) {
      addFloatText(pos.x, pos.y - 10, "护盾+" + ev.dmg, "#3E6396", false);
    } else if (ev.type === "desk_shield" && pos) {
      addFloatText(pos.x, pos.y - 12, "挡下-" + ev.dmg, "#3E6396", false);
    } else if (ev.type === "desk_hit" && pos) {
      battle.shakeTime = 0.18;
      battle.shakeMag = 5;
      DeskAudio.playError();
      addFloatText(pos.x, pos.y - 14, "💔-" + ev.dmg, "#f87171", true);
    }
  }

  let cdDomSyncAcc = 0;

  function updateBattle(rawDt) {
    if (!battle.active || battle.paused || !battle.sim) return;

    if (battle.shakeTime > 0) {
      battle.shakeTime = Math.max(0, battle.shakeTime - rawDt);
    }

    const simStepLimit = 10;
    battle.simAcc += Math.min(0.08, rawDt) * state.speedMul;
    let steps = 0;
    while (battle.simAcc >= DeskSim.FIXED_DT && !battle.sim.state.finished && steps < simStepLimit) {
      battle.simAcc -= DeskSim.FIXED_DT;
      battle.sim.step();
      steps += 1;
    }

    const evs = battle.sim.events || [];
    while (battle.processedEventCount < evs.length) {
      consumeSimEvent(evs[battle.processedEventCount]);
      battle.processedEventCount += 1;
    }

    if (!battle.replayMode) {
      state.hp = Math.max(0, battle.sim.state.hp);
      state.shield = Math.max(0, battle.sim.state.shield);
    }

    // 同步背包冷却遮罩高度
    cdDomSyncAcc += rawDt;
    if (cdDomSyncAcc >= 0.045) {
      cdDomSyncAcc = 0;
      const timers = battle.sim.state.weaponTimers;
      for (let i = 0; i < state.items.length; i++) {
        const it = state.items[i];
        const def = WEAPONS_DB[it.type];
        const pct = Math.min(100, Math.max(0, ((timers[it.id] || 0) / def.cooldown) * 100));
        const node = elItemsLayer.querySelector('[data-id="' + it.id + '"]');
        if (node) {
          const sweeps = node.querySelectorAll(".cd-sweep");
          for (let k = 0; k < sweeps.length; k++) {
            sweeps[k].style.height = pct + "%";
          }
        }
      }
    }

    if (battle.sim.state.finished) {
      const result = battle.sim.getResult();
      const diagnosis = DeskDiagnostics.analyzeBattle(result, lastBattleSnapshot);
      lastBattleReport = {
        outcome: result.outcome,
        wave: result.wave,
        seed: result.seed,
        eventHash: result.eventHash,
        stats: result.stats,
        diagnosis: diagnosis
      };

      if (battle.replayMode) {
        battle.active = false;
        battle.replayMode = false;
        elBossBarWrap.classList.add("hidden");
        renderTopHud();
        showBattleBanner("✅ 回放完毕 · 记录号一致: " + result.eventHash, 3000);
        return;
      }

      if (result.outcome === "defeat") {
        triggerDefeat();
      } else {
        completeCurrentWave(result);
      }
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
    state.hp = 0;
    state.defeated = true;
    state.inBattle = false;

    if (state.defeatSubsidyClaimedWave !== state.wave) {
      state.defeatSubsidyClaimedWave = state.wave;
      meta.vouchers += 8;
      meta.diamonds += 15;
      saveMeta();
    }
    saveGame();

    if (elGameoverMetaBox) {
      elGameoverMetaBox.innerHTML =
        "🎁 本局打卡补贴已入账：<strong>📄 绩效期权券 +8 · 💎 摸鱼钻石 +15</strong>";
    }
    if (elGameoverDiagBox && lastBattleReport) {
      elGameoverDiagBox.textContent = "🩺 战后诊断：" + lastBattleReport.diagnosis.summaryText;
    }
    updateReviveButtonUi();
    renderTopHud();
    elGameoverDesc.textContent =
      "你在第 " + state.wave + " 波被汹涌的临时需求攻破了工位防线！可查看战报诊断或使用本局限定复活！";
    elGameoverModal.classList.remove("hidden");
  }

  function completeCurrentWave(simResult) {
    battle.active = false;
    state.inBattle = false;
    state.activeBattleSeed = null;
    elBossBarWrap.classList.add("hidden");

    const sweeps = elItemsLayer.querySelectorAll(".cd-sweep");
    for (let i = 0; i < sweeps.length; i++) {
      sweeps[i].style.height = "0%";
    }

    const clearedWave = state.wave;
    const isBoss = clearedWave % 5 === 0;
    const stStats = simResult.stats;
    const waveGold = stStats.waveClearGold || 20;
    const catGold = stStats.economyGold || 0;

    state.gold += waveGold + catGold;
    state.hp = Math.min(state.maxHp, state.hp + (stStats.waveHeal || 15));
    state.shield = 0;

    if (isBoss && (meta.talents.free_refresh || 0) > 0) {
      state.freeRefreshesLeft = Math.min(3, (state.freeRefreshesLeft || 0) + 1);
    }

    let dropVouchers = 12 + clearedWave * 3 + (isBoss ? 18 : 0);
    let dropDiamonds = 25 + clearedWave * 5 + (isBoss ? 45 : 0);
      if (clearedWave === 10 && !state.endlessMode) {
        nativeVibrate(30);
      dropVouchers += 80;
      dropDiamonds += 180;
    }
    meta.vouchers += dropVouchers;
    meta.diamonds += dropDiamonds;
    saveMeta();

    if (clearedWave > bestWave) {
      bestWave = clearedWave;
      try {
        localStorage.setItem(BEST_WAVE_KEY, String(bestWave));
      } catch (e) {}
    }
    trackAhaMoment("wave_clear", { wave: clearedWave, bestWave: bestWave });
    submitScoreToCloud(bestWave);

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
      addFloatText(canvasW * 0.5, canvasH * 0.58, "🧧摸鱼财补贴 +" + catGold + "💰", "#fbbf24", true);
    }

      if (clearedWave === 10 && !state.endlessMode) {
        nativeVibrate(30);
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
      if (elVictoryDiagBox && lastBattleReport) {
        elVictoryDiagBox.textContent = "🩺 第10波战报诊断：" + lastBattleReport.diagnosis.summaryText;
      }
      elVictoryDesc.textContent =
        "成功击溃第 10 波周五晚八点紧急需求王！获得 +" +
        (waveGold + catGold) +
        "💰！快去茶水间批量领补给或挑战无尽模式！";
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

  /* ==================== Canvas 战场绘制（逻辑坐标 → 设备屏幕映射） ==================== */
  function drawBattlefield() {
    ctx.save();
    if (battle.shakeTime > 0) {
      const dx = (Math.random() - 0.5) * battle.shakeMag * 2;
      const dy = (Math.random() - 0.5) * battle.shakeMag * 2;
      ctx.translate(dx, dy);
    }

    ctx.clearRect(-10, -10, canvasW + 20, canvasH + 20);

    // 1. 21:9 带鱼屏炭黑窄边外框 + 护眼暖米白办公桌面屏内网格
    ctx.fillStyle = "#C8B79E";
    ctx.fillRect(-10, -10, canvasW + 20, canvasH + 20);
    // 显示器金属支架底座
    ctx.fillStyle = "#8C8478";
    ctx.fillRect(canvasW * 0.5 - 38, canvasH - 8, 76, 10);
    // 带鱼屏窄边
    ctx.fillStyle = "#2A2724";
    ctx.fillRect(4, 24, canvasW - 8, canvasH - 34);
    ctx.fillStyle = "#F4EFE6";
    ctx.fillRect(9, 29, canvasW - 18, canvasH - 44);
    ctx.strokeStyle = "rgba(92, 70, 50, 0.10)";
    ctx.lineWidth = 1;
    for (let x = 9; x <= canvasW - 9; x += 34) {
      ctx.beginPath();
      ctx.moveTo(x, 29);
      ctx.lineTo(x, canvasH - 15);
      ctx.stroke();
    }
    for (let y = 34; y < canvasH - 15; y += 28) {
      ctx.beginPath();
      ctx.moveTo(9, y);
      ctx.lineTo(canvasW - 9, y);
      ctx.stroke();
    }

    // 2. 工位防线（牛皮纸桌边）
    const deskY = getDeskLineY();
    ctx.fillStyle = "rgba(196, 165, 116, 0.42)";
    ctx.fillRect(9, deskY, canvasW - 18, canvasH - 15 - deskY);

    const activeShield = battle.active && battle.sim ? battle.sim.state.shield : state.shield;
    ctx.beginPath();
    ctx.moveTo(9, deskY);
    ctx.lineTo(canvasW - 9, deskY);
    ctx.lineWidth = activeShield > 0 ? 3.2 : 2;
    ctx.strokeStyle = activeShield > 0 ? "#6C7A86" : "#457D5B";
    ctx.stroke();

    // 绘制工位上已装备器物的矢量缩略炮台阵列
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    const turretItems = state.items;
    const recoils = battle.sim ? battle.sim.state.weaponRecoils : {};
    for (let i = 0; i < turretItems.length; i++) {
      const it = turretItems[i];
      const def = WEAPONS_DB[it.type];
      if (!def) continue;
      const pos = getWeaponTurretPosition(i, turretItems.length);
      const kickY = (recoils[it.id] || 0) * 5;

      ctx.beginPath();
      ctx.arc(pos.x, pos.y + kickY, 10.5, 0, Math.PI * 2);
      ctx.fillStyle = "#FAF4EA";
      ctx.fill();
      ctx.lineWidth = 1.6;
      ctx.strokeStyle = "#8C7456";
      ctx.stroke();

      if (window.DeskArt && window.DeskArt.drawWeaponIcon) {
        window.DeskArt.drawWeaponIcon(ctx, it.type, pos.x, pos.y + kickY, 17, it.level);
      } else {
        ctx.font = "12px sans-serif";
        ctx.fillText(def.emoji, pos.x, pos.y + kickY + 0.5);
      }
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

    const simEnemies = battle.sim ? battle.sim.state.enemies : [];
    const simBullets = battle.sim ? battle.sim.state.bullets : [];
    const simBombs = battle.sim ? battle.sim.state.bombs : [];

    // 4. 绘制职场怪群与 Boss
    if (battle.active) {
      for (let i = 0; i < simEnemies.length; i++) {
        const en = simEnemies[i];
        const p = worldToCanvas(en.x, en.y);
        const er = worldScale(en.radius);
        ctx.save();
        ctx.beginPath();
        ctx.arc(p.x, p.y, er + 2, 0, Math.PI * 2);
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
          ctx.fillStyle = "rgba(47, 38, 30, 0.72)";
          ctx.strokeStyle = "rgba(148, 163, 184, 0.45)";
        }
        ctx.lineWidth = en.isBoss ? 2.4 : 1.3;
        ctx.fill();
        ctx.stroke();

        if (window.DeskArt && window.DeskArt.drawEnemyIcon) {
          window.DeskArt.drawEnemyIcon(ctx, en.type, p.x, p.y, er * 0.95);
        } else {
          ctx.font = Math.round(er * 1.45) + "px sans-serif";
          ctx.fillText(en.emoji, p.x, p.y + 1);
        }

        if (!en.isBoss && en.hp < en.maxHp) {
          const bw = er * 1.9;
          const bh = 3.5;
          const bx = p.x - bw * 0.5;
          const by = p.y - er - 7;
          ctx.fillStyle = "rgba(15, 23, 42, 0.85)";
          ctx.fillRect(bx, by, bw, bh);
          ctx.fillStyle = en.poisonTimer > 0 ? "#4ade80" : "#f43f5e";
          ctx.fillRect(bx, by, bw * Math.max(0, en.hp / en.maxHp), bh);
        }
        ctx.restore();
      }

      // 5. 绘制弹幕
      for (let i = 0; i < simBullets.length; i++) {
        const bl = simBullets[i];
        const p = worldToCanvas(bl.x, bl.y);
        const br = worldScale(bl.r);
        ctx.save();
        if (bl.kind === "pan") {
          ctx.translate(p.x, p.y);
          ctx.rotate(bl.spin);
          ctx.beginPath();
          ctx.arc(0, 0, br, 0, Math.PI * 2);
          ctx.strokeStyle = "rgba(52, 211, 153, 0.65)";
          ctx.lineWidth = 2;
          ctx.stroke();
          ctx.font = "21px sans-serif";
          ctx.fillText("🍳", 0, 0);
        } else if (bl.kind === "keycap") {
          ctx.translate(p.x, p.y);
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
          ctx.translate(p.x, p.y);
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
          ctx.arc(p.x, p.y, br, 0, Math.PI * 2);
          ctx.fillStyle = bl.color;
          ctx.fill();
          ctx.beginPath();
          ctx.arc(p.x - 1, p.y - 1, br * 0.45, 0, Math.PI * 2);
          ctx.fillStyle = "#ffffff";
          ctx.fill();
        }
        ctx.restore();
      }

      // 6. 绘制抛投炸弹
      for (let i = 0; i < simBombs.length; i++) {
        const b = simBombs[i];
        const tp = worldToCanvas(b.targetX, b.targetY);
        const sp = worldToCanvas(b.startX, b.startY);
        ctx.save();
        ctx.beginPath();
        ctx.arc(tp.x, tp.y, worldScale(b.blastR) * 0.45, 0, Math.PI * 2);
        ctx.strokeStyle = "rgba(251, 146, 60, 0.5)";
        ctx.setLineDash([4, 4]);
        ctx.stroke();
        ctx.setLineDash([]);

        const curX = sp.x + (tp.x - sp.x) * b.t;
        const arcLift = Math.sin(b.t * Math.PI) * 46;
        const curY = sp.y + (tp.y - sp.y) * b.t - arcLift;
        ctx.translate(curX, curY);
        ctx.rotate(b.t * 9);
        ctx.font = "20px sans-serif";
        ctx.fillText("📄", 0, 0);
        ctx.restore();
      }
    }

    // 7. 爆炸粒子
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

    // 8. 首帧零说明书（待机时保持干净带鱼屏桌面）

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

  /* ==================== 局外养成系统（💼 职级晋升 & 📦 茶水间补给 & 🏆 全服排行） ==================== */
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

    // 即时将养成增益回馈到当前局内（严格对齐 catalog.js 限幅参数）
    if (talentId === "init_gold") {
      state.gold += 6;
    } else if (talentId === "max_shield") {
      state.maxHp += 6;
      state.hp += 6;
    } else if (talentId === "free_refresh") {
      state.freeRefreshesLeft = Math.min(3, (state.freeRefreshesLeft || 0) + 1);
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

  function pickGachaWeaponId() {
    const rarities = RARITIES_DB || {};
    let totalW = 0;
    const weights = [];
    for (let i = 0; i < SHOP_POOL_ORDER.length; i++) {
      const tId = SHOP_POOL_ORDER[i];
      const def = WEAPONS_DB[tId];
      const rw = (rarities[def.rarity] && rarities[def.rarity].gachaWeight) || 20;
      totalW += rw;
      weights.push(totalW);
    }
    const r = Math.random() * totalW;
    for (let i = 0; i < SHOP_POOL_ORDER.length; i++) {
      if (r <= weights[i]) return SHOP_POOL_ORDER[i];
    }
    return SHOP_POOL_ORDER[0];
  }

  function rollBlindboxes(boxCount, guaranteedJackpots) {
    const drops = [];
    for (let i = 0; i < boxCount; i++) {
      const wId = pickGachaWeaponId();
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

      const ico = document.createElement("span");
      ico.style.fontSize = "17px";
      ico.textContent = def.emoji;
      const nm = document.createElement("span");
      nm.textContent = def.shortName;
      const cnt = document.createElement("span");
      cnt.textContent = "🧩×" + d.count;

      chip.appendChild(ico);
      chip.appendChild(nm);
      chip.appendChild(cnt);
      elGachaResultTray.appendChild(chip);
    }
    renderMetaModal();
    renderAll();
  }

  function upgradeSingleWeaponMastery(wId) {
    const curStar = MetaHelper.getWeaponMetaStar(wId, meta);
    if (curStar >= MetaHelper.MAX_WEAPON_STAR) return false;
    const cost = MetaHelper.getShardCostForNextStar(curStar);
    if ((meta.weaponShards[wId] || 0) < cost) return false;
    meta.weaponShards[wId] -= cost;
    meta.weaponStars[wId] = curStar + 1;
    return true;
  }

  function renderGachaRatesBox() {
    if (!elGachaRatesBox || !GACHA_RATES) return;
    elGachaRatesBox.innerHTML = "";
    const titleDiv = document.createElement("div");
    titleDiv.style.fontWeight = "800";
    titleDiv.style.color = "#e9d5ff";
    titleDiv.textContent = "📊 " + GACHA_RATES.title;
    elGachaRatesBox.appendChild(titleDiv);

    const chipsRow = document.createElement("div");
    chipsRow.className = "gacha-rate-chips";
    for (let i = 0; i < GACHA_RATES.tiers.length; i++) {
      const t = GACHA_RATES.tiers[i];
      const chip = document.createElement("span");
      chip.className = "gacha-rate-chip";
      chip.textContent = t.label + " " + t.probability;
      chipsRow.appendChild(chip);
    }
    elGachaRatesBox.appendChild(chipsRow);

    const ruleDiv = document.createElement("div");
    ruleDiv.textContent = GACHA_RATES.jackpotRule + " " + GACHA_RATES.metaCapNotice;
    const minorDiv = document.createElement("div");
    minorDiv.style.marginTop = "3px";
    minorDiv.style.color = "#94a3b8";
    minorDiv.textContent = GACHA_RATES.minorNotice;
    elGachaRatesBox.appendChild(ruleDiv);
    elGachaRatesBox.appendChild(minorDiv);
  }

  function renderGachaPane() {
    renderGachaRatesBox();
    elWeaponMasteryGrid.innerHTML = "";
    let anyCanUp = false;
    const pool = SHOP_POOL_ORDER || WEAPONS_ORDER;
    for (let i = 0; i < pool.length; i++) {
      (function (wId) {
        const def = WEAPONS_DB[wId];
        const star = MetaHelper.getWeaponMetaStar(wId, meta);
        const isMax = star >= MetaHelper.MAX_WEAPON_STAR;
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
            ? "局外招财 +" + (star - 1) * 5 + "%"
            : wId === "charger"
            ? "超频增伤 +" + (star - 1) * 2 + "%"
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
                "阶（总增伤封顶+45%）！"
            );
            renderMetaModal();
            renderAll();
          }
        });
        botRow.appendChild(upBtn);
        elWeaponMasteryGrid.appendChild(card);
      })(pool[i]);
    }
    elUpgradeAllWeaponsBtn.disabled = !anyCanUp;
  }

  async function submitScoreToCloud(scoreWave) {
    const rankInfo = MetaHelper.getCorpRankInfo(meta);
    const waveToSubmit = Math.max(1, scoreWave || bestWave);
    const extraObj = {
      rank: rankInfo.current.icon + rankInfo.current.name,
      power: MetaHelper.calcMetaPower(meta)
    };

    if (lastBattleSnapshot && lastBattleReport && lastBattleReport.outcome === "victory") {
      let verifyServerResponded = false;
      try {
        const res = await fetch("/api/v1/leaderboard/06-desk-backpack/verify", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            entry_key: meta.playerKey,
            display_name: meta.nickname || "工位战神",
            wave: lastBattleReport.wave,
            snapshot: lastBattleSnapshot,
            event_hash: lastBattleReport.eventHash,
            extra: extraObj
          })
        });
        verifyServerResponded = true;
        const data = await res.json();
        if (res.ok && data && data.ok) {
          return data;
        }
        return null;
      } catch (_) {
        if (verifyServerResponded) return null;
      }
    }

    if (!window.MatrixSDK || typeof window.MatrixSDK.submitScore !== "function") return null;
    try {
      return await window.MatrixSDK.submitScore(
        "06-desk-backpack",
        meta.playerKey,
        meta.nickname || "工位战神",
        0,
        waveToSubmit,
        extraObj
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

      const rankNumSpan = document.createElement("span");
      rankNumSpan.className = "lb-rank-num";
      rankNumSpan.textContent = medal;

      const nameWrap = document.createElement("div");
      nameWrap.className = "lb-name-wrap";

      const nameSpan = document.createElement("span");
      nameSpan.className = "lb-name";
      nameSpan.textContent = String(rowData.display_name || "打工人") + (isMe ? " (我)" : "");

      const titleChip = document.createElement("span");
      titleChip.className = "lb-title-chip";
      titleChip.textContent = String(rowData.rank || "💼专员");

      nameWrap.appendChild(nameSpan);
      nameWrap.appendChild(titleChip);

      const scoreSpan = document.createElement("span");
      scoreSpan.className = "lb-score";
      scoreSpan.textContent = "坚守第 " + String(rowData.score) + " 波";

      row.appendChild(rankNumSpan);
      row.appendChild(nameWrap);
      row.appendChild(scoreSpan);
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
  if (elReportHudBtn) {
    elReportHudBtn.addEventListener("click", openReportModal);
  }
  if (elGameoverReportBtn) {
    elGameoverReportBtn.addEventListener("click", openReportModal);
  }
  if (elVictoryReportBtn) {
    elVictoryReportBtn.addEventListener("click", openReportModal);
  }
  if (elReportCloseBtn) {
    elReportCloseBtn.addEventListener("click", function () {
      elReportModal.classList.add("hidden");
    });
  }
  if (elReplayWaveBtn) {
    elReplayWaveBtn.addEventListener("click", function () {
      if (!lastBattleSnapshot || battle.active) return;
      elReportModal.classList.add("hidden");
      elGameoverModal.classList.add("hidden");
      elVictoryModal.classList.add("hidden");
      startWaveBattle(lastBattleSnapshot);
    });
  }
  if (elRoleHudBtn) {
    elRoleHudBtn.addEventListener("click", function () {
      renderRoleModal();
      elRoleModal.classList.remove("hidden");
    });
  }
  if (elRoleCloseBtn) {
    elRoleCloseBtn.addEventListener("click", function () {
      elRoleModal.classList.add("hidden");
    });
  }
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
      "📦 免费开启茶水间补给箱 ×1 + 额外 10 期权券",
      function () {
        meta.vouchers += 10;
        rollBlindboxes(1, 0);
        showToast("🎉 免费补给箱已开启！额外获赠 📄期权券 +10！");
      },
      "blindbox_free_draw"
    );
  });

  elGachaOneBtn.addEventListener("click", function () {
    if (meta.diamonds < 60) {
      DeskAudio.playError();
      showToast("💎 摸鱼钻石不足60！可点左侧「🎬免费领1份」或迎战掉落钻石");
      return;
    }
    meta.diamonds -= 60;
    rollBlindboxes(1, 0);
    showToast("📦 茶水间补给箱开启成功！");
  });

  elGachaTenBtn.addEventListener("click", function () {
    if (meta.diamonds < 540) {
      DeskAudio.playError();
      showToast("💎 摸鱼钻石不足540！通关波次与Boss波掉落大量摸鱼钻石！");
      return;
    }
    meta.diamonds -= 540;
    rollBlindboxes(10, 2);
    showToast("📦 批量补给大丰收！快点击下方「✨一键全部升阶」强化装备！", 3200);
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
      showToast("💡 当前装备碎片暂未达到升阶门槛，快领补给收集吧！");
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

  window.__deskHandleBack = function () {
    const modalIds = [
      "ad-modal",
      "perk-modal",
      "codex-modal",
      "meta-modal",
      "report-modal",
      "role-modal",
      "gameover-modal",
      "victory-modal"
    ];
    for (let i = 0; i < modalIds.length; i++) {
      const m = document.getElementById(modalIds[i]);
      if (m && !m.classList.contains("hidden")) {
        m.classList.add("hidden");
        return true;
      }
    }
    return false;
  };

  // 初始化加载局外养成与局内存档并启动
  loadMeta();
  state = createDefaultState("coder");
  loadGame();
  resizeAll();
  if (state.defeated) {
    // 堵住战败后刷新页面复活漏洞：直接恢复战败结算与限次复活状态
    triggerDefeat();
  }
  submitScoreToCloud(bestWave);
  requestAnimationFrame(mainLoop);
})();
