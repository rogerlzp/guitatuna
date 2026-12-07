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
    1: 'Lv.1 常规概览 (3步)',
    2: 'Lv.2 轻量拆解 (4步)',
    3: 'Lv.3 温和引导 (5步)',
    4: 'Lv.4 细颗粒度 (6步)',
    5: 'Lv.5 重度瘫痪急救 · 30秒破冰'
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
  // 🔊 WebAudio API 纯合成神经反馈音效引擎（零外部音频依赖）
  // =========================================================================
  var SoundEngine = (function () {
    var ctx = null;

    function ensureCtx() {
      if (!ctx) {
        var AudioCtx = window.AudioContext || window.webkitAudioContext;
        if (AudioCtx) {
          ctx = new AudioCtx();
        }
      }
      if (ctx && ctx.state === 'suspended') {
        ctx.resume().catch(function () {});
      }
      return ctx;
    }

    function playNote(freq, startTime, duration, type, peakGain) {
      var audio = ensureCtx();
      if (!audio) return;

      var osc = audio.createOscillator();
      var gain = audio.createGain();
      osc.type = type || 'sine';
      osc.frequency.setValueAtTime(freq, startTime);

      gain.gain.setValueAtTime(0.0001, startTime);
      gain.gain.linearRampToValueAtTime(peakGain || 0.16, startTime + 0.012);
      gain.gain.exponentialRampToValueAtTime(0.0001, startTime + duration);

      osc.connect(gain);
      gain.connect(audio.destination);
      osc.start(startTime);
      osc.stop(startTime + duration + 0.02);
    }

    // 1. 温和木琴/卡林巴提醒音 (Level 1 / Level 2)
    function playGentleMarimba(isLevel2) {
      var audio = ensureCtx();
      if (!audio) return;
      var now = audio.currentTime;
      if (!isLevel2) {
        // Level 1: 轻柔双音木琴 (C5 -> G5)
        playNote(523.25, now, 0.34, 'sine', 0.15);
        playNote(1046.5, now, 0.12, 'triangle', 0.04);
        playNote(783.99, now + 0.15, 0.42, 'sine', 0.14);
      } else {
        // Level 2: 准备启动三连温润提示 (D5 -> F#5 -> A5)
        playNote(587.33, now, 0.24, 'triangle', 0.15);
        playNote(739.99, now + 0.13, 0.24, 'triangle', 0.15);
        playNote(880.0, now + 0.26, 0.38, 'triangle', 0.17);
      }
    }

    // 2. 紧迫双频蜂鸣升级提醒音 (Level 3 / Level 4 Nag Mode)
    function playUrgentBeep(isLevel4) {
      var audio = ensureCtx();
      if (!audio) return;
      var now = audio.currentTime;
      var pulses = isLevel4 ? 3 : 2;

      for (var i = 0; i < pulses; i++) {
        var offset = now + i * 0.22;
        // 高辨识度双频交替脉冲 (880Hz + 1174.66Hz D6)
        playNote(880.0, offset, 0.09, 'sawtooth', 0.09);
        playNote(1174.66, offset + 0.09, 0.1, 'triangle', 0.16);
      }

      if (navigator.vibrate) {
        navigator.vibrate(isLevel4 ? [180, 80, 180, 80, 220] : [120, 60, 120]);
      }
    }

    // 3. 完成微步骤的多巴胺撒花和弦音（随连击数微升调！）
    function playDopamineChord(combo) {
      var audio = ensureCtx();
      if (!audio) return;
      var now = audio.currentTime;
      var shiftSemis = Math.min((combo || 1) - 1, 5) * 0.5;
      var mult = Math.pow(2, shiftSemis / 12);

      // 明亮愉悦的大九和弦琶音 C5 - E5 - G5 - B5 - D6 + 高音星光泛音
      var notes = [523.25, 659.25, 783.99, 987.77, 1174.66];
      for (var i = 0; i < notes.length; i++) {
        playNote(notes[i] * mult, now + i * 0.055, 0.36 + i * 0.05, 'triangle', 0.14);
      }
      playNote(1567.98 * mult, now + 0.28, 0.52, 'sine', 0.11);
    }

    function playSoftTap() {
      var audio = ensureCtx();
      if (!audio) return;
      playNote(660, audio.currentTime, 0.06, 'sine', 0.06);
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
    presetsExpanded: true,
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
    state.theme = safeLoad(STORAGE_KEYS.THEME, 'dark');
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
    var icons = ['✨', '⭐', '🌟', '💫', '🎉'];
    var cx = x || window.innerWidth / 2;
    var cy = y || window.innerHeight / 2;
    for (var i = 0; i < 7; i++) {
      var span = document.createElement('span');
      span.className = 'sparkle-particle';
      span.textContent = icons[i % icons.length];
      var angle = (Math.PI * 2 * i) / 7 + (Math.random() * 0.5 - 0.25);
      var dist = 36 + Math.random() * 48;
      span.style.left = cx + 'px';
      span.style.top = cy + 'px';
      span.style.setProperty('--dx', Math.round(Math.cos(angle) * dist) + 'px');
      span.style.setProperty('--dy', Math.round(Math.sin(angle) * dist - 22) + 'px');
      document.body.appendChild(span);
      setTimeout((function (node) {
        return function () {
          if (node && node.parentNode) node.parentNode.removeChild(node);
        };
      })(span), 900);
    }
  }

  function applyTheme() {
    document.documentElement.setAttribute('data-theme', state.theme);
    var btn = document.getElementById('btnThemeToggle');
    if (btn) {
      btn.textContent = state.theme === 'dark' ? '☀️' : '🌙';
      btn.title = state.theme === 'dark' ? '切换为暖白纸感浅色主题' : '切换为青蓝抗焦虑深色主题';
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
      textEl.innerHTML = '💎 <span class="nosub-tag">Indie Supporter 已永久买断</span>：感谢支持零订阅良心独立开发！';
      if (buyBtn) {
        buyBtn.textContent = '💎 已解锁终身买断 Supporter 徽章（点击可切换状态）';
      }
    } else {
      banner.classList.remove('is-supporter');
      textEl.innerHTML = '🛡️ <span class="nosub-tag">No-Subscription 反订阅承诺</span>：基础永久免费 · $6.99 买断无暗扣';
      if (buyBtn) {
        buyBtn.textContent = '☕ $6.99 一次性买断支持独立开发者（模拟解锁徽章）';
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
      botBubble.innerHTML = '已为你将焦虑乱麻秒拆为下方 <strong>' + state.tasks.length + ' 张微步行动卡</strong>！不知从哪下手？直接点上方「🎲 帮我盲抽最简单一步先做」👇';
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
    if (est <= 0.5) return '⚡ 30秒';
    return '⏱ ' + est + '分钟';
  }

  // 渲染核心任务卡片列表
  function renderCards() {
    var container = document.getElementById('cardsList');
    var uncompletedCards = state.tasks.filter(function (c) { return !c.completed; }).length;
    document.getElementById('activeTaskCount').textContent = uncompletedCards;

    if (!state.tasks.length) {
      container.innerHTML =
        '<div class="empty-state">' +
        '<div style="font-size:32px;margin-bottom:8px;">🧊</div>' +
        '<div style="font-weight:700;margin-bottom:4px;">大脑清空完毕，当前没有任何积压卡片！</div>' +
        '<div style="font-size:12.5px;">在底部聊天框随手输入任何让你头大的事，或点击 6 大瘫痪场景一键体验秒拆。</div>' +
        '</div>';
      return;
    }

    var html = state.tasks.map(function (card) {
      var doneCount = card.steps.filter(function (s) { return s.done; }).length;
      var totalCount = card.steps.length;
      var isCascadeOnThis = state.cascade.active && state.cascade.cardId === card.id;
      var isUrgentBreathing = isCascadeOnThis && state.cascade.level >= 3;

      var cardClasses = ['task-card'];
      if (card.completed) cardClasses.push('card-completed');
      if (isUrgentBreathing) cardClasses.push('breathing-red-border');

      var chiliesHtml = '';
      for (var lv = 1; lv <= 5; lv++) {
        chiliesHtml +=
          '<button type="button" class="btn-chili ' + (lv <= card.spiceLevel ? 'active' : '') + '" ' +
          'data-action="set-spice" data-card-id="' + card.id + '" data-spice="' + lv + '" ' +
          'title="切换为 ' + lv + ' 级辣椒拆解粒度">🌶️</button>';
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
                (step.isIcebreaker ? '<span class="ice-pill">🧊 零阻力破冰</span>' : '') +
                '<span class="est-pill">' + formatEstTime(step.estMinutes) + '</span>' +
              '</div>' +
            '</div>' +
            (!step.done
              ? '<button type="button" class="btn-step-tunnel" data-action="focus-step" data-card-id="' + card.id + '" data-step-id="' + step.id + '" title="开启隧道单步圆盘只看这一步">🙈 单盯</button>'
              : '') +
          '</div>'
        );
      }).join('');

      var snoozeNoteHtml = card.lastSnoozeReason
        ? '<div style="font-size:11.5px;color:var(--accent-warm);padding:4px 8px;background:rgba(245,158,11,0.1);border-radius:8px;">📝 上次推迟记录：' + escapeHtml(card.lastSnoozeReason) + '</div>'
        : '';

      var pickerOpen = state.openRealPickerCardId === card.id;

      return (
        '<article class="' + cardClasses.join(' ') + '" id="dom_' + card.id + '">' +
          '<div class="card-top-meta">' +
            '<div class="badge-row">' +
              '<span class="badge badge-cat">' + card.icon + ' ' + escapeHtml(card.categoryTag) + '</span>' +
              '<span class="badge badge-urgency-' + card.urgency + '">' + escapeHtml(card.urgencyLabel) + '</span>' +
              (card.timeBadge ? '<span class="badge badge-time">⏰ ' + escapeHtml(card.timeBadge) + '</span>' : '') +
            '</div>' +
            '<button type="button" class="btn-delete-card" data-action="delete-card" data-card-id="' + card.id + '" title="移除此卡片">&times;</button>' +
          '</div>' +

          '<div class="card-title-row">' +
            '<h3 class="card-title">' + (card.completed ? '✅ ' : '') + escapeHtml(card.title) + '</h3>' +
            '<span class="card-progress-text">' + doneCount + '/' + totalCount + ' 步</span>' +
          '</div>' +

          '<div class="spice-bar">' +
            '<div class="spice-left">' +
              '<span class="spice-label">焦虑粒度:</span>' +
              chiliesHtml +
            '</div>' +
            '<span class="spice-desc">' + SPICE_LABELS[card.spiceLevel] + '</span>' +
          '</div>' +

          '<div class="step-list">' + stepsHtml + '</div>' +

          '<div class="card-footer">' +
            snoozeNoteHtml +
            '<div class="card-alarm-btns">' +
              (isCascadeOnThis
                ? '<button type="button" class="btn-card-action active-stop" data-action="stop-cascade">⏹ 停止夺命提醒链 (当前 Lv.' + state.cascade.level + ')</button>'
                : '<button type="button" class="btn-card-action demo-highlight" data-action="start-demo-cascade" data-card-id="' + card.id + '">⚡ 15秒浓缩夺命提醒演示</button>' +
                  '<button type="button" class="btn-card-action" data-action="toggle-real-picker" data-card-id="' + card.id + '">🔔 挂载真实提醒链</button>'
              ) +
            '</div>' +
            '<div class="real-timer-picker ' + (pickerOpen && !isCascadeOnThis ? '' : 'hidden') + '">' +
              '<span style="font-size:11.5px;color:var(--text-secondary);">死线倒计时：</span>' +
              '<button type="button" class="btn-mini-dur" data-action="start-real-cascade" data-card-id="' + card.id + '" data-min="5">5分钟</button>' +
              '<button type="button" class="btn-mini-dur" data-action="start-real-cascade" data-card-id="' + card.id + '" data-min="15">15分钟</button>' +
              '<button type="button" class="btn-mini-dur" data-action="start-real-cascade" data-card-id="' + card.id + '" data-min="30">30分钟</button>' +
              '<button type="button" class="btn-mini-dur" data-action="start-real-cascade" data-card-id="' + card.id + '" data-min="60">1小时</button>' +
            '</div>' +
          '</div>' +
        '</article>'
      );
    }).join('');

    container.innerHTML = html;
  }

  // 渲染底部 6 大经典瘫痪场景胶囊与语气判官预设
  function renderPresetChips() {
    var row = document.getElementById('presetChipsRow');
    var presets = window.UnfreezeDecomposer.BRAIN_DUMP_PRESETS;
    row.innerHTML = presets.map(function (p, idx) {
      return (
        '<button type="button" class="preset-chip" data-preset-idx="' + idx + '">' +
        p.emoji + ' ' + escapeHtml(p.label) +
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
      showToast('💡 先随手打几句让你心烦的事，或点上方场景胶囊一键填入！');
      inputEl.focus();
      return;
    }

    btnEl.disabled = true;
    btnEl.classList.remove('pulse-ready');
    btnEl.textContent = '拆解中…';

    var result = await window.UnfreezeDecomposer.parseBrainDumpWithOptionalLLM(text, state.llmConfig);
    var newCards = result.cards || [];

    btnEl.disabled = false;
    btnEl.textContent = '秒拆 ⚡';

    if (!newCards.length) {
      showToast('未能识别具体事项，请换句大白话试试～');
      return;
    }

    state.lastDump = text;
    safeSave(STORAGE_KEYS.LAST_DUMP, state.lastDump);

    // 新拆解出的卡片置顶在最前面
    state.tasks = newCards.concat(state.tasks);
    safeSave(STORAGE_KEYS.TASKS, state.tasks);

    inputEl.value = '';
    inputEl.style.height = '44px';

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
    var suffix = result.source === 'llm' ? '（AI增强引擎）' : '';
    showToast('✨ 秒拆出 ' + newCards.length + ' 张微步卡' + (urgentCount ? '，已标出紧急时间词！' : '！') + suffix);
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
      showToast('🎉 太强了！整张卡片全部破冰通关 (+3✨)！');
      if (state.cascade.active && state.cascade.cardId === card.id) {
        stopCascade('🎉 任务已全部完成，连环夺命闹钟自动解除！');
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
      showToast('🌶️×5 重度瘫痪急救：第1步已变为「30秒零阻力破冰动作」！');
    } else {
      showToast('🌶️ 已调整为 ' + SPICE_LABELS[newSpice]);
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

  function startTunnelCountdown() {
    stopTunnelCountdown();
    state.tunnel.running = true;
    document.getElementById('btnTimerToggle').textContent = '⏸ 暂停计时';

    state.tunnel.intervalId = setInterval(function () {
      if (!state.tunnel.running) return;
      state.tunnel.remainingSeconds = Math.max(0, state.tunnel.remainingSeconds - 1);
      updateTimeTimerVisual();

      if (state.tunnel.remainingSeconds <= 0) {
        stopTunnelCountdown();
        SoundEngine.playGentleMarimba(true);
        showToast('⏰ 这段专注微冲结束啦！做完了就点下方领星星吧～');
      }
    }, 1000);
  }

  function stopTunnelCountdown() {
    state.tunnel.running = false;
    if (state.tunnel.intervalId) {
      clearInterval(state.tunnel.intervalId);
      state.tunnel.intervalId = null;
    }
    var btn = document.getElementById('btnTimerToggle');
    if (btn) btn.textContent = '▶ 继续计时';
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
      card.icon + ' ' + card.title + ' · 第 ' + (stepIndex + 1) + '/' + card.steps.length + ' 步';
    document.getElementById('tunnelStepText').textContent = step.text;

    var iceBadge = document.getElementById('tunnelIceBadge');
    iceBadge.textContent = step.isIcebreaker
      ? '🧊 零阻力 30 秒破冰微动作'
      : '🎯 全世界现在只需管好眼前这一小步';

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
      showToast('🎉 所有微步骤都已经做完啦！先在底部倾倒新事项吧～');
      if (state.tunnel.open) closeTunnel();
      return;
    }
    SoundEngine.playGentleMarimba(false);
    openTunnelForStep(chosen.card.id, chosen.step.id);
    showToast('🎲 已盲抽全列表阻力最小的一步，只做 2 分钟就好！');
  }

  // =========================================================================
  // 🔔 渐进式连环夺命提醒链 (Cascade Escalator: Lv.1 -> Lv.2 -> Lv.3 -> Lv.4 Nag)
  // =========================================================================
  var LEVEL_META = {
    1: {
      badge: '🌿 Level 1 · 温和预告',
      desc: '轻柔木琴提示 + 状态栏微光：大脑先热个身，一会儿准备启动哦'
    },
    2: {
      badge: '⏰ Level 2 · 准备启动',
      desc: '算上找东西穿鞋的时间缓冲，现在不动手就要来不及啦！'
    },
    3: {
      badge: '🚨 Level 3 · 紧迫催促',
      desc: '高频双音脉冲 + 卡片呼吸红框：最后窗口期，先做30秒破冰第一步！'
    },
    4: {
      badge: '💥 Level 4 · 夺命锁定 Nag Mode',
      desc: '每 5 秒持续响铃闪烁！必须打卡微步骤或手打推迟理由才闭嘴！'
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
      showToast('⚡ 15秒浓缩演示已启动！随时可点顶部红钮「一键停闹钟」');
    } else {
      showToast('🔔 已挂载 ' + realMinutes + ' 分钟四级渐进提醒链！');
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
      // 平滑滚动让呼吸红框卡片进入视野
      var cardDom = document.getElementById('dom_' + state.cascade.cardId);
      if (cardDom && state.activeTab === 'unfreeze') {
        cardDom.scrollIntoView({ behavior: 'smooth', block: 'center' });
      }
    } else if (lv === 4) {
      SoundEngine.playUrgentBeep(true);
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

    document.getElementById('nagTaskTitle').textContent = card.icon + ' ' + card.title;
    document.getElementById('nagCurrentStepBox').textContent =
      '🧊 只需完成眼前这一步即可闭嘴：' + (nextStep ? nextStep.text : card.title);

    var input = document.getElementById('nagReasonInput');
    var btnSnooze = document.getElementById('btnNagSnooze');
    input.value = '';
    btnSnooze.disabled = true;
    btnSnooze.textContent = '📝 填写满 4 字理由后可推迟闭嘴';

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
        showToast('💬 请先粘贴一句让你纠结的消息，或点击上方预设消息胶囊！');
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
            '<button type="button" class="btn-copy-reply" data-copy-text="' + escapeHtml(rep.text) + '" id="copyBtn_' + idx + '">📋 一键复制</button>' +
          '</div>' +
          '<div style="font-size:13.5px;line-height:1.5;color:var(--text-primary);">' + escapeHtml(rep.text) + '</div>' +
        '</div>'
      );
    }).join('');

    var box = document.getElementById('toneResultBox');
    box.innerHTML =
      '<div class="panel-card">' +
        '<div style="display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:6px;">' +
          '<span class="badge badge-cat">' + escapeHtml(res.toneBadge) + '</span>' +
          '<span style="font-size:12px;color:var(--text-muted);">视角：' + escapeHtml(res.relationLabel) + '</span>' +
        '</div>' +

        '<div class="anger-meter-wrap">' +
          '<div class="anger-meter-head">' +
            '<span>🌡️ 对方真实生气/不满概率评估</span>' +
            '<span style="color:' + barColor + ';">' + res.angerScore + '%</span>' +
          '</div>' +
          '<div class="anger-meter-track">' +
            '<div class="anger-meter-fill" style="width:' + res.angerScore + '%;background:' + barColor + ';"></div>' +
          '</div>' +
        '</div>' +

        '<div class="contrast-box rsd">' +
          '<div class="contrast-label" style="color:var(--accent-danger);">🧠 你的 RSD 高敏大脑灾难化脑补</div>' +
          '<div>' + escapeHtml(res.rsdIllusion) + '</div>' +
        '</div>' +

        '<div class="contrast-box truth">' +
          '<div class="contrast-label" style="color:var(--accent-success);">🔍 客观事实真相还原</div>' +
          '<div>' + escapeHtml(res.objectiveTruth) + '</div>' +
        '</div>' +

        '<div class="contrast-box tip">' +
          '<div class="contrast-label" style="color:var(--primary);">💡 停止精神内耗锦囊</div>' +
          '<div>' + escapeHtml(res.calmingTip) + '</div>' +
        '</div>' +

        '<div style="margin-top:14px;font-weight:800;font-size:14px;">✍️ 不卑不亢高情商回复草稿（改完括号直接发）：</div>' +
        repliesHtml +
      '</div>';
  }

  function copyTextToClipboard(text) {
    var clean = text.replace(/^（.*?）/, '');
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(clean).then(function () {
        showToast('📋 已复制高情商回复草稿！快去粘贴发送吧～');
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
      showToast('📋 已复制高情商回复草稿！');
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
      stopCascade('🔇 已一键静音关闭连环提醒闹钟！');
    });

    // 盲抽最简单一步 & 打开隧道单步模式
    document.getElementById('btnBlindPick').addEventListener('click', function () {
      blindPickAndOpenTunnel(false);
    });

    document.getElementById('btnOpenTunnel').addEventListener('click', function () {
      var candidate = findFirstPendingCandidate(null);
      if (!candidate) {
        showToast('🎉 当前没有未完成的微步骤，先在底部倾倒一件事吧！');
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
        stopCascade('🔇 已停止该卡片的渐进提醒链');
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
      showToast('✨ 已填入经典场景！点击右侧「秒拆 ⚡」立即生成行动卡');
    });

    document.getElementById('btnTogglePresets').addEventListener('click', function () {
      state.presetsExpanded = !state.presetsExpanded;
      document.getElementById('presetChipsRow').classList.toggle('collapsed', !state.presetsExpanded);
      this.textContent = state.presetsExpanded ? '收起 ▲' : '展开示例 ▼';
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
        showToast('✨ 干得漂亮！已为你平滑切到下一小步');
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
      stopCascade('🎉 破冰打卡成功！夺命闹钟已解除，奖励多巴胺星✨');
    });

    document.getElementById('nagReasonInput').addEventListener('input', function () {
      var trimmed = this.value.trim();
      var btn = document.getElementById('btnNagSnooze');
      if (trimmed.length >= 4) {
        btn.disabled = false;
        btn.textContent = '📝 提交推迟理由并静音闭嘴';
      } else {
        btn.disabled = true;
        btn.textContent = '📝 还差 ' + (4 - trimmed.length) + ' 个字可解锁推迟闭嘴';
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
      stopCascade('🔇 已紧急一键停止实测演示闹钟！');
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
        showToast('💎 感谢支持 No-Subscription 买断制！已点亮终身 Supporter 徽章！');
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
      showToast('💾 自定义 AI 接口配置已保存在本机浏览器！');
    });

    document.querySelectorAll('[data-sound]').forEach(function (btn) {
      btn.addEventListener('click', function (e) {
        var kind = btn.getAttribute('data-sound');
        if (kind === 'gentle') {
          SoundEngine.playGentleMarimba(false);
          showToast('🎵 已播放：Level 1 温和木琴预告音');
        } else if (kind === 'urgent') {
          SoundEngine.playUrgentBeep(false);
          showToast('🚨 已播放：Level 3 紧迫双频脉冲蜂鸣');
        } else if (kind === 'dopamine') {
          SoundEngine.playDopamineChord(3);
          spawnSparkles(e.clientX, e.clientY);
          showToast('✨ 已播放：完成微步骤多巴胺撒花和弦音！');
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
      showToast('🔄 已恢复初始示例卡片！');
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
      accent: '#06b6d4',
      quizSteps: [
        {
          kicker: 'STEP 1 / 3 · ADHD 执行功能瘫痪诊断',
          title: '过去一周，你经历过几次「心里急得冒火，身体却冻在沙发上动不了」？',
          sub: '这不是懒惰，而是前额叶面对模糊庞大任务时的典型执行功能过载',
          options: [
            '🧊 经常瘫痪！房间乱成一团、邮件不敢回，越焦虑越刷手机麻痹自己',
            '🔕 设了七八个系统闹钟，结果顺手一滑关掉，转头忘得一干二净',
            '💬 收到老板一句冷淡的「好的。」，能内耗脑补半小时不敢打字回复'
          ]
        },
        {
          kicker: 'STEP 2 / 3 · 传统效率工具劝退真相',
          title: '为什么 Notion / 复杂 Todo 软件反而加重了你的脑雾焦虑？',
          sub: 'r/ADHD 高赞共识：多填一个分类表单，就多流失 50% 的启动多巴胺',
          options: [
            '📋 打开就要建分类、选标签、填截止日，还没干活精力先耗光了',
            '🧱 列表里写着「整理房间」四个大字像座大山，完全不知第一步抓哪',
            '💸 免费试用 3 天趁 ADHD 忘取消就暗扣 $69 年费，纯收割「ADHD 税」！'
          ]
        },
        {
          kicker: 'STEP 3 / 3 · 30秒零阻力破冰校准',
          title: '现在为你启用零表单破冰舱，你最想立刻攻克哪个痛点？',
          sub: '已装载 5 级辣椒颗粒度拆解 + Time Timer 时间圆盘 + 语气判官',
          options: [
            '⚡ 像发微信一样乱打一通焦虑大白话，秒拆成 30 秒就能动的微步骤',
            '🙈 开启隧道单步模式 + 红色消逝扇形圆盘，彻底治好时间盲区',
            '🚨 启动 4 级渐进夺命提醒链，不打卡或手打理由绝不让你滑掉遗忘'
          ]
        }
      ],
      planA: {
        title: '开启 Unfreeze Pro 3 天零负担破冰体验',
        priceDesc: '到期前 24h 强提醒绝不收割 ADHD 税 · 试用后 ¥58/年（随时一键取消）',
        cta: '0 元开启 3 天安心破冰体验 →'
      },
      planB: {
        title: 'No-Subscription 反订阅承诺 · 终身买断支持版',
        priceDesc: '仅需 ¥48 ($6.99) 一次买断 · 零自动续费 · 永久解锁 Supporter 闪耀徽章与自定义 AI 槽位',
        cta: '¥48 一次买断终身拥有（零暗扣）→'
      },
      onProActivated: function () {
        state.supporter = true;
        safeSave(STORAGE_KEYS.SUPPORTER, true);
        renderHeaderStats();
        SoundEngine.playDopamineChord(4);
        spawnSparkles();
        showToast('💎 已解锁 Unfreeze 终身买断 Supporter 徽章！');
      }
    });

    if (window.MatrixSDK.isPro() && !state.supporter) {
      state.supporter = true;
      safeSave(STORAGE_KEYS.SUPPORTER, true);
    }
  }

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
