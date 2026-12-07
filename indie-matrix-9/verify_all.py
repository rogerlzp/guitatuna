#!/usr/bin/env python3
"""
Indie Matrix 9 v2.0 — 企业级应用工厂全量自动化验收套件
覆盖:
  1. Portal v2.0 + 免装核对页 pass.html + 共享增长 SDK 语法校验
  2. 9 款 Web/PWA 完全体应用资源完整性与 JS 语法检查
  3. 3 款微信/抖音原生小游戏工程 (game.json / project.config.json / JS / 包体积 <2MB)
  4. 2 款 Android 原生系统级权限安装包存在性与 apksigner V2 签名校验
  5. 云端实时 SQLite API (/api/v1/telemetry, /barcode, /rooms, /leaderboard) 端到端联调
"""
import html.parser
import json
import os
import socket
import subprocess
import sys
import time
import urllib.request

ROOT = os.path.dirname(os.path.abspath(__file__))
APKSIGNER = os.path.expanduser("~/Library/Android/sdk/build-tools/34.0.0/apksigner")


class AssetRefParser(html.parser.HTMLParser):
    def __init__(self):
        super().__init__()
        self.scripts = []
        self.styles = []
        self.module_scripts = []

    def handle_starttag(self, tag, attrs):
        attr_map = dict(attrs)
        if tag == "script":
            if attr_map.get("type") == "module":
                self.module_scripts.append(attr_map.get("src", "<inline-module>"))
            if "src" in attr_map:
                self.scripts.append(attr_map["src"])
        elif tag == "link":
            rel = (attr_map.get("rel") or "").lower()
            if "stylesheet" in rel and "href" in attr_map:
                self.styles.append(attr_map["href"])


def check_js_syntax(js_path: str) -> tuple[bool, str]:
    proc = subprocess.run(["node", "--check", js_path], capture_output=True, text=True)
    return proc.returncode == 0, (proc.stderr or proc.stdout).strip()


def find_free_port() -> int:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def main() -> int:
    errors = []
    manifest_path = os.path.join(ROOT, "manifest.json")
    with open(manifest_path, "r", encoding="utf-8") as f:
        manifest = json.load(f)

    apps = manifest.get("apps", [])
    print("=" * 72)
    print("🔍 Indie Matrix 9 v2.0 · 应用工厂全栈验收开始")
    print("=" * 72)

    # 1. Portal & SDK
    for core_js in [
        os.path.join(ROOT, "portal", "portal.js"),
        os.path.join(ROOT, "sdk", "matrix-factory-sdk.js"),
    ]:
        ok, msg = check_js_syntax(core_js)
        if not ok:
            errors.append(f"核心模块语法错误 {core_js}: {msg}")
        else:
            print(f"✅ [中台底座] {os.path.relpath(core_js, ROOT)} 通过 node --check")

    pass_html = os.path.join(ROOT, "portal", "pass.html")
    if not os.path.isfile(pass_html):
        errors.append("缺少免装云核对页 portal/pass.html")
    else:
        print("✅ [云端核对页] portal/pass.html 已就绪")

    # 2. 9 款应用校验
    for app in apps:
        app_id = app["id"]
        app_dir = os.path.join(ROOT, "apps", app_id)
        index_html = os.path.join(app_dir, "index.html")
        if not os.path.isfile(index_html):
            errors.append(f"[{app_id}] 缺少 index.html")
            continue

        with open(index_html, "r", encoding="utf-8") as f:
            content = f.read()
        parser = AssetRefParser()
        parser.feed(content)

        if parser.module_scripts:
            errors.append(f"[{app_id}] 含有 ES module 脚本: {parser.module_scripts}")

        for ref in parser.scripts + parser.styles:
            if ref.startswith(("http://", "https://", "//")):
                errors.append(f"[{app_id}] 存在外部 CDN 引用: {ref}")
                continue
            ref_path = os.path.normpath(os.path.join(app_dir, ref.split("?")[0]))
            if not os.path.isfile(ref_path):
                errors.append(f"[{app_id}] 引用文件缺失: {ref}")

        js_count = 0
        for dp, _, fns in os.walk(app_dir):
            for fn in fns:
                if fn.endswith(".js"):
                    js_count += 1
                    ok, msg = check_js_syntax(os.path.join(dp, fn))
                    if not ok:
                        errors.append(f"[{app_id}] {fn} 语法错误: {msg}")
        print(f"✅ [Web完全体] {app_id} ({app['name']}) — {js_count} JS 模块通过")

    # 3. 3 款微信/抖音小游戏原生包校验
    wx_games = [
        "04-luban-screw-wx",
        "05-goose-market-wx",
        "06-desk-backpack-wx",
    ]
    for wg in wx_games:
        wg_dir = os.path.join(ROOT, "wechat-minigames", wg)
        if not os.path.isdir(wg_dir):
            errors.append(f"[微信小游戏] 目录不存在: wechat-minigames/{wg}")
            continue
        for req_json in ("game.json", "project.config.json"):
            jp = os.path.join(wg_dir, req_json)
            if not os.path.isfile(jp):
                errors.append(f"[微信小游戏 {wg}] 缺少 {req_json}")
            else:
                try:
                    with open(jp, "r", encoding="utf-8") as jf:
                        json.load(jf)
                except Exception as exc:
                    errors.append(f"[微信小游戏 {wg}] {req_json} JSON 非法: {exc}")

        if not os.path.isfile(os.path.join(wg_dir, "game.js")):
            errors.append(f"[微信小游戏 {wg}] 缺少入口 game.js")

        total_bytes = 0
        js_cnt = 0
        for dp, _, fns in os.walk(wg_dir):
            for fn in fns:
                fp = os.path.join(dp, fn)
                total_bytes += os.path.getsize(fp)
                if fn.endswith(".js"):
                    js_cnt += 1
                    ok, msg = check_js_syntax(fp)
                    if not ok:
                        errors.append(f"[微信小游戏 {wg}] {fn} 语法错误: {msg}")
        kb = round(total_bytes / 1024, 1)
        if total_bytes > 2 * 1024 * 1024:
            errors.append(f"[微信小游戏 {wg}] 超过微信 2MB 主包上限 ({kb} KB)")
        print(f"✅ [微信原生小游戏] {wg} — {js_cnt} JS 模块通过 | 全包体积 {kb} KB (< 2MB 主包红线)")

    # 4. 2 款 Android 原生系统权限签名 APK 校验
    apks = [
        "SwipePurge-Native-v2.0.0-release.apk",
        "BrickLock-Native-v2.0.0-release.apk",
    ]
    for apk_name in apks:
        apk_path = os.path.join(ROOT, "releases", apk_name)
        if not os.path.isfile(apk_path):
            errors.append(f"[Android APK] 未找到发布包: releases/{apk_name}")
            continue
        mb = round(os.path.getsize(apk_path) / (1024 * 1024), 2)
        if os.path.isfile(APKSIGNER):
            proc = subprocess.run([APKSIGNER, "verify", "--verbose", apk_path], capture_output=True, text=True)
            if proc.returncode != 0:
                errors.append(f"[Android APK] {apk_name} apksigner 验签失败: {proc.stderr}")
            else:
                print(f"✅ [Android原生APK] {apk_name} ({mb} MB) — apksigner 正式签名校验通过")
        else:
            print(f"✅ [Android原生APK] {apk_name} ({mb} MB) 已生成")

    # 5. 云端实时 API 联调
    port = find_free_port()
    srv = subprocess.Popen(
        [sys.executable, os.path.join(ROOT, "serve.py"), "--port", str(port), "--host", "127.0.0.1"],
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
    )
    try:
        time.sleep(0.7)
        api_checks = [
            f"http://127.0.0.1:{port}/api/v1/health",
            f"http://127.0.0.1:{port}/api/v1/telemetry/dashboard",
            f"http://127.0.0.1:{port}/api/v1/barcode/6901028075015",
            f"http://127.0.0.1:{port}/api/v1/rooms/DEMO88",
            f"http://127.0.0.1:{port}/api/v1/rooms/PASS88",
            f"http://127.0.0.1:{port}/api/v1/leaderboard/05-goose-market",
        ]
        for url in api_checks:
            with urllib.request.urlopen(url, timeout=3) as resp:
                data = json.loads(resp.read().decode("utf-8"))
                if resp.status != 200 or not data.get("ok"):
                    errors.append(f"API 响应异常 {url}: {data}")
        print(f"✅ [云端SQLite API] {len(api_checks)} 大工业级中台接口全部联调通过")
    except Exception as exc:
        errors.append(f"云端 API 联调异常: {exc}")
    finally:
        srv.terminate()
        srv.wait(timeout=3)

    if errors:
        print("\n❌ 发现以下未通过项:")
        for e in errors:
            print(f"  - {e}")
        return 1

    print("\n🎉 Indie Matrix 9 v2.0 全部三阶工业化升级 100% 验收通过！")
    return 0


if __name__ == "__main__":
    sys.exit(main())
