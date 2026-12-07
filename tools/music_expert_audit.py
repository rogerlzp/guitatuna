#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
DaishuTuner 音乐专家离线产品渲染与声学/乐理全维体检工具 (Shared Across Antigravity × Cursor × mcode)

功能：
1. 100% 镜像 Android `PlaybackPlanCompiler.kt` 将 `catalog.json` 曲目编译为 `GPL1` 二进制计划；
2. 调用 C++17 `guitar_song_renderer`（与 Android Oboe 共用同一份 `AudioEngineCore`）渲染：
   - 耳机全曲 (`_hp.wav`, speaker=0)
   - 手机外放全曲 (`_spk.wav`, speaker=1)
   - Lead / Guitar / Bass / Drums 四轨分轨 (`_lead.wav`, `_guitar.wav`, `_bass.wav`, `_drums.wav`)
3. 输出 8 维度 100 分制 Music Quality Rubric 评分与声学体检指标至 `docs/music-qa/<round>-metrics.json`。
   （所有 WAV 音频写入 `/tmp/guitatuna_qa/<round>/`，不污染仓库目录。）
"""

from __future__ import annotations

import argparse
import json
import math
import re
import struct
import subprocess
import sys
import wave
from pathlib import Path
from typing import Any, Dict, List, Tuple

import numpy as np

REPO_ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO_ROOT / "studio-backend"))
import sample_pack_builder  # noqa: E402

CATALOG_PATH = REPO_ROOT / "android-app" / "app" / "src" / "main" / "assets" / "catalog.json"
GBANK_PATH = REPO_ROOT / "android-app" / "app" / "src" / "main" / "assets" / "samples" / "guitar_v1.gbank"
ENGINE_CORE_CPP = REPO_ROOT / "android-app" / "app" / "src" / "main" / "cpp" / "engine" / "src" / "AudioEngineCore.cpp"
RENDERER_BIN = Path("/tmp/guitar_engine_host_build/guitar_song_renderer")
QA_WAV_ROOT = Path("/tmp/guitatuna_qa")
QA_DOCS_DIR = REPO_ROOT / "docs" / "music-qa"

GPL1_MAGIC = 0x314C5047
DEFAULT_PPQ = 960
MAX_PLAN_EVENTS = 16384
SR = 48000

FLAGSHIP_L3_IDS = [
    "pd_songbie",
    "pd_canon_full",
    "pd_romance_amor",
    "pd_greensleeves",
    "pd_house_rising_sun",
]


def _java_round(x: float) -> int:
    return int(math.floor(x + 0.5))


def _clamp(v: float, lo: float, hi: float) -> float:
    return lo if v < lo else (hi if v > hi else v)


def _map_tech(tech: str) -> int:
    t = tech.strip().lower()
    if t == "s":
        return 3
    if t == "b":
        return 4
    if t == "v":
        return 5
    if t in ("h", "p"):
        return 6
    if t == "<>":
        return 7
    if t in ("pm", "m"):
        return 8
    return 0


def _map_drum_type(dtype: str) -> int:
    return {
        "kick": 1,
        "snare": 2,
        "hihat": 3,
        "closed_hihat": 3,
        "rim": 4,
        "crossstick": 4,
        "accent": 5,
        "click": 6,
        "chuck": 7,
        "chime": 8,
        "open_hihat": 9,
        "openhat": 9,
        "crash": 10,
        "ride": 11,
    }.get(dtype.strip().lower(), 3)


def _drum_pan_q7(dtype: str) -> int:
    return {
        "hihat": 54,
        "closed_hihat": 54,
        "open_hihat": 64,
        "openhat": 64,
        "ride": 72,
        "crash": -64,
        "snare": -18,
        "rim": -34,
        "crossstick": -34,
    }.get(dtype.strip().lower(), 0)


def _ms_to_tick(ms: float, bpm: int, ppq: int) -> int:
    ticks_per_ms = (float(bpm) * float(ppq)) / 60000.0
    return max(0, _java_round(ms * ticks_per_ms))


def _infer_string_channel(midi: int) -> int:
    if midi < 45:
        return 6
    if midi < 50:
        return 5
    if midi < 55:
        return 4
    if midi < 59:
        return 3
    if midi < 64:
        return 2
    return 1


def compile_song_to_gpl1(song: Dict[str, Any]) -> Tuple[bytes, List[Dict[str, Any]]]:
    """镜像 Android `PlaybackPlanCompiler.kt` 的 GPL1 二进制编译逻辑。"""
    bpm = int(_clamp(song.get("bpm", 80), 40, 240))
    beats_per_bar = max(1, int(song.get("beats_per_bar", 4)))
    tab_measures = song.get("tab_measures", [])
    total_bars = max(1, len(tab_measures))
    ms_per_beat = 60000.0 / float(bpm)
    ppq = DEFAULT_PPQ
    ticks_per_bar = beats_per_bar * ppq
    total_ticks = max(total_bars * ticks_per_bar, _ms_to_tick(float(song.get("total_ms", 8000)), bpm, ppq))

    events: List[Dict[str, Any]] = []

    # 1. Extract technique anchors
    tech_anchors: List[Tuple[float, str]] = []
    for m_idx, measure in enumerate(tab_measures):
        for ev in measure.get("events", []):
            ev_ms = (m_idx * beats_per_bar + (float(ev.get("beat", 1.0)) - 1.0)) * ms_per_beat
            tech = ""
            for n in ev.get("notes", []):
                if n.get("tech"):
                    tech = str(n["tech"])
                    break
            if tech:
                tech_anchors.append((ev_ms, tech))

    prefer_nylon_flag = 1 if song.get("prefer_nylon") else 0
    stems = song.get("stems", {})

    # Chord-change boundary clamp (mirrors PlaybackPlanCompiler.kt)
    chord_change_ticks: List[int] = []
    prev_ch = None
    for m_idx, measure in enumerate(tab_measures):
        for tev in measure.get("events", []):
            ch = tev.get("chord")
            if ch and ch != prev_ch:
                chord_change_ticks.append(_ms_to_tick((m_idx * beats_per_bar + (float(tev.get("beat", 1.0)) - 1.0)) * ms_per_beat, bpm, ppq))
                prev_ch = ch
    chord_change_ticks.append(total_ticks)
    guard_ticks = _ms_to_tick(40.0, bpm, ppq)

    def clamp_dur_ticks(start_tick: int, raw_ticks: int) -> int:
        next_chg = next((ct for ct in chord_change_ticks if ct > start_tick + guard_ticks), total_ticks)
        max_allow = max(ppq // 10, ((next_chg - start_tick - guard_ticks) * 100) // 106)
        return min(raw_ticks, max_allow)

    # 2. Lead stem
    for ev in stems.get("lead", []):
        ev_ms = float(ev.get("ms", 0))
        matched_tech = ""
        if tech_anchors:
            best_t, best_tech = min(tech_anchors, key=lambda x: abs(x[0] - ev_ms))
            if abs(best_t - ev_ms) <= 160.0:
                matched_tech = best_tech
        art = _map_tech(matched_tech)
        tick = _ms_to_tick(ev_ms, bpm, ppq)
        dur_ms = int(ev.get("dur_ms", 0) or 0)
        lead_dur_ticks = max(ppq // 4, _ms_to_tick(float(dur_ms), bpm, ppq)) if dur_ms > 0 else ppq
        vel_f = _clamp(float(ev.get("velocity", 0.92)), 0.2, 1.0)
        lead_vel = int(_clamp(_java_round(vel_f * 120.0), 30, 127))
        midis_list = ev.get("midis", [])
        for idx, midi in enumerate(midis_list):
            m = int(_clamp(midi, 0, 127))
            events.append({
                "tick": tick,
                "duration_ticks": lead_dur_ticks,
                "stem": 0,
                "string_channel": 8 if len(midis_list) == 1 else (8 + (idx & 3)),
                "midi_note": m,
                "velocity": lead_vel,
                "articulation": art,
                "drum_type": 0,
                "pan_q7": 13,
                "flags": prefer_nylon_flag,
            })

    # 3. Guitar stem
    guitar_list = sorted(stems.get("guitar", []), key=lambda x: x.get("ms", 0))
    has_pre = any(ev.get("upstroke") or ev.get("is_chuck") or len(ev.get("midis", [])) in (1, 2) for ev in guitar_list)
    if has_pre:
        for ev in guitar_list:
            base_tick = _ms_to_tick(float(ev.get("ms", 0)), bpm, ppq)
            vel_f = _clamp(float(ev.get("velocity", 0.92)), 0.2, 1.0)
            base_vel = int(_clamp(_java_round(vel_f * 124.0), 28, 127))
            upstroke = bool(ev.get("upstroke", False))
            is_chuck = bool(ev.get("is_chuck", False))
            ev_dur_ms = int(ev.get("dur_ms", 0) or 0)
            midis = ev.get("midis", [])
            if is_chuck:
                events.append({
                    "tick": base_tick,
                    "duration_ticks": ppq // 4,
                    "stem": 1,
                    "string_channel": 0,
                    "midi_note": 0,
                    "velocity": base_vel,
                    "articulation": 2,
                    "drum_type": 7,
                    "pan_q7": -10,
                    "flags": 0,
                })
            elif len(midis) == 1:
                m = int(_clamp(midis[0], 0, 127))
                str_ch = _infer_string_channel(m)
                pan = _java_round(_clamp(-0.50 + (6 - str_ch) * 0.184, -0.50, 0.42) * 127.0)
                raw_dur_ticks = max(ppq // 4, _ms_to_tick(float(ev_dur_ms), bpm, ppq)) if ev_dur_ms > 0 else _java_round(ppq * 1.5)
                dur_ticks = clamp_dur_ticks(base_tick, raw_dur_ticks)
                events.append({
                    "tick": base_tick,
                    "duration_ticks": dur_ticks,
                    "stem": 1,
                    "string_channel": str_ch,
                    "midi_note": m,
                    "velocity": base_vel,
                    "articulation": 1 if upstroke else 0,
                    "drum_type": 0,
                    "pan_q7": pan,
                    "flags": prefer_nylon_flag,
                })
            else:
                sorted_m = sorted(midis)
                notes = list(reversed(sorted_m[-min(4, len(sorted_m)):])) if upstroke and sorted_m else sorted_m
                acc_ticks = 0
                raw_dur_ticks = max(ppq // 4, _ms_to_tick(float(ev_dur_ms), bpm, ppq)) if ev_dur_ms > 0 else (ppq if upstroke else ppq * 2)
                for s_idx, midi in enumerate(notes):
                    str_ch = int(_clamp(s_idx + 1 if upstroke else 6 - s_idx, 1, 6))
                    pan = _java_round(_clamp(-0.50 + (6 - str_ch) * 0.184, -0.50, 0.42) * 127.0)
                    if upstroke:
                        n_vel = int(_clamp(_java_round(base_vel * (0.94 - s_idx * 0.05)), 28, 127))
                    else:
                        curve = 1.02 if s_idx == 0 else (0.86 if s_idx == len(notes) - 1 else 0.94)
                        n_vel = int(_clamp(_java_round(base_vel * curve), 28, 127))
                    note_tick = base_tick + acc_ticks
                    events.append({
                        "tick": note_tick,
                        "duration_ticks": clamp_dur_ticks(note_tick, raw_dur_ticks),
                        "stem": 1,
                        "string_channel": str_ch,
                        "midi_note": int(_clamp(midi, 0, 127)),
                        "velocity": n_vel,
                        "articulation": 1 if upstroke else 0,
                        "drum_type": 0,
                        "pan_q7": pan,
                        "flags": prefer_nylon_flag,
                    })
                    step_ms = 10.0 if upstroke else max(10.0, 18.0 - s_idx * 1.4)
                    acc_ticks += _ms_to_tick(step_ms, bpm, ppq)
    else:
        for idx, ev in enumerate(guitar_list):
            sorted_m = sorted(ev.get("midis", []))
            acc_ticks = 0
            base_tick = _ms_to_tick(float(ev.get("ms", 0)), bpm, ppq)
            for s_idx, midi in enumerate(sorted_m):
                str_ch = int(_clamp(6 - s_idx, 1, 6))
                pan = _java_round(_clamp(-0.50 + (6 - str_ch) * 0.184, -0.50, 0.42) * 127.0)
                n_vel = 118 if s_idx == 0 else (98 if s_idx == len(sorted_m) - 1 else 108)
                note_tick = base_tick + acc_ticks
                events.append({
                    "tick": note_tick,
                    "duration_ticks": clamp_dur_ticks(note_tick, ppq * 2),
                    "stem": 1,
                    "string_channel": str_ch,
                    "midi_note": int(_clamp(midi, 0, 127)),
                    "velocity": n_vel,
                    "articulation": 0,
                    "drum_type": 0,
                    "pan_q7": pan,
                    "flags": 0,
                })
                acc_ticks += _ms_to_tick(max(10.0, 18.0 - s_idx * 1.4), bpm, ppq)

    # 4. Bass stem
    for ev in stems.get("bass", []):
        b_tick = _ms_to_tick(float(ev.get("ms", 0)), bpm, ppq)
        b_dur_ms = int(ev.get("dur_ms", 0) or 0)
        raw_bass = max(ppq // 4, _ms_to_tick(float(b_dur_ms), bpm, ppq)) if b_dur_ms > 0 else ppq * 2
        vel_f = _clamp(float(ev.get("velocity", 0.92)), 0.2, 1.0)
        b_vel = int(_clamp(_java_round(vel_f * 124.0), 30, 127))
        events.append({
            "tick": b_tick,
            "duration_ticks": clamp_dur_ticks(b_tick, raw_bass),
            "stem": 2,
            "string_channel": 7,
            "midi_note": int(_clamp(ev.get("midi", 40), 0, 127)),
            "velocity": b_vel,
            "articulation": 0,
            "drum_type": 0,
            "pan_q7": 0,
            "flags": 0,
        })

    # 5. Drums stem
    for ev in stems.get("drums", []):
        dtype = str(ev.get("type", "hihat"))
        vel_f = _clamp(float(ev.get("velocity", 0.90)), 0.2, 1.0)
        d_vel = int(_clamp(_java_round(vel_f * 124.0), 30, 127))
        events.append({
            "tick": _ms_to_tick(float(ev.get("ms", 0)), bpm, ppq),
            "duration_ticks": ppq // 4,
            "stem": 3,
            "string_channel": 0,
            "midi_note": 0,
            "velocity": d_vel,
            "articulation": 0,
            "drum_type": _map_drum_type(dtype),
            "pan_q7": _drum_pan_q7(dtype),
            "flags": 0,
        })

    events.sort(key=lambda x: x["tick"])
    bounded = events[:MAX_PLAN_EVENTS]

    header = struct.pack(
        "<IHHHHIIIII",
        GPL1_MAGIC,
        1,
        ppq,
        bpm,
        beats_per_bar,
        total_bars,
        total_ticks,
        len(bounded),
        0,
        total_ticks,
    )
    body = b"".join(
        struct.pack(
            "<iiBBBBBBbB",
            ev["tick"],
            ev["duration_ticks"],
            ev["stem"],
            ev["string_channel"],
            ev["midi_note"],
            ev["velocity"],
            ev["articulation"],
            ev["drum_type"],
            ev["pan_q7"],
            ev["flags"],
        )
        for ev in bounded
    )
    return header + body, bounded


def _read_wav_stereo_f64(path: Path) -> np.ndarray:
    with wave.open(str(path), "rb") as wf:
        raw = wf.readframes(wf.getnframes())
    arr = np.frombuffer(raw, dtype=np.int16).astype(np.float64) / 32768.0
    return arr.reshape(-1, 2)


def _active_rms_db(x: np.ndarray) -> float:
    """仅对非静音窗计算 RMS（避免空白静音拉低人声/鼓声相对比）。"""
    win = 4800  # 100ms
    n = (len(x) // win) * win
    if n < win:
        return -96.0
    mono = 0.5 * (x[:n, 0] + x[:n, 1]) if x.ndim == 2 else x[:n]
    blocks = mono.reshape(-1, win)
    block_rms = np.sqrt(np.mean(blocks ** 2, axis=1) + 1e-18)
    peak_b = float(np.max(block_rms))
    if peak_b < 1e-5:
        return -96.0
    active = block_rms[block_rms > peak_b * 0.08]
    if len(active) == 0:
        return -96.0
    return float(20.0 * math.log10(float(np.sqrt(np.mean(active ** 2))) + 1e-12))


def _k_weighting_mag_sq(freqs: np.ndarray, sr: float = 48000.0) -> np.ndarray:
    """ITU-R BS.1770-4 两级滤波器频响能量权重的解析计算。"""
    w = 2.0 * np.pi * freqs / sr
    z1 = np.exp(-1j * w)
    z2 = np.exp(-2j * w)
    # Stage 1: High-shelf (+4 dB @ ~1.68 kHz, 48kHz ITU-R coefficients)
    b0, b1, b2 = 1.53512485958697, -2.69169618940638, 1.19839281085285
    a1, a2 = -1.69065929318241, 0.73248077421585
    h1 = (b0 + b1 * z1 + b2 * z2) / (1.0 + a1 * z1 + a2 * z2)
    # Stage 2: RLB High-pass (~38 Hz)
    rb0, rb1, rb2 = 1.0, -2.0, 1.0
    ra1, ra2 = -1.99004745483398, 0.99007225036621
    h2 = (rb0 + rb1 * z1 + rb2 * z2) / (1.0 + ra1 * z1 + ra2 * z2)
    return np.abs(h1 * h2) ** 2


def analyze_stereo_wav(path: Path) -> Dict[str, Any]:
    st = _read_wav_stereo_f64(path)
    l = st[:, 0]
    r = st[:, 1]
    mono = 0.5 * (l + r)
    side = 0.5 * (l - r)

    peak = float(np.max(np.abs(st)))
    rms_all = float(np.sqrt(np.mean(st ** 2) + 1e-18))
    peak_db = float(20.0 * math.log10(peak + 1e-12))
    rms_db = float(20.0 * math.log10(rms_all + 1e-12))
    crest_db = peak_db - rms_db

    # Integrated K-weighted loudness approximation (400ms windows, -70 LKFS gate + relative -10 LU gate)
    hop = int(0.1 * SR)
    wlen = int(0.4 * SR)
    block_powers = []
    freqs_w = np.fft.rfftfreq(wlen, 1.0 / SR)
    kw = _k_weighting_mag_sq(freqs_w, SR)
    for start in range(0, max(1, len(l) - wlen + 1), hop):
        sl = np.fft.rfft(l[start : start + wlen])
        sr_f = np.fft.rfft(r[start : start + wlen])
        # Parseval scaling for rfft
        p_l = float(np.sum((np.abs(sl) ** 2) * kw) / (wlen * wlen) * 2.0)
        p_r = float(np.sum((np.abs(sr_f) ** 2) * kw) / (wlen * wlen) * 2.0)
        z = 0.5 * (p_l + p_r)
        lk = -0.691 + 10.0 * math.log10(z + 1e-14)
        if lk > -70.0:
            block_powers.append((z, lk))
    if block_powers:
        avg_abs = sum(z for z, _ in block_powers) / len(block_powers)
        rel_gate = -0.691 + 10.0 * math.log10(avg_abs + 1e-14) - 10.0
        gated = [z for z, lk in block_powers if lk >= rel_gate]
        approx_lufs = -0.691 + 10.0 * math.log10((sum(gated) / max(1, len(gated))) + 1e-14) if gated else -70.0
    else:
        approx_lufs = -70.0

    # Dynamic range (95th percentile - 20th percentile of active 100ms mono RMS)
    win100 = 4800
    n100 = (len(mono) // win100) * win100
    b_rms = np.sqrt(np.mean(mono[:n100].reshape(-1, win100) ** 2, axis=1) + 1e-18)
    act_b = b_rms[b_rms > peak * 0.02]
    dyn_range_db = float(20.0 * math.log10((np.percentile(act_b, 95) + 1e-12) / (np.percentile(act_b, 20) + 1e-12))) if len(act_b) > 5 else 0.0

    # Full-track spectrum & stereo metrics
    n_fft = len(mono)
    f_all = np.fft.rfftfreq(n_fft, 1.0 / SR)
    spec_m = np.abs(np.fft.rfft(mono)) ** 2
    spec_s = np.abs(np.fft.rfft(side)) ** 2
    tot_e = float(np.sum(spec_m)) + 1e-15

    def band_db(f_lo: float, f_hi: float) -> float:
        mask = (f_all >= f_lo) & (f_all < f_hi)
        e = float(np.sum(spec_m[mask]))
        return float(10.0 * math.log10((e + 1e-18) / tot_e))

    denom_lr = float(np.sqrt(np.sum(l * l) * np.sum(r * r))) + 1e-15
    stereo_corr = float(np.sum(l * r) / denom_lr)
    e_mid = float(np.sum(mono * mono)) + 1e-15
    e_side = float(np.sum(side * side))
    side_mid_db = float(10.0 * math.log10((e_side + 1e-15) / e_mid))

    low_side_mask_180 = (f_all >= 20.0) & (f_all < 180.0)
    e_m180 = float(np.sum(spec_m[low_side_mask_180])) + 1e-18
    e_s180 = float(np.sum(spec_s[low_side_mask_180]))
    low180_side_db = float(10.0 * math.log10((e_s180 + 1e-18) / e_m180))

    return {
        "peak_dbfs": round(peak_db, 2),
        "rms_dbfs": round(rms_db, 2),
        "approx_lufs": round(approx_lufs, 2),
        "crest_db": round(crest_db, 2),
        "dynamic_range_db": round(dyn_range_db, 2),
        "stereo_corr": round(stereo_corr, 3),
        "side_mid_db": round(side_mid_db, 2),
        "low180_side_db": round(low180_side_db, 2),
        "sub_20_80_db": round(band_db(20.0, 80.0), 2),
        "low_80_250_db": round(band_db(80.0, 250.0), 2),
        "mud_250_600_db": round(band_db(250.0, 600.0), 2),
        "pres_1500_5000_db": round(band_db(1500.0, 5000.0), 2),
        "air_5000_14000_db": round(band_db(5000.0, 14000.0), 2),
        "active_rms_db": round(_active_rms_db(st), 2),
    }


def detect_fft512_slapback(gtr_wav: Path) -> float:
    """用 >1.5kHz 高频谱剥离低音基频周期干扰后，检测 512 采样（10.67 ms）异常梳状回声尖峰。"""
    st = _read_wav_stereo_f64(gtr_wav)
    mono = 0.5 * (st[:, 0] + st[:, 1])
    freqs = np.fft.rfftfreq(len(mono), 1.0 / SR)
    spec = np.fft.rfft(mono)
    spec[freqs < 1500.0] = 0.0
    hp = np.fft.irfft(spec, n=len(mono))
    e0 = float(np.dot(hp, hp)) + 1e-12
    lags = np.arange(495, 530)
    corrs = np.array([abs(float(np.dot(hp[:-lag], hp[lag:])) / e0) for lag in lags])
    target_mask = (lags >= 509) & (lags <= 515)
    flank_mask = ((lags >= 495) & (lags <= 503)) | ((lags >= 521) & (lags <= 529))
    excess = float(np.max(corrs[target_mask]) - np.median(corrs[flank_mask]))
    return round(max(0.0, excess), 4)


def inspect_engine_search_radius() -> float:
    if not ENGINE_CORE_CPP.exists():
        return 3.0
    txt = ENGINE_CORE_CPP.read_text(encoding="utf-8", errors="ignore")
    m = re.search(r"sampleBank_\.findZone\(.*?,\s*([0-9]+(?:\.[0-9]+)?)\s*\)", txt, flags=re.DOTALL)
    return float(m.group(1)) if m else 3.0


def inspect_song_coverage(
    song: Dict[str, Any],
    events: List[Dict[str, Any]],
    zones: List[Dict[str, Any]],
    search_radius: float,
) -> Dict[str, Any]:
    bpm = int(_clamp(song.get("bpm", 80), 40, 240))
    sec_per_tick = 60.0 / (float(bpm) * float(DEFAULT_PPQ))

    total_pitched = 0
    hit_pitched = 0
    dur_weights = 0.0
    covered_weights = 0.0
    vel_counts = {"vel01": 0, "vel02": 0, "vel03": 0}
    lead_vels: List[int] = []
    lead_channels: List[int] = []

    def best_zone(midi: float, instr_id: int, vel: int, rr: int) -> Dict[str, Any] | None:
        best = None
        best_score = 1e9
        desired_rr2 = rr & 1
        for z in zones:
            if z["instrument_id"] != instr_id:
                continue
            dist = abs(float(z["midi_note"]) - midi)
            if dist > search_radius:
                continue
            vp = 0.0
            if vel < z["vel_min"]:
                vp = (z["vel_min"] - vel) * 0.06
            elif vel > z["vel_max"]:
                vp = (vel - z["vel_max"]) * 0.06
            sc = dist + vp + (0.12 if (z["rr_index"] & 1) != desired_rr2 else 0.0)
            if sc < best_score:
                best_score = sc
                best = z
        return best

    prefer_nylon = bool(song.get("prefer_nylon"))
    has_steel = any(z["instrument_id"] == 3 for z in zones)
    has_nylon = any(z["instrument_id"] == 0 for z in zones)
    gtr_instr = 0 if (prefer_nylon and has_nylon) else (3 if has_steel else 0)

    rr_seq = 0
    for ev in events:
        stem = ev["stem"]
        if stem == 3 or ev["articulation"] == 2:  # Drums or Chuck
            continue
        rr = rr_seq
        rr_seq += 1
        if stem == 0:
            lead_vels.append(ev["velocity"])
            lead_channels.append(ev["string_channel"])
        instr = 1 if stem == 2 else gtr_instr
        z = best_zone(float(ev["midi_note"]), instr, ev["velocity"], rr)
        raw_dur = (ev["duration_ticks"] * sec_per_tick * 1.06) if ev["duration_ticks"] > 0 else 1.45
        if stem == 0:
            note_dur = _clamp(raw_dur, 0.28, 2.40)
        elif stem == 1:
            note_dur = _clamp(raw_dur, 0.35, 2.60)
        else:
            note_dur = _clamp(raw_dur, 0.30, 2.40)

        total_pitched += 1
        dur_weights += note_dur
        if z is not None:
            hit_pitched += 1
            ratio = (float(z["sample_rate"]) / SR) * (2.0 ** ((ev["midi_note"] - z["midi_note"]) / 12.0))
            pcm_len = len(z["pcm_i16"])
            clean_frames = max(0.0, pcm_len - 7200.0)
            cov_sec = clean_frames / (SR * max(0.25, ratio))
            covered_weights += note_dur * min(1.0, cov_sec / max(0.05, note_dur))
            if z["instrument_id"] == 3:
                if z["vel_max"] <= 74:
                    vel_counts["vel01"] += 1
                elif z["vel_max"] <= 102:
                    vel_counts["vel02"] += 1
                else:
                    vel_counts["vel03"] += 1

    # Check cross-chord bleed on guitar & bass events
    ch_changes_ms = []
    bpb = max(1, int(song.get("beats_per_bar", 4)))
    ms_per_beat = 60000.0 / float(bpm)
    last_ch = None
    for m_idx, measure in enumerate(song.get("tab_measures", [])):
        for tev in measure.get("events", []):
            ch = tev.get("chord")
            if ch and ch != last_ch:
                ms = (m_idx * bpb + (float(tev.get("beat", 1.0)) - 1.0)) * ms_per_beat
                ch_changes_ms.append((ms, ch))
                last_ch = ch
    bleed_count = 0
    for ev in events:
        if ev["stem"] not in (1, 2) or ev["articulation"] == 2:
            continue
        ev_ms = ev["tick"] / ((bpm * DEFAULT_PPQ) / 60000.0)
        raw_dur_ms = (ev["duration_ticks"] * sec_per_tick * 1.06) * 1000.0
        end_ms = ev_ms + min(2400.0, raw_dur_ms)
        for ch_ms, _ in ch_changes_ms:
            if ev_ms + 80.0 < ch_ms and end_ms > ch_ms + 140.0:
                bleed_count += 1
                break

    # Tab to Lead parity check
    tun_midis = [40, 45, 50, 55, 59, 64]
    tab_midis = []
    for m in song.get("tab_measures", []):
        for tev in m.get("events", []):
            for n in tev.get("notes", []):
                s_idx = len(tun_midis) - int(n["string"])
                if 0 <= s_idx < len(tun_midis):
                    tab_midis.append(tun_midis[s_idx] + int(n["fret"]))
    lead_midis = [m for lev in song.get("stems", {}).get("lead", []) for m in lev.get("midis", [])]

    total_steel = max(1, sum(vel_counts.values()))
    return {
        "sample_zone_hit_pct": round(100.0 * hit_pitched / max(1, total_pitched), 2),
        "sustain_coverage_pct": round(100.0 * covered_weights / max(1e-6, dur_weights), 2),
        "steel_vel_dist_pct": {
            "vel01": round(100.0 * vel_counts["vel01"] / total_steel, 1),
            "vel02": round(100.0 * vel_counts["vel02"] / total_steel, 1),
            "vel03": round(100.0 * vel_counts["vel03"] / total_steel, 1),
        },
        "lead_vel_std": round(float(np.std(lead_vels)) if lead_vels else 0.0, 2),
        "lead_unique_channels": len(set(lead_channels)),
        "cross_chord_bleed_count": bleed_count,
        "tab_lead_parity_ok": (tab_midis == lead_midis) if song.get("quality_tier") == "L3" else True,
    }


def score_song_rubric(song: Dict[str, Any], hp: Dict[str, Any], spk: Dict[str, Any], stems_m: Dict[str, Any], cov: Dict[str, Any], slap: float, cli_hp: Dict[str, Any]) -> Dict[str, Any]:
    """根据 8 维度 100 分制量表生成透明、可复现、严格的音乐品质分。"""
    # 1. Timbre & Continuity (18 pts)
    hit_s = 7.0 * min(1.0, cov["sample_zone_hit_pct"] / 100.0)
    sus_s = 6.0 * min(1.0, cov["sustain_coverage_pct"] / 90.0)
    slap_pen = min(5.0, slap * 110.0)  # slap >= 0.045 wipes continuity bonus
    d1 = round(max(4.0, hit_s + sus_s + max(0.0, 5.0 - slap_pen)), 2)

    # 2. Velocity Dynamics & Anti-Machine-Gun (12 pts)
    vd = cov["steel_vel_dist_pct"]
    active_layers = (1 if vd["vel01"] >= 6.0 else 0) + (1 if vd["vel02"] >= 8.0 else 0) + (1 if vd["vel03"] >= 8.0 else 0)
    if song.get("prefer_nylon"):
        # Nylon uses single velocity layer + expression curve; evaluate lead_vel_std + DR
        d2 = round(min(12.0, 5.0 + min(4.0, cov["lead_vel_std"] * 0.45) + min(3.0, hp["dynamic_range_db"] * 0.25)), 2)
    else:
        d2 = round(min(12.0, 3.0 + active_layers * 2.1 + min(2.7, cov["lead_vel_std"] * 0.35)), 2)

    # 3. Bass Definition & Low-End Tightness (12 pts)
    bass_m = stems_m.get("bass", {})
    bass_rev_leak = bass_m.get("low180_side_db", -12.0)
    # <= -35 dB -> full 5 pts, -15 dB -> 1 pt
    reverb_clean = _clamp((-10.0 - bass_rev_leak) / 28.0, 0.0, 1.0) * 5.5
    bass_gtr_diff = bass_m.get("active_rms_db", -30.0) - stems_m.get("guitar", {}).get("active_rms_db", -25.0)
    bal_bass = 4.5 if -7.5 <= bass_gtr_diff <= 1.5 else max(1.5, 4.5 - abs(bass_gtr_diff + 2.5) * 0.4)
    sub_ratio = 2.0 if -18.0 <= hp["low_80_250_db"] <= -3.5 else 1.0
    d3 = round(min(12.0, reverb_clean + bal_bass + sub_ratio), 2)

    # 4. Acoustic Drum Realism & Groove Pocket (12 pts)
    drm_m = stems_m.get("drums", {})
    drm_leak = drm_m.get("low180_side_db", -12.0)
    kick_tight = _clamp((-12.0 - drm_leak) / 24.0, 0.0, 1.0) * 4.5
    drm_events = song.get("stems", {}).get("drums", [])
    n_pieces = len({ev.get("type", "").lower() for ev in drm_events})
    drm_vel_span = (max((ev.get("velocity", 0.8) for ev in drm_events), default=0.8) - min((ev.get("velocity", 0.8) for ev in drm_events), default=0.8))
    pocket_pts = min(4.5, n_pieces * 0.8 + drm_vel_span * 3.0)
    has_stereo_drums = 3.0 if drm_m.get("side_mid_db", -96.0) > -26.0 else 1.5
    d4 = round(min(12.0, kick_tight + pocket_pts + has_stereo_drums), 2)

    # 5. Lead vs Accompaniment Hierarchy & Stereo Image (14 pts)
    lead_rms = stems_m.get("lead", {}).get("active_rms_db", -30.0)
    gtr_rms = stems_m.get("guitar", {}).get("active_rms_db", -25.0)
    lead_to_gtr = lead_rms - gtr_rms
    if 1.0 <= lead_to_gtr <= 5.5:
        hier_pts = 7.5
    elif lead_to_gtr >= -1.0:
        hier_pts = max(3.5, 7.5 - abs(lead_to_gtr - 3.0) * 0.85)
    else:
        hier_pts = max(1.5, 5.0 + lead_to_gtr * 0.5)
    st_pts = 4.5 if 0.25 <= hp["stereo_corr"] <= 0.88 else 2.5
    mono_lead_bonus = 2.0 if cov["lead_unique_channels"] <= 1 else 0.8
    d5 = round(min(14.0, hier_pts + st_pts + mono_lead_bonus), 2)

    # 6. L3 Score Accuracy, Voice-Leading & Techniques (14 pts)
    is_l3 = song.get("quality_tier") == "L3"
    parity_pts = 4.5 if cov["tab_lead_parity_ok"] else 0.0
    bleed_pen = min(4.5, cov["cross_chord_bleed_count"] * 0.07)
    bleed_pts = max(0.5, 4.5 - bleed_pen)
    slash_bonus = 2.5 if any("/" in c for c in song.get("chords", [])) else 1.2
    romance_style = True
    if song["id"] == "pd_romance_amor":
        gtr_evs = song.get("stems", {}).get("guitar", [])
        avg_per_bar = len(gtr_evs) / max(1, len(song.get("tab_measures", [])))
        romance_style = avg_per_bar >= 8.0
    idiom_pts = (2.5 if is_l3 else 1.5) if romance_style else 0.8
    d6 = round(min(14.0, parity_pts + bleed_pts + slash_bonus + idiom_pts), 2)

    # 7. Mastering Headroom, Reverb & Speaker Translation (10 pts)
    lufs = hp["approx_lufs"]
    lufs_pts = 3.5 if -16.5 <= lufs <= -11.5 else max(1.0, 3.5 - min(abs(lufs + 16.5), abs(lufs + 11.5)) * 0.5)
    crest_pts = 2.5 if 10.0 <= hp["crest_db"] <= 17.5 else 1.5
    clip_pts = 2.0 if cli_hp.get("clipped_samples", 1) == 0 and hp["peak_dbfs"] < -0.15 else 0.0
    spk_diff = abs(spk["approx_lufs"] - lufs)
    spk_pts = 2.0 if (spk["clipped_samples"] if "clipped_samples" in spk else 0) == 0 and spk_diff <= 2.5 and spk["pres_1500_5000_db"] > -16.0 else 1.2
    d7 = round(min(10.0, lufs_pts + crest_pts + clip_pts + spk_pts), 2)

    # 8. Realtime Safety & Zero-Alloc (8 pts)
    rt_ok = cli_hp.get("realtime_allocs", 1) == 0 and cli_hp.get("nan_count", 1) == 0 and cli_hp.get("x_realtime", 0) >= 35.0
    d8 = 8.0 if rt_ok else 0.0

    total = round(d1 + d2 + d3 + d4 + d5 + d6 + d7 + d8, 2)
    return {
        "total_100": total,
        "dimensions": {
            "1_timbre_continuity_18": d1,
            "2_velocity_dynamics_12": d2,
            "3_bass_definition_12": d3,
            "4_drum_pocket_12": d4,
            "5_mix_hierarchy_stereo_14": d5,
            "6_score_idiom_no_bleed_14": d6,
            "7_mastering_speaker_10": d7,
            "8_realtime_safety_8": d8,
        },
        "derived": {
            "lead_to_gtr_db": round(lead_to_gtr, 2),
            "bass_to_gtr_db": round(bass_gtr_diff, 2),
            "bass_reverb_side_db": bass_m.get("low180_side_db"),
            "drums_low_side_db": drm_m.get("low180_side_db"),
            "slapback_512_corr": slap,
        },
    }


def run_renderer(gpl_path: Path, wav_path: Path, metrics_path: Path, speaker: int, mute_mask: int, seconds: float = 0.0) -> Dict[str, Any]:
    cmd = [
        str(RENDERER_BIN),
        "--gpl1", str(gpl_path),
        "--gbank", str(GBANK_PATH),
        "--out-wav", str(wav_path),
        "--metrics-json", str(metrics_path),
        "--speaker", str(speaker),
        "--timbre", "0",
        "--mute-mask", str(mute_mask),
    ]
    if seconds > 0.0:
        cmd.extend(["--seconds", f"{seconds:.2f}"])
    subprocess.run(cmd, check=True)
    return json.loads(metrics_path.read_text(encoding="utf-8"))


def main() -> None:
    parser = argparse.ArgumentParser(description="Render catalog songs via C++ engine & evaluate Music Quality Rubric")
    parser.add_argument("--round", required=True, help="Round label, e.g. round-00-baseline, round-01")
    args = parser.parse_args()

    if not RENDERER_BIN.exists():
        raise SystemExit(f"Missing renderer binary: {RENDERER_BIN}. Please build host_tests first.")

    catalog = json.loads(CATALOG_PATH.read_text(encoding="utf-8"))
    songs_by_id = {s["id"]: s for s in catalog["songs"]}
    l2_pop = next(
        (s for s in catalog["songs"] if s.get("quality_tier") != "L3" and any(ev.get("is_chuck") for ev in s["stems"]["guitar"])),
        next(s for s in catalog["songs"] if s.get("quality_tier") != "L3"),
    )
    target_songs = [songs_by_id[sid] for sid in FLAGSHIP_L3_IDS if sid in songs_by_id] + [l2_pop]

    gbank_unpacked = sample_pack_builder.unpack_gbank_v1(GBANK_PATH.read_bytes())
    search_radius = inspect_engine_search_radius()

    out_dir = QA_WAV_ROOT / args.round
    out_dir.mkdir(parents=True, exist_ok=True)
    QA_DOCS_DIR.mkdir(parents=True, exist_ok=True)

    results: List[Dict[str, Any]] = []
    for song in target_songs:
        sid = song["id"]
        gpl_bytes, events = compile_song_to_gpl1(song)
        gpl_path = out_dir / f"{sid}.gpl1"
        gpl_path.write_bytes(gpl_bytes)

        hp_wav = out_dir / f"{sid}_hp.wav"
        spk_wav = out_dir / f"{sid}_spk.wav"
        cli_hp = run_renderer(gpl_path, hp_wav, out_dir / f"{sid}_hp_cli.json", speaker=0, mute_mask=0, seconds=0.0)
        cli_spk = run_renderer(gpl_path, spk_wav, out_dir / f"{sid}_spk_cli.json", speaker=1, mute_mask=0, seconds=0.0)

        stems_m: Dict[str, Any] = {}
        stem_wavs: Dict[str, Path] = {}
        for sname, mmask in (("lead", 14), ("guitar", 13), ("bass", 11), ("drums", 7)):
            swav = out_dir / f"{sid}_{sname}.wav"
            stem_wavs[sname] = swav
            run_renderer(gpl_path, swav, out_dir / f"{sid}_{sname}_cli.json", speaker=0, mute_mask=mmask, seconds=22.0)
            stems_m[sname] = analyze_stereo_wav(swav)

        hp_m = analyze_stereo_wav(hp_wav)
        spk_m = analyze_stereo_wav(spk_wav)
        slap = detect_fft512_slapback(stem_wavs["guitar"])
        cov = inspect_song_coverage(song, events, gbank_unpacked["zones"], search_radius)
        rubric = score_song_rubric(song, hp_m, spk_m, stems_m, cov, slap, cli_hp)

        results.append({
            "id": sid,
            "title": song["title"],
            "quality_tier": song.get("quality_tier", "L2"),
            "prefer_nylon": bool(song.get("prefer_nylon")),
            "hp_wav": str(hp_wav),
            "spk_wav": str(spk_wav),
            "cli_hp": cli_hp,
            "hp_metrics": hp_m,
            "spk_metrics": spk_m,
            "stems": stems_m,
            "coverage": cov,
            "rubric": rubric,
        })

    avg_score = round(sum(r["rubric"]["total_100"] for r in results) / max(1, len(results)), 2)
    dim_keys = list(results[0]["rubric"]["dimensions"].keys())
    avg_dims = {
        k: round(sum(r["rubric"]["dimensions"][k] for r in results) / len(results), 2)
        for k in dim_keys
    }

    report = {
        "round": args.round,
        "gbank_bytes": GBANK_PATH.stat().st_size,
        "gbank_zones": gbank_unpacked["entry_count"],
        "engine_search_radius_semitones": search_radius,
        "overall_rubric_score_100": avg_score,
        "avg_dimensions": avg_dims,
        "songs": results,
    }
    out_json = QA_DOCS_DIR / f"{args.round}-metrics.json"
    out_json.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")

    print(f"=== Music Expert QA [{args.round}] | gbank={report['gbank_zones']} zones ({report['gbank_bytes']/1024:.1f} KB) | Overall={avg_score:.2f}/100 ===")
    for r in results:
        rb = r["rubric"]
        dv = rb["derived"]
        print(
            f"  - {r['id']:<20} {rb['total_100']:5.2f}/100 | LUFS={r['hp_metrics']['approx_lufs']:5.1f} Crest={r['hp_metrics']['crest_db']:4.1f} "
            f"| Lead-Gtr={dv['lead_to_gtr_db']:+5.2f}dB BassSide={dv['bass_reverb_side_db']:+5.1f}dB Slap={dv['slapback_512_corr']:.4f} "
            f"| Hit={r['coverage']['sample_zone_hit_pct']:5.1f}% Sus={r['coverage']['sustain_coverage_pct']:5.1f}% Bleed={r['coverage']['cross_chord_bleed_count']}"
        )
    print(f"Saved: {out_json}")


if __name__ == "__main__":
    main()
