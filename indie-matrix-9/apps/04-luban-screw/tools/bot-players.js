/**
 * 榫卯打螺丝 - 四档模拟玩家评价引擎 (tools/bot-players.js)
 * 四档玩家画像：
 *  1. random   : 随机合法操作
 *  2. greedy   : 只看当前目标盒的贪心玩家
 *  3. lookahead: 往前看 2 步的策略玩家
 *  4. careless : 会漏看低层/夹角/偏远小螺丝的粗心玩家
 * 每关每档各跑 200 次，输出各档失败率分布与加权预测失败率。
 */
'use strict';

var Solver = require('./solver.js');

function createFastRNG(seed) {
  var a = seed >>> 0;
  return function () {
    a |= 0;
    a = (a + 0x6D2B79F5) | 0;
    var t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

function collectAvailableIndices(model, remMask) {
  var availMask = Solver.getAvailableMask(model, remMask, false);
  var list = [];
  for (var i = 0; i < model.N; i++) {
    if (((availMask >> BigInt(i)) & 1n) !== 0n) {
      list.push(i);
    }
  }
  return list;
}

function chooseBotMove(botType, model, state, avail, bufferCap, rng, levelSpec) {
  var wantCol = state.boxIdx < model.boxQueue.length ? model.boxQueue[state.boxIdx] : -1;
  var nextWantCol = state.boxIdx + 1 < model.boxQueue.length ? model.boxQueue[state.boxIdx + 1] : -1;

  if (botType === 'random') {
    return avail[Math.floor(rng() * avail.length)];
  }

  if (botType === 'greedy') {
    var matching = [];
    var nextMatching = [];
    for (var i = 0; i < avail.length; i++) {
      var idx = avail[i];
      var col = model.screwColors[idx];
      if (col === wantCol) matching.push(idx);
      else if (col === nextWantCol) nextMatching.push(idx);
    }
    if (matching.length > 0) {
      return matching[Math.floor(rng() * matching.length)];
    }
    if (nextMatching.length > 0 && rng() < 0.7) {
      return nextMatching[Math.floor(rng() * nextMatching.length)];
    }
    return avail[Math.floor(rng() * avail.length)];
  }

  if (botType === 'careless') {
    // 粗心玩家容易漏看低层 (layer 0/1) 或周围有邻居挡眼的螺丝，更倾向随手点高层显眼螺丝
    var visible = [];
    var maxLayer = 0;
    for (var j = 0; j < avail.length; j++) {
      var l = model.screwLayers[avail[j]];
      if (l > maxLayer) maxLayer = l;
    }
    for (var k = 0; k < avail.length; k++) {
      var sIdx = avail[k];
      var layerDiff = maxLayer - model.screwLayers[sIdx];
      var missProb = Math.min(0.62, layerDiff * 0.17);
      if (rng() >= missProb) {
        visible.push(sIdx);
      }
    }
    var pool = visible.length > 0 ? visible : avail;
    var matchPool = [];
    for (var m = 0; m < pool.length; m++) {
      if (model.screwColors[pool[m]] === wantCol) matchPool.push(pool[m]);
    }
    if (matchPool.length > 0 && rng() < 0.85) {
      return matchPool[Math.floor(rng() * matchPool.length)];
    }
    return pool[Math.floor(rng() * pool.length)];
  }

  // lookahead：2 步前瞻评分（兼顾即时封箱、解锁深层以及保持缓冲余量）
  var bestIdx = avail[0];
  var bestScore = -Infinity;
  var plates = model.plateModels;

  for (var a = 0; a < avail.length; a++) {
    var idx1 = avail[a];
    var ns1 = Solver.applyMove(model, state, idx1, bufferCap);
    if (!ns1) continue;

    var baseScore =
      ns1.boxIdx * 110 +
      ns1.boxFill * 28 -
      ns1.bufLen * 40 +
      (model.screwColors[idx1] === wantCol ? 32 : 0);

    if (ns1.remMask === 0n) {
      return idx1;
    }

    // 采样前瞻第二步最优分支（限制最多评估 6 个代表性动作保证吞吐）
    var avail2 = collectAvailableIndices(model, ns1.remMask);
    var bestStep2 = -200;
    var want2 = ns1.boxIdx < model.boxQueue.length ? model.boxQueue[ns1.boxIdx] : -1;
    var step2Limit = Math.min(avail2.length, 6);
    var step1Limit = Math.min(avail.length, 8);
    if (a >= step1Limit && bestScore > -Infinity) continue;
    for (var b = 0; b < step2Limit; b++) {
      var idx2 = avail2[b];
      var ns2 = Solver.applyMove(model, ns1, idx2, bufferCap);
      if (!ns2) continue;
      var s2 =
        ns2.boxIdx * 110 +
        ns2.boxFill * 26 -
        ns2.bufLen * 44 +
        (model.screwColors[idx2] === want2 ? 24 : 0);
      if (s2 > bestStep2) bestStep2 = s2;
    }

    var totalScore = baseScore * 0.4 + bestStep2 * 0.6 + rng() * 4.5;
    if (totalScore > bestScore) {
      bestScore = totalScore;
      bestIdx = idx1;
    }
  }

  return bestIdx;
}

function runSingleBotEpisode(botType, model, bufferCap, rng, levelSpec) {
  var state = {
    remMask: model.allMask,
    boxIdx: 0,
    boxFill: 0,
    buf: new Uint8Array(model.numColors),
    bufLen: 0,
    maxBufUsed: 0
  };

  for (var step = 0; step < model.N; step++) {
    var avail = collectAvailableIndices(model, state.remMask);
    if (avail.length === 0) return false;

    var pick = chooseBotMove(botType, model, state, avail, bufferCap, rng, levelSpec);
    var ns = Solver.applyMove(model, state, pick, bufferCap);
    if (!ns) return false;
    state = ns;
  }

  return state.remMask === 0n && state.boxIdx === model.boxQueue.length && state.bufLen === 0;
}

var DEFAULT_WEIGHTS = {
  random: 0.10,
  greedy: 0.32,
  careless: 0.36,
  lookahead: 0.22
};

function evaluateBots(levelSpec, options) {
  options = options || {};
  var runsPerTier = options.runsPerTier || 200;
  var bufferCap = options.bufferCap || 5;
  var model = options.model || Solver.prepareLevelModel(levelSpec);
  var weights = options.weights || DEFAULT_WEIGHTS;
  var baseSeed = ((levelSpec.seed || levelSpec.level || 1) * 7919 + 104729) >>> 0;

  var tiers = ['random', 'greedy', 'careless', 'lookahead'];
  var failRates = {};

  for (var t = 0; t < tiers.length; t++) {
    var botType = tiers[t];
    var rng = createFastRNG(baseSeed + t * 99991);
    var fails = 0;
    for (var r = 0; r < runsPerTier; r++) {
      if (!runSingleBotEpisode(botType, model, bufferCap, rng, levelSpec)) {
        fails++;
      }
    }
    failRates[botType] = Number((fails / runsPerTier).toFixed(4));
  }

  var predictedFailRate =
    failRates.random * weights.random +
    failRates.greedy * weights.greedy +
    failRates.careless * weights.careless +
    failRates.lookahead * weights.lookahead;

  return {
    runsPerTier: runsPerTier,
    randomFail: failRates.random,
    greedyFail: failRates.greedy,
    carelessFail: failRates.careless,
    lookaheadFail: failRates.lookahead,
    predictedFailRate: Number(Math.min(1, Math.max(0, predictedFailRate)).toFixed(4))
  };
}

module.exports = {
  DEFAULT_WEIGHTS: DEFAULT_WEIGHTS,
  evaluateBots: evaluateBots
};
