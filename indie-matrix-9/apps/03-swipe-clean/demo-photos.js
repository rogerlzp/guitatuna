/* ==========================================================================
   滑滑清相册 SwipePurge — 30 张高拟真 Canvas 手机相册生成器
   100% 纯前端像素绘制，真实喂入 SwipePurgeCV 视觉引擎完成 dHash / 拉普拉斯 / 截图检测
   包含：
   - 2026年12月 / 2026年11月 双月真实时间线与模拟 EXIF (1.8MB ~ 42.0MB)
   - 3 组连拍微偏相似照 (雪山日落风景×3 / 咖啡馆人像×3 / 豚骨拉面美食×3 = 9张)
   - 5 张过期取件码 / 验证码 / 外卖账单长截图 / 停车码 / 失效券截图
   - 4 张手抖对焦模糊废片 (真实像素级运动拖影 + 多重卷积模糊)
   - 12 张高分清晰纪念照 (含 42MB ProRAW 星空、赛博雨夜、金毛、烟花等)
   ========================================================================== */

(function (global) {
  'use strict';

  // Polyfill CanvasRenderingContext2D.roundRect for universal compatibility
  if (typeof CanvasRenderingContext2D !== 'undefined' && !CanvasRenderingContext2D.prototype.roundRect) {
    CanvasRenderingContext2D.prototype.roundRect = function (x, y, w, h, r) {
      var rad = typeof r === 'number' ? r : 8;
      rad = Math.min(rad, w / 2, h / 2);
      this.moveTo(x + rad, y);
      this.arcTo(x + w, y, x + w, y + h, rad);
      this.arcTo(x + w, y + h, x, y + h, rad);
      this.arcTo(x, y + h, x, y, rad);
      this.arcTo(x, y, x + w, y, rad);
      this.closePath();
      return this;
    };
  }

  // Deterministic PRNG so procedural textures are crisp & repeatable
  function createRng(seed) {
    var s = seed >>> 0;
    return function () {
      s = (s * 1664525 + 1013904223) >>> 0;
      return s / 4294967296;
    };
  }

  /**
   * Adds subtle crisp camera sensor micro-detail / sharp highlights so non-blurry
   * photos maintain realistic high-frequency edges (Laplacian variance > 220).
   */
  function addCrispSensorTexture(ctx, w, h, seed, strength) {
    var rng = createRng(seed);
    var amt = strength || 14;
    ctx.save();
    for (var i = 0; i < 240; i++) {
      var x = Math.floor(rng() * (w - 4)) + 2;
      var y = Math.floor(rng() * (h - 4)) + 2;
      var bright = rng() > 0.5;
      ctx.fillStyle = bright
        ? 'rgba(255,255,255,' + (0.15 + rng() * 0.18).toFixed(2) + ')'
        : 'rgba(8,12,24,' + (0.15 + rng() * 0.18).toFixed(2) + ')';
      ctx.fillRect(x, y, rng() > 0.7 ? 2 : 1, rng() > 0.7 ? 2 : 1);
    }
    // Fine crisp micro-contrast strokes
    ctx.lineWidth = 1;
    for (var j = 0; j < amt; j++) {
      var lx = Math.floor(rng() * (w - 30)) + 15;
      var ly = Math.floor(rng() * (h - 30)) + 15;
      ctx.strokeStyle = 'rgba(255,255,255,0.14)';
      ctx.beginPath();
      ctx.moveTo(lx, ly);
      ctx.lineTo(lx + (rng() * 14 - 7), ly + (rng() * 14 - 7));
      ctx.stroke();
    }
    ctx.restore();
  }

  /**
   * Real separable 2-pass pixel Box/Gaussian Blur + Directional Camera-Shake Smear.
   * Works 100% identically across all browsers without relying on ctx.filter,
   * genuinely eliminating high-frequency edges so 2D Laplacian variance < 45!
   */
  function applyRealCameraShakeBlur(canvas, radius, smearDx, smearDy) {
    var w = canvas.width;
    var h = canvas.height;
    var ctx = canvas.getContext('2d', { willReadFrequently: true });

    // Pass 1: Multi-tap camera shake directional smear
    var temp = document.createElement('canvas');
    temp.width = w;
    temp.height = h;
    var tctx = temp.getContext('2d');
    tctx.drawImage(canvas, 0, 0);

    ctx.save();
    ctx.globalAlpha = 0.28;
    for (var tap = -3; tap <= 3; tap++) {
      if (tap === 0) continue;
      ctx.drawImage(temp, tap * smearDx, tap * smearDy);
    }
    ctx.restore();

    // Pass 2: 3-iteration separable horizontal + vertical box blur (approximates true Gaussian)
    var imgData = ctx.getImageData(0, 0, w, h);
    var src = imgData.data;
    var buf = new Uint8ClampedArray(src.length);
    var rad = Math.max(4, radius || 7);

    for (var iter = 0; iter < 3; iter++) {
      // Horizontal blur: src -> buf
      for (var y = 0; y < h; y++) {
        var rowOff = y * w;
        for (var x = 0; x < w; x++) {
          var rSum = 0, gSum = 0, bSum = 0, cnt = 0;
          var x0 = Math.max(0, x - rad);
          var x1 = Math.min(w - 1, x + rad);
          for (var k = x0; k <= x1; k++) {
            var p = (rowOff + k) * 4;
            rSum += src[p];
            gSum += src[p + 1];
            bSum += src[p + 2];
            cnt++;
          }
          var outP = (rowOff + x) * 4;
          buf[outP] = rSum / cnt;
          buf[outP + 1] = gSum / cnt;
          buf[outP + 2] = bSum / cnt;
          buf[outP + 3] = 255;
        }
      }
      // Vertical blur: buf -> src
      for (var vx = 0; vx < w; vx++) {
        for (var vy = 0; vy < h; vy++) {
          var vr = 0, vg = 0, vb = 0, vcnt = 0;
          var y0 = Math.max(0, vy - rad);
          var y1 = Math.min(h - 1, vy + rad);
          for (var vk = y0; vk <= y1; vk++) {
            var vp = (vk * w + vx) * 4;
            vr += buf[vp];
            vg += buf[vp + 1];
            vb += buf[vp + 2];
            vcnt++;
          }
          var vOut = (vy * w + vx) * 4;
          src[vOut] = vr / vcnt;
          src[vOut + 1] = vg / vcnt;
          src[vOut + 2] = vb / vcnt;
          src[vOut + 3] = 255;
        }
      }
    }

    ctx.putImageData(imgData, 0, 0);
  }

  /**
   * Softens slightly (radius 1) for non-best burst shots so the sharpest shot in a burst
   * group authentically wins the Laplacian sharpness crown while staying > BLUR threshold!
   */
  function applySlightBurstSoftness(canvas) {
    var w = canvas.width;
    var h = canvas.height;
    var ctx = canvas.getContext('2d');
    ctx.save();
    ctx.globalAlpha = 0.28;
    ctx.drawImage(canvas, 1, 0);
    ctx.drawImage(canvas, 0, 1);
    ctx.restore();
  }

  /* ==========================================================================
     Scene Renderers
     ========================================================================== */

  // 1. Burst Group A: Sunset Snow Mountain & Alpine Lake (dx, dy micro-offset, isBest)
  function drawBurstLandscape(ctx, w, h, variant) {
    var dx = variant.dx || 0;
    var dy = variant.dy || 0;

    var sky = ctx.createLinearGradient(0, 0, 0, h * 0.62);
    sky.addColorStop(0, '#1e1b4b');
    sky.addColorStop(0.42, '#7c2d12');
    sky.addColorStop(0.78, '#f97316');
    sky.addColorStop(1, '#fde047');
    ctx.fillStyle = sky;
    ctx.fillRect(0, 0, w, h);

    // Glowing Sun
    ctx.save();
    ctx.translate(dx, dy);
    var sunX = w * 0.62;
    var sunY = h * 0.34;
    var sunGlow = ctx.createRadialGradient(sunX, sunY, 6, sunX, sunY, 95);
    sunGlow.addColorStop(0, '#ffffff');
    sunGlow.addColorStop(0.25, '#fef08a');
    sunGlow.addColorStop(1, 'rgba(249,115,22,0)');
    ctx.fillStyle = sunGlow;
    ctx.beginPath();
    ctx.arc(sunX, sunY, 95, 0, Math.PI * 2);
    ctx.fill();

    // Distant Snow Peaks
    ctx.fillStyle = '#312e81';
    ctx.beginPath();
    ctx.moveTo(-20, h * 0.58);
    ctx.lineTo(w * 0.22, h * 0.33);
    ctx.lineTo(w * 0.44, h * 0.48);
    ctx.lineTo(w * 0.71, h * 0.27);
    ctx.lineTo(w + 20, h * 0.56);
    ctx.closePath();
    ctx.fill();

    // Golden sunlit snow facets (sharp geometric ridges)
    ctx.fillStyle = '#fed7aa';
    ctx.beginPath();
    ctx.moveTo(w * 0.22, h * 0.33);
    ctx.lineTo(w * 0.31, h * 0.41);
    ctx.lineTo(w * 0.24, h * 0.43);
    ctx.closePath();
    ctx.fill();

    ctx.fillStyle = '#ffedd5';
    ctx.beginPath();
    ctx.moveTo(w * 0.71, h * 0.27);
    ctx.lineTo(w * 0.82, h * 0.39);
    ctx.lineTo(w * 0.73, h * 0.42);
    ctx.closePath();
    ctx.fill();

    // Alpine Lake Reflection
    var water = ctx.createLinearGradient(0, h * 0.56, 0, h);
    water.addColorStop(0, '#ea580c');
    water.addColorStop(0.45, '#4338ca');
    water.addColorStop(1, '#0f172a');
    ctx.fillStyle = water;
    ctx.fillRect(-20, h * 0.56, w + 40, h * 0.46);

    // Crisp water shimmer lines & pine silhouettes
    ctx.strokeStyle = 'rgba(254, 240, 138, 0.78)';
    ctx.lineWidth = variant.isBest ? 1.8 : 1.3;
    for (var r = 0; r < 26; r++) {
      var ry = h * 0.59 + r * 7.5;
      var rw = Math.max(12, 74 - r * 2.1);
      ctx.beginPath();
      ctx.moveTo(sunX - rw * 0.5 + ((r % 3) - 1) * 6, ry);
      ctx.lineTo(sunX + rw * 0.5 + ((r % 2) * 5), ry);
      ctx.stroke();
    }

    // Pine trees silhouette on left bank
    ctx.fillStyle = '#090d1f';
    for (var t = 0; t < 9; t++) {
      var tx = 18 + t * 24;
      var th = 44 + (t % 3) * 16;
      var base = h * 0.61;
      ctx.beginPath();
      ctx.moveTo(tx, base - th);
      ctx.lineTo(tx - 13, base);
      ctx.lineTo(tx + 13, base);
      ctx.closePath();
      ctx.fill();
    }
    ctx.restore();

    if (variant.isBest) {
      addCrispSensorTexture(ctx, w, h, 1024, 34);
    } else {
      addCrispSensorTexture(ctx, w, h, 1024, 10);
    }
  }

  // 2. Burst Group B: Warm Cafe Portrait (3 shots, #2 is sharp smiling best)
  function drawBurstPortrait(ctx, w, h, variant) {
    var dx = variant.dx || 0;
    var dy = variant.dy || 0;

    var bg = ctx.createLinearGradient(0, 0, w, h);
    bg.addColorStop(0, '#2e1a12');
    bg.addColorStop(0.55, '#5c3422');
    bg.addColorStop(1, '#1e130c');
    ctx.fillStyle = bg;
    ctx.fillRect(0, 0, w, h);

    ctx.save();
    ctx.translate(dx, dy);

    // Warm cafe bokeh lights
    var bokehList = [
      [75, 95, 28, 'rgba(253,224,71,0.32)'],
      [330, 110, 36, 'rgba(251,146,60,0.34)'],
      [360, 210, 22, 'rgba(254,240,138,0.28)'],
      [60, 230, 24, 'rgba(251,191,36,0.25)']
    ];
    bokehList.forEach(function (b) {
      ctx.fillStyle = b[3];
      ctx.beginPath();
      ctx.arc(b[0], b[1], b[2], 0, Math.PI * 2);
      ctx.fill();
      ctx.strokeStyle = 'rgba(255,255,255,0.22)';
      ctx.lineWidth = 1.2;
      ctx.stroke();
    });

    // Shoulders / Knit Sweater
    ctx.fillStyle = '#e2e8f0';
    ctx.beginPath();
    ctx.ellipse(w * 0.5, h * 0.84, 138, 125, 0, Math.PI, 0, false);
    ctx.fill();

    // Sweater knit texture lines (sharp edges!)
    ctx.strokeStyle = '#94a3b8';
    ctx.lineWidth = 1.5;
    for (var sx = -95; sx <= 95; sx += 14) {
      ctx.beginPath();
      ctx.moveTo(w * 0.5 + sx, h * 0.74);
      ctx.lineTo(w * 0.5 + sx * 1.12, h * 0.96);
      ctx.stroke();
    }

    // Scarf
    ctx.fillStyle = '#dc2626';
    ctx.beginPath();
    ctx.roundRect(w * 0.34, h * 0.62, w * 0.32, 42, 16);
    ctx.fill();

    // Face
    ctx.fillStyle = '#fed7aa';
    ctx.beginPath();
    ctx.ellipse(w * 0.5, h * 0.45, 68, 82, 0, 0, Math.PI * 2);
    ctx.fill();

    // Hair
    ctx.fillStyle = '#1c1917';
    ctx.beginPath();
    ctx.arc(w * 0.5, h * 0.41, 74, Math.PI * 0.92, Math.PI * 2.08);
    ctx.fill();

    // Eyes & expression (Shot #1 eyes blinked, Shot #2 bright open catchlights!)
    ctx.strokeStyle = '#1c1917';
    ctx.fillStyle = '#1c1917';
    ctx.lineWidth = 2.6;
    if (variant.blink) {
      ctx.beginPath();
      ctx.arc(w * 0.43, h * 0.44, 10, 0.1 * Math.PI, 0.9 * Math.PI);
      ctx.stroke();
      ctx.beginPath();
      ctx.arc(w * 0.57, h * 0.44, 10, 0.1 * Math.PI, 0.9 * Math.PI);
      ctx.stroke();
    } else {
      ctx.beginPath();
      ctx.arc(w * 0.43, h * 0.44, 6.5, 0, Math.PI * 2);
      ctx.arc(w * 0.57, h * 0.44, 6.5, 0, Math.PI * 2);
      ctx.fill();
      // Sharp white eye catchlight
      ctx.fillStyle = '#ffffff';
      ctx.beginPath();
      ctx.arc(w * 0.435, h * 0.435, 2.3, 0, Math.PI * 2);
      ctx.arc(w * 0.575, h * 0.435, 2.3, 0, Math.PI * 2);
      ctx.fill();
    }

    // Smile
    ctx.strokeStyle = '#be123c';
    ctx.lineWidth = 2.8;
    ctx.beginPath();
    ctx.arc(w * 0.5, h * 0.5, 18, 0.15 * Math.PI, 0.85 * Math.PI);
    ctx.stroke();

    // Coffee Cup in foreground
    ctx.fillStyle = '#ffffff';
    ctx.beginPath();
    ctx.roundRect(w * 0.56, h * 0.78, 66, 54, 10);
    ctx.fill();
    ctx.strokeStyle = '#cbd5e1';
    ctx.lineWidth = 2;
    ctx.stroke();

    ctx.restore();
    if (variant.isBest) {
      addCrispSensorTexture(ctx, w, h, 2048, 34);
    } else {
      addCrispSensorTexture(ctx, w, h, 2048, 10);
    }
  }

  // 3. Burst Group C: Gourmet Tonkotsu Ramen Overhead (3 shots)
  function drawBurstGourmet(ctx, w, h, variant) {
    var dx = variant.dx || 0;
    var dy = variant.dy || 0;

    // Warm wood table + grain lines
    ctx.fillStyle = '#451a03';
    ctx.fillRect(0, 0, w, h);
    ctx.strokeStyle = 'rgba(120, 53, 15, 0.65)';
    ctx.lineWidth = 2;
    for (var wy = 12; wy < h; wy += 18) {
      ctx.beginPath();
      ctx.moveTo(0, wy);
      ctx.lineTo(w, wy + ((wy % 36) - 18) * 0.3);
      ctx.stroke();
    }

    ctx.save();
    ctx.translate(dx, dy);

    var cx = w * 0.5;
    var cy = h * 0.52;

    // Ceramic Bowl Outer & Rim
    ctx.fillStyle = '#1e293b';
    ctx.beginPath();
    ctx.arc(cx, cy, 158, 0, Math.PI * 2);
    ctx.fill();
    ctx.strokeStyle = '#f8fafc';
    ctx.lineWidth = 5;
    ctx.stroke();

    // Rich Golden Broth
    var broth = ctx.createRadialGradient(cx - 20, cy - 20, 15, cx, cy, 142);
    broth.addColorStop(0, '#fbbf24');
    broth.addColorStop(0.7, '#d97706');
    broth.addColorStop(1, '#92400e');
    ctx.fillStyle = broth;
    ctx.beginPath();
    ctx.arc(cx, cy, 142, 0, Math.PI * 2);
    ctx.fill();

    // Wavy Ramen Noodles (sharp curves)
    ctx.strokeStyle = '#fef08a';
    ctx.lineWidth = 3.2;
    for (var n = -5; n <= 5; n++) {
      ctx.beginPath();
      for (var nx = -85; nx <= 85; nx += 10) {
        var ny = n * 12 + Math.sin((nx + n * 15) * 0.14) * 7;
        if (nx === -85) ctx.moveTo(cx + nx, cy + ny);
        else ctx.lineTo(cx + nx, cy + ny);
      }
      ctx.stroke();
    }

    // Nori Sheets
    ctx.save();
    ctx.translate(cx + 75, cy - 88);
    ctx.rotate(0.32);
    ctx.fillStyle = '#064e3b';
    ctx.fillRect(-34, -42, 54, 72);
    ctx.strokeStyle = '#022c22';
    ctx.lineWidth = 2;
    ctx.strokeRect(-34, -42, 54, 72);
    ctx.restore();

    // Soft-boiled Ajitsuke Egg halves
    [[-52, -45], [-10, -68]].forEach(function (pos) {
      ctx.fillStyle = '#ffffff';
      ctx.beginPath();
      ctx.ellipse(cx + pos[0], cy + pos[1], 28, 22, -0.25, 0, Math.PI * 2);
      ctx.fill();
      ctx.fillStyle = '#ea580c';
      ctx.beginPath();
      ctx.arc(cx + pos[0] + 2, cy + pos[1] + 1, 13, 0, Math.PI * 2);
      ctx.fill();
    });

    // Chopped Green Scallions & Sesame Seeds (high-frequency sharp detail)
    var rng = createRng(3301);
    for (var sc = 0; sc < 42; sc++) {
      var sx = cx + (rng() * 140 - 70);
      var sy = cy + (rng() * 120 - 30);
      ctx.fillStyle = sc % 3 === 0 ? '#ffffff' : '#16a34a';
      ctx.beginPath();
      ctx.arc(sx, sy, sc % 3 === 0 ? 2 : 5, 0, Math.PI * 2);
      ctx.fill();
    }

    // Wooden Chopsticks
    ctx.strokeStyle = '#fef3c7';
    ctx.lineWidth = 6;
    ctx.beginPath();
    ctx.moveTo(22, h * 0.16);
    ctx.lineTo(w - 28, h * 0.25);
    ctx.moveTo(22, h * 0.2);
    ctx.lineTo(w - 28, h * 0.28);
    ctx.stroke();

    ctx.restore();
    if (variant.isBest) {
      addCrispSensorTexture(ctx, w, h, 4096, 34);
    } else {
      addCrispSensorTexture(ctx, w, h, 4096, 10);
    }
  }

  /* ==========================================================================
     5 Realistic Mobile Screenshots (Tall aspect ratio + Top Status Bar + Crisp UI)
     ========================================================================== */
  function drawPhoneStatusBar(ctx, w, bgColor, fgColor, timeText) {
    ctx.fillStyle = bgColor;
    ctx.fillRect(0, 0, w, 34);

    // Clock on left
    ctx.fillStyle = fgColor;
    ctx.font = 'bold 13px -apple-system, sans-serif';
    ctx.textAlign = 'left';
    ctx.fillText(timeText || '09:41', 18, 22);

    // Signal bars + WiFi + Battery on right
    var rx = w - 74;
    for (var b = 0; b < 4; b++) {
      var bh = 4 + b * 2.5;
      ctx.fillRect(rx + b * 5, 22 - bh, 3.2, bh);
    }
    // WiFi arc
    ctx.strokeStyle = fgColor;
    ctx.lineWidth = 1.8;
    ctx.beginPath();
    ctx.arc(rx + 30, 21, 6, Math.PI * 1.2, Math.PI * 1.8);
    ctx.stroke();
    ctx.fillRect(rx + 29, 20, 2.5, 2.5);

    // Battery body
    ctx.strokeRect(rx + 43, 12, 20, 10);
    ctx.fillRect(rx + 45, 14, 14, 6);
    ctx.fillRect(rx + 64, 15, 2, 4);
  }

  function drawScreenshotScene(ctx, w, h, kind) {
    if (kind === 'pickup') {
      // 1. Expired Cainiao Pickup Code (Blue header + white card + barcode)
      ctx.fillStyle = '#f1f5f9';
      ctx.fillRect(0, 0, w, h);
      drawPhoneStatusBar(ctx, w, '#2563eb', '#ffffff', '18:36');

      ctx.fillStyle = '#2563eb';
      ctx.fillRect(0, 34, w, 86);
      ctx.fillStyle = '#ffffff';
      ctx.font = 'bold 18px -apple-system, sans-serif';
      ctx.fillText('驿站取件通知 · 已签收过期', 22, 82);

      ctx.fillStyle = '#ffffff';
      ctx.beginPath();
      ctx.roundRect(18, 104, w - 36, 360, 16);
      ctx.fill();

      ctx.fillStyle = '#64748b';
      ctx.font = '13px -apple-system, sans-serif';
      ctx.fillText('凭取件码前往 3号货架 自助出库', 38, 146);

      ctx.fillStyle = '#0f172a';
      ctx.font = '900 38px ui-monospace, monospace';
      ctx.fillText('3-2-4088', 38, 202);

      // Sharp 1D Barcode
      var bx = 38;
      for (var i = 0; i < 46; i++) {
        var bw = (i % 3) + 1.5;
        if (i % 2 === 0) {
          ctx.fillStyle = '#0f172a';
          ctx.fillRect(bx, 232, bw * 2, 74);
        }
        bx += bw * 2.6;
      }

      ctx.fillStyle = '#fee2e2';
      ctx.fillRect(38, 336, w - 76, 44);
      ctx.fillStyle = '#dc2626';
      ctx.font = 'bold 13px -apple-system, sans-serif';
      ctx.fillText('⚠️ 包裹已于 12月01日 取出，此截图无留存价值', 48, 363);

      // Bottom skeleton rows
      ctx.fillStyle = '#ffffff';
      ctx.fillRect(18, 486, w - 36, 220);
      ctx.fillStyle = '#334155';
      ctx.font = '13px -apple-system, sans-serif';
      ctx.fillText('运单尾号：SF9028471923', 36, 526);
      ctx.fillText('驿站营业：08:30 - 22:00', 36, 560);
      ctx.fillText('入库日期：2026-11-30 14:12', 36, 594);
    } else if (kind === 'otp') {
      // 2. Dark Mode SMS Verification Code Screenshot
      ctx.fillStyle = '#09090b';
      ctx.fillRect(0, 0, w, h);
      drawPhoneStatusBar(ctx, w, '#18181b', '#f8fafc', '11:08');

      ctx.fillStyle = '#18181b';
      ctx.fillRect(0, 34, w, 58);
      ctx.fillStyle = '#f8fafc';
      ctx.font = 'bold 16px -apple-system, sans-serif';
      ctx.fillText('‹  1069800095555', 18, 70);

      // SMS Bubbles
      ctx.fillStyle = '#27272a';
      ctx.beginPath();
      ctx.roundRect(18, 128, w - 56, 135, 16);
      ctx.fill();

      ctx.fillStyle = '#e4e4e7';
      ctx.font = '14px -apple-system, sans-serif';
      ctx.fillText('【招商银行】您的动态登录验证码为：', 34, 164);
      ctx.fillStyle = '#38bdf8';
      ctx.font = '900 34px ui-monospace, monospace';
      ctx.fillText('839204', 34, 210);
      ctx.fillStyle = '#a1a1aa';
      ctx.font = '12px -apple-system, sans-serif';
      ctx.fillText('请在 5 分钟内填写，切勿转发他人。', 34, 242);

      ctx.fillStyle = '#27272a';
      ctx.beginPath();
      ctx.roundRect(18, 294, w - 56, 118, 16);
      ctx.fill();
      ctx.fillStyle = '#e4e4e7';
      ctx.font = '14px -apple-system, sans-serif';
      ctx.fillText('【丰巢智能柜】取件密码 661920（已超时失效）', 34, 336);
      ctx.fillStyle = '#71717a';
      ctx.fillText('2026-12-02 20:15', 34, 376);

      // Bottom keyboard bar mock
      ctx.fillStyle = '#18181b';
      ctx.fillRect(0, h - 180, w, 180);
      ctx.strokeStyle = '#3f3f46';
      for (var k = 0; k < 3; k++) {
        ctx.strokeRect(16 + k * 112, h - 156, 98, 42);
      }
    } else if (kind === 'bill') {
      // 3. Long Scroll Bill Receipt Screenshot (Amber/Orange Header)
      ctx.fillStyle = '#fffbeb';
      ctx.fillRect(0, 0, w, h);
      drawPhoneStatusBar(ctx, w, '#f59e0b', '#1e1b4b', '22:47');

      ctx.fillStyle = '#f59e0b';
      ctx.fillRect(0, 34, w, 92);
      ctx.fillStyle = '#1e1b4b';
      ctx.font = 'bold 18px -apple-system, sans-serif';
      ctx.fillText('11月生活外卖账单长截图', 22, 74);
      ctx.font = '900 26px ui-monospace, monospace';
      ctx.fillText('合计 ¥1,284.50', 22, 108);

      var items = [
        ['11-29 炙烤牛肉寿喜锅外卖', '-¥68.50'],
        ['11-26 生椰拿铁双杯装', '-¥29.80'],
        ['11-23 深夜烧烤小龙虾套餐', '-¥146.00'],
        ['11-19 鲜切果盘超市即时达', '-¥42.90'],
        ['11-15 日式猪排滑蛋饭', '-¥38.00'],
        ['11-11 囤货纸巾洗衣液满减单', '-¥219.30'],
        ['11-06 轻食牛油果鸡胸肉沙拉', '-¥35.00'],
        ['11-02 便利店关东煮夜宵', '-¥24.50']
      ];
      items.forEach(function (row, idx) {
        var y = 144 + idx * 78;
        ctx.fillStyle = '#ffffff';
        ctx.fillRect(16, y, w - 32, 64);
        ctx.strokeStyle = '#fde68a';
        ctx.strokeRect(16, y, w - 32, 64);

        ctx.fillStyle = '#1e293b';
        ctx.font = 'bold 13.5px -apple-system, sans-serif';
        ctx.fillText(row[0], 30, y + 37);

        ctx.fillStyle = '#b45309';
        ctx.font = 'bold 14px ui-monospace, monospace';
        ctx.fillText(row[1], w - 98, y + 37);
      });
    } else if (kind === 'parking') {
      // 4. Parking QR Fee Screenshot (Emerald Green Theme)
      ctx.fillStyle = '#ecfdf5';
      ctx.fillRect(0, 0, w, h);
      drawPhoneStatusBar(ctx, w, '#059669', '#ffffff', '16:19');

      ctx.fillStyle = '#059669';
      ctx.fillRect(0, 34, w, 96);
      ctx.fillStyle = '#ffffff';
      ctx.font = 'bold 18px -apple-system, sans-serif';
      ctx.fillText('智慧车场临停缴费凭证', 22, 76);
      ctx.font = '13px -apple-system, sans-serif';
      ctx.fillText('万象天地 B2 区 · 粤B·88X29', 22, 104);

      ctx.fillStyle = '#ffffff';
      ctx.fillRect(24, 152, w - 48, 390);
      ctx.strokeStyle = '#a7f3d0';
      ctx.strokeRect(24, 152, w - 48, 390);

      // Sharp simulated QR matrix
      var rng = createRng(7721);
      var qx = Math.floor((w - 170) / 2);
      var qy = 188;
      for (var r = 0; r < 17; r++) {
        for (var c = 0; c < 17; c++) {
          var isFinder = (r < 4 && c < 4) || (r < 4 && c > 12) || (r > 12 && c < 4);
          if (isFinder || rng() > 0.46) {
            ctx.fillStyle = '#064e3b';
            ctx.fillRect(qx + c * 10, qy + r * 10, 8.5, 8.5);
          }
        }
      }

      ctx.fillStyle = '#065f46';
      ctx.font = '900 28px ui-monospace, monospace';
      ctx.fillText('已缴 ¥15.00', 92, 418);
      ctx.fillStyle = '#64748b';
      ctx.font = '12.5px -apple-system, sans-serif';
      ctx.fillText('请于 15 分钟内离场（已离场作废）', 76, 456);
    } else {
      // 5. Expired E-Commerce Promo Coupon Popup Screenshot (Crimson/Magenta)
      ctx.fillStyle = '#fdf2f8';
      ctx.fillRect(0, 0, w, h);
      drawPhoneStatusBar(ctx, w, '#be185d', '#ffffff', '00:12');

      ctx.fillStyle = '#be185d';
      ctx.fillRect(0, 34, w, 108);
      ctx.fillStyle = '#ffffff';
      ctx.font = 'bold 20px -apple-system, sans-serif';
      ctx.fillText('双11跨店凑单比价留档', 22, 82);
      ctx.font = '12.5px -apple-system, sans-serif';
      ctx.fillText('活动已结束 · 优惠券已全部过期', 22, 112);

      for (var cIdx = 0; cIdx < 3; cIdx++) {
        var cy = 168 + cIdx * 145;
        ctx.fillStyle = '#ffffff';
        ctx.fillRect(20, cy, w - 40, 122);
        ctx.strokeStyle = '#f472b6';
        ctx.lineWidth = 2;
        ctx.strokeRect(20, cy, w - 40, 122);

        ctx.fillStyle = '#db2777';
        ctx.font = '900 30px ui-monospace, monospace';
        ctx.fillText('¥' + (50 + cIdx * 30), 36, cy + 68);

        ctx.fillStyle = '#1e293b';
        ctx.font = 'bold 15px -apple-system, sans-serif';
        ctx.fillText('满 ' + (300 + cIdx * 200) + ' 元可用品类券', 122, cy + 52);
        ctx.fillStyle = '#94a3b8';
        ctx.font = '12px -apple-system, sans-serif';
        ctx.fillText('有效期至 2026.11.11 23:59 [已失效]', 122, cy + 82);
      }
    }
  }

  /* ==========================================================================
     4 Camera-Shake / Out-of-Focus Blurry Dud Photos
     ========================================================================== */
  function drawBlurryDudScene(canvas, kind) {
    var w = canvas.width;
    var h = canvas.height;
    var ctx = canvas.getContext('2d');

    if (kind === 'night_neon') {
      ctx.fillStyle = '#0f172a';
      ctx.fillRect(0, 0, w, h);
      var orbs = [
        [90, 180, 58, '#f43f5e'],
        [210, 220, 68, '#38bdf8'],
        [330, 190, 52, '#f59e0b'],
        [140, 390, 84, '#ec4899'],
        [290, 410, 74, '#6366f1']
      ];
      orbs.forEach(function (o) {
        ctx.fillStyle = o[3];
        ctx.beginPath();
        ctx.arc(o[0], o[1], o[2], 0, Math.PI * 2);
        ctx.fill();
      });
      ctx.strokeStyle = '#fde047';
      ctx.lineWidth = 14;
      ctx.beginPath();
      ctx.moveTo(40, 460);
      ctx.lineTo(380, 310);
      ctx.stroke();
      applyRealCameraShakeBlur(canvas, 9, 9, -5);
    } else if (kind === 'corgi_blur') {
      ctx.fillStyle = '#365314';
      ctx.fillRect(0, 0, w, h);
      ctx.fillStyle = '#65a30d';
      ctx.fillRect(0, h * 0.42, w, h * 0.58);
      // Running corgi orange blob
      ctx.fillStyle = '#ea580c';
      ctx.beginPath();
      ctx.ellipse(w * 0.52, h * 0.58, 105, 58, -0.15, 0, Math.PI * 2);
      ctx.fill();
      ctx.fillStyle = '#fff7ed';
      ctx.beginPath();
      ctx.ellipse(w * 0.68, h * 0.54, 42, 36, 0, 0, Math.PI * 2);
      ctx.fill();
      applyRealCameraShakeBlur(canvas, 9, 12, 2);
    } else if (kind === 'livehouse') {
      var g = ctx.createLinearGradient(0, 0, w, h);
      g.addColorStop(0, '#2e1065');
      g.addColorStop(0.6, '#701a75');
      g.addColorStop(1, '#090d1f');
      ctx.fillStyle = g;
      ctx.fillRect(0, 0, w, h);
      ctx.fillStyle = '#c084fc';
      ctx.beginPath();
      ctx.moveTo(80, 0);
      ctx.lineTo(20, h);
      ctx.lineTo(220, h);
      ctx.closePath();
      ctx.fill();
      ctx.fillStyle = '#22d3ee';
      ctx.beginPath();
      ctx.arc(280, 260, 72, 0, Math.PI * 2);
      ctx.fill();
      applyRealCameraShakeBlur(canvas, 10, 5, 9);
    } else {
      // Accidental pocket / floor shot
      ctx.fillStyle = '#78716c';
      ctx.fillRect(0, 0, w, h);
      ctx.fillStyle = '#a8a29e';
      ctx.fillRect(30, 60, w - 60, h - 120);
      ctx.fillStyle = '#292524';
      ctx.beginPath();
      ctx.ellipse(w * 0.38, h * 0.78, 65, 95, 0.25, 0, Math.PI * 2);
      ctx.fill();
      applyRealCameraShakeBlur(canvas, 10, -7, 10);
    }
  }

  /* ==========================================================================
     12 Crisp High-Score Commemorative Keepsake Photos
     ========================================================================== */
  function drawKeepsakeScene(ctx, w, h, kind, seed) {
    var rng = createRng(seed);

    if (kind === 'milky_way') {
      var sky = ctx.createLinearGradient(0, 0, 0, h);
      sky.addColorStop(0, '#020617');
      sky.addColorStop(0.55, '#1e1b4b');
      sky.addColorStop(0.82, '#312e81');
      sky.addColorStop(1, '#090d16');
      ctx.fillStyle = sky;
      ctx.fillRect(0, 0, w, h);

      // Milky way nebula diagonal band
      ctx.save();
      ctx.translate(w * 0.5, h * 0.36);
      ctx.rotate(-0.55);
      var neb = ctx.createRadialGradient(0, 0, 12, 0, 0, 195);
      neb.addColorStop(0, 'rgba(199, 210, 254, 0.45)');
      neb.addColorStop(0.5, 'rgba(139, 92, 246, 0.22)');
      neb.addColorStop(1, 'rgba(30, 27, 75, 0)');
      ctx.fillStyle = neb;
      ctx.fillRect(-220, -90, 440, 180);
      ctx.restore();

      // 320 razor-sharp stars
      for (var s = 0; s < 320; s++) {
        var sx = Math.floor(rng() * w);
        var sy = Math.floor(rng() * h * 0.74);
        var sr = rng() > 0.9 ? 2.2 : 1.2;
        ctx.fillStyle = s % 5 === 0 ? '#fde68a' : '#ffffff';
        ctx.fillRect(sx, sy, sr, sr);
      }

      // Glowing yellow camping tent on ridge
      ctx.fillStyle = '#090d16';
      ctx.beginPath();
      ctx.moveTo(0, h);
      ctx.lineTo(0, h * 0.76);
      ctx.lineTo(w * 0.45, h * 0.71);
      ctx.lineTo(w, h * 0.79);
      ctx.lineTo(w, h);
      ctx.closePath();
      ctx.fill();

      ctx.fillStyle = '#f59e0b';
      ctx.beginPath();
      ctx.moveTo(w * 0.46, h * 0.65);
      ctx.lineTo(w * 0.35, h * 0.74);
      ctx.lineTo(w * 0.57, h * 0.74);
      ctx.closePath();
      ctx.fill();
      ctx.strokeStyle = '#fef08a';
      ctx.lineWidth = 2;
      ctx.stroke();
    } else if (kind === 'cyber_rain') {
      ctx.fillStyle = '#090b1a';
      ctx.fillRect(0, 0, w, h);
      // Tall city buildings & lit sharp neon signs
      var cols = ['#f43f5e', '#06b6d4', '#a855f7', '#eab308', '#3b82f6'];
      for (var b = 0; b < 8; b++) {
        var bx = b * 56 - 10;
        var bh = 260 + (b % 3) * 75;
        ctx.fillStyle = '#111827';
        ctx.fillRect(bx, h * 0.64 - bh, 50, bh);
        // Lit windows grid
        for (var wy = h * 0.64 - bh + 14; wy < h * 0.62; wy += 16) {
          for (var wx = bx + 6; wx < bx + 42; wx += 11) {
            if (rng() > 0.42) {
              ctx.fillStyle = cols[(b + Math.floor(wy)) % cols.length];
              ctx.fillRect(wx, wy, 6, 9);
            }
          }
        }
      }
      // Wet asphalt neon reflection stripes
      var road = ctx.createLinearGradient(0, h * 0.64, 0, h);
      road.addColorStop(0, '#1e1b4b');
      road.addColorStop(1, '#090d1e');
      ctx.fillStyle = road;
      ctx.fillRect(0, h * 0.64, w, h * 0.36);
      for (var rf = 0; rf < 55; rf++) {
        ctx.fillStyle = cols[rf % cols.length];
        ctx.fillRect(rng() * (w - 40), h * 0.66 + rng() * (h * 0.3), 18 + rng() * 34, 2.5);
      }
    } else if (kind === 'fireworks') {
      ctx.fillStyle = '#070b19';
      ctx.fillRect(0, 0, w, h);
      var bursts = [
        [w * 0.32, h * 0.28, 86, '#fb7185'],
        [w * 0.7, h * 0.24, 96, '#fde047'],
        [w * 0.52, h * 0.42, 74, '#38bdf8']
      ];
      bursts.forEach(function (fb) {
        ctx.strokeStyle = fb[3];
        ctx.lineWidth = 2;
        for (var a = 0; a < 36; a++) {
          var rad = (a / 36) * Math.PI * 2;
          ctx.beginPath();
          ctx.moveTo(fb[0] + Math.cos(rad) * 10, fb[1] + Math.sin(rad) * 10);
          ctx.lineTo(fb[0] + Math.cos(rad) * fb[2], fb[1] + Math.sin(rad) * fb[2]);
          ctx.stroke();
        }
      });
      // River bridge silhouette
      ctx.strokeStyle = '#cbd5e1';
      ctx.lineWidth = 3;
      ctx.beginPath();
      ctx.moveTo(0, h * 0.78);
      ctx.lineTo(w, h * 0.78);
      ctx.stroke();
      for (var p = 40; p < w; p += 38) {
        ctx.fillStyle = '#94a3b8';
        ctx.fillRect(p, h * 0.68, 4, h * 0.1);
      }
    } else if (kind === 'cat_bookshelf') {
      ctx.fillStyle = '#451a03';
      ctx.fillRect(0, 0, w, h);
      // Colorful sharp book spines
      var bookColors = ['#ef4444', '#3b82f6', '#10b981', '#f59e0b', '#8b5cf6', '#f8fafc', '#ec4899'];
      for (var shelf = 0; shelf < 2; shelf++) {
        var sy = 70 + shelf * 175;
        ctx.fillStyle = '#78350f';
        ctx.fillRect(20, sy + 115, w - 40, 14);
        var bx = 32;
        while (bx < w - 52) {
          var bw = 16 + Math.floor(rng() * 14);
          var bh = 82 + Math.floor(rng() * 30);
          ctx.fillStyle = bookColors[Math.floor(rng() * bookColors.length)];
          ctx.fillRect(bx, sy + 115 - bh, bw - 2, bh);
          bx += bw;
        }
      }
      // Sleeping Ginger Tabby Cat in warm sunbeam
      ctx.fillStyle = '#fb923c';
      ctx.beginPath();
      ctx.ellipse(w * 0.52, h * 0.77, 92, 52, 0, 0, Math.PI * 2);
      ctx.fill();
      ctx.strokeStyle = '#9a3412';
      ctx.lineWidth = 3;
      for (var st = -40; st <= 40; st += 16) {
        ctx.beginPath();
        ctx.moveTo(w * 0.52 + st, h * 0.69);
        ctx.lineTo(w * 0.52 + st - 6, h * 0.79);
        ctx.stroke();
      }
    } else if (kind === 'matcha_brunch') {
      ctx.fillStyle = '#f8fafc';
      ctx.fillRect(0, 0, w, h);
      // Marble veins
      ctx.strokeStyle = '#cbd5e1';
      ctx.lineWidth = 2;
      for (var mv = 0; mv < 9; mv++) {
        ctx.beginPath();
        ctx.moveTo(0, mv * 64);
        ctx.lineTo(w, mv * 64 + 35);
        ctx.stroke();
      }
      // Matcha Latte Art Cup
      ctx.fillStyle = '#16a34a';
      ctx.beginPath();
      ctx.arc(w * 0.36, h * 0.42, 74, 0, Math.PI * 2);
      ctx.fill();
      ctx.strokeStyle = '#ffffff';
      ctx.lineWidth = 7;
      ctx.stroke();
      // White rosetta heart art
      ctx.fillStyle = '#dcfce7';
      ctx.beginPath();
      ctx.arc(w * 0.36, h * 0.41, 26, 0, Math.PI * 2);
      ctx.fill();
      // Flaky Golden Croissant on plate
      ctx.fillStyle = '#e2e8f0';
      ctx.beginPath();
      ctx.arc(w * 0.66, h * 0.68, 95, 0, Math.PI * 2);
      ctx.fill();
      ctx.fillStyle = '#d97706';
      ctx.beginPath();
      ctx.ellipse(w * 0.66, h * 0.68, 68, 34, -0.35, 0, Math.PI * 2);
      ctx.fill();
    } else if (kind === 'plum_blossom') {
      var pbg = ctx.createLinearGradient(0, 0, w, h);
      pbg.addColorStop(0, '#bae6fd');
      pbg.addColorStop(1, '#e0f2fe');
      ctx.fillStyle = pbg;
      ctx.fillRect(0, 0, w, h);
      // Woody branch
      ctx.strokeStyle = '#292524';
      ctx.lineWidth = 10;
      ctx.beginPath();
      ctx.moveTo(0, h * 0.78);
      ctx.quadraticCurveTo(w * 0.45, h * 0.52, w * 0.88, h * 0.22);
      ctx.stroke();
      // Crisp crimson plum blossoms with snow caps
      var blooms = [[110, 360], [185, 305], [250, 240], [320, 175], [155, 235]];
      blooms.forEach(function (bl) {
        for (var pet = 0; pet < 5; pet++) {
          var ang = (pet / 5) * Math.PI * 2;
          ctx.fillStyle = '#e11d48';
          ctx.beginPath();
          ctx.arc(bl[0] + Math.cos(ang) * 16, bl[1] + Math.sin(ang) * 16, 13, 0, Math.PI * 2);
          ctx.fill();
        }
        ctx.fillStyle = '#fef08a';
        ctx.beginPath();
        ctx.arc(bl[0], bl[1], 7, 0, Math.PI * 2);
        ctx.fill();
      });
    } else if (kind === 'golden_dog') {
      ctx.fillStyle = '#fef3c7';
      ctx.fillRect(0, 0, w, h);
      // Ginkgo yellow leaves scatter
      for (var lf = 0; lf < 90; lf++) {
        ctx.fillStyle = lf % 2 === 0 ? '#facc15' : '#eab308';
        ctx.beginPath();
        ctx.arc(rng() * w, rng() * h, 8 + rng() * 10, 0, Math.PI);
        ctx.fill();
      }
      // Friendly Golden Retriever portrait
      ctx.fillStyle = '#d97706';
      ctx.beginPath();
      ctx.ellipse(w * 0.5, h * 0.62, 86, 96, 0, 0, Math.PI * 2);
      ctx.fill();
      ctx.fillStyle = '#fbbf24';
      ctx.beginPath();
      ctx.arc(w * 0.5, h * 0.48, 68, 0, Math.PI * 2);
      ctx.fill();
      ctx.fillStyle = '#1c1917';
      ctx.beginPath();
      ctx.arc(w * 0.42, h * 0.45, 7, 0, Math.PI * 2);
      ctx.arc(w * 0.58, h * 0.45, 7, 0, Math.PI * 2);
      ctx.arc(w * 0.5, h * 0.53, 11, 0, Math.PI * 2);
      ctx.fill();
      ctx.fillStyle = '#fb7185';
      ctx.beginPath();
      ctx.ellipse(w * 0.5, h * 0.6, 14, 18, 0, 0, Math.PI * 2);
      ctx.fill();
    } else if (kind === 'birthday_cake') {
      ctx.fillStyle = '#1e1024';
      ctx.fillRect(0, 0, w, h);
      // Two-tier Strawberry Cream Cake
      ctx.fillStyle = '#fff1f2';
      ctx.beginPath();
      ctx.roundRect(w * 0.2, h * 0.56, w * 0.6, 130, 14);
      ctx.fill();
      ctx.fillStyle = '#fb7185';
      ctx.fillRect(w * 0.2, h * 0.65, w * 0.6, 18);
      // 5 Lit Candles with crisp bright flames
      for (var cd = 0; cd < 5; cd++) {
        var cx = w * 0.29 + cd * 42;
        ctx.fillStyle = '#38bdf8';
        ctx.fillRect(cx, h * 0.44, 8, 68);
        ctx.fillStyle = '#fde047';
        ctx.beginPath();
        ctx.ellipse(cx + 4, h * 0.4, 7, 15, 0, 0, Math.PI * 2);
        ctx.fill();
      }
    } else if (kind === 'airplane_wing') {
      var csky = ctx.createLinearGradient(0, 0, 0, h);
      csky.addColorStop(0, '#0284c7');
      csky.addColorStop(0.58, '#fb923c');
      csky.addColorStop(1, '#f8fafc');
      ctx.fillStyle = csky;
      ctx.fillRect(0, 0, w, h);
      // Fluffy cloud sea
      ctx.fillStyle = '#ffffff';
      for (var cl = 0; cl < 14; cl++) {
        ctx.beginPath();
        ctx.arc(cl * 36, h * 0.72 + (cl % 3) * 14, 38, 0, Math.PI * 2);
        ctx.fill();
      }
      // Swept silver airplane wing + winglet
      ctx.fillStyle = '#cbd5e1';
      ctx.beginPath();
      ctx.moveTo(w, h * 0.45);
      ctx.lineTo(w * 0.14, h * 0.64);
      ctx.lineTo(w * 0.19, h * 0.68);
      ctx.lineTo(w, h * 0.58);
      ctx.closePath();
      ctx.fill();
      // Oval cabin window frame
      ctx.strokeStyle = '#1e293b';
      ctx.lineWidth = 26;
      ctx.beginPath();
      ctx.roundRect(14, 14, w - 28, h - 28, 120);
      ctx.stroke();
    } else if (kind === 'lighthouse') {
      ctx.fillStyle = '#0369a1';
      ctx.fillRect(0, 0, w, h);
      ctx.fillStyle = '#0c4a6e';
      ctx.fillRect(0, h * 0.62, w, h * 0.38);
      // White & Red striped lighthouse on cliff
      ctx.fillStyle = '#334155';
      ctx.beginPath();
      ctx.moveTo(w * 0.45, h * 0.64);
      ctx.lineTo(w, h * 0.56);
      ctx.lineTo(w, h * 0.76);
      ctx.closePath();
      ctx.fill();
      ctx.fillStyle = '#ffffff';
      ctx.fillRect(w * 0.66, h * 0.25, 42, 185);
      ctx.fillStyle = '#ef4444';
      ctx.fillRect(w * 0.66, h * 0.32, 42, 28);
      ctx.fillRect(w * 0.66, h * 0.45, 42, 28);
      // Crashing white seafoam waves
      ctx.strokeStyle = '#f8fafc';
      ctx.lineWidth = 3;
      for (var wv = 0; wv < 18; wv++) {
        ctx.beginPath();
        ctx.moveTo(20 + (wv % 4) * 55, h * 0.66 + wv * 9);
        ctx.lineTo(95 + (wv % 4) * 55, h * 0.66 + wv * 9);
        ctx.stroke();
      }
    } else if (kind === 'vinyl_player') {
      ctx.fillStyle = '#292524';
      ctx.fillRect(0, 0, w, h);
      // Walnut turntable plinth
      ctx.fillStyle = '#78350f';
      ctx.beginPath();
      ctx.roundRect(34, 96, w - 68, h - 192, 18);
      ctx.fill();
      // Black vinyl record with sharp concentric grooves
      var vcx = w * 0.46;
      var vcy = h * 0.5;
      ctx.fillStyle = '#09090b';
      ctx.beginPath();
      ctx.arc(vcx, vcy, 122, 0, Math.PI * 2);
      ctx.fill();
      ctx.strokeStyle = 'rgba(255,255,255,0.18)';
      ctx.lineWidth = 1;
      for (var gr = 46; gr < 118; gr += 6) {
        ctx.beginPath();
        ctx.arc(vcx, vcy, gr, 0, Math.PI * 2);
        ctx.stroke();
      }
      ctx.fillStyle = '#f43f5e';
      ctx.beginPath();
      ctx.arc(vcx, vcy, 36, 0, Math.PI * 2);
      ctx.fill();
      // Silver tonearm
      ctx.strokeStyle = '#e2e8f0';
      ctx.lineWidth = 5;
      ctx.beginPath();
      ctx.moveTo(w * 0.82, h * 0.28);
      ctx.lineTo(w * 0.62, h * 0.56);
      ctx.stroke();
    } else {
      // Botanical Glasshouse Monstera & Sunbeams
      ctx.fillStyle = '#064e3b';
      ctx.fillRect(0, 0, w, h);
      // Glasshouse grid lines
      ctx.strokeStyle = 'rgba(209, 250, 229, 0.35)';
      ctx.lineWidth = 2;
      for (var gx = 0; gx <= w; gx += 60) {
        ctx.beginPath();
        ctx.moveTo(gx, 0);
        ctx.lineTo(gx, h);
        ctx.stroke();
      }
      for (var gy = 0; gy <= h; gy += 75) {
        ctx.beginPath();
        ctx.moveTo(0, gy);
        ctx.lineTo(w, gy);
        ctx.stroke();
      }
      // Large vibrant Monstera leaves
      var leaves = [[130, 320, '#10b981'], [280, 250, '#34d399'], [210, 420, '#059669']];
      leaves.forEach(function (lv) {
        ctx.fillStyle = lv[2];
        ctx.beginPath();
        ctx.ellipse(lv[0], lv[1], 78, 96, 0.3, 0, Math.PI * 2);
        ctx.fill();
        ctx.strokeStyle = '#022c22';
        ctx.lineWidth = 3;
        ctx.beginPath();
        ctx.moveTo(lv[0] - 20, lv[1] - 70);
        ctx.lineTo(lv[0] + 18, lv[1] + 75);
        ctx.stroke();
      });
    }

    addCrispSensorTexture(ctx, w, h, seed + 99, 26);
  }

  /* ==========================================================================
     30 Demo Photo Blueprint Manifest (2026年12月 & 2026年11月, 1.8MB ~ 42.0MB)
     ========================================================================== */
  var DEMO_MANIFEST = [
    // --- 2026年12月 (17 张) ---
    {
      id: 'demo_01',
      title: '菜鸟驿站过期取件码截图',
      month: '2026年12月',
      dateStr: '2026-12-06 18:36',
      sizeMB: 1.8,
      exifW: 1179,
      exifH: 2556,
      camera: '系统截屏 · PNG',
      canvasW: 360,
      canvasH: 780,
      renderType: 'screenshot',
      subType: 'pickup'
    },
    {
      id: 'demo_02',
      title: '夜拍街头霓虹手抖糊片',
      month: '2026年12月',
      dateStr: '2026-12-06 21:14',
      sizeMB: 9.4,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 1/8s ISO 3200',
      canvasW: 420,
      canvasH: 560,
      renderType: 'blurry',
      subType: 'night_neon'
    },
    {
      id: 'demo_03',
      title: '川西雪山日落连拍 #1',
      month: '2026年12月',
      dateStr: '2026-12-05 17:52:01',
      sizeMB: 14.2,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 24mm f/1.78',
      canvasW: 420,
      canvasH: 560,
      renderType: 'burst_landscape',
      variant: { dx: -4, dy: 2, isBest: false }
    },
    {
      id: 'demo_04',
      title: '川西雪山日落连拍 #2',
      month: '2026年12月',
      dateStr: '2026-12-05 17:52:02',
      sizeMB: 15.6,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 24mm f/1.78',
      canvasW: 420,
      canvasH: 560,
      renderType: 'burst_landscape',
      variant: { dx: 0, dy: 0, isBest: true }
    },
    {
      id: 'demo_05',
      title: '川西雪山日落连拍 #3',
      month: '2026年12月',
      dateStr: '2026-12-05 17:52:03',
      sizeMB: 13.9,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 24mm f/1.78',
      canvasW: 420,
      canvasH: 560,
      renderType: 'burst_landscape',
      variant: { dx: 4, dy: -2, isBest: false }
    },
    {
      id: 'demo_06',
      title: '高原银河星空露营 ProRAW',
      month: '2026年12月',
      dateStr: '2026-12-05 23:48',
      sizeMB: 42.0,
      exifW: 8064,
      exifH: 6048,
      camera: '48MP Apple ProRAW · 10s',
      canvasW: 420,
      canvasH: 560,
      renderType: 'keepsake',
      subType: 'milky_way',
      seed: 101
    },
    {
      id: 'demo_07',
      title: '银行动态验证码短信截图',
      month: '2026年12月',
      dateStr: '2026-12-04 11:08',
      sizeMB: 2.1,
      exifW: 1179,
      exifH: 2556,
      camera: '系统截屏 · PNG',
      canvasW: 360,
      canvasH: 780,
      renderType: 'screenshot',
      subType: 'otp'
    },
    {
      id: 'demo_08',
      title: '抓拍奔跑柯基失焦废片',
      month: '2026年12月',
      dateStr: '2026-12-04 15:20',
      sizeMB: 11.2,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 1/15s 运动拖影',
      canvasW: 420,
      canvasH: 560,
      renderType: 'blurry',
      subType: 'corgi_blur'
    },
    {
      id: 'demo_09',
      title: '冬日午后咖啡人像连拍 #1 (闭眼)',
      month: '2026年12月',
      dateStr: '2026-12-03 14:16:08',
      sizeMB: 12.8,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 77mm 人像',
      canvasW: 420,
      canvasH: 560,
      renderType: 'burst_portrait',
      variant: { dx: -3, dy: 2, blink: true, isBest: false }
    },
    {
      id: 'demo_10',
      title: '冬日午后咖啡人像连拍 #2',
      month: '2026年12月',
      dateStr: '2026-12-03 14:16:09',
      sizeMB: 14.5,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 77mm 人像',
      canvasW: 420,
      canvasH: 560,
      renderType: 'burst_portrait',
      variant: { dx: 0, dy: 0, blink: false, isBest: true }
    },
    {
      id: 'demo_11',
      title: '冬日午后咖啡人像连拍 #3',
      month: '2026年12月',
      dateStr: '2026-12-03 14:16:10',
      sizeMB: 13.1,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 77mm 人像',
      canvasW: 420,
      canvasH: 560,
      renderType: 'burst_portrait',
      variant: { dx: 4, dy: -2, blink: false, isBest: false }
    },
    {
      id: 'demo_12',
      title: '雨夜赛博霓虹街景 ProRAW',
      month: '2026年12月',
      dateStr: '2026-12-03 20:41',
      sizeMB: 38.4,
      exifW: 8064,
      exifH: 6048,
      camera: '48MP Apple ProRAW · f/1.78',
      canvasW: 420,
      canvasH: 560,
      renderType: 'keepsake',
      subType: 'cyber_rain',
      seed: 202
    },
    {
      id: 'demo_13',
      title: '商场地下车库临停缴费码',
      month: '2026年12月',
      dateStr: '2026-12-02 16:19',
      sizeMB: 2.4,
      exifW: 1179,
      exifH: 2556,
      camera: '系统截屏 · PNG',
      canvasW: 360,
      canvasH: 780,
      renderType: 'screenshot',
      subType: 'parking'
    },
    {
      id: 'demo_14',
      title: '江畔璀璨烟花盛典纪念',
      month: '2026年12月',
      dateStr: '2026-12-02 21:00',
      sizeMB: 24.6,
      exifW: 5712,
      exifH: 4284,
      camera: '24MP HEIF · 实况照片',
      canvasW: 420,
      canvasH: 560,
      renderType: 'keepsake',
      subType: 'fireworks',
      seed: 303
    },
    {
      id: 'demo_15',
      title: '阳光书房书架与橘猫午睡',
      month: '2026年12月',
      dateStr: '2026-12-01 13:25',
      sizeMB: 14.8,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 48mm',
      canvasW: 420,
      canvasH: 560,
      renderType: 'keepsake',
      subType: 'cat_bookshelf',
      seed: 404
    },
    {
      id: 'demo_16',
      title: '宇治抹茶拿铁与可颂早午餐',
      month: '2026年12月',
      dateStr: '2026-12-01 10:12',
      sizeMB: 12.3,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 35mm',
      canvasW: 420,
      canvasH: 560,
      renderType: 'keepsake',
      subType: 'matcha_brunch',
      seed: 505
    },
    {
      id: 'demo_17',
      title: '初冬红梅傲雪微距特写',
      month: '2026年12月',
      dateStr: '2026-12-01 09:05',
      sizeMB: 16.5,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 微距 f/2.2',
      canvasW: 420,
      canvasH: 560,
      renderType: 'keepsake',
      subType: 'plum_blossom',
      seed: 606
    },

    // --- 2026年11月 (13 张) ---
    {
      id: 'demo_18',
      title: '11月外卖消费账单长截图',
      month: '2026年11月',
      dateStr: '2026-11-30 22:47',
      sizeMB: 4.6,
      exifW: 1179,
      exifH: 4680,
      camera: '滚动长截屏 · PNG',
      canvasW: 360,
      canvasH: 840,
      renderType: 'screenshot',
      subType: 'bill'
    },
    {
      id: 'demo_19',
      title: '深夜食堂豚骨拉面连拍 #1',
      month: '2026年11月',
      dateStr: '2026-11-28 21:32:14',
      sizeMB: 11.4,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 24mm 美食',
      canvasW: 420,
      canvasH: 560,
      renderType: 'burst_gourmet',
      variant: { dx: -3, dy: 3, isBest: false }
    },
    {
      id: 'demo_20',
      title: '深夜食堂豚骨拉面连拍 #2',
      month: '2026年11月',
      dateStr: '2026-11-28 21:32:15',
      sizeMB: 11.9,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 24mm 美食',
      canvasW: 420,
      canvasH: 560,
      renderType: 'burst_gourmet',
      variant: { dx: 3, dy: -2, isBest: false }
    },
    {
      id: 'demo_21',
      title: '深夜食堂豚骨拉面连拍 #3',
      month: '2026年11月',
      dateStr: '2026-11-28 21:32:16',
      sizeMB: 13.4,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 24mm 美食',
      canvasW: 420,
      canvasH: 560,
      renderType: 'burst_gourmet',
      variant: { dx: 0, dy: 0, isBest: true }
    },
    {
      id: 'demo_22',
      title: 'Livehouse演出暗光糊片',
      month: '2026年11月',
      dateStr: '2026-11-25 22:18',
      sizeMB: 8.7,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 1/6s 失焦',
      canvasW: 420,
      canvasH: 560,
      renderType: 'blurry',
      subType: 'livehouse'
    },
    {
      id: 'demo_23',
      title: '银杏大道金毛犬微笑抓拍',
      month: '2026年11月',
      dateStr: '2026-11-23 16:08',
      sizeMB: 18.9,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 实况照片',
      canvasW: 420,
      canvasH: 560,
      renderType: 'keepsake',
      subType: 'golden_dog',
      seed: 707
    },
    {
      id: 'demo_24',
      title: '烛光生日蛋糕许愿瞬间',
      month: '2026年11月',
      dateStr: '2026-11-20 20:02',
      sizeMB: 15.2,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 夜景人像',
      canvasW: 420,
      canvasH: 560,
      renderType: 'keepsake',
      subType: 'birthday_cake',
      seed: 808
    },
    {
      id: 'demo_25',
      title: '走路误触口袋地板废片',
      month: '2026年11月',
      dateStr: '2026-11-18 08:49',
      sizeMB: 6.5,
      exifW: 3024,
      exifH: 4032,
      camera: 'iPhone 16 Pro · 误触快门',
      canvasW: 420,
      canvasH: 560,
      renderType: 'blurry',
      subType: 'pocket_floor'
    },
    {
      id: 'demo_26',
      title: '万米高空舷窗云海日落',
      month: '2026年11月',
      dateStr: '2026-11-16 17:40',
      sizeMB: 13.6,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 24mm',
      canvasW: 420,
      canvasH: 560,
      renderType: 'keepsake',
      subType: 'airplane_wing',
      seed: 909
    },
    {
      id: 'demo_27',
      title: '双11凑单满减失效神券截图',
      month: '2026年11月',
      dateStr: '2026-11-12 00:12',
      sizeMB: 3.2,
      exifW: 1179,
      exifH: 2556,
      camera: '系统截屏 · PNG',
      canvasW: 360,
      canvasH: 780,
      renderType: 'screenshot',
      subType: 'coupon'
    },
    {
      id: 'demo_28',
      title: '东海悬崖白色灯塔与浪花',
      month: '2026年11月',
      dateStr: '2026-11-09 15:14',
      sizeMB: 21.4,
      exifW: 5712,
      exifH: 4284,
      camera: '24MP HEIF · 120mm 远摄',
      canvasW: 420,
      canvasH: 560,
      renderType: 'keepsake',
      subType: 'lighthouse',
      seed: 1101
    },
    {
      id: 'demo_29',
      title: '复古黑胶唱片机暖调书房',
      month: '2026年11月',
      dateStr: '2026-11-05 21:55',
      sizeMB: 11.7,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 35mm',
      canvasW: 420,
      canvasH: 560,
      renderType: 'keepsake',
      subType: 'vinyl_player',
      seed: 1202
    },
    {
      id: 'demo_30',
      title: '植物园玻璃温室龟背竹光影',
      month: '2026年11月',
      dateStr: '2026-11-02 14:30',
      sizeMB: 19.8,
      exifW: 4032,
      exifH: 3024,
      camera: 'iPhone 16 Pro · 24mm HDR',
      canvasW: 420,
      canvasH: 560,
      renderType: 'keepsake',
      subType: 'monstera',
      seed: 1303
    }
  ];

  /**
   * Renders all 30 procedural demo photos on offscreen Canvases, runs real pixel CV
   * analysis (`SwipePurgeCV.analyzeSingleImage`), then runs 64-bit dHash clustering!
   */
  function generateDemoAlbum() {
    var canvas = document.createElement('canvas');
    var photos = [];

    for (var i = 0; i < DEMO_MANIFEST.length; i++) {
      var spec = DEMO_MANIFEST[i];
      canvas.width = spec.canvasW;
      canvas.height = spec.canvasH;
      var ctx = canvas.getContext('2d', { willReadFrequently: true });
      ctx.clearRect(0, 0, spec.canvasW, spec.canvasH);

      if (spec.renderType === 'burst_landscape') {
        drawBurstLandscape(ctx, spec.canvasW, spec.canvasH, spec.variant);
        if (!spec.variant.isBest) applySlightBurstSoftness(canvas);
      } else if (spec.renderType === 'burst_portrait') {
        drawBurstPortrait(ctx, spec.canvasW, spec.canvasH, spec.variant);
        if (!spec.variant.isBest) applySlightBurstSoftness(canvas);
      } else if (spec.renderType === 'burst_gourmet') {
        drawBurstGourmet(ctx, spec.canvasW, spec.canvasH, spec.variant);
        if (!spec.variant.isBest) applySlightBurstSoftness(canvas);
      } else if (spec.renderType === 'screenshot') {
        drawScreenshotScene(ctx, spec.canvasW, spec.canvasH, spec.subType);
      } else if (spec.renderType === 'blurry') {
        drawBlurryDudScene(canvas, spec.subType);
      } else {
        drawKeepsakeScene(ctx, spec.canvasW, spec.canvasH, spec.subType, spec.seed || 100);
      }

      // Run 100% REAL pixel CV computation directly on the rendered Canvas!
      var cvMetrics = global.SwipePurgeCV.analyzeSingleImage(
        canvas,
        spec.exifW,
        spec.exifH
      );

      var dataUrl = canvas.toDataURL('image/jpeg', 0.86);

      photos.push({
        id: spec.id,
        source: 'demo',
        title: spec.title,
        month: spec.month,
        dateStr: spec.dateStr,
        sizeMB: spec.sizeMB,
        exifW: spec.exifW,
        exifH: spec.exifH,
        camera: spec.camera,
        src: dataUrl,
        status: 'pending', // 'pending' | 'kept' | 'starred' | 'trash' | 'purged'
        trashSelected: true,
        cv: cvMetrics
      });
    }

    // Run real 64-bit dHash Hamming Distance Union-Find clustering across all 30 photos
    global.SwipePurgeCV.clusterSimilarPhotos(photos);

    return photos;
  }

  global.SwipePurgeDemo = {
    DEMO_MANIFEST: DEMO_MANIFEST,
    generateDemoAlbum: generateDemoAlbum
  };
})(window);
