/**
 * 榫卯打螺丝 Screw & Mortise Jam - 共享确定性关卡生成器 (level-generator.js)
 * 职责：
 * 1. 手工精调前 3 关教学关（第1关层级遮挡 -> 第2关单钉摆动 -> 第3关缓冲孔）。
 * 2. 提供 5 种几何排布风格确定性生成器 generateCandidate(seed, recipe)，
 *    内部调用同一份 LubanPhysics 固定步长世界执行真实拆解推演。
 * 3. 提供 reconstructLevelFromPackEntry(entry, cards) 供运行时 100% 确定性重建 520 关关卡包。
 */
(function (global) {
  'use strict';

  var Physics = global.LubanPhysics;
  if (!Physics && typeof require === 'function') {
    Physics = require('./physics');
  }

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

  function randRange(rng, min, max) {
    return min + rng() * (max - min);
  }

  function randInt(rng, min, max) {
    return Math.floor(randRange(rng, min, max + 1));
  }

  function compileRawPlates(rawPlates) {
    var plates = [];
    var screws = [];
    var screwId = 1;

    for (var i = 0; i < rawPlates.length; i++) {
      var rp = rawPlates[i];
      var holes = [];
      var c = Math.cos(rp.angle || 0);
      var s = Math.sin(rp.angle || 0);
      for (var h = 0; h < rp.localHoles.length; h++) {
        var lh = rp.localHoles[h];
        var wx = rp.x + lh.lx * c - lh.ly * s;
        var wy = rp.y + lh.lx * s + lh.ly * c;
        holes.push({ lx: lh.lx, ly: lh.ly, screwId: screwId });
        screws.push({
          id: screwId,
          plateId: rp.id,
          layer: rp.layer,
          color: lh.color,
          x: wx,
          y: wy,
          lx: lh.lx,
          ly: lh.ly
        });
        screwId++;
      }
      plates.push({
        id: rp.id,
        layer: rp.layer,
        shapeType: rp.shapeType,
        params: rp.params,
        x: rp.x,
        y: rp.y,
        angle: rp.angle || 0,
        holes: holes
      });
    }

    return { plates: plates, screws: screws };
  }

  /**
   * 第 1 关：教学「层级遮挡」（3 块板 9 颗螺丝）
   */
  function buildTutorialLevel1() {
    var rawPlates = [
      {
        id: 1,
        layer: 0,
        shapeType: 'bar',
        params: { length: 192, width: 44 },
        x: 195,
        y: 444,
        angle: 0.14,
        localHoles: [
          { lx: -68, ly: 0, color: 2 },
          { lx: 0, ly: 0, color: 2 },
          { lx: 68, ly: 0, color: 2 }
        ]
      },
      {
        id: 2,
        layer: 1,
        shapeType: 'bar',
        params: { length: 192, width: 44 },
        x: 195,
        y: 392,
        angle: -0.52,
        localHoles: [
          { lx: -68, ly: 0, color: 1 },
          { lx: 0, ly: 0, color: 1 },
          { lx: 68, ly: 0, color: 1 }
        ]
      },
      {
        id: 3,
        layer: 2,
        shapeType: 'triangle',
        params: { radius: 68, cornerRadius: 14 },
        x: 195,
        y: 344,
        angle: 0,
        localHoles: [
          { lx: 0, ly: -31, color: 0 },
          { lx: 27, ly: 16, color: 0 },
          { lx: -27, ly: 16, color: 0 }
        ]
      }
    ];
    var built = compileRawPlates(rawPlates);
    return {
      level: 1,
      tier: 'tutorial',
      tutorialTopic: 'occlusion',
      title: '初窥榫卯 · 层级遮挡',
      subtitle: '上层板会压住下层螺丝，先拧顶层朱砂红螺丝！',
      isBoss: false,
      plates: built.plates,
      screws: built.screws,
      boxQueue: [0, 1, 2],
      solutionOrder: [7, 8, 9, 4, 5, 6, 1, 2, 3],
      cardId: 0
    };
  }

  /**
   * 第 2 关：教学「单钉摆动」（4/5 块板 12 颗螺丝）
   * 顶层双钉横板 (id=4) 压住中层竖板顶部红螺丝 (screwId=5, at 165,316)。
   * 拧掉顶板任意 1 颗红螺丝后，顶板绕剩余单钉下垂摆动，露出下方红螺丝！
   */
  function buildTutorialLevel2() {
    var rawPlates = [
      {
        id: 1,
        layer: 0,
        shapeType: 'bar',
        params: { length: 190, width: 42 },
        x: 195,
        y: 486,
        angle: 0,
        localHoles: [
          { lx: -66, ly: 0, color: 2 },
          { lx: 0, ly: 0, color: 2 },
          { lx: 66, ly: 0, color: 2 }
        ]
      },
      {
        id: 2,
        layer: 1,
        shapeType: 'bar',
        params: { length: 144, width: 42 },
        x: 276,
        y: 416,
        angle: Math.PI * 0.5,
        localHoles: [
          { lx: -46, ly: 0, color: 1 },
          { lx: 46, ly: 0, color: 0 }
        ]
      },
      {
        id: 3,
        layer: 1,
        shapeType: 'bar',
        params: { length: 168, width: 42 },
        x: 165,
        y: 374,
        angle: Math.PI * 0.5,
        localHoles: [
          { lx: -58, ly: 0, color: 0 }, // (165, 316) 被顶层板 4 压住！
          { lx: 0, ly: 0, color: 1 },   // (165, 374)
          { lx: 58, ly: 0, color: 1 }   // (165, 432)
        ]
      },
      {
        id: 4,
        layer: 2,
        shapeType: 'bar',
        params: { length: 178, width: 44 },
        x: 195,
        y: 316,
        angle: 0,
        localHoles: [
          { lx: -58, ly: 0, color: 0 }, // (137, 316)
          { lx: 58, ly: 0, color: 0 }   // (253, 316)
        ]
      },
      {
        id: 5,
        layer: 2,
        shapeType: 'bar',
        params: { length: 140, width: 40 },
        x: 195,
        y: 242,
        angle: 0,
        localHoles: [
          { lx: -44, ly: 0, color: 0 },
          { lx: 44, ly: 0, color: 0 }
        ]
      }
    ];
    var built = compileRawPlates(rawPlates);
    return {
      level: 2,
      tier: 'tutorial',
      tutorialTopic: 'swing',
      title: '单钉悬摆 · 重力让路',
      subtitle: '拧掉顶板一颗螺丝，单钉悬垂摆动即可露出被挡螺丝！',
      isBoss: false,
      plates: built.plates,
      screws: built.screws,
      boxQueue: [0, 1, 2, 0],
      solutionOrder: [9, 10, 6, 7, 8, 1, 2, 3, 4, 5, 11, 12],
      cardId: 1
    };
  }

  /**
   * 第 3 关：教学「缓冲孔暂存与自动回流」（4 块板 12 颗螺丝）
   * 顶部三角形木板 4 (3 颗红螺丝) 完全压住中层横板 3 (3 颗蓝螺丝)，
   * 而第 1 个目标盒需求景泰蓝 (1)、第 2 个目标盒需求朱砂红 (0)，
   * 引导玩家将 3 颗红螺丝暂存到缓冲孔，拆开顶板并集齐蓝盒后，缓冲孔红螺丝自动回流！
   */
  function buildTutorialLevel3() {
    var rawPlates = [
      {
        id: 1,
        layer: 0,
        shapeType: 'bar',
        params: { length: 146, width: 42 },
        x: 195,
        y: 416,
        angle: 0,
        localHoles: [
          { lx: -46, ly: 0, color: 2 },
          { lx: 0, ly: 0, color: 2 },
          { lx: 46, ly: 0, color: 2 }
        ]
      },
      {
        id: 2,
        layer: 1,
        shapeType: 'disc',
        params: { radius: 60 },
        x: 195,
        y: 416,
        angle: 0,
        localHoles: [
          { lx: 0, ly: -34, color: 1 },
          { lx: 30, ly: 20, color: 1 },
          { lx: -30, ly: 20, color: 1 }
        ]
      },
      {
        id: 3,
        layer: 2,
        shapeType: 'bar',
        params: { length: 136, width: 42 },
        x: 195,
        y: 356,
        angle: 0,
        localHoles: [
          { lx: -44, ly: 0, color: 1 },
          { lx: 0, ly: 0, color: 1 },
          { lx: 44, ly: 0, color: 1 }
        ]
      },
      {
        id: 4,
        layer: 3,
        shapeType: 'triangle',
        params: { radius: 80, cornerRadius: 14 },
        x: 195,
        y: 344,
        angle: 0,
        localHoles: [
          { lx: 0, ly: -38, color: 0 },
          { lx: 33, ly: 20, color: 0 },
          { lx: -33, ly: 20, color: 0 }
        ]
      }
    ];
    var built = compileRawPlates(rawPlates);
    return {
      level: 3,
      tier: 'tutorial',
      tutorialTopic: 'buffer',
      title: '鲁班缓冲 · 暂存回流',
      subtitle: '先把挡路的红螺丝放进缓冲孔，蓝盒封箱后红螺丝会自动飞入下一盒！',
      isBoss: false,
      plates: built.plates,
      screws: built.screws,
      boxQueue: [1, 0, 2, 1],
      solutionOrder: [10, 11, 12, 7, 8, 9, 4, 5, 6, 1, 2, 3],
      cardId: 2
    };
  }

  function createPlateTemplate(rng, shapeType, holeCount) {
    if (shapeType === 'bar') {
      var len = holeCount === 3 ? randRange(rng, 158, 192) : randRange(rng, 126, 162);
      var width = 42;
      var span = len * 0.34;
      var holes = holeCount === 3
        ? [{ lx: -span, ly: 0 }, { lx: 0, ly: 0 }, { lx: span, ly: 0 }]
        : [{ lx: -span * 0.92, ly: 0 }, { lx: span * 0.92, ly: 0 }];
      return { shapeType: 'bar', params: { length: len, width: width }, localHoles: holes };
    }

    if (shapeType === 'disc') {
      var rad = holeCount === 3 ? randRange(rng, 54, 61) : randRange(rng, 49, 56);
      var hr = rad * 0.54;
      var dHoles = holeCount === 3
        ? [
            { lx: 0, ly: -hr },
            { lx: hr * 0.866, ly: hr * 0.5 },
            { lx: -hr * 0.866, ly: hr * 0.5 }
          ]
        : [
            { lx: -hr * 0.95, ly: -5 },
            { lx: hr * 0.95, ly: 5 }
          ];
      return { shapeType: 'disc', params: { radius: rad }, localHoles: dHoles };
    }

    if (shapeType === 'triangle') {
      var triR = randRange(rng, 63, 71);
      var cr = 13;
      var innerR = triR - cr;
      var tr = innerR * 0.57;
      var tHoles = holeCount === 3
        ? [
            { lx: 0, ly: -tr },
            { lx: tr * 0.866, ly: tr * 0.5 },
            { lx: -tr * 0.866, ly: tr * 0.5 }
          ]
        : [
            { lx: 0, ly: -tr },
            { lx: tr * 0.866, ly: tr * 0.5 }
          ];
      return { shapeType: 'triangle', params: { radius: triR, cornerRadius: cr }, localHoles: tHoles };
    }

    if (shapeType === 'lshape') {
      var armA = randRange(rng, 108, 128);
      var armB = randRange(rng, 104, 124);
      var thick = 42;
      var area1 = armA * thick;
      var area2 = thick * (armB - thick);
      var cmX = (area1 * (armA * 0.5) + area2 * (thick * 0.5)) / (area1 + area2);
      var cmY = (area1 * (thick * 0.5) + area2 * ((thick + armB) * 0.5)) / (area1 + area2);

      var corner = { lx: thick * 0.5 - cmX, ly: thick * 0.5 - cmY };
      var tipA = { lx: armA - thick * 0.54 - cmX, ly: thick * 0.5 - cmY };
      var tipB = { lx: thick * 0.5 - cmX, ly: armB - thick * 0.54 - cmY };

      var lHoles = holeCount === 3 ? [corner, tipA, tipB] : [tipA, tipB];
      return {
        shapeType: 'lshape',
        params: { armA: armA, armB: armB, thickness: thick },
        localHoles: lHoles
      };
    }

    var arm = randRange(rng, 58, 66);
    var cThick = 38;
    var crDist = arm * 0.61;
    var cHoles = holeCount === 3
      ? [
          { lx: 0, ly: -crDist },
          { lx: crDist, ly: 0 },
          { lx: -crDist, ly: 0 }
        ]
      : [
          { lx: -crDist, ly: 0 },
          { lx: 0, ly: crDist }
        ];
    return {
      shapeType: 'cross',
      params: { arm: arm, thickness: cThick },
      localHoles: cHoles
    };
  }

  function checkSameLayerOverlap(pA, geomA, pB, geomB) {
    var dx = pA.x - pB.x;
    var dy = pA.y - pB.y;
    var sumR = geomA.boundRadius + geomB.boundRadius + 8;
    if (dx * dx + dy * dy > sumR * sumR) return false;

    var samples = 12;
    for (var i = 0; i < samples; i++) {
      var ang = (i / samples) * Math.PI * 2;
      var rTest = geomA.boundRadius * 0.72;
      var wx = pA.x + Math.cos(ang) * rTest;
      var wy = pA.y + Math.sin(ang) * rTest;
      var locA = Physics.worldToLocal(pA, wx, wy);
      if (geomA.sdf(locA.x, locA.y) <= 2) {
        var locB = Physics.worldToLocal(pB, wx, wy);
        if (geomB.sdf(locB.x, locB.y) <= 6) return true;
      }
    }
    var locCenterB = Physics.worldToLocal(pB, pA.x, pA.y);
    if (geomB.sdf(locCenterB.x, locCenterB.y) <= 14) return true;
    var locCenterA = Physics.worldToLocal(pA, pB.x, pB.y);
    if (geomA.sdf(locCenterA.x, locCenterA.y) <= 14) return true;
    return false;
  }

  function samplePlatePose(rng, layoutStyle, layer, numLayers, pIdx, numPlates) {
    var spreadX = layer === 0 ? 102 : Math.max(62, 102 - layer * 7);
    var spreadY = layer === 0 ? 116 : Math.max(72, 116 - layer * 7);
    var cx = 195;
    var cy = 388;

    if (layoutStyle === 1) {
      // 十字正交编织
      var horiz = (pIdx + layer) % 2 === 0;
      return {
        x: cx + randRange(rng, -spreadX * 0.9, spreadX * 0.9),
        y: cy + randRange(rng, -spreadY * 0.9, spreadY * 0.9),
        angle: (horiz ? 0 : Math.PI * 0.5) + randRange(rng, -0.26, 0.26)
      };
    }
    if (layoutStyle === 2) {
      // 双塔对称锁扣
      var side = pIdx % 2 === 0 ? -1 : 1;
      var towerOffset = layer >= numLayers - 1 ? 0 : side * randRange(rng, 22, 68);
      return {
        x: cx + towerOffset + randRange(rng, -26, 26),
        y: cy + randRange(rng, -spreadY * 0.92, spreadY * 0.92),
        angle: randRange(rng, -Math.PI, Math.PI)
      };
    }
    if (layoutStyle === 3) {
      // 旋梯错层环绕
      var theta = (pIdx / Math.max(1, numPlates)) * Math.PI * 2 + layer * 0.85;
      var rad = randRange(rng, 18, Math.min(spreadX, 92));
      return {
        x: cx + Math.cos(theta) * rad,
        y: cy + Math.sin(theta) * rad * 1.12,
        angle: theta + Math.PI * 0.5 + randRange(rng, -0.4, 0.4)
      };
    }
    if (layoutStyle === 4) {
      // 菱形斜榫架
      var diag = (pIdx % 2 === 0 ? 1 : -1) * (Math.PI * 0.25);
      return {
        x: cx + randRange(rng, -spreadX * 0.85, spreadX * 0.85),
        y: cy + randRange(rng, -spreadY * 0.85, spreadY * 0.85),
        angle: diag + randRange(rng, -0.24, 0.24)
      };
    }
    // 0: 经典聚心叠压
    return {
      x: cx + randRange(rng, -spreadX, spreadX),
      y: cy + randRange(rng, -spreadY, spreadY),
      angle: randRange(rng, -Math.PI, Math.PI)
    };
  }

  function simulatePhysicalDisassembly(plates, screws, rng) {
    var world = Physics.createPhysicsWorld({ width: 390, playBottom: 595 });
    world.loadLevel({ plates: plates, screws: screws });

    var order = [];
    var total = screws.length;

    for (var step = 0; step < total; step++) {
      world.updateOcclusion();
      var available = [];
      for (var i = 0; i < world.screws.length; i++) {
        var s = world.screws[i];
        if (s.state === 'pinned' && !s.occluded) {
          available.push(s);
        }
      }
      if (available.length === 0) {
        return null;
      }

      var bestScrew = available[0];
      var bestWeight = -Infinity;
      for (var a = 0; a < available.length; a++) {
        var cand = available[a];
        var plate = world.plateById[cand.plateId];
        var blockingBonus = 0;
        for (var low = 0; low < world.screws.length; low++) {
          var ls = world.screws[low];
          if (ls.state === 'pinned' && ls.occludingPlateId === cand.plateId) {
            blockingBonus += 3.2;
          }
        }
        var finishPlateBonus = plate && plate.attachedScrewIds.length === 1 ? 1.8 : 0;
        var weight = cand.layer * 2.1 + blockingBonus + finishPlateBonus + rng() * 2.5;
        if (weight > bestWeight) {
          bestWeight = weight;
          bestScrew = cand;
        }
      }

      world.detachScrew(bestScrew.id);
      order.push(bestScrew.id);
      // 严格使用固定时间步长等待摆动稳定（与扫掠区校验一致）
      world.settleAllSwings();
    }

    return { order: order };
  }

  function assignColorsAlongSolution(order, numBoxes, numColors, maxAllowedBuffer, interleaveProb, rng) {
    var boxQueue = [];
    for (var b = 0; b < numBoxes; b++) {
      boxQueue.push(b < numColors ? b : randInt(rng, 0, numColors - 1));
    }
    for (var sw = boxQueue.length - 1; sw > 0; sw--) {
      var j = randInt(rng, 0, sw);
      var tmp = boxQueue[sw];
      boxQueue[sw] = boxQueue[j];
      boxQueue[j] = tmp;
    }
    for (var fix = 1; fix < boxQueue.length; fix++) {
      if (boxQueue[fix] === boxQueue[fix - 1]) {
        for (var seek = fix + 1; seek < boxQueue.length; seek++) {
          if (boxQueue[seek] !== boxQueue[fix - 1]) {
            var t2 = boxQueue[fix];
            boxQueue[fix] = boxQueue[seek];
            boxQueue[seek] = t2;
            break;
          }
        }
      }
    }

    var pool = {};
    for (var c = 0; c < numColors; c++) pool[c] = 0;
    for (var k = 0; k < boxQueue.length; k++) {
      pool[boxQueue[k]] += 3;
    }

    var activeBoxIdx = 0;
    var inActiveBox = 0;
    var buffer = [];
    var screwColorMap = {};

    function drainBuffer() {
      var progressed = true;
      while (progressed && activeBoxIdx < boxQueue.length) {
        progressed = false;
        var targetCol = boxQueue[activeBoxIdx];
        for (var bi = 0; bi < buffer.length && inActiveBox < 3; ) {
          if (buffer[bi] === targetCol) {
            buffer.splice(bi, 1);
            inActiveBox++;
            progressed = true;
          } else {
            bi++;
          }
        }
        if (inActiveBox === 3) {
          activeBoxIdx++;
          inActiveBox = 0;
          progressed = true;
        }
      }
    }

    for (var step = 0; step < order.length; step++) {
      drainBuffer();
      var screwId = order[step];
      var activeCol = boxQueue[activeBoxIdx];
      var chosenColor = activeCol;

      if (buffer.length < maxAllowedBuffer && rng() < interleaveProb) {
        var nonActiveCandidates = [];
        for (var look = activeBoxIdx + 1; look < Math.min(boxQueue.length, activeBoxIdx + 4); look++) {
          var fc = boxQueue[look];
          if (fc !== activeCol && pool[fc] > 0) {
            var countInBuf = 0;
            for (var m = 0; m < buffer.length; m++) {
              if (buffer[m] === fc) countInBuf++;
            }
            if (countInBuf < 2) {
              nonActiveCandidates.push(fc);
            }
          }
        }
        if (nonActiveCandidates.length > 0) {
          chosenColor = nonActiveCandidates[randInt(rng, 0, nonActiveCandidates.length - 1)];
        }
      }

      if (pool[chosenColor] <= 0) {
        chosenColor = activeCol;
      }

      pool[chosenColor]--;
      screwColorMap[screwId] = chosenColor;

      if (chosenColor === activeCol) {
        inActiveBox++;
        if (inActiveBox === 3) {
          activeBoxIdx++;
          inActiveBox = 0;
          drainBuffer();
        }
      } else {
        buffer.push(chosenColor);
      }
    }

    return {
      boxQueue: boxQueue,
      screwColorMap: screwColorMap
    };
  }

  /**
   * 由确定性种子与配方生成单个候选关卡（供离线 AI 工厂筛选与运行时重建）
   */
  function generateCandidate(seed, recipe) {
    var rng = createRNG(seed >>> 0);
    var totalScrews = recipe.numBoxes * 3;
    var shapePool = ['bar', 'lshape', 'disc', 'triangle', 'cross'];
    var layoutStyle = recipe.layoutStyle || 0;

    var holeCounts = [];
    var rem = totalScrews;
    while (rem > 0) {
      if (rem === 4) {
        holeCounts.push(2, 2);
        rem = 0;
      } else if (rem === 2 || rem === 3) {
        holeCounts.push(rem);
        rem = 0;
      } else {
        var hc = rng() < 0.56 ? 3 : 2;
        if (rem - hc === 1) hc = 2;
        holeCounts.push(hc);
        rem -= hc;
      }
    }

    var numPlates = holeCounts.length;
    var plates = [];
    var screws = [];
    var nextScrewId = 1;

    for (var pIdx = 0; pIdx < numPlates; pIdx++) {
      var layer = Math.min(recipe.numLayers - 1, Math.floor((pIdx / numPlates) * recipe.numLayers));
      var hCount = holeCounts[pIdx];
      var chosen = null;

      for (var placeTry = 0; placeTry < 42; placeTry++) {
        var sType = shapePool[randInt(rng, 0, shapePool.length - 1)];
        if (layer >= 2 && rng() < 0.45) {
          var special = ['lshape', 'triangle', 'cross'];
          sType = special[randInt(rng, 0, special.length - 1)];
        }
        var tpl = createPlateTemplate(rng, sType, hCount);
        var geom = Physics.buildShapeGeometry(tpl.shapeType, tpl.params);
        var pose = samplePlatePose(rng, layoutStyle, layer, recipe.numLayers, pIdx, numPlates);

        var candidatePlate = {
          id: pIdx + 1,
          layer: layer,
          shapeType: tpl.shapeType,
          params: tpl.params,
          x: pose.x,
          y: pose.y,
          angle: pose.angle,
          geom: geom
        };

        var worldHoles = [];
        var holesValid = true;
        for (var hi = 0; hi < tpl.localHoles.length; hi++) {
          var lh = tpl.localHoles[hi];
          var wp = Physics.localToWorld(candidatePlate, lh.lx, lh.ly);
          if (wp.x < 50 || wp.x > 340 || wp.y < 208 || wp.y > 560) {
            holesValid = false;
            break;
          }
          for (var es = 0; es < screws.length; es++) {
            var ex = screws[es];
            var minDist = ex.layer === layer ? 30 : 19;
            var ddx = wp.x - ex.x;
            var ddy = wp.y - ex.y;
            if (ddx * ddx + ddy * ddy < minDist * minDist) {
              holesValid = false;
              break;
            }
          }
          if (!holesValid) break;
          worldHoles.push({ lx: lh.lx, ly: lh.ly, x: wp.x, y: wp.y });
        }
        if (!holesValid) continue;

        var sameLayerClash = false;
        for (var ep = 0; ep < plates.length; ep++) {
          if (plates[ep].layer === layer) {
            var epGeom = Physics.buildShapeGeometry(plates[ep].shapeType, plates[ep].params);
            if (checkSameLayerOverlap(candidatePlate, geom, plates[ep], epGeom)) {
              sameLayerClash = true;
              break;
            }
          }
        }
        if (sameLayerClash && placeTry < 32) continue;

        chosen = { plate: candidatePlate, worldHoles: worldHoles };
        break;
      }

      if (!chosen) {
        layer = recipe.numLayers + (pIdx % 2);
        var fbTpl = createPlateTemplate(rng, 'bar', hCount);
        var fbPlate = {
          id: pIdx + 1,
          layer: layer,
          shapeType: fbTpl.shapeType,
          params: fbTpl.params,
          x: 195 + randRange(rng, -68, 68),
          y: 388 + randRange(rng, -82, 82),
          angle: randRange(rng, -1.2, 1.2)
        };
        var fbHoles = [];
        for (var fhi = 0; fhi < fbTpl.localHoles.length; fhi++) {
          var flh = fbTpl.localHoles[fhi];
          var fwp = Physics.localToWorld(fbPlate, flh.lx, flh.ly);
          fbHoles.push({
            lx: flh.lx,
            ly: flh.ly,
            x: Physics.clamp(fwp.x, 54, 336),
            y: Physics.clamp(fwp.y, 214, 554)
          });
        }
        chosen = { plate: fbPlate, worldHoles: fbHoles };
      }

      var finalHoles = [];
      for (var k = 0; k < chosen.worldHoles.length; k++) {
        var wh = chosen.worldHoles[k];
        finalHoles.push({ lx: wh.lx, ly: wh.ly, screwId: nextScrewId });
        screws.push({
          id: nextScrewId,
          plateId: chosen.plate.id,
          layer: chosen.plate.layer,
          color: 0,
          x: wh.x,
          y: wh.y,
          lx: wh.lx,
          ly: wh.ly
        });
        nextScrewId++;
      }

      plates.push({
        id: chosen.plate.id,
        layer: chosen.plate.layer,
        shapeType: chosen.plate.shapeType,
        params: chosen.plate.params,
        x: chosen.plate.x,
        y: chosen.plate.y,
        angle: chosen.plate.angle,
        holes: finalHoles
      });
    }

    var simResult = simulatePhysicalDisassembly(plates, screws, rng);
    if (!simResult) return null;

    var colorPlan = assignColorsAlongSolution(
      simResult.order,
      recipe.numBoxes,
      recipe.numColors,
      recipe.targetBufferTension,
      recipe.interleaveProb,
      rng
    );

    for (var si = 0; si < screws.length; si++) {
      screws[si].color = colorPlan.screwColorMap[screws[si].id];
    }

    return {
      seed: seed >>> 0,
      recipe: recipe,
      plates: plates,
      screws: screws,
      boxQueue: colorPlan.boxQueue,
      solutionOrder: simResult.order
    };
  }

  /**
   * 根据版本化关卡包中的紧凑条目 100% 确定性重建运行时关卡对象
   */
  function reconstructLevelFromPackEntry(entry, knowledgeCards) {
    var levelObj;
    if (entry.id === 1) {
      levelObj = buildTutorialLevel1();
    } else if (entry.id === 2) {
      levelObj = buildTutorialLevel2();
    } else if (entry.id === 3) {
      levelObj = buildTutorialLevel3();
    } else {
      levelObj = generateCandidate(entry.seed, {
        numBoxes: entry.r[0],
        numColors: entry.r[1],
        numLayers: entry.r[2],
        targetBufferTension: entry.r[3],
        interleaveProb: entry.r[4],
        layoutStyle: entry.r[5]
      });
    }

    if (!levelObj) return null;

    levelObj.level = entry.id;
    levelObj.tier = entry.tier || levelObj.tier || 'normal';
    levelObj.isBoss = levelObj.tier === 'hard' || levelObj.tier === 'super_hard';
    levelObj.isHard = levelObj.tier === 'hard';
    levelObj.isSuperHard = levelObj.tier === 'super_hard';
    levelObj.isRelief = levelObj.tier === 'relief';
    levelObj.title = entry.title || levelObj.title;
    if (entry.subtitle) levelObj.subtitle = entry.subtitle;
    if (entry.sol && entry.sol.length) {
      levelObj.solutionOrder = entry.sol.slice();
    }
    levelObj.metrics = entry.m ? {
      minBuffer: entry.m[0],
      deadEndRate: entry.m[1],
      forcedSteps: entry.m[2],
      predictedFailRate: entry.m[3]
    } : null;

    var cardId = typeof entry.cardId === 'number' ? entry.cardId : (entry.id - 1);
    if (knowledgeCards && knowledgeCards.length > 0) {
      levelObj.knowledgeCard = knowledgeCards[cardId % knowledgeCards.length];
    }

    return levelObj;
  }

  var exported = {
    buildTutorialLevel1: buildTutorialLevel1,
    buildTutorialLevel2: buildTutorialLevel2,
    buildTutorialLevel3: buildTutorialLevel3,
    generateCandidate: generateCandidate,
    reconstructLevelFromPackEntry: reconstructLevelFromPackEntry
  };

  global.LubanLevelGenerator = exported;
  if (typeof module !== 'undefined' && module.exports) {
    module.exports = exported;
  }
})(typeof window !== 'undefined' ? window : globalThis);
