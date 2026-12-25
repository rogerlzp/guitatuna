/**
 * 脑雾破冰 Unfreeze - 主交互控制器 (app.js)
 * 包含：WebAudio 神经反馈合成器、Brain Dump 倾倒流、5级辣椒微步拆解、
 *       隧道单步模式 + Time Timer 红色扇形圆盘、4级渐进夺命提醒链、社恐语气判官
 * LocalStorage 命名空间统一前缀：im9_07_
 */
(function () {
  'use strict';

  var STORAGE_KEYS = {
    TASKS: 'im9_07_tasks',
    STATS: 'im9_07_stats',
    THEME: 'im9_07_theme',
    SUPPORTER: 'im9_07_supporter',
    LLM_CONFIG: 'im9_07_llm_config',
    LAST_DUMP: 'im9_07_last_dump'
  };

  var ahaTrackedSession = false;

  var SPICE_LABELS = {
    1: '1 档 · 简略 (3步)',
    2: '2 档 · 轻量 (4步)',
    3: '3 档 · 标准 (5步)',
    4: '4 档 · 拆细 (6步)',
    5: '5 档 · 30秒起步'
  };

  // 安全读写 LocalStorage（兼容严格隐私模式与 file:// 协议）
  function safeLoad(key, fallback) {
    try {
      var raw = window.localStorage.getItem(key);
      return raw ? JSON.parse(raw) : fallback;
    } catch (e) {
      return fallback;
    }
  }

  function safeSave(key, value) {
    try {
      window.localStorage.setItem(key, JSON.stringify(value));
    } catch (e) {
      // 忽略配额或隐私限制异常
    }
  }

  // =========================================================================
  // WebAudio 物理木桌短混响 + ±4% 音高微抖动音效引擎
  // =========================================================================
  var SoundEngine = (function () {
    var ctx = null;
    var reverbNode = null;
    var wetGain = null;

    function jitter() {
      return 0.96 + Math.random() * 0.08;
    }

    function ensureCtx() {
      if (!ctx) {
        var AudioCtx = window.AudioContext || window.webkitAudioContext;
        if (AudioCtx) {
          ctx = new AudioCtx();
          try {
            var irLen = Math.max(64, Math.min(360, Math.floor(ctx.sampleRate * 0.022)));
            var ir = ctx.createBuffer(1, irLen, ctx.sampleRate);
            var ch = ir.getChannelData(0);
            for (var i = 0; i < irLen; i++) {
              ch[i] = (Math.random() * 2 - 1) * Math.exp(-i / (irLen * 0.28)) * 0.55;
            }
            reverbNode = ctx.createConvolver();
            reverbNode.buffer = ir;
            wetGain = ctx.createGain();
            wetGain.gain.value = 0.08;
            reverbNode.connect(wetGain);
            wetGain.connect(ctx.destination);
          } catch (_) {
            reverbNode = null;
          }
        }
      }
      if (ctx && ctx.state === 'suspended') {
        ctx.resume().catch(function () {});
      }
      return ctx;
    }

    function route(node) {
      var audio = ensureCtx();
      if (!audio) return;
      node.connect(audio.destination);
      if (reverbNode) node.connect(reverbNode);
    }

    function playTransientClick(startTime, freq, peak) {
      var audio = ensureCtx();
      if (!audio) return;
      var len = Math.max(48, Math.floor(audio.sampleRate * 0.004));
      var buf = audio.createBuffer(1, len, audio.sampleRate);
      var data = buf.getChannelData(0);
      for (var i = 0; i < len; i++) {
        data[i] = (Math.random() * 2 - 1) * (1 - i / len);
      }
      var src = audio.createBufferSource();
      src.buffer = buf;
      var bp = audio.createBiquadFilter();
      bp.type = 'bandpass';
      bp.frequency.setValueAtTime(freq * jitter(), startTime);
      bp.Q.setValueAtTime(2.0, startTime);
      var g = audio.createGain();
      g.gain.setValueAtTime(peak, startTime);
      g.gain.exponentialRampToValueAtTime(0.0008, startTime + 0.005);
      src.connect(bp);
      bp.connect(g);
      route(g);
      src.start(startTime);
    }

    function playNote(freq, startTime, duration, type, peakGain) {
      var audio = ensureCtx();
      if (!audio) return;
      var osc = audio.createOscillator();
      var gain = audio.createGain();
      osc.type = type || 'triangle';
      osc.frequency.setValueAtTime(freq * jitter(), startTime);
      gain.gain.setValueAtTime(0.0001, startTime);
      gain.gain.linearRampToValueAtTime(peakGain || 0.14, startTime + 0.005);
      gain.gain.exponentialRampToValueAtTime(0.0001, startTime + duration);
      osc.connect(gain);
      route(gain);
      osc.start(startTime);
      osc.stop(startTime + duration + 0.02);
    }

    function playGentleMarimba(isLevel2) {
      var audio = ensureCtx();
      if (!audio) return;
      var now = audio.currentTime;
      playTransientClick(now, 1650, 0.08);
      if (!isLevel2) {
        playNote(523.25, now, 0.28, 'sine', 0.13);
        playNote(1046.5, now, 0.09, 'triangle', 0.035);
        playNote(783.99, now + 0.14, 0.34, 'sine', 0.12);
      } else {
        playNote(587.33, now, 0.22, 'triangle', 0.13);
        playNote(739.99, now + 0.12, 0.22, 'triangle', 0.13);
        playNote(880.0, now + 0.24, 0.32, 'triangle', 0.14);
      }
    }

    function playUrgentBeep(isLevel4) {
      var audio = ensureCtx();
      if (!audio) return;
      var now = audio.currentTime;
      var pulses = isLevel4 ? 3 : 2;
      for (var i = 0; i < pulses; i++) {
        var offset = now + i * 0.22;
        playTransientClick(offset, 2400, 0.11);
        playNote(784.0, offset, 0.08, 'triangle', 0.14);
        playNote(1046.5, offset + 0.085, 0.09, 'triangle', 0.16);
      }
      if (navigator.vibrate) {
        navigator.vibrate(isLevel4 ? [140, 60, 140] : [90, 50, 90]);
      }
    }

    function playDopamineChord(combo) {
      var audio = ensureCtx();
      if (!audio) return;
      var now = audio.currentTime;
      var shiftSemis = Math.min((combo || 1) - 1, 5) * 0.5;
      var mult = Math.pow(2, shiftSemis / 12);
      playTransientClick(now, 2100, 0.12);
      var notes = [523.25, 659.25, 783.99, 1046.5];
      for (var i = 0; i < notes.length; i++) {
        playNote(notes[i] * mult, now + i * 0.048, 0.26 + i * 0.04, 'triangle', 0.12);
      }
    }

    function playSoftTap() {
      var audio = ensureCtx();
      if (!audio) return;
      var now = audio.currentTime;
      playTransientClick(now, 1800, 0.09);
      playNote(480, now, 0.045, 'triangle', 0.045);
    }

    return {
      playGentleMarimba: playGentleMarimba,
      playUrgentBeep: playUrgentBeep,
      playDopamineChord: playDopamineChord,
      playSoftTap: playSoftTap
    };
  })();

  // =========================================================================
  // 📦 全局应用状态管理
  // =========================================================================
  var state = {
    tasks: [],
    stats: { stars: 0, combo: 0, stepsDone: 0 },
    theme: 'dark',
    supporter: false,
    llmConfig: {
      enabled: false,
      baseUrl: '',
      model: 'gpt-4o-mini',
      apiKey: ''
    },
    lastDump: '',
    activeTab: 'unfreeze',
    presetsExpanded: false,
    selectedRelation: 'boss',
    openRealPickerCardId: null,

    // 🙈 隧道单步模式 & Time Timer 状态
    tunnel: {
      open: false,
      cardId: null,
      stepId: null,
      totalSeconds: 120,
      remainingSeconds: 120,
      running: false,
      intervalId: null
    },

    // 🔔 渐进式连环夺命提醒链状态
    cascade: {
      active: false,
      cardId: null,
      mode: 'demo', // 'demo' (15秒实测浓缩) | 'real' (真实分钟倒计时)
      level: 0,     // 1 ~ 4
      startTimeMs: 0,
      totalDurationMs: 14000,
      tickTimerId: null,
      nagRepeatTimerId: null
    }
  };

  // =========================================================================
  // 🚀 初始化与默认示例数据
  // =========================================================================
  function createStarterTasks() {
    var starterText = '救命房间乱成猪窝了衣服堆满半张床，还要给老板回那封尴尬的延期邮件，顺便下午五点半必须出门拿快递！';
    state.lastDump = starterText;
    safeSave(STORAGE_KEYS.LAST_DUMP, starterText);
    return window.UnfreezeDecomposer.parseBrainDump(starterText);
  }

  function initState() {
    var savedTasks = safeLoad(STORAGE_KEYS.TASKS, null);
    if (Array.isArray(savedTasks) && savedTasks.length > 0) {
      state.tasks = savedTasks;
    } else {
      state.tasks = createStarterTasks();
      safeSave(STORAGE_KEYS.TASKS, state.tasks);
    }

    state.stats = safeLoad(STORAGE_KEYS.STATS, { stars: 0, combo: 0, stepsDone: 0 });
    state.theme = safeLoad(STORAGE_KEYS.THEME, 'light');
    state.supporter = !!safeLoad(STORAGE_KEYS.SUPPORTER, false);
    state.llmConfig = safeLoad(STORAGE_KEYS.LLM_CONFIG, {
      enabled: false,
      baseUrl: '',
      model: 'gpt-4o-mini',
      apiKey: ''
    });
    state.lastDump = safeLoad(STORAGE_KEYS.LAST_DUMP, '');
  }

  // =========================================================================
  // 🎨 UI 渲染函数族
  // =========================================================================
  var toastTimeout = null;
  function showToast(msg) {
    var el = document.getElementById('toastMsg');
    if (!el) return;
    el.textContent = msg;
    el.classList.remove('hidden');
    if (toastTimeout) clearTimeout(toastTimeout);
    toastTimeout = setTimeout(function () {
      el.classList.add('hidden');
    }, 2400);
  }

  function spawnSparkles(x, y) {
    var classes = ['', 'is-brass', 'is-forest'];
    var cx = x || window.innerWidth / 2;
    var cy = y || window.innerHeight / 2;
    for (var i = 0; i < 7; i++) {
      var span = document.createElement('span');
      span.className = 'sparkle-particle ' + classes[i % classes.length];
      var angle = (Math.PI * 2 * i) / 7 + (Math.random() * 0.45 - 0.22);
      var dist = 28 + Math.random() * 40;
      span.style.left = cx + 'px';
      span.style.top = cy + 'px';
      span.style.setProperty('--dx', Math.round(Math.cos(angle) * dist) + 'px');
      span.style.setProperty('--dy', Math.round(Math.sin(angle) * dist - 16) + 'px');
      document.body.appendChild(span);
      setTimeout((function (node) {
        return function () {
          if (node && node.parentNode) node.parentNode.removeChild(node);
        };
      })(span), 620);
    }
  }

  function applyTheme() {
    document.documentElement.setAttribute('data-theme', state.theme);
    var btn = document.getElementById('btnThemeToggle');
    if (btn) {
      btn.innerHTML = state.theme === 'dark'
        ? '<svg viewBox="0 0 24 24" width="15" height="15" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/></svg>'
        : '<svg viewBox="0 0 24 24" width="15" height="15" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8Z"/></svg>';
      btn.title = state.theme === 'dark' ? '切换为暖棉纸索引卡模式' : '切换为炭灰台灯桌模式';
    }
  }

  function renderHeaderStats() {
    document.getElementById('starCount').textContent = state.stats.stars || 0;
    document.getElementById('comboCount').textContent = state.stats.combo || 0;

    var banner = document.getElementById('noSubBanner');
    var textEl = document.getElementById('noSubText');
    var buyBtn = document.getElementById('btnBuyLifetime');
    if (state.supporter) {
      banner.classList.add('is-supporter');
      textEl.innerHTML = '<span class="nosub-tag">支持版已买断</span> · 感谢支持独立开发，零自动续费';
      if (buyBtn) {
        buyBtn.textContent = '已解锁终身支持版（点击切换演示状态）';
      }
    } else {
      banner.classList.remove('is-supporter');
      textEl.innerHTML = '<span class="nosub-tag">反订阅买断</span> · 核心永久免费 · $6.99 一次拥有';
      if (buyBtn) {
        buyBtn.textContent = '$6.99 一次性买断支持（演示切换）';
      }
    }
  }

  function bumpDopamineBadge() {
    var badge = document.getElementById('dopamineBadge');
    badge.classList.remove('bump');
    void badge.offsetWidth;
    badge.classList.add('bump');
    setTimeout(function () {
      badge.classList.remove('bump');
    }, 240);
  }

  function renderLastDumpBubble() {
    var row = document.getElementById('lastUserDumpRow');
    var bubble = document.getElementById('lastUserDumpBubble');
    var botBubble = document.getElementById('botGreetingBubble');
    if (state.lastDump) {
      row.style.display = 'flex';
      bubble.textContent = state.lastDump;
      botBubble.innerHTML = '已拆为 <strong>' + state.tasks.length + ' 张微步卡</strong>，先点上方红色按钮做最简单的一步。';
    } else {
      row.style.display = 'none';
    }
  }

  function escapeHtml(str) {
    return String(str || '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  function formatEstTime(est) {
    if (est <= 0.5) return '30 秒';
    return est + ' 分钟';
  }

  function renderCards() {
    var container = document.getElementById('cardsList');
    var uncompletedCards = state.tasks.filter(function (c) { return !c.completed; }).length;
    document.getElementById('activeTaskCount').textContent = uncompletedCards;

    if (!state.tasks.length) {
      container.innerHTML =
        '<div class="empty-state">' +
        '<div style="font-weight:700;margin-bottom:4px;">桌面清空了，没有积压索引卡</div>' +
        '<div style="font-size:12px;">在底部输入任何让你头大的事，马上拆成第一步。</div>' +
        '</div>';
      return;
    }

    var html = state.tasks.map(function (card) {
      var doneCount = card.steps.filter(function (s) { return s.done; }).length;
      var totalCount = card.steps.length;
      var isCascadeOnThis = state.cascade.active && state.cascade.cardId === card.id;
      var isUrgentBreathing = isCascadeOnThis && state.cascade.level >= 3;

      var cardClasses = ['task-card', 'urgency-' + (card.urgency || 'normal')];
      if (card.completed) cardClasses.push('card-completed');
      if (isUrgentBreathing) cardClasses.push('breathing-red-border');

      var detentsHtml = '';
      for (var lv = 1; lv <= 5; lv++) {
        var activeCls = lv <= card.spiceLevel ? 'active' : '';
        var hotCls = lv === 5 && card.spiceLevel === 5 ? 'detent-hot' : '';
        detentsHtml +=
          '<button type="button" class="btn-chili ' + activeCls + ' ' + hotCls + '" ' +
          'data-action="set-spice" data-card-id="' + card.id + '" data-spice="' + lv + '" ' +
          'title="切换为 ' + lv + ' 档拆细度">' + lv + '</button>';
      }

      var stepsHtml = card.steps.map(function (step) {
        var stepClasses = ['step-item'];
        if (step.done) stepClasses.push('done');
        if (step.isIcebreaker) stepClasses.push('is-icebreaker');

        return (
          '<div class="' + stepClasses.join(' ') + '" data-action="toggle-step" data-card-id="' + card.id + '" data-step-id="' + step.id + '">' +
            '<div class="step-checkbox">' + (step.done ? '✓' : '') + '</div>' +
            '<div class="step-body">' +
              '<div class="step-text">' + escapeHtml(step.text) + '</div>' +
              '<div class="step-meta-row">' +
                (step.isIcebreaker ? '<span class="ice-pill">30 秒起步</span>' : '') +
                '<span class="est-pill">' + formatEstTime(step.estMinutes) + '</span>' +
              '</div>' +
            '</div>' +
            (!step.done
              ? '<button type="button" class="btn-step-tunnel" data-action="focus-step" data-card-id="' + card.id + '" data-step-id="' + step.id + '" title="只盯这一步计时">专注</button>'
              : '') +
          '</div>'
        );
      }).join('');

      var snoozeNoteHtml = card.lastSnoozeReason
        ? '<div class="snooze-note">上次暂缓原因：' + escapeHtml(card.lastSnoozeReason) + '</div>'
        : '';

      var pickerOpen = state.openRealPickerCardId === card.id;

      return (
        '<article class="' + cardClasses.join(' ') + '" id="dom_' + card.id + '">' +
          '<div class="card-top-meta">' +
            '<div class="badge-row">' +
              '<span class="badge badge-cat">' + escapeHtml(card.categoryTag) + '</span>' +
              '<span class="badge badge-urgency-' + card.urgency + '">' + escapeHtml(String(card.urgencyLabel || '').replace(/^[^\u4e00-\u9fa5A-Za-z0-9]+/, '').trim()) + '</span>' +
              (card.timeBadge ? '<span class="badge badge-time">' + escapeHtml(card.timeBadge) + '</span>' : '') +
            '</div>' +
            '<button type="button" class="btn-delete-card" data-action="delete-card" data-card-id="' + card.id + '" title="移除卡片">&times;</button>' +
          '</div>' +

          '<div class="card-title-row">' +
            '<h3 class="card-title">' + escapeHtml(card.title) + '</h3>' +
            '<span class="card-progress-text">' + doneCount + '/' + totalCount + '</span>' +
          '</div>' +

          '<div class="spice-bar">' +
            '<div class="spice-left">' +
              '<span class="spice-label">拆细度</span>' +
              detentsHtml +
            '</div>' +
            '<span class="spice-desc">' + SPICE_LABELS[card.spiceLevel] + '</span>' +
          '</div>' +

          '<div class="step-list">' + stepsHtml + '</div>' +

          '<div class="card-footer">' +
            snoozeNoteHtml +
            '<div class="card-alarm-btns">' +
              (isCascadeOnThis
                ? '<button type="button" class="btn-card-action active-stop" data-action="stop-cascade">停止提醒 (Lv.' + state.cascade.level + ')</button>'
                : '<button type="button" class="btn-card-action demo-highlight" data-action="start-demo-cascade" data-card-id="' + card.id + '">15 秒提醒演示</button>' +
                  '<button type="button" class="btn-card-action" data-action="toggle-real-picker" data-card-id="' + card.id + '">设定渐进提醒</button>'
              ) +
            '</div>' +
            '<div class="real-timer-picker ' + (pickerOpen && !isCascadeOnThis ? '' : 'hidden') + '">' +
              '<span style="font-size:11px;color:var(--text-secondary);">倒计时：</span>' +
              '<button type="button" class="btn-mini-dur" data-action="start-real-cascade" data-card-id="' + card.id + '" data-min="5">5分</button>' +
              '<button type="button" class="btn-mini-dur" data-action="start-real-cascade" data-card-id="' + card.id + '" data-min="15">15分</button>' +
              '<button type="button" class="btn-mini-dur" data-action="start-real-cascade" data-card-id="' + card.id + '" data-min="30">30分</button>' +
              '<button type="button" class="btn-mini-dur" data-action="start-real-cascade" data-card-id="' + card.id + '" data-min="60">1小时</button>' +
            '</div>' +
          '</div>' +
        '</article>'
      );
    }).join('');

    container.innerHTML = html;
  }

  function renderPresetChips() {
    var row = document.getElementById('presetChipsRow');
    var presets = window.UnfreezeDecomposer.BRAIN_DUMP_PRESETS;
    row.innerHTML = presets.map(function (p, idx) {
      return (
        '<button type="button" class="preset-chip" data-preset-idx="' + idx + '">' +
        escapeHtml(p.label) +
        '</button>'
      );
    }).join('');

    var toneRow = document.getElementById('tonePresetChips');
    var tonePresets = window.UnfreezeDecomposer.TONE_PRESETS;
    toneRow.innerHTML = tonePresets.map(function (tp, idx) {
      return (
        '<button type="button" class="preset-chip" data-tone-idx="' + idx + '">' +
        escapeHtml(tp.label) +
        '</button>'
      );
    }).join('');
  }

  // =========================================================================
  // ⚡ 核心交互：倾倒发送、勾选奖励、5级辣椒切换
  // =========================================================================
  async function handleSendBrainDump() {
    var inputEl = document.getElementById('brainDumpInput');
    var btnEl = document.getElementById('btnSendDump');
    var text = (inputEl.value || '').trim();
    if (!text) {
      showToast('先随手写几句让你发愁的事，或点上方场景胶囊填入。');
      inputEl.focus();
      return;
    }

    btnEl.disabled = true;
    btnEl.classList.remove('pulse-ready');
    btnEl.textContent = '拆解中…';

    var result = await window.UnfreezeDecomposer.parseBrainDumpWithOptionalLLM(text, state.llmConfig);
    var newCards = result.cards || [];

    btnEl.disabled = false;
    btnEl.textContent = '拆解';

    if (!newCards.length) {
      showToast('未能识别具体事项，请换一句大白话试试');
      return;
    }

    state.lastDump = text;
    safeSave(STORAGE_KEYS.LAST_DUMP, state.lastDump);

    state.tasks = newCards.concat(state.tasks);
    safeSave(STORAGE_KEYS.TASKS, state.tasks);

    inputEl.value = '';
    inputEl.style.height = '40px';

    SoundEngine.playDopamineChord(1);
    renderLastDumpBubble();
    renderCards();
    if (!ahaTrackedSession && window.MatrixSDK) {
      ahaTrackedSession = true;
      window.MatrixSDK.track('aha_moment', {
        action: 'brain_dump_unfreeze',
        cards_count: newCards.length
      });
    }

    var urgentCount = newCards.filter(function (c) { return c.urgency === 'critical' || c.timeBadge; }).length;
    var suffix = result.source === 'llm' ? '（自定义接口）' : '';
    showToast('已拆出 ' + newCards.length + ' 张微步卡' + (urgentCount ? '，已标出时间词' : '') + suffix);
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  function toggleStepDone(cardId, stepId, clientX, clientY) {
    var card = state.tasks.find(function (c) { return c.id === cardId; });
    if (!card) return;
    var step = card.steps.find(function (s) { return s.id === stepId; });
    if (!step) return;

    step.done = !step.done;

    if (step.done) {
      state.stats.stars = (state.stats.stars || 0) + 1;
      state.stats.combo = (state.stats.combo || 0) + 1;
      state.stats.stepsDone = (state.stats.stepsDone || 0) + 1;
      SoundEngine.playDopamineChord(state.stats.combo);
      spawnSparkles(clientX, clientY);
      bumpDopamineBadge();
      if (!ahaTrackedSession && window.MatrixSDK) {
        ahaTrackedSession = true;
        window.MatrixSDK.track('aha_moment', {
          action: 'micro_step_done',
          card_title: card.title
        });
      }
    } else {
      state.stats.combo = 0;
      SoundEngine.playSoftTap();
    }

    var allDone = card.steps.every(function (s) { return s.done; });
    card.completed = allDone;
    if (allDone && step.done) {
      state.stats.stars += 2;
      showToast('这张卡片全部勾选完毕 (+3)');
      if (state.cascade.active && state.cascade.cardId === card.id) {
        stopCascade('卡片已全部完成，渐进提醒自动解除');
      }
    }

    safeSave(STORAGE_KEYS.STATS, state.stats);
    safeSave(STORAGE_KEYS.TASKS, state.tasks);
    renderHeaderStats();
    renderCards();
  }

  function changeCardSpice(cardId, newSpice) {
    var card = state.tasks.find(function (c) { return c.id === cardId; });
    if (!card || card.spiceLevel === newSpice) return;

    card.spiceLevel = newSpice;
    card.steps = window.UnfreezeDecomposer.buildStepsForSpice(
      card.category,
      card.title,
      card.rawClause,
      newSpice
    );
    card.completed = false;

    SoundEngine.playSoftTap();
    safeSave(STORAGE_KEYS.TASKS, state.tasks);
    renderCards();

    if (newSpice === 5) {
      showToast('5 档拆细：第 1 步已缩到 30 秒');
    } else {
      showToast('已切换为 ' + SPICE_LABELS[newSpice]);
    }
  }

  function deleteCard(cardId) {
    if (state.cascade.active && state.cascade.cardId === cardId) {
      stopCascade();
    }
    state.tasks = state.tasks.filter(function (c) { return c.id !== cardId; });
    safeSave(STORAGE_KEYS.TASKS, state.tasks);
    renderCards();
  }

  // =========================================================================
  // 🙈 隧道聚焦单步模式 (Tunnel Mode) + Time Timer 红色扇形圆盘 + 🎲 盲抽
  // =========================================================================
  function initTimeTimerTicks() {
    var group = document.getElementById('timerTicksGroup');
    if (!group) return;
    var lines = [];
    for (var i = 0; i < 60; i++) {
      var angle = (i * 6 * Math.PI) / 180;
      var isMajor = i % 5 === 0;
      var rOuter = 92;
      var rInner = isMajor ? 83 : 88;
      var x1 = 110 + rInner * Math.sin(angle);
      var y1 = 110 - rInner * Math.cos(angle);
      var x2 = 110 + rOuter * Math.sin(angle);
      var y2 = 110 - rOuter * Math.cos(angle);
      lines.push(
        '<line x1="' + x1.toFixed(1) + '" y1="' + y1.toFixed(1) +
        '" x2="' + x2.toFixed(1) + '" y2="' + y2.toFixed(1) +
        '" stroke="var(--text-muted)" stroke-width="' + (isMajor ? '2' : '1') +
        '" stroke-opacity="' + (isMajor ? '0.65' : '0.3') + '" />'
      );
    }
    group.innerHTML = lines.join('');
  }

  // 绘制真实 Time Timer 顺时针消逝的红色扇形路径
  function updateTimeTimerVisual() {
    var pathEl = document.getElementById('timeTimerSector');
    var readoutEl = document.getElementById('tunnelTimeText');
    if (!pathEl || !readoutEl) return;

    var rem = Math.max(0, state.tunnel.remainingSeconds);
    var tot = Math.max(1, state.tunnel.totalSeconds);
    var mins = Math.floor(rem / 60);
    var secs = rem % 60;
    readoutEl.textContent =
      (mins < 10 ? '0' + mins : mins) + ':' + (secs < 10 ? '0' + secs : secs);

    var fraction = rem / tot;
    var cx = 110;
    var cy = 110;
    var r = 82;

    if (fraction <= 0.001) {
      pathEl.setAttribute('d', '');
      return;
    }

    if (fraction >= 0.999) {
      // 完整圆盘采用上下双半圆闭合
      var fullPath = [
        'M', cx, cy - r,
        'A', r, r, 0, 1, 1, cx, cy + r,
        'A', r, r, 0, 1, 1, cx, cy - r,
        'Z'
      ].join(' ');
      pathEl.setAttribute('d', fullPath);
      return;
    }

    // 随时间流逝，起始边顺时针向 12 点钟方向收拢（真实物理 Time Timer 视觉逻辑）
    var startAngle = (1 - fraction) * Math.PI * 2;
    var xStart = cx + r * Math.sin(startAngle);
    var yStart = cy - r * Math.cos(startAngle);
    var largeArc = fraction > 0.5 ? 1 : 0;

    var d = [
      'M', cx, cy,
      'L', xStart.toFixed(2), yStart.toFixed(2),
      'A', r, r, 0, largeArc, 1, cx, cy - r,
      'Z'
    ].join(' ');
    pathEl.setAttribute('d', d);
  }

  function ensureNotificationPermission() {
    try {
      if (typeof Notification !== 'undefined' && Notification.permission === 'default') {
        Notification.requestPermission().catch(function () {});
      }
    } catch (_) {}
  }

  function sendBackgroundNotification(title, body) {
    try {
      if (!document.hidden || typeof Notification === 'undefined') return;
      if (Notification.permission === 'granted') {
        new Notification(title, { body: body, tag: 'unfreeze-alert', renotify: true });
      }
    } catch (_) {}
  }

  function syncTimersOnVisibility() {
    if (document.hidden) return;
    if (state.tunnel.running && state.tunnel.endTimeMs) {
      var rem = Math.max(0, Math.ceil((state.tunnel.endTimeMs - Date.now()) / 1000));
      state.tunnel.remainingSeconds = rem;
      updateTimeTimerVisual();
      if (rem <= 0) {
        stopTunnelCountdown();
        SoundEngine.playGentleMarimba(true);
        showToast('⏰ 专注微冲时间到！做完了就点下方领星星吧～');
      }
    }
    if (state.cascade.active) {
      var elapsed = Date.now() - state.cascade.startTimeMs;
      var total = state.cascade.totalDurationMs;
      var targetLevel = 1;
      if (state.cascade.mode === 'demo') {
        if (elapsed >= 14000) targetLevel = 4;
        else if (elapsed >= 9000) targetLevel = 3;
        else if (elapsed >= 4000) targetLevel = 2;
      } else {
        var ratio = elapsed / total;
        if (ratio >= 1.0) targetLevel = 4;
        else if (ratio >= 0.78) targetLevel = 3;
        else if (ratio >= 0.45) targetLevel = 2;
      }
      if (targetLevel > state.cascade.level) {
        escalateToLevel(targetLevel);
      } else {
        updateCascadeBarText(elapsed, total);
      }
    }
  }

  function startTunnelCountdown() {
    stopTunnelCountdown();
    ensureNotificationPermission();
    state.tunnel.running = true;
    state.tunnel.endTimeMs = Date.now() + state.tunnel.remainingSeconds * 1000;
    document.getElementById('btnTimerToggle').textContent = '暂停';

    state.tunnel.intervalId = setInterval(function () {
      if (!state.tunnel.running) return;
      var rem = Math.max(0, Math.ceil((state.tunnel.endTimeMs - Date.now()) / 1000));
      state.tunnel.remainingSeconds = rem;
      updateTimeTimerVisual();

      if (state.tunnel.remainingSeconds <= 0) {
        stopTunnelCountdown();
        SoundEngine.playGentleMarimba(true);
        sendBackgroundNotification('专注微冲结束', '本阶段计时已完成，回来勾选卡片吧。');
        showToast('⏰ 这段专注微冲结束啦！做完了就点下方领星星吧～');
      }
    }, 500);
  }

  function stopTunnelCountdown() {
    state.tunnel.running = false;
    state.tunnel.endTimeMs = null;
    if (state.tunnel.intervalId) {
      clearInterval(state.tunnel.intervalId);
      state.tunnel.intervalId = null;
    }
    var btn = document.getElementById('btnTimerToggle');
    if (btn) btn.textContent = '继续';
  }

  function setTunnelTimerMinutes(minutes) {
    var secs = Math.max(60, Math.round(minutes * 60));
    state.tunnel.totalSeconds = secs;
    state.tunnel.remainingSeconds = secs;

    var presetBtns = document.querySelectorAll('.btn-timer-preset');
    presetBtns.forEach(function (b) {
      b.classList.toggle('active', parseInt(b.getAttribute('data-min'), 10) === minutes);
    });

    updateTimeTimerVisual();
    startTunnelCountdown();
  }

  function findFirstPendingCandidate(excludeStepId) {
    var candidates = [];
    state.tasks.forEach(function (card) {
      if (card.completed) return;
      for (var i = 0; i < card.steps.length; i++) {
        var st = card.steps[i];
        if (!st.done) {
          candidates.push({
            card: card,
            step: st,
            stepIndex: i
          });
          break; // 每张卡优先取当前最前面的待办微步骤
        }
      }
    });

    if (!candidates.length) return null;

    var filtered = excludeStepId
      ? candidates.filter(function (c) { return c.step.id !== excludeStepId; })
      : candidates;
    var pool = filtered.length ? filtered : candidates;

    // 优先筛选零阻力破冰或耗时最短的微动作
    pool.sort(function (a, b) {
      var scoreA = (a.step.isIcebreaker ? 0 : 1) * 10 + (a.step.estMinutes || 2);
      var scoreB = (b.step.isIcebreaker ? 0 : 1) * 10 + (b.step.estMinutes || 2);
      return scoreA - scoreB;
    });

    // 从最容易的前 2 个候选中随机盲抽一个，兼顾低阻力与盲盒惊喜感
    var topCount = Math.min(2, pool.length);
    return pool[Math.floor(Math.random() * topCount)];
  }

  function openTunnelForStep(cardId, stepId) {
    var card = state.tasks.find(function (c) { return c.id === cardId; });
    if (!card) return;
    var stepIndex = card.steps.findIndex(function (s) { return s.id === stepId; });
    if (stepIndex === -1) return;
    var step = card.steps[stepIndex];

    state.tunnel.open = true;
    state.tunnel.cardId = card.id;
    state.tunnel.stepId = step.id;

    document.getElementById('tunnelParentHint').textContent =
      card.title + ' · 第 ' + (stepIndex + 1) + '/' + card.steps.length + ' 步';
    document.getElementById('tunnelStepText').textContent = step.text;

    var iceBadge = document.getElementById('tunnelIceBadge');
    iceBadge.textContent = step.isIcebreaker
      ? '30 秒起步动作'
      : '眼前只需管这一步';

    document.getElementById('tunnelOverlay').classList.remove('hidden');

    // 默认按微步骤建议时长匹配圆盘档位（破冰默认 2 分钟）
    var defaultMin = step.estMinutes <= 2 ? 2 : step.estMinutes <= 5 ? 5 : 10;
    setTunnelTimerMinutes(defaultMin);
  }

  function closeTunnel() {
    stopTunnelCountdown();
    state.tunnel.open = false;
    document.getElementById('tunnelOverlay').classList.add('hidden');
  }

  function blindPickAndOpenTunnel(reroll) {
    var chosen = findFirstPendingCandidate(reroll ? state.tunnel.stepId : null);
    if (!chosen) {
      showToast('所有微步骤都已经做完，先在底部倾倒新事项吧');
      if (state.tunnel.open) closeTunnel();
      return;
    }
    SoundEngine.playGentleMarimba(false);
    openTunnelForStep(chosen.card.id, chosen.step.id);
    showToast('已挑出当前最简单的一步，只做 2 分钟就好');
  }

  // =========================================================================
  // 🔔 渐进式连环夺命提醒链 (Cascade Escalator: Lv.1 -> Lv.2 -> Lv.3 -> Lv.4 Nag)
  // =========================================================================
  var LEVEL_META = {
    1: {
      badge: 'Lv.1 轻声预告',
      desc: '木琴轻响：先热身，准备开始'
    },
    2: {
      badge: 'Lv.2 准备启动',
      desc: '留出找东西和起身的时间，再不动就要赶了'
    },
    3: {
      badge: 'Lv.3 紧迫提醒',
      desc: '双音提示 + 红框提醒：先做 30 秒第一步'
    },
    4: {
      badge: 'Lv.4 强提醒锁屏',
      desc: '每 5 秒响一次，勾选微步或写原因后静音'
    }
  };

  function startCascade(cardId, mode, realMinutes) {
    var card = state.tasks.find(function (c) { return c.id === cardId; });
    if (!card) return;
    if (card.completed) {
      showToast('这张卡片已经完成啦，挑一张未完成的卡片挂载吧～');
      return;
    }

    // 启动新提醒链前先彻底清理旧计时器
    stopCascade();
    ensureNotificationPermission();

    state.openRealPickerCardId = null;
    state.cascade.active = true;
    state.cascade.cardId = cardId;
    state.cascade.mode = mode === 'real' ? 'real' : 'demo';
    state.cascade.startTimeMs = Date.now();
    // 15秒浓缩演示：0s->Lv1, 4s->Lv2, 9s->Lv3, 14s->Lv4（15秒内完整体验4级升级！）
    state.cascade.totalDurationMs =
      state.cascade.mode === 'demo' ? 14000 : Math.max(1, realMinutes || 15) * 60 * 1000;
    state.cascade.level = 0;

    escalateToLevel(1);

    state.cascade.tickTimerId = setInterval(function () {
      if (!state.cascade.active) return;
      var elapsed = Date.now() - state.cascade.startTimeMs;
      var total = state.cascade.totalDurationMs;

      var targetLevel = 1;
      if (state.cascade.mode === 'demo') {
        if (elapsed >= 14000) targetLevel = 4;
        else if (elapsed >= 9000) targetLevel = 3;
        else if (elapsed >= 4000) targetLevel = 2;
      } else {
        var ratio = elapsed / total;
        if (ratio >= 1.0) targetLevel = 4;
        else if (ratio >= 0.78) targetLevel = 3;
        else if (ratio >= 0.45) targetLevel = 2;
      }

      if (targetLevel > state.cascade.level) {
        escalateToLevel(targetLevel);
      } else {
        updateCascadeBarText(elapsed, total);
      }
    }, 350);

    renderCards();
    if (state.cascade.mode === 'demo') {
      showToast('15秒浓缩演示已启动，随时可点顶部红钮「一键停闹钟」');
    } else {
      showToast('已开启 ' + realMinutes + ' 分钟四级渐进提醒');
    }
  }

  function escalateToLevel(lv) {
    state.cascade.level = lv;
    var bar = document.getElementById('cascadeStatusBar');
    bar.classList.remove('hidden', 'lv-1', 'lv-2', 'lv-3', 'lv-4');
    bar.classList.add('lv-' + lv);

    updateCascadeBarText(Date.now() - state.cascade.startTimeMs, state.cascade.totalDurationMs);
    renderCards();

    if (lv === 1) {
      SoundEngine.playGentleMarimba(false);
    } else if (lv === 2) {
      SoundEngine.playGentleMarimba(true);
    } else if (lv === 3) {
      SoundEngine.playUrgentBeep(false);
      sendBackgroundNotification('Unfreeze Lv.3 破冰提醒', '卡片【' + (LEVEL_META[3].badge) + '】即将升级，花 30 秒动一下！');
      // 平滑滚动让呼吸红框卡片进入视野
      var cardDom = document.getElementById('dom_' + state.cascade.cardId);
      if (cardDom && state.activeTab === 'unfreeze') {
        cardDom.scrollIntoView({ behavior: 'smooth', block: 'center' });
      }
    } else if (lv === 4) {
      SoundEngine.playUrgentBeep(true);
      sendBackgroundNotification('Unfreeze Lv.4 强提醒', '必须打卡微步骤或填写推迟理由才停止！');
      openNagLockModal();
      // Level 4 每 5 秒持续响铃震动闪烁！
      if (state.cascade.nagRepeatTimerId) clearInterval(state.cascade.nagRepeatTimerId);
      state.cascade.nagRepeatTimerId = setInterval(function () {
        if (!state.cascade.active || state.cascade.level !== 4) return;
        SoundEngine.playUrgentBeep(true);
      }, 5000);
    }
  }

  function updateCascadeBarText(elapsed, total) {
    var card = state.tasks.find(function (c) { return c.id === state.cascade.cardId; });
    var cardName = card ? card.title : '当前任务';
    var lv = state.cascade.level || 1;
    var info = LEVEL_META[lv];

    var titleEl = document.getElementById('cascadeTitleLine');
    var subEl = document.getElementById('cascadeSubLine');

    titleEl.textContent = info.badge + ' · ' + cardName;

    if (lv < 4) {
      var nextThresholdMs =
        state.cascade.mode === 'demo'
          ? (lv === 1 ? 4000 : lv === 2 ? 9000 : 14000)
          : total * (lv === 1 ? 0.45 : lv === 2 ? 0.78 : 1.0);
      var secLeft = Math.max(1, Math.ceil((nextThresholdMs - elapsed) / 1000));
      subEl.textContent = info.desc + '（' + secLeft + '秒后升级 Lv.' + (lv + 1) + '）';
    } else {
      subEl.textContent = info.desc;
    }
  }

  function openNagLockModal() {
    var card = state.tasks.find(function (c) { return c.id === state.cascade.cardId; });
    if (!card) return;
    var nextStep = card.steps.find(function (s) { return !s.done; }) || card.steps[0];

    document.getElementById('nagTaskTitle').textContent = card.title;
    document.getElementById('nagCurrentStepBox').textContent =
      '只需做完眼前这一步：' + (nextStep ? nextStep.text : card.title);

    var input = document.getElementById('nagReasonInput');
    var btnSnooze = document.getElementById('btnNagSnooze');
    input.value = '';
    btnSnooze.disabled = true;
    btnSnooze.textContent = '写满 4 字后可静音暂缓';

    document.getElementById('nagLockOverlay').classList.remove('hidden');
  }

  function stopCascade(toastText) {
    if (state.cascade.tickTimerId) {
      clearInterval(state.cascade.tickTimerId);
      state.cascade.tickTimerId = null;
    }
    if (state.cascade.nagRepeatTimerId) {
      clearInterval(state.cascade.nagRepeatTimerId);
      state.cascade.nagRepeatTimerId = null;
    }

    state.cascade.active = false;
    state.cascade.cardId = null;
    state.cascade.level = 0;

    document.getElementById('cascadeStatusBar').classList.add('hidden');
    document.getElementById('nagLockOverlay').classList.add('hidden');

    renderCards();
    if (toastText) {
      showToast(toastText);
    }
  }

  // =========================================================================
  // 💬 社恐语气判官 & 高情商回复生成器交互
  // =========================================================================
  function runToneJudge(silent) {
    var input = document.getElementById('toneInput');
    var msg = (input.value || '').trim();
    if (!msg) {
      if (!silent) {
        showToast('先粘贴一句让你纠结的消息，或点上方示例胶囊。');
        input.focus();
      }
      return;
    }

    var res = window.UnfreezeDecomposer.analyzeToneAndReply(msg, state.selectedRelation);
    if (!res) return;

    if (!silent) {
      SoundEngine.playSoftTap();
    }

    var barColor =
      res.angerScore <= 25
        ? 'var(--accent-success)'
        : res.angerScore <= 55
        ? 'var(--accent-warm)'
        : 'var(--accent-danger)';

    var repliesHtml = res.replies.map(function (rep, idx) {
      return (
        '<div class="reply-draft-card">' +
          '<div class="reply-draft-head">' +
            '<span>' + escapeHtml(rep.style) + '</span>' +
            '<button type="button" class="btn-copy-reply" data-copy-text="' + escapeHtml(rep.text) + '" id="copyBtn_' + idx + '">复制</button>' +
          '</div>' +
          '<div style="font-size:13px;line-height:1.48;color:var(--text-primary);">' + escapeHtml(rep.text) + '</div>' +
        '</div>'
      );
    }).join('');

    var box = document.getElementById('toneResultBox');
    box.innerHTML =
      '<div class="panel-card">' +
        '<div style="display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:6px;">' +
          '<span class="badge badge-cat">' + escapeHtml(res.toneBadge) + '</span>' +
          '<span style="font-size:11.5px;color:var(--text-muted);">视角：' + escapeHtml(res.relationLabel) + '</span>' +
        '</div>' +

        '<div class="anger-meter-wrap">' +
          '<div class="anger-meter-head">' +
            '<span>对方真实不满概率估算</span>' +
            '<span style="color:' + barColor + ';">' + res.angerScore + '%</span>' +
          '</div>' +
          '<div class="anger-meter-track">' +
            '<div class="anger-meter-fill" style="width:' + res.angerScore + '%;background:' + barColor + ';"></div>' +
          '</div>' +
        '</div>' +

        '<div class="contrast-box rsd">' +
          '<div class="contrast-label" style="color:var(--signal);">容易往坏处想的念头</div>' +
          '<div>' + escapeHtml(res.rsdIllusion) + '</div>' +
        '</div>' +

        '<div class="contrast-box truth">' +
          '<div class="contrast-label" style="color:var(--forest);">通常的实际情况</div>' +
          '<div>' + escapeHtml(res.objectiveTruth) + '</div>' +
        '</div>' +

        '<div class="contrast-box tip">' +
          '<div class="contrast-label" style="color:var(--brass);">处理建议</div>' +
          '<div>' + escapeHtml(res.calmingTip) + '</div>' +
        '</div>' +

        '<div style="margin-top:12px;font-weight:800;font-size:13.5px;">可直接改括号发出的回信</div>' +
        repliesHtml +
      '</div>';
  }

  function copyTextToClipboard(text) {
    var clean = text.replace(/^（.*?）/, '');
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(clean).then(function () {
        showToast('已复制回复草稿，可以直接粘贴发送');
      }).catch(function () {
        fallbackCopy(clean);
      });
    } else {
      fallbackCopy(clean);
    }
  }

  function fallbackCopy(text) {
    var ta = document.createElement('textarea');
    ta.value = text;
    ta.style.position = 'fixed';
    ta.style.opacity = '0';
    document.body.appendChild(ta);
    ta.select();
    try {
      document.execCommand('copy');
      showToast('已复制回复草稿');
    } catch (e) {
      showToast('请长按文本手动复制～');
    }
    document.body.removeChild(ta);
  }

  // =========================================================================
  // 🔗 事件委托与全局监听绑定
  // =========================================================================
  function switchTab(tabName) {
    state.activeTab = tabName;
    document.querySelectorAll('.nav-tab').forEach(function (btn) {
      btn.classList.toggle('active', btn.getAttribute('data-tab') === tabName);
    });
    document.getElementById('viewUnfreeze').classList.toggle('active', tabName === 'unfreeze');
    document.getElementById('viewTone').classList.toggle('active', tabName === 'tone');
    document.getElementById('viewSettings').classList.toggle('active', tabName === 'settings');
    document.getElementById('brainDumpDock').classList.toggle('hidden', tabName !== 'unfreeze');
  }

  function bindEvents() {
    // 主题切换
    document.getElementById('btnThemeToggle').addEventListener('click', function () {
      state.theme = state.theme === 'dark' ? 'light' : 'dark';
      safeSave(STORAGE_KEYS.THEME, state.theme);
      applyTheme();
      SoundEngine.playSoftTap();
    });

    // 顶部 No-Subscription 徽章跳转
    document.getElementById('noSubBanner').addEventListener('click', function () {
      switchTab('settings');
    });

    // 顶部三栏 Tab 切换
    document.querySelectorAll('.nav-tab').forEach(function (btn) {
      btn.addEventListener('click', function () {
        switchTab(btn.getAttribute('data-tab'));
      });
    });

    // 顶部提醒链一键防扰民停止按钮
    document.getElementById('btnStopAllCascade').addEventListener('click', function () {
      stopCascade('已一键静音关闭连环提醒');
    });

    // 盲抽最简单一步 & 打开隧道单步模式
    document.getElementById('btnBlindPick').addEventListener('click', function () {
      blindPickAndOpenTunnel(false);
    });

    document.getElementById('btnOpenTunnel').addEventListener('click', function () {
      var candidate = findFirstPendingCandidate(null);
      if (!candidate) {
        showToast('当前没有未完成的微步骤，先在底部倾倒一件事吧');
        return;
      }
      openTunnelForStep(candidate.card.id, candidate.step.id);
    });

    // 卡片列表内部事件委托
    document.getElementById('cardsList').addEventListener('click', function (e) {
      var actionEl = e.target.closest('[data-action]');
      if (!actionEl) return;

      var action = actionEl.getAttribute('data-action');
      var cardId = actionEl.getAttribute('data-card-id');
      var stepId = actionEl.getAttribute('data-step-id');

      if (action === 'focus-step') {
        e.stopPropagation();
        openTunnelForStep(cardId, stepId);
      } else if (action === 'toggle-step') {
        toggleStepDone(cardId, stepId, e.clientX, e.clientY);
      } else if (action === 'set-spice') {
        e.stopPropagation();
        changeCardSpice(cardId, parseInt(actionEl.getAttribute('data-spice'), 10));
      } else if (action === 'delete-card') {
        e.stopPropagation();
        deleteCard(cardId);
      } else if (action === 'start-demo-cascade') {
        e.stopPropagation();
        startCascade(cardId, 'demo');
      } else if (action === 'toggle-real-picker') {
        e.stopPropagation();
        state.openRealPickerCardId = state.openRealPickerCardId === cardId ? null : cardId;
        renderCards();
      } else if (action === 'start-real-cascade') {
        e.stopPropagation();
        var mins = parseInt(actionEl.getAttribute('data-min'), 10) || 15;
        startCascade(cardId, 'real', mins);
      } else if (action === 'stop-cascade') {
        e.stopPropagation();
        stopCascade('已停止该卡片的渐进提醒链');
      }
    });

    // 底部 6 大经典瘫痪场景胶囊一键填入
    document.getElementById('presetChipsRow').addEventListener('click', function (e) {
      var chip = e.target.closest('[data-preset-idx]');
      if (!chip) return;
      var idx = parseInt(chip.getAttribute('data-preset-idx'), 10);
      var preset = window.UnfreezeDecomposer.BRAIN_DUMP_PRESETS[idx];
      if (!preset) return;

      var input = document.getElementById('brainDumpInput');
      input.value = preset.text;
      input.style.height = Math.min(96, input.scrollHeight) + 'px';
      input.focus();
      document.getElementById('btnSendDump').classList.add('pulse-ready');
      SoundEngine.playSoftTap();
      showToast('已填入示例场景，点击右侧「拆解」生成行动卡。');
    });

    document.getElementById('btnTogglePresets').addEventListener('click', function () {
      state.presetsExpanded = !state.presetsExpanded;
      document.getElementById('presetChipsRow').classList.toggle('collapsed', !state.presetsExpanded);
      this.textContent = state.presetsExpanded ? '收起' : '展开';
    });

    // Brain Dump 输入框自适应高度与回车发送
    var dumpInput = document.getElementById('brainDumpInput');
    dumpInput.addEventListener('input', function () {
      this.style.height = '44px';
      this.style.height = Math.min(96, this.scrollHeight) + 'px';
    });
    dumpInput.addEventListener('keydown', function (e) {
      if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) {
        e.preventDefault();
        handleSendBrainDump();
      }
    });
    document.getElementById('btnSendDump').addEventListener('click', handleSendBrainDump);

    // 🙈 隧道单步模式内部按钮绑定
    document.getElementById('btnCloseTunnel').addEventListener('click', closeTunnel);

    document.getElementById('timerPresets').addEventListener('click', function (e) {
      var btn = e.target.closest('[data-min]');
      if (!btn) return;
      setTunnelTimerMinutes(parseInt(btn.getAttribute('data-min'), 10));
    });

    document.getElementById('btnTimerToggle').addEventListener('click', function () {
      if (state.tunnel.running) {
        stopTunnelCountdown();
      } else {
        if (state.tunnel.remainingSeconds <= 0) {
          state.tunnel.remainingSeconds = state.tunnel.totalSeconds;
        }
        startTunnelCountdown();
      }
    });

    document.getElementById('btnTimerReset').addEventListener('click', function () {
      state.tunnel.remainingSeconds = state.tunnel.totalSeconds;
      updateTimeTimerVisual();
      startTunnelCountdown();
    });

    document.getElementById('btnTunnelCompleteStep').addEventListener('click', function (e) {
      if (!state.tunnel.cardId || !state.tunnel.stepId) return;
      toggleStepDone(state.tunnel.cardId, state.tunnel.stepId, e.clientX, e.clientY);

      // 自动衔接到该卡片或全局下一个未完成微步骤
      var card = state.tasks.find(function (c) { return c.id === state.tunnel.cardId; });
      var nextInCard = card && card.steps.find(function (s) { return !s.done; });
      if (nextInCard) {
        openTunnelForStep(card.id, nextInCard.id);
        showToast('已完成这一步，已切到下一小步');
      } else {
        var nextAny = findFirstPendingCandidate(null);
        if (nextAny) {
          openTunnelForStep(nextAny.card.id, nextAny.step.id);
        } else {
          closeTunnel();
        }
      }
    });

    document.getElementById('btnTunnelReroll').addEventListener('click', function () {
      blindPickAndOpenTunnel(true);
    });

    document.getElementById('btnTunnelNext').addEventListener('click', function () {
      var card = state.tasks.find(function (c) { return c.id === state.tunnel.cardId; });
      if (!card) return;
      var pending = card.steps.filter(function (s) { return !s.done; });
      if (pending.length <= 1) {
        blindPickAndOpenTunnel(true);
        return;
      }
      var curIdx = pending.findIndex(function (s) { return s.id === state.tunnel.stepId; });
      var nextStep = pending[(curIdx + 1) % pending.length];
      openTunnelForStep(card.id, nextStep.id);
    });

    // 🚨 Level 4 Nag Mode 锁定弹窗解锁交互
    document.getElementById('btnNagComplete').addEventListener('click', function (e) {
      var card = state.tasks.find(function (c) { return c.id === state.cascade.cardId; });
      if (card) {
        var nextStep = card.steps.find(function (s) { return !s.done; });
        if (nextStep) {
          toggleStepDone(card.id, nextStep.id, e.clientX, e.clientY);
        }
      }
      stopCascade('破冰打卡完成，渐进提醒已解除。');
    });

    document.getElementById('nagReasonInput').addEventListener('input', function () {
      var trimmed = this.value.trim();
      var btn = document.getElementById('btnNagSnooze');
      if (trimmed.length >= 4) {
        btn.disabled = false;
        btn.textContent = '提交原因并静音暂缓';
      } else {
        btn.disabled = true;
        btn.textContent = '还差 ' + (4 - trimmed.length) + ' 字可静音暂缓';
      }
    });

    document.getElementById('btnNagSnooze').addEventListener('click', function () {
      var reason = document.getElementById('nagReasonInput').value.trim();
      if (reason.length < 4) return;
      var card = state.tasks.find(function (c) { return c.id === state.cascade.cardId; });
      if (card) {
        card.lastSnoozeReason = reason;
        safeSave(STORAGE_KEYS.TASKS, state.tasks);
      }
      stopCascade('⏸ 已记录推迟理由并停止响铃，忙完记得回来破冰哦！');
    });

    document.getElementById('btnNagEmergencyStop').addEventListener('click', function () {
      stopCascade('已一键停止演示提醒');
    });

    // 💬 社恐语气判官交互绑定
    document.getElementById('tonePresetChips').addEventListener('click', function (e) {
      var chip = e.target.closest('[data-tone-idx]');
      if (!chip) return;
      var preset = window.UnfreezeDecomposer.TONE_PRESETS[parseInt(chip.getAttribute('data-tone-idx'), 10)];
      if (!preset) return;

      state.selectedRelation = preset.relation;
      document.querySelectorAll('.rel-pill').forEach(function (p) {
        p.classList.toggle('active', p.getAttribute('data-rel') === state.selectedRelation);
      });
      document.getElementById('toneInput').value = preset.text;
      runToneJudge();
    });

    document.getElementById('relationPills').addEventListener('click', function (e) {
      var pill = e.target.closest('[data-rel]');
      if (!pill) return;
      state.selectedRelation = pill.getAttribute('data-rel');
      document.querySelectorAll('.rel-pill').forEach(function (p) {
        p.classList.toggle('active', p === pill);
      });
    });

    document.getElementById('btnAnalyzeTone').addEventListener('click', function () {
      runToneJudge(false);
    });

    document.getElementById('toneResultBox').addEventListener('click', function (e) {
      var copyBtn = e.target.closest('[data-copy-text]');
      if (!copyBtn) return;
      copyTextToClipboard(copyBtn.getAttribute('data-copy-text'));
    });

    // 💎 买断徽章体验 & AI 配置 & 试听音效
    document.getElementById('btnBuyLifetime').addEventListener('click', function (e) {
      state.supporter = !state.supporter;
      safeSave(STORAGE_KEYS.SUPPORTER, state.supporter);
      renderHeaderStats();
      if (state.supporter) {
        if (window.MatrixSDK) {
          try {
            localStorage.setItem('mfsdk_pro_07-adhd-unfreeze', '1');
            window.MatrixSDK._updateFabLabel && window.MatrixSDK._updateFabLabel();
            window.MatrixSDK.track('purchase_converted', { plan: 'supporter_699' });
          } catch (_) {}
        }
        SoundEngine.playDopamineChord(4);
        spawnSparkles(e.clientX, e.clientY);
        showToast('感谢支持买断制，已点亮终身 Supporter 徽章');
      } else {
        showToast('已切换回免费版视图（全部核心功能依然 100% 永久免费）');
      }
    });

    document.getElementById('btnSaveLlm').addEventListener('click', function () {
      state.llmConfig = {
        enabled: document.getElementById('chkEnableLlm').checked,
        baseUrl: document.getElementById('inputLlmBaseUrl').value.trim(),
        model: document.getElementById('inputLlmModel').value.trim() || 'gpt-4o-mini',
        apiKey: document.getElementById('inputLlmKey').value.trim()
      };
      safeSave(STORAGE_KEYS.LLM_CONFIG, state.llmConfig);
      SoundEngine.playGentleMarimba(false);
      showToast('自定义接口配置已保存在本机浏览器');
    });

    document.querySelectorAll('[data-sound]').forEach(function (btn) {
      btn.addEventListener('click', function (e) {
        var kind = btn.getAttribute('data-sound');
        if (kind === 'gentle') {
          SoundEngine.playGentleMarimba(false);
          showToast('已播放：Level 1 温和木琴预告音');
        } else if (kind === 'urgent') {
          SoundEngine.playUrgentBeep(false);
          showToast('已播放：Level 3 紧迫双频脉冲蜂鸣');
        } else if (kind === 'dopamine') {
          SoundEngine.playDopamineChord(3);
          spawnSparkles(e.clientX, e.clientY);
          showToast('已试听：步骤完成落音');
        }
      });
    });

    document.getElementById('btnResetDemo').addEventListener('click', function () {
      stopCascade();
      state.tasks = createStarterTasks();
      safeSave(STORAGE_KEYS.TASKS, state.tasks);
      renderLastDumpBubble();
      renderCards();
      switchTab('unfreeze');
      showToast('已恢复初始示例卡片');
    });
  }

  function hydrateSettingsInputs() {
    document.getElementById('chkEnableLlm').checked = !!state.llmConfig.enabled;
    document.getElementById('inputLlmBaseUrl').value = state.llmConfig.baseUrl || '';
    document.getElementById('inputLlmModel').value = state.llmConfig.model || 'gpt-4o-mini';
    document.getElementById('inputLlmKey').value = state.llmConfig.apiKey || '';

    // 默认为语气判官预加载第 1 个经典职场死亡句号案例，切换过去即可直观看到效果
    var firstTone = window.UnfreezeDecomposer.TONE_PRESETS[0];
    if (firstTone) {
      document.getElementById('toneInput').value = firstTone.text;
      runToneJudge(true);
    }
  }

  // 启动入口
  function initMatrixGrowthSDK() {
    if (!window.MatrixSDK) return;
    window.MatrixSDK.init({
      appId: '07-adhd-unfreeze',
      appName: '脑雾破冰 Unfreeze',
      accent: '#D64527',
      showFloatingPill: false,
      quizSteps: [
        {
          kicker: 'STEP 1 / 3 · 卡顿场景',
          title: '过去一周，哪件事最容易让你盯着屏幕发呆动不了？',
          sub: '不是懒，是第一步看起来太大太模糊',
          options: [
            '房间乱、邮件没回，越急越想刷手机',
            '设了一堆闹钟，结果顺手划掉彻底忘光',
            '收到简短冷淡的消息，反复揣摩不敢回'
          ]
        },
        {
          kicker: 'STEP 2 / 3 · 工具阻力',
          title: '以前的待办软件为什么用三天就闲置？',
          sub: '每多填一个分类框，就少一半开始的劲头',
          options: [
            '打开先要建列表、打标签，还没干活先累了',
            '只写着「整理房间」四个大字，不知从哪抓起',
            '试用 3 天忘取消就扣一整年年费'
          ]
        },
        {
          kicker: 'STEP 3 / 3 · 从 30 秒开始',
          title: '现在你想先用哪个功能破个小头？',
          sub: '已备好 5 档微步索引卡、红色扇形圆盘与回信参谋',
          options: [
            '写一句烦心事，拆成 30 秒能动的第一步',
            '打开红色扇形圆盘，只盯眼前一件事',
            '四级渐进提醒，不勾选或写原因不静音'
          ]
        }
      ],
      planA: {
        title: '3 天免费体验支持版',
        priceDesc: '到期前 24h 提醒 · 试用后 ¥58/年（随时取消）',
        cta: '开始 3 天免费体验 →'
      },
      planB: {
        title: '反订阅 · ¥48 终身买断',
        priceDesc: '一次付费 · 零自动续费 · 解锁支持者铭牌与自定义模型槽位',
        cta: '¥48 一次买断终身拥有 →'
      },
      onProActivated: function () {
        state.supporter = true;
        safeSave(STORAGE_KEYS.SUPPORTER, true);
        renderHeaderStats();
        SoundEngine.playDopamineChord(4);
        spawnSparkles();
        showToast('已解锁终身支持版铭牌');
      }
    });

    if (window.MatrixSDK.isPro() && !state.supporter) {
      state.supporter = true;
      safeSave(STORAGE_KEYS.SUPPORTER, true);
    }
  }

  document.addEventListener('visibilitychange', syncTimersOnVisibility);

  document.addEventListener('DOMContentLoaded', function () {
    initState();
    initMatrixGrowthSDK();
    applyTheme();
    renderHeaderStats();
    renderPresetChips();
    initTimeTimerTicks();
    renderLastDumpBubble();
    renderCards();
    bindEvents();
    hydrateSettingsInputs();
  });
})();
