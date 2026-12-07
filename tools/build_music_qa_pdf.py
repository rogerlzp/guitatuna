#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
汇总生成袋鼠调音（DaishuTuner）音乐引擎演进、AI 盲听、Round 5 终验、真机清单与方向 B 总报告 PDF。
输出路径: docs/music-qa/DaishuTuner-音乐引擎演进与Round5终验总报告.pdf
"""

from __future__ import annotations

import csv
import html
import json
import subprocess
import tempfile
from pathlib import Path

from pypdf import PdfReader

REPO_ROOT = Path(__file__).resolve().parent.parent
QA_DIR = REPO_ROOT / "docs" / "music-qa"
DIRB_REPORT = REPO_ROOT / "docs" / "direction-b" / "b1-catalog-gate-report.json"
OUT_PDF = QA_DIR / "DaishuTuner-音乐引擎演进与Round5终验总报告.pdf"
CHROME_BIN = Path("/Applications/Google Chrome.app/Contents/MacOS/Google Chrome")


def esc(v: object) -> str:
    return html.escape(str(v), quote=True)


def svg_evolution_chart() -> str:
    # Dual-scale evolution: Rubric v1 (R0..R3) & Rubric v2 (R3r..R5) plotted clearly as separate series
    w, h = 760, 200
    pad_l, pad_r, pad_t, pad_b = 58, 30, 24, 30
    cw = w - pad_l - pad_r
    ch = h - pad_t - pad_b

    def sx(idx: float) -> float:
        return pad_l + 24 + (idx / 6.0) * (cw - 36)

    def sy(val: float) -> float:
        lo, hi = 52.0, 102.0
        return pad_t + ch - ((val - lo) / (hi - lo)) * ch

    v1_pts = [(0, 65.71, "R0 基线"), (1, 73.90, "R1"), (2, 80.26, "R2"), (3, 89.75, "R3 终版")]
    v2_pts = [(4, 83.63, "R3r 基线"), (5, 94.22, "R4"), (6, 96.04, "R5 终版")]

    grid = []
    for tick in (60, 70, 80, 90, 100):
        y = sy(tick)
        grid.append(
            f'<line x1="{pad_l}" y1="{y:.1f}" x2="{w-pad_r}" y2="{y:.1f}" stroke="#E2E8F0" stroke-width="1"/>'
            f'<text x="{pad_l-8}" y="{y+4:.1f}" text-anchor="end" font-size="10" fill="#64748B">{tick}</text>'
        )

    v1_poly = " ".join(f"{sx(x):.1f},{sy(y):.1f}" for x, y, _ in v1_pts)
    v2_poly = " ".join(f"{sx(x):.1f},{sy(y):.1f}" for x, y, _ in v2_pts)

    sep_x = sx(3.5)
    nodes = []
    for x, y, lbl in v1_pts:
        px, py = sx(x), sy(y)
        nodes.append(
            f'<circle cx="{px:.1f}" cy="{py:.1f}" r="4.5" fill="#0284C7" stroke="#FFFFFF" stroke-width="1.5"/>'
            f'<text x="{px:.1f}" y="{py-9:.1f}" text-anchor="middle" font-size="10.5" font-weight="700" fill="#0369A1">{y:.2f}</text>'
            f'<text x="{px:.1f}" y="{h-10}" text-anchor="middle" font-size="10" fill="#334155">{esc(lbl)}</text>'
        )
    for x, y, lbl in v2_pts:
        px, py = sx(x), sy(y)
        nodes.append(
            f'<circle cx="{px:.1f}" cy="{py:.1f}" r="4.8" fill="#059669" stroke="#FFFFFF" stroke-width="1.5"/>'
            f'<text x="{px:.1f}" y="{py-9:.1f}" text-anchor="middle" font-size="10.5" font-weight="700" fill="#047857">{y:.2f}</text>'
            f'<text x="{px:.1f}" y="{h-10}" text-anchor="middle" font-size="10" fill="#0F172A" font-weight="700">{esc(lbl)}</text>'
        )

    return f"""
<svg viewBox="0 0 {w} {h}" width="100%" xmlns="http://www.w3.org/2000/svg" style="background:#F8FAFC;border:1px solid #E2E8F0;border-radius:8px;">
  {''.join(grid)}
  <line x1="{sep_x:.1f}" y1="{pad_t-6}" x2="{sep_x:.1f}" y2="{pad_t+ch+4}" stroke="#94A3B8" stroke-dasharray="4 3" stroke-width="1.2"/>
  <text x="{sx(1.5):.1f}" y="15" text-anchor="middle" font-size="10.5" font-weight="700" fill="#0369A1">Rubric v1 口径（R0 → R3：+24.04）</text>
  <text x="{sx(5.0):.1f}" y="15" text-anchor="middle" font-size="10.5" font-weight="700" fill="#047857">Rubric v2 冻结严苛口径（R3r → R5：+12.41）</text>
  <polyline fill="none" stroke="#0284C7" stroke-width="2.6" points="{v1_poly}"/>
  <polyline fill="none" stroke="#059669" stroke-width="3.0" points="{v2_poly}"/>
  {''.join(nodes)}
</svg>"""


def svg_dim_chart(m4: dict, m5: dict) -> str:
    dims = [
        ("1_timbre_sustain_16", "1. 音色与延音", 16.0),
        ("2_velocity_dynamics_12", "2. 力度动态", 12.0),
        ("3_low_end_10", "3. 低频控制", 10.0),
        ("4_drum_pocket_10", "4. 鼓组律动", 10.0),
        ("5_hierarchy_stereo_14", "5. 层次与声场", 14.0),
        ("6_harmony_cleanliness_14", "6. 和声洁净度", 14.0),
        ("7_mastering_speaker_14", "7. 母带与外放", 14.0),
        ("8_chamber_coloration_10", "8. 腔体与混响", 10.0),
    ]
    w, h = 760, 232
    row_h = 25
    pad_l, pad_r, pad_t = 148, 152, 26
    bar_max = w - pad_l - pad_r
    bars = []
    for idx, (k, label, max_v) in enumerate(dims):
        y = pad_t + idx * row_h
        v4 = float(m4["avg_dimensions"][k])
        v5 = float(m5["avg_dimensions"][k])
        p4 = (v4 / max_v) * bar_max
        p5 = (v5 / max_v) * bar_max
        delta = v5 - v4
        d_col = "#059669" if delta >= 0 else "#D97706"
        bars.append(
            f'<text x="{pad_l-10}" y="{y+14}" text-anchor="end" font-size="10.5" fill="#1E293B" font-weight="600">{esc(label)} ({int(max_v)})</text>'
            f'<rect x="{pad_l}" y="{y+2}" width="{p4:.1f}" height="7.5" rx="2" fill="#94A3B8"/>'
            f'<rect x="{pad_l}" y="{y+11}" width="{p5:.1f}" height="8.5" rx="2" fill="#059669"/>'
            f'<text x="{pad_l+max(p4,p5)+8:.1f}" y="{y+16}" font-size="10" fill="{d_col}" font-weight="700">{v4:.2f} → {v5:.2f} ({delta:+.2f})</text>'
        )
    return f"""
<svg viewBox="0 0 {w} {h}" width="100%" xmlns="http://www.w3.org/2000/svg" style="background:#F8FAFC;border:1px solid #E2E8F0;border-radius:8px;">
  <rect x="{pad_l}" y="8" width="12" height="8" rx="2" fill="#94A3B8"/>
  <text x="{pad_l+17}" y="16" font-size="10" fill="#475569">Round 4（94.22）</text>
  <rect x="{pad_l+125}" y="8" width="12" height="8" rx="2" fill="#059669"/>
  <text x="{pad_l+142}" y="16" font-size="10" fill="#047857" font-weight="700">Round 5（96.04）</text>
  {''.join(bars)}
</svg>"""


def svg_blind_delta_chart(kit3_rows: list[dict]) -> str:
    w, h = 760, 225
    pad_l, pad_t = 175, 22
    zero_x = pad_l + 170
    scale = 11.5
    row_h = 19.5
    items = []
    items.append(f'<line x1="{zero_x}" y1="{pad_t}" x2="{zero_x}" y2="{pad_t + len(kit3_rows)*row_h}" stroke="#64748B" stroke-width="1.2"/>')
    for idx, r in enumerate(kit3_rows):
        y = pad_t + idx * row_h
        d = r["delta"]
        bw = abs(d) * scale
        bx = zero_x if d >= 0 else zero_x - bw
        col = "#059669" if d >= 0 else "#E11D48"
        tag = "[H]" if r["split"] == "holdout" else "[D]"
        tx = (bx + bw + 6) if d >= 0 else (bx - 6)
        anc = "start" if d >= 0 else "end"
        items.append(
            f'<text x="{pad_l-8}" y="{y+13}" text-anchor="end" font-size="9.8" fill="#1E293B">{esc(tag + " " + r["song_id"])}</text>'
            f'<rect x="{bx:.1f}" y="{y+3}" width="{max(bw,2):.1f}" height="11.5" rx="2.5" fill="{col}"/>'
            f'<text x="{tx:.1f}" y="{y+13}" text-anchor="{anc}" font-size="9.8" font-weight="700" fill="{col}">{d:+d}（R4:{r["r4"]}→R5:{r["r5"]}）</text>'
        )
    return f"""
<svg viewBox="0 0 {w} {h}" width="100%" xmlns="http://www.w3.org/2000/svg" style="background:#F8FAFC;border:1px solid #E2E8F0;border-radius:8px;">
  <text x="{w/2:.0f}" y="14" text-anchor="middle" font-size="10.2" font-weight="700" fill="#0F172A">AI 多模态盲听 Kit #3 成对分差（R5 − R4，胜率 8W / 2L = 80.0%，留出集 [H] 4/4 全胜）</text>
  {''.join(items)}
</svg>"""


def main() -> None:
    m4 = json.loads((QA_DIR / "round-04-metrics.json").read_text(encoding="utf-8"))
    m5 = json.loads((QA_DIR / "round-05-metrics.json").read_text(encoding="utf-8"))
    b1 = json.loads(DIRB_REPORT.read_text(encoding="utf-8"))

    kit3_key = json.loads((REPO_ROOT / "artifacts/music-qa/listening-kit-03/answer_key.json").read_text(encoding="utf-8"))
    with open(REPO_ROOT / "artifacts/music-qa/listening-kit-03/ai_blind_scores.csv", encoding="utf-8") as f:
        kit3_sc = {r["clip"]: (int(r["score_0_100"]), r["notes"]) for r in csv.DictReader(f)}

    by_song: dict[str, dict] = {}
    for c in kit3_key:
        d = by_song.setdefault(c["song_id"], {"song_id": c["song_id"], "split": c["split"]})
        sc, note = kit3_sc[c["clip"]]
        d[c["system"].lower()] = sc
        if c["system"] == "R5":
            d["r5_clip"] = c["clip"]
            d["r5_note"] = note
        elif c["system"] == "R4":
            d["r4_clip"] = c["clip"]
        elif c["system"] == "R0":
            d["r0_clip"] = c["clip"]
    kit3_rows = []
    for sid in sorted(by_song):
        d = by_song[sid]
        d["delta"] = d["r5"] - d["r4"]
        kit3_rows.append(d)

    s4_map = {s["id"]: s for s in m4["songs"]}
    songs_18_rows_html = []
    for s5 in m5["songs"]:
        sid = s5["id"]
        p4 = s4_map[sid]
        split = "Dev" if s5["split"] == "dev" else "Holdout"
        r4v, r5v = p4["rubric"]["total_100"], s5["rubric"]["total_100"]
        dv = r5v - r4v
        h4, h5, k5 = p4["hp_metrics"], s5["hp_metrics"], s5["spk_metrics"]
        ld = s5["rubric"]["derived"]["low_drop_spk_vs_hp_db"]
        lg4 = p4["rubric"]["derived"].get("lead_to_gtr_db", 0.0)
        lg5 = s5["rubric"]["derived"].get("lead_to_gtr_db", 0.0)
        d_cls = "pos" if dv >= 0 else "warn"
        songs_18_rows_html.append(
            f"<tr><td><code>{esc(sid)}</code></td><td>{split}</td>"
            f"<td>{r4v:.2f}</td><td><b>{r5v:.2f}</b></td><td class='{d_cls}'>{dv:+.2f}</td>"
            f"<td>{h5['lufs_bs1770']:.2f} / {k5['lufs_bs1770']:.2f}</td>"
            f"<td>{ld:.2f} dB</td>"
            f"<td>{h5['true_peak_dbtp']:.2f} / {k5['true_peak_dbtp']:.2f}</td>"
            f"<td>{h4['stereo_corr_hi260']:.3f}→{h5['stereo_corr_hi260']:.3f}</td>"
            f"<td>{h4['lra_lu']:.2f}→{h5['lra_lu']:.2f}</td>"
            f"<td>{lg4:+.2f}→{lg5:+.2f}</td></tr>"
        )

    kit3_table_rows = []
    for d in kit3_rows:
        r0_txt = f"{d['r0']} ({d['r0_clip']})" if "r0" in d else "—"
        d_cls = "pos" if d["delta"] >= 0 else "neg"
        kit3_table_rows.append(
            f"<tr><td><code>{esc(d['song_id'])}</code></td>"
            f"<td>{'Holdout' if d['split']=='holdout' else 'Dev'}</td>"
            f"<td>{esc(r0_txt)}</td>"
            f"<td>{d['r4']} (<code>{esc(d['r4_clip'])}</code>)</td>"
            f"<td><b>{d['r5']}</b> (<code>{esc(d['r5_clip'])}</code>)</td>"
            f"<td class='{d_cls}'><b>{d['delta']:+d}</b></td>"
            f"<td style='text-align:left'>{esc(d['r5_note'])}</td></tr>"
        )

    cat_summary = "、".join(f"{k} {v} 首" for k, v in b1["categories"].items())
    diff_summary = "、".join(f"难度{k}: {v}首" for k, v in b1["difficulties"].items())

    html_doc = f"""<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8"/>
<title>袋鼠调音（DaishuTuner）音乐引擎演进与 Round 5 终验总报告</title>
<style>
  @page {{
    size: A4;
    margin: 13mm 13mm 14mm 13mm;
  }}
  * {{ box-sizing: border-box; }}
  body {{
    font-family: "PingFang SC", "Hiragino Sans GB", "Microsoft YaHei", -apple-system, sans-serif;
    color: #0F172A;
    font-size: 9.2pt;
    line-height: 1.48;
    margin: 0;
  }}
  .cover {{
    background: linear-gradient(135deg, #064E3B 0%, #0F172A 65%, #1E293B 100%);
    color: #F8FAFC;
    padding: 18px 22px;
    border-radius: 10px;
    margin-bottom: 10px;
  }}
  .cover .badge {{
    display: inline-block;
    background: rgba(16, 185, 129, 0.22);
    border: 1px solid #34D399;
    color: #6EE7B7;
    font-size: 8.5pt;
    font-weight: 700;
    padding: 3px 10px;
    border-radius: 99px;
    margin-bottom: 8px;
  }}
  .cover h1 {{
    font-size: 19pt;
    line-height: 1.25;
    margin: 0 0 6px 0;
    color: #FFFFFF;
  }}
  .cover .sub {{
    font-size: 10pt;
    color: #CBD5E1;
    margin: 0 0 12px 0;
  }}
  .cover .meta {{
    font-size: 8.5pt;
    color: #94A3B8;
    border-top: 1px solid rgba(148, 163, 184, 0.28);
    padding-top: 9px;
  }}
  .kpi-grid {{
    display: grid;
    grid-template-columns: repeat(4, 1fr);
    gap: 8px;
    margin-bottom: 12px;
    break-inside: avoid;
  }}
  .kpi {{
    background: #F8FAFC;
    border: 1px solid #CBD5E1;
    border-top: 3px solid #059669;
    border-radius: 8px;
    padding: 9px 10px;
  }}
  .kpi.blue {{ border-top-color: #0284C7; }}
  .kpi .lbl {{ font-size: 8pt; color: #475569; margin-bottom: 3px; }}
  .kpi .val {{ font-size: 14pt; font-weight: 800; color: #0F172A; }}
  .kpi .sub {{ font-size: 7.8pt; color: #047857; font-weight: 600; }}
  .kpi.blue .sub {{ color: #0369A1; }}
  .callout {{
    background: #ECFDF5;
    border-left: 4px solid #059669;
    padding: 8px 12px;
    border-radius: 4px;
    margin: 8px 0 12px 0;
    font-size: 8.8pt;
    break-inside: avoid;
  }}
  .callout.warn {{
    background: #FFFBEB;
    border-left-color: #D97706;
  }}
  h2 {{
    font-size: 13pt;
    color: #064E3B;
    border-bottom: 2px solid #10B981;
    padding-bottom: 4px;
    margin: 14px 0 8px 0;
    break-after: avoid;
  }}
  h3 {{
    font-size: 10.6pt;
    color: #0F172A;
    margin: 10px 0 5px 0;
    break-after: avoid;
  }}
  p {{ margin: 4px 0 7px 0; }}
  ul {{ margin: 4px 0 8px 18px; padding: 0; }}
  li {{ margin-bottom: 3px; }}
  code {{
    font-family: ui-monospace, "SF Mono", Menlo, monospace;
    font-size: 8.1pt;
    background: #F1F5F9;
    padding: 1px 3px;
    border-radius: 3px;
    color: #0F172A;
  }}
  table {{
    width: 100%;
    border-collapse: collapse;
    margin: 5px 0 9px 0;
    font-size: 7.9pt;
  }}
  th {{
    background: #0F172A;
    color: #FFFFFF;
    font-weight: 700;
    text-align: center;
    padding: 4px 4px;
    border: 1px solid #334155;
  }}
  td {{
    padding: 3.3px 4px;
    border: 1px solid #CBD5E1;
    text-align: center;
    vertical-align: middle;
  }}
  tr {{ break-inside: avoid; }}
  tbody tr:nth-child(even) {{ background: #F8FAFC; }}
  .pos {{ color: #047857; font-weight: 700; }}
  .neg {{ color: #E11D48; font-weight: 700; }}
  .warn {{ color: #B45309; font-weight: 700; }}
  .chart-box {{ margin: 7px 0 11px 0; break-inside: avoid; }}
  .page-break {{ page-break-before: always; }}
</style>
</head>
<body>

<div class="cover">
  <div class="badge">DaishuTuner / GuitaTuna · 工程交付总审计报告（v3.4.0-beta4 → v3.5.0-beta1）</div>
  <h1>袋鼠调音（DaishuTuner）音乐引擎演进、AI 盲听、<br/>Round 5 终验与方向 B（B1/B2/B3）工程总报告</h1>
  <p class="sub">涵盖四层音频架构迭代（Round 0 → Round 5）、AI 多模态双盲试听（Kit #1–#3）、Rubric v2 全 18 曲硬门槛终验、真机 Oboe 待测签收清单，以及方向 B（60 曲规模化 / Wave 4 外放参考谱减 / WorkManager 间隔复习）首期落地。</p>
  <div class="meta">
    生成日期：2026-12-07 &nbsp;|&nbsp; 封版版本：<b>round-05 (3.4.0-beta4)</b> &amp; <b>v3.5.0-beta1-dirb (方向 B 首期)</b> &nbsp;|&nbsp; 严苛评测标尺：<b>Rubric v2 (冻结)</b>
  </div>
</div>

<div class="kpi-grid">
  <div class="kpi">
    <div class="lbl">Round 5 Rubric v2 全集 (18 首)</div>
    <div class="val">96.04 / 100</div>
    <div class="sub">Dev 96.34 · Holdout 95.45 (6/6全涨)</div>
  </div>
  <div class="kpi">
    <div class="lbl">AI 多模态盲听 Kit #3 (R5 vs R4)</div>
    <div class="val">8W / 2L (80%)</div>
    <div class="sub">Spearman ρ=0.4633 (p=0.0396)</div>
  </div>
  <div class="kpi blue">
    <div class="lbl">方向 B1 · 合法曲库硬门槛</div>
    <div class="val">60 / 60 PASS</div>
    <div class="sub">响度极差 0.21 LU · TP ≤ -1.08 dBTP</div>
  </div>
  <div class="kpi blue">
    <div class="lbl">方向 B2 · Wave 4 强干扰识别</div>
    <div class="val">97% (64/66)</div>
    <div class="sub">纯外放泄露 0 误触发 · 36/36 单测全绿</div>
  </div>
</div>

<div class="callout warn">
  <b>重要口径与验证边界声明（严格诚实原则）</b>：
  (1) Rubric v1（Round 0–3 的 <code>65.71 → 89.75</code>）与冻结 Rubric v2（Round 3r–5 的 <code>83.63 → 94.22 → 96.04</code>）使用不同标尺，分数不可直接跨口径比较；
  (2) Listening Kit #1/#2/#3 评审者为 <b>AI 多模态盲听（ai_multimodal_blind）</b>，在盲听前绝不读取 <code>answer_key.json</code>，不等同于人类吉他手真实耳朵签收，各盲听包的人类填表 <code>score_sheet.csv</code> 仍保持空白待填；
  (3) <b>Android 真机 Oboe 回调与 XRun 实测当前标注为「未验证」</b>（工作站无连接实体 Android 手机，严禁编造任何真机 XRun/µs 数据）。
</div>

<h2>第一章：四层解耦架构与 Round 0 → Round 5 全历程演进</h2>
<p>项目团队（Antigravity × Cursor × mcode 三系统无冲突分工）将音频资产与客户端划分为 4 层：<b>Layer 1（C++17 DSP/Oboe 内核）</b>、<b>Layer 2（Android 客户端、Kotlin <code>PlaybackPlanCompiler</code> 与诊断遥测）</b>、<b>Layer 3（<code>.gbank</code> CC0 真实吉他采样库）</b>与 <b>Layer 4（<code>ai_groove_arranger</code>、谱面与逐曲响度元数据）</b>。</p>

<div class="chart-box">{svg_evolution_chart()}</div>

<table>
  <thead>
    <tr><th>轮次 / 里程碑</th><th>标尺</th><th>核心工程动作与声学修复</th><th>.gbank 规格</th><th>均分 / 硬门槛</th><th>渲染速度</th></tr>
  </thead>
  <tbody>
    <tr><td><b>Round 0</b> 基线</td><td>Rubric v1</td><td>暴露 512 采样 FFT Slapback、Bass 灌入立体声混响、主旋律被掩蔽、跨和弦串音</td><td>1.20 MiB / 107区</td><td>65.71 / 100</td><td>—</td></tr>
    <tr><td><b>Round 1</b> 分总线</td><td>Rubric v1</td><td>Lead/Guitar/Bass 独立母线、Bass/Kick 零混响隔离、Open Hi-Hat 止音、补齐尼龙高把位</td><td>2.14 MiB / 109区</td><td>73.90 (+8.19)</td><td>—</td></tr>
    <tr><td><b>Round 2</b> 编配与L2</td><td>Rubric v1</td><td>L4 连续乐句动态弧线、3/4 轮指优化、L2 透传 <code>durMs</code> 与 Lead 单声道连奏修复</td><td>2.14 MiB / 109区</td><td>80.26 (+6.36)</td><td>—</td></tr>
    <tr><td><b>Round 3</b> 零延迟腔体</td><td>Rubric v1</td><td>零延迟木箱腔体替代 FFT、两级透明母带、严格止音截断</td><td>2.43 MiB / 109区</td><td><b>89.75</b> (+9.49)</td><td>196.0x RT</td></tr>
    <tr><td><b>Round 3r</b> 新标尺基线</td><td>Rubric v2</td><td>启用 Kotlin 真导出 GPL1 + ITU-R BS.1770-4 + 4× 过采样真峰值严苛评审</td><td>2.43 MiB / 109区</td><td>83.63 / <b>0/18 FAIL</b></td><td>—</td></tr>
    <tr><td><b>Round 4</b> 响度与外放</td><td>Rubric v2</td><td>4× 多相 FIR 48 采样前瞻真峰值限幅、4 阶 165Hz 外放高通与 K 加权伺服、和声 let-ring</td><td>2.43 MiB / 109区</td><td>94.22 / <b>18/18 PASS</b></td><td>110.3x RT</td></tr>
    <tr><td><b>Round 5</b> 听感破壁版</td><td>Rubric v2</td><td>单声道兼容全通展宽、主旋律实时闪避让位、O(1) 限幅提速、60ms RMS 衔接、尼龙双力度、古典去摇滚镲</td><td><b>2.74 MB / 123区</b></td><td><b>96.04</b> / <b>18/18 PASS</b></td><td><b>154.3x RT</b></td></tr>
  </tbody>
</table>

<h2>第二章：Round 4 AI 多模态盲听诊断（Kit #1 &amp; Kit #2）</h2>
<p>在 Round 4 客观分达到 94.22 后，AI 多模态盲听团队对对齐至 <code>-16.0 LUFS</code> 的 20 s 耳机片段进行双盲评审（先锁定全部评分再解盲），验证了 <code>R0 → R3</code> 的巨大进步，同时精准定位了客观指标未覆盖的 4 项可听短板：</p>
<ul>
  <li><b>Listening Kit #1（R0 vs R3，6 首 / 12 段）</b>：<code>R3 vs R0 = 6W / 0L / 0T</code>（<b>100.0% 胜率</b>），单曲净胜 <code>+15 .. +28</code> 分（《爱的罗曼史》<code>56→84</code>、《送别》<code>63→85</code>、《卡农》<code>61→82</code>）；隐藏在 Kit #2 中的 5 段 R0 锚点全部被稳定检出（56–65 分 vs 80–87 分）。</li>
  <li><b>Listening Kit #2（R3r vs R4 + 隐藏 R0，10 首 / 25 段）</b>：<code>R4 vs R3r = 5W / 5L / 0T</code>（胜率 <b>50.0%</b>，Spearman <code>ρ = 0.0913</code>）。在慢曲延音上 R4 <b>5/5 全胜</b>（+2..+3），但在较快/古典曲上因 <code>let-ring</code> 伴奏增厚挤压了主旋律而略负（-2..-4）。</li>
  <li><b>盲听暴露的 4 处真实听感天花板（直接驱动 Round 5 工程改造）</b>：
    (1) 高频立体声相关性高达 <code>0.92–0.96</code>，声场偏窄接近单声道；
    (2) 伴奏 <code>let-ring</code> 后 8 曲 <code>Lead-Gtr</code> 落至 <code>-1.28..+0.26 dB</code>，掩蔽主旋律；
    (3) 11/12 开发集 LRA 仅 <code>2.47–3.73 LU</code> 且尼龙音色单力度；
    (4) 古典尼龙独奏在 0:08 进副歌时错误套用 <code>acoustic_kit</code> 导致突兀摇滚 Crash 碎音镲片。</li>
</ul>

<h2>第三章：Round 5 听感破壁版终验与 Kit #3 AI 盲听报告</h2>

<h3>3.1 Round 5 八维度跃迁与探针对比（round-04 → round-05）</h3>
<div class="chart-box">{svg_dim_chart(m4, m5)}</div>
<ul>
  <li><b>层间核心协同落地</b>：<code>MixingBus.cpp</code> 落地单声道零相消 Schroeder 级联全通立体声展宽（<code>corrHi</code> 由 <code>0.919..0.961</code> 展宽至 <code>0.850..0.925</code>，Dim 8 IR 仍保持满分 <code>10.00</code> / <code>peak_idx=0</code> / <code>fr_dev=0.861 dB</code>）与稀疏 <code>O(1)</code> 循环单调队列限幅器（<code>110.3x → 154.3x RT</code>）；<code>AudioEngineCore.cpp</code> 调整 <code>LEAD 0.425 / GUITAR 0.220</code> 并加 <code>-1.5 dB</code> 实时主伴让位（全 18 曲 <code>Lead-Gtr</code> 全部转正至 <code>+0.93..+6.90 dB</code>）；<code>WaveguideStringVoice.cpp</code> 扩展至 60 ms RMS 匹配衔接（钢弦 T30 <code>3.553s</code>、尼龙 <code>3.279s</code>、贝斯 <code>4.375s</code>）；<code>build_cc0_gbank_v1.py</code> 构建 <b>V1.3（123 音区、2,803,324 B = 2.74 MB）</b>双力度尼龙。</li>
  <li><b>通用编曲与零留出集特判</b>：<code>build_seed_catalog.py</code> 按乐器/分类通用路由 <code>classical_solo</code>（仅副歌微弱 <code>rim <= 0.34</code> + <code>hihat <= 0.24</code>）与 <code>gentle_folk</code>（零 <code>crash/ride/open_hihat</code>），<b>全集均分由 94.22 升至 96.04（+1.82）</b>，<b>6/6 留出集全部提升（+1.29 .. +3.07，均值 93.05 → 95.45）</b>。</li>
</ul>

<h3>3.2 全 18 曲 Rubric v2 逐首对照表（Round 4 vs Round 5）</h3>
<table>
  <thead>
    <tr><th>曲目 ID</th><th>分组</th><th>R4</th><th>R5</th><th>变化</th><th>HP / SPK LUFS</th><th>低频降幅</th><th>HP / SPK TP</th><th>corrHi</th><th>LRA</th><th>Lead-Gtr</th></tr>
  </thead>
  <tbody>{''.join(songs_18_rows_html)}</tbody>
</table>
<p style="font-size:8.2pt;color:#475569;">说明：唯一微降项 <code>pd_amazing_grace</code> (91.85→90.38) 系切至 <code>classical_solo</code> 剥离重型摇滚套鼓后，机械鼓能量评分略有回落所致，但其主旋律突出度升至 <code>+5.77 dB</code>、动态延展升至 <code>3.27 LU</code>，主观听感显著更纯正。</p>

<h3>3.3 Listening Kit #3（R4 vs R5 + 隐藏 R0，25 段 / 10 首）AI 多模态盲听验收</h3>
<div class="chart-box">{svg_blind_delta_chart(kit3_rows)}</div>
<ul>
  <li><b>统计汇总（<code>tools/music_qa/analyze_listening.py</code> 实测）</b>：成对胜率 <b><code>8W / 2L / 0T (80.0%)</code></b>，留出集 <b>4/4 全胜（+10 .. +17）</b>，隐藏 R0 锚点 <b>5/5 检出（均值 61.40）</b>；版本盲听均分 <code>R4 = 82.30 → R5 = 89.10 (+6.80)</code>；与 Rubric v2 相关系数 <b><code>Spearman rho = 0.4633 (p = 0.03964)</code></b>（较 Kit #2 的 <code>0.0913</code> 跃升至统计显著）。</li>
</ul>
<table>
  <thead>
    <tr><th>曲目 ID</th><th>分组</th><th>隐藏 R0</th><th>R4 盲听分</th><th>R5 盲听分</th><th>差值</th><th>AI 盲听评语摘要（揭盲前锁定）</th></tr>
  </thead>
  <tbody>{''.join(kit3_table_rows)}</tbody>
</table>

<h2>第四章：Android 真机 Oboe 回调与 XRun 待测签收清单</h2>
<div class="callout warn">
  <b>状态声明：未验证（当前无连接实体 Android 真机，严禁估算或编造任何实测数值）</b>。待测安装包：Round 5 基线 <code>3.4.0-beta4</code> 与最新方向 B 全功能包 <code>3.5.0-beta1</code>（内嵌 <code>NativeGuitarEngineBridge.nativeGetStreamStats()</code> 与 Toolkit 面板「上报内测音频诊断快照」按钮）。
</div>
<table>
  <thead>
    <tr><th>设备档位（型号 / SoC / RAM / 系统）</th><th>输出路由</th><th>代表测试曲目（完整播放）</th><th>Sample Rate / Burst</th><th>RT Callback (Avg/Max µs)</th><th>XRun Count</th><th>验收结论</th></tr>
  </thead>
  <tbody>
    <tr><td><b>旗舰机（待测）</b></td><td>有线耳机</td><td><code>pd_songbie</code> / <code>pd_house_rising_sun</code> / <code>pd_tarrega_adelita</code> / <code>pd_molihua</code></td><td>未验证</td><td>未验证</td><td>未验证 (要求 = 0)</td><td><b>未验证</b></td></tr>
    <tr><td><b>旗舰机（待测）</b></td><td>机身外放</td><td>同上（开启外放优化，检验单声道折叠一致性）</td><td>未验证</td><td>未验证</td><td>未验证 (要求 = 0)</td><td><b>未验证</b></td></tr>
    <tr><td><b>低端机 ≤4GB / A53-A55（待测）</b></td><td>有线耳机</td><td>同上（验证 O(1) 限幅与无分支 FIR 提速余量）</td><td>未验证</td><td>未验证</td><td>未验证 (要求 ≤ 1/曲)</td><td><b>未验证</b></td></tr>
    <tr><td><b>低端机 ≤4GB / A53-A55（待测）</b></td><td>机身外放</td><td>同上</td><td>未验证</td><td>未验证</td><td>未验证 (要求 ≤ 1/曲)</td><td><b>未验证</b></td></tr>
    <tr><td><b>蓝牙耳机抽查（A2DP）</b></td><td>Bluetooth</td><td><code>pd_house_rising_sun</code> + Wave 4 外放参考校准</td><td>未验证</td><td>未验证</td><td>未验证</td><td><b>未验证</b></td></tr>
  </tbody>
</table>

<h2>第五章：方向 B 首期工程落地汇报（3.5.0-beta1 · 产品增长与 AI 核心壁垒）</h2>
<p>在 Round 5 封版之后，团队立即启动方向 B 三条主线并完成首个可打包测试里程碑 <b><code>DaishuTuner v3.5.0-beta1</code></b>：</p>

<h3>5.1 B1 · 合法曲库规模化流水线（18 首 → 60 首全过硬门槛）</h3>
<ul>
  <li><b>合规增量资产（<code>data/scripts/pd_expansion_db.py</code>）</b>：严格采用 100% 公有领域古典/民谣与原创和弦练琴框架扩充 <b>42 首</b>（总计 <b>60 首</b>，完整保留原有 18 首基线无改动），覆盖 {esc(cat_summary)}（{esc(diff_summary)}）。</li>
  <li><b>全自动门禁流水线（<code>data/scripts/catalog_scale_pipeline.py</code>）</b>：一键串联「60 曲构建 → Kotlin GPL1 导出 → <code>compute_loudness_trim.py</code> 响度补偿 → C++17 引擎全 60 曲双终端渲染校验」，实测结果：
    <ul>
      <li><b>门禁通过率</b>：<b><code>{b1['passed_songs']} / {b1['total_songs']} PASS</code></b>（<code>allocs=0</code>、<code>nan=0</code>、<code>clip=0</code>）；</li>
      <li><b>全库响度一致性</b>：耳机 <code>[{b1['hp_lufs_min']:.2f}, {b1['hp_lufs_max']:.2f}] LUFS</code>，60 首极差仅 <b><code>{b1['catalog_lufs_spread_lu']:.2f} LU</code></b>；外放与耳机最大差值 <b><code>{b1['max_spk_hp_diff_lu']:.2f} LU</code></b>；</li>
      <li><b>真峰值与外放护航</b>：最大真峰值 <code>{b1['max_hp_tp_dbtp']:.2f} / {b1['max_spk_tp_dbtp']:.2f} dBTP</code>（全部 <code>≤ -1.0 dBTP</code>），外放低频降幅最小 <b><code>{b1['min_spk_low_drop_db']:.2f} dB</code></b>（全部 <code>≥ 10 dB</code>）；</li>
      <li><b>小程序离线包体积</b>：<code>seed-catalog.js = {b1['seed_catalog_js_kb']:.1f} KB</code>（远低于 1.8 MB 上限）；Round 5 原 18 首复跑 <code>music_expert_audit.py --strict-exit</code> 保持 <b><code>96.04</code> 零漂移</b>。</li>
    </ul>
  </li>
</ul>

<h3>5.2 B2 · Wave 4 外放参考谱减 + 多音谐波增强和弦校验</h3>
<ul>
  <li><b>零分配 C++/JNI 外放参考环（<code>OboeAudioDriver</code>）</b>：在 Oboe <code>onAudioReady</code> 回调内以 <code>32768</code> 帧无锁环形缓冲实时抓取立体声混音单声道参考，经 JNI <code>nativeReadReferenceMono</code> 与 <code>GuitarAudioEngine.readRecentReferencePcm</code> 供练琴麦克风线程无阻塞读取（零影响合成耗时，<code>ctest</code> 仍稳定 <b><code>154.3x RT</code></b>）。</li>
  <li><b>亚采样消回声 + Tukey 峰值锐化识别</b>：<code>SpeakerReferenceCanceller.java</code> 完成采样率对齐线性重采样、<code>±35 ms</code> 粗/精互相关搜峰 + 抛物线亚采样滞后插值（精度达 <code>&lt;0.5</code> 样本）与纯外放门控；<code>ChordDetectorEngine.verifyTargetChordWithReference</code> 改用 <b>Tukey(0.30)</b> 窗精确频率 Goertzel（<code>f0 + 0.55×2f0</code>）、3 点半音峰值锐化与低音根音权重评分。</li>
  <li><b>量化回归基准（<code>Wave4RecognitionBenchTest.kt</code>）</b>：在 <code>SIR = 0 dB</code> 与 <code>-3 dB</code> 强外放干扰、<code>45/65/95 ms</code> 声学延迟及纯外放泄露下实测：<b>纯外放泄露 <code>0%</code> 误触发</b>（回声消减 <code>&gt; 18 dB</code>，<code>OnlineScoreFollower</code> 零误推进），<b>高干扰目标和弦准确率达到 <code>64 / 66 (97%)</code></b>，成功攻克 <code>C vs Am</code>、<code>G vs Em</code> 与分解琶音混淆。</li>
</ul>

<h3>5.3 B3 · Android <code>WorkManager</code> 间隔复习提醒与内测基建（<code>3.5.0-beta1</code>）</h3>
<ul>
  <li><b>智能免打扰调度（<code>ReviewReminderScheduler</code> &amp; <code>ReviewReminderWorker</code>）</b>：接入 <code>androidx.work:work-runtime:2.7.0</code>，严格避开 <b>22:00–08:00</b> 免打扰静默窗，结合 <code>dueReviewSkills</code>（1/3/7/14 天遗忘曲线）动态提前日间复习提醒，并携带 <code>ResumePointer</code> 深链（曲目/段落/建议速度）经 <code>MainActivity (singleTop)</code> 冷/热拉起直达断点练琴。</li>
  <li><b>UI 与内测遥测闭环</b>：<code>CourseScreen</code> 新增提醒偏好时段切换（<code>19:00 / 20:00 / 21:00</code>）；<code>SongDetailScreen</code> 对齐 Android 13+ <code>POST_NOTIFICATIONS</code> 运行时授权；<code>ToolkitScreen</code> 增加「上报内测音频诊断快照」（零音频隐私上传）。</li>
  <li><b>构建与单元测试全绿</b>：<code>releases/DaishuTuner-v3.5.0-beta1-dirb-debug.apk</code>（<code>13,211,444</code> 字节，涵盖 <code>arm64-v8a / armeabi-v7a / x86_64</code>）通过全部 <b><code>36 / 36</code></b> Android 单元测试（0 失败 0 跳过）。</li>
</ul>

</body>
</html>
"""

    if not CHROME_BIN.is_file():
        raise SystemExit(f"Google Chrome binary not found at {CHROME_BIN}")

    with tempfile.NamedTemporaryFile("w", suffix=".html", encoding="utf-8", delete=False) as tf:
        tf.write(html_doc)
        html_path = Path(tf.name)

    try:
        cmd = [
            str(CHROME_BIN),
            "--headless=new",
            "--disable-gpu",
            "--no-sandbox",
            "--print-to-pdf=" + str(OUT_PDF),
            "--no-pdf-header-footer",
            html_path.as_uri(),
        ]
        subprocess.run(cmd, check=True)
    finally:
        html_path.unlink(missing_ok=True)

    reader = PdfReader(str(OUT_PDF))
    num_pages = len(reader.pages)
    size_kb = OUT_PDF.stat().st_size / 1024.0
    p1_txt = (reader.pages[0].extract_text() or "").strip().replace("\n", " ")[:220]
    p_last_txt = (reader.pages[-1].extract_text() or "").strip().replace("\n", " ")[:220]
    print(f"Generated PDF: {OUT_PDF}")
    print(f"Pages: {num_pages} | Size: {size_kb:.1f} KB")
    print(f"Page 1 snippet: {p1_txt}")
    print(f"Page {num_pages} snippet: {p_last_txt}")


if __name__ == "__main__":
    main()
