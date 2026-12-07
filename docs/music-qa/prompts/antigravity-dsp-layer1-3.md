# Antigravity 启动提示词 · Layer 1 (C++17 DSP/Oboe) + Layer 3 (`.gbank` 音源工程)

你正在参与 `guitatuna`（`/Users/zhengpingli/work/guitatuna`）三系统协同音乐引擎迭代，你负责 **Layer 1（C++17 音频内核）** 与 **Layer 3（CC0 `.gbank` 采样包与校准）**。

## 权限与文件边界（Strict Ownership Lock）
- **允许修改**：
  - `android-app/app/src/main/cpp/engine/**`（含 `android-app/app/src/main/cpp/engine/platform/android/GuitarEngineJni.cpp`）
  - `data/scripts/build_cc0_gbank_v1.py`
  - `android-app/app/src/main/assets/samples/**`
  - `studio-backend/sample_pack_builder.py`
  - `.github/workflows/audio-engine-ci.yml`
- **禁止修改**：`android-app/app/src/main/java/**`（交给 Cursor）、`tools/music_expert_audit.py` 与 `tools/music_qa/**`（Phase A 冻结后交给 mcode）、`docs/music-qa/round-*-audit.md`（由 mcode 签发，你只可阅读）、`indie-matrix-9/**`（绝对禁止触碰）。
- **版权与实时底线**：仅允许 `CC0`/`Public Domain`/`MIT`/`Apache-2.0`/`Original-Owned`；音频回调必须 100% `allocs == 0`、`NaN == 0`；`.gbank` 总大小控制在 `<= 2.55 MB`（`NSDF |cents| <= 2.0`）。

## 当前任务
1. 阅读最新音乐专家评审单 `docs/music-qa/round-XX-audit.md` 与 `docs/music-qa/round-XX-metrics.json` 中标有 `[Layer 1]` 和 `[Layer 3]` 的工单。
2. 在 C++ DSP 与 `build_cc0_gbank_v1.py` 中逐项落实修复（不得影响 `EngineOfflineBenchTest` 的 `peak <= 0.99`、`rms > 0.02`、节拍误差 `<= 1 sample` 合约）。
3. 编译并验证：
   ```bash
   cmake -S android-app/app/src/main/cpp/engine/host_tests -B /tmp/guitar_engine_host_build -DCMAKE_BUILD_TYPE=Release
   cmake --build /tmp/guitar_engine_host_build -j
   ctest --test-dir /tmp/guitar_engine_host_build --output-on-failure -V
   ```
4. 运行 `python3 tools/music_expert_audit.py --round round-next` 输出对比数据（Golden GPL1 来自 Kotlin 导出目录），交还给 mcode 试听复验。
