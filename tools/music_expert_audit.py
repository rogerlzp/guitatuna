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
sys.path.insert(0, str(REPO_ROOT / "tools"))
import sample_pack_builder  # noqa: E402
from music_qa import metrics_v2 as m2  # noqa: E402

CATALOG_PATH = REPO_ROOT / "android-app" / "app" / "src" / "main" / "assets" / "catalog.json"
GBANK_PATH = REPO_ROOT / "android-app" / "app" / "src" / "main" / "assets" / "samples" / "guitar_v1.gbank"
ENGINE_CORE_CPP = REPO_ROOT / "android-app" / "app" / "src" / "main" / "cpp" / "engine" / "src" / "AudioEngineCore.cpp"
RENDERER_BIN = Path("/tmp/guitar_engine_host_build/guitar_song_renderer")
DEFAULT_GPL1_DIR = REPO_ROOT / "android-app" / "app" / "build" / "gpl1-golden"
DEFAULT_OUT_ROOT = REPO_ROOT / "artifacts" / "music-qa"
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


def inspect_zone_hits_and_parity(
    song: Dict[str, Any],
    events: List[Dict[str, Any]],
    zones: List[Dict[str, Any]],
    search_radius: float,
) -> Dict[str, Any]:
    total_pitched = 0
    hit_pitched = 0

    def has_zone(midi: float, instr_id: int, vel: int, rr: int) -> bool:
        desired_rr2 = rr & 1
        best_sc = 1e9
        found = False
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
            if sc < best_sc:
                best_sc = sc
                found = True
        return found

    prefer_nylon = bool(song.get("prefer_nylon"))
    has_steel = any(z["instrument_id"] == 3 for z in zones)
    has_nylon = any(z["instrument_id"] == 0 for z in zones)
    gtr_instr = 0 if (prefer_nylon and has_nylon) else (3 if has_steel else 0)

    rr_seq = 0
    for ev in events:
        stem = ev["stem"]
        if stem == 3 or ev["articulation"] == 2:
            continue
        rr = rr_seq
        rr_seq += 1
        instr = 1 if stem == 2 else gtr_instr
        total_pitched += 1
        if has_zone(float(ev["midi_note"]), instr, ev["velocity"], rr):
            hit_pitched += 1

    tun_midis = [40, 45, 50, 55, 59, 64]
    tab_midis = []
    for m in song.get("tab_measures", []):
        for tev in m.get("events", []):
            for n in tev.get("notes", []):
                s_idx = len(tun_midis) - int(n["string"])
                if 0 <= s_idx < len(tun_midis):
                    tab_midis.append(tun_midis[s_idx] + int(n["fret"]))
    lead_midis = [m for lev in song.get("stems", {}).get("lead", []) for m in lev.get("midis", [])]

    return {
        "sample_zone_hit_pct": round(100.0 * hit_pitched / max(1, total_pitched), 2),
        "tab_lead_parity_ok": (tab_midis == lead_midis) if song.get("quality_tier") == "L3" else True,
    }


def extract_chord_transitions(song: Dict[str, Any]) -> List[Tuple[float, str, str]]:
    bpm = int(_clamp(song.get("bpm", 80), 40, 240))
    bpb = max(1, int(song.get("beats_per_bar", 4)))
    ms_per_beat = 60000.0 / float(bpm)
    last_ch: str | None = None
    transitions: List[Tuple[float, str, str]] = []
    for m_idx, measure in enumerate(song.get("tab_measures", [])):
        for tev in measure.get("events", []):
            ch = tev.get("chord")
            if ch and ch != last_ch:
                t_sec = ((m_idx * bpb + (float(tev.get("beat", 1.0)) - 1.0)) * ms_per_beat) / 1000.0
                if last_ch is not None:
                    transitions.append((t_sec, last_ch, ch))
                last_ch = ch
    return transitions


def run_renderer(
    gpl_path: Path | None,
    wav_path: Path,
    metrics_path: Path,
    speaker: int,
    mute_mask: int,
    seconds: float = 0.0,
    bypass_dynamics: bool = False,
    impulse_test: bool = False,
    master_trim_db: float = 0.0,
) -> Dict[str, Any]:
    cmd = [
        str(RENDERER_BIN),
        "--gbank", str(GBANK_PATH),
        "--out-wav", str(wav_path),
        "--metrics-json", str(metrics_path),
        "--speaker", str(speaker),
        "--timbre", "0",
        "--mute-mask", str(mute_mask),
    ]
    if impulse_test:
        cmd.extend(["--impulse-test", "1"])
    elif gpl_path is not None:
        cmd.extend(["--gpl1", str(gpl_path)])
    if bypass_dynamics:
        cmd.extend(["--bypass-dynamics", "1"])
    if abs(master_trim_db) > 1e-4:
        cmd.extend(["--master-trim-db", f"{master_trim_db:.4f}"])
    if seconds > 0.0:
        cmd.extend(["--seconds", f"{seconds:.2f}"])
    subprocess.run(cmd, check=True)
    return json.loads(metrics_path.read_text(encoding="utf-8"))


def run_global_probes(out_dir: Path) -> Tuple[Dict[str, Any], Dict[str, Any]]:
    ir_wav = out_dir / "probe_impulse_hp.wav"
    ir_cli = run_renderer(
        gpl_path=None,
        wav_path=ir_wav,
        metrics_path=out_dir / "probe_impulse_hp_cli.json",
        speaker=0,
        mute_mask=0,
        seconds=1.0,
        bypass_dynamics=True,
        impulse_test=True,
    )
    ir_st, sr_ir = m2.read_wav_stereo_f64(ir_wav)
    ir_metrics = m2.analyze_impulse_response(ir_st, sr_ir)
    ir_metrics["cli"] = ir_cli

    sustain_probes: Dict[str, Any] = {}
    probe_specs = [
        ("steel", m2.PROBE_GUITAR_MIDIS),
        ("nylon", m2.PROBE_GUITAR_MIDIS),
        ("bass", m2.PROBE_BASS_MIDIS),
    ]
    slot_sec = 7.0
    note_dur_sec = 6.0
    for kind, midis in probe_specs:
        gpl_bytes, evs = m2.build_probe_gpl1(kind, midis, m2.PROBE_VELOCITIES, note_dur_sec=note_dur_sec, slot_sec=slot_sec)
        gpl_path = out_dir / f"probe_{kind}.gpl1"
        wav_path = out_dir / f"probe_{kind}.wav"
        gpl_path.write_bytes(gpl_bytes)
        run_renderer(
            gpl_path=gpl_path,
            wav_path=wav_path,
            metrics_path=out_dir / f"probe_{kind}_cli.json",
            speaker=0,
            mute_mask=0,
            seconds=0.0,
            bypass_dynamics=True,
        )
        st, sr = m2.read_wav_stereo_f64(wav_path)
        notes_out: List[Dict[str, Any]] = []
        for idx, ev in enumerate(evs):
            s = int(round(idx * slot_sec * sr))
            e = min(len(st), int(round((idx + 1) * slot_sec * sr)))
            if e - s < sr:
                continue
            mono = 0.5 * (st[s:e, 0] + st[s:e, 1])
            nm = m2.analyze_sustain_note(mono, sr, note_dur_sec)
            notes_out.append({
                "midi": ev["midi_note"],
                "velocity": ev["velocity"],
                **nm,
            })
        t30s = [n["t30_sec"] for n in notes_out]
        steps = [n["max_step_db"] for n in notes_out]
        sustain_probes[kind] = {
            "count": len(notes_out),
            "mean_t30_sec": round(float(np.mean(t30s)) if t30s else 0.0, 3),
            "min_t30_sec": round(float(np.min(t30s)) if t30s else 0.0, 3),
            "max_step_db": round(float(np.max(steps)) if steps else 0.0, 3),
            "notes": notes_out,
        }
    return ir_metrics, sustain_probes


def main() -> None:
    parser = argparse.ArgumentParser(description="Render catalog songs via C++ engine & evaluate Rubric v2")
    parser.add_argument("--round", required=True, help="Round label, e.g. round-03r, round-04")
    parser.add_argument("--gpl1-dir", type=Path, default=DEFAULT_GPL1_DIR, help="Directory with Kotlin-compiled <id>.gpl1")
    parser.add_argument("--set", dest="song_set", choices=["dev", "holdout", "all"], default="all", help="Song split")
    parser.add_argument("--out-root", type=Path, default=DEFAULT_OUT_ROOT, help="Output directory root for WAVs")
    parser.add_argument("--legacy-python-compiler", action="store_true", help="Use legacy Python mirror compiler instead of Kotlin golden")
    parser.add_argument("--parity-check", action="store_true", help="Compare Python mirror compiler bytes vs Kotlin golden")
    parser.add_argument("--strict-exit", action="store_true", help="Exit with code 1 if any hard gate fails")
    args = parser.parse_args()

    if not RENDERER_BIN.exists():
        raise SystemExit(f"Missing renderer binary: {RENDERER_BIN}. Please build host_tests first.")

    catalog = json.loads(CATALOG_PATH.read_text(encoding="utf-8"))
    songs_by_id = {s["id"]: s for s in catalog["songs"]}
    chords_chroma_map = {
        c["symbol"]: c["chroma"]
        for c in catalog.get("chords", [])
        if isinstance(c.get("chroma"), list) and len(c["chroma"]) == 12
    }

    if args.song_set == "dev":
        target_ids = list(m2.DEV_SONG_IDS)
    elif args.song_set == "holdout":
        target_ids = list(m2.HOLDOUT_SONG_IDS)
    else:
        target_ids = list(m2.DEV_SONG_IDS) + list(m2.HOLDOUT_SONG_IDS)
    target_songs = [songs_by_id[sid] for sid in target_ids if sid in songs_by_id]

    gbank_unpacked = sample_pack_builder.unpack_gbank_v1(GBANK_PATH.read_bytes())
    search_radius = inspect_engine_search_radius()

    out_dir = args.out_root / args.round
    out_dir.mkdir(parents=True, exist_ok=True)
    QA_DOCS_DIR.mkdir(parents=True, exist_ok=True)

    ir_metrics, sustain_probes = run_global_probes(out_dir)

    results: List[Dict[str, Any]] = []
    parity_diffs: List[Dict[str, Any]] = []

    for song in target_songs:
        sid = song["id"]
        split = "dev" if sid in m2.DEV_SONG_IDS else ("holdout" if sid in m2.HOLDOUT_SONG_IDS else "other")

        if args.legacy_python_compiler:
            gpl_bytes, _ = compile_song_to_gpl1(song)
            gpl_path = out_dir / f"{sid}.gpl1"
            gpl_path.write_bytes(gpl_bytes)
        else:
            golden_path = args.gpl1_dir / f"{sid}.gpl1"
            if not golden_path.is_file():
                raise SystemExit(
                    f"Missing Kotlin GPL1 golden: {golden_path}. "
                    "Please run A1: ./android-app/gradlew -p android-app testDebugUnitTest --tests '*Gpl1GoldenExportTest*' --offline"
                )
            gpl_bytes = golden_path.read_bytes()
            gpl_path = out_dir / f"{sid}.gpl1"
            gpl_path.write_bytes(gpl_bytes)

            if args.parity_check:
                py_bytes, _ = compile_song_to_gpl1(song)
                if py_bytes != gpl_bytes:
                    parity_diffs.append({
                        "id": sid,
                        "kotlin_bytes": len(gpl_bytes),
                        "python_bytes": len(py_bytes),
                    })

        _, events = m2.decode_gpl1(gpl_bytes)
        trim_db = float(song.get("loudness_trim_db", 0.0) or 0.0)

        hp_wav = out_dir / f"{sid}_hp.wav"
        spk_wav = out_dir / f"{sid}_spk.wav"
        cli_hp = run_renderer(gpl_path, hp_wav, out_dir / f"{sid}_hp_cli.json", speaker=0, mute_mask=0, master_trim_db=trim_db)
        cli_spk = run_renderer(gpl_path, spk_wav, out_dir / f"{sid}_spk_cli.json", speaker=1, mute_mask=0, master_trim_db=trim_db)

        stems_m: Dict[str, Dict[str, float]] = {}
        stem_arrays: Dict[str, np.ndarray] = {}
        for sname, mmask in (("lead", 14), ("guitar", 13), ("bass", 11), ("drums", 7)):
            swav = out_dir / f"{sid}_{sname}.wav"
            run_renderer(gpl_path, swav, out_dir / f"{sid}_{sname}_cli.json", speaker=0, mute_mask=mmask)
            st_arr, _ = m2.read_wav_stereo_f64(swav)
            stem_arrays[sname] = st_arr
            stems_m[sname] = m2.analyze_stereo_and_bands(st_arr, SR)

        hp_arr, _ = m2.read_wav_stereo_f64(hp_wav)
        spk_arr, _ = m2.read_wav_stereo_f64(spk_wav)
        hp_m = m2.analyze_stereo_and_bands(hp_arr, SR)
        spk_m = m2.analyze_stereo_and_bands(spk_arr, SR)

        n_gb = min(len(stem_arrays["guitar"]), len(stem_arrays["bass"]))
        gtr_plus_bass = stem_arrays["guitar"][:n_gb] + stem_arrays["bass"][:n_gb]
        transitions = extract_chord_transitions(song)
        chord_audio_m = m2.analyze_chord_transitions_audio(gtr_plus_bass, SR, transitions, chords_chroma_map)

        cov = inspect_zone_hits_and_parity(song, events, gbank_unpacked["zones"], search_radius)
        probe_kind = "nylon" if song.get("prefer_nylon") else "steel"
        rubric = m2.score_song_v2(
            song=song,
            events=events,
            hp_m=hp_m,
            spk_m=spk_m,
            stems_m=stems_m,
            probe_notes=sustain_probes[probe_kind]["notes"],
            sample_zone_hit_pct=cov["sample_zone_hit_pct"],
            chord_audio_m=chord_audio_m,
            ir_m=ir_metrics,
            tab_lead_parity_ok=cov["tab_lead_parity_ok"],
            cli_hp=cli_hp,
            cli_spk=cli_spk,
        )

        results.append({
            "id": sid,
            "title": song["title"],
            "split": split,
            "quality_tier": song.get("quality_tier", "L2"),
            "prefer_nylon": bool(song.get("prefer_nylon")),
            "loudness_trim_db": trim_db,
            "hp_wav": str(hp_wav),
            "spk_wav": str(spk_wav),
            "cli_hp": cli_hp,
            "cli_spk": cli_spk,
            "hp_metrics": hp_m,
            "spk_metrics": spk_m,
            "stems": stems_m,
            "chord_audio": chord_audio_m,
            "coverage": cov,
            "rubric": rubric,
        })

    def _avg_total(items: List[Dict[str, Any]]) -> float | None:
        if not items:
            return None
        return round(sum(r["rubric"]["total_100"] for r in items) / len(items), 2)

    dev_items = [r for r in results if r["split"] == "dev"]
    hold_items = [r for r in results if r["split"] == "holdout"]
    dim_keys = list(results[0]["rubric"]["dimensions"].keys())
    avg_dims: Dict[str, float | None] = {}
    for k in dim_keys:
        vals = [r["rubric"]["dimensions"][k] for r in results if r["rubric"]["dimensions"][k] is not None]
        avg_dims[k] = round(sum(vals) / len(vals), 2) if vals else None

    lufs_vals = [r["hp_metrics"]["lufs_bs1770"] for r in results]
    lufs_spread = round(max(lufs_vals) - min(lufs_vals), 2) if lufs_vals else 0.0
    hard_gates_all_passed = all(r["rubric"]["hard_gates"]["passed"] for r in results)

    parity_summary = None
    if args.parity_check and not args.legacy_python_compiler:
        parity_summary = {
            "total": len(results),
            "exact_match_count": len(results) - len(parity_diffs),
            "mismatches": parity_diffs,
        }

    report = {
        "rubric_version": "v2",
        "round": args.round,
        "song_set": args.song_set,
        "compiler_source": "legacy_python" if args.legacy_python_compiler else "kotlin_golden",
        "gbank_bytes": GBANK_PATH.stat().st_size,
        "gbank_zones": gbank_unpacked["entry_count"],
        "engine_search_radius_semitones": search_radius,
        "hard_gates_all_passed": hard_gates_all_passed,
        "catalog_lufs_spread_lu": lufs_spread,
        "dev_avg_100": _avg_total(dev_items),
        "holdout_avg_100": _avg_total(hold_items),
        "all_avg_100": _avg_total(results),
        "avg_dimensions": avg_dims,
        "impulse_response": ir_metrics,
        "sustain_probes": {
            k: {sk: sv for sk, sv in v.items() if sk != "notes"}
            for k, v in sustain_probes.items()
        },
        "sustain_probe_notes": {k: v["notes"] for k, v in sustain_probes.items()},
        "compiler_parity": parity_summary,
        "songs": results,
    }
    out_json = QA_DOCS_DIR / f"{args.round}-metrics.json"
    out_json.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")

    print(
        f"=== Rubric v2 QA [{args.round}] | set={args.song_set} ({len(results)} songs) | "
        f"all={report['all_avg_100']} dev={report['dev_avg_100']} holdout={report['holdout_avg_100']} | "
        f"hard_gates={'PASS' if hard_gates_all_passed else 'FAIL'} | LUFS_spread={lufs_spread:.2f} LU ==="
    )
    print(
        f"  IR: fr_dev_std={ir_metrics['fr_dev_std_db']} dB, discrete_echo={ir_metrics['discrete_echo_db']} dB | "
        + " ".join(f"{k}_t30={v['mean_t30_sec']}s(step={v['max_step_db']}dB)" for k, v in sustain_probes.items())
    )
    for r in results:
        rb = r["rubric"]
        hg = rb["hard_gates"]
        ca = r["chord_audio"]
        print(
            f"  - [{r['split']:<7}] {r['id']:<24} {rb['total_100']:5.2f}/100 | "
            f"Gate={'OK' if hg['passed'] else 'FAIL'}(tp={hg['hp_true_peak_dbtp']:+.2f}/{hg['spk_true_peak_dbtp']:+.2f}) | "
            f"LUFS={r['hp_metrics']['lufs_bs1770']:5.1f}/{r['spk_metrics']['lufs_bs1770']:5.1f} | "
            f"BleedMed={ca['median_dissonant_ratio']:.3f} Keep={ca['common_tone_retain_rate']*100:5.1f}%"
        )
    print(f"Saved: {out_json}")
    if args.strict_exit and not hard_gates_all_passed:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
