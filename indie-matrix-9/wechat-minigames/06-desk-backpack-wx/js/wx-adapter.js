"use strict";

/**
 * 06 工位背包保卫战 — 微信 (wx) / 抖音 (tt) 小游戏原生跨端适配层
 * 封装能力：
 *  1. wx.createCanvas() 高清 DPR 屏幕适配与右上角胶囊安全区计算
 *  2. 触屏手势状态机（轻触 90° 旋转 vs 拖拽异形多联骨牌进 5×5 工位网格）
 *  3. 5×5 工位网格投影、异形骨牌边界校验、二合一碰撞检测与一键互换判定
 *  4. wx.vibrateShort / vibrateLong 合成与受击触觉反馈
 *  5. wx.createRewardedVideoAd 真实激励视频加载播放 + 无广告位 ID 时 3 秒模拟兜底
 *  6. wx.shareAppMessage / onShareAppMessage 战报裂变分享
 *  7. 本地持久化存储与 WebAudio 合成音效
 */

const runtime =
  typeof wx !== "undefined" ? wx : typeof tt !== "undefined" ? tt : null;

// 上线提审前在此填入微信/抖音流量主后台申请的真实激励视频广告单元 ID（如 "adunit-xxxxxxxx"）
const AD_UNIT_IDS = {
  wechat: "adunit-xxxx",
  douyin: "ttadunit-xxxx"
};
const DEFAULT_REWARDED_AD_UNIT_ID = AD_UNIT_IDS.wechat;

/* ==================== 1. 主画布创建与胶囊安全区（单例缓存） ==================== */
let cachedMainEnv = null;

function createMainCanvas() {
  if (cachedMainEnv) {
    return cachedMainEnv;
  }
  let canvas;
  let winW = 375;
  let winH = 667;
  let dpr = 2;
  let safeTop = 28;
  let menuRect = null;

  if (runtime && typeof runtime.createCanvas === "function") {
    canvas = runtime.createCanvas();
    let sys = {};
    try {
      if (typeof runtime.getWindowInfo === "function") {
        sys = runtime.getWindowInfo() || {};
      } else if (typeof runtime.getSystemInfoSync === "function") {
        sys = runtime.getSystemInfoSync() || {};
      }
    } catch (e) {}

    winW = sys.windowWidth || sys.screenWidth || 375;
    winH = sys.windowHeight || sys.screenHeight || 667;
    dpr = Math.min(sys.pixelRatio || 2, 2.5);

    if (sys.safeArea && typeof sys.safeArea.top === "number") {
      safeTop = Math.max(20, sys.safeArea.top);
    } else if (typeof sys.statusBarHeight === "number") {
      safeTop = Math.max(20, sys.statusBarHeight);
    }

    try {
      if (typeof runtime.getMenuButtonBoundingClientRect === "function") {
        menuRect = runtime.getMenuButtonBoundingClientRect();
      }
    } catch (e) {}
  } else if (typeof document !== "undefined") {
    canvas = document.getElementById("game-canvas") || document.createElement("canvas");
    winW = window.innerWidth || 375;
    winH = window.innerHeight || 667;
    dpr = Math.min(window.devicePixelRatio || 1, 2);
    safeTop = 16;
  } else {
    throw new Error("当前运行环境不支持 Canvas 创建");
  }

  canvas.width = Math.floor(winW * dpr);
  canvas.height = Math.floor(winH * dpr);
  const ctx = canvas.getContext("2d");
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

  // 计算避开微信右上角官方胶囊按钮后的顶部 HUD 起始安全高度
  const hudTop = menuRect && menuRect.bottom ? Math.max(safeTop + 4, menuRect.bottom + 6) : safeTop + 8;

  cachedMainEnv = {
    canvas: canvas,
    ctx: ctx,
    width: winW,
    height: winH,
    dpr: dpr,
    safeTop: safeTop,
    hudTop: hudTop,
    menuRect: menuRect
  };
  return cachedMainEnv;
}

/* ==================== 2. 触屏手势识别（点击旋转 & 拖拽移动） ==================== */
function bindTouchGesture(canvas, handlers) {
  const state = {
    active: false,
    identifier: null,
    startX: 0,
    startY: 0,
    x: 0,
    y: 0,
    isDragging: false,
    startTime: 0
  };
  const DRAG_THRESHOLD = 8;

  function onStart(x, y, id) {
    state.active = true;
    state.identifier = id;
    state.startX = x;
    state.startY = y;
    state.x = x;
    state.y = y;
    state.isDragging = false;
    state.startTime = Date.now();
    if (handlers.onPress) {
      handlers.onPress(x, y);
    }
  }

  function onMove(x, y, id) {
    if (!state.active) return;
    if (state.identifier !== null && id !== null && id !== state.identifier) return;
    state.x = x;
    state.y = y;
    const dist = Math.hypot(x - state.startX, y - state.startY);
    if (!state.isDragging && dist >= DRAG_THRESHOLD) {
      state.isDragging = true;
      if (handlers.onDragStart) {
        handlers.onDragStart(state.startX, state.startY, x, y);
      }
    }
    if (state.isDragging && handlers.onDragMove) {
      handlers.onDragMove(x, y);
    }
  }

  function onEnd(x, y, id) {
    if (!state.active) return;
    if (state.identifier !== null && id !== null && id !== state.identifier) return;
    const wasDragging = state.isDragging;
    state.active = false;
    state.identifier = null;
    state.isDragging = false;

    if (wasDragging) {
      if (handlers.onDragEnd) {
        handlers.onDragEnd(x, y);
      }
    } else if (handlers.onTap) {
      handlers.onTap(x, y);
    }
  }

  if (runtime && typeof runtime.onTouchStart === "function") {
    runtime.onTouchStart(function (res) {
      const t = res.changedTouches && res.changedTouches[0];
      if (t) onStart(t.clientX, t.clientY, t.identifier);
    });
    runtime.onTouchMove(function (res) {
      const t = res.changedTouches && res.changedTouches[0];
      if (t) onMove(t.clientX, t.clientY, t.identifier);
    });
    runtime.onTouchEnd(function (res) {
      const t = res.changedTouches && res.changedTouches[0];
      if (t) onEnd(t.clientX, t.clientY, t.identifier);
    });
    runtime.onTouchCancel(function (res) {
      const t = res.changedTouches && res.changedTouches[0];
      onEnd(t ? t.clientX : state.x, t ? t.clientY : state.y, t ? t.identifier : null);
    });
  } else if (canvas && typeof canvas.addEventListener === "function") {
    canvas.addEventListener("pointerdown", function (e) {
      onStart(e.clientX, e.clientY, e.pointerId);
    });
    canvas.addEventListener("pointermove", function (e) {
      onMove(e.clientX, e.clientY, e.pointerId);
    });
    canvas.addEventListener("pointerup", function (e) {
      onEnd(e.clientX, e.clientY, e.pointerId);
    });
    canvas.addEventListener("pointercancel", function (e) {
      onEnd(e.clientX, e.clientY, e.pointerId);
    });
  }
}

/* ==================== 3. 5×5 工位网格异形骨牌投影与二合一碰撞检测 ==================== */
function buildGridOwnerMatrix(items, getOccupiedCoordsFn, ignoreItemId) {
  const mat = [
    [null, null, null, null, null],
    [null, null, null, null, null],
    [null, null, null, null, null],
    [null, null, null, null, null],
    [null, null, null, null, null]
  ];
  for (let i = 0; i < items.length; i++) {
    const it = items[i];
    if (it.id === ignoreItemId) continue;
    const coords = getOccupiedCoordsFn(it);
    for (let k = 0; k < coords.length; k++) {
      const r = coords[k][0];
      const c = coords[k][1];
      if (r >= 0 && r < 5 && c >= 0 && c < 5) {
        mat[r][c] = it;
      }
    }
  }
  return mat;
}

/**
 * 将手指触点投影至 5×5 工位网格，并检测：
 * - "merge": 同种同等级装备（Lv.1~4）碰撞触发二合一升阶！
 * - "place": 所有目标格均已解锁且无遮挡，合法放置
 * - "swap" : 背包内拖拽仅覆盖 1 件异物且该异物可挪到空位，智能互换
 * - "invalid": 越界或压住未解锁格/多件冲突
 */
function detectGridDropOutcome(opts) {
  const {
    pointerX,
    pointerY,
    grabOffsetX,
    grabOffsetY,
    liftY,
    gridRect,
    typeId,
    level,
    rotation,
    ignoreItemId,
    unlockedGrid,
    items,
    GridMath
  } = opts;

  const ghostLeft = pointerX - grabOffsetX;
  const ghostTop = pointerY - grabOffsetY + liftY;
  const relX = pointerX - gridRect.innerX;
  const relY = pointerY + liftY - gridRect.innerY;
  const margin = gridRect.cell * 0.72;

  if (
    relX < -margin ||
    relY < -margin ||
    relX > gridRect.innerSize + margin ||
    relY > gridRect.innerSize + margin
  ) {
    return null;
  }

  const hoverC = Math.floor(relX / gridRect.step);
  const hoverR = Math.floor(relY / gridRect.step);

  const anchorCenterX = ghostLeft + gridRect.cell * 0.5 - gridRect.innerX;
  const anchorCenterY = ghostTop + gridRect.cell * 0.5 - gridRect.innerY;
  const anchorC = Math.round((anchorCenterX - gridRect.cell * 0.5) / gridRect.step);
  const anchorR = Math.round((anchorCenterY - gridRect.cell * 0.5) / gridRect.step);

  const relCells = GridMath.getRotatedCells(typeId, rotation);
  const mat = buildGridOwnerMatrix(items, GridMath.getItemOccupiedCoords, ignoreItemId);

  // 1) 手指直接悬停在可进化目标或同种同阶装备上 -> 触发进化 / 二合一！
  if (hoverR >= 0 && hoverR < 5 && hoverC >= 0 && hoverC < 5) {
    const hovered = mat[hoverR][hoverC];
    if (hovered) {
      if (typeof GridMath.findEvolutionRecipe === "function") {
        const evoRec = GridMath.findEvolutionRecipe(typeId, hovered.type);
        if (evoRec) {
          return {
            mode: "evolve",
            recipe: evoRec,
            targetItem: hovered,
            cells: GridMath.getItemOccupiedCoords(hovered)
          };
        }
      }
      if (hovered.type === typeId && hovered.level === level && hovered.level < 5) {
        return {
          mode: "merge",
          targetItem: hovered,
          cells: GridMath.getItemOccupiedCoords(hovered)
        };
      }
    }
  }

  // 2) 多联骨牌各格校验
  const absCells = [];
  let inBoundsAndUnlocked = true;
  const overlapMap = {};

  for (let i = 0; i < relCells.length; i++) {
    const rr = anchorR + relCells[i][0];
    const cc = anchorC + relCells[i][1];
    absCells.push([rr, cc]);
    if (rr < 0 || rr >= 5 || cc < 0 || cc >= 5 || !unlockedGrid[rr][cc]) {
      inBoundsAndUnlocked = false;
    } else if (mat[rr][cc]) {
      overlapMap[mat[rr][cc].id] = mat[rr][cc];
    }
  }

  const overlaps = Object.keys(overlapMap).map(function (k) {
    return overlapMap[k];
  });

  if (overlaps.length === 1 && typeof GridMath.findEvolutionRecipe === "function") {
    const evoRec = GridMath.findEvolutionRecipe(typeId, overlaps[0].type);
    if (evoRec) {
      return {
        mode: "evolve",
        recipe: evoRec,
        targetItem: overlaps[0],
        cells: GridMath.getItemOccupiedCoords(overlaps[0])
      };
    }
  }

  if (
    overlaps.length === 1 &&
    overlaps[0].type === typeId &&
    overlaps[0].level === level &&
    overlaps[0].level < 5
  ) {
    return {
      mode: "merge",
      targetItem: overlaps[0],
      cells: GridMath.getItemOccupiedCoords(overlaps[0])
    };
  }

  if (inBoundsAndUnlocked && overlaps.length === 0) {
    return {
      mode: "place",
      anchorR: anchorR,
      anchorC: anchorC,
      cells: absCells
    };
  }

  // 3) 背包内移动单件互换检测
  if (inBoundsAndUnlocked && ignoreItemId && overlaps.length === 1) {
    const movingOrig = items.find(function (x) {
      return x.id === ignoreItemId;
    });
    const other = overlaps[0];
    if (movingOrig) {
      const blocked = {};
      for (let i = 0; i < items.length; i++) {
        const it = items[i];
        if (it.id === movingOrig.id || it.id === other.id) continue;
        const cs = GridMath.getItemOccupiedCoords(it);
        for (let k = 0; k < cs.length; k++) {
          blocked[cs[k][0] + "," + cs[k][1]] = true;
        }
      }
      for (let k = 0; k < absCells.length; k++) {
        blocked[absCells[k][0] + "," + absCells[k][1]] = true;
      }
      const otherRel = GridMath.getRotatedCells(other.type, other.rotation);
      const cands = [{ r: movingOrig.r, c: movingOrig.c }];
      for (let r = 0; r < 5; r++) {
        for (let c = 0; c < 5; c++) {
          cands.push({ r: r, c: c });
        }
      }
      for (let idx = 0; idx < cands.length; idx++) {
        let ok = true;
        for (let k = 0; k < otherRel.length; k++) {
          const rr = cands[idx].r + otherRel[k][0];
          const cc = cands[idx].c + otherRel[k][1];
          if (rr < 0 || rr >= 5 || cc < 0 || cc >= 5 || !unlockedGrid[rr][cc] || blocked[rr + "," + cc]) {
            ok = false;
            break;
          }
        }
        if (ok) {
          return {
            mode: "swap",
            anchorR: anchorR,
            anchorC: anchorC,
            otherItem: other,
            otherNewR: cands[idx].r,
            otherNewC: cands[idx].c,
            cells: absCells
          };
        }
      }
    }
  }

  return {
    mode: "invalid",
    cells: absCells
  };
}

/* ==================== 4. 触觉震动反馈 ==================== */
function vibrateShort(style) {
  if (runtime && typeof runtime.vibrateShort === "function") {
    try {
      runtime.vibrateShort({ type: style || "medium" });
    } catch (e) {}
  }
}

function vibrateMerge(newLevel) {
  vibrateShort(newLevel >= 4 ? "heavy" : "medium");
}

/* ==================== 5. 激励视频广告（真实组件 + 无广告位模拟兜底） ==================== */
let cachedVideoAd = null;
let cachedRewardHandler = null;

function getPlatformRewardedAdUnitId() {
  if (typeof tt !== "undefined" && tt) return AD_UNIT_IDS.douyin;
  return AD_UNIT_IDS.wechat;
}

function showRewardedVideoAd(opts) {
  const adUnitId = (opts && opts.adUnitId) || getPlatformRewardedAdUnitId() || DEFAULT_REWARDED_AD_UNIT_ID;
  const isPlaceholderUnit = !adUnitId || adUnitId === "adunit-xxxx" || adUnitId === "ttadunit-xxxx";
  const rewardTitle = (opts && opts.rewardTitle) || "免费领取职场神装补给";
  const onReward = opts && opts.onReward;
  const onCancel = opts && opts.onCancel;
  const onSimulateOverlay = opts && opts.onSimulateOverlay;

  // 若已配置真实流量主 adUnitId 且运行在微信/抖音真机/开发工具中
  if (!isPlaceholderUnit && runtime && typeof runtime.createRewardedVideoAd === "function") {
    try {
      if (!cachedVideoAd) {
        cachedVideoAd = runtime.createRewardedVideoAd({ adUnitId: adUnitId });
        cachedVideoAd.onClose(function (res) {
          const completed = !res || res.isEnded;
          if (completed) {
            if (cachedRewardHandler && cachedRewardHandler.onReward) {
              cachedRewardHandler.onReward();
            }
          } else if (cachedRewardHandler && cachedRewardHandler.onCancel) {
            cachedRewardHandler.onCancel();
          }
        });
      }
      cachedRewardHandler = { onReward: onReward, onCancel: onCancel };
      cachedVideoAd
        .show()
        .catch(function () {
          return cachedVideoAd.load().then(function () {
            return cachedVideoAd.show();
          });
        })
        .catch(function () {
          cachedRewardHandler = null;
          if (runtime && typeof runtime.showToast === "function") {
            try {
              runtime.showToast({ title: "广告暂未就绪，请稍后再试", icon: "none" });
            } catch (e) {}
          }
          if (onCancel) onCancel();
        });
      return;
    } catch (e) {
      cachedRewardHandler = null;
      if (runtime && typeof runtime.showToast === "function") {
        try {
          runtime.showToast({ title: "广告暂未就绪，请稍后再试", icon: "none" });
        } catch (err) {}
      }
      if (onCancel) onCancel();
      return;
    }
  }

  // 无广告位 ID（touristappid 开箱即玩模式）：唤起 Canvas 内置 3 秒模拟激励短片
  if (onSimulateOverlay) {
    onSimulateOverlay(rewardTitle, onReward, onCancel);
  } else if (onReward) {
    onReward();
  }
}

/* ==================== 6. 微信/抖音原生分享战报 ==================== */
function initShareMenu(getStateSummaryFn) {
  if (!runtime) return;
  try {
    if (typeof runtime.showShareMenu === "function") {
      runtime.showShareMenu({
        withShareTicket: true,
        menus: ["shareAppMessage", "shareTimeline"]
      });
    }
    if (typeof runtime.onShareAppMessage === "function") {
      runtime.onShareAppMessage(function () {
        const info = getStateSummaryFn ? getStateSummaryFn() : { wave: 1, rank: "实习生" };
        return {
          title:
            "我在《工位背包保卫战》晋升【" +
            info.rank +
            "】，死守到第 " +
            info.wave +
            " 波需求狂潮！你敢来排包迎战吗？"
        };
      });
    }
  } catch (e) {}
}

function shareBattleReport(wave, rankTitle, power) {
  const title =
    "💼 职级【" +
    rankTitle +
    "】战力 " +
    power +
    "！我在《工位背包保卫战》坚守至第 " +
    wave +
    " 波！";
  if (runtime && typeof runtime.shareAppMessage === "function") {
    try {
      runtime.shareAppMessage({ title: title });
      return true;
    } catch (e) {}
  }
  return false;
}

/* ==================== 7. 本地缓存与小游戏 WebAudio 合成器 ==================== */
function getStorage(key, fallbackVal) {
  try {
    if (runtime && typeof runtime.getStorageSync === "function") {
      const v = runtime.getStorageSync(key);
      if (v !== "" && v !== undefined && v !== null) {
        return typeof v === "string" ? JSON.parse(v) : v;
      }
      return fallbackVal;
    }
    if (typeof localStorage !== "undefined") {
      const raw = localStorage.getItem(key);
      return raw ? JSON.parse(raw) : fallbackVal;
    }
  } catch (e) {}
  return fallbackVal;
}

function setStorage(key, val) {
  try {
    const str = JSON.stringify(val);
    if (runtime && typeof runtime.setStorageSync === "function") {
      runtime.setStorageSync(key, str);
    } else if (typeof localStorage !== "undefined") {
      localStorage.setItem(key, str);
    }
  } catch (e) {}
}

class MiniSound {
  constructor() {
    this.ctx = null;
    this.enabled = true;
    this.lastMap = {};
  }

  unlock() {
    if (!this.enabled || this.ctx) return;
    try {
      if (runtime && typeof runtime.createWebAudioContext === "function") {
        this.ctx = runtime.createWebAudioContext();
      } else if (typeof AudioContext !== "undefined") {
        this.ctx = new AudioContext();
      } else if (typeof webkitAudioContext !== "undefined") {
        this.ctx = new webkitAudioContext();
      }
    } catch (e) {}
  }

  _ok(tag, gapMs) {
    if (!this.enabled) return false;
    this.unlock();
    if (!this.ctx) return false;
    const now = Date.now();
    if (this.lastMap[tag] && now - this.lastMap[tag] < gapMs) return false;
    this.lastMap[tag] = now;
    return true;
  }

  _beep(f1, f2, dur, type, vol, delay) {
    if (!this.ctx) return;
    try {
      const t0 = this.ctx.currentTime + (delay || 0);
      const osc = this.ctx.createOscillator();
      const g = this.ctx.createGain();
      osc.type = type || "triangle";
      osc.frequency.setValueAtTime(Math.max(30, f1), t0);
      if (f2 && f2 !== f1) {
        osc.frequency.exponentialRampToValueAtTime(Math.max(30, f2), t0 + dur);
      }
      g.gain.setValueAtTime(0.0001, t0);
      g.gain.linearRampToValueAtTime(vol || 0.08, t0 + 0.01);
      g.gain.exponentialRampToValueAtTime(0.0001, t0 + dur);
      osc.connect(g);
      g.connect(this.ctx.destination);
      osc.start(t0);
      osc.stop(t0 + dur + 0.015);
    } catch (e) {}
  }

  playSnap() {
    if (!this._ok("snap", 35)) return;
    const pj = 0.96 + Math.random() * 0.08;
    this._beep(165 * pj, 92 * pj, 0.045, "triangle", 0.12, 0);
    this._beep(2800 * pj, 1900 * pj, 0.015, "square", 0.03, 0);
  }
  playRotate() {
    if (this._ok("rot", 35)) this._beep(540, 780, 0.05, "sine", 0.075, 0);
  }
  playMerge(lv) {
    if (!this._ok("merge", 50)) return;
    const notes = [523.25, 659.25, 783.99, 1046.5];
    if (lv >= 4) notes.push(1318.5);
    for (let i = 0; i < notes.length; i++) {
      this._beep(notes[i], notes[i] * 1.03, 0.14, "triangle", 0.1, i * 0.045);
    }
  }
  playShoot() {
    if (this._ok("shoot", 85)) this._beep(780, 360, 0.045, "sine", 0.045, 0);
  }
  playCrit() {
    if (this._ok("crit", 70)) this._beep(1320, 1760, 0.07, "triangle", 0.07, 0);
  }
  playBoom() {
    if (this._ok("boom", 110)) this._beep(150, 42, 0.18, "sawtooth", 0.09, 0);
  }
  playCoin() {
    if (!this._ok("coin", 60)) return;
    this._beep(1318.5, 1318.5, 0.07, "sine", 0.08, 0);
    this._beep(1975.5, 1975.5, 0.14, "triangle", 0.09, 0.05);
  }
  playError() {
    if (this._ok("err", 100)) this._beep(210, 140, 0.11, "sawtooth", 0.07, 0);
  }
  playVictory() {
    if (!this._ok("win", 200)) return;
    const seq = [523.25, 659.25, 783.99, 1046.5, 1318.5];
    for (let i = 0; i < seq.length; i++) {
      this._beep(seq[i], seq[i], 0.14, "triangle", 0.09, i * 0.06);
    }
  }
}

module.exports = {
  AD_UNIT_IDS: AD_UNIT_IDS,
  runtime: runtime,
  createMainCanvas: createMainCanvas,
  bindTouchGesture: bindTouchGesture,
  detectGridDropOutcome: detectGridDropOutcome,
  vibrateShort: vibrateShort,
  vibrateMerge: vibrateMerge,
  showRewardedVideoAd: showRewardedVideoAd,
  initShareMenu: initShareMenu,
  shareBattleReport: shareBattleReport,
  getStorage: getStorage,
  setStorage: setStorage,
  MiniSound: new MiniSound()
};
