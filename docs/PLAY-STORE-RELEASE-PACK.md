# Daishu Tuner (`com.daishu.tuner`) — Google Play Release Pack (4.1.0-rc1)

- **Target Baseline:** `versionName 4.1.0-rc1` / `versionCode 17` / `targetSdk 36` / `compileSdk 36` / `NDK 28.2.13676358` (16 KB ELF page-size compliant)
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
  > - **Precision Multi-Instrument Tuner:** Acoustic Guitar, Classical Guitar, Ukulele, and 4-String Bass with Auto String, Manual Lock, and Chromatic modes, unified A4 calibration (415–465 Hz), Capo (0–7), and interactive headstock reference tones.
  > - **String Tension Risk Alerts:** Real-time over-tension, octave-confusion, and rapid-pitch-rise risk warnings to help protect your strings while tuning (advisory signal guard; cannot directly measure aged string fatigue).
  > - **Virtual Guitar Stage:** Play acoustic steel, nylon, or electric guitar directly on your screen with chord strumming, metronome, chord library, and local practice recording playback.
  > - **58 Curated Short Drills & Public-Domain Pieces:** 16–83s (16.7–83.1s) focused fingerstyle, folk, and chord-transition drills with slow tempo, Wait Mode, and section looping, plus unlimited local private chord/lyric sheet imports (stored strictly on your device).
  > - **Built-in CC0 Sound Bank:** 123 CC0-1.0 acoustic guitar, bass, and drum zones bundled offline — zero splash ads, zero tracking in default offline mode, zero sign-in required.

- **Release Notes (`4.1.0-rc1`):**
  - Unified A4/Capo pitch calibration across display, detection, and reference tone playback.
  - Full-string completion progress (`6/6` / `4/4`) with beginner next-string guidance and post-tuning practice continuation.
  - Android 16 (`targetSdk 36`) and 16 KB memory page-size native library compatibility.
  - Streamlined 4-tab layout with Today's Practice recommendations, unlimited offline private chord/lyric imports, calibrated GCNN2 chord safeguard + 8-tap FIR AEC, and conservative soft-degradation echo UX.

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
  > - **58 首精选短练与公版曲目：** 16–83 秒（16.7–83.1 秒）短练习、指弹曲与和弦转换练习，支持慢速跟弹、等你模式与分段循环；支持无限量本机私有双行词谱/ChordPro 导入（仅存本机，不上传）。
  > - **内置 123 音区 CC0 原声采样：** 零开屏弹窗广告，离线版不采集、不缓存、不上报体验统计。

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

1. Build and verify the exact frozen candidate AAB (`app-release.aab`, `versionCode 17`, `versionName 4.1.0-rc1`) with 16 KB ELF alignment and `targetSdk 36`.
2. Confirm in-app offline `assets/privacy_policy.html` renders cleanly without external requests, and configure the Play Console privacy policy URL + developer contact channel before submission.
3. Complete real-device audio verification matrix (low/mid/high-end devices, speaker, wired headset, Bluetooth, background/call/denial lifecycle).
4. If publishing under a new personal Play Console account subject to closed-testing requirements, run **12+ testers opted in continuously for 14 days** on the frozen AAB before applying for production access.
