#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
万能外部曲谱智能解析导入引擎 (Universal Web Text Tab & MusicXML Importer)
支持：
  1. 互联网最常见的「上行和弦 + 下行歌词」纯文本谱（吉他社 / Ultimate Guitar / 贴吧 / 小红书复制粘贴）：
     采用 CJK 中文双倍字符显示宽度校准算法，将空格定位的上方和弦精准嵌入下方对应汉字/英文音节位置！
  2. 标准 ChordPro (.cho) 文本直接解析增强
  3. 标准数字乐谱 MusicXML (.xml / .mxl 压缩包，如 PDMX 25万公版乐谱库与 MuseScore 导出文件) 解析提取和弦、歌词与旋律弦品！
"""

from fractions import Fraction
import hashlib
import io
import re
import xml.etree.ElementTree as ET
import zipfile
from typing import Any, Dict, List, Optional, Tuple

CHORD_TOKEN_RE = re.compile(
    r"^[A-G][#b]?(?:m|maj|min|sus|add|dim|aug|\d)*(?:/[A-G][#b]?)?$"
)
GUITAR_STD_MIDIS = [40, 45, 50, 55, 59, 64]
STEP_TO_SEMI = {"C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11}


def display_width(text: str) -> int:
    """计算字符串在等宽制谱字体下的视觉列宽（中文字符占 2 列，ASCII 占 1 列）"""
    w = 0
    for ch in text:
        w += 2 if ord(ch) > 127 else 1
    return w


def is_chord_line(line: str) -> bool:
    """判断一行文本是否为纯和弦标记行（如 'Em7   Cadd9   G    D'）"""
    cleaned = line.replace("|", " ").replace("-", " ").replace("—", " ").strip()
    if not cleaned or cleaned.startswith("{"):
        return False
    tokens = cleaned.split()
    if not tokens:
        return False
    chord_hits = sum(1 for t in tokens if CHORD_TOKEN_RE.match(t))
    return chord_hits >= 1 and (chord_hits / len(tokens)) >= 0.65


def extract_chord_positions(chord_line: str) -> List[Tuple[int, str]]:
    """提取和弦行中每个和弦所在的视觉列偏移 (visual_col, chord_symbol)"""
    positions: List[Tuple[int, str]] = []
    col = 0
    i = 0
    n = len(chord_line)
    while i < n:
        ch = chord_line[i]
        if ch in (" ", "\t", "|", "-"):
            col += 2 if ch == "\t" else 1
            i += 1
            continue
        j = i
        while j < n and chord_line[j] not in (" ", "\t", "|"):
            j += 1
        token = chord_line[i:j]
        if CHORD_TOKEN_RE.match(token):
            positions.append((col, token))
        col += display_width(token)
        i = j
    return positions


def merge_chord_and_lyric_line(chord_line: str, lyric_line: str) -> str:
    """按中英文视觉列宽，将上行和弦精准插入下行歌词的对应字符前，输出标准 ChordPro 行"""
    chords = extract_chord_positions(chord_line)
    if not chords:
        return lyric_line

    out = []
    cur_col = 0
    c_idx = 0

    for char in lyric_line:
        while c_idx < len(chords) and chords[c_idx][0] <= cur_col:
            out.append(f"[{chords[c_idx][1]}]")
            c_idx += 1
        out.append(char)
        cur_col += 2 if ord(char) > 127 else 1

    while c_idx < len(chords):
        out.append(f" [{chords[c_idx][1]}]")
        c_idx += 1

    return "".join(out)


def parse_web_text_tab(
    raw_text: str,
    fallback_title: str = "外部粘贴导入曲谱",
    fallback_artist: str = "自定义导入",
) -> dict:
    """将任意双行网谱（吉他社 / Ultimate Guitar 风格）或 ChordPro 文本智能转换为完整结构化曲谱"""
    if not isinstance(raw_text, str) or not raw_text.strip():
        raise ValueError("曲谱文本为空")
    if len(raw_text) > 200_000:
        raise ValueError("曲谱文本超过 200000 字符限制")
    lines = raw_text.replace("\r\n", "\n").split("\n")

    title = fallback_title
    artist = fallback_artist
    capo = 0
    bpm = 80
    has_tempo = False
    time_signature = "4/4"
    beats_per_bar = 4
    has_time_signature = False
    key_sig = ""
    warnings: List[str] = []

    # 扫描头部常见元信息（如 Capo: 2, 选调: G, BPM=76）
    body_lines: List[str] = []
    for ln in lines:
        s = ln.strip()
        m_capo = re.search(r"(?:capo|变调夹)\s*[:：=]?\s*(\d+)", s, re.I)
        if m_capo:
            capo = int(m_capo.group(1))
            continue
        m_bpm = re.search(r"(?:bpm|tempo|速度)\s*[:：=]?\s*(\d{2,3})", s, re.I)
        if m_bpm:
            bpm = max(40, min(220, int(m_bpm.group(1))))
            has_tempo = True
            continue
        m_time = re.search(r"(?:time|拍号|节拍)\s*[:：=]?\s*(\d{1,2})\s*/\s*(\d{1,2})", s, re.I)
        if m_time:
            numerator, denominator = int(m_time.group(1)), int(m_time.group(2))
            if 1 <= numerator <= 32 and denominator in (1, 2, 4, 8, 16, 32):
                time_signature = f"{numerator}/{denominator}"
                beats_per_bar = numerator
                has_time_signature = True
            else:
                warnings.append("unsupported_time_signature_metadata")
            continue
        m_key = re.search(r"(?:^key|选调|调式)\s*[:：=]?\s*([A-G][#b]?m?)", s, re.I)
        if m_key:
            key_sig = m_key.group(1)
            continue
        body_lines.append(ln)

    cpro_body: List[str] = []
    used_chords: List[str] = []
    i = 0
    while i < len(body_lines):
        cur = body_lines[i]
        cur_strip = cur.strip()
        if not cur_strip:
            i += 1
            continue

        # 段落标题识别 (如 [Chorus], [主歌], Verse 1:)
        if re.match(r"^\[?(?:intro|verse|chorus|bridge|outro|前奏|主歌|副歌|间奏|尾奏)[^\]]*\]?:?$", cur_strip, re.I):
            sec_label = cur_strip.strip("[]:： ")
            cpro_body.append(f"{{section: {sec_label}}}")
            i += 1
            continue

        # Keep source text, but only accept complete chord tokens.
        if "[" in cur_strip and "]" in cur_strip and re.search(r"\[[^\]]+\]", cur_strip):
            cpro_body.append(cur_strip)
            for token in re.findall(r"\[([^\]]+)\]", cur_strip):
                if CHORD_TOKEN_RE.fullmatch(token):
                    if token not in used_chords:
                        used_chords.append(token)
                else:
                    warnings.append(f"unsupported_inline_token:{token}")
            i += 1
            continue

        # 双行和弦+歌词智能合并！
        if is_chord_line(cur):
            ch_tokens = [c for _, c in extract_chord_positions(cur)]
            for c in ch_tokens:
                if c not in used_chords:
                    used_chords.append(c)

            if i + 1 < len(body_lines) and body_lines[i + 1].strip() and not is_chord_line(body_lines[i + 1]):
                merged = merge_chord_and_lyric_line(cur, body_lines[i + 1].rstrip())
                cpro_body.append(merged)
                i += 2
                continue
            else:
                # 纯前奏/间奏和弦行
                cpro_body.append("| " + " ".join(f"[{c}] -" for c in ch_tokens) + " |")
                i += 1
                continue

        cpro_body.append(cur_strip)
        i += 1

    if not key_sig:
        warnings.append("key_signature_not_supplied_not_inferred_from_first_chord")
    if not used_chords:
        warnings.append("no_recognized_chords_no_harmony_was_invented")
    if not has_tempo:
        warnings.append("tempo_defaulted_to_80_not_source_metadata")
    if not has_time_signature:
        warnings.append("time_signature_assumed_4_4_not_source_metadata")

    header = [
        f"{{title: {title}}}",
        f"{{artist: {artist}}}",
        *([f"{{key: {key_sig}}}"] if key_sig else []),
        f"{{capo: {capo}}}",
        *([f"{{tempo: {bpm}}}"] if has_tempo else []),
        *([f"{{time: {time_signature}}}"] if has_time_signature else []),
        "",
    ]
    full_chordpro = "\n".join(header + cpro_body)

    # A chord chart contains no source guitar fingering. Do not synthesize tab notes.
    return {
        "title": title,
        "artist": artist,
        "arranged_key": key_sig or None,
        "capo": capo,
        "bpm": bpm,
        "tempo_source": "source_text" if has_tempo else "assumed_default",
        "time_signature": time_signature,
        "time_signature_source": "source_text" if has_time_signature else "assumed_default",
        "beats_per_bar": beats_per_bar,
        "chords": used_chords,
        "chordpro": full_chordpro,
        "tab_measures": [],
        "arrangement_source": "none",
        "parse_status": "PARSED_UNVERIFIED" if used_chords and not any(w.startswith("unsupported_inline_token:") for w in warnings) else "NEEDS_REVIEW",
        "review_required": bool(warnings),
        "warnings": sorted(set(warnings)),
    }


def midi_to_best_guitar_tab(midi_val: int) -> Optional[Dict[str, int]]:
    best = None
    min_cost = 999
    for idx, open_m in enumerate(GUITAR_STD_MIDIS):
        s_num = 6 - idx
        fret = midi_val - open_m
        if 0 <= fret <= 15:
            cost = fret
            if cost < min_cost:
                min_cost = cost
                best = {"string": s_num, "fret": fret}
    return best


def assign_polyphonic_guitar_tab(
    atoms: List[Dict[str, Any]],
    tuning_midis: List[int],
) -> Tuple[List[Dict[str, Any]], List[int]]:
    """Assign non-colliding guitar (string, fret) pairs for simultaneous notes at one onset.

    Explicit <technical><string>/<fret> notes keep their exact string/fret.
    Remaining pitched notes are assigned distinct strings in frets 0..15 minimizing span.
    Returns (assigned_notes, unplayable_midis).
    """
    n_strings = len(tuning_midis)
    used_strings = set()
    assigned: List[Optional[Dict[str, Any]]] = [None] * len(atoms)
    explicit_frets: List[int] = []
    unassigned_indices: List[int] = []

    for idx, atom in enumerate(atoms):
        exp_str = atom.get("explicit_string")
        exp_fret = atom.get("explicit_fret")
        if exp_str is not None and exp_fret is not None and 1 <= exp_str <= n_strings and 0 <= exp_fret <= 24:
            used_strings.add(exp_str)
            explicit_frets.append(exp_fret)
            note_obj: Dict[str, Any] = {
                "string": exp_str,
                "fret": exp_fret,
                "midi": atom["midi"],
                "voice": atom["voice"],
                "source": "musicxml_technical",
            }
            if atom.get("is_grace"):
                note_obj["tech"] = "grace"
            assigned[idx] = note_obj
        else:
            unassigned_indices.append(idx)

    candidates_per_idx: List[Tuple[int, List[Tuple[int, int]]]] = []
    unplayable_midis: List[int] = []
    for idx in unassigned_indices:
        midi_val = atoms[idx].get("midi")
        if midi_val is None:
            continue
        cands: List[Tuple[int, int]] = []
        for s_idx, open_m in enumerate(tuning_midis):
            s_num = n_strings - s_idx
            if s_num in used_strings:
                continue
            fret = midi_val - open_m
            if 0 <= fret <= 15:
                cands.append((s_num, fret))
        if not cands:
            unplayable_midis.append(midi_val)
        else:
            candidates_per_idx.append((idx, cands))

    candidates_per_idx.sort(key=lambda item: len(item[1]))
    best_cost: Optional[Tuple[int, int]] = None
    best_choice: Dict[int, Tuple[int, int]] = {}

    def _search(pos: int, taken: set, cur: Dict[int, Tuple[int, int]], frets: List[int]) -> None:
        nonlocal best_cost, best_choice
        if pos == len(candidates_per_idx):
            all_frets = explicit_frets + frets
            non_zero = [f for f in all_frets if f > 0]
            span = (max(non_zero) - min(non_zero)) if len(non_zero) >= 2 else 0
            cost = (span, sum(all_frets))
            if best_cost is None or cost < best_cost:
                best_cost = cost
                best_choice = dict(cur)
            return
        atom_idx, cands = candidates_per_idx[pos]
        for s_num, fret in sorted(cands, key=lambda sf: (sf[1], sf[0])):
            if s_num in taken:
                continue
            taken.add(s_num)
            cur[atom_idx] = (s_num, fret)
            frets.append(fret)
            _search(pos + 1, taken, cur, frets)
            frets.pop()
            cur.pop(atom_idx, None)
            taken.remove(s_num)

    if len(candidates_per_idx) <= 6:
        _search(0, set(used_strings), {}, [])
    if not best_choice and candidates_per_idx:
        taken = set(used_strings)
        for atom_idx, cands in candidates_per_idx:
            avail = [c for c in sorted(cands, key=lambda sf: sf[1]) if c[0] not in taken]
            if avail:
                best_choice[atom_idx] = avail[0]
                taken.add(avail[0][0])
            else:
                midi_val = atoms[atom_idx].get("midi")
                if midi_val is not None:
                    unplayable_midis.append(midi_val)

    for atom_idx, (s_num, fret) in best_choice.items():
        atom = atoms[atom_idx]
        note_obj = {
            "string": s_num,
            "fret": fret,
            "midi": atom["midi"],
            "voice": atom["voice"],
            "source": "musicxml_pitch_solver",
        }
        if atom.get("is_grace"):
            note_obj["tech"] = "grace"
        assigned[atom_idx] = note_obj

    final_notes = [n for n in assigned if n is not None]
    return final_notes, unplayable_midis


def _normalize_timewise_to_partwise(root: ET.Element) -> ET.Element:
    """Convert a MusicXML <score-timewise> tree into an equivalent <score-partwise> tree."""
    pw = ET.Element("score-partwise", root.attrib)
    part_measures: Dict[str, List[ET.Element]] = {}
    part_order: List[str] = []

    for child in root:
        tag = child.tag.rsplit("}", 1)[-1]
        if tag != "measure":
            pw.append(child)
            continue
        m_attrib = dict(child.attrib)
        for p_el in child.findall("part"):
            pid = p_el.attrib.get("id", "P1")
            if pid not in part_measures:
                part_measures[pid] = []
                part_order.append(pid)
            new_m = ET.Element("measure", m_attrib)
            for m_child in list(p_el):
                new_m.append(m_child)
            part_measures[pid].append(new_m)

    for pid in part_order:
        part_el = ET.SubElement(pw, "part", {"id": pid})
        for m_el in part_measures[pid]:
            part_el.append(m_el)
    return pw


def _pick_primary_part(root: ET.Element) -> Tuple[Optional[ET.Element], List[ET.Element]]:
    """Choose the primary guitar/tab part if multiple parts exist."""
    parts = root.findall("part")
    if not parts:
        return None, []
    part_names: Dict[str, str] = {}
    for sp in root.findall(".//part-list/score-part"):
        pid = sp.attrib.get("id", "")
        pname = (sp.findtext("part-name") or "").strip().lower()
        part_names[pid] = pname

    best_part = parts[0]
    best_score = -1
    for p in parts:
        pid = p.attrib.get("id", "")
        pname = part_names.get(pid, "")
        has_tech = p.find(".//technical/fret") is not None
        score = (10 if has_tech else 0) + (5 if ("guitar" in pname or "tab" in pname or "吉他" in pname) else 0)
        if score > best_score:
            best_score = score
            best_part = p
    return best_part, parts


def _parse_harmony_element(harm: ET.Element, bar_num: int, warnings: List[str]) -> Optional[str]:
    r_step = harm.findtext("root/root-step")
    r_alter_txt = harm.findtext("root/root-alter") or "0"
    try:
        r_alter = int(r_alter_txt)
    except ValueError:
        r_alter = 99
    if r_step not in STEP_TO_SEMI or r_alter not in (-1, 0, 1):
        warnings.append(f"unsupported_harmony_root_or_accidental_in_measure:{bar_num}")
        return None

    acc = "#" if r_alter == 1 else ("b" if r_alter == -1 else "")
    kind_val = (harm.findtext("kind") or "major").strip().lower()
    kind_map = {
        "major": "",
        "minor": "m",
        "dominant": "7",
        "major-seventh": "maj7",
        "minor-seventh": "m7",
        "diminished": "dim",
        "diminished-seventh": "dim7",
        "half-diminished": "m7b5",
        "augmented": "aug",
        "augmented-seventh": "aug7",
        "suspended-fourth": "sus4",
        "suspended-second": "sus2",
        "major-sixth": "6",
        "minor-sixth": "m6",
        "dominant-ninth": "9",
        "major-ninth": "maj9",
        "minor-ninth": "m9",
        "dominant-11th": "11",
        "dominant-13th": "13",
        "power": "5",
    }
    if kind_val not in kind_map:
        warnings.append(f"unsupported_harmony_kind_in_measure:{bar_num}:{kind_val}")
        return None

    sym = f"{r_step}{acc}{kind_map[kind_val]}"
    b_step = harm.findtext("bass/bass-step")
    if b_step:
        if b_step not in STEP_TO_SEMI:
            warnings.append(f"unsupported_harmony_bass_in_measure:{bar_num}")
        else:
            b_alter_txt = harm.findtext("bass/bass-alter") or "0"
            try:
                b_alter = int(b_alter_txt)
            except ValueError:
                b_alter = 0
            b_acc = "#" if b_alter == 1 else ("b" if b_alter == -1 else "")
            sym = f"{sym}/{b_step}{b_acc}"
    return sym


def _frac_str(val: Fraction) -> str:
    return str(val.numerator) if val.denominator == 1 else f"{val.numerator}/{val.denominator}"


def parse_musicxml_bytes(raw_bytes: bytes, filename: str = "score.xml") -> dict:
    """解析标准 MusicXML (.xml / .mxl) v3.0 完整时间轴、多声部、和弦同时发声、连音与 timewise 乐谱"""
    if not raw_bytes:
        raise ValueError("MusicXML 文件为空")
    if len(raw_bytes) > 20 * 1024 * 1024:
        raise ValueError("MusicXML 文件超过 20 MiB 限制")
    xml_data = raw_bytes
    if filename.lower().endswith(".mxl") or raw_bytes[:2] == b"PK":
        with zipfile.ZipFile(io.BytesIO(raw_bytes), "r") as zf:
            xml_entries = [
                info for info in zf.infolist()
                if info.filename.lower().endswith(".xml")
                and not info.filename.startswith("META-INF")
            ]
            if not xml_entries:
                raise ValueError("压缩 MXL 包内未找到有效 MusicXML 文件")
            xml_entry = xml_entries[0]
            if xml_entry.file_size > 20 * 1024 * 1024:
                raise ValueError("MXL 内部 MusicXML 超过 20 MiB 解压限制")
            if xml_entry.file_size > 0 and xml_entry.compress_size == 0:
                raise ValueError("MXL 压缩条目大小异常")
            if xml_entry.compress_size > 0 and xml_entry.file_size / xml_entry.compress_size > 200:
                raise ValueError("MXL 压缩比异常，拒绝高膨胀率压缩包")
            xml_data = zf.read(xml_entry)

    xml_str = xml_data.decode("utf-8-sig", errors="strict")
    if re.search(r"<!\s*(ENTITY|ELEMENT|ATTLIST|NOTATION)", xml_str, re.I) or re.search(
        r"<!\s*DOCTYPE\b[^>]*\[", xml_str, re.I
    ):
        raise ValueError("MusicXML 不允许 DTD 或自定义实体")
    xml_str = re.sub(
        r"<!\s*DOCTYPE\s+score-(?:partwise|timewise)\b[^>]*>", "", xml_str, count=1, flags=re.I | re.S
    )
    if re.search(r"<!\s*DOCTYPE\b", xml_str, re.I):
        raise ValueError("MusicXML 不允许未知 DTD 声明")
    xml_str = re.sub(r'\sxmlns="[^"]+"', "", xml_str, count=1)
    root = ET.fromstring(xml_str)
    root_kind = root.tag.rsplit("}", 1)[-1]
    if root_kind == "score-timewise":
        source_format = "musicxml-timewise"
        root = _normalize_timewise_to_partwise(root)
    elif root_kind == "score-partwise":
        source_format = "musicxml-partwise"
    else:
        raise ValueError("XML 根节点不是受支持的 MusicXML score")

    title = (
        root.findtext(".//work/work-title")
        or root.findtext(".//movement-title")
        or Path_stem(filename)
    ).strip()
    artist = (
        root.findtext(".//identification/creator[@type='composer']")
        or root.findtext(".//identification/creator")
        or "MusicXML 导入乐谱"
    ).strip()

    bpm = 84
    sound_el = root.find(".//sound[@tempo]")
    tempo_source = "source_musicxml"
    if sound_el is not None:
        try:
            bpm = max(20, min(320, int(round(float(sound_el.attrib["tempo"])))))
        except (ValueError, OverflowError):
            tempo_source = "assumed_default"
    else:
        tempo_source = "assumed_default"

    beats_el = root.findtext(".//attributes/time/beats")
    beat_type_el = root.findtext(".//attributes/time/beat-type")
    if not beats_el or not beat_type_el or not beats_el.isdigit() or not beat_type_el.isdigit():
        raise ValueError("MusicXML 缺少有效拍号；拒绝默认补成 4/4")
    beats_per_bar = int(beats_el)
    beat_type = int(beat_type_el)
    if not (1 <= beats_per_bar <= 32 and beat_type in (1, 2, 4, 8, 16, 32)):
        raise ValueError("MusicXML 拍号超出支持范围")
    time_sig = f"{beats_el}/{beat_type_el}"

    fifths_map = {
        -7: "Cb", -6: "Gb", -5: "Db", -4: "Ab", -3: "Eb", -2: "Bb", -1: "F",
        0: "C", 1: "G", 2: "D", 3: "A", 4: "E", 5: "B", 6: "F#", 7: "C#"
    }
    fifths_txt = root.findtext(".//attributes/key/fifths")
    key_sig = fifths_map.get(int(fifths_txt), "") if fifths_txt and fifths_txt.lstrip("-").isdigit() else ""

    warnings: List[str] = []
    if not key_sig:
        warnings.append("key_signature_missing_or_unsupported")
    if tempo_source == "assumed_default":
        warnings.append("tempo_defaulted_to_84_not_source_metadata")

    primary_part, all_parts = _pick_primary_part(root)
    measures_el = primary_part.findall("measure") if primary_part is not None else []
    if not measures_el:
        raise ValueError("MusicXML 中没有可解析的 part/measure")
    if len(all_parts) > 1:
        warnings.append(f"multi_part_score_selected_primary_part_of_{len(all_parts)}")
    if len(measures_el) > 512:
        warnings.append("truncated_at_512_measures_review_required")

    used_chords: List[str] = []
    tab_measures: List[Dict[str, Any]] = []
    cpro_lines = [
        f"{{title: {title}}}",
        f"{{artist: {artist}}}",
        *([f"{{key: {key_sig}}}"] if key_sig else []),
        "{capo: 0}",
        f"{{tempo: {bpm}}}",
        f"{{time: {time_sig}}}",
        "",
        "{section: MusicXML 解析乐段}",
    ]

    divisions = 1
    cur_beats = beats_per_bar
    cur_beat_type = beat_type
    chromatic_transpose = 0
    tuning_midis = list(GUITAR_STD_MIDIS)

    active_ties: Dict[Tuple[str, str, int], Dict[str, Any]] = {}
    voices_seen = set()
    has_backup_or_forward = False
    has_polyphony = False
    has_tuplets = False
    has_ties = False
    rest_count = 0
    total_notes = 0

    for m_idx, m_el in enumerate(measures_el[:512]):
        bar_num = m_idx + 1
        cursor = Fraction(0)
        last_note_onset = Fraction(0)
        measure_harmonies: List[Tuple[Fraction, str]] = []
        raw_atoms: List[Dict[str, Any]] = []
        bar_lyrics: List[str] = []

        for child in m_el:
            tag = child.tag.rsplit("}", 1)[-1]
            if tag == "attributes":
                div_txt = child.findtext("divisions")
                if div_txt and div_txt.strip().isdigit() and int(div_txt.strip()) > 0:
                    divisions = int(div_txt.strip())
                t_b = child.findtext("time/beats")
                t_bt = child.findtext("time/beat-type")
                if t_b and t_bt and t_b.isdigit() and t_bt.isdigit():
                    nb, nbt = int(t_b), int(t_bt)
                    if 1 <= nb <= 32 and nbt in (1, 2, 4, 8, 16, 32):
                        if (nb, nbt) != (cur_beats, cur_beat_type) and m_idx > 0:
                            warnings.append(f"time_signature_change_in_measure:{bar_num}:{nb}/{nbt}")
                        cur_beats, cur_beat_type = nb, nbt
                ch_tr = child.findtext("transpose/chromatic")
                if ch_tr and ch_tr.strip().lstrip("-").isdigit():
                    chromatic_transpose = int(ch_tr.strip())
                staff_tunings = child.findall("staff-details/staff-tuning")
                if len(staff_tunings) == 6:
                    parsed_tuning = []
                    for st in sorted(staff_tunings, key=lambda x: int(x.attrib.get("line", "0") or 0)):
                        t_step = st.findtext("tuning-step")
                        t_oct = st.findtext("tuning-octave")
                        t_alt = int(st.findtext("tuning-alter") or "0")
                        if t_step in STEP_TO_SEMI and t_oct and t_oct.lstrip("-").isdigit():
                            parsed_tuning.append((int(t_oct) + 1) * 12 + STEP_TO_SEMI[t_step] + t_alt)
                    if len(parsed_tuning) == 6:
                        tuning_midis = parsed_tuning

            elif tag == "sound" and "tempo" in child.attrib and m_idx == 0:
                try:
                    bpm = max(20, min(320, int(round(float(child.attrib["tempo"])))))
                    tempo_source = "source_musicxml"
                except (ValueError, OverflowError):
                    pass

            elif tag == "backup":
                has_backup_or_forward = True
                dur_txt = child.findtext("duration") or "0"
                if dur_txt.strip().isdigit():
                    delta = Fraction(int(dur_txt.strip()), divisions) * Fraction(cur_beat_type, 4)
                    cursor = max(Fraction(0), cursor - delta)
                    last_note_onset = cursor

            elif tag == "forward":
                has_backup_or_forward = True
                dur_txt = child.findtext("duration") or "0"
                if dur_txt.strip().isdigit():
                    delta = Fraction(int(dur_txt.strip()), divisions) * Fraction(cur_beat_type, 4)
                    cursor += delta
                    last_note_onset = cursor

            elif tag == "harmony":
                ch_sym = _parse_harmony_element(child, bar_num, warnings)
                if ch_sym:
                    measure_harmonies.append((cursor, ch_sym))
                    if ch_sym not in used_chords:
                        used_chords.append(ch_sym)

            elif tag == "note":
                is_grace = child.find("grace") is not None
                is_rest = child.find("rest") is not None
                is_chord = child.find("chord") is not None
                voice = (child.findtext("voice") or "1").strip()
                staff = (child.findtext("staff") or "1").strip()
                voices_seen.add(voice)

                dur_txt = child.findtext("duration") or "0"
                dur_raw = int(dur_txt.strip()) if dur_txt.strip().isdigit() else 0
                dur_beats = Fraction(0) if is_grace else Fraction(dur_raw, divisions) * Fraction(cur_beat_type, 4)

                if is_rest:
                    rest_count += 1
                    if not is_chord:
                        cursor += dur_beats
                        last_note_onset = cursor
                    continue

                if is_chord:
                    onset = last_note_onset
                else:
                    onset = cursor
                    if not is_grace:
                        last_note_onset = onset
                        cursor += dur_beats

                lyr = child.findtext("lyric/text")
                if lyr:
                    bar_lyrics.append(lyr)

                tm_el = child.find("time-modification")
                tuplet_str = None
                if tm_el is not None:
                    act_n = tm_el.findtext("actual-notes")
                    norm_n = tm_el.findtext("normal-notes")
                    if act_n and norm_n:
                        tuplet_str = f"{act_n}:{norm_n}"
                        has_tuplets = True

                tie_types = {t.attrib.get("type", "").lower() for t in child.findall("tie")}
                tie_start = "start" in tie_types
                tie_stop = "stop" in tie_types
                if tie_start or tie_stop:
                    has_ties = True

                str_txt = child.findtext(".//technical/string")
                fret_txt = child.findtext(".//technical/fret")
                exp_str = int(str_txt) if str_txt and str_txt.strip().isdigit() else None
                exp_fret = int(fret_txt) if fret_txt and fret_txt.strip().isdigit() else None

                step = child.findtext("pitch/step")
                octv = child.findtext("pitch/octave")
                alter_txt = child.findtext("pitch/alter") or "0"
                alter = int(alter_txt) if alter_txt.lstrip("-").isdigit() else 0
                midi_val: Optional[int] = None
                if step in STEP_TO_SEMI and octv and octv.lstrip("-").isdigit():
                    midi_val = (int(octv) + 1) * 12 + STEP_TO_SEMI[step] + alter + chromatic_transpose
                elif exp_str is not None and exp_fret is not None and 1 <= exp_str <= len(tuning_midis):
                    midi_val = tuning_midis[len(tuning_midis) - exp_str] + exp_fret

                if midi_val is None:
                    continue

                raw_atoms.append({
                    "onset": onset,
                    "dur_beats": dur_beats,
                    "voice": voice,
                    "staff": staff,
                    "midi": midi_val,
                    "explicit_string": exp_str,
                    "explicit_fret": exp_fret,
                    "is_grace": is_grace,
                    "tie_start": tie_start,
                    "tie_stop": tie_stop,
                    "tuplet": tuplet_str,
                    "lyric": lyr or "",
                })

        staves_with_tech = {a["staff"] for a in raw_atoms if a["explicit_string"] is not None}
        if staves_with_tech and len({a["staff"] for a in raw_atoms}) > 1:
            raw_atoms = [a for a in raw_atoms if a["staff"] in staves_with_tech]

        non_tied_atoms: List[Dict[str, Any]] = []
        for atom in raw_atoms:
            tie_key = (atom["voice"], atom["staff"], atom["midi"])
            if atom["tie_stop"] and tie_key in active_ties:
                origin_ev = active_ties[tie_key]
                origin_dur = Fraction(origin_ev["dur_frac"]) + atom["dur_beats"]
                origin_ev["dur"] = round(float(origin_dur), 4)
                origin_ev["dur_frac"] = _frac_str(origin_dur)
                if not atom["tie_start"]:
                    active_ties.pop(tie_key, None)
                continue
            non_tied_atoms.append(atom)

        grouped: Dict[Tuple[Fraction, str], List[Dict[str, Any]]] = {}
        for atom in non_tied_atoms:
            grouped.setdefault((atom["onset"], atom["voice"]), []).append(atom)

        harmony_by_onset: Dict[Fraction, str] = {}
        for h_onset, h_sym in measure_harmonies:
            harmony_by_onset.setdefault(h_onset, h_sym)
        assigned_harmonies = set()

        measure_events: List[Dict[str, Any]] = []
        for (onset, voice) in sorted(grouped.keys(), key=lambda k: (k[0], k[1])):
            atoms_at_slot = grouped[(onset, voice)]
            if len(atoms_at_slot) > 1:
                has_polyphony = True
            notes_out, unplayable = assign_polyphonic_guitar_tab(atoms_at_slot, tuning_midis)
            if unplayable:
                warnings.append(f"pitch_outside_guitar_15_fret_range_measure:{bar_num}")
            if not notes_out:
                continue

            total_notes += len(notes_out)
            non_grace_durs = [a["dur_beats"] for a in atoms_at_slot if not a["is_grace"]]
            ev_dur = max(non_grace_durs) if non_grace_durs else Fraction(0)
            ev_lyric = " ".join(a["lyric"] for a in atoms_at_slot if a["lyric"]).strip()
            tuplets = [a["tuplet"] for a in atoms_at_slot if a.get("tuplet")]

            matched_chord = None
            if onset in harmony_by_onset and onset not in assigned_harmonies:
                matched_chord = harmony_by_onset[onset]
                assigned_harmonies.add(onset)

            ev_dict: Dict[str, Any] = {
                "bar": bar_num,
                "beat": round(float(Fraction(1) + onset), 4),
                "beat_frac": _frac_str(Fraction(1) + onset),
                "dur": round(float(ev_dur), 4),
                "dur_frac": _frac_str(ev_dur),
                "voice": voice,
                "notes": notes_out,
                "chord": matched_chord,
                "lyric": ev_lyric,
            }
            if tuplets:
                ev_dict["tuplet"] = tuplets[0]

            for atom in atoms_at_slot:
                if atom["tie_start"]:
                    active_ties[(atom["voice"], atom["staff"], atom["midi"])] = ev_dict

            measure_events.append(ev_dict)

        if measure_events:
            tab_measures.append({
                "bar": bar_num,
                "beats_per_bar": cur_beats,
                "beat_type": cur_beat_type,
                "events": measure_events,
            })
        elif rest_count == 0 and not measure_harmonies:
            warnings.append(f"measure_has_no_mapped_guitar_notes:{bar_num}")

        if measure_harmonies:
            tags = " ".join(f"[{ch}]" for _, ch in measure_harmonies)
            if bar_lyrics:
                cpro_lines.append(f"{tags} {''.join(bar_lyrics)}")
            else:
                cpro_lines.append(f"| {tags} |")
        elif bar_lyrics:
            cpro_lines.append("".join(bar_lyrics))

    if not used_chords:
        warnings.append("no_source_harmony_found_no_chords_were_invented")

    blocking_prefixes = (
        "unsupported_harmony_",
        "pitch_outside_guitar_15_fret_range_",
        "truncated_at_512_",
    )
    has_blocking_warning = any(w.startswith(blocking_prefixes) for w in warnings)

    return {
        "title": title,
        "artist": artist,
        "arranged_key": key_sig or None,
        "capo": 0,
        "bpm": bpm,
        "tempo_source": tempo_source,
        "time_signature": time_sig,
        "beats_per_bar": beats_per_bar,
        "tuning_midis": tuning_midis,
        "chords": used_chords,
        "chordpro": "\n".join(cpro_lines),
        "tab_measures": tab_measures,
        "arrangement_source": "source_musicxml_notes" if tab_measures else "none",
        "parse_status": "NEEDS_REVIEW" if (has_blocking_warning or not tab_measures) else "PARSED_UNVERIFIED",
        "review_required": bool(warnings) or not bool(tab_measures),
        "warnings": sorted(set(warnings)),
        "timeline_summary": {
            "measure_count": len(measures_el[:512]),
            "tab_measure_count": len(tab_measures),
            "voices": sorted(voices_seen),
            "has_backup_or_forward": has_backup_or_forward,
            "has_polyphony": has_polyphony,
            "has_tuplets": has_tuplets,
            "has_ties": has_ties,
            "rest_count": rest_count,
            "note_count": total_notes,
        },
        "parser_id": "daishu-musicxml-importer",
        "parser_version": "3.0.0",
        "source_format": source_format,
        "source_sha256": hashlib.sha256(raw_bytes).hexdigest(),
    }


def Path_stem(name: str) -> str:
    base = name.rsplit("/", 1)[-1].rsplit("\\", 1)[-1]
    return base.rsplit(".", 1)[0] if "." in base else base
