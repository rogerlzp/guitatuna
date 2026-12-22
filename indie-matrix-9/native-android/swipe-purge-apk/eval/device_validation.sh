#!/usr/bin/env bash
set -euo pipefail

# SwipePurge real-device validation helper (PENDING_DEVICE_VALIDATION).
# Usage:
#   bash eval/device_validation.sh preflight
#   bash eval/device_validation.sh install [path/to/app-debug.apk]
#   bash eval/device_validation.sh db-inspect
#   bash eval/device_validation.sh perf-snapshot [output_dir]
#   bash eval/device_validation.sh perm-guide

PKG="com.indiematrix.swipepurge"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
APP_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
EXPECTED_MODEL_SHA="bbbb4c51a55a53905af1daec995ca1aae355046f8839bb8c9f5ce9271394bc40"

require_adb() {
  if ! command -v adb >/dev/null 2>&1; then
    echo "ERROR: adb not found in PATH" >&2
    exit 1
  fi
  local count
  count=$(adb devices | awk 'NR>1 && $2=="device" {c++} END {print c+0}')
  if [ "$count" -lt 1 ]; then
    echo "ERROR: No authorized Android device connected (check adb devices)." >&2
    exit 1
  fi
}

cmd_preflight() {
  echo "=== Local Model Asset SHA-256 ==="
  local model="$APP_ROOT/app/src/main/assets/mobilenet_v3_small.tflite"
  test -s "$model" || { echo "ERROR: model missing: $model" >&2; exit 1; }
  local actual_sha
  if command -v sha256sum >/dev/null 2>&1; then
    actual_sha=$(sha256sum "$model" | awk '{print $1}')
  else
    actual_sha=$(shasum -a 256 "$model" | awk '{print $1}')
  fi
  echo "model_sha256=$actual_sha"
  if [ "$actual_sha" != "$EXPECTED_MODEL_SHA" ]; then
    echo "ERROR: model SHA mismatch (expected $EXPECTED_MODEL_SHA)" >&2
    exit 1
  fi

  require_adb
  echo "=== Connected Device Info ==="
  adb devices -l
  echo "model=$(adb shell getprop ro.product.model | tr -d '\r')"
  echo "brand=$(adb shell getprop ro.product.brand | tr -d '\r')"
  echo "android_release=$(adb shell getprop ro.build.version.release | tr -d '\r')"
  echo "sdk_int=$(adb shell getprop ro.build.version.sdk | tr -d '\r')"
  echo "abi=$(adb shell getprop ro.product.cpu.abi | tr -d '\r')"
  adb shell cat /proc/meminfo | head -n 3 | tr -d '\r'
  echo "PREFLIGHT_OK"
}

cmd_install() {
  require_adb
  local apk="${1:-$APP_ROOT/app/build/outputs/apk/debug/app-debug.apk}"
  test -f "$apk" || { echo "ERROR: APK not found: $apk" >&2; exit 1; }
  echo "Installing $apk ..."
  adb install -r "$apk"

  echo "=== Verifying Zero Network Permissions on Installed Package ==="
  local dump
  dump=$(adb shell dumpsys package "$PKG")
  if echo "$dump" | grep -qE "android\.permission\.(INTERNET|ACCESS_NETWORK_STATE)"; then
    echo "ERROR: Forbidden network permission detected in installed package!" >&2
    exit 1
  fi
  echo "$dump" | grep -E "READ_MEDIA_|READ_EXTERNAL_STORAGE|POST_NOTIFICATIONS" | head -n 20 || true
  echo "INSTALL_AND_PERM_AUDIT_OK"
}

cmd_db_inspect() {
  require_adb
  echo "=== Room DB Inspection (debug build via run-as) ==="
  local tmp_db
  tmp_db="$(mktemp /tmp/swipepurge_db_XXXXXX.db)"
  trap 'rm -f "$tmp_db"' RETURN
  if ! adb exec-out run-as "$PKG" cat databases/swipepurge_media_index.db > "$tmp_db" 2>/dev/null; then
    echo "ERROR: Could not read DB via run-as (requires debuggable build & existing DB)." >&2
    exit 1
  fi
  python3 - "$tmp_db" <<'PY'
import sqlite3, sys
conn = sqlite3.connect(sys.argv[1])
uv = conn.execute("PRAGMA user_version").fetchone()[0]
print(f"sqlite_user_version={uv} (expect Room v7)")
for tbl, cnt in conn.execute("SELECT name, 0 FROM sqlite_master WHERE type='table'").fetchall():
    if tbl in ("media_index", "deep_index_cursor"):
        n = conn.execute(f"SELECT COUNT(*) FROM {tbl}").fetchone()[0]
        print(f"table={tbl} count={n}")
print("status_breakdown:", conn.execute("SELECT status, COUNT(*) FROM media_index GROUP BY status").fetchall())
print("ocr_shield_breakdown:", conn.execute("SELECT ocrShieldState, COUNT(*) FROM media_index GROUP BY ocrShieldState").fetchall())
print("deep_index_cursor_rows:", conn.execute(
    "SELECT mediaType, permissionScope, scanGeneration, passCompleted, highWaterDateAddedSec, highWaterMediaId, deltaInProgress, scannedInCurrentPass FROM deep_index_cursor"
).fetchall())
PY
}

cmd_perf_snapshot() {
  require_adb
  local ts out_dir
  ts="$(date +%Y%m%d_%H%M%S)"
  out_dir="${1:-/tmp/swipepurge-device-val-$ts}"
  mkdir -p "$out_dir"
  echo "Saving snapshots to $out_dir ..."
  adb shell dumpsys meminfo "$PKG" > "$out_dir/meminfo.txt" 2>&1 || true
  adb shell dumpsys thermalservice > "$out_dir/thermal.txt" 2>&1 || true
  adb shell dumpsys jobscheduler | grep -A 15 "$PKG" > "$out_dir/workmanager_jobs.txt" 2>&1 || true
  adb logcat -d -t 500 > "$out_dir/logcat_tail.txt" 2>&1 || true
  grep -nE "FATAL EXCEPTION|AndroidRuntime|SwipePurge|LiteRT|tflite|MediaDeepIndex" "$out_dir/logcat_tail.txt" > "$out_dir/logcat_filtered.txt" || true
  echo "Snapshot complete:"
  ls -lh "$out_dir"
}

cmd_perm_guide() {
  cat <<EOF
=== SwipePurge Android 13/14 Permission & E2E Guide ===
Package: $PKG

1. Reset all permissions (fresh onboarding test):
   adb shell pm clear $PKG

2. Revoke specific permissions to verify 7-state GalleryAccessMode:
   adb shell pm revoke $PKG android.permission.READ_MEDIA_IMAGES
   adb shell pm revoke $PKG android.permission.READ_MEDIA_VIDEO
   adb shell pm revoke $PKG android.permission.READ_MEDIA_VISUAL_USER_SELECTED

3. Android 14 Partial Selection & ON_RESUME refresh (R-05 P2):
   - Choose "Select photos and videos", pick 5 items, launch real gallery scan.
   - Background app -> Settings -> Apps -> SwipePurge -> Permissions -> Photos and videos -> Select more items (add 3 older photos).
   - Return to app (ON_RESUME): verify app resets cursor and discovers newly selected older items automatically without needing grant-boolean change.

4. Hybrid Permission (FULL_IMAGES_PARTIAL_VIDEOS / FULL_VIDEOS_PARTIAL_IMAGES):
   - Grant full images + partial selected videos (or vice versa) on API 34.
   - Confirm dashboard pill & About dialog accurately display hybrid scope (never collapsing to FULL_ALL or IMAGES_ONLY).

5. Safe Trash E2E (createTrashRequest, API 30+):
   - Move 1 test photo to in-app trash -> Trigger SAFE_TRASH_30D.
   - Confirm system trash confirmation dialog appears -> Approve -> Verify photo appears in system Gallery "Recently deleted" / Trash and can be restored.

6. Upgrade Test (v4/v6 -> v7 lossless migration):
   - Install older build with KEPT/FAVORITE/TRASHED decisions & manual OCR locks.
   - Install new build with: bash eval/device_validation.sh install <new.apk>
   - Verify with: bash eval/device_validation.sh db-inspect (expect sqlite_user_version=7 and all decisions intact).
EOF
}

case "${1:-}" in
  preflight) cmd_preflight ;;
  install) shift; cmd_install "${1:-}" ;;
  db-inspect) cmd_db_inspect ;;
  perf-snapshot) shift; cmd_perf_snapshot "${1:-}" ;;
  perm-guide) cmd_perm_guide ;;
  *)
    echo "Usage: $0 {preflight|install [apk]|db-inspect|perf-snapshot [out_dir]|perm-guide}" >&2
    exit 1
    ;;
esac
