from __future__ import annotations

import hashlib
import io
import sys
import zipfile
from pathlib import Path

import pytest

BACKEND_DIR = Path(__file__).resolve().parent.parent
if str(BACKEND_DIR) not in sys.path:
    sys.path.insert(0, str(BACKEND_DIR))

import score_importer  # noqa: E402
import ai_groove_arranger  # noqa: E402


def test_text_import_does_not_invent_chords_or_tab_for_lyrics_only():
    parsed = score_importer.parse_web_text_tab("这是只有歌词、没有和弦的内容")
    assert parsed["chords"] == []
    assert parsed["tab_measures"] == []
    assert parsed["arranged_key"] is None
    assert parsed["arrangement_source"] == "none"
    assert parsed["parse_status"] == "NEEDS_REVIEW"
    assert "no_recognized_chords_no_harmony_was_invented" in parsed["warnings"]


def test_text_chord_chart_does_not_claim_generated_tab_is_source_tab():
    parsed = score_importer.parse_web_text_tab(
        "C        G\n第一句歌词\nAm       F\n第二句歌词"
    )
    assert parsed["chords"] == ["C", "G", "Am", "F"]
    assert parsed["tab_measures"] == []
    assert parsed["arrangement_source"] == "none"
    assert parsed["parse_status"] == "PARSED_UNVERIFIED"
    assert parsed["review_required"] is True
    assert "time_signature_assumed_4_4_not_source_metadata" in parsed["warnings"]
    assert "{tempo:" not in parsed["chordpro"]
    assert "{time:" not in parsed["chordpro"]


def test_invalid_inline_chord_is_not_added_to_recognized_harmony():
    parsed = score_importer.parse_web_text_tab("[H7]不支持的和弦标记")
    assert parsed["chords"] == []
    assert parsed["parse_status"] == "NEEDS_REVIEW"
    assert "unsupported_inline_token:H7" in parsed["warnings"]


def test_text_import_rejects_oversized_input():
    with pytest.raises(ValueError, match="200000"):
        score_importer.parse_web_text_tab("x" * 200_001)


def test_musicxml_without_harmony_does_not_invent_chord():
    xml = b"""<?xml version="1.0" encoding="UTF-8"?>
    <score-partwise version="3.1">
      <work><work-title>Source melody</work-title></work>
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
          <note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>
        </measure>
      </part>
    </score-partwise>"""
    parsed = score_importer.parse_musicxml_bytes(xml)
    assert parsed["chords"] == []
    assert parsed["arrangement_source"] == "source_musicxml_notes"
    assert len(parsed["tab_measures"]) == 1
    assert parsed["tab_measures"][0]["events"][0]["notes"][0]["midi"] == 60
    assert parsed["parse_status"] == "PARSED_UNVERIFIED"
    assert parsed["parser_version"] == "3.0.0"
    assert parsed["source_sha256"] == hashlib.sha256(xml).hexdigest()
    assert "no_source_harmony_found_no_chords_were_invented" in parsed["warnings"]


def test_musicxml_unplayable_pitch_is_not_mapped_to_fake_open_string():
    xml = b"""<?xml version="1.0" encoding="UTF-8"?>
    <score-partwise version="3.1">
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
          <note><pitch><step>C</step><octave>8</octave></pitch><duration>1</duration><type>quarter</type></note>
        </measure>
      </part>
    </score-partwise>"""
    parsed = score_importer.parse_musicxml_bytes(xml)
    assert parsed["tab_measures"] == []
    assert parsed["arrangement_source"] == "none"
    assert any(w.startswith("pitch_outside_guitar_15_fret_range_measure") for w in parsed["warnings"])


def test_musicxml_rejects_missing_meter_and_dtd():
    missing_meter = b"""<score-partwise><part id="P1"><measure number="1"><note><rest/><duration>1</duration></note></measure></part></score-partwise>"""
    with pytest.raises(ValueError, match="拍号"):
        score_importer.parse_musicxml_bytes(missing_meter)

    dtd = b"""<!DOCTYPE score-partwise [<!ENTITY x "boom">]><score-partwise>&x;</score-partwise>"""
    with pytest.raises(ValueError, match="DTD"):
        score_importer.parse_musicxml_bytes(dtd)


def test_musicxml_unsupported_harmony_kind_is_not_flattened_to_major():
    xml = b"""<?xml version="1.0" encoding="UTF-8"?>
    <score-partwise version="3.1">
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
          <harmony><root><root-step>C</root-step></root><kind>major-minor</kind></harmony>
          <note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>
        </measure>
      </part>
    </score-partwise>"""
    parsed = score_importer.parse_musicxml_bytes(xml)
    assert parsed["chords"] == []
    assert any(w.startswith("unsupported_harmony_kind_in_measure") for w in parsed["warnings"])
    assert parsed["review_required"] is True


def test_text_import_preserves_explicit_tempo_meter_and_key_only():
    parsed = score_importer.parse_web_text_tab(
        "Key: G\nBPM: 120\nTime: 3/4\nC        G\n歌词"
    )
    assert parsed["arranged_key"] == "G"
    assert parsed["bpm"] == 120
    assert parsed["tempo_source"] == "source_text"
    assert parsed["time_signature"] == "3/4"
    assert parsed["time_signature_source"] == "source_text"
    assert "{key: G}" in parsed["chordpro"]
    assert "{tempo: 120}" in parsed["chordpro"]
    assert "{time: 3/4}" in parsed["chordpro"]


def test_musicxml_timewise_normalizes_and_rejects_empty_timewise():
    empty_tw = b"<score-timewise><measure number='1'/></score-timewise>"
    with pytest.raises(ValueError, match="拍号|part"):
        score_importer.parse_musicxml_bytes(empty_tw)


def test_mxl_rejects_high_expansion_ratio_before_reading():
    payload = b"<score-partwise>" + (b" " * 100_000) + b"</score-partwise>"
    archive = io.BytesIO()
    with zipfile.ZipFile(archive, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        zf.writestr("score.xml", payload)
    with pytest.raises(ValueError, match="压缩比异常"):
        score_importer.parse_musicxml_bytes(archive.getvalue(), "score.mxl")


def test_arranger_does_not_invent_c_backing_for_harmony_free_measure():
    arranged = ai_groove_arranger.arrange_structured_song(
        measures_spec=[{"ch1": None, "ch2": None, "role": "verse"}],
        bpm=80,
        beats_per_bar=4,
        instrument="guitar",
        tuning_midis=[40, 45, 50, 55, 59, 64],
    )
    assert arranged["stems"]["guitar"] == []
    assert arranged["stems"]["bass"] == []
    assert arranged["stems"]["drums"] == []
