#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Generate a randomized, -16.0 LUFS loudness-matched blind listening kit (MUSHRA-style)
comparing Round A vs Round B (and an optional hidden low-quality anchor).
"""

from __future__ import annotations

import argparse
import csv
import json
import random
import sys
import wave
from pathlib import Path
from typing import Dict, List, Optional, Tuple

import numpy as np

TOOLS_DIR = Path(__file__).resolve().parent.parent
if str(TOOLS_DIR) not in sys.path:
    sys.path.insert(0, str(TOOLS_DIR))

from music_qa import metrics_v2 as m2  # noqa: E402


def _write_wav_stereo_pcm16(path: Path, st: np.ndarray, sr: int) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    pcm = np.clip(np.rint(np.clip(st, -1.0, 1.0) * 32767.0), -32768, 32767).astype(np.int16)
    with wave.open(str(path), "wb") as wf:
        wf.setnchannels(2)
        wf.setsampwidth(2)
        wf.setframerate(sr)
        wf.writeframes(pcm.tobytes())


def _extract_active_window(st: np.ndarray, sr: int, clip_sec: float) -> Tuple[np.ndarray, float]:
    n_clip = int(round(clip_sec * sr))
    if len(st) <= n_clip:
        seg = st.copy()
        start_sec = 0.0
    else:
        hop = sr  # 1s step
        mono = 0.5 * (st[:, 0] + st[:, 1])
        best_s = 0
        best_e = -1.0
        for s in range(0, len(st) - n_clip + 1, hop):
            e = float(np.mean(mono[s : s + n_clip] ** 2))
            if e > best_e:
                best_e = e
                best_s = s
        seg = st[best_s : best_s + n_clip].copy()
        start_sec = best_s / float(sr)

    fade = min(int(round(0.03 * sr)), len(seg) // 4)
    if fade > 0:
        ramp = np.linspace(0.0, 1.0, fade)[:, None]
        seg[:fade] *= ramp
        seg[-fade:] *= ramp[::-1]
    return seg, start_sec


def _normalize_to_target(st: np.ndarray, sr: int, target_lufs: float = -16.0, ceiling_dbtp: float = -1.0) -> np.ndarray:
    cur_lufs = m2.compute_lufs_bs1770(st, sr)
    gain_db = target_lufs - cur_lufs
    scaled = st * (10.0 ** (gain_db / 20.0))
    tp = m2.compute_true_peak_dbtp(scaled, sr)
    if tp > ceiling_dbtp:
        scaled *= 10.0 ** ((ceiling_dbtp - tp) / 20.0)
    return scaled


def main() -> None:
    parser = argparse.ArgumentParser(description="Build loudness-matched blind listening kit")
    parser.add_argument("--round-a", required=True, type=Path, help="Directory with Round A *_hp.wav files")
    parser.add_argument("--label-a", default="R0", help="Label for Round A")
    parser.add_argument("--round-b", required=True, type=Path, help="Directory with Round B *_hp.wav files")
    parser.add_argument("--label-b", default="R3", help="Label for Round B")
    parser.add_argument("--anchor-dir", type=Path, default=None, help="Optional hidden anchor directory")
    parser.add_argument("--anchor-label", default="ANCHOR", help="Label for hidden anchor")
    parser.add_argument("--out-dir", required=True, type=Path, help="Output directory for randomized clips")
    parser.add_argument("--clip-sec", type=float, default=20.0, help="Clip length in seconds")
    parser.add_argument("--seed", type=int, default=42, help="Random seed for deterministic shuffling")
    parser.add_argument("--songs", nargs="*", default=None, help="Optional subset of song IDs")
    args = parser.parse_args()

    a_files = {p.name[:-7]: p for p in sorted(args.round_a.glob("*_hp.wav"))}
    b_files = {p.name[:-7]: p for p in sorted(args.round_b.glob("*_hp.wav"))}
    common_ids = sorted(set(a_files) & set(b_files))
    if args.songs:
        wanted = set(args.songs)
        common_ids = [sid for sid in common_ids if sid in wanted]
    if not common_ids:
        raise SystemExit(f"No common *_hp.wav songs found between {args.round_a} and {args.round_b}")

    anchor_files: Dict[str, Path] = {}
    if args.anchor_dir:
        anchor_files = {p.name[:-7]: p for p in sorted(args.anchor_dir.glob("*_hp.wav"))}

    items: List[Dict[str, object]] = []
    for sid in common_ids:
        st_a, sr_a = m2.read_wav_stereo_f64(a_files[sid])
        st_b, sr_b = m2.read_wav_stereo_f64(b_files[sid])
        if sr_a != sr_b:
            raise SystemExit(f"Sample rate mismatch for {sid}: {sr_a} vs {sr_b}")
        seg_a, t0_a = _extract_active_window(st_a, sr_a, args.clip_sec)
        seg_b, t0_b = _extract_active_window(st_b, sr_b, args.clip_sec)
        norm_a = _normalize_to_target(seg_a, sr_a)
        norm_b = _normalize_to_target(seg_b, sr_b)
        split = "dev" if sid in m2.DEV_SONG_IDS else ("holdout" if sid in m2.HOLDOUT_SONG_IDS else "other")

        items.append({"song_id": sid, "split": split, "system": args.label_a, "start_sec": round(t0_a, 2), "audio": norm_a, "sr": sr_a})
        items.append({"song_id": sid, "split": split, "system": args.label_b, "start_sec": round(t0_b, 2), "audio": norm_b, "sr": sr_b})

        if sid in anchor_files:
            st_anc, sr_anc = m2.read_wav_stereo_f64(anchor_files[sid])
            seg_anc, t0_anc = _extract_active_window(st_anc, sr_anc, args.clip_sec)
            norm_anc = _normalize_to_target(seg_anc, sr_anc)
            items.append({"song_id": sid, "split": split, "system": args.anchor_label, "start_sec": round(t0_anc, 2), "audio": norm_anc, "sr": sr_anc})

    rng = random.Random(args.seed)
    rng.shuffle(items)

    args.out_dir.mkdir(parents=True, exist_ok=True)
    answer_key = []
    csv_rows = []
    for idx, it in enumerate(items, start=1):
        clip_name = f"clip_{idx:02d}.wav"
        _write_wav_stereo_pcm16(args.out_dir / clip_name, it["audio"], int(it["sr"]))  # type: ignore[arg-type]
        answer_key.append({
            "clip": clip_name,
            "song_id": it["song_id"],
            "split": it["split"],
            "system": it["system"],
            "start_sec": it["start_sec"],
            "lufs": round(m2.compute_lufs_bs1770(it["audio"], int(it["sr"])), 2),  # type: ignore[arg-type]
        })
        csv_rows.append({
            "clip": clip_name,
            "song_id": it["song_id"],
            "listener_id": "",
            "score_0_100": "",
            "notes": "",
        })

    (args.out_dir / "answer_key.json").write_text(json.dumps(answer_key, ensure_ascii=False, indent=2), encoding="utf-8")
    with (args.out_dir / "score_sheet.csv").open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=["clip", "song_id", "listener_id", "score_0_100", "notes"])
        writer.writeheader()
        writer.writerows(csv_rows)

    print(f"Created blind listening kit at {args.out_dir}: {len(items)} clips across {len(common_ids)} songs ({args.label_a} vs {args.label_b}).")


if __name__ == "__main__":
    main()
