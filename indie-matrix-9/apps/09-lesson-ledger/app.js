/* ==========================================================================
   消课印章本 PunchPass — Core Application Logic (Zero External Dependencies)
   LocalStorage Prefix: im9_09_
   ========================================================================== */
(function () {
  'use strict';

  var STORAGE_KEYS = {
    STUDIO: 'im9_09_studio',
    STUDENTS: 'im9_09_students'
  };

  var ahaTrackedSession = false;

  /* ------------------------------------------------------------------------
     1. 多行业预设模板配置
     ------------------------------------------------------------------------ */
  var INDUSTRY_TEMPLATES = [
    {
      id: 'guitar',
      icon: '弦',
      label: '指弹木吉他私教',
      shortLabel: '指弹吉他',
      defaultStudio: '木光原声指弹工作室',
      defaultCoach: '林老师',
      defaultCourse: '指弹木吉他 12节标准包',
      defaultSeal: '木光指弹消课存证',
      quickTags: [
        'G调扫弦切音练习 BPM 76',
        '复习C大调音阶指型爬格子',
        '《晴天》前奏击勾弦慢练衔接',
        '右手分解和弦拇指根音稳定度',
        '大横按F和弦发力角度每日5分钟',
        '提前24小时请假顺延备案'
      ]
    },
    {
      id: 'fitness',
      icon: '练',
      label: '1对1减脂体态私教',
      shortLabel: '减脂私教',
      defaultStudio: '青松体态运动私教馆',
      defaultCoach: '陈教练',
      defaultCourse: '1对1减脂塑形 24节私教包',
      defaultSeal: '青松私教消课核销',
      quickTags: [
        '深蹲核心收紧组 4×12 标准离心',
        '臀桥激活+弹力带螃蟹步 3组',
        '高位下拉沉肩背部发力感强化',
        '圆肩驼背胸小肌拉伸+呼吸重建',
        '本周控糖高蛋白饮食拍照打卡',
        '生理期/出差提前请假顺延'
      ]
    },
    {
      id: 'tennis',
      icon: '网',
      label: '网球进阶陪练',
      shortLabel: '网球陪练',
      defaultStudio: '绿茵ACE网球私教营',
      defaultCoach: '周教练',
      defaultCourse: '成人网球底线进阶 15节包',
      defaultSeal: '绿茵网球课时存证',
      quickTags: [
        '正手引拍转体击球点靠前多球练习',
        '双反随挥完整度底线对拉 50拍',
        '一发抛球高度稳定性定框训练',
        '分腿垫步启动+侧身回位步伐节奏',
        '网前大陆式握拍截击手腕固定',
        '雨天场地顺延不扣课时'
      ]
    },
    {
      id: 'piano',
      icon: '琴',
      label: '少儿钢琴上门课',
      shortLabel: '少儿钢琴',
      defaultStudio: '悦音少儿钢琴工作室',
      defaultCoach: '苏老师',
      defaultCourse: '少儿钢琴启蒙 20节上门课',
      defaultSeal: '悦音钢琴家长签认',
      quickTags: [
        '复习C大调音阶双手同向慢练',
        '《拜厄》第48条分手唱谱打拍子',
        '落滚手型手腕自然呼吸不折指',
        '《哈农》第1-3条节拍器 66 BPM',
        '每日视奏识谱5小节家长陪练签字',
        '孩子感冒提前请假顺延'
      ]
    }
  ];

  /* ------------------------------------------------------------------------
     2. 工具函数：精确课时浮点运算、日期格式化、防伪流水号
     ------------------------------------------------------------------------ */
  function roundHalf(val) {
    var n = Number(val);
    if (!Number.isFinite(n)) return 0;
    return Math.round(n * 100) / 100;
  }

  function fmtLesson(val) {
    var r = roundHalf(val);
    return Number.isInteger(r) ? r.toFixed(1) : String(r);
  }

  function fmtMoney(val) {
    var n = Math.round(Number(val) || 0);
    return '¥' + n.toLocaleString('zh-CN');
  }

  function pad2(n) {
    return n < 10 ? '0' + n : String(n);
  }

  function formatDateTime(dateObj) {
    var d = dateObj instanceof Date ? dateObj : new Date(dateObj);
    return (
      d.getFullYear() +
      '-' +
      pad2(d.getMonth() + 1) +
      '-' +
      pad2(d.getDate()) +
      ' ' +
      pad2(d.getHours()) +
      ':' +
      pad2(d.getMinutes())
    );
  }

  function formatDateOnly(dateObj) {
    var d = dateObj instanceof Date ? dateObj : new Date(dateObj);
    return d.getFullYear() + '-' + pad2(d.getMonth() + 1) + '-' + pad2(d.getDate());
  }

  function formatSealDate(dateObj) {
    var d = dateObj instanceof Date ? dateObj : new Date(dateObj);
    return d.getFullYear() + '.' + pad2(d.getMonth() + 1) + '.' + pad2(d.getDate());
  }

  function addMonthsToDateStr(months) {
    var d = new Date();
    d.setMonth(d.getMonth() + months);
    return formatDateOnly(d);
  }

  function generateSerialNo(dateObj) {
    var d = dateObj instanceof Date ? dateObj : new Date();
    var datePart = d.getFullYear() + pad2(d.getMonth() + 1) + pad2(d.getDate());
    var randPart = Math.floor(1000 + Math.random() * 9000);
    return 'PP-' + datePart + '-' + randPart;
  }

  function escapeHtml(str) {
    return String(str || '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  /* ------------------------------------------------------------------------
     3. WebAudio 物理木桌印章声（24ms 短混响 + ±4% 微抖动 + 钢笔轻触）
     ------------------------------------------------------------------------ */
  var audioCtx = null;
  var deskReverb = null;
  var deskWet = null;

  function pitchJitter() {
    return 0.96 + Math.random() * 0.08;
  }

  function ensureAudioCtx() {
    if (!state.studio || !state.studio.soundEnabled) return null;
    var AudioCtx = window.AudioContext || window.webkitAudioContext;
    if (!AudioCtx) return null;
    if (!audioCtx) {
      audioCtx = new AudioCtx();
      try {
        var irLen = Math.max(64, Math.min(420, Math.floor(audioCtx.sampleRate * 0.024)));
        var ir = audioCtx.createBuffer(1, irLen, audioCtx.sampleRate);
        var ch = ir.getChannelData(0);
        for (var i = 0; i < irLen; i++) {
          ch[i] = (Math.random() * 2 - 1) * Math.exp(-i / (irLen * 0.26)) * 0.55;
        }
        deskReverb = audioCtx.createConvolver();
        deskReverb.buffer = ir;
        deskWet = audioCtx.createGain();
        deskWet.gain.value = 0.09;
        deskReverb.connect(deskWet);
        deskWet.connect(audioCtx.destination);
      } catch (_) {
        deskReverb = null;
      }
    }
    if (audioCtx.state === 'suspended') {
      audioCtx.resume().catch(function () {});
    }
    return audioCtx;
  }

  function routeDesk(node) {
    var ctx = ensureAudioCtx();
    if (!ctx) return;
    node.connect(ctx.destination);
    if (deskReverb) node.connect(deskReverb);
  }

  function playNibTouchSound() {
    var ctx = ensureAudioCtx();
    if (!ctx) return;
    var now = ctx.currentTime;
    var len = Math.max(32, Math.floor(ctx.sampleRate * 0.003));
    var buf = ctx.createBuffer(1, len, ctx.sampleRate);
    var d = buf.getChannelData(0);
    for (var i = 0; i < len; i++) {
      d[i] = (Math.random() * 2 - 1) * (1 - i / len);
    }
    var src = ctx.createBufferSource();
    src.buffer = buf;
    var hp = ctx.createBiquadFilter();
    hp.type = 'highpass';
    hp.frequency.setValueAtTime(2200 * pitchJitter(), now);
    var g = ctx.createGain();
    g.gain.setValueAtTime(0.032, now);
    g.gain.exponentialRampToValueAtTime(0.0005, now + 0.004);
    src.connect(hp);
    hp.connect(g);
    routeDesk(g);
    src.start(now);
  }

  function playStampSound() {
    var ctx = ensureAudioCtx();
    if (navigator.vibrate) {
      try {
        navigator.vibrate([38, 22, 16]);
      } catch (_) {}
    }
    if (!ctx) return;

    var now = ctx.currentTime;
    var jit = pitchJitter();

    // 1) 低频木案共振 (Sub Thud)
    var subOsc = ctx.createOscillator();
    var subGain = ctx.createGain();
    subOsc.type = 'sine';
    subOsc.frequency.setValueAtTime(145 * jit, now);
    subOsc.frequency.exponentialRampToValueAtTime(36 * jit, now + 0.19);
    subGain.gain.setValueAtTime(0.001, now);
    subGain.gain.linearRampToValueAtTime(0.82, now + 0.005);
    subGain.gain.exponentialRampToValueAtTime(0.001, now + 0.22);
    subOsc.connect(subGain);
    routeDesk(subGain);
    subOsc.start(now);
    subOsc.stop(now + 0.23);

    // 2) 黄杨木印章体共鸣
    var woodOsc = ctx.createOscillator();
    var woodGain = ctx.createGain();
    woodOsc.type = 'triangle';
    woodOsc.frequency.setValueAtTime(275 * jit, now);
    woodOsc.frequency.exponentialRampToValueAtTime(92 * jit, now + 0.085);
    woodGain.gain.setValueAtTime(0.42, now);
    woodGain.gain.exponentialRampToValueAtTime(0.001, now + 0.095);
    woodOsc.connect(woodGain);
    routeDesk(woodGain);
    woodOsc.start(now);
    woodOsc.stop(now + 0.1);

    // 3) 朱砂印泥落棉纸瞬态
    var bufferSize = Math.floor(ctx.sampleRate * 0.068);
    var noiseBuffer = ctx.createBuffer(1, bufferSize, ctx.sampleRate);
    var output = noiseBuffer.getChannelData(0);
    for (var i = 0; i < bufferSize; i++) {
      output[i] = (Math.random() * 2 - 1) * Math.exp(-i / (bufferSize * 0.26));
    }
    var whiteNoise = ctx.createBufferSource();
    whiteNoise.buffer = noiseBuffer;

    var bandpass = ctx.createBiquadFilter();
    bandpass.type = 'bandpass';
    bandpass.frequency.setValueAtTime(1080 * jit, now);
    bandpass.Q.setValueAtTime(1.3, now);

    var slapGain = ctx.createGain();
    slapGain.gain.setValueAtTime(0.5, now);
    slapGain.gain.exponentialRampToValueAtTime(0.01, now + 0.065);

    whiteNoise.connect(bandpass);
    bandpass.connect(slapGain);
    routeDesk(slapGain);
    whiteNoise.start(now);
  }

  function playCrispChime() {
    var ctx = ensureAudioCtx();
    if (!ctx) return;
    var now = ctx.currentTime;
    var jit = pitchJitter();
    var freqs = [587.33, 880.0, 1174.66];

    freqs.forEach(function (f, idx) {
      var start = now + idx * 0.055;
      var osc = ctx.createOscillator();
      var gain = ctx.createGain();
      osc.type = 'triangle';
      osc.frequency.setValueAtTime(f * jit, start);
      gain.gain.setValueAtTime(0.001, start);
      gain.gain.linearRampToValueAtTime(0.18 - idx * 0.03, start + 0.012);
      gain.gain.exponentialRampToValueAtTime(0.001, start + 0.28);
      osc.connect(gain);
      routeDesk(gain);
      osc.start(start);
      osc.stop(start + 0.3);
    });
  }

  function playPaperClearSound() {
    var ctx = ensureAudioCtx();
    if (!ctx) return;
    var now = ctx.currentTime;
    var len = Math.floor(ctx.sampleRate * 0.09);
    var buf = ctx.createBuffer(1, len, ctx.sampleRate);
    var data = buf.getChannelData(0);
    for (var i = 0; i < len; i++) {
      data[i] = (Math.random() * 2 - 1) * Math.sin((i / len) * Math.PI);
    }
    var src = ctx.createBufferSource();
    src.buffer = buf;
    var filter = ctx.createBiquadFilter();
    filter.type = 'highpass';
    filter.frequency.setValueAtTime(1400 * pitchJitter(), now);
    var gain = ctx.createGain();
    gain.gain.setValueAtTime(0.12, now);
    gain.gain.exponentialRampToValueAtTime(0.001, now + 0.09);
    src.connect(filter);
    filter.connect(gain);
    routeDesk(gain);
    src.start(now);
  }

  /* ------------------------------------------------------------------------
     4. 离线程序化手写签名生成器（用于开箱即用预置真实手写签字记录）
     ------------------------------------------------------------------------ */
  var PRESET_SIGNATURE_PATHS = {
    zhixia: [
      // “知”行书连笔
      [[0.14, 0.36], [0.22, 0.28], [0.18, 0.52], [0.28, 0.48], [0.22, 0.76]],
      [[0.13, 0.56], [0.30, 0.50], [0.34, 0.42], [0.42, 0.44], [0.40, 0.68], [0.33, 0.66], [0.35, 0.45]],
      // “夏”行草连笔长掠笔
      [[0.52, 0.28], [0.76, 0.24], [0.63, 0.34], [0.56, 0.54], [0.73, 0.48], [0.68, 0.66], [0.53, 0.78], [0.86, 0.79]]
    ],
    chenmo: [
      // “陈”
      [[0.15, 0.28], [0.24, 0.25], [0.19, 0.42], [0.25, 0.52], [0.18, 0.60], [0.17, 0.29], [0.17, 0.80]],
      [[0.29, 0.36], [0.44, 0.31], [0.34, 0.52], [0.45, 0.50], [0.38, 0.26], [0.38, 0.78], [0.30, 0.68], [0.46, 0.66]],
      // “默”
      [[0.55, 0.32], [0.68, 0.30], [0.67, 0.54], [0.56, 0.55], [0.62, 0.32], [0.62, 0.74], [0.74, 0.42], [0.86, 0.76]]
    ],
    zhoumom: [
      // “周母”连签
      [[0.12, 0.28], [0.12, 0.78], [0.14, 0.27], [0.36, 0.25], [0.35, 0.76], [0.29, 0.70]],
      [[0.18, 0.44], [0.30, 0.42], [0.24, 0.35], [0.24, 0.58], [0.19, 0.62], [0.30, 0.60]],
      [[0.50, 0.30], [0.47, 0.64], [0.74, 0.62], [0.70, 0.26], [0.52, 0.28]],
      [[0.44, 0.48], [0.84, 0.45]]
    ],
    jiashu: [
      // “嘉树”潇洒连笔
      [[0.14, 0.32], [0.32, 0.27], [0.23, 0.22], [0.23, 0.44], [0.15, 0.48], [0.34, 0.46], [0.20, 0.66], [0.35, 0.74]],
      [[0.48, 0.44], [0.64, 0.38], [0.56, 0.24], [0.56, 0.80], [0.49, 0.66], [0.66, 0.52], [0.78, 0.32], [0.78, 0.80], [0.87, 0.74]]
    ],
    wanqing: [
      // “晚晴”秀丽行楷
      [[0.13, 0.34], [0.13, 0.70], [0.22, 0.68], [0.21, 0.35], [0.14, 0.52]],
      [[0.28, 0.28], [0.42, 0.26], [0.34, 0.46], [0.44, 0.45], [0.32, 0.74], [0.47, 0.75]],
      [[0.56, 0.35], [0.56, 0.70], [0.64, 0.68], [0.63, 0.35]],
      [[0.69, 0.30], [0.85, 0.27], [0.77, 0.22], [0.77, 0.46], [0.68, 0.48], [0.87, 0.46], [0.72, 0.56], [0.72, 0.80], [0.84, 0.55], [0.84, 0.80]]
    ]
  };

  function buildPresetSignatureDataUrl(styleKey, seedOffset) {
    var c = document.createElement('canvas');
    var w = 240;
    var h = 96;
    c.width = w;
    c.height = h;
    var ctx = c.getContext('2d');
    var strokes = PRESET_SIGNATURE_PATHS[styleKey] || PRESET_SIGNATURE_PATHS.zhixia;
    var jitter = ((seedOffset || 0) % 5) * 0.8 - 1.5;

    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    ctx.strokeStyle = '#14213d';

    strokes.forEach(function (pts, sIdx) {
      if (pts.length < 2) return;
      var mapped = pts.map(function (p, i) {
        var ox = Math.sin((seedOffset + 1) * 3.1 + sIdx * 1.7 + i) * 2.2 + jitter;
        var oy = Math.cos((seedOffset + 2) * 2.3 + sIdx + i * 1.3) * 1.8;
        return { x: p[0] * w + ox, y: p[1] * h + oy };
      });

      for (var i = 0; i < mapped.length - 1; i++) {
        var p0 = mapped[i];
        var p1 = mapped[i + 1];
        var midX = (p0.x + p1.x) / 2;
        var midY = (p0.y + p1.y) / 2;
        ctx.beginPath();
        // 模拟起笔重、行笔轻、收笔顿的真实钢笔/手指笔锋
        ctx.lineWidth = 3.2 - (i % 3) * 0.55;
        if (i === 0) {
          ctx.moveTo(p0.x, p0.y);
          ctx.lineTo(midX, midY);
        } else {
          var prevMidX = (mapped[i - 1].x + p0.x) / 2;
          var prevMidY = (mapped[i - 1].y + p0.y) / 2;
          ctx.moveTo(prevMidX, prevMidY);
          ctx.quadraticCurveTo(p0.x, p0.y, midX, midY);
        }
        ctx.stroke();

        if (i === mapped.length - 2) {
          ctx.beginPath();
          ctx.lineWidth = 2.1;
          ctx.moveTo(midX, midY);
          ctx.lineTo(p1.x, p1.y);
          ctx.stroke();
        }
      }
    });

    return c.toDataURL('image/png');
  }

  /* ------------------------------------------------------------------------
     5. 开箱即用：5 位典型真实状态预置学员台账生成
     ------------------------------------------------------------------------ */
  function createRelativeRecord(daysAgo, hour, minute, deduct, unitPrice, note, sigKey, seed) {
    var d = new Date();
    d.setDate(d.getDate() - daysAgo);
    d.setHours(hour, minute, 0, 0);
    return {
      id: 'rec_seed_' + sigKey + '_' + seed + '_' + Math.random().toString(36).slice(2, 6),
      timestamp: formatDateTime(d),
      isoTime: d.getTime(),
      deduct: deduct,
      revenueConfirmed: deduct > 0 ? Math.round(deduct * unitPrice) : 0,
      note: note,
      signatureDataUrl: buildPresetSignatureDataUrl(sigKey, seed),
      serialNo:
        'PP-' +
        d.getFullYear() +
        pad2(d.getMonth() + 1) +
        pad2(d.getDate()) +
        '-' +
        (3100 + seed * 137)
    };
  }

  function createSeedStudents() {
    // 1. 林知夏：20节已消18节，仅剩 2.0 节（急需续费预警！）
    var zhixiaNotes = [
      '《押尾·风之诗》B段人工泛音点弦颗粒度精修，下周合全曲',
      'G调扫弦切音练习 BPM 76，右手小鱼际止音干净度提升明显',
      '指弹AM技巧（拍弦+扫弦同时发声）慢速拆解 60 BPM',
      'C调与G调常用挂留和弦色彩转换（Dsus4 / Cadd9）',
      '《晴天》前奏击勾弦衔接与强弱层次控制',
      '大横按Bm/F和弦手腕角度微调，消除了三弦闷音',
      '节拍器 84 BPM 十六分音符右手交替拨弦稳定性训练'
    ];
    var zhixiaRecords = [];
    // 前 2 节在本月内，其余往前排，总计 18 节（含2次连上2节 + 14次单节 = 16条记录共18节）
    for (var i = 0; i < 16; i++) {
      var deductVal = i === 4 || i === 11 ? 2.0 : 1.0;
      var daysBack = i === 0 ? 0 : i === 1 ? 4 : 8 + i * 6;
      zhixiaRecords.push(
        createRelativeRecord(
          daysBack,
          16,
          30,
          deductVal,
          300,
          zhixiaNotes[i % zhixiaNotes.length],
          'zhixia',
          i + 1
        )
      );
    }

    // 2. 陈默：12节已消 6.5 节，剩余 5.5 节（正常在读，含 1.5节加长课 & 请假顺延记录）
    var chenmoRecords = [
      createRelativeRecord(2, 20, 0, 1.5, 280, '《平凡之路》弹唱伴奏型合练 + 副歌扫弦推进（90分钟加长课）', 'chenmo', 1),
      createRelativeRecord(6, 20, 0, 0, 280, '公司临时加班提前24h请假，顺延一次不扣课时', 'chenmo', 2),
      createRelativeRecord(11, 20, 0, 1.0, 280, '右手53231323分解节奏型提速至 BPM 78', 'chenmo', 3),
      createRelativeRecord(18, 20, 0, 1.0, 280, 'Am-F-C-G 四大万能和弦无停顿切换练习', 'chenmo', 4),
      createRelativeRecord(25, 20, 0, 1.0, 280, '左手按弦指尖立起检查，修正折指习惯', 'chenmo', 5),
      createRelativeRecord(32, 20, 0, 1.0, 280, 'C大调自然音阶一至三品识谱与视奏', 'chenmo', 6),
      createRelativeRecord(39, 20, 0, 1.0, 280, '首节持琴姿势、调音器使用与右手空弦拨奏', 'chenmo', 7)
    ];

    // 3. 周子轩 (妈妈代签)：刚续费 33 节年度大课包（30正课+3赠课），已上 2 节，剩余 31 节
    var zhouRecords = [
      createRelativeRecord(1, 10, 30, 1.0, 254.5, '《小星星》指弹旋律单音连贯度很好，课后每日慢练15分钟（妈妈签字）', 'zhoumom', 1),
      createRelativeRecord(8, 10, 30, 1.0, 254.5, '少儿36寸旅行吉他抱琴手型矫正 + 四分/八分音符拍手打拍子', 'zhoumom', 2)
    ];

    // 4. 许嘉树：10节布鲁斯专项包，已消 8.5 节，仅剩 1.5 节（急需续费预警！）
    var jiashuRecords = [
      createRelativeRecord(3, 15, 0, 1.5, 320, 'A调12小节Shuffle律动拇指闷音Bassline + 小调五声音阶推弦', 'jiashu', 1),
      createRelativeRecord(10, 15, 0, 1.0, 320, 'Turnaround经典布鲁斯尾奏3种变奏句型背奏', 'jiashu', 2),
      createRelativeRecord(17, 15, 0, 2.0, 320, 'BB King Box把位串联即兴乐句呼应（两节连上精讲）', 'jiashu', 3),
      createRelativeRecord(26, 15, 0, 1.0, 320, '属七和弦C7/F7/G7指板三音组快速定位', 'jiashu', 4),
      createRelativeRecord(34, 15, 0, 1.0, 320, '无名指全音推弦音准控制与揉弦幅度', 'jiashu', 5),
      createRelativeRecord(41, 15, 0, 1.0, 320, '蓝调降五音（Blue Note）切分节奏重音练习', 'jiashu', 6),
      createRelativeRecord(48, 15, 0, 1.0, 320, '专项测评与12小节Blues框架建立', 'jiashu', 7)
    ];

    // 5. 苏晚晴：16节曲目精修包（15正课+1赠课），已消 9.0 节，剩余 7.0 节
    var wanqingRecords = [];
    var wanqingNotes = [
      '岸部真明《花》特殊调弦 DADGAD 泛音段落衔接',
      '《花》主歌旋律声部突出与低音延音保持（切勿提前松指）',
      'DADGAD调弦指板音程记忆与常用开放和弦手型',
      '《Always With Me》G调改编版全曲录音复盘与情绪强弱',
      '高把位滑音（Slide）音准稳定度与噪音抑制'
    ];
    for (var k = 0; k < 9; k++) {
      wanqingRecords.push(
        createRelativeRecord(
          k === 0 ? 2 : 7 + k * 7,
          14,
          0,
          1.0,
          280,
          wanqingNotes[k % wanqingNotes.length],
          'wanqing',
          k + 1
        )
      );
    }

    return [
      {
        id: 'stu_zhixia',
        name: '林知夏',
        phone: '微信: zhixia_guitar',
        courseTitle: '指弹进阶 20节标准包',
        expiryDate: addMonthsToDateStr(4),
        packages: [
          {
            id: 'pkg_zx_1',
            title: '指弹进阶 20节标准包 (18正+2赠)',
            paidAmount: 6000,
            regularLessons: 18,
            bonusLessons: 2,
            date: addMonthsToDateStr(-5),
            expiryDate: addMonthsToDateStr(4)
          }
        ],
        records: zhixiaRecords
      },
      {
        id: 'stu_jiashu',
        name: '许嘉树',
        phone: '微信: blues_tree',
        courseTitle: '布鲁斯即兴 10节专项包',
        expiryDate: addMonthsToDateStr(2),
        packages: [
          {
            id: 'pkg_js_1',
            title: '布鲁斯即兴 10节专项包',
            paidAmount: 3200,
            regularLessons: 10,
            bonusLessons: 0,
            date: addMonthsToDateStr(-2),
            expiryDate: addMonthsToDateStr(2)
          }
        ],
        records: jiashuRecords
      },
      {
        id: 'stu_chenmo',
        name: '陈默',
        phone: '138-0013-5520',
        courseTitle: '零基础弹唱 12节入门包',
        expiryDate: addMonthsToDateStr(5),
        packages: [
          {
            id: 'pkg_cm_1',
            title: '零基础弹唱 12节入门包',
            paidAmount: 3360,
            regularLessons: 12,
            bonusLessons: 0,
            date: addMonthsToDateStr(-2),
            expiryDate: addMonthsToDateStr(5)
          }
        ],
        records: chenmoRecords
      },
      {
        id: 'stu_zhou',
        name: '周子轩 (妈妈代签)',
        phone: '子轩妈妈微信',
        courseTitle: '少儿指弹启蒙 33节年度大课包',
        expiryDate: addMonthsToDateStr(12),
        packages: [
          {
            id: 'pkg_zzx_1',
            title: '刚续费 · 年度30正课+3赠课大包',
            paidAmount: 8400,
            regularLessons: 30,
            bonusLessons: 3,
            date: addMonthsToDateStr(0),
            expiryDate: addMonthsToDateStr(12)
          }
        ],
        records: zhouRecords
      },
      {
        id: 'stu_wanqing',
        name: '苏晚晴',
        phone: '微信: wanqing_s',
        courseTitle: '原声指弹曲目 16节精修包',
        expiryDate: addMonthsToDateStr(6),
        packages: [
          {
            id: 'pkg_swq_1',
            title: '曲目精修 15正课+1赠课',
            paidAmount: 4480,
            regularLessons: 15,
            bonusLessons: 1,
            date: addMonthsToDateStr(-3),
            expiryDate: addMonthsToDateStr(6)
          }
        ],
        records: wanqingRecords
      }
    ];
  }

  function createDefaultStudio() {
    var tpl = INDUSTRY_TEMPLATES[0];
    var customMap = {};
    INDUSTRY_TEMPLATES.forEach(function (t) {
      customMap[t.id] = t.quickTags.slice();
    });
    return {
      templateId: tpl.id,
      studioName: tpl.defaultStudio,
      coachName: tpl.defaultCoach,
      sealText: tpl.defaultSeal,
      soundEnabled: true,
      isPro: false,
      customTagsByTemplate: customMap
    };
  }

  /* ------------------------------------------------------------------------
     6. 全局状态加载与持久化
     ------------------------------------------------------------------------ */
  var state = {
    studio: null,
    students: [],
    activeFilter: 'all', // 'all' | 'low' | 'normal'
    searchQuery: '',
    checkinStudentId: null,
    selectedDeduct: 1.0,
    isCheckinAnimating: false,
    detailStudentId: null,
    inspectedCellKey: null,
    packageModalMode: 'new', // 'new' | 'renew'
    renewStudentId: null,
    editingTemplateId: 'guitar',
    currentVoucherDataUrl: '',
    currentVoucherFilename: '课时核对凭证.png'
  };

  function loadState() {
    try {
      var rawStudio = localStorage.getItem(STORAGE_KEYS.STUDIO);
      if (rawStudio) {
        var parsedStudio = JSON.parse(rawStudio);
        var defStudio = createDefaultStudio();
        state.studio = Object.assign({}, defStudio, parsedStudio);
        state.studio.customTagsByTemplate = Object.assign(
          {},
          defStudio.customTagsByTemplate,
          parsedStudio.customTagsByTemplate || {}
        );
      } else {
        state.studio = createDefaultStudio();
        saveStudio();
      }
    } catch (_) {
      state.studio = createDefaultStudio();
    }

    try {
      var rawStudents = localStorage.getItem(STORAGE_KEYS.STUDENTS);
      if (rawStudents) {
        var parsedStudents = JSON.parse(rawStudents);
        if (Array.isArray(parsedStudents)) {
          state.students = parsedStudents;
        } else {
          state.students = createSeedStudents();
          saveStudents();
        }
      } else {
        state.students = createSeedStudents();
        saveStudents();
      }
    } catch (_) {
      state.students = createSeedStudents();
    }
  }

  function saveStudio() {
    try {
      localStorage.setItem(STORAGE_KEYS.STUDIO, JSON.stringify(state.studio));
    } catch (e) {
      showToast('本地存储空间接近上限，建议导出备份', 'cinnabar');
    }
  }

  function saveStudents() {
    try {
      localStorage.setItem(STORAGE_KEYS.STUDENTS, JSON.stringify(state.students));
    } catch (e) {
      showToast('存储失败：可能签名记录过多，请导出JSON备份', 'cinnabar');
    }
  }

  function getActiveTemplate() {
    var id = state.studio ? state.studio.templateId : 'guitar';
    return (
      INDUSTRY_TEMPLATES.find(function (t) {
        return t.id === id;
      }) || INDUSTRY_TEMPLATES[0]
    );
  }

  function getStudentStats(student) {
    var packages = Array.isArray(student.packages) ? student.packages : [];
    var records = Array.isArray(student.records) ? student.records : [];

    var totalLessons = 0;
    var totalPaid = 0;
    packages.forEach(function (p) {
      totalLessons += Number(p.regularLessons || 0) + Number(p.bonusLessons || 0);
      totalPaid += Number(p.paidAmount || 0);
    });
    totalLessons = roundHalf(totalLessons);
    totalPaid = roundHalf(totalPaid);

    var usedLessons = 0;
    records.forEach(function (r) {
      usedLessons += Number(r.deduct || 0);
    });
    usedLessons = roundHalf(usedLessons);

    var remainingLessons = Math.max(0, roundHalf(totalLessons - usedLessons));
    var unitPrice = totalLessons > 0 ? totalPaid / totalLessons : 0;
    var unearnedLiability = Math.round(remainingLessons * unitPrice);

    return {
      totalLessons: totalLessons,
      totalPaid: totalPaid,
      usedLessons: usedLessons,
      remainingLessons: remainingLessons,
      unitPrice: unitPrice,
      unearnedLiability: unearnedLiability,
      isLow: remainingLessons <= 3
    };
  }

  function findStudent(id) {
    return state.students.find(function (s) {
      return s.id === id;
    });
  }

  /* ------------------------------------------------------------------------
     7. 轻提示 Toast 与 Modal 开关控制
     ------------------------------------------------------------------------ */
  function showToast(text, variant) {
    var container = document.getElementById('toastContainer');
    if (!container) return;
    var el = document.createElement('div');
    el.className = 'toast-msg' + (variant ? ' ' + variant : '');
    el.textContent = text;
    container.appendChild(el);
    setTimeout(function () {
      if (el.parentNode) el.parentNode.removeChild(el);
    }, 2600);
  }

  function openModal(modalId) {
    var el = document.getElementById(modalId);
    if (!el) return;
    el.classList.remove('hidden');
  }

  function closeModal(modalId) {
    var el = document.getElementById(modalId);
    if (!el) return;
    el.classList.add('hidden');
  }

  /* ------------------------------------------------------------------------
     8. 主界面渲染：工作室抬头、营收负债仪表盘、学员卡片列表
     ------------------------------------------------------------------------ */
  function renderHeader() {
    var tpl = getActiveTemplate();
    document.getElementById('headerIndustryIcon').textContent = tpl.icon;
    document.getElementById('headerStudioName').textContent = state.studio.studioName;
    document.getElementById('headerStudioSub').textContent =
      state.studio.coachName + ' · ' + tpl.label + ' · 零抽成手写存证';

    document.getElementById('soundIcon').textContent = state.studio.soundEnabled ? '音' : '静';

    var proBtn = document.getElementById('btnOpenProModal');
    var proText = document.getElementById('proBadgeText');
    if (state.studio.isPro) {
      proBtn.classList.add('unlocked');
      proText.textContent = '终身版已开';
    } else {
      proBtn.classList.remove('unlocked');
      proText.textContent = '¥68 买断';
    }

    // 渲染顶部行业快捷胶囊
    var bar = document.getElementById('templateBar');
    bar.innerHTML = INDUSTRY_TEMPLATES.map(function (t) {
      var activeCls = t.id === state.studio.templateId ? ' active' : '';
      return (
        '<button type="button" class="tpl-chip' +
        activeCls +
        '" data-switch-tpl="' +
        t.id +
        '">' +
        escapeHtml(t.label) +
        '</button>'
      );
    }).join('');
  }

  function renderDashboardAndCounts() {
    var now = new Date();
    var curMonthPrefix = now.getFullYear() + '-' + pad2(now.getMonth() + 1);

    var monthLessons = 0;
    var monthRevenue = 0;
    var poolLessons = 0;
    var poolLiability = 0;
    var lowCount = 0;
    var normalCount = 0;

    state.students.forEach(function (stu) {
      var st = getStudentStats(stu);
      poolLessons += st.remainingLessons;
      poolLiability += st.unearnedLiability;
      if (st.isLow) {
        lowCount++;
      } else {
        normalCount++;
      }

      (stu.records || []).forEach(function (r) {
        if (String(r.timestamp || '').slice(0, 7) === curMonthPrefix && Number(r.deduct) > 0) {
          var d = Number(r.deduct);
          monthLessons += d;
          var rev =
            r.revenueConfirmed !== undefined
              ? Number(r.revenueConfirmed)
              : Math.round(d * st.unitPrice);
          monthRevenue += rev;
        }
      });
    });

    document.getElementById('statMonthLessons').textContent = fmtLesson(monthLessons);
    document.getElementById('statMonthRevenue').textContent = '确认课消 ' + fmtMoney(monthRevenue);
    document.getElementById('statPoolLessons').textContent = fmtLesson(poolLessons);
    document.getElementById('statPoolLiability').textContent = '预收余值 ' + fmtMoney(poolLiability);
    document.getElementById('statLowCount').textContent = String(lowCount);

    var quickBtn = document.getElementById('btnQuickLowFilter');
    var hintEl = document.getElementById('statLowHint');
    if (state.activeFilter === 'low') {
      quickBtn.classList.add('active-filter');
      hintEl.textContent = '正在筛选 · 点此看全部';
    } else {
      quickBtn.classList.remove('active-filter');
      hintEl.textContent = lowCount > 0 ? '一键筛选催续 →' : '全员余量充足 ✓';
    }

    document.getElementById('countAll').textContent = String(state.students.length);
    document.getElementById('countLow').textContent = String(lowCount);
    document.getElementById('countNormal').textContent = String(normalCount);

    ['all', 'low', 'normal'].forEach(function (f) {
      var btn = document.querySelector('.filter-tab[data-filter="' + f + '"]');
      if (btn) btn.classList.toggle('active', state.activeFilter === f);
    });
  }

  function buildMiniStampDotsHtml(stats) {
    var total = Math.max(1, Math.ceil(stats.totalLessons));
    var maxDots = Math.min(total, 12);
    var used = stats.usedLessons;
    var dots = [];

    // 若总节数超过12格，展示最具代表性的末尾窗口（让剩余几格清晰可见）
    var startIdx = total > maxDots ? Math.max(0, Math.floor(used) - 7) : 0;
    if (startIdx + maxDots > total) startIdx = Math.max(0, total - maxDots);

    for (var i = startIdx; i < startIdx + maxDots; i++) {
      if (i + 1 <= used) {
        dots.push('<span class="mini-stamp-dot stamped" title="已盖章消课">印</span>');
      } else if (i < used && used < i + 1) {
        dots.push('<span class="mini-stamp-dot half" title="已消0.5节">½</span>');
      } else {
        dots.push('<span class="mini-stamp-dot empty" title="待上课">' + (i + 1) + '</span>');
      }
    }
    return dots.join('');
  }

  function renderStudentList() {
    var container = document.getElementById('studentListContainer');
    var q = state.searchQuery.trim().toLowerCase();

    var filtered = state.students.filter(function (stu) {
      var st = getStudentStats(stu);
      if (state.activeFilter === 'low' && !st.isLow) return false;
      if (state.activeFilter === 'normal' && st.isLow) return false;
      if (q) {
        var hay = (stu.name + ' ' + (stu.phone || '') + ' ' + (stu.courseTitle || '')).toLowerCase();
        if (hay.indexOf(q) === -1) return false;
      }
      return true;
    });

    if (filtered.length === 0) {
      container.innerHTML =
        '<div class="empty-state-box">' +
        '<p style="font-size:15px;font-weight:700;margin:0 0 6px;color:#334155;">暂无符合筛选条件的学员</p>' +
        '<p style="margin:0;font-size:12px;">您可以切换上方筛选标签，或点击右上角「＋ 新建学员」建立新课时台账。</p>' +
        '</div>';
      return;
    }

    container.innerHTML = filtered
      .map(function (stu) {
        var st = getStudentStats(stu);
        var initial = stu.name ? stu.name.trim().charAt(0) : '学';
        var cardCls = st.isLow ? 'student-card low-balance' : 'student-card';

        var badgeHtml = '';
        if (st.remainingLessons === 0) {
          badgeHtml = '<span class="sc-badge urgent">已上完 · 待续费</span>';
        } else if (st.isLow) {
          badgeHtml =
            '<span class="sc-badge urgent">剩 ' +
            fmtLesson(st.remainingLessons) +
            ' 节 · 待续费</span>';
        } else if (st.usedLessons <= 2 && st.totalLessons >= 20) {
          badgeHtml = '<span class="sc-badge fresh">新续大课包</span>';
        } else {
          badgeHtml = '<span class="sc-badge normal">在读</span>';
        }

        var latest = stu.records && stu.records.length > 0 ? stu.records[0] : null;
        var lastLogHtml = latest
          ? '<span class="sc-last-text">最近：' +
            escapeHtml(latest.timestamp.slice(5)) +
            ' · ' +
            escapeHtml(latest.note || '已当面签字消课') +
            '</span><span class="sc-sig-mini-tag">✓ 已有亲笔签字</span>'
          : '<span class="sc-last-text">尚未产生消课签到记录，下课后点击下方签到盖章</span>';

        var renewBtnCls = st.isLow ? 'btn-card-sub renew-highlight' : 'btn-card-sub';

        return (
          '<article class="' +
          cardCls +
          '" data-stu-id="' +
          escapeHtml(stu.id) +
          '">' +
          '<div class="sc-top-row" data-action="detail" data-id="' +
          escapeHtml(stu.id) +
          '">' +
          '  <div class="sc-user-box">' +
          '    <div class="sc-avatar">' +
          escapeHtml(initial) +
          '</div>' +
          '    <div class="sc-meta">' +
          '      <div class="sc-name-line">' +
          '        <span class="sc-name">' +
          escapeHtml(stu.name) +
          '</span>' +
          badgeHtml +
          '      </div>' +
          '      <div class="sc-course-title">' +
          escapeHtml(stu.courseTitle) +
          ' · 已消 ' +
          fmtLesson(st.usedLessons) +
          '/' +
          fmtLesson(st.totalLessons) +
          '节</div>' +
          '    </div>' +
          '  </div>' +
          '  <div class="sc-balance-box">' +
          '    <span class="sc-rem-num">' +
          fmtLesson(st.remainingLessons) +
          '</span>' +
          '    <span class="sc-rem-label">剩余(节)</span>' +
          '  </div>' +
          '</div>' +
          '<div class="sc-stamp-strip" data-action="detail" data-id="' +
          escapeHtml(stu.id) +
          '" title="点击展开完整集章卡与签字流水">' +
          '  <div class="sc-mini-dots">' +
          buildMiniStampDotsHtml(st) +
          '</div>' +
          '  <span class="sc-strip-hint">集章详情 ›</span>' +
          '</div>' +
          '<div class="sc-last-log">' +
          lastLogHtml +
          '</div>' +
          '<div class="sc-actions">' +
          '  <button type="button" class="btn-card-checkin" data-action="checkin" data-id="' +
          escapeHtml(stu.id) +
          '">签字消课</button>' +
          '  <button type="button" class="btn-card-sub cloud-pass-card-btn" data-action="cloudpass" data-id="' +
          escapeHtml(stu.id) +
          '">云核对</button>' +
          '  <button type="button" class="btn-card-sub voucher-btn" data-action="voucher" data-id="' +
          escapeHtml(stu.id) +
          '">凭证图</button>' +
          '  <button type="button" class="' +
          renewBtnCls +
          '" data-action="renew" data-id="' +
          escapeHtml(stu.id) +
          '">续课</button>' +
          '</div>' +
          '</article>'
        );
      })
      .join('');
  }

  function renderAll() {
    renderHeader();
    renderDashboardAndCounts();
    renderStudentList();
  }

  /* ------------------------------------------------------------------------
     9. 真·Canvas 压感平滑贝塞尔手写签名板引擎（零偏移适配触屏与鼠标）
     ------------------------------------------------------------------------ */
  var sigPad = {
    canvas: null,
    ctx: null,
    dpr: 2,
    strokes: [], // Array of strokes; each stroke = array of {x, y, w}
    currentStroke: null,
    isDrawing: false,
    lastWidth: 2.8
  };

  function initSignaturePad() {
    var canvas = document.getElementById('signatureCanvas');
    if (!canvas) return;
    sigPad.canvas = canvas;
    sigPad.ctx = canvas.getContext('2d');

    function getLogicalPoint(e) {
      var rect = canvas.getBoundingClientRect();
      var logicalW = canvas.offsetWidth || rect.width || 1;
      var logicalH = canvas.offsetHeight || rect.height || 1;
      var scaleX = logicalW / (rect.width || 1);
      var scaleY = logicalH / (rect.height || 1);
      var clientX = e.clientX;
      var clientY = e.clientY;
      if (clientX === undefined && e.touches && e.touches[0]) {
        clientX = e.touches[0].clientX;
        clientY = e.touches[0].clientY;
      }
      var hwPressure =
        typeof e.pressure === 'number' && e.pressure > 0 && e.pressure !== 0.5
          ? e.pressure
          : null;
      return {
        x: (clientX - rect.left) * scaleX,
        y: (clientY - rect.top) * scaleY,
        pressure: hwPressure,
        t: performance.now()
      };
    }

    function computeStrokeWidth(pt, prevPt) {
      if (pt.pressure !== null) {
        return Math.max(1.4, Math.min(4.8, 1.2 + pt.pressure * 3.8));
      }
      if (!prevPt) return 3.0;
      var dx = pt.x - prevPt.x;
      var dy = pt.y - prevPt.y;
      var dist = Math.sqrt(dx * dx + dy * dy);
      var dt = Math.max(1, pt.t - prevPt.t);
      var velocity = dist / dt; // px per ms
      var target = Math.max(1.55, Math.min(4.2, 4.05 - velocity * 1.25));
      return sigPad.lastWidth * 0.62 + target * 0.38;
    }

    function onStart(e) {
      if (state.isCheckinAnimating) return;
      if (e.button !== undefined && e.button !== 0) return;
      e.preventDefault();
      ensureAudioCtx();
      playNibTouchSound();

      if (canvas.setPointerCapture && e.pointerId !== undefined) {
        try {
          canvas.setPointerCapture(e.pointerId);
        } catch (_) {}
      }

      var pt = getLogicalPoint(e);
      pt.w = 3.0;
      sigPad.lastWidth = 3.0;
      sigPad.isDrawing = true;
      sigPad.currentStroke = [pt];

      document.getElementById('sigPlaceholder').style.opacity = '0';
      document.getElementById('sigPadWrapper').classList.add('signing');
    }

    function onMove(e) {
      if (!sigPad.isDrawing || !sigPad.currentStroke) return;
      e.preventDefault();

      var pt = getLogicalPoint(e);
      var pts = sigPad.currentStroke;
      var prev = pts[pts.length - 1];
      var dx = pt.x - prev.x;
      var dy = pt.y - prev.y;
      if (dx * dx + dy * dy < 1.2) return; // 滤除亚像素抖动

      pt.w = computeStrokeWidth(pt, prev);
      sigPad.lastWidth = pt.w;
      pts.push(pt);

      drawLatestSegment(pts);
    }

    function onEnd(e) {
      if (!sigPad.isDrawing || !sigPad.currentStroke) return;
      e.preventDefault();
      sigPad.isDrawing = false;

      var pts = sigPad.currentStroke;
      if (pts.length === 1) {
        // 单点顿笔（如中文姓名中的“丶”）
        var p = pts[0];
        var ctx = sigPad.ctx;
        ctx.fillStyle = '#0f172a';
        ctx.beginPath();
        ctx.arc(p.x, p.y, 1.9, 0, Math.PI * 2);
        ctx.fill();
      } else if (pts.length >= 2) {
        var last = pts[pts.length - 1];
        var secondLast = pts[pts.length - 2];
        var midX = (secondLast.x + last.x) / 2;
        var midY = (secondLast.y + last.y) / 2;
        var ctx2 = sigPad.ctx;
        ctx2.strokeStyle = '#0f172a';
        ctx2.lineCap = 'round';
        ctx2.lineJoin = 'round';
        ctx2.lineWidth = last.w;
        ctx2.beginPath();
        ctx2.moveTo(midX, midY);
        ctx2.lineTo(last.x, last.y);
        ctx2.stroke();
      }

      sigPad.strokes.push(pts);
      sigPad.currentStroke = null;
    }

    if (window.PointerEvent) {
      canvas.addEventListener('pointerdown', onStart);
      canvas.addEventListener('pointermove', onMove);
      canvas.addEventListener('pointerup', onEnd);
      canvas.addEventListener('pointercancel', onEnd);
    } else {
      canvas.addEventListener('mousedown', onStart);
      window.addEventListener('mousemove', onMove);
      window.addEventListener('mouseup', onEnd);
      canvas.addEventListener('touchstart', onStart, { passive: false });
      canvas.addEventListener('touchmove', onMove, { passive: false });
      canvas.addEventListener('touchend', onEnd, { passive: false });
    }
  }

  function resizeSignatureCanvas() {
    var canvas = sigPad.canvas;
    if (!canvas) return;
    var dpr = Math.min(window.devicePixelRatio || 2, 3);
    sigPad.dpr = dpr;
    var w = canvas.offsetWidth || 380;
    var h = canvas.offsetHeight || 176;
    canvas.width = Math.round(w * dpr);
    canvas.height = Math.round(h * dpr);
    sigPad.ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    redrawAllStrokes();
  }

  function drawLatestSegment(pts) {
    var ctx = sigPad.ctx;
    var len = pts.length;
    ctx.strokeStyle = '#0f172a';
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';

    if (len === 2) {
      var p0 = pts[0];
      var p1 = pts[1];
      ctx.lineWidth = (p0.w + p1.w) / 2;
      ctx.beginPath();
      ctx.moveTo(p0.x, p0.y);
      ctx.lineTo((p0.x + p1.x) / 2, (p0.y + p1.y) / 2);
      ctx.stroke();
      return;
    }

    var a = pts[len - 3];
    var b = pts[len - 2];
    var c = pts[len - 1];
    var mid1x = (a.x + b.x) / 2;
    var mid1y = (a.y + b.y) / 2;
    var mid2x = (b.x + c.x) / 2;
    var mid2y = (b.y + c.y) / 2;

    // 细分二次贝塞尔插值以实现极丝滑的笔锋粗细渐变
    var steps = 6;
    var prevX = mid1x;
    var prevY = mid1y;
    for (var s = 1; s <= steps; s++) {
      var t = s / steps;
      var inv = 1 - t;
      var nx = inv * inv * mid1x + 2 * inv * t * b.x + t * t * mid2x;
      var ny = inv * inv * mid1y + 2 * inv * t * b.y + t * t * mid2y;
      ctx.lineWidth = b.w + (c.w - b.w) * t;
      ctx.beginPath();
      ctx.moveTo(prevX, prevY);
      ctx.lineTo(nx, ny);
      ctx.stroke();
      prevX = nx;
      prevY = ny;
    }
  }

  function redrawAllStrokes() {
    var canvas = sigPad.canvas;
    var ctx = sigPad.ctx;
    if (!canvas || !ctx) return;
    ctx.clearRect(0, 0, canvas.width / sigPad.dpr, canvas.height / sigPad.dpr);

    sigPad.strokes.forEach(function (pts) {
      if (pts.length === 1) {
        ctx.fillStyle = '#0f172a';
        ctx.beginPath();
        ctx.arc(pts[0].x, pts[0].y, 1.9, 0, Math.PI * 2);
        ctx.fill();
        return;
      }
      var temp = [pts[0]];
      for (var i = 1; i < pts.length; i++) {
        temp.push(pts[i]);
        drawLatestSegment(temp);
      }
      var last = pts[pts.length - 1];
      var prev = pts[pts.length - 2];
      ctx.lineWidth = last.w;
      ctx.beginPath();
      ctx.moveTo((prev.x + last.x) / 2, (prev.y + last.y) / 2);
      ctx.lineTo(last.x, last.y);
      ctx.stroke();
    });

    var hasInk = sigPad.strokes.length > 0;
    document.getElementById('sigPlaceholder').style.opacity = hasInk ? '0' : '1';
    document.getElementById('sigPadWrapper').classList.toggle('signing', hasInk);
  }

  function clearSignaturePad(withSound) {
    sigPad.strokes = [];
    sigPad.currentStroke = null;
    sigPad.isDrawing = false;
    redrawAllStrokes();
    if (withSound) playPaperClearSound();
  }

  function undoSignatureStroke() {
    if (sigPad.strokes.length === 0) return;
    sigPad.strokes.pop();
    redrawAllStrokes();
    playPaperClearSound();
  }

  // 将手写笔迹自适应裁剪居中，导出紧凑高清透明底 PNG 缩略图
  function exportTrimmedSignatureDataUrl() {
    if (sigPad.strokes.length === 0) return null;

    var minX = Infinity;
    var minY = Infinity;
    var maxX = -Infinity;
    var maxY = -Infinity;

    sigPad.strokes.forEach(function (pts) {
      pts.forEach(function (p) {
        if (p.x < minX) minX = p.x;
        if (p.y < minY) minY = p.y;
        if (p.x > maxX) maxX = p.x;
        if (p.y > maxY) maxY = p.y;
      });
    });

    var pad = 10;
    minX = Math.max(0, minX - pad);
    minY = Math.max(0, minY - pad);
    var srcW = Math.max(30, maxX - minX + pad * 2);
    var srcH = Math.max(24, maxY - minY + pad * 2);

    var outW = 260;
    var outH = 104;
    var outCanvas = document.createElement('canvas');
    outCanvas.width = outW;
    outCanvas.height = outH;
    var octx = outCanvas.getContext('2d');

    var scale = Math.min((outW - 16) / srcW, (outH - 12) / srcH);
    var drawW = srcW * scale;
    var drawH = srcH * scale;
    var offsetX = (outW - drawW) / 2;
    var offsetY = (outH - drawH) / 2;

    octx.drawImage(
      sigPad.canvas,
      minX * sigPad.dpr,
      minY * sigPad.dpr,
      srcW * sigPad.dpr,
      srcH * sigPad.dpr,
      offsetX,
      offsetY,
      drawW,
      drawH
    );

    return outCanvas.toDataURL('image/png');
  }

  /* ------------------------------------------------------------------------
     10. 「当面手写签字 + 盖红章消课」核心交互工作流
     ------------------------------------------------------------------------ */
  function openCheckinModal(studentId) {
    var stu = findStudent(studentId);
    if (!stu) return;

    state.checkinStudentId = studentId;
    state.isCheckinAnimating = false;

    var st = getStudentStats(stu);
    // 智能默认扣课节数：若余量 >= 1 默认 1.0，若仅剩 0.5 则默认 0（引导续课或选请假）
    state.selectedDeduct = st.remainingLessons >= 1 ? 1.0 : 0;

    document.getElementById('checkinStudentName').textContent = stu.name;
    document.getElementById('checkinStudentCourse').textContent = stu.courseTitle;
    document.getElementById('checkinNoteInput').value = '';
    document.getElementById('ceremonyStampOverlay').classList.add('hidden');
    document.getElementById('btnConfirmStamp').disabled = false;

    // 渲染当前行业的快捷作业词条
    var tpl = getActiveTemplate();
    var tags =
      (state.studio.customTagsByTemplate && state.studio.customTagsByTemplate[tpl.id]) ||
      tpl.quickTags;
    var tagsWrap = document.getElementById('quickTagsContainer');
    tagsWrap.innerHTML = tags
      .map(function (tag) {
        return (
          '<button type="button" class="quick-tag-chip" data-tag="' +
          escapeHtml(tag) +
          '">＋ ' +
          escapeHtml(tag) +
          '</button>'
        );
      })
      .join('');

    updateCheckinDeductUI();
    openModal('checkinModal');

    // 等待 Modal 布局完成后精确初始化 Canvas 尺寸（杜绝任何缩放偏移）
    requestAnimationFrame(function () {
      clearSignaturePad(false);
      resizeSignatureCanvas();
    });
  }

  function updateCheckinDeductUI() {
    var stu = findStudent(state.checkinStudentId);
    if (!stu) return;
    var st = getStudentStats(stu);

    var buttons = document.querySelectorAll('#deductOptionsGroup .deduct-pill');
    buttons.forEach(function (btn) {
      var val = Number(btn.getAttribute('data-deduct'));
      btn.classList.toggle('active', val === state.selectedDeduct);
    });

    var beforeEl = document.getElementById('checkinBeforeBal');
    var afterEl = document.getElementById('checkinAfterBal');
    var warnTip = document.getElementById('checkinInsufficientTip');
    var confirmBtn = document.getElementById('btnConfirmStamp');

    beforeEl.textContent = fmtLesson(st.remainingLessons);
    var afterVal = roundHalf(st.remainingLessons - state.selectedDeduct);

    if (afterVal < 0) {
      afterEl.textContent = '余量不足';
      afterEl.classList.add('warn');
      warnTip.classList.remove('hidden');
      confirmBtn.disabled = true;
    } else {
      afterEl.textContent = fmtLesson(afterVal) + ' 节';
      afterEl.classList.toggle('warn', afterVal <= 3);
      warnTip.classList.add('hidden');
      confirmBtn.disabled = false;
    }
  }

  function handleConfirmCheckinStamp() {
    if (state.isCheckinAnimating) return;
    var stu = findStudent(state.checkinStudentId);
    if (!stu) return;

    var st = getStudentStats(stu);
    if (roundHalf(st.remainingLessons - state.selectedDeduct) < 0) {
      showToast('当前剩余课时不足，请先续充课时包', 'cinnabar');
      return;
    }

    if (sigPad.strokes.length === 0) {
      var wrap = document.getElementById('sigPadWrapper');
      wrap.classList.remove('shake');
      void wrap.offsetWidth;
      wrap.classList.add('shake');
      showToast('请先将屏幕递给学员或家长手写签字确认', 'cinnabar');
      return;
    }

    var sigDataUrl = exportTrimmedSignatureDataUrl();
    var now = new Date();
    var noteVal = document.getElementById('checkinNoteInput').value.trim();
    if (!noteVal) {
      noteVal =
        state.selectedDeduct === 0
          ? '请假顺延备案（当面签字确认不扣课时）'
          : '完成当次课程训练，已当面手写签字消课';
    }

    var newRecord = {
      id: 'rec_' + now.getTime() + '_' + Math.random().toString(36).slice(2, 6),
      timestamp: formatDateTime(now),
      isoTime: now.getTime(),
      deduct: state.selectedDeduct,
      revenueConfirmed:
        state.selectedDeduct > 0 ? Math.round(state.selectedDeduct * st.unitPrice) : 0,
      note: noteVal,
      signatureDataUrl: sigDataUrl,
      serialNo: generateSerialNo(now)
    };

    // 触发仪式感红章盖戳动画 + WebAudio 实体盖章声效！
    state.isCheckinAnimating = true;
    document.getElementById('btnConfirmStamp').disabled = true;

    document.getElementById('sealStudioArc').textContent =
      '★ ' + (state.studio.sealText || '消课印章本存证') + ' ★';
    document.getElementById('sealMainText').textContent =
      state.selectedDeduct === 0 ? '请假已备案' : '已消课确认';
    document.getElementById('sealDateText').textContent = formatSealDate(now);

    var overlay = document.getElementById('ceremonyStampOverlay');
    var graphic = document.getElementById('ceremonySealGraphic');
    overlay.classList.remove('hidden');
    graphic.style.animation = 'none';
    void graphic.offsetWidth;
    graphic.style.animation = '';

    playStampSound();

    // 写入台账流水并保存
    if (!Array.isArray(stu.records)) stu.records = [];
    stu.records.unshift(newRecord);
    saveStudents();
    renderAll();

    if (!ahaTrackedSession && window.MatrixSDK) {
      ahaTrackedSession = true;
      window.MatrixSDK.track('aha_moment', {
        action: 'sign_and_stamp',
        student: stu.name,
        deduct: state.selectedDeduct
      });
    }
    // 每次签字盖章后自动同步该学员最新剩余课时至云端核对页！
    syncStudentCloudPass(stu, false);

    setTimeout(function () {
      state.isCheckinAnimating = false;
      closeModal('checkinModal');
      var afterStats = getStudentStats(stu);
      showToast(
        state.selectedDeduct === 0
          ? '已盖章记录请假顺延（未扣课时）'
          : '盖章消课成功 · 剩余 ' + fmtLesson(afterStats.remainingLessons) + ' 节（已自动上云）',
        'teal'
      );
      // 自动打开学员直观集章卡视图，并展示云核对实时同步提示条！
      openDetailModal(stu.id, true);
    }, 920);
  }

  /* ------------------------------------------------------------------------
     11. 学员详情页：精品咖啡集点卡式可视化印章网格 & 历史签字流水
     ------------------------------------------------------------------------ */
  function buildStampSlotsModel(student, stats) {
    var totalSlots = Math.max(1, Math.ceil(stats.totalLessons));
    // 按时间从早到晚排列所有实际扣课记录，精确映射到每一格印章
    var positiveRecords = (student.records || [])
      .filter(function (r) {
        return Number(r.deduct) > 0;
      })
      .slice()
      .reverse();

    var segments = [];
    var cursor = 0;
    positiveRecords.forEach(function (rec) {
      var d = roundHalf(rec.deduct);
      segments.push({
        start: cursor,
        end: roundHalf(cursor + d),
        record: rec
      });
      cursor = roundHalf(cursor + d);
    });

    function findRecordAtUnit(unitPos) {
      for (var i = 0; i < segments.length; i++) {
        if (unitPos >= segments[i].start && unitPos < segments[i].end) {
          return segments[i].record;
        }
      }
      return positiveRecords[positiveRecords.length - 1] || null;
    }

    var slots = [];
    for (var idx = 0; idx < totalSlots; idx++) {
      if (idx + 1 <= stats.usedLessons) {
        var recFull = findRecordAtUnit(idx + 0.25);
        slots.push({
          index: idx + 1,
          type: 'stamped',
          record: recFull
        });
      } else if (idx < stats.usedLessons && stats.usedLessons < idx + 1) {
        var recHalf = findRecordAtUnit(idx + 0.1);
        slots.push({
          index: idx + 1,
          type: 'half',
          record: recHalf
        });
      } else {
        slots.push({
          index: idx + 1,
          type: 'empty',
          record: null
        });
      }
    }
    return slots;
  }

  function openDetailModal(studentId, justStamped) {
    var stu = findStudent(studentId);
    if (!stu) return;
    state.detailStudentId = studentId;
    state.inspectedCellKey = null;
    state.justStampedDetail = Boolean(justStamped);
    renderDetailModalContent();
    openModal('detailModal');
  }

  function renderDetailModalContent() {
    var stu = findStudent(state.detailStudentId);
    if (!stu) return;
    var st = getStudentStats(stu);
    var passCode = ensureStudentPassCode(stu);
    var codeTagEl = document.getElementById('detailCloudCodeTag');
    if (codeTagEl) codeTagEl.textContent = passCode;
    var postBanner = document.getElementById('postCheckinCloudBanner');
    if (postBanner) {
      if (state.justStampedDetail) {
        document.getElementById('postCheckinCloudText').textContent =
          '盖章消课成功 · 云核对码【' + passCode + '】已自动同步最新剩余 ' + fmtLesson(st.remainingLessons) + ' 节';
        postBanner.classList.remove('hidden');
      } else {
        postBanner.classList.add('hidden');
      }
    }

    document.getElementById('detailStudentName').textContent = stu.name;
    var badge = document.getElementById('detailStatusBadge');
    if (st.isLow) {
      badge.textContent = '仅剩 ' + fmtLesson(st.remainingLessons) + ' 节 · 待续费';
      badge.className = 'status-pill urgent';
    } else {
      badge.textContent = '余量充足';
      badge.className = 'status-pill';
    }

    document.getElementById('detailCourseMeta').textContent =
      stu.courseTitle +
      (stu.phone ? ' · ' + stu.phone : '') +
      ' · 有效期至 ' +
      (stu.expiryDate || '长期有效');

    document.getElementById('detailTotalLessons').textContent = fmtLesson(st.totalLessons) + ' 节';
    document.getElementById('detailUsedLessons').textContent = fmtLesson(st.usedLessons) + ' 节';
    document.getElementById('detailRemLessons').textContent = fmtLesson(st.remainingLessons) + ' 节';

    document.getElementById('stampCardRatio').textContent =
      '已盖 ' + fmtLesson(st.usedLessons) + ' / 共 ' + fmtLesson(st.totalLessons) + ' 节';

    // 渲染集章网格
    var slots = buildStampSlotsModel(stu, st);
    var inspectBar = document.getElementById('stampInspectBar');
    inspectBar.classList.add('hidden');

    var gridEl = document.getElementById('stampGridContainer');
    gridEl.innerHTML = slots
      .map(function (slot) {
        var numStr = '#' + pad2(slot.index);
        if (slot.type === 'empty') {
          return (
            '<div class="stamp-cell empty-slot">' +
            '  <span class="cell-idx">' +
            numStr +
            '</span>' +
            '  <span class="cell-empty-label">待消课</span>' +
            '  <span style="font-size:9px;opacity:0.5;">○</span>' +
            '</div>'
          );
        }

        var rec = slot.record;
        var shortDate = rec && rec.timestamp ? rec.timestamp.slice(5, 10).replace('-', '/') : '已核';
        var tilt = ((slot.index * 7) % 11) - 5; // 自然手工盖章微倾角 (-5deg ~ +5deg)
        var chopLabel = slot.type === 'half' ? '半节<br>0.5' : '已消<br>确认';
        var cls = slot.type === 'half' ? 'stamp-cell half-slot' : 'stamp-cell stamped-slot';
        var safeSigThumb = isSafeSignatureDataUrl(rec && rec.signatureDataUrl);
        var sigImgHtml = safeSigThumb
          ? '<img class="cell-sig-thumb" src="' + safeSigThumb + '" alt="签名" />'
          : '';

        return (
          '<div class="' +
          cls +
          '" data-slot-idx="' +
          slot.index +
          '" data-rec-id="' +
          escapeHtml(rec ? rec.id : '') +
          '">' +
          '  <span class="cell-idx">' +
          numStr +
          '</span>' +
          '  <div class="cell-red-chop" style="transform:rotate(' +
          tilt +
          'deg)"><span>' +
          chopLabel +
          '</span></div>' +
          sigImgHtml +
          '  <span class="cell-date">' +
          escapeHtml(shortDate) +
          '</span>' +
          '</div>'
        );
      })
      .join('');

    // 渲染历史消课签字流水
    var records = stu.records || [];
    document.getElementById('detailRecordCount').textContent = '共 ' + records.length + ' 条签字存证';
    var tlContainer = document.getElementById('detailTimelineContainer');

    if (records.length === 0) {
      tlContainer.innerHTML =
        '<div class="empty-state-box" style="padding:20px;">尚无签到消课记录</div>';
    } else {
      tlContainer.innerHTML = records
        .map(function (r, idx) {
          var isLeave = Number(r.deduct) === 0;
          var deductBadge = isLeave
            ? '<span class="tl-deduct-badge leave">请假顺延 0节</span>'
            : '<span class="tl-deduct-badge">-' + fmtLesson(r.deduct) + ' 节</span>';
          var undoBtnHtml =
            idx === 0
              ? '<button type="button" class="tl-undo-btn" data-revoke-rec="' +
                escapeHtml(r.id) +
                '">撤销此条</button>'
              : '';

          return (
            '<div class="timeline-item">' +
            '  <div class="tl-left">' +
            '    <div class="tl-meta-row">' +
            '      <span class="tl-time">' +
            escapeHtml(r.timestamp) +
            '</span>' +
            deductBadge +
            '    </div>' +
            '    <p class="tl-note">' +
            escapeHtml(r.note) +
            '</p>' +
            '    <span class="tl-serial">流水号 ' +
            escapeHtml(r.serialNo || 'PP-VERIFIED') +
            '</span>' +
            '  </div>' +
            '  <div class="tl-right">' +
            '    <div class="tl-sig-box">' +
            (isSafeSignatureDataUrl(r.signatureDataUrl)
              ? '<img src="' + isSafeSignatureDataUrl(r.signatureDataUrl) + '" alt="亲笔签字" />'
              : '<span style="font-size:10px;color:#94a3b8;">已签认</span>') +
            '      <span class="tl-sig-stamp">' +
            (isLeave ? '备案' : '已消') +
            '</span>' +
            '    </div>' +
            undoBtnHtml +
            '  </div>' +
            '</div>'
          );
        })
        .join('');
    }

    // 渲染购课续充明细
    var pkgList = document.getElementById('detailPackageList');
    pkgList.innerHTML = (stu.packages || [])
      .slice()
      .reverse()
      .map(function (p) {
        var bonusTxt = Number(p.bonusLessons) > 0 ? ' + 赠 ' + fmtLesson(p.bonusLessons) + '节' : '';
        return (
          '<div class="pkg-item">' +
          '  <div>' +
          '    <strong>' +
          escapeHtml(p.title) +
          '</strong>' +
          '    <span>购入日期 ' +
          escapeHtml(p.date || '-') +
          ' · 正课 ' +
          fmtLesson(p.regularLessons) +
          '节' +
          bonusTxt +
          '</span>' +
          '  </div>' +
          '  <div class="pkg-amount">' +
          '    <strong>实收 ' +
          fmtMoney(p.paidAmount) +
          '</strong>' +
          '    <span>有效至 ' +
          escapeHtml(p.expiryDate || '长期') +
          '</span>' +
          '  </div>' +
          '</div>'
        );
      })
      .join('');
  }

  /* ------------------------------------------------------------------------
     12. 新建学员 & 购买/续充课时包 Modal
     ------------------------------------------------------------------------ */
  var MAX_FREE_STUDENTS = 5;

  function isSafeSignatureDataUrl(url) {
    if (typeof url !== 'string') return '';
    var trimmed = url.trim();
    if (/^data:image\/(png|jpeg|webp);base64,[A-Za-z0-9+/=]+$/i.test(trimmed)) {
      return trimmed;
    }
    return '';
  }

  function isLedgerProActive() {
    if (state.studio && state.studio.isPro) return true;
    try {
      if (window.MatrixSDK && typeof window.MatrixSDK.isPro === 'function' && window.MatrixSDK.isPro()) {
        return true;
      }
    } catch (_) {}
    return false;
  }

  function openProUpgradeForCap() {
    showToast('🆓 免费版最多建档 ' + MAX_FREE_STUDENTS + ' 位学员，升级终身专业版享无限学员！', 'cinnabar');
    var label = document.getElementById('proCtaLabel');
    if (label) label.textContent = '立即体验解锁终身专业版 (¥68)';
    openModal('proModal');
  }

  function openNewStudentModal() {
    if (!isLedgerProActive() && state.students.length >= MAX_FREE_STUDENTS) {
      openProUpgradeForCap();
      return;
    }
    state.packageModalMode = 'new';
    state.renewStudentId = null;

    var tpl = getActiveTemplate();
    document.getElementById('packageModalEyebrow').textContent = 'NEW STUDENT & PACKAGE';
    document.getElementById('packageModalTitle').textContent = '＋ 新建学员与首购课时包';
    document.getElementById('newStudentFields').classList.remove('hidden');
    document.getElementById('renewTargetBanner').classList.add('hidden');
    document.getElementById('btnSubmitPackage').textContent = '确认入账建档';

    document.getElementById('inputStudentName').value = '';
    document.getElementById('inputStudentPhone').value = '';
    document.getElementById('inputCourseTitle').value = tpl.defaultCourse;
    document.getElementById('inputPaidAmount').value = '3600';
    document.getElementById('inputRegularLessons').value = '12';
    document.getElementById('inputBonusLessons').value = '1';
    document.getElementById('inputExpiryDate').value = addMonthsToDateStr(6);

    updatePackageCalcPreview();
    openModal('packageModal');
  }

  function openRenewPackageModal(studentId) {
    var stu = findStudent(studentId);
    if (!stu) return;

    state.packageModalMode = 'renew';
    state.renewStudentId = studentId;

    document.getElementById('packageModalEyebrow').textContent = 'RENEW LESSON PACKAGE';
    document.getElementById('packageModalTitle').textContent = '续充 / 加购新课时包';
    document.getElementById('newStudentFields').classList.add('hidden');
    document.getElementById('renewTargetBanner').classList.remove('hidden');
    document.getElementById('renewStudentNameDisplay').textContent = stu.name;
    document.getElementById('btnSubmitPackage').textContent = '确认续充入账';

    document.getElementById('inputCourseTitle').value = stu.courseTitle + ' (续费包)';
    document.getElementById('inputPaidAmount').value = '3600';
    document.getElementById('inputRegularLessons').value = '12';
    document.getElementById('inputBonusLessons').value = '1';
    document.getElementById('inputExpiryDate').value = addMonthsToDateStr(6);

    updatePackageCalcPreview();
    openModal('packageModal');
  }

  function updatePackageCalcPreview() {
    var paid = Math.max(0, Number(document.getElementById('inputPaidAmount').value) || 0);
    var reg = Math.max(0, Number(document.getElementById('inputRegularLessons').value) || 0);
    var bonus = Math.max(0, Number(document.getElementById('inputBonusLessons').value) || 0);
    var total = roundHalf(reg + bonus);
    var unit = total > 0 ? (paid / total).toFixed(1) : '0.0';

    document.getElementById('previewTotalAdded').textContent = fmtLesson(total) + ' 节';
    document.getElementById('previewUnitPrice').textContent = '¥' + unit + ' / 节';
  }

  function handlePackageFormSubmit(e) {
    e.preventDefault();
    var courseTitle = document.getElementById('inputCourseTitle').value.trim();
    var paidAmount = Math.max(0, Number(document.getElementById('inputPaidAmount').value) || 0);
    var regularLessons = roundHalf(document.getElementById('inputRegularLessons').value);
    var bonusLessons = roundHalf(document.getElementById('inputBonusLessons').value);
    var expiryDate = document.getElementById('inputExpiryDate').value || addMonthsToDateStr(6);

    if (regularLessons <= 0) {
      showToast('正课节数需大于 0', 'cinnabar');
      return;
    }

    var pkgEntry = {
      id: 'pkg_' + Date.now(),
      title: courseTitle || '标准课时包',
      paidAmount: paidAmount,
      regularLessons: regularLessons,
      bonusLessons: bonusLessons,
      date: formatDateOnly(new Date()),
      expiryDate: expiryDate
    };

    if (state.packageModalMode === 'new') {
      if (!isLedgerProActive() && state.students.length >= MAX_FREE_STUDENTS) {
        closeModal('packageModal');
        openProUpgradeForCap();
        return;
      }
      var name = document.getElementById('inputStudentName').value.trim();
      var phone = document.getElementById('inputStudentPhone').value.trim();
      if (!name) {
        showToast('请填写学员姓名', 'cinnabar');
        document.getElementById('inputStudentName').focus();
        return;
      }

      var newStu = {
        id: 'stu_' + Date.now() + '_' + Math.random().toString(36).slice(2, 5),
        name: name,
        phone: phone,
        courseTitle: courseTitle || getActiveTemplate().defaultCourse,
        expiryDate: expiryDate,
        packages: [pkgEntry],
        records: []
      };

      state.students.unshift(newStu);
      saveStudents();
      closeModal('packageModal');
      playCrispChime();
      state.activeFilter = 'all';
      renderAll();
      showToast('已新建学员「' + name + '」并入账 ' + fmtLesson(regularLessons + bonusLessons) + ' 节', 'teal');
    } else {
      var target = findStudent(state.renewStudentId);
      if (!target) return;
      if (!Array.isArray(target.packages)) target.packages = [];
      target.packages.push(pkgEntry);
      target.courseTitle = courseTitle || target.courseTitle;
      target.expiryDate = expiryDate;

      saveStudents();
      closeModal('packageModal');
      playCrispChime();
      renderAll();
      syncStudentCloudPass(target, false);
      if (!document.getElementById('detailModal').classList.contains('hidden')) {
        renderDetailModalContent();
      }
      showToast(
        '已为「' + target.name + '」续充 ' + fmtLesson(regularLessons + bonusLessons) + ' 节课时！',
        'teal'
      );
    }
  }

  /* ------------------------------------------------------------------------
     13. 高清 Canvas 绘制免下载《学员课时核对凭证长图 PNG》
     ------------------------------------------------------------------------ */
  function wrapCanvasLines(ctx, text, maxWidth) {
    var chars = Array.from(String(text || ''));
    var lines = [];
    var cur = '';
    for (var i = 0; i < chars.length; i++) {
      var test = cur + chars[i];
      if (ctx.measureText(test).width > maxWidth && cur.length > 0) {
        lines.push(cur);
        cur = chars[i];
      } else {
        cur = test;
      }
    }
    if (cur) lines.push(cur);
    return lines.length > 0 ? lines : ['-'];
  }

  function drawRoundedRect(ctx, x, y, w, h, r) {
    var radius = Math.min(r, w / 2, h / 2);
    ctx.beginPath();
    ctx.moveTo(x + radius, y);
    ctx.arcTo(x + w, y, x + w, y + h, radius);
    ctx.arcTo(x + w, y + h, x, y + h, radius);
    ctx.arcTo(x, y + h, x, y, radius);
    ctx.arcTo(x, y, x + w, y, radius);
    ctx.closePath();
  }

  function loadSignatureImageAsync(dataUrl) {
    return new Promise(function (resolve) {
      if (!dataUrl) {
        resolve(null);
        return;
      }
      var img = new Image();
      img.onload = function () {
        resolve(img);
      };
      img.onerror = function () {
        resolve(null);
      };
      img.src = dataUrl;
    });
  }

  function openVoucherModal(studentId) {
    var stu = findStudent(studentId);
    if (!stu) return;

    showToast('正在排版生成高清防伪核对长图...', 'teal');

    var st = getStudentStats(stu);
    var recentRecords = (stu.records || []).slice(0, 8);

    // 预加载最近 8 条记录的手写签名图片，确保 Canvas 同步绘制 100% 清晰无遗漏
    Promise.all(
      recentRecords.map(function (r) {
        return loadSignatureImageAsync(r.signatureDataUrl);
      })
    ).then(function (sigImages) {
      var dataUrl = renderVoucherCanvasToPng(stu, st, recentRecords, sigImages);
      state.currentVoucherDataUrl = dataUrl;
      state.currentVoucherFilename =
        '课时核对凭证_' + stu.name.replace(/[^\w\u4e00-\u9fa5]/g, '') + '_' + formatDateOnly(new Date()) + '.png';

      var previewImg = document.getElementById('voucherPreviewImg');
      previewImg.src = dataUrl;
      playCrispChime();
      openModal('voucherModal');
    });
  }

  function renderVoucherCanvasToPng(stu, st, recentRecords, sigImages) {
    var W = 430;
    var dpr = 2; // 输出 860px 宽超清视网膜微信长图
    var measureCanvas = document.createElement('canvas');
    var mctx = measureCanvas.getContext('2d');
    mctx.font = '12px -apple-system, "PingFang SC", "Microsoft YaHei", sans-serif';

    // 预测量每条消课点评的折行高度
    var noteMaxW = 192;
    var preparedRows = recentRecords.map(function (rec, idx) {
      var lines = wrapCanvasLines(mctx, rec.note || '已完成当次课程学习', noteMaxW).slice(0, 3);
      var rowH = Math.max(62, 30 + lines.length * 16);
      return {
        rec: rec,
        lines: lines,
        rowH: rowH,
        sigImg: sigImages[idx]
      };
    });

    // 计算迷你集章点阵高度（每行10格）
    var totalDots = Math.min(Math.max(1, Math.ceil(st.totalLessons)), 40);
    var dotRows = Math.ceil(totalDots / 10);
    var stampMatrixBoxH = 44 + dotRows * 30;

    var lowTipH = st.isLow ? 38 : 0;
    var tableBodyH =
      preparedRows.length === 0
        ? 64
        : preparedRows.reduce(function (acc, item) {
            return acc + item.rowH;
          }, 0);

    var totalH = 126 + 132 + lowTipH + stampMatrixBoxH + 54 + tableBodyH + 108;

    var canvas = document.createElement('canvas');
    canvas.width = W * dpr;
    canvas.height = totalH * dpr;
    var ctx = canvas.getContext('2d');
    ctx.scale(dpr, dpr);

    // 1. 棉纸底色 + 账册内页
    ctx.fillStyle = '#F3ECE0';
    ctx.fillRect(0, 0, W, totalH);

    var cardX = 14;
    var cardY = 14;
    var cardW = W - 28;
    var cardH = totalH - 28;

    ctx.save();
    ctx.shadowColor = 'rgba(30, 35, 40, 0.08)';
    ctx.shadowBlur = 14;
    ctx.shadowOffsetY = 4;
    drawRoundedRect(ctx, cardX, cardY, cardW, cardH, 8);
    ctx.fillStyle = '#FAF6EE';
    ctx.fill();
    ctx.restore();

    ctx.strokeStyle = '#DCD2C0';
    ctx.lineWidth = 1;
    drawRoundedRect(ctx, cardX, cardY, cardW, cardH, 8);
    ctx.stroke();

    // 2. 顶部靛青线装抬头横幅
    var headerH = 104;
    ctx.save();
    drawRoundedRect(ctx, cardX, cardY, cardW, headerH, 8);
    ctx.clip();
    ctx.fillStyle = '#263B4D';
    ctx.fillRect(cardX, cardY, cardW, headerH);
    ctx.restore();

    ctx.fillStyle = '#DCD2C0';
    ctx.font = 'bold 11px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText(
      state.studio.studioName + ' · ' + state.studio.coachName,
      cardX + 18,
      cardY + 28
    );

    if (state.studio.isPro) {
      ctx.fillStyle = 'rgba(154, 120, 54, 0.35)';
      drawRoundedRect(ctx, cardX + cardW - 96, cardY + 14, 80, 20, 4);
      ctx.fill();
      ctx.fillStyle = '#F3E6CA';
      ctx.font = 'bold 10px -apple-system, "PingFang SC", sans-serif';
      ctx.fillText('实名存证版', cardX + cardW - 82, cardY + 28);
    }

    ctx.fillStyle = '#FAF6EE';
    ctx.font = 'bold 21px "Songti SC", "STSong", -apple-system, "PingFang SC", serif';
    ctx.fillText('学员课时核对凭证单', cardX + 18, cardY + 58);

    var now = new Date();
    var voucherNo = generateSerialNo(now);
    ctx.fillStyle = 'rgba(243, 236, 224, 0.78)';
    ctx.font = '10.5px monospace, -apple-system, sans-serif';
    ctx.fillText(
      'NO.' + voucherNo + '   ' + formatDateTime(now),
      cardX + 18,
      cardY + 84
    );

    // 3. 学员信息与三栏核心数据统计卡
    var curY = cardY + headerH + 16;
    ctx.fillStyle = '#1E2328';
    ctx.font = 'bold 16px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('学员：' + stu.name, cardX + 18, curY + 16);

    ctx.fillStyle = '#766F64';
    ctx.font = '11.5px -apple-system, "PingFang SC", sans-serif';
    ctx.textAlign = 'right';
    ctx.fillText('有效期至：' + (stu.expiryDate || '长期有效'), cardX + cardW - 18, curY + 16);
    ctx.textAlign = 'left';

    ctx.fillStyle = '#5A554C';
    ctx.font = '12px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('课程：' + stu.courseTitle, cardX + 18, curY + 36);

    curY += 48;
    var boxW = (cardW - 36 - 16) / 3;
    var metrics = [
      { label: '累计购入', val: fmtLesson(st.totalLessons) + ' 节', bg: '#F3ECE0', border: '#DCD2C0', color: '#1E2328' },
      { label: '已签字消课', val: fmtLesson(st.usedLessons) + ' 节', bg: '#FBF1EE', border: '#E4B8B0', color: '#B83227' },
      {
        label: '剩余可用',
        val: fmtLesson(st.remainingLessons) + ' 节',
        bg: st.isLow ? '#FBF1EE' : '#EEF2F5',
        border: st.isLow ? '#D99E96' : '#B8C7D4',
        color: st.isLow ? '#99251C' : '#263B4D'
      }
    ];

    metrics.forEach(function (m, idx) {
      var bx = cardX + 18 + idx * (boxW + 8);
      drawRoundedRect(ctx, bx, curY, boxW, 62, 10);
      ctx.fillStyle = m.bg;
      ctx.fill();
      ctx.strokeStyle = m.border;
      ctx.lineWidth = 1;
      ctx.stroke();

      ctx.fillStyle = '#64748b';
      ctx.font = '11px -apple-system, "PingFang SC", sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText(m.label, bx + boxW / 2, curY + 22);

      ctx.fillStyle = m.color;
      ctx.font = 'bold 18px -apple-system, "PingFang SC", sans-serif';
      ctx.fillText(m.val, bx + boxW / 2, curY + 47);
    });
    ctx.textAlign = 'left';
    curY += 74;

    // 低余量温馨续费提示条
    if (st.isLow) {
      drawRoundedRect(ctx, cardX + 18, curY, cardW - 36, 28, 5);
      ctx.fillStyle = '#F8F2E3';
      ctx.fill();
      ctx.strokeStyle = '#DDC28D';
      ctx.stroke();
      ctx.fillStyle = '#7E6027';
      ctx.font = 'bold 11px -apple-system, "PingFang SC", sans-serif';
      ctx.fillText('温馨提示：剩余课时已不足 3 节，可联系老师预约续课排期。', cardX + 26, curY + 18);
      curY += 38;
    }

    // 4. 可视化课时集章矩阵预览
    drawRoundedRect(ctx, cardX + 18, curY, cardW - 36, stampMatrixBoxH - 10, 11);
    ctx.fillStyle = '#fffdf8';
    ctx.fill();
    ctx.strokeStyle = '#eadfce';
    ctx.stroke();

    ctx.fillStyle = '#3E3A34';
    ctx.font = 'bold 11.5px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText(
      '课时集章核销进度（朱砂章=已消课，空心=待上）',
      cardX + 28,
      curY + 21
    );

    var dotStartX = cardX + 38;
    var dotStartY = curY + 43;
    var dotGapX = (cardW - 76) / 9;

    for (var dIdx = 0; dIdx < totalDots; dIdx++) {
      var col = dIdx % 10;
      var row = Math.floor(dIdx / 10);
      var cx = dotStartX + col * dotGapX;
      var cy = dotStartY + row * 30;

      ctx.beginPath();
      ctx.arc(cx, cy, 10.5, 0, Math.PI * 2);
      if (dIdx + 1 <= st.usedLessons) {
        ctx.fillStyle = 'rgba(184, 50, 39, 0.14)';
        ctx.fill();
        ctx.strokeStyle = '#B83227';
        ctx.lineWidth = 1.4;
        ctx.stroke();
        ctx.fillStyle = '#99251C';
        ctx.font = 'bold 9.5px "Songti SC", serif';
        ctx.textAlign = 'center';
        ctx.fillText('印', cx, cy + 3.5);
      } else if (dIdx < st.usedLessons && st.usedLessons < dIdx + 1) {
        ctx.fillStyle = 'rgba(184, 50, 39, 0.08)';
        ctx.fill();
        ctx.strokeStyle = '#B83227';
        ctx.setLineDash([2, 2]);
        ctx.stroke();
        ctx.setLineDash([]);
        ctx.fillStyle = '#99251C';
        ctx.font = 'bold 8.5px sans-serif';
        ctx.textAlign = 'center';
        ctx.fillText('0.5', cx, cy + 3);
      } else {
        ctx.fillStyle = '#FAF6EE';
        ctx.fill();
        ctx.strokeStyle = '#CFC5B2';
        ctx.lineWidth = 1;
        ctx.stroke();
        ctx.fillStyle = '#948C7F';
        ctx.font = '9px sans-serif';
        ctx.textAlign = 'center';
        ctx.fillText(String(dIdx + 1), cx, cy + 3);
      }
    }
    ctx.textAlign = 'left';
    curY += stampMatrixBoxH;

    // 5. 最近 8 次上课时间 + 课程点评 + 亲笔手写签名缩略图明细表
    ctx.fillStyle = '#1E2328';
    ctx.font = 'bold 13px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('最近上课签到与签名记录（' + preparedRows.length + ' 条）', cardX + 18, curY + 14);
    curY += 24;

    // 表头
    drawRoundedRect(ctx, cardX + 18, curY, cardW - 36, 24, 6);
    ctx.fillStyle = '#f1f5f9';
    ctx.fill();
    ctx.fillStyle = '#475569';
    ctx.font = 'bold 10.5px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('上课时间 / 扣课', cardX + 26, curY + 16);
    ctx.fillText('授课重点与作业', cardX + 118, curY + 16);
    ctx.fillText('亲笔签字确认', cardX + cardW - 92, curY + 16);
    curY += 26;

    if (preparedRows.length === 0) {
      ctx.fillStyle = '#94a3b8';
      ctx.font = '12px -apple-system, "PingFang SC", sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('暂未产生上课签到消课记录', W / 2, curY + 34);
      ctx.textAlign = 'left';
      curY += 60;
    } else {
      preparedRows.forEach(function (item) {
        var r = item.rec;
        var rh = item.rowH;
        var isLeave = Number(r.deduct) === 0;

        // 行底分隔虚线
        ctx.strokeStyle = '#e2e8f0';
        ctx.lineWidth = 1;
        ctx.beginPath();
        ctx.moveTo(cardX + 18, curY + rh);
        ctx.lineTo(cardX + cardW - 18, curY + rh);
        ctx.stroke();

        // 列1：日期 + 时间 + 扣课胶囊
        var datePart = String(r.timestamp || '').slice(0, 10);
        var timePart = String(r.timestamp || '').slice(11, 16);
        ctx.fillStyle = '#1e293b';
        ctx.font = 'bold 11px -apple-system, sans-serif';
        ctx.fillText(datePart, cardX + 22, curY + 19);
        ctx.fillStyle = '#64748b';
        ctx.font = '10.5px -apple-system, sans-serif';
        ctx.fillText(timePart, cardX + 22, curY + 34);

        drawRoundedRect(ctx, cardX + 22, curY + 40, 58, 16, 4);
        ctx.fillStyle = isLeave ? '#fffbeb' : '#fff1f2';
        ctx.fill();
        ctx.fillStyle = isLeave ? '#d97706' : '#e11d48';
        ctx.font = 'bold 9.5px -apple-system, "PingFang SC", sans-serif';
        ctx.fillText(isLeave ? '请假 0节' : '-' + fmtLesson(r.deduct) + ' 节', cardX + 28, curY + 51.5);

        // 列2：授课重点折行 + 流水号
        ctx.fillStyle = '#334155';
        ctx.font = '11.5px -apple-system, "PingFang SC", sans-serif';
        item.lines.forEach(function (ln, lIdx) {
          ctx.fillText(ln, cardX + 114, curY + 20 + lIdx * 15);
        });

        // 列3：手写签名框 + 签名缩略图
        var sigBoxX = cardX + cardW - 96;
        var sigBoxY = curY + Math.floor((rh - 40) / 2);
        drawRoundedRect(ctx, sigBoxX, sigBoxY, 76, 40, 6);
        ctx.fillStyle = '#fffdf8';
        ctx.fill();
        ctx.strokeStyle = '#e5d9c5';
        ctx.stroke();

        if (item.sigImg) {
          ctx.drawImage(item.sigImg, sigBoxX + 4, sigBoxY + 3, 68, 34);
        } else {
          ctx.fillStyle = '#94a3b8';
          ctx.font = '10px sans-serif';
          ctx.fillText('已签认', sigBoxX + 22, sigBoxY + 24);
        }

        curY += rh;
      });
    }

    // 6. 右下角工作室矿物朱砂防伪公章 + 底部声明
    var sealCenterX = cardX + cardW - 72;
    var sealCenterY = curY + 40;
    ctx.save();
    ctx.translate(sealCenterX, sealCenterY);
    ctx.rotate((-14 * Math.PI) / 180);
    ctx.globalAlpha = 0.88;

    ctx.strokeStyle = '#B83227';
    ctx.lineWidth = 2.6;
    ctx.beginPath();
    ctx.arc(0, 0, 36, 0, Math.PI * 2);
    ctx.stroke();

    ctx.lineWidth = 1;
    ctx.beginPath();
    ctx.arc(0, 0, 31, 0, Math.PI * 2);
    ctx.stroke();

    ctx.fillStyle = '#B83227';
    ctx.textAlign = 'center';
    ctx.font = 'bold 8px "Songti SC", serif';
    ctx.fillText((state.studio.sealText || '消课印章本').slice(0, 8), 0, -11);

    ctx.font = 'bold 12px "Songti SC", serif';
    ctx.fillText('已核对无误', 0, 4);

    ctx.font = 'bold 8px monospace';
    ctx.fillText(formatSealDate(now), 0, 17);
    ctx.restore();

    // 底部防伪文字
    ctx.fillStyle = '#64748b';
    ctx.font = 'bold 10.5px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('✓ 每次消课均由学员/家长当面手写签字盖章确认', cardX + 18, curY + 36);
    ctx.fillStyle = '#94a3b8';
    ctx.font = '10px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('由「消课印章本 PunchPass」生成 · 独立私教零抽成存证台账', cardX + 18, curY + 54);

    return canvas.toDataURL('image/png');
  }

  function downloadCurrentVoucherPng() {
    if (!state.currentVoucherDataUrl) return;
    var a = document.createElement('a');
    a.href = state.currentVoucherDataUrl;
    a.download = state.currentVoucherFilename;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    showToast('高清核对凭证 PNG 已保存，可直接发送微信', 'teal');
  }

  /* ------------------------------------------------------------------------
     14. 工作室抬头设置、JSON 备份导出导入、买断版解锁
     ------------------------------------------------------------------------ */
  function openStudioSettingsModal() {
    state.editingTemplateId = state.studio.templateId;
    renderModalTemplateGrid();
    populateStudioFormFromTemplate(state.editingTemplateId, false);
    openModal('studioModal');
  }

  function renderModalTemplateGrid() {
    var grid = document.getElementById('modalTemplateGrid');
    grid.innerHTML = INDUSTRY_TEMPLATES.map(function (t) {
      var cls = t.id === state.editingTemplateId ? 'tpl-select-card active' : 'tpl-select-card';
      return (
        '<button type="button" class="' +
        cls +
        '" data-pick-tpl="' +
        t.id +
        '">' +
        '  <strong>' +
        escapeHtml(t.label) +
        '</strong>' +
        '  <span>默认：' +
        escapeHtml(t.defaultStudio) +
        '</span>' +
        '</button>'
      );
    }).join('');
  }

  function populateStudioFormFromTemplate(tplId, overwriteNames) {
    var tpl =
      INDUSTRY_TEMPLATES.find(function (t) {
        return t.id === tplId;
      }) || INDUSTRY_TEMPLATES[0];

    if (overwriteNames) {
      document.getElementById('inputStudioName').value = tpl.defaultStudio;
      document.getElementById('inputCoachName').value = tpl.defaultCoach;
      document.getElementById('inputSealText').value = tpl.defaultSeal;
    } else {
      document.getElementById('inputStudioName').value = state.studio.studioName;
      document.getElementById('inputCoachName').value = state.studio.coachName;
      document.getElementById('inputSealText').value = state.studio.sealText || tpl.defaultSeal;
    }

    var tags =
      (state.studio.customTagsByTemplate && state.studio.customTagsByTemplate[tpl.id]) ||
      tpl.quickTags;
    document.getElementById('inputCustomTags').value = tags.join('\n');
  }

  function switchIndustryQuickly(tplId) {
    var tpl = INDUSTRY_TEMPLATES.find(function (t) {
      return t.id === tplId;
    });
    if (!tpl) return;

    // 若用户尚未自定义过其他名字（或正处于某个模板默认名字），同步切换工作室示范抬头
    var isUsingSomeDefault = INDUSTRY_TEMPLATES.some(function (item) {
      return item.defaultStudio === state.studio.studioName;
    });

    state.studio.templateId = tpl.id;
    if (isUsingSomeDefault) {
      state.studio.studioName = tpl.defaultStudio;
      state.studio.coachName = tpl.defaultCoach;
      state.studio.sealText = tpl.defaultSeal;
    }
    saveStudio();
    renderAll();
    showToast('已切换行业模板：' + tpl.label, 'teal');
  }

  function exportFullBackupJson() {
    var payload = {
      app: 'PunchPass-09-Lesson-Ledger',
      version: 1,
      exportedAt: formatDateTime(new Date()),
      studio: state.studio,
      students: state.students
    };
    var blob = new Blob([JSON.stringify(payload, null, 2)], {
      type: 'application/json;charset=utf-8'
    });
    var url = URL.createObjectURL(blob);
    var a = document.createElement('a');
    a.href = url;
    a.download = '消课印章本备份_' + formatDateOnly(new Date()) + '.json';
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    setTimeout(function () {
      URL.revokeObjectURL(url);
    }, 1000);
    showToast('全量账本 JSON 已导出保存', 'teal');
  }

  function handleImportBackupJson(file) {
    if (!file) return;
    var reader = new FileReader();
    reader.onload = function (ev) {
      try {
        var parsed = JSON.parse(String(ev.target.result || ''));
        if (!parsed || !Array.isArray(parsed.students)) {
          showToast('导入失败：JSON 文件格式不是有效的消课印章本备份', 'cinnabar');
          return;
        }
        if (parsed.studio && typeof parsed.studio === 'object') {
          var safeStudio = Object.assign({}, parsed.studio);
          delete safeStudio.isPro;
          state.studio = Object.assign(createDefaultStudio(), state.studio, safeStudio);
          saveStudio();
        }
        state.students = parsed.students.map(function (stu) {
          if (!stu || typeof stu !== 'object') return stu;
          if (Array.isArray(stu.records)) {
            stu.records = stu.records.map(function (rec) {
              if (!rec || typeof rec !== 'object') return rec;
              if (rec.signatureDataUrl) {
                rec.signatureDataUrl = isSafeSignatureDataUrl(rec.signatureDataUrl);
              }
              return rec;
            });
          }
          return stu;
        });
        saveStudents();
        closeModal('backupModal');
        playCrispChime();
        renderAll();
        showToast('已恢复 ' + state.students.length + ' 位学员全量课时与签字记录！', 'teal');
      } catch (_) {
        showToast('读取失败：JSON 文件已损坏或格式不正确', 'cinnabar');
      }
    };
    reader.readAsText(file, 'utf-8');
  }

  /* ------------------------------------------------------------------------
     15. 全局事件绑定
     ------------------------------------------------------------------------ */
  function bindEvents() {
    // 通用关闭 Modal 按钮 & 点击遮罩层关闭
    document.addEventListener('click', function (e) {
      var closeBtn = e.target.closest('[data-close]');
      if (closeBtn) {
        if (state.isCheckinAnimating) return;
        closeModal(closeBtn.getAttribute('data-close'));
        return;
      }
      if (e.target.classList && e.target.classList.contains('modal-backdrop')) {
        if (state.isCheckinAnimating) return;
        e.target.classList.add('hidden');
      }
    });

    // 顶部抬头、音效开关、买断弹窗、行业模板胶囊切换
    document.getElementById('btnOpenStudioModal').addEventListener('click', openStudioSettingsModal);

    document.getElementById('btnToggleSound').addEventListener('click', function () {
      state.studio.soundEnabled = !state.studio.soundEnabled;
      saveStudio();
      renderHeader();
      if (state.studio.soundEnabled) playCrispChime();
      showToast(state.studio.soundEnabled ? '已开启印章与落笔音效' : '已静音', 'teal');
    });

    document.getElementById('btnOpenProModal').addEventListener('click', function () {
      document.getElementById('proCtaLabel').textContent = state.studio.isPro
        ? '已解锁终身买断专业版（点击可查看权益）'
        : '立即体验解锁终身专业版 (¥68)';
      openModal('proModal');
    });

    document.getElementById('btnActivatePro').addEventListener('click', function () {
      state.studio.isPro = true;
      saveStudio();
      if (window.MatrixSDK) {
        try {
          localStorage.setItem('mfsdk_pro_09-lesson-ledger', '1');
          window.MatrixSDK._updateFabLabel && window.MatrixSDK._updateFabLabel();
          window.MatrixSDK.track('purchase_converted', { plan: 'tutor_lifetime_68' });
        } catch (_) {}
      }
      playStampSound();
      renderHeader();
      closeModal('proModal');
      showToast('已激活独立手艺人终身买断版，对账单认证已开启', 'teal');
    });

    document.getElementById('templateBar').addEventListener('click', function (e) {
      var chip = e.target.closest('[data-switch-tpl]');
      if (!chip) return;
      switchIndustryQuickly(chip.getAttribute('data-switch-tpl'));
    });

    // 仪表盘一键筛选待续费 & 筛选 Tab
    document.getElementById('btnQuickLowFilter').addEventListener('click', function () {
      state.activeFilter = state.activeFilter === 'low' ? 'all' : 'low';
      renderDashboardAndCounts();
      renderStudentList();
    });

    document.querySelectorAll('.filter-tab').forEach(function (tab) {
      tab.addEventListener('click', function () {
        state.activeFilter = tab.getAttribute('data-filter') || 'all';
        renderDashboardAndCounts();
        renderStudentList();
      });
    });

    // 搜索框与新建学员
    var searchInput = document.getElementById('studentSearchInput');
    var clearSearchBtn = document.getElementById('btnClearSearch');
    searchInput.addEventListener('input', function () {
      state.searchQuery = searchInput.value;
      clearSearchBtn.classList.toggle('hidden', !state.searchQuery);
      renderStudentList();
    });
    clearSearchBtn.addEventListener('click', function () {
      searchInput.value = '';
      state.searchQuery = '';
      clearSearchBtn.classList.add('hidden');
      renderStudentList();
    });

    document.getElementById('btnOpenNewStudent').addEventListener('click', openNewStudentModal);

    // 学员卡片动作委托
    document.getElementById('studentListContainer').addEventListener('click', function (e) {
      var actEl = e.target.closest('[data-action]');
      if (!actEl) return;
      var action = actEl.getAttribute('data-action');
      var stuId = actEl.getAttribute('data-id');
      if (action === 'checkin') {
        openCheckinModal(stuId);
      } else if (action === 'cloudpass') {
        var targetStu = findStudent(stuId);
        if (targetStu) syncStudentCloudPass(targetStu, true);
      } else if (action === 'voucher') {
        openVoucherModal(stuId);
      } else if (action === 'renew') {
        openRenewPackageModal(stuId);
      } else if (action === 'detail') {
        openDetailModal(stuId, false);
      }
    });

    // 签到消课单事件
    document.getElementById('deductOptionsGroup').addEventListener('click', function (e) {
      var pill = e.target.closest('.deduct-pill');
      if (!pill || state.isCheckinAnimating) return;
      state.selectedDeduct = Number(pill.getAttribute('data-deduct'));
      updateCheckinDeductUI();
    });

    document.getElementById('quickTagsContainer').addEventListener('click', function (e) {
      var chip = e.target.closest('.quick-tag-chip');
      if (!chip) return;
      var tag = chip.getAttribute('data-tag');
      var input = document.getElementById('checkinNoteInput');
      var cur = input.value.trim();
      if (cur.indexOf(tag) === -1) {
        input.value = cur ? cur + '；' + tag : tag;
      }
      chip.classList.add('picked');
    });

    document.getElementById('btnClearSig').addEventListener('click', function () {
      if (!state.isCheckinAnimating) clearSignaturePad(true);
    });
    document.getElementById('btnUndoSig').addEventListener('click', function () {
      if (!state.isCheckinAnimating) undoSignatureStroke();
    });
    document.getElementById('btnConfirmStamp').addEventListener('click', handleConfirmCheckinStamp);

    // 学员详情页动作
    document.getElementById('btnDetailCheckin').addEventListener('click', function () {
      var id = state.detailStudentId;
      closeModal('detailModal');
      openCheckinModal(id);
    });
    document.getElementById('btnDetailExportVoucher').addEventListener('click', function () {
      openVoucherModal(state.detailStudentId);
    });
    document.getElementById('btnDetailRenew').addEventListener('click', function () {
      openRenewPackageModal(state.detailStudentId);
    });
    document.getElementById('btnDetailCloudPass').addEventListener('click', function () {
      var stu = findStudent(state.detailStudentId);
      if (stu) syncStudentCloudPass(stu, true);
    });
    document.getElementById('btnCopyCloudPass').addEventListener('click', copyActiveCloudPassShareText);

    // 点击集章卡中的某个红章格子，检视对应签字与评语
    document.getElementById('stampGridContainer').addEventListener('click', function (e) {
      var cell = e.target.closest('.stamp-cell[data-rec-id]');
      if (!cell) return;
      var recId = cell.getAttribute('data-rec-id');
      var slotIdx = cell.getAttribute('data-slot-idx');
      var stu = findStudent(state.detailStudentId);
      if (!stu) return;
      var rec = (stu.records || []).find(function (r) {
        return r.id === recId;
      });
      if (!rec) return;

      document.querySelectorAll('#stampGridContainer .stamp-cell').forEach(function (c) {
        c.classList.remove('selected');
      });
      cell.classList.add('selected');

      var bar = document.getElementById('stampInspectBar');
      bar.classList.remove('hidden');
      bar.innerHTML =
        '<div class="sib-info">' +
        '  <strong>第 #' +
        pad2(Number(slotIdx)) +
        ' 格印章 · ' +
        escapeHtml(rec.timestamp) +
        ' (扣 ' +
        fmtLesson(rec.deduct) +
        ' 节)</strong>' +
        '  <span>' +
        escapeHtml(rec.note) +
        '</span>' +
        '</div>' +
        (isSafeSignatureDataUrl(rec.signatureDataUrl)
          ? '<img class="sib-sig-img" src="' + isSafeSignatureDataUrl(rec.signatureDataUrl) + '" alt="当次亲笔签字" />'
          : '');
    });

    // 详情页撤销最新一条误操作消课记录 & 删除学员档案
    document.getElementById('detailTimelineContainer').addEventListener('click', function (e) {
      var revokeBtn = e.target.closest('[data-revoke-rec]');
      if (!revokeBtn) return;
      var recId = revokeBtn.getAttribute('data-revoke-rec');
      var stu = findStudent(state.detailStudentId);
      if (!stu) return;
      if (!window.confirm('确认撤销该条最新签到消课记录吗？已扣课时将自动退回学员余额。')) return;
      stu.records = (stu.records || []).filter(function (r) {
        return r.id !== recId;
      });
      saveStudents();
      renderAll();
      renderDetailModalContent();
      syncStudentCloudPass(stu, false);
      showToast('已撤销该条消课记录，课时余额已退回并同步云端', 'teal');
    });

    document.getElementById('btnDeleteStudent').addEventListener('click', function () {
      var stu = findStudent(state.detailStudentId);
      if (!stu) return;
      if (!window.confirm('确定要删除学员「' + stu.name + '」的全部课包与签字流水吗？建议先导出备份。')) {
        return;
      }
      state.students = state.students.filter(function (s) {
        return s.id !== stu.id;
      });
      saveStudents();
      closeModal('detailModal');
      renderAll();
      showToast('已删除学员档案：' + stu.name);
    });

    // 凭证 PNG 下载
    document.getElementById('btnDownloadVoucherPng').addEventListener('click', downloadCurrentVoucherPng);

    // 建档/续课表单联动
    ['inputPaidAmount', 'inputRegularLessons', 'inputBonusLessons'].forEach(function (id) {
      document.getElementById(id).addEventListener('input', updatePackageCalcPreview);
    });
    document.querySelectorAll('.expiry-quick-btns [data-months]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        var m = Number(btn.getAttribute('data-months')) || 6;
        document.getElementById('inputExpiryDate').value = addMonthsToDateStr(m);
      });
    });
    document.getElementById('packageForm').addEventListener('submit', handlePackageFormSubmit);

    // 工作室设置保存
    document.getElementById('modalTemplateGrid').addEventListener('click', function (e) {
      var card = e.target.closest('[data-pick-tpl]');
      if (!card) return;
      state.editingTemplateId = card.getAttribute('data-pick-tpl');
      renderModalTemplateGrid();
      populateStudioFormFromTemplate(state.editingTemplateId, true);
    });

    document.getElementById('studioForm').addEventListener('submit', function (e) {
      e.preventDefault();
      var sName = document.getElementById('inputStudioName').value.trim();
      var cName = document.getElementById('inputCoachName').value.trim();
      var sealTxt = document.getElementById('inputSealText').value.trim();
      var customLines = document
        .getElementById('inputCustomTags')
        .value.split('\n')
        .map(function (s) {
          return s.trim();
        })
        .filter(Boolean);

      if (!sName || !cName) {
        showToast('请完整填写工作室名称与老师称呼', 'cinnabar');
        return;
      }

      state.studio.templateId = state.editingTemplateId;
      state.studio.studioName = sName;
      state.studio.coachName = cName;
      state.studio.sealText = sealTxt || '消课印章本存证';
      if (customLines.length > 0) {
        state.studio.customTagsByTemplate[state.editingTemplateId] = customLines;
      }

      saveStudio();
      closeModal('studioModal');
      playCrispChime();
      renderAll();
      showToast('工作室抬头与快捷评语已更新', 'teal');
    });

    // 备份导入导出 & 重置预置演示数据
    document.getElementById('btnOpenBackupModal').addEventListener('click', function () {
      openModal('backupModal');
    });
    document.getElementById('btnExportJson').addEventListener('click', exportFullBackupJson);
    document.getElementById('inputImportJson').addEventListener('change', function (e) {
      var file = e.target.files && e.target.files[0];
      if (file) handleImportBackupJson(file);
      e.target.value = '';
    });

    document.getElementById('btnResetDemoData').addEventListener('click', function () {
      if (
        !window.confirm(
          '确定要恢复开箱预置的 5 位典型演示学员台账吗？当前本地修改将被覆盖（如需保留请先导出 JSON 备份）。'
        )
      ) {
        return;
      }
      state.studio = createDefaultStudio();
      state.students = createSeedStudents();
      state.activeFilter = 'all';
      state.searchQuery = '';
      document.getElementById('studentSearchInput').value = '';
      saveStudio();
      saveStudents();
      playCrispChime();
      renderAll();
      showToast('已恢复 5 位预置演示学员与手写签字流水', 'teal');
    });

    window.addEventListener('resize', function () {
      if (!document.getElementById('checkinModal').classList.contains('hidden')) {
        resizeSignatureCanvas();
      }
    });
  }

  /* ------------------------------------------------------------------------
     16. 🔗 学员免安装实时云核对链接 (MatrixSDK.saveRoom) & 增长漏斗初始化
     ------------------------------------------------------------------------ */
  var SEED_PASS_MAP = {
    stu_zhixia: 'PASS88',
    stu_jiashu: 'PASS10',
    stu_chenmo: 'PASS22',
    stu_zhou: 'PASS33',
    stu_wanqing: 'PASS55'
  };

  function ensureStudentPassCode(stu) {
    if (!stu) return 'PASS88';
    if (stu.cloudPassCode) return stu.cloudPassCode;
    if (SEED_PASS_MAP[stu.id]) {
      stu.cloudPassCode = SEED_PASS_MAP[stu.id];
    } else if (stu.name === '林知夏') {
      stu.cloudPassCode = 'PASS88';
    } else {
      var chars = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
      var suffix = '';
      for (var i = 0; i < 4; i++) {
        suffix += chars.charAt(Math.floor(Math.random() * chars.length));
      }
      stu.cloudPassCode = 'PASS' + suffix;
    }
    saveStudents();
    return stu.cloudPassCode;
  }

  function buildStudentLedgerSnapshot(stu) {
    var st = getStudentStats(stu);
    var passCode = ensureStudentPassCode(stu);
    return {
      passCode: passCode,
      studioName: state.studio.studioName || '独立私教工作室',
      instructor: state.studio.coachName || '主理老师',
      studentName: stu.name,
      courseName: stu.courseTitle,
      expiryDate: stu.expiryDate || '长期有效',
      totalLessons: st.totalLessons,
      usedLessons: st.usedLessons,
      remainingLessons: st.remainingLessons,
      updatedAt: formatDateTime(new Date()),
      records: (stu.records || []).slice(0, 15).map(function (r) {
        return {
          date: r.timestamp,
          deduct: r.deduct,
          note: r.note,
          signed: Boolean(r.signatureDataUrl),
          serialNo: r.serialNo || ''
        };
      })
    };
  }

  function populateCloudPassModalUI(stu, passCode, version, isOffline) {
    var st = getStudentStats(stu);
    var relHref = '../../portal/pass.html?code=' + encodeURIComponent(passCode);
    var fullUrl = relHref;
    try {
      fullUrl = new URL(relHref, window.location.href).href;
    } catch (_) {}

    state.activeCloudPassShare = {
      studentName: stu.name,
      courseName: stu.courseTitle,
      remaining: fmtLesson(st.remainingLessons),
      used: fmtLesson(st.usedLessons),
      total: fmtLesson(st.totalLessons),
      passCode: passCode,
      url: fullUrl
    };

    var pillEl = document.getElementById('cloudPassStatusPill');
    if (isOffline) {
      pillEl.className = 'cph-status-pill is-offline';
      pillEl.textContent = '离线预览模式 · 待连接云端后生效';
    } else {
      pillEl.className = 'cph-status-pill';
      pillEl.textContent = '已实时同步云端 · 版本 v' + (version || 1);
    }

    document.getElementById('cloudPassCodeBadge').textContent = passCode;
    document.getElementById('cloudPassStudentTitle').textContent =
      stu.name + ' · ' + stu.courseTitle;
    document.getElementById('cloudPassLessonsSummary').textContent =
      '累计购课 ' +
      fmtLesson(st.totalLessons) +
      ' 节 · 已消 ' +
      fmtLesson(st.usedLessons) +
      ' 节 · 剩余可用 ' +
      fmtLesson(st.remainingLessons) +
      ' 节';
    document.getElementById('cloudPassUrlInput').value = fullUrl;
    document.getElementById('btnOpenCloudPassPreview').href = relHref;
    document.getElementById('btnOpenCloudPassPreview').textContent =
      '预览免安装云核对页 (pass.html?code=' + passCode + ') ↗';
  }

  async function syncStudentCloudPass(stu, shouldOpenModal) {
    if (!stu) return;
    var passCode = ensureStudentPassCode(stu);
    var snapshot = buildStudentLedgerSnapshot(stu);
    var instructorName = state.studio.coachName || '主理老师';

    try {
      if (passCode === 'PASS88') {
        if (shouldOpenModal) {
          populateCloudPassModalUI(stu, passCode, 1, false);
          playCrispChime();
          openModal('cloudPassModal');
          showToast('示例核对码【PASS88】为公开只读预览；新增学员将自动分配独立可写核对码。', 'teal');
        }
        return;
      }
      if (!window.MatrixSDK || typeof window.MatrixSDK.saveRoom !== 'function') {
        throw new Error('MatrixSDK unavailable');
      }
      var res = await window.MatrixSDK.saveRoom(passCode, snapshot, instructorName);
      if (!res || res.ok === false) {
        if (shouldOpenModal) {
          populateCloudPassModalUI(stu, passCode, (res && res.version) || 1, true);
          openModal('cloudPassModal');
          showToast(
            res && res.status === 403
              ? '示例核对码【' + passCode + '】为只读预览，未写入云端。'
              : '云端同步暂未成功：' + ((res && res.error) || '已保留本机账本'),
            'cinnabar'
          );
        }
        return;
      }
      if (shouldOpenModal) {
        populateCloudPassModalUI(stu, passCode, res && res.version, false);
        playCrispChime();
        openModal('cloudPassModal');
        showToast('已生成并同步云核对码【' + passCode + '】', 'teal');
      }
    } catch (err) {
      if (shouldOpenModal) {
        populateCloudPassModalUI(stu, passCode, 1, true);
        openModal('cloudPassModal');
        showToast('当前为离线模式，已生成本地预览链接（联网后同步云端）', 'cinnabar');
      }
    }
  }

  function copyActiveCloudPassShareText() {
    var info = state.activeCloudPassShare;
    if (!info) return;
    var shareText =
      '【' +
      (state.studio.studioName || '课时核对卡') +
      ' · 实时课时核对】\n' +
      '学员：' +
      info.studentName +
      '（' +
      info.courseName +
      '）\n' +
      '当前进度：已消 ' +
      info.used +
      ' / ' +
      info.total +
      ' 节，剩余可用 ' +
      info.remaining +
      ' 节\n' +
      '专属核对码：' +
      info.passCode +
      '\n打开以下链接核对最新集章流水：\n' +
      info.url;

    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard
        .writeText(shareText)
        .then(function () {
          playCrispChime();
          showToast('核对链接与课时摘要已复制，可直接发给家长', 'teal');
        })
        .catch(function () {
          fallbackSelectCopy();
        });
    } else {
      fallbackSelectCopy();
    }

    function fallbackSelectCopy() {
      var input = document.getElementById('cloudPassUrlInput');
      if (input) {
        input.focus();
        input.select();
        try {
          document.execCommand('copy');
          showToast('云核对链接已复制到剪贴板', 'teal');
        } catch (_) {
          showToast('请长按上方链接框手动复制', 'teal');
        }
      }
    }
  }

  function initMatrixGrowthSDK() {
    if (!window.MatrixSDK) return;
    window.MatrixSDK.init({
      appId: '09-lesson-ledger',
      appName: '消课印章本 PunchPass',
      accent: '#263B4D',
      showFloatingPill: false,
      quizSteps: [
        {
          kicker: 'STEP 1 / 3 · 课时对账痛点',
          title: '独立私教记课时，哪件事最容易造成误会？',
          sub: '聊天记录刷屏快，纸本也容易漏记请假顺延',
          options: [
            '家长突然问「怎么只剩 2 节了」，当场翻聊天记录',
            '纸质签到本忘带或弄丢，月底不好算课消',
            '教培 SaaS 年费贵还要抽成，逼家长装小程序'
          ]
        },
        {
          kicker: 'STEP 2 / 3 · 续费信任感',
          title: '提醒学员续课时，哪种凭证更体面？',
          sub: '带当面亲笔签字和日期红章的账页最让人放心',
          options: [
            '只发文字「还剩 2 节请续费」太生硬',
            '没有当面签字存证，两节连上或请假容易记混',
            '家长不想关注第三方公众号才能查余额'
          ]
        },
        {
          kicker: 'STEP 3 / 3 · 启用棉纸账册',
          title: '你最想先跑通哪一步？',
          sub: '已备好压感手写签字板、朱砂印章和云核对页',
          options: [
            '下课递手机当面签字，咚一声盖章消课',
            '生成免安装云核对链接发给家长随时查',
            '自动统计本月课消和 ≤3 节待续费名单'
          ]
        }
      ],
      planA: {
        title: '3 天免费体验独立名师版',
        priceDesc: '0% 平台抽成 · 3 天免费试用，之后 ¥88/年',
        cta: '开始 3 天免费体验 →'
      },
      planB: {
        title: '¥68 独立手艺人终身买断',
        priceDesc: '一次买断 · 无限学员 · 专属朱砂篆章 · 实时云核对',
        cta: '¥68 终身买断永久零抽成 →'
      },
      onProActivated: function () {
        state.studio.isPro = true;
        saveStudio();
        playStampSound();
        renderHeader();
        closeModal('proModal');
        showToast('已激活 PunchPass 独立手艺人终身专业版', 'teal');
      }
    });

    if (window.MatrixSDK.isPro() && !state.studio.isPro) {
      state.studio.isPro = true;
      saveStudio();
    }
  }

  /* ------------------------------------------------------------------------
     17. 启动入口
     ------------------------------------------------------------------------ */
  function bootstrap() {
    loadState();
    initMatrixGrowthSDK();
    initSignaturePad();
    bindEvents();
    renderAll();
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', bootstrap);
  } else {
    bootstrap();
  }
})();
