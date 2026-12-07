#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
DaishuTuner Rubric v2 — Product-Truth Acoustic & Harmonic Metrics.

Every metric here operates strictly on rendered WAV audio and/or Kotlin-compiled
GPL1 binaries (never on Python mirror compilers or PCM metadata approximations).
"""

from __future__ import annotations

import math
import struct
import wave
from pathlib import Path
from typing import Any, Dict, List, Optional, Sequence, Tuple

import numpy as np
from scipy.ndimage import median_filter
from scipy.signal import lfilter, resample_poly

SR = 48000
GPL1_MAGIC = 0x314C5047
DEFAULT_PPQ = 960

DEV_SONG_IDS: List[str] = [
    "pd_songbie",
    "pd_kangdingqingge",
    "pd_house_rising_sun",
    "pd_canon_full",
    "pd_romance_amor",
    "pd_greensleeves",
    "pd_bella_ciao",
    "pd_korobeiniki_tetris",
    "pd_ode_to_joy",
    "pd_bourree_em",
    "pd_amazing_grace",
    "uku_twinkle",
]

HOLDOUT_SONG_IDS: List[str] = [
    "pd_molihua",
    "pd_honghegu",
    "pd_scarborough_fair",
    "pd_fur_elise",
    "pd_tarrega_adelita",
    "pd_auld_lang_syne_dropd",
]

PROBE_GUITAR_MIDIS: List[int] = [40, 45, 50, 55, 59, 64, 69, 76, 79]
PROBE_BASS_MIDIS: List[int] = [33, 38, 40, 45, 50]
PROBE_VELOCITIES: List[int] = [60, 90, 115]

# ITU-R BS.1770-4 K-weighting coefficients at 48 kHz
_KB1 = np.array([1.53512485958697, -2.69169618940638, 1.19839281085285], dtype=np.float64)
_KA1 = np.array([1.0, -1.69065929318241, 0.73248077421585], dtype=np.float64)
_KB2 = np.array([1.0, -2.0, 1.0], dtype=np.float64)
_KA2 = np.array([1.0, -1.99004745483398, 0.99007225036621], dtype=np.float64)


def clamp(v: float, lo: float, hi: float) -> float:
    return lo if v < lo else (hi if v > hi else v)


def read_wav_stereo_f64(path: Path) -> Tuple[np.ndarray, int]:
    with wave.open(str(path), "rb") as wf:
        sr = wf.getframerate()
        nch = wf.getnchannels()
        raw = wf.readframes(wf.getnframes())
    arr = np.frombuffer(raw, dtype=np.int16).astype(np.float64) / 32768.0
    if nch == 1:
        arr = np.column_stack([arr, arr])
    else:
        arr = arr.reshape(-1, nch)[:, :2]
    return arr, sr


def decode_gpl1(data: bytes) -> Tuple[Dict[str, Any], List[Dict[str, Any]]]:
    """Decode GPL1 binary (32-byte Gpl1Header + N x 16-byte EventRecord)."""
    if len(data) < 32:
        raise ValueError(f"GPL1 too short: {len(data)} bytes")
    (
        magic,
        version,
        ppq,
        bpm,
        beats_per_bar,
        total_bars,
        total_ticks,
        event_count,
        loop_start_tick,
        loop_end_tick,
    ) = struct.unpack("<IHHHHIIIII", data[:32])
    if magic != GPL1_MAGIC or version != 1:
        raise ValueError(f"Invalid GPL1 header: magic={hex(magic)}, version={version}")
    expected_len = 32 + event_count * 16
    if len(data) < expected_len:
        raise ValueError(f"Truncated GPL1 body: expected {expected_len}, got {len(data)}")

    events: List[Dict[str, Any]] = []
    offset = 32
    for _ in range(event_count):
        tick, dur_ticks, stem, str_ch, midi, vel, art, dtype, pan_q7, flags = struct.unpack(
            "<iiBBBBBBbB", data[offset : offset + 16]
        )
        offset += 16
        events.append({
            "tick": tick,
            "duration_ticks": dur_ticks,
            "stem": stem,
            "string_channel": str_ch,
            "midi_note": midi,
            "velocity": vel,
            "articulation": art,
            "drum_type": dtype,
            "pan_q7": pan_q7,
            "flags": flags,
        })

    header = {
        "magic": magic,
        "version": version,
        "ppq": ppq,
        "bpm": bpm,
        "beats_per_bar": beats_per_bar,
        "total_bars": total_bars,
        "total_ticks": total_ticks,
        "event_count": event_count,
        "loop_start_tick": loop_start_tick,
        "loop_end_tick": loop_end_tick,
    }
    return header, events


def build_probe_gpl1(
    kind: str,
    midi_notes: Sequence[int],
    velocities: Sequence[int],
    note_dur_sec: float = 6.0,
    slot_sec: float = 7.0,
) -> Tuple[bytes, List[Dict[str, Any]]]:
    """Generate a single-note sustain probe GPL1 at bpm=60, ppq=960 (960 ticks = 1 sec)."""
    ppq = DEFAULT_PPQ
    bpm = 60
    beats_per_bar = 4
    dur_ticks = int(round(note_dur_sec * ppq))
    slot_ticks = int(round(slot_sec * ppq))

    if kind == "steel":
        stem, str_ch, flags = 1, 1, 0
    elif kind == "nylon":
        stem, str_ch, flags = 1, 1, 1
    elif kind == "bass":
        stem, str_ch, flags = 2, 7, 0
    else:
        raise ValueError(f"Unknown probe kind: {kind}")

    events: List[Dict[str, Any]] = []
    idx = 0
    for midi in midi_notes:
        for vel in velocities:
            tick = idx * slot_ticks
            events.append({
                "tick": tick,
                "duration_ticks": dur_ticks,
                "stem": stem,
                "string_channel": str_ch,
                "midi_note": int(midi),
                "velocity": int(vel),
                "articulation": 0,
                "drum_type": 0,
                "pan_q7": 0,
                "flags": flags,
            })
            idx += 1

    total_ticks = max(ppq * 4, idx * slot_ticks)
    total_bars = max(1, (total_ticks + ppq * beats_per_bar - 1) // (ppq * beats_per_bar))
    header = struct.pack(
        "<IHHHHIIIII",
        GPL1_MAGIC,
        1,
        ppq,
        bpm,
        beats_per_bar,
        total_bars,
        total_ticks,
        len(events),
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
        for ev in events
    )
    return header + body, events


def _ensure_stereo_f64(st: np.ndarray) -> np.ndarray:
    arr = np.asarray(st, dtype=np.float64)
    if arr.ndim == 1:
        return np.column_stack([arr, arr])
    if arr.shape[1] == 1:
        return np.column_stack([arr[:, 0], arr[:, 0]])
    return arr[:, :2]


def k_weight_stereo(st: np.ndarray, sr: int = SR) -> np.ndarray:
    if sr != 48000:
        raise ValueError(f"BS.1770 48kHz coefficients require sr=48000, got {sr}")
    arr = _ensure_stereo_f64(st)
    y = lfilter(_KB1, _KA1, arr, axis=0)
    y = lfilter(_KB2, _KA2, y, axis=0)
    return y


def compute_lufs_bs1770(st: np.ndarray, sr: int = SR) -> float:
    """ITU-R BS.1770-4 integrated stereo loudness (LUFS) with channel sum & dual gating."""
    y = k_weight_stereo(st, sr)
    wlen = int(round(0.4 * sr))
    hop = int(round(0.1 * sr))
    if len(y) < wlen:
        z = float(np.mean(y[:, 0] ** 2) + np.mean(y[:, 1] ** 2))
        return -70.0 if z <= 1e-18 else float(-0.691 + 10.0 * math.log10(z))

    zs: List[float] = []
    lks: List[float] = []
    for start in range(0, len(y) - wlen + 1, hop):
        seg = y[start : start + wlen]
        z = float(np.mean(seg[:, 0] ** 2) + np.mean(seg[:, 1] ** 2))
        lk = -0.691 + 10.0 * math.log10(z + 1e-18)
        if lk > -70.0:
            zs.append(z)
            lks.append(lk)
    if not zs:
        return -70.0
    avg_abs = sum(zs) / len(zs)
    rel_gate = -0.691 + 10.0 * math.log10(avg_abs + 1e-18) - 10.0
    gated = [z for z, lk in zip(zs, lks) if lk >= rel_gate]
    if not gated:
        return -70.0
    return float(-0.691 + 10.0 * math.log10((sum(gated) / len(gated)) + 1e-18))


def compute_lra_lu(st: np.ndarray, sr: int = SR) -> float:
    """EBU Tech 3342 short-term loudness range (P95 - P10, 3s window, -20 LU gate)."""
    y = k_weight_stereo(st, sr)
    wlen = int(round(3.0 * sr))
    if len(y) < wlen:
        wlen = int(round(1.0 * sr))
    if len(y) < wlen:
        return 0.0
    hop = int(round(0.1 * sr))

    zs: List[float] = []
    lks: List[float] = []
    for start in range(0, len(y) - wlen + 1, hop):
        seg = y[start : start + wlen]
        z = float(np.mean(seg[:, 0] ** 2) + np.mean(seg[:, 1] ** 2))
        lk = -0.691 + 10.0 * math.log10(z + 1e-18)
        if lk > -70.0:
            zs.append(z)
            lks.append(lk)
    if len(zs) < 3:
        return 0.0
    rel_gate = -0.691 + 10.0 * math.log10((sum(zs) / len(zs)) + 1e-18) - 20.0
    gated_lks = [lk for lk in lks if lk >= rel_gate]
    if len(gated_lks) < 3:
        return 0.0
    return float(np.percentile(gated_lks, 95) - np.percentile(gated_lks, 10))


def compute_true_peak_dbtp(st: np.ndarray, sr: int = SR) -> float:
    """4x oversampled true peak in dBTP using polyphase FIR resampling."""
    arr = _ensure_stereo_f64(st)
    if len(arr) == 0:
        return -120.0
    up = resample_poly(arr, 4, 1, axis=0)
    peak = float(np.max(np.abs(up)))
    return float(20.0 * math.log10(max(peak, 1e-12)))


def _active_rms_db(st: np.ndarray, sr: int = SR) -> float:
    arr = _ensure_stereo_f64(st)
    win = int(round(0.1 * sr))
    n = (len(arr) // win) * win
    if n < win:
        return -96.0
    mono = 0.5 * (arr[:n, 0] + arr[:n, 1])
    blocks = mono.reshape(-1, win)
    b_rms = np.sqrt(np.mean(blocks ** 2, axis=1) + 1e-18)
    peak_b = float(np.max(b_rms))
    if peak_b < 1e-5:
        return -96.0
    active = b_rms[b_rms > peak_b * 0.08]
    if len(active) == 0:
        return -96.0
    return float(20.0 * math.log10(float(np.sqrt(np.mean(active ** 2))) + 1e-12))


def analyze_sustain_note(mono: np.ndarray, sr: int = SR, note_dur_sec: float = 6.0) -> Dict[str, float]:
    """Measure real rendered T30 decay and loop/splice discontinuity steps on a single note."""
    sig = np.asarray(mono, dtype=np.float64)
    hop = int(round(0.010 * sr))  # 10 ms
    win = int(round(0.030 * sr))  # 30 ms Hann window (eliminates 82Hz E2 beating ripple)
    if len(sig) < win + hop:
        return {"peak_dbfs": -96.0, "t30_sec": 0.0, "max_step_db": 0.0}

    hann = np.hanning(win)
    hann = hann / np.sqrt(np.mean(hann ** 2))
    n_frames = (len(sig) - win) // hop + 1
    rms = np.empty(n_frames, dtype=np.float64)
    for idx in range(n_frames):
        s = idx * hop
        rms[idx] = math.sqrt(float(np.mean((sig[s : s + win] * hann) ** 2)) + 1e-18)
    wdb = 20.0 * np.log10(rms + 1e-12)

    search_peak_end = min(n_frames, int(round(0.250 / 0.010)))
    i_peak = int(np.argmax(wdb[:search_peak_end]))
    peak_db = float(wdb[i_peak])
    if peak_db < -60.0:
        return {"peak_dbfs": round(peak_db, 2), "t30_sec": 0.0, "max_step_db": 0.0}

    # T30 (with T20*1.5 extrapolation if note ends before -30 dB)
    t30_sec = float(note_dur_sec)
    below_30 = np.where(wdb[i_peak:] <= peak_db - 30.0)[0]
    if len(below_30) > 0:
        t30_sec = float(below_30[0] * 0.010)
    else:
        below_20 = np.where(wdb[i_peak:] <= peak_db - 20.0)[0]
        if len(below_20) > 0:
            t30_sec = min(float(note_dur_sec), float(below_20[0] * 0.010 * 1.5))

    # Discontinuity check after attack (+50ms .. note_end - 350ms while above -55 dBFS and peak-35 dB)
    i_start = i_peak + 5
    i_max_end = min(n_frames, int(round(max(0.0, note_dur_sec - 0.35) / 0.010)))
    below_floor = np.where(
        (wdb[i_start:] < max(-55.0, peak_db - 35.0))
    )[0]
    i_end = i_max_end
    if len(below_floor) > 0:
        i_end = min(i_end, i_start + int(below_floor[0]))

    max_step_db = 0.0
    if i_end - i_start > 4:
        # 30ms stride (3 hops) matches the 30ms window width cleanly
        diffs = np.abs(wdb[i_start + 3 : i_end] - wdb[i_start : i_end - 3])
        if len(diffs) > 0:
            max_step_db = float(np.max(diffs))

    return {
        "peak_dbfs": round(peak_db, 2),
        "t30_sec": round(t30_sec, 3),
        "max_step_db": round(max_step_db, 3),
    }


def analyze_impulse_response(ir_st: np.ndarray, sr: int = SR) -> Dict[str, Any]:
    """Measure 200Hz-8kHz 1/3-oct flatness and >10ms discrete slapback echoes from IR."""
    arr = _ensure_stereo_f64(ir_st)
    h = 0.5 * (arr[:, 0] + arr[:, 1])
    if len(h) < 512:
        return {"peak_idx": 0, "fr_dev_std_db": 99.0, "discrete_echo_db": 0.0}

    search_n = min(len(h), 256)
    i0 = int(np.argmax(np.abs(h[:search_n])))
    peak = float(abs(h[i0]))
    if peak < 1e-8:
        return {"peak_idx": i0, "fr_dev_std_db": 99.0, "discrete_echo_db": 0.0}

    n_fft = 8192
    seg = np.zeros(n_fft, dtype=np.float64)
    avail = min(n_fft, len(h) - i0)
    seg[:avail] = h[i0 : i0 + avail]
    spec_p = np.abs(np.fft.rfft(seg)) ** 2
    freqs = np.fft.rfftfreq(n_fft, 1.0 / sr)

    band_dbs: List[float] = []
    factor = 2.0 ** (1.0 / 6.0)
    for k in range(17):  # 200 Hz .. 8063 Hz (1/3-octave centers)
        fc = 200.0 * (2.0 ** (k / 3.0))
        mask = (freqs >= fc / factor) & (freqs <= fc * factor)
        if np.any(mask):
            p = float(np.mean(spec_p[mask]))
            band_dbs.append(10.0 * math.log10(p + 1e-18))
    fr_dev_std_db = float(np.std(band_dbs)) if band_dbs else 99.0

    start_tail = i0 + int(round(0.010 * sr))  # >10 ms
    discrete_echo_db = -96.0
    if start_tail + 64 < len(h):
        tail = np.abs(h[start_tail:])
        env = median_filter(tail, size=65)
        spikes = tail[tail > 3.0 * np.maximum(env, peak * 1e-5)]
        if len(spikes) > 0:
            max_spike = float(np.max(spikes))
            discrete_echo_db = float(20.0 * math.log10(max_spike / peak))

    return {
        "peak_idx": i0,
        "fr_dev_std_db": round(fr_dev_std_db, 3),
        "discrete_echo_db": round(discrete_echo_db, 2),
    }


def analyze_chord_transitions_audio(
    gtr_plus_bass_st: np.ndarray,
    sr: int,
    transitions: Sequence[Tuple[float, str, str]],
    chords_chroma_map: Dict[str, Sequence[float]],
) -> Dict[str, Any]:
    """
    Measure cross-chord dissonant bleed and common-tone sustain continuity directly from audio.
    Uses 4096-pt Hann STFT zero-padded to 8192 for crisp pitch-class resolution down to 75 Hz.
    """
    arr = _ensure_stereo_f64(gtr_plus_bass_st)
    mono = 0.5 * (arr[:, 0] + arr[:, 1])
    win_len = 4096
    n_fft = 8192
    hop = 512
    if len(mono) < win_len or not transitions:
        return {
            "median_dissonant_ratio": 0.0,
            "p90_dissonant_ratio": 0.0,
            "common_tone_retain_rate": 1.0,
            "median_common_drop_db": 0.0,
            "n_transitions": 0,
            "n_common_transitions": 0,
        }

    hann = np.hanning(win_len)
    n_frames = (len(mono) - win_len) // hop + 1
    idx_base = np.arange(win_len)[None, :] + (np.arange(n_frames) * hop)[:, None]
    frames = mono[idx_base] * hann[None, :]
    spec_p = np.abs(np.fft.rfft(frames, n=n_fft, axis=1)) ** 2

    freqs = np.fft.rfftfreq(n_fft, 1.0 / sr)
    valid_f = (freqs >= 75.0) & (freqs <= 2000.0)
    f_sub = freqs[valid_f]
    midi_f = 69.0 + 12.0 * np.log2(f_sub / 440.0)
    nearest = np.round(midi_f)
    tol = np.where(f_sub < 120.0, 0.45, 0.35)
    bin_ok = np.abs(midi_f - nearest) <= tol
    valid_bins = np.where(valid_f)[0][bin_ok]
    bin_pcs = (nearest[bin_ok].astype(int) % 12)

    chroma = np.zeros((n_frames, 12), dtype=np.float64)
    p_sub = spec_p[:, valid_bins]
    for pc in range(12):
        m = bin_pcs == pc
        if np.any(m):
            chroma[:, pc] = np.sum(p_sub[:, m], axis=1)

    frame_times = (np.arange(n_frames) * hop + win_len * 0.5) / float(sr)
    global_med_e = float(np.median(np.sum(chroma, axis=1)))
    silence_floor = max(1e-6, global_med_e * 0.01)

    dissonant_ratios: List[float] = []
    common_drops_db: List[float] = []

    for t_c, prev_ch, next_ch in transitions:
        if prev_ch == next_ch:
            continue
        if prev_ch not in chords_chroma_map or next_ch not in chords_chroma_map:
            continue
        prev_pcs = {pc for pc, v in enumerate(chords_chroma_map[prev_ch]) if v > 0.01}
        next_pcs = {pc for pc, v in enumerate(chords_chroma_map[next_ch]) if v > 0.01}
        dissonant_pcs = sorted(prev_pcs - next_pcs)
        common_pcs = sorted(prev_pcs & next_pcs)

        post_mask = (frame_times >= t_c + 0.120) & (frame_times <= t_c + 0.400)
        if not np.any(post_mask):
            continue
        e_post = np.mean(chroma[post_mask], axis=0)
        e_post_tot = float(np.sum(e_post))
        if e_post_tot <= silence_floor:
            continue

        if dissonant_pcs:
            e_diss = float(np.sum(e_post[dissonant_pcs]))
            dissonant_ratios.append(e_diss / e_post_tot)

        if common_pcs:
            pre_mask = (frame_times >= t_c - 0.200) & (frame_times <= t_c - 0.020)
            post_c_mask = (frame_times >= t_c + 0.120) & (frame_times <= t_c + 0.320)
            if np.any(pre_mask) and np.any(post_c_mask):
                e_pre = np.mean(chroma[pre_mask], axis=0)
                e_pre_tot = float(np.sum(e_pre))
                e_pre_c = float(np.sum(e_pre[common_pcs]))
                if e_pre_tot > silence_floor and e_pre_c >= 0.05 * e_pre_tot:
                    e_post_c = float(np.sum(np.mean(chroma[post_c_mask], axis=0)[common_pcs]))
                    drop_db = 10.0 * math.log10((e_pre_c + 1e-18) / (e_post_c + 1e-18))
                    common_drops_db.append(drop_db)

    med_diss = float(np.median(dissonant_ratios)) if dissonant_ratios else 0.0
    p90_diss = float(np.percentile(dissonant_ratios, 90)) if dissonant_ratios else 0.0
    retain_rate = (
        sum(1 for d in common_drops_db if d <= 12.0) / len(common_drops_db)
        if common_drops_db
        else 1.0
    )
    med_drop = float(np.median(common_drops_db)) if common_drops_db else 0.0

    return {
        "median_dissonant_ratio": round(med_diss, 4),
        "p90_dissonant_ratio": round(p90_diss, 4),
        "common_tone_retain_rate": round(retain_rate, 4),
        "median_common_drop_db": round(med_drop, 2),
        "n_transitions": len(dissonant_ratios),
        "n_common_transitions": len(common_drops_db),
    }


def analyze_stereo_and_bands(st: np.ndarray, sr: int = SR) -> Dict[str, float]:
    arr = _ensure_stereo_f64(st)
    l = arr[:, 0]
    r = arr[:, 1]
    mono = 0.5 * (l + r)
    side = 0.5 * (l - r)

    peak = float(np.max(np.abs(arr)))
    rms_all = float(np.sqrt(np.mean(arr ** 2) + 1e-18))
    peak_db = float(20.0 * math.log10(peak + 1e-12))
    rms_db = float(20.0 * math.log10(rms_all + 1e-12))
    crest_db = peak_db - rms_db

    lufs = compute_lufs_bs1770(arr, sr)
    lra = compute_lra_lu(arr, sr)
    tp_dbtp = compute_true_peak_dbtp(arr, sr)

    n = len(mono)
    f_all = np.fft.rfftfreq(n, 1.0 / sr)
    fft_l = np.fft.rfft(l)
    fft_r = np.fft.rfft(r)
    spec_m = np.abs(np.fft.rfft(mono)) ** 2
    spec_s = np.abs(np.fft.rfft(side)) ** 2
    tot_e = float(np.sum(spec_m)) + 1e-15

    def band_rel_db(lo: float, hi: float) -> float:
        mask = (f_all >= lo) & (f_all < hi)
        e = float(np.sum(spec_m[mask]))
        return float(10.0 * math.log10((e + 1e-18) / tot_e))

    def band_abs_e(lo: float, hi: float) -> float:
        mask = (f_all >= lo) & (f_all < hi)
        return float(np.sum(spec_m[mask]))

    e_mid = float(np.sum(mono * mono)) + 1e-15
    e_side = float(np.sum(side * side))
    side_mid_db = float(10.0 * math.log10((e_side + 1e-15) / e_mid))

    m180 = (f_all >= 20.0) & (f_all < 180.0)
    e_m180 = float(np.sum(spec_m[m180])) + 1e-18
    e_s180 = float(np.sum(spec_s[m180]))
    low180_side_db = float(10.0 * math.log10((e_s180 + 1e-18) / e_m180))

    hi260 = f_all >= 260.0
    hl = fft_l[hi260]
    hr = fft_r[hi260]
    denom_hi = math.sqrt(float(np.sum(np.abs(hl) ** 2) * np.sum(np.abs(hr) ** 2))) + 1e-15
    stereo_corr_hi260 = float(np.real(np.sum(hl * np.conj(hr))) / denom_hi)

    e_low40 = band_abs_e(40.0, 150.0)
    e_mid800 = band_abs_e(800.0, 1200.0)
    low_40_150_vs_mid_800_1200_db = float(10.0 * math.log10((e_low40 + 1e-18) / (e_mid800 + 1e-18)))

    return {
        "lufs_bs1770": round(lufs, 2),
        "lra_lu": round(lra, 2),
        "true_peak_dbtp": round(tp_dbtp, 2),
        "peak_dbfs": round(peak_db, 2),
        "crest_db": round(crest_db, 2),
        "active_rms_db": round(_active_rms_db(arr, sr), 2),
        "low180_side_db": round(low180_side_db, 2),
        "side_mid_db": round(side_mid_db, 2),
        "stereo_corr_hi260": round(stereo_corr_hi260, 3),
        "mud_200_400_db": round(band_rel_db(200.0, 400.0), 2),
        "low_80_250_db": round(band_rel_db(80.0, 250.0), 2),
        "pres_1500_5000_db": round(band_rel_db(1500.0, 5000.0), 2),
        "low_40_150_vs_mid_800_1200_db": round(low_40_150_vs_mid_800_1200_db, 2),
    }


def compute_top_voice_vel_diff(events: Sequence[Dict[str, Any]], ppq: int = DEFAULT_PPQ) -> float:
    """Mean velocity advantage of highest pitched note per beat across guitar+lead events."""
    by_beat: Dict[int, List[Tuple[int, int]]] = {}
    for ev in events:
        if ev["stem"] not in (0, 1) or ev["articulation"] == 2:
            continue
        beat_idx = int(ev["tick"]) // max(1, ppq)
        by_beat.setdefault(beat_idx, []).append((int(ev["midi_note"]), int(ev["velocity"])))

    diffs: List[float] = []
    for notes in by_beat.values():
        midis = {m for m, _ in notes}
        if len(midis) < 2:
            continue
        max_m = max(midis)
        top_vels = [v for m, v in notes if m == max_m]
        other_vels = [v for m, v in notes if m < max_m]
        if top_vels and other_vels:
            diffs.append((sum(top_vels) / len(top_vels)) - (sum(other_vels) / len(other_vels)))
    return round(float(sum(diffs) / len(diffs)), 2) if diffs else 0.0


def evaluate_hard_gates(
    cli_hp: Dict[str, Any],
    cli_spk: Dict[str, Any],
    hp_tp_dbtp: float,
    spk_tp_dbtp: float,
) -> Dict[str, Any]:
    allocs_ok = cli_hp.get("realtime_allocs", 1) == 0 and cli_spk.get("realtime_allocs", 1) == 0
    nan_ok = cli_hp.get("nan_count", 1) == 0 and cli_spk.get("nan_count", 1) == 0
    clip_ok = cli_hp.get("clipped_samples", 1) == 0 and cli_spk.get("clipped_samples", 1) == 0
    tp_ok = (hp_tp_dbtp <= -1.0) and (spk_tp_dbtp <= -1.0)
    passed = allocs_ok and nan_ok and clip_ok and tp_ok
    return {
        "passed": passed,
        "allocs_ok": allocs_ok,
        "nan_ok": nan_ok,
        "clip_ok": clip_ok,
        "true_peak_ok": tp_ok,
        "hp_true_peak_dbtp": round(hp_tp_dbtp, 2),
        "spk_true_peak_dbtp": round(spk_tp_dbtp, 2),
    }


def score_dim1_timbre_sustain(
    probe_notes: Sequence[Dict[str, Any]],
    sample_zone_hit_pct: float,
) -> float:
    """Dim 1 (16 pts): Probe T30 sustain + step continuity + zone hit rate (max 3 pts)."""
    hit_pts = 3.0 * clamp(sample_zone_hit_pct / 100.0, 0.0, 1.0)
    if not probe_notes:
        return round(hit_pts, 2)

    t30_scores: List[float] = []
    step_scores: List[float] = []
    for n in probe_notes:
        midi = int(n["midi"])
        target_t30 = 2.5 if midi <= 55 else (1.8 if midi <= 69 else 1.0)
        t30_scores.append(clamp(float(n["t30_sec"]) / target_t30, 0.0, 1.0))
        step = float(n["max_step_db"])
        if step <= 1.5:
            step_scores.append(1.0)
        else:
            step_scores.append(clamp(1.0 - (step - 1.5) / 2.5, 0.0, 1.0))

    t30_pts = 7.0 * (sum(t30_scores) / len(t30_scores))
    cont_pts = 6.0 * (sum(step_scores) / len(step_scores))
    return round(clamp(hit_pts + t30_pts + cont_pts, 0.0, 16.0), 2)


def score_dim6_harmony(
    chord_audio_metrics: Dict[str, Any],
    tab_lead_parity_ok: bool,
) -> float:
    """Dim 6 (14 pts): Audio dissonant residual bleed + common-tone sustain + tab parity."""
    parity_pts = 3.0 if tab_lead_parity_ok else 0.0
    med_b = float(chord_audio_metrics["median_dissonant_ratio"])
    p90_b = float(chord_audio_metrics["p90_dissonant_ratio"])
    # Full 6 pts if med <= 0.10 and p90 <= 0.20
    med_score = 1.0 if med_b <= 0.10 else clamp(1.0 - (med_b - 0.10) / 0.25, 0.0, 1.0)
    p90_score = 1.0 if p90_b <= 0.20 else clamp(1.0 - (p90_b - 0.20) / 0.30, 0.0, 1.0)
    bleed_pts = 6.0 * (0.65 * med_score + 0.35 * p90_score)

    retain_rate = float(chord_audio_metrics["common_tone_retain_rate"])
    retain_pts = 5.0 * clamp(retain_rate / 0.80, 0.0, 1.0)
    return round(clamp(parity_pts + bleed_pts + retain_pts, 0.0, 14.0), 2)


def score_dim8_chamber(ir_metrics: Dict[str, Any]) -> float:
    """Dim 8 (10 pts): Impulse response 200Hz-8kHz flatness + discrete echo suppression."""
    fr_std = float(ir_metrics["fr_dev_std_db"])
    echo_db = float(ir_metrics["discrete_echo_db"])
    fr_pts = 5.0 if fr_std <= 3.0 else clamp(5.0 * (1.0 - (fr_std - 3.0) / 5.0), 0.0, 5.0)
    echo_pts = 5.0 if echo_db <= -20.0 else clamp(5.0 * (-10.0 - echo_db) / 10.0, 0.0, 5.0)
    return round(clamp(fr_pts + echo_pts, 0.0, 10.0), 2)


def score_song_v2(
    song: Dict[str, Any],
    events: Sequence[Dict[str, Any]],
    hp_m: Dict[str, float],
    spk_m: Dict[str, float],
    stems_m: Dict[str, Dict[str, float]],
    probe_notes: Sequence[Dict[str, Any]],
    sample_zone_hit_pct: float,
    chord_audio_m: Dict[str, Any],
    ir_m: Dict[str, Any],
    tab_lead_parity_ok: bool,
    cli_hp: Dict[str, Any],
    cli_spk: Dict[str, Any],
) -> Dict[str, Any]:
    """Compute full 8-dimension Rubric v2 score (with drum N/A rescaling for solo pieces)."""
    gates = evaluate_hard_gates(cli_hp, cli_spk, hp_m["true_peak_dbtp"], spk_m["true_peak_dbtp"])

    # Dim 1: Timbre & Sustain (16)
    d1 = score_dim1_timbre_sustain(probe_notes, sample_zone_hit_pct)

    # Dim 2: Velocity Dynamics (12)
    lead_vels = [ev["velocity"] for ev in events if ev["stem"] == 0]
    gtr_vels = [ev["velocity"] for ev in events if ev["stem"] == 1 and ev["articulation"] != 2]
    lead_std = float(np.std(lead_vels)) if lead_vels else 0.0
    gtr_std = float(np.std(gtr_vels)) if gtr_vels else 0.0
    plan_std = 0.5 * (lead_std + gtr_std) if (lead_vels and gtr_vels) else max(lead_std, gtr_std)
    vel_pts = 6.0 * clamp(plan_std / 8.0, 0.0, 1.0)
    lra = float(hp_m["lra_lu"])
    if 4.0 <= lra <= 12.0:
        lra_pts = 6.0
    elif lra < 4.0:
        lra_pts = 6.0 * clamp(lra / 4.0, 0.0, 1.0)
    else:
        lra_pts = max(2.0, 6.0 - (lra - 12.0) * 0.6)
    d2 = round(clamp(vel_pts + lra_pts, 0.0, 12.0), 2)

    # Dim 3: Low End (10)
    bass_m = stems_m.get("bass", {})
    gtr_m = stems_m.get("guitar", {})
    bass_side = float(bass_m.get("low180_side_db", -96.0))
    side_pts = 4.0 if bass_side <= -30.0 else clamp((-10.0 - bass_side) / 20.0, 0.0, 1.0) * 4.0
    bass_gtr_diff = float(bass_m.get("active_rms_db", -30.0)) - float(gtr_m.get("active_rms_db", -25.0))
    bal_pts = 4.0 if -7.5 <= bass_gtr_diff <= 1.5 else max(0.5, 4.0 - abs(bass_gtr_diff + 2.5) * 0.45)
    mud_db = float(hp_m.get("mud_200_400_db", -10.0))
    mud_pts = 2.0 if mud_db <= -5.0 else clamp(2.0 - (mud_db + 5.0) * 0.4, 0.0, 2.0)
    d3 = round(clamp(side_pts + bal_pts + mud_pts, 0.0, 10.0), 2)

    # Dim 4: Drums (10, or N/A if no kick/snare kit)
    drm_evs = [ev for ev in events if ev["stem"] == 3]
    is_kit_song = any(ev["drum_type"] in (1, 2) for ev in drm_evs)
    d4: Optional[float] = None
    if is_kit_song:
        drm_m = stems_m.get("drums", {})
        drm_leak = float(drm_m.get("low180_side_db", -12.0))
        kick_tight = clamp((-12.0 - drm_leak) / 24.0, 0.0, 1.0) * 3.75
        n_pieces = len({ev["drum_type"] for ev in drm_evs})
        vels = [ev["velocity"] / 124.0 for ev in drm_evs]
        drm_vel_span = (max(vels) - min(vels)) if vels else 0.0
        pocket_pts = min(3.75, (n_pieces * 0.8 + drm_vel_span * 3.0) * (3.75 / 4.5))
        stereo_drm = 2.5 if float(drm_m.get("side_mid_db", -96.0)) > -26.0 else 1.25
        d4 = round(clamp(kick_tight + pocket_pts + stereo_drm, 0.0, 10.0), 2)

    # Dim 5: Hierarchy & Stereo Field (14)
    lead_m = stems_m.get("lead", {})
    lead_to_gtr = float(lead_m.get("active_rms_db", -30.0)) - float(gtr_m.get("active_rms_db", -25.0))
    if 1.5 <= lead_to_gtr <= 5.0:
        hier_pts = 6.0
    elif lead_to_gtr >= -1.0:
        hier_pts = max(2.0, 6.0 - min(abs(lead_to_gtr - 1.5), abs(lead_to_gtr - 5.0)) * 0.9)
    else:
        hier_pts = max(0.5, 4.0 + lead_to_gtr * 0.5)

    corr_hi = float(hp_m["stereo_corr_hi260"])
    if 0.50 <= corr_hi <= 0.90:
        st_pts = 4.0
    else:
        st_pts = max(1.0, 4.0 - min(abs(corr_hi - 0.50), abs(corr_hi - 0.90)) * 12.0)

    is_solo_song = bool(song.get("prefer_nylon")) or (not is_kit_song)
    top_vel_diff = compute_top_voice_vel_diff(events)
    if is_solo_song:
        top_pts = 4.0 * clamp(top_vel_diff / 10.0, 0.0, 1.0)
    else:
        lead_chs = {ev["string_channel"] for ev in events if ev["stem"] == 0}
        top_pts = 4.0 if len(lead_chs) <= 1 else 2.0
    d5 = round(clamp(hier_pts + st_pts + top_pts, 0.0, 14.0), 2)

    # Dim 6: Harmony Cleanliness (14)
    d6 = score_dim6_harmony(chord_audio_m, tab_lead_parity_ok)

    # Dim 7: Mastering & Speaker (14)
    hp_lufs = float(hp_m["lufs_bs1770"])
    spk_lufs = float(spk_m["lufs_bs1770"])
    lufs_err = max(0.0, abs(hp_lufs + 16.0) - 1.0)
    lufs_pts = 5.0 if lufs_err == 0.0 else max(0.0, 5.0 - lufs_err * 1.0)
    tp_pts = 2.0 if hp_m["true_peak_dbtp"] <= -1.0 else max(0.0, 2.0 - (hp_m["true_peak_dbtp"] + 1.0) * 1.5)
    spk_match_err = max(0.0, abs(spk_lufs - hp_lufs) - 1.0)
    spk_match_pts = 2.0 if spk_match_err == 0.0 else max(0.0, 2.0 - spk_match_err * 0.8)
    low_drop_db = float(hp_m["low_40_150_vs_mid_800_1200_db"]) - float(spk_m["low_40_150_vs_mid_800_1200_db"])
    spk_hpf_pts = 3.0 * clamp(low_drop_db / 10.0, 0.0, 1.0)
    spk_pres_pts = 2.0 if spk_m["pres_1500_5000_db"] > -16.0 else 1.0
    d7 = round(clamp(lufs_pts + tp_pts + spk_match_pts + spk_hpf_pts + spk_pres_pts, 0.0, 14.0), 2)

    # Dim 8: Chamber & Reverb Coloration (10)
    d8 = score_dim8_chamber(ir_m)

    if d4 is not None:
        total = round(d1 + d2 + d3 + d4 + d5 + d6 + d7 + d8, 2)
    else:
        raw_sum = d1 + d2 + d3 + d5 + d6 + d7 + d8
        total = round(raw_sum * (100.0 / 90.0), 2)

    return {
        "total_100": total,
        "is_kit_song": is_kit_song,
        "is_solo_song": is_solo_song,
        "hard_gates": gates,
        "dimensions": {
            "1_timbre_sustain_16": d1,
            "2_velocity_dynamics_12": d2,
            "3_low_end_10": d3,
            "4_drum_pocket_10": d4,
            "5_hierarchy_stereo_14": d5,
            "6_harmony_cleanliness_14": d6,
            "7_mastering_speaker_14": d7,
            "8_chamber_coloration_10": d8,
        },
        "derived": {
            "lead_to_gtr_db": round(lead_to_gtr, 2),
            "bass_to_gtr_db": round(bass_gtr_diff, 2),
            "top_voice_vel_diff": top_vel_diff,
            "plan_vel_std": round(plan_std, 2),
            "low_drop_spk_vs_hp_db": round(low_drop_db, 2),
        },
    }
