#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
GuitaTuna Studio 后台生产服务 (FastAPI)
提供：
  1. Web 可视化制谱编辑器与 AI 自动扒和弦/打轴工作台 (GET /)
  2. 音频上传 AI 自动转谱接口 (POST /api/ai/transcribe) & 演示吉他音频一键生成接口 (POST /api/ai/demo-audio)
  3. 曲库 CRUD 与一键热同步至微信小程序数据包 (GET/POST/PUT/DELETE /api/songs, GET /api/catalog)
"""

import base64
import hashlib
import json
import sys
import time
from pathlib import Path
from typing import Any, Dict, List, Optional

from fastapi import Body, FastAPI, File, Form, HTTPException, UploadFile
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse, HTMLResponse
from pydantic import BaseModel

ROOT_DIR = Path(__file__).resolve().parent.parent
DATA_DIR = ROOT_DIR / "data"
CATALOG_DIR = DATA_DIR / "catalog"
RAW_DIR = DATA_DIR / "raw"
MINIPROGRAM_DATA_DIR = ROOT_DIR / "miniprogram" / "data"
STATIC_DIR = Path(__file__).resolve().parent / "static"

sys.path.insert(0, str(DATA_DIR / "scripts"))
sys.path.insert(0, str(Path(__file__).resolve().parent))

import ai_groove_arranger  # noqa: E402
import ai_transcriber  # noqa: E402
import audio_stretch  # noqa: E402
import beat_downbeat_tracker  # noqa: E402
import build_seed_catalog  # noqa: E402
import catalog_ota  # noqa: E402
import gp_parser  # noqa: E402
import sample_pack_builder  # noqa: E402
import score_importer  # noqa: E402
import stem_separator  # noqa: E402
import telemetry_store  # noqa: E402

app = FastAPI(title="GuitaTuna Tab Studio & AI Transcriber API", version="1.0.0")
_telemetry_store = telemetry_store.TelemetryStore()

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


def read_json(path: Path, default):
    if not path.exists():
        return default
    return json.loads(path.read_text(encoding="utf-8"))


def sync_miniprogram_bundle():
    """每当后台新建或编辑保存曲谱时，同步更新小程序离线数据包 seed-catalog.js"""
    tunings = read_json(CATALOG_DIR / "tunings.json", [])
    chords = read_json(CATALOG_DIR / "chords.json", [])
    songs = read_json(CATALOG_DIR / "songs.json", [])
    mp_bundle = {
        "version": time.strftime("1.0.%Y%m%d%H%M%S"),
        "tunings": tunings,
        "chords": chords,
        "songs": songs,
    }
    MINIPROGRAM_DATA_DIR.mkdir(parents=True, exist_ok=True)
    out = MINIPROGRAM_DATA_DIR / "seed-catalog.js"
    out.write_text(
        "// 自动同步的种子与后台精编曲库模块\nmodule.exports = "
        + json.dumps(mp_bundle, ensure_ascii=False)
        + ";\n",
        encoding="utf-8",
    )
    # 同步更新 Android 原生工程内置离线数据包 assets/catalog.json
    android_assets_dir = ROOT_DIR / "android-app" / "app" / "src" / "main" / "assets"
    if android_assets_dir.exists():
        (android_assets_dir / "catalog.json").write_text(
            json.dumps(mp_bundle, ensure_ascii=False), encoding="utf-8"
        )
    return mp_bundle["version"]


class DemoAudioRequest(BaseModel):
    preset: str = "canon_c"


class TextTabImportRequest(BaseModel):
    raw_text: str
    title: str = "外部网谱一键导入"
    artist: str = "自定义歌手"


class SongSaveRequest(BaseModel):
    id: Optional[str] = None
    title: str
    artist: str = "独立制谱师"
    license: str = "Original / Licensed / Public Domain"
    instrument: str = "guitar"
    tuning_id: str = "guitar_standard"
    original_key: str = "C"
    arranged_key: str = "C"
    capo: int = 0
    bpm: int = 80
    time_signature: str = "4/4"
    beats_per_bar: int = 4
    difficulty: int = 1
    difficulty_label: str = "入门进阶"
    chords: list = []
    tags: list = ["Studio精编"]
    summary: str = ""
    chordpro: str
    alphatex: str = ""
    tab_measures: list = []
    visibility: str = "private"
    review_state: str = "PRIVATE_DRAFT"
    source_type: str = "studio_author"


def _stamp_private_provenance(record: dict, source_type: str, confidence_status: str = "HEURISTIC_ESTIMATED") -> dict:
    return catalog_ota.stamp_private_provenance(record, source_type, confidence_status)


def build_catalog_packs(songs: list) -> list[dict]:
    return catalog_ota.build_catalog_packs(songs)


@app.get("/", response_class=HTMLResponse)
def serve_studio_ui():
    index_file = STATIC_DIR / "index.html"
    if not index_file.exists():
        return HTMLResponse("<h1>Studio UI initializing...</h1>")
    return FileResponse(index_file)


@app.api_route("/apk", methods=["GET", "HEAD"])
def download_latest_apk():
    """同一局域网下手机浏览器访问 http://<MacIP>:8788/apk 直接下载纯净 .apk 安装包（免微信 .apk.1 改名烦恼）"""
    releases_dir = ROOT_DIR / "releases"
    candidates = [
        releases_dir / "GuitaTuna_Pro_v311.apk",
        releases_dir / "GuitaTuna-v3.1.0-pro-universal.apk",
    ]
    for apk_path in candidates:
        if apk_path.exists():
            return FileResponse(
                apk_path,
                media_type="application/vnd.android.package-archive",
                filename="GuitaTuna_Pro_v311.apk",
            )
    raise HTTPException(status_code=404, detail="未找到本地 APK 安装包")


@app.api_route("/apk/{app_slug}", methods=["GET", "HEAD"])
def download_named_apk(app_slug: str):
    """局域网手机浏览器一键直下指定 APK（自动输出无多余小数点的纯净 .apk 文件名）"""
    indie_dir = ROOT_DIR / "indie-matrix-9" / "releases"
    mapping = {
        "guitatuna": (ROOT_DIR / "releases" / "GuitaTuna_Pro_v311.apk", "GuitaTuna_Pro_v311.apk"),
        "bricklock": (indie_dir / "BrickLock-Native-v2.0.0-release.apk", "BrickLock_v200.apk"),
        "swipepurge": (indie_dir / "SwipePurge-Native-v2.0.0-release.apk", "SwipePurge_v200.apk"),
    }
    item = mapping.get(app_slug.lower())
    if not item or not item[0].exists():
        raise HTTPException(status_code=404, detail="未找到对应 APK 文件")
    return FileResponse(
        item[0],
        media_type="application/vnd.android.package-archive",
        filename=item[1],
    )


@app.get("/downloads", response_class=HTMLResponse)
def mobile_apk_download_hub():
    """手机浏览器局域网一键安装页"""
    return HTMLResponse("""<!DOCTYPE html>
<html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>手机局域网 APK 直装中心</title>
<style>
  body{font-family:-apple-system,sans-serif;background:#0f172a;color:#f8fafc;padding:20px;margin:0}
  h2{font-size:20px;margin-bottom:6px} p{color:#94a3b8;font-size:13px;margin-top:0}
  .card{background:#1e293b;border:1px solid #334155;border-radius:14px;padding:16px;margin-top:14px}
  .name{font-size:16px;font-weight:700;margin-bottom:6px}
  .btn{display:block;text-align:center;background:#10b981;color:#052e16;font-weight:700;
       text-decoration:none;padding:12px;border-radius:10px;margin-top:10px;font-size:15px}
</style></head><body>
  <h2>📱 小米手机局域网直装中心</h2>
  <p>点击下方按钮直接下载纯净 .apk 并安装（自动绕过微信 .apk.1 改后缀问题）</p>
  <div class="card">
    <div class="name">🎸 GuitaTuna Pro v3.1.1 (调音曲库)</div>
    <a class="btn" href="/apk/guitatuna">一键下载 GuitaTuna_Pro_v311.apk</a>
  </div>
  <div class="card">
    <div class="name">🧱 BrickLock Native v2.0.0</div>
    <a class="btn" href="/apk/bricklock">一键下载 BrickLock_v200.apk</a>
  </div>
  <div class="card">
    <div class="name">🧹 SwipePurge Native v2.0.0</div>
    <a class="btn" href="/apk/swipepurge">一键下载 SwipePurge_v200.apk</a>
  </div>
</body></html>""")


@app.get("/api/catalog")
def get_full_catalog():
    """供后台工作台与微信小程序热同步曲库调用"""
    return {
        "tunings": read_json(CATALOG_DIR / "tunings.json", []),
        "chords": read_json(CATALOG_DIR / "chords.json", []),
        "songs": read_json(CATALOG_DIR / "songs.json", []),
        "raw_manifest": read_json(RAW_DIR / "manifest.json", {"items": []}),
    }


@app.get("/api/catalog/pack/meta")
def get_catalog_pack_meta():
    """增量曲包 OTA 元数据索引（含包体积与 SHA-256 校验，供端侧按需拉取）"""
    songs = read_json(CATALOG_DIR / "songs.json", [])
    return catalog_ota.build_pack_meta_payload(songs)


@app.get("/api/catalog/pack/{pack_id}")
def get_catalog_pack(pack_id: str):
    """下载单个增量曲包，带 SHA-256 完整性校验码"""
    songs = read_json(CATALOG_DIR / "songs.json", [])
    pack = catalog_ota.get_catalog_pack_by_id(songs, pack_id)
    if pack is None:
        raise HTTPException(status_code=404, detail=f"未找到曲包: {pack_id}")
    return pack


@app.get("/api/private/songs")
def get_private_draft_songs():
    """返回用户/制谱师私有草稿曲谱（与公开公版曲库严格隔离）"""
    private_songs = catalog_ota.load_private_draft_songs(CATALOG_DIR)
    return {"ok": True, "count": len(private_songs), "songs": private_songs}


@app.post("/api/ai/demo-audio")
def create_demo_and_transcribe(req: DemoAudioRequest):
    """一键合成真实感木吉他音频，并立即运行 AI 自动扒和弦、BPM 节拍打轴与六线谱生成"""
    wav_bytes, cfg = ai_transcriber.synthesize_demo_guitar_wav(preset=req.preset)
    result = ai_transcriber.transcribe_audio_to_score(
        wav_bytes,
        filename=f"{req.preset}.wav",
        title=cfg["title"],
        artist="AI 听歌自动扒谱引擎",
        lyrics_text=cfg["lyrics"],
        beats_per_bar=cfg["beats_per_bar"],
    )
    result["audio_data_url"] = "data:audio/wav;base64," + base64.b64encode(wav_bytes).decode("ascii")
    return _stamp_private_provenance(result, source_type="ai_demo_transcribe", confidence_status="HEURISTIC_ESTIMATED")


@app.post("/api/ai/transcribe")
async def upload_and_transcribe(
    audio_file: UploadFile = File(...),
    title: str = Form("AI自动扒谱新曲"),
    artist: str = Form("未知艺术家"),
    lyrics: str = Form(""),
    beats_per_bar: int = Form(4),
):
    """上传任意本地 WAV / MP3 / M4A 音频执行 AI 自动扒和弦与打轴"""
    raw_bytes = await audio_file.read()
    if not raw_bytes:
        raise HTTPException(status_code=400, detail="上传音频为空")
    try:
        result = ai_transcriber.transcribe_audio_to_score(
            raw_bytes,
            filename=audio_file.filename or "upload.wav",
            title=title,
            artist=artist,
            lyrics_text=lyrics,
            beats_per_bar=beats_per_bar,
        )
        return _stamp_private_provenance(result, source_type="ai_audio_transcribe", confidence_status="HEURISTIC_ESTIMATED")
    except Exception as exc:
        raise HTTPException(status_code=500, detail=f"AI 音频解析失败: {exc}") from exc


@app.post("/api/import/text")
def import_web_text_tab(req: TextTabImportRequest):
    """将网上复制的『上行和弦+下行歌词』纯文本谱或 ChordPro 一键解析为结构化谱面"""
    if not req.raw_text.strip():
        raise HTTPException(status_code=400, detail="粘贴内容不能为空")
    try:
        parsed = score_importer.parse_web_text_tab(req.raw_text, req.title, req.artist)
    except ValueError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc
    status = "NEEDS_REVIEW" if parsed.get("review_required") else "USER_IMPORTED_UNVERIFIED"
    return _stamp_private_provenance(parsed, source_type="user_text_tab", confidence_status=status)


@app.post("/api/import/musicxml")
async def import_musicxml_file(score_file: UploadFile = File(...)):
    """导入标准 MusicXML (.xml / .mxl) 乐谱并自动换算吉他指板六线谱与和声"""
    raw = await score_file.read()
    if not raw:
        raise HTTPException(status_code=400, detail="上传乐谱为空")
    try:
        parsed = score_importer.parse_musicxml_bytes(raw, score_file.filename or "score.xml")
        status = "NEEDS_REVIEW" if parsed.get("review_required") else "PARSED_SCORE_UNVERIFIED"
        return _stamp_private_provenance(parsed, source_type="user_musicxml", confidence_status=status)
    except ValueError as exc:
        raise HTTPException(status_code=422, detail=f"MusicXML 内容无法可靠解析: {exc}") from exc
    except Exception as exc:
        raise HTTPException(status_code=400, detail=f"MusicXML 文件无效: {exc}") from exc


@app.post("/api/import/gp")
async def import_guitar_pro_file(gp_file: UploadFile = File(...)):
    """导入原生 Guitar Pro (.gp3 / .gp4 / .gp5) 二进制乐谱，提取多音轨与推弦/滑音/击勾弦技法"""
    raw = await gp_file.read()
    if not raw:
        raise HTTPException(status_code=400, detail="上传 GP 文件为空")
    try:
        parsed = gp_parser.parse_gp_bytes(raw, gp_file.filename or "score.gp5")
        return _stamp_private_provenance(parsed, source_type="user_guitar_pro", confidence_status="PARSED_SCORE_UNVERIFIED")
    except Exception as exc:
        raise HTTPException(status_code=500, detail=f"GP 二进制解析失败: {exc}") from exc


@app.post("/api/ai/separate-stems")
async def separate_audio_stems(audio_file: Optional[UploadFile] = File(None)):
    """对标 Moises.ai：将上传的真歌音频（或默认实测音频）分离为人声/吉他/贝斯/鼓组及『去吉他纯伴奏』"""
    if audio_file is not None:
        raw = await audio_file.read()
        fname = audio_file.filename or "upload.wav"
    else:
        raw, _ = ai_transcriber.synthesize_demo_guitar_wav("canon_c")
        fname = "demo_canon.wav"
    try:
        return stem_separator.separate_four_stems(raw, fname)
    except Exception as exc:
        raise HTTPException(status_code=500, detail=f"四轨音源分离失败: {exc}") from exc


@app.post("/api/songs")
def save_or_update_song(payload: SongSaveRequest):
    """保存可视化编辑器中的曲谱，自动派生分轨伴奏与跟弹时间轴，并热同步至微信小程序数据包"""
    songs = read_json(CATALOG_DIR / "songs.json", [])
    tunings = read_json(CATALOG_DIR / "tunings.json", [])
    chords_dict = read_json(CATALOG_DIR / "chords.json", [])

    song_id = payload.id or f"song_studio_{int(time.time())}"
    tuning_obj = next((t for t in tunings if t["id"] == payload.tuning_id), None)
    if tuning_obj:
        # strings 从 6弦排到 1弦
        tuning_midis = [s["midi"] for s in tuning_obj["strings"]]
    else:
        tuning_midis = [40, 45, 50, 55, 59, 64]

    # Never fabricate source tab or a default C-G-Am-F harmony when the editor
    # only contains a chord chart / lyrics. Empty tab is a valid private draft,
    # but it cannot be published as a verified playable score.
    tab_measures = payload.tab_measures
    has_playable_source_tab = any(
        bool(ev.get("notes"))
        for measure in tab_measures
        for ev in measure.get("events", [])
    )
    if payload.visibility == "public" and payload.review_state == "VERIFIED" and not has_playable_source_tab:
        raise HTTPException(
            status_code=422,
            detail="公开发布需要经过人工核验的可演奏六线谱；仅有歌词/和弦图不能伪装成完整演奏谱",
        )

    simp_map = {
        c["symbol"]: c["simplified_to"]
        for c in chords_dict
        if c["instrument"] == payload.instrument and c.get("simplified_to")
    }
    has_barre = any(c in simp_map for c in payload.chords)
    simplified_chords = [simp_map.get(c, c) for c in payload.chords]

    derived = build_seed_catalog.generate_stems_and_sync(
        tab_measures, payload.bpm, payload.beats_per_bar, tuning_midis
    ) if tab_measures else {
        "total_ms": 0,
        "stems": {"lead": [], "guitar": [], "bass": [], "drums": []},
    }

    is_public_verified = payload.visibility == "public" and payload.review_state == "VERIFIED"
    song_record = {
        "id": song_id,
        "title": payload.title,
        "artist": payload.artist,
        "license": payload.license,
        "instrument": payload.instrument,
        "tuning_id": payload.tuning_id,
        "original_key": payload.original_key,
        "arranged_key": payload.arranged_key,
        "capo": payload.capo,
        "bpm": payload.bpm,
        "time_signature": payload.time_signature,
        "beats_per_bar": payload.beats_per_bar,
        "difficulty": payload.difficulty,
        "difficulty_label": payload.difficulty_label,
        "has_barre": has_barre,
        "chords": payload.chords,
        "simplified_chords": simplified_chords,
        "tags": payload.tags,
        "summary": payload.summary or f"由 Web 制谱工作台精编发布（{payload.arranged_key}调 · {payload.bpm} BPM）",
        "chordpro": payload.chordpro,
        "alphatex": payload.alphatex,
        "tab_measures": tab_measures,
        "arrangement_source": "source_tab" if has_playable_source_tab else "none",
        "arrangement_status": "SOURCE_TAB_PRESENT" if has_playable_source_tab else "NO_SOURCE_TAB",
        "source_type": payload.source_type,
        "review_state": payload.review_state if is_public_verified else "PRIVATE_DRAFT",
        "is_public_catalog": is_public_verified,
        **derived,
    }

    if not is_public_verified:
        return catalog_ota.save_private_draft_song(CATALOG_DIR, song_record)

    replaced = False
    for idx, existing in enumerate(songs):
        if existing["id"] == song_id:
            songs[idx] = song_record
            replaced = True
            break
    if not replaced:
        songs.insert(0, song_record)

    (CATALOG_DIR / "songs.json").write_text(json.dumps(songs, ensure_ascii=False, indent=2), encoding="utf-8")
    (RAW_DIR / "chordpro" / f"{song_id}.cho").write_text(payload.chordpro, encoding="utf-8")
    bundle_ver = sync_miniprogram_bundle()

    return {
        "ok": True,
        "scope": "public_catalog",
        "song": song_record,
        "miniprogram_bundle_version": bundle_ver,
        "total_songs": len(songs),
    }


class HumanizeGrooveRequest(BaseModel):
    chords: list[str] = ["C", "G", "Am", "Fmaj7"]
    bpm: int = 84
    beats_per_bar: int = 4
    style: str = "folk_strum"
    humanize_ms: float = 5.0
    seed: int = 42


@app.get("/api/audio/engine-compliance")
def get_audio_engine_compliance():
    """合规开源替代矩阵：确认已零依赖移除 Rubber Band (GPL) 与 madmom (CC BY-NC-SA)"""
    return {
        "ok": True,
        "blocked_dependencies_removed": [
            {"name": "Rubber Band", "blocked_license": "GPL", "replaced_by": "audio_stretch.py (Phase-Locked PV) / Signalsmith Stretch (MIT)"},
            {"name": "madmom pretrained", "blocked_license": "CC BY-NC-SA", "replaced_by": "beat_downbeat_tracker.py (SuperFlux + Ellis DP)"},
        ],
        "active_engines": {
            "time_stretch_pitch_shift": {"module": "audio_stretch.py", "license": audio_stretch.ENGINE_LICENSE},
            "beat_downbeat_tracker": {"module": "beat_downbeat_tracker.py", "license": beat_downbeat_tracker.ENGINE_LICENSE},
            "groove_arranger": {"module": "ai_groove_arranger.py", "license": "Clean-Room MIT"},
            "gbank_sample_builder": {"module": "sample_pack_builder.py", "license": "Clean-Room MIT", "format": "GBNK v1 (PCM16 + IMA-ADPCM)"},
        },
    }


@app.get("/api/audio/sample-pack/meta")
def get_sample_pack_meta():
    """OTA 音源包元数据与 SHA-256 完整性校验接口"""
    samples_dir = ROOT_DIR / "android-app" / "app" / "src" / "main" / "assets" / "samples"
    gbank_path = samples_dir / "guitar_v1.gbank"
    manifest_path = samples_dir / "MANIFEST.json"
    if not gbank_path.exists():
        raise HTTPException(status_code=404, detail="guitar_v1.gbank 尚未构建")
    blob = gbank_path.read_bytes()
    manifest = json.loads(manifest_path.read_text(encoding="utf-8")) if manifest_path.exists() else {}
    return {
        "ok": True,
        "pack_name": manifest.get("pack_name", "guitar_v1.gbank"),
        "pack_version": manifest.get("pack_version", "1.1.0"),
        "codec": manifest.get("codec", "PCM16_LE"),
        "entry_count": manifest.get("entry_count", 0),
        "size_bytes": len(blob),
        "sha256": hashlib.sha256(blob).hexdigest(),
        "download_url": "/api/audio/sample-pack/download",
    }


@app.get("/api/audio/sample-pack/download")
def download_sample_pack():
    """Android 端侧 `.gbank` 音源包 OTA 热更新二进制下载接口"""
    gbank_path = ROOT_DIR / "android-app" / "app" / "src" / "main" / "assets" / "samples" / "guitar_v1.gbank"
    if not gbank_path.exists():
        raise HTTPException(status_code=404, detail="guitar_v1.gbank 尚未构建")
    return FileResponse(
        path=str(gbank_path),
        media_type="application/octet-stream",
        filename="guitar_v1.gbank",
    )


def _hd_pack_paths():
    packs_dir = ROOT_DIR / "studio-backend" / "generated_packs"
    return packs_dir / "guitar_hd_v2.gbank", packs_dir / "MANIFEST_HD.json"


@app.get("/api/audio/sample-pack/catalog")
def get_sample_pack_catalog():
    """列出基础轻量音色包与可选高清扩展包目录"""
    lite_meta = get_sample_pack_meta()
    hd_gbank, hd_manifest_path = _hd_pack_paths()
    hd_entry = None
    if hd_gbank.exists():
        hd_blob = hd_gbank.read_bytes()
        hd_man = json.loads(hd_manifest_path.read_text(encoding="utf-8")) if hd_manifest_path.exists() else {}
        hd_entry = {
            "pack_id": "hd_v2",
            "pack_name": hd_man.get("pack_name", "guitar_hd_v2.gbank"),
            "pack_version": hd_man.get("pack_version", "2.0.0-hd"),
            "codec": hd_man.get("codec", "IMA_ADPCM_4BIT"),
            "entry_count": hd_man.get("entry_count", 0),
            "size_bytes": len(hd_blob),
            "size_mb": round(len(hd_blob) / (1024 * 1024), 2),
            "sha256": hashlib.sha256(hd_blob).hexdigest(),
            "download_url": "/api/audio/sample-pack/hd/download",
            "available": True,
        }
    return {
        "ok": True,
        "packs": [
            {**lite_meta, "pack_id": "lite_v1", "available": True},
            hd_entry or {"pack_id": "hd_v2", "available": False},
        ],
    }


@app.get("/api/audio/sample-pack/hd/meta")
def get_hd_sample_pack_meta():
    """可选高清音色扩展包元数据与 SHA-256 校验接口"""
    hd_gbank, hd_manifest_path = _hd_pack_paths()
    if not hd_gbank.exists():
        raise HTTPException(status_code=404, detail="guitar_hd_v2.gbank 尚未构建，请运行 data/scripts/build_hd_gbank_v2.py")
    blob = hd_gbank.read_bytes()
    man = json.loads(hd_manifest_path.read_text(encoding="utf-8")) if hd_manifest_path.exists() else {}
    return {
        "ok": True,
        "pack_id": "hd_v2",
        "pack_name": man.get("pack_name", "guitar_hd_v2.gbank"),
        "pack_version": man.get("pack_version", "2.0.0-hd"),
        "codec": man.get("codec", "IMA_ADPCM_4BIT"),
        "entry_count": man.get("entry_count", 0),
        "size_bytes": len(blob),
        "size_mb": round(len(blob) / (1024 * 1024), 2),
        "sha256": hashlib.sha256(blob).hexdigest(),
        "download_url": "/api/audio/sample-pack/hd/download",
    }


@app.get("/api/audio/sample-pack/hd/download")
def download_hd_sample_pack():
    """Android 端侧可选高清 `.gbank` 扩展包按需下载接口"""
    hd_gbank, _ = _hd_pack_paths()
    if not hd_gbank.exists():
        raise HTTPException(status_code=404, detail="guitar_hd_v2.gbank 尚未构建")
    sha = hashlib.sha256(hd_gbank.read_bytes()).hexdigest()
    return FileResponse(
        path=str(hd_gbank),
        media_type="application/octet-stream",
        filename="guitar_hd_v2.gbank",
        headers={"X-Pack-Sha256": sha},
    )


@app.post("/api/audio/stretch-pitch")
async def api_stretch_pitch(
    file: UploadFile = File(...),
    rate: float = Form(1.0),
    semitones: float = Form(0.0),
):
    raw = await file.read()
    if len(raw) > 25 * 1024 * 1024:
        raise HTTPException(status_code=400, detail="音频大小不能超过 25MB")
    try:
        out_wav, meta = audio_stretch.process_wav_bytes(raw, rate=rate, semitones=semitones)
        return {
            "ok": True,
            "meta": meta,
            "wav_base64": base64.b64encode(out_wav).decode("ascii"),
        }
    except Exception as exc:
        raise HTTPException(status_code=400, detail=f"变速变调处理失败: {exc}") from exc


@app.post("/api/audio/analyze-beats")
async def api_analyze_beats(file: UploadFile = File(...)):
    raw = await file.read()
    if len(raw) > 25 * 1024 * 1024:
        raise HTTPException(status_code=400, detail="音频大小不能超过 25MB")
    try:
        res = beat_downbeat_tracker.analyze_wav_bytes(raw)
        return {"ok": True, **res}
    except Exception as exc:
        raise HTTPException(status_code=400, detail=f"节拍与强拍分析失败: {exc}") from exc


@app.post("/api/ai/humanize-groove")
def api_humanize_groove(payload: HumanizeGrooveRequest):
    res = ai_groove_arranger.generate_humanized_groove(
        chords=payload.chords,
        bpm=payload.bpm,
        beats_per_bar=payload.beats_per_bar,
        style=payload.style,
        humanize_ms=payload.humanize_ms,
        seed=payload.seed,
    )
    return {"ok": True, **res}


@app.delete("/api/songs/{song_id}")
def delete_song(song_id: str):
    songs = read_json(CATALOG_DIR / "songs.json", [])
    new_songs = [s for s in songs if s["id"] != song_id]
    if len(new_songs) == len(songs):
        raise HTTPException(status_code=404, detail="未找到该曲谱")
    (CATALOG_DIR / "songs.json").write_text(json.dumps(new_songs, ensure_ascii=False, indent=2), encoding="utf-8")
    bundle_ver = sync_miniprogram_bundle()
    return {"ok": True, "miniprogram_bundle_version": bundle_ver, "total_songs": len(new_songs)}


@app.post("/api/telemetry/events")
def api_ingest_telemetry_events(payload: Dict[str, Any] = Body(...)):
    """最小匿名聚合遥测接收端：兼容 OpsTelemetryClient batch/events 格式，拒绝任何音频载荷。"""
    if not isinstance(payload, dict):
        raise HTTPException(status_code=400, detail="Payload must be a JSON object")
    if isinstance(payload.get("batch"), list):
        events = payload["batch"]
    elif isinstance(payload.get("events"), list):
        raw_evs = payload["events"]
        device_id = payload.get("device_id") or payload.get("session_id") or ""
        app_ver = payload.get("app_version") or "unknown"
        events = []
        for ev in raw_evs:
            if isinstance(ev, dict):
                merged = dict(ev)
                if device_id and "session_id" not in merged:
                    merged["session_id"] = device_id
                if "app_version" not in merged:
                    merged["app_version"] = app_ver
                events.append(merged)
            else:
                events.append(ev)
    elif payload.get("event_name") or payload.get("event"):
        events = [payload]
    else:
        raise HTTPException(status_code=400, detail="Expected 'batch' or 'events' array")

    try:
        accepted = _telemetry_store.ingest_events(events)
        return {"ok": True, "accepted": accepted}
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc


@app.get("/api/telemetry/summary")
def api_get_telemetry_summary():
    """仅返回匿名聚合统计计数（绝无原始音频或用户画像）。"""
    return {"ok": True, **_telemetry_store.summarize()}


class CoachRewriteFactsRequest(BaseModel):
    issue_code: str
    target_chord: str
    detected_chord: Optional[str] = None
    timing_delta_ms: int = 0
    bottleneck_bar: int = 1
    transition_key: Optional[str] = None
    prescription_minutes: int = 1


@app.post("/api/coach/rewrite-diagnosis")
def api_coach_rewrite_diagnosis(req: CoachRewriteFactsRequest):
    """L2 老师话术改写接口（严格只改写结构化事实，硬护栏禁止脱离事实编造诊断）。"""
    issue = (req.issue_code or "").strip().upper()
    chord = (req.target_chord or "").strip() or "当前和弦"
    bar_str = f"第 {req.bottleneck_bar} 小节" if req.bottleneck_bar > 0 else "该小节"
    mins = max(1, min(5, int(req.prescription_minutes)))
    pair = (req.transition_key or "").strip() or chord

    if issue in ("CHORD_MISMATCH", "MUTED_STRING"):
        det_hint = f"刚才声学特征更偏向 {req.detected_chord}，" if (req.detected_chord and req.detected_chord != chord) else ""
        headline = f"稳住左手指型，先把 {chord} 按清澈"
        body = f"{det_hint}{bar_str}换到 {chord} 时高频闷弦或泛音偏弱。把指尖垂直立于品丝内侧，逐弦轻拨检查共鸣。"
        action = f"{mins} 分钟私教处方：切至 Lv.2 或「等你模式」，用 0.75x 连续按响 {bar_str}（{pair}）3 遍再放开。"
    elif issue in ("TIMING_LATE", "SLOW_TRANSITION"):
        delta = abs(int(req.timing_delta_ms))
        headline = f"转换稍微慢了约 {delta}ms，重点练提前准备"
        body = f"你在{bar_str}切换 {pair} 延迟了约 {delta}ms，属于换指路径不熟。请在上一小节最后一拍末尾就提前抬指找位。"
        action = f"{mins} 分钟私教处方：开启 {bar_str} 的 2 小节微循环 + 0.75x 慢速，只练 {pair} 来回切换。"
    elif issue == "TIMING_EARLY":
        delta = abs(int(req.timing_delta_ms))
        headline = f"稍微抢拍了 {delta}ms，跟着鼓点稳一稳"
        body = f"你在{bar_str}切换 {chord} 略微偏早，左手反应已经足够快，只需等待强拍落下后再下扫。"
        action = f"{mins} 分钟私教处方：保留鼓与贝斯音轨，默数四拍重音跟弹{bar_str}。"
    else:
        headline = f"重点打磨{bar_str}的 {chord} 连接"
        body = f"基于你在{bar_str}的结构化练习记录：保持放松手腕，用慢速或等你模式逐个和弦过关。"
        action = f"{mins} 分钟私教处方：用等你模式稳定通过{bar_str}的 {pair}。"

    if chord.lower() not in (headline + body + action).lower():
        raise HTTPException(status_code=500, detail="Coach rewrite guardrail failed")

    return {
        "ok": True,
        "rewrite_only": True,
        "headline": headline,
        "body": body,
        "one_minute_action": action,
    }
