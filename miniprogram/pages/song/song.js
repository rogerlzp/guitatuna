const { transformChord, parseChordProToBlocks } = require("../../core/score-engine.js");
const { buildDefaultChromaMap, matchChordFromAudio } = require("../../core/chord-detector.js");

const app = getApp();

Page({
  data: {
    song: null,
    viewMode: "lyrics", // lyrics | tab | stems | game
    transpose: 0,
    simplify: false,
    toDegree: false,
    displayedKey: "C",
    effectiveBpm: 80,
    parsedScore: { blocks: [], usedChords: [] },
    renderedTabMeasures: [],
    selectedPopupChord: null,

    needSpecialTuning: false,
    requiredTuningName: "",

    isPlaying: false,
    playbackSpeed: 1.0,
    speedOptions: [0.5, 0.75, 1.0, 1.25],
    currentBar: 1,
    currentBeat: 1,
    loopStartBar: 1,
    loopEndBar: 4,
    stemMute: { lead: false, guitar: false, bass: false, drums: false },

    autoScrolling: false,

    // 听音跟弹打分状态
    gameMicActive: false,
    gameScore: 0,
    gameCombo: 0,
    gameHits: 0,
    gameTotal: 0,
    gameAccuracy: 100,
    gameTargetChord: "C",
    gameLastJudge: "",
    gameFeedbackText: "点击下方播放伴奏，在对应小节弹响目标和弦！",
  },

  onLoad(query) {
    const songs = app.globalData.catalog.songs || [];
    const target = songs.find((s) => s.id === query.id) || songs[0];
    if (!target) return;

    this.chromaMap = buildDefaultChromaMap(app.globalData.catalog.chords || []);
    this.scrollTimer = null;
    this.recorder = null;

    const tunings = app.globalData.catalog.tunings || [];
    const reqTuning = tunings.find((t) => t.id === target.tuning_id);
    const needSpecial = target.tuning_id && target.tuning_id !== app.globalData.currentTuningId;
    const totalBars = (target.tab_measures || []).length || 4;

    this.setData(
      {
        song: target,
        loopStartBar: 1,
        loopEndBar: totalBars,
        needSpecialTuning: needSpecial,
        requiredTuningName: reqTuning ? reqTuning.name : target.tuning_id,
        gameTargetChord: (target.chords && target.chords[0]) || "C",
      },
      () => {
        this.rebuildScoreViews();
      }
    );
  },

  onUnload() {
    this.stopAllAudioAndTimers();
  },

  onHide() {
    this.stopAllAudioAndTimers();
  },

  stopAllAudioAndTimers() {
    if (app.globalData.synth) app.globalData.synth.stopSongPlayback();
    if (this.scrollTimer) {
      clearInterval(this.scrollTimer);
      this.scrollTimer = null;
    }
    if (this.recorder) {
      try {
        this.recorder.stop();
      } catch (e) {}
    }
    this.setData({ isPlaying: false, autoScrolling: false, gameMicActive: false });
  },

  rebuildScoreViews() {
    const song = this.data.song;
    if (!song) return;

    const baseKey = song.arranged_key || "C";
    const isMinor = baseKey.endsWith("m");
    const newKeyRoot = transformChord(baseKey.replace(/m$/, ""), { semitones: this.data.transpose });
    const displayedKey = newKeyRoot + (isMinor ? "m" : "");

    const parsedScore = parseChordProToBlocks(song.chordpro, {
      semitones: this.data.transpose,
      simplify: this.data.simplify,
      toDegree: this.data.toDegree,
      baseKey: displayedKey,
    });

    // 构建矢量六线谱渲染数据
    const isUku = song.instrument === "ukulele";
    const strLabels = isUku ? ["A", "E", "C", "G"] : ["e", "B", "G", "D", "A", "E"];
    const nStrings = strLabels.length;

    const renderedTabMeasures = (song.tab_measures || []).map((m, idx) => {
      const barNum = idx + 1;
      const events = m.events || [];
      const firstChordRaw = (events.find((e) => e.chord) || {}).chord || "";
      const firstChord = firstChordRaw
        ? transformChord(firstChordRaw, {
            semitones: this.data.transpose,
            simplify: this.data.simplify,
            toDegree: this.data.toDegree,
            baseKey: displayedKey,
          })
        : "";
      const lyricSummary = events
        .map((e) => e.lyric || "")
        .join("")
        .trim();

      const stringRows = strLabels.map((lbl, sIdx) => {
        const strNum = sIdx + 1;
        const cells = events.map((ev, bIdx) => {
          const noteObj = (ev.notes || []).find((n) => n.string === strNum);
          let val = "·";
          if (noteObj !== undefined) {
            const fNum = Math.max(0, noteObj.fret + this.data.transpose);
            const techMap = { h: "⌒h", p: "⌒p", s: "/s", b: "⤴b", v: "~", "<>": "◇" };
            val = String(fNum) + (techMap[noteObj.tech] || "");
          }
          return { beatIdx: bIdx, beat: Math.round(ev.beat), val };
        });
        return { strLabel: lbl, cells };
      });

      return { barNum, firstChord, lyricSummary, stringRows };
    });

    const effectiveBpm = Math.round((song.bpm || 80) * this.data.playbackSpeed);
    this.setData({
      displayedKey,
      effectiveBpm,
      parsedScore,
      renderedTabMeasures,
    });
  },

  switchViewMode(e) {
    const mode = e.currentTarget.dataset.mode;
    this.setData({ viewMode: mode });
  },

  changeTranspose(e) {
    const delta = Number(e.currentTarget.dataset.delta) || 0;
    const next = Math.max(-6, Math.min(6, this.data.transpose + delta));
    this.setData({ transpose: next }, () => this.rebuildScoreViews());
  },

  toggleSimplify() {
    this.setData({ simplify: !this.data.simplify }, () => this.rebuildScoreViews());
  },

  toggleDegree() {
    this.setData({ toDegree: !this.data.toDegree }, () => this.rebuildScoreViews());
  },

  inspectChord(e) {
    const sym = e.currentTarget.dataset.chord;
    if (!sym) return;
    const inst = this.data.song.instrument || "guitar";
    const chords = app.globalData.catalog.chords || [];
    const found =
      chords.find((c) => c.instrument === inst && c.symbol === sym) ||
      chords.find((c) => c.symbol === sym);

    if (found) {
      if (app.globalData.synth) app.globalData.synth.strumMidiArray(found.midi_notes, 0.28);
      this.setData({
        selectedPopupChord: {
          ...found,
          fretsText: found.frets.map((f) => (f < 0 ? "X" : f)).join(" "),
          fingersText: found.fingers.map((f) => (f === 0 ? "-" : f)).join(" "),
        },
      });
    }
  },

  closeChordPopup() {
    this.setData({ selectedPopupChord: null });
  },

  jumpToSpecialTuning() {
    app.globalData.pendingTuningId = this.data.song.tuning_id;
    wx.switchTab({ url: "/pages/tuner/tuner" });
  },

  toggleAutoScroll() {
    if (this.data.autoScrolling) {
      clearInterval(this.scrollTimer);
      this.scrollTimer = null;
      this.setData({ autoScrolling: false });
      return;
    }
    this.scrollTopVal = 0;
    this.scrollTimer = setInterval(() => {
      this.scrollTopVal += 2;
      wx.pageScrollTo({ scrollTop: this.scrollTopVal, duration: 90 });
    }, 100);
    this.setData({ autoScrolling: true });
  },

  cycleLoopRange() {
    const total = (this.data.song.tab_measures || []).length || 4;
    if (total <= 2) return;
    const nextStart = this.data.loopStartBar >= total - 1 ? 1 : this.data.loopStartBar + 1;
    const nextEnd = Math.min(total, nextStart + 1);
    this.setData({ loopStartBar: nextStart, loopEndBar: nextEnd });
  },

  resetLoopRange() {
    const total = (this.data.song.tab_measures || []).length || 4;
    this.setData({ loopStartBar: 1, loopEndBar: total });
  },

  toggleStemMute(e) {
    const stem = e.currentTarget.dataset.stem;
    const stemMute = { ...this.data.stemMute, [stem]: !this.data.stemMute[stem] };
    this.setData({ stemMute });
  },

  changeSpeed(e) {
    const sp = Number(e.currentTarget.dataset.speed) || 1.0;
    this.setData(
      {
        playbackSpeed: sp,
        effectiveBpm: Math.round((this.data.song.bpm || 80) * sp),
      }
    );
  },

  togglePlayback() {
    if (!app.globalData.synth) return;
    if (this.data.isPlaying) {
      app.globalData.synth.stopSongPlayback();
      this.setData({ isPlaying: false });
      return;
    }

    this.setData({ isPlaying: true });
    app.globalData.synth.startMultiTrackPlayback(
      this.data.song,
      () => ({
        speed: this.data.playbackSpeed,
        transpose: this.data.transpose,
        stemMute: this.data.stemMute,
        loopStartBar: this.data.loopStartBar,
        loopEndBar: this.data.loopEndBar,
      }),
      ({ bar, beat }) => {
        const measures = this.data.song.tab_measures || [];
        const mObj = measures[bar - 1];
        let targetChord = this.data.gameTargetChord;
        if (mObj && mObj.events) {
          const evWithChord = mObj.events.find((ev) => ev.chord);
          if (evWithChord) {
            targetChord = transformChord(evWithChord.chord, {
              semitones: this.data.transpose,
              simplify: this.data.simplify,
            });
          }
        }
        if (bar !== this.data.currentBar || beat !== this.data.currentBeat) {
          this.setData({ currentBar: bar, currentBeat: beat, gameTargetChord: targetChord });
        }
      }
    );
  },

  // 实时麦克风色度和弦跟弹打分
  toggleGameMic() {
    if (this.data.gameMicActive) {
      if (this.recorder) {
        try {
          this.recorder.stop();
        } catch (e) {}
      }
      this.setData({ gameMicActive: false });
      return;
    }
    if (!wx.getRecorderManager) return;
    const rec = wx.getRecorderManager();
    this.recorder = rec;
    this.lastJudgedBar = -1;

    rec.onFrameRecorded((res) => {
      if (!res || !res.frameBuffer) return;
      if (this.lastJudgedBar === this.data.currentBar) return;
      const pool = this.data.parsedScore.usedChords;
      const match = matchChordFromAudio(res.frameBuffer, pool, this.chromaMap, 22050);
      if (!match.silent && match.confidence >= 0.68) {
        this.lastJudgedBar = this.data.currentBar;
        const hit = match.detectedChord === this.data.gameTargetChord;
        this.recordGameJudge(hit, match.detectedChord);
      }
    });

    try {
      rec.start({
        duration: 600000,
        sampleRate: 22050,
        numberOfChannels: 1,
        encodeBitRate: 48000,
        format: "pcm",
        frameSize: 4,
      });
      this.setData({
        gameMicActive: true,
        gameFeedbackText: "🎙️ 正在监听你的吉他扫弦和弦...",
      });
    } catch (e) {}
  },

  simulateGameChordHit() {
    const sym = this.data.gameTargetChord || "C";
    const chords = app.globalData.catalog.chords || [];
    const found = chords.find((c) => c.symbol === sym);
    if (found && app.globalData.synth) {
      app.globalData.synth.strumMidiArray(found.midi_notes, 0.28);
    }
    this.recordGameJudge(true, sym);
  },

  recordGameJudge(isHit, playedChord) {
    const total = this.data.gameTotal + 1;
    const hits = this.data.gameHits + (isHit ? 1 : 0);
    const combo = isHit ? this.data.gameCombo + 1 : 0;
    const score = this.data.gameScore + (isHit ? 100 + combo * 15 : 0);
    const acc = Math.round((hits / total) * 100);

    this.setData({
      gameTotal: total,
      gameHits: hits,
      gameCombo: combo,
      gameScore: score,
      gameAccuracy: acc,
      gameLastJudge: isHit ? "PERFECT" : "MISS",
      gameFeedbackText: isHit
        ? `✨ PERFECT! 精准弹响 [${playedChord}] (+${100 + combo * 15}分)`
        : `识别到 [${playedChord}]，当前目标为 [${this.data.gameTargetChord}]`,
    });
  },

  onShareAppMessage() {
    const s = this.data.song || { id: "pd_canon_full", title: "卡农 Canon in D" };
    return {
      title: `🏅 我在 GuitaTuna 跟弹《${s.title}》获得 ${this.data.gameAccuracy}% 准确率！一起来练琴`,
      path: `/pages/song/song?id=${s.id}`,
    };
  },
});
