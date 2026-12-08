#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
1:1 引擎渲染 vs 真实人类吉他实录（GuitarSet CC BY 4.0）声学与律动对比基准工具
- 从人类实录的 notes 标注（onset_s / offset_s / midi / string）精准编译为二进制 GPL1
- 从人类真实波形自动反推每个音符起音力度（velocity 28..122），实现同曲、同速、同音符、同力度对照
- 统一归一化至 -16.0 LUFS 后，输出 7 维物理声学差距与人类微律动统计，生成可直接 AB 盲听的 WAV 对照组
"""

from __future__ import annotations

import argparse
import glob
import hashlib
import json
import math
import os
import struct
import subprocess
import wave
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

import numpy as np
from scipy.signal import butter, lfilter, resample_poly

REPO_ROOT = Path(__file__).resolve().parents[1]


def _sha256_file(path: Optional[Path]) -> Optional[str]:
    if path is None or not path.exists() or not path.is_file():
        return None
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def _git_head_commit() -> str:
    try:
        out = subprocess.check_output(
            ["git", "rev-parse", "--short=12", "HEAD"],
            cwd=str(REPO_ROOT),
            stderr=subprocess.DEVNULL,
            text=True,
        ).strip()
        return out or "unknown"
    except Exception:
        return "unknown"


def _default_clips_dir() -> str:
    perm = REPO_ROOT / "private" / "datasets" / "guitarset_ccby" / "selected"
    if perm.exists():
        return str(perm)
    return "/tmp/guitarset_ccby/selected"

GPL1_MAGIC = 0x314C5047  # "GPL1" LE
DEFAULT_PPQ = 960
HEADER_FMT = "<IHHHHIIIII"
EVENT_FMT = "<iiBBBBBBbB"
assert struct.calcsize(HEADER_FMT) == 32
assert struct.calcsize(EVENT_FMT) == 16

BANDS_HZ: List[Tuple[str, float, float]] = [
    ("sub_body_60_120", 60.0, 120.0),
    ("wood_warmth_120_260", 120.0, 260.0),
    ("box_mud_260_550", 260.0, 550.0),
    ("mid_body_550_1800", 550.0, 1800.0),
    ("pick_clarity_1800_4500", 1800.0, 4500.0),
    ("air_sparkle_4500_14000", 4500.0, 14000.0),
]


def read_wav_float(path: str | Path, target_sr: int = 48000) -> Tuple[np.ndarray, int]:
    """读取 PCM16/PCM24/float WAV 并重采样至 48kHz mono float32。"""
    with wave.open(str(path), "rb") as wf:
        ch = wf.getnchannels()
        sw = wf.getsampwidth()
        sr = wf.getframerate()
        n = wf.getnframes()
        raw = wf.readframes(n)

    if sw == 2:
        arr = np.frombuffer(raw, dtype="<i2").astype(np.float32) / 32768.0
    elif sw == 4:
        arr = np.frombuffer(raw, dtype="<i4").astype(np.float32) / 2147483648.0
    elif sw == 3:
        b = np.frombuffer(raw, dtype=np.uint8).reshape(-1, 3)
        vals = (b[:, 0].astype(np.int32) | (b[:, 1].astype(np.int32) << 8) | (b[:, 2].astype(np.int32) << 16))
        vals = np.where(vals >= 0x800000, vals - 0x1000000, vals)
        arr = vals.astype(np.float32) / 8388608.0
    else:
        raise ValueError(f"Unsupported sample width {sw} in {path}")

    if ch > 1:
        arr = arr.reshape(-1, ch).mean(axis=1)

    if sr != target_sr and len(arr) > 16:
        g = math.gcd(int(sr), int(target_sr))
        up = int(target_sr) // g
        down = int(sr) // g
        arr = resample_poly(arr, up, down).astype(np.float32)
        sr = target_sr

    return arr, sr


def write_wav_mono_pcm16(path: str | Path, mono: np.ndarray, sr: int = 48000) -> None:
    clipped = np.clip(mono, -0.999, 0.999)
    pcm = np.round(clipped * 32767.0).astype("<i2")
    with wave.open(str(path), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sr)
        wf.writeframes(pcm.tobytes())


def estimate_lufs_k_weighted(mono: np.ndarray, sr: int = 48000) -> float:
    """近似 ITU-R BS.1770 K-加权响度估算，确保真人与合成在同响度起跑线上对比。"""
    if len(mono) < 128:
        return -70.0
    nyq = 0.5 * sr
    # 轻量级 K-weight 近似：38Hz HPF + 1.6kHz +4dB 预加重
    b_hp, a_hp = butter(2, 38.0 / nyq, btype="highpass")
    x = lfilter(b_hp, a_hp, mono.astype(np.float64))
    # 一阶高频架近似
    alpha = math.exp(-2.0 * math.pi * 1680.0 / sr)
    hi = x - np.concatenate([[0.0], alpha * x[:-1]])
    kw = x + 0.58 * hi
    ms = float(np.mean(kw * kw))
    if ms <= 1e-12:
        return -70.0
    return -0.691 + 10.0 * math.log10(ms)


def normalize_to_lufs(mono: np.ndarray, target_lufs: float = -16.0, sr: int = 48000) -> np.ndarray:
    cur = estimate_lufs_k_weighted(mono, sr)
    if cur <= -65.0:
        return mono.copy()
    gain_db = max(-24.0, min(24.0, target_lufs - cur))
    gain = 10.0 ** (gain_db / 20.0)
    out = mono * gain
    peak = float(np.max(np.abs(out))) if len(out) else 0.0
    if peak > 0.95:
        out = out * (0.95 / peak)
    return out.astype(np.float32)


def compile_notes_to_gpl1(
    notes: List[Dict[str, Any]],
    duration_s: float,
    bpm: float = 120.0,
    human_pcm: Optional[np.ndarray] = None,
    sr: int = 48000,
    infer_articulations: bool = True,
    infer_palm_mute: bool = True,
    infer_fret_noise: bool = True,
) -> bytes:
    """将真实吉他注记编译为 C++ EngineTypes.h 100% 兼容的 GPL1 二进制播放计划。"""
    use_pm = bool(infer_articulations and infer_palm_mute)
    use_fn = bool(infer_articulations and infer_fret_noise)
    safe_bpm = max(40, min(240, int(round(bpm if bpm > 0 else 120.0))))
    ppq = DEFAULT_PPQ
    ticks_per_sec = safe_bpm * ppq / 60.0
    sorted_notes = sorted(notes, key=lambda n: float(n["onset_s"]))

    # 如果提供人类实录波形，反推每个音符的起音局部能量并映射至 velocity 40..118
    local_energies: List[float] = []
    if human_pcm is not None and len(human_pcm) > 0:
        win_len = int(0.065 * sr)
        for n in sorted_notes:
            s_idx = max(0, int((float(n["onset_s"]) - 0.004) * sr))
            e_idx = min(len(human_pcm), s_idx + win_len)
            seg = human_pcm[s_idx:e_idx]
            rms = float(np.sqrt(np.mean(seg * seg))) if len(seg) > 0 else 0.05
            local_energies.append(rms)
        p10 = float(np.percentile(local_energies, 10)) if local_energies else 0.01
        p95 = float(np.percentile(local_energies, 95)) if local_energies else 0.1
        span = max(1e-5, p95 - p10)
    else:
        p10, span = 0.0, 1.0

    raw_events: List[Tuple[int, int, int, int, int, int, int, int, int]] = []
    max_end_tick = int(round(max(1.0, duration_s) * ticks_per_sec))

    # Build clusters of close onsets (<= 55ms) for fair comping palm-mute & chord-shift fret-noise inference
    clusters: List[List[int]] = []
    for idx, n in enumerate(sorted_notes):
        t = max(0.0, float(n["onset_s"]))
        if not clusters or (t - float(sorted_notes[clusters[-1][-1]]["onset_s"])) > 0.055:
            clusters.append([idx])
        else:
            clusters[-1].append(idx)

    note_is_palm_mute = [False] * len(sorted_notes)
    if use_pm:
        for cl in clusters:
            if len(cl) >= 2:
                for idx in cl:
                    onset_s = max(0.0, float(sorted_notes[idx]["onset_s"]))
                    raw_dur = max(0.055, float(sorted_notes[idx]["offset_s"]) - onset_s)
                    if raw_dur <= 0.130:
                        note_is_palm_mute[idx] = True

    prev_chord_cluster_t: Optional[float] = None
    prev_chord_med_midi: Optional[float] = None

    for cl in clusters:
        cl_t = max(0.0, float(sorted_notes[cl[0]]["onset_s"]))
        if use_fn and len(cl) >= 2:
            med_midi = float(np.median([float(sorted_notes[i]["midi"]) for i in cl]))
            if (
                prev_chord_cluster_t is not None
                and prev_chord_med_midi is not None
                and abs(med_midi - prev_chord_med_midi) >= 3.0
                and (cl_t - prev_chord_cluster_t) >= 0.18
            ):
                fn_t = max(0.0, cl_t - 0.045)
                fn_tick = int(round(fn_t * ticks_per_sec))
                fn_dur = max(36, int(round(0.095 * ticks_per_sec)))
                raw_events.append((fn_tick, fn_dur, 1, 0, max(40, min(74, int(round(med_midi)))), 20, 9, 0, -16))
            prev_chord_cluster_t = cl_t
            prev_chord_med_midi = med_midi

        for idx in cl:
            n = sorted_notes[idx]
            onset_s = max(0.0, float(n["onset_s"]))
            offset_s = max(onset_s + 0.055, float(n["offset_s"]))
            tick = int(round(onset_s * ticks_per_sec))
            dur_ticks = max(32, int(round((offset_s - onset_s) * ticks_per_sec)))
            max_end_tick = max(max_end_tick, tick + dur_ticks)

            midi = max(36, min(96, int(round(float(n["midi"])))))
            # GuitarSet string: 0=LowE .. 5=HighE -> 本引擎 stringChannel 6..1
            gs_str = int(n.get("string", 2))
            string_channel = max(1, min(6, 6 - gs_str))

            if local_energies:
                norm_v = max(0.0, min(1.0, (local_energies[idx] - p10) / span))
                vel = int(round(40 + norm_v * 78))
            else:
                vel = 86

            art = 8 if note_is_palm_mute[idx] else 0
            raw_events.append((tick, dur_ticks, 1, string_channel, midi, vel, art, 0, 0))

    raw_events.sort(key=lambda r: r[0])
    records: List[bytes] = []
    for tick, dur_ticks, stem, str_ch, midi, vel, art, drum, pan in raw_events[:16000]:
        records.append(
            struct.pack(
                EVENT_FMT,
                tick,
                dur_ticks,
                stem,
                str_ch,
                midi,
                vel,
                art,
                drum,
                pan,
                0,
            )
        )

    ticks_per_bar = ppq * 4
    total_bars = max(1, (max_end_tick + ticks_per_bar - 1) // ticks_per_bar)
    total_ticks = total_bars * ticks_per_bar
    header = struct.pack(
        HEADER_FMT,
        GPL1_MAGIC,
        1,
        ppq,
        safe_bpm,
        4,
        total_bars,
        total_ticks,
        len(records),
        0,
        total_ticks,
    )
    return header + b"".join(records)


def extract_groove_stats(notes: List[Dict[str, Any]]) -> Dict[str, float]:
    """从真人演奏笔记中统计扫弦时差、按弦占空比和连奏重叠，供节奏模型参考。"""
    if not notes:
        return {
            "note_count": 0,
            "chord_event_count": 0,
            "strum_spread_mean_ms": 0.0,
            "strum_spread_p90_ms": 0.0,
            "median_note_dur_ms": 0.0,
            "legato_overlap_ratio": 0.0,
        }
    s = sorted(notes, key=lambda n: float(n["onset_s"]))
    durs_ms = [(float(n["offset_s"]) - float(n["onset_s"])) * 1000.0 for n in s]

    clusters: List[List[float]] = []
    cur = [float(s[0]["onset_s"])]
    for n in s[1:]:
        t = float(n["onset_s"])
        if (t - cur[-1]) * 1000.0 <= 60.0:
            cur.append(t)
        else:
            clusters.append(cur)
            cur = [t]
    clusters.append(cur)

    spreads_ms = [(max(c) - min(c)) * 1000.0 for c in clusters if len(c) >= 2]
    overlaps = 0
    for i in range(1, len(s)):
        if float(s[i]["onset_s"]) < float(s[i - 1]["offset_s"]) - 0.015:
            overlaps += 1

    return {
        "note_count": len(s),
        "chord_event_count": len(spreads_ms),
        "strum_spread_mean_ms": round(float(np.mean(spreads_ms)) if spreads_ms else 0.0, 2),
        "strum_spread_p90_ms": round(float(np.percentile(spreads_ms, 90)) if spreads_ms else 0.0, 2),
        "median_note_dur_ms": round(float(np.median(durs_ms)), 1),
        "legato_overlap_ratio": round(overlaps / max(1, len(s) - 1), 3),
    }


def _compute_ltas_and_flux(x: np.ndarray, sr: int = 48000) -> Dict[str, Any]:
    n_fft = 4096
    hop = 1024
    if len(x) < n_fft:
        x = np.pad(x, (0, n_fft - len(x)))
    win = np.hanning(n_fft).astype(np.float64)
    freqs = np.fft.rfftfreq(n_fft, d=1.0 / sr)

    frames = 1 + (len(x) - n_fft) // hop
    psd_acc = np.zeros_like(freqs)
    flux_vals: List[float] = []
    rms_frames_db: List[float] = []
    hi_flatness_vals: List[float] = []
    prev_mag: Optional[np.ndarray] = None
    hi_mask = freqs >= 3500.0

    for i in range(frames):
        seg = x[i * hop : i * hop + n_fft].astype(np.float64)
        rms = float(np.sqrt(np.mean(seg * seg)))
        if rms > 0.008:
            rms_frames_db.append(20.0 * math.log10(rms))
        spec = np.fft.rfft(seg * win)
        mag = np.abs(spec)
        psd = mag * mag
        psd_acc += psd
        if prev_mag is not None:
            diff = np.maximum(0.0, mag - prev_mag)
            flux_vals.append(float(np.sum(diff)))
        prev_mag = mag

        if rms > 0.015:
            hi_p = psd[hi_mask] + 1e-18
            gm = float(np.exp(np.mean(np.log(hi_p))))
            am = float(np.mean(hi_p))
            hi_flatness_vals.append(gm / max(1e-18, am))

    psd_mean = psd_acc / max(1, frames)
    total_e = float(np.sum(psd_mean)) + 1e-18
    band_rel_db: Dict[str, float] = {}
    band_vec: List[float] = []
    for name, f_lo, f_hi in BANDS_HZ:
        mask = (freqs >= f_lo) & (freqs < f_hi)
        be = float(np.sum(psd_mean[mask])) + 1e-18
        db = 10.0 * math.log10(be / total_e)
        band_rel_db[name] = db
        band_vec.append(be / total_e)

    # 16 对数分频向量求整体光谱余弦相似度
    log_edges = np.geomspace(65.0, 14000.0, 17)
    log_vec = np.zeros(16, dtype=np.float64)
    for b in range(16):
        m = (freqs >= log_edges[b]) & (freqs < log_edges[b + 1])
        log_vec[b] = math.log1p(1000.0 * float(np.sum(psd_mean[m])) / total_e)

    flux_p95 = float(np.percentile(flux_vals, 95)) if flux_vals else 0.0
    crest = float(np.max(np.abs(x)) / max(1e-6, float(np.sqrt(np.mean(x * x)))))
    dyn_std = float(np.std(rms_frames_db)) if len(rms_frames_db) > 2 else 0.0
    dyn_p95_p10 = (
        float(np.percentile(rms_frames_db, 95) - np.percentile(rms_frames_db, 10))
        if len(rms_frames_db) > 4
        else 0.0
    )
    hi_flat = float(np.median(hi_flatness_vals)) if hi_flatness_vals else 0.0

    return {
        "band_rel_db": band_rel_db,
        "log_vec": log_vec,
        "flux_p95": flux_p95,
        "crest": crest,
        "dyn_std_db": dyn_std,
        "dyn_p95_p10_db": dyn_p95_p10,
        "hi_flatness": hi_flat,
    }


def compute_acoustic_comparison(
    human_pcm: np.ndarray,
    engine_pcm: np.ndarray,
    sr: int = 48000,
) -> Dict[str, Any]:
    """计算真人吉他实录与引擎输出在 -16 LUFS 对齐后的 7 维声学差距与综合贴近度 (0..100)。"""
    n = min(len(human_pcm), len(engine_pcm))
    if n < sr // 2:
        raise ValueError("音频有效重叠长度不足 0.5s")

    h_norm = normalize_to_lufs(human_pcm[:n], -16.0, sr)
    e_norm = normalize_to_lufs(engine_pcm[:n], -16.0, sr)

    hf = _compute_ltas_and_flux(h_norm, sr)
    ef = _compute_ltas_and_flux(e_norm, sr)

    ltas_delta_db: Dict[str, float] = {}
    abs_errs: List[float] = []
    for name, _, _ in BANDS_HZ:
        d = float(ef["band_rel_db"][name] - hf["band_rel_db"][name])
        ltas_delta_db[name] = round(d, 2)
        abs_errs.append(abs(d))
    ltas_mae_db = float(np.mean(abs_errs))

    h_vec = hf["log_vec"]
    e_vec = ef["log_vec"]
    denom = float(np.linalg.norm(h_vec) * np.linalg.norm(e_vec))
    spec_cosine = float(np.dot(h_vec, e_vec) / denom) if denom > 1e-9 else 0.0

    flux_ratio = float(ef["flux_p95"] / max(1e-6, hf["flux_p95"]))
    crest_ratio = float(ef["crest"] / max(1e-6, hf["crest"]))
    dyn_range_diff_db = float(ef["dyn_p95_p10_db"] - hf["dyn_p95_p10_db"])
    hi_flat_ratio = float(ef["hi_flatness"] / max(1e-6, hf["hi_flatness"]))

    # 多维声学统计相似度评分 (acoustic_stat_similarity_score, 0..100; 仅作频谱/包络统计对照，非主观听感验收)
    p_ltas = min(35.0, ltas_mae_db * 4.5)
    p_cos = max(0.0, (1.0 - spec_cosine) * 60.0)
    p_flux = min(15.0, abs(math.log2(max(0.15, min(6.0, flux_ratio)))) * 10.0)
    p_dyn = min(15.0, abs(dyn_range_diff_db) * 1.4)
    p_tex = min(12.0, abs(math.log2(max(0.15, min(6.0, hi_flat_ratio)))) * 5.0)
    score = max(0.0, min(100.0, 100.0 - p_ltas - p_cos - p_flux - p_dyn - p_tex))

    return {
        "acoustic_stat_similarity_score": round(score, 2),
        "human_proximity_score": round(score, 2),
        "metric_disclaimer": "Multi-dimensional spectral/envelope statistical similarity only; not perceptual human realism.",
        "human_raw_lufs": round(estimate_lufs_k_weighted(human_pcm[:n], sr), 2),
        "engine_raw_lufs": round(estimate_lufs_k_weighted(engine_pcm[:n], sr), 2),
        "spectral_cosine": round(spec_cosine, 4),
        "ltas_mae_db": round(ltas_mae_db, 2),
        "ltas_delta_db": ltas_delta_db,
        "attack_flux_ratio": round(flux_ratio, 3),
        "crest_ratio": round(crest_ratio, 3),
        "dynamic_range_human_db": round(hf["dyn_p95_p10_db"], 2),
        "dynamic_range_engine_db": round(ef["dyn_p95_p10_db"], 2),
        "dynamic_range_diff_db": round(dyn_range_diff_db, 2),
        "hi_band_flatness_human": round(hf["hi_flatness"], 5),
        "hi_band_flatness_engine": round(ef["hi_flatness"], 5),
        "hi_band_flatness_ratio": round(hi_flat_ratio, 3),
    }


def render_with_host_cli(
    renderer_bin: str | Path,
    gpl1_path: str | Path,
    gbank_path: str | Path,
    out_wav_path: str | Path,
    timbre: int = 2,
    speaker: int = 0,
) -> None:
    cmd = [
        str(renderer_bin),
        "--gpl1",
        str(gpl1_path),
        "--gbank",
        str(gbank_path),
        "--out-wav",
        str(out_wav_path),
        "--speaker",
        str(speaker),
        "--timbre",
        str(timbre),
    ]
    res = subprocess.run(cmd, capture_output=True, text=True, check=False)
    if res.returncode != 0:
        raise RuntimeError(f"guitar_song_renderer failed ({res.returncode}): {res.stderr}\n{res.stdout}")


def run_benchmark(
    clips_dir: Path,
    renderer_bin: Path,
    lite_gbank: Path,
    hd_gbank: Optional[Path],
    out_dir: Path,
    infer_articulations: bool = True,
    infer_palm_mute: bool = True,
    infer_fret_noise: bool = True,
    baseline_renderer_bin: Optional[Path] = None,
) -> Dict[str, Any]:
    out_dir.mkdir(parents=True, exist_ok=True)
    meta_files = sorted(glob.glob(str(clips_dir / "*_meta.json")))
    if not meta_files:
        raise FileNotFoundError(f"No *_meta.json found in {clips_dir}")

    results: List[Dict[str, Any]] = []
    for mp in meta_files:
        meta = json.loads(Path(mp).read_text(encoding="utf-8"))
        tid = meta["track_id"]
        wav_path = clips_dir / f"{tid}_mic.wav"
        human_pcm, sr = read_wav_float(wav_path, target_sr=48000)

        gpl1_bytes = compile_notes_to_gpl1(
            notes=meta["notes"],
            duration_s=float(meta["duration_s"]),
            bpm=float(meta.get("tempo_bpm", 120.0)),
            human_pcm=human_pcm,
            sr=sr,
            infer_articulations=infer_articulations,
            infer_palm_mute=infer_palm_mute,
            infer_fret_noise=infer_fret_noise,
        )
        gpl1_path = out_dir / f"{tid}.gpl1"
        gpl1_path.write_bytes(gpl1_bytes)

        human_norm_wav = out_dir / f"{tid}_human.wav"
        write_wav_mono_pcm16(human_norm_wav, normalize_to_lufs(human_pcm, -16.0, sr), sr)

        # Render with Lite V1 gbank on candidate renderer
        lite_raw_wav = out_dir / f"{tid}_engine_lite_raw.wav"
        render_with_host_cli(renderer_bin, gpl1_path, lite_gbank, lite_raw_wav, timbre=2, speaker=0)
        lite_pcm, _ = read_wav_float(lite_raw_wav, target_sr=48000)
        lite_norm_wav = out_dir / f"{tid}_engine_lite.wav"
        write_wav_mono_pcm16(lite_norm_wav, normalize_to_lufs(lite_pcm, -16.0, sr), sr)
        lite_cmp = compute_acoustic_comparison(human_pcm, lite_pcm, sr)

        item: Dict[str, Any] = {
            "track_id": tid,
            "player": meta.get("player"),
            "style": meta.get("style"),
            "tempo_bpm": meta.get("tempo_bpm"),
            "duration_s": round(float(meta.get("duration_s", 0.0)), 2),
            "groove": extract_groove_stats(meta["notes"]),
            "lite_v1": lite_cmp,
        }

        if hd_gbank is not None and hd_gbank.exists():
            hd_raw_wav = out_dir / f"{tid}_engine_hd_raw.wav"
            render_with_host_cli(renderer_bin, gpl1_path, hd_gbank, hd_raw_wav, timbre=2, speaker=0)
            hd_pcm, _ = read_wav_float(hd_raw_wav, target_sr=48000)
            hd_norm_wav = out_dir / f"{tid}_engine_hd.wav"
            write_wav_mono_pcm16(hd_norm_wav, normalize_to_lufs(hd_pcm, -16.0, sr), sr)
            item["hd_v2"] = compute_acoustic_comparison(human_pcm, hd_pcm, sr)

        if baseline_renderer_bin is not None and baseline_renderer_bin.exists():
            base_lite_raw = out_dir / f"{tid}_baseline_lite_raw.wav"
            render_with_host_cli(baseline_renderer_bin, gpl1_path, lite_gbank, base_lite_raw, timbre=2, speaker=0)
            base_lite_pcm, _ = read_wav_float(base_lite_raw, target_sr=48000)
            item["baseline_lite_v1"] = compute_acoustic_comparison(human_pcm, base_lite_pcm, sr)
            if hd_gbank is not None and hd_gbank.exists():
                base_hd_raw = out_dir / f"{tid}_baseline_hd_raw.wav"
                render_with_host_cli(baseline_renderer_bin, gpl1_path, hd_gbank, base_hd_raw, timbre=2, speaker=0)
                base_hd_pcm, _ = read_wav_float(base_hd_raw, target_sr=48000)
                item["baseline_hd_v2"] = compute_acoustic_comparison(human_pcm, base_hd_pcm, sr)

        results.append(item)

    def _agg(key: str) -> Optional[Dict[str, Any]]:
        sub = [r[key] for r in results if key in r]
        if not sub:
            return None
        band_avg = {}
        for bname, _, _ in BANDS_HZ:
            band_avg[bname] = round(float(np.mean([s["ltas_delta_db"][bname] for s in sub])), 2)
        avg_sim = round(float(np.mean([s["acoustic_stat_similarity_score"] for s in sub])), 2)
        return {
            "clip_count": len(sub),
            "avg_stat_similarity_score": avg_sim,
            "avg_proximity_score": avg_sim,
            "avg_spectral_cosine": round(float(np.mean([s["spectral_cosine"] for s in sub])), 4),
            "avg_ltas_mae_db": round(float(np.mean([s["ltas_mae_db"] for s in sub])), 2),
            "avg_band_delta_db": band_avg,
            "avg_attack_flux_ratio": round(float(np.mean([s["attack_flux_ratio"] for s in sub])), 3),
            "avg_dyn_diff_db": round(float(np.mean([s["dynamic_range_diff_db"] for s in sub])), 2),
            "avg_hi_flatness_ratio": round(float(np.mean([s["hi_band_flatness_ratio"] for s in sub])), 3),
        }

    summary = {
        "source": "GuitarSet (Zenodo #3371780 / jhartquist/guitarset, CC BY 4.0)",
        "provenance": {
            "git_commit": _git_head_commit(),
            "clips_dir": str(clips_dir),
            "candidate_renderer": str(renderer_bin),
            "candidate_renderer_sha256": _sha256_file(renderer_bin),
            "baseline_renderer": str(baseline_renderer_bin) if baseline_renderer_bin else None,
            "baseline_renderer_sha256": _sha256_file(baseline_renderer_bin),
            "lite_gbank": str(lite_gbank),
            "lite_gbank_sha256": _sha256_file(lite_gbank),
            "hd_gbank": str(hd_gbank) if hd_gbank else None,
            "hd_gbank_sha256": _sha256_file(hd_gbank),
            "compiler_flags": {
                "infer_articulations": bool(infer_articulations),
                "infer_palm_mute": bool(infer_articulations and infer_palm_mute),
                "infer_fret_noise": bool(infer_articulations and infer_fret_noise),
            },
        },
        "lite_gbank": str(lite_gbank),
        "hd_gbank": str(hd_gbank) if hd_gbank else None,
        "summary_lite_v1": _agg("lite_v1"),
        "summary_hd_v2": _agg("hd_v2"),
        "summary_baseline_lite_v1": _agg("baseline_lite_v1"),
        "summary_baseline_hd_v2": _agg("baseline_hd_v2"),
        "clips": results,
    }
    (out_dir / "benchmark_metrics.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    return summary


def main() -> int:
    parser = argparse.ArgumentParser(description="1:1 引擎 vs GuitarSet 真人吉他多维声学统计对比基准")
    parser.add_argument("--clips-dir", default=_default_clips_dir())
    parser.add_argument("--renderer", default="/tmp/guitar_engine_host_build_verify/guitar_song_renderer")
    parser.add_argument("--baseline-renderer", default="")
    parser.add_argument("--candidate-renderer", default="")
    parser.add_argument("--lite-gbank", default="android-app/app/src/main/assets/samples/guitar_v1.gbank")
    parser.add_argument("--hd-gbank", default="")
    parser.add_argument(
        "--out-dir",
        default="/Users/zhengpingli/.gemini/antigravity/brain/6c2d5121-3668-4939-a879-ebbb5d00de92/scratch/human_vs_engine_ab",
    )
    parser.add_argument("--legacy-compile", action="store_true", help="关闭 PALM_MUTE / FRET_NOISE 自动推理")
    parser.add_argument("--disable-palm-mute", action="store_true", help="仅关闭 PALM_MUTE 推理")
    parser.add_argument("--disable-fret-noise", action="store_true", help="仅关闭 FRET_NOISE 推理")
    args = parser.parse_args()

    hd_path = Path(args.hd_gbank) if args.hd_gbank else None
    cand_bin = Path(args.candidate_renderer) if args.candidate_renderer else Path(args.renderer)
    base_bin = Path(args.baseline_renderer) if args.baseline_renderer else None
    summary = run_benchmark(
        clips_dir=Path(args.clips_dir),
        renderer_bin=cand_bin,
        lite_gbank=Path(args.lite_gbank),
        hd_gbank=hd_path,
        out_dir=Path(args.out_dir),
        infer_articulations=not args.legacy_compile,
        infer_palm_mute=not args.disable_palm_mute,
        infer_fret_noise=not args.disable_fret_noise,
        baseline_renderer_bin=base_bin,
    )
    print(json.dumps({
        "provenance": summary["provenance"],
        "summary_lite_v1": summary["summary_lite_v1"],
        "summary_hd_v2": summary["summary_hd_v2"],
        "summary_baseline_lite_v1": summary["summary_baseline_lite_v1"],
        "summary_baseline_hd_v2": summary["summary_baseline_hd_v2"],
    }, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
