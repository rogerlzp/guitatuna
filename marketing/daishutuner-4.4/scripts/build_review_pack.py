#!/usr/bin/env python3
"""Build DaishuTuner v4.4.1-rc1 Internal Review Pack.

Outputs under marketing/daishutuner-4.4/review-pack/:
  - DaishuTuner-4.4-Internal-Review.html  (self-contained offline portal)
  - DaishuTuner-4.4-Internal-Review.pdf   (paginated A4 print PDF)
  - DaishuTuner-4.4-Posters-HD.zip        (full 2400x3200 PNGs + contact sheet)
  - DaishuTuner-4.4-RawVisuals-Appendix.zip (raw AI studio backgrounds)
"""

from __future__ import annotations

import base64
import html as html_mod
import io
import re
import zipfile
from pathlib import Path
from PIL import Image
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parent.parent
POSTERS_DIR = ROOT / "posters"
RAW_DIR = ROOT / "raw-visuals"
OUT_DIR = ROOT / "review-pack"
OUT_DIR.mkdir(parents=True, exist_ok=True)

POSTER_CARDS = [
    {
        "num": "P1",
        "file": "01-open-and-tune.png",
        "raw": "p01_raw.png",
        "theme": "深空琴房 #0B0F17",
        "role": "封面 · 干净直接",
        "headline": "打开就能调，没广告，不登录。",
        "sub": "吉他、尤克里里、贝斯都能调。连网络权限都没要，开飞行模式也能直接用。",
        "facts": [
            "打开就能调弦：不看开屏倒计时，不怕手抖误点跳广告",
            "四类乐器一体：民谣吉他、古典吉他、尤克里里、四弦贝斯",
            "现在全部免费：核心调音与练琴功能全开，没有自动续费套路",
        ],
        "footnote": "Android 测试版 v4.4.1-rc1 · 麦克风声音只留在手机里，不上传",
        "intent": "去掉“AndroidManifest/Release”等代码词，用最直接的人话在 3 秒内讲清：干净、离线、无广告。",
        "compliance": "已核对：明确标注 v4.4.1-rc1 测试版与核心当前免费；不承诺“永久免费所有未来扩展”。",
    },
    {
        "num": "P2",
        "file": "02-tuner-safety.png",
        "raw": "p02_raw.png",
        "theme": "深空琴房 #0B0F17 + 琥珀高光",
        "role": "痛点 · 调弦防误拧",
        "headline": "新手调弦，最怕一拧就断。",
        "sub": "拉太紧、拧反了、或者拧错旁边那根弦，都会马上提醒你松手。",
        "facts": [
            "14 套常用调弦：标准、Drop D、DADGAD 等，也能自己定弦",
            "变调夹与标准音同步：A4 415–465 Hz 与变调夹 0–7 品跟着走",
            "先听再调更稳：点琴头能听标准参考音，看着指针慢慢拧",
        ],
        "footnote": "注：按实时音高变化提醒防误拧；太旧生锈的琴弦仍需凭手感轻拧",
        "intent": "用新手真实恐惧切入，把四个护栏全换成一眼懂的大白话标签，底部提醒温暖诚实不冷硬。",
        "compliance": "已核对：不写“100% 防断弦”；清楚告知生锈老旧琴弦仍需凭手感轻拧。",
    },
    {
        "num": "P3",
        "file": "03-capo-and-tabs.png",
        "raw": "p04_raw.png",
        "theme": "深空琴房 #0B0F17 + 琥珀逆光",
        "role": "强转化 · 变调夹+自带谱",
        "headline": "大横按按不动？算好变调夹。",
        "sub": "不把 Fm 瞎改成 Am7 糊弄人。老实算好夹第几品最顺手，也能导入你自己的谱。",
        "facts": [
            "真移调，不改味：用变调夹把难按的和弦变顺手，不乱改和弦性质",
            "你自己的谱都能导：支持常见 Guitar Pro、MusicXML 与双行词谱，不上传",
            "练完还能带走：自带 64 首练习曲，谱子也能再导出通用格式",
        ],
        "footnote": "注：自带谱仅存你的手机；旧版加密 .gpx 暂不支持，请先导出 .gp 或 MusicXML",
        "intent": "提前到 P3 打新手最大拦路虎“大横按”，砍掉“双声部合并/UGC”等黑话。",
        "compliance": "已核对：保留完整 6 弦底图，标注“例：夹第 3 品”；不虚标百万曲库、不展示版权歌名。",
    },
    {
        "num": "P4",
        "file": "04-record-and-review-daylight.png",
        "raw": "p05_raw.png",
        "theme": "日间纸白 #F6F4EE（节奏破局）",
        "role": "练琴反馈 · 录音复盘+白底",
        "headline": "弹快还是慢了，一听就明白。",
        "sub": "卡壳的地方放慢磨顺，弹完自动录下来回放。大太阳下还能切白底看谱，不反光。",
        "facts": [
            "等你弹对再往下走：卡壳的 2 小节先慢练，连续弹准自动提回原速",
            "弹完回放找毛病：自动录下真琴声音，哪一拍抢了慢了标在波形上",
            "白天看谱不刺眼：一键切换浅色白底高对比谱面，外放和耳机都能练",
        ],
        "footnote": "注：外放伴奏已做抗串音处理，环境太吵时戴有线耳机跟弹会更准",
        "intent": "去掉“RMS/22050Hz/S*F*/余振掩蔽”，换成中文“偏早/正好/偏晚”，白天纸白底破除暗图疲劳。",
        "compliance": "已核对：诚实提醒嘈杂环境戴有线耳机跟弹更准，不夸大抗串音效果。",
    },
    {
        "num": "P5",
        "file": "05-virtual-guitar.png",
        "raw": "p03_raw.png",
        "theme": "深空琴房 #0B0F17 + 翡翠拨片",
        "role": "碎片场景 · 口袋虚拟吉他",
        "headline": "出门没带琴，手型也别生。",
        "sub": "通勤、宿舍、出差酒店——手机上直接按和弦、练扫弦，不用另外下音色包。",
        "facts": [
            "6 种常见音色：民谣、古典、电吉他、贝斯、尤克里里随时切",
            "碎片时间练转换：坐地铁也能记指法、练和弦切换，不耽误手感",
            "录一段随时听：弹完直接本机保存回放，没广告打断",
        ],
        "footnote": "全音色已打包在 App 里，不占流量、不用二次下载",
        "intent": "去掉“123 音区 CC0-1.0 / 物理波导 / Oboe”，直说“内置真琴采样，打开就响、不用再下载”。",
        "compliance": "已核对：中性无品牌直屏安卓手机轮廓，无 iPhone 灵动岛误导。",
    },
    {
        "num": "P6",
        "file": "06-quiet-tool-free.png",
        "raw": "p06_raw.png",
        "theme": "深空琴房 #0B0F17",
        "role": "收口转化 · 免费总清单",
        "headline": "一把安静的工具，现在全部免费。",
        "sub": "调音、护弦、虚拟吉他、64 首练习曲、自带谱跟弹全开。换手机也能一键把谱子和记录打包带走。",
        "facts": [
            "不联网、不弹窗：无开屏广告、无需账号，打开直接练琴",
            "16 秒适应你的手机：按提示弹 4 个和弦，自动校准你手机的麦克风",
            "换手机不怕丢：离线打包全部谱子和练习记录，新手机直接导入",
        ],
        "footnote": "Android 候选版 v4.4.1-rc1 · 当前核心功能全免费，无自动续费订阅",
        "intent": "把原 P6“换机/标定”配角退回支撑项，正面回答“这 App 到底有什么、免费吗、去哪搜”。",
        "compliance": "已核对：明确写出 Android 与中英文搜索名，零虚假下载量/推荐徽章。",
    },
]


def img_to_jpeg_uri(path: Path, max_w: int = 960, quality: int = 86) -> str:
    im = Image.open(path).convert("RGB")
    if im.width > max_w:
        new_h = int(round(im.height * (max_w / im.width)))
        im = im.resize((max_w, new_h), Image.Resampling.LANCZOS)
    buf = io.BytesIO()
    im.save(buf, format="JPEG", quality=quality, optimize=True)
    return "data:image/jpeg;base64," + base64.b64encode(buf.getvalue()).decode("ascii")


def md_inline_simple(text: str) -> str:
    s = html_mod.escape(text)
    s = re.sub(r"\*\*(.+?)\*\*", r"<strong>\1</strong>", s)
    s = re.sub(r"`([^`]+)`", r"<code>\1</code>", s)
    return s


def render_md_basic(md_text: str) -> str:
    lines = md_text.splitlines()
    out: list[str] = []
    in_list = False
    in_table = False
    in_quote = False

    def close_blocks() -> None:
        nonlocal in_list, in_table, in_quote
        if in_list:
            out.append("</ul>")
            in_list = False
        if in_table:
            out.append("</tbody></table></div>")
            in_table = False
        if in_quote:
            out.append("</blockquote>")
            in_quote = False

    for line in lines:
        stripped = line.strip()
        if not stripped:
            close_blocks()
            continue
        if stripped == "---":
            close_blocks()
            out.append("<hr/>")
            continue
        if stripped.startswith("|") and stripped.endswith("|"):
            cells = [c.strip() for c in stripped.strip("|").split("|")]
            if all(re.match(r"^:?-{2,}:?$", c) for c in cells):
                continue
            if not in_table:
                close_blocks()
                out.append('<div class="tbl-wrap"><table><thead><tr>' + "".join(f"<th>{md_inline_simple(c)}</th>" for c in cells) + "</tr></thead><tbody>")
                in_table = True
            else:
                out.append("<tr>" + "".join(f"<td>{md_inline_simple(c)}</td>" for c in cells) + "</tr>")
            continue
        if stripped.startswith("> "):
            if not in_quote:
                close_blocks()
                out.append("<blockquote>")
                in_quote = True
            out.append(f"<p>{md_inline_simple(stripped[2:])}</p>")
            continue
        if stripped.startswith("### "):
            close_blocks()
            out.append(f"<h4>{md_inline_simple(stripped[4:])}</h4>")
            continue
        if stripped.startswith("## "):
            close_blocks()
            out.append(f"<h3>{md_inline_simple(stripped[3:])}</h3>")
            continue
        if stripped.startswith("# "):
            close_blocks()
            continue
        if re.match(r"^[-*]\s+", stripped):
            if not in_list:
                close_blocks()
                out.append("<ul>")
                in_list = True
            out.append(f"<li>{md_inline_simple(re.sub(r'^[-*]\s+', '', stripped))}</li>")
            continue
        if re.match(r"^\d+[.、]\s*", stripped) or stripped.startswith(("1️⃣", "2️⃣", "3️⃣", "4️⃣")):
            close_blocks()
            out.append(f'<p class="para-tight">{md_inline_simple(stripped)}</p>')
            continue
        close_blocks()
        out.append(f"<p>{md_inline_simple(stripped)}</p>")
    close_blocks()
    return "\n".join(out)


def extract_copy_sections(copy_md: str) -> list[tuple[str, str]]:
    parts = re.split(r"(?m)^##\s+", copy_md)
    sections: list[tuple[str, str]] = []
    for part in parts[1:]:
        title, _, body = part.partition("\n")
        sections.append((title.strip(), body.strip()))
    return sections


def build_zips() -> tuple[Path, Path]:
    posters_zip = OUT_DIR / "DaishuTuner-4.4-Posters-HD.zip"
    with zipfile.ZipFile(posters_zip, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for name in [c["file"] for c in POSTER_CARDS] + ["contact-sheet-6up.png"]:
            p = POSTERS_DIR / name
            if p.exists():
                zf.write(p, arcname=f"posters/{name}")

    raw_zip = OUT_DIR / "DaishuTuner-4.4-RawVisuals-Appendix.zip"
    with zipfile.ZipFile(raw_zip, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for c in POSTER_CARDS:
            p = RAW_DIR / c["raw"]
            if p.exists():
                zf.write(p, arcname=f"raw-visuals/{c['raw']}")

    return posters_zip, raw_zip


def build_html() -> str:
    cs_uri = img_to_jpeg_uri(POSTERS_DIR / "contact-sheet-6up.png", max_w=1600, quality=88)
    copy_md = (ROOT / "copywriting-master.md").read_text(encoding="utf-8")
    strategy_md = (ROOT / "tri-agent-strategy-and-brief.md").read_text(encoding="utf-8")

    # Build P1-P6 cards
    cards_html = []
    raw_pairs_html = []
    for c in POSTER_CARDS:
        poster_uri = img_to_jpeg_uri(POSTERS_DIR / c["file"], max_w=820, quality=86)
        raw_uri = img_to_jpeg_uri(RAW_DIR / c["raw"], max_w=540, quality=82)
        facts_li = "".join(f"<li>{html_mod.escape(f)}</li>" for f in c["facts"])
        cards_html.append(
            f"""
            <article class="poster-card page-break-avoid" id="poster-{c['num'].lower()}">
              <div class="poster-visual">
                <img src="{poster_uri}" alt="{html_mod.escape(c['num'] + ' ' + c['headline'])}" />
                <div class="file-cap mono">{html_mod.escape(c['file'])} · 2400×3200 PNG</div>
              </div>
              <div class="poster-meta">
                <div class="meta-top">
                  <span class="num-pill mono">{c['num']}</span>
                  <span class="role-tag">{html_mod.escape(c['role'])}</span>
                  <span class="theme-tag">{html_mod.escape(c['theme'])}</span>
                </div>
                <h3>{html_mod.escape(c['headline'])}</h3>
                <p class="subline">{html_mod.escape(c['sub'])}</p>
                <div class="meta-block">
                  <div class="block-label">核心事实证据</div>
                  <ul class="fact-list">{facts_li}</ul>
                </div>
                <div class="meta-block footnote-box">
                  <div class="block-label">底部诚实脚注</div>
                  <p>{html_mod.escape(c['footnote'])}</p>
                </div>
                <div class="meta-grid-2">
                  <div class="note-box">
                    <div class="block-label">设计意图与承接</div>
                    <p>{html_mod.escape(c['intent'])}</p>
                  </div>
                  <div class="note-box compliance">
                    <div class="block-label">合规核验</div>
                    <p>{html_mod.escape(c['compliance'])}</p>
                  </div>
                </div>
                <div class="review-prompt mono">评审打标：[ ] 通过 &nbsp;&nbsp;[ ] 改字 &nbsp;&nbsp;[ ] 调图 &nbsp;&nbsp;批注：________________</div>
              </div>
            </article>
            """
        )
        raw_pairs_html.append(
            f"""
            <div class="raw-pair page-break-avoid">
              <div class="raw-pair-head mono">{c['num']} · AI 无文字影棚底图 vs Playwright 精密合成成片</div>
              <div class="raw-pair-grid">
                <figure><img src="{raw_uri}" alt="{c['raw']}"/><figcaption class="mono">raw-visuals/{c['raw']}</figcaption></figure>
                <figure><img src="{poster_uri}" alt="{c['file']}"/><figcaption class="mono">posters/{c['file']}</figcaption></figure>
              </div>
            </div>
            """
        )

    # Copy sections (skip section 1 table since already paired visually above, keep or show all cleanly)
    copy_blocks_html = []
    for idx, (sec_title, sec_body) in enumerate(extract_copy_sections(copy_md), start=1):
        escaped_raw = html_mod.escape(sec_body)
        copy_blocks_html.append(
            f"""
            <section class="copy-sec page-break-before-opt" id="copy-{idx}">
              <div class="copy-sec-head">
                <h3>{html_mod.escape(sec_title)}</h3>
                <button class="copy-btn no-print" data-copy-target="raw-copy-{idx}">一键复制本节文案</button>
              </div>
              <div class="copy-body">{render_md_basic(sec_body)}</div>
              <textarea id="raw-copy-{idx}" class="hidden-copy" readonly>{escaped_raw}</textarea>
            </section>
            """
        )

    strategy_sections = extract_copy_sections(strategy_md)
    strategy_html = ""
    for sec_title, sec_body in strategy_sections:
        if any(k in sec_title for k in ("色彩", "视觉", "合规", "定位", "核心")):
            strategy_html += f'<div class="strat-block page-break-avoid"><h3>{html_mod.escape(sec_title)}</h3>{render_md_basic(sec_body)}</div>'

    return f"""<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>袋鼠调音 DaishuTuner v4.4.1-rc1 · 内部评审文档</title>
<style>
  :root {{
    --bg: #0B0F17;
    --surface: #111827;
    --surface-2: #161F30;
    --border: rgba(248,250,252,0.10);
    --ink: #F8FAFC;
    --muted: #94A3B8;
    --emerald: #10B981;
    --emerald-l: #34D399;
    --amber: #FBBF24;
  }}
  * {{ box-sizing: border-box; }}
  body {{
    margin: 0;
    background: var(--bg);
    color: var(--ink);
    font-family: -apple-system, "PingFang SC", "Hiragino Sans GB", "Helvetica Neue", sans-serif;
    line-height: 1.6;
    -webkit-font-smoothing: antialiased;
  }}
  .mono {{ font-family: "SF Mono", "SFNSMono", Menlo, Consolas, monospace; font-variant-numeric: tabular-nums; }}
  .wrap {{ max-width: 1180px; margin: 0 auto; padding: 32px 24px 80px; }}
  header.hero {{
    border: 1px solid var(--border);
    background: linear-gradient(135deg, #0E1522 0%, #0B0F17 100%);
    border-radius: 16px;
    padding: 32px 34px;
    margin-bottom: 24px;
  }}
  .eyebrow {{ color: var(--emerald-l); font-size: 12px; letter-spacing: 0.16em; text-transform: uppercase; font-weight: 700; margin-bottom: 10px; }}
  h1 {{ margin: 0 0 10px; font-size: 32px; letter-spacing: -0.02em; }}
  .lead {{ margin: 0 0 18px; color: #CBD5E1; font-size: 15px; max-width: 820px; }}
  .stat-row {{ display: flex; flex-wrap: wrap; gap: 10px; }}
  .stat-chip {{
    border: 1px solid rgba(52,211,153,0.28);
    background: rgba(16,185,129,0.10);
    color: var(--emerald-l);
    font-size: 12px;
    padding: 5px 12px;
    border-radius: 999px;
    font-weight: 600;
  }}
  nav.toc {{
    display: flex; flex-wrap: wrap; gap: 10px;
    margin-bottom: 26px; padding: 12px 16px;
    background: var(--surface); border: 1px solid var(--border); border-radius: 12px;
    position: sticky; top: 10px; z-index: 20;
  }}
  nav.toc a {{
    color: #CBD5E1; text-decoration: none; font-size: 13px; padding: 5px 11px;
    border-radius: 6px; border: 1px solid transparent;
  }}
  nav.toc a:hover {{ color: var(--ink); border-color: var(--border); background: var(--surface-2); }}
  section.block {{ margin-bottom: 34px; }}
  h2.sec-title {{
    font-size: 22px; margin: 0 0 14px; padding-bottom: 10px;
    border-bottom: 1px solid var(--border);
    display: flex; align-items: center; gap: 10px;
  }}
  h2.sec-title .idx {{ color: var(--emerald-l); font-size: 14px; }}
  .guide-banner {{
    background: rgba(251,191,36,0.08); border: 1px solid rgba(251,191,36,0.28);
    border-radius: 12px; padding: 14px 18px; margin-bottom: 20px; font-size: 14px; color: #FDE68A;
  }}
  .contact-sheet {{ width: 100%; border-radius: 12px; border: 1px solid var(--border); display: block; }}
  .poster-card {{
    display: grid; grid-template-columns: 330px 1fr; gap: 24px;
    background: var(--surface); border: 1px solid var(--border); border-radius: 14px;
    padding: 20px; margin-bottom: 22px;
  }}
  .poster-visual img {{ width: 100%; border-radius: 10px; border: 1px solid rgba(255,255,255,0.12); display: block; }}
  .file-cap {{ margin-top: 8px; font-size: 11px; color: var(--muted); text-align: center; }}
  .meta-top {{ display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 10px; }}
  .num-pill {{ background: var(--emerald); color: #042F2E; font-weight: 800; font-size: 12px; padding: 3px 9px; border-radius: 5px; }}
  .role-tag {{ font-size: 12px; color: var(--emerald-l); border: 1px solid rgba(52,211,153,0.3); padding: 2px 9px; border-radius: 5px; }}
  .theme-tag {{ font-size: 12px; color: var(--muted); }}
  .poster-meta h3 {{ margin: 4px 0 8px; font-size: 24px; letter-spacing: -0.02em; }}
  .subline {{ margin: 0 0 14px; color: #CBD5E1; font-size: 14px; }}
  .meta-block {{ margin-bottom: 12px; }}
  .block-label {{ font-size: 11px; font-weight: 700; letter-spacing: 0.08em; color: var(--muted); text-transform: uppercase; margin-bottom: 5px; }}
  .fact-list {{ margin: 0; padding-left: 18px; font-size: 13.5px; color: #E2E8F0; }}
  .fact-list li {{ margin-bottom: 4px; }}
  .footnote-box {{ background: rgba(255,255,255,0.03); border-left: 3px solid var(--muted); padding: 8px 12px; border-radius: 0 6px 6px 0; }}
  .footnote-box p {{ margin: 0; font-size: 12.5px; color: #CBD5E1; }}
  .meta-grid-2 {{ display: grid; grid-template-columns: 1fr 1fr; gap: 12px; margin-top: 12px; }}
  .note-box {{ background: var(--surface-2); border: 1px solid var(--border); border-radius: 8px; padding: 10px 12px; }}
  .note-box.compliance {{ border-color: rgba(16,185,129,0.28); background: rgba(16,185,129,0.05); }}
  .note-box p {{ margin: 0; font-size: 12.5px; color: #CBD5E1; }}
  .review-prompt {{ margin-top: 14px; padding-top: 10px; border-top: 1px dashed var(--border); font-size: 12px; color: var(--muted); }}
  .copy-sec {{
    background: var(--surface); border: 1px solid var(--border); border-radius: 14px;
    padding: 20px 24px; margin-bottom: 18px;
  }}
  .copy-sec-head {{ display: flex; justify-content: space-between; align-items: center; gap: 12px; border-bottom: 1px solid var(--border); padding-bottom: 10px; margin-bottom: 14px; }}
  .copy-sec-head h3 {{ margin: 0; font-size: 18px; color: var(--emerald-l); }}
  .copy-btn {{
    background: rgba(16,185,129,0.14); color: var(--emerald-l); border: 1px solid rgba(52,211,153,0.34);
    border-radius: 6px; padding: 5px 12px; font-size: 12px; font-weight: 600; cursor: pointer;
  }}
  .copy-btn:hover {{ background: var(--emerald); color: #042F2E; }}
  .hidden-copy {{ position: absolute; left: -9999px; }}
  .copy-body p, .strat-block p {{ margin: 0 0 10px; font-size: 13.5px; color: #E2E8F0; }}
  .copy-body h3, .strat-block h3 {{ margin: 16px 0 8px; font-size: 16px; color: #F8FAFC; }}
  .copy-body h4, .strat-block h4 {{ margin: 14px 0 6px; font-size: 14.5px; color: var(--amber); }}
  .copy-body ul, .strat-block ul {{ margin: 0 0 10px; padding-left: 20px; font-size: 13.5px; color: #E2E8F0; }}
  .copy-body li, .strat-block li {{ margin-bottom: 4px; }}
  .copy-body blockquote {{ margin: 8px 0 12px; padding: 10px 14px; border-left: 3px solid var(--emerald); background: rgba(16,185,129,0.06); border-radius: 0 8px 8px 0; }}
  .copy-body blockquote p {{ margin: 0 0 6px; font-size: 13px; color: #CBD5E1; }}
  .copy-body code, .strat-block code {{ background: rgba(248,250,252,0.09); padding: 1px 5px; border-radius: 4px; font-family: "SF Mono", Menlo, monospace; font-size: 12px; color: #FDE68A; }}
  .tbl-wrap {{ overflow-x: auto; margin: 10px 0 14px; }}
  table {{ width: 100%; border-collapse: collapse; font-size: 12.5px; }}
  th, td {{ border: 1px solid var(--border); padding: 8px 10px; text-align: left; vertical-align: top; }}
  th {{ background: var(--surface-2); color: var(--emerald-l); font-weight: 700; }}
  .strat-block {{ background: var(--surface); border: 1px solid var(--border); border-radius: 12px; padding: 18px 22px; margin-bottom: 16px; }}
  details.appendix {{ background: var(--surface); border: 1px solid var(--border); border-radius: 14px; padding: 16px 20px; }}
  details.appendix summary {{ cursor: pointer; font-weight: 700; font-size: 15px; color: #CBD5E1; }}
  .raw-pair {{ margin-top: 18px; padding-top: 14px; border-top: 1px solid var(--border); }}
  .raw-pair-head {{ font-size: 12px; color: var(--emerald-l); margin-bottom: 10px; }}
  .raw-pair-grid {{ display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }}
  .raw-pair-grid figure {{ margin: 0; }}
  .raw-pair-grid img {{ width: 100%; border-radius: 8px; border: 1px solid var(--border); display: block; }}
  .raw-pair-grid figcaption {{ font-size: 11px; color: var(--muted); margin-top: 6px; text-align: center; }}
  footer {{ text-align: center; color: var(--muted); font-size: 12px; margin-top: 32px; border-top: 1px solid var(--border); padding-top: 16px; }}

  @media (max-width: 820px) {{
    .poster-card {{ grid-template-columns: 1fr; }}
    .meta-grid-2 {{ grid-template-columns: 1fr; }}
    .raw-pair-grid {{ grid-template-columns: 1fr; }}
  }}
  @media print {{
    body {{ background: #0B0F17 !important; -webkit-print-color-adjust: exact; print-color-adjust: exact; }}
    .wrap {{ max-width: 100%; padding: 8px 10px 20px; }}
    .no-print, nav.toc {{ display: none !important; }}
    .contact-sheet {{ max-height: 175mm; width: auto; margin: 0 auto; }}
    .poster-card {{ grid-template-columns: 270px 1fr; gap: 16px; padding: 14px; margin-bottom: 16px; page-break-inside: avoid; break-inside: avoid; }}
    .page-break-avoid {{ page-break-inside: avoid; break-inside: avoid; }}
    .page-break-before {{ page-break-before: always; break-before: page; }}
    .copy-sec {{ padding: 14px 16px; }}
    details.appendix {{ display: block; }}
  }}
</style>
</head>
<body>
  <div class="wrap">
    <header class="hero">
      <div class="eyebrow mono">DAISHUTUNER v4.4.1-rc1 · INTERNAL REVIEW PACK · V2</div>
      <h1>袋鼠调音 6 张海报与双轨文案 · 内部评审稿（v2 人话版）</h1>
      <p class="lead">已按 PM 与营销视角彻底去 AI 味与技术黑话：<strong>大众吉他手线</strong>（海报 / 小红书 / 朋友圈 / Play 商店）只说人话；<strong>极客工程线</strong>（酷安 / 即刻 / V2EX / r/androidapps）单独保留硬核参数。建议评审时按 <strong>P1–P6</strong> 编号批注。</p>
      <div class="stat-row mono">
        <span class="stat-chip">包名 com.daishu.tuner</span>
        <span class="stat-chip">版本 4.4.1-rc1 (21)</span>
        <span class="stat-chip">6 张 3:4 · 2400×3200 PNG</span>
        <span class="stat-chip">Antigravity × Cursor × CodeBuddy</span>
        <span class="stat-chip">合规扫描 0 违禁词</span>
      </div>
    </header>

    <nav class="toc no-print">
      <a href="#sec-overview">01 总览与缩略图</a>
      <a href="#sec-cards">02 P1–P6 逐张评审</a>
      <a href="#sec-copy">03 全渠道文案</a>
      <a href="#sec-strategy">04 策略与合规红线</a>
      <a href="#sec-appendix">05 附录：无文字底图对照</a>
    </nav>

    <section class="block" id="sec-overview">
      <h2 class="sec-title"><span class="idx mono">01</span> 6 图总览与小红书 120px 缩略检验条</h2>
      <div class="guide-banner">
        <strong>评审方式建议：</strong>先看下面总览确认整体调性和 P5 日间白底破局节奏，再向下逐张核对 P1–P6 文案与合规脚注。<strong>不要把 raw-visuals 单独甩群里</strong>，它已折叠收在文末附录，供设计同学核对构图裁切使用。
      </div>
      <img class="contact-sheet" src="{cs_uri}" alt="DaishuTuner 6-Poster Contact Sheet" />
    </section>

    <section class="block page-break-before" id="sec-cards">
      <h2 class="sec-title"><span class="idx mono">02</span> P1–P6 逐张海报评审卡</h2>
      {"".join(cards_html)}
    </section>

    <section class="block page-break-before" id="sec-copy">
      <h2 class="sec-title"><span class="idx mono">03</span> 全渠道宣发文案终稿（支持一键复制）</h2>
      {"".join(copy_blocks_html)}
    </section>

    <section class="block page-break-before" id="sec-strategy">
      <h2 class="sec-title"><span class="idx mono">04</span> 品牌定位、视觉规范与合规红线</h2>
      {strategy_html}
    </section>

    <section class="block page-break-before" id="sec-appendix">
      <h2 class="sec-title"><span class="idx mono">05</span> 附录：无文字 AI 影棚底图 vs 成片对照</h2>
      <details class="appendix">
        <summary>展开查看 P1–P6 原始无文字底图（raw-visuals/）与合成成片对照（仅设计评审按需展开）</summary>
        {"".join(raw_pairs_html)}
      </details>
    </section>

    <footer class="mono">
      Generated for internal review · DaishuTuner v4.4.1-rc1 · High-res files: DaishuTuner-4.4-Posters-HD.zip &amp; DaishuTuner-4.4-RawVisuals-Appendix.zip
    </footer>
  </div>

  <script>
    document.querySelectorAll('.copy-btn').forEach((btn) => {{
      btn.addEventListener('click', async () => {{
        const target = document.getElementById(btn.dataset.copyTarget);
        if (!target) return;
        try {{
          await navigator.clipboard.writeText(target.value);
        }} catch (e) {{
          target.select();
          document.execCommand('copy');
        }}
        const old = btn.textContent;
        btn.textContent = '已复制 ✓';
        setTimeout(() => btn.textContent = old, 1400);
      }});
    }});
  </script>
</body>
</html>
"""


def main() -> None:
    posters_zip, raw_zip = build_zips()
    html_content = build_html()
    html_path = OUT_DIR / "DaishuTuner-4.4-Internal-Review.html"
    html_path.write_text(html_content, encoding="utf-8")

    pdf_path = OUT_DIR / "DaishuTuner-4.4-Internal-Review.pdf"
    # Render PDF with appendix collapsed skipped so PDF stays crisp and focused
    with sync_playwright() as pw:
        browser = pw.chromium.launch()
        page = browser.new_page(viewport={"width": 1240, "height": 1754})
        page.goto(html_path.as_uri(), wait_until="load")
        page.evaluate("() => document.fonts.ready")
        page.wait_for_timeout(150)
        page.pdf(
            path=str(pdf_path),
            format="A4",
            print_background=True,
            margin={"top": "10mm", "right": "10mm", "bottom": "12mm", "left": "10mm"},
        )
        browser.close()

    for p in (html_path, pdf_path, posters_zip, raw_zip):
        print(f"[OK] {p.name} -> {p.stat().st_size // 1024} KB")


if __name__ == "__main__":
    main()
