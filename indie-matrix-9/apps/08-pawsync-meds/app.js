(function () {
  'use strict';

  var STORAGE_KEY = 'im9_08_pawsync_state_v1';
  var CLOUD_ROOM_KEY = 'im9_08_cloud_room_v1';
  var DOUBLE_FEED_WINDOW_MS = 2 * 60 * 60 * 1000; // 2小时强防重喂窗口
  var ahaTrackedSession = false;

  var SLOT_DEFS = [
    { key: 'morning', icon: '', title: '早间档', timeHint: '06:00–11:00' },
    { key: 'noon', icon: '', title: '午间档', timeHint: '11:00–17:00' },
    { key: 'evening', icon: '', title: '晚间档', timeHint: '17:00–23:59' },
    { key: 'periodic', icon: '', title: '周期驱虫 / 疫苗', timeHint: '按月/隔日' }
  ];

  function speciesGlyph(species) {
    if (species === 'dog') return '犬';
    if (species === 'cat') return '猫';
    return '宠';
  }

  function caregiverInitial(cg) {
    var name = String((cg && cg.name) || '人').trim();
    return name.slice(0, 1);
  }

  /* ==================== WebAudio 药盒脆响 + 20ms 瓷砖短混响 ==================== */
  var audioCtx = null;
  var roomReverb = null;
  var roomWet = null;

  function pitchJitter() {
    return 0.96 + Math.random() * 0.08;
  }

  function ensureAudio() {
    if (!state || !state.soundEnabled) return null;
    try {
      var Ctx = window.AudioContext || window.webkitAudioContext;
      if (!Ctx) return null;
      if (!audioCtx) {
        audioCtx = new Ctx();
        try {
          var irLen = Math.max(64, Math.min(360, Math.floor(audioCtx.sampleRate * 0.02)));
          var ir = audioCtx.createBuffer(1, irLen, audioCtx.sampleRate);
          var ch = ir.getChannelData(0);
          for (var i = 0; i < irLen; i++) {
            ch[i] = (Math.random() * 2 - 1) * Math.exp(-i / (irLen * 0.25)) * 0.45;
          }
          roomReverb = audioCtx.createConvolver();
          roomReverb.buffer = ir;
          roomWet = audioCtx.createGain();
          roomWet.gain.value = 0.07;
          roomReverb.connect(roomWet);
          roomWet.connect(audioCtx.destination);
        } catch (_) {
          roomReverb = null;
        }
      }
      if (audioCtx.state === 'suspended') {
        audioCtx.resume();
      }
      return audioCtx;
    } catch (e) {
      return null;
    }
  }

  function routeOut(node) {
    var ctx = ensureAudio();
    if (!ctx) return;
    node.connect(ctx.destination);
    if (roomReverb) node.connect(roomReverb);
  }

  // 药板铝箔轻压脆响（4ms 带通噪波 + 低频微弹）
  function playBlisterPop(ctx, now) {
    var len = Math.max(48, Math.floor(ctx.sampleRate * 0.0045));
    var buf = ctx.createBuffer(1, len, ctx.sampleRate);
    var d = buf.getChannelData(0);
    for (var i = 0; i < len; i++) {
      d[i] = (Math.random() * 2 - 1) * (1 - i / len);
    }
    var src = ctx.createBufferSource();
    src.buffer = buf;
    var bp = ctx.createBiquadFilter();
    bp.type = 'bandpass';
    bp.frequency.setValueAtTime(1620 * pitchJitter(), now);
    bp.Q.setValueAtTime(1.8, now);
    var g = ctx.createGain();
    g.gain.setValueAtTime(0.16, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.006);
    src.connect(bp);
    bp.connect(g);
    routeOut(g);
    src.start(now);

    var pop = ctx.createOscillator();
    var pg = ctx.createGain();
    pop.type = 'triangle';
    pop.frequency.setValueAtTime(420 * pitchJitter(), now);
    pop.frequency.exponentialRampToValueAtTime(180 * pitchJitter(), now + 0.032);
    pg.gain.setValueAtTime(0.11, now);
    pg.gain.exponentialRampToValueAtTime(0.001, now + 0.035);
    pop.connect(pg);
    routeOut(pg);
    pop.start(now);
    pop.stop(now + 0.04);
  }

  function playCheckinSound(species) {
    var ctx = ensureAudio();
    if (!ctx) return;
    var now = ctx.currentTime;
    var jit = pitchJitter();
    playBlisterPop(ctx, now);

    var chimeNotes = [523.25, 783.99, 1046.5];
    chimeNotes.forEach(function (freq, idx) {
      var osc = ctx.createOscillator();
      var gain = ctx.createGain();
      osc.type = idx === 2 ? 'sine' : 'triangle';
      osc.frequency.setValueAtTime(freq * jit, now + 0.03 + idx * 0.055);
      gain.gain.setValueAtTime(0.001, now + 0.03 + idx * 0.055);
      gain.gain.exponentialRampToValueAtTime(0.11, now + 0.03 + idx * 0.055 + 0.012);
      gain.gain.exponentialRampToValueAtTime(0.0008, now + 0.03 + idx * 0.055 + 0.28);
      osc.connect(gain);
      routeOut(gain);
      osc.start(now + 0.03 + idx * 0.055);
      osc.stop(now + 0.03 + idx * 0.055 + 0.3);
    });

    if (species === 'cat' && navigator.vibrate) {
      try { navigator.vibrate([16, 28, 12]); } catch (_) {}
    } else if (navigator.vibrate) {
      try { navigator.vibrate(18); } catch (_) {}
    }
  }

  // 防重喂拦截：沉稳双声木鱼警示敲击（非刺耳锯齿波）
  function playOverdoseAlertSound() {
    var ctx = ensureAudio();
    if (!ctx) return;
    var now = ctx.currentTime;
    var jit = pitchJitter();
    [0, 0.16].forEach(function (delay) {
      var osc = ctx.createOscillator();
      var gain = ctx.createGain();
      osc.type = 'triangle';
      osc.frequency.setValueAtTime((delay === 0 ? 320 : 240) * jit, now + delay);
      osc.frequency.exponentialRampToValueAtTime(140 * jit, now + delay + 0.11);
      gain.gain.setValueAtTime(0.001, now + delay);
      gain.gain.linearRampToValueAtTime(0.22, now + delay + 0.005);
      gain.gain.exponentialRampToValueAtTime(0.001, now + delay + 0.12);
      osc.connect(gain);
      routeOut(gain);
      osc.start(now + delay);
      osc.stop(now + delay + 0.13);
    });
    if (navigator.vibrate) {
      try { navigator.vibrate([60, 40, 60]); } catch (_) {}
    }
  }

  function playSoftTapSound() {
    var ctx = ensureAudio();
    if (!ctx) return;
    var now = ctx.currentTime;
    var osc = ctx.createOscillator();
    var gain = ctx.createGain();
    osc.type = 'triangle';
    osc.frequency.setValueAtTime(580 * pitchJitter(), now);
    osc.frequency.exponentialRampToValueAtTime(760 * pitchJitter(), now + 0.05);
    gain.gain.setValueAtTime(0.06, now);
    gain.gain.exponentialRampToValueAtTime(0.001, now + 0.06);
    osc.connect(gain);
    routeOut(gain);
    osc.start(now);
    osc.stop(now + 0.07);
  }

  /* ==================== 工具函数 ==================== */
  function getTodayKey() {
    var d = new Date();
    var y = d.getFullYear();
    var m = String(d.getMonth() + 1).padStart(2, '0');
    var day = String(d.getDate()).padStart(2, '0');
    return y + '-' + m + '-' + day;
  }

  function formatHHMM(dateObj) {
    var d = dateObj || new Date();
    return String(d.getHours()).padStart(2, '0') + ':' + String(d.getMinutes()).padStart(2, '0');
  }

  function formatDateTimeShort(ts) {
    var d = new Date(ts);
    var m = String(d.getMonth() + 1).padStart(2, '0');
    var day = String(d.getDate()).padStart(2, '0');
    return m + '-' + day + ' ' + formatHHMM(d);
  }

  function roundDose(num) {
    return Math.round((Number(num) + Number.EPSILON) * 100) / 100;
  }

  function calcRemainingDoses(med) {
    var dose = Number(med.doseAmount) || 1;
    var stock = Math.max(0, Number(med.stockRemaining) || 0);
    return Math.floor((stock + 1e-7) / dose);
  }

  function uid(prefix) {
    return prefix + '_' + Date.now().toString(36) + Math.random().toString(36).slice(2, 6);
  }

  function escapeHtml(str) {
    return String(str == null ? '' : str)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  function showToast(msg) {
    var container = document.getElementById('toastContainer');
    if (!container) return;
    var el = document.createElement('div');
    el.className = 'toast-msg';
    el.textContent = msg;
    container.appendChild(el);
    setTimeout(function () {
      if (el.parentNode) el.parentNode.removeChild(el);
    }, 2800);
  }

  function copyTextSafe(text, onDone) {
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(function () {
        onDone(true);
      }).catch(function () {
        fallbackCopy(text, onDone);
      });
    } else {
      fallbackCopy(text, onDone);
    }
  }

  function fallbackCopy(text, onDone) {
    try {
      var ta = document.createElement('textarea');
      ta.value = text;
      ta.style.position = 'fixed';
      ta.style.left = '-9999px';
      document.body.appendChild(ta);
      ta.focus();
      ta.select();
      var ok = document.execCommand('copy');
      document.body.removeChild(ta);
      onDone(ok);
    } catch (e) {
      onDone(false);
    }
  }

  /* ==================== 开箱即懂的多宠家庭预置数据 ==================== */
  function buildDefaultState() {
    var todayKey = getTodayKey();
    var todayDayNum = new Date().getDate();
    var now = Date.now();
    // 预置橘座早间速诺已由爸爸在 08:23 投喂（时间戳设为 28 分钟前，开箱即可直观看到安心绿卡片并立即体验 2h 防重喂拦截弹窗！）
    var presetMorningFedTs = now - 28 * 60 * 1000;

    var defaultCheckins = {};
    defaultCheckins['med_synulox_morning_' + todayKey] = {
      medId: 'med_synulox',
      slotKey: 'morning',
      dateKey: todayKey,
      caregiverId: 'cg_dad',
      caregiverName: '爸爸',
      caregiverEmoji: '👨',
      checkedAt: presetMorningFedTs,
      displayTime: '08:23',
      gapText: '11小时40分',
      doseDeducted: 0.5
    };

    return {
      version: 1,
      soundEnabled: true,
      proUnlocked: false,
      activeCaregiverId: 'cg_mom',
      selectedPetFilter: 'all',
      onlyLowStock: false,
      caregivers: [
        { id: 'cg_mom', name: '妈妈', emoji: '👩' },
        { id: 'cg_dad', name: '爸爸', emoji: '👨' },
        { id: 'cg_lin', name: '室友小林', emoji: '🧑' },
        { id: 'cg_sitter', name: '上门宠托师', emoji: '🎒' }
      ],
      pets: [
        {
          id: 'pet_juzuo',
          name: '橘座',
          emoji: '🐱',
          species: 'cat',
          meta: '公 · 绝育',
          weight: 5.8,
          allergy: '鸡肉过敏',
          food: '早 30g + 晚 30g 泌尿道处方冻干粮（喂完哄喝温水）',
          quirk: '亲人贪吃，严禁喂任何含鸡肉成分零食（会抓破下巴）！摸肚子超3秒会抱手轻咬',
          hiding: '客厅猫爬架顶层太空舱 / 阳台晒太阳垫',
          weightHistory: [5.95, 5.9, 5.85, 5.8]
        },
        {
          id: 'pet_meiqiu',
          name: '煤球',
          emoji: '🐈‍⬛',
          species: 'cat',
          meta: '母 · 绝育',
          weight: 3.9,
          allergy: '胆小怕生',
          food: '早 22g + 晚 22g 烘焙猫粮 + 晚间半罐主食罐兑20ml温水',
          quirk: '极度社恐慢热，陌生人进门切勿直视或强行抱她！开门务必小心防应激钻门缝',
          hiding: '主卧床底最内侧收纳箱后 / 衣柜二层毛毯窝',
          weightHistory: [3.75, 3.8, 3.85, 3.9]
        },
        {
          id: 'pet_doubao',
          name: '豆包',
          emoji: '🐶',
          species: 'dog',
          meta: '柯基 · 公',
          weight: 11.5,
          allergy: '贪吃易偷吃猫粮',
          food: '早 75g + 晚 75g 低脂成犬粮（必须用慢食碗防呛咳）',
          quirk: '超级社牛粘人但贪吃如命！喂完它必须把猫碗端到高处，偷吃猫粮必软便',
          hiding: '玄关鞋柜旁凉感垫 / 沙发底下（常只露柯基屁股）',
          weightHistory: [11.8, 11.7, 11.6, 11.5]
        }
      ],
      meds: [
        {
          id: 'med_synulox',
          petId: 'pet_juzuo',
          name: '速诺',
          subLabel: '泌尿道处方消炎药',
          doseAmount: 0.5,
          doseUnit: '片',
          targetNote: '早晚各半粒',
          freqType: 'daily',
          slots: ['morning', 'evening'],
          intervalDays: 1,
          monthDay: 1,
          courseCurrent: 5,
          courseTotal: 10,
          stockRemaining: 1.5, // 仅剩 3 次剂量 -> 自动飘黄提醒备药！
          tip: '藏在纯鱼肉冻干碎里骗吃（禁鸡肉冻干），喂完针管侧面慢推 5ml 温水',
          lastFedAt: presetMorningFedTs
        },
        {
          id: 'med_oridermyl',
          petId: 'pet_meiqiu',
          name: '耳肤灵滴耳液',
          subLabel: '外耳炎处方软膏',
          doseAmount: 2,
          doseUnit: '滴',
          targetNote: '左耳2滴',
          freqType: 'daily',
          slots: ['morning'],
          intervalDays: 1,
          monthDay: 1,
          courseCurrent: 4,
          courseTotal: 7, // 连用7天第4天 Day 4/7
          stockRemaining: 8, // 剩4次剂量，打卡一次立即扣至 6滴(3次) 触发飘黄提醒！
          tip: '滴完轻揉左耳根15秒防甩出！煤球怕生请先喂半根金枪鱼猫条安抚',
          lastFedAt: now - (23 * 60 + 15) * 60 * 1000
        },
        {
          id: 'med_hairball',
          petId: 'pet_juzuo',
          name: '每日麦芽化毛膏',
          subLabel: '温和排毛益生菌',
          doseAmount: 2.5,
          doseUnit: 'ml',
          targetNote: '直接舔食',
          freqType: 'daily',
          slots: ['noon'],
          intervalDays: 1,
          monthDay: 1,
          courseCurrent: 1,
          courseTotal: 0,
          stockRemaining: 5.0, // 仅剩 2 次剂量 -> 飘黄提醒！
          tip: '挤在鼻头或前爪背上橘座会自己舔净，换毛季防干呕吐毛球',
          lastFedAt: now - (24 * 60 + 10) * 60 * 1000
        },
        {
          id: 'med_cosequin',
          petId: 'pet_doubao',
          name: '关节软骨素咀嚼片',
          subLabel: '柯基脊椎关节养护',
          doseAmount: 1,
          doseUnit: '片',
          targetNote: '随餐拌食',
          freqType: 'daily',
          slots: ['noon'],
          intervalDays: 1,
          monthDay: 1,
          courseCurrent: 18,
          courseTotal: 30,
          stockRemaining: 14,
          tip: '掰碎拌在午间无糖酸奶里秒炫光，柯基长腰护脊椎每日必吃',
          lastFedAt: now - (23 * 60 + 50) * 60 * 1000
        },
        {
          id: 'med_heartgard',
          petId: 'pet_doubao',
          name: '犬心保心丝虫月度预防药',
          subLabel: '牛肉味体内心丝虫驱虫',
          doseAmount: 1,
          doseUnit: '块',
          targetNote: '掰成3小块',
          freqType: 'monthly',
          slots: ['periodic'],
          intervalDays: 30,
          monthDay: todayDayNum,
          courseCurrent: 1,
          courseTotal: 0,
          stockRemaining: 2, // 剩 2 次剂量 -> 飘黄提醒
          tip: '切勿整块吞咽！掰成3小块手喂防卡喉，喂后观察1小时防吐出',
          lastFedAt: now - 30 * 24 * 3600 * 1000
        },
        {
          id: 'med_revolution',
          petId: 'pet_meiqiu',
          name: '大宠爱体外驱虫滴剂',
          subLabel: '每月耳螨跳蚤预防',
          doseAmount: 1,
          doseUnit: '支',
          targetNote: '后颈滴皮',
          freqType: 'monthly',
          slots: ['periodic'],
          intervalDays: 30,
          monthDay: 15,
          courseCurrent: 1,
          courseTotal: 0,
          stockRemaining: 1, // 剩 1 次剂量 -> 飘黄提醒
          tip: '拨开后颈肩胛骨毛发直接滴在皮肤上，2小时内防橘座互舔毛发',
          lastFedAt: now - 22 * 24 * 3600 * 1000
        }
      ],
      checkins: defaultCheckins,
      logs: [
        {
          id: 'log_1',
          petId: 'pet_juzuo',
          weight: 5.8,
          tags: ['精神好 · 排便正常'],
          note: '吃速诺第5天，今早尿团恢复鸡蛋大小，不再频蹲猫砂盆啦！',
          caregiverName: '爸爸',
          caregiverEmoji: '👨',
          createdAt: now - 2 * 3600 * 1000
        },
        {
          id: 'log_2',
          petId: 'pet_meiqiu',
          weight: 3.9,
          tags: ['抓耳朵 / 甩头'],
          note: '左耳褐色分泌物比前两天少了一大半，揉耳根很乖没躲床底。',
          caregiverName: '妈妈',
          caregiverEmoji: '👩',
          createdAt: now - 14 * 3600 * 1000
        },
        {
          id: 'log_3',
          petId: 'pet_doubao',
          weight: 11.5,
          tags: ['软便 / 拉稀'],
          note: '昨晚趁小林不注意偷炫了两口橘座的冻干，早起末端有一点点软便，已控食观察。',
          caregiverName: '室友小林',
          caregiverEmoji: '🧑',
          createdAt: now - 26 * 3600 * 1000
        }
      ],
      emergency: {
        familyName: '橘座 & 煤球 & 豆包一家',
        vetName: '瑞派·安心伴侣动物医院（24h急诊）',
        vetPhone: '021-6488-9920',
        vetAddr: '长宁区新华路 328 号（出小区大门右转 600 米即达）',
        contact1: '妈妈 林女士 138-1688-5209（微信同号）',
        contact2: '爸爸 陈先生 139-1766-8831（授权急诊¥3000内先救治）',
        houseNote: '智能门锁临时密码单独私发 · 猫砂盆早晚各铲1次 · 喂完狗务必把猫粮碗端上餐边柜高处！'
      }
    };
  }

  var state = loadState();
  var lastFlippedCardKey = null;
  var activeOverdoseContext = null;

  function loadState() {
    try {
      var raw = localStorage.getItem(STORAGE_KEY);
      if (raw) {
        var parsed = JSON.parse(raw);
        if (parsed && Array.isArray(parsed.pets) && Array.isArray(parsed.meds)) {
          // 如果跨天打开，确保示例或旧打卡不会造成数据结构缺失
          parsed.checkins = parsed.checkins || {};
          parsed.logs = parsed.logs || [];
          parsed.caregivers = parsed.caregivers || buildDefaultState().caregivers;
          parsed.emergency = parsed.emergency || buildDefaultState().emergency;
          if (!parsed.selectedPetFilter) parsed.selectedPetFilter = 'all';
          return parsed;
        }
      }
    } catch (e) {
      // 忽略存储读取异常，回退默认开箱数据
    }
    var fresh = buildDefaultState();
    saveState(fresh);
    return fresh;
  }

  function saveState(nextState) {
    var target = nextState || state;
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(target));
    } catch (e) {
      // 隐私无痕模式下内存态继续可用
    }
  }

  /* ==================== 核心查询辅助 ==================== */
  function getActiveCaregiver() {
    var found = state.caregivers.find(function (c) {
      return c.id === state.activeCaregiverId;
    });
    return found || state.caregivers[0] || { id: 'cg_mom', name: '妈妈', emoji: '👩' };
  }

  function getPetById(petId) {
    return state.pets.find(function (p) {
      return p.id === petId;
    });
  }

  function getMedById(medId) {
    return state.meds.find(function (m) {
      return m.id === medId;
    });
  }

  function makeTaskKey(medId, slotKey) {
    return medId + '_' + slotKey + '_' + getTodayKey();
  }

  function formatGapDuration(lastFedAt, nowTs) {
    if (!lastFedAt || lastFedAt >= nowTs) {
      return '首次打卡';
    }
    var diffMins = Math.max(1, Math.round((nowTs - lastFedAt) / 60000));
    if (diffMins < 60) {
      return diffMins + '分钟';
    }
    var hrs = Math.floor(diffMins / 60);
    var mins = diffMins % 60;
    if (hrs >= 48) {
      var days = Math.floor(hrs / 24);
      return days + '天' + (hrs % 24 ? (hrs % 24) + '小时' : '');
    }
    return hrs + '小时' + (mins > 0 ? mins + '分' : '');
  }

  function formatFreqBadge(med) {
    if (med.freqType === 'monthly') {
      var todayD = new Date().getDate();
      var diff = med.monthDay - todayD;
      if (diff === 0) return '每月' + med.monthDay + '号 · 今日到期';
      if (diff > 0) return '每月' + med.monthDay + '号（剩' + diff + '天）';
      return '每月' + med.monthDay + '号';
    }
    if (med.freqType === 'interval') {
      return '每隔 ' + (med.intervalDays || 2) + ' 天 1 次';
    }
    var count = (med.slots && med.slots.length) || 1;
    return '每日 ' + count + ' 次';
  }

  /* ==================== 核心动作：打卡与防重喂拦截！ ==================== */
  function handleMedCardAction(medId, slotKey) {
    var med = getMedById(medId);
    if (!med) return;
    var pet = getPetById(med.petId);
    if (!pet) return;

    var taskKey = makeTaskKey(medId, slotKey);
    var existing = state.checkins[taskKey];
    var now = Date.now();

    // 已经打过卡 -> 触发防重喂强警告弹窗（尤其是 2 小时内误触或同档期二次投喂）！
    if (existing) {
      openOverdoseInterceptModal(med, pet, slotKey, existing, now);
      return;
    }

    // 检查余药是否足够本次剂量
    var doseCheck = Number(med.doseAmount) || 1;
    var stockCheck = Number(med.stockRemaining) || 0;
    if (stockCheck <= 0 || stockCheck < doseCheck) {
      showToast(
        stockCheck <= 0
          ? '【' + med.name + '】余药为 0，请先点「+补库」再打卡。'
          : '【' + med.name + '】余药仅剩 ' + stockCheck + '，不足本次剂量 ' + doseCheck + '，请先补库。'
      );
      playOverdoseAlertSound();
      return;
    }

    // 执行正常安心打卡
    var cg = getActiveCaregiver();
    var gapStr = formatGapDuration(med.lastFedAt, now);
    var dose = Number(med.doseAmount) || 1;
    var prevStock = Number(med.stockRemaining) || 0;
    var nextStock = Math.max(0, roundDose(prevStock - dose));

    med.stockRemaining = nextStock;
    med.lastFedAt = now;

    state.checkins[taskKey] = {
      medId: med.id,
      slotKey: slotKey,
      dateKey: getTodayKey(),
      caregiverId: cg.id,
      caregiverName: cg.name,
      caregiverEmoji: cg.emoji,
      checkedAt: now,
      displayTime: formatHHMM(new Date(now)),
      gapText: gapStr,
      doseDeducted: dose
    };

    lastFlippedCardKey = taskKey;
    saveState();
    playCheckinSound(pet.species);
    renderAll();

    if (!ahaTrackedSession && window.MatrixSDK) {
      ahaTrackedSession = true;
      window.MatrixSDK.track('aha_moment', {
        action: 'med_checkin',
        pet: pet.name,
        med: med.name,
        by: cg.name
      });
    }
    autoSyncToCloudRoom('喂药打卡：' + pet.name + ' · ' + med.name);

    var leftDoses = calcRemainingDoses(med);
    if (leftDoses <= 3) {
      showToast('已记为【' + cg.name + '】投喂；' + med.name + ' 仅剩 ' + leftDoses + ' 次剂量');
    } else {
      showToast('已记录【' + cg.name + '】喂药：' + pet.name + ' · ' + med.name);
    }
  }

  function openOverdoseInterceptModal(med, pet, slotKey, checkin, nowTs) {
    playOverdoseAlertSound();
    activeOverdoseContext = { medId: med.id, slotKey: slotKey, taskKey: makeTaskKey(med.id, slotKey) };

    var elapsedMs = Math.max(0, nowTs - (checkin.checkedAt || nowTs));
    var elapsedMin = Math.max(1, Math.round(elapsedMs / 60000));
    var withinTwoHours = elapsedMs <= DOUBLE_FEED_WINDOW_MS;

    var doseLabel = med.doseAmount + med.doseUnit;
    var msgEl = document.getElementById('overdoseMessage');
    var detailEl = document.getElementById('overdoseDetailBox');

    msgEl.textContent =
      checkin.caregiverName +
      '已在 ' +
      checkin.displayTime +
      ' 喂过' +
      pet.name +
      '【' +
      med.name +
      ' ' +
      doseLabel +
      '】，请勿重复投喂。';

    detailEl.innerHTML =
      '<div>上次操作：<strong>' +
      escapeHtml(checkin.caregiverName) +
      '</strong> · ' +
      escapeHtml(checkin.displayTime) +
      (withinTwoHours
        ? '（<span style="color:#B83B2E;font-weight:800;">距今仅 ' + elapsedMin + ' 分钟 · 2 小时防重喂锁止中</span>）'
        : '（本时段今日已完成）') +
      '</div>' +
      '<div style="margin-top:4px;">对象：<strong>' +
      escapeHtml(pet.name) +
      '</strong>（' +
      escapeHtml(pet.weight) +
      'kg，重复给药可能增加肝肾负担）</div>';

    document.getElementById('overdoseModal').hidden = false;
  }

  function undoMistakeCheckin() {
    if (!activeOverdoseContext) return;
    var taskKey = activeOverdoseContext.taskKey;
    var rec = state.checkins[taskKey];
    if (!rec) return;

    var med = getMedById(rec.medId);
    if (med) {
      med.stockRemaining = roundDose((Number(med.stockRemaining) || 0) + (Number(rec.doseDeducted) || Number(med.doseAmount) || 0));
    }
    delete state.checkins[taskKey];
    activeOverdoseContext = null;
    document.getElementById('overdoseModal').hidden = true;
    saveState();
    playSoftTapSound();
    renderAll();
    autoSyncToCloudRoom('撤销误打卡');
    showToast('↩️ 已撤销误打卡记录，并退回余药库存');
  }

  function quickRestockMed(medId) {
    var med = getMedById(medId);
    if (!med) return;
    var addDoses = 10;
    var addAmount = roundDose((Number(med.doseAmount) || 1) * addDoses);
    med.stockRemaining = roundDose((Number(med.stockRemaining) || 0) + addAmount);
    saveState();
    playSoftTapSound();
    renderAll();
    autoSyncToCloudRoom('药品补库：' + med.name);
    showToast('已为【' + med.name + '】补库 +' + addAmount + med.doseUnit + '（够喂 ' + calcRemainingDoses(med) + ' 次）');
  }

  /* ==================== 界面渲染引擎 ==================== */
  function renderHeaderAndCaregivers() {
    var d = new Date();
    var weekNames = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'];
    document.getElementById('headerDateText').textContent =
      (d.getMonth() + 1) + '月' + d.getDate() + '日 ' + weekNames[d.getDay()] + ' · 护理单';

    var soundBtn = document.getElementById('soundToggleBtn');
    soundBtn.textContent = state.soundEnabled ? '音' : '静';
    soundBtn.classList.toggle('is-muted', !state.soundEnabled);
    document.getElementById('proBadge').hidden = !state.proUnlocked;

    var activeCg = getActiveCaregiver();
    document.getElementById('activeCaregiverHint').textContent = activeCg.name;

    var listEl = document.getElementById('caregiverList');
    var html = state.caregivers
      .map(function (cg) {
        var isAct = cg.id === activeCg.id;
        return (
          '<button type="button" class="caregiver-pill ' +
          (isAct ? 'active' : '') +
          '" data-cg-id="' +
          escapeHtml(cg.id) +
          '">' +
          '<span class="cg-avatar">' +
          escapeHtml(caregiverInitial(cg)) +
          '</span>' +
          '<span>' +
          escapeHtml(cg.name) +
          '</span>' +
          '</button>'
        );
      })
      .join('');

    html +=
      '<button type="button" class="caregiver-pill add-cg" id="openAddCgBtn">＋</button>';
    listEl.innerHTML = html;
  }

  function renderPetsFilterBar() {
    var bar = document.getElementById('petsFilterBar');
    var isAll = state.selectedPetFilter === 'all';
    var html =
      '<div class="pet-chip ' +
      (isAll ? 'active' : '') +
      '" data-pet-filter="all">' +
      '<span class="pet-chip-glyph">全</span>' +
      '<div class="pet-chip-info">' +
      '<div class="pet-chip-name">全部</div>' +
      '<div class="pet-chip-sub">' + state.pets.length + ' 只</div>' +
      '</div>' +
      '</div>';

    state.pets.forEach(function (pet) {
      var active = state.selectedPetFilter === pet.id;
      html +=
        '<div class="pet-chip ' +
        (active ? 'active' : '') +
        '" data-pet-filter="' +
        escapeHtml(pet.id) +
        '">' +
        '<span class="pet-chip-glyph">' +
        escapeHtml(speciesGlyph(pet.species)) +
        '</span>' +
        '<div class="pet-chip-info">' +
        '<div class="pet-chip-name">' +
        escapeHtml(pet.name) +
        '<button type="button" class="pet-edit-mini" data-edit-pet="' +
        escapeHtml(pet.id) +
        '" title="编辑档案">改</button>' +
        '</div>' +
        '<div class="pet-chip-sub">' +
        escapeHtml(pet.weight + 'kg') +
        '</div>' +
        '</div>' +
        '</div>';
    });

    bar.innerHTML = html;

    var banner = document.getElementById('selectedPetBanner');
    if (state.selectedPetFilter !== 'all') {
      var selPet = getPetById(state.selectedPetFilter);
      if (selPet) {
        banner.hidden = false;
        banner.innerHTML =
          '<div><strong>' +
          escapeHtml(selPet.name) +
          '</strong>（' +
          escapeHtml(selPet.meta + ' · ' + selPet.weight + 'kg') +
          (selPet.allergy ? ' · 忌：' + escapeHtml(selPet.allergy) : '') +
          '）</div>' +
          '<div style="margin-top:3px;">口粮：' +
          escapeHtml(selPet.food) +
          '</div>' +
          '<div style="margin-top:2px;">注意：' +
          escapeHtml(selPet.quirk) +
          '</div>';
      } else {
        banner.hidden = true;
      }
    } else {
      banner.hidden = true;
    }
  }

  function renderBoardSlots() {
    var todayTotalTasks = 0;
    var todayDoneTasks = 0;
    var lowStockMeds = [];

    state.meds.forEach(function (med) {
      if (calcRemainingDoses(med) <= 3) {
        lowStockMeds.push(med);
      }
      var slots = med.slots && med.slots.length ? med.slots : ['morning'];
      slots.forEach(function (sk) {
        todayTotalTasks++;
        if (state.checkins[makeTaskKey(med.id, sk)]) {
          todayDoneTasks++;
        }
      });
    });

    var pendingCount = Math.max(0, todayTotalTasks - todayDoneTasks);
    var pill = document.getElementById('pendingCountPill');
    pill.textContent = pendingCount === 0 ? '全齐' : '待喂 ' + pendingCount;
    pill.className = 'tab-pill' + (pendingCount === 0 ? ' all-done' : '');

    document.getElementById('todayProgressNum').textContent = todayDoneTasks + '/' + todayTotalTasks;
    document.getElementById('lowStockCountNum').textContent = String(lowStockMeds.length);
    var lowTrigger = document.getElementById('lowStockFilterTrigger');
    if (state.onlyLowStock) {
      lowTrigger.classList.add('filter-on');
    } else {
      lowTrigger.classList.remove('filter-on');
    }

    // 余药不足飘黄总横幅
    var lowBanner = document.getElementById('lowStockBanner');
    if (lowStockMeds.length > 0) {
      var names = lowStockMeds
        .map(function (m) {
          var p = getPetById(m.petId);
          return (p ? p.name + '的' : '') + '【' + m.name + '】(剩' + calcRemainingDoses(m) + '次)';
        })
        .join('、');
      lowBanner.hidden = false;
      lowBanner.innerHTML =
        '<div><strong>余药偏低：</strong>' +
        escapeHtml(names) +
        '，建议提前备药。</div>';
    } else {
      lowBanner.hidden = true;
    }

    // 渲染四大时段分组
    var container = document.getElementById('slotsContainer');
    var groupsHtml = '';

    SLOT_DEFS.forEach(function (slotDef) {
      var items = [];
      state.meds.forEach(function (med) {
        var pet = getPetById(med.petId);
        if (!pet) return;
        if (state.selectedPetFilter !== 'all' && med.petId !== state.selectedPetFilter) return;
        if (state.onlyLowStock && calcRemainingDoses(med) > 3) return;
        var slots = med.slots && med.slots.length ? med.slots : ['morning'];
        if (slots.indexOf(slotDef.key) !== -1) {
          items.push({ med: med, pet: pet });
        }
      });

      if (items.length === 0) return;

      var doneInGroup = items.filter(function (it) {
        return Boolean(state.checkins[makeTaskKey(it.med.id, slotDef.key)]);
      }).length;
      var allGroupDone = doneInGroup === items.length;

      groupsHtml +=
        '<section class="slot-group">' +
        '<div class="slot-group-header">' +
        '<h2 class="slot-group-title">' +
        escapeHtml(slotDef.title) +
        ' <span style="font-size:10.5px;font-weight:500;color:#887F74;">' +
        escapeHtml(slotDef.timeHint) +
        '</span></h2>' +
        '<span class="slot-group-status ' +
        (allGroupDone ? 'done' : '') +
        '">' +
        (allGroupDone ? '本档全齐' : '已喂 ' + doneInGroup + '/' + items.length) +
        '</span>' +
        '</div>' +
        '<div class="med-cards-stack">';

      items.forEach(function (item) {
        var med = item.med;
        var pet = item.pet;
        var taskKey = makeTaskKey(med.id, slotDef.key);
        var checkin = state.checkins[taskKey];
        var isFed = Boolean(checkin);
        var justFlipped = lastFlippedCardKey === taskKey;
        var remDoses = calcRemainingDoses(med);
        var isLow = remDoses <= 3;

        var coursePct =
          med.courseTotal && med.courseTotal > 0
            ? Math.min(100, Math.round((med.courseCurrent / med.courseTotal) * 100))
            : 0;

        groupsHtml +=
          '<article class="med-card ' +
          (isFed ? 'is-fed' : '') +
          (justFlipped ? ' just-flipped' : '') +
          '" data-card-med="' +
          escapeHtml(med.id) +
          '" data-card-slot="' +
          escapeHtml(slotDef.key) +
          '">' +
          '<div class="med-card-top">' +
          '<div style="display:flex;align-items:center;gap:5px;flex-wrap:wrap;">' +
          '<span class="med-pet-tag">' +
          escapeHtml(pet.name) +
          ' · ' +
          escapeHtml(pet.weight + 'kg') +
          '</span>' +
          (pet.allergy
            ? '<span class="allergy-mini-pill">忌：' + escapeHtml(pet.allergy) + '</span>'
            : '') +
          '</div>' +
          '<button type="button" class="med-card-edit-btn" data-edit-med="' +
          escapeHtml(med.id) +
          '" title="编辑用药计划">编辑</button>' +
          '</div>';

        if (isFed) {
          groupsHtml +=
            '<div class="fed-stamp-banner">' +
            '<span>' +
            escapeHtml(checkin.displayTime) +
            ' · ' +
            escapeHtml(checkin.caregiverName) +
            ' 已喂</span>' +
            '<span class="fed-lock-pill">防重喂已锁</span>' +
            '</div>';
        }

        groupsHtml +=
          '<div class="med-main-row">' +
          '<div class="med-title-block">' +
          '<h3 class="med-name-big">' +
          escapeHtml(med.name) +
          (med.subLabel
            ? ' <span style="font-size:11.5px;font-weight:600;color:#595249;">' +
              escapeHtml(med.subLabel) +
              '</span>'
            : '') +
          '</h3>' +
          '<div class="med-dose-row">' +
          '<span class="dose-highlight-badge">' +
          escapeHtml(med.doseAmount + ' ' + med.doseUnit) +
          '</span>' +
          (med.targetNote
            ? '<span class="target-note-badge">' + escapeHtml(med.targetNote) + '</span>'
            : '') +
          '<span class="freq-note-badge">' +
          escapeHtml(formatFreqBadge(med)) +
          '</span>' +
          '</div>' +
          '</div>';

        if (!isFed) {
          groupsHtml +=
            '<button type="button" class="feed-checkin-btn" data-checkin-med="' +
            escapeHtml(med.id) +
            '" data-checkin-slot="' +
            escapeHtml(slotDef.key) +
            '">' +
            '<span>喂完打卡</span>' +
            '<small>-' +
            escapeHtml(med.doseAmount + med.doseUnit) +
            '</small>' +
            '</button>';
        }

        groupsHtml +=
          '</div>' +
          '<div class="med-tip-box">' +
          escapeHtml(med.tip) +
          '</div>' +
          '<div class="med-meta-footer">';

        if (med.courseTotal && med.courseTotal > 0) {
          groupsHtml +=
            '<div class="course-progress-wrap">' +
            '<span>疗程 ' +
            escapeHtml(med.courseCurrent + '/' + med.courseTotal) +
            ' 天</span>' +
            '<div class="course-bar-track"><div class="course-bar-fill" style="width:' +
            coursePct +
            '%"></div></div>' +
            '</div>';
        } else {
          groupsHtml += '<div class="course-progress-wrap"><span>日常周期护理</span></div>';
        }

        groupsHtml +=
          '<div class="stock-pill ' +
          (isLow ? 'low-stock' : '') +
          '">' +
          '<span>余 ' +
          escapeHtml(med.stockRemaining + med.doseUnit) +
          '（' +
          remDoses +
          '次）' +
          '</span>' +
          '<button type="button" class="restock-mini-btn" data-restock-med="' +
          escapeHtml(med.id) +
          '">+补库</button>' +
          '</div>' +
          '</div>' +
          '</article>';
      });

      groupsHtml += '</div></section>';
    });

    if (!groupsHtml) {
      groupsHtml =
        '<div class="panel-card" style="text-align:center;padding:28px 16px;">' +
        '<div style="font-size:15px;font-weight:700;color:#6E665B;margin-bottom:6px;letter-spacing:0.08em;">暂无记录</div>' +
        '<p style="margin:0 0 10px;font-weight:800;">当前筛选条件下暂无喂药任务</p>' +
        '<button type="button" class="secondary-btn" id="clearFilterBtn">显示全部毛孩子任务</button>' +
        '</div>';
    }

    container.innerHTML = groupsHtml;
    lastFlippedCardKey = null;
  }

  /* ==================== TAB 2: 体重曲线与异常随手记渲染 ==================== */
  function buildSparklineSvg(weights) {
    var arr = Array.isArray(weights) && weights.length ? weights.slice(-6) : [5.0];
    if (arr.length === 1) arr = [arr[0], arr[0]];
    var min = Math.min.apply(null, arr) - 0.15;
    var max = Math.max.apply(null, arr) + 0.15;
    var span = Math.max(0.2, max - min);
    var w = 110;
    var h = 32;
    var pts = arr
      .map(function (val, idx) {
        var x = 6 + (idx / (arr.length - 1)) * (w - 12);
        var y = h - 5 - ((val - min) / span) * (h - 10);
        return x.toFixed(1) + ',' + y.toFixed(1);
      })
      .join(' ');
    var lastParts = pts.split(' ').pop().split(',');
    return (
      '<svg class="weight-sparkline" viewBox="0 0 ' +
      w +
      ' ' +
      h +
      '" aria-hidden="true">' +
      '<polyline fill="none" stroke="#A85D22" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" points="' +
      pts +
      '" />' +
      '<circle cx="' +
      lastParts[0] +
      '" cy="' +
      lastParts[1] +
      '" r="3.2" fill="#356B4F" />' +
      '</svg>'
    );
  }

  function renderLogsTab() {
    var petSelect = document.getElementById('logPetSelect');
    var currentVal = petSelect.value;
    petSelect.innerHTML = state.pets
      .map(function (p) {
        return (
          '<option value="' +
          escapeHtml(p.id) +
          '">' +
          escapeHtml(p.emoji + ' ' + p.name + ' (' + p.weight + 'kg)') +
          '</option>'
        );
      })
      .join('');
    if (currentVal && getPetById(currentVal)) {
      petSelect.value = currentVal;
    }

    // 迷你体重卡片
    var weightListEl = document.getElementById('weightCardsList');
    weightListEl.innerHTML = state.pets
      .map(function (p) {
        var hist = p.weightHistory && p.weightHistory.length ? p.weightHistory : [p.weight];
        var first = hist[0];
        var diff = roundDose(p.weight - first);
        var diffStr = diff > 0 ? '+' + diff + 'kg' : diff < 0 ? diff + 'kg' : '平稳';
        return (
          '<div class="weight-pet-row">' +
          '<div>' +
          '<div style="font-size:13.5px;font-weight:800;">' +
          escapeHtml(p.emoji + ' ' + p.name) +
          ' · <span style="color:#ea580c;">' +
          escapeHtml(p.weight) +
          ' kg</span></div>' +
          '<div style="font-size:11px;color:#78716c;">近期变化：' +
          escapeHtml(diffStr) +
          '（共 ' +
          hist.length +
          ' 次称重）</div>' +
          '</div>' +
          buildSparklineSvg(hist) +
          '</div>'
        );
      })
      .join('');

    // 观察记录时间轴
    document.getElementById('logTotalCount').textContent = state.logs.length + ' 条记录';
    var timelineEl = document.getElementById('logsTimeline');
    if (!state.logs.length) {
      timelineEl.innerHTML = '<p class="muted-small">暂无体征记录，快来记第一笔吧！</p>';
      return;
    }
    timelineEl.innerHTML = state.logs
      .map(function (log) {
        var pet = getPetById(log.petId);
        var petLabel = pet ? pet.name : '宠物';
        var tagsHtml = (log.tags || [])
          .map(function (t) {
            return '<span class="log-tag-badge">' + escapeHtml(t) + '</span>';
          })
          .join('');
        if (log.weight) {
          tagsHtml = '<span class="log-weight-badge">体重 ' + escapeHtml(log.weight) + 'kg</span>' + tagsHtml;
        }
        return (
          '<div class="log-item">' +
          '<div class="log-item-head">' +
          '<strong>' +
          escapeHtml(petLabel) +
          '</strong>' +
          '<span>' +
          escapeHtml(log.caregiverEmoji + ' ' + log.caregiverName + ' · ' + formatDateTimeShort(log.createdAt)) +
          '</span>' +
          '</div>' +
          (tagsHtml ? '<div class="log-tags-wrap">' + tagsHtml + '</div>' : '') +
          (log.note ? '<div>' + escapeHtml(log.note) + '</div>' : '') +
          '</div>'
        );
      })
      .join('');
  }

  /* ==================== TAB 3: 高颜值《上门宠托交接长图卡》Canvas 渲染引擎 ==================== */
  function syncEmergencyFormInputs() {
    var em = state.emergency;
    document.getElementById('emFamilyName').value = em.familyName || '';
    document.getElementById('emVetName').value = em.vetName || '';
    document.getElementById('emVetPhone').value = em.vetPhone || '';
    document.getElementById('emVetAddr').value = em.vetAddr || '';
    document.getElementById('emContact1').value = em.contact1 || '';
    document.getElementById('emContact2').value = em.contact2 || '';
    document.getElementById('emHouseNote').value = em.houseNote || '';

    var proBtn = document.getElementById('unlockProBtn');
    if (state.proUnlocked) {
      proBtn.textContent = '已激活终身家庭版 PRO 全部特权（永久有效）';
      proBtn.classList.add('unlocked');
    } else {
      proBtn.textContent = '立即买断终身家庭版（¥45 演示一键激活）';
      proBtn.classList.remove('unlocked');
    }
  }

  function wrapCanvasLines(ctx, text, maxWidth) {
    var raw = String(text || '');
    if (!raw) return ['—'];
    var chars = Array.from(raw);
    var lines = [];
    var current = '';
    for (var i = 0; i < chars.length; i++) {
      var ch = chars[i];
      if (ch === '\n') {
        lines.push(current);
        current = '';
        continue;
      }
      var test = current + ch;
      if (ctx.measureText(test).width > maxWidth && current.length > 0) {
        lines.push(current);
        current = ch;
      } else {
        current = test;
      }
    }
    if (current) lines.push(current);
    return lines;
  }

  function drawRoundRect(ctx, x, y, w, h, r) {
    var radius = Math.min(r, w / 2, h / 2);
    ctx.beginPath();
    ctx.moveTo(x + radius, y);
    ctx.arcTo(x + w, y, x + w, y + h, radius);
    ctx.arcTo(x + w, y + h, x, y + h, radius);
    ctx.arcTo(x, y + h, x, y, radius);
    ctx.arcTo(x, y, x + w, y, radius);
    ctx.closePath();
  }

  function formatSlotSummaryForCard(med) {
    if (med.freqType === 'monthly') {
      return '每月' + med.monthDay + '号';
    }
    if (med.freqType === 'interval') {
      return '每隔' + (med.intervalDays || 2) + '天';
    }
    var map = { morning: '早间', noon: '午间', evening: '晚间', periodic: '周期' };
    return (med.slots || ['morning'])
      .map(function (s) {
        return map[s] || s;
      })
      .join(' + ');
  }

  function renderHandoverCanvas() {
    var canvas = document.getElementById('handoverCanvas');
    if (!canvas) return;
    var ctx = canvas.getContext('2d');
    var W = 720;
    var padX = 28;
    var cardW = W - padX * 2;
    var innerTextW = cardW - 44;

    var fontStack = '-apple-system, BlinkMacSystemFont, "PingFang SC", "Microsoft YaHei", sans-serif';

    // 第一遍：精确测算每只毛孩子卡片和急诊栏高度
    var petLayouts = state.pets.map(function (pet) {
      var petMeds = state.meds.filter(function (m) {
        return m.petId === pet.id;
      });
      ctx.font = '600 19px ' + fontStack;
      var foodLines = wrapCanvasLines(ctx, '每顿粮克数：' + pet.food, innerTextW);
      var quirkLines = wrapCanvasLines(ctx, '性格与禁忌：' + pet.quirk, innerTextW);
      var hideLines = wrapCanvasLines(ctx, '藏身角落：' + pet.hiding, innerTextW);

      var medLayouts = petMeds.map(function (m) {
        var slotStr = formatSlotSummaryForCard(m);
        var courseStr =
          m.courseTotal && m.courseTotal > 0 ? ' · Day ' + m.courseCurrent + '/' + m.courseTotal : '';
        var titleLine =
          slotStr +
          ' ｜ ' +
          m.name +
          ' 【每次 ' +
          m.doseAmount +
          m.doseUnit +
          (m.targetNote ? ' · ' + m.targetNote : '') +
          '】' +
          courseStr;
        ctx.font = '800 17.5px ' + fontStack;
        var titleLines = wrapCanvasLines(ctx, titleLine, innerTextW - 24);
        ctx.font = '600 16.5px ' + fontStack;
        var tipLines = wrapCanvasLines(ctx, '喂法：' + m.tip, innerTextW - 24);
        var boxH = 18 + titleLines.length * 25 + 6 + tipLines.length * 23 + 14;
        return { med: m, titleLines: titleLines, tipLines: tipLines, boxH: boxH };
      });

      var medsTotalH =
        medLayouts.length > 0
          ? 34 +
            medLayouts.reduce(function (acc, ml) {
              return acc + ml.boxH + 10;
            }, 0)
          : 48;

      var infoBoxH =
        (foodLines.length + quirkLines.length + hideLines.length) * 26 + 42;
      var totalPetCardH = 92 + infoBoxH + medsTotalH + 22;

      return {
        pet: pet,
        foodLines: foodLines,
        quirkLines: quirkLines,
        hideLines: hideLines,
        medLayouts: medLayouts,
        infoBoxH: infoBoxH,
        totalH: totalPetCardH
      };
    });

    var em = state.emergency;
    ctx.font = '800 19px ' + fontStack;
    var vetTitleLines = wrapCanvasLines(
      ctx,
      (em.vetName || '常去宠物医院') + '  · 电话 ' + (em.vetPhone || '—'),
      innerTextW
    );
    ctx.font = '600 17.5px ' + fontStack;
    var addrLines = wrapCanvasLines(ctx, '医院地址：' + (em.vetAddr || '—'), innerTextW);
    var c1Lines = wrapCanvasLines(ctx, '🆘 紧急联络1：' + (em.contact1 || '—'), innerTextW);
    var c2Lines = wrapCanvasLines(ctx, '紧急联络2：' + (em.contact2 || '—'), innerTextW);
    var houseLines = wrapCanvasLines(ctx, '居家叮嘱：' + (em.houseNote || '—'), innerTextW);

    var emCardH =
      58 +
      vetTitleLines.length * 27 +
      (addrLines.length + c1Lines.length + c2Lines.length + houseLines.length) * 26 +
      36;

    var headerH = 196;
    var petsSumH = petLayouts.reduce(function (s, pl) {
      return s + pl.totalH + 20;
    }, 0);
    var footerH = 78;
    var totalH = 26 + headerH + 20 + petsSumH + emCardH + footerH;

    var dpr = Math.min(window.devicePixelRatio || 2, 2);
    canvas.width = W * dpr;
    canvas.height = totalH * dpr;
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

    // 1. 亚麻纸底色 + 深松绿药房抬头
    ctx.fillStyle = '#F6F1E8';
    ctx.fillRect(0, 0, W, totalH);

    ctx.strokeStyle = '#DFD6C7';
    ctx.lineWidth = 3;
    drawRoundRect(ctx, 12, 12, W - 24, totalH - 24, 14);
    ctx.stroke();

    var curY = 26;
    ctx.fillStyle = '#2D4A3E';
    drawRoundRect(ctx, padX, curY, cardW, headerH, 12);
    ctx.fill();

    ctx.fillStyle = '#EADBC4';
    ctx.font = '800 13px ' + fontStack;
    ctx.fillText('PAWSYNC · 家庭上门护理交接单', padX + 24, curY + 34);

    ctx.fillStyle = '#FFFDF9';
    ctx.font = '900 28px ' + fontStack;
    ctx.fillText('毛孩子喂养与用药交接卡', padX + 24, curY + 68);

    ctx.fillStyle = '#D7E5DC';
    ctx.font = '600 17px ' + fontStack;
    ctx.fillText(
      (em.familyName || '多宠家庭') + ' · 共 ' + state.pets.length + ' 只档案',
      padX + 24,
      curY + 98
    );

    ctx.fillStyle = '#F6F1E8';
    drawRoundRect(ctx, padX + 20, curY + 118, cardW - 40, 56, 8);
    ctx.fill();
    ctx.fillStyle = '#2D4A3E';
    ctx.font = '800 16.5px ' + fontStack;
    ctx.fillText('防重喂原则：喂前先核对看板，喂完立刻打卡', padX + 34, curY + 143);
    ctx.font = '500 14px ' + fontStack;
    ctx.fillStyle = '#595249';
    ctx.fillText('不确定家人是否喂过时，先发消息确认，切勿重复给药', padX + 34, curY + 164);

    curY += headerH + 20;

    // 3. 逐只渲染毛孩子全套档案与药单
    petLayouts.forEach(function (pl) {
      var pet = pl.pet;
      var accentColor = pet.species === 'dog' ? '#356B4F' : '#A85D22';

      ctx.fillStyle = '#FFFDF9';
      drawRoundRect(ctx, padX, curY, cardW, pl.totalH, 10);
      ctx.fill();
      ctx.strokeStyle = '#DFD6C7';
      ctx.lineWidth = 2;
      ctx.stroke();

      ctx.fillStyle = accentColor;
      ctx.fillRect(padX, curY, cardW, 6);

      ctx.fillStyle = pet.species === 'dog' ? '#EDF5F0' : '#FDF5EC';
      ctx.beginPath();
      ctx.arc(padX + 48, curY + 50, 26, 0, Math.PI * 2);
      ctx.fill();
      ctx.strokeStyle = accentColor;
      ctx.lineWidth = 2;
      ctx.stroke();

      ctx.fillStyle = accentColor;
      ctx.font = '800 22px ' + fontStack;
      ctx.textAlign = 'center';
      ctx.fillText(speciesGlyph(pet.species), padX + 48, curY + 58);
      ctx.textAlign = 'left';

      ctx.fillStyle = '#25211D';
      ctx.font = '900 24px ' + fontStack;
      ctx.fillText(pet.name, padX + 88, curY + 46);

      ctx.fillStyle = '#595249';
      ctx.font = '600 16px ' + fontStack;
      ctx.fillText(pet.meta + ' · ' + pet.weight + 'kg', padX + 88, curY + 72);

      if (pet.allergy) {
        ctx.font = '800 15px ' + fontStack;
        var badgeTxt = '忌：' + pet.allergy;
        var bw = ctx.measureText(badgeTxt).width + 22;
        ctx.fillStyle = '#FDF1EF';
        drawRoundRect(ctx, padX + cardW - bw - 22, curY + 28, bw, 32, 6);
        ctx.fill();
        ctx.strokeStyle = '#DFABA4';
        ctx.lineWidth = 1.5;
        ctx.stroke();
        ctx.fillStyle = '#B83B2E';
        ctx.fillText(badgeTxt, padX + cardW - bw - 11, curY + 49);
      }

      var infoY = curY + 90;
      ctx.fillStyle = '#F6F1E8';
      drawRoundRect(ctx, padX + 18, infoY, cardW - 36, pl.infoBoxH, 8);
      ctx.fill();

      var lineY = infoY + 27;
      ctx.font = '600 18px ' + fontStack;
      ctx.fillStyle = '#25211D';
      pl.foodLines.forEach(function (ln) {
        ctx.fillText(ln, padX + 30, lineY);
        lineY += 26;
      });
      lineY += 4;
      ctx.fillStyle = '#874817';
      pl.quirkLines.forEach(function (ln) {
        ctx.fillText(ln, padX + 30, lineY);
        lineY += 26;
      });
      lineY += 4;
      ctx.fillStyle = '#595249';
      pl.hideLines.forEach(function (ln) {
        ctx.fillText(ln, padX + 30, lineY);
        lineY += 26;
      });

      var medStartY = infoY + pl.infoBoxH + 14;
      if (pl.medLayouts.length === 0) {
        ctx.fillStyle = '#356B4F';
        ctx.font = '700 16.5px ' + fontStack;
        ctx.fillText('当前无处方药任务，按时换水添粮即可', padX + 24, medStartY + 22);
      } else {
        ctx.fillStyle = '#25211D';
        ctx.font = '800 17px ' + fontStack;
        ctx.fillText('用药与驱虫时刻表：', padX + 22, medStartY + 18);

        var mY = medStartY + 30;
        pl.medLayouts.forEach(function (ml) {
          ctx.fillStyle = '#EDF5F0';
          drawRoundRect(ctx, padX + 20, mY, cardW - 40, ml.boxH, 8);
          ctx.fill();
          ctx.strokeStyle = '#9CC0AA';
          ctx.lineWidth = 1.5;
          ctx.stroke();

          ctx.fillStyle = '#224734';
          ctx.font = '800 17px ' + fontStack;
          var ty = mY + 28;
          ml.titleLines.forEach(function (tln) {
            ctx.fillText(tln, padX + 32, ty);
            ty += 25;
          });

          ctx.fillStyle = '#43403B';
          ctx.font = '500 16px ' + fontStack;
          ty += 4;
          ml.tipLines.forEach(function (tl) {
            ctx.fillText(tl, padX + 32, ty);
            ty += 23;
          });

          mY += ml.boxH + 10;
        });
      }

      curY += pl.totalH + 20;
    });

    // 4. 紧急宠物医院与联系人卡
    ctx.fillStyle = '#FDF1EF';
    drawRoundRect(ctx, padX, curY, cardW, emCardH, 10);
    ctx.fill();
    ctx.strokeStyle = '#DFABA4';
    ctx.lineWidth = 2;
    ctx.stroke();

    ctx.fillStyle = '#8F291E';
    ctx.font = '900 20px ' + fontStack;
    ctx.fillText('常去宠物医院与紧急联络', padX + 24, curY + 38);

    ctx.fillStyle = '#25211D';
    ctx.font = '800 18.5px ' + fontStack;
    var ey = curY + 70;
    vetTitleLines.forEach(function (vln) {
      ctx.fillText(vln, padX + 24, ey);
      ey += 27;
    });

    ctx.font = '500 17px ' + fontStack;
    ey += 4;
    [addrLines, c1Lines, c2Lines, houseLines].forEach(function (group) {
      group.forEach(function (ln) {
        ctx.fillText(ln, padX + 24, ey);
        ey += 26;
      });
      ey += 3;
    });

    curY += emCardH + 24;

    ctx.fillStyle = '#887F74';
    ctx.font = '600 14.5px ' + fontStack;
    ctx.fillText(
      'PawSync 生成 · ' + getTodayKey() + ' ' + formatHHMM(new Date()),
      padX + 8,
      curY + 20
    );

    ctx.fillStyle = '#356B4F';
    ctx.font = '800 14.5px ' + fontStack;
    ctx.textAlign = 'right';
    ctx.fillText(
      state.proUnlocked ? '家庭终身版超清交接卡' : '多宠家庭防重喂护理单',
      W - padX - 8,
      curY + 20
    );
    ctx.textAlign = 'left';
  }

  function downloadHandoverPng() {
    renderHandoverCanvas();
    var canvas = document.getElementById('handoverCanvas');
    var filename = 'PawSync-宠托交接卡-' + getTodayKey() + '.png';

    function triggerDataUrl() {
      var dataUrl = canvas.toDataURL('image/png');
      var link = document.createElement('a');
      link.download = filename;
      link.href = dataUrl;
      document.body.appendChild(link);
      link.click();
      document.body.removeChild(link);
      playCheckinSound('cat');
      showToast('高清 PNG 宠托交接长图已下载，可直接发给宠托师或家人');
    }

    if (canvas.toBlob) {
      canvas.toBlob(function (blob) {
        if (!blob) {
          triggerDataUrl();
          return;
        }
        var url = URL.createObjectURL(blob);
        var link = document.createElement('a');
        link.download = filename;
        link.href = url;
        document.body.appendChild(link);
        link.click();
        document.body.removeChild(link);
        setTimeout(function () {
          URL.revokeObjectURL(url);
        }, 2000);
        playCheckinSound('cat');
        showToast('高清 PNG 宠托交接长图已下载，可直接发微信群');
      }, 'image/png');
    } else {
      triggerDataUrl();
    }
  }

  /* ==================== 家庭协同 JSON 口令串导出/导入 ==================== */
  function encodeSyncToken() {
    var payload = {
      v: 1,
      exportedBy: getActiveCaregiver().name,
      exportedAt: Date.now(),
      pets: state.pets,
      meds: state.meds,
      checkins: state.checkins,
      logs: state.logs,
      caregivers: state.caregivers,
      emergency: state.emergency,
      proUnlocked: state.proUnlocked
    };
    var json = JSON.stringify(payload);
    var b64 = btoa(unescape(encodeURIComponent(json)));
    return 'PAWSYNC1:' + b64;
  }

  function decodeAndApplySyncInput(rawInput) {
    var trimmed = String(rawInput || '').trim();
    if (!trimmed) {
      showToast('请先粘贴家人发来的同步口令或 JSON 数据');
      return;
    }

    var jsonStr = trimmed;
    var idx = trimmed.indexOf('PAWSYNC1:');
    if (idx !== -1) {
      var codePart = trimmed.slice(idx + 'PAWSYNC1:'.length).trim().split(/\s+/)[0];
      jsonStr = decodeURIComponent(escape(atob(codePart)));
    }

    var data = JSON.parse(jsonStr);
    if (!data || !Array.isArray(data.pets) || !Array.isArray(data.meds)) {
      throw new Error('口令格式不完整');
    }

    state.pets = data.pets;
    state.meds = data.meds;
    state.checkins = data.checkins || {};
    state.logs = data.logs || [];
    if (Array.isArray(data.caregivers) && data.caregivers.length) {
      state.caregivers = data.caregivers;
    }
    if (data.emergency) {
      state.emergency = data.emergency;
    }
    state.selectedPetFilter = 'all';
    saveState();
    playCheckinSound('dog');
    renderAll();
    showToast('家庭状态同步成功，已更新喂药记录与余药库存');
  }

  /* ==================== 弹窗表单交互（新增/编辑宠物、用药计划、成员） ==================== */
  function isProUnlocked() {
    if (state.proUnlocked) return true;
    try {
      if (window.MatrixSDK && typeof window.MatrixSDK.isPro === 'function' && window.MatrixSDK.isPro()) {
        return true;
      }
    } catch (_) {}
    return false;
  }

  function promptProUpgrade(reasonMsg) {
    showToast(reasonMsg || '免费版限维护 1 只毛孩子，解锁 Pro 版支持多宠家庭');
    var modal = document.getElementById('proModal');
    if (modal) {
      modal.hidden = false;
      return;
    }
    if (window.MatrixSDK && typeof window.MatrixSDK.openOnboardingFunnel === 'function') {
      window.MatrixSDK.openOnboardingFunnel(true);
    }
  }

  function openPetModal(petId) {
    if (!petId && !isProUnlocked() && state.pets.length >= 1) {
      promptProUpgrade('免费版限维护 1 只宠物档案，升级终身版可管理无限多宠。');
      return;
    }
    var modal = document.getElementById('petModal');
    var delBtn = document.getElementById('deletePetBtn');
    var titleEl = document.getElementById('petModalTitle');

    if (petId) {
      var pet = getPetById(petId);
      if (!pet) return;
      titleEl.textContent = '编辑毛孩子档案';
      document.getElementById('petEditId').value = pet.id;
      document.getElementById('petNameInput').value = pet.name;
      document.getElementById('petSpeciesSelect').value = pet.species || 'cat';
      document.getElementById('petMetaInput').value = pet.meta || '';
      document.getElementById('petWeightInput').value = pet.weight;
      document.getElementById('petAllergyInput').value = pet.allergy || '';
      document.getElementById('petFoodInput').value = pet.food || '';
      document.getElementById('petQuirkInput').value = pet.quirk || '';
      document.getElementById('petHidingInput').value = pet.hiding || '';
      selectEmojiInGroup('petEmojiPicker', pet.emoji);
      delBtn.hidden = state.pets.length <= 1;
    } else {
      titleEl.textContent = '新增宠物档案';
      document.getElementById('petForm').reset();
      document.getElementById('petEditId').value = '';
      selectEmojiInGroup('petEmojiPicker', '🐱');
      delBtn.hidden = true;
    }
    modal.hidden = false;
  }

  function selectEmojiInGroup(containerId, targetEmoji) {
    var btns = document.querySelectorAll('#' + containerId + ' .emoji-opt');
    var matched = false;
    btns.forEach(function (b) {
      if (b.getAttribute('data-emoji') === targetEmoji) {
        b.classList.add('active');
        matched = true;
      } else {
        b.classList.remove('active');
      }
    });
    if (!matched && btns[0]) {
      btns[0].classList.add('active');
    }
  }

  function getSelectedEmoji(containerId) {
    var act = document.querySelector('#' + containerId + ' .emoji-opt.active');
    return act ? act.getAttribute('data-emoji') : '🐱';
  }

  function openMedModal(medId) {
    var modal = document.getElementById('medModal');
    var petSel = document.getElementById('medPetSelect');
    petSel.innerHTML = state.pets
      .map(function (p) {
        return '<option value="' + escapeHtml(p.id) + '">' + escapeHtml(p.emoji + ' ' + p.name) + '</option>';
      })
      .join('');

    if (state.selectedPetFilter !== 'all' && getPetById(state.selectedPetFilter)) {
      petSel.value = state.selectedPetFilter;
    }

    var delBtn = document.getElementById('deleteMedBtn');
    var titleEl = document.getElementById('medModalTitle');

    if (medId) {
      var med = getMedById(medId);
      if (!med) return;
      titleEl.textContent = '编辑用药 / 驱虫计划';
      document.getElementById('medEditId').value = med.id;
      petSel.value = med.petId;
      document.getElementById('medNameInput').value = med.name;
      document.getElementById('medDoseInput').value = med.doseAmount;
      document.getElementById('medUnitSelect').value = med.doseUnit;
      document.getElementById('medTargetNote').value = med.targetNote || '';
      setFreqModeUI(med.freqType || 'daily');
      var boxes = document.querySelectorAll('#medSlotsPicker input[type="checkbox"]');
      boxes.forEach(function (cb) {
        cb.checked = (med.slots || []).indexOf(cb.value) !== -1;
      });
      document.getElementById('medIntervalDays').value = med.intervalDays || 2;
      document.getElementById('medIntervalSlot').value = (med.slots && med.slots[0]) || 'morning';
      document.getElementById('medMonthDay').value = med.monthDay || 10;
      document.getElementById('medCourseCurrent').value = med.courseCurrent || 1;
      document.getElementById('medCourseTotal').value = med.courseTotal || 0;
      document.getElementById('medStockInput').value = med.stockRemaining;
      document.getElementById('medTipInput').value = med.tip || '';
      delBtn.hidden = false;
    } else {
      titleEl.textContent = '新增用药 / 驱虫计划';
      document.getElementById('medForm').reset();
      document.getElementById('medEditId').value = '';
      if (state.selectedPetFilter !== 'all' && getPetById(state.selectedPetFilter)) {
        petSel.value = state.selectedPetFilter;
      }
      setFreqModeUI('daily');
      delBtn.hidden = true;
    }
    updateStockCalcPreview();
    modal.hidden = false;
  }

  function setFreqModeUI(freq) {
    document.querySelectorAll('#freqTypeGroup .freq-btn').forEach(function (btn) {
      btn.classList.toggle('active', btn.getAttribute('data-freq') === freq);
    });
    document.getElementById('dailySlotsField').hidden = freq !== 'daily';
    document.getElementById('intervalField').hidden = freq !== 'interval';
    document.getElementById('monthlyField').hidden = freq !== 'monthly';
  }

  function getActiveFreqMode() {
    var act = document.querySelector('#freqTypeGroup .freq-btn.active');
    return act ? act.getAttribute('data-freq') : 'daily';
  }

  function updateStockCalcPreview() {
    var dose = Math.max(0.01, Number(document.getElementById('medDoseInput').value) || 0.5);
    var stock = Math.max(0, Number(document.getElementById('medStockInput').value) || 0);
    var unit = document.getElementById('medUnitSelect').value;
    var count = Math.floor((stock + 1e-7) / dose);
    var previewEl = document.getElementById('stockCalcPreview');
    previewEl.textContent =
      '当前库存 ' +
      stock +
      unit +
      '，预计够喂 ' +
      count +
      ' 次剂量' +
      (count <= 3 ? '（已处于 ≤3 次预警线内）' : '（≤3 次时将自动提示补药）');
    previewEl.style.color = count <= 3 ? '#d97706' : '#059669';
  }

  /* ==================== 标签页切换 ==================== */
  function switchTab(tabName) {
    document.querySelectorAll('.main-tabs .tab-btn').forEach(function (btn) {
      var isMatch = btn.getAttribute('data-tab') === tabName;
      btn.classList.toggle('active', isMatch);
      btn.setAttribute('aria-selected', isMatch ? 'true' : 'false');
    });

    ['board', 'logs', 'handover'].forEach(function (name) {
      var panel = document.getElementById('tab-' + name);
      if (panel) panel.hidden = name !== tabName;
    });

    if (tabName === 'handover') {
      syncEmergencyFormInputs();
      renderHandoverCanvas();
    } else if (tabName === 'logs') {
      renderLogsTab();
    }
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  function renderAll() {
    renderHeaderAndCaregivers();
    renderPetsFilterBar();
    renderBoardSlots();
    renderLogsTab();
    syncEmergencyFormInputs();
    if (!document.getElementById('tab-handover').hidden) {
      renderHandoverCanvas();
    }
  }

  /* ==================== 全局事件绑定 ==================== */
  function bindEvents() {
    // 音效开关
    document.getElementById('soundToggleBtn').addEventListener('click', function () {
      state.soundEnabled = !state.soundEnabled;
      saveState();
      renderHeaderAndCaregivers();
      if (state.soundEnabled) playSoftTapSound();
      showToast(state.soundEnabled ? '打卡音效已开启' : '已切换为静音模式');
    });

    // 顶部与底部快捷跳转交接卡
    document.getElementById('topHandoverBtn').addEventListener('click', function () {
      playSoftTapSound();
      switchTab('handover');
    });
    document.getElementById('boardGenerateCardBtn').addEventListener('click', function () {
      playSoftTapSound();
      switchTab('handover');
    });
    document.getElementById('quickLogSymptomBtn').addEventListener('click', function () {
      playSoftTapSound();
      switchTab('logs');
    });
    document.getElementById('quickSyncCodeBtn').addEventListener('click', function () {
      playSoftTapSound();
      switchTab('handover');
      setTimeout(function () {
        document.getElementById('syncCodeTextarea').scrollIntoView({ behavior: 'smooth', block: 'center' });
      }, 120);
    });

    // 主导航切换
    document.querySelector('.main-tabs').addEventListener('click', function (e) {
      var btn = e.target.closest('.tab-btn');
      if (!btn) return;
      switchTab(btn.getAttribute('data-tab'));
    });

    // 喂药人切换 & 新增成员
    document.getElementById('caregiverList').addEventListener('click', function (e) {
      var addBtn = e.target.closest('#openAddCgBtn');
      if (addBtn) {
        document.getElementById('caregiverForm').reset();
        selectEmojiInGroup('cgEmojiPicker', '外');
        document.getElementById('caregiverModal').hidden = false;
        return;
      }
      var pill = e.target.closest('.caregiver-pill[data-cg-id]');
      if (!pill) return;
      state.activeCaregiverId = pill.getAttribute('data-cg-id');
      saveState();
      playSoftTapSound();
      renderHeaderAndCaregivers();
      var cg = getActiveCaregiver();
      showToast('已切换当前喂药人为【' + cg.emoji + ' ' + cg.name + '】');
    });

    // 宠物筛选与编辑
    document.getElementById('petsFilterBar').addEventListener('click', function (e) {
      var editBtn = e.target.closest('[data-edit-pet]');
      if (editBtn) {
        e.stopPropagation();
        openPetModal(editBtn.getAttribute('data-edit-pet'));
        return;
      }
      var chip = e.target.closest('[data-pet-filter]');
      if (!chip) return;
      state.selectedPetFilter = chip.getAttribute('data-pet-filter');
      saveState();
      renderPetsFilterBar();
      renderBoardSlots();
    });

    document.getElementById('addPetBtn').addEventListener('click', function () {
      openPetModal(null);
    });

    // 余药不足筛选切换
    document.getElementById('lowStockFilterTrigger').addEventListener('click', function () {
      state.onlyLowStock = !state.onlyLowStock;
      saveState();
      renderBoardSlots();
      showToast(state.onlyLowStock ? '当前仅展示余药 ≤3次 的预警药品' : '已恢复展示全部用药任务');
    });

    document.getElementById('openAddMedBtn').addEventListener('click', function () {
      openMedModal(null);
    });

    // 看板卡片点击：打卡 / 编辑 / 补库 / 已喂卡片防重喂拦截
    document.getElementById('slotsContainer').addEventListener('click', function (e) {
      var clearBtn = e.target.closest('#clearFilterBtn');
      if (clearBtn) {
        state.selectedPetFilter = 'all';
        state.onlyLowStock = false;
        saveState();
        renderPetsFilterBar();
        renderBoardSlots();
        return;
      }

      var editBtn = e.target.closest('[data-edit-med]');
      if (editBtn) {
        e.stopPropagation();
        openMedModal(editBtn.getAttribute('data-edit-med'));
        return;
      }

      var restockBtn = e.target.closest('[data-restock-med]');
      if (restockBtn) {
        e.stopPropagation();
        quickRestockMed(restockBtn.getAttribute('data-restock-med'));
        return;
      }

      var checkinBtn = e.target.closest('[data-checkin-med]');
      if (checkinBtn) {
        e.stopPropagation();
        handleMedCardAction(
          checkinBtn.getAttribute('data-checkin-med'),
          checkinBtn.getAttribute('data-checkin-slot')
        );
        return;
      }

      // 点击已喂绿卡任意位置 -> 触发防重喂强警告弹窗！
      var fedCard = e.target.closest('.med-card.is-fed');
      if (fedCard) {
        handleMedCardAction(
          fedCard.getAttribute('data-card-med'),
          fedCard.getAttribute('data-card-slot')
        );
      }
    });

    // 防重喂弹窗按钮
    document.getElementById('closeOverdoseModalBtn').addEventListener('click', function () {
      document.getElementById('overdoseModal').hidden = true;
      activeOverdoseContext = null;
    });
    document.getElementById('undoCheckinBtn').addEventListener('click', function () {
      undoMistakeCheckin();
    });

    // 通用关闭弹窗按钮与点击遮罩关闭
    document.querySelectorAll('[data-close-modal]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        var id = btn.getAttribute('data-close-modal');
        document.getElementById(id).hidden = true;
      });
    });

    document.querySelectorAll('.modal-backdrop').forEach(function (backdrop) {
      backdrop.addEventListener('click', function (e) {
        if (e.target === backdrop && backdrop.id !== 'overdoseModal') {
          backdrop.hidden = true;
        }
      });
    });

    // Emoji 选择器交互
    document.getElementById('petEmojiPicker').addEventListener('click', function (e) {
      var opt = e.target.closest('.emoji-opt');
      if (!opt) return;
      selectEmojiInGroup('petEmojiPicker', opt.getAttribute('data-emoji'));
      var sp = opt.getAttribute('data-species');
      if (sp) document.getElementById('petSpeciesSelect').value = sp;
    });

    document.getElementById('cgEmojiPicker').addEventListener('click', function (e) {
      var opt = e.target.closest('.emoji-opt');
      if (!opt) return;
      selectEmojiInGroup('cgEmojiPicker', opt.getAttribute('data-emoji'));
    });

    // 保存宠物表单
    document.getElementById('petForm').addEventListener('submit', function (e) {
      e.preventDefault();
      var editId = document.getElementById('petEditId').value;
      var name = document.getElementById('petNameInput').value.trim();
      var species = document.getElementById('petSpeciesSelect').value;
      var meta = document.getElementById('petMetaInput').value.trim();
      var weight = roundDose(parseFloat(document.getElementById('petWeightInput').value) || 4.0);
      var allergy = document.getElementById('petAllergyInput').value.trim();
      var food = document.getElementById('petFoodInput').value.trim();
      var quirk = document.getElementById('petQuirkInput').value.trim();
      var hiding = document.getElementById('petHidingInput').value.trim();
      var emoji = getSelectedEmoji('petEmojiPicker');

      if (!name) return;

      if (editId) {
        var existing = getPetById(editId);
        if (existing) {
          existing.name = name;
          existing.emoji = emoji;
          existing.species = species;
          existing.meta = meta;
          if (existing.weight !== weight) {
            existing.weightHistory = (existing.weightHistory || [existing.weight]).concat([weight]).slice(-8);
          }
          existing.weight = weight;
          existing.allergy = allergy;
          existing.food = food;
          existing.quirk = quirk;
          existing.hiding = hiding;
        }
      } else {
        if (!isProUnlocked() && state.pets.length >= 1) {
          document.getElementById('petModal').hidden = true;
          promptProUpgrade('免费版限维护 1 只宠物档案，升级终身版可管理无限多宠。');
          return;
        }
        var newPet = {
          id: uid('pet'),
          name: name,
          emoji: emoji,
          species: species,
          meta: meta,
          weight: weight,
          allergy: allergy,
          food: food,
          quirk: quirk,
          hiding: hiding,
          weightHistory: [weight]
        };
        state.pets.push(newPet);
      }

      document.getElementById('petModal').hidden = true;
      saveState();
      playCheckinSound(species);
      renderAll();
      autoSyncToCloudRoom('更新毛孩子档案：' + name);
      showToast('宠物【' + name + '】档案已保存');
    });

    // 删除宠物
    document.getElementById('deletePetBtn').addEventListener('click', function () {
      var editId = document.getElementById('petEditId').value;
      if (!editId || state.pets.length <= 1) return;
      var pet = getPetById(editId);
      state.pets = state.pets.filter(function (p) {
        return p.id !== editId;
      });
      state.meds = state.meds.filter(function (m) {
        return m.petId !== editId;
      });
      if (state.selectedPetFilter === editId) state.selectedPetFilter = 'all';
      document.getElementById('petModal').hidden = true;
      saveState();
      renderAll();
      showToast('已移除【' + (pet ? pet.name : '') + '】档案');
    });

    // 用药计划表单交互
    document.getElementById('freqTypeGroup').addEventListener('click', function (e) {
      var btn = e.target.closest('.freq-btn');
      if (!btn) return;
      setFreqModeUI(btn.getAttribute('data-freq'));
    });

    document.getElementById('medQuickNameTags').addEventListener('click', function (e) {
      var tag = e.target.closest('[data-fill-name]');
      if (!tag) return;
      document.getElementById('medNameInput').value = tag.getAttribute('data-fill-name');
      document.getElementById('medUnitSelect').value = tag.getAttribute('data-unit');
      document.getElementById('medDoseInput').value = tag.getAttribute('data-dose');
      updateStockCalcPreview();
    });

    document.getElementById('medQuickTipTags').addEventListener('click', function (e) {
      var tag = e.target.closest('[data-tip]');
      if (!tag) return;
      document.getElementById('medTipInput').value = tag.getAttribute('data-tip');
    });

    ['medDoseInput', 'medStockInput', 'medUnitSelect'].forEach(function (id) {
      document.getElementById(id).addEventListener('input', updateStockCalcPreview);
      document.getElementById(id).addEventListener('change', updateStockCalcPreview);
    });

    document.getElementById('medForm').addEventListener('submit', function (e) {
      e.preventDefault();
      var editId = document.getElementById('medEditId').value;
      var petId = document.getElementById('medPetSelect').value;
      var name = document.getElementById('medNameInput').value.trim();
      var doseAmount = roundDose(parseFloat(document.getElementById('medDoseInput').value) || 1);
      var doseUnit = document.getElementById('medUnitSelect').value;
      var targetNote = document.getElementById('medTargetNote').value.trim();
      var freqType = getActiveFreqMode();

      var slots = ['morning'];
      var intervalDays = 1;
      var monthDay = 10;

      if (freqType === 'daily') {
        slots = [];
        document.querySelectorAll('#medSlotsPicker input[type="checkbox"]:checked').forEach(function (cb) {
          slots.push(cb.value);
        });
        if (slots.length === 0) {
          showToast('请至少勾选一个每日投喂时段（早/午/晚）');
          return;
        }
      } else if (freqType === 'interval') {
        intervalDays = Math.max(2, parseInt(document.getElementById('medIntervalDays').value, 10) || 2);
        slots = [document.getElementById('medIntervalSlot').value || 'morning'];
      } else if (freqType === 'monthly') {
        monthDay = Math.min(31, Math.max(1, parseInt(document.getElementById('medMonthDay').value, 10) || 10));
        slots = ['periodic'];
      }

      var courseCurrent = Math.max(1, parseInt(document.getElementById('medCourseCurrent').value, 10) || 1);
      var courseTotal = Math.max(0, parseInt(document.getElementById('medCourseTotal').value, 10) || 0);
      var stockRemaining = Math.max(0, roundDose(parseFloat(document.getElementById('medStockInput').value) || 0));
      var tip = document.getElementById('medTipInput').value.trim() || '按时定量投喂，喂完安抚鼓励';

      if (editId) {
        var med = getMedById(editId);
        if (med) {
          med.petId = petId;
          med.name = name;
          med.doseAmount = doseAmount;
          med.doseUnit = doseUnit;
          med.targetNote = targetNote;
          med.freqType = freqType;
          med.slots = slots;
          med.intervalDays = intervalDays;
          med.monthDay = monthDay;
          med.courseCurrent = courseCurrent;
          med.courseTotal = courseTotal;
          med.stockRemaining = stockRemaining;
          med.tip = tip;
        }
      } else {
        state.meds.push({
          id: uid('med'),
          petId: petId,
          name: name,
          subLabel: '',
          doseAmount: doseAmount,
          doseUnit: doseUnit,
          targetNote: targetNote,
          freqType: freqType,
          slots: slots,
          intervalDays: intervalDays,
          monthDay: monthDay,
          courseCurrent: courseCurrent,
          courseTotal: courseTotal,
          stockRemaining: stockRemaining,
          tip: tip,
          lastFedAt: null
        });
      }

      document.getElementById('medModal').hidden = true;
      saveState();
      playSoftTapSound();
      renderAll();
      autoSyncToCloudRoom('更新用药计划：' + name);
      showToast('用药计划【' + name + '】已更新到看板！');
    });

    document.getElementById('deleteMedBtn').addEventListener('click', function () {
      var editId = document.getElementById('medEditId').value;
      if (!editId) return;
      state.meds = state.meds.filter(function (m) {
        return m.id !== editId;
      });
      document.getElementById('medModal').hidden = true;
      saveState();
      renderAll();
      showToast('已删除该用药计划');
    });

    // 新增喂药人表单
    document.getElementById('caregiverForm').addEventListener('submit', function (e) {
      e.preventDefault();
      var name = document.getElementById('cgNameInput').value.trim();
      if (!name) return;
      var emoji = getSelectedEmoji('cgEmojiPicker');
      var newCg = { id: uid('cg'), name: name, emoji: emoji };
      state.caregivers.push(newCg);
      state.activeCaregiverId = newCg.id;
      document.getElementById('caregiverModal').hidden = true;
      saveState();
      playSoftTapSound();
      renderHeaderAndCaregivers();
      showToast('已添加并切换为【' + emoji + ' ' + name + '】');
    });

    // 随手记症状标签选择与提交
    document.getElementById('symptomChips').addEventListener('click', function (e) {
      var chip = e.target.closest('.symptom-chip');
      if (!chip) return;
      chip.classList.toggle('selected');
    });

    document.getElementById('symptomLogForm').addEventListener('submit', function (e) {
      e.preventDefault();
      var petId = document.getElementById('logPetSelect').value;
      var weightVal = parseFloat(document.getElementById('logWeightInput').value);
      var hasWeight = !isNaN(weightVal) && weightVal > 0;
      var note = document.getElementById('logNoteInput').value.trim();
      var tags = [];
      document.querySelectorAll('#symptomChips .symptom-chip.selected').forEach(function (c) {
        tags.push(c.getAttribute('data-tag'));
      });

      if (!hasWeight && tags.length === 0 && !note) {
        showToast('请至少填写体重、勾选状态标签或写一句观察备注');
        return;
      }

      var pet = getPetById(petId);
      if (pet && hasWeight) {
        var cleanW = roundDose(weightVal);
        pet.weight = cleanW;
        pet.weightHistory = (pet.weightHistory || []).concat([cleanW]).slice(-8);
      }

      var cg = getActiveCaregiver();
      state.logs.unshift({
        id: uid('log'),
        petId: petId,
        weight: hasWeight ? roundDose(weightVal) : null,
        tags: tags,
        note: note,
        caregiverName: cg.name,
        caregiverEmoji: cg.emoji,
        createdAt: Date.now()
      });

      document.getElementById('logWeightInput').value = '';
      document.getElementById('logNoteInput').value = '';
      document.querySelectorAll('#symptomChips .symptom-chip.selected').forEach(function (c) {
        c.classList.remove('selected');
      });

      saveState();
      playCheckinSound(pet ? pet.species : 'cat');
      renderAll();
      showToast('体征日志已记录，复诊时可随时翻阅');
    });

    // 交接卡紧急信息编辑与 PNG 下载
    document.getElementById('emergencyForm').addEventListener('submit', function (e) {
      e.preventDefault();
      state.emergency = {
        familyName: document.getElementById('emFamilyName').value.trim(),
        vetName: document.getElementById('emVetName').value.trim(),
        vetPhone: document.getElementById('emVetPhone').value.trim(),
        vetAddr: document.getElementById('emVetAddr').value.trim(),
        contact1: document.getElementById('emContact1').value.trim(),
        contact2: document.getElementById('emContact2').value.trim(),
        houseNote: document.getElementById('emHouseNote').value.trim()
      };
      document.getElementById('emergencyEditorDetails').open = false;
      saveState();
      playSoftTapSound();
      renderHandoverCanvas();
      showToast('医院与紧急联系人已更新至交接长图');
    });

    document.getElementById('downloadHandoverPngBtn').addEventListener('click', function () {
      downloadHandoverPng();
    });

    document.getElementById('refreshCanvasBtn').addEventListener('click', function () {
      playSoftTapSound();
      renderHandoverCanvas();
      showToast('宠托交接长图已刷新至最新数据');
    });

    // 家庭协同同步码导出/导入/恢复示例
    document.getElementById('exportSyncBtn').addEventListener('click', function () {
      var token = encodeSyncToken();
      var cg = getActiveCaregiver();
      var shareText =
        '【PawSync 毛孩子家庭同步码】由 ' +
        cg.emoji +
        cg.name +
        ' 更新于 ' +
        formatHHMM(new Date()) +
        '，复制整段粘贴进看板即可同步防重喂记录：\n' +
        token;
      document.getElementById('syncCodeTextarea').value = token;
      copyTextSafe(shareText, function (ok) {
        playSoftTapSound();
        showToast(
          ok
            ? '家庭同步口令已复制到剪贴板'
            : '同步口令已生成在下方文本框，请全选复制'
        );
      });
    });

    document.getElementById('downloadJsonBtn').addEventListener('click', function () {
      var json = JSON.stringify(state, null, 2);
      var blob = new Blob([json], { type: 'application/json;charset=utf-8' });
      var url = URL.createObjectURL(blob);
      var a = document.createElement('a');
      a.download = 'PawSync-家庭协同备份-' + getTodayKey() + '.json';
      a.href = url;
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
      setTimeout(function () {
        URL.revokeObjectURL(url);
      }, 1500);
      playSoftTapSound();
      showToast('家庭协同 JSON 备份已下载');
    });

    document.getElementById('importSyncBtn').addEventListener('click', function () {
      var raw = document.getElementById('syncCodeTextarea').value;
      try {
        decodeAndApplySyncInput(raw);
      } catch (err) {
        playOverdoseAlertSound();
        showToast('同步口令解析失败，请确认粘贴了完整的 PAWSYNC1:... 口令或 JSON');
      }
    });

    document.getElementById('resetDemoBtn').addEventListener('click', function () {
      state = buildDefaultState();
      saveState(state);
      document.getElementById('syncCodeTextarea').value = '';
      playSoftTapSound();
      renderAll();
      showToast('↺ 已恢复开箱多宠家庭示例数据（橘座 / 煤球 / 豆包）');
    });

    // ¥45 买断终身家庭版演示激活
    document.getElementById('unlockProBtn').addEventListener('click', function () {
      if (state.proUnlocked) {
        showToast('您已是 PawSync 终身家庭版用户，无需重复购买');
        return;
      }
      state.proUnlocked = true;
      saveState();
      if (window.MatrixSDK) {
        try {
          localStorage.setItem('mfsdk_pro_08-pawsync-meds', '1');
          window.MatrixSDK._updateFabLabel && window.MatrixSDK._updateFabLabel();
          window.MatrixSDK.track('purchase_converted', { plan: 'family_lifetime_45' });
        } catch (e) {}
      }
      playCheckinSound('dog');
      renderAll();
      showToast('演示买断成功，已永久解锁【PawSync 终身家庭版 PRO】');
    });

    bindCloudRoomEvents();
  }

  /* ==================== ☁️ 6位家庭房间码多机实时云同步引擎 ==================== */
  var cloudSync = (function () {
    try {
      var saved = JSON.parse(localStorage.getItem(CLOUD_ROOM_KEY) || 'null');
      if (saved && saved.code) {
        return {
          code: String(saved.code).toUpperCase(),
          connected: Boolean(saved.connected),
          version: Number(saved.version) || 0,
          updatedBy: saved.updatedBy || '',
          offline: false,
          panelOpen: false,
          isSyncing: false
        };
      }
    } catch (e) {}
    return {
      code: 'DEMO88',
      connected: false,
      version: 0,
      updatedBy: '',
      offline: false,
      panelOpen: false,
      isSyncing: false
    };
  })();

  function persistCloudMeta() {
    try {
      localStorage.setItem(
        CLOUD_ROOM_KEY,
        JSON.stringify({
          code: cloudSync.code,
          connected: cloudSync.connected,
          version: cloudSync.version,
          updatedBy: cloudSync.updatedBy
        })
      );
    } catch (e) {}
  }

  function generateSixCharRoomCode() {
    var chars = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
    var out = 'PW';
    for (var i = 0; i < 4; i++) {
      out += chars.charAt(Math.floor(Math.random() * chars.length));
    }
    return out;
  }

  function buildPortalPassHref(roomCode) {
    var c = encodeURIComponent(String(roomCode || 'DEMO88').toUpperCase());
    return '../../portal/pass.html?code=' + c;
  }

  function buildCloudRoomPayload() {
    var slotLabelMap = {
      morning: '早间档',
      noon: '午间档',
      evening: '晚间档',
      periodic: '周期驱虫'
    };
    var summaryLogs = [];
    SLOT_DEFS.forEach(function (sd) {
      state.meds.forEach(function (med) {
        var pet = getPetById(med.petId);
        if (!pet) return;
        var slots = med.slots && med.slots.length ? med.slots : ['morning'];
        if (slots.indexOf(sd.key) === -1) return;
        var chk = state.checkins[makeTaskKey(med.id, sd.key)];
        var medDesc =
          med.name +
          ' ' +
          med.doseAmount +
          med.doseUnit +
          (med.targetNote ? ' (' + med.targetNote + ')' : '');
        if (chk) {
          summaryLogs.push({
            pet: pet.name,
            med: medDesc,
            by: (chk.caregiverEmoji ? chk.caregiverEmoji + ' ' : '') + chk.caregiverName,
            time: chk.displayTime,
            status: 'done'
          });
        } else {
          summaryLogs.push({
            pet: pet.name,
            med: medDesc,
            by: '待投喂',
            time: slotLabelMap[sd.key] || sd.title,
            status: 'pending'
          });
        }
      });
    });

    return {
      familyName: (state.emergency && state.emergency.familyName) || '毛孩子温馨小家',
      pets: state.pets.map(function (p) {
        return {
          name: p.name,
          icon: p.emoji || '🐾',
          meta: [p.meta, p.weight ? p.weight + 'kg' : '', p.allergy].filter(Boolean).join(' · ')
        };
      }),
      logs: summaryLogs,
      fullState: {
        todayKey: getTodayKey(),
        pets: state.pets,
        meds: state.meds,
        checkins: state.checkins,
        caregivers: state.caregivers,
        logs: state.logs,
        emergency: state.emergency
      }
    };
  }

  function mergeRemotePayloadIntoLocal(payload) {
    if (!payload || typeof payload !== 'object') return false;

    if (payload.fullState && Array.isArray(payload.fullState.pets) && Array.isArray(payload.fullState.meds)) {
      var fs = payload.fullState;
      var todayStr = getTodayKey();
      state.pets = fs.pets;
      state.meds = fs.meds;
      var mergedCheckins = Object.assign({}, fs.checkins || {});
      Object.keys(state.checkins || {}).forEach(function (k) {
        var localEntry = state.checkins[k];
        if (localEntry && localEntry.dateKey === todayStr && !mergedCheckins[k]) {
          mergedCheckins[k] = localEntry;
        }
      });
      state.checkins = mergedCheckins;
      if (Array.isArray(fs.caregivers) && fs.caregivers.length > 0) {
        state.caregivers = fs.caregivers;
      }
      if (Array.isArray(fs.logs)) {
        state.logs = fs.logs;
      }
      if (fs.emergency && typeof fs.emergency === 'object') {
        state.emergency = fs.emergency;
      }
      saveState();
      renderAll();
      return true;
    }

    // 兼容云端预置种子房间 DEMO88（含 familyName / pets / logs 摘要结构）
    if (payload.familyName && state.emergency) {
      state.emergency.familyName = payload.familyName;
    }
    if (Array.isArray(payload.logs)) {
      var todayKey = getTodayKey();
      payload.logs.forEach(function (item) {
        if (!item || item.status !== 'done') return;
        var pet = state.pets.find(function (p) {
          return p.name === item.pet;
        });
        if (!pet) return;
        var med = state.meds.find(function (m) {
          return m.petId === pet.id && item.med && item.med.indexOf(m.name.slice(0, 2)) !== -1;
        });
        if (!med) return;
        var slotKey = (med.slots && med.slots[0]) || 'morning';
        var tKey = makeTaskKey(med.id, slotKey);
        if (!state.checkins[tKey]) {
          var rawBy = String(item.by || '家人').trim();
          state.checkins[tKey] = {
            medId: med.id,
            slotKey: slotKey,
            dateKey: todayKey,
            caregiverId: 'cg_cloud',
            caregiverName: rawBy.replace(/^[^\u4e00-\u9fa5A-Za-z0-9]+\s*/, '') || rawBy,
            caregiverEmoji: '☁️',
            checkedAt: Date.now() - 15 * 60 * 1000,
            displayTime: item.time || formatHHMM(new Date()),
            gapText: '云端同步',
            doseDeducted: med.doseAmount
          };
        }
      });
    }
    saveState();
    renderAll();
    return false;
  }

  function renderCloudSyncUI() {
    var pill = document.getElementById('toggleCloudSyncBtn');
    var headerLabel = document.getElementById('headerCloudLabel');
    var panel = document.getElementById('cloudRoomPanel');
    var badge = document.getElementById('cloudRoomStatusBadge');
    var subText = document.getElementById('cloudRoomSubText');
    var input = document.getElementById('cloudRoomInput');
    var bindBtn = document.getElementById('bindCloudRoomBtn');
    var refreshBtn = document.getElementById('refreshCloudRoomBtn');
    var unlinkBtn = document.getElementById('unlinkCloudRoomBtn');
    var openLink = document.getElementById('openPortalPassBtn');

    if (!panel || !pill) return;
    panel.hidden = !cloudSync.panelOpen;

    var code = (cloudSync.code || 'DEMO88').toUpperCase();
    if (document.activeElement !== input) {
      input.value = code;
    }

    var passHref = buildPortalPassHref(code);
    openLink.href = passHref;
    openLink.textContent = '打开免安装家庭云看板 (' + code + ') ›';

    if (cloudSync.connected && !cloudSync.offline) {
      pill.classList.add('is-online');
      panel.classList.add('is-online');
      headerLabel.textContent = '云 · ' + code;
      badge.className = 'cloud-status-badge online';
      badge.textContent = '实时同步中 · v' + (cloudSync.version || 1);
      subText.textContent =
        '房间【' +
        code +
        '】已连接' +
        (cloudSync.updatedBy ? '（最近：' + cloudSync.updatedBy + '）' : '') +
        '，打卡自动同步。';
      bindBtn.textContent = '立即推送';
      refreshBtn.hidden = false;
      unlinkBtn.hidden = false;
    } else if (cloudSync.connected && cloudSync.offline) {
      pill.classList.remove('is-online');
      panel.classList.remove('is-online');
      headerLabel.textContent = '离线 · ' + code;
      badge.className = 'cloud-status-badge offline-warn';
      badge.textContent = '本地离线 (' + code + ')';
      subText.textContent = '未连接云端，打卡已存本机，联网后点击重试。';
      bindBtn.textContent = '重试同步';
      refreshBtn.hidden = false;
      unlinkBtn.hidden = false;
    } else {
      pill.classList.remove('is-online');
      panel.classList.remove('is-online');
      headerLabel.textContent = '云同步';
      badge.className = 'cloud-status-badge';
      badge.textContent = '未绑定房间';
      subText.textContent = '连接示例房间 DEMO88 或自建 6 位码，全家实时共享防重喂。';
      bindBtn.textContent = '绑定同步';
      refreshBtn.hidden = true;
      unlinkBtn.hidden = true;
    }
  }

  async function connectOrSyncCloudRoom(targetCode, forcePullFirst) {
    var cleanCode = String(targetCode || document.getElementById('cloudRoomInput').value || '')
      .trim()
      .toUpperCase()
      .replace(/[^A-Z0-9_-]/g, '')
      .slice(0, 10);

    if (cleanCode.length < 4) {
      showToast('请输入至少 4~6 位字母或数字家庭房间码（如 DEMO88）');
      return;
    }

    cloudSync.code = cleanCode;
    cloudSync.isSyncing = true;
    var bindBtn = document.getElementById('bindCloudRoomBtn');
    if (bindBtn) {
      bindBtn.disabled = true;
      bindBtn.textContent = '同步中...';
    }

    try {
      if (!window.MatrixSDK || typeof window.MatrixSDK.getRoom !== 'function') {
        throw new Error('MatrixSDK unavailable');
      }
      var cg = getActiveCaregiver();
      var operatorLabel = cg.emoji + ' ' + cg.name;

      if (forcePullFirst) {
        var remote = await window.MatrixSDK.getRoom(cleanCode);
        if (remote && remote.found && remote.payload) {
          var hadFull = mergeRemotePayloadIntoLocal(remote.payload);
          cloudSync.connected = true;
          cloudSync.offline = false;
          cloudSync.version = Number(remote.version) || 1;
          cloudSync.updatedBy = remote.updated_by || '家庭成员';
          // 示例只读房间 DEMO88 不可回写（后端返回 403），仅对自建房间执行快照升级
          if (!hadFull && cleanCode !== 'DEMO88') {
            var upRes = await window.MatrixSDK.saveRoom(cleanCode, buildCloudRoomPayload(), operatorLabel);
            if (upRes && upRes.version) cloudSync.version = upRes.version;
          }
          persistCloudMeta();
          renderCloudSyncUI();
          playCheckinSound('cat');
          showToast(
            cleanCode === 'DEMO88'
              ? '已连接只读示例房间【DEMO88】，打卡将保存本机；新建 6 位码可全家双向同步。'
              : '已连接家庭房间【' + cleanCode + '】并拉取最新喂药状态'
          );
          return;
        }
      }

      // 房间不存在或主动推送当前档案与打卡状态上云
      var saveRes = await window.MatrixSDK.saveRoom(cleanCode, buildCloudRoomPayload(), operatorLabel);
      if (saveRes && saveRes.ok === false) {
        cloudSync.connected = true;
        cloudSync.offline = saveRes.status === 403 ? false : true;
        persistCloudMeta();
        renderCloudSyncUI();
        showToast(
          saveRes.status === 403
            ? '示例房间【' + cleanCode + '】为只读演示，打卡已存本机；输入新 6 位码即可双向云同步。'
            : '云端同步失败：' + (saveRes.error || '请稍后重试')
        );
        return;
      }
      cloudSync.connected = true;
      cloudSync.offline = false;
      cloudSync.version = (saveRes && saveRes.version) || 1;
      cloudSync.updatedBy = operatorLabel;
      persistCloudMeta();
      renderCloudSyncUI();
      playCheckinSound('dog');
      showToast('家庭房间【' + cleanCode + '】已实时上云（v' + cloudSync.version + '）');
    } catch (err) {
      cloudSync.connected = true;
      cloudSync.offline = true;
      persistCloudMeta();
      renderCloudSyncUI();
      showToast('云端未连接(离线模式)，已记录房间码【' + cleanCode + '】并安全保存本机');
    } finally {
      cloudSync.isSyncing = false;
      if (bindBtn) bindBtn.disabled = false;
      renderCloudSyncUI();
    }
  }

  async function autoSyncToCloudRoom(reasonLabel) {
    if (!cloudSync.connected || !cloudSync.code || cloudSync.isSyncing) return;
    try {
      if (!window.MatrixSDK || typeof window.MatrixSDK.saveRoom !== 'function') return;
      var cg = getActiveCaregiver();
      var operatorLabel = cg.emoji + ' ' + cg.name;
      var expectedVer = cloudSync.version ? Number(cloudSync.version) : null;
      var res = await window.MatrixSDK.saveRoom(
        cloudSync.code,
        buildCloudRoomPayload(),
        operatorLabel,
        expectedVer !== null ? { expectedVersion: expectedVer } : undefined
      );
      if (res && res.status === 409 && typeof window.MatrixSDK.getRoom === 'function') {
        var latest = await window.MatrixSDK.getRoom(cloudSync.code);
        if (latest && latest.found) {
          mergeRemotePayloadIntoLocal(latest.payload);
          cloudSync.version = Number(latest.version || 1);
          res = await window.MatrixSDK.saveRoom(cloudSync.code, buildCloudRoomPayload(), operatorLabel, {
            expectedVersion: cloudSync.version
          });
        }
      }
      if (res && res.ok) {
        cloudSync.offline = false;
        cloudSync.version = res.version || cloudSync.version + 1;
        cloudSync.updatedBy = operatorLabel;
        persistCloudMeta();
        renderCloudSyncUI();
      } else if (res && res.status === 403) {
        showToast('示例房间【' + cloudSync.code + '】为只读演示，打卡已存本机；新建 6 位码即可双向同步。');
      }
    } catch (err) {
      cloudSync.offline = true;
      renderCloudSyncUI();
      showToast('离线本地打卡已保存（云端暂未连接，' + (reasonLabel || '待恢复同步') + '）');
    }
  }

  async function pollCloudRoomUpdates() {
    if (!cloudSync.connected || cloudSync.offline || cloudSync.isSyncing || document.hidden) return;
    try {
      if (!window.MatrixSDK || typeof window.MatrixSDK.getRoom !== 'function') return;
      var remote = await window.MatrixSDK.getRoom(cloudSync.code);
      if (remote && remote.found && Number(remote.version) > Number(cloudSync.version || 0)) {
        mergeRemotePayloadIntoLocal(remote.payload);
        cloudSync.version = Number(remote.version);
        cloudSync.updatedBy = remote.updated_by || '家人';
        persistCloudMeta();
        renderCloudSyncUI();
        showToast('实时同步：' + cloudSync.updatedBy + ' 刚刚更新了喂药看板 (v' + cloudSync.version + ')');
      }
    } catch (_) {
      // 后台轮询静默容错
    }
  }

  function bindCloudRoomEvents() {
    document.getElementById('toggleCloudSyncBtn').addEventListener('click', function () {
      cloudSync.panelOpen = !cloudSync.panelOpen;
      playSoftTapSound();
      renderCloudSyncUI();
    });

    document.getElementById('bindCloudRoomBtn').addEventListener('click', function () {
      var inputCode = document.getElementById('cloudRoomInput').value;
      var pullFirst = !cloudSync.connected || inputCode.trim().toUpperCase() !== cloudSync.code;
      connectOrSyncCloudRoom(inputCode, pullFirst);
    });

    document.getElementById('cloudRoomInput').addEventListener('keydown', function (e) {
      if (e.key === 'Enter') {
        e.preventDefault();
        connectOrSyncCloudRoom(this.value, true);
      }
    });

    document.getElementById('connectDemoRoomBtn').addEventListener('click', function () {
      document.getElementById('cloudRoomInput').value = 'DEMO88';
      connectOrSyncCloudRoom('DEMO88', true);
    });

    document.getElementById('genRandomRoomBtn').addEventListener('click', function () {
      var newCode = generateSixCharRoomCode();
      document.getElementById('cloudRoomInput').value = newCode;
      connectOrSyncCloudRoom(newCode, false);
    });

    document.getElementById('refreshCloudRoomBtn').addEventListener('click', function () {
      connectOrSyncCloudRoom(cloudSync.code, true);
    });

    document.getElementById('unlinkCloudRoomBtn').addEventListener('click', function () {
      cloudSync.connected = false;
      cloudSync.offline = false;
      cloudSync.version = 0;
      persistCloudMeta();
      playSoftTapSound();
      renderCloudSyncUI();
      showToast('已断开家庭云同步房间，切换为纯本机独立模式');
    });

    document.getElementById('copyPortalPassBtn').addEventListener('click', function () {
      var code = (document.getElementById('cloudRoomInput').value || cloudSync.code || 'DEMO88')
        .trim()
        .toUpperCase();
      var relUrl = buildPortalPassHref(code);
      var fullUrl = relUrl;
      try {
        fullUrl = new URL(relUrl, window.location.href).href;
      } catch (_) {}
      var shareMsg =
        '【PawSync 毛孩子实时喂药云看板】家庭房间号：' +
        code +
        '\n免安装点开即看今日谁喂过药、几点喂的（防重复投喂）：\n' +
        fullUrl;
      copyTextSafe(shareMsg, function (ok) {
        playSoftTapSound();
        showToast(ok ? '免安装家庭云看板链接已复制' : '请直接右键复制左侧云看板链接');
      });
    });

    renderCloudSyncUI();
    if (cloudSync.connected && cloudSync.code) {
      connectOrSyncCloudRoom(cloudSync.code, true);
    }
    setInterval(pollCloudRoomUpdates, 7000);
  }

  function initMatrixGrowthSDK() {
    if (!window.MatrixSDK) return;
    window.MatrixSDK.init({
      appId: '08-pawsync-meds',
      appName: '毛孩子喂药看板 PawSync',
      accent: '#A85D22',
      showFloatingPill: false,
      quizSteps: [
        {
          kicker: 'STEP 1 / 3 · 多宠喂药风险',
          title: '给猫狗喂处方药或驱虫药时，你最担心什么？',
          sub: '家人没通气时最容易发生重复给药或漏喂',
          options: [
            '家人各喂一次，重复吃了双倍药量',
            '以为对方喂过了，结果整天漏喂',
            '处方药快见底才发现没提前备货'
          ]
        },
        {
          kicker: 'STEP 2 / 3 · 群消息容易淹没',
          title: '在家庭群里记喂药为什么总记不清？',
          sub: '聊天记录刷屏快，查不到最近一次准确时间',
          options: [
            '几句家常就把喂药消息顶走了',
            '不止一只毛孩子，剂量和左耳右耳容易混',
            '请宠托师上门，每次都要重写一遍叮嘱'
          ]
        },
        {
          kicker: 'STEP 3 / 3 · 启用防重喂护理单',
          title: '你最想先用哪项功能？',
          sub: '已就绪 2 小时防重喂锁止与 6 位房间同步',
          options: [
            '一人打卡立刻变绿锁定，2 小时内再点直接拦截',
            '6 位家庭房间码多手机实时同步',
            '一键生成带急诊电话的上门交接长图'
          ]
        }
      ],
      planA: {
        title: '3 天免费体验家庭云同步',
        priceDesc: '3 天内 ¥0 体验，之后 ¥58/年（随时取消）',
        cta: '开始 3 天免费体验 →'
      },
      planB: {
        title: '¥45 终身家庭买断版',
        priceDesc: '一次买断 · 不限毛孩子数量 · 最多 8 人共享 + 2x 超清交接卡',
        cta: '¥45 终身买断 →'
      },
      onProActivated: function () {
        state.proUnlocked = true;
        saveState();
        playCheckinSound('dog');
        renderAll();
        showToast('已解锁终身家庭版');
      }
    });

    if (window.MatrixSDK.isPro() && !state.proUnlocked) {
      state.proUnlocked = true;
      saveState();
    }
  }

  /* ==================== 启动入口 ==================== */
  initMatrixGrowthSDK();
  bindEvents();
  renderAll();
})();
