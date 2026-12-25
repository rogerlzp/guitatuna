/**
 * 榫卯打螺丝 Screw & Mortise Jam - 玩法物理核心 (physics.js)
 * 与关卡生成器、状态空间求解器、Web 与微信端完全共用同一份确定性代码：
 * 1. 5 种异形板材（bar / lshape / disc / triangle / cross）质心严格对齐局部原点 (0,0)。
 * 2. 固定时间步长 (FIXED_DT = 1/60s, SUB_STEPS = 2) 的单钉阻尼摆动 ODE。
 * 3. 摆动过程按整个扫掠区域 (Swept-Area) 判定遮挡，确保玩家快点与验证器完全一致。
 * 4. 掉落阶段纯视觉解耦，可注入 falling-physics.js (Planck.js 2D 刚体碰撞)。
 */
(function (global) {
  'use strict';

  var FIXED_DT = 1 / 60;
  var SUB_STEPS = 2;
  var FIXED_H = FIXED_DT / SUB_STEPS;
  var MAX_SWING_TICKS = 120;
  var GRAVITY_SCALE = 2150;
  var SWING_DAMPING = 3.1;
  var SETTLE_ANGLE_EPS = 0.025;
  var SETTLE_OMEGA_EPS = 0.04;
  var SWEEP_SAMPLE_STEP = 0.075;

  function clamp(v, min, max) {
    return v < min ? min : v > max ? max : v;
  }

  function normalizeAngle(a) {
    var TWO_PI = Math.PI * 2;
    var r = (a + Math.PI) % TWO_PI;
    if (r < 0) r += TWO_PI;
    return r - Math.PI;
  }

  function distToSegment(px, py, ax, ay, bx, by) {
    var vx = bx - ax;
    var vy = by - ay;
    var wx = px - ax;
    var wy = py - ay;
    var len2 = vx * vx + vy * vy;
    var t = len2 > 1e-6 ? clamp((wx * vx + wy * vy) / len2, 0, 1) : 0;
    var dx = px - (ax + t * vx);
    var dy = py - (ay + t * vy);
    return Math.sqrt(dx * dx + dy * dy);
  }

  function sdRoundedBox(px, py, cx, cy, hx, hy, cr) {
    var r = Math.min(cr, hx, hy);
    var qx = Math.abs(px - cx) - (hx - r);
    var qy = Math.abs(py - cy) - (hy - r);
    var outX = Math.max(qx, 0);
    var outY = Math.max(qy, 0);
    var outside = Math.sqrt(outX * outX + outY * outY);
    var inside = Math.min(Math.max(qx, qy), 0);
    return outside + inside - r;
  }

  function sdConvexPolygon(px, py, verts) {
    var n = verts.length;
    var minDist2 = Infinity;
    var inside = true;
    for (var i = 0; i < n; i++) {
      var a = verts[i];
      var b = verts[(i + 1) % n];
      var ex = b.x - a.x;
      var ey = b.y - a.y;
      var wx = px - a.x;
      var wy = py - a.y;
      var len2 = ex * ex + ey * ey;
      var t = len2 > 1e-6 ? clamp((wx * ex + wy * ey) / len2, 0, 1) : 0;
      var dx = wx - ex * t;
      var dy = wy - ey * t;
      var d2 = dx * dx + dy * dy;
      if (d2 < minDist2) minDist2 = d2;
      if (ex * wy - ey * wx < 0) {
        inside = false;
      }
    }
    var d = Math.sqrt(minDist2);
    return inside ? -d : d;
  }

  function traceRoundedPoly(ctx, pts, cr) {
    var n = pts.length;
    var pLast = pts[n - 1];
    var p0 = pts[0];
    ctx.moveTo((pLast.x + p0.x) * 0.5, (pLast.y + p0.y) * 0.5);
    for (var i = 0; i < n; i++) {
      var curr = pts[i];
      var next = pts[(i + 1) % n];
      ctx.arcTo(curr.x, curr.y, next.x, next.y, cr);
    }
    ctx.closePath();
  }

  /**
   * 构造异形板材几何描述（质心固定在局部 (0, 0)）
   */
  function buildShapeGeometry(shapeType, params) {
    params = params || {};
    if (shapeType === 'bar') {
      var len = params.length || 156;
      var width = params.width || 44;
      var hx = len * 0.5;
      var hy = width * 0.5;
      return {
        type: 'bar',
        hx: hx,
        hy: hy,
        boundRadius: hx + 4,
        gyrationSq: (len * len + width * width) / 12,
        sdf: function (px, py) {
          var span = Math.max(0, hx - hy);
          var cx = clamp(px, -span, span);
          var dx = px - cx;
          return Math.sqrt(dx * dx + py * py) - hy;
        },
        traceContour: function (ctx) {
          var span = Math.max(0, hx - hy);
          ctx.moveTo(-span, -hy);
          ctx.lineTo(span, -hy);
          ctx.arc(span, 0, hy, -Math.PI * 0.5, Math.PI * 0.5, false);
          ctx.lineTo(-span, hy);
          ctx.arc(-span, 0, hy, Math.PI * 0.5, -Math.PI * 0.5, false);
          ctx.closePath();
        }
      };
    }

    if (shapeType === 'disc') {
      var radius = params.radius || 54;
      return {
        type: 'disc',
        radius: radius,
        boundRadius: radius + 4,
        gyrationSq: 0.5 * radius * radius,
        sdf: function (px, py) {
          return Math.sqrt(px * px + py * py) - radius;
        },
        traceContour: function (ctx) {
          ctx.moveTo(radius, 0);
          ctx.arc(0, 0, radius, 0, Math.PI * 2, false);
          ctx.closePath();
        }
      };
    }

    if (shapeType === 'triangle') {
      var triR = params.radius || 66;
      var cr = params.cornerRadius || 13;
      var innerR = Math.max(18, triR - cr);
      var verts = [
        { x: 0, y: -innerR },
        { x: innerR * 0.8660254, y: innerR * 0.5 },
        { x: -innerR * 0.8660254, y: innerR * 0.5 }
      ];
      return {
        type: 'triangle',
        radius: triR,
        cornerRadius: cr,
        verts: verts,
        boundRadius: triR + 4,
        gyrationSq: 0.35 * triR * triR,
        sdf: function (px, py) {
          return sdConvexPolygon(px, py, verts) - cr;
        },
        traceContour: function (ctx) {
          var n = verts.length;
          for (var i = 0; i < n; i++) {
            var prev = verts[(i + n - 1) % n];
            var curr = verts[i];
            var next = verts[(i + 1) % n];
            var e1x = curr.x - prev.x;
            var e1y = curr.y - prev.y;
            var l1 = Math.sqrt(e1x * e1x + e1y * e1y);
            var n1x = e1y / l1;
            var n1y = -e1x / l1;

            var e2x = next.x - curr.x;
            var e2y = next.y - curr.y;
            var l2 = Math.sqrt(e2x * e2x + e2y * e2y);
            var n2x = e2y / l2;
            var n2y = -e2x / l2;

            var a1 = Math.atan2(n1y, n1x);
            var a2 = Math.atan2(n2y, n2x);
            if (i === 0) {
              ctx.moveTo(curr.x + n1x * cr, curr.y + n1y * cr);
            } else {
              ctx.lineTo(curr.x + n1x * cr, curr.y + n1y * cr);
            }
            ctx.arc(curr.x, curr.y, cr, a1, a2, false);
          }
          ctx.closePath();
        }
      };
    }

    if (shapeType === 'lshape') {
      var armA = params.armA || 118;
      var armB = params.armB || 108;
      var thick = params.thickness || 42;
      var lCr = Math.min(12, thick * 0.36);

      var area1 = armA * thick;
      var area2 = thick * (armB - thick);
      var cmX = (area1 * (armA * 0.5) + area2 * (thick * 0.5)) / (area1 + area2);
      var cmY = (area1 * (thick * 0.5) + area2 * ((thick + armB) * 0.5)) / (area1 + area2);

      var rawPts = [
        { x: 0 - cmX, y: 0 - cmY },
        { x: armA - cmX, y: 0 - cmY },
        { x: armA - cmX, y: thick - cmY },
        { x: thick - cmX, y: thick - cmY },
        { x: thick - cmX, y: armB - cmY },
        { x: 0 - cmX, y: armB - cmY }
      ];

      var r1cx = armA * 0.5 - cmX;
      var r1cy = thick * 0.5 - cmY;
      var r1hx = armA * 0.5;
      var r1hy = thick * 0.5;

      var r2cx = thick * 0.5 - cmX;
      var r2cy = armB * 0.5 - cmY;
      var r2hx = thick * 0.5;
      var r2hy = armB * 0.5;

      var maxR = 0;
      for (var k = 0; k < rawPts.length; k++) {
        var rr = Math.sqrt(rawPts[k].x * rawPts[k].x + rawPts[k].y * rawPts[k].y);
        if (rr > maxR) maxR = rr;
      }

      return {
        type: 'lshape',
        armA: armA,
        armB: armB,
        thickness: thick,
        cmX: cmX,
        cmY: cmY,
        pts: rawPts,
        cornerRadius: lCr,
        boundRadius: maxR + 4,
        gyrationSq: (armA * armA + armB * armB) / 14,
        sdf: function (px, py) {
          var d1 = sdRoundedBox(px, py, r1cx, r1cy, r1hx, r1hy, lCr);
          var d2 = sdRoundedBox(px, py, r2cx, r2cy, r2hx, r2hy, lCr);
          return Math.min(d1, d2);
        },
        traceContour: function (ctx) {
          traceRoundedPoly(ctx, rawPts, lCr);
        }
      };
    }

    var arm = params.arm || 64;
    var halfW = (params.thickness || 40) * 0.5;
    var cCr = Math.min(10, halfW * 0.42);
    var crossPts = [
      { x: -halfW, y: -arm },
      { x: halfW, y: -arm },
      { x: halfW, y: -halfW },
      { x: arm, y: -halfW },
      { x: arm, y: halfW },
      { x: halfW, y: halfW },
      { x: halfW, y: arm },
      { x: -halfW, y: arm },
      { x: -halfW, y: halfW },
      { x: -arm, y: halfW },
      { x: -arm, y: -halfW },
      { x: -halfW, y: -halfW }
    ];
    return {
      type: 'cross',
      arm: arm,
      halfW: halfW,
      pts: crossPts,
      cornerRadius: cCr,
      boundRadius: Math.sqrt(arm * arm + halfW * halfW) + 4,
      gyrationSq: 0.36 * arm * arm,
      sdf: function (px, py) {
        var dH = sdRoundedBox(px, py, 0, 0, arm, halfW, cCr);
        var dV = sdRoundedBox(px, py, 0, 0, halfW, arm, cCr);
        return Math.min(dH, dV);
      },
      traceContour: function (ctx) {
        traceRoundedPoly(ctx, crossPts, cCr);
      }
    };
  }

  function localToWorld(plate, lx, ly) {
    var c = Math.cos(plate.angle);
    var s = Math.sin(plate.angle);
    return {
      x: plate.x + lx * c - ly * s,
      y: plate.y + lx * s + ly * c
    };
  }

  function worldToLocal(plate, wx, wy) {
    var dx = wx - plate.x;
    var dy = wy - plate.y;
    var c = Math.cos(plate.angle);
    var s = Math.sin(plate.angle);
    return {
      x: dx * c + dy * s,
      y: -dx * s + dy * c
    };
  }

  function computeEquilibriumAngle(lx, ly) {
    if (Math.abs(lx) < 1e-4 && Math.abs(ly) < 1e-4) {
      return 0;
    }
    return Math.atan2(-lx, -ly);
  }

  function alignPlateAroundPivot(plate, wx, wy, lx, ly, angle) {
    var c = Math.cos(angle);
    var s = Math.sin(angle);
    plate.angle = angle;
    plate.x = wx - (lx * c - ly * s);
    plate.y = wy - (lx * s + ly * c);
  }

  /**
   * 固定时间步长单钉阻尼单摆 ODE 单步更新（运行时与扫掠预计算严格共用）
   */
  function stepSingleSwing(angle, omega, lxp, lyp, gyrationSq, plateId, h) {
    var c = Math.cos(angle);
    var s = Math.sin(angle);
    var rx = -(lxp * c - lyp * s);
    var ry = -(lxp * s + lyp * c);

    if (Math.abs(rx) < 0.6 && ry < 0 && Math.abs(omega) < 0.08) {
      omega += (plateId % 2 === 0 ? 1 : -1) * 0.45;
    }

    var dSq = lxp * lxp + lyp * lyp;
    var effInertia = gyrationSq + dSq;
    var alpha = (rx * GRAVITY_SCALE) / Math.max(220, effInertia) - SWING_DAMPING * omega;
    omega += alpha * h;
    angle += omega * h;
    return { angle: angle, omega: omega };
  }

  /**
   * 计算从当前姿态摆动到平衡态的完整角度包络与均匀采样角度序列
   */
  function computeSwingSweep(geom, lx, ly, startAngle, startOmega, plateId) {
    var eqAngle = computeEquilibriumAngle(lx, ly);
    var angle = startAngle;
    var omega = startOmega || 0;

    if (Math.abs(lx) < 1e-4 && Math.abs(ly) < 1e-4) {
      return {
        eqAngle: startAngle,
        minAngle: startAngle,
        maxAngle: startAngle,
        sampleAngles: [startAngle],
        alreadySettled: true
      };
    }

    var initDiff = Math.abs(normalizeAngle(startAngle - eqAngle));
    if (initDiff < SETTLE_ANGLE_EPS && Math.abs(omega) < SETTLE_OMEGA_EPS) {
      return {
        eqAngle: eqAngle,
        minAngle: eqAngle,
        maxAngle: eqAngle,
        sampleAngles: [eqAngle],
        alreadySettled: true
      };
    }

    var rel = 0;
    var minRel = 0;
    var maxRel = 0;
    var prevAngle = angle;
    var samples = [startAngle];
    var lastSampledRel = 0;

    for (var tick = 0; tick < MAX_SWING_TICKS; tick++) {
      for (var sub = 0; sub < SUB_STEPS; sub++) {
        var next = stepSingleSwing(angle, omega, lx, ly, geom.gyrationSq, plateId, FIXED_H);
        angle = next.angle;
        omega = next.omega;
      }
      var dAng = normalizeAngle(angle - prevAngle);
      rel += dAng;
      prevAngle = angle;

      if (rel < minRel) {
        minRel = rel;
        samples.push(startAngle + minRel);
        lastSampledRel = rel;
      }
      if (rel > maxRel) {
        maxRel = rel;
        samples.push(startAngle + maxRel);
        lastSampledRel = rel;
      }
      if (Math.abs(rel - lastSampledRel) >= SWEEP_SAMPLE_STEP) {
        samples.push(angle);
        lastSampledRel = rel;
      }

      if (Math.abs(normalizeAngle(angle - eqAngle)) < SETTLE_ANGLE_EPS && Math.abs(omega) < SETTLE_OMEGA_EPS) {
        break;
      }
    }

    // 用均匀网格补充完整扫掠区间，避免尖峰遗漏
    var span = maxRel - minRel;
    var steps = Math.max(1, Math.min(48, Math.ceil(span / SWEEP_SAMPLE_STEP)));
    var fullSamples = [startAngle, eqAngle];
    for (var i = 0; i <= steps; i++) {
      fullSamples.push(startAngle + minRel + (span * i) / steps);
    }

    // 角度去重（容差 0.02 rad）
    var dedup = [];
    for (var j = 0; j < fullSamples.length; j++) {
      var cand = fullSamples[j];
      var dup = false;
      for (var k = 0; k < dedup.length; k++) {
        if (Math.abs(normalizeAngle(cand - dedup[k])) < 0.02) {
          dup = true;
          break;
        }
      }
      if (!dup) dedup.push(cand);
    }

    return {
      eqAngle: eqAngle,
      minAngle: startAngle + minRel,
      maxAngle: startAngle + maxRel,
      sampleAngles: dedup,
      alreadySettled: false
    };
  }

  /**
   * 判定某块板在指定单姿态 (px, py, pAngle) 下是否遮挡世界坐标 (sx, sy)
   */
  function isPointOccludedAtPose(geom, px, py, pAngle, sx, sy, threshold) {
    var dx = sx - px;
    var dy = sy - py;
    var maxR = geom.boundRadius + threshold + 4;
    if (dx * dx + dy * dy > maxR * maxR) return false;
    var c = Math.cos(pAngle);
    var s = Math.sin(pAngle);
    var lx = dx * c + dy * s;
    var ly = -dx * s + dy * c;
    return geom.sdf(lx, ly) <= threshold;
  }

  /**
   * 判定板材当前状态（含摆动扫掠区）是否遮挡目标螺丝
   */
  function doesPlateOccludeScrew(plate, sx, sy, threshold) {
    if (plate.state === 'gone' || plate.state === 'falling') return false;

    if (plate.state === 'swinging' && !plate.swingSettled && plate.sweepSampleAngles && plate.sweepSampleAngles.length > 0 && plate.pivotLocal && plate.pivotWorld) {
      var lxp = plate.pivotLocal.lx;
      var lyp = plate.pivotLocal.ly;
      var wxp = plate.pivotWorld.x;
      var wyp = plate.pivotWorld.y;
      var pivotDist = Math.sqrt(lxp * lxp + lyp * lyp);
      var maxReach = pivotDist + plate.geom.boundRadius + threshold + 4;
      var pdx = sx - wxp;
      var pdy = sy - wyp;
      if (pdx * pdx + pdy * pdy > maxReach * maxReach) return false;

      if (isPointOccludedAtPose(plate.geom, plate.x, plate.y, plate.angle, sx, sy, threshold)) {
        return true;
      }
      var angles = plate.sweepSampleAngles;
      for (var i = 0; i < angles.length; i++) {
        var ang = angles[i];
        var c = Math.cos(ang);
        var s = Math.sin(ang);
        var px = wxp - (lxp * c - lyp * s);
        var py = wyp - (lxp * s + lyp * c);
        if (isPointOccludedAtPose(plate.geom, px, py, ang, sx, sy, threshold)) {
          return true;
        }
      }
      return false;
    }

    return isPointOccludedAtPose(plate.geom, plate.x, plate.y, plate.angle, sx, sy, threshold);
  }

  /**
   * 为离线求解器与模拟玩家预计算每块板在 pinned / settled / swept 下的 BigInt 遮挡掩码
   * 与运行时 world.checkScrewOcclusion 使用 100% 同一套 SDF 与摆动扫掠轨迹。
   */
  function computePlateOcclusionMasks(levelSpec, occlusionThreshold) {
    var threshold = typeof occlusionThreshold === 'number' ? occlusionThreshold : 3.5;
    var screws = levelSpec.screws;
    var plates = levelSpec.plates;
    var screwIndexById = {};
    var screwIdByIndex = [];
    for (var si = 0; si < screws.length; si++) {
      screwIndexById[screws[si].id] = si;
      screwIdByIndex.push(screws[si].id);
    }

    var masksByPlateId = {};
    for (var pi = 0; pi < plates.length; pi++) {
      var ps = plates[pi];
      var geom = buildShapeGeometry(ps.shapeType, ps.params);
      var pinnedMask = 0n;
      var initAngle = ps.angle || 0;

      for (var sj = 0; sj < screws.length; sj++) {
        var sc = screws[sj];
        if (sc.layer >= ps.layer) continue;
        if (isPointOccludedAtPose(geom, ps.x, ps.y, initAngle, sc.x, sc.y, threshold)) {
          pinnedMask |= (1n << BigInt(sj));
        }
      }

      var hangMasks = {};
      var sweepMasks = {};
      for (var hi = 0; hi < ps.holes.length; hi++) {
        var hole = ps.holes[hi];
        var sid = hole.screwId;
        var sIdx = screwIndexById[sid];
        var pivotScrew = screws[sIdx];
        if (!pivotScrew) continue;

        var sweep = computeSwingSweep(geom, hole.lx, hole.ly, initAngle, 0, ps.id);
        var cEq = Math.cos(sweep.eqAngle);
        var sEq = Math.sin(sweep.eqAngle);
        var eqPx = pivotScrew.x - (hole.lx * cEq - hole.ly * sEq);
        var eqPy = pivotScrew.y - (hole.lx * sEq + hole.ly * cEq);

        var hMask = 0n;
        var swMask = 0n;
        for (var sk = 0; sk < screws.length; sk++) {
          var lowS = screws[sk];
          if (lowS.layer >= ps.layer) continue;
          var bit = 1n << BigInt(sk);
          if (isPointOccludedAtPose(geom, eqPx, eqPy, sweep.eqAngle, lowS.x, lowS.y, threshold)) {
            hMask |= bit;
            swMask |= bit;
            continue;
          }
          var angles = sweep.sampleAngles;
          for (var ai = 0; ai < angles.length; ai++) {
            var a = angles[ai];
            var ca = Math.cos(a);
            var sa = Math.sin(a);
            var apx = pivotScrew.x - (hole.lx * ca - hole.ly * sa);
            var apy = pivotScrew.y - (hole.lx * sa + hole.ly * ca);
            if (isPointOccludedAtPose(geom, apx, apy, a, lowS.x, lowS.y, threshold)) {
              swMask |= bit;
              break;
            }
          }
        }
        hangMasks[sid] = hMask;
        sweepMasks[sid] = swMask;
      }

      masksByPlateId[ps.id] = {
        plateId: ps.id,
        layer: ps.layer,
        pinnedMask: pinnedMask,
        hangMasks: hangMasks,
        sweepMasks: sweepMasks
      };
    }

    return {
      masksByPlateId: masksByPlateId,
      screwIndexById: screwIndexById,
      screwIdByIndex: screwIdByIndex
    };
  }

  function createPhysicsWorld(options) {
    options = options || {};
    var world = {
      width: options.width || 390,
      playBottom: options.playBottom || 595,
      occlusionThreshold: typeof options.occlusionThreshold === 'number' ? options.occlusionThreshold : 3.5,
      plates: [],
      screws: [],
      screwById: {},
      plateById: {},
      accumulator: 0,
      fallingAdapter: options.fallingAdapter || null,
      onBoardSwingStart: options.onBoardSwingStart || null,
      onBoardSwingSettle: options.onBoardSwingSettle || null,
      onBoardImpactDrop: options.onBoardImpactDrop || null,
      onPlateEnterFalling: options.onPlateEnterFalling || null
    };

    world.setFallingAdapter = function (adapter) {
      world.fallingAdapter = adapter || null;
    };

    world.loadLevel = function (levelSpec) {
      world.plates = [];
      world.screws = [];
      world.screwById = {};
      world.plateById = {};
      world.accumulator = 0;

      if (world.fallingAdapter && typeof world.fallingAdapter.reset === 'function') {
        world.fallingAdapter.reset();
      }

      for (var i = 0; i < levelSpec.plates.length; i++) {
        var ps = levelSpec.plates[i];
        var geom = buildShapeGeometry(ps.shapeType, ps.params);
        var plate = {
          id: ps.id,
          layer: ps.layer,
          shapeType: ps.shapeType,
          params: ps.params,
          geom: geom,
          x: ps.x,
          y: ps.y,
          angle: ps.angle || 0,
          vx: 0,
          vy: 0,
          omega: 0,
          state: 'pinned',
          dropImpactTriggered: false,
          fallAge: 0,
          fallAlpha: 1,
          holes: [],
          attachedScrewIds: [],
          pivotScrewId: null,
          pivotLocal: null,
          pivotWorld: null,
          swingEqAngle: ps.angle || 0,
          sweepMinAngle: ps.angle || 0,
          sweepMaxAngle: ps.angle || 0,
          sweepSampleAngles: null,
          swingTicks: 0,
          swingSettled: true,
          hoverHighlight: 0
        };

        for (var h = 0; h < ps.holes.length; h++) {
          var hs = ps.holes[h];
          plate.holes.push({
            lx: hs.lx,
            ly: hs.ly,
            screwId: hs.screwId
          });
          plate.attachedScrewIds.push(hs.screwId);
        }

        world.plates.push(plate);
        world.plateById[plate.id] = plate;
      }

      world.plates.sort(function (a, b) {
        return a.layer !== b.layer ? a.layer - b.layer : a.id - b.id;
      });

      for (var j = 0; j < levelSpec.screws.length; j++) {
        var ss = levelSpec.screws[j];
        var screw = {
          id: ss.id,
          plateId: ss.plateId,
          layer: ss.layer,
          color: ss.color,
          x: ss.x,
          y: ss.y,
          lx: ss.lx,
          ly: ss.ly,
          radius: 13,
          state: 'pinned',
          occluded: false,
          occludingPlateId: null,
          shakeTimer: 0,
          spinAngle: ((ss.id * 47) % 360) * (Math.PI / 180)
        };
        world.screws.push(screw);
        world.screwById[screw.id] = screw;
      }

      for (var pIdx = 0; pIdx < world.plates.length; pIdx++) {
        refreshPlateConstraintState(world, world.plates[pIdx], false);
      }
      world.updateOcclusion();
    };

    world.checkScrewOcclusion = function (screw) {
      if (screw.state !== 'pinned') {
        screw.occluded = false;
        screw.occludingPlateId = null;
        return false;
      }
      var sx = screw.x;
      var sy = screw.y;
      var sLayer = screw.layer;
      var threshold = world.occlusionThreshold;

      for (var i = world.plates.length - 1; i >= 0; i--) {
        var plate = world.plates[i];
        if (plate.layer <= sLayer) break;
        if (plate.state === 'gone' || plate.state === 'falling') continue;

        if (doesPlateOccludeScrew(plate, sx, sy, threshold)) {
          screw.occluded = true;
          screw.occludingPlateId = plate.id;
          return true;
        }
      }

      screw.occluded = false;
      screw.occludingPlateId = null;
      return false;
    };

    world.updateOcclusion = function () {
      for (var i = 0; i < world.screws.length; i++) {
        world.checkScrewOcclusion(world.screws[i]);
      }
    };

    world.detachScrew = function (screwId) {
      var screw = world.screwById[screwId];
      if (!screw || screw.state !== 'pinned') return null;
      screw.state = 'removed';
      screw.occluded = false;
      screw.occludingPlateId = null;

      var plate = world.plateById[screw.plateId];
      if (plate && plate.state !== 'gone' && plate.state !== 'falling') {
        var idx = plate.attachedScrewIds.indexOf(screwId);
        if (idx !== -1) {
          plate.attachedScrewIds.splice(idx, 1);
        }
        refreshPlateConstraintState(world, plate, true, screw);
      }

      world.updateOcclusion();
      return { screw: screw, plate: plate };
    };

    world.smashPlate = function (plateId) {
      var plate = world.plateById[plateId];
      if (!plate || plate.state === 'gone' || plate.state === 'falling') return null;

      var releasedScrews = [];
      for (var i = 0; i < plate.attachedScrewIds.length; i++) {
        var sid = plate.attachedScrewIds[i];
        var s = world.screwById[sid];
        if (s && s.state === 'pinned') {
          s.state = 'removed';
          s.occluded = false;
          s.occludingPlateId = null;
          releasedScrews.push(s);
        }
      }
      plate.attachedScrewIds = [];
      plate.state = 'gone';
      world.updateOcclusion();
      return {
        plate: plate,
        releasedScrews: releasedScrews
      };
    };

    /**
     * 执行单个固定时间步长 (FIXED_DT = 1/60s) 的玩法物理更新
     */
    world.stepFixed = function () {
      var anySwingChanged = false;

      for (var i = 0; i < world.plates.length; i++) {
        var p = world.plates[i];
        if (p.state === 'swinging' && !p.swingSettled) {
          anySwingChanged = true;
          var lxp = p.pivotLocal.lx;
          var lyp = p.pivotLocal.ly;
          var wxp = p.pivotWorld.x;
          var wyp = p.pivotWorld.y;

          for (var sub = 0; sub < SUB_STEPS; sub++) {
            var res = stepSingleSwing(p.angle, p.omega, lxp, lyp, p.geom.gyrationSq, p.id, FIXED_H);
            p.angle = res.angle;
            p.omega = res.omega;
          }
          p.swingTicks++;

          var diff = Math.abs(normalizeAngle(p.angle - p.swingEqAngle));
          if ((diff < SETTLE_ANGLE_EPS && Math.abs(p.omega) < SETTLE_OMEGA_EPS) || p.swingTicks >= MAX_SWING_TICKS) {
            p.omega = 0;
            p.swingSettled = true;
            alignPlateAroundPivot(p, wxp, wyp, lxp, lyp, p.swingEqAngle);
            if (world.onBoardSwingSettle) {
              world.onBoardSwingSettle(p);
            }
          } else {
            alignPlateAroundPivot(p, wxp, wyp, lxp, lyp, p.angle);
          }
        } else if (p.state === 'falling' && !world.fallingAdapter) {
          // 无视觉刚体适配器时（如纯 Node 验证器）的轻量回退步进
          for (var fSub = 0; fSub < SUB_STEPS; fSub++) {
            p.vy += 1780 * FIXED_H;
            p.x += p.vx * FIXED_H;
            p.y += p.vy * FIXED_H;
            p.angle += p.omega * FIXED_H;
          }
          p.fallAge += FIXED_DT;
          if (!p.dropImpactTriggered && p.y > world.playBottom - 22) {
            p.dropImpactTriggered = true;
            if (world.onBoardImpactDrop) {
              world.onBoardImpactDrop(p);
            }
          }
          if (p.y - p.geom.boundRadius > world.playBottom + 180) {
            p.state = 'gone';
          }
        }
      }

      if (anySwingChanged) {
        world.updateOcclusion();
      }
      return anySwingChanged;
    };

    /**
     * 帧更新 (dt 秒)：固定步长累加器驱动玩法物理，并同步纯视觉刚体掉落层
     */
    world.step = function (dt) {
      var clampedDt = clamp(dt || FIXED_DT, 0, 0.05);
      world.accumulator += clampedDt;

      var ticks = 0;
      while (world.accumulator >= FIXED_DT && ticks < 4) {
        world.stepFixed();
        world.accumulator -= FIXED_DT;
        ticks++;
      }
      if (ticks >= 4 && world.accumulator > FIXED_DT) {
        world.accumulator = 0;
      }

      if (world.fallingAdapter && typeof world.fallingAdapter.step === 'function') {
        world.fallingAdapter.step(clampedDt, world.plates, world.playBottom, world.onBoardImpactDrop);
      }

      for (var sIdx = 0; sIdx < world.screws.length; sIdx++) {
        var sc = world.screws[sIdx];
        if (sc.shakeTimer > 0) {
          sc.shakeTimer = Math.max(0, sc.shakeTimer - clampedDt);
        }
      }
    };

    /**
     * 确定性推进所有摆动中的板材直至稳定到平衡态
     */
    world.settleAllSwings = function (maxTicks) {
      var limit = maxTicks || MAX_SWING_TICKS + 4;
      for (var t = 0; t < limit; t++) {
        var anyMoving = false;
        for (var i = 0; i < world.plates.length; i++) {
          var p = world.plates[i];
          if (p.state === 'swinging' && !p.swingSettled) {
            anyMoving = true;
            break;
          }
        }
        if (!anyMoving) break;
        world.stepFixed();
      }
      world.updateOcclusion();
    };

    world.pickScrewAt = function (wx, wy, hitRadius) {
      var r = hitRadius || 21;
      var bestScrew = null;
      var bestScore = Infinity;

      for (var pass = 0; pass < 2; pass++) {
        for (var i = world.screws.length - 1; i >= 0; i--) {
          var s = world.screws[i];
          if (s.state !== 'pinned') continue;
          if (pass === 0 && s.occluded) continue;
          if (pass === 1 && !s.occluded) continue;

          var dx = wx - s.x;
          var dy = wy - s.y;
          var d = Math.sqrt(dx * dx + dy * dy);
          if (d <= r) {
            var score = d - s.layer * 2.5;
            if (score < bestScore) {
              bestScore = score;
              bestScrew = s;
            }
          }
        }
        if (bestScrew) return bestScrew;
      }
      return null;
    };

    world.pickTopPlateAt = function (wx, wy) {
      for (var i = world.plates.length - 1; i >= 0; i--) {
        var p = world.plates[i];
        if (p.state === 'gone' || p.state === 'falling') continue;
        var local = worldToLocal(p, wx, wy);
        if (p.geom.sdf(local.x, local.y) <= 6) {
          return p;
        }
      }
      return null;
    };

    world.getRemainingPlateCount = function () {
      var cnt = 0;
      for (var i = 0; i < world.plates.length; i++) {
        if (world.plates[i].state !== 'gone' && world.plates[i].state !== 'falling') {
          cnt++;
        }
      }
      return cnt;
    };

    world.getRemainingScrewCount = function () {
      var cnt = 0;
      for (var i = 0; i < world.screws.length; i++) {
        if (world.screws[i].state === 'pinned') cnt++;
      }
      return cnt;
    };

    return world;
  }

  function refreshPlateConstraintState(world, plate, notifyEvents, lastRemovedScrew) {
    var count = plate.attachedScrewIds.length;
    if (count >= 2) {
      plate.state = 'pinned';
      plate.omega = 0;
      plate.pivotScrewId = null;
      plate.swingSettled = true;
      plate.sweepSampleAngles = null;
      return;
    }

    if (count === 1) {
      var remainId = plate.attachedScrewIds[0];
      var remainScrew = world.screwById[remainId];
      var hole = null;
      for (var i = 0; i < plate.holes.length; i++) {
        if (plate.holes[i].screwId === remainId) {
          hole = plate.holes[i];
          break;
        }
      }
      if (remainScrew && hole) {
        plate.state = 'swinging';
        plate.pivotScrewId = remainId;
        plate.pivotLocal = { lx: hole.lx, ly: hole.ly };
        plate.pivotWorld = { x: remainScrew.x, y: remainScrew.y };
        alignPlateAroundPivot(plate, remainScrew.x, remainScrew.y, hole.lx, hole.ly, plate.angle);

        var sweep = computeSwingSweep(plate.geom, hole.lx, hole.ly, plate.angle, plate.omega, plate.id);
        plate.swingEqAngle = sweep.eqAngle;
        plate.sweepMinAngle = sweep.minAngle;
        plate.sweepMaxAngle = sweep.maxAngle;
        plate.sweepSampleAngles = sweep.sampleAngles;
        plate.swingTicks = 0;
        plate.swingSettled = sweep.alreadySettled;
        if (sweep.alreadySettled) {
          plate.omega = 0;
          alignPlateAroundPivot(plate, remainScrew.x, remainScrew.y, hole.lx, hole.ly, sweep.eqAngle);
        }

        if (notifyEvents && world.onBoardSwingStart) {
          world.onBoardSwingStart(plate, remainScrew);
        }
      }
      return;
    }

    // count === 0：进入纯视觉自由坠落状态（不再遮挡任何螺丝）
    plate.state = 'falling';
    plate.swingSettled = true;
    plate.sweepSampleAngles = null;
    plate.fallAge = 0;
    plate.fallAlpha = 1;

    var dir = plate.id % 2 === 0 ? 1 : -1;
    if (lastRemovedScrew) {
      var offsetX = plate.x - lastRemovedScrew.x;
      if (Math.abs(offsetX) > 3) {
        dir = offsetX > 0 ? 1 : -1;
      }
    }
    plate.vx = dir * (28 + (plate.id * 13) % 36);
    plate.vy = 45;
    plate.omega = clamp(plate.omega + dir * 2.1, -5.2, 5.2);

    if (world.fallingAdapter && typeof world.fallingAdapter.addFallingPlate === 'function') {
      world.fallingAdapter.addFallingPlate(plate);
    }
    if (notifyEvents && world.onPlateEnterFalling) {
      world.onPlateEnterFalling(plate, lastRemovedScrew);
    }
  }

  var exported = {
    FIXED_DT: FIXED_DT,
    SUB_STEPS: SUB_STEPS,
    FIXED_H: FIXED_H,
    MAX_SWING_TICKS: MAX_SWING_TICKS,
    clamp: clamp,
    normalizeAngle: normalizeAngle,
    distToSegment: distToSegment,
    buildShapeGeometry: buildShapeGeometry,
    localToWorld: localToWorld,
    worldToLocal: worldToLocal,
    computeEquilibriumAngle: computeEquilibriumAngle,
    alignPlateAroundPivot: alignPlateAroundPivot,
    computeSwingSweep: computeSwingSweep,
    computePlateOcclusionMasks: computePlateOcclusionMasks,
    createPhysicsWorld: createPhysicsWorld
  };

  global.LubanPhysics = exported;
  if (typeof module !== 'undefined' && module.exports) {
    module.exports = exported;
  }
})(typeof window !== 'undefined' ? window : globalThis);
