(function (root, factory) {
  if (typeof module === "object" && module.exports) {
    module.exports = factory(require("./catalog.js"));
  } else {
    root.DeskSim = factory(root.DeskCatalog);
  }
})(typeof self !== "undefined" ? self : this, function (Catalog) {
  "use strict";

  const WEAPONS_DB = Catalog.WEAPONS_DB;
  const TIER_INFO = Catalog.TIER_INFO;
  const ENEMIES_DB = Catalog.ENEMIES_DB;
  const TAG_SYNERGIES = Catalog.TAG_SYNERGIES;
  const EVOLUTION_RECIPES = Catalog.EVOLUTION_RECIPES;
  const ROLES_DB = Catalog.ROLES_DB;
  const MetaHelper = Catalog.MetaHelper;

  /* ==================== 逻辑坐标系与固定 30Hz 步长 ==================== */
  const WORLD_W = 360;
  const WORLD_H = 260;
  const DESK_LINE_Y = 222;
  const SPAWN_Y = 24;
  const FIXED_DT = 1 / 30;
  const MAX_SIM_TICKS = 30 * 180; // 最长单波保护 180 秒

  /* ==================== Mulberry32 确定性 PRNG ==================== */
  function createRng(seed) {
    let a = (Number(seed) >>> 0) || 1;
    function next() {
      a |= 0;
      a = (a + 0x6d2b79f5) | 0;
      let t = Math.imul(a ^ (a >>> 15), 1 | a);
      t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
      return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
    }
    function range(min, max) {
      return min + next() * (max - min);
    }
    function int(min, maxInclusive) {
      return min + Math.floor(next() * (maxInclusive - min + 1));
    }
    return { next: next, range: range, int: int };
  }

  /* ==================== 64位增量 FNV-1a 哈希 ==================== */
  function createEventHasher() {
    let h1 = 0x811c9dc5;
    let h2 = 0x9e3779b9;
    function feedStr(str) {
      for (let i = 0; i < str.length; i++) {
        const ch = str.charCodeAt(i);
        h1 ^= ch;
        h1 = Math.imul(h1, 0x01000193) >>> 0;
        h2 ^= (ch + i) & 0xffff;
        h2 = Math.imul(h2, 0x85ebca6b) >>> 0;
      }
    }
    function feedNum(n) {
      const v = (Math.round(n * 100) | 0) >>> 0;
      h1 ^= v & 0xff;
      h1 = Math.imul(h1, 0x01000193) >>> 0;
      h1 ^= (v >>> 8) & 0xff;
      h1 = Math.imul(h1, 0x01000193) >>> 0;
      h2 ^= (v >>> 16) & 0xffff;
      h2 = Math.imul(h2, 0x85ebca6b) >>> 0;
    }
    function digest() {
      const s1 = (h1 >>> 0).toString(16).padStart(8, "0");
      const s2 = (h2 >>> 0).toString(16).padStart(8, "0");
      return s1 + s2;
    }
    return { feedStr: feedStr, feedNum: feedNum, digest: digest };
  }

  /* ==================== 网格多联骨牌几何与进化公式 ==================== */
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
    if (!def) return [[0, 0]];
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
    const c0 = getRotatedCells(typeId, 0);
    const c1 = getRotatedCells(typeId, 1);
    return cellsSignature(c0) !== cellsSignature(c1);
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
      const r = cells[i][0];
      const c = cells[i][1];
      let neighbors = 0;
      for (let d = 0; d < dirs.length; d++) {
        if (set[r + dirs[d][0] + "," + (c + dirs[d][1])]) neighbors++;
      }
      if (neighbors > bestScore) {
        bestScore = neighbors;
        best = cells[i];
      }
    }
    return best;
  }

  function getItemOccupiedCoords(item) {
    const rel = getRotatedCells(item.type, item.rotation || 0);
    return rel.map(function (pt) {
      return [item.r + pt[0], item.c + pt[1]];
    });
  }

  function findEvolutionRecipe(typeA, typeB) {
    for (let i = 0; i < EVOLUTION_RECIPES.length; i++) {
      const rec = EVOLUTION_RECIPES[i];
      if (
        (rec.base === typeA && rec.catalyst === typeB) ||
        (rec.base === typeB && rec.catalyst === typeA)
      ) {
        return rec;
      }
    }
    return null;
  }

  function findEvolutionPair(items) {
    for (let i = 0; i < items.length; i++) {
      for (let j = i + 1; j < items.length; j++) {
        const rec = findEvolutionRecipe(items[i].type, items[j].type);
        if (rec) {
          const isIFirstBase = items[i].type === rec.base;
          return {
            baseItem: isIFirstBase ? items[i] : items[j],
            catalystItem: isIFirstBase ? items[j] : items[i],
            recipe: rec
          };
        }
      }
    }
    return null;
  }

  /* ==================== 8 种联动与套装加成计算 ==================== */
  function getAmericanoSpeedBonus(level, perks, meta) {
    const baseByLevel = [0, 0.14, 0.2, 0.27, 0.35, 0.44];
    const base = baseByLevel[level] || 0.14;
    const coffeeLv = Math.min(5, (meta && meta.talents && meta.talents.coffee_aura) || 0);
    const starLv = MetaHelper.getWeaponMetaStar("americano", meta);
    const metaExtra = coffeeLv * 0.015 + (starLv - 1) * 0.01;
    const mul = perks && perks.doubleAmericano ? 2 : 1;
    return (base + metaExtra) * mul;
  }

  function getChargerDmgBonus(level, perks, meta) {
    const baseByLevel = [0, 0.25, 0.36, 0.48, 0.62, 0.78];
    const base = baseByLevel[level] || 0.22;
    const starLv = MetaHelper.getWeaponMetaStar("charger", meta);
    const extra =
      (perks && perks.superCharger ? 0.18 * perks.superCharger : 0) + (starLv - 1) * 0.02;
    return base + extra;
  }

  function getLuckyCatPayout(level, perks, meta, roleId) {
    const table = [0, 6, 11, 20, 34, 56];
    const raw = table[level] || 6;
    const starLv = MetaHelper.getWeaponMetaStar("luckycat", meta);
    const starMul = 1 + (starLv - 1) * 0.05;
    const perkMul = 1 + (perks && perks.goldBoost ? perks.goldBoost * 0.3 : 0);
    const roleMul = roleId === "ops" ? 1.2 : 1;
    return Math.round(raw * perkMul * starMul * roleMul);
  }

  function getEconomyWavePayout(item, perks, meta, roleId) {
    const def = WEAPONS_DB[item.type];
    if (!def || !def.goldPerWave) return 0;
    if (item.type === "luckycat") {
      return getLuckyCatPayout(item.level, perks, meta, roleId);
    }
    const tierMul = Math.pow(1.65, (item.level || 1) - 1);
    const perkMul = 1 + (perks && perks.goldBoost ? perks.goldBoost * 0.3 : 0);
    const roleMul = roleId === "ops" ? 1.2 : 1;
    return Math.round(def.goldPerWave * tierMul * perkMul * roleMul);
  }

  function computeSynergyBundle(items, perks, meta, roleId) {
    const cellOwner = {};
    const itemCoords = {};
    const byItemId = {};
    const tagCounts = {};
    const uniqueTypesByTag = {};

    for (let i = 0; i < items.length; i++) {
      const it = items[i];
      const def = WEAPONS_DB[it.type];
      if (!def) continue;
      const coords = getItemOccupiedCoords(it);
      itemCoords[it.id] = coords;
      for (let k = 0; k < coords.length; k++) {
        cellOwner[coords[k][0] + "," + coords[k][1]] = it.id;
      }
      const tags = def.tags || [];
      for (let t = 0; t < tags.length; t++) {
        const tg = tags[t];
        if (!uniqueTypesByTag[tg]) uniqueTypesByTag[tg] = {};
        if (!uniqueTypesByTag[tg][it.type]) {
          uniqueTypesByTag[tg][it.type] = true;
          tagCounts[tg] = (tagCounts[tg] || 0) + 1;
        }
      }
      byItemId[it.id] = {
        speedBonus: 0,
        dmgBonus: (perks && perks.globalDmg) || 0,
        critBonus: (perks && perks.bonusCrit) || 0,
        critDmgBonus: (perks && perks.bonusCritDmg) || 0,
        pierceBonus: 0,
        poisonBonus: (perks && perks.poisonBoost) || 0,
        shieldBonus: (perks && perks.shieldBoost) || 0,
        controlBonus: (perks && perks.bassBoost) || 0,
        americanoLinks: 0,
        chargerLinks: 0,
        diagonalLinks: 0,
        rulerLinks: 0,
        plantLinks: 0,
        catalystLinks: 0,
        shieldConverted: false
      };
    }

    // 8) 标签套装共鸣（按不同道具种类计件）
    const activeSets = [];
    const globalTagBonus = { speed: 0, dmg: 0, crit: 0, poison: 0, shield: 0, control: 0 };
    const setKeys = Object.keys(TAG_SYNERGIES);
    for (let i = 0; i < setKeys.length; i++) {
      const synDef = TAG_SYNERGIES[setKeys[i]];
      const cnt = tagCounts[synDef.tag] || 0;
      let bonus = 0;
      let tierReached = 0;
      if (cnt >= synDef.thresholds[1]) {
        bonus = synDef.bonuses[1];
        tierReached = 2;
      } else if (cnt >= synDef.thresholds[0]) {
        bonus = synDef.bonuses[0];
        tierReached = 1;
      }
      if (bonus > 0) {
        globalTagBonus[synDef.stat] += bonus;
        activeSets.push({
          tag: synDef.tag,
          name: synDef.name,
          count: cnt,
          tier: tierReached,
          bonus: bonus,
          stat: synDef.stat
        });
      }
    }

    const orthoDirs = [
      [-1, 0],
      [1, 0],
      [0, -1],
      [0, 1]
    ];
    const diagDirs = [
      [-1, -1],
      [-1, 1],
      [1, -1],
      [1, 1]
    ];

    // 应用标签套装共鸣 & 职位被动
    for (let i = 0; i < items.length; i++) {
      const it = items[i];
      const def = WEAPONS_DB[it.type];
      const st = byItemId[it.id];
      if (!def || !st) continue;
      st.speedBonus += globalTagBonus.speed;
      st.dmgBonus += globalTagBonus.dmg;
      st.critBonus += globalTagBonus.crit;
      st.poisonBonus += globalTagBonus.poison;
      st.shieldBonus += globalTagBonus.shield;
      st.controlBonus += globalTagBonus.control;

      const tags = def.tags || [];
      if (roleId === "coder" && (tags.indexOf("caffeine") !== -1 || tags.indexOf("electric") !== -1)) {
        st.speedBonus += 0.08;
      } else if (roleId === "pm" && (tags.indexOf("stationery") !== -1 || def.behavior === "bomb")) {
        st.dmgBonus += 0.1;
      } else if (roleId === "designer") {
        st.critBonus += 0.08;
        if (tags.indexOf("audio") !== -1 || it.type === "stylus_pen") st.dmgBonus += 0.12;
      } else if (roleId === "qa" && tags.indexOf("plant") !== -1) {
        st.poisonBonus += 0.15;
      }
    }

    // 计算 1..7 空间位置联动
    for (let i = 0; i < items.length; i++) {
      const src = items[i];
      const srcDef = WEAPONS_DB[src.type];
      const srcCoords = itemCoords[src.id];
      if (!srcDef || !srcCoords) continue;

      // 1. 咖啡因相邻攻速光环 (冰美式 / 抹茶 / 液氮冰滴)
      if (src.type === "americano" || src.type === "matcha" || src.type === "cold_brew_cannon") {
        const bonus =
          src.type === "cold_brew_cannon"
            ? getAmericanoSpeedBonus(src.level, perks, meta) * 1.45
            : src.type === "matcha"
            ? 0.1 + (src.level - 1) * 0.03
            : getAmericanoSpeedBonus(src.level, perks, meta);
        const touched = {};
        for (let cIdx = 0; cIdx < srcCoords.length; cIdx++) {
          for (let d = 0; d < orthoDirs.length; d++) {
            const nr = srcCoords[cIdx][0] + orthoDirs[d][0];
            const nc = srcCoords[cIdx][1] + orthoDirs[d][1];
            const tid = cellOwner[nr + "," + nc];
            if (tid && tid !== src.id && !touched[tid]) {
              touched[tid] = true;
              byItemId[tid].speedBonus += bonus;
              byItemId[tid].americanoLinks += 1;
            }
          }
        }
      }

      // 2. 快充头十字行列供电
      if (src.type === "charger") {
        const bonus = getChargerDmgBonus(src.level, perks, meta);
        const cr = srcCoords[0][0];
        const cc = srcCoords[0][1];
        for (let j = 0; j < items.length; j++) {
          const dst = items[j];
          if (dst.id === src.id) continue;
          const dstCoords = itemCoords[dst.id];
          let aligned = false;
          for (let k = 0; k < dstCoords.length; k++) {
            if (dstCoords[k][0] === cr || dstCoords[k][1] === cc) {
              aligned = true;
              break;
            }
          }
          if (aligned) {
            const dstDef = WEAPONS_DB[dst.type];
            const elecExtra = dstDef && dstDef.tags && dstDef.tags.indexOf("electric") !== -1 ? 0.08 : 0;
            byItemId[dst.id].dmgBonus += bonus + elecExtra;
            byItemId[dst.id].chargerLinks += 1;
          }
        }
      }

      // 3. 防蓝光护目镜：对角相邻暴击与暴伤加成
      if (src.type === "blue_glasses") {
        const touched = {};
        const critAdd = 0.14 + (src.level - 1) * 0.03;
        const critDmgAdd = 0.2 + (src.level - 1) * 0.05;
        for (let cIdx = 0; cIdx < srcCoords.length; cIdx++) {
          for (let d = 0; d < diagDirs.length; d++) {
            const nr = srcCoords[cIdx][0] + diagDirs[d][0];
            const nc = srcCoords[cIdx][1] + diagDirs[d][1];
            const tid = cellOwner[nr + "," + nc];
            if (tid && tid !== src.id && !touched[tid]) {
              touched[tid] = true;
              byItemId[tid].critBonus += critAdd;
              byItemId[tid].critDmgBonus += critDmgAdd;
              byItemId[tid].diagonalLinks += 1;
            }
          }
        }
      }

      // 4. 不锈钢直尺：同行穿透 +1 & 攻速 +8%
      if (src.type === "ruler") {
        const rowSet = {};
        for (let cIdx = 0; cIdx < srcCoords.length; cIdx++) {
          rowSet[srcCoords[cIdx][0]] = true;
        }
        for (let j = 0; j < items.length; j++) {
          const dst = items[j];
          if (dst.id === src.id) continue;
          const dstCoords = itemCoords[dst.id];
          let sameRow = false;
          for (let k = 0; k < dstCoords.length; k++) {
            if (rowSet[dstCoords[k][0]]) {
              sameRow = true;
              break;
            }
          }
          if (sameRow) {
            byItemId[dst.id].pierceBonus += 1;
            byItemId[dst.id].speedBonus += 0.08;
            byItemId[dst.id].rulerLinks += 1;
          }
        }
      }

      // 5. 绿植生态共振：相邻每多1个绿植道具，自身毒伤与伤害+18%
      if (srcDef.tags && srcDef.tags.indexOf("plant") !== -1) {
        const touchedPlants = {};
        for (let cIdx = 0; cIdx < srcCoords.length; cIdx++) {
          for (let d = 0; d < orthoDirs.length; d++) {
            const nr = srcCoords[cIdx][0] + orthoDirs[d][0];
            const nc = srcCoords[cIdx][1] + orthoDirs[d][1];
            const tid = cellOwner[nr + "," + nc];
            if (tid && tid !== src.id && !touchedPlants[tid]) {
              const neighborItem = items.find(function (x) {
                return x.id === tid;
              });
              const nDef = neighborItem && WEAPONS_DB[neighborItem.type];
              if (nDef && nDef.tags && nDef.tags.indexOf("plant") !== -1) {
                touchedPlants[tid] = true;
                byItemId[src.id].poisonBonus += 0.18;
                byItemId[src.id].dmgBonus += 0.12;
                byItemId[src.id].plantLinks += 1;
              }
            }
          }
        }
      }

      // 7. 催化超频场：催化道具未合成时给相邻提供攻速+12%、暴击+8%
      if (srcDef.tags && srcDef.tags.indexOf("catalyst") !== -1) {
        const touched = {};
        for (let cIdx = 0; cIdx < srcCoords.length; cIdx++) {
          for (let d = 0; d < orthoDirs.length; d++) {
            const nr = srcCoords[cIdx][0] + orthoDirs[d][0];
            const nc = srcCoords[cIdx][1] + orthoDirs[d][1];
            const tid = cellOwner[nr + "," + nc];
            if (tid && tid !== src.id && !touched[tid]) {
              touched[tid] = true;
              byItemId[tid].speedBonus += 0.12;
              byItemId[tid].critBonus += 0.08;
              byItemId[tid].catalystLinks += 1;
            }
          }
        }
      }
    }

    return {
      byItemId: byItemId,
      tagCounts: tagCounts,
      activeSets: activeSets
    };
  }

  function computeSynergies(items, perks, meta, roleId) {
    return computeSynergyBundle(items, perks, meta, roleId).byItemId;
  }

  /* ==================== 修复后的自动摆放与智能理包打分模型 ==================== */
  function estimateItemCombatScore(item, syn, perks, meta, roleId) {
    const def = WEAPONS_DB[item.type];
    if (!def) return 0;
    const tierMul = (TIER_INFO[item.level] || TIER_INFO[1]).dmgMul;
    const metaMul = MetaHelper.getEffectiveMetaDamageMul(item.type, meta);
    const rate = (1 + syn.speedBonus + ((perks && perks.globalSpeed) || 0)) / def.cooldown;

    // 1. 基础单发期望暴击伤害
    const metaCritRate = Math.min(5, (meta && meta.talents && meta.talents.crit_dmg) || 0) * 0.01;
    const metaCritDmg = Math.min(5, (meta && meta.talents && meta.talents.crit_dmg) || 0) * 0.05;
    const critChance = Math.min(0.95, (def.critRate || 0.08) + syn.critBonus + metaCritRate);
    const critMul = 2.0 + syn.critDmgBonus + metaCritDmg;
    const avgCritFactor = 1 + critChance * (critMul - 1);

    // 2. 补全多发散射、穿透、AOE范围、持续毒伤、控制与护盾经济价值
    const shotCount =
      (def.shotCount || 1) +
      (perks && perks.doubleAmericano && (item.type === "americano" || item.type === "cold_brew_cannon") ? 1 : 0);
    const pierce = (def.pierce || 1) + syn.pierceBonus + ((perks && perks.bonusPierce) || 0);
    const pierceFactor = def.behavior === "boomerang" ? 2.6 : 1 + Math.min(4, Math.max(0, pierce - 1)) * 0.45;
    const aoeFactor =
      def.behavior === "bomb"
        ? 2.25 * (1 + ((perks && perks.blastBoost) || 0) * 0.5)
        : def.behavior === "shockwave"
        ? 2.1 * (1 + syn.controlBonus * 0.4)
        : 1;

    const directDps = def.baseDamage * tierMul * metaMul * (1 + syn.dmgBonus) * avgCritFactor * shotCount * pierceFactor * aoeFactor * rate;

    // 持续毒伤（按目标平均存活 2.8 秒折算有效 DPS）
    const poisonDpsVal = def.poisonDps
      ? def.poisonDps * tierMul * metaMul * (1 + syn.dmgBonus) * (1 + syn.poisonBonus) * 0.85
      : 0;

    // 护盾与控制功能价值
    const shieldVal = def.shieldGain
      ? def.shieldGain * tierMul * (1 + syn.shieldBonus) * rate * 0.55
      : 0;
    const controlVal = def.slowFactor ? def.slowFactor * 22 * (1 + syn.controlBonus) : 0;
    const ecoVal = getEconomyWavePayout(item, perks, meta, roleId) * 2.1;

    return directDps + poisonDpsVal + shieldVal + controlVal + ecoVal;
  }

  function evaluateLayoutScore(placedList, unlockedGrid, perks, meta, roleId) {
    const bundle = computeSynergyBundle(placedList, perks, meta, roleId);
    const syn = bundle.byItemId;
    let score = 0;
    const occupied = {};

    for (let i = 0; i < placedList.length; i++) {
      const it = placedList[i];
      score += estimateItemCombatScore(it, syn[it.id], perks, meta, roleId);
      const coords = getItemOccupiedCoords(it);
      for (let k = 0; k < coords.length; k++) {
        occupied[coords[k][0] + "," + coords[k][1]] = true;
      }
    }

    // 留出连续空槽的整洁加分
    let freeAdjPairs = 0;
    let free2x2 = 0;
    for (let r = 0; r < 5; r++) {
      for (let c = 0; c < 5; c++) {
        if (!unlockedGrid[r][c] || occupied[r + "," + c]) continue;
        if (c + 1 < 5 && unlockedGrid[r][c + 1] && !occupied[r + "," + (c + 1)]) {
          freeAdjPairs++;
        }
        if (r + 1 < 5 && unlockedGrid[r + 1][c] && !occupied[r + 1 + "," + c]) {
          freeAdjPairs++;
        }
        if (
          r + 1 < 5 &&
          c + 1 < 5 &&
          unlockedGrid[r][c + 1] &&
          unlockedGrid[r + 1][c] &&
          unlockedGrid[r + 1][c + 1] &&
          !occupied[r + "," + (c + 1)] &&
          !occupied[r + 1 + "," + c] &&
          !occupied[r + 1 + "," + (c + 1)]
        ) {
          free2x2++;
        }
      }
    }
    score += freeAdjPairs * 1.4 + free2x2 * 5.2;
    return score;
  }

  function findMergePair(items) {
    for (let i = 0; i < items.length; i++) {
      for (let j = i + 1; j < items.length; j++) {
        if (
          items[i].type === items[j].type &&
          items[i].level === items[j].level &&
          items[i].level < 5
        ) {
          return [items[i], items[j]];
        }
      }
    }
    return null;
  }

  function solveSmartLayout(unlockedGrid, items, perks, meta, roleId, maxNodesOverride) {
    if (!items || items.length === 0) return null;
    const currentScore = evaluateLayoutScore(items, unlockedGrid, perks, meta, roleId);

    const sorted = items.slice().sort(function (a, b) {
      const ca = WEAPONS_DB[a.type].cells.length;
      const cb = WEAPONS_DB[b.type].cells.length;
      if (cb !== ca) return cb - ca;
      return b.level - a.level;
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
    let visitedNodes = 0;
    const MAX_NODES = maxNodesOverride || 900;
    const working = [];

    function dfs(idx) {
      if (visitedNodes > MAX_NODES) return;
      visitedNodes++;

      if (idx === sorted.length) {
        const sc = evaluateLayoutScore(working, unlockedGrid, perks, meta, roleId);
        if (sc > bestScore) {
          bestScore = sc;
          bestLayout = working.map(function (w) {
            return {
              id: w.id,
              type: w.type,
              level: w.level,
              r: w.r,
              c: w.c,
              rotation: w.rotation,
              investedGold: w.investedGold
            };
          });
        }
        return;
      }

      const item = sorted[idx];
      const rotOptions = [];
      const seenSig = {};
      for (let rot = 0; rot < 4; rot++) {
        const cells = getRotatedCells(item.type, rot);
        const sig = cellsSignature(cells);
        if (!seenSig[sig]) {
          seenSig[sig] = true;
          rotOptions.push({ rot: rot, cells: cells });
        }
      }

      for (let ro = 0; ro < rotOptions.length; ro++) {
        const cells = rotOptions[ro].cells;
        const rot = rotOptions[ro].rot;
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

            for (let k = 0; k < cells.length; k++) {
              board[r + cells[k][0]][c + cells[k][1]] = true;
            }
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
            for (let k = 0; k < cells.length; k++) {
              board[r + cells[k][0]][c + cells[k][1]] = false;
            }
            if (visitedNodes > MAX_NODES) return;
          }
        }
      }
    }

    dfs(0);
    return bestLayout
      ? { layout: bestLayout, oldScore: currentScore, newScore: bestScore }
      : null;
  }

  /* ==================== 线段-圆连续碰撞检测（防 2x 倍速穿模） ==================== */
  function distToSegmentSq(px, py, ax, ay, bx, by) {
    const abx = bx - ax;
    const aby = by - ay;
    const apx = px - ax;
    const apy = py - ay;
    const abLenSq = abx * abx + aby * aby;
    if (abLenSq <= 1e-6) {
      return apx * apx + apy * apy;
    }
    let t = (apx * abx + apy * aby) / abLenSq;
    if (t < 0) t = 0;
    else if (t > 1) t = 1;
    const cx = ax + abx * t - px;
    const cy = ay + aby * t - py;
    return cx * cx + cy * cy;
  }

  /* ==================== 确定性战斗模拟内核 ==================== */
  function getTurretPosition(idx, total) {
    const count = Math.max(1, total);
    const x = ((idx + 0.5) / count) * (WORLD_W - 40) + 20;
    return { x: x, y: DESK_LINE_Y + 18 };
  }

  function createBattleSim(snapshot, options) {
    const opts = options || {};
    const recordEvents = !!opts.recordEvents;
    const wave = Math.max(1, Number(snapshot.wave) || 1);
    const seed = (Number(snapshot.seed) >>> 0) || (wave * 2654435761) >>> 0;
    const roleId = snapshot.roleId || "coder";
    const items = (snapshot.items || []).map(function (it, idx) {
      return {
        id: it.id || "item_" + idx,
        type: it.type,
        level: Math.max(1, Math.min(5, it.level || 1)),
        r: it.r || 0,
        c: it.c || 0,
        rotation: it.rotation || 0
      };
    });
    const perks = snapshot.perks ? JSON.parse(JSON.stringify(snapshot.perks)) : {};
    const meta = snapshot.meta ? JSON.parse(JSON.stringify(snapshot.meta)) : { talents: {}, weaponStars: {} };

    const rng = createRng(seed);
    const hasher = createEventHasher();
    const plan = Catalog.buildWavePlan(wave);
    const synBundle = computeSynergyBundle(items, perks, meta, roleId);
    const synMap = synBundle.byItemId;

    const maxHp = Math.max(40, Number(snapshot.maxHp) || 100);
    let hp = Math.max(1, Math.min(maxHp, Number(snapshot.hp) || maxHp));
    const maxShieldCap = Math.round(
      maxHp * (1.25 + Math.min(5, (meta.talents && meta.talents.max_shield) || 0) * 0.1)
    );
    const roleShield = roleId === "qa" ? 18 : 0;
    const metaStartShield = Math.min(5, (meta.talents && meta.talents.max_shield) || 0) * 4;
    let shield = Math.min(
      maxShieldCap,
      (Number(snapshot.shield) || 0) + (perks.startShield || 0) + roleShield + metaStartShield
    );

    const events = recordEvents ? [] : null;
    const stats = {
      wave: wave,
      seed: seed,
      roleId: roleId,
      outcome: "running",
      ticks: 0,
      durationSec: 0,
      goldEarned: 0,
      damageTotal: 0,
      shieldGenerated: shield,
      damageTaken: 0,
      damageBlockedByShield: 0,
      damageByCategory: { single: 0, aoe: 0, dot: 0, control: 0 },
      damageByItemId: {},
      damageTakenByEnemyType: {},
      enemiesSpawnedByType: {},
      enemiesKilledByType: {},
      synergySummary: {
        activeSets: synBundle.activeSets
      }
    };

    for (let i = 0; i < items.length; i++) {
      const it = items[i];
      const def = WEAPONS_DB[it.type];
      stats.damageByItemId[it.id] = {
        id: it.id,
        type: it.type,
        name: def ? def.shortName : it.type,
        emoji: def ? def.emoji : "📦",
        level: it.level,
        category: def ? def.category : "single",
        total: 0,
        direct: 0,
        dot: 0,
        crits: 0,
        shots: 0,
        kills: 0,
        shield: 0
      };
    }

    const state = {
      finished: false,
      outcome: "running",
      tick: 0,
      elapsed: 0,
      hp: hp,
      maxHp: maxHp,
      shield: shield,
      maxShieldCap: maxShieldCap,
      spawnIdx: 0,
      nextEnemyUid: 1,
      enemies: [],
      bullets: [],
      bombs: [],
      weaponTimers: {},
      weaponRecoils: {}
    };

    for (let i = 0; i < items.length; i++) {
      const it = items[i];
      const def = WEAPONS_DB[it.type];
      if (def) {
        state.weaponTimers[it.id] = def.cooldown * (0.55 + (i % 3) * 0.14);
        state.weaponRecoils[it.id] = 0;
      }
    }

    function emitEvent(type, data) {
      hasher.feedStr(type);
      hasher.feedNum(state.tick);
      if (data) {
        if (data.itemId !== undefined) hasher.feedStr(String(data.itemId));
        if (data.enemyUid !== undefined) hasher.feedNum(data.enemyUid);
        if (data.dmg !== undefined) hasher.feedNum(data.dmg);
        if (data.x !== undefined) hasher.feedNum(data.x);
        if (data.y !== undefined) hasher.feedNum(data.y);
        if (data.kind !== undefined) hasher.feedStr(String(data.kind));
      }
      if (events) {
        events.push(Object.assign({ tick: state.tick, type: type }, data || {}));
      }
    }

    emitEvent("wave_start", { kind: roleId, dmg: wave, x: seed % 1000 });

    function spawnEnemy(typeId, hpScale, customX, customY) {
      const def = ENEMIES_DB[typeId];
      if (!def) return;
      const margin = def.radius + 14;
      const x =
        customX !== undefined
          ? Math.max(margin, Math.min(WORLD_W - margin, customX))
          : margin + rng.next() * Math.max(40, WORLD_W - margin * 2);
      const y = customY !== undefined ? customY : SPAWN_Y;
      const enMaxHp = Math.max(1, Math.round(def.hp * hpScale));
      const uid = state.nextEnemyUid++;
      const enemy = {
        uid: uid,
        type: typeId,
        name: def.name,
        emoji: def.emoji,
        x: x,
        y: y,
        hp: enMaxHp,
        maxHp: enMaxHp,
        speed: def.speed,
        radius: def.radius,
        damage: def.damage,
        gold: def.gold,
        color: def.color,
        dasher: !!def.dasher,
        splitter: !!def.splitter,
        isBoss: !!def.isBoss,
        phase: rng.next() * 6.28,
        poisonTimer: 0,
        poisonDps: 0,
        poisonTickAcc: 0,
        poisonSourceId: null,
        slowTimer: 0,
        slowFactor: 0,
        deskHitCd: 0,
        summonTimer: 3.6
      };
      state.enemies.push(enemy);
      stats.enemiesSpawnedByType[typeId] = (stats.enemiesSpawnedByType[typeId] || 0) + 1;
      emitEvent("spawn", { enemyUid: uid, kind: typeId, x: x, y: y, dmg: enMaxHp });
    }

    function findNearestEnemy(fromX, fromY) {
      let best = null;
      let bestDistSq = Infinity;
      for (let i = 0; i < state.enemies.length; i++) {
        const en = state.enemies[i];
        if (en.hp <= 0) continue;
        const dx = en.x - fromX;
        const dy = en.y - fromY;
        const dSq = dx * dx + dy * dy;
        if (dSq < bestDistSq) {
          bestDistSq = dSq;
          best = en;
        }
      }
      return best;
    }

    function findFrontmostEnemy() {
      let best = null;
      let maxY = -Infinity;
      for (let i = 0; i < state.enemies.length; i++) {
        const en = state.enemies[i];
        if (en.hp > 0 && en.y > maxY) {
          maxY = en.y;
          best = en;
        }
      }
      return best;
    }

    function findDenseClusterTarget() {
      if (state.enemies.length === 0) return null;
      let best = null;
      let bestScore = -1;
      for (let i = 0; i < state.enemies.length; i++) {
        const a = state.enemies[i];
        if (a.hp <= 0) continue;
        let neighbors = 0;
        for (let j = 0; j < state.enemies.length; j++) {
          const b = state.enemies[j];
          if (b.hp <= 0) continue;
          const dx = b.x - a.x;
          const dy = b.y - a.y;
          if (dx * dx + dy * dy < 68 * 68) {
            neighbors += b.isBoss ? 3 : 1;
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
      const tierMul = (TIER_INFO[item.level] || TIER_INFO[1]).dmgMul;
      const metaMul = MetaHelper.getEffectiveMetaDamageMul(item.type, meta);
      const syn = synMap[item.id] || { dmgBonus: 0, critBonus: 0, critDmgBonus: 0 };
      const shieldScale =
        def.synergyNotes && def.synergyNotes.indexOf("shield_to_dmg") !== -1
          ? Math.min(0.32, state.shield / Math.max(80, state.maxHp))
          : 0;
      const rawDmg = def.baseDamage * tierMul * metaMul * (1 + syn.dmgBonus + shieldScale);
      const metaCritRate = Math.min(5, (meta.talents && meta.talents.crit_dmg) || 0) * 0.01;
      const metaCritDmg = Math.min(5, (meta.talents && meta.talents.crit_dmg) || 0) * 0.05;
      const critChance = Math.min(0.95, (def.critRate || 0.08) + syn.critBonus + metaCritRate);
      const isCrit = rng.next() < critChance;
      const critMul = 2.0 + syn.critDmgBonus + metaCritDmg;
      return {
        dmg: Math.max(1, Math.round(isCrit ? rawDmg * critMul : rawDmg)),
        isCrit: isCrit
      };
    }

    function recordDamageStat(itemId, dmg, category, isDot, isCrit) {
      stats.damageTotal += dmg;
      stats.damageByCategory[category] = (stats.damageByCategory[category] || 0) + dmg;
      const itemStat = stats.damageByItemId[itemId];
      if (itemStat) {
        itemStat.total += dmg;
        if (isDot) itemStat.dot += dmg;
        else itemStat.direct += dmg;
        if (isCrit) itemStat.crits += 1;
      }
    }

    function handleEnemyDeath(en, killerItemId) {
      stats.goldEarned += en.gold;
      stats.enemiesKilledByType[en.type] = (stats.enemiesKilledByType[en.type] || 0) + 1;
      if (killerItemId && stats.damageByItemId[killerItemId]) {
        stats.damageByItemId[killerItemId].kills += 1;
      }
      emitEvent("kill", { enemyUid: en.uid, itemId: killerItemId, kind: en.type, x: en.x, y: en.y, dmg: en.gold });

      if (en.splitter) {
        const miniScale = Math.max(1, en.maxHp / ENEMIES_DB.voice.hp);
        spawnEnemy("voice_mini", miniScale, en.x - 14, en.y);
        spawnEnemy("voice_mini", miniScale, en.x + 14, en.y);
        emitEvent("split", { enemyUid: en.uid, x: en.x, y: en.y });
      }

      if (en.poisonTimer > 0 && perks.poisonExplode) {
        const splashDmg = Math.max(8, Math.round(en.poisonDps * 1.4));
        emitEvent("shockwave", { kind: "poison_splash", x: en.x, y: en.y, dmg: 48 });
        for (let i = 0; i < state.enemies.length; i++) {
          const other = state.enemies[i];
          if (other.uid !== en.uid && other.hp > 0) {
            const dx = other.x - en.x;
            const dy = other.y - en.y;
            if (dx * dx + dy * dy < 48 * 48) {
              other.poisonTimer = Math.max(other.poisonTimer, 3.2);
              other.poisonDps = Math.max(other.poisonDps, en.poisonDps);
              other.poisonSourceId = en.poisonSourceId || killerItemId;
              applyDamageToEnemy(other, splashDmg, false, other.poisonSourceId, "dot", true);
            }
          }
        }
      }
    }

    function applyDamageToEnemy(en, dmg, isCrit, sourceItemId, category, isDot) {
      if (en.hp <= 0) return;
      const actualDmg = Math.min(en.hp, Math.max(1, Math.round(dmg)));
      en.hp -= actualDmg;
      recordDamageStat(sourceItemId, actualDmg, category || "single", !!isDot, !!isCrit);
      emitEvent(isDot ? "dot" : "hit", {
        itemId: sourceItemId,
        enemyUid: en.uid,
        dmg: actualDmg,
        x: en.x,
        y: en.y,
        kind: isCrit ? "crit" : category || "single"
      });
      if (en.hp <= 0) {
        handleEnemyDeath(en, sourceItemId);
      }
    }

    function fireWeapon(item, idx, totalItems) {
      const def = WEAPONS_DB[item.type];
      if (!def) return;
      const origin = getTurretPosition(idx, totalItems);
      state.weaponRecoils[item.id] = 1.0;
      const itemStat = stats.damageByItemId[item.id];
      if (itemStat) itemStat.shots += 1;

      const syn = synMap[item.id] || {
        dmgBonus: 0,
        pierceBonus: 0,
        poisonBonus: 0,
        shieldBonus: 0,
        controlBonus: 0
      };
      const extraPierce = (perks.bonusPierce || 0) + (syn.pierceBonus || 0);
      const behavior = def.behavior || "bullet";

      if (behavior === "coin_toss") {
        const target = findNearestEnemy(origin.x, origin.y);
        emitEvent("fire", { itemId: item.id, kind: item.type, x: origin.x, y: origin.y });
        if (!target) return;
        const ang = Math.atan2(target.y - origin.y, target.x - origin.x);
        const roll = rollDamageAndCrit(item, def);
        state.bullets.push({
          kind: "coin",
          sourceId: item.id,
          category: "single",
          x: origin.x,
          y: origin.y,
          prevX: origin.x,
          prevY: origin.y,
          vx: Math.cos(ang) * 295,
          vy: Math.sin(ang) * 295,
          r: 5,
          dmg: roll.dmg,
          isCrit: roll.isCrit,
          pierce: 1 + extraPierce,
          hitIds: {},
          color: def.color
        });
        return;
      }

      if (behavior === "arc_zap") {
        const target = findNearestEnemy(origin.x, origin.y);
        if (!target) return;
        const roll = rollDamageAndCrit(item, def);
        emitEvent("fire", { itemId: item.id, kind: item.type, x: origin.x, y: origin.y });
        emitEvent("shockwave", { kind: "arc", x: target.x, y: target.y, dmg: 22 });
        applyDamageToEnemy(target, roll.dmg, roll.isCrit, item.id, def.category, false);
        return;
      }

      if (state.enemies.length === 0) return;

      emitEvent("fire", { itemId: item.id, kind: item.type, x: origin.x, y: origin.y });

      if (behavior === "spread") {
        const target = findNearestEnemy(origin.x, origin.y) || { x: origin.x, y: 40 };
        const baseAng = Math.atan2(target.y - origin.y, target.x - origin.x);
        const extraShot =
          perks.doubleAmericano && (item.type === "americano" || item.type === "cold_brew_cannon") ? 1 : 0;
        const count = (def.shotCount || 2) + extraShot;
        const spread = 0.16;
        for (let k = 0; k < count; k++) {
          const ang = baseAng + (k - (count - 1) / 2) * spread;
          const roll = rollDamageAndCrit(item, def);
          state.bullets.push({
            kind: item.type === "sticky_note" ? "note" : "ice",
            sourceId: item.id,
            category: def.category || "single",
            x: origin.x,
            y: origin.y,
            prevX: origin.x,
            prevY: origin.y,
            vx: Math.cos(ang) * 290,
            vy: Math.sin(ang) * 290,
            r: 4.5,
            dmg: roll.dmg,
            isCrit: roll.isCrit,
            pierce: (def.pierce || 1) + extraPierce,
            hitIds: {},
            color: def.color
          });
        }
        return;
      }

      if (behavior === "keycap" || behavior === "bullet" || behavior === "laser_bolt" || behavior === "pierce_beam" || behavior === "shield_bolt") {
        const target = findNearestEnemy(origin.x, origin.y);
        if (!target) return;

        if (def.shieldGain) {
          const shieldAdd = Math.round(
            def.shieldGain *
              (TIER_INFO[item.level] || TIER_INFO[1]).dmgMul *
              MetaHelper.getEffectiveMetaDamageMul(item.type, meta) *
              (1 + syn.shieldBonus)
          );
          const actualAdd = Math.min(state.maxShieldCap - state.shield, shieldAdd);
          state.shield = Math.min(state.maxShieldCap, state.shield + shieldAdd);
          if (actualAdd > 0) {
            stats.shieldGenerated += actualAdd;
            if (itemStat) itemStat.shield += actualAdd;
          }
          emitEvent("shield", { itemId: item.id, dmg: shieldAdd, x: origin.x, y: origin.y });
        }

        const ang = Math.atan2(target.y - origin.y, target.x - origin.x);
        const roll = rollDamageAndCrit(item, def);
        const keys = ["ESC", "CTRL", "Z", "DEL", "F5", "TAB"];
        const speed = behavior === "laser_bolt" || behavior === "pierce_beam" ? 410 : behavior === "keycap" ? 370 : 335;
        state.bullets.push({
          kind: behavior === "keycap" ? "keycap" : behavior === "laser_bolt" || behavior === "pierce_beam" ? "laser" : "bullet",
          label: behavior === "keycap" ? keys[rng.int(0, keys.length - 1)] : "",
          sourceId: item.id,
          category: def.category || "single",
          x: origin.x,
          y: origin.y,
          prevX: origin.x,
          prevY: origin.y,
          vx: Math.cos(ang) * speed,
          vy: Math.sin(ang) * speed,
          r: behavior === "pierce_beam" ? 8 : 6,
          dmg: roll.dmg,
          isCrit: roll.isCrit,
          pierce: (def.pierce || 1) + extraPierce,
          hitIds: {},
          color: roll.isCrit ? "#fde047" : def.color
        });
        return;
      }

      if (behavior === "boomerang") {
        const shieldAdd = Math.round(
          (def.shieldGain || 10) *
            (TIER_INFO[item.level] || TIER_INFO[1]).dmgMul *
            MetaHelper.getEffectiveMetaDamageMul(item.type, meta) *
            (1 + syn.shieldBonus)
        );
        const actualAdd = Math.min(state.maxShieldCap - state.shield, shieldAdd);
        state.shield = Math.min(state.maxShieldCap, state.shield + shieldAdd);
        if (actualAdd > 0) {
          stats.shieldGenerated += actualAdd;
          if (itemStat) itemStat.shield += actualAdd;
        }
        emitEvent("shield", { itemId: item.id, dmg: shieldAdd, x: origin.x, y: origin.y });

        const target = findDenseClusterTarget() || { x: origin.x, y: 55 };
        const ang = Math.atan2(42 - origin.y, target.x - origin.x);
        const roll = rollDamageAndCrit(item, def);
        state.bullets.push({
          kind: "pan",
          sourceId: item.id,
          category: "aoe",
          x: origin.x,
          y: origin.y,
          prevX: origin.x,
          prevY: origin.y,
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
          color: def.color
        });
        return;
      }

      if (behavior === "homing_poison") {
        const target = findNearestEnemy(origin.x, origin.y);
        if (!target) return;
        const ang = Math.atan2(target.y - origin.y, target.x - origin.x);
        const roll = rollDamageAndCrit(item, def);
        const poisonDps = Math.max(
          1,
          Math.round(
            (def.poisonDps || 6) *
              (TIER_INFO[item.level] || TIER_INFO[1]).dmgMul *
              MetaHelper.getEffectiveMetaDamageMul(item.type, meta) *
              (1 + syn.dmgBonus) *
              (1 + syn.poisonBonus)
          )
        );
        state.bullets.push({
          kind: "cactus",
          sourceId: item.id,
          category: "dot",
          targetUid: target.uid,
          x: origin.x,
          y: origin.y,
          prevX: origin.x,
          prevY: origin.y,
          vx: Math.cos(ang) * 255,
          vy: Math.sin(ang) * 255,
          r: 5,
          dmg: roll.dmg,
          isCrit: roll.isCrit,
          poisonDps: poisonDps,
          pierce: (def.pierce || 1) + extraPierce,
          hitIds: {},
          color: def.color
        });
        return;
      }

      if (behavior === "shockwave") {
        const front = findFrontmostEnemy();
        if (!front) return;
        if (def.shieldGain) {
          const shieldAdd = Math.round(
            def.shieldGain *
              (TIER_INFO[item.level] || TIER_INFO[1]).dmgMul *
              MetaHelper.getEffectiveMetaDamageMul(item.type, meta) *
              (1 + syn.shieldBonus)
          );
          const actualAdd = Math.min(state.maxShieldCap - state.shield, shieldAdd);
          state.shield = Math.min(state.maxShieldCap, state.shield + shieldAdd);
          if (actualAdd > 0) {
            stats.shieldGenerated += actualAdd;
            if (itemStat) itemStat.shield += actualAdd;
          }
          emitEvent("shield", { itemId: item.id, dmg: shieldAdd, x: origin.x, y: origin.y });
        }

        const radius = Math.round((def.aoeRadius || 82) * (1 + syn.controlBonus));
        const kb = (def.knockback || 24) * (1 + syn.controlBonus);
        const roll = rollDamageAndCrit(item, def);
        emitEvent("shockwave", { kind: item.type, x: front.x, y: front.y, dmg: radius });

        for (let i = state.enemies.length - 1; i >= 0; i--) {
          const en = state.enemies[i];
          if (en.hp <= 0) continue;
          const dx = en.x - front.x;
          const dy = en.y - front.y;
          const reach = radius + en.radius;
          if (dx * dx + dy * dy <= reach * reach) {
            en.slowTimer = 2.5;
            en.slowFactor = Math.min(0.75, (def.slowFactor || 0.35) * (1 + syn.controlBonus * 0.45));
            const pushMul = en.isBoss ? 0.25 : 1;
            en.y = Math.max(28, en.y - kb * pushMul);
            applyDamageToEnemy(en, roll.dmg, roll.isCrit, item.id, "control", false);
          }
        }
        return;
      }

      if (behavior === "bomb") {
        const cluster = findDenseClusterTarget();
        if (!cluster) return;
        const roll = rollDamageAndCrit(item, def);
        state.bombs.push({
          sourceId: item.id,
          startX: origin.x,
          startY: origin.y,
          targetX: cluster.x,
          targetY: cluster.y,
          t: 0,
          duration: 0.46,
          dmg: roll.dmg,
          isCrit: roll.isCrit,
          blastR: Math.round((def.blastRadius || 62) * (1 + (perks.blastBoost || 0)))
        });
      }
    }

    function finalize(outcome) {
      state.finished = true;
      state.outcome = outcome;
      stats.outcome = outcome;
      stats.ticks = state.tick;
      stats.durationSec = Number((state.tick * FIXED_DT).toFixed(2));
      stats.endHp = Math.max(0, Math.round(state.hp));
      stats.endShield = Math.max(0, Math.round(state.shield));

      if (outcome === "victory") {
        let waveHeal = 15;
        let ecoGold = 0;
        for (let i = 0; i < items.length; i++) {
          const def = WEAPONS_DB[items[i].type];
          if (def && def.waveHeal) waveHeal += def.waveHeal * items[i].level;
          ecoGold += getEconomyWavePayout(items[i], perks, meta, roleId);
        }
        const goldMul = 1 + (perks.goldBoost ? perks.goldBoost * 0.3 : 0);
        const clearGold = Math.round(plan.clearGold * goldMul) + (roleId === "ops" ? 6 : 0);
        stats.waveClearGold = clearGold;
        stats.economyGold = ecoGold;
        stats.goldEarned += clearGold + ecoGold;
        stats.waveHeal = waveHeal;
      }

      emitEvent(outcome === "victory" ? "wave_clear" : "defeat", {
        dmg: Math.round(state.hp),
        x: stats.damageTotal,
        y: stats.goldEarned
      });
      stats.eventHash = hasher.digest();
    }

    function step() {
      if (state.finished) return true;

      state.tick += 1;
      state.elapsed += FIXED_DT;

      // 1. 按波次时间表刷怪
      while (state.spawnIdx < plan.spawns.length && state.elapsed >= plan.spawns[state.spawnIdx].delay) {
        const sp = plan.spawns[state.spawnIdx];
        spawnEnemy(sp.type, sp.hpScale);
        state.spawnIdx += 1;
      }

      // 2. 背包武器冷却推进与自动开火
      const globalSpd = perks.globalSpeed || 0;
      for (let i = 0; i < items.length; i++) {
        const it = items[i];
        const def = WEAPONS_DB[it.type];
        if (!def) continue;
        const syn = synMap[it.id] || { speedBonus: 0 };
        const rate = 1 + syn.speedBonus + globalSpd;
        state.weaponTimers[it.id] = (state.weaponTimers[it.id] || 0) + FIXED_DT * rate;
        if (state.weaponRecoils[it.id] > 0) {
          state.weaponRecoils[it.id] = Math.max(0, state.weaponRecoils[it.id] - FIXED_DT * 6);
        }
        if (state.weaponTimers[it.id] >= def.cooldown) {
          state.weaponTimers[it.id] -= def.cooldown;
          fireWeapon(it, i, items.length);
        }
      }

      // 3. 更新抛投炸弹
      for (let i = state.bombs.length - 1; i >= 0; i--) {
        const b = state.bombs[i];
        b.t += FIXED_DT / b.duration;
        if (b.t >= 1) {
          state.bombs.splice(i, 1);
          emitEvent("explosion", {
            itemId: b.sourceId,
            x: b.targetX,
            y: b.targetY,
            dmg: b.blastR
          });
          for (let k = state.enemies.length - 1; k >= 0; k--) {
            const en = state.enemies[k];
            if (en.hp <= 0) continue;
            const dx = en.x - b.targetX;
            const dy = en.y - b.targetY;
            const reach = b.blastR + en.radius;
            if (dx * dx + dy * dy <= reach * reach) {
              applyDamageToEnemy(en, b.dmg, b.isCrit, b.sourceId, "aoe", false);
            }
          }
        }
      }

      // 4. 更新弹幕与线段-圆连续碰撞检测
      for (let i = state.bullets.length - 1; i >= 0; i--) {
        const bl = state.bullets[i];

        if (bl.kind === "cactus") {
          let target = null;
          for (let m = 0; m < state.enemies.length; m++) {
            if (state.enemies[m].uid === bl.targetUid && state.enemies[m].hp > 0) {
              target = state.enemies[m];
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
            const nextAng = cur + diff * Math.min(1, FIXED_DT * 8.5);
            const spd = Math.hypot(bl.vx, bl.vy);
            bl.vx = Math.cos(nextAng) * spd;
            bl.vy = Math.sin(nextAng) * spd;
          }
        } else if (bl.kind === "pan") {
          bl.spin += FIXED_DT * 15;
          if (!bl.returning && (bl.y <= 38 || bl.x <= 18 || bl.x >= WORLD_W - 18)) {
            bl.returning = true;
            bl.hitIds = {};
          }
          if (bl.returning) {
            const ang = Math.atan2(bl.originY - bl.y, bl.originX - bl.x);
            bl.vx = Math.cos(ang) * 245;
            bl.vy = Math.sin(ang) * 245;
            if (Math.hypot(bl.originX - bl.x, bl.originY - bl.y) < 18) {
              state.bullets.splice(i, 1);
              continue;
            }
          }
        }

        bl.prevX = bl.x;
        bl.prevY = bl.y;
        bl.x += bl.vx * FIXED_DT;
        bl.y += bl.vy * FIXED_DT;

        if (bl.x < -30 || bl.x > WORLD_W + 30 || bl.y < -35 || bl.y > WORLD_H + 35) {
          state.bullets.splice(i, 1);
          continue;
        }

        let removed = false;
        for (let k = state.enemies.length - 1; k >= 0; k--) {
          const en = state.enemies[k];
          if (en.hp <= 0 || bl.hitIds[en.uid]) continue;
          const reach = en.radius + bl.r;
          if (distToSegmentSq(en.x, en.y, bl.prevX, bl.prevY, bl.x, bl.y) <= reach * reach) {
            bl.hitIds[en.uid] = true;
            if (bl.kind === "cactus") {
              en.poisonTimer = 4.0;
              en.poisonDps = Math.max(en.poisonDps, bl.poisonDps);
              en.poisonSourceId = bl.sourceId;
            }
            applyDamageToEnemy(en, bl.dmg, bl.isCrit, bl.sourceId, bl.category, false);
            bl.pierce -= 1;
            if (bl.pierce <= 0) {
              state.bullets.splice(i, 1);
              removed = true;
              break;
            }
          }
        }
        if (removed) continue;
      }

      // 5. 更新怪物移动、毒伤、Boss召唤与防线碰撞
      for (let i = state.enemies.length - 1; i >= 0; i--) {
        const en = state.enemies[i];
        if (en.hp <= 0) {
          state.enemies.splice(i, 1);
          continue;
        }

        if (en.poisonTimer > 0) {
          en.poisonTimer -= FIXED_DT;
          en.poisonTickAcc += FIXED_DT;
          if (en.poisonTickAcc >= 0.5) {
            en.poisonTickAcc -= 0.5;
            const tickDmg = Math.max(1, Math.round(en.poisonDps * 0.5));
            applyDamageToEnemy(en, tickDmg, false, en.poisonSourceId, "dot", true);
            if (en.hp <= 0) {
              state.enemies.splice(i, 1);
              continue;
            }
          }
        }

        if (en.slowTimer > 0) en.slowTimer = Math.max(0, en.slowTimer - FIXED_DT);
        if (en.deskHitCd > 0) en.deskHitCd = Math.max(0, en.deskHitCd - FIXED_DT);

        if (en.isBoss) {
          en.summonTimer -= FIXED_DT;
          if (en.summonTimer <= 0) {
            en.summonTimer = 4.6;
            const minionScale = Math.pow(1.2, wave - 1);
            spawnEnemy("bug", minionScale, en.x - 28, en.y + 14);
            spawnEnemy("doc", minionScale, en.x + 28, en.y + 14);
          }
        }

        const spdMul = en.slowTimer > 0 ? 1 - en.slowFactor : 1;
        en.phase += FIXED_DT * 5;
        if (en.dasher) {
          en.x += Math.sin(en.phase * 1.4) * 42 * FIXED_DT * spdMul;
          en.x = Math.max(en.radius + 6, Math.min(WORLD_W - en.radius - 6, en.x));
        }
        en.y += en.speed * spdMul * FIXED_DT;

        if (en.y + en.radius >= DESK_LINE_Y) {
          en.y = DESK_LINE_Y - en.radius - (en.isBoss ? 12 : 28);
          if (en.deskHitCd <= 0) {
            en.deskHitCd = 1.05;
            let dmgLeft = en.damage;
            if (state.shield > 0) {
              const absorbed = Math.min(state.shield, dmgLeft);
              state.shield -= absorbed;
              dmgLeft -= absorbed;
              stats.damageBlockedByShield += absorbed;
              emitEvent("desk_shield", { enemyUid: en.uid, dmg: absorbed, x: en.x, y: DESK_LINE_Y });
            }
            if (dmgLeft > 0) {
              state.hp = Math.max(0, state.hp - dmgLeft);
              stats.damageTaken += dmgLeft;
              stats.damageTakenByEnemyType[en.type] =
                (stats.damageTakenByEnemyType[en.type] || 0) + dmgLeft;
              emitEvent("desk_hit", {
                enemyUid: en.uid,
                kind: en.type,
                dmg: dmgLeft,
                x: en.x,
                y: DESK_LINE_Y
              });
            }
            if (state.hp <= 0) {
              finalize("defeat");
              return true;
            }
          }
        }
      }

      // 6. 检查胜利或超时保护
      if (state.spawnIdx >= plan.spawns.length && state.enemies.length === 0) {
        finalize("victory");
        return true;
      }
      if (state.tick >= MAX_SIM_TICKS) {
        finalize("defeat");
        return true;
      }
      return false;
    }

    function runToEnd() {
      while (!state.finished) {
        step();
      }
      return getResult();
    }

    function getResult() {
      return {
        outcome: state.outcome,
        wave: wave,
        seed: seed,
        eventHash: stats.eventHash || hasher.digest(),
        stats: stats,
        events: events
      };
    }

    return {
      WORLD_W: WORLD_W,
      WORLD_H: WORLD_H,
      DESK_LINE_Y: DESK_LINE_Y,
      FIXED_DT: FIXED_DT,
      plan: plan,
      synergyBundle: synBundle,
      state: state,
      stats: stats,
      events: events,
      step: step,
      runToEnd: runToEnd,
      getResult: getResult
    };
  }

  function simulateWave(snapshot, options) {
    return createBattleSim(snapshot, options).runToEnd();
  }

  return {
    WORLD_W: WORLD_W,
    WORLD_H: WORLD_H,
    DESK_LINE_Y: DESK_LINE_Y,
    SPAWN_Y: SPAWN_Y,
    FIXED_DT: FIXED_DT,
    createRng: createRng,
    getRotatedCells: getRotatedCells,
    isRotatable: isRotatable,
    getShapeBounds: getShapeBounds,
    getHubCell: getHubCell,
    getItemOccupiedCoords: getItemOccupiedCoords,
    findEvolutionRecipe: findEvolutionRecipe,
    findEvolutionPair: findEvolutionPair,
    getAmericanoSpeedBonus: getAmericanoSpeedBonus,
    getChargerDmgBonus: getChargerDmgBonus,
    getLuckyCatPayout: getLuckyCatPayout,
    getEconomyWavePayout: getEconomyWavePayout,
    computeSynergyBundle: computeSynergyBundle,
    computeSynergies: computeSynergies,
    estimateItemCombatScore: estimateItemCombatScore,
    evaluateLayoutScore: evaluateLayoutScore,
    findMergePair: findMergePair,
    solveSmartLayout: solveSmartLayout,
    buildWavePlan: Catalog.buildWavePlan,
    distToSegmentSq: distToSegmentSq,
    getTurretPosition: getTurretPosition,
    createBattleSim: createBattleSim,
    simulateWave: simulateWave
  };
});
