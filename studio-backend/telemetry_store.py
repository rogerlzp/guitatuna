#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
最小合规匿名遥测存储与隐私/音频拒绝护栏：
- 仅记录聚合计数型学习与安全护栏事件，绝不存储录音、PCM、音频 base64 或用户画像。
"""

from __future__ import annotations

import json
import sqlite3
import threading
import time
from pathlib import Path
from typing import Any, Dict, Iterable, List, Optional

FORBIDDEN_AUDIO_KEYS = {
    "audio",
    "audio_base64",
    "wav",
    "wav_base64",
    "pcm",
    "pcm16",
    "mic_data",
    "base64_audio",
    "recording",
    "samples",
    "waveform",
}

MAX_BLOB_VALUE_CHARS = 16384


def validate_no_audio_or_blob(obj: Any, path: str = "root") -> None:
    """递归拦截任何夹带音频、PCM、录音二进制或超大 Blob 的遥测载荷。"""
    if isinstance(obj, dict):
        for k, v in obj.items():
            key_norm = str(k).strip().lower()
            if key_norm in FORBIDDEN_AUDIO_KEYS or any(tok in key_norm for tok in ("pcm", "wav_base64", "audio_data", "mic_raw")):
                raise ValueError(f"Telemetry privacy guard rejected forbidden audio key '{k}' at {path}")
            validate_no_audio_or_blob(v, f"{path}.{k}")
    elif isinstance(obj, list):
        if len(obj) > 512:
            raise ValueError(f"Telemetry privacy guard rejected oversized array ({len(obj)}) at {path}")
        for idx, item in enumerate(obj):
            validate_no_audio_or_blob(item, f"{path}[{idx}]")
    elif isinstance(obj, str):
        if len(obj) > MAX_BLOB_VALUE_CHARS:
            raise ValueError(f"Telemetry privacy guard rejected oversized string ({len(obj)} chars) at {path}")
        lower = obj[:128].lower()
        if lower.startswith("data:audio/") or "base64,uklgr" in lower:
            raise ValueError(f"Telemetry privacy guard rejected inline audio payload at {path}")


class TelemetryStore:
    """线程安全 SQLite 匿名事件聚合器。"""

    def __init__(self, db_path: Optional[Path] = None) -> None:
        if db_path is None:
            db_path = Path(__file__).resolve().parent / "data" / "telemetry_events.db"
        self.db_path = Path(db_path)
        self.db_path.parent.mkdir(parents=True, exist_ok=True)
        self._lock = threading.Lock()
        self._init_schema()

    def _connect(self) -> sqlite3.Connection:
        conn = sqlite3.connect(str(self.db_path), timeout=5.0, check_same_thread=False)
        conn.row_factory = sqlite3.Row
        return conn

    def _init_schema(self) -> None:
        with self._lock, self._connect() as conn:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS telemetry_events (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    event_id TEXT,
                    event_name TEXT NOT NULL,
                    ts_ms INTEGER NOT NULL,
                    app_version TEXT,
                    session_id TEXT,
                    props_json TEXT NOT NULL,
                    received_at_ms INTEGER NOT NULL
                )
                """
            )
            conn.execute("CREATE INDEX IF NOT EXISTS idx_tel_event_name ON telemetry_events(event_name)")
            conn.commit()

    def ingest_events(self, events: Iterable[Dict[str, Any]]) -> int:
        rows: List[tuple] = []
        now_ms = int(time.time() * 1000)
        for ev in events:
            if not isinstance(ev, dict):
                raise ValueError("Each telemetry item must be an object")
            validate_no_audio_or_blob(ev, "event")
            event_name = str(ev.get("event_name") or ev.get("event") or "").strip()
            if not event_name:
                raise ValueError("Telemetry event missing event_name/event")
            event_id = str(ev.get("event_id") or "")
            ts_ms = int(ev.get("ts") or ev.get("ts_ms") or now_ms)
            app_version = str(ev.get("app_version") or "unknown")
            session_id = str(ev.get("session_id") or ev.get("device_id") or "")
            props = ev.get("props") if isinstance(ev.get("props"), dict) else {}
            validate_no_audio_or_blob(props, "props")
            rows.append(
                (
                    event_id,
                    event_name,
                    ts_ms,
                    app_version,
                    session_id,
                    json.dumps(props, ensure_ascii=False),
                    now_ms,
                )
            )
        if not rows:
            return 0
        with self._lock, self._connect() as conn:
            conn.executemany(
                """
                INSERT INTO telemetry_events
                    (event_id, event_name, ts_ms, app_version, session_id, props_json, received_at_ms)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                rows,
            )
            conn.commit()
        return len(rows)

    def summarize(self) -> Dict[str, Any]:
        with self._lock, self._connect() as conn:
            total = conn.execute("SELECT COUNT(*) FROM telemetry_events").fetchone()[0]
            unique_sessions = conn.execute(
                "SELECT COUNT(DISTINCT session_id) FROM telemetry_events WHERE session_id != ''"
            ).fetchone()[0]
            by_name_rows = conn.execute(
                "SELECT event_name, COUNT(*) AS cnt FROM telemetry_events GROUP BY event_name ORDER BY cnt DESC"
            ).fetchall()
            counts_by_event = {r["event_name"]: int(r["cnt"]) for r in by_name_rows}

            safety_rows = conn.execute(
                "SELECT props_json FROM telemetry_events WHERE event_name = 'tuner_over_tighten_warning'"
            ).fetchall()
            safety_levels: Dict[str, int] = {}
            for r in safety_rows:
                try:
                    p = json.loads(r["props_json"])
                    lvl = str(p.get("safety_level") or "UNKNOWN")
                    safety_levels[lvl] = safety_levels.get(lvl, 0) + 1
                except Exception:
                    pass

            coach_rows = conn.execute(
                "SELECT props_json FROM telemetry_events WHERE event_name = 'coach_advice_feedback'"
            ).fetchall()
            coach_fb = {"helpful": 0, "not_helpful": 0}
            for r in coach_rows:
                try:
                    p = json.loads(r["props_json"])
                    if p.get("helpful") is True:
                        coach_fb["helpful"] += 1
                    elif p.get("helpful") is False:
                        coach_fb["not_helpful"] += 1
                except Exception:
                    pass

        return {
            "total_events": int(total),
            "unique_sessions": int(unique_sessions),
            "counts_by_event": counts_by_event,
            "tuner_safety_breakdown": safety_levels,
            "private_import_hero_clicks": counts_by_event.get("private_import_hero_click", 0),
            "coach_advice_feedback": coach_fb,
        }
