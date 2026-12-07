#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
GuitaTuna 增量曲包 OTA 打包与用户私有导谱隔离核心模块（纯 Python，无 Web 框架强耦合）
"""

from __future__ import annotations

import hashlib
import json
import time
from pathlib import Path
from typing import Optional


def canonical_pack_sha256(songs_list: list) -> str:
    payload = json.dumps(songs_list, ensure_ascii=False, sort_keys=True).encode("utf-8")
    return hashlib.sha256(payload).hexdigest()


def build_catalog_packs(songs: list) -> list[dict]:
    """将全量公版曲库按主题分包，供 Android/小程序按需增量 OTA 下载（解除 2MB 主包体积限制）"""
    buckets = {
        "pack_starter_core": {"title": "零基础起步包", "songs": []},
        "pack_folk_classic": {"title": "华语与民谣金曲包", "songs": []},
        "pack_western_pop": {"title": "欧美经典与布鲁斯包", "songs": []},
        "pack_classical_fingerstyle": {"title": "古典指弹进阶包", "songs": []},
        "pack_ukulele": {"title": "尤克里里专项包", "songs": []},
    }
    for idx, s in enumerate(songs):
        cat = str(s.get("category", ""))
        inst = str(s.get("instrument", "guitar"))
        if inst == "ukulele" or "尤克里里" in cat:
            key = "pack_ukulele"
        elif "古典" in cat:
            key = "pack_classical_fingerstyle"
        elif idx < 12 or (int(s.get("difficulty", 1)) == 1 and len(buckets["pack_starter_core"]["songs"]) < 12):
            key = "pack_starter_core"
        elif "欧美" in cat:
            key = "pack_western_pop"
        else:
            key = "pack_folk_classic"
        buckets[key]["songs"].append(s)

    packs = []
    for pack_id, info in buckets.items():
        s_list = info["songs"]
        if not s_list:
            continue
        raw_bytes = json.dumps(s_list, ensure_ascii=False, sort_keys=True).encode("utf-8")
        packs.append(
            {
                "pack_id": pack_id,
                "title": info["title"],
                "song_count": len(s_list),
                "size_bytes": len(raw_bytes),
                "sha256": hashlib.sha256(raw_bytes).hexdigest(),
                "song_ids": [s.get("id") for s in s_list],
                "songs": s_list,
            }
        )
    return packs


def build_pack_meta_payload(songs: list) -> dict:
    packs = build_catalog_packs(songs)
    return {
        "ok": True,
        "version": time.strftime("1.0.%Y%m%d"),
        "total_songs": len(songs),
        "packs": [
            {
                "pack_id": p["pack_id"],
                "title": p["title"],
                "song_count": p["song_count"],
                "size_bytes": p["size_bytes"],
                "sha256": p["sha256"],
                "song_ids": p["song_ids"],
                "download_url": f"/api/catalog/pack/{p['pack_id']}",
            }
            for p in packs
        ],
    }


def get_catalog_pack_by_id(songs: list, pack_id: str) -> Optional[dict]:
    packs = build_catalog_packs(songs)
    matched = next((p for p in packs if p["pack_id"] == pack_id), None)
    if matched is None:
        return None
    return {
        "ok": True,
        "pack_id": matched["pack_id"],
        "title": matched["title"],
        "version": time.strftime("1.0.%Y%m%d"),
        "song_count": matched["song_count"],
        "sha256": matched["sha256"],
        "songs": matched["songs"],
    }


def stamp_private_provenance(
    record: dict,
    source_type: str,
    confidence_status: str = "HEURISTIC_ESTIMATED",
) -> dict:
    out = dict(record)
    out.setdefault("source_type", source_type)
    out.setdefault("confidence_status", confidence_status)
    out["review_state"] = "PRIVATE_DRAFT"
    out["is_public_catalog"] = False
    return out


def load_private_draft_songs(catalog_dir: Path) -> list:
    private_path = catalog_dir / "private_songs.json"
    if not private_path.exists():
        return []
    return json.loads(private_path.read_text(encoding="utf-8"))


def save_private_draft_song(catalog_dir: Path, song_record: dict) -> dict:
    private_path = catalog_dir / "private_songs.json"
    priv_songs = load_private_draft_songs(catalog_dir)
    song_id = song_record.get("id")
    replaced = False
    for idx, existing in enumerate(priv_songs):
        if existing.get("id") == song_id:
            priv_songs[idx] = song_record
            replaced = True
            break
    if not replaced:
        priv_songs.insert(0, song_record)
    catalog_dir.mkdir(parents=True, exist_ok=True)
    private_path.write_text(json.dumps(priv_songs, ensure_ascii=False, indent=2), encoding="utf-8")
    return {
        "ok": True,
        "scope": "private_draft",
        "song": song_record,
        "total_private_songs": len(priv_songs),
    }
