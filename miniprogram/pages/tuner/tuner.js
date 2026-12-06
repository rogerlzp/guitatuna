const { PitchTunerEngine } = require("../../core/pitch-mpm.js");

const app = getApp();

Page({
  data: {
    tunings: [],
    tuningIndex: 0,
    currentTuning: { strings: [] },
    a4Hz: 440,
    mode: "auto", // auto | manual | chromatic
    isListening: false,
    activeString: 6,
    displayNote: "--",
    cents: 0,
    currentHz: 0,
    targetHz: 0,
    inTune: false,
    overTension: false,
    statusHint: "点击各弦可试听标准参考音，拨响真琴自动识别音准",
    tunedMap: {},
    tunedCount: 0,
    recommendedSong: null,
  },

  onLoad() {
    this.engine = new PitchTunerEngine({ sampleRate: 22050, windowSize: 2048, hopSize: 512 });
    this.engine.initWasm("/core/pitch.wasm");
    this.recorder = null;
    this.canvasCtx = null;
    this.canvasWidth = 310;
    this.canvasHeight = 125;
    this.lastChimeTime = 0;

    const tunings = app.globalData.catalog.tunings || [];
    this.setData({ tunings }, () => {
      this.applyTuningByIndex(0);
    });
  },

  onReady() {
    this.initGaugeCanvas();
  },

  onShow() {
    // 支持从曲谱详情页（如 Drop D 特殊调弦曲目）一键跳转并自动切换对应调弦模式！
    if (app.globalData.pendingTuningId) {
      const targetId = app.globalData.pendingTuningId;
      app.globalData.pendingTuningId = null;
      const idx = this.data.tunings.findIndex((t) => t.id === targetId);
      if (idx >= 0) {
        this.applyTuningByIndex(idx);
        wx.showToast({ title: `已切换至 ${this.data.tunings[idx].name}`, icon: "none" });
      }
    } else {
      this.refreshRecommendedSong();
    }
    try {
      wx.setKeepScreenOn({ keepScreenOn: true });
    } catch (e) {}
  },

  onHide() {
    this.stopMicrophone();
  },

  onUnload() {
    this.stopMicrophone();
  },

  initGaugeCanvas() {
    const query = this.createSelectorQuery();
    query
      .select("#tunerGauge")
      .fields({ node: true, size: true })
      .exec((res) => {
        if (!res || !res[0] || !res[0].node) return;
        const canvas = res[0].node;
        const ctx = canvas.getContext("2d");
        const dpr = wx.getWindowInfo ? wx.getWindowInfo().pixelRatio : 2;
        canvas.width = res[0].width * dpr;
        canvas.height = res[0].height * dpr;
        ctx.scale(dpr, dpr);
        this.canvasCtx = ctx;
        this.canvasWidth = res[0].width;
        this.canvasHeight = res[0].height;
        this.drawGauge(0, false, true);
      });
  },

  drawGauge(cents = 0, inTune = false, idle = false, centHistory = []) {
    const ctx = this.canvasCtx;
    if (!ctx) return;
    const w = this.canvasWidth;
    const h = this.canvasHeight;
    ctx.clearRect(0, 0, w, h);

    const cx = w / 2;
    const cy = h - 14;
    const radius = Math.min(w * 0.44, h - 24);

    // 绘制刻度背景弧 (-50c ~ +50c 映射到 -75deg ~ +75deg)
    ctx.lineWidth = 8;
    ctx.lineCap = "round";
    ctx.strokeStyle = "#1e293b";
    ctx.beginPath();
    ctx.arc(cx, cy, radius, Math.PI * 1.08, Math.PI * 1.92);
    ctx.stroke();

    // 中心绿区 (-4c ~ +4c)
    ctx.strokeStyle = inTune ? "#10b981" : "rgba(16, 185, 129, 0.4)";
    ctx.lineWidth = inTune ? 11 : 8;
    ctx.beginPath();
    ctx.arc(cx, cy, radius, Math.PI * 1.47, Math.PI * 1.53);
    ctx.stroke();

    // 刻度线
    for (let c = -50; c <= 50; c += 10) {
      const angle = Math.PI * 1.5 + (c / 50) * (Math.PI * 0.42);
      const inner = c === 0 ? radius - 16 : radius - 10;
      const outer = radius + 4;
      ctx.strokeStyle = c === 0 ? "#10b981" : "#475569";
      ctx.lineWidth = c === 0 ? 2.5 : 1.5;
      ctx.beginPath();
      ctx.moveTo(cx + Math.cos(angle) * inner, cy + Math.sin(angle) * inner);
      ctx.lineTo(cx + Math.cos(angle) * outer, cy + Math.sin(angle) * outer);
      ctx.stroke();
    }

    if (idle) return;

    // 指针绘制
    const clamped = Math.max(-50, Math.min(50, cents));
    const needleAngle = Math.PI * 1.5 + (clamped / 50) * (Math.PI * 0.42);
    const needleColor = inTune ? "#10b981" : Math.abs(clamped) > 15 ? "#f59e0b" : "#38bdf8";

    ctx.strokeStyle = needleColor;
    ctx.lineWidth = 3.5;
    ctx.beginPath();
    ctx.moveTo(cx, cy);
    ctx.lineTo(cx + Math.cos(needleAngle) * (radius - 14), cy + Math.sin(needleAngle) * (radius - 14));
    ctx.stroke();

    ctx.fillStyle = needleColor;
    ctx.beginPath();
    ctx.arc(cx, cy, 7, 0, Math.PI * 2);
    ctx.fill();

    // 实时音分滚动轨迹曲线 (辅助推弦到位与延音稳定性训练)
    if (centHistory && centHistory.length > 1) {
      const boxW = Math.min(w - 24, 210);
      const boxX = cx - boxW / 2;
      const boxY = cy - radius * 0.56;
      const boxH = 26;
      ctx.strokeStyle = "rgba(16, 185, 129, 0.25)";
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.moveTo(boxX, boxY);
      ctx.lineTo(boxX + boxW, boxY);
      ctx.stroke();

      ctx.strokeStyle = inTune ? "#10b981" : "#38bdf8";
      ctx.lineWidth = 2;
      ctx.beginPath();
      for (let i = 0; i < centHistory.length; i++) {
        const px = boxX + (i / Math.max(1, centHistory.length - 1)) * boxW;
        const py = boxY - (Math.max(-50, Math.min(50, centHistory[i])) / 50) * (boxH / 2);
        if (i === 0) ctx.moveTo(px, py);
        else ctx.lineTo(px, py);
      }
      ctx.stroke();
    }
  },

  applyTuningByIndex(index) {
    const t = this.data.tunings[index];
    if (!t) return;
    app.globalData.currentTuningId = t.id;
    const firstStr = t.strings && t.strings.length ? t.strings[0].string : 6;
    this.engine.reset();
    this.setData(
      {
        tuningIndex: index,
        currentTuning: t,
        activeString: firstStr,
        tunedMap: {},
        tunedCount: 0,
        displayNote: t.strings[0] ? t.strings[0].note : "--",
        targetHz: t.strings[0] ? t.strings[0].hz : 0,
        currentHz: 0,
        cents: 0,
        inTune: false,
        statusHint: `当前预设：${t.description}`,
      },
      () => {
        this.drawGauge(0, false, true);
        this.refreshRecommendedSong();
      }
    );
  },

  onTuningChange(e) {
    const idx = Number(e.detail.value) || 0;
    this.applyTuningByIndex(idx);
  },

  adjustA4(e) {
    const delta = Number(e.currentTarget.dataset.delta) || 0;
    const nextA4 = Math.max(415, Math.min(465, this.data.a4Hz + delta));
    this.engine.setA4(nextA4);
    this.setData({ a4Hz: nextA4 });
  },

  switchMode(e) {
    const mode = e.currentTarget.dataset.mode;
    this.engine.reset();
    this.setData({
      mode,
      statusHint:
        mode === "manual"
          ? "手动锁弦模式：点击下方琴弦锁定目标并聆听真实吉他参考音"
          : mode === "chromatic"
          ? "半音阶全频模式：支持任意十二平均律自由定弦识别"
          : "自动识弦模式：直接拨动任意琴弦自动匹配目标音准",
    });
  },

  onTapStringPeg(e) {
    const strNum = Number(e.currentTarget.dataset.string);
    const sObj = (this.data.currentTuning.strings || []).find((s) => s.string === strNum);
    if (!sObj) return;
    // 播放物理建模真实拨弦参考音
    if (app.globalData.synth) {
      app.globalData.synth.pluckMidi(sObj.midi, 0, 1.6, 0.38);
    }
    this.setData({
      activeString: strNum,
      displayNote: sObj.note,
      targetHz: sObj.hz,
      statusHint: `🔊 正在播放 ${sObj.string}弦 (${sObj.note} · ${sObj.hz}Hz) 标准参考音`,
    });
  },

  toggleMicrophone() {
    if (this.data.isListening) {
      this.stopMicrophone();
    } else {
      this.startMicrophone();
    }
  },

  startMicrophone() {
    if (!wx.getRecorderManager) {
      wx.showToast({ title: "当前环境不支持录音，请使用下方模拟测试", icon: "none" });
      return;
    }
    const recorder = wx.getRecorderManager();
    this.recorder = recorder;

    recorder.onFrameRecorded((res) => {
      if (!res || !res.frameBuffer) return;
      const targets = this.data.mode === "chromatic" ? [] : this.data.currentTuning.strings;
      const locked = this.data.mode === "manual" ? this.data.activeString : null;
      const out = this.engine.pushPcmInt16Buffer(res.frameBuffer, targets, locked);
      if (out && !out.silent) {
        this.renderPitchResult(out);
      }
    });

    recorder.onError(() => {
      this.setData({
        isListening: false,
        statusHint: "未授予麦克风权限或工具无输入源，可点击下方模拟拨弦按钮体验算法",
      });
    });

    try {
      recorder.start({
        duration: 600000,
        sampleRate: 22050,
        numberOfChannels: 1,
        encodeBitRate: 48000,
        format: "pcm",
        frameSize: 4,
      });
      this.setData({ isListening: true, statusHint: "🎙️ 正在实时监听琴弦基频 (WASM MPM 抗噪引擎已就绪)" });
    } catch (err) {
      this.setData({ isListening: false });
    }
  },

  stopMicrophone() {
    if (this.recorder) {
      try {
        this.recorder.stop();
      } catch (e) {}
    }
    if (this.data.isListening) {
      this.setData({ isListening: false });
    }
  },

  /**
   * 开发者工具无麦克风自测：合成含强二次/三次谐波的吉他波形帧送入 RingBuffer + WASM MPM 管线
   */
  simulatePluck(e) {
    const offsetCents = Number(e.currentTarget.dataset.cents) || 0;
    const strings = this.data.currentTuning.strings || [];
    const targetObj = strings.find((s) => s.string === this.data.activeString) || strings[0];
    if (!targetObj || !app.globalData.synth) return;

    const baseHz = this.data.a4Hz * Math.pow(2, (targetObj.midi - 69) / 12);
    const simHz = baseHz * Math.pow(2, offsetCents / 1200);

    // 播放真实听感声音 + 连续喂入 5 帧让平滑与锁定状态机完整工作
    app.globalData.synth.pluckFrequency(simHz, 0, 1.3, 0.35);
    this.engine.reset();
    let result = null;
    for (let k = 0; k < 5; k++) {
      const pcmBuf = app.globalData.synth.generateSyntheticGuitarFrameInt16(simHz, 22050, 2048);
      const targets = this.data.mode === "chromatic" ? [] : strings;
      const locked = this.data.mode === "manual" ? this.data.activeString : null;
      result = this.engine.pushPcmInt16Buffer(pcmBuf, targets, locked);
    }
    if (result && !result.silent) {
      this.renderPitchResult(result);
    }
  },

  renderPitchResult(res) {
    const tunedMap = { ...this.data.tunedMap };
    if (res.inTune && res.matchedString) {
      tunedMap[res.matchedString] = true;
      const now = Date.now();
      if (now - this.lastChimeTime > 1500) {
        this.lastChimeTime = now;
        if (app.globalData.synth) app.globalData.synth.playSuccessChime();
        try {
          wx.vibrateShort({ type: "medium" });
        } catch (e) {}
      }
    }
    const tunedCount = Object.keys(tunedMap).length;
    this.drawGauge(res.cents, res.inTune, false, res.centHistory || []);

    const stabText = res.stabilityPercent !== undefined ? ` · 稳定度 ${res.stabilityPercent}%` : "";
    this.setData({
      displayNote: res.note,
      cents: res.cents,
      currentHz: res.hz,
      targetHz: res.targetHz || 0,
      inTune: res.inTune,
      overTension: !!res.overTension,
      activeString: res.matchedString || this.data.activeString,
      statusHint: (res.hint || "正在分析音高") + stabText,
      tunedMap,
      tunedCount,
    });
  },

  refreshRecommendedSong() {
    const songs = app.globalData.catalog.songs || [];
    const curTuningId = this.data.currentTuning.id || "guitar_standard";
    const matched =
      songs.find((s) => s.tuning_id === curTuningId) ||
      songs.find((s) => s.id === app.globalData.lastPracticedSongId) ||
      songs[0];
    if (matched) {
      this.setData({
        recommendedSong: {
          ...matched,
          chordsText: (matched.chords || []).slice(0, 4).join(" · "),
        },
      });
    }
  },

  goPracticeRecommended() {
    if (!this.data.recommendedSong) return;
    wx.navigateTo({
      url: `/pages/song/song?id=${this.data.recommendedSong.id}`,
    });
  },
});
