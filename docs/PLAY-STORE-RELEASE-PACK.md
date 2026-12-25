# Daishu Tuner (`com.daishu.tuner`) — Google Play Release Pack (4.4.2-rc1)

- **Target Baseline:** `versionName 4.4.2-rc1` / `versionCode 22` / `targetSdk 36` / `compileSdk 36` / `NDK 28.2.13676358` (16 KB ELF page-size compliant)
- **Package Name:** `com.daishu.tuner`
- **Monetization Model (Launch):** 100% Free, Offline-First, Zero Ads, Zero Play Billing SDK
- **Privacy Policy Delivery:** Self-contained bundled offline HTML (`android-app/app/src/main/assets/privacy_policy.html`), rendered directly inside the app with zero external URLs or network requests. Standalone mirror: `docs/privacy-policy.html`.

---

## 1. Privacy Policy Delivery (Offline In-App + Standalone HTML)

1. In-app **Me → Settings & About → Privacy Policy** opens `android-app/app/src/main/assets/privacy_policy.html` directly inside a locked-down local viewer (`javaScriptEnabled = false`, `blockNetworkLoads = true`, no external links) — zero 404 risk and works completely offline.
2. `docs/privacy-policy.html` mirrors the exact same self-contained HTML without external hyperlinks; if Google Play Console requires a hosted HTTPS URL for store submission, host `docs/privacy-policy.html` cleanly at the store policy URL you configure in Play Console.

---

## 2. Production Signing & Release Build Command

Keystore & config (`android-app/daishu-upload.keystore` and `android-app/keystore.properties`, gitignored):

```bash
cd android-app
./gradlew assembleRelease bundleRelease
```

Notes:
- Default Release builds omit `-PopsHubUrl` (`BuildConfig.OPS_HUB_URL = ""`), which completely disables analytics event collection, local event queue disk caching, and network telemetry transmission.
- Output artifacts:
  - `android-app/app/build/outputs/apk/release/app-release.apk`
  - `android-app/app/build/outputs/bundle/release/app-release.aab`

---

## 3. Google Play Store Listing Copy

### English (`en-US`)

- **App Name (≤ 30 chars):**
  `Daishu Tuner: Guitar & Bass`
- **Short Description (≤ 80 chars):**
  `Ad-free offline guitar, bass & ukulele tuner, virtual guitar & short drills.`
- **Full Description:**
  > **Daishu Tuner** is an ad-free, offline-first instrument tuner and guitar practice studio — helping you tune accurately and play your first songs right away.
  >
  > **Core Features (100% Free, Offline)**
  > - **Precision Multi-Instrument Tuner:** Acoustic Guitar, Classical Guitar, Ukulele, and 4-String Bass with Auto String, Manual Lock, and Chromatic modes, unified A4 calibration (415–465 Hz), Capo (0–9 in practice / 0–7 tuner), and interactive headstock reference tones.
  > - **String Tension Risk Alerts:** Real-time over-tension, octave-confusion, and rapid-pitch-rise risk warnings to help protect your strings while tuning (advisory signal guard; cannot directly measure aged string fatigue).
  > - **Virtual Guitar Stage:** Play acoustic steel, nylon, or electric guitar directly on your screen with chord strumming, metronome, chord library, and local practice recording playback.
  > - **64 Curated Short Drills & Public-Domain Pieces:** 16–83s focused fingerstyle, folk, bass groove, seventh-chord, and chord-transition drills with slow tempo, Wait Mode, section looping, and `.daishu` offline device-migration backup, plus unlimited local offline `.gp` (GP7/8), `.gp3/.gp4/.gp5`, `.musicxml`/`.mxl`, and ChordPro private score imports (stored strictly on your device).
  > - **Built-in CC0 Sound Bank:** 123 CC0-1.0 acoustic guitar, bass, and drum zones bundled offline — zero splash ads, zero `INTERNET` permission, zero sign-in required.

- **Release Notes (`4.4.2-rc1`):**
  - **Maple & Ebony Luthier Workbench + Zero-Scroll Tuner (Antigravity × Cursor Co-Review):** Replaced legacy slate/emerald chrome with a cooler charcoal ebony, ivory, nickel-silver, maple-honey, pine in-tune, and vermilion tension-arc identity (`DaishuLuthierPalette`), visually separated from `MakamTuner`; rebuilt `TunerScreen` as a zero-scroll single-screen layout with `64–72sp` height- & `fontScale`-aware hero note, oil-damped needle (`k=280, ζ=0.85`), built-in `+15c..+50c` vermilion over-tension arc with tactile wall, left-handed mirrored headstock strings/swipes, hoisted `userManuallyPaused` + `rememberSaveable` mic-denied state, bespoke Canvas vector glyphs (replacing raw emojis), and system-bar insets on full-screen dialogs; kept `SongDetailScreen` daylight paper sheet intact.
  - **First-Principles P0 + P1 Usability Overhaul:** Cold start goes directly to the Tuner with automatic microphone capture (after foreground permission) and 70 cm high-contrast string/direction cues; simplified 1-screen first-run instrument picker; daylight high-contrast paper sheet theme across practice & mixer views; Wait-Mode auto-mic with `ON_RESUME` recovery, chord-diagram mini view, and bottom chord-strum reference button; portrait-first Virtual Guitar with left-handed string mirroring and localized controls; plain-language 16s mic calibrator & settings (engineer diagnostics, JSON sign-off, and 76-clip QA exporter gated behind 5-tap version unlock).
  - **On-Device 76-Clip Audio QA Suite:** Added isolated C++ offline render path (`AudioEngineCore::resetOfflineState()`), Kotlin `AudioQaSuiteExporter`, and desktop noise-robust comparator (`tools/audio_suite_comparator.py`).
  - **Acoustic Route & Sign-Off Hardening:** Refined `AudioRouteResolver` and `AcousticFieldSignOffEngine` with `SlidingPcmWindow` stability improvements and expanded unit tests (182/182 Release unit tests passing).
  - **Builds on `4.4.1-rc1`:** 16s guided double-talk acoustic calibrator (`schema_version = 2`), device-bound RMS/latency profile, offline PAVA recalibration CLI, slash-chord bass transposition, `Capo 0–9`, fingerstyle `PLUCK` highway blocks, Wait-Mode 2-bar ramp, MusicXML 3.1 interop, atomic `.daishu` backup, and buildable `ios-bridge/Package.swift` (still 100% free with zero Play Billing SDK).

### 简体中文 (`zh-CN`)

- **应用名称：** `袋鼠调音：无广告离线调音练琴`
- **简短说明：** `无广告、离线可用，从调准吉他到弹会第一首歌。覆盖吉他、贝斯与尤克里里。`
- **完整说明：**
  > **袋鼠调音（Daishu Tuner）** — 无广告、离线可用，从调准吉他到弹会第一首歌。支持民谣吉他、古典吉他、尤克里里与四弦贝斯，无需登录即可使用。
  >
  > **核心功能（全部免费、离线可用）**
  > - **精准多乐器调音：** 支持自动识弦、手动锁弦、半音阶模式，统一 A4 基准校准（415–465 Hz）、Capo 变调夹（0–7 品）及琴头标准参考音试听；逐弦显示调音进度，全弦调准后可直接续练。
  > - **弦张力风险提醒：** 实时识别音高超限、八度误判与急拉风险并给出回松提示（基于音高信号的辅助风险提醒，无法直接测量老旧琴弦疲劳度）。
  > - **虚拟吉他演奏台：** 在手机屏幕上直接拨弦、扫弦弹奏，支持本地录音回放、节拍器与和弦指法查询。
  > - **64 首精选短练与公版曲目：** 覆盖民谣吉他、尤克里里与四弦贝斯（含 4 首原创贝斯律动练习与 2 首七和弦分解练习），支持慢速跟弹、等你模式 2 小节卡点渐快、分段循环、变调夹 `0–9` 品与日间浅色高对比谱面；支持无限量本机离线导入 `.gp`（GP7/8）、`.gp3/.gp4/.gp5`、`.musicxml`/`.mxl` 与双行词谱/ChordPro（仅存本机，不上传）。
  > - **内置 123 音区 CC0 原声采样、实琴录音复盘与 `.daishu` 离线换机备份：** 零开屏弹窗广告，支持实琴麦克风 WAV 录音对齐判分时间轴回放分享、原子校验换机恢复；14 套内置调弦 + 自定义调弦（含高张力提醒）。

---

## 4. Google Play Data Safety Form Answers (Default Offline Build)

1. **Does your app collect or share any of the required user data types?**
   - **No** (when built without `-PopsHubUrl`, `OpsTelemetryClient` neither collects nor caches nor transmits any events; all microphone audio, private tabs, and recordings stay strictly on-device).
2. **Merged APK Permissions (`aapt2 dump permissions app-release.apk`):**
   - **App-declared permissions:**
     - `android.permission.RECORD_AUDIO`: Real-time local pitch & chord analysis only; audio never leaves the device.
     - `android.permission.POST_NOTIFICATIONS`: Optional local spaced-repetition practice reminders.
     - `android.permission.VIBRATE`: Haptic feedback on string lock and tension risk alerts.
     - *(No `android.permission.INTERNET` in Release builds — verified via `aapt2 dump permissions app-release.apk`.)*
   - **Library-merged permissions (`androidx.work:work-runtime` & `androidx.core`):**
     - `android.permission.WAKE_LOCK`, `android.permission.ACCESS_NETWORK_STATE`, `android.permission.RECEIVE_BOOT_COMPLETED`, `android.permission.FOREGROUND_SERVICE`: Merged automatically by AndroidX WorkManager solely to schedule and persist local offline practice reminders across reboots (never used for background network uploads or tracking).
     - `com.daishu.tuner.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`: Standard AndroidX internal broadcast isolation permission (`signature`-level).

---

## 5. Closed Testing & Release Verification Checklist

1. Build and verify the exact frozen candidate AAB (`app-release.aab`, `versionCode 22`, `versionName 4.4.2-rc1`) with 16 KB ELF alignment and `targetSdk 36`.
2. Confirm in-app offline `assets/privacy_policy.html` renders cleanly without external requests, and configure the Play Console privacy policy URL + developer contact channel before submission.
3. Complete real-device audio verification matrix (low/mid/high-end devices, speaker, wired headset, Bluetooth, background/call/denial lifecycle).
4. If publishing under a new personal Play Console account subject to closed-testing requirements, run **12+ testers opted in continuously for 14 days** on the frozen AAB before applying for production access.

---

## 6. Verified Release Build Evidence (`4.4.2-rc1`, `versionCode 22`)

| Check Gate | Result | Evidence |
| :--- | :--- | :--- |
| Release Unit Tests | **PASS** | `182/182` passed (`33` suites, `0` failures, `0` errors, `0` skipped) via `:app:testReleaseUnitTest` |
| Signed Release APK | **PASS** | `android-app/app/build/outputs/apk/release/app-release.apk` (`10 MB`, SHA-256 `e7beb37a0b662e0942800064e02d83ce5ab1cef55c9901e5897a493e0991b96c`) |
| Signed Release AAB | **PASS** | `android-app/app/build/outputs/bundle/release/app-release.aab` (`11 MB`, SHA-256 `0c3333afd03b78e5bc9d1fd229e4c2866ef56ec53e8ba286b6256b92f9186900`) |
| Permissions (`aapt2`) | **PASS** | **ZERO `android.permission.INTERNET`**; declared: `RECORD_AUDIO`, `VIBRATE`, `POST_NOTIFICATIONS` (+ AndroidX WorkManager merged: `WAKE_LOCK`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`, `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`) |
| Badging / SDK (`aapt2`) | **PASS** | `com.daishu.tuner`, `versionCode='22'`, `versionName='4.4.2-rc1'`, `minSdkVersion='24'`, `targetSdkVersion='36'`, `compileSdkVersion='36'` |
| 16 KB ELF Alignment | **PASS** | `24` `.so` files inspected across APK & AAB via NDK 28 `llvm-readelf -l`; all `16` 64-bit (`arm64-v8a` & `x86_64`) `.so` files have `LOAD Align = 0x4000` (`failures=0`) |
| Signature (`apksigner`) | **PASS** | Verified using APK Signature Scheme v2 (`CN=Daishu Tuner, O=Daishu Studio`, cert SHA-256 `02f0fef2e48d1e8a485b0274881c91d2e0d0895efbc759f86350a5c886d3c1c8`) |
| Offline Privacy Policy | **PASS** | Bundled `assets/privacy_policy.html` reports `Version：4.4.2-rc1` with zero `http://` / `https://` URLs; synced verbatim with `docs/privacy-policy.html` |
| Telemetry Default | **PASS** | Built without `-PopsHubUrl` (`BuildConfig.OPS_HUB_URL = ""`) |
