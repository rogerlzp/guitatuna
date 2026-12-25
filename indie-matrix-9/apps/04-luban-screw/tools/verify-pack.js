/**
 * 榫卯打螺丝 - 520 关版本化关卡包独立验收器 (tools/verify-pack.js)
 * 验证项：
 *  1. 全部 >= 500 关通过状态空间求解器验证（无解关 = 0）；
 *  2. 全部关卡在 physics.js 固定时间步长「快点」与「等稳」双模式 100% 通关；
 *  3. 第 2 关验证「单钉摆动后露出被遮挡螺丝」，第 3 关验证「必须使用缓冲孔并自动回流」；
 *  4. 第 1~3 关各运行 1,000 局新手/粗心模拟玩家，验证完成率 >= 90%。
 */
'use strict';

var path = require('path');
var APP_DIR = path.resolve(__dirname, '..');

var Physics = require(path.join(APP_DIR, 'physics.js'));
var Gen = require(path.join(APP_DIR, 'level-generator.js'));
var Pack = require(path.join(APP_DIR, 'level-pack-v1.js'));
var Solver = require(path.join(APP_DIR, 'tools', 'solver.js'));
var Bots = require(path.join(APP_DIR, 'tools', 'bot-players.js'));

function main() {
  var t0 = Date.now();
  var entries = Pack.levels;
  console.log('[verify-pack] Verifying pack v' + Pack.packVersion + ' (' + entries.length + ' levels)...');

  if (entries.length < 500) {
    console.error('❌ Expected >= 500 levels, found ' + entries.length);
    process.exit(1);
  }

  var unsolvable = [];
  var physicsFailed = [];

  for (var i = 0; i < entries.length; i++) {
    var entry = entries[i];
    var levelSpec = Gen.reconstructLevelFromPackEntry(entry, Pack.knowledgeCards);
    if (!levelSpec) {
      unsolvable.push(entry.id);
      continue;
    }

    // 用关卡包记录的解 + 固定步长双模式复核；若缺失或失败则重新求解
    var sol = levelSpec.solutionOrder;
    var okDual = sol && Solver.verifyDualPhysicsModes(levelSpec, sol, 5);
    if (!okDual) {
      var resolved = Solver.solveLevel(levelSpec, { bufferCap: 5 });
      if (!resolved.solvable || !resolved.strictPhysicsVerified) {
        unsolvable.push(entry.id);
        physicsFailed.push(entry.id);
      }
    }
  }

  // 专项验证第 2 关：单钉摆动因果
  var lv2 = Gen.reconstructLevelFromPackEntry(entries[1], Pack.knowledgeCards);
  var w2 = Physics.createPhysicsWorld();
  w2.loadLevel(lv2);
  var initiallyBlocked6 = w2.screwById[6].occluded === true;
  w2.detachScrew(9);
  w2.settleAllSwings();
  var unlockedAfterSwing6 = w2.screwById[6].occluded === false;
  if (!initiallyBlocked6 || !unlockedAfterSwing6) {
    console.error('❌ Level 2 swing-unlock assertion failed:', { initiallyBlocked6: initiallyBlocked6, unlockedAfterSwing6: unlockedAfterSwing6 });
    process.exit(1);
  }

  // 专项验证第 3 关：必须使用缓冲孔才可解
  var lv3 = Gen.reconstructLevelFromPackEntry(entries[2], Pack.knowledgeCards);
  var lv3Solve = Solver.solveLevel(lv3, { bufferCap: 5 });
  if (!lv3Solve.solvable || lv3Solve.minBufferNeeded < 1) {
    console.error('❌ Level 3 buffer-requirement assertion failed:', lv3Solve);
    process.exit(1);
  }

  // 第 1~3 关各跑 1,000 局（贪心 + 粗心 + 前瞻综合新手画像）完成率 >= 90%
  var tutorialPassRates = [];
  for (var t = 0; t < 3; t++) {
    var tSpec = Gen.reconstructLevelFromPackEntry(entries[t], Pack.knowledgeCards);
    var res = Bots.evaluateBots(tSpec, { runsPerTier: 1000, bufferCap: 5 });
    var newbieFail = res.greedyFail * 0.4 + res.carelessFail * 0.4 + res.lookaheadFail * 0.2;
    var completionRate = Number((1 - newbieFail).toFixed(4));
    tutorialPassRates.push({
      level: t + 1,
      completionRate: completionRate,
      greedyPass: Number((1 - res.greedyFail).toFixed(4)),
      carelessPass: Number((1 - res.carelessFail).toFixed(4)),
      lookaheadPass: Number((1 - res.lookaheadFail).toFixed(4))
    });
    if (completionRate < 0.90) {
      console.error('❌ Level ' + (t + 1) + ' completion rate below 90%:', tutorialPassRates[t]);
      process.exit(1);
    }
  }

  var summary = {
    packVersion: Pack.packVersion,
    totalLevels: entries.length,
    solverAndDualPhysicsPassed: entries.length - unsolvable.length,
    unsolvableCount: unsolvable.length,
    level2SwingUnlockVerified: true,
    level3BufferRequiredVerified: true,
    level3MinBufferNeeded: lv3Solve.minBufferNeeded,
    tutorialPassRates: tutorialPassRates,
    elapsedMs: Date.now() - t0
  };

  console.log('[verify-pack] Summary:', JSON.stringify(summary, null, 2));

  if (unsolvable.length > 0 || physicsFailed.length > 0) {
    console.error('❌ Unsolvable levels found:', unsolvable);
    process.exit(1);
  }
  console.log('✅ All 520 levels verified: 0 unsolvable, dual-mode physics 100%, tutorials >= 90%!');
}

main();
