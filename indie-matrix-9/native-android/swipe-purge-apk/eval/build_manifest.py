#!/usr/bin/env python3
"""SP-09 de-identified dataset & manifest builder (strictly external to Git repo).

Usage:
  python3 eval/build_manifest.py --self-check
  python3 eval/build_manifest.py --dataset-dir /ext/pack --expected-git-commit <sha> --init-predictions-template
  python3 eval/build_manifest.py --anonymize-from /ext/raw --dataset-dir /ext/clean-pack \
      --expected-git-commit <sha> --init-predictions-template
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
import subprocess
import sys
import tempfile
from collections import Counter
from pathlib import Path

EVAL_DIR = Path(__file__).resolve().parent
APP_ROOT = EVAL_DIR.parent
REPO_ROOT = APP_ROOT.parent.parent.parent.resolve()
CONTRACT_PATH = EVAL_DIR / "eval_contract.json"
PII_TOKENS = ("身份证", "passport", "idcard", "invoice", "发票", "密码", "password", "bank")
VALID_SPLITS = ("tune", "test")
GIT_SHA_RE = re.compile(r"^[0-9a-fA-F]{7,40}$")
IGNORED_FILES = {"manifest.json", "predictions.json", "predictions.template.json", ".ds_store"}


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def is_inside_repo(path: Path, repo_root: Path = REPO_ROOT) -> bool:
    rp = path.resolve()
    rr = repo_root.resolve()
    return rp == rr or rr in rp.parents


def detect_git_head() -> str | None:
    try:
        out = subprocess.check_output(
            ["git", "rev-parse", "HEAD"], cwd=REPO_ROOT, stderr=subprocess.DEVNULL, text=True
        ).strip()
        return out if GIT_SHA_RE.match(out) else None
    except Exception:
        return None


def _check_pii(name: str) -> None:
    low = name.lower()
    if any(tok in low for tok in PII_TOKENS):
        raise ValueError(f"Potential PII filename rejected: {name}")


def anonymize_copy(raw_dir: Path, dst_dir: Path) -> int:
    if is_inside_repo(dst_dir):
        raise ValueError(f"Privacy redline: dataset-dir must be outside Git repo ({REPO_ROOT}): {dst_dir}")
    dst_dir.mkdir(parents=True, exist_ok=True)
    copied = 0
    for split in VALID_SPLITS:
        split_src = raw_dir / split
        if not split_src.is_dir():
            continue
        for cat_dir in sorted(p for p in split_src.iterdir() if p.is_dir()):
            cat_dst = dst_dir / split / cat_dir.name
            cat_dst.mkdir(parents=True, exist_ok=True)
            idx = 0
            for src_file in sorted(p for p in cat_dir.rglob("*") if p.is_file()):
                if src_file.name.lower() in IGNORED_FILES:
                    continue
                idx += 1
                ext = src_file.suffix.lower() or ".bin"
                dst_file = cat_dst / f"{cat_dir.name}_{idx:05d}{ext}"
                shutil.copy2(src_file, dst_file)
                copied += 1
    return copied


def build_manifest(
    dataset_dir: Path,
    expected_git_commit: str,
    init_predictions_template: bool = False,
    repo_root: Path = REPO_ROOT,
) -> dict:
    if is_inside_repo(dataset_dir, repo_root=repo_root):
        raise ValueError(f"Privacy redline: dataset-dir must be outside Git repo ({repo_root}): {dataset_dir}")
    if not GIT_SHA_RE.match(expected_git_commit):
        raise ValueError(f"Invalid expected_git_commit SHA format: {expected_git_commit}")
    if not dataset_dir.is_dir():
        raise ValueError(f"dataset-dir does not exist: {dataset_dir}")

    contract = json.loads(CONTRACT_PATH.read_text(encoding="utf-8"))
    min_counts = contract["minimum_real_dataset_samples"]
    samples: list[dict] = []
    split_counts: Counter[str] = Counter()
    test_cat_counts: Counter[str] = Counter()

    for split in VALID_SPLITS:
        split_dir = dataset_dir / split
        if not split_dir.is_dir():
            continue
        for cat_dir in sorted(p for p in split_dir.iterdir() if p.is_dir()):
            category = cat_dir.name
            for f in sorted(p for p in cat_dir.rglob("*") if p.is_file()):
                if f.name.lower() in IGNORED_FILES:
                    continue
                rel_path = f.relative_to(dataset_dir).as_posix()
                _check_pii(rel_path)
                file_sha = sha256_file(f)
                sample_id = f"{split}_{category}_{file_sha[:12]}_{len(samples):05d}"
                samples.append(
                    {
                        "sample_id": sample_id,
                        "rel_path": rel_path,
                        "split": split,
                        "category": category,
                        "sha256": file_sha,
                    }
                )
                split_counts[split] += 1
                if split == "test":
                    test_cat_counts[category] += 1

    if not samples:
        raise ValueError(f"No samples found under {dataset_dir}/{{tune,test}}/<category>/")

    manifest = {
        "contract_version": contract["contract_version"],
        "expected_git_commit": expected_git_commit.lower(),
        "model_sha256": contract["model_contract"]["sha256"],
        "embedding_ver": contract["model_contract"]["embedding_ver"],
        "samples": samples,
    }
    manifest_path = dataset_dir / "manifest.json"
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
    manifest_sha = sha256_file(manifest_path)

    gaps = {
        cat: max(0, int(req) - test_cat_counts[cat])
        for cat, req in min_counts.items()
    }

    if init_predictions_template:
        template = {
            "contract_version": contract["contract_version"],
            "manifest_sha256": manifest_sha,
            "git_commit": expected_git_commit.lower(),
            "model_sha256": contract["model_contract"]["sha256"],
            "embedding_ver": contract["model_contract"]["embedding_ver"],
            "sample_predictions": [
                {"sample_id": s["sample_id"], "score": None, "predicted_label": None}
                for s in samples
                if s["split"] == "test"
            ],
            "metrics": {k: None for k in contract["release_thresholds"].keys()},
        }
        (dataset_dir / "predictions.template.json").write_text(
            json.dumps(template, ensure_ascii=False, indent=2), encoding="utf-8"
        )

    return {
        "status": "MANIFEST_BUILT",
        "dataset_gate": "PENDING_DATASET_VALIDATION",
        "manifest_path": str(manifest_path),
        "manifest_sha256": manifest_sha,
        "expected_git_commit": expected_git_commit.lower(),
        "sample_count": len(samples),
        "split_counts": dict(split_counts),
        "test_category_counts": dict(test_cat_counts),
        "minimum_sample_gaps": gaps,
    }


def self_check() -> int:
    import importlib.util

    spec = importlib.util.spec_from_file_location("run_eval", EVAL_DIR / "run_eval.py")
    assert spec and spec.loader
    run_eval = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(run_eval)

    contract = json.loads(CONTRACT_PATH.read_text(encoding="utf-8"))
    min_counts = contract["minimum_real_dataset_samples"]
    test_sha = "c" * 40
    checks: list[str] = []

    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp).resolve()
        fake_repo = root / "repo"
        fake_repo.mkdir()

        # 1. Rejects dataset directory inside Git repo
        try:
            build_manifest(fake_repo / "ds", test_sha, repo_root=fake_repo)
            raise AssertionError("Should reject inside-repo dataset_dir")
        except ValueError:
            checks.append("rejects_inside_repo_dataset_dir")

        # 2. Rejects PII filename when building manifest directly
        pii_dir = root / "pii_ds"
        (pii_dir / "tune" / "image_pairs_exact_and_burst").mkdir(parents=True)
        (pii_dir / "tune" / "image_pairs_exact_and_burst" / "my_passport.jpg").write_bytes(b"abc")
        try:
            build_manifest(pii_dir, test_sha, repo_root=fake_repo)
            raise AssertionError("Should reject PII filename")
        except ValueError:
            checks.append("rejects_pii_filename")

        # 3. End-to-end anonymize_copy -> build_manifest -> fill predictions -> run_eval.py PASS
        raw_dir = root / "raw_external"
        clean_dir = root / "clean_external"
        tune_cat = raw_dir / "tune" / "image_pairs_exact_and_burst"
        tune_cat.mkdir(parents=True)
        (tune_cat / "身份证原件_sensitive.jpg").write_bytes(b"tune_bytes_0")
        for cat, cnt in min_counts.items():
            d = raw_dir / "test" / cat
            d.mkdir(parents=True)
            for i in range(int(cnt)):
                (d / f"raw_{i}.jpg").write_bytes(f"{cat}_{i}".encode("utf-8"))

        copied = anonymize_copy(raw_dir, clean_dir)
        assert copied == 1 + sum(int(v) for v in min_counts.values())
        summary = build_manifest(
            clean_dir,
            expected_git_commit=test_sha,
            init_predictions_template=True,
            repo_root=fake_repo,
        )
        assert all(v == 0 for v in summary["minimum_sample_gaps"].values()), summary["minimum_sample_gaps"]
        checks.append("anonymize_copy_and_manifest_ok")

        # Ensure no original PII filename leaked into clean_dir or manifest
        manifest_text = (clean_dir / "manifest.json").read_text(encoding="utf-8")
        assert "身份证" not in manifest_text
        checks.append("no_pii_leak_in_anonymized_manifest")

        # Fill synthetic predictions from generated template and verify run_eval accepts it
        tpl = json.loads((clean_dir / "predictions.template.json").read_text(encoding="utf-8"))
        for sp in tpl["sample_predictions"]:
            sp["score"] = 0.95
            sp["predicted_label"] = 1
        tpl["metrics"] = {
            "burst_grouping_precision_min": 0.95,
            "video_dup_confirmed_fpr_max": 0.005,
            "screenshot_shield_sensitive_recall_min": 0.98,
            "screenshot_unknown_rate_max": 0.10,
            "embedding_top5_recall_min": 0.90,
            "false_delete_auto_suggestion_rate_max": 0.005,
        }
        (clean_dir / "predictions.json").write_text(json.dumps(tpl), encoding="utf-8")
        rc = run_eval.evaluate_dataset(
            clean_dir,
            expected_manifest_sha256=summary["manifest_sha256"],
            expected_git_commit=test_sha,
            quiet=True,
        )
        assert rc == 0, f"round-trip run_eval failed with rc={rc}"
        checks.append("roundtrip_with_run_eval_passes")

    print(
        json.dumps(
            {
                "status": "BUILD_MANIFEST_SELF_CHECK_OK",
                "dataset_gate": "PENDING_DATASET_VALIDATION",
                "checks": checks,
            },
            ensure_ascii=False,
            indent=2,
        )
    )
    return 0


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--self-check", action="store_true")
    parser.add_argument("--anonymize-from", type=Path, default=None)
    parser.add_argument("--dataset-dir", type=Path, default=None)
    parser.add_argument("--expected-git-commit", type=str, default=None)
    parser.add_argument("--init-predictions-template", action="store_true")
    args = parser.parse_args()

    if args.self_check:
        return self_check()
    if args.dataset_dir is None:
        parser.print_help()
        return 1
    expected_commit = args.expected_git_commit or detect_git_head()
    if not expected_commit:
        print("ERROR: --expected-git-commit is required when git HEAD cannot be detected", file=sys.stderr)
        return 1
    try:
        if args.anonymize_from is not None:
            anonymize_copy(args.anonymize_from, args.dataset_dir)
        summary = build_manifest(
            dataset_dir=args.dataset_dir,
            expected_git_commit=expected_commit,
            init_predictions_template=args.init_predictions_template,
        )
    except ValueError as e:
        print(f"ERROR: {e}", file=sys.stderr)
        return 1
    print(json.dumps(summary, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
