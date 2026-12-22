package com.guitatuna.app.core;

/**
 * Score-informed sustain masker for fingerstyle & arpeggio follow-along.
 *
 * Models exponential string decay of previously plucked pitches (bass strings decay
 * slower than treble strings) and subtracts expected ringing tail energy before onset
 * verification, while passing genuine re-plucks (> 1.28x predicted ring) untouched.
 */
public final class ScoreInformedSustainMasker {

    public static final int MIDI_MIN = 39;
    public static final int MIDI_MAX = 76;
    public static final int NUM_BINS = MIDI_MAX - MIDI_MIN + 1;

    public static final class TabOnsetVerification {
        public final boolean matched;
        public final double confidence;
        public final double hitRatio;
        public final double suppressedBleedRatio;
        public final int[] detectedMidis;

        public TabOnsetVerification(
            boolean matched,
            double confidence,
            double hitRatio,
            double suppressedBleedRatio,
            int[] detectedMidis
        ) {
            this.matched = matched;
            this.confidence = confidence;
            this.hitRatio = hitRatio;
            this.suppressedBleedRatio = suppressedBleedRatio;
            this.detectedMidis = detectedMidis;
        }
    }

    private final double[] ringingSalience = new double[NUM_BINS];

    public synchronized void reset() {
        for (int i = 0; i < NUM_BINS; i++) {
            ringingSalience[i] = 0.0;
        }
    }

    /**
     * Suppresses decaying tail energy belonging to previous sustaining MIDI notes while
     * preserving fresh treble attacks and genuine same-note re-plucks.
     */
    public synchronized double[] maskSalience(
        double[] rawSalience,
        int[] prevSustainingMidis,
        int[] currentExpectedMidis,
        long dtMs
    ) {
        if (rawSalience == null || rawSalience.length == 0) {
            return new double[0];
        }
        int len = Math.min(rawSalience.length, NUM_BINS);
        double[] masked = rawSalience.clone();
        double clampedDt = Math.max(10.0, Math.min(4000.0, dtMs));

        boolean[] isPrev = new boolean[NUM_BINS];
        if (prevSustainingMidis != null) {
            for (int m : prevSustainingMidis) {
                int idx = m - MIDI_MIN;
                if (idx >= 0 && idx < NUM_BINS) {
                    isPrev[idx] = true;
                }
                int octIdx = (m + 12) - MIDI_MIN;
                if (octIdx >= 0 && octIdx < NUM_BINS) {
                    isPrev[octIdx] = true;
                }
            }
        }

        boolean[] isCur = new boolean[NUM_BINS];
        if (currentExpectedMidis != null) {
            for (int m : currentExpectedMidis) {
                int idx = m - MIDI_MIN;
                if (idx >= 0 && idx < NUM_BINS) {
                    isCur[idx] = true;
                }
            }
        }

        for (int i = 0; i < len; i++) {
            int midi = MIDI_MIN + i;
            double tauMs = (midi <= 50) ? 1400.0 : 850.0;
            double decay = Math.exp(-clampedDt / tauMs);
            double predictedRing = ringingSalience[i] * decay;
            boolean freshRepluck = rawSalience[i] > 1.28 * Math.max(1e-6, predictedRing)
                && predictedRing > 1e-5;

            if (isPrev[i] && !freshRepluck) {
                double maskWeight = isCur[i] ? 0.45 : 0.80;
                masked[i] = Math.max(0.15 * rawSalience[i], rawSalience[i] - maskWeight * predictedRing);
            }
            ringingSalience[i] = Math.max(rawSalience[i], predictedRing * 0.92);
        }
        return masked;
    }

    /**
     * Verifies a fingerstyle/arpeggio step by masking previous-beat sustaining strings
     * and checking post-mask spectral prominence of the current step's expected MIDIs.
     */
    public synchronized TabOnsetVerification verifyFingerstyleStep(
        short[] pcm16,
        int length,
        int sampleRate,
        int[] prevSustainingMidis,
        int[] currentExpectedMidis,
        long dtMs
    ) {
        if (pcm16 == null || length < 256 || currentExpectedMidis == null || currentExpectedMidis.length == 0) {
            return new TabOnsetVerification(false, 0.0, 0.0, 0.0, new int[0]);
        }
        int n = Math.min(length, pcm16.length);
        float[] samples = new float[n];
        double sq = 0.0;
        for (int i = 0; i < n; i++) {
            float v = pcm16[i] / 32768.0f;
            samples[i] = v;
            sq += v * v;
        }
        double rms = Math.sqrt(sq / n);
        if (rms < 0.010) {
            return new TabOnsetVerification(false, 0.0, 0.0, 0.0, new int[0]);
        }

        double[] rawSal = ChordDetectorEngine.computeMidiSalience38(samples, n, sampleRate);
        double[] masked = maskSalience(rawSal, prevSustainingMidis, currentExpectedMidis, dtMs);

        double maxMasked = 1e-9;
        for (double v : masked) {
            if (v > maxMasked) maxMasked = v;
        }

        int targetCount = 0;
        int hitCount = 0;
        int[] detectedBuf = new int[currentExpectedMidis.length];
        int detLen = 0;
        for (int midi : currentExpectedMidis) {
            int idx = midi - MIDI_MIN;
            if (idx < 0 || idx >= masked.length) continue;
            targetCount++;
            if (masked[idx] >= 0.32 * maxMasked) {
                hitCount++;
                detectedBuf[detLen++] = midi;
            }
        }

        double rawBleedSum = 0.0;
        double maskedBleedSum = 0.0;
        if (prevSustainingMidis != null) {
            for (int midi : prevSustainingMidis) {
                int idx = midi - MIDI_MIN;
                if (idx >= 0 && idx < masked.length) {
                    rawBleedSum += rawSal[idx];
                    maskedBleedSum += masked[idx];
                }
            }
        }
        double suppressedBleedRatio = rawBleedSum > 1e-9
            ? Math.max(0.0, Math.min(1.0, 1.0 - (maskedBleedSum / rawBleedSum)))
            : 0.0;

        double hitRatio = targetCount > 0 ? ((double) hitCount / targetCount) : 0.0;
        double conf = Math.max(0.0, Math.min(1.0, 0.78 * hitRatio + 0.22 * Math.min(1.0, rms * 18.0)));
        boolean matched = targetCount > 0 && hitRatio >= 0.65 && conf >= 0.55;

        int[] detectedMidis = new int[detLen];
        System.arraycopy(detectedBuf, 0, detectedMidis, 0, detLen);
        return new TabOnsetVerification(matched, conf, hitRatio, suppressedBleedRatio, detectedMidis);
    }
}
