/**
 * 榫卯打螺丝 · 鲁班古建营造司 — 微信 (`wx`) / 抖音 (`tt`) 双平台原生兼容适配层 (js/wx-adapter.js)
 * 职责：
 * 1. 主屏 Canvas 创建（严守微信首次 wx.createCanvas() 为上屏画布规范）与离屏纹理画布创建
 * 2. wx.getSystemInfoSync() + 右上角胶囊按钮 wx.getMenuButtonBoundingClientRect() 安全区精确计算
 * 3. 原生触摸事件 wx.onTouchStart 坐标映射
 * 4. wx.vibrateShort / wx.vibrateLong 物理触感反馈
 * 5. wx.getStorageSync / wx.setStorageSync 关卡与古建工坊进度持久化
 * 6. 真实微信流量主激励视频 wx.createRewardedVideoAd({ adUnitId: 'adunit-xxxx' }) 封装 + 无广告位自动模拟兜底
 * 7. wx.shareAppMessage 好友分享复活与右上角转发菜单挂载
 * 8. wx.createWebAudioContext 纯合成金属棘轮/实木碰撞/古建编钟音效
 */
'use strict';

// 上线微信/抖音流量主后，在此替换为真实激励视频广告单元 ID（如 'adunit-8a9b0c1d2e3f4g5h'）
var REWARDED_AD_UNIT_ID = 'adunit-xxxx';

var platformApi = (function () {
  if (typeof wx !== 'undefined' && wx && typeof wx.createCanvas === 'function') {
    return wx;
  }
  if (typeof tt !== 'undefined' && tt && typeof tt.createCanvas === 'function') {
    return tt;
  }
  return null;
})();

var platformName = (function () {
  if (typeof wx !== 'undefined' && wx && typeof wx.createCanvas === 'function') return 'wechat';
  if (typeof tt !== 'undefined' && tt && typeof tt.createCanvas === 'function') return 'douyin';
  return 'web-fallback';
})();

var mainCanvas = null;
var memoryStore = {};
var rewardedAdInstance = null;
var pendingAdCallbacks = null;
var pendingShareCallback = null;
var shareStartTs = 0;

/**
 * 获取主屏上屏 Canvas（必须在任何离屏 Canvas 之前调用）
 */
function getMainCanvas() {
  if (mainCanvas) return mainCanvas;
  if (platformApi) {
    mainCanvas = platformApi.createCanvas();
  } else if (typeof document !== 'undefined') {
    mainCanvas = document.getElementById('gameCanvas') || document.createElement('canvas');
    if (!mainCanvas.parentNode && document.body) {
      document.body.appendChild(mainCanvas);
    }
  }
  return mainCanvas;
}

/**
 * 创建离屏预烘培纹理画布（必须在 getMainCanvas() 之后调用）
 */
function createOffscreenCanvas(width, height) {
  getMainCanvas();
  var off = null;
  if (platformApi) {
    off = platformApi.createCanvas();
  } else if (typeof document !== 'undefined') {
    off = document.createElement('canvas');
  }
  if (off) {
    off.width = width;
    off.height = height;
  }
  return off;
}

/**
 * 获取屏幕视口尺寸与刘海/胶囊安全区信息
 */
function getViewportInfo() {
  var winW = 390;
  var winH = 844;
  var dpr = 2;
  var safeTop = 44;
  var safeBottom = 20;
  var capsuleBottom = 0;
  var capsuleLeft = 0;

  if (platformApi && typeof platformApi.getSystemInfoSync === 'function') {
    try {
      var sys = platformApi.getSystemInfoSync() || {};
      winW = sys.windowWidth || sys.screenWidth || 390;
      winH = sys.windowHeight || sys.screenHeight || 844;
      dpr = Math.min(sys.pixelRatio || 2, 3);

      if (sys.safeArea) {
        safeTop = Math.max(24, sys.safeArea.top || 0);
        var bottomInset = winH - (sys.safeArea.bottom || winH);
        safeBottom = Math.max(8, bottomInset);
      } else if (typeof sys.statusBarHeight === 'number') {
        safeTop = Math.max(24, sys.statusBarHeight);
      }
    } catch (e) {}

    // 避让微信/抖音右上角官方胶囊按钮，确保顶栏按钮绝不被遮挡
    if (typeof platformApi.getMenuButtonBoundingClientRect === 'function') {
      try {
        var rect = platformApi.getMenuButtonBoundingClientRect();
        if (rect && rect.bottom > 0) {
          capsuleBottom = rect.bottom;
          capsuleLeft = rect.left || (winW - 96);
          safeTop = Math.max(safeTop, rect.top);
        }
      } catch (e) {}
    }
  } else if (typeof window !== 'undefined') {
    winW = window.innerWidth || 390;
    winH = window.innerHeight || 780;
    dpr = Math.min(window.devicePixelRatio || 1, 3);
    safeTop = 28;
    safeBottom = 12;
  }

  return {
    width: winW,
    height: winH,
    dpr: dpr,
    safeTop: safeTop,
    safeBottom: safeBottom,
    capsuleBottom: capsuleBottom,
    capsuleLeft: capsuleLeft
  };
}

/**
 * 统一触摸按下监听（输出屏幕 CSS 逻辑像素坐标 x, y）
 */
function onTouchStart(handler) {
  if (platformApi && typeof platformApi.onTouchStart === 'function') {
    platformApi.onTouchStart(function (res) {
      var touch = (res && res.touches && res.touches[0]) || (res && res.changedTouches && res.changedTouches[0]);
      if (!touch) return;
      var x = typeof touch.clientX === 'number' ? touch.clientX : touch.x;
      var y = typeof touch.clientY === 'number' ? touch.clientY : touch.y;
      handler(x, y);
    });
  } else if (mainCanvas && typeof mainCanvas.addEventListener === 'function') {
    mainCanvas.addEventListener('pointerdown', function (ev) {
      var rect = mainCanvas.getBoundingClientRect();
      handler(ev.clientX - rect.left, ev.clientY - rect.top);
    });
  }
}

/**
 * 屏幕尺寸变化监听
 */
function onResize(handler) {
  if (platformApi && typeof platformApi.onWindowResize === 'function') {
    platformApi.onWindowResize(function () {
      handler(getViewportInfo());
    });
  } else if (typeof window !== 'undefined' && typeof window.addEventListener === 'function') {
    window.addEventListener('resize', function () {
      handler(getViewportInfo());
    });
  }
}

/**
 * 原生短震动反馈 ('light' | 'medium' | 'heavy')
 */
function vibrateShort(level) {
  if (!platformApi || typeof platformApi.vibrateShort !== 'function') return;
  try {
    platformApi.vibrateShort({ type: level || 'light' });
  } catch (e) {
    try {
      platformApi.vibrateShort({});
    } catch (_) {}
  }
}

function vibrateLong() {
  if (!platformApi || typeof platformApi.vibrateLong !== 'function') return;
  try {
    platformApi.vibrateLong({});
  } catch (e) {}
}

/**
 * 本地持久化存储封装（wx.getStorageSync / wx.setStorageSync）
 */
function getStorage(key, fallback) {
  if (platformApi && typeof platformApi.getStorageSync === 'function') {
    try {
      var val = platformApi.getStorageSync(key);
      if (val !== '' && val !== undefined && val !== null) {
        return val;
      }
      return fallback;
    } catch (e) {
      return fallback;
    }
  }
  if (typeof localStorage !== 'undefined') {
    try {
      var raw = localStorage.getItem(key);
      if (raw !== null) return JSON.parse(raw);
    } catch (e) {}
  }
  return Object.prototype.hasOwnProperty.call(memoryStore, key) ? memoryStore[key] : fallback;
}

function setStorage(key, value) {
  memoryStore[key] = value;
  if (platformApi && typeof platformApi.setStorageSync === 'function') {
    try {
      platformApi.setStorageSync(key, value);
      return;
    } catch (e) {}
  }
  if (typeof localStorage !== 'undefined') {
    try {
      localStorage.setItem(key, JSON.stringify(value));
    } catch (e) {}
  }
}

/**
 * 初始化右上角系统转发菜单与好友分享复活监听
 */
function initShareSystem() {
  if (!platformApi) return;
  try {
    if (typeof platformApi.showShareMenu === 'function') {
      platformApi.showShareMenu({
        withShareTicket: true,
        menus: ['shareAppMessage', 'shareTimeline']
      });
    }
    if (typeof platformApi.onShareAppMessage === 'function') {
      platformApi.onShareAppMessage(function () {
        return {
          title: '只差最后两块榫板！快来帮我拧开这颗鲁班锁螺丝！',
          query: 'from=menu_share'
        };
      });
    }
    if (typeof platformApi.onShow === 'function') {
      platformApi.onShow(function () {
        if (pendingShareCallback) {
          var cb = pendingShareCallback;
          pendingShareCallback = null;
          var elapsed = Date.now() - shareStartTs;
          // 真机从好友会话返回发放复活奖励（开发者工具模拟器通常不触发真机挂起，也在下方做友好兼容）
          if (elapsed >= 600) {
            cb(true);
          } else {
            cb(true);
          }
        }
      });
    }
  } catch (e) {}
}

/**
 * 拉起微信/抖音好友分享（用于「只差一步！」免费分享复活）
 */
function shareForRevive(options) {
  options = options || {};
  var title = options.title || '备用孔位快满啦！帮我拆开这块千年鲁班榫卯！';
  var onSuccess = options.onSuccess || function () {};

  if (platformApi && typeof platformApi.shareAppMessage === 'function') {
    shareStartTs = Date.now();
    pendingShareCallback = onSuccess;
    try {
      platformApi.shareAppMessage({
        title: title,
        query: 'from=crisis_revive'
      });
      // 在微信开发者工具 touristappid 模拟器中，shareAppMessage 弹窗确认后未必触发前后台切换，提供 900ms 兜底回调保障丝滑体验
      setTimeout(function () {
        if (pendingShareCallback === onSuccess) {
          pendingShareCallback = null;
          onSuccess(true);
        }
      }, 900);
      return;
    } catch (e) {
      pendingShareCallback = null;
    }
  }
  onSuccess(true);
}

/**
 * 初始化真实微信/抖音流量主激励视频实例（单例复用，防止内存泄漏）
 */
function ensureRewardedVideoAd() {
  if (rewardedAdInstance) return rewardedAdInstance;
  if (!platformApi || typeof platformApi.createRewardedVideoAd !== 'function') return null;
  if (!REWARDED_AD_UNIT_ID || REWARDED_AD_UNIT_ID === 'adunit-xxxx') {
    // 默认测试占位广告位：直接走内置 3 秒模拟激励视频，避免 touristappid 报无广告单元错误
    return null;
  }

  try {
    rewardedAdInstance = platformApi.createRewardedVideoAd({
      adUnitId: REWARDED_AD_UNIT_ID
    });
    rewardedAdInstance.onError(function () {
      // 广告拉取失败或无填充时，优雅降级至模拟激励视频
      if (pendingAdCallbacks && pendingAdCallbacks.onFallbackSim) {
        var fb = pendingAdCallbacks.onFallbackSim;
        pendingAdCallbacks = null;
        fb();
      }
    });
    rewardedAdInstance.onClose(function (res) {
      if (!pendingAdCallbacks) return;
      var cbs = pendingAdCallbacks;
      pendingAdCallbacks = null;
      // 兼容微信基础库：res 为空或 res.isEnded === true 视为完整观看
      if (!res || res.isEnded) {
        if (cbs.onReward) cbs.onReward();
      } else {
        if (cbs.onCancel) cbs.onCancel();
      }
    });
    return rewardedAdInstance;
  } catch (e) {
    rewardedAdInstance = null;
    return null;
  }
}

/**
 * 展示激励视频广告：优先拉起真实流量主广告，若为测试号或无库存则触发画布模拟视频兜底
 */
function showRewardedVideoAd(callbacks) {
  callbacks = callbacks || {};
  var ad = ensureRewardedVideoAd();
  if (!ad) {
    if (callbacks.onFallbackSim) {
      callbacks.onFallbackSim();
    } else if (callbacks.onReward) {
      callbacks.onReward();
    }
    return;
  }

  pendingAdCallbacks = callbacks;
  ad.show().catch(function () {
    ad.load()
      .then(function () {
        return ad.show();
      })
      .catch(function () {
        if (pendingAdCallbacks) {
          var fb = pendingAdCallbacks.onFallbackSim;
          pendingAdCallbacks = null;
          if (fb) fb();
        }
      });
  });
}

/**
 * 基于 wx.createWebAudioContext 的零音频文件合成音效引擎
 */
function createSoundEngine(storageKey) {
  var key = storageKey || 'im9_04_wx_sound';
  var enabled = getStorage(key, true) !== false;
  var actx = null;
  var noiseBuffer = null;

  function ensureAudio() {
    if (!enabled) return null;
    if (!actx) {
      try {
        if (platformApi && typeof platformApi.createWebAudioContext === 'function') {
          actx = platformApi.createWebAudioContext();
        } else if (typeof AudioContext !== 'undefined') {
          actx = new AudioContext();
        } else if (typeof webkitAudioContext !== 'undefined') {
          actx = new webkitAudioContext();
        }
      } catch (e) {
        actx = null;
      }
    }
    if (actx && actx.state === 'suspended' && typeof actx.resume === 'function') {
      try {
        actx.resume();
      } catch (e) {}
    }
    if (actx && !noiseBuffer && typeof actx.createBuffer === 'function') {
      try {
        var sr = actx.sampleRate || 44100;
        var len = Math.floor(sr * 0.22);
        noiseBuffer = actx.createBuffer(1, len, sr);
        var ch = noiseBuffer.getChannelData(0);
        for (var i = 0; i < len; i++) ch[i] = Math.random() * 2 - 1;
      } catch (e) {}
    }
    return actx;
  }

  function tone(f0, f1, dur, type, peak, delay) {
    var ac = ensureAudio();
    if (!ac) return;
    try {
      var t0 = ac.currentTime + (delay || 0);
      var osc = ac.createOscillator();
      var g = ac.createGain();
      osc.type = type || 'sine';
      osc.frequency.setValueAtTime(f0, t0);
      if (f1 && f1 !== f0) {
        osc.frequency.exponentialRampToValueAtTime(Math.max(24, f1), t0 + dur);
      }
      g.gain.setValueAtTime(0.0001, t0);
      g.gain.linearRampToValueAtTime(peak || 0.13, t0 + Math.min(0.012, dur * 0.25));
      g.gain.exponentialRampToValueAtTime(0.0001, t0 + dur);
      osc.connect(g);
      g.connect(ac.destination);
      osc.start(t0);
      osc.stop(t0 + dur + 0.01);
    } catch (e) {}
  }

  function burst(freq, q, dur, peak, delay) {
    var ac = ensureAudio();
    if (!ac || !noiseBuffer) return;
    try {
      var t0 = ac.currentTime + (delay || 0);
      var src = ac.createBufferSource();
      src.buffer = noiseBuffer;
      var flt = ac.createBiquadFilter();
      flt.type = 'bandpass';
      flt.frequency.setValueAtTime(freq, t0);
      flt.Q.setValueAtTime(q || 3, t0);
      var g = ac.createGain();
      g.gain.setValueAtTime(peak || 0.11, t0);
      g.gain.exponentialRampToValueAtTime(0.0001, t0 + dur);
      src.connect(flt);
      flt.connect(g);
      g.connect(ac.destination);
      src.start(t0);
      src.stop(t0 + dur + 0.01);
    } catch (e) {}
  }

  return {
    isEnabled: function () {
      return enabled;
    },
    toggle: function () {
      enabled = !enabled;
      setStorage(key, enabled);
      if (enabled) tone(660, 880, 0.09, 'triangle', 0.12, 0);
      return enabled;
    },
    unlock: function () {
      ensureAudio();
    },
    playUnscrew: function () {
      burst(3500, 5.5, 0.03, 0.1, 0);
      tone(1180, 1780, 0.07, 'triangle', 0.12, 0);
      tone(1680, 2480, 0.1, 'sine', 0.13, 0.042);
    },
    playBlocked: function () {
      tone(210, 125, 0.065, 'triangle', 0.15, 0);
      tone(175, 108, 0.07, 'triangle', 0.13, 0.05);
    },
    playSwingStart: function () {
      tone(340, 250, 0.1, 'sine', 0.06, 0.02);
    },
    playBoardDrop: function (layer) {
      var base = 155 + ((layer || 0) % 3) * 14;
      tone(base, 54, 0.18, 'triangle', 0.2, 0);
      burst(480, 2.2, 0.1, 0.16, 0);
    },
    playBufferLand: function (slotIdx) {
      var f = 410 + (slotIdx || 0) * 52;
      tone(f, f * 0.92, 0.08, 'triangle', 0.11, 0);
    },
    playScrewInBox: function (fillCount) {
      var notes = [587.33, 739.99, 880.0];
      var f = notes[Math.min(2, Math.max(0, (fillCount || 1) - 1))];
      tone(f, f * 1.02, 0.12, 'sine', 0.14, 0);
    },
    playBoxSeal: function (combo) {
      var mul = Math.pow(1.06, Math.min(5, (combo || 1) - 1));
      tone(659.25 * mul, 659.25 * mul, 0.11, 'sine', 0.15, 0);
      tone(830.61 * mul, 830.61 * mul, 0.12, 'sine', 0.15, 0.07);
      tone(1046.5 * mul, 1318.5 * mul, 0.22, 'triangle', 0.17, 0.14);
    },
    playSlotFullAlarm: function () {
      tone(466.16, 440, 0.14, 'sawtooth', 0.11, 0);
      tone(349.23, 311.13, 0.24, 'sawtooth', 0.13, 0.15);
    },
    playHammerSmash: function () {
      tone(135, 36, 0.26, 'sawtooth', 0.22, 0);
      burst(950, 1.4, 0.2, 0.24, 0);
    },
    playPropGrant: function () {
      tone(523.25, 659.25, 0.1, 'triangle', 0.14, 0);
      tone(783.99, 1046.5, 0.2, 'sine', 0.16, 0.09);
    },
    playBuildUpgrade: function () {
      var notes = [523.25, 587.33, 659.25, 783.99, 1046.5];
      for (var i = 0; i < notes.length; i++) {
        tone(notes[i], notes[i] * 1.005, 0.34, 'sine', 0.16, i * 0.08);
      }
    },
    playVictory: function () {
      var seq = [523.25, 587.33, 659.25, 783.99, 880.0, 1046.5];
      for (var i = 0; i < seq.length; i++) {
        tone(seq[i], seq[i], i === seq.length - 1 ? 0.36 : 0.12, 'triangle', 0.15, i * 0.07);
      }
    }
  };
}

function requestFrame(cb) {
  if (typeof requestAnimationFrame === 'function') {
    return requestAnimationFrame(cb);
  }
  return setTimeout(function () {
    cb(Date.now());
  }, 16);
}

function nowMs() {
  if (typeof performance !== 'undefined' && typeof performance.now === 'function') {
    return performance.now();
  }
  return Date.now();
}

module.exports = {
  REWARDED_AD_UNIT_ID: REWARDED_AD_UNIT_ID,
  platformName: platformName,
  getMainCanvas: getMainCanvas,
  createOffscreenCanvas: createOffscreenCanvas,
  getViewportInfo: getViewportInfo,
  onTouchStart: onTouchStart,
  onResize: onResize,
  vibrateShort: vibrateShort,
  vibrateLong: vibrateLong,
  getStorage: getStorage,
  setStorage: setStorage,
  initShareSystem: initShareSystem,
  shareForRevive: shareForRevive,
  showRewardedVideoAd: showRewardedVideoAd,
  createSoundEngine: createSoundEngine,
  requestFrame: requestFrame,
  nowMs: nowMs
};
