/**
 * 榫卯打螺丝 - AI 离线关卡工厂 (tools/factory-build.js)
 * 多线程批量生成千余候选关卡 -> 求解器校验 + 4档模拟玩家画像 -> 筛除无解/太简单/太相似 ->
 * 锯齿波曲线排期 520 关 -> 导出版本化关卡包 level-pack-v1.js（同步拷贝至微信小游戏）。
 */
'use strict';

var fs = require('fs');
var path = require('path');
var os = require('os');
var WorkerThreads = require('worker_threads');

var APP_DIR = path.resolve(__dirname, '..');
var WX_JS_DIR = path.resolve(APP_DIR, '../../wechat-minigames/04-luban-screw-wx/js');
var PACK_PATH = path.join(APP_DIR, 'level-pack-v1.js');
var WX_PACK_PATH = path.join(WX_JS_DIR, 'level-pack-v1.js');
var REPORT_PATH = path.join(__dirname, 'factory-report.json');

var Knowledge = require('./knowledge-cards.js');

// 四档离线批量配方（覆盖轻松解压、稳步爬坡、困难卡点、超难峰值）
var PROFILES = [
  { name: 'light', boxes: [5, 7], colors: [3, 4], layers: [3, 4], tension: 3, interleave: [0.35, 0.50], count: 420 },
  { name: 'medium', boxes: [7, 10], colors: [4, 5], layers: [4, 5], tension: 4, interleave: [0.48, 0.62], count: 540 },
  { name: 'hard', boxes: [10, 13], colors: [5, 6], layers: [5, 6], tension: 4, interleave: [0.58, 0.72], count: 520 },
  { name: 'super', boxes: [12, 16], colors: [6, 7], layers: [6, 7], tension: 4, interleave: [0.64, 0.78], count: 420 }
];

function createRNG(seed) {
  var a = seed >>> 0;
  return function () {
    a |= 0;
    a = (a + 0x6D2B79F5) | 0;
    var t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

function buildStructureFingerprint(levelSpec) {
  var shapes = { bar: 0, lshape: 0, disc: 0, triangle: 0, cross: 0 };
  var grid = [0, 0, 0, 0, 0, 0, 0, 0, 0];
  var maxLayer = 0;

  for (var i = 0; i < levelSpec.plates.length; i++) {
    var p = levelSpec.plates[i];
    if (shapes[p.shapeType] !== undefined) shapes[p.shapeType]++;
    if (p.layer > maxLayer) maxLayer = p.layer;
    var gx = Math.max(0, Math.min(2, Math.floor((p.x - 60) / 90)));
    var gy = Math.max(0, Math.min(2, Math.floor((p.y - 210) / 115)));
    grid[gy * 3 + gx]++;
  }

  var nPlates = Math.max(1, levelSpec.plates.length);
  var vec = [
    shapes.bar / nPlates,
    shapes.lshape / nPlates,
    shapes.disc / nPlates,
    shapes.triangle / nPlates,
    shapes.cross / nPlates,
    levelSpec.boxQueue.length / 16,
    (maxLayer + 1) / 7
  ];
  for (var g = 0; g < grid.length; g++) {
    vec.push(grid[g] / nPlates);
  }
  return vec;
}

function cosineSimilarity(a, b) {
  var dot = 0;
  var na = 0;
  var nb = 0;
  for (var i = 0; i < a.length; i++) {
    dot += a[i] * b[i];
    na += a[i] * a[i];
    nb += b[i] * b[i];
  }
  if (na <= 1e-9 || nb <= 1e-9) return 0;
  return dot / (Math.sqrt(na) * Math.sqrt(nb));
}

function buildTaskSpecs() {
  var tasks = [];
  var rng = createRNG(20261207);
  var seq = 1;

  for (var pi = 0; pi < PROFILES.length; pi++) {
    var prof = PROFILES[pi];
    for (var i = 0; i < prof.count; i++) {
      var numBoxes = prof.boxes[0] + Math.floor(rng() * (prof.boxes[1] - prof.boxes[0] + 1));
      var numColors = prof.colors[0] + Math.floor(rng() * (prof.colors[1] - prof.colors[0] + 1));
      if (numColors > numBoxes) numColors = numBoxes;
      var numLayers = prof.layers[0] + Math.floor(rng() * (prof.layers[1] - prof.layers[0] + 1));
      var interleaveProb = Number((prof.interleave[0] + rng() * (prof.interleave[1] - prof.interleave[0])).toFixed(3));
      var layoutStyle = (seq + i) % 5;
      var seed = (seq * 2654435761 + pi * 1013904223 + 135791) >>> 0;

      tasks.push({
        seq: seq,
        profile: prof.name,
        seed: seed,
        recipe: {
          numBoxes: numBoxes,
          numColors: numColors,
          numLayers: numLayers,
          targetBufferTension: prof.tension,
          interleaveProb: interleaveProb,
          layoutStyle: layoutStyle
        }
      });
      seq++;
    }
  }
  return tasks;
}

function evaluateSingleTask(task) {
  var Gen = require(path.join(APP_DIR, 'level-generator.js'));
  var Solver = require(path.join(APP_DIR, 'tools', 'solver.js'));
  var Bots = require(path.join(APP_DIR, 'tools', 'bot-players.js'));

  var cand = Gen.generateCandidate(task.seed, task.recipe);
  if (!cand) return { rejected: 'gen_fail' };

  var model = Solver.prepareLevelModel(cand);
  var solveRes = Solver.solveLevel(cand, { model: model, bufferCap: 5 });
  if (!solveRes.solvable || !solveRes.strictPhysicsVerified) {
    return { rejected: 'unsolvable' };
  }

  var botRes = Bots.evaluateBots(cand, { model: model, runsPerTier: 200, bufferCap: 5 });

  // 筛除过简单关卡（4-5盒前期保留适度平滑梯度，高盒数不接受零挑战）
  var tooSimple =
    botRes.greedyFail === 0 &&
    botRes.carelessFail < 0.03 &&
    solveRes.deadEndRate < 0.015 &&
    solveRes.minBufferNeeded <= 1 &&
    task.recipe.numBoxes >= 7;

  if (tooSimple) {
    return { rejected: 'too_simple' };
  }

  return {
    rejected: null,
    seed: task.seed,
    profile: task.profile,
    r: [
      task.recipe.numBoxes,
      task.recipe.numColors,
      task.recipe.numLayers,
      task.recipe.targetBufferTension,
      task.recipe.interleaveProb,
      task.recipe.layoutStyle
    ],
    sol: solveRes.solutionOrder,
    m: [
      solveRes.minBufferNeeded,
      solveRes.deadEndRate,
      solveRes.forcedSteps,
      botRes.predictedFailRate
    ],
    bots: botRes,
    fp: buildStructureFingerprint(cand)
  };
}

if (!WorkerThreads.isMainThread) {
  var workerTasks = WorkerThreads.workerData.tasks;
  var out = [];
  for (var wi = 0; wi < workerTasks.length; wi++) {
    out.push(evaluateSingleTask(workerTasks[wi]));
  }
  WorkerThreads.parentPort.postMessage(out);
  return;
}

function runWorkers(tasks) {
  var numWorkers = Math.min(8, Math.max(2, os.cpus().length - 1));
  var buckets = [];
  for (var w = 0; w < numWorkers; w++) buckets.push([]);
  for (var i = 0; i < tasks.length; i++) buckets[i % numWorkers].push(tasks[i]);

  return Promise.all(
    buckets.map(function (bucket) {
      return new Promise(function (resolve, reject) {
        var worker = new WorkerThreads.Worker(__filename, {
          workerData: { tasks: bucket }
        });
        worker.on('message', resolve);
        worker.on('error', reject);
      });
    })
  ).then(function (parts) {
    var merged = [];
    for (var i = 0; i < parts.length; i++) {
      for (var j = 0; j < parts[i].length; j++) {
        merged.push(parts[i][j]);
      }
    }
    return merged;
  });
}

function getSlotTarget(levelNum) {
  var progress = Math.min(1, (levelNum - 4) / 516);
  var wavePos = (levelNum - 1) % 5;
  var tier = 'normal';
  if (levelNum % 10 === 0) tier = 'super_hard';
  else if (levelNum % 5 === 0) tier = 'hard';
  else if (levelNum > 5 && wavePos === 0) tier = 'relief';

  // 锯齿波基础难度随关卡推进逐步抬升
  var baseDiff = 0.08 + Math.pow(progress, 0.82) * 0.56;
  var targetDiff = baseDiff;
  if (tier === 'relief') targetDiff = Math.max(0.06, baseDiff - 0.16);
  else if (tier === 'hard') targetDiff = Math.min(0.84, baseDiff + 0.14);
  else if (tier === 'super_hard') targetDiff = Math.min(0.95, baseDiff + 0.25);

  var minBoxes = Math.max(5, Math.floor(5 + progress * 7));
  var maxBoxes = Math.min(16, Math.ceil(7 + progress * 9));
  if (tier === 'relief') maxBoxes = Math.min(maxBoxes, minBoxes + 3);
  if (tier === 'hard' || tier === 'super_hard') minBoxes = Math.max(minBoxes, 8);

  return {
    tier: tier,
    targetDiff: targetDiff,
    minBoxes: minBoxes,
    maxBoxes: maxBoxes
  };
}

function main() {
  var t0 = Date.now();
  var tasks = buildTaskSpecs();
  console.log('[factory-build] Generating & evaluating ' + tasks.length + ' candidate levels across multi-core workers...');

  runWorkers(tasks)
    .then(function (results) {
      var stats = {
        totalCandidates: results.length,
        rejectedGenFail: 0,
        rejectedUnsolvable: 0,
        rejectedTooSimple: 0,
        rejectedTooSimilar: 0,
        acceptedPool: 0
      };

      var pool = [];
      for (var i = 0; i < results.length; i++) {
        var r = results[i];
        if (r.rejected === 'gen_fail') stats.rejectedGenFail++;
        else if (r.rejected === 'unsolvable') stats.rejectedUnsolvable++;
        else if (r.rejected === 'too_simple') stats.rejectedTooSimple++;
        else pool.push(r);
      }

      // 对候选池内部先做结构指纹去重（保留多样性，同时保证足够候选量）
      pool.sort(function (a, b) {
        return a.m[3] - b.m[3];
      });

      var dedupedPool = [];
      var SIM_THRESHOLD = 0.9965;
      for (var j = 0; j < pool.length; j++) {
        var cand = pool[j];
        var tooClose = false;
        var checkStart = Math.max(0, dedupedPool.length - 40);
        for (var k = dedupedPool.length - 1; k >= checkStart; k--) {
          var prev = dedupedPool[k];
          if (prev.r[0] === cand.r[0] && prev.r[1] === cand.r[1] && prev.r[5] === cand.r[5]) {
            if (cosineSimilarity(prev.fp, cand.fp) > SIM_THRESHOLD) {
              tooClose = true;
              break;
            }
          }
        }
        if (tooClose) {
          stats.rejectedTooSimilar++;
        } else {
          dedupedPool.push(cand);
        }
      }
      stats.acceptedPool = dedupedPool.length;
      console.log('[factory-build] Filter stats:', stats);

      if (dedupedPool.length < 517) {
        throw new Error('Insufficient candidates after filtering: ' + dedupedPool.length);
      }

      // 构建 1..3 手工教学关 + 4..520 锯齿曲线排期关
      var Gen = require(path.join(APP_DIR, 'level-generator.js'));
      var Solver = require(path.join(APP_DIR, 'tools', 'solver.js'));
      var Bots = require(path.join(APP_DIR, 'tools', 'bot-players.js'));

      var finalLevels = [];
      var tutorials = [
        Gen.buildTutorialLevel1(),
        Gen.buildTutorialLevel2(),
        Gen.buildTutorialLevel3()
      ];

      for (var ti = 0; ti < tutorials.length; ti++) {
        var tl = tutorials[ti];
        var tm = Solver.prepareLevelModel(tl);
        var ts = Solver.solveLevel(tl, { model: tm });
        var tb = Bots.evaluateBots(tl, { model: tm, runsPerTier: 200 });
        if (!ts.solvable) throw new Error('Tutorial level ' + tl.level + ' failed solver!');
        finalLevels.push({
          id: tl.level,
          seed: 0,
          tier: 'tutorial',
          title: tl.title,
          cardId: tl.cardId,
          r: [tl.boxQueue.length, 3, 3, 2, 0, 0],
          sol: ts.solutionOrder,
          m: [ts.minBufferNeeded, ts.deadEndRate, ts.forcedSteps, tb.predictedFailRate]
        });
      }

      var used = new Uint8Array(dedupedPool.length);
      var recentFingerprints = [];
      var totalSlots = 520;

      for (var lv = 4; lv <= totalSlots; lv++) {
        var slot = getSlotTarget(lv);
        var bestIdx = -1;
        var bestCost = Infinity;

        for (var ci = 0; ci < dedupedPool.length; ci++) {
          if (used[ci]) continue;
          var cItem = dedupedPool[ci];
          var diffErr = Math.abs(cItem.m[3] - slot.targetDiff);
          var boxErr = 0;
          if (cItem.r[0] < slot.minBoxes) boxErr = (slot.minBoxes - cItem.r[0]) * 0.08;
          else if (cItem.r[0] > slot.maxBoxes) boxErr = (cItem.r[0] - slot.maxBoxes) * 0.08;

          // 避免相邻 5 关出现相同布局风格或过高结构相似度
          var stylePenalty = 0;
          for (var rf = Math.max(0, recentFingerprints.length - 4); rf < recentFingerprints.length; rf++) {
            var recent = recentFingerprints[rf];
            if (recent.style === cItem.r[5]) stylePenalty += 0.05;
            if (cosineSimilarity(recent.fp, cItem.fp) > 0.992) stylePenalty += 0.12;
          }

          var cost = diffErr + boxErr + stylePenalty;
          if (cost < bestCost) {
            bestCost = cost;
            bestIdx = ci;
          }
        }

        if (bestIdx === -1) throw new Error('Failed to schedule level ' + lv);
        used[bestIdx] = 1;
        var chosen = dedupedPool[bestIdx];
        recentFingerprints.push({ style: chosen.r[5], fp: chosen.fp });

        finalLevels.push({
          id: lv,
          seed: chosen.seed,
          tier: slot.tier,
          title: Knowledge.buildLevelTitle(lv, slot.tier),
          cardId: (lv - 1) % Knowledge.KNOWLEDGE_CARDS.length,
          r: chosen.r,
          sol: chosen.sol,
          m: chosen.m
        });
      }

      // 写出版本化关卡包 (UMD)
      var packPayload = {
        packVersion: '1.0.0',
        generatedAt: new Date().toISOString(),
        totalLevels: finalLevels.length,
        knowledgeCards: Knowledge.KNOWLEDGE_CARDS,
        levels: finalLevels
      };

      var packCode =
        '/**\n' +
        ' * 榫卯打螺丝 - 版本化离线 AI 关卡包 v1.0.0 (' + finalLevels.length + ' 关)\n' +
        ' * 由 tools/factory-build.js 离线求解器与四档模拟玩家筛选排期生成\n' +
        ' */\n' +
        '(function (global) {\n' +
        '  \'use strict\';\n' +
        '  var PACK = ' + JSON.stringify(packPayload) + ';\n' +
        '  global.LubanLevelPack = PACK;\n' +
        '  if (typeof module !== \'undefined\' && module.exports) {\n' +
        '    module.exports = PACK;\n' +
        '  }\n' +
        '})(typeof window !== \'undefined\' ? window : globalThis);\n';

      fs.writeFileSync(PACK_PATH, packCode, 'utf8');
      fs.writeFileSync(WX_PACK_PATH, packCode, 'utf8');

      var tierCounts = { tutorial: 0, relief: 0, normal: 0, hard: 0, super_hard: 0 };
      var diffSumByTier = { tutorial: 0, relief: 0, normal: 0, hard: 0, super_hard: 0 };
      for (var fi = 0; fi < finalLevels.length; fi++) {
        var fl = finalLevels[fi];
        tierCounts[fl.tier] = (tierCounts[fl.tier] || 0) + 1;
        diffSumByTier[fl.tier] = (diffSumByTier[fl.tier] || 0) + fl.m[3];
      }
      var avgDiffByTier = {};
      Object.keys(tierCounts).forEach(function (t) {
        avgDiffByTier[t] = tierCounts[t] ? Number((diffSumByTier[t] / tierCounts[t]).toFixed(4)) : 0;
      });

      var report = {
        packVersion: '1.0.0',
        elapsedMs: Date.now() - t0,
        totalLevels: finalLevels.length,
        packSizeKB: Number((Buffer.byteLength(packCode, 'utf8') / 1024).toFixed(1)),
        filterStats: stats,
        tierCounts: tierCounts,
        avgPredictedFailRateByTier: avgDiffByTier
      };
      fs.writeFileSync(REPORT_PATH, JSON.stringify(report, null, 2), 'utf8');
      console.log('[factory-build] SUCCESS:', JSON.stringify(report, null, 2));
    })
    .catch(function (err) {
      console.error('[factory-build] FAILED:', err);
      process.exit(1);
    });
}

main();
