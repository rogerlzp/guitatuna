#!/usr/bin/env python3
# -*- coding: utf-8 -*-

from __future__ import annotations

import asyncio
import sys
from pathlib import Path

import httpx

BACKEND_DIR = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(BACKEND_DIR))

import app as studio_app  # noqa: E402
import telemetry_store  # noqa: E402


async def _run_http_telemetry_flow() -> None:
    transport = httpx.ASGITransport(app=studio_app.app)
    async with httpx.AsyncClient(transport=transport, base_url="http://testserver") as client:
        # 1. Valid OpsTelemetryClient batch payload
        res = await client.post(
            "/api/telemetry/events",
            json={
                "batch": [
                    {
                        "event_id": "ev_1",
                        "event_name": "tuner_over_tighten_warning",
                        "ts": 1733610000000,
                        "app_version": "3.9.2",
                        "session_id": "sess_abc",
                        "props": {
                            "safety_level": "DANGER_OVER_TARGET",
                            "tuning_id": "std_guitar",
                            "string_num": 1,
                            "semitones_above_target": 3.8,
                            "is_new_string_mode": True,
                        },
                    },
                    {
                        "event_id": "ev_2",
                        "event_name": "private_import_hero_click",
                        "ts": 1733610005000,
                        "app_version": "3.9.2",
                        "session_id": "sess_abc",
                        "props": {"source": "library_first_screen"},
                    },
                ]
            },
        )
        assert res.status_code == 200, res.text
        assert res.json()["accepted"] == 2

        # 2. Summary aggregation matches ingested counts
        s_res = await client.get("/api/telemetry/summary")
        assert s_res.status_code == 200
        summary = s_res.json()
        assert summary["total_events"] == 2
        assert summary["unique_sessions"] == 1
        assert summary["tuner_safety_breakdown"]["DANGER_OVER_TARGET"] == 1
        assert summary["private_import_hero_clicks"] == 1

        # 3. Strict rejection of any PCM / WAV / base64 audio payloads
        for bad_key in ("pcm", "wav_base64", "audio", "mic_raw_bytes"):
            bad_res = await client.post(
                "/api/telemetry/events",
                json={
                    "events": [
                        {
                            "event": "bad_audio_leak",
                            "ts_ms": 1733610010000,
                            "props": {bad_key: [1, 2, 3]},
                        }
                    ]
                },
            )
            assert bad_res.status_code == 400, f"Expected 400 for forbidden key {bad_key}"

        # 4. Coach rewrite-only endpoint respects facts guardrail
        c_res = await client.post(
            "/api/coach/rewrite-diagnosis",
            json={
                "issue_code": "TIMING_LATE",
                "target_chord": "F",
                "detected_chord": "C",
                "timing_delta_ms": 340,
                "bottleneck_bar": 7,
                "transition_key": "C->F",
                "prescription_minutes": 1,
            },
        )
        assert c_res.status_code == 200
        coach_body = c_res.json()
        assert coach_body["ok"] is True
        assert coach_body["rewrite_only"] is True
        assert "F" in (coach_body["headline"] + coach_body["body"] + coach_body["one_minute_action"])
        assert "340" in (coach_body["headline"] + coach_body["body"])


def test_telemetry_ingest_batch_and_reject_audio(tmp_path, monkeypatch):
    isolated_store = telemetry_store.TelemetryStore(db_path=tmp_path / "telemetry_test.db")
    monkeypatch.setattr(studio_app, "_telemetry_store", isolated_store)
    asyncio.run(_run_http_telemetry_flow())
