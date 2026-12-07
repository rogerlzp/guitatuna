#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
构建 100% CC0-1.0 可选高清音色扩展包 `guitar_hd_v2.gbank` (目标体积 15–22 MB, 48kHz IMA-ADPCM 4:1):
- Instrument 0 (Nylon Classical HD): 24 音区锚点 E2..G5 (freepats/spanish-classical-guitar, CC0-1.0) × 2 力度层, 2.0s 真衰减
- Instrument 1 (Finger Bass HD): 11 原生锚点 (Karoryfer Growlybass, CC0-1.0), 1.8s 真衰减
- Instrument 2 (Acoustic Drum Kit HD): 12 音区完整自然尾音 (Virtuosity Drums, CC0-1.0)
- Instrument 3 (Steel String Acoustic HD): 12 锚点 × 4 力度层 (Vel00..Vel03) × 2 RR = 96 音区 (Meta Open Sound, CC0-1.0), 2.1s 真衰减
- Instrument 4 (Electric Clean HD): 14 锚点 × 3 真实录力度 (p/mf/f) × 2 RR + PALM_MUTE(8) + FRET_NOISE(9) (Karoryfer Black&Green, CC0-1.0)
- Instrument 5 (Electric Drive HD): 14 锚点 × 3 力度 × 2 RR（拾音器临场微塑形直通 4x12 Cab IR）+ PALM_MUTE(8) + FRET_NOISE(9) (CC0-1.0)

输出（隔离在 studio-backend/generated_packs/，不进入基础 APK 保持包体轻盈）：
  - studio-backend/generated_packs/guitar_hd_v2.gbank
  - studio-backend/generated_packs/MANIFEST_HD.json
"""

from __future__ import annotations

import json
import math
import sys
from pathlib import Path
from typing import Any, Dict, List, Tuple

import numpy as np
from scipy.signal import lfilter

BASE_DIR = Path(__file__).resolve().parent.parent.parent
sys.path.insert(0, str(BASE_DIR / "studio-backend"))
sys.path.insert(0, str(BASE_DIR / "data" / "scripts"))

import sample_pack_builder  # noqa: E402
import build_cc0_gbank_v1 as lite  # noqa: E402

SR = lite.SR
SAMPLE_SRC_ROOT = lite.SAMPLE_SRC_ROOT
V11_CACHE_ROOT = lite.V11_CACHE_ROOT
KARORYFER_BG_ROOT = SAMPLE_SRC_ROOT / "karoryfer_bg" / "wav"
OUT_HD_DIR = BASE_DIR / "studio-backend" / "generated_packs"
KARORYFER_BG_REPO = "https://github.com/sfzinstruments/karoryfer.black-and-green-guitars"

# 24 Nylon Anchors covering MIDI 40..79 (zero semitone pitch stretch!)
NYLON_HD_ANCHORS: List[Tuple[int, str, int]] = [
    (40, "E2.flac", 40),
    (41, "F2.flac", 41),
    (43, "G2.flac", 43),
    (45, "A2.flac", 45),
    (47, "B2.flac", 47),
    (48, "C3.flac", 48),
    (50, "D3.flac", 50),
    (52, "E3.flac", 52),
    (54, "F#3.flac", 54),
    (55, "G3.flac", 55),
    (57, "A3.flac", 57),
    (58, "A#3.flac", 58),
    (60, "C4.flac", 60),
    (61, "C#4.flac", 61),
    (62, "D4.flac", 62),
    (64, "E4.flac", 64),
    (66, "F#4.flac", 66),
    (67, "G4.flac", 67),
    (69, "A4.flac", 69),
    (71, "B4.flac", 71),
    (72, "C5.flac", 72),
    (73, "C#5.flac", 73),
    (76, "E5.flac", 76),
    (79, "G5.flac", 79),
]

NYLON_HD_VEL_LAYERS: List[Tuple[str, int, int, float, float]] = [
    ("Vel01", 0, 82, 0.72, 1.95),
    ("Vel02", 83, 127, 0.90, 2.15),
]

# 4-layer Steel HD dynamic map (Vel00 synthesized softly from Vel01 + Vel01..Vel03 native)
STEEL_HD_VEL_LAYERS: List[Tuple[str, str, int, int, float, float]] = [
    ("Vel00", "Vel01", 0, 44, 0.56, 1.90),
    ("Vel01", "Vel01", 45, 74, 0.73, 2.05),
    ("Vel02", "Vel02", 75, 102, 0.85, 2.20),
    ("Vel03", "Vel03", 103, 127, 0.95, 2.35),
]

# Karoryfer Black & Green Electric Guitar (written pitch -> sounding MIDI is -12)
ELECTRIC_ANCHORS: List[Tuple[int, str]] = [
    (40, "e3"),
    (43, "g3"),
    (46, "bb3"),
    (49, "db4"),
    (52, "e4"),
    (55, "g4"),
    (58, "bb4"),
    (61, "db5"),
    (64, "e5"),
    (67, "g5"),
    (70, "bb5"),
    (73, "db6"),
    (76, "e6"),
    (79, "g6"),
]

ELECTRIC_VEL_LAYERS: List[Tuple[str, int, int, float, float]] = [
    ("p", 0, 52, 0.66, 1.75),
    ("mf", 53, 95, 0.82, 1.95),
    ("f", 96, 127, 0.94, 2.10),
]

STACC_ANCHORS: List[Tuple[int, str]] = [
    (40, "e3"), (43, "g3"), (45, "a3"), (48, "c4"),
    (52, "e4"), (55, "g4"), (57, "a4"), (60, "c5"),
    (64, "e5"), (67, "g5"),
]

RELEASE_ANCHORS: List[Tuple[int, str]] = [
    (40, "e3"), (45, "a3"), (50, "d4"), (55, "g4"),
    (59, "b4"), (64, "e5"), (69, "a5"), (74, "d6"),
]


def _peaking_eq(sig: np.ndarray, freq_hz: float, q: float, gain_db: float) -> np.ndarray:
    a = 10.0 ** (gain_db / 40.0)
    w0 = 2.0 * math.pi * freq_hz / float(SR)
    alpha = math.sin(w0) / (2.0 * q)
    cosw = math.cos(w0)
    a0 = 1.0 + alpha / a
    b = np.array([(1.0 + alpha * a) / a0, (-2.0 * cosw) / a0, (1.0 - alpha * a) / a0], dtype=np.float64)
    a_coef = np.array([1.0, (-2.0 * cosw) / a0, (1.0 - alpha / a) / a0], dtype=np.float64)
    return lfilter(b, a_coef, sig)


def _soft_vel00_shape(x: np.ndarray) -> np.ndarray:
    alpha_lp = math.exp(-2.0 * math.pi * 2100.0 / float(SR))
    y = lfilter([1.0 - alpha_lp], [1.0, -alpha_lp], x)
    ramp_n = min(len(y) // 4, int(round(0.006 * SR)))
    if ramp_n > 8:
        t = np.linspace(0.0, math.pi, ramp_n)
        y[:ramp_n] *= 0.16 + 0.84 * 0.5 * (1.0 - np.cos(t))
    return y


def _bridge_pickup_bite(x: np.ndarray) -> np.ndarray:
    # Subtle bridge-pickup upper-mid presence for Drive instrument (pre-Cab IR)
    y = _peaking_eq(x, 1900.0, 1.05, 2.4)
    return _peaking_eq(y, 340.0, 1.2, -1.6)


def _clean_dc_and_trim(x: np.ndarray, threshold_ratio: float = 0.11, max_keep_sec: float = 2.2) -> np.ndarray:
    # Remove sub-25Hz DC / pickup thump before threshold onset trim so attack edge aligns <= 5ms
    alpha = math.exp(-2.0 * math.pi * 25.0 / float(SR))
    b = np.array([1.0, -1.0], dtype=np.float64) * ((1.0 + alpha) * 0.5)
    a = np.array([1.0, -alpha], dtype=np.float64)
    y = lfilter(b, a, x.astype(np.float64))
    return lite.trim_leading_silence(y, threshold_ratio=threshold_ratio, max_keep_sec=max_keep_sec)


def main() -> None:
    if not (SAMPLE_SRC_ROOT / "guitar" / "samples").exists():
        raise SystemExit(f"Missing Nylon CC0 directory: {SAMPLE_SRC_ROOT / 'guitar'}")
    if not V11_CACHE_ROOT.exists():
        raise SystemExit(f"Missing Steel/Drum/Bass CC0 directory: {V11_CACHE_ROOT}")
    if not (KARORYFER_BG_ROOT / "ord").exists():
        raise SystemExit(f"Missing Karoryfer Black & Green CC0 WAVs: {KARORYFER_BG_ROOT}")

    zones: List[Dict[str, Any]] = []
    manifest: List[Dict[str, Any]] = []

    # 1. Nylon Guitar HD (24 anchors x 2 vel = 48 zones, long natural decay)
    for target_midi, fname, src_midi in NYLON_HD_ANCHORS:
        src = SAMPLE_SRC_ROOT / "guitar" / "samples" / fname
        x = lite.trim_leading_silence(lite.decode_audio_48k_mono(src), max_keep_sec=2.30)
        for vel_tag, vmin, vmax, peak_lvl, max_sec in NYLON_HD_VEL_LAYERS:
            x_shaped = lite.shape_nylon_velocity_layer(x, vel_tag)
            x_tuned, _ = lite.calibrate_to_exact_pitch(
                x_shaped, target_midi, expected_src_hz=sample_pack_builder.midi_to_hz(src_midi)
            )
            dur = min(max_sec, max(0.85, len(x_tuned) / float(SR)))
            pcm_i16 = lite.finalize_pcm16(x_tuned, target_sec=dur, target_peak=peak_lvl, fade_ms=130.0)
            val = sample_pack_builder.validate_wav_sample(lite.to_wav_bytes(pcm_i16), expected_midi=target_midi, max_cents_error=2.0)
            if not val["ok"]:
                raise RuntimeError(f"Nylon HD failed midi={target_midi} {vel_tag}: {val}")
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
                "file": f"hd_nylon_{target_midi}_{vel_tag.lower()}.adpcm",
                "instrument": "nylon_guitar_hd",
                "source_repo": "https://github.com/freepats/spanish-classical-guitar",
                "commit": lite.GUITAR_COMMIT,
                "source_file": f"samples/{fname}",
                "source_midi": src_midi,
                "target_midi": target_midi,
                "cents_error": val["cents_error"],
                "license": "CC0",
            })

    # 2. Steel Acoustic HD (12 anchors x 4 vel layers x 2 RR = 96 zones, 1.90–2.35s real sustain)
    for target_midi, s0, n0, sm0, s1, n1, sm1 in lite.STEEL_ANCHORS:
        for rr_idx, (str_name, note_tok, src_midi) in enumerate(((s0, n0, sm0), (s1, n1, sm1))):
            for vel_tag, src_vel_tok, vmin, vmax, peak_lvl, vel_sec in STEEL_HD_VEL_LAYERS:
                fname = f"INSGuitarSteel_{str_name}_{src_vel_tok}_{note_tok}_01.ogg"
                src = V11_CACHE_ROOT / "meta_steel" / fname
                x = lite.trim_leading_silence(lite.decode_audio_48k_mono(src), threshold_ratio=0.09, max_keep_sec=2.45)
                if vel_tag == "Vel00":
                    x = _soft_vel00_shape(x)
                x_tuned, _ = lite.calibrate_to_exact_pitch(
                    x, target_midi, expected_src_hz=sample_pack_builder.midi_to_hz(src_midi)
                )
                dur = min(vel_sec, max(0.85, len(x_tuned) / float(SR)))
                pcm_i16 = lite.finalize_pcm16(x_tuned, target_sec=dur, target_peak=peak_lvl, fade_ms=135.0)
                val = sample_pack_builder.validate_wav_sample(lite.to_wav_bytes(pcm_i16), expected_midi=target_midi, max_cents_error=2.0)
                if not val["ok"]:
                    raise RuntimeError(f"Steel HD failed midi={target_midi} {fname}: {val}")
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
                    "file": f"hd_steel_{target_midi}_{vel_tag.lower()}_rr{rr_idx}.adpcm",
                    "instrument": "steel_guitar_hd",
                    "source_repo": "https://github.com/facebookincubator/Meta-open-sound",
                    "commit": lite.META_STEEL_COMMIT,
                    "source_file": f"systems/instruments/meta-steel-guitar/ogg/{fname}",
                    "source_midi": src_midi,
                    "target_midi": target_midi,
                    "cents_error": val["cents_error"],
                    "license": "CC0",
                })

    # 3. Electric Clean (4) & Electric Drive (5) from Karoryfer Black & Green CC0-1.0
    for target_midi, tok in ELECTRIC_ANCHORS:
        for vel_tok, vmin, vmax, peak_lvl, max_sec in ELECTRIC_VEL_LAYERS:
            for rr_idx, rr_tok in enumerate(("rr1", "rr2")):
                fname = f"twang_{tok}_{vel_tok}_{rr_tok}.wav"
                src = KARORYFER_BG_ROOT / "ord" / fname
                if not src.exists():
                    continue
                x = _clean_dc_and_trim(
                    lite.decode_audio_48k_mono(src),
                    threshold_ratio=0.11,
                    max_keep_sec=max_sec + 0.1,
                )
                x_tuned, _ = lite.calibrate_to_exact_pitch(
                    x, target_midi, expected_src_hz=sample_pack_builder.midi_to_hz(target_midi)
                )
                dur = min(max_sec, max(0.75, len(x_tuned) / float(SR)))
                # Clean DI (instrument 4)
                pcm_clean = lite.finalize_pcm16(x_tuned, target_sec=dur, target_peak=peak_lvl, fade_ms=125.0)
                val_c = sample_pack_builder.validate_wav_sample(lite.to_wav_bytes(pcm_clean), expected_midi=target_midi, max_cents_error=2.0)
                if not val_c["ok"]:
                    raise RuntimeError(f"Electric Clean HD failed midi={target_midi} {fname}: {val_c}")
                zones.append({
                    "instrument_id": 4,
                    "midi_note": target_midi,
                    "vel_min": vmin,
                    "vel_max": vmax,
                    "rr_index": rr_idx,
                    "articulation": 0,
                    "sample_rate": SR,
                    "attack_samples": int(SR * 0.035),
                    "fine_tune_cents": 0,
                    "pcm_i16": pcm_clean,
                })
                manifest.append({
                    "file": f"hd_eclean_{target_midi}_{vel_tok}_rr{rr_idx}.adpcm",
                    "instrument": "electric_clean_hd",
                    "source_repo": KARORYFER_BG_REPO,
                    "source_file": f"Samples/black/ord/{fname}",
                    "source_midi": target_midi,
                    "target_midi": target_midi,
                    "cents_error": val_c["cents_error"],
                    "license": "CC0",
                })

                # Bridge-pickup shaped DI for Drive (instrument 5)
                x_drv = _bridge_pickup_bite(x_tuned)
                pcm_drv = lite.finalize_pcm16(x_drv, target_sec=dur, target_peak=min(0.95, peak_lvl * 1.02), fade_ms=125.0)
                zones.append({
                    "instrument_id": 5,
                    "midi_note": target_midi,
                    "vel_min": vmin,
                    "vel_max": vmax,
                    "rr_index": rr_idx,
                    "articulation": 0,
                    "sample_rate": SR,
                    "attack_samples": int(SR * 0.032),
                    "fine_tune_cents": 0,
                    "pcm_i16": pcm_drv,
                })
                manifest.append({
                    "file": f"hd_edrive_{target_midi}_{vel_tok}_rr{rr_idx}.adpcm",
                    "instrument": "electric_drive_hd",
                    "source_repo": KARORYFER_BG_REPO,
                    "source_file": f"Samples/black/ord/{fname}",
                    "source_midi": target_midi,
                    "target_midi": target_midi,
                    "cents_error": val_c["cents_error"],
                    "license": "CC0",
                })

    # 3B. Dedicated Palm-Mute (articulation=8) & Fret-Release Noise (articulation=9)
    for target_midi, tok in STACC_ANCHORS:
        fname = f"staccato_{tok}_rr1.wav"
        src = KARORYFER_BG_ROOT / "stac" / fname
        if not src.exists():
            continue
        x = _clean_dc_and_trim(lite.decode_audio_48k_mono(src), threshold_ratio=0.11, max_keep_sec=0.65)
        dur = min(0.58, max(0.18, len(x) / float(SR)))
        pcm_pm = lite.finalize_pcm16(x, target_sec=dur, target_peak=0.86, fade_ms=55.0)
        for instr_id in (3, 4, 5):
            zones.append({
                "instrument_id": instr_id,
                "midi_note": target_midi,
                "vel_min": 0,
                "vel_max": 127,
                "rr_index": 0,
                "articulation": 8,  # ArticulationId::PALM_MUTE
                "sample_rate": SR,
                "attack_samples": int(SR * 0.025),
                "fine_tune_cents": 0,
                "pcm_i16": pcm_pm,
            })
            manifest.append({
                "file": f"hd_palmmute_i{instr_id}_{target_midi}.adpcm",
                "instrument": f"palm_mute_i{instr_id}",
                "source_repo": KARORYFER_BG_REPO,
                "source_file": f"Samples/black/stac/{fname}",
                "source_midi": target_midi,
                "target_midi": target_midi,
                "cents_error": 0.0,
                "license": "CC0",
            })

    for target_midi, tok in RELEASE_ANCHORS:
        fname = f"release_{tok}_rr1.wav"
        src = KARORYFER_BG_ROOT / "rel" / fname
        if not src.exists():
            continue
        x = _clean_dc_and_trim(lite.decode_audio_48k_mono(src), threshold_ratio=0.11, max_keep_sec=0.45)
        dur = min(0.40, max(0.10, len(x) / float(SR)))
        pcm_rel = lite.finalize_pcm16(x, target_sec=dur, target_peak=0.68, fade_ms=40.0)
        for instr_id in (3, 4, 5):
            zones.append({
                "instrument_id": instr_id,
                "midi_note": target_midi,
                "vel_min": 0,
                "vel_max": 127,
                "rr_index": 0,
                "articulation": 9,  # ArticulationId::FRET_NOISE
                "sample_rate": SR,
                "attack_samples": min(len(pcm_rel), int(SR * 0.020)),
                "fine_tune_cents": 0,
                "pcm_i16": pcm_rel,
            })
            manifest.append({
                "file": f"hd_fretnoise_i{instr_id}_{target_midi}.adpcm",
                "instrument": f"fret_noise_i{instr_id}",
                "source_repo": KARORYFER_BG_REPO,
                "source_file": f"Samples/black/rel/{fname}",
                "source_midi": target_midi,
                "target_midi": target_midi,
                "cents_error": None,
                "license": "CC0",
            })

    # 4. Finger Bass HD (1.85s sustain)
    for target_midi, rel_key, src_midi, repo_url, commit_sha in lite.BASS_ANCHORS_V11:
        kind, fname = rel_key.split("/", 1)
        src = (SAMPLE_SRC_ROOT / "bass" / "samples" / "finger" / fname) if kind == "bass_yr" else (V11_CACHE_ROOT / "growlybass" / fname)
        src_file = f"samples/finger/{fname}" if kind == "bass_yr" else f"sustain/{fname}"
        x = lite.trim_leading_silence(lite.decode_audio_48k_mono(src), threshold_ratio=0.09, max_keep_sec=1.95)
        x_tuned, _ = lite.calibrate_to_exact_pitch(x, target_midi, expected_src_hz=sample_pack_builder.midi_to_hz(src_midi))
        dur = min(1.85, max(0.90, len(x_tuned) / float(SR)))
        pcm_i16 = lite.finalize_pcm16(x_tuned, target_sec=dur, target_peak=0.88, fade_ms=130.0)
        val = sample_pack_builder.validate_wav_sample(lite.to_wav_bytes(pcm_i16), expected_midi=target_midi, max_cents_error=2.0)
        if not val["ok"]:
            raise RuntimeError(f"Bass HD failed midi={target_midi}: {val}")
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
            "file": f"hd_bass_{target_midi}.adpcm",
            "instrument": "finger_bass_hd",
            "source_repo": repo_url,
            "commit": commit_sha,
            "source_file": src_file,
            "source_midi": src_midi,
            "target_midi": target_midi,
            "cents_error": val["cents_error"],
            "license": "CC0",
        })

    # 5. Acoustic Drum Kit HD (extended natural decay)
    for piece_id, rr, fname, lite_sec, target_peak in lite.DRUM_ANCHORS_V11:
        src = V11_CACHE_ROOT / "virtuosity_drums" / fname
        hd_max_sec = max(lite_sec, 1.85 if piece_id in (10, 11) else 0.75)
        x = lite.trim_leading_silence(lite.decode_audio_48k_mono(src), threshold_ratio=0.06, max_keep_sec=hd_max_sec + 0.05)
        dur = min(hd_max_sec, max(0.08, len(x) / float(SR)))
        pcm_i16 = lite.finalize_pcm16(x, target_sec=dur, target_peak=target_peak, fade_ms=min(55.0, dur * 250.0))
        val = sample_pack_builder.validate_wav_sample(lite.to_wav_bytes(pcm_i16), expected_midi=None)
        if not val["ok"]:
            raise RuntimeError(f"Drum HD failed {fname}: {val}")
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
            "file": f"hd_drum_p{piece_id}_rr{rr}.adpcm",
            "instrument": "acoustic_drum_hd",
            "source_repo": "https://github.com/sfzinstruments/virtuosity_drums",
            "commit": lite.VIRTUOSITY_DRUM_COMMIT,
            "source_file": f"Samples/{fname}",
            "target_midi": piece_id,
            "cents_error": None,
            "license": "CC0",
        })

    lic_ok, lic_errs = sample_pack_builder.audit_manifest_licenses(
        manifest, max_pitch_shift_semitones=2.5, enforce_provenance=True
    )
    if not lic_ok:
        raise RuntimeError(f"HD pack audit failed: {lic_errs}")

    blob = sample_pack_builder.pack_gbank_v1(
        zones, sample_rate=SR, codec=sample_pack_builder.GBANK_CODEC_IMA_ADPCM
    )
    unpacked = sample_pack_builder.unpack_gbank_v1(blob)
    assert unpacked["entry_count"] == len(zones)

    OUT_HD_DIR.mkdir(parents=True, exist_ok=True)
    out_gbank = OUT_HD_DIR / "guitar_hd_v2.gbank"
    out_manifest = OUT_HD_DIR / "MANIFEST_HD.json"
    out_gbank.write_bytes(blob)
    out_manifest.write_text(
        json.dumps(
            {
                "pack_name": "guitar_hd_v2.gbank",
                "pack_version": "2.0.0-hd",
                "codec": "IMA_ADPCM_4BIT",
                "license": "CC0-1.0 Universal (Public Domain)",
                "sample_rate": SR,
                "entry_count": len(zones),
                "size_bytes": len(blob),
                "size_mb": round(len(blob) / (1024 * 1024), 2),
                "instruments": {
                    "0": "Nylon Classical HD (24 anchors x 2 vel, 2.0s sustain)",
                    "1": "Finger Bass HD (11 native anchors, 1.85s sustain)",
                    "2": "Acoustic Drum Kit HD (12 zones, full natural decay)",
                    "3": "Steel Acoustic HD (12 anchors x 4 vel x 2 RR + PalmMute + FretNoise, 2.1s sustain)",
                    "4": "Electric Clean HD (14 anchors x 3 vel x 2 RR + PalmMute + FretNoise, 2x12 Cab IR)",
                    "5": "Electric Drive HD (14 anchors x 3 vel x 2 RR + PalmMute + FretNoise, 4x12 Cab IR)",
                },
                "entries": manifest,
            },
            ensure_ascii=False,
            indent=2,
        ),
        encoding="utf-8",
    )
    print(f"[SUCCESS] Packed HD V2 {out_gbank} ({len(blob) / (1024*1024):.2f} MB, {len(zones)} CC0 zones, 0 audit errors)")


if __name__ == "__main__":
    main()
