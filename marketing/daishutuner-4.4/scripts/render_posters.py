#!/usr/bin/env python3
"""DaishuTuner v4.4.1-rc1 Flagship 3:4 Poster Compositor — v2 Human-First Edition.

Zero engineer jargon, zero AI parallelisms. Natural Chinese spoken from a real
guitar player's point of view, composited over 6 studio AI key visuals.

Output (2400x3200 PNG):
  posters/01-open-and-tune.png
  posters/02-tuner-safety.png
  posters/03-capo-and-tabs.png
  posters/04-record-and-review-daylight.png
  posters/05-virtual-guitar.png
  posters/06-quiet-tool-free.png
  posters/contact-sheet-6up.png
"""

from __future__ import annotations

import base64
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parent.parent
RAW_DIR = ROOT / "raw-visuals"
OUT_DIR = ROOT / "posters"
OUT_DIR.mkdir(parents=True, exist_ok=True)

VIEWPORT_W = 1200
VIEWPORT_H = 1600
SCALE = 2

BRAND_ICON_SVG = """
<svg viewBox="0 0 108 108" width="46" height="46" aria-hidden="true">
  <rect x="0" y="0" width="108" height="108" rx="26" fill="#0B0F17" stroke="rgba(52,211,153,0.32)" stroke-width="2"/>
  <circle cx="54" cy="54" r="41" fill="#111C2E"/>
  <path d="M54,26C69,26 78,34 78,47C78,61 65,78 54,82C43,78 30,61 30,47C30,34 39,26 54,26Z"
        fill="#10B981" stroke="#34D399" stroke-width="2.5"/>
  <path d="M47,36v13a7,7 0 0,0 14,0V36M54,56v14"
        fill="none" stroke="#042F2E" stroke-width="4.4" stroke-linecap="round" stroke-linejoin="round"/>
  <circle cx="54" cy="35" r="3.2" fill="#FBBF24"/>
</svg>
"""

GRAIN_SVG_DATA = """
<svg xmlns='http://www.w3.org/2000/svg' width='240' height='240'>
  <filter id='n'>
    <feTurbulence type='fractalNoise' baseFrequency='0.85' numOctaves='3' seed='42' stitchTiles='stitch'/>
    <feColorMatrix type='saturate' values='0'/>
  </filter>
  <rect width='100%' height='100%' filter='url(%23n)'/>
</svg>
""".strip().replace("\n", "")


def img_to_data_uri(path: Path) -> str:
    if not path.exists():
        raise FileNotFoundError(f"Missing raw key visual: {path}")
    b64 = base64.b64encode(path.read_bytes()).decode("ascii")
    return f"data:image/png;base64,{b64}"


# --- Plain-Chinese Precision Micro-UI Widgets (zero technical jargon) ---

WIDGET_P1 = """
<div class="ui-card">
  <div class="ui-card-head">
    <span class="ui-dot emerald"></span>
    <span class="ui-card-title">手机权限实查 · 纯离线</span>
    <span class="ui-pill-ok">干净好用</span>
  </div>
  <div class="perm-list">
    <div class="perm-row">
      <div class="perm-key">联网权限</div>
      <div class="perm-val emerald">未申请</div>
    </div>
    <div class="perm-row">
      <div class="perm-key">开屏与弹窗广告</div>
      <div class="perm-val neutral">没有</div>
    </div>
    <div class="perm-row">
      <div class="perm-key">注册登录与会员墙</div>
      <div class="perm-val amber">没有</div>
    </div>
  </div>
</div>
"""

WIDGET_P2 = """
<div class="ui-card">
  <div class="ui-card-head">
    <span class="ui-dot amber"></span>
    <span class="ui-card-title">实时调音表盘</span>
    <span class="ui-badge-amber mono">A4 440 Hz · 变调夹 0</span>
  </div>
  <div class="tuner-widget">
    <svg viewBox="0 0 560 172" class="tuner-svg" aria-hidden="true">
      <path d="M46 144 A234 234 0 0 1 514 144" fill="none" stroke="rgba(148,163,184,0.22)" stroke-width="6" stroke-linecap="round"/>
      <path d="M234 26 A234 234 0 0 1 326 26" fill="none" stroke="#10B981" stroke-width="8" stroke-linecap="round"/>
      <path d="M412 52 A234 234 0 0 1 514 144" fill="none" stroke="#FBBF24" stroke-width="7" stroke-linecap="round" stroke-dasharray="6 8"/>
      <g stroke="rgba(248,250,252,0.45)" stroke-width="2" stroke-linecap="round">
        <line x1="280" y1="8" x2="280" y2="28"/>
        <line x1="164" y1="32" x2="173" y2="50"/>
        <line x1="396" y1="32" x2="387" y2="50"/>
        <line x1="86" y1="90" x2="102" y2="102"/>
        <line x1="474" y1="90" x2="458" y2="102"/>
      </g>
      <line x1="280" y1="146" x2="344" y2="42" stroke="#FBBF24" stroke-width="4" stroke-linecap="round"/>
      <circle cx="344" cy="42" r="7" fill="#FBBF24"/>
      <circle cx="280" cy="146" r="10" fill="#0B0F17" stroke="#34D399" stroke-width="3"/>
      <text x="52" y="168" fill="#94A3B8" font-family="SF Mono, Menlo, monospace" font-size="14">-50¢</text>
      <text x="270" y="54" fill="#34D399" font-family="SF Mono, Menlo, monospace" font-size="14" font-weight="700">0¢</text>
      <text x="466" y="168" fill="#FBBF24" font-family="SF Mono, Menlo, monospace" font-size="14">+50¢</text>
      <text x="148" y="120" fill="#F8FAFC" font-family="SF Mono, Menlo, monospace" font-size="30" font-weight="700">E2</text>
      <text x="148" y="144" fill="#94A3B8" font-family="SF Mono, Menlo, monospace" font-size="13">82.4 Hz</text>
      <text x="330" y="118" fill="#FBBF24" font-family="-apple-system, PingFang SC, sans-serif" font-size="17" font-weight="700">+18¢ 慢点回松</text>
      <text x="330" y="144" fill="#94A3B8" font-family="-apple-system, PingFang SC, sans-serif" font-size="13">6 弦 · 调音示意</text>
    </svg>
    <div class="guard-grid">
      <div class="guard-chip">拉太紧提醒</div>
      <div class="guard-chip">高八度拦截</div>
      <div class="guard-chip">拧反方向提醒</div>
      <div class="guard-chip">拧错旁弦提醒</div>
    </div>
  </div>
</div>
"""

WIDGET_P3 = """
<div class="ui-card">
  <div class="ui-card-head">
    <span class="ui-dot amber"></span>
    <span class="ui-card-title">自动变调夹建议</span>
    <span class="ui-pill-ok">谱子只存手机</span>
  </div>
  <div class="capo-banner">
    <div class="capo-title">例：夹第 <strong>3</strong> 品 · 少按 <strong>2</strong> 个大横按</div>
    <div class="capo-map mono">
      <span class="map-chip">F → D</span>
      <span class="map-chip">Bb → G</span>
      <span class="map-chip muted">0–9 品</span>
    </div>
  </div>
  <div class="fmt-row">
    <span class="fmt-chip mono">.gp (GP7/8)</span>
    <span class="fmt-chip mono">.gp3–.gp5</span>
    <span class="fmt-chip mono">MusicXML</span>
    <span class="fmt-chip">双行词谱</span>
  </div>
  <div class="capo-sub">
    <span>自带 64 首练习曲</span>
    <span class="amber-txt">自己的谱子离线无限导</span>
  </div>
</div>
"""

WAVE_HEIGHTS = [
    18, 28, 56, 72, 44, 24, 20, 62, 78, 58, 30, 22,
    46, 80, 64, 34, 22, 66, 74, 48, 26, 20, 52, 68,
    42, 24, 60, 76, 54, 32, 22, 16,
]
WAVE_BARS_SVG = []
for idx, h in enumerate(WAVE_HEIGHTS):
    x = 12 + idx * 17
    y = 112 - h
    if idx in (2, 3):
        color = "#D97706"
    elif idx in (13, 14):
        color = "#059669"
    elif idx in (26, 27):
        color = "#DC2626"
    else:
        color = "#CBD5E1"
    WAVE_BARS_SVG.append(f'<rect x="{x}" y="{y}" width="10" height="{h}" rx="3" fill="{color}"/>')

WIDGET_P4 = f"""
<div class="ui-card day">
  <div class="ui-card-head day">
    <span class="ui-dot emerald-dark"></span>
    <span class="ui-card-title day">实琴录音复盘 · 对齐节拍</span>
    <span class="ui-badge-day">等你模式 · 0.7× → 1.0×</span>
  </div>
  <svg viewBox="0 0 564 140" class="wave-svg" aria-hidden="true">
    {"".join(WAVE_BARS_SVG)}
    <line x1="68" y1="22" x2="68" y2="114" stroke="#D97706" stroke-width="2" stroke-dasharray="3 3"/>
    <circle cx="68" cy="18" r="4.5" fill="#D97706"/>
    <text x="79" y="22" fill="#B45309" font-family="-apple-system, PingFang SC, sans-serif" font-size="14" font-weight="700">偏早 · C</text>

    <line x1="255" y1="22" x2="255" y2="114" stroke="#059669" stroke-width="2" stroke-dasharray="3 3"/>
    <circle cx="255" cy="18" r="4.5" fill="#059669"/>
    <text x="266" y="22" fill="#047857" font-family="-apple-system, PingFang SC, sans-serif" font-size="14" font-weight="700">正好 · G</text>

    <line x1="476" y1="22" x2="476" y2="114" stroke="#DC2626" stroke-width="2" stroke-dasharray="3 3"/>
    <circle cx="476" cy="18" r="4.5" fill="#DC2626"/>
    <text x="486" y="22" fill="#B91C1C" font-family="-apple-system, PingFang SC, sans-serif" font-size="14" font-weight="700">偏晚 · F</text>

    <text x="12" y="135" fill="#64748B" font-family="-apple-system, PingFang SC, sans-serif" font-size="12.5">卡壳 2 小节自动放慢循环，练顺了再慢慢提回原速</text>
  </svg>
</div>
"""

WIDGET_P5 = """
<div class="ui-card" style="max-width: 536px;">
  <div class="ui-card-head">
    <span class="ui-dot emerald"></span>
    <span class="ui-card-title">手机虚拟吉他 · 真琴采样离线弹</span>
    <span class="ui-pill-ok">免下载</span>
  </div>
  <div class="timbre-row">
    <span class="timbre active">钢弦</span>
    <span class="timbre">尼龙</span>
    <span class="timbre">电清音</span>
    <span class="timbre">电过载</span>
    <span class="timbre">尤克里里</span>
    <span class="timbre">贝斯</span>
  </div>
  <div class="vg-body">
    <svg viewBox="0 0 182 130" class="chord-svg" aria-hidden="true">
      <text x="18" y="14" fill="#34D399" font-family="SF Mono, Menlo, monospace" font-size="14" font-weight="700">C Major</text>
      <text x="16" y="37" fill="#94A3B8" font-family="SF Mono, Menlo, monospace" font-size="12">×</text>
      <text x="100" y="37" fill="#94A3B8" font-family="SF Mono, Menlo, monospace" font-size="12">○</text>
      <text x="156" y="37" fill="#94A3B8" font-family="SF Mono, Menlo, monospace" font-size="12">○</text>
      <g stroke="rgba(148,163,184,0.45)" stroke-width="1.5">
        <line x1="20" y1="44" x2="20" y2="118"/>
        <line x1="48" y1="44" x2="48" y2="118"/>
        <line x1="76" y1="44" x2="76" y2="118"/>
        <line x1="104" y1="44" x2="104" y2="118"/>
        <line x1="132" y1="44" x2="132" y2="118"/>
        <line x1="160" y1="44" x2="160" y2="118"/>
      </g>
      <line x1="20" y1="44" x2="160" y2="44" stroke="#F8FAFC" stroke-width="3.5"/>
      <g stroke="rgba(148,163,184,0.28)" stroke-width="1.2">
        <line x1="20" y1="68" x2="160" y2="68"/>
        <line x1="20" y1="92" x2="160" y2="92"/>
        <line x1="20" y1="116" x2="160" y2="116"/>
      </g>
      <circle cx="48" cy="104" r="7.5" fill="#10B981"/>
      <circle cx="76" cy="80" r="7.5" fill="#10B981"/>
      <circle cx="132" cy="56" r="7.5" fill="#FBBF24"/>
    </svg>
    <div class="vg-meta">
      <div class="vg-stat">
        <span class="vg-k">常用和弦练习</span>
        <span class="vg-v mono">C · G · Am · F</span>
      </div>
      <div class="vg-stat">
        <span class="vg-k">发声方式</span>
        <span class="vg-v">内置真琴采样，打开就响</span>
      </div>
      <div class="vg-stat">
        <span class="vg-k">顺手功能</span>
        <span class="vg-v">拨弦、扫弦、本地录音回放</span>
      </div>
    </div>
  </div>
</div>
"""

WIDGET_P6 = """
<div class="ui-card">
  <div class="ui-card-head">
    <span class="ui-dot emerald"></span>
    <span class="ui-card-title">袋鼠调音 v4.4.1-rc1 · 核心清单</span>
    <span class="ui-pill-ok">零广告</span>
  </div>
  <div class="val-grid">
    <div class="val-cell">
      <div class="val-title">调音防误拧</div>
      <div class="val-sub">吉他 / 贝斯 / 尤克里里，四重提醒</div>
    </div>
    <div class="val-cell">
      <div class="val-title">自带谱离线练</div>
      <div class="val-sub">变调夹计算 + 导你自己的谱</div>
    </div>
    <div class="val-cell">
      <div class="val-title">录音对齐复盘</div>
      <div class="val-sub">慢练卡点 + 早 / 准 / 晚回放</div>
    </div>
    <div class="val-cell">
      <div class="val-title">换机一键打包</div>
      <div class="val-sub">谱子、调弦、录音全部带走</div>
    </div>
  </div>
  <div class="cta-strip">
    <span>安卓搜 <strong>「袋鼠调音」</strong> · Google Play 搜 <strong>Daishu Tuner</strong></span>
  </div>
</div>
"""

POSTERS = [
    {
        "idx": "01 / 06",
        "raw": "p01_raw.png",
        "out": "01-open-and-tune.png",
        "theme": "dark",
        "eyebrow": "AD-FREE · OFFLINE · NO LOGIN",
        "h1": "打开就能调，<br>没广告，不登录。",
        "sub": "吉他、尤克里里、贝斯都能调。<br>连网络权限都没要，开飞行模式也能直接用。",
        "widget": WIDGET_P1,
        "facts": [
            ("打开就能调弦", "不看开屏倒计时，不怕手抖误点跳广告"),
            ("四类乐器一体", "民谣吉他、古典吉他、尤克里里、四弦贝斯"),
            ("现在全部免费", "核心调音与练琴功能全开，没有自动续费套路"),
        ],
        "footnote": "Android 测试版 v4.4.1-rc1 · 麦克风声音只留在手机里，不上传",
        "scrim": (
            "linear-gradient(180deg, rgba(11,15,23,0.94) 0%, rgba(11,15,23,0.82) 34%, "
            "rgba(11,15,23,0.42) 60%, rgba(11,15,23,0.92) 100%), "
            "linear-gradient(90deg, rgba(11,15,23,0.86) 0%, rgba(11,15,23,0.48) 56%, rgba(11,15,23,0.12) 100%)"
        ),
        "bg_pos": "center bottom",
    },
    {
        "idx": "02 / 06",
        "raw": "p02_raw.png",
        "out": "02-tuner-safety.png",
        "theme": "dark",
        "eyebrow": "STRING SAFETY ALERTS",
        "h1": "新手调弦，<br>最怕一拧就断。",
        "sub": "拉太紧、拧反了、或者拧错旁边那根弦，<br>都会马上提醒你松手。",
        "widget": WIDGET_P2,
        "facts": [
            ("14 套常用调弦", "标准、Drop D、DADGAD 等，也能自己定弦"),
            ("变调夹与标准音同步", "<span class='mono'>A4 415–465 Hz</span> 与变调夹 <span class='mono'>0–7</span> 品跟着走"),
            ("先听再调更稳", "点琴头能听标准参考音，看着指针慢慢拧"),
        ],
        "footnote": "注：按实时音高变化提醒防误拧；太旧生锈的琴弦仍需凭手感轻拧",
        "scrim": (
            "linear-gradient(180deg, rgba(11,15,23,0.94) 0%, rgba(11,15,23,0.80) 36%, "
            "rgba(11,15,23,0.38) 62%, rgba(11,15,23,0.92) 100%), "
            "linear-gradient(90deg, rgba(11,15,23,0.88) 0%, rgba(11,15,23,0.50) 56%, rgba(11,15,23,0.10) 100%)"
        ),
        "bg_pos": "right bottom",
    },
    {
        "idx": "03 / 06",
        "raw": "p04_raw.png",
        "out": "03-capo-and-tabs.png",
        "theme": "dark",
        "eyebrow": "HONEST CAPO · YOUR OWN TABS",
        "h1": "大横按按不动？<br>算好变调夹。",
        "sub": "不把 Fm 瞎改成 Am7 糊弄人。<br>老实算好夹第几品最顺手，也能导入你自己的谱。",
        "widget": WIDGET_P3,
        "facts": [
            ("真移调，不改味", "用变调夹把难按的和弦变顺手，不乱改和弦性质"),
            ("你自己的谱都能导", "支持常见 Guitar Pro、MusicXML 与双行词谱，不上传"),
            ("练完还能带走", "自带 <span class='mono'>64</span> 首练习曲，谱子也能再导出通用格式"),
        ],
        "footnote": "注：自带谱仅存你的手机；旧版加密 .gpx 暂不支持，请先导出 .gp 或 MusicXML",
        "scrim": (
            "linear-gradient(180deg, rgba(11,15,23,0.95) 0%, rgba(11,15,23,0.82) 38%, "
            "rgba(11,15,23,0.40) 64%, rgba(11,15,23,0.94) 100%), "
            "linear-gradient(90deg, rgba(11,15,23,0.88) 0%, rgba(11,15,23,0.52) 56%, rgba(11,15,23,0.12) 100%)"
        ),
        "bg_pos": "right bottom",
    },
    {
        "idx": "04 / 06",
        "raw": "p05_raw.png",
        "out": "04-record-and-review-daylight.png",
        "theme": "day",
        "eyebrow": "RECORD · REVIEW · DAYLIGHT MODE",
        "h1": "弹快还是慢了，<br>一听就明白。",
        "sub": "卡壳的地方放慢磨顺，弹完自动录下来回放。<br>大太阳下还能切白底看谱，不反光。",
        "widget": WIDGET_P4,
        "facts": [
            ("等你弹对再往下走", "卡壳的 2 小节先慢练，连续弹准自动提回原速"),
            ("弹完回放找毛病", "自动录下真琴声音，哪一拍抢了慢了标在波形上"),
            ("白天看谱不刺眼", "一键切换浅色白底高对比谱面，外放和耳机都能练"),
        ],
        "footnote": "注：外放伴奏已做抗串音处理，环境太吵时戴有线耳机跟弹会更准",
        "scrim": (
            "linear-gradient(180deg, rgba(246,244,238,0.95) 0%, rgba(246,244,238,0.86) 36%, "
            "rgba(246,244,238,0.48) 64%, rgba(246,244,238,0.92) 100%), "
            "linear-gradient(90deg, rgba(246,244,238,0.92) 0%, rgba(246,244,238,0.58) 56%, rgba(246,244,238,0.08) 100%)"
        ),
        "bg_pos": "right bottom",
    },
    {
        "idx": "05 / 06",
        "raw": "p03_raw.png",
        "out": "05-virtual-guitar.png",
        "theme": "dark",
        "eyebrow": "PLAY ANYWHERE · 6 TIMBRES",
        "h1": "出门没带琴，<br>手型也别生。",
        "sub": "通勤、宿舍、出差酒店——<br>手机上直接按和弦、练扫弦，不用另外下音色包。",
        "widget": WIDGET_P5,
        "facts": [
            ("6 种常见音色", "民谣、古典、电吉他、贝斯、尤克里里随时切"),
            ("碎片时间练转换", "坐地铁也能记指法、练和弦切换，不耽误手感"),
            ("录一段随时听", "弹完直接本机保存回放，没广告打断"),
        ],
        "footnote": "全音色已打包在 App 里，不占流量、不用二次下载",
        "scrim": (
            "linear-gradient(180deg, rgba(11,15,23,0.95) 0%, rgba(11,15,23,0.80) 36%, "
            "rgba(11,15,23,0.36) 62%, rgba(11,15,23,0.92) 100%), "
            "linear-gradient(90deg, rgba(11,15,23,0.86) 0%, rgba(11,15,23,0.46) 56%, rgba(11,15,23,0.10) 100%)"
        ),
        "bg_pos": "center bottom",
    },
    {
        "idx": "06 / 06",
        "raw": "p06_raw.png",
        "out": "06-quiet-tool-free.png",
        "theme": "dark",
        "eyebrow": "ANDROID · FREE · OFFLINE",
        "h1": "一把安静的工具，<br>现在全部免费。",
        "sub": "调音、护弦、虚拟吉他、64 首练习曲、自带谱跟弹全开。<br>换手机也能一键把谱子和记录打包带走。",
        "widget": WIDGET_P6,
        "facts": [
            ("不联网、不弹窗", "无开屏广告、无需账号，打开直接练琴"),
            ("16 秒适应你的手机", "按提示弹 4 个和弦，自动校准你手机的麦克风"),
            ("换手机不怕丢", "离线打包全部谱子和练习记录，新手机直接导入"),
        ],
        "footnote": "Android 候选版 v4.4.1-rc1 · 当前核心功能全免费，无自动续费订阅",
        "scrim": (
            "linear-gradient(180deg, rgba(11,15,23,0.92) 0%, rgba(11,15,23,0.68) 32%, "
            "rgba(11,15,23,0.12) 56%, rgba(11,15,23,0.88) 100%), "
            "linear-gradient(90deg, rgba(11,15,23,0.74) 0%, rgba(11,15,23,0.28) 50%, rgba(11,15,23,0.04) 100%)"
        ),
        "bg_pos": "center 78%",
    },
]


def build_html(p: dict, bg_uri: str) -> str:
    is_day = p["theme"] == "day"
    bg_color = "#F6F4EE" if is_day else "#0B0F17"
    ink = "#0F172A" if is_day else "#F8FAFC"
    sub_ink = "#334155" if is_day else "#CBD5E1"
    muted = "#64748B" if is_day else "#94A3B8"
    eyebrow_color = "#059669" if is_day else "#34D399"
    rule = "rgba(15,23,42,0.12)" if is_day else "rgba(248,250,252,0.12)"
    accent_bar = "#059669" if is_day else "#10B981"
    grain_op = "0.022" if is_day else "0.036"
    ver_bg = "rgba(5,150,105,0.10)" if is_day else "rgba(16,185,129,0.14)"
    ver_border = "rgba(5,150,105,0.28)" if is_day else "rgba(52,211,153,0.30)"
    ver_ink = "#047857" if is_day else "#34D399"

    facts_html = "".join(
        f"""
        <div class="fact-item">
          <div class="fact-bar"></div>
          <div class="fact-text">
            <span class="fact-title">{title}</span>
            <span class="fact-desc">{desc}</span>
          </div>
        </div>
        """
        for title, desc in p["facts"]
    )

    grain_uri = "data:image/svg+xml;utf8," + GRAIN_SVG_DATA.replace("#", "%23").replace("'", "%27")

    return f"""<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8" />
<style>
  * {{ box-sizing: border-box; margin: 0; padding: 0; }}
  html, body {{
    width: {VIEWPORT_W}px;
    height: {VIEWPORT_H}px;
    overflow: hidden;
    background: {bg_color};
    color: {ink};
    font-family: -apple-system, "PingFang SC", "Hiragino Sans GB", "Heiti SC", "Helvetica Neue", sans-serif;
    -webkit-font-smoothing: antialiased;
  }}
  .mono {{
    font-family: "SF Mono", "SFNSMono", Menlo, Consolas, monospace;
    font-variant-numeric: tabular-nums;
  }}
  .canvas {{
    position: relative;
    width: {VIEWPORT_W}px;
    height: {VIEWPORT_H}px;
    overflow: hidden;
    background: {bg_color};
  }}
  .bg-photo {{
    position: absolute;
    inset: 0;
    width: 100%;
    height: 100%;
    object-fit: cover;
    object-position: {p['bg_pos']};
    transform: scale(1.01);
  }}
  .scrim {{ position: absolute; inset: 0; background: {p['scrim']}; }}
  .grain {{
    position: absolute; inset: 0;
    background-image: url("{grain_uri}");
    opacity: {grain_op}; mix-blend-mode: overlay; pointer-events: none;
  }}
  .vignette {{
    position: absolute; inset: 0;
    background: radial-gradient(ellipse at 52% 48%, transparent 56%, rgba(0,0,0,{"0.08" if is_day else "0.34"}) 100%);
    pointer-events: none;
  }}
  .frame {{
    position: relative; z-index: 4; width: 100%; height: 100%;
    padding: 72px 88px 80px 88px;
    display: flex; flex-direction: column; justify-content: space-between;
  }}
  .header {{
    display: flex; align-items: center; justify-content: space-between;
    padding-bottom: 24px; border-bottom: 1px solid {rule};
  }}
  .brand {{ display: flex; align-items: center; gap: 16px; }}
  .brand-names {{ display: flex; flex-direction: column; gap: 2px; }}
  .brand-cn {{ font-size: 24px; font-weight: 700; letter-spacing: 0.02em; color: {ink}; line-height: 1.1; }}
  .brand-en {{ font-size: 13px; font-weight: 600; letter-spacing: 0.22em; color: {muted}; }}
  .header-right {{ display: flex; align-items: center; gap: 16px; }}
  .ver-badge {{
    font-size: 14px; font-weight: 600; color: {ver_ink};
    background: {ver_bg}; border: 1px solid {ver_border};
    padding: 6px 13px; border-radius: 6px; letter-spacing: 0.04em;
  }}
  .page-num {{ font-size: 16px; font-weight: 500; color: {muted}; letter-spacing: 0.08em; }}
  .hero {{ margin-top: 56px; max-width: 960px; }}
  .eyebrow {{
    display: inline-flex; align-items: center; gap: 10px;
    font-size: 16px; font-weight: 600; letter-spacing: 0.18em;
    color: {eyebrow_color}; text-transform: uppercase; margin-bottom: 26px;
  }}
  .eyebrow::before {{
    content: ""; width: 24px; height: 2px; background: {accent_bar}; display: inline-block;
  }}
  h1 {{
    font-size: 92px; font-weight: 800; line-height: 1.09;
    letter-spacing: -0.025em; color: {ink}; margin-bottom: 30px;
  }}
  .sub {{
    font-size: 29px; font-weight: 400; line-height: 1.5;
    color: {sub_ink}; max-width: 820px; letter-spacing: 0.005em;
  }}
  .mid {{
    margin-top: auto; margin-bottom: 34px;
    display: flex; flex-direction: column; gap: 28px; max-width: 660px;
  }}
  .ui-card {{
    background: rgba(15, 22, 34, 0.82);
    border: 1px solid rgba(248, 250, 252, 0.12);
    border-radius: 16px; padding: 22px 24px;
    backdrop-filter: blur(18px); -webkit-backdrop-filter: blur(18px);
  }}
  .ui-card.day {{
    background: rgba(255, 255, 255, 0.92);
    border: 1px solid rgba(15, 23, 42, 0.12);
  }}
  .ui-card-head {{
    display: flex; align-items: center; gap: 10px;
    padding-bottom: 14px; margin-bottom: 16px;
    border-bottom: 1px solid rgba(248, 250, 252, 0.08);
  }}
  .ui-card-head.day {{ border-bottom: 1px solid rgba(15, 23, 42, 0.08); }}
  .ui-dot {{ width: 8px; height: 8px; border-radius: 50%; flex-shrink: 0; }}
  .ui-dot.emerald {{ background: #10B981; }}
  .ui-dot.emerald-dark {{ background: #059669; }}
  .ui-dot.amber {{ background: #FBBF24; }}
  .ui-card-title {{ font-size: 15px; font-weight: 600; color: #E2E8F0; letter-spacing: 0.02em; }}
  .ui-card-title.day {{ color: #1E293B; }}
  .ui-pill-ok {{
    margin-left: auto; font-size: 12px; font-weight: 600; color: #34D399;
    border: 1px solid rgba(52,211,153,0.34); background: rgba(16,185,129,0.12);
    padding: 3px 10px; border-radius: 4px;
  }}
  .ui-badge-amber {{
    margin-left: auto; font-size: 12px; font-weight: 600; color: #FBBF24;
    border: 1px solid rgba(251,191,36,0.34); background: rgba(251,191,36,0.10);
    padding: 3px 9px; border-radius: 4px;
  }}
  .ui-badge-day {{
    margin-left: auto; font-size: 12px; font-weight: 600; color: #047857;
    border: 1px solid rgba(5,150,105,0.28); background: rgba(5,150,105,0.08);
    padding: 3px 9px; border-radius: 4px;
  }}
  .perm-list {{ display: flex; flex-direction: column; gap: 10px; }}
  .perm-row {{ display: flex; align-items: center; justify-content: space-between; font-size: 16px; padding: 7px 0; }}
  .perm-key {{ color: #CBD5E1; font-size: 16px; }}
  .perm-val {{ font-size: 16px; font-weight: 700; }}
  .perm-val.emerald {{ color: #34D399; }}
  .perm-val.neutral {{ color: #F8FAFC; }}
  .perm-val.amber {{ color: #FBBF24; }}
  .tuner-svg {{ width: 100%; height: auto; display: block; margin-bottom: 14px; }}
  .guard-grid {{ display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }}
  .guard-chip {{
    font-size: 15px; font-weight: 600; color: #E2E8F0;
    background: rgba(248,250,252,0.05); border: 1px solid rgba(248,250,252,0.09);
    border-left: 3px solid #FBBF24; border-radius: 6px; padding: 9px 12px;
  }}
  .timbre-row {{ display: flex; gap: 8px; flex-wrap: wrap; margin-bottom: 16px; }}
  .timbre {{
    font-size: 13.5px; font-weight: 500; color: #94A3B8;
    border: 1px solid rgba(148,163,184,0.22); padding: 5px 12px; border-radius: 6px;
  }}
  .timbre.active {{ background: #10B981; border-color: #10B981; color: #042F2E; font-weight: 700; }}
  .vg-body {{ display: flex; align-items: center; gap: 20px; }}
  .chord-svg {{ width: 184px; flex-shrink: 0; }}
  .vg-meta {{ display: flex; flex-direction: column; gap: 11px; flex: 1; }}
  .vg-stat {{ display: flex; flex-direction: column; gap: 2px; }}
  .vg-k {{ font-size: 12.5px; color: #94A3B8; }}
  .vg-v {{ font-size: 16px; font-weight: 600; color: #F8FAFC; }}
  .capo-banner {{
    background: rgba(251,191,36,0.08); border: 1px solid rgba(251,191,36,0.26);
    border-radius: 10px; padding: 14px 16px; margin-bottom: 14px;
  }}
  .capo-title {{ font-size: 17px; color: #F8FAFC; margin-bottom: 10px; }}
  .capo-title strong {{ color: #FBBF24; font-weight: 700; }}
  .capo-map {{ display: flex; gap: 10px; flex-wrap: wrap; }}
  .map-chip {{ font-size: 14px; font-weight: 700; color: #042F2E; background: #34D399; padding: 4px 10px; border-radius: 5px; }}
  .map-chip.muted {{ color: #CBD5E1; background: rgba(248,250,252,0.08); border: 1px solid rgba(248,250,252,0.14); font-weight: 500; }}
  .fmt-row {{ display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 12px; }}
  .fmt-chip {{
    font-size: 13.5px; color: #E2E8F0; background: rgba(248,250,252,0.06);
    border: 1px solid rgba(248,250,252,0.12); padding: 5px 11px; border-radius: 5px;
  }}
  .capo-sub {{ display: flex; justify-content: space-between; font-size: 13.5px; color: #94A3B8; }}
  .amber-txt {{ color: #FBBF24; }}
  .wave-svg {{ width: 100%; height: auto; display: block; }}
  .val-grid {{ display: grid; grid-template-columns: 1fr 1fr; gap: 10px; margin-bottom: 14px; }}
  .val-cell {{
    background: rgba(248,250,252,0.04); border: 1px solid rgba(248,250,252,0.10);
    border-left: 3px solid #10B981; border-radius: 8px; padding: 11px 13px;
  }}
  .val-title {{ font-size: 16px; font-weight: 700; color: #F8FAFC; margin-bottom: 3px; }}
  .val-sub {{ font-size: 13px; color: #CBD5E1; }}
  .cta-strip {{
    background: rgba(16,185,129,0.10); border: 1px solid rgba(52,211,153,0.32);
    border-radius: 8px; padding: 11px 14px; font-size: 14.5px; color: #E2E8F0; text-align: center;
  }}
  .cta-strip strong {{ color: #34D399; font-weight: 700; }}
  .facts {{ display: flex; flex-direction: column; gap: 15px; }}
  .fact-item {{ display: flex; align-items: flex-start; gap: 16px; }}
  .fact-bar {{ width: 3px; height: 44px; background: {accent_bar}; border-radius: 2px; flex-shrink: 0; margin-top: 2px; }}
  .fact-text {{ display: flex; flex-direction: column; gap: 2px; }}
  .fact-title {{ font-size: 20px; font-weight: 700; color: {ink}; line-height: 1.25; }}
  .fact-desc {{ font-size: 18px; font-weight: 400; color: {sub_ink}; line-height: 1.38; }}
  .footer {{
    padding-top: 20px; border-top: 1px solid {rule};
    display: flex; align-items: center; justify-content: space-between; gap: 24px;
  }}
  .footnote {{ font-size: 15px; color: {muted}; line-height: 1.4; }}
  .footer-mark {{ font-size: 13px; font-weight: 600; letter-spacing: 0.14em; color: {muted}; white-space: nowrap; }}
</style>
</head>
<body>
  <div class="canvas">
    <img class="bg-photo" src="{bg_uri}" alt="" />
    <div class="scrim"></div>
    <div class="vignette"></div>
    <div class="grain"></div>
    <div class="frame">
      <div class="header">
        <div class="brand">
          {BRAND_ICON_SVG}
          <div class="brand-names">
            <span class="brand-cn">袋鼠调音</span>
            <span class="brand-en mono">DAISHU TUNER</span>
          </div>
        </div>
        <div class="header-right">
          <span class="ver-badge mono">v4.4.1-rc1</span>
          <span class="page-num mono">{p['idx']}</span>
        </div>
      </div>

      <div class="hero">
        <div class="eyebrow mono">{p['eyebrow']}</div>
        <h1>{p['h1']}</h1>
        <p class="sub">{p['sub']}</p>
      </div>

      <div class="mid">
        {p['widget']}
        <div class="facts">
          {facts_html}
        </div>
      </div>

      <div class="footer">
        <div class="footnote">{p['footnote']}</div>
        <div class="footer-mark mono">ANDROID · OFFLINE</div>
      </div>
    </div>
  </div>
</body>
</html>
"""


def build_contact_sheet(paths: list[Path], out_path: Path) -> None:
    cols, rows = 3, 2
    tile_w, tile_h = 600, 800
    pad = 28
    header_h = 74
    strip_h = 220

    sheet_w = pad + cols * (tile_w + pad)
    sheet_h = header_h + pad + rows * (tile_h + pad) + strip_h
    sheet = Image.new("RGB", (sheet_w, sheet_h), (11, 15, 23))
    draw = ImageDraw.Draw(sheet)

    try:
        font_title = ImageFont.truetype("/System/Library/Fonts/Hiragino Sans GB.ttc", 26)
        font_sub = ImageFont.truetype("/System/Library/Fonts/Hiragino Sans GB.ttc", 16)
    except Exception:
        font_title = ImageFont.load_default()
        font_sub = ImageFont.load_default()

    draw.text((pad, 22), "DaishuTuner v4.4.1-rc1  ·  v2 Human-First Posters (2400×3200 PNG)", fill=(248, 250, 252), font=font_title)
    draw.text((sheet_w - 360, 28), "3:4 · 说人话 · 零技术黑话", fill=(52, 211, 153), font=font_sub)

    for i, path in enumerate(paths):
        r, c = divmod(i, cols)
        x = pad + c * (tile_w + pad)
        y = header_h + pad + r * (tile_h + pad)
        im = Image.open(path).convert("RGB").resize((tile_w, tile_h), Image.Resampling.LANCZOS)
        sheet.paste(im, (x, y))
        draw.rectangle([x - 1, y - 1, x + tile_w, y + tile_h], outline=(52, 211, 153), width=1)

    strip_y = header_h + pad + rows * (tile_h + pad) + 12
    draw.text((pad, strip_y), "Xiaohongshu Feed Thumbnail Legibility Check (120px wide)", fill=(148, 163, 184), font=font_sub)
    thumb_w, thumb_h = 120, 160
    tx = pad
    ty = strip_y + 32
    for path in paths:
        im = Image.open(path).convert("RGB").resize((thumb_w, thumb_h), Image.Resampling.LANCZOS)
        sheet.paste(im, (tx, ty))
        tx += thumb_w + 24

    sheet.save(out_path, optimize=True)


def main() -> None:
    rendered_paths: list[Path] = []
    with sync_playwright() as pw:
        browser = pw.chromium.launch()
        page = browser.new_page(viewport={"width": VIEWPORT_W, "height": VIEWPORT_H}, device_scale_factor=SCALE)
        for p in POSTERS:
            bg_uri = img_to_data_uri(RAW_DIR / p["raw"])
            html = build_html(p, bg_uri)
            page.set_content(html, wait_until="load")
            page.evaluate("() => document.fonts.ready")
            page.wait_for_timeout(120)
            out_path = OUT_DIR / p["out"]
            page.screenshot(path=str(out_path), type="png", full_page=False)
            rendered_paths.append(out_path)
            print(f"[OK] {out_path.name} -> {out_path.stat().st_size // 1024} KB")
        browser.close()

    cs_path = OUT_DIR / "contact-sheet-6up.png"
    build_contact_sheet(rendered_paths, cs_path)
    print(f"[OK] {cs_path.name} -> {cs_path.stat().st_size // 1024} KB")


if __name__ == "__main__":
    main()
