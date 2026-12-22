#!/usr/bin/env python3
"""SP-09 dataset manifest builder (strictly external to Git repo).

IMPORTANT PRIVACY BOUNDARY (R-07):
  `--sanitize-filenames-from` / `sanitize_filename_copy()` ONLY renames files to numbered
  identifiers and copies raw bytes without filesystem metadata (`shutil.copyfile`).
  It does NOT redact EXIF/GPS/video metadata, faces, IDs, screen text, names, phone numbers,
  or audio. Real datasets MUST pass an independent, auditable content de-identification review
  supplied via `--content-audit-file` before `eval/run_eval.py` will accept them.

Usage:
  python3 eval/build_manifest.py --self-check
  python3 eval/build_manifest.py --dataset-dir /ext/pack --expected-git-commit <sha> \
      [--content-audit-file /ext/content_audit.json] [--init-predictions-template]
  python3 eval/build_manifest.py --sanitize-filenames-from /ext/raw --dataset-dir /ext/staged-pack \
      --expected-git-commit <sha> [--content-audit-file /ext/content_audit.json] \
      [--init-predictions-template]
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

DEFAULT_CONTENT_DEIDENTIFICATION = {
    "status": "PENDING_MANUAL_CONTENT_AUDIT",
    "exif_gps_stripped": False,
    "media_metadata_stripped": False,
    "visual_and_audio_pii_reviewed": False,
    "reviewer": "",
    "audit_date": "",
    "method": "",
    "note": (
        "Filename sanitization does NOT redact media content or metadata; "
        "complete an independent auditable content de-identification review before evaluation."
    ),
}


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


def load_verified_content_audit(audit_path: Path, repo_root: Path = REPO_ROOT) -> dict:
    if is_inside_repo(audit_path, repo_root=repo_root):
        raise ValueError(f"Privacy redline: content-audit-file must be outside Git repo ({repo_root}): {audit_path}")
    if not audit_path.is_file():
        raise ValueError(f"content-audit-file does not exist: {audit_path}")
    data = json.loads(audit_path.read_text(encoding="utf-8"))
    if not isinstance(data, dict):
        raise ValueError("content-audit-file must contain a JSON object")
    if data.get("status") != "VERIFIED_NO_PII":
        raise ValueError("content-audit-file status must be 'VERIFIED_NO_PII'")
    for flag in ("exif_gps_stripped", "media_metadata_stripped", "visual_and_audio_pii_reviewed"):
        if data.get(flag) is not True:
            raise ValueError(f"content-audit-file field '{flag}' must be strictly true")
    for field in ("reviewer", "audit_date", "method"):
        val = str(data.get(field, "")).strip()
        if not val:
            raise ValueError(f"content-audit-file field '{field}' must be non-empty")
    return {
        "status": "VERIFIED_NO_PII",
        "exif_gps_stripped": True,
        "media_metadata_stripped": True,
        "visual_and_audio_pii_reviewed": True,
        "reviewer": str(data["reviewer"]).strip(),
        "audit_date": str(data["audit_date"]).strip(),
        "method": str(data["method"]).strip(),
    }


def sanitize_filename_copy(raw_dir: Path, dst_dir: Path, repo_root: Path = REPO_ROOT) -> int:
    """Rename files to numbered identifiers and copy raw bytes ONLY (no filesystem timestamps).

    WARNING: This does NOT redact EXIF/GPS/video metadata, faces, IDs, text, or audio inside files.
    """
    if is_inside_repo(dst_dir, repo_root=repo_root):
        raise ValueError(f"Privacy redline: dataset-dir must be outside Git repo ({repo_root}): {dst_dir}")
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
                shutil.copyfile(src_file, dst_file)
                copied += 1
    return copied


def build_manifest(
    dataset_dir: Path,
    expected_git_commit: str,
    init_predictions_template: bool = False,
    content_audit_file: Path | None = None,
    repo_root: Path = REPO_ROOT,
) -> dict:
    if is_inside_repo(dataset_dir, repo_root=repo_root):
        raise ValueError(f"Privacy redline: dataset-dir must be outside Git repo ({repo_root}): {dataset_dir}")
    if not GIT_SHA_RE.match(expected_git_commit):
        raise ValueError(f"Invalid expected_git_commit SHA format: {expected_git_commit}")
    if not dataset_dir.is_dir():
        raise ValueError(f"dataset-dir does not exist: {dataset_dir}")

    if content_audit_file is not None:
        content_deid = load_verified_content_audit(content_audit_file, repo_root=repo_root)
    else:
        content_deid = dict(DEFAULT_CONTENT_DEIDENTIFICATION)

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
        "content_deidentification": content_deid,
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
        "content_deidentification_status": content_deid["status"],
        "content_redaction_warning": (
            "Filename sanitization alone does NOT remove EXIF/GPS, metadata, faces, IDs, text, or audio."
            if content_deid["status"] != "VERIFIED_NO_PII"
            else ""
        ),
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

        # 3. sanitize_filename_copy defaults to PENDING_MANUAL_CONTENT_AUDIT (never auto-claims no PII)
        raw_dir = root / "raw_external"
        staged_dir = root / "staged_external"
        tune_cat = raw_dir / "tune" / "image_pairs_exact_and_burst"
        tune_cat.mkdir(parents=True)
        (tune_cat / "身份证原件_sensitive.jpg").write_bytes(b"tune_bytes_0")
        for cat, cnt in min_counts.items():
            d = raw_dir / "test" / cat
            d.mkdir(parents=True)
            for i in range(int(cnt)):
                (d / f"raw_{i}.jpg").write_bytes(f"{cat}_{i}".encode("utf-8"))

        copied = sanitize_filename_copy(raw_dir, staged_dir, repo_root=fake_repo)
        assert copied == 1 + sum(int(v) for v in min_counts.values())
        pending_summary = build_manifest(
            staged_dir,
            expected_git_commit=test_sha,
            init_predictions_template=True,
            repo_root=fake_repo,
        )
        assert pending_summary["content_deidentification_status"] == "PENDING_MANUAL_CONTENT_AUDIT"
        assert all(v == 0 for v in pending_summary["minimum_sample_gaps"].values())
        manifest_obj = json.loads((staged_dir / "manifest.json").read_text(encoding="utf-8"))
        assert manifest_obj["content_deidentification"]["status"] == "PENDING_MANUAL_CONTENT_AUDIT"
        assert "身份证" not in json.dumps(manifest_obj, ensure_ascii=False)
        checks.append("sanitize_filename_copy_defaults_to_pending_content_audit")

        # 4. run_eval MUST reject manifest lacking verified content audit attestation
        tpl = json.loads((staged_dir / "predictions.template.json").read_text(encoding="utf-8"))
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
        (staged_dir / "predictions.json").write_text(json.dumps(tpl), encoding="utf-8")
        rc_unverified = run_eval.evaluate_dataset(
            staged_dir,
            expected_manifest_sha256=pending_summary["manifest_sha256"],
            expected_git_commit=test_sha,
            quiet=True,
        )
        assert rc_unverified == 1, f"run_eval must reject unverified content audit, got rc={rc_unverified}"
        checks.append("run_eval_rejects_unverified_content_audit")

        # 5. Verified external content audit attestation enables round-trip PASS with per-sample SHA checks
        audit_file = root / "content_audit.json"
        audit_file.write_text(
            json.dumps(
                {
                    "status": "VERIFIED_NO_PII",
                    "exif_gps_stripped": True,
                    "media_metadata_stripped": True,
                    "visual_and_audio_pii_reviewed": True,
                    "reviewer": "self-check-reviewer",
                    "audit_date": "2026-12-22",
                    "method": "synthetic-fixture-no-real-media",
                }
            ),
            encoding="utf-8",
        )
        verified_summary = build_manifest(
            staged_dir,
            expected_git_commit=test_sha,
            init_predictions_template=True,
            content_audit_file=audit_file,
            repo_root=fake_repo,
        )
        assert verified_summary["content_deidentification_status"] == "VERIFIED_NO_PII"
        tpl2 = json.loads((staged_dir / "predictions.template.json").read_text(encoding="utf-8"))
        for sp in tpl2["sample_predictions"]:
            sp["score"] = 0.95
            sp["predicted_label"] = 1
        tpl2["metrics"] = dict(tpl["metrics"])
        (staged_dir / "predictions.json").write_text(json.dumps(tpl2), encoding="utf-8")
        rc_ok = run_eval.evaluate_dataset(
            staged_dir,
            expected_manifest_sha256=verified_summary["manifest_sha256"],
            expected_git_commit=test_sha,
            quiet=True,
        )
        assert rc_ok == 0, f"round-trip run_eval with verified audit failed with rc={rc_ok}"
        checks.append("verified_content_audit_roundtrip_with_run_eval_passes")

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
    parser = argparse.ArgumentParser(
        description=(
            "Build SP-09 manifest.json for an external dataset. "
            "NOTE: --sanitize-filenames-from only renames filenames and does NOT redact media content or metadata."
        )
    )
    parser.add_argument("--self-check", action="store_true")
    parser.add_argument(
        "--sanitize-filenames-from",
        type=Path,
        default=None,
        help="Copy raw external files into --dataset-dir with numbered filenames ONLY (does NOT redact media content).",
    )
    parser.add_argument("--dataset-dir", type=Path, default=None)
    parser.add_argument("--expected-git-commit", type=str, default=None)
    parser.add_argument(
        "--content-audit-file",
        type=Path,
        default=None,
        help="External JSON attestation proving independent EXIF/metadata removal and visual/audio PII review.",
    )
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
        if args.sanitize_filenames_from is not None:
            sanitize_filename_copy(args.sanitize_filenames_from, args.dataset_dir)
        summary = build_manifest(
            dataset_dir=args.dataset_dir,
            expected_git_commit=expected_commit,
            init_predictions_template=args.init_predictions_template,
            content_audit_file=args.content_audit_file,
        )
    except ValueError as e:
        print(f"ERROR: {e}", file=sys.stderr)
        return 1
    print(json.dumps(summary, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
