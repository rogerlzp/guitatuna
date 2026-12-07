#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
从已审计的 CC0-1.0 开源真实乐器录音构建 `guitar_v1.gbank` (48kHz PCM16_LE):
- 12 个真实木吉他音区锚点 (MIDI 40..73, 每 3 半音 1 锚点, instrument_id = 0)
- 6 个真实指弹电贝斯音区锚点 (MIDI 28..53, instrument_id = 1)
- 8 个真实箱鼓/摇铃鼓组音区 (Kick/Snare/HiHat/Rim x 2 RR, instrument_id = 2)
输出:
  - android-app/app/src/main/assets/samples/guitar_v1.gbank (< 2.8 MB)
  - android-app/app/src/main/assets/samples/MANIFEST.json
"""

from __future__ import annotations

import io
import json
import math
import subprocess
import sys
import wave
from pathlib import Path
from typing import Any, Dict, List, Tuple

import numpy as np
from scipy import signal as _unused_signal  # keep compatibility if needed

BASE_DIR = Path(__file__).resolve().parent.parent.parent
sys.path.insert(0, str(BASE_DIR / "studio-backend"))
import sample_pack_builder  # noqa: E402

SAMPLE_SRC_ROOT = Path("/tmp/freepats_cc0")
OUT_SAMPLES_DIR = BASE_DIR / "android-app" / "app" / "src" / "main" / "assets" / "samples"
SR = 48000

GUITAR_COMMIT = "6f4eb1b092acc88f5448cea1a0001bd07b971af8"
BASS_COMMIT = "8dcb7ea9116f417273ef8c030d15e7b3aa654301"
PERC_COMMIT = "e54eb2912a0d6d4444ab205d52f778e27da0fc96"

# 12 个吉他锚点 (E2..C#5)
GUITAR_ANCHORS: List[Tuple[int, str]] = [
    (40, "E2.flac"),
    (43, "G2.flac"),
    (46, "A2.flac"),   # 从 A2 精准校准至 A#2 (46)
    (49, "D3.flac"),   # 从 D3 精准校准至 C#3 (49)
    (52, "E3.flac"),
    (55, "G3.flac"),
    (58, "A#3.flac"),
    (61, "C#4.flac"),
    (64, "E4.flac"),
    (67, "G4.flac"),
    (70, "A#4.flac"),
    (73, "C#5.flac"),
]

# 6 个指弹电贝斯锚点 (E1..F3)
BASS_ANCHORS: List[Tuple[int, str, int]] = [
    (28, "E.flac", 28),
    (33, "A.flac", 33),
    (38, "D.flac", 38),
    (43, "D#.flac", 39),  # 上移 4 半音至 G2
    (48, "D#.flac", 39),  # 上移 9 半音覆盖中高把位贝斯
    (53, "D#.flac", 39),
]

# 8 个真实箱鼓与摇铃打击乐采样 (piece_id: 1=KICK, 2=SNARE, 3=HIHAT, 4=RIM)
DRUM_ANCHORS: List[Tuple[int, int, str, float, float]] = [
    (1, 0, "CajonFlamenco/107.flac", 0.28, 0.90),  # KICK RR0 (低频箱鼓重击)
    (1, 1, "CajonFlamenco/106.flac", 0.28, 0.90),  # KICK RR1
    (2, 0, "CajonFlamenco/101.flac", 0.24, 0.86),  # SNARE RR0 (箱鼓响弦拍击)
    (2, 1, "CajonFlamenco/102.flac", 0.24, 0.86),  # SNARE RR1
    (3, 0, "EggShaker/soft_04.wav", 0.14, 0.62),   # HIHAT RR0 (手摇沙锤)
    (3, 1, "EggShaker/fast_01.flac", 0.16, 0.62),  # HIHAT RR1
    (4, 0, "CajonFlamenco/217.flac", 0.16, 0.78),  # RIM RR0 (箱鼓木边敲击)
    (4, 1, "CajonFlamenco/218.flac", 0.16, 0.78),  # RIM RR1
]


def decode_audio_48k_mono(path: Path) -> np.ndarray:
    cmd = [
        "/opt/homebrew/bin/ffmpeg",
        "-v", "error",
        "-i", str(path),
        "-ac", "1",
        "-ar", str(SR),
        "-f", "wav",
        "-",
    ]
    proc = subprocess.run(cmd, capture_output=True, check=True)
    with wave.open(io.BytesIO(proc.stdout), "rb") as wf:
        raw = wf.readframes(wf.getnframes())
    return np.frombuffer(raw, dtype=np.int16).astype(np.float64) / 32768.0


def trim_leading_silence(x: np.ndarray, threshold_ratio: float = 0.09, max_keep_sec: float = 1.25) -> np.ndarray:
    peak = float(np.max(np.abs(x)))
    if peak <= 1e-6:
        return x
    idx = int(np.argmax(np.abs(x) > peak * threshold_ratio))
    start = max(0, idx - 24)  # 保留 0.5ms 极短起音前沿，保证瞬态不被切秃
    max_samples = int(round(max_keep_sec * SR))
    return x[start : start + max_samples]


def resample_exact_pitch(x: np.ndarray, measured_hz: float, target_hz: float) -> np.ndarray:
    if measured_hz <= 10.0 or target_hz <= 10.0:
        return x
    step = target_hz / measured_hz
    if abs(step - 1.0) < 1e-4:
        return x
    n_out = max(512, int(math.floor((len(x) - 2) / step)))
    t_out = np.arange(n_out, dtype=np.float64) * step
    # 4 点 Hermite 立方插值（快速且零 scipy 阻塞）
    idx = np.floor(t_out).astype(np.int64)
    t = t_out - idx
    p0 = x[np.clip(idx - 1, 0, len(x) - 1)]
    p1 = x[np.clip(idx, 0, len(x) - 1)]
    p2 = x[np.clip(idx + 1, 0, len(x) - 1)]
    p3 = x[np.clip(idx + 2, 0, len(x) - 1)]
    c0 = p1
    c1 = 0.5 * (p2 - p0)
    c2 = p0 - 2.5 * p1 + 2.0 * p2 - 0.5 * p3
    c3 = 0.5 * (p3 - p0) + 1.5 * (p1 - p2)
    return (((c3 * t + c2) * t + c1) * t + c0).astype(np.float64)


def finalize_pcm16(x: np.ndarray, target_sec: float, target_peak: float, fade_ms: float = 110.0) -> np.ndarray:
    target_len = int(round(target_sec * SR))
    if len(x) > target_len:
        x = x[:target_len].copy()
    else:
        x = x.copy()
    fade_len = min(len(x) // 3, int(round(fade_ms * SR / 1000.0)))
    if fade_len > 8:
        t = np.linspace(0.0, math.pi, fade_len)
        fade = 0.5 * (1.0 + np.cos(t))
        x[-fade_len:] *= fade
    peak = float(np.max(np.abs(x)))
    if peak > 1e-6:
        x = x * (target_peak / peak)
    return np.clip(np.round(x * 32767.0), -32767, 32767).astype(np.int16)


def to_wav_bytes(pcm_i16: np.ndarray) -> bytes:
    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(SR)
        wf.writeframes(pcm_i16.tobytes())
    return buf.getvalue()


def calibrate_to_exact_pitch(x: np.ndarray, target_midi: int, expected_src_hz: float | None = None) -> tuple[np.ndarray, float]:
    exp_hz = sample_pack_builder.midi_to_hz(target_midi)
    probe_ref = expected_src_hz or exp_hz
    cur = x
    for _ in range(2):
        val = sample_pack_builder.validate_wav_sample(
            to_wav_bytes(finalize_pcm16(cur, target_sec=max(0.65, len(cur) / float(SR)), target_peak=0.86, fade_ms=90.0)),
            expected_midi=target_midi,
            max_cents_error=5000.0,
        )
        measured = val.get("measured_hz")
        if measured is None:
            seg = cur[int(SR * 0.08) : min(len(cur), int(SR * 0.35))]
            measured = sample_pack_builder._estimate_pitch_nsdf(seg, SR, probe_ref * 0.50, probe_ref * 1.60)
        if measured is None:
            break
        cur = resample_exact_pitch(cur, measured, exp_hz)
        probe_ref = exp_hz
    return cur, exp_hz


def main() -> None:
    if not SAMPLE_SRC_ROOT.exists():
        raise SystemExit(f"找不到 CC0 源采样目录: {SAMPLE_SRC_ROOT}")

    zones: List[Dict[str, Any]] = []
    manifest: List[Dict[str, Any]] = []

    # 1. 木吉他 12 锚点 (E2..C#5, 每条 0.72s -> 12*69KB = 828KB)
    for target_midi, fname in GUITAR_ANCHORS:
        src = SAMPLE_SRC_ROOT / "guitar" / "samples" / fname
        x = trim_leading_silence(decode_audio_48k_mono(src))
        x_tuned, _ = calibrate_to_exact_pitch(x, target_midi)
        pcm_i16 = finalize_pcm16(x_tuned, target_sec=0.72, target_peak=0.86, fade_ms=110.0)
        val = sample_pack_builder.validate_wav_sample(to_wav_bytes(pcm_i16), expected_midi=target_midi, max_cents_error=2.0)
        if not val["ok"]:
            raise RuntimeError(f"吉他锚点校验失败 midi={target_midi} {fname}: {val}")

        zones.append({
            "instrument_id": 0,
            "midi_note": target_midi,
            "vel_min": 0,
            "vel_max": 127,
            "rr_index": 0,
            "articulation": 0,
            "sample_rate": SR,
            "attack_samples": int(SR * 0.045),
            "fine_tune_cents": 0,
            "pcm_i16": pcm_i16,
        })
        manifest.append({
            "file": f"guitar_midi_{target_midi}.pcm16",
            "instrument": "acoustic_guitar",
            "source_repo": "https://github.com/freepats/spanish-classical-guitar",
            "commit": GUITAR_COMMIT,
            "source_file": f"samples/{fname}",
            "target_midi": target_midi,
            "cents_error": val["cents_error"],
            "license": "CC0",
        })

    # 2. 指弹贝斯 6 锚点 (E1..F3, 每条 0.65s -> ~374KB)
    for target_midi, fname, src_midi in BASS_ANCHORS:
        src = SAMPLE_SRC_ROOT / "bass" / "samples" / "finger" / fname
        x = trim_leading_silence(decode_audio_48k_mono(src))
        src_hz = sample_pack_builder.midi_to_hz(src_midi)
        x_tuned, _ = calibrate_to_exact_pitch(x, target_midi, expected_src_hz=src_hz)
        pcm_i16 = finalize_pcm16(x_tuned, target_sec=0.65, target_peak=0.88, fade_ms=90.0)
        val = sample_pack_builder.validate_wav_sample(to_wav_bytes(pcm_i16), expected_midi=target_midi, max_cents_error=2.0)
        if not val["ok"]:
            raise RuntimeError(f"贝斯锚点校验失败 midi={target_midi} {fname}: {val}")

        zones.append({
            "instrument_id": 1,
            "midi_note": target_midi,
            "vel_min": 0,
            "vel_max": 127,
            "rr_index": 0,
            "articulation": 0,
            "sample_rate": SR,
            "attack_samples": int(SR * 0.045),
            "fine_tune_cents": 0,
            "pcm_i16": pcm_i16,
        })
        manifest.append({
            "file": f"bass_midi_{target_midi}.pcm16",
            "instrument": "finger_bass",
            "source_repo": "https://github.com/freepats/electric-bass-YR",
            "commit": BASS_COMMIT,
            "source_file": f"samples/finger/{fname}",
            "target_midi": target_midi,
            "cents_error": val["cents_error"],
            "license": "CC0",
        })

    # 3. 真实箱鼓与摇铃鼓组 8 音区 (~180KB)
    for piece_id, rr, rel_path, max_sec, target_peak in DRUM_ANCHORS:
        src = SAMPLE_SRC_ROOT / "percussion" / "samples" / rel_path
        x = trim_leading_silence(decode_audio_48k_mono(src), threshold_ratio=0.06)
        dur = min(max_sec, len(x) / float(SR))
        pcm_i16 = finalize_pcm16(x, target_sec=dur, target_peak=target_peak, fade_ms=35.0)
        val = sample_pack_builder.validate_wav_sample(to_wav_bytes(pcm_i16), expected_midi=None)
        if not val["ok"]:
            raise RuntimeError(f"鼓组采样校验失败 {rel_path}: {val}")

        zones.append({
            "instrument_id": 2,
            "midi_note": piece_id,
            "vel_min": 0,
            "vel_max": 127,
            "rr_index": rr,
            "articulation": 0,
            "sample_rate": SR,
            "attack_samples": min(len(pcm_i16), int(SR * 0.025)),
            "fine_tune_cents": 0,
            "pcm_i16": pcm_i16,
        })
        manifest.append({
            "file": f"drum_{piece_id}_rr{rr}.pcm16",
            "instrument": "world_percussion",
            "source_repo": "https://github.com/freepats/world-percussion",
            "commit": PERC_COMMIT,
            "source_file": f"samples/{rel_path}",
            "target_midi": piece_id,
            "cents_error": None,
            "license": "CC0",
        })

    lic_ok, lic_errs = sample_pack_builder.audit_manifest_licenses(manifest)
    if not lic_ok:
        raise RuntimeError(f"许可证审计失败: {lic_errs}")

    blob = sample_pack_builder.pack_gbank_v1(zones, sample_rate=SR)
    unpacked = sample_pack_builder.unpack_gbank_v1(blob)
    assert unpacked["entry_count"] == len(zones) == 26
    assert len(blob) < 2_900_000, f"guitar_v1.gbank 超出 2.8MB 预算: {len(blob)} bytes"

    OUT_SAMPLES_DIR.mkdir(parents=True, exist_ok=True)
    out_gbank = OUT_SAMPLES_DIR / "guitar_v1.gbank"
    out_manifest = OUT_SAMPLES_DIR / "MANIFEST.json"
    out_gbank.write_bytes(blob)
    out_manifest.write_text(
        json.dumps(
            {
                "pack_name": "guitar_v1.gbank",
                "license": "CC0-1.0 Universal (Public Domain)",
                "sample_rate": SR,
                "entry_count": len(zones),
                "size_bytes": len(blob),
                "entries": manifest,
            },
            ensure_ascii=False,
            indent=2,
        ),
        encoding="utf-8",
    )
    print(f"[SUCCESS] Packed {out_gbank} ({len(blob) / 1024:.1f} KB, {len(zones)} CC0 zones, 0 errors)")


if __name__ == "__main__":
    main()
