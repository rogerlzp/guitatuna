from __future__ import annotations

import sys
from pathlib import Path

import numpy as np
import pytest
from scipy.io import wavfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from audio_quality.guitar_quality import analyze_audio, compare_wav_files, load_wav


def _tone(frequency: float = 220.0, sample_rate: int = 48000, duration: float = 1.2) -> np.ndarray:
    t = np.arange(int(sample_rate * duration), dtype=np.float64) / sample_rate
    attack = np.clip(t / 0.015, 0.0, 1.0)
    decay = np.exp(-t / 0.85)
    signal = (
        np.sin(2.0 * np.pi * frequency * t)
        + 0.38 * np.sin(2.0 * np.pi * frequency * 2.0 * t + 0.17)
        + 0.16 * np.sin(2.0 * np.pi * frequency * 3.0 * t + 0.31)
        + 0.07 * np.sin(2.0 * np.pi * frequency * 4.0 * t + 0.53)
    )
    return (0.42 * attack * decay * signal).astype(np.float32)


def _write(path: Path, audio: np.ndarray, sample_rate: int = 48000) -> None:
    pcm = np.clip(audio, -1.0, 1.0)
    wavfile.write(str(path), sample_rate, np.asarray(pcm * 32767.0, dtype=np.int16))


def test_analyze_audio_reports_valid_monophonic_metrics() -> None:
    sr = 48000
    metrics = analyze_audio(sr, _tone())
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

    report = compare_wav_files(reference, candidate)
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
        compare_wav_files(reference, candidate)


def test_silent_wav_is_rejected(tmp_path: Path) -> None:
    path = tmp_path / "silent.wav"
    wavfile.write(str(path), 48000, np.zeros(48000, dtype=np.int16))
    with pytest.raises(ValueError, match="silent"):
        load_wav(path)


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


def test_chord_analysis_finds_reference_conditioned_notes() -> None:
    from audio_quality.guitar_quality import analyze_chord_audio

    audio, expected = _chord()
    result = analyze_chord_audio(48000, audio, expected)
    assert result["classification"] == "REFERENCE_CONDITIONED_CHORD_DIAGNOSTIC"
    assert result["expected_note_count"] == 3
    assert result["detected_note_count"] == 3
    assert result["coverage_ratio"] == 1.0
    assert result["max_absolute_cents_error"] < 3.0


def test_condition_matrix_stratifies_register_intensity_and_articulation(tmp_path: Path) -> None:
    from audio_quality.guitar_quality import analyze_condition_matrix

    low = tmp_path / "low_soft.wav"
    high = tmp_path / "high_hard.wav"
    _write(low, _tone(110.0))
    _write(high, _tone(440.0))
    report = analyze_condition_matrix([
        {"path": low, "register": "low", "intensity": "soft", "articulation": "finger", "expected_f0_hz": 110.0},
        {"path": high, "register": "high", "intensity": "hard", "articulation": "pick", "expected_f0_hz": 440.0},
    ])
    assert report["classification"] == "BATCH_CONDITION_MATRIX_ANALYSIS"
    assert report["item_count"] == 2
    assert len(report["groups"]) == 2
    assert all(abs(row["metrics"]["f0_error_cents"]) < 2.0 for row in report["items"])


def test_chord_analysis_rejects_empty_expected_notes() -> None:
    from audio_quality.guitar_quality import analyze_chord_audio

    with pytest.raises(ValueError, match="expected_frequencies"):
        analyze_chord_audio(48000, _tone(), [])
