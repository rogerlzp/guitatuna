# Makam Tuner (`com.daishu.makamtuner`) — Google Play Release Pack

Target Baseline: `versionName 1.0.0-beta1` / `versionCode 1` / `targetSdk 35` / `compileSdk 35`
Package Name: `com.daishu.makamtuner`
Privacy Policy URL (GitHub Pages): `https://rogerlzp.github.io/guitatuna/makam-privacy-policy.html`

---

## 1. Distinct Differentiation vs. Daishu Tuner (Apple 4.3 / Play Spam Safe)

- Separate application ID & codebase (`makam-tuner-android/` -> `com.daishu.makamtuner`).
- Continuous-frequency microtonal MPM DSP engine supporting **Turkish 53-TET Holdrian commas (~22.64c/koma)** and **Arabic 24-TET quarter-tones (50c)** without 12-TET integer rounding.
- Course-based Bağlama UI (accurate 7-string 3+2+2 Alt/Orta/Üst courses, Tekne Boyu bowl-size → Karar selector, Solfège-first `Re (D4)` toggle, hands-free Auto-Repeat Pluck `🔁 Sürekli Çal`, 6-layer anti-string-break / wrong-peg / extreme-loose guard), Oud (Turkish Bolahenk & Arabic), Cura, Divan Sazı, Tanbur, Cümbüş, Kanun, Persian Tar, and Dombra.
- Live **Karar Tonic Drone**, **Makam Scale Intonation Trainer** (8 Makams), **Eastern Usul Düm/Tek Rhythm Metronome** (`9/8 Aksak`, `7/8 Devr-i Hindi`, `5/8`, `10/8`), and **TalkBack** live accessibility announcements.

---

## 2. Production Signing & Build Command

- Keystore: `makam-tuner-android/makam-upload.keystore` (PKCS12, RSA 2048-bit, alias `makam_release`, gitignored — back up externally!).
- Config: `makam-tuner-android/keystore.properties` (gitignored).

```bash
cd makam-tuner-android
./gradlew bundleRelease -PopsHubUrl=https://your-telemetry-host.example.com
```

Output: `makam-tuner-android/app/build/outputs/bundle/release/app-release.aab`

---

## 3. Store Listing Copy (TR / DE / EN / AR)

### Türkçe (`tr-TR` — Primary Launch Market)
- **Uygulama Adı:** `Makam Akort: Bağlama & Ud`
- **Kısa Açıklama:** `Bağlama, Ud & Kanun için 53-TET koma hassasiyetli akort ve tel kopma koruması.`
- **Tam Açıklama:**
  > **Makam Akort**, Batı 12-ton akort cihazlarının hata verdiği komaları (Segâh, Uşşak, Hicaz, Hüseyni) doğru okuyan, Bağlama ve Ud için özel geliştirilmiş profesyonel bir akort uygulamasıdır. Reklamsız ve yerel çalışır.
  >
  > - **Koma & Çeyrek Ses Motoru:** Türk müziği 53-TET Holdrian koması (22.64 cent) ve Arap 24-TET çeyrek ses desteği, ±50 cent özel koma kaydırma.
  > - **Bağlama Dostu Arayüz:** Tekne boyuna göre (38–42cm) güvenli Karar seçimi, solfej öncelikli (`Re / Sol / La`) görünüm, gerçek 7 telli (3+2+2) tel grubu ve eller serbest **Sürekli Çal** modu.
  > - **6 Katmanlı Tel Kopma Koruması:** 0.18mm ince çelik tel aşırı gerilim uyarısı, yeni tel modu, bam teli (±12 yt) oktav karışması, yanlış burgu uyarısı ve aşırı gevşek tel kontrolü.
  > - **Makam, Dem Sesi & Usul Metronomu:** Rast/Uşşak, 9/8 Aksak ve temel akortlar ücretsiz; Pro ile 15 düzen (Cura, Divan, Misket, Tanbur, Kanun, Tar), 8 makam ve 5/8·7/8·10/8 usuller açılır.

### Deutsch (`de-DE` — Tier-1 Diaspora Market)
- **App-Name:** `Makam Stimmgerät: Bağlama & Oud`
- **Kurzbeschreibung:** `Mikrotonales Stimmgerät (53-TET Koma & 24-TET) mit Saitenriss-Schutz. Werbefrei.`

### English (`en-US`)
- **App Name:** `Makam Tuner: Bağlama & Oud`
- **Short Description:** `Microtonal 53-TET comma & 24-TET tuner for Bağlama & Oud with string-break guard.`

### العربية (`ar`)
- **اسم التطبيق:** `موالف المقامات: عود وباغلاما`
- **وصف قصير:** `موالف ربع تون ومقامات للعود والباغلاما مع حماية من قطع الأوتار وبدون إعلانات.`

---

## 4. Play Console Monetization SKUs

| SKU (`Product ID`) | Type | Recommended Price |
|---|---|---|
| `makam_pro_yearly` | **Subscription** (1 Year) | `$14.99 / yr` (TR localized: `₺129 / yr`, DE: `14,99 € / yr`) |
| `makam_pro_lifetime` | **In-app product** (One-time) | `$24.99` (TR localized: `₺249`, DE: `24,99 €`) |

---

## 5. Mandatory Pre-Production Musician QA Checklist (Report 06 §4.2)

Before promoting out of Closed Testing to Production, verify on real physical instruments (synthetic unit tests already verify ±2.5c DSP accuracy, but real acoustic harmonics & Bam companion strings require human ear QA):
1. **Short-Neck Bağlama (`Kısa Sap`)**: Verify 0.18mm `Alt Tel (D4)` locks cleanly without jumping to octave harmonic, and `Üst Tel (A3 + Bam)` triggers Bam confusion warning cleanly when companion octave dominates.
2. **Long-Neck Bağlama (`Uzun Sap`) & `Misket Düzeni`**: Verify `F#3` / `A3` transitions without false lock.
3. **Turkish Oud (`Bolahenk` low `C#2 = 69.3 Hz`)**: Verify low `C#2` tracking stability on phone speaker/mic.
4. **Turkish Segâh & Arabic Rast quarter-tone**: Pluck/play Segâh against the `Karar Drone` and confirm both visual lock and ear consonance.
