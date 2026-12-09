#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Makam Tuner Open-Corpus & Open-Audio Acquisition + Automated Validation Runner.
1. Cross-validates all 56 theoretical 53-TET scale degrees against UPF CompMusic MTG/SymbTr scores.
2. Extracts independent steady-state tonal windows (Python YIN F0) from CC/PD Wikimedia Commons
   Oud, Baglama/Saz, Kanun, and Makam recordings, producing cohort-manifest-open-audio.csv.
"""

from __future__ import annotations

import csv
import json
import math
import shutil
import subprocess
import wave
from pathlib import Path
from typing import Dict, List, Optional, Tuple

import numpy as np

ROOT_DIR = Path(__file__).resolve().parent.parent
KIT_DIR = ROOT_DIR / "docs" / "评审记录" / "makam-validation-kit"
AUDIO_DIR = ROOT_DIR / "artifacts" / "makam_open_audio"
SYMBTR_TMP = Path("/tmp/symbtr_ref")

MAKAM_LIST = ["rast", "ussak", "hicaz", "huseyni", "kurdi", "segah", "saba", "nihavend"]


SYMBTR_PREFIXES = {
    "rast": ["rast--"],
    "ussak": ["ussak--"],
    "hicaz": ["hicaz--"],
    "huseyni": ["huseyni--"],
    "kurdi": ["kurdi--"],
    "segah": ["segah--"],
    "saba": ["saba--"],
    "nihavend": ["nihavent--", "nihavend--"],
}


def ensure_symbtr_txt_dir() -> Path:
    txt_dir = SYMBTR_TMP / "txt"
    txt_dir.mkdir(parents=True, exist_ok=True)
    existing = list(txt_dir.glob("*.txt"))
    has_nihavent = any(f.name.startswith("nihavent--") for f in existing)
    if existing and has_nihavent:
        return txt_dir

    import urllib.request
    root_tree_json = subprocess.check_output(
        ["gh", "api", "repos/MTG/SymbTr/git/trees/master"],
        text=True,
    )
    txt_sha = next(
        e["sha"] for e in json.loads(root_tree_json).get("tree", [])
        if e.get("path") == "txt" and e.get("type") == "tree"
    )
    txt_tree_json = subprocess.check_output(
        ["gh", "api", f"repos/MTG/SymbTr/git/trees/{txt_sha}"],
        text=True,
    )
    per_makam_selected: Dict[str, List[str]] = {m: [] for m in MAKAM_LIST}
    for entry in json.loads(txt_tree_json).get("tree", []):
        fname = entry.get("path", "")
        if not fname.endswith(".txt"):
            continue
        for makam in MAKAM_LIST:
            if len(per_makam_selected[makam]) < 20 and any(fname.startswith(pref) for pref in SYMBTR_PREFIXES[makam]):
                per_makam_selected[makam].append(fname)
                break

    raw_base = "https://raw.githubusercontent.com/MTG/SymbTr/master/txt/"
    for makam, fnames in per_makam_selected.items():
        for fname in fnames:
            out_f = txt_dir / fname
            if out_f.exists():
                continue
            r = urllib.request.Request(raw_base + fname, headers={"User-Agent": "GuitaTunaMakamValidator/1.0"})
            out_f.write_bytes(urllib.request.urlopen(r, timeout=20).read())
    return txt_dir


def run_symbtr_cross_validation(txt_dir: Path) -> None:
    audit_sheet_path = KIT_DIR / "makam-theory-53tet-24tet-expert-audit-sheet.csv"
    with audit_sheet_path.open("r", encoding="utf-8") as f:
        audit_rows = list(csv.DictReader(f))

    hist_by_makam: Dict[str, Dict[int, float]] = {}
    piece_counts: Dict[str, int] = {}
    note_counts: Dict[str, int] = {}

    for makam in MAKAM_LIST:
        prefixes = SYMBTR_PREFIXES.get(makam, [f"{makam}--"])
        files = sorted(
            fp for fp in txt_dir.glob("*.txt")
            if any(fp.name.startswith(pref) for pref in prefixes)
        )[:20]
        piece_counts[makam] = 0
        note_counts[makam] = 0
        hist: Dict[int, float] = {k: 0.0 for k in range(53)}

        for fp in files:
            lines = fp.read_text(encoding="utf-8", errors="ignore").splitlines()
            if len(lines) < 3:
                continue
            header = [h.strip() for h in lines[0].split("\t")]
            col_idx = {name: i for i, name in enumerate(header)}
            if "Koma53" not in col_idx or "Ms" not in col_idx:
                continue

            notes: List[Tuple[int, float]] = []
            for ln in lines[1:]:
                parts = ln.split("\t")
                if len(parts) <= max(col_idx["Koma53"], col_idx["Ms"]):
                    continue
                nota = parts[col_idx.get("Nota53", -1)].strip() if "Nota53" in col_idx else ""
                try:
                    koma53 = int(parts[col_idx["Koma53"]].strip())
                    ms = float(parts[col_idx["Ms"]].strip())
                except ValueError:
                    continue
                if koma53 <= 0 or ms <= 0 or nota.lower() == "es":
                    continue
                notes.append((koma53, ms))

            if len(notes) < 8:
                continue
            karar_koma = notes[-1][0]
            piece_counts[makam] += 1
            note_counts[makam] += len(notes)
            for k53, ms in notes:
                rel = (k53 - karar_koma) % 53
                hist[rel] = hist.get(rel, 0.0) + ms

        tot_ms = sum(hist.values()) or 1.0
        hist_by_makam[makam] = {k: (v * 100.0 / tot_ms) for k, v in hist.items()}

    cross_rows: List[Dict[str, str]] = []
    exact_hits = 0
    within1_hits = 0
    discrepancies = 0

    for row in audit_rows:
        makam = row["scale_id"]
        target_k = int(row["commas_53tet"]) % 53
        hist = hist_by_makam.get(makam, {})
        exact_pct = hist.get(target_k, 0.0)

        # Find strongest observed SymbTr comma peak within +/- 2 commas
        best_k = target_k
        best_pct = exact_pct
        for delta in (-1, 1, -2, 2):
            cand_k = (target_k + delta) % 53
            cand_pct = hist.get(cand_k, 0.0)
            if cand_pct > best_pct + 0.25 and exact_pct < 0.8:
                best_k = cand_k
                best_pct = cand_pct

        diff_commas = min(abs(best_k - target_k), 53 - abs(best_k - target_k))
        if exact_pct >= 0.8:
            status = "MATCH_EXACT_53TET"
            exact_hits += 1
        elif diff_commas <= 1 and best_pct >= 0.8:
            status = "MATCH_WITHIN_1_COMMA"
            within1_hits += 1
        else:
            status = "DISCREPANCY_REVIEW"
            discrepancies += 1

        cross_rows.append({
            "scale_id": makam,
            "degree_index": row["degree_index"],
            "degree_name": row["degree_name"],
            "theory_commas_53tet": row["commas_53tet"],
            "symbtr_pieces": str(piece_counts.get(makam, 0)),
            "symbtr_exact_comma_pct": f"{exact_pct:.2f}",
            "symbtr_nearest_peak_comma": str(best_k),
            "symbtr_nearest_peak_pct": f"{best_pct:.2f}",
            "corpus_check_status": status,
        })

    out_csv = KIT_DIR / "symbtr-53tet-corpus-cross-check.csv"
    with out_csv.open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=list(cross_rows[0].keys()))
        writer.writeheader()
        writer.writerows(cross_rows)

    md_lines = [
        "# Makam Tuner 53-TET SymbTr Symbolic Corpus Cross-Validation Report",
        "",
        "> Source: UPF CompMusic `MTG/SymbTr` (`https://github.com/MTG/SymbTr`, `txt/` 53-TET Holdrian comma notation).",
        "> Disclaimer: This verifies theoretical 53-TET intervals against published academic symbolic scores. It does **not** replace live human musician recordings or signed expert review.",
        "",
        f"- Total Makams cross-checked: **{len(MAKAM_LIST)}**",
        f"- Total scale degrees audited: **{len(cross_rows)}**",
        f"- Exact 53-TET comma matches (>= 0.8% duration share): **{exact_hits}/{len(cross_rows)}**",
        f"- Within +/- 1 Holdrian comma matches: **{within1_hits}/{len(cross_rows)}**",
        f"- Discrepancies / rare degrees requiring human review: **{discrepancies}/{len(cross_rows)}**",
        "",
        "| Makam | SymbTr Pieces | Parsed Notes | Top 53-TET Relative Comma Peaks (comma: duration%) |",
        "|---|---:|---:|---|",
    ]
    for makam in MAKAM_LIST:
        top_peaks = sorted(hist_by_makam[makam].items(), key=lambda kv: -kv[1])[:8]
        peaks_str = ", ".join(f"{k}k ({pct:.1f}%)" for k, pct in top_peaks if pct >= 0.5)
        md_lines.append(f"| {makam} | {piece_counts[makam]} | {note_counts[makam]} | {peaks_str} |")

    if discrepancies > 0:
        md_lines.extend(["", "## Degrees Flagged for Review", ""])
        for cr in cross_rows:
            if cr["corpus_check_status"] != "MATCH_EXACT_53TET":
                md_lines.append(
                    f"- `{cr['scale_id']}#{cr['degree_index']}` ({cr['degree_name']}, theory={cr['theory_commas_53tet']}k): "
                    f"exact={cr['symbtr_exact_comma_pct']}%, nearest_peak={cr['symbtr_nearest_peak_comma']}k ({cr['symbtr_nearest_peak_pct']}%) -> `{cr['corpus_check_status']}`"
                )

    (KIT_DIR / "symbtr-53tet-corpus-audit-report.md").write_text("\n".join(md_lines) + "\n", encoding="utf-8")
    print(f"SymbTr audit complete: {exact_hits} exact, {within1_hits} within-1k, {discrepancies} review")


def _yin_f0(frame: np.ndarray, sr: int, fmin: float = 65.0, fmax: float = 880.0) -> Tuple[float, float]:
    """Independent Python YIN pitch estimator (separate from Kotlin MPM/NSDF)."""
    n = len(frame)
    tau_min = max(4, int(sr / fmax))
    tau_max = min(n // 2, int(sr / fmin))
    if tau_max <= tau_min + 2:
        return 0.0, 0.0

    # Difference function via FFT autocorrelation
    x = frame.astype(np.float64) - float(np.mean(frame))
    fft_len = 1 << (2 * n - 1).bit_length()
    F = np.fft.rfft(x, n=fft_len)
    acf = np.fft.irfft(F * np.conj(F), n=fft_len)[:n]
    cum_sq = np.cumsum(x * x)
    # Energy of shifted windows for lags 0..tau_max
    diff = np.zeros(tau_max + 1, dtype=np.float64)
    for tau in range(1, tau_max + 1):
        e1 = cum_sq[n - 1 - tau]
        e2 = cum_sq[n - 1] - cum_sq[tau - 1]
        diff[tau] = e1 + e2 - 2.0 * acf[tau]

    cmnd = np.ones(tau_max + 1, dtype=np.float64)
    running = 0.0
    for tau in range(1, tau_max + 1):
        running += diff[tau]
        if running > 1e-12:
            cmnd[tau] = diff[tau] * tau / running

    # Absolute threshold search
    thresh = 0.22
    tau = tau_min
    best_tau = -1
    while tau <= tau_max:
        if cmnd[tau] < thresh:
            while tau + 1 <= tau_max and cmnd[tau + 1] < cmnd[tau]:
                tau += 1
            best_tau = tau
            break
        tau += 1
    if best_tau < 0:
        best_tau = int(tau_min + np.argmin(cmnd[tau_min:tau_max + 1]))

    if cmnd[best_tau] > 0.45:
        return 0.0, max(0.0, 1.0 - float(cmnd[best_tau]))

    # Parabolic interpolation
    if 1 < best_tau < tau_max:
        y0, y1, y2 = cmnd[best_tau - 1], cmnd[best_tau], cmnd[best_tau + 1]
        denom = 2.0 * (y0 - 2.0 * y1 + y2)
        shift = (y0 - y2) / denom if abs(denom) > 1e-12 else 0.0
        refined_tau = best_tau + max(-0.5, min(0.5, shift))
    else:
        refined_tau = float(best_tau)

    hz = sr / refined_tau if refined_tau > 0 else 0.0
    clarity = max(0.0, min(1.0, 1.0 - float(cmnd[best_tau])))
    return hz, clarity


def extract_open_audio_manifest() -> None:
    prov_path = KIT_DIR / "open-audio-provenance.json"
    if not prov_path.exists():
        raise FileNotFoundError(f"Missing {prov_path}")
    prov = json.loads(prov_path.read_text(encoding="utf-8"))

    rows: List[List[str]] = [[
        "sample_id", "wav_rel_path", "split", "performer_id", "recording_session_id",
        "instrument_id", "tradition_id", "tuning_preset_id", "scale_id", "degree_index",
        "reference_mode", "target_hz", "window_start_ms", "window_end_ms",
    ]]

    for item in prov:
        slug = item["slug"]
        wav_path = AUDIO_DIR / "wav" / f"{slug}.wav"
        if not wav_path.exists():
            continue
        with wave.open(str(wav_path), "rb") as wf:
            sr = wf.getframerate()
            n_frames = wf.getnframes()
            pcm = np.frombuffer(wf.readframes(n_frames), dtype=np.int16).astype(np.float32) / 32768.0

        frame_len = 2048
        hop = 512
        hops_data: List[Tuple[float, float, float, float]] = []  # (time_ms, rms, hz, clarity)
        for start in range(0, len(pcm) - frame_len, hop):
            seg = pcm[start:start + frame_len]
            rms = float(np.sqrt(np.mean(seg * seg)))
            t_ms = (start * 1000.0) / sr
            if rms < 0.018:
                hops_data.append((t_ms, rms, 0.0, 0.0))
                continue
            hz, clar = _yin_f0(seg, sr)
            hops_data.append((t_ms, rms, hz, clar))

        # Group contiguous steady tonal segments (>= 14 hops ~= 325 ms, pitch spread <= 18 cents)
        segments: List[Tuple[float, float, float, float]] = []  # (quality_score, start_ms, end_ms, med_hz)
        cur_pts: List[Tuple[float, float, float]] = []  # (t_ms, hz, clar)
        for t_ms, rms, hz, clar in hops_data:
            if hz > 0.0 and clar >= 0.72:
                if cur_pts:
                    ref_hz = cur_pts[-1][1]
                    cents_jump = abs(1200.0 * math.log2(hz / ref_hz))
                    if cents_jump <= 22.0:
                        cur_pts.append((t_ms, hz, clar))
                        continue
                # Flush previous segment
                if len(cur_pts) >= 14:
                    hzs = [p[1] for p in cur_pts[2:-1]]
                    if hzs and (max(hzs) / min(hzs)) <= 1.022:
                        med_hz = float(np.median(hzs))
                        mean_clar = float(np.mean([p[2] for p in cur_pts[2:-1]]))
                        segments.append((mean_clar * len(hzs), cur_pts[0][0], cur_pts[-1][0] + 92.0, med_hz))
                cur_pts = [(t_ms, hz, clar)]
            else:
                if len(cur_pts) >= 14:
                    hzs = [p[1] for p in cur_pts[2:-1]]
                    if hzs and (max(hzs) / min(hzs)) <= 1.022:
                        med_hz = float(np.median(hzs))
                        mean_clar = float(np.mean([p[2] for p in cur_pts[2:-1]]))
                        segments.append((mean_clar * len(hzs), cur_pts[0][0], cur_pts[-1][0] + 92.0, med_hz))
                cur_pts = []
        if len(cur_pts) >= 14:
            hzs = [p[1] for p in cur_pts[2:-1]]
            if hzs and (max(hzs) / min(hzs)) <= 1.022:
                med_hz = float(np.median(hzs))
                mean_clar = float(np.mean([p[2] for p in cur_pts[2:-1]]))
                segments.append((mean_clar * len(hzs), cur_pts[0][0], cur_pts[-1][0] + 92.0, med_hz))

        segments.sort(key=lambda x: -x[0])
        selected = segments[:10]
        print(f"Audio {slug:24s}: total_steady_segments={len(segments)} selected={len(selected)}")

        for idx, (_, s_ms, e_ms, med_hz) in enumerate(selected, start=1):
            rows.append([
                f"{slug}_seg{idx:02d}",
                f"wav/{slug}.wav",
                "holdout",
                f"wm_perf_{slug}",
                f"wm_sess_{slug}",
                item["instrument_id"],
                item["tradition_id"],
                item["tuning_preset_id"],
                item["scale_id"],
                "1",
                "THEORY_GRID",
                f"{med_hz:.3f}",
                str(int(s_ms)),
                str(int(e_ms)),
            ])

    manifest_path = AUDIO_DIR / "cohort-manifest-open-audio.csv"
    with manifest_path.open("w", encoding="utf-8", newline="") as f:
        csv.writer(f).writerows(rows)
    print(f"Wrote {len(rows)-1} steady-state real audio windows to {manifest_path}")


if __name__ == "__main__":
    txt_dir = ensure_symbtr_txt_dir()
    run_symbtr_cross_validation(txt_dir)
    shutil.rmtree(SYMBTR_TMP, ignore_errors=True)
    extract_open_audio_manifest()
