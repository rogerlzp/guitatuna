#!/usr/bin/env python3
# -*- coding: utf-8 -*-

import io
import sys
import wave
from pathlib import Path

import numpy as np

STUDIO_DIR = Path(__file__).resolve().parent.parent
if str(STUDIO_DIR) not in sys.path:
    sys.path.insert(0, str(STUDIO_DIR))

import ai_groove_arranger  # noqa: E402
import app as studio_app  # noqa: E402
import audio_stretch  # noqa: E402
import beat_downbeat_tracker  # noqa: E402
import sample_pack_builder  # noqa: E402


def _make_harmonic_tone(freq_hz: float, duration_sec: float, sr: int = 22050) -> np.ndarray:
    t = np.arange(int(sr * duration_sec), dtype=np.float64) / sr
    sig = (
        0.62 * np.sin(2.0 * np.pi * freq_hz * t)
        + 0.25 * np.sin(2.0 * np.pi * 2.0 * freq_hz * t)
        + 0.10 * np.sin(2.0 * np.pi * 3.0 * freq_hz * t)
    )
    env = 1.0 - np.exp(-t / 0.01)
    return (sig * env * 0.7).astype(np.float32)


def _to_wav_bytes(samples: np.ndarray, sr: int = 48000) -> bytes:
    pcm = np.clip(samples * 32767.0, -32767, 32767).astype(np.int16)
    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sr)
        wf.writeframes(pcm.tobytes())
    return buf.getvalue()


def test_time_stretch_preserves_pitch_and_scales_duration():
    sr = 22050
    f0 = 220.0
    mono = _make_harmonic_tone(f0, 1.2, sr=sr)

    slow = audio_stretch.time_stretch(mono, sr=sr, rate=0.75)
    assert abs(len(slow) - round(len(mono) / 0.75)) <= 2
    assert not np.isnan(slow).any()
    assert np.max(np.abs(slow)) <= 0.99

    est_slow = sample_pack_builder._estimate_pitch_nsdf(slow[sr // 4 : sr // 4 + 4096], sr, 150.0, 320.0)
    assert est_slow is not None
    cents_err_slow = abs(1200.0 * np.log2(est_slow / f0))
    assert cents_err_slow <= 25.0, f"0.75x stretch pitch drifted {cents_err_slow} cents"

    # 立体声测试
    stereo = np.vstack([mono, mono * 0.85])
    fast = audio_stretch.time_stretch(stereo, sr=sr, rate=1.25)
    assert fast.shape[0] == 2
    assert abs(fast.shape[1] - round(len(mono) / 1.25)) <= 2
    assert not np.isnan(fast).any()


def test_pitch_shift_changes_frequency_accurately():
    sr = 22050
    f0 = 220.0
    mono = _make_harmonic_tone(f0, 1.2, sr=sr)

    up2 = audio_stretch.pitch_shift(mono, sr=sr, semitones=2.0)
    assert len(up2) == len(mono)
    target_up2 = f0 * (2.0 ** (2.0 / 12.0))
    est_up2 = sample_pack_builder._estimate_pitch_nsdf(up2[sr // 4 : sr // 4 + 4096], sr, 180.0, 340.0)
    assert est_up2 is not None
    assert abs(1200.0 * np.log2(est_up2 / target_up2)) <= 25.0

    dn3 = audio_stretch.pitch_shift(mono, sr=sr, semitones=-3.0)
    assert len(dn3) == len(mono)
    target_dn3 = f0 * (2.0 ** (-3.0 / 12.0))
    est_dn3 = sample_pack_builder._estimate_pitch_nsdf(dn3[sr // 4 : sr // 4 + 4096], sr, 130.0, 260.0)
    assert est_dn3 is not None
    assert abs(1200.0 * np.log2(est_dn3 / target_dn3)) <= 25.0


def _synth_rhythm_track(bpm: float, beats_per_bar: int, bars: int, sr: int = 22050) -> np.ndarray:
    beat_dur = 60.0 / bpm
    total_sec = bars * beats_per_bar * beat_dur + 0.5
    buf = np.zeros(int(sr * total_sec), dtype=np.float32)

    t_kick = np.arange(int(sr * 0.12), dtype=np.float64) / sr
    kick = (np.exp(-t_kick * 22.0) * np.sin(2.0 * np.pi * (65.0 + 90.0 * np.exp(-t_kick * 30.0)) * t_kick) * 0.75).astype(np.float32)

    t_hat = np.arange(int(sr * 0.05), dtype=np.float64) / sr
    hat = (np.exp(-t_hat * 55.0) * np.sin(2.0 * np.pi * 2400.0 * t_hat) * 0.35).astype(np.float32)

    total_beats = bars * beats_per_bar
    for b in range(total_beats):
        pos = int(round((0.15 + b * beat_dur) * sr))
        grain = kick if (b % beats_per_bar == 0) else hat
        end = min(len(buf), pos + len(grain))
        buf[pos:end] += grain[: end - pos]
    return buf


def test_beat_and_downbeat_tracker_on_4_4_and_3_4():
    sr = 22050
    track_44 = _synth_rhythm_track(bpm=96.0, beats_per_bar=4, bars=6, sr=sr)
    res_44 = beat_downbeat_tracker.track_beats_and_downbeats(track_44, sr=sr)
    assert res_44["license"] == "Clean-Room MIT (No madmom NC weights)"
    assert abs(res_44["bpm"] - 96.0) <= 2.5
    assert res_44["time_signature"] == "4/4"
    assert res_44["beats_per_bar"] == 4
    assert len(res_44["beat_times_sec"]) >= 16
    assert len(res_44["downbeat_times_sec"]) >= 4

    track_34 = _synth_rhythm_track(bpm=120.0, beats_per_bar=3, bars=8, sr=sr)
    res_34 = beat_downbeat_tracker.track_beats_and_downbeats(track_34, sr=sr)
    assert abs(res_34["bpm"] - 120.0) <= 2.5
    assert res_34["time_signature"] == "3/4"
    assert res_34["beats_per_bar"] == 3
    assert len(res_34["downbeat_times_sec"]) >= 4


def test_ai_groove_arranger_styles_and_humanization():
    for style in ai_groove_arranger.SUPPORTED_STYLES:
        out = ai_groove_arranger.generate_humanized_groove(
            chords=["C", "G", "Am", "Fmaj7"],
            bpm=86,
            beats_per_bar=4,
            style=style,
            humanize_ms=5.0,
            seed=7,
        )
        gtr = out["stems"]["guitar"]
        assert len(gtr) >= 12
        assert len(out["stems"]["bass"]) >= 4
        assert len(out["stems"]["drums"]) >= 12
        assert any(abs(ev["micro_timing_ms"]) > 0.0 for ev in gtr)
        vels = {ev["velocity"] for ev in gtr}
        assert len(vels) > 1


def test_gbank_v1_binary_compat_and_license_gate():
    sr = 48000
    midi_e2 = 40
    hz_e2 = sample_pack_builder.midi_to_hz(midi_e2)
    t = np.arange(int(sr * 0.6), dtype=np.float64) / sr
    sig = (0.75 * np.sin(2.0 * np.pi * hz_e2 * t) + 0.20 * np.sin(2.0 * np.pi * 2 * hz_e2 * t)).astype(np.float32)
    wav_bytes = _to_wav_bytes(sig, sr=sr)

    val = sample_pack_builder.validate_wav_sample(wav_bytes, expected_midi=midi_e2, max_cents_error=2.0)
    assert val["ok"], f"WAV validation failed: {val}"
    assert abs(val["cents_error"]) <= 2.0

    blob = sample_pack_builder.pack_gbank_v1(
        zones=[{"midi_note": midi_e2, "pcm_i16": val["pcm_i16"], "sample_rate": sr}],
        sample_rate=sr,
    )
    assert blob[:4] == b"GBNK"
    unpacked = sample_pack_builder.unpack_gbank_v1(blob)
    assert unpacked["entry_count"] == 1
    assert unpacked["zones"][0]["midi_note"] == midi_e2
    assert len(unpacked["zones"][0]["pcm_i16"]) == len(val["pcm_i16"])

    # 许可证门控：放行 CC0，拦截 GPL 和 CC BY-NC-SA
    ok_cc0, errs_cc0 = sample_pack_builder.audit_manifest_licenses([
        {"file": "midi_40.wav", "license": "CC0"},
        {"file": "midi_45.wav", "license": "Public Domain"},
    ])
    assert ok_cc0 and not errs_cc0

    ok_bad, errs_bad = sample_pack_builder.audit_manifest_licenses([
        {"file": "rb.wav", "license": "GPL-2.0"},
        {"file": "mm.wav", "license": "CC BY-NC-SA 4.0"},
    ])
    assert not ok_bad and len(errs_bad) == 2


def test_fastapi_cleanroom_endpoints():
    comp = studio_app.get_audio_engine_compliance()
    assert comp["ok"] is True
    removed_names = {item["name"] for item in comp["blocked_dependencies_removed"]}
    assert "Rubber Band" in removed_names
    assert "madmom pretrained" in removed_names

    req = studio_app.HumanizeGrooveRequest(chords=["Em", "Am", "C", "G"], bpm=92, style="pop_chuck")
    res = studio_app.api_humanize_groove(req)
    assert res["ok"] is True
    assert any(ev["is_chuck"] for ev in res["stems"]["guitar"])


def test_structured_song_68_and_bundled_gbank_and_catalog():
    import json
    # 1. Verify arrange_structured_song 6/8 arpeggio + strum
    arranged = ai_groove_arranger.arrange_structured_song(
        measures_spec=[
            {"ch1": "Am", "ch2": None, "role": "verse", "style": "arpeggio_68"},
            {"ch1": "C", "ch2": None, "role": "verse", "style": "arpeggio_68"},
            {"ch1": "D", "ch2": None, "role": "chorus", "style": "strum_68"},
            {"ch1": "E7", "ch2": "Am", "role": "chorus", "style": "strum_68"},
        ],
        bpm=78,
        beats_per_bar=6,
    )
    assert any(len(ev["midis"]) == 1 for ev in arranged["stems"]["guitar"])
    assert any(ev["upstroke"] for ev in arranged["stems"]["guitar"])
    assert any(ev["is_chuck"] for ev in arranged["stems"]["guitar"])

    arranged_romance = ai_groove_arranger.arrange_structured_song(
        measures_spec=[
            {"ch1": "Em", "ch2": None, "role": "verse", "style": "romance_triplet_34"},
            {"ch1": "Am", "ch2": None, "role": "chorus", "style": "romance_triplet_34"},
        ],
        bpm=84,
        beats_per_bar=3,
        drum_profile="classical_solo",
    )
    assert len(arranged_romance["stems"]["guitar"]) == 18
    assert all(ev.get("dur_ms", 0) > 0 for ev in arranged_romance["stems"]["guitar"])
    assert all(ev.get("dur_ms", 0) > 0 for ev in arranged_romance["stems"]["bass"])

    # 2. Verify bundled CC0 V1.2 guitar_v1.gbank (IMA-ADPCM 109 zones) + MANIFEST.json
    repo_root = Path(__file__).resolve().parents[2]
    gbank_path = repo_root / "android-app" / "app" / "src" / "main" / "assets" / "samples" / "guitar_v1.gbank"
    manifest_path = gbank_path.parent / "MANIFEST.json"
    assert gbank_path.exists(), f"Missing {gbank_path}"
    assert manifest_path.exists(), f"Missing {manifest_path}"

    blob = gbank_path.read_bytes()
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    assert len(blob) == manifest["size_bytes"]
    assert len(blob) < 6_900_000
    unpacked = sample_pack_builder.unpack_gbank_v1(blob)
    assert unpacked["codec"] == sample_pack_builder.GBANK_CODEC_IMA_ADPCM
    assert unpacked["entry_count"] == manifest["entry_count"] == 123
    inst_counts = {}
    for z in unpacked["zones"]:
        inst_counts[z["instrument_id"]] = inst_counts.get(z["instrument_id"], 0) + 1
    assert inst_counts == {0: 28, 1: 11, 2: 12, 3: 72}

    ok_lic, errs_lic = sample_pack_builder.audit_manifest_licenses(
        manifest["entries"], max_pitch_shift_semitones=2.5, enforce_provenance=True
    )
    assert ok_lic, f"License/provenance audit failed: {errs_lic}"

    # 3. Verify catalog.json (>= 60 songs) with 5+ flagship L3 curated scores
    cat_path = repo_root / "android-app" / "app" / "src" / "main" / "assets" / "catalog.json"
    cat = json.loads(cat_path.read_text(encoding="utf-8"))
    songs = cat["songs"]
    assert len(songs) >= 60

    tunings_map = {
        t["id"]: [s["midi"] for s in sorted(t["strings"], key=lambda x: -x["string"])]
        for t in cat["tunings"]
    }
    l3_ids = set()
    for s in songs:
        assert len(s["tab_measures"]) >= 8, f"{s['id']} has too few measures: {len(s['tab_measures'])}"
        gtr = s["stems"]["guitar"]
        assert any(ev.get("upstroke") or len(ev.get("midis", [])) == 1 for ev in gtr), f"{s['id']} lacks rich groove"
        if s.get("quality_tier") == "L3":
            l3_ids.add(s["id"])
            assert len(s["stems"]["lead"]) >= 40, f"L3 flagship {s['id']} lead events too sparse"
            t_midis = tunings_map[s["tuning_id"]]
            tab_midis = []
            for m in s["tab_measures"]:
                for ev in m["events"]:
                    for n in ev["notes"]:
                        s_idx = len(t_midis) - n["string"]
                        tab_midis.append(t_midis[s_idx] + n["fret"])
            lead_midis = [m for ev in s["stems"]["lead"] for m in ev["midis"]]
            assert tab_midis == lead_midis, f"L3 {s['id']} tab-to-lead mismatch!"

    assert l3_ids == {
        "pd_songbie",
        "pd_canon_full",
        "pd_romance_amor",
        "pd_greensleeves",
        "pd_house_rising_sun",
    }

    # 4. Verify OTA sample-pack metadata & IMA-ADPCM round-trip SNR & slash-chords
    meta = studio_app.get_sample_pack_meta()
    assert meta["ok"] is True
    assert meta["entry_count"] == manifest["entry_count"] == 123
    assert len(meta["sha256"]) == 64

    bad_shift_ok, _ = sample_pack_builder.audit_manifest_licenses(
        [{"file": "b.wav", "license": "CC0", "source_repo": "x", "source_file": "y", "source_midi": 39, "target_midi": 53}],
        max_pitch_shift_semitones=3.0,
        enforce_provenance=True,
    )
    assert not bad_shift_ok

    slash_out = ai_groove_arranger.arrange_structured_song(
        measures_spec=[{"ch1": "C", "ch2": "G/B", "role": "chorus", "style": "folk_strum"}],
        drum_profile="acoustic_kit",
    )
    assert slash_out["stems"]["bass"][1]["midi"] == 47
    assert any(d["type"] in ("crash", "ride", "open_hihat") for d in slash_out["stems"]["drums"])

    # IMA-ADPCM pack/unpack round-trip SNR check
    sr = 48000
    t_sig = np.arange(sr // 2, dtype=np.float64) / sr
    pcm_ref = np.round(np.sin(2.0 * np.pi * 220.0 * t_sig) * 26000.0).astype("<i2")
    adpcm_blob = sample_pack_builder.pack_gbank_v1(
        [{"midi_note": 57, "pcm_i16": pcm_ref, "sample_rate": sr}],
        sample_rate=sr,
        codec=sample_pack_builder.GBANK_CODEC_IMA_ADPCM,
    )
    adpcm_unpacked = sample_pack_builder.unpack_gbank_v1(adpcm_blob)
    pcm_dec = adpcm_unpacked["zones"][0]["pcm_i16"].astype(np.float64)
    snr_db = 10.0 * np.log10(np.sum(pcm_ref.astype(np.float64) ** 2) / max(1.0, np.sum((pcm_ref - pcm_dec) ** 2)))
    assert snr_db > 32.0, f"IMA-ADPCM SNR too low: {snr_db:.2f} dB"
