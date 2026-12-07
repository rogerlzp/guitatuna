"use strict";

/**
 * 06 工位背包保卫战 — 微信/抖音小游戏纯 Canvas 2D 原生渲染主引擎
 * 零 DOM 依赖：上半屏实时弹幕割草战场 + 下半屏 5×5 异形多联骨牌拖拽收纳 + 商店 + 局外职级晋升与盲盒抽卡
 */

const Adapter = require("./wx-adapter.js");
const Config = require("./weapons.js");

const {
  WEAPONS_ORDER,
  WEAPONS_DB,
  TIER_INFO,
  ENEMIES_DB,
  PERKS_DB,
  CORP_RANKS,
  TALENTS_DB,
  MetaHelper,
  GridMath
} = Config;

const SAVE_KEY = "wx_im9_06_run_v2";
const META_KEY = "wx_im9_06_meta_v2";
const BEST_KEY = "wx_im9_06_best_v2";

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

  /* ==================== 布局几何分区计算 ==================== */
  const battleBottom = Math.floor(H * 0.41);
  const deskY = battleBottom - 26;
  const bpTop = battleBottom;
  const bpH = H - bpTop;

  const padX = 10;
  const toolbarY = bpTop + 6;
  const toolbarH = 26;

  const bottomBarH = 42;
  const bottomBarY = H - bottomBarH - 8;

  const shopH = 68;
  const shopY = bottomBarY - shopH - 6;

  const workTop = toolbarY + toolbarH + 6;
  const workAvailH = Math.max(140, shopY - workTop - 6);
  const sidePanelW = 98;
  const gridOuterSize = Math.floor(Math.min(workAvailH, W - padX * 2 - sidePanelW - 8, 236));
  const gridX = padX;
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

  const sideX = gridX + gridOuterSize + 8;
  const sideW = W - sideX - padX;
  const recycleH = 52;
  const inspRect = { x: sideX, y: gridY, w: sideW, h: gridOuterSize - recycleH - 6 };
  const recycleRect = { x: sideX, y: gridY + gridOuterSize - recycleH, w: sideW, h: recycleH };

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

  function createNewRunState() {
    const initGoldBonus = (meta.talents.init_gold || 0) * 30;
    const hpBonus = (meta.talents.max_shield || 0) * 15;
    return {
      wave: 1,
      endlessMode: false,
      gold: 42 + initGoldBonus,
      hp: 100 + hpBonus,
      maxHp: 100 + hpBonus,
      shield: 0,
      speedMul: 1,
      expandTokens: 0,
      freeRefreshesLeft: meta.talents.free_refresh || 0,
      unlocked: createInitialUnlocked(),
      items: [
        { id: genId(), type: "americano", level: 1, r: 2, c: 1, rotation: 0, investedGold: 10 },
        { id: genId(), type: "keyboard", level: 1, r: 2, c: 2, rotation: 0, investedGold: 16 }
      ],
      shop: [
        { type: "americano", level: 1, price: 10, rotation: 0, sold: false },
        { type: "cactus", level: 1, price: 11, rotation: 0, sold: false },
        { type: "charger", level: 1, price: 15, rotation: 0, sold: false }
      ],
      perks: {}
    };
  }

  let state = createNewRunState();
  const savedRun = Adapter.getStorage(SAVE_KEY, null);
  if (savedRun && Array.isArray(savedRun.unlocked) && Array.isArray(savedRun.items)) {
    state = Object.assign(state, savedRun);
    const minMaxHp = 100 + (meta.talents.max_shield || 0) * 15;
    state.maxHp = Math.max(minMaxHp, state.maxHp || 100);
    state.hp = Math.max(1, Math.min(state.maxHp, state.hp || state.maxHp));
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

  /* ==================== 局内交互与战斗运行态 ==================== */
  let selectedItemId = null;
  let synergyMap = GridMath.computeSynergies(state.items, state.perks, meta);
  let toast = { text: "", until: 0 };
  let banner = { text: "", until: 0 };
  let hintState = { ids: [], layout: null, expiresAt: 0 };

  // 模态框状态: null | "perk" | "meta" | "sim_ad" | "gameover" | "victory"
  let activeModal = null;
  let metaTab = "talent"; // "talent" | "gacha"
  let gachaDrops = [];
  let perkChoices = [];
  let simAdState = { title: "", startMs: 0, onReward: null, onCancel: null };
  let lastClearDrop = { vouchers: 0, diamonds: 0 };

  // 帧级可点击热区表
  let hitZones = [];
  function addHitZone(x, y, w, h, onClick) {
    hitZones.push({ x: x, y: y, w: w, h: h, onClick: onClick });
  }

  let drag = null; // 当前拖拽上下文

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

  function showToast(msg, ms) {
    toast = { text: msg, until: Date.now() + (ms || 2000) };
  }

  function showBanner(msg, ms) {
    banner = { text: msg, until: Date.now() + (ms || 2000) };
  }

  function recomputeSynergies() {
    synergyMap = GridMath.computeSynergies(state.items, state.perks, meta);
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
    return Math.round(state.maxHp * (1.25 + (meta.talents.max_shield || 0) * 0.35));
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
    for (let i = 0; i < WEAPONS_ORDER.length; i++) {
      const wId = WEAPONS_ORDER[i];
      const st = MetaHelper.getWeaponMetaStar(wId, meta);
      if (st < 10 && (meta.weaponShards[wId] || 0) >= MetaHelper.getShardCostForNextStar(st)) {
        return true;
      }
    }
    return false;
  }

  function rollShopSlots(forceEpicFree) {
    const slots = [];
    for (let i = 0; i < 3; i++) {
      let type = WEAPONS_ORDER[Math.floor(Math.random() * WEAPONS_ORDER.length)];
      if (forceEpicFree && i === 0) {
        const pool = ["keyboard", "pan", "headphones", "printer", "americano", "cactus"];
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
    const jumpRate = (meta.talents.lucky_merge || 0) * 0.1;
    let jumped = false;
    if (target.level <= 3 && jumpRate > 0 && Math.random() < jumpRate) {
      target.level = Math.min(5, target.level + 2);
      jumped = true;
    } else {
      target.level = Math.min(5, target.level + 1);
    }
    Adapter.vibrateMerge(target.level);
    Adapter.MiniSound.playMerge(target.level);
    spawnParticles(W * 0.5, deskY - 40, TIER_INFO[target.level].border, 20);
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

  /* ==================== 触屏交互绑定（拖拽收纳 / 点击旋转 / 按钮热区） ==================== */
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

      // 检测是否按在 5×5 工位网格内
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

      // 检测是否按在底部 3 槽位商店卡片上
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
              grabOffsetX: (bounds.cols * gridRect.step) * 0.5,
              grabOffsetY: (bounds.rows * gridRect.step) * 0.5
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
        } else {
          d.item.r = out.anchorR;
          d.item.c = out.anchorC;
          d.item.rotation = d.rotation;
          selectedItemId = d.item.id;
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
        Adapter.vibrateShort("light");
        Adapter.MiniSound.playSnap();
        recomputeSynergies();
        saveRun();
        return;
      }

      Adapter.MiniSound.playError();
    },

    onTap: function (x, y) {
      // 1) 优先匹配按钮热区（倒序匹配最上层 UI / 弹窗）
      for (let i = hitZones.length - 1; i >= 0; i--) {
        const hz = hitZones[i];
        if (x >= hz.x && x <= hz.x + hz.w && y >= hz.y && y <= hz.y + hz.h) {
          pressCandidate = null;
          hz.onClick();
          return;
        }
      }
      if (activeModal) return;

      // 2) 轻触商店卡片：原地 90° 旋转预览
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

      // 3) 轻触网格内神装：选中并尝试 90° 旋转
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

      // 4) 轻触未解锁扩容灰格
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

  /* ==================== 弹幕割草战斗逻辑 ==================== */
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

  function startWave() {
    if (battle.active) {
      state.speedMul = state.speedMul === 1 ? 2 : 1;
      Adapter.MiniSound.playSnap();
      showToast("⏩ 战斗倍速已切换为 " + state.speedMul + "x");
      return;
    }
    const hasWeapon = state.items.some(function (it) {
      return WEAPONS_DB[it.type].baseDamage > 0 || it.type === "charger";
    });
    if (!hasWeapon) {
      Adapter.MiniSound.playError();
      showToast("⚠️ 请先从下方商店拖入至少 1 件输出神装！");
      return;
    }
    recomputeSynergies();
    battle.active = true;
    battle.paused = false;
    battle.elapsed = 0;
    battle.plan = GridMath.buildWavePlan(state.wave);
    battle.spawnIdx = 0;
    battle.enemies = [];
    battle.bullets = [];
    battle.shockwaves = [];
    battle.bombs = [];
    battle.weaponTimers = {};
    state.shield = Math.min(
      getMaxShieldCap(),
      (state.perks.startShield || 0) + (meta.talents.max_shield || 0) * 15
    );
    for (let i = 0; i < state.items.length; i++) {
      const it = state.items[i];
      battle.weaponTimers[it.id] = WEAPONS_DB[it.type].cooldown * (0.55 + (i % 3) * 0.14);
    }
    showBanner(
      battle.plan.isBossWave
        ? "⚠️ 第 " + state.wave + " 波 BOSS 来袭！"
        : "⚔️ 第 " + state.wave + " 波需求涌入！",
      1800
    );
  }

  function spawnEnemy(typeId, hpScale, cx, cy) {
    const def = ENEMIES_DB[typeId];
    const margin = def.radius + 14;
    const x = cx !== undefined ? Math.max(margin, Math.min(W - margin, cx)) : margin + Math.random() * (W - margin * 2);
    const y = cy !== undefined ? cy : hudTop + 34;
    const maxHp = Math.round(def.hp * hpScale);
    battle.enemies.push({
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
      poisonAcc: 0,
      slowTimer: 0,
      slowFactor: 0,
      hitCd: 0,
      summonTimer: 4.0
    });
  }

  function getTurretPos(idx, total) {
    const m = 32;
    const x = total <= 1 ? W * 0.5 : m + ((W - m * 2) * idx) / (total - 1);
    return { x: x, y: deskY - 5 };
  }

  function findNearestEnemy(x, y) {
    let best = null;
    let bestD = Infinity;
    for (let i = 0; i < battle.enemies.length; i++) {
      const d = Math.hypot(battle.enemies[i].x - x, battle.enemies[i].y - y);
      if (d < bestD) {
        bestD = d;
        best = battle.enemies[i];
      }
    }
    return best;
  }

  function rollDamage(item, def) {
    const tierMul = TIER_INFO[item.level].dmgMul;
    const metaMul = MetaHelper.getWeaponMetaMul(item.type, meta);
    const syn = synergyMap[item.id] || { dmgBonus: 0 };
    const raw = def.baseDamage * tierMul * metaMul * (1 + syn.dmgBonus);
    const critChance = Math.min(
      0.95,
      (def.critRate || 0.08) + (state.perks.bonusCrit || 0) + (meta.talents.crit_dmg || 0) * 0.03
    );
    const isCrit = Math.random() < critChance;
    const critMul = 2.0 + (state.perks.bonusCritDmg || 0) + (meta.talents.crit_dmg || 0) * 0.25;
    return { dmg: Math.max(1, Math.round(isCrit ? raw * critMul : raw)), isCrit: isCrit };
  }

  function hitEnemy(en, dmg, isCrit, col) {
    if (en.hp <= 0) return;
    en.hp -= dmg;
    addFloatText(en.x, en.y - en.radius, (isCrit ? "暴击!" : "-") + dmg, isCrit ? "#fde047" : col || "#fff", isCrit);
    if (en.hp <= 0) {
      state.gold += en.gold;
      spawnParticles(en.x, en.y, en.color, en.isBoss ? 22 : 7);
      if (en.splitter) {
        const sc = Math.max(1, en.maxHp / ENEMIES_DB.voice.hp);
        spawnEnemy("voice_mini", sc, en.x - 12, en.y);
        spawnEnemy("voice_mini", sc, en.x + 12, en.y);
      }
      if (en.isBoss) {
        Adapter.vibrateShort("heavy");
        Adapter.MiniSound.playCoin();
      }
    }
  }

  function fireWeapon(item, idx, total) {
    const def = WEAPONS_DB[item.type];
    const origin = getTurretPos(idx, total);
    item._recoil = 1;

    if (item.type === "luckycat") {
      addFloatText(origin.x, origin.y - 10, "🧧招财", "#fde68a", false);
      return;
    }
    if (item.type === "charger") {
      const t = findNearestEnemy(origin.x, origin.y);
      if (t) {
        const z = Math.round(9 * TIER_INFO[item.level].dmgMul * MetaHelper.getWeaponMetaMul("charger", meta));
        battle.shockwaves.push({ x: t.x, y: t.y, r: 4, maxR: 20, color: "#facc15", alpha: 0.9 });
        hitEnemy(t, z, false, "#fef08a");
      }
      return;
    }
    if (!battle.enemies.length) return;
    const extraPierce = state.perks.bonusPierce || 0;

    if (item.type === "americano") {
      const t = findNearestEnemy(origin.x, origin.y);
      const baseA = Math.atan2(t.y - origin.y, t.x - origin.x);
      const cnt = state.perks.doubleAmericano ? 5 : 3;
      for (let k = 0; k < cnt; k++) {
        const a = baseA + (k - (cnt - 1) / 2) * 0.16;
        const r = rollDamage(item, def);
        battle.bullets.push({
          kind: "ice",
          x: origin.x,
          y: origin.y,
          vx: Math.cos(a) * 265,
          vy: Math.sin(a) * 265,
          r: 4.5,
          dmg: r.dmg,
          isCrit: r.isCrit,
          pierce: 1 + extraPierce,
          hitIds: {},
          color: "#38bdf8"
        });
      }
      Adapter.MiniSound.playShoot();
      return;
    }

    if (item.type === "keyboard") {
      const t = findNearestEnemy(origin.x, origin.y);
      const a = Math.atan2(t.y - origin.y, t.x - origin.x);
      const r = rollDamage(item, def);
      battle.bullets.push({
        kind: "keycap",
        x: origin.x,
        y: origin.y,
        vx: Math.cos(a) * 350,
        vy: Math.sin(a) * 350,
        r: 7,
        dmg: r.dmg,
        isCrit: r.isCrit,
        pierce: 2 + extraPierce,
        hitIds: {},
        color: r.isCrit ? "#fde047" : "#93c5fd"
      });
      if (r.isCrit) Adapter.MiniSound.playCrit();
      else Adapter.MiniSound.playShoot();
      return;
    }

    if (item.type === "pan") {
      const shAdd = Math.round(
        def.shieldGain *
          TIER_INFO[item.level].dmgMul *
          MetaHelper.getWeaponMetaMul("pan", meta) *
          (1 + (state.perks.shieldBoost || 0))
      );
      state.shield = Math.min(getMaxShieldCap(), state.shield + shAdd);
      const t = battle.enemies[0];
      const a = Math.atan2(hudTop + 36 - origin.y, t.x - origin.x);
      const r = rollDamage(item, def);
      battle.bullets.push({
        kind: "pan",
        x: origin.x,
        y: origin.y,
        ox: origin.x,
        oy: origin.y,
        vx: Math.cos(a) * 205,
        vy: Math.sin(a) * 205,
        returning: false,
        spin: 0,
        r: 15,
        dmg: r.dmg,
        isCrit: r.isCrit,
        pierce: 999,
        hitIds: {},
        color: "#34d399"
      });
      return;
    }

    if (item.type === "cactus") {
      const t = findNearestEnemy(origin.x, origin.y);
      const a = Math.atan2(t.y - origin.y, t.x - origin.x);
      const r = rollDamage(item, def);
      const pDps = Math.round(
        def.poisonDps * TIER_INFO[item.level].dmgMul * MetaHelper.getWeaponMetaMul("cactus", meta)
      );
      battle.bullets.push({
        kind: "cactus",
        targetUid: t.uid,
        x: origin.x,
        y: origin.y,
        vx: Math.cos(a) * 235,
        vy: Math.sin(a) * 235,
        r: 5,
        dmg: r.dmg,
        isCrit: r.isCrit,
        poisonDps: pDps,
        pierce: 1 + extraPierce,
        hitIds: {},
        color: "#4ade80"
      });
      return;
    }

    if (item.type === "headphones") {
      let front = battle.enemies[0];
      for (let i = 1; i < battle.enemies.length; i++) {
        if (battle.enemies[i].y > front.y) front = battle.enemies[i];
      }
      const rad = 82;
      const r = rollDamage(item, def);
      battle.shockwaves.push({ x: front.x, y: front.y, r: 8, maxR: rad, color: "#c084fc", alpha: 0.95 });
      for (let i = battle.enemies.length - 1; i >= 0; i--) {
        const en = battle.enemies[i];
        if (Math.hypot(en.x - front.x, en.y - front.y) <= rad + en.radius) {
          en.slowTimer = 2.4;
          en.slowFactor = 0.45;
          en.y = Math.max(hudTop + 28, en.y - (en.isBoss ? 10 : 32));
          hitEnemy(en, r.dmg, r.isCrit, "#e9d5ff");
        }
      }
      return;
    }

    if (item.type === "printer") {
      const t = battle.enemies[Math.floor(Math.random() * battle.enemies.length)];
      const r = rollDamage(item, def);
      battle.bombs.push({
        sx: origin.x,
        sy: origin.y,
        tx: t.x,
        ty: t.y,
        t: 0,
        dur: 0.46,
        dmg: r.dmg,
        isCrit: r.isCrit,
        blastR: 60
      });
    }
  }

  function onWaveCleared() {
    battle.active = false;
    battle.bullets = [];
    battle.bombs = [];
    const cw = state.wave;
    const isBoss = cw % 5 === 0;

    let catGold = 0;
    for (let i = 0; i < state.items.length; i++) {
      if (state.items[i].type === "luckycat") {
        catGold += GridMath.getLuckyCatPayout(state.items[i].level, state.perks, meta);
      }
    }
    const waveGold = (battle.plan ? battle.plan.clearGold : 20) + catGold;
    state.gold += waveGold;
    state.hp = Math.min(state.maxHp, state.hp + 15);
    state.shield = 0;
    if (countUnlocked() < 25) state.expandTokens += 2;
    else state.gold += 20;

    if (isBoss && (meta.talents.free_refresh || 0) > 0) {
      state.freeRefreshesLeft = Math.min(meta.talents.free_refresh, (state.freeRefreshesLeft || 0) + 1);
    }

    // 掉落局外期权券与摸鱼钻石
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
    if (!battle.active || battle.paused || activeModal) return;
    const dt = Math.min(0.05, rawDt) * state.speedMul;
    battle.elapsed += dt;

    while (
      battle.plan &&
      battle.spawnIdx < battle.plan.spawns.length &&
      battle.elapsed >= battle.plan.spawns[battle.spawnIdx].delay
    ) {
      const sp = battle.plan.spawns[battle.spawnIdx++];
      spawnEnemy(sp.type, sp.hpScale);
    }

    for (let i = 0; i < state.items.length; i++) {
      const it = state.items[i];
      const def = WEAPONS_DB[it.type];
      const syn = synergyMap[it.id] || { speedBonus: 0 };
      battle.weaponTimers[it.id] = (battle.weaponTimers[it.id] || 0) + dt * (1 + syn.speedBonus);
      if (it._recoil > 0) it._recoil = Math.max(0, it._recoil - rawDt * 6);
      if (battle.weaponTimers[it.id] >= def.cooldown) {
        battle.weaponTimers[it.id] -= def.cooldown;
        fireWeapon(it, i, state.items.length);
      }
    }

    for (let i = battle.bombs.length - 1; i >= 0; i--) {
      const b = battle.bombs[i];
      b.t += dt / b.dur;
      if (b.t >= 1) {
        battle.bombs.splice(i, 1);
        Adapter.MiniSound.playBoom();
        battle.shockwaves.push({ x: b.tx, y: b.ty, r: 8, maxR: b.blastR, color: "#fb923c", alpha: 1 });
        spawnParticles(b.tx, b.ty, "#fdba74", 12);
        for (let k = battle.enemies.length - 1; k >= 0; k--) {
          const en = battle.enemies[k];
          if (Math.hypot(en.x - b.tx, en.y - b.ty) <= b.blastR + en.radius) {
            hitEnemy(en, b.dmg, b.isCrit, "#fdba74");
          }
        }
      }
    }

    for (let i = battle.bullets.length - 1; i >= 0; i--) {
      const bl = battle.bullets[i];
      if (bl.kind === "pan") {
        bl.spin += dt * 14;
        if (!bl.returning && (bl.y <= hudTop + 30 || bl.x <= 16 || bl.x >= W - 16)) {
          bl.returning = true;
          bl.hitIds = {};
        }
        if (bl.returning) {
          const a = Math.atan2(bl.oy - bl.y, bl.ox - bl.x);
          bl.vx = Math.cos(a) * 235;
          bl.vy = Math.sin(a) * 235;
          if (Math.hypot(bl.ox - bl.x, bl.oy - bl.y) < 16) {
            battle.bullets.splice(i, 1);
            continue;
          }
        }
      }
      bl.x += bl.vx * dt;
      bl.y += bl.vy * dt;
      if (bl.x < -25 || bl.x > W + 25 || bl.y < 0 || bl.y > battleBottom + 20) {
        battle.bullets.splice(i, 1);
        continue;
      }
      for (let k = battle.enemies.length - 1; k >= 0; k--) {
        const en = battle.enemies[k];
        if (en.hp <= 0 || bl.hitIds[en.uid]) continue;
        if (Math.hypot(en.x - bl.x, en.y - bl.y) <= en.radius + bl.r) {
          bl.hitIds[en.uid] = true;
          if (bl.kind === "cactus") {
            en.poisonTimer = 4;
            en.poisonDps = Math.max(en.poisonDps, bl.poisonDps);
          }
          hitEnemy(en, bl.dmg, bl.isCrit, bl.color);
          bl.pierce -= 1;
          if (bl.pierce <= 0) {
            battle.bullets.splice(i, 1);
            break;
          }
        }
      }
    }

    for (let i = battle.enemies.length - 1; i >= 0; i--) {
      const en = battle.enemies[i];
      if (en.hp <= 0) {
        battle.enemies.splice(i, 1);
        continue;
      }
      if (en.poisonTimer > 0) {
        en.poisonTimer -= dt;
        en.poisonAcc += dt;
        if (en.poisonAcc >= 0.5) {
          en.poisonAcc -= 0.5;
          hitEnemy(en, Math.max(1, Math.round(en.poisonDps * 0.5)), false, "#4ade80");
          if (en.hp <= 0) {
            battle.enemies.splice(i, 1);
            continue;
          }
        }
      }
      if (en.slowTimer > 0) en.slowTimer = Math.max(0, en.slowTimer - dt);
      if (en.hitCd > 0) en.hitCd = Math.max(0, en.hitCd - dt);

      const sm = en.slowTimer > 0 ? 1 - en.slowFactor : 1;
      en.phase += dt * 5;
      if (en.dasher) {
        en.x = Math.max(en.radius + 6, Math.min(W - en.radius - 6, en.x + Math.sin(en.phase * 1.4) * 38 * dt * sm));
      }
      en.y += en.speed * sm * dt;

      if (en.y + en.radius >= deskY) {
        en.y = deskY - en.radius - (en.isBoss ? 10 : 24);
        if (en.hitCd <= 0) {
          en.hitCd = 1.05;
          let dmgLeft = en.damage;
          if (state.shield > 0) {
            const ab = Math.min(state.shield, dmgLeft);
            state.shield -= ab;
            dmgLeft -= ab;
          }
          if (dmgLeft > 0) {
            state.hp = Math.max(0, state.hp - dmgLeft);
            Adapter.vibrateShort("heavy");
            Adapter.MiniSound.playError();
            addFloatText(en.x, deskY - 12, "💔-" + dmgLeft, "#f87171", true);
          }
          if (state.hp <= 0) {
            battle.active = false;
            meta.vouchers += 8;
            meta.diamonds += 15;
            saveMeta();
            activeModal = "gameover";
            return;
          }
        }
      }
    }

    if (battle.plan && battle.spawnIdx >= battle.plan.spawns.length && battle.enemies.length === 0) {
      onWaveCleared();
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

  function drawPolyominoOnCanvas(item, originX, originY, alpha, showCd) {
    const def = WEAPONS_DB[item.type];
    const tier = TIER_INFO[item.level];
    const relCells = GridMath.getRotatedCells(item.type, item.rotation || 0);
    const set = {};
    for (let i = 0; i < relCells.length; i++) {
      set[relCells[i][0] + "," + relCells[i][1]] = true;
    }

    ctx.save();
    ctx.globalAlpha = alpha !== undefined ? alpha : 1;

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

      // 冷却进度遮罩
      if (showCd && battle.active) {
        const pct = Math.min(1, Math.max(0, (battle.weaponTimers[item.id] || 0) / def.cooldown));
        const sh = ch * pct;
        ctx.fillStyle = "rgba(56, 189, 248, 0.24)";
        ctx.fillRect(cx, cy + ch - sh, cw, sh);
      }

      // 仅在外边缘绘制亮色品阶边框，让多格异形神装浑然一体！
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

    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.font = Math.round(gridRect.cell * 0.5) + "px sans-serif";
    ctx.fillText(def.emoji, hx + gridRect.cell * 0.5, hy + gridRect.cell * 0.46);

    // 等级角标
    fillRoundRect(hx + gridRect.cell - 22, hy + gridRect.cell - 13, 21, 12, 3, "rgba(15,23,42,0.88)", tier.border, 0.8);
    ctx.fillStyle = "#f8fafc";
    ctx.font = "bold 8.5px sans-serif";
    ctx.fillText(item.level >= 5 ? "MAX" : "Lv" + item.level, hx + gridRect.cell - 11.5, hy + gridRect.cell - 7);

    // 羁绊角标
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

    // ========== 1. 上半屏割草战场 ==========
    const bgGrad = ctx.createLinearGradient(0, 0, 0, battleBottom);
    bgGrad.addColorStop(0, "#0b1226");
    bgGrad.addColorStop(1, "#18274c");
    ctx.fillStyle = bgGrad;
    ctx.fillRect(0, 0, W, battleBottom);

    ctx.strokeStyle = "rgba(56, 189, 248, 0.08)";
    ctx.lineWidth = 1;
    for (let x = 0; x <= W; x += 38) {
      ctx.beginPath();
      ctx.moveTo(x, hudTop);
      ctx.lineTo(x, battleBottom);
      ctx.stroke();
    }
    for (let y = hudTop + 28; y < battleBottom; y += 32) {
      ctx.beginPath();
      ctx.moveTo(0, y);
      ctx.lineTo(W, y);
      ctx.stroke();
    }

    // 工位防线与炮台
    ctx.fillStyle = "rgba(15, 23, 42, 0.92)";
    ctx.fillRect(0, deskY, W, battleBottom - deskY);
    ctx.strokeStyle = state.shield > 0 ? "#38bdf8" : "#4ade80";
    ctx.lineWidth = 2.5;
    ctx.beginPath();
    ctx.moveTo(0, deskY);
    ctx.lineTo(W, deskY);
    ctx.stroke();

    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    for (let i = 0; i < state.items.length; i++) {
      const it = state.items[i];
      const pos = getTurretPos(i, state.items.length);
      const ry = (it._recoil || 0) * 4;
      ctx.beginPath();
      ctx.arc(pos.x, pos.y + ry, 9.5, 0, Math.PI * 2);
      ctx.fillStyle = "#0f172a";
      ctx.fill();
      ctx.strokeStyle = TIER_INFO[it.level].border;
      ctx.lineWidth = 1.5;
      ctx.stroke();
      ctx.font = "12px sans-serif";
      ctx.fillText(WEAPONS_DB[it.type].emoji, pos.x, pos.y + ry + 0.5);
    }

    // 声波圆环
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

    // 怪物
    let activeBoss = null;
    for (let i = 0; i < battle.enemies.length; i++) {
      const en = battle.enemies[i];
      if (en.isBoss) activeBoss = en;
      ctx.beginPath();
      ctx.arc(en.x, en.y, en.radius + 2, 0, Math.PI * 2);
      ctx.fillStyle = en.isBoss ? "rgba(239,68,68,0.28)" : "rgba(15,23,42,0.6)";
      ctx.fill();
      ctx.strokeStyle = en.poisonTimer > 0 ? "#4ade80" : en.isBoss ? "#ef4444" : "rgba(148,163,184,0.4)";
      ctx.lineWidth = 1.4;
      ctx.stroke();
      ctx.font = Math.round(en.radius * 1.45) + "px sans-serif";
      ctx.fillText(en.emoji, en.x, en.y + 1);
      if (!en.isBoss && en.hp < en.maxHp) {
        const bw = en.radius * 1.8;
        ctx.fillStyle = "#0f172a";
        ctx.fillRect(en.x - bw * 0.5, en.y - en.radius - 6, bw, 3);
        ctx.fillStyle = "#f43f5e";
        ctx.fillRect(en.x - bw * 0.5, en.y - en.radius - 6, bw * Math.max(0, en.hp / en.maxHp), 3);
      }
    }

    // 弹幕与A4炸弹
    for (let i = 0; i < battle.bullets.length; i++) {
      const bl = battle.bullets[i];
      if (bl.kind === "pan") {
        ctx.font = "19px sans-serif";
        ctx.fillText("🍳", bl.x, bl.y);
      } else if (bl.kind === "keycap") {
        fillRoundRect(bl.x - 8, bl.y - 5, 16, 10, 2, "#1e3a8a", bl.color, 1.2);
      } else {
        ctx.beginPath();
        ctx.arc(bl.x, bl.y, bl.r, 0, Math.PI * 2);
        ctx.fillStyle = bl.color;
        ctx.fill();
      }
    }
    for (let i = 0; i < battle.bombs.length; i++) {
      const b = battle.bombs[i];
      const bx = b.sx + (b.tx - b.sx) * b.t;
      const by = b.sy + (b.ty - b.sy) * b.t - Math.sin(b.t * Math.PI) * 40;
      ctx.font = "18px sans-serif";
      ctx.fillText("📄", bx, by);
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

    if (!battle.active) {
      ctx.fillStyle = "rgba(226, 232, 240, 0.72)";
      ctx.font = "bold 12px sans-serif";
      ctx.fillText("🛠️ 整备阶段：拖拽排布下方工位神装，点击开始迎战！", W * 0.5, (hudTop + deskY) * 0.54);
    }

    for (let i = 0; i < battle.floatTexts.length; i++) {
      const f = battle.floatTexts[i];
      ctx.font = f.big ? "bold 13px sans-serif" : "bold 10.5px sans-serif";
      ctx.fillStyle = f.color;
      ctx.fillText(f.text, f.x, f.y);
    }

    // 顶部 HUD（完全避让微信右上角胶囊安全区）
    const rk = MetaHelper.getCorpRankInfo(meta).current;
    fillRoundRect(8, hudTop, 82, 22, 11, "#1d4ed8", "#93c5fd", 1);
    ctx.fillStyle = "#fff";
    ctx.font = "bold 11px sans-serif";
    ctx.fillText(state.endlessMode ? "无尽第" + state.wave + "波" : "第 " + state.wave + "/10 波", 49, hudTop + 11);

    fillRoundRect(94, hudTop, 74, 22, 11, "rgba(120,53,15,0.85)", "#fde047", 1);
    ctx.fillStyle = "#fde68a";
    ctx.fillText(rk.icon + rk.name, 131, hudTop + 11);
    addHitZone(94, hudTop, 74, 22, function () {
      metaTab = "talent";
      activeModal = "meta";
    });

    fillRoundRect(172, hudTop, 64, 22, 11, "rgba(15,23,42,0.86)", "#fbbf24", 1);
    ctx.fillStyle = "#fbbf24";
    ctx.fillText("💰" + state.gold, 204, hudTop + 11);

    const spdX = W - 92;
    fillRoundRect(spdX, hudTop, 36, 22, 7, state.speedMul === 2 ? "#d97706" : "#1e293b", "#94a3b8", 1);
    ctx.fillStyle = "#fff";
    ctx.fillText(state.speedMul + "x", spdX + 18, hudTop + 11);
    addHitZone(spdX, hudTop, 36, 22, function () {
      state.speedMul = state.speedMul === 1 ? 2 : 1;
      Adapter.MiniSound.playSnap();
    });

    const shrX = W - 52;
    fillRoundRect(shrX, hudTop, 44, 22, 7, "#0f766e", "#5eead4", 1);
    ctx.fillStyle = "#fff";
    ctx.font = "bold 10.5px sans-serif";
    ctx.fillText("📤炫耀", shrX + 22, hudTop + 11);
    addHitZone(shrX, hudTop, 44, 22, function () {
      const ok = Adapter.shareBattleReport(Math.max(bestWave, state.wave), rk.name, MetaHelper.calcMetaPower(meta));
      if (!ok) showToast("📤 战报已生成：最高坚守第 " + Math.max(bestWave, state.wave) + " 波！");
    });

    // 第二行局外货币简报条
    fillRoundRect(8, hudTop + 25, 198, 18, 9, "rgba(11,16,32,0.8)", "rgba(148,163,184,0.3)", 1);
    ctx.fillStyle = "#e2e8f0";
    ctx.font = "bold 9.5px sans-serif";
    ctx.fillText(
      "📄期权券 " + meta.vouchers + " · 💎钻石 " + meta.diamonds + " · ⚡" + MetaHelper.calcMetaPower(meta),
      107,
      hudTop + 34
    );
    addHitZone(8, hudTop + 25, 198, 18, function () {
      metaTab = "gacha";
      activeModal = "meta";
    });

    if (activeBoss) {
      fillRoundRect(24, hudTop + 46, W - 48, 12, 6, "rgba(15,23,42,0.9)", "#f43f5e", 1);
      fillRoundRect(
        26,
        hudTop + 48,
        Math.max(0, (W - 52) * (activeBoss.hp / activeBoss.maxHp)),
        8,
        4,
        "#ef4444",
        null
      );
    }

    // 防线 HP 条
    fillRoundRect(8, battleBottom - 22, W - 16, 18, 6, "rgba(11,16,32,0.9)", "rgba(148,163,184,0.35)", 1);
    const barX = 78;
    const barW = W - 140;
    fillRoundRect(barX, battleBottom - 17, barW, 8, 4, "#1e293b", null);
    fillRoundRect(barX, battleBottom - 17, barW * Math.max(0, state.hp / state.maxHp), 8, 4, "#22c55e", null);
    if (state.shield > 0) {
      fillRoundRect(
        barX,
        battleBottom - 17,
        barW * Math.min(1, state.shield / getMaxShieldCap()),
        8,
        4,
        "rgba(56,189,248,0.8)",
        null
      );
    }
    ctx.fillStyle = "#e2e8f0";
    ctx.font = "bold 10px sans-serif";
    ctx.fillText("🖥️ " + Math.ceil(state.hp) + "/" + state.maxHp, 43, battleBottom - 13);
    ctx.fillStyle = "#38bdf8";
    ctx.fillText("🛡️" + Math.round(state.shield), W - 34, battleBottom - 13);

    // ========== 2. 下半屏 5×5 工位背包与备战商店 ==========
    ctx.fillStyle = "#0f172a";
    ctx.fillRect(0, bpTop, W, bpH);

    // 工具栏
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

    // 右侧 3 个工具小按钮：[💼晋升&盲盒] [🎁扩容] [💡理包]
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
    ctx.fillText("💼晋升&盲盒", bxMeta + btnMetaW * 0.5, toolbarY + 13);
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

    fillRoundRect(bxExp, toolbarY + 1, btnExpW, 24, 7, "#0284c7", "#7dd3fc", 1);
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
      const solved = GridMath.solveSmartLayout(state.unlocked, state.items, state.perks, meta);
      if (solved) {
        state.items = solved;
        recomputeSynergies();
        saveRun();
        Adapter.MiniSound.playCoin();
        showToast("✨ 智能理包完成！羁绊已最大化！");
      } else {
        showToast("✨ 当前工位已是强迫症满分排布！");
      }
    });

    // 绘制 5×5 工位底盘
    fillRoundRect(gridRect.x, gridRect.y, gridRect.size, gridRect.size, 11, "#090e1c", "#475569", 1.6);
    for (let r = 0; r < 5; r++) {
      for (let c = 0; c < 5; c++) {
        const cx = gridRect.innerX + c * gridRect.step;
        const cy = gridRect.innerY + r * gridRect.step;
        const isU = state.unlocked[r][c];
        if (isU) {
          fillRoundRect(cx, cy, gridRect.cell, gridRect.cell, 5, "#1e2b4d", "rgba(100,116,139,0.4)", 1);
        } else if (state.expandTokens > 0 && isUnlockCandidate(r, c)) {
          fillRoundRect(cx, cy, gridRect.cell, gridRect.cell, 5, "rgba(234,179,8,0.22)", "#facc15", 1.2);
          ctx.fillStyle = "#fde047";
          ctx.font = "bold 10px sans-serif";
          ctx.fillText("+🧩", cx + gridRect.cell * 0.5, cy + gridRect.cell * 0.5);
        } else {
          fillRoundRect(cx, cy, gridRect.cell, gridRect.cell, 5, "#111827", "rgba(71,85,105,0.3)", 1);
          ctx.fillStyle = "rgba(148,163,184,0.35)";
          ctx.font = "10px sans-serif";
          ctx.fillText("🔒", cx + gridRect.cell * 0.5, cy + gridRect.cell * 0.5);
        }
      }
    }

    // 绘制已放置的异形神装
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

    // 拖拽网格落点预览
    if (drag && drag.outcome && drag.outcome.cells) {
      const mode = drag.outcome.mode;
      const fillC =
        mode === "merge"
          ? "rgba(250,204,21,0.38)"
          : mode === "place" || mode === "swap"
          ? "rgba(34,197,94,0.32)"
          : "rgba(239,68,68,0.32)";
      const strC = mode === "merge" ? "#fde047" : mode === "place" || mode === "swap" ? "#4ade80" : "#f87171";
      for (let i = 0; i < drag.outcome.cells.length; i++) {
        const rr = drag.outcome.cells[i][0];
        const cc = drag.outcome.cells[i][1];
        if (rr < 0 || rr >= 5 || cc < 0 || cc >= 5) continue;
        fillRoundRect(
          gridRect.innerX + cc * gridRect.step,
          gridRect.innerY + rr * gridRect.step,
          gridRect.cell,
          gridRect.cell,
          5,
          fillC,
          strC,
          2
        );
      }
    }

    // 右侧装备详情卡 & 回收箱
    fillRoundRect(inspRect.x, inspRect.y, inspRect.w, inspRect.h, 9, "#17213c", "rgba(148,163,184,0.28)", 1);
    const sel = state.items.find(function (x) {
      return x.id === selectedItemId;
    });
    ctx.textAlign = "left";
    if (!sel) {
      ctx.fillStyle = "#f8fafc";
      ctx.font = "bold 10.5px sans-serif";
      ctx.fillText("👆 点击/拖拽", inspRect.x + 6, inspRect.y + 16);
      ctx.fillStyle = "#94a3b8";
      ctx.font = "9.5px sans-serif";
      ctx.fillText("同种同阶二合一", inspRect.x + 6, inspRect.y + 34);
      ctx.fillText("轻触异形可旋转", inspRect.x + 6, inspRect.y + 48);
      ctx.fillText("盲盒升阶加面板", inspRect.x + 6, inspRect.y + 62);
    } else {
      const def = WEAPONS_DB[sel.type];
      const st = MetaHelper.getWeaponMetaStar(sel.type, meta);
      const mul = MetaHelper.getWeaponMetaMul(sel.type, meta);
      const syn = synergyMap[sel.id] || { dmgBonus: 0, speedBonus: 0 };
      ctx.fillStyle = "#fde68a";
      ctx.font = "bold 10.5px sans-serif";
      ctx.fillText(def.emoji + def.shortName + " Lv" + sel.level, inspRect.x + 5, inspRect.y + 15);
      ctx.fillStyle = "#38bdf8";
      ctx.font = "bold 9.5px sans-serif";
      ctx.fillText("★局外专精 " + st + "阶", inspRect.x + 5, inspRect.y + 31);
      if (def.baseDamage > 0) {
        const dmg = Math.round(def.baseDamage * TIER_INFO[sel.level].dmgMul * mul * (1 + syn.dmgBonus));
        ctx.fillStyle = "#4ade80";
        ctx.fillText("⚔️伤害: " + dmg, inspRect.x + 5, inspRect.y + 46);
      }
      if (GridMath.isRotatable(sel.type) && !battle.active) {
        const rbY = inspRect.y + inspRect.h - 26;
        fillRoundRect(inspRect.x + 5, rbY, inspRect.w - 10, 21, 5, "#2563eb", "#93c5fd", 1);
        ctx.textAlign = "center";
        ctx.fillStyle = "#fff";
        ctx.fillText("↻ 旋转90°", inspRect.x + inspRect.w * 0.5, rbY + 10.5);
        addHitZone(inspRect.x + 5, rbY, inspRect.w - 10, 21, function () {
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
      9,
      overRec ? "rgba(220,38,38,0.38)" : "#162038",
      overRec ? "#ef4444" : "rgba(148,163,184,0.38)",
      1.2
    );
    ctx.textAlign = "center";
    ctx.fillStyle = "#e2e8f0";
    ctx.font = "bold 10.5px sans-serif";
    ctx.fillText("♻️ 拖入回收", recycleRect.x + recycleRect.w * 0.5, recycleRect.y + 19);
    ctx.fillStyle = "#fbbf24";
    ctx.font = "9.5px sans-serif";
    ctx.fillText("折算金币", recycleRect.x + recycleRect.w * 0.5, recycleRect.y + 35);

    // 底部 3 槽位商店
    for (let i = 0; i < 3; i++) {
      const sr = getShopCardRect(i);
      const slot = state.shop[i];
      const def = WEAPONS_DB[slot.type];
      const tier = TIER_INFO[slot.level];
      fillRoundRect(
        sr.x,
        sr.y,
        sr.w,
        sr.h,
        9,
        slot.sold ? "rgba(15,23,42,0.45)" : "#1a2542",
        slot.sold ? "#334155" : tier.border,
        1.4
      );
      if (!slot.sold) {
        ctx.textAlign = "left";
        ctx.fillStyle = tier.border;
        ctx.font = "bold 9px sans-serif";
        ctx.fillText("Lv." + slot.level + (GridMath.isRotatable(slot.type) ? " ↻" : ""), sr.x + 6, sr.y + 11);

        ctx.textAlign = "center";
        ctx.font = "21px sans-serif";
        ctx.fillText(def.emoji, sr.x + sr.w * 0.36, sr.y + 34);

        // 迷你多联骨牌点阵预览
        const rc = GridMath.getRotatedCells(slot.type, slot.rotation || 0);
        for (let k = 0; k < rc.length; k++) {
          ctx.fillStyle = "#38bdf8";
          ctx.fillRect(sr.x + sr.w * 0.62 + rc[k][1] * 8, sr.y + 23 + rc[k][0] * 8, 6.5, 6.5);
        }

        ctx.textAlign = "left";
        ctx.fillStyle = "#e2e8f0";
        ctx.font = "bold 9.5px sans-serif";
        ctx.fillText(def.shortName, sr.x + 6, sr.y + sr.h - 10);

        ctx.textAlign = "right";
        ctx.fillStyle = slot.price === 0 ? "#4ade80" : state.gold >= slot.price ? "#fbbf24" : "#f87171";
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

    fillRoundRect(refX, bottomBarY, refW, bottomBarH, 9, "#1e293b", "#64748b", 1);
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

    fillRoundRect(epicX, bottomBarY, epicW, bottomBarH, 9, "#7e22ce", "#d8b4fe", 1);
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

    fillRoundRect(
      goX,
      bottomBarY,
      goW,
      bottomBarH,
      9,
      battle.active ? "#0284c7" : "#ea580c",
      "#fde047",
      1.2
    );
    ctx.fillStyle = "#fff";
    ctx.font = "bold 12.5px sans-serif";
    ctx.fillText(battle.active ? "⚔️ 迎战中(切倍速)" : "⚔️ 开始本波迎战", goX + goW * 0.5, bottomBarY + 15);
    ctx.font = "9.5px sans-serif";
    ctx.fillText("第 " + state.wave + " 波 · " + state.speedMul + "x 倍速", goX + goW * 0.5, bottomBarY + 30);
    addHitZone(goX, bottomBarY, goW, bottomBarH, startWave);

    // 拖拽中的悬浮异形幽灵
    if (drag) {
      drawPolyominoOnCanvas(
        { type: drag.type, level: drag.level, rotation: drag.rotation },
        drag.x - drag.grabOffsetX,
        drag.y - drag.grabOffsetY + drag.liftY,
        0.92,
        false
      );
    }

    // ========== 3. 纯 Canvas 模态弹窗层 ==========
    if (activeModal) {
      // 屏蔽底层点击
      hitZones = [];
      ctx.fillStyle = "rgba(6, 10, 22, 0.84)";
      ctx.fillRect(0, 0, W, H);
      renderActiveModal();
    }

    // 横幅与轻提示 Toast
    const now = Date.now();
    if (banner.text && now < banner.until) {
      fillRoundRect(22, battleBottom * 0.45, W - 44, 32, 10, "rgba(15,23,42,0.95)", "#fbbf24", 1.5);
      ctx.textAlign = "center";
      ctx.fillStyle = "#fde68a";
      ctx.font = "bold 12px sans-serif";
      ctx.fillText(banner.text, W * 0.5, battleBottom * 0.45 + 16);
    }
    if (toast.text && now < toast.until) {
      fillRoundRect(24, hudTop + 48, W - 48, 28, 14, "rgba(15,23,42,0.96)", "#38bdf8", 1.2);
      ctx.textAlign = "center";
      ctx.fillStyle = "#f8fafc";
      ctx.font = "bold 11px sans-serif";
      ctx.fillText(toast.text, W * 0.5, hudTop + 62);
    }
  }

  function renderActiveModal() {
    const mx = 16;
    const mw = W - 32;

    // 弹窗 A：肉鸽三选一
    if (activeModal === "perk") {
      const mh = 310;
      const my = (H - mh) * 0.5;
      fillRoundRect(mx, my, mw, mh, 16, "#17223f", "#60a5fa", 1.5);
      ctx.textAlign = "center";
      ctx.fillStyle = "#fde68a";
      ctx.font = "bold 15px sans-serif";
      ctx.fillText("✨ 部门特批 · 肉鸽词条三选一", W * 0.5, my + 26);
      for (let i = 0; i < perkChoices.length; i++) {
        (function (p, idx) {
          const cy = my + 50 + idx * 80;
          fillRoundRect(mx + 12, cy, mw - 24, 70, 10, "#1e2d52", "#93c5fd", 1);
          ctx.textAlign = "left";
          ctx.font = "24px sans-serif";
          ctx.fillText(p.icon, mx + 24, cy + 36);
          ctx.fillStyle = "#fde047";
          ctx.font = "bold 12.5px sans-serif";
          ctx.fillText(p.title, mx + 58, cy + 24);
          ctx.fillStyle = "#cbd5e1";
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

    // 弹窗 B：3秒模拟激励视频兜底层
    if (activeModal === "sim_ad") {
      const mh = 230;
      const my = (H - mh) * 0.5;
      const elapsed = (Date.now() - simAdState.startMs) / 1000;
      const remain = Math.max(0, Math.ceil(3 - elapsed));
      const done = elapsed >= 3;

      fillRoundRect(mx, my, mw, mh, 16, "#17223f", "#fbbf24", 1.5);
      ctx.textAlign = "center";
      ctx.fillStyle = "#fde047";
      ctx.font = "bold 13px sans-serif";
      ctx.fillText("📺 职场赞助商激励视频（开发预览模式）", W * 0.5, my + 26);
      ctx.font = "36px sans-serif";
      ctx.fillText("☕", W * 0.5, my + 74);
      ctx.fillStyle = "#e2e8f0";
      ctx.font = "bold 12px sans-serif";
      ctx.fillText("奖励：" + simAdState.title, W * 0.5, my + 114);

      fillRoundRect(mx + 20, my + 132, mw - 40, 8, 4, "#0f172a", null);
      fillRoundRect(mx + 20, my + 132, (mw - 40) * Math.min(1, elapsed / 3), 8, 4, "#38bdf8", null);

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
      ctx.fillStyle = "#94a3b8";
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

    // 弹窗 C：海彼式「💼 职级晋升 & 🎁 茶水间盲盒养成舱」
    if (activeModal === "meta") {
      const mh = Math.min(H - hudTop - 16, 510);
      const my = hudTop + (H - hudTop - mh) * 0.5;
      fillRoundRect(mx, my, mw, mh, 16, "#131c36", "#fbbf24", 1.5);

      ctx.textAlign = "left";
      ctx.fillStyle = "#f8fafc";
      ctx.font = "bold 14px sans-serif";
      ctx.fillText("💼 职级晋升 & 茶水间盲盒舱", mx + 12, my + 22);

      fillRoundRect(mx + mw - 34, my + 8, 26, 24, 6, "#1e293b", "#64748b", 1);
      ctx.textAlign = "center";
      ctx.fillStyle = "#fff";
      ctx.fillText("✕", mx + mw - 21, my + 20);
      addHitZone(mx + mw - 38, my + 6, 32, 28, function () {
        activeModal = null;
      });

      // 货币栏
      fillRoundRect(mx + 12, my + 36, mw - 24, 24, 7, "#0b1120", "rgba(148,163,184,0.3)", 1);
      ctx.fillStyle = "#fde047";
      ctx.font = "bold 10.5px sans-serif";
      ctx.fillText(
        "📄期权券: " + meta.vouchers + "   💎摸鱼钻: " + meta.diamonds + "   ⚡战力: " + MetaHelper.calcMetaPower(meta),
        W * 0.5,
        my + 48
      );

      // 两个主 Tab
      const tabW = (mw - 28) * 0.5;
      fillRoundRect(mx + 12, my + 66, tabW, 28, 7, metaTab === "talent" ? "#2563eb" : "#1e293b", null);
      fillRoundRect(mx + 16 + tabW, my + 66, tabW, 28, 7, metaTab === "gacha" ? "#7c3aed" : "#1e293b", null);
      ctx.fillStyle = "#fff";
      ctx.font = "bold 11.5px sans-serif";
      ctx.fillText("💼 职级晋升天赋", mx + 12 + tabW * 0.5, my + 80);
      ctx.fillText("🎁 茶水间神装盲盒", mx + 16 + tabW * 1.5, my + 80);
      addHitZone(mx + 12, my + 66, tabW, 28, function () {
        metaTab = "talent";
      });
      addHitZone(mx + 16 + tabW, my + 66, tabW, 28, function () {
        metaTab = "gacha";
      });

      if (metaTab === "talent") {
        const rkInfo = MetaHelper.getCorpRankInfo(meta);
        fillRoundRect(mx + 12, my + 100, mw - 24, 44, 8, "#172554", "#facc15", 1);
        ctx.fillStyle = "#fef08a";
        ctx.font = "bold 10.5px sans-serif";
        ctx.fillText(
          "职级路线：🌱实习生 → 💼专员 → 🎖️专家 → 👑总监 → 🐉合伙人",
          W * 0.5,
          my + 114
        );
        ctx.fillStyle = "#93c5fd";
        ctx.font = "10px sans-serif";
        ctx.fillText(
          "当前【" +
            rkInfo.current.icon +
            rkInfo.current.name +
            " · 伤害+" +
            Math.round(rkInfo.globalDmgBonus * 100) +
            "%】" +
            (rkInfo.next ? " · 再点亮" + (rkInfo.next.minLv - rkInfo.totalLv) + "级晋升" + rkInfo.next.name : " · 已满阶"),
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

            fillRoundRect(mx + 12, ry, mw - 24, rowH, 8, "#1e293b", "rgba(148,163,184,0.28)", 1);
            ctx.textAlign = "left";
            ctx.font = "16px sans-serif";
            ctx.fillText(t.icon, mx + 20, ry + rowH * 0.5);
            ctx.fillStyle = "#f8fafc";
            ctx.font = "bold 11px sans-serif";
            ctx.fillText(t.name + " Lv." + lv + "/" + t.maxLv, mx + 42, ry + rowH * 0.36);
            ctx.fillStyle = "#4ade80";
            ctx.font = "9.5px sans-serif";
            ctx.fillText(t.descFn(isMax ? lv : lv + 1), mx + 42, ry + rowH * 0.72);

            const bx = mx + mw - 84;
            fillRoundRect(bx, ry + 6, 66, rowH - 12, 6, can ? "#d97706" : "#334155", can ? "#fde047" : null, 1);
            ctx.textAlign = "center";
            ctx.fillStyle = can ? "#fff" : "#94a3b8";
            ctx.font = "bold 10px sans-serif";
            ctx.fillText(isMax ? "已满级" : "📄" + cost, bx + 33, ry + rowH * 0.5);
            if (can) {
              addHitZone(bx, ry + 4, 66, rowH - 8, function () {
                meta.vouchers -= cost;
                meta.talents[t.id] = lv + 1;
                if (t.id === "init_gold") state.gold += 30;
                if (t.id === "max_shield") {
                  state.maxHp += 15;
                  state.hp += 15;
                }
                if (t.id === "free_refresh") state.freeRefreshesLeft = (state.freeRefreshesLeft || 0) + 1;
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
        // 茶水间盲盒抽卡与 8 大神装升阶
        fillRoundRect(mx + 12, my + 100, mw - 24, 88, 10, "#2e1065", "#c084fc", 1.2);
        ctx.textAlign = "center";
        ctx.fillStyle = "#fef08a";
        ctx.font = "bold 11.5px sans-serif";
        ctx.fillText(
          gachaDrops.length
            ? "🎊 最新抽中：" + gachaDrops.slice(0, 4).join(" ") + (gachaDrops.length > 4 ? " 等10盒！" : "")
            : "🎁 开启茶水间盲盒，收集8大神装碎片永久提升基础伤害！",
          W * 0.5,
          my + 118
        );

        const bw = (mw - 38) / 3;
        const by = my + 136;
        // 免费看视频抽
        fillRoundRect(mx + 16, by, bw, 44, 7, "#0284c7", "#7dd3fc", 1);
        ctx.fillStyle = "#fff";
        ctx.font = "bold 10.5px sans-serif";
        ctx.fillText("🎬免费单抽", mx + 16 + bw * 0.5, by + 16);
        ctx.font = "9px sans-serif";
        ctx.fillText("看视频领碎片", mx + 16 + bw * 0.5, by + 32);
        addHitZone(mx + 16, by, bw, 44, function () {
          triggerRewardedAd("茶水间盲盒免费抽", function () {
            doGachaPull(1);
            activeModal = "meta";
            metaTab = "gacha";
          });
        });

        // 单抽
        fillRoundRect(mx + 21 + bw, by, bw, 44, 7, "#4f46e5", "#c4b5fd", 1);
        ctx.font = "bold 10.5px sans-serif";
        ctx.fillText("🎁盲盒单抽", mx + 21 + bw * 1.5, by + 16);
        ctx.font = "9.5px sans-serif";
        ctx.fillText("💎 60", mx + 21 + bw * 1.5, by + 32);
        addHitZone(mx + 21 + bw, by, bw, 44, function () {
          if (meta.diamonds < 60) {
            showToast("💎 钻石不足60！");
            return;
          }
          meta.diamonds -= 60;
          doGachaPull(1);
        });

        // 十连抽
        fillRoundRect(mx + 26 + bw * 2, by, bw, 44, 7, "#ea580c", "#fde047", 1.2);
        ctx.font = "bold 10.5px sans-serif";
        ctx.fillText("🎊豪华十连", mx + 26 + bw * 2.5, by + 16);
        ctx.font = "9px sans-serif";
        ctx.fillText("💎540 九折", mx + 26 + bw * 2.5, by + 32);
        addHitZone(mx + 26 + bw * 2, by, bw, 44, function () {
          if (meta.diamonds < 540) {
            showToast("💎 钻石不足540！");
            return;
          }
          meta.diamonds -= 540;
          doGachaPull(10);
        });

        // 一键全部升阶按钮
        fillRoundRect(mx + 12, my + 194, mw - 24, 26, 7, "#16a34a", "#86efac", 1);
        ctx.fillStyle = "#fff";
        ctx.font = "bold 11px sans-serif";
        ctx.fillText("✨ 点击一键升阶全部集齐碎片的神装", W * 0.5, my + 207);
        addHitZone(mx + 12, my + 194, mw - 24, 26, function () {
          let cnt = 0;
          for (let k = 0; k < WEAPONS_ORDER.length; k++) {
            const wId = WEAPONS_ORDER[k];
            while (
              MetaHelper.getWeaponMetaStar(wId, meta) < 10 &&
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
            showToast("🌟 成功升阶 " + cnt + " 次神装专精！局内伤害暴涨！");
          } else {
            showToast("💡 碎片暂未满额，快抽盲盒收集碎片吧！");
          }
        });

        // 8 大神装 2×4 卡片矩阵
        const cw = (mw - 30) * 0.5;
        const ch = Math.floor((mh - 232) / 4) - 4;
        for (let i = 0; i < WEAPONS_ORDER.length; i++) {
          const wId = WEAPONS_ORDER[i];
          const def = WEAPONS_DB[wId];
          const st = MetaHelper.getWeaponMetaStar(wId, meta);
          const sh = meta.weaponShards[wId] || 0;
          const need = MetaHelper.getShardCostForNextStar(st);
          const col = i % 2;
          const row = Math.floor(i / 2);
          const cx = mx + 12 + col * (cw + 6);
          const cy = my + 226 + row * (ch + 4);
          fillRoundRect(cx, cy, cw, ch, 7, "#1e293b", sh >= need && st < 10 ? "#4ade80" : "rgba(148,163,184,0.25)", 1);
          ctx.textAlign = "left";
          ctx.fillStyle = "#f8fafc";
          ctx.font = "bold 10.5px sans-serif";
          ctx.fillText(def.emoji + def.shortName + " ★" + st, cx + 6, cy + ch * 0.35);
          ctx.fillStyle = "#38bdf8";
          ctx.font = "9.5px sans-serif";
          ctx.fillText("碎片 " + sh + "/" + need + " (+" + (st - 1) * 22 + "%)", cx + 6, cy + ch * 0.73);
        }
      }
      return;
    }

    // 弹窗 D：战败复活或重开
    if (activeModal === "gameover") {
      const mh = 256;
      const my = (H - mh) * 0.5;
      fillRoundRect(mx, my, mw, mh, 16, "#1b2644", "#ef4444", 1.5);
      ctx.textAlign = "center";
      ctx.fillStyle = "#fca5a5";
      ctx.font = "bold 15px sans-serif";
      ctx.fillText("🚨 工位防线失守（第 " + state.wave + " 波）", W * 0.5, my + 28);
      ctx.fillStyle = "#fde68a";
      ctx.font = "11px sans-serif";
      ctx.fillText("🎁 本局补贴已入账：📄期权券 +8 · 💎摸鱼钻石 +15", W * 0.5, my + 54);

      fillRoundRect(mx + 18, my + 74, mw - 36, 42, 9, "#ea580c", "#fde047", 1.2);
      ctx.fillStyle = "#fff";
      ctx.font = "bold 12.5px sans-serif";
      ctx.fillText("⚡ 满血复活 + 全屏清怪冲击波 (激励视频)", W * 0.5, my + 95);
      addHitZone(mx + 18, my + 74, mw - 36, 42, function () {
        triggerRewardedAd("满血复活并全屏清怪", function () {
          state.hp = state.maxHp;
          state.shield = Math.round(state.maxHp * 0.6);
          battle.enemies = battle.enemies.filter(function (e) {
            if (e.isBoss) {
              e.hp = Math.max(1, Math.round(e.hp * 0.65));
              return true;
            }
            return false;
          });
          battle.active = true;
          showBanner("⚡ 满血复活！全屏小怪已清空！", 2000);
        });
      });

      fillRoundRect(mx + 18, my + 126, mw - 36, 38, 9, "#6d28d9", "#c4b5fd", 1);
      ctx.fillText("💼 去职级晋升 & 抽盲盒变强", W * 0.5, my + 145);
      addHitZone(mx + 18, my + 126, mw - 36, 38, function () {
        state = createNewRunState();
        recomputeSynergies();
        saveRun();
        metaTab = "talent";
        activeModal = "meta";
      });

      fillRoundRect(mx + 18, my + 174, mw - 36, 36, 9, "#1e293b", "#64748b", 1);
      ctx.fillText("🔄 重新开局挑战", W * 0.5, my + 192);
      addHitZone(mx + 18, my + 174, mw - 36, 36, function () {
        state = createNewRunState();
        recomputeSynergies();
        saveRun();
        activeModal = null;
      });
      return;
    }

    // 弹窗 E：第 10 波通关庆典
    if (activeModal === "victory") {
      const mh = 256;
      const my = (H - mh) * 0.5;
      fillRoundRect(mx, my, mw, mh, 16, "#1b2644", "#fde047", 1.5);
      ctx.textAlign = "center";
      ctx.fillStyle = "#fde047";
      ctx.font = "bold 16px sans-serif";
      ctx.fillText("🏆 准点下班传奇！击退第 10 波需求王！", W * 0.5, my + 30);
      ctx.fillStyle = "#38bdf8";
      ctx.font = "bold 11.5px sans-serif";
      ctx.fillText(
        "🎊 章节大奖：📄期权券 +" + lastClearDrop.vouchers + " · 💎钻石 +" + lastClearDrop.diamonds,
        W * 0.5,
        my + 56
      );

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

      fillRoundRect(mx + 18, my + 130, mw - 36, 38, 9, "#7c3aed", "#d8b4fe", 1);
      ctx.fillText("🎁 去茶水间十连抽升阶神装", W * 0.5, my + 149);
      addHitZone(mx + 18, my + 130, mw - 36, 38, function () {
        state.endlessMode = true;
        state.wave = 11;
        rollShopSlots(false);
        saveRun();
        metaTab = "gacha";
        activeModal = "meta";
      });

      fillRoundRect(mx + 18, my + 178, mw - 36, 36, 9, "#0f766e", "#5eead4", 1);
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
      const wId = WEAPONS_ORDER[Math.floor(Math.random() * WEAPONS_ORDER.length)];
      const n = i < 2 && count >= 10 ? 7 : 3 + Math.floor(Math.random() * 3);
      meta.weaponShards[wId] = (meta.weaponShards[wId] || 0) + n;
      gachaDrops.push(WEAPONS_DB[wId].emoji + "×" + n);
    }
    saveMeta();
    Adapter.vibrateShort("medium");
    Adapter.MiniSound.playMerge(count >= 10 ? 5 : 3);
    showToast(count >= 10 ? "🎊 十连大暴击！快点击一键升阶！" : "🎁 抽中神装碎片 " + gachaDrops[0]);
  }

  /* ==================== 主循环启动 ==================== */
  let lastMs = Date.now();
  function loop() {
    const now = Date.now();
    const dt = Math.min(0.08, Math.max(0.001, (now - lastMs) / 1000));
    lastMs = now;
    updateBattle(dt);
    updateFx(dt);
    renderFrame();
    raf(loop);
  }

  raf(loop);
}

module.exports = { boot: boot };
