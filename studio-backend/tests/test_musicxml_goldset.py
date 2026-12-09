from __future__ import annotations

import sys
from pathlib import Path

ROOT_DIR = Path(__file__).resolve().parent.parent.parent
TOOLS_DIR = ROOT_DIR / "tools"
if str(TOOLS_DIR) not in sys.path:
    sys.path.insert(0, str(TOOLS_DIR))

import eval_musicxml_goldset  # noqa: E402


def test_musicxml_v3_goldset_exact_timeline_and_zero_fabricated_chords():
    summary = eval_musicxml_goldset.evaluate_goldset(ROOT_DIR / "data" / "goldsets" / "musicxml")
    assert summary["total_files"] >= 16
    assert summary["aggregate_note_onset_recall"] == 1.0
    assert summary["aggregate_note_onset_precision"] == 1.0
    assert summary["chord_recall"] == 1.0
    assert summary["fabricated_chords"] == 0
    assert summary["rejected_missing_meter"] == 1
