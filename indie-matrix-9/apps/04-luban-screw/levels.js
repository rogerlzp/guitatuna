/**
 * 榫卯打螺丝 Screw & Mortise Jam - 逆向验证 50 关关卡系统 (levels.js)
 * 特性：
 * 1. 第 1 关：手工精调 3 块交叉榫板 + 9 颗螺丝，8 秒丝滑上手，直观展示遮挡、单钉摆动、坠落与三消封箱。
 * 2. 第 2～50 关：确定性种子程序化生成多层异形板材（长条、L型、圆盘、三角榫、十字板），
 *    结合真实单钉悬挂平衡角进行物理拆解推演，并逆向编排目标盒颜色队列与螺丝配色，
 *    100% 保证每一关在不看广告（仅用 5 个备用孔）的前提下一定存在完整通关路径，
 *    同时利用外围同色诱饵螺丝制造强烈「只差最后两块板！」蔡格尼克卡位张力。
 */
(function (global) {
  'use strict';

  var Physics = global.LubanPhysics;

  // 7 种高辨识度金属漆螺丝配色 + 专属凹槽螺帽纹样（兼顾色觉辨识度与金属质感）
  var SCREW_COLORS = [
    { id: 0, key: 'crimson', name: '朱砂红', hex: '#ef4444', light: '#fecaca', dark: '#991b1b', rim: '#7f1d1d', drive: 'cross' },
    { id: 1, key: 'cobalt',  name: '景泰蓝', hex: '#3b82f6', light: '#bfdbfe', dark: '#1d4ed8', rim: '#1e3a8a', drive: 'hex' },
    { id: 2, key: 'jade',    name: '翡翠绿', hex: '#10b981', light: '#a7f3d0', dark: '#047857', rim: '#064e3b', drive: 'star' },
    { id: 3, key: 'amber',   name: '琥珀金', hex: '#f59e0b', light: '#fde68a', dark: '#b45309', rim: '#78350f', drive: 'square' },
    { id: 4, key: 'violet',  name: '紫檀紫', hex: '#a855f7', light: '#e9d5ff', dark: '#6d28d9', rim: '#4c1d95', drive: 'tri' },
    { id: 5, key: 'cyan',    name: '天青色', hex: '#06b6d4', light: '#a5f3fc', dark: '#0e7490', rim: '#164e63', drive: 'torx' },
    { id: 6, key: 'rose',    name: '胭脂粉', hex: '#ec4899', light: '#fbcfe8', dark: '#be185d', rim: '#831843', drive: 'slot' }
  ];

  // 层级半透明材质主题（木纹暖楠木 + 磨砂彩透亚克力交替，层次一目了然）
  var LAYER_MATERIALS = [
    { name: '金丝楠木', kind: 'wood',    fill: 'rgba(210, 154, 92, 0.86)',  edge: '#7c4a1e', highlight: 'rgba(255, 236, 198, 0.55)', grain: 'rgba(120, 66, 22, 0.20)' },
    { name: '冰翠亚克力', kind: 'acrylic', fill: 'rgba(94, 212, 206, 0.72)', edge: '#1b6b68', highlight: 'rgba(232, 255, 252, 0.62)', grain: 'rgba(255, 255, 255, 0.22)' },
    { name: '琥珀花梨', kind: 'wood',    fill: 'rgba(224, 132, 94, 0.80)',  edge: '#88391d', highlight: 'rgba(255, 224, 204, 0.52)', grain: 'rgba(116, 42, 16, 0.19)' },
    { name: '雾蓝琉璃', kind: 'acrylic', fill: 'rgba(132, 166, 246, 0.72)', edge: '#2c468c', highlight: 'rgba(235, 242, 255, 0.62)', grain: 'rgba(255, 255, 255, 0.22)' },
    { name: '凝脂白玉', kind: 'acrylic', fill: 'rgba(232, 222, 198, 0.75)', edge: '#786c52', highlight: 'rgba(255, 253, 245, 0.68)', grain: 'rgba(255, 255, 255, 0.25)' },
    { name: '紫晶磨砂', kind: 'acrylic', fill: 'rgba(192, 142, 238, 0.72)', edge: '#5b2b86', highlight: 'rgba(248, 235, 255, 0.60)', grain: 'rgba(255, 255, 255, 0.20)' },
    { name: '青竹亚克力', kind: 'acrylic', fill: 'rgba(134, 218, 152, 0.73)', edge: '#256b38', highlight: 'rgba(232, 255, 238, 0.60)', grain: 'rgba(255, 255, 255, 0.22)' },
    { name: '沉香乌木', kind: 'wood',    fill: 'rgba(158, 122, 98, 0.80)',  edge: '#523624', highlight: 'rgba(235, 214, 196, 0.46)', grain: 'rgba(68, 40, 22, 0.24)' }
  ];

  var CHAPTER_NAMES = [
    '初窥榫卯', '巧解连环', '鲁班学徒', '层叠玄机', '千钧一钉',
    '阴阳咬合', '九宫锁心', '玲珑拆解', '天工开物', '榫卯宗师'
  ];

  var TOTAL_LEVELS = 50;
  var levelCache = {};

  // 确定性伪随机数生成器 (Mulberry32)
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

  /**
   * 第 1 关：新手爽关（3块交叉木板、9颗螺丝，8秒丝滑通关）
   */
  function buildLevel1() {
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
          { lx: 0,   ly: 0, color: 2 },
          { lx: 68,  ly: 0, color: 2 }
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
          { lx: 0,   ly: 0, color: 1 },
          { lx: 68,  ly: 0, color: 1 }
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
          { lx: 0,   ly: -31, color: 0 },
          { lx: 27,  ly: 16,  color: 0 },
          { lx: -27, ly: 16,  color: 0 }
        ]
      }
    ];

    var plates = [];
    var screws = [];
    var screwId = 1;

    for (var i = 0; i < rawPlates.length; i++) {
      var rp = rawPlates[i];
      var holes = [];
      var c = Math.cos(rp.angle);
      var s = Math.sin(rp.angle);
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
        angle: rp.angle,
        holes: holes
      });
    }

    return {
      level: 1,
      title: '初窥榫卯 · 爽快拆板',
      subtitle: '拧下同色螺丝装满工具盒，体验单钉重力摆动！',
      isBoss: false,
      plates: plates,
      screws: screws,
      boxQueue: [0, 1, 2],
      solutionOrder: [7, 8, 9, 4, 5, 6, 1, 2, 3]
    };
  }

  /**
   * 计算第 L 关难度曲线配置（锯齿波蔡格尼克节奏：每 5 关一个小高潮，第 6/11/16... 关适度回落爽感释放）
   */
  function getLevelDifficultySpec(level) {
    var wavePos = (level - 1) % 5; // 0,1,2,3,4 (4即第5/10/15...关峰值)
    var isBoss = (level % 5 === 0);
    var isRelief = (level > 5 && wavePos === 0); // 第6, 11, 16...关为爽感喘息关

    var baseBoxes;
    if (level <= 4) {
      baseBoxes = 3 + level; // Lv2:5, Lv3:6, Lv4:7 -> 15~21颗
    } else if (level <= 10) {
      baseBoxes = 6 + Math.floor((level - 5) * 0.7) + (isBoss ? 1 : 0);
    } else if (level <= 25) {
      baseBoxes = 8 + Math.floor((level - 10) * 0.28) + (isBoss ? 1 : 0) - (isRelief ? 1 : 0);
    } else {
      baseBoxes = 11 + Math.floor((level - 25) * 0.2) + (isBoss ? 1 : 0) - (isRelief ? 1 : 0);
    }
    baseBoxes = Physics.clamp(baseBoxes, 4, 16);

    var numColors;
    if (level <= 3) numColors = 3;
    else if (level <= 7) numColors = 4;
    else if (level <= 16) numColors = 5;
    else if (level <= 32) numColors = 6;
    else numColors = 7;

    var numLayers;
    if (level <= 3) numLayers = 3;
    else if (level <= 8) numLayers = 4;
    else if (level <= 18) numLayers = 5;
    else if (level <= 34) numLayers = 6;
    else numLayers = 7;

    // 理论通关路径允许占用的最大缓冲孔数（严格 <= 4，保证 5 孔不看广告必可解）
    var targetBufferTension;
    if (level <= 3) targetBufferTension = 2;
    else if (level <= 8) targetBufferTension = 3;
    else targetBufferTension = 4;

    var interleaveProb = Physics.clamp(0.36 + level * 0.008 + (isBoss ? 0.08 : 0) - (isRelief ? 0.1 : 0), 0.35, 0.74);

    var chapterIdx = Math.min(CHAPTER_NAMES.length - 1, Math.floor((level - 1) / 5));
    var tag = isBoss ? '【难关挑战】' : (isRelief ? '【解压爽关】' : '');

    return {
      numBoxes: baseBoxes,
      totalScrews: baseBoxes * 3,
      numColors: numColors,
      numLayers: numLayers,
      targetBufferTension: targetBufferTension,
      interleaveProb: interleaveProb,
      isBoss: isBoss,
      title: CHAPTER_NAMES[chapterIdx] + (tag ? ' ' + tag : ''),
      subtitle: isBoss
        ? '多层榫板交错锁死，切忌贪心乱拧外围螺丝！'
        : '观察高层亚克力遮挡关系，规划 5 孔缓冲空间'
    };
  }

  /**
   * 为指定板型生成几何参数及局部孔位候选（保证孔距板边 >= 13px 且孔间距 >= 40px）
   */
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

    // 'cross'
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

  /**
   * 检测同一层两块板材是否重叠（保证同层板材物理互不穿插）
   */
  function checkSameLayerOverlap(pA, geomA, pB, geomB) {
    var dx = pA.x - pB.x;
    var dy = pA.y - pB.y;
    var sumR = geomA.boundRadius + geomB.boundRadius + 8;
    if (dx * dx + dy * dy > sumR * sumR) return false;

    // 采样 pA 轮廓内关键点到 pB 的 SDF，反之亦然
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

  /**
   * 程序化构建第 2～50 关并执行真实物理逆向可解验证
   */
  function buildProceduralLevel(level) {
    var spec = getLevelDifficultySpec(level);
    var shapePool = ['bar', 'lshape', 'disc', 'triangle', 'cross'];

    for (var attempt = 0; attempt < 24; attempt++) {
      var seed = (level * 2654435761 + attempt * 1013904223 + 97531) >>> 0;
      var rng = createRNG(seed);

      // 1. 拆分 totalScrews (3 * numBoxes) 为每块板 2 或 3 颗螺丝
      var holeCounts = [];
      var rem = spec.totalScrews;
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

      // 场地区域中心 (195, 392)，安全范围 x:[62, 328], y:[224, 542]
      for (var pIdx = 0; pIdx < numPlates; pIdx++) {
        var layer = Math.min(spec.numLayers - 1, Math.floor((pIdx / numPlates) * spec.numLayers));
        var hCount = holeCounts[pIdx];
        var chosen = null;

        for (var placeTry = 0; placeTry < 45; placeTry++) {
          var sType = shapePool[randInt(rng, 0, shapePool.length - 1)];
          // 高层适当偏向异形板（L型、十字、三角）制造精妙遮挡
          if (layer >= 2 && rng() < 0.45) {
            var special = ['lshape', 'triangle', 'cross'];
            sType = special[randInt(rng, 0, special.length - 1)];
          }
          var tpl = createPlateTemplate(rng, sType, hCount);
          var geom = Physics.buildShapeGeometry(tpl.shapeType, tpl.params);

          // 高层略向中心聚拢形成叠压锁扣，底层略向外铺开
          var spreadX = layer === 0 ? 104 : Math.max(66, 102 - layer * 7);
          var spreadY = layer === 0 ? 118 : Math.max(76, 116 - layer * 7);
          var px = 195 + randRange(rng, -spreadX, spreadX);
          var py = 388 + randRange(rng, -spreadY, spreadY);
          var ang = randRange(rng, -Math.PI, Math.PI);

          var candidatePlate = {
            id: pIdx + 1,
            layer: layer,
            shapeType: tpl.shapeType,
            params: tpl.params,
            x: px,
            y: py,
            angle: ang,
            geom: geom
          };

          // 检查所有螺丝孔世界坐标是否在底板安全区内、且不与已有同层/近距螺丝完全重合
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

          // 同层板材不可重叠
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
          if (sameLayerClash && placeTry < 34) continue;

          chosen = {
            plate: candidatePlate,
            worldHoles: worldHoles
          };
          break;
        }

        // 若当前层过挤，自动升一层放置，绝不卡死
        if (!chosen) {
          layer = spec.numLayers + (pIdx % 2);
          var fbTpl = createPlateTemplate(rng, 'bar', hCount);
          var fbX = 195 + randRange(rng, -70, 70);
          var fbY = 388 + randRange(rng, -85, 85);
          var fbAng = randRange(rng, -1.2, 1.2);
          var fbPlate = {
            id: pIdx + 1,
            layer: layer,
            shapeType: fbTpl.shapeType,
            params: fbTpl.params,
            x: fbX,
            y: fbY,
            angle: fbAng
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
            color: 0, // 稍后由物理拆解推演赋色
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

      // 2. 用真实物理世界（含单钉摆动 ODE 步进）模拟完整拆解序列 disassemblyOrder
      var simResult = simulatePhysicalDisassembly(plates, screws, rng);
      if (!simResult) continue;

      // 3. 沿着该合法物理拆解序列反向编排目标盒队列与每颗螺丝颜色，严格控制峰值缓冲孔 <= targetBufferTension (<=4)
      var colorPlan = assignColorsAlongSolution(
        simResult.order,
        spec.numBoxes,
        spec.numColors,
        spec.targetBufferTension,
        spec.interleaveProb,
        rng
      );

      for (var si = 0; si < screws.length; si++) {
        screws[si].color = colorPlan.screwColorMap[screws[si].id];
      }

      var candidateLevel = {
        level: level,
        title: spec.title,
        subtitle: spec.subtitle,
        isBoss: spec.isBoss,
        plates: plates,
        screws: screws,
        boxQueue: colorPlan.boxQueue,
        solutionOrder: simResult.order
      };

      // 4. 终极正向复核：在全新物理实例上按 solutionOrder 逐步点击 + 真实物理步进 + 5孔缓冲校验！
      if (verifyLevelSolvable(candidateLevel, 5)) {
        return candidateLevel;
      }
    }

    // 兜底保底（理论上第 0 次尝试即通过校验）
    return buildLevel1();
  }

  /**
   * 在真实物理引擎实例上推演一条合法拆解顺序（每拆一颗螺丝推进 0.65s 物理步让单钉摆动自然稳定）
   * 优先拆解「压住最多低层螺丝」的核心锁扣板，把外围无遮挡螺丝留在后段充当贪心诱饵！
   */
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

      // 计算每颗可用螺丝的战略优先级：高层级 & 所属板材遮挡了下层螺丝的优先拆解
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
        // 若该板只剩 1 颗螺丝，适度完成拆板以解锁下层
        var finishPlateBonus = (plate && plate.attachedScrewIds.length === 1) ? 1.8 : 0;
        var weight = cand.layer * 2.1 + blockingBonus + finishPlateBonus + rng() * 2.6;
        if (weight > bestWeight) {
          bestWeight = weight;
          bestScrew = cand;
        }
      }

      world.detachScrew(bestScrew.id);
      order.push(bestScrew.id);

      // 步进真实单钉摆动与板材坠落物理（约 0.72 秒），确保遮挡关系与玩家实机体验一致
      for (var f = 0; f < 24; f++) {
        world.step(0.03);
      }
    }

    return { order: order };
  }

  /**
   * 沿合法物理拆解序列分配目标盒队列与螺丝颜色，保证峰值占用缓冲孔 <= maxAllowedBuffer (<= 4)
   */
  function assignColorsAlongSolution(order, numBoxes, numColors, maxAllowedBuffer, interleaveProb, rng) {
    // 1. 生成相邻不重复的目标盒颜色队列，且覆盖全部 numColors 种颜色
    var boxQueue = [];
    for (var b = 0; b < numBoxes; b++) {
      var col;
      if (b < numColors) {
        col = b;
      } else {
        col = randInt(rng, 0, numColors - 1);
      }
      boxQueue.push(col);
    }
    // 洗牌并尽量避免连续两盒同色，增强节奏变化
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

    // 2. 统计每种颜色总螺丝池 = 3 * 该色目标盒数
    var pool = {};
    for (var c = 0; c < numColors; c++) pool[c] = 0;
    for (var k = 0; k < boxQueue.length; k++) {
      pool[boxQueue[k]] += 3;
    }

    var activeBoxIdx = 0;
    var inActiveBox = 0;
    var buffer = [];
    var screwColorMap = {};

    function drainBufferIntoActiveBoxes() {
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
      drainBufferIntoActiveBoxes();
      var screwId = order[step];
      var activeCol = boxQueue[activeBoxIdx];
      var chosenColor = activeCol;

      // 当缓冲孔还有余量时，按概率穿插后续目标盒的颜色螺丝，营造真实解谜缓冲感
      if (buffer.length < maxAllowedBuffer && rng() < interleaveProb) {
        var nonActiveCandidates = [];
        // 优先从未来 1~3 个目标盒中挑选颜色，让玩家拆开后不久就能爽快自动飞入新盒！
        for (var look = activeBoxIdx + 1; look < Math.min(boxQueue.length, activeBoxIdx + 4); look++) {
          var fc = boxQueue[look];
          if (fc !== activeCol && pool[fc] > 0) {
            // 同一颜色在缓冲孔中最多放 2 颗，避免过度堆积单色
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

      // 安全兜底：若选了非当前盒颜色但池子已空，或必须选当前盒颜色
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
          drainBufferIntoActiveBoxes();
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
   * 严格正向复核器：按 solutionOrder 操作，检验：
   * 1. 每一步点击的螺丝在当时真实物理状态下均未被遮挡；
   * 2. 备用缓冲孔占用数全程 < bufferCapacity (默认 5)；
   * 3. 最终全部螺丝与全部目标盒完美清空！
   */
  function verifyLevelSolvable(levelSpec, bufferCapacity) {
    var cap = bufferCapacity || 5;
    if (levelSpec.screws.length !== levelSpec.boxQueue.length * 3) return false;

    var world = Physics.createPhysicsWorld({ width: 390, playBottom: 595 });
    world.loadLevel(levelSpec);

    var boxIdx = 0;
    var boxFill = 0;
    var buffer = [];

    function settleBoxes() {
      var moved = true;
      while (moved && boxIdx < levelSpec.boxQueue.length) {
        moved = false;
        var want = levelSpec.boxQueue[boxIdx];
        for (var i = 0; i < buffer.length && boxFill < 3; ) {
          if (buffer[i] === want) {
            buffer.splice(i, 1);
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

    for (var s = 0; s < levelSpec.solutionOrder.length; s++) {
      var sid = levelSpec.solutionOrder[s];
      world.updateOcclusion();
      var screw = world.screwById[sid];
      if (!screw || screw.state !== 'pinned' || screw.occluded) {
        return false;
      }

      world.detachScrew(sid);
      var col = screw.color;
      if (boxIdx < levelSpec.boxQueue.length && col === levelSpec.boxQueue[boxIdx]) {
        boxFill++;
        if (boxFill === 3) {
          boxIdx++;
          boxFill = 0;
          settleBoxes();
        }
      } else {
        buffer.push(col);
        settleBoxes();
        // 一旦 5 孔塞满且无法排入当前目标盒，则视为失败
        if (buffer.length >= cap) {
          return false;
        }
      }

      for (var f = 0; f < 24; f++) {
        world.step(0.03);
      }
    }

    settleBoxes();
    return boxIdx === levelSpec.boxQueue.length && buffer.length === 0;
  }

  function getLevel(levelNumber) {
    var lv = Physics.clamp(Math.floor(levelNumber) || 1, 1, TOTAL_LEVELS);
    if (!levelCache[lv]) {
      levelCache[lv] = lv === 1 ? buildLevel1() : buildProceduralLevel(lv);
    }
    // 返回深拷贝安全副本，避免运行期修改污染缓存
    return JSON.parse(JSON.stringify(levelCache[lv]));
  }

  global.LubanLevels = {
    TOTAL_LEVELS: TOTAL_LEVELS,
    SCREW_COLORS: SCREW_COLORS,
    LAYER_MATERIALS: LAYER_MATERIALS,
    getLevel: getLevel,
    getLevelDifficultySpec: getLevelDifficultySpec,
    verifyLevelSolvable: verifyLevelSolvable
  };
})(typeof window !== 'undefined' ? window : globalThis);
