/* ==========================================================================
   滑滑清相册 SwipePurge — 端侧计算机视觉智能分拣引擎 & WebAudio 合成音效引擎
   1. 8×8 感知差分哈希 (dHash) + 64位汉明距离并查集聚类（疑似连拍相似组）
   2. 2D 拉普拉斯算子边缘梯度方差检测（疑似手抖对焦模糊废片）
   3. 宽高比特征 + 顶部状态栏像素扫描（疑似手机截图识别）
   4. WebAudio API 纯合成解压音效（左滑咻声/右滑清脆声/精选星光/粉碎解压声）
   ========================================================================== */

(function (global) {
  'use strict';

  var BLUR_VARIANCE_THRESHOLD = 92; // Laplacian variance below this => blurry dud
  var DHASH_HAMMING_THRESHOLD = 10; // 64-bit dHash Hamming distance <= 10 => burst similar

  // Reusable offscreen canvases for zero-GC-thrash pixel computation
  var dhashCanvas = null;
  var dhashCtx = null;
  var lapCanvas = null;
  var lapCtx = null;
  var screenCanvas = null;
  var screenCtx = null;

  function ensureCanvases() {
    if (!dhashCanvas) {
      dhashCanvas = document.createElement('canvas');
      dhashCanvas.width = 9;
      dhashCanvas.height = 8;
      dhashCtx = dhashCanvas.getContext('2d', { willReadFrequently: true });

      lapCanvas = document.createElement('canvas');
      lapCtx = lapCanvas.getContext('2d', { willReadFrequently: true });

      screenCanvas = document.createElement('canvas');
      screenCanvas.width = 140;
      screenCanvas.height = 280;
      screenCtx = screenCanvas.getContext('2d', { willReadFrequently: true });
    }
  }

  /**
   * 32-bit SWAR Popcount (number of set 1-bits)
   */
  function popcount32(v) {
    v = v >>> 0;
    v = v - ((v >>> 1) & 0x55555555);
    v = (v & 0x33333333) + ((v >>> 2) & 0x33333333);
    return (((v + (v >>> 4)) & 0x0f0f0f0f) * 0x01010101) >>> 24;
  }

  /**
   * 1. Compute 8×8 Perceptual Difference Hash (dHash: 9×8 grayscale -> 64 bits)
   * Also extracts mean RGB color signature to avoid accidental monochrome collisions.
   */
  function computeDHash(source) {
    ensureCanvases();
    dhashCtx.clearRect(0, 0, 9, 8);
    dhashCtx.drawImage(source, 0, 0, 9, 8);
    var rgba = dhashCtx.getImageData(0, 0, 9, 8).data;

    var gray = new Float32Array(72);
    var sumR = 0;
    var sumG = 0;
    var sumB = 0;

    for (var i = 0; i < 72; i++) {
      var p = i * 4;
      var r = rgba[p];
      var g = rgba[p + 1];
      var b = rgba[p + 2];
      sumR += r;
      sumG += g;
      sumB += b;
      gray[i] = 0.299 * r + 0.587 * g + 0.114 * b;
    }

    var hi = 0;
    var lo = 0;
    var bitIndex = 0;

    for (var y = 0; y < 8; y++) {
      var rowOffset = y * 9;
      for (var x = 0; x < 8; x++) {
        var bit = gray[rowOffset + x] > gray[rowOffset + x + 1] ? 1 : 0;
        if (bitIndex < 32) {
          hi = ((hi << 1) | bit) >>> 0;
        } else {
          lo = ((lo << 1) | bit) >>> 0;
        }
        bitIndex++;
      }
    }

    var hex =
      (hi >>> 0).toString(16).padStart(8, '0') +
      (lo >>> 0).toString(16).padStart(8, '0');

    return {
      hi: hi >>> 0,
      lo: lo >>> 0,
      hex: hex,
      meanR: sumR / 72,
      meanG: sumG / 72,
      meanB: sumB / 72
    };
  }

  /**
   * Exact 64-bit Hamming distance between two dHash objects
   */
  function hammingDistance(h1, h2) {
    return popcount32((h1.hi ^ h2.hi) >>> 0) + popcount32((h1.lo ^ h2.lo) >>> 0);
  }

  /**
   * 2. Compute 2D Laplacian Edge Gradient Variance for Blur Detection
   * Kernel: [ 0,  1,  0 ]
   *         [ 1, -4,  1 ]
   *         [ 0,  1,  0 ]
   */
  function computeLaplacianSharpness(source, srcW, srcH) {
    ensureCanvases();
    var maxSide = 216;
    var scale = maxSide / Math.max(srcW || 216, srcH || 216);
    var w = Math.max(32, Math.round((srcW || 216) * scale));
    var h = Math.max(32, Math.round((srcH || 216) * scale));

    lapCanvas.width = w;
    lapCanvas.height = h;
    lapCtx.drawImage(source, 0, 0, w, h);

    var rgba = lapCtx.getImageData(0, 0, w, h).data;
    var totalPixels = w * h;
    var gray = new Float32Array(totalPixels);

    for (var i = 0; i < totalPixels; i++) {
      var p = i * 4;
      gray[i] = 0.299 * rgba[p] + 0.587 * rgba[p + 1] + 0.114 * rgba[p + 2];
    }

    var sum = 0;
    var sumSq = 0;
    var count = 0;

    for (var y = 1; y < h - 1; y++) {
      var row = y * w;
      for (var x = 1; x < w - 1; x++) {
        var idx = row + x;
        var lap =
          gray[idx - w] +
          gray[idx - 1] -
          4 * gray[idx] +
          gray[idx + 1] +
          gray[idx + w];
        sum += lap;
        sumSq += lap * lap;
        count++;
      }
    }

    var mean = count > 0 ? sum / count : 0;
    var variance = count > 0 ? sumSq / count - mean * mean : 0;
    if (variance < 0) variance = 0;

    return {
      variance: Math.round(variance * 10) / 10,
      isBlurry: variance < BLUR_VARIANCE_THRESHOLD
    };
  }

  /**
   * 3. Screenshot Detector: Aspect Ratio + Top Status Bar Pixel Features
   * Inspects tall mobile screen aspect ratio AND top 5.5% status bar strip
   * (uniform center background + clock/signal high-contrast glyphs + UI flat scanlines).
   */
  function detectScreenshot(source, metaW, metaH) {
    ensureCanvases();
    var w = metaW || source.width || 360;
    var h = metaH || source.height || 640;
    var ratio = w / h;

    // Mobile portrait screenshots are typically 9:16 (0.5625), 9:19.5 (0.461), or long scroll (< 0.44)
    var isTallScreenRatio = h > w && ratio <= 0.595;
    if (!isTallScreenRatio) {
      return {
        isScreenshot: false,
        confidence: 0.08,
        statusBarHit: false
      };
    }

    var sw = 140;
    var sh = 280;
    screenCtx.clearRect(0, 0, sw, sh);
    screenCtx.drawImage(source, 0, 0, sw, sh);
    var rgba = screenCtx.getImageData(0, 0, sw, sh).data;

    var lum = new Float32Array(sw * sh);
    for (var i = 0; i < sw * sh; i++) {
      var p = i * 4;
      lum[i] = 0.299 * rgba[p] + 0.587 * rgba[p + 1] + 0.114 * rgba[p + 2];
    }

    // Feature A: Top status bar strip (rows 2..14 out of 280, ~5% height)
    var barRows = 14;
    var centerFlatPairs = 0;
    var centerTotalPairs = 0;
    var sideGlyphEdges = 0;

    for (var y = 2; y < barRows; y++) {
      var rOff = y * sw;
      // Middle band [38%..62%] usually uniform background in status bar
      for (var cx = 53; cx < 86; cx++) {
        if (Math.abs(lum[rOff + cx] - lum[rOff + cx + 1]) < 3.2) {
          centerFlatPairs++;
        }
        centerTotalPairs++;
      }
      // Left clock [5%..28%] & Right battery/signal [72%..95%] sharp glyph transitions
      for (var lx = 7; lx < 39; lx++) {
        if (Math.abs(lum[rOff + lx] - lum[rOff + lx + 1]) > 26) {
          sideGlyphEdges++;
        }
      }
      for (var rx = 100; rx < 133; rx++) {
        if (Math.abs(lum[rOff + rx] - lum[rOff + rx + 1]) > 26) {
          sideGlyphEdges++;
        }
      }
    }

    var centerUniformity = centerTotalPairs > 0 ? centerFlatPairs / centerTotalPairs : 0;
    var hasStatusBar = centerUniformity > 0.72 && sideGlyphEdges >= 10;

    // Feature B: UI horizontal scanline flatness across body
    var flatPairs = 0;
    var allPairs = 0;
    for (var sy = 16; sy < sh - 8; sy += 3) {
      var sOff = sy * sw;
      for (var sx = 0; sx < sw - 1; sx++) {
        if (Math.abs(lum[sOff + sx] - lum[sOff + sx + 1]) < 2.2) {
          flatPairs++;
        }
        allPairs++;
      }
    }
    var uiFlatness = allPairs > 0 ? flatPairs / allPairs : 0;

    var score = 0.42; // Base score for matching tall phone screen aspect ratio
    if (hasStatusBar) score += 0.42;
    if (uiFlatness > 0.58) score += 0.24;
    if (ratio <= 0.49) score += 0.12; // Modern 19.5:9 or long scroll screenshot

    return {
      isScreenshot: score >= 0.66,
      confidence: Math.min(0.99, Math.round(score * 100) / 100),
      statusBarHit: hasStatusBar
    };
  }

  /**
   * Analyze a single Canvas or HTMLImageElement and attach real CV metrics
   */
  function analyzeSingleImage(source, exifWidth, exifHeight) {
    var srcW = exifWidth || source.naturalWidth || source.width || 420;
    var srcH = exifHeight || source.naturalHeight || source.height || 560;

    var dhash = computeDHash(source);
    var screenInfo = detectScreenshot(source, srcW, srcH);
    var sharpnessInfo = computeLaplacianSharpness(
      source,
      source.naturalWidth || source.width || 420,
      source.naturalHeight || source.height || 560
    );

    // Screenshots with clean UI should be classified primarily as screenshots unless truly blurred
    var isBlurry = sharpnessInfo.isBlurry && !screenInfo.isScreenshot;

    return {
      dhash: dhash,
      dhashHex: dhash.hex,
      sharpness: sharpnessInfo.variance,
      isBlurry: isBlurry,
      isScreenshot: screenInfo.isScreenshot,
      screenshotConfidence: screenInfo.confidence,
      statusBarHit: screenInfo.statusBarHit,
      aspectRatio: Math.round((srcW / srcH) * 1000) / 1000
    };
  }

  /**
   * Run Union-Find Clustering across all active photos using 64-bit dHash Hamming Distance
   * Marks similarGroupId, similarityPct, minHammingDist, and crowns the sharpest photo in each group!
   */
  function clusterSimilarPhotos(photos) {
    var n = photos.length;
    var parent = new Int32Array(n);
    for (var i = 0; i < n; i++) {
      parent[i] = i;
      photos[i].similarGroupId = null;
      photos[i].similarGroupIndex = 0;
      photos[i].isGroupBest = false;
      photos[i].minHammingDist = 64;
      photos[i].similarityPct = 0;
    }

    function find(x) {
      while (parent[x] !== x) {
        parent[x] = parent[parent[x]];
        x = parent[x];
      }
      return x;
    }

    function union(a, b) {
      var ra = find(a);
      var rb = find(b);
      if (ra !== rb) parent[rb] = ra;
    }

    for (var a = 0; a < n; a++) {
      var pa = photos[a];
      if (!pa.cv || !pa.cv.dhash) continue;
      for (var b = a + 1; b < n; b++) {
        var pb = photos[b];
        if (!pb.cv || !pb.cv.dhash) continue;

        // Ensure aspect ratio & broad color channel sanity so distinct UI screenshots don't collide
        var ratioDiff = Math.abs(pa.cv.aspectRatio - pb.cv.aspectRatio);
        if (ratioDiff > 0.14) continue;

        var dist = hammingDistance(pa.cv.dhash, pb.cv.dhash);
        if (dist <= DHASH_HAMMING_THRESHOLD) {
          var colorDiff =
            (Math.abs(pa.cv.dhash.meanR - pb.cv.dhash.meanR) +
              Math.abs(pa.cv.dhash.meanG - pb.cv.dhash.meanG) +
              Math.abs(pa.cv.dhash.meanB - pb.cv.dhash.meanB)) /
            3;
          if (colorDiff < 42) {
            union(a, b);
            if (dist < pa.minHammingDist) pa.minHammingDist = dist;
            if (dist < pb.minHammingDist) pb.minHammingDist = dist;
          }
        }
      }
    }

    var groupsMap = {};
    for (var k = 0; k < n; k++) {
      var root = find(k);
      if (!groupsMap[root]) groupsMap[root] = [];
      groupsMap[root].push(photos[k]);
    }

    var groupCounter = 0;
    Object.keys(groupsMap).forEach(function (rootKey) {
      var members = groupsMap[rootKey];
      if (members.length < 2) return;

      groupCounter++;
      var gid = 'sim_group_' + groupCounter;

      // Pick the sharpest photo (highest Laplacian variance) as recommended keeper
      var bestPhoto = members[0];
      for (var m = 1; m < members.length; m++) {
        if (members[m].cv.sharpness > bestPhoto.cv.sharpness) {
          bestPhoto = members[m];
        }
      }

      for (var idx = 0; idx < members.length; idx++) {
        var item = members[idx];
        item.similarGroupId = gid;
        item.similarGroupIndex = groupCounter;
        item.similarGroupSize = members.length;
        item.isGroupBest = item.id === bestPhoto.id;
        item.similarityPct = Math.max(
          82,
          Math.round(((64 - Math.min(12, item.minHammingDist)) / 64) * 100)
        );
      }
    });

    return groupCounter;
  }

  /* ==========================================================================
     WebAudio API Synthesized Sound Engine (Zero External Audio Files)
     ========================================================================== */
  var audioCtx = null;
  var roomConvolver = null;
  var soundEnabled = true;

  try {
    var savedSound = localStorage.getItem('im9_03_sound');
    if (savedSound === '0') soundEnabled = false;
  } catch (e) {}

  function buildDarkroomIR(c) {
    var len = Math.max(1, Math.floor(c.sampleRate * 0.02));
    var buf = c.createBuffer(1, len, c.sampleRate);
    var ch = buf.getChannelData(0);
    for (var i = 0; i < len; i++) {
      ch[i] = (Math.random() * 2 - 1) * Math.pow(1 - i / len, 2.5) * 0.32;
    }
    return buf;
  }

  function getAudioCtx() {
    if (!soundEnabled) return null;
    if (!audioCtx) {
      var AC = global.AudioContext || global.webkitAudioContext;
      if (!AC) return null;
      audioCtx = new AC();
      if (audioCtx.createConvolver) {
        roomConvolver = audioCtx.createConvolver();
        roomConvolver.buffer = buildDarkroomIR(audioCtx);
        var wet = audioCtx.createGain();
        wet.gain.value = 0.06;
        roomConvolver.connect(wet);
        wet.connect(audioCtx.destination);
      }
    }
    if (audioCtx.state === 'suspended') {
      audioCtx.resume().catch(function () {});
    }
    return audioCtx;
  }

  function jitter(freq) {
    return freq * (0.96 + Math.random() * 0.08);
  }

  function connectOut(node, ctx) {
    node.connect(ctx.destination);
    if (roomConvolver) node.connect(roomConvolver);
  }

  // 👈 Left Swipe: Tactile filtered noise whoosh + soft low drop
  function playSwipeLeft() {
    var ctx = getAudioCtx();
    if (!ctx) return;
    var now = ctx.currentTime;

    var bufferSize = Math.floor(ctx.sampleRate * 0.2);
    var noiseBuffer = ctx.createBuffer(1, bufferSize, ctx.sampleRate);
    var data = noiseBuffer.getChannelData(0);
    for (var i = 0; i < bufferSize; i++) {
      data[i] = (Math.random() * 2 - 1) * (1 - i / bufferSize);
    }

    var noise = ctx.createBufferSource();
    noise.buffer = noiseBuffer;

    var filter = ctx.createBiquadFilter();
    filter.type = 'bandpass';
    filter.frequency.setValueAtTime(jitter(950), now);
    filter.frequency.exponentialRampToValueAtTime(190, now + 0.19);
    filter.Q.value = 1.4;

    var gain = ctx.createGain();
    gain.gain.setValueAtTime(0.24, now);
    gain.gain.exponentialRampToValueAtTime(0.008, now + 0.19);

    noise.connect(filter);
    filter.connect(gain);
    connectOut(gain, ctx);
    noise.start(now);

    var osc = ctx.createOscillator();
    var oGain = ctx.createGain();
    osc.type = 'triangle';
    osc.frequency.setValueAtTime(165, now);
    osc.frequency.exponentialRampToValueAtTime(62, now + 0.16);
    oGain.gain.setValueAtTime(0.16, now);
    oGain.gain.exponentialRampToValueAtTime(0.005, now + 0.16);
    osc.connect(oGain);
    connectOut(oGain, ctx);
    osc.start(now);
    osc.stop(now + 0.17);
  }

  // 👉 Right Swipe: Crisp dual-harmonic keep chime
  function playSwipeRight() {
    var ctx = getAudioCtx();
    if (!ctx) return;
    var now = ctx.currentTime;

    var notes = [587.33, 880.0]; // D5 -> A5
    notes.forEach(function (freq, idx) {
      var osc = ctx.createOscillator();
      var gain = ctx.createGain();
      var t = now + idx * 0.055;
      osc.type = 'sine';
      osc.frequency.setValueAtTime(jitter(freq), t);
      gain.gain.setValueAtTime(0.001, t);
      gain.gain.linearRampToValueAtTime(0.18, t + 0.015);
      gain.gain.exponentialRampToValueAtTime(0.004, t + 0.2);
      osc.connect(gain);
      connectOut(gain, ctx);
      osc.start(t);
      osc.stop(t + 0.21);
    });
  }

  // 👆 Up Swipe: Star highlight shimmering arpeggio
  function playSwipeUp() {
    var ctx = getAudioCtx();
    if (!ctx) return;
    var now = ctx.currentTime;

    var notes = [659.25, 830.61, 1046.5, 1318.51];
    notes.forEach(function (freq, idx) {
      var osc = ctx.createOscillator();
      var gain = ctx.createGain();
      var t = now + idx * 0.045;
      osc.type = 'triangle';
      osc.frequency.setValueAtTime(jitter(freq), t);
      gain.gain.setValueAtTime(0.15, t);
      gain.gain.exponentialRampToValueAtTime(0.004, t + 0.24);
      osc.connect(gain);
      connectOut(gain, ctx);
      osc.start(t);
      osc.stop(t + 0.25);
    });
  }

  // ↩️ Undo: Quick upward rewind blip
  function playUndo() {
    var ctx = getAudioCtx();
    if (!ctx) return;
    var now = ctx.currentTime;

    var osc = ctx.createOscillator();
    var gain = ctx.createGain();
    osc.type = 'sine';
    osc.frequency.setValueAtTime(310, now);
    osc.frequency.exponentialRampToValueAtTime(560, now + 0.13);
    gain.gain.setValueAtTime(0.15, now);
    gain.gain.exponentialRampToValueAtTime(0.005, now + 0.14);
    osc.connect(gain);
    connectOut(gain, ctx);
    osc.start(now);
    osc.stop(now + 0.15);
  }

  // 🔥 Purge Trash: Decompressing shredder crunch + sparkling completion chord
  function playPurgeShred() {
    var ctx = getAudioCtx();
    if (!ctx) return;
    var now = ctx.currentTime;

    // 6 rapid shredder bursts
    for (var b = 0; b < 6; b++) {
      var t = now + b * 0.068;
      var len = Math.floor(ctx.sampleRate * 0.06);
      var buf = ctx.createBuffer(1, len, ctx.sampleRate);
      var ch = buf.getChannelData(0);
      for (var i = 0; i < len; i++) {
        ch[i] = (Math.random() * 2 - 1) * (0.6 + 0.4 * Math.sin(i * 0.15));
      }
      var src = ctx.createBufferSource();
      src.buffer = buf;

      var hp = ctx.createBiquadFilter();
      hp.type = 'bandpass';
      hp.frequency.value = 650 + b * 180;
      hp.Q.value = 1.1;

      var g = ctx.createGain();
      g.gain.setValueAtTime(0.22, t);
      g.gain.exponentialRampToValueAtTime(0.01, t + 0.058);

      src.connect(hp);
      hp.connect(g);
      connectOut(g, ctx);
      src.start(t);
    }

    // Celebratory sparkling major chord after shredder finishes
    var chord = [523.25, 659.25, 783.99, 1046.5, 1318.5];
    chord.forEach(function (freq, idx) {
      var osc = ctx.createOscillator();
      var gain = ctx.createGain();
      var start = now + 0.42 + idx * 0.04;
      osc.type = 'triangle';
      osc.frequency.setValueAtTime(jitter(freq), start);
      gain.gain.setValueAtTime(0.13, start);
      gain.gain.exponentialRampToValueAtTime(0.003, start + 0.52);
      osc.connect(gain);
      connectOut(gain, ctx);
      osc.start(start);
      osc.stop(start + 0.54);
    });
  }

  function setSoundEnabled(flag) {
    soundEnabled = !!flag;
    try {
      localStorage.setItem('im9_03_sound', soundEnabled ? '1' : '0');
    } catch (e) {}
    return soundEnabled;
  }

  function isSoundEnabled() {
    return soundEnabled;
  }

  global.SwipePurgeCV = {
    BLUR_VARIANCE_THRESHOLD: BLUR_VARIANCE_THRESHOLD,
    DHASH_HAMMING_THRESHOLD: DHASH_HAMMING_THRESHOLD,
    computeDHash: computeDHash,
    hammingDistance: hammingDistance,
    computeLaplacianSharpness: computeLaplacianSharpness,
    detectScreenshot: detectScreenshot,
    analyzeSingleImage: analyzeSingleImage,
    clusterSimilarPhotos: clusterSimilarPhotos
  };

  global.SwipePurgeAudio = {
    playSwipeLeft: playSwipeLeft,
    playSwipeRight: playSwipeRight,
    playSwipeUp: playSwipeUp,
    playUndo: playUndo,
    playPurgeShred: playPurgeShred,
    setSoundEnabled: setSoundEnabled,
    isSoundEnabled: isSoundEnabled
  };
})(window);
