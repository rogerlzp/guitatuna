package com.guitatuna.app.core;

import java.util.List;
import java.util.Map;

/**
 * 实时多音扫弦色度向量识别器 (12-D Goertzel Chromagram Cosine Matcher)
 * 用于 Android 端麦克风跟弹闯关打分与和弦挑战。
 */
public class ChordDetectorEngine {

    public static class ChordMatch {
        public final boolean silent;
        public final String detectedChord;
        public final double confidence;

        public ChordMatch(boolean silent, String detectedChord, double confidence) {
            this.silent = silent;
            this.detectedChord = detectedChord;
            this.confidence = confidence;
        }
    }

    private static double goertzelMag(float[] samples, double targetFreq, int sampleRate) {
        int n = samples.length;
        int k = (int) Math.round((n * targetFreq) / sampleRate);
        double omega = (2.0 * Math.PI * k) / n;
        double coeff = 2.0 * Math.cos(omega);
        double q0;
        double q1 = 0.0;
        double q2 = 0.0;
        for (int i = 0; i < n; i++) {
            double win = 0.5 * (1.0 - Math.cos((2.0 * Math.PI * i) / (n - 1)));
            q0 = coeff * q1 - q2 + samples[i] * win;
            q2 = q1;
            q1 = q0;
        }
        double magSq = q1 * q1 + q2 * q2 - q1 * q2 * coeff;
        return Math.sqrt(Math.max(0.0, magSq));
    }

    public static ChordMatch detectChord(
        short[] pcm16, int length, int sampleRate,
        List<String> candidateChords, Map<String, double[]> chromaTemplates
    ) {
        int n = Math.min(2048, length);
        if (n < 512) return new ChordMatch(true, "", 0.0);

        float[] samples = new float[n];
        double sq = 0.0;
        for (int i = 0; i < n; i++) {
            float v = pcm16[i] / 32768.0f;
            samples[i] = v;
            sq += v * v;
        }
        double rms = Math.sqrt(sq / n);
        if (rms < 0.015) return new ChordMatch(true, "", 0.0);

        double[] chroma = new double[12];
        for (int midi = 40; midi <= 75; midi++) {
            double freq = 440.0 * Math.pow(2.0, (midi - 69.0) / 12.0);
            double weight = midi < 52 ? 1.25 : 1.0;
            chroma[midi % 12] += goertzelMag(samples, freq, sampleRate) * weight;
        }

        double normSq = 0.0;
        for (double c : chroma) normSq += c * c;
        double norm = Math.sqrt(normSq);
        if (norm < 1e-6) return new ChordMatch(true, "", 0.0);
        for (int i = 0; i < 12; i++) chroma[i] /= norm;

        String bestChord = "";
        double bestSim = -1.0;
        Iterable<String> pool = (candidateChords != null && !candidateChords.isEmpty())
            ? candidateChords
            : chromaTemplates.keySet();

        for (String sym : pool) {
            double[] tpl = chromaTemplates.get(sym);
            if (tpl == null || tpl.length < 12) continue;
            double dot = 0.0;
            for (int c = 0; c < 12; c++) dot += chroma[c] * tpl[c];
            if (dot > bestSim) {
                bestSim = dot;
                bestChord = sym;
            }
        }
        return new ChordMatch(false, bestChord, Math.round(bestSim * 100.0) / 100.0);
    }
}
