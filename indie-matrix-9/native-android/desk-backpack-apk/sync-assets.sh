#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
MATRIX_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
WWW_DIR="$SCRIPT_DIR/app/src/main/assets/www"

rm -rf "$WWW_DIR"
mkdir -p "$WWW_DIR/apps/06-desk-backpack" "$WWW_DIR/sdk"

for f in index.html styles.css catalog.js sim-engine.js diagnostics.js weapons.js game.js; do
  cp "$MATRIX_ROOT/apps/06-desk-backpack/$f" "$WWW_DIR/apps/06-desk-backpack/$f"
done

cp "$MATRIX_ROOT/sdk/matrix-factory-sdk.js" "$WWW_DIR/sdk/matrix-factory-sdk.js"
cp "$MATRIX_ROOT/sdk/matrix-factory-sdk.css" "$WWW_DIR/sdk/matrix-factory-sdk.css"

echo "Synced offline assets to $WWW_DIR"
