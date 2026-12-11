#!/usr/bin/env bash
# Renders the Google Play screenshots and feature graphic (T-224) in BOTH Light (default) and
# Dark themes and copies them to artwork/store/<Play locale>/.
#
# Output per Play locale (es-ES, ca, en-US):
#   - phoneScreenshots/*.png       Light theme (default for Google Play)
#   - featureGraphic.png           Light theme (default for Google Play)
#   - phoneScreenshots_dark/*.png  Dark theme set
#   - featureGraphic_dark.png      Dark theme feature graphic
#
# Screens captured on an emulator by tools/store/emulator_capture.py (build/store-capture/device/)
# replace the renders of the same light-theme shots. Full run with an emulator:
#   tools/store/capture_store_assets.sh                          # exports the demo data
#   python3 tools/store/emulator_capture.py -s emulator-5554     # stages it, captures the screens
#   tools/store/capture_store_assets.sh                          # frames them
#
# Usage: tools/store/capture_store_assets.sh [extra Gradle arguments]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
OUT="$ROOT/build/store-capture"
OUT_DARK="$ROOT/build/store-capture-dark"
DEVICE="$OUT/device"
DEVICE_DARK="$OUT_DARK/device"

# 1. Light theme (default)
rm -rf "$OUT"/es "$OUT"/ca "$OUT"/en "$OUT"/raw "$OUT"/demo "$OUT"/video
cd "$ROOT"
if [ -d "$DEVICE" ]; then
    echo "Using light emulator screens from $DEVICE"
    export CALMA_STORE_DEVICE_SHOTS="$DEVICE"
else
    unset CALMA_STORE_DEVICE_SHOTS || true
fi
# --rerun: the output directory is not a task input, so Gradle would otherwise call it up to date.
CALMA_STORE_DARK_THEME=0 CALMA_STORE_CAPTURE="$OUT" CALMA_REPO_ROOT="$ROOT" \
    ./gradlew testPlayDebugUnitTest --rerun --max-workers=2 \
    --tests 'org.calmaphone.app.store.StoreListingCapture*' "$@"

for pair in es:es-ES ca:ca en:en-US; do
    lang="${pair%%:*}"
    play="${pair#*:}"
    dest="$ROOT/artwork/store/$play"
    rm -rf "$dest/phoneScreenshots"
    mkdir -p "$dest/phoneScreenshots"
    cp "$OUT/$lang/phoneScreenshots/"*.png "$dest/phoneScreenshots/"
    cp "$OUT/$lang/featureGraphic.png" "$dest/featureGraphic.png"
done

# 2. Dark theme
rm -rf "$OUT_DARK"/es "$OUT_DARK"/ca "$OUT_DARK"/en "$OUT_DARK"/raw "$OUT_DARK"/demo "$OUT_DARK"/video
if [ -d "$DEVICE_DARK" ]; then
    echo "Using dark emulator screens from $DEVICE_DARK"
    export CALMA_STORE_DEVICE_SHOTS="$DEVICE_DARK"
else
    unset CALMA_STORE_DEVICE_SHOTS || true
fi
CALMA_STORE_DARK_THEME=1 CALMA_STORE_CAPTURE="$OUT_DARK" CALMA_REPO_ROOT="$ROOT" \
    ./gradlew testPlayDebugUnitTest --rerun --max-workers=2 \
    --tests 'org.calmaphone.app.store.StoreListingCapture*' "$@"

for pair in es:es-ES ca:ca en:en-US; do
    lang="${pair%%:*}"
    play="${pair#*:}"
    dest="$ROOT/artwork/store/$play"
    rm -rf "$dest/phoneScreenshots_dark"
    mkdir -p "$dest/phoneScreenshots_dark"
    cp "$OUT_DARK/$lang/phoneScreenshots/"*.png "$dest/phoneScreenshots_dark/"
    cp "$OUT_DARK/$lang/featureGraphic.png" "$dest/featureGraphic_dark.png"
done

echo "Store assets (light default + dark): $ROOT/artwork/store/"
echo "Raw screens (light): $OUT/raw/"
echo "Raw screens (dark):  $OUT_DARK/raw/"
