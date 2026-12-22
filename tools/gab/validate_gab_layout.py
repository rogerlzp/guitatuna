#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
GAB layout & dataset-split validator (W2-02-A executable spec).

Enforces the normative rules in
`docs/评审记录/DaishuTuner-GAB-目录与数据集划分规范-W2-02-A-20261210.md`:

  R1.x  pool topology / dataset registry / pool isolation
  N2.x  normalized + slice file naming
  S3.x  slice registration fields
  G4.x  group_key no-leak across splits, research pool never in frozen_test
  F4.x  frozen_test hash lock

Exit codes: 0 = pass, 1 = violations found, 2 = environment problem.
"""

from __future__ import annotations

import argparse
import datetime as _dt
import hashlib
import json
import os
import re
import sys
from pathlib import Path
from typing import Dict, List, Optional, Set

try:
    import yaml
except Exception:  # pragma: no cover
    yaml = None

DEFAULT_ROOT = os.environ.get("GAB_DATA_ROOT", "/Volumes/quantdata/guitatuna-data")
REQUIRED_TOP = ("commercial_cleared", "research_only", "manifests", "normalized", "benchmark", "reports")
POOLS = ("commercial_cleared", "research_only")
DIMENSIONS = ("pitch", "onset", "decay", "timbre", "articulation", "chord", "listening")
SPLIT_VALUES_COMMERCIAL = ("dev", "validation", "frozen_test")
SPLIT_VALUES_RESEARCH = ("dev", "validation", "research")
SLICE_INDEX_RE = re.compile(r"^\d{5}$")
FROZEN_LOCK = "frozen_test.lock"

BLOCKER, ERROR, WARN = "BLOCKER", "ERROR", "WARN"


class Findings:
    def __init__(self) -> None:
        self.items: List[Dict[str, str]] = []

    def add(self, level: str, code: str, message: str, ref: str = "") -> None:
        self.items.append({"level": level, "code": code, "message": message, "ref": ref})

    def count(self, level: str) -> int:
        return sum(1 for i in self.items if i["level"] == level)


def load_registry(root: Path, f: Findings) -> Dict[str, str]:
    """Return {dataset_id: pool} from manifests/datasets.json."""
    reg: Dict[str, str] = {}
    p = root / "manifests" / "datasets.json"
    if not p.exists():
        f.add(WARN, "W_REGISTRY_MISSING", "manifests/datasets.json not found; dir-registry checks skipped", str(p))
        return reg
    try:
        data = json.loads(p.read_text(encoding="utf-8"))
    except Exception as e:
        f.add(ERROR, "E_REGISTRY_PARSE", f"cannot parse datasets.json: {e}", str(p))
        return reg
    entries = data.get("datasets", data) if isinstance(data, dict) else data
    if not isinstance(entries, list):
        f.add(ERROR, "E_REGISTRY_SHAPE", "datasets.json must be a list or {'datasets': [...]}", str(p))
        return reg
    for e in entries:
        if isinstance(e, dict) and e.get("id") and e.get("pool"):
            reg[str(e["id"])] = str(e["pool"])
    return reg


def check_topology(root: Path, reg: Dict[str, str], f: Findings) -> None:
    for name in REQUIRED_TOP:
        if not (root / name).is_dir():
            f.add(ERROR, "E_TOPO_MISSING", f"required top-level dir missing: {name}/", str(root / name))
    for pool in POOLS:
        pool_dir = root / pool
        if not pool_dir.is_dir():
            continue
        for child in sorted(pool_dir.iterdir()):
            if not child.is_dir():
                continue
            ds = child.name
            if reg and ds not in reg:
                f.add(ERROR, "E_UNREGISTERED_DATASET_DIR", f"unregistered dataset dir under {pool}/", str(child))
            elif reg and reg.get(ds) != pool:
                f.add(ERROR, "E_DATASET_POOL_MISMATCH",
                      f"dataset '{ds}' declared pool={reg.get(ds)} but found under {pool}/", str(child))


def check_normalized(root: Path, reg: Dict[str, str], f: Findings) -> int:
    n = 0
    base = root / "normalized"
    if not base.is_dir():
        return 0
    for chan in ("mono", "stereo", "aligned"):
        d = base / chan
        if not d.is_dir():
            continue
        for fp in d.iterdir():
            if fp.is_dir():
                continue
            n += 1
            if fp.suffix.lower() != ".wav":
                f.add(ERROR, "E_NORMALIZED_EXT", f"normalized file must be .wav: {fp.name}", str(fp))
                continue
            stem = fp.stem
            if "__" not in stem:
                f.add(ERROR, "E_NORMALIZED_NAME", f"normalized name must be '<dataset_id>__<rest>.wav': {fp.name}", str(fp))
                continue
            ds = stem.split("__", 1)[0]
            if reg and ds not in reg:
                f.add(ERROR, "E_NORMALIZED_DATASET_UNKNOWN", f"normalized file dataset prefix '{ds}' not registered", str(fp))
    return n


def check_benchmark(root: Path, reg: Dict[str, str], f: Findings) -> int:
    n = 0
    base = root / "benchmark"
    if not base.is_dir():
        return 0
    for dim_dir in sorted(base.iterdir()):
        if not dim_dir.is_dir():
            continue
        if dim_dir.name not in DIMENSIONS:
            f.add(ERROR, "E_SLICE_DIM_UNKNOWN", f"benchmark dir not a known dimension: {dim_dir.name}", str(dim_dir))
        for fp in dim_dir.iterdir():
            if fp.is_dir():
                continue
            n += 1
            if fp.suffix.lower() != ".wav":
                continue
            parts = fp.stem.split("__")
            ok = len(parts) >= 3 and SLICE_INDEX_RE.match(parts[-1]) is not None
            if not ok:
                f.add(ERROR, "E_SLICE_NAME",
                      f"slice name must be '<dataset_id>__<group_key>__<index:05d>.wav': {fp.name}", str(fp))
                continue
            if reg and parts[0] not in reg:
                f.add(ERROR, "E_SLICE_DATASET_UNKNOWN", f"slice dataset prefix '{parts[0]}' not registered", str(fp))
    return n


def load_splits(path: Path, f: Findings) -> List[Dict]:
    if yaml is None:
        f.add(ERROR, "E_YAML_MISSING", "PyYAML not available; cannot read splits file")
        return []
    if not path.exists():
        f.add(WARN, "W_SPLITS_MISSING", f"splits file not found: {path}", str(path))
        return []
    try:
        data = yaml.safe_load(path.read_text(encoding="utf-8")) or {}
    except Exception as e:
        f.add(ERROR, "E_SPLITS_PARSE", f"cannot parse splits yaml: {e}", str(path))
        return []
    slices = data.get("slices") or []
    if not isinstance(slices, list):
        f.add(ERROR, "E_SPLITS_SHAPE", "splits yaml 'slices' must be a list", str(path))
        return []
    if not slices:
        f.add(WARN, "W_SPLITS_EMPTY", "splits file has no slices yet", str(path))
    return slices


def check_splits(slices: List[Dict], reg: Dict[str, str], f: Findings) -> Dict[str, int]:
    """Validate fields, pool/split legality, and group_key no-leak."""
    group_to_split: Dict[str, str] = {}
    counts: Dict[str, int] = {}
    for i, s in enumerate(slices):
        ref = f"slices[{i}]"
        if not isinstance(s, dict):
            f.add(ERROR, "E_SPLIT_SHAPE", "slice entry must be a mapping", ref)
            continue
        sid = s.get("slice_id", "")
        ds = s.get("dataset_id", "")
        grp = s.get("group_key", "")
        split = s.get("split", "")
        if not (sid and ds and grp and split):
            f.add(ERROR, "E_SPLIT_FIELD_MISSING",
                  "slice entry requires slice_id/dataset_id/group_key/split", ref)
            continue
        if reg and ds not in reg:
            f.add(ERROR, "E_SPLIT_DATASET_UNKNOWN", f"split entry references unregistered dataset '{ds}'", sid)
        pool = reg.get(ds, s.get("pool", ""))
        allowed = SPLIT_VALUES_COMMERCIAL if pool == "commercial_cleared" else SPLIT_VALUES_RESEARCH
        if split not in allowed:
            f.add(ERROR, "E_SPLIT_INVALID_VALUE",
                  f"split '{split}' not allowed for pool '{pool}' (allowed: {allowed})", sid)
        if pool == "research_only" and split == "frozen_test":
            f.add(BLOCKER, "E_SPLIT_RESEARCH_FROZEN",
                   "research_only data must not enter commercial frozen_test", sid)
        counts[split] = counts.get(split, 0) + 1
        gkey = f"{ds}:{grp}"
        prev = group_to_split.get(gkey)
        if prev is not None and prev != split:
            f.add(BLOCKER, "E_GROUP_LEAK",
                  f"group_key '{gkey}' appears in both '{prev}' and '{split}'", sid)
        else:
            group_to_split[gkey] = split
    # ratio advisory over dev/validation/frozen_test
    total = sum(counts.get(k, 0) for k in SPLIT_VALUES_COMMERCIAL)
    if total >= 10:
        for k, target in (("dev", 0.6), ("validation", 0.2), ("frozen_test", 0.2)):
            ratio = counts.get(k, 0) / total
            if abs(ratio - target) > 0.15:
                f.add(WARN, "W_SPLIT_RATIO",
                      f"split '{k}' ratio {ratio:.2f} deviates from target {target:.2f}")
    return counts


def check_frozen_lock(root: Path, slices: List[Dict], f: Findings) -> Optional[str]:
    lock = root / "manifests" / FROZEN_LOCK
    frozen = [s for s in slices if isinstance(s, dict) and s.get("split") == "frozen_test"]
    lines = sorted(f"{s.get('slice_id','')}\t{s.get('file_sha256','')}" for s in frozen)
    sig = hashlib.sha256("\n".join(lines).encode("utf-8")).hexdigest()
    if not lock.exists():
        if frozen:
            f.add(WARN, "W_FROZEN_LOCK_MISSING", "frozen_test present but no manifests/frozen_test.lock", str(lock))
        return sig
    stored = lock.read_text(encoding="utf-8").strip()
    if stored != sig:
        f.add(BLOCKER, "E_FROZEN_LOCK_MISMATCH",
              "frozen_test lock mismatch: frozen set was modified after freeze", str(lock))
    return sig


def main() -> int:
    ap = argparse.ArgumentParser(description="GAB layout & split validator (W2-02-A)")
    ap.add_argument("--root", default=DEFAULT_ROOT, help="GAB data root")
    ap.add_argument("--splits", default=str(Path(__file__).with_name("gab_splits.yaml")), help="splits yaml")
    ap.add_argument("--report", default="", help="write JSON report to this path")
    ap.add_argument("--strict", action="store_true", help="treat WARN as failure")
    ap.add_argument("--update-lock", action="store_true", help="write/refresh frozen_test.lock from current splits")
    args = ap.parse_args()

    root = Path(args.root).expanduser().resolve()
    f = Findings()
    if not root.is_dir():
        print(f"[FAIL] data root not found: {root}", file=sys.stderr)
        return 2

    reg = load_registry(root, f)
    check_topology(root, reg, f)
    n_norm = check_normalized(root, reg, f)
    n_bench = check_benchmark(root, reg, f)
    slices = load_splits(Path(args.splits).expanduser(), f)
    counts = check_splits(slices, reg, f)
    sig = check_frozen_lock(root, slices, f)

    if args.update_lock:
        lock = root / "manifests" / FROZEN_LOCK
        lock.parent.mkdir(parents=True, exist_ok=True)
        lock.write_text(sig + "\n", encoding="utf-8")
        print(f"[lock] frozen_test.lock updated -> {sig[:16]}...")

    report = {
        "generated_at": _dt.datetime.now().isoformat(timespec="seconds"),
        "root": str(root),
        "splits_file": str(args.splits),
        "registry_datasets": len(reg),
        "counts": {
            "normalized_files": n_norm,
            "benchmark_slices": n_bench,
            "splits": counts,
        },
        "frozen_test_signature": sig,
        "findings": f.items,
        "summary": {lvl: f.count(lvl) for lvl in (BLOCKER, ERROR, WARN)},
    }
    if args.report:
        rp = Path(args.report)
        rp.parent.mkdir(parents=True, exist_ok=True)
        rp.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")

    print(f"GAB layout audit @ {root}")
    print(f"  datasets={len(reg)} normalized={n_norm} slices={n_bench} splits={counts}")
    for lvl in (BLOCKER, ERROR, WARN):
        for it in f.items:
            if it["level"] == lvl:
                print(f"  [{lvl}] {it['code']}: {it['message']}  {it['ref']}")
    bad = f.count(BLOCKER) + f.count(ERROR) + (f.count(WARN) if args.strict else 0)
    print(f"  summary: BLOCKER={f.count(BLOCKER)} ERROR={f.count(ERROR)} WARN={f.count(WARN)}")
    if bad:
        print("  RESULT: FAIL")
        return 1
    print("  RESULT: PASS")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
