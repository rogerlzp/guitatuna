(function () {
  'use strict';

  var STORAGE_KEY = 'im9_08_pawsync_state_v1';
  var CLOUD_ROOM_KEY = 'im9_08_cloud_room_v1';
  var DOUBLE_FEED_WINDOW_MS = 2 * 60 * 60 * 1000; // 2小时强防重喂窗口
  var ahaTrackedSession = false;

  var SLOT_DEFS = [
    { key: 'morning', icon: '🌅', title: '早间档', timeHint: '06:00 - 11:00' },
    { key: 'noon', icon: '☀️', title: '午间档', timeHint: '11:00 - 17:00' },
    { key: 'evening', icon: '🌙', title: '晚间档', timeHint: '17:00 - 23:59' },
    { key: 'periodic', icon: '📅', title: '周期驱虫 / 疫苗', timeHint: '按月/隔日计划' }
  ];

  /* ==================== WebAudio API 治愈合成音效 ==================== */
  var audioCtx = null;

  function ensureAudio() {
    if (!state || !state.soundEnabled) return null;
    try {
      var Ctx = window.AudioContext || window.webkitAudioContext;
      if (!Ctx) return null;
      if (!audioCtx) {
        audioCtx = new Ctx();
      }
      if (audioCtx.state === 'suspended') {
        audioCtx.resume();
      }
      return audioCtx;
    } catch (e) {
      return null;
    }
  }

  // 打卡安心叮声 + 猫咪呼噜 / 小狗轻快音效
  function playCheckinSound(species) {
    var ctx = ensureAudio();
    if (!ctx) return;
    var now = ctx.currentTime;

    // 1. 温暖安心双音风铃叮声 (C5 -> G5 -> E6)
    var chimeNotes = [523.25, 783.99, 1318.51];
    chimeNotes.forEach(function (freq, idx) {
      var osc = ctx.createOscillator();
      var gain = ctx.createGain();
      osc.type = idx === 2 ? 'sine' : 'triangle';
      osc.frequency.setValueAtTime(freq, now + idx * 0.065);
      gain.gain.setValueAtTime(0.001, now + idx * 0.065);
      gain.gain.exponentialRampToValueAtTime(0.14, now + idx * 0.065 + 0.02);
      gain.gain.exponentialRampToValueAtTime(0.0008, now + idx * 0.065 + 0.42);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start(now + idx * 0.065);
      osc.stop(now + idx * 0.065 + 0.45);
    });

    // 2. 物种专属治愈回应音效
    var offset = now + 0.22;
    if (species === 'cat') {
      // 猫咪温柔呼噜颤音 + 甜美小喵尾音
      var purrOsc = ctx.createOscillator();
      var lfo = ctx.createOscillator();
      var lfoGain = ctx.createGain();
      var purrGain = ctx.createGain();

      purrOsc.type = 'sine';
      purrOsc.frequency.setValueAtTime(195, offset);
      purrOsc.frequency.exponentialRampToValueAtTime(245, offset + 0.22);
      purrOsc.frequency.exponentialRampToValueAtTime(185, offset + 0.48);

      lfo.type = 'sine';
      lfo.frequency.setValueAtTime(26, offset); // 26Hz 经典猫咪呼噜频率
      lfoGain.gain.setValueAtTime(38, offset);
      lfo.connect(lfoGain);
      lfoGain.connect(purrOsc.frequency);

      purrGain.gain.setValueAtTime(0.001, offset);
      purrGain.gain.linearRampToValueAtTime(0.11, offset + 0.06);
      purrGain.gain.exponentialRampToValueAtTime(0.001, offset + 0.5);

      purrOsc.connect(purrGain);
      purrGain.connect(ctx.destination);
      lfo.start(offset);
      purrOsc.start(offset);
      lfo.stop(offset + 0.52);
      purrOsc.stop(offset + 0.52);
    } else if (species === 'dog') {
      // 小狗轻快跳跃双音汪汪声
      [0, 0.13].forEach(function (hop, idx) {
        var osc = ctx.createOscillator();
        var gain = ctx.createGain();
        osc.type = 'triangle';
        var base = idx === 0 ? 420 : 490;
        osc.frequency.setValueAtTime(base, offset + hop);
        osc.frequency.exponentialRampToValueAtTime(base * 1.62, offset + hop + 0.075);
        osc.frequency.exponentialRampToValueAtTime(base * 1.15, offset + hop + 0.11);

        gain.gain.setValueAtTime(0.001, offset + hop);
        gain.gain.linearRampToValueAtTime(0.14, offset + hop + 0.02);
        gain.gain.exponentialRampToValueAtTime(0.001, offset + hop + 0.12);

        osc.connect(gain);
        gain.connect(ctx.destination);
        osc.start(offset + hop);
        osc.stop(offset + hop + 0.13);
      });
    } else {
      // 兔兔/异宠轻柔气泡音
      var popOsc = ctx.createOscillator();
      var popGain = ctx.createGain();
      popOsc.type = 'sine';
      popOsc.frequency.setValueAtTime(580, offset);
      popOsc.frequency.exponentialRampToValueAtTime(920, offset + 0.11);
      popGain.gain.setValueAtTime(0.09, offset);
      popGain.gain.exponentialRampToValueAtTime(0.001, offset + 0.13);
      popOsc.connect(popGain);
      popGain.connect(ctx.destination);
      popOsc.start(offset);
      popOsc.stop(offset + 0.14);
    }
  }

  // 防重喂强拦截警报音效
  function playOverdoseAlertSound() {
    var ctx = ensureAudio();
    if (!ctx) return;
    var now = ctx.currentTime;
    [0, 0.18].forEach(function (delay) {
      var osc = ctx.createOscillator();
      var gain = ctx.createGain();
      osc.type = 'sawtooth';
      osc.frequency.setValueAtTime(310, now + delay);
      osc.frequency.linearRampToValueAtTime(215, now + delay + 0.14);
      gain.gain.setValueAtTime(0.001, now + delay);
      gain.gain.linearRampToValueAtTime(0.13, now + delay + 0.015);
      gain.gain.exponentialRampToValueAtTime(0.001, now + delay + 0.15);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start(now + delay);
      osc.stop(now + delay + 0.16);
    });
  }

  // 通用轻快操作成功音
  function playSoftTapSound() {
    var ctx = ensureAudio();
    if (!ctx) return;
    var now = ctx.currentTime;
    var osc = ctx.createOscillator();
    var gain = ctx.createGain();
    osc.type = 'sine';
    osc.frequency.setValueAtTime(660, now);
    osc.frequency.exponentialRampToValueAtTime(880, now + 0.09);
    gain.gain.setValueAtTime(0.08, now);
    gain.gain.exponentialRampToValueAtTime(0.001, now + 0.11);
    osc.connect(gain);
    gain.connect(ctx.destination);
    osc.start(now);
    osc.stop(now + 0.12);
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
          tags: ['🎉 精神超棒便便完美'],
          note: '吃速诺第5天，今早尿团恢复鸡蛋大小，不再频蹲猫砂盆啦！',
          caregiverName: '爸爸',
          caregiverEmoji: '👨',
          createdAt: now - 2 * 3600 * 1000
        },
        {
          id: 'log_2',
          petId: 'pet_meiqiu',
          weight: 3.9,
          tags: ['👂 抓耳朵/甩头'],
          note: '左耳褐色分泌物比前两天少了一大半，揉耳根很乖没躲床底。',
          caregiverName: '妈妈',
          caregiverEmoji: '👩',
          createdAt: now - 14 * 3600 * 1000
        },
        {
          id: 'log_3',
          petId: 'pet_doubao',
          weight: 11.5,
          tags: ['💩 软便/拉稀'],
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

    // 检查余药是否为0
    if (Number(med.stockRemaining) <= 0) {
      showToast('⚠️ 【' + med.name + '】余药库存为 0，请先点击「+补库」补充药品后再打卡！');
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
      showToast('✅ 已记录【' + cg.name + '】投喂！注意：' + med.name + ' 仅剩 ' + leftDoses + ' 次剂量啦');
    } else {
      showToast('✅ 安心打卡成功！' + pet.emoji + ' ' + pet.name + ' 乖乖吃药啦');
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
      '⚠️ 防重喂拦截！' +
      checkin.caregiverName +
      '已在 ' +
      checkin.displayTime +
      ' 喂过' +
      pet.name +
      '【' +
      med.name +
      ' ' +
      doseLabel +
      '】，请勿重复投喂导致药物过量！';

    detailEl.innerHTML =
      '<div>👤 上次操作人：<strong>' +
      escapeHtml(checkin.caregiverEmoji + ' ' + checkin.caregiverName) +
      '</strong> · 打卡时间 <strong>' +
      escapeHtml(checkin.displayTime) +
      '</strong>' +
      (withinTwoHours
        ? '（<span style="color:#b91c1c;font-weight:800;">距今仅 ' + elapsedMin + ' 分钟 · 2小时高危防重喂锁止中</span>）'
        : '（本时段今日已完成投喂）') +
      '</div>' +
      '<div style="margin-top:4px;">🐾 守护对象：<strong>' +
      escapeHtml(pet.emoji + ' ' + pet.name) +
      '</strong>（体重 ' +
      escapeHtml(pet.weight) +
      'kg，过量投喂可能引发肝肾负担或急性不良反应）</div>';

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
    showToast('💊 已为【' + med.name + '】补库 +' + addAmount + med.doseUnit + '（够喂 ' + calcRemainingDoses(med) + ' 次）');
  }

  /* ==================== 界面渲染引擎 ==================== */
  function renderHeaderAndCaregivers() {
    var d = new Date();
    var weekNames = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'];
    document.getElementById('headerDateText').textContent =
      (d.getMonth() + 1) + '月' + d.getDate() + '日 ' + weekNames[d.getDay()] + ' · 多宠家庭防重喂共享看板';

    document.getElementById('soundToggleBtn').textContent = state.soundEnabled ? '🔊' : '🔇';
    document.getElementById('proBadge').hidden = !state.proUnlocked;

    var activeCg = getActiveCaregiver();
    document.getElementById('activeCaregiverHint').textContent =
      '打卡将记录为【' + activeCg.emoji + ' ' + activeCg.name + '】';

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
          escapeHtml(cg.emoji) +
          '</span>' +
          '<span>' +
          escapeHtml(cg.name) +
          '</span>' +
          '</button>'
        );
      })
      .join('');

    html +=
      '<button type="button" class="caregiver-pill add-cg" id="openAddCgBtn">＋ 加成员</button>';
    listEl.innerHTML = html;
  }

  function renderPetsFilterBar() {
    var bar = document.getElementById('petsFilterBar');
    var isAll = state.selectedPetFilter === 'all';
    var html =
      '<div class="pet-chip ' +
      (isAll ? 'active' : '') +
      '" data-pet-filter="all">' +
      '<span class="pet-chip-emoji">🏡</span>' +
      '<div class="pet-chip-info">' +
      '<div class="pet-chip-name">全部毛孩子</div>' +
      '<div class="pet-chip-sub">共 ' +
      state.pets.length +
      ' 只同屏守护</div>' +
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
        '<span class="pet-chip-emoji">' +
        escapeHtml(pet.emoji) +
        '</span>' +
        '<div class="pet-chip-info">' +
        '<div class="pet-chip-name">' +
        escapeHtml(pet.name) +
        '<button type="button" class="pet-edit-mini" data-edit-pet="' +
        escapeHtml(pet.id) +
        '" title="编辑档案">✏️</button>' +
        '</div>' +
        '<div class="pet-chip-sub">' +
        escapeHtml(pet.weight + 'kg · ' + (pet.allergy || pet.meta)) +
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
          escapeHtml(selPet.emoji + ' ' + selPet.name) +
          '</strong>（' +
          escapeHtml(selPet.meta + ' · ' + selPet.weight + 'kg') +
          (selPet.allergy ? ' · ⚠️ ' + escapeHtml(selPet.allergy) : '') +
          '）</div>' +
          '<div style="margin-top:4px;">🥣 <strong>口粮：</strong>' +
          escapeHtml(selPet.food) +
          '</div>' +
          '<div style="margin-top:2px;">⚡ <strong>雷区：</strong>' +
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
        '<span>⚠️</span><div><strong>余药库存预警：</strong>' +
        escapeHtml(names) +
        ' 快吃完啦，请提前备药或预约兽医复诊！</div>';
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
        slotDef.icon +
        ' ' +
        escapeHtml(slotDef.title) +
        ' <span style="font-size:11.5px;font-weight:600;color:#78716c;">' +
        escapeHtml(slotDef.timeHint) +
        '</span></h2>' +
        '<span class="slot-group-status ' +
        (allGroupDone ? 'done' : '') +
        '">' +
        (allGroupDone ? '✅ 本档全齐' : '已喂 ' + doneInGroup + '/' + items.length) +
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
          '<div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">' +
          '<span class="med-pet-tag">' +
          escapeHtml(pet.emoji + ' ' + pet.name) +
          ' · ' +
          escapeHtml(pet.weight + 'kg') +
          '</span>' +
          (pet.allergy
            ? '<span class="allergy-mini-pill">⚠️ ' + escapeHtml(pet.allergy) + '</span>'
            : '') +
          '</div>' +
          '<button type="button" class="med-card-edit-btn" data-edit-med="' +
          escapeHtml(med.id) +
          '" title="编辑或删除该用药计划">⚙️ 编辑</button>' +
          '</div>';

        // 安心绿已打卡翻转状态条
        if (isFed) {
          groupsHtml +=
            '<div class="fed-stamp-banner">' +
            '<span>✅ ' +
            escapeHtml(checkin.displayTime) +
            ' 由【' +
            escapeHtml(checkin.caregiverName) +
            '】已喂 · 距上次 ' +
            escapeHtml(checkin.gapText) +
            '</span>' +
            '<span class="fed-lock-pill">🔒 防重喂锁止</span>' +
            '</div>';
        }

        groupsHtml +=
          '<div class="med-main-row">' +
          '<div class="med-title-block">' +
          '<h3 class="med-name-big">' +
          escapeHtml(med.name) +
          (med.subLabel
            ? ' <span style="font-size:12.5px;font-weight:700;color:#57534e;">(' +
              escapeHtml(med.subLabel) +
              ')</span>'
            : '') +
          '</h3>' +
          '<div class="med-dose-row">' +
          '<span class="dose-highlight-badge">精准剂量：' +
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
            '<small>扣减 ' +
            escapeHtml(med.doseAmount + med.doseUnit) +
            '</small>' +
            '</button>';
        }

        groupsHtml +=
          '</div>' +
          '<div class="med-tip-box">💡 <strong>喂药贴士：</strong>' +
          escapeHtml(med.tip) +
          '</div>' +
          '<div class="med-meta-footer">';

        if (med.courseTotal && med.courseTotal > 0) {
          groupsHtml +=
            '<div class="course-progress-wrap">' +
            '<span>疗程 Day ' +
            escapeHtml(med.courseCurrent + '/' + med.courseTotal) +
            '</span>' +
            '<div class="course-bar-track"><div class="course-bar-fill" style="width:' +
            coursePct +
            '%"></div></div>' +
            '</div>';
        } else {
          groupsHtml += '<div class="course-progress-wrap"><span>🛡️ 日常周期守护</span></div>';
        }

        groupsHtml +=
          '<div class="stock-pill ' +
          (isLow ? 'low-stock' : '') +
          '">' +
          '<span>' +
          (isLow ? '⚠️ 余药 ' : '📦 余药 ') +
          escapeHtml(med.stockRemaining + med.doseUnit) +
          '（够 ' +
          remDoses +
          ' 次）' +
          (isLow ? '· 快吃完啦' : '') +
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
        '<div style="font-size:34px;margin-bottom:6px;">🐾</div>' +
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
      '<polyline fill="none" stroke="#f97316" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" points="' +
      pts +
      '" />' +
      '<circle cx="' +
      lastParts[0] +
      '" cy="' +
      lastParts[1] +
      '" r="3.5" fill="#10b981" />' +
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
        var petLabel = pet ? pet.emoji + ' ' + pet.name : '🐾 毛孩子';
        var tagsHtml = (log.tags || [])
          .map(function (t) {
            return '<span class="log-tag-badge">' + escapeHtml(t) + '</span>';
          })
          .join('');
        if (log.weight) {
          tagsHtml = '<span class="log-weight-badge">⚖️ 体重 ' + escapeHtml(log.weight) + 'kg</span>' + tagsHtml;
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
      proBtn.textContent = '🎉 已激活终身家庭版 PRO 全部特权（永久有效）';
      proBtn.classList.add('unlocked');
    } else {
      proBtn.textContent = '✨ 立即买断终身家庭版（¥45 演示一键激活）';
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
      return '📅 每月' + med.monthDay + '号';
    }
    if (med.freqType === 'interval') {
      return '🗓️ 每隔' + (med.intervalDays || 2) + '天';
    }
    var map = { morning: '🌅早间', noon: '☀️午间', evening: '🌙晚间', periodic: '📅周期' };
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
      var foodLines = wrapCanvasLines(ctx, '🥣 每顿粮克数：' + pet.food, innerTextW);
      var quirkLines = wrapCanvasLines(ctx, '⚡ 性格与雷区：' + pet.quirk, innerTextW);
      var hideLines = wrapCanvasLines(ctx, '🏠 藏身角落：' + pet.hiding, innerTextW);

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
        var tipLines = wrapCanvasLines(ctx, '💡 喂法：' + m.tip, innerTextW - 24);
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
      (em.vetName || '常去宠物医院') + '   📞 ' + (em.vetPhone || '—'),
      innerTextW
    );
    ctx.font = '600 17.5px ' + fontStack;
    var addrLines = wrapCanvasLines(ctx, '📍 医院地址：' + (em.vetAddr || '—'), innerTextW);
    var c1Lines = wrapCanvasLines(ctx, '🆘 紧急联络1：' + (em.contact1 || '—'), innerTextW);
    var c2Lines = wrapCanvasLines(ctx, '🛡️ 紧急联络2：' + (em.contact2 || '—'), innerTextW);
    var houseLines = wrapCanvasLines(ctx, '🔑 居家叮嘱：' + (em.houseNote || '—'), innerTextW);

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

    // 1. 温暖奶油底色
    ctx.fillStyle = '#fffaf5';
    ctx.fillRect(0, 0, W, totalH);

    // 装饰外边框
    ctx.strokeStyle = '#fed7aa';
    ctx.lineWidth = 4;
    drawRoundRect(ctx, 12, 12, W - 24, totalH - 24, 26);
    ctx.stroke();

    // 2. 顶部暖橙+安心绿渐变头图
    var curY = 26;
    var grad = ctx.createLinearGradient(padX, curY, padX + cardW, curY + headerH);
    grad.addColorStop(0, '#f97316');
    grad.addColorStop(1, '#ea580c');
    ctx.fillStyle = grad;
    drawRoundRect(ctx, padX, curY, cardW, headerH, 22);
    ctx.fill();

    ctx.fillStyle = '#ffffff';
    ctx.font = '900 30px ' + fontStack;
    ctx.fillText('🐾 毛孩子上门喂养 · 保姆级交接卡', padX + 24, curY + 52);

    ctx.fillStyle = '#ffedd5';
    ctx.font = '700 19px ' + fontStack;
    ctx.fillText(
      (em.familyName || '多宠有爱家庭') + ' · 共 ' + state.pets.length + ' 只毛孩子档案',
      padX + 26,
      curY + 88
    );

    // 防重喂铁律条
    ctx.fillStyle = '#ecfdf5';
    drawRoundRect(ctx, padX + 20, curY + 112, cardW - 40, 62, 14);
    ctx.fill();
    ctx.fillStyle = '#065f46';
    ctx.font = '800 18px ' + fontStack;
    ctx.fillText('🛡️ 喂药防重喂铁律：每次喂药前先核对看板，喂完立刻打卡！', padX + 34, curY + 140);
    ctx.font = '600 15px ' + fontStack;
    ctx.fillStyle = '#047857';
    ctx.fillText('如不确定家人是否喂过，宁可先发微信确认，切勿凭印象补喂第二遍', padX + 34, curY + 163);

    curY += headerH + 20;

    // 3. 逐只渲染毛孩子全套档案与药单
    petLayouts.forEach(function (pl) {
      var pet = pl.pet;
      var accentColor = pet.species === 'dog' ? '#10b981' : '#f97316';

      // 卡片白底
      ctx.fillStyle = '#ffffff';
      drawRoundRect(ctx, padX, curY, cardW, pl.totalH, 20);
      ctx.fill();
      ctx.strokeStyle = pet.species === 'dog' ? '#a7f3d0' : '#fed7aa';
      ctx.lineWidth = 2.5;
      ctx.stroke();

      // 顶部彩条
      ctx.fillStyle = accentColor;
      drawRoundRect(ctx, padX, curY, cardW, 10, 6);
      ctx.fill();

      // 宠物圆头像徽章
      ctx.fillStyle = pet.species === 'dog' ? '#ecfdf5' : '#fff7ed';
      ctx.beginPath();
      ctx.arc(padX + 48, curY + 52, 28, 0, Math.PI * 2);
      ctx.fill();
      ctx.strokeStyle = accentColor;
      ctx.lineWidth = 2;
      ctx.stroke();

      ctx.font = '32px ' + fontStack;
      ctx.textAlign = 'center';
      ctx.fillText(pet.emoji, padX + 48, curY + 63);
      ctx.textAlign = 'left';

      // 宠物名称 + 体征
      ctx.fillStyle = '#1c1917';
      ctx.font = '900 25px ' + fontStack;
      ctx.fillText(pet.name, padX + 90, curY + 48);

      ctx.fillStyle = '#57534e';
      ctx.font = '700 17px ' + fontStack;
      ctx.fillText(pet.meta + ' · 体重 ' + pet.weight + 'kg', padX + 90, curY + 74);

      // 过敏/禁忌高亮红标
      if (pet.allergy) {
        ctx.font = '800 16px ' + fontStack;
        var badgeTxt = '⚠️ ' + pet.allergy;
        var bw = ctx.measureText(badgeTxt).width + 24;
        ctx.fillStyle = '#fef2f2';
        drawRoundRect(ctx, padX + cardW - bw - 22, curY + 28, bw, 34, 17);
        ctx.fill();
        ctx.strokeStyle = '#fca5a5';
        ctx.lineWidth = 1.5;
        ctx.stroke();
        ctx.fillStyle = '#b91c1c';
        ctx.fillText(badgeTxt, padX + cardW - bw - 10, curY + 51);
      }

      // 饮食 + 雷区 + 藏身角落底框
      var infoY = curY + 92;
      ctx.fillStyle = '#fffaf5';
      drawRoundRect(ctx, padX + 18, infoY, cardW - 36, pl.infoBoxH, 14);
      ctx.fill();

      var lineY = infoY + 27;
      ctx.font = '600 18.5px ' + fontStack;
      ctx.fillStyle = '#292524';
      pl.foodLines.forEach(function (ln) {
        ctx.fillText(ln, padX + 30, lineY);
        lineY += 26;
      });
      lineY += 4;
      ctx.fillStyle = '#9a3412';
      pl.quirkLines.forEach(function (ln) {
        ctx.fillText(ln, padX + 30, lineY);
        lineY += 26;
      });
      lineY += 4;
      ctx.fillStyle = '#374151';
      pl.hideLines.forEach(function (ln) {
        ctx.fillText(ln, padX + 30, lineY);
        lineY += 26;
      });

      // 用药时间剂量表
      var medStartY = infoY + pl.infoBoxH + 14;
      if (pl.medLayouts.length === 0) {
        ctx.fillStyle = '#059669';
        ctx.font = '700 17px ' + fontStack;
        ctx.fillText('✅ 当前无处方药任务，按时换水添粮铲屎即可', padX + 24, medStartY + 22);
      } else {
        ctx.fillStyle = '#1f2937';
        ctx.font = '800 18px ' + fontStack;
        ctx.fillText('💊 专属用药 / 驱虫剂量时刻表：', padX + 22, medStartY + 18);

        var mY = medStartY + 30;
        pl.medLayouts.forEach(function (ml) {
          var m = ml.med;
          ctx.fillStyle = '#ecfdf5';
          drawRoundRect(ctx, padX + 20, mY, cardW - 40, ml.boxH, 12);
          ctx.fill();
          ctx.strokeStyle = '#a7f3d0';
          ctx.lineWidth = 1.5;
          ctx.stroke();

          ctx.fillStyle = '#065f46';
          ctx.font = '800 17.5px ' + fontStack;
          var ty = mY + 28;
          ml.titleLines.forEach(function (tln) {
            ctx.fillText(tln, padX + 32, ty);
            ty += 25;
          });

          ctx.fillStyle = '#374151';
          ctx.font = '600 16.5px ' + fontStack;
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
    ctx.fillStyle = '#fef2f2';
    drawRoundRect(ctx, padX, curY, cardW, emCardH, 20);
    ctx.fill();
    ctx.strokeStyle = '#fca5a5';
    ctx.lineWidth = 2.5;
    ctx.stroke();

    ctx.fillStyle = '#991b1b';
    ctx.font = '900 22px ' + fontStack;
    ctx.fillText('🏥 常去宠物医院 & 紧急联络卡', padX + 24, curY + 38);

    ctx.fillStyle = '#1f2937';
    ctx.font = '800 19px ' + fontStack;
    var ey = curY + 70;
    vetTitleLines.forEach(function (vln) {
      ctx.fillText(vln, padX + 24, ey);
      ey += 27;
    });

    ctx.font = '600 17.5px ' + fontStack;
    ey += 4;
    [addrLines, c1Lines, c2Lines, houseLines].forEach(function (group) {
      group.forEach(function (ln) {
        ctx.fillText(ln, padX + 24, ey);
        ey += 26;
      });
      ey += 3;
    });

    curY += emCardH + 24;

    // 5. 页脚印章
    ctx.fillStyle = '#78716c';
    ctx.font = '600 15px ' + fontStack;
    ctx.fillText(
      '由「毛孩子喂药看板 PawSync」生成 · ' + getTodayKey() + ' ' + formatHHMM(new Date()),
      padX + 8,
      curY + 20
    );

    ctx.fillStyle = '#059669';
    ctx.font = '800 15.5px ' + fontStack;
    ctx.textAlign = 'right';
    ctx.fillText(
      state.proUnlocked ? '★ PRO 家庭终身版超清交接卡' : '🛡️ 多宠家庭零重喂安心守护',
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
      showToast('🖼️ 高清 PNG 宠托交接长图已下载！可直接发给宠托师或家人');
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
        showToast('🖼️ 高清 PNG 宠托交接长图已下载！可直接发微信群');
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
      showToast('⚠️ 请先粘贴家人发来的同步口令或 JSON 数据');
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
    if (typeof data.proUnlocked === 'boolean') {
      state.proUnlocked = data.proUnlocked;
    }
    state.selectedPetFilter = 'all';
    saveState();
    playCheckinSound('dog');
    renderAll();
    showToast('🎉 家庭状态同步成功！已更新最新喂药锁止记录与余药库存');
  }

  /* ==================== 弹窗表单交互（新增/编辑宠物、用药计划、成员） ==================== */
  function openPetModal(petId) {
    var modal = document.getElementById('petModal');
    var delBtn = document.getElementById('deletePetBtn');
    var titleEl = document.getElementById('petModalTitle');

    if (petId) {
      var pet = getPetById(petId);
      if (!pet) return;
      titleEl.textContent = '✏️ 编辑毛孩子档案';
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
      titleEl.textContent = '🐾 新增毛孩子档案';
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
      titleEl.textContent = '⚙️ 编辑用药 / 驱虫计划';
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
      titleEl.textContent = '💊 新增用药 / 驱虫计划';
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
      (count <= 3 ? '（⚠️ 已处于 ≤3次 飘黄预警线内！）' : '（≤ 3 次时将自动飘黄预警）');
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
      showToast(state.soundEnabled ? '🔊 治愈打卡音效已开启' : '🔇 已切换为静音模式');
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
        selectEmojiInGroup('cgEmojiPicker', '👵');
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
      showToast('👆 已切换当前喂药人为【' + cg.emoji + ' ' + cg.name + '】');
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
      showToast(state.onlyLowStock ? '🔍 当前仅展示余药 ≤3次 的预警药品' : '📋 已恢复展示全部用药任务');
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
      showToast('🐾 毛孩子【' + name + '】档案已保存！');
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
          showToast('⚠️ 请至少勾选一个每日投喂时段（早/午/晚）');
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
      showToast('💊 用药计划【' + name + '】已更新到看板！');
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
      showToast('👤 已添加并切换为【' + emoji + ' ' + name + '】');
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
        showToast('💡 请至少填写体重、勾选一个状态标签或写一句观察备注');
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
      showToast('📝 体征日志已记录！复诊时可随时翻阅');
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
      showToast('✅ 医院与紧急联系人已更新至交接长图！');
    });

    document.getElementById('downloadHandoverPngBtn').addEventListener('click', function () {
      downloadHandoverPng();
    });

    document.getElementById('refreshCanvasBtn').addEventListener('click', function () {
      playSoftTapSound();
      renderHandoverCanvas();
      showToast('✨ 宠托交接长图已刷新至最新数据');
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
            ? '📤 家庭同步口令已复制到剪贴板！快发到家人群吧'
            : '📤 同步口令已生成在下方文本框，请全选复制'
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
      showToast('💾 家庭协同 JSON 备份已下载');
    });

    document.getElementById('importSyncBtn').addEventListener('click', function () {
      var raw = document.getElementById('syncCodeTextarea').value;
      try {
        decodeAndApplySyncInput(raw);
      } catch (err) {
        playOverdoseAlertSound();
        showToast('❌ 同步口令解析失败，请确认粘贴了完整的 PAWSYNC1:... 口令或 JSON');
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
        showToast('🌟 您已是尊贵的 PawSync 终身家庭版用户，无需重复购买！');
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
      showToast('🎉 演示买断成功！已永久解锁【PawSync 终身家庭版 PRO】超清交接卡与全功能');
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
          panelOpen: true,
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
      panelOpen: true,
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
      state.pets = fs.pets;
      state.meds = fs.meds;
      state.checkins = fs.checkins || {};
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
    openLink.textContent = '🔗 打开免安装家庭云看板 (pass.html?code=' + code + ') ↗';

    if (cloudSync.connected && !cloudSync.offline) {
      pill.classList.add('is-online');
      panel.classList.add('is-online');
      headerLabel.textContent = '☁️ 已连 ' + code;
      badge.className = 'cloud-status-badge online';
      badge.textContent = '🟢 实时云同步开启 · v' + (cloudSync.version || 1);
      subText.textContent =
        '房间【' +
        code +
        '】已双向绑定' +
        (cloudSync.updatedBy ? '（最近由 ' + cloudSync.updatedBy + ' 更新）' : '') +
        '，每次打卡自动秒级上云！';
      bindBtn.textContent = '☁️ 立即推送上云';
      refreshBtn.hidden = false;
      unlinkBtn.hidden = false;
    } else if (cloudSync.connected && cloudSync.offline) {
      pill.classList.remove('is-online');
      panel.classList.remove('is-online');
      headerLabel.textContent = '☁️ 离线缓存 ' + code;
      badge.className = 'cloud-status-badge offline-warn';
      badge.textContent = '📡 本地离线模式 (' + code + ')';
      subText.textContent = '当前未检测到云端服务（file:// 离线），打卡已安全存本机，联网后点击即可上云。';
      bindBtn.textContent = '☁️ 重试连接云端';
      refreshBtn.hidden = false;
      unlinkBtn.hidden = false;
    } else {
      pill.classList.remove('is-online');
      panel.classList.remove('is-online');
      headerLabel.textContent = '☁️ 家庭云同步';
      badge.className = 'cloud-status-badge';
      badge.textContent = '⚪ 未绑定云房间';
      subText.textContent = '一键连接示例房间 DEMO88 或自建 6 位家庭码，全家手机与宠托师实时共享防重喂！';
      bindBtn.textContent = '☁️ 绑定实时同步';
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
      showToast('⚠️ 请输入至少 4~6 位字母或数字家庭房间码（如 DEMO88）');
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
          // 若是初始种子房间(无 fullState)，立即回写升级完整双向快照
          if (!hadFull) {
            var upRes = await window.MatrixSDK.saveRoom(cleanCode, buildCloudRoomPayload(), operatorLabel);
            if (upRes && upRes.version) cloudSync.version = upRes.version;
          }
          persistCloudMeta();
          renderCloudSyncUI();
          playCheckinSound('cat');
          showToast('☁️ 已连接家庭房间【' + cleanCode + '】并拉取最新喂药状态！');
          return;
        }
      }

      // 房间不存在或主动推送当前档案与打卡状态上云
      var saveRes = await window.MatrixSDK.saveRoom(cleanCode, buildCloudRoomPayload(), operatorLabel);
      cloudSync.connected = true;
      cloudSync.offline = false;
      cloudSync.version = (saveRes && saveRes.version) || 1;
      cloudSync.updatedBy = operatorLabel;
      persistCloudMeta();
      renderCloudSyncUI();
      playCheckinSound('dog');
      showToast('☁️ 家庭房间【' + cleanCode + '】已实时上云（v' + cloudSync.version + '）！');
    } catch (err) {
      cloudSync.connected = true;
      cloudSync.offline = true;
      persistCloudMeta();
      renderCloudSyncUI();
      showToast('📡 云端未连接(离线模式)，已记录房间码【' + cleanCode + '】并安全保存本机');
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
      var res = await window.MatrixSDK.saveRoom(cloudSync.code, buildCloudRoomPayload(), operatorLabel);
      if (res && res.ok) {
        cloudSync.offline = false;
        cloudSync.version = res.version || cloudSync.version + 1;
        cloudSync.updatedBy = operatorLabel;
        persistCloudMeta();
        renderCloudSyncUI();
      }
    } catch (err) {
      cloudSync.offline = true;
      renderCloudSyncUI();
      showToast('📡 离线本地打卡已保存（云端暂未连接，' + (reasonLabel || '待恢复同步') + '）');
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
        showToast('☁️ 实时同步：' + cloudSync.updatedBy + ' 刚刚更新了喂药看板 (v' + cloudSync.version + ')');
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
        showToast(ok ? '📋 免安装家庭云看板链接已复制！快发给家人或宠托师吧' : '请直接右键复制左侧云看板链接');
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
      accent: '#f97316',
      quizSteps: [
        {
          kicker: 'STEP 1 / 3 · 多宠家庭喂药惊魂诊断',
          title: '家里给猫狗喂处方药/驱虫药时，你最怕发生什么意外？',
          sub: '多成员养宠家庭中，超过 63% 曾发生过重喂惊魂或漏喂延误疗程',
          options: [
            '😱 爸妈/伴侣没通气，早晚重复喂了两次消炎药怕肝肾中毒！',
            '🤔 大家都以为对方已经喂过了，结果毛孩子断药一整天',
            '📦 处方滴耳液/速诺快见底才发现没备药，半夜买不到急死人'
          ]
        },
        {
          kicker: 'STEP 2 / 3 · 微信群沟通痛点归因',
          title: '以前在「相亲相爱一家人」群发消息记喂药，为什么总乱套？',
          sub: '碎片聊天流无法承担高风险医疗投喂的锁止与交接职责',
          options: [
            '💬 群里聊几句家常就把喂药消息顶没了，出门总怀疑喂没喂',
            '🐱 家里不止一只毛孩子，剂量、左耳右耳和骗药技巧全靠死记',
            '🎒 节假日请宠托师上门喂猫，交代性格雷区与急诊电话写到手软'
          ]
        },
        {
          kicker: 'STEP 3 / 3 · 6位家庭云看板校准',
          title: '开启 PawSync 全家防重喂看板后，你最期待立竿见影解决什么？',
          sub: '已就绪 2 小时防重喂强拦截警报 + 6 位房间码多机实时云同步',
          options: [
            '🔒 一人喂完打卡秒变安心绿卡，2 小时内家人再点立即弹窗强拦截！',
            '☁️ 绑定 6 位家庭房间码多手机实时云同步，宠托师免安装点开即看',
            '📋 一键生成保姆级上门宠托交接 PNG 长图，含急诊医院与藏身角落'
          ]
        }
      ],
      planA: {
        title: '开启 PawSync 家庭云守护 3 天免费试用',
        priceDesc: '3 天内 ¥0 畅享多机实时云同步与超清交接卡，之后 ¥58/年（折合 ¥0.15/天）',
        cta: '0 元开启 3 天全家防重喂守护 →'
      },
      planB: {
        title: '一杯猫罐头钱 · PawSync 终身家庭买断版',
        priceDesc: '仅需 ¥45 一次买断 · 不限毛孩子数量 · 全家 8 人实时云同步 + 2x 超清交接长图',
        cta: '¥45 终身买断守护毛孩子十年安心 →'
      },
      onProActivated: function () {
        state.proUnlocked = true;
        saveState();
        playCheckinSound('dog');
        renderAll();
        showToast('👑 已成功激活 PawSync 终身家庭版 PRO 全部特权！');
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
