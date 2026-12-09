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

import hashlib
import io
import re
import xml.etree.ElementTree as ET
import zipfile
from typing import Dict, List, Optional, Tuple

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


def parse_musicxml_bytes(raw_bytes: bytes, filename: str = "score.xml") -> dict:
    """解析标准 MusicXML (.xml 或压缩 .mxl，兼容 PDMX 25万公版乐谱库与 MuseScore) 为本系统全形态曲谱"""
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
            # Check uncompressed size before reading to prevent ZIP bombs.
            xml_entry = xml_entries[0]
            if xml_entry.file_size > 20 * 1024 * 1024:
                raise ValueError("MXL 内部 MusicXML 超过 20 MiB 解压限制")
            if xml_entry.file_size > 0 and xml_entry.compress_size == 0:
                raise ValueError("MXL 压缩条目大小异常")
            if xml_entry.compress_size > 0 and xml_entry.file_size / xml_entry.compress_size > 200:
                raise ValueError("MXL 压缩比异常，拒绝高膨胀率压缩包")
            xml_data = zf.read(xml_entry)

    # 剥离 XML 命名空间便于统一检索
    xml_str = xml_data.decode("utf-8-sig", errors="strict")
    if re.search(r"<!\s*(DOCTYPE|ENTITY)", xml_str, re.I):
        raise ValueError("MusicXML 不允许 DTD 或自定义实体")
    xml_str = re.sub(r'\sxmlns="[^"]+"', "", xml_str, count=1)
    root = ET.fromstring(xml_str)
    root_kind = root.tag.rsplit("}", 1)[-1]
    if root_kind == "score-timewise":
        raise ValueError("当前导入器仅支持 score-partwise；score-timewise 必须由专用解析器处理")
    if root_kind != "score-partwise":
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
            bpm = int(float(sound_el.attrib["tempo"]))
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

    fifths_txt = root.findtext(".//attributes/key/fifths")
    fifths_map = {
        -7: "Cb", -6: "Gb", -5: "Db", -4: "Ab", -3: "Eb", -2: "Bb", -1: "F",
        0: "C", 1: "G", 2: "D", 3: "A", 4: "E", 5: "B", 6: "F#", 7: "C#"
    }
    key_sig = fifths_map.get(int(fifths_txt), "") if fifths_txt and fifths_txt.lstrip("-").isdigit() else ""
    warnings: List[str] = []
    if not key_sig:
        warnings.append("key_signature_missing_or_unsupported")
    if tempo_source == "assumed_default":
        warnings.append("tempo_defaulted_to_84_not_source_metadata")

    first_part = root.find(".//part")
    measures_el = first_part.findall("measure") if first_part is not None else []
    if not measures_el:
        raise ValueError("MusicXML 中没有可解析的 part/measure")
    if len(measures_el) > 16:
        warnings.append("only_first_16_measures_imported_review_required")
    # The current importer does not preserve backup/forward, rests, tuplets,
    # multiple voices, or simultaneous chord tones. Preview is review-only.
    warnings.append("rhythmic_durations_are_simplified_review_required")

    used_chords: List[str] = []
    tab_measures = []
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

    for m_idx, m_el in enumerate(measures_el[:16]):
        bar_num = m_idx + 1
        bar_chord: Optional[str] = None
        harm = m_el.find("harmony")
        if harm is not None:
            r_step = harm.findtext("root/root-step")
            r_alter = int(harm.findtext("root/root-alter") or "0")
            if r_step not in STEP_TO_SEMI or r_alter not in (-1, 0, 1):
                warnings.append(f"unsupported_harmony_root_or_accidental_in_measure:{bar_num}")
            else:
                acc = "#" if r_alter == 1 else ("b" if r_alter == -1 else "")
                kind_val = (harm.findtext("kind") or "major").lower()
                kind_map = {
                    "major": "", "minor": "m", "dominant": "7",
                    "major-seventh": "maj7", "minor-seventh": "m7",
                    "diminished": "dim", "diminished-seventh": "dim7",
                    "augmented": "aug", "suspended-fourth": "sus4",
                    "suspended-second": "sus2"
                }
                if kind_val not in kind_map:
                    warnings.append(f"unsupported_harmony_kind_in_measure:{bar_num}:{kind_val}")
                else:
                    bar_chord = f"{r_step}{acc}{kind_map[kind_val]}"
                    if bar_chord not in used_chords:
                        used_chords.append(bar_chord)

        events = []
        bar_lyrics = []
        beat_cursor = 1

        for note_el in m_el.findall("note"):
            if note_el.find("rest") is not None or note_el.find("chord") is not None:
                continue
            lyr = note_el.findtext("lyric/text")
            if lyr:
                bar_lyrics.append(lyr)

            # 优先读取原生吉他 <technical><string>/<fret>，否则从五线谱 <pitch> 自动换算指板把位
            str_txt = note_el.findtext(".//technical/string")
            fret_txt = note_el.findtext(".//technical/fret")
            tab_n = None
            if str_txt and fret_txt:
                tab_n = {"string": int(str_txt), "fret": int(fret_txt)}
            else:
                step = note_el.findtext("pitch/step")
                octv = note_el.findtext("pitch/octave")
                alter = int(note_el.findtext("pitch/alter") or "0")
                if step and octv:
                    midi_val = (int(octv) + 1) * 12 + STEP_TO_SEMI.get(step, 0) + alter
                    tab_n = midi_to_best_guitar_tab(midi_val)
                    if tab_n is None:
                        warnings.append(f"pitch_outside_guitar_15_fret_range_measure:{bar_num}")

            if tab_n and len(events) < beats_per_bar:
                events.append({
                    "bar": bar_num,
                    "beat": beat_cursor,
                    "dur": 1,
                    "notes": [tab_n],
                    "chord": bar_chord if len(events) == 0 else None,
                    "lyric": lyr or "",
                })
                beat_cursor += 1

        if events:
            tab_measures.append({"events": events})
        else:
            warnings.append(f"measure_has_no_mapped_guitar_notes:{bar_num}")

        ch_tag = f"[{bar_chord}]" if bar_chord else ""
        if bar_lyrics:
            cpro_lines.append(ch_tag + "".join(bar_lyrics))
        elif bar_chord:
            cpro_lines.append(f"| {ch_tag} - - - |")

    if not used_chords:
        warnings.append("no_source_harmony_found_no_chords_were_invented")

    # Fail closed: simplified preview events must not reach playback/arrangement.
    playable_tab_measures = [] if "rhythmic_durations_are_simplified_review_required" in warnings else tab_measures
    return {
        "title": title,
        "artist": artist,
        "arranged_key": key_sig or None,
        "capo": 0,
        "bpm": bpm,
        "tempo_source": tempo_source,
        "time_signature": time_sig,
        "beats_per_bar": beats_per_bar,
        "chords": used_chords,
        "chordpro": "\\n".join(cpro_lines),
        "tab_measures": playable_tab_measures,
        "arrangement_source": "source_musicxml_notes" if playable_tab_measures else "none",
        "parse_status": "NEEDS_REVIEW" if warnings or not playable_tab_measures else "PARSED_UNVERIFIED",
        "review_required": bool(warnings) or not bool(playable_tab_measures),
        "warnings": sorted(set(warnings)),
        "parser_id": "daishu-musicxml-importer",
        "parser_version": "2.1.0",
        "source_format": "musicxml-partwise",
        "source_sha256": hashlib.sha256(raw_bytes).hexdigest(),
    }


def Path_stem(name: str) -> str:
    base = name.rsplit("/", 1)[-1].rsplit("\\", 1)[-1]
    return base.rsplit(".", 1)[0] if "." in base else base
