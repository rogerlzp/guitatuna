/**
 * 榫卯打螺丝 - 状态空间求解器与双模物理复核器 (tools/solver.js)
 * 状态定义：(remainingScrewsMask, boxIdx, boxFill, bufferCounts)
 * 输出：
 *  - solvable: 5 孔下是否可解
 *  - minBufferNeeded: 最少需要几个缓冲孔 (1..5)
 *  - deadEndRate: 从可达可解状态随机走一步合法操作进入无解死路的比例
 *  - forcedSteps: 唯一不死路操作（必须按固定顺序走）的步数
 *  - strictPhysicsVerified: 在 physics.js 固定步长下「快点」与「等稳」双模式均通过
 */
'use strict';

var Physics = require('../physics.js');

function prepareLevelModel(levelSpec, occlusionThreshold) {
  var screws = levelSpec.screws;
  var plates = levelSpec.plates;
  var N = screws.length;
  var numColors = 0;
  for (var i = 0; i < N; i++) {
    if (screws[i].color + 1 > numColors) numColors = screws[i].color + 1;
  }
  for (var b = 0; b < levelSpec.boxQueue.length; b++) {
    if (levelSpec.boxQueue[b] + 1 > numColors) numColors = levelSpec.boxQueue[b] + 1;
  }

  var maskInfo = Physics.computePlateOcclusionMasks(levelSpec, occlusionThreshold || 3.5);
  var screwColors = new Uint8Array(N);
  var screwLayers = new Uint8Array(N);
  var screwIds = new Int32Array(N);
  for (var si = 0; si < N; si++) {
    screwColors[si] = screws[si].color;
    screwLayers[si] = screws[si].layer;
    screwIds[si] = screws[si].id;
  }

  var plateModels = [];
  for (var pi = 0; pi < plates.length; pi++) {
    var ps = plates[pi];
    var m = maskInfo.masksByPlateId[ps.id];
    var plateScrewMask = 0n;
    var hangByBit = [];
    var sweepByBit = [];
    for (var hi = 0; hi < ps.holes.length; hi++) {
      var sid = ps.holes[hi].screwId;
      var sIdx = maskInfo.screwIndexById[sid];
      var bit = 1n << BigInt(sIdx);
      plateScrewMask |= bit;
      hangByBit.push({ bit: bit, mask: m.hangMasks[sid] || 0n });
      sweepByBit.push({ bit: bit, mask: m.sweepMasks[sid] || 0n });
    }
    plateModels.push({
      id: ps.id,
      layer: ps.layer,
      plateScrewMask: plateScrewMask,
      pinnedMask: m.pinnedMask,
      hangByBit: hangByBit,
      sweepByBit: sweepByBit
    });
  }

  return {
    N: N,
    numColors: numColors,
    allMask: (1n << BigInt(N)) - 1n,
    boxQueue: levelSpec.boxQueue,
    screwColors: screwColors,
    screwLayers: screwLayers,
    screwIds: screwIds,
    plateModels: plateModels,
    screwIndexById: maskInfo.screwIndexById
  };
}

function getAvailableMask(model, remMask, useSweep) {
  var occ = 0n;
  var plates = model.plateModels;
  for (var i = 0; i < plates.length; i++) {
    var p = plates[i];
    var rem = remMask & p.plateScrewMask;
    if (rem === 0n) continue;
    if ((rem & (rem - 1n)) !== 0n) {
      occ |= p.pinnedMask;
    } else {
      var arr = useSweep ? p.sweepByBit : p.hangByBit;
      for (var k = 0; k < arr.length; k++) {
        if (arr[k].bit === rem) {
          occ |= arr[k].mask;
          break;
        }
      }
    }
  }
  return remMask & ~occ;
}

function applyMove(model, state, screwIdx, bufferCap) {
  var col = model.screwColors[screwIdx];
  var remMask = state.remMask & ~(1n << BigInt(screwIdx));
  var boxIdx = state.boxIdx;
  var boxFill = state.boxFill;
  var buf = state.buf.slice();
  var bufLen = state.bufLen;
  var boxQueue = model.boxQueue;

  if (boxIdx < boxQueue.length && col === boxQueue[boxIdx]) {
    boxFill++;
    if (boxFill === 3) {
      boxIdx++;
      boxFill = 0;
    }
  } else {
    buf[col]++;
    bufLen++;
    if (bufLen >= bufferCap) {
      // 检查当前盒是否还有可能被排空？若新放入的不匹配当前盒，且已满 bufferCap，先看能否 drain
      // 实际上只有换盒时才能 drain，当前步不换盒所以直接满载失败
      return null;
    }
  }

  // 自动将缓冲孔中匹配当前目标盒的螺丝排入目标盒
  while (boxIdx < boxQueue.length) {
    var want = boxQueue[boxIdx];
    var take = Math.min(3 - boxFill, buf[want]);
    if (take > 0) {
      buf[want] -= take;
      bufLen -= take;
      boxFill += take;
      if (boxFill === 3) {
        boxIdx++;
        boxFill = 0;
        continue;
      }
    }
    break;
  }

  if (bufLen >= bufferCap) return null;

  return {
    remMask: remMask,
    boxIdx: boxIdx,
    boxFill: boxFill,
    buf: buf,
    bufLen: bufLen,
    maxBufUsed: Math.max(state.maxBufUsed || 0, bufLen)
  };
}

function encodeStateKey(state) {
  var bufKey = '';
  for (var i = 0; i < state.buf.length; i++) {
    bufKey += String(state.buf[i]) + ',';
  }
  return state.remMask.toString(36) + '|' + state.boxIdx + '|' + state.boxFill + '|' + bufKey;
}

/**
 * 束搜索 + 剪枝求解器（支持指定缓冲容量 bufferCap）
 */
function searchSolution(model, bufferCap, options) {
  options = options || {};
  var beamWidth = options.beamWidth || 90;
  var maxDepth = model.N;

  var initBuf = new Uint8Array(model.numColors);
  var startState = {
    remMask: model.allMask,
    boxIdx: 0,
    boxFill: 0,
    buf: initBuf,
    bufLen: 0,
    maxBufUsed: 0,
    path: []
  };

  // 若初始已为空（不可能），直接返回
  if (model.N === 0) return { solvable: true, path: [], maxBufUsed: 0 };

  var layer = [startState];
  var boxQueue = model.boxQueue;

  for (var depth = 0; depth < maxDepth; depth++) {
    if (layer.length === 0) return { solvable: false, path: null };

    var nextMap = new Map();
    for (var li = 0; li < layer.length; li++) {
      var st = layer[li];
      var avail = getAvailableMask(model, st.remMask, false);
      if (avail === 0n) continue;

      var wantCol = st.boxIdx < boxQueue.length ? boxQueue[st.boxIdx] : -1;
      var nextWantCol = st.boxIdx + 1 < boxQueue.length ? boxQueue[st.boxIdx + 1] : -1;

      for (var idx = 0; idx < model.N; idx++) {
        if (((avail >> BigInt(idx)) & 1n) === 0n) continue;
        var ns = applyMove(model, st, idx, bufferCap);
        if (!ns) continue;

        ns.path = st.path.concat(idx);

        // 如果是最后一步且全部清空
        if (depth === maxDepth - 1 && ns.remMask === 0n && ns.boxIdx === boxQueue.length && ns.bufLen === 0) {
          return {
            solvable: true,
            path: ns.path,
            maxBufUsed: ns.maxBufUsed
          };
        }

        // 启发式评分：优先缓冲占孔少、推进目标盒多、颜色匹配当前/下一盒、低层板被解锁
        var c = model.screwColors[idx];
        var matchScore = c === wantCol ? 45 : (c === nextWantCol ? 15 : 0);
        var score =
          ns.boxIdx * 100 +
          ns.boxFill * 28 -
          ns.bufLen * 42 -
          ns.maxBufUsed * 8 +
          matchScore +
          model.screwLayers[idx] * 3;

        var key = encodeStateKey(ns);
        var existing = nextMap.get(key);
        if (!existing || score > existing.score) {
          ns.score = score;
          nextMap.set(key, ns);
        }
      }
    }

    var nextArr = Array.from(nextMap.values());
    nextArr.sort(function (a, b) {
      return b.score - a.score;
    });
    if (nextArr.length > beamWidth) {
      nextArr.length = beamWidth;
    }
    layer = nextArr;
  }

  return { solvable: false, path: null };
}

/**
 * 快速检查某中间状态是否仍可解（轻量剪枝束搜索，用于死路率与强制步数评估）
 */
function isStateSolvableFast(model, state, bufferCap, beamWidth) {
  var remSteps = model.N - state.pathLength;
  if (remSteps <= 0) {
    return state.remMask === 0n && state.boxIdx === model.boxQueue.length && state.bufLen === 0;
  }

  var layer = [state];
  var boxQueue = model.boxQueue;
  var bw = beamWidth || 28;

  for (var d = 0; d < remSteps; d++) {
    if (layer.length === 0) return false;
    var nextMap = new Map();
    for (var i = 0; i < layer.length; i++) {
      var st = layer[i];
      var avail = getAvailableMask(model, st.remMask, false);
      if (avail === 0n) continue;
      var wantCol = st.boxIdx < boxQueue.length ? boxQueue[st.boxIdx] : -1;

      for (var idx = 0; idx < model.N; idx++) {
        if (((avail >> BigInt(idx)) & 1n) === 0n) continue;
        var ns = applyMove(model, st, idx, bufferCap);
        if (!ns) continue;
        if (d === remSteps - 1 && ns.remMask === 0n && ns.boxIdx === boxQueue.length && ns.bufLen === 0) {
          return true;
        }
        var score =
          ns.boxIdx * 100 +
          ns.boxFill * 25 -
          ns.bufLen * 44 +
          (model.screwColors[idx] === wantCol ? 40 : 0);
        var key = encodeStateKey(ns);
        var ex = nextMap.get(key);
        if (!ex || score > ex.score) {
          ns.score = score;
          nextMap.set(key, ns);
        }
      }
    }
    var arr = Array.from(nextMap.values());
    arr.sort(function (a, b) {
      return b.score - a.score;
    });
    if (arr.length > bw) arr.length = bw;
    layer = arr;
  }
  return false;
}

/**
 * 在完整 LubanPhysics 实例上执行双模式严格复核：
 *  1. settledMode：每拧一颗螺丝等待摆动彻底稳定
 *  2. fastClickMode：每拧一颗螺丝仅推进 3 帧（遇扫掠遮挡则等到扫掠安全再点击）
 */
function verifyDualPhysicsModes(levelSpec, solutionOrder, bufferCap) {
  var cap = bufferCap || 5;
  if (!solutionOrder || solutionOrder.length !== levelSpec.screws.length) return false;

  function runSingleMode(fastMode) {
    var world = Physics.createPhysicsWorld({ width: 390, playBottom: 595 });
    world.loadLevel(levelSpec);

    var boxIdx = 0;
    var boxFill = 0;
    var buf = [];

    function drain() {
      var moved = true;
      while (moved && boxIdx < levelSpec.boxQueue.length) {
        moved = false;
        var want = levelSpec.boxQueue[boxIdx];
        for (var i = 0; i < buf.length && boxFill < 3; ) {
          if (buf[i] === want) {
            buf.splice(i, 1);
            boxFill++;
            moved = true;
          } else {
            i++;
          }
        }
        if (boxFill === 3) {
          boxIdx++;
          boxFill = 0;
          moved = true;
        }
      }
    }

    for (var s = 0; s < solutionOrder.length; s++) {
      var sid = solutionOrder[s];
      var screw = world.screwById[sid];
      if (!screw || screw.state !== 'pinned') return false;

      if (fastMode) {
        // 快点模式：若被摆动扫掠区遮挡，步进直到摆动解除遮挡（最多 125 帧）
        for (var wait = 0; wait < 125; wait++) {
          world.updateOcclusion();
          if (!screw.occluded) break;
          world.stepFixed();
        }
      } else {
        world.settleAllSwings();
      }

      if (screw.occluded) return false;
      world.detachScrew(sid);

      var col = screw.color;
      if (boxIdx < levelSpec.boxQueue.length && col === levelSpec.boxQueue[boxIdx]) {
        boxFill++;
        if (boxFill === 3) {
          boxIdx++;
          boxFill = 0;
          drain();
        }
      } else {
        buf.push(col);
        drain();
        if (buf.length >= cap) return false;
      }

      if (fastMode) {
        world.stepFixed();
        world.stepFixed();
        world.stepFixed();
      } else {
        world.settleAllSwings();
      }
    }

    drain();
    return boxIdx === levelSpec.boxQueue.length && buf.length === 0;
  }

  return runSingleMode(false) && runSingleMode(true);
}

/**
 * 综合求解并量化关卡结构难度特征：
 *  solvable, minBufferNeeded, deadEndRate, forcedSteps, strictPhysicsVerified, solutionOrder
 */
function solveLevel(levelSpec, options) {
  options = options || {};
  var bufferCap = options.bufferCap || 5;
  var model = options.model || prepareLevelModel(levelSpec);

  // 1. 若关卡自带 solutionOrder，先试跑一遍，不依赖它作唯一判定
  var mainSearch = searchSolution(model, bufferCap, { beamWidth: options.beamWidth || 72 });
  if (!mainSearch.solvable && levelSpec.solutionOrder) {
    // 尝试更宽束搜索一次
    mainSearch = searchSolution(model, bufferCap, { beamWidth: 180 });
  }

  if (!mainSearch.solvable) {
    return {
      solvable: false,
      minBufferNeeded: 99,
      deadEndRate: 1,
      forcedSteps: 0,
      strictPhysicsVerified: false,
      solutionOrder: null
    };
  }

  var solutionOrder = mainSearch.path.map(function (idx) {
    return model.screwIds[idx];
  });

  // 2. 在 physics.js 固定步长快点+等稳双模式下严格复核
  var strictOk = verifyDualPhysicsModes(levelSpec, solutionOrder, bufferCap);
  if (!strictOk) {
    return {
      solvable: false,
      minBufferNeeded: 99,
      deadEndRate: 1,
      forcedSteps: 0,
      strictPhysicsVerified: false,
      solutionOrder: null
    };
  }

  // 3. 计算最少需要的缓冲孔数 (1..bufferCap)
  // 注：applyMove 检查 bufLen >= cap 即失败，故实际可用暂存上限为 cap - 1 颗（即缓冲容量 minBufCap 表示 5 孔规则下的 capacity）
  var minBufferCap = bufferCap;
  for (var cap = 2; cap < bufferCap; cap++) {
    var sub = searchSolution(model, cap, { beamWidth: 56 });
    if (sub.solvable) {
      minBufferCap = cap;
      break;
    }
  }
  // 转成至少占用的缓冲孔槽位数（capacity 2 -> 至少 1 孔，capacity 5 -> 至少 4 孔；若0暂存即可解则 0）
  var minBufferNeeded = Math.max(0, minBufferCap - 1);
  if (searchSolution(model, 1, { beamWidth: 40 }).solvable) {
    minBufferNeeded = 0;
  }

  // 4. 沿可解路径抽样计算死路率 (deadEndRate) 与强制步数 (forcedSteps)
  var deadMoves = 0;
  var totalLegalMoves = 0;
  var forcedSteps = 0;

  var st = {
    remMask: model.allMask,
    boxIdx: 0,
    boxFill: 0,
    buf: new Uint8Array(model.numColors),
    bufLen: 0,
    maxBufUsed: 0
  };

  var stepStride = Math.max(1, Math.floor(model.N / 7));
  for (var step = 0; step < mainSearch.path.length; step++) {
    var chosenIdx = mainSearch.path[step];
    if (step % stepStride === 0) {
      var avail = getAvailableMask(model, st.remMask, false);
      var aliveCount = 0;
      var stepLegal = 0;

      for (var cand = 0; cand < model.N; cand++) {
        if (((avail >> BigInt(cand)) & 1n) === 0n) continue;
        stepLegal++;
        totalLegalMoves++;
        if (cand === chosenIdx) {
          aliveCount++;
          continue;
        }
        var ns = applyMove(model, st, cand, bufferCap);
        if (!ns) {
          deadMoves++;
          continue;
        }
        ns.pathLength = step + 1;
        if (isStateSolvableFast(model, ns, bufferCap, 16)) {
          aliveCount++;
        } else {
          deadMoves++;
        }
      }
      if (stepLegal > 1 && aliveCount === 1) {
        forcedSteps += stepStride;
      }
    }

    st = applyMove(model, st, chosenIdx, bufferCap);
    if (!st) break;
  }

  var deadEndRate = totalLegalMoves > 0 ? Number((deadMoves / totalLegalMoves).toFixed(4)) : 0;

  return {
    solvable: true,
    minBufferNeeded: minBufferNeeded,
    deadEndRate: deadEndRate,
    forcedSteps: forcedSteps,
    strictPhysicsVerified: true,
    solutionOrder: solutionOrder
  };
}

module.exports = {
  prepareLevelModel: prepareLevelModel,
  getAvailableMask: getAvailableMask,
  applyMove: applyMove,
  solveLevel: solveLevel,
  verifyDualPhysicsModes: verifyDualPhysicsModes
};
