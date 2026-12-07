#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
CC0 采样包质量校验、许可证审计与 `.gbank` v1 二进制打包工具
- 二进制布局 100% 对齐 android-app/app/src/main/cpp/engine/include/EngineTypes.h：
  * GbankHeader (32 bytes LE): <IHHIIIIII  (magic=0x4B4E4247 "GBNK", version=1, codec=0 PCM16_LE)
  * GbankZoneEntry (24 bytes LE): <BBBBBBHIIIHh
- 许可证硬性拦截 GPL / AGPL / CC BY-NC*，仅放行 CC0 / Public Domain / MIT / Apache-2.0 / Original-Owned
- 自动校验 48kHz PCM16 单声道 WAV、起音前沿静音、以及 NSDF 基频测算 |cents| <= 2.0
"""

from __future__ import annotations

import io
import struct
import wave
import zlib
from typing import Any, Dict, List, Optional, Tuple

import numpy as np

GBANK_MAGIC = 0x4B4E4247  # "GBNK" LE
GBANK_VERSION = 1
GBANK_CODEC_PCM16_LE = 0
GBANK_CODEC_OGG_VORBIS = 1
GBANK_CODEC_IMA_ADPCM = 2

HEADER_FMT = "<IHHIIIIII"
ZONE_FMT = "<BBBBBBHIIIHh"
assert struct.calcsize(HEADER_FMT) == 32
assert struct.calcsize(ZONE_FMT) == 24

_IMA_INDEX_TABLE = (-1, -1, -1, -1, 2, 4, 6, 8, -1, -1, -1, -1, 2, 4, 6, 8)
_IMA_STEP_TABLE = (
    7, 8, 9, 10, 11, 12, 13, 14, 16, 17,
    19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
    50, 55, 60, 66, 73, 80, 88, 97, 107, 118,
    130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
    337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
    876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
    2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358,
    5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
    15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767,
)


def encode_ima_adpcm(pcm_i16: np.ndarray) -> bytes:
    """
    干净室标准 4-bit IMA-ADPCM 编码（对齐 SampleBank.cpp decodeImaAdpcmBlock）：
    4-byte 帧头 (<hBB): initial_predictor (int16), initial_step_index (uint8), 0
    后续按低半字节在前、高半字节在后打包 frameCount - 1 个采样差值。
    """
    arr = np.asarray(pcm_i16, dtype="<i2").tolist()
    n = len(arr)
    if n < 1:
        return b""
    predictor = int(arr[0])
    # 根据初始斜率选择合适起始 step_index，避免首段瞬态失真
    delta0 = abs(arr[1] - predictor) if n > 1 else 64
    step_idx = 0
    while step_idx < 88 and _IMA_STEP_TABLE[step_idx] < delta0:
        step_idx += 1
    out = bytearray(struct.pack("<hBB", predictor, step_idx, 0))
    step_tbl = _IMA_STEP_TABLE
    idx_tbl = _IMA_INDEX_TABLE

    low_nib: Optional[int] = None
    for s in arr[1:]:
        step = step_tbl[step_idx]
        diff = int(s) - predictor
        nib = 0
        if diff < 0:
            nib = 8
            diff = -diff
        vpdiff = step >> 3
        if diff >= step:
            nib |= 4
            diff -= step
            vpdiff += step
        if diff >= (step >> 1):
            nib |= 2
            diff -= (step >> 1)
            vpdiff += (step >> 1)
        if diff >= (step >> 2):
            nib |= 1
            vpdiff += (step >> 2)
        if nib & 8:
            predictor -= vpdiff
        else:
            predictor += vpdiff
        if predictor > 32767:
            predictor = 32767
        elif predictor < -32768:
            predictor = -32768
        step_idx += idx_tbl[nib]
        if step_idx < 0:
            step_idx = 0
        elif step_idx > 88:
            step_idx = 88

        if low_nib is None:
            low_nib = nib
        else:
            out.append(low_nib | (nib << 4))
            low_nib = None
    if low_nib is not None:
        out.append(low_nib)
    return bytes(out)


def decode_ima_adpcm(data: bytes, frame_count: int) -> np.ndarray:
    if frame_count < 1 or len(data) < 4:
        raise ValueError("IMA-ADPCM 数据无效")
    predictor, step_idx, _ = struct.unpack("<hBB", data[:4])
    step_idx = max(0, min(88, step_idx))
    step_tbl = _IMA_STEP_TABLE
    idx_tbl = _IMA_INDEX_TABLE
    out = [predictor]
    for byte in data[4:]:
        for shift in (0, 4):
            if len(out) >= frame_count:
                break
            nib = (byte >> shift) & 0x0F
            step = step_tbl[step_idx]
            diff = step >> 3
            if nib & 1:
                diff += step >> 2
            if nib & 2:
                diff += step >> 1
            if nib & 4:
                diff += step
            if nib & 8:
                predictor -= diff
            else:
                predictor += diff
            if predictor > 32767:
                predictor = 32767
            elif predictor < -32768:
                predictor = -32768
            step_idx = max(0, min(88, step_idx + idx_tbl[nib]))
            out.append(predictor)
    return np.asarray(out[:frame_count], dtype="<i2")

ALLOWED_LICENSES = {
    "CC0",
    "PUBLIC DOMAIN",
    "MIT",
    "APACHE-2.0",
    "BSD-2-CLAUSE",
    "BSD-3-CLAUSE",
    "ORIGINAL-OWNED",
}

BLOCKED_LICENSE_TOKENS = ("GPL", "AGPL", "BY-NC", "NONCOMMERCIAL", "UNKNOWN")


def midi_to_hz(midi: int, a4_hz: float = 440.0) -> float:
    return a4_hz * (2.0 ** ((midi - 69.0) / 12.0))


def _estimate_pitch_nsdf(samples: np.ndarray, sr: int, min_hz: float, max_hz: float) -> Optional[float]:
    n = len(samples)
    if n < 512:
        return None
    tau_min = max(4, int(sr / max_hz))
    tau_max = min(n // 2, int(sr / min_hz))
    if tau_max <= tau_min + 2:
        return None

    x = samples.astype(np.float64)
    nsdf = np.zeros(tau_max + 1, dtype=np.float64)
    for tau in range(tau_min - 1, tau_max + 1):
        seg1 = x[: n - tau]
        seg2 = x[tau:]
        denom = float(np.sum(seg1 * seg1) + np.sum(seg2 * seg2))
        if denom > 1e-9:
            nsdf[tau] = 2.0 * float(np.sum(seg1 * seg2)) / denom

    # 寻找首个高于 0.85 * max 的局部峰
    search = nsdf[tau_min:tau_max]
    if len(search) < 3:
        return None
    max_val = float(np.max(search))
    if max_val < 0.5:
        return None
    thresh = 0.85 * max_val
    peak_tau = None
    for tau in range(tau_min, tau_max):
        if nsdf[tau] >= thresh and nsdf[tau] >= nsdf[tau - 1] and nsdf[tau] >= nsdf[tau + 1]:
            peak_tau = tau
            break
    if peak_tau is None:
        peak_tau = tau_min + int(np.argmax(search))

    # 抛物线亚采样插值
    y0, y1, y2 = nsdf[peak_tau - 1], nsdf[peak_tau], nsdf[peak_tau + 1]
    denom = 2.0 * (y0 - 2.0 * y1 + y2)
    delta = (y0 - y2) / denom if abs(denom) > 1e-12 else 0.0
    refined_tau = peak_tau + np.clip(delta, -0.5, 0.5)
    return float(sr / refined_tau)


def validate_wav_sample(
    wav_bytes: bytes,
    expected_midi: Optional[int] = None,
    max_cents_error: float = 2.0,
) -> Dict[str, Any]:
    """
    校验单条采样 WAV：格式、采样率、前沿静音、峰值与音准偏移。
    """
    with wave.open(io.BytesIO(wav_bytes), "rb") as wf:
        ch = wf.getnchannels()
        sr = wf.getframerate()
        sw = wf.getsampwidth()
        n_frames = wf.getnframes()
        raw = wf.readframes(n_frames)

    if sw != 2:
        return {"ok": False, "reason": f"必须为 16-bit PCM (实际 {sw*8}-bit)"}
    if ch != 1:
        return {"ok": False, "reason": f"必须为单声道 (实际 {ch} 声道)"}
    if sr != 48000:
        return {"ok": False, "reason": f"推荐采样率 48000Hz (实际 {sr}Hz)"}
    if n_frames < 1024:
        return {"ok": False, "reason": "采样过短 (< 1024 frames)"}

    pcm_i16 = np.frombuffer(raw, dtype=np.int16)
    pcm_f = pcm_i16.astype(np.float64) / 32768.0
    peak = float(np.max(np.abs(pcm_f)))
    if peak < 0.05:
        return {"ok": False, "reason": "信号电平过弱"}

    # 检查前沿静音
    onset_idx = int(np.argmax(np.abs(pcm_f) > peak * 0.08))
    leading_silence_ms = round((onset_idx * 1000.0) / sr, 2)

    measured_hz = None
    cents_error = None
    pitch_ok = True
    if expected_midi is not None:
        exp_hz = midi_to_hz(expected_midi)
        win_len = 8192 if exp_hz < 95.0 else 4096
        s = min(max(0, len(pcm_f) - win_len), max(onset_idx, int(sr * 0.06)))
        seg = pcm_f[max(0, s) : max(0, s) + min(win_len, len(pcm_f) - max(0, s))]
        measured_hz = _estimate_pitch_nsdf(seg, sr, exp_hz * 0.65, exp_hz * 1.45)
        if measured_hz is None:
            pitch_ok = False
        else:
            cents_error = round(1200.0 * float(np.log2(measured_hz / exp_hz)), 2)
            pitch_ok = abs(cents_error) <= max_cents_error

    ok = pitch_ok and leading_silence_ms <= 5.0
    return {
        "ok": ok,
        "sample_rate": sr,
        "channels": ch,
        "frames": n_frames,
        "duration_sec": round(n_frames / float(sr), 3),
        "peak": round(peak, 4),
        "leading_silence_ms": leading_silence_ms,
        "measured_hz": round(measured_hz, 3) if measured_hz else None,
        "cents_error": cents_error,
        "pcm_i16": pcm_i16,
    }


def audit_manifest_licenses(
    entries: List[Dict[str, Any]],
    max_pitch_shift_semitones: float = 3.5,
    enforce_provenance: bool = False,
) -> Tuple[bool, List[str]]:
    """
    审计采样资产清单许可证与来源/移调边界：
    - 严禁 GPL / AGPL / CC BY-NC* / 来源不明素材进入分发包；
    - 可选强制来源追溯（source_repo + source_file）及移调跨度限制（防止单一样本大幅拉扯失真）。
    """
    errors: List[str] = []
    for idx, item in enumerate(entries):
        name = str(item.get("file", f"item_{idx}"))
        lic = str(item.get("license", "")).strip().upper()
        if not lic:
            errors.append(f"{name}: 缺少 license 字段")
            continue
        if any(tok in lic for tok in BLOCKED_LICENSE_TOKENS):
            errors.append(f"{name}: 禁止使用非商用或传染性开源许可 ({lic})")
            continue
        if lic not in ALLOWED_LICENSES:
            errors.append(f"{name}: 许可未在白名单中 ({lic})")
            continue
        if enforce_provenance:
            if not item.get("source_repo") or not item.get("source_file"):
                errors.append(f"{name}: 缺少 source_repo 或 source_file 来源追溯字段")
        src_midi = item.get("source_midi")
        tgt_midi = item.get("target_midi")
        if src_midi is not None and tgt_midi is not None:
            shift = abs(float(tgt_midi) - float(src_midi))
            if shift > max_pitch_shift_semitones:
                errors.append(
                    f"{name}: 移调跨度过大 ({shift:.1f} > {max_pitch_shift_semitones:.1f} 半音)"
                )
    return len(errors) == 0, errors


def pack_gbank_v1(
    zones: List[Dict[str, Any]],
    sample_rate: int = 48000,
    codec: int = GBANK_CODEC_PCM16_LE,
) -> bytes:
    """
    打包与 C++ SampleBank::loadGbankV1 完全字节兼容的 `.gbank` v1 二进制文件。
    支持 codec=0 (PCM16_LE) 与 codec=2 (IMA_ADPCM 4:1)。
    """
    if not zones:
        raise ValueError("zones 不能为空")
    if codec not in (GBANK_CODEC_PCM16_LE, GBANK_CODEC_IMA_ADPCM):
        raise ValueError(f"不支持的 codec: {codec}")

    header_size = struct.calcsize(HEADER_FMT)
    entry_size = struct.calcsize(ZONE_FMT)
    table_end = header_size + len(zones) * entry_size
    payload_offset = (table_end + 15) & ~15
    pad_bytes = b"\x00" * (payload_offset - table_end)

    entry_chunks: List[bytes] = []
    payload_chunks: List[bytes] = []
    cur_data_offset = 0

    for z in zones:
        pcm = np.asarray(z["pcm_i16"], dtype="<i2")
        frame_count = len(pcm)
        if frame_count < 16:
            raise ValueError("zone frameCount 必须 >= 16")
        raw_bytes = encode_ima_adpcm(pcm) if codec == GBANK_CODEC_IMA_ADPCM else pcm.tobytes()

        sr_override = int(z.get("sample_rate", sample_rate))
        sr_field = 0 if sr_override == sample_rate else sr_override

        entry_bytes = struct.pack(
            ZONE_FMT,
            int(z.get("instrument_id", 0)),
            int(z["midi_note"]),
            int(z.get("vel_min", 0)),
            int(z.get("vel_max", 127)),
            int(z.get("rr_index", 0)),
            int(z.get("articulation", 0)),
            sr_field,
            cur_data_offset,
            len(raw_bytes),
            frame_count,
            int(z.get("attack_samples", min(frame_count, (sample_rate * 35) // 1000))),
            int(z.get("fine_tune_cents", 0)),
        )
        entry_chunks.append(entry_bytes)
        payload_chunks.append(raw_bytes)
        cur_data_offset += len(raw_bytes)

    payload_blob = b"".join(payload_chunks)
    crc = zlib.crc32(payload_blob) & 0xFFFFFFFF

    header_bytes = struct.pack(
        HEADER_FMT,
        GBANK_MAGIC,
        GBANK_VERSION,
        codec,
        len(zones),
        sample_rate,
        payload_offset,
        len(payload_blob),
        0,
        crc,
    )
    return header_bytes + b"".join(entry_chunks) + pad_bytes + payload_blob


def unpack_gbank_v1(blob: bytes) -> Dict[str, Any]:
    """
    校验并解包 `.gbank` v1 二进制（兼容 PCM16_LE 与 IMA_ADPCM），用于离线闭环检验。
    """
    hdr_size = struct.calcsize(HEADER_FMT)
    if len(blob) < hdr_size:
        raise ValueError("gbank 文件过短")

    magic, version, codec, entry_count, sr, payload_off, payload_bytes, flags, crc = struct.unpack(
        HEADER_FMT, blob[:hdr_size]
    )
    if magic != GBANK_MAGIC or version != GBANK_VERSION:
        raise ValueError("无效的 GBNK 魔数或版本")
    if payload_off + payload_bytes > len(blob):
        raise ValueError("payload 越界")

    payload = blob[payload_off : payload_off + payload_bytes]
    if (zlib.crc32(payload) & 0xFFFFFFFF) != crc:
        raise ValueError("CRC32 校验失败")

    entry_size = struct.calcsize(ZONE_FMT)
    zones = []
    for i in range(entry_count):
        s = hdr_size + i * entry_size
        inst, midi, vmin, vmax, rr, art, sr_ov, d_off, d_bytes, f_cnt, att, fine = struct.unpack(
            ZONE_FMT, blob[s : s + entry_size]
        )
        raw_zone = payload[d_off : d_off + d_bytes]
        if codec == GBANK_CODEC_IMA_ADPCM:
            pcm = decode_ima_adpcm(raw_zone, f_cnt)
        elif codec == GBANK_CODEC_PCM16_LE:
            pcm = np.frombuffer(raw_zone, dtype="<i2")
        else:
            raise ValueError(f"不支持的 codec: {codec}")
        zones.append({
            "instrument_id": inst,
            "midi_note": midi,
            "vel_min": vmin,
            "vel_max": vmax,
            "rr_index": rr,
            "articulation": art,
            "sample_rate": sr_ov or sr,
            "frame_count": f_cnt,
            "attack_samples": att,
            "fine_tune_cents": fine,
            "pcm_i16": pcm,
        })

    return {
        "version": version,
        "codec": codec,
        "sample_rate": sr,
        "entry_count": entry_count,
        "crc32": crc,
        "zones": zones,
    }
