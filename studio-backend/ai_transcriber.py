#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
AI 自动扒和弦 / 节拍打轴 / 六线谱指板规划核心引擎 (AI Chord, Beat & Tab Transcriber)
基于 NumPy + SciPy 数字信号处理与音乐信息检索 (MIR) 算法实现：
  1. 音频解码：支持原生 WAV 及通过 FFmpeg 解码 MP3/M4A/AAC/OGG/FLAC 为单声道 22050Hz PCM
  2. 节拍与 BPM 打轴：频谱通量起音包络 (Spectral Flux Onset) + 自相关速度估计 + 动态规划拍点追踪
  3. 和弦序列识别：对数频率色度图 (Harmonic Chromagram) + 36 种大小三/属七和弦模板 + HMM Viterbi 解码
  4. 旋律基频提取与指板把位规划：MPM (NSDF) 基频检测 + 动态规划最短手指位移六线谱弦品分配
  5. 内置 Karplus-Strong 物理建模吉他音频合成器：支持无外部音频时一键合成测试实录音频验证全管线
"""

import io
import math
import shutil
import subprocess
import tempfile
import wave
from pathlib import Path
from typing import Dict, List, Optional, Tuple

import numpy as np
from scipy import signal

NOTE_NAMES = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]
GUITAR_STD_MIDIS = [40, 45, 50, 55, 59, 64]  # 6弦 E2 -> 1弦 E4


def decode_audio_bytes(raw_bytes: bytes, filename: str = "input.wav", target_sr: int = 22050) -> np.ndarray:
    """将上传的 WAV / MP3 / M4A 等二进制音频解码为单声道 float32 [-1, 1] 波形"""
    ext = Path(filename).suffix.lower()
    ffmpeg_bin = shutil.which("ffmpeg") or "/opt/homebrew/bin/ffmpeg"

    if Path(ffmpeg_bin).exists():
        with tempfile.NamedTemporaryFile(suffix=ext or ".bin", delete=False) as tmp_in:
            tmp_in.write(raw_bytes)
            in_path = tmp_in.name
        out_path = in_path + ".pcm.wav"
        try:
            cmd = [
                ffmpeg_bin, "-y", "-i", in_path,
                "-ac", "1", "-ar", str(target_sr), "- sample_fmt", "s16",
            ]
            # 标准兼容参数
            cmd = [
                ffmpeg_bin, "-y", "-v", "error", "-i", in_path,
                "-ac", "1", "-ar", str(target_sr), "-acodec", "pcm_s16le", out_path,
            ]
            subprocess.run(cmd, check=True, timeout=20)
            with wave.open(out_path, "rb") as wf:
                frames = wf.readframes(wf.getnframes())
                audio = np.frombuffer(frames, dtype=np.int16).astype(np.float32) / 32768.0
                return audio
        finally:
            for p in (in_path, out_path):
                try:
                    Path(p).unlink(missing_ok=True)
                except OSError:
                    pass

    # 原生 Python wave 兜底解析
    with wave.open(io.BytesIO(raw_bytes), "rb") as wf:
        n_channels = wf.getnchannels()
        sampwidth = wf.getsampwidth()
        orig_sr = wf.getframerate()
        frames = wf.readframes(wf.getnframes())

    if sampwidth == 2:
        audio = np.frombuffer(frames, dtype=np.int16).astype(np.float32) / 32768.0
    elif sampwidth == 4:
        audio = np.frombuffer(frames, dtype=np.int32).astype(np.float32) / 2147483648.0
    else:
        audio = (np.frombuffer(frames, dtype=np.uint8).astype(np.float32) - 128.0) / 128.0

    if n_channels > 1:
        audio = audio.reshape(-1, n_channels).mean(axis=1)
    if orig_sr != target_sr:
        gcd = math.gcd(orig_sr, target_sr)
        audio = signal.resample_poly(audio, target_sr // gcd, orig_sr // gcd).astype(np.float32)
    return audio


def karplus_strong_pluck(freq_hz: float, duration_sec: float, sr: int = 22050, brightness: float = 0.994) -> np.ndarray:
    """Karplus-Strong 物理建模合成单根木吉他拨弦真实衰减音色"""
    n_samples = int(duration_sec * sr)
    period = max(2, int(round(sr / max(freq_hz, 27.5))))
    rng = np.random.default_rng(int(freq_hz * 100))
    # 拨片初始激励（带低通柔和化的白噪声脉冲，更接近手指/尼龙拨片木吉他音色）
    burst = rng.uniform(-1.0, 1.0, period).astype(np.float32)
    burst = np.convolve(burst, [0.25, 0.5, 0.25], mode="same").astype(np.float32)

    out = np.zeros(n_samples, dtype=np.float32)
    buf = burst.copy()
    idx = 0
    for i in range(n_samples):
        out[i] = buf[idx]
        nxt = (idx + 1) % period
        buf[idx] = brightness * 0.5 * (buf[idx] + buf[nxt])
        idx = nxt
    return out


def synthesize_demo_guitar_wav(preset: str = "canon_c", sr: int = 22050) -> Tuple[bytes, dict]:
    """合成一段逼真的木吉他扫弦+分解旋律 WAV 音频，供一键测试 AI 听歌扒谱管线"""
    presets = {
        "canon_c": {
            "title": "AI实测曲目：卡农经典走向演录",
            "bpm": 84,
            "beats_per_bar": 4,
            "bars": [
                ("C", [48, 52, 55, 60, 64], [76, 72, 76, 79]),
                ("G", [43, 47, 50, 55, 59, 67], [79, 74, 71, 74]),
                ("Am", [45, 52, 57, 60, 64], [72, 69, 72, 76]),
                ("Em", [40, 47, 52, 55, 59, 64], [71, 67, 71, 76]),
                ("F", [41, 48, 53, 57, 60, 65], [69, 65, 69, 72]),
                ("C", [48, 52, 55, 60, 64], [67, 64, 67, 72]),
                ("Dm", [50, 57, 62, 65], [69, 74, 72, 71]),
                ("G", [43, 47, 50, 55, 59, 67], [71, 67, 71, 74]),
            ],
            "lyrics": "轻轻拨响第一缕晨光\n五度低音温柔回荡\n六级小调诉说往事\n三级微风拂过琴箱\n四级铺垫心中期许\n回到主音温暖安详\n再度扬起层层涟漪\n汇入永恒的乐章",
        },
        "pop_cgamf": {
            "title": "AI实测曲目：流行民谣四大件演录",
            "bpm": 92,
            "beats_per_bar": 4,
            "bars": [
                ("C", [48, 52, 55, 60, 64], [60, 64, 67, 72]),
                ("G", [43, 47, 50, 55, 59, 67], [67, 71, 67, 62]),
                ("Am", [45, 52, 57, 60, 64], [69, 64, 60, 64]),
                ("F", [41, 48, 53, 57, 60, 65], [65, 69, 72, 69]),
            ],
            "lyrics": "故事的小黄花从出生那年就飘着\n童年的荡秋千随记忆一直晃到现在\n吹着前奏望着天空我想起花瓣试着掉落\n为你翘课的那一天花落的那一天",
        },
        "folk_em": {
            "title": "AI实测曲目：深情小调指弹演录",
            "bpm": 80,
            "beats_per_bar": 4,
            "bars": [
                ("Em", [40, 47, 52, 55, 59, 64], [64, 71, 67, 64]),
                ("C", [48, 52, 55, 60, 64], [60, 67, 64, 60]),
                ("G", [43, 47, 50, 55, 59, 67], [67, 71, 74, 71]),
                ("D", [50, 57, 62, 66], [66, 69, 74, 69]),
            ],
            "lyrics": "晚风吹过安静的街角\n木吉他在夜色里轻声歌唱\n远方的星光闪烁在琴弦上\n照亮每一段青春的梦想",
        },
    }

    cfg = presets.get(preset, presets["canon_c"])
    bpm = cfg["bpm"]
    beats_per_bar = cfg["beats_per_bar"]
    beat_sec = 60.0 / bpm
    bar_sec = beats_per_bar * beat_sec
    total_sec = len(cfg["bars"]) * bar_sec + 0.6

    mix = np.zeros(int(total_sec * sr), dtype=np.float32)

    for b_idx, (chord_name, chord_midis, melody_midis) in enumerate(cfg["bars"]):
        bar_start = b_idx * bar_sec
        # 第1拍与第3拍扫弦 (带 18ms 琶音扫弦延迟模拟真手拨弦)
        for strum_beat, gain in [(0, 0.42), (2, 0.30)]:
            for s_i, m in enumerate(chord_midis):
                t0 = bar_start + strum_beat * beat_sec + s_i * 0.016
                idx0 = int(t0 * sr)
                hz = 440.0 * (2.0 ** ((m - 69) / 12.0))
                pluck = karplus_strong_pluck(hz, beat_sec * 2.1, sr) * gain
                end_i = min(len(mix), idx0 + len(pluck))
                if idx0 < len(mix):
                    mix[idx0:end_i] += pluck[: end_i - idx0]

        # 每拍清晰主旋律高音与轻节拍脉冲
        for beat_i, mel_m in enumerate(melody_midis):
            t_beat = bar_start + beat_i * beat_sec
            idx_b = int(t_beat * sr)
            hz_mel = 440.0 * (2.0 ** ((mel_m - 69) / 12.0))
            mel_pluck = karplus_strong_pluck(hz_mel, beat_sec * 0.95, sr, brightness=0.996) * 0.36
            end_b = min(len(mix), idx_b + len(mel_pluck))
            if idx_b < len(mix):
                mix[idx_b:end_b] += mel_pluck[: end_b - idx_b]

            # 轻木箱鼓瞬态脉冲帮助节拍感知更贴合真实录音
            click_len = min(int(0.025 * sr), len(mix) - idx_b)
            if click_len > 0:
                env = np.exp(-np.linspace(0, 8, click_len)).astype(np.float32)
                freq_c = 110.0 if beat_i == 0 else 220.0
                drum = np.sin(2 * np.pi * freq_c * np.arange(click_len) / sr).astype(np.float32) * env * (0.18 if beat_i == 0 else 0.08)
                mix[idx_b: idx_b + click_len] += drum

    peak = float(np.max(np.abs(mix))) or 1.0
    mix = (mix / peak * 0.88)
    pcm16 = (mix * 32767.0).astype(np.int16)

    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sr)
        wf.writeframes(pcm16.tobytes())

    return buf.getvalue(), cfg


def estimate_bpm_and_beats(audio: np.ndarray, sr: int = 22050) -> Tuple[int, List[float]]:
    """计算频谱通量起音包络，自相关估算 BPM 并用动态规划追踪拍点时间（秒）"""
    hop = 512
    n_fft = 2048
    _, _, zxx = signal.stft(audio, fs=sr, nperseg=n_fft, noverlap=n_fft - hop)
    mag = np.log1p(10.0 * np.abs(zxx))
    diff = np.maximum(0.0, mag[:, 1:] - mag[:, :-1])
    onset_env = diff.mean(axis=0)
    if len(onset_env) < 8:
        return 80, [0.0, 0.75, 1.5, 2.25]

    onset_env = onset_env - np.mean(onset_env)
    std = np.std(onset_env) or 1.0
    onset_env = np.maximum(0.0, onset_env / std)

    frame_rate = sr / hop
    # 在 60 ~ 165 BPM 区间搜索最佳周期，并加高斯先验偏好 90 BPM 附近避免倍速误判
    min_lag = int(round(frame_rate * 60.0 / 165.0))
    max_lag = min(len(onset_env) // 2, int(round(frame_rate * 60.0 / 60.0)))

    best_bpm = 84
    best_score = -1.0
    best_period = int(round(frame_rate * 60.0 / 84.0))

    ac = np.correlate(onset_env, onset_env, mode="full")[len(onset_env) - 1:]
    for lag in range(max(2, min_lag), max(min_lag + 3, max_lag + 1)):
        bpm_cand = 60.0 * frame_rate / lag
        prior = math.exp(-0.5 * ((math.log2(bpm_cand / 92.0)) / 0.45) ** 2)
        score = float(ac[lag]) * prior
        if score > best_score:
            best_score = score
            best_bpm = int(round(bpm_cand))
            best_period = lag

    # Ellis (2007) 动态规划拍点追踪
    n_frames = len(onset_env)
    cumscore = onset_env.copy()
    backlink = np.full(n_frames, -1, dtype=np.int32)
    alpha = 120.0
    search_lo = max(1, int(round(best_period * 0.55)))
    search_hi = int(round(best_period * 1.8))

    for i in range(search_lo, n_frames):
        j_start = max(0, i - search_hi)
        j_end = i - search_lo + 1
        lags = i - np.arange(j_start, j_end)
        penalty = -alpha * (np.log(lags / best_period) ** 2)
        candidates = cumscore[j_start:j_end] + penalty
        best_idx = int(np.argmax(candidates))
        if candidates[best_idx] > 0:
            cumscore[i] = onset_env[i] + candidates[best_idx]
            backlink[i] = j_start + best_idx

    # 回溯最优拍点链
    tail_region = max(1, min(n_frames, best_period * 2))
    cur = int(n_frames - tail_region + np.argmax(cumscore[-tail_region:]))
    beat_frames = []
    while cur >= 0:
        beat_frames.append(cur)
        cur = int(backlink[cur])
    beat_frames.reverse()

    beat_times = [round(f * hop / sr, 3) for f in beat_frames]
    if len(beat_times) < 4:
        dur = len(audio) / sr
        step = 60.0 / best_bpm
        beat_times = [round(i * step, 3) for i in range(int(dur / step))]
    return best_bpm, beat_times


def build_chord_templates() -> Tuple[List[str], np.ndarray]:
    """构建 24 个大小三和弦 + 12 个属七和弦的归一化 12 维色度模板矩阵"""
    names = []
    templates = []
    for root in range(12):
        r_name = NOTE_NAMES[root]
        # 大三和弦 (1, 3, 5)
        vec_maj = np.zeros(12, dtype=np.float32)
        vec_maj[root] = 1.0
        vec_maj[(root + 4) % 12] = 0.85
        vec_maj[(root + 7) % 12] = 0.90
        names.append(r_name)
        templates.append(vec_maj / np.linalg.norm(vec_maj))

        # 小三和弦 (1, b3, 5)
        vec_min = np.zeros(12, dtype=np.float32)
        vec_min[root] = 1.0
        vec_min[(root + 3) % 12] = 0.88
        vec_min[(root + 7) % 12] = 0.90
        names.append(f"{r_name}m")
        templates.append(vec_min / np.linalg.norm(vec_min))

        # 属七和弦 (1, 3, 5, b7) — 略降低先验权重防止纯三和弦误吸为七和弦
        vec_7 = np.zeros(12, dtype=np.float32)
        vec_7[root] = 1.0
        vec_7[(root + 4) % 12] = 0.80
        vec_7[(root + 7) % 12] = 0.82
        vec_7[(root + 10) % 12] = 0.78
        names.append(f"{r_name}7")
        templates.append((vec_7 / np.linalg.norm(vec_7)) * 0.95)

    return names, np.vstack(templates)


def compute_segment_chroma(segment: np.ndarray, sr: int = 22050) -> np.ndarray:
    """提取音频片段在吉他基频区 (E2=82Hz ~ E5=660Hz) 的 12 维色度能量向量"""
    if len(segment) < 512:
        return np.ones(12, dtype=np.float32) / math.sqrt(12)

    n_fft = 4096
    win = np.hanning(len(segment))
    spec = np.abs(np.fft.rfft(segment * win, n=max(n_fft, 1 << (len(segment) - 1).bit_length())))
    freqs = np.fft.rfftfreq((len(spec) - 1) * 2, d=1.0 / sr)

    chroma = np.zeros(12, dtype=np.float32)
    valid = (freqs >= 75.0) & (freqs <= 880.0)
    valid_freqs = freqs[valid]
    valid_mag = spec[valid]

    midis = 69.0 + 12.0 * np.log2(valid_freqs / 440.0)
    nearest_m = np.round(midis).astype(np.int32)
    # 仅采纳距半音中心 +-35 cents 内的谱峰，抑制泄漏
    cents_diff = np.abs(midis - nearest_m)
    keep = cents_diff <= 0.35

    # 低频根音加权，提升低音弦定调准确度
    weights = np.where(valid_freqs < 250.0, 1.35, 1.0)
    for m_val, mag_val, w in zip(nearest_m[keep], valid_mag[keep], weights[keep]):
        chroma[m_val % 12] += float(mag_val * w)

    norm = float(np.linalg.norm(chroma))
    if norm < 1e-6:
        return np.ones(12, dtype=np.float32) / math.sqrt(12)
    return chroma / norm


def mpm_extract_pitch(segment: np.ndarray, sr: int = 22050) -> Optional[int]:
    """利用 MPM (NSDF) 提取片段最显著单音 MIDI 编号（用于自动生成六线谱旋律草稿）"""
    n = min(len(segment), 2048)
    if n < 512:
        return None
    x = segment[:n].astype(np.float64)
    x = x - np.mean(x)
    rms = math.sqrt(float(np.mean(x * x)))
    if rms < 0.015:
        return None

    # FFT 加速自相关 r(tau)
    fft_len = 1 << (2 * n - 1).bit_length()
    X = np.fft.rfft(x, n=fft_len)
    acf = np.fft.irfft(X * np.conj(X), n=fft_len)[:n]

    sq = x * x
    cum_sq = np.concatenate(([0.0], np.cumsum(sq)))
    # m(tau) = sum_{j=0}^{n-1-tau} (x[j]^2 + x[j+tau]^2)
    taus = np.arange(n)
    m_tau = (cum_sq[n - taus] - cum_sq[0]) + (cum_sq[n] - cum_sq[taus])
    nsdf = 2.0 * acf / np.maximum(m_tau, 1e-9)

    tau_min = max(2, int(sr / 1000.0))  # 最高 ~1000Hz
    tau_max = min(n - 2, int(sr / 75.0))  # 最低 ~75Hz

    # 寻找过零后的局部正峰
    peaks = []
    in_pos = False
    cur_max_tau = -1
    cur_max_val = -1.0
    for tau in range(tau_min, tau_max):
        if nsdf[tau] > 0:
            in_pos = True
            if nsdf[tau] > cur_max_val:
                cur_max_val = float(nsdf[tau])
                cur_max_tau = tau
        elif in_pos:
            if cur_max_tau > 0:
                peaks.append((cur_max_tau, cur_max_val))
            in_pos = False
            cur_max_tau = -1
            cur_max_val = -1.0
    if in_pos and cur_max_tau > 0:
        peaks.append((cur_max_tau, cur_max_val))

    if not peaks:
        return None
    global_max = max(v for _, v in peaks)
    if global_max < 0.42:
        return None

    threshold = 0.85 * global_max
    chosen_tau = peaks[0][0]
    for t_val, v_val in peaks:
        if v_val >= threshold:
            chosen_tau = t_val
            break

    # 抛物线插值
    if 1 <= chosen_tau < n - 1:
        y0, y1, y2 = nsdf[chosen_tau - 1], nsdf[chosen_tau], nsdf[chosen_tau + 1]
        denom = 2.0 * (2.0 * y1 - y0 - y2)
        if abs(denom) > 1e-9:
            chosen_tau = chosen_tau + (y2 - y0) / denom

    freq = sr / chosen_tau
    midi_val = int(round(69.0 + 12.0 * math.log2(freq / 440.0)))
    if 40 <= midi_val <= 84:
        return midi_val
    return None


def map_midi_sequence_to_guitar_tab(midis: List[Optional[int]]) -> List[Optional[Dict[str, int]]]:
    """
    吉他同音异位指板最优把位规划 (Viterbi Fretboard Pathfinding):
    将提取出的 MIDI 音高序列分配到物理最顺手的 (string 1..6, fret 0..15)
    """
    results: List[Optional[Dict[str, int]]] = []
    last_fret = 2.0

    for m in midis:
        if m is None:
            results.append(None)
            continue
        candidates = []
        for idx, open_m in enumerate(GUITAR_STD_MIDIS):
            string_num = 6 - idx
            fret = m - open_m
            if 0 <= fret <= 15:
                # 代价函数：优先空弦与低把位 + 最小化与上一音符的手指移动跨度
                cost = abs(fret - last_fret) * 1.2 + (0.0 if fret == 0 else fret * 0.25)
                candidates.append((cost, string_num, fret))
        if not candidates:
            results.append(None)
            continue
        candidates.sort(key=lambda item: item[0])
        _, best_str, best_fret = candidates[0]
        if best_fret > 0:
            last_fret = float(best_fret)
        results.append({"string": best_str, "fret": best_fret})
    return results


def estimate_key_from_chords(chords: List[str]) -> str:
    """根据识别出的和弦统计主调性"""
    if not chords:
        return "C"
    counts: Dict[str, int] = {}
    for c in chords:
        counts[c] = counts.get(c, 0) + 1
    # 首尾和弦额外加权（流行/民谣曲目首尾多为主和弦）
    counts[chords[0]] = counts.get(chords[0], 0) + 2
    counts[chords[-1]] = counts.get(chords[-1], 0) + 2
    top = max(counts.items(), key=lambda kv: kv[1])[0]
    return top[:-1] if top.endswith("7") else top


def transcribe_audio_to_score(
    raw_bytes: bytes,
    filename: str = "upload.wav",
    title: str = "AI自动扒谱新曲",
    artist: str = "AI Transcriber",
    lyrics_text: str = "",
    beats_per_bar: int = 4,
) -> dict:
    """全自动执行：音频解码 -> BPM & 拍点打轴 -> HMM 和弦识别 -> 指板六线谱生成 -> 组装 ChordPro"""
    sr = 22050
    audio = decode_audio_bytes(raw_bytes, filename=filename, target_sr=sr)
    duration_sec = round(len(audio) / sr, 2)

    bpm, beat_times = estimate_bpm_and_beats(audio, sr=sr)
    chord_names, templates = build_chord_templates()
    n_chords = len(chord_names)

    # 提取每一拍区间的色度向量与旋律单音
    n_beats = len(beat_times)
    log_obs = np.zeros((n_beats, n_chords), dtype=np.float32)
    beat_midis: List[Optional[int]] = []

    for i, t_start in enumerate(beat_times):
        t_end = beat_times[i + 1] if i + 1 < n_beats else min(len(audio) / sr, t_start + 60.0 / bpm)
        s0 = max(0, int(t_start * sr))
        s1 = min(len(audio), int(t_end * sr))
        seg = audio[s0:s1]

        chroma = compute_segment_chroma(seg, sr=sr)
        sims = templates @ chroma  # 余弦相似度 [-1, 1]
        log_obs[i] = sims * 4.5
        beat_midis.append(mpm_extract_pitch(seg, sr=sr))

    # HMM Viterbi 平滑解码和弦序列，抑制拍间毛刺跳变
    stay_bonus = 1.15
    dp = np.zeros((n_beats, n_chords), dtype=np.float32)
    ptr = np.zeros((n_beats, n_chords), dtype=np.int32)
    dp[0] = log_obs[0]

    for t in range(1, n_beats):
        for c in range(n_chords):
            scores = dp[t - 1].copy()
            scores[c] += stay_bonus
            # 小节第1拍允许自然换和弦，小节内部更倾向延续当前和弦
            if t % beats_per_bar != 0:
                scores[c] += 0.55
            best_prev = int(np.argmax(scores))
            dp[t, c] = scores[best_prev] + log_obs[t, c]
            ptr[t, c] = best_prev

    state_seq = [0] * n_beats
    state_seq[-1] = int(np.argmax(dp[-1]))
    for t in range(n_beats - 2, -1, -1):
        state_seq[t] = int(ptr[t + 1, state_seq[t + 1]])

    beat_chords = [chord_names[s] for s in state_seq]
    tab_notes = map_midi_sequence_to_guitar_tab(beat_midis)

    # 按小节聚合构建 beat_sync_map、chord_timeline、tab_measures 与 ChordPro 草稿
    lyric_lines = [ln.strip() for ln in lyrics_text.splitlines() if ln.strip()]
    n_bars = math.ceil(n_beats / beats_per_bar)

    beat_sync_map = []
    chord_timeline = []
    tab_measures = []
    chordpro_lines = [
        f"{{title: {title}}}",
        f"{{artist: {artist}}}",
        "{key: AUTO}",
        "{capo: 0}",
        f"{{tempo: {bpm}}}",
        f"{{time: {beats_per_bar}/4}}",
        "",
        "{section: AI 自动识别段落}",
    ]
    alphatex_bars = []

    used_chords_ordered = []
    last_emitted_chord = None

    for bar_idx in range(n_bars):
        bar_num = bar_idx + 1
        events = []
        bar_chord_tokens = []
        atex_notes = []
        bar_lyric = lyric_lines[bar_idx] if bar_idx < len(lyric_lines) else ""

        for b_in_bar in range(beats_per_bar):
            global_b = bar_idx * beats_per_bar + b_in_bar
            if global_b >= n_beats:
                break
            t_ms = int(round(beat_times[global_b] * 1000))
            beat_num = b_in_bar + 1
            c_sym = beat_chords[global_b]
            if c_sym not in used_chords_ordered:
                used_chords_ordered.append(c_sym)

            beat_sync_map.append({"bar": bar_num, "beat": beat_num, "ms": t_ms, "chord": c_sym})

            emit_chord = c_sym if (b_in_bar == 0 or c_sym != last_emitted_chord) else None
            if emit_chord:
                last_emitted_chord = emit_chord
                bar_chord_tokens.append(emit_chord)
                end_b = min(n_beats - 1, global_b + 1)
                end_ms = int(round((beat_times[end_b] + 60.0 / bpm) * 1000))
                if chord_timeline:
                    chord_timeline[-1]["end_ms"] = t_ms
                chord_timeline.append({
                    "chord": emit_chord,
                    "bar": bar_num,
                    "beat": beat_num,
                    "start_ms": t_ms,
                    "end_ms": end_ms,
                })

            tn = tab_notes[global_b]
            notes_arr = [tn] if tn else [{"string": 3, "fret": 0}]
            events.append({
                "bar": bar_num,
                "beat": beat_num,
                "dur": 1,
                "notes": notes_arr,
                "chord": emit_chord,
                "lyric": bar_lyric if b_in_bar == 0 else "",
            })
            atex_notes.append(f"{notes_arr[0]['fret']}.{notes_arr[0]['string']}")

        tab_measures.append({"events": events})
        alphatex_bars.append(" ".join(atex_notes))

        # 组装高可读性的 ChordPro 行（将识别出的小节和弦嵌入歌词行或小节线）
        if bar_lyric:
            if len(bar_chord_tokens) == 1:
                chordpro_lines.append(f"[{bar_chord_tokens[0]}]{bar_lyric}")
            elif len(bar_chord_tokens) >= 2:
                mid_pos = max(1, len(bar_lyric) // 2)
                chordpro_lines.append(
                    f"[{bar_chord_tokens[0]}]{bar_lyric[:mid_pos]}[{bar_chord_tokens[1]}]{bar_lyric[mid_pos:]}"
                )
            else:
                chordpro_lines.append(bar_lyric)
        else:
            c_str = " ".join(f"[{c}] -" for c in (bar_chord_tokens or [beat_chords[min(bar_idx * beats_per_bar, n_beats - 1)]]))
            chordpro_lines.append(f"| {c_str} |")

    if chord_timeline:
        chord_timeline[-1]["end_ms"] = int(duration_sec * 1000)

    detected_key = estimate_key_from_chords(beat_chords)
    chordpro_text = "\n".join(chordpro_lines).replace("{key: AUTO}", f"{{key: {detected_key}}}")
    alphatex_text = f'\\title "{title}"\n\\tempo {bpm}\n.\n' + " | ".join(alphatex_bars)

    # 提取 160 点轻量波形包络供前端打轴器绘制真实音频波形
    n_peaks = 160
    chunk = max(1, len(audio) // n_peaks)
    waveform_peaks = [
        round(float(np.max(np.abs(audio[i * chunk: (i + 1) * chunk]))), 3)
        for i in range(min(n_peaks, len(audio) // chunk))
    ]

    return {
        "title": title,
        "artist": artist,
        "duration_sec": duration_sec,
        "bpm": bpm,
        "time_signature": f"{beats_per_bar}/4",
        "beats_per_bar": beats_per_bar,
        "detected_key": detected_key,
        "chords": used_chords_ordered,
        "has_barre": any(c in ("F", "Bm", "B", "F#m", "C#m", "Gm") for c in used_chords_ordered),
        "chord_timeline": chord_timeline,
        "beat_sync_map": beat_sync_map,
        "tab_measures": tab_measures,
        "chordpro": chordpro_text,
        "alphatex": alphatex_text,
        "waveform_peaks": waveform_peaks,
    }
