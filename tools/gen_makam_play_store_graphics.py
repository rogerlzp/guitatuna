#!/usr/bin/env python3
"""
Generate all 30 localized Google Play Store graphics for MakamTuner
(5 locales x [512x512 icon, 1024x500 featureGraphic, 4x 1080x1920 phoneScreenshots])
directly into makam-tuner-android/fastlane/metadata/android/<locale>/images/.

Design system: Luthier Walnut (#1A100A / #2A1910), Parchment (#F3E6CA),
Turned Brass (#C9A24D / #DFBF73), Anatolian Jade (#2F9E77), Lacquer (#C23B2B).
Zero raw emojis, zero AI slop gradients, proper RTL for ar & fa-IR.
"""
from __future__ import annotations

import html
import struct
from pathlib import Path
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parent.parent
META_ROOT = ROOT / "makam-tuner-android" / "fastlane" / "metadata" / "android"
CHROME_PATH = "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"

LOCALES: dict[str, dict] = {
    "en-US": {
        "dir": "ltr",
        "font": "'Georgia', 'Times New Roman', serif",
        "sans": "-apple-system, BlinkMacSystemFont, 'SF Pro Text', 'Helvetica Neue', sans-serif",
        "brand": "MakamTuner",
        "tagline": "Microtonal Bağlama & Oud Tuner",
        "feat_title": "Tune Every Koma.\nProtect Every String.",
        "feat_sub": "53-TET Holdrian Koma · 24-TET Quarter-Tone · 0.18mm Guard",
        "badge": "OFFLINE LUTHIER DIAL",
        "s1_kicker": "53-TET · 0.4 CENT PRECISION",
        "s1_title": "Single-Screen Luthier Dial",
        "s1_sub": "Readable at 80 cm on your music stand. Zero clutter.",
        "s1_status": "LOCKED · IN TUNE",
        "s1_note": "La",
        "s1_en": "A3 · 220.0 Hz",
        "s1_koma": "0.0 Koma",
        "s1_preset": "Kısa Sap Bağlama · Kara Düzen",
        "s2_kicker": "0.18MM STEEL STRING GUARD",
        "s2_title": "Stop Snapping Alt Tel",
        "s2_sub": "Lacquer warning arc triggers above +15c before over-tension.",
        "s2_status": "CAUTION · OVER-TENSION",
        "s2_alert": "Reduce peg tension · +22c above target D4",
        "s2_string": "Alt Tel (0.18mm) · D4",
        "s3_kicker": "MAKAM & KARAR DRONE",
        "s3_title": "Hicaz, Rast & Hüseyni",
        "s3_sub": "Practice pure microtonal intervals against a warm Karar drone.",
        "s3_drone": "Karar Drone Active · A3",
        "s3_matrix_lbl": "53-TET KOMA DEGREES",
        "s4_kicker": "USUL RHYTHM COMPANION",
        "s4_title": "Aksak 9/8 & Odd Meters",
        "s4_sub": "Authentic Düm / Tek / Ka accents with tactile beat ring.",
        "s4_usul": "Aksak 9/8",
        "s4_pattern": "2 + 2 + 2 + 3",
        "s4_bpm": "116 BPM",
        "tabs": ["Tuner", "Makam", "Usul", "Play"],
    },
    "tr-TR": {
        "dir": "ltr",
        "font": "'Georgia', 'Times New Roman', serif",
        "sans": "-apple-system, BlinkMacSystemFont, 'SF Pro Text', 'Helvetica Neue', sans-serif",
        "brand": "MakamTuner",
        "tagline": "Bağlama, Ud & Kanun Akort Cihazı",
        "feat_title": "Her Komayı Yakala.\nHer Teli Koru.",
        "feat_sub": "53-TET Holdrian Koma · 24-TET Çeyrek Ses · 0.18mm Koruma",
        "badge": "ÇEVRİMDIŞI LUTYECİ KADRAJI",
        "s1_kicker": "53-TET · 0,4 SENT HASSASİYET",
        "s1_title": "Tek Ekran Büyük Kadran",
        "s1_sub": "Nota sehpasında 80 cm uzaktan net okuma. Sıfır karmaşa.",
        "s1_status": "KİLİTLENDİ · TAM AKORT",
        "s1_note": "La",
        "s1_en": "A3 · 220,0 Hz",
        "s1_koma": "0,0 Koma",
        "s1_preset": "Kısa Sap Bağlama · Kara Düzen",
        "s2_kicker": "0,18MM ÇELİK TEL KORUMASI",
        "s2_title": "Alt Tel Kopmasına Son",
        "s2_sub": "+15c üzerinde kırmızı uyarı yayı aşırı gerginliği anında bildirir.",
        "s2_status": "DİKKAT · AŞIRI GERGİN",
        "s2_alert": "Burgudan gevşet · Hedef Re4'ün +22c üzerinde",
        "s2_string": "Alt Tel (0,18mm) · Re4",
        "s3_kicker": "MAKAM & KARAR DEM SESİ",
        "s3_title": "Hicaz, Rast ve Hüseyni",
        "s3_sub": "Sıcak karar dem sesine karşı gerçek komalı aralıkları çalışın.",
        "s3_drone": "Karar Dem Açık · La3",
        "s3_matrix_lbl": "53-TET KOMA PERDELERİ",
        "s4_kicker": "USUL RİTİM EŞLİKÇİSİ",
        "s4_title": "Aksak 9/8 ve Türk Usulleri",
        "s4_sub": "Doğal Düm / Tek / Ka vurgularıyla canlı vuruş halkası.",
        "s4_usul": "Aksak 9/8",
        "s4_pattern": "2 + 2 + 2 + 3",
        "s4_bpm": "116 BPM",
        "tabs": ["Akort", "Makam", "Usul", "Çal"],
    },
    "de-DE": {
        "dir": "ltr",
        "font": "'Georgia', 'Times New Roman', serif",
        "sans": "-apple-system, BlinkMacSystemFont, 'SF Pro Text', 'Helvetica Neue', sans-serif",
        "brand": "MakamTuner",
        "tagline": "Mikrotonales Bağlama & Oud Stimmgerät",
        "feat_title": "Jedes Koma exakt.\nJede Saite geschützt.",
        "feat_sub": "53-TET Holdrian Koma · 24-TET Viertelton · 0,18mm Schutz",
        "badge": "OFFLINE LUTHIER-SKALA",
        "s1_kicker": "53-TET · 0,4 CENT PRÄZISION",
        "s1_title": "Einbild-Luthier-Skala",
        "s1_sub": "Auf 80 cm am Notenständer lesbar. Ohne Ablenkung.",
        "s1_status": "EINGERASTET · SAUBER",
        "s1_note": "La",
        "s1_en": "A3 · 220,0 Hz",
        "s1_koma": "0,0 Koma",
        "s1_preset": "Kısa Sap Bağlama · Kara Düzen",
        "s2_kicker": "0,18MM SAITEN-SCHUTZ",
        "s2_title": "Kein Reißen der Alt Tel",
        "s2_sub": "Der rote Warnbogen warnt ab +15c vor Überspannung.",
        "s2_status": "WARNUNG · ZU HOCH",
        "s2_alert": "Wirbel lösen · +22c über Zielton D4",
        "s2_string": "Alt Tel (0,18mm) · D4",
        "s3_kicker": "MAKAM & KARAR-DRONE",
        "s3_title": "Hicaz, Rast & Hüseyni",
        "s3_sub": "Üben Sie reine mikrotonale Intervalle zum warmen Bordunton.",
        "s3_drone": "Karar-Drone aktiv · A3",
        "s3_matrix_lbl": "53-TET KOMA-STUFEN",
        "s4_kicker": "USUL-RHYTHMUSBEGLEITER",
        "s4_title": "Aksak 9/8 & Ungerade Takte",
        "s4_sub": "Authentische Düm / Tek / Ka Akzente im klaren Taktring.",
        "s4_usul": "Aksak 9/8",
        "s4_pattern": "2 + 2 + 2 + 3",
        "s4_bpm": "116 BPM",
        "tabs": ["Stimmen", "Makam", "Usul", "Üben"],
    },
    "ar": {
        "dir": "rtl",
        "font": "'Geeza Pro', 'Tahoma', 'Arial', sans-serif",
        "sans": "'Geeza Pro', 'Tahoma', 'Arial', sans-serif",
        "brand": "MakamTuner",
        "tagline": "موالف العود والباغلاما والقانون الدقيق",
        "feat_title": "اضبط كل كوما بدقة.\nواحمِ كل وتر.",
        "feat_sub": "53-TET كوما هولدريان · 24-TET ربع نغمة · حماية 0.18مم",
        "badge": "مؤشر خشب الجوز دون إنترنت",
        "s1_kicker": "53-TET · دقة 0.4 سنت",
        "s1_title": "مؤشر كبير بشاشة واحدة",
        "s1_sub": "واضح من مسافة 80 سم على حامل النوتة دون تشتيت.",
        "s1_status": "مضبوط تماماً",
        "s1_note": "لا",
        "s1_en": "A3 · 220.0 Hz",
        "s1_koma": "0.0 كوما",
        "s1_preset": "عود عربي · دوزان قياسي",
        "s2_kicker": "حماية الوتر الرفيع 0.18مم",
        "s2_title": "تجنب انقطاع الوتر",
        "s2_sub": "قوس تحذير أحمر ينبهك عند تجاوز الشد +15 سنت.",
        "s2_status": "تحذير · شد مرتفع",
        "s2_alert": "أرخِ المفتاح قليلاً · أعلى بـ +22c من D4",
        "s2_string": "وتر رفيع (0.18مم) · D4",
        "s3_kicker": "مقامات ودرون القرار",
        "s3_title": "حجاز، راست وحسيني",
        "s3_sub": "تدرّب على الأبعاد ربع النغمية مع نغمة القرار الدافئة.",
        "s3_drone": "درون القرار يعمل · A3",
        "s3_matrix_lbl": "درجات الكوما 53-TET",
        "s4_kicker": "مرافق الإيقاع والأصول",
        "s4_title": "أكساق 9/8 والإيقاعات الشرقية",
        "s4_sub": "دقات دم / تك / كا واضحة على حلقة إيقاعية متزنة.",
        "s4_usul": "أكساق 9/8",
        "s4_pattern": "2 + 2 + 2 + 3",
        "s4_bpm": "116 نبضة",
        "tabs": ["ضبط", "مقام", "إيقاع", "عزف"],
    },
    "fa-IR": {
        "dir": "rtl",
        "font": "'Geeza Pro', 'Tahoma', 'Arial', sans-serif",
        "sans": "'Geeza Pro', 'Tahoma', 'Arial', sans-serif",
        "brand": "MakamTuner",
        "tagline": "تیونر دقیق ربع‌پرده عود، باقلاما و قانون",
        "feat_title": "هر کما را دقیق کوک کن.\nهر سیم را حفظ کن.",
        "feat_sub": "53-TET کما هولدریان · 24-TET ربع‌پرده · محافظ سیم 0.18mm",
        "badge": "صفحه چوب گردو آفلاین",
        "s1_kicker": "53-TET · دقت 0.4 سنت",
        "s1_title": "صفحه تک‌نمای سازسازان",
        "s1_sub": "خوانا از فاصله 80 سانتی‌متر روی پایه نت بدون شلوغی.",
        "s1_status": "قفل شد · کوک دقیق",
        "s1_note": "لا",
        "s1_en": "A3 · 220.0 Hz",
        "s1_koma": "0.0 کما",
        "s1_preset": "باقلاما کوتاه · کوک قره",
        "s2_kicker": "محافظ سیم فولادی 0.18mm",
        "s2_title": "جلوگیری از پاره شدن سیم",
        "s2_sub": "کمان هشدار سرخ بالاتر از +15c پیش از فشار زیاد.",
        "s2_status": "هشدار · کشش بالا",
        "s2_alert": "گوشی را کمی شل کن · +22c بالاتر از D4",
        "s2_string": "سیم پایین (0.18mm) · D4",
        "s3_kicker": "مقام و صدای دم قرار",
        "s3_title": "حجاز، راست و حسینی",
        "s3_sub": "تمرین فواصل ربع‌پرده اصیل همراه با دم قرار گرم.",
        "s3_drone": "دم قرار فعال · A3",
        "s3_matrix_lbl": "درجات کما 53-TET",
        "s4_kicker": "همراه ریتم و اصول",
        "s4_title": "آقساق 9/8 و ریتم‌های لنگ",
        "s4_sub": "ضربه‌های اصیل دم / تک / کا روی حلقه ضرب.",
        "s4_usul": "آقساق 9/8",
        "s4_pattern": "2 + 2 + 2 + 3",
        "s4_bpm": "116 ضرب",
        "tabs": ["کوک", "مقام", "اصول", "تمرین"],
    },
}


def rosette_svg(size: int) -> str:
    return f"""
    <svg width="{size}" height="{size}" viewBox="0 0 108 108" xmlns="http://www.w3.org/2000/svg">
      <rect width="108" height="108" fill="#1A100A"/>
      <circle cx="54" cy="54" r="37" fill="#2A1910" stroke="#C9A24D" stroke-width="2.4"/>
      <circle cx="54" cy="54" r="31" fill="none" stroke="#8F6E2E" stroke-width="1"/>
      <path d="M68,26.5 A30.5,30.5 0 0,1 82.5,44" fill="none" stroke="#C23B2B" stroke-width="2.8" stroke-linecap="round"/>
      <path d="M30,45 L35,47.5 M38,33 L42,38 M70,33 L66,38" fill="none" stroke="#F3E6CA" stroke-width="1.8" stroke-linecap="round"/>
      <polygon points="54,23.5 58,29.5 54,35.5 50,29.5" fill="#2F9E77"/>
      <line x1="54" y1="69" x2="54" y2="36" stroke="#DFBF73" stroke-width="3.2" stroke-linecap="round"/>
      <circle cx="54" cy="69" r="5.5" fill="#C9A24D"/>
      <circle cx="54" cy="69" r="2.4" fill="#1A100A"/>
      <path d="M34,76 Q44,70 54,76 T74,76" fill="none" stroke="#F3E6CA" stroke-width="2" stroke-linecap="round"/>
    </svg>"""


def dial_svg(angle_deg: float, accent: str, note: str, sub: str, koma: str, status: str, font: str, sans: str, danger: bool = False, size: int = 780) -> str:
    return f"""
    <svg width="{size}" height="{size}" viewBox="0 0 420 420" xmlns="http://www.w3.org/2000/svg">
      <defs>
        <radialGradient id="walnutDial" cx="50%" cy="42%" r="58%">
          <stop offset="0%" stop-color="#352014"/>
          <stop offset="72%" stop-color="#22140C"/>
          <stop offset="100%" stop-color="#160D08"/>
        </radialGradient>
      </defs>
      <circle cx="210" cy="210" r="196" fill="url(#walnutDial)" stroke="#C9A24D" stroke-width="3"/>
      <circle cx="210" cy="210" r="181" fill="none" stroke="rgba(201,162,77,0.28)" stroke-width="1.2"/>
      <!-- Scale arc -->
      <path d="M74,230 A138,138 0 0,1 346,230" fill="none" stroke="rgba(243,230,202,0.16)" stroke-width="10" stroke-linecap="round"/>
      <!-- +15c..+50c lacquer warning arc -->
      <path d="M254,79 A138,138 0 0,1 346,230" fill="none" stroke="#C23B2B" stroke-width="{13 if danger else 9}" stroke-linecap="round" opacity="{1.0 if danger else 0.78}"/>
      <!-- Green zero window -->
      <path d="M194,73 A138,138 0 0,1 226,73" fill="none" stroke="#2F9E77" stroke-width="11" stroke-linecap="round"/>
      <!-- Fine ticks -->
      <g stroke="#F3E6CA" stroke-linecap="round">
        <line x1="210" y1="54" x2="210" y2="69" stroke="#2F9E77" stroke-width="3"/>
        <line x1="168" y1="60" x2="171" y2="72" stroke-width="1.6" opacity="0.6"/>
        <line x1="129" y1="77" x2="136" y2="88" stroke-width="1.6" opacity="0.6"/>
        <line x1="97" y1="104" x2="106" y2="113" stroke-width="1.6" opacity="0.6"/>
        <line x1="74" y1="140" x2="85" y2="146" stroke-width="1.6" opacity="0.6"/>
        <line x1="252" y1="60" x2="249" y2="72" stroke="#E07862" stroke-width="1.8"/>
        <line x1="291" y1="77" x2="284" y2="88" stroke="#E07862" stroke-width="1.8"/>
        <line x1="323" y1="104" x2="314" y2="113" stroke="#E07862" stroke-width="1.8"/>
        <line x1="346" y1="140" x2="335" y2="146" stroke="#E07862" stroke-width="1.8"/>
      </g>
      <!-- Labels -->
      <text x="210" y="148" text-anchor="middle" direction="ltr" fill="{accent}" font-family="{sans}" font-size="13" font-weight="700" letter-spacing="1.6">{html.escape(status)}</text>
      <text x="210" y="232" text-anchor="middle" fill="#F3E6CA" font-family="{font}" font-size="88" font-weight="700">{html.escape(note)}</text>
      <text x="210" y="274" text-anchor="middle" direction="ltr" fill="#DFBF73" font-family="{sans}" font-size="22" font-weight="700">{html.escape(sub)}</text>
      <text x="210" y="306" text-anchor="middle" fill="#C9B997" font-family="{sans}" font-size="17" font-weight="600">{html.escape(koma)}</text>
      <!-- Turned brass needle -->
      <g transform="rotate({angle_deg}, 210, 210)">
        <line x1="210" y1="112" x2="210" y2="70" stroke="{'#F06E58' if danger else '#DFBF73'}" stroke-width="4.5" stroke-linecap="round"/>
        <polygon points="210,58 216,74 204,74" fill="{'#C23B2B' if danger else '#2F9E77'}"/>
      </g>
    </svg>"""


def base_page(w: int, h: int, d: dict, body: str) -> str:
    return f"""<!DOCTYPE html>
<html lang="en" dir="{d['dir']}">
<head>
<meta charset="UTF-8"/>
<style>
  * {{ box-sizing: border-box; margin: 0; padding: 0; }}
  html, body {{
    width: {w}px; height: {h}px; overflow: hidden;
    background: radial-gradient(circle at 50% 18%, #2E1B11 0%, #1A100A 56%, #120A06 100%);
    color: #F3E6CA;
    font-family: {d['sans']};
    -webkit-font-smoothing: antialiased;
  }}
  .serif {{ font-family: {d['font']}; }}
  .brass {{ color: #C9A24D; }}
  .jade {{ color: #2F9E77; }}
  .lacquer {{ color: #E07862; }}
</style>
</head>
<body>{body}</body>
</html>"""


def render_feature_html(d: dict) -> str:
    title_html = "<br/>".join(html.escape(x) for x in d["feat_title"].split("\n"))
    is_rtl = d["dir"] == "rtl"
    pad_side = "padding: 36px 52px 36px 18px;" if is_rtl else "padding: 36px 18px 36px 52px;"
    body = f"""
    <div style="width:1024px;height:500px;display:flex;align-items:center;justify-content:space-between;position:relative;border:2px solid rgba(201,162,77,0.28);overflow:hidden;">
      <div style="flex:1;min-width:0;{pad_side}display:flex;flex-direction:column;justify-content:center;gap:18px;">
        <div style="display:inline-flex;align-items:center;gap:10px;width:fit-content;padding:6px 14px;border:1px solid rgba(201,162,77,0.45);border-radius:999px;background:rgba(42,25,16,0.9);font-size:12px;font-weight:700;letter-spacing:{'0' if is_rtl else '0.12em'};color:#DFBF73;white-space:nowrap;">
          <span style="width:7px;height:7px;border-radius:50%;background:#2F9E77;display:inline-block;"></span>
          {html.escape(d['badge'])}
        </div>
        <div class="serif" style="font-size:{'42px' if is_rtl else '44px'};font-weight:700;line-height:{'1.32' if is_rtl else '1.14'};color:#F3E6CA;">
          {title_html}
        </div>
        <div style="font-size:17px;color:#C9B997;line-height:1.45;unicode-bidi:plaintext;">
          {html.escape(d['feat_sub']).replace('53-TET', '<span dir="ltr" style="unicode-bidi:isolate;">53-TET</span>').replace('24-TET', '<span dir="ltr" style="unicode-bidi:isolate;">24-TET</span>').replace('0.18mm', '<span dir="ltr" style="unicode-bidi:isolate;">0.18mm</span>').replace('0,18mm', '<span dir="ltr" style="unicode-bidi:isolate;">0,18mm</span>')}
        </div>
        <div style="display:flex;align-items:center;gap:12px;margin-top:8px;">
          <div style="width:44px;height:44px;border-radius:10px;overflow:hidden;border:1.5px solid #C9A24D;flex-shrink:0;">{rosette_svg(42)}</div>
          <div>
            <div class="serif" style="font-size:20px;font-weight:700;color:#F3E6CA;">{html.escape(d['brand'])}</div>
            <div style="font-size:13px;color:#C9A24D;">{html.escape(d['tagline'])}</div>
          </div>
        </div>
      </div>
      <div style="flex:0 0 436px;width:436px;height:436px;display:flex;align-items:center;justify-content:center;padding:0 24px;">
        {dial_svg(0.5, '#2F9E77', d['s1_note'], '+0.4c', d['s1_koma'], '53-TET', d['font'], d['sans'], False, size=390)}
      </div>
    </div>"""
    return base_page(1024, 500, d, body)


def screenshot_shell(d: dict, kicker: str, title: str, sub: str, inner: str, active_tab: int) -> str:
    tabs_html = "".join(
        f'<div style="flex:1;text-align:center;padding:18px 0;border-top:3px solid {"#C9A24D" if i==active_tab else "transparent"};color:{"#DFBF73" if i==active_tab else "#8F7D66"};font-size:26px;font-weight:700;">{html.escape(t)}</div>'
        for i, t in enumerate(d["tabs"])
    )
    body = f"""
    <div style="width:1080px;height:1920px;display:flex;flex-direction:column;justify-content:space-between;padding:92px 68px 58px;">
      <div style="text-align:center;display:flex;flex-direction:column;align-items:center;gap:20px;">
        <div style="padding:10px 26px;border-radius:999px;border:1.5px solid rgba(201,162,77,0.48);background:#26160E;color:#DFBF73;font-size:23px;font-weight:700;letter-spacing:{'0' if d['dir']=='rtl' else '0.1em'};">
          {html.escape(kicker)}
        </div>
        <div class="serif" style="font-size:{'66px' if d['dir']=='rtl' else '74px'};font-weight:700;line-height:1.18;color:#F3E6CA;">
          {html.escape(title)}
        </div>
        <div style="font-size:32px;color:#C9B997;max-width:860px;line-height:1.42;">
          {html.escape(sub)}
        </div>
      </div>

      <!-- Phone mockup frame -->
      <div style="flex:1;margin:52px auto 0;width:880px;background:#1A100A;border:5px solid rgba(201,162,77,0.45);border-radius:64px;box-shadow:0 36px 90px rgba(0,0,0,0.62);display:flex;flex-direction:column;justify-content:space-between;overflow:hidden;padding:42px 36px 0;">
        <div style="flex:1;display:flex;flex-direction:column;justify-content:space-between;">
          {inner}
        </div>
        <div style="display:flex;border-top:1.5px solid rgba(201,162,77,0.22);margin:0 -36px;background:#140C07;">
          {tabs_html}
        </div>
      </div>
    </div>"""
    return base_page(1080, 1920, d, body)


def render_s1(d: dict) -> str:
    chips = "".join(
        f'<div style="padding:18px 26px;border-radius:16px;border:2px solid {"#C9A24D" if i==1 else "rgba(201,162,77,0.24)"};background:{"#2E1C12" if i==1 else "#21130C"};color:{"#F3E6CA" if i==1 else "#B8A587"};font-size:28px;font-weight:700;">{lbl}</div>'
        for i, lbl in enumerate(["D4 · 0.18", "A3 · La", "G3 · Sol", "Re3"])
    )
    inner = f"""
    <div style="display:flex;justify-content:space-between;align-items:center;padding:8px 10px;">
      <div style="font-size:26px;font-weight:700;color:#DFBF73;">{html.escape(d['s1_preset'])}</div>
      <div style="padding:8px 18px;border:1.5px solid rgba(201,162,77,0.4);border-radius:10px;font-size:22px;color:#C9B997;">A4 = 440</div>
    </div>
    <div style="display:flex;justify-content:center;align-items:center;flex:1;">
      {dial_svg(1.2, '#2F9E77', d['s1_note'], d['s1_en'], f"+0.4c · {d['s1_koma']}", d['s1_status'], d['font'], d['sans'], False)}
    </div>
    <div style="display:flex;gap:14px;justify-content:center;padding-bottom:34px;">{chips}</div>"""
    return screenshot_shell(d, d["s1_kicker"], d["s1_title"], d["s1_sub"], inner, 0)


def render_s2(d: dict) -> str:
    inner = f"""
    <div style="display:flex;justify-content:space-between;align-items:center;padding:8px 10px;">
      <div style="font-size:26px;font-weight:700;color:#E07862;">{html.escape(d['s2_string'])}</div>
      <div style="padding:8px 18px;border:1.5px solid #C23B2B;background:rgba(194,59,43,0.18);border-radius:10px;font-size:22px;font-weight:700;color:#F3E6CA;">+22c</div>
    </div>
    <div style="display:flex;justify-content:center;align-items:center;flex:1;">
      {dial_svg(34, '#E07862', 'Re', 'D4 · +22.0c', '+1.0 Koma', d['s2_status'], d['font'], d['sans'], True)}
    </div>
    <div style="margin:0 8px 34px;padding:24px 28px;border-radius:18px;border:2px solid #C23B2B;background:rgba(194,59,43,0.16);color:#F3E6CA;font-size:27px;font-weight:700;text-align:center;">
      {html.escape(d['s2_alert'])}
    </div>"""
    return screenshot_shell(d, d["s2_kicker"], d["s2_title"], d["s2_sub"], inner, 0)


def render_s3(d: dict) -> str:
    degrees = [
        ("Karar", "0 Koma", "0c", True),
        ("Hicaz b2", "5 Koma", "+113c", False),
        ("Hicaz #3", "17 Koma", "+385c", False),
        ("Neva", "22 Koma", "+498c", False),
        ("Hüseyni", "31 Koma", "+702c", False),
        ("Segâh b6", "39 Koma", "+883c", False),
    ]
    rows = "".join(
        f'''<div style="display:flex;justify-content:space-between;align-items:center;padding:24px 28px;border-radius:18px;border:1.5px solid {'#2F9E77' if active else 'rgba(201,162,77,0.22)'};background:{'rgba(47,158,119,0.18)' if active else '#23150D'};">
          <span class="serif" style="font-size:32px;font-weight:700;color:#F3E6CA;">{name}</span>
          <span style="font-size:26px;font-weight:700;color:#DFBF73;">{koma}</span>
          <span style="font-size:25px;color:#C9B997;">{cents}</span>
        </div>'''
        for name, koma, cents, active in degrees
    )
    inner = f"""
    <div style="display:flex;justify-content:space-between;align-items:center;padding:12px 10px 26px;border-bottom:1.5px solid rgba(201,162,77,0.2);">
      <div style="font-size:28px;font-weight:700;color:#DFBF73;">{html.escape(d['s3_matrix_lbl'])}</div>
      <div style="padding:10px 22px;border-radius:999px;background:#2F9E77;color:#120A06;font-size:22px;font-weight:800;">{html.escape(d['s3_drone'])}</div>
    </div>
    <div style="display:flex;flex-direction:column;gap:18px;margin:28px 0 36px;flex:1;justify-content:center;">
      {rows}
    </div>"""
    return screenshot_shell(d, d["s3_kicker"], d["s3_title"], d["s3_sub"], inner, 1)


def render_s4(d: dict) -> str:
    beats = [("Düm", True), ("—", False), ("Tek", False), ("—", False), ("Tek", False), ("—", False), ("Düm", False), ("Ka", False), ("—", False)]
    beat_html = "".join(
        f'''<div style="width:168px;height:132px;border-radius:20px;border:2px solid {'#C9A24D' if act else 'rgba(201,162,77,0.22)'};background:{'#3B2416' if act else '#22140C'};display:flex;flex-direction:column;align-items:center;justify-content:center;gap:6px;">
          <div style="font-size:32px;font-weight:800;color:{'#DFBF73' if act else '#F3E6CA'};">{lbl}</div>
          <div style="font-size:20px;color:#8F7D66;">{i+1}</div>
        </div>'''
        for i, (lbl, act) in enumerate(beats)
    )
    inner = f"""
    <div style="text-align:center;padding:26px 0 18px;">
      <div class="serif" style="font-size:66px;font-weight:700;color:#F3E6CA;">{html.escape(d['s4_usul'])}</div>
      <div style="font-size:30px;color:#DFBF73;margin-top:8px;letter-spacing:0.06em;">{html.escape(d['s4_pattern'])}</div>
    </div>
    <div style="display:grid;grid-template-columns:repeat(3,1fr);gap:24px;justify-items:center;margin:28px auto;width:580px;">
      {beat_html}
    </div>
    <div style="margin:26px auto 40px;padding:22px 46px;border-radius:999px;border:2px solid #C9A24D;background:#2A1910;font-size:34px;font-weight:800;color:#F3E6CA;">
      {html.escape(d['s4_bpm'])}
    </div>"""
    return screenshot_shell(d, d["s4_kicker"], d["s4_title"], d["s4_sub"], inner, 2)


def png_size(path: Path) -> tuple[int, int]:
    with path.open("rb") as f:
        sig = f.read(8)
        assert sig == b"\x89PNG\r\n\x1a\n", f"Invalid PNG: {path}"
        f.read(8)
        w, h = struct.unpack(">II", f.read(8))
        return w, h


def main() -> None:
    generated: list[tuple[Path, tuple[int, int]]] = []
    with sync_playwright() as p:
        browser = p.chromium.launch(executable_path=CHROME_PATH, headless=True)
        for locale, d in LOCALES.items():
            img_dir = META_ROOT / locale / "images"
            shot_dir = img_dir / "phoneScreenshots"
            shot_dir.mkdir(parents=True, exist_ok=True)

            jobs = [
                (img_dir / "icon.png", 512, 512, base_page(512, 512, d, rosette_svg(512))),
                (img_dir / "featureGraphic.png", 1024, 500, render_feature_html(d)),
                (shot_dir / "01_tuner_dial.png", 1080, 1920, render_s1(d)),
                (shot_dir / "02_alt_tel_guard.png", 1080, 1920, render_s2(d)),
                (shot_dir / "03_makam_drone.png", 1080, 1920, render_s3(d)),
                (shot_dir / "04_usul_rhythm.png", 1080, 1920, render_s4(d)),
            ]
            for out_path, w, h, html_str in jobs:
                page = browser.new_page(viewport={"width": w, "height": h}, device_scale_factor=1)
                page.set_content(html_str, wait_until="load")
                page.wait_for_timeout(120)
                page.screenshot(path=str(out_path))
                page.close()
                generated.append((out_path, (w, h)))
            print(f"[OK] {locale}: 6 assets generated")
        browser.close()

    for path, exp in generated:
        got = png_size(path)
        assert got == exp, f"Size mismatch for {path}: expected {exp}, got {got}"
    print(f"ALL {len(generated)}/30 GOOGLE PLAY GRAPHICS VERIFIED!")


if __name__ == "__main__":
    main()
