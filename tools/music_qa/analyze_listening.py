#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Analyze blind listening score_sheet.csv against answer_key.json and Rubric v2 metrics.
Computes pairwise win rate, per-song median deltas, and Spearman rank correlation.
"""

from __future__ import annotations

import argparse
import csv
import json
from pathlib import Path
from typing import Dict, List, Tuple

import numpy as np
from scipy.stats import spearmanr


def main() -> None:
    parser = argparse.ArgumentParser(description="Analyze blind listening scores vs Rubric v2")
    parser.add_argument("--sheet", required=True, type=Path, help="Filled score_sheet.csv")
    parser.add_argument("--key", required=True, type=Path, help="answer_key.json")
    parser.add_argument("--label-a", required=True, help="Baseline system label (e.g. R0 or R3r)")
    parser.add_argument("--label-b", required=True, help="Candidate system label (e.g. R3 or R4)")
    parser.add_argument("--metrics-a", type=Path, default=None, help="Optional metrics JSON for system A")
    parser.add_argument("--metrics-b", type=Path, default=None, help="Optional metrics JSON for system B")
    args = parser.parse_args()

    key_by_clip = {row["clip"]: row for row in json.loads(args.key.read_text(encoding="utf-8"))}

    scores: Dict[Tuple[str, str], List[float]] = {}
    with args.sheet.open("r", encoding="utf-8") as f:
        for row in csv.DictReader(f):
            raw_s = (row.get("score_0_100") or "").strip()
            if not raw_s:
                continue
            info = key_by_clip[row["clip"]]
            scores.setdefault((info["song_id"], info["system"]), []).append(float(raw_s))

    if not scores:
        raise SystemExit("No filled scores found in score_sheet.csv")

    songs = sorted({sid for sid, _ in scores})
    wins = 0
    losses = 0
    ties = 0
    drops: List[Tuple[str, float]] = []

    for sid in songs:
        sa = scores.get((sid, args.label_a), [])
        sb = scores.get((sid, args.label_b), [])
        if not sa or not sb:
            continue
        med_a = float(np.median(sa))
        med_b = float(np.median(sb))
        diff = med_b - med_a
        if diff > 1e-6:
            wins += 1
        elif diff < -1e-6:
            losses += 1
        else:
            ties += 1
        drops.append((sid, diff))

    total_pairs = wins + losses + ties
    win_rate = (wins / total_pairs * 100.0) if total_pairs else 0.0
    print(f"Pairwise {args.label_b} vs {args.label_a}: {wins}W / {losses}L / {ties}T (win_rate={win_rate:.1f}%)")
    for sid, diff in drops:
        print(f"  - {sid:<24}: median delta = {diff:+.2f}")

    # Spearman correlation against Rubric v2 metrics if provided
    human_vec: List[float] = []
    rubric_vec: List[float] = []
    for label, mpath in ((args.label_a, args.metrics_a), (args.label_b, args.metrics_b)):
        if not mpath:
            continue
        mdata = json.loads(mpath.read_text(encoding="utf-8"))
        by_id = {s["id"]: s["rubric"]["total_100"] for s in mdata["songs"]}
        for sid in songs:
            if (sid, label) in scores and sid in by_id:
                human_vec.append(float(np.median(scores[(sid, label)])))
                rubric_vec.append(float(by_id[sid]))

    if len(human_vec) >= 4:
        rho, pval = spearmanr(human_vec, rubric_vec)
        print(f"Spearman correlation (human median vs Rubric v2, n={len(human_vec)}): rho={rho:.4f}, p={pval:.4g}")
    else:
        print("Insufficient paired metrics for Spearman calculation.")


if __name__ == "__main__":
    main()
