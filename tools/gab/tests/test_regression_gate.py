#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Tests for the W2-02-E version regression gate."""

from __future__ import annotations

import json
import sys
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import regression_gate as rg  # noqa: E402


def _metric(mean, low, high, n=20):
    return {"mean": mean, "ci95_low": low, "ci95_high": high, "n": n}


def _report(version, metrics):
    return {
        "classification": rg.REPORT_CLASSIFICATION,
        "schema_version": 1,
        "dataset_version": version,
        "metrics": metrics,
    }


def _rules(primary, secondary=None):
    return {
        "version": 1,
        "baseline": {"require_same_dataset_version": True},
        "policy": {"primary": primary, "secondary": secondary or []},
    }


PITCH_DOWN = {"metric": "pitch.fundamental_error_cents", "direction": "down",
              "min_improvement": 0.0, "max_regression": 2.0}
SLOPE_UP = {"metric": "decay.slope_db_per_second", "direction": "up",
            "min_improvement": 0.0, "max_regression": 0.5}


def test_pass_when_primary_metrics_improve_significantly():
    baseline = _report("frozen-1", {
        "pitch.fundamental_error_cents": _metric(10.0, 9.0, 11.0),
        "decay.slope_db_per_second": _metric(5.0, 4.0, 6.0),
    })
    candidate = _report("frozen-1", {
        "pitch.fundamental_error_cents": _metric(5.0, 4.0, 6.0),
        "decay.slope_db_per_second": _metric(9.0, 8.0, 10.0),
    })
    result = rg.run_gate(baseline, candidate, _rules([PITCH_DOWN, SLOPE_UP]))
    assert result["gate_result"] == "PASS"
    assert result["exit_code"] == rg.EXIT_PASS
    assert all(m["significant"] for m in result["metrics"].values())


def test_fail_when_metric_regresses_beyond_tolerance():
    baseline = _report("frozen-1", {
        "pitch.fundamental_error_cents": _metric(10.0, 9.0, 11.0),
        "decay.slope_db_per_second": _metric(5.0, 4.0, 6.0),
    })
    candidate = _report("frozen-1", {
        "pitch.fundamental_error_cents": _metric(5.0, 4.0, 6.0),
        "decay.slope_db_per_second": _metric(1.0, 0.5, 1.5),
    })
    result = rg.run_gate(baseline, candidate, _rules([PITCH_DOWN, SLOPE_UP]))
    assert result["gate_result"] == "FAIL"
    assert result["exit_code"] == rg.EXIT_FAIL
    assert result["metrics"]["decay.slope_db_per_second"]["verdict"] == "regressed"
    assert "decay.slope_db_per_second" in result["regressed"]


def test_inconclusive_when_ci_overlaps():
    baseline = _report("frozen-1", {
        "pitch.fundamental_error_cents": _metric(10.0, 4.0, 12.0),
    })
    candidate = _report("frozen-1", {
        "pitch.fundamental_error_cents": _metric(5.0, 3.0, 7.0),
    })
    result = rg.run_gate(baseline, candidate, _rules([PITCH_DOWN]))
    assert result["metrics"]["pitch.fundamental_error_cents"]["verdict"] == "improved"
    assert result["metrics"]["pitch.fundamental_error_cents"]["significant"] is False
    assert result["gate_result"] == "INCONCLUSIVE"
    assert result["exit_code"] == rg.EXIT_INCONCLUSIVE


def test_dataset_version_mismatch_is_environment_error():
    baseline = _report("frozen-1", {"pitch.fundamental_error_cents": _metric(10, 9, 11)})
    candidate = _report("frozen-2", {"pitch.fundamental_error_cents": _metric(5, 4, 6)})
    with pytest.raises(rg.EnvironmentError_):
        rg.run_gate(baseline, candidate, _rules([PITCH_DOWN]))


def test_missing_metric_is_not_measured_and_blocks_pass():
    baseline = _report("frozen-1", {"pitch.fundamental_error_cents": _metric(10, 9, 11)})
    candidate = _report("frozen-1", {"pitch.fundamental_error_cents": _metric(5, 4, 6)})
    result = rg.run_gate(baseline, candidate, _rules([PITCH_DOWN, SLOPE_UP]))
    assert result["metrics"]["decay.slope_db_per_second"]["verdict"] == "not_measured"
    assert "decay.slope_db_per_second" in result["not_measured"]
    assert result["gate_result"] == "INCONCLUSIVE"


def test_report_has_no_single_total_score():
    baseline = _report("frozen-1", {"pitch.fundamental_error_cents": _metric(10, 9, 11)})
    candidate = _report("frozen-1", {"pitch.fundamental_error_cents": _metric(5, 4, 6)})
    result = rg.run_gate(baseline, candidate, _rules([PITCH_DOWN]))
    assert "score" not in result
    assert "total" not in result
    assert "scoring_policy" in result


def test_secondary_regression_still_fails():
    rules = _rules([PITCH_DOWN], secondary=[{
        "metric": "attack.attack_time_ms", "direction": "down",
        "min_improvement": 0.0, "max_regression": 3.0}])
    baseline = _report("frozen-1", {
        "pitch.fundamental_error_cents": _metric(10, 9, 11),
        "attack.attack_time_ms": _metric(10, 9, 11),
    })
    candidate = _report("frozen-1", {
        "pitch.fundamental_error_cents": _metric(5, 4, 6),
        "attack.attack_time_ms": _metric(20, 19, 21),
    })
    result = rg.run_gate(baseline, candidate, rules)
    assert result["gate_result"] == "FAIL"
    assert result["metrics"]["attack.attack_time_ms"]["verdict"] == "regressed"


def test_cli_exit_codes_and_output(tmp_path):
    rules_path = tmp_path / "rules.yaml"
    rules_path.write_text(
        "version: 1\n"
        "baseline: {require_same_dataset_version: true}\n"
        "policy:\n"
        "  primary:\n"
        "    - {metric: pitch.fundamental_error_cents, direction: down, "
        "min_improvement: 0.0, max_regression: 2.0}\n"
        "  secondary: []\n",
        encoding="utf-8",
    )
    base = _report("frozen-1", {"pitch.fundamental_error_cents": _metric(10, 9, 11)})
    cand = _report("frozen-1", {"pitch.fundamental_error_cents": _metric(5, 4, 6)})
    base_p = tmp_path / "base.json"
    cand_p = tmp_path / "cand.json"
    out_p = tmp_path / "gate.json"
    base_p.write_text(json.dumps(base), encoding="utf-8")
    cand_p.write_text(json.dumps(cand), encoding="utf-8")

    code = rg.main(["--baseline", str(base_p), "--candidate", str(cand_p),
                    "--rules", str(rules_path), "--out", str(out_p)])
    assert code == rg.EXIT_PASS
    payload = json.loads(out_p.read_text(encoding="utf-8"))
    assert payload["classification"] == rg.GATE_CLASSIFICATION
    assert payload["gate_result"] == "PASS"

    # dataset_version mismatch -> environment error (exit 2)
    cand_bad = _report("frozen-2", {"pitch.fundamental_error_cents": _metric(5, 4, 6)})
    cand_p.write_text(json.dumps(cand_bad), encoding="utf-8")
    assert rg.main(["--baseline", str(base_p), "--candidate", str(cand_p),
                    "--rules", str(rules_path)]) == rg.EXIT_ENV


def test_load_rules_rejects_bad_direction(tmp_path):
    p = tmp_path / "bad.yaml"
    p.write_text(
        "version: 1\npolicy:\n  primary:\n"
        "    - {metric: x, direction: sideways, min_improvement: 0, max_regression: 0}\n",
        encoding="utf-8",
    )
    with pytest.raises(rg.EnvironmentError_):
        rg.load_rules(p)
