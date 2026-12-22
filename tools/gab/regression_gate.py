#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""GAB W2-02-E version regression gate.

Consumes two `GAB_ACOUSTIC_EVALUATION_REPORT` files (produced by
tools/gab/guitar_quality.py) -- a frozen baseline and a candidate -- plus a
pre-declared rules file (tools/gab/gate_rules.yaml), and decides whether the
candidate is a statistically explainable improvement.

Normative spec:
    docs/评审记录/DaishuTuner-GAB-盲听与版本回归门禁-W2-02-E-20261210.md

Design rules (mirrors the spec):
  * Thresholds, metric roles and directions are PRE-DECLARED in the rules file.
    The gate never invents a threshold and never emits a single total score.
  * Per metric verdict: improved / acceptable / regressed / not_measured.
  * A "statistically explainable improvement" requires the candidate 95% CI to
    be entirely on the better side of the baseline 95% CI (no overlap).
  * Baseline and candidate must declare the same dataset_version.

Exit codes: 0 = PASS, 1 = FAIL, 2 = environment problem, 3 = INCONCLUSIVE.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Any, Dict, List, Optional

try:
    import yaml
except Exception:  # pragma: no cover
    yaml = None

GATE_SCHEMA_VERSION = 1
REPORT_CLASSIFICATION = "GAB_ACOUSTIC_EVALUATION_REPORT"
GATE_CLASSIFICATION = "GAB_REGRESSION_GATE_RESULT"

EXIT_PASS, EXIT_FAIL, EXIT_ENV, EXIT_INCONCLUSIVE = 0, 1, 2, 3

VERDICT_IMPROVED = "improved"
VERDICT_ACCEPTABLE = "acceptable"
VERDICT_REGRESSED = "regressed"
VERDICT_NOT_MEASURED = "not_measured"


class EnvironmentError_(Exception):
    """Raised for problems that are not gate verdicts (bad inputs, schema)."""


# ---------------------------------------------------------------------------
# Loading
# ---------------------------------------------------------------------------
def load_rules(path: str | Path) -> Dict[str, Any]:
    if yaml is None:
        raise EnvironmentError_("PyYAML is required to read the gate rules file")
    p = Path(path)
    if not p.exists():
        raise EnvironmentError_(f"rules file not found: {p}")
    data = yaml.safe_load(p.read_text(encoding="utf-8"))
    if not isinstance(data, dict):
        raise EnvironmentError_("rules file must be a mapping")
    policy = data.get("policy")
    if not isinstance(policy, dict):
        raise EnvironmentError_("rules file must contain a 'policy' mapping")
    for section in ("primary", "secondary"):
        entries = policy.get(section)
        if entries is None:
            policy[section] = []
            continue
        if not isinstance(entries, list):
            raise EnvironmentError_(f"policy.{section} must be a list")
        for entry in entries:
            if not isinstance(entry, dict) or "metric" not in entry:
                raise EnvironmentError_(f"policy.{section} entry must have a 'metric'")
            direction = str(entry.get("direction", "down")).lower()
            if direction not in ("up", "down"):
                raise EnvironmentError_(
                    f"metric '{entry['metric']}' direction must be up|down"
                )
    return data


def _iter_rules(rules: Dict[str, Any]) -> List[Dict[str, Any]]:
    policy = rules.get("policy", {})
    out: List[Dict[str, Any]] = []
    for section, role in (("primary", "primary"), ("secondary", "secondary")):
        for entry in policy.get(section, []) or []:
            if not isinstance(entry, dict) or "metric" not in entry:
                raise EnvironmentError_(f"policy.{section} entry must have a 'metric'")
            direction = str(entry.get("direction", "down")).lower()
            if direction not in ("up", "down"):
                raise EnvironmentError_(f"metric '{entry['metric']}' direction must be up|down")
            out.append({
                "metric": str(entry["metric"]),
                "direction": direction,
                "min_improvement": float(entry.get("min_improvement", 0.0)),
                "max_regression": float(entry.get("max_regression", 0.0)),
                "role": role,
            })
    if not out:
        raise EnvironmentError_("rules file declares no metrics")
    return out


def load_report(path: str | Path) -> Dict[str, Any]:
    p = Path(path)
    if not p.exists():
        raise EnvironmentError_(f"report not found: {p}")
    try:
        data = json.loads(p.read_text(encoding="utf-8"))
    except Exception as exc:  # noqa: BLE001
        raise EnvironmentError_(f"cannot parse report {p}: {exc}") from exc
    if not isinstance(data, dict):
        raise EnvironmentError_(f"report {p} must be a JSON object")
    if data.get("classification") != REPORT_CLASSIFICATION:
        raise EnvironmentError_(
            f"report {p} is not a {REPORT_CLASSIFICATION} "
            f"(got {data.get('classification')!r})"
        )
    if not isinstance(data.get("metrics"), dict):
        raise EnvironmentError_(f"report {p} has no 'metrics' mapping")
    return data


# ---------------------------------------------------------------------------
# Evaluation
# ---------------------------------------------------------------------------
def _metric_block(report: Dict[str, Any], metric: str) -> Optional[Dict[str, Any]]:
    block = report.get("metrics", {}).get(metric)
    if not isinstance(block, dict):
        return None
    if int(block.get("n", 0) or 0) <= 0:
        return None
    if block.get("mean") is None:
        return None
    return block


def _significant(base: Dict[str, Any], cand: Dict[str, Any], direction: str) -> bool:
    """True when candidate CI lies entirely on the better side of baseline CI."""
    try:
        b_low, b_high = float(base["ci95_low"]), float(base["ci95_high"])
        c_low, c_high = float(cand["ci95_low"]), float(cand["ci95_high"])
    except (KeyError, TypeError, ValueError):
        return False
    if direction == "up":
        return c_low > b_high
    return c_high < b_low


def evaluate_metric(rule: Dict[str, Any], baseline: Dict[str, Any],
                    candidate: Dict[str, Any]) -> Dict[str, Any]:
    metric = rule["metric"]
    base = _metric_block(baseline, metric)
    cand = _metric_block(candidate, metric)
    result: Dict[str, Any] = {
        "metric": metric,
        "role": rule["role"],
        "direction": rule["direction"],
        "min_improvement": rule["min_improvement"],
        "max_regression": rule["max_regression"],
    }
    if base is None or cand is None:
        missing = []
        if base is None:
            missing.append("baseline")
        if cand is None:
            missing.append("candidate")
        result.update({
            "verdict": VERDICT_NOT_MEASURED,
            "missing_in": missing,
            "baseline_mean": None if base is None else float(base["mean"]),
            "candidate_mean": None if cand is None else float(cand["mean"]),
        })
        return result

    b_mean, c_mean = float(base["mean"]), float(cand["mean"])
    delta = c_mean - b_mean
    improvement = delta if rule["direction"] == "up" else -delta
    if improvement >= rule["min_improvement"]:
        verdict = VERDICT_IMPROVED
    elif improvement >= -rule["max_regression"]:
        verdict = VERDICT_ACCEPTABLE
    else:
        verdict = VERDICT_REGRESSED

    result.update({
        "baseline_mean": b_mean,
        "candidate_mean": c_mean,
        "delta": delta,
        "improvement": improvement,
        "baseline_ci95": [float(base["ci95_low"]), float(base["ci95_high"])],
        "candidate_ci95": [float(cand["ci95_low"]), float(cand["ci95_high"])],
        "baseline_n": int(base.get("n", 0) or 0),
        "candidate_n": int(cand.get("n", 0) or 0),
        "significant": _significant(base, cand, rule["direction"]),
        "verdict": verdict,
    })
    return result


def decide_gate(metric_results: List[Dict[str, Any]]) -> str:
    if any(m["verdict"] == VERDICT_REGRESSED for m in metric_results):
        return "FAIL"
    primary = [m for m in metric_results if m["role"] == "primary"]
    if not primary:
        return "INCONCLUSIVE"
    if all(m["verdict"] == VERDICT_IMPROVED and m.get("significant") for m in primary):
        return "PASS"
    return "INCONCLUSIVE"


def run_gate(baseline: Dict[str, Any], candidate: Dict[str, Any],
             rules: Dict[str, Any]) -> Dict[str, Any]:
    if rules.get("baseline", {}).get("require_same_dataset_version", True):
        b_ver = baseline.get("dataset_version")
        c_ver = candidate.get("dataset_version")
        if b_ver != c_ver:
            raise EnvironmentError_(
                f"dataset_version mismatch: baseline={b_ver!r} candidate={c_ver!r}"
            )

    metric_results = [evaluate_metric(r, baseline, candidate) for r in _iter_rules(rules)]
    gate = decide_gate(metric_results)
    exit_code = {"PASS": EXIT_PASS, "FAIL": EXIT_FAIL,
                 "INCONCLUSIVE": EXIT_INCONCLUSIVE}[gate]

    return {
        "classification": GATE_CLASSIFICATION,
        "schema_version": GATE_SCHEMA_VERSION,
        "rules_version": rules.get("version"),
        "baseline_dataset_version": baseline.get("dataset_version"),
        "candidate_dataset_version": candidate.get("dataset_version"),
        "gate_result": gate,
        "exit_code": exit_code,
        "metrics": {m["metric"]: m for m in metric_results},
        "not_measured": [m["metric"] for m in metric_results
                         if m["verdict"] == VERDICT_NOT_MEASURED],
        "regressed": [m["metric"] for m in metric_results
                      if m["verdict"] == VERDICT_REGRESSED],
        "scoring_policy": (
            "No single total score. Each metric is judged against a pre-declared "
            "direction, min_improvement and max_regression; PASS requires every "
            "primary metric to improve with non-overlapping 95% CI."
        ),
        "limitations": [
            "A PASS here only means 'no regression + primary metrics significantly "
            "improved on the frozen_test set'; it does not replace the blind "
            "listening protocol (see W2-02-E section 1).",
            "Metrics with n=0 or missing keys are reported as not_measured and can "
            "never be counted as passing.",
        ],
    }


# ---------------------------------------------------------------------------
# CLI
# ---------------------------------------------------------------------------
def _write(payload: Any, output: Optional[Path]) -> None:
    rendered = json.dumps(payload, indent=2, ensure_ascii=False)
    if output:
        output.write_text(rendered + "\n", encoding="utf-8")
    print(rendered)


def main(argv: Optional[List[str]] = None) -> int:
    parser = argparse.ArgumentParser(
        description="GAB W2-02-E version regression gate (no single score by design)")
    parser.add_argument("--baseline", type=Path, required=True,
                        help="baseline GAB_ACOUSTIC_EVALUATION_REPORT (frozen)")
    parser.add_argument("--candidate", type=Path, required=True,
                        help="candidate GAB_ACOUSTIC_EVALUATION_REPORT")
    parser.add_argument("--rules", type=Path, default=Path("tools/gab/gate_rules.yaml"),
                        help="pre-declared gate rules (YAML)")
    parser.add_argument("--out", type=Path, default=None,
                        help="write the gate result JSON here")
    args = parser.parse_args(argv)

    try:
        rules = load_rules(args.rules)
        baseline = load_report(args.baseline)
        candidate = load_report(args.candidate)
        result = run_gate(baseline, candidate, rules)
    except EnvironmentError_ as exc:
        print(json.dumps({"classification": GATE_CLASSIFICATION,
                          "error": "environment", "message": str(exc)}, ensure_ascii=False),
              file=sys.stderr)
        return EXIT_ENV

    _write(result, args.out)
    return int(result["exit_code"])


if __name__ == "__main__":
    raise SystemExit(main())
