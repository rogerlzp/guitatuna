(function () {
  "use strict";

  /* ==================== WebAudio 合成音效引擎 ==================== */
  const SOUND_STORAGE_KEY = "im9_06_sound";

  class SoundEngine {
    constructor() {
      this.ctx = null;
      this.reverbNode = null;
      this.wetGain = null;
      this.enabled = localStorage.getItem(SOUND_STORAGE_KEY) !== "0";
      this.lastPlayMap = {};
    }

    unlock() {
      if (!this.enabled) return;
      if (!this.ctx) {
        const AC = window.AudioContext || window.webkitAudioContext;
        if (AC) {
          this.ctx = new AC();
          if (this.ctx && typeof this.ctx.createConvolver === "function") {
            const len = Math.max(128, Math.floor(this.ctx.sampleRate * 0.022));
            const ir = this.ctx.createBuffer(1, len, this.ctx.sampleRate);
            const data = ir.getChannelData(0);
            for (let i = 0; i < len; i++) {
              data[i] = (Math.random() * 2 - 1) * Math.exp(-i / (len * 0.28));
            }
            this.reverbNode = this.ctx.createConvolver();
            this.reverbNode.buffer = ir;
            this.wetGain = this.ctx.createGain();
            this.wetGain.gain.value = 0.08;
            this.reverbNode.connect(this.wetGain);
            this.wetGain.connect(this.ctx.destination);
          }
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
      const pJitter = 1 + (Math.random() * 0.08 - 0.04);
      const gJitter = 1 + (Math.random() * 0.12 - 0.06);
      const osc = this.ctx.createOscillator();
      const gain = this.ctx.createGain();
      osc.type = type || "sine";
      osc.frequency.setValueAtTime(Math.max(24, freqStart * pJitter), t0);
      if (freqEnd && freqEnd !== freqStart) {
        osc.frequency.exponentialRampToValueAtTime(Math.max(24, freqEnd * pJitter), t0 + duration);
      }
      gain.gain.setValueAtTime(0.0001, t0);
      gain.gain.linearRampToValueAtTime(gainVal * gJitter, t0 + Math.min(0.012, duration * 0.25));
      gain.gain.exponentialRampToValueAtTime(0.0001, t0 + duration);
      osc.connect(gain);
      gain.connect(this.ctx.destination);
      if (this.reverbNode) gain.connect(this.reverbNode);
      osc.start(t0);
      osc.stop(t0 + duration + 0.02);
    }

    _noise(duration, filterFreq, filterType, gainVal, delaySec) {
      if (!this.ctx) return;
      const t0 = this.ctx.currentTime + (delaySec || 0);
      const pJitter = 1 + (Math.random() * 0.08 - 0.04);
      const gJitter = 1 + (Math.random() * 0.12 - 0.06);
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
      filter.frequency.setValueAtTime((filterFreq || 1200) * pJitter, t0);
      const gain = this.ctx.createGain();
      gain.gain.setValueAtTime(gainVal * gJitter, t0);
      gain.gain.exponentialRampToValueAtTime(0.0001, t0 + duration);
      src.connect(filter);
      filter.connect(gain);
      gain.connect(this.ctx.destination);
      if (this.reverbNode) gain.connect(this.reverbNode);
      src.start(t0);
      src.stop(t0 + duration + 0.02);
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

    // 键帽咔哒瞬态 (2ms@3.2kHz) + 实木桌面落格轻响 (165→92Hz) + ±4% 音高微扰
    playSnap() {
      if (!this._canPlay("snap", 30)) return;
      const pj = 0.96 + Math.random() * 0.08;
      this._noise(0.018, 3200 * pj, "bandpass", 0.09, 0);
      this._tone(165 * pj, 92 * pj, 0.045, "triangle", 0.13, 0);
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

    playEvolve() {
      if (!this._canPlay("evolve", 120)) return;
      const seq = [523.25, 659.25, 783.99, 1046.5, 1318.5, 1567.98];
      for (let i = 0; i < seq.length; i++) {
        this._tone(seq[i], seq[i] * 1.05, 0.19, "triangle", 0.13, i * 0.055);
      }
    }

    playReport() {
      if (!this._canPlay("report", 80)) return;
      this._tone(660, 880, 0.09, "sine", 0.08, 0);
    }
  }

  const Catalog = window.DeskCatalog;
  const Sim = window.DeskSim;

  window.DeskAudio = new SoundEngine();
  window.WEAPONS_ORDER = Catalog.WEAPONS_ORDER;
  window.SHOP_POOL_ORDER = Catalog.SHOP_POOL_ORDER;
  window.WEAPONS_DB = Catalog.WEAPONS_DB;
  window.TAGS_DB = Catalog.TAGS_DB;
  window.RARITIES_DB = Catalog.RARITIES_DB;
  window.EVOLUTION_RECIPES = Catalog.EVOLUTION_RECIPES;
  window.TAG_SYNERGIES = Catalog.TAG_SYNERGIES;
  window.LINK_SYNERGY_DOCS = Catalog.LINK_SYNERGY_DOCS;
  window.ROLES_DB = Catalog.ROLES_DB;
  window.ROLES_ORDER = Catalog.ROLES_ORDER;
  window.TIER_INFO = Catalog.TIER_INFO;
  window.ENEMIES_DB = Catalog.ENEMIES_DB;
  window.PERKS_DB = Catalog.PERKS_DB;
  window.SPONSOR_ADS = Catalog.SPONSOR_ADS;
  window.GACHA_RATES = Catalog.GACHA_RATES;
  window.CORP_RANKS = Catalog.CORP_RANKS;
  window.TALENTS_DB = Catalog.TALENTS_DB;
  window.MetaHelper = Catalog.MetaHelper;
  window.GridMath = {
    getRotatedCells: Sim.getRotatedCells,
    isRotatable: Sim.isRotatable,
    getShapeBounds: Sim.getShapeBounds,
    getHubCell: Sim.getHubCell,
    getItemOccupiedCoords: Sim.getItemOccupiedCoords,
    findEvolutionRecipe: Sim.findEvolutionRecipe,
    findEvolutionPair: Sim.findEvolutionPair,
    getAmericanoSpeedBonus: Sim.getAmericanoSpeedBonus,
    getChargerDmgBonus: Sim.getChargerDmgBonus,
    getLuckyCatPayout: Sim.getLuckyCatPayout,
    getEconomyWavePayout: Sim.getEconomyWavePayout,
    computeSynergyBundle: Sim.computeSynergyBundle,
    computeSynergies: Sim.computeSynergies,
    findMergePair: Sim.findMergePair,
    solveSmartLayout: Sim.solveSmartLayout,
    buildWavePlan: Sim.buildWavePlan
  };
})();
