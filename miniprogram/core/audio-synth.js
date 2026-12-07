/**
 * v3.1 Studio 级零体积混合木吉他音源与立体声母带伴奏引擎 (WebAudio Hybrid Harmonic-Waveguide & Master Bus)
 *
 * 借鉴 Ample Guitar / Guitar Pro RSE / Ultimate Guitar 升级特性：
 *   1. 零白噪受限带宽拨弦谐波模态波表 + 4 档 Round-Robin 触弦轮循 + 频率自适应波导延音，音色温润晶莹；
 *   2. 真实 6 弦独立通道互斥消音 (Per-String Choke, 14ms 平滑止音) + 独立温暖指弹贝斯通道；
 *   3. 共享 Martin D-28 三段式木腔共鸣总线 (98Hz 音孔 + 218Hz 面板暖频 + 690Hz 去鼻音) + DynamicsCompressor 母带软限制防破音；
 *   4. 真实上下扫弦动力学 (下扫全弦加速饱满 / 上挑高音弦轻巧清亮) + 带通/高通滤波原声鼓组与立体声摆位。
 */

class GuitarAudioSynth {
  constructor() {
    this.ctx = null;
    this.masterDryBus = null;
    this.guitarBodyBus = null;
    this.activeTimer = null;
    this.isPlayingSong = false;
    this.rrIndex = 0;
    // 记录 1~6 弦、7=贝斯、8..11=主音当前正在鸣响的 GainNode，实现同弦平滑止音
    this.activeChannelVoices = {};
  }

  ensureContext() {
    if (!this.ctx) {
      if (typeof wx !== "undefined" && typeof wx.createWebAudioContext === "function") {
        this.ctx = wx.createWebAudioContext();
      } else if (typeof AudioContext !== "undefined") {
        this.ctx = new AudioContext();
      }
      if (this.ctx) {
        this._initMasterAudioGraph(this.ctx);
      }
    }
    if (this.ctx && this.ctx.state === "suspended" && typeof this.ctx.resume === "function") {
      this.ctx.resume();
    }
    return this.ctx;
  }

  _initMasterAudioGraph(ctx) {
    try {
      // 母带平滑压缩限制器：多轨齐奏或重扫弦绝不削顶破音
      let finalOut = ctx.destination;
      if (typeof ctx.createDynamicsCompressor === "function") {
        const limiter = ctx.createDynamicsCompressor();
        limiter.threshold.value = -6.0;
        limiter.knee.value = 12.0;
        limiter.ratio.value = 6.0;
        limiter.attack.value = 0.003;
        limiter.release.value = 0.14;
        limiter.connect(ctx.destination);
        finalOut = limiter;
      }
      this.masterDryBus = finalOut;

      // 8 模态 Dreadnought 木吉他腔体共鸣滤波链
      if (typeof ctx.createBiquadFilter === "function") {
        const modalSpecs = [
          [98, 2.4, 3.2],
          [196, 2.2, 2.8],
          [390, 2.6, 1.4],
          [515, 2.8, 1.1],
          [700, 1.6, -2.6],
          [1380, 2.0, 1.3],
          [2750, 1.8, 1.6],
          [4500, 1.4, 1.2],
        ];
        const filters = modalSpecs.map(([freq, q, gain]) => {
          const f = ctx.createBiquadFilter();
          f.type = "peaking";
          f.frequency.value = freq;
          f.Q.value = q;
          f.gain.value = gain;
          return f;
        });
        for (let i = 0; i < filters.length - 1; i++) {
          filters[i].connect(filters[i + 1]);
        }
        const bodyGain = typeof ctx.createGain === "function" ? ctx.createGain() : null;
        if (bodyGain) {
          bodyGain.gain.value = 0.68;
          filters[filters.length - 1].connect(bodyGain);
          bodyGain.connect(finalOut);
        } else {
          filters[filters.length - 1].connect(finalOut);
        }
        this.guitarBodyBus = filters[0];
      } else {
        this.guitarBodyBus = finalOut;
      }
    } catch (e) {
      this.masterDryBus = ctx.destination;
      this.guitarBodyBus = ctx.destination;
    }
  }

  _connectWithPan(ctx, sourceNode, targetBus, panValue = 0) {
    if (panValue !== 0 && typeof ctx.createStereoPanner === "function") {
      try {
        const panner = ctx.createStereoPanner();
        panner.pan.value = Math.max(-1, Math.min(1, panValue));
        sourceNode.connect(panner);
        panner.connect(targetBus);
        return;
      } catch (e) {}
    }
    sourceNode.connect(targetBus);
  }

  _chokeAndRegisterChannel(ctx, channelId, startTime, voiceGainNode, nominalGain) {
    if (!channelId) return;
    const prev = this.activeChannelVoices[channelId];
    if (prev && prev.gainNode) {
      try {
        const g = prev.gainNode.gain;
        const t = Math.max(ctx.currentTime, startTime);
        if (typeof g.cancelScheduledValues === "function") g.cancelScheduledValues(t);
        if (typeof g.setTargetAtTime === "function") {
          g.setTargetAtTime(0.0001, t, 0.0045); // ~14ms 平滑止音无咔哒声
        } else {
          g.linearRampToValueAtTime(0.0001, t + 0.014);
        }
        if (prev.srcNode && typeof prev.srcNode.stop === "function") {
          prev.srcNode.stop(t + 0.03);
        }
      } catch (e) {}
    }
    if (voiceGainNode) {
      voiceGainNode.gain.setValueAtTime(nominalGain, startTime);
      this.activeChannelVoices[channelId] = { gainNode: voiceGainNode, srcNode: null };
    }
  }

  _inferStringChannel(midi) {
    if (midi < 45) return 6;
    if (midi < 50) return 5;
    if (midi < 55) return 4;
    if (midi < 59) return 3;
    if (midi < 64) return 2;
    return 1;
  }

  _runFractionalWaveguideMode(fMode, len, sr, beta, lpAlpha, tauSec, rr, isBass, phaseOffset) {
    const exactPeriod = sr / fMode;
    const targetDelay = Math.max(2.2, exactPeriod - lpAlpha);
    const intDelay = Math.max(2, Math.floor(targetDelay - 0.15));
    const fracDelay = Math.max(0.15, Math.min(1.15, targetDelay - intDelay));
    const eta = (1.0 - fracDelay) / (1.0 + fracDelay);

    const maxHarm = Math.min(isBass ? 12 : 28, Math.max(1, Math.floor((sr * 0.42) / fMode)));
    const rollPow = isBass ? 2.15 : 1.62;
    const softness = isBass ? 0.038 : 0.009;

    const ring = new Float32Array(intDelay);
    for (let k = 1; k <= maxHarm; k++) {
      const amp = (Math.sin(k * Math.PI * beta) / Math.pow(k, rollPow)) * Math.exp(-softness * k * k);
      const disp = 0.11 * k * k + rr * 0.37 + phaseOffset;
      for (let n = 0; n < intDelay; n++) {
        ring[n] += amp * Math.sin((2 * Math.PI * k * n) / exactPeriod + disp);
      }
    }

    let mean = 0;
    for (let n = 0; n < intDelay; n++) mean += ring[n];
    mean /= intDelay;
    let peak = 1e-5;
    for (let n = 0; n < intDelay; n++) {
      ring[n] -= mean;
      const av = Math.abs(ring[n]);
      if (av > peak) peak = av;
    }
    const norm = 0.9 / peak;
    for (let n = 0; n < intDelay; n++) ring[n] *= norm;

    const loopDecay = Math.max(0.985, Math.min(0.9997, Math.exp(-1.0 / Math.max(15, tauSec * fMode))));
    const oneMinusAlpha = 1.0 - lpAlpha;
    const modeOut = new Float32Array(len);

    let p = 0;
    let lpPrev = 0;
    let apX1 = 0;
    let apY1 = 0;
    for (let i = 0; i < len; i++) {
      const delayed = ring[p];
      modeOut[i] = delayed;
      const lpOut = oneMinusAlpha * delayed + lpAlpha * lpPrev;
      lpPrev = delayed;
      const apOut = eta * lpOut + apX1 - eta * apY1;
      apX1 = lpOut;
      apY1 = apOut;
      ring[p] = loopDecay * apOut;
      p++;
      if (p >= intDelay) p = 0;
    }
    return modeOut;
  }

  _buildPickTransient(sr, len, beta, fActual, isBass, rr) {
    const transLen = Math.min(len, Math.max(64, Math.floor(sr * 0.016)));
    const burst = new Float32Array(transLen);
    let seed = (0x51a7f321 + rr * 7919) >>> 0;
    const burstSamples = Math.min(transLen, Math.max(32, Math.floor(sr * 0.008)));
    for (let i = 0; i < burstSamples; i++) {
      seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0;
      const u = (seed / 4294967296.0) * 2.0 - 1.0;
      burst[i] = u * Math.exp(-i / (sr * 0.0022));
    }
    // 2阶带通拨片摩擦瞬态
    const f0 = isBass ? 950 : 2450;
    const w0 = (2 * Math.PI * f0) / sr;
    const alpha = Math.sin(w0) / (2 * 0.9);
    const cosw = Math.cos(w0);
    const a0 = 1 + alpha;
    const b0 = alpha / a0;
    const b2 = -alpha / a0;
    const a1 = (-2 * cosw) / a0;
    const a2 = (1 - alpha) / a0;
    let z1 = 0;
    let z2 = 0;
    for (let i = 0; i < transLen; i++) {
      const x = burst[i];
      const y = b0 * x + z1;
      z1 = -a1 * y + z2;
      z2 = b2 * x - a2 * y;
      burst[i] = y;
    }

    const combDelay = Math.min(Math.floor(transLen / 2), Math.max(1, Math.round((beta * sr) / fActual)));
    const combGain = isBass ? 0.08 : 0.16;
    const thumpGain = isBass ? 0.12 : 0.07;
    const trans = new Float32Array(transLen);
    for (let i = 0; i < transLen; i++) {
      const delayed = i >= combDelay ? burst[i - combDelay] : 0;
      const comb = (burst[i] - 0.82 * delayed) * combGain;
      const bridgeTap = Math.exp(-i / (sr * 0.006)) * Math.sin((2 * Math.PI * 125 * i) / sr) * thumpGain;
      trans[i] = comb + bridgeTap;
    }
    return trans;
  }

  /**
   * 合成高纯度 v3.2 双极化 + Thiran 分数延迟木吉他 / 指弹贝斯琴弦声
   */
  pluckFrequency(freqHz, delaySec = 0, durationSec = 1.48, gainVal = 0.34, options = {}) {
    const ctx = this.ensureContext();
    if (!ctx || !freqHz) return;

    const sr = ctx.sampleRate || 48000;
    const isBass = !!options.isBass;
    const exactPitch = !!options.exactPitch;
    const toneWarmth = options.warmth !== undefined ? options.warmth : (isBass ? 0.38 : 0.24);
    const channelId = options.channelId !== undefined ? options.channelId : 0;
    const panVal = options.pan !== undefined ? options.pan : 0;

    // 4 档 Round-Robin 轮循拨弦位置与微音分人性化浮动
    const rr = exactPitch ? 0 : (this.rrIndex++) & 3;
    const betas = [0.145, 0.178, 0.21, 0.162];
    const detunes = [-0.6, 0.5, -0.3, 0.7];
    const velHuman = [1.0, 0.96, 1.03, 0.98];

    const beta = isBass ? 0.24 : betas[rr];
    const centsShift = exactPitch ? 0 : detunes[rr];
    const fActual = Math.max(30, Math.min(2200, freqHz)) * Math.pow(2, centsShift / 1200);
    const len = Math.max(512, Math.floor(sr * durationSec));

    const adaptiveAlpha = Math.max(0.06, Math.min(0.34, toneWarmth * Math.pow(180 / fActual, 0.35)));
    const verticalTau = isBass ? 1.55 : Math.max(1.0, Math.min(1.5, 1.5 - (fActual - 80) / 1100));

    const vertical = this._runFractionalWaveguideMode(fActual, len, sr, beta, adaptiveAlpha, verticalTau, rr, isBass, 0.0);
    const horizFreq = exactPitch ? fActual : fActual * Math.pow(2, 0.75 / 1200);
    const horizontal = this._runFractionalWaveguideMode(
      horizFreq,
      len,
      sr,
      beta,
      Math.max(0.05, Math.min(0.30, adaptiveAlpha * 0.85)),
      verticalTau * 1.32,
      rr,
      isBass,
      0.65
    );
    const transient = this._buildPickTransient(sr, len, beta, fActual, isBass, rr);

    const buffer = ctx.createBuffer(1, len, sr);
    const out = buffer.getChannelData(0);

    const attSamples = 64;
    const relSamples = Math.min(1200, Math.floor(len / 5));
    const relStart = len - relSamples;
    const gScale = gainVal * (exactPitch ? 1.0 : velHuman[rr]) * 0.85;

    for (let i = 0; i < len; i++) {
      let env = 1.0;
      if (i < attSamples) env = 0.5 * (1 - Math.cos((Math.PI * i) / attSamples));
      else if (i >= relStart) env = 0.5 * (1 + Math.cos((Math.PI * (i - relStart)) / relSamples));

      const tr = i < transient.length ? transient[i] : 0;
      out[i] = (0.62 * vertical[i] + 0.38 * horizontal[i] + tr) * gScale * env;
    }

    const t0 = ctx.currentTime + Math.max(0, delaySec);
    const src = ctx.createBufferSource();
    src.buffer = buffer;

    const targetBus = isBass ? (this.masterDryBus || ctx.destination) : (this.guitarBodyBus || ctx.destination);
    if (channelId > 0 && typeof ctx.createGain === "function") {
      const vGain = ctx.createGain();
      this._chokeAndRegisterChannel(ctx, channelId, t0, vGain, 1.0);
      this.activeChannelVoices[channelId].srcNode = src;
      src.connect(vGain);
      this._connectWithPan(ctx, vGain, targetBus, panVal);
    } else {
      this._connectWithPan(ctx, src, targetBus, panVal);
    }

    src.start(t0);
  }

  pluckMidi(midi, delaySec = 0, durationSec = 1.48, gainVal = 0.34) {
    const hz = 440.0 * Math.pow(2, (midi - 69) / 12.0);
    const ch = this._inferStringChannel(midi);
    const warmth = midi < 48 ? 0.27 : midi < 60 ? 0.23 : 0.19;
    const pan = Math.max(-0.25, Math.min(0.22, -0.2 + (6 - ch) * 0.07));
    this.pluckFrequency(hz, delaySec, durationSec, gainVal, { warmth, channelId: ch, pan });
  }

  pluckLeadMidi(midi, delaySec = 0, durationSec = 1.12, gainVal = 0.34) {
    const hz = 440.0 * Math.pow(2, (midi - 69) / 12.0);
    const leadCh = 8 + (midi & 3);
    this.pluckFrequency(hz, delaySec, durationSec, gainVal, { warmth: 0.18, channelId: leadCh, pan: 0.18 });
  }

  pluckBassMidi(midi, delaySec = 0, durationSec = 1.22, gainVal = 0.36) {
    const hz = 440.0 * Math.pow(2, (midi - 69) / 12.0);
    this.pluckFrequency(hz, delaySec, durationSec, gainVal, { isBass: true, warmth: 0.38, channelId: 7, pan: 0 });
  }

  /**
   * 人性化上下扫弦引擎：支持下扫饱满加速与上挑轻柔清脆 + 6 弦同弦止音与立体声展开
   */
  strumMidiArray(midiNotes = [], gainVal = 0.26, upstroke = false) {
    if (!midiNotes || !midiNotes.length) return;
    const sorted = midiNotes.slice().sort((a, b) => a - b);
    const notes = upstroke ? sorted.slice(-Math.min(4, sorted.length)).reverse() : sorted;

    let delayAcc = 0;
    for (let i = 0; i < notes.length; i++) {
      const midi = notes[i];
      const hz = 440.0 * Math.pow(2, (midi - 69) / 12.0);
      const strCh = upstroke ? Math.min(6, i + 1) : Math.max(1, 6 - i);
      const curve = upstroke
        ? 0.72 * (1 - i * 0.05)
        : i === 0
        ? 1.04
        : i === notes.length - 1
        ? 0.84
        : 0.92;
      const warmth = upstroke ? 0.20 : Math.max(0.19, 0.26 - i * 0.012);
      const pan = Math.max(-0.28, Math.min(0.1, -0.26 + (6 - strCh) * 0.064));

      this.pluckFrequency(hz, delayAcc, 1.52, gainVal * curve, {
        warmth,
        channelId: strCh,
        pan,
      });
      delayAcc += upstroke ? 0.010 : Math.max(0.010, 0.018 - i * 0.0014);
    }
  }

  playSuccessChime() {
    const ctx = this.ensureContext();
    if (!ctx) return;
    const outBus = this.masterDryBus || ctx.destination;
    [880, 1318.5].forEach((freq, idx) => {
      const osc = ctx.createOscillator();
      const g = ctx.createGain();
      osc.type = "sine";
      osc.frequency.value = freq;
      const t0 = ctx.currentTime + idx * 0.055;
      g.gain.setValueAtTime(0.16, t0);
      g.gain.exponentialRampToValueAtTime(0.001, t0 + 0.30);
      osc.connect(g);
      g.connect(outBus);
      osc.start(t0);
      osc.stop(t0 + 0.32);
    });
  }

  /**
   * 录音棚滤波原声鼓组与红木梆子节拍器
   */
  playDrumHit(type = "hihat", delaySec = 0, gainScale = 1.0) {
    const ctx = this.ensureContext();
    if (!ctx) return;
    const sr = ctx.sampleRate || 48000;
    const t0 = ctx.currentTime + Math.max(0, delaySec);
    const outBus = this.masterDryBus || ctx.destination;

    if (type === "kick") {
      const osc = ctx.createOscillator();
      const g = ctx.createGain();
      osc.type = "sine";
      osc.frequency.setValueAtTime(155, t0);
      osc.frequency.exponentialRampToValueAtTime(46, t0 + 0.085);
      g.gain.setValueAtTime(0.34 * gainScale, t0);
      g.gain.exponentialRampToValueAtTime(0.001, t0 + 0.14);
      osc.connect(g);
      g.connect(outBus);
      osc.start(t0);
      osc.stop(t0 + 0.15);
      return;
    }

    if (type === "accent" || type === "click") {
      const osc = ctx.createOscillator();
      const g = ctx.createGain();
      osc.type = "triangle";
      osc.frequency.value = type === "accent" ? 1046.5 : 784;
      g.gain.setValueAtTime((type === "accent" ? 0.24 : 0.17) * gainScale, t0);
      g.gain.exponentialRampToValueAtTime(0.001, t0 + 0.065);
      osc.connect(g);
      g.connect(outBus);
      osc.start(t0);
      osc.stop(t0 + 0.075);
      return;
    }

    if (type === "snare") {
      // 185Hz 军鼓木腔共鸣 + Biquad Bandpass 1950Hz 真实响弦滤波（零粗糙白噪）
      const shellOsc = ctx.createOscillator();
      const shellG = ctx.createGain();
      shellOsc.type = "triangle";
      shellOsc.frequency.setValueAtTime(215, t0);
      shellOsc.frequency.exponentialRampToValueAtTime(175, t0 + 0.05);
      shellG.gain.setValueAtTime(0.18 * gainScale, t0);
      shellG.gain.exponentialRampToValueAtTime(0.001, t0 + 0.09);
      shellOsc.connect(shellG);
      shellG.connect(outBus);
      shellOsc.start(t0);
      shellOsc.stop(t0 + 0.1);

      const dur = 0.13;
      const len = Math.floor(sr * dur);
      const buf = ctx.createBuffer(1, len, sr);
      const data = buf.getChannelData(0);
      for (let i = 0; i < len; i++) {
        const env = Math.exp((-i / len) * 5.2);
        data[i] = (Math.random() * 2 - 1) * env * 0.24 * gainScale;
      }
      const src = ctx.createBufferSource();
      src.buffer = buf;
      if (typeof ctx.createBiquadFilter === "function") {
        const bp = ctx.createBiquadFilter();
        bp.type = "bandpass";
        bp.frequency.value = 1950;
        bp.Q.value = 1.15;
        src.connect(bp);
        bp.connect(outBus);
      } else {
        src.connect(outBus);
      }
      src.start(t0);
      return;
    }

    // 丝滑高通铜镲踩镲 (6200Hz Highpass)
    const dur = 0.05;
    const len = Math.floor(sr * dur);
    const buf = ctx.createBuffer(1, len, sr);
    const data = buf.getChannelData(0);
    for (let i = 0; i < len; i++) {
      const env = Math.exp((-i / len) * 8.5);
      data[i] = (Math.random() * 2 - 1) * env * 0.14 * gainScale;
    }
    const src = ctx.createBufferSource();
    src.buffer = buf;
    if (typeof ctx.createBiquadFilter === "function") {
      const hp = ctx.createBiquadFilter();
      hp.type = "highpass";
      hp.frequency.value = 6200;
      src.connect(hp);
      this._connectWithPan(ctx, hp, outBus, 0.24);
    } else {
      src.connect(outBus);
    }
    src.start(t0);
  }

  generateSyntheticGuitarFrameInt16(freqHz, sampleRate = 22050, numSamples = 2048) {
    const int16 = new Int16Array(numSamples);
    for (let i = 0; i < numSamples; i++) {
      const t = i / sampleRate;
      const sig =
        0.52 * Math.sin(2 * Math.PI * freqHz * t) +
        0.34 * Math.sin(2 * Math.PI * freqHz * 2 * t) +
        0.14 * Math.sin(2 * Math.PI * freqHz * 3 * t) +
        (Math.random() - 0.5) * 0.015;
      int16[i] = Math.max(-32767, Math.min(32767, Math.round(sig * 22000)));
    }
    return int16.buffer;
  }

  stopSongPlayback() {
    this.isPlayingSong = false;
    if (this.activeTimer) {
      clearInterval(this.activeTimer);
      this.activeTimer = null;
    }
    if (this.ctx) {
      Object.keys(this.activeChannelVoices).forEach((ch) => {
        this._chokeAndRegisterChannel(this.ctx, Number(ch), this.ctx.currentTime, null, 0);
      });
      this.activeChannelVoices = {};
    }
  }

  startMultiTrackPlayback(song, getPlaybackState, onTick) {
    this.stopSongPlayback();
    this.ensureContext();
    this.isPlayingSong = true;

    const stems = song.stems || { lead: [], guitar: [], bass: [], drums: [] };
    const totalMs = song.total_ms || 8000;
    const beatsPerBar = song.beats_per_bar || 4;
    const msPerBeat = 60000 / (song.bpm || 80);
    const msPerBar = msPerBeat * beatsPerBar;

    let cursorMs = 0;
    let lastTickWall = Date.now();
    let strumCount = 0;

    const triggerRange = (fromMs, toMs, state) => {
      const semi = state.transpose || 0;
      const mutes = state.stemMute || {};

      if (!mutes.lead) {
        (stems.lead || []).forEach((ev) => {
          if (ev.ms >= fromMs && ev.ms < toMs) {
            (ev.midis || []).forEach((m, idx) => this.pluckLeadMidi(m + semi, idx * 0.012, 1.0, 0.34));
          }
        });
      }
      if (!mutes.guitar) {
        (stems.guitar || []).forEach((ev) => {
          if (ev.ms >= fromMs && ev.ms < toMs) {
            const beatPos = (ev.ms / msPerBeat) % beatsPerBar;
            const isUp = beatPos - Math.floor(beatPos) >= 0.35 || (strumCount++ % 2 === 1 && beatPos >= 1);
            this.strumMidiArray(
              (ev.midis || []).map((m) => m + semi),
              0.22,
              isUp
            );
          }
        });
      }
      if (!mutes.bass) {
        (stems.bass || []).forEach((ev) => {
          if (ev.ms >= fromMs && ev.ms < toMs) {
            this.pluckBassMidi(ev.midi + semi, 0, 1.2, 0.34);
          }
        });
      }
      if (!mutes.drums) {
        (stems.drums || []).forEach((ev) => {
          if (ev.ms >= fromMs && ev.ms < toMs) {
            this.playDrumHit(ev.type, 0, 0.88);
          }
        });
      }
    };

    const initialState = getPlaybackState();
    const startBar = initialState.loopStartBar || 1;
    cursorMs = (startBar - 1) * msPerBar;
    triggerRange(cursorMs, cursorMs + 45, initialState);

    this.activeTimer = setInterval(() => {
      if (!this.isPlayingSong) return;
      const now = Date.now();
      const state = getPlaybackState();
      const speed = state.speed || 1.0;
      const deltaSongMs = (now - lastTickWall) * speed;
      lastTickWall = now;

      const prevMs = cursorMs;
      cursorMs += deltaSongMs;

      const loopA = ((state.loopStartBar || 1) - 1) * msPerBar;
      const loopB = state.loopEndBar ? Math.min(totalMs, state.loopEndBar * msPerBar) : totalMs;

      if (cursorMs >= loopB) {
        cursorMs = loopA;
        triggerRange(cursorMs, cursorMs + 50, state);
      } else {
        triggerRange(prevMs, cursorMs, state);
      }

      const curBar = Math.floor(cursorMs / msPerBar) + 1;
      const curBeat = Math.floor((cursorMs % msPerBar) / msPerBeat) + 1;
      if (typeof onTick === "function") {
        onTick({ cursorMs, totalMs, bar: curBar, beat: curBeat });
      }
    }, 45);
  }
}

module.exports = {
  GuitarAudioSynth,
};
