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
    private static final Pattern CHORD_SPLIT_PATTERN = Pattern.compile("^([A-G][#b]?)(.*)$");
    private static final Pattern INLINE_TOKEN_PATTERN = Pattern.compile("(\\[[^\\]]+\\])");

    static {
        FLAT_ALIAS.put("Db", "C#");
        FLAT_ALIAS.put("Eb", "D#");
        FLAT_ALIAS.put("Gb", "F#");
        FLAT_ALIAS.put("Ab", "G#");
        FLAT_ALIAS.put("Bb", "A#");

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
        String trimmed = sym.trim();
        if (!STRICT_CHORD_TOKEN.matcher(trimmed).matches()) return sym;
        int slashIdx = trimmed.indexOf('/');
        String mainPart = slashIdx >= 0 ? trimmed.substring(0, slashIdx) : trimmed;
        String bassRaw = (slashIdx >= 0 && slashIdx < trimmed.length() - 1) ? trimmed.substring(slashIdx + 1) : "";

        Matcher m = CHORD_SPLIT_PATTERN.matcher(mainPart);
        if (!m.matches()) return sym;

        String root = normalizeRoot(m.group(1));
        String suffix = m.group(2) != null ? m.group(2) : "";
        int idx = NOTES.indexOf(root);
        if (idx < 0) return sym;

        idx = (idx + semitones + 120) % 12;
        String transposedRoot = NOTES.get(idx);

        String transposedBass = "";
        if (!bassRaw.isEmpty()) {
            int bIdx = NOTES.indexOf(normalizeRoot(bassRaw));
            transposedBass = bIdx >= 0 ? NOTES.get((bIdx + semitones + 120) % 12) : bassRaw;
        }

        // Chord-symbol simplification must never substitute a different harmony.
        // Easier voicings belong in a separate fingering/voicing model.

        if (toDegree) {
            String cleanKey = normalizeRoot((baseKey != null ? baseKey : "C").replaceAll("m$", ""));
            int kIdx = Math.max(0, NOTES.indexOf(cleanKey));
            String deg = DEGREE_LABELS[(idx - kIdx + 12) % 12];
            if (!transposedBass.isEmpty()) {
                int tbIdx = NOTES.indexOf(normalizeRoot(transposedBass));
                String bassDeg = tbIdx >= 0 ? DEGREE_LABELS[(tbIdx - kIdx + 12) % 12] : transposedBass;
                return deg + suffix + "/" + bassDeg;
            }
            return deg + suffix;
        }
        return transposedBass.isEmpty() ? (transposedRoot + suffix) : (transposedRoot + suffix + "/" + transposedBass);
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
                if (ln.toLowerCase(java.util.Locale.ROOT).startsWith("{section:")) {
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
                String chordToken = bracketed.substring(1, bracketed.length() - 1);
                if (STRICT_CHORD_TOKEN.matcher(chordToken).matches()) {
                    pendingChord = chordToken;
                } else {
                    pendingChord = "";
                    pairs.add(new TokenPair("", "", bracketed));
                }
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

    private static final Pattern STRICT_CHORD_TOKEN = Pattern.compile(
        "^[A-G][#b]?(?:m|maj|min|sus|add|dim|aug|\\d)*(?:/[A-G][#b]?)?$"
    );

    private static int visualWidth(String s) {
        int w = 0;
        for (int i = 0; i < s.length(); i++) {
            w += (s.charAt(i) > 127) ? 2 : 1;
        }
        return w;
    }

    private static boolean isChordOnlyLine(String line) {
        String clean = line.replace("|", " ").replace("-", " ").replace("—", " ").trim();
        if (clean.isEmpty() || clean.startsWith("{")) return false;
        String[] tokens = clean.split("\\s+");
        if (tokens.length == 0) return false;
        int hits = 0;
        for (String t : tokens) {
            if (STRICT_CHORD_TOKEN.matcher(t).matches()) hits++;
        }
        return hits >= 1 && ((double) hits / tokens.length) >= 0.65;
    }

    /**
     * 将网上复制的『上行和弦 + 下行歌词』双行纯文本谱按中英文视觉宽度精准合并为 ChordPro
     */
    public static String convertWebTextTabToChordPro(
        String rawText, String title, String artist, List<String> outChords, int[] outCapoAndBpm
    ) {
        String[] lines = (rawText != null ? rawText : "").replace("\r\n", "\n").split("\n");
        int capo = 0;
        int bpm = 78;
        boolean hasTempo = false;
        String key = "";
        List<String> body = new ArrayList<>();

        Pattern pCapo = Pattern.compile("(?:capo|变调夹)\\s*[:：=]?\\s*(\\d+)", Pattern.CASE_INSENSITIVE);
        Pattern pBpm = Pattern.compile("(?:bpm|tempo|速度)\\s*[:：=]?\\s*(\\d{2,3})", Pattern.CASE_INSENSITIVE);
        Pattern pKey = Pattern.compile("(?:^key|选调|调式)\\s*[:：=]?\\s*([A-G][#b]?m?)", Pattern.CASE_INSENSITIVE);

        for (String ln : lines) {
            String s = ln.trim();
            Matcher mc = pCapo.matcher(s);
            if (mc.find()) {
                capo = Integer.parseInt(mc.group(1));
                continue;
            }
            Matcher mb = pBpm.matcher(s);
            if (mb.find()) {
                bpm = Math.max(40, Math.min(220, Integer.parseInt(mb.group(1))));
                hasTempo = true;
                continue;
            }
            Matcher mk = pKey.matcher(s);
            if (mk.find()) {
                key = mk.group(1);
                continue;
            }
            body.add(ln);
        }

        Set<String> used = new LinkedHashSet<>();
        List<String> cpro = new ArrayList<>();
        int idx = 0;
        while (idx < body.size()) {
            String cur = body.get(idx);
            String st = cur.trim();
            if (st.isEmpty()) {
                idx++;
                continue;
            }
            if (st.contains("[") && st.contains("]")) {
                cpro.add(st);
                Matcher mInline = Pattern.compile("\\[([^\\]]+)\\]").matcher(st);
                while (mInline.find()) {
                    String token = mInline.group(1);
                    if (STRICT_CHORD_TOKEN.matcher(token).matches()) used.add(token);
                }
                idx++;
                continue;
            }
            if (isChordOnlyLine(cur)) {
                List<int[]> cols = new ArrayList<>();
                List<String> syms = new ArrayList<>();
                int col = 0;
                int p = 0;
                while (p < cur.length()) {
                    char ch = cur.charAt(p);
                    if (ch == ' ' || ch == '\t' || ch == '|' || ch == '-') {
                        col += (ch == '\t') ? 2 : 1;
                        p++;
                        continue;
                    }
                    int q = p;
                    while (q < cur.length() && cur.charAt(q) != ' ' && cur.charAt(q) != '\t' && cur.charAt(q) != '|') q++;
                    String tok = cur.substring(p, q);
                    if (STRICT_CHORD_TOKEN.matcher(tok).matches()) {
                        cols.add(new int[]{col});
                        syms.add(tok);
                        used.add(tok);
                    }
                    col += visualWidth(tok);
                    p = q;
                }

                if (idx + 1 < body.size() && !body.get(idx + 1).trim().isEmpty() && !isChordOnlyLine(body.get(idx + 1))) {
                    String lyr = body.get(idx + 1).stripTrailing();
                    StringBuilder sb = new StringBuilder();
                    int curCol = 0;
                    int cPtr = 0;
                    for (int k = 0; k < lyr.length(); k++) {
                        while (cPtr < syms.size() && cols.get(cPtr)[0] <= curCol) {
                            sb.append("[").append(syms.get(cPtr)).append("]");
                            cPtr++;
                        }
                        char c = lyr.charAt(k);
                        sb.append(c);
                        curCol += (c > 127) ? 2 : 1;
                    }
                    while (cPtr < syms.size()) {
                        sb.append(" [").append(syms.get(cPtr++)).append("]");
                    }
                    cpro.add(sb.toString());
                    idx += 2;
                    continue;
                } else {
                    StringBuilder sb = new StringBuilder("| ");
                    for (String sym : syms) sb.append("[").append(sym).append("] - ");
                    sb.append("|");
                    cpro.add(sb.toString());
                    idx++;
                    continue;
                }
            }
            cpro.add(st);
            idx++;
        }

        // Never invent harmony or infer a key from the first chord.
        outChords.clear();
        outChords.addAll(used);
        if (outCapoAndBpm != null && outCapoAndBpm.length >= 2) {
            outCapoAndBpm[0] = capo;
            outCapoAndBpm[1] = bpm;
        }
        StringBuilder header = new StringBuilder();
        header.append("{title: ").append(title).append("}\n");
        header.append("{artist: ").append(artist).append("}\n");
        if (!key.isEmpty()) header.append("{key: ").append(key).append("}\n");
        header.append("{capo: ").append(capo).append("}\n");
        if (hasTempo) header.append("{tempo: ").append(bpm).append("}\n");
        header.append("{section: 导入词谱}\n");
        return header + String.join("\n", cpro);
    }
}
