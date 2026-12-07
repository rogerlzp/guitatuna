#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Clean-Room Time-Stretch & Pitch-Shift DSP Engine (MIT-Compatible)
替代 GPL 授权的 Rubber Band，用于非商业限制的闭源/开源商业应用分发：
- 相位锁定相位声码器（Laroche & Dolson 1999 Peak Phase-Locking）
- 瞬态起音检测与相位重置（Transient Reset），保护吉他拨弦起音颗粒感
- 预留可选 Signalsmith Stretch (MIT) 原生 CLI 扩展钩子（若环境变量 SIGNALSMITH_CLI 存在则优先调用）
"""

from __future__ import annotations

import io
import os
import shutil
import subprocess
import tempfile
import wave
from pathlib import Path
from typing import Any, Dict, Tuple

import numpy as np
from scipy import signal

ENGINE_LICENSE = "Clean-Room MIT (No Rubber Band GPL)"


def _wrap_phase(phi: np.ndarray) -> np.ndarray:
    return (phi + np.pi) % (2.0 * np.pi) - np.pi


def _stft_hann(x: np.ndarray, n_fft: int, hop_size: int) -> Tuple[np.ndarray, np.ndarray]:
    win = np.hanning(n_fft).astype(np.float64)
    # 保证端点连续的对称补零
    pad = n_fft
    x_pad = np.pad(x.astype(np.float64), (pad, pad), mode="constant")
    n_frames = 1 + max(0, (len(x_pad) - n_fft) // hop_size)
    frames = np.lib.stride_tricks.sliding_window_view(x_pad, n_fft)[::hop_size][:n_frames]
    spec = np.fft.rfft(frames * win[None, :], axis=1)  # shape (n_frames, n_bins)
    return spec, win


def _istft_hann(spec: np.ndarray, win: np.ndarray, n_fft: int, hop_size: int, orig_pad: int) -> np.ndarray:
    n_frames = spec.shape[0]
    out_len = (n_frames - 1) * hop_size + n_fft
    y = np.zeros(out_len, dtype=np.float64)
    w_norm = np.zeros(out_len, dtype=np.float64)
    win_sq = win * win

    time_frames = np.fft.irfft(spec, n=n_fft, axis=1) * win[None, :]
    for i in range(n_frames):
        s = i * hop_size
        y[s : s + n_fft] += time_frames[i]
        w_norm[s : s + n_fft] += win_sq

    valid = w_norm > 1e-8
    y[valid] /= w_norm[valid]
    if len(y) > orig_pad * 2:
        return y[orig_pad:]
    return y


def _stretch_mono(
    x: np.ndarray,
    sr: int,
    rate: float,
    n_fft: int = 2048,
    hop_size: int = 512,
) -> np.ndarray:
    if len(x) == 0:
        return x.copy()
    rate = float(np.clip(rate, 0.4, 2.0))
    target_len = max(1, int(round(len(x) / rate)))
    if abs(rate - 1.0) < 1e-4:
        return x.astype(np.float32, copy=True)

    spec, win = _stft_hann(x, n_fft=n_fft, hop_size=hop_size)
    n_frames, n_bins = spec.shape
    if n_frames < 2:
        idx = np.linspace(0, max(0, len(x) - 1), target_len)
        return np.interp(idx, np.arange(len(x)), x).astype(np.float32)

    mags = np.abs(spec)
    phases = np.angle(spec)
    omega = 2.0 * np.pi * np.arange(n_bins) / float(n_fft)
    expected_advance = omega * hop_size

    # 帧级起音瞬态通量（用于触发瞬态相位重置，防拨弦发糊）
    log_mag = np.log1p(10.0 * mags)
    flux = np.zeros(n_frames, dtype=np.float64)
    flux[1:] = np.sum(np.maximum(0.0, log_mag[1:] - log_mag[:-1]), axis=1)
    med_flux = float(np.median(flux)) + 1e-6
    transient_thresh = med_flux * 2.6 + 0.8

    time_steps = np.arange(0.0, n_frames - 1.0001, rate)
    if len(time_steps) == 0:
        time_steps = np.array([0.0])

    out_spec = np.zeros((len(time_steps), n_bins), dtype=np.complex128)
    synth_phase = phases[0].copy()

    for out_idx, t in enumerate(time_steps):
        m0 = int(np.floor(t))
        m1 = min(m0 + 1, n_frames - 1)
        alpha = t - m0

        mag = (1.0 - alpha) * mags[m0] + alpha * mags[m1]

        if out_idx == 0:
            synth_phase = phases[m0].copy()
        elif flux[m1] > transient_thresh and alpha < rate:
            # 强起音瞬态重置相位，保留拨弦干脆瞬态
            synth_phase = phases[m0].copy()
        else:
            dphi = _wrap_phase(phases[m1] - phases[m0] - expected_advance)
            inst_freq = omega + dphi / float(hop_size)

            # Laroche & Dolson Peak Phase-Locking：锁定局部谱峰，邻近 bin 刚性跟随最近峰相位
            peaks = np.where((mag[1:-1] >= mag[:-2]) & (mag[1:-1] >= mag[2:]))[0] + 1
            if len(peaks) > 0:
                new_phase = synth_phase.copy()
                new_phase[peaks] = synth_phase[peaks] + inst_freq[peaks] * hop_size
                # 为每个频率 bin 分配最近的谱峰（1D 向量化就近匹配）
                nearest_idx = np.searchsorted(peaks, np.arange(n_bins))
                left_idx = np.clip(nearest_idx - 1, 0, len(peaks) - 1)
                right_idx = np.clip(nearest_idx, 0, len(peaks) - 1)
                choose_right = np.abs(peaks[right_idx] - np.arange(n_bins)) < np.abs(
                    peaks[left_idx] - np.arange(n_bins)
                )
                assigned_peak = np.where(choose_right, peaks[right_idx], peaks[left_idx])
                synth_phase = new_phase[assigned_peak] + (phases[m0] - phases[m0][assigned_peak])
            else:
                synth_phase = synth_phase + inst_freq * hop_size

        out_spec[out_idx] = mag * np.exp(1j * synth_phase)

    y = _istft_hann(out_spec, win, n_fft=n_fft, hop_size=hop_size, orig_pad=n_fft)
    if len(y) >= target_len:
        y = y[:target_len]
    else:
        y = np.pad(y, (0, target_len - len(y)))

    peak = float(np.max(np.abs(y))) if len(y) else 0.0
    if peak > 0.98:
        y = y * (0.98 / peak)
    return np.nan_to_num(y, nan=0.0, posinf=0.98, neginf=-0.98).astype(np.float32)


def time_stretch(
    audio: np.ndarray,
    sr: int,
    rate: float,
    n_fft: int = 2048,
    hop_size: int = 512,
) -> np.ndarray:
    """
    不变调变速处理：
    - audio: shape (N,) 单声道 或 (C, N) 多声道 float32
    - rate: 速度倍率 [0.4, 2.0]，rate > 1 变快变短，rate < 1 变慢变长
    """
    arr = np.asarray(audio, dtype=np.float32)
    if arr.ndim == 1:
        return _stretch_mono(arr, sr=sr, rate=rate, n_fft=n_fft, hop_size=hop_size)
    channels = [
        _stretch_mono(arr[ch], sr=sr, rate=rate, n_fft=n_fft, hop_size=hop_size)
        for ch in range(arr.shape[0])
    ]
    min_len = min(len(c) for c in channels)
    return np.stack([c[:min_len] for c in channels], axis=0)


def _resample_to_length(x: np.ndarray, target_len: int) -> np.ndarray:
    if len(x) == target_len:
        return x.astype(np.float32, copy=True)
    if len(x) < 2 or target_len < 2:
        return np.zeros(target_len, dtype=np.float32)
    # 使用高质量抗混叠重采样，保持高频清晰不失真
    resampled = signal.resample(x.astype(np.float64), target_len)
    return np.nan_to_num(resampled, nan=0.0, posinf=0.98, neginf=-0.98).astype(np.float32)


def pitch_shift(
    audio: np.ndarray,
    sr: int,
    semitones: float,
    n_fft: int = 2048,
    hop_size: int = 512,
) -> np.ndarray:
    """
    不变速变调处理：
    - semitones: 升降半音数 [-12.0, +12.0]
    """
    arr = np.asarray(audio, dtype=np.float32)
    semis = float(np.clip(semitones, -12.0, 12.0))
    if abs(semis) < 1e-4:
        return arr.copy()

    shift_factor = 2.0 ** (semis / 12.0)
    stretch_rate = 1.0 / shift_factor
    stretched = time_stretch(arr, sr=sr, rate=stretch_rate, n_fft=n_fft, hop_size=hop_size)

    orig_len = arr.shape[-1]
    if stretched.ndim == 1:
        out = _resample_to_length(stretched, orig_len)
    else:
        out = np.stack(
            [_resample_to_length(stretched[ch], orig_len) for ch in range(stretched.shape[0])],
            axis=0,
        )

    peak = float(np.max(np.abs(out))) if out.size else 0.0
    if peak > 0.98:
        out = out * (0.98 / peak)
    return out.astype(np.float32)


def _try_signalsmith_cli(raw_wav: bytes, rate: float, semitones: float) -> bytes | None:
    cli = os.environ.get("SIGNALSMITH_CLI", "").strip()
    if not cli or not shutil.which(cli):
        return None
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as f_in:
        f_in.write(raw_wav)
        in_path = f_in.name
    out_path = in_path + ".stretched.wav"
    try:
        subprocess.run(
            [cli, in_path, out_path, f"--rate={rate:.4f}", f"--semitones={semitones:.4f}"],
            check=True,
            timeout=30,
        )
        return Path(out_path).read_bytes()
    except Exception:
        return None
    finally:
        for p in (in_path, out_path):
            Path(p).unlink(missing_ok=True)


def process_wav_bytes(
    raw_wav: bytes,
    rate: float = 1.0,
    semitones: float = 0.0,
) -> Tuple[bytes, Dict[str, Any]]:
    """
    直接处理 PCM16 WAV 字节流并返回处理后的 WAV 字节流与元信息。
    """
    rate = float(np.clip(rate, 0.4, 2.0))
    semis = float(np.clip(semitones, -12.0, 12.0))

    cli_bytes = _try_signalsmith_cli(raw_wav, rate, semis)
    if cli_bytes is not None:
        return cli_bytes, {
            "engine": "signalsmith_stretch_cli",
            "license": "MIT",
            "rate": rate,
            "semitones": semis,
        }

    with wave.open(io.BytesIO(raw_wav), "rb") as wf:
        ch = wf.getnchannels()
        sr = wf.getframerate()
        sw = wf.getsampwidth()
        frames = wf.readframes(wf.getnframes())
    if sw != 2:
        raise ValueError("仅支持 16-bit PCM WAV 输入")

    pcm = np.frombuffer(frames, dtype=np.int16).astype(np.float32) / 32768.0
    if ch > 1:
        audio = pcm.reshape(-1, ch).T
    else:
        audio = pcm

    if abs(semis) >= 1e-4:
        audio = pitch_shift(audio, sr=sr, semitones=semis)
    if abs(rate - 1.0) >= 1e-4:
        audio = time_stretch(audio, sr=sr, rate=rate)

    if audio.ndim == 2:
        interleaved = np.clip(audio.T.reshape(-1) * 32767.0, -32767, 32767).astype(np.int16)
    else:
        interleaved = np.clip(audio * 32767.0, -32767, 32767).astype(np.int16)

    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf_out:
        wf_out.setnchannels(ch)
        wf_out.setsampwidth(2)
        wf_out.setframerate(sr)
        wf_out.writeframes(interleaved.tobytes())

    return buf.getvalue(), {
        "engine": "cleanroom_phase_locked_pv",
        "license": ENGINE_LICENSE,
        "sample_rate": sr,
        "channels": ch,
        "rate": rate,
        "semitones": semis,
        "duration_sec": round(float(audio.shape[-1]) / float(sr), 3),
    }
