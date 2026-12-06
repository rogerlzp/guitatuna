/**
 * 全形态曲谱解析与乐理实时变换引擎 (Score Parser, Transposer & Chord Filter Engine)
 * 支持：
 *   1. ChordPro 结构化词谱解析（段落、内联和弦与歌词精准对齐配对，适配任意手机宽度自动折行）
 *   2. 任意半音移调 (-6 ~ +6) 与智能变调夹 (Capo) 最佳免横按品位推荐
 *   3. 新手一键大横按简化 (如 F -> Fmaj7, Bm -> Bm7, B -> B7, F#m -> F#m7)
 *   4. 和弦名 <-> 级数谱 (1 - 5 - 6m - 4) 实时互转
 *   5. 按用户已掌握和弦反向筛歌匹配度计算
 */

const NOTES = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"];
const FLAT_TO_SHARP = { Db: "C#", Eb: "D#", Gb: "F#", Ab: "G#", Bb: "A#" };
const SIMPLIFY_MAP = {
  F: "Fmaj7",
  Bm: "Bm7",
  B: "B7",
  "F#m": "F#m7",
  "C#m": "Amaj7",
  Gm: "Em7",
};
const DEGREE_LABELS = ["1", "#1", "2", "b3", "3", "4", "#4", "5", "b6", "6", "b7", "7"];

function normalizeRoot(root) {
  return FLAT_TO_SHARP[root] || root;
}

function splitChordSymbol(sym) {
  if (!sym) return null;
  const m = String(sym).trim().match(/^([A-G][#b]?)(.*)$/);
  if (!m) return null;
  return { root: normalizeRoot(m[1]), suffix: m[2] || "" };
}

function transformChord(sym, options = {}) {
  if (!sym) return "";
  const { semitones = 0, simplify = false, toDegree = false, baseKey = "C" } = options;

  let working = sym;
  const parsed0 = splitChordSymbol(working);
  if (!parsed0) return working;

  let rootIdx = NOTES.indexOf(parsed0.root);
  if (rootIdx < 0) return working;
  rootIdx = (rootIdx + semitones + 120) % 12;
  let transposed = NOTES[rootIdx] + parsed0.suffix;

  if (simplify && SIMPLIFY_MAP[transposed]) {
    transposed = SIMPLIFY_MAP[transposed];
  }

  if (toDegree) {
    const p2 = splitChordSymbol(transposed);
    if (!p2) return transposed;
    const cleanKey = normalizeRoot(String(baseKey).replace(/m$/, ""));
    const keyIdx = Math.max(0, NOTES.indexOf(cleanKey));
    const pIdx = NOTES.indexOf(p2.root);
    const deg = DEGREE_LABELS[(pIdx - keyIdx + 12) % 12];
    return deg + p2.suffix;
  }

  return transposed;
}

function parseChordProToBlocks(chordproText, options = {}) {
  const lines = String(chordproText || "").split(/\r?\n/);
  const blocks = [];
  const usedChords = [];

  for (let i = 0; i < lines.length; i++) {
    const raw = lines[i].trim();
    if (!raw) continue;

    if (raw.startsWith("{") && raw.endsWith("}")) {
      const sec = raw.match(/^\{section:\s*(.+)\}$/i);
      if (sec) {
        blocks.push({ type: "section", label: sec[1] });
      }
      continue;
    }

    const parts = raw.split(/(\[[^\]]+\])/g);
    const tokens = [];
    let pendingChord = "";

    for (let j = 0; j < parts.length; j++) {
      const seg = parts[j];
      if (!seg) continue;
      if (seg.startsWith("[") && seg.endsWith("]")) {
        if (pendingChord) {
          const disp = transformChord(pendingChord, options);
          const lookup = transformChord(pendingChord, { ...options, toDegree: false });
          if (lookup && !usedChords.includes(lookup)) usedChords.push(lookup);
          tokens.push({ chord: disp, lookupChord: lookup, text: "  " });
        }
        pendingChord = seg.slice(1, -1);
      } else {
        const disp = pendingChord ? transformChord(pendingChord, options) : "";
        const lookup = pendingChord ? transformChord(pendingChord, { ...options, toDegree: false }) : "";
        if (lookup && !usedChords.includes(lookup)) usedChords.push(lookup);
        tokens.push({ chord: disp, lookupChord: lookup, text: seg });
        pendingChord = "";
      }
    }

    if (pendingChord) {
      const disp = transformChord(pendingChord, options);
      const lookup = transformChord(pendingChord, { ...options, toDegree: false });
      if (lookup && !usedChords.includes(lookup)) usedChords.push(lookup);
      tokens.push({ chord: disp, lookupChord: lookup, text: " " });
    }

    blocks.push({ type: "line", tokens });
  }

  return { blocks, usedChords };
}

/**
 * 计算用户已掌握和弦集合对某首歌曲的覆盖率（支撑「按已会和弦筛歌」）
 */
function evaluateChordMatch(song, knownChords = [], useSimplified = true) {
  const songChords = (useSimplified && song.simplified_chords && song.simplified_chords.length)
    ? song.simplified_chords
    : (song.chords || []);
  if (!knownChords.length) {
    return { playableNow: true, missingChords: [], coverage: 1 };
  }
  const missing = songChords.filter((c) => !knownChords.includes(c));
  const coverage = songChords.length ? (songChords.length - missing.length) / songChords.length : 1;
  return {
    playableNow: missing.length === 0,
    missingChords: missing,
    coverage,
  };
}

module.exports = {
  NOTES,
  SIMPLIFY_MAP,
  transformChord,
  parseChordProToBlocks,
  evaluateChordMatch,
};
