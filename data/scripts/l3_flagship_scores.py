#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
首批 5 首旗舰曲 L3 逐音精修谱库 (AE-121 ~ AE-125):
1. pd_songbie       - 送别 (长亭外古道边) [J.P. Ordway 1851 / 李叔同 1915, 公版]
2. pd_canon_full    - 卡农 Canon in D      [J. Pachelbel c.1680, 公版]
3. pd_romance_amor  - 爱的罗曼史           [19世纪西班牙传统吉他名曲, 公版]
4. pd_greensleeves  - 绿袖子               [1580 英格兰传统民谣, 公版]
5. pd_house_rising_sun - 日升之屋          [美国传统民谣, 公版]

每首均含：
- 逐音核对的六线谱事件 (`string`, `fret`, `beat`, `dur`, `tech`, `lyric`)，100% 映射为精准 Lead 时值事件；
- 斜杠和弦转位 (C/G, G/B, D/F#, E7/G#) 与手编贝斯经过音 (`bass_notes`)；
- 段落动态弧线、定制鼓组轮廓 (`drum_profile`) 与尼龙/钢弦适配标记 (`prefer_nylon`)；
- 完整公版来源溯源字段 (`source_reference`)。
"""

from __future__ import annotations

from typing import Any, Dict, List


def _ev(bar: int, beat: float, dur: float, notes: List[tuple], chord: str | None = None, stroke: str = "", lyric: str = "") -> Dict[str, Any]:
    return {
        "bar": bar,
        "beat": beat,
        "dur": dur,
        "notes": [{"string": s, "fret": f, "tech": t} for s, f, t in notes],
        "chord": chord,
        "stroke": stroke,
        "lyric": lyric,
    }


def _build_songbie_measures() -> List[Dict[str, Any]]:
    # 18 小节 (2 前奏 + 8 主歌 + 8 副歌)，C 调 4/4，BPM 76
    rows = [
        # Intro Bars 1-2
        (1, "C", None, "fingerstyle_53231323", "intro", "前奏", [(1, 1.0, (1, 3, ""), "↓"), (2, 1.0, (1, 0, ""), ""), (3, 1.0, (1, 3, ""), "↑"), (4, 1.0, (1, 8, "v"), "")], [(0.0, 36, 0.90), (2.0, 48, 0.72)]),
        (2, "G/B", None, "fingerstyle_53231323", "intro", "引子", [(1, 1.5, (1, 5, "s"), "↓"), (2.5, 0.5, (1, 8, ""), ""), (3, 2.0, (1, 3, "v"), "↑")], [(0.0, 35, 0.88), (2.0, 43, 0.72)]),
        # Verse Bars 3-10: 长亭外 古道边 芳草碧连天 / 晚风拂柳笛声残 夕阳山外山
        (3, "C", "C/G", "fingerstyle_53231323", "verse", "长亭外", [(1, 1.0, (1, 3, ""), "↓"), (2, 0.5, (1, 0, ""), ""), (2.5, 0.5, (1, 3, ""), ""), (3, 2.0, (1, 8, "v"), "")], [(0.0, 36, 0.92), (2.0, 43, 0.78)]),
        (4, "Fmaj7", "C/E", "fingerstyle_53231323", "verse", "古道边", [(1, 1.0, (1, 5, ""), "↓"), (2, 1.0, (1, 8, ""), ""), (3, 2.0, (1, 3, "v"), "")], [(0.0, 41, 0.90), (2.0, 40, 0.78)]),
        (5, "C", "Am", "fingerstyle_53231323", "verse", "芳草", [(1, 1.0, (1, 3, ""), "↓"), (2, 0.5, (2, 1, ""), ""), (2.5, 0.5, (2, 3, "h"), ""), (3, 1.0, (1, 0, ""), ""), (4, 0.5, (2, 3, "p"), ""), (4.5, 0.5, (2, 1, ""), "")], [(0.0, 36, 0.90), (2.0, 45, 0.80)]),
        (6, "Dm", "G7", "fingerstyle_53231323", "verse", "碧连天", [(1, 2.0, (2, 3, "v"), "↓"), (3, 1.0, (2, 3, ""), ""), (4, 1.0, (3, 0, ""), "")], [(0.0, 38, 0.88), (2.0, 43, 0.82)]),
        (7, "C", "G/B", "fingerstyle_53231323", "verse", "晚风拂柳", [(1, 1.0, (1, 3, ""), "↓"), (2, 0.5, (1, 0, ""), ""), (2.5, 0.5, (1, 3, ""), ""), (3, 1.5, (1, 8, ""), ""), (4.5, 0.5, (1, 7, ""), "")], [(0.0, 36, 0.90), (2.0, 35, 0.80)]),
        (8, "Am", "Am/G", "fingerstyle_53231323", "verse", "笛声残", [(1, 1.0, (1, 5, ""), "↓"), (2, 1.0, (1, 8, ""), ""), (3, 2.0, (1, 3, "v"), "")], [(0.0, 45, 0.88), (2.0, 43, 0.80)]),
        (9, "Fmaj7", "G7", "fingerstyle_53231323", "verse", "夕阳", [(1, 1.0, (1, 3, ""), "↓"), (2, 0.5, (2, 3, ""), ""), (2.5, 0.5, (1, 0, ""), ""), (3, 1.5, (1, 1, ""), ""), (4.5, 0.5, (2, 0, ""), "")], [(0.0, 41, 0.88), (2.0, 43, 0.82)]),
        (10, "C", None, "fingerstyle_53231323", "verse", "山外山", [(1, 3.0, (2, 1, "v"), "↓"), (4, 1.0, (3, 0, ""), "")], [(0.0, 36, 0.92), (2.0, 43, 0.72), (3.0, 40, 0.76)]),
        # Chorus Bars 11-18: 天之涯 地之角 知交半零落 / 一瓢浊酒尽余欢 今宵别梦寒
        (11, "Fmaj7", "C/E", "folk_strum", "chorus", "天之涯", [(1, 1.0, (1, 5, ""), "↓"), (2, 1.0, (1, 8, ""), "↓"), (3, 2.0, (1, 8, "v"), "↑")], [(0.0, 41, 0.94), (2.0, 40, 0.84)]),
        (12, "Dm", "G", "folk_strum", "chorus", "地之角", [(1, 1.0, (1, 7, ""), "↓"), (2, 0.5, (1, 5, ""), ""), (2.5, 0.5, (1, 7, "h"), ""), (3, 2.0, (1, 8, "v"), "↑")], [(0.0, 38, 0.92), (2.0, 43, 0.86)]),
        (13, "Am", "Em", "folk_strum", "chorus", "知交", [(1, 0.5, (1, 5, ""), "↓"), (1.5, 0.5, (1, 7, ""), ""), (2, 0.5, (1, 8, ""), ""), (2.5, 0.5, (1, 5, ""), ""), (3, 0.5, (1, 3, ""), ""), (3.5, 0.5, (1, 0, ""), ""), (4, 0.5, (2, 1, ""), ""), (4.5, 0.5, (2, 3, ""), "")], [(0.0, 45, 0.94), (2.0, 40, 0.84)]),
        (14, "G7", None, "folk_strum", "chorus", "半零落", [(1, 3.0, (1, 3, "v"), "↓"), (4, 1.0, (1, 3, ""), "↑")], [(0.0, 43, 0.92), (2.0, 38, 0.80), (3.0, 35, 0.82)]),
        (15, "C", "G/B", "folk_strum", "chorus", "一瓢浊酒", [(1, 1.0, (1, 3, ""), "↓"), (2, 0.5, (1, 0, ""), ""), (2.5, 0.5, (1, 3, ""), ""), (3, 1.5, (1, 8, ""), "↓"), (4.5, 0.5, (1, 7, ""), "")], [(0.0, 36, 0.96), (2.0, 35, 0.86)]),
        (16, "Am", "Am/G", "folk_strum", "chorus", "尽余欢", [(1, 1.0, (1, 5, ""), "↓"), (2, 1.0, (1, 8, ""), "↓"), (3, 2.0, (1, 3, "v"), "↑")], [(0.0, 45, 0.94), (2.0, 43, 0.84)]),
        (17, "Fmaj7", "G7", "folk_strum", "chorus", "今宵", [(1, 1.0, (1, 3, ""), "↓"), (2, 0.5, (2, 3, ""), ""), (2.5, 0.5, (1, 0, ""), ""), (3, 1.5, (1, 1, ""), "↓"), (4.5, 0.5, (2, 0, ""), "")], [(0.0, 41, 0.94), (2.0, 43, 0.88)]),
        (18, "C", None, "folk_strum", "chorus", "别梦寒", [(1, 4.0, (2, 1, "v"), "↓")], [(0.0, 36, 0.96), (2.0, 43, 0.72), (3.0, 36, 0.88)]),
    ]
    return rows


def _build_canon_measures() -> List[Dict[str, Any]]:
    # 18 小节 (2 引子 + 8 卡农抒情变奏 + 8 八分华彩变奏)，Capo 2 C 调指法 4/4 BPM 72
    rows = [
        (1, "C", "G/B", "fingerstyle_53231323", "intro", "卡农中高音圣咏", [(1, 2.0, (2, 1, ""), "↓"), (3, 2.0, (2, 0, ""), "↓")], [(0.0, 36, 0.88), (2.0, 35, 0.82)]),
        (2, "Am", "Em/G", "fingerstyle_53231323", "intro", "巴洛克对位铺陈", [(1, 2.0, (3, 2, ""), "↓"), (3, 2.0, (3, 0, ""), "↓")], [(0.0, 33, 0.86), (2.0, 40, 0.80)]),
        # Section A (Bars 3-10)
        (3, "C", None, "fingerstyle_53231323", "verse", "一主题", [(1, 2.0, (1, 0, "v"), "↓"), (3, 2.0, (1, 3, ""), "↑")], [(0.0, 36, 0.90), (2.0, 48, 0.76)]),
        (4, "G/B", None, "fingerstyle_53231323", "verse", "五级转位", [(1, 2.0, (2, 3, "v"), "↓"), (3, 2.0, (2, 0, ""), "↑")], [(0.0, 35, 0.88), (2.0, 47, 0.76)]),
        (5, "Am", None, "fingerstyle_53231323", "verse", "六级承接", [(1, 2.0, (2, 1, "v"), "↓"), (3, 2.0, (3, 2, ""), "↑")], [(0.0, 33, 0.88), (2.0, 45, 0.76)]),
        (6, "Em/G", None, "fingerstyle_53231323", "verse", "三级呼应", [(1, 2.0, (2, 0, ""), "↓"), (3, 2.0, (3, 0, ""), "↑")], [(0.0, 40, 0.88), (2.0, 43, 0.76)]),
        (7, "Fmaj7", None, "fingerstyle_53231323", "verse", "四级展开", [(1, 2.0, (3, 2, ""), "↓"), (3, 2.0, (1, 1, ""), "↑")], [(0.0, 41, 0.90), (2.0, 45, 0.76)]),
        (8, "C/E", None, "fingerstyle_53231323", "verse", "回归一转位", [(1, 2.0, (1, 0, ""), "↓"), (3, 2.0, (2, 1, ""), "↑")], [(0.0, 40, 0.88), (2.0, 36, 0.80)]),
        (9, "Dm", None, "fingerstyle_53231323", "verse", "二级准备", [(1, 2.0, (2, 3, "v"), "↓"), (3, 2.0, (1, 1, ""), "↑")], [(0.0, 38, 0.90), (2.0, 41, 0.78)]),
        (10, "G", None, "fingerstyle_53231323", "verse", "属音半终", [(1, 2.0, (1, 3, ""), "↓"), (3, 2.0, (2, 3, ""), "↑")], [(0.0, 43, 0.92), (2.0, 38, 0.80), (3.5, 35, 0.76)]),
        # Section B (Bars 11-18): Flowing Canon eighth-note arpeggio
        (11, "C", "G/B", "folk_strum", "chorus", "卡农八分变奏", [(1, 0.5, (1, 8, ""), "↓"), (1.5, 0.5, (1, 3, ""), ""), (2, 0.5, (1, 0, ""), ""), (2.5, 0.5, (1, 3, ""), ""), (3, 0.5, (1, 7, ""), "↓"), (3.5, 0.5, (1, 3, ""), ""), (4, 0.5, (2, 3, ""), ""), (4.5, 0.5, (1, 3, ""), "")], [(0.0, 36, 0.94), (2.0, 35, 0.88)]),
        (12, "Am", "Em/G", "folk_strum", "chorus", "高低交错", [(1, 0.5, (1, 5, ""), "↓"), (1.5, 0.5, (1, 0, ""), ""), (2, 0.5, (2, 1, ""), ""), (2.5, 0.5, (1, 0, ""), ""), (3, 0.5, (1, 3, ""), "↓"), (3.5, 0.5, (2, 0, ""), ""), (4, 0.5, (3, 0, ""), ""), (4.5, 0.5, (2, 0, ""), "")], [(0.0, 33, 0.92), (2.0, 40, 0.86)]),
        (13, "Fmaj7", "C/E", "folk_strum", "chorus", "华彩递增", [(1, 0.5, (1, 1, ""), "↓"), (1.5, 0.5, (2, 1, ""), ""), (2, 0.5, (3, 2, ""), ""), (2.5, 0.5, (2, 1, ""), ""), (3, 0.5, (1, 0, ""), "↓"), (3.5, 0.5, (2, 1, ""), ""), (4, 0.5, (3, 0, ""), ""), (4.5, 0.5, (2, 1, ""), "")], [(0.0, 41, 0.94), (2.0, 40, 0.88)]),
        (14, "Dm", "G", "folk_strum", "chorus", "推动高潮", [(1, 0.5, (1, 1, ""), "↓"), (1.5, 0.5, (2, 3, ""), ""), (2, 0.5, (3, 2, ""), ""), (2.5, 0.5, (1, 5, "h"), ""), (3, 0.5, (1, 3, ""), "↓"), (3.5, 0.5, (1, 7, ""), ""), (4, 0.5, (1, 8, ""), ""), (4.5, 0.5, (1, 7, "p"), "")], [(0.0, 38, 0.94), (2.0, 43, 0.90)]),
        (15, "C", "G/B", "folk_strum", "chorus", "辉煌再现", [(1, 0.5, (1, 8, ""), "↓"), (1.5, 0.5, (1, 7, ""), ""), (2, 0.5, (1, 8, ""), ""), (2.5, 0.5, (1, 0, ""), ""), (3, 0.5, (1, 7, ""), "↓"), (3.5, 0.5, (1, 3, ""), ""), (4, 0.5, (1, 5, ""), ""), (4.5, 0.5, (1, 7, ""), "")], [(0.0, 36, 0.96), (2.0, 35, 0.88)]),
        (16, "Am", "Em/G", "folk_strum", "chorus", "细腻连奏", [(1, 0.5, (1, 5, ""), "↓"), (1.5, 0.5, (1, 3, ""), ""), (2, 0.5, (1, 5, ""), ""), (2.5, 0.5, (1, 8, ""), ""), (3, 0.5, (1, 7, ""), "↓"), (3.5, 0.5, (1, 5, ""), ""), (4, 0.5, (1, 3, ""), ""), (4.5, 0.5, (1, 0, ""), "")], [(0.0, 33, 0.94), (2.0, 40, 0.86)]),
        (17, "Fmaj7", "G7", "folk_strum", "chorus", "二五终止", [(1, 0.5, (1, 1, ""), "↓"), (1.5, 0.5, (1, 5, ""), ""), (2, 0.5, (1, 3, ""), ""), (2.5, 0.5, (1, 1, ""), ""), (3, 0.5, (1, 3, ""), "↓"), (3.5, 0.5, (1, 1, ""), ""), (4, 0.5, (1, 0, ""), ""), (4.5, 0.5, (2, 3, ""), "")], [(0.0, 41, 0.94), (2.0, 43, 0.90)]),
        (18, "C", None, "folk_strum", "chorus", "帕赫贝尔终曲", [(1, 4.0, (1, 0, "v"), "↓")], [(0.0, 36, 0.96), (2.0, 48, 0.78)]),
    ]
    return rows


def _build_romance_measures() -> List[Dict[str, Any]]:
    # Em 调 3/4 BPM 84，古典尼龙弦 + classical_solo + 西班牙 9 音三连音织体
    rows = [
        (1, "Em", None, "romance_triplet_34", "intro", "西班牙尼龙引子", [(1, 1.0, (1, 0, ""), "↓"), (2, 1.0, (1, 0, ""), ""), (3, 1.0, (1, 0, ""), "")], [(0.0, 40, 0.88)]),
        (2, "Em", None, "romance_triplet_34", "intro", "上行预备", [(1, 1.0, (1, 0, ""), "↓"), (2, 1.0, (1, 3, ""), ""), (3, 1.0, (1, 5, "s"), "")], [(0.0, 40, 0.90)]),
        (3, "Em", None, "romance_triplet_34", "verse", "7-7-7 倾诉", [(1, 1.0, (1, 7, ""), "↓"), (2, 1.0, (1, 7, ""), ""), (3, 1.0, (1, 7, ""), "")], [(0.0, 40, 0.92)]),
        (4, "Em", None, "romance_triplet_34", "verse", "7-5-3 级进", [(1, 1.0, (1, 7, ""), "↓"), (2, 1.0, (1, 5, ""), ""), (3, 1.0, (1, 3, ""), "")], [(0.0, 40, 0.90)]),
        (5, "Em", None, "romance_triplet_34", "verse", "3-2-0 叹息", [(1, 1.0, (1, 3, ""), "↓"), (2, 1.0, (1, 2, "p"), ""), (3, 1.0, (1, 0, ""), "")], [(0.0, 40, 0.90)]),
        (6, "Em", None, "romance_triplet_34", "verse", "0-3-7 上扬", [(1, 1.0, (1, 0, ""), "↓"), (2, 1.0, (1, 3, ""), ""), (3, 1.0, (1, 7, ""), "")], [(0.0, 40, 0.90)]),
        (7, "Em", None, "romance_triplet_34", "verse", "12品滑音", [(1, 1.0, (1, 12, "s"), "↓"), (2, 1.0, (1, 12, ""), ""), (3, 1.0, (1, 12, ""), "")], [(0.0, 40, 0.94)]),
        (8, "Am", None, "romance_triplet_34", "verse", "12-10-8", [(1, 1.0, (1, 12, ""), "↓"), (2, 1.0, (1, 10, ""), ""), (3, 1.0, (1, 8, ""), "")], [(0.0, 45, 0.92)]),
        (9, "B7", None, "romance_triplet_34", "verse", "8-7-5 浪漫张力", [(1, 1.0, (1, 8, ""), "↓"), (2, 1.0, (1, 7, ""), ""), (3, 1.0, (1, 5, ""), "")], [(0.0, 35, 0.92), (2.0, 47, 0.72)]),
        (10, "Em", None, "romance_triplet_34", "verse", "5-7-8", [(1, 1.0, (1, 5, ""), "↓"), (2, 1.0, (1, 7, "h"), ""), (3, 1.0, (1, 8, ""), "")], [(0.0, 40, 0.90)]),
        (11, "B7", None, "romance_triplet_34", "chorus", "高潮属七", [(1, 1.0, (1, 11, "v"), "↓"), (2, 1.0, (1, 11, ""), ""), (3, 1.0, (1, 11, ""), "")], [(0.0, 35, 0.94)]),
        (12, "B7", None, "romance_triplet_34", "chorus", "11-10-8", [(1, 1.0, (1, 11, ""), "↓"), (2, 1.0, (1, 10, ""), ""), (3, 1.0, (1, 8, ""), "")], [(0.0, 35, 0.92)]),
        (13, "Em", None, "romance_triplet_34", "chorus", "主调再现", [(1, 1.0, (1, 7, ""), "↓"), (2, 1.0, (1, 7, ""), ""), (3, 1.0, (1, 7, ""), "")], [(0.0, 40, 0.94)]),
        (14, "Am", None, "romance_triplet_34", "chorus", "柔情下行", [(1, 1.0, (1, 7, ""), "↓"), (2, 1.0, (1, 5, ""), ""), (3, 1.0, (1, 3, ""), "")], [(0.0, 45, 0.92)]),
        (15, "Em", None, "romance_triplet_34", "chorus", "渐弱尾声", [(1, 1.0, (1, 3, ""), "↓"), (2, 1.0, (1, 2, ""), ""), (3, 1.0, (1, 0, ""), "")], [(0.0, 40, 0.90)]),
        (16, "B7", None, "romance_triplet_34", "chorus", "2-3-2 叹息", [(1, 1.0, (1, 2, ""), "↓"), (2, 1.0, (1, 3, "h"), ""), (3, 1.0, (1, 2, "p"), "")], [(0.0, 35, 0.90)]),
        (17, "Em", None, "romance_triplet_34", "chorus", "回落主音", [(1, 2.0, (1, 0, "v"), "↓"), (3, 1.0, (2, 0, ""), "")], [(0.0, 40, 0.92)]),
        (18, "Em", None, "romance_triplet_34", "chorus", "12品人工泛音", [(1, 3.0, (1, 12, "<>"), "↓")], [(0.0, 40, 0.92), (1.5, 52, 0.70)]),
    ]
    return rows


def _build_greensleeves_measures() -> List[Dict[str, Any]]:
    # 18 小节 (2 文艺复兴引子 + 8 Verse + 8 Chorus)，Am 调 3/4 BPM 90，prefer_nylon = True
    rows = [
        (1, "Am", None, "arpeggio_34", "intro", "古风鲁特引子", [(1, 1.0, (5, 0, ""), "↓"), (2, 1.0, (3, 2, ""), ""), (3, 1.0, (2, 1, ""), "")], [(0.0, 33, 0.86)]),
        (2, "E7/G#", None, "arpeggio_34", "intro", "导音起拍", [(1, 2.0, (3, 1, ""), "↓"), (3, 1.0, (3, 2, ""), "")], [(0.0, 44, 0.86), (2.0, 40, 0.78)]),
        # Verse Bars 3-10
        (3, "Am", None, "arpeggio_34", "verse", "Alas my love", [(1, 2.0, (2, 1, ""), "↓"), (3, 1.0, (2, 3, ""), "")], [(0.0, 33, 0.90)]),
        (4, "C", None, "arpeggio_34", "verse", "you do me wrong", [(1, 1.5, (1, 0, ""), "↓"), (2.5, 0.5, (1, 1, ""), ""), (3, 1.0, (1, 0, ""), "")], [(0.0, 36, 0.90)]),
        (5, "G/B", None, "arpeggio_34", "verse", "To cast me off", [(1, 2.0, (2, 3, ""), "↓"), (3, 1.0, (2, 0, ""), "")], [(0.0, 35, 0.88)]),
        (6, "Em", None, "arpeggio_34", "verse", "discourteously", [(1, 1.5, (3, 0, ""), "↓"), (2.5, 0.5, (3, 2, ""), ""), (3, 1.0, (2, 0, ""), "")], [(0.0, 40, 0.88)]),
        (7, "Am", None, "arpeggio_34", "verse", "For I have loved", [(1, 2.0, (2, 1, ""), "↓"), (3, 1.0, (3, 2, ""), "")], [(0.0, 33, 0.90)]),
        (8, "Fmaj7", None, "arpeggio_34", "verse", "you well and long", [(1, 1.5, (3, 2, ""), "↓"), (2.5, 0.5, (3, 1, ""), ""), (3, 1.0, (3, 2, ""), "")], [(0.0, 41, 0.90)]),
        (9, "E7", None, "arpeggio_34", "verse", "Delighting in", [(1, 2.0, (2, 0, "v"), "↓"), (3, 1.0, (3, 1, ""), "")], [(0.0, 40, 0.92), (2.0, 44, 0.82)]),
        (10, "Am", None, "arpeggio_34", "verse", "your company", [(1, 2.0, (3, 2, "v"), "↓"), (3, 1.0, (1, 0, ""), "")], [(0.0, 33, 0.92)]),
        # Chorus Bars 11-18: Greensleeves was all my joy
        (11, "C", None, "waltz_34", "chorus", "Greensleeves was", [(1, 3.0, (1, 3, "v"), "↓")], [(0.0, 36, 0.94)]),
        (12, "C", None, "waltz_34", "chorus", "all my joy", [(1, 1.5, (1, 3, ""), "↓"), (2.5, 0.5, (1, 2, ""), ""), (3, 1.0, (1, 0, ""), "")], [(0.0, 36, 0.92), (2.0, 40, 0.82)]),
        (13, "G/B", None, "waltz_34", "chorus", "Greensleeves was", [(1, 2.0, (2, 3, ""), "↓"), (3, 1.0, (2, 0, ""), "")], [(0.0, 35, 0.92)]),
        (14, "Em", None, "waltz_34", "chorus", "my delight", [(1, 1.5, (3, 0, ""), "↓"), (2.5, 0.5, (3, 2, ""), ""), (3, 1.0, (2, 0, ""), "")], [(0.0, 40, 0.90)]),
        (15, "Am", None, "waltz_34", "chorus", "Greensleeves was my", [(1, 1.5, (2, 1, ""), "↓"), (2.5, 0.5, (2, 0, ""), ""), (3, 1.0, (3, 2, ""), "")], [(0.0, 33, 0.94)]),
        (16, "E7/G#", None, "waltz_34", "chorus", "heart of gold", [(1, 1.5, (3, 1, ""), "↓"), (2.5, 0.5, (4, 4, ""), ""), (3, 1.0, (3, 1, ""), "")], [(0.0, 44, 0.92)]),
        (17, "Am", "E7", "waltz_34", "chorus", "And who but my", [(1, 2.0, (3, 2, "v"), "↓"), (3, 1.0, (3, 1, ""), "")], [(0.0, 33, 0.94), (2.0, 40, 0.86)]),
        (18, "Am", None, "waltz_34", "chorus", "Greensleeves", [(1, 3.0, (3, 2, "v"), "↓")], [(0.0, 33, 0.96), (2.0, 45, 0.78)]),
    ]
    return rows


def _build_rising_sun_measures() -> List[Dict[str, Any]]:
    # 18 小节 (2 标志性6/8琶音引子 + 8 Verse + 8 副歌乐队全入)，Am 调 6/8 BPM 78，drum_profile="acoustic_kit"
    rows = [
        (1, "Am", None, "arpeggio_68", "intro", "6/8 顺扫琶音引子", [(1, 1.0, (5, 0, ""), "↓"), (2, 1.0, (4, 2, ""), ""), (3, 1.0, (3, 2, ""), ""), (4, 1.0, (2, 1, ""), ""), (5, 1.0, (1, 0, ""), "↑"), (6, 1.0, (2, 1, ""), "")], [(0.0, 33, 0.90)]),
        (2, "E7", None, "arpeggio_68", "intro", "属七起唱准备", [(1, 1.0, (6, 0, ""), "↓"), (2, 1.0, (4, 0, ""), ""), (3, 1.0, (3, 1, ""), ""), (4, 1.0, (2, 0, ""), ""), (5, 1.0, (3, 1, ""), ""), (6, 1.0, (1, 0, ""), "↑")], [(0.0, 40, 0.92)]),
        # Verse Bars 3-10
        (3, "Am", None, "arpeggio_68", "verse", "There is a house", [(1, 3.0, (3, 2, ""), "↓"), (4, 1.0, (1, 0, ""), ""), (5, 2.0, (1, 5, "v"), "")], [(0.0, 33, 0.92), (3.0, 45, 0.78)]),
        (4, "C/G", None, "arpeggio_68", "verse", "in New Orleans", [(1, 2.0, (1, 5, ""), "↓"), (3, 1.0, (1, 3, ""), ""), (4, 3.0, (1, 0, "v"), "")], [(0.0, 43, 0.90), (3.0, 36, 0.80)]),
        (5, "D/F#", None, "arpeggio_68", "verse", "They call the", [(1, 2.0, (2, 3, ""), "↓"), (3, 1.0, (1, 2, ""), ""), (4, 3.0, (1, 5, ""), "")], [(0.0, 42, 0.92), (3.0, 38, 0.80)]),
        (6, "Fmaj7", None, "arpeggio_68", "verse", "Rising Sun", [(1, 2.0, (1, 1, ""), "↓"), (3, 1.0, (1, 0, ""), ""), (4, 3.0, (2, 1, "v"), "")], [(0.0, 41, 0.92), (3.0, 36, 0.76)]),
        (7, "Am", None, "arpeggio_68", "verse", "And it's been the ruin", [(1, 2.0, (3, 2, ""), "↓"), (3, 1.0, (2, 1, ""), ""), (4, 2.0, (1, 0, ""), ""), (6, 1.0, (1, 5, ""), "")], [(0.0, 33, 0.92), (3.0, 45, 0.78)]),
        (8, "C", None, "arpeggio_68", "verse", "of many a poor boy", [(1, 2.0, (1, 3, ""), "↓"), (3, 1.0, (1, 0, ""), ""), (4, 3.0, (2, 1, ""), "")], [(0.0, 36, 0.90), (3.0, 43, 0.78)]),
        (9, "E7/G#", None, "arpeggio_68", "verse", "And God I know", [(1, 3.0, (2, 0, "v"), "↓"), (4, 2.0, (3, 1, ""), ""), (6, 1.0, (2, 0, ""), "")], [(0.0, 44, 0.94)]),
        (10, "E7", None, "arpeggio_68", "verse", "I'm one", [(1, 6.0, (2, 0, "v"), "↓")], [(0.0, 40, 0.94), (3.0, 44, 0.80), (5.0, 47, 0.82)]),
        # Chorus / Climax Bars 11-18
        (11, "Am", None, "strum_68", "chorus", "My mother was", [(1, 3.0, (1, 5, ""), "↓"), (4, 1.5, (1, 7, ""), "↑"), (5.5, 1.5, (1, 8, ""), "")], [(0.0, 33, 0.96), (3.0, 45, 0.84)]),
        (12, "C/G", None, "strum_68", "chorus", "a tailor", [(1, 3.0, (1, 7, ""), "↓"), (4, 3.0, (1, 3, "v"), "↑")], [(0.0, 43, 0.94), (3.0, 36, 0.84)]),
        (13, "D/F#", None, "strum_68", "chorus", "She sewed my", [(1, 2.0, (1, 2, ""), "↓"), (3, 1.0, (1, 5, ""), ""), (4, 3.0, (1, 5, "v"), "↑")], [(0.0, 42, 0.94), (3.0, 38, 0.84)]),
        (14, "Fmaj7", None, "strum_68", "chorus", "new blue jeans", [(1, 2.0, (1, 1, ""), "↓"), (3, 1.0, (1, 0, ""), ""), (4, 3.0, (2, 1, "v"), "↑")], [(0.0, 41, 0.94), (3.0, 45, 0.82)]),
        (15, "Am", "E7/G#", "strum_68", "chorus", "Way down in", [(1, 2.0, (1, 5, ""), "↓"), (3, 1.0, (1, 3, ""), ""), (4, 3.0, (2, 0, "v"), "↑")], [(0.0, 33, 0.96), (3.0, 44, 0.88)]),
        (16, "Am", "C", "strum_68", "chorus", "New Orleans", [(1, 3.0, (3, 2, ""), "↓"), (4, 3.0, (1, 0, "v"), "↑")], [(0.0, 33, 0.94), (3.0, 36, 0.86)]),
        (17, "E7", None, "strum_68", "chorus", "尾声扫弦", [(1, 2.0, (2, 0, ""), "↓"), (3, 1.0, (3, 1, ""), ""), (4, 3.0, (2, 0, "v"), "↑")], [(0.0, 40, 0.94), (3.0, 43, 0.84), (5.0, 44, 0.86)]),
        (18, "Am", None, "arpeggio_68", "chorus", "经典结尾", [(1, 6.0, (3, 2, "v"), "↓")], [(0.0, 33, 0.98)]),
    ]
    return rows


def build_l3_flagship_songs(tuning_midis: List[int], voicing_map: Dict[str, List[int]], arranger_mod: Any) -> List[Dict[str, Any]]:
    specs = [
        {
            "id": "pd_songbie",
            "title": "送别 (长亭外古道边)",
            "artist": "J.P. Ordway 曲 / 李叔同 词 (1915)",
            "category": "经典金曲",
            "license": "Public Domain (公有领域经典 · L3逐音精修)",
            "source_reference": "J.P. Ordway《Dreaming of Home and Mother》(1851) / 李叔同中文译词(1915) 公有领域原谱",
            "orig_key": "C",
            "arr_key": "C",
            "capo": 0,
            "bpm": 76,
            "time_sig": "4/4",
            "beats_per_bar": 4,
            "difficulty": 1,
            "difficulty_label": "L3 · 新手精修",
            "tags": ["L3旗舰精修", "零基础首推", "公版完整词谱", "斜杠低音下行"],
            "strumming_tip": "主歌以分解与斜杠低音阶梯下行（C-G/B-Am-Am/G-Fmaj7-C/E）推进，副歌『天之涯』起扫弦情绪递进。",
            "prefer_nylon": False,
            "drum_profile": "gentle_folk",
            "rows": _build_songbie_measures(),
        },
        {
            "id": "pd_canon_full",
            "title": "卡农 Canon in D (帕赫贝尔公版原曲)",
            "artist": "Johann Pachelbel (c.1680)",
            "category": "古典指弹",
            "license": "Public Domain (公有领域经典 · L3逐音精修)",
            "source_reference": "Johann Pachelbel《Canon and Gigue in D major》(c.1680) D大调原谱移调至C指法",
            "orig_key": "D",
            "arr_key": "C",
            "capo": 2,
            "bpm": 72,
            "time_sig": "4/4",
            "beats_per_bar": 4,
            "difficulty": 2,
            "difficulty_label": "L3 · 古典精修",
            "tags": ["L3旗舰精修", "和声万曲之母", "变调夹2品", "巴洛克变奏"],
            "strumming_tip": "变调夹夹 2 品弹 C 调；前段严格对齐卡农八音低音圣咏，第 11 小节起进入流动八分音符华彩变奏。",
            "prefer_nylon": False,
            "drum_profile": "gentle_folk",
            "rows": _build_canon_measures(),
        },
        {
            "id": "pd_romance_amor",
            "title": "爱的罗曼史 Romance de Amor",
            "artist": "西班牙传统古典吉他名曲 (公版)",
            "category": "古典指弹",
            "license": "Public Domain (公有领域经典 · L3逐音精修)",
            "source_reference": "Anonymous 19th-Century Spanish Guitar Study (Public Domain Classical Repertoire)",
            "orig_key": "Em",
            "arr_key": "Em",
            "capo": 0,
            "bpm": 84,
            "time_sig": "3/4",
            "beats_per_bar": 3,
            "difficulty": 3,
            "difficulty_label": "L3 · 原版指弹",
            "tags": ["L3旗舰精修", "古典尼龙音色", "三连音轮扫", "高把位滑音"],
            "strumming_tip": "自动适配古典尼龙弦 V1 音色；主歌一弦 7-5-3-2-0 及 12 品滑音保持歌唱性延音，仅低音量点缀木边轻敲。",
            "prefer_nylon": True,
            "drum_profile": "classical_solo",
            "rows": _build_romance_measures(),
        },
        {
            "id": "pd_greensleeves",
            "title": "绿袖子 Greensleeves",
            "artist": "16世纪英格兰传统民谣 (1580 公版)",
            "category": "古典指弹",
            "license": "Public Domain (公有领域经典 · L3逐音精修)",
            "source_reference": "1580 London Stationers' Register English Traditional Ballad / Mutopia Public Domain",
            "orig_key": "Am",
            "arr_key": "Am",
            "capo": 0,
            "bpm": 90,
            "time_sig": "3/4",
            "beats_per_bar": 3,
            "difficulty": 2,
            "difficulty_label": "L3 · 鲁特精修",
            "tags": ["L3旗舰精修", "古典尼龙音色", "3/4华尔兹", "公版英文原词"],
            "strumming_tip": "结合 Am - C - G/B - Em - E7/G# 斜杠转位低音线，主歌三拍分解，副歌『Greensleeves was all my joy』转轻华尔兹律动。",
            "prefer_nylon": True,
            "drum_profile": "gentle_folk",
            "rows": _build_greensleeves_measures(),
        },
        {
            "id": "pd_house_rising_sun",
            "title": "House of the Rising Sun (日升之屋)",
            "artist": "美国传统民谣 (公版)",
            "category": "欧美经典",
            "license": "Public Domain (公有领域经典 · L3逐音精修)",
            "source_reference": "Traditional American Folk Ballad (Library of Congress Alan Lomax Archive, Public Domain)",
            "orig_key": "Am",
            "arr_key": "Am",
            "capo": 0,
            "bpm": 78,
            "time_sig": "6/8",
            "beats_per_bar": 6,
            "difficulty": 2,
            "difficulty_label": "L3 · 民谣乐队",
            "tags": ["L3旗舰精修", "6/8拨片琶音", "钢弦+真实鼓组", "D/F#低音行进"],
            "strumming_tip": "前两小节经典 6/8 顺扫逆挑引子进入；主歌低音沿 Am-C/G-D/F#-Fmaj7 半音阶下行，第 11 小节 Crash 炸镲乐队齐入。",
            "prefer_nylon": False,
            "drum_profile": "acoustic_kit",
            "rows": _build_rising_sun_measures(),
        },
    ]

    songs: List[Dict[str, Any]] = []
    n_strings = len(tuning_midis)
    for sp in specs:
        bpm = sp["bpm"]
        bpb = sp["beats_per_bar"]
        ms_per_beat = 60000.0 / bpm
        capo_note = f"变调夹夹 {sp['capo']} 品（弹 {sp['arr_key']} 调指法唱原调 {sp['orig_key']}）" if sp["capo"] > 0 else f"{sp['arr_key']} 调原把位免变调夹"

        cpro_lines = [
            f"{{title: {sp['title']}}}",
            f"{{artist: {sp['artist']}}}",
            f"{{key: {sp['arr_key']}}}",
            f"{{capo: {sp['capo']}}}",
            f"{{tempo: {bpm}}}",
            f"{{time: {sp['time_sig']}}}",
            "",
            f"{{section: ★ L3 逐音精修 · {capo_note}}}",
            f"💡 演奏要点：{sp['strumming_tip']}",
        ]

        tab_measures = []
        measures_spec = []
        lead_events = []
        used_chords: List[str] = []

        for bar_num, ch1, ch2, style, role, lyric, note_beats, bass_notes in sp["rows"]:
            for c in (ch1, ch2):
                if c and c not in used_chords:
                    used_chords.append(c)

            cpro_lines.append(f"[{ch1}]{lyric}" + (f"  [{ch2}]" if ch2 else ""))

            bar_events = []
            bar_start_ms = (bar_num - 1) * bpb * ms_per_beat
            for idx, (beat_pos, dur_beats, n_tuple, stroke) in enumerate(note_beats):
                s_num, fret_num, tech = n_tuple
                ch_tag = ch1 if idx == 0 else (ch2 if (ch2 and beat_pos >= (bpb / 2.0 + 1.0)) else None)
                bar_events.append(
                    _ev(
                        bar=bar_num,
                        beat=beat_pos,
                        dur=dur_beats,
                        notes=[(s_num, fret_num, tech)],
                        chord=ch_tag,
                        stroke=stroke,
                        lyric=lyric if idx == 0 else "",
                    )
                )
                s_idx = n_strings - s_num
                if 0 <= s_idx < n_strings:
                    midi = tuning_midis[s_idx] + fret_num
                    ev_ms = round(bar_start_ms + (beat_pos - 1.0) * ms_per_beat)
                    vel_base = 0.70 if role == "intro" else (0.96 if role == "chorus" else 0.81)
                    # Continuous expressive phrase-arc dynamics (beat weight + 4-bar climax/cadence + ornament shaping)
                    beat_frac = abs(beat_pos - round(beat_pos))
                    if beat_frac > 0.15:
                        vel_base -= 0.09
                    elif abs(beat_pos - 1.0) < 0.05:
                        vel_base += 0.06
                    elif beat_pos in (3.0, 4.0):
                        vel_base += 0.01
                    else:
                        vel_base -= 0.05
                    if bar_num % 4 == 3:
                        vel_base += 0.04
                    elif bar_num % 4 == 0 and idx == len(note_beats) - 1:
                        vel_base -= 0.10
                    if tech in ("h", "p", "s"):
                        vel_base -= 0.06
                    elif tech == "v":
                        vel_base += 0.04
                    elif tech == "<>":
                        vel_base -= 0.08
                    if dur_beats >= 2.0:
                        vel_base += 0.03
                    vel = round(max(0.50, min(0.98, vel_base)), 3)
                    lead_events.append({
                        "ms": ev_ms,
                        "midis": [midi],
                        "velocity": vel,
                        "dur_ms": round(dur_beats * ms_per_beat),
                    })

            tab_measures.append({"events": bar_events})
            measures_spec.append({
                "ch1": ch1,
                "ch2": ch2,
                "role": role,
                "style": style,
                "bass_notes": bass_notes,
            })

        arranged = arranger_mod.arrange_structured_song(
            measures_spec=measures_spec,
            bpm=bpm,
            beats_per_bar=bpb,
            instrument="guitar",
            tuning_midis=tuning_midis,
            chord_voicing_map=voicing_map,
            humanize_ms=3.5,
            seed=sum(ord(c) for c in sp["id"]) + 99,
            drum_profile=sp["drum_profile"],
        )

        # Round 4/5 C3: top-voice melody accents on dev-set solo/nylon pieces
        if sp["id"] == "pd_romance_amor":
            for lev in lead_events:
                lev["velocity"] = round(min(0.98, float(lev.get("velocity", 0.85)) + 0.04), 3)
            for gev in arranged["stems"]["guitar"]:
                if not gev.get("is_chuck"):
                    gev["velocity"] = round(max(0.28, float(gev.get("velocity", 0.65)) - 0.04), 3)
        elif sp["id"] == "pd_greensleeves":
            for lev in lead_events:
                lev["velocity"] = round(min(0.98, float(lev.get("velocity", 0.85)) + 0.08), 3)
            for gev in arranged["stems"]["guitar"]:
                if not gev.get("is_chuck"):
                    gev["velocity"] = round(max(0.28, float(gev.get("velocity", 0.65)) - 0.04), 3)

        songs.append({
            "id": sp["id"],
            "title": sp["title"],
            "artist": sp["artist"],
            "category": sp["category"],
            "license": sp["license"],
            "quality_tier": "L3",
            "prefer_nylon": sp["prefer_nylon"],
            "source_reference": sp["source_reference"],
            "instrument": "guitar",
            "tuning_id": "guitar_standard",
            "original_key": sp["orig_key"],
            "arranged_key": sp["arr_key"],
            "capo": sp["capo"],
            "bpm": bpm,
            "time_signature": sp["time_sig"],
            "beats_per_bar": bpb,
            "difficulty": sp["difficulty"],
            "difficulty_label": sp["difficulty_label"],
            "has_barre": any(c.startswith(("F", "B", "D/F#")) and "maj7" not in c and "m7" not in c for c in used_chords),
            "chords": used_chords,
            "simplified_chords": [
                {"F": "Fmaj7", "D/F#": "D", "E7/G#": "E7", "C/G": "C", "G/B": "G", "Am/G": "Am", "C/E": "C", "Em/G": "Em"}.get(c, c)
                for c in used_chords
            ],
            "tags": [sp["category"]] + sp["tags"],
            "summary": f"{capo_note} · {sp['strumming_tip']}",
            "chordpro": "\n".join(cpro_lines),
            "alphatex": f'\\title "{sp["title"]}"\n\\tempo {bpm}\n.',
            "tab_measures": tab_measures,
            "total_ms": arranged["total_ms"],
            "stems": {
                "lead": lead_events,
                "guitar": arranged["stems"]["guitar"],
                "bass": arranged["stems"]["bass"],
                "drums": arranged["stems"]["drums"],
            },
        })

    return songs
