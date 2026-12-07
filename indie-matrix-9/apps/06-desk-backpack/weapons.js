(function () {
  "use strict";

  /* ==================== WebAudio 合成音效引擎 ==================== */
  const SOUND_STORAGE_KEY = "im9_06_sound";

  class SoundEngine {
    constructor() {
      this.ctx = null;
      this.enabled = localStorage.getItem(SOUND_STORAGE_KEY) !== "0";
      this.lastPlayMap = {};
    }

    unlock() {
      if (!this.enabled) return;
      if (!this.ctx) {
        const AC = window.AudioContext || window.webkitAudioContext;
        if (AC) {
          this.ctx = new AC();
        }
      }
      if (this.ctx && this.ctx.state === "suspended") {
        this.ctx.resume().catch(function () {});
      }
    }

    toggle() {
      this.enabled = !this.enabled;
      try {
        localStorage.setItem(SOUND_STORAGE_KEY, this.enabled ? "1" : "0");
      } catch (e) {}
      if (this.enabled) {
        this.unlock();
        this.playSnap();
      }
      return this.enabled;
    }

    _canPlay(tag, minGapMs) {
      if (!this.enabled) return false;
      this.unlock();
      if (!this.ctx) return false;
      const now = performance.now();
      if (this.lastPlayMap[tag] && now - this.lastPlayMap[tag] < minGapMs) {
        return false;
      }
      this.lastPlayMap[tag] = now;
      return true;
    }

    _tone(freqStart, freqEnd, duration, type, gainVal, delaySec) {
      if (!this.ctx) return;
      const t0 = this.ctx.currentTime + (delaySec || 0);
      const osc = this.ctx.createOscillator();
      const gain = this.ctx.createGain();
      osc.type = type || "sine";
      osc.frequency.setValueAtTime(Math.max(24, freqStart), t0);
      if (freqEnd && freqEnd !== freqStart) {
        osc.frequency.exponentialRampToValueAtTime(Math.max(24, freqEnd), t0 + duration);
      }
      gain.gain.setValueAtTime(0.0001, t0);
      gain.gain.linearRampToValueAtTime(gainVal, t0 + Math.min(0.012, duration * 0.25));
      gain.gain.exponentialRampToValueAtTime(0.0001, t0 + duration);
      osc.connect(gain);
      gain.connect(this.ctx.destination);
      osc.start(t0);
      osc.stop(t0 + duration + 0.015);
    }

    _noise(duration, filterFreq, filterType, gainVal, delaySec) {
      if (!this.ctx) return;
      const t0 = this.ctx.currentTime + (delaySec || 0);
      const sampleCount = Math.max(256, Math.floor(this.ctx.sampleRate * duration));
      const buffer = this.ctx.createBuffer(1, sampleCount, this.ctx.sampleRate);
      const data = buffer.getChannelData(0);
      for (let i = 0; i < sampleCount; i++) {
        data[i] = (Math.random() * 2 - 1) * Math.pow(1 - i / sampleCount, 1.5);
      }
      const src = this.ctx.createBufferSource();
      src.buffer = buffer;
      const filter = this.ctx.createBiquadFilter();
      filter.type = filterType || "bandpass";
      filter.frequency.setValueAtTime(filterFreq || 1200, t0);
      const gain = this.ctx.createGain();
      gain.gain.setValueAtTime(gainVal, t0);
      gain.gain.exponentialRampToValueAtTime(0.0001, t0 + duration);
      src.connect(filter);
      filter.connect(gain);
      gain.connect(this.ctx.destination);
      src.start(t0);
      src.stop(t0 + duration + 0.01);
    }

    // 合成升阶清脆升调音（等级越高和弦越华丽）
    playMerge(newLevel) {
      if (!this._canPlay("merge", 40)) return;
      const baseMul = 1 + (newLevel - 2) * 0.12;
      const notes = [523.25, 659.25, 783.99, 1046.5];
      if (newLevel >= 4) notes.push(1318.5);
      if (newLevel >= 5) notes.push(1567.98);
      for (let i = 0; i < notes.length; i++) {
        this._tone(notes[i] * baseMul, notes[i] * baseMul * 1.03, 0.16, "triangle", 0.13, i * 0.048);
      }
    }

    // 冰美式发射噗噗声
    playAmericano() {
      if (!this._canPlay("americano", 75)) return;
      this._tone(580, 220, 0.065, "sine", 0.08, 0);
      this._tone(360, 720, 0.055, "sine", 0.065, 0.032);
    }

    // 青轴键盘普通敲击与暴击声
    playKeyShot() {
      if (!this._canPlay("keyshot", 68)) return;
      this._noise(0.025, 2800, "highpass", 0.055, 0);
      this._tone(1650, 920, 0.03, "square", 0.035, 0);
    }

    playKeyCrit() {
      if (!this._canPlay("keycrit", 55)) return;
      this._noise(0.038, 3200, "highpass", 0.11, 0);
      this._tone(2400, 1180, 0.045, "square", 0.075, 0);
      this._tone(987.77, 1480, 0.09, "triangle", 0.085, 0.018);
    }

    // 金币叮当声
    playCoin() {
      if (!this._canPlay("coin", 45)) return;
      this._tone(1318.5, 1318.5, 0.08, "sine", 0.09, 0);
      this._tone(1975.5, 1975.5, 0.16, "triangle", 0.1, 0.055);
    }

    // 平底锅回旋与护盾音
    playPan() {
      if (!this._canPlay("pan", 120)) return;
      this._tone(330, 510, 0.12, "triangle", 0.08, 0);
      this._tone(660, 880, 0.11, "sine", 0.055, 0.05);
    }

    // 仙人掌毒刺发射
    playCactus() {
      if (!this._canPlay("cactus", 95)) return;
      this._tone(840, 1380, 0.055, "sine", 0.05, 0);
    }

    // 降噪耳机声波震退低音炮
    playHeadphones() {
      if (!this._canPlay("headphones", 150)) return;
      this._tone(175, 54, 0.22, "sine", 0.13, 0);
      this._tone(350, 120, 0.16, "triangle", 0.06, 0.02);
    }

    // 暴走打印机 A4 炸弹爆炸
    playExplosion() {
      if (!this._canPlay("explosion", 90)) return;
      this._noise(0.22, 420, "lowpass", 0.16, 0);
      this._tone(130, 36, 0.2, "sawtooth", 0.1, 0);
    }

    // 放置吸附与旋转与解锁
    playSnap() {
      if (!this._canPlay("snap", 30)) return;
      this._tone(420, 640, 0.055, "triangle", 0.08, 0);
    }

    playRotate() {
      if (!this._canPlay("rotate", 35)) return;
      this._tone(520, 760, 0.05, "sine", 0.075, 0);
    }

    playUnlock() {
      if (!this._canPlay("unlock", 40)) return;
      this._tone(587.33, 880, 0.1, "triangle", 0.1, 0);
      this._tone(880, 1174.66, 0.14, "triangle", 0.11, 0.065);
    }

    playError() {
      if (!this._canPlay("error", 90)) return;
      this._tone(210, 145, 0.12, "sawtooth", 0.075, 0);
    }

    playBossWarn() {
      if (!this._canPlay("bosswarn", 300)) return;
      this._tone(440, 220, 0.24, "sawtooth", 0.11, 0);
      this._tone(440, 220, 0.28, "sawtooth", 0.12, 0.26);
    }

    playVictory() {
      if (!this._canPlay("victory", 200)) return;
      const seq = [523.25, 659.25, 783.99, 1046.5, 1318.5];
      for (let i = 0; i < seq.length; i++) {
        this._tone(seq[i], seq[i], 0.16, "triangle", 0.11, i * 0.065);
      }
    }

    playGacha(isTen) {
      if (!this._canPlay("gacha", 120)) return;
      const notes = isTen
        ? [523.25, 659.25, 783.99, 1046.5, 1318.5, 1567.98, 2093.0]
        : [587.33, 880, 1174.66, 1760];
      for (let i = 0; i < notes.length; i++) {
        this._tone(notes[i], notes[i] * 1.04, 0.15, "triangle", 0.11, i * 0.052);
      }
    }

    playPromote() {
      if (!this._canPlay("promote", 120)) return;
      const seq = [440, 554.37, 659.25, 880, 1108.73];
      for (let i = 0; i < seq.length; i++) {
        this._tone(seq[i], seq[i] * 1.02, 0.17, "sine", 0.12, i * 0.06);
      }
    }
  }

  /* ==================== 8 种打工人异形神装定义 ==================== */
  const WEAPONS_ORDER = [
    "americano",
    "keyboard",
    "pan",
    "cactus",
    "headphones",
    "printer",
    "luckycat",
    "charger"
  ];

  const WEAPONS_DB = {
    americano: {
      id: "americano",
      name: "冰美式浓缩",
      shortName: "冰美式",
      emoji: "☕",
      shapeLabel: "1×1 单格",
      cells: [[0, 0]],
      price: 10,
      cooldown: 0.78,
      baseDamage: 11,
      critRate: 0.08,
      color: "#38bdf8",
      role: "attack_synergy",
      desc: "高频3连散射提神冰弹；羁绊：上下左右相邻装备攻速+20%！"
    },
    keyboard: {
      id: "keyboard",
      name: "青轴机械键盘",
      shortName: "青轴键盘",
      emoji: "⌨️",
      shapeLabel: "1×2 横条",
      cells: [[0, 0], [0, 1]],
      price: 16,
      cooldown: 0.62,
      baseDamage: 18,
      critRate: 0.36,
      pierce: 2,
      color: "#60a5fa",
      role: "attack",
      desc: "高速发射键帽穿透弹幕（可穿透2只怪），自带36%超高暴击率！"
    },
    pan: {
      id: "pan",
      name: "不粘甩锅盾",
      shortName: "甩锅盾",
      emoji: "🍳",
      shapeLabel: "2×2 方块",
      cells: [[0, 0], [0, 1], [1, 0], [1, 1]],
      price: 24,
      cooldown: 1.85,
      baseDamage: 28,
      critRate: 0.12,
      shieldGain: 10,
      color: "#34d399",
      role: "attack_shield",
      desc: "投出回旋平底锅横扫全场AOE，每次出锅为工位恢复护盾值！"
    },
    cactus: {
      id: "cactus",
      name: "防辐射仙人掌",
      shortName: "仙人掌",
      emoji: "🌵",
      shapeLabel: "1×1 单格",
      cells: [[0, 0]],
      price: 11,
      cooldown: 0.92,
      baseDamage: 10,
      poisonDps: 9,
      critRate: 0.1,
      color: "#4ade80",
      role: "attack_dot",
      desc: "发射自动追踪毒刺，命中叠加4秒防辐射剧毒持续掉血！"
    },
    headphones: {
      id: "headphones",
      name: "降噪耳机力场",
      shortName: "降噪耳机",
      emoji: "🎧",
      shapeLabel: "L型 3格",
      cells: [[0, 0], [1, 0], [1, 1]],
      price: 20,
      cooldown: 1.65,
      baseDamage: 22,
      critRate: 0.12,
      slowFactor: 0.45,
      knockback: 34,
      color: "#c084fc",
      role: "control",
      desc: "释放重低音声波震退圈，大范围减速45%并强力震退近身怪！"
    },
    printer: {
      id: "printer",
      name: "暴走打印机",
      shortName: "打印机",
      emoji: "🖨️",
      shapeLabel: "2×1 竖条",
      cells: [[0, 0], [1, 0]],
      price: 18,
      cooldown: 1.72,
      baseDamage: 36,
      blastRadius: 62,
      critRate: 0.15,
      color: "#fb923c",
      role: "aoe",
      desc: "向怪群密集处投掷巨型A4纸炸弹，引发大范围爆破伤害！"
    },
    luckycat: {
      id: "luckycat",
      name: "摸鱼招财猫",
      shortName: "招财猫",
      emoji: "🧧",
      shapeLabel: "1×1 单格",
      cells: [[0, 0]],
      price: 14,
      cooldown: 2.4,
      baseDamage: 0,
      goldPerWave: 18,
      color: "#fbbf24",
      role: "economy",
      desc: "不参与攻击，每波迎战结束额外产出丰厚加班补贴金币！"
    },
    charger: {
      id: "charger",
      name: "氮化镓快充头",
      shortName: "快充头",
      emoji: "🔋",
      shapeLabel: "1×1 单格",
      cells: [[0, 0]],
      price: 15,
      cooldown: 2.0,
      baseDamage: 0,
      rowColDmgBonus: 0.3,
      color: "#facc15",
      role: "synergy",
      desc: "百瓦超频核心！使同行或同列所有武器的伤害提升 +30%！"
    }
  };

  const TIER_INFO = {
    1: { name: "普通", color: "#94a3b8", dmgMul: 1 },
    2: { name: "精良", color: "#34d399", dmgMul: 2 },
    3: { name: "稀有蓝", color: "#60a5fa", dmgMul: 4 },
    4: { name: "史诗紫", color: "#c084fc", dmgMul: 8 },
    5: { name: "传说金", color: "#fde047", dmgMul: 16 }
  };

  /* ==================== 网格多联骨牌几何与羁绊计算 ==================== */
  function rotateCellsOnce(cells) {
    // 顺时针 90 度：(r, c) -> (c, -r) 并归一化到 (0,0)
    const raw = cells.map(function (pt) {
      return [pt[1], -pt[0]];
    });
    let minR = Infinity;
    let minC = Infinity;
    for (let i = 0; i < raw.length; i++) {
      if (raw[i][0] < minR) minR = raw[i][0];
      if (raw[i][1] < minC) minC = raw[i][1];
    }
    const norm = raw.map(function (pt) {
      return [pt[0] - minR, pt[1] - minC];
    });
    norm.sort(function (a, b) {
      return a[0] !== b[0] ? a[0] - b[0] : a[1] - b[1];
    });
    return norm;
  }

  function getRotatedCells(typeId, rotation) {
    const def = WEAPONS_DB[typeId];
    let cells = def.cells.map(function (c) {
      return [c[0], c[1]];
    });
    const steps = ((rotation || 0) % 4 + 4) % 4;
    for (let s = 0; s < steps; s++) {
      cells = rotateCellsOnce(cells);
    }
    return cells;
  }

  function cellsSignature(cells) {
    return cells
      .map(function (c) {
        return c[0] + "," + c[1];
      })
      .join("|");
  }

  function isRotatable(typeId) {
    const c0 = getRotatedCells(typeId, 0);
    const c1 = getRotatedCells(typeId, 1);
    return cellsSignature(c0) !== cellsSignature(c1);
  }

  function getShapeBounds(cells) {
    let maxR = 0;
    let maxC = 0;
    for (let i = 0; i < cells.length; i++) {
      if (cells[i][0] > maxR) maxR = cells[i][0];
      if (cells[i][1] > maxC) maxC = cells[i][1];
    }
    return { rows: maxR + 1, cols: maxC + 1 };
  }

  function getHubCell(cells) {
    // 选择相邻连接数最多的格子作为图标中心（对 L 型自动定位拐角格！）
    const set = {};
    for (let i = 0; i < cells.length; i++) {
      set[cells[i][0] + "," + cells[i][1]] = true;
    }
    let best = cells[0];
    let bestScore = -1;
    const dirs = [
      [-1, 0],
      [1, 0],
      [0, -1],
      [0, 1]
    ];
    for (let i = 0; i < cells.length; i++) {
      const r = cells[i][0];
      const c = cells[i][1];
      let neighbors = 0;
      for (let d = 0; d < dirs.length; d++) {
        if (set[r + dirs[d][0] + "," + (c + dirs[d][1])]) neighbors++;
      }
      if (neighbors > bestScore) {
        bestScore = neighbors;
        best = cells[i];
      }
    }
    return best;
  }

  function getItemOccupiedCoords(item) {
    const rel = getRotatedCells(item.type, item.rotation || 0);
    return rel.map(function (pt) {
      return [item.r + pt[0], item.c + pt[1]];
    });
  }

  function getAmericanoSpeedBonus(level, perks, meta) {
    const baseByLevel = [0, 0.2, 0.28, 0.38, 0.5, 0.65];
    const base = baseByLevel[level] || 0.2;
    const coffeeLv = (meta && meta.talents && meta.talents.coffee_aura) || 0;
    const starLv = (meta && meta.weaponStars && meta.weaponStars.americano) || 1;
    const metaExtra = coffeeLv * 0.08 + (starLv - 1) * 0.03;
    const mul = perks && perks.doubleAmericano ? 2 : 1;
    return (base + metaExtra) * mul;
  }

  function getChargerDmgBonus(level, perks, meta) {
    const baseByLevel = [0, 0.3, 0.45, 0.65, 0.9, 1.25];
    const base = baseByLevel[level] || 0.3;
    const starLv = (meta && meta.weaponStars && meta.weaponStars.charger) || 1;
    const extra =
      (perks && perks.superCharger ? 0.25 * perks.superCharger : 0) + (starLv - 1) * 0.06;
    return base + extra;
  }

  function getLuckyCatPayout(level, perks, meta) {
    const table = [0, 18, 36, 72, 140, 280];
    const raw = table[level] || 18;
    const starLv = (meta && meta.weaponStars && meta.weaponStars.luckycat) || 1;
    const starMul = 1 + (starLv - 1) * 0.2;
    const mul = 1 + (perks && perks.goldBoost ? perks.goldBoost * 0.35 : 0);
    return Math.round(raw * mul * starMul);
  }

  // 计算背包内所有已放置武器的实时羁绊加成（融合局外职级晋升与盲盒神装阶位）
  function computeSynergies(items, perks, meta) {
    const cellOwner = {};
    const itemCoords = {};
    const statsById = {};
    const rankObj = getCorpRankInfo(meta);
    const rankGlobalDmg = rankObj.globalDmgBonus || 0;

    for (let i = 0; i < items.length; i++) {
      const it = items[i];
      const coords = getItemOccupiedCoords(it);
      itemCoords[it.id] = coords;
      for (let k = 0; k < coords.length; k++) {
        cellOwner[coords[k][0] + "," + coords[k][1]] = it.id;
      }
      statsById[it.id] = {
        speedBonus: 0,
        dmgBonus: ((perks && perks.globalDmg) ? perks.globalDmg : 0) + rankGlobalDmg,
        americanoLinks: 0,
        chargerLinks: 0
      };
    }

    const dirs = [
      [-1, 0],
      [1, 0],
      [0, -1],
      [0, 1]
    ];

    for (let i = 0; i < items.length; i++) {
      const src = items[i];
      if (src.type === "americano") {
        const bonus = getAmericanoSpeedBonus(src.level, perks, meta);
        const coords = itemCoords[src.id];
        const touchedIds = {};
        for (let cIdx = 0; cIdx < coords.length; cIdx++) {
          const r = coords[cIdx][0];
          const c = coords[cIdx][1];
          for (let d = 0; d < dirs.length; d++) {
            const nr = r + dirs[d][0];
            const nc = c + dirs[d][1];
            const targetId = cellOwner[nr + "," + nc];
            if (targetId && targetId !== src.id && !touchedIds[targetId]) {
              touchedIds[targetId] = true;
              statsById[targetId].speedBonus += bonus;
              statsById[targetId].americanoLinks += 1;
            }
          }
        }
      } else if (src.type === "charger") {
        const bonus = getChargerDmgBonus(src.level, perks, meta);
        const srcCoords = itemCoords[src.id];
        const cr = srcCoords[0][0];
        const cc = srcCoords[0][1];
        for (let j = 0; j < items.length; j++) {
          const dst = items[j];
          if (dst.id === src.id) continue;
          const dstCoords = itemCoords[dst.id];
          let aligned = false;
          for (let k = 0; k < dstCoords.length; k++) {
            if (dstCoords[k][0] === cr || dstCoords[k][1] === cc) {
              aligned = true;
              break;
            }
          }
          if (aligned) {
            statsById[dst.id].dmgBonus += bonus;
            statsById[dst.id].chargerLinks += 1;
          }
        }
      }
    }

    return statsById;
  }

  // 智能理包求解器：检测可二合一合成项 + 搜索更高羁绊与整洁空位的最优排布
  function findMergePair(items) {
    for (let i = 0; i < items.length; i++) {
      for (let j = i + 1; j < items.length; j++) {
        if (
          items[i].type === items[j].type &&
          items[i].level === items[j].level &&
          items[i].level < 5
        ) {
          return [items[i], items[j]];
        }
      }
    }
    return null;
  }

  function evaluateLayoutScore(placedList, unlockedGrid, perks, meta) {
    const syn = computeSynergies(placedList, perks, meta);
    let score = 0;
    const occupied = {};

    for (let i = 0; i < placedList.length; i++) {
      const it = placedList[i];
      const def = WEAPONS_DB[it.type];
      const tierMul = TIER_INFO[it.level].dmgMul;
      const metaMul = getWeaponMetaMul(it.type, meta);
      const st = syn[it.id];
      if (def.baseDamage > 0) {
        const basePower = (def.baseDamage * tierMul * metaMul) / def.cooldown;
        score += basePower * (1 + st.speedBonus) * (1 + st.dmgBonus);
      }
      const coords = getItemOccupiedCoords(it);
      for (let k = 0; k < coords.length; k++) {
        occupied[coords[k][0] + "," + coords[k][1]] = true;
      }
    }

    // 鼓励留出连续的 2x2 与 1x2 空槽，方便放入新装备（强迫症整齐度加分！）
    let freeAdjPairs = 0;
    let free2x2 = 0;
    for (let r = 0; r < 5; r++) {
      for (let c = 0; c < 5; c++) {
        if (!unlockedGrid[r][c] || occupied[r + "," + c]) continue;
        if (c + 1 < 5 && unlockedGrid[r][c + 1] && !occupied[r + "," + (c + 1)]) {
          freeAdjPairs++;
        }
        if (r + 1 < 5 && unlockedGrid[r + 1][c] && !occupied[r + 1 + "," + c]) {
          freeAdjPairs++;
        }
        if (
          r + 1 < 5 &&
          c + 1 < 5 &&
          unlockedGrid[r][c + 1] &&
          unlockedGrid[r + 1][c] &&
          unlockedGrid[r + 1][c + 1] &&
          !occupied[r + "," + (c + 1)] &&
          !occupied[r + 1 + "," + c] &&
          !occupied[r + 1 + "," + (c + 1)]
        ) {
          free2x2++;
        }
      }
    }
    score += freeAdjPairs * 1.8 + free2x2 * 6.5;
    return score;
  }

  function solveSmartLayout(unlockedGrid, items, perks, meta) {
    if (!items || items.length === 0) return null;
    const currentScore = evaluateLayoutScore(items, unlockedGrid, perks, meta);

    // 按占地格子数从大到小排序，优先摆放大件异形装备，最后摆放 1x1 羁绊挂件
    const sorted = items.slice().sort(function (a, b) {
      const ca = WEAPONS_DB[a.type].cells.length;
      const cb = WEAPONS_DB[b.type].cells.length;
      if (cb !== ca) return cb - ca;
      return b.level - a.level;
    });

    const board = [
      [false, false, false, false, false],
      [false, false, false, false, false],
      [false, false, false, false, false],
      [false, false, false, false, false],
      [false, false, false, false, false]
    ];

    let bestLayout = null;
    let bestScore = currentScore + 0.5;
    let visitedNodes = 0;
    const MAX_NODES = 2200;
    const working = [];

    function dfs(idx) {
      if (visitedNodes > MAX_NODES) return;
      visitedNodes++;

      if (idx === sorted.length) {
        const sc = evaluateLayoutScore(working, unlockedGrid, perks, meta);
        if (sc > bestScore) {
          bestScore = sc;
          bestLayout = working.map(function (w) {
            return {
              id: w.id,
              type: w.type,
              level: w.level,
              r: w.r,
              c: w.c,
              rotation: w.rotation,
              investedGold: w.investedGold
            };
          });
        }
        return;
      }

      const item = sorted[idx];
      const rotOptions = [];
      const seenSig = {};
      for (let rot = 0; rot < 4; rot++) {
        const cells = getRotatedCells(item.type, rot);
        const sig = cellsSignature(cells);
        if (!seenSig[sig]) {
          seenSig[sig] = true;
          rotOptions.push({ rot: rot, cells: cells });
        }
      }

      for (let ro = 0; ro < rotOptions.length; ro++) {
        const cells = rotOptions[ro].cells;
        const rot = rotOptions[ro].rot;
        for (let r = 0; r < 5; r++) {
          for (let c = 0; c < 5; c++) {
            let ok = true;
            for (let k = 0; k < cells.length; k++) {
              const nr = r + cells[k][0];
              const nc = c + cells[k][1];
              if (nr < 0 || nr >= 5 || nc < 0 || nc >= 5 || !unlockedGrid[nr][nc] || board[nr][nc]) {
                ok = false;
                break;
              }
            }
            if (!ok) continue;

            for (let k = 0; k < cells.length; k++) {
              board[r + cells[k][0]][c + cells[k][1]] = true;
            }
            working.push({
              id: item.id,
              type: item.type,
              level: item.level,
              r: r,
              c: c,
              rotation: rot,
              investedGold: item.investedGold
            });

            dfs(idx + 1);

            working.pop();
            for (let k = 0; k < cells.length; k++) {
              board[r + cells[k][0]][c + cells[k][1]] = false;
            }
            if (visitedNodes > MAX_NODES) return;
          }
        }
      }
    }

    dfs(0);
    return bestLayout
      ? { layout: bestLayout, oldScore: currentScore, newScore: bestScore }
      : null;
  }

  /* ==================== 职场怪物图鉴与波次配置 ==================== */
  const ENEMIES_DB = {
    doc: {
      id: "doc",
      name: "临时改稿小怪",
      emoji: "📄",
      hp: 42,
      speed: 26,
      radius: 13,
      damage: 10,
      gold: 3,
      color: "#e2e8f0"
    },
    bug: {
      id: "bug",
      name: "祖传乱码Bug",
      emoji: "🐛",
      hp: 26,
      speed: 56,
      radius: 11,
      damage: 8,
      gold: 3,
      dasher: true,
      color: "#f43f5e"
    },
    voice: {
      id: "voice",
      name: "连环夺命语音",
      emoji: "📞",
      hp: 64,
      speed: 24,
      radius: 15,
      damage: 12,
      gold: 4,
      splitter: true,
      color: "#4ade80"
    },
    voice_mini: {
      id: "voice_mini",
      name: "60秒未读语音",
      emoji: "💬",
      hp: 20,
      speed: 46,
      radius: 9.5,
      damage: 5,
      gold: 1,
      color: "#86efac"
    },
    ppt: {
      id: "ppt",
      name: "画饼PPT精",
      emoji: "📊",
      hp: 115,
      speed: 19,
      radius: 16,
      damage: 16,
      gold: 6,
      color: "#fb923c"
    },
    boss: {
      id: "boss",
      name: "周五晚八点紧急需求王",
      emoji: "👹",
      hp: 780,
      speed: 14,
      radius: 26,
      damage: 34,
      gold: 45,
      isBoss: true,
      color: "#ef4444"
    }
  };

  function buildWavePlan(waveNum) {
    const isBossWave = waveNum % 5 === 0;
    const hpScale = Math.pow(1.24, waveNum - 1) * (waveNum > 10 ? 1 + (waveNum - 10) * 0.14 : 1);
    const list = [];

    const totalNormal = Math.min(54, 9 + waveNum * 4);
    for (let i = 0; i < totalNormal; i++) {
      let type = "doc";
      const roll = (i * 37 + waveNum * 13) % 100;
      if (waveNum >= 2 && roll < 28) {
        type = "bug";
      } else if (waveNum >= 3 && roll >= 28 && roll < 50) {
        type = "voice";
      } else if (waveNum >= 4 && roll >= 50 && roll < 64) {
        type = "ppt";
      }
      const interval = Math.max(0.28, 0.92 - waveNum * 0.045);
      list.push({
        type: type,
        delay: i * interval + (type === "bug" ? 0.15 : 0),
        hpScale: hpScale
      });
    }

    if (isBossWave) {
      const bossScale = waveNum === 5 ? 1 : waveNum === 10 ? 2.55 : Math.pow(1.32, waveNum - 5);
      list.push({
        type: "boss",
        delay: Math.min(5.5, totalNormal * 0.25),
        hpScale: bossScale
      });
    }

    list.sort(function (a, b) {
      return a.delay - b.delay;
    });
    return {
      wave: waveNum,
      isBossWave: isBossWave,
      spawns: list,
      clearGold: 16 + waveNum * 4 + (isBossWave ? 22 : 0)
    };
  }

  /* ==================== 职场肉鸽词条池（三选一） ==================== */
  const PERKS_DB = [
    {
      id: "crit_master",
      icon: "💥",
      title: "键盘侠暴击觉醒",
      desc: "全员暴击率 +25%，暴击伤害倍率额外 +35%！",
      apply: function (perks) {
        perks.bonusCrit = (perks.bonusCrit || 0) + 0.25;
        perks.bonusCritDmg = (perks.bonusCritDmg || 0) + 0.35;
      }
    },
    {
      id: "double_americano",
      icon: "🧊",
      title: "双倍冰美式续命",
      desc: "冰美式羁绊效果翻倍（相邻攻速提升至2倍），且每次额外多散射2颗冰弹！",
      once: true,
      apply: function (perks) {
        perks.doubleAmericano = true;
      }
    },
    {
      id: "extra_pierce",
      icon: "⚡",
      title: "颗粒度穿透对齐",
      desc: "所有直射弹幕的穿透/弹射次数 +1，群怪清理效率飙升！",
      apply: function (perks) {
        perks.bonusPierce = (perks.bonusPierce || 0) + 1;
      }
    },
    {
      id: "shop_discount",
      icon: "🏷️",
      title: "行政内购折扣卡",
      desc: "商店刷新费用永久减半（最低1金币），且立即补贴 +22 金币！",
      once: true,
      apply: function (perks, state) {
        perks.shopDiscount = true;
        if (state) state.gold += 22;
      }
    },
    {
      id: "super_charger",
      icon: "🔌",
      title: "百瓦氮化镓超频",
      desc: "氮化镓快充头的同行同列伤害加成额外提升 +25%，全体武器伤害 +10%！",
      apply: function (perks) {
        perks.superCharger = (perks.superCharger || 0) + 1;
        perks.globalDmg = (perks.globalDmg || 0) + 0.1;
      }
    },
    {
      id: "shield_master",
      icon: "🛡️",
      title: "资深甩锅防御学",
      desc: "每波迎战自带 35 点初始护盾，且不粘甩锅盾护盾回复量 +60%！",
      apply: function (perks) {
        perks.startShield = (perks.startShield || 0) + 35;
        perks.shieldBoost = (perks.shieldBoost || 0) + 0.6;
      }
    },
    {
      id: "toxic_spread",
      icon: "☠️",
      title: "防辐射绿植传染",
      desc: "仙人掌毒刺持续伤害提升 +75%，中毒怪物阵亡时溅射周围毒伤！",
      apply: function (perks) {
        perks.poisonBoost = (perks.poisonBoost || 0) + 0.75;
        perks.poisonExplode = true;
      }
    },
    {
      id: "bass_field",
      icon: "🎧",
      title: "主动降噪结界",
      desc: "降噪耳机力场范围扩大 +35%，震退距离提升 +40%！",
      apply: function (perks) {
        perks.bassBoost = (perks.bassBoost || 0) + 0.35;
      }
    },
    {
      id: "a4_storm",
      icon: "🖨️",
      title: "经费燃烧A4轰炸",
      desc: "暴走打印机爆炸范围 +35%，全体装备攻击速度额外 +12%！",
      apply: function (perks) {
        perks.blastBoost = (perks.blastBoost || 0) + 0.35;
        perks.globalSpeed = (perks.globalSpeed || 0) + 0.12;
      }
    },
    {
      id: "overtime_subsidy",
      icon: "🧧",
      title: "三倍加班补贴令",
      desc: "立即领取 +35 金币，且招财猫与每波结算金币产出 +35%！",
      apply: function (perks, state) {
        perks.goldBoost = (perks.goldBoost || 0) + 1;
        if (state) state.gold += 35;
      }
    }
  ];

  const SPONSOR_ADS = [
    { icon: "🪑", slogan: "「护腰大师人体工学椅」连打十波需求腰不酸！" },
    { icon: "🧴", slogan: "「霸王防脱生姜洗发露」守护每一根程序员秀发！" },
    { icon: "☕", slogan: "「超浓冻干冰美式」一秒提神，Bug自动退散！" },
    { icon: "💆", slogan: "「颈椎脉冲按摩仪」带薪摸鱼必备解压神器！" }
  ];

  /* ==================== 海彼式 Hybrid-Casual 局外职级晋升 & 茶水间盲盒配置 ==================== */
  const CORP_RANKS = [
    { id: "intern", idx: 0, name: "实习生", icon: "🌱", minLv: 0, globalDmgBonus: 0, badgeColor: "#94a3b8" },
    { id: "specialist", idx: 1, name: "专员", icon: "💼", minLv: 3, globalDmgBonus: 0.1, badgeColor: "#34d399" },
    { id: "expert", idx: 2, name: "资深专家", icon: "🎖️", minLv: 8, globalDmgBonus: 0.22, badgeColor: "#60a5fa" },
    { id: "director", idx: 3, name: "部门总监", icon: "👑", minLv: 15, globalDmgBonus: 0.38, badgeColor: "#c084fc" },
    { id: "partner", idx: 4, name: "摸鱼合伙人", icon: "🐉", minLv: 22, globalDmgBonus: 0.6, badgeColor: "#fde047" }
  ];

  const TALENTS_DB = [
    {
      id: "init_gold",
      icon: "💰",
      name: "开局启动经费",
      maxLv: 5,
      costs: [15, 25, 40, 60, 85],
      shortEffect: function (lv) {
        return "开局初始金币 +" + lv * 30;
      },
      desc: "每升1级，开局初始金币永久 +30（点亮当场立即发放 +30💰）！"
    },
    {
      id: "max_shield",
      icon: "🛡️",
      name: "工位防弹隔断",
      maxLv: 5,
      costs: [15, 25, 40, 60, 85],
      shortEffect: function (lv) {
        return "护盾上限 +" + lv * 35 + "% · 防线HP +" + lv * 15;
      },
      desc: "大幅提升工位最大护盾上限与最大SAN防线血量，每波开战额外获赠初始护盾！"
    },
    {
      id: "crit_dmg",
      icon: "💥",
      name: "全体暴伤觉醒",
      maxLv: 5,
      costs: [18, 30, 45, 65, 90],
      shortEffect: function (lv) {
        return "全体暴伤 +" + lv * 25 + "% · 暴击 +" + lv * 3 + "%";
      },
      desc: "永久提升背包内所有武器的暴击伤害倍率与暴击触发率，字字暴击秒Boss！"
    },
    {
      id: "lucky_merge",
      icon: "⚡",
      name: "二合一越级跳阶",
      maxLv: 5,
      costs: [20, 35, 55, 80, 110],
      shortEffect: function (lv) {
        return "二合一跳级率 " + lv * 10 + "%";
      },
      desc: "二合一升阶时有概率触发越级晋升，直接连跳2阶（如Lv.1合成直出Lv.3稀有蓝）！"
    },
    {
      id: "coffee_aura",
      icon: "☕",
      name: "特浓咖啡光环",
      maxLv: 5,
      costs: [18, 30, 45, 65, 90],
      shortEffect: function (lv) {
        return "冰美式攻速光环 +" + lv * 8 + "%";
      },
      desc: "永久强化「冰美式浓缩」对上下左右相邻神装的攻速加成光环！"
    },
    {
      id: "free_refresh",
      icon: "🔄",
      name: "免费商店刷新",
      maxLv: 5,
      costs: [15, 28, 42, 62, 88],
      shortEffect: function (lv) {
        return "每局免费刷新 " + lv + " 次";
      },
      desc: "每局开战获赠 0 金币免费刷新商店次数，且每次击败 Boss 波额外恢复 1 次！"
    }
  ];

  function getTotalTalentLevels(meta) {
    if (!meta || !meta.talents) return 0;
    let sum = 0;
    for (let i = 0; i < TALENTS_DB.length; i++) {
      sum += meta.talents[TALENTS_DB[i].id] || 0;
    }
    return sum;
  }

  function getCorpRankInfo(meta) {
    const totalLv = getTotalTalentLevels(meta);
    let cur = CORP_RANKS[0];
    let next = null;
    for (let i = 0; i < CORP_RANKS.length; i++) {
      if (totalLv >= CORP_RANKS[i].minLv) {
        cur = CORP_RANKS[i];
        next = CORP_RANKS[i + 1] || null;
      }
    }
    return {
      current: cur,
      next: next,
      totalLv: totalLv,
      globalDmgBonus: cur.globalDmgBonus
    };
  }

  function getWeaponMetaStar(typeId, meta) {
    if (!meta || !meta.weaponStars) return 1;
    return Math.max(1, meta.weaponStars[typeId] || 1);
  }

  function getWeaponMetaMul(typeId, meta) {
    const star = getWeaponMetaStar(typeId, meta);
    return 1 + (star - 1) * 0.22;
  }

  function getShardCostForNextStar(currentStar) {
    if (currentStar >= 10) return 999;
    return currentStar * 3;
  }

  function calcMetaPower(meta) {
    const totalTal = getTotalTalentLevels(meta);
    let totalStars = 0;
    for (let i = 0; i < WEAPONS_ORDER.length; i++) {
      totalStars += getWeaponMetaStar(WEAPONS_ORDER[i], meta);
    }
    return 100 + totalTal * 45 + (totalStars - 8) * 60;
  }

  window.DeskAudio = new SoundEngine();
  window.WEAPONS_ORDER = WEAPONS_ORDER;
  window.WEAPONS_DB = WEAPONS_DB;
  window.TIER_INFO = TIER_INFO;
  window.ENEMIES_DB = ENEMIES_DB;
  window.PERKS_DB = PERKS_DB;
  window.SPONSOR_ADS = SPONSOR_ADS;
  window.CORP_RANKS = CORP_RANKS;
  window.TALENTS_DB = TALENTS_DB;
  window.MetaHelper = {
    getTotalTalentLevels: getTotalTalentLevels,
    getCorpRankInfo: getCorpRankInfo,
    getWeaponMetaStar: getWeaponMetaStar,
    getWeaponMetaMul: getWeaponMetaMul,
    getShardCostForNextStar: getShardCostForNextStar,
    calcMetaPower: calcMetaPower
  };
  window.GridMath = {
    getRotatedCells: getRotatedCells,
    isRotatable: isRotatable,
    getShapeBounds: getShapeBounds,
    getHubCell: getHubCell,
    getItemOccupiedCoords: getItemOccupiedCoords,
    getAmericanoSpeedBonus: getAmericanoSpeedBonus,
    getChargerDmgBonus: getChargerDmgBonus,
    getLuckyCatPayout: getLuckyCatPayout,
    computeSynergies: computeSynergies,
    findMergePair: findMergePair,
    solveSmartLayout: solveSmartLayout,
    buildWavePlan: buildWavePlan
  };
})();
