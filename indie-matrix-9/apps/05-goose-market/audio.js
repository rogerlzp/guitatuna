/* global window */
(function () {
  'use strict';

  var STORAGE_KEY = 'im9_05_sound_on';
  var ctx = null;
  var noiseBuffer = null;
  var enabled = true;
  var lastRummageAt = 0;

  try {
    var saved = window.localStorage.getItem(STORAGE_KEY);
    if (saved === '0') {
      enabled = false;
    }
  } catch (e) {
    // ignore storage restriction
  }

  function ensureCtx() {
    if (!enabled) return null;
    if (!ctx) {
      var AC = window.AudioContext || window.webkitAudioContext;
      if (!AC) return null;
      ctx = new AC();
    }
    if (ctx.state === 'suspended') {
      ctx.resume().catch(function () {});
    }
    if (!noiseBuffer && ctx) {
      var len = Math.floor(ctx.sampleRate * 0.25);
      noiseBuffer = ctx.createBuffer(1, len, ctx.sampleRate);
      var data = noiseBuffer.getChannelData(0);
      for (var i = 0; i < len; i++) {
        data[i] = Math.random() * 2 - 1;
      }
    }
    return ctx;
  }

  function setEnabled(val) {
    enabled = !!val;
    try {
      window.localStorage.setItem(STORAGE_KEY, enabled ? '1' : '0');
    } catch (e) {
      // ignore
    }
    if (enabled) ensureCtx();
  }

  function isEnabled() {
    return enabled;
  }

  // 清脆 UI 点击音
  function playClick() {
    var ac = ensureCtx();
    if (!ac) return;
    var now = ac.currentTime;
    var osc = ac.createOscillator();
    var gain = ac.createGain();
    osc.type = 'triangle';
    osc.frequency.setValueAtTime(580, now);
    osc.frequency.exponentialRampToValueAtTime(860, now + 0.045);
    gain.gain.setValueAtTime(0.11, now);
    gain.gain.exponentialRampToValueAtTime(0.001, now + 0.05);
    osc.connect(gain);
    gain.connect(ac.destination);
    osc.start(now);
    osc.stop(now + 0.055);
  }

  // Q弹抓取音
  function playPick() {
    var ac = ensureCtx();
    if (!ac) return;
    var now = ac.currentTime;

    var osc = ac.createOscillator();
    var gain = ac.createGain();
    osc.type = 'sine';
    osc.frequency.setValueAtTime(330, now);
    osc.frequency.exponentialRampToValueAtTime(740, now + 0.085);
    gain.gain.setValueAtTime(0.22, now);
    gain.gain.exponentialRampToValueAtTime(0.001, now + 0.1);
    osc.connect(gain);
    gain.connect(ac.destination);
    osc.start(now);
    osc.stop(now + 0.11);

    // 啵啵泛音
    var osc2 = ac.createOscillator();
    var gain2 = ac.createGain();
    osc2.type = 'triangle';
    osc2.frequency.setValueAtTime(660, now + 0.02);
    osc2.frequency.exponentialRampToValueAtTime(1120, now + 0.08);
    gain2.gain.setValueAtTime(0.09, now + 0.02);
    gain2.gain.exponentialRampToValueAtTime(0.001, now + 0.09);
    osc2.connect(gain2);
    gain2.connect(ac.destination);
    osc2.start(now + 0.02);
    osc2.stop(now + 0.095);
  }

  // 被上层压住轻敲反馈音
  function playBlocked() {
    var ac = ensureCtx();
    if (!ac) return;
    var now = ac.currentTime;
    var osc = ac.createOscillator();
    var gain = ac.createGain();
    osc.type = 'sine';
    osc.frequency.setValueAtTime(195, now);
    osc.frequency.exponentialRampToValueAtTime(125, now + 0.075);
    gain.gain.setValueAtTime(0.16, now);
    gain.gain.exponentialRampToValueAtTime(0.001, now + 0.08);
    osc.connect(gain);
    gain.connect(ac.destination);
    osc.start(now);
    osc.stop(now + 0.085);
  }

  // 杂物哗啦翻动音（手指划拉拨弄时触发）
  function playRummage(speedNorm) {
    var ac = ensureCtx();
    if (!ac || !noiseBuffer) return;
    var nowMs = Date.now();
    if (nowMs - lastRummageAt < 68) return;
    lastRummageAt = nowMs;

    var now = ac.currentTime;
    var vol = Math.min(0.14, 0.04 + (speedNorm || 0.5) * 0.09);

    // 塑料/竹筐摩擦沙沙声
    var src = ac.createBufferSource();
    src.buffer = noiseBuffer;
    var filter = ac.createBiquadFilter();
    filter.type = 'bandpass';
    filter.frequency.setValueAtTime(1100 + Math.random() * 750, now);
    filter.Q.value = 2.6;

    var gain = ac.createGain();
    gain.gain.setValueAtTime(vol, now);
    gain.gain.exponentialRampToValueAtTime(0.001, now + 0.065);

    src.connect(filter);
    filter.connect(gain);
    gain.connect(ac.destination);
    src.start(now);
    src.stop(now + 0.07);

    // 小物件碰撞清脆咔哒粒子
    var knock = ac.createOscillator();
    var kGain = ac.createGain();
    knock.type = 'triangle';
    var baseFreq = 720 + Math.random() * 620;
    knock.frequency.setValueAtTime(baseFreq, now);
    knock.frequency.exponentialRampToValueAtTime(baseFreq * 0.65, now + 0.035);
    kGain.gain.setValueAtTime(vol * 0.8, now);
    kGain.gain.exponentialRampToValueAtTime(0.001, now + 0.04);
    knock.connect(kGain);
    kGain.connect(ac.destination);
    knock.start(now);
    knock.stop(now + 0.045);
  }

  // 颠锅晃动抛起哗啦音效
  function playWokToss(isSuper) {
    var ac = ensureCtx();
    if (!ac) return;
    var now = ac.currentTime;

    // 向上抛起呼啸声
    var whoosh = ac.createOscillator();
    var wGain = ac.createGain();
    whoosh.type = 'sine';
    whoosh.frequency.setValueAtTime(180, now);
    whoosh.frequency.exponentialRampToValueAtTime(isSuper ? 680 : 480, now + 0.2);
    wGain.gain.setValueAtTime(0.18, now);
    wGain.gain.exponentialRampToValueAtTime(0.001, now + 0.24);
    whoosh.connect(wGain);
    wGain.connect(ac.destination);
    whoosh.start(now);
    whoosh.stop(now + 0.25);

    // 落回竹筐连续碰撞颗粒
    var count = isSuper ? 10 : 6;
    for (var i = 0; i < count; i++) {
      var t = now + 0.1 + i * 0.032 + Math.random() * 0.015;
      var osc = ac.createOscillator();
      var g = ac.createGain();
      osc.type = 'triangle';
      var f = 580 + Math.random() * 760;
      osc.frequency.setValueAtTime(f, t);
      osc.frequency.exponentialRampToValueAtTime(f * 0.58, t + 0.04);
      g.gain.setValueAtTime(0.09, t);
      g.gain.exponentialRampToValueAtTime(0.001, t + 0.045);
      osc.connect(g);
      g.connect(ac.destination);
      osc.start(t);
      osc.stop(t + 0.05);
    }
  }

  // 三消爆炸欢呼音（随连击升调）
  function playMatch(combo) {
    var ac = ensureCtx();
    if (!ac) return;
    var now = ac.currentTime;
    var mult = Math.pow(1.065, Math.min((combo || 1) - 1, 9));
    var notes = [523.25, 659.25, 783.99, 1046.5];

    // 爆炸清脆啵声
    if (noiseBuffer) {
      var pop = ac.createBufferSource();
      pop.buffer = noiseBuffer;
      var hp = ac.createBiquadFilter();
      hp.type = 'highpass';
      hp.frequency.value = 1400;
      var pGain = ac.createGain();
      pGain.gain.setValueAtTime(0.16, now);
      pGain.gain.exponentialRampToValueAtTime(0.001, now + 0.09);
      pop.connect(hp);
      hp.connect(pGain);
      pGain.connect(ac.destination);
      pop.start(now);
      pop.stop(now + 0.095);
    }

    // 欢快星星琶音
    for (var i = 0; i < notes.length; i++) {
      var t = now + i * 0.048;
      var osc = ac.createOscillator();
      var gain = ac.createGain();
      osc.type = i === notes.length - 1 ? 'triangle' : 'sine';
      osc.frequency.setValueAtTime(notes[i] * mult, t);
      gain.gain.setValueAtTime(0.17, t);
      gain.gain.exponentialRampToValueAtTime(0.001, t + 0.2);
      osc.connect(gain);
      gain.connect(ac.destination);
      osc.start(t);
      osc.stop(t + 0.21);
    }
  }

  // 仿真大白鹅“嘎—嘎—！”鼻音共振峰合成
  function singleHonkAt(ac, startTime, pitchScale) {
    var osc = ac.createOscillator();
    osc.type = 'sawtooth';
    var base = 315 * (pitchScale || 1);
    osc.frequency.setValueAtTime(base * 0.92, startTime);
    osc.frequency.linearRampToValueAtTime(base * 1.24, startTime + 0.055);
    osc.frequency.linearRampToValueAtTime(base * 0.86, startTime + 0.19);

    var f1 = ac.createBiquadFilter();
    f1.type = 'bandpass';
    f1.frequency.setValueAtTime(720, startTime);
    f1.Q.value = 3.2;

    var f2 = ac.createBiquadFilter();
    f2.type = 'peaking';
    f2.frequency.setValueAtTime(1520, startTime);
    f2.gain.value = 10;

    var gain = ac.createGain();
    gain.gain.setValueAtTime(0.001, startTime);
    gain.gain.linearRampToValueAtTime(0.28, startTime + 0.025);
    gain.gain.exponentialRampToValueAtTime(0.001, startTime + 0.21);

    osc.connect(f1);
    f1.connect(f2);
    f2.connect(gain);
    gain.connect(ac.destination);
    osc.start(startTime);
    osc.stop(startTime + 0.22);
  }

  function playGooseHonk(doubleHonk) {
    var ac = ensureCtx();
    if (!ac) return;
    var now = ac.currentTime;
    singleHonkAt(ac, now, 1.0);
    if (doubleHonk !== false) {
      singleHonkAt(ac, now + 0.21, 1.12);
    }
  }

  // 通关抓鹅庆典号角
  function playVictory() {
    var ac = ensureCtx();
    if (!ac) return;
    var now = ac.currentTime;
    var melody = [
      [523.25, 0.0, 0.13],
      [659.25, 0.11, 0.13],
      [783.99, 0.22, 0.13],
      [1046.5, 0.34, 0.36],
      [783.99, 0.52, 0.14],
      [1046.5, 0.66, 0.45]
    ];
    for (var i = 0; i < melody.length; i++) {
      var n = melody[i];
      var osc = ac.createOscillator();
      var g = ac.createGain();
      osc.type = 'triangle';
      osc.frequency.setValueAtTime(n[0], now + n[1]);
      g.gain.setValueAtTime(0.2, now + n[1]);
      g.gain.exponentialRampToValueAtTime(0.001, now + n[1] + n[2]);
      osc.connect(g);
      g.connect(ac.destination);
      osc.start(now + n[1]);
      osc.stop(now + n[1] + n[2] + 0.02);
    }
    singleHonkAt(ac, now + 0.38, 1.04);
    singleHonkAt(ac, now + 0.62, 1.16);
  }

  // 满槽预警/失败音
  function playFail() {
    var ac = ensureCtx();
    if (!ac) return;
    var now = ac.currentTime;
    var notes = [330, 277, 220];
    for (var i = 0; i < notes.length; i++) {
      var t = now + i * 0.13;
      var osc = ac.createOscillator();
      var g = ac.createGain();
      osc.type = 'sawtooth';
      osc.frequency.setValueAtTime(notes[i], t);
      osc.frequency.linearRampToValueAtTime(notes[i] * 0.88, t + 0.12);
      g.gain.setValueAtTime(0.11, t);
      g.gain.exponentialRampToValueAtTime(0.001, t + 0.14);
      osc.connect(g);
      g.connect(ac.destination);
      osc.start(t);
      osc.stop(t + 0.15);
    }
  }

  // 怀旧游戏币叮当入账音
  function playCoin() {
    var ac = ensureCtx();
    if (!ac) return;
    var now = ac.currentTime;
    var freqs = [987.77, 1318.51];
    for (var i = 0; i < freqs.length; i++) {
      var t = now + i * 0.055;
      var osc = ac.createOscillator();
      var g = ac.createGain();
      osc.type = 'sine';
      osc.frequency.setValueAtTime(freqs[i], t);
      g.gain.setValueAtTime(0.14, t);
      g.gain.exponentialRampToValueAtTime(0.001, t + 0.16);
      osc.connect(g);
      g.connect(ac.destination);
      osc.start(t);
      osc.stop(t + 0.17);
    }
  }

  // 小卖部设施装修升级欢快音效
  function playUpgrade() {
    var ac = ensureCtx();
    if (!ac) return;
    var now = ac.currentTime;
    var notes = [523.25, 659.25, 783.99, 1046.5, 1318.51];
    for (var i = 0; i < notes.length; i++) {
      var t = now + i * 0.052;
      var osc = ac.createOscillator();
      var g = ac.createGain();
      osc.type = 'triangle';
      osc.frequency.setValueAtTime(notes[i], t);
      g.gain.setValueAtTime(0.18, t);
      g.gain.exponentialRampToValueAtTime(0.001, t + 0.22);
      osc.connect(g);
      g.connect(ac.destination);
      osc.start(t);
      osc.stop(t + 0.23);
    }
  }

  window.GooseAudio = {
    ensureCtx: ensureCtx,
    setEnabled: setEnabled,
    isEnabled: isEnabled,
    playClick: playClick,
    playPick: playPick,
    playBlocked: playBlocked,
    playRummage: playRummage,
    playWokToss: playWokToss,
    playMatch: playMatch,
    playGooseHonk: playGooseHonk,
    playVictory: playVictory,
    playFail: playFail,
    playCoin: playCoin,
    playUpgrade: playUpgrade
  };
})();
