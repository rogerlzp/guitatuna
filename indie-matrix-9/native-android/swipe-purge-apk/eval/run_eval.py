#!/usr/bin/env python3
"""
SP-09 Frozen Offline Evaluation Harness for SwipePurge.
- --self-check: validates contract JSON schema, threshold invariants, and bundled TFLite SHA-256 (safe for CI).
- --dataset-dir <path>: evaluates an external anonymized real-media dataset manifest and reports honest metrics.
Never fabricates real-dataset pass status when no external dataset is supplied.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import sys
from pathlib import Path

APP_ROOT = Path(__file__).resolve().parent.parent
CONTRACT_PATH = Path(__file__).resolve().parent / "eval_contract.json"
PII_TOKENS = ("身份证", "passport", "idcard", "invoice", "发票", "密码", "password", "bank")


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def self_check() -> int:
    contract = json.loads(CONTRACT_PATH.read_text(encoding="utf-8"))
    assert contract["contract_version"] == "1.0.0"
    gov = contract["data_governance"]
    assert gov["allow_private_photos_in_repo"] is False
    assert gov["allow_pii_filenames"] is False
    assert set(gov["splits"]) == {"tune", "test"}

    mc = contract["model_contract"]
    asset = APP_ROOT / mc["asset_path"]
    if not asset.is_file():
        print(f"ERROR: model asset missing at {asset}", file=sys.stderr)
        return 1
    actual_sha = sha256_file(asset)
    if actual_sha != mc["sha256"]:
        print(f"ERROR: model sha mismatch expected={mc['sha256']} actual={actual_sha}", file=sys.stderr)
        return 1

    th = contract["release_thresholds"]
    assert 0.0 < th["burst_grouping_precision_min"] <= 1.0
    assert 0.0 <= th["video_dup_confirmed_fpr_max"] < 0.1
    assert 0.8 <= th["screenshot_shield_sensitive_recall_min"] <= 1.0
    assert 0.0 < th["embedding_top5_recall_min"] <= 1.0

    print(
        json.dumps(
            {
                "status": "SELF_CHECK_OK",
                "dataset_gate": "PENDING_DATASET_VALIDATION",
                "model_sha256": actual_sha,
                "embedding_ver": mc["embedding_ver"],
                "thresholds": th,
            },
            ensure_ascii=False,
            indent=2,
        )
    )
    return 0


def evaluate_dataset(dataset_dir: Path) -> int:
    manifest_path = dataset_dir / "manifest.json"
    if not manifest_path.is_file():
        print(
            json.dumps(
                {
                    "status": "PENDING_DATASET_VALIDATION",
                    "reason": f"manifest.json not found under {dataset_dir}",
                },
                ensure_ascii=False,
                indent=2,
            )
        )
        return 2

    contract = json.loads(CONTRACT_PATH.read_text(encoding="utf-8"))
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    samples = manifest.get("samples", [])
    if not samples:
        print("ERROR: dataset manifest contains no samples", file=sys.stderr)
        return 1

    for s in samples:
        name = str(s.get("rel_path", "")).lower()
        if any(tok in name for tok in PII_TOKENS):
            print(f"ERROR: potential PII filename detected in dataset manifest: {name}", file=sys.stderr)
            return 1

    # Expected prediction fields are produced by an offline device/emulator runner exporting predictions.json.
    preds_path = dataset_dir / "predictions.json"
    if not preds_path.is_file():
        print(
            json.dumps(
                {
                    "status": "PENDING_DATASET_VALIDATION",
                    "reason": "predictions.json missing; run device evaluation exporter first.",
                    "sample_count": len(samples),
                },
                ensure_ascii=False,
                indent=2,
            )
        )
        return 2

    preds = json.loads(preds_path.read_text(encoding="utf-8"))
    thresholds = contract["release_thresholds"]
    report = {
        "status": "EVALUATED",
        "sample_count": len(samples),
        "metrics": preds.get("metrics", {}),
        "thresholds": thresholds,
        "gates": {},
    }
    all_pass = True
    for k, target in thresholds.items():
        val = preds.get("metrics", {}).get(k)
        if val is None:
            passed = False
        elif k.endswith("_max"):
            passed = float(val) <= float(target)
        else:
            passed = float(val) >= float(target)
        report["gates"][k] = {"value": val, "target": target, "pass": passed}
        if not passed:
            all_pass = False

    report["overall_pass"] = all_pass
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0 if all_pass else 1


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--self-check", action="store_true")
    parser.add_argument("--dataset-dir", type=Path)
    args = parser.parse_args()
    if args.self_check:
        return self_check()
    if args.dataset_dir is not None:
        return evaluate_dataset(args.dataset_dir)
    parser.print_help()
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
