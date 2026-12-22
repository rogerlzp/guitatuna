# DaishuTuner 4.1.0-rc1 (versionCode 17) Commercial Release & First-Principles Verification Report

**Prepared for:** Cursor / CodeBuddy / mcode / Astra Re-Review  
**Date:** 2026-12-19 (4.1.0-rc1 First-Principles Iteration)  
**Package:** `com.daishu.tuner` (`versionCode 17`, `versionName 4.1.0-rc1`)  
**Candidate Artifacts:**
- Signed APK: `android-app/app/build/outputs/apk/release/app-release.apk` (`10,705,625` bytes, `sha256: 421d5979f1e9c426e6a5057f41237bcb61eee767752974c2cf5916d3c024543f`)
- Signed AAB: `android-app/app/build/outputs/bundle/release/app-release.aab` (`10,886,659` bytes, `sha256: 614063ed150a9c0841bbfef8efa38dcc6db0d02dacb9a3982f6ce90fb47a9148`)

---

## 1. Automated Verification Summary

| Check | Command | Result |
|---|---|---|
| C++ Host Engine Tests | `cmake -S android-app/app/src/main/cpp/engine/host_tests -B /tmp/daishu_host_tests_build && cmake --build /tmp/daishu_host_tests_build -j4 && ctest --test-dir /tmp/daishu_host_tests_build --output-on-failure` | **10 / 10 passed** (`100%` passed, 23.52s) |
| Debug JVM Unit Tests | `cd android-app && ./gradlew testDebugUnitTest --console=plain` | **103 / 103 passed** (0 failures, 0 errors, 0 skipped) |
| Release JVM Unit Tests | `cd android-app && ./gradlew testReleaseUnitTest --console=plain` | **103 / 103 passed** (0 failures, 0 errors, 0 skipped) |
| Release Lint | `cd android-app && ./gradlew lintRelease --console=plain` | **0 errors, 0 warnings** (`No issues found.`, `EN=445 == ZH=445` strings parity) |
| Signed Release APK & AAB | `cd android-app && ./gradlew assembleRelease bundleRelease --console=plain` | **Succeeded** (`apksigner verify` v2 & `jarsigner -verify` passed) |
| 16 KB APK Zip Alignment | `zipalign -c -P 16 4 android-app/app/build/outputs/apk/release/app-release.apk` | **Verification successful** (`zipalign 16KB check: OK`) |
| Bundled Privacy HTML & Release Manifest Check | `aapt2 dump permissions` + Python `zipfile` on APK & AAB | **`assets/privacy_policy.html` / `base/assets/privacy_policy.html` present; ZERO `android.permission.INTERNET`, `usesCleartextTraffic=false`** |

---

## 2. Gate-by-Gate Status (Astra Checklist)

### P0-1 (`pitch`) — Reference Pitch Unified with Calibration (`A4` & `Capo`)
- **Fixed:**
  - Added `computeCalibratedTargetHz(baseMidi, capo, a4Hz)` and `formatDisplayHz` in `android-app/app/src/main/java/com/guitatuna/app/core/TunerSessionState.kt` as the single source of truth across display, pitch detection targets, dev simulator, and reference-tone playback.
  - Added `GuitarAudioEngine.pluckReferenceFrequency(...)` in `GuitarAudioEngine.kt` and implemented it in both `NativeOboeAudioEngine.kt` (`exactPitch = true` via `nativePluckNote`) and `AndroidGuitarAudioEngine.kt` (`exactPitch = true`).
  - Updated `TunerScreen.kt` (`pluckReferenceString`, `startMicCapture`, `LaunchedEffect(selectedTuningId, capo, a4Hz)`) so `dspEngine.a4Hz` stays synchronized and reference tones play the exact calibrated Hz (e.g. `108.0 Hz` for A2 when `A4 = 432 Hz`).
  - Fixed MPM zero-lag autocorrelation lobe bug in `PitchDspEngine.java` (lines 407–436) caught by our new Bass E1 (`A4 = 415 Hz`) regression test.
- **Verified:**
  - `CommercialReleaseGateUnitTest.testCalibratedReferencePitchAccuracyAcrossA4AndCapo` passes across `A4 in {415, 432, 440, 442, 465}` and `capo in {0, 2, 5}` for Guitar E2/A2/E4, Bass E1, and Ukulele G4 (`<= 2` cents DSP error).
  - C++ `ExactPitchWithLoadedGbankSuite` passes across `A4 in {415, 432, 440, 442, 465}` for Guitar E2/A2/E4 and Bass E1 with `guitar_v1.gbank` loaded (`< 2.0 cents`).

### P0-2 (`done`) — Completion Matches Real String Count & Resets Cleanly
- **Fixed:**
  - Added `TunerCompletionTracker` in `TunerSessionState.kt` requiring all strings of the active preset (`6/6` for 6-string guitar, `4/4` for bass/ukulele) and deduplicating repeat plucks on the same string.
  - Updated `TunerScreen.kt` (`applyPitchResult`, `LaunchedEffect(selectedTuningId, capo, a4Hz)`, `resetTunerRound`) to show `tunedCount / totalStringCount` progress, list remaining strings, clear `tunedMap` + `tunerSessionCompleteSent` on any tuning/A4/Capo change, and provide a manual reset button.
- **Verified:**
  - `CommercialReleaseGateUnitTest.testTunerCompletionTrackerRequiresAllRealStringsAndResetsCleanly` confirms `4/6` and `5/6` do not trigger completion, `6/6` fires completion exactly once, `4/4` completes 4-string presets, and `reset()` clears both progress and the completion event flag.

### P0-3 (`platform`) — Google Play Target API 36 & Billing 7.1.1 Removal
- **Fixed:**
  - Installed `platforms;android-36` and `build-tools;36.0.0`.
  - Pinned `compileSdk = 36`, `targetSdk = 36`, `buildToolsVersion = "36.0.0"`, `versionCode = 16`, `versionName = "4.0.0-rc1"` in `android-app/app/build.gradle.kts` (and `android.suppressUnsupportedCompileSdk=36` in `android-app/gradle.properties`).
  - Removed `com.android.billingclient:billing-ktx:7.1.1`, deleted `PlayBillingManager.kt` and `PaywallDialog.kt`, and removed billing/paywall wiring from `MainActivity.kt`, `LibraryScreen.kt`, and `ProfileScreen.kt` for the free v4.0 release.
- **Verified:**
  - `aapt2 dump badging` confirms `compileSdkVersion='36'`, `targetSdkVersion='36'`, `versionCode='16'`, `versionName='4.0.0-rc1'`.
  - `aapt2 dump permissions` confirms **no `com.android.vending.BILLING` permission** is present in the release APK.

### P0-4 (`elf`) — 16 KB ELF Page Alignment Across All 64-bit Libraries
- **Fixed:**
  - Installed NDK r28c (`28.2.13676358`) and pinned `ndkVersion = "28.2.13676358"` in `android-app/app/build.gradle.kts`.
  - Changed `packaging { jniLibs { useLegacyPackaging = false } }` in `build.gradle.kts` and removed `android:extractNativeLibs="true"` from `AndroidManifest.xml`.
- **Verified (`llvm-readelf -l` on EVERY 64-bit `.so` in BOTH `app-release.apk` and `app-release.aab`):**

| Artifact | ABI | Shared Library | `LOAD` Segment Alignments |
|---|---|---|---|
| `app-release.apk` & `app-release.aab` | `arm64-v8a` | `libc++_shared.so` | All 4 `LOAD` segments = `0x4000` (16384) |
| `app-release.apk` & `app-release.aab` | `arm64-v8a` | `libguitar_engine.so` | All 3 `LOAD` segments = `0x4000` (16384) |
| `app-release.apk` & `app-release.aab` | `arm64-v8a` | `libguitatuna_dsp.so` | All 3 `LOAD` segments = `0x4000` (16384) |
| `app-release.apk` & `app-release.aab` | `arm64-v8a` | `liboboe.so` | All 3 `LOAD` segments = `0x4000` (16384) |
| `app-release.apk` & `app-release.aab` | `x86_64` | `libc++_shared.so` | All 4 `LOAD` segments = `0x4000` (16384) |
| `app-release.apk` & `app-release.aab` | `x86_64` | `libguitar_engine.so` | All 3 `LOAD` segments = `0x4000` (16384) |
| `app-release.apk` & `app-release.aab` | `x86_64` | `libguitatuna_dsp.so` | All 3 `LOAD` segments = `0x4000` (16384) |
| `app-release.apk` & `app-release.aab` | `x86_64` | `liboboe.so` | All 3 `LOAD` segments = `0x4000` (16384) |

### P0-5 (`privacy`) — Offline Bundled Privacy Policy HTML, Telemetry Disablement & Backup Exclusions
- **Fixed:**
  - Created self-contained offline bilingual `android-app/app/src/main/assets/privacy_policy.html` (and synced `docs/privacy-policy.html`) with **zero external URLs, zero `<a href>` links, and zero scripts**.
  - Updated `ProfileScreen.kt` to remove the external browser `Intent` (`404` risk) and instead open `assets/privacy_policy.html` directly inside an in-app locked-down `WebView` dialog (`javaScriptEnabled = false`, `allowFileAccess = false`, `allowContentAccess = false`, `blockNetworkLoads = true`, navigation blocked via `shouldOverrideUrlLoading`) with fallback to scrollable localized summary text.
  - `OpsTelemetryClient.kt`: Added `isRemoteEndpointConfigured()`; when `BuildConfig.OPS_HUB_URL` is blank (default Release), `init()` clears/deletes any queue file and `track()` returns immediately without memory or disk queuing.
  - `AndroidManifest.xml`, `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml`: Added explicit backup & device-transfer exclusions for `daishu_instrument_nominations.xml`, `daishu_telemetry_queue.json`, `ota_audio`, and `synced_catalog.json`.
  - `ProfileScreen.kt`: Shows explicit offline telemetry-disabled badge when no endpoint is configured (or an interactive `Switch` bound to `learnerRepo` + `OpsTelemetryClient` if configured).
- **Verified:**
  - `CommercialReleaseGateUnitTest.testBundledOfflinePrivacyPolicyHtmlHasNoExternalLinks` confirms `assets/privacy_policy.html` exists, includes both English & 简体中文 sections, and contains zero `http://`, `https://`, or `<a ` links.
  - `CommercialReleaseGateUnitTest.testOfflineTelemetrySuppressedWhenNoEndpointConfigured` passes in `testReleaseUnitTest` (`OPS_HUB_URL == ""` -> queue size `0`).
  - `aapt2 dump xmltree` confirms `fullBackupContent` and `dataExtractionRules` are compiled into the Release APK.

### P0-6 (`assets`) — Catalog Rights Audit & Fail-Closed Provenance Gate
- **Fixed:**
  - `CatalogRepository.parseCatalogJson`: Removed automatic `builtin_pd -> VERIFIED` promotion and strengthened the `VERIFIED` provenance gate so entries claiming `"review_state": "VERIFIED"` also require `source_type in {"builtin_pd", "original_drill"}` plus a non-blank, non-generic `source_reference` (rejecting `"Public Domain Archive / Traditional Score"`), otherwise failing closed to `"NEEDS_REVIEW"`.
  - `assets/catalog.json`: Quarantined and removed 2 rights-ambiguous entries (`pd_kangdingqingge`, `pd_exp_uku_happy_birthday`); separated 12 `original_drill` entries under category `和弦转换练习`; individualized all 58 `source_reference` citations and added explicit `review_state = "VERIFIED"`, `confidence_status = "VERIFIED"`.
  - Created `docs/CATALOG-RIGHTS-LEDGER.md` documenting all 58 catalog entries, 2 quarantined entries, and the 123 CC0-1.0 sample entries in `MANIFEST.json`.
- **Verified:**
  - `CommercialReleaseGateUnitTest.testCatalogFailClosedOnMissingReviewAndVerifiedBundleProvenance` verifies both missing-review, blank/generic-source, and unknown-type fail-closed enforcement alongside all 58 catalog entries passing provenance checks.

### P0-7 (`truth`) & P1 Polish — Store Pack, Localization & UX
- **Fixed:**
  - `docs/PLAY-STORE-RELEASE-PACK.md`: Rewritten for `4.0.0-rc1` Free Offline launch (removed Pro membership, 5-import monthly cap, 389-zone HD pack, and break-proof claims), synced catalog duration copy (`16–83s` / `16.7–83.1s`), and documented all merged APK permissions from `aapt2 dump permissions`.
  - Converged hardcoded Chinese UI strings in `TunerScreen.kt`, `LibraryScreen.kt`, `ProfileScreen.kt`, and `SongDetailScreen.kt` to paired EN + ZH `stringResource` / `context.getString` keys across `values/strings.xml` and `values-zh/strings.xml`.
  - `TunerScreen.kt` + `TunerSafetyGuard.kt`: Prominent `"开始调音"` / `"Start Tuning"` primary CTA, beginner `"请拨动最粗的第 X 弦"` prompt, `X/Y` tuned progress + remaining strings, collapsed `Tuning Settings` (`Capo`, `A4`, mode, new-string risk mode), post-tuning `"继续上次练习"` / `"开始 1 分钟练习"` + `"去弹虚拟琴"`, reframed tension risk alerts, and offline-honest nomination toast (`tuner_nominate_saved_local_toast`).
  - `LibraryScreen.kt`: Added `"和弦转换练习"` category, top `"首发精选短练"` (Featured 3: `pd_canon_full`, `pd_songbie`, `pd_exp_three_chord_campfire`), duration + chord preview + barre indicators, localized friendly badges (`"待复核"` / `"仅歌词和弦"`), and honest empty-state import copy.
  - `ProfileScreen.kt`: Added single-task `"今天练什么"` (`Today's Practice`) card and localized headings/actions via `values/strings.xml` and `values-zh/strings.xml`.
  - `SongDetailScreen.kt`: Replaced dead `"模拟正确扫弦"` hint with `R.string.song_mic_unavailable`.

### P0-8 (`mic`) — Microphone Lifecycle, Failure Feedback & Background Stop
- **Fixed:**
  - `NativeOboeAudioEngine.kt` & `AndroidGuitarAudioEngine.kt`: Verify `AudioRecord.startRecording()` synchronously before returning `true`, surface `read < 0` stream failures via `onError` callback, and unconditionally call `stopMicrophoneStream()` in `onAppBackgrounded()`.
  - `TunerScreen.kt`, `SongDetailScreen.kt`, `VirtualGuitarScreen.kt`: Added `LifecycleEventObserver(Lifecycle.Event.ON_STOP)` to immediately stop microphone capture and update UI state when backgrounded, plus Settings shortcut when mic permission is denied.

---

## 3. Remaining External / Manual Release Actions (Cannot Run Offline)

1. **Google Play Store Submission Metadata:** Configure Play Console privacy policy URL (using `docs/privacy-policy.html` if Play Console asks for a hosted policy page — inside the app itself, the Privacy Policy row opens bundled `assets/privacy_policy.html` completely offline with zero 404 risk) and real developer support email before production review.
2. **Real-Device Audio & 16 KB Device Matrix:** Verify physical phone tuning/playback/recording across low/mid/high-end devices, built-in speaker, wired headset, Bluetooth, permission denial/revocation, phone call interruption, and 16 KB page-size emulator/device.
3. **Google Play Closed Testing (if applicable):** Upload `android-app/app/build/outputs/bundle/release/app-release.aab` (`versionCode 16`, `4.0.0-rc1`) to Play Console Closed Testing and complete 12+ opted-in testers for 14 continuous days if required by account status.

---

## 4. Combined Batch 1 + Batch 2 Upgrade Summary (3-Agent Collaboration)

### CodeBuddy (`core/*` DSP, Safety Guard & Audio Engines)
- **`PitchDspEngine.java`**: Added structured `PitchHintCode` enum + `octaveSuspected` flag, resolved `+1200c` octave harmonic false `overTension` alerts, narrowed locked-string MPM `tau` search to target ±5 semitones with octave-jump counter reset on hysteresis switch, and added 3-tier `setSensitivityMode` (`0=STANDARD`, `1=NOISY_ROOM`, `2=SOFT_PLUCK`).
- **`TunerSafetyGuard.kt`**: Added machine-readable `TunerSafetyReasonCode` enum on `TunerSafetyAssessment` and fixed `DefaultLocale` format calls.
- **`AndroidGuitarAudioEngine.kt` & `NativeOboeAudioEngine.kt`**: Synced `setGuitarTimbreMode` / `getGuitarTimbreMode` and `readDiagnostics().guitarTimbreMode`; extended `onAppBackgrounded()` in Oboe engine to stop metronome and song playback alongside mic capture.
- **`AdaptiveArrangementEngine.kt` & `ScoreTrustPolicy.kt`**: Added localized resource IDs (`shortLabelRes`, `descRes`) and machine-readable `TrustBlockCode` helpers while preserving Chinese-contract compatibility.

### Cursor (`task-681`, audited & completed by Antigravity)
- **`VirtualGuitarScreen.kt`**: Isolated 60fps `animNowMs` pluck animation loop into fretboard sub-composable, migrated instrument/tuning/tools/takes dialogs to full-screen `Dialog` + `SubPageTopBar` + `MenuSectionGroup` + `MenuRowItem`, converted UI copy to bilingual `R.string.*`, and hardened `Lifecycle.Event.ON_STOP` to stop virtual recording, looper, playback, metronome, and mic capture.
- **`ToolkitScreen.kt`**: Converted root scroll to `LazyColumn` with `remember(chords, dictInst)` chord filtering and bilingual `R.string.toolkit_*` copy.
- **`NoteHighwayView.kt`**: Replaced hardcoded Chinese labels with `R.string.highway_*`.

### Antigravity (Resources, Icons, Navigation/Reminders & Integration Verification)
- **Resources & Icons**: Cleaned unused strings (`450 EN == 450 ZH`, zero `UnusedResources`), added 4 monochrome navigation vector icons (`ic_tab_*.xml`), and built Android adaptive launcher icon (`mipmap-anydpi-v26/`) + API 24–25 PNG fallbacks (`mipmap-{mdpi..xxxhdpi}/`).
- **Screens & Wiring**: Wired cold-start welcome flow (`SplashGuitarMotif.shouldShowOnColdStart`) & removed dead `CourseScreen.kt`, replaced emoji nav icons with monochrome vectors in `MainActivity.kt`, localized `TunerScreen.kt` DSP hints & 3-tier Mic Sensitivity + `SafetyGuard` alerts, added Practice Reminders & Replay Welcome in `ProfileScreen.kt` + `ReviewReminderWorker/Scheduler`, upgraded `LibraryScreen.kt` to `LazyColumn` + full-screen tab import dialog, added audio-route calibration auto-detection & background playback cleanup in `SongDetailScreen.kt`, aligned `EntitlementPolicy.PAYWALL_ENABLED_IN_4_0 = false`, and added 4 new Phase 3 regression unit tests in `CommercialReleaseGateUnitTest.kt`.

---

## 5. Wave 1 Tri-Agent Re-Audit Remediation Summary (2026-12-17)

Following a joint read-only codebase audit by **Antigravity × Cursor (`cursor-agent`) × CodeBuddy (`codebuddy`)**, all verified P0 and P1 items were closed and verified:

- **P0-1 (`safety` & `auto-dsp`)**: Increased `TunerSafetyGuard` `MAX_HISTORY_SAMPLES` from `36` to `360` so `STALLED_PEG` (`>= 3.5s`) works reliably at 21.5–43 fps; added `monotonicTighteningFromCurrent` lock in `PitchDspEngine.java` so auto-mode does not jump to a higher neighbor string (e.g., Ukulele `G4 -> A4`, Guitar `G3 -> B3`) while tightening past the midpoint.
- **P0-2 (`timbre`)**: Widened `GuitarEngineJni.cpp` `nativeSetGuitarTimbre` clamp from `(0, 2)` to `(0, 4)`, unlocking C++ `TIMBRE_ELECTRIC_CLEAN (3)` (2x12 cab) and `TIMBRE_ELECTRIC_DRIVE (4)` (4x12 cab), with new host C++ test coverage in `EngineOfflineBenchTest.cpp`.
- **P0-3 (`reminders` & `i18n`)**: Replaced hardcoded `GMT+8` in `ReviewReminderScheduler`, `LearnerEngine`, `LearnerRepository`, and `AiGuitarCompanionEngine` with `TimeZone.getDefault()` + DST-safe `addDaysToLocalDate` (keeping `Utc8` helpers for legacy deterministic tests); removed dual `PeriodicWorkRequest` drift in favor of single-track `OneTimeWorkRequest`, added same-day fire-once suppression + 4-hour minimum cooldown to eliminate 30-minute repeat notification spam, switched notification icon to `R.drawable.ic_tab_tuner`, and upgraded `work-runtime:2.9.1`, `lifecycle-livedata:2.8.2`, `lifecycle-service:2.8.2`.
- **P0-4 (`state` & `dsp-reset`)**: Hoisted `capo`, `a4Hz`, `isNewStringMode`, `mode`, `sensitivityMode`, `showPitchTracePanel`, `pitchTrainMode`, and `tunedMap` to `MainActivity.kt` (`rememberSaveable` + config-key-scoped progress tracking) so tab switching preserves calibration and progress; decoupled `showPitchTracePanel` from `pitchTrainMode` so clicking the Cents Trace tab no longer closes the panel; cleared `muteUntilWallMs` & `muteFramesRemaining` in `PitchDspEngine.reset()`; fixed Dev Simulator button ordering in `TunerScreen.kt` and `localizedInstrumentLabel` for Electric Clean/OD.
- **P0-5 (`ci` & `catalog-sync`)**: Synced `data/catalog/songs.json` to the 58 rights-verified songs (quarantining `pd_kangdingqingge` and `pd_exp_uku_happy_birthday`), updated `studio-backend/tests` assertions (`27/27 passed`), added `bundle_version_code` cache invalidation in `CatalogRepository.kt`, and upgraded `.github/workflows/audio-engine-ci.yml` to Android 36, NDK r28c, `testReleaseUnitTest`, `lintRelease`, and 16 KB ELF alignment checks.
- **P1-1 (`startup` & `power`)**: Added `CatalogRepository.bootstrapTuningsOnly()` for instant cold start and offloaded full `catalog.json` parsing to `Dispatchers.IO`; replaced static `android:keepScreenOn="true"` with dynamic `FLAG_KEEP_SCREEN_ON` scoped to active tuning/practice/virtual-guitar views; eliminated 80ms idle polling in `OboeAudioDriver.cpp` `controlLoop()` when standby/paused.
- **P1-2 (`threads`, `lifecycle` & `ota`)**: Removed per-frame `Regex` and `Handler` allocations in `TunerScreen.kt` and `SongDetailScreen.kt`, moved `micLevel` updates in `VirtualGuitarScreen.kt` onto `mainHandler`, isolated `animNowMs` 60fps loop into `InteractiveHeadstockPanel`, synchronized mic lifecycle (`micLock` + `interrupt()` + `join(320)`) in both engines, fixed `AndroidGuitarAudioEngine.onAppBackgrounded()` to stop playback and metronome, added `NativeOboeAudioEngine.atomicReplaceFile` rollback safety, and added debug-only `network_security_config.xml` for local `OPS_HUB_URL`.
- **P1-3 (`harmony` & `bilingual`)**: Fixed `AdaptiveArrangementEngine` `Fm -> Fm7` minor-preserving simplification (added `guitar_Fm7` voicing to `catalog.json` & `data/catalog/chords.json`), localized `L1_ROOT_PULSE` root suffix in `SongDetailScreen.kt`, and added English muted-string diagnosis overload in `ChordDetectorEngine.java`.
- **P1-4 (`a11y` & `lint`)**: Added `Role.Button`, `44–48dp` interactive targets, and 2s-throttled TalkBack gauge semantics in `MenuComponents.kt` and `TunerScreen.kt`; cleared all 25 remaining `lintRelease` warnings (`0 errors, 0 warnings`).
- **Regression Tests**: Added 7 new Wave 1 unit tests in `CommercialReleaseGateUnitTest.kt` (`98 / 98` Debug & Release JVM tests passing).

---

## 6. 4.1.0-rc1 First-Principles Iteration Summary (2026-12-19)

Following the multi-agent first-principles audit (Antigravity × CodeBuddy × Cursor × mcode):

- **Truthful DSP & Completion Physics**:
  - `PitchDspEngine.java`: Replaced `< 3` frame placebo `stabilityPercent = 85` with `-1` (`tuner_measuring`), and added a half-`tau` harmonic/fundamental energy probe inside locked-string narrow windows so +1 octave over-tightening still fires `OCTAVE_SUSPECTED` rather than aliasing onto `2T`.
  - `TunerSessionState.kt` & `TunerScreen.kt`: Upgraded `TunerCompletionTracker` with 35s TTL staleness & `invalidateIfDrifted(> 8c)` so drifted strings revert cleanly; removed all 7 duplicate `fallbackX` states, dead `ENABLE_DEV_TOOLS` simulator card, and `showNominateDialog`.
- **Exact-Frequency Chord Physics, Out-of-Domain Abstention & Closed-Loop Coaching**:
  - `ChordDetectorEngine.java` & `OnDeviceChordCnnVerifier.java`: Switched `verifyTargetChord` & `detectChordWithDiagnosis` from 10.77 Hz integer-bin `goertzelMag` to `goertzelMagExact` + spectral sharpening (separating `E2 82.41 Hz` vs `F2 87.31 Hz`); restricted CNN to clean major/minor triads via `isSupportedCanonicalTriad` (soft `×0.90` tie-breaker instead of `×0.68` veto); expanded per-string muted diagnostics to Top-12 chords (`C, G, Am, Em, F, Fmaj7, D, Dm, E, A, Cadd9, Em7`) and returned `diagnosisTip` + `echoRejected` on `VerifiedChordResult`.
  - `SongDetailScreen.kt`: Replaced hardcoded `0.86` 1-min drill score with real mic accuracy (or duration-only when `gameTotal < 2`), removed fake score/combo awards on `"Hear Chord"`, surfaced `gameDiagTip`, `song_echo_too_loud`, and clickable `recommendedBottleneck` 0.75x micro-loop CTA, removed dead imports, and extracted `SongDetailHighwaySection` to isolate 30fps recomposition.
- **Manifest-Verifiable Offline Privacy & Full Metadata Localization**:
  - Removed `<uses-permission android:name="android.permission.INTERNET" />` from `AndroidManifest.xml`, stripped dead HTTP OTA/studio-sync callers (`NativeOboeAudioEngine.kt`, `CatalogRepository.kt`, `LibraryScreen.kt`), defaulted `OpsTelemetryClient` opt-in to `false`, and updated `ProfileScreen.kt` to the verified zero-internet offline badge.
  - Added `CatalogLocalization` (`CatalogRepository.kt`) and `VirtualGuitarEngine` localized pattern/progression helpers covering all 8 tunings, 40 chords, 58 songs, categories, artists, and difficulties; wired bilingual `AiGuitarCompanionEngine.buildInsight(..., preferEnglish)` into `ProfileScreen.kt` and simplified `VirtualGuitarScreen.kt` mode switcher to `Solo Fretboard` | `Chord Strum`.
- **Regression Tests & Build**: Added 5 new unit tests across `CommercialReleaseGateUnitTest.kt` and `AiGuitarCompanionEngineTest.kt` (`103 / 103` Debug & Release JVM tests passing, `0 errors / 0 warnings` Release Lint).
