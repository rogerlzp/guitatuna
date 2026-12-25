#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Unit tests for tools/audio_suite_comparator.py."""

import json
import math
import zipfile
from pathlib import Path

import numpy as np
import pytest

import sys
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import audio_suite_comparator as cmp_mod


def _synth_guitarish(freq: float, sr: int = 48000, dur: float = 1.6, lead_sil: float = 0.0) -> np.ndarray:
    n = int(dur * sr)
    t = np.arange(n, dtype=np.float64) / sr
    env = (1.0 - np.exp(-t / 0.004)) * np.exp(-t / 0.62)
    sig = (
        1.00 * np.sin(2 * math.pi * freq * t)
        + 0.52 * np.sin(2 * math.pi * 2 * freq * t)
        + 0.28 * np.sin(2 * math.pi * 3 * freq * t)
        + 0.14 * np.sin(2 * math.pi * 4 * freq * t)
        + 0.07 * np.sin(2 * math.pi * 5 * freq * t)
    ) * env
    sig = (sig / np.max(np.abs(sig)) * 0.55).astype(np.float32)
    if lead_sil > 0:
        sig = np.concatenate([np.zeros(int(lead_sil * sr), dtype=np.float32), sig])
    return sig


def test_identical_signal_scores_near_100():
    item = {"id": "steel_A2_med", "kind": "pluck", "freq_hz": 110.0, "midi": 45, "note_name": "A2"}
    sig = _synth_guitarish(110.0)
    res, ab = cmp_mod.compare_pair(item, sig, sig, 48000, "clean")
    assert res["similarity_score"] >= 97.0
    assert abs(res["f0_error_cents"]) < 1.0
    assert res["harmonic_cosine"] >= 0.995
    assert res["ltas_mae_db"] < 0.3
    assert len(ab) > len(sig) * 2


def test_pitch_error_detection_is_accurate():
    item = {"id": "steel_E3_med", "kind": "pluck", "freq_hz": 164.81, "midi": 52, "note_name": "E3"}
    ref = _synth_guitarish(164.81, lead_sil=0.4)
    sharp_app = _synth_guitarish(164.81 * (2 ** (22.0 / 1200.0)))
    res, _ = cmp_mod.compare_pair(item, sharp_app, ref, 48000, "pitch_test")
    assert res["f0_error_cents"] == pytest.approx(22.0, abs=2.5)


def test_noise_robustness_under_20db_and_10db_room_noise():
    item = {"id": "steel_A2_med", "kind": "pluck", "freq_hz": 110.0, "midi": 45, "note_name": "A2"}
    app_sig = _synth_guitarish(110.0)
    rows = cmp_mod.run_noise_stress_test(item, app_sig)
    by_lbl = {r["snr_level"]: r for r in rows}

    # Even under 10 dB living-room colored noise + 60/120 Hz hum, pitch and harmonics hold rock solid
    assert abs(by_lbl["10 dB (Living Room)"]["f0_error_cents"]) < 3.0
    assert by_lbl["10 dB (Living Room)"]["harmonic_cosine"] >= 0.95
    assert by_lbl["20 dB (Bedroom)"]["similarity_score"] >= 90.0


def test_zip_suite_and_direct_ref_matching(tmp_path: Path):
    app_zip = tmp_path / "suite.zip"
    ref_dir = tmp_path / "refs"
    out_dir = tmp_path / "out"
    ref_dir.mkdir()

    a2_wav = tmp_path / "steel_A2_med.wav"
    cmp_mod.write_wav_mono_pcm16(a2_wav, _synth_guitarish(110.0), 48000)
    ref_a2 = ref_dir / "steel_A2_med.wav"
    cmp_mod.write_wav_mono_pcm16(ref_a2, _synth_guitarish(110.0, lead_sil=0.5), 48000)

    manifest = {
        "schema_version": 1,
        "app_version": "test",
        "backend": "unit",
        "total_items": 1,
        "items": [{
            "id": "steel_A2_med",
            "category": "steel_open",
            "kind": "pluck",
            "note_name": "A2",
            "midi": 45,
            "freq_hz": 110.0,
            "velocity_label": "med",
            "wav_path": "wavs/steel_A2_med.wav",
        }],
    }
    with zipfile.ZipFile(app_zip, "w") as zf:
        zf.write(a2_wav, arcname="wavs/steel_A2_med.wav")
        zf.writestr("manifest.json", json.dumps(manifest))

    import subprocess
    subprocess.check_call([
        sys.executable,
        str(Path(__file__).resolve().parents[1] / "audio_suite_comparator.py"),
        "--app-suite", str(app_zip),
        "--ref-dir", str(ref_dir),
        "--out-dir", str(out_dir),
        "--noise-stress-test",
    ])
    report = json.loads((out_dir / "comparison_report.json").read_text(encoding="utf-8"))
    assert report["summary"]["matched_count"] == 1
    assert report["results"][0]["similarity_score"] >= 95.0
    assert (out_dir / "comparison_report.html").exists()
    assert (out_dir / "comparison_report.md").exists()
    assert (out_dir / "ab_audition" / "steel_A2_med_ref_vs_app.wav").exists()
