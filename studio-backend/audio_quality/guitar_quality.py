"""Reproducible, first-pass acoustic metrics for monophonic guitar WAV pairs.

This module is a regression-analysis aid, not a perceptual guitar-authenticity
certifier. It deliberately rejects sample-rate mismatches rather than silently
resampling or time-warping the input.
"""
from __future__ import annotations

import argparse
import json
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Any

import numpy as np
from scipy.io import wavfile


@dataclass(frozen=True)
class SignalMetrics:
    sample_rate: int
    duration_seconds: float
    peak: float
    rms: float
    clipped_sample_ratio: float
    onset_ms: float
    fundamental_hz: float
    spectral_centroid_hz: float
    decay_slope_db_per_second: float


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
    if peak < 1e-8:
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


def _spectral_centroid(audio: np.ndarray, sample_rate: int, onset: int) -> float:
    start = onset + int(sample_rate * 0.04)
    length = min(int(sample_rate * 0.30), audio.size - start)
    if length < 64:
        raise ValueError("Not enough audio for spectral centroid")
    segment = audio[start:start + length].astype(np.float64)
    segment *= np.hanning(segment.size)
    magnitude = np.abs(np.fft.rfft(segment, n=max(4096, 1 << (segment.size - 1).bit_length())))
    frequencies = np.fft.rfftfreq(max(4096, 1 << (segment.size - 1).bit_length()), 1.0 / sample_rate)
    total = float(np.sum(magnitude))
    if total < 1e-12:
        raise ValueError("Spectral analysis window is silent")
    return float(np.sum(frequencies * magnitude) / total)


def _decay_slope(audio: np.ndarray, sample_rate: int, onset: int) -> float:
    frame = max(64, int(sample_rate * 0.050))
    hop = max(32, int(sample_rate * 0.025))
    start = onset + int(sample_rate * 0.10)
    if start >= audio.size - frame:
        raise ValueError("Not enough tail audio to estimate decay")
    starts, rms = _rms_frames(audio[start:], frame, hop)
    times = (starts.astype(np.float64) + frame / 2.0) / sample_rate
    db = 20.0 * np.log10(np.maximum(rms, 1e-8))
    valid = (db > np.max(db) - 45.0)
    if np.count_nonzero(valid) < 5:
        raise ValueError("Not enough usable decay frames")
    slope, _ = np.polyfit(times[valid], db[valid], 1)
    return float(slope)


def analyze_audio(sample_rate: int, audio: np.ndarray) -> SignalMetrics:
    audio = _to_float_mono(audio)
    if sample_rate < 8000:
        raise ValueError("Sample rate must be at least 8 kHz")
    onset = _onset_index(audio, sample_rate)
    peak = float(np.max(np.abs(audio)))
    rms = float(np.sqrt(np.mean(audio * audio)))
    return SignalMetrics(
        sample_rate=int(sample_rate),
        duration_seconds=float(audio.size / sample_rate),
        peak=peak,
        rms=rms,
        clipped_sample_ratio=float(np.mean(np.abs(audio) >= 0.999)),
        onset_ms=float(onset * 1000.0 / sample_rate),
        fundamental_hz=_estimate_f0(audio, sample_rate, onset),
        spectral_centroid_hz=_spectral_centroid(audio, sample_rate, onset),
        decay_slope_db_per_second=_decay_slope(audio, sample_rate, onset),
    )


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


def compare_wav_files(reference_path: str | Path, candidate_path: str | Path) -> dict[str, Any]:
    ref_sr, ref = load_wav(reference_path)
    cand_sr, cand = load_wav(candidate_path)
    if ref_sr != cand_sr:
        raise ValueError(
            f"Sample-rate mismatch ({ref_sr} Hz vs {cand_sr} Hz); resample explicitly and record the method"
        )
    ref_metrics = analyze_audio(ref_sr, ref)
    cand_metrics = analyze_audio(cand_sr, cand)
    f0_cents = 1200.0 * np.log2(cand_metrics.fundamental_hz / ref_metrics.fundamental_hz)
    centroid_delta = cand_metrics.spectral_centroid_hz - ref_metrics.spectral_centroid_hz
    decay_delta = cand_metrics.decay_slope_db_per_second - ref_metrics.decay_slope_db_per_second
    return {
        "classification": "SYNTHETIC_OR_REFERENCE_WAV_PAIR_ANALYSIS",
        "sample_rate_hz": ref_sr,
        "reference": asdict(ref_metrics),
        "candidate": asdict(cand_metrics),
        "comparison": {
            "fundamental_error_cents": float(f0_cents),
            "onset_delta_ms": float(cand_metrics.onset_ms - ref_metrics.onset_ms),
            "spectral_centroid_delta_hz": float(centroid_delta),
            "spectral_centroid_delta_percent": float(
                100.0 * centroid_delta / max(ref_metrics.spectral_centroid_hz, 1e-9)
            ),
            "decay_slope_delta_db_per_second": float(decay_delta),
            "mean_log_spectral_distance_db": _log_spectral_distance(
                ref, cand, ref_sr, _onset_index(ref, ref_sr), _onset_index(cand, cand_sr)
            ),
            "candidate_clipped_sample_ratio": cand_metrics.clipped_sample_ratio,
        },
        "limitations": [
            "First-pass monophonic metrics only; not a polyphonic/chord similarity model.",
            "No automatic resampling, time stretching, room matching, or perceptual loudness matching.",
            "Metrics do not certify guitar authenticity or replace controlled listening tests.",
        ],
    }


def main() -> None:
    parser = argparse.ArgumentParser(description="Compare two monophonic guitar WAV files")
    parser.add_argument("reference", type=Path)
    parser.add_argument("candidate", type=Path)
    parser.add_argument("--output", type=Path, help="Optional JSON output path")
    args = parser.parse_args()
    report = compare_wav_files(args.reference, args.candidate)
    rendered = json.dumps(report, indent=2, ensure_ascii=False)
    if args.output:
        args.output.write_text(rendered + "\n", encoding="utf-8")
    print(rendered)


if __name__ == "__main__":
    main()
