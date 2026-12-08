#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
可选高清音色扩展包 (HD V2) 与 1:1 引擎 vs 真人吉他声学基准测试套件
"""

from __future__ import annotations

import json
import math
import struct
import sys
from pathlib import Path

import numpy as np

ROOT_DIR = Path(__file__).resolve().parent.parent.parent
sys.path.insert(0, str(ROOT_DIR / "studio-backend"))
sys.path.insert(0, str(ROOT_DIR / "tools"))

import sample_pack_builder  # noqa: E402
import human_reference_benchmark as hrb  # noqa: E402


def test_gpl1_compiler_and_groove_extractor():
    sr = 48000
    t = np.linspace(0.0, 2.0, sr * 2, endpoint=False, dtype=np.float32)
    # Create loud chord on beat 0 and softer pluck at 1.0s
    human_pcm = (
        0.5 * np.sin(2.0 * math.pi * 220.0 * t) * np.exp(-3.0 * np.maximum(0.0, t - 0.1))
    ).astype(np.float32)
    notes = [
        {"onset_s": 0.10, "offset_s": 0.70, "midi": 45.0, "string": 1},
        {"onset_s": 0.125, "offset_s": 0.75, "midi": 52.0, "string": 2},
        {"onset_s": 1.00, "offset_s": 1.50, "midi": 64.0, "string": 5},
    ]
    gpl = hrb.compile_notes_to_gpl1(notes, duration_s=2.0, bpm=120.0, human_pcm=human_pcm, sr=sr)
    assert len(gpl) == 32 + 3 * 16
    magic, ver, ppq, bpm, bpb, bars, ticks, ev_cnt, ls, le = struct.unpack(hrb.HEADER_FMT, gpl[:32])
    assert magic == hrb.GPL1_MAGIC
    assert ver == 1 and ppq == 960 and bpm == 120 and ev_cnt == 3

    groove = hrb.extract_groove_stats(notes)
    assert groove["note_count"] == 3
    assert groove["chord_event_count"] == 1
    assert 20.0 <= groove["strum_spread_mean_ms"] <= 30.0
    assert groove["legato_overlap_ratio"] > 0.0


def test_acoustic_comparator_distinguishes_match_vs_mismatch():
    sr = 48000
    t = np.linspace(0.0, 1.5, int(sr * 1.5), endpoint=False)
    ref = (
        0.5 * np.sin(2.0 * math.pi * 196.0 * t)
        + 0.3 * np.sin(2.0 * math.pi * 392.0 * t)
        + 0.18 * np.sin(2.0 * math.pi * 1176.0 * t)
    ) * np.exp(-2.2 * t)
    same = hrb.compute_acoustic_comparison(ref.astype(np.float32), ref.astype(np.float32), sr=sr)
    assert same["acoustic_stat_similarity_score"] >= 99.0
    assert same["human_proximity_score"] >= 99.0
    assert same["ltas_mae_db"] <= 0.05

    bright_altered = (0.4 * np.sin(2.0 * math.pi * 3800.0 * t) * np.exp(-8.0 * t)).astype(np.float32)
    diff = hrb.compute_acoustic_comparison(ref.astype(np.float32), bright_altered, sr=sr)
    assert diff["acoustic_stat_similarity_score"] < 70.0
    assert diff["human_proximity_score"] < 70.0
    assert diff["ltas_mae_db"] > 5.0


def test_hd_gbank_v2_integrity_if_built():
    hd_gbank = ROOT_DIR / "studio-backend" / "generated_packs" / "guitar_hd_v2.gbank"
    hd_manifest = ROOT_DIR / "studio-backend" / "generated_packs" / "MANIFEST_HD.json"
    if not hd_gbank.exists():
        # Skip gracefully if running in CI without local HD pack artifact
        return
    blob = hd_gbank.read_bytes()
    assert 13 * 1024 * 1024 <= len(blob) <= 26 * 1024 * 1024
    unpacked = sample_pack_builder.unpack_gbank_v1(blob)
    assert unpacked["entry_count"] >= 200
    assert unpacked["codec"] == sample_pack_builder.GBANK_CODEC_IMA_ADPCM

    man = json.loads(hd_manifest.read_text(encoding="utf-8"))
    ok, errs = sample_pack_builder.audit_manifest_licenses(
        man["entries"], max_pitch_shift_semitones=2.5, enforce_provenance=True
    )
    assert ok, f"HD license audit failed: {errs}"
