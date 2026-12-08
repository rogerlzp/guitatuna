#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Phase C1: Train a lightweight 1D-CNN chord verifier on GuitarSet (CC BY 4.0)
strictly respecting player_group_split_v1 (players 00-03 train, 04 val, 05 frozen holdout_test).

Exports zero-dependency GCNN1 binary weights to:
  android-app/app/src/main/assets/models/chord_verifier_v1.gcnn
and evaluation + golden parity vectors to:
  private/datasets/guitarset_ccby/models/chord_verifier_v1_eval.json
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

import numpy as np
import torch
import torch.nn as nn
from scipy.signal import resample_poly

SR = 22050
WIN = 2048
MIDI_MIN = 40
NUM_SPEC = 36  # MIDI 40..75
NUM_CHROMA = 12
NUM_CLASSES = 25

NOTE_NAMES = ["C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"]
CLASS_LABELS = (
    ["N"]
    + [f"{n}" for n in NOTE_NAMES]
    + [f"{n}m" for n in NOTE_NAMES]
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
OUT_EVAL_PATH = DATASET_DIR / "models" / "chord_verifier_v1_eval.json"
OUT_GCNN_PATH = REPO_ROOT / "android-app" / "app" / "src" / "main" / "assets" / "models" / "chord_verifier_v1.gcnn"

# Precompute FFT bin mapping for MIDI 40..75 @ SR=22050, WIN=2048
_HANN = (0.5 * (1.0 - np.cos(2.0 * np.pi * np.arange(WIN) / (WIN - 1)))).astype(np.float32)
_DF = SR / float(WIN)
_BAND_RANGES: List[Tuple[int, int]] = []
for _m in range(MIDI_MIN, MIDI_MIN + NUM_SPEC):
    _fc = 440.0 * (2.0 ** ((_m - 69.0) / 12.0))
    _flo = _fc * (2.0 ** (-0.5 / 12.0))
    _fhi = _fc * (2.0 ** (0.5 / 12.0))
    _k0 = max(1, int(math.ceil(_flo / _DF)))
    _k1 = min(WIN // 2, int(math.floor(_fhi / _DF)))
    if _k1 < _k0:
        _nearest = max(1, min(WIN // 2, int(round(_fc / _DF))))
        _BAND_RANGES.append((_nearest, _nearest))
    else:
        _BAND_RANGES.append((_k0, _k1))


def jams_chord_to_class(val: str) -> Optional[int]:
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
    ql = qual.lower()
    is_minor = ql.startswith("min") or ql.startswith("m(") or ql == "m" or "hdim" in ql or ql.startswith("dim")
    return (13 + pc) if is_minor else (1 + pc)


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
        g = math.gcd(sr_in, SR)
        arr = resample_poly(arr, SR // g, sr_in // g).astype(np.float32)
    return arr


def extract_frame_features(frame2048: np.ndarray) -> Tuple[np.ndarray, np.ndarray]:
    """Extract 36-bin z-scored log-semitone energies + 12-bin L2-normalized chroma."""
    windowed = frame2048.astype(np.float32) * _HANN
    mag = np.abs(np.fft.rfft(windowed))
    spec = np.empty(NUM_SPEC, dtype=np.float32)
    raw_lin = np.empty(NUM_SPEC, dtype=np.float32)
    for i, (k0, k1) in enumerate(_BAND_RANGES):
        e = float(np.mean(mag[k0 : k1 + 1]))
        raw_lin[i] = e
        spec[i] = math.log1p(e * 50.0)

    mean = float(np.mean(spec))
    std = max(1e-4, float(np.std(spec)))
    spec_z = (spec - mean) / std

    chroma = np.zeros(NUM_CHROMA, dtype=np.float32)
    for i in range(NUM_SPEC):
        midi = MIDI_MIN + i
        weight = 1.25 if midi < 52 else 1.0
        chroma[midi % 12] += raw_lin[i] * weight
    norm = max(1e-6, float(np.linalg.norm(chroma)))
    chroma /= norm
    return spec_z.astype(np.float32), chroma.astype(np.float32)


def load_chord_intervals(jams_path: Path) -> List[Tuple[float, float, int]]:
    data = json.loads(jams_path.read_text(encoding="utf-8"))
    for ann in data.get("annotations", []):
        if ann.get("namespace") == "chord" and ann.get("data"):
            out = []
            for item in ann["data"]:
                cls = jams_chord_to_class(str(item.get("value", "")))
                if cls is not None:
                    t0 = float(item["time"])
                    t1 = t0 + float(item["duration"])
                    out.append((t0, t1, cls))
            if out:
                return out
    return []


def collect_split_examples(
    entries: List[Dict],
    frames_per_track: int = 48,
    return_frames: bool = False,
    comp_only: bool = False,
    min_rms: float = 0.016,
) -> Tuple[np.ndarray, np.ndarray, np.ndarray, List[bool], Optional[np.ndarray]]:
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
        intervals = load_chord_intervals(jams_p)
        if not intervals:
            continue
        pcm = read_wav_mono_22k(wav_p)
        if len(pcm) < WIN + 100:
            continue
        starts = np.linspace(0, len(pcm) - WIN - 1, frames_per_track, dtype=int)
        for s in starts:
            seg = pcm[s : s + WIN]
            rms = float(np.sqrt(np.mean(seg * seg)))
            if rms < min_rms:
                continue
            t_center = (s + WIN * 0.5) / float(SR)
            cls_id = None
            for t0, t1, cid in intervals:
                if t0 <= t_center <= t1:
                    cls_id = cid
                    break
            if cls_id is None or cls_id == 0:
                continue
            sp, ch = extract_frame_features(seg)
            specs.append(sp)
            chromas.append(ch)
            labels.append(cls_id)
            is_comp_flags.append(is_comp)
            if return_frames:
                raw_frames.append(seg.copy())

    arr_sp = np.stack(specs, axis=0)
    arr_ch = np.stack(chromas, axis=0)
    arr_lb = np.array(labels, dtype=np.int64)
    arr_raw = np.stack(raw_frames, axis=0) if return_frames else None
    return arr_sp, arr_ch, arr_lb, is_comp_flags, arr_raw


class ChordVerifier1DCnn(nn.Module):
    def __init__(self) -> None:
        super().__init__()
        self.conv1 = nn.Conv1d(1, 24, kernel_size=5, stride=1, padding=2)
        self.conv2 = nn.Conv1d(24, 32, kernel_size=5, stride=2, padding=2)
        self.conv3 = nn.Conv1d(32, 32, kernel_size=3, stride=2, padding=1)
        self.relu = nn.ReLU()
        self.drop = nn.Dropout(0.15)
        self.fc1 = nn.Linear(32 * 9 + NUM_CHROMA, 64)
        self.fc2 = nn.Linear(64, NUM_CLASSES)

    def forward(self, spec: torch.Tensor, chroma: torch.Tensor) -> torch.Tensor:
        x = self.relu(self.conv1(spec.unsqueeze(1)))
        x = self.relu(self.conv2(x))
        x = self.relu(self.conv3(x))
        x = torch.flatten(x, 1)
        x = torch.cat([x, chroma], dim=1)
        x = self.drop(self.relu(self.fc1(x)))
        return self.fc2(x)


def export_gcnn1(model: ChordVerifier1DCnn, out_path: Path) -> None:
    """Export minimal zero-dependency binary format GCNN1."""
    out_path.parent.mkdir(parents=True, exist_ok=True)
    state = model.state_dict()
    layers = [
        ("conv1.weight", state["conv1.weight"].detach().cpu().numpy().astype("<f4")),
        ("conv1.bias", state["conv1.bias"].detach().cpu().numpy().astype("<f4")),
        ("conv2.weight", state["conv2.weight"].detach().cpu().numpy().astype("<f4")),
        ("conv2.bias", state["conv2.bias"].detach().cpu().numpy().astype("<f4")),
        ("conv3.weight", state["conv3.weight"].detach().cpu().numpy().astype("<f4")),
        ("conv3.bias", state["conv3.bias"].detach().cpu().numpy().astype("<f4")),
        ("fc1.weight", state["fc1.weight"].detach().cpu().numpy().astype("<f4")),
        ("fc1.bias", state["fc1.bias"].detach().cpu().numpy().astype("<f4")),
        ("fc2.weight", state["fc2.weight"].detach().cpu().numpy().astype("<f4")),
        ("fc2.bias", state["fc2.bias"].detach().cpu().numpy().astype("<f4")),
    ]
    buf = bytearray()
    buf += b"GCNN"
    buf += struct.pack("<IIII", 1, NUM_CLASSES, NUM_SPEC, NUM_CHROMA)
    for _, arr in layers:
        buf += struct.pack("<I", arr.size)
        buf += arr.tobytes(order="C")
    out_path.write_bytes(bytes(buf))


def evaluate_arrays(
    model: ChordVerifier1DCnn,
    specs: np.ndarray,
    chromas: np.ndarray,
    labels: np.ndarray,
    is_comp: List[bool],
) -> Dict[str, float]:
    model.eval()
    with torch.no_grad():
        logits = model(torch.from_numpy(specs), torch.from_numpy(chromas)).numpy()
    top1 = np.argmax(logits, axis=1) == labels
    top3_idx = np.argsort(logits, axis=1)[:, -3:]
    top3 = np.array([labels[i] in top3_idx[i] for i in range(len(labels))], dtype=bool)
    comp_mask = np.array(is_comp, dtype=bool)
    solo_mask = ~comp_mask
    return {
        "n_samples": int(len(labels)),
        "all_top1": round(float(np.mean(top1)), 4),
        "all_top3": round(float(np.mean(top3)), 4),
        "comp_top1": round(float(np.mean(top1[comp_mask])), 4) if np.any(comp_mask) else 0.0,
        "comp_top3": round(float(np.mean(top3[comp_mask])), 4) if np.any(comp_mask) else 0.0,
        "solo_top1": round(float(np.mean(top1[solo_mask])), 4) if np.any(solo_mask) else 0.0,
    }


def main() -> int:
    t_start = time.time()
    torch.manual_seed(20261208)
    rng = np.random.default_rng(20261208)

    split = json.loads(SPLIT_PATH.read_text(encoding="utf-8"))
    print(f"Loading GuitarSet player_group_split_v1 (train={len(split['train'])}, val={len(split['val'])}, test={len(split['holdout_test'])})...")

    tr_sp, tr_ch, tr_lb, tr_comp, tr_raw = collect_split_examples(
        split["train"], frames_per_track=60, return_frames=True, comp_only=True, min_rms=0.018
    )
    va_sp, va_ch, va_lb, va_comp, _ = collect_split_examples(
        split["val"], frames_per_track=30, return_frames=False, comp_only=False, min_rms=0.015
    )
    te_sp, te_ch, te_lb, te_comp, te_raw = collect_split_examples(
        split["holdout_test"], frames_per_track=30, return_frames=True, comp_only=False, min_rms=0.015
    )

    # Synthesize backing-track crosstalk + light noise augmented training samples (~40% extra frames)
    assert tr_raw is not None
    n_aug = (len(tr_raw) * 2) // 5
    aug_sp = np.empty((n_aug, NUM_SPEC), dtype=np.float32)
    aug_ch = np.empty((n_aug, NUM_CHROMA), dtype=np.float32)
    aug_lb = np.empty(n_aug, dtype=np.int64)
    for k in range(n_aug):
        i = int(rng.integers(0, len(tr_raw)))
        j = int(rng.integers(0, len(tr_raw)))
        fg = tr_raw[i]
        bg = tr_raw[j]
        fg_rms = max(1e-4, float(np.sqrt(np.mean(fg * fg))))
        bg_rms = max(1e-4, float(np.sqrt(np.mean(bg * bg))))
        xtalk_scale = float(rng.uniform(0.10, 0.25)) * (fg_rms / bg_rms)
        mixed = (fg + xtalk_scale * bg + rng.normal(0.0, 0.003 * fg_rms, size=WIN)).astype(np.float32)
        sp, ch = extract_frame_features(mixed)
        aug_sp[k] = sp
        aug_ch[k] = ch
        aug_lb[k] = tr_lb[i]

    all_tr_sp = np.concatenate([tr_sp, aug_sp], axis=0)
    all_tr_ch = np.concatenate([tr_ch, aug_ch], axis=0)
    all_tr_lb = np.concatenate([tr_lb, aug_lb], axis=0)
    print(f"Dataset examples: train={len(all_tr_lb)} (comp orig={len(tr_lb)} + xtalk_aug={n_aug}), val={len(va_lb)}, holdout_test={len(te_lb)}")

    model = ChordVerifier1DCnn()
    opt = torch.optim.AdamW(model.parameters(), lr=2.2e-3, weight_decay=3e-4)
    scheduler = torch.optim.lr_scheduler.CosineAnnealingLR(opt, T_max=36)
    criterion = nn.CrossEntropyLoss(label_smoothing=0.04)

    best_val = -1.0
    best_state = None
    bs = 128
    for ep in range(1, 37):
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
        val_m = evaluate_arrays(model, va_sp, va_ch, va_lb, va_comp)
        score_sel = val_m["comp_top1"]
        if score_sel > best_val:
            best_val = score_sel
            best_state = {k: v.clone() for k, v in model.state_dict().items()}
        if ep in (1, 12, 24, 36):
            print(f"Epoch {ep:2d}: val comp_top1={val_m['comp_top1']:.3f} comp_top3={val_m['comp_top3']:.3f} all_top1={val_m['all_top1']:.3f}")

    assert best_state is not None
    model.load_state_dict(best_state)
    model.eval()

    val_metrics = evaluate_arrays(model, va_sp, va_ch, va_lb, va_comp)
    holdout_metrics = evaluate_arrays(model, te_sp, te_ch, te_lb, te_comp)

    # Crosstalk stress evaluation on holdout_test (player 05 + unrelated track @ -10 dB)
    assert te_raw is not None
    xt_sp = np.empty_like(te_sp)
    xt_ch = np.empty_like(te_ch)
    for i in range(len(te_raw)):
        j = (i + 37) % len(te_raw)
        fg = te_raw[i]
        bg = te_raw[j]
        fg_rms = max(1e-4, float(np.sqrt(np.mean(fg * fg))))
        bg_rms = max(1e-4, float(np.sqrt(np.mean(bg * bg))))
        mixed = (fg + 0.316 * (fg_rms / bg_rms) * bg).astype(np.float32)  # -10 dB crosstalk
        xt_sp[i], xt_ch[i] = extract_frame_features(mixed)
    xt_metrics = evaluate_arrays(model, xt_sp, xt_ch, te_lb, te_comp)

    export_gcnn1(model, OUT_GCNN_PATH)
    model_size = OUT_GCNN_PATH.stat().st_size

    # Emit 3 golden parity samples from holdout_test raw PCM + expected logits for Java JVM test
    golden_samples = []
    comp_indices = [idx for idx, flag in enumerate(te_comp) if flag]
    pick_indices = comp_indices[:3] if len(comp_indices) >= 3 else list(range(min(3, len(te_lb))))
    with torch.no_grad():
        for idx in pick_indices:
            pcm_i16 = np.clip(np.round(te_raw[idx] * 32767.0), -32767, 32767).astype(int).tolist()
            sp_t = torch.from_numpy(te_sp[idx : idx + 1])
            ch_t = torch.from_numpy(te_ch[idx : idx + 1])
            logits = model(sp_t, ch_t).squeeze(0).numpy().tolist()
            probs = torch.softmax(model(sp_t, ch_t), dim=1).squeeze(0).numpy().tolist()
            golden_samples.append({
                "true_label": CLASS_LABELS[int(te_lb[idx])],
                "pcm16": pcm_i16,
                "spec36": [round(float(x), 6) for x in te_sp[idx]],
                "chroma12": [round(float(x), 6) for x in te_ch[idx]],
                "logits": [round(float(x), 6) for x in logits],
                "top_prob": round(float(max(probs)), 6),
            })

    eval_report = {
        "model_path": str(OUT_GCNN_PATH.relative_to(REPO_ROOT)),
        "model_bytes": int(model_size),
        "param_count": int(sum(p.numel() for p in model.parameters())),
        "split_version": split["split_version"],
        "holdout_manifest_sha256": split["holdout_manifest_sha256"],
        "class_labels": CLASS_LABELS,
        "val_player_04": val_metrics,
        "holdout_player_05": holdout_metrics,
        "holdout_player_05_crosstalk_minus10db": xt_metrics,
        "golden_samples": golden_samples,
        "elapsed_sec": round(time.time() - t_start, 2),
    }
    OUT_EVAL_PATH.parent.mkdir(parents=True, exist_ok=True)
    OUT_EVAL_PATH.write_text(json.dumps(eval_report, indent=2), encoding="utf-8")
    print(json.dumps({
        "model_bytes": model_size,
        "param_count": eval_report["param_count"],
        "val_player_04": val_metrics,
        "holdout_player_05": holdout_metrics,
        "holdout_player_05_crosstalk_minus10db": xt_metrics,
    }, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
