#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
方向 B1 增量曲包 OTA 与用户私有导谱隔离回归测试（零额外网络/multipart 依赖）
"""

from __future__ import annotations

import ast
import json
import sys
from pathlib import Path

BACKEND_DIR = Path(__file__).resolve().parent.parent
CATALOG_DIR = BACKEND_DIR.parent / "data" / "catalog"
if str(BACKEND_DIR) not in sys.path:
    sys.path.insert(0, str(BACKEND_DIR))

import catalog_ota  # noqa: E402
import score_importer  # noqa: E402


def test_incremental_catalog_packs_and_sha256():
    songs = json.loads((CATALOG_DIR / "songs.json").read_text(encoding="utf-8"))
    meta = catalog_ota.build_pack_meta_payload(songs)
    assert meta["ok"] is True
    assert meta["total_songs"] >= 60
    assert len(meta["packs"]) >= 3

    total_packed = sum(p["song_count"] for p in meta["packs"])
    assert total_packed == len(songs)

    first_pack = meta["packs"][0]
    pack_data = catalog_ota.get_catalog_pack_by_id(songs, first_pack["pack_id"])
    assert pack_data is not None
    assert pack_data["pack_id"] == first_pack["pack_id"]
    assert pack_data["song_count"] == len(pack_data["songs"])
    recomputed_sha = catalog_ota.canonical_pack_sha256(pack_data["songs"])
    assert pack_data["sha256"] == first_pack["sha256"] == recomputed_sha

    assert catalog_ota.get_catalog_pack_by_id(songs, "nonexistent_pack") is None


def test_private_import_provenance_and_public_catalog_isolation(tmp_path):
    tmp_cat = tmp_path / "catalog"
    tmp_cat.mkdir(parents=True)
    public_src = CATALOG_DIR / "songs.json"
    (tmp_cat / "songs.json").write_text(public_src.read_text(encoding="utf-8"), encoding="utf-8")
    public_before = json.loads((tmp_cat / "songs.json").read_text(encoding="utf-8"))

    # 1. Parsed web text tab stamped with private provenance
    parsed = score_importer.parse_web_text_tab(
        "C        G\n测试私有网谱导入第一句\nAm       F\n不污染公开曲库",
        "私有测试曲",
        "测试用户",
    )
    stamped = catalog_ota.stamp_private_provenance(
        parsed, source_type="user_text_tab", confidence_status="USER_IMPORTED_UNVERIFIED"
    )
    assert stamped["review_state"] == "PRIVATE_DRAFT"
    assert stamped["is_public_catalog"] is False
    assert stamped["source_type"] == "user_text_tab"

    # 2. Saving private draft writes ONLY to private_songs.json and leaves songs.json untouched
    draft_record = {
        "id": "priv_test_001",
        "title": "用户私有草稿曲",
        "artist": "测试作者",
        "chords": ["C", "G", "Am", "F"],
        "source_type": "studio_author",
        "review_state": "PRIVATE_DRAFT",
        "is_public_catalog": False,
    }
    res = catalog_ota.save_private_draft_song(tmp_cat, draft_record)
    assert res["scope"] == "private_draft"
    assert res["total_private_songs"] == 1

    public_after = json.loads((tmp_cat / "songs.json").read_text(encoding="utf-8"))
    assert len(public_after) == len(public_before)

    loaded_priv = catalog_ota.load_private_draft_songs(tmp_cat)
    assert len(loaded_priv) == 1
    assert loaded_priv[0]["title"] == "用户私有草稿曲"


def test_studio_app_syntax_and_ota_route_registration():
    app_src = (BACKEND_DIR / "app.py").read_text(encoding="utf-8")
    tree = ast.parse(app_src, filename="studio-backend/app.py")
    route_paths = []
    for node in ast.walk(tree):
        if isinstance(node, ast.FunctionDef) or isinstance(node, ast.AsyncFunctionDef):
            for dec in node.decorator_list:
                if isinstance(dec, ast.Call) and dec.args:
                    arg0 = dec.args[0]
                    if isinstance(arg0, ast.Constant) and isinstance(arg0.value, str):
                        route_paths.append(arg0.value)
    assert "/api/catalog/pack/meta" in route_paths
    assert "/api/catalog/pack/{pack_id}" in route_paths
    assert "/api/private/songs" in route_paths
    # The save API must not invent a default tab or C-G-Am-F harmony.
    assert "自动生成基础分解小节兜底" not in app_src
    assert 'payload.chords or ["C", "G", "Am", "Fmaj7"]' not in app_src
    assert "公开发布需要经过人工核验的可演奏六线谱" in app_src
    assert '"arrangement_source": "source_tab" if has_playable_source_tab else "none"' in app_src
