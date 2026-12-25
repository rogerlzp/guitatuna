# MakamTuner (`com.daishu.makamtuner`) — 真琴种子乐手实测包 & 5 码外联追踪表

- **版本基线**：`v1.0.0-beta1`（`app-release.aab` 2.3 MB，已签名；5 个 P0 音频/防断弦 Bug 已于 2026-12-08 修复）
- **隐私政策**：`https://rogerlzp.github.io/guitatuna/makam-privacy-policy.html`
- **目的**：在 Google Play 正式放开 `tr-TR` 主关键词（`bağlama akort` / `koma` / `oud`）投放前，用 **3–5 位真实乐手 × 5 分钟真琴耳测** 完成最后一道物理可信度签收（避免未测先推招致永久 1★）。

---

## 一、自动化真机开源语料基准（已通过，非人工耳测签收）

数据来源：Wikimedia Commons（CC BY-SA / Public Domain），独立 Python YIN 基准提取对比 Kotlin `MicrotonalPitchEngine`（MPM/NSDF）。完整报告见 [open-audio-acoustic-evaluation-report.md](评审记录/makam-validation-kit/open-audio-acoustic-evaluation-report.md)。

| 语料队列 (`cohort`) | 样本数 | Mean Bias (c) | MAE (c) | P95 AE (c) | ±15c 命中率 | 实测关注点 |
| :--- | :---: | :---: | :---: | :---: | :---: | :--- |
| `baglama_ensemble` (`kisa_duzen`, `huseyni#1`) | 10 | `-0.61` | `1.94` | `5.91` | `100.0%` | 良好 |
| `baglama_long` (`uzun_kara`, `huseyni#1`) | 10 | `+0.37` | `0.85` | `1.63` | `100.0%` | 极佳 |
| `kanun_arabic` (`qanun_ref`, `rast#1`) | 4 | `-0.48` | `0.50` | `1.06` | `100.0%` | 极佳 |
| `kanun_turkish` (`qanun_ref`, `rast#1`) | 3 | `+0.42` | `0.52` | `1.04` | `100.0%` | 极佳 |
| `makam_ref_turkish` (`oud_turkish_std`, `hicaz#1`) | 8 | `+0.19` | `0.87` | `3.60` | `100.0%` | 极佳 |
| `oud_arabic` (`oud_arabic_std`, `rast#1`) | 3 | `-0.11` | `0.73` | `1.27` | `100.0%` | 极佳 |
| `oud_turkish` (`oud_turkish_std`, `rast#1`) | 10 | `+0.09` | `0.64` | `1.22` | `100.0%` | 极佳 |
| `makam_ref_arabic` (`oud_arabic_std`, `hicaz#1` / `rast#1`) | 23 | `+0.13` | `0.92` | `2.84` | `100.0%` | **已修复（2026-12-25）**：定位根因为 50 Hz 交流电源嗡声混入 `doubleTau` 子八度判据；上线动态基频下限 + 一阶高通抑嗡（跳过前 256 采样建立边沿）+ 3 次谐波双验后，`hicaz#1`（15 条）由 `MAE 80.39c / P95 1198.47c / 93.3%` 降至 **`MAE 0.62c / P95 2.84c / 100.0%`（0 八度跳变）**。仍需真琴耳测签收 |

---

## 二、4 项必测真琴耳测打分卡（可直接发给种子乐手）

### English Checklist（发给 `r/oud` / 国际乐手）
> Please test these 4 scenarios on a real acoustic instrument (5 min total) and reply with Pass / Issue + your phone model:
> 1. **Short-Neck Bağlama (`Kısa Sap`)**: Does `0.18mm Alt Tel (D4)` lock cleanly without jumping an octave up? When plucking `Üst Tel (A3 + Bam)`, does the Bam octave warning trigger accurately?
> 2. **Long-Neck Bağlama (`Uzun Sap` / `Misket Düzeni`)**: Are `F#3` / `A3` transitions stable with no false lock?
> 3. **Turkish Oud (`Bolahenk` low `C#2 = 69.3 Hz`) & Arabic Oud `Hicaz`**: Does low `C#2` track steadily on your phone mic (zero octave jump like +12 st)?
> 4. **Ear Consonance (`Segâh` / `Rast` vs `Karar Drone`)**: Play `Segâh` or quarter-tone `Rast` against the built-in `Karar Drone` (with headphones). Does the visual green lock match your ear?

### Türkçe Kontrol Listesi（发给土耳其 Bağlama / Ud 老师）
> Lütfen gerçek enstrümanda şu 4 testi yapıp (toplam 5 dk) Geçti / Sorun + telefon modeli olarak paylaşın:
> 1. **Kısa Sap Bağlama (`0.18mm Alt Tel Re`)**: Alt tel oktav atlamadan temiz kilitleniyor mu? Üst Bam telinde oktav uyarısı doğru çalışıyor mu?
> 2. **Uzun Sap & Misket Düzeni**: `F#3 / A3` geçişlerinde yanlış kilitlenme var mı?
> 3. **Türk Udu (`Bolahenk` kalın `Do#2 = 69.3 Hz`) & Arap Udu**: Kalın Do#2 ve Hicaz perdelerinde oktav kayması olmadan stabil ölçüm alıyor mu?
> 4. **Karar Dem Sesi (`Segâh / Rast`)**: Kulaklıkla dem sesine karşı Segâh çalındığında yeşil kilit kulağınızla uyuşuyor mu?

---

## 三、5 个免费终身兑换码外联与签收追踪表（`makam_pro_lifetime` Promo Codes）

| # | 渠道 / 目标社区 | 乐手 ID / 链接 | 主测乐器 | 兑换码发放日 | 测试 1 (Alt/Bam) | 测试 2 (Misket) | 测试 3 (Oud C#2/Hicaz) | 测试 4 (Drone 耳测) | 状态 / 反馈摘要 |
| :-: | :--- | :--- | :--- | :---: | :---: | :---: | :---: | :---: | :--- |
| 1 | `r/oud` | 待填 | Turkish Oud (`Bolahenk`) | — | ☐ | ☐ | ☐ | ☐ | 待外联 |
| 2 | `r/oud` | 待填 | Arabic Oud (`Hicaz/Rast`) | — | ☐ | ☐ | ☐ | ☐ | 待外联 |
| 3 | `r/TurkishMusic` | 待填 | Kısa Sap Bağlama (`0.18mm`) | — | ☐ | ☐ | ☐ | ☐ | 待外联 |
| 4 | YouTube 小体量 Bağlama 教师 | 待填 | Uzun Sap / Misket | — | ☐ | ☐ | ☐ | ☐ | 待外联 |
| 5 | YouTube / IG Oud 乐手（DE 侨民） | 待填 | Oud / Kanun | — | ☐ | ☐ | ☐ | ☐ | 待外联 |

---

## 四、Google Play 封闭测试 → 正式放量门禁

- 至少回收 **2 名真琴乐手完整 4 项 Pass**（尤其确认 `Arabic Oud Hicaz` 无真实八度跳变 + `0.18mm Alt Tel` 防断弦预警灵敏）；
- Play Console 预先创建 2 个 SKU：`makam_pro_yearly`（`$14.99/yr` / DE `14,99 €` / TR `₺129` 弱化 / AE·SA ≥ US）与 `makam_pro_lifetime`（`$24.99` / DE `24,99 €` / TR `₺249` 主推）；
- Fastlane 商店元数据已就绪：`makam-tuner-android/fastlane/metadata/android/{tr-TR,de-DE,en-US,ar,fa-IR}/`。
