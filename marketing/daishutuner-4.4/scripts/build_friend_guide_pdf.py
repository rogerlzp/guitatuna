#!/usr/bin/env python3
"""Render friend 10-minute recording guide to mobile-friendly HTML and A4 PDF."""

from pathlib import Path
from playwright.sync_api import sync_playwright

GUIDE_DIR = Path(__file__).resolve().parent.parent / "friend-recording-guide"
HTML_PATH = GUIDE_DIR / "DaishuTuner-朋友10分钟实琴测试与录音指引.html"
PDF_PATH = GUIDE_DIR / "DaishuTuner-朋友10分钟实琴测试与录音指引.pdf"

HTML = """<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>袋鼠调音 · 朋友 10 分钟实琴测试与录音指引</title>
<style>
  * { box-sizing: border-box; }
  body {
    margin: 0; padding: 24px 16px 48px;
    background: #F6F4EE; color: #0F172A;
    font-family: -apple-system, "PingFang SC", "Hiragino Sans GB", "Helvetica Neue", sans-serif;
    line-height: 1.62;
  }
  .mono { font-family: "SF Mono", Menlo, Consolas, monospace; font-variant-numeric: tabular-nums; }
  .sheet {
    max-width: 780px; margin: 0 auto;
    background: #FFFFFF; border: 1px solid #E2E8F0;
    border-radius: 14px; padding: 20px 24px;
  }
  .eyebrow { color: #059669; font-size: 11px; font-weight: 700; letter-spacing: 0.14em; text-transform: uppercase; }
  h1 { margin: 5px 0 5px; font-size: 22px; letter-spacing: -0.02em; }
  .lead { margin: 0 0 10px; color: #475569; font-size: 12.5px; }
  .badge-row { display: flex; flex-wrap: wrap; gap: 6px; margin-bottom: 12px; }
  .badge { font-size: 11px; font-weight: 600; color: #047857; background: #ECFDF5; border: 1px solid #A7F3D0; padding: 3px 9px; border-radius: 999px; }
  h2 { font-size: 14.5px; margin: 13px 0 7px; padding-bottom: 4px; border-bottom: 1.5px solid #E2E8F0; color: #0F172A; }
  .rule-box {
    background: #FFFBEB; border: 1px solid #FDE68A; border-left: 4px solid #D97706;
    border-radius: 7px; padding: 8px 12px; font-size: 12px; color: #92400E; margin: 6px 0 10px;
  }
  .step-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; margin-bottom: 6px; }
  .card {
    background: #F8FAFC; border: 1px solid #E2E8F0; border-radius: 8px; padding: 9px 11px;
    page-break-inside: avoid; break-inside: avoid;
  }
  .card-title { font-weight: 700; font-size: 12.5px; color: #0F172A; margin-bottom: 2px; }
  .card-tag { font-size: 10px; font-weight: 700; color: #059669; margin-bottom: 2px; display: inline-block; }
  .card p { margin: 0; font-size: 11.5px; line-height: 1.48; color: #334155; }
  table { width: 100%; border-collapse: collapse; font-size: 11.5px; margin: 6px 0 8px; }
  th, td { border: 1px solid #E2E8F0; padding: 5px 8px; text-align: left; vertical-align: top; }
  th { background: #F1F5F9; color: #0F172A; font-weight: 700; }
  code { background: #F1F5F9; padding: 1px 4px; border-radius: 3px; font-family: "SF Mono", Menlo, monospace; font-size: 11px; color: #0F766E; }
  .meta-box { background: #F8FAFC; border: 1px solid #E2E8F0; border-radius: 8px; padding: 8px 12px; font-size: 11.5px; line-height: 1.5; }
  .meta-box ul { margin: 3px 0 0; padding-left: 16px; }
  .footer { margin-top: 12px; padding-top: 8px; border-top: 1px solid #E2E8F0; font-size: 10.5px; color: #64748B; text-align: center; }
  @media (max-width: 640px) { .step-grid { grid-template-columns: 1fr; } .sheet { padding: 20px 18px; } }
  @media print { body { background: #FFF; padding: 0; } .sheet { border: none; border-radius: 0; padding: 2mm 4mm; } }
</style>
</head>
<body>
  <div class="sheet">
    <div class="eyebrow mono">DAISHUTUNER v4.4.1-rc1 · 10-MIN REAL INSTRUMENT CHECKLIST</div>
    <h1>朋友 10 分钟实琴测试与真琴对照录音指引</h1>
    <p class="lead">不用录音棚，在家安静房间即可完成。同时帮我们测完 App 的 <strong>「耳朵（调音/护栏/识音）」</strong> 与 <strong>「嘴巴（真琴音色逐音对比）」</strong>。</p>
    <div class="badge-row">
      <span class="badge">总耗时 ≈ 10 分钟</span>
      <span class="badge">零网络权限 · 绝不自动上传</span>
      <span class="badge">仅用于内部声学评测对比</span>
    </div>

    <h2>Part A｜前 5 分钟：测 App 的「耳朵」</h2>
    <div class="step-grid">
      <div class="card">
        <span class="card-tag mono">A1 · 必做 · 1 分钟</span>
        <div class="card-title">16 秒引导式声学标定（S1 / S3）</div>
        <p>打开 <strong>我的 → 导出真机声学与零 XRun 签收报告</strong>。先跑 S1（安静近距），再跑 S3（外放伴奏双讲）：前 2 秒保持安静，再依次弹 <code>C → G → Am → F</code>，导出 2 份 <code>signoff_*.json</code> 发回。</p>
      </div>
      <div class="card">
        <span class="card-tag mono">A2 · 必做 · 1 分钟</span>
        <div class="card-title">调音台四层护栏故意“捣乱”</div>
        <p>手动锁弦后试 3 个错误动作：① 故意拧高八度 ② 反向连拧 ③ 拨错邻弦停 4 秒。简单反馈提示是否及时、有没有烦人的误报即可。</p>
      </div>
      <div class="card">
        <span class="card-tag mono">A3 · 推荐 · 2 分钟</span>
        <div class="card-title">外放 vs 有线耳机跟弹复盘</div>
        <p>曲库挑 1 首短曲，<strong>外放</strong>和<strong>有线耳机</strong>各跟弹一次，停麦后在波形复盘条点分享，把 2 个 <code>22050 Hz</code> WAV 录音发回。</p>
      </div>
      <div class="card">
        <span class="card-tag mono">A4 · 可选 · 1 分钟</span>
        <div class="card-title">导出手机端 76 音测试集</div>
        <p><strong>我的 → 导出全量音频测试集（76 音 WAV）</strong>，点分享把生成的 <code>daishu_audio_qa_suite_*.zip</code> 发回，用于验证本机 C++ 渲染与对比基线。</p>
      </div>
    </div>

    <h2>Part B｜后 5 分钟：录真琴对照音（测 App 的「嘴巴」）</h2>
    <div class="rule-box">
      <strong>⚠️ 最关键的一条规矩：</strong>每段录音<strong>开头先完全安静 2–3 秒再弹！</strong>关掉空调/风扇和手机“通话降噪/AI 美音”，麦克风正对吉他 <strong>12 品与音孔交界处，距离 25–30 cm</strong>，尽量放稳不晃动。
    </div>

    <table>
      <thead>
        <tr><th style="width:28%;">录音文件（整段连录推荐）</th><th style="width:44%;">演奏内容</th><th>注意细节</th></tr>
      </thead>
      <tbody>
        <tr>
          <td><code>01_open_strings.wav</code></td>
          <td>6 根空弦 <code>E2 A2 D3 G3 B3 E4</code>，每根依次 <strong>轻 / 中 / 强</strong> 各拨 1 下</td>
          <td>每音自然延音 3 秒不闷音，音间留 0.5 秒</td>
        </tr>
        <tr>
          <td><code>02_high_frets.wav</code></td>
          <td><code>A4</code>（1弦5品）、<code>E5</code>（1弦12品）、<code>D4</code>（3弦7品）、<code>E3</code>（5弦7品）</td>
          <td>中等力度各拨 1 下，自然响 3 秒</td>
        </tr>
        <tr>
          <td><code>03_chords.wav</code></td>
          <td><code>C / G / Am / F</code> 四个常用和弦，每个先往下扫 1 次再分解 1 次</td>
          <td>按实不打品，留足余韵</td>
        </tr>
        <tr>
          <td><code>04_free_15s.wav</code></td>
          <td>15 秒自由弹奏片段（旋律或扫弦均可）</td>
          <td>正常手感即可，不用重录完美版</td>
        </tr>
      </tbody>
    </table>

    <p style="font-size:12.5px; color:#475569; margin:0 0 12px;">如果你习惯单音分开录，可按 <code>steel_E2_soft.wav</code> / <code>steel_E2_med.wav</code> / <code>steel_E2_loud.wav</code> / <code>chord_C_down.wav</code> 命名（尼龙/电琴/贝斯/尤克里里把前缀换成 <code>nylon_</code> / <code>elec_clean_</code> / <code>elec_drive_</code> / <code>bass_</code> / <code>uke_</code>），电脑端对比脚本会自动一一匹配。</p>

    <h2>Part C｜回传时顺手附 5 行信息（或填 session_meta_template.json）</h2>
    <div class="meta-box">
      <ul>
        <li><strong>乐器与型号：</strong>例：民谣钢弦 Dreadnought / 古典尼龙 / 4 弦贝斯 / 尤克里里</li>
        <li><strong>琴弦规格与新旧：</strong>例：012–053 磷铜，换弦约 1 个月</li>
        <li><strong>录音设备与距离：</strong>例：手机自带录音机（无降噪），距 12 品约 28 cm</li>
        <li><strong>环境说明：</strong>例：安静卧室，关窗关空调</li>
        <li><strong>内部评测确认：</strong>同意仅用于 DaishuTuner 内部声学评测对比，不对外发布或商用</li>
      </ul>
    </div>

    <div class="footer mono">感谢帮忙测试 · DaishuTuner v4.4.1-rc1 · com.daishu.tuner</div>
  </div>
</body>
</html>
"""

HTML_PATH.write_text(HTML, encoding="utf-8")
with sync_playwright() as pw:
    browser = pw.chromium.launch()
    page = browser.new_page(viewport={"width": 900, "height": 1272})
    page.goto(HTML_PATH.as_uri(), wait_until="load")
    page.evaluate("() => document.fonts.ready")
    page.wait_for_timeout(120)
    page.pdf(
        path=str(PDF_PATH),
        format="A4",
        print_background=True,
        margin={"top": "8mm", "right": "8mm", "bottom": "8mm", "left": "8mm"},
    )
    browser.close()
print(f"[OK] {HTML_PATH.name} -> {HTML_PATH.stat().st_size // 1024} KB")
print(f"[OK] {PDF_PATH.name} -> {PDF_PATH.stat().st_size // 1024} KB")
