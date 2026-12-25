#!/usr/bin/env node
"use strict";

const fs = require("fs");
const path = require("path");
const Catalog = require("../catalog.js");
const Sim = require("../sim-engine.js");
const Diagnostics = require("../diagnostics.js");

const WEAPONS_DB = Catalog.WEAPONS_DB;
const SHOP_POOL = Catalog.SHOP_POOL_ORDER;

function createUnlockedGrid(full) {
  const g = [];
  for (let r = 0; r < 5; r++) {
    const row = [];
    for (let c = 0; c < 5; c++) {
      row.push(full ? true : r >= 1 && r <= 3 && c >= 1 && c <= 3);
    }
    g.push(row);
  }
  return g;
}

function canPlaceAt(board, cells, r, c) {
  for (let i = 0; i < cells.length; i++) {
    const nr = r + cells[i][0];
    const nc = c + cells[i][1];
    if (nr < 0 || nr >= 5 || nc < 0 || nc >= 5 || !board.unlocked[nr][nc] || board.occ[nr][nc]) {
      return false;
    }
  }
  return true;
}

function tryPlaceAnywhere(items, unlocked, newItem) {
  const occ = [
    [false, false, false, false, false],
    [false, false, false, false, false],
    [false, false, false, false, false],
    [false, false, false, false, false],
    [false, false, false, false, false]
  ];
  for (let i = 0; i < items.length; i++) {
    const coords = Sim.getItemOccupiedCoords(items[i]);
    for (let k = 0; k < coords.length; k++) {
      const rr = coords[k][0];
      const cc = coords[k][1];
      if (rr >= 0 && rr < 5 && cc >= 0 && cc < 5) {
        occ[rr][cc] = true;
      }
    }
  }
  const board = { unlocked: unlocked, occ: occ };
  for (let rot = 0; rot < 4; rot++) {
    const cells = Sim.getRotatedCells(newItem.type, rot);
    for (let r = 0; r < 5; r++) {
      for (let c = 0; c < 5; c++) {
        if (canPlaceAt(board, cells, r, c)) {
          return Object.assign({}, newItem, { r: r, c: c, rotation: rot });
        }
      }
    }
  }
  return null;
}

function unlockNextCells(unlocked, count) {
  let left = count;
  const dirs = [
    [-1, 0],
    [1, 0],
    [0, -1],
    [0, 1]
  ];
  while (left > 0) {
    const cands = [];
    for (let r = 0; r < 5; r++) {
      for (let c = 0; c < 5; c++) {
        if (unlocked[r][c]) continue;
        let adj = false;
        for (let d = 0; d < dirs.length; d++) {
          const nr = r + dirs[d][0];
          const nc = c + dirs[d][1];
          if (nr >= 0 && nr < 5 && nc >= 0 && nc < 5 && unlocked[nr][nc]) adj = true;
        }
        if (adj) cands.push({ r: r, c: c, dist: Math.abs(r - 2) + Math.abs(c - 2) });
      }
    }
    if (cands.length === 0) break;
    cands.sort(function (a, b) {
      return a.dist - b.dist;
    });
    unlocked[cands[0].r][cands[0].c] = true;
    left--;
  }
}

/* ==================== 4 种商店购买与构筑策略 ==================== */
function scoreCandidateByStrategy(typeId, strategy, existingItems) {
  const def = WEAPONS_DB[typeId];
  if (!def) return 0;
  const cellsLen = def.cells.length;
  const baseScore = Sim.estimateItemCombatScore(
    { id: "cand", type: typeId, level: 1, r: 2, c: 2, rotation: 0 },
    { speedBonus: 0, dmgBonus: 0, critBonus: 0, critDmgBonus: 0, pierceBonus: 0, poisonBonus: 0, shieldBonus: 0, controlBonus: 0 },
    {},
    {},
    "coder"
  );
  let bonus = 1;
  if (strategy === "greedy_dps") {
    bonus = def.category === "single" || def.category === "aoe" ? 1.35 : 0.75;
  } else if (strategy === "synergy_focus") {
    const hasRecipe = existingItems.some(function (it) {
      return !!Sim.findEvolutionRecipe(it.type, typeId);
    });
    const sameTagCount = existingItems.filter(function (it) {
      const d = WEAPONS_DB[it.type];
      return d && d.tags && def.tags && d.tags.some(function (t) { return def.tags.indexOf(t) !== -1; });
    }).length;
    bonus = (hasRecipe ? 2.1 : 1) * (1 + sameTagCount * 0.25);
  } else if (strategy === "economy_first") {
    bonus = def.goldPerWave ? 2.4 : def.role === "synergy" ? 1.25 : 0.9;
  } else if (strategy === "balanced_defense") {
    bonus = def.shieldGain || def.slowFactor || def.category === "aoe" ? 1.45 : 1.0;
  }
  return (baseScore / Math.max(1, def.price)) * (1 / Math.sqrt(cellsLen)) * bonus;
}

function runCampaignWithStrategy(strategy, seed) {
  const rng = Sim.createRng(seed);
  const role = Catalog.ROLES_DB.coder;
  const unlocked = createUnlockedGrid(false);
  let uid = 1;
  let items = role.starterItems.map(function (st) {
    return { id: "s_" + uid++, type: st.type, level: st.level, r: st.r, c: st.c, rotation: st.rotation };
  });
  let gold = role.startGold;
  let hp = 100;
  const maxHp = 100;
  const perks = {};
  const meta = { talents: {}, weaponStars: {} };
  const pickedCounts = {};
  let clearedWave = 0;

  for (let wave = 1; wave <= 10; wave++) {
    // 商店购买与合成阶段
    for (let rollRound = 0; rollRound < 2; rollRound++) {
      const shop = [];
      for (let s = 0; s < 3; s++) {
        const t = SHOP_POOL[rng.int(0, SHOP_POOL.length - 1)];
        const lv = wave >= 6 && rng.next() < 0.14 ? 3 : wave >= 3 && rng.next() < 0.32 ? 2 : 1;
        const price = Math.round(WEAPONS_DB[t].price * Math.pow(1.85, lv - 1));
        shop.push({ type: t, level: lv, price: price, sold: false });
      }
      shop.sort(function (a, b) {
        return scoreCandidateByStrategy(b.type, strategy, items) - scoreCandidateByStrategy(a.type, strategy, items);
      });
      for (let s = 0; s < shop.length; s++) {
        const slot = shop[s];
        if (gold < slot.price) continue;
        // 优先尝试进阶合成或二合一
        let evolved = false;
        for (let k = 0; k < items.length; k++) {
          const rec = Sim.findEvolutionRecipe(items[k].type, slot.type);
          if (rec) {
            gold -= slot.price;
            items[k].type = rec.result;
            items[k].level = Math.max(items[k].level, slot.level);
            pickedCounts[slot.type] = (pickedCounts[slot.type] || 0) + 1;
            evolved = true;
            break;
          }
        }
        if (evolved) continue;

        const mergeTarget = items.find(function (it) {
          return it.type === slot.type && it.level === slot.level && it.level < 5;
        });
        if (mergeTarget) {
          gold -= slot.price;
          mergeTarget.level += 1;
          pickedCounts[slot.type] = (pickedCounts[slot.type] || 0) + 1;
          continue;
        }

        const placed = tryPlaceAnywhere(items, unlocked, {
          id: "b_" + uid++,
          type: slot.type,
          level: slot.level
        });
        if (placed) {
          gold -= slot.price;
          items.push(placed);
          pickedCounts[slot.type] = (pickedCounts[slot.type] || 0) + 1;
        }
      }
      if (rollRound === 0 && gold >= 12) gold -= 5;
      else break;
    }

    // 背包内进化与二合一
    const evoPair = Sim.findEvolutionPair(items);
    if (evoPair) {
      evoPair.baseItem.type = evoPair.recipe.result;
      evoPair.baseItem.level = Math.max(evoPair.baseItem.level, evoPair.catalystItem.level);
      items = items.filter(function (x) { return x.id !== evoPair.catalystItem.id; });
    }
    const mp = Sim.findMergePair(items);
    if (mp) {
      mp[0].level += 1;
      items = items.filter(function (x) { return x.id !== mp[1].id; });
    }

    const solved = Sim.solveSmartLayout(unlocked, items, perks, meta, "coder");
    if (solved && solved.layout) items = solved.layout;

    const res = Sim.simulateWave({
      wave: wave,
      seed: (seed * 31 + wave * 997) >>> 0,
      roleId: "coder",
      hp: hp,
      maxHp: maxHp,
      shield: 0,
      items: items,
      perks: perks,
      meta: meta
    });

    if (res.outcome !== "victory") {
      break;
    }
    clearedWave = wave;
    hp = Math.min(maxHp, res.stats.endHp + (res.stats.waveHeal || 15));
    gold += res.stats.goldEarned;
    unlockNextCells(unlocked, 2);

    if (wave % 2 === 1) {
      const pIdx = rng.int(0, Catalog.PERKS_DB.length - 1);
      Catalog.PERKS_DB[pIdx].apply(perks, { gold: gold });
    }
  }

  return { strategy: strategy, clearedWave: clearedWave, pickedCounts: pickedCounts };
}

/* ==================== 进化搜索强势套路 ==================== */
function evolveStrongBuilds(seedBase) {
  const rng = Sim.createRng(seedBase || 20261207);
  const unlocked = createUnlockedGrid(true);
  const BUDGET = 85;
  const POP_SIZE = 16;
  const GENERATIONS = 4;

  function randomGenome() {
    const types = [];
    let spent = 0;
    let guard = 0;
    while (guard < 40 && types.length < 7) {
      guard++;
      const t = SHOP_POOL[rng.int(0, SHOP_POOL.length - 1)];
      const p = WEAPONS_DB[t].price;
      if (spent + p <= BUDGET) {
        types.push(t);
        spent += p;
      }
    }
    return types;
  }

  function evalGenome(types, gSeed) {
    let items = [];
    for (let i = 0; i < types.length; i++) {
      const placed = tryPlaceAnywhere(items, unlocked, { id: "g_" + i, type: types[i], level: 2 });
      if (placed) items.push(placed);
    }
    const solved = Sim.solveSmartLayout(unlocked, items, {}, {}, "coder");
    if (solved && solved.layout) items = solved.layout;
    const res = Sim.simulateWave({
      wave: 7,
      seed: gSeed,
      roleId: "coder",
      hp: 100,
      maxHp: 100,
      shield: 0,
      items: items,
      perks: {},
      meta: {}
    });
    const fitness =
      (res.outcome === "victory" ? 1000 : 0) +
      res.stats.endHp * 4 +
      Math.round(res.stats.damageTotal * 0.05) -
      res.stats.ticks * 0.2;
    return { types: types, fitness: fitness, outcome: res.outcome, endHp: res.stats.endHp };
  }

  let pop = [];
  for (let i = 0; i < POP_SIZE; i++) pop.push(randomGenome());

  let evaluated = [];
  for (let gen = 0; gen < GENERATIONS; gen++) {
    evaluated = pop.map(function (g, idx) {
      return evalGenome(g, 9000 + gen * 100 + idx);
    });
    evaluated.sort(function (a, b) { return b.fitness - a.fitness; });
    const elites = evaluated.slice(0, 8);
    const nextPop = elites.map(function (e) { return e.types.slice(); });
    while (nextPop.length < POP_SIZE) {
      const p1 = elites[rng.int(0, elites.length - 1)].types;
      const p2 = elites[rng.int(0, elites.length - 1)].types;
      const cut = Math.min(p1.length, p2.length, 3);
      const child = p1.slice(0, cut).concat(p2.slice(cut)).slice(0, 7);
      if (child.length > 0 && rng.next() < 0.6) {
        child[rng.int(0, child.length - 1)] = SHOP_POOL[rng.int(0, SHOP_POOL.length - 1)];
      }
      nextPop.push(child);
    }
    pop = nextPop;
  }

  return evaluated.slice(0, 5);
}

/* ==================== 全量 26 可购道具受控价值与胜率贡献评测（±15% 红线） ==================== */
function evaluateItemContributions(overrideWeaponDefs) {
  const unlocked = createUnlockedGrid(true);
  const testItems = Object.assign({}, WEAPONS_DB, overrideWeaponDefs || {});
  const pool = Object.keys(testItems).filter(function (id) {
    return testItems[id].rarity !== "evolved";
  });

  // 标准受控基准阵容：在统一等效金币预算下，用固定主力搭档 + 待测道具对比「对胜利与防线血量的边际贡献」
  const testWaves = [
    { wave: 3, copiesBudget: 48, level: 1 },
    { wave: 5, copiesBudget: 84, level: 2 },
    { wave: 7, copiesBudget: 126, level: 2 },
    { wave: 8, copiesBudget: 148, level: 2 }
  ];
  const seeds = [101, 202, 303, 404];
  const results = [];

  for (let i = 0; i < pool.length; i++) {
    const wId = pool[i];
    const def = testItems[wId];
    let totalScore = 0;
    let totalSamples = 0;
    let winCount = 0;

    for (let wIdx = 0; wIdx < testWaves.length; wIdx++) {
      const tw = testWaves[wIdx];
      const unitCost = Math.max(8, def.price);
      // 固定核心基准双人组（订书机 + 小风扇）+ 按预算折算的待测道具数量
      const items = [];
      let uid = 1;
      const anchorA = tryPlaceAnywhere(items, unlocked, { id: "ancA_" + uid++, type: "stapler", level: tw.level });
      if (anchorA) items.push(anchorA);
      const anchorB = tryPlaceAnywhere(items, unlocked, { id: "ancB_" + uid++, type: "mini_fan", level: tw.level });
      if (anchorB) items.push(anchorB);

      const coreBudget = Math.max(24, tw.copiesBudget - 22);
      const targetCopies = Math.max(1, Math.min(3, Math.round(coreBudget / (unitCost * 1.45))));
      for (let c = 0; c < targetCopies; c++) {
        const placed = tryPlaceAnywhere(items, unlocked, {
          id: "t_" + uid++,
          type: wId,
          level: tw.level
        });
        if (placed) items.push(placed);
      }

      // 剩余预算与经济道具3波折算收益转为通用支援件（订书机）
      const spentOnTested = targetCopies * unitCost;
      const ecoExtraGold = def.goldPerWave ? def.goldPerWave * targetCopies * 2.2 : 0;
      const catalystSynergyGold = def.role === "catalyst" ? 10 * targetCopies : 0;
      const supportBudget = Math.max(0, coreBudget - spentOnTested + ecoExtraGold + catalystSynergyGold);
      const supportCount = Math.min(3, Math.floor(supportBudget / 12));
      for (let s = 0; s < supportCount; s++) {
        const placed = tryPlaceAnywhere(items, unlocked, {
          id: "sup_" + uid++,
          type: "stapler",
          level: tw.level
        });
        if (placed) items.push(placed);
      }

      const solved = Sim.solveSmartLayout(unlocked, items, {}, {}, "coder", 450);
      const finalItems = solved && solved.layout ? solved.layout : items;

      for (let sIdx = 0; sIdx < seeds.length; sIdx++) {
        const res = Sim.simulateWave({
          wave: tw.wave,
          seed: seeds[sIdx] + i * 7,
          roleId: "coder",
          hp: 100,
          maxHp: 100,
          shield: 0,
          items: finalItems,
          perks: {},
          meta: {}
        });
        totalSamples += 1;
        if (res.outcome === "victory") winCount += 1;
        const hpRatio = res.stats.endHp / 100;
        const speedBonus = res.outcome === "victory" ? Math.max(0, 1 - res.stats.ticks / (30 * 45)) * 0.22 : 0;
        const dmgProgress = Math.min(0.7, res.stats.damageTotal / (tw.wave * 1100));
        const sampleVal = res.outcome === "victory" ? 1.0 + hpRatio * 0.35 + speedBonus : dmgProgress;
        totalScore += sampleVal;
      }
    }

    const avgValue = totalScore / Math.max(1, totalSamples);
    const winRate = winCount / Math.max(1, totalSamples);
    results.push({
      id: wId,
      name: def.shortName,
      rarity: def.rarity,
      price: def.price,
      cells: def.cells.length,
      winRate: Number((winRate * 100).toFixed(1)),
      score: Number(avgValue.toFixed(4))
    });
  }

  const sortedScores = results
    .map(function (r) { return r.score; })
    .sort(function (a, b) { return a - b; });
  const mid = Math.floor(sortedScores.length / 2);
  const median =
    sortedScores.length % 2 === 0
      ? (sortedScores[mid - 1] + sortedScores[mid]) / 2
      : sortedScores[mid];

  let allWithin15 = true;
  for (let i = 0; i < results.length; i++) {
    const dev = ((results[i].score - median) / median) * 100;
    results[i].deviationPct = Number(dev.toFixed(2));
    results[i].inRange = Math.abs(dev) <= 15.0;
    if (!results[i].inRange) allWithin15 = false;
  }

  results.sort(function (a, b) { return b.deviationPct - a.deviationPct; });
  return {
    median: Number(median.toFixed(4)),
    allWithin15: allWithin15,
    items: results
  };
}

function main() {
  const args = process.argv.slice(2);
  const strictMode = args.indexOf("--strict") !== -1;
  const testItemIdx = args.indexOf("--test-item");

  if (testItemIdx !== -1 && args[testItemIdx + 1]) {
    const rawArg = args[testItemIdx + 1];
    const jsonText = fs.existsSync(rawArg) ? fs.readFileSync(rawArg, "utf8") : rawArg;
    const candidate = JSON.parse(jsonText);
    if (!candidate.id) throw new Error("候选道具必须包含 id");
    const evalRes = evaluateItemContributions({ [candidate.id]: candidate });
    const row = evalRes.items.find(function (x) { return x.id === candidate.id; });
    console.log("=== 新道具上线门槛模拟检测 ===");
    console.log(JSON.stringify({ median: evalRes.median, candidate: row, pass: !!(row && row.inRange) }, null, 2));
    process.exit(row && row.inRange ? 0 : 1);
  }

  console.log("=================================================================");
  console.log("🤖 工位背包保卫战 · Node 无界面自动平衡与进化搜索模拟器");
  console.log("=================================================================");

  // 1. 4 种商店购买策略全流程统计
  const strategies = ["greedy_dps", "synergy_focus", "economy_first", "balanced_defense"];
  const pickTotals = {};
  const stratSummary = [];
  for (let s = 0; s < strategies.length; s++) {
    let sumWave = 0;
    const runs = 16;
    for (let r = 0; r < runs; r++) {
      const out = runCampaignWithStrategy(strategies[s], 5000 + s * 100 + r);
      sumWave += out.clearedWave;
      Object.keys(out.pickedCounts).forEach(function (k) {
        pickTotals[k] = (pickTotals[k] || 0) + out.pickedCounts[k];
      });
    }
    stratSummary.push({
      strategy: strategies[s],
      avgClearedWave: Number((sumWave / runs).toFixed(2))
    });
  }
  console.log("\n📊 [1] 4种商店购买策略通关波次均值:");
  console.table(stratSummary);

  // 2. 进化搜索强势套路
  const topBuilds = evolveStrongBuilds(20261207);
  console.log("\n🧬 [2] 进化搜索 Top 3 强势构筑:");
  topBuilds.slice(0, 3).forEach(function (b, idx) {
    console.log(
      "  #" + (idx + 1) + " fitness=" + b.fitness + " outcome=" + b.outcome + " endHp=" + b.endHp + " | " + b.types.join(" + ")
    );
  });

  // 3. 26 件基础道具受控贡献与 ±15% 红线校验
  const contrib = evaluateItemContributions();
  console.log("\n⚖️ [3] 全量 " + contrib.items.length + " 件可购道具平衡报告 (中位数=" + contrib.median + ", 要求 ±15% 以内):");
  console.table(
    contrib.items.map(function (r) {
      return {
        道具: r.name + "(" + r.id + ")",
        稀有度: r.rarity,
        价格: r.price,
        格数: r.cells,
        胜率: r.winRate + "%",
        贡献分: r.score,
        偏差: (r.deviationPct >= 0 ? "+" : "") + r.deviationPct + "%",
        达标: r.inRange ? "✅" : "❌"
      };
    })
  );

  // 4. 验证战后诊断规则
  const diagSample = Sim.simulateWave({
    wave: 8,
    seed: 888,
    roleId: "coder",
    hp: 100,
    maxHp: 100,
    shield: 0,
    items: [
      { id: "d1", type: "stapler", level: 2, r: 2, c: 1, rotation: 0 },
      { id: "d2", type: "mouse_macro", level: 2, r: 2, c: 2, rotation: 0 }
    ],
    perks: {},
    meta: {}
  });
  const diag = Diagnostics.analyzeBattle(diagSample, {
    wave: 8,
    items: [
      { id: "d1", type: "stapler", level: 2, r: 2, c: 1, rotation: 0 },
      { id: "d2", type: "mouse_macro", level: 2, r: 2, c: 2, rotation: 0 }
    ]
  });
  console.log("\n🩺 [4] 战后诊断示例 (第8波纯单体):");
  console.log("  " + diag.summaryText);

  if (strictMode && !contrib.allWithin15) {
    console.error("\n❌ 严格模式失败：存在超出中位数 ±15% 区间的道具！");
    process.exit(1);
  }
  console.log("\n✅ 平衡评估完成：" + (contrib.allWithin15 ? "所有道具均在 ±15% 红线内！" : "部分道具待调参"));
}

if (require.main === module) {
  main();
}

module.exports = {
  runCampaignWithStrategy: runCampaignWithStrategy,
  evolveStrongBuilds: evolveStrongBuilds,
  evaluateItemContributions: evaluateItemContributions
};
