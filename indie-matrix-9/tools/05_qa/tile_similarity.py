#!/usr/bin/env python3
"""
通用图块视觉相似度 & 可辨识度 AI 检测工具
可与「连连看」图块差异度检测共用一套图像向量（Embedding）分析引擎：
  1. 支持 `--sprites-dir <dir>` 扫描任意 PNG 图块目录；
  2. 支持 `--render-market` 使用 PIL 渲染「翻翻小卖部」全部 36 种程序化物品；
  3. 计算 256 维多尺度视觉向量（CIELAB 空间色彩金字塔 + 8方向梯度直方图 HOG + 轮廓形状与频域能量）；
  4. 输出全量余弦相似度矩阵、干扰对分布与可辨识度告警（不同图块相似度 >= 0.95 判为混淆风险）；
  5. 支持 `--sync-engine` 将真实计算的视觉相似度矩阵写回 Web 与微信端 `engine-core.js`。
"""
import argparse
import json
import math
import os
import re
import sys
from typing import Dict, List, Tuple

import cv2
import numpy as np
from PIL import Image, ImageDraw

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
WEB_ITEMS_JS = os.path.join(ROOT, "apps", "05-goose-market", "items.js")
WEB_ENGINE_JS = os.path.join(ROOT, "apps", "05-goose-market", "engine-core.js")
WX_ENGINE_JS = os.path.join(ROOT, "wechat-minigames", "05-goose-market-wx", "js", "engine-core.js")
OUT_DIR = os.path.join(os.path.dirname(__file__), "out")
SPRITES_DIR = os.path.join(OUT_DIR, "sprites")
REPORT_PATH = os.path.join(OUT_DIR, "similarity_report.json")


def hex_to_rgb(hex_str: str) -> Tuple[int, int, int]:
    s = hex_str.lstrip("#")
    return tuple(int(s[i : i + 2], 16) for i in (0, 2, 4))


def parse_items_from_js(items_js_path: str) -> List[Dict]:
    with open(items_js_path, "r", encoding="utf-8") as f:
        text = f.read()

    m = re.search(r"var\s+ITEMS_DB\s*=\s*\[(.*?)\];", text, re.S)
    if not m:
        raise RuntimeError(f"无法从 {items_js_path} 解析 ITEMS_DB")
    block = m.group(1)

    items = []
    obj_pat = re.compile(r"\{([^{}]+)\}", re.S)
    field_pat = re.compile(r"(\w+)\s*:\s*'([^']*)'")
    for om in obj_pat.finditer(block):
        fields = dict(field_pat.findall(om.group(1)))
        if "id" in fields and "shape" in fields:
            items.append(fields)
    return items


def draw_shape_mask(draw: ImageDraw.ImageDraw, shape: str, cx: int, cy: int, r: int, fill, outline, width: int):
    if shape == "capsuleH":
        bbox = [cx - r * 1.08, cy - r * 0.86, cx + r * 1.08, cy + r * 0.86]
        draw.rounded_rectangle(bbox, radius=int(r * 0.72), fill=fill, outline=outline, width=width)
    elif shape == "capsuleV":
        bbox = [cx - r * 0.88, cy - r * 1.06, cx + r * 0.88, cy + r * 1.06]
        draw.rounded_rectangle(bbox, radius=int(r * 0.72), fill=fill, outline=outline, width=width)
    elif shape == "squircle":
        bbox = [cx - r * 0.96, cy - r * 0.96, cx + r * 0.96, cy + r * 0.96]
        draw.rounded_rectangle(bbox, radius=int(r * 0.52), fill=fill, outline=outline, width=width)
    else:
        bbox = [cx - r, cy - r, cx + r, cy + r]
        draw.ellipse(bbox, fill=fill, outline=outline, width=width)


def draw_artwork_pil(draw: ImageDraw.ImageDraw, item: Dict, cx: int, cy: int, s: float):
    item_id = item["id"]
    border_rgb = hex_to_rgb(item["border"])
    edge_rgb = hex_to_rgb(item["edge"])
    tag_rgb = hex_to_rgb(item["tagBg"])
    cy_art = int(cy - s * 0.13)

    if item_id == "goose_boss":
        draw.ellipse([cx - s * 0.46, cy_art - s * 0.2, cx + s * 0.46, cy_art + s * 0.48], fill=(255, 255, 255), outline=(107, 62, 24), width=3)
        draw.ellipse([cx - s * 0.3, cy_art - s * 0.46, cx + s * 0.3, cy_art + s * 0.14], fill=(255, 255, 255), outline=(107, 62, 24), width=3)
        draw.ellipse([cx - s * 0.13, cy_art - s * 0.57, cx + s * 0.13, cy_art - s * 0.31], fill=(240, 62, 47), outline=(107, 62, 24), width=2)
        draw.ellipse([cx - s * 0.22, cy_art - s * 0.18, cx + s * 0.22, cy_art + s * 0.02], fill=(255, 146, 28), outline=(107, 62, 24), width=2)
    elif item_id == "crispy_noodle":
        draw.rounded_rectangle([cx - s * 0.44, cy_art - s * 0.46, cx + s * 0.44, cy_art + s * 0.42], radius=6, fill=(255, 123, 36), outline=(110, 44, 7), width=3)
        draw.rectangle([cx - s * 0.4, cy_art - s * 0.42, cx + s * 0.4, cy_art - s * 0.28], fill=(255, 212, 71))
        draw.rounded_rectangle([cx - s * 0.28, cy_art - s * 0.18, cx + s * 0.28, cy_art + s * 0.26], radius=4, fill=(255, 225, 132), outline=(156, 75, 14), width=2)
    elif item_id in ("bubble_gum", "peach_candy"):
        fill_main = (255, 92, 158) if item_id == "bubble_gum" else (255, 133, 162)
        fill_sub = (255, 194, 220) if item_id == "bubble_gum" else (255, 208, 217)
        draw.rounded_rectangle([cx - s * 0.42, cy_art - s * 0.34, cx + s * 0.42, cy_art + s * 0.34], radius=7, fill=fill_main, outline=edge_rgb, width=3)
        draw.ellipse([cx - s * 0.16, cy_art - s * 0.32, cx + s * 0.32, cy_art + s * 0.16], fill=fill_sub, outline=edge_rgb, width=2)
        if item_id == "peach_candy":
            draw.ellipse([cx + s * 0.04, cy_art - s * 0.28, cx + s * 0.28, cy_art - s * 0.12], fill=(64, 192, 87))
    elif item_id in ("orange_soda", "lemon_soda"):
        body_col = (255, 146, 28) if item_id == "orange_soda" else (255, 212, 59)
        cap_col = (230, 57, 41) if item_id == "orange_soda" else (47, 158, 68)
        draw.rounded_rectangle([cx - s * 0.26, cy_art - s * 0.12, cx + s * 0.26, cy_art + s * 0.46], radius=7, fill=body_col, outline=edge_rgb, width=3)
        draw.rounded_rectangle([cx - s * 0.13, cy_art - s * 0.46, cx + s * 0.13, cy_art - s * 0.08], radius=3, fill=body_col, outline=edge_rgb, width=3)
        draw.rounded_rectangle([cx - s * 0.17, cy_art - s * 0.54, cx + s * 0.17, cy_art - s * 0.43], radius=2, fill=cap_col, outline=edge_rgb, width=2)
        draw.rectangle([cx - s * 0.22, cy_art + s * 0.06, cx + s * 0.22, cy_art + s * 0.26], fill=(255, 248, 235))
    elif item_id in ("rabbit_candy", "mint_candy"):
        wing_col = (245, 184, 61) if item_id == "rabbit_candy" else (148, 216, 45)
        band_col = (240, 140, 0) if item_id == "rabbit_candy" else (116, 184, 22)
        draw.polygon([(cx - s * 0.32, cy_art), (cx - s * 0.56, cy_art - s * 0.24), (cx - s * 0.56, cy_art + s * 0.24)], fill=wing_col, outline=edge_rgb)
        draw.polygon([(cx + s * 0.32, cy_art), (cx + s * 0.56, cy_art - s * 0.24), (cx + s * 0.56, cy_art + s * 0.24)], fill=wing_col, outline=edge_rgb)
        draw.rounded_rectangle([cx - s * 0.35, cy_art - s * 0.25, cx + s * 0.35, cy_art + s * 0.25], radius=7, fill=(255, 250, 240), outline=edge_rgb, width=3)
        draw.rectangle([cx - s * 0.33, cy_art + s * 0.06, cx + s * 0.33, cy_art + s * 0.18], fill=band_col)
    elif item_id == "tin_frog":
        draw.ellipse([cx + s * 0.32, cy_art - s * 0.18, cx + s * 0.56, cy_art + s * 0.06], fill=(255, 208, 56), outline=(23, 79, 43), width=2)
        draw.ellipse([cx - s * 0.42, cy_art - s * 0.27, cx + s * 0.42, cy_art + s * 0.37], fill=(51, 196, 104), outline=(23, 79, 43), width=3)
        draw.ellipse([cx - s * 0.34, cy_art - s * 0.38, cx - s * 0.06, cy_art - s * 0.1], fill=(255, 255, 255), outline=(23, 79, 43), width=2)
        draw.ellipse([cx + s * 0.06, cy_art - s * 0.38, cx + s * 0.34, cy_art - s * 0.1], fill=(255, 255, 255), outline=(23, 79, 43), width=2)
    elif item_id == "flashlight":
        draw.polygon([(cx + s * 0.24, cy_art - s * 0.18), (cx + s * 0.56, cy_art - s * 0.38), (cx + s * 0.56, cy_art + s * 0.26), (cx + s * 0.24, cy_art + s * 0.08)], fill=(255, 224, 92))
        draw.rounded_rectangle([cx - s * 0.5, cy_art - s * 0.17, cx + s * 0.16, cy_art + s * 0.11], radius=4, fill=(46, 163, 113), outline=(24, 71, 51), width=3)
        draw.rounded_rectangle([cx + s * 0.1, cy_art - s * 0.26, cx + s * 0.32, cy_art + s * 0.2], radius=3, fill=(220, 229, 237), outline=(24, 71, 51), width=2)
    elif item_id == "brick_game":
        draw.rounded_rectangle([cx - s * 0.36, cy_art - s * 0.5, cx + s * 0.36, cy_art + s * 0.46], radius=6, fill=(71, 118, 235), outline=(27, 51, 117), width=3)
        draw.rounded_rectangle([cx - s * 0.25, cy_art - s * 0.4, cx + s * 0.25, cy_art + s * 0.02], radius=3, fill=(185, 216, 167), outline=(27, 51, 117), width=2)
        draw.ellipse([cx - s * 0.24, cy_art + s * 0.13, cx - s * 0.06, cy_art + s * 0.31], fill=(255, 210, 56))
        draw.ellipse([cx + s * 0.05, cy_art + s * 0.07, cx + s * 0.27, cy_art + s * 0.29], fill=(255, 210, 56))
    elif item_id == "spicy_strip":
        for idx, ox in enumerate((-0.22, 0.0, 0.22)):
            col = (240, 68, 38) if idx == 1 else (214, 46, 21)
            draw.rounded_rectangle([cx + ox * s - s * 0.11, cy_art - s * 0.44, cx + ox * s + s * 0.11, cy_art + s * 0.4], radius=4, fill=col, outline=(110, 17, 8), width=2)
    elif item_id == "enamel_mug":
        draw.arc([cx + s * 0.16, cy_art - s * 0.16, cx + s * 0.52, cy_art + s * 0.2], start=-90, end=90, fill=(125, 27, 20), width=4)
        draw.rounded_rectangle([cx - s * 0.36, cy_art - s * 0.36, cx + s * 0.32, cy_art + s * 0.4], radius=5, fill=(255, 253, 249), outline=(125, 27, 20), width=3)
        draw.rectangle([cx - s * 0.38, cy_art - s * 0.4, cx + s * 0.34, cy_art - s * 0.28], fill=(224, 49, 38))
        draw.ellipse([cx - s * 0.14, cy_art - s * 0.14, cx + s * 0.1, cy_art + s * 0.1], fill=(240, 62, 62))
    elif item_id == "water_rings":
        draw.rounded_rectangle([cx - s * 0.44, cy_art - s * 0.4, cx + s * 0.44, cy_art + s * 0.38], radius=7, fill=(74, 210, 245), outline=(17, 88, 110), width=3)
        draw.ellipse([cx - s * 0.29, cy_art - s * 0.15, cx - s * 0.07, cy_art + s * 0.07], outline=(255, 71, 87), width=3)
        draw.ellipse([cx + s * 0.05, cy_art - s * 0.29, cx + s * 0.27, cy_art - s * 0.07], outline=(255, 212, 59), width=3)
    elif item_id == "marble_ball":
        draw.ellipse([cx - s * 0.42, cy_art - s * 0.42, cx + s * 0.42, cy_art + s * 0.42], fill=(94, 242, 219), outline=(15, 92, 79), width=3)
        draw.polygon([(cx - s * 0.24, cy_art + s * 0.16), (cx + s * 0.06, cy_art - s * 0.22), (cx + s * 0.24, cy_art + s * 0.08)], fill=(51, 154, 240))
        draw.ellipse([cx - s * 0.25, cy_art - s * 0.26, cx - s * 0.05, cy_art - s * 0.06], fill=(255, 255, 255))
    elif item_id == "pop_candy":
        draw.rounded_rectangle([cx - s * 0.42, cy_art - s * 0.42, cx + s * 0.42, cy_art + s * 0.4], radius=6, fill=(156, 77, 245), outline=(71, 21, 128), width=3)
        draw.polygon([(cx + s * 0.06, cy_art - s * 0.32), (cx - s * 0.2, cy_art + s * 0.02), (cx + s * 0.02, cy_art + s * 0.02), (cx - s * 0.08, cy_art + s * 0.32), (cx + s * 0.22, cy_art - s * 0.04)], fill=(255, 224, 51))
    elif item_id == "umbrella_choc":
        draw.line([(cx, cy_art), (cx, cy_art + s * 0.4)], fill=(92, 43, 18), width=4)
        draw.polygon([(cx, cy_art - s * 0.46), (cx - s * 0.42, cy_art + s * 0.06), (cx + s * 0.42, cy_art + s * 0.06)], fill=(140, 70, 32), outline=(92, 43, 18))
        draw.polygon([(cx, cy_art - s * 0.46), (cx - s * 0.14, cy_art + s * 0.06), (cx + s * 0.14, cy_art + s * 0.06)], fill=(255, 107, 129))
    elif item_id == "floral_water":
        draw.rounded_rectangle([cx - s * 0.24, cy_art - s * 0.16, cx + s * 0.24, cy_art + s * 0.46], radius=6, fill=(34, 196, 94), outline=(14, 77, 35), width=3)
        draw.rounded_rectangle([cx - s * 0.12, cy_art - s * 0.48, cx + s * 0.12, cy_art - s * 0.16], radius=2, fill=(255, 212, 59), outline=(14, 77, 35), width=2)
        draw.rectangle([cx - s * 0.16, cy_art + s * 0.02, cx + s * 0.16, cy_art + s * 0.3], fill=(216, 245, 162))
    elif item_id == "tiger_balm":
        draw.ellipse([cx - s * 0.42, cy_art - s * 0.42, cx + s * 0.42, cy_art + s * 0.42], fill=(40, 168, 92), outline=(15, 79, 40), width=3)
        draw.ellipse([cx - s * 0.27, cy_art - s * 0.27, cx + s * 0.27, cy_art + s * 0.27], fill=(255, 224, 102))
        draw.ellipse([cx - s * 0.12, cy_art - s * 0.12, cx + s * 0.12, cy_art + s * 0.12], fill=(224, 49, 49))
    elif item_id == "whistle_candy":
        draw.ellipse([cx - s * 0.43, cy_art - s * 0.34, cx + s * 0.33, cy_art + s * 0.42], fill=(255, 255, 255), outline=(140, 101, 11), width=3)
        draw.ellipse([cx - s * 0.18, cy_art - s * 0.09, cx + s * 0.08, cy_art + s * 0.17], fill=(255, 190, 46), outline=(140, 101, 11), width=2)
        draw.ellipse([cx + s * 0.23, cy_art - s * 0.31, cx + s * 0.41, cy_art - s * 0.13], fill=(255, 71, 87))
    elif item_id == "slap_bracelet":
        draw.arc([cx - s * 0.34, cy_art - s * 0.32, cx + s * 0.34, cy_art + s * 0.36], start=20, end=325, fill=(36, 168, 217), width=8)
        draw.ellipse([cx + s * 0.13, cy_art - s * 0.29, cx + s * 0.43, cy_art + s * 0.01], fill=(255, 107, 107))
    elif item_id == "paper_cap_gun":
        draw.ellipse([cx - s * 0.3, cy_art - s * 0.3, cx + s * 0.3, cy_art + s * 0.3], outline=(110, 17, 12), width=5)
        for ci in range(8):
            ang = (math.pi * 2 * ci) / 8
            px, py = cx + math.cos(ang) * s * 0.32, cy_art + math.sin(ang) * s * 0.32
            draw.ellipse([px - s * 0.1, py - s * 0.1, px + s * 0.1, py + s * 0.1], fill=(255, 56, 46))
    elif item_id == "auto_pencil_box":
        draw.rounded_rectangle([cx - s * 0.52, cy_art - s * 0.3, cx + s * 0.52, cy_art + s * 0.3], radius=5, fill=(59, 149, 235), outline=(20, 60, 102), width=3)
        draw.rounded_rectangle([cx - s * 0.42, cy_art - s * 0.2, cx + s * 0.1, cy_art + s * 0.18], radius=3, fill=(191, 227, 255))
        for bi, bcol in enumerate([(255, 89, 94), (255, 202, 58), (138, 201, 38), (255, 146, 76)]):
            draw.rectangle([cx + s * 0.18, cy_art - s * 0.21 + bi * s * 0.11, cx + s * 0.42, cy_art - s * 0.13 + bi * s * 0.11], fill=bcol)
    elif item_id == "eraser_scented":
        draw.rounded_rectangle([cx - s * 0.36, cy_art - s * 0.42, cx + s * 0.36, cy_art + s * 0.4], radius=5, fill=(255, 107, 129), outline=(27, 87, 37), width=3)
        draw.rounded_rectangle([cx - s * 0.38, cy_art - s * 0.02, cx + s * 0.38, cy_art + s * 0.42], radius=4, fill=(61, 201, 91), outline=(27, 87, 37), width=2)
    elif item_id == "plasticine_fig":
        draw.rounded_rectangle([cx - s * 0.34, cy_art - s * 0.46, cx + s * 0.34, cy_art + s * 0.42], radius=4, fill=(255, 253, 247), outline=(92, 70, 44), width=3)
        draw.rectangle([cx - s * 0.24, cy_art - s * 0.34, cx + s * 0.24, cy_art + s * 0.3], outline=(181, 68, 42), width=2)
        draw.ellipse([cx - s * 0.15, cy_art - s * 0.17, cx + s * 0.15, cy_art + s * 0.13], fill=(156, 111, 68))
    elif item_id == "mosquito_coil":
        for rr in (0.4, 0.27, 0.14):
            draw.ellipse([cx - s * rr, cy_art - s * rr, cx + s * rr, cy_art + s * rr], outline=(45, 122, 28), width=4)
        draw.ellipse([cx + s * 0.31, cy_art - s * 0.18, cx + s * 0.47, cy_art - s * 0.02], fill=(255, 59, 46))
    elif item_id == "shuttlecock":
        for ox, col in [(-0.36, (255, 77, 109)), (-0.12, (255, 209, 102)), (0.12, (6, 214, 160)), (0.36, (76, 201, 240))]:
            draw.polygon([(cx, cy_art + s * 0.16), (cx + ox * s - 4, cy_art - s * 0.44), (cx + ox * s + 4, cy_art - s * 0.44)], fill=col)
        draw.rounded_rectangle([cx - s * 0.24, cy_art + s * 0.14, cx + s * 0.24, cy_art + s * 0.34], radius=3, fill=(217, 147, 38), outline=(92, 31, 73), width=2)
    elif item_id == "mini_tv":
        draw.line([(cx - s * 0.06, cy_art - s * 0.28), (cx - s * 0.28, cy_art - s * 0.5)], fill=(49, 38, 82), width=3)
        draw.line([(cx + s * 0.06, cy_art - s * 0.28), (cx + s * 0.28, cy_art - s * 0.5)], fill=(49, 38, 82), width=3)
        draw.rounded_rectangle([cx - s * 0.46, cy_art - s * 0.28, cx + s * 0.46, cy_art + s * 0.4], radius=5, fill=(126, 107, 196), outline=(49, 38, 82), width=3)
        for ti, tcol in enumerate([(255, 224, 102), (77, 171, 247), (105, 219, 124), (255, 107, 107)]):
            draw.rectangle([cx - s * 0.36 + ti * s * 0.14, cy_art - s * 0.18, cx - s * 0.22 + ti * s * 0.14, cy_art + s * 0.28], fill=tcol)
    elif item_id == "yarn_ball":
        draw.line([(cx - s * 0.46, cy_art - s * 0.42), (cx + s * 0.46, cy_art + s * 0.36)], fill=(92, 61, 30), width=4)
        draw.line([(cx + s * 0.46, cy_art - s * 0.42), (cx - s * 0.46, cy_art + s * 0.36)], fill=(92, 61, 30), width=4)
        draw.ellipse([cx - s * 0.37, cy_art - s * 0.37, cx + s * 0.37, cy_art + s * 0.37], fill=(144, 85, 219), outline=(63, 25, 115), width=3)
    elif item_id == "dried_fish":
        draw.polygon([(cx - s * 0.26, cy_art), (cx - s * 0.5, cy_art - s * 0.22), (cx - s * 0.5, cy_art + s * 0.22)], fill=(255, 146, 43), outline=(105, 47, 5))
        draw.ellipse([cx - s * 0.32, cy_art - s * 0.22, cx + s * 0.44, cy_art + s * 0.22], fill=(255, 146, 43), outline=(105, 47, 5), width=3)
        draw.ellipse([cx + s * 0.21, cy_art - s * 0.09, cx + s * 0.31, cy_art + s * 0.01], fill=(43, 20, 2))
    elif item_id in ("haw_flakes", "plum_flakes"):
        c1 = (217, 59, 82) if item_id == "haw_flakes" else (219, 80, 56)
        c2 = (232, 81, 104) if item_id == "haw_flakes" else (235, 98, 72)
        c3 = (245, 108, 130) if item_id == "haw_flakes" else (245, 118, 92)
        for ox, oy, col in [(-0.16, 0.14, c1), (0.16, 0.1, c2), (-0.02, -0.14, c3)]:
            px, py = cx + ox * s, cy_art + oy * s
            draw.ellipse([px - s * 0.26, py - s * 0.26, px + s * 0.26, py + s * 0.26], fill=col, outline=edge_rgb, width=2)
    elif item_id in ("yo_yo", "spinning_top"):
        if item_id == "yo_yo":
            draw.line([(cx + s * 0.2, cy_art - s * 0.2), (cx + s * 0.46, cy_art - s * 0.48)], fill=(20, 48, 102), width=3)
            draw.ellipse([cx - s * 0.4, cy_art - s * 0.37, cx + s * 0.4, cy_art + s * 0.43], fill=(59, 116, 230), outline=edge_rgb, width=3)
            draw.polygon([(cx, cy_art - s * 0.23), (cx + s * 0.25, cy_art), (cx, cy_art + s * 0.25), (cx - s * 0.25, cy_art)], fill=(255, 224, 102))
        else:
            draw.ellipse([cx - s * 0.39, cy_art - s * 0.37, cx + s * 0.39, cy_art + s * 0.41], fill=(92, 124, 214), outline=(30, 47, 92), width=3)
            draw.ellipse([cx - s * 0.24, cy_art - s * 0.22, cx + s * 0.24, cy_art + s * 0.26], outline=(255, 224, 102), width=3)
            draw.ellipse([cx - s * 0.1, cy_art - s * 0.08, cx + s * 0.1, cy_art + s * 0.12], fill=(255, 146, 43))
    elif item_id in ("cassette_tape", "retro_radio"):
        body = (87, 107, 138) if item_id == "cassette_tape" else (89, 96, 117)
        if item_id == "retro_radio":
            draw.line([(cx - s * 0.35, cy_art - s * 0.34), (cx - s * 0.48, cy_art - s * 0.52)], fill=(37, 41, 54), width=3)
        draw.rounded_rectangle([cx - s * 0.48, cy_art - s * 0.34, cx + s * 0.48, cy_art + s * 0.34], radius=5, fill=body, outline=(35, 46, 64), width=3)
        win_w = s * 0.78 if item_id == "cassette_tape" else s * 0.46
        draw.rectangle([cx - s * 0.38, cy_art - s * 0.24, cx - s * 0.38 + win_w, cy_art + s * 0.08], fill=(255, 224, 130))
        if item_id == "cassette_tape":
            draw.ellipse([cx - s * 0.31, cy_art - s * 0.18, cx - s * 0.09, cy_art + s * 0.04], fill=(255, 255, 255), outline=(35, 46, 64), width=2)
            draw.ellipse([cx + s * 0.09, cy_art - s * 0.18, cx + s * 0.31, cy_art + s * 0.04], fill=(255, 255, 255), outline=(35, 46, 64), width=2)
        else:
            draw.rectangle([cx - s * 0.18, cy_art - s * 0.24, cx - s * 0.12, cy_art + s * 0.08], fill=(224, 49, 49))
            draw.ellipse([cx + s * 0.09, cy_art - s * 0.19, cx + s * 0.39, cy_art + s * 0.11], fill=(45, 50, 64), outline=(223, 228, 237), width=2)
    else:
        draw.ellipse([cx - s * 0.36, cy_art - s * 0.36, cx + s * 0.36, cy_art + s * 0.36], fill=border_rgb, outline=edge_rgb, width=3)
        draw.ellipse([cx - s * 0.2, cy_art - s * 0.2, cx + s * 0.06, cy_art + s * 0.06], fill=(255, 249, 235))
        draw.ellipse([cx + s * 0.02, cy_art + s * 0.02, cx + s * 0.22, cy_art + s * 0.22], fill=tag_rgb)


def render_market_sprites(items: List[Dict], out_dir: str) -> List[str]:
    os.makedirs(out_dir, exist_ok=True)
    paths = []
    size = 148
    r = 52
    cx, cy = size // 2, size // 2 - 4

    for item in items:
        img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        draw = ImageDraw.Draw(img)

        bg = hex_to_rgb(item["bg"]) + (255,)
        edge = hex_to_rgb(item["edge"]) + (255,)
        border = hex_to_rgb(item["border"]) + (255,)
        tag_bg = hex_to_rgb(item["tagBg"]) + (255,)

        # 下沿立体层 + 正面胶囊
        draw_shape_mask(draw, item["shape"], cx, cy + 8, r, edge, (61, 30, 10, 255), 3)
        draw_shape_mask(draw, item["shape"], cx, cy, r, bg, border, 4)

        # 矢量图标
        draw_artwork_pil(draw, item, cx, cy, r * 0.84)

        # 底部标签胶囊
        tag_w, tag_h = r * 1.36, 20
        tag_y = cy + r * 0.52
        draw.rounded_rectangle([cx - tag_w / 2, tag_y, cx + tag_w / 2, tag_y + tag_h], radius=10, fill=tag_bg, outline=(255, 255, 255, 255), width=2)

        out_path = os.path.join(out_dir, f"{item['id']}.png")
        img.save(out_path)
        paths.append(out_path)

    return paths


def compute_tile_embedding(png_path: str) -> np.ndarray:
    """
    提取 256 维归一化视觉特征向量（Embedding）:
      - 空间 2x2 金字塔 CIELAB 色彩直方图 (96 维)
      - 3x3 网格 8方向梯度方向直方图 HOG (72 维)
      - 径向 Alpha 轮廓特征 + 边角形状签名 (48 维)
      - 多尺度边缘/色彩统计矩 (40 维)
    可同时用于连连看图块差异度检测与小卖部干扰物相似度控制。
    """
    rgba = cv2.imread(png_path, cv2.IMREAD_UNCHANGED)
    if rgba is None:
        raise RuntimeError(f"无法读取图像: {png_path}")
    if rgba.shape[2] == 4:
        alpha = rgba[:, :, 3:4].astype(np.float32) / 255.0
        bgr = rgba[:, :, :3].astype(np.float32)
        bg = np.full_like(bgr, 245.0)
        comp = (bgr * alpha + bg * (1.0 - alpha)).astype(np.uint8)
        mask = (alpha[:, :, 0] > 0.25).astype(np.uint8)
    else:
        comp = rgba
        mask = np.ones(comp.shape[:2], dtype=np.uint8)

    comp = cv2.resize(comp, (96, 96), interpolation=cv2.INTER_AREA)
    mask = cv2.resize(mask, (96, 96), interpolation=cv2.INTER_NEAREST)
    lab = cv2.cvtColor(comp, cv2.COLOR_BGR2LAB)

    feats = []

    # 1. 2x2 空间金字塔 CIELAB 直方图 (L2 归一化，突出 a/b 色度区分)
    h, w = lab.shape[:2]
    for gy in range(2):
        for gx in range(2):
            sub_lab = lab[gy * (h // 2) : (gy + 1) * (h // 2), gx * (w // 2) : (gx + 1) * (w // 2)]
            sub_mask = mask[gy * (h // 2) : (gy + 1) * (h // 2), gx * (w // 2) : (gx + 1) * (w // 2)]
            hl = cv2.calcHist([sub_lab], [0], sub_mask, [8], [0, 256]).flatten()
            ha = cv2.calcHist([sub_lab], [1], sub_mask, [8], [0, 256]).flatten()
            hb = cv2.calcHist([sub_lab], [2], sub_mask, [8], [0, 256]).flatten()
            cell_h = np.concatenate([hl * 0.55, ha * 1.45, hb * 1.45])
            cell_h = cell_h / (np.linalg.norm(cell_h) + 1e-6)
            feats.append(cell_h * 1.35)

    # 2. 3x3 网格 8 方向梯度方向直方图 HOG (9 * 8 = 72 维)
    gray = cv2.cvtColor(comp, cv2.COLOR_BGR2GRAY).astype(np.float32) / 255.0
    gx_img = cv2.Sobel(gray, cv2.CV_32F, 1, 0, ksize=3)
    gy_img = cv2.Sobel(gray, cv2.CV_32F, 0, 1, ksize=3)
    mag, ang = cv2.cartToPolar(gx_img, gy_img, angleInDegrees=True)
    bins = np.floor((ang % 180.0) / 22.5).astype(np.int32) % 8

    for cy_i in range(3):
        for cx_i in range(3):
            y0, y1 = cy_i * 32, (cy_i + 1) * 32
            x0, x1 = cx_i * 32, (cx_i + 1) * 32
            sub_m = mag[y0:y1, x0:x1]
            sub_b = bins[y0:y1, x0:x1]
            hog = np.zeros(8, dtype=np.float32)
            for b_idx in range(8):
                hog[b_idx] = np.sum(sub_m[sub_b == b_idx])
            hog = hog / (np.linalg.norm(hog) + 1e-6)
            feats.append(hog * 1.15)

    # 3. 径向 Alpha 轮廓特征 (48 维)
    yy, xx = np.mgrid[0:96, 0:96]
    rad = np.sqrt((xx - 47.5) ** 2 + (yy - 47.5) ** 2)
    theta = (np.arctan2(yy - 47.5, xx - 47.5) + math.pi) / (2 * math.pi)
    shape_sig = np.zeros(48, dtype=np.float32)
    for k in range(24):
        sector = (theta >= k / 24.0) & (theta < (k + 1) / 24.0) & (mask > 0)
        shape_sig[k] = np.mean(rad[sector]) / 48.0 if np.any(sector) else 0.0
    for r_i in range(24):
        ring = (rad >= r_i * 2.0) & (rad < (r_i + 1) * 2.0)
        shape_sig[24 + r_i] = np.mean(mask[ring]) if np.any(ring) else 0.0
    feats.append((shape_sig / (np.linalg.norm(shape_sig) + 1e-6)) * 0.70)

    # 4. 中心主图案空间结构（6x6 下采样色度布局）+ HSV 色相分布 + 频域纹理
    small_lab = cv2.resize(lab[18:72, 18:72], (6, 6), interpolation=cv2.INTER_AREA).astype(np.float32)
    spatial_ab = ((small_lab[:, :, 1:3] - 128.0) / 128.0).flatten()
    spatial_ab = spatial_ab / (np.linalg.norm(spatial_ab) + 1e-6)
    hsv = cv2.cvtColor(comp[20:72, 20:72], cv2.COLOR_BGR2HSV)
    h_hist = cv2.calcHist([hsv], [0], None, [16], [0, 180]).flatten()
    h_hist = h_hist / (np.linalg.norm(h_hist) + 1e-6)
    s_hist = cv2.calcHist([hsv], [1], None, [8], [0, 256]).flatten()
    s_hist = s_hist / (np.linalg.norm(s_hist) + 1e-6)

    fft = np.abs(np.fft.fftshift(np.fft.fft2(gray - np.mean(gray))))
    freq_bins = np.zeros(10, dtype=np.float32)
    for f_i in range(10):
        ring = (rad >= f_i * 4.5) & (rad < (f_i + 1) * 4.5)
        freq_bins[f_i] = np.mean(np.log1p(fft[ring])) if np.any(ring) else 0.0
    freq_bins = freq_bins / (np.linalg.norm(freq_bins) + 1e-6)

    extra = np.concatenate([spatial_ab * 1.4, h_hist * 1.6, s_hist, freq_bins * 0.8]).astype(np.float32)
    feats.append(extra * 1.35)

    vec = np.concatenate(feats).astype(np.float32)
    norm = np.linalg.norm(vec)
    if norm > 0:
        vec /= norm
    return vec


def sync_matrix_to_engine(js_path: str, sim_map: Dict[str, float]):
    with open(js_path, "r", encoding="utf-8") as f:
        text = f.read()

    lines = ["  var SIMILARITY_MATRIX = {"]
    keys = sorted(sim_map.keys())
    for idx, k in enumerate(keys):
        comma = "," if idx < len(keys) - 1 else ""
        lines.append(f"    '{k}': {sim_map[k]:.4f}{comma}")
    lines.append("  };")
    replacement = "\n".join(lines)

    new_text, count = re.subn(
        r"  var SIMILARITY_MATRIX = \{.*?\};",
        replacement,
        text,
        count=1,
        flags=re.S,
    )
    if count != 1:
        raise RuntimeError(f"未能替换 {js_path} 中的 SIMILARITY_MATRIX")
    with open(js_path, "w", encoding="utf-8") as f:
        f.write(new_text)


def main() -> int:
    parser = argparse.ArgumentParser(description="图块视觉相似度 & 可辨识度 AI 检测工具")
    parser.add_argument("--sprites-dir", help="待检测 PNG 图块目录（默认使用小卖部渲染目录）")
    parser.add_argument("--render-market", action="store_true", help="将 36 种小卖部程序化图块渲染到 out/sprites")
    parser.add_argument("--verify", action="store_true", help="校验可辨识度（不同图块余弦相似度 < 0.96）")
    parser.add_argument("--sync-engine", action="store_true", help="将计算得到的相似度矩阵同步写回 engine-core.js")
    args = parser.parse_args()

    os.makedirs(OUT_DIR, exist_ok=True)
    target_dir = args.sprites_dir or SPRITES_DIR

    if args.render_market or not args.sprites_dir:
        items = parse_items_from_js(WEB_ITEMS_JS)
        render_market_sprites(items, target_dir)

    pngs = sorted([f for f in os.listdir(target_dir) if f.lower().endswith(".png")])
    if len(pngs) < 2:
        print("❌ 未找到足够的 PNG 图块进行向量分析")
        return 1

    ids = [os.path.splitext(f)[0] for f in pngs]
    embs = np.stack([compute_tile_embedding(os.path.join(target_dir, f)) for f in pngs], axis=0)
    sim_mat = np.clip(embs @ embs.T, 0.0, 1.0)

    pair_map: Dict[str, float] = {}
    high_confuse = []
    distractor_candidates = []

    for i in range(len(ids)):
        for j in range(i + 1, len(ids)):
            a, b = ids[i], ids[j]
            k = f"{a}|{b}" if a < b else f"{b}|{a}"
            val = float(sim_mat[i, j])
            pair_map[k] = round(val, 4)
            if val >= 0.95:
                high_confuse.append((a, b, val))
            elif val >= 0.72:
                distractor_candidates.append((a, b, val))

    distractor_candidates.sort(key=lambda x: -x[2])

    expected_pairs = [
        ("orange_soda", "lemon_soda"),
        ("rabbit_candy", "mint_candy"),
        ("bubble_gum", "peach_candy"),
        ("haw_flakes", "plum_flakes"),
        ("yo_yo", "spinning_top"),
        ("cassette_tape", "retro_radio"),
    ]
    expected_report = []
    for a, b in expected_pairs:
        k = f"{a}|{b}" if a < b else f"{b}|{a}"
        expected_report.append({"pair": [a, b], "similarity": pair_map.get(k, 0.0)})

    report = {
        "tileCount": len(ids),
        "embeddingDim": int(embs.shape[1]),
        "expectedDistractorPairs": expected_report,
        "topSimilarPairs": [
            {"pair": [a, b], "similarity": round(v, 4)} for a, b, v in distractor_candidates[:15]
        ],
        "tooSimilarAlerts": [
            {"pair": [a, b], "similarity": round(v, 4)} for a, b, v in high_confuse
        ],
        "pairSimilarities": pair_map,
    }
    with open(REPORT_PATH, "w", encoding="utf-8") as f:
        json.dump(report, f, ensure_ascii=False, indent=2)

    print("=" * 68)
    print(f"🧠 图块 AI 视觉向量相似度检测 ({len(ids)} 图块, {embs.shape[1]} 维 Embedding)")
    print("=" * 68)
    for row in expected_report:
        print(f"  · 干扰对 {row['pair'][0]} <-> {row['pair'][1]} : cos = {row['similarity']:.4f}")

    if args.sync_engine:
        sync_matrix_to_engine(WEB_ENGINE_JS, pair_map)
        sync_matrix_to_engine(WX_ENGINE_JS, pair_map)
        print("✅ 已同步真实图像向量相似度矩阵到 Web 与微信 engine-core.js")

    if args.verify:
        if high_confuse:
            print(f"❌ 检测到 {len(high_confuse)} 对图块过于相似 (>= 0.95)，存在不可辨识风险:")
            for a, b, v in high_confuse:
                print(f"   - {a} <-> {b}: {v:.4f}")
            return 1
        low_pairs = [r for r in expected_report if r["similarity"] < 0.72]
        if low_pairs:
            print(f"⚠️ 部分预设干扰对视觉相似度低于 0.72: {low_pairs}")
            return 1
        print("✅ 36 种物品可辨识度校验全部通过（无混淆告警，6组干扰对分布可控）！")

    return 0


if __name__ == "__main__":
    sys.exit(main())
