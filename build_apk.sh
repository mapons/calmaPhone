#!/usr/bin/env bash

# ==============================================================================
# Calma Launcher - APK build script
#
# Wraps ./gradlew so the everyday build is one command with readable output:
#   ./build_apk.sh                 # deviceOwner (kiosk) debug APK
#   ./build_apk.sh -t release      # deviceOwner release APK (needs release.keystore)
#   ./build_apk.sh -f play -t release   # the Play build as an APK (for a device check;
#                                       # Google Play itself takes ./gradlew bundlePlayRelease)
#   ./build_apk.sh --clean --test  # clean build + unit tests before assembling
#
# Prints the absolute path of the produced APK on the last line, so it can be
# consumed by other scripts:  APK=$(./build_apk.sh -q -t debug)
# ==============================================================================

set -euo pipefail

CYAN='\033[0;36m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
NC='\033[0m'

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$PROJECT_DIR"

BUILD_TYPE="debug"
FLAVOR="deviceOwner"
DO_CLEAN=0
RUN_TESTS=0
RUN_LINT=0
QUIET=0
GRADLE_EXTRA=()

usage() {
    cat <<'USAGE'
Usage: ./build_apk.sh [options] [-- <extra gradle args>]

Options:
  -t, --type <debug|release>  Build type to assemble (default: debug)
  -f, --flavor <deviceOwner|play>
                              Distribution (default: deviceOwner). "play" is what Google Play
                              ships: no OTA, no SMS, no INTERNET. Upload the AAB from
                              ./gradlew bundlePlayRelease, not this APK.
  -c, --clean                 Run `gradlew clean` first
      --test                  Run unit tests (test<Flavor>DebugUnitTest) before assembling
      --lint                  Run lint<Flavor>Debug before assembling
  -q, --quiet                 Only print the resulting APK path (for scripting)
  -h, --help                  Show this help

Notes:
  * A release build requires RELEASE_STORE_FILE and friends in local.properties.
    Without them the build fails on purpose; pass
    `-- -PallowDebugSignedRelease` only to check that the project compiles,
    never to produce an APK for a real device.
  * Output: app/build/outputs/apk/<flavor>/<type>/app-<flavor>-<type>.apk
USAGE
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        -t|--type)
            [[ $# -ge 2 ]] || { echo -e "${RED}[ERROR] --type needs a value (debug|release).${NC}" >&2; exit 2; }
            BUILD_TYPE="$2"
            shift 2
            ;;
        -f|--flavor)
            [[ $# -ge 2 ]] || { echo -e "${RED}[ERROR] --flavor needs a value (deviceOwner|play).${NC}" >&2; exit 2; }
            FLAVOR="$2"
            shift 2
            ;;
        -c|--clean)  DO_CLEAN=1; shift ;;
        --test|--tests) RUN_TESTS=1; shift ;;
        --lint)      RUN_LINT=1; shift ;;
        -q|--quiet)  QUIET=1; shift ;;
        -h|--help)   usage; exit 0 ;;
        --)          shift; GRADLE_EXTRA=("$@"); break ;;
        *)
            echo -e "${RED}[ERROR] Unknown option: $1${NC}" >&2
            usage >&2
            exit 2
            ;;
    esac
done

case "$BUILD_TYPE" in
    debug|release) ;;
    *)
        echo -e "${RED}[ERROR] Invalid build type '$BUILD_TYPE' (expected debug or release).${NC}" >&2
        exit 2
        ;;
esac

case "$FLAVOR" in
    deviceOwner|play) ;;
    *)
        echo -e "${RED}[ERROR] Invalid flavor '$FLAVOR' (expected deviceOwner or play).${NC}" >&2
        exit 2
        ;;
esac

# Everything but the final APK path goes to stderr in quiet mode, so that
# `APK=$(./build_apk.sh -q)` captures only the path.
log() {
    [[ $QUIET -eq 1 ]] && return 0
    echo -e "$@"
}

if [[ ! -x ./gradlew ]]; then
    echo -e "${RED}[ERROR] ./gradlew not found or not executable in $PROJECT_DIR.${NC}" >&2
    exit 1
fi

GRADLE_OUT=/dev/stdout
[[ $QUIET -eq 1 ]] && GRADLE_OUT=/dev/null

# Capitalized names for the Gradle task (assembleDeviceOwnerDebug / assemblePlayRelease).
VARIANT="$(tr '[:lower:]' '[:upper:]' <<< "${BUILD_TYPE:0:1}")${BUILD_TYPE:1}"
FLAVOR_CAP="$(tr '[:lower:]' '[:upper:]' <<< "${FLAVOR:0:1}")${FLAVOR:1}"
APK_PATH="$PROJECT_DIR/app/build/outputs/apk/$FLAVOR/$BUILD_TYPE/app-$FLAVOR-$BUILD_TYPE.apk"

log "${CYAN}======================================================${NC}"
log "${CYAN}  Calma Launcher - building $FLAVOR $BUILD_TYPE APK${NC}"
log "${CYAN}======================================================${NC}"

START_TS=$SECONDS

if [[ $DO_CLEAN -eq 1 ]]; then
    log "${YELLOW}[clean] ./gradlew clean${NC}"
    ./gradlew clean >"$GRADLE_OUT"
fi

if [[ $RUN_TESTS -eq 1 ]]; then
    log "${YELLOW}[test] ./gradlew test${FLAVOR_CAP}DebugUnitTest${NC}"
    ./gradlew "test${FLAVOR_CAP}DebugUnitTest" >"$GRADLE_OUT"
fi

if [[ $RUN_LINT -eq 1 ]]; then
    log "${YELLOW}[lint] ./gradlew lint${FLAVOR_CAP}Debug${NC}"
    ./gradlew "lint${FLAVOR_CAP}Debug" >"$GRADLE_OUT"
fi

log "${YELLOW}[build] ./gradlew assemble$FLAVOR_CAP$VARIANT ${GRADLE_EXTRA[*]-}${NC}"
./gradlew "assemble$FLAVOR_CAP$VARIANT" ${GRADLE_EXTRA[@]+"${GRADLE_EXTRA[@]}"} >"$GRADLE_OUT"

if [[ ! -f "$APK_PATH" ]]; then
    echo -e "${RED}[ERROR] Gradle finished but the APK is missing: $APK_PATH${NC}" >&2
    exit 1
fi

ELAPSED=$((SECONDS - START_TS))
SIZE="$(du -h "$APK_PATH" | cut -f1)"

# versionName/versionCode as recorded by AGP next to the APK.
METADATA="$PROJECT_DIR/app/build/outputs/apk/$FLAVOR/$BUILD_TYPE/output-metadata.json"
VERSION_INFO=""
V_NAME="unknown"
if [[ -f "$METADATA" ]]; then
    V_NAME="$(grep -o '"versionName"[[:space:]]*:[[:space:]]*"[^"]*"' "$METADATA" | head -1 | sed 's/.*"\([^"]*\)"$/\1/')"
    V_CODE="$(grep -o '"versionCode"[[:space:]]*:[[:space:]]*[0-9]*' "$METADATA" | head -1 | grep -o '[0-9]*$')"
    [[ -n "${V_NAME:-}" ]] && VERSION_INFO="  version: $V_NAME (code $V_CODE)"
fi

# T-131: on release builds, archive mapping.txt so stack traces can be de-obfuscated later.
MAPPING_LOG=""
if [[ "$BUILD_TYPE" == "release" ]]; then
    MAPPING_SRC="$PROJECT_DIR/app/build/outputs/mapping/${FLAVOR}Release/mapping.txt"
    if [[ ! -f "$MAPPING_SRC" ]]; then
        MAPPING_SRC="$(find "$PROJECT_DIR/app/build/outputs/mapping" -type f -name "mapping.txt" 2>/dev/null | head -1 || true)"
    fi
    if [[ -n "${MAPPING_SRC:-}" && -f "$MAPPING_SRC" ]]; then
        MAPPING_DIR="$PROJECT_DIR/artifacts/mapping"
        mkdir -p "$MAPPING_DIR"
        MAPPING_DEST="$MAPPING_DIR/${V_NAME:-unknown}-${FLAVOR}-mapping.txt"
        cp "$MAPPING_SRC" "$MAPPING_DEST"
        MAPPING_LOG="  mapping: $MAPPING_DEST"
    fi
fi

log ""
log "${GREEN}[OK] Build finished in ${ELAPSED}s${NC}"
log "${GREEN}  APK:  $APK_PATH${NC}"
log "${GREEN}  size: $SIZE$VERSION_INFO${NC}"
[[ -n "$MAPPING_LOG" ]] && log "${GREEN}$MAPPING_LOG${NC}"
log ""
log "${CYAN}Install it with:  ./deploy_apk.sh -f $FLAVOR -t $BUILD_TYPE${NC}"

# Last line: the APK path, always on stdout, so callers can capture it.
echo "$APK_PATH"
