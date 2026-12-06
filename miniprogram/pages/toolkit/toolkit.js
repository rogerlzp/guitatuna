const app = getApp();

const TIME_SIGS = [
  { label: "4/4", beats: 4 },
  { label: "3/4", beats: 3 },
  { label: "6/8", beats: 6 },
];

Page({
  data: {
    bpm: 90,
    sigIdx: 0,
    timeSig: "4/4",
    beatsArray: [1, 2, 3, 4],
    metroPlaying: false,
    currentBeat: 1,

    dictInst: "guitar",
    displayedChords: [],

    blitzRunning: false,
    blitzSeconds: 30,
    blitzCount: 0,
    blitzTarget: "C",
    bestBlitzScore: 0,
  },

  onLoad() {
    this.metroTimer = null;
    this.blitzTimer = null;
    this.tapTimestamps = [];
    const savedBest = wx.getStorageSync("gt_best_blitz") || 0;
    this.setData({ bestBlitzScore: savedBest });
    this.refreshChordDictionary();
  },

  onHide() {
    this.stopMetronome();
    this.stopBlitz();
  },

  onUnload() {
    this.stopMetronome();
    this.stopBlitz();
  },

  stepBpm(e) {
    const delta = Number(e.currentTarget.dataset.delta) || 0;
    const next = Math.max(40, Math.min(220, this.data.bpm + delta));
    this.setData({ bpm: next }, () => {
      if (this.data.metroPlaying) this.restartMetronomeLoop();
    });
  },

  onBpmSlider(e) {
    const next = Number(e.detail.value) || 90;
    this.setData({ bpm: next }, () => {
      if (this.data.metroPlaying) this.restartMetronomeLoop();
    });
  },

  cycleTimeSig() {
    const nextIdx = (this.data.sigIdx + 1) % TIME_SIGS.length;
    const cfg = TIME_SIGS[nextIdx];
    const arr = Array.from({ length: cfg.beats }, (_, i) => i + 1);
    this.setData({ sigIdx: nextIdx, timeSig: cfg.label, beatsArray: arr, currentBeat: 1 }, () => {
      if (this.data.metroPlaying) this.restartMetronomeLoop();
    });
  },

  onTapTempo() {
    const now = Date.now();
    this.tapTimestamps = this.tapTimestamps.filter((t) => now - t < 3000);
    this.tapTimestamps.push(now);
    if (app.globalData.synth) app.globalData.synth.playDrumHit("click", 0, 0.8);

    if (this.tapTimestamps.length >= 2) {
      let sum = 0;
      for (let i = 1; i < this.tapTimestamps.length; i++) {
        sum += this.tapTimestamps[i] - this.tapTimestamps[i - 1];
      }
      const avgMs = sum / (this.tapTimestamps.length - 1);
      const estBpm = Math.max(40, Math.min(220, Math.round(60000 / avgMs)));
      this.setData({ bpm: estBpm }, () => {
        if (this.data.metroPlaying) this.restartMetronomeLoop();
      });
    }
  },

  toggleMetronome() {
    if (this.data.metroPlaying) {
      this.stopMetronome();
    } else {
      this.setData({ metroPlaying: true, currentBeat: 0 }, () => this.restartMetronomeLoop());
    }
  },

  restartMetronomeLoop() {
    if (this.metroTimer) clearInterval(this.metroTimer);
    const intervalMs = Math.round(60000 / this.data.bpm);
    const totalBeats = TIME_SIGS[this.data.sigIdx].beats;

    const tick = () => {
      const nextBeat = (this.data.currentBeat % totalBeats) + 1;
      if (app.globalData.synth) {
        app.globalData.synth.playDrumHit(nextBeat === 1 ? "accent" : "click", 0, 1.0);
      }
      this.setData({ currentBeat: nextBeat });
    };
    tick();
    this.metroTimer = setInterval(tick, intervalMs);
  },

  stopMetronome() {
    if (this.metroTimer) {
      clearInterval(this.metroTimer);
      this.metroTimer = null;
    }
    if (this.data.metroPlaying) this.setData({ metroPlaying: false });
  },

  // 交互式和弦字典
  setDictInst(e) {
    this.setData({ dictInst: e.currentTarget.dataset.inst }, () => this.refreshChordDictionary());
  },

  refreshChordDictionary() {
    const all = app.globalData.catalog.chords || [];
    const list = all
      .filter((c) => c.instrument === this.data.dictInst)
      .map((c) => ({
        ...c,
        stringDetails: c.frets.map((f, idx) => ({
          strIdx: idx,
          fret: f,
          finger: c.fingers[idx] || "",
          topMark: f < 0 ? "✕" : f === 0 ? "○" : "",
        })),
      }));
    this.setData({ displayedChords: list });
  },

  playChordCard(e) {
    const id = e.currentTarget.dataset.id;
    const found = this.data.displayedChords.find((c) => c.id === id);
    if (found && app.globalData.synth) {
      app.globalData.synth.strumMidiArray(found.midi_notes, 0.3);
    }
  },

  // 30秒和弦极速切换挑战
  startBlitzGame() {
    const pool = ["C", "G", "Am", "Em", "Fmaj7", "D", "Dm"];
    const first = pool[Math.floor(Math.random() * pool.length)];
    this.setData({
      blitzRunning: true,
      blitzSeconds: 30,
      blitzCount: 0,
      blitzTarget: first,
    });

    this.blitzTimer = setInterval(() => {
      const rem = this.data.blitzSeconds - 1;
      if (rem <= 0) {
        const finalScore = this.data.blitzCount;
        const best = Math.max(this.data.bestBlitzScore, finalScore);
        wx.setStorageSync("gt_best_blitz", best);
        this.stopBlitz();
        this.setData({ bestBlitzScore: best });
        wx.showModal({
          title: "⚡ 挑战结束！",
          content: `你在 30 秒内完成了 ${finalScore} 次和弦切换！`,
          showCancel: false,
        });
      } else {
        this.setData({ blitzSeconds: rem });
      }
    }, 1000);
  },

  confirmBlitzChord() {
    const pool = ["C", "G", "Am", "Em", "Fmaj7", "D", "Dm"].filter((c) => c !== this.data.blitzTarget);
    const curObj = (app.globalData.catalog.chords || []).find((c) => c.symbol === this.data.blitzTarget);
    if (curObj && app.globalData.synth) {
      app.globalData.synth.strumMidiArray(curObj.midi_notes, 0.28);
    }
    const nextTarget = pool[Math.floor(Math.random() * pool.length)];
    this.setData({
      blitzCount: this.data.blitzCount + 1,
      blitzTarget: nextTarget,
    });
  },

  stopBlitz() {
    if (this.blitzTimer) {
      clearInterval(this.blitzTimer);
      this.blitzTimer = null;
    }
    if (this.data.blitzRunning) this.setData({ blitzRunning: false });
  },
});
