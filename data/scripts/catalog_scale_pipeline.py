#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
方向 B1 · 合法曲库规模化一键构建、响度统一与 Rubric v2 硬门槛流水线
执行流程：
1. (--refresh-trims) 重新构建 60 首纯公版/原创曲库 -> Kotlin Gpl1GoldenExportTest 导出全 60 首 GPL1
   -> compute_loudness_trim.py 计算 -16.0 LUFS 逐曲补偿 -> 二次构建写入 catalog.json -> 刷新 GPL1
2. 使用与 Android Oboe 相同的 C++17 AudioEngineCore (`guitar_song_renderer`) 对全部 60 首歌曲
   渲染耳机 (`--speaker 0`) 与外放 (`--speaker 1`) 至临时目录，按 Rubric v2 硬门槛逐曲校验：
   - realtime_allocs == 0, nan_count == 0, clipped_samples == 0
   - hp_true_peak_dbtp <= -1.0, spk_true_peak_dbtp <= -1.0
   - hp_lufs in [-17.0, -15.0], |spk_lufs - hp_lufs| <= 1.2
   - spk_low_drop_db >= 10.0
3. 导出汇总门禁报告至 `docs/direction-b/b1-catalog-gate-report.json`，任何单曲不过即非零退出。
"""

from __future__ import annotations

import argparse
import json
import subprocess
import sys
import tempfile
from collections import Counter
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent.parent
sys.path.insert(0, str(REPO_ROOT / "tools"))
from music_qa import metrics_v2 as m2  # noqa: E402

CATALOG_PATH = REPO_ROOT / "android-app" / "app" / "src" / "main" / "assets" / "catalog.json"
MINIPROGRAM_JS = REPO_ROOT / "miniprogram" / "data" / "seed-catalog.js"
GBANK_PATH = REPO_ROOT / "android-app" / "app" / "src" / "main" / "assets" / "samples" / "guitar_v1.gbank"
GOLDEN_DIR = REPO_ROOT / "android-app" / "app" / "build" / "gpl1-golden"
RENDERER_BIN = Path("/tmp/guitar_engine_host_build/guitar_song_renderer")
REPORT_PATH = REPO_ROOT / "docs" / "direction-b" / "b1-catalog-gate-report.json"


def run_step(cmd: list[str], desc: str) -> None:
    print(f"[B1 Pipeline] {desc} ...")
    subprocess.run(cmd, cwd=str(REPO_ROOT), check=True)


def render_song(gpl_path: Path, wav_path: Path, metrics_path: Path, speaker: int, trim_db: float) -> dict:
    cmd = [
        str(RENDERER_BIN),
        "--gpl1", str(gpl_path),
        "--gbank", str(GBANK_PATH),
        "--out-wav", str(wav_path),
        "--metrics-json", str(metrics_path),
        "--speaker", str(speaker),
        "--timbre", "0",
        "--mute-mask", "0",
        "--master-trim-db", f"{trim_db:.4f}",
    ]
    subprocess.run(cmd, check=True)
    return json.loads(metrics_path.read_text(encoding="utf-8"))


def main() -> None:
    parser = argparse.ArgumentParser(description="B1 60-song legal catalog scaling & Rubric v2 gate pipeline")
    group = parser.add_mutually_exclusive_group(required=True)
    group.add_argument("--refresh-trims", action="store_true", help="Rebuild catalog, recompute trims, then verify all songs")
    group.add_argument("--verify-only", action="store_true", help="Verify existing catalog.json & GPL1 golden plans without regenerating trims")
    args = parser.parse_args()

    if not RENDERER_BIN.is_file():
        raise SystemExit(f"Missing C++ host renderer binary: {RENDERER_BIN}")

    if args.refresh_trims:
        run_step([sys.executable, "data/scripts/build_seed_catalog.py"], "Step 1/4: Build 60-song catalog (pass 1)")
        run_step([sys.executable, "data/scripts/compute_loudness_trim.py"], "Step 2/4: Compute -16 LUFS loudness trims for all 60 songs")
        run_step([sys.executable, "data/scripts/build_seed_catalog.py"], "Step 3/4: Embed refreshed trims into 60-song catalog")
        run_step(
            [
                str(REPO_ROOT / "android-app" / "gradlew"),
                "-p", str(REPO_ROOT / "android-app"),
                "testDebugUnitTest",
                "--tests", "*Gpl1GoldenExportTest*",
                "--offline",
            ],
            "Step 4/4: Re-export all 60 Kotlin GPL1 golden plans",
        )
    else:
        run_step(
            [
                str(REPO_ROOT / "android-app" / "gradlew"),
                "-p", str(REPO_ROOT / "android-app"),
                "testDebugUnitTest",
                "--tests", "*Gpl1GoldenExportTest*",
                "--offline",
            ],
            "Verify-only: Export Kotlin GPL1 golden plans",
        )

    catalog = json.loads(CATALOG_PATH.read_text(encoding="utf-8"))
    songs = catalog["songs"]
    assert len(songs) >= 60, f"Expected >= 60 songs, got {len(songs)}"
    mp_size_kb = MINIPROGRAM_JS.stat().st_size / 1024.0 if MINIPROGRAM_JS.is_file() else 0.0

    cat_counts = Counter(s.get("category", "未知") for s in songs)
    diff_counts = Counter(int(s.get("difficulty", 1)) for s in songs)
    inst_counts = Counter(s.get("instrument", "guitar") for s in songs)

    gate_rows = []
    failures = []

    with tempfile.TemporaryDirectory(prefix="gt_b1_gate_") as tmp_dir:
        tmp = Path(tmp_dir)
        for idx, s in enumerate(songs, 1):
            sid = s["id"]
            gpl_path = GOLDEN_DIR / f"{sid}.gpl1"
            if not gpl_path.is_file():
                raise SystemExit(f"Missing GPL1 golden for {sid}: {gpl_path}")
            trim_db = float(s.get("loudness_trim_db", 0.0))

            hp_wav = tmp / f"{sid}_hp.wav"
            spk_wav = tmp / f"{sid}_spk.wav"
            hp_json = tmp / f"{sid}_hp.json"
            spk_json = tmp / f"{sid}_spk.json"
            cli_hp = render_song(gpl_path, hp_wav, hp_json, speaker=0, trim_db=trim_db)
            cli_spk = render_song(gpl_path, spk_wav, spk_json, speaker=1, trim_db=trim_db)

            hp_st, hp_sr = m2.read_wav_stereo_f64(hp_wav)
            spk_st, spk_sr = m2.read_wav_stereo_f64(spk_wav)
            hp_m = m2.analyze_stereo_and_bands(hp_st, hp_sr)
            spk_m = m2.analyze_stereo_and_bands(spk_st, spk_sr)
            low_drop = round(
                float(hp_m["low_40_150_vs_mid_800_1200_db"]) - float(spk_m["low_40_150_vs_mid_800_1200_db"]),
                2,
            )
            spk_diff = round(abs(float(spk_m["lufs_bs1770"]) - float(hp_m["lufs_bs1770"])), 2)

            checks = {
                "allocs_ok": cli_hp["realtime_allocs"] == 0 and cli_spk["realtime_allocs"] == 0,
                "nan_ok": cli_hp["nan_count"] == 0 and cli_spk["nan_count"] == 0,
                "clip_ok": cli_hp["clipped_samples"] == 0 and cli_spk["clipped_samples"] == 0,
                "hp_tp_ok": hp_m["true_peak_dbtp"] <= -1.0,
                "spk_tp_ok": spk_m["true_peak_dbtp"] <= -1.0,
                "hp_lufs_ok": -17.0 <= hp_m["lufs_bs1770"] <= -15.0,
                "spk_parity_ok": spk_diff <= 1.2,
                "spk_low_drop_ok": low_drop >= 10.0,
            }
            passed = all(checks.values())
            row = {
                "id": sid,
                "category": s.get("category"),
                "instrument": s.get("instrument"),
                "difficulty": s.get("difficulty"),
                "loudness_trim_db": trim_db,
                "hp_lufs": hp_m["lufs_bs1770"],
                "spk_lufs": spk_m["lufs_bs1770"],
                "spk_hp_abs_diff_lu": spk_diff,
                "hp_tp_dbtp": hp_m["true_peak_dbtp"],
                "spk_tp_dbtp": spk_m["true_peak_dbtp"],
                "spk_low_drop_db": low_drop,
                "hp_x_realtime": cli_hp["x_realtime"],
                "passed": passed,
                "checks": checks,
            }
            gate_rows.append(row)
            if not passed:
                failures.append(row)
            print(
                f"  [{idx:02d}/{len(songs):02d}] {sid:<28s} | trim={trim_db:+5.2f} | "
                f"HP={hp_m['lufs_bs1770']:6.2f} SPK={spk_m['lufs_bs1770']:6.2f} | "
                f"TP={hp_m['true_peak_dbtp']:5.2f}/{spk_m['true_peak_dbtp']:5.2f} | "
                f"lowDrop={low_drop:5.2f} dB | {'PASS' if passed else 'FAIL'}"
            )

    hp_lufs_all = [r["hp_lufs"] for r in gate_rows]
    hp_tp_all = [r["hp_tp_dbtp"] for r in gate_rows]
    spk_tp_all = [r["spk_tp_dbtp"] for r in gate_rows]
    report = {
        "total_songs": len(songs),
        "passed_songs": len(gate_rows) - len(failures),
        "failed_songs": len(failures),
        "all_passed": len(failures) == 0,
        "categories": dict(cat_counts),
        "difficulties": {str(k): v for k, v in sorted(diff_counts.items())},
        "instruments": dict(inst_counts),
        "seed_catalog_js_kb": round(mp_size_kb, 1),
        "hp_lufs_min": min(hp_lufs_all),
        "hp_lufs_max": max(hp_lufs_all),
        "catalog_lufs_spread_lu": round(max(hp_lufs_all) - min(hp_lufs_all), 2),
        "max_hp_tp_dbtp": max(hp_tp_all),
        "max_spk_tp_dbtp": max(spk_tp_all),
        "max_spk_hp_diff_lu": max(r["spk_hp_abs_diff_lu"] for r in gate_rows),
        "min_spk_low_drop_db": min(r["spk_low_drop_db"] for r in gate_rows),
        "failures": failures,
        "songs": gate_rows,
    }
    REPORT_PATH.parent.mkdir(parents=True, exist_ok=True)
    REPORT_PATH.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(
        f"\n[B1 GATE SUMMARY] {report['passed_songs']}/{report['total_songs']} PASS | "
        f"spread={report['catalog_lufs_spread_lu']:.2f} LU | "
        f"maxTP={report['max_hp_tp_dbtp']:.2f}/{report['max_spk_tp_dbtp']:.2f} dBTP | "
        f"minLowDrop={report['min_spk_low_drop_db']:.2f} dB | "
        f"seed-catalog.js={report['seed_catalog_js_kb']:.1f} KB"
    )
    if failures:
        raise SystemExit(f"ERROR: {len(failures)} song(s) failed B1 hard gate! See {REPORT_PATH}")


if __name__ == "__main__":
    main()
