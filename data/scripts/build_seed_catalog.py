#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
构建全形态公版种子曲库、调弦预设库与和弦指法字典 (Seed Catalog Builder)
生成四层深度的标准化数据：
  L1: 响应式弹唱词谱 (ChordPro 格式，支持移调、Capo 换算、和弦简化、级数切换)
  L2: 矢量交互六线谱 (结构化 TAB 小节/拍点弦品数据 + alphaTex 源码 + 标准 MusicXML 导出)
  L3: 多轨合成伴奏序列 (Lead 主旋律 / Guitar 吉他伴奏 / Bass 贝斯 / Drums 鼓组 四轨独立混音)
  L4: 实时听音跟弹打分目标时间窗序列 (Play-along Target Events)

同步输出到:
  - data/catalog/{tunings.json, chords.json, songs.json}
  - data/raw/chordpro/*.cho & data/raw/alphatex/*.atex (便于外部工具查看)
  - miniprogram/data/seed-catalog.js (供微信小程序离线零延迟加载)
"""

import json
import math
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent.parent
CATALOG_DIR = BASE_DIR / "catalog"
RAW_DIR = BASE_DIR / "raw"
MINIPROGRAM_DATA_DIR = BASE_DIR.parent / "miniprogram" / "data"

NOTE_NAMES = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]


def midi_to_hz(midi_note: int) -> float:
    return round(440.0 * (2.0 ** ((midi_note - 69) / 12.0)), 2)


def midi_to_name(midi_note: int) -> str:
    name = NOTE_NAMES[midi_note % 12]
    octave = (midi_note // 12) - 1
    return f"{name}{octave}"


def build_tunings():
    raw_tunings = [
        {
            "id": "guitar_standard",
            "instrument": "guitar",
            "instrument_name": "民谣/电吉他",
            "name": "标准调弦 (Standard)",
            "badge": "最常用",
            "is_premium": False,
            "midis": [40, 45, 50, 55, 59, 64],  # E2 A2 D3 G3 B3 E4 (6弦 -> 1弦)
            "description": "吉他通用标准定弦 E-A-D-G-B-E，适用 95% 弹唱与指弹曲目",
        },
        {
            "id": "guitar_drop_d",
            "instrument": "guitar",
            "instrument_name": "民谣/电吉他",
            "name": "Drop D 调弦",
            "badge": "指弹/摇滚",
            "is_premium": False,
            "midis": [38, 45, 50, 55, 59, 64],  # D2 A2 D3 G3 B3 E4
            "description": "6弦降低全音至 D2，低音浑厚共鸣极佳，常用于指弹与摇滚 Riff",
        },
        {
            "id": "guitar_half_down",
            "instrument": "guitar",
            "instrument_name": "民谣/电吉他",
            "name": "降半音调弦 (Eb Standard)",
            "badge": "弹唱护嗓",
            "is_premium": True,
            "midis": [39, 44, 49, 54, 58, 63],
            "description": "全弦降低半音，张力更柔和且降低高音演唱压力",
        },
        {
            "id": "guitar_open_g",
            "instrument": "guitar",
            "instrument_name": "民谣/电吉他",
            "name": "Open G 开放调弦",
            "badge": "布鲁斯",
            "is_premium": True,
            "midis": [38, 43, 50, 55, 59, 62],  # D2 G2 D3 G3 B3 D4
            "description": "空弦扫弦即构成完整 G 大三和弦，滑棒布鲁斯经典定弦",
        },
        {
            "id": "guitar_dadgad",
            "instrument": "guitar",
            "instrument_name": "民谣/电吉他",
            "name": "DADGAD 凯尔特指弹",
            "badge": "大师指弹",
            "is_premium": True,
            "midis": [38, 45, 50, 55, 57, 62],  # D2 A2 D3 G3 A3 D4
            "description": "押尾光太郎、Pierre Bensusan 等指弹大师常用空灵定弦",
        },
        {
            "id": "ukulele_standard",
            "instrument": "ukulele",
            "instrument_name": "尤克里里",
            "name": "尤克里里标准 (High-G)",
            "badge": "最常用",
            "is_premium": False,
            "midis": [67, 60, 64, 69],  # G4 C4 E4 A4 (4弦 -> 1弦)
            "description": "标准高音 G4-C4-E4-A4 定弦，音色欢快明亮",
        },
        {
            "id": "ukulele_low_g",
            "instrument": "ukulele",
            "instrument_name": "尤克里里",
            "name": "尤克里里低音 G (Low-G)",
            "badge": "指弹独奏",
            "is_premium": True,
            "midis": [55, 60, 64, 69],  # G3 C4 E4 A4
            "description": "4弦更换低八度 G3 缠弦，拓展旋律低音域适合指弹独奏",
        },
        {
            "id": "bass_standard_4",
            "instrument": "bass",
            "instrument_name": "电贝斯",
            "name": "四弦贝斯标准 (E-A-D-G)",
            "badge": "乐队低音",
            "is_premium": False,
            "midis": [28, 33, 38, 43],  # E1 A1 D2 G2
            "description": "标准 4 弦电贝斯低频定弦（最低 E1 = 41.2Hz）",
        },
    ]

    tunings = []
    for t in raw_tunings:
        n_strings = len(t["midis"])
        strings = []
        for idx, m in enumerate(t["midis"]):
            # 数组从低音弦(第6弦/第4弦)排到第1弦
            string_num = n_strings - idx
            strings.append({
                "string": string_num,
                "note": midi_to_name(m),
                "pitch_class": NOTE_NAMES[m % 12],
                "midi": m,
                "hz": midi_to_hz(m),
            })
        item = {k: v for k, v in t.items() if k != "midis"}
        item["strings"] = strings
        tunings.append(item)
    return tunings


def compute_chord_midis_and_chroma(open_midis, frets):
    midis = []
    chroma = [0.0] * 12
    for base_m, f in zip(open_midis, frets):
        if f >= 0:
            m = base_m + f
            midis.append(m)
            chroma[m % 12] = 1.0
    # 归一化色度模板
    norm = math.sqrt(sum(c * c for c in chroma)) or 1.0
    chroma = [round(c / norm, 4) for c in chroma]
    return midis, chroma


def build_chords():
    guitar_open = [40, 45, 50, 55, 59, 64]
    uku_open = [67, 60, 64, 69]

    guitar_defs = [
        ("C", "C大三和弦", [-1, 3, 2, 0, 1, 0], [0, 3, 2, 0, 1, 0], 1, False, None, "入门必学第1个和弦"),
        ("G", "G大三和弦", [3, 2, 0, 0, 0, 3], [2, 1, 0, 0, 0, 3], 1, False, None, "民谣万能和弦，声音饱满"),
        ("Am", "A小三和弦", [-1, 0, 2, 2, 1, 0], [0, 0, 2, 3, 1, 0], 1, False, None, "色彩温柔忧伤的开放小和弦"),
        ("Em", "E小三和弦", [0, 2, 2, 0, 0, 0], [0, 2, 3, 0, 0, 0], 1, False, None, "只需两根手指的最简单和弦"),
        ("F", "F大三(大横按)", [1, 3, 3, 2, 1, 1], [1, 3, 4, 2, 1, 1], 1, True, "Fmaj7", "新手第一道大横按难关，可一键简化为 Fmaj7"),
        ("Fmaj7", "F大七(免横按简化)", [-1, -1, 3, 2, 1, 0], [0, 0, 3, 2, 1, 0], 1, False, None, "F和弦最佳免横按替代，音色通透温暖"),
        ("D", "D大三和弦", [-1, -1, 0, 2, 3, 2], [0, 0, 0, 1, 3, 2], 1, False, None, "清脆明亮的高音区三角指法"),
        ("Dm", "D小三和弦", [-1, -1, 0, 2, 3, 1], [0, 0, 0, 2, 3, 1], 1, False, None, "C调二级小和弦，常接 G7 或 G"),
        ("E", "E大三和弦", [0, 2, 2, 1, 0, 0], [0, 2, 3, 1, 0, 0], 1, False, None, "六弦全响气势宏大的大和弦"),
        ("E7", "E属七和弦", [0, 2, 0, 1, 0, 0], [0, 2, 0, 1, 0, 0], 1, False, None, "经典蓝调与民谣过渡属七和弦"),
        ("A", "A大三和弦", [-1, 0, 2, 2, 2, 0], [0, 0, 1, 2, 3, 0], 1, False, None, "A调主和弦"),
        ("A7", "A属七和弦", [-1, 0, 2, 0, 2, 0], [0, 0, 2, 0, 3, 0], 1, False, None, "明亮富有推动力的属七和弦"),
        ("Bm", "B小三(二品横按)", [-1, 2, 4, 4, 3, 2], [0, 1, 3, 4, 2, 1], 1, True, "Bm7", "D调/G调高频大横按，新手可简化为开放 Bm7"),
        ("Bm7", "B小七(免横按开放版)", [-1, 2, 0, 2, 0, 2], [0, 1, 0, 2, 0, 3], 1, False, None, "免大横按开放指法，轻松替代 Bm"),
        ("B7", "B属七和弦", [-1, 2, 1, 2, 0, 2], [0, 2, 1, 3, 0, 4], 1, False, None, "Em调常用五级属七和弦（爱的罗曼史核心和弦）"),
        ("B", "B大三(横按)", [-1, 2, 4, 4, 4, 2], [0, 1, 2, 3, 4, 1], 1, True, "B7", "高张力横按和弦，弹唱常可用 B7/Bsus2 替代"),
        ("Cadd9", "C加九和弦", [-1, 3, 2, 0, 3, 3], [0, 2, 1, 0, 3, 4], 1, False, None, "现代流行民谣神仙和弦（与 G 切换无名指不动）"),
        ("Em7", "E小七和弦", [0, 2, 2, 0, 3, 3], [0, 1, 2, 0, 3, 4], 1, False, None, "《晴天》《Wonderwall》标志性现代音色"),
        ("G7", "G属七和弦", [3, 2, 0, 0, 0, 1], [3, 2, 0, 0, 0, 1], 1, False, None, "强烈导向 C 和弦的经典属七和弦"),
        ("D7", "D属七和弦", [-1, -1, 0, 2, 1, 2], [0, 0, 0, 2, 1, 3], 1, False, None, "G调五级属七和弦"),
        ("Am7", "A小七和弦", [-1, 0, 2, 0, 1, 0], [0, 0, 2, 0, 1, 0], 1, False, None, "爵士与城市民谣常用柔和色彩"),
        ("F#m", "升F小三(横按)", [2, 4, 4, 2, 2, 2], [1, 3, 4, 1, 1, 1], 1, True, "F#m7", "A调六级横按和弦"),
        ("F#m7", "升F小七(免横按版)", [2, 0, 2, 2, 2, 0], [1, 0, 2, 3, 4, 0], 1, False, None, "免大横按简化指法"),
    ]

    uku_defs = [
        ("C", "C大三(尤克里里)", [0, 0, 0, 3], [0, 0, 0, 3], 1, False, None, "一指禅最简单尤克里里和弦"),
        ("Am", "A小三(尤克里里)", [2, 0, 0, 0], [2, 0, 0, 0], 1, False, None, "中指按4弦2品即可"),
        ("F", "F大三(尤克里里)", [2, 0, 1, 0], [2, 0, 1, 0], 1, False, None, "尤克里里上 F 和弦无需横按，极易上手"),
        ("G", "G大三(尤克里里)", [0, 2, 3, 2], [0, 1, 3, 2], 1, False, None, "尤克里里经典三角指法"),
        ("Em", "E小三(尤克里里)", [0, 4, 3, 2], [0, 3, 2, 1], 1, False, None, "阶梯式指法"),
        ("Dm", "D小三(尤克里里)", [2, 2, 1, 0], [2, 3, 1, 0], 1, False, None, "C调二级小和弦"),
    ]

    chords = []
    for sym, zh, frets, fingers, base_f, barre, simp, desc in guitar_defs:
        midis, chroma = compute_chord_midis_and_chroma(guitar_open, frets)
        chords.append({
            "id": f"guitar_{sym}",
            "instrument": "guitar",
            "symbol": sym,
            "name_zh": zh,
            "frets": frets,
            "fingers": fingers,
            "base_fret": base_f,
            "is_barre": barre,
            "simplified_to": simp,
            "midi_notes": midis,
            "chroma": chroma,
            "description": desc,
        })

    for sym, zh, frets, fingers, base_f, barre, simp, desc in uku_defs:
        midis, chroma = compute_chord_midis_and_chroma(uku_open, frets)
        chords.append({
            "id": f"ukulele_{sym}",
            "instrument": "ukulele",
            "symbol": sym,
            "name_zh": zh,
            "frets": frets,
            "fingers": fingers,
            "base_fret": base_f,
            "is_barre": barre,
            "simplified_to": simp,
            "midi_notes": midis,
            "chroma": chroma,
            "description": desc,
        })

    return chords


def make_tab_event(bar, beat, duration_beats, notes, chord=None, lyric=None):
    """
    notes: list of {"string": 1..6, "fret": 0..24, "tech": "" | "h" | "p" | "s"}
    """
    return {
        "bar": bar,
        "beat": beat,
        "dur": duration_beats,
        "notes": notes,
        "chord": chord,
        "lyric": lyric or "",
    }


def generate_stems_and_sync(tab_measures, bpm, beats_per_bar, tuning_midis):
    """
    从结构化六线谱与和弦序列自动派生：
      1. beat_sync_map: 精确到小节/拍的毫秒时间戳映射
      2. backing_tracks: 四轨独立合成事件 (lead, guitar, bass, drums) 供多轨混音台静音/独奏练琴
      3. play_along_targets: 供麦克风实时听音跟弹打分的目标事件时间窗
    """
    # tuning_midis: [E2, A2, D3, G3, B3, E4] (index 0 = 6弦, index 5 = 1弦)
    n_strings = len(tuning_midis)
    ms_per_beat = 60000.0 / bpm

    beat_sync_map = []
    lead_events = []
    guitar_events = []
    bass_events = []
    drum_events = []
    play_along_targets = []

    chord_root_midi = {
        "C": 36, "C#": 37, "Db": 37, "D": 38, "D#": 39, "Eb": 39,
        "E": 40, "F": 41, "F#": 42, "Gb": 42, "G": 43, "G#": 44,
        "Ab": 44, "A": 45, "A#": 46, "Bb": 46, "B": 47,
    }

    chord_voicing_map = {
        "C": [48, 52, 55, 60, 64],
        "G": [43, 47, 50, 55, 59, 67],
        "Am": [45, 52, 57, 60, 64],
        "Em": [40, 47, 52, 55, 59, 64],
        "F": [41, 48, 53, 57, 60, 65],
        "Fmaj7": [53, 57, 60, 64],
        "D": [50, 57, 62, 66],
        "Dm": [50, 57, 62, 65],
        "E": [40, 47, 52, 56, 59, 64],
        "E7": [40, 47, 50, 56, 59, 64],
        "B7": [47, 51, 57, 59, 66],
        "Bm": [47, 54, 59, 62, 66],
    }

    for m_idx, measure in enumerate(tab_measures):
        bar_num = m_idx + 1
        bar_start_ms = round(m_idx * beats_per_bar * ms_per_beat)

        for b in range(1, beats_per_bar + 1):
            t_ms = round(bar_start_ms + (b - 1) * ms_per_beat)
            beat_sync_map.append({"bar": bar_num, "beat": b, "ms": t_ms})
            # 鼓轨：第1拍底鼓 kick，其余拍踩镲 hihat，4/4拍第3拍军鼓 snare
            if b == 1:
                drum_events.append({"ms": t_ms, "type": "kick"})
            elif beats_per_bar == 4 and b == 3:
                drum_events.append({"ms": t_ms, "type": "snare"})
            else:
                drum_events.append({"ms": t_ms, "type": "hihat"})

        active_chord = None
        for ev in measure["events"]:
            ev_ms = round(bar_start_ms + (ev["beat"] - 1.0) * ms_per_beat)
            dur_ms = round(ev["dur"] * ms_per_beat)

            if ev.get("chord"):
                active_chord = ev["chord"]
                # 提取根音
                root_key = active_chord[:2] if len(active_chord) > 1 and active_chord[1] in ("#", "b") else active_chord[:1]
                bass_m = chord_root_midi.get(root_key, 40)
                bass_events.append({"ms": ev_ms, "midi": bass_m, "dur_ms": int(ms_per_beat * 1.8)})

                voicing = chord_voicing_map.get(active_chord, [48, 52, 55, 60])
                guitar_events.append({"ms": ev_ms, "midis": voicing, "chord": active_chord, "dur_ms": int(ms_per_beat * 1.8)})

                play_along_targets.append({
                    "ms": ev_ms,
                    "bar": bar_num,
                    "beat": ev["beat"],
                    "chord": active_chord,
                    "lyric": ev.get("lyric", ""),
                    "window_ms": 450,
                })

            # 主旋律单音轨 (从 TAB 弦品换算真实 MIDI)
            ev_midis = []
            for n in ev["notes"]:
                s_idx = n_strings - n["string"]
                if 0 <= s_idx < n_strings:
                    m_val = tuning_midis[s_idx] + n["fret"]
                    ev_midis.append(m_val)
            if ev_midis:
                lead_events.append({
                    "ms": ev_ms,
                    "midis": ev_midis,
                    "dur_ms": max(180, dur_ms),
                    "bar": bar_num,
                    "beat": ev["beat"],
                })

    total_ms = round(len(tab_measures) * beats_per_bar * ms_per_beat)
    return {
        "total_ms": total_ms,
        "beat_sync_map": beat_sync_map,
        "stems": {
            "lead": lead_events,
            "guitar": guitar_events,
            "bass": bass_events,
            "drums": drum_events,
        },
        "play_along_targets": play_along_targets,
    }


def build_songs():
    g_std = [40, 45, 50, 55, 59, 64]
    g_drop_d = [38, 45, 50, 55, 59, 64]
    uku_std = [67, 60, 64, 69]

    raw_songs = [
        {
            "id": "song_canon_c",
            "title": "卡农 Canon (经典C调吉他版)",
            "artist": "Johann Pachelbel (帕赫贝尔 · 1680)",
            "license": "Public Domain (公有领域经典)",
            "instrument": "guitar",
            "tuning_id": "guitar_standard",
            "tuning_midis": g_std,
            "original_key": "D",
            "arranged_key": "C",
            "capo": 2,
            "bpm": 72,
            "time_signature": "4/4",
            "beats_per_bar": 4,
            "difficulty": 2,
            "difficulty_label": "入门进阶",
            "has_barre": True,
            "chords": ["C", "G", "Am", "Em", "F", "Dm"],
            "simplified_chords": ["C", "G", "Am", "Em", "Fmaj7", "Dm"],
            "tags": ["指弹必练", "古典跨界", "万能和弦走向", "婚礼经典"],
            "summary": "风靡全球三百年的和声教科书（1-5-6m-3m-4-1-4-5），开启「简化和弦」可将 F 一键变为免横按 Fmaj7。",
            "chordpro": """{title: 卡农 Canon in D (C调指法编配)}
{artist: Johann Pachelbel}
{key: C}
{capo: 2}
{tempo: 72}
{time: 4/4}

{section: 经典八小节主题分解}
[C]轻轻拨响第一缕晨光  [G]五度低音温柔回荡
[Am]六级小调诉说往事  [Em]三级微风拂过琴箱
[F]四级铺垫心中期许  [C]回到主音温暖安详
[F]再度扬起[Dm]层层涟漪  [G]汇入永恒的乐章

{section: 华彩旋律推进}
[C]一弦高音如珠玉落盘  [G]与低音弦交织对谈
[Am]慢速循环攻克换把  [Em]让每个音符颗粒饱满
[F]开启分轨静音原琴  [C]你就是乐队主角担当
[Dm]跟随节拍稳稳呼吸  [G]弹出属于你的卡农时光[C]""",
            "alphatex": """\\title "Canon in D (C Arrangement)"
\\tempo 72
.
0.1 1.2 0.3 2.4 | 3.6 0.3 0.2 3.1 | 0.5 2.4 2.3 1.2 | 0.6 2.5 0.3 0.2 |
1.6 3.5 2.3 1.2 | 3.5 2.4 0.3 1.2 | 0.4 2.3 3.2 1.1 | 3.6 0.4 0.3 3.1""",
            "tab_measures": [
                {"events": [
                    make_tab_event(1, 1, 1, [{"string": 5, "fret": 3}, {"string": 1, "fret": 0}], "C", "轻轻拨响"),
                    make_tab_event(1, 2, 1, [{"string": 3, "fret": 0}]),
                    make_tab_event(1, 3, 1, [{"string": 2, "fret": 1}]),
                    make_tab_event(1, 4, 1, [{"string": 3, "fret": 0}]),
                ]},
                {"events": [
                    make_tab_event(2, 1, 1, [{"string": 6, "fret": 3}, {"string": 2, "fret": 3}], "G", "五度低音"),
                    make_tab_event(2, 2, 1, [{"string": 3, "fret": 0}]),
                    make_tab_event(2, 3, 1, [{"string": 2, "fret": 0}]),
                    make_tab_event(2, 4, 1, [{"string": 3, "fret": 0}]),
                ]},
                {"events": [
                    make_tab_event(3, 1, 1, [{"string": 5, "fret": 0}, {"string": 2, "fret": 1}], "Am", "六级小调"),
                    make_tab_event(3, 2, 1, [{"string": 3, "fret": 2}]),
                    make_tab_event(3, 3, 1, [{"string": 2, "fret": 1}]),
                    make_tab_event(3, 4, 1, [{"string": 3, "fret": 2}]),
                ]},
                {"events": [
                    make_tab_event(4, 1, 1, [{"string": 6, "fret": 0}, {"string": 2, "fret": 0}], "Em", "三级微风"),
                    make_tab_event(4, 2, 1, [{"string": 3, "fret": 0}]),
                    make_tab_event(4, 3, 1, [{"string": 2, "fret": 0}]),
                    make_tab_event(4, 4, 1, [{"string": 3, "fret": 0}]),
                ]},
                {"events": [
                    make_tab_event(5, 1, 1, [{"string": 4, "fret": 3}, {"string": 2, "fret": 1}], "F", "四级铺垫"),
                    make_tab_event(5, 2, 1, [{"string": 3, "fret": 2}]),
                    make_tab_event(5, 3, 1, [{"string": 1, "fret": 0}]),
                    make_tab_event(5, 4, 1, [{"string": 3, "fret": 2}]),
                ]},
                {"events": [
                    make_tab_event(6, 1, 1, [{"string": 5, "fret": 3}, {"string": 1, "fret": 0}], "C", "回到主音"),
                    make_tab_event(6, 2, 1, [{"string": 3, "fret": 0}]),
                    make_tab_event(6, 3, 1, [{"string": 2, "fret": 1}]),
                    make_tab_event(6, 4, 1, [{"string": 3, "fret": 0}]),
                ]},
                {"events": [
                    make_tab_event(7, 1, 1, [{"string": 4, "fret": 0}, {"string": 1, "fret": 1}], "Dm", "层层涟漪"),
                    make_tab_event(7, 2, 1, [{"string": 3, "fret": 2}]),
                    make_tab_event(7, 3, 1, [{"string": 2, "fret": 3}]),
                    make_tab_event(7, 4, 1, [{"string": 3, "fret": 2}]),
                ]},
                {"events": [
                    make_tab_event(8, 1, 1, [{"string": 6, "fret": 3}, {"string": 1, "fret": 3}], "G", "永恒乐章"),
                    make_tab_event(8, 2, 1, [{"string": 3, "fret": 0}]),
                    make_tab_event(8, 3, 1, [{"string": 2, "fret": 0}]),
                    make_tab_event(8, 4, 1, [{"string": 2, "fret": 3}]),
                ]},
            ],
        },
        {
            "id": "song_songbie_c",
            "title": "送别 (长亭外古道边)",
            "artist": "J.P. Ordway 曲 / 李叔同 词 (1915)",
            "license": "Public Domain (公有领域华语经典)",
            "instrument": "guitar",
            "tuning_id": "guitar_standard",
            "tuning_midis": g_std,
            "original_key": "C",
            "arranged_key": "C",
            "capo": 0,
            "bpm": 76,
            "time_signature": "4/4",
            "beats_per_bar": 4,
            "difficulty": 1,
            "difficulty_label": "零基础首推",
            "has_barre": False,
            "chords": ["C", "G", "Am", "Fmaj7"],
            "simplified_chords": ["C", "G", "Am", "Fmaj7"],
            "tags": ["零基础第一首", "华语经典", "免大横按", "校园民谣鼻祖"],
            "summary": "全程仅用 C、G、Am、Fmaj7 四个免横按开放和弦即可完整唯美弹唱，新手第一天就能弹完一整首！",
            "chordpro": """{title: 送别}
{artist: 李叔同 词 / J.P. Ordway 曲}
{key: C}
{capo: 0}
{tempo: 76}
{time: 4/4}

{section: 主歌 A}
[C]长亭外  [G]古道[C]边  [Fmaj7]芳草碧连[C]天
[G]晚风拂柳[C]笛声[Am]残  [C]夕阳[G]山外[C]山

{section: 副歌 B}
[C]天之涯  [Fmaj7]地之[C]角  [Am]知交半零[Em]落
[C]一瓢浊酒[Fmaj7]尽余[C]欢  [Am]今宵[G]别梦[C]寒""",
            "alphatex": """\\title "Songbie (Dreaming of Home and Mother)"
\\tempo 76
.
3.2 0.1 3.1 0.1.2 | 1.1 0.1 3.2 1.2.2 | 3.2 3.2 0.1 2.2 | 1.2.4 |
3.2 0.1 3.1 0.1.2 | 1.1 3.1 5.1 0.1.2 | 3.2 1.2 3.2 0.3 | 1.2.4""",
            "tab_measures": [
                {"events": [
                    make_tab_event(1, 1, 1, [{"string": 5, "fret": 3}, {"string": 3, "fret": 0}], "C", "长亭外"),
                    make_tab_event(1, 2, 1, [{"string": 2, "fret": 1}]),
                    make_tab_event(1, 3, 2, [{"string": 6, "fret": 3}, {"string": 2, "fret": 3}], "G", "古道边"),
                ]},
                {"events": [
                    make_tab_event(2, 1, 2, [{"string": 4, "fret": 3}, {"string": 2, "fret": 1}, {"string": 1, "fret": 0}], "Fmaj7", "芳草碧"),
                    make_tab_event(2, 3, 2, [{"string": 5, "fret": 3}, {"string": 2, "fret": 1}], "C", "连天"),
                ]},
                {"events": [
                    make_tab_event(3, 1, 2, [{"string": 6, "fret": 3}, {"string": 2, "fret": 0}], "G", "晚风拂柳"),
                    make_tab_event(3, 3, 2, [{"string": 5, "fret": 0}, {"string": 2, "fret": 1}], "Am", "笛声残"),
                ]},
                {"events": [
                    make_tab_event(4, 1, 1, [{"string": 5, "fret": 3}, {"string": 2, "fret": 1}], "C", "夕阳"),
                    make_tab_event(4, 2, 1, [{"string": 6, "fret": 3}, {"string": 3, "fret": 0}], "G", "山外"),
                    make_tab_event(4, 3, 2, [{"string": 5, "fret": 3}, {"string": 2, "fret": 1}, {"string": 1, "fret": 0}], "C", "山"),
                ]},
            ],
        },
        {
            "id": "song_ode_to_joy",
            "title": "欢乐颂 Ode to Joy",
            "artist": "Ludwig van Beethoven (贝多芬 · 1824)",
            "license": "Public Domain (公有领域古典杰作)",
            "instrument": "guitar",
            "tuning_id": "guitar_standard",
            "tuning_midis": g_std,
            "original_key": "D",
            "arranged_key": "C",
            "capo": 0,
            "bpm": 100,
            "time_signature": "4/4",
            "beats_per_bar": 4,
            "difficulty": 1,
            "difficulty_label": "零基础首推",
            "has_barre": False,
            "chords": ["C", "G", "Am"],
            "simplified_chords": ["C", "G", "Am"],
            "tags": ["仅需3个和弦", "单音入门", "古典名曲", "免大横按"],
            "summary": "只要学会 C、G、Am 三个和弦即可完整合奏，六线谱包含标准一弦/二弦空弦单音旋律练习。",
            "chordpro": """{title: 欢乐颂 Ode to Joy}
{artist: Ludwig van Beethoven}
{key: C}
{capo: 0}
{tempo: 100}
{time: 4/4}

{section: 第一乐段}
[C]青天高高[G]白云飘飘  [C]太阳当空[G]在微[C]笑
[C]枝头小鸟[G]吱吱叫叫  [Am]鱼儿[G]水面跳呀[C]跳

{section: 第二乐段}
[G]花儿盛开[C]草儿弯腰  [G]蝴蝶蜜蜂[Am]齐舞[G]蹈
[C]敞开心扉[G]拥抱阳光  [Am]快乐[G]歌声传四[C]方""",
            "alphatex": """\\title "Ode to Joy"
\\tempo 100
.
0.1 0.1 1.1 3.1 | 3.1 1.1 0.1 3.2 | 1.2 1.2 3.2 0.1 | 0.1.2 3.2.2 |
0.1 0.1 1.1 3.1 | 3.1 1.1 0.1 3.2 | 1.2 1.2 3.2 0.1 | 3.2.2 1.2.2""",
            "tab_measures": [
                {"events": [
                    make_tab_event(1, 1, 1, [{"string": 1, "fret": 0}], "C", "青"),
                    make_tab_event(1, 2, 1, [{"string": 1, "fret": 0}], None, "天"),
                    make_tab_event(1, 3, 1, [{"string": 1, "fret": 1}], None, "高"),
                    make_tab_event(1, 4, 1, [{"string": 1, "fret": 3}], None, "高"),
                ]},
                {"events": [
                    make_tab_event(2, 1, 1, [{"string": 1, "fret": 3}], "G", "白"),
                    make_tab_event(2, 2, 1, [{"string": 1, "fret": 1}], None, "云"),
                    make_tab_event(2, 3, 1, [{"string": 1, "fret": 0}], None, "飘"),
                    make_tab_event(2, 4, 1, [{"string": 2, "fret": 3}], None, "飘"),
                ]},
                {"events": [
                    make_tab_event(3, 1, 1, [{"string": 2, "fret": 1}], "C", "太"),
                    make_tab_event(3, 2, 1, [{"string": 2, "fret": 1}], None, "阳"),
                    make_tab_event(3, 3, 1, [{"string": 2, "fret": 3}], None, "当"),
                    make_tab_event(3, 4, 1, [{"string": 1, "fret": 0}], None, "空"),
                ]},
                {"events": [
                    make_tab_event(4, 1, 1.5, [{"string": 1, "fret": 0}], "Am", "在微"),
                    make_tab_event(4, 2.5, 0.5, [{"string": 2, "fret": 3}], "G", ""),
                    make_tab_event(4, 3, 2, [{"string": 2, "fret": 1}], "C", "笑"),
                ]},
            ],
        },
        {
            "id": "song_jasmine_flower",
            "title": "茉莉花 Jasmine Flower",
            "artist": "中国江南传统民歌 (清乾隆年间传谱)",
            "license": "Public Domain (中国传统民歌公版)",
            "instrument": "guitar",
            "tuning_id": "guitar_standard",
            "tuning_midis": g_std,
            "original_key": "C",
            "arranged_key": "C",
            "capo": 0,
            "bpm": 82,
            "time_signature": "4/4",
            "beats_per_bar": 4,
            "difficulty": 2,
            "difficulty_label": "入门进阶",
            "has_barre": False,
            "chords": ["C", "Am", "Dm", "G", "Em"],
            "simplified_chords": ["C", "Am", "Dm", "G", "Em"],
            "tags": ["东方神韵", "中国民歌", "五声音阶指弹", "免大横按"],
            "summary": "享誉世界的东方五声音阶经典，结合柔和分解和弦与清亮高音旋律。",
            "chordpro": """{title: 茉莉花}
{artist: 中国传统民歌}
{key: C}
{capo: 0}
{tempo: 82}
{time: 4/4}

{section: 主歌}
[C]好一朵美[Am]丽的茉莉[C]花
[C]好一朵美[Am]丽的茉莉[G]花
[Dm]芬芳美丽[G]满枝[Em]桠  [Am]又香又白[Dm]人人[G]夸
[C]让我来[Am]将你摘[Dm]下  [G]送给别人[C]家
[Am]茉莉[Dm]花呀  [G]茉莉[C]花""",
            "alphatex": """\\title "Mo Li Hua (Jasmine Flower)"
\\tempo 82
.
0.1 0.1 3.1 5.1 | 8.1 8.1 5.1.2 | 3.1 3.1 5.1 3.1.2 | 0.1 0.1 3.1 5.1""",
            "tab_measures": [
                {"events": [
                    make_tab_event(1, 1, 1, [{"string": 5, "fret": 3}, {"string": 1, "fret": 0}], "C", "好一"),
                    make_tab_event(1, 2, 1, [{"string": 1, "fret": 0}, {"string": 1, "fret": 3}], None, "朵美"),
                    make_tab_event(1, 3, 1, [{"string": 5, "fret": 0}, {"string": 1, "fret": 5}], "Am", "丽的"),
                    make_tab_event(1, 4, 1, [{"string": 1, "fret": 5}], None, "茉莉"),
                ]},
                {"events": [
                    make_tab_event(2, 1, 2, [{"string": 5, "fret": 3}, {"string": 1, "fret": 3}], "C", "花"),
                    make_tab_event(2, 3, 1, [{"string": 2, "fret": 3}], "G", "芬芳"),
                    make_tab_event(2, 4, 1, [{"string": 1, "fret": 0}], None, "美丽"),
                ]},
                {"events": [
                    make_tab_event(3, 1, 2, [{"string": 4, "fret": 0}, {"string": 2, "fret": 3}], "Dm", "满枝桠"),
                    make_tab_event(3, 3, 2, [{"string": 6, "fret": 0}, {"string": 2, "fret": 0}], "Em", "又香又白"),
                ]},
                {"events": [
                    make_tab_event(4, 1, 2, [{"string": 6, "fret": 3}, {"string": 2, "fret": 3}], "G", "人人夸"),
                    make_tab_event(4, 3, 2, [{"string": 5, "fret": 3}, {"string": 2, "fret": 1}], "C", "茉莉花"),
                ]},
            ],
        },
        {
            "id": "song_romance_de_amor",
            "title": "爱的罗曼史 Romance de Amor",
            "artist": "西班牙传统古典吉他名曲 (约19世纪末)",
            "license": "Public Domain (古典吉他公版圣经)",
            "instrument": "guitar",
            "tuning_id": "guitar_standard",
            "tuning_midis": g_std,
            "original_key": "Em",
            "arranged_key": "Em",
            "capo": 0,
            "bpm": 84,
            "time_signature": "3/4",
            "beats_per_bar": 3,
            "difficulty": 3,
            "difficulty_label": "经典指弹",
            "has_barre": True,
            "chords": ["Em", "B7", "Am"],
            "simplified_chords": ["Em", "B7", "Am"],
            "tags": ["古典指弹圣经", "3/4华尔兹", "右手p-i-m-a练习"],
            "summary": "每一位吉他手必弹的传世名曲！前半段 Em 与 B7 无需大横按即可弹出纯正西班牙浪漫风情。",
            "chordpro": """{title: 爱的罗曼史 Romance de Amor}
{artist: 西班牙传统吉他名曲}
{key: Em}
{capo: 0}
{tempo: 84}
{time: 3/4}

{section: Em小调经典主题 (三连音分解)}
| [Em] 7品高音轻叹 - - | [Em] 3品渐落回旋 - - |
| [Em] 空弦低音深沉 - - | [Am] 柔情转入四级 - - |
| [B7] 属七悬停张力 - - | [B7] 渴望回归主音 - - |
| [Em] 再度诉说眷恋 - - | [Em] 余音绕梁不绝 - - |""",
            "alphatex": """\\title "Romance de Amor"
\\tempo 84
\\ts 3 4
.
7.1 0.2 0.3 7.1 0.2 0.3 | 7.1 0.2 0.3 5.1 0.2 0.3 | 3.1 0.2 0.3 2.1 0.2 0.3 | 0.1 0.2 0.3 0.1 0.2 0.3""",
            "tab_measures": [
                {"events": [
                    make_tab_event(1, 1, 1, [{"string": 6, "fret": 0}, {"string": 1, "fret": 7}], "Em", "Em主题"),
                    make_tab_event(1, 2, 1, [{"string": 1, "fret": 7}]),
                    make_tab_event(1, 3, 1, [{"string": 1, "fret": 7}]),
                ]},
                {"events": [
                    make_tab_event(2, 1, 1, [{"string": 6, "fret": 0}, {"string": 1, "fret": 7}], "Em"),
                    make_tab_event(2, 2, 1, [{"string": 1, "fret": 5}]),
                    make_tab_event(2, 3, 1, [{"string": 1, "fret": 3}]),
                ]},
                {"events": [
                    make_tab_event(3, 1, 1, [{"string": 5, "fret": 0}, {"string": 1, "fret": 5}], "Am", "转四级Am"),
                    make_tab_event(3, 2, 1, [{"string": 1, "fret": 3}]),
                    make_tab_event(3, 3, 1, [{"string": 1, "fret": 0}]),
                ]},
                {"events": [
                    make_tab_event(4, 1, 1, [{"string": 5, "fret": 2}, {"string": 1, "fret": 2}], "B7", "属七B7"),
                    make_tab_event(4, 2, 1, [{"string": 1, "fret": 3}]),
                    make_tab_event(4, 3, 1, [{"string": 1, "fret": 2}]),
                ]},
                {"events": [
                    make_tab_event(5, 1, 3, [{"string": 6, "fret": 0}, {"string": 1, "fret": 0}], "Em", "回到Em"),
                ]},
            ],
        },
        {
            "id": "song_greensleeves",
            "title": "绿袖子 Greensleeves",
            "artist": "16世纪英格兰传统民谣 (约1580)",
            "license": "Public Domain (公有领域民谣)",
            "instrument": "guitar",
            "tuning_id": "guitar_standard",
            "tuning_midis": g_std,
            "original_key": "Am",
            "arranged_key": "Am",
            "capo": 0,
            "bpm": 90,
            "time_signature": "3/4",
            "beats_per_bar": 3,
            "difficulty": 2,
            "difficulty_label": "入门进阶",
            "has_barre": False,
            "chords": ["Am", "G", "C", "E7"],
            "simplified_chords": ["Am", "G", "C", "E7"],
            "tags": ["英伦古风", "3/4拍分解", "免大横按", "中英文弹唱"],
            "summary": "流传四百余年的英伦唯美民谣，采用 Am-G-C-E7 纯开放和弦，训练三拍子华尔兹律动的绝佳曲目。",
            "chordpro": """{title: 绿袖子 Greensleeves}
{artist: 16世纪英格兰民谣}
{key: Am}
{capo: 0}
{tempo: 90}
{time: 3/4}

{section: Verse}
A[Am]las, my love, you [C]do me wrong,
To [G]cast me off dis[Em]courteous[E7]ly.
For [Am]I have loved you [C]well and long,
De[G]lighting [E7]in your [Am]company.

{section: Chorus}
[C]Greensleeves was [G]all my joy,
[Am]Greensleeves was [E7]my delight,
[C]Greensleeves was my [G]heart of gold,
And [E7]who but my lady [Am]Greensleeves.""",
            "alphatex": """\\title "Greensleeves"
\\tempo 90
\\ts 3 4
.
2.3 1.2.2 3.2 | 0.1.2 1.1 0.1 | 3.2.2 0.3 0.3 | 2.3.2 1.3 2.4""",
            "tab_measures": [
                {"events": [
                    make_tab_event(1, 1, 2, [{"string": 5, "fret": 0}, {"string": 2, "fret": 1}], "Am", "Alas my love"),
                    make_tab_event(1, 3, 1, [{"string": 2, "fret": 3}]),
                ]},
                {"events": [
                    make_tab_event(2, 1, 2, [{"string": 5, "fret": 3}, {"string": 1, "fret": 0}], "C", "do me wrong"),
                    make_tab_event(2, 3, 1, [{"string": 2, "fret": 1}]),
                ]},
                {"events": [
                    make_tab_event(3, 1, 2, [{"string": 6, "fret": 3}, {"string": 2, "fret": 3}], "G", "cast me off"),
                    make_tab_event(3, 3, 1, [{"string": 3, "fret": 0}]),
                ]},
                {"events": [
                    make_tab_event(4, 1, 2, [{"string": 6, "fret": 0}, {"string": 3, "fret": 1}], "E7", "discourteously"),
                    make_tab_event(4, 3, 1, [{"string": 5, "fret": 0}, {"string": 2, "fret": 1}], "Am"),
                ]},
            ],
        },
        {
            "id": "song_amazing_grace",
            "title": "奇异恩典 Amazing Grace",
            "artist": "John Newton 词 (1779) / 传统民谣曲",
            "license": "Public Domain (公有领域经典)",
            "instrument": "guitar",
            "tuning_id": "guitar_standard",
            "tuning_midis": g_std,
            "original_key": "G",
            "arranged_key": "G",
            "capo": 0,
            "bpm": 78,
            "time_signature": "3/4",
            "beats_per_bar": 3,
            "difficulty": 1,
            "difficulty_label": "零基础首推",
            "has_barre": False,
            "chords": ["G", "C", "D", "Em"],
            "simplified_chords": ["G", "C", "D", "Em"],
            "tags": ["G调四大和弦", "温暖治愈", "免大横按", "扫弦入门"],
            "summary": "仅需 G、C、D、Em 四个温暖开放和弦，非常适合练习 G 大调和弦平滑转换。",
            "chordpro": """{title: 奇异恩典 Amazing Grace}
{artist: John Newton (1779)}
{key: G}
{capo: 0}
{tempo: 78}
{time: 3/4}

{section: Verse 1}
A[G]mazing grace! How [C]sweet the [G]sound
That [G]saved a [Em]wretch like [D]me!
I [G]once was lost, but [C]now am [G]found;
Was [Em]blind, but [D]now I [G]see.""",
            "alphatex": """\\title "Amazing Grace"
\\tempo 78
\\ts 3 4
.
0.4 0.3.2 0.2 | 3.2.2 0.2 0.2.2 | 2.3 0.3.2 0.4 | 0.3.3""",
            "tab_measures": [
                {"events": [
                    make_tab_event(1, 1, 2, [{"string": 6, "fret": 3}, {"string": 3, "fret": 0}], "G", "Amazing"),
                    make_tab_event(1, 3, 1, [{"string": 2, "fret": 0}]),
                ]},
                {"events": [
                    make_tab_event(2, 1, 2, [{"string": 5, "fret": 3}, {"string": 2, "fret": 1}], "C", "sweet the"),
                    make_tab_event(2, 3, 1, [{"string": 6, "fret": 3}, {"string": 3, "fret": 0}], "G", "sound"),
                ]},
                {"events": [
                    make_tab_event(3, 1, 2, [{"string": 6, "fret": 0}, {"string": 2, "fret": 0}], "Em", "wretch like"),
                    make_tab_event(3, 3, 1, [{"string": 4, "fret": 0}, {"string": 2, "fret": 3}], "D", "me"),
                ]},
                {"events": [
                    make_tab_event(4, 1, 3, [{"string": 6, "fret": 3}, {"string": 1, "fret": 3}], "G", "now I see"),
                ]},
            ],
        },
        {
            "id": "song_scarborough_fair",
            "title": "斯卡布罗集市 Scarborough Fair",
            "artist": "英格兰中世纪传统民谣",
            "license": "Public Domain (公有领域传统民谣)",
            "instrument": "guitar",
            "tuning_id": "guitar_standard",
            "tuning_midis": g_std,
            "original_key": "Bm",
            "arranged_key": "Am",
            "capo": 2,
            "bpm": 86,
            "time_signature": "3/4",
            "beats_per_bar": 3,
            "difficulty": 2,
            "difficulty_label": "入门进阶",
            "has_barre": False,
            "chords": ["Am", "G", "C", "D"],
            "simplified_chords": ["Am", "G", "C", "D"],
            "tags": ["变调夹2品经典", "多利安调式", "指弹分解圣曲"],
            "summary": "变调夹夹 2 品采用 Am 多利安调式指法（Am + D 大三和弦碰撞出神秘空灵色彩），民谣指弹必学代表作。",
            "chordpro": """{title: 斯卡布罗集市 Scarborough Fair}
{artist: 英格兰传统民谣}
{key: Am}
{capo: 2}
{tempo: 86}
{time: 3/4}

{section: Verse 1}
Are you [Am]going to [G]Scarborough [Am]Fair?
[C]Parsley, [Am]sage, rose[D]mary and [Am]thyme.
Re[C]member [Am]me to [G]one who lives [Am]there,
[G]She once [Am]was a [G]true love of [Am]mine.""",
            "alphatex": """\\title "Scarborough Fair"
\\tempo 86
\\ts 3 4
.
2.3.2 2.3 | 0.1.2 0.1 | 0.2.2 1.2 | 2.3.3""",
            "tab_measures": [
                {"events": [
                    make_tab_event(1, 1, 2, [{"string": 5, "fret": 0}, {"string": 3, "fret": 2}], "Am", "Are you going"),
                    make_tab_event(1, 3, 1, [{"string": 3, "fret": 2}]),
                ]},
                {"events": [
                    make_tab_event(2, 1, 2, [{"string": 6, "fret": 3}, {"string": 2, "fret": 3}], "G", "Scarborough"),
                    make_tab_event(2, 3, 1, [{"string": 5, "fret": 0}, {"string": 2, "fret": 1}], "Am", "Fair"),
                ]},
                {"events": [
                    make_tab_event(3, 1, 2, [{"string": 5, "fret": 3}, {"string": 1, "fret": 0}], "C", "Parsley sage"),
                    make_tab_event(3, 3, 1, [{"string": 4, "fret": 0}, {"string": 2, "fret": 3}], "D", "rosemary"),
                ]},
                {"events": [
                    make_tab_event(4, 1, 3, [{"string": 5, "fret": 0}, {"string": 2, "fret": 1}], "Am", "and thyme"),
                ]},
            ],
        },
        {
            "id": "song_twinkle_uku",
            "title": "小星星 Twinkle Star (尤克里里双栖版)",
            "artist": "18世纪法国传统民谣 (Ah! vous dirai-je, maman)",
            "license": "Public Domain (公有领域民谣)",
            "instrument": "ukulele",
            "tuning_id": "ukulele_standard",
            "tuning_midis": uku_std,
            "original_key": "C",
            "arranged_key": "C",
            "capo": 0,
            "bpm": 96,
            "time_signature": "4/4",
            "beats_per_bar": 4,
            "difficulty": 1,
            "difficulty_label": "零基础首推",
            "has_barre": False,
            "chords": ["C", "F", "G", "Am"],
            "simplified_chords": ["C", "F", "G", "Am"],
            "tags": ["尤克里里专曲", "亲子启蒙", "欢快扫弦"],
            "summary": "专为尤克里里标准 High-G 定弦编配，C-F-G-Am 轻松欢快边弹边唱。",
            "chordpro": """{title: 小星星 (尤克里里版)}
{artist: 传统民谣}
{key: C}
{capo: 0}
{tempo: 96}
{time: 4/4}

{section: 主歌}
[C]一闪一闪[F]亮晶[C]晶  [F]满天[C]都是[G]小星[C]星
[C]挂在[F]天上[C]放光[G]明  [C]好像[F]许多[C]小眼[G]睛
[C]一闪一闪[F]亮晶[C]晶  [F]满天[C]都是[G]小星[C]星""",
            "alphatex": """\\title "Twinkle Twinkle (Ukulele)"
\\tempo 96
.
0.3 0.3 3.2 3.2 | 0.1 0.1 3.2.2 | 1.2 1.2 0.2 0.2 | 2.3 2.3 0.3.2""",
            "tab_measures": [
                {"events": [
                    make_tab_event(1, 1, 1, [{"string": 3, "fret": 0}], "C", "一"),
                    make_tab_event(1, 2, 1, [{"string": 3, "fret": 0}], None, "闪"),
                    make_tab_event(1, 3, 1, [{"string": 2, "fret": 3}], None, "一"),
                    make_tab_event(1, 4, 1, [{"string": 2, "fret": 3}], None, "闪"),
                ]},
                {"events": [
                    make_tab_event(2, 1, 1, [{"string": 1, "fret": 0}], "F", "亮"),
                    make_tab_event(2, 2, 1, [{"string": 1, "fret": 0}], None, "晶"),
                    make_tab_event(2, 3, 2, [{"string": 2, "fret": 3}], "C", "晶"),
                ]},
                {"events": [
                    make_tab_event(3, 1, 1, [{"string": 2, "fret": 1}], "F", "满"),
                    make_tab_event(3, 2, 1, [{"string": 2, "fret": 1}], None, "天"),
                    make_tab_event(3, 3, 1, [{"string": 2, "fret": 0}], "C", "都"),
                    make_tab_event(3, 4, 1, [{"string": 2, "fret": 0}], None, "是"),
                ]},
                {"events": [
                    make_tab_event(4, 1, 1, [{"string": 3, "fret": 2}], "G", "小"),
                    make_tab_event(4, 2, 1, [{"string": 3, "fret": 2}], None, "星"),
                    make_tab_event(4, 3, 2, [{"string": 3, "fret": 0}], "C", "星"),
                ]},
            ],
        },
        {
            "id": "song_auld_lang_syne_dropd",
            "title": "友谊地久天长 (Drop D 低音指弹版)",
            "artist": "苏格兰传统民谣 / Robert Burns (1788)",
            "license": "Public Domain (公有领域苏格兰民谣)",
            "instrument": "guitar",
            "tuning_id": "guitar_drop_d",
            "tuning_midis": g_drop_d,
            "original_key": "D",
            "arranged_key": "D",
            "capo": 0,
            "bpm": 80,
            "time_signature": "4/4",
            "beats_per_bar": 4,
            "difficulty": 3,
            "difficulty_label": "特殊调弦指弹",
            "has_barre": True,
            "chords": ["D", "Bm", "G", "A"],
            "simplified_chords": ["D", "Bm7", "G", "A"],
            "tags": ["Drop D特殊调弦", "浑厚低音指弹", "毕业聚会必弹"],
            "summary": "采用 Drop D 特殊调弦（6弦降至 D2），在阅谱页点击调弦提示可一键联动调音器切换至 Drop D 模式！",
            "chordpro": """{title: 友谊地久天长 Auld Lang Syne (Drop D版)}
{artist: 苏格兰传统民谣}
{key: D}
{capo: 0}
{tempo: 80}
{time: 4/4}

{section: 主歌}
怎能[D]忘记旧日[Bm]朋友  心中[Em]能不怀[A]念
旧日[D]朋友岂能[Bm]相忘  友谊[G]地久[A]天[D]长

{section: 副歌}
我们[D]往日情意[Bm]相投  让我们[G]紧握[A]手
来[D]痛饮一杯[Bm]离别酒  友谊[G]地久[A]天[D]长""",
            "alphatex": """\\title "Auld Lang Syne (Drop D)"
\\tuning D2 A2 D3 G3 B3 E4
\\tempo 80
.
0.6 2.3.2 2.3 | 3.2 2.3 3.2.2 | 2.1 0.1.2 3.2 | 3.2 2.1 5.1.2""",
            "tab_measures": [
                {"events": [
                    make_tab_event(1, 1, 2, [{"string": 6, "fret": 0}, {"string": 3, "fret": 2}, {"string": 1, "fret": 2}], "D", "怎能忘记"),
                    make_tab_event(1, 3, 2, [{"string": 5, "fret": 2}, {"string": 2, "fret": 3}], "Bm", "旧日朋友"),
                ]},
                {"events": [
                    make_tab_event(2, 1, 2, [{"string": 6, "fret": 5}, {"string": 2, "fret": 0}], "G", "心中能不"),
                    make_tab_event(2, 3, 2, [{"string": 5, "fret": 0}, {"string": 2, "fret": 2}], "A", "怀念"),
                ]},
                {"events": [
                    make_tab_event(3, 1, 2, [{"string": 6, "fret": 0}, {"string": 1, "fret": 2}], "D", "友谊地久"),
                    make_tab_event(3, 3, 1, [{"string": 6, "fret": 5}, {"string": 2, "fret": 3}], "G", "天"),
                    make_tab_event(3, 4, 1, [{"string": 5, "fret": 0}, {"string": 2, "fret": 2}], "A", ""),
                ]},
                {"events": [
                    make_tab_event(4, 1, 4, [{"string": 6, "fret": 0}, {"string": 4, "fret": 0}, {"string": 3, "fret": 2}, {"string": 2, "fret": 3}], "D", "长"),
                ]},
            ],
        },
    ]

    songs = []
    (RAW_DIR / "chordpro").mkdir(parents=True, exist_ok=True)
    (RAW_DIR / "alphatex").mkdir(parents=True, exist_ok=True)

    for s in raw_songs:
        derived = generate_stems_and_sync(
            s["tab_measures"], s["bpm"], s["beats_per_bar"], s["tuning_midis"]
        )
        song_obj = {k: v for k, v in s.items() if k != "tuning_midis"}
        song_obj.update(derived)
        songs.append(song_obj)

        # 导出独立 .cho 与 .atex 原始文件存档
        (RAW_DIR / "chordpro" / f"{s['id']}.cho").write_text(s["chordpro"], encoding="utf-8")
        (RAW_DIR / "alphatex" / f"{s['id']}.atex").write_text(s["alphatex"], encoding="utf-8")

    return songs


def main():
    CATALOG_DIR.mkdir(parents=True, exist_ok=True)
    MINIPROGRAM_DATA_DIR.mkdir(parents=True, exist_ok=True)

    tunings = build_tunings()
    chords = build_chords()
    songs = build_songs()

    (CATALOG_DIR / "tunings.json").write_text(json.dumps(tunings, ensure_ascii=False, indent=2), encoding="utf-8")
    (CATALOG_DIR / "chords.json").write_text(json.dumps(chords, ensure_ascii=False, indent=2), encoding="utf-8")
    (CATALOG_DIR / "songs.json").write_text(json.dumps(songs, ensure_ascii=False, indent=2), encoding="utf-8")

    # 生成微信小程序直接 require 的紧凑离线种子库 JS 模块
    mp_bundle = {
        "version": "1.0.0",
        "tunings": tunings,
        "chords": chords,
        "songs": songs,
    }
    js_code = (
        "// 自动生成的合法公版全形态种子曲库与调弦/和弦字典 (由 data/scripts/build_seed_catalog.py 构建)\n"
        "module.exports = " + json.dumps(mp_bundle, ensure_ascii=False) + ";\n"
    )
    mp_out = MINIPROGRAM_DATA_DIR / "seed-catalog.js"
    mp_out.write_text(js_code, encoding="utf-8")

    # 同步输出 Android 原生版内置离线曲库 assets/catalog.json
    android_assets = BASE_DIR.parent / "android-app" / "app" / "src" / "main" / "assets"
    if android_assets.exists():
        (android_assets / "catalog.json").write_text(
            json.dumps(mp_bundle, ensure_ascii=False), encoding="utf-8"
        )

    print(f"[SUCCESS] Built {len(tunings)} tunings, {len(chords)} chords, {len(songs)} multi-modal songs.")
    print(f"[SUCCESS] Mini-program seed bundle size: {mp_out.stat().st_size / 1024:.1f} KB -> {mp_out}")


if __name__ == "__main__":
    main()
