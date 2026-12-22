package com.guitatuna.app.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 袋鼠调音 DSP 核心算子 v3.3
 * 核心能力：
 *   1. MPM (NSDF) + 抛物线亚采样插值 + 失踪基频重建 (HPS 子谐波补偿)
 *   2. 自发声屏蔽窗 (muteDetectionForMs / muteDetectionForFrames) 防止扬声器回麦
 *   3. 自适应底噪门限 (3x 滚动底噪平滑)
 *   4. 起音瞬态跳过 (~93ms / 4帧)、5 帧中值滤波、八度跳变 3 帧确认抑制
 *   5. 自动切弦滞回 (~140ms / 6帧) 与 >= 0.5s (22 帧) 稳定锁定判定
 */
public class PitchDspEngine {

    public static final String[] NOTE_NAMES = {
        "C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"
    };

    /** 供 UI 选择提示文案/颜色的稳定提示码，替代脆弱的中文字符串匹配。 */
    public enum PitchHintCode {
        CHROMA_LOCKED, CHROMA_FLAT, CHROMA_SHARP, LOCKED, HOLD_STEADY, CLOSE,
        OVER_TENSION, OCTAVE_SUSPECTED, FLAT_FAR, FLAT_SLIGHT, SHARP_FAR, SHARP_SLIGHT
    }

    public static class TargetString {
        public final int stringNum;
        public final String note;
        public final String pitchClass;
        public final int midi;
        public final double hz;

        public TargetString(int stringNum, String note, String pitchClass, int midi, double hz) {
            this.stringNum = stringNum;
            this.note = note;
            this.pitchClass = pitchClass;
            this.midi = midi;
            this.hz = hz;
        }
    }

    public static class PitchResult {
        public final boolean silent;
        public final double hz;
        public final double targetHz;
        public final double clarity;
        public final double rms;
        public final String note;
        public final int cents;
        public final boolean inTune;
        public final boolean locked;
        public final boolean overTension;
        public final int matchedString;
        public final String hint;
        public final int stabilityPercent;
        public final float[] centHistory;
        public final int octaveJumpCount;
        public final long timeToLockMs;
        public final PitchHintCode hintCode;
        public final boolean octaveSuspected;

        public PitchResult(
            boolean silent, double hz, double targetHz, double clarity, double rms,
            String note, int cents, boolean inTune, boolean locked,
            boolean overTension, int matchedString, String hint,
            int stabilityPercent, float[] centHistory
        ) {
            this(
                silent, hz, targetHz, clarity, rms, note, cents, inTune, locked,
                overTension, matchedString, hint, stabilityPercent, centHistory, 0, -1L
            );
        }

        public PitchResult(
            boolean silent, double hz, double targetHz, double clarity, double rms,
            String note, int cents, boolean inTune, boolean locked,
            boolean overTension, int matchedString, String hint,
            int stabilityPercent, float[] centHistory,
            int octaveJumpCount, long timeToLockMs
        ) {
            this(
                silent, hz, targetHz, clarity, rms, note, cents, inTune, locked,
                overTension, matchedString, hint, stabilityPercent, centHistory,
                octaveJumpCount, timeToLockMs, PitchHintCode.HOLD_STEADY, false
            );
        }

        public PitchResult(
            boolean silent, double hz, double targetHz, double clarity, double rms,
            String note, int cents, boolean inTune, boolean locked,
            boolean overTension, int matchedString, String hint,
            int stabilityPercent, float[] centHistory,
            int octaveJumpCount, long timeToLockMs,
            PitchHintCode hintCode, boolean octaveSuspected
        ) {
            this.silent = silent;
            this.hz = hz;
            this.targetHz = targetHz;
            this.clarity = clarity;
            this.rms = rms;
            this.note = note;
            this.cents = cents;
            this.inTune = inTune;
            this.locked = locked;
            this.overTension = overTension;
            this.matchedString = matchedString;
            this.hint = hint;
            this.stabilityPercent = stabilityPercent;
            this.centHistory = centHistory;
            this.octaveJumpCount = octaveJumpCount;
            this.timeToLockMs = timeToLockMs;
            this.hintCode = hintCode;
            this.octaveSuspected = octaveSuspected;
        }

        public static PitchResult silentResult(double rms, float[] history) {
            return silentResult(rms, history, 0, -1L);
        }

        public static PitchResult silentResult(
            double rms, float[] history, int octaveJumpCount, long timeToLockMs
        ) {
            return new PitchResult(
                true, 0, 0, 0, rms, "--", 0, false, false, false, -1, "", 0,
                history, octaveJumpCount, timeToLockMs
            );
        }
    }

    private final int sampleRate;
    private final int windowSize;
    private final int hopSize;
    private double a4Hz = 440.0;
    // 0=STANDARD(默认，保持既有行为与全部回归测试), 1=NOISY_ROOM, 2=SOFT_PLUCK
    private int sensitivityMode = 0;

    private static final double PEAK_THRESHOLD_RATIO = 0.85;
    private static final int HISTORY_LEN = 72;
    private static final int ONSET_SKIP_FRAMES = 4;      // ~93ms @ 22050Hz/512hop
    private static final int MEDIAN_WINDOW = 5;
    private static final int OCTAVE_CONFIRM_FRAMES = 3;
    private static final int STRING_HYSTERESIS_FRAMES = 6; // ~140ms
    private static final int LOCK_REQUIRED_FRAMES = 22;    // ~510ms >= 0.5s

    private final float[] ringBuffer;
    private final float[] workFrame;
    private final float[] filteredFrame;
    private final float[] nsdfBuffer;
    private final float[] historyRing = new float[HISTORY_LEN];

    private final boolean useLpf;
    private final double lpfB0;
    private final double lpfB1;
    private final double lpfB2;
    private final double lpfA1;
    private final double lpfA2;
    private int historyWritePos = 0;
    private int historyCount = 0;

    private int writePos = 0;
    private int filledSamples = 0;
    private int samplesSinceLastProcess = 0;

    // 状态机状态
    private double noiseFloorRms = 0.0025;
    private double smoothedHz = 0.0;
    private int lockCounter = 0;
    private int onsetFrameCount = 0;
    private long onsetFrameClockMs = 0L;
    private long totalFrameCount = 0L;
    private long firstLockElapsedMs = -1L;

    // 中值滤波环形窗口
    private final double[] medianRing = new double[MEDIAN_WINDOW];
    private int medianCount = 0;
    private int medianPos = 0;

    // 八度跳变抑制状态
    private double pendingOctaveHz = 0.0;
    private int pendingOctaveFrames = 0;
    private int octaveJumpCount = 0;

    // 跨弦大跳变防抖
    private double pendingBigJumpHz = 0.0;
    private int pendingBigJumpFrames = 0;

    // 切弦滞回状态
    private int activeMatchedString = -1;
    private int pendingSwitchString = -1;
    private int pendingSwitchFrames = 0;

    // 自发声屏蔽状态
    private volatile long muteUntilWallMs = 0L;
    private int muteFramesRemaining = 0;

    // Auto 模式下，若已观测到当前弦被连续拉高，锁定当前弦防止跨过邻弦中点时掩盖过张力风险
    private boolean monotonicTighteningFromCurrent = false;

    public PitchDspEngine(int sampleRate, int windowSize, int hopSize) {
        this.sampleRate = sampleRate;
        this.windowSize = windowSize;
        this.hopSize = hopSize;
        this.ringBuffer = new float[windowSize];
        this.workFrame = new float[windowSize];
        this.filteredFrame = new float[windowSize];
        this.nsdfBuffer = new float[windowSize];
        if (sampleRate > 3600) {
            double w0 = 2.0 * Math.PI * 1500.0 / sampleRate;
            double cosW0 = Math.cos(w0);
            double alpha = Math.sin(w0) / (2.0 * 0.7071067811865476);
            double a0 = 1.0 + alpha;
            this.lpfB0 = ((1.0 - cosW0) * 0.5) / a0;
            this.lpfB1 = (1.0 - cosW0) / a0;
            this.lpfB2 = this.lpfB0;
            this.lpfA1 = (-2.0 * cosW0) / a0;
            this.lpfA2 = (1.0 - alpha) / a0;
            this.useLpf = true;
        } else {
            this.lpfB0 = 1.0;
            this.lpfB1 = 0.0;
            this.lpfB2 = 0.0;
            this.lpfA1 = 0.0;
            this.lpfA2 = 0.0;
            this.useLpf = false;
        }
    }

    public synchronized void setA4Hz(double hz) {
        this.a4Hz = Math.max(415.0, Math.min(465.0, hz));
    }

    public synchronized double getA4Hz() {
        return this.a4Hz;
    }

    /**
     * 灵敏度模式：0=STANDARD（默认，行为与所有既有测试完全一致）；
     * 1=NOISY_ROOM（适度提高动态门限与 clarity 门抗噪）；
     * 2=SOFT_PLUCK（放宽弱音门限，便于轻拨拾取）。
     */
    public synchronized void setSensitivityMode(int mode) {
        this.sensitivityMode = Math.max(0, Math.min(2, mode));
    }

    public synchronized int getSensitivityMode() {
        return this.sensitivityMode;
    }

    private double computeEffectiveGate() {
        if (sensitivityMode == 1) {
            return Math.max(0.006, Math.min(0.035, noiseFloorRms * 4.0));
        }
        if (sensitivityMode == 2) {
            return Math.max(0.0015, Math.min(0.018, noiseFloorRms * 2.0));
        }
        return Math.max(0.004, Math.min(0.025, noiseFloorRms * 3.0));
    }

    private float clarityGate() {
        if (sensitivityMode == 1) return 0.52f;
        if (sensitivityMode == 2) return 0.40f;
        return 0.45f;
    }

    private float chromaLockClarity() {
        if (sensitivityMode == 1) return 0.60f;
        if (sensitivityMode == 2) return 0.48f;
        return 0.52f;
    }

    private float targetLockClarity() {
        if (sensitivityMode == 1) return 0.58f;
        if (sensitivityMode == 2) return 0.46f;
        return 0.50f;
    }

    /**
     * 屏蔽拾音检测（用于播放参考音或锁定提示音期间防止扬声器回麦）
     */
    public synchronized void muteDetectionForMs(long durationMs) {
        if (durationMs <= 0) return;
        long target = System.currentTimeMillis() + durationMs;
        if (target > this.muteUntilWallMs) {
            this.muteUntilWallMs = target;
        }
        this.lockCounter = 0;
        this.onsetFrameCount = 0;
        this.medianCount = 0;
        this.medianPos = 0;
        this.smoothedHz = 0.0;
    }

    /**
     * 基于处理帧数的确定性屏蔽（便于离线回归测试验证）
     */
    public synchronized void muteDetectionForFrames(int frames) {
        if (frames <= 0) return;
        this.muteFramesRemaining = Math.max(this.muteFramesRemaining, frames);
        this.lockCounter = 0;
        this.onsetFrameCount = 0;
        this.medianCount = 0;
        this.medianPos = 0;
        this.smoothedHz = 0.0;
    }

    public synchronized void reset() {
        this.smoothedHz = 0.0;
        this.lockCounter = 0;
        this.onsetFrameCount = 0;
        this.onsetFrameClockMs = 0L;
        this.firstLockElapsedMs = -1L;
        this.filledSamples = 0;
        this.samplesSinceLastProcess = 0;
        this.historyCount = 0;
        this.historyWritePos = 0;
        this.medianCount = 0;
        this.medianPos = 0;
        this.pendingOctaveHz = 0.0;
        this.pendingOctaveFrames = 0;
        this.octaveJumpCount = 0;
        this.pendingBigJumpHz = 0.0;
        this.pendingBigJumpFrames = 0;
        this.activeMatchedString = -1;
        this.pendingSwitchString = -1;
        this.pendingSwitchFrames = 0;
        this.noiseFloorRms = 0.0025;
        this.muteUntilWallMs = 0L;
        this.muteFramesRemaining = 0;
        this.monotonicTighteningFromCurrent = false;
    }

    private float[] snapshotHistory() {
        float[] snap = new float[historyCount];
        int start = (historyWritePos - historyCount + HISTORY_LEN) % HISTORY_LEN;
        for (int i = 0; i < historyCount; i++) {
            snap[i] = historyRing[(start + i) % HISTORY_LEN];
        }
        return snap;
    }

    private int recordHistoryAndComputeStability(int centsVal) {
        historyRing[historyWritePos] = centsVal;
        historyWritePos = (historyWritePos + 1) % HISTORY_LEN;
        if (historyCount < HISTORY_LEN) historyCount++;

        int recent = Math.min(historyCount, 16);
        if (recent < 3) return -1;
        double mean = 0.0;
        for (int i = 0; i < recent; i++) {
            int idx = (historyWritePos - 1 - i + HISTORY_LEN) % HISTORY_LEN;
            mean += historyRing[idx];
        }
        mean /= recent;
        double var = 0.0;
        for (int i = 0; i < recent; i++) {
            int idx = (historyWritePos - 1 - i + HISTORY_LEN) % HISTORY_LEN;
            double d = historyRing[idx] - mean;
            var += d * d;
        }
        double stdCents = Math.sqrt(var / recent);
        return (int) Math.round(Math.max(0.0, Math.min(100.0, 100.0 - stdCents * 4.5)));
    }

    private double pushMedianAndGet(double hz) {
        medianRing[medianPos] = hz;
        medianPos = (medianPos + 1) % MEDIAN_WINDOW;
        if (medianCount < MEDIAN_WINDOW) medianCount++;
        double[] copy = new double[medianCount];
        System.arraycopy(medianRing, 0, copy, 0, medianCount);
        Arrays.sort(copy);
        return copy[medianCount / 2];
    }

    /** 在 [startTau, endTau) 区间收集 NSDF 正峰，供 MPM 峰值挑选使用。 */
    private static void collectPeriodicPeaks(
        float[] nsdf, int startTau, int endTau,
        List<Integer> peakTaus, List<Float> peakVals
    ) {
        boolean inPos = false;
        int curMaxTau = -1;
        float curMaxVal = -1.0f;
        for (int tau = startTau; tau < endTau; tau++) {
            float val = nsdf[tau];
            if (val > 0.0f) {
                inPos = true;
                if (val > curMaxVal) {
                    curMaxVal = val;
                    curMaxTau = tau;
                }
            } else if (inPos) {
                if (curMaxTau > 0) {
                    peakTaus.add(curMaxTau);
                    peakVals.add(curMaxVal);
                }
                inPos = false;
                curMaxTau = -1;
                curMaxVal = -1.0f;
            }
        }
        if (inPos && curMaxTau > 0) {
            peakTaus.add(curMaxTau);
            peakVals.add(curMaxVal);
        }
    }

    private double goertzelProbe(float[] frame, double freq) {
        if (freq <= 20.0 || freq >= sampleRate * 0.45) return 0.0;
        int n = frame.length;
        double omega = (2.0 * Math.PI * freq) / sampleRate;
        double coeff = 2.0 * Math.cos(omega);
        double q0, q1 = 0.0, q2 = 0.0;
        for (int i = 0; i < n; i++) {
            double hann = 0.5 - 0.5 * Math.cos((2.0 * Math.PI * i) / (n - 1));
            q0 = coeff * q1 - q2 + frame[i] * hann;
            q2 = q1;
            q1 = q0;
        }
        return Math.sqrt(Math.max(0.0, q1 * q1 + q2 * q2 - q1 * q2 * coeff));
    }

    public synchronized PitchResult pushPcm16(
        short[] pcmBuffer, int readCount, List<TargetString> targets, Integer lockedStringNum
    ) {
        PitchResult latest = null;
        final int n = this.windowSize;

        for (int i = 0; i < readCount; i++) {
            ringBuffer[writePos] = pcmBuffer[i] / 32768.0f;
            writePos = (writePos + 1) % n;
            if (filledSamples < n) filledSamples++;
            samplesSinceLastProcess++;

            if (filledSamples >= n && samplesSinceLastProcess >= hopSize) {
                samplesSinceLastProcess = 0;
                for (int k = 0; k < n; k++) {
                    workFrame[k] = ringBuffer[(writePos + k) % n];
                }
                totalFrameCount++;
                latest = analyzeFrame(workFrame, targets, lockedStringNum);
            }
        }
        return latest;
    }

    private void applyBiquadPass(float[] src, float[] dst) {
        double x1 = 0.0, x2 = 0.0, y1 = 0.0, y2 = 0.0;
        for (int i = 0; i < src.length; i++) {
            double x0 = src[i];
            double y0 = lpfB0 * x0 + lpfB1 * x1 + lpfB2 * x2 - lpfA1 * y1 - lpfA2 * y2;
            dst[i] = (float) y0;
            x2 = x1;
            x1 = x0;
            y2 = y1;
            y1 = y0;
        }
    }

    private void onSilentFrame(double rms) {
        if (rms < 0.03) {
            noiseFloorRms = 0.92 * noiseFloorRms + 0.08 * rms;
        }
        onsetFrameCount = 0;
        firstLockElapsedMs = -1L;
        lockCounter = Math.max(0, lockCounter - 2);
        pendingOctaveFrames = 0;
        pendingBigJumpFrames = 0;
        pendingSwitchFrames = 0;
        monotonicTighteningFromCurrent = false;
    }

    private PitchResult analyzeFrame(float[] frame, List<TargetString> targets, Integer lockedStringNum) {
        final int n = frame.length;
        double mean = 0.0;
        for (int i = 0; i < n; i++) mean += frame[i];
        mean /= n;

        double sqSum = 0.0;
        for (int i = 0; i < n; i++) {
            float v = (float) (frame[i] - mean);
            frame[i] = v;
            sqSum += v * v;
        }
        double rms = Math.sqrt(sqSum / n);

        // 自发声屏蔽期间直接静音返回
        if (muteFramesRemaining > 0) {
            muteFramesRemaining--;
            onSilentFrame(rms);
            return PitchResult.silentResult(rms, snapshotHistory(), octaveJumpCount, firstLockElapsedMs);
        }
        if (muteUntilWallMs > 0L && System.currentTimeMillis() < muteUntilWallMs) {
            onSilentFrame(rms);
            return PitchResult.silentResult(rms, snapshotHistory(), octaveJumpCount, firstLockElapsedMs);
        }

        double effectiveGate = computeEffectiveGate();
        if (rms < effectiveGate) {
            onSilentFrame(rms);
            return PitchResult.silentResult(rms, snapshotHistory(), octaveJumpCount, firstLockElapsedMs);
        }

        if (useLpf) {
            applyBiquadPass(frame, filteredFrame);
            applyBiquadPass(filteredFrame, filteredFrame);
        } else {
            System.arraycopy(frame, 0, filteredFrame, 0, n);
        }

        int tauMin = Math.max(2, sampleRate / 1100);
        int tauMax = Math.min(n - 2, (int) Math.ceil(sampleRate / 34.0));

        for (int tau = 1; tau < tauMax; tau++) {
            double acf = 0.0;
            double norm = 1e-9;
            int limit = n - tau;
            for (int j = 0; j < limit; j++) {
                float a = filteredFrame[j];
                float b = filteredFrame[j + tau];
                acf += a * b;
                norm += a * a + b * b;
            }
            nsdfBuffer[tau] = (float) ((2.0 * acf) / norm);
        }

        // Skip the initial zero-lag autocorrelation lobe before collecting periodic peaks
        int peakStartTau = 1;
        while (peakStartTau < tauMax && nsdfBuffer[peakStartTau] > 0.0f) {
            peakStartTau++;
        }
        int searchStart = Math.max(tauMin, peakStartTau);
        int searchEnd = tauMax;

        // 锁定单弦时把 MPM 的 tau 搜索区间收窄到目标频率 ±5 半音（安全 clamp 到 [tauMin, tauMax]）：
        // 既提升性能，又抑制相邻弦/泛音造成的八度误判；该窗口仍稳稳覆盖 A4 415~465Hz 与 Capo 0..7。
        int narrowLo = -1;
        int narrowHi = -1;
        if (lockedStringNum != null && targets != null) {
            TargetString lockedTarget = null;
            for (TargetString s : targets) {
                if (s.stringNum == lockedStringNum.intValue()) {
                    lockedTarget = s;
                    break;
                }
            }
            if (lockedTarget != null) {
                double lockedHz = a4Hz * Math.pow(2.0, (lockedTarget.midi - 69.0) / 12.0);
                if (lockedHz > 0.0) {
                    double lowHz = lockedHz * Math.pow(2.0, -5.0 / 12.0);
                    double highHz = lockedHz * Math.pow(2.0, 5.0 / 12.0);
                    narrowLo = Math.max(tauMin, (int) Math.floor(sampleRate / highHz));
                    narrowHi = Math.min(tauMax - 1, (int) Math.ceil(sampleRate / lowHz));
                }
            }
        }

        List<Integer> peakTaus = new ArrayList<>();
        List<Float> peakVals = new ArrayList<>();
        int effectiveStart = (narrowLo > searchStart) ? narrowLo : searchStart;
        int effectiveEnd = (narrowHi >= 0 && narrowHi + 1 < searchEnd) ? narrowHi + 1 : searchEnd;
        collectPeriodicPeaks(nsdfBuffer, effectiveStart, effectiveEnd, peakTaus, peakVals);
        // 窄窗内找不到周期峰（例如严重跑音/重调弦）时回退全区间，保证不漏检。
        if (peakVals.isEmpty() && (effectiveStart != searchStart || effectiveEnd != searchEnd)) {
            collectPeriodicPeaks(nsdfBuffer, searchStart, searchEnd, peakTaus, peakVals);
        }
        if (peakVals.isEmpty()) {
            onSilentFrame(rms);
            return PitchResult.silentResult(rms, snapshotHistory(), octaveJumpCount, firstLockElapsedMs);
        }

        float globalMax = 0.0f;
        for (float v : peakVals) {
            if (v > globalMax) globalMax = v;
        }
        if (globalMax < clarityGate()) {
            onSilentFrame(rms);
            return PitchResult.silentResult(rms, snapshotHistory(), octaveJumpCount, firstLockElapsedMs);
        }

        float threshold = (float) (globalMax * PEAK_THRESHOLD_RATIO);
        int chosenTau = peakTaus.get(0);
        float chosenVal = peakVals.get(0);
        for (int i = 0; i < peakVals.size(); i++) {
            if (peakVals.get(i) >= threshold) {
                chosenTau = peakTaus.get(i);
                chosenVal = peakVals.get(i);
                break;
            }
        }

        // 锁弦窄窗防护：若短 tau 区域被跳过，回查 tau/2 确认是否实际上把琴弦拧高了整八度（避免 2T 伪峰遮蔽高八度风险）
        if (effectiveStart > searchStart) {
            int halfTau = chosenTau / 2;
            if (halfTau >= searchStart && halfTau + 2 < chosenTau) {
                int lo = Math.max(searchStart, halfTau - 2);
                int hi = Math.min(chosenTau - 2, halfTau + 2);
                int halfPeakTau = -1;
                float halfPeakVal = -1.0f;
                for (int t = lo; t <= hi; t++) {
                    if (nsdfBuffer[t] > halfPeakVal) {
                        halfPeakVal = nsdfBuffer[t];
                        halfPeakTau = t;
                    }
                }
                if (halfPeakTau > 0 && halfPeakVal >= chosenVal * 0.88f) {
                    double fHalf = (double) sampleRate / halfPeakTau;
                    double fSub = (double) sampleRate / chosenTau;
                    double magHalf = goertzelProbe(filteredFrame, fHalf);
                    double magSub = goertzelProbe(filteredFrame, fSub);
                    double magThird = goertzelProbe(filteredFrame, fHalf * 1.5);
                    double oddRatio = Math.max(magSub, magThird) / Math.max(1e-6, magHalf);
                    if (magHalf > rms * n * 0.05 && magHalf > magSub * 1.25 && oddRatio < 0.08) {
                        chosenTau = halfPeakTau;
                        chosenVal = halfPeakVal;
                    }
                }
            }
        }

        // 失踪基频重建 (Missing-Fundamental HPS Compensation)
        int doubleTau = chosenTau * 2;
        if (doubleTau + 3 < tauMax) {
            float subPeak = -1.0f;
            int subTau = doubleTau;
            int searchLo = Math.max(tauMin, doubleTau - 4);
            int searchHi = Math.min(tauMax - 1, doubleTau + 4);
            for (int t = searchLo; t <= searchHi; t++) {
                if (nsdfBuffer[t] > subPeak) {
                    subPeak = nsdfBuffer[t];
                    subTau = t;
                }
            }
            if (subPeak > chosenVal + 0.025f) {
                double fCand = (double) sampleRate / chosenTau;
                double mag2f0 = goertzelProbe(filteredFrame, fCand);
                double mag1f0 = goertzelProbe(filteredFrame, fCand * 0.5);
                double mag3f0 = goertzelProbe(filteredFrame, fCand * 1.5);
                double oddRatio = Math.max(mag1f0, mag3f0) / Math.max(1e-6, mag2f0);
                if (mag2f0 > rms * n * 0.05 && oddRatio >= 0.12) {
                    chosenTau = subTau;
                }
            }
        }

        double refinedTau = chosenTau;
        if (chosenTau > tauMin && chosenTau < tauMax - 1) {
            double y0 = nsdfBuffer[chosenTau - 1];
            double y1 = nsdfBuffer[chosenTau];
            double y2 = nsdfBuffer[chosenTau + 1];
            double denom = 2.0 * (2.0 * y1 - y0 - y2);
            if (Math.abs(denom) > 1e-9) {
                refinedTau = chosenTau + (y2 - y0) / denom;
            }
        }

        double rawHz = sampleRate / refinedTau;
        if (onsetFrameCount == 0) {
            onsetFrameClockMs = (totalFrameCount * hopSize * 1000L) / sampleRate;
            firstLockElapsedMs = -1L;
        }
        onsetFrameCount++;

        // 起音瞬态阶段（前 ~93ms / 4帧）：不写入中值稳态滤波且禁止推进锁定计数器
        if (onsetFrameCount <= ONSET_SKIP_FRAMES) {
            return mapFrequency(rawHz, globalMax, rms, targets, lockedStringNum, true);
        }

        // 稳态阶段：八度跳变抑制 + 5 帧中值滤波 + 平滑
        if (smoothedHz <= 0.0) {
            double med = pushMedianAndGet(rawHz);
            smoothedHz = med;
        } else {
            double semiDiff = 12.0 * (Math.log(rawHz / smoothedHz) / Math.log(2.0));
            boolean isOctaveCandidate = Math.abs(Math.abs(semiDiff) - 12.0) <= 1.5;
            if (isOctaveCandidate) {
                if (pendingOctaveHz > 0.0
                    && Math.abs(12.0 * (Math.log(rawHz / pendingOctaveHz) / Math.log(2.0))) <= 1.5) {
                    pendingOctaveFrames++;
                } else {
                    pendingOctaveHz = rawHz;
                    pendingOctaveFrames = 1;
                }
                if (pendingOctaveFrames >= OCTAVE_CONFIRM_FRAMES) {
                    medianCount = 0;
                    medianPos = 0;
                    smoothedHz = pushMedianAndGet(rawHz);
                    pendingOctaveFrames = 0;
                } else {
                    octaveJumpCount++;
                }
            } else {
                pendingOctaveFrames = 0;
                if (Math.abs(semiDiff) > 1.5) {
                    if (pendingBigJumpHz > 0.0
                        && Math.abs(12.0 * (Math.log(rawHz / pendingBigJumpHz) / Math.log(2.0))) <= 1.2) {
                        pendingBigJumpFrames++;
                    } else {
                        pendingBigJumpHz = rawHz;
                        pendingBigJumpFrames = 1;
                    }
                    if (pendingBigJumpFrames >= 2) {
                        medianCount = 0;
                        medianPos = 0;
                        smoothedHz = pushMedianAndGet(rawHz);
                        pendingBigJumpFrames = 0;
                        lockCounter = 0;
                        if (Math.abs(semiDiff) > 1.8) {
                            monotonicTighteningFromCurrent = false;
                        }
                    }
                } else {
                    pendingBigJumpFrames = 0;
                    double med = pushMedianAndGet(rawHz);
                    smoothedHz = 0.50 * med + 0.50 * smoothedHz;
                }
            }
        }

        return mapFrequency(smoothedHz, globalMax, rms, targets, lockedStringNum, false);
    }

    private PitchResult mapFrequency(
        double hz,
        double clarity,
        double rms,
        List<TargetString> targets,
        Integer lockedStringNum,
        boolean inOnsetSkip
    ) {
        double exactMidi = 69.0 + 12.0 * (Math.log(hz / a4Hz) / Math.log(2.0));
        int chromaMidi = (int) Math.round(exactMidi);
        int chromaCents = (int) Math.round((exactMidi - chromaMidi) * 100.0);
        int noteIdx = ((chromaMidi % 12) + 12) % 12;
        String chromaNote = NOTE_NAMES[noteIdx] + ((chromaMidi / 12) - 1);

        if (targets == null || targets.isEmpty()) {
            boolean inTune = Math.abs(chromaCents) <= 3;
            if (inOnsetSkip) {
                lockCounter = 0;
            } else if (inTune && clarity >= chromaLockClarity()) {
                lockCounter = Math.min(40, lockCounter + 1);
            } else {
                lockCounter = Math.max(0, lockCounter - 2);
            }
            boolean isLocked = !inOnsetSkip && lockCounter >= LOCK_REQUIRED_FRAMES;
            if (isLocked && firstLockElapsedMs < 0L) {
                firstLockElapsedMs = Math.max(0L, ((totalFrameCount * hopSize * 1000L) / sampleRate) - onsetFrameClockMs);
            }
            int stab = recordHistoryAndComputeStability(chromaCents);
            PitchHintCode chromaHint = isLocked
                ? PitchHintCode.CHROMA_LOCKED
                : (chromaCents < 0 ? PitchHintCode.CHROMA_FLAT : PitchHintCode.CHROMA_SHARP);
            return new PitchResult(
                false, round1(hz), 0.0, clarity, rms, chromaNote, chromaCents,
                inTune, isLocked, false, -1,
                isLocked ? "✨ 半音阶准音锁定" : (chromaCents < 0 ? "音偏低 ↑" : "音偏高 ↓"),
                stab, snapshotHistory(), octaveJumpCount, firstLockElapsedMs,
                chromaHint, false
            );
        }

        TargetString matched = targets.get(0);
        if (lockedStringNum != null) {
            for (TargetString s : targets) {
                if (s.stringNum == lockedStringNum) {
                    matched = s;
                    break;
                }
            }
            activeMatchedString = matched.stringNum;
            pendingSwitchFrames = 0;
            monotonicTighteningFromCurrent = false;
        } else {
            TargetString best = targets.get(0);
            double bestSemi = Double.MAX_VALUE;
            TargetString currentObj = null;
            double currentSemi = Double.MAX_VALUE;
            double currentTargetHz = 0.0;

            for (TargetString s : targets) {
                double tHz = a4Hz * Math.pow(2.0, (s.midi - 69.0) / 12.0);
                double diff = Math.abs(12.0 * (Math.log(hz / tHz) / Math.log(2.0)));
                if (diff < bestSemi) {
                    bestSemi = diff;
                    best = s;
                }
                if (s.stringNum == activeMatchedString) {
                    currentObj = s;
                    currentSemi = diff;
                    currentTargetHz = tHz;
                }
            }

            if (currentObj != null && currentTargetHz > 0.0 && !inOnsetSkip) {
                double signedSemiFromCurrent = 12.0 * (Math.log(hz / currentTargetHz) / Math.log(2.0));
                if (signedSemiFromCurrent >= 0.15 && signedSemiFromCurrent <= 1.4) {
                    monotonicTighteningFromCurrent = true;
                } else if (signedSemiFromCurrent < 0.05 || signedSemiFromCurrent > 4.8) {
                    monotonicTighteningFromCurrent = false;
                }
            }

            if (currentObj == null || best.stringNum == activeMatchedString || inOnsetSkip) {
                matched = best;
                activeMatchedString = best.stringNum;
                pendingSwitchFrames = 0;
            } else {
                double bestTargetHz = a4Hz * Math.pow(2.0, (best.midi - 69.0) / 12.0);
                if (monotonicTighteningFromCurrent &&
                    currentTargetHz > 0.0 &&
                    hz > currentTargetHz &&
                    bestTargetHz > currentTargetHz &&
                    currentSemi <= 4.5) {
                    matched = currentObj;
                    pendingSwitchFrames = 0;
                    pendingSwitchString = -1;
                } else {
                    if (best.stringNum == pendingSwitchString) {
                        pendingSwitchFrames++;
                    } else {
                        pendingSwitchString = best.stringNum;
                        pendingSwitchFrames = 1;
                    }
                    int requiredFrames = (currentSemi > 2.2) ? 3 : STRING_HYSTERESIS_FRAMES;
                    if (pendingSwitchFrames >= requiredFrames) {
                        matched = best;
                        activeMatchedString = best.stringNum;
                        pendingSwitchFrames = 0;
                        lockCounter = 0;
                        monotonicTighteningFromCurrent = false;
                        // 真正换弦后，旧弦遗留的八度跳变计数不再有意义，避免新弦被旧状态误判。
                        octaveJumpCount = 0;
                    } else {
                        matched = currentObj;
                    }
                }
            }
        }

        double targetHz = a4Hz * Math.pow(2.0, (matched.midi - 69.0) / 12.0);
        double rawCents = 1200.0 * (Math.log(hz / targetHz) / Math.log(2.0));
        // 八度泛音误报修复：±1200 音分附近的读数先归为八度疑似，绝不升级为「张力过高/断弦」告警。
        boolean octaveSuspected = Math.abs(Math.abs(rawCents) - 1200.0) <= 150.0;
        boolean overTension = !octaveSuspected && rawCents > 200.0;
        int clampedCents = Math.max(-50, Math.min(50, (int) Math.round(rawCents)));
        boolean inTune = Math.abs(rawCents) <= 3.5;

        if (inOnsetSkip) {
            lockCounter = 0;
        } else if (clarity >= targetLockClarity() && (inTune || (lockCounter > 0 && Math.abs(rawCents) <= 4.0))) {
            lockCounter = Math.min(40, lockCounter + 1);
        } else {
            lockCounter = Math.max(0, lockCounter - 2);
        }

        boolean isLocked = !inOnsetSkip && lockCounter >= LOCK_REQUIRED_FRAMES;
        if (isLocked && firstLockElapsedMs < 0L) {
            firstLockElapsedMs = Math.max(0L, ((totalFrameCount * hopSize * 1000L) / sampleRate) - onsetFrameClockMs);
        }
        int stab = recordHistoryAndComputeStability(clampedCents);

        PitchHintCode hintCode;
        if (octaveSuspected) {
            hintCode = PitchHintCode.OCTAVE_SUSPECTED;
        } else if (overTension) {
            hintCode = PitchHintCode.OVER_TENSION;
        } else if (rawCents < -12) {
            hintCode = PitchHintCode.FLAT_FAR;
        } else if (rawCents < -3.5) {
            hintCode = PitchHintCode.FLAT_SLIGHT;
        } else if (rawCents > 12) {
            hintCode = PitchHintCode.SHARP_FAR;
        } else if (rawCents > 3.5) {
            hintCode = PitchHintCode.SHARP_SLIGHT;
        } else if (isLocked) {
            hintCode = PitchHintCode.LOCKED;
        } else if (inTune) {
            hintCode = PitchHintCode.HOLD_STEADY;
        } else {
            hintCode = PitchHintCode.CLOSE;
        }

        String stabDisplay = stab >= 0 ? (stab + "%") : "测量中…";
        String hint = isLocked
            ? "✨ 音准已锁定 · 稳定度 " + stabDisplay
            : (inTune ? "保持稳定音高以锁定..." : "✨ 音准接近 · 稳定度 " + stabDisplay);
        if (octaveSuspected) hint = "⚠️ 疑似八度泛音，请轻弹空弦复核后再调整 ↑↓";
        else if (overTension) hint = "⚠️ 张力过高！请立即松弦防止断弦";
        else if (rawCents < -12) hint = "音偏低 · 请旋紧琴弦 ↑";
        else if (rawCents < -3.5) hint = "略偏低 · 微调旋紧 ↑";
        else if (rawCents > 12) hint = "音偏高 · 请放松琴弦 ↓";
        else if (rawCents > 3.5) hint = "略偏高 · 微调放松 ↓";

        return new PitchResult(
            false, round1(hz), round1(targetHz), clarity, rms,
            matched.note, clampedCents, inTune, isLocked,
            overTension, matched.stringNum, hint, stab,
            snapshotHistory(), octaveJumpCount, firstLockElapsedMs,
            hintCode, octaveSuspected
        );
    }

    private static double round1(double val) {
        return Math.round(val * 10.0) / 10.0;
    }
}
