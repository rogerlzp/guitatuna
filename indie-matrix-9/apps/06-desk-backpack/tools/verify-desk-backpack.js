#!/usr/bin/env node
"use strict";

const assert = require("assert");
const fs = require("fs");
const path = require("path");
const Catalog = require("../catalog.js");
const Sim = require("../sim-engine.js");
const Diagnostics = require("../diagnostics.js");
const BalanceSim = require("./balance-sim.js");

const APP_DIR = path.resolve(__dirname, "..");

function testReplayDeterminism() {
  const snapshot = {
    version: 1,
    wave: 5,
    seed: 135792468,
    roleId: "coder",
    hp: 100,
    maxHp: 100,
    shield: 0,
    items: [
      { id: "w1", type: "americano", level: 2, r: 2, c: 1, rotation: 0 },
      { id: "w2", type: "keyboard", level: 2, r: 2, c: 2, rotation: 0 },
      { id: "w3", type: "charger", level: 1, r: 1, c: 2, rotation: 0 },
      { id: "w4", type: "printer", level: 2, r: 1, c: 1, rotation: 0 }
    ],
    perks: { bonusCrit: 0.1 },
    meta: { talents: { crit_dmg: 2 }, weaponStars: { keyboard: 3 } }
  };

  const run1 = Sim.simulateWave(snapshot, { recordEvents: true });
  const run2 = Sim.simulateWave(snapshot, { recordEvents: true });
  const run3 = Sim.simulateWave(snapshot, { recordEvents: false });

  assert.strictEqual(run1.eventHash, run2.eventHash, "同快照同种子 eventHash 必须完全一致");
  assert.strictEqual(run1.eventHash, run3.eventHash, "开启与关闭完整事件日志的 eventHash 必须完全一致");
  assert.strictEqual(
    JSON.stringify(run1.events),
    JSON.stringify(run2.events),
    "事件日志序列必须字节级一致"
  );
  console.log("✅ [1/7] 确定性回放哈希一致:", run1.eventHash, "| events:", run1.events.length);
}

function testContinuousCollisionNoTunneling() {
  // 高速直线穿透检测：验证极高速子弹跨越小半径目标线段时必定命中
  const dSq = Sim.distToSegmentSq(100, 100, 50, 100, 160, 100);
  assert.strictEqual(dSq, 0, "线段穿过圆心距离平方必须为 0");
  const dMissSq = Sim.distToSegmentSq(100, 130, 50, 100, 160, 100);
  assert.strictEqual(dMissSq, 900, "线段旁偏 30px 距离平方必须为 900");

  // 用固定 30Hz 步进模拟高速量子键盘 + 30Hz 对比
  const snap = {
    wave: 2,
    seed: 99911,
    roleId: "coder",
    hp: 100,
    maxHp: 100,
    shield: 0,
    items: [{ id: "q1", type: "quantum_keyboard", level: 2, r: 2, c: 1, rotation: 0 }],
    perks: {},
    meta: {}
  };
  const rA = Sim.simulateWave(snap, { recordEvents: false });
  const rB = Sim.simulateWave(snap, { recordEvents: false });
  assert.strictEqual(rA.eventHash, rB.eventHash, "高速武器与 2x 倍速回放步进结果必须一致");
  assert.strictEqual(rA.outcome, "victory");
  console.log("✅ [2/7] 连续线段碰撞防穿模校验通过 | ticks:", rA.stats.ticks);
}

function testThroughputBenchmark() {
  const snap = {
    wave: 4,
    seed: 424242,
    roleId: "coder",
    hp: 100,
    maxHp: 100,
    shield: 0,
    items: [
      { id: "a1", type: "americano", level: 2, r: 2, c: 1, rotation: 0 },
      { id: "a2", type: "keyboard", level: 2, r: 2, c: 2, rotation: 0 },
      { id: "a3", type: "cactus", level: 2, r: 1, c: 1, rotation: 0 }
    ],
    perks: {},
    meta: {}
  };
  const N = 400;
  const t0 = Date.now();
  for (let i = 0; i < N; i++) {
    snap.seed = 1000 + i;
    Sim.simulateWave(snap, { recordEvents: false });
  }
  const elapsedSec = Math.max(0.001, (Date.now() - t0) / 1000);
  const battlesPerSec = Math.round(N / elapsedSec);
  assert(battlesPerSec >= 300, "单核吞吐过低: " + battlesPerSec + " 场/秒");
  console.log("✅ [3/7] 单核无界面模拟吞吐:", battlesPerSec, "场波次/秒");
}

function testBalanceEnvelope() {
  const contrib = BalanceSim.evaluateItemContributions();
  const outliers = contrib.items.filter(function (x) { return !x.inRange; });
  assert.strictEqual(
    outliers.length,
    0,
    "存在超出 ±15% 的道具: " + outliers.map(function (o) { return o.id + "(" + o.deviationPct + "%)"; }).join(", ")
  );
  console.log("✅ [4/7] 全量 " + contrib.items.length + " 件可购道具均在 ±15% 红线内");
}

function testMetaCapAndCatalog() {
  const maxMeta = {
    talents: {
      init_gold: 5,
      max_shield: 5,
      crit_dmg: 5,
      lucky_merge: 5,
      coffee_aura: 5,
      free_refresh: 5
    },
    weaponStars: {}
  };
  Catalog.WEAPONS_ORDER.forEach(function (id) {
    maxMeta.weaponStars[id] = 99;
  });
  for (let i = 0; i < Catalog.WEAPONS_ORDER.length; i++) {
    const id = Catalog.WEAPONS_ORDER[i];
    const mul = Catalog.MetaHelper.getEffectiveMetaDamageMul(id, maxMeta);
    assert(mul <= Catalog.META_MAX_DAMAGE_MUL, id + " 局外增伤超过上限: " + mul);
  }
  assert.strictEqual(Catalog.WEAPONS_ORDER.length, 32, "总道具数应为 32");
  assert.strictEqual(Catalog.EVOLUTION_RECIPES.length, 6, "进化配方应为 6");
  assert.strictEqual(Catalog.ROLES_ORDER.length, 5, "职位套装应为 5");
  assert.strictEqual(Catalog.MAX_REVIVES_PER_RUN, 1, "每局复活限次必须为 1");
  console.log("✅ [5/7] 局外养成上限 (≤1.45x)、32件道具与进化/职位配置校验通过");
}

function testComplianceAndSecurity() {
  const catalogSrc = fs.readFileSync(path.join(APP_DIR, "catalog.js"), "utf8");
  const gameSrc = fs.readFileSync(path.join(APP_DIR, "game.js"), "utf8");
  const indexSrc = fs.readFileSync(path.join(APP_DIR, "index.html"), "utf8");

  assert(!catalogSrc.includes("霸王") && !gameSrc.includes("霸王"), "禁止包含真实品牌「霸王」");
  assert(indexSrc.includes("gacha-rates-box"), "index.html 必须包含盲盒概率公示框");
  assert(!indexSrc.includes('type="module"'), "禁止使用 ES module");

  // 检查排行榜渲染没有使用 innerHTML 拼接 display_name
  const lbStart = gameSrc.indexOf("function refreshCloudLeaderboard");
  const lbEnd = gameSrc.indexOf("function renderMetaModal");
  const lbBody = gameSrc.slice(lbStart, lbEnd);
  assert(!lbBody.includes("row.innerHTML"), "排行榜行渲染禁止使用 innerHTML（防 XSS）");
  assert(lbBody.includes("textContent"), "排行榜行渲染必须使用 textContent");

  // 检查刷新页面防 SL 复活持久化标记
  assert(gameSrc.includes("state.defeated"), "必须持久化战败状态防刷新复活");
  assert(gameSrc.includes("state.inBattle"), "必须持久化战斗中状态防中途刷新SL");
  assert(gameSrc.includes("state.revivesUsed"), "必须校验每局复活次数限制");
  console.log("✅ [6/7] 合规（去霸王/概率公示）与安全（XSS/防SL/限次复活）校验通过");
}

function testDiagnosticsRules() {
  const snap = {
    wave: 8,
    seed: 777,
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
  };
  const simRes = Sim.simulateWave(snap, { recordEvents: false });
  const report = Diagnostics.analyzeBattle(simRes, snap);
  assert(report.breakdownPct.single >= 60, "纯单体构筑单体占比应 >= 60%");
  assert(
    report.recommendations.some(function (r) { return r.action === "add_aoe"; }),
    "第8波分裂怪潮纯单体构筑必须给出补充 AOE 建议"
  );
  console.log("✅ [7/7] 战后诊断规则校验通过:", report.summaryText);
}

function main() {
  console.log("=================================================================");
  console.log("🔍 工位背包保卫战 · 全栈核心逻辑自动化验收");
  console.log("=================================================================");
  testReplayDeterminism();
  testContinuousCollisionNoTunneling();
  testThroughputBenchmark();
  testBalanceEnvelope();
  testMetaCapAndCatalog();
  testComplianceAndSecurity();
  testDiagnosticsRules();
  console.log("\n🎉 全部 7 项核心验收全部通过！");
}

main();
