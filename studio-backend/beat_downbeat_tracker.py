#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Clean-Room Beat, Tempo & Downbeat Tracker (MIT-Compatible)
替代非商用许可（CC BY-NC-SA）的 madmom 预训练神经网络，纯信号处理实现可商用：
1. SuperFlux 抗揉弦谱通量起音检测（Log-STFT + 频率轴局部最大值抑制 + 自适应门限）
2. 梳状滤波自相关 BPM 估计（含 55–190 BPM 音乐先验抑制倍半拍误判）
3. Ellis (2007) 动态规划（Viterbi DP）全局节拍对齐
4. 节拍级低频能量 + 12 维色度变化率联合推断拍号（4/4 vs 3/4）与强拍（Downbeat）位置
"""

from __future__ import annotations

import io
import wave
from typing import Any, Dict, List, Tuple

import numpy as np
from scipy import ndimage

ENGINE_LICENSE = "Clean-Room MIT (No madmom NC weights)"


def _to_mono(audio: np.ndarray) -> np.ndarray:
    arr = np.asarray(audio, dtype=np.float64)
    if arr.ndim == 2:
        arr = np.mean(arr, axis=0)
    return np.nan_to_num(arr, nan=0.0, posinf=0.0, neginf=0.0)


def _compute_stft(
    x: np.ndarray,
    sr: int,
    n_fft: int = 2048,
    hop_size: int = 512,
) -> Tuple[np.ndarray, np.ndarray]:
    if len(x) < n_fft:
        x = np.pad(x, (0, n_fft - len(x)))
    win = np.hanning(n_fft)
    n_frames = 1 + (len(x) - n_fft) // hop_size
    frames = np.lib.stride_tricks.sliding_window_view(x, n_fft)[::hop_size][:n_frames]
    spec = np.fft.rfft(frames * win[None, :], axis=1)
    mags = np.abs(spec)
    freqs = np.fft.rfftfreq(n_fft, d=1.0 / sr)
    return mags, freqs


def compute_superflux_onset_envelope(
    mags: np.ndarray,
    sr: int,
    hop_size: int = 512,
) -> Tuple[np.ndarray, np.ndarray]:
    """
    SuperFlux 谱通量起音包络：
    - 对数压缩后沿频率轴施加 width=3 最大值滤波，显著抑制吉他揉弦导致的高频泛音颤动；
    - 返回 (全局起音包络, 起音时间戳秒数组)
    """
    log_s = np.log1p(25.0 * mags)
    max_filt = ndimage.maximum_filter1d(log_s, size=3, axis=1)
    diff = np.zeros_like(log_s)
    diff[1:] = np.maximum(0.0, log_s[1:] - max_filt[:-1])
    flux = np.sum(diff, axis=1)

    # 减去局部中值基线，突出干净起音峰值
    med_win = max(5, int(round(0.35 * sr / hop_size)) | 1)
    baseline = ndimage.median_filter(flux, size=med_win)
    onset_env = np.maximum(0.0, flux - baseline)
    p99 = float(np.percentile(onset_env, 99.5)) if onset_env.size else 1.0
    if p99 > 1e-9:
        onset_env = np.clip(onset_env / p99, 0.0, 2.0)

    # 峰值拣选输出离散起音时刻
    min_dist = max(2, int(round(0.06 * sr / hop_size)))
    thresh = max(0.18, float(np.mean(onset_env) + 0.65 * np.std(onset_env)))
    onset_frames: List[int] = []
    for i in range(1, len(onset_env) - 1):
        if onset_env[i] >= thresh and onset_env[i] >= onset_env[i - 1] and onset_env[i] > onset_env[i + 1]:
            if not onset_frames or (i - onset_frames[-1]) >= min_dist:
                onset_frames.append(i)
            elif onset_env[i] > onset_env[onset_frames[-1]]:
                onset_frames[-1] = i

    onset_times = np.array(onset_frames, dtype=np.float64) * (hop_size / float(sr))
    return onset_env, onset_times


def estimate_tempo_bpm(
    onset_env: np.ndarray,
    sr: int,
    hop_size: int = 512,
    min_bpm: float = 55.0,
    max_bpm: float = 190.0,
) -> Tuple[float, float]:
    """
    基于自相关与音乐先验加权的 BPM 估计，返回 (bpm, 置信度)
    """
    n = len(onset_env)
    if n < 16:
        return 100.0, 0.2

    fps = float(sr) / float(hop_size)
    centered = onset_env - np.mean(onset_env)
    acf = np.correlate(centered, centered, mode="full")[n - 1 :]
    if acf[0] > 1e-9:
        acf = acf / acf[0]

    candidate_bpms = np.arange(min_bpm, max_bpm + 0.5, 0.5)
    scores = np.zeros_like(candidate_bpms)
    for idx, bpm in enumerate(candidate_bpms):
        period = (60.0 / bpm) * fps
        # 梳状叠加 1x, 2x, 3x 拍周期增强基频节拍对齐性
        s = 0.0
        for mult, w in ((1, 1.0), (2, 0.55), (3, 0.25)):
            lag = int(round(period * mult))
            if 0 < lag < len(acf):
                s += w * acf[lag]
        # 高斯先验温和倾向于 105 BPM 周边人类常规演奏速度，抑制 190/55 极端八度漂移
        prior = np.exp(-0.5 * ((np.log2(bpm / 108.0)) / 0.65) ** 2)
        scores[idx] = max(0.0, s) * prior

    best_idx = int(np.argmax(scores))
    best_bpm = float(candidate_bpms[best_idx])
    mean_score = float(np.mean(scores)) + 1e-6
    conf = float(np.clip((scores[best_idx] / mean_score - 1.0) / 4.0, 0.15, 0.98))
    return round(best_bpm, 2), round(conf, 3)


def track_beats_dp(
    onset_env: np.ndarray,
    bpm: float,
    sr: int,
    hop_size: int = 512,
    tightness: float = 48.0,
) -> np.ndarray:
    """
    Ellis (2007) 动态规划节拍跟踪，返回节拍时刻（秒）数组
    """
    n = len(onset_env)
    if n < 8:
        return np.array([], dtype=np.float64)

    fps = float(sr) / float(hop_size)
    period = max(4.0, (60.0 / max(40.0, bpm)) * fps)
    lag_min = max(2, int(round(0.62 * period)))
    lag_max = max(lag_min + 1, int(round(1.55 * period)))

    # 将起音包络轻微平滑以容忍轻微微时差
    smooth_env = ndimage.gaussian_filter1d(onset_env, sigma=max(0.8, period * 0.035))
    cum_score = np.copy(smooth_env)
    backlink = np.full(n, -1, dtype=np.int32)

    lags = np.arange(lag_min, lag_max + 1)
    log_ratio = np.log(lags / period)
    penalties = -tightness * (log_ratio ** 2)

    for t in range(lag_min, n):
        valid_mask = (t - lags) >= 0
        c_lags = lags[valid_mask]
        prev_idx = t - c_lags
        cand_scores = cum_score[prev_idx] + penalties[valid_mask]
        best_local = int(np.argmax(cand_scores))
        if cand_scores[best_local] > 0.0:
            cum_score[t] = smooth_env[t] + cand_scores[best_local]
            backlink[t] = prev_idx[best_local]

    tail_start = max(0, n - int(round(2.0 * period)))
    cur = tail_start + int(np.argmax(cum_score[tail_start:]))
    beats_frames: List[int] = []
    while cur >= 0:
        beats_frames.append(cur)
        cur = int(backlink[cur])
    beats_frames.reverse()
    return np.array(beats_frames, dtype=np.float64) * (hop_size / float(sr))


def _compute_beat_features(
    mags: np.ndarray,
    freqs: np.ndarray,
    beat_times: np.ndarray,
    sr: int,
    hop_size: int,
) -> Tuple[np.ndarray, np.ndarray]:
    """
    为每个节拍提取：(低频重音能量, 12维归一化色度)
    """
    low_mask = (freqs >= 35.0) & (freqs <= 230.0)
    low_energy_frames = np.sqrt(np.mean(mags[:, low_mask] ** 2, axis=1) + 1e-12)

    chroma_bins: List[Tuple[int, np.ndarray]] = []
    valid_bins = np.where((freqs >= 65.0) & (freqs <= 1600.0))[0]
    if len(valid_bins) > 0:
        midis = np.round(69.0 + 12.0 * np.log2(freqs[valid_bins] / 440.0)).astype(int)
        pitch_classes = midis % 12
        for pc in range(12):
            chroma_bins.append((pc, valid_bins[pitch_classes == pc]))

    fps = float(sr) / float(hop_size)
    n_beats = len(beat_times)
    beat_low = np.zeros(n_beats, dtype=np.float64)
    beat_chroma = np.zeros((n_beats, 12), dtype=np.float64)

    for i, bt in enumerate(beat_times):
        center = int(round(bt * fps))
        s = max(0, center - 2)
        e = min(mags.shape[0], center + 5)
        if e <= s:
            continue
        beat_low[i] = float(np.max(low_energy_frames[s:e]))
        seg = np.mean(mags[s:e], axis=0)
        c_vec = np.zeros(12, dtype=np.float64)
        for pc, b_idx in chroma_bins:
            if len(b_idx) > 0:
                c_vec[pc] = float(np.sum(seg[b_idx]))
        norm = float(np.linalg.norm(c_vec))
        if norm > 1e-9:
            beat_chroma[i] = c_vec / norm

    return beat_low, beat_chroma


def infer_meter_and_downbeats(
    mags: np.ndarray,
    freqs: np.ndarray,
    beat_times: np.ndarray,
    sr: int,
    hop_size: int = 512,
) -> Tuple[str, int, np.ndarray]:
    """
    结合低频起音强度与和声色度变换率推断拍号（4/4 或 3/4）并定位小节第 1 拍（Downbeats）。
    """
    n_beats = len(beat_times)
    if n_beats < 3:
        return "4/4", 4, beat_times[:1] if n_beats else np.array([], dtype=np.float64)

    beat_low, beat_chroma = _compute_beat_features(mags, freqs, beat_times, sr, hop_size)
    if np.max(beat_low) > 1e-9:
        beat_low = beat_low / np.max(beat_low)

    chroma_diff = np.zeros(n_beats, dtype=np.float64)
    for i in range(1, n_beats):
        chroma_diff[i] = float(np.linalg.norm(beat_chroma[i] - beat_chroma[i - 1]))
    if np.max(chroma_diff) > 1e-9:
        chroma_diff = chroma_diff / np.max(chroma_diff)

    accent_score = 0.65 * beat_low + 0.35 * chroma_diff

    def best_phase_for_meter(meter_beats: int) -> Tuple[int, float]:
        phase_means = np.zeros(meter_beats, dtype=np.float64)
        for p in range(meter_beats):
            vals = accent_score[p::meter_beats]
            phase_means[p] = float(np.mean(vals)) if len(vals) else 0.0
        best_p = int(np.argmax(phase_means))
        others = [phase_means[k] for k in range(meter_beats) if k != best_p]
        contrast = phase_means[best_p] - (float(np.mean(others)) if others else 0.0)
        return best_p, contrast

    p4, c4 = best_phase_for_meter(4)
    p3, c3 = best_phase_for_meter(3)

    if c3 > c4 * 1.15 and c3 > 0.08:
        beats_per_bar = 3
        time_sig = "3/4"
        best_phase = p3
    else:
        beats_per_bar = 4
        time_sig = "4/4"
        best_phase = p4

    downbeats = beat_times[best_phase::beats_per_bar]
    return time_sig, beats_per_bar, downbeats


def track_beats_and_downbeats(audio: np.ndarray, sr: int) -> Dict[str, Any]:
    """
    全流程入口：输入音频数组与采样率，输出 BPM、拍号、节拍与强拍时间轴。
    """
    mono = _to_mono(audio)
    n_fft = 2048
    hop_size = 512
    mags, freqs = _compute_stft(mono, sr=sr, n_fft=n_fft, hop_size=hop_size)
    onset_env, onset_times = compute_superflux_onset_envelope(mags, sr=sr, hop_size=hop_size)
    bpm, confidence = estimate_tempo_bpm(onset_env, sr=sr, hop_size=hop_size)
    beat_times = track_beats_dp(onset_env, bpm=bpm, sr=sr, hop_size=hop_size)
    time_sig, beats_per_bar, downbeat_times = infer_meter_and_downbeats(
        mags, freqs, beat_times, sr=sr, hop_size=hop_size
    )

    return {
        "engine": "cleanroom_superflux_dp_tracker",
        "license": ENGINE_LICENSE,
        "bpm": bpm,
        "time_signature": time_sig,
        "beats_per_bar": beats_per_bar,
        "confidence": confidence,
        "beat_times_sec": [round(float(x), 3) for x in beat_times],
        "downbeat_times_sec": [round(float(x), 3) for x in downbeat_times],
        "onset_times_sec": [round(float(x), 3) for x in onset_times],
    }


def analyze_wav_bytes(raw_wav: bytes) -> Dict[str, Any]:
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
    return track_beats_and_downbeats(audio, sr=sr)
