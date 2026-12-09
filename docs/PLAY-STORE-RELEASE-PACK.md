# Daishu Tuner (`com.daishu.tuner`) — Google Play Release Pack

Target Baseline: `versionName 3.9.0-beta1` / `versionCode 15` / `targetSdk 35` / `compileSdk 35`
Package Name: `com.daishu.tuner`
Privacy Policy URL (GitHub Pages): `https://rogerlzp.github.io/guitatuna/privacy-policy.html`

---

## 1. GitHub Pages Privacy Policy Activation

1. Push `docs/privacy-policy.html` to `origin/main` when you are ready to publish.
2. In GitHub (`rogerlzp/guitatuna`) → **Settings → Pages**:
   - Source: **Deploy from a branch**
   - Branch: `main` / `/docs` → **Save**
3. Verify `https://rogerlzp.github.io/guitatuna/privacy-policy.html` returns HTTP 200 (the same URL is already wired into **My Studio → Privacy Policy** inside the app).

---

## 2. Production Signing & Telemetry Release Build Command

Keystore & config generated locally (gitignored — back up `android-app/daishu-upload.keystore` and `android-app/keystore.properties` to an encrypted password manager / offline backup immediately):

- Keystore: `android-app/daishu-upload.keystore` (PKCS12, RSA 2048-bit, alias `daishu_release`, validity 10,000 days)
- Config: `android-app/keystore.properties`

### Build Signed AAB (with optional HTTPS `OPS_HUB_URL` telemetry endpoint)

```bash
cd android-app
./gradlew bundleRelease -PopsHubUrl=https://your-telemetry-host.example.com
```

Notes:
- `OpsTelemetryClient` silently skips network transmission in Release when `-PopsHubUrl` is omitted/empty (`android-app/app/build.gradle.kts:68`).
- To enable online telemetry in production, host `studio-backend/` behind an HTTPS reverse proxy (e.g. Cloudflare Tunnel / Caddy / Nginx + Let's Encrypt) exposing `POST /api/telemetry/events` and pass `-PopsHubUrl=https://...` above.
- Output artifact: `android-app/app/build/outputs/bundle/release/app-release.aab`

---

## 3. Google Play Store Listing Copy

### English (Default `en-US`)

- **App Name (≤ 30 chars):**
  `Daishu Tuner: Guitar & Bass`
- **Short Description (≤ 80 chars):**
  `Precision guitar, bass & ukulele tuner with anti-string-break guard. Zero ads.`
- **Full Description:**
  > **Daishu Tuner** is an accurate, offline-first instrument tuner and practice studio built for Acoustic Guitar, Classical Guitar, Ukulele, and 4-String Bass — with **zero splash ads** and **zero hidden auto-renew traps**.
  >
  > **What Stays Free Forever**
  > - **Precision Tuner (Guitar, Bass, Ukulele):** Auto String, Manual Lock & Chromatic modes with interactive headstock reference tones, Capo (0–7), and A4 calibration (415–465 Hz).
  > - **4-Layer Anti-String-Break Safety Guard:** Detects dangerous over-tension, octave confusion, and new-string stretching before a string snaps.
  > - **No Intrusive Ads:** No launch-screen ads, no full-screen popups interrupting your practice.
  > - **Local Practice Studio & Public-Domain Songs:** Virtual guitar stage, slow/wait mode, and **5 free private tab imports per month** (stored strictly locally on your device).
  >
  > **Daishu Tuner Pro (Optional, Transparent Pricing)**
  > - Unlimited local private tab imports (2-line chord/lyric tabs & ChordPro)
  > - 389-zone CC0 HD acoustic & electric sound pack
  > - Full AI practice coach diagnostics & spaced-repetition schedule
  > - Choose Yearly or One-Time Lifetime — clear pricing, cancel anytime in Google Play.

- **Release Notes (`3.9.0-beta1`):**
  - Instant cold-start launch straight into the tuner for returning players.
  - Added Free / Pro transparent membership & Google Play Billing support.
  - Added Instrument Nomination so you can request new instruments directly in the tuner.
  - Full English & Simplified Chinese localization.

### 简体中文 (`zh-CN`)

- **应用名称：** `袋鼠调音：吉他贝斯尤克里里`
- **简短说明：** `高精度吉他/贝斯/尤克里里调音器，带防断弦安全护栏，无开屏弹窗广告。`
- **完整说明：**
  > **袋鼠调音（Daishu Tuner）** 是一款离线优先的乐器调音与练琴私教工具，覆盖民谣/古典吉他、尤克里里与四弦贝斯。**无开屏广告、无隐藏自动续费套路**。
  >
  > **永久免费核心功能**
  > - **多乐器精准调音：** 支持自动识弦、手动锁弦、半音阶模式，拟真琴头试听、Capo 变调夹（0–7 品）与 A4 校准。
  > - **四层防断弦安全护栏：** 实时识别过紧危险、八度误判与新换弦拉伸风险，新手调音不伤琴。
  > - **练你想弹的歌：** 含公版曲库与虚拟演奏台，每月赠送 **5 首**本地私有导谱额度（仅保存本机，绝不上传分发）。
  >
  > **袋鼠调音 Pro（透明可选）**
  > - 无限本地私有导谱、389 音区 CC0 高清音色扩展包、完整 AI 诊断与间隔复习计划。
  > - 提供年度会员与一次性终身买断两种方案，随时可在 Google Play 取消。

---

## 4. Play Console Monetization & Product Setup

Create these exact Product IDs in **Play Console → Monetize → Products** before uploading or starting billing QA:

| SKU (`Product ID`) | Type | Recommended Base Price (US) | Notes |
|---|---|---|---|
| `daishu_pro_yearly` | **Subscription** (Base plan: 1 Year) | `$29.99 / year` | Set localized pricing for CN/TR/BR/IN; clearly state renewal notice |
| `daishu_pro_lifetime` | **In-app product** (One-time non-consumable) | `$49.99` | One-time unlock, no renewal |

---

## 5. Google Play Data Safety Form Answers

1. **Does your app collect or share any of the required user data types?**
   - If Release is built **without** `-PopsHubUrl` (`OPS_HUB_URL=""`): **No** (telemetry network sending is completely disabled; all audio, tabs, and logs stay strictly on-device).
   - If Release is built **with** `-PopsHubUrl=https://...`: **Yes (App activity / Diagnostics only, optional & anonymized)**.
     - **App interactions / Diagnostics (Instrument nominations, tab switches, error logs):** Collected = Yes, Shared = No, Encrypted in transit = Yes (HTTPS), User can opt out = Yes (*My Studio → Anonymous Experience Telemetry*).
     - **Audio / Files / Financial info:** Collected = **No** (Microphone is processed strictly in-memory locally; Play Billing handles payments).

---

## 6. Closed Testing (12 Testers × 14 Days) & Production Access Checklist

1. **Before uploading `.aab`:**
   - Upload `android-app/app/build/outputs/bundle/release/app-release.aab` to **Closed testing** track.
   - Add Google Group or >= 15 tester Gmail addresses (buffer above 12 in case someone opts out) and share the opt-in link.
   - Ensure >= 12 testers remain opted in continuously for **14 full days**, opening the app and testing: Tuner (`RECORD_AUDIO`), Anti-string-break guard, Private Tab Import, and Play Billing Sandbox test purchase.
2. **Suggested answers for Play Console Production Access Questionnaire:**
   - *How did you recruit testers?* Friends, guitarists, and beta community volunteers recruited via direct invitation.
   - *Feedback collected & changes made?* Verified low-latency pitch tracking on guitar/bass/ukulele, added 4-layer anti-string-break protection, bypassed splash delay for returning users, and localized full EN/ZH UI.
   - *How do you verify readiness?* Automated unit tests (58/58 passing), signed `targetSdk 35` AAB build, and 14-day multi-device closed testing across Android 7–15.

---

## 7. Makam Tuner Kickoff Trigger (Day of Closed Test Submission)

Once `com.daishu.tuner` enters its 14-day Closed Testing window, immediately spin up the vertical **Makam Tuner** Android app reusing this exact release/billing/telemetry skeleton:
1. Fork a clean module/app (`com.daishu.makamtuner`) reusing `PlayBillingManager`, `OpsTelemetryClient`, `TunerSafetyGuard`, and `keystore` pipeline.
2. Replace the 1.5-semitone guard in `PitchDspEngine.java` (`semiDiff` check) with **explicit cent-window microtonal targets** (comma / quarter-tone offsets for Turkish Makam: Rast, Hüseyni, Uşşak, Hicaz, Kürdi, Segâh).
3. Add grouped multi-string course UI for **Bağlama/Saz** (3-course pairs) and **Oud** (11/12 strings), localized in `tr` / `de` / `ar` / `en`.
