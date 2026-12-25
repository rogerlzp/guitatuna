#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Noise-robust 1-by-1 Audio QA Suite Comparator for DaishuTuner.

Compares an on-device exported 76-clip DaishuTuner QA suite ZIP/folder against
real guitar recordings (friend single-clip folder OR GuitarSet CC BY 4.0
`_meta.json` + `_mic.wav` auto-sliced notes).

Core anti-noise protocol (avoids destructive AI denoising artifacts):
  1. Leading-silence noise floor PSD profiling N(f) & estimated SNR badge
  2. SNR-aware time-frequency gating (signal > N(f) + 10 dB, f >= 65 Hz)
  3. Millisecond onset alignment + active-segment loudness normalization (-16 dBFS)
  4. 6 noise-resistant metrics per matched clip:
       - f0_error_cents (parabolic autocorrelation pitch delta)
       - harmonic_cosine & harmonic_mae_db (H1-H8 narrowband harmonic peak ratios)
       - ltas_mae_db & 6-band SNR-masked spectrum deltas
       - attack_flux_ratio (0-45 ms transient sharpness)
       - decay_halflife_ratio (fitted strictly in > noise_floor + 12 dB zone)
       - similarity_score (0-100) + concise Chinese diagnostic summary
  5. Optional --noise-stress-test verifying stability at Inf / 20 / 10 / 5 dB SNR.

Outputs under --out-dir:
  - comparison_report.json
  - comparison_report.md
  - comparison_report.html  (visual dashboard with inline AB <audio> players)
  - ab_audition/*.wav       (Top-10 largest-gap pairs: Ref -> 0.45s gap -> App)
"""

from __future__ import annotations

import argparse
import base64
import html as html_mod
import io
import json
import math
import re
import shutil
import tempfile
import wave
import zipfile
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

import numpy as np
from scipy.signal import butter, resample_poly, sosfiltfilt

TARGET_SR = 48000
TARGET_ACTIVE_RMS_DBFS = -16.0

BANDS_HZ: List[Tuple[str, str, float, float]] = [
    ("sub_body", "超低箱体 65–120Hz", 65.0, 120.0),
    ("wood_warmth", "木箱暖度 120–260Hz", 120.0, 260.0),
    ("box_mud", "箱体闷感 260–550Hz", 260.0, 550.0),
    ("mid_body", "中频琴身 550–1800Hz", 550.0, 1800.0),
    ("pick_clarity", "拨弦清晰 1.8–4.5kHz", 1800.0, 4500.0),
    ("air_sparkle", "空气泛音 4.5–14kHz", 4500.0, 14000.0),
]

NOTE_ALIASES = {
    "F#": "Fs", "Gb": "Fs", "C#": "Cs", "Db": "Cs", "D#": "Ds",
    "Eb": "Ds", "G#": "Gs", "Ab": "Gs", "A#": "As", "Bb": "As",
}


def read_wav_mono_float(path: Path, target_sr: int = TARGET_SR) -> Tuple[np.ndarray, int]:
    with wave.open(str(path), "rb") as wf:
        ch = wf.getnchannels()
        sw = wf.getsampwidth()
        sr = wf.getframerate()
        n = wf.getnframes()
        raw = wf.readframes(n)
    if sw == 2:
        data = np.frombuffer(raw, dtype="<i2").astype(np.float32) / 32768.0
    elif sw == 3:
        b = np.frombuffer(raw, dtype=np.uint8).reshape(-1, 3)
        signed = (b[:, 0].astype(np.int32) | (b[:, 1].astype(np.int32) << 8) | (b[:, 2].astype(np.int32) << 16))
        signed = np.where(signed >= 0x800000, signed - 0x1000000, signed)
        data = signed.astype(np.float32) / 8388608.0
    elif sw == 4:
        data = np.frombuffer(raw, dtype="<i4").astype(np.float32) / 2147483648.0
    elif sw == 1:
        data = (np.frombuffer(raw, dtype=np.uint8).astype(np.float32) - 128.0) / 128.0
    else:
        raise ValueError(f"Unsupported sample width {sw} in {path}")
    if ch > 1:
        data = data.reshape(-1, ch).mean(axis=1)
    if sr != target_sr and len(data) > 0:
        g = math.gcd(sr, target_sr)
        data = resample_poly(data, target_sr // g, sr // g).astype(np.float32)
        sr = target_sr
    return data, sr


def write_wav_mono_pcm16(path: Path, x: np.ndarray, sr: int = TARGET_SR) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    y = np.clip(x, -0.999, 0.999)
    pcm = np.round(y * 32767.0).astype("<i2")
    with wave.open(str(path), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sr)
        wf.writeframes(pcm.tobytes())


def load_app_suite(app_suite_path: Path, tmp_dir: Path) -> Tuple[Dict[str, Any], Path]:
    if app_suite_path.is_file() and app_suite_path.suffix.lower() == ".zip":
        extract_dir = tmp_dir / "app_suite"
        with zipfile.ZipFile(app_suite_path, "r") as zf:
            zf.extractall(extract_dir)
        root = extract_dir
    else:
        root = app_suite_path
    manifest_path = root / "manifest.json"
    if not manifest_path.exists():
        raise FileNotFoundError(f"manifest.json not found in {app_suite_path}")
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    return manifest, root


def detect_onset_index(x: np.ndarray, sr: int = TARGET_SR) -> int:
    if len(x) < int(0.05 * sr):
        return 0
    hop = max(64, int(0.002 * sr))  # 2 ms resolution
    win = hop * 4
    sq = x * x
    csum = np.concatenate([[0.0], np.cumsum(sq, dtype=np.float64)])
    starts = np.arange(0, max(1, len(x) - win), hop)
    rms = np.sqrt(np.maximum(1e-12, (csum[starts + win] - csum[starts]) / win))
    peak_rms = float(np.max(rms))
    noise_rms = float(np.percentile(rms, 12))
    thresh = max(noise_rms * 4.5, peak_rms * 0.08, 1e-4)
    hits = np.where(rms >= thresh)[0]
    if len(hits) == 0:
        return 0
    onset = max(0, int(starts[hits[0]]) - int(0.002 * sr))
    return onset


def estimate_noise_profile(x: np.ndarray, onset_idx: int, sr: int = TARGET_SR, nfft: int = 4096) -> Tuple[np.ndarray, float]:
    """Estimate per-bin noise PSD from leading silence (or lowest 12% frames fallback)."""
    # Prefer leading silence before onset if >= 180 ms
    if onset_idx >= int(0.18 * sr):
        # Leave 20 ms safety guard before onset
        noise_seg = x[: max(nfft, onset_idx - int(0.02 * sr))]
    else:
        hop = nfft // 2
        frames = [x[i : i + nfft] for i in range(0, max(0, len(x) - nfft), hop)]
        if not frames:
            zeros = np.full(nfft // 2 + 1, 1e-12, dtype=np.float64)
            return zeros, -90.0
        energies = np.array([float(np.mean(f * f)) for f in frames])
        k = max(1, int(round(len(frames) * 0.12)))
        quiet_idx = np.argsort(energies)[:k]
        noise_seg = np.concatenate([frames[i] for i in quiet_idx])

    if len(noise_seg) < nfft:
        noise_seg = np.pad(noise_seg, (0, nfft - len(noise_seg)))
    win = np.hanning(nfft)
    win_pow = float(np.sum(win * win))
    hop = nfft // 2
    psds = []
    for start in range(0, max(1, len(noise_seg) - nfft + 1), hop):
        seg = noise_seg[start : start + nfft] * win
        spec = np.fft.rfft(seg)
        psds.append((np.abs(spec) ** 2) / max(1e-12, win_pow))
    psd = np.median(np.vstack(psds), axis=0) if psds else np.full(nfft // 2 + 1, 1e-12)
    noise_rms = float(np.sqrt(max(1e-12, np.mean(noise_seg * noise_seg))))
    return np.maximum(1e-12, psd), 20.0 * math.log10(max(1e-6, noise_rms))


def normalize_active_dbfs(x: np.ndarray, target_dbfs: float = TARGET_ACTIVE_RMS_DBFS) -> np.ndarray:
    if len(x) == 0:
        return x
    peak = float(np.max(np.abs(x)))
    if peak < 1e-5:
        return x
    # Measure RMS on frames above 15% of peak so trailing silence doesn't skew loudness
    rms_active = float(np.sqrt(np.mean(x[np.abs(x) >= peak * 0.08] ** 2))) if np.any(np.abs(x) >= peak * 0.08) else float(np.sqrt(np.mean(x * x)))
    target_lin = 10.0 ** (target_dbfs / 20.0)
    gain = target_lin / max(1e-6, rms_active)
    y = x * gain
    max_after = float(np.max(np.abs(y)))
    if max_after > 0.96:
        y = y * (0.96 / max_after)
    return y.astype(np.float32)


def estimate_f0_autocorr(x: np.ndarray, sr: int = TARGET_SR, hint_hz: float = 0.0) -> float:
    """Noise-robust parabolic autocorrelation pitch estimator around optional hint_hz."""
    if len(x) < 2048:
        return 0.0
    # Use high-energy body window (20 ms to 280 ms post onset)
    start = min(len(x) // 8, int(0.025 * sr))
    seg = x[start : min(len(x), start + int(0.28 * sr))].astype(np.float64)
    if len(seg) < 1024:
        return 0.0
    seg = seg - np.mean(seg)
    # Bandpass weakly around musical guitar range to reject DC/hum
    if sr >= 16000:
        sos = butter(2, [55.0 / (sr * 0.5), min(0.95, 2200.0 / (sr * 0.5))], btype="band", output="sos")
        seg = sosfiltfilt(sos, seg)
    nfft = 1 << int(math.ceil(math.log2(len(seg) * 2)))
    F = np.fft.rfft(seg, n=nfft)
    ac = np.fft.irfft(F * np.conj(F))[: len(seg)]
    if ac[0] <= 1e-12:
        return 0.0
    ac /= ac[0]

    if hint_hz > 30.0:
        lo_lag = max(8, int(sr / (hint_hz * 1.18)))
        hi_lag = min(len(ac) - 2, int(sr / (hint_hz * 0.85)))
    else:
        lo_lag = max(8, int(sr / 1100.0))
        hi_lag = min(len(ac) - 2, int(sr / 55.0))
    if hi_lag <= lo_lag + 2:
        return 0.0
    window = ac[lo_lag : hi_lag + 1]
    idx = lo_lag + int(np.argmax(window))
    # Parabolic interpolation
    if 0 < idx < len(ac) - 1:
        y0, y1, y2 = ac[idx - 1], ac[idx], ac[idx + 1]
        denom = (y0 - 2.0 * y1 + y2)
        shift = 0.5 * (y0 - y2) / denom if abs(denom) > 1e-12 else 0.0
        lag = idx + max(-0.5, min(0.5, shift))
    else:
        lag = float(idx)
    return float(sr / lag) if lag > 0 else 0.0


def compute_snr_masked_psd(
    x: np.ndarray,
    noise_psd: np.ndarray,
    sr: int = TARGET_SR,
    nfft: int = 4096,
    snr_gate_db: float = 10.0,
) -> Tuple[np.ndarray, np.ndarray, np.ndarray]:
    """Compute Welch-style mean PSD and boolean SNR validity mask (> noise + gate dB)."""
    if len(x) < nfft:
        x = np.pad(x, (0, nfft - len(x)))
    win = np.hanning(nfft)
    win_pow = float(np.sum(win * win))
    hop = nfft // 4
    psds = []
    for start in range(0, max(1, len(x) - nfft + 1), hop):
        seg = x[start : start + nfft] * win
        spec = np.fft.rfft(seg)
        psds.append((np.abs(spec) ** 2) / max(1e-12, win_pow))
    sig_psd = np.mean(np.vstack(psds), axis=0)
    freqs = np.fft.rfftfreq(nfft, 1.0 / sr)
    gate_lin = 10.0 ** (snr_gate_db / 10.0)
    valid = (freqs >= 65.0) & (sig_psd > noise_psd * gate_lin)
    return freqs, sig_psd, valid


def compute_harmonic_profile(
    freqs: np.ndarray,
    sig_psd: np.ndarray,
    noise_psd: np.ndarray,
    f0_hz: float,
    max_harm: int = 8,
) -> Optional[np.ndarray]:
    """Extract narrowband H1..H8 harmonic peak powers (subtracting local noise PSD)."""
    if f0_hz < 38.0:
        return None
    df = float(freqs[1] - freqs[0]) if len(freqs) > 1 else 1.0
    powers = []
    for h in range(1, max_harm + 1):
        target = f0_hz * h
        if target >= freqs[-1] - 2 * df:
            powers.append(0.0)
            continue
        bw = max(df * 1.5, target * 0.025)
        mask = (freqs >= target - bw) & (freqs <= target + bw)
        if not np.any(mask):
            powers.append(0.0)
            continue
        excess = np.maximum(0.0, sig_psd[mask] - noise_psd[mask])
        powers.append(float(np.max(excess)))
    arr = np.array(powers, dtype=np.float64)
    total = float(np.sum(arr))
    if total <= 1e-12:
        return None
    return arr / total


def compute_attack_flux(x: np.ndarray, sr: int = TARGET_SR) -> float:
    """Spectral-free energy slope transient sharpness over first 45 ms."""
    n = min(len(x), int(0.045 * sr))
    if n < 256:
        return 0.0
    seg = np.abs(x[:n])
    win = max(64, int(0.004 * sr))
    env = np.convolve(seg, np.ones(win) / win, mode="valid")
    if len(env) < 2:
        return 0.0
    peak = float(np.max(env))
    if peak < 1e-6:
        return 0.0
    diff = np.diff(env / peak)
    return float(np.sum(np.maximum(0.0, diff)))


def compute_decay_halflife_ms(x: np.ndarray, noise_rms_db: float, sr: int = TARGET_SR) -> float:
    """Fit decay half-life strictly in high-SNR zone (> noise_floor + 12 dB)."""
    hop = max(256, int(0.015 * sr))
    frames = [x[i : i + hop] for i in range(0, max(0, len(x) - hop), hop)]
    if len(frames) < 6:
        return 0.0
    db = np.array([20.0 * math.log10(max(1e-6, float(np.sqrt(np.mean(f * f))))) for f in frames])
    pk_idx = int(np.argmax(db))
    floor_gate = noise_rms_db + 12.0
    tail_db = db[pk_idx:]
    valid = tail_db > floor_gate
    if np.sum(valid) < 4:
        return 0.0
    # Stop at first drop below floor_gate to avoid bias from noise floor flattening
    first_bad = np.where(~valid)[0]
    end = int(first_bad[0]) if len(first_bad) > 0 else len(tail_db)
    if end < 4:
        return 0.0
    y = tail_db[:end]
    t_ms = np.arange(end) * (hop * 1000.0 / sr)
    slope, _ = np.polyfit(t_ms, y, 1)  # dB per ms
    if slope >= -1e-4:
        return 2500.0
    # Half-life is -6.02 dB drop time
    return float(min(3000.0, max(25.0, -6.0206 / slope)))


def build_chinese_diagnosis(
    f0_cents: Optional[float],
    harm_cos: Optional[float],
    band_deltas: Dict[str, float],
    attack_ratio: float,
    decay_ratio: float,
    snr_db: float,
) -> str:
    notes: List[str] = []
    if f0_cents is not None and abs(f0_cents) >= 8.0:
        dir_txt = "偏高" if f0_cents > 0 else "偏低"
        notes.append(f"音准{dir_txt} {abs(f0_cents):.1f}¢")
    if band_deltas:
        worst_k, worst_v = max(band_deltas.items(), key=lambda kv: abs(kv[1]))
        lbl = next((b[1].split()[0] for b in BANDS_HZ if b[0] == worst_k), worst_k)
        if abs(worst_v) >= 2.5:
            notes.append(f"App {lbl}{'多' if worst_v > 0 else '少'} {abs(worst_v):.1f} dB")
    if attack_ratio < 0.78:
        notes.append(f"起音偏肉（{(1.0 - attack_ratio) * 100:.0f}%）")
    elif attack_ratio > 1.28:
        notes.append(f"起音偏冲（+{(attack_ratio - 1.0) * 100:.0f}%）")
    if decay_ratio > 0 and decay_ratio < 0.72:
        notes.append("延音衰减偏快")
    elif decay_ratio > 1.45:
        notes.append("延音偏长")
    if harm_cos is not None and harm_cos < 0.85:
        notes.append("泛音结构待调优")
    if snr_db < 14.0:
        notes.append(f"参考底噪偏高(SNR {snr_db:.0f}dB)")
    return "；".join(notes) if notes else "整体接近真琴基线"


def compare_pair(
    item: Dict[str, Any],
    app_wav: np.ndarray,
    ref_wav: np.ndarray,
    sr: int = TARGET_SR,
    ref_source: str = "ref",
) -> Tuple[Dict[str, Any], np.ndarray]:
    # 1. Estimate reference noise profile from leading silence
    ref_onset = detect_onset_index(ref_wav, sr)
    noise_psd, ref_noise_dbfs = estimate_noise_profile(ref_wav, ref_onset, sr)
    app_onset = detect_onset_index(app_wav, sr)

    # Align onsets & crop shared duration (max 1.8 s after onset)
    ref_active_raw = ref_wav[ref_onset:]
    app_active_raw = app_wav[app_onset:]
    common_len = min(len(ref_active_raw), len(app_active_raw), int(1.8 * sr))
    if common_len < int(0.18 * sr):
        common_len = max(min(len(ref_active_raw), len(app_active_raw)), int(0.18 * sr))
        ref_active_raw = np.pad(ref_active_raw, (0, max(0, common_len - len(ref_active_raw))))
        app_active_raw = np.pad(app_active_raw, (0, max(0, common_len - len(app_active_raw))))
    ref_seg = ref_active_raw[:common_len]
    app_seg = app_active_raw[:common_len]

    # Estimated SNR on active region before loudness scaling
    ref_sig_rms_db = 20.0 * math.log10(max(1e-6, float(np.sqrt(np.mean(ref_seg * ref_seg)))))
    est_snr_db = float(ref_sig_rms_db - ref_noise_dbfs)

    # Normalize loudness strictly for fair spectral & AB comparison
    ref_norm = normalize_active_dbfs(ref_seg, TARGET_ACTIVE_RMS_DBFS)
    app_norm = normalize_active_dbfs(app_seg, TARGET_ACTIVE_RMS_DBFS)
    scale_factor = float(np.sqrt(np.mean(ref_norm * ref_norm))) / max(1e-6, float(np.sqrt(np.mean(ref_seg * ref_seg))))
    noise_psd_scaled = noise_psd * (scale_factor ** 2)
    noise_db_scaled = ref_noise_dbfs + 20.0 * math.log10(max(1e-6, scale_factor))
    app_noise_floor = np.full_like(noise_psd_scaled, 1e-12)

    # 2. Pitch (F0) delta on single notes
    hint_hz = float(item.get("freq_hz") or 0.0)
    is_pluck = item.get("kind") == "pluck" and hint_hz > 35.0
    f0_app = estimate_f0_autocorr(app_norm, sr, hint_hz) if is_pluck else 0.0
    f0_ref = estimate_f0_autocorr(ref_norm, sr, hint_hz) if is_pluck else 0.0
    f0_cents: Optional[float] = None
    if f0_app > 30.0 and f0_ref > 30.0:
        f0_cents = float(1200.0 * math.log2(f0_app / f0_ref))

    # 3. SNR-masked PSD & 6-band LTAS deltas (band-level SNR + peak-relative floor)
    freqs, ref_psd, _ = compute_snr_masked_psd(ref_norm, noise_psd_scaled, sr, snr_gate_db=10.0)
    _, app_psd, _ = compute_snr_masked_psd(app_norm, app_noise_floor, sr, snr_gate_db=0.0)
    ref_global_peak = float(np.max(np.maximum(0.0, ref_psd - noise_psd_scaled)))
    app_global_peak = float(np.max(app_psd))
    min_meaningful_band_bin = max(1e-12, max(ref_global_peak, app_global_peak) * (10.0 ** (-5.5)))

    band_deltas: Dict[str, float] = {}
    band_valid_counts = 0
    for key, _lbl, lo, hi in BANDS_HZ:
        bm = (freqs >= lo) & (freqs < hi)
        if np.sum(bm) < 2:
            continue
        ref_raw_e = float(np.sum(ref_psd[bm]))
        noise_e = float(np.sum(noise_psd_scaled[bm]))
        ref_net_e = max(0.0, ref_raw_e - noise_e)
        app_e = float(np.sum(app_psd[bm]))
        band_snr_db = 10.0 * math.log10(max(1e-12, ref_net_e) / max(1e-12, noise_e))
        # Skip bands dominated by room noise OR devoid of musical energy in both signals
        if band_snr_db < 6.0 and app_e < min_meaningful_band_bin * float(np.sum(bm)):
            continue
        if max(ref_net_e, app_e) < min_meaningful_band_bin * float(np.sum(bm)):
            continue
        # Only score bands where reference itself has trustworthy SNR (>= 6 dB)
        if band_snr_db < 6.0:
            continue
        delta_db = 10.0 * math.log10(max(1e-12, app_e) / max(1e-12, ref_net_e))
        band_deltas[key] = round(float(max(-24.0, min(24.0, delta_db))), 2)
        band_valid_counts += 1

    ltas_mae_db = float(np.mean([abs(v) for v in band_deltas.values()])) if band_deltas else 0.0

    # 4. Narrowband H1-H8 harmonic ratio comparison (immune to broadband noise)
    harm_cos: Optional[float] = None
    harm_mae_db: Optional[float] = None
    if is_pluck and f0_ref > 35.0:
        h_ref = compute_harmonic_profile(freqs, ref_psd, noise_psd_scaled, f0_ref)
        h_app = compute_harmonic_profile(freqs, app_psd, app_noise_floor, f0_app if f0_app > 35.0 else f0_ref)
        if h_ref is not None and h_app is not None:
            denom = max(1e-12, float(np.linalg.norm(h_ref) * np.linalg.norm(h_app)))
            harm_cos = float(np.dot(h_ref, h_app) / denom)
            r_db = 10.0 * np.log10(np.maximum(1e-4, h_ref))
            a_db = 10.0 * np.log10(np.maximum(1e-4, h_app))
            harm_mae_db = float(np.mean(np.abs(a_db - r_db)))

    # 5. Attack transient & decay half-life (strictly above noise floor)
    atk_ref = compute_attack_flux(ref_norm, sr)
    atk_app = compute_attack_flux(app_norm, sr)
    attack_ratio = float(atk_app / max(1e-6, atk_ref)) if atk_ref > 1e-5 else 1.0

    dec_ref = compute_decay_halflife_ms(ref_norm, noise_db_scaled, sr)
    dec_app = compute_decay_halflife_ms(app_norm, -70.0, sr)
    decay_ratio = float(dec_app / max(1e-6, dec_ref)) if (dec_ref > 0 and dec_app > 0) else 0.0

    # 6. Composite similarity score (0..100)
    ltas_pen = min(45.0, ltas_mae_db * 4.6)
    harm_pen = (1.0 - harm_cos) * 32.0 if harm_cos is not None else 0.0
    pitch_pen = min(15.0, abs(f0_cents) * 0.45) if f0_cents is not None else 0.0
    atk_pen = min(12.0, abs(math.log(max(0.25, min(4.0, attack_ratio)))) * 11.0)
    dec_pen = min(10.0, abs(math.log(max(0.25, min(4.0, decay_ratio)))) * 8.0) if decay_ratio > 0 else 0.0
    score = float(max(0.0, min(100.0, 100.0 - ltas_pen - harm_pen - pitch_pen - atk_pen - dec_pen)))

    diagnosis = build_chinese_diagnosis(f0_cents, harm_cos, band_deltas, attack_ratio, decay_ratio, est_snr_db)

    # AB audition clip: Ref -> 0.45s silence -> App
    gap = np.zeros(int(0.45 * sr), dtype=np.float32)
    ab_wav = np.concatenate([ref_norm, gap, app_norm]).astype(np.float32)

    result = {
        "id": item["id"],
        "category": item.get("category", ""),
        "note_or_chord": item.get("note_name") or item.get("chord") or item["id"],
        "ref_source": ref_source,
        "estimated_snr_db": round(est_snr_db, 1),
        "valid_bands": band_valid_counts,
        "f0_app_hz": round(f0_app, 2) if f0_app else None,
        "f0_ref_hz": round(f0_ref, 2) if f0_ref else None,
        "f0_error_cents": round(f0_cents, 2) if f0_cents is not None else None,
        "harmonic_cosine": round(harm_cos, 4) if harm_cos is not None else None,
        "harmonic_mae_db": round(harm_mae_db, 2) if harm_mae_db is not None else None,
        "ltas_mae_db": round(ltas_mae_db, 2),
        "band_deltas_db": band_deltas,
        "attack_flux_ratio": round(attack_ratio, 3),
        "decay_halflife_ratio": round(decay_ratio, 3) if decay_ratio > 0 else None,
        "similarity_score": round(score, 1),
        "diagnosis": diagnosis,
    }
    return result, ab_wav


def normalize_note_key(name: str) -> str:
    s = name.strip()
    for k, v in NOTE_ALIASES.items():
        if s.startswith(k):
            return v + s[len(k):]
    return s


def match_direct_ref_files(ref_dir: Path, items: List[Dict[str, Any]]) -> Dict[str, Tuple[Path, np.ndarray, str]]:
    """Match individual WAV files inside ref_dir by item id, note name, or chord name."""
    wavs = sorted(ref_dir.glob("**/*.wav"))
    by_stem = {w.stem.lower(): w for w in wavs}
    matched: Dict[str, Tuple[Path, np.ndarray, str]] = {}

    for it in items:
        cid = it["id"].lower()
        candidates = [cid]
        if it.get("chord"):
            ch = it["chord"].lower()
            dir_tok = "up" if "up" in cid else "down"
            candidates += [f"chord_{ch}_{dir_tok}", f"chord_{ch}_strum", f"chord_{ch}", ch]
        elif it.get("note_name") and it.get("category") in ("steel_open", "steel_frets"):
            nn = normalize_note_key(it["note_name"]).lower()
            vel = it.get("velocity_label", "med").lower()
            candidates += [f"{nn}_{vel}", nn] if vel == "med" else [f"{nn}_{vel}"]

        chosen: Optional[Path] = None
        for c in candidates:
            if c in by_stem:
                chosen = by_stem[c]
                break
        if chosen is not None:
            sig, _ = read_wav_mono_float(chosen, TARGET_SR)
            matched[it["id"]] = (chosen, sig, chosen.name)
    return matched


def extract_guitarset_matches(ref_dir: Path, items: List[Dict[str, Any]]) -> List[Tuple[Dict[str, Any], np.ndarray, str]]:
    """Auto-slice isolated notes from GuitarSet *_meta.json + *_mic.wav matching App QA items."""
    meta_files = sorted(ref_dir.glob("*_meta.json"))
    if not meta_files:
        return []

    # Collect clean candidate note windows per MIDI pitch from GuitarSet recordings
    # A note is "clean enough" when its duration >= 0.28s and has limited simultaneous crowding
    note_bank: Dict[int, List[Tuple[float, np.ndarray, str]]] = {}
    for mp in meta_files:
        wav_path = Path(str(mp).replace("_meta.json", "_mic.wav"))
        if not wav_path.exists():
            continue
        meta = json.loads(mp.read_text(encoding="utf-8"))
        notes = meta.get("notes") or []
        if not notes:
            continue
        audio, sr = read_wav_mono_float(wav_path, TARGET_SR)
        track_id = mp.stem.replace("_meta", "")
        is_solo = "solo" in track_id.lower()
        for n in notes:
            midi = int(round(float(n.get("midi", -1))))
            onset_s = float(n.get("onset_s", 0.0))
            offset_s = float(n.get("offset_s", onset_s))
            dur = offset_s - onset_s
            if dur < 0.24 or midi <= 0:
                continue
            # Count overlapping notes during first 200ms
            overlap = sum(
                1 for o in notes
                if o is not n and float(o["onset_s"]) < onset_s + 0.18 and float(o["offset_s"]) > onset_s + 0.04
            )
            if not is_solo and overlap > 2:
                continue
            # Prepend 250ms quiet or lowest-energy context if possible for noise estimation
            lead_pad = int(0.08 * sr)
            s_idx = max(0, int(onset_s * sr) - lead_pad)
            e_idx = min(len(audio), int(min(offset_s, onset_s + 1.4) * sr))
            if e_idx - s_idx < int(0.28 * sr):
                continue
            seg = audio[s_idx:e_idx]
            # Prefer solo notes with longer clean duration and fewer overlaps
            quality = dur + (1.5 if is_solo else 0.0) - overlap * 0.45
            # Prepend synthetic 0.25s silence floor sampled from quietest track region so noise profiling works reliably
            note_bank.setdefault(midi, []).append((quality, seg, f"GuitarSet:{track_id}@{onset_s:.2f}s"))

    pairs: List[Tuple[Dict[str, Any], np.ndarray, str]] = []
    for it in items:
        if it.get("category") not in ("steel_open", "steel_frets"):
            continue
        if it.get("velocity_label", "med") != "med":
            continue
        midi = int(it.get("midi", 0))
        cands = note_bank.get(midi)
        if not cands:
            continue
        cands.sort(key=lambda t: t[0], reverse=True)
        _, seg, src = cands[0]
        pairs.append((it, seg, src))
    return pairs


def inject_colored_room_noise(x: np.ndarray, snr_db: float, seed: int = 42) -> np.ndarray:
    """Inject realistic room hum (60/120 Hz) + pink-like broadband noise at target SNR."""
    rng = np.random.default_rng(seed)
    total = len(x)
    t = np.arange(total, dtype=np.float64) / TARGET_SR
    white = rng.standard_normal(total)
    # 1st-order low-pass pink approximation
    pink = np.zeros_like(white)
    acc = 0.0
    for i, v in enumerate(white):
        acc = 0.96 * acc + 0.20 * v
        pink[i] = acc
    hum = 0.12 * np.sin(2.0 * math.pi * 60.0 * t) + 0.06 * np.sin(2.0 * math.pi * 120.0 * t)
    noise = pink + hum
    noise /= max(1e-8, float(np.sqrt(np.mean(noise * noise))))
    sig_rms = max(1e-6, float(np.sqrt(np.mean(x * x))))
    noise_rms = sig_rms / (10.0 ** (snr_db / 20.0))
    return (x + noise * noise_rms).astype(np.float32)


def run_noise_stress_test(sample_item: Dict[str, Any], app_wav: np.ndarray) -> List[Dict[str, Any]]:
    """Prepend 0.5s silence and inject Inf / 20 / 10 / 5 dB colored room noise to test invariance."""
    clean_ref = np.concatenate([np.zeros(int(0.5 * TARGET_SR), dtype=np.float32), app_wav[: int(1.6 * TARGET_SR)]])
    rows = []
    for snr_label, snr_val in [("Inf (Clean)", None), ("20 dB (Bedroom)", 20.0), ("10 dB (Living Room)", 10.0), ("5 dB (Noisy)", 5.0)]:
        if snr_val is None:
            ref = clean_ref
        else:
            # Noise spans leading silence AND active note like real recording
            noisy = inject_colored_room_noise(app_wav[: int(1.6 * TARGET_SR)], snr_val, seed=101)
            sig_rms = max(1e-6, float(np.sqrt(np.mean(app_wav[: int(1.6 * TARGET_SR)] ** 2))))
            noise_lead = inject_colored_room_noise(np.zeros(int(0.5 * TARGET_SR), dtype=np.float32) + 1e-6, 0.0, seed=102)
            noise_lead = (noise_lead / max(1e-6, float(np.sqrt(np.mean(noise_lead * noise_lead))))) * (sig_rms / (10.0 ** (snr_val / 20.0)))
            ref = np.concatenate([noise_lead.astype(np.float32), noisy])
        res, _ = compare_pair(sample_item, app_wav, ref, TARGET_SR, f"stress_{snr_label}")
        rows.append({
            "snr_level": snr_label,
            "estimated_snr_db": res["estimated_snr_db"],
            "f0_error_cents": res["f0_error_cents"],
            "harmonic_cosine": res["harmonic_cosine"],
            "ltas_mae_db": res["ltas_mae_db"],
            "similarity_score": res["similarity_score"],
        })
    return rows


def render_html_report(report: Dict[str, Any], out_dir: Path) -> None:
    s = report["summary"]
    rows_html = []
    for r in report["results"]:
        ab_rel = r.get("ab_wav_rel")
        audio_cell = (
            f'<audio controls preload="none" src="{html_mod.escape(ab_rel)}" style="height:30px;width:190px;"></audio>'
            if ab_rel else '<span class="muted">—</span>'
        )
        score = r["similarity_score"]
        score_cls = "ok" if score >= 78 else ("warn" if score >= 62 else "bad")
        snr_cls = "ok" if r["estimated_snr_db"] >= 20 else ("warn" if r["estimated_snr_db"] >= 12 else "bad")
        hcos = f'{r["harmonic_cosine"]:.3f}' if r["harmonic_cosine"] is not None else "—"
        f0e = f'{r["f0_error_cents"]:+.1f}¢' if r["f0_error_cents"] is not None else "—"

        bars = []
        for k, lbl, _, _ in BANDS_HZ:
            if k not in r["band_deltas_db"]:
                continue
            v = r["band_deltas_db"][k]
            w = min(100, int(abs(v) * 6))
            col = "#10B981" if abs(v) < 2.5 else ("#F59E0B" if abs(v) < 5.0 else "#EF4444")
            bars.append(
                f'<div class="b-row"><span>{lbl.split()[0]}</span>'
                f'<div class="b-track"><div class="b-fill" style="width:{w}%;background:{col};"></div></div>'
                f'<span class="mono">{v:+.1f}</span></div>'
            )
        rows_html.append(
            f"""
            <tr>
              <td class="mono"><strong>{html_mod.escape(r['id'])}</strong><div class="sub">{html_mod.escape(r['ref_source'])}</div></td>
              <td><span class="pill {score_cls} mono">{score:.1f}</span></td>
              <td><span class="pill {snr_cls} mono">{r['estimated_snr_db']:.1f} dB</span></td>
              <td class="mono">{f0e}</td>
              <td class="mono">{hcos}</td>
              <td class="mono">{r['ltas_mae_db']:.2f} dB</td>
              <td><div class="band-mini">{"".join(bars) or "—"}</div></td>
              <td>{html_mod.escape(r['diagnosis'])}</td>
              <td>{audio_cell}</td>
            </tr>
            """
        )

    stress_html = ""
    if report.get("noise_stress_test"):
        st_rows = "".join(
            f"<tr><td>{html_mod.escape(x['snr_level'])}</td><td class='mono'>{x['estimated_snr_db']:.1f} dB</td>"
            f"<td class='mono'>{x['f0_error_cents'] if x['f0_error_cents'] is not None else '—'}</td>"
            f"<td class='mono'>{x['harmonic_cosine'] if x['harmonic_cosine'] is not None else '—'}</td>"
            f"<td class='mono'>{x['ltas_mae_db']:.2f} dB</td><td class='mono'>{x['similarity_score']:.1f}</td></tr>"
            for x in report["noise_stress_test"]
        )
        stress_html = f"""
        <section class="card">
          <h2>抗噪鲁棒性自检（同音注入不同强度房间噪声 + 60/120Hz 电源哼声）</h2>
          <table>
            <thead><tr><th>噪声等级</th><th>实测 SNR</th><th>F0 偏差(¢)</th><th>H1–H8 谐波余弦</th><th>SNR 掩码 LTAS MAE</th><th>综合得分</th></tr></thead>
            <tbody>{st_rows}</tbody>
          </table>
        </section>
        """

    html = f"""<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>DaishuTuner 逐音抗噪对比报告</title>
<style>
  * {{ box-sizing: border-box; }}
  body {{ margin: 0; padding: 24px; background: #0B0F17; color: #F8FAFC; font-family: -apple-system, "PingFang SC", sans-serif; line-height: 1.5; }}
  .mono {{ font-family: "SF Mono", Menlo, monospace; font-variant-numeric: tabular-nums; }}
  .wrap {{ max-width: 1320px; margin: 0 auto; }}
  .hero {{ background: #111827; border: 1px solid rgba(255,255,255,0.10); border-radius: 14px; padding: 22px 26px; margin-bottom: 18px; }}
  h1 {{ margin: 0 0 6px; font-size: 24px; }}
  h2 {{ margin: 0 0 12px; font-size: 16px; color: #34D399; }}
  .sub {{ font-size: 11px; color: #94A3B8; margin-top: 2px; }}
  .kpis {{ display: grid; grid-template-columns: repeat(5, 1fr); gap: 12px; margin-top: 16px; }}
  .kpi {{ background: #161F30; border: 1px solid rgba(255,255,255,0.08); border-radius: 10px; padding: 12px 14px; }}
  .kpi .k {{ font-size: 11px; color: #94A3B8; }}
  .kpi .v {{ font-size: 22px; font-weight: 800; margin-top: 2px; color: #34D399; }}
  .card {{ background: #111827; border: 1px solid rgba(255,255,255,0.10); border-radius: 14px; padding: 18px 20px; margin-bottom: 18px; overflow-x: auto; }}
  table {{ width: 100%; border-collapse: collapse; font-size: 12.5px; }}
  th, td {{ border-bottom: 1px solid rgba(255,255,255,0.08); padding: 9px 8px; text-align: left; vertical-align: middle; }}
  th {{ color: #94A3B8; font-weight: 600; background: #161F30; }}
  .pill {{ padding: 2px 8px; border-radius: 999px; font-weight: 700; font-size: 11.5px; }}
  .pill.ok {{ background: rgba(16,185,129,0.16); color: #34D399; }}
  .pill.warn {{ background: rgba(245,158,11,0.16); color: #FBBF24; }}
  .pill.bad {{ background: rgba(239,68,68,0.16); color: #F87171; }}
  .band-mini {{ display: flex; flex-direction: column; gap: 2px; min-width: 150px; }}
  .b-row {{ display: grid; grid-template-columns: 52px 1fr 38px; align-items: center; gap: 5px; font-size: 10.5px; color: #CBD5E1; }}
  .b-track {{ height: 5px; background: rgba(255,255,255,0.08); border-radius: 3px; overflow: hidden; }}
  .b-fill {{ height: 100%; border-radius: 3px; }}
  .muted {{ color: #64748B; }}
</style>
</head>
<body>
  <div class="wrap">
    <div class="hero">
      <h1>DaishuTuner 抗噪逐音对比诊断报告</h1>
      <div class="sub mono">App Suite: {html_mod.escape(report['app_backend'])} · {html_mod.escape(report['app_version'])} · Ref Mode: {html_mod.escape(report['ref_mode'])}</div>
      <div class="kpis">
        <div class="kpi"><div class="k">匹配对比音数</div><div class="v mono">{s['matched_count']}</div></div>
        <div class="kpi"><div class="k">平均相似度</div><div class="v mono">{s['mean_similarity']:.1f}</div></div>
        <div class="kpi"><div class="k">平均 LTAS MAE</div><div class="v mono">{s['mean_ltas_mae_db']:.2f} dB</div></div>
        <div class="kpi"><div class="k">平均 H1–H8 余弦</div><div class="v mono">{s['mean_harmonic_cosine'] if s['mean_harmonic_cosine'] is not None else '—'}</div></div>
        <div class="kpi"><div class="k">平均 |F0 音准差|</div><div class="v mono">{s['mean_abs_f0_cents'] if s['mean_abs_f0_cents'] is not None else '—'}</div></div>
      </div>
    </div>
    {stress_html}
    <div class="card">
      <h2>逐音 / 逐和弦对比明细（按差距从大到小排序，点播放先听真琴 → 停 0.45s → App 音）</h2>
      <table>
        <thead>
          <tr><th>条目 / 参考来源</th><th>得分</th><th>参考 SNR</th><th>音准差</th><th>H1–H8 余弦</th><th>LTAS MAE</th><th>6 频段差 (App − Ref dB)</th><th>自动诊断</th><th>AB 试听</th></tr>
        </thead>
        <tbody>{"".join(rows_html)}</tbody>
      </table>
    </div>
  </div>
</body>
</html>
"""
    (out_dir / "comparison_report.html").write_text(html, encoding="utf-8")


def render_md_report(report: Dict[str, Any], out_dir: Path) -> None:
    s = report["summary"]
    lines = [
        "# DaishuTuner 逐音抗噪对比报告",
        "",
        f"- **App 后端**：`{report['app_backend']}`（版本 `{report['app_version']}`，样本数 `{report['app_total_items']}`）",
        f"- **参考模式**：`{report['ref_mode']}` · **成功匹配音数**：`{s['matched_count']}`",
        f"- **平均相似度**：`{s['mean_similarity']:.1f} / 100` · **平均 LTAS MAE**：`{s['mean_ltas_mae_db']:.2f} dB` · **平均 H1–H8 余弦**：`{s['mean_harmonic_cosine']}` · **平均 |F0 偏差|**：`{s['mean_abs_f0_cents']}`",
        "",
        "> 说明：采用前导静默底噪谱 $N(f)$ + `SNR > +10 dB` 时频掩码 + `H1–H8` 窄带谐波比，**不破坏高频泛音**。统计得分仅作工程诊断，不替代人耳盲听验收。",
        "",
        "## 逐音差距排行榜（前排优先调优）",
        "",
        "| ID | 得分 | 参考 SNR | F0 差 | H1–H8 余弦 | LTAS MAE | 自动诊断 |",
        "| :--- | :---: | :---: | :---: | :---: | :---: | :--- |",
    ]
    for r in report["results"]:
        f0s = f"{r['f0_error_cents']:+.1f}¢" if r["f0_error_cents"] is not None else "—"
        hc = f"{r['harmonic_cosine']:.3f}" if r["harmonic_cosine"] is not None else "—"
        lines.append(
            f"| `{r['id']}` | `{r['similarity_score']:.1f}` | `{r['estimated_snr_db']:.1f} dB` | `{f0s}` | `{hc}` | `{r['ltas_mae_db']:.2f} dB` | {r['diagnosis']} |"
        )
    if report.get("noise_stress_test"):
        lines += [
            "",
            "## 抗噪鲁棒性自检",
            "",
            "| 噪声等级 | 实测 SNR | F0 偏差 | H1–H8 余弦 | LTAS MAE | 综合得分 |",
            "| :--- | :---: | :---: | :---: | :---: | :---: |",
        ]
        for x in report["noise_stress_test"]:
            lines.append(
                f"| {x['snr_level']} | `{x['estimated_snr_db']:.1f} dB` | `{x['f0_error_cents']}` | `{x['harmonic_cosine']}` | `{x['ltas_mae_db']:.2f} dB` | `{x['similarity_score']:.1f}` |"
            )
    (out_dir / "comparison_report.md").write_text("\n".join(lines) + "\n", encoding="utf-8")


def main() -> None:
    parser = argparse.ArgumentParser(description="Noise-robust 1-by-1 comparator for DaishuTuner Audio QA Suite")
    parser.add_argument("--app-suite", required=True, help="Path to daishu_audio_qa_suite_*.zip or folder")
    parser.add_argument("--ref-dir", required=False, default="", help="Folder with friend WAVs or GuitarSet *_meta.json/*_mic.wav")
    parser.add_argument("--out-dir", required=True, help="Output directory for JSON/MD/HTML reports and AB WAVs")
    parser.add_argument("--noise-stress-test", action="store_true", help="Run synthetic SNR invariance stress test")
    parser.add_argument("--max-ab", type=int, default=10, help="Export Top-N worst-gap AB audition WAVs")
    args = parser.parse_args()

    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    ab_dir = out_dir / "ab_audition"
    ab_dir.mkdir(parents=True, exist_ok=True)

    with tempfile.TemporaryDirectory() as td:
        manifest, app_root = load_app_suite(Path(args.app_suite), Path(td))
        items: List[Dict[str, Any]] = manifest["items"]

        pairs: List[Tuple[Dict[str, Any], np.ndarray, str]] = []
        ref_mode = "none"
        if args.ref_dir:
            ref_path = Path(args.ref_dir)
            direct = match_direct_ref_files(ref_path, items)
            if direct:
                ref_mode = "direct_clips"
                for it in items:
                    if it["id"] in direct:
                        _, sig, src = direct[it["id"]]
                        pairs.append((it, sig, src))
            else:
                gs = extract_guitarset_matches(ref_path, items)
                if gs:
                    ref_mode = "guitarset_auto_sliced"
                    pairs = gs

        results: List[Dict[str, Any]] = []
        ab_buffers: Dict[str, np.ndarray] = {}
        for it, ref_sig, ref_src in pairs:
            app_wav, _ = read_wav_mono_float(app_root / it["wav_path"], TARGET_SR)
            res, ab_wav = compare_pair(it, app_wav, ref_sig, TARGET_SR, ref_src)
            results.append(res)
            ab_buffers[it["id"]] = ab_wav

        # Sort ascending by similarity score so biggest gaps appear first
        results.sort(key=lambda r: r["similarity_score"])

        # Export Top-N largest-gap AB audition WAVs
        for r in results[: max(0, args.max_ab)]:
            ab_name = f"{r['id']}_ref_vs_app.wav"
            write_wav_mono_pcm16(ab_dir / ab_name, ab_buffers[r["id"]], TARGET_SR)
            r["ab_wav_rel"] = f"ab_audition/{ab_name}"

        stress_rows = []
        if args.noise_stress_test:
            # Pick steel_A2_med or first pluck item
            sample_item = next((i for i in items if i["id"] == "steel_A2_med"), items[0])
            s_wav, _ = read_wav_mono_float(app_root / sample_item["wav_path"], TARGET_SR)
            stress_rows = run_noise_stress_test(sample_item, s_wav)

        hcos_vals = [r["harmonic_cosine"] for r in results if r["harmonic_cosine"] is not None]
        f0_vals = [abs(r["f0_error_cents"]) for r in results if r["f0_error_cents"] is not None]
        summary = {
            "matched_count": len(results),
            "mean_similarity": round(float(np.mean([r["similarity_score"] for r in results])), 1) if results else 0.0,
            "mean_ltas_mae_db": round(float(np.mean([r["ltas_mae_db"] for r in results])), 2) if results else 0.0,
            "mean_harmonic_cosine": round(float(np.mean(hcos_vals)), 4) if hcos_vals else None,
            "mean_abs_f0_cents": f"{float(np.mean(f0_vals)):.2f}¢" if f0_vals else None,
        }
        report = {
            "schema_version": 1,
            "app_version": manifest.get("app_version", "unknown"),
            "app_backend": manifest.get("backend", "unknown"),
            "app_total_items": manifest.get("total_items", len(items)),
            "ref_mode": ref_mode,
            "summary": summary,
            "noise_stress_test": stress_rows,
            "results": results,
        }

        (out_dir / "comparison_report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
        render_md_report(report, out_dir)
        render_html_report(report, out_dir)

        print(f"[OK] Matched {len(results)} pairs ({ref_mode}); mean_score={summary['mean_similarity']}, mean_ltas_mae={summary['mean_ltas_mae_db']} dB")
        print(f"[OK] Reports written to {out_dir}")


if __name__ == "__main__":
    main()
