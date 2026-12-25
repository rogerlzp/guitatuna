#!/usr/bin/env python3
"""
翻翻小卖部 · 童年杂货铺 — 上线前品牌与名人/版权词自动扫描器
用法: python3 tools/05_qa/brand_scanner.py
退出码: 0 表示品牌/名人/IP引用为 0；非 0 表示检测到未清理版权词。
"""
import os
import re
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))

# 严禁出现的第三方品牌、商标、名人、动漫、游戏及招牌广告语词库
FORBIDDEN_TERMS = [
    "抓大鹅",
    "抓鹅",
    "小浣熊",
    "大白兔",
    "七颗奶糖一杯奶",
    "北冰洋",
    "红双喜",
    "六神",
    "周董",
    "周杰伦",
    "奥特曼",
    "拳皇",
    "俄罗斯方块",
    "大大泡泡糖",
    "恐龙快打",
    "周星驰",
    "古惑仔",
    "绿舌头",
    "火力少年",
    "变形金刚",
    "水浒",
    "宋江",
    "呼保义",
    "麦乳精",
    "果丹皮",
    "虎标",
]

SCAN_DIRS = [
    os.path.join(ROOT, "apps", "05-goose-market"),
    os.path.join(ROOT, "wechat-minigames", "05-goose-market-wx"),
]

# 同时检查中台索引和文档中的 05 条目相关行
TARGETED_FILES = [
    os.path.join(ROOT, "manifest.json"),
    os.path.join(ROOT, "portal", "index.html"),
    os.path.join(ROOT, "portal", "portal.js"),
    os.path.join(ROOT, "README.md"),
]

TEXT_EXTS = {".js", ".html", ".css", ".json", ".md"}


def scan_file(path: str, pattern: re.Pattern, only_05_context: bool = False) -> list[tuple[int, str, str]]:
    hits = []
    with open(path, "r", encoding="utf-8", errors="ignore") as f:
        lines = f.readlines()

    if not only_05_context:
        for idx, line in enumerate(lines, 1):
            m = pattern.search(line)
            if m:
                hits.append((idx, m.group(0), line.strip()))
        return hits

    # 对共享中台文件，定位与 05-goose-market 相关的上下窗口
    in_05_block = False
    window_countdown = 0
    for idx, line in enumerate(lines, 1):
        if "05-goose-market" in line or "05-goose-market-wx" in line:
            in_05_block = True
            window_countdown = 18
        elif window_countdown > 0:
            window_countdown -= 1
            if window_countdown == 0:
                in_05_block = False

        if in_05_block:
            m = pattern.search(line)
            if m:
                hits.append((idx, m.group(0), line.strip()))
    return hits


def main() -> int:
    pattern = re.compile("|".join(re.escape(t) for t in FORBIDDEN_TERMS))
    all_hits = []
    scanned_count = 0

    for base_dir in SCAN_DIRS:
        if not os.path.isdir(base_dir):
            continue
        for dp, _, fns in os.walk(base_dir):
            for fn in sorted(fns):
                if os.path.splitext(fn)[1].lower() not in TEXT_EXTS:
                    continue
                fp = os.path.join(dp, fn)
                scanned_count += 1
                for line_no, term, snippet in scan_file(fp, pattern, only_05_context=False):
                    all_hits.append((os.path.relpath(fp, ROOT), line_no, term, snippet))

    for fp in TARGETED_FILES:
        if not os.path.isfile(fp):
            continue
        scanned_count += 1
        for line_no, term, snippet in scan_file(fp, pattern, only_05_context=True):
            all_hits.append((os.path.relpath(fp, ROOT), line_no, term, snippet))

    print("=" * 68)
    print(f"🛡️  版权与品牌关键词扫描器 (扫描文件数: {scanned_count}, 词库: {len(FORBIDDEN_TERMS)} 项)")
    print("=" * 68)

    if all_hits:
        for rel, line_no, term, snippet in all_hits:
            print(f"❌ [{rel}:{line_no}] 命中禁用词「{term}」 -> {snippet[:100]}")
        print(f"\n共发现 {len(all_hits)} 处品牌/名人/IP引用，请清理后再提审！")
        return 1

    print("✅ 品牌、名人、动漫与第三方IP引用扫描命中数为 0，合规通过！")
    return 0


if __name__ == "__main__":
    sys.exit(main())
