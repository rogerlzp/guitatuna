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
import json
import sys
import time
from pathlib import Path
from typing import Optional

from fastapi import FastAPI, File, Form, HTTPException, UploadFile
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

import ai_transcriber  # noqa: E402
import build_seed_catalog  # noqa: E402
import gp_parser  # noqa: E402
import score_importer  # noqa: E402
import stem_separator  # noqa: E402

app = FastAPI(title="GuitaTuna Tab Studio & AI Transcriber API", version="1.0.0")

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


@app.get("/", response_class=HTMLResponse)
def serve_studio_ui():
    index_file = STATIC_DIR / "index.html"
    if not index_file.exists():
        return HTMLResponse("<h1>Studio UI initializing...</h1>")
    return FileResponse(index_file)


@app.get("/api/catalog")
def get_full_catalog():
    """供后台工作台与微信小程序热同步曲库调用"""
    return {
        "tunings": read_json(CATALOG_DIR / "tunings.json", []),
        "chords": read_json(CATALOG_DIR / "chords.json", []),
        "songs": read_json(CATALOG_DIR / "songs.json", []),
        "raw_manifest": read_json(RAW_DIR / "manifest.json", {"items": []}),
    }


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
    return result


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
        return result
    except Exception as exc:
        raise HTTPException(status_code=500, detail=f"AI 音频解析失败: {exc}") from exc


@app.post("/api/import/text")
def import_web_text_tab(req: TextTabImportRequest):
    """将网上复制的『上行和弦+下行歌词』纯文本谱或 ChordPro 一键解析为结构化谱面"""
    if not req.raw_text.strip():
        raise HTTPException(status_code=400, detail="粘贴内容不能为空")
    return score_importer.parse_web_text_tab(req.raw_text, req.title, req.artist)


@app.post("/api/import/musicxml")
async def import_musicxml_file(score_file: UploadFile = File(...)):
    """导入标准 MusicXML (.xml / .mxl) 乐谱并自动换算吉他指板六线谱与和声"""
    raw = await score_file.read()
    if not raw:
        raise HTTPException(status_code=400, detail="上传乐谱为空")
    try:
        return score_importer.parse_musicxml_bytes(raw, score_file.filename or "score.xml")
    except Exception as exc:
        raise HTTPException(status_code=500, detail=f"MusicXML 解析失败: {exc}") from exc


@app.post("/api/import/gp")
async def import_guitar_pro_file(gp_file: UploadFile = File(...)):
    """导入原生 Guitar Pro (.gp3 / .gp4 / .gp5) 二进制乐谱，提取多音轨与推弦/滑音/击勾弦技法"""
    raw = await gp_file.read()
    if not raw:
        raise HTTPException(status_code=400, detail="上传 GP 文件为空")
    try:
        return gp_parser.parse_gp_bytes(raw, gp_file.filename or "score.gp5")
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

    tab_measures = payload.tab_measures
    if not tab_measures:
        # 若用户只编辑了 ChordPro，自动生成基础分解小节兜底
        default_chords = payload.chords or ["C", "G", "Am", "Fmaj7"]
        tab_measures = [
            {
                "events": [
                    {"bar": idx + 1, "beat": 1, "dur": 2, "notes": [{"string": 5, "fret": 3}, {"string": 2, "fret": 1}], "chord": ch, "lyric": ""},
                    {"bar": idx + 1, "beat": 3, "dur": 2, "notes": [{"string": 3, "fret": 0}, {"string": 1, "fret": 0}], "chord": None, "lyric": ""},
                ]
            }
            for idx, ch in enumerate(default_chords[:8])
        ]

    simp_map = {
        c["symbol"]: c["simplified_to"]
        for c in chords_dict
        if c["instrument"] == payload.instrument and c.get("simplified_to")
    }
    has_barre = any(c in simp_map for c in payload.chords)
    simplified_chords = [simp_map.get(c, c) for c in payload.chords]

    derived = build_seed_catalog.generate_stems_and_sync(
        tab_measures, payload.bpm, payload.beats_per_bar, tuning_midis
    )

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
        **derived,
    }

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
        "song": song_record,
        "miniprogram_bundle_version": bundle_ver,
        "total_songs": len(songs),
    }


@app.delete("/api/songs/{song_id}")
def delete_song(song_id: str):
    songs = read_json(CATALOG_DIR / "songs.json", [])
    new_songs = [s for s in songs if s["id"] != song_id]
    if len(new_songs) == len(songs):
        raise HTTPException(status_code=404, detail="未找到该曲谱")
    (CATALOG_DIR / "songs.json").write_text(json.dumps(new_songs, ensure_ascii=False, indent=2), encoding="utf-8")
    bundle_ver = sync_miniprogram_bundle()
    return {"ok": True, "miniprogram_bundle_version": bundle_ver, "total_songs": len(new_songs)}
