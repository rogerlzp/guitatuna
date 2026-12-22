#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""GAB W2-02-C acoustic evaluator for guitar audio.

This module extends the original first-pass monophonic ``guitar_quality``
metrics into a multi-metric acoustic evaluator covering pitch / intonation,
attack (transient), decay, timbre and polyphony / chord structure, and it emits
*machine-readable* reports.

Design rules (see ``docs/评审记录`` W2-02 Task Book):

  * No single aggregate score is produced. Every metric is reported with its own
    distribution, sample count, confidence interval and failing-sample ids, so an
    engine that is accurate on pitch but unrealistic in timbre cannot be masked
    by a high total.
  * MCD-style spectral distance is reported as *one* distance among several
    (octave / mel / ERB band distances and mean log-spectral distance); it is
    never the sole or core authenticity score.
  * Loudness (RMS / peak), low-frequency energy share and synthetic-signal
    self-comparison are never, on their own, treated as proof of realism.
  * The module refuses sample-rate mismatches instead of silently resampling,
    and every spectral distance records the window alignment and
    loudness-normalisation method it used.

CLI::

    python3 tools/gab/guitar_quality.py compare REF.wav CAND.wav [--output out.json]
    python3 tools/gab/guitar_quality.py chord  WAV --freqs 130.8 164.8 196.0 [--output out.json]
    python3 tools/gab/guitar_quality.py report ITEMS.json [--dataset-version V] \
        [--thresholds T.json] [--output out.json]

``ITEMS.json`` is a JSON list; each item is either a single-file profile::

    {"id": "note_e2_soft", "path": "note.wav", "register": "low",
     "intensity": "soft", "articulation": "pick", "expected_f0_hz": 82.4}

or a reference/candidate pair::

    {"id": "pair_01", "reference": "ref.wav", "candidate": "cand.wav"}

``T.json`` maps a metric key to an optional pass rule, e.g.
``{"timbre.mel_band_mean_abs_delta_db": {"max": 6.0}}``. Thresholds are supplied
by the caller and are deliberately *not* chosen here (that is W2-02-E).
"""
from __future__ import annotations

import argparse
import json
import math
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Any, Sequence

import numpy as np
from scipy.io import wavfile
from scipy.signal import butter, sosfiltfilt

REPORT_SCHEMA_VERSION = 1

# Namespaced metric keys that are aggregated in reports.
ATTACK_KEYS = (
    "attack.attack_time_ms",
    "attack.peak_time_ms",
    "attack.spectral_flux_mean",
    "attack.spectral_flux_peak",
    "attack.centroid_mean_hz",
)
DECAY_KEYS = (
    "decay.slope_db_per_second",
    "decay.t20_seconds",
    "decay.t30_seconds",
    "decay.tail_level_dbfs",
    "decay.band_slope_low_db_per_second",
    "decay.band_slope_mid_db_per_second",
    "decay.band_slope_high_db_per_second",
)
PITCH_KEYS = (
    "pitch.fundamental_hz",
    "pitch.inharmonicity_b",
    "pitch.harmonic_deviation_mean_abs_cents",
)
TIMBRE_KEYS = (
    "timbre.mean_log_spectral_distance_db",
    "timbre.octave_band_mean_abs_delta_db",
    "timbre.mel_band_mean_abs_delta_db",
    "timbre.erb_band_mean_abs_delta_db",
)
CORE_KEYS = (
    "core.spectral_centroid_hz",
    "core.peak",
    "core.rms",
    "core.clipped_sample_ratio",
    "core.onset_ms",
    "core.duration_seconds",
    "core.sample_rate_hz",
)

METRIC_UNITS = {
    "attack.attack_time_ms": "ms",
    "attack.peak_time_ms": "ms",
    "attack.spectral_flux_mean": "unit_norm",
    "attack.spectral_flux_peak": "unit_norm",
    "attack.centroid_mean_hz": "hz",
    "decay.slope_db_per_second": "db_per_second",
    "decay.t20_seconds": "seconds",
    "decay.t30_seconds": "seconds",
    "decay.tail_level_dbfs": "dbfs",
    "decay.band_slope_low_db_per_second": "db_per_second",
    "decay.band_slope_mid_db_per_second": "db_per_second",
    "decay.band_slope_high_db_per_second": "db_per_second",
    "pitch.fundamental_hz": "hz",
    "pitch.inharmonicity_b": "dimensionless",
    "pitch.harmonic_deviation_mean_abs_cents": "cents",
    "timbre.mean_log_spectral_distance_db": "db",
    "timbre.octave_band_mean_abs_delta_db": "db",
    "timbre.mel_band_mean_abs_delta_db": "db",
    "timbre.erb_band_mean_abs_delta_db": "db",
    # Report-level (pairwise delta / single-note derived) metric keys.
    "pitch.fundamental_error_cents": "cents",
    "pitch.inharmonicity_delta_b": "dimensionless",
    "pitch.harmonic_deviation_delta_cents": "cents",
    "pitch.f0_error_cents_vs_expected": "cents",
    "attack.attack_time_delta_ms": "ms",
    "attack.centroid_mean_delta_hz": "hz",
    "attack.spectral_flux_mean_delta": "unit_norm",
    "decay.slope_delta_db_per_second": "db_per_second",
    "decay.t20_delta_seconds": "seconds",
    "decay.t30_delta_seconds": "seconds",
    "polyphony.coverage_ratio": "ratio",
    "polyphony.mean_absolute_cents_error": "cents",
    "polyphony.string_coupling_index": "index",
    "polyphony.harmonic_purity": "ratio",
}

# FFT-analysis floor: signals quieter than this are treated as silent.
_SILENCE = 1e-8


@dataclass(frozen=True)
class SignalMetrics:
    """Scalar acoustic profile of a single (monophonic) guitar note.

    Core fields match the original module. ``attack.*``/``decay.*``/``pitch.*``
    extensions are ``None`` when a metric cannot be measured for the input;
    ``unavailable_metrics`` records why.
    """

    sample_rate: int
    duration_seconds: float
    peak: float
    rms: float
    clipped_sample_ratio: float
    onset_ms: float
    fundamental_hz: float
    spectral_centroid_hz: float
    decay_slope_db_per_second: float

    # W2-02-C extensions (None when not measurable).
    attack_time_ms: float | None = None
    peak_time_ms: float | None = None
    spectral_flux_mean: float | None = None
    spectral_flux_peak: float | None = None
    centroid_mean_hz: float | None = None
    inharmonicity_b: float | None = None
    harmonic_deviation_mean_abs_cents: float | None = None
    t20_seconds: float | None = None
    t30_seconds: float | None = None
    tail_level_dbfs: float | None = None
    band_slopes_db_per_second: tuple[float | None, float | None, float | None] = (None, None, None)
    unavailable_metrics: tuple[str, ...] = ()


# ---------------------------------------------------------------------------
# Low-level signal helpers
# ---------------------------------------------------------------------------
def _to_float_mono(samples: np.ndarray) -> np.ndarray:
    data = np.asarray(samples)
    if data.ndim == 2:
        data = data.astype(np.float64).mean(axis=1)
    elif data.ndim != 1:
        raise ValueError("WAV must contain mono or interleaved multichannel audio")

    if np.issubdtype(data.dtype, np.unsignedinteger):
        info = np.iinfo(data.dtype)
        midpoint = (float(info.max) + 1.0) / 2.0
        audio = (data.astype(np.float64) - midpoint) / midpoint
    elif np.issubdtype(data.dtype, np.signedinteger):
        info = np.iinfo(data.dtype)
        scale = float(max(abs(info.min), abs(info.max)))
        audio = data.astype(np.float64) / scale
    else:
        audio = data.astype(np.float64)

    if not np.all(np.isfinite(audio)):
        raise ValueError("WAV contains NaN or infinite samples")
    if audio.size == 0:
        raise ValueError("WAV contains no samples")
    return audio


def load_wav(path: str | Path) -> tuple[int, np.ndarray]:
    sample_rate, raw = wavfile.read(str(path))
    if sample_rate <= 0:
        raise ValueError("Invalid WAV sample rate")
    audio = _to_float_mono(raw)
    peak = float(np.max(np.abs(audio)))
    if peak < _SILENCE:
        raise ValueError("WAV is silent or below the analysis floor")
    return int(sample_rate), audio


def _rms_frames(audio: np.ndarray, frame_size: int, hop_size: int) -> tuple[np.ndarray, np.ndarray]:
    if audio.size < frame_size:
        audio = np.pad(audio, (0, frame_size - audio.size))
    starts = np.arange(0, audio.size - frame_size + 1, hop_size, dtype=np.int64)
    frames = np.stack([audio[s:s + frame_size] for s in starts])
    rms = np.sqrt(np.mean(frames * frames, axis=1) + 1e-20)
    return starts, rms


def _onset_index(audio: np.ndarray, sample_rate: int) -> int:
    frame = max(32, int(sample_rate * 0.010))
    hop = max(16, int(sample_rate * 0.0025))
    starts, rms = _rms_frames(audio, frame, hop)
    peak = float(np.max(rms))
    active = np.flatnonzero(rms >= max(peak * 0.04, 1e-5))
    if active.size == 0:
        raise ValueError("Could not detect a non-silent onset")
    return int(starts[int(active[0])])


def _parabolic_peak(values: np.ndarray, index: int) -> float:
    """Sub-bin offset of a magnitude peak via log-parabolic interpolation."""
    if index <= 0 or index >= values.size - 1:
        return 0.0
    y0, y1, y2 = np.log(np.maximum(values[index - 1:index + 2], 1e-15))
    denom = y0 - 2.0 * y1 + y2
    if abs(denom) < 1e-12:
        return 0.0
    return float(np.clip(0.5 * (y0 - y2) / denom, -0.5, 0.5))


# ---------------------------------------------------------------------------
# Pitch / intonation
# ---------------------------------------------------------------------------
def _estimate_f0(audio: np.ndarray, sample_rate: int, onset: int,
                 min_hz: float = 65.0, max_hz: float = 1300.0) -> float:
    start = onset + int(sample_rate * 0.045)
    length = min(int(sample_rate * 0.30), audio.size - start)
    if length < int(sample_rate * 0.08):
        raise ValueError("Not enough post-onset audio to estimate fundamental")
    segment = audio[start:start + length].astype(np.float64)
    segment -= np.mean(segment)
    segment *= np.hanning(segment.size)
    energy = float(np.dot(segment, segment))
    if energy < 1e-12:
        raise ValueError("Stable analysis window is silent")

    nfft = 1
    while nfft < 2 * segment.size:
        nfft <<= 1
    spectrum = np.fft.rfft(segment, n=nfft)
    autocorr = np.fft.irfft(spectrum * np.conjugate(spectrum), n=nfft)[:segment.size]
    min_lag = max(2, int(sample_rate / max_hz))
    max_lag = min(segment.size - 2, int(sample_rate / min_hz))
    if max_lag <= min_lag:
        raise ValueError("Analysis window cannot cover requested pitch range")
    lag = min_lag + int(np.argmax(autocorr[min_lag:max_lag + 1]))
    # Parabolic interpolation around the autocorrelation maximum.
    left, center, right = autocorr[lag - 1], autocorr[lag], autocorr[lag + 1]
    denom = left - 2.0 * center + right
    correction = 0.5 * (left - right) / denom if abs(denom) > 1e-15 else 0.0
    period = lag + float(np.clip(correction, -0.5, 0.5))
    return float(sample_rate / period)


def _stable_spectrum(audio: np.ndarray, sample_rate: int, onset: int,
                     offset_seconds: float = 0.045, length_seconds: float = 0.35,
                     min_seconds: float = 0.12) -> tuple[np.ndarray, np.ndarray]:
    """Hann-windowed stable spectrum without time stretching."""
    start = onset + int(sample_rate * offset_seconds)
    length = min(int(sample_rate * length_seconds), audio.size - start)
    if length < int(sample_rate * min_seconds):
        raise ValueError("Not enough stable audio for spectral analysis")
    segment = np.asarray(audio[start:start + length], dtype=np.float64)
    segment = segment - np.mean(segment)
    window = np.hanning(length)
    # Zero-pad enough to make low-register cents estimates useful; this improves
    # bin interpolation but does not add physical information.
    nfft = max(131072, 1 << (length - 1).bit_length())
    magnitude = np.abs(np.fft.rfft(segment * window, n=nfft))
    frequencies = np.fft.rfftfreq(nfft, 1.0 / sample_rate)
    if float(np.max(magnitude)) < 1e-10:
        raise ValueError("Stable spectrum is silent")
    return frequencies, magnitude


def _harmonic_peaks(sample_rate: int, frequencies: np.ndarray, magnitude: np.ndarray,
                    f0: float, max_harmonics: int = 12,
                    min_relative_db: float = 60.0) -> list[tuple[int, float, float]]:
    """Peak frequency and amplitude near each integer multiple of ``f0``.

    A harmonic is only reported when its peak is a genuine spectral component,
    i.e. at least ``min_relative_db`` below the strongest peak. Without this gate
    the maximum inside an empty search window is merely leakage/noise and would
    corrupt inharmonicity and harmonic-deviation estimates.
    """
    nyquist = sample_rate / 2.0
    bin_hz = float(frequencies[1] - frequencies[0])
    floor = float(np.max(magnitude)) * (10.0 ** (-min_relative_db / 20.0))
    peaks: list[tuple[int, float, float]] = []
    for harmonic in range(1, max_harmonics + 1):
        center = f0 * harmonic
        if center >= nyquist * 0.98:
            break
        half = max(3.0 * bin_hz, center * 0.03)
        mask = (frequencies >= center - half) & (frequencies <= center + half)
        if not np.any(mask):
            continue
        local = np.flatnonzero(mask)
        peak_index = int(local[np.argmax(magnitude[mask])])
        if float(magnitude[peak_index]) < floor:
            continue
        offset = _parabolic_peak(magnitude, peak_index)
        measured = float((peak_index + offset) * bin_hz)
        peaks.append((harmonic, measured, float(magnitude[peak_index])))
    if len(peaks) < 2:
        raise ValueError("Too few harmonics resolved for pitch-related metrics")
    return peaks


def _harmonic_deviation_cents(peaks: Sequence[tuple[int, float, float]]) -> float:
    errors = []
    for harmonic, measured, _ in peaks:
        if measured <= 0.0:
            continue
        errors.append(abs(1200.0 * math.log2(measured / harmonic)))
    if not errors:
        raise ValueError("No usable harmonic frequencies")
    return float(np.mean(errors))


def _inharmonicity_b(peaks: Sequence[tuple[int, float, float]], f0: float) -> float:
    """Estimate the string-stiffness inharmonicity coefficient B.

    Uses ``f_k ~= k*f0*sqrt(1 + B*k^2)`` so that ``(f_k/(k*f0))^2 - 1 = B*k^2``.
    A least-squares fit over resolved harmonics (k >= 2) yields B.
    """
    ks, ys = [], []
    for harmonic, measured, _ in peaks:
        if harmonic < 2 or measured <= 0.0:
            continue
        ratio = measured / (harmonic * f0)
        ks.append(harmonic)
        ys.append(ratio * ratio - 1.0)
    if len(ks) < 2:
        raise ValueError("Too few harmonics for inharmonicity estimation")
    k = np.asarray(ks, dtype=np.float64)
    y = np.asarray(ys, dtype=np.float64)
    denom = float(np.sum(k ** 4))
    if denom < 1e-12:
        raise ValueError("Inharmonicity fit is degenerate")
    return float(np.sum(k ** 2 * y) / denom)


# ---------------------------------------------------------------------------
# Attack / transient
# ---------------------------------------------------------------------------
def _short_time_db(segment: np.ndarray, sample_rate: int,
                   frame_ms: float = 6.0, hop_ms: float = 3.0) -> tuple[np.ndarray, np.ndarray]:
    frame = max(32, int(sample_rate * frame_ms / 1000.0))
    hop = max(16, int(sample_rate * hop_ms / 1000.0))
    starts, rms = _rms_frames(segment, frame, hop)
    times = (starts.astype(np.float64) + frame / 2.0) / sample_rate
    db = 20.0 * np.log10(np.maximum(rms, 1e-8))
    return times, db, rms


def _spectral_activity(segment: np.ndarray, sample_rate: int
                       ) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """Return (times, centroid_hz, positive_spectral_flux) per frame."""
    frame = max(256, int(sample_rate * 0.021))
    hop = max(128, int(sample_rate * 0.005))
    if segment.size < frame:
        segment = np.pad(segment, (0, frame - segment.size))
    window = np.hanning(frame)
    nfft = 1 << (frame - 1).bit_length()
    frequencies = np.fft.rfftfreq(nfft, 1.0 / sample_rate)
    magnitude = np.stack([
        np.abs(np.fft.rfft(segment[s:s + frame] * window, n=nfft))
        for s in range(0, segment.size - frame + 1, hop)
    ])
    times = (np.arange(magnitude.shape[0]) * hop + frame / 2.0) / sample_rate
    denom = magnitude.sum(axis=1) + 1e-20
    centroid = (magnitude * frequencies).sum(axis=1) / denom
    norm = magnitude / (np.linalg.norm(magnitude, axis=1, keepdims=True) + 1e-20)
    flux = np.clip(np.diff(norm, axis=0), 0.0, None).sum(axis=1) if norm.shape[0] > 1 else np.zeros(1)
    return times, centroid, flux


def _attack_metrics(audio: np.ndarray, sample_rate: int, onset: int) -> dict[str, Any]:
    region_end = min(audio.size, onset + int(sample_rate * 0.30))
    if region_end - onset < int(sample_rate * 0.02):
        raise ValueError("Not enough audio after onset for attack analysis")
    segment = audio[onset:region_end]
    times, db, rms = _short_time_db(segment, sample_rate)
    peak_index = int(np.argmax(rms))
    peak_rms = float(rms[peak_index])
    if peak_rms < 1e-8:
        raise ValueError("Attack region is silent")

    lo_level, hi_level = peak_rms * 0.10, peak_rms * 0.90
    lo_candidates = np.flatnonzero(rms[:peak_index + 1] >= lo_level)
    hi_candidates = np.flatnonzero(rms[:peak_index + 1] >= hi_level)
    attack_time_ms = None
    if lo_candidates.size and hi_candidates.size:
        attack_time_ms = float((times[int(hi_candidates[0])] - times[int(lo_candidates[0])]) * 1000.0)

    _, centroid, flux = _spectral_activity(segment, sample_rate)
    return {
        "scalars": {
            "attack.attack_time_ms": attack_time_ms,
            "attack.peak_time_ms": float(times[peak_index] * 1000.0),
            "attack.spectral_flux_mean": float(np.mean(flux)) if flux.size else None,
            "attack.spectral_flux_peak": float(np.max(flux)) if flux.size else None,
            "attack.centroid_mean_hz": float(np.mean(centroid)),
        },
        "centroid_trajectory_hz": _downsample(centroid),
        "energy_envelope_db": _downsample(db),
    }


def _downsample(values: np.ndarray, max_points: int = 128) -> list[float]:
    arr = np.asarray(values, dtype=np.float64)
    if arr.size <= max_points:
        return [float(v) for v in arr]
    edges = np.linspace(0, arr.size, max_points + 1, dtype=np.int64)
    return [float(np.mean(arr[edges[i]:edges[i + 1]])) for i in range(max_points)]


# ---------------------------------------------------------------------------
# Decay
# ---------------------------------------------------------------------------
def _band_signal(audio: np.ndarray, sample_rate: int, low: float, high: float) -> np.ndarray:
    nyquist = sample_rate / 2.0
    high = min(high, nyquist * 0.97)
    if audio.size < 64:
        raise ValueError("Signal too short for band filtering")
    if low <= 0.0:
        sos = butter(4, high / nyquist, btype="low", output="sos")
    elif high >= nyquist * 0.96:
        sos = butter(4, low / nyquist, btype="high", output="sos")
    else:
        sos = butter(4, [low / nyquist, high / nyquist], btype="band", output="sos")
    return sosfiltfilt(sos, audio)


def _slope_db_per_second(segment: np.ndarray, sample_rate: int) -> float:
    frame = max(64, int(sample_rate * 0.050))
    hop = max(32, int(sample_rate * 0.025))
    if segment.size < 2 * frame:
        raise ValueError("Not enough tail audio to estimate decay")
    starts, rms = _rms_frames(segment, frame, hop)
    times = (starts.astype(np.float64) + frame / 2.0) / sample_rate
    db = 20.0 * np.log10(np.maximum(rms, 1e-8))
    valid = db > (float(np.max(db)) - 45.0)
    if np.count_nonzero(valid) < 5:
        raise ValueError("Not enough usable decay frames")
    slope, _ = np.polyfit(times[valid], db[valid], 1)
    return float(slope)


def _decay_slope(audio: np.ndarray, sample_rate: int, onset: int) -> float:
    start = onset + int(sample_rate * 0.10)
    if start >= audio.size - 64:
        raise ValueError("Not enough tail audio to estimate decay")
    return _slope_db_per_second(audio[start:], sample_rate)


def _decay_metrics(audio: np.ndarray, sample_rate: int, onset: int) -> dict[str, Any]:
    start = onset + int(sample_rate * 0.05)
    if audio.size - start < int(sample_rate * 0.15):
        raise ValueError("Not enough tail audio for decay analysis")
    segment = audio[start:]
    times, db, rms = _short_time_db(segment, sample_rate)

    peak_index = int(np.argmax(db))
    reference = float(db[peak_index])
    tail = rms[int(0.9 * rms.size):] if rms.size >= 10 else rms
    tail_level_dbfs = float(20.0 * np.log10(max(float(np.mean(tail)), 1e-8)))

    def first_index_below(level: float) -> int | None:
        idx = np.flatnonzero(db[peak_index:] <= level)
        return int(idx[0]) + peak_index if idx.size else None

    i5 = first_index_below(reference - 5.0)
    i25 = first_index_below(reference - 25.0)
    i35 = first_index_below(reference - 35.0)

    def rt(a: int | None, b: int | None, drop: float) -> float | None:
        # Only trust the slope if the tail noise floor is at least `drop` below
        # the reference; otherwise the reverberant decay is buried in noise.
        if a is None or b is None or b <= a:
            return None
        if tail_level_dbfs > reference - drop - 3.0:
            return None
        return float((times[b] - times[a]) * (60.0 / (drop - 5.0)))

    t20 = rt(i5, i25, 25.0)
    t30 = rt(i5, i35, 35.0)

    nyquist = sample_rate / 2.0
    band_slopes: list[float | None] = []
    for low, high in ((30.0, 250.0), (250.0, 2000.0), (2000.0, nyquist * 0.95)):
        try:
            band = _band_signal(audio, sample_rate, low, high)
            band_slopes.append(_slope_db_per_second(band[start:], sample_rate))
        except ValueError:
            band_slopes.append(None)

    return {
        "scalars": {
            "decay.slope_db_per_second": _slope_db_per_second(segment, sample_rate),
            "decay.t20_seconds": t20,
            "decay.t30_seconds": t30,
            "decay.tail_level_dbfs": tail_level_dbfs,
            "decay.band_slope_low_db_per_second": band_slopes[0],
            "decay.band_slope_mid_db_per_second": band_slopes[1],
            "decay.band_slope_high_db_per_second": band_slopes[2],
        },
        "energy_envelope_db": _downsample(db),
    }


# ---------------------------------------------------------------------------
# Timbre
# ---------------------------------------------------------------------------
def _spectral_centroid(audio: np.ndarray, sample_rate: int, onset: int) -> float:
    start = onset + int(sample_rate * 0.04)
    length = min(int(sample_rate * 0.30), audio.size - start)
    if length < 64:
        raise ValueError("Not enough audio for spectral centroid")
    segment = audio[start:start + length].astype(np.float64)
    segment *= np.hanning(segment.size)
    nfft = max(4096, 1 << (segment.size - 1).bit_length())
    magnitude = np.abs(np.fft.rfft(segment, n=nfft))
    frequencies = np.fft.rfftfreq(nfft, 1.0 / sample_rate)
    total = float(np.sum(magnitude))
    if total < 1e-12:
        raise ValueError("Spectral analysis window is silent")
    return float(np.sum(frequencies * magnitude) / total)


def _band_energies(frequencies: np.ndarray, magnitude: np.ndarray,
                   edges: Sequence[float]) -> np.ndarray:
    energy = magnitude.astype(np.float64) ** 2
    out = []
    for low, high in zip(edges[:-1], edges[1:]):
        mask = (frequencies >= low) & (frequencies < high)
        out.append(float(np.sum(energy[mask])) if np.any(mask) else 0.0)
    return np.asarray(out, dtype=np.float64)


def _octave_edges(sample_rate: int) -> list[float]:
    centers = [31.5, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000]
    nyquist = sample_rate / 2.0
    edges = [max(20.0, c / math.sqrt(2.0)) for c in centers]
    edges.append(min(nyquist, centers[-1] * math.sqrt(2.0)))
    edges = sorted({round(e, 3) for e in edges if e < nyquist})
    return edges


def _hz_to_mel(f: np.ndarray) -> np.ndarray:
    return 2595.0 * np.log10(1.0 + f / 700.0)


def _mel_to_hz(m: np.ndarray) -> np.ndarray:
    return 700.0 * (10.0 ** (m / 2595.0) - 1.0)


def _hz_to_erb(f: np.ndarray) -> np.ndarray:
    return 21.4 * np.log10(1.0 + 4.37 * f / 1000.0)


def _erb_to_hz(e: np.ndarray) -> np.ndarray:
    return (10.0 ** (e / 21.4) - 1.0) * 1000.0 / 4.37


def _warp_band_edges(sample_rate: int, n_bands: int, warp, unwarp) -> list[float]:
    nyquist = sample_rate / 2.0
    fmin, fmax = 40.0, min(12000.0, nyquist * 0.98)
    lo, hi = float(warp(np.asarray(fmin))), float(warp(np.asarray(fmax)))
    return [float(v) for v in unwarp(np.linspace(lo, hi, n_bands + 1))]


def _log_spectral_distance(reference: np.ndarray, candidate: np.ndarray,
                           sample_rate: int, onset_ref: int, onset_candidate: int) -> float:
    # Compare a common stable window after onset; no time stretching is applied.
    offset = int(sample_rate * 0.08)
    length = int(sample_rate * 0.50)
    a_start, b_start = onset_ref + offset, onset_candidate + offset
    length = min(length, reference.size - a_start, candidate.size - b_start)
    if length < int(sample_rate * 0.15):
        raise ValueError("Not enough aligned stable audio for spectral comparison")
    a = reference[a_start:a_start + length].astype(np.float64)
    b = candidate[b_start:b_start + length].astype(np.float64)
    a /= max(float(np.sqrt(np.mean(a * a))), 1e-8)
    b /= max(float(np.sqrt(np.mean(b * b))), 1e-8)
    window = np.hanning(length)
    nfft = max(8192, 1 << (length - 1).bit_length())
    ma = np.abs(np.fft.rfft(a * window, n=nfft))
    mb = np.abs(np.fft.rfft(b * window, n=nfft))
    ma /= max(float(np.max(ma)), 1e-12)
    mb /= max(float(np.max(mb)), 1e-12)
    floor = 1e-7
    da = 20.0 * np.log10(np.maximum(ma, floor))
    db = 20.0 * np.log10(np.maximum(mb, floor))
    frequencies = np.fft.rfftfreq(nfft, 1.0 / sample_rate)
    band = (frequencies >= 40.0) & (frequencies <= min(12000.0, sample_rate / 2.0))
    return float(np.mean(np.abs(da[band] - db[band])))


def timbre_distance(reference: np.ndarray, candidate: np.ndarray,
                    sample_rate: int) -> dict[str, Any]:
    """Multi-band timbre distance between two aligned notes.

    Records the window alignment and loudness-normalisation method, and reports
    octave / mel / ERB band envelope distances alongside the mean log-spectral
    distance. MCD-style distance is one metric here, not a total score.
    """
    onset_ref = _onset_index(reference, sample_rate)
    onset_candidate = _onset_index(candidate, sample_rate)
    offset = int(sample_rate * 0.08)
    length = int(sample_rate * 0.50)
    a_start, b_start = onset_ref + offset, onset_candidate + offset
    length = min(length, reference.size - a_start, candidate.size - b_start)
    if length < int(sample_rate * 0.15):
        raise ValueError("Not enough aligned stable audio for timbre distance")
    a = reference[a_start:a_start + length].astype(np.float64)
    b = candidate[b_start:b_start + length].astype(np.float64)
    # Loudness normalisation: per-segment RMS to unit RMS (0 dB relative).
    a /= max(float(np.sqrt(np.mean(a * a))), 1e-8)
    b /= max(float(np.sqrt(np.mean(b * b))), 1e-8)
    window = np.hanning(length)
    nfft = max(8192, 1 << (length - 1).bit_length())
    ma = np.abs(np.fft.rfft(a * window, n=nfft))
    mb = np.abs(np.fft.rfft(b * window, n=nfft))
    frequencies = np.fft.rfftfreq(nfft, 1.0 / sample_rate)
    band = (frequencies >= 40.0) & (frequencies <= min(12000.0, sample_rate / 2.0))

    def band_delta(edges: Sequence[float]) -> dict[str, Any]:
        ea = _band_energies(frequencies, ma, edges)
        eb = _band_energies(frequencies, mb, edges)
        floor = 1e-12
        da = 10.0 * np.log10(np.maximum(ea, floor))
        db = 10.0 * np.log10(np.maximum(eb, floor))
        delta = np.abs(da - db)
        keep = (ea > floor) | (eb > floor)
        used = delta[keep] if np.any(keep) else delta
        return {
            "mean_abs_delta_db": float(np.mean(used)) if used.size else None,
            "n_bands_used": int(used.size),
            "n_bands": int(delta.size),
        }

    return {
        "alignment": "onset + 0.08 s, fixed 0.50 s window; no time-stretch",
        "loudness_normalization": "per-segment RMS to unit RMS (0 dB relative)",
        "mean_log_spectral_distance_db": _log_spectral_distance(
            reference, candidate, sample_rate, onset_ref, onset_candidate
        ),
        "octave_band_delta_db": band_delta(_octave_edges(sample_rate)),
        "mel_band_delta_db": band_delta(_warp_band_edges(sample_rate, 40, _hz_to_mel, _mel_to_hz)),
        "erb_band_delta_db": band_delta(_warp_band_edges(sample_rate, 30, _hz_to_erb, _erb_to_hz)),
    }


# ---------------------------------------------------------------------------
# Comprehensive per-file measurement
# ---------------------------------------------------------------------------
def measure_audio(sample_rate: int, audio: np.ndarray) -> dict[str, Any]:
    """Compute the full scalar + trajectory profile for one guitar note."""
    audio = _to_float_mono(audio)
    if sample_rate < 8000:
        raise ValueError("Sample rate must be at least 8 kHz")
    onset = _onset_index(audio, sample_rate)

    scalars: dict[str, Any] = {"core.sample_rate_hz": int(sample_rate)}
    trajectories: dict[str, Any] = {}
    unavailable: list[str] = []

    def record(key: str, value: Any) -> None:
        scalars[key] = value

    scalars["core.duration_seconds"] = float(audio.size / sample_rate)
    scalars["core.peak"] = float(np.max(np.abs(audio)))
    scalars["core.rms"] = float(np.sqrt(np.mean(audio * audio)))
    scalars["core.clipped_sample_ratio"] = float(np.mean(np.abs(audio) >= 0.999))
    scalars["core.onset_ms"] = float(onset * 1000.0 / sample_rate)

    # Pitch / intonation.
    f0: float | None = None
    try:
        f0 = _estimate_f0(audio, sample_rate, onset)
        scalars["pitch.fundamental_hz"] = f0
    except Exception as exc:  # noqa: BLE001
        scalars["pitch.fundamental_hz"] = None
        unavailable.append(f"pitch.fundamental_hz: {exc}")
    if f0 is not None:
        try:
            frequencies, magnitude = _stable_spectrum(audio, sample_rate, onset)
            peaks = _harmonic_peaks(sample_rate, frequencies, magnitude, f0)
            scalars["pitch.harmonic_deviation_mean_abs_cents"] = _harmonic_deviation_cents(peaks)
            scalars["pitch.inharmonicity_b"] = _inharmonicity_b(peaks, f0)
        except Exception as exc:  # noqa: BLE001
            scalars.setdefault("pitch.harmonic_deviation_mean_abs_cents", None)
            scalars.setdefault("pitch.inharmonicity_b", None)
            unavailable.append(f"pitch.harmonics: {exc}")
    else:
        scalars.setdefault("pitch.harmonic_deviation_mean_abs_cents", None)
        scalars.setdefault("pitch.inharmonicity_b", None)

    # Core spectral centroid.
    try:
        record("core.spectral_centroid_hz", _spectral_centroid(audio, sample_rate, onset))
    except Exception as exc:  # noqa: BLE001
        record("core.spectral_centroid_hz", None)
        unavailable.append(f"core.spectral_centroid_hz: {exc}")

    # Attack.
    try:
        attack = _attack_metrics(audio, sample_rate, onset)
        for key, value in attack["scalars"].items():
            record(key, value)
        trajectories["attack.centroid_trajectory_hz"] = attack["centroid_trajectory_hz"]
        trajectories["attack.energy_envelope_db"] = attack["energy_envelope_db"]
    except Exception as exc:  # noqa: BLE001
        for key in ATTACK_KEYS:
            record(key, None)
        unavailable.append(f"attack.*: {exc}")

    # Decay.
    try:
        decay = _decay_metrics(audio, sample_rate, onset)
        for key, value in decay["scalars"].items():
            record(key, value)
        trajectories["decay.energy_envelope_db"] = decay["energy_envelope_db"]
    except Exception as exc:  # noqa: BLE001
        for key in DECAY_KEYS:
            record(key, None)
        unavailable.append(f"decay.*: {exc}")

    return {"scalars": scalars, "trajectories": trajectories, "unavailable": unavailable}


def analyze_audio(sample_rate: int, audio: np.ndarray) -> SignalMetrics:
    """Scalar acoustic profile, preserving the original module's contract."""
    profile = measure_audio(sample_rate, audio)
    scalars = profile["scalars"]
    f0 = scalars.get("pitch.fundamental_hz")
    centroid = scalars.get("core.spectral_centroid_hz")
    slope = scalars.get("decay.slope_db_per_second")
    for name, value in (("fundamental_hz", f0), ("spectral_centroid_hz", centroid),
                        ("decay_slope_db_per_second", slope)):
        if value is None:
            raise ValueError(f"Cannot compute required core metric {name}")
    return SignalMetrics(
        sample_rate=int(sample_rate),
        duration_seconds=float(scalars["core.duration_seconds"]),
        peak=float(scalars["core.peak"]),
        rms=float(scalars["core.rms"]),
        clipped_sample_ratio=float(scalars["core.clipped_sample_ratio"]),
        onset_ms=float(scalars["core.onset_ms"]),
        fundamental_hz=float(f0),
        spectral_centroid_hz=float(centroid),
        decay_slope_db_per_second=float(slope),
        attack_time_ms=scalars.get("attack.attack_time_ms"),
        peak_time_ms=scalars.get("attack.peak_time_ms"),
        spectral_flux_mean=scalars.get("attack.spectral_flux_mean"),
        spectral_flux_peak=scalars.get("attack.spectral_flux_peak"),
        centroid_mean_hz=scalars.get("attack.centroid_mean_hz"),
        inharmonicity_b=scalars.get("pitch.inharmonicity_b"),
        harmonic_deviation_mean_abs_cents=scalars.get("pitch.harmonic_deviation_mean_abs_cents"),
        t20_seconds=scalars.get("decay.t20_seconds"),
        t30_seconds=scalars.get("decay.t30_seconds"),
        tail_level_dbfs=scalars.get("decay.tail_level_dbfs"),
        band_slopes_db_per_second=(
            scalars.get("decay.band_slope_low_db_per_second"),
            scalars.get("decay.band_slope_mid_db_per_second"),
            scalars.get("decay.band_slope_high_db_per_second"),
        ),
        unavailable_metrics=tuple(profile["unavailable"]),
    )


def compare_wav_files(reference_path: str | Path, candidate_path: str | Path) -> dict[str, Any]:
    """Full multi-metric comparison of a reference/candidate guitar WAV pair."""
    ref_sr, ref = load_wav(reference_path)
    cand_sr, cand = load_wav(candidate_path)
    if ref_sr != cand_sr:
        raise ValueError(
            f"Sample-rate mismatch ({ref_sr} Hz vs {cand_sr} Hz); resample explicitly and record the method"
        )
    ref_profile = measure_audio(ref_sr, ref)
    cand_profile = measure_audio(cand_sr, cand)
    ref_scalars, cand_scalars = ref_profile["scalars"], cand_profile["scalars"]

    def delta(key: str) -> float | None:
        a, b = ref_scalars.get(key), cand_scalars.get(key)
        if a is None or b is None:
            return None
        return float(b - a)

    f0_ref = ref_scalars.get("pitch.fundamental_hz")
    f0_cand = cand_scalars.get("pitch.fundamental_hz")
    f0_cents = (
        1200.0 * math.log2(f0_cand / f0_ref) if f0_ref and f0_cand else None
    )
    centroid_ref = ref_scalars.get("core.spectral_centroid_hz")
    centroid_cand = cand_scalars.get("core.spectral_centroid_hz")
    centroid_delta = (
        float(centroid_cand - centroid_ref)
        if centroid_ref is not None and centroid_cand is not None else None
    )
    centroid_pct = (
        100.0 * centroid_delta / max(centroid_ref, 1e-9)
        if centroid_delta is not None else None
    )

    try:
        timbre = timbre_distance(ref, cand, ref_sr)
    except ValueError as exc:
        timbre = {"error": str(exc)}

    comparison: dict[str, Any] = {
        # Backward-compatible keys.
        "fundamental_error_cents": f0_cents,
        "onset_delta_ms": delta("core.onset_ms"),
        "spectral_centroid_delta_hz": centroid_delta,
        "spectral_centroid_delta_percent": centroid_pct,
        "decay_slope_delta_db_per_second": delta("decay.slope_db_per_second"),
        "mean_log_spectral_distance_db": timbre.get("mean_log_spectral_distance_db"),
        "candidate_clipped_sample_ratio": cand_scalars.get("core.clipped_sample_ratio"),
        # W2-02-C extensions.
        "attack": {
            "attack_time_delta_ms": delta("attack.attack_time_ms"),
            "peak_time_delta_ms": delta("attack.peak_time_ms"),
            "spectral_flux_mean_delta": delta("attack.spectral_flux_mean"),
            "spectral_flux_peak_delta": delta("attack.spectral_flux_peak"),
            "centroid_mean_delta_hz": delta("attack.centroid_mean_hz"),
        },
        "decay": {
            "t20_delta_seconds": delta("decay.t20_seconds"),
            "t30_delta_seconds": delta("decay.t30_seconds"),
            "tail_level_delta_dbfs": delta("decay.tail_level_dbfs"),
            "band_slope_low_delta_db_per_second": delta("decay.band_slope_low_db_per_second"),
            "band_slope_mid_delta_db_per_second": delta("decay.band_slope_mid_db_per_second"),
            "band_slope_high_delta_db_per_second": delta("decay.band_slope_high_db_per_second"),
        },
        "pitch": {
            "inharmonicity_delta_b": delta("pitch.inharmonicity_b"),
            "harmonic_deviation_delta_cents": delta("pitch.harmonic_deviation_mean_abs_cents"),
        },
        "timbre": timbre,
    }
    return {
        "classification": "SYNTHETIC_OR_REFERENCE_WAV_PAIR_ANALYSIS",
        "sample_rate_hz": ref_sr,
        "reference": asdict(analyze_audio(ref_sr, ref)),
        "candidate": asdict(analyze_audio(cand_sr, cand)),
        "reference_trajectories": _named_trajectories(ref_profile),
        "candidate_trajectories": _named_trajectories(cand_profile),
        "comparison": comparison,
        "limitations": [
            "Multi-metric per-pair analysis; still not a polyphonic-transcription or perceptual model.",
            "No automatic resampling, time stretching, room matching or perceptual loudness matching.",
            "Metrics do not certify guitar authenticity or replace controlled listening tests.",
            "MCD-style log-spectral distance is one distance among several, never a single total score.",
        ],
    }


def _named_trajectories(profile: dict[str, Any]) -> dict[str, Any]:
    return {"attack": profile["trajectories"].get("attack.centroid_trajectory_hz"),
            "decay_energy_envelope_db": profile["trajectories"].get("decay.energy_envelope_db")}


# ---------------------------------------------------------------------------
# Polyphony / chord
# ---------------------------------------------------------------------------
def _prominent_peaks(frequencies: np.ndarray, magnitude: np.ndarray,
                     min_prominence_db: float = 6.0) -> list[float]:
    peak_floor = float(np.max(magnitude))
    if peak_floor < 1e-10:
        raise ValueError("Spectrum is silent")
    threshold = peak_floor * (10.0 ** (-60.0 / 20.0))
    peaks: list[float] = []
    bin_hz = float(frequencies[1] - frequencies[0])
    for index in range(1, magnitude.size - 1):
        value = magnitude[index]
        if value < threshold:
            continue
        if value >= magnitude[index - 1] and value > magnitude[index + 1]:
            if 20.0 * math.log10(value / max(magnitude[index - 1], 1e-15)) >= 0.0:
                peaks.append(float((index + _parabolic_peak(magnitude, index)) * bin_hz))
    return peaks


def _polyphony_structure(frequencies: np.ndarray, magnitude: np.ndarray,
                         expected: Sequence[float], sample_rate: int,
                         tolerance_cents: float, max_harmonics: int) -> dict[str, Any]:
    nyquist = sample_rate / 2.0
    grid: list[float] = []
    for f0 in expected:
        for harmonic in range(1, max_harmonics + 1):
            center = f0 * harmonic
            if center < nyquist * 0.98:
                grid.append(center)

    def aligned(freq: float) -> bool:
        return any(abs(1200.0 * math.log2(freq / g)) <= tolerance_cents for g in grid if g > 0)

    peaks = _prominent_peaks(frequencies, magnitude)
    aligned_peaks = [p for p in peaks if aligned(p)]
    purity = (len(aligned_peaks) / len(peaks)) if peaks else None

    # String coupling proxy: fraction of one note's harmonic series that
    # coincides (within tolerance) with another expected note's series.
    couplings: list[float] = []
    for i, fa in enumerate(expected):
        for j, fb in enumerate(expected):
            if i >= j:
                continue
            overlaps = 0
            measured = 0
            for harmonic in range(1, max_harmonics + 1):
                center = fa * harmonic
                if center >= nyquist * 0.98:
                    break
                measured += 1
                if any(
                    abs(1200.0 * math.log2(center / (fb * h2))) <= tolerance_cents
                    for h2 in range(1, max_harmonics + 1)
                    if fb * h2 < nyquist * 0.98
                ):
                    overlaps += 1
            if measured:
                couplings.append(overlaps / measured)
    return {
        "prominent_peak_count": len(peaks),
        "aligned_peak_count": len(aligned_peaks),
        "harmonic_purity": purity,
        "spurious_peak_ratio": (1.0 - purity) if purity is not None else None,
        "string_coupling_index": (float(np.mean(couplings)) if couplings else None),
    }


def analyze_chord_audio(
    sample_rate: int,
    audio: np.ndarray,
    expected_frequencies_hz: list[float] | tuple[float, ...],
    tolerance_cents: float = 45.0,
    max_harmonics: int = 8,
) -> dict[str, Any]:
    """Evaluate a known chord voicing by harmonic evidence around each expected note.

    This is a reference-conditioned diagnostic, not blind polyphonic transcription.
    Expected fundamentals must come from trusted score/MIDI/annotation metadata.
    """
    signal = _to_float_mono(audio)
    if sample_rate < 8000:
        raise ValueError("Sample rate must be at least 8 kHz")
    expected = [float(f) for f in expected_frequencies_hz]
    if not expected or any(not np.isfinite(f) or f <= 0.0 for f in expected):
        raise ValueError("expected_frequencies_hz must contain positive finite values")
    if len(expected) > 12:
        raise ValueError("Chord analysis is limited to 12 expected notes")
    onset = _onset_index(signal, sample_rate)
    frequencies, magnitude = _stable_spectrum(signal, sample_rate, onset)

    note_results: list[dict[str, Any]] = []
    nyquist = sample_rate / 2.0
    for target in sorted(expected):
        cents_ratio = 2.0 ** (tolerance_cents / 1200.0)
        lo, hi = target / cents_ratio, target * cents_ratio
        fundamental_mask = (frequencies >= lo) & (frequencies <= hi)
        if not np.any(fundamental_mask):
            raise ValueError(f"FFT resolution cannot resolve expected note {target:.3f} Hz")
        local_indices = np.flatnonzero(fundamental_mask)
        peak_index = int(local_indices[np.argmax(magnitude[fundamental_mask])])
        delta = _parabolic_peak(magnitude, peak_index)
        bin_hz = float(frequencies[1] - frequencies[0])
        estimated = float((peak_index + delta) * bin_hz)
        cents_error = float(1200.0 * math.log2(estimated / target)) if estimated > 0 else 0.0

        harmonic_scores: list[float] = []
        for harmonic in range(1, max_harmonics + 1):
            center = target * harmonic
            if center >= nyquist:
                break
            # Integrate a narrow frequency neighborhood to tolerate FFT-bin alignment.
            width = max(sample_rate / 16384.0 * 1.6, center * 0.006)
            mask = (frequencies >= center - width) & (frequencies <= center + width)
            harmonic_scores.append(float(np.max(magnitude[mask])) if np.any(mask) else 0.0)
        weights = np.asarray([1.0 / (i + 1) for i in range(len(harmonic_scores))])
        score = float(np.sum(np.asarray(harmonic_scores) * weights))
        note_results.append({
            "expected_f0_hz": target,
            "estimated_f0_hz": estimated,
            "cents_error": cents_error,
            "harmonic_salience": score,
            "harmonics_measured": len(harmonic_scores),
            "within_tolerance": abs(cents_error) <= tolerance_cents,
        })

    saliences = np.asarray([n["harmonic_salience"] for n in note_results], dtype=np.float64)
    max_salience = float(np.max(saliences)) if saliences.size else 0.0
    normalized = saliences / max(max_salience, 1e-12)
    present = normalized >= 0.08
    errors = np.asarray([abs(n["cents_error"]) for n in note_results], dtype=np.float64)
    structure = _polyphony_structure(
        frequencies, magnitude, expected, sample_rate, tolerance_cents, max_harmonics
    )
    return {
        "classification": "REFERENCE_CONDITIONED_CHORD_DIAGNOSTIC",
        "sample_rate_hz": int(sample_rate),
        "onset_ms": float(onset * 1000.0 / sample_rate),
        "expected_note_count": len(expected),
        "detected_note_count": int(np.count_nonzero(present)),
        "coverage_ratio": float(np.mean(present)),
        "mean_absolute_cents_error": float(np.mean(errors)),
        "max_absolute_cents_error": float(np.max(errors)),
        "polyphony": structure,
        "notes": note_results,
        "limitations": [
            "Reference-conditioned harmonic evidence; not blind multi-pitch transcription.",
            "Harmonic overlap, room modes, distortion and inharmonicity can cause false positives.",
            "string_coupling_index is a harmonic-series-coincidence proxy, not a physical coupling measurement.",
            "Does not score guitar authenticity or replace listening tests.",
        ],
    }


def analyze_condition_matrix(items: list[dict[str, Any]]) -> dict[str, Any]:
    """Batch a frozen set of note/chord WAVs with register and intensity metadata.

    Each item requires path, register, intensity and articulation. Supply either
    expected_f0_hz for monophonic items or expected_frequencies_hz for chords.
    """
    rows: list[dict[str, Any]] = []
    for item in items:
        required = ("path", "register", "intensity", "articulation")
        missing = [key for key in required if key not in item]
        if missing:
            raise ValueError(f"matrix item missing fields: {', '.join(missing)}")
        sr, audio = load_wav(item["path"])
        if "expected_frequencies_hz" in item:
            metrics: dict[str, Any] = analyze_chord_audio(
                sr, audio, item["expected_frequencies_hz"]
            )
            mode = "chord"
        else:
            metrics = asdict(analyze_audio(sr, audio))
            if "expected_f0_hz" in item:
                expected_f0 = float(item["expected_f0_hz"])
                if expected_f0 <= 0.0:
                    raise ValueError("expected_f0_hz must be positive")
                metrics["expected_f0_hz"] = expected_f0
                metrics["f0_error_cents"] = float(
                    1200.0 * math.log2(metrics["fundamental_hz"] / expected_f0)
                )
            mode = "monophonic"
        rows.append({
            "path": str(item["path"]),
            "register": str(item["register"]),
            "intensity": str(item["intensity"]),
            "articulation": str(item["articulation"]),
            "mode": mode,
            "metrics": metrics,
        })
    groups: dict[str, dict[str, Any]] = {}
    for row in rows:
        key = "|".join((row["register"], row["intensity"], row["articulation"], row["mode"]))
        group = groups.setdefault(key, {"count": 0, "items": []})
        group["count"] += 1
        group["items"].append(row["path"])
    return {
        "classification": "BATCH_CONDITION_MATRIX_ANALYSIS",
        "item_count": len(rows),
        "groups": groups,
        "items": rows,
        "limitations": [
            "Metadata labels are supplied by the caller and are not independently verified.",
            "This report stratifies measurements; it does not set release thresholds.",
        ],
    }


def inspect_note(sample_rate: int, audio: np.ndarray) -> dict[str, Any]:
    """Flat, JSON-friendly per-note profile (scalars + trajectories + notes)."""
    profile = measure_audio(sample_rate, audio)
    out: dict[str, Any] = dict(profile["scalars"])
    out["unavailable_metrics"] = profile["unavailable"]
    out["trajectories"] = profile["trajectories"]
    return out


# ---------------------------------------------------------------------------
# Machine-readable evaluation report
# ---------------------------------------------------------------------------
def _flat_from_note(sample_rate: int, audio: np.ndarray) -> dict[str, Any]:
    return {k: v for k, v in measure_audio(sample_rate, audio)["scalars"].items()}


def _measure_item(item: dict[str, Any]) -> dict[str, Any]:
    if "reference" in item and "candidate" in item:
        ref_sr, ref = load_wav(item["reference"])
        cand_sr, cand = load_wav(item["candidate"])
        if ref_sr != cand_sr:
            raise ValueError(
                f"Sample-rate mismatch ({ref_sr} Hz vs {cand_sr} Hz) in item {item.get('id')!r}"
            )
        ref_s = _flat_from_note(ref_sr, ref)
        cand_s = _flat_from_note(cand_sr, cand)

        def delta(key: str) -> float | None:
            a, b = ref_s.get(key), cand_s.get(key)
            return None if a is None or b is None else float(b - a)

        f0_ref, f0_cand = ref_s.get("pitch.fundamental_hz"), cand_s.get("pitch.fundamental_hz")
        timbre = timbre_distance(ref, cand, ref_sr)
        flat: dict[str, Any] = {
            "pitch.fundamental_error_cents": (
                1200.0 * math.log2(f0_cand / f0_ref) if f0_ref and f0_cand else None
            ),
            "pitch.inharmonicity_delta_b": delta("pitch.inharmonicity_b"),
            "pitch.harmonic_deviation_delta_cents": delta("pitch.harmonic_deviation_mean_abs_cents"),
            "attack.attack_time_delta_ms": delta("attack.attack_time_ms"),
            "attack.centroid_mean_delta_hz": delta("attack.centroid_mean_hz"),
            "attack.spectral_flux_mean_delta": delta("attack.spectral_flux_mean"),
            "decay.slope_delta_db_per_second": delta("decay.slope_db_per_second"),
            "decay.t20_delta_seconds": delta("decay.t20_seconds"),
            "decay.t30_delta_seconds": delta("decay.t30_seconds"),
            "timbre.mean_log_spectral_distance_db": timbre.get("mean_log_spectral_distance_db"),
            "timbre.octave_band_mean_abs_delta_db": timbre["octave_band_delta_db"]["mean_abs_delta_db"],
            "timbre.mel_band_mean_abs_delta_db": timbre["mel_band_delta_db"]["mean_abs_delta_db"],
            "timbre.erb_band_mean_abs_delta_db": timbre["erb_band_delta_db"]["mean_abs_delta_db"],
        }
        return {"flat": flat, "analysis": "pairwise_delta"}

    if "path" in item:
        sr, audio = load_wav(item["path"])
        flat = _flat_from_note(sr, audio)
        if "expected_f0_hz" in item:
            expected = float(item["expected_f0_hz"])
            if expected <= 0.0:
                raise ValueError("expected_f0_hz must be positive")
            f0 = flat.get("pitch.fundamental_hz")
            flat["pitch.f0_error_cents_vs_expected"] = (
                1200.0 * math.log2(f0 / expected) if f0 else None
            )
        if "expected_frequencies_hz" in item:
            chord = analyze_chord_audio(sr, audio, item["expected_frequencies_hz"])
            flat["polyphony.coverage_ratio"] = chord["coverage_ratio"]
            flat["polyphony.mean_absolute_cents_error"] = chord["mean_absolute_cents_error"]
            flat["polyphony.string_coupling_index"] = chord["polyphony"]["string_coupling_index"]
            flat["polyphony.harmonic_purity"] = chord["polyphony"]["harmonic_purity"]
        return {"flat": flat, "analysis": "single_note_profile"}

    raise ValueError(f"item {item.get('id')!r} needs either 'path' or 'reference'+'candidate'")


def _summarize(values: Sequence[float]) -> dict[str, Any]:
    arr = np.asarray(values, dtype=np.float64)
    n = int(arr.size)
    mean = float(arr.mean())
    if n >= 2:
        stdev = float(arr.std(ddof=1))
        sem = stdev / math.sqrt(n)
        ci_low, ci_high = mean - 1.96 * sem, mean + 1.96 * sem
    else:
        stdev, ci_low, ci_high = 0.0, mean, mean
    return {
        "n": n,
        "mean": mean,
        "median": float(np.median(arr)),
        "stdev": stdev,
        "min": float(arr.min()),
        "max": float(arr.max()),
        "p05": float(np.percentile(arr, 5)),
        "p95": float(np.percentile(arr, 95)),
        "ci95_low": float(ci_low),
        "ci95_high": float(ci_high),
    }


def _violates(value: float, rule: dict[str, Any] | None) -> bool:
    if not rule:
        return False
    if "max" in rule and value > float(rule["max"]):
        return True
    if "min" in rule and value < float(rule["min"]):
        return True
    if "max_abs" in rule and abs(value) > float(rule["max_abs"]):
        return True
    return False


def evaluate_dataset(items: Sequence[dict[str, Any]],
                     dataset_version: str | None = None,
                     thresholds: dict[str, Any] | None = None) -> dict[str, Any]:
    """Aggregate per-item measurements into a distribution/CI/failure report.

    Thresholds are optional and supplied by the caller; without them the report
    only describes distributions and never equates any single metric with
    authenticity. No overall score is emitted by design.
    """
    thresholds = thresholds or {}
    collected: dict[str, list[tuple[str, float]]] = {}
    per_item: list[dict[str, Any]] = []
    errors: dict[str, str] = {}

    for index, item in enumerate(items):
        item_id = str(item.get("id", index))
        try:
            result = _measure_item(item)
        except Exception as exc:  # noqa: BLE001 - record and continue
            errors[item_id] = f"{type(exc).__name__}: {exc}"
            per_item.append({"id": item_id, "status": "error"})
            continue
        per_item.append({
            "id": item_id,
            "status": "ok",
            "analysis": result["analysis"],
            "metadata": {k: item[k] for k in ("register", "intensity", "articulation") if k in item},
            "metrics": result["flat"],
        })
        for key, value in result["flat"].items():
            if value is None:
                continue
            if not np.isfinite(value):
                continue
            collected.setdefault(key, []).append((item_id, float(value)))

    metrics_block: dict[str, Any] = {}
    for key, pairs in sorted(collected.items()):
        ids = [p[0] for p in pairs]
        values = [p[1] for p in pairs]
        block = _summarize(values)
        block["unit"] = METRIC_UNITS.get(key, "unknown")
        block["samples"] = ids
        rule = thresholds.get(key)
        if rule:
            block["threshold"] = rule
            failures = [ids[i] for i, v in enumerate(values) if _violates(v, rule)]
            block["failures"] = failures
            block["failure_count"] = len(failures)
        else:
            block["threshold"] = None
            block["failures"] = []
            block["failure_count"] = 0
        metrics_block[key] = block

    return {
        "classification": "GAB_ACOUSTIC_EVALUATION_REPORT",
        "schema_version": REPORT_SCHEMA_VERSION,
        "dataset_version": dataset_version,
        "sample_count": len(items),
        "ok_count": len(per_item) - len(errors),
        "error_count": len(errors),
        "thresholds_applied": bool(thresholds),
        "metrics": metrics_block,
        "errors": errors,
        "items": per_item,
        "scoring_policy": (
            "No single aggregate score. Each metric reports its own distribution, "
            "confidence interval and failing-sample ids; thresholds are caller-supplied."
        ),
        "limitations": [
            "Metrics are best-effort: unmeasurable values are omitted from that metric's distribution.",
            "MCD-style distance is one metric among several and is never a total score.",
            "This report does not set release thresholds (see W2-02-E) and does not replace listening tests.",
        ],
    }


# ---------------------------------------------------------------------------
# CLI
# ---------------------------------------------------------------------------
def _write(payload: Any, output: Path | None) -> None:
    rendered = json.dumps(payload, indent=2, ensure_ascii=False)
    if output:
        output.write_text(rendered + "\n", encoding="utf-8")
    print(rendered)


def main() -> None:
    parser = argparse.ArgumentParser(description="GAB W2-02-C guitar acoustic evaluator")
    sub = parser.add_subparsers(dest="command", required=True)

    p_pairs = sub.add_parser("compare", help="Compare a reference/candidate WAV pair")
    p_pairs.add_argument("reference", type=Path)
    p_pairs.add_argument("candidate", type=Path)
    p_pairs.add_argument("--output", type=Path)

    p_chord = sub.add_parser("chord", help="Reference-conditioned chord diagnostic")
    p_chord.add_argument("wav", type=Path)
    p_chord.add_argument("--freqs", type=float, nargs="+", required=True)
    p_chord.add_argument("--tolerance-cents", type=float, default=45.0)
    p_chord.add_argument("--output", type=Path)

    p_report = sub.add_parser("report", help="Aggregate machine-readable report")
    p_report.add_argument("items", type=Path, help="JSON list of items")
    p_report.add_argument("--dataset-version")
    p_report.add_argument("--thresholds", type=Path)
    p_report.add_argument("--output", type=Path)

    args = parser.parse_args()
    if args.command == "compare":
        _write(compare_wav_files(args.reference, args.candidate), args.output)
    elif args.command == "chord":
        sample_rate, audio = load_wav(args.wav)
        _write(analyze_chord_audio(sample_rate, audio, args.freqs, args.tolerance_cents), args.output)
    elif args.command == "report":
        items = json.loads(Path(args.items).read_text(encoding="utf-8"))
        thresholds = json.loads(args.thresholds.read_text(encoding="utf-8")) if args.thresholds else None
        _write(evaluate_dataset(items, args.dataset_version, thresholds), args.output)


if __name__ == "__main__":
    main()
