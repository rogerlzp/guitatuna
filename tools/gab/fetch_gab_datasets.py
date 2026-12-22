#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Guitar Acoustic Benchmark (GAB) dataset fetcher.

Resumable, retry-able, license-tiered downloader for the DaishuTuner GAB data pools.

Design rules (see docs/评审记录 W2-02 Task Book):
  * Data lives OUTSIDE the git repo, at --root (default /Volumes/quantdata/guitatuna-data).
  * Two physically isolated pools:
        commercial_cleared/  -> licenses that permit commercial use (CC BY, CC0, ...)
        research_only/       -> NC / ND / SA or unclear licenses; research use only.
  * Every local file gets a computed SHA-256; source-provided checksums are verified.
  * One provenance line per downloaded file, and machine-readable manifests.

The script is idempotent and safe to re-run: completed files are skipped, partial
files are resumed with `curl -C -`, and failures are retried. Use `--loop` to keep
running continuously until every selected file is present and verified.

Usage examples:
    python3 tools/gab/fetch_gab_datasets.py --list
    python3 tools/gab/fetch_gab_datasets.py --manifests-only
    python3 tools/gab/fetch_gab_datasets.py --pilot          # small permissive pilot
    python3 tools/gab/fetch_gab_datasets.py --pool research_only
    python3 tools/gab/fetch_gab_datasets.py --only egfxset,guitarset
    python3 tools/gab/fetch_gab_datasets.py --all --include-large
    python3 tools/gab/fetch_gab_datasets.py --pilot --loop --interval-sec 1800
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import shutil
import subprocess
import sys
import time
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from pathlib import Path

DEFAULT_ROOT = os.environ.get("GAB_DATA_ROOT", "/Volumes/quantdata/guitatuna-data")
POOLS = ("commercial_cleared", "research_only")

MAGENTA = "http://download.magenta.tensorflow.org/datasets/nsynth"


def zenodo(record: str, name: str) -> str:
    return f"https://zenodo.org/api/records/{record}/files/{name}/content"


# ---------------------------------------------------------------------------
# Dataset catalog. Sizes are bytes as reported by the source at catalog time.
#   tier:  "core"  -> downloaded by default
#          "large" -> only with --include-large (>10 GB per file)
#   md5:   source-provided checksum (verified after download when present)
# ---------------------------------------------------------------------------
CATALOG = [
    {
        "id": "nsynth",
        "title": "NSynth",
        "pool": "commercial_cleared",
        "license": "CC BY 4.0",
        "license_url": "https://creativecommons.org/licenses/by/4.0/",
        "homepage": "https://magenta.withgoogle.com/datasets/nsynth",
        "purpose": "Single-note timbre / envelope / pitch features; timbre embeddings; model pretraining.",
        "notes": "Not guitar-specific. Use only as an auxiliary timbre/pitch source, not as guitar realism ground truth.",
        "files": [
            {"name": "nsynth-test.jsonwav.tar.gz", "url": f"{MAGENTA}/nsynth-test.jsonwav.tar.gz",
             "size": 349501546, "tier": "core"},
            {"name": "nsynth-valid.jsonwav.tar.gz", "url": f"{MAGENTA}/nsynth-valid.jsonwav.tar.gz",
             "size": 1068767009, "tier": "core"},
            {"name": "nsynth-train.jsonwav.tar.gz", "url": f"{MAGENTA}/nsynth-train.jsonwav.tar.gz",
             "size": 23815298079, "tier": "large"},
        ],
    },
    {
        "id": "egfxset",
        "title": "EGFxSet",
        "pool": "commercial_cleared",
        "license": "CC BY 4.0",
        "license_url": "https://creativecommons.org/licenses/by/4.0/",
        "homepage": "https://egfxset.github.io/",
        "purpose": "Real electric-guitar tones through real effects hardware (attack/dynamics/timbre).",
        "notes": "Homepage states 'full open-access rights' and Zenodo lists CC BY 4.0. "
                 "Confirm the LICENSE file inside the package before commercial use.",
        "verify_license_inside_package": True,
        "files": [
            {"name": "egfxset_metadata.csv", "url": zenodo("7044411", "egfxset_metadata.csv"),
             "size": 2274, "md5": "ec8d160fe79469c7de8cad528d7d35e1", "tier": "core"},
            {"name": "Clean.zip", "url": zenodo("7044411", "Clean.zip"),
             "size": 431036829, "md5": "cdb1b401960f56becc8640387910e78a", "tier": "core"},
            {"name": "TubeScreamer.zip", "url": zenodo("7044411", "TubeScreamer.zip"),
             "size": 471923566, "md5": "b9c46ed65037d0bd17bdf82dc3125beb", "tier": "core"},
            {"name": "BluesDriver.zip", "url": zenodo("7044411", "BluesDriver.zip"),
             "size": 486282388, "md5": "b1d6dce9064a25a1cff2a0c40c30a2e4", "tier": "core"},
            {"name": "RAT.zip", "url": zenodo("7044411", "RAT.zip"),
             "size": 487361491, "md5": "afe9fc757a51d04126c23159706f4e8e", "tier": "core"},
            {"name": "Chorus.zip", "url": zenodo("7044411", "Chorus.zip"),
             "size": 440084981, "md5": "3698b3b1756917f93dadf27517d48479", "tier": "core"},
            {"name": "Flanger.zip", "url": zenodo("7044411", "Flanger.zip"),
             "size": 442229457, "md5": "f3f7b39c895a400d35c5b1314a1122bd", "tier": "core"},
            {"name": "Phaser.zip", "url": zenodo("7044411", "Phaser.zip"),
             "size": 428640814, "md5": "1842e2643dd34d7285a77506ca540df3", "tier": "core"},
            {"name": "Digital-Delay.zip", "url": zenodo("7044411", "Digital-Delay.zip"),
             "size": 431762831, "md5": "4a25d57bcb0083667bade7b3c42460bc", "tier": "core"},
            {"name": "TapeEcho.zip", "url": zenodo("7044411", "TapeEcho.zip"),
             "size": 437933126, "md5": "77adf4a6a8ed4eb566b2b8e77735c7dc", "tier": "core"},
            {"name": "Sweep-Echo.zip", "url": zenodo("7044411", "Sweep-Echo.zip"),
             "size": 436888284, "md5": "ea6dda440e9af6a19173facdf2bf17ac", "tier": "core"},
            {"name": "Spring-Reverb.zip", "url": zenodo("7044411", "Spring-Reverb.zip"),
             "size": 442162173, "md5": "21afc47594ed8f37db008f313e50c634", "tier": "core"},
            {"name": "Plate-Reverb.zip", "url": zenodo("7044411", "Plate-Reverb.zip"),
             "size": 433469529, "md5": "abbcc68d692f323e8af6aeb8d478c40d", "tier": "core"},
            {"name": "Hall-Reverb.zip", "url": zenodo("7044411", "Hall-Reverb.zip"),
             "size": 443452670, "md5": "c173bebdcbed50d4bc8803e0b30d6517", "tier": "core"},
        ],
    },
    {
        "id": "slakh2100",
        "title": "Slakh2100",
        "pool": "commercial_cleared",
        "license": "CC BY 4.0",
        "license_url": "https://creativecommons.org/licenses/by/4.0/",
        "homepage": "https://www.slakh.com/",
        "purpose": "Mixed-music context: guitar stem detection, note separation, interference.",
        "notes": "Sample-synth music, NOT a real-guitar tone reference. Large (~104 GB); --include-large only.",
        "files": [
            {"name": "slakh2100_flac_redux.tar.gz",
             "url": zenodo("4599666", "slakh2100_flac_redux.tar.gz"),
             "size": 104322767708, "md5": "f4b71b6c45ac9b506f59788456b3f0c4", "tier": "large"},
        ],
    },
    {
        "id": "guitarset",
        "title": "GuitarSet",
        "pool": "research_only",
        "license": "CC BY-NC 4.0",
        "license_url": "https://creativecommons.org/licenses/by-nc/4.0/",
        "homepage": "https://guitarset.weebly.com/",
        "purpose": "Real acoustic guitar: pitch tracks, string/fret, chords, six-channel pickup.",
        "notes": "NON-COMMERCIAL. Keep in research_only; do not use as unconditional commercial validation.",
        "files": [
            {"name": "GuitarSet.zip", "url": zenodo("1302060", "GuitarSet.zip"),
             "size": 7501128880, "md5": "f8b7c5cc66d2a50467e686be250baf16", "tier": "core"},
        ],
    },
    {
        "id": "idmt-smt-guitar",
        "title": "IDMT-SMT-GUITAR",
        "pool": "research_only",
        "license": "CC BY-NC-ND 4.0",
        "license_url": "https://creativecommons.org/licenses/by-nc-nd/4.0/",
        "homepage": "https://www.idmt.fraunhofer.de/en/publications/datasets/guitar.html",
        "purpose": "Articulation test set: fingering, picking, mutes, slides, bends, vibrato, harmonics.",
        "notes": "NON-COMMERCIAL + NO-DERIVATIVES. Isolated use; never for commercial model training.",
        "files": [
            {"name": "IDMT-SMT-GUITAR_V2.zip", "url": zenodo("7544110", "IDMT-SMT-GUITAR_V2.zip"),
             "size": 1329918978, "md5": "06796e08731bccffaed6ae59361486e4", "tier": "core"},
        ],
    },
    {
        "id": "gaps",
        "title": "GAPS (Guitar-Aligned Performance Scores)",
        "pool": "research_only",
        "license": "CC BY-NC-SA 4.0",
        "license_url": "https://creativecommons.org/licenses/by-nc-sa/4.0/",
        "homepage": "https://huggingface.co/datasets/xavriley/GAPS",
        "purpose": "Classical guitar performances with note-level MIDI alignment.",
        "notes": "Zenodo record hosts metadata/MIDI only (audio hosted elsewhere, e.g. YouTube/HF). "
                 "Official terms restrict to non-commercial research; do not treat an HF 'MIT' tag as audio clearance.",
        "files": [
            {"name": "gaps_v1_no_audio.zip", "url": zenodo("17152440", "gaps_v1_no_audio.zip"),
             "size": 7022261, "md5": "6a12e3ea1c865ae7a0abab95c9ed1b58", "tier": "core"},
        ],
        "manual_audio": "GAPS audio is not distributed as a direct archive; obtain it per official terms "
                        "(HF repo / YouTube links) and do NOT place it in a commercial pool.",
    },
    {
        "id": "medleydb",
        "title": "MedleyDB",
        "pool": "research_only",
        "license": "CC BY-NC-SA 4.0",
        "license_url": "https://creativecommons.org/licenses/by-nc-sa/4.0/",
        "homepage": "https://medleydb.weebly.com/",
        "purpose": "Real multi-track music with instrument stems (later-phase mixing context).",
        "notes": "Requires application/access request; second batch. Not auto-downloadable.",
        "files": [],
        "manual": "Application required: request access at the official MedleyDB site. Record the granted "
                  "terms and access date in manifests/provenance.jsonl before use.",
    },
]


# ---------------------------------------------------------------------------
# Helpers
# ---------------------------------------------------------------------------
def now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


def human(n: float) -> str:
    for unit in ("B", "KB", "MB", "GB", "TB"):
        if n < 1024 or unit == "TB":
            return f"{n:.1f}{unit}"
        n /= 1024
    return f"{n:.1f}TB"


def free_bytes(path: Path) -> int:
    probe = path
    while not probe.exists() and probe.parent != probe:
        probe = probe.parent
    return shutil.disk_usage(probe).free


def hash_file(path: Path, algo: str) -> str:
    h = hashlib.new(algo)
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def curl(url: str, dest: Path) -> int:
    """Resumable single-stream download of url -> dest. Returns curl exit code."""
    dest.parent.mkdir(parents=True, exist_ok=True)
    cmd = [
        "curl", "-L", "--fail", "--connect-timeout", "30",
        "--retry", "5", "--retry-delay", "10", "--retry-all-errors",
        "-C", "-", "-o", str(dest), url,
    ]
    return subprocess.call(cmd)


# Parallel segmented download. Needed because some hosts (e.g. Zenodo/CERN) are
# throttled per connection (~20 KB/s here); N connections scale aggregate rate.
PARALLEL_MIN_BYTES = 4 * 1024 * 1024  # below this, single stream is simpler


def _fetch_segment(url: str, part: Path, start: int, end: int, tries: int) -> bool:
    """Download byte range [start,end] into `part`, resuming within the segment."""
    target = end - start + 1
    for attempt in range(tries):
        have = part.stat().st_size if part.exists() else 0
        if have > target:
            part.unlink(missing_ok=True)
            have = 0
        if have >= target:
            return True
        with part.open("ab") as fh:
            subprocess.call(
                ["curl", "-sL", "--fail", "--connect-timeout", "30",
                 "--retry", "3", "--retry-delay", "10", "--retry-all-errors",
                 "-r", f"{start + have}-{end}", url], stdout=fh)
        if part.exists() and part.stat().st_size >= target:
            return True
        time.sleep(min(30, 5 * (attempt + 1)))
    return part.exists() and part.stat().st_size >= target


def download_parallel(url: str, dest: Path, size: int, connections: int, tries: int) -> bool:
    """Segmented, resumable parallel download -> dest. Used when server supports ranges."""
    seg = (size + connections - 1) // connections
    parts = []
    for i in range(connections):
        s = i * seg
        e = min(size, s + seg) - 1
        if s > e:
            break
        parts.append((i, s, e, dest.parent / f".{dest.name}.part{i}"))
    with ThreadPoolExecutor(max_workers=len(parts)) as pool:
        futures = [pool.submit(_fetch_segment, url, p, s, e, tries) for (_, s, e, p) in parts]
        if not all(f.result() for f in futures):
            return False
    tmp = dest.with_name(dest.name + ".assembling")
    with tmp.open("wb") as out:
        for (_, _, _, p) in parts:
            with p.open("rb") as pf:
                shutil.copyfileobj(pf, out)
    tmp.replace(dest)
    for (_, _, _, p) in parts:
        p.unlink(missing_ok=True)
    return True


def classify(dest: Path, spec: dict) -> str:
    """Return one of: missing | partial | complete | mismatch."""
    if not dest.exists():
        return "missing"
    size = dest.stat().st_size
    expected = spec.get("size")
    if expected and size < expected:
        return "partial"
    # Size matches (or unknown) -> check checksum if available
    if spec.get("md5"):
        return "complete" if hash_file(dest, "md5") == spec["md5"] else "mismatch"
    return "complete" if (not expected or size == expected) else "mismatch"


# ---------------------------------------------------------------------------
# Download engine
# ---------------------------------------------------------------------------
def download_file(dest: Path, spec: dict, args, provenance: list, sha_records: list) -> str:
    state = classify(dest, spec)
    if state == "complete":
        print(f"    [skip] {spec['name']} (already complete)")
    else:
        if state == "mismatch":
            print(f"    [redo] {spec['name']} checksum/size mismatch -> re-download")
            dest.unlink(missing_ok=True)
        need = spec.get("size", 0) - (dest.stat().st_size if dest.exists() else 0)
        if need > free_bytes(dest) :
            print(f"    [BLOCKED] {spec['name']}: need {human(need)}, only {human(free_bytes(dest))} free")
            return "blocked"
        if args.dry_run:
            print(f"    [dry-run] {spec['name']} ({human(spec.get('size', 0))})")
            return "skipped"
        use_parallel = (args.connections > 1 and spec.get("size", 0) >= PARALLEL_MIN_BYTES)
        for attempt in range(1, args.retries + 1):
            mode = f"{args.connections}x" if use_parallel else "1x"
            print(f"    [get ] {spec['name']} ({mode}, attempt {attempt}/{args.retries}) "
                  f"{human(spec.get('size', 0))}")
            if use_parallel:
                download_parallel(spec["url"], dest, spec["size"], args.connections, args.retries)
            else:
                curl(spec["url"], dest)
            state = classify(dest, spec)
            if state == "complete":
                break
            time.sleep(min(60, 5 * attempt))
        if state == "complete":
            print(f"    [done] {spec['name']}")
        else:
            print(f"    [FAIL] {spec['name']} (state={state})")
            return "failed"

    # Record integrity
    sha = hash_file(dest, "sha256")
    md5 = hash_file(dest, "md5")
    sha_records.append(f"{sha}  {dest.relative_to(args.root)}")
    provenance.append({
        "ts": now_iso(),
        "action": "download",
        "pool": spec["_pool"],
        "dataset": spec["_dataset"],
        "file": dest.name,
        "rel_path": str(dest.relative_to(args.root)),
        "url": spec["url"],
        "size": dest.stat().st_size,
        "sha256": sha,
        "md5": md5,
        "source_md5": spec.get("md5", ""),
        "md5_match": (md5 == spec["md5"]) if spec.get("md5") else None,
    })
    return "ok"


def select_datasets(args) -> list:
    chosen = []
    for ds in CATALOG:
        if args.only and ds["id"] not in args.only:
            continue
        if args.pool and ds["pool"] != args.pool:
            continue
        if args.pilot and ds["id"] not in ("nsynth", "gaps"):
            continue
        chosen.append(ds)
    return chosen


def run_pass(args, datasets, manifests_dir) -> tuple:
    provenance: list = []
    sha_records: list = []
    counts = {"ok": 0, "skip": 0, "failed": 0, "blocked": 0, "skipped": 0}
    for ds in datasets:
        pool_dir = args.root / ds["pool"] / ds["id"]
        print(f"\n== {ds['id']} [{ds['pool']}] {ds['license']} ==", flush=True)
        if ds.get("manual"):
            print(f"    [manual] {ds['manual']}", flush=True)
            continue
        if ds.get("manual_audio"):
            print(f"    [manual-audio] {ds['manual_audio']}", flush=True)
        files = [f for f in ds["files"] if f["tier"] == "core" or args.include_large]
        if not files:
            print("    (no auto-downloadable files)", flush=True)
            continue
        for spec in files:
            spec = dict(spec)
            spec["_dataset"] = ds["id"]
            spec["_pool"] = ds["pool"]
            dest = pool_dir / spec["name"]
            res = download_file(dest, spec, args, provenance, sha_records)
            counts[{"ok": "ok", "skipped": "skipped"}.get(res, res)] += 1
            # Persist integrity evidence incrementally so a long single pass that is
            # interrupted (or still running) never loses already-hashed files.
            write_provenance(manifests_dir, provenance)
            write_sha(manifests_dir, args.root, sha_records)
            provenance.clear()
            sha_records.clear()
    return counts


def write_provenance(manifests_dir: Path, entries: list) -> None:
    if not entries:
        return
    p = manifests_dir / "provenance.jsonl"
    # Dedup by rel_path: complete files are re-recorded on every loop pass, so keep
    # only the first record per file to avoid unbounded growth.
    seen = set()
    if p.exists():
        for ln in p.read_text(encoding="utf-8").splitlines():
            try:
                seen.add(json.loads(ln).get("rel_path"))
            except Exception:
                continue
    with p.open("a", encoding="utf-8") as f:
        for e in entries:
            if e.get("rel_path") in seen:
                continue
            seen.add(e.get("rel_path"))
            f.write(json.dumps(e, ensure_ascii=False) + "\n")


def write_sha(manifests_dir: Path, root: Path, new_records: list) -> None:
    p = manifests_dir / "files.sha256"
    existing = set()
    if p.exists():
        existing = {ln.split("  ", 1)[-1] for ln in p.read_text().splitlines() if "  " in ln}
    lines = []
    if not p.exists():
        lines.append("# GAB local file SHA-256 (regenerated per download pass)\n")
    for rec in new_records:
        rel = rec.split("  ", 1)[-1]
        if rel not in existing:
            lines.append(rec + "\n")
    with p.open("a", encoding="utf-8") as f:
        f.writelines(lines)


def write_catalog_manifests(root: Path, manifests_dir: Path, args) -> None:
    datasets = []
    license_rows = []
    for ds in CATALOG:
        total = sum(f["size"] for f in ds["files"] if f["tier"] == "core")
        total_large = sum(f["size"] for f in ds["files"] if f["tier"] == "large")
        datasets.append({
            "id": ds["id"], "title": ds["title"], "pool": ds["pool"],
            "license": ds["license"], "license_url": ds["license_url"],
            "homepage": ds["homepage"], "purpose": ds["purpose"], "notes": ds["notes"],
            "file_count": len(ds["files"]),
            "core_bytes": total, "large_optional_bytes": total_large,
            "files": [{k: f[k] for k in ("name", "url", "size", "tier") if k in f} for f in ds["files"]],
        })
        license_rows.append({
            "dataset": ds["id"], "license": ds["license"], "pool": ds["pool"],
            "commercial_ok": ds["pool"] == "commercial_cleared",
            "verify_license_inside_package": ds.get("verify_license_inside_package", False),
            "manual": bool(ds.get("manual")),
        })
    (manifests_dir / "datasets.json").write_text(
        json.dumps({"generated": now_iso(), "root": str(root), "datasets": datasets},
                   ensure_ascii=False, indent=2), encoding="utf-8")
    (manifests_dir / "license-review.json").write_text(
        json.dumps({"generated": now_iso(), "rows": license_rows}, ensure_ascii=False, indent=2),
        encoding="utf-8")
    # Optional YAML mirror (only if pyyaml present)
    try:
        import yaml
        (manifests_dir / "datasets.yaml").write_text(
            yaml.safe_dump({"generated": now_iso(), "root": str(root), "datasets": datasets},
                           allow_unicode=True, sort_keys=False), encoding="utf-8")
    except Exception:
        pass


def ensure_layout(root: Path) -> Path:
    manifests = root / "manifests"
    for p in [root / "commercial_cleared", root / "research_only", manifests,
              root / "normalized", root / "normalized" / "mono", root / "normalized" / "stereo",
              root / "normalized" / "aligned",
              root / "benchmark", root / "benchmark" / "pitch", root / "benchmark" / "onset",
              root / "benchmark" / "decay", root / "benchmark" / "timbre",
              root / "benchmark" / "articulation", root / "benchmark" / "chord",
              root / "benchmark" / "listening",
              root / "reports", root / "reports" / "dataset-audit",
              root / "reports" / "acoustic-regression", root / "reports" / "listening-test"]:
        p.mkdir(parents=True, exist_ok=True)
    # HTML-free README explaining the isolation boundary
    readme = root / "README.txt"
    if not readme.exists():
        readme.write_text(
            "Guitar Acoustic Benchmark (GAB) data root.\n\n"
            "Pools are physically isolated:\n"
            "  commercial_cleared/  licenses that allow commercial use\n"
            "  research_only/       NC / ND / SA data; research use only, never in commercial\n"
            "                       training, shipping, or benchmark marketing claims\n\n"
            "Original files are read-only: never overwrite or re-encode in place.\n"
            "See manifests/ for datasets, license review, SHA-256 and provenance.\n", encoding="utf-8")
    return manifests


def print_list() -> None:
    print(f"{'id':<18}{'pool':<20}{'license':<18}{'core':>10}{'large':>10}  title")
    for ds in CATALOG:
        core = sum(f["size"] for f in ds["files"] if f["tier"] == "core")
        large = sum(f["size"] for f in ds["files"] if f["tier"] == "large")
        print(f"{ds['id']:<18}{ds['pool']:<20}{ds['license']:<18}"
              f"{human(core):>10}{human(large):>10}  {ds['title']}")


def main() -> int:
    ap = argparse.ArgumentParser(description="GAB dataset fetcher (resumable, license-tiered).")
    ap.add_argument("--root", default=DEFAULT_ROOT, help=f"data root (default {DEFAULT_ROOT})")
    ap.add_argument("--list", action="store_true", help="list catalog and exit")
    ap.add_argument("--manifests-only", action="store_true", help="write manifests and exit")
    ap.add_argument("--only", help="comma-separated dataset ids")
    ap.add_argument("--pool", choices=POOLS, help="restrict to one pool")
    ap.add_argument("--pilot", action="store_true", help="small permissive pilot (nsynth + gaps metadata)")
    ap.add_argument("--all", action="store_true", help="select every dataset")
    ap.add_argument("--include-large", action="store_true", help="include >10GB files (slakh, nsynth-train)")
    ap.add_argument("--min-free-gb", type=float, default=20.0, help="abort a pass below this free space")
    ap.add_argument("--retries", type=int, default=8, help="attempts per file")
    ap.add_argument("--connections", type=int, default=6,
                    help="parallel range connections per file for >=4MB files (default 6; 1=off)")
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--loop", action="store_true", help="keep running until all selected files are complete")
    ap.add_argument("--interval-sec", type=int, default=1800, help="sleep between loop passes")
    ap.add_argument("--verify-only", action="store_true", help="re-hash existing files without downloading")
    ap.add_argument("--proxy", default=os.environ.get("GAB_PROXY"),
                    help="proxy URL for curl, e.g. http://127.0.0.1:1082 (else GAB_PROXY env)")
    args = ap.parse_args()

    if args.list:
        print_list()
        return 0

    args.root = Path(args.root).expanduser()
    if args.proxy:
        os.environ["https_proxy"] = args.proxy
        os.environ["http_proxy"] = args.proxy
        print(f"proxy     : {args.proxy}")
    if args.only:
        args.only = {s.strip() for s in args.only.split(",") if s.strip()}

    manifests = ensure_layout(args.root)
    write_catalog_manifests(args.root, manifests, args)
    print(f"data root : {args.root}")
    print(f"free space: {human(free_bytes(args.root))}")

    if args.manifests_only:
        print(f"wrote manifests to {manifests}")
        return 0

    if not any([args.only, args.pool, args.pilot, args.all]):
        print("\nNo selection given. Showing catalog:\n")
        print_list()
        print("\nSelect with --pilot / --pool / --only / --all (see --help).")
        return 0

    datasets = select_datasets(args)
    if not datasets:
        print("No datasets matched the selection.")
        return 1

    # total remaining estimate
    remaining = 0
    for ds in datasets:
        for f in ds["files"]:
            if f["tier"] == "core" or args.include_large:
                d = args.root / ds["pool"] / ds["id"] / f["name"]
                remaining += max(0, f["size"] - (d.stat().st_size if d.exists() else 0))
    print(f"selected  : {', '.join(d['id'] for d in datasets)}")
    print(f"remaining : ~{human(remaining)} of download")

    if args.verify_only:
        print("[verify-only] re-hashing existing files not implemented as separate mode; "
              "run a normal pass (completed files are skipped).")
        return 0

    while True:
        if free_bytes(args.root) < args.min_free_gb * 1024**3:
            print(f"[ABORT] free space {human(free_bytes(args.root))} < "
                  f"--min-free-gb {args.min_free_gb}GB. Stopping to protect the volume.")
            return 2
        counts = run_pass(args, select_datasets(args), manifests)
        print(f"\npass summary: {counts}")
        print(f"free space after pass: {human(free_bytes(args.root))}")
        if not args.loop:
            break
        # loop mode: stop when nothing left to do
        pending = 0
        for ds in select_datasets(args):
            for f in ds["files"]:
                if f["tier"] == "core" or args.include_large:
                    d = args.root / ds["pool"] / ds["id"] / f["name"]
                    spec = dict(f)
                    if classify(d, spec) != "complete":
                        pending += 1
        if pending == 0:
            print("all selected files complete; loop finished.")
            break
        print(f"{pending} file(s) still pending; sleeping {args.interval_sec}s before next pass.")
        time.sleep(args.interval_sec)
    return 0


if __name__ == "__main__":
    sys.exit(main())
