package com.guitatuna.app.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 精细化实时扫弦识别、毫秒级起音节奏判定 (Early / Perfect / Late) 与六弦闷弦诊断引擎 v3.0
 * 对标 Yousician / Simply Guitar：
 *   1. 检测瞬态能量突增 (Onset Energy Ratio) 计算拨弦精确时刻与节拍点偏差毫秒数
 *   2. 逐弦探测目标和弦各组成音高频率能量（如 C 和弦的 C3, E3, G3, C4, E4），
 *      一旦发现高音 1 弦或三音闷死未响，立即输出针对性左手指法诊断建议！
 */
public class ChordDetectorEngine {

    private static final Map<String, int[]> CHORD_EXPECTED_MIDIS = new HashMap<>();
    private static final Map<String, String[]> CHORD_STRING_DIAG_TIPS = new HashMap<>();

    static {
        // 各常用和弦从低音弦到高音1弦的期望发音 MIDI 列表
        CHORD_EXPECTED_MIDIS.put("C", new int[]{48, 52, 55, 60, 64});
        CHORD_EXPECTED_MIDIS.put("G", new int[]{43, 47, 50, 55, 59, 67});
        CHORD_EXPECTED_MIDIS.put("Am", new int[]{45, 52, 57, 60, 64});
        CHORD_EXPECTED_MIDIS.put("Em", new int[]{40, 47, 52, 55, 59, 64});
        CHORD_EXPECTED_MIDIS.put("Fmaj7", new int[]{53, 57, 60, 64});
        CHORD_EXPECTED_MIDIS.put("D", new int[]{50, 57, 62, 66});
        CHORD_EXPECTED_MIDIS.put("Dm", new int[]{50, 57, 62, 65});
        CHORD_EXPECTED_MIDIS.put("Cadd9", new int[]{48, 52, 55, 62, 67});
        CHORD_EXPECTED_MIDIS.put("Em7", new int[]{40, 47, 52, 55, 62, 67});

        CHORD_STRING_DIAG_TIPS.put("C", new String[]{
            "5弦3品根音偏弱，无名指请靠近品丝按实",
            "4弦2品三音闷音，中指请立起第一关节",
            "3弦空弦被碰哑，请检查中指腹是否下垂碰到3弦",
            "2弦1品未响，食指指尖请垂直立起按弦",
            "高音1弦空弦闷死，请抬高食指指根避免蹭到1弦！"
        });
        CHORD_STRING_DIAG_TIPS.put("Am", new String[]{
            "5弦空弦根音偏弱",
            "4弦2品未按实，中指请发力",
            "3弦2品闷音，无名指请贴近第2品金属丝",
            "2弦1品闷音，食指请立起按实",
            "高音1弦空弦被食指肚碰哑，左手虎口请略微前送留出空隙！"
        });
        CHORD_STRING_DIAG_TIPS.put("G", new String[]{
            "6弦3品低音根音偏弱",
            "5弦2品被6弦手指碰哑，中指请立起",
            "4弦空弦闷音",
            "3弦空弦清晰度不足",
            "2弦空弦被无名指碰到",
            "1弦3品高音未响，小指/无名指请用力按到底！"
        });
        CHORD_STRING_DIAG_TIPS.put("D", new String[]{
            "4弦空弦根音未扫到",
            "3弦2品食指未按实",
            "2弦3品无名指闷音",
            "1弦2品高音被无名指肚蹭哑，请把无名指第一关节立直！"
        });
    }

    public static class ChordMatch {
        public final boolean silent;
        public final boolean hasOnset;
        public final String detectedChord;
        public final double confidence;
        public final String timingTag;      // PERFECT | EARLY | LATE
        public final int timingOffsetMs;
        public final String diagnosisTip;   // 错弦/闷弦精准纠错提示

        public ChordMatch(
            boolean silent, boolean hasOnset, String detectedChord, double confidence,
            String timingTag, int timingOffsetMs, String diagnosisTip
        ) {
            this.silent = silent;
            this.hasOnset = hasOnset;
            this.detectedChord = detectedChord;
            this.confidence = confidence;
            this.timingTag = timingTag;
            this.timingOffsetMs = timingOffsetMs;
            this.diagnosisTip = diagnosisTip;
        }
    }

    private static double goertzelMag(float[] samples, double targetFreq, int sampleRate) {
        int n = samples.length;
        int k = (int) Math.round((n * targetFreq) / sampleRate);
        double omega = (2.0 * Math.PI * k) / n;
        double coeff = 2.0 * Math.cos(omega);
        double q0, q1 = 0.0, q2 = 0.0;
        for (int i = 0; i < n; i++) {
            double win = 0.5 * (1.0 - Math.cos((2.0 * Math.PI * i) / (n - 1)));
            q0 = coeff * q1 - q2 + samples[i] * win;
            q2 = q1;
            q1 = q0;
        }
        return Math.sqrt(Math.max(0.0, q1 * q1 + q2 * q2 - q1 * q2 * coeff));
    }

    private static double goertzelMagExact(float[] samples, double targetFreq, int sampleRate) {
        int n = samples.length;
        double omega = (2.0 * Math.PI * targetFreq) / sampleRate;
        double cosW = Math.cos(omega);
        double sinW = Math.sin(omega);
        double coeff = 2.0 * cosW;
        int edge = Math.max(1, (int) Math.round(0.15 * (n - 1)));
        double q0, q1 = 0.0, q2 = 0.0;
        for (int i = 0; i < n; i++) {
            double win = 1.0;
            if (i < edge) {
                win = 0.5 * (1.0 - Math.cos((Math.PI * i) / edge));
            } else if (i > n - 1 - edge) {
                int j = n - 1 - i;
                win = 0.5 * (1.0 - Math.cos((Math.PI * j) / edge));
            }
            q0 = coeff * q1 - q2 + samples[i] * win;
            q2 = q1;
            q1 = q0;
        }
        double real = q1 - q2 * cosW;
        double imag = q2 * sinW;
        return Math.sqrt(Math.max(0.0, real * real + imag * imag));
    }

    private static int parseChordRootPc(String sym) {
        if (sym == null || sym.isEmpty()) return -1;
        String base = sym.split("/")[0].trim();
        if (base.isEmpty()) return -1;
        int pc;
        switch (base.charAt(0)) {
            case 'C': pc = 0; break;
            case 'D': pc = 2; break;
            case 'E': pc = 4; break;
            case 'F': pc = 5; break;
            case 'G': pc = 7; break;
            case 'A': pc = 9; break;
            case 'B': pc = 11; break;
            default: return -1;
        }
        if (base.length() >= 2) {
            if (base.charAt(1) == '#') pc = (pc + 1) % 12;
            else if (base.charAt(1) == 'b') pc = (pc + 11) % 12;
        }
        return pc;
    }

    public static String evaluateTimingTag(int offsetMs) {
        if (Math.abs(offsetMs) <= 65) return "PERFECT";
        return offsetMs < 0 ? "EARLY" : "LATE";
    }

    public static String diagnoseMutedStrings(
        float[] samples, int sampleRate, String targetChord
    ) {
        int[] expected = CHORD_EXPECTED_MIDIS.get(targetChord);
        if (expected == null || expected.length == 0) {
            return "✅ 各弦共鸣均衡，手型保持很棒！";
        }
        double[] energies = new double[expected.length];
        double maxE = 1e-9;
        for (int i = 0; i < expected.length; i++) {
            double hz = 440.0 * Math.pow(2.0, (expected[i] - 69.0) / 12.0);
            // 兼顾基频与二次谐波能量
            energies[i] = goertzelMag(samples, hz, sampleRate)
                + 0.5 * goertzelMag(samples, hz * 2.0, sampleRate);
            if (energies[i] > maxE) maxE = energies[i];
        }

        int weakestIdx = -1;
        double weakestRatio = 1.0;
        for (int i = 0; i < expected.length; i++) {
            double ratio = energies[i] / maxE;
            if (ratio < weakestRatio) {
                weakestRatio = ratio;
                weakestIdx = i;
            }
        }

        if (weakestIdx >= 0 && weakestRatio < 0.16) {
            String[] tips = CHORD_STRING_DIAG_TIPS.get(targetChord);
            if (tips != null && weakestIdx < tips.length) {
                return "💡 闷弦诊断：" + tips[weakestIdx];
            }
            return "💡 闷弦诊断：" + targetChord + " 和弦高音弦偏弱，请立起左手指尖避免碰邻弦";
        }
        return "✅ 弦音颗颗饱满通透，无闷弦碰弦！";
    }

    public static ChordMatch detectChordWithDiagnosis(
        short[] pcm16, int length, int sampleRate,
        List<String> candidateChords, Map<String, double[]> chromaTemplates,
        String expectedChord, int beatOffsetMs, double prevRms
    ) {
        int n = Math.min(2048, length);
        if (n < 512) return new ChordMatch(true, false, "", 0.0, "PERFECT", 0, "");

        float[] samples = new float[n];
        double sq = 0.0;
        for (int i = 0; i < n; i++) {
            float v = pcm16[i] / 32768.0f;
            samples[i] = v;
            sq += v * v;
        }
        double rms = Math.sqrt(sq / n);
        if (rms < 0.015) return new ChordMatch(true, false, "", 0.0, "PERFECT", 0, "");

        boolean hasOnset = prevRms <= 0.005 || (rms / Math.max(0.005, prevRms)) >= 1.35;

        double[] chroma = new double[12];
        for (int midi = 40; midi <= 75; midi++) {
            double freq = 440.0 * Math.pow(2.0, (midi - 69.0) / 12.0);
            double weight = midi < 52 ? 1.25 : 1.0;
            chroma[midi % 12] += goertzelMag(samples, freq, sampleRate) * weight;
        }

        double normSq = 0.0;
        for (double c : chroma) normSq += c * c;
        double norm = Math.sqrt(normSq);
        if (norm < 1e-6) return new ChordMatch(true, false, "", 0.0, "PERFECT", 0, "");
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

        String timingTag = evaluateTimingTag(beatOffsetMs);
        String diag = diagnoseMutedStrings(
            samples, sampleRate, (expectedChord != null && !expectedChord.isEmpty()) ? expectedChord : bestChord
        );

        return new ChordMatch(
            false, hasOnset, bestChord,
            Math.round(bestSim * 100.0) / 100.0,
            timingTag, beatOffsetMs, diag
        );
    }

    public static ChordMatch detectChord(
        short[] pcm16, int length, int sampleRate,
        List<String> candidateChords, Map<String, double[]> chromaTemplates
    ) {
        return detectChordWithDiagnosis(pcm16, length, sampleRate, candidateChords, chromaTemplates, "", 0, 0.0);
    }

    /**
     * 知道谱子的和弦校验结果（仅在目标谱面候选和弦范围内判定，含置信度边际与延迟补偿后节奏偏差）
     */
    public static class VerifiedChordResult {
        public final boolean silent;
        public final boolean hasOnset;
        public final String detectedChord;
        public final boolean targetMatched;
        public final double confidence;
        public final double margin;
        public final String timingTag;
        public final int calibratedOffsetMs;
        public final double rms;

        public VerifiedChordResult(
            boolean silent, boolean hasOnset, String detectedChord, boolean targetMatched,
            double confidence, double margin, String timingTag, int calibratedOffsetMs, double rms
        ) {
            this.silent = silent;
            this.hasOnset = hasOnset;
            this.detectedChord = detectedChord;
            this.targetMatched = targetMatched;
            this.confidence = confidence;
            this.margin = margin;
            this.timingTag = timingTag;
            this.calibratedOffsetMs = calibratedOffsetMs;
            this.rms = rms;
        }
    }

    public static String evaluateCalibratedTimingTag(int calibratedOffsetMs) {
        if (Math.abs(calibratedOffsetMs) <= 75) return "PERFECT";
        return calibratedOffsetMs < 0 ? "EARLY" : "LATE";
    }

    /**
     * 瞬态起音检测（用于 10 秒设备输入/输出延迟校准）：
     * 返回当前帧 RMS；若未达到突增起音条件，调用方可通过 rms > 0.032 且 rms / prevRms >= 2.2 判定。
     */
    public static double computeFrameRms(short[] pcm16, int length) {
        int n = Math.min(1024, length);
        if (n <= 0) return 0.0;
        double sq = 0.0;
        for (int i = 0; i < n; i++) {
            double v = pcm16[i] / 32768.0;
            sq += v * v;
        }
        return Math.sqrt(sq / n);
    }

    public static boolean isTransientOnset(short[] pcm16, int length, double prevRms) {
        double rms = computeFrameRms(pcm16, length);
        return rms >= 0.032 && (prevRms <= 0.008 || (rms / Math.max(0.006, prevRms)) >= 2.15);
    }

    /**
     * 知道谱子的限定范围和弦校验：
     * - 仅在 allowedChords + targetChord 范围内计算 12 维 Chroma 余弦相似度；
     * - 结合最高分 bestSim 与次高分差值 margin 输出校准置信度，避免低置信误报；
     * - 扣除设备往返延迟 calibratedLatencyMs 后计算 PERFECT / EARLY / LATE。
     */
    public static VerifiedChordResult verifyTargetChord(
        short[] pcm16, int length, int sampleRate,
        List<String> allowedChords, Map<String, double[]> chromaTemplates,
        String targetChord, int rawBeatOffsetMs, int calibratedLatencyMs, double prevRms
    ) {
        int n = Math.min(2048, length);
        if (n < 512) {
            return new VerifiedChordResult(true, false, "", false, 0.0, 0.0, "PERFECT", 0, 0.0);
        }

        float[] samples = new float[n];
        double sq = 0.0;
        for (int i = 0; i < n; i++) {
            float v = pcm16[i] / 32768.0f;
            samples[i] = v;
            sq += v * v;
        }
        double rms = Math.sqrt(sq / n);
        if (rms < 0.014) {
            return new VerifiedChordResult(true, false, "", false, 0.0, 0.0, "PERFECT", 0, rms);
        }

        boolean hasOnset = prevRms <= 0.006 || (rms / Math.max(0.006, prevRms)) >= 1.35;

        double[] chroma = new double[12];
        for (int midi = 40; midi <= 75; midi++) {
            double freq = 440.0 * Math.pow(2.0, (midi - 69.0) / 12.0);
            double weight = midi < 52 ? 1.25 : 1.0;
            chroma[midi % 12] += goertzelMag(samples, freq, sampleRate) * weight;
        }

        double normSq = 0.0;
        for (double c : chroma) normSq += c * c;
        double norm = Math.sqrt(normSq);
        if (norm < 1e-6) {
            return new VerifiedChordResult(true, false, "", false, 0.0, 0.0, "PERFECT", 0, rms);
        }
        for (int i = 0; i < 12; i++) chroma[i] /= norm;

        Set<String> candidateSet = new LinkedHashSet<>();
        if (allowedChords != null) {
            for (String ch : allowedChords) {
                if (ch != null && !ch.isEmpty()) candidateSet.add(ch);
            }
        }
        if (targetChord != null && !targetChord.isEmpty()) {
            candidateSet.add(targetChord);
        }
        if (candidateSet.isEmpty()) {
            candidateSet.addAll(chromaTemplates.keySet());
        }

        String bestChord = "";
        double bestSim = -1.0;
        double secondSim = -1.0;

        for (String sym : candidateSet) {
            double[] tpl = chromaTemplates.get(sym);
            if (tpl == null || tpl.length < 12) continue;
            double dot = 0.0;
            for (int c = 0; c < 12; c++) dot += chroma[c] * tpl[c];
            if (dot > bestSim) {
                secondSim = bestSim;
                bestSim = dot;
                bestChord = sym;
            } else if (dot > secondSim) {
                secondSim = dot;
            }
        }

        if (bestChord.isEmpty() || bestSim < 0.0) {
            return new VerifiedChordResult(true, false, "", false, 0.0, 0.0, "PERFECT", 0, rms);
        }

        double margin = secondSim >= 0.0 ? Math.max(0.0, bestSim - secondSim) : Math.max(0.0, bestSim * 0.25);
        double conf = Math.min(1.0, Math.max(0.0, 0.72 * bestSim + 0.28 * Math.min(1.0, margin * 3.0)));
        if (rms < 0.020) conf *= 0.85;
        conf = applyConservativeCnnCheck(samples, n, sampleRate, bestChord, targetChord, conf);

        int calibratedOffset = rawBeatOffsetMs - calibratedLatencyMs;
        String timingTag = evaluateCalibratedTimingTag(calibratedOffset);
        boolean matched = targetChord != null && targetChord.equals(bestChord) && conf >= 0.62;

        return new VerifiedChordResult(
            false,
            hasOnset,
            bestChord,
            matched,
            Math.round(conf * 1000.0) / 1000.0,
            Math.round(margin * 1000.0) / 1000.0,
            timingTag,
            calibratedOffset,
            rms
        );
    }

    /**
     * Wave 4 · 外放参考谱减 + 多音谐波增强和弦校验：
     * 1. 若提供外放参考缓冲 refMono，先执行 SpeakerReferenceCanceller 时域回声消除；
     * 2. 对纯外放串音（echoDominated=true）直接静音门控（0% 误触发）；
     * 3. 对残留信号与对齐参考各自做 Goertzel 多音谐波加权（基频 1.0 + 2次谐波 0.42 + 3次谐波 0.18，低音 <52 1.30x），
     *    并实施过减谱减 + 非和弦音能量惩罚（C vs Am / G vs Em 高区分度）。
     */
    public static VerifiedChordResult verifyTargetChordWithReference(
        short[] pcm16,
        int length,
        int sampleRate,
        float[] refMono,
        int refLength,
        int refSampleRate,
        List<String> allowedChords,
        Map<String, double[]> chromaTemplates,
        String targetChord,
        int rawBeatOffsetMs,
        int calibratedLatencyMs,
        double prevRms
    ) {
        if (refMono == null || refLength < 256) {
            return verifyTargetChord(
                pcm16, length, sampleRate, allowedChords, chromaTemplates,
                targetChord, rawBeatOffsetMs, calibratedLatencyMs, prevRms
            );
        }

        SpeakerReferenceCanceller.CancelResult cancelRes = SpeakerReferenceCanceller.cancel(
            pcm16, length, sampleRate, refMono, refLength, refSampleRate, calibratedLatencyMs
        );
        if (cancelRes.echoDominated || cancelRes.residualRms < 0.012 || cancelRes.length < 512) {
            return new VerifiedChordResult(true, false, "", false, 0.0, 0.0, "PERFECT", 0, cancelRes.residualRms);
        }

        int n = cancelRes.length;
        float[] cleanSamples = cancelRes.residual;
        float[] refAligned = cancelRes.alignedRef;
        boolean hasRef = cancelRes.alpha > 0.02 && cancelRes.refRms >= 0.008;
        boolean hasOnset = prevRms <= 0.006 || (cancelRes.residualRms / Math.max(0.006, prevRms)) >= 1.32;

        final int midiMin = 39;
        final int midiMax = 76;
        final int numBins = midiMax - midiMin + 1;
        double[] sal = new double[numBins];
        for (int i = 0; i < numBins; i++) {
            int midi = midiMin + i;
            double freq = 440.0 * Math.pow(2.0, (midi - 69.0) / 12.0);
            double resSal = goertzelMagExact(cleanSamples, freq, sampleRate)
                + 0.55 * goertzelMagExact(cleanSamples, freq * 2.0, sampleRate);
            if (hasRef && cancelRes.correlation < 0.45) {
                double refSal = goertzelMagExact(refAligned, freq, sampleRate)
                    + 0.55 * goertzelMagExact(refAligned, freq * 2.0, sampleRate);
                resSal = Math.max(0.20 * resSal, resSal - 0.12 * cancelRes.alpha * refSal);
            }
            sal[i] = resSal;
        }

        double[] chroma = new double[12];
        double[] bassChroma = new double[12];
        for (int i = 1; i < numBins - 1; i++) {
            int midi = midiMin + i;
            double sharp = Math.max(0.0, sal[i] - 0.62 * 0.5 * (sal[i - 1] + sal[i + 1]));
            chroma[midi % 12] += sharp;
            if (midi <= 55) {
                bassChroma[midi % 12] += sharp * ((56.0 - midi) / 16.0);
            }
        }

        double maxChroma = 1e-9;
        for (double c : chroma) {
            if (c > maxChroma) maxChroma = c;
        }
        double maxBass = 1e-9;
        for (double b : bassChroma) {
            if (b > maxBass) maxBass = b;
        }

        double[] compressed = new double[12];
        double[] bassNorm = new double[12];
        double normSq = 0.0;
        for (int i = 0; i < 12; i++) {
            double v = Math.pow(chroma[i] / maxChroma, 0.75);
            if (v < 0.16) v = 0.0;
            compressed[i] = v;
            normSq += v * v;
            bassNorm[i] = bassChroma[i] / maxBass;
        }
        double norm = Math.sqrt(normSq);
        if (norm < 1e-6) {
            return new VerifiedChordResult(true, false, "", false, 0.0, 0.0, "PERFECT", 0, cancelRes.residualRms);
        }
        double[] rawNormChroma = new double[12];
        double chromaSum = 0.0;
        for (int i = 0; i < 12; i++) {
            rawNormChroma[i] = compressed[i] / norm;
            chromaSum += rawNormChroma[i];
        }

        Set<String> candidateSet = new LinkedHashSet<>();
        if (allowedChords != null) {
            for (String ch : allowedChords) {
                if (ch != null && !ch.isEmpty()) candidateSet.add(ch);
            }
        }
        if (targetChord != null && !targetChord.isEmpty()) {
            candidateSet.add(targetChord);
        }
        if (candidateSet.isEmpty()) {
            candidateSet.addAll(chromaTemplates.keySet());
        }

        String bestChord = "";
        double bestScore = -1.0;
        double secondScore = -1.0;
        double bestRawDot = 0.0;

        for (String sym : candidateSet) {
            double[] tpl = chromaTemplates.get(sym);
            if (tpl == null || tpl.length < 12) continue;
            double dot = 0.0;
            double outEnergy = 0.0;
            int tplCount = 0;
            int missingCount = 0;
            for (int c = 0; c < 12; c++) {
                dot += rawNormChroma[c] * tpl[c];
                if (tpl[c] <= 0.01) {
                    outEnergy += rawNormChroma[c];
                } else {
                    tplCount++;
                    if (rawNormChroma[c] < 0.18) {
                        missingCount++;
                    }
                }
            }
            double outRatio = chromaSum > 1e-6 ? (outEnergy / chromaSum) : 0.0;
            double missingRatio = tplCount > 0 ? ((double) missingCount / tplCount) : 0.0;
            int rpc = parseChordRootPc(sym);
            double bassBonus = (rpc >= 0) ? (0.14 * bassNorm[rpc]) : 0.0;
            double penalized = Math.max(0.0, dot + bassBonus - 0.16 * outRatio - 0.08 * missingRatio);
            if (penalized > bestScore) {
                secondScore = bestScore;
                bestScore = penalized;
                bestChord = sym;
                bestRawDot = dot;
            } else if (penalized > secondScore) {
                secondScore = penalized;
            }
        }

        if (bestChord.isEmpty() || bestScore < 0.0) {
            return new VerifiedChordResult(true, false, "", false, 0.0, 0.0, "PERFECT", 0, cancelRes.residualRms);
        }

        double margin = secondScore >= 0.0 ? Math.max(0.0, bestScore - secondScore) : Math.max(0.0, bestScore * 0.25);
        double conf = Math.min(1.0, Math.max(0.0, 0.80 * bestRawDot + 0.20 * Math.min(1.0, margin * 3.5)));
        if (cancelRes.residualRms < 0.018) conf *= 0.90;
        conf = applyConservativeCnnCheck(cleanSamples, n, sampleRate, bestChord, targetChord, conf);

        int calibratedOffset = rawBeatOffsetMs - calibratedLatencyMs;
        String timingTag = evaluateCalibratedTimingTag(calibratedOffset);
        boolean matched = targetChord != null && targetChord.equals(bestChord) && conf >= 0.62;

        return new VerifiedChordResult(
            false,
            hasOnset,
            bestChord,
            matched,
            Math.round(conf * 1000.0) / 1000.0,
            Math.round(margin * 1000.0) / 1000.0,
            timingTag,
            calibratedOffset,
            cancelRes.residualRms
        );
    }

    /**
     * 保守接入 GuitarSet 1D-CNN 校验：
     * - 仅作候选确认/防串音兜底；
     * - 未加载模型时 100% 透传原 DSP 置信度。
     */
    private static double applyConservativeCnnCheck(
        float[] samples,
        int length,
        int sampleRate,
        String bestChord,
        String targetChord,
        double baseConf
    ) {
        OnDeviceChordCnnVerifier cnn = OnDeviceChordCnnVerifier.getGlobalInstance();
        if (cnn == null || samples == null || length < 512) {
            return baseConf;
        }
        int bestCls = OnDeviceChordCnnVerifier.canonicalClassForSymbol(bestChord);
        if (bestCls <= 0) {
            return baseConf;
        }
        int tgtCls = OnDeviceChordCnnVerifier.canonicalClassForSymbol(targetChord);
        OnDeviceChordCnnVerifier.Prediction pred = cnn.predictFromFloatSamples(samples, length, sampleRate);
        if (pred.probs[bestCls] >= 0.22) {
            return Math.min(0.99, baseConf + 0.08);
        }
        if (pred.probs[0] >= 0.65 || (tgtCls > 0 && pred.probs[tgtCls] < 0.04 && pred.topProb >= 0.72 && pred.topClass != bestCls)) {
            return baseConf * 0.68;
        }
        return baseConf;
    }
}
