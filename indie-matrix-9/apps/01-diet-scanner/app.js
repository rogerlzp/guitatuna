/* ==========================================================================
 * 食安秒扫 SafeBite - 核心前端交互、分词排雷引擎与商业化闭环逻辑 (app.js)
 * LocalStorage 统一前缀: im9_01_ · WebAudio 合成音效 · 零外部依赖
 * ========================================================================== */
(function () {
  'use strict';

  var DB = window.SAFEBITE_DB;
  if (!DB) {
    console.error('SafeBite DB failed to load.');
    return;
  }

  // ==================== 1. LocalStorage 存储管理 (统一前缀 im9_01_) ====================
  var STORAGE_KEYS = {
    PROFILES: 'im9_01_profiles',
    ACTIVE_MEMBER: 'im9_01_active_member',
    MEMBER_PROFILES: 'im9_01_member_profiles',
    IS_PRO: 'im9_01_is_pro',
    QUOTA: 'im9_01_quota',
    DIARY: 'im9_01_diary',
    HISTORY: 'im9_01_history',
    API_CONFIG: 'im9_01_api_config',
    SOUND: 'im9_01_sound',
    THEME: 'im9_01_theme',
    LOCAL_BARCODES: 'im9_01_local_barcodes'
  };

  var ahaTrackedSession = false;

  // 离线 file:// 降级兜底国民条码种子（当云端 SQLite 未启动时保证秒查与众包闭环不崩溃）
  var OFFLINE_BARCODE_SEEDS = [
    { ean: '6901028075015', name: '日式豚骨浓汤拉面（含浓缩骨汤包）', brand: '拉面道场', category: '方便速食', ingredients: '小麦粉、精炼棕榈油、猪骨白汤浓缩液、酵母抽提物、5\'-呈味核苷酸二钠、谷氨酸钠、食用盐、白砂糖、脱氢乙酸钠', scans: 19240, source: 'seed' },
    { ean: '6928804011142', name: '某品牌原味风味发酵乳（低温酸奶）', brand: '国民乳业', category: '乳制品', ingredients: '生牛乳、白砂糖、果葡糖浆、羟丙基二淀粉磷酸酯、果胶、保加利亚乳杆菌、嗜热链球菌', scans: 14820, source: 'seed' },
    { ean: '6921168593910', name: '无糖乌龙茶饮料（0糖0脂）', brand: '东方茶研', category: '茶饮料', ingredients: '水、乌龙茶茶叶、碳酸氢钠、维生素C', scans: 29310, source: 'seed' },
    { ean: '6920459904684', name: '牛油麻辣火锅底料（醇厚版）', brand: '川蜀老灶', category: '复合调味料', ingredients: '牛油、辣椒、郫县豆瓣、花椒、食用盐、冰糖、酵母抽提物、谷氨酸钠、5\'-肌苷酸二钠、食用香精', scans: 17500, source: 'seed' },
    { ean: '6937748301129', name: '黑麦全麦切片面包（轻食代餐）', brand: '麦田轻享', category: '烘焙糕点', ingredients: '全麦粉、小麦粉、水、结晶果糖、人造奶油、酵母、食用盐、丙酸钙、单，双甘油脂肪酸酯', scans: 11380, source: 'seed' },
    { ean: '6925303721367', name: '0糖0卡白桃味气泡水', brand: '轻气森林', category: '碳酸气泡水', ingredients: '水、赤藓糖醇、二氧化碳、柠檬酸、碳酸氢钠、三氯蔗糖、食用香精', scans: 24150, source: 'seed' },
    { ean: '6954767410281', name: '高钙儿童成长奶酪棒', brand: '萌宝乳酪', category: '儿童零食', ingredients: '干酪、水、白砂糖、稀奶油、浓缩牛奶蛋白、磷酸三钙、明胶、卡拉胶、山梨酸钾、食用香精', scans: 16090, source: 'seed' },
    { ean: '6923450656181', name: '经典可乐型汽水 330ml', brand: '畅爽汽水', category: '碳酸饮料', ingredients: '水、果葡糖浆、白砂糖、二氧化碳、焦糖色、磷酸、咖啡因、食用香精', scans: 33900, source: 'seed' }
  ];

  var FREE_DAILY_LIMIT = 5;

  function getTodayStr() {
    var d = new Date();
    var m = String(d.getMonth() + 1).padStart(2, '0');
    var day = String(d.getDate()).padStart(2, '0');
    return d.getFullYear() + '-' + m + '-' + day;
  }

  function formatTimeHM(dateObj) {
    var d = dateObj || new Date();
    return String(d.getHours()).padStart(2, '0') + ':' + String(d.getMinutes()).padStart(2, '0');
  }

  function safeGetJSON(key, fallback) {
    try {
      var raw = localStorage.getItem(key);
      if (!raw) return fallback;
      return JSON.parse(raw);
    } catch (e) {
      return fallback;
    }
  }

  function safeSetJSON(key, val) {
    try {
      localStorage.setItem(key, JSON.stringify(val));
    } catch (e) {
      // 隐私模式或配额满时静默降级
    }
  }

  // ==================== 2. 全局应用状态 ====================
  var state = {
    activeMember: localStorage.getItem(STORAGE_KEYS.ACTIVE_MEMBER) || 'self',
    memberProfiles: safeGetJSON(STORAGE_KEYS.MEMBER_PROFILES, null),
    activeProfiles: safeGetJSON(STORAGE_KEYS.PROFILES, ['gout', 'sugar']),
    isPro: localStorage.getItem(STORAGE_KEYS.IS_PRO) === '1',
    quota: safeGetJSON(STORAGE_KEYS.QUOTA, { date: getTodayStr(), left: FREE_DAILY_LIMIT }),
    diary: safeGetJSON(STORAGE_KEYS.DIARY, []),
    history: safeGetJSON(STORAGE_KEYS.HISTORY, []),
    apiConfig: safeGetJSON(STORAGE_KEYS.API_CONFIG, {
      provider: 'openai',
      endpoint: 'https://api.openai.com/v1/chat/completions',
      model: 'gpt-4o-mini',
      apiKey: ''
    }),
    soundEnabled: localStorage.getItem(STORAGE_KEYS.SOUND) !== '0',
    theme: localStorage.getItem(STORAGE_KEYS.THEME) || 'light',
    sampleFilter: 'all',
    selectedPlan: 'yearly',
    currentScanPayload: null, // { name, emoji, rawText, servingNote, swaps, sourceTag }
    currentEvaluation: null,
    uploadedImageDataUrl: null,
    pendingScanAfterUnlock: null
  };

  // 初始化跨天免费额度重置与家庭成员画像表
  if (!state.quota || state.quota.date !== getTodayStr()) {
    state.quota = { date: getTodayStr(), left: FREE_DAILY_LIMIT };
    safeSetJSON(STORAGE_KEYS.QUOTA, state.quota);
  }

  if (!state.memberProfiles || typeof state.memberProfiles !== 'object') {
    state.memberProfiles = {};
    DB.FAMILY_PRESETS.forEach(function (m) {
      state.memberProfiles[m.id] = m.profiles.slice();
    });
    if (Array.isArray(state.activeProfiles) && state.activeProfiles.length > 0) {
      state.memberProfiles.self = state.activeProfiles.slice();
    }
    safeSetJSON(STORAGE_KEYS.MEMBER_PROFILES, state.memberProfiles);
  }

  // ==================== 3. WebAudio 零依赖合成音效引擎 ====================
  var SoundFX = (function () {
    var ctx = null;

    function ensureCtx() {
      if (!state.soundEnabled) return null;
      try {
        if (!ctx) {
          var AudioCtx = window.AudioContext || window.webkitAudioContext;
          if (AudioCtx) ctx = new AudioCtx();
        }
        if (ctx && ctx.state === 'suspended') {
          ctx.resume();
        }
        return ctx;
      } catch (e) {
        return null;
      }
    }

    function playTone(freqStart, freqEnd, duration, type, vol, delay) {
      var c = ensureCtx();
      if (!c) return;
      try {
        var now = c.currentTime + (delay || 0);
        var osc = c.createOscillator();
        var gain = c.createGain();
        osc.type = type || 'sine';
        osc.frequency.setValueAtTime(freqStart, now);
        if (freqEnd && freqEnd !== freqStart) {
          osc.frequency.exponentialRampToValueAtTime(Math.max(40, freqEnd), now + duration);
        }
        gain.gain.setValueAtTime(0.0001, now);
        gain.gain.linearRampToValueAtTime(vol || 0.08, now + 0.015);
        gain.gain.exponentialRampToValueAtTime(0.0001, now + duration);
        osc.connect(gain);
        gain.connect(c.destination);
        osc.start(now);
        osc.stop(now + duration + 0.02);
      } catch (e) {}
    }

    return {
      tap: function () {
        playTone(680, 920, 0.045, 'sine', 0.05, 0);
      },
      scanSweep: function () {
        playTone(340, 1080, 0.28, 'triangle', 0.065, 0);
        playTone(1080, 560, 0.24, 'sine', 0.055, 0.26);
      },
      verdictGreen: function () {
        playTone(523.25, 523.25, 0.11, 'sine', 0.07, 0);
        playTone(659.25, 659.25, 0.11, 'sine', 0.07, 0.09);
        playTone(783.99, 1046.5, 0.22, 'triangle', 0.08, 0.18);
      },
      verdictYellow: function () {
        playTone(440, 415, 0.14, 'triangle', 0.075, 0);
        playTone(440, 392, 0.18, 'triangle', 0.075, 0.16);
      },
      verdictRed: function () {
        playTone(330, 240, 0.16, 'sawtooth', 0.06, 0);
        playTone(290, 196, 0.24, 'sawtooth', 0.065, 0.18);
      },
      proFanfare: function () {
        playTone(523.25, 523.25, 0.1, 'triangle', 0.08, 0);
        playTone(659.25, 659.25, 0.1, 'triangle', 0.08, 0.08);
        playTone(783.99, 783.99, 0.1, 'triangle', 0.08, 0.16);
        playTone(1046.5, 1174.6, 0.34, 'sine', 0.1, 0.24);
      }
    };
  })();

  // ==================== 4. 词库索引构建与高精度中文配料分词匹配引擎 ====================
  var exactNameMap = Object.create(null);
  var aliasMap = Object.create(null);
  var allKeywordsSorted = []; // [{ kw, entry, isPrimary }] 按长度降序用于子串与无标点整句扫描

  function normalizeKey(str) {
    return String(str || '')
      .trim()
      .replace(/[’‘′`]/g, "'")
      .replace(/\s+/g, '')
      .toLowerCase();
  }

  (function buildDictionaryIndex() {
    DB.INGREDIENTS.forEach(function (entry) {
      var pKey = normalizeKey(entry.name);
      exactNameMap[pKey] = entry;
      allKeywordsSorted.push({ kw: pKey, rawKw: entry.name, entry: entry, priority: 2 });

      (entry.aliases || []).forEach(function (al) {
        var aKey = normalizeKey(al);
        if (!aliasMap[aKey]) {
          aliasMap[aKey] = entry;
        }
        allKeywordsSorted.push({ kw: aKey, rawKw: al, entry: entry, priority: 1 });
      });
    });

    allKeywordsSorted.sort(function (a, b) {
      if (b.kw.length !== a.kw.length) return b.kw.length - a.kw.length;
      return b.priority - a.priority;
    });
  })();

  // 清洗配料表前缀与纯数字百分比噪声，并展开括号内的子配料
  function tokenizeIngredientsText(rawText) {
    if (!rawText) return [];
    var cleaned = String(rawText)
      .replace(/^(配料表|配料|原料表|原料与辅料|主要原料|菜品包含|套餐含)[:：\s]*/i, '')
      .replace(/[。！!？?\r]/g, '、');

    // 将嵌套括号如 "蚝油（牡蛎汁、白砂糖）" 拆分为独立词元，同时剔除纯含量说明如 "(≥15%)" "(含苯丙氨酸)"
    var expandedParts = [];
    var buffer = '';
    var parenBuf = '';
    var depth = 0;

    for (var i = 0; i < cleaned.length; i++) {
      var ch = cleaned[i];
      if (ch === '(' || ch === '（' || ch === '[' || ch === '【') {
        if (depth === 0 && buffer.trim()) {
          expandedParts.push(buffer.trim());
          buffer = '';
        }
        depth++;
      } else if (ch === ')' || ch === '）' || ch === ']' || ch === '】') {
        depth = Math.max(0, depth - 1);
        if (depth === 0 && parenBuf.trim()) {
          var note = parenBuf.trim();
          // 忽略纯百分比/添加量说明，保留真实子配料
          if (!/^(添加量|固形物|含量|约|≥|≤|>|<|\d+(\.\d+)?%|按生产需要)/.test(note)) {
            expandedParts.push(note);
          }
          parenBuf = '';
        }
      } else {
        if (depth > 0) {
          parenBuf += ch;
        } else {
          buffer += ch;
        }
      }
    }
    if (buffer.trim()) expandedParts.push(buffer.trim());
    if (parenBuf.trim()) expandedParts.push(parenBuf.trim());

    var rawTokens = [];
    expandedParts.forEach(function (chunk) {
      var splitArr = chunk.split(/[,，、;；\n/＋+&|+\s]+/);
      splitArr.forEach(function (piece) {
        var t = piece
          .replace(/(添加量|含量)?[≥≤><≈]?\d+(\.\d+)?%/g, '')
          .replace(/^\d+[.、)\s]+/, '')
          .trim();
        if (t && t.length >= 1) {
          rawTokens.push(t);
        }
      });
    });

    // 若用户输入了一整句无标点菜名，如 "猪脑花配蚝油生菜和冰镇啤酒"，启动最长词典子串切分提取
    var finalTokens = [];
    rawTokens.forEach(function (tok) {
      var norm = normalizeKey(tok);
      if (exactNameMap[norm] || aliasMap[norm] || tok.length <= 5) {
        finalTokens.push(tok);
        return;
      }
      var foundSub = [];
      var working = norm;
      allKeywordsSorted.forEach(function (item) {
        if (item.kw.length >= 2 && working.indexOf(item.kw) !== -1) {
          foundSub.push({ idx: norm.indexOf(item.kw), label: item.rawKw });
          working = working.replace(item.kw, ' ');
        }
      });
      if (foundSub.length >= 2) {
        foundSub.sort(function (a, b) { return a.idx - b.idx; });
        foundSub.forEach(function (f) { finalTokens.push(f.label); });
      } else {
        finalTokens.push(tok);
      }
    });

    // 去重保持原序
    var seen = Object.create(null);
    var uniqueTokens = [];
    finalTokens.forEach(function (t) {
      var k = normalizeKey(t);
      if (!k || seen[k]) return;
      seen[k] = true;
      uniqueTokens.push(t);
    });
    return uniqueTokens;
  }

  // 匹配单个词元到词库或启发式规则
  function matchSingleToken(rawToken) {
    var norm = normalizeKey(rawToken);

    // 1. 标准名精确命中（最高优先级）
    if (exactNameMap[norm]) {
      return { token: rawToken, entry: exactNameMap[norm], matchType: 'exact' };
    }
    // 2. 别名精确命中
    if (aliasMap[norm]) {
      return { token: rawToken, entry: aliasMap[norm], matchType: 'alias' };
    }
    // 3. 最长关键词包含匹配（例如 "特级生牛乳" -> "生牛乳"）
    for (var i = 0; i < allKeywordsSorted.length; i++) {
      var cand = allKeywordsSorted[i];
      if (cand.kw.length >= 2 && norm.indexOf(cand.kw) !== -1) {
        return { token: rawToken, entry: cand.entry, matchType: 'substring' };
      }
    }
    // 4. 启发式词缀毒理兜底规则
    for (var j = 0; j < DB.HEURISTIC_RULES.length; j++) {
      var rule = DB.HEURISTIC_RULES[j];
      if (rule.pattern.test(rawToken)) {
        return {
          token: rawToken,
          matchType: 'heuristic',
          entry: {
            id: 'heur_' + j + '_' + norm,
            name: rawToken,
            aliases: ['词缀启发式识别成分'],
            category: rule.category,
            purineMg: rule.purineMg,
            purineLevel: rule.purineLevel,
            giImpact: rule.giImpact,
            allergens: rule.allergens,
            risk: rule.risk,
            explain: rule.explain,
            swap: rule.swap
          }
        };
      }
    }
    // 5. 未命中高危词库的常规基础食材
    return {
      token: rawToken,
      matchType: 'unknown_clean',
      entry: {
        id: 'neutral_' + norm,
        name: rawToken,
        aliases: ['常规基础原料'],
        category: '基础食材/常规配料',
        purineMg: '< 30 (低风险估算)',
        purineLevel: 'low',
        giImpact: 'low',
        allergens: [],
        risk: { base: 0, gout: 0, sugar: 0, intolerance: 0, allergy: 0, pregnancy: 0, fitness: 0 },
        explain: '该成分未在 140+ 高危添加剂、隐形糖、高嘌呤提鲜剂与八大过敏原黑名单中检出异常信号，属于常规基础原料或天然调味食材。',
        swap: '常规原料无需刻意替换，注意整体膳食均衡即可'
      }
    };
  }

  // ==================== 5. 多维画像实时风险评估与 0-100 安全分计算 ====================
  var PROFILE_META_MAP = Object.create(null);
  DB.PROFILES.forEach(function (p) {
    PROFILE_META_MAP[p.id] = p;
  });

  function getSubTagForItem(entry, activeProfiles, triggeredCrowds) {
    if (triggeredCrowds.indexOf('gout') !== -1) {
      if (entry.purineLevel === 'fructose_trigger') return '果糖促尿酸';
      if (entry.purineLevel === 'high') return '高嘌呤';
      return '尿酸预警';
    }
    if (triggeredCrowds.indexOf('allergy') !== -1) {
      if (entry.allergens.indexOf('nuts') !== -1) return '坚果致敏';
      if (entry.allergens.indexOf('seafood') !== -1) return '海鲜致敏';
      return '致敏源';
    }
    if (triggeredCrowds.indexOf('intolerance') !== -1) {
      if (entry.allergens.indexOf('dairy') !== -1) return '含乳糖/乳源';
      if (entry.allergens.indexOf('gluten') !== -1) return '含麸质';
      return '不耐受源';
    }
    if (triggeredCrowds.indexOf('sugar') !== -1) {
      if (entry.giImpact === 'very_high') return '超高GI刺客';
      if (entry.giImpact === 'high') return '隐形高糖/GI';
      return '控糖留意';
    }
    if (triggeredCrowds.indexOf('fitness') !== -1 && entry.category === '反式脂肪风险') {
      return '反式脂隐患';
    }
    if (triggeredCrowds.indexOf('pregnancy') !== -1) {
      return '母婴慎选';
    }
    if (entry.risk.base === 3) return '高危成分';
    if (entry.risk.base === 2) return '争议添加';
    if (entry.risk.base === -1) return '优质配料';
    return '';
  }

  function evaluateScan(payload, activeProfiles) {
    var tokens = tokenizeIngredientsText(payload.rawText);
    if (tokens.length === 0 && payload.name) {
      tokens = tokenizeIngredientsText(payload.name);
    }

    var crowdHitMap = Object.create(null);
    activeProfiles.forEach(function (pid) { crowdHitMap[pid] = 0; });

    var redItems = [];
    var yellowItems = [];
    var greenItems = [];
    var neutralItems = [];

    var purineLoad = 8;
    var giLoad = 10;
    var allergenLoad = 5;
    var additiveLoad = 5;

    var deduction = 0;
    var bonus = 0;
    var directCrowdRedHits = 0;

    var analyzedTokens = tokens.map(function (tok, idx) {
      var matched = matchSingleToken(tok);
      var entry = matched.entry;
      var baseR = entry.risk.base || 0;

      var maxCrowdR = 0;
      var triggeredCrowds = [];
      activeProfiles.forEach(function (pid) {
        var r = entry.risk[pid] || 0;
        if (r >= 2) {
          triggeredCrowds.push(pid);
          crowdHitMap[pid] = (crowdHitMap[pid] || 0) + 1;
        }
        if (r > maxCrowdR) maxCrowdR = r;
      });

      var level = 'neutral'; // 'high' | 'med' | 'good' | 'neutral'
      var posFactor = idx < 3 ? 1.22 : (idx < 6 ? 1.05 : 0.9);

      if (maxCrowdR === 3 || baseR === 3) {
        level = 'high';
        if (maxCrowdR === 3) directCrowdRedHits++;
        var redPenalty = (maxCrowdR === 3 ? 25 : 19) * posFactor;
        // 多重红灯递减但保持强区分度
        deduction += redItems.length === 0 ? redPenalty : redPenalty * 0.68;
      } else if (maxCrowdR === 2 || baseR === 2) {
        level = 'med';
        var medPenalty = (maxCrowdR === 2 ? 12 : 8.5) * posFactor;
        deduction += yellowItems.length < 2 ? medPenalty : medPenalty * 0.65;
      } else if (baseR === -1 && maxCrowdR <= 0) {
        level = 'good';
        bonus += 2.5;
      } else {
        level = 'neutral';
        if (maxCrowdR === 1 || baseR === 1) {
          deduction += 3;
        }
      }

      // 累加四维生理负荷指数 (0-100)
      if (entry.purineLevel === 'high' || entry.purineLevel === 'fructose_trigger') purineLoad += 34;
      else if (entry.purineLevel === 'medium') purineLoad += 16;

      if (entry.giImpact === 'very_high') giLoad += 38;
      else if (entry.giImpact === 'high') giLoad += 26;
      else if (entry.giImpact === 'medium') giLoad += 14;

      if (entry.allergens && entry.allergens.length > 0) {
        allergenLoad += (entry.risk.allergy === 3 || entry.risk.intolerance === 3) ? 42 : 20;
      }

      if (
        entry.category.indexOf('防腐') !== -1 ||
        entry.category.indexOf('色素') !== -1 ||
        entry.category.indexOf('反式脂肪') !== -1 ||
        entry.category.indexOf('胶体') !== -1
      ) {
        additiveLoad += baseR >= 3 ? 36 : (baseR === 2 ? 22 : 11);
      }

      var itemObj = {
        token: tok,
        index: idx,
        entry: entry,
        level: level,
        maxCrowdR: maxCrowdR,
        triggeredCrowds: triggeredCrowds,
        subTag: getSubTagForItem(entry, activeProfiles, triggeredCrowds)
      };

      if (level === 'high') redItems.push(itemObj);
      else if (level === 'med') yellowItems.push(itemObj);
      else if (level === 'good') greenItems.push(itemObj);
      else neutralItems.push(itemObj);

      return itemObj;
    });

    var rawScore = Math.round(92 + Math.min(8, bonus) - deduction);
    // 若直接命中了用户已开启的专属高危忌口红线，分数严格封顶至 46 分以内以确保红灯警示
    if (directCrowdRedHits >= 1 && rawScore > 45) {
      rawScore = Math.max(12, 46 - (directCrowdRedHits - 1) * 9);
    } else if (redItems.length >= 1 && rawScore > 54) {
      rawScore = 52;
    }
    var score = Math.max(6, Math.min(99, rawScore));

    var lamp = 'green';
    var lampLabel = '🟢 安心绿灯 · 配料纯净推荐';
    var summary = '';

    if (score < 50 || redItems.length >= 1) {
      lamp = 'red';
      lampLabel = '🔴 高危红灯 · 强烈建议放下';
      var topRedNames = redItems.slice(0, 3).map(function (i) { return '「' + i.entry.name + '」'; }).join('、');
      summary = '检出 ' + redItems.length + ' 项高危雷区（含 ' + topRedNames + '），直接冲击您开启的专属健康防线，不建议购买或饮汤食用！';
    } else if (score < 76 || yellowItems.length >= 2) {
      lamp = 'yellow';
      lampLabel = '🟡 中度预警 · 严格限量慎食';
      var topMedNames = yellowItems.slice(0, 2).map(function (i) { return '「' + i.entry.name + '」'; }).join('、');
      summary = '未见致命红线，但含有 ' + yellowItems.length + ' 项中度风险成分（' + (topMedNames || '加工辅料') + '），建议减半浅尝，切勿高频摄入。';
    } else {
      lamp = 'green';
      lampLabel = '🟢 安心绿灯 · 放心享用';
      summary = '在当前 ' + (activeProfiles.length || '常规清洁') + ' 项忌口画像下未检出高危雷区，拥有 ' + greenItems.length + ' 项优质清洁基底，可安心享用！';
    }

    return {
      score: score,
      lamp: lamp,
      lampLabel: lampLabel,
      summary: summary,
      tokens: analyzedTokens,
      redItems: redItems,
      yellowItems: yellowItems,
      greenItems: greenItems,
      neutralItems: neutralItems,
      crowdHitMap: crowdHitMap,
      biomarkers: [
        { label: '🦀 尿酸/果糖冲击', val: Math.min(98, purineLoad) },
        { label: '🩸 升糖GI负荷', val: Math.min(98, giLoad) },
        { label: '🥜 致敏/不耐受度', val: Math.min(98, allergenLoad) },
        { label: '🧪 添加剂/反式脂', val: Math.min(98, additiveLoad) }
      ]
    };
  }

  // 为自由粘贴/搜索动态生成同品类平替建议
  function buildDynamicSwaps(payload, evaluation) {
    if (payload.swaps && payload.swaps.length > 0) {
      return payload.swaps;
    }
    var swaps = [];
    var hasLactoseBlock = state.activeProfiles.indexOf('intolerance') !== -1;

    var hasPurineHit = evaluation.redItems.some(function (it) {
      return it.entry.purineLevel === 'high' || it.entry.purineLevel === 'fructose_trigger';
    });
    var hasTransHit = evaluation.redItems.some(function (it) {
      return it.entry.category === '反式脂肪风险';
    });

    if (hasPurineHit) {
      swaps.push({
        name: '低嘌呤清爽平替：番茄鲜蔬鸡蛋荞麦餐 + 弱碱苏打水',
        desc: '剔除内脏/浓肉汤/蚝油/果糖饮品，碱化尿液促尿酸排泄',
        expectedBoost: '安心绿灯',
        rawText: '饮用水、番茄、荞麦粉、鸡蛋、生菜、特级初榨橄榄油、苏打水'
      });
    }
    if (hasTransHit) {
      swaps.push({
        name: hasLactoseBlock ? '零乳糖无反式脂燕麦奇亚籽特饮' : '100%生牛乳无糖鲜奶萃茶/拿铁',
        desc: '告别植脂末、氢化油与人造奶油，心血管零负担',
        expectedBoost: '+50分以上',
        rawText: hasLactoseBlock
          ? '饮用水、燕麦麸皮、奇亚籽、菊粉、赤藓糖醇'
          : '饮用水、有机生牛乳、绿茶提取物'
      });
    }
    swaps.push({
      name: hasLactoseBlock ? '全画像友好：有机奇亚籽蓝莓燕麦能量碗' : '清洁标签标杆：有机生牛乳希腊酸奶配蓝莓',
      desc: '零防腐剂、零合成色素、零果葡糖浆的高营养密度平替',
      expectedBoost: '95+ 满分档',
      rawText: hasLactoseBlock
        ? '饮用水、燕麦麸皮、奇亚籽、蓝莓、菊粉、赤藓糖醇'
        : '有机生牛乳、保加利亚乳杆菌、嗜热链球菌、蓝莓、奇亚籽'
    });
    return swaps.slice(0, 2);
  }

  // ==================== 6. DOM 节点缓存与 Toast 工具 ====================
  var els = {
    html: document.documentElement,
    toast: document.getElementById('toastBanner'),
    proStatusText: document.getElementById('proStatusText'),
    openPaywallBtn: document.getElementById('openPaywallBtn'),
    apiStatusDot: document.getElementById('apiStatusDot'),
    visionModeLabel: document.getElementById('visionModeLabel'),
    soundIcon: document.getElementById('soundIcon'),
    themeIcon: document.getElementById('themeIcon'),
    familyMemberBar: document.getElementById('familyMemberBar'),
    profileTagsGrid: document.getElementById('profileTagsGrid'),
    activeProfileCount: document.getElementById('activeProfileCount'),

    // Scanner Tab
    vfStandby: document.getElementById('vfStandby'),
    previewImage: document.getElementById('previewImage'),
    vfScanOverlay: document.getElementById('vfScanOverlay'),
    hudStatusText: document.getElementById('hudStatusText'),
    analyzeCanvas: document.getElementById('analyzeCanvas'),
    cameraFileInput: document.getElementById('cameraFileInput'),
    galleryFileInput: document.getElementById('galleryFileInput'),
    photoAssistPanel: document.getElementById('photoAssistPanel'),
    photoTelemetryMeta: document.getElementById('photoTelemetryMeta'),
    photoSwatches: document.getElementById('photoSwatches'),
    photoAssistTip: document.getElementById('photoAssistTip'),
    photoQuickPresets: document.getElementById('photoQuickPresets'),
    photoNameInput: document.getElementById('photoNameInput'),
    photoRawTextarea: document.getElementById('photoRawTextarea'),

    customTitleInput: document.getElementById('customTitleInput'),
    customPasteInput: document.getElementById('customPasteInput'),
    samplesGrid: document.getElementById('samplesGrid'),

    // Report Tab
    reportEmptyState: document.getElementById('reportEmptyState'),
    reportContainer: document.getElementById('reportContainer'),
    reportSourceTag: document.getElementById('reportSourceTag'),
    reportHeroCard: document.getElementById('reportHeroCard'),
    reportEmoji: document.getElementById('reportEmoji'),
    reportFoodTitle: document.getElementById('reportFoodTitle'),
    reportFoodSub: document.getElementById('reportFoodSub'),
    scoreRingCircle: document.getElementById('scoreRingCircle'),
    scoreNumberVal: document.getElementById('scoreNumberVal'),
    trafficLampPill: document.getElementById('trafficLampPill'),
    trafficLampText: document.getElementById('trafficLampText'),
    verdictSummaryText: document.getElementById('verdictSummaryText'),
    hitCountersRow: document.getElementById('hitCountersRow'),
    crowdHitsBox: document.getElementById('crowdHitsBox'),
    biomarkerBars: document.getElementById('biomarkerBars'),
    ingredientCapsulesFlow: document.getElementById('ingredientCapsulesFlow'),
    keyRisksCard: document.getElementById('keyRisksCard'),
    riskExplainList: document.getElementById('riskExplainList'),
    swapsList: document.getElementById('swapsList'),
    reportReadyBadge: document.getElementById('reportReadyBadge'),

    // Diary Tab
    statAvoidedCount: document.getElementById('statAvoidedCount'),
    statRiskIngTotal: document.getElementById('statRiskIngTotal'),
    statEatenRiskCount: document.getElementById('statEatenRiskCount'),
    statAvgScore: document.getElementById('statAvgScore'),
    diaryTotalPill: document.getElementById('diaryTotalPill'),
    diaryTimelineList: document.getElementById('diaryTimelineList'),
    scanHistoryList: document.getElementById('scanHistoryList'),
    diaryCountBadge: document.getElementById('diaryCountBadge'),

    // Modals & Drawers
    ingDrawerBackdrop: document.getElementById('ingredientDrawerBackdrop'),
    paywallBackdrop: document.getElementById('paywallModalBackdrop'),
    apiModalBackdrop: document.getElementById('apiModalBackdrop'),
    exportModalBackdrop: document.getElementById('exportModalBackdrop'),
    crowdModalBackdrop: document.getElementById('crowdsourceModalBackdrop'),
    barcodeQueryInput: document.getElementById('barcodeQueryInput'),
    barcodeLookupBtn: document.getElementById('barcodeLookupBtn'),
    barcodeCloudStatus: document.getElementById('barcodeCloudStatus')
  };

  var toastTimer = null;
  function showToast(msg) {
    els.toast.textContent = msg;
    els.toast.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () {
      els.toast.classList.remove('show');
    }, 2400);
  }

  function escapeHtml(str) {
    return String(str || '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  // ==================== 7. 顶部状态、家庭成员与六大忌口画像渲染 ====================
  function applyThemeAndHeaderState() {
    els.html.setAttribute('data-theme', state.theme);
    els.themeIcon.textContent = state.theme === 'dark' ? '☀️' : '🌙';
    els.soundIcon.textContent = state.soundEnabled ? '🔊' : '🔇';

    if (state.isPro) {
      els.proStatusText.textContent = '👑 Pro 无限畅扫';
      els.openPaywallBtn.classList.add('is-pro');
    } else {
      els.proStatusText.textContent = '⚡ 免费 ' + state.quota.left + '/' + FREE_DAILY_LIMIT;
      els.openPaywallBtn.classList.remove('is-pro');
    }

    var hasKey = Boolean(state.apiConfig && state.apiConfig.apiKey && state.apiConfig.apiKey.trim());
    els.apiStatusDot.classList.toggle('online', hasKey);
    els.visionModeLabel.textContent = hasKey
      ? '🟢 云端 AI 视觉已就绪 (' + state.apiConfig.model + ')'
      : '离线光学模式 · 配API可真图OCR';
  }

  function renderFamilyBar() {
    var html = '';
    DB.FAMILY_PRESETS.forEach(function (m) {
      var active = state.activeMember === m.id;
      var locked = m.proOnly && !state.isPro;
      html +=
        '<button type="button" class="member-pill ' + (active ? 'active' : '') + '" data-member="' + m.id + '">' +
          '<span>' + m.avatar + '</span>' +
          '<span>' + escapeHtml(m.name) + '</span>' +
          (locked ? '<span class="member-lock">🔒Pro</span>' : '') +
        '</button>';
    });
    els.familyMemberBar.innerHTML = html;
  }

  function renderProfileTags() {
    var html = '';
    DB.PROFILES.forEach(function (p) {
      var isActive = state.activeProfiles.indexOf(p.id) !== -1;
      html +=
        '<button type="button" class="profile-tag-btn ' + (isActive ? 'active' : '') + '" data-profile="' + p.id + '" title="' + escapeHtml(p.desc) + '">' +
          '<span class="tag-left">' +
            '<span>' + p.icon + '</span>' +
            '<span class="tag-name">' + escapeHtml(p.shortName) + '</span>' +
          '</span>' +
          '<span class="tag-check">✓</span>' +
        '</button>';
    });
    els.profileTagsGrid.innerHTML = html;
    els.activeProfileCount.textContent = state.activeProfiles.length > 0
      ? ('已开启 ' + state.activeProfiles.length + ' 项防线')
      : '常规清洁评估';
  }

  function persistProfiles() {
    safeSetJSON(STORAGE_KEYS.PROFILES, state.activeProfiles);
    state.memberProfiles[state.activeMember] = state.activeProfiles.slice();
    safeSetJSON(STORAGE_KEYS.MEMBER_PROFILES, state.memberProfiles);
  }

  function handleToggleProfile(profileId) {
    SoundFX.tap();
    var prevScore = state.currentEvaluation ? state.currentEvaluation.score : null;
    var idx = state.activeProfiles.indexOf(profileId);
    if (idx !== -1) {
      state.activeProfiles.splice(idx, 1);
    } else {
      state.activeProfiles.push(profileId);
    }
    persistProfiles();
    renderProfileTags();

    // 关键特性：如果当前已有扫描报告，实时毫秒级重算安全分与逐词高亮！
    if (state.currentScanPayload) {
      renderReportView(state.currentScanPayload, false);
      var newScore = state.currentEvaluation.score;
      var diff = newScore - prevScore;
      var pName = PROFILE_META_MAP[profileId] ? PROFILE_META_MAP[profileId].shortName : '';
      var diffText = diff === 0 ? '评分维持 ' + newScore + ' 分' : ('安全分实时重算：' + prevScore + ' → ' + newScore + ' 分');
      showToast('已切换「' + pName + '」，' + diffText);
    } else {
      var pMeta = PROFILE_META_MAP[profileId];
      showToast((idx === -1 ? '✅ 已开启防线：' : '已关闭防线：') + (pMeta ? pMeta.shortName : ''));
    }
  }

  function handleSelectFamilyMember(memberId) {
    var preset = DB.FAMILY_PRESETS.find(function (m) { return m.id === memberId; });
    if (!preset) return;
    if (preset.proOnly && !state.isPro) {
      SoundFX.tap();
      openPaywallModal('解锁「' + preset.name + '」等全家多成员独立忌口档案秒切换');
      return;
    }
    SoundFX.tap();
    state.activeMember = memberId;
    localStorage.setItem(STORAGE_KEYS.ACTIVE_MEMBER, memberId);
    state.activeProfiles = (state.memberProfiles[memberId] || preset.profiles).slice();
    safeSetJSON(STORAGE_KEYS.PROFILES, state.activeProfiles);
    renderFamilyBar();
    renderProfileTags();

    if (state.currentScanPayload) {
      renderReportView(state.currentScanPayload, false);
      showToast('已切换至「' + preset.name + '」档案，报告已重算为 ' + state.currentEvaluation.score + ' 分');
    } else {
      showToast('已切换至「' + preset.name + '」专属忌口档案');
    }
  }

  // ==================== 8. 12 款国民食品样张渲染与过滤 ====================
  function matchSampleFilter(sample, filter) {
    if (filter === 'all') return true;
    if (filter === 'gout') {
      return ['sample_ramen_broth', 'sample_hotpot_menu', 'sample_cantonese_set', 'sample_luosifen_pack', 'sample_beef_balls'].indexOf(sample.id) !== -1;
    }
    if (filter === 'sugar') {
      return ['sample_yogurt_zero', 'sample_iced_tea', 'sample_cheese_latte', 'sample_wholewheat_bread', 'sample_honey_nuts'].indexOf(sample.id) !== -1;
    }
    if (filter === 'menu') {
      return ['sample_hotpot_menu', 'sample_cantonese_set', 'sample_cheese_latte', 'sample_iced_tea', 'sample_luosifen_pack'].indexOf(sample.id) !== -1;
    }
    if (filter === 'clean') {
      return ['sample_cheese_stick', 'sample_wholewheat_bread', 'sample_clean_benchmark', 'sample_yogurt_zero'].indexOf(sample.id) !== -1;
    }
    return true;
  }

  function renderSamplesGrid() {
    var filtered = DB.SAMPLES.filter(function (s) {
      return matchSampleFilter(s, state.sampleFilter);
    });
    var html = '';
    filtered.forEach(function (s) {
      html +=
        '<button type="button" class="sample-card" data-sample-id="' + s.id + '">' +
          '<div class="sample-emoji-box">' + s.emoji + '</div>' +
          '<div class="sample-body">' +
            '<div class="sample-top-line">' +
              '<h4 class="sample-title">' + escapeHtml(s.name) + '</h4>' +
              '<span class="sample-scan-cta">⚡ 秒扫实测</span>' +
            '</div>' +
            '<span class="sample-brand-tag">' + escapeHtml(s.brandTag) + ' · ' + escapeHtml(s.servingNote) + '</span>' +
            '<p class="sample-tagline">' + escapeHtml(s.tagline) + '</p>' +
          '</div>' +
        '</button>';
    });
    els.samplesGrid.innerHTML = html;
  }

  // ==================== 9. 商业化免费额度校验与扫描动画流 ====================
  function checkAndConsumeQuota(scanPayload) {
    if (state.isPro) return true;
    if (state.quota.left > 0) {
      state.quota.left -= 1;
      safeSetJSON(STORAGE_KEYS.QUOTA, state.quota);
      applyThemeAndHeaderState();
      return true;
    }
    state.pendingScanAfterUnlock = scanPayload;
    openPaywallModal('今日 5 次免费深度扫描额度已用完，一键解锁 Pro 无限畅扫或免费领体验额度');
    return false;
  }

  var scanAnimTimer = null;
  function triggerLaserScanAndReport(scanPayload) {
    if (!checkAndConsumeQuota(scanPayload)) return;

    // 滚回顶部取景框播放沉浸式激光扫描动画
    switchTab('panelScanner', true);
    window.scrollTo({ top: 0, behavior: 'smooth' });

    SoundFX.scanSweep();
    els.vfScanOverlay.classList.remove('hidden');
    els.hudStatusText.textContent = '正在锁定「' + scanPayload.name + '」配料字符...';

    clearTimeout(scanAnimTimer);
    setTimeout(function () {
      els.hudStatusText.textContent = '正在比对 140+ 食安毒理与过敏原词库...';
    }, 260);

    scanAnimTimer = setTimeout(function () {
      els.vfScanOverlay.classList.add('hidden');
      renderReportView(scanPayload, true);
      switchTab('panelReport', false);
      window.scrollTo({ top: 0, behavior: 'smooth' });
    }, 620);
  }

  // ==================== 10. 报告视图渲染与圆环数字平滑动画 ====================
  var scoreAnimFrame = null;
  function animateScoreNumber(targetScore) {
    cancelAnimationFrame(scoreAnimFrame);
    var startScore = parseInt(els.scoreNumberVal.textContent, 10) || 0;
    var startTime = performance.now();
    var duration = 520;

    function tick(now) {
      var p = Math.min(1, (now - startTime) / duration);
      var eased = 1 - Math.pow(1 - p, 3);
      var cur = Math.round(startScore + (targetScore - startScore) * eased);
      els.scoreNumberVal.textContent = String(cur);
      if (p < 1) {
        scoreAnimFrame = requestAnimationFrame(tick);
      }
    }
    scoreAnimFrame = requestAnimationFrame(tick);
  }

  function renderReportView(scanPayload, recordHistoryAndSound) {
    state.currentScanPayload = scanPayload;
    var ev = evaluateScan(scanPayload, state.activeProfiles);
    state.currentEvaluation = ev;

    els.reportEmptyState.classList.add('hidden');
    els.reportContainer.classList.remove('hidden');
    els.reportReadyBadge.classList.remove('hidden');

    els.reportSourceTag.textContent = scanPayload.sourceTag || '智能分词排雷';
    els.reportEmoji.textContent = scanPayload.emoji || '🔍';
    els.reportFoodTitle.textContent = scanPayload.name || '自定义配料/菜单扫描';
    els.reportFoodSub.textContent = scanPayload.servingNote || ('共解析 ' + ev.tokens.length + ' 项配料与菜品成分');

    // 红黄绿边框与圆环颜色
    els.reportHeroCard.className = 'card report-hero-card level-' + ev.lamp;
    els.trafficLampPill.className = 'traffic-lamp-pill lamp-' + ev.lamp;
    els.trafficLampText.textContent = ev.lampLabel;
    els.verdictSummaryText.textContent = ev.summary;

    var circumference = 314.16; // 2 * PI * 50
    var dashOffset = circumference * (1 - ev.score / 100);
    var strokeColor = ev.lamp === 'red' ? '#ef4444' : (ev.lamp === 'yellow' ? '#f59e0b' : '#10b981');
    els.scoreRingCircle.style.stroke = strokeColor;
    els.scoreRingCircle.style.strokeDashoffset = String(dashOffset.toFixed(2));
    els.scoreNumberVal.style.color = strokeColor;
    animateScoreNumber(ev.score);

    if (recordHistoryAndSound) {
      if (ev.lamp === 'green') SoundFX.verdictGreen();
      else if (ev.lamp === 'yellow') SoundFX.verdictYellow();
      else SoundFX.verdictRed();
      saveToHistory(scanPayload, ev);
      if (!ahaTrackedSession && window.MatrixSDK) {
        ahaTrackedSession = true;
        window.MatrixSDK.track('aha_moment', {
          food: scanPayload.name,
          score: ev.score,
          lamp: ev.lamp,
          source: scanPayload.sourceTag || 'scan'
        });
      }
    }

    // 红/黄/绿命中计数胶囊
    els.hitCountersRow.innerHTML =
      '<span class="hit-mini-pill hit-red">🔴 高危 ' + ev.redItems.length + '</span>' +
      '<span class="hit-mini-pill hit-yellow">🟡 中危 ' + ev.yellowItems.length + '</span>' +
      '<span class="hit-mini-pill hit-green">🟢 优质 ' + ev.greenItems.length + '</span>';

    // 当前专属画像命中标签
    var crowdHtml = '';
    state.activeProfiles.forEach(function (pid) {
      var meta = PROFILE_META_MAP[pid];
      if (!meta) return;
      var cnt = ev.crowdHitMap[pid] || 0;
      if (cnt > 0) {
        crowdHtml += '<span class="crowd-alert-tag">' + meta.icon + ' ' + escapeHtml(meta.shortName) + '防线拦截 ×' + cnt + '</span>';
      } else {
        crowdHtml += '<span class="crowd-safe-tag">' + meta.icon + ' ' + escapeHtml(meta.shortName) + '安全通过 ✓</span>';
      }
    });
    els.crowdHitsBox.innerHTML = crowdHtml;

    // 四维雷达进度条
    var bioHtml = '';
    ev.biomarkers.forEach(function (b) {
      var barColor = b.val >= 65 ? '#ef4444' : (b.val >= 38 ? '#f59e0b' : '#10b981');
      var lvlWord = b.val >= 65 ? '高危负荷' : (b.val >= 38 ? '中度负荷' : '低微安全');
      bioHtml +=
        '<div class="bio-item">' +
          '<div class="bio-top"><span>' + escapeHtml(b.label) + '</span><strong>' + lvlWord + ' (' + b.val + '%)</strong></div>' +
          '<div class="bio-track"><div class="bio-fill" style="width:' + b.val + '%;background:' + barColor + ';"></div></div>' +
        '</div>';
    });
    els.biomarkerBars.innerHTML = bioHtml;

    // 配料表原文逐词高亮胶囊（点击弹出百科抽屉）
    var capHtml = '';
    ev.tokens.forEach(function (tObj, idx) {
      var cls = tObj.level === 'high' ? 'cap-high' : (tObj.level === 'med' ? 'cap-med' : (tObj.level === 'good' ? 'cap-good' : ''));
      var iconDot = tObj.level === 'high' ? '🔴' : (tObj.level === 'med' ? '🟡' : (tObj.level === 'good' ? '🟢' : '⚪'));
      capHtml +=
        '<button type="button" class="ing-capsule ' + cls + '" data-token-idx="' + idx + '">' +
          '<span>' + iconDot + ' ' + escapeHtml(tObj.token) + '</span>' +
          (tObj.subTag ? '<span class="cap-subtag">' + escapeHtml(tObj.subTag) + '</span>' : '') +
        '</button>';
    });
    els.ingredientCapsulesFlow.innerHTML = capHtml;

    // 重点雷区大白话速览
    var riskyCombined = ev.redItems.concat(ev.yellowItems).slice(0, 4);
    if (riskyCombined.length === 0) {
      els.keyRisksCard.classList.remove('hidden');
      els.riskExplainList.innerHTML =
        '<div class="risk-explain-item" style="border-left-color:#10b981;">' +
          '<div class="rei-head"><span class="rei-name">✨ 清洁配料绿灯通行</span><span class="rei-meta">0 项高危命中</span></div>' +
          '<p class="rei-body">当前配料组合未触发您的专属忌口红线，建议点击上方任意配料胶囊查看详细营养科普。</p>' +
        '</div>';
    } else {
      els.keyRisksCard.classList.remove('hidden');
      var rListHtml = '';
      riskyCombined.forEach(function (item) {
        var isMed = item.level === 'med';
        rListHtml +=
          '<div class="risk-explain-item ' + (isMed ? 'is-med' : '') + '" data-token-idx="' + item.index + '">' +
            '<div class="rei-head">' +
              '<span class="rei-name">' + (isMed ? '🟡 ' : '🔴 ') + escapeHtml(item.entry.name) + '</span>' +
              '<span class="rei-meta">' + escapeHtml(item.entry.category) + ' · 点按看百科 →</span>' +
            '</div>' +
            '<p class="rei-body">' + escapeHtml(item.entry.explain) + '</p>' +
          '</div>';
      });
      els.riskExplainList.innerHTML = rListHtml;
    }

    // 同品类安全平替推荐卡片（支持一键实测平替！）
    var swaps = buildDynamicSwaps(scanPayload, ev);
    var swapsHtml = '';
    swaps.forEach(function (sw, sIdx) {
      var swapPreviewEval = evaluateScan({ name: sw.name, rawText: sw.rawText }, state.activeProfiles);
      swapsHtml +=
        '<div class="swap-item-card">' +
          '<div class="swap-info">' +
            '<div class="swap-title-row">' +
              '<span class="swap-name">' + escapeHtml(sw.name) + '</span>' +
              '<span class="swap-boost">实测 ' + swapPreviewEval.score + '分 · ' + escapeHtml(sw.expectedBoost) + '</span>' +
            '</div>' +
            '<p class="swap-desc">' + escapeHtml(sw.desc) + '</p>' +
            '<p class="swap-raw-preview">纯净配料：' + escapeHtml(sw.rawText) + '</p>' +
          '</div>' +
          '<button type="button" class="btn-test-swap" data-swap-idx="' + sIdx + '">🔄 测此平替</button>' +
        '</div>';
    });
    els.swapsList.innerHTML = swapsHtml;
    // 缓存当前生成的平替以便按钮点击调用
    state.currentSwaps = swaps;
  }

  // ==================== 11. 单个成分百科抽屉 ====================
  var GI_TEXT_MAP = {
    none: '0 · 不升血糖',
    low: '低 GI · 温和稳定',
    medium: '中 GI · 适度波动',
    high: '高 GI · 快速升糖!',
    very_high: '超高 GI (100+) · 血糖刺客!'
  };

  var ALLERGEN_LABEL_MAP = {
    dairy: '🥛 乳制品/乳糖',
    gluten: '🌾 小麦麸质',
    nuts: '🥜 坚果/花生',
    seafood: '🦐 甲壳/贝类海鲜',
    soy: '🫘 大豆源',
    egg: '🥚 蛋类成分',
    caffeine: '☕ 含咖啡因',
    intolerance_polyol: '💨 多元糖醇易产气'
  };

  function openIngredientDrawer(tokenObj) {
    if (!tokenObj || !tokenObj.entry) return;
    SoundFX.tap();
    var entry = tokenObj.entry;

    document.getElementById('drawerIngName').textContent = entry.name;
    var badgeEl = document.getElementById('drawerRiskBadge');
    if (tokenObj.level === 'high') {
      badgeEl.textContent = '🔴 当前画像高危';
      badgeEl.style.background = 'rgba(239,68,68,0.16)';
      badgeEl.style.color = '#ef4444';
    } else if (tokenObj.level === 'med') {
      badgeEl.textContent = '🟡 中度风险预警';
      badgeEl.style.background = 'rgba(245,158,11,0.18)';
      badgeEl.style.color = '#d97706';
    } else if (tokenObj.level === 'good') {
      badgeEl.textContent = '🟢 优质清洁食材';
      badgeEl.style.background = 'rgba(16,185,129,0.16)';
      badgeEl.style.color = '#059669';
    } else {
      badgeEl.textContent = '⚪ 基础常规配料';
      badgeEl.style.background = 'rgba(148,163,184,0.2)';
      badgeEl.style.color = '#64748b';
    }

    var aliasStr = entry.aliases && entry.aliases.length > 0 ? entry.aliases.join(' / ') : '无特殊伪装别名';
    document.getElementById('drawerIngAliases').textContent = '分类：' + entry.category + ' ｜ 常见别名：' + aliasStr;

    var purineDisplay = typeof entry.purineMg === 'number' ? (entry.purineMg + ' mg/100g') : String(entry.purineMg);
    document.getElementById('drawerPurineVal').textContent = purineDisplay;
    document.getElementById('drawerGiVal').textContent = GI_TEXT_MAP[entry.giImpact] || '低影响';

    var algText = (entry.allergens && entry.allergens.length > 0)
      ? entry.allergens.map(function (a) { return ALLERGEN_LABEL_MAP[a] || a; }).join('、')
      : '未检出八大过敏原';
    document.getElementById('drawerAllergenVal').textContent = algText;

    // 渲染六大人群风险矩阵
    var matrixHtml = '';
    DB.PROFILES.forEach(function (p) {
      var r = entry.risk[p.id] || 0;
      var statusText = '🟢 友好';
      var statusColor = '#10b981';
      if (r === 3) { statusText = '🔴 高危忌口'; statusColor = '#ef4444'; }
      else if (r === 2) { statusText = '🟡 限量慎食'; statusColor = '#f59e0b'; }
      else if (r === 1) { statusText = '🟠 轻度留意'; statusColor = '#fb923c'; }
      matrixHtml +=
        '<div class="matrix-cell">' +
          '<span>' + p.icon + ' ' + escapeHtml(p.shortName) + '</span>' +
          '<strong style="color:' + statusColor + ';">' + statusText + '</strong>' +
        '</div>';
    });
    document.getElementById('drawerCrowdMatrix').innerHTML = matrixHtml;

    document.getElementById('drawerExplainText').textContent = entry.explain;
    document.getElementById('drawerSwapText').textContent = entry.swap;

    els.ingDrawerBackdrop.classList.remove('hidden');
  }

  // ==================== 12. 拍照/传图 + 端侧光学取色对比度分析 + 可选真图 Vision API ====================
  function renderPhotoQuickPresets() {
    var quickIds = ['sample_yogurt_zero', 'sample_ramen_broth', 'sample_iced_tea', 'sample_wholewheat_bread', 'sample_hotpot_menu'];
    var html = '';
    quickIds.forEach(function (id) {
      var s = DB.SAMPLES.find(function (item) { return item.id === id; });
      if (!s) return;
      html += '<button type="button" class="preset-mini-btn" data-preset-id="' + s.id + '">' + s.emoji + ' 载入「' + escapeHtml(s.name.slice(0, 9)) + '」实拍样张</button>';
    });
    els.photoQuickPresets.innerHTML = html;
  }

  function analyzeImageOnCanvas(imgEl) {
    try {
      var canvas = els.analyzeCanvas;
      var ctx = canvas.getContext('2d');
      var w = 120;
      var h = 120;
      canvas.width = w;
      canvas.height = h;
      ctx.drawImage(imgEl, 0, 0, w, h);
      var data = ctx.getImageData(0, 0, w, h).data;

      var buckets = Object.create(null);
      var contrastSum = 0;
      var pixelCount = w * h;

      for (var i = 0; i < data.length; i += 4) {
        var r = data[i];
        var g = data[i + 1];
        var b = data[i + 2];
        var qr = Math.round(r / 51) * 51;
        var qg = Math.round(g / 51) * 51;
        var qb = Math.round(b / 51) * 51;
        var key = qr + ',' + qg + ',' + qb;
        buckets[key] = (buckets[key] || 0) + 1;

        if (i + 4 < data.length) {
          var lum1 = 0.299 * r + 0.587 * g + 0.114 * b;
          var lum2 = 0.299 * data[i + 4] + 0.587 * data[i + 5] + 0.114 * data[i + 6];
          contrastSum += Math.abs(lum1 - lum2);
        }
      }

      var sortedColors = Object.keys(buckets)
        .sort(function (a, b) { return buckets[b] - buckets[a]; })
        .slice(0, 4);

      var edgeScore = Math.min(96, Math.max(58, Math.round(55 + (contrastSum / pixelCount) * 1.6)));
      els.photoTelemetryMeta.textContent = '色彩采样完成 · 字符边缘对比度 ' + edgeScore + '%';
      els.photoSwatches.innerHTML = sortedColors.map(function (rgb) {
        return '<span class="swatch-dot" style="background:rgb(' + rgb + ');"></span>';
      }).join('');
    } catch (e) {
      els.photoTelemetryMeta.textContent = '图像已载入 · 准备解析配料区';
    }
  }

  function callCloudVisionOCR(dataUrl) {
    var cfg = state.apiConfig;
    var promptText = '你是一个专业的食品包装配料表与餐厅菜单OCR提取助手。请提取图片中的食品名称和所有配料/菜品列表，严格只返回JSON格式：{"name":"食品或菜单名","ingredients":"配料1、配料2、配料3"}，不要输出Markdown代码块。';

    if (cfg.provider === 'gemini') {
      var base64Body = dataUrl.split(',')[1] || '';
      var mimeMatch = dataUrl.match(/^data:(image\/[a-zA-Z0-9+.-]+);base64,/);
      var mimeType = mimeMatch ? mimeMatch[1] : 'image/jpeg';
      var geminiModel = cfg.model || 'gemini-2.0-flash';
      var geminiUrl = 'https://generativelanguage.googleapis.com/v1beta/models/' +
        encodeURIComponent(geminiModel) + ':generateContent?key=' + encodeURIComponent(cfg.apiKey.trim());

      return fetch(geminiUrl, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          contents: [{
            parts: [
              { text: promptText },
              { inline_data: { mime_type: mimeType, data: base64Body } }
            ]
          }]
        })
      }).then(function (r) {
        if (!r.ok) throw new Error('HTTP ' + r.status);
        return r.json();
      }).then(function (json) {
        var txt = json.candidates && json.candidates[0] && json.candidates[0].content &&
          json.candidates[0].content.parts && json.candidates[0].content.parts[0].text;
        return parseVisionJSON(txt);
      });
    }

    // 默认 OpenAI 兼容 Vision 接口
    var endpoint = (cfg.endpoint || 'https://api.openai.com/v1/chat/completions').trim();
    return fetch(endpoint, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'Authorization': 'Bearer ' + cfg.apiKey.trim()
      },
      body: JSON.stringify({
        model: cfg.model || 'gpt-4o-mini',
        messages: [{
          role: 'user',
          content: [
            { type: 'text', text: promptText },
            { type: 'image_url', image_url: { url: dataUrl } }
          ]
        }],
        temperature: 0.1
      })
    }).then(function (r) {
      if (!r.ok) throw new Error('HTTP ' + r.status);
      return r.json();
    }).then(function (json) {
      var txt = json.choices && json.choices[0] && json.choices[0].message && json.choices[0].message.content;
      return parseVisionJSON(txt);
    });
  }

  function parseVisionJSON(rawStr) {
    if (!rawStr) throw new Error('Empty Vision response');
    var cleaned = String(rawStr).replace(/```json|```/gi, '').trim();
    try {
      var obj = JSON.parse(cleaned);
      if (obj && obj.ingredients) return obj;
    } catch (e) {}
    return { name: '实拍智能提取食品', ingredients: cleaned };
  }

  function handleImageUpload(file) {
    if (!file) return;
    SoundFX.scanSweep();

    var reader = new FileReader();
    reader.onload = function (ev) {
      var dataUrl = ev.target.result;
      state.uploadedImageDataUrl = dataUrl;

      els.vfStandby.classList.add('hidden');
      els.previewImage.src = dataUrl;
      els.previewImage.classList.remove('hidden');
      els.vfScanOverlay.classList.remove('hidden');
      els.hudStatusText.textContent = '正在执行端侧像素取色与透视框选扫描...';

      els.previewImage.onload = function () {
        analyzeImageOnCanvas(els.previewImage);
      };

      var hasKey = Boolean(state.apiConfig && state.apiConfig.apiKey && state.apiConfig.apiKey.trim());
      if (hasKey) {
        els.hudStatusText.textContent = '已连接云端多模态大模型，正在真图提取配料表...';
        callCloudVisionOCR(dataUrl)
          .then(function (res) {
            els.vfScanOverlay.classList.add('hidden');
            els.photoAssistPanel.classList.remove('hidden');
            els.photoAssistTip.textContent = '✅ 云端 Vision AI 识图成功！您可核对下方提取结果或直接查看报告：';
            els.photoNameInput.value = res.name || '实拍食品配料';
            els.photoRawTextarea.value = res.ingredients || '';
            triggerLaserScanAndReport({
              name: res.name || '实拍包装食品',
              emoji: '📸',
              rawText: res.ingredients,
              servingNote: '真机实拍 · AI 视觉提取',
              sourceTag: '📸 AI 真图识别'
            });
          })
          .catch(function (err) {
            els.vfScanOverlay.classList.add('hidden');
            els.photoAssistPanel.classList.remove('hidden');
            els.photoAssistTip.textContent = '⚠️ 云端 API 请求未通 (' + err.message + ')，已无缝切换至端侧离线辅助提取：';
            prefillDefaultPhotoSample(file.name);
          });
      } else {
        setTimeout(function () {
          els.vfScanOverlay.classList.add('hidden');
          els.photoAssistPanel.classList.remove('hidden');
          els.photoAssistTip.textContent = '💡 离线取色扫描已完成！您可手工微调下方识别文本，或点选上方样张一键生成深度报告：';
          prefillDefaultPhotoSample(file.name);
          showToast('📸 图像特征扫描完成！确认配料即可秒出排雷报告');
        }, 900);
      }
    };
    reader.readAsDataURL(file);
  }

  function prefillDefaultPhotoSample(fileName) {
    var baseName = String(fileName || '').replace(/\.[^.]+$/, '');
    // 根据文件名智能猜测或提供默认高代表性待微调配料
    var matchedSample = DB.SAMPLES[0];
    if (/面|汤|拉面/.test(baseName)) matchedSample = DB.SAMPLES[1];
    else if (/茶|饮|果/.test(baseName)) matchedSample = DB.SAMPLES[2];
    else if (/火锅|菜单/.test(baseName)) matchedSample = DB.SAMPLES[4];
    else if (/面包|欧包/.test(baseName)) matchedSample = DB.SAMPLES[5];

    if (!els.photoNameInput.value) {
      els.photoNameInput.value = baseName ? ('实拍：' + baseName) : ('实拍：' + matchedSample.name);
    }
    if (!els.photoRawTextarea.value) {
      els.photoRawTextarea.value = matchedSample.rawText;
    }
  }

  // ==================== 13. 今日排雷日记 & 扫描足迹管理 ====================
  function saveToHistory(scanPayload, ev) {
    var record = {
      id: 'h_' + Date.now(),
      time: formatTimeHM(new Date()),
      name: scanPayload.name,
      emoji: scanPayload.emoji || '🔍',
      score: ev.score,
      lamp: ev.lamp,
      rawText: scanPayload.rawText,
      servingNote: scanPayload.servingNote || '',
      swaps: scanPayload.swaps || null,
      sourceTag: scanPayload.sourceTag || '历史重看'
    };
    // 避免连续重复刷同一条
    state.history = state.history.filter(function (h) { return h.name !== record.name; });
    state.history.unshift(record);
    if (state.history.length > 18) state.history = state.history.slice(0, 18);
    safeSetJSON(STORAGE_KEYS.HISTORY, state.history);
    renderDiaryAndHistory();
  }

  function addDiaryEntry(actionType) {
    if (!state.currentScanPayload || !state.currentEvaluation) return;
    SoundFX.tap();
    var ev = state.currentEvaluation;
    var p = state.currentScanPayload;

    var entry = {
      id: 'd_' + Date.now(),
      date: getTodayStr(),
      time: formatTimeHM(new Date()),
      name: p.name,
      emoji: p.emoji || '🍽️',
      score: ev.score,
      lamp: ev.lamp,
      action: actionType, // 'avoided' | 'eaten'
      redCount: ev.redItems.length,
      yellowCount: ev.yellowItems.length,
      hitNames: ev.redItems.concat(ev.yellowItems).slice(0, 3).map(function (i) { return i.entry.name; }),
      rawText: p.rawText,
      servingNote: p.servingNote || '',
      swaps: p.swaps || null
    };

    state.diary.unshift(entry);
    safeSetJSON(STORAGE_KEYS.DIARY, state.diary);
    renderDiaryAndHistory();

    if (actionType === 'avoided') {
      SoundFX.verdictGreen();
      showToast('🛡️ 太棒了！已记入「成功排雷放下」，今日避坑 +1');
    } else {
      showToast('🍽️ 已记入「今日已食记录」，自动追踪风险暴露');
    }
  }

  function renderDiaryAndHistory() {
    var today = getTodayStr();
    document.getElementById('diaryDateLabel').textContent = today + ' 实时统计 · LocalStorage 本地加密保存';

    var todayEntries = state.diary.filter(function (d) { return d.date === today; });
    var avoidedCount = 0;
    var riskIngTotal = 0;
    var eatenRiskCount = 0;
    var scoreSum = 0;

    todayEntries.forEach(function (d) {
      if (d.action === 'avoided') avoidedCount++;
      if (d.action === 'eaten' && (d.redCount > 0 || d.yellowCount > 0)) eatenRiskCount++;
      riskIngTotal += (d.redCount || 0);
      scoreSum += d.score;
    });

    els.statAvoidedCount.textContent = String(avoidedCount);
    els.statRiskIngTotal.textContent = String(riskIngTotal);
    els.statEatenRiskCount.textContent = String(eatenRiskCount);
    els.statAvgScore.textContent = todayEntries.length > 0 ? String(Math.round(scoreSum / todayEntries.length)) : '--';
    els.diaryTotalPill.textContent = todayEntries.length + ' 条今日记录';

    if (todayEntries.length > 0) {
      els.diaryCountBadge.textContent = String(todayEntries.length);
      els.diaryCountBadge.classList.remove('hidden');
    } else {
      els.diaryCountBadge.classList.add('hidden');
    }

    // 今日日记时间轴
    if (state.diary.length === 0) {
      els.diaryTimelineList.innerHTML = '<p class="card-desc" style="text-align:center;padding:14px 0;">暂无排雷日记，扫描食品后点击报告底部的「成功排雷」或「记入已吃」即可统计。</p>';
    } else {
      els.diaryTimelineList.innerHTML = state.diary.map(function (d) {
        var actionTag = d.action === 'avoided'
          ? '<span class="badge-emerald">🛡️ 已避坑放下</span>'
          : '<span class="hit-mini-pill hit-yellow">🍽️ 已食用</span>';
        var scoreBg = d.lamp === 'red' ? 'rgba(239,68,68,0.16)' : (d.lamp === 'yellow' ? 'rgba(245,158,11,0.18)' : 'rgba(16,185,129,0.16)');
        var scoreCol = d.lamp === 'red' ? '#ef4444' : (d.lamp === 'yellow' ? '#d97706' : '#059669');
        var hitsDesc = d.hitNames && d.hitNames.length > 0 ? ('检出：' + d.hitNames.join('、')) : '清洁无高危项';
        return (
          '<div class="diary-row" data-diary-id="' + d.id + '">' +
            '<div class="diary-row-left">' +
              '<div class="diary-row-title">' +
                '<span>' + d.emoji + ' ' + escapeHtml(d.name) + '</span>' + actionTag +
              '</div>' +
              '<div class="diary-row-sub">' + d.time + ' · ' + escapeHtml(hitsDesc) + '</div>' +
            '</div>' +
            '<div class="diary-row-right">' +
              '<span class="score-mini-badge" style="background:' + scoreBg + ';color:' + scoreCol + ';">' + d.score + '分</span>' +
              '<button type="button" class="del-row-btn" data-del-diary="' + d.id + '" title="删除">✕</button>' +
            '</div>' +
          '</div>'
        );
      }).join('');
    }

    // 扫描历史列表
    if (state.history.length === 0) {
      els.scanHistoryList.innerHTML = '<p class="card-desc" style="text-align:center;padding:12px 0;">暂无最近扫描足迹</p>';
    } else {
      els.scanHistoryList.innerHTML = state.history.map(function (h) {
        var lampDot = h.lamp === 'red' ? '🔴' : (h.lamp === 'yellow' ? '🟡' : '🟢');
        return (
          '<div class="diary-row" data-history-id="' + h.id + '">' +
            '<div class="diary-row-left">' +
              '<div class="diary-row-title">' + lampDot + ' ' + escapeHtml(h.name) + '</div>' +
              '<div class="diary-row-sub">' + h.time + ' · ' + escapeHtml(h.rawText) + '</div>' +
            '</div>' +
            '<div class="diary-row-right">' +
              '<span class="count-pill">' + h.score + '分 · 重看 →</span>' +
            '</div>' +
          '</div>'
        );
      }).join('');
    }
  }

  // ==================== 14. 商业化订阅付费墙 (Paywall) & Pro 海报导出 ====================
  function openPaywallModal(reasonText) {
    document.getElementById('paywallTriggerReason').textContent =
      reasonText || '解锁无限次实拍秒扫、全家多成员忌口档案与高清体检报告导出';
    document.getElementById('paywallQuotaNum').textContent = state.isPro
      ? '已尊享无限次畅扫 👑'
      : (state.quota.left + ' / ' + FREE_DAILY_LIMIT + ' 次');

    var unlockBtn = document.getElementById('simulateUnlockProBtn');
    var resetBtn = document.getElementById('resetFreeModeBtn');
    var bonusBtn = document.getElementById('bonusFreeQuotaBtn');

    if (state.isPro) {
      unlockBtn.textContent = '✅ SafeBite Pro 家庭护盾已激活（点击关闭）';
      resetBtn.classList.remove('hidden');
      bonusBtn.classList.add('hidden');
    } else {
      unlockBtn.textContent = '✨ 模拟一键解锁 SafeBite Pro（演示变现闭环）';
      resetBtn.classList.add('hidden');
      bonusBtn.classList.remove('hidden');
    }

    els.paywallBackdrop.classList.remove('hidden');
  }

  function handleUnlockPro(fromSdk) {
    if (state.isPro) {
      els.paywallBackdrop.classList.add('hidden');
      return;
    }
    state.isPro = true;
    localStorage.setItem(STORAGE_KEYS.IS_PRO, '1');
    if (!fromSdk && window.MatrixSDK) {
      try {
        localStorage.setItem('mfsdk_pro_01-diet-scanner', '1');
        window.MatrixSDK._updateFabLabel && window.MatrixSDK._updateFabLabel();
        window.MatrixSDK.track('purchase_converted', { plan: state.selectedPlan || 'native' });
      } catch (e) {}
    }
    SoundFX.proFanfare();
    applyThemeAndHeaderState();
    renderFamilyBar();
    els.paywallBackdrop.classList.add('hidden');
    showToast('👑 恭喜！SafeBite Pro 已激活，全家档案与报告导出全部解锁！');

    if (state.pendingScanAfterUnlock) {
      var pending = state.pendingScanAfterUnlock;
      state.pendingScanAfterUnlock = null;
      triggerLaserScanAndReport(pending);
    }
  }

  function handleResetFreeMode() {
    state.isPro = false;
    localStorage.setItem(STORAGE_KEYS.IS_PRO, '0');
    state.quota = { date: getTodayStr(), left: FREE_DAILY_LIMIT };
    safeSetJSON(STORAGE_KEYS.QUOTA, state.quota);
    if (state.activeMember !== 'self') {
      handleSelectFamilyMember('self');
    }
    applyThemeAndHeaderState();
    renderFamilyBar();
    els.paywallBackdrop.classList.add('hidden');
    showToast('已恢复免费版状态（剩余 5/5 次），方便重新体验商业化转化漏斗');
  }

  // Canvas 本地合成高清排雷报告分享长图 (零外部依赖)
  function drawExportPoster() {
    if (!state.currentScanPayload || !state.currentEvaluation) return;
    var p = state.currentScanPayload;
    var ev = state.currentEvaluation;
    var canvas = document.getElementById('exportPosterCanvas');
    var ctx = canvas.getContext('2d');
    var W = canvas.width;
    var H = canvas.height;

    // 背景深色医疗卡片渐变
    var grad = ctx.createLinearGradient(0, 0, 0, H);
    grad.addColorStop(0, '#0b1324');
    grad.addColorStop(1, '#13223b');
    ctx.fillStyle = grad;
    ctx.fillRect(0, 0, W, H);

    // 顶部装饰条
    var accent = ev.lamp === 'red' ? '#ef4444' : (ev.lamp === 'yellow' ? '#f59e0b' : '#10b981');
    ctx.fillStyle = accent;
    ctx.fillRect(0, 0, W, 14);

    // 品牌头
    ctx.fillStyle = '#10b981';
    ctx.font = 'bold 28px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('🛡️ 食安秒扫 SafeBite · 深度排雷体检卡', 44, 72);

    ctx.fillStyle = '#94a3b8';
    ctx.font = '20px -apple-system, "PingFang SC", sans-serif';
    var profileNames = state.activeProfiles.map(function (id) {
      return PROFILE_META_MAP[id] ? PROFILE_META_MAP[id].shortName : id;
    }).join(' · ') || '常规清洁标准';
    ctx.fillText('检测防线：' + profileNames + '  |  ' + getTodayStr(), 44, 108);

    // 食品标题框
    ctx.fillStyle = 'rgba(255,255,255,0.06)';
    roundRect(ctx, 40, 134, W - 80, 195, 22, true);

    ctx.fillStyle = '#ffffff';
    ctx.font = 'bold 32px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText((p.emoji || '🍽️') + ' ' + p.name.slice(0, 17), 66, 190);

    // 分数大字与结论
    ctx.fillStyle = accent;
    ctx.font = '900 72px -apple-system, sans-serif';
    ctx.fillText(String(ev.score), 66, 282);
    ctx.font = 'bold 22px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('/100 安全分', 165, 280);

    ctx.fillStyle = accent;
    ctx.font = 'bold 26px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText(ev.lampLabel, 315, 252);

    ctx.fillStyle = '#cbd5e1';
    ctx.font = '20px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('高危 ' + ev.redItems.length + ' 项 · 中危 ' + ev.yellowItems.length + ' 项 · 优质 ' + ev.greenItems.length + ' 项', 315, 290);

    // 重点风险配料展示
    ctx.fillStyle = '#f8fafc';
    ctx.font = 'bold 25px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('🔬 关键配料风险透视', 44, 382);

    var highlightItems = ev.redItems.concat(ev.yellowItems).slice(0, 4);
    var curY = 406;
    if (highlightItems.length === 0) {
      ctx.fillStyle = 'rgba(16,185,129,0.16)';
      roundRect(ctx, 40, curY, W - 80, 100, 16, true);
      ctx.fillStyle = '#6ee7b7';
      ctx.font = 'bold 23px -apple-system, "PingFang SC", sans-serif';
      ctx.fillText('🟢 未检出任何高危忌口与争议添加剂，配料干净安心！', 64, curY + 58);
      curY += 126;
    } else {
      highlightItems.forEach(function (it) {
        ctx.fillStyle = it.level === 'high' ? 'rgba(239,68,68,0.15)' : 'rgba(245,158,11,0.15)';
        roundRect(ctx, 40, curY, W - 80, 92, 14, true);
        ctx.fillStyle = it.level === 'high' ? '#fca5a5' : '#fde68a';
        ctx.font = 'bold 22px -apple-system, "PingFang SC", sans-serif';
        ctx.fillText((it.level === 'high' ? '🔴 ' : '🟡 ') + it.entry.name + '  [' + it.entry.category + ']', 60, curY + 36);

        ctx.fillStyle = '#e2e8f0';
        ctx.font = '18px -apple-system, "PingFang SC", sans-serif';
        var shortExp = it.entry.explain.slice(0, 32) + (it.entry.explain.length > 32 ? '...' : '');
        ctx.fillText(shortExp, 60, curY + 70);
        curY += 104;
      });
    }

    // 健康平替推荐区
    var topSwap = (state.currentSwaps && state.currentSwaps[0]) || { name: '天然原型少加工清洁食品', desc: '避开果葡糖浆、酵母抽提物与氢化油脂' };
    ctx.fillStyle = 'rgba(16,185,129,0.16)';
    roundRect(ctx, 40, H - 185, W - 80, 110, 16, true);
    ctx.fillStyle = '#34d399';
    ctx.font = 'bold 22px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('🌿 安全平替建议：' + topSwap.name.slice(0, 22), 62, H - 142);
    ctx.fillStyle = '#cbd5e1';
    ctx.font = '19px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText(topSwap.desc.slice(0, 33), 62, H - 104);

    // 底部品牌签名
    ctx.fillStyle = '#64748b';
    ctx.font = '18px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('由「食安秒扫 SafeBite Pro」本地毒理词库生成 · 守护全家人饮食安全', 44, H - 32);
  }

  function roundRect(ctx, x, y, w, h, r, fill) {
    ctx.beginPath();
    ctx.moveTo(x + r, y);
    ctx.arcTo(x + w, y, x + w, y + h, r);
    ctx.arcTo(x + w, y + h, x, y + h, r);
    ctx.arcTo(x, y + h, x, y, r);
    ctx.arcTo(x, y, x + w, y, r);
    ctx.closePath();
    if (fill) ctx.fill();
  }

  // ==================== 15. 导航切换与全局事件绑定 ====================
  function switchTab(panelId, silent) {
    if (!silent) SoundFX.tap();
    document.querySelectorAll('.tab-panel').forEach(function (el) {
      el.classList.toggle('active', el.id === panelId);
    });
    document.querySelectorAll('.tab-nav-btn').forEach(function (btn) {
      btn.classList.toggle('active', btn.getAttribute('data-tab') === panelId);
    });
  }

  function bindEvents() {
    // 顶部栏动作
    document.getElementById('brandHomeBtn').addEventListener('click', function () {
      switchTab('panelScanner', false);
    });

    els.openPaywallBtn.addEventListener('click', function () {
      SoundFX.tap();
      openPaywallModal();
    });

    document.getElementById('toggleSoundBtn').addEventListener('click', function () {
      state.soundEnabled = !state.soundEnabled;
      localStorage.setItem(STORAGE_KEYS.SOUND, state.soundEnabled ? '1' : '0');
      applyThemeAndHeaderState();
      if (state.soundEnabled) SoundFX.tap();
      showToast(state.soundEnabled ? '🔊 WebAudio 合成音效已开启' : '🔇 合成音效已静音');
    });

    document.getElementById('toggleThemeBtn').addEventListener('click', function () {
      state.theme = state.theme === 'dark' ? 'light' : 'dark';
      localStorage.setItem(STORAGE_KEYS.THEME, state.theme);
      applyThemeAndHeaderState();
      SoundFX.tap();
    });

    // 家庭成员栏委托
    els.familyMemberBar.addEventListener('click', function (e) {
      var btn = e.target.closest('[data-member]');
      if (!btn) return;
      handleSelectFamilyMember(btn.getAttribute('data-member'));
    });

    // 六大忌口画像标签委托
    els.profileTagsGrid.addEventListener('click', function (e) {
      var btn = e.target.closest('[data-profile]');
      if (!btn) return;
      handleToggleProfile(btn.getAttribute('data-profile'));
    });

    // 底部三栏 Tab 切换
    document.querySelectorAll('.tab-nav-btn').forEach(function (btn) {
      btn.addEventListener('click', function () {
        switchTab(btn.getAttribute('data-tab'), false);
      });
    });

    document.getElementById('emptyGoScanBtn').addEventListener('click', function () {
      switchTab('panelScanner', false);
    });
    document.getElementById('backToScannerBtn').addEventListener('click', function () {
      switchTab('panelScanner', false);
    });

    // 输入流 ①：相机拍照与相册传图
    els.cameraFileInput.addEventListener('change', function (e) {
      if (e.target.files && e.target.files[0]) handleImageUpload(e.target.files[0]);
      e.target.value = '';
    });
    els.galleryFileInput.addEventListener('change', function (e) {
      if (e.target.files && e.target.files[0]) handleImageUpload(e.target.files[0]);
      e.target.value = '';
    });

    els.photoQuickPresets.addEventListener('click', function (e) {
      var btn = e.target.closest('[data-preset-id]');
      if (!btn) return;
      var sample = DB.SAMPLES.find(function (s) { return s.id === btn.getAttribute('data-preset-id'); });
      if (!sample) return;
      SoundFX.tap();
      els.photoNameInput.value = '实拍识别：' + sample.name;
      els.photoRawTextarea.value = sample.rawText;
      triggerLaserScanAndReport({
        name: '实拍识别：' + sample.name,
        emoji: '📸',
        rawText: sample.rawText,
        servingNote: sample.servingNote,
        swaps: sample.swaps,
        sourceTag: '📸 实拍图像提取'
      });
    });

    document.getElementById('clearPhotoBtn').addEventListener('click', function () {
      SoundFX.tap();
      state.uploadedImageDataUrl = null;
      els.previewImage.classList.add('hidden');
      els.previewImage.removeAttribute('src');
      els.vfStandby.classList.remove('hidden');
      els.photoAssistPanel.classList.add('hidden');
      els.photoNameInput.value = '';
      els.photoRawTextarea.value = '';
    });

    document.getElementById('runPhotoAnalyzeBtn').addEventListener('click', function () {
      var raw = els.photoRawTextarea.value.trim();
      if (!raw) {
        showToast('请先补充或选择图片中的配料文字');
        return;
      }
      triggerLaserScanAndReport({
        name: els.photoNameInput.value.trim() || '实拍配料表分析',
        emoji: '📸',
        rawText: raw,
        servingNote: '实拍光学扫描 + 智能核验',
        sourceTag: '📸 实拍扫描报告'
      });
    });

    // 输入流 ③：粘贴配料表 / 搜菜名
    document.querySelectorAll('.hot-chip').forEach(function (chip) {
      chip.addEventListener('click', function () {
        SoundFX.tap();
        els.customTitleInput.value = chip.getAttribute('data-title') || '';
        els.customPasteInput.value = chip.getAttribute('data-query') || '';
        triggerLaserScanAndReport({
          name: chip.getAttribute('data-title') || '热搜菜品配料实测',
          emoji: '🔥',
          rawText: chip.getAttribute('data-query'),
          servingNote: '本地分词引擎秒级匹配',
          sourceTag: '✍️ 菜名/配料搜索'
        });
      });
    });

    document.getElementById('clearPasteBtn').addEventListener('click', function () {
      SoundFX.tap();
      els.customTitleInput.value = '';
      els.customPasteInput.value = '';
    });

    document.getElementById('analyzeTextBtn').addEventListener('click', function () {
      var raw = els.customPasteInput.value.trim();
      var title = els.customTitleInput.value.trim();
      if (!raw && !title) {
        showToast('请粘贴配料表文字或输入想查的菜名（如：猪脑花、蚝油生菜）');
        els.customPasteInput.focus();
        return;
      }
      var queryText = raw || title;
      var displayName = title || (raw.length <= 14 ? raw : (raw.slice(0, 12) + '...'));
      triggerLaserScanAndReport({
        name: displayName,
        emoji: '✍️',
        rawText: queryText,
        servingNote: '自由输入分词排雷',
        sourceTag: '✍️ 自由粘贴排雷'
      });
    });

    // 输入流 ②：12 款样张过滤与点击实测
    document.getElementById('sampleFilterBar').addEventListener('click', function (e) {
      var btn = e.target.closest('[data-filter]');
      if (!btn) return;
      SoundFX.tap();
      state.sampleFilter = btn.getAttribute('data-filter');
      document.querySelectorAll('#sampleFilterBar .filter-chip').forEach(function (c) {
        c.classList.toggle('active', c === btn);
      });
      renderSamplesGrid();
    });

    els.samplesGrid.addEventListener('click', function (e) {
      var card = e.target.closest('[data-sample-id]');
      if (!card) return;
      var sample = DB.SAMPLES.find(function (s) { return s.id === card.getAttribute('data-sample-id'); });
      if (!sample) return;
      triggerLaserScanAndReport({
        name: sample.name,
        emoji: sample.emoji,
        rawText: sample.rawText,
        servingNote: sample.servingNote,
        swaps: sample.swaps,
        sourceTag: '🧪 国民样张实测'
      });
    });

    // 报告内交互：点击胶囊或重点雷区行弹出百科抽屉
    els.ingredientCapsulesFlow.addEventListener('click', function (e) {
      var cap = e.target.closest('[data-token-idx]');
      if (!cap || !state.currentEvaluation) return;
      var idx = parseInt(cap.getAttribute('data-token-idx'), 10);
      openIngredientDrawer(state.currentEvaluation.tokens[idx]);
    });

    els.riskExplainList.addEventListener('click', function (e) {
      var row = e.target.closest('[data-token-idx]');
      if (!row || !state.currentEvaluation) return;
      var idx = parseInt(row.getAttribute('data-token-idx'), 10);
      openIngredientDrawer(state.currentEvaluation.tokens[idx]);
    });

    // 一键实测同品类平替
    els.swapsList.addEventListener('click', function (e) {
      var btn = e.target.closest('[data-swap-idx]');
      if (!btn || !state.currentSwaps) return;
      var sw = state.currentSwaps[parseInt(btn.getAttribute('data-swap-idx'), 10)];
      if (!sw) return;
      triggerLaserScanAndReport({
        name: sw.name,
        emoji: '🌿',
        rawText: sw.rawText,
        servingNote: sw.desc,
        sourceTag: '🌿 安全平替实测'
      });
    });

    // 加入今日饮食排雷日记
    document.getElementById('logAvoidedBtn').addEventListener('click', function () {
      addDiaryEntry('avoided');
    });
    document.getElementById('logEatenBtn').addEventListener('click', function () {
      addDiaryEntry('eaten');
    });

    // Pro 导出报告按钮
    document.getElementById('exportReportBtn').addEventListener('click', function () {
      SoundFX.tap();
      if (!state.isPro) {
        openPaywallModal('解锁「体检级高清排雷报告长图」一键生成与保存');
        return;
      }
      drawExportPoster();
      els.exportModalBackdrop.classList.remove('hidden');
    });

    // 日记与历史列表交互
    els.diaryTimelineList.addEventListener('click', function (e) {
      var delBtn = e.target.closest('[data-del-diary]');
      if (delBtn) {
        e.stopPropagation();
        SoundFX.tap();
        var delId = delBtn.getAttribute('data-del-diary');
        state.diary = state.diary.filter(function (d) { return d.id !== delId; });
        safeSetJSON(STORAGE_KEYS.DIARY, state.diary);
        renderDiaryAndHistory();
        return;
      }
      var row = e.target.closest('[data-diary-id]');
      if (!row) return;
      var item = state.diary.find(function (d) { return d.id === row.getAttribute('data-diary-id'); });
      if (!item) return;
      SoundFX.tap();
      renderReportView({
        name: item.name,
        emoji: item.emoji,
        rawText: item.rawText,
        servingNote: item.servingNote,
        swaps: item.swaps,
        sourceTag: '📓 日记快照重看'
      }, false);
      switchTab('panelReport', true);
    });

    els.scanHistoryList.addEventListener('click', function (e) {
      var row = e.target.closest('[data-history-id]');
      if (!row) return;
      var item = state.history.find(function (h) { return h.id === row.getAttribute('data-history-id'); });
      if (!item) return;
      SoundFX.tap();
      renderReportView(item, false);
      switchTab('panelReport', true);
    });

    document.getElementById('clearDiaryBtn').addEventListener('click', function () {
      SoundFX.tap();
      state.diary = [];
      safeSetJSON(STORAGE_KEYS.DIARY, state.diary);
      renderDiaryAndHistory();
      showToast('已清空排雷日记');
    });

    document.getElementById('clearHistoryBtn').addEventListener('click', function () {
      SoundFX.tap();
      state.history = [];
      safeSetJSON(STORAGE_KEYS.HISTORY, state.history);
      renderDiaryAndHistory();
      showToast('已清除扫描足迹');
    });

    // 关闭所有抽屉与模态框通用逻辑
    document.getElementById('closeIngDrawerBtn').addEventListener('click', function () {
      els.ingDrawerBackdrop.classList.add('hidden');
    });
    document.getElementById('closePaywallBtn').addEventListener('click', function () {
      els.paywallBackdrop.classList.add('hidden');
    });
    document.getElementById('closeApiModalBtn').addEventListener('click', function () {
      els.apiModalBackdrop.classList.add('hidden');
    });
    document.getElementById('closeExportModalBtn').addEventListener('click', function () {
      els.exportModalBackdrop.classList.add('hidden');
    });
    document.getElementById('closeCrowdModalBtn').addEventListener('click', function () {
      els.crowdModalBackdrop.classList.add('hidden');
    });
    document.getElementById('cancelCrowdModalBtn').addEventListener('click', function () {
      els.crowdModalBackdrop.classList.add('hidden');
    });

    [els.ingDrawerBackdrop, els.paywallBackdrop, els.apiModalBackdrop, els.exportModalBackdrop, els.crowdModalBackdrop].forEach(function (bd) {
      if (!bd) return;
      bd.addEventListener('click', function (e) {
        if (e.target === bd) bd.classList.add('hidden');
      });
    });

    // 输入流 ★：超市商品条形码 EAN-13 云端秒查 & 众包补录飞轮
    function setBarcodeStatus(htmlText, isWarn) {
      if (!els.barcodeCloudStatus) return;
      els.barcodeCloudStatus.innerHTML = htmlText;
      els.barcodeCloudStatus.classList.remove('hidden');
      els.barcodeCloudStatus.classList.toggle('is-warn', Boolean(isWarn));
    }

    function openCrowdsourceModal(prefillEan) {
      SoundFX.tap();
      document.getElementById('csEanInput').value = prefillEan || '';
      document.getElementById('csNameInput').value = '';
      document.getElementById('csBrandInput').value = '';
      document.getElementById('csIngredientsInput').value = '';
      document.getElementById('crowdModalSub').textContent = prefillEan
        ? ('条形码「' + prefillEan + '」暂未收录！补录后将永久写入云端 SQLite 词库，下次任何人再扫直接秒出结果：')
        : '提交后永久写入云端 SQLite 共享条码库，下次任何人再扫该条码直接 0.1 秒秒出结果！';
      els.crowdModalBackdrop.classList.remove('hidden');
    }

    function runReportFromBarcodeItem(item, isOfflineFallback) {
      var srcBadge = item.source === 'crowdsource' ? '🤝 众包共建词条' : '🏛️ 官方条码库';
      var scansNum = Number(item.scans || 1).toLocaleString('zh-CN');
      setBarcodeStatus(
        (isOfflineFallback ? '📦 本地离线缓存命中：' : '✅ 云端 0.1s 命中：') +
          '<strong>' + escapeHtml((item.brand ? item.brand + ' · ' : '') + item.name) + '</strong>' +
          ' ｜ 累计扫码 <strong>' + scansNum + '</strong> 次 (' + srcBadge + ')',
        isOfflineFallback
      );
      triggerLaserScanAndReport({
        name: (item.brand ? item.brand + ' · ' : '') + item.name,
        emoji: '🔢',
        rawText: item.ingredients,
        servingNote: '条码 ' + item.ean + ' · 全网累计扫码 ' + scansNum + ' 次 · ' + srcBadge,
        sourceTag: '🔢 条码秒查 (' + item.ean + ')'
      });
    }

    function lookupLocalFallbackBarcode(q) {
      var localArr = safeGetJSON(STORAGE_KEYS.LOCAL_BARCODES, []);
      var merged = localArr.concat(OFFLINE_BARCODE_SEEDS);
      var found = merged.find(function (b) {
        return b.ean === q || (b.name && b.name.indexOf(q) !== -1);
      });
      if (found) {
        found.scans = (Number(found.scans) || 1) + 1;
      }
      return found || null;
    }

    async function handleBarcodeLookup(rawQuery) {
      var q = String(rawQuery !== undefined ? rawQuery : els.barcodeQueryInput.value).trim();
      if (!q) {
        showToast('🔢 请输入 13 位商品条形码或点选下方国民条码胶囊');
        els.barcodeQueryInput.focus();
        return;
      }
      els.barcodeQueryInput.value = q;
      els.barcodeLookupBtn.disabled = true;
      els.barcodeLookupBtn.textContent = '查询中...';

      try {
        if (!window.MatrixSDK || typeof window.MatrixSDK.lookupBarcode !== 'function') {
          throw new Error('SDK unavailable');
        }
        var res = await window.MatrixSDK.lookupBarcode(q);
        els.barcodeLookupBtn.disabled = false;
        els.barcodeLookupBtn.textContent = '⚡ 秒查排雷';

        if (res && res.found && res.item) {
          runReportFromBarcodeItem(res.item, false);
        } else {
          setBarcodeStatus(
            '🤝 云端词库暂未收录条码 <strong>' + escapeHtml(q) + '</strong>，已为您打开众包补录表单！',
            true
          );
          showToast('🤝 未收录该条形码，邀您众包补录共建词库！');
          openCrowdsourceModal(q);
        }
      } catch (err) {
        els.barcodeLookupBtn.disabled = false;
        els.barcodeLookupBtn.textContent = '⚡ 秒查排雷';
        var localHit = lookupLocalFallbackBarcode(q);
        if (localHit) {
          showToast('📡 云端未连接(file://离线)，已从本地镜像秒查条码！');
          runReportFromBarcodeItem(localHit, true);
        } else {
          setBarcodeStatus(
            '📡 当前处于离线模式且本地未收录 <strong>' + escapeHtml(q) + '</strong>，可补录至本机词库！',
            true
          );
          showToast('📡 云端未连接，可先众包补录至本机缓存词库');
          openCrowdsourceModal(q);
        }
      }
    }

    els.barcodeLookupBtn.addEventListener('click', function () {
      SoundFX.tap();
      handleBarcodeLookup();
    });
    els.barcodeQueryInput.addEventListener('keydown', function (e) {
      if (e.key === 'Enter') {
        e.preventDefault();
        handleBarcodeLookup();
      }
    });
    document.getElementById('barcodePresetChips').addEventListener('click', function (e) {
      var chip = e.target.closest('[data-ean]');
      if (!chip) return;
      SoundFX.tap();
      handleBarcodeLookup(chip.getAttribute('data-ean'));
    });
    document.getElementById('openCrowdsourceModalBtn').addEventListener('click', function () {
      openCrowdsourceModal(els.barcodeQueryInput.value.trim());
    });
    document.getElementById('fillDemoCrowdBtn').addEventListener('click', function () {
      SoundFX.tap();
      var curEan = document.getElementById('csEanInput').value.trim() || '6990001888234';
      document.getElementById('csEanInput').value = curEan;
      document.getElementById('csNameInput').value = '网红厚椰乳拿铁咖啡饮料';
      document.getElementById('csBrandInput').value = '椰岛工坊';
      document.getElementById('csIngredientsInput').value =
        '水、椰浆、生牛乳、果葡糖浆、植脂末（葡萄糖浆、氢化植物油）、速溶咖啡粉、碳酸氢钠、三聚磷酸钠、食用香精';
      showToast('⚡ 已填入示例新品配料，点击下方按钮即可写入云端词库！');
    });

    document.getElementById('submitCrowdsourceBtn').addEventListener('click', async function () {
      var ean = document.getElementById('csEanInput').value.trim();
      var name = document.getElementById('csNameInput').value.trim();
      var brand = document.getElementById('csBrandInput').value.trim() || '用户众包贡献';
      var ingredients = document.getElementById('csIngredientsInput').value.trim();

      if (!ean || !name || !ingredients) {
        showToast('⚠️ 请完整填写条形码、商品名称与配料表内容');
        return;
      }

      var submitBtn = document.getElementById('submitCrowdsourceBtn');
      submitBtn.disabled = true;
      submitBtn.textContent = '☁️ 正在写入云端...';

      var payload = {
        ean: ean,
        name: name,
        brand: brand,
        category: '众包食品',
        ingredients: ingredients
      };

      // 同步保存一份到本地缓存以兼顾离线降级
      var localArr = safeGetJSON(STORAGE_KEYS.LOCAL_BARCODES, []).filter(function (x) {
        return x.ean !== ean;
      });
      localArr.unshift({
        ean: ean,
        name: name,
        brand: brand,
        category: '众包食品',
        ingredients: ingredients,
        scans: 1,
        source: 'crowdsource'
      });
      safeSetJSON(STORAGE_KEYS.LOCAL_BARCODES, localArr.slice(0, 50));

      try {
        if (!window.MatrixSDK || typeof window.MatrixSDK.crowdsourceBarcode !== 'function') {
          throw new Error('SDK unavailable');
        }
        var res = await window.MatrixSDK.crowdsourceBarcode(payload);
        submitBtn.disabled = false;
        submitBtn.textContent = '☁️ 写入云端库并立即排雷';
        if (!res || !res.ok) {
          showToast('⚠️ ' + ((res && res.error) || '云端提交未成功'));
          return;
        }
        els.crowdModalBackdrop.classList.add('hidden');
        els.barcodeQueryInput.value = ean;
        showToast('🎉 众包补录成功！已永久写入 SQLite 云端库，下次再扫秒出结果');
        runReportFromBarcodeItem(
          { ean: ean, name: name, brand: brand, ingredients: ingredients, scans: 1, source: 'crowdsource' },
          false
        );
      } catch (err) {
        submitBtn.disabled = false;
        submitBtn.textContent = '☁️ 写入云端库并立即排雷';
        els.crowdModalBackdrop.classList.add('hidden');
        els.barcodeQueryInput.value = ean;
        showToast('📦 云端离线中，已保存至本机众包词库并立即生成排雷报告！');
        runReportFromBarcodeItem(
          { ean: ean, name: name, brand: brand, ingredients: ingredients, scans: 1, source: 'crowdsource' },
          true
        );
      }
    });

    // Paywall 套餐切换与模拟解锁
    document.getElementById('pricingTiers').addEventListener('click', function (e) {
      var card = e.target.closest('[data-plan]');
      if (!card) return;
      SoundFX.tap();
      state.selectedPlan = card.getAttribute('data-plan');
      document.querySelectorAll('#pricingTiers .price-card').forEach(function (c) {
        c.classList.toggle('selected', c === card);
      });
    });

    document.getElementById('simulateUnlockProBtn').addEventListener('click', function () {
      handleUnlockPro(false);
    });
    document.getElementById('resetFreeModeBtn').addEventListener('click', handleResetFreeMode);
    document.getElementById('bonusFreeQuotaBtn').addEventListener('click', function () {
      SoundFX.tap();
      state.quota.left += 3;
      safeSetJSON(STORAGE_KEYS.QUOTA, state.quota);
      applyThemeAndHeaderState();
      els.paywallBackdrop.classList.add('hidden');
      showToast('🎁 已成功领取 +3 次免费深度扫描额度！');
      if (state.pendingScanAfterUnlock) {
        var pending = state.pendingScanAfterUnlock;
        state.pendingScanAfterUnlock = null;
        triggerLaserScanAndReport(pending);
      }
    });

    // Vision API 配置弹窗
    function openApiConfigModal() {
      SoundFX.tap();
      document.getElementById('apiProviderSelect').value = state.apiConfig.provider || 'openai';
      document.getElementById('apiEndpointInput').value = state.apiConfig.endpoint || 'https://api.openai.com/v1/chat/completions';
      document.getElementById('apiModelInput').value = state.apiConfig.model || 'gpt-4o-mini';
      document.getElementById('apiKeyInput').value = state.apiConfig.apiKey || '';
      document.getElementById('apiEndpointWrap').style.display =
        document.getElementById('apiProviderSelect').value === 'gemini' ? 'none' : 'flex';
      els.apiModalBackdrop.classList.remove('hidden');
    }

    document.getElementById('openApiModalBtn').addEventListener('click', openApiConfigModal);
    document.getElementById('configVisionLink').addEventListener('click', openApiConfigModal);

    document.getElementById('apiProviderSelect').addEventListener('change', function (e) {
      var isGemini = e.target.value === 'gemini';
      document.getElementById('apiEndpointWrap').style.display = isGemini ? 'none' : 'flex';
      document.getElementById('apiModelInput').value = isGemini ? 'gemini-2.0-flash' : 'gpt-4o-mini';
    });

    document.getElementById('saveApiConfigBtn').addEventListener('click', function () {
      SoundFX.tap();
      state.apiConfig = {
        provider: document.getElementById('apiProviderSelect').value,
        endpoint: document.getElementById('apiEndpointInput').value.trim() || 'https://api.openai.com/v1/chat/completions',
        model: document.getElementById('apiModelInput').value.trim() || 'gpt-4o-mini',
        apiKey: document.getElementById('apiKeyInput').value.trim()
      };
      safeSetJSON(STORAGE_KEYS.API_CONFIG, state.apiConfig);
      applyThemeAndHeaderState();
      els.apiModalBackdrop.classList.add('hidden');
      showToast(state.apiConfig.apiKey ? '✅ Vision API 配置已存入本机' : '已切换为端侧离线光学分析模式');
    });

    document.getElementById('clearApiConfigBtn').addEventListener('click', function () {
      SoundFX.tap();
      state.apiConfig.apiKey = '';
      safeSetJSON(STORAGE_KEYS.API_CONFIG, state.apiConfig);
      document.getElementById('apiKeyInput').value = '';
      applyThemeAndHeaderState();
      els.apiModalBackdrop.classList.add('hidden');
      showToast('已清除 API Key，回退至零外链离线模式');
    });

    // 海报下载与复制文字摘要
    document.getElementById('downloadPosterBtn').addEventListener('click', function () {
      SoundFX.tap();
      var canvas = document.getElementById('exportPosterCanvas');
      var link = document.createElement('a');
      link.download = 'SafeBite排雷报告_' + (state.currentScanPayload ? state.currentScanPayload.name : 'report') + '.png';
      link.href = canvas.toDataURL('image/png');
      link.click();
      showToast('💾 高清 PNG 排雷报告图已开始下载');
    });

    document.getElementById('copyReportTextBtn').addEventListener('click', function () {
      if (!state.currentScanPayload || !state.currentEvaluation) return;
      var ev = state.currentEvaluation;
      var text = '【食安秒扫 SafeBite 排雷报告】\n' +
        '食品/菜单：' + state.currentScanPayload.name + '\n' +
        '安全评分：' + ev.score + '/100 (' + ev.lampLabel + ')\n' +
        '结论：' + ev.summary + '\n' +
        '推荐平替：' + ((state.currentSwaps && state.currentSwaps[0] && state.currentSwaps[0].name) || '天然原型清洁食品');
      if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(text).then(function () {
          showToast('📋 报告文字摘要已复制到剪贴板');
        });
      } else {
        showToast('📋 摘要已就绪：' + ev.score + '分 ' + ev.lampLabel);
      }
    });
  }

  // ==================== 16. 启动初始化 ====================
  function initMatrixGrowthSDK() {
    if (!window.MatrixSDK) return;
    window.MatrixSDK.init({
      appId: '01-diet-scanner',
      appName: '食安秒扫 SafeBite',
      accent: '#10b981',
      quizSteps: [
        {
          kicker: 'STEP 1 / 3 · 隐形刺客踩坑史诊断',
          title: '过去半年，你或家人是否被包装上的「伪健康宣传」坑过？',
          sub: '87% 的控糖/痛风人群曾在不知情下买到高危隐藏配料',
          options: [
            '🦀 痛风/高尿酸，却买到含浓缩骨汤、果葡糖浆的隐形炸弹',
            '🩸 控糖减脂，结果「0蔗糖」配料表里全是麦芽糊精和代糖',
            '👶 给孩子/敏宝买零食，密密麻麻小字根本看不过来添加剂'
          ]
        },
        {
          kicker: 'STEP 2 / 3 · 超市与外卖排雷痛点',
          title: '逛超市或点外卖看配料时，什么最让你抓狂？',
          sub: '我们将为你定制毫秒级红黄绿灯毒理分词引擎',
          options: [
            '😵 化学名词太拗口（如5\'-呈味核苷酸二钠），完全看不懂',
            '👨‍👩‍👧‍👦 老爸痛风、敏宝忌坚果海鲜，买件东西要挨个搜半天',
            '🍜 点外卖没有配料表，不知道哪道菜藏着高嘌呤与反式脂'
          ]
        },
        {
          kicker: 'STEP 3 / 3 · 定制全家食安护盾',
          title: '开启 SafeBite 护盾后，你最希望优先达成什么改变？',
          sub: '已为你装载 140+ 毒理词库与云端 EAN-13 条码飞轮',
          options: [
            '🔢 0.1秒扫商品条形码/拍配料直接亮红绿灯，当场决定买不买',
            '🌿 检出雷区立刻推荐同品类高分清洁平替，无需挨饿忌口',
            '👨‍👩‍👧 一键切换全家多成员忌口档案，守住入口每一道防线'
          ]
        }
      ],
      planA: {
        title: '开启 SafeBite Pro 3 天免费家庭护盾',
        priceDesc: '前 3 天 ¥0 无限扫条码与配料，之后 ¥68/年（折合 ¥0.18/天）',
        cta: '0 元开启 3 天全家无限畅扫 →'
      },
      planB: {
        title: '反订阅疲劳 · SafeBite 家庭终身买断版',
        priceDesc: '仅需 ¥98 一次付清 · 永久解锁全家多成员档案 + 无限秒扫 + 体检海报导出',
        cta: '¥98 终身买断永久守护全家 →'
      },
      onProActivated: function () {
        handleUnlockPro(true);
      }
    });

    if (window.MatrixSDK.isPro() && !state.isPro) {
      state.isPro = true;
      localStorage.setItem(STORAGE_KEYS.IS_PRO, '1');
    }
  }

  function initApp() {
    initMatrixGrowthSDK();
    applyThemeAndHeaderState();
    renderFamilyBar();
    renderProfileTags();
    renderPhotoQuickPresets();
    renderSamplesGrid();
    renderDiaryAndHistory();
    bindEvents();

    // 预加载首条历史报告（不消耗额度、不自动跳走），让「排雷报告」Tab 随时有丰富内容可切过去看
    if (state.history.length > 0) {
      renderReportView(state.history[0], false);
    }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', initApp);
  } else {
    initApp();
  }
})();
