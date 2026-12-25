/**
 * 榫卯打螺丝 Screw & Mortise Jam - Hybrid-Casual 混合休闲完全体主控 (game.js)
 * 核心能力：
 * 1. MatrixSDK 增长漏斗大盘接入（app_open / game_start / Lv.1 aha_moment / ad_watched）
 * 2. 「🏯 鲁班古建营造司」6阶矢量分层动态古建筑全景养成 + 永久局内增益闭环
 * 3. 「🏆 大师闯关云排行榜」自定义匠师昵称 + 全服实时同步 + 离线模拟榜优雅降级
 * 4. 多层刚体单摆拆螺丝物理 + WebAudio 零外链合成音效 + 3秒趣味激励视频播放器
 */
(function (global) {
  'use strict';

  var Physics = global.LubanPhysics;
  var Levels = global.LubanLevels;
  var I18n = global.LubanI18n;

  function tr(key, vars) {
    return I18n && typeof I18n.t === 'function' ? I18n.t(key, vars) : key;
  }

  function colorLabel(colorId) {
    if (I18n && typeof I18n.getColorName === 'function') {
      return I18n.getColorName(colorId);
    }
    return Levels.SCREW_COLORS[colorId % Levels.SCREW_COLORS.length].name;
  }

  function getLocalizedStage(stageNum) {
    var base = COURTYARD_STAGES[Math.max(0, Math.min(COURTYARD_STAGES.length - 1, (stageNum || 1) - 1))];
    if (I18n && typeof I18n.getCourtyardStage === 'function') {
      var loc = I18n.getCourtyardStage(stageNum);
      if (loc) {
        return {
          stage: base.stage,
          woodCost: base.woodCost,
          bpCost: base.bpCost,
          shortName: loc.shortName,
          name: loc.name,
          buffText: loc.buffText,
          summaryTag: loc.summaryTag
        };
      }
    }
    return base;
  }

  var LOGICAL_W = 390;
  var LOGICAL_H = 608;

  // LocalStorage 键名统一使用 im9_04_ 前缀
  var STORAGE_KEYS = {
    UNLOCKED: 'im9_04_unlocked_level',
    CURRENT: 'im9_04_current_level',
    CLEARED: 'im9_04_cleared_map',
    SOUND: 'im9_04_sound_enabled',
    META: 'im9_04_meta_courtyard_v2'
  };

  // 「🏯 鲁班古建营造司」6 大修缮阶段与永久局内被动增益配置
  var COURTYARD_STAGES = [
    {
      stage: 1,
      shortName: '须弥座',
      name: '1. 青石须弥座地基',
      woodCost: 18,
      bpCost: 1,
      buffText: '永久增益：每关开局额外奖励赏银 +30 🪙',
      summaryTag: '开局+30赏银'
    },
    {
      stage: 2,
      shortName: '楠木柱',
      name: '2. 楠木金柱立架',
      woodCost: 42,
      bpCost: 2,
      buffText: '永久增益：连消封箱得分加成 +30% 🔥',
      summaryTag: '连击得分+30%'
    },
    {
      stage: 3,
      shortName: '重昂拱',
      name: '3. 七踩重昂斗拱',
      woodCost: 75,
      bpCost: 3,
      buffText: '永久增益：每日免费鲁班神锤次数 +1 🔨',
      summaryTag: '每日神锤×1'
    },
    {
      stage: 4,
      shortName: '歇山檐',
      name: '4. 琉璃歇山飞檐',
      woodCost: 115,
      bpCost: 5,
      buffText: '永久增益：拆钉与通关金丝楠木掉落 +40% 🪵',
      summaryTag: '楠木产量+40%'
    },
    {
      stage: 5,
      shortName: '鎏金匾',
      name: '5. 御笔鎏金牌匾',
      woodCost: 165,
      bpCost: 7,
      buffText: '永久增益：每日免费神锤升至 2 次 & 连击得分 +65% 🏮',
      summaryTag: '每日神锤×2'
    },
    {
      stage: 6,
      shortName: '锦鲤池',
      name: '6. 锦鲤荷花泮池',
      woodCost: 230,
      bpCost: 10,
      buffText: '宗师赐福：每关开局自带 6 备用孔 + 额外赏银 +60 👑',
      summaryTag: '开局自带6孔'
    }
  ];

  // 离线与冷启动兜底的国风匠师排行榜基线名录（与真实云端玩家按最高关数实时混排）
  var NPC_MASTERS = [
    { entry_key: 'npc_luban_01', display_name: '公输班嫡传·墨衡', score: 48, pavilionStage: 6, isNpc: true },
    { entry_key: 'npc_luban_02', display_name: '紫禁大木作·沈千秋', score: 41, pavilionStage: 5, isNpc: true },
    { entry_key: 'npc_luban_03', display_name: '江南巧匠·苏星河', score: 34, pavilionStage: 5, isNpc: true },
    { entry_key: 'npc_luban_04', display_name: '徽州榫卯王·老周', score: 26, pavilionStage: 4, isNpc: true },
    { entry_key: 'npc_luban_05', display_name: '应县木塔守艺人', score: 19, pavilionStage: 3, isNpc: true },
    { entry_key: 'npc_luban_06', display_name: '楠木司营造令·陆羽', score: 12, pavilionStage: 2, isNpc: true },
    { entry_key: 'npc_luban_07', display_name: '东华门小木匠', score: 6, pavilionStage: 1, isNpc: true },
    { entry_key: 'npc_luban_08', display_name: '初出茅庐·阿木', score: 2, pavilionStage: 0, isNpc: true }
  ];

  function safeGetStorage(key, fallback) {
    try {
      var v = global.localStorage.getItem(key);
      return v !== null ? v : fallback;
    } catch (e) {
      return fallback;
    }
  }

  function safeSetStorage(key, val) {
    try {
      global.localStorage.setItem(key, String(val));
    } catch (e) {
      // file:// 隐私模式安全降级
    }
  }

  function getTodayKey() {
    var d = new Date();
    var m = String(d.getMonth() + 1).padStart(2, '0');
    var day = String(d.getDate()).padStart(2, '0');
    return d.getFullYear() + '-' + m + '-' + day;
  }

  function sdkTrack(eventName, metaObj) {
    if (global.MatrixSDK && typeof global.MatrixSDK.track === 'function') {
      try {
        global.MatrixSDK.track(eventName, metaObj || {});
      } catch (e) {}
    }
  }

  function nativeVibrate(style) {
    if (global.LubanAndroidBridge && typeof global.LubanAndroidBridge.vibrate === 'function') {
      try {
        global.LubanAndroidBridge.vibrate(style || 'light');
      } catch (e) {}
    }
  }

  // ============================================================================
  // WebAudio API 纯程序化合成音效引擎（零外部音频文件）
  // ============================================================================
  function createSoundEngine() {
    var ctx = null;
    var enabled = safeGetStorage(STORAGE_KEYS.SOUND, '1') !== '0';
    var noiseBuffer = null;
    var dryBus = null;
    var wetBus = null;

    function jitterPitch(f) {
      return f * (0.96 + Math.random() * 0.08);
    }

    function jitterGain(g) {
      return g * (0.84 + Math.random() * 0.34);
    }

    function ensureCtx() {
      if (!enabled) return null;
      if (!ctx) {
        var AudioCtx = global.AudioContext || global.webkitAudioContext;
        if (!AudioCtx) return null;
        ctx = new AudioCtx();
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
      // <800B procedural 25ms wooden cabinet resonator impulse (~9% wet send)
      if (ctx && !dryBus && typeof ctx.createGain === 'function') {
        try {
          dryBus = ctx.createGain();
          dryBus.gain.value = 1.0;
          dryBus.connect(ctx.destination);
          if (typeof ctx.createConvolver === 'function') {
            var csr = ctx.sampleRate || 44100;
            var irLen = Math.floor(csr * 0.025);
            var ir = ctx.createBuffer(1, irLen, csr);
            var idata = ir.getChannelData(0);
            for (var j = 0; j < irLen; j++) {
              var env = Math.exp((-j / irLen) * 5.2);
              var t = j / csr;
              idata[j] = env * (
                0.42 * Math.sin(2 * Math.PI * 380 * t) +
                0.30 * Math.sin(2 * Math.PI * 920 * t) +
                0.16 * Math.sin(2 * Math.PI * 1680 * t) +
                0.12 * (Math.random() * 2 - 1)
              );
            }
            var conv = ctx.createConvolver();
            conv.buffer = ir;
            wetBus = ctx.createGain();
            wetBus.gain.value = 0.09;
            conv.connect(wetBus);
            wetBus.connect(ctx.destination);
            dryBus.connect(conv);
          }
        } catch (e) {
          dryBus = null;
        }
      }
      return ctx;
    }

    function playTone(freqStart, freqEnd, duration, type, gainPeak, delaySec) {
      var ac = ensureCtx();
      if (!ac) return;
      var t0 = ac.currentTime + (delaySec || 0);
      var osc = ac.createOscillator();
      var gain = ac.createGain();
      var jf0 = jitterPitch(freqStart);
      var jf1 = freqEnd ? jitterPitch(freqEnd) : jf0;
      osc.type = type || 'sine';
      osc.frequency.setValueAtTime(jf0, t0);
      if (freqEnd && freqEnd !== freqStart) {
        osc.frequency.exponentialRampToValueAtTime(Math.max(20, jf1), t0 + duration);
      }
      gain.gain.setValueAtTime(0.0001, t0);
      gain.gain.linearRampToValueAtTime(jitterGain(gainPeak || 0.14), t0 + Math.min(0.012, duration * 0.25));
      gain.gain.exponentialRampToValueAtTime(0.0001, t0 + duration);
      osc.connect(gain);
      gain.connect(dryBus || ac.destination);
      osc.start(t0);
      osc.stop(t0 + duration + 0.01);
    }

    function playNoiseBurst(filterFreq, q, duration, gainPeak, delaySec) {
      var ac = ensureCtx();
      if (!ac || !noiseBuffer) return;
      var t0 = ac.currentTime + (delaySec || 0);
      var src = ac.createBufferSource();
      src.buffer = noiseBuffer;
      var filter = ac.createBiquadFilter();
      filter.type = 'bandpass';
      filter.frequency.setValueAtTime(jitterPitch(filterFreq), t0);
      filter.Q.setValueAtTime(q || 3, t0);
      var gain = ac.createGain();
      gain.gain.setValueAtTime(jitterGain(gainPeak || 0.12), t0);
      gain.gain.exponentialRampToValueAtTime(0.0001, t0 + duration);
      src.connect(filter);
      filter.connect(gain);
      gain.connect(dryBus || ac.destination);
      src.start(t0);
      src.stop(t0 + duration + 0.01);
    }

    return {
      isEnabled: function () {
        return enabled;
      },
      toggle: function () {
        enabled = !enabled;
        safeSetStorage(STORAGE_KEYS.SOUND, enabled ? '1' : '0');
        if (enabled) {
          ensureCtx();
          playTone(660, 880, 0.09, 'triangle', 0.12, 0);
        }
        return enabled;
      },
      unlock: function () {
        ensureCtx();
      },
      playUnscrew: function () {
        playNoiseBurst(920, 7.5, 0.022, 0.09, 0);
        playNoiseBurst(2800, 6.0, 0.026, 0.09, 0.028);
        playTone(860, 1180, 0.055, 'triangle', 0.09, 0);
        playTone(1320, 1720, 0.08, 'sine', 0.10, 0.036);
      },
      playMortiseSlide: function () {
        playNoiseBurst(900, 8.0, 0.05, 0.12, 0);
        playNoiseBurst(1700, 10.0, 0.036, 0.08, 0.024);
        playTone(180, 96, 0.075, 'triangle', 0.14, 0);
        playTone(520, 690, 0.068, 'sine', 0.10, 0.048);
      },
      playBlocked: function () {
        playNoiseBurst(900, 8.0, 0.028, 0.14, 0);
        playNoiseBurst(1700, 10.0, 0.024, 0.10, 0.008);
        playTone(180, 90, 0.08, 'triangle', 0.18, 0);
        playTone(145, 78, 0.06, 'triangle', 0.12, 0.055);
      },
      playSwingStart: function () {
        playNoiseBurst(740, 6.5, 0.045, 0.06, 0.01);
        playTone(290, 210, 0.11, 'sine', 0.06, 0.02);
      },
      playBoardDrop: function (layer) {
        var base = 175 + (layer % 3) * 14;
        playTone(base, 86, 0.16, 'triangle', 0.22, 0);
        playNoiseBurst(900, 8.0, 0.07, 0.15, 0);
        playNoiseBurst(1700, 10.0, 0.045, 0.10, 0.014);
      },
      playPlateCollide: function (impulse) {
        var strength = Math.min(1, Math.max(0.25, (impulse || 2) / 8));
        playTone(180, 92, 0.085, 'triangle', 0.14 * strength, 0);
        playNoiseBurst(900, 8.0, 0.032, 0.11 * strength, 0);
        playNoiseBurst(1700, 10.0, 0.022, 0.07 * strength, 0.008);
      },
      playBufferLand: function (slotIndex) {
        var f = 410 + slotIndex * 52;
        playTone(f, f * 0.92, 0.08, 'triangle', 0.11, 0);
      },
      playScrewInBox: function (fillCount) {
        var notes = [587.33, 739.99, 880.0];
        var f = notes[Math.min(2, Math.max(0, fillCount - 1))];
        playTone(f, f * 1.02, 0.12, 'sine', 0.14, 0);
        playTone(f * 2, f * 2, 0.08, 'triangle', 0.05, 0.01);
      },
      playBoxSeal: function (combo) {
        var mul = Math.pow(1.06, Math.min(5, (combo || 1) - 1));
        playTone(659.25 * mul, 659.25 * mul, 0.12, 'sine', 0.16, 0);
        playTone(830.61 * mul, 830.61 * mul, 0.13, 'sine', 0.16, 0.075);
        playTone(1046.5 * mul, 1318.5 * mul, 0.24, 'triangle', 0.18, 0.15);
      },
      playSlotFullAlarm: function () {
        playTone(466.16, 440, 0.14, 'sawtooth', 0.11, 0);
        playTone(349.23, 311.13, 0.24, 'sawtooth', 0.13, 0.15);
        playTone(233.08, 196.0, 0.28, 'triangle', 0.16, 0.15);
      },
      playHammerSmash: function () {
        playTone(135, 36, 0.28, 'sawtooth', 0.24, 0);
        playNoiseBurst(950, 1.4, 0.22, 0.26, 0);
        playNoiseBurst(2200, 2.2, 0.16, 0.18, 0.04);
      },
      playPropGrant: function () {
        playTone(523.25, 659.25, 0.1, 'triangle', 0.14, 0);
        playTone(783.99, 1046.5, 0.2, 'sine', 0.16, 0.09);
      },
      // 古建落成编钟金石雅乐声
      playBuildUpgrade: function () {
        var pentatonic = [523.25, 587.33, 659.25, 783.99, 1046.5];
        for (var i = 0; i < pentatonic.length; i++) {
          playTone(pentatonic[i], pentatonic[i] * 1.005, 0.36, 'sine', 0.17, i * 0.085);
          playTone(pentatonic[i] * 2, pentatonic[i] * 2, 0.18, 'triangle', 0.06, i * 0.085);
        }
      },
      playVictory: function () {
        var seq = [523.25, 587.33, 659.25, 783.99, 880.0, 1046.5];
        for (var i = 0; i < seq.length; i++) {
          playTone(seq[i], seq[i], i === seq.length - 1 ? 0.38 : 0.13, 'triangle', 0.16, i * 0.075);
        }
      }
    };
  }

  // ============================================================================
  // 「🏯 鲁班古建营造司」6阶中式古建筑分层矢量绘制引擎
  // ============================================================================
  function renderChinesePavilionPanorama(c, w, h, builtStage, animTime, previewStage, particles) {
    c.clearRect(0, 0, w, h);

    // 0. 暮色鎏金天幕与远黛青山背景
    var sky = c.createLinearGradient(0, 0, 0, h);
    sky.addColorStop(0, '#161124');
    sky.addColorStop(0.48, '#331c24');
    sky.addColorStop(0.82, '#5a2f1b');
    sky.addColorStop(1, '#261710');
    c.fillStyle = sky;
    c.fillRect(0, 0, w, h);

    // 满月金轮光晕
    var moonGlow = c.createRadialGradient(w * 0.5, 68, 8, w * 0.5, 68, 92);
    moonGlow.addColorStop(0, 'rgba(254, 240, 138, 0.36)');
    moonGlow.addColorStop(0.5, 'rgba(245, 158, 11, 0.12)');
    moonGlow.addColorStop(1, 'rgba(245, 158, 11, 0)');
    c.fillStyle = moonGlow;
    c.fillRect(0, 0, w, h);

    c.beginPath();
    c.arc(w * 0.78, 36, 13, 0, Math.PI * 2);
    c.fillStyle = 'rgba(254, 249, 195, 0.85)';
    c.fill();

    // 飘动祥云
    var cloudShift = Math.sin(animTime * 0.45) * 8;
    c.fillStyle = 'rgba(253, 224, 171, 0.11)';
    c.beginPath();
    c.arc(64 + cloudShift, 38, 18, 0, Math.PI * 2);
    c.arc(82 + cloudShift, 35, 14, 0, Math.PI * 2);
    c.arc(242 - cloudShift, 48, 16, 0, Math.PI * 2);
    c.fill();

    // 远山青黛两叠
    c.beginPath();
    c.moveTo(0, 138);
    c.quadraticCurveTo(58, 96, 122, 126);
    c.quadraticCurveTo(192, 88, 258, 122);
    c.quadraticCurveTo(295, 102, w, 128);
    c.lineTo(w, h);
    c.lineTo(0, h);
    c.closePath();
    c.fillStyle = 'rgba(30, 27, 46, 0.65)';
    c.fill();

    // 庭院石坪地平线
    c.fillStyle = '#241811';
    c.fillRect(0, 138, w, h - 138);

    var cx = w * 0.5;

    // 辅助：判断某阶是否已落成，若未落成则绘制鲁班蓝图虚线框
    function withStageStyle(stageNum, drawBuiltFn, drawBlueprintFn) {
      if (builtStage >= stageNum) {
        c.save();
        drawBuiltFn();
        c.restore();
      } else if (drawBlueprintFn) {
        c.save();
        var isTarget = previewStage === stageNum;
        var pulse = isTarget ? 0.42 + 0.25 * Math.sin(animTime * 4.2) : 0.17;
        c.strokeStyle = isTarget ? 'rgba(253, 224, 71, ' + pulse + ')' : 'rgba(186, 230, 253, 0.18)';
        c.fillStyle = isTarget ? 'rgba(251, 191, 36, 0.07)' : 'rgba(56, 189, 248, 0.03)';
        c.lineWidth = isTarget ? 1.4 : 1;
        c.setLineDash([3, 3]);
        drawBlueprintFn();
        c.restore();
      }
    }

    // ------------------------------------------------------------------------
    // 第 1 阶：青石须弥座地基 (y = 122..148)
    // ------------------------------------------------------------------------
    withStageStyle(
      1,
      function () {
        // 下层青石台基
        c.fillStyle = '#475569';
        c.strokeStyle = '#94a3b8';
        c.lineWidth = 1.2;
        c.fillRect(cx - 106, 132, 212, 14);
        c.strokeRect(cx - 106, 132, 212, 14);

        // 束腰仰覆莲须弥座上层
        c.fillStyle = '#64748b';
        c.fillRect(cx - 96, 123, 192, 10);
        c.strokeStyle = '#cbd5e1';
        c.strokeRect(cx - 96, 123, 192, 10);

        // 汉白玉望柱栏板
        c.fillStyle = '#e2e8f0';
        for (var bx = -90; bx <= 90; bx += 30) {
          if (Math.abs(bx) < 20) continue;
          c.fillRect(cx + bx - 2, 116, 4, 8);
        }
        c.fillRect(cx - 90, 118, 64, 2.5);
        c.fillRect(cx + 26, 118, 64, 2.5);

        // 中央丹陛御路踏跺台阶
        c.fillStyle = '#94a3b8';
        c.beginPath();
        c.moveTo(cx - 22, 123);
        c.lineTo(cx + 22, 123);
        c.lineTo(cx + 28, 147);
        c.lineTo(cx - 28, 147);
        c.closePath();
        c.fill();
        c.strokeStyle = '#f1f5f9';
        c.lineWidth = 1;
        c.stroke();
        for (var st = 0; st < 4; st++) {
          var sy = 127 + st * 5;
          c.beginPath();
          c.moveTo(cx - 22 - st, sy);
          c.lineTo(cx + 22 + st, sy);
          c.stroke();
        }
      },
      function () {
        c.strokeRect(cx - 104, 123, 208, 23);
      }
    );

    // ------------------------------------------------------------------------
    // 第 2 阶：楠木金柱立架 (y = 78..123)
    // ------------------------------------------------------------------------
    withStageStyle(
      2,
      function () {
        // 殿内暖黄宫灯光影底衬
        var hallGlow = c.createLinearGradient(cx, 80, cx, 123);
        hallGlow.addColorStop(0, '#7c2d12');
        hallGlow.addColorStop(1, '#451a03');
        c.fillStyle = hallGlow;
        c.fillRect(cx - 78, 80, 156, 43);

        // 朱红棂星隔扇门窗（中央三间透暖光）
        for (var bay = -1; bay <= 1; bay++) {
          var bx = cx + bay * 38;
          c.fillStyle = 'rgba(254, 240, 138, 0.28)';
          c.fillRect(bx - 12, 86, 24, 35);
          c.strokeStyle = '#b91c1c';
          c.lineWidth = 1.3;
          c.strokeRect(bx - 12, 86, 24, 35);
          c.beginPath();
          c.moveTo(bx, 86);
          c.lineTo(bx, 121);
          c.moveTo(bx - 12, 102);
          c.lineTo(bx + 12, 102);
          c.stroke();
        }

        // 旋子彩画额枋横梁
        c.fillStyle = '#0f766e';
        c.fillRect(cx - 84, 78, 168, 7);
        c.strokeStyle = '#fbbf24';
        c.lineWidth = 1;
        c.strokeRect(cx - 84, 78, 168, 7);

        // 6 根金丝楠木立柱 + 黄铜覆盆柱础
        var colXs = [-80, -48, -18, 18, 48, 80];
        for (var i = 0; i < colXs.length; i++) {
          var px = cx + colXs[i];
          var pGrad = c.createLinearGradient(px - 4, 78, px + 4, 78);
          pGrad.addColorStop(0, '#9a3412');
          pGrad.addColorStop(0.45, '#f59e0b');
          pGrad.addColorStop(1, '#7c2d12');
          c.fillStyle = pGrad;
          c.fillRect(px - 3.8, 78, 7.6, 45);
          // 柱础
          c.fillStyle = '#fde68a';
          c.fillRect(px - 5.2, 120.5, 10.4, 3);
        }
      },
      function () {
        c.strokeRect(cx - 82, 78, 164, 45);
      }
    );

    // ------------------------------------------------------------------------
    // 第 3 阶：七踩重昂斗拱 (y = 65..78)
    // ------------------------------------------------------------------------
    withStageStyle(
      3,
      function () {
        // 平板枋与挑檐桁
        c.fillStyle = '#92400e';
        c.fillRect(cx - 94, 67, 188, 11);
        c.strokeStyle = '#f59e0b';
        c.lineWidth = 1;
        c.strokeRect(cx - 94, 67, 188, 11);

        // 7 朵攒尖交错七踩斗拱（坐斗 + 翘昂三叠）
        for (var dx = -78; dx <= 78; dx += 26) {
          var gx = cx + dx;
          c.fillStyle = '#b45309';
          c.fillRect(gx - 5, 73, 10, 5);
          c.fillStyle = '#fbbf24';
          c.fillRect(gx - 8, 69.5, 16, 3.5);
          c.fillStyle = '#dc2626';
          c.fillRect(gx - 10.5, 66, 21, 3.5);
        }
      },
      function () {
        c.strokeRect(cx - 94, 66, 188, 12);
      }
    );

    // ------------------------------------------------------------------------
    // 第 4 阶：琉璃歇山飞檐 (y = 22..68)
    // ------------------------------------------------------------------------
    withStageStyle(
      4,
      function () {
        // 下檐飞翼（重檐歇山腰檐）
        c.beginPath();
        c.moveTo(cx - 88, 55);
        c.lineTo(cx + 88, 55);
        c.quadraticCurveTo(cx + 108, 66, cx + 124, 61);
        c.lineTo(cx + 112, 68);
        c.lineTo(cx - 112, 68);
        c.lineTo(cx - 124, 61);
        c.quadraticCurveTo(cx - 108, 66, cx - 88, 55);
        c.closePath();
        var lowRoof = c.createLinearGradient(cx, 54, cx, 69);
        lowRoof.addColorStop(0, '#f59e0b');
        lowRoof.addColorStop(1, '#b45309');
        c.fillStyle = lowRoof;
        c.fill();
        c.strokeStyle = '#fef08a';
        c.lineWidth = 1.2;
        c.stroke();

        // 上檐重檐歇山主屋面（反宇飞檐翘角）
        c.beginPath();
        c.moveTo(cx - 48, 28);
        c.lineTo(cx + 48, 28);
        c.quadraticCurveTo(cx + 78, 48, cx + 106, 44);
        c.lineTo(cx + 95, 53);
        c.lineTo(cx - 95, 53);
        c.lineTo(cx - 106, 44);
        c.quadraticCurveTo(cx - 78, 48, cx - 48, 28);
        c.closePath();
        var topRoof = c.createLinearGradient(cx, 26, cx, 54);
        topRoof.addColorStop(0, '#fde047');
        topRoof.addColorStop(0.55, '#d97706');
        topRoof.addColorStop(1, '#92400e');
        c.fillStyle = topRoof;
        c.fill();
        c.strokeStyle = '#fef9c3';
        c.lineWidth = 1.4;
        c.stroke();

        // 琉璃瓦垄纵向肌理线
        c.strokeStyle = 'rgba(120, 53, 15, 0.42)';
        c.lineWidth = 1;
        for (var r = -76; r <= 76; r += 12) {
          c.beginPath();
          c.moveTo(cx + r * 0.58, 29);
          c.lineTo(cx + r, 52);
          c.stroke();
        }

        // 正脊吻兽（鸱吻）与中央鎏金火焰宝珠
        c.fillStyle = '#fef08a';
        c.fillRect(cx - 50, 25, 100, 3.5);
        c.beginPath();
        c.arc(cx - 50, 24, 4, 0, Math.PI * 2);
        c.arc(cx + 50, 24, 4, 0, Math.PI * 2);
        c.fill();

        c.beginPath();
        c.arc(cx, 20, 4.5, 0, Math.PI * 2);
        c.fillStyle = '#fde047';
        c.fill();
        c.strokeStyle = '#fff';
        c.lineWidth = 1;
        c.stroke();
      },
      function () {
        c.beginPath();
        c.moveTo(cx - 48, 28);
        c.lineTo(cx + 48, 28);
        c.lineTo(cx + 116, 66);
        c.lineTo(cx - 116, 66);
        c.closePath();
        c.fill();
        c.stroke();
      }
    );

    // ------------------------------------------------------------------------
    // 第 5 阶：御笔鎏金牌匾「天工开物」与摇曳红宫灯
    // ------------------------------------------------------------------------
    withStageStyle(
      5,
      function () {
        // 玄黑描金御笔牌匾
        c.fillStyle = '#1c1917';
        c.fillRect(cx - 28, 52, 56, 15);
        c.strokeStyle = '#facc15';
        c.lineWidth = 1.6;
        c.strokeRect(cx - 28, 52, 56, 15);

        c.fillStyle = '#fde047';
        c.font = 'bold 9.5px sans-serif';
        c.textAlign = 'center';
        c.fillText(tr('plaque_text'), cx, 62.5);

        // 檐下 4 盏随风微摆的皇家朱红宫灯
        var lanternXs = [-98, -58, 58, 98];
        var swing = Math.sin(animTime * 2.5) * 2.2;
        for (var li = 0; li < lanternXs.length; li++) {
          var lx = cx + lanternXs[li];
          var ly = Math.abs(lanternXs[li]) > 70 ? 68 : 69;
          c.strokeStyle = '#fde047';
          c.lineWidth = 1;
          c.beginPath();
          c.moveTo(lx, ly);
          c.lineTo(lx + swing, ly + 7);
          c.stroke();

          // 宫灯柔和光晕
          c.beginPath();
          c.arc(lx + swing, ly + 11, 8, 0, Math.PI * 2);
          c.fillStyle = 'rgba(251, 146, 60, 0.28)';
          c.fill();

          // 灯笼主体
          c.beginPath();
          c.arc(lx + swing, ly + 11, 4.4, 0, Math.PI * 2);
          c.fillStyle = '#ef4444';
          c.fill();
          c.strokeStyle = '#fde047';
          c.lineWidth = 0.9;
          c.stroke();

          // 流苏穗子
          c.beginPath();
          c.moveTo(lx + swing, ly + 15.5);
          c.lineTo(lx + swing * 1.25, ly + 20.5);
          c.stroke();
        }
      },
      function () {
        c.strokeRect(cx - 28, 52, 56, 15);
      }
    );

    // ------------------------------------------------------------------------
    // 第 6 阶：锦鲤荷花泮池 (y = 146..180)
    // ------------------------------------------------------------------------
    withStageStyle(
      6,
      function () {
        // 半月形翡翠碧水池面
        c.save();
        c.beginPath();
        c.ellipse(cx, 163, 128, 16.5, 0, 0, Math.PI * 2);
        var pondGrad = c.createRadialGradient(cx, 160, 12, cx, 164, 128);
        pondGrad.addColorStop(0, '#0d9488');
        pondGrad.addColorStop(0.7, '#115e59');
        pondGrad.addColorStop(1, '#134e4a');
        c.fillStyle = pondGrad;
        c.fill();
        c.strokeStyle = '#cbd5e1';
        c.lineWidth = 2;
        c.stroke();
        c.clip();

        // 动态水波涟漪
        var rippleR = 10 + ((animTime * 14) % 28);
        var rippleAlpha = Math.max(0, 0.42 - rippleR / 70);
        c.strokeStyle = 'rgba(204, 251, 241, ' + rippleAlpha.toFixed(2) + ')';
        c.lineWidth = 1;
        c.beginPath();
        c.ellipse(cx - 34, 163, rippleR, rippleR * 0.34, 0, 0, Math.PI * 2);
        c.stroke();

        // 3 尾游动红金锦鲤
        for (var k = 0; k < 3; k++) {
          var phase = animTime * (0.9 + k * 0.22) + k * 2.1;
          var kx = cx + Math.cos(phase) * (58 - k * 11);
          var ky = 163 + Math.sin(phase * 1.4) * 6.5;
          var vx = -Math.sin(phase);
          var vy = Math.cos(phase * 1.4) * 0.2;
          var dirAng = Math.atan2(vy, vx);

          c.save();
          c.translate(kx, ky);
          c.rotate(dirAng);
          c.fillStyle = k === 1 ? '#fbbf24' : '#fb7185';
          c.beginPath();
          c.ellipse(0, 0, 6.2, 2.5, 0, 0, Math.PI * 2);
          c.fill();
          // 摆动鱼尾
          var tailWag = Math.sin(animTime * 11 + k) * 2.2;
          c.beginPath();
          c.moveTo(-5.5, 0);
          c.lineTo(-10, -2.8 + tailWag);
          c.lineTo(-10, 2.8 + tailWag);
          c.closePath();
          c.fillStyle = '#fef08a';
          c.fill();
          c.restore();
        }

        // 翠绿荷叶与粉白荷花
        var pads = [
          { x: cx - 86, y: 162, r: 9, flower: true },
          { x: cx - 68, y: 168, r: 7, flower: false },
          { x: cx + 74, y: 160, r: 9.5, flower: true },
          { x: cx + 92, y: 167, r: 7.5, flower: false }
        ];
        for (var pi = 0; pi < pads.length; pi++) {
          var pd = pads[pi];
          c.beginPath();
          c.ellipse(pd.x, pd.y, pd.r, pd.r * 0.52, 0, 0.2, Math.PI * 1.92);
          c.fillStyle = '#10b981';
          c.fill();
          if (pd.flower) {
            c.beginPath();
            c.arc(pd.x, pd.y - 3, 3.6, 0, Math.PI * 2);
            c.fillStyle = '#f472b6';
            c.fill();
            c.beginPath();
            c.arc(pd.x, pd.y - 3.5, 1.8, 0, Math.PI * 2);
            c.fillStyle = '#fdf2f8';
            c.fill();
          }
        }
        c.restore();
      },
      function () {
        c.beginPath();
        c.ellipse(cx, 163, 124, 15, 0, 0, Math.PI * 2);
        c.stroke();
      }
    );

    // 落成金辉萤火粒子与升级礼花
    var fireflyCount = 4 + builtStage * 3;
    for (var fi = 0; fi < fireflyCount; fi++) {
      var fx = ((fi * 67 + animTime * (12 + (fi % 4) * 5)) % (w - 24)) + 12;
      var fy = 26 + ((fi * 43) % 128) + Math.sin(animTime * 2 + fi) * 5;
      var fa = 0.25 + 0.35 * Math.abs(Math.sin(animTime * 2.2 + fi));
      c.beginPath();
      c.arc(fx, fy, 1.5, 0, Math.PI * 2);
      c.fillStyle = 'rgba(254, 240, 138, ' + fa.toFixed(2) + ')';
      c.fill();
    }

    if (particles && particles.length) {
      for (var m = 0; m < particles.length; m++) {
        var cp = particles[m];
        c.save();
        c.globalAlpha = Math.max(0, cp.life / cp.maxLife);
        c.beginPath();
        c.arc(cp.x, cp.y, cp.r, 0, Math.PI * 2);
        c.fillStyle = cp.color;
        c.fill();
        c.restore();
      }
    }
  }

  // ============================================================================
  // 趣味模拟激励视频文案池
  // ============================================================================
  var FAKE_ADS = [
    {
      emoji: '🔨🪵🔩',
      headline: '《鲁班大师速成班》',
      slogan: '开局一把小木锤，千年榫卯全靠敲！连闯 99 关停不下来！'
    },
    {
      emoji: '🏯✨👑',
      headline: '《营造天工录》',
      slogan: '攒齐金丝楠木与秘传图纸，亲手点亮七踩斗拱与锦鲤泮池！'
    },
    {
      emoji: '🌲🏺🛠️',
      headline: '《皇家紫檀工坊》',
      slogan: '一滴传世核桃油，生锈螺丝一拧就出，解压爽感翻倍！'
    }
  ];

  // ============================================================================
  // 主游戏控制器与渲染引擎
  // ============================================================================
  function initGame() {
    var canvas = document.getElementById('gameCanvas');
    var canvasStage = document.getElementById('canvasStage');
    if (!canvas || !canvasStage) return;
    var ctx = canvas.getContext('2d');

    var cyCanvas = document.getElementById('courtyardCanvas');
    var cyCtx = cyCanvas ? cyCanvas.getContext('2d') : null;

    // 1. 初始化多语言与统一增长 SDK
    if (I18n) {
      I18n.setLang(I18n.getLang());
      I18n.applyDomTranslations();
    }
    if (global.MatrixSDK && typeof global.MatrixSDK.init === 'function') {
      global.MatrixSDK.init({
        appId: '04-luban-screw',
        appName: tr('sdk_app_name'),
        accent: '#d97706',
        showFloatingPill: false
      });
    }

    var sound = createSoundEngine();

    // DOM 元素引用
    var dom = {
      hudLevelText: document.getElementById('hudLevelText'),
      hudBossTag: document.getElementById('hudBossTag'),
      hudScoreText: document.getElementById('hudScoreText'),
      hudChapterText: document.getElementById('hudChapterText'),
      btnOpenLevels: document.getElementById('btnOpenLevels'),
      btnLang: document.getElementById('btnLang'),
      btnHelp: document.getElementById('btnHelp'),
      btnSound: document.getElementById('btnSound'),
      btnRestart: document.getElementById('btnRestart'),

      hudWoodCount: document.getElementById('hudWoodCount'),
      hudBlueprintCount: document.getElementById('hudBlueprintCount'),
      hudCoinCount: document.getElementById('hudCoinCount'),
      btnOpenCourtyard: document.getElementById('btnOpenCourtyard'),
      hudCourtyardPct: document.getElementById('hudCourtyardPct'),
      courtyardRedDot: document.getElementById('courtyardRedDot'),
      btnOpenRank: document.getElementById('btnOpenRank'),

      hammerBanner: document.getElementById('hammerBanner'),
      gameToast: document.getElementById('gameToast'),

      btnPropExpand: document.getElementById('btnPropExpand'),
      subExpand: document.getElementById('subExpand'),
      badgeExpand: document.getElementById('badgeExpand'),
      btnPropHammer: document.getElementById('btnPropHammer'),
      badgeHammer: document.getElementById('badgeHammer'),
      subHammer: document.getElementById('subHammer'),
      btnPropClear: document.getElementById('btnPropClear'),
      badgeClear: document.getElementById('badgeClear'),

      crisisModal: document.getElementById('crisisModal'),
      crisisBadge: document.getElementById('crisisBadge'),
      crisisTitle: document.getElementById('crisisTitle'),
      crisisDesc: document.getElementById('crisisDesc'),
      crisisProgressBar: document.getElementById('crisisProgressBar'),
      crisisProgressLabel: document.getElementById('crisisProgressLabel'),
      crisisReviveQuota: document.getElementById('crisisReviveQuota'),
      btnCrisisClear: document.getElementById('btnCrisisClear'),
      btnCrisisCoinRevive: document.getElementById('btnCrisisCoinRevive'),
      btnCrisisRestart: document.getElementById('btnCrisisRestart'),

      winModal: document.getElementById('winModal'),
      winTitle: document.getElementById('winTitle'),
      winStars: document.getElementById('winStars'),
      winStats: document.getElementById('winStats'),
      winLootTitle: document.getElementById('winLootTitle'),
      winLootWood: document.getElementById('winLootWood'),
      winLootBp: document.getElementById('winLootBp'),
      winLootCoins: document.getElementById('winLootCoins'),
      winKnowledgeCard: document.getElementById('winKnowledgeCard'),
      wkCategory: document.getElementById('wkCategory'),
      wkTitle: document.getElementById('wkTitle'),
      wkEra: document.getElementById('wkEra'),
      wkSummary: document.getElementById('wkSummary'),
      btnWinDoubleLoot: document.getElementById('btnWinDoubleLoot'),
      btnNextLevel: document.getElementById('btnNextLevel'),
      btnWinCourtyard: document.getElementById('btnWinCourtyard'),
      btnWinLevels: document.getElementById('btnWinLevels'),

      courtyardModal: document.getElementById('courtyardModal'),
      cyProgressText: document.getElementById('cyProgressText'),
      btnCloseCourtyard: document.getElementById('btnCloseCourtyard'),
      cyWoodText: document.getElementById('cyWoodText'),
      cyBpText: document.getElementById('cyBpText'),
      cyCoinText: document.getElementById('cyCoinText'),
      cyBuffSummary: document.getElementById('cyBuffSummary'),
      cyStageTabs: document.getElementById('cyStageTabs'),
      cyDetailBadge: document.getElementById('cyDetailBadge'),
      cyDetailCost: document.getElementById('cyDetailCost'),
      cyDetailName: document.getElementById('cyDetailName'),
      cyDetailBuff: document.getElementById('cyDetailBuff'),
      btnUpgradeStage: document.getElementById('btnUpgradeStage'),
      btnBuyWoodPack: document.getElementById('btnBuyWoodPack'),

      rankModal: document.getElementById('rankModal'),
      rankCloudStatus: document.getElementById('rankCloudStatus'),
      btnCloseRank: document.getElementById('btnCloseRank'),
      rankNicknameInput: document.getElementById('rankNicknameInput'),
      btnSaveNickname: document.getElementById('btnSaveNickname'),
      rankMyStrip: document.getElementById('rankMyStrip'),
      rankList: document.getElementById('rankList'),

      levelModal: document.getElementById('levelModal'),
      levelModalTitle: document.getElementById('levelModalTitle'),
      levelUnlockSummary: document.getElementById('levelUnlockSummary'),
      btnLevelPrevPage: document.getElementById('btnLevelPrevPage'),
      btnLevelNextPage: document.getElementById('btnLevelNextPage'),
      levelPageLabel: document.getElementById('levelPageLabel'),
      btnCloseLevels: document.getElementById('btnCloseLevels'),
      levelGrid: document.getElementById('levelGrid'),

      helpModal: document.getElementById('helpModal'),
      btnCloseHelp: document.getElementById('btnCloseHelp'),
      btnHelpGotIt: document.getElementById('btnHelpGotIt'),

      adModal: document.getElementById('adModal'),
      adCountdownText: document.getElementById('adCountdownText'),
      btnAdSkip: document.getElementById('btnAdSkip'),
      adHeroEmoji: document.getElementById('adHeroEmoji'),
      adHeadline: document.getElementById('adHeadline'),
      adSlogan: document.getElementById('adSlogan'),
      adRewardPreview: document.getElementById('adRewardPreview'),
      adProgressBar: document.getElementById('adProgressBar'),
      btnAdCancel: document.getElementById('btnAdCancel')
    };

    // 读取关卡与局外养成存档
    var clearedMap = {};
    try {
      clearedMap = JSON.parse(safeGetStorage(STORAGE_KEYS.CLEARED, '{}')) || {};
    } catch (e) {
      clearedMap = {};
    }
    var unlockedLevel = Physics.clamp(parseInt(safeGetStorage(STORAGE_KEYS.UNLOCKED, '1'), 10) || 1, 1, Levels.TOTAL_LEVELS);
    var currentLevelNum = Physics.clamp(parseInt(safeGetStorage(STORAGE_KEYS.CURRENT, '1'), 10) || 1, 1, unlockedLevel);

    var defaultSuffix = String(Math.floor(1000 + Math.random() * 9000));
    var meta = {
      playerId: 'lb_' + Date.now().toString(36) + '_' + defaultSuffix,
      nickname: tr('default_nick_prefix') + defaultSuffix,
      wood: 10,       // 新手起步礼：通关第1关即可立即点亮第1阶青石须弥座！
      blueprints: 0,
      coins: 20,
      totalScore: 0,
      pavilionStage: 0,
      dailyDate: '',
      freeHammerLeft: 0,
      firstScrewTracked: false
    };
    try {
      var savedMeta = JSON.parse(safeGetStorage(STORAGE_KEYS.META, 'null'));
      if (savedMeta && typeof savedMeta === 'object') {
        meta = Object.assign(meta, savedMeta);
      }
    } catch (e) {}

    function saveMeta() {
      safeSetStorage(STORAGE_KEYS.META, JSON.stringify(meta));
    }

    // 计算当前已点亮古建赋予的局内永久被动增益
    function getCourtyardBuffs() {
      var s = meta.pavilionStage || 0;
      return {
        startCoins: s >= 6 ? 60 : (s >= 1 ? 30 : 0),
        comboScoreMul: s >= 5 ? 1.65 : (s >= 2 ? 1.3 : 1.0),
        dailyFreeHammers: s >= 5 ? 2 : (s >= 3 ? 1 : 0),
        woodDropMul: s >= 4 ? 1.4 : 1.0,
        startBufferCap: s >= 6 ? 6 : 5
      };
    }

    function refreshDailyFreeProps() {
      var today = getTodayKey();
      var maxDaily = getCourtyardBuffs().dailyFreeHammers;
      if (meta.dailyDate !== today) {
        meta.dailyDate = today;
        meta.freeHammerLeft = maxDaily;
        saveMeta();
      }
    }
    refreshDailyFreeProps();
    saveMeta();

    // 视图缩放参数
    var view = {
      dpr: 1,
      scale: 1,
      offsetX: 0,
      offsetY: 0,
      width: LOGICAL_W,
      height: LOGICAL_H
    };

    var woodBgCanvas = createWoodBackboardTexture(356, 424);

    // 游戏运行态
    var state = {
      levelSpec: null,
      baseHoles: [],
      boxQueue: [],
      activeBoxIdx: 0,
      outgoingBoxes: [],
      bufferCapacity: 5,
      bufferSlots: [null, null, null, null, null, null, null],
      externalTray: [],
      flyingScrews: [],
      slidingPins: [],
      particles: [],
      shards: [],
      floatingTexts: [],
      hammerMode: false,
      adsUsedThisLevel: 0,
      adRevivesUsed: 0,
      coinRevivesUsed: 0,
      hardFailed: false,
      propsUsedThisLevel: 0,
      clearUsesThisLevel: 0,
      hammerUsesThisLevel: 0,
      pendingWood: 0,
      pendingBp: 0,
      retriesByLevel: {},
      levelPage: 0,
      comboCount: 0,
      comboTimer: 0,
      levelScore: 0,
      levelStartTime: 0,
      winTriggered: false,
      crisisShown: false,
      shakeTime: 0,
      shakeMag: 0,
      toastTimer: null,
      adSession: null,
      lastWinLoot: { wood: 0, bp: 0, coins: 0, doubled: false, isFirstClear: true },
      selectedCyStage: 1,
      cyAnimTime: 0,
      cyParticles: []
    };

    var fallingWorld = (global.LubanFallingPhysics && typeof global.LubanFallingPhysics.createFallingWorld === 'function')
      ? global.LubanFallingPhysics.createFallingWorld({
          width: LOGICAL_W,
          playBottom: 594,
          onCollision: function (cx, cy, impulse) {
            sound.playPlateCollide(impulse);
            spawnDustBurst(Physics.clamp(cx, 36, LOGICAL_W - 36), Physics.clamp(cy, 200, 588), 3);
          }
        })
      : null;

    var physicsWorld = Physics.createPhysicsWorld({
      width: LOGICAL_W,
      playBottom: 594,
      occlusionThreshold: 3.5,
      fallingAdapter: fallingWorld,
      onBoardSwingStart: function (plate, pivotScrew) {
        sound.playSwingStart();
        spawnFloatingText(pivotScrew.x, pivotScrew.y - 18, tr('float_swing'), '#fde68a', 11);
      },
      onBoardImpactDrop: function (plate) {
        sound.playBoardDrop(plate.layer);
        nativeVibrate('medium');
        triggerScreenShake(3.6, 0.15);
        spawnDustBurst(Physics.clamp(plate.x, 48, 342), 584, 10);
      }
    });

    // ========================================================================
    // 关卡加载与局外被动增益注入（严禁重开/跳关刷金币）
    // ========================================================================
    function startLevel(lvNum) {
      var targetLv = Physics.clamp(Math.floor(lvNum) || 1, 1, Levels.TOTAL_LEVELS);
      if (targetLv > unlockedLevel) {
        showToast(tr('toast_locked', { lv: unlockedLevel }), 1800);
        return false;
      }
      currentLevelNum = targetLv;
      safeSetStorage(STORAGE_KEYS.CURRENT, currentLevelNum);
      refreshDailyFreeProps();

      var buffs = getCourtyardBuffs();
      var spec = Levels.getLevel(currentLevelNum);
      state.levelSpec = spec;
      physicsWorld.loadLevel(spec);

      state.baseHoles = [];
      for (var i = 0; i < spec.screws.length; i++) {
        state.baseHoles.push({
          x: spec.screws[i].x,
          y: spec.screws[i].y
        });
      }

      state.boxQueue = [];
      for (var b = 0; b < spec.boxQueue.length; b++) {
        state.boxQueue.push({
          color: spec.boxQueue[b],
          assigned: 0,
          filled: 0,
          slideOffset: 0
        });
      }
      state.activeBoxIdx = 0;
      state.outgoingBoxes = [];
      state.bufferCapacity = buffs.startBufferCap; // 6阶泮池落成后开局直接 6 孔
      state.bufferSlots = [null, null, null, null, null, null, null];
      state.externalTray = [];
      state.flyingScrews = [];
      state.particles = [];
      state.shards = [];
      state.floatingTexts = [];
      state.hammerMode = false;
      state.adsUsedThisLevel = 0;
      state.adRevivesUsed = 0;
      state.coinRevivesUsed = 0;
      state.hardFailed = false;
      state.propsUsedThisLevel = 0;
      state.clearUsesThisLevel = 0;
      state.hammerUsesThisLevel = 0;
      state.pendingWood = 0;
      state.pendingBp = 0;
      state.comboCount = 0;
      state.comboTimer = 0;
      state.levelScore = 0;
      state.levelStartTime = performance.now();
      if (state.winTimerId) {
        clearTimeout(state.winTimerId);
        state.winTimerId = null;
      }
      state.levelRunToken = (state.levelRunToken || 0) + 1;
      state.winTriggered = false;
      state.crisisShown = false;
      state.shakeTime = 0;

      sdkTrack('game_start', {
        level: currentLevelNum,
        packVersion: spec.packVersion || Levels.PACK_VERSION,
        tier: spec.tier || 'normal',
        pavilionStage: meta.pavilionStage
      });
      sdkTrack('level_attempt_start', {
        level: currentLevelNum,
        packVersion: spec.packVersion || Levels.PACK_VERSION,
        tier: spec.tier || 'normal',
        predictedFailRate: spec.metrics ? spec.metrics.predictedFailRate : 0
      });

      hideAllModals();
      updateHudAndPropUI();
      return true;
    }

    function canAffordNextCourtyardStage() {
      if (meta.pavilionStage >= COURTYARD_STAGES.length) return false;
      var nextCfg = COURTYARD_STAGES[meta.pavilionStage];
      return meta.wood >= nextCfg.woodCost && meta.blueprints >= nextCfg.bpCost;
    }

    function getCourtyardPercent() {
      return Math.round((meta.pavilionStage / COURTYARD_STAGES.length) * 100);
    }

    function updateHudAndPropUI() {
      var spec = state.levelSpec;
      if (!spec) return;
      dom.hudLevelText.textContent = tr('hud_level', { lv: spec.level });
      dom.hudChapterText.textContent = I18n
        ? I18n.getLevelTitle(spec.level, spec.tier, spec.title)
        : spec.title;
      dom.hudScoreText.textContent = tr('hud_score', { score: meta.totalScore + state.levelScore });
      if (dom.btnLang) {
        dom.btnLang.textContent = tr('btn_lang_label');
      }

      dom.hudBossTag.classList.remove('tier-super-hard', 'tier-relief');
      if (spec.tier === 'super_hard') {
        dom.hudBossTag.textContent = tr('tier_super_hard');
        dom.hudBossTag.classList.add('tier-super-hard');
        dom.hudBossTag.classList.remove('hidden');
      } else if (spec.tier === 'hard') {
        dom.hudBossTag.textContent = tr('tier_hard');
        dom.hudBossTag.classList.remove('hidden');
      } else if (spec.tier === 'relief') {
        dom.hudBossTag.textContent = tr('tier_relief');
        dom.hudBossTag.classList.add('tier-relief');
        dom.hudBossTag.classList.remove('hidden');
      } else {
        dom.hudBossTag.classList.add('hidden');
      }

      dom.btnSound.innerHTML = sound.isEnabled()
        ? '<svg viewBox="0 0 24 24" width="15" height="15" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><path d="M15.54 8.46a5 5 0 0 1 0 7.07"/><path d="M19.07 4.93a10 10 0 0 1 0 14.14"/></svg>'
        : '<svg viewBox="0 0 24 24" width="15" height="15" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><line x1="23" y1="9" x2="17" y2="15"/><line x1="17" y1="9" x2="23" y2="15"/></svg>';

      // 局外资源与古建进度百分比实时刷新
      dom.hudWoodCount.textContent = String(meta.wood);
      dom.hudBlueprintCount.textContent = String(meta.blueprints);
      dom.hudCoinCount.textContent = String(meta.coins);
      dom.hudCourtyardPct.textContent = getCourtyardPercent() + '%';

      if (canAffordNextCourtyardStage()) {
        dom.courtyardRedDot.classList.remove('hidden');
      } else {
        dom.courtyardRedDot.classList.add('hidden');
      }

      // 底部道具角标（含古建解锁的每日免费鲁班神锤！）
      if (state.bufferCapacity >= 7) {
        dom.subExpand.textContent = tr('prop_expand_sub_max');
        dom.badgeExpand.textContent = tr('badge_max');
        dom.btnPropExpand.classList.add('prop-disabled');
      } else {
        dom.subExpand.textContent = tr('prop_expand_sub', { cur: state.bufferCapacity });
        dom.badgeExpand.textContent = tr('badge_ad_free');
        dom.btnPropExpand.classList.remove('prop-disabled');
      }

      if (meta.freeHammerLeft > 0) {
        dom.badgeHammer.textContent = tr('badge_free_hammer', { n: meta.freeHammerLeft });
        dom.badgeHammer.classList.add('ad-badge-free');
        dom.subHammer.textContent = tr('prop_hammer_sub_free');
      } else {
        dom.badgeHammer.textContent = tr('badge_ad_free');
        dom.badgeHammer.classList.remove('ad-badge-free');
        dom.subHammer.textContent = tr('prop_hammer_sub');
      }
      if (dom.badgeClear) {
        dom.badgeClear.textContent = tr('badge_ad_free');
      }

      if (state.hammerMode) {
        dom.hammerBanner.classList.remove('hidden');
      } else {
        dom.hammerBanner.classList.add('hidden');
      }
    }

    function showToast(msg, durationMs) {
      dom.gameToast.textContent = msg;
      dom.gameToast.classList.remove('hidden');
      if (state.toastTimer) clearTimeout(state.toastTimer);
      state.toastTimer = setTimeout(function () {
        dom.gameToast.classList.add('hidden');
      }, durationMs || 1800);
    }

    function hideAllModals() {
      dom.crisisModal.classList.add('hidden');
      dom.winModal.classList.add('hidden');
      dom.levelModal.classList.add('hidden');
      dom.courtyardModal.classList.add('hidden');
      dom.rankModal.classList.add('hidden');
      if (dom.helpModal) dom.helpModal.classList.add('hidden');
      dom.adModal.classList.add('hidden');
    }

    function isAnyModalOpen() {
      return (
        !dom.crisisModal.classList.contains('hidden') ||
        !dom.winModal.classList.contains('hidden') ||
        !dom.levelModal.classList.contains('hidden') ||
        !dom.courtyardModal.classList.contains('hidden') ||
        !dom.rankModal.classList.contains('hidden') ||
        (dom.helpModal && !dom.helpModal.classList.contains('hidden'))
      );
    }

    function triggerScreenShake(mag, durationSec) {
      state.shakeMag = Math.max(state.shakeMag, mag);
      state.shakeTime = Math.max(state.shakeTime, durationSec);
    }

    // ========================================================================
    // 槽位坐标计算
    // ========================================================================
    var ACTIVE_BOX_RECT = { x: 22, y: 10, w: 204, h: 70 };
    var NEXT_BOX_RECT = { x: 238, y: 18, w: 134, h: 56 };

    function getActiveBoxSlotPos(slotIdx) {
      return {
        x: ACTIVE_BOX_RECT.x + 56 + slotIdx * 46,
        y: ACTIVE_BOX_RECT.y + 44
      };
    }

    function getBufferSlotPos(slotIdx) {
      return {
        x: 44 + slotIdx * 50.3,
        y: 112
      };
    }

    function getExternalTraySlotPos(idx, totalCount) {
      var n = Math.max(1, totalCount);
      var step = Math.min(28, 290 / Math.max(1, n));
      var startX = 195 - ((n - 1) * step) * 0.5;
      return {
        x: startX + idx * step,
        y: 154
      };
    }

    // ========================================================================
    // 核心三消目标盒 + 5孔缓冲 + 楠木实时掉落
    // ========================================================================
    function spawnFlyingScrew(color, fromX, fromY, toX, toY, duration, onArrive) {
      var midX = (fromX + toX) * 0.5 + (fromX < toX ? -18 : 18);
      var midY = Math.min(fromY, toY) - 48;
      state.flyingScrews.push({
        color: color,
        x0: fromX,
        y0: fromY,
        cx: midX,
        cy: midY,
        x1: toX,
        y1: toY,
        x: fromX,
        y: fromY,
        t: 0,
        duration: duration || 0.25,
        spin: 0,
        scale: 1.18,
        onArrive: onArrive
      });
    }

    function findEmptyBufferSlot() {
      for (var i = 0; i < state.bufferCapacity; i++) {
        if (state.bufferSlots[i] === null) return i;
      }
      return -1;
    }

    function countOccupiedBufferSlots() {
      var cnt = 0;
      for (var i = 0; i < state.bufferCapacity; i++) {
        if (state.bufferSlots[i] !== null) cnt++;
      }
      return cnt;
    }

    function autoDrainMatchingToActiveBox() {
      if (state.activeBoxIdx >= state.boxQueue.length) return;
      var activeBox = state.boxQueue[state.activeBoxIdx];
      if (!activeBox || activeBox.assigned >= 3) return;

      for (var i = 0; i < state.bufferCapacity && activeBox.assigned < 3; i++) {
        var bItem = state.bufferSlots[i];
        if (bItem && bItem.state === 'landed' && bItem.color === activeBox.color) {
          var slotIdx = activeBox.assigned;
          activeBox.assigned++;
          state.bufferSlots[i] = null;
          var fromPos = getBufferSlotPos(i);
          var toPos = getActiveBoxSlotPos(slotIdx);
          (function (targetBox) {
            spawnFlyingScrew(bItem.color, fromPos.x, fromPos.y, toPos.x, toPos.y, 0.22, function () {
              onScrewArriveInBox(targetBox);
            });
          })(activeBox);
        }
      }

      for (var t = 0; t < state.externalTray.length && activeBox.assigned < 3; ) {
        var tItem = state.externalTray[t];
        if (tItem && tItem.state === 'landed' && tItem.color === activeBox.color) {
          var fromTrayPos = getExternalTraySlotPos(t, state.externalTray.length);
          state.externalTray.splice(t, 1);
          var boxSlot = activeBox.assigned;
          activeBox.assigned++;
          var destPos = getActiveBoxSlotPos(boxSlot);
          (function (targetBox) {
            spawnFlyingScrew(tItem.color, fromTrayPos.x, fromTrayPos.y, destPos.x, destPos.y, 0.24, function () {
              onScrewArriveInBox(targetBox);
            });
          })(activeBox);
        } else {
          t++;
        }
      }
    }

    function onScrewArriveInBox(box) {
      box.filled++;
      var slotPos = getActiveBoxSlotPos(Math.min(2, box.filled - 1));
      var colSpec = Levels.SCREW_COLORS[box.color];
      spawnSparkBurst(slotPos.x, slotPos.y, colSpec.light, 7);
      sound.playScrewInBox(box.filled);

      if (box.filled >= 3 && state.boxQueue[state.activeBoxIdx] === box) {
        completeCurrentActiveBox();
      } else {
        evaluateCrisisOrVictory();
      }
    }

    function completeCurrentActiveBox() {
      var finishedBox = state.boxQueue[state.activeBoxIdx];
      if (!finishedBox) return;

      var buffs = getCourtyardBuffs();
      state.comboCount = state.comboTimer > 0 ? state.comboCount + 1 : 1;
      state.comboTimer = 3.5;
      sound.playBoxSeal(state.comboCount);
      nativeVibrate('medium');

      // 连击得分计算（受第2阶/第5阶古建连击得分加成增益影响！）
      var gainedScore = Math.round(90 * state.comboCount * buffs.comboScoreMul);
      state.levelScore += gainedScore;

      // 连消暂存掉落金丝楠木（通关后正式入库，防止重开刷资源）
      var sealWood = state.comboCount >= 2 ? 2 : 1;
      state.pendingWood += sealWood;

      var colSpec = Levels.SCREW_COLORS[finishedBox.color];
      spawnSparkBurst(
        ACTIVE_BOX_RECT.x + ACTIVE_BOX_RECT.w * 0.5,
        ACTIVE_BOX_RECT.y + ACTIVE_BOX_RECT.h * 0.5,
        colSpec.hex,
        18
      );
      var sealText =
        state.comboCount >= 2
          ? tr('float_combo', { combo: state.comboCount, score: gainedScore, wood: sealWood })
          : tr('float_sealed', { score: gainedScore });
      spawnFloatingText(ACTIVE_BOX_RECT.x + 112, ACTIVE_BOX_RECT.y + 34, sealText, '#fde68a', 12.5);
      updateHudAndPropUI();

      state.outgoingBoxes.push({
        color: finishedBox.color,
        x: ACTIVE_BOX_RECT.x,
        y: ACTIVE_BOX_RECT.y,
        vx: -260,
        vy: -135,
        scale: 1.05,
        alpha: 1
      });

      state.activeBoxIdx++;
      if (state.activeBoxIdx < state.boxQueue.length) {
        var nextActive = state.boxQueue[state.activeBoxIdx];
        nextActive.slideOffset = 140;
        if (nextActive.filled >= 3) {
          completeCurrentActiveBox();
          return;
        }
        autoDrainMatchingToActiveBox();
      }

      evaluateCrisisOrVictory();
    }

    function evaluateCrisisOrVictory() {
      if (state.winTriggered) return;

      if (state.activeBoxIdx >= state.boxQueue.length && state.flyingScrews.length === 0) {
        state.winTriggered = true;
        var expectedToken = state.levelRunToken;
        if (state.winTimerId) clearTimeout(state.winTimerId);
        state.winTimerId = setTimeout(function () {
          state.winTimerId = null;
          if (state.levelRunToken !== expectedToken || !state.winTriggered) return;
          onLevelWin();
        }, 380);
        return;
      }

      if (state.flyingScrews.length > 0) return;

      autoDrainMatchingToActiveBox();
      if (state.flyingScrews.length > 0) return;

      var landedCount = 0;
      for (var i = 0; i < state.bufferCapacity; i++) {
        if (state.bufferSlots[i] && state.bufferSlots[i].state === 'landed') {
          landedCount++;
        }
      }

      if (landedCount >= state.bufferCapacity && !state.crisisShown) {
        triggerCrisisModal();
      }
    }

    function triggerCrisisModal() {
      state.crisisShown = true;
      sound.playSlotFullAlarm();
      nativeVibrate('error');
      triggerScreenShake(5.5, 0.28);

      var totalScrews = state.levelSpec.screws.length;
      var remScrews = physicsWorld.getRemainingScrewCount();
      var remPlates = physicsWorld.getRemainingPlateCount();
      var pct = Math.round(((totalScrews - remScrews) / Math.max(1, totalScrews)) * 100);

      var adLeft = Math.max(0, 1 - state.adRevivesUsed);
      var coinLeft = Math.max(0, 1 - state.coinRevivesUsed);
      var canRevive = adLeft > 0 || coinLeft > 0;
      state.hardFailed = !canRevive;

      dom.crisisProgressBar.style.width = pct + '%';
      dom.crisisProgressLabel.textContent = tr('crisis_progress', { pct: pct });
      dom.crisisReviveQuota.textContent = tr('crisis_quota', { ad: adLeft, coin: coinLeft });

      if (canRevive) {
        dom.crisisBadge.textContent = tr('crisis_badge');
        dom.crisisTitle.textContent = tr('crisis_title');
        dom.crisisDesc.textContent = tr('crisis_desc', {
          pct: pct,
          plates: Math.max(1, remPlates),
          screws: remScrews
        });

        if (adLeft > 0) {
          dom.btnCrisisClear.classList.remove('hidden');
          dom.btnCrisisClear.querySelector('span').textContent = tr('crisis_btn_ad');
        } else {
          dom.btnCrisisClear.classList.add('hidden');
        }

        if (coinLeft > 0) {
          dom.btnCrisisCoinRevive.classList.remove('hidden');
          dom.btnCrisisCoinRevive.disabled = meta.coins < 90;
          dom.btnCrisisCoinRevive.querySelector('span').textContent =
            meta.coins >= 90
              ? tr('crisis_btn_coin')
              : tr('crisis_btn_coin_low', { coins: meta.coins });
        } else {
          dom.btnCrisisCoinRevive.classList.add('hidden');
        }
        dom.btnCrisisRestart.textContent = tr('crisis_btn_abandon');
      } else {
        dom.crisisBadge.textContent = tr('crisis_fail_badge');
        dom.crisisTitle.textContent = tr('crisis_fail_title');
        dom.crisisDesc.textContent = tr('crisis_fail_desc', { pct: pct });
        dom.btnCrisisClear.classList.add('hidden');
        dom.btnCrisisCoinRevive.classList.add('hidden');
        dom.btnCrisisRestart.textContent = tr('crisis_btn_retry');

        var lvNum = state.levelSpec.level;
        state.retriesByLevel[lvNum] = (state.retriesByLevel[lvNum] || 0) + 1;
        sdkTrack('level_fail', {
          level: lvNum,
          packVersion: state.levelSpec.packVersion || Levels.PACK_VERSION,
          tier: state.levelSpec.tier || 'normal',
          realProgressPct: pct,
          revivesUsed: state.adRevivesUsed + state.coinRevivesUsed,
          propsUsed: state.propsUsedThisLevel,
          reason: 'hard_fail_revives_exhausted'
        });
      }

      dom.crisisModal.classList.remove('hidden');
    }

    function onLevelWin() {
      sound.playVictory();
      for (var k = 0; k < 3; k++) {
        var cx = 85 + k * 110;
        spawnSparkBurst(cx, 240, Levels.SCREW_COLORS[k % 7].hex, 22);
      }

      var lv = state.levelSpec.level;
      var isFirstClear = !clearedMap[lv];
      var stars = state.adsUsedThisLevel === 0 ? 3 : 2;
      clearedMap[lv] = Math.max(clearedMap[lv] || 0, stars);
      safeSetStorage(STORAGE_KEYS.CLEARED, JSON.stringify(clearedMap));

      if (lv >= unlockedLevel && lv < Levels.TOTAL_LEVELS) {
        unlockedLevel = lv + 1;
        safeSetStorage(STORAGE_KEYS.UNLOCKED, unlockedLevel);
      }

      var buffs = getCourtyardBuffs();
      var tierMul = state.levelSpec.rewardMul || 1.0;
      var dropWood = 0;
      var dropBp = 0;
      var dropCoins = 0;

      if (isFirstClear) {
        dropWood = Math.round((13 + lv * 1.4) * tierMul * buffs.woodDropMul) + state.pendingWood;
        dropBp = Math.max(1, Math.round((1 + (state.levelSpec.isSuperHard ? 2 : state.levelSpec.isHard ? 1 : 0)) )) + state.pendingBp;
        dropCoins = Math.round((28 + Math.min(80, lv * 2) + (stars === 3 ? 12 : 0)) * tierMul) + buffs.startCoins;
        meta.totalScore += state.levelScore + lv * 100;
      } else {
        // 重复挑战已通关关卡：仅发放少量练习楠木，禁止刷赏银/图纸
        dropWood = 3;
        dropBp = 0;
        dropCoins = 0;
      }

      meta.wood += dropWood;
      meta.blueprints += dropBp;
      meta.coins += dropCoins;
      state.pendingWood = 0;
      state.pendingBp = 0;
      state.levelScore = 0;
      saveMeta();

      state.lastWinLoot = {
        wood: dropWood,
        bp: dropBp,
        coins: dropCoins,
        doubled: false,
        isFirstClear: isFirstClear
      };

      var elapsed = ((performance.now() - state.levelStartTime) / 1000).toFixed(1);
      var retriesBeforeWin = state.retriesByLevel[lv] || 0;
      state.retriesByLevel[lv] = 0;

      if (lv === 1 && isFirstClear) {
        sdkTrack('aha_moment', {
          level: 1,
          elapsedSec: Number(elapsed),
          pavilionStage: meta.pavilionStage
        });
      }
      sdkTrack('level_win', {
        level: lv,
        packVersion: state.levelSpec.packVersion || Levels.PACK_VERSION,
        tier: state.levelSpec.tier || 'normal',
        stars: stars,
        isFirstClear: isFirstClear,
        revivesUsed: state.adRevivesUsed + state.coinRevivesUsed,
        propsUsed: state.propsUsedThisLevel,
        retriesBeforeWin: retriesBeforeWin,
        predictedFailRate: state.levelSpec.metrics ? state.levelSpec.metrics.predictedFailRate : 0,
        unlockedLevel: unlockedLevel,
        pavilionStage: meta.pavilionStage
      });

      syncScoreToCloudLeaderboard();
      updateHudAndPropUI();

      var tierTagText = state.levelSpec.isSuperHard
        ? tr('win_tag_super_hard')
        : state.levelSpec.isHard
          ? tr('win_tag_hard')
          : '';
      dom.winTitle.textContent =
        lv === Levels.TOTAL_LEVELS
          ? tr('win_grand_title', { total: Levels.TOTAL_LEVELS })
          : tr('win_title', { lv: lv, tag: tierTagText });
      dom.winStars.textContent = stars === 3 ? '★★★' : '★★☆';
      dom.winStats.textContent = tr('win_stats', {
        sec: elapsed,
        plates: state.levelSpec.plates.length,
        score: meta.totalScore
      });

      dom.winLootTitle.textContent = isFirstClear
        ? (tierMul > 1 ? tr('win_loot_title_mul', { mul: tierMul }) : tr('win_loot_title'))
        : tr('win_loot_title_practice');
      dom.winLootWood.textContent = '+' + dropWood;
      dom.winLootBp.textContent = '+' + dropBp;
      dom.winLootCoins.textContent = '+' + dropCoins;

      if (isFirstClear) {
        dom.btnWinDoubleLoot.classList.remove('hidden');
        dom.btnWinDoubleLoot.disabled = false;
        dom.btnWinDoubleLoot.querySelector('span').textContent = tr('win_double_btn');
      } else {
        dom.btnWinDoubleLoot.classList.add('hidden');
      }

      var rawCard = state.levelSpec.knowledgeCard;
      var card = rawCard && I18n ? I18n.getKnowledgeCard(rawCard) : rawCard;
      if (card) {
        dom.winKnowledgeCard.classList.remove('hidden');
        dom.wkCategory.textContent = card.category || '';
        dom.wkTitle.textContent = card.title;
        dom.wkEra.textContent = card.era || '';
        dom.wkSummary.textContent = card.summary;
      } else {
        dom.winKnowledgeCard.classList.add('hidden');
      }

      dom.btnWinCourtyard.textContent = canAffordNextCourtyardStage()
        ? tr('win_courtyard_up')
        : tr('win_courtyard_go', { pct: getCourtyardPercent() });

      dom.btnNextLevel.querySelector('span').textContent =
        lv < Levels.TOTAL_LEVELS
          ? tr('win_next_btn', { lv: lv + 1 })
          : tr('win_next_replay');

      dom.winModal.classList.remove('hidden');
    }

    // ========================================================================
    // 玩家点击交互（拧螺丝实时掉金丝楠木 / 神锤敲板）
    // ========================================================================
    function handleStagePointerDown(ev) {
      sound.unlock();
      if (state.winTriggered || state.adSession || isAnyModalOpen()) return;

      var rect = canvasStage.getBoundingClientRect();
      var lx = (ev.clientX - rect.left - view.offsetX) / view.scale;
      var ly = (ev.clientY - rect.top - view.offsetY) / view.scale;

      if (ly >= 88 && ly <= 136 && state.bufferCapacity < 7) {
        for (var expIdx = state.bufferCapacity; expIdx < 7; expIdx++) {
          var sp = getBufferSlotPos(expIdx);
          if (Math.hypot(lx - sp.x, ly - sp.y) <= 20) {
            requestPropWithAd('expand');
            return;
          }
        }
      }

      if (state.hammerMode) {
        var targetPlate = physicsWorld.pickTopPlateAt(lx, ly);
        if (!targetPlate) {
          showToast(tr('toast_hammer_pick'), 1400);
          return;
        }
        executeHammerOnPlate(targetPlate);
        return;
      }

      var screw = physicsWorld.pickScrewAt(lx, ly, 28);
      if (!screw) return;

      if (screw.occluded) {
        screw.shakeTimer = 0.34;
        if (screw.occludingPlateId && physicsWorld.plateById[screw.occludingPlateId]) {
          physicsWorld.plateById[screw.occludingPlateId].hoverHighlight = 0.72;
        }
        sound.playBlocked();
        triggerScreenShake(2.2, 0.09);
        return;
      }

      attemptUnscrew(screw);
    }

    function attemptUnscrew(screw) {
      var activeBox = state.boxQueue[state.activeBoxIdx];
      var nextBox = state.boxQueue[state.activeBoxIdx + 1];

      if (activeBox && screw.color === activeBox.color && activeBox.assigned < 3) {
        var slotIdx = activeBox.assigned;
        activeBox.assigned++;
        detachScrewWithEffects(screw);
        var dest = getActiveBoxSlotPos(slotIdx);
        spawnFlyingScrew(screw.color, screw.x, screw.y, dest.x, dest.y, 0.25, function () {
          onScrewArriveInBox(activeBox);
        });
        return;
      }

      if (activeBox && activeBox.assigned >= 3 && nextBox && screw.color === nextBox.color && nextBox.assigned < 3) {
        var nextSlot = nextBox.assigned;
        nextBox.assigned++;
        detachScrewWithEffects(screw);
        var nextDest = getActiveBoxSlotPos(nextSlot);
        spawnFlyingScrew(screw.color, screw.x, screw.y, nextDest.x, nextDest.y, 0.33, function () {
          onScrewArriveInBox(nextBox);
        });
        return;
      }

      var bufIdx = findEmptyBufferSlot();
      if (bufIdx === -1) {
        sound.playSlotFullAlarm();
        triggerScreenShake(4.5, 0.2);
        evaluateCrisisOrVictory();
        return;
      }

      var bufEntry = { color: screw.color, state: 'flying' };
      state.bufferSlots[bufIdx] = bufEntry;
      detachScrewWithEffects(screw);

      var bufPos = getBufferSlotPos(bufIdx);
      spawnFlyingScrew(screw.color, screw.x, screw.y, bufPos.x, bufPos.y, 0.23, function () {
        if (state.bufferSlots[bufIdx] === bufEntry) {
          bufEntry.state = 'landed';
          sound.playBufferLand(bufIdx);
        }
        evaluateCrisisOrVictory();
      });
    }

    function getMortiseSlotAngle(screw, plate) {
      if (!plate || !plate.holes || plate.holes.length < 2) return 0;
      var h0 = plate.holes[0];
      var h1 = plate.holes[1];
      return plate.angle + Math.atan2(h0.ly - h1.ly, h0.lx - h1.lx);
    }

    function isMortisePin(screw, plate) {
      if (currentLevelNum < 2 || !plate || plate.layer < 1 || !plate.holes || plate.holes.length < 2) {
        return false;
      }
      var mat = Levels.LAYER_MATERIALS[plate.layer % Levels.LAYER_MATERIALS.length];
      if (!mat || mat.kind !== 'wood') return false;
      return screw.id === plate.holes[0].screwId || screw.holeIndex === 0;
    }

    function detachScrewWithEffects(screw) {
      var colSpec = Levels.SCREW_COLORS[screw.color];
      var plate = physicsWorld.plateById[screw.plateId];
      var mortise = isMortisePin(screw, plate);
      if (mortise) {
        var slotAng = getMortiseSlotAngle(screw, plate);
        sound.playMortiseSlide();
        state.slidingPins.push({
          x: screw.x,
          y: screw.y,
          angle: slotAng,
          color: screw.color,
          radius: screw.radius,
          t: 0,
          duration: 0.11
        });
        spawnSparkBurst(screw.x + Math.cos(slotAng) * 8, screw.y + Math.sin(slotAng) * 8, '#e8cfa0', 6);
      } else {
        sound.playUnscrew();
        spawnSparkBurst(screw.x, screw.y, colSpec.light, 9);
      }
      nativeVibrate('light');

      if (!meta.firstScrewTracked) {
        meta.firstScrewTracked = true;
        sdkTrack('onboarding_complete', { action: 'first_unscrew' });
      }

      // 局内拆钉掉落暂存，通关后一并入账（防重开刷资源）
      var buffs = getCourtyardBuffs();
      var woodGain = buffs.woodDropMul > 1.2 && screw.id % 2 === 0 ? 2 : 1;
      state.pendingWood += woodGain;

      var res = physicsWorld.detachScrew(screw.id);
      if (res && res.plate && res.plate.state === 'falling' && res.plate.layer >= 3 && res.plate.id % 4 === 0) {
        state.pendingBp += 1;
        spawnFloatingText(screw.x, screw.y - 20, tr('float_drop_bp', { wood: woodGain }), '#fde047', 11);
      } else {
        spawnFloatingText(screw.x, screw.y - 14, tr('float_drop_wood', { wood: woodGain }), '#fcd34d', 10.5);
      }

      updateHudAndPropUI();
    }

    // ========================================================================
    // 三大 IAA 激励视频道具 + 古建免费神锤特权 + 双倍结算
    // ========================================================================
    function requestPropWithAd(propType) {
      sound.unlock();
      if (state.adSession || state.winTriggered) return;

      if (propType === 'expand') {
        if (state.bufferCapacity >= 7) {
          showToast(tr('toast_expand_max'), 1600);
          return;
        }
      } else if (propType === 'hammer') {
        if (state.hammerUsesThisLevel >= 2) {
          showToast(tr('toast_hammer_max'), 1600);
          return;
        }
        if (state.hammerMode) {
          showToast(tr('toast_hammer_ready'), 1500);
          return;
        }
        if (physicsWorld.getRemainingPlateCount() <= 0) {
          showToast(tr('toast_hammer_empty'), 1400);
          return;
        }
        // 检查是否拥有「🏯 古建营造司」赋予的每日免费神锤次数！
        if (meta.freeHammerLeft > 0) {
          meta.freeHammerLeft--;
          state.hammerUsesThisLevel++;
          state.propsUsedThisLevel++;
          saveMeta();
          sound.playPropGrant();
          state.hammerMode = true;
          sdkTrack('prop_used', { level: currentLevelNum, propType: 'hammer', source: 'courtyard_free' });
          updateHudAndPropUI();
          showToast(tr('toast_hammer_free', { left: meta.freeHammerLeft }), 2200);
          return;
        }
      } else if (propType === 'clear') {
        if (state.clearUsesThisLevel >= 1) {
          showToast(tr('toast_clear_max'), 1600);
          return;
        }
        if (countOccupiedBufferSlots() === 0) {
          showToast(tr('toast_clear_empty'), 1500);
          return;
        }
      }

      openSimulatedRewardedAd(propType);
    }

    function openSimulatedRewardedAd(propType) {
      var adsPool = I18n && typeof I18n.getFakeAds === 'function' ? I18n.getFakeAds() : FAKE_ADS;
      var adInfo = adsPool[(state.adsUsedThisLevel + currentLevelNum) % adsPool.length];
      dom.adHeroEmoji.textContent = adInfo.emoji;
      dom.adHeadline.textContent = adInfo.headline;
      dom.adSlogan.textContent = adInfo.slogan;

      var rewardNames = {
        expand: tr('ad_reward_expand'),
        hammer: tr('ad_reward_hammer'),
        clear: tr('ad_reward_clear'),
        crisis_clear: tr('ad_reward_crisis_clear'),
        double_loot: tr('ad_reward_double_loot')
      };
      dom.adRewardPreview.textContent = tr('ad_reward_prefix', { name: rewardNames[propType] || tr('ad_reward_default') });
      dom.adProgressBar.style.width = '0%';
      dom.adCountdownText.textContent = tr('ad_countdown', { sec: 3 });
      dom.adModal.classList.remove('hidden');

      state.adSession = {
        propType: propType,
        elapsed: 0,
        duration: 3.0
      };
    }

    function finishAdAndGrantReward() {
      if (!state.adSession) return;
      var propType = state.adSession.propType;
      state.adSession = null;
      dom.adModal.classList.add('hidden');

      // 实时上报激励视频完播事件至增长漏斗大盘！
      sdkTrack('ad_watched', {
        propType: propType,
        level: currentLevelNum,
        pavilionStage: meta.pavilionStage
      });

      sound.playPropGrant();

      if (propType === 'double_loot') {
        if (state.lastWinLoot.isFirstClear && !state.lastWinLoot.doubled) {
          state.lastWinLoot.doubled = true;
          meta.wood += state.lastWinLoot.wood;
          meta.blueprints += state.lastWinLoot.bp;
          meta.coins += state.lastWinLoot.coins;
          saveMeta();
          dom.winLootWood.textContent = '+' + (state.lastWinLoot.wood * 2);
          dom.winLootBp.textContent = '+' + (state.lastWinLoot.bp * 2);
          dom.winLootCoins.textContent = '+' + (state.lastWinLoot.coins * 2);
          dom.btnWinDoubleLoot.disabled = true;
          dom.btnWinDoubleLoot.querySelector('span').textContent = tr('win_double_done');
          dom.btnWinCourtyard.textContent = canAffordNextCourtyardStage()
            ? tr('win_courtyard_up')
            : tr('win_courtyard_go', { pct: getCourtyardPercent() });
          updateHudAndPropUI();
          showToast(tr('toast_double_ok'), 2000);
        }
        return;
      }

      dom.crisisModal.classList.add('hidden');
      state.crisisShown = false;
      state.adsUsedThisLevel++;
      state.propsUsedThisLevel++;
      sdkTrack('prop_used', { level: currentLevelNum, propType: propType, source: 'rewarded_ad' });

      if (propType === 'expand') {
        state.bufferCapacity = Math.min(7, state.bufferCapacity + 1);
        updateHudAndPropUI();
        showToast(tr('toast_expand_ok', { cap: state.bufferCapacity }), 2000);
        evaluateCrisisOrVictory();
      } else if (propType === 'hammer') {
        state.hammerUsesThisLevel++;
        state.hammerMode = true;
        updateHudAndPropUI();
        showToast(tr('toast_hammer_aim'), 2400);
      } else if (propType === 'clear') {
        state.clearUsesThisLevel++;
        executeClearBufferToTray();
      } else if (propType === 'crisis_clear') {
        state.adRevivesUsed++;
        executeClearBufferToTray();
      }
    }

    function cancelAdSession() {
      state.adSession = null;
      dom.adModal.classList.add('hidden');
    }

    function executeClearBufferToTray() {
      var moved = 0;
      for (var i = 0; i < state.bufferCapacity; i++) {
        var item = state.bufferSlots[i];
        if (item) {
          var fromPos = getBufferSlotPos(i);
          state.bufferSlots[i] = null;
          var trayEntry = { color: item.color, state: 'flying' };
          state.externalTray.push(trayEntry);
          var trayIdx = state.externalTray.length - 1;
          var toPos = getExternalTraySlotPos(trayIdx, state.externalTray.length);
          (function (entry) {
            spawnFlyingScrew(entry.color, fromPos.x, fromPos.y, toPos.x, toPos.y, 0.24, function () {
              entry.state = 'landed';
              autoDrainMatchingToActiveBox();
              evaluateCrisisOrVictory();
            });
          })(trayEntry);
          moved++;
        }
      }
      if (moved > 0) {
        showToast(tr('toast_clear_ok', { moved: moved }), 2000);
      }
    }

    function executeHammerOnPlate(plate) {
      state.hammerMode = false;
      updateHudAndPropUI();

      var px = plate.x;
      var py = plate.y;
      var mat = Levels.LAYER_MATERIALS[plate.layer % Levels.LAYER_MATERIALS.length];

      var res = physicsWorld.smashPlate(plate.id);
      if (!res) return;

      sound.playHammerSmash();
      nativeVibrate('heavy');
      triggerScreenShake(7.5, 0.26);
      spawnPlateShatterShards(px, py, mat.fill, mat.edge, 14);

      // 神锤碎板额外暂存 3 根金丝楠木（通关后正式入库，防止重开刷木）
      state.pendingWood += 3;
      updateHudAndPropUI();
      spawnFloatingText(px, py - 12, tr('float_smash'), '#fde68a', 13);

      for (var i = 0; i < res.releasedScrews.length; i++) {
        var s = res.releasedScrews[i];
        var activeBox = state.boxQueue[state.activeBoxIdx];
        if (activeBox && s.color === activeBox.color && activeBox.assigned < 3) {
          var slotIdx = activeBox.assigned;
          activeBox.assigned++;
          var dest = getActiveBoxSlotPos(slotIdx);
          (function (targetBox) {
            spawnFlyingScrew(s.color, s.x, s.y, dest.x, dest.y, 0.26, function () {
              onScrewArriveInBox(targetBox);
            });
          })(activeBox);
        } else {
          var trayEntry = { color: s.color, state: 'flying' };
          state.externalTray.push(trayEntry);
          var destTray = getExternalTraySlotPos(state.externalTray.length - 1, state.externalTray.length);
          (function (entry) {
            spawnFlyingScrew(s.color, s.x, s.y, destTray.x, destTray.y, 0.28, function () {
              entry.state = 'landed';
              autoDrainMatchingToActiveBox();
              evaluateCrisisOrVictory();
            });
          })(trayEntry);
        }
      }

      if (res.releasedScrews.length === 0) {
        evaluateCrisisOrVictory();
      }
    }

    // ========================================================================
    // 「🏯 鲁班古建营造司」交互与升级逻辑
    // ========================================================================
    function openCourtyardModal() {
      sound.unlock();
      dom.winModal.classList.add('hidden');
      state.selectedCyStage = Math.min(COURTYARD_STAGES.length, meta.pavilionStage + 1);
      refreshCourtyardModalUI();
      dom.courtyardModal.classList.remove('hidden');
    }

    function refreshCourtyardModalUI() {
      var pct = getCourtyardPercent();
      dom.cyProgressText.textContent = tr('cy_progress', { pct: pct, stage: meta.pavilionStage });
      dom.cyWoodText.textContent = String(meta.wood);
      dom.cyBpText.textContent = String(meta.blueprints);
      dom.cyCoinText.textContent = String(meta.coins);

      // 已激活被动增益横条
      if (meta.pavilionStage === 0) {
        dom.cyBuffSummary.textContent = tr('cy_buff_zero');
      } else {
        var tags = [];
        for (var i = 0; i < meta.pavilionStage; i++) {
          tags.push(getLocalizedStage(i + 1).summaryTag);
        }
        dom.cyBuffSummary.textContent = tr('cy_buff_active', { tags: tags.join(' · ') });
      }

      // 6 阶页签丸
      dom.cyStageTabs.innerHTML = '';
      for (var s = 0; s < COURTYARD_STAGES.length; s++) {
        var cfg = getLocalizedStage(s + 1);
        var isBuilt = meta.pavilionStage >= cfg.stage;
        var isSel = state.selectedCyStage === cfg.stage;
        var tab = document.createElement('button');
        tab.type = 'button';
        tab.className = 'cy-tab-btn' + (isBuilt ? ' is-built' : '') + (isSel ? ' is-selected' : '');
        tab.innerHTML =
          '<span>' + (isBuilt ? '✓' : tr('cy_tab_stage', { stage: cfg.stage })) + '</span>' +
          '<span>' + cfg.shortName + '</span>';
        (function (stNum) {
          tab.addEventListener('click', function () {
            state.selectedCyStage = stNum;
            refreshCourtyardModalUI();
          });
        })(cfg.stage);
        dom.cyStageTabs.appendChild(tab);
      }

      // 当前选中阶段详情
      var selCfg = getLocalizedStage(state.selectedCyStage);
      dom.cyDetailName.textContent = selCfg.name;
      dom.cyDetailBuff.textContent = selCfg.buffText;
      dom.cyDetailCost.textContent = tr('cy_cost', { wood: selCfg.woodCost, bp: selCfg.bpCost });

      if (meta.pavilionStage >= selCfg.stage) {
        dom.cyDetailBadge.textContent = tr('cy_badge_built');
        dom.btnUpgradeStage.disabled = true;
        dom.btnUpgradeStage.querySelector('span').textContent =
          meta.pavilionStage >= 6
            ? tr('cy_btn_all_built')
            : tr('cy_btn_built_next', { next: meta.pavilionStage + 1 });
      } else if (selCfg.stage === meta.pavilionStage + 1) {
        var enough = meta.wood >= selCfg.woodCost && meta.blueprints >= selCfg.bpCost;
        dom.cyDetailBadge.textContent = enough ? tr('cy_badge_ready') : tr('cy_badge_need');
        dom.btnUpgradeStage.disabled = !enough;
        dom.btnUpgradeStage.querySelector('span').textContent = enough
          ? tr('cy_btn_upgrade', { wood: selCfg.woodCost, bp: selCfg.bpCost })
          : tr('cy_btn_shortage', {
              wood: Math.max(0, selCfg.woodCost - meta.wood),
              bp: Math.max(0, selCfg.bpCost - meta.blueprints)
            });
      } else {
        dom.cyDetailBadge.textContent = tr('cy_badge_locked');
        dom.btnUpgradeStage.disabled = true;
        dom.btnUpgradeStage.querySelector('span').textContent = tr('cy_btn_locked', { next: meta.pavilionStage + 1 });
      }

      dom.btnBuyWoodPack.textContent =
        meta.coins >= 80
          ? tr('cy_pack_btn')
          : tr('cy_pack_btn_low', { coins: meta.coins });
    }

    function handleUpgradeCourtyardStage() {
      if (meta.pavilionStage >= COURTYARD_STAGES.length) return;
      var nextCfg = getLocalizedStage(meta.pavilionStage + 1);
      if (meta.wood < nextCfg.woodCost || meta.blueprints < nextCfg.bpCost) {
        showToast(tr('toast_cy_lack'), 1800);
        return;
      }

      var prevDailyHammers = getCourtyardBuffs().dailyFreeHammers;
      meta.wood -= nextCfg.woodCost;
      meta.blueprints -= nextCfg.bpCost;
      meta.pavilionStage += 1;

      // 若解锁了第3阶/第5阶免费神锤特权，立即补发今日新增神锤额度！
      var newDailyHammers = getCourtyardBuffs().dailyFreeHammers;
      if (newDailyHammers > prevDailyHammers) {
        meta.freeHammerLeft += (newDailyHammers - prevDailyHammers);
      }
      if (meta.pavilionStage >= 6 && state.bufferCapacity < 6) {
        state.bufferCapacity = 6;
      }

      saveMeta();
      sound.playBuildUpgrade();

      // 绽放古建落成金辉礼花粒子
      for (var i = 0; i < 36; i++) {
        var ang = (Math.PI * 2 * i) / 36 + Math.random() * 0.3;
        var spd = 35 + Math.random() * 95;
        state.cyParticles.push({
          x: 160 + (Math.random() - 0.5) * 80,
          y: 96 + (Math.random() - 0.5) * 40,
          vx: Math.cos(ang) * spd,
          vy: Math.sin(ang) * spd - 24,
          r: 2 + Math.random() * 2.5,
          color: i % 2 === 0 ? '#fde047' : '#34d399',
          life: 0.75 + Math.random() * 0.3,
          maxLife: 1.05
        });
      }

      state.selectedCyStage = Math.min(COURTYARD_STAGES.length, meta.pavilionStage + 1);
      refreshCourtyardModalUI();
      updateHudAndPropUI();
      syncScoreToCloudLeaderboard();
      showToast(tr('toast_cy_ok', { name: nextCfg.name }), 2400);
    }

    function handleBuyWoodPackWithCoins() {
      if (meta.coins < 80) {
        showToast(tr('toast_coin_lack_pack'), 1800);
        return;
      }
      meta.coins -= 80;
      meta.wood += 16;
      meta.blueprints += 1;
      saveMeta();
      sound.playPropGrant();
      refreshCourtyardModalUI();
      updateHudAndPropUI();
      showToast(tr('toast_pack_ok'), 1800);
    }

    // ========================================================================
    // 「🏆 大师闯关云排行榜」真实同步与离线回退
    // ========================================================================
    function syncScoreToCloudLeaderboard() {
      if (!global.MatrixSDK || typeof global.MatrixSDK.submitScore !== 'function') {
        return Promise.resolve(null);
      }
      return global.MatrixSDK.submitScore(
        '04-luban-screw',
        meta.playerId,
        meta.nickname,
        0,
        unlockedLevel,
        {
          pavilionStage: meta.pavilionStage,
          totalScore: meta.totalScore
        }
      ).catch(function () {
        return null;
      });
    }

    function openLeaderboardModal() {
      sound.unlock();
      dom.rankNicknameInput.value = meta.nickname;
      dom.rankCloudStatus.textContent = tr('rank_loading');
      dom.rankModal.classList.remove('hidden');
      loadAndRenderLeaderboard();
    }

    function loadAndRenderLeaderboard() {
      var syncPromise = syncScoreToCloudLeaderboard();
      syncPromise
        .then(function (submitRes) {
          if (submitRes && submitRes.ok && Array.isArray(submitRes.entries)) {
            return submitRes;
          }
          if (global.MatrixSDK && typeof global.MatrixSDK.getLeaderboard === 'function') {
            return global.MatrixSDK.getLeaderboard('04-luban-screw');
          }
          return null;
        })
        .then(function (data) {
          if (data && data.ok && Array.isArray(data.entries)) {
            dom.rankCloudStatus.textContent = tr('rank_online');
            renderLeaderboardRows(data.entries, true);
          } else {
            dom.rankCloudStatus.textContent = tr('rank_offline');
            renderLeaderboardRows([], false);
          }
        })
        .catch(function () {
          dom.rankCloudStatus.textContent = tr('rank_offline');
          renderLeaderboardRows([], false);
        });
    }

    function renderLeaderboardRows(cloudEntries, isOnline) {
      var byKey = {};

      // 1. 先载入真实云端玩家记录
      for (var i = 0; i < cloudEntries.length; i++) {
        var ce = cloudEntries[i];
        var ext = {};
        try {
          ext = typeof ce.extra_json === 'string' ? JSON.parse(ce.extra_json) : (ce.extra || {});
        } catch (e) {}
        byKey[ce.entry_key] = {
          entry_key: ce.entry_key,
          display_name: ce.display_name,
          score: Number(ce.score) || 1,
          pavilionStage: Number(ext.pavilionStage) || 0,
          isMe: ce.entry_key === meta.playerId,
          isCloud: true
        };
      }

      // 2. 确保当前玩家本人最新战绩在榜
      byKey[meta.playerId] = {
        entry_key: meta.playerId,
        display_name: meta.nickname,
        score: Math.max(unlockedLevel, byKey[meta.playerId] ? byKey[meta.playerId].score : 1),
        pavilionStage: meta.pavilionStage,
        isMe: true,
        isCloud: isOnline
      };

      // 3. 混入鲁班营造司名匠基准榜，让新服与离线态均呈现饱满竞技梯队
      for (var n = 0; n < NPC_MASTERS.length; n++) {
        var npc = NPC_MASTERS[n];
        if (!byKey[npc.entry_key]) {
          byKey[npc.entry_key] = {
            entry_key: npc.entry_key,
            display_name: I18n ? I18n.getNpcMasterName(npc.entry_key, npc.display_name) : npc.display_name,
            score: npc.score,
            pavilionStage: npc.pavilionStage,
            isMe: false,
            isNpc: true
          };
        }
      }

      var merged = Object.keys(byKey).map(function (k) {
        return byKey[k];
      });
      merged.sort(function (a, b) {
        if (b.score !== a.score) return b.score - a.score;
        if (b.pavilionStage !== a.pavilionStage) return b.pavilionStage - a.pavilionStage;
        return a.isMe ? -1 : 1;
      });

      var myRank = 1;
      for (var r = 0; r < merged.length; r++) {
        if (merged[r].isMe) {
          myRank = r + 1;
          break;
        }
      }

      dom.rankMyStrip.textContent = tr('rank_my_strip', {
        nick: meta.nickname,
        rank: myRank,
        lv: unlockedLevel,
        stage: meta.pavilionStage
      });

      dom.rankList.innerHTML = '';
      var topList = merged.slice(0, 15);
      for (var idx = 0; idx < topList.length; idx++) {
        var rowItem = topList[idx];
        var rowEl = document.createElement('div');
        rowEl.className = 'rank-row' + (rowItem.isMe ? ' is-me' : '');

        var medal = idx === 0 ? '🥇' : idx === 1 ? '🥈' : idx === 2 ? '🥉' : String(idx + 1);
        var stageTitle = rowItem.pavilionStage >= 6
          ? tr('rank_stage_max')
          : rowItem.pavilionStage > 0
            ? tr('rank_stage_n', { stage: rowItem.pavilionStage })
            : tr('rank_stage_0');
        var tagLabel = rowItem.isMe ? tr('rank_tag_me') : (rowItem.isCloud ? tr('rank_tag_cloud') : '');

        rowEl.innerHTML =
          '<div class="rank-pos">' + medal + '</div>' +
          '<div class="rank-user">' +
            '<div class="rank-name"></div>' +
            '<div class="rank-meta">' + stageTitle + tagLabel + '</div>' +
          '</div>' +
          '<div class="rank-score">' + tr('rank_score_lv', { lv: rowItem.score }) + '</div>';

        rowEl.querySelector('.rank-name').textContent = rowItem.display_name;
        dom.rankList.appendChild(rowEl);
      }
    }

    // ========================================================================
    // 粒子、碎木片与浮动文字特效系统
    // ========================================================================
    function spawnSparkBurst(x, y, color, count) {
      for (var i = 0; i < count; i++) {
        var ang = (Math.PI * 2 * i) / count + Math.random() * 0.5;
        var spd = 45 + Math.random() * 115;
        state.particles.push({
          x: x,
          y: y,
          vx: Math.cos(ang) * spd,
          vy: Math.sin(ang) * spd - 24,
          r: 2.2 + Math.random() * 2.6,
          color: color,
          life: 0.36 + Math.random() * 0.22,
          maxLife: 0.58
        });
      }
    }

    function spawnDustBurst(x, y, count) {
      for (var i = 0; i < count; i++) {
        state.particles.push({
          x: x + (Math.random() - 0.5) * 60,
          y: y,
          vx: (Math.random() - 0.5) * 90,
          vy: -35 - Math.random() * 65,
          r: 2.5 + Math.random() * 3,
          color: 'rgba(226, 188, 140, 0.85)',
          life: 0.35 + Math.random() * 0.2,
          maxLife: 0.55
        });
      }
    }

    function spawnPlateShatterShards(x, y, fillStyle, edgeColor, count) {
      for (var i = 0; i < count; i++) {
        var ang = (Math.PI * 2 * i) / count + (Math.random() - 0.5) * 0.35;
        var spd = 95 + Math.random() * 180;
        state.shards.push({
          x: x + (Math.random() - 0.5) * 24,
          y: y + (Math.random() - 0.5) * 24,
          vx: Math.cos(ang) * spd,
          vy: Math.sin(ang) * spd - 60,
          rot: Math.random() * Math.PI * 2,
          omega: (Math.random() - 0.5) * 12,
          w: 12 + Math.random() * 14,
          h: 8 + Math.random() * 10,
          fill: fillStyle,
          edge: edgeColor,
          life: 0.58 + Math.random() * 0.2
        });
      }
    }

    function spawnFloatingText(x, y, text, color, size) {
      state.floatingTexts.push({
        x: Physics.clamp(x, 62, LOGICAL_W - 62),
        y: y,
        text: text,
        color: color || '#fff',
        size: size || 12,
        life: 0.88,
        maxLife: 0.88
      });
    }

    // ========================================================================
    // 520关分段选关面板渲染（严格按通关解锁，绝不跳关）
    // ========================================================================
    var LEVELS_PER_PAGE = 50;

    function renderLevelGridPage(pageIdx) {
      var totalPages = Math.max(1, Math.ceil(Levels.TOTAL_LEVELS / LEVELS_PER_PAGE));
      state.levelPage = Physics.clamp(pageIdx, 0, totalPages - 1);
      var startLv = state.levelPage * LEVELS_PER_PAGE + 1;
      var endLv = Math.min(Levels.TOTAL_LEVELS, startLv + LEVELS_PER_PAGE - 1);

      dom.levelModalTitle.textContent = tr('level_modal_title', { total: Levels.TOTAL_LEVELS });
      dom.levelUnlockSummary.textContent = tr('level_unlock_summary', {
        unlocked: unlockedLevel,
        total: Levels.TOTAL_LEVELS
      });
      dom.levelPageLabel.textContent = tr('level_page_range', { start: startLv, end: endLv });
      dom.btnLevelPrevPage.disabled = state.levelPage <= 0;
      dom.btnLevelNextPage.disabled = state.levelPage >= totalPages - 1;

      dom.levelGrid.innerHTML = '';
      for (var lv = startLv; lv <= endLv; lv++) {
        var btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'lv-cell';
        var isUnlocked = lv <= unlockedLevel;
        var lvMeta = Levels.getLevelMeta(lv);
        if (clearedMap[lv]) btn.classList.add('lv-cleared');
        if (lv === currentLevelNum) btn.classList.add('lv-current');
        if (!isUnlocked) btn.classList.add('lv-locked');
        if (lvMeta.tier === 'hard') btn.classList.add('lv-hard');
        if (lvMeta.tier === 'super_hard') btn.classList.add('lv-super-hard');

        var numSpan = document.createElement('span');
        numSpan.textContent = String(lv);
        btn.appendChild(numSpan);

        var starSpan = document.createElement('span');
        starSpan.className = 'lv-cell-star';
        if (clearedMap[lv]) {
          starSpan.textContent = clearedMap[lv] >= 3 ? '★★★' : '★★☆';
        } else if (isUnlocked) {
          starSpan.textContent = tr('level_playable');
        } else {
          starSpan.textContent = '🔒';
        }
        btn.appendChild(starSpan);

        if (lvMeta.tier === 'super_hard' || lvMeta.tier === 'hard') {
          var bossDot = document.createElement('span');
          bossDot.className = 'lv-boss-dot';
          bossDot.textContent = lvMeta.tier === 'super_hard' ? '💀' : '🔥';
          btn.appendChild(bossDot);
        }

        (function (targetLv, canPlay) {
          btn.addEventListener('click', function () {
            if (!canPlay) {
              showToast(tr('toast_locked_target', { unlocked: unlockedLevel, target: targetLv }), 1700);
              return;
            }
            startLevel(targetLv);
          });
        })(lv, isUnlocked);

        dom.levelGrid.appendChild(btn);
      }
    }

    function openLevelSelectModal() {
      var initialPage = Math.floor((currentLevelNum - 1) / LEVELS_PER_PAGE);
      renderLevelGridPage(initialPage);
      dom.levelModal.classList.remove('hidden');
    }

    // ========================================================================
    // 高精细度主舞台 Canvas 2D 渲染管线
    // ========================================================================
    function createWoodBackboardTexture(w, h) {
      var off = document.createElement('canvas');
      off.width = w;
      off.height = h;
      var octx = off.getContext('2d');

      var bgGrad = octx.createLinearGradient(0, 0, 0, h);
      bgGrad.addColorStop(0, '#5a3922');
      bgGrad.addColorStop(0.5, '#4c2f1b');
      bgGrad.addColorStop(1, '#3d2414');
      octx.fillStyle = bgGrad;
      octx.fillRect(0, 0, w, h);

      octx.strokeStyle = 'rgba(28, 15, 7, 0.22)';
      octx.lineWidth = 1.2;
      for (var y = 6; y < h; y += 9) {
        octx.beginPath();
        for (var x = 0; x <= w; x += 18) {
          var wave = Math.sin(x * 0.025 + y * 0.11) * 2.8;
          if (x === 0) octx.moveTo(x, y + wave);
          else octx.lineTo(x, y + wave);
        }
        octx.stroke();
      }

      var radGrad = octx.createRadialGradient(w * 0.5, h * 0.46, 30, w * 0.5, h * 0.5, w * 0.72);
      radGrad.addColorStop(0, 'rgba(255, 224, 178, 0.08)');
      radGrad.addColorStop(1, 'rgba(12, 6, 3, 0.36)');
      octx.fillStyle = radGrad;
      octx.fillRect(0, 0, w, h);
      return off;
    }

    function drawRoundedRectPath(c, x, y, w, h, r) {
      var cr = Math.min(r, w * 0.5, h * 0.5);
      c.beginPath();
      c.moveTo(x + cr, y);
      c.lineTo(x + w - cr, y);
      c.arcTo(x + w, y, x + w, y + cr, cr);
      c.lineTo(x + w, y + h - cr);
      c.arcTo(x + w, y + h, x + w - cr, y + h, cr);
      c.lineTo(x + cr, y + h);
      c.arcTo(x, y + h, x, y + h - cr, cr);
      c.lineTo(x, y + cr);
      c.arcTo(x, y, x + cr, y, cr);
      c.closePath();
    }

    function renderTargetConveyor() {
      drawRoundedRectPath(ctx, 14, 6, 362, 78, 14);
      ctx.fillStyle = 'rgba(22, 13, 8, 0.62)';
      ctx.fill();
      ctx.strokeStyle = 'rgba(246, 198, 126, 0.2)';
      ctx.lineWidth = 1;
      ctx.stroke();

      var nextBox = state.boxQueue[state.activeBoxIdx + 1];
      var remainAfterNext = Math.max(0, state.boxQueue.length - state.activeBoxIdx - 2);
      if (nextBox) {
        var nx = NEXT_BOX_RECT.x;
        var ny = NEXT_BOX_RECT.y;
        var nw = NEXT_BOX_RECT.w;
        var nh = NEXT_BOX_RECT.h;
        var nCol = Levels.SCREW_COLORS[nextBox.color];

        drawRoundedRectPath(ctx, nx, ny, nw, nh, 11);
        ctx.fillStyle = 'rgba(38, 24, 15, 0.85)';
        ctx.fill();
        ctx.strokeStyle = nCol.hex;
        ctx.lineWidth = 1.6;
        ctx.stroke();

        ctx.fillStyle = 'rgba(255, 240, 218, 0.8)';
        ctx.font = 'bold 10px sans-serif';
        ctx.textAlign = 'left';
        ctx.fillText(tr('box_next', { color: colorLabel(nextBox.color) }), nx + 10, ny + 16);

        if (remainAfterNext > 0) {
          ctx.fillStyle = '#fde68a';
          ctx.font = 'bold 10px sans-serif';
          ctx.textAlign = 'right';
          ctx.fillText(tr('box_more', { n: remainAfterNext }), nx + nw - 8, ny + 16);
        }

        for (var ns = 0; ns < 3; ns++) {
          var sx = nx + 32 + ns * 35;
          var sy = ny + 37;
          ctx.beginPath();
          ctx.arc(sx, sy, 9.5, 0, Math.PI * 2);
          ctx.fillStyle = 'rgba(12, 7, 4, 0.68)';
          ctx.fill();
          ctx.strokeStyle = nCol.light;
          ctx.lineWidth = 1.2;
          ctx.stroke();
          if (ns < nextBox.filled) {
            drawMetallicScrew(sx, sy, 8.5, nextBox.color, 0, false);
          }
        }
      } else if (state.activeBoxIdx < state.boxQueue.length) {
        ctx.fillStyle = 'rgba(253, 230, 138, 0.65)';
        ctx.font = 'bold 11px sans-serif';
        ctx.textAlign = 'center';
        ctx.fillText(tr('box_final'), NEXT_BOX_RECT.x + NEXT_BOX_RECT.w * 0.5, 50);
      }

      var activeBox = state.boxQueue[state.activeBoxIdx];
      if (activeBox) {
        var slideX = activeBox.slideOffset || 0;
        var bx = ACTIVE_BOX_RECT.x + slideX;
        var by = ACTIVE_BOX_RECT.y;
        var bw = ACTIVE_BOX_RECT.w;
        var bh = ACTIVE_BOX_RECT.h;
        var aCol = Levels.SCREW_COLORS[activeBox.color];

        drawRoundedRectPath(ctx, bx, by + 3, bw, bh, 13);
        ctx.fillStyle = aCol.rim;
        ctx.fill();

        var boxGrad = ctx.createLinearGradient(bx, by, bx, by + bh);
        boxGrad.addColorStop(0, aCol.hex);
        boxGrad.addColorStop(1, aCol.dark);
        drawRoundedRectPath(ctx, bx, by, bw, bh, 13);
        ctx.fillStyle = boxGrad;
        ctx.fill();
        ctx.strokeStyle = aCol.light;
        ctx.lineWidth = 1.8;
        ctx.stroke();

        drawRoundedRectPath(ctx, bx + bw * 0.5 - 24, by - 3, 48, 7, 3);
        ctx.fillStyle = '#fbbf24';
        ctx.fill();

        ctx.fillStyle = '#ffffff';
        ctx.font = 'bold 11px sans-serif';
        ctx.textAlign = 'left';
        ctx.fillText(tr('box_target', { color: colorLabel(activeBox.color) }), bx + 12, by + 18);

        ctx.textAlign = 'right';
        ctx.fillStyle = '#fef08a';
        ctx.fillText(activeBox.filled + ' / 3', bx + bw - 12, by + 18);

        for (var s = 0; s < 3; s++) {
          var pos = getActiveBoxSlotPos(s);
          var px = pos.x + slideX;
          var py = pos.y;
          ctx.beginPath();
          ctx.arc(px, py, 15, 0, Math.PI * 2);
          ctx.fillStyle = 'rgba(15, 8, 4, 0.58)';
          ctx.fill();
          ctx.strokeStyle = 'rgba(255, 255, 255, 0.45)';
          ctx.lineWidth = 1.3;
          ctx.stroke();

          if (s < activeBox.filled) {
            drawMetallicScrew(px, py, 13, activeBox.color, s * 0.5, false);
          }
        }
      }

      for (var o = 0; o < state.outgoingBoxes.length; o++) {
        var ob = state.outgoingBoxes[o];
        var oCol = Levels.SCREW_COLORS[ob.color];
        ctx.save();
        ctx.globalAlpha = Math.max(0, ob.alpha);
        ctx.translate(ob.x + ACTIVE_BOX_RECT.w * 0.5, ob.y + ACTIVE_BOX_RECT.h * 0.5);
        ctx.scale(ob.scale, ob.scale);
        drawRoundedRectPath(ctx, -ACTIVE_BOX_RECT.w * 0.5, -ACTIVE_BOX_RECT.h * 0.5, ACTIVE_BOX_RECT.w, ACTIVE_BOX_RECT.h, 13);
        ctx.fillStyle = oCol.hex;
        ctx.fill();
        ctx.strokeStyle = '#fde68a';
        ctx.lineWidth = 2.5;
        ctx.stroke();
        ctx.fillStyle = '#fef08a';
        ctx.font = 'bold 16px sans-serif';
        ctx.textAlign = 'center';
        ctx.fillText(tr('box_sealed'), 0, 6);
        ctx.restore();
      }
    }

    function renderBufferAndTray() {
      var occupied = countOccupiedBufferSlots();
      var nearFull = occupied >= state.bufferCapacity - 1;

      drawRoundedRectPath(ctx, 16, 90, 358, 44, 12);
      ctx.fillStyle = nearFull ? 'rgba(127, 29, 29, 0.72)' : 'rgba(52, 31, 18, 0.9)';
      ctx.fill();
      ctx.strokeStyle = nearFull ? '#f87171' : 'rgba(246, 198, 126, 0.36)';
      ctx.lineWidth = nearFull ? 1.8 : 1.2;
      ctx.stroke();

      for (var i = 0; i < 7; i++) {
        var pos = getBufferSlotPos(i);
        if (i < state.bufferCapacity) {
          ctx.beginPath();
          ctx.arc(pos.x, pos.y, 15.5, 0, Math.PI * 2);
          ctx.fillStyle = '#180e08';
          ctx.fill();
          ctx.strokeStyle = nearFull ? '#fca5a5' : '#d97706';
          ctx.lineWidth = 2;
          ctx.stroke();

          ctx.beginPath();
          ctx.arc(pos.x, pos.y, 9, 0, Math.PI * 2);
          ctx.fillStyle = '#0c0704';
          ctx.fill();

          var item = state.bufferSlots[i];
          if (item && item.state === 'landed') {
            drawMetallicScrew(pos.x, pos.y, 13, item.color, i * 0.4, false);
          }
        } else {
          ctx.save();
          ctx.setLineDash([3, 3]);
          ctx.beginPath();
          ctx.arc(pos.x, pos.y, 14.5, 0, Math.PI * 2);
          ctx.fillStyle = 'rgba(20, 12, 7, 0.45)';
          ctx.fill();
          ctx.strokeStyle = 'rgba(251, 191, 36, 0.5)';
          ctx.lineWidth = 1.4;
          ctx.stroke();
          ctx.restore();

          ctx.fillStyle = 'rgba(253, 230, 138, 0.82)';
          ctx.font = 'bold 13px sans-serif';
          ctx.textAlign = 'center';
          ctx.fillText('+', pos.x, pos.y + 4.5);
        }
      }

      drawRoundedRectPath(ctx, 22, 139, 346, 26, 8);
      if (state.externalTray.length > 0) {
        ctx.fillStyle = 'rgba(120, 53, 15, 0.62)';
        ctx.fill();
        ctx.strokeStyle = 'rgba(251, 191, 36, 0.55)';
        ctx.lineWidth = 1;
        ctx.stroke();

        for (var t = 0; t < state.externalTray.length; t++) {
          var tEntry = state.externalTray[t];
          if (tEntry.state === 'landed') {
            var tp = getExternalTraySlotPos(t, state.externalTray.length);
            drawMetallicScrew(tp.x, tp.y - 2, 10.5, tEntry.color, t * 0.3, false);
          }
        }
      } else if (nearFull || state.hammerMode) {
        ctx.fillStyle = 'rgba(26, 15, 9, 0.56)';
        ctx.fill();
        ctx.fillStyle = nearFull ? '#fca5a5' : '#fde68a';
        ctx.font = 'bold 10.5px sans-serif';
        ctx.textAlign = 'center';
        ctx.fillText(
          nearFull
            ? tr('buf_near_full', { left: state.bufferCapacity - occupied })
            : tr('toast_hammer_pick'),
          195,
          156
        );
      } else {
        // Clean woodworker bench inlay ticks instead of instructional prose
        ctx.fillStyle = 'rgba(26, 15, 9, 0.34)';
        ctx.fill();
        ctx.strokeStyle = 'rgba(210, 174, 124, 0.16)';
        ctx.lineWidth = 1;
        for (var tx = 44; tx <= 346; tx += 18) {
          ctx.beginPath();
          ctx.moveTo(tx, 149);
          ctx.lineTo(tx, tx % 36 === 0 ? 156 : 153);
          ctx.stroke();
        }
      }
    }

    function renderBackboardAndBaseHoles() {
      var bx = 17;
      var by = 171;
      var bw = 356;
      var bh = 424;

      drawRoundedRectPath(ctx, bx - 3, by - 3, bw + 6, bh + 8, 18);
      ctx.fillStyle = '#1b0f08';
      ctx.fill();

      ctx.save();
      drawRoundedRectPath(ctx, bx, by, bw, bh, 15);
      ctx.clip();
      ctx.drawImage(woodBgCanvas, bx, by, bw, bh);
      ctx.restore();

      drawRoundedRectPath(ctx, bx, by, bw, bh, 15);
      ctx.strokeStyle = '#855834';
      ctx.lineWidth = 2.5;
      ctx.stroke();

      var corners = [
        [bx + 12, by + 12],
        [bx + bw - 12, by + 12],
        [bx + 12, by + bh - 12],
        [bx + bw - 12, by + bh - 12]
      ];
      for (var c = 0; c < corners.length; c++) {
        ctx.beginPath();
        ctx.arc(corners[c][0], corners[c][1], 4, 0, Math.PI * 2);
        ctx.fillStyle = '#d97706';
        ctx.fill();
        ctx.strokeStyle = '#fef08a';
        ctx.lineWidth = 0.8;
        ctx.stroke();
      }

      for (var i = 0; i < state.baseHoles.length; i++) {
        var h = state.baseHoles[i];
        ctx.beginPath();
        ctx.arc(h.x, h.y, 8.8, 0, Math.PI * 2);
        ctx.fillStyle = '#24140b';
        ctx.fill();
        ctx.strokeStyle = 'rgba(214, 162, 102, 0.35)';
        ctx.lineWidth = 1.2;
        ctx.stroke();

        ctx.beginPath();
        ctx.arc(h.x, h.y + 1, 5.5, 0, Math.PI * 2);
        ctx.fillStyle = '#0f0804';
        ctx.fill();
      }
    }

    function renderLayeredPlatesAndScrews() {
      var plates = physicsWorld.plates;
      var screws = physicsWorld.screws;
      var maxLayer = 0;
      for (var i = 0; i < plates.length; i++) {
        if (plates[i].layer > maxLayer) maxLayer = plates[i].layer;
      }

      for (var layer = 0; layer <= maxLayer; layer++) {
        for (var pIdx = 0; pIdx < plates.length; pIdx++) {
          var plate = plates[pIdx];
          if (plate.layer !== layer || plate.state === 'gone') continue;
          drawSinglePlate(plate);
        }

        for (var sIdx = 0; sIdx < screws.length; sIdx++) {
          var screw = screws[sIdx];
          if (screw.layer !== layer || screw.state !== 'pinned') continue;
          var sPlate = physicsWorld.plateById[screw.plateId];
          if (isMortisePin(screw, sPlate)) {
            var mAngle = getMortiseSlotAngle(screw, sPlate);
            var kick = screw.shakeTimer > 0 ? Math.sin(screw.shakeTimer * 52) * 4.5 : 0;
            drawMortisePin(
              screw.x + Math.cos(mAngle) * kick,
              screw.y + Math.sin(mAngle) * kick,
              screw.radius,
              screw.color,
              mAngle,
              screw.occluded
            );
          } else {
            var shakeX = screw.shakeTimer > 0 ? Math.sin(screw.shakeTimer * 62) * 4.2 : 0;
            drawMetallicScrew(screw.x + shakeX, screw.y, screw.radius, screw.color, screw.spinAngle, screw.occluded);
          }
        }
      }
    }

    function tracePlateWithHolesPath(plate) {
      ctx.beginPath();
      plate.geom.traceContour(ctx);
      for (var i = 0; i < plate.holes.length; i++) {
        var h = plate.holes[i];
        ctx.moveTo(h.lx + 9.2, h.ly);
        ctx.arc(h.lx, h.ly, 9.2, 0, Math.PI * 2, true);
      }
    }

    function drawSinglePlate(plate) {
      var mat = Levels.LAYER_MATERIALS[plate.layer % Levels.LAYER_MATERIALS.length];
      ctx.save();
      if (plate.state === 'falling' && typeof plate.fallAlpha === 'number') {
        ctx.globalAlpha = Math.max(0, plate.fallAlpha);
      }

      ctx.save();
      ctx.translate(plate.x, plate.y + 4 + plate.layer * 1.6);
      ctx.rotate(plate.angle);
      tracePlateWithHolesPath(plate);
      ctx.fillStyle = 'rgba(8, 4, 2, 0.34)';
      ctx.fill('evenodd');
      ctx.restore();

      ctx.save();
      ctx.translate(plate.x, plate.y + 3);
      ctx.rotate(plate.angle);
      tracePlateWithHolesPath(plate);
      ctx.fillStyle = mat.edge;
      ctx.fill('evenodd');
      ctx.restore();

      ctx.translate(plate.x, plate.y);
      ctx.rotate(plate.angle);
      tracePlateWithHolesPath(plate);
      ctx.fillStyle = mat.fill;
      ctx.fill('evenodd');

      ctx.save();
      ctx.clip('evenodd');
      var br = plate.geom.boundRadius;
      if (mat.kind === 'wood') {
        ctx.strokeStyle = mat.grain;
        ctx.lineWidth = 1.4;
        for (var gy = -br; gy <= br; gy += 8) {
          ctx.beginPath();
          ctx.moveTo(-br, gy);
          ctx.quadraticCurveTo(0, gy + (gy % 16 === 0 ? 3.5 : -3.5), br, gy);
          ctx.stroke();
        }
      } else {
        var sheen = ctx.createLinearGradient(-br, -br, br, br);
        sheen.addColorStop(0, 'rgba(255,255,255,0.28)');
        sheen.addColorStop(0.42, 'rgba(255,255,255,0.03)');
        sheen.addColorStop(0.55, 'rgba(255,255,255,0.24)');
        sheen.addColorStop(1, 'rgba(255,255,255,0.04)');
        ctx.fillStyle = sheen;
        ctx.fillRect(-br, -br, br * 2, br * 2);
      }
      ctx.restore();

      ctx.beginPath();
      plate.geom.traceContour(ctx);
      if (plate.hoverHighlight > 0) {
        ctx.strokeStyle = '#f87171';
        ctx.lineWidth = 3.2;
      } else {
        ctx.strokeStyle = state.hammerMode ? '#fde047' : mat.highlight;
        ctx.lineWidth = state.hammerMode ? 2.4 : 1.5;
      }
      ctx.stroke();

      for (var k = 0; k < plate.holes.length; k++) {
        var hole = plate.holes[k];
        if (currentLevelNum >= 2 && mat.kind === 'wood' && plate.layer >= 1 && plate.holes.length >= 2 && k === 0) {
          // Carved mortise slot groove for sliding wooden dovetail pin
          var gAng = Math.atan2(hole.ly - plate.holes[1].ly, hole.lx - plate.holes[1].lx);
          ctx.save();
          ctx.translate(hole.lx, hole.ly);
          ctx.rotate(gAng);
          drawRoundedRectPath(ctx, -10, -5.5, 28, 11, 4);
          ctx.fillStyle = 'rgba(28, 15, 7, 0.56)';
          ctx.fill();
          ctx.strokeStyle = 'rgba(232, 200, 150, 0.32)';
          ctx.lineWidth = 1;
          ctx.stroke();
          ctx.restore();
        } else {
          ctx.beginPath();
          ctx.arc(hole.lx, hole.ly, 10.2, 0, Math.PI * 2);
          ctx.strokeStyle = 'rgba(55, 34, 18, 0.55)';
          ctx.lineWidth = 1.6;
          ctx.stroke();
        }
      }

      ctx.restore();
    }

    function drawMortisePin(x, y, radius, colorIdx, slotAngle, isOccluded) {
      var col = Levels.SCREW_COLORS[colorIdx % Levels.SCREW_COLORS.length];
      ctx.save();
      ctx.translate(x, y);
      ctx.rotate(slotAngle);
      if (isOccluded) ctx.globalAlpha = 0.52;

      // Cast wood shadow
      drawRoundedRectPath(ctx, -radius * 0.85, -radius * 0.62 + 2.2, radius * 2.15, radius * 1.24, 4);
      ctx.fillStyle = 'rgba(10, 5, 2, 0.42)';
      ctx.fill();

      // Carved dovetail hardwood pin body
      var wGrad = ctx.createLinearGradient(0, -radius * 0.62, 0, radius * 0.62);
      wGrad.addColorStop(0, '#DFBE8C');
      wGrad.addColorStop(0.55, '#B78852');
      wGrad.addColorStop(1, '#7A512B');
      drawRoundedRectPath(ctx, -radius * 0.85, -radius * 0.62, radius * 2.15, radius * 1.24, 4);
      ctx.fillStyle = wGrad;
      ctx.fill();
      ctx.strokeStyle = '#5B3A1D';
      ctx.lineWidth = 1.2;
      ctx.stroke();

      // Mineral lacquer color inlay so color matching stays instantaneous
      drawRoundedRectPath(ctx, -radius * 0.58, -radius * 0.38, radius * 1.16, radius * 0.76, 3);
      ctx.fillStyle = col.hex;
      ctx.fill();
      ctx.strokeStyle = col.light;
      ctx.lineWidth = 1.1;
      ctx.stroke();

      // Carved directional pull notch
      ctx.beginPath();
      ctx.moveTo(radius * 0.78, -radius * 0.28);
      ctx.lineTo(radius * 1.05, 0);
      ctx.lineTo(radius * 0.78, radius * 0.28);
      ctx.strokeStyle = '#F7E7C6';
      ctx.lineWidth = 1.6;
      ctx.lineCap = 'round';
      ctx.lineJoin = 'round';
      ctx.stroke();

      if (isOccluded) {
        ctx.globalAlpha = 0.78;
        ctx.setLineDash([2.5, 2.5]);
        drawRoundedRectPath(ctx, -radius * 0.96, -radius * 0.74, radius * 2.36, radius * 1.48, 5);
        ctx.strokeStyle = 'rgba(255,255,255,0.58)';
        ctx.lineWidth = 1.1;
        ctx.stroke();
      }
      ctx.restore();
    }

    function drawMetallicScrew(x, y, radius, colorIdx, spinAngle, isOccluded) {
      var col = Levels.SCREW_COLORS[colorIdx % Levels.SCREW_COLORS.length];
      ctx.save();
      ctx.translate(x, y);

      if (isOccluded) {
        ctx.globalAlpha = 0.52;
      }

      ctx.beginPath();
      ctx.arc(0, 2, radius + 1.2, 0, Math.PI * 2);
      ctx.fillStyle = 'rgba(0, 0, 0, 0.42)';
      ctx.fill();

      ctx.beginPath();
      ctx.arc(0, 0, radius, 0, Math.PI * 2);
      ctx.fillStyle = col.rim;
      ctx.fill();

      var grad = ctx.createRadialGradient(-radius * 0.34, -radius * 0.36, radius * 0.1, 0, 0, radius * 0.95);
      grad.addColorStop(0, col.light);
      grad.addColorStop(0.48, col.hex);
      grad.addColorStop(1, col.dark);
      ctx.beginPath();
      ctx.arc(0, 0, radius * 0.88, 0, Math.PI * 2);
      ctx.fillStyle = grad;
      ctx.fill();

      ctx.beginPath();
      ctx.arc(0, 0, radius * 0.74, -Math.PI * 0.82, -Math.PI * 0.22);
      ctx.strokeStyle = 'rgba(255, 255, 255, 0.62)';
      ctx.lineWidth = 1.5;
      ctx.lineCap = 'round';
      ctx.stroke();

      ctx.save();
      ctx.rotate(spinAngle || 0);
      ctx.strokeStyle = 'rgba(22, 10, 6, 0.74)';
      ctx.fillStyle = 'rgba(22, 10, 6, 0.74)';
      ctx.lineWidth = Math.max(2, radius * 0.2);
      ctx.lineCap = 'round';

      var sr = radius * 0.44;
      if (col.drive === 'cross') {
        ctx.beginPath();
        ctx.moveTo(-sr, 0);
        ctx.lineTo(sr, 0);
        ctx.moveTo(0, -sr);
        ctx.lineTo(0, sr);
        ctx.stroke();
      } else if (col.drive === 'hex') {
        ctx.beginPath();
        for (var h = 0; h < 6; h++) {
          var ha = (Math.PI / 3) * h;
          var hx = Math.cos(ha) * sr;
          var hy = Math.sin(ha) * sr;
          if (h === 0) ctx.moveTo(hx, hy);
          else ctx.lineTo(hx, hy);
        }
        ctx.closePath();
        ctx.fill();
      } else if (col.drive === 'star') {
        for (var st = 0; st < 3; st++) {
          var sa = (Math.PI / 3) * st;
          ctx.beginPath();
          ctx.moveTo(-Math.cos(sa) * sr, -Math.sin(sa) * sr);
          ctx.lineTo(Math.cos(sa) * sr, Math.sin(sa) * sr);
          ctx.stroke();
        }
      } else if (col.drive === 'square') {
        ctx.fillRect(-sr * 0.72, -sr * 0.72, sr * 1.44, sr * 1.44);
      } else if (col.drive === 'tri') {
        ctx.beginPath();
        ctx.moveTo(0, -sr);
        ctx.lineTo(sr * 0.88, sr * 0.62);
        ctx.lineTo(-sr * 0.88, sr * 0.62);
        ctx.closePath();
        ctx.fill();
      } else if (col.drive === 'torx') {
        ctx.beginPath();
        ctx.arc(0, 0, sr * 0.68, 0, Math.PI * 2);
        ctx.stroke();
      } else {
        ctx.beginPath();
        ctx.moveTo(-sr, -sr * 0.34);
        ctx.lineTo(sr, -sr * 0.34);
        ctx.moveTo(-sr, sr * 0.34);
        ctx.lineTo(sr, sr * 0.34);
        ctx.stroke();
      }
      ctx.restore();

      if (isOccluded) {
        ctx.globalAlpha = 0.82;
        ctx.setLineDash([2.5, 2.5]);
        ctx.beginPath();
        ctx.arc(0, 0, radius + 1.5, 0, Math.PI * 2);
        ctx.strokeStyle = 'rgba(255, 255, 255, 0.55)';
        ctx.lineWidth = 1.1;
        ctx.stroke();
      }

      ctx.restore();
    }

    function renderForegroundEffects() {
      for (var i = 0; i < state.shards.length; i++) {
        var sh = state.shards[i];
        ctx.save();
        ctx.globalAlpha = Math.min(1, sh.life * 2);
        ctx.translate(sh.x, sh.y);
        ctx.rotate(sh.rot);
        ctx.fillStyle = sh.fill;
        ctx.strokeStyle = sh.edge;
        ctx.lineWidth = 1.2;
        ctx.fillRect(-sh.w * 0.5, -sh.h * 0.5, sh.w, sh.h);
        ctx.strokeRect(-sh.w * 0.5, -sh.h * 0.5, sh.w, sh.h);
        ctx.restore();
      }

      for (var spIdx = 0; spIdx < state.slidingPins.length; spIdx++) {
        var sp = state.slidingPins[spIdx];
        var ease = 1 - Math.pow(1 - Math.min(1, sp.t), 3);
        ctx.save();
        ctx.globalAlpha = Math.max(0, 1 - sp.t * 0.85);
        drawMortisePin(
          sp.x + Math.cos(sp.angle) * (ease * 22),
          sp.y + Math.sin(sp.angle) * (ease * 22),
          sp.radius,
          sp.color,
          sp.angle,
          false
        );
        ctx.restore();
      }

      for (var f = 0; f < state.flyingScrews.length; f++) {
        var fs = state.flyingScrews[f];
        ctx.save();
        ctx.translate(fs.x, fs.y);
        ctx.scale(fs.scale, fs.scale);
        drawMetallicScrew(0, 0, 13.5, fs.color, fs.spin, false);
        ctx.restore();
      }

      for (var p = 0; p < state.particles.length; p++) {
        var pt = state.particles[p];
        ctx.save();
        ctx.globalAlpha = Math.max(0, pt.life / pt.maxLife);
        ctx.beginPath();
        ctx.arc(pt.x, pt.y, pt.r, 0, Math.PI * 2);
        ctx.fillStyle = pt.color;
        ctx.fill();
        ctx.restore();
      }

      for (var t = 0; t < state.floatingTexts.length; t++) {
        var ft = state.floatingTexts[t];
        ctx.save();
        ctx.globalAlpha = Math.max(0, Math.min(1, (ft.life / ft.maxLife) * 1.4));
        ctx.font = 'bold ' + ft.size + 'px sans-serif';
        ctx.textAlign = 'center';
        ctx.lineWidth = 3;
        ctx.strokeStyle = 'rgba(15, 8, 4, 0.88)';
        ctx.strokeText(ft.text, ft.x, ft.y);
        ctx.fillStyle = ft.color;
        ctx.fillText(ft.text, ft.x, ft.y);
        ctx.restore();
      }
    }

    // ========================================================================
    // 主更新与动画循环 (60fps)
    // ========================================================================
    function updateFrame(dt) {
      state.cyAnimTime += dt;
      for (var cp = state.cyParticles.length - 1; cp >= 0; cp--) {
        var item = state.cyParticles[cp];
        item.vy += 90 * dt;
        item.x += item.vx * dt;
        item.y += item.vy * dt;
        item.life -= dt;
        if (item.life <= 0) state.cyParticles.splice(cp, 1);
      }

      if (state.adSession) {
        state.adSession.elapsed += dt;
        var remain = Math.max(0, state.adSession.duration - state.adSession.elapsed);
        var pct = Math.min(100, (state.adSession.elapsed / state.adSession.duration) * 100);
        dom.adProgressBar.style.width = pct.toFixed(1) + '%';
        dom.adCountdownText.textContent = tr('ad_countdown', { sec: Math.ceil(remain) });
        if (state.adSession.elapsed >= state.adSession.duration) {
          finishAdAndGrantReward();
        }
        return;
      }

      physicsWorld.step(dt);

      for (var hp = 0; hp < physicsWorld.plates.length; hp++) {
        if (physicsWorld.plates[hp].hoverHighlight > 0) {
          physicsWorld.plates[hp].hoverHighlight = Math.max(0, physicsWorld.plates[hp].hoverHighlight - dt);
        }
      }

      if (state.comboTimer > 0) {
        state.comboTimer = Math.max(0, state.comboTimer - dt);
      }
      if (state.shakeTime > 0) {
        state.shakeTime = Math.max(0, state.shakeTime - dt);
      }

      var activeBox = state.boxQueue[state.activeBoxIdx];
      if (activeBox && activeBox.slideOffset > 0) {
        activeBox.slideOffset = Math.max(0, activeBox.slideOffset - dt * 680);
      }
      for (var o = state.outgoingBoxes.length - 1; o >= 0; o--) {
        var ob = state.outgoingBoxes[o];
        ob.x += ob.vx * dt;
        ob.y += ob.vy * dt;
        ob.alpha -= dt * 2.4;
        if (ob.alpha <= 0) {
          state.outgoingBoxes.splice(o, 1);
        }
      }

      for (var spUp = state.slidingPins.length - 1; spUp >= 0; spUp--) {
        var spItem = state.slidingPins[spUp];
        spItem.t += dt / spItem.duration;
        if (spItem.t >= 1) state.slidingPins.splice(spUp, 1);
      }

      for (var i = state.flyingScrews.length - 1; i >= 0; i--) {
        var fs = state.flyingScrews[i];
        fs.t += dt / fs.duration;
        fs.spin -= dt * 18;
        if (fs.t >= 1) {
          state.flyingScrews.splice(i, 1);
          if (fs.onArrive) fs.onArrive();
        } else {
          var u = 1 - fs.t;
          fs.x = u * u * fs.x0 + 2 * u * fs.t * fs.cx + fs.t * fs.t * fs.x1;
          fs.y = u * u * fs.y0 + 2 * u * fs.t * fs.cy + fs.t * fs.t * fs.y1;
          fs.scale = 1 + Math.sin(fs.t * Math.PI) * 0.28;
        }
      }

      for (var p = state.particles.length - 1; p >= 0; p--) {
        var pt = state.particles[p];
        pt.vy += 260 * dt;
        pt.x += pt.vx * dt;
        pt.y += pt.vy * dt;
        pt.life -= dt;
        if (pt.life <= 0) state.particles.splice(p, 1);
      }

      for (var s = state.shards.length - 1; s >= 0; s--) {
        var sh = state.shards[s];
        sh.vy += 620 * dt;
        sh.x += sh.vx * dt;
        sh.y += sh.vy * dt;
        sh.rot += sh.omega * dt;
        sh.life -= dt;
        if (sh.life <= 0) state.shards.splice(s, 1);
      }

      for (var t = state.floatingTexts.length - 1; t >= 0; t--) {
        var ft = state.floatingTexts[t];
        ft.y -= 28 * dt;
        ft.life -= dt;
        if (ft.life <= 0) state.floatingTexts.splice(t, 1);
      }
    }

    function findFirstPinnedScrew(predicate) {
      for (var i = physicsWorld.screws.length - 1; i >= 0; i--) {
        var s = physicsWorld.screws[i];
        if (s.state === 'pinned' && predicate(s)) return s;
      }
      return null;
    }

    function renderTutorialOverlay() {
      if (currentLevelNum > 3 || state.winTriggered || state.hammerMode || isAnyModalOpen() || state.adSession) {
        return;
      }

      var targetScrew = null;
      var blockedScrew = null;
      var mainText = '';
      var subText = '';
      var arrowTarget = null;
      var useSpotlight = false;
      var activeBox = state.boxQueue[state.activeBoxIdx];
      var wantCol = activeBox ? activeBox.color : -1;
      var removedCount = state.levelSpec.screws.length - physicsWorld.getRemainingScrewCount();

      if (currentLevelNum === 1) {
        blockedScrew = findFirstPinnedScrew(function (s) { return s.occluded; });
        targetScrew = findFirstPinnedScrew(function (s) { return !s.occluded && s.color === wantCol; }) ||
          findFirstPinnedScrew(function (s) { return !s.occluded; });

        if (state.activeBoxIdx === 0 && removedCount === 0) {
          useSpotlight = true;
          arrowTarget = getActiveBoxSlotPos(0);
          mainText = tr('tut1_step1_main');
          subText = tr('tut1_step1_sub');
        } else if (state.activeBoxIdx === 0) {
          arrowTarget = getActiveBoxSlotPos(Math.min(2, activeBox ? activeBox.assigned : 0));
          mainText = tr('tut1_step2_main');
          subText = tr('tut1_step2_sub', { left: Math.max(1, 3 - (activeBox ? activeBox.assigned : 0)) });
        } else if (state.activeBoxIdx === 1) {
          arrowTarget = getActiveBoxSlotPos(Math.min(2, activeBox ? activeBox.assigned : 0));
          mainText = tr('tut1_step3_main');
          subText = tr('tut1_step3_sub');
        } else {
          arrowTarget = getActiveBoxSlotPos(Math.min(2, activeBox ? activeBox.assigned : 0));
          mainText = tr('tut1_step4_main');
          subText = tr('tut1_step4_sub');
        }
      } else if (currentLevelNum === 2) {
        var topBar = physicsWorld.plateById[4];
        var screw6 = physicsWorld.screwById[6];
        if (topBar && topBar.state === 'pinned') {
          targetScrew = findFirstPinnedScrew(function (s) { return s.plateId === 4 && !s.occluded; });
          blockedScrew = screw6 && screw6.state === 'pinned' && screw6.occluded ? screw6 : null;
          mainText = tr('tut2_step1_main');
          subText = tr('tut2_step1_sub');
        } else if (topBar && topBar.state === 'swinging' && !topBar.swingSettled) {
          mainText = tr('tut2_step2_main');
          subText = tr('tut2_step2_sub');
        } else if (screw6 && screw6.state === 'pinned' && !screw6.occluded) {
          targetScrew = screw6;
          arrowTarget = getActiveBoxSlotPos(Math.min(2, activeBox ? activeBox.assigned : 0));
          mainText = tr('tut2_step3_main');
          subText = tr('tut2_step3_sub');
        } else {
          targetScrew = findFirstPinnedScrew(function (s) { return !s.occluded && s.color === wantCol; }) ||
            findFirstPinnedScrew(function (s) { return !s.occluded; });
          mainText = tr('tut2_step4_main');
          subText = tr('tut2_step4_sub');
        }
      } else if (currentLevelNum === 3) {
        var topTri = physicsWorld.plateById[4];
        if (topTri && topTri.state !== 'gone' && topTri.state !== 'falling') {
          targetScrew = findFirstPinnedScrew(function (s) { return s.plateId === 4 && !s.occluded; });
          arrowTarget = getBufferSlotPos(Math.min(countOccupiedBufferSlots(), state.bufferCapacity - 1));
          mainText = tr('tut3_step1_main');
          subText = tr('tut3_step1_sub');
        } else {
          targetScrew = findFirstPinnedScrew(function (s) { return !s.occluded && s.color === wantCol; }) ||
            findFirstPinnedScrew(function (s) { return !s.occluded; });
          mainText = tr('tut3_step2_main');
          subText = tr('tut3_step2_sub');
        }
      }

      if (!mainText) return;

      var pulse = 0.5 + 0.5 * Math.sin(state.cyAnimTime * 6);

      // 首关首步柔和聚光灯：只照亮目标红螺丝与上方红色目标盒
      if (useSpotlight && targetScrew) {
        ctx.save();
        ctx.fillStyle = 'rgba(8, 4, 2, 0.56)';
        ctx.beginPath();
        ctx.rect(0, 0, LOGICAL_W, LOGICAL_H);
        // 镂空目标盒
        ctx.rect(ACTIVE_BOX_RECT.x - 4, ACTIVE_BOX_RECT.y - 4, ACTIVE_BOX_RECT.w + 8, ACTIVE_BOX_RECT.h + 8);
        // 镂空目标螺丝
        ctx.moveTo(targetScrew.x + 28, targetScrew.y);
        ctx.arc(targetScrew.x, targetScrew.y, 28, 0, Math.PI * 2, true);
        ctx.fill('evenodd');
        ctx.restore();
      }

      if (blockedScrew) {
        ctx.save();
        ctx.setLineDash([4, 3]);
        ctx.beginPath();
        ctx.arc(blockedScrew.x, blockedScrew.y, 17 + pulse * 3, 0, Math.PI * 2);
        ctx.strokeStyle = 'rgba(248, 113, 113, 0.9)';
        ctx.lineWidth = 2;
        ctx.stroke();
        ctx.restore();
      }

      if (arrowTarget && targetScrew) {
        ctx.save();
        ctx.setLineDash([6, 4]);
        ctx.lineDashOffset = -(state.cyAnimTime * 28) % 20;
        ctx.beginPath();
        ctx.moveTo(targetScrew.x, targetScrew.y - 16);
        ctx.quadraticCurveTo(
          (targetScrew.x + arrowTarget.x) * 0.5 - 48,
          (targetScrew.y + arrowTarget.y) * 0.5,
          arrowTarget.x,
          arrowTarget.y + 18
        );
        ctx.strokeStyle = 'rgba(245, 232, 200, 0.85)';
        ctx.lineWidth = 2.2;
        ctx.stroke();
        ctx.restore();
      }

      if (targetScrew) {
        ctx.save();
        ctx.beginPath();
        ctx.arc(targetScrew.x, targetScrew.y, 17 + pulse * 4, 0, Math.PI * 2);
        ctx.strokeStyle = 'rgba(245, 232, 200, 0.90)';
        ctx.lineWidth = 2.2;
        ctx.stroke();
        ctx.setLineDash([4, 4]);
        ctx.beginPath();
        ctx.arc(targetScrew.x, targetScrew.y, 23 + pulse * 5, 0, Math.PI * 2);
        ctx.strokeStyle = 'rgba(245, 232, 200, 0.55)';
        ctx.lineWidth = 1.4;
        ctx.stroke();
        ctx.restore();
      }
    }

    function renderFrame() {
      ctx.setTransform(view.dpr, 0, 0, view.dpr, 0, 0);
      ctx.clearRect(0, 0, view.width, view.height);

      var sx = 0;
      var sy = 0;
      if (state.shakeTime > 0) {
        var amp = state.shakeMag * (state.shakeTime / 0.25);
        sx = (Math.random() - 0.5) * 2 * amp;
        sy = (Math.random() - 0.5) * 2 * amp;
      }

      ctx.save();
      ctx.translate(view.offsetX + sx, view.offsetY + sy);
      ctx.scale(view.scale, view.scale);

      renderTargetConveyor();
      renderBufferAndTray();
      renderBackboardAndBaseHoles();
      renderLayeredPlatesAndScrews();
      renderForegroundEffects();
      renderTutorialOverlay();

      ctx.restore();

      // 若古建营造司弹窗打开，实时 60fps 渲染中式古建筑动态全景！
      if (cyCtx && !dom.courtyardModal.classList.contains('hidden')) {
        cyCtx.setTransform(view.dpr, 0, 0, view.dpr, 0, 0);
        renderChinesePavilionPanorama(
          cyCtx,
          320,
          184,
          meta.pavilionStage,
          state.cyAnimTime,
          state.selectedCyStage,
          state.cyParticles
        );
      }
    }

    function resizeCanvas() {
      var rect = canvasStage.getBoundingClientRect();
      var w = Math.max(300, rect.width);
      var h = Math.max(400, rect.height);
      var dpr = Math.min(global.devicePixelRatio || 1, 3);

      canvas.width = Math.round(w * dpr);
      canvas.height = Math.round(h * dpr);

      if (cyCanvas) {
        cyCanvas.width = Math.round(320 * dpr);
        cyCanvas.height = Math.round(184 * dpr);
      }

      var scale = Math.min(w / LOGICAL_W, h / LOGICAL_H);
      view.dpr = dpr;
      view.width = w;
      view.height = h;
      view.scale = scale;
      view.offsetX = (w - LOGICAL_W * scale) * 0.5;
      view.offsetY = (h - LOGICAL_H * scale) * 0.5;
    }

    // ========================================================================
    // 事件绑定
    // ========================================================================
    canvas.addEventListener('pointerdown', handleStagePointerDown);
    global.addEventListener('resize', resizeCanvas);

    dom.btnSound.addEventListener('click', function () {
      sound.toggle();
      updateHudAndPropUI();
    });

    if (dom.btnHelp) {
      dom.btnHelp.addEventListener('click', function () {
        sound.unlock();
        dom.helpModal.classList.remove('hidden');
      });
    }
    if (dom.btnCloseHelp) {
      dom.btnCloseHelp.addEventListener('click', function () {
        dom.helpModal.classList.add('hidden');
      });
    }
    if (dom.btnHelpGotIt) {
      dom.btnHelpGotIt.addEventListener('click', function () {
        dom.helpModal.classList.add('hidden');
      });
    }

    if (dom.btnLang) {
      dom.btnLang.addEventListener('click', function () {
        if (!I18n) return;
        var oldDefaultPrefix = I18n.isEn() ? 'Luban#' : '鲁班传人#';
        var nextLang = I18n.toggleLang();
        var newDefaultPrefix = nextLang === 'en' ? 'Luban#' : '鲁班传人#';
        if (meta.nickname && meta.nickname.indexOf(oldDefaultPrefix) === 0) {
          meta.nickname = newDefaultPrefix + meta.nickname.slice(oldDefaultPrefix.length);
          saveMeta();
        }
        I18n.applyDomTranslations();
        updateHudAndPropUI();
        if (!dom.courtyardModal.classList.contains('hidden')) {
          refreshCourtyardModalUI();
        }
        if (!dom.levelModal.classList.contains('hidden')) {
          renderLevelGridPage(state.levelPage);
        }
        if (!dom.rankModal.classList.contains('hidden')) {
          dom.rankNicknameInput.value = meta.nickname;
          loadAndRenderLeaderboard();
        }
        showToast(tr('toast_lang_switched'), 1400);
      });
    }

    dom.btnRestart.addEventListener('click', function () {
      sound.unlock();
      startLevel(currentLevelNum);
      showToast(tr('toast_restart', { lv: currentLevelNum }), 1200);
    });

    dom.btnOpenLevels.addEventListener('click', function () {
      sound.unlock();
      openLevelSelectModal();
    });

    dom.btnCloseLevels.addEventListener('click', function () {
      dom.levelModal.classList.add('hidden');
    });

    dom.btnLevelPrevPage.addEventListener('click', function () {
      renderLevelGridPage(state.levelPage - 1);
    });
    dom.btnLevelNextPage.addEventListener('click', function () {
      renderLevelGridPage(state.levelPage + 1);
    });

    // 古建工坊与云排行榜入口
    dom.btnOpenCourtyard.addEventListener('click', openCourtyardModal);
    dom.btnCloseCourtyard.addEventListener('click', function () {
      dom.courtyardModal.classList.add('hidden');
    });
    dom.btnUpgradeStage.addEventListener('click', handleUpgradeCourtyardStage);
    dom.btnBuyWoodPack.addEventListener('click', handleBuyWoodPackWithCoins);

    dom.btnOpenRank.addEventListener('click', openLeaderboardModal);
    dom.btnCloseRank.addEventListener('click', function () {
      dom.rankModal.classList.add('hidden');
    });
    dom.btnSaveNickname.addEventListener('click', function () {
      var raw = (dom.rankNicknameInput.value || '').trim();
      if (!raw) {
        showToast(tr('toast_nick_empty'), 1400);
        return;
      }
      meta.nickname = raw.slice(0, 14);
      saveMeta();
      sound.playPropGrant();
      showToast(tr('toast_nick_saved', { nick: meta.nickname }), 1800);
      loadAndRenderLeaderboard();
    });

    // 底部三大 IAA 救命道具按钮
    dom.btnPropExpand.addEventListener('click', function () {
      requestPropWithAd('expand');
    });
    dom.btnPropHammer.addEventListener('click', function () {
      requestPropWithAd('hammer');
    });
    dom.btnPropClear.addEventListener('click', function () {
      requestPropWithAd('clear');
    });

    // 卡位危机 / 硬失败弹窗按钮（每关限 1 次广告复活 + 1 次赏银复活）
    dom.btnCrisisClear.addEventListener('click', function () {
      if (state.adRevivesUsed >= 1) return;
      openSimulatedRewardedAd('crisis_clear');
    });
    dom.btnCrisisCoinRevive.addEventListener('click', function () {
      if (state.coinRevivesUsed >= 1) return;
      if (meta.coins < 90) {
        showToast(tr('toast_coin_lack_revive'), 1600);
        return;
      }
      meta.coins -= 90;
      state.coinRevivesUsed++;
      state.propsUsedThisLevel++;
      saveMeta();
      sdkTrack('prop_used', { level: currentLevelNum, propType: 'crisis_clear', source: 'coins' });
      dom.crisisModal.classList.add('hidden');
      state.crisisShown = false;
      sound.playPropGrant();
      updateHudAndPropUI();
      executeClearBufferToTray();
    });
    dom.btnCrisisRestart.addEventListener('click', function () {
      if (!state.hardFailed) {
        var totalScrews = state.levelSpec.screws.length;
        var remScrews = physicsWorld.getRemainingScrewCount();
        var pct = Math.round(((totalScrews - remScrews) / Math.max(1, totalScrews)) * 100);
        var lvNum = state.levelSpec.level;
        state.retriesByLevel[lvNum] = (state.retriesByLevel[lvNum] || 0) + 1;
        sdkTrack('level_fail', {
          level: lvNum,
          packVersion: state.levelSpec.packVersion || Levels.PACK_VERSION,
          tier: state.levelSpec.tier || 'normal',
          realProgressPct: pct,
          revivesUsed: state.adRevivesUsed + state.coinRevivesUsed,
          propsUsed: state.propsUsedThisLevel,
          reason: 'player_abandoned_revive'
        });
      }
      startLevel(currentLevelNum);
    });

    // 通关结算弹窗按钮
    dom.btnWinDoubleLoot.addEventListener('click', function () {
      if (state.lastWinLoot.isFirstClear && !state.lastWinLoot.doubled) {
        openSimulatedRewardedAd('double_loot');
      }
    });
    dom.btnNextLevel.addEventListener('click', function () {
      var nextLv = currentLevelNum < Levels.TOTAL_LEVELS ? currentLevelNum + 1 : 1;
      startLevel(nextLv);
    });
    dom.btnWinCourtyard.addEventListener('click', function () {
      openCourtyardModal();
    });
    dom.btnWinLevels.addEventListener('click', function () {
      dom.winModal.classList.add('hidden');
      openLevelSelectModal();
    });

    // 3秒模拟激励视频广告跳过与关闭
    dom.btnAdSkip.addEventListener('click', function () {
      finishAdAndGrantReward();
    });
    dom.btnAdCancel.addEventListener('click', function () {
      cancelAdSession();
    });

    // Android 原生返回键拦截：先关闭游戏内打开的弹窗，否则返回 false 触发原生退出提示
    global.__lubanHandleBack = function () {
      if (state.adSession) {
        cancelAdSession();
        return true;
      }
      if (!dom.levelModal.classList.contains('hidden')) {
        dom.levelModal.classList.add('hidden');
        return true;
      }
      if (!dom.courtyardModal.classList.contains('hidden')) {
        dom.courtyardModal.classList.add('hidden');
        return true;
      }
      if (!dom.rankModal.classList.contains('hidden')) {
        dom.rankModal.classList.add('hidden');
        return true;
      }
      if (dom.helpModal && !dom.helpModal.classList.contains('hidden')) {
        dom.helpModal.classList.add('hidden');
        return true;
      }
      if (state.hammerMode) {
        state.hammerMode = false;
        updateHudAndPropUI();
        return true;
      }
      return false;
    };

    if (global.LubanAndroidBridge && typeof document !== 'undefined' && document.body) {
      document.body.classList.add('is-android-app');
    }

    // 启动初始化
    resizeCanvas();
    setTimeout(resizeCanvas, 120);
    if (typeof global.ResizeObserver === 'function') {
      try {
        new global.ResizeObserver(resizeCanvas).observe(canvasStage);
      } catch (e) {}
    }
    startLevel(currentLevelNum);

    var lastTs = performance.now();
    function loop(now) {
      var dt = Math.min(0.05, Math.max(0.001, (now - lastTs) / 1000));
      lastTs = now;
      updateFrame(dt);
      renderFrame();
      global.requestAnimationFrame(loop);
    }
    global.requestAnimationFrame(loop);
  }

  if (typeof document !== 'undefined') {
    if (document.readyState === 'loading') {
      document.addEventListener('DOMContentLoaded', initGame);
    } else {
      initGame();
    }
  }
})(typeof window !== 'undefined' ? window : globalThis);
