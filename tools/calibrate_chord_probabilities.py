#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Track A: Fit stratified monotone PAVA Isotonic probability calibration curves
for DaishuTuner's chord verifier confidence scores using GuitarSet (CC BY 4.0)
player_group_split_v1 (fit on val player_04, evaluate before/after ECE & Brier on holdout player_05).

Outputs:
  android-app/app/src/main/assets/models/chord_calibration_v1.json
  private/datasets/guitarset_ccby/models/chord_calibration_v1_report.json

Note: Uses pure NumPy (no scipy) to avoid macOS OpenMP runtime conflicts.
"""

from __future__ import annotations

import json
import math
import os
import struct
import time
import wave
from pathlib import Path
from typing import Dict, List, Tuple

os.environ.setdefault("KMP_DUPLICATE_LIB_OK", "TRUE")

import numpy as np

SR = 22050
WIN = 2048
HALF_WIN = 1024
N_FFT = 4096
MIDI_MIN = 40
NUM_SPEC = 36
NUM_CHROMA = 12
NUM_CLASSES_V2 = 26

REPO_ROOT = Path(__file__).resolve().parents[1]
DATASET_DIR = REPO_ROOT / "private" / "datasets" / "guitarset_ccby"
SPLIT_PATH = DATASET_DIR / "splits" / "player_group_split_v1.json"
GCNN2_PATH = REPO_ROOT / "android-app" / "app" / "src" / "main" / "assets" / "models" / "chord_verifier_v2.gcnn"
OUT_ASSET_PATH = REPO_ROOT / "android-app" / "app" / "src" / "main" / "assets" / "models" / "chord_calibration_v1.json"
OUT_REPORT_PATH = DATASET_DIR / "models" / "chord_calibration_v1_report.json"

NOTE_NAMES = ["C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"]
PC_MAP = {
    "C": 0, "B#": 0, "C#": 1, "DB": 1, "D": 2, "D#": 3, "EB": 3,
    "E": 4, "FB": 4, "F": 5, "E#": 5, "F#": 6, "GB": 6, "G": 7,
    "G#": 8, "AB": 8, "A": 9, "A#": 10, "BB": 10, "B": 11, "CB": 11,
}

_HANN_FULL = (0.5 * (1.0 - np.cos(2.0 * np.pi * np.arange(WIN) / (WIN - 1)))).astype(np.float32)
_HANN_HALF = (0.5 * (1.0 - np.cos(2.0 * np.pi * np.arange(HALF_WIN) / (HALF_WIN - 1)))).astype(np.float32)
_DF = SR / float(N_FFT)
_MIDI_BINS = np.array(
    [(440.0 * (2.0 ** ((m - 69.0) / 12.0))) / _DF for m in range(MIDI_MIN, MIDI_MIN + NUM_SPEC)],
    dtype=np.float64,
)

# Canonical 24 triad pitch-class templates (normalized)
_TRIAD_TEMPLATES: Dict[int, np.ndarray] = {}
for _pc in range(12):
    maj = np.zeros(12, dtype=np.float64)
    maj[_pc] = 1.0
    maj[(_pc + 4) % 12] = 0.90
    maj[(_pc + 7) % 12] = 0.95
    maj /= np.linalg.norm(maj)
    _TRIAD_TEMPLATES[1 + _pc] = maj

    mn = np.zeros(12, dtype=np.float64)
    mn[_pc] = 1.0
    mn[(_pc + 3) % 12] = 0.90
    mn[(_pc + 7) % 12] = 0.95
    mn /= np.linalg.norm(mn)
    _TRIAD_TEMPLATES[13 + _pc] = mn


def jams_chord_to_class_v2(val: str) -> int | None:
    if not val:
        return None
    v = val.strip()
    if v in ("N", "X", ""):
        return 0
    if ":" in v:
        root_str, qual = v.split(":", 1)
    else:
        root_str, qual = v, "maj"
    pc = PC_MAP.get(root_str.split("/")[0].strip().upper())
    if pc is None:
        return None
    ql = qual.split("/")[0].strip().lower()
    if any(tok in ql for tok in ("7", "9", "11", "13", "sus", "dim", "hdim", "aug", "add")):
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
        new_len = max(1, int(round(len(arr) * (SR / float(sr_in)))))
        xp = np.linspace(0.0, len(arr) - 1, num=len(arr), dtype=np.float64)
        x = np.linspace(0.0, len(arr) - 1, num=new_len, dtype=np.float64)
        arr = np.interp(x, xp, arr).astype(np.float32)
    return arr


def load_gcnn2_weights(path: Path) -> Dict[str, np.ndarray]:
    raw = path.read_bytes()
    off = 0
    magic, ver, n_cls, n_spec, n_ch, in_c = struct.unpack_from("<4sIIIII", raw, off)
    off += 24
    assert magic == b"GCNN" and ver == 2 and n_cls == NUM_CLASSES_V2 and in_c == 2
    tensors = []
    for _ in range(10):
        (length,) = struct.unpack_from("<I", raw, off)
        off += 4
        arr = np.frombuffer(raw, dtype="<f4", count=length, offset=off).copy()
        off += length * 4
        tensors.append(arr)
    c1o, c2o, c3o, f1o = tensors[1].size, tensors[3].size, tensors[5].size, tensors[7].size
    return {
        "c1w": tensors[0].reshape(c1o, in_c, 5),
        "c1b": tensors[1],
        "c2w": tensors[2].reshape(c2o, c1o, 5),
        "c2b": tensors[3],
        "c3w": tensors[4].reshape(c3o, c2o, 3),
        "c3b": tensors[5],
        "f1w": tensors[6].reshape(f1o, c3o * 9 + NUM_CHROMA),
        "f1b": tensors[7],
        "f2w": tensors[8].reshape(n_cls, f1o),
        "f2b": tensors[9],
    }


def _conv1d_relu(x: np.ndarray, w: np.ndarray, b: np.ndarray, stride: int, pad: int) -> np.ndarray:
    in_c, in_l = x.shape
    out_c, _, k = w.shape
    x_pad = np.pad(x, ((0, 0), (pad, pad)), mode="constant")
    out_l = (in_l + 2 * pad - k) // stride + 1
    out = np.empty((out_c, out_l), dtype=np.float32)
    for o in range(out_l):
        s = o * stride
        patch = x_pad[:, s : s + k]  # [in_c, k]
        out[:, o] = np.maximum(0.0, np.tensordot(w, patch, axes=([1, 2], [0, 1])) + b)
    return out


def gcnn2_probs(w: Dict[str, np.ndarray], spec2ch: np.ndarray, chroma: np.ndarray) -> np.ndarray:
    h1 = _conv1d_relu(spec2ch, w["c1w"], w["c1b"], stride=1, pad=2)
    h2 = _conv1d_relu(h1, w["c2w"], w["c2b"], stride=2, pad=2)
    h3 = _conv1d_relu(h2, w["c3w"], w["c3b"], stride=2, pad=1)
    cat = np.concatenate([h3.reshape(-1), chroma], axis=0)
    fc1 = np.maximum(0.0, w["f1w"] @ cat + w["f1b"])
    logits = w["f2w"] @ fc1 + w["f2b"]
    logits = logits - np.max(logits)
    ex = np.exp(logits)
    return ex / np.sum(ex)


def _interp_midi_energies(mag: np.ndarray) -> np.ndarray:
    raw = np.empty(NUM_SPEC, dtype=np.float64)
    max_k = len(mag) - 1
    for i, bf in enumerate(_MIDI_BINS):
        k0 = int(math.floor(bf))
        k1 = min(max_k, k0 + 1)
        frac = bf - k0
        val = mag[k0] * (1.0 - frac) + mag[k1] * frac
        kl = max(1, int(round(bf - 0.5)))
        kr = min(max_k, int(round(bf + 0.5)))
        raw[i] = 0.70 * val + 0.15 * mag[kl] + 0.15 * mag[kr]
    return raw


def extract_features(seg: np.ndarray) -> Tuple[np.ndarray, np.ndarray, float]:
    rms = float(np.sqrt(np.mean(seg * seg)))
    buf_full = np.zeros(N_FFT, dtype=np.float32)
    buf_full[:WIN] = seg * _HANN_FULL
    raw_lin = _interp_midi_energies(np.abs(np.fft.rfft(buf_full)))
    spec_full = np.log1p(raw_lin * 50.0)
    mean0 = float(np.mean(spec_full))
    std0 = max(1e-4, float(np.std(spec_full)))
    ch0 = ((spec_full - mean0) / std0).astype(np.float32)

    buf_l = np.zeros(N_FFT, dtype=np.float32)
    buf_r = np.zeros(N_FFT, dtype=np.float32)
    buf_l[:HALF_WIN] = seg[:HALF_WIN] * _HANN_HALF
    buf_r[:HALF_WIN] = seg[HALF_WIN:WIN] * _HANN_HALF
    flux = np.log1p(_interp_midi_energies(np.abs(np.fft.rfft(buf_r))) * 50.0) - np.log1p(_interp_midi_energies(np.abs(np.fft.rfft(buf_l))) * 50.0)
    ch1 = np.clip(flux / max(0.35, std0), -3.0, 3.0).astype(np.float32)

    chroma = np.zeros(NUM_CHROMA, dtype=np.float32)
    for i in range(NUM_SPEC):
        m = MIDI_MIN + i
        chroma[m % 12] += float(raw_lin[i]) * (1.25 if m < 52 else 1.0)
    norm = max(1e-6, float(np.linalg.norm(chroma)))
    chroma /= norm
    return np.stack([ch0, ch1], axis=0), chroma, rms


def dsp_score_frame(chroma: np.ndarray, rms: float) -> Tuple[int, float]:
    best_cls = -1
    best_s = -1.0
    second_s = -1.0
    ch = chroma.astype(np.float64)
    for cid, tpl in _TRIAD_TEMPLATES.items():
        s = float(np.dot(ch, tpl))
        if s > best_s:
            second_s = best_s
            best_s = s
            best_cls = cid
        elif s > second_s:
            second_s = s
    margin = max(0.0, best_s - max(0.0, second_s))
    conf = min(1.0, max(0.0, 0.72 * best_s + 0.28 * min(1.0, margin * 3.0)))
    if rms < 0.020:
        conf *= 0.85
    return best_cls, conf


def apply_gcnn2_check(base_conf: float, best_cls: int, probs: np.ndarray) -> float:
    if best_cls <= 0 or best_cls >= 25:
        return base_conf
    if probs[best_cls] >= 0.24:
        return min(0.99, base_conf + 0.06)
    top_cls = int(np.argmax(probs))
    top_prob = float(probs[top_cls])
    if probs[0] >= 0.55 or probs[25] >= 0.65 or (probs[best_cls] < 0.04 and top_prob >= 0.68 and top_cls != best_cls):
        return base_conf * 0.90
    return base_conf


def _apply_rir_and_hp_crosstalk(fg: np.ndarray, bg: np.ndarray, rng: np.random.Generator) -> np.ndarray:
    y = fg.copy()
    d = int(rng.integers(55, 180))
    y[d:] += float(rng.uniform(0.14, 0.28)) * fg[:-d]
    bg_hp = np.empty_like(bg)
    bg_hp[0] = bg[0]
    bg_hp[1:] = bg[1:] - 0.93 * bg[:-1]
    fg_rms = max(1e-4, float(np.sqrt(np.mean(y * y))))
    bg_rms = max(1e-4, float(np.sqrt(np.mean(bg_hp * bg_hp))))
    return (y + 0.316 * (fg_rms / bg_rms) * bg_hp + rng.normal(0.0, 0.004 * fg_rms, size=WIN)).astype(np.float32)


def collect_raw_scores(entries: List[Dict], weights: Dict[str, np.ndarray], rng: np.random.Generator, frames_per_track: int = 24):
    raw_frames: List[Tuple[np.ndarray, int, bool]] = []
    for ent in entries:
        is_comp = "_comp" in ent["track_id"]
        jams = json.loads((DATASET_DIR / ent["jams"]).read_text(encoding="utf-8"))
        intervals = []
        for ann in jams.get("annotations", []):
            if ann.get("namespace") == "chord" and ann.get("data"):
                for item in ann["data"]:
                    c = jams_chord_to_class_v2(str(item.get("value", "")))
                    if c is not None:
                        t0 = float(item["time"])
                        intervals.append((t0, t0 + float(item["duration"]), c))
                if intervals:
                    break
        if not intervals:
            continue
        pcm = read_wav_mono_22k(DATASET_DIR / ent["mic_wav"])
        if len(pcm) < WIN + 100:
            continue
        starts = np.linspace(0, len(pcm) - WIN - 1, frames_per_track, dtype=int)
        for s in starts:
            seg = pcm[s : s + WIN]
            rms = float(np.sqrt(np.mean(seg * seg)))
            if rms < 0.015:
                continue
            tc = (s + WIN * 0.5) / float(SR)
            cid = None
            for t0, t1, cl in intervals:
                if t0 <= tc <= t1:
                    cid = cl
                    break
            if cid is None or cid == 0:
                continue
            raw_frames.append((seg.copy(), cid, is_comp))

    out_cnn = []  # (conf, y_correct, stratum)
    out_dsp = []  # (conf, y_correct, stratum)
    n_tot = len(raw_frames)
    for i, (seg, cid, is_comp) in enumerate(raw_frames):
        # Clean slice + stressed RIR/SpeakerEQ/-10dB crosstalk slice
        bg = raw_frames[(i + 31) % n_tot][0]
        variants = [("clean", seg), ("rir_xt_minus10db", _apply_rir_and_hp_crosstalk(seg, bg, rng))]
        for cond, frame in variants:
            sp, ch, rms = extract_features(frame)
            best_dsp, dsp_conf = dsp_score_frame(ch, rms)
            is_correct = 1.0 if best_dsp == cid else 0.0
            stratum = f"{'comp' if is_comp else 'solo'}_{cond}"
            out_dsp.append((dsp_conf, is_correct, stratum))
            if 1 <= cid <= 24:
                probs = gcnn2_probs(weights, sp, ch)
                fused_conf = apply_gcnn2_check(dsp_conf, best_dsp, probs)
                out_cnn.append((fused_conf, is_correct, stratum))
    return out_cnn, out_dsp


def fit_pava_isotonic(xs: np.ndarray, ys: np.ndarray, n_knots: int = 20) -> Tuple[List[float], List[float]]:
    """Pool-Adjacent-Violators monotone non-decreasing regression -> compact piecewise-linear knots."""
    order = np.argsort(xs)
    x_s = xs[order]
    y_s = ys[order]
    # Build blocks: [sum_y, count, x_min, x_max]
    blocks: List[List[float]] = []
    for xv, yv in zip(x_s, y_s):
        blocks.append([float(yv), 1.0, float(xv), float(xv)])
        while len(blocks) >= 2:
            b1, b2 = blocks[-2], blocks[-1]
            if (b1[0] / b1[1]) > (b2[0] / b2[1]):
                merged = [b1[0] + b2[0], b1[1] + b2[1], b1[2], b2[3]]
                blocks.pop()
                blocks[-1] = merged
            else:
                break
    # Evaluate PAVA step curve at uniform grid knots to keep JSON tiny & smooth
    bx = np.array([(b[2] + b[3]) * 0.5 for b in blocks], dtype=np.float64)
    by = np.array([b[0] / b[1] for b in blocks], dtype=np.float64)
    grid_x = np.linspace(0.0, 1.0, n_knots)
    grid_y = np.interp(grid_x, bx, by, left=max(0.0, float(by[0]) * 0.5), right=min(1.0, float(by[-1])))
    # Guarantee strict non-decreasing monotonicity
    for i in range(1, len(grid_y)):
        if grid_y[i] < grid_y[i - 1]:
            grid_y[i] = grid_y[i - 1]
    return [round(float(x), 4) for x in grid_x], [round(float(y), 4) for y in np.clip(grid_y, 0.0, 1.0)]


def apply_curve(xs: np.ndarray, kx: List[float], ky: List[float]) -> np.ndarray:
    return np.interp(xs, np.array(kx), np.array(ky))


def ece_and_brier(probs: np.ndarray, y: np.ndarray, n_bins: int = 10) -> Dict[str, float]:
    ece = 0.0
    for b in range(n_bins):
        lo, hi = b / n_bins, (b + 1) / n_bins
        mask = (probs >= lo) & (probs < hi if b < n_bins - 1 else probs <= hi)
        if np.any(mask):
            ece += (float(np.sum(mask)) / len(y)) * abs(float(np.mean(y[mask])) - float(np.mean(probs[mask])))
    brier = float(np.mean((probs - y) ** 2))
    return {"ece": round(ece, 4), "brier": round(brier, 4), "n": int(len(y)), "mean_pred": round(float(np.mean(probs)), 4), "mean_acc": round(float(np.mean(y)), 4)}


def main() -> int:
    t0 = time.time()
    rng = np.random.default_rng(20261222)
    split = json.loads(SPLIT_PATH.read_text(encoding="utf-8"))
    weights = load_gcnn2_weights(GCNN2_PATH)

    print("Collecting GuitarSet val (player_04) & holdout (player_05) stratified scores...")
    val_cnn, val_dsp = collect_raw_scores(split["val"], weights, rng, frames_per_track=24)
    te_cnn, te_dsp = collect_raw_scores(split["holdout_test"], weights, rng, frames_per_track=24)

    vc_x = np.array([r[0] for r in val_cnn], dtype=np.float64)
    vc_y = np.array([r[1] for r in val_cnn], dtype=np.float64)
    vd_x = np.array([r[0] for r in val_dsp], dtype=np.float64)
    vd_y = np.array([r[1] for r in val_dsp], dtype=np.float64)

    tc_x = np.array([r[0] for r in te_cnn], dtype=np.float64)
    tc_y = np.array([r[1] for r in te_cnn], dtype=np.float64)
    tc_s = [r[2] for r in te_cnn]
    td_x = np.array([r[0] for r in te_dsp], dtype=np.float64)
    td_y = np.array([r[1] for r in te_dsp], dtype=np.float64)

    cnn_kx, cnn_ky = fit_pava_isotonic(vc_x, vc_y, n_knots=21)
    dsp_kx, dsp_ky = fit_pava_isotonic(vd_x, vd_y, n_knots=21)

    tc_cal = apply_curve(tc_x, cnn_kx, cnn_ky)
    td_cal = apply_curve(td_x, dsp_kx, dsp_ky)

    by_stratum = {}
    for st in sorted(set(tc_s)):
        mask = np.array([s == st for s in tc_s], dtype=bool)
        by_stratum[st] = {
            "raw": ece_and_brier(tc_x[mask], tc_y[mask]),
            "calibrated": ece_and_brier(tc_cal[mask], tc_y[mask]),
        }

    asset_doc = {
        "schema_version": 1,
        "calibrator_id": "guitarset_pava_v1_offline_baseline",
        "data_source": "OFFLINE_GUITARSET_PLAYER_04_STRATIFIED",
        "requires_field_recalibration": True,
        "fit_player": "player_04",
        "eval_player": "player_05",
        "triad_with_cnn": {"x_knots": cnn_kx, "y_knots": cnn_ky},
        "dsp_only_extended": {"x_knots": dsp_kx, "y_knots": dsp_ky},
    }
    OUT_ASSET_PATH.parent.mkdir(parents=True, exist_ok=True)
    OUT_ASSET_PATH.write_text(json.dumps(asset_doc, indent=2), encoding="utf-8")

    report_doc = {
        **asset_doc,
        "elapsed_sec": round(time.time() - t0, 2),
        "holdout_triad_with_cnn_raw": ece_and_brier(tc_x, tc_y),
        "holdout_triad_with_cnn_calibrated": ece_and_brier(tc_cal, tc_y),
        "holdout_dsp_only_raw": ece_and_brier(td_x, td_y),
        "holdout_dsp_only_calibrated": ece_and_brier(td_cal, td_y),
        "holdout_by_stratum": by_stratum,
    }
    OUT_REPORT_PATH.parent.mkdir(parents=True, exist_ok=True)
    OUT_REPORT_PATH.write_text(json.dumps(report_doc, indent=2), encoding="utf-8")

    print("Saved:", OUT_ASSET_PATH)
    print("Holdout triad+CNN RAW:", report_doc["holdout_triad_with_cnn_raw"])
    print("Holdout triad+CNN CAL:", report_doc["holdout_triad_with_cnn_calibrated"])
    print("Holdout DSP-only RAW :", report_doc["holdout_dsp_only_raw"])
    print("Holdout DSP-only CAL :", report_doc["holdout_dsp_only_calibrated"])
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
