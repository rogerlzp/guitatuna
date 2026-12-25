/**
 * 榫卯打螺丝 Screw & Mortise Jam - 纯视觉 2D 刚体掉落碰撞引擎 (falling-physics.js)
 * 职责：
 * 1. 仅负责螺丝全部拆空后掉落木板的 2D 刚体碰撞、翻转、连锁弹跳与清脆撞击反馈。
 * 2. 优先使用 MIT 许可的 Planck.js (Box2D JS)；若运行环境未注入 planck，自动启用内置 2D 刚体冲量求解器。
 * 3. 与玩法物理层严格隔离：掉落板材绝不参与遮挡与可解性判定。
 */
(function (global) {
  'use strict';

  var PTM = 30; // 30 px = 1 meter
  var STEP_DT = 1 / 60;

  function resolvePlanck() {
    if (global.planck && typeof global.planck.World === 'function') {
      return global.planck;
    }
    if (typeof require === 'function') {
      try {
        var mod = require('./vendor/planck.min.js');
        if (mod && typeof mod.World === 'function') return mod;
      } catch (e) {}
    }
    return null;
  }

  function createPlanckFallingWorld(pl, options) {
    options = options || {};
    var width = options.width || 390;
    var playBottom = options.playBottom || 594;
    var onCollision = typeof options.onCollision === 'function' ? options.onCollision : null;

    var world = pl.World(pl.Vec2(0, 42));
    var bodies = []; // { plate, body, isPlanck: true }
    var accumulator = 0;
    var lastSoundAt = -1;
    var simTime = 0;

    // 静态边框与底部双斜导流木棱（制造板材相撞、翻转、再从中央或两侧滑落的解压感）
    function addStaticBox(cx, cy, hx, hy, angle, friction, restitution) {
      var body = world.createBody({
        position: pl.Vec2(cx / PTM, cy / PTM),
        angle: angle || 0
      });
      body.createFixture(pl.Box(hx / PTM, hy / PTM), {
        friction: friction !== undefined ? friction : 0.25,
        restitution: restitution !== undefined ? restitution : 0.45
      });
      body.setUserData({ isWall: true });
      return body;
    }

    // 左右木框立柱
    addStaticBox(10, 380, 8, 250, 0, 0.22, 0.48);
    addStaticBox(width - 10, 380, 8, 250, 0, 0.22, 0.48);
    // 底部左右倾斜碰撞台（中间留出落口，板材互相碰撞弹飞后自然跌出视野）
    addStaticBox(76, playBottom - 10, 52, 8, 0.28, 0.28, 0.52);
    addStaticBox(width - 76, playBottom - 10, 52, 8, -0.28, 0.28, 0.52);

    world.on('post-solve', function (contact, impulse) {
      if (!onCollision || !impulse || !impulse.normalImpulses) return;
      var normImp = impulse.normalImpulses[0] || 0;
      if (normImp < 1.1) return;
      if (simTime - lastSoundAt < 0.06) return;
      lastSoundAt = simTime;

      var bodyA = contact.getFixtureA().getBody();
      var bodyB = contact.getFixtureB().getBody();
      var posA = bodyA.getPosition();
      var posB = bodyB.getPosition();
      var cx = ((posA.x + posB.x) * 0.5) * PTM;
      var cy = ((posA.y + posB.y) * 0.5) * PTM;
      onCollision(cx, cy, normImp);
    });

    function attachPlateFixtures(body, plate) {
      var g = plate.geom;
      var matOpts = {
        density: 1.25,
        friction: 0.30,
        restitution: 0.46
      };

      if (plate.shapeType === 'disc') {
        body.createFixture(pl.Circle((g.radius || 50) / PTM), matOpts);
        return;
      }

      if (plate.shapeType === 'triangle' && g.verts && g.verts.length === 3) {
        var r = g.radius || 64;
        var scale = r / Math.max(18, r - (g.cornerRadius || 13));
        var pts = [
          pl.Vec2((g.verts[0].x * scale * 0.92) / PTM, (g.verts[0].y * scale * 0.92) / PTM),
          pl.Vec2((g.verts[1].x * scale * 0.92) / PTM, (g.verts[1].y * scale * 0.92) / PTM),
          pl.Vec2((g.verts[2].x * scale * 0.92) / PTM, (g.verts[2].y * scale * 0.92) / PTM)
        ];
        body.createFixture(pl.Polygon(pts), matOpts);
        return;
      }

      if (plate.shapeType === 'lshape') {
        var armA = g.armA || 118;
        var armB = g.armB || 108;
        var thick = g.thickness || 42;
        var cmX = g.cmX;
        var cmY = g.cmY;
        var hCx = (armA * 0.5 - cmX) / PTM;
        var hCy = (thick * 0.5 - cmY) / PTM;
        var vCx = (thick * 0.5 - cmX) / PTM;
        var vCy = ((thick + armB) * 0.5 - cmY) / PTM;
        body.createFixture(pl.Box((armA * 0.5) / PTM, (thick * 0.5) / PTM, pl.Vec2(hCx, hCy), 0), matOpts);
        body.createFixture(pl.Box((thick * 0.5) / PTM, ((armB - thick) * 0.5) / PTM, pl.Vec2(vCx, vCy), 0), matOpts);
        return;
      }

      if (plate.shapeType === 'cross') {
        var arm = g.arm || 64;
        var halfW = g.halfW || 20;
        body.createFixture(pl.Box(arm / PTM, halfW / PTM), matOpts);
        body.createFixture(pl.Box(halfW / PTM, arm / PTM), matOpts);
        return;
      }

      // 默认 bar
      var hx = g.hx || 78;
      var hy = g.hy || 21;
      body.createFixture(pl.Box(hx / PTM, hy / PTM), matOpts);
    }

    function addFallingPlate(plate) {
      for (var i = 0; i < bodies.length; i++) {
        if (bodies[i].plate === plate) return;
      }
      var body = world.createDynamicBody({
        position: pl.Vec2(plate.x / PTM, plate.y / PTM),
        angle: plate.angle || 0,
        linearDamping: 0.08,
        angularDamping: 0.12
      });
      attachPlateFixtures(body, plate);
      body.setLinearVelocity(pl.Vec2((plate.vx || 0) / PTM, (plate.vy || 45) / PTM));
      body.setAngularVelocity(plate.omega || 0);
      body.setUserData({ plateId: plate.id });
      bodies.push({ plate: plate, body: body });
    }

    function step(dt, _plates, bottomY, onImpactDrop) {
      simTime += dt;
      accumulator += Math.min(dt, 0.05);
      var sub = 0;
      while (accumulator >= STEP_DT && sub < 4) {
        world.step(STEP_DT, 6, 3);
        accumulator -= STEP_DT;
        sub++;
      }

      var bottomLimit = bottomY || playBottom;
      for (var i = bodies.length - 1; i >= 0; i--) {
        var entry = bodies[i];
        var p = entry.plate;
        var b = entry.body;
        var pos = b.getPosition();

        p.x = pos.x * PTM;
        p.y = pos.y * PTM;
        p.angle = b.getAngle();
        p.fallAge += dt;

        if (!p.dropImpactTriggered && p.y > bottomLimit - 24) {
          p.dropImpactTriggered = true;
          if (onImpactDrop) onImpactDrop(p);
        }

        if (p.fallAge > 2.1) {
          p.fallAlpha = Math.max(0, 1 - (p.fallAge - 2.1) / 0.55);
        }

        if (p.y - p.geom.boundRadius > bottomLimit + 185 || p.fallAge >= 2.65 || p.state === 'gone') {
          world.destroyBody(b);
          bodies.splice(i, 1);
          p.state = 'gone';
        }
      }
    }

    function reset() {
      for (var i = bodies.length - 1; i >= 0; i--) {
        world.destroyBody(bodies[i].body);
      }
      bodies = [];
      accumulator = 0;
      simTime = 0;
      lastSoundAt = -1;
    }

    return {
      engineName: 'planck.js',
      addFallingPlate: addFallingPlate,
      step: step,
      reset: reset,
      getActiveCount: function () {
        return bodies.length;
      }
    };
  }

  /**
   * 轻量内置 2D 刚体碰撞回退器（当未加载外部 planck 时保障碰撞弹跳表现不降级）
   */
  function createFallbackFallingWorld(options) {
    options = options || {};
    var width = options.width || 390;
    var playBottom = options.playBottom || 594;
    var onCollision = typeof options.onCollision === 'function' ? options.onCollision : null;
    var bodies = [];
    var simTime = 0;
    var lastSoundAt = -1;

    function addFallingPlate(plate) {
      for (var i = 0; i < bodies.length; i++) {
        if (bodies[i] === plate) return;
      }
      bodies.push(plate);
    }

    function step(dt, _plates, bottomY, onImpactDrop) {
      simTime += dt;
      var h = Math.min(dt, 0.033);
      var bottomLimit = bottomY || playBottom;

      for (var i = 0; i < bodies.length; i++) {
        var p = bodies[i];
        p.vy += 1280 * h;
        p.x += p.vx * h;
        p.y += p.vy * h;
        p.angle += p.omega * h;
        p.fallAge += h;

        var r = (p.geom ? p.geom.boundRadius : 44) * 0.72;
        if (p.x - r < 18) {
          p.x = 18 + r;
          p.vx = Math.abs(p.vx) * 0.6 + 40;
          p.omega += 1.5;
        } else if (p.x + r > width - 18) {
          p.x = width - 18 - r;
          p.vx = -Math.abs(p.vx) * 0.6 - 40;
          p.omega -= 1.5;
        }
      }

      // 成对刚体弹性碰撞与扭矩偏转
      for (var a = 0; a < bodies.length; a++) {
        for (var b = a + 1; b < bodies.length; b++) {
          var pa = bodies[a];
          var pb = bodies[b];
          var ra = (pa.geom ? pa.geom.boundRadius : 44) * 0.62;
          var rb = (pb.geom ? pb.geom.boundRadius : 44) * 0.62;
          var dx = pb.x - pa.x;
          var dy = pb.y - pa.y;
          var dist2 = dx * dx + dy * dy;
          var minDist = ra + rb;
          if (dist2 > 1e-4 && dist2 < minDist * minDist) {
            var dist = Math.sqrt(dist2);
            var nx = dx / dist;
            var ny = dy / dist;
            var overlap = minDist - dist;
            pa.x -= nx * overlap * 0.5;
            pa.y -= ny * overlap * 0.5;
            pb.x += nx * overlap * 0.5;
            pb.y += ny * overlap * 0.5;

            var rvx = pb.vx - pa.vx;
            var rvy = pb.vy - pa.vy;
            var vn = rvx * nx + rvy * ny;
            if (vn < 0) {
              var imp = -0.72 * vn;
              pa.vx -= imp * nx;
              pa.vy -= imp * ny;
              pb.vx += imp * nx;
              pb.vy += imp * ny;
              pa.omega += (nx * 1.4 - ny * 0.8);
              pb.omega -= (nx * 1.4 - ny * 0.8);

              if (onCollision && imp > 45 && simTime - lastSoundAt > 0.06) {
                lastSoundAt = simTime;
                onCollision((pa.x + pb.x) * 0.5, (pa.y + pb.y) * 0.5, imp / 30);
              }
            }
          }
        }
      }

      for (var k = bodies.length - 1; k >= 0; k--) {
        var pk = bodies[k];
        if (!pk.dropImpactTriggered && pk.y > bottomLimit - 24) {
          pk.dropImpactTriggered = true;
          if (onImpactDrop) onImpactDrop(pk);
        }
        if (pk.fallAge > 2.1) {
          pk.fallAlpha = Math.max(0, 1 - (pk.fallAge - 2.1) / 0.55);
        }
        if (pk.y - (pk.geom ? pk.geom.boundRadius : 50) > bottomLimit + 185 || pk.fallAge >= 2.65 || pk.state === 'gone') {
          pk.state = 'gone';
          bodies.splice(k, 1);
        }
      }
    }

    function reset() {
      bodies = [];
      simTime = 0;
      lastSoundAt = -1;
    }

    return {
      engineName: 'builtin-2d-fallback',
      addFallingPlate: addFallingPlate,
      step: step,
      reset: reset,
      getActiveCount: function () {
        return bodies.length;
      }
    };
  }

  function createFallingWorld(options) {
    var pl = resolvePlanck();
    if (pl) {
      return createPlanckFallingWorld(pl, options);
    }
    return createFallbackFallingWorld(options);
  }

  var exported = {
    createFallingWorld: createFallingWorld,
    hasPlanck: function () {
      return Boolean(resolvePlanck());
    }
  };

  global.LubanFallingPhysics = exported;
  if (typeof module !== 'undefined' && module.exports) {
    module.exports = exported;
  }
})(typeof window !== 'undefined' ? window : globalThis);
