#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
AI 人性化扫弦与律动编排器 (AI Groove Arranger)
服务于阶段 2/3 自动人性化编配与自动扫弦律动生成：
- 支持 folk_strum / pop_chuck / fingerstyle_53231323 / waltz_34 四种吉他演奏织体；
- 生成微时差偏移（Micro-timing）、强弱拍力度动态曲线、上下扫交替、闷音切音（Chuck）及第 4/8 小节加花（Fill-in）；
- 输出兼容 SongItem stems 与 GPL1 编曲规格的结构化事件。
"""

from __future__ import annotations

import random
from typing import Any, Dict, List

CHORD_MIDI_MAP: Dict[str, List[int]] = {
    "C": [48, 52, 55, 60, 64],
    "G": [43, 47, 50, 55, 59, 67],
    "Am": [45, 52, 57, 60, 64],
    "Em": [40, 47, 52, 55, 59, 64],
    "F": [41, 48, 53, 57, 60, 65],
    "Fmaj7": [53, 57, 60, 64],
    "D": [50, 57, 62, 66],
    "Dm": [50, 57, 62, 65],
    "D7": [50, 57, 60, 66],
    "E": [40, 47, 52, 56, 59, 64],
    "E7": [40, 47, 50, 56, 59, 64],
    "A": [45, 52, 57, 61, 64],
    "A7": [45, 52, 55, 61, 64],
    "Am7": [45, 52, 55, 60, 64],
    "Bm": [47, 54, 59, 62, 66],
    "Bm7": [47, 50, 57, 59, 66],
    "B7": [47, 51, 57, 59, 66],
    "Cadd9": [48, 52, 55, 62, 67],
    "Em7": [40, 47, 52, 55, 62, 67],
    "G7": [43, 47, 50, 55, 59, 65],
}

SUPPORTED_STYLES = (
    "folk_strum",
    "pop_chuck",
    "fingerstyle_53231323",
    "waltz_34",
    "arpeggio_34",
    "romance_triplet_34",
    "arpeggio_68",
    "strum_68",
)

CHORD_BASS_MIDI_MAP: Dict[str, int] = {
    "C": 36, "C#": 37, "Db": 37, "D": 38, "D#": 39, "Eb": 39,
    "E": 40, "F": 41, "F#": 42, "Gb": 42, "G": 43, "G#": 44,
    "Ab": 44, "A": 45, "A#": 46, "Bb": 46, "B": 47,
}


def _chord_bass_midi(sym: str) -> int:
    s = sym.strip()
    if not s:
        return 36
    if "/" in s:
        _, bass_part = s.split("/", 1)
        bass_part = bass_part.strip()
        if bass_part:
            root = bass_part[:2] if len(bass_part) > 1 and bass_part[1] in ("#", "b") else bass_part[:1]
            if root in CHORD_BASS_MIDI_MAP:
                return CHORD_BASS_MIDI_MAP[root]
    root = s[:2] if len(s) > 1 and s[1] in ("#", "b") else s[:1]
    return CHORD_BASS_MIDI_MAP.get(root, 36)


def _chord_midis(sym: str) -> List[int]:
    s = sym.strip()
    if s in CHORD_MIDI_MAP:
        return list(CHORD_MIDI_MAP[s])
    if "/" in s:
        base, _ = s.split("/", 1)
        base = base.strip()
        if base in CHORD_MIDI_MAP:
            return list(CHORD_MIDI_MAP[base])
    return list(CHORD_MIDI_MAP.get(s, [48, 52, 55, 60, 64]))


def generate_humanized_groove(
    chords: List[str],
    bpm: int = 84,
    beats_per_bar: int = 4,
    style: str = "folk_strum",
    humanize_ms: float = 5.0,
    seed: int = 42,
) -> Dict[str, Any]:
    """
    为和弦序列生成带微时差、力度曲线与律动加花的吉他/贝斯/鼓四轨结构化伴奏事件。
    """
    clean_chords = [c.strip() for c in chords if c.strip()] or ["C", "G", "Am", "Fmaj7"]
    bpm = int(max(40, min(220, bpm)))
    if style in ("waltz_34", "arpeggio_34", "romance_triplet_34"):
        beats_per_bar = 3
    elif style in ("arpeggio_68", "strum_68"):
        beats_per_bar = 6
    else:
        beats_per_bar = int(max(2, min(6, beats_per_bar)))

    if style not in SUPPORTED_STYLES:
        style = "folk_strum"

    rng = random.Random(seed)
    ms_per_beat = 60000.0 / float(bpm)
    guitar_events: List[Dict[str, Any]] = []
    bass_events: List[Dict[str, Any]] = []
    drum_events: List[Dict[str, Any]] = []

    for bar_idx, chord_sym in enumerate(clean_chords):
        bar_start_ms = bar_idx * beats_per_bar * ms_per_beat
        midis = _chord_midis(chord_sym)
        bass_midi = max(28, midis[0] - 12)
        is_turnaround = (bar_idx + 1) % 4 == 0

        # 贝斯轨：第1拍扎实根音，4/4 拍第3拍补五度或经过音
        bass_events.append({
            "ms": round(bar_start_ms + rng.uniform(-humanize_ms * 0.4, humanize_ms * 0.4), 1),
            "midi": bass_midi,
            "velocity": round(0.92 + rng.uniform(-0.04, 0.04), 3),
        })
        if beats_per_bar >= 4:
            passing = bass_midi + 7 if not is_turnaround else bass_midi + 5
            bass_events.append({
                "ms": round(bar_start_ms + 2.0 * ms_per_beat + rng.uniform(-humanize_ms * 0.4, humanize_ms * 0.4), 1),
                "midi": passing,
                "velocity": round(0.76 + rng.uniform(-0.05, 0.05), 3),
            })

        # 鼓组轨（支持第4/8小节末尾加花 Fill-in）
        for b in range(beats_per_bar):
            b_ms = bar_start_ms + b * ms_per_beat
            if beats_per_bar == 3:
                d_type = "kick" if b == 0 else "hihat"
            else:
                d_type = "kick" if b == 0 else ("snare" if b == 2 else "hihat")
            drum_events.append({
                "ms": round(max(0.0, b_ms + rng.uniform(-humanize_ms * 0.35, humanize_ms * 0.35)), 1),
                "type": d_type,
                "velocity": round(0.95 if b == 0 else 0.72, 3),
            })
            if is_turnaround and b == beats_per_bar - 1:
                drum_events.append({
                    "ms": round(b_ms + 0.5 * ms_per_beat, 1),
                    "type": "rim",
                    "velocity": 0.68,
                })

        # 吉他织体
        if style == "folk_strum":
            # 黄金四拍下 - 下上 - 空上 - 下上
            pattern = [
                (0.0, False, False, 0.96),
                (1.0, False, False, 0.78),
                (1.5, True, False, 0.64),
                (2.5, True, False, 0.68),
                (3.0, False, False, 0.82),
                (3.5, True, False, 0.62),
            ]
        elif style == "pop_chuck":
            # 流行拍弦切音律动
            pattern = [
                (0.0, False, False, 0.96),
                (1.0, False, True, 0.56),   # Chuck
                (1.5, True, False, 0.70),
                (2.5, True, False, 0.66),
                (3.0, False, True, 0.58),   # Chuck
                (3.5, True, False, 0.68),
            ]
        elif style == "waltz_34":
            pattern = [
                (0.0, False, False, 0.94),
                (1.0, True, False, 0.60),
                (2.0, True, False, 0.56),
            ]
        else:
            # fingerstyle_53231323 分解指弹
            root_note = midis[0]
            hi = midis[-3:] if len(midis) >= 3 else midis
            arp_seq = [
                (0.0, [root_note], 0.92),
                (0.5, [hi[0]], 0.72),
                (1.0, [hi[min(1, len(hi) - 1)]], 0.75),
                (1.5, [hi[0]], 0.68),
                (2.0, [hi[-1]], 0.82),
                (2.5, [hi[0]], 0.70),
                (3.0, [hi[min(1, len(hi) - 1)]], 0.74),
                (3.5, [hi[0]], 0.66),
            ]
            for beat_off, notes, vel in arp_seq:
                if beat_off >= beats_per_bar:
                    continue
                jitter = rng.uniform(-humanize_ms, humanize_ms)
                ev_ms = max(0.0, bar_start_ms + beat_off * ms_per_beat + jitter)
                guitar_events.append({
                    "ms": round(ev_ms, 1),
                    "chord": chord_sym,
                    "midis": notes,
                    "upstroke": False,
                    "is_chuck": False,
                    "articulation": "none",
                    "velocity": round(max(0.25, min(1.0, vel + rng.uniform(-0.06, 0.06))), 3),
                    "micro_timing_ms": round(jitter, 2),
                })
            continue

        for beat_off, upstroke, is_chuck, vel in pattern:
            if beat_off >= beats_per_bar:
                continue
            jitter = rng.uniform(-humanize_ms, humanize_ms)
            ev_ms = max(0.0, bar_start_ms + beat_off * ms_per_beat + jitter)
            notes = [] if is_chuck else (midis[-4:] if upstroke and len(midis) > 4 else midis)
            guitar_events.append({
                "ms": round(ev_ms, 1),
                "chord": chord_sym,
                "midis": notes,
                "upstroke": upstroke,
                "is_chuck": is_chuck,
                "articulation": "chuck" if is_chuck else ("upstroke" if upstroke else "none"),
                "velocity": round(max(0.25, min(1.0, vel + rng.uniform(-0.06, 0.06))), 3),
                "micro_timing_ms": round(jitter, 2),
            })

        # 第4/8小节末尾补充过渡扫弦加花
        if is_turnaround and beats_per_bar >= 4:
            fill_ms = bar_start_ms + 3.75 * ms_per_beat + rng.uniform(-2.0, 2.0)
            guitar_events.append({
                "ms": round(fill_ms, 1),
                "chord": chord_sym,
                "midis": midis[-3:],
                "upstroke": True,
                "is_chuck": False,
                "articulation": "upstroke",
                "velocity": 0.58,
                "micro_timing_ms": 0.0,
                "is_fill": True,
            })

    total_ms = int(round(len(clean_chords) * beats_per_bar * ms_per_beat))
    return {
        "style": style,
        "bpm": bpm,
        "beats_per_bar": beats_per_bar,
        "total_ms": total_ms,
        "chords": clean_chords,
        "stems": {
            "guitar": sorted(guitar_events, key=lambda x: x["ms"]),
            "bass": sorted(bass_events, key=lambda x: x["ms"]),
            "drums": sorted(drum_events, key=lambda x: x["ms"]),
        },
        "engine_license": "Clean-Room MIT",
    }


def arrange_structured_song(
    measures_spec: List[Dict[str, Any]],
    bpm: int = 84,
    beats_per_bar: int = 4,
    instrument: str = "guitar",
    tuning_midis: List[int] | None = None,
    chord_voicing_map: Dict[str, List[int]] | None = None,
    humanize_ms: float = 4.5,
    seed: int = 42,
    drum_profile: str = "acoustic_kit",
) -> Dict[str, Any]:
    """
    面向完整多段落歌曲的 AI 人性化编曲器：
    - 支持斜杠转位和弦 (Slash Chords, e.g. C/G, G/B, D/F#) 与经过音贝斯覆盖 (bass_notes)
    - 支持每小节双和弦切换（如 4/4 第1拍+第3拍、3/4 第1拍+第2拍、6/8 第1拍+第4拍）
    - 支持段落动态弧线（intro / verse / chorus）与 4/4、3/4、6/8 专属扫弦/分解织体
    - 支持 drum_profile: classical_solo / gentle_folk / acoustic_kit（含 Crash/Ride/OpenHiHat 动态）
    """
    bpm = int(max(40, min(220, bpm)))
    beats_per_bar = int(max(2, min(6, beats_per_bar)))
    rng = random.Random(seed)
    ms_per_beat = 60000.0 / float(bpm)
    voicing_db = chord_voicing_map or CHORD_MIDI_MAP

    def lookup_voicing(sym: str) -> List[int]:
        s = sym.strip()
        if s in voicing_db:
            return list(voicing_db[s])
        if "/" in s:
            base, _ = s.split("/", 1)
            base = base.strip()
            if base in voicing_db:
                return list(voicing_db[base])
        return _chord_midis(s)

    guitar_events: List[Dict[str, Any]] = []
    bass_events: List[Dict[str, Any]] = []
    drum_events: List[Dict[str, Any]] = []

    mid_beat_off = 2.0 if beats_per_bar == 4 else (3.0 if beats_per_bar == 6 else 1.0)
    is_drop_d = bool(tuning_midis and len(tuning_midis) == 6 and tuning_midis[0] == 38)
    prev_role = ""

    for bar_idx, mspec in enumerate(measures_spec):
        bar_start_ms = bar_idx * beats_per_bar * ms_per_beat
        source_ch1 = mspec.get("ch1")
        if not isinstance(source_ch1, str) or not source_ch1.strip():
            # A bar without source harmony must not synthesize a C accompaniment.
            # Skip backing/drums for this bar; source lead events remain in the caller.
            continue
        ch1 = source_ch1.strip()
        ch2 = mspec.get("ch2")
        ch2 = ch2.strip() if isinstance(ch2, str) and ch2.strip() else None
        if ch2 == ch1:
            ch2 = None
        role = mspec.get("role", "verse")
        entering_chorus = (role == "chorus" and prev_role != "chorus")
        prev_role = role
        style = mspec.get("style") or (
            "arpeggio_68" if beats_per_bar == 6 else ("arpeggio_34" if beats_per_bar == 3 else "folk_strum")
        )
        is_turnaround = (bar_idx + 1) % 4 == 0
        base_dyn = 0.62 if role == "intro" else (0.78 if role == "verse" else 1.00)
        bar_phrase = (0.95 + 0.03 * (bar_idx % 4)) if (bar_idx % 4) < 3 else 0.92
        dyn_scale = float(mspec.get("dyn_scale", base_dyn * bar_phrase))

        def chord_for_beat(beat_off: float) -> tuple[str, List[int]]:
            active_ch = ch2 if (ch2 and beat_off >= mid_beat_off) else ch1
            return active_ch, lookup_voicing(active_ch)

        # 1. 贝斯声部：优先使用 L3 显式经过音/转位，其次根据 Slash Chord / 和弦进行自动构建
        custom_bass = mspec.get("bass_notes")
        if custom_bass:
            for b_off, b_midi, b_vel in custom_bass:
                bass_events.append({
                    "ms": round(max(0.0, bar_start_ms + float(b_off) * ms_per_beat + rng.uniform(-humanize_ms * 0.25, humanize_ms * 0.25)), 1),
                    "midi": int(b_midi),
                    "velocity": round(max(0.25, min(1.0, float(b_vel) * dyn_scale)), 3),
                })
        else:
            b1_midi = _chord_bass_midi(ch1)
            if is_drop_d and ch1.startswith("D") and "/" not in ch1:
                b1_midi = 38
            bass_events.append({
                "ms": round(max(0.0, bar_start_ms + rng.uniform(-humanize_ms * 0.35, humanize_ms * 0.35)), 1),
                "midi": b1_midi,
                "velocity": round(min(1.0, 0.92 * dyn_scale), 3),
            })
            if ch2:
                b2_midi = _chord_bass_midi(ch2)
                if is_drop_d and ch2.startswith("D") and "/" not in ch2:
                    b2_midi = 38
                bass_events.append({
                    "ms": round(bar_start_ms + mid_beat_off * ms_per_beat + rng.uniform(-humanize_ms * 0.35, humanize_ms * 0.35), 1),
                    "midi": b2_midi,
                    "velocity": round(min(1.0, 0.84 * dyn_scale), 3),
                })
            elif beats_per_bar >= 4 and role != "intro":
                passing = b1_midi + (5 if is_turnaround else 7)
                bass_events.append({
                    "ms": round(bar_start_ms + mid_beat_off * ms_per_beat + rng.uniform(-humanize_ms * 0.35, humanize_ms * 0.35), 1),
                    "midi": passing,
                    "velocity": round(min(1.0, 0.76 * dyn_scale), 3),
                })

        # 2. 鼓组声部：按 drum_profile 与拍号/段落营造真实原声层次
        if drum_profile == "classical_solo":
            # 古典独奏仅在副歌高潮保留极轻掌心木敲 + 软沙锤脉冲，维持独奏呼吸感
            if role == "chorus":
                drum_events.append({
                    "ms": round(max(0.0, bar_start_ms), 1),
                    "type": "rim",
                    "velocity": 0.34,
                })
                drum_events.append({
                    "ms": round(max(0.0, bar_start_ms + 2.0 * ms_per_beat), 1),
                    "type": "hihat",
                    "velocity": 0.24,
                })
        elif role == "intro":
            for b in range(beats_per_bar):
                if b == 0 or (beats_per_bar >= 4 and b == int(mid_beat_off)):
                    d_type = "rim" if b == 0 else "hihat"
                    drum_events.append({
                        "ms": round(max(0.0, bar_start_ms + b * ms_per_beat), 1),
                        "type": d_type,
                        "velocity": 0.56 if d_type == "rim" else 0.44,
                    })
        elif beats_per_bar == 6:
            if entering_chorus and drum_profile == "acoustic_kit":
                drum_events.append({"ms": round(bar_start_ms, 1), "type": "crash", "velocity": round(0.84 * dyn_scale, 3)})
            for b in range(6):
                b_ms = bar_start_ms + b * ms_per_beat + rng.uniform(-humanize_ms * 0.3, humanize_ms * 0.3)
                if b == 0:
                    d_type = "kick"
                elif b == 3:
                    d_type = "snare"
                elif role == "chorus" and drum_profile == "acoustic_kit":
                    d_type = "ride" if b in (1, 2, 4) else "open_hihat"
                else:
                    d_type = "hihat"
                vel = (0.94 if b == 0 else (0.82 if b == 3 else 0.56)) * dyn_scale
                drum_events.append({"ms": round(max(0.0, b_ms), 1), "type": d_type, "velocity": round(vel, 3)})
            if is_turnaround:
                drum_events.append({
                    "ms": round(bar_start_ms + 5.5 * ms_per_beat, 1),
                    "type": "open_hihat" if drum_profile == "acoustic_kit" else "rim",
                    "velocity": 0.65,
                })
        elif beats_per_bar == 3:
            if entering_chorus and drum_profile == "acoustic_kit":
                drum_events.append({"ms": round(bar_start_ms, 1), "type": "crash", "velocity": round(0.76 * dyn_scale, 3)})
            for b in range(3):
                b_ms = bar_start_ms + b * ms_per_beat + rng.uniform(-humanize_ms * 0.3, humanize_ms * 0.3)
                d_type = "kick" if b == 0 else ("rim" if (role == "verse" and b == 2) else ("ride" if (role == "chorus" and b == 1 and drum_profile == "acoustic_kit") else "hihat"))
                vel = (0.88 if b == 0 else 0.56) * dyn_scale
                drum_events.append({"ms": round(max(0.0, b_ms), 1), "type": d_type, "velocity": round(vel, 3)})
        else:
            if entering_chorus and drum_profile == "acoustic_kit":
                drum_events.append({"ms": round(bar_start_ms, 1), "type": "crash", "velocity": round(0.86 * dyn_scale, 3)})
            for b in range(4):
                b_ms = bar_start_ms + b * ms_per_beat + rng.uniform(-humanize_ms * 0.3, humanize_ms * 0.3)
                if b == 0:
                    d_type = "kick"
                elif b == 2:
                    d_type = "snare"
                else:
                    d_type = "ride" if (role == "chorus" and drum_profile == "acoustic_kit") else "hihat"
                vel = (0.95 if b == 0 else (0.85 if b == 2 else 0.62)) * dyn_scale
                drum_events.append({"ms": round(max(0.0, b_ms), 1), "type": d_type, "velocity": round(vel, 3)})
                if role == "chorus" and b in (0, 2):
                    drum_events.append({
                        "ms": round(bar_start_ms + (b + 0.5) * ms_per_beat, 1),
                        "type": "hihat",
                        "velocity": round(0.46 * dyn_scale, 3),
                    })
            if is_turnaround:
                drum_events.append({
                    "ms": round(bar_start_ms + 3.5 * ms_per_beat, 1),
                    "type": "open_hihat" if drum_profile == "acoustic_kit" else "rim",
                    "velocity": 0.68,
                })
                if role == "chorus":
                    drum_events.append({"ms": round(bar_start_ms + 3.75 * ms_per_beat, 1), "type": "snare", "velocity": 0.60})

        # 3. 吉他/尤克里里织体
        if style in ("fingerstyle_53231323", "arpeggio_34", "romance_triplet_34", "arpeggio_68"):
            if style == "arpeggio_68":
                arp_steps = [
                    (0.0, "root", 0.90), (1.0, "mid", 0.56), (2.0, "hi1", 0.72),
                    (3.0, "hi2", 0.82), (4.0, "hi1", 0.54), (5.0, "mid", 0.50),
                ]
            elif style == "romance_triplet_34":
                # 西班牙古典吉他标志性 3/4 拍 9 音三连音内声部轮指：第 1 拍厚实拇指低音 + 柔和三连音托底旋律
                arp_steps = [
                    (0.0, "root", 0.88), (1.0 / 3.0, "mid", 0.48), (2.0 / 3.0, "hi1", 0.54),
                    (1.0, "hi2", 0.60), (4.0 / 3.0, "hi1", 0.50), (5.0 / 3.0, "mid", 0.46),
                    (2.0, "hi2", 0.58), (7.0 / 3.0, "hi1", 0.48), (8.0 / 3.0, "mid", 0.44),
                ]
            elif style == "arpeggio_34":
                arp_steps = [
                    (0.0, "root", 0.90), (0.5, "mid", 0.56), (1.0, "hi1", 0.76),
                    (1.5, "hi2", 0.78), (2.0, "hi1", 0.62), (2.5, "mid", 0.52),
                ]
            else:
                arp_steps = [
                    (0.0, "root", 0.92), (0.5, "mid", 0.54), (1.0, "hi1", 0.74),
                    (1.5, "mid", 0.50), (2.0, "root_or_hi2", 0.84), (2.5, "mid", 0.52),
                    (3.0, "hi1", 0.74), (3.5, "hi2", 0.54),
                ]
            for beat_off, slot, vel in arp_steps:
                if beat_off >= beats_per_bar - 1e-4:
                    continue
                ch_sym, midis = chord_for_beat(beat_off)
                if not midis:
                    continue
                if slot == "root":
                    arp_notes = [midis[0]]
                elif slot == "root_or_hi2":
                    arp_notes = [midis[0]] if (ch2 and abs(beat_off - mid_beat_off) < 0.01) else [midis[-1]]
                elif slot == "mid":
                    m_idx = min(len(midis) - 1, max(1, len(midis) // 2))
                    if style == "arpeggio_68" and len(midis) >= 4:
                        arp_notes = [midis[m_idx], midis[max(0, len(midis) - 2)]]
                    else:
                        arp_notes = [midis[m_idx]]
                elif slot == "hi1":
                    arp_notes = [midis[max(0, len(midis) - 2)]]
                else:
                    arp_notes = [midis[-1]]
                jitter = rng.uniform(-humanize_ms, humanize_ms)
                ev_ms = max(0.0, bar_start_ms + beat_off * ms_per_beat + jitter)
                nat_dur = round(min(1800.0, ms_per_beat * (1.8 if slot == "root" else 0.9)))
                guitar_events.append({
                    "ms": round(ev_ms, 1),
                    "chord": ch_sym,
                    "midis": arp_notes,
                    "upstroke": False,
                    "is_chuck": False,
                    "dur_ms": nat_dur,
                    "velocity": round(max(0.25, min(1.0, vel * dyn_scale + rng.uniform(-0.04, 0.04))), 3),
                })
        else:
            if style == "strum_68":
                pattern = [
                    (0.0, False, False, 0.95),
                    (1.0, False, False, 0.54),
                    (2.0, True, False, 0.52),
                    (3.0, False, True, 0.56),
                    (4.0, True, False, 0.62),
                    (5.0, True, False, 0.50),
                ]
            elif style == "waltz_34":
                pattern = [
                    (0.0, False, False, 0.94),
                    (1.0, True, False, 0.54),
                    (2.0, True, False, 0.48),
                ]
            elif style == "pop_chuck":
                pattern = [
                    (0.0, False, False, 0.96),
                    (1.0, False, True, 0.58),
                    (1.5, True, False, 0.58),
                    (2.0, False, False, 0.84),
                    (3.0, False, True, 0.60),
                    (3.5, True, False, 0.54),
                ]
            else:  # folk_strum
                pattern = [
                    (0.0, False, False, 0.96),
                    (1.0, False, False, 0.78),
                    (1.5, True, False, 0.52),
                    (2.0, False, False, 0.86 if ch2 else 0.50),
                    (2.5, True, False, 0.56),
                    (3.0, False, False, 0.82),
                    (3.5, True, False, 0.50),
                ]

            for beat_off, upstroke, is_chuck, vel in pattern:
                if beat_off >= beats_per_bar:
                    continue
                if is_chuck and instrument == "ukulele":
                    upstroke = True
                    is_chuck = False
                ch_sym, midis = chord_for_beat(beat_off)
                jitter = rng.uniform(-humanize_ms, humanize_ms)
                ev_ms = max(0.0, bar_start_ms + beat_off * ms_per_beat + jitter)
                notes = [] if is_chuck else (midis[-4:] if upstroke and len(midis) > 4 else midis)
                nat_dur = round(ms_per_beat * (0.25 if is_chuck else (0.95 if upstroke else 1.85)))
                guitar_events.append({
                    "ms": round(ev_ms, 1),
                    "chord": ch_sym,
                    "midis": notes,
                    "upstroke": upstroke,
                    "is_chuck": is_chuck,
                    "dur_ms": nat_dur,
                    "velocity": round(max(0.25, min(1.0, vel * dyn_scale + rng.uniform(-0.04, 0.04))), 3),
                })

            if is_turnaround and beats_per_bar >= 4:
                ch_sym, midis = chord_for_beat(3.5)
                guitar_events.append({
                    "ms": round(bar_start_ms + 3.75 * ms_per_beat + rng.uniform(-2.0, 2.0), 1),
                    "chord": ch_sym,
                    "midis": midis[-3:],
                    "upstroke": True,
                    "is_chuck": False,
                    "dur_ms": round(ms_per_beat * 0.45),
                    "velocity": round(0.48 * dyn_scale, 3),
                })

    total_ms = int(round(len(measures_spec) * beats_per_bar * ms_per_beat))

    # 4. 跨和弦边界止音截断（Chord-Change Clamp）：杜绝不同和弦延音跨小节/半小节碰撞串音
    chord_changes_ms: List[float] = []
    last_chord_sym: str | None = None
    for bar_idx, mspec in enumerate(measures_spec):
        bar_start_ms = bar_idx * beats_per_bar * ms_per_beat
        source_c1 = mspec.get("ch1")
        if not isinstance(source_c1, str) or not source_c1.strip():
            continue
        c1 = source_c1.strip()
        c2 = mspec.get("ch2")
        c2 = c2.strip() if isinstance(c2, str) and c2.strip() else None
        if last_chord_sym is not None and c1 != last_chord_sym:
            chord_changes_ms.append(bar_start_ms)
        last_chord_sym = c1
        if c2 and c2 != c1:
            chord_changes_ms.append(bar_start_ms + mid_beat_off * ms_per_beat)
            last_chord_sym = c2
    chord_changes_ms.append(float(total_ms))

    def clamp_dur_to_chord(ev_list: List[Dict[str, Any]], default_dur_ms: float) -> None:
        for ev in ev_list:
            ms_val = float(ev.get("ms", 0.0))
            nat = float(ev.get("dur_ms") or default_dur_ms)
            next_chg = float(total_ms)
            for chg in chord_changes_ms:
                if chg > ms_val + 45.0:
                    next_chg = chg
                    break
            max_allow = max(70.0, (next_chg - ms_val - 40.0) / 1.06)
            ev["dur_ms"] = int(round(min(nat, max_allow)))

    clamp_dur_to_chord(guitar_events, ms_per_beat * 1.6)
    clamp_dur_to_chord(bass_events, ms_per_beat * 1.9)

    return {
        "bpm": bpm,
        "beats_per_bar": beats_per_bar,
        "total_ms": total_ms,
        "stems": {
            "guitar": sorted(guitar_events, key=lambda x: x["ms"]),
            "bass": sorted(bass_events, key=lambda x: x["ms"]),
            "drums": sorted(drum_events, key=lambda x: x["ms"]),
        },
    }
