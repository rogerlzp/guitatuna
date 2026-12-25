#!/usr/bin/env python3
"""
Indie Matrix 9 v2.0 — 应用工厂统一演播与实时云端 API 服务器
同时托管:
  - 静态总控台与 9 款 Web/PWA 应用 (/portal/*, /apps/*, /sdk/*, /releases/*)
  - 工业化云端 API (/api/v1/telemetry/*, /api/v1/barcode/*, /api/v1/rooms/*, /api/v1/leaderboard/*)
"""
import argparse
import http.server
import json
import os
import socket
import socketserver
import sys
import urllib.parse

ROOT_DIR = os.path.dirname(os.path.abspath(__file__))
if ROOT_DIR not in sys.path:
    sys.path.insert(0, ROOT_DIR)

from backend import cloud_api


def get_lan_ip() -> str:
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
            s.connect(("8.8.8.8", 80))
            return s.getsockname()[0]
    except Exception:
        return "127.0.0.1"


def is_port_in_use(port: int) -> bool:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
        s.settimeout(0.2)
        return s.connect_ex(("127.0.0.1", port)) == 0


def pick_available_port(preferred: int) -> int:
    for p in range(preferred, preferred + 50):
        if not is_port_in_use(p):
            return p
    raise RuntimeError(f"无法在 {preferred}~{preferred+49} 范围内找到空闲端口")


class MatrixRequestHandler(http.server.SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=ROOT_DIR, **kwargs)

    def _send_json(self, payload: dict, status: int = 200) -> None:
        raw = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

    MAX_JSON_BODY_BYTES = 262_144

    class PayloadTooLargeError(Exception):
        pass

    def _is_allowed_static_path(self, rel_path: str) -> bool:
        clean = urllib.parse.unquote(rel_path.split("?", 1)[0]).lstrip("/")
        if not clean:
            return True
        if clean.startswith(("backend/", "tools/", "native-android/", "wechat-minigames/", "docs/", ".")):
            return False
        parts = [p for p in clean.split("/") if p]
        if any(p.startswith(".") or p in ("..", "__pycache__") for p in parts):
            return False
        full_path = os.path.abspath(os.path.join(ROOT_DIR, clean))
        real_root = os.path.realpath(ROOT_DIR)
        real_target = os.path.realpath(full_path)
        if not (real_target == real_root or real_target.startswith(real_root + os.sep)):
            return False
        if os.path.islink(full_path):
            return False
        return True

    def do_HEAD(self) -> None:
        if not self._is_allowed_static_path(self.path):
            self.send_error(404, "Not Found")
            return
        super().do_HEAD()

    def _read_json_body(self) -> dict:
        length = int(self.headers.get("Content-Length") or 0)
        if length <= 0:
            return {}
        if length > self.MAX_JSON_BODY_BYTES:
            raise self.PayloadTooLargeError("Payload exceeds 256KB limit")
        raw = self.rfile.read(length).decode("utf-8")
        return json.loads(raw) if raw else {}

    def do_OPTIONS(self):
        self.send_response(204)
        self.send_header("Access-Control-Allow-Methods", "GET, POST, PUT, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type")
        self.end_headers()

    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path
        qs = urllib.parse.parse_qs(parsed.query)

        if path in ("/", ""):
            self.send_response(302)
            self.send_header("Location", "/portal/index.html")
            self.end_headers()
            return

        if path == "/api/v1/health":
            return self._send_json({"ok": True, "version": "2.0.0", "mode": "app-factory-cloud"})

        if path == "/api/v1/telemetry/dashboard":
            return self._send_json(cloud_api.get_bi_dashboard())

        if path.startswith("/api/v1/barcode/"):
            code = urllib.parse.unquote(path[len("/api/v1/barcode/") :])
            return self._send_json(cloud_api.lookup_barcode(code))

        if path == "/api/v1/barcode":
            q = (qs.get("q") or ["list"])[0]
            return self._send_json(cloud_api.lookup_barcode(q))

        if path.startswith("/api/v1/rooms/"):
            room_code = urllib.parse.unquote(path[len("/api/v1/rooms/") :])
            return self._send_json(cloud_api.get_sync_room(room_code))

        if path.startswith("/api/v1/leaderboard/"):
            game_id = urllib.parse.unquote(path[len("/api/v1/leaderboard/") :])
            return self._send_json(cloud_api.get_leaderboard(game_id))

        if not self._is_allowed_static_path(self.path):
            self.send_error(404, "Not Found")
            return
        super().do_GET()

    def do_POST(self):
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path
        try:
            body = self._read_json_body()
        except self.PayloadTooLargeError as exc:
            return self._send_json({"ok": False, "error": str(exc)}, status=413)
        except Exception as exc:
            return self._send_json({"ok": False, "error": f"Invalid JSON: {exc}"}, status=400)

        if path == "/api/v1/telemetry/event":
            res = cloud_api.record_telemetry(
                app_id=str(body.get("app_id") or "unknown"),
                event_name=str(body.get("event_name") or "app_open"),
                variant=str(body.get("variant") or "A"),
                meta=body.get("meta") if isinstance(body.get("meta"), dict) else {},
            )
            return self._send_json(res)

        if path == "/api/v1/barcode/crowdsource":
            res = cloud_api.crowdsource_barcode(body)
            return self._send_json(res, status=200 if res.get("ok") else 400)

        if path.startswith("/api/v1/rooms/"):
            room_code = urllib.parse.unquote(path[len("/api/v1/rooms/") :])
            expected_ver = body.get("expected_version")
            if expected_ver is not None:
                try:
                    expected_ver = int(expected_ver)
                except (TypeError, ValueError):
                    return self._send_json({"ok": False, "error": "Invalid expected_version"}, status=400)
            res = cloud_api.save_sync_room(
                room_code=room_code,
                app_id=str(body.get("app_id") or ""),
                payload=body.get("payload") or {},
                updated_by=str(body.get("updated_by") or ""),
                expected_version=expected_ver,
                write_token=str(body.get("write_token") or ""),
            )
            status = 200 if res.get("ok") else int(res.get("status") or 400)
            return self._send_json(res, status=status)

        if path == "/api/v1/leaderboard/06-desk-backpack/verify":
            try:
                wave_val = int(body.get("wave") or 1)
            except (TypeError, ValueError):
                return self._send_json({"ok": False, "error": "Invalid wave"}, status=400)
            res = cloud_api.verify_desk_backpack_replay(
                entry_key=str(body.get("entry_key") or "player"),
                display_name=str(body.get("display_name") or "神秘打工人"),
                wave=wave_val,
                snapshot=body.get("snapshot"),
                event_hash=str(body.get("event_hash") or ""),
                extra=body.get("extra") if isinstance(body.get("extra"), dict) else {},
            )
            return self._send_json(res, status=200 if res.get("ok") else 400)

        if path.startswith("/api/v1/leaderboard/") and path.endswith("/score"):
            game_id = urllib.parse.unquote(path[len("/api/v1/leaderboard/") : -len("/score")])
            try:
                delta_val = int(body.get("delta") or 0)
                abs_val = int(body["absolute_score"]) if "absolute_score" in body and body["absolute_score"] is not None else None
            except (TypeError, ValueError):
                return self._send_json({"ok": False, "error": "Invalid score integer"}, status=400)
            res = cloud_api.submit_leaderboard_score(
                game_id=game_id,
                entry_key=str(body.get("entry_key") or "player"),
                display_name=str(body.get("display_name") or "神秘玩家"),
                delta=delta_val,
                absolute_score=abs_val,
                extra=body.get("extra") if isinstance(body.get("extra"), dict) else {},
            )
            status = 200 if res.get("ok") else int(res.get("status") or 400)
            return self._send_json(res, status=status)

        return self._send_json({"ok": False, "error": f"Unknown API endpoint: {path}"}, status=404)

    def end_headers(self):
        self.send_header("Cache-Control", "no-store, must-revalidate")
        self.send_header("Access-Control-Allow-Origin", "*")
        super().end_headers()


class ReusableTCPServer(socketserver.ThreadingMixIn, socketserver.TCPServer):
    allow_reuse_address = True
    daemon_threads = True


def main():
    cloud_api.init_db()
    parser = argparse.ArgumentParser(description="Serve Indie Matrix 9 v2.0 Portal, Apps & Cloud API")
    parser.add_argument("--port", type=int, default=9090, help="Port to listen on (default: 9090)")
    parser.add_argument("--host", type=str, default="127.0.0.1", help="Host address (default: 127.0.0.1)")
    args = parser.parse_args()

    port = pick_available_port(args.port)
    if port != args.port:
        print(f"⚠️ 端口 {args.port} 已被本机其他服务占用，自动切换至空闲端口 {port}")

    lan_ip = get_lan_ip()
    with ReusableTCPServer((args.host, port), MatrixRequestHandler) as httpd:
        print("=" * 72, flush=True)
        print("🚀 Indie Matrix 9 v2.0 · 应用工厂总控台 + 云端实时 API 已启动！", flush=True)
        print(f"💻 电脑浏览器总控台: http://127.0.0.1:{port}/portal/", flush=True)
        print(f"📱 手机局域网直连  : http://{lan_ip}:{port}/portal/", flush=True)
        print(f"☁️ 云端漏斗 BI 接口: http://127.0.0.1:{port}/api/v1/telemetry/dashboard", flush=True)
        print("=" * 72, flush=True)
        try:
            httpd.serve_forever()
        except KeyboardInterrupt:
            print("\n已停止服务。")


if __name__ == "__main__":
    main()
