/**
 * 05 翻翻小卖部 · 童年杂货铺 — 微信(wx) / 抖音(tt) 双端原生小游戏运行时适配层
 * 封装能力：
 * 1. 主屏 Canvas 初始化、右上角胶囊安全区测量与离屏纹理 Canvas 工厂
 * 2. 触摸滑动拨弄与点击拾取事件归一化 (onTouchStart / Move / End)
 * 3. 陀螺仪摇一摇颠筐 (onAccelerometerChange) + 线性马达短震动反馈
 * 4. 真实流量主激励视频广告 (createRewardedVideoAd) + 开发态 3 秒怀旧电视模拟兜底
 * 5. “为XX省战队拉人助力复活” 5:4 动态裂变分享卡绘制与 wx.shareAppMessage 转发
 * 6. 原生 createWebAudioContext 零体积合成音效、本地存档与云排行榜同步降级
 */
'use strict';

var rt = (typeof tt !== 'undefined' && tt)
  ? tt
  : (typeof wx !== 'undefined' && wx ? wx : null);

var platformName = (typeof tt !== 'undefined' && tt)
  ? 'douyin'
  : (typeof wx !== 'undefined' && wx ? 'wechat' : 'web');

// 正式提审上线前替换为您在微信公众平台/抖音开放平台开通的激励视频广告单元 ID
var AD_UNIT_IDS = {
  wechat: 'adunit-xxxx', // 正式提审前替换为微信流量主激励视频 ID
  douyin: 'ttadunit-xxxx' // 正式提审前替换为抖音激励视频 ID
};

// 可选：联调本地或线上云排行榜 API 地址（未配置时默认纯本地榜单，不请求内网 IP）
var CLOUD_API_BASE = (typeof GameGlobal !== 'undefined' && GameGlobal.MATRIX_API_BASE) ||
  (typeof globalThis !== 'undefined' && globalThis.MATRIX_API_BASE) ||
  '';

var mainCanvas = null;
var mainCtx = null;
var sysInfo = {
  width: 375,
  height: 667,
  dpr: 2,
  safeTop: 32,
  safeBottom: 12,
  capsuleBottom: 76
};

function initScreenCanvas() {
  if (mainCanvas) {
    return { canvas: mainCanvas, ctx: mainCtx, sys: sysInfo };
  }

  if (rt && typeof rt.getSystemInfoSync === 'function') {
    try {
      var info = rt.getSystemInfoSync();
      sysInfo.width = info.windowWidth || info.screenWidth || 375;
      sysInfo.height = info.windowHeight || info.screenHeight || 667;
      sysInfo.dpr = Math.min(info.pixelRatio || 2, 2.5);
      if (info.safeArea && typeof info.safeArea.top === 'number') {
        sysInfo.safeTop = Math.max(20, info.safeArea.top);
        sysInfo.safeBottom = Math.max(6, sysInfo.height - info.safeArea.bottom);
      } else if (typeof info.statusBarHeight === 'number') {
        sysInfo.safeTop = Math.max(20, info.statusBarHeight + 6);
      }
    } catch (e) {}
  }

  if (rt && typeof rt.getMenuButtonBoundingClientRect === 'function') {
    try {
      var menuRect = rt.getMenuButtonBoundingClientRect();
      if (menuRect && menuRect.bottom) {
        sysInfo.capsuleBottom = menuRect.bottom + 6;
        sysInfo.safeTop = Math.max(sysInfo.safeTop, menuRect.top);
      }
    } catch (e) {}
  } else {
    sysInfo.capsuleBottom = sysInfo.safeTop + 38;
  }

  if (rt && typeof rt.createCanvas === 'function') {
    // 微信/抖音小游戏首次调用 createCanvas() 返回全屏主上屏画布
    mainCanvas = rt.createCanvas();
  } else if (typeof document !== 'undefined') {
    mainCanvas = document.createElement('canvas');
    document.body.appendChild(mainCanvas);
  }

  mainCanvas.width = Math.floor(sysInfo.width * sysInfo.dpr);
  mainCanvas.height = Math.floor(sysInfo.height * sysInfo.dpr);
  mainCtx = mainCanvas.getContext('2d');

  return { canvas: mainCanvas, ctx: mainCtx, sys: sysInfo };
}

function createOffscreenCanvas(w, h) {
  var c = null;
  if (rt && typeof rt.createCanvas === 'function') {
    // 第二次及后续调用 createCanvas() 在微信与抖音小游戏中均返回 2D 离屏画布
    c = rt.createCanvas();
  } else if (typeof document !== 'undefined') {
    c = document.createElement('canvas');
  }
  c.width = w || 128;
  c.height = h || 128;
  return c;
}

// ==================== 触摸事件绑定 ====================
function bindTouchEvents(handlers) {
  if (rt && typeof rt.onTouchStart === 'function') {
    rt.onTouchStart(function (res) {
      var t = (res.touches && res.touches[0]) || (res.changedTouches && res.changedTouches[0]);
      if (t && handlers.onStart) {
        handlers.onStart({ x: t.clientX, y: t.clientY, id: t.identifier || 0 });
      }
    });
    rt.onTouchMove(function (res) {
      var t = (res.touches && res.touches[0]) || (res.changedTouches && res.changedTouches[0]);
      if (t && handlers.onMove) {
        handlers.onMove({ x: t.clientX, y: t.clientY, id: t.identifier || 0 });
      }
    });
    var finish = function (res) {
      var t = (res.changedTouches && res.changedTouches[0]) || (res.touches && res.touches[0]);
      if (handlers.onEnd) {
        handlers.onEnd(t ? { x: t.clientX, y: t.clientY, id: t.identifier || 0 } : null);
      }
    };
    rt.onTouchEnd(finish);
    if (typeof rt.onTouchCancel === 'function') {
      rt.onTouchCancel(finish);
    }
  } else if (mainCanvas && typeof mainCanvas.addEventListener === 'function') {
    var down = false;
    mainCanvas.addEventListener('pointerdown', function (e) {
      down = true;
      if (handlers.onStart) handlers.onStart({ x: e.clientX, y: e.clientY, id: e.pointerId || 0 });
    });
    mainCanvas.addEventListener('pointermove', function (e) {
      if (!down) return;
      if (handlers.onMove) handlers.onMove({ x: e.clientX, y: e.clientY, id: e.pointerId || 0 });
    });
    mainCanvas.addEventListener('pointerup', function (e) {
      down = false;
      if (handlers.onEnd) handlers.onEnd({ x: e.clientX, y: e.clientY, id: e.pointerId || 0 });
    });
  }
}

// ==================== 陀螺仪摇一摇颠筐 & 触觉震动 ====================
var accelState = { init: false, x: 0, y: 0, z: 0, lastShakeMs: 0 };

function bindAccelerometerShake(onShakeCallback) {
  if (!rt || typeof rt.onAccelerometerChange !== 'function') return;
  try {
    if (typeof rt.startAccelerometer === 'function') {
      rt.startAccelerometer({ interval: 'game' });
    }
    rt.onAccelerometerChange(function (res) {
      if (!res || typeof res.x !== 'number') return;
      if (!accelState.init) {
        accelState.x = res.x;
        accelState.y = res.y;
        accelState.z = res.z;
        accelState.init = true;
        return;
      }
      var delta =
        Math.abs(res.x - accelState.x) +
        Math.abs(res.y - accelState.y) +
        Math.abs(res.z - accelState.z);
      accelState.x = res.x;
      accelState.y = res.y;
      accelState.z = res.z;

      var now = Date.now();
      // 小游戏加速度以 g 为单位，剧烈摇晃手机时三轴突变和 > 1.65g
      if (delta > 1.65 && now - accelState.lastShakeMs > 1600) {
        accelState.lastShakeMs = now;
        vibrateShort('heavy');
        if (typeof onShakeCallback === 'function') {
          onShakeCallback();
        }
      }
    });
  } catch (e) {}
}

function vibrateShort(type) {
  if (rt && typeof rt.vibrateShort === 'function') {
    try {
      rt.vibrateShort({ type: type || 'light' });
    } catch (e) {}
  }
}

// ==================== 本地持久化存档 ====================
function getStorage(key, fallback) {
  if (rt && typeof rt.getStorageSync === 'function') {
    try {
      var val = rt.getStorageSync(key);
      if (val !== '' && val !== undefined && val !== null) {
        return val;
      }
    } catch (e) {}
    return fallback;
  }
  try {
    if (typeof localStorage !== 'undefined') {
      var raw = localStorage.getItem(key);
      return raw !== null ? JSON.parse(raw) : fallback;
    }
  } catch (e) {}
  return fallback;
}

function setStorage(key, value) {
  if (rt && typeof rt.setStorageSync === 'function') {
    try {
      rt.setStorageSync(key, value);
      return;
    } catch (e) {}
  }
  try {
    if (typeof localStorage !== 'undefined') {
      localStorage.setItem(key, JSON.stringify(value));
    }
  } catch (e) {}
}

// ==================== 真实激励视频广告组件 + 开发态 3 秒模拟兜底 ====================
var rewardedVideoAdInstance = null;
var simAdRunner = null;

function showRewardedVideoAd(opts) {
  var title = (opts && opts.title) || '怀旧道具';
  var onReward = opts && opts.onReward;
  var onCancel = opts && opts.onCancel;
  var startSimFallback = opts && opts.onStartSimulatedAd;

  var unitId = platformName === 'douyin' ? AD_UNIT_IDS.douyin : AD_UNIT_IDS.wechat;
  var isPlaceholderUnit = !unitId || unitId === 'adunit-xxxx' || unitId === 'ttadunit-xxxx';

  // 若已配置真实流量主 adUnitId，优先调用微信/抖音原生激励视频广告组件
  if (rt && !isPlaceholderUnit && typeof rt.createRewardedVideoAd === 'function') {
    try {
      if (!rewardedVideoAdInstance) {
        rewardedVideoAdInstance = rt.createRewardedVideoAd({ adUnitId: unitId });
      }
      var closeHandler = function (res) {
        if (rewardedVideoAdInstance && rewardedVideoAdInstance.offClose) {
          rewardedVideoAdInstance.offClose(closeHandler);
        }
        if (!res || res.isEnded) {
          if (typeof onReward === 'function') onReward();
        } else if (typeof onCancel === 'function') {
          onCancel();
        }
      };
      rewardedVideoAdInstance.onClose(closeHandler);
      rewardedVideoAdInstance
        .show()
        .catch(function () {
          return rewardedVideoAdInstance.load().then(function () {
            return rewardedVideoAdInstance.show();
          });
        })
        .catch(function () {
          if (rewardedVideoAdInstance && rewardedVideoAdInstance.offClose) {
            rewardedVideoAdInstance.offClose(closeHandler);
          }
          if (rt && typeof rt.showToast === 'function') {
            try {
              rt.showToast({ title: '广告暂未就绪，请稍后再试', icon: 'none' });
            } catch (e) {}
          }
          if (typeof onCancel === 'function') onCancel();
        });
      return;
    } catch (e) {
      if (rt && typeof rt.showToast === 'function') {
        try {
          rt.showToast({ title: '广告暂未就绪，请稍后再试', icon: 'none' });
        } catch (err) {}
      }
      if (typeof onCancel === 'function') onCancel();
      return;
    }
  }

  // 开发态 (touristappid) 或无广告位时自动启动 3 秒怀旧电视小剧场兜底
  runDevSimulatedAd(title, startSimFallback, onReward);
}

function runDevSimulatedAd(title, startSimFallback, onReward) {
  if (typeof startSimFallback === 'function') {
    startSimFallback(title, onReward);
    return;
  }
  if (simAdRunner) clearTimeout(simAdRunner);
  simAdRunner = setTimeout(function () {
    simAdRunner = null;
    if (typeof onReward === 'function') onReward();
  }, 3000);
}

// ==================== “为XX省战队拉人助力复活” 5:4 裂变分享卡绘制与转发 ====================
function drawRoundRect(ctx, x, y, w, h, r) {
  var rr = Math.min(r, w / 2, h / 2);
  ctx.beginPath();
  ctx.moveTo(x + rr, y);
  ctx.arcTo(x + w, y, x + w, y + h, rr);
  ctx.arcTo(x + w, y + h, x, y + h, rr);
  ctx.arcTo(x, y + h, x, y, rr);
  ctx.arcTo(x, y, x + w, y, rr);
  ctx.closePath();
}

function buildProvinceShareCardImage(opts) {
  var provName = (opts && opts.provinceName) || '广东队';
  var rank = (opts && opts.rank) || 2;
  var score = (opts && opts.score) || 18420;
  var mode = (opts && opts.mode) || 'revive'; // 'revive' | 'win'

  var cw = 500;
  var ch = 400;
  var card = createOffscreenCanvas(cw, ch);
  var c = card.getContext('2d');

  // 1. 90年代喜庆红金渐变底板
  var grad = c.createLinearGradient(0, 0, 0, ch);
  grad.addColorStop(0, '#ffecd2');
  grad.addColorStop(0.55, '#ffd08a');
  grad.addColorStop(1, '#f59f00');
  c.fillStyle = grad;
  c.fillRect(0, 0, cw, ch);

  // 放射光芒条纹
  c.save();
  c.translate(cw / 2, ch * 0.45);
  for (var i = 0; i < 16; i++) {
    c.rotate((Math.PI * 2) / 16);
    c.fillStyle = 'rgba(255, 255, 255, 0.16)';
    c.beginPath();
    c.moveTo(0, 0);
    c.lineTo(-26, -320);
    c.lineTo(26, -320);
    c.closePath();
    c.fill();
  }
  c.restore();

  // 顶部锦旗横幅
  drawRoundRect(c, 30, 20, cw - 60, 52, 26);
  c.fillStyle = '#d93829';
  c.fill();
  c.lineWidth = 3;
  c.strokeStyle = '#fff3bf';
  c.stroke();

  c.fillStyle = '#fff9db';
  c.font = 'bold 22px sans-serif';
  c.textAlign = 'center';
  c.textBaseline = 'middle';
  c.fillText(
    mode === 'win'
      ? '🏆 全国小卖部人气榜 · 我为家乡 +1 🏪'
      : '🆘 槽位告急！急召老乡进店搭把手',
    cw / 2,
    46
  );

  // 中央大白鹅卡通形象
  c.save();
  c.translate(cw / 2, 185);
  // 白肚皮与脖子
  c.fillStyle = '#ffffff';
  c.strokeStyle = '#5c3010';
  c.lineWidth = 5;
  c.beginPath();
  c.ellipse(0, 26, 68, 48, 0, 0, Math.PI * 2);
  c.fill();
  c.stroke();
  drawRoundRect(c, -24, -56, 48, 68, 24);
  c.fill();
  c.stroke();
  c.beginPath();
  c.arc(0, -56, 38, 0, Math.PI * 2);
  c.fill();
  c.stroke();
  // 红鹅冠
  c.fillStyle = '#f03e2f';
  c.beginPath();
  c.arc(0, -94, 16, 0, Math.PI * 2);
  c.fill();
  c.stroke();
  // 橙扁嘴
  c.fillStyle = '#ff921c';
  c.beginPath();
  c.ellipse(0, -44, 28, 12, 0, 0, Math.PI * 2);
  c.fill();
  c.stroke();
  // 眼睛
  c.fillStyle = '#2b1405';
  c.beginPath();
  c.arc(-15, -62, 5.5, 0, Math.PI * 2);
  c.arc(15, -62, 5.5, 0, Math.PI * 2);
  c.fill();
  // 嘎嘎气泡
  drawRoundRect(c, 52, -92, 126, 38, 19);
  c.fillStyle = '#fff';
  c.fill();
  c.strokeStyle = '#d93829';
  c.lineWidth = 3;
  c.stroke();
  c.fillStyle = '#d93829';
  c.font = 'bold 18px sans-serif';
  c.fillText('为老乡上分!', 115, -73);
  c.restore();

  // 省份排名战报卡
  drawRoundRect(c, 34, 258, cw - 68, 64, 16);
  c.fillStyle = 'rgba(84, 34, 8, 0.88)';
  c.fill();
  c.fillStyle = '#ffe066';
  c.font = 'bold 24px sans-serif';
  c.fillText('🚩 ' + provName + ' · 当前全国 #' + rank + ' (' + score + '🏪)', cw / 2, 290);

  // 底部行动号召按钮图样
  drawRoundRect(c, 85, 336, cw - 170, 46, 23);
  c.fillStyle = '#2f9e44';
  c.fill();
  c.lineWidth = 3;
  c.strokeStyle = '#ffffff';
  c.stroke();
  c.fillStyle = '#ffffff';
  c.font = 'bold 20px sans-serif';
  c.fillText('👉 点击立即进店帮老乡理货上分', cw / 2, 359);

  if (card && typeof card.toTempFilePathSync === 'function') {
    try {
      return card.toTempFilePathSync({
        x: 0,
        y: 0,
        width: cw,
        height: ch,
        destWidth: cw,
        destHeight: ch
      });
    } catch (e) {}
  }
  return '';
}

function initPassiveShareMenu(getShareContext) {
  if (!rt) return;
  try {
    if (typeof rt.showShareMenu === 'function') {
      rt.showShareMenu({
        withShareTicket: true,
        menus: ['shareAppMessage', 'shareTimeline']
      });
    }
    if (typeof rt.onShareAppMessage === 'function') {
      rt.onShareAppMessage(function () {
        var ctxInfo = typeof getShareContext === 'function' ? getShareContext() : {};
        var pName = ctxInfo.provinceName || '广东队';
        var img = buildProvinceShareCardImage({
          provinceName: pName,
          rank: ctxInfo.rank || 2,
          score: ctxInfo.score || 18420,
          mode: 'win'
        });
        return {
          title: '急！快来为【' + pName + '】小卖部冲全国第一！就差你一单啦🏪',
          imageUrl: img || undefined,
          query: 'from=menu&prov=' + encodeURIComponent(pName)
        };
      });
    }
  } catch (e) {}
}

function shareForProvinceRevive(opts, onDone) {
  var pName = (opts && opts.provinceName) || '广东队';
  var rank = (opts && opts.rank) || 2;
  var score = (opts && opts.score) || 18420;
  var mode = (opts && opts.mode) || 'revive';
  var img = buildProvinceShareCardImage({
    provinceName: pName,
    rank: rank,
    score: score,
    mode: mode
  });

  var shareTitle = mode === 'win'
    ? '我在童年杂货铺三星清仓，为【' + pName + '】人气 +1！快来帮本省夺冠🏆'
    : '我在童年杂货铺畅玩翻找理货，为【' + pName + '】上分助威🏪';

  if (rt && typeof rt.shareAppMessage === 'function') {
    try {
      rt.shareAppMessage({
        title: shareTitle,
        imageUrl: img || undefined,
        query: 'brag=1&prov=' + encodeURIComponent(pName)
      });
    } catch (e) {}
  }
}

// ==================== 零外部音频资源 · WebAudio 合成音效引擎 ====================
var audioCtx = null;
var audioDryBus = null;
var audioWetBus = null;
var soundEnabled = getStorage('im9_05_wx_sound', true) !== false;

function jitterPitch(f) {
  return f * (0.96 + Math.random() * 0.08);
}

function ensureAudio() {
  if (!soundEnabled) return null;
  if (!audioCtx) {
    try {
      if (rt && typeof rt.createWebAudioContext === 'function') {
        audioCtx = rt.createWebAudioContext();
      } else if (typeof AudioContext !== 'undefined' || typeof webkitAudioContext !== 'undefined') {
        var AC = typeof AudioContext !== 'undefined' ? AudioContext : webkitAudioContext;
        audioCtx = new AC();
      }
    } catch (e) {
      audioCtx = null;
    }
  }
  if (audioCtx && audioCtx.state === 'suspended' && typeof audioCtx.resume === 'function') {
    try {
      audioCtx.resume();
    } catch (e) {}
  }
  // <800B 26ms glass-jar + wood-counter ConvolverNode (~8% wet)
  if (audioCtx && !audioDryBus && typeof audioCtx.createGain === 'function') {
    try {
      audioDryBus = audioCtx.createGain();
      audioDryBus.gain.value = 0.96;
      audioDryBus.connect(audioCtx.destination);
      if (typeof audioCtx.createConvolver === 'function' && typeof audioCtx.createBuffer === 'function') {
        var sr = audioCtx.sampleRate || 44100;
        var irLen = Math.floor(sr * 0.026);
        var ir = audioCtx.createBuffer(1, irLen, sr);
        var d = ir.getChannelData(0);
        var idx1 = Math.floor(sr * 0.0042);
        var idx2 = Math.floor(sr * 0.0095);
        for (var j = 0; j < irLen; j++) {
          var env = Math.exp((-j / irLen) * 5.0);
          var t = j / sr;
          var val = env * (Math.random() * 2 - 1) * 0.35;
          if (j >= idx1 && j < idx1 + 48) {
            val += 0.35 * Math.sin(2 * Math.PI * 2140 * t) * Math.exp(-(j - idx1) / 14);
          }
          if (j >= idx2 && j < idx2 + 48) {
            val += 0.22 * Math.sin(2 * Math.PI * 3280 * t) * Math.exp(-(j - idx2) / 14);
          }
          d[j] = val;
        }
        var conv = audioCtx.createConvolver();
        conv.buffer = ir;
        audioWetBus = audioCtx.createGain();
        audioWetBus.gain.value = 0.08;
        conv.connect(audioWetBus);
        audioWetBus.connect(audioCtx.destination);
        audioDryBus.connect(conv);
      }
    } catch (e) {
      audioDryBus = null;
    }
  }
  return audioCtx;
}

function playWrapperCloud(pulseCount, durSec, peakGain, hpFreq) {
  var ac = ensureAudio();
  if (!ac || typeof ac.createBuffer !== 'function') return;
  try {
    var sr = ac.sampleRate || 44100;
    var totalLen = Math.max(256, Math.floor(sr * durSec));
    var buf = ac.createBuffer(1, totalLen, sr);
    var ch = buf.getChannelData(0);
    for (var p = 0; p < pulseCount; p++) {
      var pos = Math.floor(Math.random() * Math.max(1, totalLen - Math.floor(sr * 0.0032)));
      var pLen = Math.max(12, Math.floor(sr * (0.001 + Math.random() * 0.002)));
      var amp = 0.25 + Math.random() * 0.75;
      for (var k = 0; k < pLen && (pos + k) < totalLen; k++) {
        ch[pos + k] += (Math.random() * 2 - 1) * amp;
      }
    }
    var src = ac.createBufferSource();
    src.buffer = buf;
    var hp = ac.createBiquadFilter();
    hp.type = 'highpass';
    hp.frequency.setValueAtTime((hpFreq || 2000) * (0.95 + Math.random() * 0.1), ac.currentTime);
    hp.Q.value = 0.7;
    var g = ac.createGain();
    g.gain.setValueAtTime(peakGain || 0.14, ac.currentTime);
    g.gain.exponentialRampToValueAtTime(0.001, ac.currentTime + durSec);
    src.connect(hp);
    hp.connect(g);
    g.connect(audioDryBus || ac.destination);
    src.start(ac.currentTime);
    src.stop(ac.currentTime + durSec + 0.01);
  } catch (e) {}
}

function setSoundEnabled(flag) {
  soundEnabled = !!flag;
  setStorage('im9_05_wx_sound', soundEnabled);
}

function isSoundEnabled() {
  return soundEnabled;
}

function playTone(type, fStart, fEnd, dur, vol, delay) {
  var ac = ensureAudio();
  if (!ac) return;
  try {
    var t0 = ac.currentTime + (delay || 0);
    var osc = ac.createOscillator();
    var g = ac.createGain();
    osc.type = type || 'sine';
    osc.frequency.setValueAtTime(jitterPitch(fStart), t0);
    if (fEnd && fEnd !== fStart) {
      osc.frequency.exponentialRampToValueAtTime(Math.max(40, jitterPitch(fEnd)), t0 + dur);
    }
    g.gain.setValueAtTime(vol || 0.14, t0);
    g.gain.exponentialRampToValueAtTime(0.001, t0 + dur);
    osc.connect(g);
    g.connect(audioDryBus || ac.destination);
    osc.start(t0);
    osc.stop(t0 + dur + 0.01);
  } catch (e) {}
}

var AudioFX = {
  click: function () {
    playTone('triangle', 580, 880, 0.05, 0.12, 0);
  },
  pick: function () {
    playWrapperCloud(9, 0.065, 0.14, 2150);
    playTone('triangle', 185, 92, 0.045, 0.17, 0);
    playTone('sine', 560, 860, 0.075, 0.09, 0.014);
  },
  blocked: function () {
    playTone('sine', 190, 120, 0.08, 0.15, 0);
  },
  rummageLastAt: 0,
  rummage: function (speedNorm) {
    var now = Date.now();
    if (now - this.rummageLastAt < 48) return;
    this.rummageLastAt = now;
    var sn = Math.max(0, Math.min(1, speedNorm || 0.5));
    playWrapperCloud(Math.round(20 + 18 * sn), 0.085 + 0.095 * sn, 0.09 + sn * 0.11, 2000);
    playTone('triangle', 165 + sn * 60, 96, 0.036, 0.06, 0);
  },
  toss: function (isSuper) {
    playTone('sine', 180, isSuper ? 680 : 480, 0.22, 0.16, 0);
    for (var i = 0; i < (isSuper ? 7 : 4); i++) {
      var f = 560 + Math.random() * 680;
      playTone('triangle', f, f * 0.6, 0.045, 0.08, 0.08 + i * 0.035);
    }
  },
  match: function (combo) {
    var mult = Math.pow(1.06, Math.min((combo || 1) - 1, 8));
    var notes = [523.25, 659.25, 783.99, 1046.5];
    for (var i = 0; i < notes.length; i++) {
      playTone(i === 3 ? 'triangle' : 'sine', notes[i] * mult, notes[i] * mult, 0.18, 0.15, i * 0.048);
    }
  },
  honk: function (doubleHonk) {
    playTone('sawtooth', 310, 385, 0.16, 0.18, 0);
    if (doubleHonk !== false) {
      playTone('sawtooth', 340, 420, 0.18, 0.18, 0.19);
    }
  },
  coin: function () {
    playTone('sine', 987.77, 987.77, 0.12, 0.13, 0);
    playTone('sine', 1318.51, 1318.51, 0.16, 0.14, 0.055);
  },
  victory: function () {
    var m = [523.25, 659.25, 783.99, 1046.5];
    for (var i = 0; i < m.length; i++) {
      playTone('triangle', m[i], m[i], i === 3 ? 0.35 : 0.13, 0.18, i * 0.11);
    }
    this.honk(true);
  }
};

// ==================== 云端全国省份排行榜 HTTP 请求（失败静默降级本地） ====================
function requestCloudLeaderboard(callback) {
  if (!CLOUD_API_BASE || !rt || typeof rt.request !== 'function') {
    if (typeof callback === 'function') callback(null);
    return;
  }
  try {
    rt.request({
      url: CLOUD_API_BASE + '/leaderboard/05-goose-market',
      method: 'GET',
      timeout: 3500,
      success: function (res) {
        if (res && res.statusCode === 200 && res.data && res.data.ok) {
          callback(res.data.entries || []);
        } else {
          callback(null);
        }
      },
      fail: function () {
        callback(null);
      }
    });
  } catch (e) {
    if (typeof callback === 'function') callback(null);
  }
}

function submitCloudProvinceScore(provCloudName, delta, themeId, callback) {
  if (!CLOUD_API_BASE || !rt || typeof rt.request !== 'function') {
    if (typeof callback === 'function') callback(null);
    return;
  }
  try {
    rt.request({
      url: CLOUD_API_BASE + '/leaderboard/05-goose-market/score',
      method: 'POST',
      timeout: 3500,
      header: { 'Content-Type': 'application/json' },
      data: {
        entry_key: provCloudName,
        display_name: provCloudName,
        delta: delta || 1,
        absolute_score: null,
        extra: { theme: themeId || 'school_shop', platform: platformName }
      },
      success: function (res) {
        if (res && res.statusCode === 200 && res.data && res.data.ok) {
          if (typeof callback === 'function') callback(res.data.entries || []);
        } else if (typeof callback === 'function') {
          callback(null);
        }
      },
      fail: function () {
        if (typeof callback === 'function') callback(null);
      }
    });
  } catch (e) {
    if (typeof callback === 'function') callback(null);
  }
}

module.exports = {
  platformName: platformName,
  initScreenCanvas: initScreenCanvas,
  createOffscreenCanvas: createOffscreenCanvas,
  bindTouchEvents: bindTouchEvents,
  bindAccelerometerShake: bindAccelerometerShake,
  vibrateShort: vibrateShort,
  getStorage: getStorage,
  setStorage: setStorage,
  showRewardedVideoAd: showRewardedVideoAd,
  initPassiveShareMenu: initPassiveShareMenu,
  shareForProvinceRevive: shareForProvinceRevive,
  drawRoundRect: drawRoundRect,
  setSoundEnabled: setSoundEnabled,
  isSoundEnabled: isSoundEnabled,
  AudioFX: AudioFX,
  requestCloudLeaderboard: requestCloudLeaderboard,
  submitCloudProvinceScore: submitCloudProvinceScore
};
