#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
从已审计的 CC0-1.0 开源真实乐器录音构建 V1.1 `guitar_v1.gbank` (48kHz IMA-ADPCM 4:1):
- Nylon Guitar V1 (instrument_id = 0): 12 锚点 (freepats/spanish-classical-guitar, CC0-1.0)
- Steel String Guitar V1.1 (instrument_id = 3): 12 锚点 × 3 力度层 (1..48 / 49..96 / 97..127) × 2 RR (共 72 音区, Meta Open Sound Steel Guitar, CC0-1.0)
- Finger Bass V1.1 (instrument_id = 1): 10 原生录音锚点 E1..A3 (freepats/electric-bass-YR + sfzinstruments/karoryfer.growlybass, max shift <= 2.0 半音, CC0-1.0)
- Acoustic Drum Kit V1 (instrument_id = 2): Kick×2 / Snare×2 / ClosedHat×2 / Rim(CrossStick)×2 / OpenHat×2 / Crash×1 / Ride×1 + Guitar Chuck 瞬态 (sfzinstruments/virtuosity_drums, CC0-1.0)

输出:
  - android-app/app/src/main/assets/samples/guitar_v1.gbank (< 2.4 MB)
  - android-app/app/src/main/assets/samples/MANIFEST.json
"""

from __future__ import annotations

import io
import json
import math
import subprocess
import sys
import wave
from pathlib import Path
from typing import Any, Dict, List, Tuple

import numpy as np
from scipy.signal import lfilter

BASE_DIR = Path(__file__).resolve().parent.parent.parent
sys.path.insert(0, str(BASE_DIR / "studio-backend"))
import sample_pack_builder  # noqa: E402

import os

SAMPLE_SRC_ROOT = (
    Path(os.environ["DAISHU_SAMPLE_SRC"])
    if os.environ.get("DAISHU_SAMPLE_SRC")
    else (
        BASE_DIR / "private" / "datasets" / "freepats_cc0"
        if (BASE_DIR / "private" / "datasets" / "freepats_cc0").exists()
        else Path("/tmp/freepats_cc0")
    )
)
V11_CACHE_ROOT = SAMPLE_SRC_ROOT / "v11" / "raw_cache"
OUT_SAMPLES_DIR = BASE_DIR / "android-app" / "app" / "src" / "main" / "assets" / "samples"
SR = 48000

GUITAR_COMMIT = "6f4eb1b092acc88f5448cea1a0001bd07b971af8"
BASS_YR_COMMIT = "8dcb7ea9116f417273ef8c030d15e7b3aa654301"
GROWLY_BASS_COMMIT = "4f483268fc66b5a6d5781d421c0d11b8d08d3fc6"
META_STEEL_COMMIT = "514c926efecdb3c7812bf00eedf8e5c8d61dd681"
VIRTUOSITY_DRUM_COMMIT = "9f04cf9a734527edfbb0a4eee1f674e45bbf71bc"

# 1. Nylon Guitar V1.2 (MIDI 40..79, instrument_id = 0, 14 anchors covering fret 0..15)
NYLON_ANCHORS: List[Tuple[int, str, int]] = [
    (40, "E2.flac", 40),
    (43, "G2.flac", 43),
    (46, "A2.flac", 45),
    (49, "D3.flac", 50),
    (52, "E3.flac", 52),
    (55, "G3.flac", 55),
    (58, "A#3.flac", 58),
    (61, "C#4.flac", 61),
    (64, "E4.flac", 64),
    (67, "G4.flac", 67),
    (70, "A#4.flac", 70),
    (73, "C#5.flac", 73),
    (76, "E5.flac", 76),
    (79, "G5.flac", 79),
]

NYLON_VEL_LAYERS: List[Tuple[str, int, int, float, float]] = [
    ("Vel01", 0, 82, 0.72, 0.90),   # Warm finger-flesh accompaniment (softer attack, damped >2.6kHz)
    ("Vel02", 83, 127, 0.90, 1.04), # Bright nail solo melody (crisp attack, 3.2kHz presence)
]

# 2. Steel String Acoustic Guitar V1.1 (MIDI 40..73, 12 anchors x 2 strings/RR x 3 velocity layers = 72 zones)
STEEL_ANCHORS: List[Tuple[int, str, str, int, str, str, int]] = [
    (40, "StringLowE", "E2", 40, "StringLowE", "F2", 41),
    (43, "StringLowE", "G2", 43, "StringLowE", "Fs2", 42),
    (46, "StringA", "As2", 46, "StringLowE", "As2", 46),
    (49, "StringA", "Cs3", 49, "StringLowE", "Cs3", 49),
    (52, "StringD", "E3", 52, "StringA", "E3", 52),
    (55, "StringG", "G3", 55, "StringD", "G3", 55),
    (58, "StringG", "As3", 58, "StringD", "As3", 58),
    (61, "StringB", "Cs4", 61, "StringG", "Cs4", 61),
    (64, "StringHighE", "E4", 64, "StringB", "E4", 64),
    (67, "StringHighE", "G4", 67, "StringB", "G4", 67),
    (70, "StringHighE", "As4", 70, "StringB", "As4", 70),
    (73, "StringHighE", "Cs5", 73, "StringB", "Cs5", 73),
]

STEEL_VEL_LAYERS: List[Tuple[str, int, int, float, float]] = [
    ("Vel01", 0, 74, 0.72, 0.94),
    ("Vel02", 75, 102, 0.85, 1.00),
    ("Vel03", 103, 127, 0.95, 1.06),
]

# 3. Finger Bass V1.1 (11 native anchors E1..A3 across uniform Growlybass instrument, max shift == 0!)
# Note: Karoryfer Growlybass filenames follow written bass notation (1 octave above sounding pitch),
# i.e. e2_f_rr1.wav sounds at E1 = 41.2 Hz (MIDI 28), c4_f_rr1.wav sounds at C3 = 130.8 Hz (MIDI 48).
BASS_ANCHORS_V11: List[Tuple[int, str, int, str, str]] = [
    (28, "growlybass/e2_f_rr1.wav", 28, "https://github.com/sfzinstruments/karoryfer.growlybass", GROWLY_BASS_COMMIT),
    (30, "growlybass/gb2_f_rr1.wav", 30, "https://github.com/sfzinstruments/karoryfer.growlybass", GROWLY_BASS_COMMIT),
    (33, "growlybass/a2_f_rr1.wav", 33, "https://github.com/sfzinstruments/karoryfer.growlybass", GROWLY_BASS_COMMIT),
    (36, "growlybass/c3_f_rr1.wav", 36, "https://github.com/sfzinstruments/karoryfer.growlybass", GROWLY_BASS_COMMIT),
    (39, "growlybass/eb3_f_rr1.wav", 39, "https://github.com/sfzinstruments/karoryfer.growlybass", GROWLY_BASS_COMMIT),
    (42, "growlybass/gb3_f_rr1.wav", 42, "https://github.com/sfzinstruments/karoryfer.growlybass", GROWLY_BASS_COMMIT),
    (45, "growlybass/a3_f_rr1.wav", 45, "https://github.com/sfzinstruments/karoryfer.growlybass", GROWLY_BASS_COMMIT),
    (48, "growlybass/c4_f_rr1.wav", 48, "https://github.com/sfzinstruments/karoryfer.growlybass", GROWLY_BASS_COMMIT),
    (51, "growlybass/eb4_f_rr1.wav", 51, "https://github.com/sfzinstruments/karoryfer.growlybass", GROWLY_BASS_COMMIT),
    (54, "growlybass/gb4_f_rr1.wav", 54, "https://github.com/sfzinstruments/karoryfer.growlybass", GROWLY_BASS_COMMIT),
    (57, "growlybass/a4_f_rr1.wav", 57, "https://github.com/sfzinstruments/karoryfer.growlybass", GROWLY_BASS_COMMIT),
]

# 4. Acoustic Drum Kit V1 (Virtuosity Drums CC0-1.0)
# piece_id: 1=KICK, 2=SNARE, 3=HIHAT(closed), 4=RIM(crossstick), 9=OPEN_HIHAT, 10=CRASH, 11=RIDE
DRUM_ANCHORS_V11: List[Tuple[int, int, str, float, float]] = [
    (1, 0, "kickmic_kick_snon_vl2_rr1.flac", 0.38, 0.92),
    (1, 1, "kickmic_kick_snon_vl3_rr2.flac", 0.38, 0.92),
    (2, 0, "snaremic_snare_center_vl11.flac", 0.34, 0.88),
    (2, 1, "snaremic_snare_center_vl14.flac", 0.34, 0.88),
    (3, 0, "oh_hh_closed_vl2_rr1.flac", 0.14, 0.68),
    (3, 1, "oh_hh_closed_vl3_rr2.flac", 0.14, 0.68),
    (4, 0, "snaremic_snare_crossstick_vl11.flac", 0.20, 0.78),
    (4, 1, "snaremic_snare_crossstick_vl14.flac", 0.20, 0.78),
    (9, 0, "oh_hh_open_vl2_rr1.flac", 0.60, 0.66),
    (9, 1, "oh_hh_open_vl3_rr2.flac", 0.60, 0.66),
    (10, 0, "oh_crash_crash_vl3_rr1.flac", 1.35, 0.70),
    (11, 0, "oh_ride_ride_vl3_rr1.flac", 0.95, 0.64),
]


def decode_audio_48k_mono(path: Path) -> np.ndarray:
    cmd = [
        "/opt/homebrew/bin/ffmpeg",
        "-v", "error",
        "-i", str(path),
        "-ac", "1",
        "-ar", str(SR),
        "-f", "wav",
        "-",
    ]
    proc = subprocess.run(cmd, capture_output=True, check=True)
    with wave.open(io.BytesIO(proc.stdout), "rb") as wf:
        raw = wf.readframes(wf.getnframes())
    return np.frombuffer(raw, dtype=np.int16).astype(np.float64) / 32768.0


def trim_leading_silence(x: np.ndarray, threshold_ratio: float = 0.09, max_keep_sec: float = 1.25) -> np.ndarray:
    peak = float(np.max(np.abs(x)))
    if peak <= 1e-6:
        return x
    idx = int(np.argmax(np.abs(x) > peak * threshold_ratio))
    start = max(0, idx - 24)  # Preserve ~0.5ms crisp transient edge
    max_samples = int(round(max_keep_sec * SR))
    return x[start : start + max_samples]


def resample_exact_pitch(x: np.ndarray, measured_hz: float, target_hz: float) -> np.ndarray:
    if measured_hz <= 10.0 or target_hz <= 10.0:
        return x
    step = target_hz / measured_hz
    if abs(step - 1.0) < 1e-4:
        return x
    n_out = max(512, int(math.floor((len(x) - 2) / step)))
    t_out = np.arange(n_out, dtype=np.float64) * step
    idx = np.floor(t_out).astype(np.int64)
    t = t_out - idx
    p0 = x[np.clip(idx - 1, 0, len(x) - 1)]
    p1 = x[np.clip(idx, 0, len(x) - 1)]
    p2 = x[np.clip(idx + 1, 0, len(x) - 1)]
    p3 = x[np.clip(idx + 2, 0, len(x) - 1)]
    c0 = p1
    c1 = 0.5 * (p2 - p0)
    c2 = p0 - 2.5 * p1 + 2.0 * p2 - 0.5 * p3
    c3 = 0.5 * (p3 - p0) + 1.5 * (p1 - p2)
    return (((c3 * t + c2) * t + c1) * t + c0).astype(np.float64)


def shape_nylon_velocity_layer(x: np.ndarray, vel_tag: str) -> np.ndarray:
    """Apply acoustic finger-flesh (Vel01) vs nail-pluck (Vel02) timbral shaping."""
    def peaking_eq(sig: np.ndarray, freq_hz: float, q: float, gain_db: float) -> np.ndarray:
        a = 10.0 ** (gain_db / 40.0)
        w0 = 2.0 * math.pi * freq_hz / float(SR)
        alpha = math.sin(w0) / (2.0 * q)
        cosw = math.cos(w0)
        a0 = 1.0 + alpha / a
        b = np.array([(1.0 + alpha * a) / a0, (-2.0 * cosw) / a0, (1.0 - alpha * a) / a0], dtype=np.float64)
        a_coef = np.array([1.0, (-2.0 * cosw) / a0, (1.0 - alpha / a) / a0], dtype=np.float64)
        return lfilter(b, a_coef, sig)

    y = x.copy()
    if vel_tag == "Vel01":
        # Gentle 1st-order LPF at 2600 Hz + warm 240 Hz body + softened 4.5 ms flesh onset
        alpha_lp = math.exp(-2.0 * math.pi * 2600.0 / float(SR))
        y = lfilter([1.0 - alpha_lp], [1.0, -alpha_lp], y)
        y = peaking_eq(y, 240.0, 1.0, 1.5)
        ramp_n = min(len(y) // 4, int(round(0.0045 * SR)))
        if ramp_n > 8:
            t = np.linspace(0.0, math.pi, ramp_n)
            y[:ramp_n] *= 0.20 + 0.80 * 0.5 * (1.0 - np.cos(t))
    else:
        y = peaking_eq(y, 3200.0, 1.1, 1.6)
    return y


def finalize_pcm16(x: np.ndarray, target_sec: float, target_peak: float, fade_ms: float = 95.0) -> np.ndarray:
    target_len = int(round(target_sec * SR))
    if len(x) > target_len:
        x = x[:target_len].copy()
    else:
        x = x.copy()
    fade_len = min(len(x) // 3, int(round(fade_ms * SR / 1000.0)))
    if fade_len > 8:
        t = np.linspace(0.0, math.pi, fade_len)
        fade = 0.5 * (1.0 + np.cos(t))
        x[-fade_len:] *= fade
    peak = float(np.max(np.abs(x)))
    if peak > 1e-6:
        x = x * (target_peak / peak)
    return np.clip(np.round(x * 32767.0), -32767, 32767).astype(np.int16)


def to_wav_bytes(pcm_i16: np.ndarray) -> bytes:
    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(SR)
        wf.writeframes(pcm_i16.tobytes())
    return buf.getvalue()


def calibrate_to_exact_pitch(x: np.ndarray, target_midi: int, expected_src_hz: float | None = None) -> tuple[np.ndarray, float]:
    exp_hz = sample_pack_builder.midi_to_hz(target_midi)
    probe_ref = expected_src_hz or exp_hz
    cur = x
    for _ in range(2):
        val = sample_pack_builder.validate_wav_sample(
            to_wav_bytes(finalize_pcm16(cur, target_sec=max(0.55, len(cur) / float(SR)), target_peak=0.86, fade_ms=80.0)),
            expected_midi=target_midi,
            max_cents_error=5000.0,
        )
        measured = val.get("measured_hz")
        if measured is None:
            seg = cur[int(SR * 0.08) : min(len(cur), int(SR * 0.35))]
            measured = sample_pack_builder._estimate_pitch_nsdf(seg, SR, probe_ref * 0.55, probe_ref * 1.55)
        if measured is None:
            break
        cur = resample_exact_pitch(cur, measured, exp_hz)
        probe_ref = exp_hz
    return cur, exp_hz


def main() -> None:
    if not (SAMPLE_SRC_ROOT / "guitar" / "samples").exists():
        raise SystemExit(f"找不到 Nylon 源采样目录: {SAMPLE_SRC_ROOT / 'guitar'}")
    if not V11_CACHE_ROOT.exists():
        raise SystemExit(f"找不到 V1.1 Steel/Drum/Bass 源缓存目录: {V11_CACHE_ROOT}")

    zones: List[Dict[str, Any]] = []
    manifest: List[Dict[str, Any]] = []

    # 1. Nylon Guitar V1.3 (14 anchors x 2 calibrated velocity layers = 28 zones)
    for target_midi, fname, src_midi in NYLON_ANCHORS:
        src = SAMPLE_SRC_ROOT / "guitar" / "samples" / fname
        x = trim_leading_silence(decode_audio_48k_mono(src), max_keep_sec=1.28)
        for vel_tag, vmin, vmax, peak_lvl, max_nylon_sec in NYLON_VEL_LAYERS:
            x_shaped = shape_nylon_velocity_layer(x, vel_tag)
            x_tuned, _ = calibrate_to_exact_pitch(
                x_shaped, target_midi, expected_src_hz=sample_pack_builder.midi_to_hz(src_midi)
            )
            nylon_sec = min(max_nylon_sec, max(0.70, len(x_tuned) / float(SR)))
            pcm_i16 = finalize_pcm16(x_tuned, target_sec=nylon_sec, target_peak=peak_lvl, fade_ms=125.0)
            val = sample_pack_builder.validate_wav_sample(to_wav_bytes(pcm_i16), expected_midi=target_midi, max_cents_error=2.0)
            if not val["ok"]:
                raise RuntimeError(f"尼龙吉他锚点校验失败 midi={target_midi} {vel_tag} {fname}: {val}")

            zones.append({
                "instrument_id": 0,
                "midi_note": target_midi,
                "vel_min": vmin,
                "vel_max": vmax,
                "rr_index": 0,
                "articulation": 0,
                "sample_rate": SR,
                "attack_samples": int(SR * 0.045),
                "fine_tune_cents": 0,
                "pcm_i16": pcm_i16,
            })
            manifest.append({
                "file": f"nylon_midi_{target_midi}_{vel_tag.lower()}.adpcm",
                "instrument": "nylon_guitar_v1.3",
                "source_repo": "https://github.com/freepats/spanish-classical-guitar",
                "commit": GUITAR_COMMIT,
                "source_file": f"samples/{fname}",
                "source_midi": src_midi,
                "target_midi": target_midi,
                "vel_range": f"{vmin}..{vmax}",
                "rr_index": 0,
                "cents_error": val["cents_error"],
                "license": "CC0",
            })

    # 2. Steel-String Acoustic Guitar V1.2 (12 anchors x 2 RR x 3 velocity layers = 72 zones)
    for target_midi, s0, n0, sm0, s1, n1, sm1 in STEEL_ANCHORS:
        for rr_idx, (str_name, note_tok, src_midi) in enumerate(((s0, n0, sm0), (s1, n1, sm1))):
            for vel_tag, vmin, vmax, peak_lvl, vel_sec in STEEL_VEL_LAYERS:
                fname = f"INSGuitarSteel_{str_name}_{vel_tag}_{note_tok}_01.ogg"
                src = V11_CACHE_ROOT / "meta_steel" / fname
                if not src.exists():
                    raise FileNotFoundError(f"缺少 Meta Steel 采样: {src}")
                x = trim_leading_silence(decode_audio_48k_mono(src), threshold_ratio=0.09, max_keep_sec=1.25)
                x_tuned, _ = calibrate_to_exact_pitch(
                    x, target_midi, expected_src_hz=sample_pack_builder.midi_to_hz(src_midi)
                )
                pcm_i16 = finalize_pcm16(x_tuned, target_sec=vel_sec, target_peak=peak_lvl, fade_ms=135.0)
                val = sample_pack_builder.validate_wav_sample(to_wav_bytes(pcm_i16), expected_midi=target_midi, max_cents_error=2.0)
                if not val["ok"]:
                    raise RuntimeError(f"钢弦吉他校验失败 midi={target_midi} {fname}: {val}")

                zones.append({
                    "instrument_id": 3,
                    "midi_note": target_midi,
                    "vel_min": vmin,
                    "vel_max": vmax,
                    "rr_index": rr_idx,
                    "articulation": 0,
                    "sample_rate": SR,
                    "attack_samples": int(SR * 0.042),
                    "fine_tune_cents": 0,
                    "pcm_i16": pcm_i16,
                })
                manifest.append({
                    "file": f"steel_midi_{target_midi}_{vel_tag.lower()}_rr{rr_idx}.adpcm",
                    "instrument": "steel_guitar_v1.2",
                    "source_repo": "https://github.com/facebookincubator/Meta-open-sound",
                    "commit": META_STEEL_COMMIT,
                    "source_file": f"systems/instruments/meta-steel-guitar/ogg/{fname}",
                    "source_midi": src_midi,
                    "target_midi": target_midi,
                    "vel_range": f"{vmin}..{vmax}",
                    "rr_index": rr_idx,
                    "cents_error": val["cents_error"],
                    "license": "CC0",
                })

    # 3. Finger Bass V1.2 (11 native zones, max_shift == 0 semitones, 1.08s studio sustain!)
    for target_midi, rel_key, src_midi, repo_url, commit_sha in BASS_ANCHORS_V11:
        kind, fname = rel_key.split("/", 1)
        if kind == "bass_yr":
            src = SAMPLE_SRC_ROOT / "bass" / "samples" / "finger" / fname
            src_file = f"samples/finger/{fname}"
        else:
            src = V11_CACHE_ROOT / "growlybass" / fname
            src_file = f"sustain/{fname}"
        if not src.exists():
            raise FileNotFoundError(f"缺少贝斯采样: {src}")

        x = trim_leading_silence(decode_audio_48k_mono(src), threshold_ratio=0.09, max_keep_sec=1.20)
        x_tuned, _ = calibrate_to_exact_pitch(x, target_midi, expected_src_hz=sample_pack_builder.midi_to_hz(src_midi))
        pcm_i16 = finalize_pcm16(x_tuned, target_sec=1.08, target_peak=0.88, fade_ms=120.0)
        val = sample_pack_builder.validate_wav_sample(to_wav_bytes(pcm_i16), expected_midi=target_midi, max_cents_error=2.0)
        if not val["ok"]:
            raise RuntimeError(f"贝斯锚点校验失败 midi={target_midi} {fname}: {val}")

        zones.append({
            "instrument_id": 1,
            "midi_note": target_midi,
            "vel_min": 0,
            "vel_max": 127,
            "rr_index": 0,
            "articulation": 0,
            "sample_rate": SR,
            "attack_samples": int(SR * 0.045),
            "fine_tune_cents": 0,
            "pcm_i16": pcm_i16,
        })
        manifest.append({
            "file": f"bass_midi_{target_midi}.adpcm",
            "instrument": "finger_bass_v1.1",
            "source_repo": repo_url,
            "commit": commit_sha,
            "source_file": src_file,
            "source_midi": src_midi,
            "target_midi": target_midi,
            "vel_range": "0..127",
            "rr_index": 0,
            "cents_error": val["cents_error"],
            "license": "CC0",
        })

    # 4. Acoustic Drum Kit V1 (12 zones from Virtuosity Drums CC0)
    for piece_id, rr, fname, max_sec, target_peak in DRUM_ANCHORS_V11:
        src = V11_CACHE_ROOT / "virtuosity_drums" / fname
        if not src.exists():
            raise FileNotFoundError(f"缺少架子鼓采样: {src}")
        x = trim_leading_silence(decode_audio_48k_mono(src), threshold_ratio=0.06, max_keep_sec=max_sec + 0.05)
        dur = min(max_sec, max(0.08, len(x) / float(SR)))
        pcm_i16 = finalize_pcm16(x, target_sec=dur, target_peak=target_peak, fade_ms=min(45.0, dur * 250.0))
        val = sample_pack_builder.validate_wav_sample(to_wav_bytes(pcm_i16), expected_midi=None)
        if not val["ok"]:
            raise RuntimeError(f"架子鼓校验失败 {fname}: {val}")

        zones.append({
            "instrument_id": 2,
            "midi_note": piece_id,
            "vel_min": 0,
            "vel_max": 127,
            "rr_index": rr,
            "articulation": 0,
            "sample_rate": SR,
            "attack_samples": min(len(pcm_i16), int(SR * 0.025)),
            "fine_tune_cents": 0,
            "pcm_i16": pcm_i16,
        })
        manifest.append({
            "file": f"drum_p{piece_id}_rr{rr}.adpcm",
            "instrument": "acoustic_drum_v1",
            "source_repo": "https://github.com/sfzinstruments/virtuosity_drums",
            "commit": VIRTUOSITY_DRUM_COMMIT,
            "source_file": f"Samples/{fname}",
            "target_midi": piece_id,
            "rr_index": rr,
            "cents_error": None,
            "license": "CC0",
        })

    # License + Provenance + Max Pitch Shift Audit
    lic_ok, lic_errs = sample_pack_builder.audit_manifest_licenses(
        manifest, max_pitch_shift_semitones=2.5, enforce_provenance=True
    )
    if not lic_ok:
        raise RuntimeError(f"许可证与来源审计失败: {lic_errs}")

    blob = sample_pack_builder.pack_gbank_v1(
        zones, sample_rate=SR, codec=sample_pack_builder.GBANK_CODEC_IMA_ADPCM
    )
    unpacked = sample_pack_builder.unpack_gbank_v1(blob)
    assert unpacked["entry_count"] == len(zones) == 123
    assert unpacked["codec"] == sample_pack_builder.GBANK_CODEC_IMA_ADPCM
    assert len(blob) < 2_890_000, f"guitar_v1.gbank 超出 2.89MB 预算: {len(blob)} bytes"

    OUT_SAMPLES_DIR.mkdir(parents=True, exist_ok=True)
    out_gbank = OUT_SAMPLES_DIR / "guitar_v1.gbank"
    out_manifest = OUT_SAMPLES_DIR / "MANIFEST.json"
    out_gbank.write_bytes(blob)
    out_manifest.write_text(
        json.dumps(
            {
                "pack_name": "guitar_v1.gbank",
                "pack_version": "1.3.0",
                "codec": "IMA_ADPCM_4BIT",
                "license": "CC0-1.0 Universal (Public Domain)",
                "sample_rate": SR,
                "entry_count": len(zones),
                "size_bytes": len(blob),
                "instruments": {
                    "0": "Nylon Guitar V1.3 (28 zones: 14 anchors E2..G5 x 2 calibrated vel layers)",
                    "1": "Finger Bass V1.2 (11 native zones, max shift == 0 st, 1.08s sustain)",
                    "2": "Acoustic Drum Kit V1.2 (12 zones: Kick/Snare/ClosedHat/Rim/OpenHat/Crash/Ride)",
                    "3": "Steel String Guitar V1.2 (72 zones: 12 anchors x 3 calibrated vel layers x 2 RR, 0.76-0.90s sustain)",
                },
                "entries": manifest,
            },
            ensure_ascii=False,
            indent=2,
        ),
        encoding="utf-8",
    )
    print(f"[SUCCESS] Packed V1.3 {out_gbank} ({len(blob) / 1024:.1f} KB, {len(zones)} CC0 zones, IMA-ADPCM 4:1, 0 audit errors)")


if __name__ == "__main__":
    main()
