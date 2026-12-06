#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
合法开源曲谱自动采集脚本 (Legal Open-Source Score Downloader)
从官方开源/公版仓库拉取真实 ChordPro (.cho)、Guitar Pro 5 (.gp5)、MusicXML (.xml) 与古典吉他源码 (.ly)
所有数据源均具备明确的开源/公有领域许可 (Public Domain / CC0 / MPL-2.0 / Artistic-2.0)。
"""

import hashlib
import json
import os
import time
import urllib.request
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent.parent
RAW_DIR = BASE_DIR / "raw"

LEGAL_SOURCES = [
    {
        "id": "chordpro_swinglow",
        "title": "Swing Low, Sweet Chariot",
        "format": "chordpro",
        "subdir": "chordpro",
        "filename": "swinglow.cho",
        "license": "Public Domain Song / Artistic-2.0 Repo (Official ChordPro)",
        "url": "https://raw.githubusercontent.com/chordpro/chordpro/master/lib/ChordPro/res/examples/swinglow.cho",
    },
    {
        "id": "chordpro_mollymalone",
        "title": "Molly Malone (Cockles and Mussels)",
        "format": "chordpro",
        "subdir": "chordpro",
        "filename": "mollymalone.cho",
        "license": "Public Domain Irish Traditional / Official ChordPro Example",
        "url": "https://raw.githubusercontent.com/chordpro/chordpro/master/lib/ChordPro/res/examples/mollymalone.cho",
    },
    {
        "id": "alphatab_canon_gp5",
        "title": "Canon in D (Johann Pachelbel)",
        "format": "gp5",
        "subdir": "guitarpro",
        "filename": "canon.gp5",
        "license": "Public Domain Composition / MPL-2.0 (Official alphaTab Test Suite)",
        "url": "https://raw.githubusercontent.com/CoderLine/alphaTab/develop/packages/alphatab/test-data/guitarpro5/canon.gp5",
    },
    {
        "id": "alphatab_chords_gp5",
        "title": "Guitar Chords & Strumming Reference",
        "format": "gp5",
        "subdir": "guitarpro",
        "filename": "chords.gp5",
        "license": "MPL-2.0 (Official alphaTab Test Suite)",
        "url": "https://raw.githubusercontent.com/CoderLine/alphaTab/develop/packages/alphatab/test-data/guitarpro5/chords.gp5",
    },
    {
        "id": "alphatab_bends_gp5",
        "title": "Guitar String Bends Technique Sample",
        "format": "gp5",
        "subdir": "guitarpro",
        "filename": "bends.gp5",
        "license": "MPL-2.0 (Official alphaTab Test Suite)",
        "url": "https://raw.githubusercontent.com/CoderLine/alphaTab/develop/packages/alphatab/test-data/guitarpro5/bends.gp5",
    },
    {
        "id": "musicxml_beethoven",
        "title": "An die ferne Geliebte Op. 98 (L. van Beethoven)",
        "format": "musicxml",
        "subdir": "musicxml",
        "filename": "BeetAnGeSample.xml",
        "license": "Public Domain Composition / W3C MusicXML Sample License",
        "url": "https://raw.githubusercontent.com/CoderLine/alphaTab/develop/packages/alphatab/test-data/musicxml-samples/BeetAnGeSample.xml",
    },
    {
        "id": "musicxml_binchois",
        "title": "Files a marier (Gilles Binchois)",
        "format": "musicxml",
        "subdir": "musicxml",
        "filename": "Binchois.xml",
        "license": "Public Domain Composition / W3C MusicXML Sample License",
        "url": "https://raw.githubusercontent.com/CoderLine/alphaTab/develop/packages/alphatab/test-data/musicxml-samples/Binchois.xml",
    },
    {
        "id": "mutopia_tarrega_adelita",
        "title": "Adelita - Classical Guitar Mazurka (Francisco Tárrega)",
        "format": "lilypond",
        "subdir": "alphatex",
        "filename": "tarrega_adelita.ly",
        "license": "Public Domain (Mutopia Project)",
        "url": "https://raw.githubusercontent.com/MutopiaProject/MutopiaProject/master/ftp/TarregaF/adelita/adelita.ly",
    },
]


def download_all():
    manifest = {
        "fetched_at": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        "description": "Verified legal open-source & Public Domain score samples",
        "items": [],
    }

    for item in LEGAL_SOURCES:
        target_dir = RAW_DIR / item["subdir"]
        target_dir.mkdir(parents=True, exist_ok=True)
        out_path = target_dir / item["filename"]

        record = dict(item)
        record["local_path"] = str(out_path.relative_to(BASE_DIR))
        try:
            req = urllib.request.Request(
                item["url"],
                headers={"User-Agent": "GuitaTuna-OpenCatalog-Fetcher/1.0"},
            )
            with urllib.request.urlopen(req, timeout=15) as resp:
                content = resp.read()
            out_path.write_bytes(content)
            sha256 = hashlib.sha256(content).hexdigest()
            record["status"] = "downloaded"
            record["bytes"] = len(content)
            record["sha256"] = sha256
            print(f"[OK] {item['filename']} ({len(content)} bytes) <- {item['license']}")
        except Exception as exc:
            record["status"] = f"error: {exc}"
            print(f"[WARN] Failed {item['filename']}: {exc}")

        manifest["items"].append(record)

    manifest_path = RAW_DIR / "manifest.json"
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"\nManifest saved to {manifest_path}")


if __name__ == "__main__":
    download_all()
