/**
 * 零音频包体积物理建模拨弦与多轨伴奏合成器 (WebAudio Karplus-Strong Guitar & Stem Synth)
 * 优势：
 *   无需在小程序 2MB 主包内打包臃肿的 MP3 采样文件，直接通过 WebAudioContext 实时合成：
 *   1. 逼真的木吉他 / 尤克里里 / 电贝斯拨弦标准参考音（调音台手动锁弦参考音）
 *   2. 和弦指法真实琶音扫弦试听（从低音弦至高音弦 22ms 错位扫弦）
 *   3. 曲库四轨独立混音台（Lead 主旋律 / Guitar 吉他伴奏 / Bass 贝斯 / Drums 鼓组，支持静音原曲吉他与 0.5x~1.25x 无损变速！）
 *   4. 采样级高精度节拍器与调音成功清脆提示音
 */

class GuitarAudioSynth {
  constructor() {
    this.ctx = null;
    this.activeTimer = null;
    this.isPlayingSong = false;
  }

  ensureContext() {
    if (!this.ctx) {
      if (typeof wx !== "undefined" && typeof wx.createWebAudioContext === "function") {
        this.ctx = wx.createWebAudioContext();
      } else if (typeof AudioContext !== "undefined") {
        this.ctx = new AudioContext();
      }
    }
    if (this.ctx && this.ctx.state === "suspended" && typeof this.ctx.resume === "function") {
      this.ctx.resume();
    }
    return this.ctx;
  }

  /**
   * 合成单根弦物理拨弦声 (Karplus-Strong Plucked String Algorithm)
   */
  pluckFrequency(freqHz, delaySec = 0, durationSec = 1.4, gainVal = 0.36, brightness = 0.993) {
    const ctx = this.ensureContext();
    if (!ctx || !freqHz) return;

    const sr = ctx.sampleRate || 44100;
    const len = Math.max(256, Math.floor(sr * durationSec));
    const period = Math.max(2, Math.round(sr / Math.max(32, freqHz)));
    const buffer = ctx.createBuffer(1, len, sr);
    const out = buffer.getChannelData(0);

    const ring = new Float32Array(period);
    for (let i = 0; i < period; i++) {
      ring[i] = Math.random() * 2.0 - 1.0;
    }
    // 柔和低通平滑拨片瞬态，使音色温暖接近尼龙/钢弦木吉他
    for (let i = 1; i < period - 1; i++) {
      ring[i] = 0.25 * ring[i - 1] + 0.5 * ring[i] + 0.25 * ring[i + 1];
    }

    let p = 0;
    for (let i = 0; i < len; i++) {
      // 叠加前 5ms 拨片触弦瞬态擦弦泛音 (Pick Click Transient)
      const pickClick = i < 240 ? Math.exp(-i / 55) * Math.sin((2 * Math.PI * 2900 * i) / sr) * 0.15 : 0;
      out[i] = (ring[p] + pickClick) * gainVal;
      const nxt = (p + 1) % period;
      ring[p] = brightness * (0.54 * ring[p] + 0.46 * ring[nxt]);
      p = nxt;
    }

    // 施加 Dreadnought 木吉他 110Hz 音孔空气腔双二阶共鸣滤波，让干涩合成音秒变温润木吉他！
    const src = ctx.createBufferSource();
    src.buffer = buffer;
    if (typeof ctx.createBiquadFilter === "function") {
      const bodyEq = ctx.createBiquadFilter();
      bodyEq.type = "peaking";
      bodyEq.frequency.value = 112;
      bodyEq.Q.value = 2.0;
      bodyEq.gain.value = 5.2;
      src.connect(bodyEq);
      bodyEq.connect(ctx.destination);
    } else {
      src.connect(ctx.destination);
    }
    src.start(ctx.currentTime + Math.max(0, delaySec));
  }

  pluckMidi(midi, delaySec = 0, durationSec = 1.35, gainVal = 0.34) {
    const hz = 440.0 * Math.pow(2, (midi - 69) / 12.0);
    const bright = midi < 45 ? 0.996 : 0.992;
    this.pluckFrequency(hz, delaySec, durationSec, gainVal, bright);
  }

  strumMidiArray(midiNotes = [], gainVal = 0.26) {
    for (let i = 0; i < midiNotes.length; i++) {
      this.pluckMidi(midiNotes[i], i * 0.022, 1.5, gainVal);
    }
  }

  /**
   * 调音准音锁定时的清脆双泛音“叮”提示音
   */
  playSuccessChime() {
    const ctx = this.ensureContext();
    if (!ctx) return;
    [880, 1318.5].forEach((freq, idx) => {
      const osc = ctx.createOscillator();
      const g = ctx.createGain();
      osc.type = "sine";
      osc.frequency.value = freq;
      const t0 = ctx.currentTime + idx * 0.055;
      g.gain.setValueAtTime(0.18, t0);
      g.gain.exponentialRampToValueAtTime(0.001, t0 + 0.28);
      osc.connect(g);
      g.connect(ctx.destination);
      osc.start(t0);
      osc.stop(t0 + 0.3);
    });
  }

  /**
   * 合成节拍器与鼓组音色 (kick / snare / hihat / woodblock)
   */
  playDrumHit(type = "hihat", delaySec = 0, gainScale = 1.0) {
    const ctx = this.ensureContext();
    if (!ctx) return;
    const sr = ctx.sampleRate || 44100;
    const t0 = ctx.currentTime + Math.max(0, delaySec);

    if (type === "kick" || type === "accent") {
      const osc = ctx.createOscillator();
      const g = ctx.createGain();
      osc.type = "sine";
      const startF = type === "accent" ? 1150 : 145;
      const endF = type === "accent" ? 820 : 42;
      osc.frequency.setValueAtTime(startF, t0);
      osc.frequency.exponentialRampToValueAtTime(endF, t0 + 0.09);
      g.gain.setValueAtTime(0.32 * gainScale, t0);
      g.gain.exponentialRampToValueAtTime(0.001, t0 + 0.12);
      osc.connect(g);
      g.connect(ctx.destination);
      osc.start(t0);
      osc.stop(t0 + 0.13);
      return;
    }

    if (type === "click") {
      const osc = ctx.createOscillator();
      const g = ctx.createGain();
      osc.type = "triangle";
      osc.frequency.value = 760;
      g.gain.setValueAtTime(0.2 * gainScale, t0);
      g.gain.exponentialRampToValueAtTime(0.001, t0 + 0.06);
      osc.connect(g);
      g.connect(ctx.destination);
      osc.start(t0);
      osc.stop(t0 + 0.07);
      return;
    }

    // snare / hihat 短促滤波噪声
    const dur = type === "snare" ? 0.11 : 0.045;
    const len = Math.floor(sr * dur);
    const buf = ctx.createBuffer(1, len, sr);
    const data = buf.getChannelData(0);
    for (let i = 0; i < len; i++) {
      const env = Math.exp((-i / len) * (type === "snare" ? 5 : 9));
      data[i] = (Math.random() * 2 - 1) * env * (type === "snare" ? 0.22 : 0.11) * gainScale;
    }
    const src = ctx.createBufferSource();
    src.buffer = buf;
    src.connect(ctx.destination);
    src.start(t0);
  }

  /**
   * 生成真实拨弦单音 Int16 PCM 帧（供开发者工具无物理麦克风环境下直接注入调音引擎验证全链路！）
   */
  generateSyntheticGuitarFrameInt16(freqHz, sampleRate = 22050, numSamples = 2048) {
    const int16 = new Int16Array(numSamples);
    for (let i = 0; i < numSamples; i++) {
      const t = i / sampleRate;
      // 模拟真实木吉他谐波结构：基频 + 强二次泛音 + 三次泛音 + 微弱环境底噪
      const sig =
        0.52 * Math.sin(2 * Math.PI * freqHz * t) +
        0.34 * Math.sin(2 * Math.PI * freqHz * 2 * t) +
        0.14 * Math.sin(2 * Math.PI * freqHz * 3 * t) +
        (Math.random() - 0.5) * 0.02;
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
  }

  /**
   * 播放多轨合成伴奏并回调当前小节/拍进度（支持独立开关四轨、移调、0.5x~1.25x 变速及 A-B 小节循环）
   */
  startMultiTrackPlayback(song, getPlaybackState, onTick) {
    this.stopSongPlayback();
    this.ensureContext();
    this.isPlayingSong = true;

    const stems = song.stems || { lead: [], guitar: [], bass: [], drums: [] };
    const totalMs = song.total_ms || 8000;
    const beatsPerBar = song.beats_per_bar || 4;
    const msPerBar = (60000 / (song.bpm || 80)) * beatsPerBar;

    let cursorMs = 0;
    let lastTickWall = Date.now();

    const triggerRange = (fromMs, toMs, state) => {
      const semi = state.transpose || 0;
      const mutes = state.stemMute || {};

      if (!mutes.lead) {
        (stems.lead || []).forEach((ev) => {
          if (ev.ms >= fromMs && ev.ms < toMs) {
            (ev.midis || []).forEach((m, idx) => this.pluckMidi(m + semi, idx * 0.012, 0.9, 0.34));
          }
        });
      }
      if (!mutes.guitar) {
        (stems.guitar || []).forEach((ev) => {
          if (ev.ms >= fromMs && ev.ms < toMs) {
            this.strumMidiArray((ev.midis || []).map((m) => m + semi), 0.19);
          }
        });
      }
      if (!mutes.bass) {
        (stems.bass || []).forEach((ev) => {
          if (ev.ms >= fromMs && ev.ms < toMs) {
            this.pluckMidi(ev.midi + semi, 0, 1.1, 0.30);
          }
        });
      }
      if (!mutes.drums) {
        (stems.drums || []).forEach((ev) => {
          if (ev.ms >= fromMs && ev.ms < toMs) {
            this.playDrumHit(ev.type, 0, 0.85);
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
      const curBeat = Math.floor((cursorMs % msPerBar) / (msPerBar / beatsPerBar)) + 1;
      if (typeof onTick === "function") {
        onTick({ cursorMs, totalMs, bar: curBar, beat: curBeat });
      }
    }, 45);
  }
}

module.exports = {
  GuitarAudioSynth,
};
