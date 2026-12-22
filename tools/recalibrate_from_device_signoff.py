#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Offline empirical-Bayes PAVA Isotonic recalibration CLI for DaishuTuner.

Ingests one or more `signoff_*.json` reports exported by DaishuTuner's
16-second Guided Real-Device Acoustic Calibrator (`schema_version = 2`),
prints a hardware/acoustic diagnostic summary table, and blends the real-device
`(conf, matched)` observations into the existing monotone PAVA knots in
`chord_calibration_v1.json`.

Pure stdlib + NumPy (zero scipy / OpenMP conflicts).
"""

from __future__ import annotations

import argparse
import copy
import json
import sys
import tempfile
from pathlib import Path
from typing import Dict, List, Sequence, Tuple

import numpy as np

REPO_ROOT = Path(__file__).resolve().parents[1]
DEFAULT_BASE_ASSET = (
    REPO_ROOT / "android-app" / "app" / "src" / "main" / "assets" / "models" / "chord_calibration_v1.json"
)


def fit_weighted_pava(x: np.ndarray, y: np.ndarray, w: np.ndarray) -> Tuple[np.ndarray, np.ndarray]:
    """Weighted Pool-Adjacent-Violators Algorithm for non-decreasing regression on [0, 1]."""
    order = np.argsort(x, kind="mergesort")
    xs = x[order].astype(np.float64)
    ys = y[order].astype(np.float64)
    ws = np.maximum(1e-9, w[order].astype(np.float64))

    # Each block stores [sum_wy, sum_w, min_x, max_x]
    blocks: List[List[float]] = []
    for xi, yi, wi in zip(xs, ys, ws):
        blocks.append([wi * yi, wi, xi, xi])
        while len(blocks) >= 2:
            prev_val = blocks[-2][0] / blocks[-2][1]
            curr_val = blocks[-1][0] / blocks[-1][1]
            if prev_val <= curr_val:
                break
            b_last = blocks.pop()
            blocks[-1][0] += b_last[0]
            blocks[-1][1] += b_last[1]
            blocks[-1][3] = b_last[3]

    knots_x: List[float] = []
    knots_y: List[float] = []
    for sum_wy, sum_w, x_lo, x_hi in blocks:
        val = float(np.clip(sum_wy / sum_w, 0.0, 1.0))
        if not knots_x:
            knots_x.append(float(x_lo))
            knots_y.append(val)
        elif x_lo > knots_x[-1]:
            knots_x.append(float(x_lo))
            knots_y.append(val)
        if x_hi > knots_x[-1]:
            knots_x.append(float(x_hi))
            knots_y.append(val)
        else:
            knots_y[-1] = max(knots_y[-1], val)

    return np.asarray(knots_x, dtype=np.float64), np.asarray(knots_y, dtype=np.float64)


def apply_curve(probs: np.ndarray, x_knots: Sequence[float], y_knots: Sequence[float]) -> np.ndarray:
    xs = np.asarray(x_knots, dtype=np.float64)
    ys = np.asarray(y_knots, dtype=np.float64)
    return np.clip(np.interp(probs, xs, ys, left=float(ys[0]), right=float(ys[-1])), 0.0, 1.0)


def ece_and_brier(probs: np.ndarray, labels: np.ndarray, n_bins: int = 10) -> Tuple[float, float]:
    if len(probs) == 0:
        return 0.0, 0.0
    p = np.clip(probs.astype(np.float64), 0.0, 1.0)
    y = labels.astype(np.float64)
    brier = float(np.mean((p - y) ** 2))
    ece = 0.0
    for b in range(n_bins):
        lo = b / n_bins
        hi = (b + 1) / n_bins
        mask = (p >= lo) & (p <= hi if b == n_bins - 1 else p < hi)
        if not np.any(mask):
            continue
        ece += float(np.mean(mask)) * abs(float(np.mean(y[mask])) - float(np.mean(p[mask])))
    return ece, brier


def blend_curve_knots(
    base_curve: Dict[str, List[float]],
    obs_conf: np.ndarray,
    obs_matched: np.ndarray,
    prior_weight: float,
) -> Dict[str, List[float]]:
    base_x = np.asarray(base_curve["x_knots"], dtype=np.float64)
    base_y = np.asarray(base_curve["y_knots"], dtype=np.float64)

    # Spread prior_weight uniformly across the existing prior knots
    per_knot_w = max(0.0, prior_weight) / max(1, len(base_x))
    prior_w = np.full(len(base_x), per_knot_w, dtype=np.float64)
    obs_w = np.ones(len(obs_conf), dtype=np.float64)

    all_x = np.concatenate([base_x, obs_conf])
    all_y = np.concatenate([base_y, obs_matched])
    all_w = np.concatenate([prior_w, obs_w])

    fit_x, fit_y = fit_weighted_pava(all_x, all_y, all_w)
    eval_y = np.clip(np.interp(base_x, fit_x, fit_y, left=0.0, right=1.0), 0.0, 1.0)
    # Enforce exact monotonicity after rounding
    rounded_y: List[float] = []
    prev = 0.0
    for val in eval_y:
        v = round(float(max(prev, val)), 4)
        rounded_y.append(v)
        prev = v

    return {
        "x_knots": [round(float(x), 4) for x in base_x],
        "y_knots": rounded_y,
    }


def collect_report_paths(inputs: Sequence[str]) -> List[Path]:
    paths: List[Path] = []
    for raw in inputs:
        p = Path(raw)
        if p.is_dir():
            paths.extend(sorted(p.rglob("signoff_*.json")))
        elif p.is_file():
            paths.append(p)
        else:
            raise FileNotFoundError(f"Input path not found: {raw}")
    return paths


def recalibrate_from_reports(
    report_paths: Sequence[Path],
    base_asset: Dict,
    prior_weight: float = 40.0,
) -> Tuple[Dict, Dict]:
    devices = set()
    scenarios = set()
    noise_floors: List[float] = []
    rms_gates: List[float] = []
    s3_aec_p50: List[float] = []
    s3_aec_p95: List[float] = []
    latencies: List[int] = []
    per_chord: Dict[str, Dict[str, int]] = {}
    obs_conf_list: List[float] = []
    obs_match_list: List[float] = []
    real_device_count = 0

    for rp in report_paths:
        data = json.loads(rp.read_text(encoding="utf-8"))
        dev = f"{data.get('device_manufacturer', 'unknown')}:{data.get('device_model', 'unknown')}"
        devices.add(dev)
        sc = str(data.get("scenario", "UNKNOWN"))
        scenarios.add(sc)
        if str(data.get("source", "")) == "REAL_DEVICE_MEASURED":
            real_device_count += 1
        if "noise_floor_dbfs" in data:
            noise_floors.append(float(data["noise_floor_dbfs"]))
        if "recommended_rms_gate" in data:
            rms_gates.append(float(data["recommended_rms_gate"]))
        if int(data.get("measured_round_trip_latency_ms", 0) or 0) > 0:
            latencies.append(int(data["measured_round_trip_latency_ms"]))
        if sc == "S3_SPEAKER_PLAYBACK_DOUBLE_TALK":
            s3_aec_p50.append(float(data.get("aec_suppression_p50_db", 0.0)))
            s3_aec_p95.append(float(data.get("aec_suppression_p95_db", 0.0)))
        for chord, st in (data.get("per_chord_stats") or {}).items():
            acc = per_chord.setdefault(chord, {"frames": 0, "hits": 0, "echo_rejected": 0})
            acc["frames"] += int(st.get("frames", 0))
            acc["hits"] += int(st.get("hits", 0))
            acc["echo_rejected"] += int(st.get("echo_rejected_frames", 0))
        for sample in (data.get("calibration_samples") or []):
            rms = float(sample.get("rms", 0.0))
            conf = float(sample.get("conf", 0.0))
            if rms < 0.008 or conf <= 0.0:
                continue
            obs_conf_list.append(float(np.clip(conf, 0.0, 1.0)))
            obs_match_list.append(1.0 if bool(sample.get("matched", False)) else 0.0)

    updated = copy.deepcopy(base_asset)
    obs_conf = np.asarray(obs_conf_list, dtype=np.float64)
    obs_match = np.asarray(obs_match_list, dtype=np.float64)

    curve_key = "candidate_restricted_fusion" if "candidate_restricted_fusion" in updated else "triad_with_cnn"
    base_curve = updated[curve_key]
    pre_probs = apply_curve(obs_conf, base_curve["x_knots"], base_curve["y_knots"]) if len(obs_conf) else np.array([])
    pre_ece, pre_brier = ece_and_brier(pre_probs, obs_match)

    if len(obs_conf) > 0:
        for key in ("triad_with_cnn", "candidate_restricted_fusion"):
            if key in updated:
                updated[key] = blend_curve_knots(updated[key], obs_conf, obs_match, prior_weight)
        updated["data_source"] = (
            "BLENDED_GUITARSET_AND_REAL_DEVICE_PAVA"
            if real_device_count > 0
            else "BLENDED_GUITARSET_AND_SYNTHETIC_SELFTEST"
        )
        updated["requires_field_recalibration"] = real_device_count == 0
        updated["field_recalibration_summary"] = {
            "report_count": len(report_paths),
            "device_count": len(devices),
            "observation_count": int(len(obs_conf)),
            "prior_weight": float(prior_weight),
            "recommended_rms_gate_median": round(float(np.median(rms_gates)), 4) if rms_gates else 0.014,
            "noise_floor_dbfs_median": round(float(np.median(noise_floors)), 1) if noise_floors else -60.0,
        }

    new_curve = updated[curve_key]
    post_probs = apply_curve(obs_conf, new_curve["x_knots"], new_curve["y_knots"]) if len(obs_conf) else np.array([])
    post_ece, post_brier = ece_and_brier(post_probs, obs_match)

    summary = {
        "reports": len(report_paths),
        "real_device_reports": real_device_count,
        "devices": sorted(devices),
        "scenarios": sorted(scenarios),
        "noise_floor_dbfs_median": round(float(np.median(noise_floors)), 1) if noise_floors else None,
        "recommended_rms_gate_median": round(float(np.median(rms_gates)), 4) if rms_gates else None,
        "latency_ms_median": int(round(float(np.median(latencies)))) if latencies else None,
        "s3_aec_p50_db_median": round(float(np.median(s3_aec_p50)), 1) if s3_aec_p50 else None,
        "s3_aec_p95_db_median": round(float(np.median(s3_aec_p95)), 1) if s3_aec_p95 else None,
        "per_chord": per_chord,
        "observations": int(len(obs_conf)),
        "curve_key": curve_key,
        "pre_ece": round(pre_ece, 4),
        "post_ece": round(post_ece, 4),
        "pre_brier": round(pre_brier, 4),
        "post_brier": round(post_brier, 4),
    }
    return updated, summary


def print_summary(summary: Dict) -> None:
    print("=== DaishuTuner Offline Device Recalibration Summary ===")
    print(f"Reports ingested      : {summary['reports']} (real_device={summary['real_device_reports']})")
    print(f"Devices               : {', '.join(summary['devices']) or 'none'}")
    print(f"Scenarios             : {', '.join(summary['scenarios']) or 'none'}")
    print(f"Noise floor median    : {summary['noise_floor_dbfs_median']} dBFS")
    print(f"Recommended RMS gate  : {summary['recommended_rms_gate_median']}")
    print(f"Latency RT median     : {summary['latency_ms_median']} ms")
    print(f"S3 AEC P50/P95 median : {summary['s3_aec_p50_db_median']} / {summary['s3_aec_p95_db_median']} dB")
    print(f"Observations blended  : {summary['observations']} (curve={summary['curve_key']})")
    print(f"ECE  (pre -> post)    : {summary['pre_ece']:.4f} -> {summary['post_ece']:.4f}")
    print(f"Brier (pre -> post)   : {summary['pre_brier']:.4f} -> {summary['post_brier']:.4f}")
    if summary["per_chord"]:
        print("Per-chord guided stats:")
        for chord, st in summary["per_chord"].items():
            eval_n = max(0, st["frames"] - st["echo_rejected"])
            rate = (100.0 * st["hits"] / eval_n) if eval_n > 0 else 0.0
            print(f"  {chord:<4s}  hits={st['hits']:>3d}/{eval_n:<3d} ({rate:5.1f}%)  echo_rejected={st['echo_rejected']}")


def run_self_test(base_asset_path: Path) -> int:
    base_asset = json.loads(base_asset_path.read_text(encoding="utf-8"))
    rng = np.random.default_rng(42)
    samples = []
    # Synthesize a phone-mic domain shift (slightly lower real accuracy at mid-high confidence)
    for chord in ("C", "G", "Am", "F"):
        for _ in range(40):
            conf = float(rng.uniform(0.35, 0.96))
            true_p = float(np.clip((conf - 0.30) * 1.15, 0.02, 0.92))
            matched = bool(rng.random() < true_p)
            samples.append({
                "target": chord,
                "detected": chord if matched else "Dm",
                "matched": matched,
                "conf": round(conf, 3),
                "rms": round(float(rng.uniform(0.03, 0.14)), 4),
                "supp_db": round(float(rng.uniform(6.0, 14.0)), 1),
            })
    mock_report = {
        "schema_version": 2,
        "report_id": "signoff_selftest_mock",
        "scenario": "S3_SPEAKER_PLAYBACK_DOUBLE_TALK",
        "source": "SYNTHETIC_SELFTEST",
        "device_manufacturer": "MockVendor",
        "device_model": "MockPhone",
        "noise_floor_dbfs": -46.5,
        "recommended_rms_gate": 0.0192,
        "measured_round_trip_latency_ms": 84,
        "aec_suppression_p50_db": 9.8,
        "aec_suppression_p95_db": 14.2,
        "per_chord_stats": {
            c: {
                "frames": sum(1 for s in samples if s["target"] == c),
                "hits": sum(1 for s in samples if s["target"] == c and s["matched"]),
                "echo_rejected_frames": 0,
            }
            for c in ("C", "G", "Am", "F")
        },
        "calibration_samples": samples,
    }
    with tempfile.TemporaryDirectory(prefix="daishu_recal_selftest_") as td:
        rp = Path(td) / "signoff_s3_selftest.json"
        rp.write_text(json.dumps(mock_report, indent=2), encoding="utf-8")
        updated, summary = recalibrate_from_reports([rp], base_asset, prior_weight=35.0)
        print_summary(summary)
        for key in ("triad_with_cnn", "candidate_restricted_fusion"):
            if key not in updated:
                continue
            ys = updated[key]["y_knots"]
            assert all(0.0 <= y <= 1.0 for y in ys), f"Out of [0,1] in {key}"
            assert all(ys[i] <= ys[i + 1] + 1e-9 for i in range(len(ys) - 1)), f"Non-monotone in {key}"
        assert summary["post_ece"] <= summary["pre_ece"] + 1e-6, (
            f"Expected post_ece <= pre_ece: {summary['pre_ece']} -> {summary['post_ece']}"
        )
        assert updated["requires_field_recalibration"] is True, (
            "Synthetic self-test must NOT clear requires_field_recalibration"
        )
    print("SELF-TEST PASSED (base asset left untouched).")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="Recalibrate DaishuTuner chord probability curves from device sign-off JSONs.")
    parser.add_argument("inputs", nargs="*", help="One or more signoff_*.json files or directories.")
    parser.add_argument("--base-asset", type=Path, default=DEFAULT_BASE_ASSET, help="Path to chord_calibration_v1.json.")
    parser.add_argument("--output", type=Path, default=None, help="Output path for recalibrated JSON.")
    parser.add_argument("--write-asset", action="store_true", help="Overwrite --base-asset in place.")
    parser.add_argument("--prior-weight", type=float, default=40.0, help="Empirical-Bayes prior weight on GuitarSet knots.")
    parser.add_argument("--self-test", action="store_true", help="Run temp-dir self-test without touching assets.")
    args = parser.parse_args()

    if args.self_test:
        return run_self_test(args.base_asset)

    if not args.inputs:
        parser.error("Provide one or more signoff_*.json paths/directories, or pass --self-test.")

    report_paths = collect_report_paths(args.inputs)
    if not report_paths:
        print("No signoff_*.json files found.", file=sys.stderr)
        return 1

    base_asset = json.loads(args.base_asset.read_text(encoding="utf-8"))
    updated, summary = recalibrate_from_reports(report_paths, base_asset, prior_weight=args.prior_weight)
    print_summary(summary)

    out_path = args.base_asset if args.write_asset else args.output
    if out_path is not None:
        out_path.write_text(json.dumps(updated, indent=2) + "\n", encoding="utf-8")
        print(f"Wrote recalibrated asset to: {out_path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
