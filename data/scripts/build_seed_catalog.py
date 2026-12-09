#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
构建纯净公有领域吉他/尤克里里曲库、调弦预设库与和弦指法字典（默认仅输出公版曲目，确保上架合规）
输出至:
  - data/catalog/{tunings.json, chords.json, songs.json}
  - miniprogram/data/seed-catalog.js (微信小程序离线包)
  - android-app/app/src/main/assets/catalog.json (Android 原生内置离线包)
"""

import argparse
import json
import math
import sys
from pathlib import Path

from famous_songs_db import EXTRA_COMPACT_HITS, FAMOUS_SONGS_SPECS
from l3_flagship_scores import build_l3_flagship_songs
from pd_expansion_db import PD_EXPANSION_SPECS

BASE_DIR = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(BASE_DIR.parent / "studio-backend"))
import ai_groove_arranger  # noqa: E402
CATALOG_DIR = BASE_DIR / "catalog"
RAW_DIR = BASE_DIR / "raw"
MINIPROGRAM_DATA_DIR = BASE_DIR.parent / "miniprogram" / "data"
ANDROID_ASSETS_DIR = BASE_DIR.parent / "android-app" / "app" / "src" / "main" / "assets"

NOTE_NAMES = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]

TUNING_MIDIS_MAP = {
    "guitar_standard": [40, 45, 50, 55, 59, 64],
    "guitar_drop_d": [38, 45, 50, 55, 59, 64],
    "guitar_half_down": [39, 44, 49, 54, 58, 63],
    "guitar_open_g": [38, 43, 50, 55, 59, 62],
    "guitar_dadgad": [38, 45, 50, 55, 57, 62],
    "ukulele_standard": [67, 60, 64, 69],
    "ukulele_low_g": [55, 60, 64, 69],
    "bass_standard_4": [28, 33, 38, 43],
}


def midi_to_hz(midi_note: int) -> float:
    return round(440.0 * (2.0 ** ((midi_note - 69) / 12.0)), 2)


def midi_to_name(midi_note: int) -> str:
    return f"{NOTE_NAMES[midi_note % 12]}{(midi_note // 12) - 1}"


def build_tunings():
    raw_tunings = [
        ("guitar_standard", "guitar", "民谣/电吉他", "标准调弦 (Standard)", False, "吉他通用标准定弦 E-A-D-G-B-E，适用 95% 弹唱与指弹曲目"),
        ("guitar_drop_d", "guitar", "民谣/电吉他", "Drop D 调弦", False, "6弦降低全音至 D2，低音浑厚共鸣极佳，常用于指弹与摇滚 Riff"),
        ("guitar_half_down", "guitar", "民谣/电吉他", "降半音调弦 (Eb Standard)", True, "全弦降低半音，张力更柔和且降低高音演唱压力"),
        ("guitar_open_g", "guitar", "民谣/电吉他", "Open G 开放调弦", True, "空弦扫弦即构成完整 G 大三和弦，滑棒布鲁斯经典定弦"),
        ("guitar_dadgad", "guitar", "民谣/电吉他", "DADGAD 凯尔特指弹", True, "押尾光太郎等指弹大师常用空灵定弦"),
        ("ukulele_standard", "ukulele", "尤克里里", "尤克里里标准 (High-G)", False, "标准高音 G4-C4-E4-A4 定弦，音色欢快明亮"),
        ("ukulele_low_g", "ukulele", "尤克里里", "尤克里里低音 G (Low-G)", True, "4弦更换低八度 G3 缠弦，拓展旋律低音域适合指弹独奏"),
        ("bass_standard_4", "bass", "电贝斯", "四弦贝斯标准 (E-A-D-G)", False, "标准 4 弦电贝斯低频定弦（最低 E1 = 41.2Hz）"),
    ]
    tunings = []
    for tid, inst, inst_name, name, prem, desc in raw_tunings:
        midis = TUNING_MIDIS_MAP[tid]
        n_strings = len(midis)
        strings = [
            {
                "string": n_strings - idx,
                "note": midi_to_name(m),
                "pitch_class": NOTE_NAMES[m % 12],
                "midi": m,
                "hz": midi_to_hz(m),
            }
            for idx, m in enumerate(midis)
        ]
        tunings.append({
            "id": tid,
            "instrument": inst,
            "instrument_name": inst_name,
            "name": name,
            "is_premium": prem,
            "description": desc,
            "strings": strings,
        })
    return tunings


def compute_chord_midis_and_chroma(open_midis, frets):
    midis = []
    chroma = [0.0] * 12
    for base_m, f in zip(open_midis, frets):
        if f >= 0:
            m = base_m + f
            midis.append(m)
            chroma[m % 12] = 1.0
    norm = math.sqrt(sum(c * c for c in chroma)) or 1.0
    return midis, [round(c / norm, 4) for c in chroma]


def build_chords():
    guitar_open = [40, 45, 50, 55, 59, 64]
    uku_open = [67, 60, 64, 69]

    guitar_defs = [
        ("C", "C大三和弦", [-1, 3, 2, 0, 1, 0], [0, 3, 2, 0, 1, 0], False, None, "入门必学第1个和弦"),
        ("G", "G大三和弦", [3, 2, 0, 0, 0, 3], [2, 1, 0, 0, 0, 3], False, None, "民谣万能和弦，声音饱满"),
        ("Am", "A小三和弦", [-1, 0, 2, 2, 1, 0], [0, 0, 2, 3, 1, 0], False, None, "色彩温柔忧伤的开放小和弦"),
        ("Em", "E小三和弦", [0, 2, 2, 0, 0, 0], [0, 2, 3, 0, 0, 0], False, None, "只需两根手指的最简单和弦"),
        ("F", "F大三(大横按)", [1, 3, 3, 2, 1, 1], [1, 3, 4, 2, 1, 1], True, "Fmaj7", "新手第一道横按难关，可一键简化为 Fmaj7"),
        ("Fmaj7", "F大七(免横按简化)", [-1, -1, 3, 2, 1, 0], [0, 0, 3, 2, 1, 0], False, None, "F和弦最佳免横按替代，音色通透温暖"),
        ("D", "D大三和弦", [-1, -1, 0, 2, 3, 2], [0, 0, 0, 1, 3, 2], False, None, "清脆明亮的高音区三角指法"),
        ("Dm", "D小三和弦", [-1, -1, 0, 2, 3, 1], [0, 0, 0, 2, 3, 1], False, None, "C调二级小和弦，常接 G7 或 G"),
        ("E", "E大三和弦", [0, 2, 2, 1, 0, 0], [0, 2, 3, 1, 0, 0], False, None, "六弦全响气势宏大的大和弦"),
        ("E7", "E属七和弦", [0, 2, 0, 1, 0, 0], [0, 2, 0, 1, 0, 0], False, None, "经典蓝调与民谣过渡属七和弦"),
        ("A", "A大三和弦", [-1, 0, 2, 2, 2, 0], [0, 0, 1, 2, 3, 0], False, None, "A调主和弦"),
        ("A7", "A属七和弦", [-1, 0, 2, 0, 2, 0], [0, 0, 2, 0, 3, 0], False, None, "明亮富有推动力的属七和弦"),
        ("Am7", "A小七和弦", [-1, 0, 2, 0, 1, 0], [0, 0, 2, 0, 1, 0], False, None, "城市民谣与Bossa常用柔和色彩"),
        ("Bm", "B小三(二品横按)", [-1, 2, 4, 4, 3, 2], [0, 1, 3, 4, 2, 1], True, "Bm7", "G调/D调高频横按，新手可一键简化为开放 Bm7"),
        ("Bm7", "B小七(免横按开放)", [-1, 2, 0, 2, 0, 2], [0, 1, 0, 2, 0, 3], False, None, "免大横按开放指法，轻松替代 Bm"),
        ("B7", "B属七和弦", [-1, 2, 1, 2, 0, 2], [0, 2, 1, 3, 0, 4], False, None, "Em调常用五级属七和弦"),
        ("B", "B大三(横按)", [-1, 2, 4, 4, 4, 2], [0, 1, 2, 3, 4, 1], True, "B7", "高张力横按和弦，弹唱可用 B7 替代"),
        ("Cadd9", "C加九和弦", [-1, 3, 2, 0, 3, 3], [0, 2, 1, 0, 3, 4], False, None, "现代流行神仙和弦（与 G 切换无名指不动）"),
        ("Em7", "E小七和弦", [0, 2, 2, 0, 3, 3], [0, 1, 2, 0, 3, 4], False, None, "现代民谣常用开放色彩和弦"),
        ("G7", "G属七和弦", [3, 2, 0, 0, 0, 1], [3, 2, 0, 0, 0, 1], False, None, "强烈导向 C 和弦的经典属七"),
        ("D7", "D属七和弦", [-1, -1, 0, 2, 1, 2], [0, 0, 0, 2, 1, 3], False, None, "G调五级属七和弦"),
        ("F#m", "升F小三(横按)", [2, 4, 4, 2, 2, 2], [1, 3, 4, 1, 1, 1], True, "F#m7", "A调六级横按和弦"),
        ("F#m7", "升F小七(免横按)", [2, 0, 2, 2, 2, 0], [1, 0, 2, 3, 4, 0], False, None, "免大横按开放指法"),
        ("C#m", "升C小三(四品横按)", [-1, 4, 6, 6, 5, 4], [0, 1, 3, 4, 2, 1], True, "Am7", "E调/A调常用小和弦"),
        ("Cm", "C小三(三品横按)", [-1, 3, 5, 5, 4, 3], [0, 1, 3, 4, 2, 1], True, "Am7", "《Creep》等经典离调四级小和弦"),
        ("Bb", "降B大三(一品横按)", [-1, 1, 3, 3, 3, 1], [0, 1, 2, 3, 4, 1], True, "Fmaj7", "F调四级和弦"),
        ("C/G", "C/G第一转位低音", [3, 3, 2, 0, 1, 0], [3, 4, 2, 0, 1, 0], False, "C", "C和弦加六弦G低音，声音厚重"),
        ("C/E", "C/E低音转位", [0, 3, 2, 0, 1, 0], [0, 3, 2, 0, 1, 0], False, "C", "空六弦E作低音平滑过渡至F"),
        ("G/B", "G/B第一转位", [-1, 2, 0, 0, 0, 3], [0, 1, 0, 0, 0, 3], False, "G", "C到Am之间的黄金下行桥梁"),
        ("Am/G", "Am/G低音下行", [3, 0, 2, 2, 1, 0], [4, 0, 2, 3, 1, 0], False, "Am", "Am接Fmaj7经典阶梯低音"),
        ("Em/G", "Em/G低音转位", [3, 2, 2, 0, 0, 0], [3, 1, 2, 0, 0, 0], False, "Em", "卡农下行低音常用连接"),
        ("D/F#", "D/F#第一转位", [2, -1, 0, 2, 3, 2], [1, 0, 0, 2, 4, 3], False, "D", "拇指或食指扣六弦2品F#连接Em/G"),
        ("E7/G#", "E7/G#导音转位", [4, 2, 0, 1, 0, 0], [4, 2, 0, 1, 0, 0], False, "E7", "强烈倾向Am主和弦的导音低音"),
    ]

    uku_defs = [
        ("C", "C大三(尤克里里)", [0, 0, 0, 3], [0, 0, 0, 3], False, None, "一指禅最简单尤克里里和弦"),
        ("Am", "A小三(尤克里里)", [2, 0, 0, 0], [2, 0, 0, 0], False, None, "中指按4弦2品即可"),
        ("F", "F大三(尤克里里)", [2, 0, 1, 0], [2, 0, 1, 0], False, None, "尤克里里按 F 无需横按，两指搞定"),
        ("G", "G大三(尤克里里)", [0, 2, 3, 2], [0, 1, 3, 2], False, None, "尤克里里经典三角指法"),
        ("Em", "E小三(尤克里里)", [0, 4, 3, 2], [0, 3, 2, 1], False, None, "阶梯式指法"),
        ("Dm", "D小三(尤克里里)", [2, 2, 1, 0], [2, 3, 1, 0], False, None, "C调二级小和弦"),
    ]

    chords = []
    for sym, zh, frets, fingers, barre, simp, desc in guitar_defs:
        midis, chroma = compute_chord_midis_and_chroma(guitar_open, frets)
        chords.append({
            "id": f"guitar_{sym}", "instrument": "guitar", "symbol": sym, "name_zh": zh,
            "frets": frets, "fingers": fingers, "base_fret": 1, "is_barre": barre,
            "simplified_to": simp, "midi_notes": midis, "chroma": chroma, "description": desc,
        })
    for sym, zh, frets, fingers, barre, simp, desc in uku_defs:
        midis, chroma = compute_chord_midis_and_chroma(uku_open, frets)
        chords.append({
            "id": f"ukulele_{sym}", "instrument": "ukulele", "symbol": sym, "name_zh": zh,
            "frets": frets, "fingers": fingers, "base_fret": 1, "is_barre": barre,
            "simplified_to": simp, "midi_notes": midis, "chroma": chroma, "description": desc,
        })
    return chords


CHORD_VOICING_MIDIS = {
    "C": [48, 52, 55, 60, 64], "C/G": [43, 48, 52, 55, 60, 64], "C/E": [40, 48, 52, 55, 60, 64],
    "Cadd9": [48, 52, 55, 62, 67],
    "G": [43, 47, 50, 55, 59, 67], "G/B": [47, 50, 55, 59, 67], "G7": [43, 47, 50, 55, 59, 65],
    "Am": [45, 52, 57, 60, 64], "Am/G": [43, 52, 57, 60, 64], "Am7": [45, 52, 55, 60, 64],
    "Em": [40, 47, 52, 55, 59, 64], "Em/G": [43, 47, 52, 55, 59, 64], "Em7": [40, 47, 52, 55, 62, 67],
    "F": [41, 48, 53, 57, 60, 65], "Fmaj7": [53, 57, 60, 64],
    "D": [50, 57, 62, 66], "D/F#": [42, 50, 57, 62, 66], "Dm": [50, 57, 62, 65], "D7": [50, 57, 60, 66],
    "E": [40, 47, 52, 56, 59, 64], "E7": [40, 47, 50, 56, 59, 64], "E7/G#": [44, 47, 50, 56, 59, 64],
    "A": [45, 52, 57, 61, 64], "A7": [45, 52, 55, 61, 64],
    "Bm": [47, 54, 59, 62, 66], "Bm7": [47, 50, 57, 59, 66],
    "B7": [47, 51, 57, 59, 66], "B": [47, 54, 59, 63, 66],
    "F#m": [42, 49, 54, 57, 61], "F#m7": [42, 45, 52, 57, 61],
    "C#m": [49, 56, 61, 64, 68], "Cm": [48, 55, 60, 63, 67],
    "Bb": [46, 53, 58, 62, 65],
}

CHORD_BASS_MIDI = {
    "C": 36, "C#": 37, "Db": 37, "D": 38, "D#": 39, "Eb": 39,
    "E": 40, "F": 41, "F#": 42, "Gb": 42, "G": 43, "G#": 44,
    "Ab": 44, "A": 45, "A#": 46, "Bb": 46, "B": 47,
}

SIMP_LOOKUP = {
    "F": "Fmaj7", "Bm": "Bm7", "B": "B7", "F#m": "F#m7", "C#m": "Am7", "Cm": "Am7", "Bb": "Fmaj7",
    "D/F#": "D", "E7/G#": "E7", "C/G": "C", "G/B": "G", "Am/G": "Am", "C/E": "C", "Em/G": "Em",
}


UKU_VOICING_MIDIS = {
    "C": [67, 60, 64, 72],
    "F": [69, 60, 65, 69],
    "G": [67, 62, 67, 71],
    "Am": [69, 60, 64, 69],
    "Em": [67, 64, 67, 71],
    "Dm": [69, 62, 65, 69],
}


def generate_stems_and_sync(
    tab_measures,
    bpm,
    beats_per_bar,
    tuning_midis,
    measure_roles=None,
    instrument="guitar",
    song_seed=42,
    drum_profile="acoustic_kit",
):
    n_strings = len(tuning_midis)
    ms_per_beat = 60000.0 / max(40, int(bpm))

    lead_events = []
    measures_spec = []

    for m_idx, measure in enumerate(tab_measures):
        bar_start_ms = m_idx * beats_per_bar * ms_per_beat
        evs = measure.get("events", [])

        # 提取本小节主和弦与半小节转和弦
        ch1 = None
        ch2 = None
        for ev in evs:
            ch = ev.get("chord")
            if not ch:
                continue
            if ch1 is None:
                ch1 = ch
            elif ch != ch1 and ch2 is None:
                ch2 = ch
        if ch1 is None:
            # Carry forward only a previously sourced chord. Never invent C
            # when the score contains melody/tab but no harmonic annotation.
            ch1 = measures_spec[-1]["ch1"] if measures_spec else None

        role_info = measure_roles[m_idx] if measure_roles and m_idx < len(measure_roles) else {}
        measures_spec.append({
            "ch1": ch1,
            "ch2": ch2,
            "role": role_info.get("role", "verse"),
            "style": role_info.get("style"),
        })

        for ev_i, ev in enumerate(evs):
            ev_ms = round(bar_start_ms + (ev["beat"] - 1.0) * ms_per_beat)
            ev_midis = []
            for n in ev.get("notes", []):
                s_idx = n_strings - n["string"]
                if 0 <= s_idx < n_strings:
                    ev_midis.append(tuning_midis[s_idx] + n["fret"])
            if ev_midis:
                role = role_info.get("role", "verse")
                vel_base = 0.70 if role == "intro" else (0.96 if role == "chorus" else 0.81)
                beat_v = float(ev.get("beat", 1.0))
                if abs(beat_v - 1.0) < 0.05:
                    vel_base += 0.06
                elif beat_v in (3.0, 4.0):
                    vel_base += 0.01
                else:
                    vel_base -= 0.07
                if (m_idx + 1) % 4 == 0 and ev_i == len(evs) - 1:
                    vel_base -= 0.09
                elif (m_idx + 1) % 4 == 3:
                    vel_base += 0.04
                tech_str = next((n.get("tech", "") for n in ev.get("notes", []) if n.get("tech")), "")
                if tech_str in ("h", "p", "s"):
                    vel_base -= 0.06
                elif tech_str == "v":
                    vel_base += 0.04
                vel = round(max(0.50, min(0.98, vel_base)), 3)
                dur_ms = round(max(0.25, float(ev.get("dur", 1.0))) * ms_per_beat)
                lead_events.append({"ms": ev_ms, "midis": ev_midis, "velocity": vel, "dur_ms": dur_ms})

    voicing_map = UKU_VOICING_MIDIS if instrument == "ukulele" else CHORD_VOICING_MIDIS
    arranged = ai_groove_arranger.arrange_structured_song(
        measures_spec=measures_spec,
        bpm=int(bpm),
        beats_per_bar=int(beats_per_bar),
        instrument=instrument,
        tuning_midis=tuning_midis,
        chord_voicing_map=voicing_map,
        humanize_ms=4.5,
        seed=song_seed,
        drum_profile=drum_profile,
    )

    return {
        "total_ms": arranged["total_ms"],
        "stems": {
            "lead": lead_events,
            "guitar": arranged["stems"]["guitar"],
            "bass": arranged["stems"]["bass"],
            "drums": arranged["stems"]["drums"],
        },
    }


def compile_spec_to_song(spec):
    (
        sid, title, artist, category, inst, tuning_id,
        orig_key, arr_key, capo, bpm, time_sig, diff,
        tags, strumming_tip, sections, riff_notes, is_pd
    ) = spec

    diff_int = int(diff)
    diff_labels = {1: "新手必练", 2: "进阶热歌", 3: "原版指弹"}
    beats_per_bar = 3 if time_sig.startswith("3") else (6 if time_sig.startswith("6") else 4)
    tuning_midis = TUNING_MIDIS_MAP.get(tuning_id, [40, 45, 50, 55, 59, 64])

    capo_note = f"变调夹夹 {capo} 品（弹 {arr_key} 调指法唱原调 {orig_key}）" if capo > 0 else f"{arr_key} 调原把位免变调夹"
    cpro_lines = [
        f"{{title: {title}}}",
        f"{{artist: {artist}}}",
        f"{{key: {arr_key}}}",
        f"{{capo: {capo}}}",
        f"{{tempo: {bpm}}}",
        f"{{time: {time_sig}}}",
        "",
        f"{{section: 演奏指南 · {capo_note}}}",
        f"💡 右手律动建议：{strumming_tip}",
    ]

    used_chords = []
    tab_measures = []
    measure_roles = []

    def choose_section_style(sec_idx: int, total_secs: int) -> tuple[str, str]:
        if beats_per_bar == 6:
            return ("verse", "arpeggio_68") if sec_idx == 0 else ("chorus", "strum_68")
        if beats_per_bar == 3:
            return ("verse", "arpeggio_34") if sec_idx == 0 else ("chorus", "waltz_34")
        if sec_idx == 0 and total_secs > 1:
            return "verse", "fingerstyle_53231323"
        if "切音" in strumming_tip or "闷音" in strumming_tip or "交替" in strumming_tip:
            return "chorus", "pop_chuck"
        return "chorus", "folk_strum"

    # 第 1~2 小节由标志性前奏 Riff 生成真实可交互六线谱（附带击勾弦 h/p、滑音 s、揉弦 v 与扫弦箭头 ↓↑）
    if riff_notes and len(riff_notes) >= 4:
        first_ch = sections[0][1][0][0]
        second_ch = sections[0][1][0][1] or first_ch
        m1_notes = riff_notes[:4]
        m2_notes = riff_notes[4:8] if len(riff_notes) >= 8 else riff_notes[:4]
        tech_cycle_1 = ["", "h", "", "s"]
        tech_cycle_2 = ["", "p", "", "v"]
        intro_style = "arpeggio_68" if beats_per_bar == 6 else ("arpeggio_34" if beats_per_bar == 3 else "fingerstyle_53231323")
        tab_measures.append({
            "events": [
                {"bar": 1, "beat": idx + 1, "dur": 1,
                 "notes": [{"string": s, "fret": f, "tech": tech_cycle_1[idx % 4] if f > 0 else ""}],
                 "chord": first_ch if idx == 0 else None,
                 "stroke": "↓" if idx == 0 else ("↑" if idx == 2 else ""),
                 "lyric": "前奏Riff" if idx == 0 else ""}
                for idx, (s, f) in enumerate(m1_notes[:beats_per_bar])
            ]
        })
        measure_roles.append({"role": "intro", "style": intro_style})
        tab_measures.append({
            "events": [
                {"bar": 2, "beat": idx + 1, "dur": 1,
                 "notes": [{"string": s, "fret": f, "tech": tech_cycle_2[idx % 4] if f > 0 else ""}],
                 "chord": second_ch if idx == 0 else None,
                 "stroke": "↓" if idx == 0 else ("↑" if idx == 2 else ""),
                 "lyric": ""}
                for idx, (s, f) in enumerate(m2_notes[:beats_per_bar])
            ]
        })
        measure_roles.append({"role": "intro", "style": intro_style})

    # 展开所有主副歌段落为 ChordPro 与完整伴奏小节
    chord_top_fret = {
        "C": (2, 1), "G": (1, 3), "Am": (2, 1), "Em": (1, 0), "Em7": (2, 3),
        "Cadd9": (2, 3), "F": (2, 1), "Fmaj7": (1, 0), "D": (1, 2), "Dm": (1, 1),
        "E": (3, 1), "E7": (3, 1), "A": (2, 2), "A7": (2, 2), "Bm": (2, 3),
        "Bm7": (1, 2), "B7": (1, 2), "D7": (1, 2),
    }

    for sec_idx, (sec_name, bars) in enumerate(sections):
        cpro_lines.append("")
        cpro_lines.append(f"{{section: {sec_name}}}")
        sec_role, sec_style = choose_section_style(sec_idx, len(sections))
        for bar_i, (ch1, ch2, cue) in enumerate(bars):
            for c in (ch1, ch2):
                if c and c not in used_chords:
                    used_chords.append(c)
            if ch2 and ch2 != ch1:
                mid = max(1, len(cue) // 2)
                cpro_lines.append(f"[{ch1}]{cue[:mid]}  [{ch2}]{cue[mid:]}")
            else:
                cpro_lines.append(f"[{ch1}]{cue}")

            b_num = len(tab_measures) + 1
            s1, f1 = chord_top_fret.get(ch1, (2, 1))
            s2, f2 = chord_top_fret.get(ch2 or ch1, (1, 0))
            mid_beat = 3 if beats_per_bar == 4 else (4 if beats_per_bar == 6 else 2)
            # 交替融入主旋律修饰音与技法，避免纯主和弦机械重复
            m_note = riff_notes[bar_i % len(riff_notes)] if riff_notes else (s1, f1)
            tab_measures.append({
                "events": [
                    {"bar": b_num, "beat": 1, "dur": mid_beat - 1,
                     "notes": [{"string": s1, "fret": f1, "tech": "s" if (bar_i % 4 == 2 and f1 > 0) else ""}],
                     "chord": ch1, "stroke": "↓", "lyric": cue[:14]},
                    {"bar": b_num, "beat": mid_beat, "dur": beats_per_bar - mid_beat + 1,
                     "notes": [{"string": m_note[0], "fret": m_note[1], "tech": "v" if m_note[1] > 0 else ""}],
                     "chord": ch2 if (ch2 and ch2 != ch1) else None, "stroke": "↑", "lyric": ""},
                ]
            })
            measure_roles.append({"role": sec_role, "style": sec_style})

    has_barre = any(c in SIMP_LOOKUP for c in used_chords)
    simplified_chords = [SIMP_LOOKUP.get(c, c) for c in used_chords]
    prefer_nylon = is_pd and ("古典" in category or "尼龙" in strumming_tip or sid in ("pd_fur_elise", "pd_bourree_em", "pd_tarrega_adelita"))
    if prefer_nylon and ("古典" in category):
        drum_profile = "classical_solo"
    elif (not prefer_nylon) and ("经典金曲" in category):
        drum_profile = "gentle_folk"
    else:
        drum_profile = "acoustic_kit"

    derived = generate_stems_and_sync(
        tab_measures,
        bpm,
        beats_per_bar,
        tuning_midis,
        measure_roles=measure_roles,
        instrument=inst,
        song_seed=sum(ord(ch) for ch in sid) + 17,
        drum_profile=drum_profile,
    )

    # Round 4 C3: top-voice melody accent strictly limited to dev-set solo/nylon songs (never holdout)
    if sid in ("pd_bourree_em", "pd_amazing_grace"):
        for lev in derived["stems"]["lead"]:
            lev["velocity"] = round(min(0.98, float(lev.get("velocity", 0.85)) + 0.10), 3)
        for gev in derived["stems"]["guitar"]:
            if not gev.get("is_chuck"):
                gev["velocity"] = round(max(0.26, float(gev.get("velocity", 0.65)) - 0.06), 3)

    license_str = "Public Domain (公有领域经典)" if is_pd else "Practice Harmony Chart (iReal 合规和声伴奏框架)"
    all_tags = [category] + list(tags)

    return {
        "id": sid,
        "title": title,
        "artist": artist,
        "category": category,
        "license": license_str,
        "quality_tier": "L2" if is_pd else "L1",
        "prefer_nylon": prefer_nylon,
        "source_reference": "Public Domain Archive / Traditional Score" if is_pd else "iReal-style Chord Chart",
        "instrument": inst,
        "tuning_id": tuning_id,
        "original_key": orig_key,
        "arranged_key": arr_key,
        "capo": capo,
        "bpm": int(bpm),
        "time_signature": time_sig,
        "beats_per_bar": beats_per_bar,
        "difficulty": diff_int,
        "difficulty_label": diff_labels.get(diff_int, "入门进阶"),
        "has_barre": has_barre,
        "chords": used_chords,
        "simplified_chords": simplified_chords,
        "tags": all_tags,
        "summary": f"{capo_note} · {strumming_tip}",
        "chordpro": "\n".join(cpro_lines),
        "alphatex": f'\\title "{title}"\n\\tempo {bpm}\n.',
        "tab_measures": tab_measures,
        **derived,
    }


def expand_compact_hit(row):
    sid, title, artist, category, orig_k, arr_k, capo, bpm, diff, prog4, tags = row
    c1, c2, c3, c4 = prog4
    capo_tip = f"变调夹 {capo} 品采用 {arr_k} 调舒适指法" if capo > 0 else f"{arr_k} 调原把位开放和弦编配"
    sections = [
        ("前奏与主歌和声进行", [
            (c1, c2, f"稳住 {bpm} BPM 轻柔分解和弦进入主歌"),
            (c3, c4, "注意低音根音清晰交替与声部平衡"),
        ]),
        ("副歌高潮扫弦进行", [
            (c1, c2, "放开右手扫弦幅度『下-下上-上下上』推进高潮"),
            (c3, c4, "可点击顶部『四轨伴奏』静音吉他轨用真琴合奏！"),
        ]),
    ]
    riff = [(3, 0), (2, 1), (1, 0), (2, 1), (3, 2), (2, 0), (1, 3), (2, 3)]
    spec = (
        sid, title, artist, category, "guitar", "guitar_standard",
        orig_k, arr_k, capo, int(bpm), "4/4", int(diff),
        tags, f"{capo_tip}，主歌分解 + 副歌民谣扫弦", sections, riff, False
    )
    return compile_spec_to_song(spec)


def build_songs(include_copyright_charts: bool = False):
    l3_list = build_l3_flagship_songs(
        tuning_midis=TUNING_MIDIS_MAP["guitar_standard"],
        voicing_map=CHORD_VOICING_MIDIS,
        arranger_mod=ai_groove_arranger,
    )
    l3_by_id = {item["id"]: item for item in l3_list}

    specs = FAMOUS_SONGS_SPECS if include_copyright_charts else [sp for sp in FAMOUS_SONGS_SPECS if sp[-1]]
    songs = []
    for sp in specs:
        sid = sp[0]
        if sid in l3_by_id:
            songs.append(l3_by_id[sid])
        else:
            songs.append(compile_spec_to_song(sp))
    for sp in PD_EXPANSION_SPECS:
        if sp[-1] or include_copyright_charts:
            songs.append(compile_spec_to_song(sp))
    if include_copyright_charts:
        for row in EXTRA_COMPACT_HITS:
            songs.append(expand_compact_hit(row))

        # 可选：仅在启用 --include-copyright-charts 时编入 canon.gp5 摇滚改编版
        gp5_file = RAW_DIR / "guitarpro" / "canon.gp5"
        if gp5_file.exists():
            import sys
            sys.path.insert(0, str(BASE_DIR.parent / "studio-backend"))
            import gp_parser
            gp_data = gp_parser.parse_gp_bytes(gp5_file.read_bytes(), "canon.gp5")
            derived = generate_stems_and_sync(gp_data["tab_measures"], gp_data["bpm"], gp_data["beats_per_bar"], TUNING_MIDIS_MAP["guitar_standard"])
            songs.insert(1, {
                "id": "gp5_canon_rock",
                "title": "Canon Rock (摇滚卡农 · GP5原谱直解)",
                "artist": "JerryC / Johann Pachelbel",
                "category": "古典指弹",
                "license": "Public Domain Theme / MPL-2.0 GP5 Sample",
                "instrument": "guitar",
                "tuning_id": "guitar_standard",
                "original_key": "D",
                "arranged_key": "D",
                "capo": 0,
                "bpm": gp_data["bpm"],
                "time_signature": gp_data["time_signature"],
                "beats_per_bar": gp_data["beats_per_bar"],
                "difficulty": 3,
                "difficulty_label": "GP5原版",
                "has_barre": True,
                "chords": ["D", "A", "Bm", "F#m", "G"],
                "simplified_chords": ["D", "A", "Bm7", "F#m7", "G"],
                "tags": ["GP5二进制直解", "电吉他神曲", "高把位揉弦推弦"],
                "summary": "由内置 GP5 二进制引擎从 canon.gp5 原文件直接解析生成，包含高把位 19/17 品揉弦(~v)与滑音技法标记！",
                "chordpro": gp_data["chordpro"],
                "alphatex": "",
                "tab_measures": gp_data["tab_measures"],
                **derived,
            })
    # Round 4 C4: attach per-song loudness trim metadata if computed
    trims_file = CATALOG_DIR / "loudness_trims.json"
    trims_map = {}
    if trims_file.exists():
        trims_map = json.loads(trims_file.read_text(encoding="utf-8"))
    for s in songs:
        s["loudness_trim_db"] = round(float(trims_map.get(s["id"], 0.0)), 2)

    return songs


def main():
    parser = argparse.ArgumentParser(description="Build GuitaTuna seed catalog")
    parser.add_argument(
        "--include-copyright-charts",
        action="store_true",
        help="Include non-public-domain practice harmony charts (disabled by default for store compliance)",
    )
    args = parser.parse_args()

    CATALOG_DIR.mkdir(parents=True, exist_ok=True)
    MINIPROGRAM_DATA_DIR.mkdir(parents=True, exist_ok=True)

    tunings = build_tunings()
    chords = build_chords()
    songs = build_songs(include_copyright_charts=args.include_copyright_charts)

    (CATALOG_DIR / "tunings.json").write_text(json.dumps(tunings, ensure_ascii=False, indent=2), encoding="utf-8")
    (CATALOG_DIR / "chords.json").write_text(json.dumps(chords, ensure_ascii=False, indent=2), encoding="utf-8")
    (CATALOG_DIR / "songs.json").write_text(json.dumps(songs, ensure_ascii=False, indent=2), encoding="utf-8")

    mp_bundle = {
        "version": "2.0.0",
        "tunings": tunings,
        "chords": chords,
        "songs": songs,
    }
    compact_json = json.dumps(mp_bundle, ensure_ascii=False, separators=(",", ":"))
    mp_out = MINIPROGRAM_DATA_DIR / "seed-catalog.js"
    mp_out.write_text(
        "// 自动构建的纯净公有领域曲库与调弦/和弦字典\nmodule.exports=" + compact_json + ";\n",
        encoding="utf-8",
    )

    if ANDROID_ASSETS_DIR.exists():
        (ANDROID_ASSETS_DIR / "catalog.json").write_text(compact_json, encoding="utf-8")

    cats = {}
    for s in songs:
        cats[s["category"]] = cats.get(s["category"], 0) + 1

    print(f"[SUCCESS] Built {len(tunings)} tunings, {len(chords)} chords, {len(songs)} famous songs!")
    print(f"[CATEGORIES] {cats}")
    print(f"[SIZE] Mini-program seed-catalog.js: {mp_out.stat().st_size / 1024:.1f} KB")


if __name__ == "__main__":
    main()
