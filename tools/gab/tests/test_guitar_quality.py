from __future__ import annotations

import math
import sys
from pathlib import Path

import numpy as np
import pytest
from scipy.io import wavfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import guitar_quality as gq  # noqa: E402


# ---------------------------------------------------------------------------
# Synthetic fixtures
# ---------------------------------------------------------------------------
def _tone(frequency: float = 220.0, sample_rate: int = 48000, duration: float = 1.2,
          decay_tau: float = 0.85, inharm_b: float = 0.0) -> np.ndarray:
    t = np.arange(int(sample_rate * duration), dtype=np.float64) / sample_rate
    attack = np.clip(t / 0.015, 0.0, 1.0)
    decay = np.exp(-t / decay_tau)
    signal = np.zeros_like(t)
    for harmonic, amplitude, phase in ((1, 1.0, 0.0), (2, 0.38, 0.17), (3, 0.16, 0.31), (4, 0.07, 0.53)):
        stretched = frequency * harmonic * math.sqrt(1.0 + inharm_b * harmonic * harmonic)
        signal += amplitude * np.sin(2.0 * np.pi * stretched * t + phase)
    return (0.42 * attack * decay * signal).astype(np.float32)


def _chord(sample_rate: int = 48000, duration: float = 1.2) -> tuple[np.ndarray, list[float]]:
    t = np.arange(int(sample_rate * duration), dtype=np.float64) / sample_rate
    frequencies = [130.8128, 164.8138, 195.9977]  # C3-E3-G3
    attack = np.clip(t / 0.02, 0.0, 1.0)
    decay = np.exp(-t / 1.0)
    signal = np.zeros_like(t)
    for index, frequency in enumerate(frequencies):
        for harmonic, amplitude in ((1, 1.0), (2, 0.42), (3, 0.18), (4, 0.08)):
            signal += amplitude * np.sin(2.0 * np.pi * frequency * harmonic * t + index * 0.11)
    signal = signal / 3.0 * attack * decay * 0.35
    return signal.astype(np.float32), frequencies


def _write(path: Path, audio: np.ndarray, sample_rate: int = 48000) -> None:
    pcm = np.clip(audio, -1.0, 1.0)
    wavfile.write(str(path), sample_rate, np.asarray(pcm * 32767.0, dtype=np.int16))


# ---------------------------------------------------------------------------
# Core monophonic contract (ported from the original module)
# ---------------------------------------------------------------------------
def test_analyze_audio_reports_valid_monophonic_metrics() -> None:
    sr = 48000
    metrics = gq.analyze_audio(sr, _tone())
    assert metrics.sample_rate == sr
    assert 1.0 < metrics.duration_seconds < 2.0
    assert metrics.peak > 0.1
    assert 65.0 <= metrics.fundamental_hz <= 1300.0
    assert metrics.spectral_centroid_hz > metrics.fundamental_hz
    assert metrics.decay_slope_db_per_second < 0.0
    assert metrics.clipped_sample_ratio == 0.0


def test_identical_wav_pair_has_zero_deltas(tmp_path: Path) -> None:
    audio = _tone()
    reference = tmp_path / "reference.wav"
    candidate = tmp_path / "candidate.wav"
    _write(reference, audio)
    _write(candidate, audio.copy())

    report = gq.compare_wav_files(reference, candidate)
    comparison = report["comparison"]
    assert report["classification"] == "SYNTHETIC_OR_REFERENCE_WAV_PAIR_ANALYSIS"
    assert abs(comparison["fundamental_error_cents"]) < 1e-6
    assert abs(comparison["onset_delta_ms"]) < 1e-9
    assert abs(comparison["spectral_centroid_delta_hz"]) < 1e-9
    assert abs(comparison["decay_slope_delta_db_per_second"]) < 1e-9
    assert comparison["mean_log_spectral_distance_db"] < 1e-6


def test_sample_rate_mismatch_is_rejected(tmp_path: Path) -> None:
    reference = tmp_path / "reference.wav"
    candidate = tmp_path / "candidate.wav"
    _write(reference, _tone(sample_rate=48000), 48000)
    _write(candidate, _tone(sample_rate=44100), 44100)
    with pytest.raises(ValueError, match="Sample-rate mismatch"):
        gq.compare_wav_files(reference, candidate)


def test_silent_wav_is_rejected(tmp_path: Path) -> None:
    path = tmp_path / "silent.wav"
    wavfile.write(str(path), 48000, np.zeros(48000, dtype=np.int16))
    with pytest.raises(ValueError, match="silent"):
        gq.load_wav(path)


# ---------------------------------------------------------------------------
# W2-02-C extensions
# ---------------------------------------------------------------------------
def test_attack_metrics_are_bounded_and_present() -> None:
    metrics = gq.analyze_audio(48000, _tone())
    assert metrics.attack_time_ms is not None and 0.0 <= metrics.attack_time_ms <= 60.0
    assert metrics.peak_time_ms is not None and metrics.peak_time_ms >= 0.0
    assert metrics.spectral_flux_mean is not None and metrics.spectral_flux_mean >= 0.0
    assert metrics.centroid_mean_hz is not None and metrics.centroid_mean_hz > 0.0

    profile = gq.measure_audio(48000, _tone())
    assert len(profile["trajectories"]["attack.centroid_trajectory_hz"]) > 3
    assert len(profile["trajectories"]["attack.energy_envelope_db"]) > 3


def test_decay_metrics_report_slope_and_reverb_times() -> None:
    metrics = gq.analyze_audio(48000, _tone(duration=3.0, decay_tau=0.5))
    assert metrics.decay_slope_db_per_second < 0.0
    low, mid, high = metrics.band_slopes_db_per_second
    assert low is not None and mid is not None and high is not None
    assert all(s < 0.0 for s in (low, mid, high))
    assert metrics.tail_level_dbfs is not None and metrics.tail_level_dbfs < -40.0
    assert metrics.t30_seconds is not None and metrics.t30_seconds > 0.0
    if metrics.t20_seconds is not None:
        assert metrics.t20_seconds > 0.0


def test_inharmonicity_distinguishes_stiff_from_ideal_string() -> None:
    pure = gq.analyze_audio(48000, _tone(inharm_b=0.0))
    stiff = gq.analyze_audio(48000, _tone(inharm_b=2e-4))
    assert pure.inharmonicity_b is not None and stiff.inharmonicity_b is not None
    assert abs(pure.inharmonicity_b) < 1e-4
    assert stiff.inharmonicity_b > pure.inharmonicity_b
    assert stiff.harmonic_deviation_mean_abs_cents > 0.0


def test_timbre_distance_records_method_and_is_small_for_identical_signals() -> None:
    audio = _tone()
    distance = gq.timbre_distance(audio, audio.copy(), 48000)
    assert "onset" in distance["alignment"]
    assert "RMS" in distance["loudness_normalization"]
    assert distance["mean_log_spectral_distance_db"] < 1e-6
    assert distance["octave_band_delta_db"]["mean_abs_delta_db"] < 1e-6
    assert distance["mel_band_delta_db"]["mean_abs_delta_db"] < 1e-6
    assert distance["erb_band_delta_db"]["mean_abs_delta_db"] < 1e-6


def test_timbre_distance_grows_when_spectrum_changes() -> None:
    reference = _tone(frequency=220.0)
    brighter = _tone(frequency=220.0)  # same envelope, different timbre via extra HF energy
    t = np.arange(brighter.size, dtype=np.float64) / 48000
    brighter = (brighter + 0.15 * np.sin(2.0 * np.pi * 3000.0 * t)).astype(np.float32)
    distance = gq.timbre_distance(reference, brighter, 48000)
    assert distance["octave_band_delta_db"]["mean_abs_delta_db"] > 0.5
    assert distance["erb_band_delta_db"]["mean_abs_delta_db"] > 0.5


# ---------------------------------------------------------------------------
# Chord / polyphony
# ---------------------------------------------------------------------------
def test_chord_analysis_finds_reference_conditioned_notes() -> None:
    audio, expected = _chord()
    result = gq.analyze_chord_audio(48000, audio, expected)
    assert result["classification"] == "REFERENCE_CONDITIONED_CHORD_DIAGNOSTIC"
    assert result["expected_note_count"] == 3
    assert result["detected_note_count"] == 3
    assert result["coverage_ratio"] == 1.0
    assert result["max_absolute_cents_error"] < 3.0
    polyphony = result["polyphony"]
    assert polyphony["prominent_peak_count"] > 0
    assert 0.0 <= polyphony["harmonic_purity"] <= 1.0
    assert 0.0 <= polyphony["string_coupling_index"] <= 1.0


def test_chord_analysis_rejects_empty_expected_notes() -> None:
    with pytest.raises(ValueError, match="expected_frequencies"):
        gq.analyze_chord_audio(48000, _tone(), [])


def test_condition_matrix_stratifies_register_intensity_and_articulation(tmp_path: Path) -> None:
    low = tmp_path / "low_soft.wav"
    high = tmp_path / "high_hard.wav"
    _write(low, _tone(110.0))
    _write(high, _tone(440.0))
    report = gq.analyze_condition_matrix([
        {"path": low, "register": "low", "intensity": "soft", "articulation": "finger", "expected_f0_hz": 110.0},
        {"path": high, "register": "high", "intensity": "hard", "articulation": "pick", "expected_f0_hz": 440.0},
    ])
    assert report["classification"] == "BATCH_CONDITION_MATRIX_ANALYSIS"
    assert report["item_count"] == 2
    assert len(report["groups"]) == 2
    assert all(abs(row["metrics"]["f0_error_cents"]) < 2.0 for row in report["items"])


# ---------------------------------------------------------------------------
# Machine-readable report
# ---------------------------------------------------------------------------
def test_report_reports_distributions_and_failing_samples(tmp_path: Path) -> None:
    audio = _tone()
    ref = tmp_path / "ref.wav"
    good = tmp_path / "good.wav"
    _write(ref, audio)
    _write(good, audio.copy())

    items = [
        {"id": "pair_ok", "reference": ref, "candidate": good},
        {"id": "note_ok", "path": good, "register": "mid", "intensity": "mid",
         "articulation": "pick", "expected_f0_hz": 220.0},
        {"id": "note_bad", "path": good, "expected_f0_hz": 330.0},
    ]
    thresholds = {
        "pitch.fundamental_error_cents": {"max_abs": 1.0},
        "pitch.f0_error_cents_vs_expected": {"max_abs": 5.0},
    }
    report = gq.evaluate_dataset(items, dataset_version="fixture-v1", thresholds=thresholds)

    assert report["classification"] == "GAB_ACOUSTIC_EVALUATION_REPORT"
    assert report["dataset_version"] == "fixture-v1"
    assert report["sample_count"] == 3
    assert report["ok_count"] == 3 and report["error_count"] == 0
    assert "scoring_policy" in report

    block = report["metrics"]["pitch.fundamental_error_cents"]
    assert block["n"] == 1 and block["unit"] == "cents"
    assert "ci95_low" in block and "ci95_high" in block
    assert block["failures"] == []

    bad = report["metrics"]["pitch.f0_error_cents_vs_expected"]
    assert bad["n"] == 2
    assert bad["failures"] == ["note_bad"]
    assert bad["failure_count"] == 1


def test_report_records_item_errors_without_aborting(tmp_path: Path) -> None:
    good = tmp_path / "good.wav"
    _write(good, _tone())
    items = [
        {"id": "ok", "path": good},
        {"id": "missing", "path": tmp_path / "nope.wav"},
    ]
    report = gq.evaluate_dataset(items)
    assert report["ok_count"] == 1
    assert report["error_count"] == 1
    assert "missing" in report["errors"]
    assert report["thresholds_applied"] is False


def test_report_has_no_single_total_score(tmp_path: Path) -> None:
    good = tmp_path / "good.wav"
    _write(good, _tone())
    report = gq.evaluate_dataset([{"id": "a", "path": good}])
    assert "score" not in report
    assert "total" not in report
    for key, block in report["metrics"].items():
        assert key.startswith(("core.", "pitch.", "attack.", "decay.", "timbre.", "polyphony."))
        assert block["failures"] == []
