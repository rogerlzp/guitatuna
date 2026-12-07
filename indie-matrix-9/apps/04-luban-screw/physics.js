/**
 * 榫卯打螺丝 Screw & Mortise Jam - 2D 悬挂单摆与坠落物理引擎 (physics.js)
 * 支持：
 * 1. 5种异形板材（长条板 bar、L型板 lshape、圆盘 disc、三角榫板 triangle、十字板 cross）
 *    质心严格对齐局部坐标原点 (0, 0)，确保单钉悬挂重力矩真实自然。
 * 2. 精确单闭合外轮廓绘制（配合 Canvas evenodd 规则镂空真实螺丝孔，无自交接缝）。
 * 3. 有向距离场 (SDF) 跨层级遮挡检测（高层级板材覆盖低层级螺丝圆心超过阈值则锁定）。
 * 4. 单钉阻尼摆动物理（仅剩 1 颗螺丝时围绕该钉铰链受重力摆动下垂）与无钉重力坠落模拟。
 */
(function (global) {
  'use strict';

  function clamp(v, min, max) {
    return v < min ? min : v > max ? max : v;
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

  // 2D 圆角轴对齐矩形有向距离 (中心 cx, cy，半宽高 hx, hy，圆角 cr)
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

  // 凸多边形有向距离（顺时针顶点：右手系屏幕坐标 +x右 +y下）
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
      // 顺时针多边形（屏幕坐标 +x右 +y下）：内侧满足 ex * wy - ey * wx >= 0
      if (ex * wy - ey * wx < 0) {
        inside = false;
      }
    }
    var d = Math.sqrt(minDist2);
    return inside ? -d : d;
  }

  /**
   * 构造异形板材几何描述（质心固定在局部 (0, 0)）
   * @param {string} shapeType 'bar' | 'lshape' | 'disc' | 'triangle' | 'cross'
   * @param {object} params 尺寸参数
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
      // 顺时针三顶点（质心严格在 (0,0)）：顶、右下、左下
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
          // Minkowski 和精确圆角三角形外轮廓（顺时针）
          var n = verts.length;
          for (var i = 0; i < n; i++) {
            var prev = verts[(i + n - 1) % n];
            var curr = verts[i];
            var next = verts[(i + 1) % n];
            // 前一条边外法线（顺时针多边形外法线为 (ey, -ex) 归一化）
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

      // 两个组成矩形：水平臂 [0, armA] x [0, thick]，竖直臂 [0, thick] x [thick, armB]
      var area1 = armA * thick;
      var area2 = thick * (armB - thick);
      var cmX = (area1 * (armA * 0.5) + area2 * (thick * 0.5)) / (area1 + area2);
      var cmY = (area1 * (thick * 0.5) + area2 * ((thick + armB) * 0.5)) / (area1 + area2);

      // 顺时针 6 个正交顶点（平移至质心 (0,0)）
      var rawPts = [
        { x: 0 - cmX, y: 0 - cmY },
        { x: armA - cmX, y: 0 - cmY },
        { x: armA - cmX, y: thick - cmY },
        { x: thick - cmX, y: thick - cmY },
        { x: thick - cmX, y: armB - cmY },
        { x: 0 - cmX, y: armB - cmY }
      ];

      // 两个重叠圆角矩形用于精确有向距离判定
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

    // 默认或 'cross'（十字鲁班板）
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
   * 局部坐标 -> 世界坐标
   */
  function localToWorld(plate, lx, ly) {
    var c = Math.cos(plate.angle);
    var s = Math.sin(plate.angle);
    return {
      x: plate.x + lx * c - ly * s,
      y: plate.y + lx * s + ly * c
    };
  }

  /**
   * 世界坐标 -> 板材局部坐标
   */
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

  /**
   * 计算单钉悬挂解析平衡角：当仅剩局部孔 (lx, ly) 时，静止平衡态角度
   * 质心 (0,0) 悬挂在枢轴正下方：rx = 0, ry = +hypot(lx, ly) > 0
   */
  function computeEquilibriumAngle(lx, ly) {
    if (Math.abs(lx) < 1e-4 && Math.abs(ly) < 1e-4) {
      return 0;
    }
    return Math.atan2(-lx, -ly);
  }

  /**
   * 将板材绕世界锚点 (wx, wy)（对应局部孔 (lx, ly)）对齐到指定角度
   */
  function alignPlateAroundPivot(plate, wx, wy, lx, ly, angle) {
    var c = Math.cos(angle);
    var s = Math.sin(angle);
    plate.angle = angle;
    plate.x = wx - (lx * c - ly * s);
    plate.y = wy - (lx * s + ly * c);
  }

  /**
   * 创建物理世界实例
   */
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
      onBoardSwingStart: options.onBoardSwingStart || null,
      onBoardImpactDrop: options.onBoardImpactDrop || null
    };

    world.loadLevel = function (levelSpec) {
      world.plates = [];
      world.screws = [];
      world.screwById = {};
      world.plateById = {};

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
          state: 'pinned', // 'pinned' | 'swinging' | 'falling' | 'gone'
          dropImpactTriggered: false,
          holes: [],
          attachedScrewIds: [],
          pivotScrewId: null,
          pivotLocal: null,
          pivotWorld: null,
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

      // 按层级升序排列，便于渲染与判定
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
          state: 'pinned', // 'pinned' | 'removed'
          occluded: false,
          occludingPlateId: null,
          shakeTimer: 0,
          spinAngle: ((ss.id * 47) % 360) * (Math.PI / 180)
        };
        world.screws.push(screw);
        world.screwById[screw.id] = screw;
      }

      // 若某块板初始仅有1颗螺丝，进入单钉悬挂态
      for (var pIdx = 0; pIdx < world.plates.length; pIdx++) {
        refreshPlateConstraintState(world, world.plates[pIdx], false);
      }
      world.updateOcclusion();
    };

    /**
     * 检查单颗螺丝是否被更高层级的板材遮挡
     */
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
        if (plate.layer <= sLayer) break; // 已按 layer 升序排列
        if (plate.state === 'gone' || plate.state === 'falling') continue;

        // 包围球快速剔除
        var dx = sx - plate.x;
        var dy = sy - plate.y;
        var maxR = plate.geom.boundRadius + threshold + 4;
        if (dx * dx + dy * dy > maxR * maxR) continue;

        var local = worldToLocal(plate, sx, sy);
        var sd = plate.geom.sdf(local.x, local.y);
        if (sd <= threshold) {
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

    /**
     * 拧下一颗螺丝，触发所属板材进入单钉摆动或重力坠落
     */
    world.detachScrew = function (screwId) {
      var screw = world.screwById[screwId];
      if (!screw || screw.state !== 'pinned') return null;
      screw.state = 'removed';
      screw.occluded = false;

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

    /**
     * 鲁班神锤：敲碎一块指定板材，返回其上原本挂着的螺丝列表
     */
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
     * 物理帧步进 (dt 秒)
     */
    world.step = function (dt) {
      var clampedDt = Math.min(dt, 0.033);
      // 子步进确保阻尼单摆稳定丝滑
      var subSteps = 2;
      var h = clampedDt / subSteps;
      var anyDynamic = false;

      for (var stepIdx = 0; stepIdx < subSteps; stepIdx++) {
        for (var i = 0; i < world.plates.length; i++) {
          var p = world.plates[i];
          if (p.state === 'swinging') {
            anyDynamic = true;
            var lxp = p.pivotLocal.lx;
            var lyp = p.pivotLocal.ly;
            var wxp = p.pivotWorld.x;
            var wyp = p.pivotWorld.y;

            var c = Math.cos(p.angle);
            var s = Math.sin(p.angle);
            // 从枢轴指向质心的世界向量 r = CM - Pivot
            var rx = -(lxp * c - lyp * s);
            var ry = -(lxp * s + lyp * c);

            // 若恰好处于正上方不稳定平衡点，施加微扰自然翻落
            if (Math.abs(rx) < 0.6 && ry < 0 && Math.abs(p.omega) < 0.08) {
              p.omega += (p.id % 2 === 0 ? 1 : -1) * 0.45;
            }

            var dSq = lxp * lxp + lyp * lyp;
            var effInertia = p.geom.gyrationSq + dSq;
            var gravityScale = 2150; // 屏幕像素加速度系数，摆动灵敏爽快
            var damping = 3.1;

            var alpha = (rx * gravityScale) / Math.max(220, effInertia) - damping * p.omega;
            p.omega += alpha * h;
            p.angle += p.omega * h;

            // 严格锁死铰链世界位置
            var nc = Math.cos(p.angle);
            var ns = Math.sin(p.angle);
            p.x = wxp - (lxp * nc - lyp * ns);
            p.y = wyp - (lxp * ns + lyp * nc);
          } else if (p.state === 'falling') {
            anyDynamic = true;
            p.vy += 1780 * h;
            p.x += p.vx * h;
            p.y += p.vy * h;
            p.angle += p.omega * h;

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
      }

      // 更新被挡螺丝的震动反馈计时
      for (var sIdx = 0; sIdx < world.screws.length; sIdx++) {
        var sc = world.screws[sIdx];
        if (sc.shakeTimer > 0) {
          sc.shakeTimer = Math.max(0, sc.shakeTimer - clampedDt);
        }
      }

      if (anyDynamic) {
        world.updateOcclusion();
      }
    };

    /**
     * 命中测试：寻找世界坐标 (wx, wy) 处最顶层可交互螺丝（含锁定螺丝以给震动反馈）
     */
    world.pickScrewAt = function (wx, wy, hitRadius) {
      var r = hitRadius || 21;
      var bestScrew = null;
      var bestScore = Infinity;

      // 优先拾取未遮挡螺丝；若附近只有被遮挡螺丝，则返回被遮挡螺丝触发震动反馈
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
            // 同等距离下优先高层级螺丝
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

    /**
     * 命中测试：鲁班神锤模式下拾取最顶层板材
     */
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
        // 确保当前位置精确铰接在剩余螺丝上
        alignPlateAroundPivot(plate, remainScrew.x, remainScrew.y, hole.lx, hole.ly, plate.angle);
        if (notifyEvents && world.onBoardSwingStart) {
          world.onBoardSwingStart(plate, remainScrew);
        }
      }
      return;
    }

    // count === 0：最后一颗螺丝被拧下，受重力加速坠落
    plate.state = 'falling';
    var dir = ((plate.id % 2 === 0) ? 1 : -1);
    if (lastRemovedScrew) {
      var offsetX = plate.x - lastRemovedScrew.x;
      if (Math.abs(offsetX) > 3) {
        dir = offsetX > 0 ? 1 : -1;
      }
    }
    plate.vx = dir * (28 + (plate.id * 13) % 36);
    plate.vy = 45;
    plate.omega = clamp(plate.omega + dir * 2.1, -5.2, 5.2);
  }

  global.LubanPhysics = {
    clamp: clamp,
    distToSegment: distToSegment,
    buildShapeGeometry: buildShapeGeometry,
    localToWorld: localToWorld,
    worldToLocal: worldToLocal,
    computeEquilibriumAngle: computeEquilibriumAngle,
    alignPlateAroundPivot: alignPlateAroundPivot,
    createPhysicsWorld: createPhysicsWorld
  };
})(typeof window !== 'undefined' ? window : globalThis);
