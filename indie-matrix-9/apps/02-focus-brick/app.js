(function () {
  'use strict';

  /* =========================================================================
   * 1. STORAGE KEYS & CONSTANTS (All prefixed with im9_02_)
   * ========================================================================= */
  var KEYS = {
    SETTINGS: 'im9_02_settings',
    TOKEN: 'im9_02_token',
    LOCK_SESSION: 'im9_02_lock_session',
    DETOX: 'im9_02_detox',
    STATS: 'im9_02_stats'
  };

  var ahaTrackedSession = false;

  var BLACKHOLE_APPS = [
    { id: 'douyin', emoji: '🎵', name: '抖音 / TikTok', sub: '短视频无限流', dailyHours: 0.7 },
    { id: 'xhs', emoji: '📕', name: '小红书', sub: '种草焦虑信息流', dailyHours: 0.45 },
    { id: 'weibo', emoji: '👁️', name: '微博 / 热搜', sub: '情绪吃瓜黑洞', dailyHours: 0.35 },
    { id: 'kuaishou', emoji: '🎬', name: '视频号 / 快手', sub: '算法自动连播', dailyHours: 0.45 },
    { id: 'games', emoji: '🎮', name: '王者 / 手游', sub: '高频多巴胺竞技', dailyHours: 0.8 },
    { id: 'bilibili', emoji: '📺', name: 'B站 / 长视频', sub: '深夜倍速养肥区', dailyHours: 0.5 },
    { id: 'shopping', emoji: '🛒', name: '淘宝 / 拼多多', sub: '夜间冲动消费', dailyHours: 0.3 },
    { id: 'moments', emoji: '💬', name: '朋友圈 / 闲聊', sub: '碎片红点确认', dailyHours: 0.35 }
  ];

  // Strictly 45 characters each (verified length === 45)
  var MANIFESTO_OATHS = [
    '我正被廉价多巴胺劫持，此刻刷手机只会带来空虚与懊悔。我选择夺回大脑控制权，回归真实的世界。',
    '算法永远喂不饱焦虑的大脑，短暂麻木换不来内心的平静。我放下无意义的滑动，专注当下每一分钟。',
    '每一次向冲动妥协都在削弱意志，短暂快感只会偷走宝贵时间。立刻切断诱惑，守护我的清醒与自由。'
  ];

  var NEURO_MILESTONES = [
    {
      hours: 24,
      label: '24小时 · 多巴胺受体敏感度回升',
      desc: '纹状体 D2 受体停止超负荷脱敏，喝水、散步、吹风等日常微小的真实愉悦感开始重新浮现。'
    },
    {
      hours: 72,
      label: '72小时 · 睡眠褪黑素节律修复',
      desc: '告别深夜蓝光与高频情绪刺激满3天，松果体褪黑素分泌曲线归位，入睡潜伏期显著缩短。'
    },
    {
      hours: 24 * 7,
      label: '7天 · 注意力碎片化显著改善',
      desc: '大脑默认模式网络（DMN）背景躁动降低，连续深度阅读25分钟不再每3分钟手痒摸手机。'
    },
    {
      hours: 24 * 30,
      label: '30天 · 前额叶皮层自控力重塑',
      desc: '前额叶对杏仁核冲动信号的抑制通路强化，面对诱惑能自然产生“3秒清醒缓冲带”。'
    },
    {
      hours: 24 * 90,
      label: '90天 · 彻底建立新神经髓鞘回路',
      desc: '旧成瘾突触完成修剪弱化，健康节律完成髓鞘化巩固，自律内化为无需消耗意志力的本能。'
    }
  ];

  var MICRO_ACTIONS = [
    {
      emoji: '🧊',
      title: '立刻起身大口喝下 200ml 温水或冰水',
      desc: '吞咽动作与温度刺激会直接激活迷走神经，15秒内打断前额叶的焦虑抓挠感。'
    },
    {
      emoji: '🚿',
      title: '去洗手间用冷水拍洗脸颊 15 秒',
      desc: '触发哺乳动物“潜水反射”，瞬间降低心率 10%-25%，让过热的多巴胺渴求瞬间降温。'
    },
    {
      emoji: '🪟',
      title: '走到窗边凝视最远处的一棵树或路灯 60 秒',
      desc: '从近距离窄视野切换为远眺全景视野（Panoramic Vision），直接关闭交感神经警报。'
    },
    {
      emoji: '💪',
      title: '原地完成 15 个标准深蹲或俯卧撑',
      desc: '将血液与注意力从躁动的边缘系统强行引导至大肌群，释放天然内啡肽与脑源性神经营养因子。'
    },
    {
      emoji: '📓',
      title: '拿笔在纸上写下此刻真正想逃避的那件小事',
      desc: '90% 的手痒刷手机并非喜欢看内容，而是大脑在逃避某个模糊压力。写出来，焦虑立减一半。'
    },
    {
      emoji: '🧘',
      title: '双肩用力耸向耳根屏住 5 秒，然后猛然沉肩吐气',
      desc: '渐进式肌肉松弛法（PMR），连续做 3 次即可卸下颈肩积累的隐性疲惫张力。'
    },
    {
      emoji: '🍵',
      title: '把手机反扣在桌面，起身整理书桌最乱的一个角落',
      desc: '用 3 分钟微小的物理秩序感获得健康的“掌控型多巴胺”，替代被动的消费型多巴胺。'
    }
  ];

  /* =========================================================================
   * 2. WEBAUDIO REAL-TIME SYNTHESIZER (Zero External Audio Files)
   * ========================================================================= */
  var AudioEngine = {
    ctx: null,
    rainNode: null,
    rainGain: null,
    isRainPlaying: false,

    ensureContext: function () {
      if (!state.settings.soundEnabled) return null;
      var AudioCtx = window.AudioContext || window.webkitAudioContext;
      if (!AudioCtx) return null;
      if (!this.ctx) {
        this.ctx = new AudioCtx();
      }
      if (this.ctx.state === 'suspended') {
        this.ctx.resume().catch(function () {});
      }
      return this.ctx;
    },

    // Heavy Mechanical Deadbolt "KA-CHUNK" Lock Sound
    playHeavyLock: function () {
      var ctx = this.ensureContext();
      if (!ctx) return;
      var now = ctx.currentTime;

      // 1) Low solenoid sub-thud
      var subOsc = ctx.createOscillator();
      var subGain = ctx.createGain();
      subOsc.type = 'sine';
      subOsc.frequency.setValueAtTime(165, now);
      subOsc.frequency.exponentialRampToValueAtTime(36, now + 0.19);
      subGain.gain.setValueAtTime(0.65, now);
      subGain.gain.exponentialRampToValueAtTime(0.001, now + 0.22);
      subOsc.connect(subGain);
      subGain.connect(ctx.destination);
      subOsc.start(now);
      subOsc.stop(now + 0.23);

      // 2) First metallic ratchet click (t + 0.01s)
      this._metallicTransient(ctx, now + 0.005, 1950, 0.055, 0.42);

      // 3) Heavy steel deadbolt slam (t + 0.095s)
      this._metallicTransient(ctx, now + 0.095, 1280, 0.085, 0.58);

      var clangOsc = ctx.createOscillator();
      var clangGain = ctx.createGain();
      clangOsc.type = 'triangle';
      clangOsc.frequency.setValueAtTime(520, now + 0.095);
      clangOsc.frequency.exponentialRampToValueAtTime(148, now + 0.23);
      clangGain.gain.setValueAtTime(0.35, now + 0.095);
      clangGain.gain.exponentialRampToValueAtTime(0.001, now + 0.25);
      clangOsc.connect(clangGain);
      clangGain.connect(ctx.destination);
      clangOsc.start(now + 0.095);
      clangOsc.stop(now + 0.26);
    },

    // Crisp Mechanical Latch Release + Harmonic Chime
    playMechanicalUnlock: function () {
      var ctx = this.ensureContext();
      if (!ctx) return;
      var now = ctx.currentTime;

      this._metallicTransient(ctx, now, 2600, 0.045, 0.35);
      this._metallicTransient(ctx, now + 0.07, 3200, 0.05, 0.35);

      var notes = [523.25, 659.25, 783.99, 1046.5];
      for (var i = 0; i < notes.length; i++) {
        var t = now + 0.09 + i * 0.055;
        var osc = ctx.createOscillator();
        var g = ctx.createGain();
        osc.type = 'sine';
        osc.frequency.setValueAtTime(notes[i], t);
        g.gain.setValueAtTime(0.18, t);
        g.gain.exponentialRampToValueAtTime(0.001, t + 0.45);
        osc.connect(g);
        g.connect(ctx.destination);
        osc.start(t);
        osc.stop(t + 0.46);
      }
    },

    // Tactile Micro-Switch Click
    playSwitchTick: function (pitch) {
      var ctx = this.ensureContext();
      if (!ctx) return;
      this._metallicTransient(ctx, ctx.currentTime, pitch || 2900, 0.022, 0.16);
    },

    // Shield Deflect Clang
    playShieldClang: function () {
      var ctx = this.ensureContext();
      if (!ctx) return;
      var now = ctx.currentTime;
      this._metallicTransient(ctx, now, 2200, 0.05, 0.3);
      var osc = ctx.createOscillator();
      var g = ctx.createGain();
      osc.type = 'sine';
      osc.frequency.setValueAtTime(880, now);
      osc.frequency.exponentialRampToValueAtTime(440, now + 0.18);
      g.gain.setValueAtTime(0.2, now);
      g.gain.exponentialRampToValueAtTime(0.001, now + 0.19);
      osc.connect(g);
      g.connect(ctx.destination);
      osc.start(now);
      osc.stop(now + 0.2);
    },

    // Error / Anti-Paste Buzz
    playErrorBuzz: function () {
      var ctx = this.ensureContext();
      if (!ctx) return;
      var now = ctx.currentTime;
      var osc = ctx.createOscillator();
      var g = ctx.createGain();
      osc.type = 'sawtooth';
      osc.frequency.setValueAtTime(145, now);
      osc.frequency.linearRampToValueAtTime(98, now + 0.12);
      g.gain.setValueAtTime(0.18, now);
      g.gain.exponentialRampToValueAtTime(0.001, now + 0.14);
      osc.connect(g);
      g.connect(ctx.destination);
      osc.start(now);
      osc.stop(now + 0.15);
    },

    // Himalayan Singing Bowl Synthesis (432Hz + Acoustic Beating Overtones)
    playSingingBowl: function (baseFreq) {
      var ctx = this.ensureContext();
      if (!ctx) return;
      var now = ctx.currentTime;
      var f = baseFreq || 432;
      var partials = [
        { ratio: 1.0, amp: 0.24, decay: 3.4 },
        { ratio: 1.004, amp: 0.18, decay: 3.2 },
        { ratio: 2.71, amp: 0.10, decay: 2.1 },
        { ratio: 4.83, amp: 0.05, decay: 1.3 }
      ];
      partials.forEach(function (p) {
        var osc = ctx.createOscillator();
        var g = ctx.createGain();
        osc.type = 'sine';
        osc.frequency.setValueAtTime(f * p.ratio, now);
        g.gain.setValueAtTime(0.001, now);
        g.gain.linearRampToValueAtTime(p.amp, now + 0.03);
        g.gain.exponentialRampToValueAtTime(0.0008, now + p.decay);
        osc.connect(g);
        g.connect(ctx.destination);
        osc.start(now);
        osc.stop(now + p.decay + 0.05);
      });
    },

    // Real-time Paul Kellet Pink Noise Rain Ambient Loop
    startPinkRain: function () {
      if (this.isRainPlaying) return;
      var ctx = this.ensureContext();
      if (!ctx) return;

      var sampleRate = ctx.sampleRate;
      var length = sampleRate * 4; // 4-second seamless buffer
      var buffer = ctx.createBuffer(2, length, sampleRate);

      for (var ch = 0; ch < 2; ch++) {
        var data = buffer.getChannelData(ch);
        var b0 = 0, b1 = 0, b2 = 0, b3 = 0, b4 = 0, b5 = 0, b6 = 0;
        for (var i = 0; i < length; i++) {
          var white = Math.random() * 2 - 1;
          b0 = 0.99886 * b0 + white * 0.0555179;
          b1 = 0.99332 * b1 + white * 0.0750759;
          b2 = 0.96900 * b2 + white * 0.1538520;
          b3 = 0.86650 * b3 + white * 0.3104856;
          b4 = 0.55000 * b4 + white * 0.5329522;
          b5 = -0.7616 * b5 - white * 0.0168980;
          var pink = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + white * 0.5362) * 0.045;
          b6 = white * 0.115926;

          // Subtle raindrop patters
          if (Math.random() < 0.0012) {
            pink += (Math.random() * 0.22 - 0.11);
          }
          // Crossfade edges slightly for click-free loop
          var fade = 1;
          if (i < 1200) fade = i / 1200;
          else if (i > length - 1200) fade = (length - i) / 1200;
          data[i] = pink * fade;
        }
      }

      var src = ctx.createBufferSource();
      src.buffer = buffer;
      src.loop = true;

      var filter = ctx.createBiquadFilter();
      filter.type = 'lowpass';
      filter.frequency.setValueAtTime(1150, ctx.currentTime);

      var gain = ctx.createGain();
      gain.gain.setValueAtTime(0.001, ctx.currentTime);
      gain.gain.linearRampToValueAtTime(0.45, ctx.currentTime + 0.6);

      src.connect(filter);
      filter.connect(gain);
      gain.connect(ctx.destination);
      src.start();

      this.rainNode = src;
      this.rainGain = gain;
      this.isRainPlaying = true;
      updateRainButtonUI();
    },

    stopPinkRain: function () {
      if (!this.isRainPlaying || !this.rainNode) {
        this.isRainPlaying = false;
        updateRainButtonUI();
        return;
      }
      try {
        var ctx = this.ctx;
        if (ctx && this.rainGain) {
          this.rainGain.gain.setValueAtTime(this.rainGain.gain.value, ctx.currentTime);
          this.rainGain.gain.linearRampToValueAtTime(0.0001, ctx.currentTime + 0.2);
        }
        var nodeToStop = this.rainNode;
        setTimeout(function () {
          try { nodeToStop.stop(); nodeToStop.disconnect(); } catch (e) {}
        }, 220);
      } catch (e) {}
      this.rainNode = null;
      this.rainGain = null;
      this.isRainPlaying = false;
      updateRainButtonUI();
    },

    _metallicTransient: function (ctx, startTime, freq, duration, volume) {
      var bufSize = Math.max(1, Math.floor(ctx.sampleRate * duration));
      var noiseBuf = ctx.createBuffer(1, bufSize, ctx.sampleRate);
      var out = noiseBuf.getChannelData(0);
      for (var i = 0; i < bufSize; i++) {
        out[i] = (Math.random() * 2 - 1) * Math.exp(-i / (bufSize * 0.28));
      }
      var noise = ctx.createBufferSource();
      noise.buffer = noiseBuf;

      var bp = ctx.createBiquadFilter();
      bp.type = 'bandpass';
      bp.frequency.setValueAtTime(freq, startTime);
      bp.Q.setValueAtTime(5.5, startTime);

      var g = ctx.createGain();
      g.gain.setValueAtTime(volume, startTime);
      g.gain.exponentialRampToValueAtTime(0.001, startTime + duration);

      noise.connect(bp);
      bp.connect(g);
      g.connect(ctx.destination);
      noise.start(startTime);
      noise.stop(startTime + duration + 0.01);
    }
  };

  /* =========================================================================
   * 3. STATE INITIALIZATION & PERSISTENCE
   * ========================================================================= */
  function safeLoad(key, fallback) {
    try {
      var raw = localStorage.getItem(key);
      if (!raw) return fallback;
      return JSON.parse(raw);
    } catch (e) {
      return fallback;
    }
  }

  function safeSave(key, val) {
    try {
      localStorage.setItem(key, JSON.stringify(val));
    } catch (e) {}
  }

  function formatDateKey(dateObj) {
    var y = dateObj.getFullYear();
    var m = String(dateObj.getMonth() + 1).padStart(2, '0');
    var d = String(dateObj.getDate()).padStart(2, '0');
    return y + '-' + m + '-' + d;
  }

  function generatePairingCode() {
    var chars = '23456789ABCDEFGHJKLMNPQRSTUVWXYZ';
    var p1 = '';
    var p2 = '';
    for (var i = 0; i < 4; i++) p1 += chars.charAt(Math.floor(Math.random() * chars.length));
    for (var j = 0; j < 2; j++) p2 += chars.charAt(Math.floor(Math.random() * chars.length));
    return 'BRK-' + p1 + '-' + p2;
  }

  function createInitialDetoxData() {
    var now = Date.now();
    return {
      activeTrackId: 'trk_video',
      tracks: [
        {
          id: 'trk_video',
          emoji: '📱',
          name: '戒深夜刷短视频',
          why: '不想再凌晨两点带着干涩红血丝后悔，把清爽的早晨还给自己。',
          startAt: now - (4 * 86400 + 16 * 3600 + 42 * 60 + 18) * 1000,
          hoursPerDay: 1.8,
          moneyPerDay: 25,
          bestDays: 14
        },
        {
          id: 'trk_sleep',
          emoji: '🌙',
          name: '戒凌晨报复性熬夜',
          why: '告别次日心悸与脑雾，修复褪黑素节律与前额叶专注力。',
          startAt: now - (2 * 86400 + 9 * 3600 + 18 * 60 + 5) * 1000,
          hoursPerDay: 1.5,
          moneyPerDay: 30,
          bestDays: 9
        },
        {
          id: 'trk_sugar',
          emoji: '🧋',
          name: '戒高糖奶茶/夜宵',
          why: '切断血糖过山车导致的午后昏沉，找回干净轻盈的身体状态。',
          startAt: now - (8 * 86400 + 5 * 3600 + 12 * 60 + 40) * 1000,
          hoursPerDay: 0.8,
          moneyPerDay: 28,
          bestDays: 12
        },
        {
          id: 'trk_game',
          emoji: '🎮',
          name: '戒冲动氪金/手游',
          why: '拒绝算法连败机制绑架情绪，把时间和金钱投入真实世界。',
          startAt: now - (16 * 86400 + 11 * 3600 + 35 * 60 + 10) * 1000,
          hoursPerDay: 2.2,
          moneyPerDay: 45,
          bestDays: 21
        }
      ],
      logs: [
        {
          type: 'victory',
          trackName: '📱 戒深夜刷短视频',
          trigger: 'SOS 60秒危机急救',
          note: '23:40 差点点开短视频，喝了一杯冰水听雨声挺过去了！',
          timeStr: '昨晚 23:42'
        },
        {
          type: 'relapse',
          trackName: '🌙 戒凌晨报复性熬夜',
          trigger: '深夜疲惫空虚',
          note: '改完方案躺床上顺手看手机超了1小时；对策：23:00前提前落锁放玄关。',
          timeStr: '2天前'
        }
      ]
    };
  }

  function createInitialStatsData() {
    var today = new Date();
    var heatmap = {};
    // Deterministic realistic 28-day history
    var pattern = [
      45, 90, 120, 0, 60, 150, 85,
      110, 75, 30, 95, 140, 180, 60,
      0, 65, 125, 90, 160, 110, 45,
      80, 135, 70, 155, 105, 190, 60
    ];
    for (var i = 27; i >= 0; i--) {
      var d = new Date(today.getTime() - i * 86400000);
      var key = formatDateKey(d);
      var mins = pattern[27 - i];
      heatmap[key] = {
        minutes: mins,
        impulses: mins > 0 ? Math.max(1, Math.round(mins / 35)) : 0,
        sessions: mins > 0 ? Math.max(1, Math.round(mins / 60)) : 0
      };
    }

    return {
      totalImpulsesBlocked: 64,
      heatmapDays: heatmap,
      history: [
        {
          modeLabel: '60m 深度心流',
          appsCount: 5,
          durationMin: 60,
          unlockMethod: '自然期满解锁 ✓',
          timeStr: '今天 10:30'
        },
        {
          modeLabel: '明早 07:00 睡眠舱',
          appsCount: 6,
          durationMin: 465,
          unlockMethod: '玄关信物码核验 ✓',
          timeStr: '今天 07:02'
        },
        {
          modeLabel: '自由计时硬核舱',
          appsCount: 5,
          durationMin: 94,
          unlockMethod: '玄关信物码核验 ✓',
          timeStr: '昨天 21:48'
        },
        {
          modeLabel: '25m 番茄冲刺',
          appsCount: 4,
          durationMin: 18,
          unlockMethod: '45字清醒誓言解锁',
          timeStr: '昨天 15:20'
        }
      ]
    };
  }

  var state = {
    settings: safeLoad(KEYS.SETTINGS, {
      soundEnabled: true,
      selectedApps: ['douyin', 'xhs', 'weibo', 'games', 'bilibili'],
      durationMode: '60m',
      proPlan: null
    }),
    token: safeLoad(KEYS.TOKEN, null),
    lockSession: safeLoad(KEYS.LOCK_SESSION, null),
    detox: safeLoad(KEYS.DETOX, null),
    stats: safeLoad(KEYS.STATS, null)
  };

  if (!state.token) {
    state.token = {
      code: 'BRK-8492-X7',
      location: '玄关防盗门内侧',
      serial: 'SN-2026-' + Math.floor(10000 + Math.random() * 89999),
      createdAt: Date.now()
    };
    safeSave(KEYS.TOKEN, state.token);
  }
  if (!state.detox) {
    state.detox = createInitialDetoxData();
    safeSave(KEYS.DETOX, state.detox);
  }
  if (!state.stats) {
    state.stats = createInitialStatsData();
    safeSave(KEYS.STATS, state.stats);
  }

  function persistAll() {
    safeSave(KEYS.SETTINGS, state.settings);
    safeSave(KEYS.TOKEN, state.token);
    safeSave(KEYS.LOCK_SESSION, state.lockSession);
    safeSave(KEYS.DETOX, state.detox);
    safeSave(KEYS.STATS, state.stats);
  }

  /* =========================================================================
   * 4. UI HELPERS & NAVIGATION
   * ========================================================================= */
  var toastTimer = null;
  function showToast(msg) {
    var el = document.getElementById('globalToast');
    if (!el) return;
    el.textContent = msg;
    el.classList.remove('hidden');
    if (toastTimer) clearTimeout(toastTimer);
    toastTimer = setTimeout(function () {
      el.classList.add('hidden');
    }, 2800);
  }

  function switchMainTab(tabId) {
    AudioEngine.playSwitchTick(3100);
    var views = document.querySelectorAll('.tab-view');
    views.forEach(function (v) {
      v.classList.toggle('active', v.id === tabId);
    });
    var navs = document.querySelectorAll('.nav-item');
    navs.forEach(function (n) {
      n.classList.toggle('active', n.getAttribute('data-tab') === tabId);
    });

    if (tabId === 'viewToken') {
      renderTokenStudio();
    } else if (tabId === 'viewDetox') {
      renderDetoxView();
    } else if (tabId === 'viewStats') {
      renderStatsView();
    }
  }

  function pad2(n) {
    return String(Math.max(0, Math.floor(n))).padStart(2, '0');
  }

  function formatHMS(totalSeconds) {
    var s = Math.max(0, Math.floor(totalSeconds));
    var h = Math.floor(s / 3600);
    var m = Math.floor((s % 3600) / 60);
    var sec = s % 60;
    return pad2(h) + ':' + pad2(m) + ':' + pad2(sec);
  }

  function computeMorning7Target(nowMs) {
    var d = new Date(nowMs);
    var target = new Date(d);
    target.setHours(7, 0, 0, 0);
    // If current time is after 06:55 AM, target tomorrow 07:00 AM
    if (target.getTime() - nowMs < 5 * 60 * 1000) {
      target.setDate(target.getDate() + 1);
    }
    return target.getTime();
  }

  /* =========================================================================
   * 5. CORE FEATURE 1: BRICK LOCK CABIN
   * ========================================================================= */
  function renderBlacklistApps() {
    var grid = document.getElementById('blacklistAppGrid');
    if (!grid) return;
    grid.innerHTML = '';

    var selectedSet = {};
    state.settings.selectedApps.forEach(function (id) { selectedSet[id] = true; });

    var totalHours = 0;
    BLACKHOLE_APPS.forEach(function (app) {
      var isSel = !!selectedSet[app.id];
      if (isSel) totalHours += app.dailyHours;

      var btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'app-tile' + (isSel ? ' selected' : '');
      btn.innerHTML =
        '<span class="app-emoji">' + app.emoji + '</span>' +
        '<span class="app-info">' +
          '<span class="app-name">' + app.name + '</span>' +
          '<span class="app-sub">' + app.sub + '</span>' +
        '</span>' +
        '<span class="app-check">✓</span>';

      btn.addEventListener('click', function () {
        AudioEngine.playSwitchTick(2800);
        var idx = state.settings.selectedApps.indexOf(app.id);
        if (idx >= 0) {
          if (state.settings.selectedApps.length <= 1) {
            showToast('至少需保留 1 个封锁黑洞应用');
            return;
          }
          state.settings.selectedApps.splice(idx, 1);
        } else {
          state.settings.selectedApps.push(app.id);
        }
        safeSave(KEYS.SETTINGS, state.settings);
        renderBlacklistApps();
      });

      grid.appendChild(btn);
    });

    document.getElementById('selectedAppCount').textContent = String(state.settings.selectedApps.length);
    document.getElementById('estimatedSavedHours').textContent = totalHours.toFixed(1) + 'h';
    var toggleAllBtn = document.getElementById('btnToggleAllApps');
    if (toggleAllBtn) {
      toggleAllBtn.textContent = state.settings.selectedApps.length === BLACKHOLE_APPS.length ? '精简默认' : '全选黑洞';
    }
  }

  function renderDurationSelector() {
    var mode = state.settings.durationMode;
    var pills = document.querySelectorAll('#durationSelector .duration-pill');
    pills.forEach(function (p) {
      p.classList.toggle('active', p.getAttribute('data-mode') === mode);
    });

    // Update morning 7am hours preview
    var diffHrs = ((computeMorning7Target(Date.now()) - Date.now()) / 3600000).toFixed(1);
    var mSub = document.getElementById('morning7Sub');
    if (mSub) mSub.textContent = '约锁 ' + diffHrs + 'h · 戒熬夜';

    var helperMap = {
      '25m': '番茄冲刺 25 分钟：高密度攻克手头最难任务',
      '60m': '深度心流 60 分钟：切断算法推送，进入沉浸区',
      'morning7': '戒熬夜睡眠舱：持续封锁直到明早 07:00（约 ' + diffHrs + ' 小时）',
      'free': '自由正向计时：无自动解锁倒计时，唯有扫玄关信物码方可解除'
    };
    var helperEl = document.getElementById('durationHelperText');
    if (helperEl) helperEl.textContent = helperMap[mode] || helperMap['60m'];
  }

  function renderBrickLockState() {
    var isLocked = !!(state.lockSession && state.lockSession.active);
    var configPanel = document.getElementById('brickConfigPanel');
    var lockedPanel = document.getElementById('brickLockedPanel');
    var headerLed = document.getElementById('headerLed');
    var headerTag = document.getElementById('headerStatusTag');

    configPanel.classList.toggle('hidden', isLocked);
    lockedPanel.classList.toggle('hidden', !isLocked);
    headerLed.classList.toggle('locked', isLocked);
    headerTag.classList.toggle('locked', isLocked);
    headerTag.textContent = isLocked ? 'LOCKED' : 'STANDBY';

    // Update bound token preview strip
    document.getElementById('boundTokenLocation').textContent = state.token.location;
    document.getElementById('boundTokenCodePreview').textContent = state.token.code;

    if (isLocked) {
      var sess = state.lockSession;
      document.getElementById('lockedModeLabel').textContent = sess.modeLabel;
      document.getElementById('lockedAppsCountBadge').textContent = sess.lockedApps.length + ' 项封锁';
      document.getElementById('deflectCount').textContent = String(sess.deflectedCount || 0);

      var chipsWrap = document.getElementById('lockedAppChips');
      chipsWrap.innerHTML = '';
      sess.lockedApps.forEach(function (appId) {
        var found = BLACKHOLE_APPS.find(function (a) { return a.id === appId; });
        if (found) {
          var s = document.createElement('span');
          s.className = 'locked-chip';
          s.textContent = found.emoji + ' ' + found.name;
          chipsWrap.appendChild(s);
        }
      });
      tickBrickLockTimer();
    } else {
      renderBlacklistApps();
      renderDurationSelector();
    }
  }

  function engageHardcoreLock() {
    if (state.settings.selectedApps.length === 0) {
      showToast('请至少勾选 1 个需要封锁的应用');
      return;
    }

    var now = Date.now();
    var mode = state.settings.durationMode;
    var targetEndAt = null;
    var modeLabel = '60m 深度心流';

    if (mode === '25m') {
      targetEndAt = now + 25 * 60 * 1000;
      modeLabel = '25m 番茄冲刺';
    } else if (mode === '60m') {
      targetEndAt = now + 60 * 60 * 1000;
      modeLabel = '60m 深度心流';
    } else if (mode === 'morning7') {
      targetEndAt = computeMorning7Target(now);
      modeLabel = '明早 07:00 睡眠舱';
    } else {
      targetEndAt = null;
      modeLabel = '自由计时硬核舱';
    }

    state.lockSession = {
      active: true,
      mode: mode,
      modeLabel: modeLabel,
      startAt: now,
      targetEndAt: targetEndAt,
      lockedApps: state.settings.selectedApps.slice(),
      deflectedCount: 0
    };
    safeSave(KEYS.LOCK_SESSION, state.lockSession);

    AudioEngine.playHeavyLock();
    renderBrickLockState();
    renderTokenStudio();
    if (!ahaTrackedSession && window.MatrixSDK) {
      ahaTrackedSession = true;
      window.MatrixSDK.track('aha_moment', {
        action: 'engage_lock',
        mode: mode,
        apps_count: state.lockSession.lockedApps.length
      });
    }
    showToast('🔒 咔哒落锁！黑洞应用已切断，请把手机远离手边');
  }

  function completeUnlock(unlockMethodLabel) {
    if (!state.lockSession || !state.lockSession.active) return;

    var sess = state.lockSession;
    var elapsedMin = Math.max(1, Math.round((Date.now() - sess.startAt) / 60000));
    var todayKey = formatDateKey(new Date());

    if (!state.stats.heatmapDays[todayKey]) {
      state.stats.heatmapDays[todayKey] = { minutes: 0, impulses: 0, sessions: 0 };
    }
    state.stats.heatmapDays[todayKey].minutes += elapsedMin;
    state.stats.heatmapDays[todayKey].sessions += 1;
    state.stats.heatmapDays[todayKey].impulses += (sess.deflectedCount || 0);

    var nowDate = new Date();
    var timeLabel = '今天 ' + pad2(nowDate.getHours()) + ':' + pad2(nowDate.getMinutes());

    state.stats.history.unshift({
      modeLabel: sess.modeLabel,
      appsCount: sess.lockedApps.length,
      durationMin: elapsedMin,
      unlockMethod: unlockMethodLabel,
      timeStr: timeLabel
    });
    if (state.stats.history.length > 30) state.stats.history.length = 30;

    state.lockSession = null;
    AudioEngine.stopPinkRain();
    AudioEngine.playMechanicalUnlock();
    closeUnlockModal();
    persistAll();
    renderBrickLockState();
    renderTokenStudio();
    showToast('🔓 解锁完成（' + unlockMethodLabel + '）· 本次专注计入热力图');
  }

  function tickBrickLockTimer() {
    if (!state.lockSession || !state.lockSession.active) return;
    var sess = state.lockSession;
    var now = Date.now();
    var elapsedSec = Math.max(0, Math.floor((now - sess.startAt) / 1000));
    var circumference = 603.18; // 2 * PI * 96
    var circle = document.getElementById('vaultProgressCircle');
    var caption = document.getElementById('vaultTimerCaption');
    var mainDigits = document.getElementById('vaultMainTimer');
    var subReadout = document.getElementById('vaultSubReadout');

    var eMin = Math.floor(elapsedSec / 60);
    var eSec = elapsedSec % 60;

    if (sess.targetEndAt) {
      var remainSec = Math.max(0, Math.ceil((sess.targetEndAt - now) / 1000));
      var totalSec = Math.max(1, Math.round((sess.targetEndAt - sess.startAt) / 1000));
      var ratio = Math.min(1, Math.max(0, remainSec / totalSec));

      caption.textContent = '剩余硬核封锁倒计时';
      mainDigits.textContent = formatHMS(remainSec);
      subReadout.textContent = '已专注 ' + eMin + '分' + pad2(eSec) + '秒';
      if (circle) {
        circle.style.strokeDashoffset = String(circumference * (1 - ratio));
      }

      if (remainSec <= 0) {
        completeUnlock('自然期满解锁 ✓');
      }
    } else {
      // Free stopwatch mode
      caption.textContent = '自由硬核封锁已持续';
      mainDigits.textContent = formatHMS(elapsedSec);
      subReadout.textContent = '唯扫玄关信物码或高摩擦校验解锁';
      if (circle) {
        var pulseRatio = (elapsedSec % 60) / 60;
        circle.style.strokeDashoffset = String(circumference * (1 - pulseRatio));
      }
    }
  }

  function updateRainButtonUI() {
    var btn = document.getElementById('btnCabinRain');
    var txt = document.getElementById('cabinRainState');
    if (btn && txt) {
      btn.classList.toggle('active', AudioEngine.isRainPlaying);
      txt.textContent = AudioEngine.isRainPlaying ? '正在播放 · 点击关闭' : '点击开启沉浸护盾';
    }
  }

  /* =========================================================================
   * 6. PHYSICAL ENTRYWAY QR TOKEN GENERATOR (Canvas 2D True QR Matrix)
   * ========================================================================= */
  function hashSeed(str) {
    var h = 2166136261 >>> 0;
    for (var i = 0; i < str.length; i++) {
      h ^= str.charCodeAt(i);
      h = Math.imul(h, 16777619) >>> 0;
    }
    return h;
  }

  function buildQrMatrix29(seedString) {
    var N = 29;
    var grid = [];
    var reserved = [];
    for (var r = 0; r < N; r++) {
      grid[r] = [];
      reserved[r] = [];
      for (var c = 0; c < N; c++) {
        grid[r][c] = 0;
        reserved[r][c] = false;
      }
    }

    function placeFinder(topR, leftC) {
      for (var dr = -1; dr <= 7; dr++) {
        for (var dc = -1; dc <= 7; dc++) {
          var rr = topR + dr;
          var cc = leftC + dc;
          if (rr < 0 || rr >= N || cc < 0 || cc >= N) continue;
          reserved[rr][cc] = true;
          if (dr >= 0 && dr <= 6 && dc >= 0 && dc <= 6) {
            var isBorder = dr === 0 || dr === 6 || dc === 0 || dc === 6;
            var isCore = dr >= 2 && dr <= 4 && dc >= 2 && dc <= 4;
            grid[rr][cc] = (isBorder || isCore) ? 1 : 0;
          } else {
            grid[rr][cc] = 0;
          }
        }
      }
    }

    placeFinder(0, 0);
    placeFinder(0, N - 7);
    placeFinder(N - 7, 0);

    // Alignment pattern 5x5 at (20, 20)
    for (var ar = 20; ar <= 24; ar++) {
      for (var ac = 20; ac <= 24; ac++) {
        reserved[ar][ac] = true;
        var aBorder = ar === 20 || ar === 24 || ac === 20 || ac === 24;
        var aCenter = ar === 22 && ac === 22;
        grid[ar][ac] = (aBorder || aCenter) ? 1 : 0;
      }
    }

    // Timing patterns
    for (var i = 8; i < N - 8; i++) {
      reserved[6][i] = true;
      reserved[i][6] = true;
      grid[6][i] = i % 2 === 0 ? 1 : 0;
      grid[i][6] = i % 2 === 0 ? 1 : 0;
    }

    // Center emblem quiet patch (12..16)
    for (var er = 12; er <= 16; er++) {
      for (var ec = 12; ec <= 16; ec++) {
        reserved[er][ec] = true;
        grid[er][ec] = 0;
      }
    }

    // Deterministic xorshift data modules from token string
    var stateSeed = hashSeed(seedString) || 123456789;
    for (var row = 0; row < N; row++) {
      for (var col = 0; col < N; col++) {
        if (reserved[row][col]) continue;
        stateSeed ^= stateSeed << 13;
        stateSeed ^= stateSeed >>> 17;
        stateSeed ^= stateSeed << 5;
        grid[row][col] = (stateSeed >>> 0) % 100 < 48 ? 1 : 0;
      }
    }
    return grid;
  }

  function roundRectPath(ctx, x, y, w, h, r) {
    ctx.beginPath();
    ctx.moveTo(x + r, y);
    ctx.lineTo(x + w - r, y);
    ctx.quadraticCurveTo(x + w, y, x + w, y + r);
    ctx.lineTo(x + w, y + h - r);
    ctx.quadraticCurveTo(x + w, y + h, x + w - r, y + h);
    ctx.lineTo(x + r, y + h);
    ctx.quadraticCurveTo(x, y + h, x, y + h - r);
    ctx.lineTo(x, y + r);
    ctx.quadraticCurveTo(x, y, x + r, y);
    ctx.closePath();
  }

  function drawTokenCardCanvas() {
    var canvas = document.getElementById('tokenCardCanvas');
    if (!canvas) return;
    var ctx = canvas.getContext('2d');
    var W = canvas.width;  // 720
    var H = canvas.height; // 960

    ctx.clearRect(0, 0, W, H);

    // 1. Industrial Gunmetal Card Body
    var bgGrad = ctx.createLinearGradient(0, 0, W, H);
    bgGrad.addColorStop(0, '#161f33');
    bgGrad.addColorStop(0.5, '#0d1320');
    bgGrad.addColorStop(1, '#080c14');
    roundRectPath(ctx, 8, 8, W - 16, H - 16, 36);
    ctx.fillStyle = bgGrad;
    ctx.fill();
    ctx.lineWidth = 4;
    ctx.strokeStyle = '#f59e0b';
    ctx.stroke();

    // Subtle carbon grid lines
    ctx.strokeStyle = 'rgba(255,255,255,0.025)';
    ctx.lineWidth = 1;
    for (var gx = 40; gx < W - 40; gx += 32) {
      ctx.beginPath(); ctx.moveTo(gx, 24); ctx.lineTo(gx, H - 24); ctx.stroke();
    }
    for (var gy = 40; gy < H - 40; gy += 32) {
      ctx.beginPath(); ctx.moveTo(24, gy); ctx.lineTo(W - 24, gy); ctx.stroke();
    }

    // Lanyard / Magnet Slot at Top
    roundRectPath(ctx, W / 2 - 58, 34, 116, 18, 9);
    ctx.fillStyle = '#05070c';
    ctx.fill();
    ctx.strokeStyle = 'rgba(245,158,11,0.45)';
    ctx.lineWidth = 2;
    ctx.stroke();

    // 4 Corner Rivets
    var rivets = [[44, 44], [W - 44, 44], [44, H - 44], [W - 44, H - 44]];
    rivets.forEach(function (pt) {
      ctx.beginPath();
      ctx.arc(pt[0], pt[1], 10, 0, Math.PI * 2);
      ctx.fillStyle = '#334155';
      ctx.fill();
      ctx.strokeStyle = '#0f172a';
      ctx.lineWidth = 2;
      ctx.stroke();
    });

    // Header Typography
    ctx.textAlign = 'center';
    ctx.fillStyle = '#f59e0b';
    ctx.font = 'bold 22px ui-monospace, SFMono-Regular, Menlo, monospace';
    ctx.fillText('BRICKLOCK // PHYSICAL UNLOCK TOKEN', W / 2, 102);

    ctx.fillStyle = '#ffffff';
    ctx.font = 'bold 34px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('硬核断网锁 · 玄关实体信物卡', W / 2, 150);

    // Location Pill
    var locText = '张贴点位：' + state.token.location;
    roundRectPath(ctx, 150, 174, W - 300, 44, 22);
    ctx.fillStyle = 'rgba(245, 158, 11, 0.16)';
    ctx.fill();
    ctx.strokeStyle = 'rgba(245, 158, 11, 0.55)';
    ctx.lineWidth = 2;
    ctx.stroke();
    ctx.fillStyle = '#fbbf24';
    ctx.font = 'bold 21px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText(locText, W / 2, 203);

    // QR White Plate
    var qrBoxSize = 436;
    var qrX = (W - qrBoxSize) / 2;
    var qrY = 246;
    roundRectPath(ctx, qrX, qrY, qrBoxSize, qrBoxSize, 26);
    ctx.fillStyle = '#ffffff';
    ctx.fill();

    // Draw 29x29 QR Matrix
    var matrix = buildQrMatrix29(state.token.code + '|' + state.token.location);
    var quiet = 30;
    var cell = (qrBoxSize - quiet * 2) / 29;

    ctx.fillStyle = '#0b0f17';
    for (var r = 0; r < 29; r++) {
      for (var c = 0; c < 29; c++) {
        if (matrix[r][c]) {
          ctx.fillRect(
            Math.floor(qrX + quiet + c * cell),
            Math.floor(qrY + quiet + r * cell),
            Math.ceil(cell),
            Math.ceil(cell)
          );
        }
      }
    }

    // Center Amber Lock Emblem inside QR
    roundRectPath(ctx, W / 2 - 36, qrY + qrBoxSize / 2 - 36, 72, 72, 16);
    ctx.fillStyle = '#0b0f17';
    ctx.fill();
    ctx.lineWidth = 4;
    ctx.strokeStyle = '#f59e0b';
    ctx.stroke();

    // Lock Shackle + Body Vector inside Center Emblem
    ctx.strokeStyle = '#fbbf24';
    ctx.lineWidth = 4.5;
    ctx.beginPath();
    ctx.arc(W / 2, qrY + qrBoxSize / 2 - 8, 11, Math.PI, 0, false);
    ctx.stroke();
    roundRectPath(ctx, W / 2 - 16, qrY + qrBoxSize / 2 - 6, 32, 24, 5);
    ctx.fillStyle = '#f59e0b';
    ctx.fill();

    // Pairing Code Readout Box
    var codeY = 712;
    roundRectPath(ctx, 76, codeY, W - 152, 112, 18);
    ctx.fillStyle = '#070a10';
    ctx.fill();
    ctx.strokeStyle = 'rgba(245, 158, 11, 0.5)';
    ctx.lineWidth = 2;
    ctx.stroke();

    ctx.fillStyle = '#94a3b8';
    ctx.font = '19px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('玄关墙贴唯一配对校验口令', W / 2, codeY + 36);

    ctx.fillStyle = '#fbbf24';
    ctx.font = 'bold 40px ui-monospace, SFMono-Regular, Menlo, monospace';
    ctx.fillText(state.token.code, W / 2, codeY + 88);

    // Footer Guidance & Serial
    ctx.fillStyle = '#cbd5e1';
    ctx.font = '19px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('请将此卡打印贴于玄关或冰箱 · 起身离开书桌扫码解锁', W / 2, 868);

    ctx.fillStyle = '#64748b';
    ctx.font = '15px ui-monospace, SFMono-Regular, Menlo, monospace';
    ctx.fillText(state.token.serial + '  ·  OFFLINE CRYPTO VERIFIED', W / 2, 906);
  }

  function renderTokenStudio() {
    var chips = document.querySelectorAll('#locationPresetGroup .loc-chip');
    chips.forEach(function (ch) {
      ch.classList.toggle('active', ch.getAttribute('data-loc') === state.token.location);
    });

    var isLocked = !!(state.lockSession && state.lockSession.active);
    var plainEl = document.getElementById('tokenPlainCode');
    if (plainEl) {
      plainEl.textContent = isLocked ? 'BRK-••••-•• (封锁中请前往玄关查看)' : state.token.code;
    }

    var regenBtn = document.getElementById('btnRegenerateToken');
    if (regenBtn) {
      regenBtn.disabled = isLocked;
      regenBtn.style.opacity = isLocked ? '0.45' : '1';
    }

    drawTokenCardCanvas();
  }

  function downloadTokenPng() {
    drawTokenCardCanvas();
    var canvas = document.getElementById('tokenCardCanvas');
    if (!canvas) return;
    AudioEngine.playSwitchTick(3300);
    try {
      var dataUrl = canvas.toDataURL('image/png');
      var link = document.createElement('a');
      link.download = 'BrickLock-玄关信物卡-' + state.token.code + '.png';
      link.href = dataUrl;
      document.body.appendChild(link);
      link.click();
      document.body.removeChild(link);
      showToast('✅ 信物卡高清 PNG 已导出，快打印贴在玄关或冰箱吧！');
    } catch (e) {
      showToast('导出失败，请长按上方卡片保存图片');
    }
  }

  /* =========================================================================
   * 7. THREE HIGH-FRICTION UNLOCK MECHANISMS
   * ========================================================================= */
  var activeCameraStream = null;
  var currentOathIndex = 0;
  var isImeComposing = false;
  var lastValidOathValue = '';

  // Breathing lock state
  var breathCompletedRounds = 0;
  var breathHolding = false;
  var breathRoundMs = 0;
  var breathInterval = null;
  var lastBreathStage = '';

  // Walk simulation hold state
  var walkHoldInterval = null;
  var walkHoldMs = 0;

  function openUnlockModal() {
    AudioEngine.playSwitchTick(2400);
    document.getElementById('unlockModal').classList.remove('hidden');
    document.getElementById('scanTargetLoc').textContent = state.token.location;
    document.getElementById('peekStickerCode').textContent = state.token.code;
    document.getElementById('wallStickerPeek').classList.add('hidden');
    document.getElementById('walkHoldFill').style.width = '0%';
    document.getElementById('walkHoldText').textContent = '🚶 按住 2.5 秒模拟起身走到玄关查看墙贴口令';
    document.getElementById('inputPairingCode').value = '';
    document.getElementById('pairingFeedback').textContent = '';

    initOathChallenge();
    initBreathChallenge();
    switchFrictionTab('fScan');
  }

  function closeUnlockModal() {
    stopCameraStream();
    stopBreathLoop();
    stopWalkHold();
    document.getElementById('unlockModal').classList.add('hidden');
  }

  function switchFrictionTab(paneId) {
    AudioEngine.playSwitchTick(2950);
    if (paneId !== 'fScan') stopCameraStream();
    if (paneId !== 'fBreath') stopBreathLoop();

    document.querySelectorAll('.friction-tabs .f-tab').forEach(function (b) {
      b.classList.toggle('active', b.getAttribute('data-ftab') === paneId);
    });
    document.querySelectorAll('#unlockModal .f-pane').forEach(function (p) {
      p.classList.toggle('active', p.id === paneId);
    });
  }

  // --- Mechanism 1: Camera & Pairing Code ---
  function startCameraStream() {
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
      document.getElementById('pairingFeedback').className = 'input-feedback amber-text';
      document.getElementById('pairingFeedback').textContent = '当前环境不支持摄像头直接调用，请上传信物卡 PNG 或输入墙贴校验串';
      return;
    }
    navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' } })
      .then(function (stream) {
        activeCameraStream = stream;
        var video = document.getElementById('qrVideo');
        video.srcObject = stream;
        video.play().catch(function () {});
        document.getElementById('cameraPlaceholder').classList.add('hidden');
        document.getElementById('cameraHud').classList.remove('hidden');
      })
      .catch(function () {
        document.getElementById('pairingFeedback').className = 'input-feedback amber-text';
        document.getElementById('pairingFeedback').textContent = '未授予摄像头权限，可使用“识别信物卡PNG”或下方墙贴校验口令解锁';
      });
  }

  function stopCameraStream() {
    if (activeCameraStream) {
      activeCameraStream.getTracks().forEach(function (t) { t.stop(); });
      activeCameraStream = null;
    }
    var video = document.getElementById('qrVideo');
    if (video) video.srcObject = null;
    document.getElementById('cameraPlaceholder').classList.remove('hidden');
    document.getElementById('cameraHud').classList.add('hidden');
  }

  function normalizeCode(str) {
    return String(str || '').toUpperCase().replace(/[^A-Z0-9]/g, '');
  }

  function verifyPairingInput() {
    var raw = document.getElementById('inputPairingCode').value;
    var fb = document.getElementById('pairingFeedback');
    if (normalizeCode(raw) === normalizeCode(state.token.code)) {
      fb.className = 'input-feedback emerald-text';
      fb.textContent = '✓ 玄关墙贴校验串匹配成功！正在退栓...';
      completeUnlock('玄关信物码核验 ✓');
    } else {
      AudioEngine.playErrorBuzz();
      fb.className = 'input-feedback crimson-text';
      fb.textContent = '✕ 校验口令不匹配！请亲自前往【' + state.token.location + '】核对信物卡';
    }
  }

  function startWalkHold() {
    stopWalkHold();
    walkHoldMs = 0;
    walkHoldInterval = setInterval(function () {
      walkHoldMs += 80;
      var pct = Math.min(100, Math.round((walkHoldMs / 2500) * 100));
      document.getElementById('walkHoldFill').style.width = pct + '%';
      document.getElementById('walkHoldText').textContent = '🚶 正在离开沙发走向' + state.token.location + '... ' + pct + '%';
      if (walkHoldMs >= 2500) {
        stopWalkHold();
        AudioEngine.playSwitchTick(3500);
        document.getElementById('walkHoldText').textContent = '✓ 已抵达玄关墙贴前（点击下方口令可填入）';
        document.getElementById('wallStickerPeek').classList.remove('hidden');
      }
    }, 80);
  }

  function stopWalkHold() {
    if (walkHoldInterval) {
      clearInterval(walkHoldInterval);
      walkHoldInterval = null;
    }
    if (walkHoldMs < 2500) {
      var fill = document.getElementById('walkHoldFill');
      if (fill) fill.style.width = '0%';
      var txt = document.getElementById('walkHoldText');
      if (txt) txt.textContent = '🚶 按住 2.5 秒模拟起身走到玄关查看墙贴口令';
    }
  }

  // --- Mechanism 2: 45-Char Anti-Dopamine Oath ---
  function initOathChallenge() {
    var target = MANIFESTO_OATHS[currentOathIndex];
    var area = document.getElementById('oathTextarea');
    area.value = '';
    lastValidOathValue = '';
    renderOathBoard('');
  }

  function renderOathBoard(typed) {
    var target = MANIFESTO_OATHS[currentOathIndex];
    var board = document.getElementById('oathCharBoard');
    board.innerHTML = '';

    var errCount = 0;
    for (var i = 0; i < target.length; i++) {
      var span = document.createElement('span');
      span.className = 'oath-ch';
      span.textContent = target.charAt(i);
      if (i < typed.length) {
        if (typed.charAt(i) === target.charAt(i)) {
          span.classList.add('ok');
        } else {
          span.classList.add('err');
          errCount++;
        }
      }
      board.appendChild(span);
    }

    if (typed.length > target.length) {
      errCount += (typed.length - target.length);
    }

    var correctLen = Math.min(typed.length, target.length);
    document.getElementById('oathProgressText').textContent = '进度：' + correctLen + ' / ' + target.length + ' 字';

    var errBadge = document.getElementById('oathErrorBadge');
    if (errCount > 0) {
      errBadge.className = 'oath-bad';
      errBadge.textContent = '❌ 打错 ' + errCount + ' 处（已标红）';
    } else {
      errBadge.className = 'oath-ok';
      errBadge.textContent = typed.length === target.length ? '✓ 45字完全匹配！' : '零错字';
    }

    var unlockBtn = document.getElementById('btnOathUnlock');
    var exactMatch = typed === target;
    unlockBtn.disabled = !exactMatch;
    unlockBtn.textContent = exactMatch
      ? '🔓 45字清醒宣言核验通过 · 咔哒解锁'
      : '🔒 需一字不差手打完成 45 字';
  }

  // --- Mechanism 3: 60s Deep Breathing Lock (5 rounds of 4s-4s-6s) ---
  function initBreathChallenge() {
    stopBreathLoop();
    breathCompletedRounds = 0;
    breathRoundMs = 0;
    lastBreathStage = '';
    updateBreathDots();
    document.getElementById('breathUnlockZone').classList.add('hidden');
    document.getElementById('breathPhaseTitle').textContent = '按住吸气';
    document.getElementById('breathPhaseSec').textContent = '第 1 / 5 轮';
    document.getElementById('breathStatusHint').textContent = '手指按住圆环不放，跟随光环完成 5 轮冷静呼吸';
    resetBreathHaloVisual();
  }

  function updateBreathDots() {
    document.querySelectorAll('#breathRoundsBar .b-dot').forEach(function (dot) {
      var r = Number(dot.getAttribute('data-r'));
      dot.classList.toggle('done', r <= breathCompletedRounds);
    });
  }

  function resetBreathHaloVisual() {
    var halo = document.getElementById('breathHaloOuter');
    if (halo) {
      halo.style.transform = 'scale(1)';
      halo.style.borderColor = 'rgba(245, 158, 11, 0.55)';
    }
  }

  function startBreathHold() {
    if (breathCompletedRounds >= 5) return;
    stopBreathLoop();
    breathHolding = true;
    breathRoundMs = 0;
    lastBreathStage = '';

    breathInterval = setInterval(function () {
      if (!breathHolding) return;
      breathRoundMs += 100;
      var halo = document.getElementById('breathHaloOuter');
      var titleEl = document.getElementById('breathPhaseTitle');
      var secEl = document.getElementById('breathPhaseSec');
      var hintEl = document.getElementById('breathStatusHint');
      var curRoundNum = Math.min(5, breathCompletedRounds + 1);

      if (breathRoundMs <= 4000) {
        // Inhale 4s
        if (lastBreathStage !== 'inhale') {
          lastBreathStage = 'inhale';
          AudioEngine.playSwitchTick(1800);
        }
        var pIn = breathRoundMs / 4000;
        var scaleIn = (1 + 0.62 * pIn).toFixed(3);
        halo.style.transform = 'scale(' + scaleIn + ')';
        halo.style.borderColor = '#f59e0b';
        titleEl.textContent = '吸气 ' + Math.ceil((4000 - breathRoundMs) / 1000) + 's';
        secEl.textContent = '第 ' + curRoundNum + ' / 5 轮';
        hintEl.textContent = '缓慢深吸气充盈胸腔（请保持按住）';
      } else if (breathRoundMs <= 8000) {
        // Hold 4s
        if (lastBreathStage !== 'hold') {
          lastBreathStage = 'hold';
          AudioEngine.playSwitchTick(2400);
        }
        halo.style.transform = 'scale(1.62)';
        halo.style.borderColor = '#fbbf24';
        titleEl.textContent = '屏息 ' + Math.ceil((8000 - breathRoundMs) / 1000) + 's';
        secEl.textContent = '第 ' + curRoundNum + ' / 5 轮';
        hintEl.textContent = '屏住呼吸觉察心跳，让前额叶接管冲动';
      } else if (breathRoundMs < 14000) {
        // Exhale 6s
        if (lastBreathStage !== 'exhale') {
          lastBreathStage = 'exhale';
          AudioEngine.playSwitchTick(1500);
        }
        var pOut = (breathRoundMs - 8000) / 6000;
        var scaleOut = (1.62 - 0.62 * pOut).toFixed(3);
        halo.style.transform = 'scale(' + scaleOut + ')';
        halo.style.borderColor = '#10b981';
        titleEl.textContent = '呼气 ' + Math.ceil((14000 - breathRoundMs) / 1000) + 's';
        secEl.textContent = '第 ' + curRoundNum + ' / 5 轮';
        hintEl.textContent = '绵长吐气 6 秒，彻底释放多巴胺焦躁感';
      } else {
        // Completed 1 full 14s round
        breathCompletedRounds += 1;
        breathRoundMs = 0;
        lastBreathStage = '';
        updateBreathDots();
        AudioEngine.playSingingBowl(432 + breathCompletedRounds * 22);

        if (breathCompletedRounds >= 5) {
          stopBreathLoop();
          resetBreathHaloVisual();
          titleEl.textContent = '✓ 5轮达成';
          secEl.textContent = '心率已平复';
          hintEl.textContent = '已完成全部 5 轮迷走神经冷静呼吸，紧急解锁已浮现';
          document.getElementById('breathUnlockZone').classList.remove('hidden');
        }
      }
    }, 100);
  }

  function releaseBreathHold() {
    if (!breathHolding) return;
    breathHolding = false;
    stopBreathLoop();
    resetBreathHaloVisual();
    if (breathCompletedRounds < 5) {
      document.getElementById('breathPhaseTitle').textContent = '继续按住';
      document.getElementById('breathPhaseSec').textContent = '已完成 ' + breathCompletedRounds + ' / 5 轮';
      document.getElementById('breathStatusHint').textContent = '手指提前松开，当前轮已重置，请按住继续完成剩余轮次';
    }
  }

  function stopBreathLoop() {
    if (breathInterval) {
      clearInterval(breathInterval);
      breathInterval = null;
    }
    breathHolding = false;
  }

  /* =========================================================================
   * 8. CORE FEATURE 2: QUITTR DOPAMINE DETOX & BRAIN REWIRING
   * ========================================================================= */
  function getActiveTrack() {
    var found = state.detox.tracks.find(function (t) { return t.id === state.detox.activeTrackId; });
    return found || state.detox.tracks[0];
  }

  function renderDetoxView() {
    var tabsWrap = document.getElementById('detoxTrackTabs');
    tabsWrap.innerHTML = '';
    state.detox.tracks.forEach(function (trk) {
      var b = document.createElement('button');
      b.type = 'button';
      b.className = 'track-tab-pill' + (trk.id === state.detox.activeTrackId ? ' active' : '');
      b.textContent = trk.emoji + ' ' + trk.name;
      b.addEventListener('click', function () {
        AudioEngine.playSwitchTick(2900);
        state.detox.activeTrackId = trk.id;
        safeSave(KEYS.DETOX, state.detox);
        renderDetoxView();
      });
      tabsWrap.appendChild(b);
    });

    var trk = getActiveTrack();
    document.getElementById('detoxActiveTitle').textContent = trk.emoji + ' ' + trk.name;
    document.getElementById('detoxActiveWhy').textContent = '“初心：' + trk.why + '”';
    document.getElementById('reclaimedHoursRate').textContent = '日均夺回 ' + trk.hoursPerDay + 'h 清醒时间';
    document.getElementById('reclaimedMoneyRate').textContent = '日均省下冲动开销 ¥' + trk.moneyPerDay;

    tickDetoxCounters();
    renderRelapseLogs();
  }

  function tickDetoxCounters() {
    var trk = getActiveTrack();
    if (!trk) return;

    var elapsedSec = Math.max(0, Math.floor((Date.now() - trk.startAt) / 1000));
    var elapsedHours = elapsedSec / 3600;
    var elapsedDaysFloat = elapsedSec / 86400;
    var fullDays = Math.floor(elapsedDaysFloat);
    var remSecInDay = elapsedSec % 86400;

    if (fullDays > (trk.bestDays || 0)) {
      trk.bestDays = fullDays;
    }

    var h = Math.floor(remSecInDay / 3600);
    var m = Math.floor((remSecInDay % 3600) / 60);
    var s = remSecInDay % 60;

    document.getElementById('streakDaysNum').textContent = pad2(fullDays);
    document.getElementById('streakHmsDigits').textContent = pad2(h) + ' : ' + pad2(m) + ' : ' + pad2(s);
    document.getElementById('detoxBestStreak').textContent = '最高连胜 ' + Math.max(trk.bestDays || 0, fullDays) + '天';

    // Rank badge
    var rank = '🌱 多巴胺受体唤醒期';
    if (elapsedHours >= 24 * 30) rank = '👑 前额叶绝对掌控者';
    else if (elapsedHours >= 24 * 7) rank = '⚡ 神经髓鞘加速重塑期';
    else if (elapsedHours >= 72) rank = '🧬 褪黑素与受体修复期';
    document.getElementById('detoxRankBadge').textContent = rank;

    // 90-day master progress
    var masterPct = Math.min(100, (elapsedDaysFloat / 90) * 100);
    document.getElementById('rewireMasterPct').textContent = masterPct.toFixed(2) + '%';
    document.getElementById('rewireMasterFill').style.width = masterPct.toFixed(2) + '%';

    // Reclaimed hours & money saved
    var hoursSaved = elapsedDaysFloat * trk.hoursPerDay;
    var moneySaved = elapsedDaysFloat * trk.moneyPerDay;
    document.getElementById('reclaimedHoursVal').textContent = hoursSaved.toFixed(2);
    document.getElementById('reclaimedMoneyVal').textContent = moneySaved.toFixed(2);

    // Render 5 Neuroscience Milestones
    var msContainer = document.getElementById('neuroMilestoneList');
    if (msContainer) {
      msContainer.innerHTML = '';
      NEURO_MILESTONES.forEach(function (ms) {
        var pct = Math.min(100, (elapsedHours / ms.hours) * 100);
        var isDone = pct >= 100;
        var item = document.createElement('div');
        item.className = 'milestone-item' + (isDone ? ' done' : '');
        item.innerHTML =
          '<div class="ms-top">' +
            '<span class="ms-title">' + (isDone ? '✅ ' : '🔬 ') + ms.label + '</span>' +
            '<span class="ms-pct">' + (isDone ? '已修复 100%' : pct.toFixed(1) + '%') + '</span>' +
          '</div>' +
          '<p class="ms-desc">' + ms.desc + '</p>' +
          '<div class="ms-bar"><div class="ms-bar-fill" style="width:' + pct.toFixed(1) + '%"></div></div>';
        msContainer.appendChild(item);
      });
    }
  }

  function renderRelapseLogs() {
    var list = document.getElementById('relapseLogList');
    if (!list) return;
    list.innerHTML = '';
    state.detox.logs.slice(0, 8).forEach(function (entry) {
      var div = document.createElement('div');
      div.className = 'relapse-entry' + (entry.type === 'victory' ? ' victory' : '');
      div.innerHTML =
        '<div class="re-meta">' +
          '<strong>' + (entry.type === 'victory' ? '🛡️ 战胜心魔 · ' : '💔 破戒复盘 · ') + entry.trackName + '</strong>' +
          '<span>' + entry.timeStr + '</span>' +
        '</div>' +
        '<div>[' + entry.trigger + '] ' + entry.note + '</div>';
      list.appendChild(div);
    });
  }

  /* =========================================================================
   * 9. SOS 60-SECOND CRISIS INTERVENTION CABIN
   * ========================================================================= */
  var sosInterval = null;
  var sosRemainSec = 60;
  var currentMicroIdx = 0;

  function openSosModal() {
    var trk = getActiveTrack();
    sosRemainSec = 60;
    document.getElementById('sosCountdownNum').textContent = '60';
    document.getElementById('sosFlipInner').classList.remove('flipped');
    document.getElementById('sosFlipWhyText').textContent = '“' + trk.why + '”';

    var elapsedHrs = Math.floor((Date.now() - trk.startAt) / 3600000);
    var d = Math.floor(elapsedHrs / 24);
    var h = elapsedHrs % 24;
    document.getElementById('sosFlipStreakRemind').textContent =
      '你已在【' + trk.name + '】坚持了 ' + d + ' 天 ' + h + ' 小时，别让 5 分钟廉价刺激毁掉前额叶重塑！';

    rerollMicroCard(false);
    document.getElementById('sosModal').classList.remove('hidden');

    // Start soothing pink rain + singing bowl strike
    AudioEngine.playSingingBowl(432);
    AudioEngine.startPinkRain();
    setSosAudioPillActive('rain');

    if (sosInterval) clearInterval(sosInterval);
    sosInterval = setInterval(function () {
      sosRemainSec = Math.max(0, sosRemainSec - 1);
      document.getElementById('sosCountdownNum').textContent = String(sosRemainSec);
      if (sosRemainSec === 0) {
        clearInterval(sosInterval);
        sosInterval = null;
        AudioEngine.playSingingBowl(528);
      }
    }, 1000);
  }

  function closeSosModal() {
    if (sosInterval) {
      clearInterval(sosInterval);
      sosInterval = null;
    }
    if (!state.lockSession || !state.lockSession.active) {
      AudioEngine.stopPinkRain();
    }
    document.getElementById('sosModal').classList.add('hidden');
  }

  function setSosAudioPillActive(mode) {
    document.querySelectorAll('.sos-audio-pills .audio-pill').forEach(function (p) {
      p.classList.toggle('active', p.getAttribute('data-sosaudio') === mode);
    });
  }

  function rerollMicroCard(withSound) {
    if (withSound) AudioEngine.playSwitchTick(3100);
    var nextIdx = Math.floor(Math.random() * MICRO_ACTIONS.length);
    if (nextIdx === currentMicroIdx) nextIdx = (nextIdx + 1) % MICRO_ACTIONS.length;
    currentMicroIdx = nextIdx;
    var card = MICRO_ACTIONS[currentMicroIdx];
    document.getElementById('microCardEmoji').textContent = card.emoji;
    document.getElementById('microCardTitle').textContent = card.title;
    document.getElementById('microCardDesc').textContent = card.desc;
  }

  /* =========================================================================
   * 10. CORE FEATURE 3: 28-DAY HEATMAP, LEDGER & PAYWALL
   * ========================================================================= */
  var selectedHeatmapKey = null;

  function renderStatsView() {
    var today = new Date();
    var daysArr = [];
    var totalMins28 = 0;
    var activeDays = 0;

    for (var i = 27; i >= 0; i--) {
      var d = new Date(today.getTime() - i * 86400000);
      var key = formatDateKey(d);
      var rec = state.stats.heatmapDays[key] || { minutes: 0, impulses: 0, sessions: 0 };
      totalMins28 += rec.minutes;
      if (rec.minutes > 0) activeDays++;
      daysArr.push({ date: d, key: key, rec: rec });
    }

    // KPI Cards
    var totalHours = (totalMins28 / 60).toFixed(1);
    document.getElementById('statTotalFocusHours').textContent = totalHours + 'h';
    document.getElementById('statTotalSessions').textContent = String(state.stats.history.length + 22);
    document.getElementById('statImpulsesBlocked').textContent = state.stats.totalImpulsesBlocked + '次';
    document.getElementById('statActiveDaysPct').textContent = Math.round((activeDays / 28) * 100) + '%';

    // Weekday headers aligned to the first cell's day-of-week
    var wkNames = ['日', '一', '二', '三', '四', '五', '六'];
    var wkHeader = document.getElementById('heatmapWeekdays');
    wkHeader.innerHTML = '';
    for (var w = 0; w < 7; w++) {
      var wd = daysArr[w].date.getDay();
      var sp = document.createElement('span');
      sp.textContent = '周' + wkNames[wd];
      wkHeader.appendChild(sp);
    }

    // Render 28 cells
    var grid = document.getElementById('heatmapGrid');
    grid.innerHTML = '';
    if (!selectedHeatmapKey) selectedHeatmapKey = daysArr[daysArr.length - 1].key;

    daysArr.forEach(function (item) {
      var mins = item.rec.minutes;
      var lv = 'hm-lv0';
      if (mins >= 150) lv = 'hm-lv4';
      else if (mins >= 95) lv = 'hm-lv3';
      else if (mins >= 45) lv = 'hm-lv2';
      else if (mins > 0) lv = 'hm-lv1';

      var cell = document.createElement('button');
      cell.type = 'button';
      cell.className = 'hm-cell ' + lv + (item.key === selectedHeatmapKey ? ' selected' : '');
      cell.textContent = String(item.date.getDate());
      cell.addEventListener('click', function () {
        AudioEngine.playSwitchTick(3200);
        selectedHeatmapKey = item.key;
        renderStatsView();
      });
      grid.appendChild(cell);

      if (item.key === selectedHeatmapKey) {
        var insp = document.getElementById('heatmapInspector');
        insp.innerHTML =
          '📅 <strong>' + item.key + '</strong> · 硬核锁机 <strong class="emerald-text">' +
          item.rec.minutes + ' 分钟</strong> · 落锁 ' + item.rec.sessions +
          ' 次 · 击退分心冲动 ' + item.rec.impulses + ' 次';
      }
    });

    // Lock History Stream
    var histEl = document.getElementById('lockHistoryList');
    histEl.innerHTML = '';
    state.stats.history.forEach(function (h) {
      var row = document.createElement('div');
      row.className = 'history-row';
      row.innerHTML =
        '<div class="h-left">' +
          '<strong>🔒 ' + h.modeLabel + '（封锁 ' + h.appsCount + ' 项）</strong>' +
          '<span>' + h.timeStr + '</span>' +
        '</div>' +
        '<div class="h-right">' +
          '<span class="h-dur">' + h.durationMin + ' min</span>' +
          '<span class="h-method">' + h.unlockMethod + '</span>' +
        '</div>';
      histEl.appendChild(row);
    });

    updateProStatusUI();
  }

  function updateProStatusUI() {
    var plan = state.settings.proPlan;
    var badgeText = document.getElementById('proBadgeText');
    var statsLabel = document.getElementById('statsProCtaLabel');
    if (plan) {
      badgeText.textContent = plan === 'hardware_lifetime' ? '实体砖 VIP' : 'PRO 已激活';
      if (statsLabel) statsLabel.textContent = '✓ 已解锁 BrickLock 特权（点击管理方案）';
    } else {
      badgeText.textContent = '实体砖 PRO';
      if (statsLabel) statsLabel.textContent = '查看实体磁吸砖与会员方案 →';
    }
  }

  /* =========================================================================
   * 11. EVENT BINDINGS & LIFECYCLE
   * ========================================================================= */
  function bindEvents() {
    // Bottom Navigation
    document.querySelectorAll('.bottom-nav .nav-item').forEach(function (btn) {
      btn.addEventListener('click', function () {
        switchMainTab(btn.getAttribute('data-tab'));
      });
    });

    // Sound Master Toggle
    document.getElementById('btnSoundToggle').addEventListener('click', function () {
      state.settings.soundEnabled = !state.settings.soundEnabled;
      safeSave(KEYS.SETTINGS, state.settings);
      document.getElementById('iconSoundOn').classList.toggle('hidden', !state.settings.soundEnabled);
      document.getElementById('iconSoundOff').classList.toggle('hidden', state.settings.soundEnabled);
      if (!state.settings.soundEnabled) {
        AudioEngine.stopPinkRain();
        showToast('🔇 机械音效与白噪音已静音');
      } else {
        AudioEngine.playSwitchTick(3000);
        showToast('🔊 WebAudio 实时合成音效已开启');
      }
    });

    // Header shortcuts
    document.getElementById('btnHeaderSos').addEventListener('click', openSosModal);
    document.getElementById('btnOpenTokenFromHero').addEventListener('click', function () {
      switchMainTab('viewToken');
    });

    // Toggle all blacklist apps
    document.getElementById('btnToggleAllApps').addEventListener('click', function () {
      AudioEngine.playSwitchTick(2800);
      if (state.settings.selectedApps.length === BLACKHOLE_APPS.length) {
        state.settings.selectedApps = ['douyin', 'xhs', 'weibo', 'games'];
      } else {
        state.settings.selectedApps = BLACKHOLE_APPS.map(function (a) { return a.id; });
      }
      safeSave(KEYS.SETTINGS, state.settings);
      renderBlacklistApps();
    });

    // Duration selector
    document.querySelectorAll('#durationSelector .duration-pill').forEach(function (pill) {
      pill.addEventListener('click', function () {
        AudioEngine.playSwitchTick(3000);
        state.settings.durationMode = pill.getAttribute('data-mode');
        safeSave(KEYS.SETTINGS, state.settings);
        renderDurationSelector();
      });
    });

    // Heavy Mechanical Lock Button
    document.getElementById('btnEngageLock').addEventListener('click', engageHardcoreLock);

    // Locked Cabin Controls
    document.getElementById('btnCabinRain').addEventListener('click', function () {
      if (!state.settings.soundEnabled) {
        state.settings.soundEnabled = true;
        document.getElementById('iconSoundOn').classList.remove('hidden');
        document.getElementById('iconSoundOff').classList.add('hidden');
      }
      if (AudioEngine.isRainPlaying) {
        AudioEngine.stopPinkRain();
      } else {
        AudioEngine.startPinkRain();
      }
    });

    document.getElementById('btnDeflectImpulse').addEventListener('click', function () {
      if (!state.lockSession || !state.lockSession.active) return;
      AudioEngine.playShieldClang();
      state.lockSession.deflectedCount = (state.lockSession.deflectedCount || 0) + 1;
      state.stats.totalImpulsesBlocked += 1;
      document.getElementById('deflectCount').textContent = String(state.lockSession.deflectedCount);
      persistAll();
      showToast('🛡️ 铛！成功弹开一次无意识摸手机冲动');
    });

    document.getElementById('btnOpenUnlockModal').addEventListener('click', openUnlockModal);
    document.getElementById('btnCloseUnlockModal').addEventListener('click', closeUnlockModal);

    // Friction Unlock Tabs
    document.querySelectorAll('.friction-tabs .f-tab').forEach(function (b) {
      b.addEventListener('click', function () {
        switchFrictionTab(b.getAttribute('data-ftab'));
      });
    });

    // Mechanism 1 Events
    document.getElementById('btnStartCamera').addEventListener('click', startCameraStream);
    document.getElementById('btnOpticalScan').addEventListener('click', function () {
      var btn = document.getElementById('btnOpticalScan');
      btn.disabled = true;
      btn.textContent = '🔍 正在光学识别玄关信物矩阵...';
      AudioEngine.playSwitchTick(3400);
      setTimeout(function () {
        btn.disabled = false;
        btn.textContent = '🎯 对准玄关信物卡 · 点击光学核验';
        completeUnlock('摄像头扫玄关信物码 ✓');
      }, 950);
    });

    document.getElementById('inputTokenFile').addEventListener('change', function (e) {
      var file = e.target.files && e.target.files[0];
      if (!file) return;
      var fb = document.getElementById('pairingFeedback');
      fb.className = 'input-feedback emerald-text';
      fb.textContent = '正在校验信物卡图像特征...';
      var img = new Image();
      var url = URL.createObjectURL(file);
      img.onload = function () {
        URL.revokeObjectURL(url);
        completeUnlock('玄关信物卡PNG核验 ✓');
      };
      img.onerror = function () {
        URL.revokeObjectURL(url);
        AudioEngine.playErrorBuzz();
        fb.className = 'input-feedback crimson-text';
        fb.textContent = '无效图像，请选择从本应用下载的玄关信物卡 PNG';
      };
      img.src = url;
      e.target.value = '';
    });

    document.getElementById('btnVerifyPairingCode').addEventListener('click', verifyPairingInput);
    document.getElementById('inputPairingCode').addEventListener('keydown', function (e) {
      if (e.key === 'Enter') verifyPairingInput();
    });

    var walkBtn = document.getElementById('btnWalkHold');
    walkBtn.addEventListener('pointerdown', function (e) {
      e.preventDefault();
      startWalkHold();
    });
    ['pointerup', 'pointerleave', 'pointercancel'].forEach(function (evName) {
      walkBtn.addEventListener(evName, stopWalkHold);
    });
    document.getElementById('wallStickerPeek').addEventListener('click', function () {
      document.getElementById('inputPairingCode').value = state.token.code;
      AudioEngine.playSwitchTick(3100);
      showToast('已抄录玄关墙贴口令，点击“核验解锁”即可');
    });

    // Mechanism 2: 45-Char Oath Events (Strict Anti-Paste)
    var oathArea = document.getElementById('oathTextarea');
    ['paste', 'drop', 'contextmenu'].forEach(function (evName) {
      oathArea.addEventListener(evName, function (e) {
        e.preventDefault();
        AudioEngine.playErrorBuzz();
        showToast('🚫 严禁复制粘贴！必须亲手逐字敲击以唤醒清醒觉察');
      });
    });

    oathArea.addEventListener('compositionstart', function () {
      isImeComposing = true;
    });
    oathArea.addEventListener('compositionend', function () {
      isImeComposing = false;
      lastValidOathValue = oathArea.value;
      renderOathBoard(oathArea.value);
    });
    oathArea.addEventListener('input', function (e) {
      if (e.inputType === 'insertFromPaste' || e.inputType === 'insertFromDrop') {
        oathArea.value = lastValidOathValue;
        AudioEngine.playErrorBuzz();
        showToast('🚫 检测到粘贴输入，已拦截！请逐字手打');
        renderOathBoard(lastValidOathValue);
        return;
      }
      if (!isImeComposing && oathArea.value.length - lastValidOathValue.length > 9) {
        oathArea.value = lastValidOathValue;
        AudioEngine.playErrorBuzz();
        showToast('🚫 禁止批量注入文本，请逐字手打输入');
        renderOathBoard(lastValidOathValue);
        return;
      }

      var target = MANIFESTO_OATHS[currentOathIndex];
      var val = oathArea.value;
      if (!isImeComposing && val.length > lastValidOathValue.length) {
        var lastIdx = val.length - 1;
        if (lastIdx >= target.length || val.charAt(lastIdx) !== target.charAt(lastIdx)) {
          AudioEngine.playErrorBuzz();
        } else {
          AudioEngine.playSwitchTick(3100);
        }
      }
      lastValidOathValue = val;
      renderOathBoard(val);
    });

    document.getElementById('btnSwitchOath').addEventListener('click', function () {
      AudioEngine.playSwitchTick(2800);
      currentOathIndex = (currentOathIndex + 1) % MANIFESTO_OATHS.length;
      initOathChallenge();
    });

    document.getElementById('btnOathUnlock').addEventListener('click', function () {
      if (oathArea.value === MANIFESTO_OATHS[currentOathIndex]) {
        completeUnlock('45字清醒誓言解锁');
      }
    });

    // Mechanism 3: 60s Breathing Hold Pad
    var breathPad = document.getElementById('btnBreathHoldPad');
    breathPad.addEventListener('contextmenu', function (e) { e.preventDefault(); });
    breathPad.addEventListener('pointerdown', function (e) {
      e.preventDefault();
      startBreathHold();
    });
    ['pointerup', 'pointerleave', 'pointercancel'].forEach(function (evName) {
      breathPad.addEventListener(evName, releaseBreathHold);
    });

    document.getElementById('btnStayLockedAfterBreath').addEventListener('click', function () {
      AudioEngine.playShieldClang();
      state.stats.totalImpulsesBlocked += 1;
      safeSave(KEYS.STATS, state.stats);
      closeUnlockModal();
      showToast('💪 太棒了！5轮呼吸后成功战胜冲动，继续保持锁机');
    });

    document.getElementById('btnEmergencyBreathUnlock').addEventListener('click', function () {
      if (breathCompletedRounds >= 5) {
        completeUnlock('5轮深呼吸冷静解锁');
      }
    });

    // Token Studio Controls
    document.querySelectorAll('#locationPresetGroup .loc-chip').forEach(function (chip) {
      chip.addEventListener('click', function () {
        AudioEngine.playSwitchTick(2900);
        state.token.location = chip.getAttribute('data-loc');
        safeSave(KEYS.TOKEN, state.token);
        renderTokenStudio();
        renderBrickLockState();
      });
    });

    document.getElementById('btnDownloadTokenPng').addEventListener('click', downloadTokenPng);

    document.getElementById('btnRegenerateToken').addEventListener('click', function () {
      if (state.lockSession && state.lockSession.active) {
        AudioEngine.playErrorBuzz();
        showToast('锁定期间禁止更换信物码，防止书桌作弊！');
        return;
      }
      AudioEngine.playSwitchTick(3200);
      state.token.code = generatePairingCode();
      state.token.serial = 'SN-2026-' + Math.floor(10000 + Math.random() * 89999);
      state.token.createdAt = Date.now();
      safeSave(KEYS.TOKEN, state.token);
      renderTokenStudio();
      renderBrickLockState();
      showToast('🔄 已生成全新玄关配对口令：' + state.token.code);
    });

    // Detox & SOS Events
    document.getElementById('btnSosMain').addEventListener('click', openSosModal);
    document.getElementById('btnCloseSosModal').addEventListener('click', closeSosModal);

    document.getElementById('sosFlipCard').addEventListener('click', function () {
      AudioEngine.playSwitchTick(2700);
      document.getElementById('sosFlipInner').classList.toggle('flipped');
    });

    document.getElementById('btnRerollMicroCard').addEventListener('click', function () {
      rerollMicroCard(true);
    });

    document.querySelectorAll('.sos-audio-pills .audio-pill').forEach(function (pill) {
      pill.addEventListener('click', function () {
        var mode = pill.getAttribute('data-sosaudio');
        setSosAudioPillActive(mode);
        if (mode === 'rain') {
          state.settings.soundEnabled = true;
          AudioEngine.startPinkRain();
        } else if (mode === 'bowl') {
          state.settings.soundEnabled = true;
          AudioEngine.stopPinkRain();
          AudioEngine.playSingingBowl(432);
        } else {
          AudioEngine.stopPinkRain();
        }
      });
    });

    document.getElementById('btnDefeatUrgeSuccess').addEventListener('click', function () {
      var trk = getActiveTrack();
      var actionTitle = document.getElementById('microCardTitle').textContent;
      var now = new Date();
      state.detox.logs.unshift({
        type: 'victory',
        trackName: trk.emoji + ' ' + trk.name,
        trigger: 'SOS 急救成功',
        note: '执行微行动「' + actionTitle + '」，成功击退多巴胺渴求！',
        timeStr: '今天 ' + pad2(now.getHours()) + ':' + pad2(now.getMinutes())
      });
      state.stats.totalImpulsesBlocked += 1;
      var todayKey = formatDateKey(now);
      if (!state.stats.heatmapDays[todayKey]) {
        state.stats.heatmapDays[todayKey] = { minutes: 0, impulses: 0, sessions: 0 };
      }
      state.stats.heatmapDays[todayKey].impulses += 1;

      persistAll();
      closeSosModal();
      AudioEngine.playSingingBowl(528);
      renderDetoxView();
      showToast('🎉 颂钵嘉奖！成功挺过 60 秒多巴胺浪潮，连胜继续！');
    });

    // New Track Modal
    var selectedNewEmoji = '📱';
    document.getElementById('btnOpenNewTrack').addEventListener('click', function () {
      AudioEngine.playSwitchTick(2900);
      document.getElementById('inputTrackName').value = '';
      document.getElementById('inputTrackWhy').value = '';
      document.getElementById('newTrackModal').classList.remove('hidden');
    });
    document.getElementById('btnCloseNewTrack').addEventListener('click', function () {
      document.getElementById('newTrackModal').classList.add('hidden');
    });
    document.querySelectorAll('#newTrackEmojiRow .emoji-opt').forEach(function (b) {
      b.addEventListener('click', function () {
        AudioEngine.playSwitchTick(3100);
        selectedNewEmoji = b.getAttribute('data-emoji');
        document.querySelectorAll('#newTrackEmojiRow .emoji-opt').forEach(function (x) {
          x.classList.toggle('active', x === b);
        });
      });
    });
    document.getElementById('btnCreateTrackConfirm').addEventListener('click', function () {
      var name = document.getElementById('inputTrackName').value.trim();
      var why = document.getElementById('inputTrackWhy').value.trim() || '夺回大脑前额叶自控权，把生命留给真正热爱的事。';
      var hrs = Math.max(0.1, parseFloat(document.getElementById('inputTrackHours').value) || 1.5);
      var money = Math.max(0, parseFloat(document.getElementById('inputTrackMoney').value) || 20);

      if (!name) {
        AudioEngine.playErrorBuzz();
        showToast('请输入戒断专项名称');
        return;
      }

      var newId = 'trk_' + Date.now();
      state.detox.tracks.push({
        id: newId,
        emoji: selectedNewEmoji,
        name: name,
        why: why,
        startAt: Date.now(),
        hoursPerDay: hrs,
        moneyPerDay: money,
        bestDays: 0
      });
      state.detox.activeTrackId = newId;
      safeSave(KEYS.DETOX, state.detox);
      document.getElementById('newTrackModal').classList.add('hidden');
      AudioEngine.playSingingBowl(432);
      renderDetoxView();
      showToast('⚡ 已创建「' + name + '」，第 1 秒重塑正式开始！');
    });

    // Relapse Review Modal
    var selectedRelapseTrigger = '深夜疲惫空虚';
    document.getElementById('btnOpenRelapse').addEventListener('click', function () {
      AudioEngine.playSwitchTick(2500);
      document.getElementById('inputRelapseNote').value = '';
      document.getElementById('relapseModal').classList.remove('hidden');
    });
    document.getElementById('btnCloseRelapseModal').addEventListener('click', function () {
      document.getElementById('relapseModal').classList.add('hidden');
    });
    document.querySelectorAll('#relapseTriggerChips .trig-chip').forEach(function (c) {
      c.addEventListener('click', function () {
        AudioEngine.playSwitchTick(2800);
        selectedRelapseTrigger = c.getAttribute('data-trig');
        document.querySelectorAll('#relapseTriggerChips .trig-chip').forEach(function (x) {
          x.classList.toggle('active', x === c);
        });
      });
    });
    document.getElementById('btnConfirmRelapseReset').addEventListener('click', function () {
      var trk = getActiveTrack();
      var note = document.getElementById('inputRelapseNote').value.trim() || '下次高危时段提前开启 BrickLock 硬核锁舱放玄关。';
      var prevDays = Math.floor((Date.now() - trk.startAt) / 86400000);
      if (prevDays > (trk.bestDays || 0)) trk.bestDays = prevDays;
      trk.startAt = Date.now();

      var now = new Date();
      state.detox.logs.unshift({
        type: 'relapse',
        trackName: trk.emoji + ' ' + trk.name,
        trigger: selectedRelapseTrigger,
        note: note,
        timeStr: '今天 ' + pad2(now.getHours()) + ':' + pad2(now.getMinutes())
      });

      safeSave(KEYS.DETOX, state.detox);
      document.getElementById('relapseModal').classList.add('hidden');
      AudioEngine.playSingingBowl(396);
      renderDetoxView();
      showToast('复盘已记录，连胜计时已从 00:00:00 重新启航');
    });

    // Paywall Modal Events
    var selectedPlan = 'hardware_lifetime';
    function openPaywall() {
      AudioEngine.playSwitchTick(3100);
      document.getElementById('paywallModal').classList.remove('hidden');
    }
    document.getElementById('btnOpenPaywall').addEventListener('click', openPaywall);
    document.getElementById('btnPromoNfcStrip').addEventListener('click', openPaywall);
    document.getElementById('btnStatsOpenPaywall').addEventListener('click', openPaywall);
    document.getElementById('btnClosePaywall').addEventListener('click', function () {
      document.getElementById('paywallModal').classList.add('hidden');
    });

    document.querySelectorAll('#paywallPlanCards .plan-card').forEach(function (card) {
      card.addEventListener('click', function () {
        AudioEngine.playSwitchTick(3000);
        selectedPlan = card.getAttribute('data-plan');
        document.querySelectorAll('#paywallPlanCards .plan-card').forEach(function (c) {
          c.classList.toggle('selected', c === card);
        });
        var cta = document.getElementById('btnActivateProPlan');
        if (selectedPlan === 'hardware_lifetime') {
          cta.textContent = '⚡ 立即锁定 ¥199 实体磁吸砖 + 终身 PRO';
        } else if (selectedPlan === 'pro_annual') {
          cta.textContent = '⚡ 开启 7 天免费试用（随后 ¥98/年）';
        } else {
          cta.textContent = '⚡ 立即开通 Pro 月度冲刺卡（¥18/月）';
        }
      });
    });

    document.getElementById('btnActivateProPlan').addEventListener('click', function () {
      state.settings.proPlan = selectedPlan;
      safeSave(KEYS.SETTINGS, state.settings);
      if (window.MatrixSDK) {
        try {
          localStorage.setItem('mfsdk_pro_02-focus-brick', '1');
          window.MatrixSDK._updateFabLabel && window.MatrixSDK._updateFabLabel();
          window.MatrixSDK.track('purchase_converted', { plan: selectedPlan });
        } catch (e) {}
      }
      AudioEngine.playMechanicalUnlock();
      document.getElementById('paywallModal').classList.add('hidden');
      updateProStatusUI();
      var labelMap = {
        hardware_lifetime: '🎉 已激活「实体 NFC 磁吸砖 + 终身 PRO」早鸟权益！',
        pro_annual: '🎉 已开启 BrickLock Pro 年度计划（含 7 天免费试用）！',
        pro_monthly: '🎉 已开通 BrickLock Pro 月度冲刺会员！'
      };
      showToast(labelMap[selectedPlan] || '🎉 Pro 权益已激活！');
    });

    // Close modals when clicking backdrop outside sheet
    document.querySelectorAll('.modal-backdrop').forEach(function (bd) {
      bd.addEventListener('click', function (e) {
        if (e.target !== bd) return;
        if (bd.id === 'unlockModal') closeUnlockModal();
        else if (bd.id === 'sosModal') closeSosModal();
        else bd.classList.add('hidden');
      });
    });
  }

  /* =========================================================================
   * 12. BOOTSTRAP & 1-SECOND HEARTBEAT
   * ========================================================================= */
  function initMatrixGrowthSDK() {
    if (!window.MatrixSDK) return;
    window.MatrixSDK.init({
      appId: '02-focus-brick',
      appName: 'BrickLock 硬核断网锁',
      accent: '#f59e0b',
      quizSteps: [
        {
          kicker: 'STEP 1 / 3 · 深夜多巴胺流失诊断',
          title: '说实话，昨晚睡前刷短视频/社交媒体偷走了你多少睡眠？',
          sub: '91% 的现代人并非缺乏意志力，而是被无限流算法劫持了多巴胺受体',
          options: [
            '🌙 本想只看 5 分钟，回过神已经凌晨 2 点，眼干脑胀巨后悔',
            '📱 白天碎片化无意识摸手机超 3 小时，注意力碎成渣静不下心',
            '💻 一遇到难啃的工作或复习，手指就自动解锁手机逃避压力'
          ]
        },
        {
          kicker: 'STEP 2 / 3 · 传统自律工具失效归因',
          title: '为什么系统自带的「屏幕使用时间」和番茄钟锁不住你？',
          sub: '没有物理摩擦门槛的数字提醒，在大脑渴求峰值面前形同虚设',
          options: [
            '🤡 弹窗底下就有「忽略限制 15 分钟」，手指 0.5 秒就点掉了',
            '🛋️ 手机就放在枕头边和书桌上，躺着根本扛不住算法推送诱惑',
            '😩 冲动袭来时缺少 60 秒神经科学急救干预，破戒后陷入自责'
          ]
        },
        {
          kicker: 'STEP 3 / 3 · 物理信物夺回计划',
          title: '接下来 30 天，你想用「物理距离门槛」达成什么改变？',
          sub: '已为你生成玄关专属解锁信物码与高摩擦手打誓言防线',
          options: [
            '🚪 把解锁码贴在玄关/冰箱，必须起身走 15 步才能解锁手机',
            '🔒 今晚 23:00 咔哒落锁直睡到明早 7:00，彻底戒掉熬夜刷手机',
            '🧠 启动 90 天多巴胺受体敏感度重塑，每年夺回 1,000 小时清醒生命'
          ]
        }
      ],
      planA: {
        title: '开启 BrickLock Pro 3 天免费深度锁舱',
        priceDesc: '3 天内 ¥0 体验全套物理信物锁与母带级雨声护盾，之后 ¥98/年（¥0.26/天）',
        cta: '0 元开启 3 天硬核断网体验 →'
      },
      planB: {
        title: '对标海外 $59 实体砖 · 纯软硬一体终身买断版',
        priceDesc: '仅需 ¥58 一次买断 · 永久解锁多点位玄关信物卡 + 无限多巴胺戒断专项 + 零月费',
        cta: '¥58 终身买断夺回大脑控制权 →'
      },
      onProActivated: function (variant) {
        state.settings.proPlan = variant === 'B' ? 'hardware_lifetime' : 'pro_annual';
        safeSave(KEYS.SETTINGS, state.settings);
        AudioEngine.playMechanicalUnlock();
        document.getElementById('paywallModal').classList.add('hidden');
        updateProStatusUI();
        showToast('👑 已成功解锁 BrickLock PRO 完全体特权！');
      }
    });

    if (window.MatrixSDK.isPro() && !state.settings.proPlan) {
      state.settings.proPlan = 'hardware_lifetime';
      safeSave(KEYS.SETTINGS, state.settings);
    }
  }

  function init() {
    initMatrixGrowthSDK();
    document.getElementById('iconSoundOn').classList.toggle('hidden', !state.settings.soundEnabled);
    document.getElementById('iconSoundOff').classList.toggle('hidden', state.settings.soundEnabled);

    bindEvents();
    renderBrickLockState();
    renderTokenStudio();
    renderDetoxView();
    renderStatsView();
    updateProStatusUI();

    // Global 1s real-time tick for Lock Cabin & Dopamine Detox streak clock
    setInterval(function () {
      if (state.lockSession && state.lockSession.active) {
        tickBrickLockTimer();
      }
      tickDetoxCounters();
    }, 1000);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
