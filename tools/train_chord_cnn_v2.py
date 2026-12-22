#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Wave 4.2: Train GCNN2 chord verifier on GuitarSet (CC BY 4.0) with:
  1. Sub-bin 4096-pt zero-padded FFT interpolation (fixes E2/F2 integer FFT collapse)
  2. Two-channel temporal representation [full_spec_z, half_frame_flux_z] inside 2048 samples
  3. 26 classes: 0="N" (actively trained on silence/noise/muted thumps + GuitarSet N),
     1..12=Major triads, 13..24=Minor triads, 25="EXT_NON_TRIAD" (7th/dim/sus/add9)
  4. Comp + Solo mixed curriculum + crosstalk + phone-speaker high-pass + synthetic room RIR
  5. Composite validation selection (comp + crosstalk + solo) + temperature calibration (ECE)

Outputs:
  android-app/app/src/main/assets/models/chord_verifier_v2.gcnn
  private/datasets/guitarset_ccby/models/chord_verifier_v2_eval.json
"""

from __future__ import annotations

import json
import math
import os
import struct
import time
import wave
from pathlib import Path
from typing import Dict, List, Optional, Tuple

os.environ.setdefault("KMP_DUPLICATE_LIB_OK", "TRUE")

import numpy as np
import torch
import torch.nn as nn

torch.set_num_threads(1)

SR = 22050
WIN = 2048
HALF_WIN = 1024
N_FFT = 4096
MIDI_MIN = 40
NUM_SPEC = 36  # MIDI 40..75
NUM_CHROMA = 12
NUM_CLASSES = 26  # 0=N, 1..12=Maj, 13..24=Min, 25=EXT_NON_TRIAD
IN_CHANNELS = 2

NOTE_NAMES = ["C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"]
CLASS_LABELS = (
    ["N"]
    + [f"{n}" for n in NOTE_NAMES]
    + [f"{n}m" for n in NOTE_NAMES]
    + ["EXT"]
)

PC_MAP = {
    "C": 0, "B#": 0,
    "C#": 1, "DB": 1,
    "D": 2,
    "D#": 3, "EB": 3,
    "E": 4, "FB": 4,
    "F": 5, "E#": 5,
    "F#": 6, "GB": 6,
    "G": 7,
    "G#": 8, "AB": 8,
    "A": 9,
    "A#": 10, "BB": 10,
    "B": 11, "CB": 11,
}

REPO_ROOT = Path(__file__).resolve().parents[1]
DATASET_DIR = REPO_ROOT / "private" / "datasets" / "guitarset_ccby"
SPLIT_PATH = DATASET_DIR / "splits" / "player_group_split_v1.json"
OUT_EVAL_PATH = DATASET_DIR / "models" / "chord_verifier_v2_eval.json"
OUT_GCNN_PATH = REPO_ROOT / "android-app" / "app" / "src" / "main" / "assets" / "models" / "chord_verifier_v2.gcnn"

_HANN_FULL = (0.5 * (1.0 - np.cos(2.0 * np.pi * np.arange(WIN) / (WIN - 1)))).astype(np.float32)
_HANN_HALF = (0.5 * (1.0 - np.cos(2.0 * np.pi * np.arange(HALF_WIN) / (HALF_WIN - 1)))).astype(np.float32)
_DF = SR / float(N_FFT)  # 5.3833 Hz/bin

# Precompute fractional bin centers for MIDI 40..75
_MIDI_BINS = np.array(
    [(440.0 * (2.0 ** ((m - 69.0) / 12.0))) / _DF for m in range(MIDI_MIN, MIDI_MIN + NUM_SPEC)],
    dtype=np.float64,
)


def jams_chord_to_class_v2(val: str) -> Optional[int]:
    if not val:
        return None
    v = val.strip()
    if v in ("N", "X", ""):
        return 0
    if ":" in v:
        root_str, qual = v.split(":", 1)
    else:
        root_str, qual = v, "maj"
    root_clean = root_str.split("/")[0].strip().upper()
    pc = PC_MAP.get(root_clean)
    if pc is None:
        return None

    ql = qual.split("/")[0].strip().lower()
    # Explicit non-triad extensions get class 25 instead of corrupting maj/min triads
    ext_markers = ("7", "9", "11", "13", "sus", "dim", "hdim", "aug", "add")
    if any(tok in ql for tok in ext_markers):
        return 25
    if ql in ("min", "m") or ql.startswith("min("):
        return 13 + pc
    if ql in ("maj", "") or ql.startswith("maj("):
        return 1 + pc
    return 25


def read_wav_mono_22k(path: Path) -> np.ndarray:
    with wave.open(str(path), "rb") as wf:
        ch = wf.getnchannels()
        sw = wf.getsampwidth()
        sr_in = wf.getframerate()
        raw = wf.readframes(wf.getnframes())
    if sw == 2:
        arr = np.frombuffer(raw, dtype="<i2").astype(np.float32) / 32768.0
    elif sw == 4:
        arr = np.frombuffer(raw, dtype="<i4").astype(np.float32) / 2147483648.0
    else:
        raise ValueError(f"Unsupported sample width {sw}")
    if ch > 1:
        arr = arr.reshape(-1, ch).mean(axis=1)
    if sr_in != SR:
        # Pure NumPy linear-interpolation resample avoids loading scipy OpenMP runtime on macOS
        new_len = max(1, int(round(len(arr) * (SR / float(sr_in)))))
        xp = np.linspace(0.0, len(arr) - 1, num=len(arr), dtype=np.float64)
        x = np.linspace(0.0, len(arr) - 1, num=new_len, dtype=np.float64)
        arr = np.interp(x, xp, arr).astype(np.float32)
    return arr


def _interp_midi_energies(mag: np.ndarray) -> np.ndarray:
    """Linearly interpolate 4096-pt FFT magnitudes at exact MIDI 40..75 frequencies."""
    raw = np.empty(NUM_SPEC, dtype=np.float64)
    max_k = len(mag) - 1
    for i, bf in enumerate(_MIDI_BINS):
        k0 = int(math.floor(bf))
        k1 = min(max_k, k0 + 1)
        frac = bf - k0
        val = mag[k0] * (1.0 - frac) + mag[k1] * frac
        # Also sample slight side-shoulders (+-0.35 bin) weighted 0.25 to accommodate vibrato/inharmonicity
        kl = max(1, int(round(bf - 0.5)))
        kr = min(max_k, int(round(bf + 0.5)))
        raw[i] = 0.70 * val + 0.15 * mag[kl] + 0.15 * mag[kr]
    return raw


def extract_frame_features_v2(frame2048: np.ndarray) -> Tuple[np.ndarray, np.ndarray]:
    """
    Extract [2, 36] z-scored log-semitone spectra (full + half-frame temporal flux)
    and [12] L2-normalized bass-weighted chroma.
    """
    f = frame2048.astype(np.float32)
    # Channel 0: Full 2048 Hann -> zero-padded 4096 FFT
    buf_full = np.zeros(N_FFT, dtype=np.float32)
    buf_full[:WIN] = f * _HANN_FULL
    mag_full = np.abs(np.fft.rfft(buf_full))
    raw_lin = _interp_midi_energies(mag_full)
    spec_full = np.log1p(raw_lin * 50.0)
    mean0 = float(np.mean(spec_full))
    std0 = max(1e-4, float(np.std(spec_full)))
    ch0 = ((spec_full - mean0) / std0).astype(np.float32)

    # Channel 1: Half-frame temporal flux normalized by channel-0 std floor (never blow up steady-state noise!)
    buf_l = np.zeros(N_FFT, dtype=np.float32)
    buf_r = np.zeros(N_FFT, dtype=np.float32)
    buf_l[:HALF_WIN] = f[:HALF_WIN] * _HANN_HALF
    buf_r[:HALF_WIN] = f[HALF_WIN:WIN] * _HANN_HALF
    mag_l = np.abs(np.fft.rfft(buf_l))
    mag_r = np.abs(np.fft.rfft(buf_r))
    flux_spec = np.log1p(_interp_midi_energies(mag_r) * 50.0) - np.log1p(_interp_midi_energies(mag_l) * 50.0)
    ch1 = np.clip(flux_spec / max(0.35, std0), -3.0, 3.0).astype(np.float32)

    spec_2ch = np.stack([ch0, ch1], axis=0)

    chroma = np.zeros(NUM_CHROMA, dtype=np.float32)
    for i in range(NUM_SPEC):
        midi = MIDI_MIN + i
        weight = 1.25 if midi < 52 else 1.0
        chroma[midi % 12] += float(raw_lin[i]) * weight
    norm = max(1e-6, float(np.linalg.norm(chroma)))
    chroma /= norm
    return spec_2ch, chroma.astype(np.float32)


def _highpass_first_order(x: np.ndarray, cutoff_hz: float) -> np.ndarray:
    rc = 1.0 / (2.0 * math.pi * cutoff_hz)
    dt = 1.0 / SR
    a = rc / (rc + dt)
    # Vectorized 1-pole pre-emphasis/highpass approximation (~200-350Hz roll-off)
    dx = np.empty_like(x)
    dx[0] = x[0]
    dx[1:] = x[1:] - a * x[:-1]
    return dx


def _apply_synthetic_rir(x: np.ndarray, rng: np.random.Generator) -> np.ndarray:
    """Short room/tabletop early reflections within 2048 window."""
    y = x.copy()
    taps = [(int(rng.integers(45, 160)), float(rng.uniform(0.14, 0.30))),
            (int(rng.integers(180, 420)), float(rng.uniform(0.06, 0.16)))]
    for d, g in taps:
        y[d:] += g * x[:-d]
    return y


def _pitch_jitter(x: np.ndarray, cents: float) -> np.ndarray:
    if abs(cents) < 0.5:
        return x
    ratio = 2.0 ** (cents / 1200.0)
    idx = np.arange(len(x), dtype=np.float64) * ratio
    idx_clipped = np.clip(idx, 0.0, len(x) - 1.0001)
    i0 = np.floor(idx_clipped).astype(np.int64)
    frac = (idx_clipped - i0).astype(np.float32)
    return x[i0] * (1.0 - frac) + x[np.minimum(len(x) - 1, i0 + 1)] * frac


def load_chord_intervals_v2(jams_path: Path) -> List[Tuple[float, float, int]]:
    data = json.loads(jams_path.read_text(encoding="utf-8"))
    for ann in data.get("annotations", []):
        if ann.get("namespace") == "chord" and ann.get("data"):
            out = []
            for item in ann["data"]:
                cls = jams_chord_to_class_v2(str(item.get("value", "")))
                if cls is not None:
                    t0 = float(item["time"])
                    t1 = t0 + float(item["duration"])
                    out.append((t0, t1, cls))
            if out:
                return out
    return []


def collect_split_examples_v2(
    entries: List[Dict],
    frames_per_track: int = 48,
    comp_only: bool = False,
    min_rms: float = 0.015,
    include_n_class: bool = True,
) -> Tuple[np.ndarray, np.ndarray, np.ndarray, List[bool], np.ndarray]:
    specs: List[np.ndarray] = []
    chromas: List[np.ndarray] = []
    labels: List[int] = []
    is_comp_flags: List[bool] = []
    raw_frames: List[np.ndarray] = []

    for ent in entries:
        is_comp = "_comp" in ent["track_id"]
        if comp_only and not is_comp:
            continue
        jams_p = DATASET_DIR / ent["jams"]
        wav_p = DATASET_DIR / ent["mic_wav"]
        intervals = load_chord_intervals_v2(jams_p)
        if not intervals:
            continue
        pcm = read_wav_mono_22k(wav_p)
        if len(pcm) < WIN + 100:
            continue
        starts = np.linspace(0, len(pcm) - WIN - 1, frames_per_track, dtype=int)
        for s in starts:
            seg = pcm[s : s + WIN]
            rms = float(np.sqrt(np.mean(seg * seg)))
            t_center = (s + WIN * 0.5) / float(SR)
            cls_id = None
            for t0, t1, cid in intervals:
                if t0 <= t_center <= t1:
                    cls_id = cid
                    break
            if cls_id is None:
                continue
            if cls_id == 0:
                if not include_n_class:
                    continue
            elif rms < min_rms:
                continue
            sp, ch = extract_frame_features_v2(seg)
            specs.append(sp)
            chromas.append(ch)
            labels.append(cls_id)
            is_comp_flags.append(is_comp)
            raw_frames.append(seg.copy())

    return (
        np.stack(specs, axis=0),
        np.stack(chromas, axis=0),
        np.array(labels, dtype=np.int64),
        is_comp_flags,
        np.stack(raw_frames, axis=0),
    )


class ChordVerifier2DCnn(nn.Module):
    """Lightweight GCNN2: Conv1d over [2, 36] + Chroma[12], < 250 KB exported."""

    def __init__(self) -> None:
        super().__init__()
        self.conv1 = nn.Conv1d(IN_CHANNELS, 28, kernel_size=5, stride=1, padding=2)
        self.conv2 = nn.Conv1d(28, 36, kernel_size=5, stride=2, padding=2)
        self.conv3 = nn.Conv1d(36, 36, kernel_size=3, stride=2, padding=1)
        self.relu = nn.ReLU()
        self.drop = nn.Dropout(0.24)
        self.fc1 = nn.Linear(36 * 9 + NUM_CHROMA, 72)
        self.fc2 = nn.Linear(72, NUM_CLASSES)

    def forward(self, spec: torch.Tensor, chroma: torch.Tensor) -> torch.Tensor:
        x = self.relu(self.conv1(spec))
        x = self.relu(self.conv2(x))
        x = self.relu(self.conv3(x))
        x = torch.cat([x.flatten(1), chroma], dim=1)
        x = self.drop(self.relu(self.fc1(x)))
        return self.fc2(x)


def export_gcnn2(model: ChordVerifier2DCnn, temperature: float, out_path: Path) -> None:
    """Export GCNN v2 binary (bakes 1/temperature directly into fc2 for fast calibrated Java inference)."""
    out_path.parent.mkdir(parents=True, exist_ok=True)
    state = model.state_dict()
    inv_t = np.float32(1.0 / max(0.1, float(temperature)))
    fc2_w = (state["fc2.weight"].detach().cpu().numpy() * inv_t).astype("<f4")
    fc2_b = (state["fc2.bias"].detach().cpu().numpy() * inv_t).astype("<f4")
    layers = [
        state["conv1.weight"].detach().cpu().numpy().astype("<f4"),
        state["conv1.bias"].detach().cpu().numpy().astype("<f4"),
        state["conv2.weight"].detach().cpu().numpy().astype("<f4"),
        state["conv2.bias"].detach().cpu().numpy().astype("<f4"),
        state["conv3.weight"].detach().cpu().numpy().astype("<f4"),
        state["conv3.bias"].detach().cpu().numpy().astype("<f4"),
        state["fc1.weight"].detach().cpu().numpy().astype("<f4"),
        state["fc1.bias"].detach().cpu().numpy().astype("<f4"),
        fc2_w,
        fc2_b,
    ]
    buf = bytearray()
    buf += b"GCNN"
    buf += struct.pack("<IIIII", 2, NUM_CLASSES, NUM_SPEC, NUM_CHROMA, IN_CHANNELS)
    for arr in layers:
        buf += struct.pack("<I", arr.size)
        buf += arr.tobytes(order="C")
    out_path.write_bytes(bytes(buf))


def compute_ece(probs: np.ndarray, labels: np.ndarray, n_bins: int = 10) -> float:
    conf = np.max(probs, axis=1)
    pred = np.argmax(probs, axis=1)
    acc = (pred == labels).astype(np.float64)
    ece = 0.0
    for b in range(n_bins):
        lo, hi = b / n_bins, (b + 1) / n_bins
        mask = (conf >= lo) & (conf < hi if b < n_bins - 1 else conf <= hi)
        if np.any(mask):
            ece += (np.sum(mask) / len(labels)) * abs(float(np.mean(acc[mask])) - float(np.mean(conf[mask])))
    return round(float(ece), 4)


def fit_temperature(logits: np.ndarray, labels: np.ndarray) -> float:
    best_t = 1.0
    best_nll = float("inf")
    for t in np.linspace(0.5, 3.0, 101):
        scaled = logits / t
        scaled -= np.max(scaled, axis=1, keepdims=True)
        ex = np.exp(scaled)
        pr = ex / np.sum(ex, axis=1, keepdims=True)
        nll = -float(np.mean(np.log(np.clip(pr[np.arange(len(labels)), labels], 1e-8, 1.0))))
        if nll < best_nll:
            best_nll = nll
            best_t = float(t)
    return round(best_t, 3)


def evaluate_arrays_v2(
    model: ChordVerifier2DCnn,
    specs: np.ndarray,
    chromas: np.ndarray,
    labels: np.ndarray,
    is_comp: List[bool],
    temperature: float = 1.0,
) -> Dict[str, float]:
    model.eval()
    with torch.no_grad():
        logits = (model(torch.from_numpy(specs), torch.from_numpy(chromas)).numpy()) / temperature
    scaled = logits - np.max(logits, axis=1, keepdims=True)
    ex = np.exp(scaled)
    probs = ex / np.sum(ex, axis=1, keepdims=True)

    pred = np.argmax(probs, axis=1)
    top1 = pred == labels
    top3_idx = np.argsort(logits, axis=1)[:, -3:]
    top3 = np.array([labels[i] in top3_idx[i] for i in range(len(labels))], dtype=bool)
    comp_mask = np.array(is_comp, dtype=bool)
    solo_mask = ~comp_mask
    triad_mask = (labels >= 1) & (labels <= 24)
    ext_mask = labels == 25
    n_mask = labels == 0

    return {
        "n_samples": int(len(labels)),
        "all_top1": round(float(np.mean(top1)), 4),
        "all_top3": round(float(np.mean(top3)), 4),
        "comp_top1": round(float(np.mean(top1[comp_mask])), 4) if np.any(comp_mask) else 0.0,
        "comp_triad_top1": round(float(np.mean(top1[comp_mask & triad_mask])), 4) if np.any(comp_mask & triad_mask) else 0.0,
        "comp_top3": round(float(np.mean(top3[comp_mask])), 4) if np.any(comp_mask) else 0.0,
        "solo_top1": round(float(np.mean(top1[solo_mask])), 4) if np.any(solo_mask) else 0.0,
        "solo_triad_top1": round(float(np.mean(top1[solo_mask & triad_mask])), 4) if np.any(solo_mask & triad_mask) else 0.0,
        "ext_recall": round(float(np.mean(top1[ext_mask])), 4) if np.any(ext_mask) else 0.0,
        "n_class_recall": round(float(np.mean(top1[n_mask])), 4) if np.any(n_mask) else 0.0,
        "ece": compute_ece(probs, labels),
    }


def build_synthetic_n_examples(n_count: int, rng: np.random.Generator) -> Tuple[np.ndarray, np.ndarray, np.ndarray]:
    """Generate realistic N-class frames: ambient room pink noise, faint hum, and percussive muted thumps."""
    specs = np.empty((n_count, IN_CHANNELS, NUM_SPEC), dtype=np.float32)
    chromas = np.empty((n_count, NUM_CHROMA), dtype=np.float32)
    labels = np.zeros(n_count, dtype=np.int64)
    for i in range(n_count):
        mode = i % 3
        if mode == 0:
            # Pinkish room floor noise
            white = rng.normal(0.0, 0.008, size=WIN).astype(np.float32)
            seg = np.cumsum(white) * 0.25
            seg -= np.mean(seg)
            seg = np.clip(seg, -0.04, 0.04).astype(np.float32)
        elif mode == 1:
            # Percussive muted-string thump (broadband short impulse, no sustained harmonic pitch)
            seg = rng.normal(0.0, 0.025, size=WIN).astype(np.float32)
            onset = int(rng.integers(200, 1400))
            env = np.zeros(WIN, dtype=np.float32)
            tail = WIN - onset
            env[onset:] = np.exp(-np.arange(tail) / 140.0).astype(np.float32)
            seg *= env
        else:
            # Very quiet near-silence residual
            seg = rng.normal(0.0, 0.0015, size=WIN).astype(np.float32)
        specs[i], chromas[i] = extract_frame_features_v2(seg)
    return specs, chromas, labels


def main() -> int:
    t0 = time.time()
    torch.manual_seed(20261222)
    rng = np.random.default_rng(20261222)

    split = json.loads(SPLIT_PATH.read_text(encoding="utf-8"))
    print(f"Loading GuitarSet v2 (train={len(split['train'])}, val={len(split['val'])}, holdout={len(split['holdout_test'])})...")

    # Train on harmonic comp tracks (+ small subset via comp_only=True keeps triad geometry crisp; solo single-notes dilute triads!)
    tr_sp, tr_ch, tr_lb, tr_comp, tr_raw = collect_split_examples_v2(
        split["train"], frames_per_track=72, comp_only=True, min_rms=0.016, include_n_class=True
    )
    va_sp, va_ch, va_lb, va_comp, va_raw = collect_split_examples_v2(
        split["val"], frames_per_track=30, comp_only=False, min_rms=0.015, include_n_class=True
    )
    te_sp, te_ch, te_lb, te_comp, te_raw = collect_split_examples_v2(
        split["holdout_test"], frames_per_track=30, comp_only=False, min_rms=0.015, include_n_class=True
    )

    # Validation crosstalk set (used inside composite checkpoint selection!)
    va_xt_sp = np.empty_like(va_sp)
    va_xt_ch = np.empty_like(va_ch)
    for i in range(len(va_raw)):
        j = (i + 29) % len(va_raw)
        fg = _apply_synthetic_rir(va_raw[i], rng)
        bg = _highpass_first_order(va_raw[j], 240.0)
        fg_rms = max(1e-4, float(np.sqrt(np.mean(fg * fg))))
        bg_rms = max(1e-4, float(np.sqrt(np.mean(bg * bg))))
        mixed = (fg + 0.316 * (fg_rms / bg_rms) * bg + rng.normal(0.0, 0.004 * fg_rms, size=WIN)).astype(np.float32)
        va_xt_sp[i], va_xt_ch[i] = extract_frame_features_v2(mixed)

    # Holdout speaker-EQ + RIR + -10dB crosstalk stress test
    te_xt_sp = np.empty_like(te_sp)
    te_xt_ch = np.empty_like(te_ch)
    for i in range(len(te_raw)):
        j = (i + 37) % len(te_raw)
        fg = te_raw[i]
        bg = te_raw[j]
        fg_rms = max(1e-4, float(np.sqrt(np.mean(fg * fg))))
        bg_rms = max(1e-4, float(np.sqrt(np.mean(bg * bg))))
        mixed = (fg + 0.316 * (fg_rms / bg_rms) * bg).astype(np.float32)
        te_xt_sp[i], te_xt_ch[i] = extract_frame_features_v2(mixed)

    te_rir_sp = np.empty_like(te_sp)
    te_rir_ch = np.empty_like(te_ch)
    for i in range(len(te_raw)):
        j = (i + 41) % len(te_raw)
        fg = _apply_synthetic_rir(te_raw[i], rng)
        bg = _highpass_first_order(te_raw[j], 250.0)
        fg_rms = max(1e-4, float(np.sqrt(np.mean(fg * fg))))
        bg_rms = max(1e-4, float(np.sqrt(np.mean(bg * bg))))
        mixed = (fg + 0.316 * (fg_rms / bg_rms) * bg + rng.normal(0.0, 0.005 * fg_rms, size=WIN)).astype(np.float32)
        te_rir_sp[i], te_rir_ch[i] = extract_frame_features_v2(mixed)

    # Training augmentation: 55% acoustic RIR + speaker-EQ crosstalk + tuning jitter + synthetic N frames
    n_aug = int(len(tr_raw) * 0.55)
    aug_sp = np.empty((n_aug, IN_CHANNELS, NUM_SPEC), dtype=np.float32)
    aug_ch = np.empty((n_aug, NUM_CHROMA), dtype=np.float32)
    aug_lb = np.empty(n_aug, dtype=np.int64)
    for k in range(n_aug):
        i = int(rng.integers(0, len(tr_raw)))
        j = int(rng.integers(0, len(tr_raw)))
        fg = _pitch_jitter(tr_raw[i], float(rng.uniform(-14.0, 14.0)))
        if rng.random() < 0.65:
            fg = _apply_synthetic_rir(fg, rng)
        bg = tr_raw[j]
        if rng.random() < 0.70:
            bg = _highpass_first_order(bg, float(rng.uniform(180.0, 320.0)))
        fg_rms = max(1e-4, float(np.sqrt(np.mean(fg * fg))))
        bg_rms = max(1e-4, float(np.sqrt(np.mean(bg * bg))))
        xtalk = float(rng.uniform(0.10, 0.36)) * (fg_rms / bg_rms)
        mixed = (fg + xtalk * bg + rng.normal(0.0, float(rng.uniform(0.002, 0.008)) * fg_rms, size=WIN)).astype(np.float32)
        aug_sp[k], aug_ch[k] = extract_frame_features_v2(mixed)
        aug_lb[k] = tr_lb[i]

    n_synth = max(450, len(tr_lb) // 10)
    ns_sp, ns_ch, ns_lb = build_synthetic_n_examples(n_synth, rng)
    val_ns_sp, val_ns_ch, val_ns_lb = build_synthetic_n_examples(120, rng)

    all_tr_sp = np.concatenate([tr_sp, aug_sp, ns_sp], axis=0)
    all_tr_ch = np.concatenate([tr_ch, aug_ch, ns_ch], axis=0)
    all_tr_lb = np.concatenate([tr_lb, aug_lb, ns_lb], axis=0)

    print(
        f"Dataset v2: train={len(all_tr_lb)} (orig={len(tr_lb)} + aug={n_aug} + synth_N={n_synth}), "
        f"val={len(va_lb)}, holdout={len(te_lb)}"
    )

    model = ChordVerifier2DCnn()
    opt = torch.optim.AdamW(model.parameters(), lr=2.0e-3, weight_decay=4e-4)
    epochs = 42
    scheduler = torch.optim.lr_scheduler.CosineAnnealingLR(opt, T_max=epochs)
    # Down-weight class 25 (EXT) slightly so triads stay crisp while EXT absorbs 7ths
    class_weights = torch.ones(NUM_CLASSES, dtype=torch.float32)
    class_weights[0] = 1.15
    class_weights[25] = 0.55
    criterion = nn.CrossEntropyLoss(weight=class_weights, label_smoothing=0.03)

    best_score = -1.0
    best_state = None
    bs = 128
    for ep in range(1, epochs + 1):
        model.train()
        perm = rng.permutation(len(all_tr_lb))
        for off in range(0, len(perm), bs):
            idx = perm[off : off + bs]
            xb_sp = torch.from_numpy(all_tr_sp[idx])
            xb_ch = torch.from_numpy(all_tr_ch[idx])
            yb = torch.from_numpy(all_tr_lb[idx])
            opt.zero_grad()
            loss = criterion(model(xb_sp, xb_ch), yb)
            loss.backward()
            opt.step()
        scheduler.step()

        vm = evaluate_arrays_v2(model, va_sp, va_ch, va_lb, va_comp)
        vx = evaluate_arrays_v2(model, va_xt_sp, va_xt_ch, va_lb, va_comp)
        # Composite selection: never tune purely on dry comp_top1!
        composite = 0.45 * vm["comp_top1"] + 0.35 * vx["comp_top1"] + 0.20 * vm["solo_top1"]
        if composite > best_score:
            best_score = composite
            best_state = {k: v.clone() for k, v in model.state_dict().items()}
        if ep in (1, 14, 28, epochs):
            print(
                f"Epoch {ep:2d}: composite={composite:.3f} "
                f"(val_comp={vm['comp_top1']:.3f}, val_xt_comp={vx['comp_top1']:.3f}, val_solo={vm['solo_top1']:.3f})"
            )

    assert best_state is not None
    model.load_state_dict(best_state)
    model.eval()

    # Post-hoc temperature scaling on validation set (including synthetic N)
    va_cal_sp = np.concatenate([va_sp, val_ns_sp], axis=0)
    va_cal_ch = np.concatenate([va_ch, val_ns_ch], axis=0)
    va_cal_lb = np.concatenate([va_lb, val_ns_lb], axis=0)
    with torch.no_grad():
        val_logits = model(torch.from_numpy(va_cal_sp), torch.from_numpy(va_cal_ch)).numpy()
    temp = fit_temperature(val_logits, va_cal_lb)

    val_metrics_raw = evaluate_arrays_v2(model, va_sp, va_ch, va_lb, va_comp, temperature=1.0)
    val_metrics_cal = evaluate_arrays_v2(model, va_sp, va_ch, va_lb, va_comp, temperature=temp)
    holdout_metrics = evaluate_arrays_v2(model, te_sp, te_ch, te_lb, te_comp, temperature=temp)
    xt_metrics = evaluate_arrays_v2(model, te_xt_sp, te_xt_ch, te_lb, te_comp, temperature=temp)
    rir_metrics = evaluate_arrays_v2(model, te_rir_sp, te_rir_ch, te_lb, te_comp, temperature=temp)

    # Synthetic N false-alarm check
    te_ns_sp, te_ns_ch, te_ns_lb = build_synthetic_n_examples(150, rng)
    with torch.no_grad():
        ns_logits = model(torch.from_numpy(te_ns_sp), torch.from_numpy(te_ns_ch)).numpy() / temp
    ns_pred = np.argmax(ns_logits, axis=1)
    n_recall_synth = round(float(np.mean(ns_pred == 0)), 4)

    export_gcnn2(model, temp, OUT_GCNN_PATH)
    model_size = OUT_GCNN_PATH.stat().st_size

    # Golden parity vectors (logits already scaled by 1/T just like GCNN2 binary export!)
    golden_samples = []
    comp_indices = [idx for idx, flag in enumerate(te_comp) if flag]
    pick_indices = comp_indices[:3] if len(comp_indices) >= 3 else list(range(min(3, len(te_lb))))
    inv_t = 1.0 / max(0.1, float(temp))
    with torch.no_grad():
        for idx in pick_indices:
            pcm_f = te_raw[idx]
            pcm16 = np.clip(np.round(pcm_f * 32768.0), -32767, 32767).astype(np.int16)
            norm_f = (pcm16.astype(np.float32) / 32768.0)
            sp_g, ch_g = extract_frame_features_v2(norm_f)
            lg = (model(torch.from_numpy(sp_g[None, :, :]), torch.from_numpy(ch_g[None, :]))[0].numpy() * inv_t)
            golden_samples.append({
                "index": int(idx),
                "true_class": int(te_lb[idx]),
                "true_label": CLASS_LABELS[int(te_lb[idx])],
                "pcm16": [int(x) for x in pcm16.tolist()],
                "logits": [round(float(x), 6) for x in lg.tolist()],
            })

    eval_doc = {
        "model_path": str(OUT_GCNN_PATH.relative_to(REPO_ROOT)),
        "model_bytes": int(model_size),
        "param_count": int(sum(p.numel() for p in model.parameters())),
        "format": "GCNN2",
        "num_classes": NUM_CLASSES,
        "in_channels": IN_CHANNELS,
        "temperature": temp,
        "split_version": "player_group_split_v1",
        "class_labels": CLASS_LABELS,
        "val_player_04_uncalibrated_ece": val_metrics_raw["ece"],
        "val_player_04": val_metrics_cal,
        "holdout_player_05": holdout_metrics,
        "holdout_player_05_crosstalk_minus10db": xt_metrics,
        "holdout_player_05_rir_speaker_eq_minus10db": rir_metrics,
        "synthetic_n_recall": n_recall_synth,
        "train_elapsed_sec": round(time.time() - t0, 2),
        "golden_samples": golden_samples,
    }
    OUT_EVAL_PATH.parent.mkdir(parents=True, exist_ok=True)
    OUT_EVAL_PATH.write_text(json.dumps(eval_doc, indent=2), encoding="utf-8")

    print(f"\nExported GCNN2 -> {OUT_GCNN_PATH} ({model_size} bytes, temp={temp})")
    print(f"Holdout player05: {holdout_metrics}")
    print(f"Holdout crosstalk -10dB: {xt_metrics}")
    print(f"Holdout RIR+SpeakerEQ -10dB: {rir_metrics}")
    print(f"Synthetic N recall: {n_recall_synth}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
