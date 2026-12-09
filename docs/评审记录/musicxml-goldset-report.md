# DaishuTuner MusicXML v3.0 Gold Set Evaluation Report

- Parser: `daishu-musicxml-importer` v3.0.0
- Gold Set files evaluated: **16** (15 W3C/LilyPond `cuthbertLab/musicxmlTestSuite` + 1 `score-timewise` guitar polyphony fixture)
- Playable guitar-range `(bar, beat, midi, voice)` recall: **100.00%** (174/174)
- Playable guitar-range `(bar, beat, midi, voice)` precision: **100.00%** (174/174)
- Harmony symbol recall: **100.00%** | Fabricated chords: **0**
- Meterless snippets fail-closed rejected: **1** (`71e-TabStaves.musicxml`)

| File | Status | Exp Notes | Pred Notes | Recall | Precision | Poly Slots | Voices | Chords |
|---|---|---:|---:|---:|---:|---|---|---|
| 02a-Rests-Durations.musicxml | OK | 0 | 0 | 100.0% | 100.0% | 0/0 | 1 | 0/0 (fab=0) |
| 03a-Rhythm-Durations.musicxml | OK | 45 | 45 | 100.0% | 100.0% | 0/0 | 1 | 0/0 (fab=0) |
| 03b-Rhythm-Backup.musicxml | OK | 4 | 4 | 100.0% | 100.0% | 0/0 | 1,2 | 0/0 (fab=0) |
| 03c-Rhythm-DivisionChange.musicxml | OK | 6 | 6 | 100.0% | 100.0% | 0/0 | 1 | 0/0 (fab=0) |
| 03d-Rhythm-DottedDurations-Factors.musicxml | OK | 11 | 11 | 100.0% | 100.0% | 0/0 | 1 | 0/0 (fab=0) |
| 03f-Rhythm-Forward.musicxml | OK | 3 | 3 | 100.0% | 100.0% | 0/0 | 1 | 0/0 (fab=0) |
| 21a-Chord-Basic.musicxml | OK | 2 | 2 | 100.0% | 100.0% | 1/1 | 1 | 0/0 (fab=0) |
| 21b-Chords-TwoNotes.musicxml | OK | 24 | 24 | 100.0% | 100.0% | 12/12 | 1 | 0/0 (fab=0) |
| 21c-Chords-ThreeNotesDuration.musicxml | OK | 21 | 21 | 100.0% | 100.0% | 7/7 | 1 | 0/0 (fab=0) |
| 23a-Tuplets.musicxml | OK | 24 | 24 | 100.0% | 100.0% | 0/0 | 1 | 0/0 (fab=0) |
| 33b-Spanners-Tie.musicxml | OK | 1 | 1 | 100.0% | 100.0% | 0/0 | 1 | 0/0 (fab=0) |
| 42a-MultiVoice-TwoVoicesOnStaff-Lyrics.musicxml | OK | 12 | 12 | 100.0% | 100.0% | 0/0 | 1,2 | 0/0 (fab=0) |
| 71a-Chordnames.musicxml | OK | 8 | 8 | 100.0% | 100.0% | 0/0 | 1 | 8/8 (fab=0) |
| 71c-ChordsFrets.musicxml | OK | 8 | 8 | 100.0% | 100.0% | 0/0 | 1 | 7/7 (fab=0) |
| 71e-TabStaves.musicxml | REJECTED_MISSING_METER | 0 | 0 | 100.0% | 100.0% | - | - | 0/0 |
| custom-timewise-guitar-polyphony.musicxml | OK | 5 | 5 | 100.0% | 100.0% | 2/2 | 1,2 | 2/2 (fab=0) |
