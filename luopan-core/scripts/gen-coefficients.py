#!/usr/bin/env python3
"""从 pygeomag 随库分发的 WMM_2025.COF 生成 src/wmm/coefficients.ts。

用法:
    python3 scripts/gen-coefficients.py [COF路径]

系数本身属公有领域（NOAA WMM2025）。本脚本只做格式转换。
"""
import os
import sys

DEFAULT_COF = os.path.join(
    os.path.dirname(__import__("pygeomag").__file__), "wmm", "WMM_2025.COF"
)
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "wmm", "coefficients.ts")

HEADER = """/**
 * WMM2025 Gauss 系数（主磁场 nT，长期变化 nT/年）。
 *
 * 数据来源：NOAA/NCEI World Magnetic Model 2025，2025.0-2030.0 有效。
 * 系数本身属公有领域（美国政府作品）。
 *
 * 取值自 pygeomag 1.1.0（MIT, Copyright 2023 Justin Myers）随库分发的 WMM_2025.COF，
 * 已与 NOAA 官方技术报告表 2 抽查核对一致，并整体通过官方 12 点测试值。
 *
 * 生成脚本：scripts/gen-coefficients.py —— 请勿手改本文件。
 */

export interface GaussCoefficient {
  /** 阶数 n */
  readonly n: number;
  /** 次数 m */
  readonly m: number;
  /** g(n,m) 主磁场 nT */
  readonly g: number;
  /** h(n,m) 主磁场 nT；m=0 时恒为 0 */
  readonly h: number;
  /** g(n,m) 年变化率 nT/年 */
  readonly gDot: number;
  /** h(n,m) 年变化率 nT/年；m=0 时恒为 0 */
  readonly hDot: number;
}

/** WMM2025 有效区间（十进制年）。 */
export const WMM2025_START_YEAR = 2025.0;
export const WMM2025_END_YEAR = 2030.0;

export const WMM2025_COEFFICIENTS: readonly GaussCoefficient[] = [
"""

FOOTER = """ ];

/** 最大阶数 N（WMM 为 12）。 */
export const WMM2025_MAX_DEGREE = %d;
"""


def main() -> int:
    cof = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_COF
    rows = []
    for line in open(cof, encoding="utf-8"):
        parts = line.split()
        if len(parts) < 4:
            continue
        try:
            n, m = int(parts[0]), int(parts[1])
        except ValueError:
            continue
        vals = parts[2:6]
        while len(vals) < 4:
            vals.append("0.0")
        rows.append((n, m, [float(v) for v in vals]))

    if not rows:
        print("未解析到系数，检查 COF 路径:", cof)
        return 1

    max_n = max(r[0] for r in rows)
    body = []
    for n, m, (g, h, gd, hd) in rows:
        body.append(
            "  { n: %d, m: %d, g: %r, h: %r, gDot: %r, hDot: %r }," % (n, m, g, h, gd, hd)
        )

    text = HEADER + "\n".join(body) + "\n" + FOOTER % max_n
    out = os.path.normpath(OUT)
    os.makedirs(os.path.dirname(out), exist_ok=True)
    with open(out, "w", encoding="utf-8") as f:
        f.write(text)

    print("COF   :", cof)
    print("输出  :", out)
    print("系数行:", len(rows))
    print("最大阶:", max_n)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
