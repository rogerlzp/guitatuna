#!/usr/bin/env python3
"""SP-09 offline real-dataset evaluation harness (frozen contract, integrity, content-audit & commit provenance).

Usage:
  python3 eval/run_eval.py --self-check
  python3 eval/run_eval.py --dataset-dir /path/to/external-non-pii-dataset \
      --expected-git-commit <sha> [--expected-manifest-sha256 <hex>]
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
import tempfile
from collections import Counter
from pathlib import Path, PurePosixPath

APP_ROOT = Path(__file__).resolve().parent.parent
CONTRACT_PATH = Path(__file__).resolve().parent / "eval_contract.json"
PII_TOKENS = ("身份证", "passport", "idcard", "invoice", "发票", "密码", "password", "bank")
VALID_SPLITS = {"tune", "test"}
GIT_SHA_RE = re.compile(r"^[0-9a-fA-F]{7,40}$")
SHA256_RE = re.compile(r"^[0-9a-fA-F]{64}$")


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def _fail(msg: str, quiet: bool = False) -> int:
    if not quiet:
        print(f"ERROR: {msg}", file=sys.stderr)
    return 1


def _validate_content_deidentification(manifest: dict) -> str | None:
    cd = manifest.get("content_deidentification")
    if not isinstance(cd, dict):
        return "manifest missing required 'content_deidentification' attestation object"
    if cd.get("status") != "VERIFIED_NO_PII":
        return f"manifest content_deidentification is not verified (status={cd.get('status')!r})"
    for flag in ("exif_gps_stripped", "media_metadata_stripped", "visual_and_audio_pii_reviewed"):
        if cd.get(flag) is not True:
            return f"manifest content_deidentification.{flag} must be strictly true"
    for field in ("reviewer", "audit_date", "method"):
        if not str(cd.get(field, "")).strip():
            return f"manifest content_deidentification.{field} must be non-empty"
    return None


def _validate_safe_sample_file(
    dataset_dir: Path,
    dataset_root: Path,
    rel_path_raw: str,
    expected_sha: str,
    seen_rel_paths: set[str],
    sample_id: str,
) -> str | None:
    if not rel_path_raw:
        return f"sample_id={sample_id} missing rel_path"
    if "\\" in rel_path_raw or rel_path_raw.startswith("/"):
        return f"sample_id={sample_id} has unsafe rel_path: {rel_path_raw}"
    pure = PurePosixPath(rel_path_raw)
    if pure.is_absolute() or any(part in ("..", "") for part in pure.parts):
        return f"sample_id={sample_id} rel_path escapes dataset root: {rel_path_raw}"
    norm_rel = pure.as_posix()
    if norm_rel in seen_rel_paths:
        return f"duplicate rel_path mapping in manifest: {norm_rel}"
    seen_rel_paths.add(norm_rel)

    if not SHA256_RE.match(expected_sha):
        return f"sample_id={sample_id} missing or invalid sha256 digest: {expected_sha!r}"

    # Check every path prefix for symlinks to block symlink escapes cleanly
    cur = dataset_dir
    for part in pure.parts:
        cur = cur / part
        if cur.is_symlink():
            return f"sample_id={sample_id} path component is a symlink (disallowed): {norm_rel}"

    sample_path = dataset_dir / Path(*pure.parts)
    try:
        resolved = sample_path.resolve(strict=False)
    except OSError as exc:
        return f"sample_id={sample_id} failed to resolve path {norm_rel}: {exc}"
    if dataset_root not in resolved.parents:
        return f"sample_id={sample_id} resolved path escapes dataset root: {norm_rel}"
    if not sample_path.is_file():
        return f"sample_id={sample_id} missing sample file: {norm_rel}"

    actual_sha = sha256_file(sample_path)
    if actual_sha.lower() != expected_sha.lower():
        return (
            f"sample_id={sample_id} file SHA-256 mismatch for {norm_rel}: "
            f"expected={expected_sha} actual={actual_sha}"
        )
    return None


def evaluate_dataset(
    dataset_dir: Path,
    expected_manifest_sha256: str | None = None,
    expected_git_commit: str | None = None,
    quiet: bool = False,
) -> int:
    manifest_path = dataset_dir / "manifest.json"
    if not manifest_path.is_file():
        if not quiet:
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
    actual_manifest_sha = sha256_file(manifest_path)
    if expected_manifest_sha256 and actual_manifest_sha.lower() != expected_manifest_sha256.lower():
        return _fail(
            f"manifest SHA-256 mismatch: expected={expected_manifest_sha256} actual={actual_manifest_sha}",
            quiet=quiet,
        )

    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))

    # R-07: require auditable content de-identification attestation
    cd_err = _validate_content_deidentification(manifest)
    if cd_err:
        return _fail(cd_err, quiet=quiet)

    # Strict R-06 git_commit provenance binding
    cli_commit = expected_git_commit.strip() if expected_git_commit else None
    manifest_commit = str(manifest.get("expected_git_commit", "")).strip() or None
    if cli_commit and not GIT_SHA_RE.match(cli_commit):
        return _fail(f"invalid --expected-git-commit format: {cli_commit}", quiet=quiet)
    if manifest_commit and not GIT_SHA_RE.match(manifest_commit):
        return _fail(f"invalid manifest expected_git_commit format: {manifest_commit}", quiet=quiet)
    if cli_commit and manifest_commit and cli_commit.lower() != manifest_commit.lower():
        return _fail(
            f"expected_git_commit conflict between CLI ({cli_commit}) and manifest ({manifest_commit})",
            quiet=quiet,
        )
    effective_expected_commit = cli_commit or manifest_commit
    if not effective_expected_commit:
        return _fail(
            "expected_git_commit must be provided via --expected-git-commit or manifest.json",
            quiet=quiet,
        )

    samples = manifest.get("samples", [])
    if not isinstance(samples, list) or not samples:
        return _fail("dataset manifest contains no samples", quiet=quiet)

    dataset_root = dataset_dir.resolve()
    seen_ids: set[str] = set()
    seen_rel_paths: set[str] = set()
    split_counts: Counter[str] = Counter()
    test_sample_ids: set[str] = set()
    test_category_counts: Counter[str] = Counter()

    for idx, s in enumerate(samples):
        if not isinstance(s, dict):
            return _fail(f"sample at index {idx} is not an object", quiet=quiet)
        sample_id = str(s.get("sample_id", "")).strip()
        if not sample_id:
            return _fail(f"sample at index {idx} missing non-empty sample_id", quiet=quiet)
        if sample_id in seen_ids:
            return _fail(f"duplicate sample_id in manifest: {sample_id}", quiet=quiet)
        seen_ids.add(sample_id)

        rel_path_raw = str(s.get("rel_path", "")).strip()
        if any(tok in rel_path_raw.lower() for tok in PII_TOKENS):
            return _fail(f"potential PII filename detected in dataset manifest: {rel_path_raw}", quiet=quiet)

        # R-08: validate existence, path safety, no symlink escape, unique rel_path, and SHA-256
        expected_sample_sha = str(s.get("sha256", "")).strip()
        file_err = _validate_safe_sample_file(
            dataset_dir=dataset_dir,
            dataset_root=dataset_root,
            rel_path_raw=rel_path_raw,
            expected_sha=expected_sample_sha,
            seen_rel_paths=seen_rel_paths,
            sample_id=sample_id,
        )
        if file_err:
            return _fail(file_err, quiet=quiet)

        split = str(s.get("split", "")).strip()
        if split not in VALID_SPLITS:
            return _fail(f"invalid split '{split}' for sample_id={sample_id}; expected tune/test", quiet=quiet)
        category = str(s.get("category", "")).strip()
        if not category:
            return _fail(f"missing category for sample_id={sample_id}", quiet=quiet)

        split_counts[split] += 1
        if split == "test":
            test_sample_ids.add(sample_id)
            test_category_counts[category] += 1

    for req_split in ("tune", "test"):
        if split_counts[req_split] <= 0:
            return _fail(f"manifest must contain non-empty '{req_split}' split", quiet=quiet)

    min_counts = contract["minimum_real_dataset_samples"]
    for cat, req_min in min_counts.items():
        actual_cat = test_category_counts[cat]
        if actual_cat < int(req_min):
            return _fail(
                f"insufficient test split samples for category '{cat}': got {actual_cat}, require >= {req_min}",
                quiet=quiet,
            )

    preds_path = dataset_dir / "predictions.json"
    if not preds_path.is_file():
        if not quiet:
            print(
                json.dumps(
                    {
                        "status": "PENDING_DATASET_VALIDATION",
                        "reason": "predictions.json missing; run device evaluation exporter first.",
                        "manifest_sha256": actual_manifest_sha,
                        "expected_git_commit": effective_expected_commit.lower(),
                        "sample_count": len(samples),
                        "verified_sample_files": len(samples),
                    },
                    ensure_ascii=False,
                    indent=2,
                )
            )
        return 2

    preds = json.loads(preds_path.read_text(encoding="utf-8"))
    mc = contract["model_contract"]

    pred_manifest_sha = str(preds.get("manifest_sha256", "")).strip().lower()
    if pred_manifest_sha != actual_manifest_sha.lower():
        return _fail(
            f"predictions manifest_sha256 mismatch: expected={actual_manifest_sha} got={pred_manifest_sha}",
            quiet=quiet,
        )

    git_commit = str(preds.get("git_commit", "")).strip()
    if not GIT_SHA_RE.match(git_commit):
        return _fail(f"predictions.json invalid git_commit format: '{git_commit}'", quiet=quiet)
    if git_commit.lower() != effective_expected_commit.lower():
        return _fail(
            f"predictions git_commit mismatch: expected={effective_expected_commit} got={git_commit}",
            quiet=quiet,
        )

    pred_model_sha = str(preds.get("model_sha256", "")).strip().lower()
    if pred_model_sha != mc["sha256"].lower():
        return _fail(
            f"predictions model_sha256 mismatch: expected={mc['sha256']} got={pred_model_sha}",
            quiet=quiet,
        )

    pred_emb_ver = preds.get("embedding_ver")
    if pred_emb_ver != mc["embedding_ver"]:
        return _fail(
            f"predictions embedding_ver mismatch: expected={mc['embedding_ver']} got={pred_emb_ver}",
            quiet=quiet,
        )

    pred_contract_ver = str(preds.get("contract_version", "")).strip()
    if pred_contract_ver != contract["contract_version"]:
        return _fail(
            f"predictions contract_version mismatch: expected={contract['contract_version']} got={pred_contract_ver}",
            quiet=quiet,
        )

    sample_preds = preds.get("sample_predictions")
    if not isinstance(sample_preds, list):
        return _fail("predictions.json missing list field 'sample_predictions'", quiet=quiet)

    pred_ids: set[str] = set()
    for idx, sp in enumerate(sample_preds):
        if not isinstance(sp, dict):
            return _fail(f"sample_predictions[{idx}] is not an object", quiet=quiet)
        sid = str(sp.get("sample_id", "")).strip()
        if not sid:
            return _fail(f"sample_predictions[{idx}] missing non-empty sample_id", quiet=quiet)
        if sid in pred_ids:
            return _fail(f"duplicate sample_id in sample_predictions: {sid}", quiet=quiet)
        pred_ids.add(sid)

    missing_pred_ids = test_sample_ids - pred_ids
    extra_pred_ids = pred_ids - test_sample_ids
    if missing_pred_ids:
        return _fail(f"sample_predictions missing {len(missing_pred_ids)} test sample_ids", quiet=quiet)
    if extra_pred_ids:
        return _fail(f"sample_predictions contains {len(extra_pred_ids)} unknown/non-test sample_ids", quiet=quiet)

    thresholds = contract["release_thresholds"]
    report = {
        "status": "EVALUATED",
        "contract_version": contract["contract_version"],
        "manifest_sha256": actual_manifest_sha,
        "content_deidentification_status": "VERIFIED_NO_PII",
        "expected_git_commit": effective_expected_commit.lower(),
        "git_commit": git_commit.lower(),
        "git_commit_verified": True,
        "model_sha256": pred_model_sha,
        "embedding_ver": pred_emb_ver,
        "sample_count": len(samples),
        "verified_sample_files": len(samples),
        "split_counts": dict(split_counts),
        "test_category_counts": dict(test_category_counts),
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
    if not quiet:
        print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0 if all_pass else 1


def _run_negative_self_tests(contract: dict) -> list[str]:
    mc = contract["model_contract"]
    min_counts = contract["minimum_real_dataset_samples"]
    valid_sha = "a" * 40
    valid_content_audit = {
        "status": "VERIFIED_NO_PII",
        "exif_gps_stripped": True,
        "media_metadata_stripped": True,
        "visual_and_audio_pii_reviewed": True,
        "reviewer": "self-check-reviewer",
        "audit_date": "2026-12-22",
        "method": "synthetic-fixture-no-real-media",
    }

    def build_valid_samples():
        samples = [
            {
                "sample_id": "tune_0",
                "rel_path": "tune/img_0.jpg",
                "split": "tune",
                "category": "image_pairs_exact_and_burst",
            }
        ]
        for cat, cnt in min_counts.items():
            for i in range(int(cnt)):
                samples.append(
                    {
                        "sample_id": f"{cat}_{i}",
                        "rel_path": f"test/{cat}_{i}.jpg",
                        "split": "test",
                        "category": cat,
                    }
                )
        return samples

    def write_pack(
        d: Path,
        samples: list[dict],
        preds_override: dict | None = None,
        manifest_expected_commit: str | None = valid_sha,
        content_audit: dict | None = valid_content_audit,
        materialize_files: bool = True,
    ) -> str:
        enriched: list[dict] = []
        for s in samples:
            entry = dict(s)
            rel_raw = str(entry.get("rel_path", ""))
            if materialize_files and rel_raw and not rel_raw.startswith("/") and ".." not in rel_raw:
                fp = d / Path(*PurePosixPath(rel_raw).parts)
                fp.parent.mkdir(parents=True, exist_ok=True)
                content = f"bytes:{entry['sample_id']}:{rel_raw}".encode("utf-8")
                if not fp.exists():
                    fp.write_bytes(content)
                entry["sha256"] = sha256_file(fp)
            else:
                entry.setdefault("sha256", "1" * 64)
            enriched.append(entry)

        manifest_obj: dict = {"samples": enriched}
        if manifest_expected_commit is not None:
            manifest_obj["expected_git_commit"] = manifest_expected_commit
        if content_audit is not None:
            manifest_obj["content_deidentification"] = content_audit
        manifest_path = d / "manifest.json"
        manifest_path.write_text(json.dumps(manifest_obj), encoding="utf-8")
        m_sha = sha256_file(manifest_path)
        preds = {
            "manifest_sha256": m_sha,
            "git_commit": valid_sha,
            "model_sha256": mc["sha256"],
            "embedding_ver": mc["embedding_ver"],
            "contract_version": contract["contract_version"],
            "sample_predictions": [
                {"sample_id": s["sample_id"], "score": 0.95}
                for s in enriched
                if s["split"] == "test"
            ],
            "metrics": {
                "burst_grouping_precision_min": 0.95,
                "video_dup_confirmed_fpr_max": 0.005,
                "screenshot_shield_sensitive_recall_min": 0.98,
                "screenshot_unknown_rate_max": 0.10,
                "embedding_top5_recall_min": 0.90,
                "false_delete_auto_suggestion_rate_max": 0.005,
            },
        }
        if preds_override:
            preds.update(preds_override)
        (d / "predictions.json").write_text(json.dumps(preds), encoding="utf-8")
        return m_sha

    passed_checks: list[str] = []

    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp).resolve()

        # Baseline valid synthetic pack must pass
        d_ok = root / "ok"
        d_ok.mkdir()
        write_pack(d_ok, build_valid_samples())
        assert evaluate_dataset(d_ok, expected_git_commit=valid_sha, quiet=True) == 0, "valid fixture should pass"
        passed_checks.append("valid_fixture_passes")

        # 1. Tampered manifest_sha256
        d1 = root / "bad_sha"
        d1.mkdir()
        write_pack(d1, build_valid_samples(), {"manifest_sha256": "0" * 64})
        assert evaluate_dataset(d1, expected_git_commit=valid_sha, quiet=True) == 1
        passed_checks.append("rejects_tampered_manifest_sha256")

        # 2. Duplicate sample_id in manifest
        d2 = root / "dup_id"
        d2.mkdir()
        s_dup = build_valid_samples()
        s_dup.append(dict(s_dup[-1]))
        write_pack(d2, s_dup)
        assert evaluate_dataset(d2, expected_git_commit=valid_sha, quiet=True) == 1
        passed_checks.append("rejects_duplicate_sample_id")

        # 3. Missing sample_id in sample_predictions
        d3 = root / "missing_pred"
        d3.mkdir()
        s_ok = build_valid_samples()
        missing_preds = [
            {"sample_id": s["sample_id"], "score": 0.95}
            for s in s_ok
            if s["split"] == "test"
        ][:-1]
        write_pack(d3, s_ok, {"sample_predictions": missing_preds})
        assert evaluate_dataset(d3, expected_git_commit=valid_sha, quiet=True) == 1
        passed_checks.append("rejects_missing_prediction_id")

        # 4. PII filename
        d4 = root / "pii"
        d4.mkdir()
        s_pii = build_valid_samples()
        s_pii[0]["rel_path"] = "tune/my_passport_scan.jpg"
        write_pack(d4, s_pii)
        assert evaluate_dataset(d4, expected_git_commit=valid_sha, quiet=True) == 1
        passed_checks.append("rejects_pii_filename")

        # 5. Mismatched model_sha256
        d5 = root / "bad_model"
        d5.mkdir()
        write_pack(d5, build_valid_samples(), {"model_sha256": "f" * 64})
        assert evaluate_dataset(d5, expected_git_commit=valid_sha, quiet=True) == 1
        passed_checks.append("rejects_mismatched_model_sha256")

        # 6. Insufficient per-category test samples
        d6 = root / "small_cat"
        d6.mkdir()
        s_small = build_valid_samples()[:-1]
        write_pack(d6, s_small)
        assert evaluate_dataset(d6, expected_git_commit=valid_sha, quiet=True) == 1
        passed_checks.append("rejects_insufficient_category_samples")

        # 7. Invalid git_commit format
        d7 = root / "bad_commit_fmt"
        d7.mkdir()
        write_pack(d7, build_valid_samples(), {"git_commit": "not-a-valid-sha"})
        assert evaluate_dataset(d7, expected_git_commit=valid_sha, quiet=True) == 1
        passed_checks.append("rejects_invalid_git_commit_format")

        # 8. Mismatched git_commit
        d8 = root / "bad_commit_mismatch"
        d8.mkdir()
        write_pack(d8, build_valid_samples(), {"git_commit": "b" * 40})
        assert evaluate_dataset(d8, expected_git_commit=valid_sha, quiet=True) == 1
        passed_checks.append("rejects_mismatched_git_commit")

        # 9. Unbound git_commit (neither manifest nor CLI supplied)
        d9 = root / "unbound_commit"
        d9.mkdir()
        write_pack(d9, build_valid_samples(), manifest_expected_commit=None)
        assert evaluate_dataset(d9, expected_git_commit=None, quiet=True) == 1
        passed_checks.append("rejects_unbound_git_commit")

        # 10. R-07: Unverified content de-identification attestation
        d10 = root / "unverified_pii"
        d10.mkdir()
        bad_audit = dict(valid_content_audit, exif_gps_stripped=False)
        write_pack(d10, build_valid_samples(), content_audit=bad_audit)
        assert evaluate_dataset(d10, expected_git_commit=valid_sha, quiet=True) == 1
        passed_checks.append("rejects_unverified_content_deidentification")

        # 11. R-08: Modified sample file after manifest generation
        d11 = root / "modified_file"
        d11.mkdir()
        write_pack(d11, build_valid_samples())
        (d11 / "tune" / "img_0.jpg").write_bytes(b"TAMPERED_CONTENT")
        assert evaluate_dataset(d11, expected_git_commit=valid_sha, quiet=True) == 1
        passed_checks.append("rejects_modified_sample_file")

        # 12. R-08: Missing/deleted sample file after manifest generation
        d12 = root / "missing_file"
        d12.mkdir()
        write_pack(d12, build_valid_samples())
        (d12 / "tune" / "img_0.jpg").unlink()
        assert evaluate_dataset(d12, expected_git_commit=valid_sha, quiet=True) == 1
        passed_checks.append("rejects_missing_sample_file")

        # 13. R-08: Symlink escape pointing outside dataset_dir
        outside_file = root / "outside_secret.jpg"
        outside_file.write_bytes(b"bytes:tune_0:tune/img_0.jpg")
        d13 = root / "symlink_escape"
        d13.mkdir()
        write_pack(d13, build_valid_samples())
        target_fp = d13 / "tune" / "img_0.jpg"
        target_fp.unlink()
        target_fp.symlink_to(outside_file)
        assert evaluate_dataset(d13, expected_git_commit=valid_sha, quiet=True) == 1
        passed_checks.append("rejects_symlink_escape_sample_file")

        # 14. R-08: Path traversal rel_path ("../outside.jpg")
        d14 = root / "path_traversal"
        d14.mkdir()
        s_trav = build_valid_samples()
        s_trav[0]["rel_path"] = "../outside_secret.jpg"
        write_pack(d14, s_trav, materialize_files=False)
        assert evaluate_dataset(d14, expected_git_commit=valid_sha, quiet=True) == 1
        passed_checks.append("rejects_path_traversal_rel_path")

        # 15. R-08: Duplicate rel_path mapping across distinct sample_ids
        d15 = root / "dup_rel_path"
        d15.mkdir()
        s_drel = build_valid_samples()
        s_drel.append(
            {
                "sample_id": "tune_dup_path",
                "rel_path": s_drel[0]["rel_path"],
                "split": "tune",
                "category": "image_pairs_exact_and_burst",
            }
        )
        write_pack(d15, s_drel)
        assert evaluate_dataset(d15, expected_git_commit=valid_sha, quiet=True) == 1
        passed_checks.append("rejects_duplicate_rel_path")

    return passed_checks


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
        return _fail(f"model asset missing at {asset}")
    actual_sha = sha256_file(asset)
    if actual_sha != mc["sha256"]:
        return _fail(f"model sha mismatch expected={mc['sha256']} actual={actual_sha}")

    th = contract["release_thresholds"]
    assert 0.0 < th["burst_grouping_precision_min"] <= 1.0
    assert 0.0 <= th["video_dup_confirmed_fpr_max"] < 0.1
    assert 0.8 <= th["screenshot_shield_sensitive_recall_min"] <= 1.0
    assert 0.0 < th["embedding_top5_recall_min"] <= 1.0

    neg_tests = _run_negative_self_tests(contract)

    print(
        json.dumps(
            {
                "status": "SELF_CHECK_OK",
                "dataset_gate": "PENDING_DATASET_VALIDATION",
                "model_sha256": actual_sha,
                "embedding_ver": mc["embedding_ver"],
                "thresholds": th,
                "integrity_self_tests": neg_tests,
            },
            ensure_ascii=False,
            indent=2,
        )
    )
    return 0


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--self-check", action="store_true")
    parser.add_argument("--dataset-dir", type=Path)
    parser.add_argument("--expected-manifest-sha256", type=str, default=None)
    parser.add_argument("--expected-git-commit", type=str, default=None)
    args = parser.parse_args()
    if args.self_check:
        return self_check()
    if args.dataset_dir is not None:
        return evaluate_dataset(
            args.dataset_dir,
            expected_manifest_sha256=args.expected_manifest_sha256,
            expected_git_commit=args.expected_git_commit,
        )
    parser.print_help()
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
