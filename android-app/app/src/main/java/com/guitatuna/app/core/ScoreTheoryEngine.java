package com.guitatuna.app.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 曲谱解析与实时乐理变换核心引擎 (ChordPro 解析、半音移调、大横按一键简化、级数谱互转、按已会和弦筛歌)
 */
public class ScoreTheoryEngine {

    public static final List<String> NOTES = Arrays.asList(
        "C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"
    );
    private static final String[] DEGREE_LABELS = {
        "1", "#1", "2", "b3", "3", "4", "#4", "5", "b6", "6", "b7", "7"
    };
    private static final Map<String, String> FLAT_ALIAS = new HashMap<>();
    private static final Map<String, String> SIMPLIFY_MAP = new HashMap<>();
    private static final Pattern CHORD_SPLIT_PATTERN = Pattern.compile("^([A-G][#b]?)(.*)$");
    private static final Pattern INLINE_TOKEN_PATTERN = Pattern.compile("(\\[[^\\]]+\\])");

    static {
        FLAT_ALIAS.put("Db", "C#");
        FLAT_ALIAS.put("Eb", "D#");
        FLAT_ALIAS.put("Gb", "F#");
        FLAT_ALIAS.put("Ab", "G#");
        FLAT_ALIAS.put("Bb", "A#");

        SIMPLIFY_MAP.put("F", "Fmaj7");
        SIMPLIFY_MAP.put("Bm", "Bm7");
        SIMPLIFY_MAP.put("B", "B7");
        SIMPLIFY_MAP.put("F#m", "F#m7");
        SIMPLIFY_MAP.put("C#m", "Amaj7");
        SIMPLIFY_MAP.put("Gm", "Em7");
    }

    public static class TokenPair {
        public final String displayChord;
        public final String lookupChord;
        public final String lyric;

        public TokenPair(String displayChord, String lookupChord, String lyric) {
            this.displayChord = displayChord;
            this.lookupChord = lookupChord;
            this.lyric = lyric;
        }
    }

    public static class ScoreBlock {
        public final boolean isSection;
        public final String sectionTitle;
        public final List<TokenPair> tokens;

        public ScoreBlock(boolean isSection, String sectionTitle, List<TokenPair> tokens) {
            this.isSection = isSection;
            this.sectionTitle = sectionTitle;
            this.tokens = tokens;
        }
    }

    public static class ParsedScore {
        public final List<ScoreBlock> blocks;
        public final List<String> usedChords;

        public ParsedScore(List<ScoreBlock> blocks, List<String> usedChords) {
            this.blocks = blocks;
            this.usedChords = usedChords;
        }
    }

    public static String normalizeRoot(String root) {
        return FLAT_ALIAS.getOrDefault(root, root);
    }

    public static String transformChord(
        String sym, int semitones, boolean simplify, boolean toDegree, String baseKey
    ) {
        if (sym == null || sym.trim().isEmpty()) return "";
        Matcher m = CHORD_SPLIT_PATTERN.matcher(sym.trim());
        if (!m.matches()) return sym;

        String root = normalizeRoot(m.group(1));
        String suffix = m.group(2) != null ? m.group(2) : "";
        int idx = NOTES.indexOf(root);
        if (idx < 0) return sym;

        idx = (idx + semitones + 120) % 12;
        String transposed = NOTES.get(idx) + suffix;

        if (simplify && SIMPLIFY_MAP.containsKey(transposed)) {
            transposed = SIMPLIFY_MAP.get(transposed);
        }

        if (toDegree) {
            Matcher m2 = CHORD_SPLIT_PATTERN.matcher(transposed);
            if (!m2.matches()) return transposed;
            String cleanKey = normalizeRoot((baseKey != null ? baseKey : "C").replaceAll("m$", ""));
            int kIdx = Math.max(0, NOTES.indexOf(cleanKey));
            int pIdx = NOTES.indexOf(normalizeRoot(m2.group(1)));
            String deg = DEGREE_LABELS[(pIdx - kIdx + 12) % 12];
            return deg + (m2.group(2) != null ? m2.group(2) : "");
        }
        return transposed;
    }

    public static ParsedScore parseChordPro(
        String chordProText, int semitones, boolean simplify, boolean toDegree, String baseKey
    ) {
        List<ScoreBlock> blocks = new ArrayList<>();
        Set<String> used = new LinkedHashSet<>();
        if (chordProText == null) return new ParsedScore(blocks, new ArrayList<>());

        String[] lines = chordProText.split("\\r?\\n");
        for (String rawLine : lines) {
            String ln = rawLine.trim();
            if (ln.isEmpty()) continue;

            if (ln.startsWith("{") && ln.endsWith("}")) {
                if (ln.toLowerCase().startsWith("{section:")) {
                    String label = ln.substring(9, ln.length() - 1).trim();
                    blocks.add(new ScoreBlock(true, label, new ArrayList<>()));
                }
                continue;
            }

            List<TokenPair> pairs = new ArrayList<>();
            Matcher matcher = INLINE_TOKEN_PATTERN.matcher(ln);
            int lastEnd = 0;
            String pendingChord = "";

            while (matcher.find()) {
                if (matcher.start() > lastEnd) {
                    String segText = ln.substring(lastEnd, matcher.start());
                    String disp = pendingChord.isEmpty()
                        ? ""
                        : transformChord(pendingChord, semitones, simplify, toDegree, baseKey);
                    String look = pendingChord.isEmpty()
                        ? ""
                        : transformChord(pendingChord, semitones, simplify, false, baseKey);
                    if (!look.isEmpty()) used.add(look);
                    pairs.add(new TokenPair(disp, look, segText));
                    pendingChord = "";
                } else if (!pendingChord.isEmpty()) {
                    String disp = transformChord(pendingChord, semitones, simplify, toDegree, baseKey);
                    String look = transformChord(pendingChord, semitones, simplify, false, baseKey);
                    if (!look.isEmpty()) used.add(look);
                    pairs.add(new TokenPair(disp, look, "  "));
                }
                String bracketed = matcher.group(1);
                pendingChord = bracketed.substring(1, bracketed.length() - 1);
                lastEnd = matcher.end();
            }

            if (lastEnd < ln.length()) {
                String tail = ln.substring(lastEnd);
                String disp = pendingChord.isEmpty()
                    ? ""
                    : transformChord(pendingChord, semitones, simplify, toDegree, baseKey);
                String look = pendingChord.isEmpty()
                    ? ""
                    : transformChord(pendingChord, semitones, simplify, false, baseKey);
                if (!look.isEmpty()) used.add(look);
                pairs.add(new TokenPair(disp, look, tail));
            } else if (!pendingChord.isEmpty()) {
                String disp = transformChord(pendingChord, semitones, simplify, toDegree, baseKey);
                String look = transformChord(pendingChord, semitones, simplify, false, baseKey);
                if (!look.isEmpty()) used.add(look);
                pairs.add(new TokenPair(disp, look, " "));
            }

            blocks.add(new ScoreBlock(false, "", pairs));
        }

        return new ParsedScore(blocks, new ArrayList<>(used));
    }
}
