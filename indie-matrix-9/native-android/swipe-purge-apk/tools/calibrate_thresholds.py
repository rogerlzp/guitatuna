#!/usr/bin/env python3
"""SwipePurge 真机阈值标定工具（Python 3.10+，仅标准库）。

用法:
    python3 tools/calibrate_thresholds.py <json...> [--min-precision 0.99] [--out report.md]
    python3 tools/calibrate_thresholds.py --self-test

只使用导出 JSON 中的数值特征（dHashHex / Int8 向量 / 拍摄时间）重新计算所有候选对，
不信任导出文件里的 pairs / summary 字段，确保标定口径与端侧 CalibrationMath 严格一致。
"""

from __future__ import annotations

import argparse
import base64
import bisect
import json
import math
import os
import subprocess
import sys
import tempfile
from collections import defaultdict
from pathlib import Path
from typing import Any

MAX_EASY_NEGATIVE_PAIRS = 2000
PERCENTILES = (5, 25, 50, 75, 95)
HAMMING_GRID = range(6, 15)                      # 6..14
COSINE_GRID = [round(0.60 + 0.01 * i, 2) for i in range(36)]   # 0.60..0.95
RESCUE_COS_GRID = [round(0.80 + 0.01 * i, 2) for i in range(20)]  # 0.80..0.99
RESCUE_HAMMING_GRID = range(14, 23)              # 14..22
DEFAULT_MIN_PRECISION = 0.99


def signed_int8(raw: bytes | None) -> list[int] | None:
    if not raw:
        return None
    return [b - 256 if b > 127 else b for b in raw]


def decode_embedding(value: Any) -> list[int] | None:
    if not isinstance(value, str) or not value:
        return None
    try:
        return signed_int8(base64.b64decode(value, validate=True))
    except (ValueError, TypeError):
        return None


def cosine_int8(a: list[int] | None, b: list[int] | None) -> float | None:
    if not a or not b or len(a) != len(b):
        return None
    dot = 0
    norm_a = 0
    norm_b = 0
    for va, vb in zip(a, b):
        dot += va * vb
        norm_a += va * va
        norm_b += vb * vb
    if norm_a == 0 or norm_b == 0:
        return None
    return max(-1.0, min(1.0, dot / (math.sqrt(norm_a) * math.sqrt(norm_b))))


def hamming_hex(hex_a: str, hex_b: str) -> int | None:
    try:
        return (int(hex_a, 16) ^ int(hex_b, 16)).bit_count()
    except (ValueError, TypeError):
        return None


def load_and_merge(paths: list[str]) -> tuple[list[dict[str, Any]], list[dict[str, Any]]]:
    """合并多设备导出，按文件重新编号 groupId 保证全局唯一。"""
    groups: list[dict[str, Any]] = []
    metas: list[dict[str, Any]] = []
    next_group_id = 1
    for path in paths:
        with open(path, "r", encoding="utf-8") as fh:
            data = json.load(fh)
        if data.get("schema") != "swipepurge-calib/1":
            raise ValueError(f"{path}: 未知 schema {data.get('schema')!r}")
        metas.append({
            "path": os.path.basename(path),
            "device": data.get("device", {}),
            "appVersionName": data.get("appVersionName", ""),
            "appVersionCode": data.get("appVersionCode", 0),
            "calibrationTag": data.get("calibrationTag", ""),
            "exportedAt": data.get("exportedAt", ""),
            "currentThresholds": data.get("currentThresholds", {}),
        })
        for group in data.get("groups", []):
            label = group.get("label")
            if label not in ("BURST", "NOT_BURST"):
                continue
            images = []
            for im in group.get("images", []):
                images.append({
                    "groupId": next_group_id,
                    "label": label,
                    "index": im.get("index", len(images)),
                    "dHashHex": im.get("dHashHex", ""),
                    "timestampMs": im.get("timestampMs", 0),
                    "timestampSource": im.get("timestampSource", "none"),
                    "embV2": decode_embedding(im.get("embV2Base64")),
                    "embV2Ver": im.get("embV2Ver", 0),
                    "embFallback": decode_embedding(im.get("embFallbackBase64")),
                })
            if images:
                groups.append({"groupId": next_group_id, "label": label, "images": images})
                next_group_id += 1
    if not groups:
        raise ValueError("没有找到任何可用标定点组")
    return groups, metas


def make_pair(kind: str, a: dict[str, Any], b: dict[str, Any], thresholds: dict[str, Any]) -> dict[str, Any]:
    hamming = hamming_hex(a["dHashHex"], b["dHashHex"])
    cos_v2 = None
    if (a["embV2"] is not None and b["embV2"] is not None and
            a["embV2Ver"] != 0 and a["embV2Ver"] == b["embV2Ver"] and
            len(a["embV2"]) == len(b["embV2"])):
        cos_v2 = cosine_int8(a["embV2"], b["embV2"])
    cos_fb = cosine_int8(a["embFallback"], b["embFallback"])

    ta, tb = a["timestampMs"], b["timestampMs"]
    delta_ms = abs(ta - tb) if ta > 0 and tb > 0 else -1

    if cos_v2 is not None:
        hybrid_max = int(thresholds.get("hybridMaxHamming", 10))
        hybrid_min = float(thresholds.get("hybridMinCosine", 0.80))
        rescue_max = int(thresholds.get("rescueMaxHamming", 18))
        rescue_min = float(thresholds.get("rescueMinCosine", 0.90))
        predicted = ((hamming <= hybrid_max and cos_v2 >= hybrid_min) or
                     (cos_v2 >= rescue_min and hamming <= rescue_max))
    else:
        predicted = hamming <= 10  # ImageAnalyzer.SIMILAR_HAMMING_THRESHOLD

    return {
        "kind": kind,
        "hamming": hamming,
        "cosV2": cos_v2,
        "cosFallback": cos_fb,
        "deltaMs": delta_ms,
        "predictedMerge": bool(predicted),
    }


def recompute_pairs(groups: list[dict[str, Any]], thresholds: dict[str, Any]) -> list[dict[str, Any]]:
    """严格按端侧 CalibrationMath 规则从每图数值特征重算全部候选对。"""
    pairs: list[dict[str, Any]] = []
    burst_first: list[dict[str, Any]] = []
    for group in sorted(groups, key=lambda g: g["groupId"]):
        members = group["images"]
        if not members:
            continue
        kind = "POSITIVE" if group["label"] == "BURST" else "HARD_NEGATIVE"
        if group["label"] == "BURST":
            burst_first.append(members[0])
        for i in range(len(members)):
            for j in range(i + 1, len(members)):
                pairs.append(make_pair(kind, members[i], members[j], thresholds))
    easy = 0
    for i in range(len(burst_first)):
        for j in range(i + 1, len(burst_first)):
            if easy >= MAX_EASY_NEGATIVE_PAIRS:
                return pairs
            pairs.append(make_pair("EASY_NEGATIVE", burst_first[i], burst_first[j], thresholds))
            easy += 1
    return pairs


def percentile(values: list[float], p: int) -> float:
    if not values:
        return 0.0
    s = sorted(values)
    k = (len(s) - 1) * p / 100.0
    lo = int(math.floor(k))
    hi = int(math.ceil(k))
    if lo == hi:
        return s[lo]
    return s[lo] + (s[hi] - s[lo]) * (k - lo)


def fmt_pct(value: float) -> str:
    return f"{value * 100:.2f}%"


def evaluate_current(pairs: list[dict[str, Any]]) -> dict[str, Any]:
    counts = {"POSITIVE": 0, "HARD_NEGATIVE": 0, "EASY_NEGATIVE": 0}
    hits = {"POSITIVE": 0, "HARD_NEGATIVE": 0, "EASY_NEGATIVE": 0}
    for p in pairs:
        counts[p["kind"]] += 1
        if p["predictedMerge"]:
            hits[p["kind"]] += 1
    pos = counts["POSITIVE"]
    hard = counts["HARD_NEGATIVE"]
    easy = counts["EASY_NEGATIVE"]
    neg = hard + easy
    return {
        "positives": pos,
        "hardNegatives": hard,
        "easyNegatives": easy,
        "recall": hits["POSITIVE"] / pos if pos else 0.0,
        "hardFalseMergeRate": hits["HARD_NEGATIVE"] / hard if hard else 0.0,
        "easyFalseMergeRate": hits["EASY_NEGATIVE"] / easy if easy else 0.0,
        "overallNegativeFalseMergeRate": (hits["HARD_NEGATIVE"] + hits["EASY_NEGATIVE"]) / neg if neg else 0.0,
    }


def grid_search(
    pairs: list[dict[str, Any]],
    cosine_key: str,
    min_precision: float,
) -> dict[str, Any]:
    """在指定向量空间（v2 或 fallback）上做阈值网格搜索。"""
    subset = [p for p in pairs if p[cosine_key] is not None and p["hamming"] is not None]
    # 预计算每个 hamming 桶中 cos >= 各离散阈值的各类数量
    buckets: dict[tuple[int, str], list[float]] = defaultdict(list)
    for p in subset:
        buckets[(p["hamming"], p["kind"])].append(p[cosine_key])
    thresholds = [round(0.60 + 0.01 * i, 2) for i in range(40)]  # 0.60..0.99
    sorted_cos = {k: sorted(v) for k, v in buckets.items()}
    ge_count: dict[tuple[int, str, int], int] = {}
    for (h, kind), values in sorted_cos.items():
        for ti, thr in enumerate(thresholds):
            ge_count[(h, kind, ti)] = len(values) - bisect.bisect_left(values, thr)

    totals = {
        kind: sum(1 for p in subset if p["kind"] == kind)
        for kind in ("POSITIVE", "HARD_NEGATIVE", "EASY_NEGATIVE")
    }
    hard_limit = 0.01
    overall_limit = min(0.005, max(0.0, 1.0 - min_precision))
    hamming_values = sorted({p["hamming"] for p in subset})

    best_feasible: dict[str, Any] | None = None
    best_fallback: dict[str, Any] | None = None

    def index_of(cos: float) -> int:
        return max(0, min(len(thresholds) - 1, int(round((cos - 0.60) * 100))))

    for hybrid_max in HAMMING_GRID:
        for hybrid_min in COSINE_GRID:
            hybrid_ti = index_of(hybrid_min)
            for rescue_min in RESCUE_COS_GRID:
                rescue_ti = index_of(rescue_min)
                for rescue_max in RESCUE_HAMMING_GRID:
                    hits = {"POSITIVE": 0, "HARD_NEGATIVE": 0, "EASY_NEGATIVE": 0}
                    for h in hamming_values:
                        ti = None
                        if h <= hybrid_max and h <= rescue_max:
                            ti = max(hybrid_ti, rescue_ti)
                        elif h <= hybrid_max:
                            ti = hybrid_ti
                        elif h <= rescue_max:
                            ti = rescue_ti
                        if ti is None:
                            continue
                        for kind in hits:
                            hits[kind] += ge_count.get((h, kind, ti), 0)
                    pos = totals["POSITIVE"]
                    hard = totals["HARD_NEGATIVE"]
                    easy = totals["EASY_NEGATIVE"]
                    neg = hard + easy
                    recall = hits["POSITIVE"] / pos if pos else 0.0
                    hard_fmr = hits["HARD_NEGATIVE"] / hard if hard else 0.0
                    easy_fmr = hits["EASY_NEGATIVE"] / easy if easy else 0.0
                    overall_fmr = (hits["HARD_NEGATIVE"] + hits["EASY_NEGATIVE"]) / neg if neg else 0.0
                    candidate = {
                        "hybridMaxHamming": hybrid_max,
                        "hybridMinCosine": hybrid_min,
                        "rescueMaxHamming": rescue_max,
                        "rescueMinCosine": rescue_min,
                        "recall": recall,
                        "hardFalseMergeRate": hard_fmr,
                        "easyFalseMergeRate": easy_fmr,
                        "overallNegativeFalseMergeRate": overall_fmr,
                        "pairCount": len(subset),
                    }
                    if hard_fmr <= hard_limit and overall_fmr <= overall_limit:
                        if best_feasible is None or (recall, -hard_fmr, -overall_fmr) > (
                            best_feasible["recall"], -best_feasible["hardFalseMergeRate"],
                            -best_feasible["overallNegativeFalseMergeRate"]
                        ):
                            best_feasible = candidate
                    fallback_score = (hard_fmr + overall_fmr, -recall)
                    if best_fallback is None:
                        best_fallback = candidate
                    else:
                        cur_score = (
                            best_fallback["hardFalseMergeRate"] + best_fallback["overallNegativeFalseMergeRate"],
                            -best_fallback["recall"],
                        )
                        if fallback_score < cur_score:
                            best_fallback = candidate

    return {
        "best": best_feasible or best_fallback,
        "feasible": best_feasible is not None,
        "hardLimit": hard_limit,
        "overallLimit": overall_limit,
        "pairCount": len(subset),
    }


def kotlin_snippet(v2: dict[str, Any] | None, fb: dict[str, Any] | None,
                   similar_search_min_cosine: float, base: dict[str, Any]) -> str:
    def f(value: Any) -> str:
        return f"{float(value):.2f}f"

    b = v2["best"] if v2 and v2["best"] else (fb["best"] if fb and fb["best"] else None)
    if b is None:
        return "// 没有足够的有效向量对，无法生成候选阈值"
    hybrid_max = int(b["hybridMaxHamming"])
    hybrid_min = float(b["hybridMinCosine"])
    rescue_max = int(b["rescueMaxHamming"])
    rescue_min = float(b["rescueMinCosine"])
    return (
        "SemanticThresholds(\n"
        f"    hybridMaxHamming = {hybrid_max},\n"
        f"    hybridMinCosine = {f(hybrid_min)},\n"
        f"    rescueMaxHamming = {rescue_max},\n"
        f"    rescueMinCosine = {f(rescue_min)},\n"
        f"    junkMinCosine = {f(base.get('junkMinCosine', 0.84))},\n"
        f"    keepMaxCosine = {f(base.get('keepMaxCosine', 0.86))},\n"
        f"    junkMarginOverKeep = {f(base.get('junkMarginOverKeep', 0.06))},\n"
        f"    similarSearchMinCosine = {f(similar_search_min_cosine)}\n"
        ")"
    )


def build_report(
    paths: list[str],
    groups: list[dict[str, Any]],
    metas: list[dict[str, Any]],
    pairs: list[dict[str, Any]],
    current: dict[str, Any],
    v2: dict[str, Any],
    fb: dict[str, Any],
    min_precision: float,
    similar_search_min_cosine: float,
) -> str:
    lines: list[str] = []
    add = lines.append
    add("# SwipePurge 真机阈值标定报告")
    add("")
    add(f"- 输入文件：{', '.join(os.path.basename(p) for p in paths)}")
    add(f"- 合并标定点组：{len(groups)}（连拍 {sum(1 for g in groups if g['label'] == 'BURST')} / "
        f"像但不是连拍 {sum(1 for g in groups if g['label'] == 'NOT_BURST')}）")
    add(f"- 重算候选对：{len(pairs)}（POSITIVE {current['positives']} / "
        f"HARD_NEGATIVE {current['hardNegatives']} / EASY_NEGATIVE {current['easyNegatives']}）")
    add(f"- `--min-precision`：{min_precision:.3f}（硬约束 hardFalseMergeRate <= 0.01 且 "
        f"overallNegativeFalseMergeRate <= {v2['overallLimit']:.4f}）")
    add("")
    add("## 设备来源")
    add("")
    for m in metas:
        dev = m["device"]
        add(f"- `{m['path']}`：{dev.get('manufacturer', '?')} {dev.get('model', '?')} "
            f"(SDK {dev.get('sdkInt', '?')}) · v{m['appVersionName']} ({m['appVersionCode']}) · "
            f"tag={m['calibrationTag']} · {m['exportedAt']}")
    add("")
    add("## 当前规则指标（从特征重算）")
    add("")
    add(f"- 连拍召回 recall = **{fmt_pct(current['recall'])}**")
    add(f"- 相似非连拍误合并 hardFalseMergeRate = **{fmt_pct(current['hardFalseMergeRate'])}**")
    add(f"- 跨组连拍误合并 easyFalseMergeRate = **{fmt_pct(current['easyFalseMergeRate'])}**")
    add(f"- 负样本总体误合并 overallNegativeFalseMergeRate = **{fmt_pct(current['overallNegativeFalseMergeRate'])}**")
    add("")

    add("## 分位数分布（p5 / p25 / p50 / p75 / p95）")
    add("")
    add("| 类别 | 对数 | 指标 | p5 | p25 | p50 | p75 | p95 |")
    add("| --- | ---: | --- | ---: | ---: | ---: | ---: | ---: |")
    for kind in ("POSITIVE", "HARD_NEGATIVE", "EASY_NEGATIVE"):
        sub = [p for p in pairs if p["kind"] == kind]
        hams = [float(p["hamming"]) for p in sub if p["hamming"] is not None]
        cos_vals = [p["cosV2"] if p["cosV2"] is not None else p["cosFallback"]
                    for p in sub]
        cos_vals = [c for c in cos_vals if c is not None]
        for metric, vals in (("hamming", hams), ("cosine", cos_vals)):
            ps = [percentile(vals, p) for p in PERCENTILES]
            add(f"| {kind} | {len(sub)} | {metric} | " +
                " | ".join(f"{v:.3f}" for v in ps) + " |")
    add("")

    for title, res in (
        ("v2 向量网格搜索（embV2Ver == 2）", v2),
        ("fallback 向量网格搜索（embFallbackBase64）", fb),
    ):
        add(f"## {title}")
        add("")
        add(f"- 有效对数：{res['pairCount']}")
        b = res["best"]
        if b is None:
            add("- 无足够有效向量对，跳过。")
            add("")
            continue
        if not res["feasible"]:
            add("> ⚠️ **警告：没有任何组合满足硬约束 "
                f"(hardFalseMergeRate <= 0.01 且 overallNegativeFalseMergeRate <= {res['overallLimit']:.4f})！"
                "已回退为「先最小化误合并、再最大化召回」的次优组合，请补充更多真机困难负样本后重新标定。**")
            add("")
        add(f"- `hybridMaxHamming = {b['hybridMaxHamming']}`")
        add(f"- `hybridMinCosine = {b['hybridMinCosine']:.2f}f`")
        add(f"- `rescueMaxHamming = {b['rescueMaxHamming']}`")
        add(f"- `rescueMinCosine = {b['rescueMinCosine']:.2f}f`")
        add(f"- 连拍召回 = {fmt_pct(b['recall'])} · hardFalseMergeRate = {fmt_pct(b['hardFalseMergeRate'])} · "
            f"easyFalseMergeRate = {fmt_pct(b['easyFalseMergeRate'])} · "
            f"overallNegativeFalseMergeRate = {fmt_pct(b['overallNegativeFalseMergeRate'])}")
        add("")

    positive_cos = [p["cosV2"] if p["cosV2"] is not None else p["cosFallback"]
                    for p in pairs if p["kind"] == "POSITIVE"]
    positive_cos = [c for c in positive_cos if c is not None]
    add("## 以图搜图阈值")
    add("")
    add(f"- `similarSearchMinCosine = {similar_search_min_cosine:.2f}f`（正样本余弦 p10）")
    add("")
    add("## 不可由连拍对标定的字段")
    add("")
    add("junkMinCosine / keepMaxCosine / junkMarginOverKeep 无法由连拍对数据标定，保持不变")
    add("")
    add("## 可直接粘贴的 Kotlin 阈值")
    add("")
    base = metas[0]["currentThresholds"] if metas else {}
    add("```kotlin")
    add(kotlin_snippet(v2, fb, similar_search_min_cosine, base))
    add("```")
    add("")
    return "\n".join(lines)


def run_pipeline(paths: list[str], min_precision: float, out: str | None) -> str:
    groups, metas = load_and_merge(paths)
    base = metas[0]["currentThresholds"] if metas else {}
    pairs = recompute_pairs(groups, base)
    current = evaluate_current(pairs)
    v2 = grid_search(pairs, "cosV2", min_precision)
    fb = grid_search(pairs, "cosFallback", min_precision)
    positive_cos = [p["cosV2"] if p["cosV2"] is not None else p["cosFallback"]
                    for p in pairs if p["kind"] == "POSITIVE"]
    positive_cos = [c for c in positive_cos if c is not None]
    similar_search_min_cosine = percentile(positive_cos, 10) if positive_cos else 0.72
    report = build_report(paths, groups, metas, pairs, current, v2, fb,
                          min_precision, similar_search_min_cosine)
    if out:
        Path(out).write_text(report, encoding="utf-8")
    else:
        sys.stdout.write(report)
    return report


def synthetic_export(path: Path, seed: int, group_count: int) -> None:
    """构造纯数值特征的合成导出文件用于 self-test。"""
    groups = []
    for g in range(group_count):
        base_vec = [((i * 7 + seed * 13 + g * 41) % 251 - 125) for i in range(128)]
        is_burst = (g % 2 == 0)
        n = 3
        images = []
        for k in range(n):
            jitter = 0 if is_burst else (k * 37 + g * 11) % 64
            h = (0x123456789ABCDEF0 ^ (seed * 0x1111) ^ (g * 0x3333) ^ jitter) & ((1 << 64) - 1)
            vec = [max(-127, min(127, base_vec[i] + (0 if is_burst else (k * 53 + g * 31 + i * 7) % 180)))
                   for i in range(128)]
            images.append({
                "index": k,
                "dHashHex": f"{h:016x}",
                "timestampMs": 1_700_000_000_000 + g * 100_000 + k * 1000,
                "timestampSource": "mediastore",
                "embV2Ver": 2,
                "embV2Base64": base64.b64encode(bytes(v & 0xFF for v in vec)).decode("ascii"),
                "embFallbackBase64": base64.b64encode(bytes(v & 0xFF for v in vec)).decode("ascii"),
                "width": 1080,
                "height": 1920,
            })
        groups.append({"groupId": g + 1, "label": "BURST" if is_burst else "NOT_BURST", "images": images})
    payload = {
        "schema": "swipepurge-calib/1",
        "exportedAt": "2026-12-24T00:00:00+08:00",
        "appVersionName": "3.4.0-alpha1-calib",
        "appVersionCode": 34,
        "device": {"manufacturer": "Synthetic", "model": "TestDevice", "sdkInt": 35},
        "embeddingModelVersion": 2,
        "calibrationTag": "uncalibrated-v2-2026-12-24",
        "currentThresholds": {
            "hybridMaxHamming": 10,
            "hybridMinCosine": 0.80,
            "rescueMaxHamming": 18,
            "rescueMinCosine": 0.90,
            "junkMinCosine": 0.84,
            "keepMaxCosine": 0.86,
            "junkMarginOverKeep": 0.06,
            "similarSearchMinCosine": 0.72,
        },
        "groups": groups,
    }
    path.write_text(json.dumps(payload), encoding="utf-8")


def self_test() -> int:
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        f1, f2 = root / "device_a.json", root / "device_b.json"
        synthetic_export(f1, seed=1, group_count=6)
        synthetic_export(f2, seed=2, group_count=4)
        report_path = root / "report.md"
        proc = subprocess.run(
            [sys.executable, os.path.abspath(__file__), str(f1), str(f2),
             "--min-precision", "0.99", "--out", str(report_path)],
            capture_output=True, text=True, check=False,
        )
        if proc.returncode != 0:
            print(f"self-test 失败：pipeline 退出码 {proc.returncode}\n{proc.stderr}", file=sys.stderr)
            return proc.returncode
        report = report_path.read_text(encoding="utf-8")
        expected_keys = [
            "p5", "p25", "p50", "p75", "p95",
            "POSITIVE", "HARD_NEGATIVE", "EASY_NEGATIVE",
            "hybridMaxHamming", "hybridMinCosine", "rescueMaxHamming", "rescueMinCosine",
            "similarSearchMinCosine", "SemanticThresholds(",
            "v2 向量网格搜索", "fallback 向量网格搜索",
            "junkMinCosine / keepMaxCosine / junkMarginOverKeep 无法由连拍对数据标定，保持不变",
        ]
        missing = [k for k in expected_keys if k not in report]
        if missing:
            print(f"self-test 失败：报告缺少 {missing}", file=sys.stderr)
            return 1
        print("self-test 通过：多文件合并、特征重算、网格搜索与 Kotlin 片段输出均正常。")
        return 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="SwipePurge 真机阈值标定工具")
    parser.add_argument("json", nargs="*", help="一个或多个真机导出的 swipepurge-calib/1 JSON 文件")
    parser.add_argument("--min-precision", type=float, default=DEFAULT_MIN_PRECISION,
                        help="负样本precision下限（默认 0.99）")
    parser.add_argument("--out", help="报告输出路径（默认打印到标准输出）")
    parser.add_argument("--self-test", action="store_true", help="生成合成数据并运行自检")
    args = parser.parse_args(argv)
    if args.self_test:
        return self_test()
    if not args.json:
        parser.error("请提供至少一个标定 JSON 文件，或使用 --self-test")
    try:
        run_pipeline(args.json, args.min_precision, args.out)
    except (OSError, ValueError, json.JSONDecodeError) as exc:
        print(f"错误：{exc}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
