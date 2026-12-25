# Makam Tuner Offline Cohort Pitch Evaluation

> Note: Automated acoustic/detector metrics only. Expert musician sign-off is tracked separately and must not be inferred from software metrics.

## Cohort: baglama_ensemble | ottoman_classical | baglama_kisa_duzen | THEORY_GRID

- Valid samples: 10 (rejected: 0, sessions: 1)
- Mean bias: -0.61 cents | MAE: 1.94 cents | Median AE: 1.40 cents | P95 AE: 5.91 cents
- Within +/-15.0 cents: 100.0%

| Scale#Degree | Samples | Mean Bias (c) | MAE (c) | P95 AE (c) | Within Tol (%) |
|---|---:|---:|---:|---:|---:|
| huseyni#1 | 10 | -0.61 | 1.94 | 5.91 | 100.0% |

## Cohort: baglama_long | anatolia_folk | baglama_uzun_kara | THEORY_GRID

- Valid samples: 10 (rejected: 0, sessions: 1)
- Mean bias: +0.37 cents | MAE: 0.85 cents | Median AE: 0.61 cents | P95 AE: 1.63 cents
- Within +/-15.0 cents: 100.0%

| Scale#Degree | Samples | Mean Bias (c) | MAE (c) | P95 AE (c) | Within Tol (%) |
|---|---:|---:|---:|---:|---:|
| huseyni#1 | 10 | +0.37 | 0.85 | 1.63 | 100.0% |

## Cohort: kanun_arabic | levant_arabic | qanun_ref | THEORY_GRID

- Valid samples: 4 (rejected: 0, sessions: 1)
- Mean bias: -0.48 cents | MAE: 0.50 cents | Median AE: 0.48 cents | P95 AE: 1.06 cents
- Within +/-15.0 cents: 100.0%

| Scale#Degree | Samples | Mean Bias (c) | MAE (c) | P95 AE (c) | Within Tol (%) |
|---|---:|---:|---:|---:|---:|
| rast#1 | 4 | -0.48 | 0.50 | 1.06 | 100.0% |

## Cohort: kanun_turkish | istanbul_classical | qanun_ref | THEORY_GRID

- Valid samples: 3 (rejected: 0, sessions: 1)
- Mean bias: +0.42 cents | MAE: 0.52 cents | Median AE: 0.36 cents | P95 AE: 1.04 cents
- Within +/-15.0 cents: 100.0%

| Scale#Degree | Samples | Mean Bias (c) | MAE (c) | P95 AE (c) | Within Tol (%) |
|---|---:|---:|---:|---:|---:|
| rast#1 | 3 | +0.42 | 0.52 | 1.04 | 100.0% |

## Cohort: makam_ref_arabic | levant_arabic | oud_arabic_std | THEORY_GRID

- Valid samples: 23 (rejected: 0, sessions: 3)
- Mean bias: +0.13 cents | MAE: 0.92 cents | Median AE: 0.55 cents | P95 AE: 2.84 cents
- Within +/-15.0 cents: 100.0%

| Scale#Degree | Samples | Mean Bias (c) | MAE (c) | P95 AE (c) | Within Tol (%) |
|---|---:|---:|---:|---:|---:|
| hicaz#1 | 15 | -0.07 | 0.62 | 2.84 | 100.0% |
| rast#1 | 8 | +0.49 | 1.49 | 3.67 | 100.0% |

## Cohort: makam_ref_turkish | istanbul_classical | oud_turkish_std | THEORY_GRID

- Valid samples: 8 (rejected: 0, sessions: 1)
- Mean bias: +0.19 cents | MAE: 0.87 cents | Median AE: 0.51 cents | P95 AE: 3.60 cents
- Within +/-15.0 cents: 100.0%

| Scale#Degree | Samples | Mean Bias (c) | MAE (c) | P95 AE (c) | Within Tol (%) |
|---|---:|---:|---:|---:|---:|
| hicaz#1 | 8 | +0.19 | 0.87 | 3.60 | 100.0% |

## Cohort: oud_arabic | levant_arabic | oud_arabic_std | THEORY_GRID

- Valid samples: 3 (rejected: 0, sessions: 1)
- Mean bias: -0.11 cents | MAE: 0.73 cents | Median AE: 0.85 cents | P95 AE: 1.27 cents
- Within +/-15.0 cents: 100.0%

| Scale#Degree | Samples | Mean Bias (c) | MAE (c) | P95 AE (c) | Within Tol (%) |
|---|---:|---:|---:|---:|---:|
| rast#1 | 3 | -0.11 | 0.73 | 1.27 | 100.0% |

## Cohort: oud_turkish | istanbul_classical | oud_turkish_std | THEORY_GRID

- Valid samples: 10 (rejected: 0, sessions: 1)
- Mean bias: +0.09 cents | MAE: 0.64 cents | Median AE: 0.58 cents | P95 AE: 1.22 cents
- Within +/-15.0 cents: 100.0%

| Scale#Degree | Samples | Mean Bias (c) | MAE (c) | P95 AE (c) | Within Tol (%) |
|---|---:|---:|---:|---:|---:|
| rast#1 | 10 | +0.09 | 0.64 | 1.22 | 100.0% |


## Provenance & Validation Scope
- Audio source: Wikimedia Commons CC BY-SA / Public Domain recordings (`docs/评审记录/makam-validation-kit/open-audio-provenance.json`).
- Reference F0 extractor: Independent Python YIN steady-state segment extractor (`tools/fetch_and_validate_makam_corpora.py`).
- Important: This measures real-instrument acoustic agreement between Kotlin `MicrotonalPitchEngine` (MPM/NSDF) and an independent YIN estimator across open-archive recordings; it does **not** constitute human musician certification of maqam degree targets.
