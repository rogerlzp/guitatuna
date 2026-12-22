#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
GAB import / normalization tool (W2-02-B).

Non-destructive: reads originals under <root>/<pool>/<dataset>/ and writes
standardized WAVs to <root>/normalized/{mono,stereo}/ per the W2-02-A spec:

  * 48 kHz, PCM16 WAV
  * mono source -> normalized/mono/ ; stereo source -> normalized/stereo/
  * NO level change (no loudness/peak normalization) -- spec N2.5
  * naming: <dataset_id>__<source_relpath_sanitized>.wav  -- spec N2.2

Idempotent: skips outputs whose recorded source SHA-256 matches the current
source (unless --force). Originals are never modified.

Requires ffmpeg/ffprobe on PATH.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import shutil
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from typing import Dict, List, Optional

DEFAULT_ROOT = "/Volumes/quantdata/guitatuna-data"
POOLS = ("commercial_cleared", "research_only")
AUDIO_EXT = {".wav", ".flac", ".aif", ".aiff", ".mp3", ".ogg", ".oga", ".m4a", ".opus"}
MANIFEST = "normalized.manifest.jsonl"
SHAFILE = "normalized.sha256"


def sha256_of(path: Path, chunk: int = 1 << 20) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        while True:
            b = f.read(chunk)
            if not b:
                break
            h.update(b)
    return h.hexdigest()


def ffprobe(path: Path) -> Optional[Dict]:
    if not shutil.which("ffprobe"):
        return None
    try:
        out = subprocess.check_output(
            ["ffprobe", "-v", "error", "-select_streams", "a:0",
             "-show_entries", "stream=channels,sample_rate", "-of", "json", str(path)],
            stderr=subprocess.DEVNULL, text=True, timeout=60)
        st = (json.loads(out).get("streams") or [{}])[0]
        return {"channels": int(st.get("channels", 0)), "sample_rate": int(st.get("sample_rate", 0))}
    except Exception:
        return None


def load_manifest(path: Path) -> Dict[str, str]:
    m: Dict[str, str] = {}
    if path.exists():
        for ln in path.read_text(encoding="utf-8").splitlines():
            try:
                e = json.loads(ln)
                m[e["output_relpath"]] = e.get("source_sha256", "")
            except Exception:
                continue
    return m


def append_manifest(path: Path, records: List[Dict]) -> None:
    if not records:
        return
    with path.open("a", encoding="utf-8") as f:
        for r in records:
            f.write(json.dumps(r, ensure_ascii=False) + "\n")


def write_sha(path: Path, records: List[Dict]) -> None:
    existing = set()
    if path.exists():
        for ln in path.read_text(encoding="utf-8").splitlines():
            if "\t" in ln:
                existing.add(ln.split("\t", 1)[1].strip())
    with path.open("a", encoding="utf-8") as f:
        for r in records:
            if r["output_sha256"] in existing:
                continue
            existing.add(r["output_sha256"])
            f.write(f"{r['output_sha256']}\t{r['output_relpath']}\n")


def iter_sources(root: Path, datasets: Optional[List[str]], limit: Optional[int]) -> List[tuple]:
    """Yield (dataset_id, pool, source_path, relpath_under_dataset) for audio files."""
    out = []
    for pool in POOLS:
        pool_dir = root / pool
        if not pool_dir.is_dir():
            continue
        for ds_dir in sorted(pool_dir.iterdir()):
            if not ds_dir.is_dir():
                continue
            if datasets and ds_dir.name not in datasets:
                continue
            for fp in sorted(ds_dir.rglob("*")):
                if not fp.is_file() or fp.suffix.lower() not in AUDIO_EXT:
                    continue
                rel = fp.relative_to(ds_dir).as_posix()
                out.append((ds_dir.name, pool, fp, rel))
                if limit and len(out) >= limit:
                    return out
    return out


def normalize_one(root: Path, dataset: str, pool: str, src: Path, rel: str,
                  force: bool, done: Dict[str, str], dry: bool) -> Dict:
    probe = ffprobe(src)
    if not probe or probe["channels"] not in (1, 2):
        return {"status": "skip", "reason": "probe_failed_or_multichannel", "src": str(src)}
    chan = "mono" if probe["channels"] == 1 else "stereo"
    safe = rel.replace("/", "__")
    out_name = f"{dataset}__{Path(safe).stem}.wav"
    out = root / "normalized" / chan / out_name
    out_rel = f"normalized/{chan}/{out_name}"

    src_sha = sha256_of(src)
    if not force and done.get(out_rel) == src_sha and out.exists():
        return {"status": "skip", "reason": "up_to_date", "out": out_rel}
    if dry:
        return {"status": "plan", "out": out_rel, "channels": probe["channels"], "src": str(src)}

    if not shutil.which("ffmpeg"):
        return {"status": "error", "reason": "ffmpeg_missing", "src": str(src)}
    out.parent.mkdir(parents=True, exist_ok=True)
    tmp = out.with_suffix(".wav.tmp")
    cmd = ["ffmpeg", "-nostdin", "-y", "-i", str(src),
           "-ac", str(probe["channels"]), "-ar", "48000",
           "-sample_fmt", "s16", "-c:a", "pcm_s16le", "-f", "wav", str(tmp)]
    try:
        subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=1800)
        tmp.replace(out)
    except Exception as e:
        if tmp.exists():
            tmp.unlink()
        return {"status": "error", "reason": f"ffmpeg_failed: {e}", "src": str(src)}

    return {
        "status": "ok",
        "dataset": dataset, "pool": pool,
        "source_relpath": f"{pool}/{dataset}/{rel}",
        "source_sha256": src_sha,
        "output_relpath": out_rel,
        "output_sha256": sha256_of(out),
        "sample_rate": 48000,
        "channels": probe["channels"],
        "source_sample_rate": probe["sample_rate"],
    }


def main() -> int:
    ap = argparse.ArgumentParser(description="GAB import/normalization (W2-02-B)")
    ap.add_argument("--root", default=DEFAULT_ROOT)
    ap.add_argument("--dataset", action="append", default=[], help="dataset id (repeatable)")
    ap.add_argument("--all", action="store_true", help="all registered datasets")
    ap.add_argument("--limit", type=int, default=0, help="cap number of sources (testing)")
    ap.add_argument("--force", action="store_true")
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--jobs", type=int, default=2)
    ap.add_argument("--report", default="")
    args = ap.parse_args()

    root = Path(args.root).expanduser().resolve()
    if not root.is_dir():
        print(f"[FAIL] root not found: {root}", file=sys.stderr)
        return 2
    datasets = None if (args.all or not args.dataset) else args.dataset

    man_path = root / "manifests" / MANIFEST
    sha_path = root / "manifests" / SHAFILE
    done = load_manifest(man_path)

    sources = iter_sources(root, datasets, args.limit or None)
    print(f"sources: {len(sources)} audio file(s)  (datasets={'ALL' if not datasets else datasets})")
    if not sources:
        print("nothing to normalize; extract dataset archives under <pool>/<dataset>/ first.")
        return 0

    results: List[Dict] = []
    with ThreadPoolExecutor(max_workers=max(1, args.jobs)) as pool:
        futs = [pool.submit(normalize_one, root, ds, pl, fp, rel, args.force, done, args.dry_run)
                for (ds, pl, fp, rel) in sources]
        for fut in futs:
            results.append(fut.result())

    recs = [r for r in results if r["status"] == "ok"]
    skips = [r for r in results if r["status"] == "skip"]
    errors = [r for r in results if r["status"] == "error"]
    plans = [r for r in results if r["status"] == "plan"]

    if not args.dry_run:
        append_manifest(man_path, recs)
        write_sha(sha_path, recs)

    summary = {
        "root": str(root), "ok": len(recs), "skip": len(skips),
        "error": len(errors), "plan": len(plans), "results": results,
    }
    if args.report:
        rp = Path(args.report)
        rp.parent.mkdir(parents=True, exist_ok=True)
        rp.write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")

    print(f"ok={len(recs)} skip={len(skips)} error={len(errors)} plan={len(plans)}")
    for e in errors[:20]:
        print(f"  [ERROR] {e.get('reason')}  {e.get('src')}")
    return 1 if errors else 0


if __name__ == "__main__":
    raise SystemExit(main())
