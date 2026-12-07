/**
 * 榫卯打螺丝 · 微信/抖音原生小游戏版 — 2D 悬挂单摆与坠落物理引擎 (js/physics.js)
 * 支持 5 种异形板材 SDF 遮挡判定、单钉阻尼摆动与重力坠落。
 */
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
          if (i === 0) ctx.moveTo(curr.x + n1x * cr, curr.y + n1y * cr);
          else ctx.lineTo(curr.x + n1x * cr, curr.y + n1y * cr);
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
  if (Math.abs(lx) < 1e-4 && Math.abs(ly) < 1e-4) return 0;
  return Math.atan2(-lx, -ly);
}

function alignPlateAroundPivot(plate, wx, wy, lx, ly, angle) {
  var c = Math.cos(angle);
  var s = Math.sin(angle);
  plate.angle = angle;
  plate.x = wx - (lx * c - ly * s);
  plate.y = wy - (lx * s + ly * c);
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
      alignPlateAroundPivot(plate, remainScrew.x, remainScrew.y, hole.lx, hole.ly, plate.angle);
      if (notifyEvents && world.onBoardSwingStart) {
        world.onBoardSwingStart(plate, remainScrew);
      }
    }
    return;
  }

  plate.state = 'falling';
  var dir = plate.id % 2 === 0 ? 1 : -1;
  if (lastRemovedScrew) {
    var offsetX = plate.x - lastRemovedScrew.x;
    if (Math.abs(offsetX) > 3) dir = offsetX > 0 ? 1 : -1;
  }
  plate.vx = dir * (28 + ((plate.id * 13) % 36));
  plate.vy = 45;
  plate.omega = clamp(plate.omega + dir * 2.1, -5.2, 5.2);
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
        state: 'pinned',
        dropImpactTriggered: false,
        holes: [],
        attachedScrewIds: [],
        pivotScrewId: null,
        pivotLocal: null,
        pivotWorld: null
      };

      for (var h = 0; h < ps.holes.length; h++) {
        var hs = ps.holes[h];
        plate.holes.push({ lx: hs.lx, ly: hs.ly, screwId: hs.screwId });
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

      var dx = sx - plate.x;
      var dy = sy - plate.y;
      var maxR = plate.geom.boundRadius + threshold + 4;
      if (dx * dx + dy * dy > maxR * maxR) continue;

      var local = worldToLocal(plate, sx, sy);
      if (plate.geom.sdf(local.x, local.y) <= threshold) {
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

    var plate = world.plateById[screw.plateId];
    if (plate && plate.state !== 'gone' && plate.state !== 'falling') {
      var idx = plate.attachedScrewIds.indexOf(screwId);
      if (idx !== -1) plate.attachedScrewIds.splice(idx, 1);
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
        releasedScrews.push(s);
      }
    }
    plate.attachedScrewIds = [];
    plate.state = 'gone';
    world.updateOcclusion();
    return { plate: plate, releasedScrews: releasedScrews };
  };

  world.step = function (dt) {
    var clampedDt = Math.min(dt, 0.033);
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
          var rx = -(lxp * c - lyp * s);
          var ry = -(lxp * s + lyp * c);

          if (Math.abs(rx) < 0.6 && ry < 0 && Math.abs(p.omega) < 0.08) {
            p.omega += (p.id % 2 === 0 ? 1 : -1) * 0.45;
          }

          var dSq = lxp * lxp + lyp * lyp;
          var effInertia = p.geom.gyrationSq + dSq;
          var alpha = (rx * 2150) / Math.max(220, effInertia) - 3.1 * p.omega;
          p.omega += alpha * h;
          p.angle += p.omega * h;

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
            if (world.onBoardImpactDrop) world.onBoardImpactDrop(p);
          }
          if (p.y - p.geom.boundRadius > world.playBottom + 180) {
            p.state = 'gone';
          }
        }
      }
    }

    for (var sIdx = 0; sIdx < world.screws.length; sIdx++) {
      var sc = world.screws[sIdx];
      if (sc.shakeTimer > 0) {
        sc.shakeTimer = Math.max(0, sc.shakeTimer - clampedDt);
      }
    }

    if (anyDynamic) world.updateOcclusion();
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
      if (p.geom.sdf(local.x, local.y) <= 6) return p;
    }
    return null;
  };

  world.getRemainingPlateCount = function () {
    var cnt = 0;
    for (var i = 0; i < world.plates.length; i++) {
      if (world.plates[i].state !== 'gone' && world.plates[i].state !== 'falling') cnt++;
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

module.exports = {
  clamp: clamp,
  distToSegment: distToSegment,
  buildShapeGeometry: buildShapeGeometry,
  localToWorld: localToWorld,
  worldToLocal: worldToLocal,
  computeEquilibriumAngle: computeEquilibriumAngle,
  alignPlateAroundPivot: alignPlateAroundPivot,
  createPhysicsWorld: createPhysicsWorld
};
