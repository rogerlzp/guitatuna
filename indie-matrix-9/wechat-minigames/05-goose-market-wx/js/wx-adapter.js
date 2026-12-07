/**
 * 05 抓大鹅·童年小卖部 — 微信(wx) / 抖音(tt) 双端原生小游戏运行时适配层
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
  wechat: '', // 例如 'adunit-xxxxxxxxxxxxxxxx'
  douyin: ''  // 例如 'xxxxxxxxxxxxxx'
};

// 可选：联调本地或线上云排行榜 API 地址（开发工具勾选“不校验合法域名”即可直连本地 SQLite 服务）
var CLOUD_API_BASE = 'http://127.0.0.1:9090/api/v1';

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

  // 若已配置真实流量主 adUnitId，优先调用微信/抖音原生激励视频广告组件
  if (rt && unitId && typeof rt.createRewardedVideoAd === 'function') {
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
          runDevSimulatedAd(title, startSimFallback, onReward);
        });
      return;
    } catch (e) {}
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
      ? '🏆 全国抓鹅战力榜 · 我为家乡 +1 🪿'
      : '🆘 槽位告急！急召老乡助力抓大鹅',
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
  c.fillText('嘎嘎求助攻!', 115, -73);
  c.restore();

  // 省份排名战报卡
  drawRoundRect(c, 34, 258, cw - 68, 64, 16);
  c.fillStyle = 'rgba(84, 34, 8, 0.88)';
  c.fill();
  c.fillStyle = '#ffe066';
  c.font = 'bold 24px sans-serif';
  c.fillText('🚩 ' + provName + ' · 当前全国 #' + rank + ' (' + score + '🪿)', cw / 2, 290);

  // 底部行动号召按钮图样
  drawRoundRect(c, 85, 336, cw - 170, 46, 23);
  c.fillStyle = '#2f9e44';
  c.fill();
  c.lineWidth = 3;
  c.strokeStyle = '#ffffff';
  c.stroke();
  c.fillStyle = '#ffffff';
  c.font = 'bold 20px sans-serif';
  c.fillText('👉 点击立即进店帮老乡抓大鹅', cw / 2, 359);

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
          title: '急！快来为【' + pName + '】抓大鹅冲全国第一！就差你一只啦🪿',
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
    ? '我刚抓出镇店大白鹅，为【' + pName + '】战力 +1！快来帮本省夺冠🏆'
    : '🆘 差一点就抓到压箱底大白鹅！快来为【' + pName + '】助力复活🪿';

  if (rt && typeof rt.shareAppMessage === 'function') {
    try {
      rt.shareAppMessage({
        title: shareTitle,
        imageUrl: img || undefined,
        query: 'assist=1&prov=' + encodeURIComponent(pName)
      });
    } catch (e) {}
  }

  setTimeout(function () {
    if (typeof onDone === 'function') onDone();
  }, 350);
}

// ==================== 零外部音频资源 · WebAudio 合成音效引擎 ====================
var audioCtx = null;
var soundEnabled = getStorage('im9_05_wx_sound', true) !== false;

function ensureAudio() {
  if (!soundEnabled) return null;
  if (!audioCtx) {
    try {
      if (rt && typeof rt.createWebAudioContext === 'function') {
        audioCtx = rt.createWebAudioContext();
      } else if (typeof AudioContext !== 'undefined' || typeof webkitAudioContext !== 'undefined') {
        var AC = AudioContext || webkitAudioContext;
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
  return audioCtx;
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
    osc.frequency.setValueAtTime(fStart, t0);
    if (fEnd && fEnd !== fStart) {
      osc.frequency.exponentialRampToValueAtTime(Math.max(40, fEnd), t0 + dur);
    }
    g.gain.setValueAtTime(vol || 0.14, t0);
    g.gain.exponentialRampToValueAtTime(0.001, t0 + dur);
    osc.connect(g);
    g.connect(ac.destination);
    osc.start(t0);
    osc.stop(t0 + dur + 0.01);
  } catch (e) {}
}

var AudioFX = {
  click: function () {
    playTone('triangle', 580, 880, 0.05, 0.12, 0);
  },
  pick: function () {
    playTone('sine', 340, 760, 0.09, 0.2, 0);
    playTone('triangle', 680, 1120, 0.07, 0.08, 0.02);
  },
  blocked: function () {
    playTone('sine', 190, 120, 0.08, 0.15, 0);
  },
  rummageLastAt: 0,
  rummage: function () {
    var now = Date.now();
    if (now - this.rummageLastAt < 80) return;
    this.rummageLastAt = now;
    var f = 680 + Math.random() * 520;
    playTone('triangle', f, f * 0.65, 0.04, 0.07, 0);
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
  if (!rt || typeof rt.request !== 'function') {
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
  if (!rt || typeof rt.request !== 'function') {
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
