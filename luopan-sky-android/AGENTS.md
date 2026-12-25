# AGENTS.md — `luopan-sky-android` Engineering & Review Contract

Any AI coding assistant or reviewer operating on `luopan-sky-android` must obey every rule in this file.

## 1. Directory & Module Isolation
- **Allowed write scope**: `luopan-sky-android/`, `releases/luopan-sky/`, and `docs/luopan/sky-beta/`.
- **Do NOT modify**: `luopan-web/`, `android-app/`, or `luopan-core/`.
- Do NOT run `git` commands blindly without checking host tooling; verify builds via Gradle instead.

## 2. Copywriting & Privacy Redlines
- **Zero forbidden words** across `luopan-sky-android/app/src` (comments, UI strings, identifiers, tests):
  `罗盘|风水|吉|凶|达标|健康|助眠|补钙|维生素`
  (If unit tests assert the exclusion of forbidden words, construct test probe strings with Unicode escapes `\uXXXX` so source-tree regex checks stay at 0 hits.)
- **Mandatory fixed disclaimer** on every result screen, whole-house summary screen, exported PNG, and desensitized export JSON:
  `估算结果，非 GB 50180 日照分析，不构成规划、交易或法律依据。`
- **Offline-first privacy**:
  - Photo stitching, skyline segmentation, barometer floor estimation, and cross-window drift checks all run 100% locally offline.
  - Stored coordinates are rounded to `0.01°`; exported images redact to city label or `0.1°`.
  - Any optional AI summary export (`buildDesensitizedHouseAiJson`) must contain ONLY city, floor, room labels, directions, durations, and blockers — never coordinates, photos, or exact addresses.
- Keep `CAPTURE_SCHEMA = "luopan.sky.capture/1"` backward-compatible with v0.1/v0.2 `capture.json` files (parse new fields with `optString(..., "")`).

## 3. Navigation, 2-Tab Shell & `BackHandler` Contract
- Root post-consent view uses a Material 3 2-Tab bottom `NavigationBar`: Tab 1 `测日照` (`CaptureScreen`) and Tab 2 `看房档案` (`ProjectListScreen`).
- Secondary views (`Result`, `HouseSummary`, `SetupManual`) push/pop cleanly on `detailStack` above the tabs with a visible `← 返回` button outside collapsed drawers.
- Every screen and tab handles Android system back (`androidx.activity.compose.BackHandler`):
  - `ResultScreen` / `HouseSummaryScreen` / `SetupScreen`: close active calibration/dialog first, otherwise pop `detailStack`.
  - `ProjectListScreen` (Tab 2): return to Tab 1 (`测日照`).
  - `CaptureScreen` (Tab 1): ignore while `computing`; prompt discard confirmation when `photoCount > 0 || sightingPoints.isNotEmpty()`; require double-back within 2s at idle root to call `activity.finish()`.

## 4. Physics, CameraX, Sensors & Compose Lifecycle Rules
- **Magnetic calibration math**: Always call `anchorFromMagneticRelative(..., yaw0GameDeg, ...)` so `gameForwardDirs` are rotated into the `-yaw0GameDeg` panorama frame before comparing with `absForwardDirs`. Never pass raw `gameR` forward vectors into `anchorFromMagnetic` when `yaw0GameDeg != 0`.
- **Indoor-window measurement physics**:
  - Support both `瞄楼顶` (crosshair electronic clinometer reading outdoor true azimuth & elevation directly through glass or at night) and `拍窗外` (daytime贴窗拍室外天空/楼顶).
  - Never treat outer `skyBand == null` window-frame/curtain borders or interior ceilings `< 28°` as exterior blockages, and extrapolate partial-FOV edges via `fillUnmeasuredSkylineEdges` so morning/afternoon outside a single shot is not blocked as a 60° wall.
- `CaptureScreen` works natively in portrait (no forced landscape lock) and computes orientation-aware FOV in both `CaptureScreen` (`orientedFov`) and `ProjectStore.loadPhotoPixelsForStitching` based on width vs height.
- Always wrap `CaptureScreen` in `key(setup.sessionNonce)` inside `SkyAppNav` when looping across multiple windows in the same home so `CaptureController`, `GuidedTargetTracker`, and `sessionProjectId` start clean.
- Always track a `disposed` flag for `ProcessCameraProvider.getInstance()` listeners, remove any `zoomState` `LiveData` observer on dispose, and call `provider.unbindAll()` in `DisposableEffect.onDispose`.
- In `CaptureScreen.takePhoto`, always delete temporary files `tmp` in a `finally` block.
- In `ResultScreen`'s `InteractivePanoCanvas`, wrap `panoBitmap.asImageBitmap()` in `remember(panoBitmap)` and call `panoBitmap?.recycle()` in `DisposableEffect(panoBitmap)`.
- Heavy stitching, TFLite inference, sun recomputation, and file I/O must run on `Dispatchers.Default` / `Dispatchers.IO`, never on the Compose main thread.

## 5. Required Verification Gates Before Shipping
1. Unit tests & debug APK build:
   ```bash
   cd luopan-sky-android && ./gradlew :app:testDebugUnitTest :app:assembleDebug --no-daemon --console=plain
   ```
   Must report 0 failures, 0 errors, 0 skipped.
2. Forbidden-word check:
   ```bash
   grep -rnE "罗盘|风水|吉|凶|达标|健康|助眠|补钙|维生素" luopan-sky-android/app/src || echo "ZERO_FORBIDDEN_HITS"
   ```
   Must output `ZERO_FORBIDDEN_HITS`.
3. APK payload verification: confirm `assets/sky_seg_cityscapes_uint8.tflite` and `lib/*/libtensorflowlite_jni.so` are packaged cleanly.
