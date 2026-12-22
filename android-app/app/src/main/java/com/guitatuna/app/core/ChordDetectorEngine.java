package com.guitatuna.app.core;

import java.util.ArrayDeque;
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
    private static final Map<String, String[]> CHORD_STRING_DIAG_TIPS_EN = new HashMap<>();

    static {
        // 各常用和弦从低音弦到高音1弦的期望发音 MIDI 列表
        CHORD_EXPECTED_MIDIS.put("C", new int[]{48, 52, 55, 60, 64});
        CHORD_EXPECTED_MIDIS.put("G", new int[]{43, 47, 50, 55, 59, 67});
        CHORD_EXPECTED_MIDIS.put("Am", new int[]{45, 52, 57, 60, 64});
        CHORD_EXPECTED_MIDIS.put("Em", new int[]{40, 47, 52, 55, 59, 64});
        CHORD_EXPECTED_MIDIS.put("F", new int[]{41, 48, 53, 57, 60, 65});
        CHORD_EXPECTED_MIDIS.put("Fmaj7", new int[]{53, 57, 60, 64});
        CHORD_EXPECTED_MIDIS.put("D", new int[]{50, 57, 62, 66});
        CHORD_EXPECTED_MIDIS.put("Dm", new int[]{50, 57, 62, 65});
        CHORD_EXPECTED_MIDIS.put("E", new int[]{40, 47, 52, 56, 59, 64});
        CHORD_EXPECTED_MIDIS.put("A", new int[]{45, 52, 57, 61, 64});
        CHORD_EXPECTED_MIDIS.put("Cadd9", new int[]{48, 52, 55, 62, 67});
        CHORD_EXPECTED_MIDIS.put("Em7", new int[]{40, 47, 52, 55, 62, 67});
        // 免横按开放/常用指法（与 VirtualGuitarEngine / SKILL_GRAPH 对齐）
        CHORD_EXPECTED_MIDIS.put("D7", new int[]{50, 57, 60, 66});
        CHORD_EXPECTED_MIDIS.put("E7", new int[]{40, 47, 50, 56, 59, 64});
        CHORD_EXPECTED_MIDIS.put("G7", new int[]{43, 47, 50, 55, 59, 65});
        CHORD_EXPECTED_MIDIS.put("Bm7", new int[]{47, 50, 57, 59, 66});
        CHORD_EXPECTED_MIDIS.put("B7", new int[]{47, 51, 57, 59, 66});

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
        CHORD_STRING_DIAG_TIPS.put("Dm", new String[]{
            "4弦空弦根音偏弱",
            "3弦2品中指按弦力度不足",
            "2弦3品无名指需靠近品丝",
            "1弦1品食指闷音，请立起食指指尖！"
        });
        CHORD_STRING_DIAG_TIPS.put("Em", new String[]{
            "6弦空弦低音未充分扫响",
            "5弦2品中指未按实",
            "4弦2品无名指闷音",
            "3弦空弦被无名指碰哑",
            "2弦空弦偏弱",
            "1弦空弦清晰度不足"
        });
        CHORD_STRING_DIAG_TIPS.put("E", new String[]{
            "6弦空弦低音偏弱",
            "5弦2品中指未按实",
            "4弦2品无名指未按实",
            "3弦1品食指未垂直按弦，三音易闷",
            "2弦空弦被食指指根蹭哑",
            "1弦空弦清晰度不足"
        });
        CHORD_STRING_DIAG_TIPS.put("A", new String[]{
            "5弦空弦根音偏弱",
            "4弦2品食指未贴近品丝",
            "3弦2品中指被挤闷",
            "2弦2品无名指需内收靠近品丝",
            "1弦空弦被无名指肚碰哑，请抬高腕部留出空间！"
        });
        CHORD_STRING_DIAG_TIPS.put("F", new String[]{
            "6弦1品大横按根音发虚，食指微向琴头侧旋压弦",
            "5弦3品无名指偏弱",
            "4弦3品小指闷音",
            "3弦2品中指未立起",
            "2弦1品横按未压实，调整食指指节位置避开指缝",
            "1弦1品高音闷死，食指根部加力压紧细弦！"
        });
        CHORD_STRING_DIAG_TIPS.put("Fmaj7", new String[]{
            "4弦3品无名指根音偏弱",
            "3弦2品中指被碰哑",
            "2弦1品食指未按实",
            "1弦空弦高音被食指肚闷死，请稍微立起食指！"
        });
        CHORD_STRING_DIAG_TIPS.put("Cadd9", new String[]{
            "5弦3品中指根音偏弱",
            "4弦2品食指未按实",
            "3弦空弦被食指指腹碰哑",
            "2弦3品无名指需垂直立起",
            "1弦3品小指高音偏弱"
        });
        CHORD_STRING_DIAG_TIPS.put("Em7", new String[]{
            "6弦空弦低音偏弱",
            "5弦2品食指未按实",
            "4弦2品中指未按实",
            "3弦空弦清晰度不足",
            "2弦3品无名指闷音",
            "1弦3品小指高音需按到底"
        });
        CHORD_STRING_DIAG_TIPS.put("D7", new String[]{
            "4弦空弦根音 D 偏弱",
            "3弦2品中指未按实",
            "2弦1品食指七音 C 闷音，请立起指尖",
            "1弦2品无名指高音 F# 需靠近品丝"
        });
        CHORD_STRING_DIAG_TIPS.put("E7", new String[]{
            "6弦空弦低音 E 偏弱",
            "5弦2品中指未按实",
            "4弦空弦七音 D 未扫响",
            "3弦1品食指 G# 闷音",
            "2弦空弦被食指指根蹭哑",
            "1弦空弦高音清晰度不足"
        });
        CHORD_STRING_DIAG_TIPS.put("G7", new String[]{
            "6弦3品根音 G 偏弱",
            "5弦2品中指闷音，请立起关节",
            "4弦空弦被碰哑",
            "3弦空弦偏弱",
            "2弦空弦被无名指碰到",
            "1弦1品小指七音 F 未按到底！"
        });
        CHORD_STRING_DIAG_TIPS.put("Bm7", new String[]{
            "5弦2品食指根音 B 未按实",
            "4弦空弦 D 偏弱",
            "3弦2品无名指闷音",
            "2弦空弦被碰到发闷",
            "1弦2品小指三音 F# 需垂直按弦"
        });
        CHORD_STRING_DIAG_TIPS.put("B7", new String[]{
            "5弦2品食指根音偏弱",
            "4弦1品中指三音 D# 闷音",
            "3弦2品无名指七音 A 未贴近品丝",
            "2弦空弦清晰度不足",
            "1弦2品小指 F# 高音发虚"
        });

        CHORD_STRING_DIAG_TIPS_EN.put("C", new String[]{
            "5th string (3rd fret) root is weak — press closer to the fret wire with your ring finger",
            "4th string (2nd fret) is muted — arch your middle finger's first knuckle",
            "3rd open string is damped — lift the pad of your middle finger slightly",
            "2nd string (1st fret) is muted — press cleanly with the tip of your index finger",
            "1st open string is muted — raise the base of your index finger so string 1 rings freely"
        });
        CHORD_STRING_DIAG_TIPS_EN.put("Am", new String[]{
            "5th open string root is weak",
            "4th string (2nd fret) is buzzed — press firmly with your middle finger",
            "3rd string (2nd fret) is muted — move your ring finger closer to the fret wire",
            "2nd string (1st fret) is muted — arch your index fingertip",
            "1st open string is touched by your index finger — shift your thumb/palm slightly forward"
        });
        CHORD_STRING_DIAG_TIPS_EN.put("G", new String[]{
            "6th string (3rd fret) bass root is weak",
            "5th string (2nd fret) is damped — arch the finger on string 6",
            "4th open string is muted",
            "3rd open string lacks clarity",
            "2nd open string is touched by your ring finger",
            "1st string (3rd fret) high note is muted — press firmly with pinky/ring finger"
        });
        CHORD_STRING_DIAG_TIPS_EN.put("D", new String[]{
            "4th open string root was missed in the strum",
            "3rd string (2nd fret) index finger needs firmer pressure",
            "2nd string (3rd fret) ring finger is muted",
            "1st string (2nd fret) is damped by your ring finger pad — arch your ring finger knuckle"
        });
        CHORD_STRING_DIAG_TIPS_EN.put("Dm", new String[]{
            "4th open string root is weak",
            "3rd string (2nd fret) middle finger needs firmer pressure",
            "2nd string (3rd fret) ring finger should sit closer to the fret wire",
            "1st string (1st fret) index finger is muted — press with the fingertip"
        });
        CHORD_STRING_DIAG_TIPS_EN.put("Em", new String[]{
            "6th open string bass root was missed",
            "5th string (2nd fret) middle finger buzzes",
            "4th string (2nd fret) ring finger is muted",
            "3rd open string is damped by your ring finger",
            "2nd open string is weak",
            "1st open string lacks ring"
        });
        CHORD_STRING_DIAG_TIPS_EN.put("E", new String[]{
            "6th open string bass root is weak",
            "5th string (2nd fret) middle finger buzzes",
            "4th string (2nd fret) ring finger is muted",
            "3rd string (1st fret) index finger needs vertical arch",
            "2nd open string is touched by your index finger",
            "1st open string lacks ring"
        });
        CHORD_STRING_DIAG_TIPS_EN.put("A", new String[]{
            "5th open string root is weak",
            "4th string (2nd fret) index finger should slide closer to the fret",
            "3rd string (2nd fret) middle finger feels crowded",
            "2nd string (2nd fret) ring finger needs tighter tuck near fret",
            "1st open string is damped by your ring finger — lift your wrist slightly"
        });
        CHORD_STRING_DIAG_TIPS_EN.put("F", new String[]{
            "6th string (1st fret) barre root buzzes — roll index slightly onto its bony side",
            "5th string (3rd fret) ring finger is weak",
            "4th string (3rd fret) pinky is muted",
            "3rd string (2nd fret) middle finger needs vertical arch",
            "2nd string (1st fret) falls in a finger crease — shift index slightly up or down",
            "1st string (1st fret) treble is muted — anchor index base firmly"
        });
        CHORD_STRING_DIAG_TIPS_EN.put("Fmaj7", new String[]{
            "4th string (3rd fret) ring finger root is weak",
            "3rd string (2nd fret) middle finger is damped",
            "2nd string (1st fret) index finger is muted",
            "1st open string is muted by your index finger pad — arch your index fingertip"
        });
        CHORD_STRING_DIAG_TIPS_EN.put("Cadd9", new String[]{
            "5th string (3rd fret) middle finger root is weak",
            "4th string (2nd fret) index finger buzzes",
            "3rd open string is damped by index pad",
            "2nd string (3rd fret) ring finger needs vertical arch",
            "1st string (3rd fret) pinky treble is weak"
        });
        CHORD_STRING_DIAG_TIPS_EN.put("Em7", new String[]{
            "6th open string bass is weak",
            "5th string (2nd fret) index finger buzzes",
            "4th string (2nd fret) middle finger is muted",
            "3rd open string lacks clarity",
            "2nd string (3rd fret) ring finger is muted",
            "1st string (3rd fret) pinky needs firmer pressure"
        });
        CHORD_STRING_DIAG_TIPS_EN.put("D7", new String[]{
            "4th open string root D is weak",
            "3rd string (2nd fret) middle finger needs firmer pressure",
            "2nd string (1st fret) index finger mutes the b7 (C) — arch the fingertip",
            "1st string (2nd fret) ring finger treble F# should sit closer to the fret wire"
        });
        CHORD_STRING_DIAG_TIPS_EN.put("E7", new String[]{
            "6th open string bass E is weak",
            "5th string (2nd fret) middle finger buzzes",
            "4th open string b7 (D) missed in the strum",
            "3rd string (1st fret) index finger mutes G#",
            "2nd open string is touched by your index finger base",
            "1st open string lacks ring"
        });
        CHORD_STRING_DIAG_TIPS_EN.put("G7", new String[]{
            "6th string (3rd fret) bass root G is weak",
            "5th string (2nd fret) middle finger is muted — arch the knuckle",
            "4th open string is damped",
            "3rd open string is weak",
            "2nd open string is touched by your ring finger",
            "1st string (1st fret) pinky b7 (F) needs firm pressure"
        });
        CHORD_STRING_DIAG_TIPS_EN.put("Bm7", new String[]{
            "5th string (2nd fret) index root B needs firmer pressure",
            "4th open string D is weak",
            "3rd string (2nd fret) ring finger is muted",
            "2nd open string is damped",
            "1st string (2nd fret) pinky F# treble needs vertical arch"
        });
        CHORD_STRING_DIAG_TIPS_EN.put("B7", new String[]{
            "5th string (2nd fret) index root is weak",
            "4th string (1st fret) middle finger mutes D#",
            "3rd string (2nd fret) ring finger b7 (A) should hug the fret wire",
            "2nd open string lacks clarity",
            "1st string (2nd fret) pinky F# treble is thin"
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
        return diagnoseMutedStrings(samples, sampleRate, targetChord, false);
    }

    public static String diagnoseMutedStrings(
        float[] samples, int sampleRate, String targetChord, boolean preferEnglish
    ) {
        int[] expected = CHORD_EXPECTED_MIDIS.get(targetChord);
        if (expected == null || expected.length == 0) {
            return preferEnglish
                ? "✅ Balanced string resonance — clean left-hand posture!"
                : "✅ 各弦共鸣均衡，手型保持很棒！";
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
            String[] tips = (preferEnglish ? CHORD_STRING_DIAG_TIPS_EN : CHORD_STRING_DIAG_TIPS).get(targetChord);
            if (tips != null && weakestIdx < tips.length) {
                return (preferEnglish ? "💡 Mute check: " : "💡 闷弦诊断：") + tips[weakestIdx];
            }
            return preferEnglish
                ? "💡 Mute check: treble strings on " + targetChord + " sound weak — arch fingertips clear of adjacent strings"
                : "💡 闷弦诊断：" + targetChord + " 和弦高音弦偏弱，请立起左手指尖避免碰邻弦";
        }
        return preferEnglish
            ? "✅ All strings ringing clearly — no buzz or muting detected!"
            : "✅ 弦音颗颗饱满通透，无闷弦碰弦！";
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

        // 使用精确频率 Goertzel 避免低音区整数 FFT bin (10.77Hz) 将 E2/F2 混叠
        double[] chroma = new double[12];
        for (int midi = 39; midi <= 76; midi++) {
            double freq = 440.0 * Math.pow(2.0, (midi - 69.0) / 12.0);
            double weight = midi < 52 ? 1.25 : 1.0;
            chroma[midi % 12] += goertzelMagExact(samples, freq, sampleRate) * weight;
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
    public static final double DEFAULT_RMS_GATE = 0.014;
    private static volatile double activeRmsGate = DEFAULT_RMS_GATE;

    public static void setAdaptiveRmsGate(double gate) {
        if (Double.isNaN(gate) || Double.isInfinite(gate) || gate <= 0.0) {
            activeRmsGate = DEFAULT_RMS_GATE;
        } else {
            activeRmsGate = Math.max(0.008, Math.min(0.032, gate));
        }
    }

    public static double getAdaptiveRmsGate() {
        return activeRmsGate;
    }

    public static void resetAdaptiveRmsGate() {
        activeRmsGate = DEFAULT_RMS_GATE;
    }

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
        public final String diagnosisTip;
        public final boolean echoRejected;

        public VerifiedChordResult(
            boolean silent, boolean hasOnset, String detectedChord, boolean targetMatched,
            double confidence, double margin, String timingTag, int calibratedOffsetMs, double rms
        ) {
            this(
                silent, hasOnset, detectedChord, targetMatched,
                confidence, margin, timingTag, calibratedOffsetMs, rms, "", false
            );
        }

        public VerifiedChordResult(
            boolean silent, boolean hasOnset, String detectedChord, boolean targetMatched,
            double confidence, double margin, String timingTag, int calibratedOffsetMs, double rms,
            String diagnosisTip, boolean echoRejected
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
            this.diagnosisTip = diagnosisTip != null ? diagnosisTip : "";
            this.echoRejected = echoRejected;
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
        return verifyTargetChord(
            pcm16, length, sampleRate, allowedChords, chromaTemplates,
            targetChord, rawBeatOffsetMs, calibratedLatencyMs, prevRms, false
        );
    }

    public static VerifiedChordResult verifyTargetChord(
        short[] pcm16, int length, int sampleRate,
        List<String> allowedChords, Map<String, double[]> chromaTemplates,
        String targetChord, int rawBeatOffsetMs, int calibratedLatencyMs, double prevRms,
        boolean preferEnglish
    ) {
        return verifyTargetChordInternal(
            pcm16, length, sampleRate, allowedChords, chromaTemplates,
            targetChord, rawBeatOffsetMs, calibratedLatencyMs, prevRms,
            preferEnglish, null, null, null, 0L
        );
    }

    private static final int GOERTZEL_SR_22K = 22050;
    private static final int GOERTZEL_MIDI_MIN = 39;
    private static final int GOERTZEL_MIDI_MAX = 76;
    private static final int GOERTZEL_NUM_BINS = GOERTZEL_MIDI_MAX - GOERTZEL_MIDI_MIN + 1;
    private static final double[] G22K_COEFF_F1 = new double[GOERTZEL_NUM_BINS];
    private static final double[] G22K_COS_F1 = new double[GOERTZEL_NUM_BINS];
    private static final double[] G22K_SIN_F1 = new double[GOERTZEL_NUM_BINS];
    private static final double[] G22K_COEFF_F2 = new double[GOERTZEL_NUM_BINS];
    private static final double[] G22K_COS_F2 = new double[GOERTZEL_NUM_BINS];
    private static final double[] G22K_SIN_F2 = new double[GOERTZEL_NUM_BINS];

    static {
        for (int i = 0; i < GOERTZEL_NUM_BINS; i++) {
            int midi = GOERTZEL_MIDI_MIN + i;
            double f1 = 440.0 * Math.pow(2.0, (midi - 69.0) / 12.0);
            double w1 = 2.0 * Math.PI * f1 / GOERTZEL_SR_22K;
            G22K_COS_F1[i] = Math.cos(w1);
            G22K_SIN_F1[i] = Math.sin(w1);
            G22K_COEFF_F1[i] = 2.0 * G22K_COS_F1[i];

            double w2 = 2.0 * Math.PI * (f1 * 2.0) / GOERTZEL_SR_22K;
            G22K_COS_F2[i] = Math.cos(w2);
            G22K_SIN_F2[i] = Math.sin(w2);
            G22K_COEFF_F2[i] = 2.0 * G22K_COS_F2[i];
        }
    }

    private static double goertzelMagPrecomputed(float[] samples, int n, double coeff, double cosW, double sinW) {
        double sPrev = 0.0;
        double sPrev2 = 0.0;
        for (int i = 0; i < n; i++) {
            double s = samples[i] + coeff * sPrev - sPrev2;
            sPrev2 = sPrev;
            sPrev = s;
        }
        double real = sPrev - sPrev2 * cosW;
        double imag = sPrev2 * sinW;
        return Math.sqrt(real * real + imag * imag) / Math.max(1, n);
    }

    /** Package-private 38-bin exact-frequency Goertzel salience helper (MIDI 39..76). */
    static double[] computeMidiSalience38(float[] samples, int n, int sampleRate) {
        double[] sal = new double[GOERTZEL_NUM_BINS];
        if (sampleRate == GOERTZEL_SR_22K) {
            for (int i = 0; i < GOERTZEL_NUM_BINS; i++) {
                sal[i] = goertzelMagPrecomputed(samples, n, G22K_COEFF_F1[i], G22K_COS_F1[i], G22K_SIN_F1[i])
                    + 0.45 * goertzelMagPrecomputed(samples, n, G22K_COEFF_F2[i], G22K_COS_F2[i], G22K_SIN_F2[i]);
            }
            return sal;
        }
        float[] slice = (n == samples.length) ? samples : java.util.Arrays.copyOf(samples, n);
        for (int i = 0; i < GOERTZEL_NUM_BINS; i++) {
            int midi = GOERTZEL_MIDI_MIN + i;
            double freq = 440.0 * Math.pow(2.0, (midi - 69.0) / 12.0);
            sal[i] = goertzelMagExact(slice, freq, sampleRate)
                + 0.45 * goertzelMagExact(slice, freq * 2.0, sampleRate);
        }
        return sal;
    }

    /**
     * Song-scoped conditional posterior over allowed candidate triads plus N (and EXT for GCNN2).
     * Eliminates out-of-key chord dilution by running masked softmax directly over raw logits.
     */
    public static Map<String, Double> computeCandidateConditionalPosterior(
        OnDeviceChordCnnVerifier cnn,
        float[] samples,
        int length,
        int sampleRate,
        java.util.Collection<String> candidateChords
    ) {
        if (cnn == null || samples == null || length < 512 || candidateChords == null || candidateChords.isEmpty()) {
            return new java.util.LinkedHashMap<>();
        }
        OnDeviceChordCnnVerifier.Prediction pred = cnn.predictFromFloatSamples(samples, length, sampleRate);
        return computeCandidateConditionalPosterior(pred, candidateChords);
    }

    /** Single-pass masked softmax reusing an already-computed GCNN prediction. */
    public static Map<String, Double> computeCandidateConditionalPosterior(
        OnDeviceChordCnnVerifier.Prediction pred,
        java.util.Collection<String> candidateChords
    ) {
        Map<String, Double> out = new java.util.LinkedHashMap<>();
        if (pred == null || pred.logits == null || pred.logits.length == 0
            || candidateChords == null || candidateChords.isEmpty()) {
            return out;
        }
        float[] logits = pred.logits;
        boolean hasExt = logits.length >= OnDeviceChordCnnVerifier.NUM_CLASSES_V2;
        Set<Integer> activeIndices = new LinkedHashSet<>();
        activeIndices.add(0); // "N"
        if (hasExt) {
            activeIndices.add(25); // "EXT"
        }
        Map<String, Integer> symToIdx = new java.util.LinkedHashMap<>();
        for (String sym : candidateChords) {
            if (sym == null || sym.isEmpty()) continue;
            if (!OnDeviceChordCnnVerifier.isSupportedCanonicalTriad(sym)) continue;
            int cls = OnDeviceChordCnnVerifier.canonicalClassForSymbol(sym);
            if (cls > 0 && cls < logits.length) {
                activeIndices.add(cls);
                symToIdx.put(sym, cls);
            }
        }
        if (symToIdx.isEmpty()) {
            return out;
        }
        double maxLogit = Double.NEGATIVE_INFINITY;
        for (int idx : activeIndices) {
            if (logits[idx] > maxLogit) maxLogit = logits[idx];
        }
        double sumExp = 0.0;
        Map<Integer, Double> idxExp = new java.util.HashMap<>(activeIndices.size());
        for (int idx : activeIndices) {
            double e = Math.exp(logits[idx] - maxLogit);
            idxExp.put(idx, e);
            sumExp += e;
        }
        if (sumExp <= 0.0) {
            return out;
        }
        out.put("N", idxExp.get(0) / sumExp);
        if (hasExt) {
            out.put("EXT", idxExp.get(25) / sumExp);
        }
        for (Map.Entry<String, Integer> e : symToIdx.entrySet()) {
            out.put(e.getKey(), idxExp.get(e.getValue()) / sumExp);
        }
        return out;
    }

    /**
     * Fingerstyle & arpeggio chord/step verifier with score-informed sustain masking.
     */
    public static VerifiedChordResult verifyTargetChordWithSustainMask(
        short[] pcm16,
        int length,
        int sampleRate,
        List<String> allowedChords,
        Map<String, double[]> chromaTemplates,
        String targetChord,
        int rawBeatOffsetMs,
        int calibratedLatencyMs,
        double prevRms,
        boolean preferEnglish,
        ScoreInformedSustainMasker sustainMasker,
        int[] prevSustainingMidis,
        int[] currentExpectedMidis,
        long stepElapsedMs
    ) {
        return verifyTargetChordInternal(
            pcm16, length, sampleRate, allowedChords, chromaTemplates,
            targetChord, rawBeatOffsetMs, calibratedLatencyMs, prevRms,
            preferEnglish, sustainMasker, prevSustainingMidis, currentExpectedMidis, stepElapsedMs
        );
    }

    private static VerifiedChordResult verifyTargetChordInternal(
        short[] pcm16,
        int length,
        int sampleRate,
        List<String> allowedChords,
        Map<String, double[]> chromaTemplates,
        String targetChord,
        int rawBeatOffsetMs,
        int calibratedLatencyMs,
        double prevRms,
        boolean preferEnglish,
        ScoreInformedSustainMasker sustainMasker,
        int[] prevSustainingMidis,
        int[] currentExpectedMidis,
        long stepElapsedMs
    ) {
        if (pcm16 == null || length < 512) {
            return new VerifiedChordResult(true, false, "", false, 0.0, 0.0, "PERFECT", 0, 0.0);
        }
        int n = Math.min(2048, Math.min(length, pcm16.length));
        float[] samples = new float[n];
        double sq = 0.0;
        for (int i = 0; i < n; i++) {
            float v = pcm16[i] / 32768.0f;
            samples[i] = v;
            sq += v * v;
        }
        double rms = Math.sqrt(sq / n);
        if (rms < activeRmsGate) {
            return new VerifiedChordResult(true, false, "", false, 0.0, 0.0, "PERFECT", 0, rms);
        }

        boolean hasOnset = prevRms <= 0.006 || (rms / Math.max(0.006, prevRms)) >= 1.35;

        // 精确频率 Goertzel + 频谱锐化：解决 2048@22050 (10.77Hz/bin) 下 E2(82.41Hz) 与 F2(87.31Hz) 混叠
        final int midiMin = 39;
        final int midiMax = 76;
        final int numBins = midiMax - midiMin + 1;
        double[] sal = computeMidiSalience38(samples, n, sampleRate);
        if (sustainMasker != null) {
            sal = (stepElapsedMs > 1_000_000_000L)
                ? sustainMasker.maskSalienceAutoDt(sal, prevSustainingMidis, currentExpectedMidis, stepElapsedMs)
                : sustainMasker.maskSalience(sal, prevSustainingMidis, currentExpectedMidis, stepElapsedMs);
        }
        double[] chroma = new double[12];
        double[] bassChroma = new double[12];
        for (int i = 1; i < numBins - 1; i++) {
            int midi = midiMin + i;
            double sharp = Math.max(0.0, sal[i] - 0.35 * 0.5 * (sal[i - 1] + sal[i + 1]));
            chroma[midi % 12] += sharp;
            if (midi <= 55) {
                bassChroma[midi % 12] += sharp * ((56.0 - midi) / 16.0);
            }
        }

        double normSq = 0.0;
        for (double c : chroma) normSq += c * c;
        double norm = Math.sqrt(normSq);
        if (norm < 1e-6) {
            return new VerifiedChordResult(true, false, "", false, 0.0, 0.0, "PERFECT", 0, rms);
        }
        for (int i = 0; i < 12; i++) chroma[i] /= norm;

        double maxBass = 1e-9;
        for (double b : bassChroma) {
            if (b > maxBass) maxBass = b;
        }
        for (int i = 0; i < 12; i++) bassChroma[i] /= maxBass;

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

        OnDeviceChordCnnVerifier cnn = OnDeviceChordCnnVerifier.getGlobalInstance();
        OnDeviceChordCnnVerifier.Prediction cnnPred = (cnn != null && n >= 512)
            ? cnn.predictFromFloatSamples(samples, n, sampleRate)
            : null;
        Map<String, Double> condPost = (cnnPred != null && !candidateSet.isEmpty())
            ? computeCandidateConditionalPosterior(cnnPred, candidateSet)
            : java.util.Collections.emptyMap();
        double pNoise = condPost.containsKey("N") ? condPost.get("N") : 0.0;
        double pExt = condPost.containsKey("EXT") ? condPost.get("EXT") : 0.0;
        boolean useFusion = !condPost.isEmpty() && pNoise < 0.60;

        String bestChord = "";
        double bestScore = -1.0;
        double secondScore = -1.0;
        double bestRawDot = 0.0;

        for (String sym : candidateSet) {
            double[] tpl = chromaTemplates.get(sym);
            if (tpl == null || tpl.length < 12) continue;
            double dot = 0.0;
            for (int c = 0; c < 12; c++) dot += chroma[c] * tpl[c];
            int rpc = parseChordRootPc(sym);
            double bassBonus = (rpc >= 0) ? (0.10 * bassChroma[rpc]) : 0.0;
            double dspScore = dot + bassBonus;
            double effectiveScore = dspScore;
            if (useFusion) {
                Double pSym = condPost.get(sym);
                if (pSym != null) {
                    effectiveScore = 0.72 * dspScore + 0.28 * pSym;
                } else {
                    effectiveScore = 0.72 * dspScore + 0.28 * pExt;
                }
            }
            if (effectiveScore > bestScore) {
                secondScore = bestScore;
                bestScore = effectiveScore;
                bestChord = sym;
                bestRawDot = dot;
            } else if (effectiveScore > secondScore) {
                secondScore = effectiveScore;
            }
        }

        if (bestChord.isEmpty() || bestScore < 0.0) {
            return new VerifiedChordResult(true, false, "", false, 0.0, 0.0, "PERFECT", 0, rms);
        }

        double margin = secondScore >= 0.0 ? Math.max(0.0, bestScore - secondScore) : Math.max(0.0, bestScore * 0.25);
        double conf = Math.min(1.0, Math.max(0.0, 0.72 * bestRawDot + 0.28 * Math.min(1.0, margin * 3.0)));
        if (rms < 0.020) conf *= 0.85;
        conf = !condPost.isEmpty()
            ? applyCandidateConditionedCnnAdjustment(condPost, bestChord, targetChord, conf)
            : applyConservativeCnnCheckFromPred(cnnPred, bestChord, targetChord, conf);

        int calibratedOffset = rawBeatOffsetMs - calibratedLatencyMs;
        String timingTag = evaluateCalibratedTimingTag(calibratedOffset);
        boolean matched = targetChord != null && targetChord.equals(bestChord) && conf >= 0.62;
        String diagChord = (targetChord != null && !targetChord.isEmpty()) ? targetChord : bestChord;
        String diagTip = diagnoseMutedStrings(samples, sampleRate, diagChord, preferEnglish);

        return new VerifiedChordResult(
            false,
            hasOnset,
            bestChord,
            matched,
            Math.round(conf * 1000.0) / 1000.0,
            Math.round(margin * 1000.0) / 1000.0,
            timingTag,
            calibratedOffset,
            rms,
            diagTip,
            false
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
        return verifyTargetChordWithReference(
            pcm16, length, sampleRate, refMono, refLength, refSampleRate,
            allowedChords, chromaTemplates, targetChord, rawBeatOffsetMs,
            calibratedLatencyMs, prevRms, false
        );
    }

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
        double prevRms,
        boolean preferEnglish
    ) {
        return verifyTargetChordWithReferenceAndSustainMask(
            pcm16, length, sampleRate, refMono, refLength, refSampleRate,
            allowedChords, chromaTemplates, targetChord, rawBeatOffsetMs,
            calibratedLatencyMs, prevRms, preferEnglish, null, null, null, 0L
        );
    }

    /** Speaker-reference echo cancellation PLUS score-informed sustain masking (single-pass CNN). */
    public static VerifiedChordResult verifyTargetChordWithReferenceAndSustainMask(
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
        double prevRms,
        boolean preferEnglish,
        ScoreInformedSustainMasker sustainMasker,
        int[] prevSustainingMidis,
        int[] currentExpectedMidis,
        long nowMs
    ) {
        if (refMono == null || refLength < 256) {
            return verifyTargetChordWithSustainMask(
                pcm16, length, sampleRate, allowedChords, chromaTemplates,
                targetChord, rawBeatOffsetMs, calibratedLatencyMs, prevRms, preferEnglish,
                sustainMasker, prevSustainingMidis, currentExpectedMidis, nowMs
            );
        }

        SpeakerReferenceCanceller.CancelResult cancelRes = SpeakerReferenceCanceller.cancel(
            pcm16, length, sampleRate, refMono, refLength, refSampleRate, calibratedLatencyMs
        );
        if (cancelRes.echoDominated || cancelRes.residualRms < Math.max(0.007, activeRmsGate * 0.86) || cancelRes.length < 512) {
            return new VerifiedChordResult(
                true, false, "", false, 0.0, 0.0, "PERFECT", 0,
                cancelRes.residualRms, "", cancelRes.echoDominated
            );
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
        if (sampleRate == GOERTZEL_SR_22K) {
            for (int i = 0; i < numBins; i++) {
                double resSal = goertzelMagPrecomputed(cleanSamples, n, G22K_COEFF_F1[i], G22K_COS_F1[i], G22K_SIN_F1[i])
                    + 0.55 * goertzelMagPrecomputed(cleanSamples, n, G22K_COEFF_F2[i], G22K_COS_F2[i], G22K_SIN_F2[i]);
                if (hasRef && cancelRes.correlation < 0.45) {
                    double refSal = goertzelMagPrecomputed(refAligned, refAligned.length, G22K_COEFF_F1[i], G22K_COS_F1[i], G22K_SIN_F1[i])
                        + 0.55 * goertzelMagPrecomputed(refAligned, refAligned.length, G22K_COEFF_F2[i], G22K_COS_F2[i], G22K_SIN_F2[i]);
                    resSal = Math.max(0.20 * resSal, resSal - 0.12 * cancelRes.alpha * refSal);
                }
                sal[i] = resSal;
            }
        } else {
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
        }
        if (sustainMasker != null) {
            sal = (nowMs > 1_000_000_000L)
                ? sustainMasker.maskSalienceAutoDt(sal, prevSustainingMidis, currentExpectedMidis, nowMs)
                : sustainMasker.maskSalience(sal, prevSustainingMidis, currentExpectedMidis, nowMs);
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

        OnDeviceChordCnnVerifier cnnRef = OnDeviceChordCnnVerifier.getGlobalInstance();
        OnDeviceChordCnnVerifier.Prediction cnnPredRef = (cnnRef != null && n >= 512)
            ? cnnRef.predictFromFloatSamples(cleanSamples, n, sampleRate)
            : null;
        Map<String, Double> condPostRef = (cnnPredRef != null && !candidateSet.isEmpty())
            ? computeCandidateConditionalPosterior(cnnPredRef, candidateSet)
            : java.util.Collections.emptyMap();
        double pNoiseRef = condPostRef.containsKey("N") ? condPostRef.get("N") : 0.0;
        double pExtRef = condPostRef.containsKey("EXT") ? condPostRef.get("EXT") : 0.0;
        boolean useFusionRef = !condPostRef.isEmpty() && pNoiseRef < 0.60;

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
            double effectiveScore = penalized;
            if (useFusionRef) {
                Double pSym = condPostRef.get(sym);
                if (pSym != null) {
                    effectiveScore = 0.72 * penalized + 0.28 * pSym;
                } else {
                    effectiveScore = 0.72 * penalized + 0.28 * pExtRef;
                }
            }
            if (effectiveScore > bestScore) {
                secondScore = bestScore;
                bestScore = effectiveScore;
                bestChord = sym;
                bestRawDot = dot;
            } else if (effectiveScore > secondScore) {
                secondScore = effectiveScore;
            }
        }

        if (bestChord.isEmpty() || bestScore < 0.0) {
            return new VerifiedChordResult(true, false, "", false, 0.0, 0.0, "PERFECT", 0, cancelRes.residualRms);
        }

        double margin = secondScore >= 0.0 ? Math.max(0.0, bestScore - secondScore) : Math.max(0.0, bestScore * 0.25);
        double conf = Math.min(1.0, Math.max(0.0, 0.80 * bestRawDot + 0.20 * Math.min(1.0, margin * 3.5)));
        if (cancelRes.residualRms < 0.018) conf *= 0.90;
        conf = !condPostRef.isEmpty()
            ? applyCandidateConditionedCnnAdjustment(condPostRef, bestChord, targetChord, conf)
            : applyConservativeCnnCheckFromPred(cnnPredRef, bestChord, targetChord, conf);

        int calibratedOffset = rawBeatOffsetMs - calibratedLatencyMs;
        String timingTag = evaluateCalibratedTimingTag(calibratedOffset);
        boolean matched = targetChord != null && targetChord.equals(bestChord) && conf >= 0.62;
        String diagChord = (targetChord != null && !targetChord.isEmpty()) ? targetChord : bestChord;
        String diagTip = diagnoseMutedStrings(cleanSamples, sampleRate, diagChord, preferEnglish);

        return new VerifiedChordResult(
            false,
            hasOnset,
            bestChord,
            matched,
            Math.round(conf * 1000.0) / 1000.0,
            Math.round(margin * 1000.0) / 1000.0,
            timingTag,
            calibratedOffset,
            cancelRes.residualRms,
            diagTip,
            false
        );
    }

    /**
     * Converts raw DSP/CNN score into a stratified PAVA-calibrated probability when
     * ChordConfidenceCalibrator is installed globally (otherwise returns rawConf unchanged).
     */
    public static double calibrateConfidence(double rawConf, String targetChord) {
        boolean cnnInDomain = OnDeviceChordCnnVerifier.getGlobalInstance() != null &&
            targetChord != null && !targetChord.isEmpty() &&
            OnDeviceChordCnnVerifier.isSupportedCanonicalTriad(targetChord);
        return ChordConfidenceCalibrator.calibrateGlobal(rawConf, cnnInDomain);
    }

    /** Single-pass confidence adjustment from precomputed candidate-restricted posterior. */
    private static double applyCandidateConditionedCnnAdjustment(
        Map<String, Double> condPost,
        String bestChord,
        String targetChord,
        double baseConf
    ) {
        double pNoise = condPost.containsKey("N") ? condPost.get("N") : 0.0;
        Double pBestObj = condPost.get(bestChord);
        if (pBestObj == null) {
            return baseConf;
        }
        double pBest = pBestObj;
        if (pBest >= 0.38 && pNoise < 0.45) {
            return Math.min(0.99, baseConf + 0.08 * pBest);
        }
        Double pTgtObj = targetChord != null ? condPost.get(targetChord) : null;
        if (pNoise >= 0.58 || (pTgtObj != null && pTgtObj < 0.06 && pBest < 0.15)) {
            return baseConf * 0.88;
        }
        return baseConf;
    }

    private static double applyConservativeCnnCheckFromPred(
        OnDeviceChordCnnVerifier.Prediction pred,
        String bestChord,
        String targetChord,
        double baseConf
    ) {
        if (pred == null) return baseConf;
        if (!OnDeviceChordCnnVerifier.isSupportedCanonicalTriad(bestChord)) return baseConf;
        if (targetChord != null && !targetChord.isEmpty() && !OnDeviceChordCnnVerifier.isSupportedCanonicalTriad(targetChord)) {
            return baseConf;
        }
        int bestCls = OnDeviceChordCnnVerifier.canonicalClassForSymbol(bestChord);
        if (bestCls <= 0) return baseConf;
        int tgtCls = OnDeviceChordCnnVerifier.canonicalClassForSymbol(targetChord);
        if (pred.probs.length >= OnDeviceChordCnnVerifier.NUM_CLASSES_V2) {
            if (pred.probs[bestCls] >= 0.24) {
                return Math.min(0.99, baseConf + 0.06);
            }
            if (pred.probs[0] >= 0.55 || pred.probs[25] >= 0.65 ||
                (tgtCls > 0 && pred.probs[tgtCls] < 0.04 && pred.topProb >= 0.68 && pred.topClass != bestCls)) {
                return baseConf * 0.90;
            }
            return baseConf;
        }
        if (pred.probs[bestCls] >= 0.22) {
            return Math.min(0.99, baseConf + 0.06);
        }
        if (pred.probs[0] >= 0.65 || (tgtCls > 0 && pred.probs[tgtCls] < 0.04 && pred.topProb >= 0.72 && pred.topClass != bestCls)) {
            return baseConf * 0.90;
        }
        return baseConf;
    }

    /**
     * 保守接入 GuitarSet 1D-CNN 校验：
     * - 仅对 25 类大/小三和弦定义域内和弦参与加权，七和弦/add9/sus 一律弃权；
     * - 降级为弱辅助证据（最多 +0.06 / x0.90 调和），不再拥有 0.68 一票否决权。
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
        if (!OnDeviceChordCnnVerifier.isSupportedCanonicalTriad(bestChord)) {
            return baseConf;
        }
        if (targetChord != null && !targetChord.isEmpty() && !OnDeviceChordCnnVerifier.isSupportedCanonicalTriad(targetChord)) {
            return baseConf;
        }
        int bestCls = OnDeviceChordCnnVerifier.canonicalClassForSymbol(bestChord);
        if (bestCls <= 0) {
            return baseConf;
        }
        int tgtCls = OnDeviceChordCnnVerifier.canonicalClassForSymbol(targetChord);
        OnDeviceChordCnnVerifier.Prediction pred = cnn.predictFromFloatSamples(samples, length, sampleRate);
        if (pred.probs.length >= OnDeviceChordCnnVerifier.NUM_CLASSES_V2) {
            // GCNN2 calibrated probabilities + trained "N" (idx 0) & "EXT" (idx 25) abstention class
            if (pred.probs[bestCls] >= 0.24) {
                return Math.min(0.99, baseConf + 0.06);
            }
            if (pred.probs[0] >= 0.55 || pred.probs[25] >= 0.65 ||
                (tgtCls > 0 && pred.probs[tgtCls] < 0.04 && pred.topProb >= 0.68 && pred.topClass != bestCls)) {
                return baseConf * 0.90;
            }
            return baseConf;
        }
        if (pred.probs[bestCls] >= 0.22) {
            return Math.min(0.99, baseConf + 0.06);
        }
        if (pred.probs[0] >= 0.65 || (tgtCls > 0 && pred.probs[tgtCls] < 0.04 && pred.topProb >= 0.72 && pred.topClass != bestCls)) {
            return baseConf * 0.90;
        }
        return baseConf;
    }

    /**
     * 直播流式跟弹专用：对 verifyTargetChord* 的原始帧做短时序平滑（verify 本身保持无状态）。
     * 消减单帧扫弦毛刺；echo/silent 帧按保护规则透传或衰减，不伪造命中。
     */
    public static class TemporalChordSmoother {
        private static final int MAX_WINDOW = 4;
        private static final int CONSENSUS_LOOKBACK = 3;

        private static final class FrameSlot {
            final boolean audible;
            final String detectedChord;
            final boolean targetMatched;
            final double confidence;

            FrameSlot(VerifiedChordResult raw) {
                this.audible = !raw.silent && !raw.echoRejected;
                this.detectedChord = raw.detectedChord != null ? raw.detectedChord : "";
                this.targetMatched = raw.targetMatched;
                this.confidence = raw.confidence;
            }
        }

        private final ArrayDeque<FrameSlot> window = new ArrayDeque<>();

        public void reset() {
            window.clear();
        }

        public VerifiedChordResult smooth(VerifiedChordResult raw, String targetChord) {
            if (raw == null) {
                return new VerifiedChordResult(true, false, "", false, 0.0, 0.0, "PERFECT", 0, 0.0);
            }

            if (raw.echoRejected) {
                window.addLast(new FrameSlot(raw));
                trimWindow();
                return raw;
            }

            window.addLast(new FrameSlot(raw));
            trimWindow();

            if (raw.silent) {
                double decayConf = decayConfidenceFromAudible();
                return new VerifiedChordResult(
                    true,
                    raw.hasOnset,
                    lastAudibleChord(""),
                    false,
                    decayConf,
                    raw.margin,
                    raw.timingTag,
                    raw.calibratedOffsetMs,
                    raw.rms,
                    raw.diagnosisTip,
                    false
                );
            }

            double smoothConf = smoothAudibleConfidence(raw.confidence);
            String smoothChord = consensusDetectedChord(raw.detectedChord);
            boolean smoothMatched = consensusTargetMatched(raw.targetMatched, smoothConf, targetChord);

            return new VerifiedChordResult(
                false,
                raw.hasOnset,
                smoothChord,
                smoothMatched,
                Math.round(smoothConf * 1000.0) / 1000.0,
                raw.margin,
                raw.timingTag,
                raw.calibratedOffsetMs,
                raw.rms,
                raw.diagnosisTip,
                false
            );
        }

        private void trimWindow() {
            while (window.size() > MAX_WINDOW) {
                window.removeFirst();
            }
        }

        private double decayConfidenceFromAudible() {
            double sum = 0.0;
            int n = 0;
            for (FrameSlot slot : window) {
                if (slot.audible) {
                    sum += slot.confidence;
                    n++;
                }
            }
            if (n == 0) {
                return 0.0;
            }
            return Math.max(0.0, (sum / n) * 0.55);
        }

        private double smoothAudibleConfidence(double currentConf) {
            double sum = currentConf;
            int n = 1;
            int taken = 1;
            for (int i = window.size() - 2; i >= 0 && taken < MAX_WINDOW; i--) {
                FrameSlot slot = slotAt(i);
                if (slot.audible) {
                    sum += slot.confidence;
                    n++;
                    taken++;
                }
            }
            return sum / n;
        }

        private FrameSlot slotAt(int index) {
            int pos = 0;
            for (FrameSlot slot : window) {
                if (pos == index) {
                    return slot;
                }
                pos++;
            }
            return window.peekLast();
        }

        private String lastAudibleChord(String fallback) {
            for (int i = window.size() - 1; i >= 0; i--) {
                FrameSlot slot = slotAt(i);
                if (slot.audible && !slot.detectedChord.isEmpty()) {
                    return slot.detectedChord;
                }
            }
            return fallback;
        }

        private List<FrameSlot> recentAudibleSlots() {
            ArrayList<FrameSlot> audible = new ArrayList<>();
            int start = Math.max(0, window.size() - CONSENSUS_LOOKBACK);
            int pos = 0;
            for (FrameSlot slot : window) {
                if (pos >= start && slot.audible) {
                    audible.add(slot);
                }
                pos++;
            }
            return audible;
        }

        private String consensusDetectedChord(String currentChord) {
            List<FrameSlot> audible = recentAudibleSlots();
            if (audible.isEmpty()) {
                return currentChord != null ? currentChord : "";
            }
            Map<String, Integer> votes = new HashMap<>();
            for (FrameSlot slot : audible) {
                String ch = slot.detectedChord;
                if (ch == null || ch.isEmpty()) {
                    continue;
                }
                votes.put(ch, votes.getOrDefault(ch, 0) + 1);
            }
            String best = currentChord != null ? currentChord : "";
            int bestVotes = 0;
            for (Map.Entry<String, Integer> e : votes.entrySet()) {
                if (e.getValue() > bestVotes) {
                    bestVotes = e.getValue();
                    best = e.getKey();
                }
            }
            if (bestVotes >= 2) {
                return best;
            }
            return currentChord != null ? currentChord : best;
        }

        private boolean consensusTargetMatched(boolean currentMatched, double smoothConf, String targetChord) {
            if (targetChord == null || targetChord.isEmpty()) {
                return currentMatched && smoothConf >= 0.62;
            }
            List<FrameSlot> audible = recentAudibleSlots();
            if (audible.size() < 2) {
                return currentMatched && smoothConf >= 0.62;
            }
            int matchVotes = 0;
            for (FrameSlot slot : audible) {
                if (slot.targetMatched) {
                    matchVotes++;
                }
            }
            if (matchVotes >= 2) {
                return smoothConf >= 0.60;
            }
            if (matchVotes == 0) {
                return false;
            }
            return currentMatched && smoothConf >= 0.62;
        }
    }
}
