"use strict";

/**
 * 06 工位背包保卫战（微信/抖音小游戏版）
 * 核心武器库、多联骨牌旋转与羁绊几何求解器、波次 Boss 数值、肉鸽词条与局外职级养成配置
 */

const WEAPONS_ORDER = [
  "americano",
  "keyboard",
  "pan",
  "cactus",
  "headphones",
  "printer",
  "luckycat",
  "charger"
];

const WEAPONS_DB = {
  americano: {
    id: "americano",
    name: "冰美式浓缩",
    shortName: "冰美式",
    emoji: "☕",
    shapeLabel: "1×1",
    cells: [[0, 0]],
    price: 10,
    cooldown: 0.78,
    baseDamage: 11,
    critRate: 0.08,
    color: "#38bdf8",
    desc: "高频3连散射冰弹；羁绊：上下左右相邻神装攻速+20%！"
  },
  keyboard: {
    id: "keyboard",
    name: "青轴机械键盘",
    shortName: "青轴键盘",
    emoji: "⌨️",
    shapeLabel: "1×2",
    cells: [[0, 0], [0, 1]],
    price: 16,
    cooldown: 0.62,
    baseDamage: 18,
    critRate: 0.36,
    pierce: 2,
    color: "#60a5fa",
    desc: "高速发射键帽穿透弹幕（穿透2怪），自带36%高暴击！"
  },
  pan: {
    id: "pan",
    name: "不粘甩锅盾",
    shortName: "甩锅盾",
    emoji: "🍳",
    shapeLabel: "2×2",
    cells: [[0, 0], [0, 1], [1, 0], [1, 1]],
    price: 24,
    cooldown: 1.85,
    baseDamage: 28,
    critRate: 0.12,
    shieldGain: 10,
    color: "#34d399",
    desc: "投出回旋平底锅横扫全场AOE，每次出锅为工位恢复护盾！"
  },
  cactus: {
    id: "cactus",
    name: "防辐射仙人掌",
    shortName: "仙人掌",
    emoji: "🌵",
    shapeLabel: "1×1",
    cells: [[0, 0]],
    price: 11,
    cooldown: 0.92,
    baseDamage: 10,
    poisonDps: 9,
    critRate: 0.1,
    color: "#4ade80",
    desc: "发射自动追踪毒刺，命中叠加4秒防辐射剧毒持续掉血！"
  },
  headphones: {
    id: "headphones",
    name: "降噪耳机力场",
    shortName: "降噪耳机",
    emoji: "🎧",
    shapeLabel: "L型3格",
    cells: [[0, 0], [1, 0], [1, 1]],
    price: 20,
    cooldown: 1.65,
    baseDamage: 22,
    critRate: 0.12,
    slowFactor: 0.45,
    knockback: 34,
    color: "#c084fc",
    desc: "释放重低音声波震退圈，大范围减速45%并震退近身怪！"
  },
  printer: {
    id: "printer",
    name: "暴走打印机",
    shortName: "打印机",
    emoji: "🖨️",
    shapeLabel: "2×1",
    cells: [[0, 0], [1, 0]],
    price: 18,
    cooldown: 1.72,
    baseDamage: 36,
    blastRadius: 62,
    critRate: 0.15,
    color: "#fb923c",
    desc: "向怪群密集处抛投巨型A4纸炸弹，引发范围爆破伤害！"
  },
  luckycat: {
    id: "luckycat",
    name: "摸鱼招财猫",
    shortName: "招财猫",
    emoji: "🧧",
    shapeLabel: "1×1",
    cells: [[0, 0]],
    price: 14,
    cooldown: 2.4,
    baseDamage: 0,
    goldPerWave: 18,
    color: "#fbbf24",
    desc: "每波迎战胜利额外产出丰厚加班补贴金币！"
  },
  charger: {
    id: "charger",
    name: "氮化镓快充头",
    shortName: "快充头",
    emoji: "🔋",
    shapeLabel: "1×1",
    cells: [[0, 0]],
    price: 15,
    cooldown: 2.0,
    baseDamage: 0,
    rowColDmgBonus: 0.3,
    color: "#facc15",
    desc: "百瓦超频！使同行与同列所有武器伤害提升 +30%！"
  }
};

const TIER_INFO = {
  1: { name: "普通", border: "#94a3b8", bgTop: "#283554", bgBot: "#1e2942", dmgMul: 1 },
  2: { name: "精良", border: "#34d399", bgTop: "#134e4a", bgBot: "#0f3738", dmgMul: 2 },
  3: { name: "稀有蓝", border: "#60a5fa", bgTop: "#1e3a8a", bgBot: "#172554", dmgMul: 4 },
  4: { name: "史诗紫", border: "#c084fc", bgTop: "#581c87", bgBot: "#3b0764", dmgMul: 8 },
  5: { name: "传说金", border: "#fde047", bgTop: "#92400e", bgBot: "#5b2506", dmgMul: 16 }
};

/* ==================== 海彼式局外职级晋升 & 茶水间盲盒配置 ==================== */
const CORP_RANKS = [
  { id: "intern", idx: 0, name: "实习生", icon: "🌱", minLv: 0, globalDmgBonus: 0 },
  { id: "specialist", idx: 1, name: "专员", icon: "💼", minLv: 3, globalDmgBonus: 0.1 },
  { id: "expert", idx: 2, name: "资深专家", icon: "🎖️", minLv: 8, globalDmgBonus: 0.22 },
  { id: "director", idx: 3, name: "部门总监", icon: "👑", minLv: 15, globalDmgBonus: 0.38 },
  { id: "partner", idx: 4, name: "摸鱼合伙人", icon: "🐉", minLv: 22, globalDmgBonus: 0.6 }
];

const TALENTS_DB = [
  {
    id: "init_gold",
    icon: "💰",
    name: "开局启动经费",
    maxLv: 5,
    costs: [15, 25, 40, 60, 85],
    descFn: function (lv) {
      return "开局初始金币 +" + lv * 30;
    }
  },
  {
    id: "max_shield",
    icon: "🛡️",
    name: "工位防弹隔断",
    maxLv: 5,
    costs: [15, 25, 40, 60, 85],
    descFn: function (lv) {
      return "护盾上限+" + lv * 35 + "% · HP+" + lv * 15;
    }
  },
  {
    id: "crit_dmg",
    icon: "💥",
    name: "全体暴伤觉醒",
    maxLv: 5,
    costs: [18, 30, 45, 65, 90],
    descFn: function (lv) {
      return "暴伤+" + lv * 25 + "% · 暴击+" + lv * 3 + "%";
    }
  },
  {
    id: "lucky_merge",
    icon: "⚡",
    name: "二合一越级跳阶",
    maxLv: 5,
    costs: [20, 35, 55, 80, 110],
    descFn: function (lv) {
      return "合成连跳2阶概率 " + lv * 10 + "%";
    }
  },
  {
    id: "coffee_aura",
    icon: "☕",
    name: "特浓咖啡光环",
    maxLv: 5,
    costs: [18, 30, 45, 65, 90],
    descFn: function (lv) {
      return "冰美式邻格攻速额外 +" + lv * 8 + "%";
    }
  },
  {
    id: "free_refresh",
    icon: "🔄",
    name: "免费商店刷新",
    maxLv: 5,
    costs: [15, 28, 42, 62, 88],
    descFn: function (lv) {
      return "每局免费刷新 " + lv + " 次";
    }
  }
];

function getTotalTalentLevels(meta) {
  if (!meta || !meta.talents) return 0;
  let sum = 0;
  for (let i = 0; i < TALENTS_DB.length; i++) {
    sum += meta.talents[TALENTS_DB[i].id] || 0;
  }
  return sum;
}

function getCorpRankInfo(meta) {
  const totalLv = getTotalTalentLevels(meta);
  let cur = CORP_RANKS[0];
  let next = null;
  for (let i = 0; i < CORP_RANKS.length; i++) {
    if (totalLv >= CORP_RANKS[i].minLv) {
      cur = CORP_RANKS[i];
      next = CORP_RANKS[i + 1] || null;
    }
  }
  return { current: cur, next: next, totalLv: totalLv, globalDmgBonus: cur.globalDmgBonus };
}

function getWeaponMetaStar(typeId, meta) {
  if (!meta || !meta.weaponStars) return 1;
  return Math.max(1, meta.weaponStars[typeId] || 1);
}

function getWeaponMetaMul(typeId, meta) {
  return 1 + (getWeaponMetaStar(typeId, meta) - 1) * 0.22;
}

function getShardCostForNextStar(star) {
  return star >= 10 ? 999 : star * 3;
}

function calcMetaPower(meta) {
  const tal = getTotalTalentLevels(meta);
  let stars = 0;
  for (let i = 0; i < WEAPONS_ORDER.length; i++) {
    stars += getWeaponMetaStar(WEAPONS_ORDER[i], meta);
  }
  return 100 + tal * 45 + (stars - 8) * 60;
}

/* ==================== 多联骨牌几何与羁绊计算 ==================== */
function rotateCellsOnce(cells) {
  const raw = cells.map(function (pt) {
    return [pt[1], -pt[0]];
  });
  let minR = Infinity;
  let minC = Infinity;
  for (let i = 0; i < raw.length; i++) {
    if (raw[i][0] < minR) minR = raw[i][0];
    if (raw[i][1] < minC) minC = raw[i][1];
  }
  const norm = raw.map(function (pt) {
    return [pt[0] - minR, pt[1] - minC];
  });
  norm.sort(function (a, b) {
    return a[0] !== b[0] ? a[0] - b[0] : a[1] - b[1];
  });
  return norm;
}

function getRotatedCells(typeId, rotation) {
  const def = WEAPONS_DB[typeId];
  let cells = def.cells.map(function (c) {
    return [c[0], c[1]];
  });
  const steps = ((rotation || 0) % 4 + 4) % 4;
  for (let s = 0; s < steps; s++) {
    cells = rotateCellsOnce(cells);
  }
  return cells;
}

function cellsSignature(cells) {
  return cells
    .map(function (c) {
      return c[0] + "," + c[1];
    })
    .join("|");
}

function isRotatable(typeId) {
  return cellsSignature(getRotatedCells(typeId, 0)) !== cellsSignature(getRotatedCells(typeId, 1));
}

function getShapeBounds(cells) {
  let maxR = 0;
  let maxC = 0;
  for (let i = 0; i < cells.length; i++) {
    if (cells[i][0] > maxR) maxR = cells[i][0];
    if (cells[i][1] > maxC) maxC = cells[i][1];
  }
  return { rows: maxR + 1, cols: maxC + 1 };
}

function getHubCell(cells) {
  const set = {};
  for (let i = 0; i < cells.length; i++) {
    set[cells[i][0] + "," + cells[i][1]] = true;
  }
  let best = cells[0];
  let bestScore = -1;
  const dirs = [
    [-1, 0],
    [1, 0],
    [0, -1],
    [0, 1]
  ];
  for (let i = 0; i < cells.length; i++) {
    let nb = 0;
    for (let d = 0; d < dirs.length; d++) {
      if (set[cells[i][0] + dirs[d][0] + "," + (cells[i][1] + dirs[d][1])]) nb++;
    }
    if (nb > bestScore) {
      bestScore = nb;
      best = cells[i];
    }
  }
  return best;
}

function getItemOccupiedCoords(item) {
  return getRotatedCells(item.type, item.rotation || 0).map(function (pt) {
    return [item.r + pt[0], item.c + pt[1]];
  });
}

function getAmericanoSpeedBonus(level, perks, meta) {
  const baseByLevel = [0, 0.2, 0.28, 0.38, 0.5, 0.65];
  const base = baseByLevel[level] || 0.2;
  const coffeeLv = (meta && meta.talents && meta.talents.coffee_aura) || 0;
  const starLv = getWeaponMetaStar("americano", meta);
  const mul = perks && perks.doubleAmericano ? 2 : 1;
  return (base + coffeeLv * 0.08 + (starLv - 1) * 0.03) * mul;
}

function getChargerDmgBonus(level, perks, meta) {
  const baseByLevel = [0, 0.3, 0.45, 0.65, 0.9, 1.25];
  const base = baseByLevel[level] || 0.3;
  const starLv = getWeaponMetaStar("charger", meta);
  const extra = (perks && perks.superCharger ? 0.25 * perks.superCharger : 0) + (starLv - 1) * 0.06;
  return base + extra;
}

function getLuckyCatPayout(level, perks, meta) {
  const table = [0, 18, 36, 72, 140, 280];
  const raw = table[level] || 18;
  const starMul = 1 + (getWeaponMetaStar("luckycat", meta) - 1) * 0.2;
  const mul = 1 + (perks && perks.goldBoost ? perks.goldBoost * 0.35 : 0);
  return Math.round(raw * mul * starMul);
}

function computeSynergies(items, perks, meta) {
  const cellOwner = {};
  const itemCoords = {};
  const statsById = {};
  const rankBonus = getCorpRankInfo(meta).globalDmgBonus || 0;

  for (let i = 0; i < items.length; i++) {
    const it = items[i];
    const coords = getItemOccupiedCoords(it);
    itemCoords[it.id] = coords;
    for (let k = 0; k < coords.length; k++) {
      cellOwner[coords[k][0] + "," + coords[k][1]] = it.id;
    }
    statsById[it.id] = {
      speedBonus: 0,
      dmgBonus: (perks && perks.globalDmg ? perks.globalDmg : 0) + rankBonus,
      americanoLinks: 0,
      chargerLinks: 0
    };
  }

  const dirs = [
    [-1, 0],
    [1, 0],
    [0, -1],
    [0, 1]
  ];

  for (let i = 0; i < items.length; i++) {
    const src = items[i];
    if (src.type === "americano") {
      const bonus = getAmericanoSpeedBonus(src.level, perks, meta);
      const coords = itemCoords[src.id];
      const touched = {};
      for (let cIdx = 0; cIdx < coords.length; cIdx++) {
        for (let d = 0; d < dirs.length; d++) {
          const tid = cellOwner[coords[cIdx][0] + dirs[d][0] + "," + (coords[cIdx][1] + dirs[d][1])];
          if (tid && tid !== src.id && !touched[tid]) {
            touched[tid] = true;
            statsById[tid].speedBonus += bonus;
            statsById[tid].americanoLinks += 1;
          }
        }
      }
    } else if (src.type === "charger") {
      const bonus = getChargerDmgBonus(src.level, perks, meta);
      const cr = itemCoords[src.id][0][0];
      const cc = itemCoords[src.id][0][1];
      for (let j = 0; j < items.length; j++) {
        const dst = items[j];
        if (dst.id === src.id) continue;
        const dc = itemCoords[dst.id];
        for (let k = 0; k < dc.length; k++) {
          if (dc[k][0] === cr || dc[k][1] === cc) {
            statsById[dst.id].dmgBonus += bonus;
            statsById[dst.id].chargerLinks += 1;
            break;
          }
        }
      }
    }
  }
  return statsById;
}

function findMergePair(items) {
  for (let i = 0; i < items.length; i++) {
    for (let j = i + 1; j < items.length; j++) {
      if (items[i].type === items[j].type && items[i].level === items[j].level && items[i].level < 5) {
        return [items[i], items[j]];
      }
    }
  }
  return null;
}

function evaluateLayoutScore(placedList, unlockedGrid, perks, meta) {
  const syn = computeSynergies(placedList, perks, meta);
  let score = 0;
  const occupied = {};
  for (let i = 0; i < placedList.length; i++) {
    const it = placedList[i];
    const def = WEAPONS_DB[it.type];
    const st = syn[it.id];
    if (def.baseDamage > 0) {
      const pwr =
        (def.baseDamage * TIER_INFO[it.level].dmgMul * getWeaponMetaMul(it.type, meta)) /
        def.cooldown;
      score += pwr * (1 + st.speedBonus) * (1 + st.dmgBonus);
    }
    const coords = getItemOccupiedCoords(it);
    for (let k = 0; k < coords.length; k++) {
      occupied[coords[k][0] + "," + coords[k][1]] = true;
    }
  }
  let freePairs = 0;
  for (let r = 0; r < 5; r++) {
    for (let c = 0; c < 5; c++) {
      if (!unlockedGrid[r][c] || occupied[r + "," + c]) continue;
      if (c + 1 < 5 && unlockedGrid[r][c + 1] && !occupied[r + "," + (c + 1)]) freePairs++;
      if (r + 1 < 5 && unlockedGrid[r + 1][c] && !occupied[r + 1 + "," + c]) freePairs++;
    }
  }
  return score + freePairs * 2.2;
}

function solveSmartLayout(unlockedGrid, items, perks, meta) {
  if (!items || items.length === 0) return null;
  const currentScore = evaluateLayoutScore(items, unlockedGrid, perks, meta);
  const sorted = items.slice().sort(function (a, b) {
    const diff = WEAPONS_DB[b.type].cells.length - WEAPONS_DB[a.type].cells.length;
    return diff !== 0 ? diff : b.level - a.level;
  });
  const board = [
    [false, false, false, false, false],
    [false, false, false, false, false],
    [false, false, false, false, false],
    [false, false, false, false, false],
    [false, false, false, false, false]
  ];
  let bestLayout = null;
  let bestScore = currentScore + 0.5;
  let nodes = 0;
  const working = [];

  function dfs(idx) {
    if (nodes > 1600) return;
    nodes++;
    if (idx === sorted.length) {
      const sc = evaluateLayoutScore(working, unlockedGrid, perks, meta);
      if (sc > bestScore) {
        bestScore = sc;
        bestLayout = working.map(function (w) {
          return Object.assign({}, w);
        });
      }
      return;
    }
    const item = sorted[idx];
    const seen = {};
    for (let rot = 0; rot < 4; rot++) {
      const cells = getRotatedCells(item.type, rot);
      const sig = cellsSignature(cells);
      if (seen[sig]) continue;
      seen[sig] = true;
      for (let r = 0; r < 5; r++) {
        for (let c = 0; c < 5; c++) {
          let ok = true;
          for (let k = 0; k < cells.length; k++) {
            const nr = r + cells[k][0];
            const nc = c + cells[k][1];
            if (nr < 0 || nr >= 5 || nc < 0 || nc >= 5 || !unlockedGrid[nr][nc] || board[nr][nc]) {
              ok = false;
              break;
            }
          }
          if (!ok) continue;
          for (let k = 0; k < cells.length; k++) board[r + cells[k][0]][c + cells[k][1]] = true;
          working.push({
            id: item.id,
            type: item.type,
            level: item.level,
            r: r,
            c: c,
            rotation: rot,
            investedGold: item.investedGold
          });
          dfs(idx + 1);
          working.pop();
          for (let k = 0; k < cells.length; k++) board[r + cells[k][0]][c + cells[k][1]] = false;
          if (nodes > 1600) return;
        }
      }
    }
  }
  dfs(0);
  return bestLayout;
}

/* ==================== 职场怪物与波次生成 ==================== */
const ENEMIES_DB = {
  doc: { id: "doc", name: "临时改稿小怪", emoji: "📄", hp: 42, speed: 25, radius: 12, damage: 10, gold: 3, color: "#e2e8f0" },
  bug: { id: "bug", name: "祖传乱码Bug", emoji: "🐛", hp: 26, speed: 54, radius: 10.5, damage: 8, gold: 3, dasher: true, color: "#f43f5e" },
  voice: { id: "voice", name: "连环夺命语音", emoji: "📞", hp: 64, speed: 23, radius: 14, damage: 12, gold: 4, splitter: true, color: "#4ade80" },
  voice_mini: { id: "voice_mini", name: "60秒未读语音", emoji: "💬", hp: 20, speed: 44, radius: 9, damage: 5, gold: 1, color: "#86efac" },
  ppt: { id: "ppt", name: "画饼PPT精", emoji: "📊", hp: 115, speed: 18, radius: 15, damage: 16, gold: 6, color: "#fb923c" },
  boss: { id: "boss", name: "周五晚八点需求王", emoji: "👹", hp: 780, speed: 13, radius: 24, damage: 34, gold: 45, isBoss: true, color: "#ef4444" }
};

function buildWavePlan(waveNum) {
  const isBossWave = waveNum % 5 === 0;
  const hpScale = Math.pow(1.24, waveNum - 1) * (waveNum > 10 ? 1 + (waveNum - 10) * 0.14 : 1);
  const spawns = [];
  const totalNormal = Math.min(52, 9 + waveNum * 4);
  for (let i = 0; i < totalNormal; i++) {
    let type = "doc";
    const roll = (i * 37 + waveNum * 13) % 100;
    if (waveNum >= 2 && roll < 28) type = "bug";
    else if (waveNum >= 3 && roll >= 28 && roll < 50) type = "voice";
    else if (waveNum >= 4 && roll >= 50 && roll < 64) type = "ppt";
    const interval = Math.max(0.28, 0.9 - waveNum * 0.045);
    spawns.push({ type: type, delay: i * interval, hpScale: hpScale });
  }
  if (isBossWave) {
    const bossScale = waveNum === 5 ? 1 : waveNum === 10 ? 2.5 : Math.pow(1.32, waveNum - 5);
    spawns.push({ type: "boss", delay: Math.min(5.2, totalNormal * 0.25), hpScale: bossScale });
  }
  spawns.sort(function (a, b) {
    return a.delay - b.delay;
  });
  return {
    wave: waveNum,
    isBossWave: isBossWave,
    spawns: spawns,
    clearGold: 16 + waveNum * 4 + (isBossWave ? 22 : 0)
  };
}

const PERKS_DB = [
  {
    id: "crit_master",
    icon: "💥",
    title: "键盘侠暴击觉醒",
    desc: "全员暴击率 +25%，暴击伤害额外 +35%！",
    apply: function (perks) {
      perks.bonusCrit = (perks.bonusCrit || 0) + 0.25;
      perks.bonusCritDmg = (perks.bonusCritDmg || 0) + 0.35;
    }
  },
  {
    id: "double_americano",
    icon: "🧊",
    title: "双倍冰美式续命",
    desc: "冰美式相邻攻速翻倍，每次额外散射2颗冰弹！",
    once: true,
    apply: function (perks) {
      perks.doubleAmericano = true;
    }
  },
  {
    id: "extra_pierce",
    icon: "⚡",
    title: "颗粒度穿透对齐",
    desc: "所有直射弹幕穿透次数 +1，群怪收割利器！",
    apply: function (perks) {
      perks.bonusPierce = (perks.bonusPierce || 0) + 1;
    }
  },
  {
    id: "shop_discount",
    icon: "🏷️",
    title: "行政内购折扣卡",
    desc: "商店刷新费减半，且立即补贴 +22 金币！",
    once: true,
    apply: function (perks, state) {
      perks.shopDiscount = true;
      if (state) state.gold += 22;
    }
  },
  {
    id: "super_charger",
    icon: "🔌",
    title: "百瓦氮化镓超频",
    desc: "快充头十字增伤额外 +25%，全员伤害 +10%！",
    apply: function (perks) {
      perks.superCharger = (perks.superCharger || 0) + 1;
      perks.globalDmg = (perks.globalDmg || 0) + 0.1;
    }
  },
  {
    id: "shield_master",
    icon: "🛡️",
    title: "资深甩锅防御学",
    desc: "每波自带 35 护盾，甩锅盾护盾回复 +60%！",
    apply: function (perks) {
      perks.startShield = (perks.startShield || 0) + 35;
      perks.shieldBoost = (perks.shieldBoost || 0) + 0.6;
    }
  }
];

module.exports = {
  WEAPONS_ORDER: WEAPONS_ORDER,
  WEAPONS_DB: WEAPONS_DB,
  TIER_INFO: TIER_INFO,
  ENEMIES_DB: ENEMIES_DB,
  PERKS_DB: PERKS_DB,
  CORP_RANKS: CORP_RANKS,
  TALENTS_DB: TALENTS_DB,
  MetaHelper: {
    getTotalTalentLevels: getTotalTalentLevels,
    getCorpRankInfo: getCorpRankInfo,
    getWeaponMetaStar: getWeaponMetaStar,
    getWeaponMetaMul: getWeaponMetaMul,
    getShardCostForNextStar: getShardCostForNextStar,
    calcMetaPower: calcMetaPower
  },
  GridMath: {
    getRotatedCells: getRotatedCells,
    isRotatable: isRotatable,
    getShapeBounds: getShapeBounds,
    getHubCell: getHubCell,
    getItemOccupiedCoords: getItemOccupiedCoords,
    getAmericanoSpeedBonus: getAmericanoSpeedBonus,
    getChargerDmgBonus: getChargerDmgBonus,
    getLuckyCatPayout: getLuckyCatPayout,
    computeSynergies: computeSynergies,
    findMergePair: findMergePair,
    solveSmartLayout: solveSmartLayout,
    buildWavePlan: buildWavePlan
  }
};
