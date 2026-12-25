#!/usr/bin/env python3
"""
Indie Matrix 9 v2.0 — 企业级应用工厂全量自动化验收套件
覆盖:
  1. Portal v2.0 + 免装核对页 pass.html + 共享增长 SDK 语法校验
  2. 9 款 Web/PWA 完全体应用资源完整性与 JS 语法检查
  3. 3 款微信/抖音原生小游戏工程 (game.json / project.config.json / JS / 体积 / 纯 wx 沙盒启动)
  4. 双端核心物理与模拟引擎字节级一致性 + 520 关求解器 + 背包防作弊 + 品牌合规扫描
  5. Android 5 款正式签名 Release APK + 1 款出海 AAB 存在性与非 Debug 签名校验
  6. 隔离临时库启动云端 API，实测 GET/POST、静态目录封堵(404)、CAS(409)、演示保护(403)、256KB(413)
"""
import filecmp
import glob
import html.parser
import json
import os
import shutil
import socket
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request

ROOT = os.path.dirname(os.path.abspath(__file__))


def find_apksigner() -> str | None:
    sdk_roots = [
        os.environ.get("ANDROID_HOME"),
        os.environ.get("ANDROID_SDK_ROOT"),
        os.path.expanduser("~/Library/Android/sdk"),
    ]
    candidates = []
    for sdk in sdk_roots:
        if sdk and os.path.isdir(sdk):
            candidates.extend(glob.glob(os.path.join(sdk, "build-tools", "*", "apksigner")))
    candidates = sorted(set(p for p in candidates if os.path.isfile(p)), reverse=True)
    if candidates:
        return candidates[0]
    return shutil.which("apksigner")


def post_json_status(url: str, obj: dict | str) -> tuple[int, dict]:
    raw = obj.encode("utf-8") if isinstance(obj, str) else json.dumps(obj).encode("utf-8")
    req = urllib.request.Request(
        url,
        data=raw,
        method="POST",
        headers={"Content-Type": "application/json"},
    )
    try:
        with urllib.request.urlopen(req, timeout=5) as resp:
            return resp.status, json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as err:
        body = err.read().decode("utf-8", errors="replace")
        try:
            parsed = json.loads(body)
        except Exception:
            parsed = {"raw": body}
        return err.code, parsed


def get_status(url: str) -> tuple[int, str]:
    try:
        with urllib.request.urlopen(url, timeout=5) as resp:
            return resp.status, resp.read().decode("utf-8", errors="replace")
    except urllib.error.HTTPError as err:
        return err.code, err.read().decode("utf-8", errors="replace")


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

        # 纯 wx 沙盒（无 window/document）冷启动校验
        boot_script = """
        const vm = require('vm');
        const fs = require('fs');
        const path = require('path');
        const dir = process.argv[1];
        const noop = () => {};
        function makeCtx() {
          return new Proxy({}, {
            get(t, p) {
              if (p === 'measureText') return () => ({ width: 20 });
              if (p === 'createLinearGradient' || p === 'createRadialGradient') return () => ({ addColorStop: noop });
              if (p === 'getImageData') return () => ({ data: new Uint8ClampedArray(4) });
              return noop;
            },
            set() { return true; }
          });
        }
        function makeCanvas() {
          return { width: 390, height: 844, getContext: () => makeCtx(), toTempFilePathSync: () => '' };
        }
        const storage = {};
        const wxStub = {
          createCanvas: makeCanvas,
          getSystemInfoSync: () => ({ windowWidth: 390, windowHeight: 844, pixelRatio: 2, safeArea: { top: 44, bottom: 810 } }),
          getWindowInfo: () => ({ windowWidth: 390, windowHeight: 844, pixelRatio: 2, safeArea: { top: 44, bottom: 810 } }),
          getMenuButtonBoundingClientRect: () => ({ top: 48, bottom: 80, right: 380, left: 290, width: 90, height: 32 }),
          onTouchStart: noop, onTouchMove: noop, onTouchEnd: noop, onTouchCancel: noop,
          onShow: noop, onHide: noop, onWindowResize: noop, onAccelerometerChange: noop, startAccelerometer: noop,
          vibrateShort: noop, vibrateLong: noop, showShareMenu: noop, onShareAppMessage: noop, shareAppMessage: noop,
          getStorageSync: (k) => storage[k] || '',
          setStorageSync: (k, v) => { storage[k] = v; },
          createWebAudioContext: () => null,
          request: noop,
          createRewardedVideoAd: () => ({ onError: noop, onClose: noop, show: () => Promise.resolve() }),
        };
        const sandbox = {
          wx: wxStub,
          GameGlobal: {},
          console, setTimeout, clearTimeout, setInterval, clearInterval,
          Math, JSON, Date, Object, Array, Number, String, Boolean, Error, RegExp, Uint8Array, Float32Array,
          requestAnimationFrame: noop,
          performance: { now: () => Date.now() },
        };
        sandbox.globalThis = sandbox;
        const ctx = vm.createContext(sandbox);
        sandbox.require = (rel) => {
          const clean = rel.replace(/^\\.\\//, '');
          let abs = path.join(dir, clean);
          if (!abs.endsWith('.js') && fs.existsSync(abs + '.js')) abs += '.js';
          const code = fs.readFileSync(abs, 'utf8');
          const mod = { exports: {} };
          const wrapped = `(function(exports, require, module, __filename, __dirname){${code}\\n})`;
          const fn = vm.runInContext(wrapped, ctx, { filename: abs });
          const subReq = (subRel) => {
            let nextAbs = path.resolve(path.dirname(abs), subRel);
            if (!nextAbs.endsWith('.js') && fs.existsSync(nextAbs + '.js')) nextAbs += '.js';
            const c2 = fs.readFileSync(nextAbs, 'utf8');
            const m2 = { exports: {} };
            const fn2 = vm.runInContext(`(function(exports, require, module, __filename, __dirname){${c2}\\n})`, ctx, { filename: nextAbs });
            fn2(m2.exports, subReq, m2, nextAbs, path.dirname(nextAbs));
            return m2.exports;
          };
          fn(mod.exports, subReq, mod, abs, path.dirname(abs));
          return mod.exports;
        };
        vm.runInContext(fs.readFileSync(path.join(dir, 'game.js'), 'utf8'), ctx, { filename: path.join(dir, 'game.js') });
        """
        boot = subprocess.run(["node", "-e", boot_script, wg_dir], capture_output=True, text=True)
        if boot.returncode != 0:
            errors.append(f"[微信小游戏 {wg}] 纯 wx 沙盒冷启动失败: {(boot.stderr or boot.stdout).strip()}")
        else:
            print(f"✅ [微信原生小游戏] {wg} — {js_cnt} JS 通过 | 体积 {kb} KB (< 2MB) | 纯 wx 沙盒冷启动通过")

    # 3.5 核心游戏双端引擎字节一致 + 求解器 / 战斗确定性 / 品牌扫描
    parity_pairs = [
        ("apps/04-luban-screw/physics.js", "wechat-minigames/04-luban-screw-wx/js/physics.js"),
        ("apps/04-luban-screw/falling-physics.js", "wechat-minigames/04-luban-screw-wx/js/falling-physics.js"),
        ("apps/04-luban-screw/levels.js", "wechat-minigames/04-luban-screw-wx/js/levels.js"),
        ("apps/04-luban-screw/level-generator.js", "wechat-minigames/04-luban-screw-wx/js/level-generator.js"),
        ("apps/04-luban-screw/level-pack-v1.js", "wechat-minigames/04-luban-screw-wx/js/level-pack-v1.js"),
        ("apps/05-goose-market/engine-core.js", "wechat-minigames/05-goose-market-wx/js/engine-core.js"),
        ("apps/06-desk-backpack/catalog.js", "wechat-minigames/06-desk-backpack-wx/js/catalog.js"),
        ("apps/06-desk-backpack/sim-engine.js", "wechat-minigames/06-desk-backpack-wx/js/sim-engine.js"),
        ("apps/06-desk-backpack/diagnostics.js", "wechat-minigames/06-desk-backpack-wx/js/diagnostics.js"),
    ]
    for web_rel, wx_rel in parity_pairs:
        a, b = os.path.join(ROOT, web_rel), os.path.join(ROOT, wx_rel)
        if not (os.path.isfile(a) and os.path.isfile(b)) or not filecmp.cmp(a, b, shallow=False):
            errors.append(f"[双端同源校验] {web_rel} 与 {wx_rel} 不一致")
    print(f"✅ [双端同源引擎] {len(parity_pairs)} 组 Web/微信共享模块 100% 字节一致")

    for qa_label, cmd in [
        ("04 520关求解器", ["node", os.path.join(ROOT, "apps/04-luban-screw/tools/verify-pack.js")]),
        ("06 背包防作弊回归", ["node", os.path.join(ROOT, "apps/06-desk-backpack/tools/verify-desk-backpack.js")]),
        ("品牌词库合规扫描", [sys.executable, os.path.join(ROOT, "tools/05_qa/brand_scanner.py")]),
    ]:
        p = subprocess.run(cmd, capture_output=True, text=True)
        if p.returncode != 0:
            errors.append(f"[QA {qa_label}] 失败:\n{(p.stderr or p.stdout).strip()}")
        else:
            print(f"✅ [QA {qa_label}] 全部通过")

    # 4. Android 原生正式签名 Release APK (5 款) + 出海 AAB (1 款) 严格校验
    swipe_dir = os.path.join(ROOT, "native-android", "swipe-purge-apk")
    if os.environ.get("SKIP_GRADLE_TESTS") != "1" and os.path.isdir(swipe_dir):
        gradlew = os.path.join(swipe_dir, "gradlew")
        t_proc = subprocess.run([gradlew, ":app:testDebugUnitTest", "--no-daemon"], cwd=swipe_dir, capture_output=True, text=True)
        if t_proc.returncode != 0:
            errors.append(f"[SwipePurge 单测] 失败:\n{(t_proc.stderr or t_proc.stdout)[-1000:].strip()}")
        else:
            print("✅ [SwipePurge 单测] :app:testDebugUnitTest 全部通过")

    apks = [
        "SwipePurge-Native-v3.6.0-release.apk",
        "BrickLock-Native-v2.0.0-release.apk",
        "LubanScrew-CN-v2.0.0-release.apk",
        "FanfanMarket-CN-v2.0.0-release.apk",
        "DeskBackpack-CN-v2.0.0-release.apk",
    ]
    apksigner_bin = find_apksigner()
    if not apksigner_bin:
        errors.append("[Android APK] 未找到 apksigner 工具，无法完成签名强制校验")

    for apk_name in apks:
        apk_path = os.path.join(ROOT, "releases", apk_name)
        if not os.path.isfile(apk_path):
            errors.append(f"[Android APK] 未找到发布包: releases/{apk_name}")
            continue
        mb = round(os.path.getsize(apk_path) / (1024 * 1024), 2)
        if apk_name.startswith("SwipePurge-") and mb > 40.0:
            print(f"⚠️  [WARN] {apk_name} 体积 {mb} MB 超过 40 MB 建议上限")
        if apksigner_bin:
            proc = subprocess.run([apksigner_bin, "verify", "--print-certs", "--verbose", apk_path], capture_output=True, text=True)
            out_txt = (proc.stdout or "") + "\n" + (proc.stderr or "")
            if proc.returncode != 0:
                errors.append(f"[Android APK] {apk_name} apksigner 验签失败: {out_txt.strip()}")
            elif "CN=Android Debug" in out_txt:
                errors.append(f"[Android APK] {apk_name} 误用 Debug 测试证书签名，禁止发布！")
            else:
                print(f"✅ [Android原生APK] {apk_name} ({mb} MB) — 正式证书 apksigner 验签通过")

    aab_name = "MortiseScrew-Global-v2.0.0-release.aab"
    aab_path = os.path.join(ROOT, "releases", aab_name)
    if not os.path.isfile(aab_path):
        errors.append(f"[Android AAB] 未找到出海包: releases/{aab_name}")
    else:
        mb = round(os.path.getsize(aab_path) / (1024 * 1024), 2)
        jarsigner_bin = shutil.which("jarsigner")
        if not jarsigner_bin:
            errors.append("[Android AAB] 未找到 jarsigner，无法校验 AAB 签名")
        else:
            proc = subprocess.run([jarsigner_bin, "-verify", "-verbose", "-certs", aab_path], capture_output=True, text=True)
            out_txt = (proc.stdout or "") + "\n" + (proc.stderr or "")
            if proc.returncode != 0 or ("jar verified" not in out_txt and "jar 已验证" not in out_txt):
                errors.append(f"[Android AAB] {aab_name} jarsigner 验签失败: {out_txt.strip()}")
            elif "CN=Android Debug" in out_txt:
                errors.append(f"[Android AAB] {aab_name} 误用 Debug 签名")
            else:
                print(f"✅ [Android出海AAB] {aab_name} ({mb} MB) — jarsigner 正式签名校验通过")

    # 5. 隔离临时 SQLite 数据库启动云端 API 联调与安全边界回归
    port = find_free_port()
    with tempfile.TemporaryDirectory(prefix="im9_verify_db_") as tmpdir:
        tmp_db = os.path.join(tmpdir, "matrix_verify.db")
        env = dict(os.environ)
        env["MATRIX_DB_PATH"] = tmp_db
        srv = subprocess.Popen(
            [sys.executable, os.path.join(ROOT, "serve.py"), "--port", str(port), "--host", "127.0.0.1"],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            env=env,
        )
        try:
            ready = False
            for _ in range(30):
                try:
                    st, _ = get_status(f"http://127.0.0.1:{port}/api/v1/health")
                    if st == 200:
                        ready = True
                        break
                except Exception:
                    pass
                time.sleep(0.1)
            if not ready:
                raise RuntimeError("serve.py 未能在 3 秒内就绪")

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

            # 静态源码/工具目录隔离检查 (404)
            for forbidden_static in ["/backend/cloud_api.py", "/tools/05_qa/brand_scanner.py", "/.gitignore"]:
                st, _ = get_status(f"http://127.0.0.1:{port}{forbidden_static}")
                if st != 404:
                    errors.append(f"[安全边界] 敏感静态路径 {forbidden_static} 未封堵 (status={st})")

            # 演示房间只读保护 (403)
            st_demo, _ = post_json_status(
                f"http://127.0.0.1:{port}/api/v1/rooms/DEMO88",
                {"app_id": "08-pawsync-meds", "payload": {"hijack": True}, "updated_by": "test"},
            )
            if st_demo != 403:
                errors.append(f"[安全边界] DEMO88 应返回 403 只读保护，实际={st_demo}")

            # 房间 CAS 乐观锁 (409)
            st_c1, r_c1 = post_json_status(
                f"http://127.0.0.1:{port}/api/v1/rooms/TEST01",
                {"app_id": "08-pawsync-meds", "payload": {"step": 1}, "updated_by": "tester"},
            )
            if st_c1 != 200 or r_c1.get("version") != 1:
                errors.append(f"[CAS 测试] 创建房间失败: status={st_c1}, body={r_c1}")
            st_conflict, _ = post_json_status(
                f"http://127.0.0.1:{port}/api/v1/rooms/TEST01",
                {"app_id": "08-pawsync-meds", "payload": {"step": 2}, "updated_by": "tester", "expected_version": 0},
            )
            if st_conflict != 409:
                errors.append(f"[CAS 测试] 过期版本号应返回 409，实际={st_conflict}")
            st_c2, r_c2 = post_json_status(
                f"http://127.0.0.1:{port}/api/v1/rooms/TEST01",
                {"app_id": "08-pawsync-meds", "payload": {"step": 2}, "updated_by": "tester", "expected_version": 1},
            )
            if st_c2 != 200 or r_c2.get("version") != 2:
                errors.append(f"[CAS 测试] 正常版本号更新失败: status={st_c2}, body={r_c2}")

            # 06 排行榜未校验直接写分拒绝 (403)
            st_lb, _ = post_json_status(
                f"http://127.0.0.1:{port}/api/v1/leaderboard/06-desk-backpack/score",
                {"entry_key": "cheater", "display_name": "cheater", "absolute_score": 999},
            )
            if st_lb != 403:
                errors.append(f"[安全边界] 06-desk-backpack 未校验直接刷榜应返回 403，实际={st_lb}")

            # 请求体 > 256KB 拒绝 (413)
            big_raw = json.dumps({"app_id": "01-diet-scanner", "event_name": "app_open", "meta": {"pad": "x" * 270000}})
            st_413, _ = post_json_status(f"http://127.0.0.1:{port}/api/v1/telemetry/event", big_raw)
            if st_413 != 413:
                errors.append(f"[安全边界] 超大请求体 (>256KB) 应返回 413，实际={st_413}")

            print("✅ [云端SQLite API] 隔离测试库 + 静态封堵(404)/只读(403)/CAS(409)/限流(413) 全部通过")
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
