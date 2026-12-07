#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
7 Canary Tests for Rubric v2.
All signals are synthesized deterministically with numpy (no external C++ renderer needed).
Every defect canary MUST trigger a clear penalty or hard-gate failure, and clean controls MUST pass.
"""

from __future__ import annotations

import math
import sys
from pathlib import Path

import numpy as np

TOOLS_DIR = Path(__file__).resolve().parent.parent.parent
if str(TOOLS_DIR) not in sys.path:
    sys.path.insert(0, str(TOOLS_DIR))

from music_qa import metrics_v2 as m2  # noqa: E402

SR = m2.SR

CHORDS_CHROMA = {
    "C": [1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0],   # C, E, G
    "Am": [1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0],  # A, C, E
}


def _synth_chord_transition(keep_g_in_am: bool, cut_e_in_am: bool) -> np.ndarray:
    """Synthesize a 3.0s C -> Am transition at t=1.5s."""
    n = 3 * SR
    t = np.arange(n, dtype=np.float64) / SR
    tc = 1.5
    # C chord tones: C4=261.63, E4=329.63, G4=392.00
    # Am chord tones: A3=220.00, C4=261.63, E4=329.63
    c4 = 0.30 * np.sin(2.0 * np.pi * 261.6256 * t)
    e4 = 0.30 * np.sin(2.0 * np.pi * 329.6276 * t)
    g4 = 0.30 * np.sin(2.0 * np.pi * 391.9954 * t)
    a3 = 0.30 * np.sin(2.0 * np.pi * 220.0000 * t)

    pre = t < tc
    post = t >= tc
    sig = np.zeros(n, dtype=np.float64)

    # Pre-transition C major
    sig[pre] += c4[pre] + e4[pre] + g4[pre]

    # Post-transition Am (softer new chord vs loud bleeding G from previous C chord)
    sig[post] += 0.22 * (a3[post] / 0.30 + c4[post] / 0.30)
    if not cut_e_in_am:
        sig[post] += 0.22 * (e4[post] / 0.30)
    if keep_g_in_am:
        sig[post] += 0.38 * (g4[post] / 0.30)
    return np.column_stack([sig, sig])


def test_canary_1_cross_chord_bleed() -> None:
    """Canary 1: Keeping G (non-common tone) after C->Am must trigger dissonant bleed > 0.30 & Dim 6 drop."""
    clean = _synth_chord_transition(keep_g_in_am=False, cut_e_in_am=False)
    bleed = _synth_chord_transition(keep_g_in_am=True, cut_e_in_am=False)
    trans = [(1.5, "C", "Am")]

    m_clean = m2.analyze_chord_transitions_audio(clean, SR, trans, CHORDS_CHROMA)
    m_bleed = m2.analyze_chord_transitions_audio(bleed, SR, trans, CHORDS_CHROMA)

    assert m_bleed["median_dissonant_ratio"] > 0.30, m_bleed
    assert m_clean["median_dissonant_ratio"] < 0.05, m_clean
    s_clean = m2.score_dim6_harmony(m_clean, True)
    s_bleed = m2.score_dim6_harmony(m_bleed, True)
    assert s_bleed < s_clean - 3.0, (s_clean, s_bleed)


def test_canary_2_hard_cutoff_common_tone() -> None:
    """Canary 2: Cutting common tone E at C->Am must cause > 20 dB drop & Dim 6 penalty."""
    clean = _synth_chord_transition(keep_g_in_am=False, cut_e_in_am=False)
    # Keep C4 silent in post too? E is 50% of common_pcs={C,E}; cutting both C and E tests full common drop,
    # or test single-common-tone transition where E is the ONLY common tone (e.g. G -> Em? No, C->Em has E,G; C->Am has C,E).
    # Let's use E-only common transition G->Am? No, G->Em has G,B. E->Am has E!
    chords = {
        "E": [0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 1.0],   # E, G#, B
        "Am": [1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0],  # A, C, E
    }
    n = 3 * SR
    t = np.arange(n, dtype=np.float64) / SR
    tc = 1.5
    e4 = 0.4 * np.sin(2.0 * np.pi * 329.6276 * t)
    gs4 = 0.3 * np.sin(2.0 * np.pi * 415.3047 * t)
    b4 = 0.3 * np.sin(2.0 * np.pi * 493.8833 * t)
    a3 = 0.3 * np.sin(2.0 * np.pi * 220.0 * t)
    c4 = 0.3 * np.sin(2.0 * np.pi * 261.6256 * t)

    pre = t < tc
    post = t >= tc
    sig_cut = np.zeros(n, dtype=np.float64)
    sig_cut[pre] = e4[pre] + gs4[pre] + b4[pre]
    sig_cut[post] = a3[post] + c4[post]  # E cut hard at tc!

    sig_ok = sig_cut.copy()
    sig_ok[post] += e4[post]

    m_ok = m2.analyze_chord_transitions_audio(np.column_stack([sig_ok, sig_ok]), SR, [(tc, "E", "Am")], chords)
    m_cut = m2.analyze_chord_transitions_audio(np.column_stack([sig_cut, sig_cut]), SR, [(tc, "E", "Am")], chords)

    assert m_cut["median_common_drop_db"] > 20.0, m_cut
    assert m_cut["common_tone_retain_rate"] == 0.0, m_cut
    assert m_ok["common_tone_retain_rate"] == 1.0, m_ok
    assert m2.score_dim6_harmony(m_cut, True) <= m2.score_dim6_harmony(m_ok, True) - 5.0


def test_canary_3_true_peak_intersample() -> None:
    """Canary 3: sr/4 sine at 45 deg phase has sample peak -0.5 dBFS but true peak > 0 dBTP -> hard gate fail."""
    n = SR
    k = np.arange(n, dtype=np.float64)
    amp = math.sqrt(2.0) * (10.0 ** (-0.5 / 20.0))  # sample values = +-amp/sqrt(2) = -0.5 dBFS
    x = amp * np.sin(0.5 * np.pi * k + math.pi / 4.0)
    st = np.column_stack([x, x])

    sample_peak_dbfs = 20.0 * np.log10(np.max(np.abs(st)))
    tp_dbtp = m2.compute_true_peak_dbtp(st, SR)

    assert -0.55 < sample_peak_dbfs < -0.45, sample_peak_dbfs
    assert tp_dbtp > 0.0, tp_dbtp

    cli_ok = {"realtime_allocs": 0, "nan_count": 0, "clipped_samples": 0}
    gates = m2.evaluate_hard_gates(cli_ok, cli_ok, tp_dbtp, -3.0)
    assert not gates["true_peak_ok"]
    assert not gates["passed"]


def test_canary_4_ebu_tech_3341_loudness_calibration() -> None:
    """Canary 4: EBU Tech 3341 1 kHz stereo sine at -23.0 dBFS peak must measure -23.0 +/- 0.1 LUFS."""
    t = np.arange(3 * SR, dtype=np.float64) / SR
    amp = 10.0 ** (-23.0 / 20.0)
    x = amp * np.sin(2.0 * np.pi * 1000.0 * t)
    st = np.column_stack([x, x])
    lufs = m2.compute_lufs_bs1770(st, SR)
    assert abs(lufs - (-23.0)) <= 0.1, f"Expected -23.0 +/- 0.1 LUFS, got {lufs}"


def test_canary_5_discrete_echo_in_impulse_response() -> None:
    """Canary 5: -10 dB discrete slapback at lag=512 samples must fail Dim 8 echo check."""
    n = SR
    ir_clean = np.zeros((n, 2), dtype=np.float64)
    ir_clean[0, :] = 0.5
    rng = np.random.default_rng(7)
    t = np.arange(n, dtype=np.float64) / SR
    diffuse = rng.normal(0.0, 0.004, size=(n, 2)) * np.exp(-t / 0.12)[:, None]
    ir_clean[200:, :] += diffuse[200:, :]

    ir_echo = ir_clean.copy()
    ir_echo[512, :] += 0.5 * (10.0 ** (-10.0 / 20.0))

    m_clean = m2.analyze_impulse_response(ir_clean, SR)
    m_echo = m2.analyze_impulse_response(ir_echo, SR)

    assert m_echo["discrete_echo_db"] > -12.0, m_echo
    assert m_clean["discrete_echo_db"] < -20.0, m_clean
    assert m2.score_dim8_chamber(m_echo) < m2.score_dim8_chamber(m_clean) - 3.5


def test_canary_6_sustain_discontinuity_step() -> None:
    """Canary 6: Sudden 4 dB amplitude drop at 1.5s in decaying E2 tone must be caught by Dim 1."""
    t = np.arange(6 * SR, dtype=np.float64) / SR
    clean = 0.5 * np.sin(2.0 * np.pi * 82.41 * t) * np.exp(-t / 3.0)
    stepped = clean.copy()
    stepped[int(1.5 * SR) :] *= 10.0 ** (-4.0 / 20.0)

    r_clean = m2.analyze_sustain_note(clean, SR, 6.0)
    r_step = m2.analyze_sustain_note(stepped, SR, 6.0)

    assert r_clean["max_step_db"] <= 0.5, r_clean
    assert r_step["max_step_db"] >= 3.5, r_step
    assert r_clean["t30_sec"] >= 2.5, r_clean

    s_clean = m2.score_dim1_timbre_sustain([{"midi": 40, **r_clean}], 100.0)
    s_step = m2.score_dim1_timbre_sustain([{"midi": 40, **r_step}], 100.0)
    assert s_clean == 16.0
    assert s_step <= s_clean - 4.0


def test_canary_7_clean_control_scores_full() -> None:
    """Canary 7: Clean synthetic full-song signals must pass hard gates and achieve near-full Rubric v2."""
    n = 6 * SR
    t = np.arange(n, dtype=np.float64) / SR

    # Clean stereo mix ~ -16 LUFS, true peak <= -2.0 dBTP, uncorrelated hi-band stereo, dynamic envelope
    rng = np.random.default_rng(11)
    env = 0.6 + 0.4 * np.sin(2.0 * np.pi * 0.25 * t)
    base_l = 0.5 * np.sin(2.0 * np.pi * 100.0 * t) + np.sin(2.0 * np.pi * 440.0 * t) + 0.4 * np.sin(2.0 * np.pi * 1100.0 * t)
    base_r = 0.5 * np.sin(2.0 * np.pi * 100.0 * t) + np.sin(2.0 * np.pi * 440.0 * t) + 0.4 * np.sin(2.0 * np.pi * 1100.0 * t + 0.8)
    hp_st = np.column_stack([base_l, base_r]) * env[:, None]
    # Scale hp_st to exactly -16.0 LUFS
    cur_lufs = m2.compute_lufs_bs1770(hp_st, SR)
    hp_st *= 10.0 ** ((-16.0 - cur_lufs) / 20.0)

    # Speaker signal: attenuated low end (<180Hz) while matching mid/overall LUFS
    spk_l = 0.05 * np.sin(2.0 * np.pi * 100.0 * t) + 0.95 * np.sin(2.0 * np.pi * 1100.0 * t) + 0.35 * np.sin(2.0 * np.pi * 2400.0 * t)
    spk_r = 0.05 * np.sin(2.0 * np.pi * 100.0 * t) + 0.95 * np.sin(2.0 * np.pi * 1100.0 * t + 0.8) + 0.35 * np.sin(2.0 * np.pi * 2400.0 * t + 0.5)
    spk_st = np.column_stack([spk_l, spk_r]) * env[:, None]
    spk_st *= 10.0 ** ((-16.0 - m2.compute_lufs_bs1770(spk_st, SR)) / 20.0)

    hp_m = m2.analyze_stereo_and_bands(hp_st, SR)
    spk_m = m2.analyze_stereo_and_bands(spk_st, SR)
    # Adjust lra for clean synthetic control check
    hp_m["lra_lu"] = 6.5

    stems_m = {
        "lead": {"active_rms_db": -18.0},
        "guitar": {"active_rms_db": -21.0},
        "bass": {"active_rms_db": -23.0, "low180_side_db": -90.0},
        "drums": {"low180_side_db": -90.0, "side_mid_db": -16.0},
    }
    probe_notes = [
        {"midi": 40, "t30_sec": 3.0, "max_step_db": 0.2},
        {"midi": 64, "t30_sec": 2.2, "max_step_db": 0.2},
        {"midi": 76, "t30_sec": 1.4, "max_step_db": 0.2},
    ]
    chord_m = {
        "median_dissonant_ratio": 0.02,
        "p90_dissonant_ratio": 0.05,
        "common_tone_retain_rate": 1.0,
    }
    ir_m = {"fr_dev_std_db": 1.2, "discrete_echo_db": -96.0}
    events = [
        {"tick": 0, "stem": 0, "articulation": 0, "string_channel": 8, "midi_note": 76, "velocity": 95, "drum_type": 0},
        {"tick": 0, "stem": 1, "articulation": 0, "string_channel": 2, "midi_note": 60, "velocity": 72, "drum_type": 0},
        {"tick": 960, "stem": 0, "articulation": 0, "string_channel": 8, "midi_note": 79, "velocity": 112, "drum_type": 0},
        {"tick": 960, "stem": 1, "articulation": 0, "string_channel": 2, "midi_note": 64, "velocity": 56, "drum_type": 0},
        {"tick": 0, "stem": 3, "articulation": 0, "string_channel": 0, "midi_note": 0, "velocity": 110, "drum_type": 1},
        {"tick": 480, "stem": 3, "articulation": 0, "string_channel": 0, "midi_note": 0, "velocity": 70, "drum_type": 3},
        {"tick": 960, "stem": 3, "articulation": 0, "string_channel": 0, "midi_note": 0, "velocity": 100, "drum_type": 2},
        {"tick": 1440, "stem": 3, "articulation": 0, "string_channel": 0, "midi_note": 0, "velocity": 85, "drum_type": 9},
    ]
    cli_ok = {"realtime_allocs": 0, "nan_count": 0, "clipped_samples": 0}
    song = {"id": "canary_clean", "prefer_nylon": False}
    res = m2.score_song_v2(
        song=song,
        events=events,
        hp_m=hp_m,
        spk_m=spk_m,
        stems_m=stems_m,
        probe_notes=probe_notes,
        sample_zone_hit_pct=100.0,
        chord_audio_m=chord_m,
        ir_m=ir_m,
        tab_lead_parity_ok=True,
        cli_hp=cli_ok,
        cli_spk=cli_ok,
    )
    assert res["hard_gates"]["passed"], res["hard_gates"]
    assert res["total_100"] >= 95.0, res
