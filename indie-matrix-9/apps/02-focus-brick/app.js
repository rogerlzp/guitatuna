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

  var DEFAULT_PLEDGE = '合上铁门，把这一刻的安静留给自己。';
  var ahaTrackedSession = false;

  var SVG_ICONS = {
    video: '<svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2"><rect x="3" y="5" width="18" height="14" rx="1"></rect><polygon points="10 9 15 12 10 15 10 9" fill="currentColor"></polygon></svg>',
    feed: '<svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2"><rect x="4" y="4" width="16" height="16" rx="1"></rect><line x1="8" y1="9" x2="16" y2="9"></line><line x1="8" y1="13" x2="16" y2="13"></line><line x1="8" y1="17" x2="12" y2="17"></line></svg>',
    eye: '<svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2"><path d="M2 12s4-6 10-6 10 6 10 6-4 6-10 6-10-6-10-6z"></path><circle cx="12" cy="12" r="2.5"></circle></svg>',
    game: '<svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2"><rect x="3" y="7" width="18" height="10" rx="2"></rect><line x1="8" y1="10" x2="8" y2="14"></line><line x1="6" y1="12" x2="10" y2="12"></line><circle cx="16" cy="11" r="1" fill="currentColor"></circle><circle cx="18" cy="13" r="1" fill="currentColor"></circle></svg>',
    shop: '<svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2"><path d="M6 7h12l1 13H5L6 7z"></path><path d="M9 7a3 3 0 0 1 6 0"></path></svg>',
    chat: '<svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2"><path d="M4 5h16v11H8l-4 4V5z"></path></svg>'
  };

  var BLACKHOLE_APPS = [
    { id: 'douyin', icon: 'video', name: '抖音 / TikTok', sub: '短视频连播', dailyHours: 0.7 },
    { id: 'xhs', icon: 'feed', name: '小红书', sub: '图文推荐流', dailyHours: 0.45 },
    { id: 'weibo', icon: 'eye', name: '微博 / 热搜', sub: '热搜动态', dailyHours: 0.35 },
    { id: 'kuaishou', icon: 'video', name: '视频号 / 快手', sub: '自动连播', dailyHours: 0.45 },
    { id: 'games', icon: 'game', name: '王者 / 手游', sub: '高频竞技', dailyHours: 0.8 },
    { id: 'bilibili', icon: 'video', name: 'B站 / 长视频', sub: '深夜连看', dailyHours: 0.5 },
    { id: 'shopping', icon: 'shop', name: '淘宝 / 拼多多', sub: '夜间逛街', dailyHours: 0.3 },
    { id: 'moments', icon: 'chat', name: '朋友圈 / 闲聊', sub: '零碎红点', dailyHours: 0.35 }
  ];

  // Strictly 45 characters each (verified length === 45)
  var MANIFESTO_OATHS = [
    '此刻顺手点开屏幕，五分钟就会滑走一整小时。我选择合上这扇铁门，把今晚的安静和清醒留给自己。',
    '信息流永远刷不完，短暂麻木换不来踏实休息。我放下无意识的滑动，先把眼前这一件事安稳地做完。',
    '每一次顺手妥协都会打散心神，零碎消遣只会偷走整块时间。现在停手落锁，守住我的专注与真自由。'
  ];

  var NEURO_MILESTONES = [
    {
      hours: 24,
      label: '24 小时 · 心神开始落回地面',
      desc: '停掉高频刷屏满一天，喝水、散步、看窗外这些日常小事会重新有滋味。'
    },
    {
      hours: 72,
      label: '72 小时 · 睡眠节律逐步回稳',
      desc: '告别深夜亮光与零碎刺激满三天，晚上更好入睡，早晨头脑更清爽。'
    },
    {
      hours: 24 * 7,
      label: '7 天 · 能稳稳坐住半小时',
      desc: '不再每几分钟下意识摸手机，看书、写字或干活都能顺畅连成整块。'
    },
    {
      hours: 24 * 30,
      label: '30 天 · 冲动前多出三秒空档',
      desc: '遇上烦躁或无聊，手伸出去前能自然停一下，先想清楚是不是真想看。'
    },
    {
      hours: 24 * 90,
      label: '90 天 · 放下手机成为习惯',
      desc: '不用天天咬牙硬撑，睡前扣上手机、醒来先做事，变成自然日常。'
    }
  ];

  var MICRO_ACTIONS = [
    {
      tag: '喝水',
      title: '起身喝一大口温水或凉水',
      desc: '吞咽和温度变化能帮手和脑子停下抓挠感，十几秒就能把念头打断。'
    },
    {
      tag: '洗脸',
      title: '用凉水拍拍脸颊 15 秒',
      desc: '给发烫的眼皮降降温，比再刷十条短视频更能真正歇一口气。'
    },
    {
      tag: '远眺',
      title: '走到窗边看远处 60 秒',
      desc: '把视线从一尺内的屏幕拉到几十米外，肩膀和眉心会很快松下来。'
    },
    {
      tag: '深蹲',
      title: '原地做 15 个深蹲或伸展',
      desc: '让身体动起来，把原本想往屏幕上耗的躁动甩进腿脚和肩背里。'
    },
    {
      tag: '写字',
      title: '在纸上写下眼前最不想面对的一件事',
      desc: '大多时候手痒不是想看视频，只是在躲一个模糊任务。写出来就轻了一半。'
    },
    {
      tag: '沉肩',
      title: '耸肩憋气 5 秒，然后一口气放下',
      desc: '连续做 3 次，卸掉脖子肩膀攒了一整天的紧绷感。'
    },
    {
      tag: '收桌',
      title: '把手机反扣桌面，整理手边一个小角落',
      desc: '用 3 分钟看得见的小秩序，替代被动往下划屏幕。'
    }
  ];

  /* =========================================================================
   * 2. WEBAUDIO 3-STAGE CAST-IRON VAULT SYNTHESIZER (Zero External Files)
   *    1) 3.8-5.1kHz metallic click (5ms @ t=0)
   *    2) 30ms mechanical travel gap
   *    3) latch bite (1160->410Hz, 25ms @ t=+30ms) + 110->56Hz bolt thunk (90ms)
   *    + ±4% pitch jitter + <800B metallic chamber impulse ConvolverNode
   * ========================================================================= */
  var AudioEngine = {
    ctx: null,
    chamberConv: null,
    chamberWet: null,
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

    _ensureChamberConvolver: function (ctx) {
      if (this.chamberConv && this.chamberWet) return this.chamberWet;
      try {
        var len = Math.floor(ctx.sampleRate * 0.024); // 24ms cast-iron cavity
        var ir = ctx.createBuffer(1, len, ctx.sampleRate);
        var ch = ir.getChannelData(0);
        for (var i = 0; i < len; i++) {
          var t = i / len;
          ch[i] = (Math.random() * 2 - 1) * Math.exp(-t * 5.2);
        }
        var conv = ctx.createConvolver();
        conv.buffer = ir;
        var wet = ctx.createGain();
        wet.gain.setValueAtTime(0.09, ctx.currentTime);
        conv.connect(wet);
        wet.connect(ctx.destination);
        this.chamberConv = conv;
        this.chamberWet = conv;
        return conv;
      } catch (e) {
        return null;
      }
    },

    _connectWithChamber: function (ctx, node) {
      node.connect(ctx.destination);
      var conv = this._ensureChamberConvolver(ctx);
      if (conv) node.connect(conv);
    },

    // 3-Stage Cast-Iron Mechanical Deadbolt Engage
    playHeavyLock: function () {
      var ctx = this.ensureContext();
      if (!ctx) return;
      var now = ctx.currentTime;
      var jitter = 1 + (Math.random() * 0.08 - 0.04); // ±4%
      var gainJit = 1 + (Math.random() * 0.12 - 0.06);

      // Stage 1: High-frequency metallic click (3.8kHz, 5ms @ t=0)
      this._metallicTransient(ctx, now, 3850 * jitter, 0.0055, 0.42 * gainJit, 7.5);
      this._metallicTransient(ctx, now, 5050 * jitter, 0.0045, 0.22 * gainJit, 9.0);

      // 30ms mechanical travel gap -> Stage 2: Latch clack (1160 -> 410Hz, 25ms @ t=+30ms)
      var tLatch = now + 0.030;
      this._metallicTransient(ctx, tLatch, 2350 * jitter, 0.012, 0.34 * gainJit, 6.0);
      var latchOsc = ctx.createOscillator();
      var latchGain = ctx.createGain();
      latchOsc.type = 'triangle';
      latchOsc.frequency.setValueAtTime(1160 * jitter, tLatch);
      latchOsc.frequency.exponentialRampToValueAtTime(410 * jitter, tLatch + 0.025);
      latchGain.gain.setValueAtTime(0.36 * gainJit, tLatch);
      latchGain.gain.exponentialRampToValueAtTime(0.001, tLatch + 0.028);
      latchOsc.connect(latchGain);
      this._connectWithChamber(ctx, latchGain);
      latchOsc.start(tLatch);
      latchOsc.stop(tLatch + 0.032);

      // Stage 3: Heavy door-bolt low thunk (110 -> 56Hz, 90ms decay @ t=+33ms)
      var tBolt = now + 0.033;
      var boltOsc = ctx.createOscillator();
      var boltGain = ctx.createGain();
      boltOsc.type = 'sine';
      boltOsc.frequency.setValueAtTime(110 * jitter, tBolt);
      boltOsc.frequency.exponentialRampToValueAtTime(56 * jitter, tBolt + 0.088);
      boltGain.gain.setValueAtTime(0.68 * gainJit, tBolt);
      boltGain.gain.exponentialRampToValueAtTime(0.001, tBolt + 0.095);
      boltOsc.connect(boltGain);
      this._connectWithChamber(ctx, boltGain);
      boltOsc.start(tBolt);
      boltOsc.stop(tBolt + 0.105);
    },

    // 10-minute breather toggle latch
    playBreatherLatch: function () {
      var ctx = this.ensureContext();
      if (!ctx) return;
      var now = ctx.currentTime;
      var jitter = 1 + (Math.random() * 0.06 - 0.03);
      this._metallicTransient(ctx, now, 1650 * jitter, 0.014, 0.28, 6.0);
      this._metallicTransient(ctx, now + 0.042, 1120 * jitter, 0.024, 0.34, 5.5);
    },

    // Tumbler release + warm brass chime
    playMechanicalUnlock: function () {
      var ctx = this.ensureContext();
      if (!ctx) return;
      var now = ctx.currentTime;
      var jitter = 1 + (Math.random() * 0.06 - 0.03);

      this._metallicTransient(ctx, now, 2700 * jitter, 0.012, 0.32, 6.5);
      this._metallicTransient(ctx, now + 0.034, 3400 * jitter, 0.016, 0.30, 7.0);

      var notes = [587.33, 880.0];
      for (var i = 0; i < notes.length; i++) {
        var t = now + 0.038 + i * 0.045;
        var osc = ctx.createOscillator();
        var g = ctx.createGain();
        osc.type = 'sine';
        osc.frequency.setValueAtTime(notes[i] * jitter, t);
        g.gain.setValueAtTime(0.16, t);
        g.gain.exponentialRampToValueAtTime(0.001, t + 0.36);
        osc.connect(g);
        this._connectWithChamber(ctx, g);
        osc.start(t);
        osc.stop(t + 0.38);
      }
    },

    playSwitchTick: function (pitch) {
      var ctx = this.ensureContext();
      if (!ctx) return;
      var jitter = 1 + (Math.random() * 0.08 - 0.04);
      this._metallicTransient(ctx, ctx.currentTime, (pitch || 2900) * jitter, 0.014, 0.14, 6.0);
    },

    playShieldClang: function () {
      var ctx = this.ensureContext();
      if (!ctx) return;
      var now = ctx.currentTime;
      var jitter = 1 + (Math.random() * 0.06 - 0.03);
      this._metallicTransient(ctx, now, 2200 * jitter, 0.035, 0.28, 6.5);
      var osc = ctx.createOscillator();
      var g = ctx.createGain();
      osc.type = 'sine';
      osc.frequency.setValueAtTime(760 * jitter, now);
      osc.frequency.exponentialRampToValueAtTime(380 * jitter, now + 0.16);
      g.gain.setValueAtTime(0.18, now);
      g.gain.exponentialRampToValueAtTime(0.001, now + 0.18);
      osc.connect(g);
      this._connectWithChamber(ctx, g);
      osc.start(now);
      osc.stop(now + 0.19);
    },

    playErrorBuzz: function () {
      var ctx = this.ensureContext();
      if (!ctx) return;
      var now = ctx.currentTime;
      var osc = ctx.createOscillator();
      var g = ctx.createGain();
      osc.type = 'sawtooth';
      osc.frequency.setValueAtTime(140, now);
      osc.frequency.linearRampToValueAtTime(92, now + 0.12);
      g.gain.setValueAtTime(0.14, now);
      g.gain.exponentialRampToValueAtTime(0.001, now + 0.14);
      osc.connect(g);
      g.connect(ctx.destination);
      osc.start(now);
      osc.stop(now + 0.15);
    },

    playSingingBowl: function (baseFreq) {
      var ctx = this.ensureContext();
      if (!ctx) return;
      var now = ctx.currentTime;
      var f = baseFreq || 432;
      var partials = [
        { ratio: 1.0, amp: 0.22, decay: 3.1 },
        { ratio: 1.004, amp: 0.16, decay: 2.9 },
        { ratio: 2.71, amp: 0.09, decay: 1.9 }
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

    startPinkRain: function () {
      if (this.isRainPlaying) return;
      var ctx = this.ensureContext();
      if (!ctx) return;

      var sampleRate = ctx.sampleRate;
      var length = sampleRate * 4;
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
          if (Math.random() < 0.0012) pink += (Math.random() * 0.22 - 0.11);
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
      filter.frequency.setValueAtTime(1120, ctx.currentTime);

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

    _metallicTransient: function (ctx, startTime, freq, duration, volume, qVal) {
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
      bp.Q.setValueAtTime(qVal || 5.5, startTime);

      var g = ctx.createGain();
      g.gain.setValueAtTime(volume, startTime);
      g.gain.exponentialRampToValueAtTime(0.001, startTime + duration);

      noise.connect(bp);
      bp.connect(g);
      this._connectWithChamber(ctx, g);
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
          emoji: '视频',
          name: '戒深夜刷短视频',
          why: '不想再凌晨两点眼睛发酸后悔，把清晨还给自己。',
          startAt: now - (4 * 86400 + 16 * 3600 + 42 * 60 + 18) * 1000,
          hoursPerDay: 1.8,
          moneyPerDay: 25,
          bestDays: 14
        },
        {
          id: 'trk_sleep',
          emoji: '熬夜',
          name: '戒凌晨报复性熬夜',
          why: '告别第二天心慌头晕，稳稳睡够一整觉。',
          startAt: now - (2 * 86400 + 9 * 3600 + 18 * 60 + 5) * 1000,
          hoursPerDay: 1.5,
          moneyPerDay: 30,
          bestDays: 9
        },
        {
          id: 'trk_sugar',
          emoji: '甜饮',
          name: '戒高糖奶茶/夜宵',
          why: '少吃夜宵少喝甜饮，午后不再发困发沉。',
          startAt: now - (8 * 86400 + 5 * 3600 + 12 * 60 + 40) * 1000,
          hoursPerDay: 0.8,
          moneyPerDay: 28,
          bestDays: 12
        },
        {
          id: 'trk_game',
          emoji: '游戏',
          name: '戒冲动氪金/手游',
          why: '把晚上和周末留给真正在意的事。',
          startAt: now - (16 * 86400 + 11 * 3600 + 35 * 60 + 10) * 1000,
          hoursPerDay: 2.2,
          moneyPerDay: 45,
          bestDays: 21
        }
      ],
      logs: [
        {
          type: 'victory',
          trackName: '戒深夜刷短视频',
          trigger: '手痒急救',
          note: '23:40 差点点开短视频，喝了杯温水听完雨声就放下了。',
          timeStr: '昨晚 23:42'
        },
        {
          type: 'relapse',
          trackName: '戒凌晨报复性熬夜',
          trigger: '深夜太累',
          note: '改完方案顺手看手机超了 1 小时；对策：23:00 前先试锁 15 分钟。',
          timeStr: '2 天前'
        }
      ]
    };
  }

  function createInitialStatsData() {
    var today = new Date();
    var heatmap = {};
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
          modeLabel: '60m 深度专注',
          appsCount: 5,
          durationMin: 60,
          unlockMethod: '到点自动开栓',
          timeStr: '今天 10:30'
        },
        {
          modeLabel: '明早 07:00 整夜锁',
          appsCount: 6,
          durationMin: 465,
          unlockMethod: '玄关信物口令',
          timeStr: '今天 07:02'
        },
        {
          modeLabel: '自由计时锁',
          appsCount: 5,
          durationMin: 94,
          unlockMethod: '玄关信物口令',
          timeStr: '昨天 21:48'
        },
        {
          modeLabel: '25m 短时收心',
          appsCount: 4,
          durationMin: 18,
          unlockMethod: '45 字铭牌手打',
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
      userPledge: DEFAULT_PLEDGE,
      proPlan: null
    }),
    token: safeLoad(KEYS.TOKEN, null),
    lockSession: safeLoad(KEYS.LOCK_SESSION, null),
    detox: safeLoad(KEYS.DETOX, null),
    stats: safeLoad(KEYS.STATS, null)
  };

  if (!state.settings.userPledge) state.settings.userPledge = DEFAULT_PLEDGE;
  if (!state.token) {
    state.token = {
      code: generatePairingCode(),
      location: '玄关防盗门内侧',
      serial: 'SN-2026-' + Math.floor(10000 + Math.random() * 89999),
      paired: false,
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
    document.querySelectorAll('.tab-view').forEach(function (v) {
      v.classList.toggle('active', v.id === tabId);
    });
    document.querySelectorAll('.nav-item').forEach(function (n) {
      n.classList.toggle('active', n.getAttribute('data-tab') === tabId);
    });

    if (tabId === 'viewToken') renderTokenStudio();
    else if (tabId === 'viewDetox') renderDetoxView();
    else if (tabId === 'viewStats') renderStatsView();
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

  function formatMS(totalSeconds) {
    var s = Math.max(0, Math.floor(totalSeconds));
    return pad2(Math.floor(s / 60)) + ':' + pad2(s % 60);
  }

  function computeMorning7Target(nowMs) {
    var d = new Date(nowMs);
    var target = new Date(d);
    target.setHours(7, 0, 0, 0);
    if (target.getTime() - nowMs < 5 * 60 * 1000) {
      target.setDate(target.getDate() + 1);
    }
    return target.getTime();
  }

  /* =========================================================================
   * 5. CORE FEATURE 1: CAST-IRON VAULT & 15m TRIAL LOCK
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
        '<span class="app-glyph">' + (SVG_ICONS[app.icon] || SVG_ICONS.feed) + '</span>' +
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
            showToast('至少保留 1 款常刷应用');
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
    var heroTag = document.getElementById('heroSelectedAppsTag');
    if (heroTag) heroTag.textContent = '已选 ' + state.settings.selectedApps.length + ' 款';
    document.getElementById('estimatedSavedHours').textContent = totalHours.toFixed(1) + 'h';
    var toggleAllBtn = document.getElementById('btnToggleAllApps');
    if (toggleAllBtn) {
      toggleAllBtn.textContent = state.settings.selectedApps.length === BLACKHOLE_APPS.length ? '精简' : '全选';
    }
  }

  function renderDurationSelector() {
    var mode = state.settings.durationMode;
    document.querySelectorAll('#durationSelector .duration-pill').forEach(function (p) {
      p.classList.toggle('active', p.getAttribute('data-mode') === mode);
    });

    var diffHrs = ((computeMorning7Target(Date.now()) - Date.now()) / 3600000).toFixed(1);
    var mSub = document.getElementById('morning7Sub');
    if (mSub) mSub.textContent = '约 ' + diffHrs + 'h';

    var helperMap = {
      '15m': '试锁体验 15 分钟：免配对，放下手机歇口气，到点自动退栓',
      '25m': '短时收心 25 分钟：先把眼前最急的小事做完',
      '60m': '深度专注 60 分钟：安心读书、写字或处理正事',
      'morning7': '整夜安睡：持续到明早 07:00（约 ' + diffHrs + ' 小时）',
      'free': '自由计时：无自动开栓，仅玄关信物或 3 秒冷静核验后退栓'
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

    var pledge = state.settings.userPledge || DEFAULT_PLEDGE;
    var p1 = document.getElementById('platePledgeText');
    var p2 = document.getElementById('lockedPlatePledgeText');
    if (p1) p1.textContent = '「' + pledge + '」';
    if (p2) p2.textContent = '「' + pledge + '」';

    // Update optional token strip
    var stripLabel = document.getElementById('boundTokenStripLabel');
    var previewCode = document.getElementById('boundTokenCodePreview');
    var dot = document.getElementById('boundTokenDot');
    if (state.token.paired) {
      if (stripLabel) stripLabel.textContent = '已绑信物：' + state.token.location;
      if (previewCode) previewCode.textContent = state.token.code;
      if (dot) dot.classList.add('paired');
    } else {
      if (stripLabel) stripLabel.textContent = '进阶：绑定玄关信物 · 解锁真物理隔离';
      if (previewCode) previewCode.textContent = '可选 ›';
      if (dot) dot.classList.remove('paired');
    }

    if (isLocked) {
      var sess = state.lockSession;
      document.getElementById('lockedModeLabel').textContent = sess.modeLabel;
      document.getElementById('lockedAppsCountBadge').textContent = sess.lockedApps.length + ' 款';
      document.getElementById('deflectCount').textContent = String(sess.deflectedCount || 0);

      var chipsWrap = document.getElementById('lockedAppChips');
      chipsWrap.innerHTML = '';
      sess.lockedApps.forEach(function (appId) {
        var found = BLACKHOLE_APPS.find(function (a) { return a.id === appId; });
        if (found) {
          var s = document.createElement('span');
          s.className = 'locked-chip';
          s.textContent = found.name;
          chipsWrap.appendChild(s);
        }
      });
      tickBrickLockTimer();
    } else {
      renderBlacklistApps();
      renderDurationSelector();
    }
  }

  function engageLockWithMode(mode) {
    if (state.settings.selectedApps.length === 0) {
      showToast('请至少勾选 1 款常刷应用');
      return;
    }

    var now = Date.now();
    var targetEndAt = null;
    var modeLabel = '60m 深度专注';

    if (mode === '15m') {
      targetEndAt = now + 15 * 60 * 1000;
      modeLabel = '15m 试锁体验';
    } else if (mode === '25m') {
      targetEndAt = now + 25 * 60 * 1000;
      modeLabel = '25m 短时收心';
    } else if (mode === '60m') {
      targetEndAt = now + 60 * 60 * 1000;
      modeLabel = '60m 深度专注';
    } else if (mode === 'morning7') {
      targetEndAt = computeMorning7Target(now);
      modeLabel = '明早 07:00 整夜锁';
    } else {
      targetEndAt = null;
      modeLabel = '自由计时锁';
    }

    state.lockSession = {
      active: true,
      mode: mode,
      modeLabel: modeLabel,
      startAt: now,
      targetEndAt: targetEndAt,
      pauseUntilAt: 0,
      pauseUsedCount: 0,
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
        action: mode === '15m' ? 'trial_lock_15m' : 'engage_lock',
        mode: mode,
        apps_count: state.lockSession.lockedApps.length
      });
    }
    showToast(mode === '15m'
      ? '铁栓已落锁 15 分钟 · 放下手机歇会儿吧'
      : '铁栓已落锁 · 请把手机放远一点');
  }

  function engageTrialLock15m() {
    state.settings.durationMode = '15m';
    safeSave(KEYS.SETTINGS, state.settings);
    engageLockWithMode('15m');
  }

  function engageHardcoreLock() {
    engageLockWithMode(state.settings.durationMode);
  }

  function startTenMinBreather() {
    if (!state.lockSession || !state.lockSession.active) return false;
    var sess = state.lockSession;
    if ((sess.pauseUsedCount || 0) >= 1) {
      showToast('本轮已经用过 10 分钟歇口气');
      return false;
    }
    var pauseMs = 10 * 60 * 1000;
    sess.pauseUntilAt = Date.now() + pauseMs;
    sess.pauseUsedCount = (sess.pauseUsedCount || 0) + 1;
    if (sess.targetEndAt) {
      sess.targetEndAt += pauseMs;
    }
    safeSave(KEYS.LOCK_SESSION, state.lockSession);
    AudioEngine.playBreatherLatch();
    closeUnlockModal();
    renderBrickLockState();
    showToast('已先歇 10 分钟 · 到点自动重新落锁');
    return true;
  }

  function resumeFromBreatherNow() {
    if (!state.lockSession || !state.lockSession.active) return;
    var sess = state.lockSession;
    var now = Date.now();
    if (sess.pauseUntilAt && sess.pauseUntilAt > now && sess.targetEndAt) {
      // Deduct unused breather duration back from targetEndAt
      sess.targetEndAt -= (sess.pauseUntilAt - now);
    }
    sess.pauseUntilAt = 0;
    safeSave(KEYS.LOCK_SESSION, state.lockSession);
    AudioEngine.playHeavyLock();
    renderBrickLockState();
    showToast('已提前合上门栓，继续专注');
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
    showToast('已退栓开锁（' + unlockMethodLabel + '）');
  }

  function tickBrickLockTimer() {
    if (!state.lockSession || !state.lockSession.active) return;
    var sess = state.lockSession;
    var now = Date.now();
    var breatherBanner = document.getElementById('breatherActiveBanner');
    var breatherText = document.getElementById('breatherCountdownText');
    var statusBadgeText = document.getElementById('vaultStatusBadgeText');
    var statusBadge = document.getElementById('vaultStatusBadge');
    var headerTag = document.getElementById('headerStatusTag');

    if (sess.pauseUntilAt && sess.pauseUntilAt > 0) {
      if (now >= sess.pauseUntilAt) {
        sess.pauseUntilAt = 0;
        safeSave(KEYS.LOCK_SESSION, state.lockSession);
        AudioEngine.playHeavyLock();
        showToast('10 分钟已到 · 门栓已自动合上');
      } else {
        var remPauseSec = Math.ceil((sess.pauseUntilAt - now) / 1000);
        if (breatherBanner) breatherBanner.classList.remove('hidden');
        if (breatherText) breatherText.textContent = '歇口气中 · ' + formatMS(remPauseSec) + ' 后自动落锁';
        if (statusBadgeText) statusBadgeText.textContent = '暂缓歇口气';
        if (statusBadge) statusBadge.classList.add('paused');
        if (headerTag) headerTag.textContent = 'PAUSE';
      }
    }

    if (!sess.pauseUntilAt) {
      if (breatherBanner) breatherBanner.classList.add('hidden');
      if (statusBadgeText) statusBadgeText.textContent = '铁栓已扣 · 专注中';
      if (statusBadge) statusBadge.classList.remove('paused');
      if (headerTag) headerTag.textContent = 'LOCKED';
    }

    var elapsedSec = Math.max(0, Math.floor((now - sess.startAt) / 1000));
    var circumference = 603.18;
    var circle = document.getElementById('vaultProgressCircle');
    var caption = document.getElementById('vaultTimerCaption');
    var mainDigits = document.getElementById('vaultMainTimer');
    var subReadout = document.getElementById('vaultSubReadout');

    var eMin = Math.floor(elapsedSec / 60);
    var eSec = elapsedSec % 60;

    if (sess.targetEndAt) {
      var effectiveEnd = sess.targetEndAt;
      var remainSec = Math.max(0, Math.ceil((effectiveEnd - now) / 1000));
      var totalSec = Math.max(1, Math.round((effectiveEnd - sess.startAt) / 1000));
      var ratio = Math.min(1, Math.max(0, remainSec / totalSec));

      caption.textContent = sess.pauseUntilAt ? '暂缓中 · 剩余总时长' : '剩余落锁倒计时';
      mainDigits.textContent = formatHMS(remainSec);
      subReadout.textContent = '已守住 ' + eMin + '分' + pad2(eSec) + '秒';
      if (circle) {
        circle.style.strokeDashoffset = String(circumference * (1 - ratio));
      }

      if (!sess.pauseUntilAt && remainSec <= 0) {
        completeUnlock('到点自动开栓');
      }
    } else {
      caption.textContent = '自由落锁已持续';
      mainDigits.textContent = formatHMS(elapsedSec);
      subReadout.textContent = '轻碰信物或经 3 秒冷静后开栓';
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
      txt.textContent = AudioEngine.isRainPlaying ? '播放中 · 点此关' : '点此开启';
    }
  }

  /* =========================================================================
   * 6. CAST-IRON & BRASS ENTRYWAY PLAQUE GENERATOR (Canvas 2D QR Matrix)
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

    for (var ar = 20; ar <= 24; ar++) {
      for (var ac = 20; ac <= 24; ac++) {
        reserved[ar][ac] = true;
        var aBorder = ar === 20 || ar === 24 || ac === 20 || ac === 24;
        var aCenter = ar === 22 && ac === 22;
        grid[ar][ac] = (aBorder || aCenter) ? 1 : 0;
      }
    }

    for (var i = 8; i < N - 8; i++) {
      reserved[6][i] = true;
      reserved[i][6] = true;
      grid[6][i] = i % 2 === 0 ? 1 : 0;
      grid[i][6] = i % 2 === 0 ? 1 : 0;
    }

    for (var er = 12; er <= 16; er++) {
      for (var ec = 12; ec <= 16; ec++) {
        reserved[er][ec] = true;
        grid[er][ec] = 0;
      }
    }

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
    var W = canvas.width;
    var H = canvas.height;

    ctx.clearRect(0, 0, W, H);

    // 1. Cast-Iron Plate Body
    var bgGrad = ctx.createLinearGradient(0, 0, W, H);
    bgGrad.addColorStop(0, '#23201C');
    bgGrad.addColorStop(0.5, '#1A1A1A');
    bgGrad.addColorStop(1, '#121211');
    roundRectPath(ctx, 10, 10, W - 20, H - 20, 10);
    ctx.fillStyle = bgGrad;
    ctx.fill();
    ctx.lineWidth = 4;
    ctx.strokeStyle = '#A6843A';
    ctx.stroke();

    // Inner double brass hairline
    roundRectPath(ctx, 24, 24, W - 48, H - 48, 6);
    ctx.lineWidth = 1.5;
    ctx.strokeStyle = 'rgba(200, 164, 88, 0.45)';
    ctx.stroke();

    // 4 Brass Corner Rivets
    var rivets = [[48, 48], [W - 48, 48], [48, H - 48], [W - 48, H - 48]];
    rivets.forEach(function (pt) {
      ctx.beginPath();
      ctx.arc(pt[0], pt[1], 10, 0, Math.PI * 2);
      ctx.fillStyle = '#C8A458';
      ctx.fill();
      ctx.strokeStyle = '#141008';
      ctx.lineWidth = 2;
      ctx.stroke();
      ctx.beginPath();
      ctx.moveTo(pt[0] - 6, pt[1] - 3);
      ctx.lineTo(pt[0] + 6, pt[1] + 3);
      ctx.strokeStyle = '#332816';
      ctx.lineWidth = 2;
      ctx.stroke();
    });

    // Header Typography
    ctx.textAlign = 'center';
    ctx.fillStyle = '#C8A458';
    ctx.font = 'bold 21px ui-monospace, SFMono-Regular, Menlo, monospace';
    ctx.fillText('BRICKLOCK // PHYSICAL KEY PLAQUE', W / 2, 102);

    ctx.fillStyle = '#EDE4D3';
    ctx.font = 'bold 34px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('专注保险柜 · 玄关信物卡', W / 2, 150);

    // Location Plate
    var locText = '张贴点位：' + state.token.location;
    roundRectPath(ctx, 150, 174, W - 300, 44, 4);
    ctx.fillStyle = '#271F12';
    ctx.fill();
    ctx.strokeStyle = '#A6843A';
    ctx.lineWidth = 2;
    ctx.stroke();
    ctx.fillStyle = '#C8A458';
    ctx.font = 'bold 21px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText(locText, W / 2, 203);

    // Aged Ivory QR Plate
    var qrBoxSize = 436;
    var qrX = (W - qrBoxSize) / 2;
    var qrY = 246;
    roundRectPath(ctx, qrX, qrY, qrBoxSize, qrBoxSize, 6);
    ctx.fillStyle = '#EDE4D3';
    ctx.fill();
    ctx.strokeStyle = '#A6843A';
    ctx.lineWidth = 2.5;
    ctx.stroke();

    // 29x29 QR Matrix
    var matrix = buildQrMatrix29(state.token.code + '|' + state.token.location);
    var quiet = 30;
    var cell = (qrBoxSize - quiet * 2) / 29;

    ctx.fillStyle = '#171614';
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

    // Center Cast-Iron & Brass Lock Emblem
    roundRectPath(ctx, W / 2 - 36, qrY + qrBoxSize / 2 - 36, 72, 72, 6);
    ctx.fillStyle = '#1A1A1A';
    ctx.fill();
    ctx.lineWidth = 3.5;
    ctx.strokeStyle = '#C8A458';
    ctx.stroke();

    ctx.strokeStyle = '#C8A458';
    ctx.lineWidth = 4.5;
    ctx.beginPath();
    ctx.arc(W / 2, qrY + qrBoxSize / 2 - 8, 11, Math.PI, 0, false);
    ctx.stroke();
    roundRectPath(ctx, W / 2 - 16, qrY + qrBoxSize / 2 - 6, 32, 24, 3);
    ctx.fillStyle = '#A6843A';
    ctx.fill();

    // Pairing Code Readout Box
    var codeY = 712;
    roundRectPath(ctx, 76, codeY, W - 152, 112, 6);
    ctx.fillStyle = '#141311';
    ctx.fill();
    ctx.strokeStyle = '#A6843A';
    ctx.lineWidth = 2;
    ctx.stroke();

    ctx.fillStyle = '#9C9488';
    ctx.font = '19px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('玄关墙贴唯一配对口令', W / 2, codeY + 36);

    var isLocked = !!(state.lockSession && state.lockSession.active);
    ctx.fillStyle = '#C8A458';
    ctx.font = 'bold 40px ui-monospace, SFMono-Regular, Menlo, monospace';
    ctx.fillText(isLocked ? 'BRK-••••-••' : state.token.code, W / 2, codeY + 88);

    ctx.fillStyle = '#EDE4D3';
    ctx.font = '19px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('打印贴于玄关或冰箱 · 起身走 15 步再来开栓', W / 2, 868);

    ctx.fillStyle = '#6E675E';
    ctx.font = '15px ui-monospace, SFMono-Regular, Menlo, monospace';
    ctx.fillText(state.token.serial + '  ·  OFFLINE PLAQUE', W / 2, 906);
  }

  function renderTokenStudio() {
    document.querySelectorAll('#locationPresetGroup .loc-chip').forEach(function (ch) {
      ch.classList.toggle('active', ch.getAttribute('data-loc') === state.token.location);
    });

    var isLocked = !!(state.lockSession && state.lockSession.active);
    var plainEl = document.getElementById('tokenPlainCode');
    if (plainEl) {
      plainEl.textContent = isLocked ? 'BRK-••••-••（落锁中请去玄关查看）' : state.token.code;
    }

    var regenBtn = document.getElementById('btnRegenerateToken');
    if (regenBtn) {
      regenBtn.disabled = isLocked;
      regenBtn.style.opacity = isLocked ? '0.45' : '1';
    }

    drawTokenCardCanvas();
  }

  function downloadTokenPng() {
    if (state.lockSession && state.lockSession.active) {
      AudioEngine.playErrorBuzz();
      showToast('落锁期间不可导出铭牌卡，请先退栓');
      return;
    }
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
      state.token.paired = true;
      safeSave(KEYS.TOKEN, state.token);
      renderBrickLockState();
      showToast('铭牌卡 PNG 已导出 · 贴在玄关门后即可使用');
    } catch (e) {
      showToast('导出失败，请长按上方铭牌保存图片');
    }
  }

  /* =========================================================================
   * 7. 3-SECOND FRICTION GATE + 3 HIGH-FRICTION UNLOCK MECHANISMS
   * ========================================================================= */
  var activeCameraStream = null;
  var currentOathIndex = 0;
  var isImeComposing = false;
  var lastValidOathValue = '';
  var frictionTimer = null;
  var frictionSecLeft = 3;

  var breathCompletedRounds = 0;
  var breathHolding = false;
  var breathRoundMs = 0;
  var breathInterval = null;
  var lastBreathStage = '';

  function stopFrictionTimer() {
    if (frictionTimer) {
      clearInterval(frictionTimer);
      frictionTimer = null;
    }
  }

  function openUnlockModal() {
    var toastEl = document.getElementById('globalToast');
    if (toastEl) toastEl.classList.add('hidden');
    AudioEngine.playSwitchTick(2400);
    document.getElementById('unlockModal').classList.remove('hidden');

    // Step A: 3-second cooling gate
    document.getElementById('frictionGateStep').classList.remove('hidden');
    document.getElementById('frictionVerifyBody').classList.add('hidden');
    document.getElementById('unlockModalKicker').textContent = 'COOLING GATE // 3 秒冷静';
    document.getElementById('unlockModalTitle').textContent = '先停 3 秒再开栓';

    var trk = getActiveTrack();
    var streakDays = Math.floor(Math.max(0, Date.now() - trk.startAt) / 86400000) + 1;
    var lockMin = state.lockSession ? Math.floor(Math.max(0, Date.now() - state.lockSession.startAt) / 60000) : 0;
    document.getElementById('frictionStreakHeadline').textContent =
      '要放弃第 ' + streakDays + ' 天 · 已守住 ' + lockMin + ' 分钟？';
    document.getElementById('frictionPledgeText').textContent =
      '「' + (state.settings.userPledge || DEFAULT_PLEDGE) + '」';

    var breatherBtn = document.getElementById('btnStartBreather10m');
    if (breatherBtn) {
      var used = state.lockSession ? (state.lockSession.pauseUsedCount || 0) : 0;
      breatherBtn.classList.toggle('hidden', used >= 1);
    }

    var passBtn = document.getElementById('btnPassFriction3s');
    stopFrictionTimer();
    frictionSecLeft = 3;
    passBtn.disabled = true;
    passBtn.textContent = '请先冷静 3 秒...';
    frictionTimer = setInterval(function () {
      frictionSecLeft -= 1;
      if (frictionSecLeft <= 0) {
        stopFrictionTimer();
        passBtn.disabled = false;
        passBtn.textContent = '仍要提前开栓 · 进入核验台 ›';
      } else {
        passBtn.textContent = '请先冷静 ' + frictionSecLeft + ' 秒...';
      }
    }, 1000);

    // Prepare Step B
    document.getElementById('scanTargetLoc').textContent = state.token.location;
    document.getElementById('inputPairingCode').value = '';
    document.getElementById('pairingFeedback').textContent = '';

    initOathChallenge();
    initBreathChallenge();
  }

  function revealVerifyBody() {
    stopFrictionTimer();
    AudioEngine.playSwitchTick(2950);
    document.getElementById('frictionGateStep').classList.add('hidden');
    document.getElementById('frictionVerifyBody').classList.remove('hidden');
    document.getElementById('unlockModalKicker').textContent = 'UNLOCK VERIFY // 核验退栓';
    document.getElementById('unlockModalTitle').textContent = '确认退栓核验台';
    switchFrictionTab('fScan');
  }

  function closeUnlockModal() {
    stopFrictionTimer();
    stopCameraStream();
    stopBreathLoop();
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

  function startCameraStream() {
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
      var fb = document.getElementById('pairingFeedback');
      fb.className = 'input-feedback amber-text';
      fb.textContent = '当前浏览器不支持摄像头直调，请选信物图或输入墙贴口令';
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
        var fb = document.getElementById('pairingFeedback');
        fb.className = 'input-feedback amber-text';
        fb.textContent = '未开启摄像头权限，可选信物图或输入墙贴口令';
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
      state.token.paired = true;
      safeSave(KEYS.TOKEN, state.token);
      fb.className = 'input-feedback emerald-text';
      fb.textContent = '口令一致，正在退栓...';
      completeUnlock('玄关信物口令');
    } else {
      AudioEngine.playErrorBuzz();
      fb.className = 'input-feedback crimson-text';
      fb.textContent = '口令不对，请到【' + state.token.location + '】核对铭牌';
    }
  }

  function initOathChallenge() {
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

    if (typed.length > target.length) errCount += (typed.length - target.length);

    var correctLen = Math.min(typed.length, target.length);
    document.getElementById('oathProgressText').textContent = '进度：' + correctLen + ' / ' + target.length + ' 字';

    var errBadge = document.getElementById('oathErrorBadge');
    if (errCount > 0) {
      errBadge.className = 'oath-bad';
      errBadge.textContent = '错 ' + errCount + ' 处';
    } else {
      errBadge.className = 'oath-ok';
      errBadge.textContent = typed.length === target.length ? '完全一致' : '零错字';
    }

    var unlockBtn = document.getElementById('btnOathUnlock');
    var exactMatch = typed === target;
    unlockBtn.disabled = !exactMatch;
    unlockBtn.textContent = exactMatch ? '核验通过 · 退栓开锁' : '需完整手打 45 字';
  }

  function initBreathChallenge() {
    stopBreathLoop();
    breathCompletedRounds = 0;
    breathRoundMs = 0;
    lastBreathStage = '';
    updateBreathDots();
    document.getElementById('breathUnlockZone').classList.add('hidden');
    document.getElementById('breathPhaseTitle').textContent = '按住吸气';
    document.getElementById('breathPhaseSec').textContent = '第 1 / 5 轮';
    document.getElementById('breathStatusHint').textContent = '手指按住圆环开始本轮呼吸';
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
      halo.style.borderColor = 'rgba(166, 132, 58, 0.65)';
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
        if (lastBreathStage !== 'inhale') {
          lastBreathStage = 'inhale';
          AudioEngine.playSwitchTick(1800);
        }
        var pIn = breathRoundMs / 4000;
        halo.style.transform = 'scale(' + (1 + 0.56 * pIn).toFixed(3) + ')';
        halo.style.borderColor = '#A6843A';
        titleEl.textContent = '吸气 ' + Math.ceil((4000 - breathRoundMs) / 1000) + 's';
        secEl.textContent = '第 ' + curRoundNum + ' / 5 轮';
        hintEl.textContent = '慢慢吸气，手指别松';
      } else if (breathRoundMs <= 8000) {
        if (lastBreathStage !== 'hold') {
          lastBreathStage = 'hold';
          AudioEngine.playSwitchTick(2400);
        }
        halo.style.transform = 'scale(1.56)';
        halo.style.borderColor = '#C8A458';
        titleEl.textContent = '停住 ' + Math.ceil((8000 - breathRoundMs) / 1000) + 's';
        secEl.textContent = '第 ' + curRoundNum + ' / 5 轮';
        hintEl.textContent = '停 4 秒，听听心跳';
      } else if (breathRoundMs < 14000) {
        if (lastBreathStage !== 'exhale') {
          lastBreathStage = 'exhale';
          AudioEngine.playSwitchTick(1500);
        }
        var pOut = (breathRoundMs - 8000) / 6000;
        halo.style.transform = 'scale(' + (1.56 - 0.56 * pOut).toFixed(3) + ')';
        halo.style.borderColor = '#758E6B';
        titleEl.textContent = '慢呼 ' + Math.ceil((14000 - breathRoundMs) / 1000) + 's';
        secEl.textContent = '第 ' + curRoundNum + ' / 5 轮';
        hintEl.textContent = '慢慢呼气 6 秒，松下肩膀';
      } else {
        breathCompletedRounds += 1;
        breathRoundMs = 0;
        lastBreathStage = '';
        updateBreathDots();
        AudioEngine.playSingingBowl(432 + breathCompletedRounds * 22);

        if (breathCompletedRounds >= 5) {
          stopBreathLoop();
          resetBreathHaloVisual();
          titleEl.textContent = '5 轮完成';
          secEl.textContent = '已经平静';
          hintEl.textContent = '可以继续落锁，也可以退栓';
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
      document.getElementById('breathStatusHint').textContent = '中途松手了，本轮重新来';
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
   * 8. STREAK & MILESTONES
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
      b.textContent = trk.name;
      b.addEventListener('click', function () {
        AudioEngine.playSwitchTick(2900);
        state.detox.activeTrackId = trk.id;
        safeSave(KEYS.DETOX, state.detox);
        renderDetoxView();
      });
      tabsWrap.appendChild(b);
    });

    var trk = getActiveTrack();
    document.getElementById('detoxActiveTitle').textContent = trk.name;
    document.getElementById('detoxActiveWhy').textContent = '“' + trk.why + '”';
    document.getElementById('reclaimedHoursRate').textContent = '日均省下 ' + trk.hoursPerDay + 'h';
    document.getElementById('reclaimedMoneyRate').textContent = '日均省下 ¥' + trk.moneyPerDay;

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

    if (fullDays > (trk.bestDays || 0)) trk.bestDays = fullDays;

    document.getElementById('streakDaysNum').textContent = pad2(fullDays);
    document.getElementById('streakHmsDigits').textContent =
      pad2(Math.floor(remSecInDay / 3600)) + ' : ' +
      pad2(Math.floor((remSecInDay % 3600) / 60)) + ' : ' +
      pad2(remSecInDay % 60);
    document.getElementById('detoxBestStreak').textContent = '最高 ' + Math.max(trk.bestDays || 0, fullDays) + ' 天';

    var rank = '收心起步期';
    if (elapsedHours >= 24 * 30) rank = '稳稳自控期';
    else if (elapsedHours >= 24 * 7) rank = '整块专注期';
    else if (elapsedHours >= 72) rank = '节律回稳期';
    document.getElementById('detoxRankBadge').textContent = rank;

    var masterPct = Math.min(100, (elapsedDaysFloat / 90) * 100);
    document.getElementById('rewireMasterPct').textContent = masterPct.toFixed(2) + '%';
    document.getElementById('rewireMasterFill').style.width = masterPct.toFixed(2) + '%';

    document.getElementById('reclaimedHoursVal').textContent = (elapsedDaysFloat * trk.hoursPerDay).toFixed(2);
    document.getElementById('reclaimedMoneyVal').textContent = (elapsedDaysFloat * trk.moneyPerDay).toFixed(2);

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
            '<span class="ms-title">' + ms.label + '</span>' +
            '<span class="ms-pct">' + (isDone ? '已达成' : pct.toFixed(1) + '%') + '</span>' +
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
          '<strong>' + (entry.type === 'victory' ? '守住 · ' : '复盘 · ') + entry.trackName + '</strong>' +
          '<span>' + entry.timeStr + '</span>' +
        '</div>' +
        '<div>[' + entry.trigger + '] ' + entry.note + '</div>';
      list.appendChild(div);
    });
  }

  /* =========================================================================
   * 9. 60s URGE RELIEF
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
    document.getElementById('sosFlipStreakRemind').textContent =
      '你已在「' + trk.name + '」坚持 ' + Math.floor(elapsedHrs / 24) + ' 天 ' + (elapsedHrs % 24) + ' 小时，别让 5 分钟打乱节奏。';

    rerollMicroCard(false);
    document.getElementById('sosModal').classList.remove('hidden');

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
    document.getElementById('microCardEmoji').textContent = card.tag;
    document.getElementById('microCardTitle').textContent = card.title;
    document.getElementById('microCardDesc').textContent = card.desc;
  }

  /* =========================================================================
   * 10. 28-DAY HEATMAP, LEDGER & PAYWALL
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

    document.getElementById('statTotalFocusHours').textContent = (totalMins28 / 60).toFixed(1) + 'h';
    document.getElementById('statTotalSessions').textContent = String(state.stats.history.length + 22);
    document.getElementById('statImpulsesBlocked').textContent = state.stats.totalImpulsesBlocked + '次';
    document.getElementById('statActiveDaysPct').textContent = Math.round((activeDays / 28) * 100) + '%';

    var wkNames = ['日', '一', '二', '三', '四', '五', '六'];
    var wkHeader = document.getElementById('heatmapWeekdays');
    wkHeader.innerHTML = '';
    for (var w = 0; w < 7; w++) {
      var sp = document.createElement('span');
      sp.textContent = '周' + wkNames[daysArr[w].date.getDay()];
      wkHeader.appendChild(sp);
    }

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
        document.getElementById('heatmapInspector').innerHTML =
          '<strong>' + item.key + '</strong> · 落锁 <strong class="amber-text">' +
          item.rec.minutes + ' 分钟</strong> · ' + item.rec.sessions +
          ' 次 · 忍住手痒 ' + item.rec.impulses + ' 次';
      }
    });

    var histEl = document.getElementById('lockHistoryList');
    histEl.innerHTML = '';
    state.stats.history.forEach(function (h) {
      var row = document.createElement('div');
      row.className = 'history-row';
      row.innerHTML =
        '<div class="h-left">' +
          '<strong>' + h.modeLabel + '（' + h.appsCount + ' 款）</strong>' +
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
      badgeText.textContent = plan === 'hardware_lifetime' ? '实体砖 VIP' : '已开通';
      if (statsLabel) statsLabel.textContent = '已开通 BrickLock 会员方案 ›';
    } else {
      badgeText.textContent = '实体砖';
      if (statsLabel) statsLabel.textContent = '查看实体磁吸砖方案 ›';
    }
  }

  /* =========================================================================
   * 11. EVENT BINDINGS & LIFECYCLE
   * ========================================================================= */
  function bindEvents() {
    document.querySelectorAll('.bottom-nav .nav-item').forEach(function (btn) {
      btn.addEventListener('click', function () {
        switchMainTab(btn.getAttribute('data-tab'));
      });
    });

    document.getElementById('btnSoundToggle').addEventListener('click', function () {
      state.settings.soundEnabled = !state.settings.soundEnabled;
      safeSave(KEYS.SETTINGS, state.settings);
      document.getElementById('iconSoundOn').classList.toggle('hidden', !state.settings.soundEnabled);
      document.getElementById('iconSoundOff').classList.toggle('hidden', state.settings.soundEnabled);
      if (!state.settings.soundEnabled) {
        AudioEngine.stopPinkRain();
        showToast('机械音效已静音');
      } else {
        AudioEngine.playSwitchTick(3000);
        showToast('机械音效已开启');
      }
    });

    document.getElementById('btnHeaderSos').addEventListener('click', openSosModal);
    document.getElementById('btnOpenTokenFromHero').addEventListener('click', function () {
      switchMainTab('viewToken');
    });

    // Day-1 Zero-Pairing 15-min trial button
    document.getElementById('btnTrialLock15m').addEventListener('click', engageTrialLock15m);

    // Edit brass nameplate pledge
    document.getElementById('brassNameplateCard').addEventListener('click', function () {
      var next = window.prompt('改写黄铜铭牌誓言（最多 48 字）', state.settings.userPledge || DEFAULT_PLEDGE);
      if (next && next.trim()) {
        state.settings.userPledge = next.trim().slice(0, 48);
        safeSave(KEYS.SETTINGS, state.settings);
        renderBrickLockState();
        showToast('已刻上新誓言');
      }
    });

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

    document.querySelectorAll('#durationSelector .duration-pill').forEach(function (pill) {
      pill.addEventListener('click', function () {
        AudioEngine.playSwitchTick(3000);
        state.settings.durationMode = pill.getAttribute('data-mode');
        safeSave(KEYS.SETTINGS, state.settings);
        renderDurationSelector();
      });
    });

    document.getElementById('btnEngageLock').addEventListener('click', engageHardcoreLock);
    document.getElementById('btnResumeFromBreather').addEventListener('click', resumeFromBreatherNow);

    document.getElementById('btnCabinRain').addEventListener('click', function () {
      if (!state.settings.soundEnabled) {
        state.settings.soundEnabled = true;
        document.getElementById('iconSoundOn').classList.remove('hidden');
        document.getElementById('iconSoundOff').classList.add('hidden');
      }
      if (AudioEngine.isRainPlaying) AudioEngine.stopPinkRain();
      else AudioEngine.startPinkRain();
    });

    document.getElementById('btnDeflectImpulse').addEventListener('click', function () {
      if (!state.lockSession || !state.lockSession.active) return;
      AudioEngine.playShieldClang();
      state.lockSession.deflectedCount = (state.lockSession.deflectedCount || 0) + 1;
      state.stats.totalImpulsesBlocked += 1;
      document.getElementById('deflectCount').textContent = String(state.lockSession.deflectedCount);
      persistAll();
      showToast('又忍住了一次顺手摸手机');
    });

    document.getElementById('btnOpenUnlockModal').addEventListener('click', openUnlockModal);
    document.getElementById('btnCloseUnlockModal').addEventListener('click', closeUnlockModal);

    // 3s Friction Gate actions
    document.getElementById('btnCancelQuitKeepLock').addEventListener('click', function () {
      AudioEngine.playShieldClang();
      closeUnlockModal();
      showToast('继续守住，铁栓未动');
    });
    document.getElementById('btnStartBreather10m').addEventListener('click', startTenMinBreather);
    document.getElementById('btnPassFriction3s').addEventListener('click', function () {
      if (frictionSecLeft <= 0) revealVerifyBody();
    });

    document.querySelectorAll('.friction-tabs .f-tab').forEach(function (b) {
      b.addEventListener('click', function () {
        switchFrictionTab(b.getAttribute('data-ftab'));
      });
    });

    document.getElementById('btnStartCamera').addEventListener('click', startCameraStream);
    document.getElementById('btnOpticalScan').addEventListener('click', function () {
      var btn = document.getElementById('btnOpticalScan');
      var video = document.getElementById('qrVideo');
      var fb = document.getElementById('pairingFeedback');
      var expected = normalizeCode(state.token.code);

      if (typeof window.BarcodeDetector !== 'function' || !video || video.readyState < 2) {
        AudioEngine.playErrorBuzz();
        fb.className = 'input-feedback crimson-text';
        fb.textContent = '当前浏览器不支持网页二维码解码，请直接在下方输入墙贴口令';
        return;
      }

      btn.disabled = true;
      btn.textContent = '正在核验信物...';
      AudioEngine.playSwitchTick(3400);
      var detector = new window.BarcodeDetector({ formats: ['qr_code'] });
      detector.detect(video).then(function (codes) {
        btn.disabled = false;
        btn.textContent = '对准信物卡 · 点击核验';
        var matched = (codes || []).some(function (c) {
          return normalizeCode(c.rawValue).indexOf(expected) !== -1;
        });
        if (matched) {
          state.token.paired = true;
          safeSave(KEYS.TOKEN, state.token);
          completeUnlock('摄像头扫玄关信物');
        } else {
          AudioEngine.playErrorBuzz();
          fb.className = 'input-feedback crimson-text';
          fb.textContent = '未识别到匹配口令二维码，请对准实体卡片或直接在下方输入口令';
        }
      }).catch(function () {
        btn.disabled = false;
        btn.textContent = '对准信物卡 · 点击核验';
        AudioEngine.playErrorBuzz();
        fb.className = 'input-feedback crimson-text';
        fb.textContent = '未识别到匹配口令二维码，请对准实体卡片或直接在下方输入口令';
      });
    });

    document.getElementById('inputTokenFile').addEventListener('change', function (e) {
      var file = e.target.files && e.target.files[0];
      if (!file) return;
      var fb = document.getElementById('pairingFeedback');
      var expected = normalizeCode(state.token.code);
      if (typeof window.BarcodeDetector !== 'function') {
        AudioEngine.playErrorBuzz();
        fb.className = 'input-feedback crimson-text';
        fb.textContent = '当前浏览器不支持图片二维码解码，请手动输入卡片口令';
        e.target.value = '';
        return;
      }
      fb.className = 'input-feedback';
      fb.textContent = '正在核验信物图片...';
      var img = new Image();
      var url = URL.createObjectURL(file);
      img.onload = function () {
        var detector = new window.BarcodeDetector({ formats: ['qr_code'] });
        detector.detect(img).then(function (codes) {
          URL.revokeObjectURL(url);
          var matched = (codes || []).some(function (c) {
            return normalizeCode(c.rawValue).indexOf(expected) !== -1;
          });
          if (matched) {
            state.token.paired = true;
            safeSave(KEYS.TOKEN, state.token);
            completeUnlock('玄关信物卡核验');
          } else {
            AudioEngine.playErrorBuzz();
            fb.className = 'input-feedback crimson-text';
            fb.textContent = '未能从图片识别出匹配信物二维码，请核对卡片后手动输入口令';
          }
        }).catch(function () {
          URL.revokeObjectURL(url);
          AudioEngine.playErrorBuzz();
          fb.className = 'input-feedback crimson-text';
          fb.textContent = '未能从图片识别出匹配信物二维码，请核对卡片后手动输入口令';
        });
      };
      img.onerror = function () {
        URL.revokeObjectURL(url);
        AudioEngine.playErrorBuzz();
        fb.className = 'input-feedback crimson-text';
        fb.textContent = '图片无效，请选择导出的玄关信物 PNG';
      };
      img.src = url;
      e.target.value = '';
    });

    document.getElementById('btnVerifyPairingCode').addEventListener('click', verifyPairingInput);
    document.getElementById('inputPairingCode').addEventListener('keydown', function (e) {
      if (e.key === 'Enter') verifyPairingInput();
    });

    // 45-Char Oath (Strict Anti-Paste)
    var oathArea = document.getElementById('oathTextarea');
    ['paste', 'drop', 'contextmenu'].forEach(function (evName) {
      oathArea.addEventListener(evName, function (e) {
        e.preventDefault();
        AudioEngine.playErrorBuzz();
        showToast('禁止粘贴，请逐字手打');
      });
    });

    oathArea.addEventListener('compositionstart', function () { isImeComposing = true; });
    oathArea.addEventListener('compositionend', function () {
      isImeComposing = false;
      lastValidOathValue = oathArea.value;
      renderOathBoard(oathArea.value);
    });
    oathArea.addEventListener('input', function (e) {
      if (e.inputType === 'insertFromPaste' || e.inputType === 'insertFromDrop') {
        oathArea.value = lastValidOathValue;
        AudioEngine.playErrorBuzz();
        showToast('已拦截粘贴，请逐字手打');
        renderOathBoard(lastValidOathValue);
        return;
      }
      if (!isImeComposing && oathArea.value.length - lastValidOathValue.length > 9) {
        oathArea.value = lastValidOathValue;
        AudioEngine.playErrorBuzz();
        showToast('禁止批量填入，请逐字手打');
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
        completeUnlock('45 字铭牌手打');
      }
    });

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
      showToast('已平静，继续保持落锁');
    });

    document.getElementById('btnEmergencyBreathUnlock').addEventListener('click', function () {
      if (breathCompletedRounds >= 5) completeUnlock('5 轮呼吸核验');
    });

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
        showToast('落锁期间不能更换口令');
        return;
      }
      AudioEngine.playSwitchTick(3200);
      state.token.code = generatePairingCode();
      state.token.serial = 'SN-2026-' + Math.floor(10000 + Math.random() * 89999);
      state.token.createdAt = Date.now();
      safeSave(KEYS.TOKEN, state.token);
      renderTokenStudio();
      renderBrickLockState();
      showToast('已生成新口令：' + state.token.code);
    });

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
        trackName: trk.name,
        trigger: '手痒急救',
        note: '做了「' + actionTitle + '」，挺过了这一分钟。',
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
      showToast('已记下这次守住，连胜继续');
    });

    var selectedNewEmoji = '视频';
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
      var why = document.getElementById('inputTrackWhy').value.trim() || '把时间留给真正在意的事。';
      var hrs = Math.max(0.1, parseFloat(document.getElementById('inputTrackHours').value) || 1.5);
      var money = Math.max(0, parseFloat(document.getElementById('inputTrackMoney').value) || 20);

      if (!name) {
        AudioEngine.playErrorBuzz();
        showToast('请输入目标名称');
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
      showToast('已建立「' + name + '」');
    });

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
      var note = document.getElementById('inputRelapseNote').value.trim() || '下次高危时段先试锁 15 分钟。';
      var prevDays = Math.floor((Date.now() - trk.startAt) / 86400000);
      if (prevDays > (trk.bestDays || 0)) trk.bestDays = prevDays;
      trk.startAt = Date.now();

      var now = new Date();
      state.detox.logs.unshift({
        type: 'relapse',
        trackName: trk.name,
        trigger: selectedRelapseTrigger,
        note: note,
        timeStr: '今天 ' + pad2(now.getHours()) + ':' + pad2(now.getMinutes())
      });

      safeSave(KEYS.DETOX, state.detox);
      document.getElementById('relapseModal').classList.add('hidden');
      AudioEngine.playSingingBowl(396);
      renderDetoxView();
      showToast('复盘已存，从 00:00:00 重新计时');
    });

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
        if (selectedPlan === 'hardware_lifetime') cta.textContent = '锁定 ¥199 实体磁吸砖 + 终身会员';
        else if (selectedPlan === 'pro_annual') cta.textContent = '开启 7 天试用（随后 ¥98/年）';
        else cta.textContent = '开通月度冲刺（¥18/月）';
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
      showToast('已开通 BrickLock 会员方案');
    });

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
      appName: 'BrickLock 专注保险柜',
      accent: '#a6843a',
      showFloatingPill: false,
      quizSteps: [
        {
          kicker: 'STEP 1 / 3',
          title: '最近最常让你停不下来的是什么？',
          sub: '选一个最想先管住的场景',
          options: [
            '睡前说看 5 分钟，结果滑到凌晨两点',
            '白天工作每几分钟顺手点开手机',
            '一遇到难办的事就想逃进短视频里'
          ]
        },
        {
          kicker: 'STEP 2 / 3',
          title: '为什么系统自带的限额锁不住？',
          sub: '提醒按钮就在屏幕里，顺手就关掉了',
          options: [
            '弹窗底下有「再看 15 分钟」，一秒就点掉',
            '手机就在枕边桌边，伸手就够得到',
            '手痒那几十秒没人拦一下'
          ]
        },
        {
          kicker: 'STEP 3 / 3',
          title: '先从哪种方式开始？',
          sub: '不必第一天就配齐卡片，先体验一次清静',
          options: [
            '现在就试锁 15 分钟',
            '把口令卡打印贴在玄关门后',
            '每晚 23:00 合上门栓到明早 7 点'
          ]
        }
      ],
      planA: {
        title: '开启 BrickLock 7 天试用',
        priceDesc: '7 天内免费体验，之后 ¥98/年（每天约 ¥0.26）',
        cta: '开始 7 天试用 ›'
      },
      planB: {
        title: '终身买断版（零月费）',
        priceDesc: '¥58 一次买断，永久使用多点位玄关信物卡',
        cta: '¥58 一次买断 ›'
      },
      onProActivated: function (variant) {
        state.settings.proPlan = variant === 'B' ? 'hardware_lifetime' : 'pro_annual';
        safeSave(KEYS.SETTINGS, state.settings);
        AudioEngine.playMechanicalUnlock();
        document.getElementById('paywallModal').classList.add('hidden');
        updateProStatusUI();
        showToast('已开通 BrickLock 会员');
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
