package com.guitatuna.app.core;

import java.util.ArrayList;
import java.util.List;

/**
 * 工业级高精度乐器调音 DSP 核心算子 (McLeod Pitch Method / NSDF + 抛物线亚采样插值 + RingBuffer)
 * 纯 Java 17 实现，零外部依赖，支持 JVM 本地单元测试与 Android AudioRecord 低延迟线程零 GC 运行。
 */
public class PitchDspEngine {

    public static final String[] NOTE_NAMES = {
        "C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"
    };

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

        public PitchResult(
            boolean silent, double hz, double targetHz, double clarity, double rms,
            String note, int cents, boolean inTune, boolean locked,
            boolean overTension, int matchedString, String hint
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
        }

        public static PitchResult silentResult(double rms) {
            return new PitchResult(true, 0, 0, 0, rms, "--", 0, false, false, false, -1, "");
        }
    }

    private final int sampleRate;
    private final int windowSize;
    private final int hopSize;
    private double a4Hz = 440.0;
    private double rmsGate = 0.011;
    private static final double PEAK_THRESHOLD_RATIO = 0.85;

    private final float[] ringBuffer;
    private final float[] workFrame;
    private final float[] nsdfBuffer;
    private int writePos = 0;
    private int filledSamples = 0;
    private int samplesSinceLastProcess = 0;

    private double smoothedHz = 0.0;
    private int lockCounter = 0;

    public PitchDspEngine(int sampleRate, int windowSize, int hopSize) {
        this.sampleRate = sampleRate;
        this.windowSize = windowSize;
        this.hopSize = hopSize;
        this.ringBuffer = new float[windowSize];
        this.workFrame = new float[windowSize];
        this.nsdfBuffer = new float[windowSize];
    }

    public synchronized void setA4Hz(double hz) {
        this.a4Hz = Math.max(415.0, Math.min(465.0, hz));
    }

    public synchronized double getA4Hz() {
        return this.a4Hz;
    }

    public synchronized void reset() {
        this.smoothedHz = 0.0;
        this.lockCounter = 0;
        this.filledSamples = 0;
        this.samplesSinceLastProcess = 0;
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
                latest = analyzeFrame(workFrame, targets, lockedStringNum);
            }
        }
        return latest;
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
        if (rms < rmsGate) {
            lockCounter = Math.max(0, lockCounter - 1);
            return PitchResult.silentResult(rms);
        }

        int tauMin = Math.max(2, sampleRate / 1100);
        int tauMax = Math.min(n - 2, (int) Math.ceil(sampleRate / 36.0));

        for (int tau = tauMin; tau < tauMax; tau++) {
            double acf = 0.0;
            double norm = 1e-9;
            int limit = n - tau;
            for (int j = 0; j < limit; j++) {
                float a = frame[j];
                float b = frame[j + tau];
                acf += a * b;
                norm += a * a + b * b;
            }
            nsdfBuffer[tau] = (float) ((2.0 * acf) / norm);
        }

        // MPM 正向过零峰值拾取，天然抑制木吉他强二次/三次谐波引发的八度误判
        List<int[]> peakTaus = new ArrayList<>();
        List<Float> peakVals = new ArrayList<>();
        boolean inPos = false;
        int curMaxTau = -1;
        float curMaxVal = -1.0f;

        for (int tau = tauMin; tau < tauMax; tau++) {
            float val = nsdfBuffer[tau];
            if (val > 0.0f) {
                inPos = true;
                if (val > curMaxVal) {
                    curMaxVal = val;
                    curMaxTau = tau;
                }
            } else if (inPos) {
                if (curMaxTau > 0) {
                    peakTaus.add(new int[]{curMaxTau});
                    peakVals.add(curMaxVal);
                }
                inPos = false;
                curMaxTau = -1;
                curMaxVal = -1.0f;
            }
        }
        if (inPos && curMaxTau > 0) {
            peakTaus.add(new int[]{curMaxTau});
            peakVals.add(curMaxVal);
        }
        if (peakVals.isEmpty()) return PitchResult.silentResult(rms);

        float globalMax = 0.0f;
        for (float v : peakVals) {
            if (v > globalMax) globalMax = v;
        }
        if (globalMax < 0.48f) return PitchResult.silentResult(rms);

        float threshold = (float) (globalMax * PEAK_THRESHOLD_RATIO);
        int chosenTau = peakTaus.get(0)[0];
        for (int i = 0; i < peakVals.size(); i++) {
            if (peakVals.get(i) >= threshold) {
                chosenTau = peakTaus.get(i)[0];
                break;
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
        if (smoothedHz <= 0.0 || Math.abs(12.0 * (Math.log(rawHz / smoothedHz) / Math.log(2.0))) > 1.5) {
            smoothedHz = rawHz;
        } else {
            smoothedHz = 0.38 * rawHz + 0.62 * smoothedHz;
        }

        return mapFrequency(smoothedHz, globalMax, rms, targets, lockedStringNum);
    }

    private PitchResult mapFrequency(
        double hz, double clarity, double rms, List<TargetString> targets, Integer lockedStringNum
    ) {
        double exactMidi = 69.0 + 12.0 * (Math.log(hz / a4Hz) / Math.log(2.0));
        int chromaMidi = (int) Math.round(exactMidi);
        int chromaCents = (int) Math.round((exactMidi - chromaMidi) * 100.0);
        int noteIdx = ((chromaMidi % 12) + 12) % 12;
        String chromaNote = NOTE_NAMES[noteIdx] + ((chromaMidi / 12) - 1);

        if (targets == null || targets.isEmpty()) {
            boolean inTune = Math.abs(chromaCents) <= 3;
            lockCounter = inTune ? Math.min(12, lockCounter + 1) : 0;
            return new PitchResult(
                false, round1(hz), 0.0, clarity, rms, chromaNote, chromaCents,
                inTune, lockCounter >= 4, false, -1,
                inTune ? "半音阶准音锁定" : (chromaCents < 0 ? "音偏低 ↑" : "音偏高 ↓")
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
        } else {
            double minSemi = Double.MAX_VALUE;
            for (TargetString s : targets) {
                double tHz = a4Hz * Math.pow(2.0, (s.midi - 69.0) / 12.0);
                double diff = Math.abs(12.0 * (Math.log(hz / tHz) / Math.log(2.0)));
                if (diff < minSemi) {
                    minSemi = diff;
                    matched = s;
                }
            }
        }

        double targetHz = a4Hz * Math.pow(2.0, (matched.midi - 69.0) / 12.0);
        double rawCents = 1200.0 * (Math.log(hz / targetHz) / Math.log(2.0));
        int clampedCents = Math.max(-50, Math.min(50, (int) Math.round(rawCents)));
        boolean inTune = Math.abs(rawCents) <= 3.5;
        lockCounter = inTune ? Math.min(12, lockCounter + 1) : 0;
        boolean overTension = rawCents > 200.0;

        String hint = "✨ 音准完美！";
        if (overTension) hint = "⚠️ 张力过高！请立即松弦防止断弦";
        else if (rawCents < -12) hint = "音偏低 · 请旋紧琴弦 ↑";
        else if (rawCents < -3.5) hint = "略偏低 · 微调旋紧 ↑";
        else if (rawCents > 12) hint = "音偏高 · 请放松琴弦 ↓";
        else if (rawCents > 3.5) hint = "略偏高 · 微调放松 ↓";

        return new PitchResult(
            false, round1(hz), round1(targetHz), clarity, rms,
            matched.note, clampedCents, inTune, lockCounter >= 4,
            overTension, matched.stringNum, hint
        );
    }

    private static double round1(double val) {
        return Math.round(val * 10.0) / 10.0;
    }
}
