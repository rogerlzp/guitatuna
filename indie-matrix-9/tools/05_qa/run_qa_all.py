#!/usr/bin/env python3
"""
翻翻小卖部 · 童年杂货铺
一键自动化验收总入口：
1. brand_scanner.py                - 版权与品牌/名人关键词零容忍扫描
2. tile_similarity.py --verify     - 36 种原创道具向量相似度与辨识度检测
3. level_sim_and_fairness.js       - 180 关无道具公平性 + 1080 局视觉搜索模拟玩家曲线验证
4. verify_all.py                   - 全矩阵 JS 语法 / 资源 / 小游戏包体 / 后端 SQLite 联调检查
"""

import os
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))


def run_step(title, cmd):
    print("\n" + "=" * 72)
    print(f"🚀 {title}")
    print(f"   CMD: {' '.join(cmd)}")
    print("=" * 72)
    proc = subprocess.run(cmd, cwd=ROOT)
    if proc.returncode != 0:
        print(f"\n❌ 验收步骤失败: {title} (exit={proc.returncode})")
        return proc.returncode
    print(f"✅ 通过: {title}")
    return 0


def main():
    steps = [
        ("1/4 版权与品牌关键词扫描", [sys.executable, "tools/05_qa/brand_scanner.py"]),
        ("2/4 AI 视觉相似度与辨识度检测", [sys.executable, "tools/05_qa/tile_similarity.py", "--render-market", "--verify"]),
        ("3/4 关卡公平性与模拟玩家时间/失败率曲线校验", ["node", "tools/05_qa/level_sim_and_fairness.js"]),
        ("4/4 矩阵工程全量构建与运行自检 (verify_all.py)", [sys.executable, "verify_all.py"]),
    ]

    for title, cmd in steps:
        rc = run_step(title, cmd)
        if rc != 0:
            sys.exit(rc)

    print("\n" + "=" * 72)
    print("🎉 全部 4 项验收测试已通过！(版权 0 命中 / 相似度合规 / 公平性与曲线达标 / verify_all 通过)")
    print("=" * 72)


if __name__ == "__main__":
    main()
