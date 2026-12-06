/**
 * 工业级高精度调音器核心 DSP 引擎 (MPM / NSDF + 抛物线插值 + RingBuffer + WASM 加速)
 * 专为微信小程序优化：
 *   1. 内置 2048 点固定长度 RingBuffer，彻底解决安卓/iOS RecorderManager 帧大小不恒定问题
 *   2. 自动加载 /core/pitch.wasm (WXWebAssembly) 加速核心 NSDF 内层循环，同时内置纯 TypedArray 无缝兜底
 *   3. 具备能量声门 (Noise Gate)、八度泛音抑制、EMA 指针阻尼平滑与连续准音锁定判定
 */

const NOTE_NAMES = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"];

class PitchTunerEngine {
  constructor(options = {}) {
    this.sampleRate = options.sampleRate || 22050;
    this.windowSize = options.windowSize || 2048;
    this.hopSize = options.hopSize || 512;
    this.a4Hz = options.a4Hz || 440;
    this.rmsGate = options.rmsGate || 0.012;
    this.peakThresholdRatio = 0.85;

    // 环形缓冲区适配任意长度的 onFrameRecorded Int16 PCM 分片
    this.ringBuffer = new Float32Array(this.windowSize);
    this.workFrame = new Float32Array(this.windowSize);
    this.nsdfBuffer = new Float32Array(this.windowSize);
    this.writePos = 0;
    this.samplesSinceLastProcess = 0;
    this.filledSamples = 0;

    // 状态平滑与锁定计数器
    this.smoothedHz = 0;
    this.lockCounter = 0;
    this.wasmExports = null;
    this.wasmHeapF32 = null;
  }

  initWasm(wasmPath = "/core/pitch.wasm") {
    try {
      const wasmGlobal = typeof WXWebAssembly !== "undefined"
        ? WXWebAssembly
        : (typeof WebAssembly !== "undefined" ? WebAssembly : null);
      if (!wasmGlobal || typeof wasmGlobal.instantiate !== "function") return;

      wasmGlobal.instantiate(wasmPath, {}).then((res) => {
        const inst = res.instance || res;
        if (inst && inst.exports && inst.exports.compute_nsdf) {
          this.wasmExports = inst.exports;
          this.wasmHeapF32 = new Float32Array(inst.exports.memory.buffer);
        }
      }).catch(() => {
        // 开发环境或旧基础库自动使用内置 TypedArray MPM 引擎
      });
    } catch (e) {
      // 安全降级
    }
  }

  setA4(hz) {
    this.a4Hz = Math.max(415, Math.min(465, Number(hz) || 440));
  }

  reset() {
    this.smoothedHz = 0;
    this.lockCounter = 0;
    this.filledSamples = 0;
    this.samplesSinceLastProcess = 0;
  }

  /**
   * 喂入 RecorderManager.onFrameRecorded 返回的 Int16 ArrayBuffer
   * @returns {Object|null} 最新识别结果或 null
   */
  pushPcmInt16Buffer(arrayBuffer, targetStrings = [], lockedStringNum = null) {
    if (!arrayBuffer || arrayBuffer.byteLength < 2) return null;
    const int16 = new Int16Array(arrayBuffer);
    const floats = new Float32Array(int16.length);
    for (let i = 0; i < int16.length; i++) {
      floats[i] = int16[i] / 32768.0;
    }
    return this.pushFloat32Samples(floats, targetStrings, lockedStringNum);
  }

  pushFloat32Samples(samples, targetStrings = [], lockedStringNum = null) {
    let latestResult = null;
    const N = this.windowSize;

    for (let i = 0; i < samples.length; i++) {
      this.ringBuffer[this.writePos] = samples[i];
      this.writePos = (this.writePos + 1) % N;
      if (this.filledSamples < N) this.filledSamples++;
      this.samplesSinceLastProcess++;

      if (this.filledSamples >= N && this.samplesSinceLastProcess >= this.hopSize) {
        this.samplesSinceLastProcess = 0;
        // 按时间顺序展开环形队列至连续工作帧
        for (let k = 0; k < N; k++) {
          this.workFrame[k] = this.ringBuffer[(this.writePos + k) % N];
        }
        latestResult = this.analyzeFrame(this.workFrame, targetStrings, lockedStringNum);
      }
    }
    return latestResult;
  }

  analyzeFrame(frame, targetStrings = [], lockedStringNum = null) {
    const N = frame.length;
    // 1. 消除直流偏置 & 计算 RMS 能量门限
    let mean = 0;
    for (let i = 0; i < N; i++) mean += frame[i];
    mean /= N;

    let sqSum = 0;
    for (let i = 0; i < N; i++) {
      const v = frame[i] - mean;
      frame[i] = v;
      sqSum += v * v;
    }
    const rms = Math.sqrt(sqSum / N);
    if (rms < this.rmsGate) {
      this.lockCounter = Math.max(0, this.lockCounter - 1);
      return { silent: true, rms };
    }

    // 2. 搜索范围：最低支持四弦贝斯 E1 (41.2Hz) 附近 -> 最高 1100Hz
    const tauMin = Math.max(2, Math.floor(this.sampleRate / 1100));
    const tauMax = Math.min(N - 2, Math.ceil(this.sampleRate / 36));

    // 3. 计算归一化平方差函数 NSDF (优先调用 WASM 线性内存算子)
    let nsdf = this.nsdfBuffer;
    if (this.wasmExports && this.wasmHeapF32 && N <= 2048) {
      this.wasmHeapF32.set(frame, 0);
      this.wasmExports.compute_nsdf(N, tauMin, tauMax);
      // offset 8192 bytes = float index 2048
      nsdf = this.wasmHeapF32.subarray(2048, 2048 + N);
    } else {
      for (let tau = tauMin; tau < tauMax; tau++) {
        let acf = 0;
        let norm = 1e-9;
        const limit = N - tau;
        for (let j = 0; j < limit; j++) {
          const a = frame[j];
          const b = frame[j + tau];
          acf += a * b;
          norm += a * a + b * b;
        }
        nsdf[tau] = (2.0 * acf) / norm;
      }
    }

    // 4. MPM 正向过零局部峰值拾取 (Peak Picking)
    const peaks = [];
    let inPositive = false;
    let maxTau = -1;
    let maxVal = -1;

    for (let tau = tauMin; tau < tauMax; tau++) {
      const val = nsdf[tau];
      if (val > 0) {
        inPositive = true;
        if (val > maxVal) {
          maxVal = val;
          maxTau = tau;
        }
      } else if (inPositive) {
        if (maxTau > 0) peaks.push({ tau: maxTau, val: maxVal });
        inPositive = false;
        maxTau = -1;
        maxVal = -1;
      }
    }
    if (inPositive && maxTau > 0) peaks.push({ tau: maxTau, val: maxVal });
    if (!peaks.length) return { silent: true, rms };

    let globalMax = 0;
    for (let i = 0; i < peaks.length; i++) {
      if (peaks[i].val > globalMax) globalMax = peaks[i].val;
    }
    // 清晰度置信度不足（环境杂音/说话声）直接滤除
    if (globalMax < 0.48) return { silent: true, rms, clarity: globalMax };

    const cutoff = globalMax * this.peakThresholdRatio;
    let chosen = peaks[0];
    for (let i = 0; i < peaks.length; i++) {
      if (peaks[i].val >= cutoff) {
        chosen = peaks[i];
        break;
      }
    }

    // 5. 三点抛物线插值提升至亚采样 < 0.3 cent 精度
    let refinedTau = chosen.tau;
    const t0 = chosen.tau;
    if (t0 > tauMin && t0 < tauMax - 1) {
      const y0 = nsdf[t0 - 1];
      const y1 = nsdf[t0];
      const y2 = nsdf[t0 + 1];
      const denom = 2.0 * (2.0 * y1 - y0 - y2);
      if (Math.abs(denom) > 1e-9) {
        refinedTau = t0 + (y2 - y0) / denom;
      }
    }

    const rawHz = this.sampleRate / refinedTau;

    // 6. EMA 阻尼平滑（若大幅换弦跳跃超过 1.5 个半音则立即重置跟随）
    if (this.smoothedHz <= 0 || Math.abs(12 * Math.log2(rawHz / this.smoothedHz)) > 1.5) {
      this.smoothedHz = rawHz;
    } else {
      this.smoothedHz = 0.38 * rawHz + 0.62 * this.smoothedHz;
    }

    return this.mapFrequencyToTarget(this.smoothedHz, globalMax, rms, targetStrings, lockedStringNum);
  }

  mapFrequencyToTarget(hz, clarity, rms, targetStrings = [], lockedStringNum = null) {
    const exactMidi = 69 + 12 * Math.log2(hz / this.a4Hz);
    const chromaMidi = Math.round(exactMidi);
    const chromaCents = Math.round((exactMidi - chromaMidi) * 100);
    const chromaNote = NOTE_NAMES[((chromaMidi % 12) + 12) % 12] + (Math.floor(chromaMidi / 12) - 1);

    // 若为半音阶模式或未传入目标琴弦
    if (!targetStrings || !targetStrings.length) {
      const inTune = Math.abs(chromaCents) <= 3;
      this.lockCounter = inTune ? Math.min(12, this.lockCounter + 1) : 0;
      return {
        silent: false,
        hz: Number(hz.toFixed(1)),
        clarity: Number(clarity.toFixed(2)),
        rms: Number(rms.toFixed(3)),
        note: chromaNote,
        pitchClass: NOTE_NAMES[((chromaMidi % 12) + 12) % 12],
        cents: chromaCents,
        inTune,
        locked: this.lockCounter >= 4,
        overTension: false,
        matchedString: null,
      };
    }

    // 匹配最近琴弦（或手动锁定的单弦）
    let matched = targetStrings[0];
    if (lockedStringNum !== null) {
      const found = targetStrings.find((s) => s.string === lockedStringNum);
      if (found) matched = found;
    } else {
      let minDiff = Infinity;
      for (let i = 0; i < targetStrings.length; i++) {
        const s = targetStrings[i];
        const targetHz = this.a4Hz * Math.pow(2, (s.midi - 69) / 12);
        const diffSemitones = Math.abs(12 * Math.log2(hz / targetHz));
        if (diffSemitones < minDiff) {
          minDiff = diffSemitones;
          matched = s;
        }
      }
    }

    const targetHz = this.a4Hz * Math.pow(2, (matched.midi - 69) / 12);
    const rawCents = 1200 * Math.log2(hz / targetHz);
    const clampedCents = Math.max(-50, Math.min(50, Math.round(rawCents)));
    const inTune = Math.abs(rawCents) <= 3.5;
    this.lockCounter = inTune ? Math.min(12, this.lockCounter + 1) : 0;

    // 防断弦保护：高于目标音超过 200 cents (2个半音) 发出松弦警报
    const overTension = rawCents > 200;

    let hint = "音准完美";
    if (overTension) hint = "⚠️ 音高过高！请立即逆时针松弦防断弦";
    else if (rawCents < -12) hint = "音偏低 · 请旋紧琴弦 ↑";
    else if (rawCents < -3.5) hint = "略偏低 · 微调旋紧 ↑";
    else if (rawCents > 12) hint = "音偏高 · 请放松琴弦 ↓";
    else if (rawCents > 3.5) hint = "略偏高 · 微调放松 ↓";

    return {
      silent: false,
      hz: Number(hz.toFixed(1)),
      targetHz: Number(targetHz.toFixed(1)),
      clarity: Number(clarity.toFixed(2)),
      rms: Number(rms.toFixed(3)),
      note: matched.note,
      pitchClass: matched.pitch_class,
      detectedNote: chromaNote,
      cents: clampedCents,
      rawCents: Math.round(rawCents),
      inTune,
      locked: this.lockCounter >= 4,
      overTension,
      hint,
      matchedString: matched.string,
    };
  }
}

module.exports = {
  PitchTunerEngine,
  NOTE_NAMES,
};
