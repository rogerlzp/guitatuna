"use strict";

/**
 * 06 工位背包保卫战 — 微信/抖音小游戏纯 Canvas 2D 原生渲染主引擎 (v2.0 确定性内核版)
 * - 与 Web 版共享 catalog.js / sim-engine.js / diagnostics.js 单一数据源
 * - 30Hz 确定性逻辑模拟、32 件道具、8 大标签与联动、6 条合体进阶、5 大职位、战后诊断与同种子回放
 * - 局外增伤上限 1.45×、补给配比说明、限次复活、防强退 SL 持久化
 */

const Adapter = require("./wx-adapter.js");
const ComplianceGate = require("./cn-compliance-gate.js");
const Sim = require("./sim-engine.js");
const Diagnostics = require("./diagnostics.js");
const DeskArt = require("./desk-art.js");
const Config = require("./weapons.js");

const {
  META_MAX_DAMAGE_MUL,
  MAX_WEAPON_STAR,
  MAX_REVIVES_PER_RUN,
  WEAPONS_ORDER,
  SHOP_POOL_ORDER,
  WEAPONS_DB,
  TAGS_DB,
  RARITIES_DB,
  ROLES_DB,
  ROLES_ORDER,
  TIER_INFO,
  ENEMIES_DB,
  PERKS_DB,
  GACHA_RATES,
  TALENTS_DB,
  MetaHelper,
  GridMath
} = Config;

const TIER_VISUAL = {
  1: { border: "#8A7B68", bgTop: "#FAF5EC", bgBot: "#EAE0CE" },
  2: { border: "#4D8B68", bgTop: "#E2F0E6", bgBot: "#C9DFD0" },
  3: { border: "#4A6FA5", bgTop: "#E2EBF5", bgBot: "#CAD8EA" },
  4: { border: "#7E579E", bgTop: "#EFE5F5", bgBot: "#DCCCE8" },
  5: { border: "#B8862D", bgTop: "#FBF1D4", bgBot: "#EBD49E" }
};

const SAVE_KEY = "wx_im9_06_run_v3";
const META_KEY = "wx_im9_06_meta_v3";
const BEST_KEY = "wx_im9_06_best_v3";

function boot() {
  const env = Adapter.createMainCanvas();
  const canvas = env.canvas;
  const ctx = env.ctx;
  const W = env.width;
  const H = env.height;
  const hudTop = env.hudTop;

  const raf =
    typeof requestAnimationFrame === "function"
      ? requestAnimationFrame
      : function (fn) {
          return setTimeout(function () {
            fn(Date.now());
          }, 16);
        };

  /* ==================== 布局几何分区计算（5×5 大网格占屏宽 90%） ==================== */
  const battleBottom = Math.floor(H * 0.34);
  const deskY = (Sim.DESK_LINE_Y / Sim.WORLD_H) * battleBottom;
  const bpTop = battleBottom;
  const bpH = H - bpTop;

  const padX = 10;
  const toolbarY = bpTop + 5;
  const toolbarH = 26;

  const bottomBarH = 42;
  const bottomBarY = H - bottomBarH - 14;

  const shopH = 66;
  const shopY = bottomBarY - shopH - 6;

  const stripH = 30;
  const workTop = toolbarY + toolbarH + 5;
  const workAvailH = Math.max(150, shopY - workTop - stripH - 8);
  const gridOuterSize = Math.floor(Math.min(workAvailH, W * 0.90));
  const gridX = Math.floor((W - gridOuterSize) * 0.5);
  const gridY = workTop + Math.floor((workAvailH - gridOuterSize) * 0.5);
  const gridPad = 5;
  const gridGap = 3;
  const gridInnerSize = gridOuterSize - gridPad * 2;
  const cellSize = (gridInnerSize - gridGap * 4) / 5;
  const cellStep = cellSize + gridGap;

  const gridRect = {
    x: gridX,
    y: gridY,
    size: gridOuterSize,
    innerX: gridX + gridPad,
    innerY: gridY + gridPad,
    innerSize: gridInnerSize,
    cell: cellSize,
    gap: gridGap,
    step: cellStep
  };

  const recycleW = 78;
  const stripY = gridY + gridOuterSize + 4;
  const inspRect = { x: gridX, y: stripY, w: gridOuterSize - recycleW - 6, h: stripH };
  const recycleRect = { x: gridX + gridOuterSize - recycleW, y: stripY, w: recycleW, h: stripH };

  function worldToScreen(wx, wy) {
    return {
      x: (wx / Sim.WORLD_W) * W,
      y: (wy / Sim.WORLD_H) * battleBottom
    };
  }

  function worldScale(r) {
    return r * Math.min(W / Sim.WORLD_W, battleBottom / Sim.WORLD_H);
  }

  /* ==================== 局外养成与局内存档状态 ==================== */
  let uidSeed = 100;
  function genId() {
    uidSeed += 1;
    return "wxw_" + uidSeed + "_" + Math.floor(Math.random() * 9999);
  }

  function createDefaultMeta() {
    const stars = {};
    const shards = {};
    for (let i = 0; i < WEAPONS_ORDER.length; i++) {
      stars[WEAPONS_ORDER[i]] = 1;
      shards[WEAPONS_ORDER[i]] = 0;
    }
    return {
      vouchers: 35,
      diamonds: 600,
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

  const meta = Object.assign(createDefaultMeta(), Adapter.getStorage(META_KEY, {}) || {});
  meta.talents = Object.assign(createDefaultMeta().talents, meta.talents || {});
  meta.weaponStars = Object.assign(createDefaultMeta().weaponStars, meta.weaponStars || {});
  meta.weaponShards = Object.assign(createDefaultMeta().weaponShards, meta.weaponShards || {});
  // 强制收敛局外上限
  Object.keys(meta.talents).forEach(function (k) {
    meta.talents[k] = Math.min(5, Math.max(0, meta.talents[k] || 0));
  });
  Object.keys(meta.weaponStars).forEach(function (k) {
    meta.weaponStars[k] = Math.min(MAX_WEAPON_STAR, Math.max(1, meta.weaponStars[k] || 1));
  });

  let bestWave = Number(Adapter.getStorage(BEST_KEY, 1)) || 1;

  function saveMeta() {
    Adapter.setStorage(META_KEY, meta);
  }

  function createInitialUnlocked() {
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

  function createNewRunState(roleIdArg) {
    const roleId = ROLES_DB[roleIdArg] ? roleIdArg : "coder";
    const roleDef = ROLES_DB[roleId];
    const initGoldBonus = Math.min(5, meta.talents.init_gold || 0) * 6;
    const hpBonus = Math.min(5, meta.talents.max_shield || 0) * 6 + (roleId === "qa" ? 20 : 0);
    const freeRef = Math.min(3, Math.ceil((meta.talents.free_refresh || 0) * 0.6));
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
      hp: 100 + hpBonus,
      maxHp: 100 + hpBonus,
      shield: 0,
      speedMul: 1,
      expandTokens: roleDef.extraExpandTokens || 0,
      freeRefreshesLeft: freeRef,
      revivesUsed: 0,
      defeated: false,
      inBattle: false,
      activeBattleSeed: null,
      defeatSubsidyClaimedWave: 0,
      unlocked: createInitialUnlocked(),
      items: starterItems,
      shop: [
        { type: "americano", level: 1, price: WEAPONS_DB.americano.price, rotation: 0, sold: false },
        { type: "cactus", level: 1, price: WEAPONS_DB.cactus.price, rotation: 0, sold: false },
        { type: "charger", level: 1, price: WEAPONS_DB.charger.price, rotation: 0, sold: false }
      ],
      perks: {}
    };
  }

  let state = createNewRunState("coder");
  const savedRun = Adapter.getStorage(SAVE_KEY, null);
  if (savedRun && Array.isArray(savedRun.unlocked) && Array.isArray(savedRun.items)) {
    state = Object.assign(state, savedRun);
    if (!ROLES_DB[state.roleId]) state.roleId = "coder";
    const minMaxHp = 100 + Math.min(5, meta.talents.max_shield || 0) * 6 + (state.roleId === "qa" ? 20 : 0);
    state.maxHp = Math.max(minMaxHp, state.maxHp || 100);
    state.items = state.items.filter(function (it) {
      return it && WEAPONS_DB[it.type];
    });
    if (state.defeated) {
      state.hp = 0;
    } else {
      state.hp = Math.max(1, Math.min(state.maxHp, state.hp || state.maxHp));
      if (state.inBattle) {
        // 防强退 SL 惩罚：扣除 25% 最大 SAN，归零直接判负
        state.hp = Math.max(0, state.hp - Math.max(15, Math.round(state.maxHp * 0.25)));
        state.inBattle = false;
        if (state.hp <= 0) state.defeated = true;
      }
    }
  }

  function saveRun() {
    Adapter.setStorage(SAVE_KEY, state);
    if (state.wave > bestWave) {
      bestWave = state.wave;
      Adapter.setStorage(BEST_KEY, bestWave);
    }
  }

  Adapter.initShareMenu(function () {
    const rk = MetaHelper.getCorpRankInfo(meta).current;
    return { wave: Math.max(bestWave, state.wave), rank: rk.name };
  });

  /* ==================== 局内交互与确定性战斗运行态 ==================== */
  let selectedItemId = null;
  let synergyBundle = GridMath.computeSynergyBundle(state.items, state.perks, meta, state.roleId);
  let synergyMap = synergyBundle.byItemId;
  let toast = { text: "", until: 0 };
  let banner = { text: "", until: 0 };
  let hintState = { ids: [], layout: null, expiresAt: 0 };

  // 模态框状态: null | "perk" | "meta" | "sim_ad" | "gameover" | "victory" | "report" | "role"
  let activeModal = state.defeated ? "gameover" : null;
  let metaTab = "talent"; // "talent" | "gacha"
  let gachaDrops = [];
  let perkChoices = [];
  let simAdState = { title: "", startMs: 0, onReward: null, onCancel: null };
  let lastClearDrop = { vouchers: 0, diamonds: 0 };
  let lastBattleReport = null;
  let lastBattleSnapshot = null;

  let hitZones = [];
  function addHitZone(x, y, w, h, onClick) {
    hitZones.push({ x: x, y: y, w: w, h: h, onClick: onClick });
  }

  let drag = null;

  const battle = {
    active: false,
    replayMode: false,
    paused: false,
    sim: null,
    simAcc: 0,
    processedEventCount: 0,
    shockwaves: [],
    floatTexts: [],
    particles: []
  };

  function showToast(msg, ms) {
    toast = { text: msg, until: Date.now() + (ms || 2000) };
  }

  function showBanner(msg, ms) {
    banner = { text: msg, until: Date.now() + (ms || 2000) };
  }

  function recomputeSynergies() {
    synergyBundle = GridMath.computeSynergyBundle(state.items, state.perks, meta, state.roleId);
    synergyMap = synergyBundle.byItemId;
  }

  function countUnlocked() {
    let n = 0;
    for (let r = 0; r < 5; r++) {
      for (let c = 0; c < 5; c++) {
        if (state.unlocked[r][c]) n++;
      }
    }
    return n;
  }

  function isUnlockCandidate(r, c) {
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
      if (nr >= 0 && nr < 5 && nc >= 0 && nc < 5 && state.unlocked[nr][nc]) return true;
    }
    return false;
  }

  function unlockAdjacentCells(cnt) {
    let done = 0;
    for (let s = 0; s < cnt; s++) {
      const cands = [];
      for (let r = 0; r < 5; r++) {
        for (let c = 0; c < 5; c++) {
          if (isUnlockCandidate(r, c)) {
            let adj = 0;
            if (r > 0 && state.unlocked[r - 1][c]) adj++;
            if (r < 4 && state.unlocked[r + 1][c]) adj++;
            if (c > 0 && state.unlocked[r][c - 1]) adj++;
            if (c < 4 && state.unlocked[r][c + 1]) adj++;
            cands.push({ r: r, c: c, sc: adj * 10 - (Math.abs(r - 2) + Math.abs(c - 2)) });
          }
        }
      }
      if (!cands.length) break;
      cands.sort(function (a, b) {
        return b.sc - a.sc;
      });
      state.unlocked[cands[0].r][cands[0].c] = true;
      done++;
    }
    return done;
  }

  function getMaxShieldCap() {
    return Math.round(state.maxHp * (1.25 + Math.min(5, meta.talents.max_shield || 0) * 0.1));
  }

  function getRefreshCost() {
    if ((state.freeRefreshesLeft || 0) > 0) return 0;
    const raw = 5 + Math.min(6, Math.floor(state.wave / 3));
    return state.perks.shopDiscount ? Math.max(1, Math.floor(raw * 0.5)) : raw;
  }

  function hasMetaRedDot() {
    for (let i = 0; i < TALENTS_DB.length; i++) {
      const t = TALENTS_DB[i];
      const lv = meta.talents[t.id] || 0;
      if (lv < t.maxLv && meta.vouchers >= t.costs[lv]) return true;
    }
    if (meta.diamonds >= 60) return true;
    for (let i = 0; i < SHOP_POOL_ORDER.length; i++) {
      const wId = SHOP_POOL_ORDER[i];
      const st = MetaHelper.getWeaponMetaStar(wId, meta);
      if (st < MAX_WEAPON_STAR && (meta.weaponShards[wId] || 0) >= MetaHelper.getShardCostForNextStar(st)) {
        return true;
      }
    }
    return false;
  }

  function pickWeightedType(weightKey) {
    let total = 0;
    const acc = [];
    for (let i = 0; i < SHOP_POOL_ORDER.length; i++) {
      const def = WEAPONS_DB[SHOP_POOL_ORDER[i]];
      const w = (RARITIES_DB[def.rarity] && RARITIES_DB[def.rarity][weightKey]) || 20;
      total += w;
      acc.push(total);
    }
    const r = Math.random() * total;
    for (let i = 0; i < SHOP_POOL_ORDER.length; i++) {
      if (r <= acc[i]) return SHOP_POOL_ORDER[i];
    }
    return SHOP_POOL_ORDER[0];
  }

  function rollShopSlots(forceEpicFree) {
    const slots = [];
    for (let i = 0; i < 3; i++) {
      let type = pickWeightedType("shopWeight");
      if (forceEpicFree && i === 0) {
        const pool = ["keyboard", "pan", "headphones", "printer", "shredder", "bluetooth_spk", "expense_form"];
        type = pool[Math.floor(Math.random() * pool.length)];
        slots.push({ type: type, level: 4, price: 0, rotation: 0, sold: false });
        continue;
      }
      let level = 1;
      const r = Math.random();
      if (forceEpicFree && i === 1) level = 3;
      else if (state.wave >= 6 && r < 0.14) level = 3;
      else if (state.wave >= 3 && r < 0.34) level = 2;
      const basePrice = WEAPONS_DB[type].price * Math.pow(1.85, level - 1);
      slots.push({
        type: type,
        level: level,
        price: forceEpicFree && i === 1 ? Math.round(basePrice * 0.6) : Math.round(basePrice),
        rotation: 0,
        sold: false
      });
    }
    state.shop = slots;
    saveRun();
  }

  function triggerRewardedAd(rewardTitle, onReward) {
    Adapter.showRewardedVideoAd({
      rewardTitle: rewardTitle,
      onReward: function () {
        activeModal = null;
        battle.paused = false;
        onReward();
      },
      onCancel: function () {
        activeModal = null;
        battle.paused = false;
        showToast("已取消观看激励视频");
      },
      onSimulateOverlay: function (title, okCb, cancelCb) {
        battle.paused = true;
        simAdState = {
          title: title,
          startMs: Date.now(),
          onReward: okCb,
          onCancel: cancelCb
        };
        activeModal = "sim_ad";
      }
    });
  }

  function performMergeUpgrade(target) {
    const jumpRate = Math.min(5, meta.talents.lucky_merge || 0) * 0.03;
    let jumped = false;
    if (target.level <= 3 && jumpRate > 0 && Math.random() < jumpRate) {
      target.level = Math.min(5, target.level + 2);
      jumped = true;
    } else {
      target.level = Math.min(5, target.level + 1);
    }
    triggerDropSquash(target.id);
    Adapter.vibrateMerge(target.level);
    Adapter.MiniSound.playMerge(target.level);
    spawnParticles(W * 0.5, deskY - 40, TIER_VISUAL[target.level].border, 20);
    recomputeSynergies();
    saveRun();
    showToast(
      (jumped ? "⚡越级跳阶！" : "✨二合一升阶！") +
        WEAPONS_DB[target.type].shortName +
        " → Lv." +
        target.level
    );
  }

  function tryRotateItem(item) {
    if (battle.active) {
      showToast("⚔️ 迎战中无法旋转装备");
      return;
    }
    if (!GridMath.isRotatable(item.type)) {
      showToast("💡 对称神装无需旋转");
      return;
    }
    const nextRot = ((item.rotation || 0) + 1) % 4;
    const rel = GridMath.getRotatedCells(item.type, nextRot);
    const occupied = {};
    for (let i = 0; i < state.items.length; i++) {
      if (state.items[i].id === item.id) continue;
      const cs = GridMath.getItemOccupiedCoords(state.items[i]);
      for (let k = 0; k < cs.length; k++) occupied[cs[k][0] + "," + cs[k][1]] = true;
    }
    const offsets = [
      [0, 0],
      [0, -1],
      [-1, 0],
      [0, 1],
      [1, 0],
      [-1, -1],
      [1, 1]
    ];
    for (let i = 0; i < offsets.length; i++) {
      const tr = item.r + offsets[i][0];
      const tc = item.c + offsets[i][1];
      let ok = true;
      for (let k = 0; k < rel.length; k++) {
        const rr = tr + rel[k][0];
        const cc = tc + rel[k][1];
        if (rr < 0 || rr >= 5 || cc < 0 || cc >= 5 || !state.unlocked[rr][cc] || occupied[rr + "," + cc]) {
          ok = false;
          break;
        }
      }
      if (ok) {
        item.rotation = nextRot;
        item.r = tr;
        item.c = tc;
        Adapter.vibrateShort("light");
        Adapter.MiniSound.playRotate();
        recomputeSynergies();
        saveRun();
        return;
      }
    }
    Adapter.MiniSound.playError();
    showToast("周围格子不足，请挪出空位后再旋转");
  }

  /* ==================== 触屏交互绑定（拖拽收纳 / 合体进阶 / 点击旋转） ==================== */
  function getShopCardRect(idx) {
    const gap = 6;
    const cardW = (W - padX * 2 - gap * 2) / 3;
    return {
      x: padX + idx * (cardW + gap),
      y: shopY,
      w: cardW,
      h: shopH
    };
  }

  function findGridItemAt(r, c) {
    for (let i = 0; i < state.items.length; i++) {
      const cs = GridMath.getItemOccupiedCoords(state.items[i]);
      for (let k = 0; k < cs.length; k++) {
        if (cs[k][0] === r && cs[k][1] === c) return state.items[i];
      }
    }
    return null;
  }

  function inRect(px, py, rect) {
    return px >= rect.x && px <= rect.x + rect.w && py >= rect.y && py <= rect.y + rect.h;
  }

  let pressCandidate = null;

  Adapter.bindTouchGesture(canvas, {
    onPress: function (x, y) {
      Adapter.MiniSound.unlock();
      pressCandidate = null;
      if (activeModal) return;

      if (
        x >= gridRect.innerX &&
        x <= gridRect.innerX + gridRect.innerSize &&
        y >= gridRect.innerY &&
        y <= gridRect.innerY + gridRect.innerSize
      ) {
        const c = Math.floor((x - gridRect.innerX) / gridRect.step);
        const r = Math.floor((y - gridRect.innerY) / gridRect.step);
        if (r >= 0 && r < 5 && c >= 0 && c < 5 && state.unlocked[r][c]) {
          const hit = findGridItemAt(r, c);
          if (hit) {
            pressCandidate = {
              source: "grid",
              item: hit,
              type: hit.type,
              level: hit.level,
              rotation: hit.rotation || 0,
              grabOffsetX: x - (gridRect.innerX + hit.c * gridRect.step),
              grabOffsetY: y - (gridRect.innerY + hit.r * gridRect.step)
            };
          }
        }
        return;
      }

      for (let i = 0; i < 3; i++) {
        const sr = getShopCardRect(i);
        if (inRect(x, y, sr)) {
          const slot = state.shop[i];
          if (slot && !slot.sold) {
            const bounds = GridMath.getShapeBounds(GridMath.getRotatedCells(slot.type, slot.rotation || 0));
            pressCandidate = {
              source: "shop",
              shopIdx: i,
              shopSlot: slot,
              type: slot.type,
              level: slot.level,
              rotation: slot.rotation || 0,
              grabOffsetX: bounds.cols * gridRect.step * 0.5,
              grabOffsetY: bounds.rows * gridRect.step * 0.5
            };
          }
          return;
        }
      }
    },

    onDragStart: function (sx, sy, x, y) {
      if (activeModal || !pressCandidate) return;
      if (battle.active) {
        showToast("⚔️ 迎战中不可移动装备，本波结束即可整理");
        pressCandidate = null;
        return;
      }
      if (pressCandidate.source === "shop" && state.gold < pressCandidate.shopSlot.price) {
        Adapter.MiniSound.playError();
        showToast("💰 金币不足！迎战杀怪或回收旧装备获取金币");
        pressCandidate = null;
        return;
      }
      drag = Object.assign({}, pressCandidate, {
        x: x,
        y: y,
        liftY: -22,
        outcome: null
      });
      hintState.ids = [];
    },

    onDragMove: function (x, y) {
      if (!drag) return;
      drag.x = x;
      drag.y = y;

      if (drag.source === "grid" && inRect(x, y, recycleRect)) {
        drag.outcome = { mode: "recycle" };
        return;
      }

      drag.outcome = Adapter.detectGridDropOutcome({
        pointerX: x,
        pointerY: y,
        grabOffsetX: drag.grabOffsetX,
        grabOffsetY: drag.grabOffsetY,
        liftY: drag.liftY,
        gridRect: gridRect,
        typeId: drag.type,
        level: drag.level,
        rotation: drag.rotation,
        ignoreItemId: drag.source === "grid" ? drag.item.id : null,
        unlockedGrid: state.unlocked,
        items: state.items,
        GridMath: GridMath
      });
    },

    onDragEnd: function () {
      if (!drag) return;
      const d = drag;
      drag = null;
      pressCandidate = null;
      const out = d.outcome;
      if (!out) return;

      if (out.mode === "recycle" && d.source === "grid") {
        const base = d.item.investedGold || WEAPONS_DB[d.type].price * Math.pow(2, d.level - 1);
        const refund = Math.max(5, Math.round(base * 0.72));
        state.items = state.items.filter(function (it) {
          return it.id !== d.item.id;
        });
        state.gold += refund;
        if (selectedItemId === d.item.id) selectedItemId = null;
        Adapter.MiniSound.playCoin();
        recomputeSynergies();
        saveRun();
        showToast("♻️ 回收成功 +" + refund + "💰");
        return;
      }

      if (out.mode === "evolve") {
        const target = out.targetItem;
        const rec = out.recipe;
        if (d.source === "shop") {
          if (state.gold < d.shopSlot.price) return;
          state.gold -= d.shopSlot.price;
          d.shopSlot.sold = true;
          target.investedGold = (target.investedGold || 0) + d.shopSlot.price;
        } else {
          state.items = state.items.filter(function (it) {
            return it.id !== d.item.id;
          });
          target.investedGold = (target.investedGold || 0) + (d.item.investedGold || 0);
        }
        target.type = rec.result;
        target.level = Math.max(target.level, d.level);
        selectedItemId = target.id;
        triggerDropSquash(target.id);
        Adapter.vibrateMerge(5);
        Adapter.MiniSound.playMerge(5);
        spawnParticles(W * 0.5, deskY - 40, "#C4782A", 24);
        recomputeSynergies();
        saveRun();
        showToast("进阶合成：" + WEAPONS_DB[rec.result].name, 2600);
        return;
      }

      if (out.mode === "merge") {
        const target = out.targetItem;
        if (d.source === "shop") {
          if (state.gold < d.shopSlot.price) return;
          state.gold -= d.shopSlot.price;
          d.shopSlot.sold = true;
          target.investedGold = (target.investedGold || 0) + d.shopSlot.price;
        } else {
          state.items = state.items.filter(function (it) {
            return it.id !== d.item.id;
          });
          target.investedGold = (target.investedGold || 0) + (d.item.investedGold || 0);
        }
        selectedItemId = target.id;
        performMergeUpgrade(target);
        return;
      }

      if (out.mode === "place") {
        if (d.source === "shop") {
          if (state.gold < d.shopSlot.price) return;
          state.gold -= d.shopSlot.price;
          d.shopSlot.sold = true;
          const created = {
            id: genId(),
            type: d.type,
            level: d.level,
            r: out.anchorR,
            c: out.anchorC,
            rotation: d.rotation,
            investedGold: d.shopSlot.price || WEAPONS_DB[d.type].price
          };
          state.items.push(created);
          selectedItemId = created.id;
          triggerDropSquash(created.id);
        } else {
          d.item.r = out.anchorR;
          d.item.c = out.anchorC;
          d.item.rotation = d.rotation;
          selectedItemId = d.item.id;
          triggerDropSquash(d.item.id);
        }
        Adapter.vibrateShort("light");
        Adapter.MiniSound.playSnap();
        recomputeSynergies();
        saveRun();
        return;
      }

      if (out.mode === "swap" && d.source === "grid") {
        out.otherItem.r = out.otherNewR;
        out.otherItem.c = out.otherNewC;
        d.item.r = out.anchorR;
        d.item.c = out.anchorC;
        d.item.rotation = d.rotation;
        selectedItemId = d.item.id;
        triggerDropSquash(d.item.id);
        triggerDropSquash(out.otherItem.id);
        Adapter.vibrateShort("light");
        Adapter.MiniSound.playSnap();
        recomputeSynergies();
        saveRun();
        return;
      }

      Adapter.MiniSound.playError();
    },

    onTap: function (x, y) {
      if (ComplianceGate.handleOverlayTouch(x, y)) return;
      for (let i = hitZones.length - 1; i >= 0; i--) {
        const hz = hitZones[i];
        if (x >= hz.x && x <= hz.x + hz.w && y >= hz.y && y <= hz.y + hz.h) {
          pressCandidate = null;
          hz.onClick();
          return;
        }
      }
      if (activeModal) return;

      if (pressCandidate && pressCandidate.source === "shop") {
        const slot = pressCandidate.shopSlot;
        pressCandidate = null;
        if (GridMath.isRotatable(slot.type)) {
          slot.rotation = ((slot.rotation || 0) + 1) % 4;
          Adapter.vibrateShort("light");
          Adapter.MiniSound.playRotate();
          showToast("↻ 已旋转商店神装，按住拖入工位格装备！");
        } else {
          showToast("👆 按住【" + WEAPONS_DB[slot.type].shortName + "】拖入上方工位格！");
        }
        return;
      }

      if (pressCandidate && pressCandidate.source === "grid") {
        const item = pressCandidate.item;
        pressCandidate = null;
        selectedItemId = item.id;
        if (GridMath.isRotatable(item.type)) {
          tryRotateItem(item);
        } else {
          Adapter.MiniSound.playSnap();
        }
        return;
      }

      if (
        x >= gridRect.innerX &&
        x <= gridRect.innerX + gridRect.innerSize &&
        y >= gridRect.innerY &&
        y <= gridRect.innerY + gridRect.innerSize
      ) {
        const c = Math.floor((x - gridRect.innerX) / gridRect.step);
        const r = Math.floor((y - gridRect.innerY) / gridRect.step);
        if (r >= 0 && r < 5 && c >= 0 && c < 5 && !state.unlocked[r][c]) {
          if (state.expandTokens > 0 && isUnlockCandidate(r, c) && !battle.active) {
            state.unlocked[r][c] = true;
            state.expandTokens -= 1;
            Adapter.vibrateShort("medium");
            Adapter.MiniSound.playCoin();
            saveRun();
            showToast("🧩 已点亮工位新格子 (" + countUnlocked() + "/25)");
          } else {
            showToast("🔒 通关波次或点「🎁扩容2格」解锁新工位！");
          }
        } else {
          selectedItemId = null;
        }
      }
    }
  });

  /* ==================== 确定性 30Hz 战斗驱动与事件映射 ==================== */
  function addFloatText(x, y, text, color, big) {
    if (battle.floatTexts.length > 36) battle.floatTexts.shift();
    battle.floatTexts.push({
      x: x + (Math.random() - 0.5) * 10,
      y: y,
      vy: big ? -40 : -28,
      text: text,
      color: color || "#fff",
      big: !!big,
      life: big ? 0.8 : 0.55,
      maxLife: big ? 0.8 : 0.55
    });
  }

  function spawnParticles(x, y, color, count) {
    if (battle.particles.length > 110) battle.particles.splice(0, count);
    for (let i = 0; i < count; i++) {
      const a = Math.random() * Math.PI * 2;
      const spd = 25 + Math.random() * 70;
      battle.particles.push({
        x: x,
        y: y,
        vx: Math.cos(a) * spd,
        vy: Math.sin(a) * spd,
        color: color,
        life: 0.35 + Math.random() * 0.25,
        maxLife: 0.6
      });
    }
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

  function startWave(replaySnapshot) {
    const isReplay = !!(replaySnapshot && replaySnapshot.items);
    if (!isReplay && battle.active) {
      state.speedMul = state.speedMul === 1 ? 2 : 1;
      Adapter.MiniSound.playSnap();
      showToast("⏩ 战斗倍速已切换为 " + state.speedMul + "x");
      return;
    }
    if (!isReplay && (state.defeated || state.hp <= 0)) {
      Adapter.MiniSound.playError();
      activeModal = "gameover";
      return;
    }
    if (!isReplay) {
      const hasWeapon = state.items.some(function (it) {
        return WEAPONS_DB[it.type] && WEAPONS_DB[it.type].baseDamage > 0;
      });
      if (!hasWeapon) {
        Adapter.MiniSound.playError();
        showToast("⚠️ 请先从下方商店拖入至少 1 件输出神装！");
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
      saveRun();
    }

    recomputeSynergies();
    battle.active = true;
    battle.replayMode = isReplay;
    battle.paused = false;
    battle.sim = Sim.createBattleSim(snap, { recordEvents: true });
    battle.simAcc = 0;
    battle.processedEventCount = 0;
    battle.shockwaves = [];
    battle.floatTexts = [];
    battle.particles = [];

    if (!isReplay) state.shield = battle.sim.state.shield;

    showBanner(
      isReplay
        ? "▶️ 回放模式 · 第 " + snap.wave + " 波"
        : battle.sim.plan.isBossWave
        ? "⚠️ 第 " + state.wave + " 波 BOSS 来袭！"
        : "⚔️ 第 " + state.wave + " 波需求涌入！",
      1800
    );
  }

  function consumeSimEvent(ev) {
    const p = ev.x !== undefined && ev.y !== undefined ? worldToScreen(ev.x, ev.y) : null;
    if (ev.type === "fire") {
      if (ev.kind === "keyboard" || ev.kind === "quantum_keyboard") Adapter.MiniSound.playShoot();
      else if (ev.kind === "americano" || ev.kind === "cold_brew_cannon") Adapter.MiniSound.playShoot();
    } else if ((ev.type === "hit" || ev.type === "dot") && p) {
      if (ev.kind === "crit") Adapter.MiniSound.playCrit();
      addFloatText(
        p.x,
        p.y - 8,
        (ev.kind === "crit" ? "暴击!" : "-") + ev.dmg,
        ev.kind === "crit" ? "#fde047" : ev.type === "dot" ? "#4ade80" : "#fff",
        ev.kind === "crit"
      );
    } else if (ev.type === "kill" && p) {
      if (!battle.replayMode) state.gold += ev.dmg || 0;
      spawnParticles(p.x, p.y, ev.kind === "boss" ? "#ef4444" : "#cbd5e1", ev.kind === "boss" ? 22 : 7);
      if (ev.kind === "boss") {
        Adapter.vibrateShort("heavy");
        Adapter.MiniSound.playCoin();
      }
    } else if (ev.type === "shockwave" && p) {
      battle.shockwaves.push({
        x: p.x,
        y: p.y,
        r: 6,
        maxR: worldScale(ev.dmg || 60),
        color: ev.kind === "arc" ? "#facc15" : ev.kind === "poison_splash" ? "#4ade80" : "#c084fc",
        alpha: 0.92
      });
    } else if (ev.type === "explosion" && p) {
      Adapter.MiniSound.playBoom();
      battle.shockwaves.push({
        x: p.x,
        y: p.y,
        r: 8,
        maxR: worldScale(ev.dmg || 62),
        color: "#fb923c",
        alpha: 1
      });
      spawnParticles(p.x, p.y, "#fdba74", 12);
    } else if (ev.type === "desk_hit" && p) {
      Adapter.vibrateShort("heavy");
      Adapter.MiniSound.playError();
      addFloatText(p.x, deskY - 12, "💔-" + ev.dmg, "#f87171", true);
    }
  }

  function onWaveCleared(simResult) {
    battle.active = false;
    state.inBattle = false;
    state.activeBattleSeed = null;
    const cw = state.wave;
    const isBoss = cw % 5 === 0;
    const stStats = simResult.stats;
    const waveGold = (stStats.waveClearGold || 20) + (stStats.economyGold || 0);

    state.gold += waveGold;
    state.hp = Math.min(state.maxHp, state.hp + (stStats.waveHeal || 15));
    state.shield = 0;
    if (countUnlocked() < 25) state.expandTokens += 2;
    else state.gold += 20;

    if (isBoss && (meta.talents.free_refresh || 0) > 0) {
      state.freeRefreshesLeft = Math.min(3, (state.freeRefreshesLeft || 0) + 1);
    }

    let vDrop = 12 + cw * 3 + (isBoss ? 18 : 0);
    let dDrop = 25 + cw * 5 + (isBoss ? 45 : 0);
    if (cw === 10 && !state.endlessMode) {
      vDrop += 80;
      dDrop += 180;
    }
    meta.vouchers += vDrop;
    meta.diamonds += dDrop;
    lastClearDrop = { vouchers: vDrop, diamonds: dDrop };
    saveMeta();

    if (cw > bestWave) {
      bestWave = cw;
      Adapter.setStorage(BEST_KEY, bestWave);
    }

    Adapter.MiniSound.playVictory();
    Adapter.vibrateShort("medium");

    if (cw === 10 && !state.endlessMode) {
      saveRun();
      activeModal = "victory";
      return;
    }

    state.wave += 1;
    rollShopSlots(false);
    saveRun();
    showBanner("🎉 第" + cw + "波胜！+" + waveGold + "💰 📄+" + vDrop + " 💎+" + dDrop, 2300);

    if (cw % 2 === 1) {
      const pool = PERKS_DB.filter(function (p) {
        if (p.once && p.id === "double_americano" && state.perks.doubleAmericano) return false;
        if (p.once && p.id === "shop_discount" && state.perks.shopDiscount) return false;
        return true;
      });
      perkChoices = pool.sort(function () {
        return Math.random() - 0.5;
      }).slice(0, 3);
      activeModal = "perk";
    }
  }

  function updateBattle(rawDt) {
    if (!battle.active || battle.paused || activeModal || !battle.sim) return;

    battle.simAcc += Math.min(0.08, rawDt) * state.speedMul;
    let steps = 0;
    while (battle.simAcc >= Sim.FIXED_DT && !battle.sim.state.finished && steps < 10) {
      battle.simAcc -= Sim.FIXED_DT;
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

    if (battle.sim.state.finished) {
      const res = battle.sim.getResult();
      lastBattleReport = {
        outcome: res.outcome,
        wave: res.wave,
        seed: res.seed,
        eventHash: res.eventHash,
        stats: res.stats,
        diagnosis: Diagnostics.analyzeBattle(res, lastBattleSnapshot)
      };

      if (battle.replayMode) {
        battle.active = false;
        battle.replayMode = false;
        showBanner("✅ 回放完毕 · 哈希一致: " + res.eventHash, 2600);
        return;
      }

      if (res.outcome === "defeat") {
        battle.active = false;
        state.hp = 0;
        state.defeated = true;
        state.inBattle = false;
        if (state.defeatSubsidyClaimedWave !== state.wave) {
          state.defeatSubsidyClaimedWave = state.wave;
          meta.vouchers += 8;
          meta.diamonds += 15;
          saveMeta();
        }
        saveRun();
        activeModal = "gameover";
      } else {
        onWaveCleared(res);
      }
    }
  }

  function updateFx(rawDt) {
    for (let i = battle.shockwaves.length - 1; i >= 0; i--) {
      const s = battle.shockwaves[i];
      s.r += (s.maxR - s.r) * Math.min(1, rawDt * 11) + 40 * rawDt;
      s.alpha -= rawDt * 2.4;
      if (s.alpha <= 0 || s.r >= s.maxR) battle.shockwaves.splice(i, 1);
    }
    for (let i = battle.particles.length - 1; i >= 0; i--) {
      const p = battle.particles[i];
      p.x += p.vx * rawDt;
      p.y += p.vy * rawDt;
      p.life -= rawDt;
      if (p.life <= 0) battle.particles.splice(i, 1);
    }
    for (let i = battle.floatTexts.length - 1; i >= 0; i--) {
      const f = battle.floatTexts[i];
      f.y += f.vy * rawDt;
      f.life -= rawDt;
      if (f.life <= 0) battle.floatTexts.splice(i, 1);
    }
  }

  /* ==================== 纯 Canvas 2D 绘制辅助 ==================== */
  function fillRoundRect(x, y, w, h, r, fill, stroke, lineW) {
    const rad = Math.min(r, w * 0.5, h * 0.5);
    ctx.beginPath();
    ctx.moveTo(x + rad, y);
    ctx.arcTo(x + w, y, x + w, y + h, rad);
    ctx.arcTo(x + w, y + h, x, y + h, rad);
    ctx.arcTo(x, y + h, x, y, rad);
    ctx.arcTo(x, y, x + w, y, rad);
    ctx.closePath();
    if (fill) {
      ctx.fillStyle = fill;
      ctx.fill();
    }
    if (stroke) {
      ctx.lineWidth = lineW || 1.2;
      ctx.strokeStyle = stroke;
      ctx.stroke();
    }
  }

  const squashMap = {};
  function triggerDropSquash(itemId) {
    if (!itemId) return;
    squashMap[itemId] = { sy: 0.88, vy: -0.6 };
  }
  function stepSquashMap(dt) {
    const k = 420;
    const c = 2 * 0.55 * Math.sqrt(k);
    const ids = Object.keys(squashMap);
    for (let i = 0; i < ids.length; i++) {
      const s = squashMap[ids[i]];
      s.vy += (-k * (s.sy - 1) - c * s.vy) * dt;
      s.sy = Math.max(0.78, Math.min(1.16, s.sy + s.vy * dt));
      if (Math.abs(s.sy - 1) < 0.004 && Math.abs(s.vy) < 0.01) {
        delete squashMap[ids[i]];
      }
    }
  }

  function drawPolyominoOnCanvas(item, originX, originY, alpha, showCd) {
    const def = WEAPONS_DB[item.type];
    if (!def) return;
    const tier = TIER_VISUAL[item.level] || TIER_VISUAL[1];
    const relCells = GridMath.getRotatedCells(item.type, item.rotation || 0);
    const set = {};
    let minX = Infinity, maxX = -Infinity, maxY = -Infinity;
    for (let i = 0; i < relCells.length; i++) {
      set[relCells[i][0] + "," + relCells[i][1]] = true;
      const lx = originX + relCells[i][1] * gridRect.step;
      const ly = originY + relCells[i][0] * gridRect.step;
      if (lx < minX) minX = lx;
      if (lx + gridRect.cell > maxX) maxX = lx + gridRect.cell;
      if (ly + gridRect.cell > maxY) maxY = ly + gridRect.cell;
    }

    ctx.save();
    ctx.globalAlpha = alpha !== undefined ? alpha : 1;
    const sq = showCd && item.id ? squashMap[item.id] : null;
    if (sq) {
      const ax = (minX + maxX) * 0.5;
      const ay = maxY;
      ctx.translate(ax, ay);
      ctx.scale(1 / sq.sy, sq.sy);
      ctx.translate(-ax, -ay);
    }

    const timers = battle.sim ? battle.sim.state.weaponTimers : {};
    for (let i = 0; i < relCells.length; i++) {
      const dr = relCells[i][0];
      const dc = relCells[i][1];
      const hasR = !!set[dr + "," + (dc + 1)];
      const hasB = !!set[dr + 1 + "," + dc];
      const hasT = !!set[dr - 1 + "," + dc];
      const hasL = !!set[dr + "," + (dc - 1)];

      const cx = originX + dc * gridRect.step;
      const cy = originY + dr * gridRect.step;
      const cw = gridRect.cell + (hasR ? gridRect.gap : 0);
      const ch = gridRect.cell + (hasB ? gridRect.gap : 0);

      const grad = ctx.createLinearGradient(cx, cy, cx, cy + ch);
      grad.addColorStop(0, tier.bgTop);
      grad.addColorStop(1, tier.bgBot);
      fillRoundRect(cx, cy, cw, ch, 5, grad, null);

      if (showCd && battle.active) {
        const pct = Math.min(1, Math.max(0, (timers[item.id] || 0) / def.cooldown));
        const sh = ch * pct;
        ctx.fillStyle = "rgba(74, 111, 165, 0.24)";
        ctx.fillRect(cx, cy + ch - sh, cw, sh);
      }

      ctx.strokeStyle = item.id === selectedItemId ? "#ffffff" : tier.border;
      ctx.lineWidth = 2;
      ctx.beginPath();
      if (!hasT) {
        ctx.moveTo(cx, cy + 1);
        ctx.lineTo(cx + cw, cy + 1);
      }
      if (!hasB) {
        ctx.moveTo(cx, cy + ch - 1);
        ctx.lineTo(cx + cw, cy + ch - 1);
      }
      if (!hasL) {
        ctx.moveTo(cx + 1, cy);
        ctx.lineTo(cx + 1, cy + ch);
      }
      if (!hasR) {
        ctx.moveTo(cx + cw - 1, cy);
        ctx.lineTo(cx + cw - 1, cy + ch);
      }
      ctx.stroke();
    }

    const hub = GridMath.getHubCell(relCells);
    const hx = originX + hub[1] * gridRect.step;
    const hy = originY + hub[0] * gridRect.step;

    DeskArt.drawWeaponIcon(ctx, item.type, hx + gridRect.cell * 0.5, hy + gridRect.cell * 0.46, gridRect.cell * 0.76, item.level);

    fillRoundRect(hx + gridRect.cell - 22, hy + gridRect.cell - 13, 21, 12, 3, "rgba(58,48,38,0.88)", tier.border, 0.8);
    ctx.fillStyle = "#FAF4EA";
    ctx.font = "bold 8.5px sans-serif";
    ctx.fillText(item.level >= 5 ? "MAX" : "Lv" + item.level, hx + gridRect.cell - 11.5, hy + gridRect.cell - 7);

    if (showCd && synergyMap[item.id]) {
      const st = synergyMap[item.id];
      const mark = (st.americanoLinks > 0 ? "⚡" : "") + (st.chargerLinks > 0 ? "🔋" : "");
      if (mark) {
        ctx.font = "9px sans-serif";
        ctx.textAlign = "left";
        ctx.fillText(mark, hx + 2, hy + 7);
      }
    }
    ctx.restore();
  }

  /* ==================== 主画面与弹窗全帧渲染 ==================== */
  function renderFrame() {
    hitZones = [];
    ctx.clearRect(0, 0, W, H);

    // ========== 1. 上半屏 21:9 带鱼屏显示器战场 ==========
    ctx.fillStyle = "#C8B79E";
    ctx.fillRect(0, 0, W, battleBottom);
    ctx.fillStyle = "#2A2724";
    ctx.fillRect(4, hudTop + 24, W - 8, battleBottom - hudTop - 30);
    ctx.fillStyle = "#F4EFE6";
    ctx.fillRect(8, hudTop + 28, W - 16, battleBottom - hudTop - 38);

    ctx.strokeStyle = "rgba(92, 70, 50, 0.10)";
    ctx.lineWidth = 1;
    for (let x = 8; x <= W - 8; x += 34) {
      ctx.beginPath();
      ctx.moveTo(x, hudTop + 28);
      ctx.lineTo(x, battleBottom - 10);
      ctx.stroke();
    }
    for (let y = hudTop + 34; y < battleBottom - 10; y += 28) {
      ctx.beginPath();
      ctx.moveTo(8, y);
      ctx.lineTo(W - 8, y);
      ctx.stroke();
    }

    const activeShield = battle.active && battle.sim ? battle.sim.state.shield : state.shield;
    ctx.fillStyle = "rgba(196, 165, 116, 0.42)";
    ctx.fillRect(8, deskY, W - 16, Math.max(0, battleBottom - 10 - deskY));
    ctx.strokeStyle = activeShield > 0 ? "#6C7A86" : "#457D5B";
    ctx.lineWidth = 2.5;
    ctx.beginPath();
    ctx.moveTo(8, deskY);
    ctx.lineTo(W - 8, deskY);
    ctx.stroke();

    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    const recoils = battle.sim ? battle.sim.state.weaponRecoils : {};
    for (let i = 0; i < state.items.length; i++) {
      const it = state.items[i];
      const def = WEAPONS_DB[it.type];
      if (!def) continue;
      const wp = Sim.getTurretPosition(i, state.items.length);
      const pos = worldToScreen(wp.x, wp.y);
      const ry = (recoils[it.id] || 0) * 4;
      ctx.beginPath();
      ctx.arc(pos.x, pos.y + ry, 10, 0, Math.PI * 2);
      ctx.fillStyle = "#FAF4EA";
      ctx.fill();
      ctx.strokeStyle = "#8C7456";
      ctx.lineWidth = 1.4;
      ctx.stroke();
      DeskArt.drawWeaponIcon(ctx, it.type, pos.x, pos.y + ry, 15, it.level);
    }

    for (let i = 0; i < battle.shockwaves.length; i++) {
      const s = battle.shockwaves[i];
      ctx.save();
      ctx.globalAlpha = Math.max(0, s.alpha);
      ctx.beginPath();
      ctx.arc(s.x, s.y, s.r, 0, Math.PI * 2);
      ctx.strokeStyle = s.color;
      ctx.lineWidth = 2.5;
      ctx.stroke();
      ctx.restore();
    }

    let activeBoss = null;
    if (battle.active && battle.sim) {
      const simEnemies = battle.sim.state.enemies;
      for (let i = 0; i < simEnemies.length; i++) {
        const en = simEnemies[i];
        const p = worldToScreen(en.x, en.y);
        const er = worldScale(en.radius);
        if (en.isBoss) activeBoss = en;
        ctx.beginPath();
        ctx.arc(p.x, p.y, er + 2, 0, Math.PI * 2);
        ctx.fillStyle = en.isBoss ? "rgba(239,68,68,0.28)" : "rgba(15,23,42,0.6)";
        ctx.fill();
        ctx.strokeStyle = en.poisonTimer > 0 ? "#4ade80" : en.isBoss ? "#ef4444" : "rgba(148,163,184,0.4)";
        ctx.lineWidth = 1.4;
        ctx.stroke();
        DeskArt.drawEnemyIcon(ctx, en.type, p.x, p.y, er * 0.95);
        if (!en.isBoss && en.hp < en.maxHp) {
          const bw = er * 1.8;
          ctx.fillStyle = "#2F261E";
          ctx.fillRect(p.x - bw * 0.5, p.y - er - 6, bw, 3);
          ctx.fillStyle = "#f43f5e";
          ctx.fillRect(p.x - bw * 0.5, p.y - er - 6, bw * Math.max(0, en.hp / en.maxHp), 3);
        }
      }

      const simBullets = battle.sim.state.bullets;
      for (let i = 0; i < simBullets.length; i++) {
        const bl = simBullets[i];
        const p = worldToScreen(bl.x, bl.y);
        const br = worldScale(bl.r);
        if (bl.kind === "pan") {
          ctx.font = "19px sans-serif";
          ctx.fillText("🍳", p.x, p.y);
        } else if (bl.kind === "keycap") {
          fillRoundRect(p.x - 8, p.y - 5, 16, 10, 2, "#1e3a8a", bl.color, 1.2);
        } else {
          ctx.beginPath();
          ctx.arc(p.x, p.y, br, 0, Math.PI * 2);
          ctx.fillStyle = bl.color;
          ctx.fill();
        }
      }

      const simBombs = battle.sim.state.bombs;
      for (let i = 0; i < simBombs.length; i++) {
        const b = simBombs[i];
        const sp = worldToScreen(b.startX, b.startY);
        const tp = worldToScreen(b.targetX, b.targetY);
        const bx = sp.x + (tp.x - sp.x) * b.t;
        const by = sp.y + (tp.y - sp.y) * b.t - Math.sin(b.t * Math.PI) * 40;
        ctx.font = "18px sans-serif";
        ctx.fillText("📄", bx, by);
      }
    }

    for (let i = 0; i < battle.particles.length; i++) {
      const p = battle.particles[i];
      ctx.save();
      ctx.globalAlpha = Math.max(0, p.life / p.maxLife);
      ctx.fillStyle = p.color;
      ctx.beginPath();
      ctx.arc(p.x, p.y, 2.3, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();
    }

    // 整备阶段保持干净带鱼屏桌面，零说明书横幅

    for (let i = 0; i < battle.floatTexts.length; i++) {
      const f = battle.floatTexts[i];
      ctx.font = f.big ? "bold 13px sans-serif" : "bold 10.5px sans-serif";
      ctx.fillStyle = f.color;
      ctx.fillText(f.text, f.x, f.y);
    }

    // 顶部 HUD（完全避让微信胶囊安全区）
    const rk = MetaHelper.getCorpRankInfo(meta).current;
    const roleDef = ROLES_DB[state.roleId] || ROLES_DB.coder;
    fillRoundRect(8, hudTop, 74, 22, 11, "#3A3228", "#93c5fd", 1);
    ctx.fillStyle = "#fff";
    ctx.font = "bold 10.5px sans-serif";
    ctx.fillText(state.endlessMode ? "无尽" + state.wave + "波" : "第 " + state.wave + "/10 波", 45, hudTop + 11);

    fillRoundRect(86, hudTop, 68, 22, 11, "#EFE4D0", "#A88B63", 1);
    ctx.fillStyle = "#2F261E";
    ctx.fillText(roleDef.icon + roleDef.name, 120, hudTop + 11);
    addHitZone(86, hudTop, 68, 22, function () {
      activeModal = "role";
    });

    fillRoundRect(158, hudTop, 56, 22, 11, "rgba(15,23,42,0.86)", "#fbbf24", 1);
    ctx.fillStyle = "#fbbf24";
    ctx.fillText("💰" + state.gold, 186, hudTop + 11);

    const rptX = W - 128;
    fillRoundRect(rptX, hudTop, 34, 22, 7, "#FAF4EA", "#A58B68", 1);
    ctx.fillStyle = "#2F261E";
    ctx.fillText("📊", rptX + 17, hudTop + 11);
    addHitZone(rptX, hudTop, 34, 22, function () {
      activeModal = "report";
    });

    const spdX = W - 90;
    fillRoundRect(spdX, hudTop, 36, 22, 7, state.speedMul === 2 ? "#D99B38" : "#FAF4EA", "#A58B68", 1);
    ctx.fillStyle = "#2F261E";
    ctx.fillText(state.speedMul + "x", spdX + 18, hudTop + 11);
    addHitZone(spdX, hudTop, 36, 22, function () {
      state.speedMul = state.speedMul === 1 ? 2 : 1;
      Adapter.MiniSound.playSnap();
    });

    const shrX = W - 50;
    fillRoundRect(shrX, hudTop, 42, 22, 7, "#3E6A50", "#FAF4EA", 1);
    ctx.fillStyle = "#fff";
    ctx.font = "bold 10px sans-serif";
    ctx.fillText("📤炫耀", shrX + 21, hudTop + 11);
    addHitZone(shrX, hudTop, 42, 22, function () {
      const ok = Adapter.shareBattleReport(Math.max(bestWave, state.wave), rk.name, MetaHelper.calcMetaPower(meta));
      if (!ok) showToast("📤 战报已生成：最高坚守第 " + Math.max(bestWave, state.wave) + " 波！");
    });

    fillRoundRect(8, hudTop + 25, 220, 18, 9, "rgba(47,38,30,0.8)", "rgba(148,163,184,0.3)", 1);
    ctx.fillStyle = "#e2e8f0";
    ctx.font = "bold 9.5px sans-serif";
    ctx.fillText(
      rk.icon + rk.name + " · 📄" + meta.vouchers + " · 💎" + meta.diamonds + " · ⚡" + MetaHelper.calcMetaPower(meta),
      118,
      hudTop + 34
    );
    addHitZone(8, hudTop + 25, 220, 18, function () {
      metaTab = "gacha";
      activeModal = "meta";
    });

    if (activeBoss) {
      fillRoundRect(24, hudTop + 46, W - 48, 12, 6, "rgba(15,23,42,0.9)", "#f43f5e", 1);
      fillRoundRect(26, hudTop + 48, Math.max(0, (W - 52) * (activeBoss.hp / activeBoss.maxHp)), 8, 4, "#ef4444", null);
    }

    // 防线 HP 条
    fillRoundRect(8, battleBottom - 22, W - 16, 18, 6, "rgba(47,38,30,0.9)", "rgba(148,163,184,0.35)", 1);
    const barX = 78;
    const barW = W - 140;
    fillRoundRect(barX, battleBottom - 17, barW, 8, 4, "#C5B59B", null);
    fillRoundRect(barX, battleBottom - 17, barW * Math.max(0, state.hp / state.maxHp), 8, 4, "#22c55e", null);
    if (activeShield > 0) {
      fillRoundRect(barX, battleBottom - 17, barW * Math.min(1, activeShield / getMaxShieldCap()), 8, 4, "rgba(56,189,248,0.8)", null);
    }
    ctx.fillStyle = "#e2e8f0";
    ctx.font = "bold 10px sans-serif";
    ctx.fillText("🖥️ " + Math.ceil(state.hp) + "/" + state.maxHp, 43, battleBottom - 13);
    ctx.fillStyle = "#3E6396";
    ctx.fillText("🛡️" + Math.round(activeShield), W - 34, battleBottom - 13);

    // ========== 2. 下半屏 5×5 工位背包与备战商店 ==========
    ctx.fillStyle = "#2F261E";
    ctx.fillRect(0, bpTop, W, bpH);

    const unl = countUnlocked();
    ctx.textAlign = "left";
    ctx.fillStyle = "#cbd5e1";
    ctx.font = "bold 11.5px sans-serif";
    ctx.fillText("🎒 工位 " + unl + "/25", padX, toolbarY + 13);

    if (state.expandTokens > 0 && unl < 25) {
      fillRoundRect(padX + 82, toolbarY + 2, 62, 22, 11, "rgba(202,138,4,0.35)", "#facc15", 1);
      ctx.textAlign = "center";
      ctx.fillStyle = "#fef08a";
      ctx.font = "bold 10px sans-serif";
      ctx.fillText("🧩×" + state.expandTokens, padX + 113, toolbarY + 13);
      addHitZone(padX + 82, toolbarY + 2, 62, 22, function () {
        if (!battle.active && unlockAdjacentCells(1) > 0) {
          state.expandTokens -= 1;
          Adapter.MiniSound.playCoin();
          saveRun();
        }
      });
    }

    const btnHintW = 52;
    const btnExpW = 64;
    const btnMetaW = 80;
    const bxHint = W - padX - btnHintW;
    const bxExp = bxHint - 5 - btnExpW;
    const bxMeta = bxExp - 5 - btnMetaW;

    fillRoundRect(bxMeta, toolbarY + 1, btnMetaW, 24, 7, "#b45309", "#fde047", 1);
    ctx.textAlign = "center";
    ctx.fillStyle = "#fef9c3";
    ctx.font = "bold 10.5px sans-serif";
    ctx.fillText("💼晋升&补给", bxMeta + btnMetaW * 0.5, toolbarY + 13);
    if (hasMetaRedDot()) {
      ctx.beginPath();
      ctx.arc(bxMeta + btnMetaW - 3, toolbarY + 3, 4, 0, Math.PI * 2);
      ctx.fillStyle = "#ef4444";
      ctx.fill();
    }
    addHitZone(bxMeta, toolbarY + 1, btnMetaW, 24, function () {
      metaTab = "talent";
      activeModal = "meta";
    });

    fillRoundRect(bxExp, toolbarY + 1, btnExpW, 24, 7, "#3E6396", "#7dd3fc", 1);
    ctx.fillStyle = "#fff";
    ctx.fillText(unl >= 25 ? "🎁领金币" : "🎁扩容2格", bxExp + btnExpW * 0.5, toolbarY + 13);
    addHitZone(bxExp, toolbarY + 1, btnExpW, 24, function () {
      if (battle.active) return;
      triggerRewardedAd("免费扩容2格工位", function () {
        if (countUnlocked() >= 25) state.gold += 60;
        else unlockAdjacentCells(2);
        Adapter.MiniSound.playCoin();
        saveRun();
        showToast("🎉 激励奖励已到账！");
      });
    });

    fillRoundRect(bxHint, toolbarY + 1, btnHintW, 24, 7, "#6d28d9", "#c4b5fd", 1);
    ctx.fillText("💡理包", bxHint + btnHintW * 0.5, toolbarY + 13);
    addHitZone(bxHint, toolbarY + 1, btnHintW, 24, function () {
      if (battle.active) return;
      const evoPair = GridMath.findEvolutionPair(state.items);
      if (evoPair) {
        const keep = evoPair.baseItem;
        const rem = evoPair.catalystItem;
        state.items = state.items.filter(function (x) {
          return x.id !== rem.id;
        });
        keep.type = evoPair.recipe.result;
        keep.level = Math.max(keep.level, rem.level);
        keep.investedGold = (keep.investedGold || 0) + (rem.investedGold || 0);
        recomputeSynergies();
        saveRun();
        Adapter.vibrateMerge(5);
        Adapter.MiniSound.playMerge(5);
        showToast("理包进阶合成：" + evoPair.recipe.name);
        return;
      }
      const pair = GridMath.findMergePair(state.items);
      if (pair) {
        const keep = pair[0];
        const rem = pair[1];
        state.items = state.items.filter(function (x) {
          return x.id !== rem.id;
        });
        keep.investedGold = (keep.investedGold || 0) + (rem.investedGold || 0);
        performMergeUpgrade(keep);
        return;
      }
      const solved = GridMath.solveSmartLayout(state.unlocked, state.items, state.perks, meta, state.roleId);
      if (solved && solved.layout) {
        state.items = solved.layout;
        recomputeSynergies();
        saveRun();
        Adapter.MiniSound.playCoin();
        showToast("✨ 智能理包完成！羁绊已最大化！");
      } else {
        showToast("✨ 当前工位已是强迫症满分排布！");
      }
    });

    // 5×5 暖橡木软木工位底盘
    fillRoundRect(gridRect.x, gridRect.y, gridRect.size, gridRect.size, 11, "#EFE8DC", "#8A745A", 2);
    for (let r = 0; r < 5; r++) {
      for (let c = 0; c < 5; c++) {
        const cx = gridRect.innerX + c * gridRect.step;
        const cy = gridRect.innerY + r * gridRect.step;
        const isU = state.unlocked[r][c];
        if (isU) {
          fillRoundRect(cx, cy, gridRect.cell, gridRect.cell, 5, "#FAF4EA", "rgba(138,116,90,0.34)", 1);
        } else if (state.expandTokens > 0 && isUnlockCandidate(r, c)) {
          fillRoundRect(cx, cy, gridRect.cell, gridRect.cell, 5, "rgba(201,162,77,0.28)", "#B8862D", 1.2);
          ctx.fillStyle = "#6B491A";
          ctx.font = "bold 12px sans-serif";
          ctx.fillText("+", cx + gridRect.cell * 0.5, cy + gridRect.cell * 0.5);
        } else {
          fillRoundRect(cx, cy, gridRect.cell, gridRect.cell, 5, "#CFC0A8", "rgba(108,86,62,0.32)", 1);
        }
      }
    }

    for (let i = 0; i < state.items.length; i++) {
      const it = state.items[i];
      const isDraggingThis = drag && drag.source === "grid" && drag.item.id === it.id;
      drawPolyominoOnCanvas(
        it,
        gridRect.innerX + it.c * gridRect.step,
        gridRect.innerY + it.r * gridRect.step,
        isDraggingThis ? 0.25 : 1,
        true
      );
    }

    if (drag && drag.outcome && drag.outcome.cells) {
      const mode = drag.outcome.mode;
      const fillC =
        mode === "evolve"
          ? "rgba(244,114,182,0.42)"
          : mode === "merge"
          ? "rgba(250,204,21,0.38)"
          : mode === "place" || mode === "swap"
          ? "rgba(34,197,94,0.32)"
          : "rgba(239,68,68,0.32)";
      const strC =
        mode === "evolve" ? "#C4782A" : mode === "merge" ? "#D99B38" : mode === "place" || mode === "swap" ? "#457D5B" : "#B84A39";
      for (let i = 0; i < drag.outcome.cells.length; i++) {
        const rr = drag.outcome.cells[i][0];
        const cc = drag.outcome.cells[i][1];
        if (rr < 0 || rr >= 5 || cc < 0 || cc >= 5) continue;
        fillRoundRect(gridRect.innerX + cc * gridRect.step, gridRect.innerY + rr * gridRect.step, gridRect.cell, gridRect.cell, 5, fillC, strC, 2);
      }
    }

    // 紧凑单行牛皮纸信息条 & 碎纸回收口
    fillRoundRect(inspRect.x, inspRect.y, inspRect.w, inspRect.h, 7, "#F4EAD6", "#A89070", 1);
    const sel = state.items.find(function (x) {
      return x.id === selectedItemId;
    });
    ctx.textAlign = "left";
    if (!sel) {
      ctx.fillStyle = "#3A3228";
      ctx.font = "bold 10.5px sans-serif";
      ctx.fillText("两件同款叠一起升级 · 轻点旋转", inspRect.x + 8, inspRect.y + inspRect.h * 0.5);
    } else {
      const def = WEAPONS_DB[sel.type];
      const mul = MetaHelper.getEffectiveMetaDamageMul(sel.type, meta);
      const syn = synergyMap[sel.id] || { dmgBonus: 0, speedBonus: 0 };
      const dmgTxt = def.baseDamage > 0
        ? " · 攻" + Math.round(def.baseDamage * TIER_INFO[sel.level].dmgMul * mul * (1 + syn.dmgBonus))
        : "";
      ctx.fillStyle = "#2F261E";
      ctx.font = "bold 10.5px sans-serif";
      ctx.fillText(def.shortName + " Lv" + sel.level + dmgTxt, inspRect.x + 8, inspRect.y + inspRect.h * 0.5);
      if (GridMath.isRotatable(sel.type) && !battle.active) {
        const rbW = 50;
        const rbX = inspRect.x + inspRect.w - rbW - 4;
        fillRoundRect(rbX, inspRect.y + 4, rbW, inspRect.h - 8, 5, "#3A3228", "#5C4632", 1);
        ctx.textAlign = "center";
        ctx.fillStyle = "#FAF4EA";
        ctx.font = "bold 10px sans-serif";
        ctx.fillText("↻旋转", rbX + rbW * 0.5, inspRect.y + inspRect.h * 0.5);
        addHitZone(rbX, inspRect.y + 4, rbW, inspRect.h - 8, function () {
          tryRotateItem(sel);
        });
      }
    }

    const overRec = drag && drag.outcome && drag.outcome.mode === "recycle";
    fillRoundRect(
      recycleRect.x,
      recycleRect.y,
      recycleRect.w,
      recycleRect.h,
      7,
      overRec ? "#EBC9BE" : "#E5D6BE",
      overRec ? "#B54B34" : "#8F775A",
      1.2
    );
    ctx.textAlign = "center";
    ctx.fillStyle = "#3A3228";
    ctx.font = "bold 10px sans-serif";
    ctx.fillText("回收折算", recycleRect.x + recycleRect.w * 0.5, recycleRect.y + recycleRect.h * 0.5);

    // 底部 3 槽位牛皮纸商店
    for (let i = 0; i < 3; i++) {
      const sr = getShopCardRect(i);
      const slot = state.shop[i];
      const def = WEAPONS_DB[slot.type] || WEAPONS_DB.stapler;
      const tier = TIER_VISUAL[slot.level] || TIER_VISUAL[1];
      fillRoundRect(
        sr.x,
        sr.y,
        sr.w,
        sr.h,
        9,
        slot.sold ? "rgba(216,204,186,0.45)" : "#F4EAD6",
        slot.sold ? "#B0A08A" : tier.border,
        1.5
      );
      if (!slot.sold) {
        ctx.textAlign = "left";
        ctx.fillStyle = tier.border;
        ctx.font = "bold 9px sans-serif";
        ctx.fillText("Lv." + slot.level + (GridMath.isRotatable(slot.type) ? " ↻" : ""), sr.x + 6, sr.y + 11);

        DeskArt.drawWeaponIcon(ctx, slot.type, sr.x + sr.w * 0.34, sr.y + 34, 30, slot.level);

        const rc = GridMath.getRotatedCells(slot.type, slot.rotation || 0);
        for (let k = 0; k < rc.length; k++) {
          ctx.fillStyle = "#5C4632";
          ctx.fillRect(sr.x + sr.w * 0.62 + rc[k][1] * 8, sr.y + 23 + rc[k][0] * 8, 6.5, 6.5);
        }

        ctx.textAlign = "left";
        ctx.fillStyle = "#2F261E";
        ctx.font = "bold 9.5px sans-serif";
        ctx.fillText(def.shortName, sr.x + 6, sr.y + sr.h - 10);

        ctx.textAlign = "right";
        ctx.fillStyle = slot.price === 0 ? "#3E6A50" : state.gold >= slot.price ? "#8A5A18" : "#B54B34";
        ctx.fillText(slot.price === 0 ? "免费" : "💰" + slot.price, sr.x + sr.w - 6, sr.y + sr.h - 10);
      } else {
        ctx.textAlign = "center";
        ctx.fillStyle = "#64748b";
        ctx.font = "bold 10.5px sans-serif";
        ctx.fillText("已上阵", sr.x + sr.w * 0.5, sr.y + sr.h * 0.5);
      }
    }

    // 底部主控按钮栏
    const refW = 74;
    const epicW = 90;
    const goW = W - padX * 2 - refW - epicW - 12;
    const refX = padX;
    const epicX = refX + refW + 6;
    const goX = epicX + epicW + 6;

    fillRoundRect(refX, bottomBarY, refW, bottomBarH, 9, "#5E4C3B", "#3A2C1E", 1);
    ctx.textAlign = "center";
    ctx.fillStyle = "#fff";
    ctx.font = "bold 11.5px sans-serif";
    ctx.fillText("🔄 刷新", refX + refW * 0.5, bottomBarY + 15);
    ctx.fillStyle = (state.freeRefreshesLeft || 0) > 0 ? "#4ade80" : "#fbbf24";
    ctx.font = "bold 9.5px sans-serif";
    ctx.fillText(
      (state.freeRefreshesLeft || 0) > 0 ? "免费(" + state.freeRefreshesLeft + ")" : "💰" + getRefreshCost(),
      refX + refW * 0.5,
      bottomBarY + 30
    );
    addHitZone(refX, bottomBarY, refW, bottomBarH, function () {
      if (battle.active) return;
      if ((state.freeRefreshesLeft || 0) > 0) {
        state.freeRefreshesLeft -= 1;
        Adapter.MiniSound.playSnap();
        rollShopSlots(false);
        showToast("🔄 已使用免费刷新特权！");
        return;
      }
      const c = getRefreshCost();
      if (state.gold < c) {
        Adapter.MiniSound.playError();
        showToast("💰 金币不足！");
        return;
      }
      state.gold -= c;
      Adapter.MiniSound.playSnap();
      rollShopSlots(false);
    });

    fillRoundRect(epicX, bottomBarY, epicW, bottomBarH, 9, "#B07D20", "#d8b4fe", 1);
    ctx.fillStyle = "#fff";
    ctx.font = "bold 11.5px sans-serif";
    ctx.fillText("🎬 必出史诗", epicX + epicW * 0.5, bottomBarY + 15);
    ctx.fillStyle = "#e9d5ff";
    ctx.font = "9.5px sans-serif";
    ctx.fillText("0金币领紫装", epicX + epicW * 0.5, bottomBarY + 30);
    addHitZone(epicX, bottomBarY, epicW, bottomBarH, function () {
      if (battle.active) return;
      triggerRewardedAd("必出Lv.4史诗紫神装", function () {
        rollShopSlots(true);
        Adapter.MiniSound.playMerge(4);
        showToast("🟣 第1槽位已刷出0金币史诗神装！");
      });
    });

    fillRoundRect(goX, bottomBarY, goW, bottomBarH, 9, battle.active ? "#3E6396" : "#ea580c", "#fde047", 1.2);
    ctx.fillStyle = "#fff";
    ctx.font = "bold 12.5px sans-serif";
    ctx.fillText(battle.active ? "⚔️ 迎战中(切倍速)" : "⚔️ 开始本波迎战", goX + goW * 0.5, bottomBarY + 15);
    ctx.font = "9.5px sans-serif";
    ctx.fillText("第 " + state.wave + " 波 · " + state.speedMul + "x 倍速", goX + goW * 0.5, bottomBarY + 30);
    addHitZone(goX, bottomBarY, goW, bottomBarH, function () {
      startWave(null);
    });

    ctx.fillStyle = "rgba(148, 163, 184, 0.72)";
    ctx.font = "9px sans-serif";
    ctx.textAlign = "center";
    ctx.fillText("适龄 8+ · 《健康游戏忠告》抵制不良游戏 适度游戏益脑", W * 0.5, H - 6);

    if (drag) {
      drawPolyominoOnCanvas(
        { type: drag.type, level: drag.level, rotation: drag.rotation },
        drag.x - drag.grabOffsetX,
        drag.y - drag.grabOffsetY + drag.liftY,
        0.92,
        false
      );
    }

    if (activeModal) {
      hitZones = [];
      ctx.fillStyle = "rgba(6, 10, 22, 0.84)";
      ctx.fillRect(0, 0, W, H);
      renderActiveModal();
    }

    const now = Date.now();
    if (banner.text && now < banner.until) {
      fillRoundRect(22, battleBottom * 0.45, W - 44, 32, 10, "rgba(47,38,30,0.95)", "#fbbf24", 1.5);
      ctx.textAlign = "center";
      ctx.fillStyle = "#FAF4EA";
      ctx.font = "bold 12px sans-serif";
      ctx.fillText(banner.text, W * 0.5, battleBottom * 0.45 + 16);
    }

    ComplianceGate.drawOverlay(ctx, W, H, {
      x: 8,
      y: Math.max(4, env.safeTop - 22)
    });
    if (toast.text && now < toast.until) {
      fillRoundRect(24, hudTop + 48, W - 48, 28, 14, "rgba(47,38,30,0.95)", "#C9A24D", 1.2);
      ctx.textAlign = "center";
      ctx.fillStyle = "#FAF4EA";
      ctx.font = "bold 10.5px sans-serif";
      ctx.fillText(toast.text, W * 0.5, hudTop + 62);
    }
  }

  function renderActiveModal() {
    const mx = 16;
    const mw = W - 32;

    if (activeModal === "perk") {
      const mh = 310;
      const my = (H - mh) * 0.5;
      fillRoundRect(mx, my, mw, mh, 16, "#F4ECDD", "#9E876B", 1.5);
      ctx.textAlign = "center";
      ctx.fillStyle = "#6B491A";
      ctx.font = "bold 15px sans-serif";
      ctx.fillText("✨ 部门特批 · 肉鸽词条三选一", W * 0.5, my + 26);
      for (let i = 0; i < perkChoices.length; i++) {
        (function (p, idx) {
          const cy = my + 50 + idx * 80;
          fillRoundRect(mx + 12, cy, mw - 24, 70, 10, "#FAF4EA", "#93c5fd", 1);
          ctx.textAlign = "left";
          ctx.font = "24px sans-serif";
          ctx.fillText(p.icon, mx + 24, cy + 36);
          ctx.fillStyle = "#8A5A18";
          ctx.font = "bold 12.5px sans-serif";
          ctx.fillText(p.title, mx + 58, cy + 24);
          ctx.fillStyle = "#4F4033";
          ctx.font = "10.5px sans-serif";
          ctx.fillText(p.desc, mx + 58, cy + 46);
          addHitZone(mx + 12, cy, mw - 24, 70, function () {
            p.apply(state.perks, state);
            activeModal = null;
            recomputeSynergies();
            saveRun();
            Adapter.MiniSound.playMerge(3);
            showToast("✨ 已激活词条：" + p.title);
          });
        })(perkChoices[i], i);
      }
      return;
    }

    if (activeModal === "sim_ad") {
      const mh = 230;
      const my = (H - mh) * 0.5;
      const elapsed = (Date.now() - simAdState.startMs) / 1000;
      const remain = Math.max(0, Math.ceil(3 - elapsed));
      const done = elapsed >= 3;

      fillRoundRect(mx, my, mw, mh, 16, "#F4ECDD", "#fbbf24", 1.5);
      ctx.textAlign = "center";
      ctx.fillStyle = "#8A5A18";
      ctx.font = "bold 13px sans-serif";
      ctx.fillText("📺 职场赞助商激励视频（虚构赞助）", W * 0.5, my + 26);
      ctx.font = "36px sans-serif";
      ctx.fillText("☕", W * 0.5, my + 74);
      ctx.fillStyle = "#3D3127";
      ctx.font = "bold 12px sans-serif";
      ctx.fillText("奖励：" + simAdState.title, W * 0.5, my + 114);

      fillRoundRect(mx + 20, my + 132, mw - 40, 8, 4, "#D6C6AC", null);
      fillRoundRect(mx + 20, my + 132, (mw - 40) * Math.min(1, elapsed / 3), 8, 4, "#457D5B", null);

      const btnY = my + 154;
      fillRoundRect(mx + 20, btnY, mw - 40, 38, 9, done ? "#16a34a" : "#334155", "#86efac", 1);
      ctx.fillStyle = "#fff";
      ctx.font = "bold 12.5px sans-serif";
      ctx.fillText(done ? "🎁 播放完成 · 点击立即领奖" : "⏳ 赞助短片播放中 (" + remain + "s)...", W * 0.5, btnY + 19);
      if (done) {
        addHitZone(mx + 20, btnY, mw - 40, 38, function () {
          const cb = simAdState.onReward;
          activeModal = null;
          battle.paused = false;
          if (cb) cb();
        });
      }
      ctx.fillStyle = "#6B5A49";
      ctx.font = "11px sans-serif";
      ctx.fillText("关闭放弃", W * 0.5, my + 210);
      addHitZone(W * 0.5 - 40, my + 198, 80, 24, function () {
        const cb = simAdState.onCancel;
        activeModal = null;
        battle.paused = false;
        if (cb) cb();
      });
      return;
    }

    if (activeModal === "role") {
      const mh = 420;
      const my = hudTop + (H - hudTop - mh) * 0.5;
      fillRoundRect(mx, my, mw, mh, 16, "#F4ECDD", "#9E876B", 1.5);
      ctx.textAlign = "left";
      ctx.fillStyle = "#2F261E";
      ctx.font = "bold 14px sans-serif";
      ctx.fillText("💼 选择打工人职位套装", mx + 12, my + 24);
      fillRoundRect(mx + mw - 34, my + 8, 26, 24, 6, "#E2D4BC", "#9E876B", 1);
      ctx.textAlign = "center";
      ctx.fillText("✕", mx + mw - 21, my + 20);
      addHitZone(mx + mw - 38, my + 6, 32, 28, function () { activeModal = null; });

      for (let i = 0; i < ROLES_ORDER.length; i++) {
        (function (roleId, idx) {
          const rDef = ROLES_DB[roleId];
          const ry = my + 48 + idx * 70;
          const isCur = state.roleId === roleId;
          fillRoundRect(mx + 12, ry, mw - 24, 62, 9, isCur ? "#F6E6C4" : "#FAF4EA", isCur ? "#B07D20" : "#B8A58A", 1.2);
          ctx.textAlign = "left";
          ctx.fillStyle = "#7A5218";
          ctx.font = "bold 12px sans-serif";
          ctx.fillText(rDef.icon + " " + rDef.name + " · " + rDef.passiveName, mx + 20, ry + 20);
          ctx.fillStyle = "#4F4033";
          ctx.font = "9.5px sans-serif";
          ctx.fillText(rDef.passiveDesc.slice(0, 28), mx + 20, ry + 42);
          addHitZone(mx + 12, ry, mw - 24, 62, function () {
            if (battle.active) return;
            state = createNewRunState(roleId);
            recomputeSynergies();
            saveRun();
            activeModal = null;
            showToast("💼 已切换职位：【" + rDef.name + "】");
          });
        })(ROLES_ORDER[i], i);
      }
      return;
    }

    if (activeModal === "report") {
      const mh = 390;
      const my = hudTop + (H - hudTop - mh) * 0.5;
      fillRoundRect(mx, my, mw, mh, 16, "#F4ECDD", "#9E876B", 1.5);
      ctx.textAlign = "left";
      ctx.fillStyle = "#2F261E";
      ctx.font = "bold 14px sans-serif";
      ctx.fillText("本波战报与看回放", mx + 12, my + 24);
      fillRoundRect(mx + mw - 34, my + 8, 26, 24, 6, "#E2D4BC", "#9E876B", 1);
      ctx.textAlign = "center";
      ctx.fillText("✕", mx + mw - 21, my + 20);
      addHitZone(mx + mw - 38, my + 6, 32, 28, function () { activeModal = null; });

      if (!lastBattleReport) {
        ctx.fillStyle = "#6B5A49";
        ctx.font = "12px sans-serif";
        ctx.fillText("暂无战斗记录，先开战打一波吧！", W * 0.5, my + 160);
        return;
      }

      const r = lastBattleReport;
      fillRoundRect(mx + 12, my + 44, mw - 24, 68, 8, "#FAF4EA", "#A58B68", 1);
      ctx.textAlign = "left";
      ctx.fillStyle = "#2F261E";
      ctx.font = "10.5px sans-serif";
      const txt = r.diagnosis.summaryText || "";
      ctx.fillText("🩺 " + txt.slice(0, 26), mx + 20, my + 66);
      if (txt.length > 26) ctx.fillText(txt.slice(26, 54), mx + 20, my + 86);
      ctx.fillStyle = "#6B5A49";
      ctx.font = "9.5px sans-serif";
      ctx.fillText("记录号: " + r.eventHash + " · 种子: " + r.seed, mx + 20, my + 104);

      const bp = r.diagnosis.breakdownPct;
      ctx.fillStyle = "#7A5218";
      ctx.font = "bold 10.5px sans-serif";
      ctx.fillText("单体 " + bp.single + "% · AOE " + bp.aoe + "% · 毒伤 " + bp.dot + "% · 控制 " + bp.control + "%", mx + 14, my + 132);

      const list = (r.diagnosis.itemStatsList || []).slice(0, 5);
      for (let i = 0; i < list.length; i++) {
        const it = list[i];
        const ry = my + 148 + i * 34;
        fillRoundRect(mx + 12, ry, mw - 24, 28, 6, "#FAF4EA", "rgba(110,93,76,0.28)", 1);
        ctx.textAlign = "left";
        ctx.fillStyle = "#2F261E";
        ctx.font = "10.5px sans-serif";
        ctx.fillText(it.emoji + " " + it.name + " Lv." + it.level, mx + 20, ry + 14);
        ctx.textAlign = "right";
        ctx.fillStyle = "#2F6E4C";
        ctx.fillText(it.total + " 伤 (" + it.pct + "%)", mx + mw - 20, ry + 14);
      }

      fillRoundRect(mx + 16, my + mh - 48, mw - 32, 36, 9, "#3E6396", "#7dd3fc", 1);
      ctx.textAlign = "center";
      ctx.fillStyle = "#fff";
      ctx.font = "bold 12px sans-serif";
      ctx.fillText("▶️ 使用同种子回放本波战斗", W * 0.5, my + mh - 30);
      addHitZone(mx + 16, my + mh - 48, mw - 32, 36, function () {
        if (!lastBattleSnapshot || battle.active) return;
        activeModal = null;
        startWave(lastBattleSnapshot);
      });
      return;
    }

    if (activeModal === "meta") {
      const mh = Math.min(H - hudTop - 16, 510);
      const my = hudTop + (H - hudTop - mh) * 0.5;
      fillRoundRect(mx, my, mw, mh, 16, "#F4ECDD", "#B07D20", 1.5);

      ctx.textAlign = "left";
      ctx.fillStyle = "#2F261E";
      ctx.font = "bold 14px sans-serif";
      ctx.fillText("💼 职级晋升 & 茶水间补给 (上限+45%)", mx + 12, my + 22);

      fillRoundRect(mx + mw - 34, my + 8, 26, 24, 6, "#E2D4BC", "#9E876B", 1);
      ctx.textAlign = "center";
      ctx.fillStyle = "#2F261E";
      ctx.fillText("✕", mx + mw - 21, my + 20);
      addHitZone(mx + mw - 38, my + 6, 32, 28, function () {
        activeModal = null;
      });

      fillRoundRect(mx + 12, my + 36, mw - 24, 24, 7, "#E8DAC1", "rgba(148,163,184,0.3)", 1);
      ctx.fillStyle = "#8A5A18";
      ctx.font = "bold 10.5px sans-serif";
      ctx.fillText(
        "📄期权券: " + meta.vouchers + "   💎摸鱼钻: " + meta.diamonds + "   ⚡战力: " + MetaHelper.calcMetaPower(meta),
        W * 0.5,
        my + 48
      );

      const tabW = (mw - 28) * 0.5;
      fillRoundRect(mx + 12, my + 66, tabW, 28, 7, metaTab === "talent" ? "#4A6FA5" : "#E2D4BC", null);
      fillRoundRect(mx + 16 + tabW, my + 66, tabW, 28, 7, metaTab === "gacha" ? "#B07D20" : "#E2D4BC", null);
      ctx.fillStyle = "#2F261E";
      ctx.font = "bold 11.5px sans-serif";
      ctx.fillText("💼 职级晋升天赋", mx + 12 + tabW * 0.5, my + 80);
      ctx.fillText("📦 茶水间补给", mx + 16 + tabW * 1.5, my + 80);
      addHitZone(mx + 12, my + 66, tabW, 28, function () { metaTab = "talent"; });
      addHitZone(mx + 16 + tabW, my + 66, tabW, 28, function () { metaTab = "gacha"; });

      if (metaTab === "talent") {
        const rkInfo = MetaHelper.getCorpRankInfo(meta);
        fillRoundRect(mx + 12, my + 100, mw - 24, 44, 8, "#F6E6C4", "#facc15", 1);
        ctx.fillStyle = "#6B491A";
        ctx.font = "bold 10.5px sans-serif";
        ctx.fillText("职级：🌱实习生 → 💼专员 → 🎖️专家 → 👑总监 → 🐉合伙人", W * 0.5, my + 114);
        ctx.fillStyle = "#355887";
        ctx.font = "10px sans-serif";
        ctx.fillText(
          "当前【" + rkInfo.current.icon + rkInfo.current.name + " · 伤害+" + Math.round(rkInfo.globalDmgBonus * 100) + "%】",
          W * 0.5,
          my + 132
        );

        const rowH = Math.floor((mh - 156) / 6) - 3;
        for (let i = 0; i < TALENTS_DB.length; i++) {
          (function (t, idx) {
            const ry = my + 150 + idx * (rowH + 3);
            const lv = meta.talents[t.id] || 0;
            const isMax = lv >= t.maxLv;
            const cost = isMax ? 0 : t.costs[lv];
            const can = !isMax && meta.vouchers >= cost;

            fillRoundRect(mx + 12, ry, mw - 24, rowH, 8, "#FAF4EA", "rgba(110,93,76,0.30)", 1);
            ctx.textAlign = "left";
            ctx.font = "16px sans-serif";
            ctx.fillText(t.icon, mx + 20, ry + rowH * 0.5);
            ctx.fillStyle = "#2F261E";
            ctx.font = "bold 11px sans-serif";
            ctx.fillText(t.name + " Lv." + lv + "/" + t.maxLv, mx + 42, ry + rowH * 0.36);
            ctx.fillStyle = "#2F6E4C";
            ctx.font = "9.5px sans-serif";
            ctx.fillText(t.shortEffect(isMax ? lv : lv + 1), mx + 42, ry + rowH * 0.72);

            const bx = mx + mw - 84;
            fillRoundRect(bx, ry + 6, 66, rowH - 12, 6, can ? "#d97706" : "#334155", can ? "#fde047" : null, 1);
            ctx.textAlign = "center";
            ctx.fillStyle = can ? "#fff" : "#6B5A49";
            ctx.font = "bold 10px sans-serif";
            ctx.fillText(isMax ? "已满级" : "📄" + cost, bx + 33, ry + rowH * 0.5);
            if (can) {
              addHitZone(bx, ry + 4, 66, rowH - 8, function () {
                meta.vouchers -= cost;
                meta.talents[t.id] = lv + 1;
                if (t.id === "init_gold") state.gold += 6;
                if (t.id === "max_shield") { state.maxHp += 6; state.hp += 6; }
                if (t.id === "free_refresh") state.freeRefreshesLeft = Math.min(3, (state.freeRefreshesLeft || 0) + 1);
                saveMeta();
                recomputeSynergies();
                saveRun();
                Adapter.vibrateShort("medium");
                Adapter.MiniSound.playMerge(3);
                showToast("✨ 已升级【" + t.name + "】！");
              });
            }
          })(TALENTS_DB[i], i);
        }
      } else {
        fillRoundRect(mx + 12, my + 100, mw - 24, 96, 10, "#F3E5CE", "#c084fc", 1.2);
        ctx.textAlign = "center";
        ctx.fillStyle = "#6B491A";
        ctx.font = "bold 10.5px sans-serif";
        ctx.fillText(
          gachaDrops.length
            ? "📦 获得：" + gachaDrops.slice(0, 4).join(" ") + (gachaDrops.length > 4 ? " 等10份" : "")
            : "📦 补给说明：普通50% · 精良30% · 稀有15% · 传说5%",
          W * 0.5,
          my + 116
        );
        ctx.fillStyle = "#4F4033";
        ctx.font = "9px sans-serif";
        ctx.fillText("8+ 适龄提示：无充值入口 · 局外总增伤封顶 +45%", W * 0.5, my + 132);

        const bw = (mw - 38) / 3;
        const by = my + 144;
        fillRoundRect(mx + 16, by, bw, 44, 7, "#3E6396", "#7dd3fc", 1);
        ctx.fillStyle = "#fff";
        ctx.font = "bold 10.5px sans-serif";
        ctx.fillText("免费领1份", mx + 16 + bw * 0.5, by + 16);
        ctx.font = "9px sans-serif";
        ctx.fillText("看视频领碎片", mx + 16 + bw * 0.5, by + 32);
        addHitZone(mx + 16, by, bw, 44, function () {
          triggerRewardedAd("茶水间免费领补给", function () {
            doGachaPull(1);
            activeModal = "meta";
            metaTab = "gacha";
          });
        });

        fillRoundRect(mx + 21 + bw, by, bw, 44, 7, "#3E6A50", "#A8CBB4", 1);
        ctx.font = "bold 10.5px sans-serif";
        ctx.fillText("领1份补给", mx + 21 + bw * 1.5, by + 16);
        ctx.font = "9.5px sans-serif";
        ctx.fillText("钻 60", mx + 21 + bw * 1.5, by + 32);
        addHitZone(mx + 21 + bw, by, bw, 44, function () {
          if (meta.diamonds < 60) { showToast("钻石不足 60"); return; }
          meta.diamonds -= 60;
          doGachaPull(1);
        });

        fillRoundRect(mx + 26 + bw * 2, by, bw, 44, 7, "#ea580c", "#fde047", 1.2);
        ctx.font = "bold 10.5px sans-serif";
        ctx.fillText("批量领10份", mx + 26 + bw * 2.5, by + 16);
        ctx.font = "9px sans-serif";
        ctx.fillText("钻 540 九折", mx + 26 + bw * 2.5, by + 32);
        addHitZone(mx + 26 + bw * 2, by, bw, 44, function () {
          if (meta.diamonds < 540) { showToast("钻石不足 540"); return; }
          meta.diamonds -= 540;
          doGachaPull(10);
        });

        fillRoundRect(mx + 12, my + 202, mw - 24, 26, 7, "#16a34a", "#86efac", 1);
        ctx.fillStyle = "#fff";
        ctx.font = "bold 11px sans-serif";
        ctx.fillText("✨ 点击一键升阶全部集齐碎片的神装", W * 0.5, my + 215);
        addHitZone(mx + 12, my + 202, mw - 24, 26, function () {
          let cnt = 0;
          for (let k = 0; k < SHOP_POOL_ORDER.length; k++) {
            const wId = SHOP_POOL_ORDER[k];
            while (
              MetaHelper.getWeaponMetaStar(wId, meta) < MAX_WEAPON_STAR &&
              (meta.weaponShards[wId] || 0) >= MetaHelper.getShardCostForNextStar(MetaHelper.getWeaponMetaStar(wId, meta))
            ) {
              meta.weaponShards[wId] -= MetaHelper.getShardCostForNextStar(MetaHelper.getWeaponMetaStar(wId, meta));
              meta.weaponStars[wId] = MetaHelper.getWeaponMetaStar(wId, meta) + 1;
              cnt++;
            }
          }
          if (cnt > 0) {
            saveMeta();
            recomputeSynergies();
            Adapter.vibrateShort("heavy");
            Adapter.MiniSound.playMerge(4);
            showToast("🌟 成功升阶 " + cnt + " 次专精！（上限+" + Math.round((META_MAX_DAMAGE_MUL - 1) * 100) + "%）");
          } else {
            showToast("💡 碎片暂未满额，快领补给收集碎片吧！");
          }
        });

        const cw = (mw - 30) * 0.5;
        const ch = 44;
        for (let i = 0; i < Math.min(8, SHOP_POOL_ORDER.length); i++) {
          const wId = SHOP_POOL_ORDER[i];
          const def = WEAPONS_DB[wId];
          const st = MetaHelper.getWeaponMetaStar(wId, meta);
          const sh = meta.weaponShards[wId] || 0;
          const need = MetaHelper.getShardCostForNextStar(st);
          const col = i % 2;
          const row = Math.floor(i / 2);
          const cx = mx + 12 + col * (cw + 6);
          const cy = my + 236 + row * (ch + 5);
          fillRoundRect(cx, cy, cw, ch, 7, "#FAF4EA", sh >= need && st < MAX_WEAPON_STAR ? "#457D5B" : "rgba(110,93,76,0.28)", 1);
          ctx.textAlign = "left";
          ctx.fillStyle = "#2F261E";
          ctx.font = "bold 10.5px sans-serif";
          ctx.fillText(def.emoji + def.shortName + " ★" + st, cx + 6, cy + ch * 0.35);
          ctx.fillStyle = "#3E6396";
          ctx.font = "9.5px sans-serif";
          ctx.fillText(st >= MAX_WEAPON_STAR ? "MAX" : "碎片 " + sh + "/" + need, cx + 6, cy + ch * 0.73);
        }
      }
      return;
    }

    if (activeModal === "gameover") {
      const mh = 290;
      const my = (H - mh) * 0.5;
      const remainRevives = Math.max(0, MAX_REVIVES_PER_RUN - (state.revivesUsed || 0));
      fillRoundRect(mx, my, mw, mh, 16, "#F4ECDD", "#ef4444", 1.5);
      ctx.textAlign = "center";
      ctx.fillStyle = "#fca5a5";
      ctx.font = "bold 15px sans-serif";
      ctx.fillText("🚨 工位防线失守（第 " + state.wave + " 波）", W * 0.5, my + 28);
      ctx.fillStyle = "#7A5218";
      ctx.font = "10.5px sans-serif";
      ctx.fillText("🎁 本局补贴：📄+8 · 💎+15" + (lastBattleReport ? " · 点击可查战后诊断" : ""), W * 0.5, my + 52);

      fillRoundRect(mx + 18, my + 68, mw - 36, 36, 9, "#EFE4D0", "#4A6FA5", 1);
      ctx.fillStyle = "#355887";
      ctx.font = "bold 11.5px sans-serif";
      ctx.fillText("📊 查看战后诊断与同种子回放", W * 0.5, my + 86);
      addHitZone(mx + 18, my + 68, mw - 36, 36, function () {
        activeModal = "report";
      });

      fillRoundRect(
        mx + 18,
        my + 112,
        mw - 36,
        42,
        9,
        remainRevives > 0 ? "#ea580c" : "#334155",
        remainRevives > 0 ? "#fde047" : "#475569",
        1.2
      );
      ctx.fillStyle = remainRevives > 0 ? "#fff" : "#6B5A49";
      ctx.font = "bold 12px sans-serif";
      ctx.fillText(
        remainRevives > 0 ? "⚡ 满血复活清怪 (剩余 " + remainRevives + "/" + MAX_REVIVES_PER_RUN + " 次)" : "🚫 本局复活次数已用尽",
        W * 0.5,
        my + 133
      );
      if (remainRevives > 0) {
        addHitZone(mx + 18, my + 112, mw - 36, 42, function () {
          if ((state.revivesUsed || 0) >= MAX_REVIVES_PER_RUN) return;
          triggerRewardedAd("满血复活并全屏清怪", function () {
            state.revivesUsed = (state.revivesUsed || 0) + 1;
            state.defeated = false;
            state.inBattle = true;
            state.hp = state.maxHp;
            state.shield = Math.round(state.maxHp * 0.6);
            if (!battle.sim) {
              const snap = buildBattleSnapshot(state.activeBattleSeed || Date.now());
              battle.sim = Sim.createBattleSim(snap, { recordEvents: true });
              battle.processedEventCount = 0;
            }
            const simSt = battle.sim.state;
            simSt.finished = false;
            simSt.outcome = "running";
            simSt.hp = state.maxHp;
            simSt.shield = state.shield;
            simSt.enemies = simSt.enemies.filter(function (e) {
              if (e.isBoss) {
                e.hp = Math.max(1, Math.round(e.hp * 0.65));
                return true;
              }
              return false;
            });
            battle.active = true;
            saveRun();
            showBanner("⚡ 满血复活！全屏小怪已清空！", 2000);
          });
        });
      }

      fillRoundRect(mx + 18, my + 164, mw - 36, 38, 9, "#6d28d9", "#c4b5fd", 1);
      ctx.fillStyle = "#fff";
      ctx.fillText("💼 去职级晋升 & 领补给强化", W * 0.5, my + 183);
      addHitZone(mx + 18, my + 164, mw - 36, 38, function () {
        state = createNewRunState(state.roleId || "coder");
        recomputeSynergies();
        saveRun();
        metaTab = "talent";
        activeModal = "meta";
      });

      fillRoundRect(mx + 18, my + 212, mw - 36, 36, 9, "#E2D4BC", "#9E876B", 1);
      ctx.fillText("🔄 重新开局挑战", W * 0.5, my + 230);
      addHitZone(mx + 18, my + 212, mw - 36, 36, function () {
        state = createNewRunState(state.roleId || "coder");
        recomputeSynergies();
        saveRun();
        activeModal = null;
      });
      return;
    }

    if (activeModal === "victory") {
      const mh = 256;
      const my = (H - mh) * 0.5;
      fillRoundRect(mx, my, mw, mh, 16, "#F4ECDD", "#fde047", 1.5);
      ctx.textAlign = "center";
      ctx.fillStyle = "#8A5A18";
      ctx.font = "bold 16px sans-serif";
      ctx.fillText("🏆 准点下班传奇！击退第 10 波需求王！", W * 0.5, my + 30);
      ctx.fillStyle = "#3E6396";
      ctx.font = "bold 11.5px sans-serif";
      ctx.fillText("🎊 章节大奖：📄期权券 +" + lastClearDrop.vouchers + " · 💎钻石 +" + lastClearDrop.diamonds, W * 0.5, my + 56);

      fillRoundRect(mx + 18, my + 78, mw - 36, 42, 9, "#ea580c", "#fde047", 1.2);
      ctx.fillStyle = "#fff";
      ctx.font = "bold 12.5px sans-serif";
      ctx.fillText("🔥 进入无尽加班模式（第 11 波+）", W * 0.5, my + 99);
      addHitZone(mx + 18, my + 78, mw - 36, 42, function () {
        state.endlessMode = true;
        state.wave = 11;
        state.gold += 50;
        rollShopSlots(false);
        saveRun();
        activeModal = null;
      });

      fillRoundRect(mx + 18, my + 130, mw - 36, 38, 9, "#B07D20", "#8A5A18", 1);
      ctx.fillText("📦 去茶水间批量领补给升阶装备", W * 0.5, my + 149);
      addHitZone(mx + 18, my + 130, mw - 36, 38, function () {
        state.endlessMode = true;
        state.wave = 11;
        rollShopSlots(false);
        saveRun();
        metaTab = "gacha";
        activeModal = "meta";
      });

      fillRoundRect(mx + 18, my + 178, mw - 36, 36, 9, "#3E6A50", "#FAF4EA", 1);
      ctx.fillText("📤 微信分享准点下班战报", W * 0.5, my + 196);
      addHitZone(mx + 18, my + 178, mw - 36, 36, function () {
        const rk = MetaHelper.getCorpRankInfo(meta).current;
        Adapter.shareBattleReport(bestWave, rk.name, MetaHelper.calcMetaPower(meta));
      });
    }
  }

  function doGachaPull(count) {
    gachaDrops = [];
    for (let i = 0; i < count; i++) {
      const wId = pickWeightedType("gachaWeight");
      const isJackpot = (i < 2 && count >= 10) || Math.random() < 0.22;
      const n = isJackpot ? 6 + Math.floor(Math.random() * 3) : 3 + Math.floor(Math.random() * 3);
      meta.weaponShards[wId] = (meta.weaponShards[wId] || 0) + n;
      gachaDrops.push(WEAPONS_DB[wId].emoji + "×" + n);
    }
    saveMeta();
    Adapter.vibrateShort("medium");
    Adapter.MiniSound.playMerge(count >= 10 ? 5 : 3);
    showToast(count >= 10 ? "📦 批量补给大丰收！快点击一键升阶！" : "📦 获得装备碎片 " + gachaDrops[0]);
  }

  /* ==================== 主循环启动 ==================== */
  ComplianceGate.initSidebarAndComplianceOverlay({
    gameId: "gongwei_backpack",
    gameTitle: "工位背包保卫战",
    onClaimSidebarGift: function () {
      meta.diamonds = (meta.diamonds || 0) + 60;
      meta.vouchers = (meta.vouchers || 0) + 10;
      saveMeta();
      showToast("🎁 侧边栏礼：摸鱼钻 +60 · 期权券 +10", 2400);
    }
  });
  let lastMs = Date.now();
  function loop() {
    const now = Date.now();
    const dt = Math.min(0.08, Math.max(0.001, (now - lastMs) / 1000));
    lastMs = now;
    updateBattle(dt);
    updateFx(dt);
    stepSquashMap(dt);
    renderFrame();
    raf(loop);
  }

  raf(loop);
}

module.exports = { boot: boot };
