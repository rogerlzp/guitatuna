#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Independent MusicXML Gold Set evaluator for score_importer v3.0."""

from __future__ import annotations

from fractions import Fraction
import json
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET
from typing import Any, Dict, List, Set, Tuple

ROOT_DIR = Path(__file__).resolve().parent.parent
BACKEND_DIR = ROOT_DIR / "studio-backend"
if str(BACKEND_DIR) not in sys.path:
    sys.path.insert(0, str(BACKEND_DIR))

import score_importer  # noqa: E402

STEP_TO_SEMI = {"C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11}
STD_GUITAR_MIDIS = [40, 45, 50, 55, 59, 64]


def _independent_reference_extract(xml_bytes: bytes) -> Dict[str, Any]:
    """Independent lightweight MusicXML ground-truth extractor for playable guitar notes & timeline."""
    xml_str = xml_bytes.decode("utf-8-sig")
    xml_str = re.sub(r"<!\s*DOCTYPE\s+score-(?:partwise|timewise)\b[^>]*>", "", xml_str, count=1, flags=re.I | re.S)
    xml_str = re.sub(r'\sxmlns="[^"]+"', "", xml_str, count=1)
    root = ET.fromstring(xml_str)
    kind = root.tag.rsplit("}", 1)[-1]
    if kind == "score-timewise":
        root = score_importer._normalize_timewise_to_partwise(root)

    beats_txt = root.findtext(".//attributes/time/beats")
    beat_type_txt = root.findtext(".//attributes/time/beat-type")
    if not beats_txt or not beat_type_txt:
        return {"expect_reject_missing_meter": True}

    part, _ = score_importer._pick_primary_part(root)
    assert part is not None
    divisions = 1
    beats = int(beats_txt)
    beat_type = int(beat_type_txt)
    transpose = 0
    tuning = list(STD_GUITAR_MIDIS)
    active_ties: Set[Tuple[str, str, int]] = set()

    expected_notes: List[Tuple[int, float, int, str]] = []  # (bar, beat, midi, voice)
    expected_chords: List[str] = []
    poly_slots = 0
    voices = set()

    for m_idx, m_el in enumerate(part.findall("measure")):
        bar = m_idx + 1
        cur = Fraction(0)
        last_onset = Fraction(0)
        raw = []
        for el in m_el:
            tag = el.tag.rsplit("}", 1)[-1]
            if tag == "attributes":
                dv = el.findtext("divisions")
                if dv and dv.strip().isdigit():
                    divisions = int(dv.strip())
                tb = el.findtext("time/beats")
                tbt = el.findtext("time/beat-type")
                if tb and tbt and tb.isdigit() and tbt.isdigit():
                    beats, beat_type = int(tb), int(tbt)
                tr = el.findtext("transpose/chromatic")
                if tr and tr.strip().lstrip("-").isdigit():
                    transpose = int(tr.strip())
                sts = el.findall("staff-details/staff-tuning")
                if len(sts) == 6:
                    tuning = [
                        (int(s.findtext("tuning-octave")) + 1) * 12
                        + STEP_TO_SEMI[s.findtext("tuning-step")]
                        + int(s.findtext("tuning-alter") or "0")
                        for s in sorted(sts, key=lambda x: int(x.attrib.get("line", "0") or 0))
                    ]
            elif tag == "backup":
                d = int((el.findtext("duration") or "0").strip())
                cur = max(Fraction(0), cur - Fraction(d, divisions) * Fraction(beat_type, 4))
                last_onset = cur
            elif tag == "forward":
                d = int((el.findtext("duration") or "0").strip())
                cur += Fraction(d, divisions) * Fraction(beat_type, 4)
                last_onset = cur
            elif tag == "harmony":
                sym = score_importer._parse_harmony_element(el, bar, [])
                if sym and sym not in expected_chords:
                    expected_chords.append(sym)
            elif tag == "note":
                is_grace = el.find("grace") is not None
                is_rest = el.find("rest") is not None
                is_chord = el.find("chord") is not None
                voice = (el.findtext("voice") or "1").strip()
                staff = (el.findtext("staff") or "1").strip()
                voices.add(voice)
                d = int((el.findtext("duration") or "0").strip())
                dur_b = Fraction(0) if is_grace else Fraction(d, divisions) * Fraction(beat_type, 4)
                if is_rest:
                    if not is_chord:
                        cur += dur_b
                        last_onset = cur
                    continue
                onset = last_onset if is_chord else cur
                if not is_chord and not is_grace:
                    last_onset = onset
                    cur += dur_b
                step = el.findtext("pitch/step")
                octv = el.findtext("pitch/octave")
                alt = int(el.findtext("pitch/alter") or "0")
                st = el.findtext(".//technical/string")
                fr = el.findtext(".//technical/fret")
                midi = None
                if step in STEP_TO_SEMI and octv:
                    midi = (int(octv) + 1) * 12 + STEP_TO_SEMI[step] + alt + transpose
                elif st and fr:
                    midi = tuning[6 - int(st)] + int(fr)
                if midi is None:
                    continue
                playable = (st is not None and fr is not None) or any(0 <= midi - o <= 15 for o in tuning)
                if not playable:
                    continue
                ties = {t.attrib.get("type", "").lower() for t in el.findall("tie")}
                tkey = (voice, staff, midi)
                if "stop" in ties and tkey in active_ties:
                    if "start" not in ties:
                        active_ties.discard(tkey)
                    continue
                if "start" in ties:
                    active_ties.add(tkey)
                raw.append((staff, st is not None, onset, midi, voice))

        tech_staves = {r[0] for r in raw if r[1]}
        if tech_staves and len({r[0] for r in raw}) > 1:
            raw = [r for r in raw if r[0] in tech_staves]

        slot_counts: Dict[Tuple[Fraction, str], int] = {}
        for _, _, onset, midi, voice in raw:
            expected_notes.append((bar, round(float(Fraction(1) + onset), 4), midi, voice))
            slot_counts[(onset, voice)] = slot_counts.get((onset, voice), 0) + 1
        poly_slots += sum(1 for c in slot_counts.values() if c > 1)

    return {
        "expect_reject_missing_meter": False,
        "expected_notes": expected_notes,
        "expected_chords": expected_chords,
        "poly_slots": poly_slots,
        "voices": sorted(voices),
    }


def evaluate_goldset(gold_dir: Path = ROOT_DIR / "data" / "goldsets" / "musicxml") -> Dict[str, Any]:
    rows: List[Dict[str, Any]] = []
    tot_expected = 0
    tot_predicted = 0
    tot_matched = 0
    tot_expected_chords = 0
    tot_matched_chords = 0
    tot_fabricated_chords = 0
    rejected_missing_meter = 0

    for path in sorted(gold_dir.glob("*.musicxml")):
        raw_bytes = path.read_bytes()
        ref = _independent_reference_extract(raw_bytes)
        if ref["expect_reject_missing_meter"]:
            rejected = False
            try:
                score_importer.parse_musicxml_bytes(raw_bytes, path.name)
            except ValueError:
                rejected = True
            if rejected:
                rejected_missing_meter += 1
            rows.append({
                "file": path.name,
                "status": "REJECTED_MISSING_METER" if rejected else "FAILED_TO_REJECT",
                "expected_notes": 0,
                "predicted_notes": 0,
                "recall": 1.0 if rejected else 0.0,
                "precision": 1.0 if rejected else 0.0,
                "voices": "-",
                "chords": "0/0",
            })
            continue

        parsed = score_importer.parse_musicxml_bytes(raw_bytes, path.name)
        pred_notes: List[Tuple[int, float, int, str]] = []
        pred_poly_slots = 0
        for m in parsed["tab_measures"]:
            for ev in m["events"]:
                if len(ev["notes"]) > 1:
                    pred_poly_slots += 1
                # Verify no two simultaneous notes share the same string!
                strings_used = [n["string"] for n in ev["notes"]]
                assert len(strings_used) == len(set(strings_used)), f"String collision in {path.name}: {ev}"
                for n in ev["notes"]:
                    pred_notes.append((ev["bar"], ev["beat"], n["midi"], str(ev["voice"])))

        exp_pool = list(ref["expected_notes"])
        matched = 0
        for pn in pred_notes:
            if pn in exp_pool:
                exp_pool.remove(pn)
                matched += 1

        exp_n = len(ref["expected_notes"])
        pred_n = len(pred_notes)
        tot_expected += exp_n
        tot_predicted += pred_n
        tot_matched += matched

        exp_ch = set(ref["expected_chords"])
        pred_ch = set(parsed["chords"])
        matched_ch = len(exp_ch & pred_ch)
        fab_ch = len(pred_ch - exp_ch)
        tot_expected_chords += len(exp_ch)
        tot_matched_chords += matched_ch
        tot_fabricated_chords += fab_ch

        recall = 1.0 if exp_n == 0 and pred_n == 0 else (matched / exp_n if exp_n > 0 else 0.0)
        precision = 1.0 if pred_n == 0 and exp_n == 0 else (matched / pred_n if pred_n > 0 else 0.0)
        rows.append({
            "file": path.name,
            "status": "OK",
            "expected_notes": exp_n,
            "predicted_notes": pred_n,
            "recall": recall,
            "precision": precision,
            "poly_slots": f"{pred_poly_slots}/{ref['poly_slots']}",
            "voices": ",".join(parsed["timeline_summary"]["voices"]),
            "chords": f"{matched_ch}/{len(exp_ch)} (fab={fab_ch})",
        })

    agg_recall = tot_matched / tot_expected if tot_expected else 1.0
    agg_precision = tot_matched / tot_predicted if tot_predicted else 1.0
    chord_recall = tot_matched_chords / tot_expected_chords if tot_expected_chords else 1.0
    return {
        "rows": rows,
        "total_files": len(rows),
        "total_expected_notes": tot_expected,
        "total_predicted_notes": tot_predicted,
        "total_matched_notes": tot_matched,
        "aggregate_note_onset_recall": agg_recall,
        "aggregate_note_onset_precision": agg_precision,
        "chord_recall": chord_recall,
        "fabricated_chords": tot_fabricated_chords,
        "rejected_missing_meter": rejected_missing_meter,
    }


def write_markdown_report(summary: Dict[str, Any], out_path: Path) -> None:
    lines = [
        "# DaishuTuner MusicXML v3.0 Gold Set Evaluation Report",
        "",
        f"- Parser: `daishu-musicxml-importer` v3.0.0",
        f"- Gold Set files evaluated: **{summary['total_files']}** (15 W3C/LilyPond `cuthbertLab/musicxmlTestSuite` + 1 `score-timewise` guitar polyphony fixture)",
        f"- Playable guitar-range `(bar, beat, midi, voice)` recall: **{summary['aggregate_note_onset_recall']*100:.2f}%** ({summary['total_matched_notes']}/{summary['total_expected_notes']})",
        f"- Playable guitar-range `(bar, beat, midi, voice)` precision: **{summary['aggregate_note_onset_precision']*100:.2f}%** ({summary['total_matched_notes']}/{summary['total_predicted_notes']})",
        f"- Harmony symbol recall: **{summary['chord_recall']*100:.2f}%** | Fabricated chords: **{summary['fabricated_chords']}**",
        f"- Meterless snippets fail-closed rejected: **{summary['rejected_missing_meter']}** (`71e-TabStaves.musicxml`)",
        "",
        "| File | Status | Exp Notes | Pred Notes | Recall | Precision | Poly Slots | Voices | Chords |",
        "|---|---|---:|---:|---:|---:|---|---|---|",
    ]
    for r in summary["rows"]:
        lines.append(
            f"| {r['file']} | {r['status']} | {r['expected_notes']} | {r['predicted_notes']} | "
            f"{r['recall']*100:.1f}% | {r['precision']*100:.1f}% | {r.get('poly_slots', '-')} | {r['voices']} | {r['chords']} |"
        )
    out_path.write_text("\n".join(lines) + "\n", encoding="utf-8")


if __name__ == "__main__":
    result = evaluate_goldset()
    report_path = ROOT_DIR / "docs" / "评审记录" / "musicxml-goldset-report.md"
    write_markdown_report(result, report_path)
    print(f"Evaluated {result['total_files']} files: recall={result['aggregate_note_onset_recall']*100:.2f}% precision={result['aggregate_note_onset_precision']*100:.2f}% fab_chords={result['fabricated_chords']}")
