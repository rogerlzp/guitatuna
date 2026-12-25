#!/usr/bin/env node
/**
 * 翻翻小卖部 · 童年杂货铺
 * Stage 4 自动化关卡公平性校验 + 视觉搜索模拟玩家统计分析工具
 *
 * 功能：
 * 1. 严格 3 倍数异常注入单元测试（验证绝不静默补件）
 * 2. Lv.1..Lv.15 x 4 主题 x 3 种子 = 180 关无道具公平性与可解性批量校验
 * 3. 三档视觉搜索模拟玩家（Novice / Average / Expert，每关 72 次 Monte Carlo，共 1080 局）：
 *    - 找到物品耗时随「可见物品数、AI 图像相似度矩阵、遮挡程度 coverAmount」动态增加
 *    - 结合 7 槽凑三决策策略 + 手指拨开 + 有限次数颠筐建模
 *    - 输出预计完成时间与目标参照误差（要求 <= 20%）及每关失败率（验证落在目标曲线区间）
 */

'use strict';

var fs = require('fs');
var path = require('path');
var assert = require('assert');

var Core = require('../../apps/05-goose-market/engine-core.js');

var THEMES = [
  {
    id: 'school_shop',
    coreItems: [
      'crispy_noodle', 'bubble_gum', 'rabbit_candy', 'spicy_strip',
      'orange_soda', 'lemon_soda', 'brick_game', 'haw_flakes',
      'pop_candy', 'whistle_candy', 'auto_pencil_box', 'eraser_scented',
      'peach_candy', 'mint_candy'
    ]
  },
  {
    id: 'grandma_table',
    coreItems: [
      'enamel_mug', 'rabbit_candy', 'mint_candy', 'flashlight',
      'tiger_balm', 'floral_water', 'mosquito_coil', 'mini_tv',
      'cassette_tape', 'retro_radio', 'haw_flakes', 'plum_flakes',
      'orange_soda', 'umbrella_choc'
    ]
  },
  {
    id: 'night_market',
    coreItems: [
      'tin_frog', 'water_rings', 'marble_ball', 'yo_yo',
      'spinning_top', 'paper_cap_gun', 'slap_bracelet', 'brick_game',
      'retro_radio', 'shuttlecock', 'orange_soda', 'lemon_soda',
      'pop_candy', 'umbrella_choc'
    ]
  },
  {
    id: 'cat_underbed',
    coreItems: [
      'yarn_ball', 'dried_fish', 'shuttlecock', 'marble_ball',
      'eraser_scented', 'slap_bracelet', 'tin_frog', 'bubble_gum',
      'peach_candy', 'tiger_balm', 'whistle_candy', 'crispy_noodle',
      'spicy_strip', 'plum_flakes'
    ]
  }
];

var PLAYER_PROFILES = {
  Novice: {
    name: 'Novice',
    weight: 0.25,
    baseSearchSec: 1.08,
    visibleSlopeSec: 0.025,
    simWeightSec: 0.62,
    coverWeightSec: 0.55,
    stirSec: 1.32,
    shakeSec: 1.85,
    suboptimalRate: 0.22,
    distractorSlipRate: 0.16,
    panicDelayAt5: 0.45
  },
  Average: {
    name: 'Average',
    weight: 0.50,
    baseSearchSec: 0.78,
    visibleSlopeSec: 0.017,
    simWeightSec: 0.42,
    coverWeightSec: 0.36,
    stirSec: 1.05,
    shakeSec: 1.55,
    suboptimalRate: 0.09,
    distractorSlipRate: 0.07,
    panicDelayAt5: 0.22
  },
  Expert: {
    name: 'Expert',
    weight: 0.25,
    baseSearchSec: 0.54,
    visibleSlopeSec: 0.011,
    simWeightSec: 0.22,
    coverWeightSec: 0.20,
    stirSec: 0.85,
    shakeSec: 1.35,
    suboptimalRate: 0.02,
    distractorSlipRate: 0.015,
    panicDelayAt5: 0.06
  }
};

function targetFailureBounds(lv) {
  if (lv === 1) return [0.00, 0.05];
  if (lv <= 4) return [0.05, 0.22];
  if (lv <= 8) return [0.16, 0.36];
  return [0.26, 0.52];
}

function targetTimeOccupancy(lv) {
  if (lv === 1) return 0.56;
  if (lv <= 4) return 0.64 + (lv - 2) * 0.03;
  return Math.min(0.84, 0.72 + (lv - 4) * 0.011);
}

function runIntegrityUnitTests() {
  var threw1 = false;
  try {
    Core.assertMultiplesOfThreeStrict(['crispy_noodle', 'crispy_noodle']);
  } catch (err) {
    if (String(err.message).indexOf('LEVEL_INTEGRITY_ERROR') !== -1) threw1 = true;
  }
  assert.strictEqual(threw1, true, 'Non-multiple of 3 array must throw LEVEL_INTEGRITY_ERROR');

  var threw2 = false;
  try {
    Core.assertMultiplesOfThreeStrict([{ id: 'lemon_soda' }, { id: 'lemon_soda' }, { id: 'orange_soda' }]);
  } catch (err2) {
    if (String(err2.message).indexOf('LEVEL_INTEGRITY_ERROR') !== -1) threw2 = true;
  }
  assert.strictEqual(threw2, true, 'Mixed non-multiple of 3 items must throw LEVEL_INTEGRITY_ERROR');

  var counts = Core.assertMultiplesOfThreeStrict(['crispy_noodle', 'crispy_noodle', 'crispy_noodle']);
  assert.strictEqual(counts.crispy_noodle, 3, 'Valid multiple of 3 count must equal 3');
  return true;
}

function clonePile(items) {
  return items.map(function (it) {
    return {
      uid: it.uid,
      id: it.id,
      name: it.name,
      x: it.x,
      y: it.y,
      r: it.r,
      depthOrder: it.depthOrder,
      rot: it.rot,
      layer: it.layer,
      coveredBy: 0,
      coverAmount: 0,
      buryDepth: 0,
      isBuried: false
    };
  });
}

function chooseSimulatedMove(visible, slotCounts, slotLen, profile, rng) {
  if (!visible.length) return { idx: -1, usedDistractorSlip: false, maxSim: 0 };

  var visibleCounts = {};
  for (var vc = 0; vc < visible.length; vc++) {
    visibleCounts[visible[vc].id] = (visibleCounts[visible[vc].id] || 0) + 1;
  }

  var scored = [];
  for (var i = 0; i < visible.length; i++) {
    var item = visible[i];
    var cnt = slotCounts[item.id] || 0;
    var visCnt = visibleCounts[item.id] || 0;

    // 玩家在槽位接近满时（>=5）会谨慎避开无法凑对的孤立物，新手更容易误操作
    if (slotLen >= 6 && cnt !== 2) continue;
    if (slotLen >= 5 && cnt === 0 && visCnt < 2 && rng() > profile.suboptimalRate) continue;

    var score = 0;
    if (cnt === 2) score = 120 - item.coverAmount * 5;
    else if (cnt === 1 && visCnt >= 2) score = 85 - item.coverAmount * 5;
    else if (cnt === 0 && visCnt >= 3 && slotLen <= 4) score = 70 - item.coverAmount * 5;
    else if (cnt === 1) score = 55 - item.coverAmount * 5;
    else if (visCnt >= 2 && slotLen <= 4) score = 35 - item.coverAmount * 4;
    else if (slotLen <= 3) score = 20 - item.coverAmount * 4;
    else if (slotLen <= 4) score = 8 - item.coverAmount * 4;
    else continue;

    // 计算与当前可见物品的最大视觉相似度
    var maxSim = 0;
    for (var j = 0; j < visible.length; j++) {
      if (i === j || visible[j].id === item.id) continue;
      var sim = Core.getVisualSimilarity(item.id, visible[j].id);
      if (sim > maxSim) maxSim = sim;
    }

    scored.push({ idx: i, item: item, score: score, maxSim: maxSim });
  }

  if (!scored.length) {
    return { idx: -1, usedDistractorSlip: false, maxSim: 0 };
  }

  scored.sort(function (a, b) { return b.score - a.score; });
  var pick = scored[0];

  // 新手/普通玩家：可能因为高相似度干扰物（sim >= 0.72）产生看错误点
  if (pick.maxSim >= 0.72 && rng() < profile.distractorSlipRate * pick.maxSim) {
    var distractorCands = [];
    for (var k = 0; k < visible.length; k++) {
      if (visible[k].id !== pick.item.id && Core.getVisualSimilarity(pick.item.id, visible[k].id) >= 0.72) {
        distractorCands.push(k);
      }
    }
    if (distractorCands.length > 0 && slotLen < 6) {
      var slipIdx = distractorCands[Math.floor(rng() * distractorCands.length)];
      return { idx: slipIdx, usedDistractorSlip: true, maxSim: pick.maxSim };
    }
  }

  // 次优决策噪声（没有选最高分凑对，而是随手点了另一个可见物）
  if (scored.length > 1 && scored[1].score > -100 && rng() < profile.suboptimalRate) {
    var altRange = Math.min(scored.length, 3);
    var alt = scored[Math.floor(rng() * altRange)];
    if (alt.score > -100) {
      return { idx: alt.idx, usedDistractorSlip: false, maxSim: alt.maxSim };
    }
  }

  return { idx: pick.idx, usedDistractorSlip: false, maxSim: pick.maxSim };
}

function simulatePlayerRun(levelData, profile, runSeed) {
  var config = levelData.config;
  var basketCx = 180;
  var basketCy = 190;
  var basketR = 150;
  var pile = clonePile(levelData.items);
  var rng = Core.createRng(Core.hashSeed(runSeed));

  var slot = [];
  var elapsed = 0;
  var shakesUsed = 0;
  var stirsUsed = 0;
  var consecutiveStirs = 0;
  var failReason = null;
  var steps = 0;
  var maxSteps = pile.length * 6 + 40;

  while (pile.length > 0 && steps < maxSteps) {
    steps++;
    Core.computeOcclusionGraph(pile);

    var slotCounts = {};
    for (var s = 0; s < slot.length; s++) {
      slotCounts[slot[s]] = (slotCounts[slot[s]] || 0) + 1;
    }

    var visible = [];
    for (var i = 0; i < pile.length; i++) {
      if (!pile[i].isBuried) visible.push(pile[i]);
    }

    var decision = chooseSimulatedMove(visible, slotCounts, slot.length, profile, rng);
    if (decision.idx !== -1) {
      consecutiveStirs = 0;
      var picked = visible[decision.idx];
      var pileIdx = pile.indexOf(picked);
      pile.splice(pileIdx, 1);

      // 视觉搜索耗时 = 基础反应 + 可见物扫视密度 + AI向量相似度混淆 + 轻微遮挡识别 + 高槽位紧张迟疑
      var simExcess = Math.max(0, decision.maxSim - 0.55);
      var pickTime = profile.baseSearchSec
        + Math.min(0.85, visible.length * profile.visibleSlopeSec)
        + simExcess * profile.simWeightSec
        + (picked.coverAmount || 0) * profile.coverWeightSec
        + (slot.length >= 5 ? profile.panicDelayAt5 : 0)
        + (rng() - 0.5) * 0.14;
      elapsed += Math.max(0.28, pickTime);

      if (elapsed > config.timeLimitSec) {
        failReason = 'timeout';
        break;
      }

      slot.push(picked.id);
      var cnt = (slotCounts[picked.id] || 0) + 1;
      if (cnt >= 3) {
        var rem = 0;
        var nextSlot = [];
        for (var r = 0; r < slot.length; r++) {
          if (slot[r] === picked.id && rem < 3) rem++;
          else nextSlot.push(slot[r]);
        }
        slot = nextSlot;
      }

      if (slot.length >= 7) {
        failReason = 'slot_full';
        break;
      }
      continue;
    }

    // 无安全可点物：先试拨开被压区（连续最多 3 次），再尝试限次颠筐
    if (consecutiveStirs < 3 && stirsUsed < pile.length * 1.4 && pile.length > 0) {
      var target = null;
      var bestW = -1;
      for (var bi = 0; bi < pile.length; bi++) {
        if (!pile[bi].isBuried) continue;
        var w = (slotCounts[pile[bi].id] || 0) * 100 + (pile[bi].coverAmount || 0) * 10;
        if (w > bestW) {
          bestW = w;
          target = pile[bi];
        }
      }
      if (!target) target = pile[Math.floor(rng() * pile.length)];
      Core.simulateFingerStir(pile, target.x, target.y, basketCx, basketCy, basketR, rng);
      stirsUsed++;
      consecutiveStirs++;
      elapsed += profile.stirSec;
      if (elapsed > config.timeLimitSec) {
        failReason = 'timeout';
        break;
      }
      continue;
    }

    if (shakesUsed < config.maxFreeShakes) {
      shakesUsed++;
      consecutiveStirs = 0;
      Core.simulateDeterministicShake(pile, basketCx, basketCy, basketR, levelData.seed, shakesUsed, false);
      elapsed += profile.shakeSec;
      if (elapsed > config.timeLimitSec) {
        failReason = 'timeout';
        break;
      }
      continue;
    }

    // 颠筐耗尽后的被迫拾取
    if (slot.length < 6 && visible.length > 0) {
      var forced = visible[Math.floor(rng() * visible.length)];
      pile.splice(pile.indexOf(forced), 1);
      slot.push(forced.id);
      consecutiveStirs = 0;
      elapsed += profile.baseSearchSec;
      continue;
    }

    failReason = 'deadlock';
    break;
  }

  if (!failReason && (pile.length > 0 || slot.length > 0)) {
    failReason = 'timeout';
  }

  return {
    won: failReason === null,
    failReason: failReason,
    elapsedSec: elapsed,
    timeLimitSec: config.timeLimitSec
  };
}

function main() {
  console.log('====================================================================');
  console.log('🧪 Stage 4: 关卡公平性校验 & 视觉搜索模拟玩家测试');
  console.log('====================================================================');

  // 1. Negative Unit Test
  runIntegrityUnitTests();
  console.log('✅ [1/3] 严格 3 倍数异常注入单元测试通过（绝不静默补件）');

  // 2. Batch Fairness Verification: Lv.1..Lv.15 x 4 themes x 3 variants = 180 levels
  var verifiedLevelsByLv = {};
  var totalFairnessChecked = 0;
  var fairnessFailed = [];

  for (var lv = 1; lv <= 15; lv++) {
    verifiedLevelsByLv[lv] = [];
    for (var t = 0; t < THEMES.length; t++) {
      var theme = THEMES[t];
      for (var v = 0; v < 3; v++) {
        var levelData = Core.generateVerifiedLevel({
          levelNum: lv,
          themeId: theme.id,
          themeCoreItems: theme.coreItems,
          basketCx: 180,
          basketCy: 190,
          basketR: 150,
          orderItemIds: [],
          seedVariant: v
        });
        totalFairnessChecked++;
        if (!levelData.fairnessReport || !levelData.fairnessReport.passed) {
          fairnessFailed.push({
            level: lv,
            theme: theme.id,
            variant: v,
            report: levelData.fairnessReport
          });
        }
        verifiedLevelsByLv[lv].push(levelData);
      }
    }
  }

  console.log('✅ [2/3] 无道具公平性批量校验: ' + (totalFairnessChecked - fairnessFailed.length) + '/' + totalFairnessChecked + ' 关通过');
  if (fairnessFailed.length > 0) {
    console.error('❌ Fairness failures:', JSON.stringify(fairnessFailed.slice(0, 5), null, 2));
    process.exit(1);
  }

  // 3. Simulated Player Curves: Lv.1..Lv.15 x 72 runs (18 Novice + 36 Average + 18 Expert)
  console.log('\n📊 [3/3] 视觉搜索模拟玩家曲线（每关 72 局: Novice 18 + Average 36 + Expert 18）:');
  console.log('Lv  | 物品 | 限时(s) | 参考均时(s) | 预测均时(s) | 时间误差 | 综合失败率 | 目标失败区间   | 状态');
  console.log('----|------|---------|-------------|-------------|----------|------------|----------------|------');

  var perLevelStats = [];
  var allWithinTolerance = true;

  for (var levelNum = 1; levelNum <= 15; levelNum++) {
    var poolLevels = verifiedLevelsByLv[levelNum];
    var cfg = poolLevels[0].config;
    var refClearTime = cfg.timeLimitSec * targetTimeOccupancy(levelNum);

    var countsByProfile = { Novice: 18, Average: 36, Expert: 18 };
    var totalWeight = 0;
    var weightedFailSum = 0;
    var clearTimes = [];
    var failReasons = { timeout: 0, slot_full: 0, deadlock: 0 };

    Object.keys(countsByProfile).forEach(function (profKey) {
      var prof = PLAYER_PROFILES[profKey];
      var nRuns = countsByProfile[profKey];
      var profFails = 0;
      for (var r = 0; r < nRuns; r++) {
        var lvl = poolLevels[r % poolLevels.length];
        var res = simulatePlayerRun(lvl, prof, lvl.seed + '#' + profKey + '#' + r);
        if (!res.won) {
          profFails++;
          failReasons[res.failReason] = (failReasons[res.failReason] || 0) + 1;
        } else {
          clearTimes.push(res.elapsedSec);
        }
      }
      var profFailRate = profFails / nRuns;
      weightedFailSum += profFailRate * prof.weight;
      totalWeight += prof.weight;
    });

    var overallFailRate = weightedFailSum / totalWeight;
    var predClearTime = clearTimes.length
      ? clearTimes.reduce(function (a, b) { return a + b; }, 0) / clearTimes.length
      : cfg.timeLimitSec;
    var timeErrorRatio = Math.abs(predClearTime - refClearTime) / refClearTime;

    var bounds = targetFailureBounds(levelNum);
    var failOk = overallFailRate >= bounds[0] && overallFailRate <= bounds[1];
    var timeOk = timeErrorRatio <= 0.20;
    var rowOk = failOk && timeOk;
    if (!rowOk) allWithinTolerance = false;

    var rowSummary = {
      level: levelNum,
      totalItems: cfg.totalItems,
      uniqueKinds: cfg.uniqueKinds,
      distractorPairs: cfg.distractorPairs,
      timeLimitSec: cfg.timeLimitSec,
      referenceClearTimeSec: Number(refClearTime.toFixed(1)),
      predictedMeanClearTimeSec: Number(predClearTime.toFixed(1)),
      timeErrorPct: Number((timeErrorRatio * 100).toFixed(1)),
      failureRatePct: Number((overallFailRate * 100).toFixed(1)),
      targetFailBoundsPct: [Number((bounds[0] * 100).toFixed(1)), Number((bounds[1] * 100).toFixed(1))],
      failReasons: failReasons,
      passed: rowOk
    };
    perLevelStats.push(rowSummary);

    console.log(
      String(levelNum).padStart(2, ' ') + '  | ' +
      String(cfg.totalItems).padStart(4, ' ') + ' | ' +
      String(cfg.timeLimitSec).padStart(7, ' ') + ' | ' +
      String(rowSummary.referenceClearTimeSec).padStart(11, ' ') + ' | ' +
      String(rowSummary.predictedMeanClearTimeSec).padStart(11, ' ') + ' | ' +
      String(rowSummary.timeErrorPct + '%').padStart(8, ' ') + ' | ' +
      String(rowSummary.failureRatePct + '%').padStart(10, ' ') + ' | ' +
      ('[' + rowSummary.targetFailBoundsPct[0] + '%, ' + rowSummary.targetFailBoundsPct[1] + '%]').padEnd(14, ' ') + ' | ' +
      (rowOk ? 'PASS' : ('FAIL(' + (timeOk ? '' : 'TIME ') + (failOk ? '' : 'RATE') + ')'))
    );
  }

  var outDir = path.join(__dirname, 'out');
  fs.mkdirSync(outDir, { recursive: true });
  var outPath = path.join(outDir, 'sim_fairness_report.json');
  fs.writeFileSync(outPath, JSON.stringify({
    integrityUnitTestsPassed: true,
    fairnessChecked: totalFairnessChecked,
    fairnessFailedCount: fairnessFailed.length,
    allLevelsCalibrated: allWithinTolerance,
    levels: perLevelStats
  }, null, 2), 'utf8');

  console.log('\n📝 已写入仿真报告 -> ' + path.relative(path.join(__dirname, '..', '..'), outPath));
  if (!allWithinTolerance) {
    console.error('❌ 部分关卡超出时间误差或失败率区间，需微调 engine-core.js 的计时或难度曲线！');
    process.exit(2);
  }
  console.log('✅ 所有 180 关无道具可解性与 Lv.1..Lv.15 时间误差(<=20%)/失败率曲线全部达标！');
}

main();
