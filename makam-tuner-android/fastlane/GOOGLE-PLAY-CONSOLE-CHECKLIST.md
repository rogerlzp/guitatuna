# MakamTuner — Google Play Console 10-Minute Submission Sheet

- **Package ID**: `com.daishu.makamtuner`
- **Publisher**: Shanghai Daishu Technology Co., Ltd. (`Daishu Studio`)
- **Support / Privacy Email**: `support@cozygridgames.com`
- **Release Track Artifact**: `makam-tuner-android/app/build/outputs/bundle/release/app-release.aab`
  - `versionCode`: `1` | `versionName`: `1.0.0-beta1` | `minSdk`: `24` | `targetSdk`: `35`
  - Size: `2.3 MB` | SHA-256: `a1408e639d64298d5d4bb69aee19751d44b5626a613b60e4221ad80ad039e17e`
- **Store Listing Assets (Ready under `fastlane/metadata/android/`)**:
  - 5 Locales: `en-US`, `tr-TR`, `de-DE`, `ar`, `fa-IR`
  - Text: `title.txt`, `short_description.txt`, `full_description.txt` (15 files)
  - Graphics: `icon.png` (`512×512`), `featureGraphic.png` (`1024×500`), `phoneScreenshots/01..04.png` (`1080×1920`) (30 verified PNGs)

---

## Pre-Submit Live URL Gate (Action Required First!)

Currently `https://rogerlzp.github.io/guitatuna/makam-privacy-policy.html` and `makam-tuner.html` return **`HTTP 404`** because recent local commits haven't been pushed and/or GitHub Pages (`main` / `/docs`) isn't turned on yet:

1. Push `guitatuna` `main` to GitHub when you are ready to publish.
2. In GitHub repo **Settings → Pages**: set **Source = Deploy from a branch**, **Branch = `main`**, **Folder = `/docs`**, and Save.
3. Confirm both return `HTTP 200` before pasting into Play Console:
   - Privacy Policy URL: `https://rogerlzp.github.io/guitatuna/makam-privacy-policy.html`
   - Landing / iOS Waitlist URL: `https://rogerlzp.github.io/guitatuna/makam-tuner.html`

---

## Step 1 — Play Billing SKUs (Verified Against `MakamEntitlementPolicy.kt`)

| SKU ID | Type | Default US Price | Regional Anchors | Notes |
| :--- | :--- | :---: | :--- | :--- |
| `makam_pro_yearly` | **Subscription** (Auto-renewing, 1 year) | `$14.99 / yr` | DE `14,99 €` · TR `₺129` (de-emphasized) · AE/SA `≥ US` | Keep base plan ID `yearly-base` or any single active base plan |
| `makam_pro_lifetime` | **In-app product** (Non-consumable one-time) | `$24.99` | DE `24,99 €` · TR `₺249` (primary push) · AE/SA `≥ US` | Primary CTA anchor |

> **Always-free core**: Short/long-neck Bağlama (`kara`, `misket`, `abdal`), `cura`, `divan`, Turkish & Arabic Oud standard tunings, `Rast`/`Uşşak`/`Hicaz`/`Hüseyni`/`Nihavend`, basic Usul rhythms, and 4-layer thin-steel safety guard remain **100% free forever**.

---

## Step 2 — Data Safety Form (Exact Answers Matching `AndroidManifest.xml`)

- **Permissions declared**: `RECORD_AUDIO`, `VIBRATE`, `INTERNET` (`allowBackup="false"`, `usesCleartextTraffic="false"`).
- **Does your app collect or share any of the required user data types?**
  - Recommended honest answer: **No** (default release builds contain zero ad SDKs, zero accounts, zero audio recording/upload, and telemetry is disabled unless an HTTPS endpoint is explicitly configured at build time).
  - *If you later enable an HTTPS telemetry endpoint in production builds*, update Data Safety to declare *App activity → App interactions* (Collected = Yes, Shared = No, Optional = Yes, Encrypted in transit = Yes).
- **Account creation / deletion**: No account creation. Local settings are erased upon uninstall or clearing app storage.

---

## Step 3 — App Content Declarations

| Section | Exact Selection |
| :--- | :--- |
| **Privacy policy** | `https://rogerlzp.github.io/guitatuna/makam-privacy-policy.html` |
| **App access** | *All functionality is available without special access* (no login needed) |
| **Ads** | *No, my app does not contain ads* |
| **Content rating (IARC)** | Category: *Utility / Tools* — answer **No** to violence, gambling, profanity, user-generated sharing → yields **Everyone / PEGI 3** |
| **Target audience** | `13–15`, `16–17`, `18+` (general musician utility; avoid selecting `<13` to skip Families Policy friction) |
| **News / COVID / Government / Financial / Health** | **No** to all |
| **App category & tags** | Category: **Music & Audio** · Tags: `Music`, `Tools` |

---

## Step 4 — 5-Locale Release Notes (`v1.0.0-beta1`, Ready to Copy-Paste)

### `en-US`
```
Initial beta release of MakamTuner:
• Single-screen walnut & brass luthier dial with 53-TET Holdrian koma & 24-TET quarter-tone precision.
• 0.18mm thin-steel Alt Tel over-tension lacquer warning arc (+15c..+50c) with haptic guard.
• Offline pitch engine tuned for Bağlama, Turkish & Arabic Oud (50 Hz hum suppression verified).
• Karar drone, Makam scale matrix, and Aksak 9/8 Usul rhythm companion.
```

### `tr-TR`
```
MakamTuner ilk beta sürümü:
• 53-TET Holdrian koma ve 24-TET çeyrek ses hassasiyetli tek ekran büyük ceviz kadran.
• 0,18 mm ince çelik alt tel için +15c..+50c kırmızı aşırı gerginlik uyarı yayı ve titreşimli koruma.
• Bağlama, Türk ve Arap Udu için çevrimdışı analiz (50 Hz şebeke uğultusu filtresi eklendi).
• Karar dem sesi, Makam perde matrisi ve Aksak 9/8 usul ritim eşlikçisi.
```

### `de-DE`
```
Erste Beta-Version von MakamTuner:
• Einbild-Luthier-Skala aus Walnuss & Messing mit 53-TET Holdrian-Koma und 24-TET Viertelton-Präzision.
• Warnbogen (+15c..+50c) mit Haptik schützt dünne 0,18-mm-Stahlsaiten vor Überspannung.
• Offline-Tonerkennung für Bağlama, türkisches & arabisches Oud (50-Hz-Brummfilter integriert).
• Karar-Drone, Makam-Skalenmatrix und Aksak-9/8-Usul-Begleiter.
```

### `ar`
```
الإصدار التجريبي الأول من MakamTuner:
• مؤشر كبير بشاشة واحدة بدقة 53-TET كوما هولدريان و24-TET ربع نغمة.
• قوس تحذير أحمر لحماية الأوتار الرفيعة (0.18مم) عند تجاوز الشد +15 سنت مع تنبيه لمسي.
• محرك كشف تردد دون إنترنت للباغلاما والعود العربي والتركي مع فلتر إزالة طنين 50Hz.
• درون القرار، مصفوفة المقامات، ومرافق إيقاع أكساق 9/8.
```

### `fa-IR`
```
اولین نسخه بتای MakamTuner:
• صفحه تک‌نمای چوب گردو و برنج با دقت 53-TET کما هولدریان و 24-TET ربع‌پرده.
• کمان هشدار سرخ (+15c تا +50c) همراه با لرزش برای محافظت از سیم نازک 0.18mm.
• موتور تشخیص فرکانس آفلاین برای باقلاما و عود ترکی و عربی با فیلتر نویز برق 50Hz.
• صدای دم قرار، ماتریس مقام‌ها و همراه ریتم آقساق 9/8.
```
