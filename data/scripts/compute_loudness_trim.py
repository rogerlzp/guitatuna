#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Compute per-song master loudness trim (dB) so all 18 catalog songs converge to
-16.0 LUFS (strict ITU-R BS.1770-4) through the finalized C++17 mastering chain.
"""

from __future__ import annotations

import json
import subprocess
import sys
import tempfile
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent.parent
sys.path.insert(0, str(REPO_ROOT / "tools"))
from music_qa import metrics_v2 as m2  # noqa: E402

CATALOG_PATH = REPO_ROOT / "android-app" / "app" / "src" / "main" / "assets" / "catalog.json"
GBANK_PATH = REPO_ROOT / "android-app" / "app" / "src" / "main" / "assets" / "samples" / "guitar_v1.gbank"
GOLDEN_DIR = REPO_ROOT / "android-app" / "app" / "build" / "gpl1-golden"
RENDERER_BIN = Path("/tmp/guitar_engine_host_build/guitar_song_renderer")
OUT_TRIMS_PATH = REPO_ROOT / "data" / "catalog" / "loudness_trims.json"

TARGET_LUFS = -16.0
MAX_ABS_TRIM_DB = 6.0


def render_and_measure_lufs(gpl_path: Path, trim_db: float, wav_path: Path) -> float:
    cmd = [
        str(RENDERER_BIN),
        "--gpl1", str(gpl_path),
        "--gbank", str(GBANK_PATH),
        "--out-wav", str(wav_path),
        "--speaker", "0",
        "--timbre", "0",
        "--mute-mask", "0",
        "--master-trim-db", f"{trim_db:.4f}",
    ]
    subprocess.run(cmd, check=True)
    st, sr = m2.read_wav_stereo_f64(wav_path)
    return m2.compute_lufs_bs1770(st, sr)


def main() -> None:
    if not RENDERER_BIN.exists():
        raise SystemExit(f"Missing renderer binary: {RENDERER_BIN}")

    # Refresh Kotlin-compiled GPL1 golden plans before measuring loudness
    subprocess.run(
        [
            str(REPO_ROOT / "android-app" / "gradlew"),
            "-p", str(REPO_ROOT / "android-app"),
            "testDebugUnitTest",
            "--tests", "*Gpl1GoldenExportTest*",
            "--offline",
        ],
        check=True,
    )

    catalog = json.loads(CATALOG_PATH.read_text(encoding="utf-8"))
    trims: dict[str, float] = {}
    hit_limit = []

    with tempfile.TemporaryDirectory(prefix="gt_loudness_") as tmp_dir:
        tmp = Path(tmp_dir)
        for song in catalog["songs"]:
            sid = song["id"]
            gpl_path = GOLDEN_DIR / f"{sid}.gpl1"
            if not gpl_path.is_file():
                raise SystemExit(f"Missing GPL1 golden: {gpl_path}")
            wav_path = tmp / f"{sid}.wav"

            # Iteration 1
            lufs0 = render_and_measure_lufs(gpl_path, 0.0, wav_path)
            trim1 = m2.clamp(TARGET_LUFS - lufs0, -MAX_ABS_TRIM_DB, MAX_ABS_TRIM_DB)

            # Iteration 2 (accounts for non-linear compressor/limiter response)
            lufs1 = render_and_measure_lufs(gpl_path, trim1, wav_path)
            trim2 = m2.clamp(trim1 + (TARGET_LUFS - lufs1), -MAX_ABS_TRIM_DB, MAX_ABS_TRIM_DB)
            lufs2 = render_and_measure_lufs(gpl_path, trim2, wav_path)

            if abs(trim2) >= MAX_ABS_TRIM_DB - 0.01:
                hit_limit.append((sid, trim2, lufs2))

            trims[sid] = round(trim2, 2)
            print(f"  - {sid:<24}: lufs0={lufs0:6.2f} -> trim={trims[sid]:+5.2f} dB -> final={lufs2:6.2f} LUFS")

    OUT_TRIMS_PATH.write_text(json.dumps(dict(sorted(trims.items())), ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"Wrote {len(trims)} loudness trims to {OUT_TRIMS_PATH}")
    if hit_limit:
        raise SystemExit(f"ERROR: Songs hit +/-{MAX_ABS_TRIM_DB} dB trim boundary: {hit_limit}")


if __name__ == "__main__":
    main()
