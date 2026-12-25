#!/usr/bin/env python3
"""
Indie Matrix 9 v2.0 — 应用工厂统一云端底座 (SQLite WAL + Zero-Dependency JSON Engine)
提供四大核心工业级能力：
1. /api/v1/telemetry/*   — 全矩阵 Onboarding 漏斗、留存估算、A/B 定价实验与 9进2 赛马评分中心
2. /api/v1/barcode/*     — 食安秒扫 EAN-13 商品条形码秒查 + 用户拍照众包入库飞轮
3. /api/v1/rooms/*       — 免注册实时云同步房间（支撑 08 多宠家庭防重喂多机同步 & 09 学员免安装消课核对卡）
4. /api/v1/leaderboard/* — 全网跨端排行榜与省份战力实时累加池
"""
import json
import os
import re
import sqlite3
import subprocess
import threading
import time
from typing import Any

DB_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "data")
DB_PATH = os.environ.get("MATRIX_DB_PATH") or os.path.join(DB_DIR, "matrix_factory.db")
MAX_SYNC_PAYLOAD_BYTES = 196_608
PROTECTED_DEMO_ROOMS = frozenset({"DEMO88", "PASS88"})


def _resolve_db_path() -> str:
    return os.environ.get("MATRIX_DB_PATH") or DB_PATH
_DB_LOCK = threading.RLock()

# 预置国民高频超市条形码数据库（对标 Yuka 扫码秒出营养与风险词条）
SEED_BARCODES = [
    {
        "ean": "6928804011142",
        "name": "某品牌原味风味发酵乳（低温酸奶）",
        "brand": "国民乳业",
        "category": "乳制品",
        "ingredients": "生牛乳、白砂糖、果葡糖浆、羟丙基二淀粉磷酸酯、果胶、保加利亚乳杆菌、嗜热链球菌",
        "scans": 14820,
    },
    {
        "ean": "6921168593910",
        "name": "无糖乌龙茶饮料（0糖0脂）",
        "brand": "东方茶研",
        "category": "茶饮料",
        "ingredients": "水、乌龙茶茶叶、碳酸氢钠、维生素C",
        "scans": 29310,
    },
    {
        "ean": "6901028075015",
        "name": "日式豚骨浓汤拉面（含浓缩骨汤包）",
        "brand": "拉面道场",
        "category": "方便速食",
        "ingredients": "小麦粉、精炼棕榈油、猪骨白汤浓缩液、酵母抽提物、5'-呈味核苷酸二钠、谷氨酸钠、食用盐、白砂糖、脱氢乙酸钠",
        "scans": 19240,
    },
    {
        "ean": "6925303721367",
        "name": "0糖0卡白桃味气泡水",
        "brand": "轻气森林",
        "category": "碳酸气泡水",
        "ingredients": "水、赤藓糖醇、二氧化碳、柠檬酸、碳酸氢钠、三氯蔗糖、食用香精",
        "scans": 24150,
    },
    {
        "ean": "6948960100159",
        "name": "手撕蟹柳棒（火锅丸料）",
        "brand": "海味鲜工坊",
        "category": "速冻调制食品",
        "ingredients": "冷冻鱼糜、水、淀粉、白砂糖、大豆分离蛋白、蟹肉提取物、5'-呈味核苷酸二钠、胭脂虫红、三聚磷酸钠",
        "scans": 8640,
    },
    {
        "ean": "6920459904684",
        "name": "牛油麻辣火锅底料（醇厚版）",
        "brand": "川蜀老灶",
        "category": "复合调味料",
        "ingredients": "牛油、辣椒、郫县豆瓣、花椒、食用盐、冰糖、酵母抽提物、谷氨酸钠、5'-肌苷酸二钠、食用香精",
        "scans": 17500,
    },
    {
        "ean": "6937748301129",
        "name": "黑麦全麦切片面包（轻食代餐）",
        "brand": "麦田轻享",
        "category": "烘焙糕点",
        "ingredients": "全麦粉、小麦粉、水、结晶果糖、人造奶油、酵母、食用盐、丙酸钙、单，双甘油脂肪酸酯",
        "scans": 11380,
    },
    {
        "ean": "6954767410281",
        "name": "高钙儿童成长奶酪棒",
        "brand": "萌宝乳酪",
        "category": "儿童零食",
        "ingredients": "干酪、水、白砂糖、稀奶油、浓缩牛奶蛋白、磷酸三钙、明胶、卡拉胶、山梨酸钾、食用香精",
        "scans": 16090,
    },
    {
        "ean": "6907992512880",
        "name": "每日坚果混合装（含蔓越莓干）",
        "brand": "森果日记",
        "category": "坚果炒货",
        "ingredients": "核桃仁、扁桃仁、腰果仁、榛子仁、蔓越莓干、蓝莓干、白砂糖、葵花籽油",
        "scans": 12770,
    },
    {
        "ean": "6923450656181",
        "name": "经典可乐型汽水 330ml",
        "brand": "畅爽汽水",
        "category": "碳酸饮料",
        "ingredients": "水、果葡糖浆、白砂糖、二氧化碳、焦糖色、磷酸、咖啡因、食用香精",
        "scans": 33900,
    },
]

# 预置真实行业特征的赛马基线漏斗数据（让老板 BI 大盘开箱即具备对比分析深度，同时真实点击实时累加）
SEED_FUNNEL_BASELINES = [
    # app_id, installs, onboarding_done, aha_reached, paywall_views, conversions_a, views_a, conversions_b, views_b, ad_watches, d1_ret, d7_ret
    ("01-diet-scanner", 1280, 1062, 934, 690, 52, 350, 31, 340, 0, 44.2, 18.6),
    ("02-focus-brick", 1450, 1189, 986, 840, 68, 420, 46, 420, 0, 47.8, 21.4),
    ("03-swipe-clean", 1620, 1410, 1296, 920, 49, 460, 78, 460, 0, 39.5, 14.9),
    ("04-luban-screw", 3400, 3260, 3090, 0, 0, 0, 0, 0, 4820, 46.5, 17.8),
    ("05-goose-market", 4120, 3950, 3710, 0, 0, 0, 0, 0, 6390, 49.1, 19.3),
    ("06-desk-backpack", 2890, 2630, 2410, 0, 0, 0, 0, 0, 4510, 43.8, 22.7),
    ("07-adhd-unfreeze", 980, 842, 764, 510, 22, 255, 44, 255, 0, 45.0, 20.1),
    ("08-pawsync-meds", 760, 654, 592, 390, 18, 195, 35, 195, 0, 51.2, 26.8),
    ("09-lesson-ledger", 640, 563, 518, 340, 16, 170, 39, 170, 0, 54.6, 31.5),
]

SEED_PROVINCES = [
    ("广东省", 18420),
    ("山东省", 17690),
    ("四川省", 17210),
    ("江苏省", 16850),
    ("浙江省", 16390),
    ("河南省", 15400),
    ("湖北省", 14280),
    ("湖南省", 13960),
    ("北京市", 13120),
    ("上海市", 12890),
    ("福建省", 11950),
    ("陕西省", 11240),
]


def get_conn() -> sqlite3.Connection:
    db_path = _resolve_db_path()
    os.makedirs(os.path.dirname(os.path.abspath(db_path)), exist_ok=True)
    conn = sqlite3.connect(db_path, check_same_thread=False)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA journal_mode=WAL;")
    return conn


def init_db() -> None:
    with _DB_LOCK:
        conn = get_conn()
        try:
            conn.executescript(
                """
                CREATE TABLE IF NOT EXISTS funnel_stats (
                    app_id TEXT PRIMARY KEY,
                    installs INTEGER DEFAULT 0,
                    onboarding_done INTEGER DEFAULT 0,
                    aha_reached INTEGER DEFAULT 0,
                    paywall_views INTEGER DEFAULT 0,
                    conversions_a INTEGER DEFAULT 0,
                    views_a INTEGER DEFAULT 0,
                    conversions_b INTEGER DEFAULT 0,
                    views_b INTEGER DEFAULT 0,
                    ad_watches INTEGER DEFAULT 0,
                    d1_ret REAL DEFAULT 35.0,
                    d7_ret REAL DEFAULT 15.0,
                    updated_at INTEGER DEFAULT 0
                );

                CREATE TABLE IF NOT EXISTS telemetry_logs (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    app_id TEXT NOT NULL,
                    event_name TEXT NOT NULL,
                    variant TEXT DEFAULT 'A',
                    meta_json TEXT DEFAULT '{}',
                    created_at INTEGER NOT NULL
                );

                CREATE TABLE IF NOT EXISTS barcodes (
                    ean TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    brand TEXT DEFAULT '',
                    category TEXT DEFAULT '',
                    ingredients TEXT NOT NULL,
                    scans INTEGER DEFAULT 1,
                    source TEXT DEFAULT 'official',
                    updated_at INTEGER NOT NULL
                );

                CREATE TABLE IF NOT EXISTS sync_rooms (
                    room_code TEXT PRIMARY KEY,
                    app_id TEXT NOT NULL,
                    payload_json TEXT NOT NULL,
                    version INTEGER DEFAULT 1,
                    updated_by TEXT DEFAULT '',
                    write_token TEXT DEFAULT '',
                    updated_at INTEGER NOT NULL
                );

                CREATE TABLE IF NOT EXISTS leaderboards (
                    game_id TEXT NOT NULL,
                    entry_key TEXT NOT NULL,
                    display_name TEXT NOT NULL,
                    score INTEGER NOT NULL DEFAULT 0,
                    extra_json TEXT DEFAULT '{}',
                    updated_at INTEGER NOT NULL,
                    PRIMARY KEY (game_id, entry_key)
                );
                """
            )

            room_cols = {r["name"] for r in conn.execute("PRAGMA table_info(sync_rooms)").fetchall()}
            if "write_token" not in room_cols:
                conn.execute("ALTER TABLE sync_rooms ADD COLUMN write_token TEXT DEFAULT ''")

            now = int(time.time())
            cur = conn.execute("SELECT COUNT(*) AS c FROM funnel_stats")
            if cur.fetchone()["c"] == 0:
                for row in SEED_FUNNEL_BASELINES:
                    conn.execute(
                        """
                        INSERT INTO funnel_stats (
                            app_id, installs, onboarding_done, aha_reached,
                            paywall_views, conversions_a, views_a, conversions_b, views_b,
                            ad_watches, d1_ret, d7_ret, updated_at
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                        (*row, now),
                    )

            cur = conn.execute("SELECT COUNT(*) AS c FROM barcodes")
            if cur.fetchone()["c"] == 0:
                for b in SEED_BARCODES:
                    conn.execute(
                        """
                        INSERT INTO barcodes (ean, name, brand, category, ingredients, scans, source, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, 'seed', ?)
                        """,
                        (b["ean"], b["name"], b["brand"], b["category"], b["ingredients"], b["scans"], now),
                    )

            cur = conn.execute("SELECT COUNT(*) AS c FROM leaderboards WHERE game_id = '05-goose-market'")
            if cur.fetchone()["c"] == 0:
                for prov, sc in SEED_PROVINCES:
                    conn.execute(
                        """
                        INSERT INTO leaderboards (game_id, entry_key, display_name, score, extra_json, updated_at)
                        VALUES ('05-goose-market', ?, ?, ?, '{}', ?)
                        """,
                        (prov, prov, sc, now),
                    )

            # 预置一个示例家庭喂药房间 DEMO88 与一个示例消课核对码 PASS88，开箱即可点开查看
            cur = conn.execute("SELECT COUNT(*) AS c FROM sync_rooms WHERE room_code = 'DEMO88'")
            if cur.fetchone()["c"] == 0:
                demo_paw = {
                    "familyName": "橘座与煤球的温馨小家",
                    "pets": [
                        {"name": "橘座", "icon": "🐱", "meta": "公 · 5.8kg · 鸡肉过敏"},
                        {"name": "煤球", "icon": "🐈‍⬛", "meta": "母 · 3.9kg · 胆小怕生"},
                        {"name": "豆包", "icon": "🐶", "meta": "柯基 · 11.5kg"},
                    ],
                    "logs": [
                        {"pet": "橘座", "med": "速诺消炎片 0.5片", "by": "👩 妈妈", "time": "08:20", "status": "done"},
                        {"pet": "煤球", "med": "耳肤灵左耳 2滴", "by": "👨 爸爸", "time": "08:35", "status": "done"},
                        {"pet": "豆包", "med": "关节软骨素 1片", "by": "待投喂", "time": "晚间档", "status": "pending"},
                    ],
                }
                conn.execute(
                    "INSERT INTO sync_rooms (room_code, app_id, payload_json, version, updated_by, updated_at) VALUES (?, ?, ?, 1, ?, ?)",
                    ("DEMO88", "08-pawsync-meds", json.dumps(demo_paw, ensure_ascii=False), "妈妈", now),
                )

            cur = conn.execute("SELECT COUNT(*) AS c FROM sync_rooms WHERE room_code = 'PASS88'")
            if cur.fetchone()["c"] == 0:
                demo_pass = {
                    "studioName": "弦音指弹木吉他工作室",
                    "instructor": "李老师",
                    "studentName": "林知夏",
                    "courseName": "1对1 原声指弹进阶课",
                    "totalLessons": 20,
                    "usedLessons": 18,
                    "remainingLessons": 2,
                    "records": [
                        {"date": "2026-12-05 19:30", "deduct": 1.0, "note": "《晴天》前奏滑音与击勾弦连贯度打磨，BPM 68 达标", "signed": True},
                        {"date": "2026-11-28 19:30", "deduct": 1.0, "note": "G大调顺阶和弦转换提速 + 右手切音律动", "signed": True},
                        {"date": "2026-11-21 19:30", "deduct": 1.0, "note": "大横按 Bm 省力指型纠正与琶音练习", "signed": True},
                    ],
                }
                conn.execute(
                    "INSERT INTO sync_rooms (room_code, app_id, payload_json, version, updated_by, updated_at) VALUES (?, ?, ?, 1, ?, ?)",
                    ("PASS88", "09-lesson-ledger", json.dumps(demo_pass, ensure_ascii=False), "李老师", now),
                )

            conn.commit()
        finally:
            conn.close()


def record_telemetry(app_id: str, event_name: str, variant: str = "A", meta: dict | None = None) -> dict[str, Any]:
    now = int(time.time())
    variant = "B" if str(variant).upper() == "B" else "A"
    with _DB_LOCK:
        conn = get_conn()
        try:
            conn.execute(
                "INSERT INTO telemetry_logs (app_id, event_name, variant, meta_json, created_at) VALUES (?, ?, ?, ?, ?)",
                (app_id, event_name, variant, json.dumps(meta or {}, ensure_ascii=False), now),
            )
            conn.execute(
                "INSERT OR IGNORE INTO funnel_stats (app_id, updated_at) VALUES (?, ?)",
                (app_id, now),
            )
            col_map = {
                "app_open": "installs = installs + 1",
                "onboarding_complete": "onboarding_done = onboarding_done + 1",
                "aha_moment": "aha_reached = aha_reached + 1",
                "ad_watched": "ad_watches = ad_watches + 1",
            }
            if event_name in col_map:
                conn.execute(f"UPDATE funnel_stats SET {col_map[event_name]}, updated_at = ? WHERE app_id = ?", (now, app_id))
            elif event_name == "paywall_view":
                v_col = "views_b = views_b + 1" if variant == "B" else "views_a = views_a + 1"
                conn.execute(
                    f"UPDATE funnel_stats SET paywall_views = paywall_views + 1, {v_col}, updated_at = ? WHERE app_id = ?",
                    (now, app_id),
                )
            elif event_name == "purchase_converted":
                c_col = "conversions_b = conversions_b + 1" if variant == "B" else "conversions_a = conversions_a + 1"
                conn.execute(
                    f"UPDATE funnel_stats SET {c_col}, updated_at = ? WHERE app_id = ?",
                    (now, app_id),
                )
            conn.commit()
            return {"ok": True, "app_id": app_id, "event": event_name, "variant": variant}
        finally:
            conn.close()


def get_bi_dashboard() -> dict[str, Any]:
    with _DB_LOCK:
        conn = get_conn()
        try:
            rows = [dict(r) for r in conn.execute("SELECT * FROM funnel_stats ORDER BY app_id ASC").fetchall()]
            recent = [
                dict(r)
                for r in conn.execute(
                    "SELECT app_id, event_name, variant, meta_json, created_at FROM telemetry_logs ORDER BY id DESC LIMIT 25"
                ).fetchall()
            ]
        finally:
            conn.close()

    enriched = []
    for r in rows:
        inst = max(1, r["installs"])
        onb_rate = round(r["onboarding_done"] / inst * 100, 1)
        aha_rate = round(r["aha_reached"] / inst * 100, 1)
        conv_a_rate = round(r["conversions_a"] / max(1, r["views_a"]) * 100, 1) if r["views_a"] > 0 else 0.0
        conv_b_rate = round(r["conversions_b"] / max(1, r["views_b"]) * 100, 1) if r["views_b"] > 0 else 0.0
        total_conv = r["conversions_a"] + r["conversions_b"]
        install_to_paid = round(total_conv / inst * 100, 2)
        ad_per_user = round(r["ad_watches"] / inst, 2)

        # 计算头部工厂“9进2赛马综合指数”(0~100): 融合 D1/D7 留存、Aha 达成率与变现效率
        is_game = r["ad_watches"] > 0 and r["paywall_views"] == 0
        if is_game:
            horse_score = min(99, round(r["d1_ret"] * 0.85 + r["d7_ret"] * 1.6 + ad_per_user * 14, 1))
            winner_model = f"IAA 混合变现 ({ad_per_user} 次激励广告/人)"
        else:
            win_ab = "B组(终身买断)" if conv_b_rate > conv_a_rate else "A组(3天试用年卡)"
            horse_score = min(99, round(r["d1_ret"] * 0.65 + r["d7_ret"] * 1.1 + max(conv_a_rate, conv_b_rate) * 2.2, 1))
            winner_model = f"{win_ab} 胜出 ({max(conv_a_rate, conv_b_rate)}% 付费墙转化)"

        r.update(
            {
                "onboarding_rate": onb_rate,
                "aha_rate": aha_rate,
                "conv_a_rate": conv_a_rate,
                "conv_b_rate": conv_b_rate,
                "install_to_paid_rate": install_to_paid,
                "ad_per_user": ad_per_user,
                "horse_score": horse_score,
                "winner_summary": winner_model,
            }
        )
        enriched.append(r)

    ranked = sorted(enriched, key=lambda x: x["horse_score"], reverse=True)
    top2_ids = {x["app_id"] for x in ranked[:2]}
    for r in enriched:
        r["is_champion"] = r["app_id"] in top2_ids

    return {
        "ok": True,
        "apps": enriched,
        "champions": [x["app_id"] for x in ranked[:2]],
        "recent_events": recent,
    }


def lookup_barcode(query: str) -> dict[str, Any]:
    q = (query or "").strip()
    with _DB_LOCK:
        conn = get_conn()
        try:
            if not q or q.lower() == "list":
                items = [
                    dict(r)
                    for r in conn.execute("SELECT * FROM barcodes ORDER BY scans DESC LIMIT 30").fetchall()
                ]
                return {"ok": True, "items": items}

            row = conn.execute("SELECT * FROM barcodes WHERE ean = ?", (q,)).fetchone()
            if not row:
                row = conn.execute(
                    "SELECT * FROM barcodes WHERE name LIKE ? OR brand LIKE ? ORDER BY scans DESC LIMIT 1",
                    (f"%{q}%", f"%{q}%"),
                ).fetchone()
            if row:
                conn.execute("UPDATE barcodes SET scans = scans + 1 WHERE ean = ?", (row["ean"],))
                conn.commit()
                item = dict(row)
                item["scans"] += 1
                return {"ok": True, "found": True, "item": item}
            return {"ok": True, "found": False, "ean": q}
        finally:
            conn.close()


def crowdsource_barcode(data: dict[str, Any]) -> dict[str, Any]:
    ean = str(data.get("ean") or "").strip()
    name = str(data.get("name") or "").strip()[:100]
    ingredients = str(data.get("ingredients") or "").strip()[:2000]
    if not ean or not name or not ingredients:
        return {"ok": False, "error": "缺少条形码、商品名称或配料表内容"}
    if not re.match(r"^[0-9A-Za-z_-]{4,32}$", ean):
        return {"ok": False, "error": "条形码格式非法（需 4-32 位字母/数字）"}
    brand = str(data.get("brand") or "用户众包贡献").strip()[:60] or "用户众包贡献"
    category = str(data.get("category") or "包装食品").strip()[:40] or "包装食品"
    now = int(time.time())
    with _DB_LOCK:
        conn = get_conn()
        try:
            existing = conn.execute("SELECT source FROM barcodes WHERE ean = ?", (ean,)).fetchone()
            if existing and existing["source"] == "official":
                return {"ok": False, "error": "官方内置基准条码不可被众包覆盖"}
            conn.execute(
                """
                INSERT INTO barcodes (ean, name, brand, category, ingredients, scans, source, updated_at)
                VALUES (?, ?, ?, ?, ?, 1, 'crowdsource', ?)
                ON CONFLICT(ean) DO UPDATE SET
                    name = excluded.name,
                    brand = excluded.brand,
                    category = excluded.category,
                    ingredients = excluded.ingredients,
                    scans = barcodes.scans + 1,
                    source = 'crowdsource',
                    updated_at = excluded.updated_at
                """,
                (ean, name, brand, category, ingredients, now),
            )
            conn.commit()
            return {"ok": True, "ean": ean, "name": name}
        finally:
            conn.close()


def get_sync_room(room_code: str) -> dict[str, Any]:
    code = str(room_code or "").strip().upper()
    with _DB_LOCK:
        conn = get_conn()
        try:
            row = conn.execute(
                "SELECT room_code, app_id, payload_json, version, updated_by, updated_at FROM sync_rooms WHERE room_code = ?",
                (code,),
            ).fetchone()
            if not row:
                return {"ok": True, "found": False, "room_code": code}
            return {
                "ok": True,
                "found": True,
                "room_code": row["room_code"],
                "app_id": row["app_id"],
                "version": row["version"],
                "updated_by": row["updated_by"],
                "updated_at": row["updated_at"],
                "payload": json.loads(row["payload_json"]),
            }
        finally:
            conn.close()


def save_sync_room(
    room_code: str,
    app_id: str,
    payload: Any,
    updated_by: str = "",
    expected_version: int | None = None,
    write_token: str = "",
) -> dict[str, Any]:
    code = str(room_code or "").strip().upper()
    if not code or not re.match(r"^[A-Z0-9_-]{4,32}$", code):
        return {"ok": False, "status": 400, "error": "房间号需为 4-32 位字母/数字/连字符"}
    if code in PROTECTED_DEMO_ROOMS:
        return {"ok": False, "status": 403, "error": f"演示房间 {code} 为只读模板，请新建专属房间号"}
    clean_app = str(app_id or "").strip()[:64]
    if not clean_app:
        return {"ok": False, "status": 400, "error": "缺少 app_id"}
    clean_updated_by = sanitize_display_name(updated_by) if updated_by else ""
    clean_token = str(write_token or "").strip()[:64]
    payload_str = json.dumps(payload, ensure_ascii=False)
    if len(payload_str.encode("utf-8")) > MAX_SYNC_PAYLOAD_BYTES:
        return {"ok": False, "status": 413, "error": "同步数据超出 192KB 上限"}
    now = int(time.time())
    with _DB_LOCK:
        conn = get_conn()
        try:
            existing = conn.execute(
                "SELECT version, write_token FROM sync_rooms WHERE room_code = ?",
                (code,),
            ).fetchone()
            if existing:
                stored_token = str(existing["write_token"] or "")
                if stored_token and stored_token != clean_token:
                    return {"ok": False, "status": 403, "error": "房间写入口令不匹配，已拒绝覆盖"}
                if expected_version is not None and int(expected_version) != int(existing["version"]):
                    return {
                        "ok": False,
                        "status": 409,
                        "error": f"版本冲突：云端已更新至 v{existing['version']}（本地期望 v{expected_version}）",
                        "current_version": int(existing["version"]),
                    }
                next_token = stored_token or clean_token
                conn.execute(
                    """
                    UPDATE sync_rooms
                    SET app_id = ?, payload_json = ?, version = version + 1, updated_by = ?, write_token = ?, updated_at = ?
                    WHERE room_code = ?
                    """,
                    (clean_app, payload_str, clean_updated_by, next_token, now, code),
                )
            else:
                if expected_version not in (None, 0):
                    return {
                        "ok": False,
                        "status": 409,
                        "error": "房间尚未创建，无法按历史版本号更新",
                        "current_version": 0,
                    }
                conn.execute(
                    "INSERT INTO sync_rooms (room_code, app_id, payload_json, version, updated_by, write_token, updated_at) VALUES (?, ?, ?, 1, ?, ?, ?)",
                    (code, clean_app, payload_str, clean_updated_by, clean_token, now),
                )
            conn.commit()
            row = conn.execute("SELECT version, updated_at FROM sync_rooms WHERE room_code = ?", (code,)).fetchone()
            return {"ok": True, "room_code": code, "version": row["version"], "updated_at": row["updated_at"]}
        finally:
            conn.close()


def get_leaderboard(game_id: str) -> dict[str, Any]:
    with _DB_LOCK:
        conn = get_conn()
        try:
            rows = [
                dict(r)
                for r in conn.execute(
                    "SELECT entry_key, display_name, score, extra_json, updated_at FROM leaderboards WHERE game_id = ? ORDER BY score DESC LIMIT 30",
                    (game_id,),
                ).fetchall()
            ]
            return {"ok": True, "game_id": game_id, "entries": rows}
        finally:
            conn.close()


def sanitize_display_name(name: str) -> str:
    cleaned = re.sub(r'[<>&"\'\x00-\x1f\x7f]', "", str(name or "")).strip()
    return (cleaned[:24] if cleaned else "神秘打工人")


def submit_leaderboard_score(
    game_id: str,
    entry_key: str,
    display_name: str,
    delta: int = 0,
    absolute_score: int | None = None,
    extra: dict | None = None,
    _verified_internal: bool = False,
) -> dict[str, Any]:
    clean_game = str(game_id or "").strip()[:64]
    clean_key = re.sub(r"[^0-9A-Za-z_.:-]", "", str(entry_key or "player"))[:64] or "player"
    if not clean_game:
        return {"ok": False, "status": 400, "error": "game_id 不能为空"}
    if clean_game == "06-desk-backpack" and not _verified_internal:
        return {"ok": False, "status": 403, "error": "06-desk-backpack 成绩必须通过确定性回放校验接口提交"}
    if absolute_score is not None:
        if absolute_score < 0 or absolute_score > 100_000:
            return {"ok": False, "status": 400, "error": "分数超出合理范围 (0-100000)"}
    else:
        if delta < 0 or delta > 100:
            return {"ok": False, "status": 400, "error": "单次增量超出合理范围 (0-100)"}
    now = int(time.time())
    safe_name = sanitize_display_name(display_name)
    safe_extra = json.dumps(extra or {}, ensure_ascii=False)
    if len(safe_extra.encode("utf-8")) > 4096:
        safe_extra = "{}"
    with _DB_LOCK:
        conn = get_conn()
        try:
            existing = conn.execute(
                "SELECT score FROM leaderboards WHERE game_id = ? AND entry_key = ?",
                (clean_game, clean_key),
            ).fetchone()
            if existing:
                if absolute_score is not None:
                    new_score = max(existing["score"], int(absolute_score))
                else:
                    new_score = existing["score"] + max(1, int(delta or 1))
                conn.execute(
                    "UPDATE leaderboards SET score = ?, display_name = ?, extra_json = ?, updated_at = ? WHERE game_id = ? AND entry_key = ?",
                    (new_score, safe_name, safe_extra, now, clean_game, clean_key),
                )
            else:
                new_score = int(absolute_score) if absolute_score is not None else max(1, int(delta or 1))
                conn.execute(
                    "INSERT INTO leaderboards (game_id, entry_key, display_name, score, extra_json, updated_at) VALUES (?, ?, ?, ?, ?, ?)",
                    (clean_game, clean_key, safe_name, new_score, safe_extra, now),
                )
            conn.commit()
        finally:
            conn.close()
    return get_leaderboard(clean_game)


def verify_desk_backpack_replay(
    entry_key: str,
    display_name: str,
    wave: int,
    snapshot: Any,
    event_hash: str,
    extra: dict | None = None,
) -> dict[str, Any]:
    if not isinstance(snapshot, dict) or not isinstance(snapshot.get("items"), list):
        return {"ok": False, "verified": False, "error": "snapshot 格式非法"}

    raw_snap = json.dumps({"snapshot": snapshot, "expectedHash": str(event_hash or ""), "expectedWave": int(wave)}, ensure_ascii=False)
    if len(raw_snap.encode("utf-8")) > 128 * 1024:
        return {"ok": False, "verified": False, "error": "snapshot 体积超过 128KB 上限"}

    cli_path = os.path.join(
        os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
        "apps",
        "06-desk-backpack",
        "tools",
        "verify-replay-cli.js",
    )
    if not os.path.isfile(cli_path):
        return {"ok": False, "verified": False, "error": "回放校验引擎缺失"}

    try:
        proc = subprocess.run(
            ["node", cli_path],
            input=raw_snap,
            capture_output=True,
            text=True,
            timeout=10,
        )
    except subprocess.TimeoutExpired:
        return {"ok": False, "verified": False, "error": "回放校验超时"}
    except Exception as exc:
        return {"ok": False, "verified": False, "error": f"校验执行失败: {exc}"}

    if proc.returncode != 0:
        return {"ok": False, "verified": False, "error": (proc.stderr or "Node 校验异常").strip()}

    try:
        res = json.loads(proc.stdout or "{}")
    except Exception as exc:
        return {"ok": False, "verified": False, "error": f"校验输出解析失败: {exc}"}

    if not res.get("verified"):
        return {
            "ok": False,
            "verified": False,
            "error": res.get("error") or "确定性回放哈希或胜负不匹配",
            "expected_hash": str(event_hash or ""),
            "actual_hash": res.get("eventHash", ""),
            "outcome": res.get("outcome", ""),
        }

    merged_extra = dict(extra or {})
    merged_extra["verified"] = True
    merged_extra["event_hash"] = res.get("eventHash", "")
    lb = submit_leaderboard_score(
        game_id="06-desk-backpack",
        entry_key=str(entry_key or "player"),
        display_name=display_name,
        absolute_score=int(wave),
        extra=merged_extra,
        _verified_internal=True,
    )
    lb["verified"] = True
    lb["event_hash"] = res.get("eventHash", "")
    return lb
