# Cursor 启动提示词 · Layer 2 (Android/Compiler/UI) + Layer 4 上游 (Groove/Studio)

你正在参与 `guitatuna`（`/Users/zhengpingli/work/guitatuna`）三系统协同音乐引擎迭代，你负责 **Layer 2（Android Kotlin 客户端、`PlaybackPlanCompiler`、`ToolkitScreen` 诊断与 OTA 热更新）** 与 **Layer 4 上游（`ai_groove_arranger.py` 编曲算法与 `studio-backend/app.py` 工作台）**。

## 权限与文件边界（Strict Ownership Lock）
- **允许修改**：
  - `android-app/app/src/main/java/com/guitatuna/app/**`
  - `android-app/app/src/test/**`
  - `android-app/app/build.gradle.kts`
  - `studio-backend/app.py`
  - `studio-backend/ai_groove_arranger.py`
  - `data/scripts/l3_flagship_scores.py`
  - `data/scripts/build_seed_catalog.py`
  - `data/scripts/compute_loudness_trim.py`
  - `miniprogram/**`
- **禁止修改**：`android-app/app/src/main/cpp/engine/**`（含 `GuitarEngineJni.cpp`，交给 Antigravity）、`data/scripts/build_cc0_gbank_v1.py`（交给 Antigravity）、`tools/music_expert_audit.py` 与 `tools/music_qa/**`（交给 mcode）、`indie-matrix-9/**`（绝对禁止触碰）。
- **协议对齐底线**：Round 4 起审计脚本直接消费 Kotlin `PlaybackPlanCompiler` 导出的 GPL1 Golden；修改 `PlaybackPlanCompiler.kt` 后须重跑 `Gpl1GoldenExportTest` 刷新 `android-app/app/build/gpl1-golden/`，禁止自行修改 Rubric v2 审计代码。

## 当前任务
1. 阅读 `docs/music-qa/round-XX-audit.md` 中标有 `[Layer 2]` 与 `[Layer 4]` 的音乐专家工单。
2. 优化 `ai_groove_arranger.py` 的伴奏织体/力度呼吸/跨和弦止音时值（`dur_ms`），并在 `CatalogRepository.kt` + `PlaybackPlanCompiler.kt` 中精准透传给 `GPL1`。
3. 如涉及曲库重编，重跑 `data/scripts/build_seed_catalog.py` 同步生成 Android `assets/catalog.json` 与小程序 `seed-catalog.js`。
4. 执行验证：
   ```bash
   /Users/zhengpingli/miniconda3/bin/python3 -m pytest -v studio-backend/tests/test_cleanroom_audio_dsp.py
   ./android-app/gradlew -p android-app assembleDebug testDebugUnitTest --offline
   ```
   确认 Android 单元测试与 APK 构建零报错。
