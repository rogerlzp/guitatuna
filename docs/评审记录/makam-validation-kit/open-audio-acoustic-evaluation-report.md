# Makam Tuner Offline Cohort Pitch Evaluation

> Note: Automated acoustic/detector metrics only. Expert musician sign-off is tracked separately and must not be inferred from software metrics.

## Cohort: baglama_ensemble | ottoman_classical | baglama_kisa_duzen | THEORY_GRID

- Valid samples: 10 (rejected: 0, sessions: 1)
- Mean bias: -1.48 cents | MAE: 2.82 cents | Median AE: 2.79 cents | P95 AE: 6.56 cents
- Within +/-15.0 cents: 100.0%

| Scale#Degree | Samples | Mean Bias (c) | MAE (c) | P95 AE (c) | Within Tol (%) |
|---|---:|---:|---:|---:|---:|
| huseyni#1 | 10 | -1.48 | 2.82 | 6.56 | 100.0% |

## Cohort: baglama_long | anatolia_folk | baglama_uzun_kara | THEORY_GRID

- Valid samples: 10 (rejected: 0, sessions: 1)
- Mean bias: +0.37 cents | MAE: 0.72 cents | Median AE: 0.48 cents | P95 AE: 1.63 cents
- Within +/-15.0 cents: 100.0%

| Scale#Degree | Samples | Mean Bias (c) | MAE (c) | P95 AE (c) | Within Tol (%) |
|---|---:|---:|---:|---:|---:|
| huseyni#1 | 10 | +0.37 | 0.72 | 1.63 | 100.0% |

## Cohort: kanun_arabic | levant_arabic | qanun_ref | THEORY_GRID

- Valid samples: 4 (rejected: 0, sessions: 1)
- Mean bias: -0.41 cents | MAE: 1.45 cents | Median AE: 1.56 cents | P95 AE: 2.66 cents
- Within +/-15.0 cents: 100.0%

| Scale#Degree | Samples | Mean Bias (c) | MAE (c) | P95 AE (c) | Within Tol (%) |
|---|---:|---:|---:|---:|---:|
| rast#1 | 4 | -0.41 | 1.45 | 2.66 | 100.0% |

## Cohort: kanun_turkish | istanbul_classical | qanun_ref | THEORY_GRID

- Valid samples: 3 (rejected: 0, sessions: 1)
- Mean bias: +0.12 cents | MAE: 0.51 cents | Median AE: 0.59 cents | P95 AE: 0.88 cents
- Within +/-15.0 cents: 100.0%

| Scale#Degree | Samples | Mean Bias (c) | MAE (c) | P95 AE (c) | Within Tol (%) |
|---|---:|---:|---:|---:|---:|
| rast#1 | 3 | +0.12 | 0.51 | 0.88 | 100.0% |

## Cohort: makam_ref_arabic | levant_arabic | oud_arabic_std | THEORY_GRID

- Valid samples: 23 (rejected: 0, sessions: 3)
- Mean bias: -51.79 cents | MAE: 52.96 cents | Median AE: 0.55 cents | P95 AE: 4.33 cents
- Within +/-15.0 cents: 95.7%

| Scale#Degree | Samples | Mean Bias (c) | MAE (c) | P95 AE (c) | Within Tol (%) |
|---|---:|---:|---:|---:|---:|
| hicaz#1 | 15 | -79.88 | 80.39 | 1198.47 | 93.3% |
| rast#1 | 8 | +0.89 | 1.52 | 4.33 | 100.0% |

## Cohort: makam_ref_turkish | istanbul_classical | oud_turkish_std | THEORY_GRID

- Valid samples: 8 (rejected: 0, sessions: 1)
- Mean bias: +0.37 cents | MAE: 0.87 cents | Median AE: 0.44 cents | P95 AE: 4.01 cents
- Within +/-15.0 cents: 100.0%

| Scale#Degree | Samples | Mean Bias (c) | MAE (c) | P95 AE (c) | Within Tol (%) |
|---|---:|---:|---:|---:|---:|
| hicaz#1 | 8 | +0.37 | 0.87 | 4.01 | 100.0% |

## Cohort: oud_arabic | levant_arabic | oud_arabic_std | THEORY_GRID

- Valid samples: 3 (rejected: 0, sessions: 1)
- Mean bias: -0.70 cents | MAE: 0.75 cents | Median AE: 0.92 cents | P95 AE: 1.27 cents
- Within +/-15.0 cents: 100.0%

| Scale#Degree | Samples | Mean Bias (c) | MAE (c) | P95 AE (c) | Within Tol (%) |
|---|---:|---:|---:|---:|---:|
| rast#1 | 3 | -0.70 | 0.75 | 1.27 | 100.0% |

## Cohort: oud_turkish | istanbul_classical | oud_turkish_std | THEORY_GRID

- Valid samples: 10 (rejected: 0, sessions: 1)
- Mean bias: -0.02 cents | MAE: 0.58 cents | Median AE: 0.42 cents | P95 AE: 1.22 cents
- Within +/-15.0 cents: 100.0%

| Scale#Degree | Samples | Mean Bias (c) | MAE (c) | P95 AE (c) | Within Tol (%) |
|---|---:|---:|---:|---:|---:|
| rast#1 | 10 | -0.02 | 0.58 | 1.22 | 100.0% |


## Provenance & Validation Scope
- Audio source: Wikimedia Commons CC BY-SA / Public Domain recordings (`docs/评审记录/makam-validation-kit/open-audio-provenance.json`).
- Reference F0 extractor: Independent Python YIN steady-state segment extractor (`tools/fetch_and_validate_makam_corpora.py`).
- Important: This measures real-instrument acoustic agreement between Kotlin `MicrotonalPitchEngine` (MPM/NSDF) and an independent YIN estimator across open-archive recordings; it does **not** constitute human musician certification of maqam degree targets.
