#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
MATRIX_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
WWW_DIR="$SCRIPT_DIR/app/src/main/assets/www"

rm -rf "$WWW_DIR"
mkdir -p "$WWW_DIR/apps/04-luban-screw/vendor" "$WWW_DIR/sdk"

for f in index.html styles.css game.js physics.js falling-physics.js level-generator.js level-pack-v1.js i18n.js levels.js; do
  cp "$MATRIX_ROOT/apps/04-luban-screw/$f" "$WWW_DIR/apps/04-luban-screw/$f"
done
cp "$MATRIX_ROOT/apps/04-luban-screw/vendor/planck.min.js" "$WWW_DIR/apps/04-luban-screw/vendor/planck.min.js"

cp "$MATRIX_ROOT/sdk/matrix-factory-sdk.js" "$WWW_DIR/sdk/matrix-factory-sdk.js"
cp "$MATRIX_ROOT/sdk/matrix-factory-sdk.css" "$WWW_DIR/sdk/matrix-factory-sdk.css"

echo "Synced offline assets to $WWW_DIR"
