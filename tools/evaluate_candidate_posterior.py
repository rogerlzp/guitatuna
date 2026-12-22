#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
DaishuTuner 4.3 Track 2: Offline GuitarSet evaluation of Candidate-Restricted
Conditional Posterior Fusion (DSP + Masked GCNN2 Softmax over song allowedChords U {N, EXT}).

Reuses the exact player_group_split_v1 split (fit PAVA on val player_04,
evaluate on unseen holdout player_05) and updates chord_calibration_v1.json
backward-compatibly with a `candidate_restricted_fusion` block.
"""

from __future__ import annotations

import json
import math
import os
import sys
import time
from pathlib import Path
from typing import Dict, List, Set, Tuple

os.environ.setdefault("KMP_DUPLICATE_LIB_OK", "TRUE")

import numpy as np

TOOLS_DIR = Path(__file__).resolve().parent
if str(TOOLS_DIR) not in sys.path:
    sys.path.insert(0, str(TOOLS_DIR))

from calibrate_chord_probabilities import (
    DATASET_DIR,
    GCNN2_PATH,
    OUT_ASSET_PATH,
    SPLIT_PATH,
    SR,
    WIN,
    _TRIAD_TEMPLATES,
    _apply_rir_and_hp_crosstalk,
    _conv1d_relu,
    apply_curve,
    ece_and_brier,
    extract_features,
    fit_pava_isotonic,
    jams_chord_to_class_v2,
    load_gcnn2_weights,
    read_wav_mono_22k,
)

OUT_REPORT_PATH = DATASET_DIR / "models" / "candidate_posterior_v2_report.json"


def gcnn2_logits(w: Dict[str, np.ndarray], spec2ch: np.ndarray, chroma: np.ndarray) -> np.ndarray:
    h1 = _conv1d_relu(spec2ch, w["c1w"], w["c1b"], stride=1, pad=2)
    h2 = _conv1d_relu(h1, w["c2w"], w["c2b"], stride=2, pad=2)
    h3 = _conv1d_relu(h2, w["c3w"], w["c3b"], stride=2, pad=1)
    cat = np.concatenate([h3.reshape(-1), chroma], axis=0)
    fc1 = np.maximum(0.0, w["f1w"] @ cat + w["f1b"])
    return w["f2w"] @ fc1 + w["f2b"]


def masked_softmax(logits: np.ndarray, active_indices: List[int]) -> Dict[int, float]:
    sub = np.array([float(logits[i]) for i in active_indices], dtype=np.float64)
    sub -= np.max(sub)
    ex = np.exp(sub)
    total = float(np.sum(ex))
    if total <= 0.0:
        return {i: 0.0 for i in active_indices}
    return {idx: float(e / total) for idx, e in zip(active_indices, ex)}


def eval_split(entries: List[Dict], weights: Dict[str, np.ndarray], rng: np.random.Generator, frames_per_track: int = 24):
    raw_frames: List[Tuple[np.ndarray, int, List[int], str]] = []
    for ent in entries:
        is_comp = "_comp" in ent["track_id"]
        jams = json.loads((DATASET_DIR / ent["jams"]).read_text(encoding="utf-8"))
        intervals = []
        track_cands: Set[int] = set()
        for ann in jams.get("annotations", []):
            if ann.get("namespace") == "chord" and ann.get("data"):
                for item in ann["data"]:
                    c = jams_chord_to_class_v2(str(item.get("value", "")))
                    if c is not None:
                        t0 = float(item["time"])
                        intervals.append((t0, t0 + float(item["duration"]), c))
                        if 1 <= c <= 24:
                            track_cands.add(c)
                if intervals:
                    break
        if not intervals or not track_cands:
            continue
        # Simulate song-level candidate palette (cap at 12 triads)
        cands_sorted = sorted(track_cands)[:12]
        pcm = read_wav_mono_22k(DATASET_DIR / ent["mic_wav"])
        if len(pcm) < WIN + 100:
            continue
        starts = np.linspace(0, len(pcm) - WIN - 1, frames_per_track, dtype=int)
        for s in starts:
            seg = pcm[s : s + WIN]
            if float(np.sqrt(np.mean(seg * seg))) < 0.015:
                continue
            tc = (s + WIN * 0.5) / float(SR)
            cid = None
            for t0, t1, cl in intervals:
                if t0 <= tc <= t1:
                    cid = cl
                    break
            if cid is None or not (1 <= cid <= 24) or cid not in cands_sorted:
                continue
            raw_frames.append((seg.copy(), cid, cands_sorted, "comp" if is_comp else "solo"))

    unconstrained_hits = 0
    cand_dsp_hits = 0
    cand_fused_hits = 0
    fused_scores: List[float] = []
    fused_correct: List[float] = []
    cand_dsp_scores: List[float] = []
    cand_dsp_correct: List[float] = []
    cand_sizes: List[int] = []

    n_tot = len(raw_frames)
    for i, (seg, cid, cands, _kind) in enumerate(raw_frames):
        bg = raw_frames[(i + 31) % n_tot][0]
        for _cond, frame in [("clean", seg), ("rir_xt_minus10db", _apply_rir_and_hp_crosstalk(seg, bg, rng))]:
            sp, ch, rms = extract_features(frame)
            ch64 = ch.astype(np.float64)
            logits = gcnn2_logits(weights, sp, ch)

            # 1) Unconstrained 26-way GCNN2 top-1
            if int(np.argmax(logits)) == cid:
                unconstrained_hits += 1

            # 2) Candidate-restricted DSP-only
            dsp_by_c = {c: float(np.dot(ch64, _TRIAD_TEMPLATES[c])) for c in cands}
            dsp_sorted = sorted(dsp_by_c.items(), key=lambda kv: kv[1], reverse=True)
            best_dsp_c, best_dsp_s = dsp_sorted[0]
            second_dsp_s = dsp_sorted[1][1] if len(dsp_sorted) > 1 else 0.0
            dsp_margin = max(0.0, best_dsp_s - max(0.0, second_dsp_s))
            dsp_conf = min(1.0, max(0.0, 0.72 * best_dsp_s + 0.28 * min(1.0, dsp_margin * 3.0)))
            if rms < 0.020:
                dsp_conf *= 0.85
            cand_dsp_hits += int(best_dsp_c == cid)
            cand_dsp_scores.append(dsp_conf)
            cand_dsp_correct.append(1.0 if best_dsp_c == cid else 0.0)

            # 3) Candidate-restricted DSP + Masked GCNN2 Conditional Posterior Fusion
            active = [0] + cands + [25]
            post = masked_softmax(logits, active)
            p_noise = post.get(0, 0.0)
            use_fusion = p_noise < 0.60
            fused_by_c = {
                c: (0.72 * dsp_by_c[c] + 0.28 * post[c]) if use_fusion else dsp_by_c[c]
                for c in cands
            }
            fused_sorted = sorted(fused_by_c.items(), key=lambda kv: kv[1], reverse=True)
            best_f_c, best_f_s = fused_sorted[0]
            second_f_s = fused_sorted[1][1] if len(fused_sorted) > 1 else 0.0
            f_margin = max(0.0, best_f_s - max(0.0, second_f_s))
            f_conf = min(1.0, max(0.0, 0.72 * dsp_by_c[best_f_c] + 0.28 * min(1.0, f_margin * 3.0)))
            if rms < 0.020:
                f_conf *= 0.85
            p_best = post.get(best_f_c, 0.0)
            if p_best >= 0.38 and p_noise < 0.45:
                f_conf = min(0.99, f_conf + 0.08 * p_best)
            elif p_noise >= 0.58:
                f_conf *= 0.88

            cand_fused_hits += int(best_f_c == cid)
            fused_scores.append(f_conf)
            fused_correct.append(1.0 if best_f_c == cid else 0.0)
            cand_sizes.append(len(cands))

    n = len(fused_scores)
    return {
        "n": n,
        "mean_candidates": round(float(np.mean(cand_sizes)), 2),
        "unconstrained_26way_acc": round(unconstrained_hits / max(1, n), 4),
        "candidate_dsp_only_acc": round(cand_dsp_hits / max(1, n), 4),
        "candidate_fused_acc": round(cand_fused_hits / max(1, n), 4),
        "fused_scores": np.array(fused_scores, dtype=np.float64),
        "fused_correct": np.array(fused_correct, dtype=np.float64),
        "dsp_scores": np.array(cand_dsp_scores, dtype=np.float64),
        "dsp_correct": np.array(cand_dsp_correct, dtype=np.float64),
    }


def main() -> int:
    t0 = time.time()
    rng = np.random.default_rng(20261223)
    split = json.loads(SPLIT_PATH.read_text(encoding="utf-8"))
    weights = load_gcnn2_weights(GCNN2_PATH)

    print("Evaluating candidate-restricted conditional posterior on GuitarSet val (player_04) & holdout (player_05)...")
    val = eval_split(split["val"], weights, rng, frames_per_track=24)
    te = eval_split(split["holdout_test"], weights, rng, frames_per_track=24)

    kx, ky = fit_pava_isotonic(val["fused_scores"], val["fused_correct"], n_knots=21)
    te_cal = apply_curve(te["fused_scores"], kx, ky)

    raw_metrics = ece_and_brier(te["fused_scores"], te["fused_correct"])
    cal_metrics = ece_and_brier(te_cal, te["fused_correct"])

    # Backward-compatibly append `candidate_restricted_fusion` to existing chord_calibration_v1.json
    asset_doc = json.loads(OUT_ASSET_PATH.read_text(encoding="utf-8"))
    asset_doc["candidate_restricted_fusion"] = {
        "x_knots": kx,
        "y_knots": ky,
        "fusion_weight_dsp": 0.72,
        "fusion_weight_cnn_cond": 0.28,
        "holdout_top1_acc": te["candidate_fused_acc"],
        "holdout_dsp_only_acc": te["candidate_dsp_only_acc"],
        "holdout_unconstrained_26way_acc": te["unconstrained_26way_acc"],
        "holdout_ece_raw": raw_metrics["ece"],
        "holdout_ece_cal": cal_metrics["ece"],
        "holdout_brier_raw": raw_metrics["brier"],
        "holdout_brier_cal": cal_metrics["brier"],
    }
    OUT_ASSET_PATH.write_text(json.dumps(asset_doc, indent=2), encoding="utf-8")

    report = {
        "elapsed_sec": round(time.time() - t0, 2),
        "fit_player": "player_04",
        "eval_player": "player_05",
        "val_summary": {k: v for k, v in val.items() if not isinstance(v, np.ndarray)},
        "holdout_summary": {k: v for k, v in te.items() if not isinstance(v, np.ndarray)},
        "holdout_fused_raw": raw_metrics,
        "holdout_fused_calibrated": cal_metrics,
        "candidate_restricted_fusion": asset_doc["candidate_restricted_fusion"],
    }
    OUT_REPORT_PATH.parent.mkdir(parents=True, exist_ok=True)
    OUT_REPORT_PATH.write_text(json.dumps(report, indent=2), encoding="utf-8")

    print(f"Elapsed: {report['elapsed_sec']}s")
    print("Holdout n:", te["n"], "mean_candidates:", te["mean_candidates"])
    print("Unconstrained 26-way Top-1 :", te["unconstrained_26way_acc"])
    print("Candidate DSP-only Top-1   :", te["candidate_dsp_only_acc"])
    print("Candidate DSP+GCNN2 Top-1  :", te["candidate_fused_acc"])
    print("Candidate Fused RAW        :", raw_metrics)
    print("Candidate Fused CALIBRATED :", cal_metrics)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
