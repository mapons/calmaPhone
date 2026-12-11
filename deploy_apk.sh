#!/usr/bin/env bash

# ==============================================================================
# CalmaPhone - APK deployment script (ADB over USB or Wi-Fi)
#
#   ./deploy_apk.sh                          # USB, debug APK, builds it if missing
#   ./deploy_apk.sh --ip 192.168.1.50        # connect over Wi-Fi and install
#   ./deploy_apk.sh --wireless               # switch the USB device to Wi-Fi, then install
#   ./deploy_apk.sh --pair 192.168.1.50:41234 --code 123456   # Android 11+ pairing
#
# This script only installs and launches the app. Device Owner provisioning
# stays in install_device_owner.sh.
# ==============================================================================

set -euo pipefail

CYAN='\033[0;36m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
NC='\033[0m'

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$PROJECT_DIR"

# Package and entry point, read from the Gradle config so a rename cannot silently
# break this script; the literals are only a fallback.
PACKAGE="$(grep -oE 'applicationId[[:space:]]*=[[:space:]]*"[^"]+"' app/build.gradle.kts 2>/dev/null | head -1 | sed 's/.*"\(.*\)"/\1/')"
PACKAGE="${PACKAGE:-org.calmaphone.app}"
MAIN_ACTIVITY=".MainActivity"

BUILD_TYPE="debug"
FLAVOR="deviceOwner"
APK_PATH=""
SERIAL=""
IP_TARGET=""
PAIR_TARGET=""
PAIR_CODE=""
GO_WIRELESS=0
FORCE_BUILD=0
NO_BUILD=0
GRANT_PERMS=1
LAUNCH_APP=1
UNINSTALL_FIRST=0
DEFAULT_ADB_PORT=5555

usage() {
    cat <<'USAGE'
Usage: ./deploy_apk.sh [options]

Target selection (default: the single USB device connected):
  -s, --serial <id>       Install on this ADB serial (see `adb devices`)
      --ip <host[:port]>  Connect to a device already listening over TCP/IP
                          (port defaults to 5555) and install on it
      --wireless          Take the USB device, switch it to TCP/IP mode,
                          read its Wi-Fi IP and continue over the network
      --pair <host:port>  Android 11+ wireless pairing before connecting
                          (use the address shown under Wireless debugging)
      --code <code>       Six-digit pairing code that goes with --pair
      --port <port>       Port used by --wireless / --ip (default 5555)

APK selection:
  -t, --type <debug|release>  Build type to install (default: debug)
  -f, --flavor <deviceOwner|play>
                              Distribution to install (default: deviceOwner, the kiosk build)
  -a, --apk <path>            Install this APK file instead
  -b, --build                 Rebuild before installing, even if the APK exists
      --no-build              Never build; fail if the APK is missing

After install:
      --no-grant       Do not pre-grant runtime permissions (skips `install -g`)
      --no-launch      Install only, do not start the app
      --uninstall      Uninstall the app first (wipes DataStore settings and PIN)
  -h, --help           Show this help

Examples:
  ./deploy_apk.sh -b                       Rebuild the debug APK and install over USB
  ./deploy_apk.sh --wireless --no-launch   Unplug-friendly install, app not started
  ./deploy_apk.sh --ip 192.168.1.50 -t release
USAGE
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        -s|--serial)
            [[ $# -ge 2 ]] || { echo -e "${RED}[ERROR] --serial needs a value.${NC}" >&2; exit 2; }
            SERIAL="$2"; shift 2 ;;
        --ip)
            [[ $# -ge 2 ]] || { echo -e "${RED}[ERROR] --ip needs an address.${NC}" >&2; exit 2; }
            IP_TARGET="$2"; shift 2 ;;
        --pair)
            [[ $# -ge 2 ]] || { echo -e "${RED}[ERROR] --pair needs host:port.${NC}" >&2; exit 2; }
            PAIR_TARGET="$2"; shift 2 ;;
        --code)
            [[ $# -ge 2 ]] || { echo -e "${RED}[ERROR] --code needs the pairing code.${NC}" >&2; exit 2; }
            PAIR_CODE="$2"; shift 2 ;;
        --port)
            [[ $# -ge 2 ]] || { echo -e "${RED}[ERROR] --port needs a value.${NC}" >&2; exit 2; }
            DEFAULT_ADB_PORT="$2"; shift 2 ;;
        --wireless)  GO_WIRELESS=1; shift ;;
        -t|--type)
            [[ $# -ge 2 ]] || { echo -e "${RED}[ERROR] --type needs a value (debug|release).${NC}" >&2; exit 2; }
            BUILD_TYPE="$2"; shift 2 ;;
        -f|--flavor)
            [[ $# -ge 2 ]] || { echo -e "${RED}[ERROR] --flavor needs a value (deviceOwner|play).${NC}" >&2; exit 2; }
            FLAVOR="$2"; shift 2 ;;
        -a|--apk)
            [[ $# -ge 2 ]] || { echo -e "${RED}[ERROR] --apk needs a path.${NC}" >&2; exit 2; }
            APK_PATH="$2"; shift 2 ;;
        -b|--build)     FORCE_BUILD=1; shift ;;
        --no-build)     NO_BUILD=1; shift ;;
        --no-grant)     GRANT_PERMS=0; shift ;;
        --no-launch)    LAUNCH_APP=0; shift ;;
        --uninstall)    UNINSTALL_FIRST=1; shift ;;
        -h|--help)      usage; exit 0 ;;
        *)
            echo -e "${RED}[ERROR] Unknown option: $1${NC}" >&2
            usage >&2
            exit 2 ;;
    esac
done

case "$BUILD_TYPE" in
    debug|release) ;;
    *) echo -e "${RED}[ERROR] Invalid build type '$BUILD_TYPE' (expected debug or release).${NC}" >&2; exit 2 ;;
esac
case "$FLAVOR" in
    deviceOwner|play) ;;
    *) echo -e "${RED}[ERROR] Invalid flavor '$FLAVOR' (expected deviceOwner or play).${NC}" >&2; exit 2 ;;
esac

if ! command -v adb >/dev/null 2>&1; then
    echo -e "${RED}[ERROR] adb is not installed or not in PATH. Install Android SDK Platform-Tools.${NC}" >&2
    exit 1
fi

echo -e "${CYAN}======================================================${NC}"
echo -e "${CYAN}  CalmaPhone - deploy $BUILD_TYPE APK ($PACKAGE)${NC}"
echo -e "${CYAN}======================================================${NC}"

# --- Helpers ------------------------------------------------------------------

# Serials in state "device"; sideloading/unauthorized/offline entries are ignored
# on purpose, they cannot receive an install.
list_devices() {
    adb devices | awk '$2 == "device" { print $1 }'
}

# adb, always addressed at the resolved target once SERIAL is known.
adb_t() {
    if [[ -n "$SERIAL" ]]; then
        adb -s "$SERIAL" "$@"
    else
        adb "$@"
    fi
}

# Appends the default port when the user passed a bare IP.
with_port() {
    local addr="$1"
    [[ "$addr" == *:* ]] && { echo "$addr"; return; }
    echo "$addr:$DEFAULT_ADB_PORT"
}

wait_for_target() {
    local addr="$1" tries=0
    while (( tries < 10 )); do
        if list_devices | grep -qx "$addr"; then
            return 0
        fi
        sleep 1
        tries=$((tries + 1))
    done
    return 1
}

# --- 1. Resolve the ADB target ------------------------------------------------

echo -e "${YELLOW}[1/5] Resolving ADB target...${NC}"
adb start-server >/dev/null 2>&1 || true

if [[ -n "$PAIR_TARGET" ]]; then
    if [[ -z "$PAIR_CODE" ]]; then
        echo -e "${RED}[ERROR] --pair also needs --code <six-digit code>.${NC}" >&2
        exit 2
    fi
    echo -e "      Pairing with $PAIR_TARGET..."
    if ! adb pair "$PAIR_TARGET" "$PAIR_CODE"; then
        echo -e "${RED}[ERROR] Pairing failed. The address and code shown under${NC}" >&2
        echo -e "${RED}        Developer options > Wireless debugging > Pair device change every time.${NC}" >&2
        exit 1
    fi
    # After pairing, the connection port is a different one; fall back to the
    # advertised default unless the user gave an explicit --ip.
    if [[ -z "$IP_TARGET" ]]; then
        IP_TARGET="${PAIR_TARGET%%:*}"
    fi
fi

if [[ $GO_WIRELESS -eq 1 ]]; then
    if [[ -n "$IP_TARGET" ]]; then
        echo -e "${RED}[ERROR] Use either --wireless or --ip, not both.${NC}" >&2
        exit 2
    fi
    USB_SERIAL="$SERIAL"
    if [[ -z "$USB_SERIAL" ]]; then
        USB_DEVICES="$(list_devices | grep -v ':' || true)"
        USB_COUNT="$(grep -c . <<< "${USB_DEVICES:-}" || true)"
        if [[ -z "$USB_DEVICES" ]]; then
            echo -e "${RED}[ERROR] --wireless needs the phone connected by USB first.${NC}" >&2
            exit 1
        fi
        if [[ "$USB_COUNT" -gt 1 ]]; then
            echo -e "${RED}[ERROR] Several USB devices connected; pick one with --serial:${NC}" >&2
            echo "$USB_DEVICES" >&2
            exit 1
        fi
        USB_SERIAL="$USB_DEVICES"
    fi

    # Wi-Fi address of the device, read from the interface itself.
    DEVICE_IP="$(adb -s "$USB_SERIAL" shell ip -f inet addr show wlan0 2>/dev/null \
        | grep -oE 'inet [0-9.]+' | head -1 | awk '{print $2}' | tr -d '\r')"
    if [[ -z "$DEVICE_IP" ]]; then
        DEVICE_IP="$(adb -s "$USB_SERIAL" shell ip route 2>/dev/null \
            | grep -oE 'src [0-9.]+' | head -1 | awk '{print $2}' | tr -d '\r')"
    fi
    if [[ -z "$DEVICE_IP" ]]; then
        echo -e "${RED}[ERROR] Could not read the device Wi-Fi IP. Is it connected to Wi-Fi?${NC}" >&2
        exit 1
    fi
    echo -e "      Device Wi-Fi IP: $DEVICE_IP - restarting adbd on port $DEFAULT_ADB_PORT..."
    adb -s "$USB_SERIAL" tcpip "$DEFAULT_ADB_PORT" >/dev/null
    sleep 2
    IP_TARGET="$DEVICE_IP"
fi

if [[ -n "$IP_TARGET" ]]; then
    TARGET_ADDR="$(with_port "$IP_TARGET")"
    echo -e "      Connecting to $TARGET_ADDR..."
    CONNECT_OUT="$(adb connect "$TARGET_ADDR" 2>&1 || true)"
    echo "      $CONNECT_OUT"
    if grep -qiE 'unable to connect|failed to connect|cannot connect' <<< "$CONNECT_OUT"; then
        echo -e "${RED}[ERROR] Could not connect to $TARGET_ADDR.${NC}" >&2
        echo "  * Phone and computer must be on the same Wi-Fi network." >&2
        echo "  * Android 11+: enable Wireless debugging and pair once with --pair/--code." >&2
        echo "  * Android 10 and older: connect by USB once and run with --wireless." >&2
        exit 1
    fi
    SERIAL="$TARGET_ADDR"
    if ! wait_for_target "$TARGET_ADDR"; then
        echo -e "${RED}[ERROR] $TARGET_ADDR connected but never reached state 'device'.${NC}" >&2
        exit 1
    fi
fi

if [[ -z "$SERIAL" ]]; then
    DEVICES="$(list_devices || true)"
    if [[ -z "$DEVICES" ]]; then
        echo -e "${RED}[ERROR] No device detected.${NC}" >&2
        echo "  1. Connect the phone by USB cable." >&2
        echo "  2. Enable 'USB debugging' in Developer options." >&2
        echo "  3. Accept the 'Allow USB debugging?' prompt on the phone." >&2
        echo "  Or deploy over the network with --ip <address>." >&2
        exit 1
    fi
    DEVICE_COUNT="$(grep -c . <<< "$DEVICES")"
    if [[ "$DEVICE_COUNT" -gt 1 ]]; then
        echo -e "${RED}[ERROR] Several devices connected; pick one with --serial:${NC}" >&2
        echo "$DEVICES" >&2
        exit 1
    fi
    SERIAL="$DEVICES"
fi

DEVICE_MODEL="$(adb_t shell getprop ro.product.model 2>/dev/null | tr -d '\r')"
DEVICE_RELEASE="$(adb_t shell getprop ro.build.version.release 2>/dev/null | tr -d '\r')"
echo -e "${GREEN}[OK] Target: $SERIAL (${DEVICE_MODEL:-unknown} - Android ${DEVICE_RELEASE:-?})${NC}"

# --- 2. Resolve the APK -------------------------------------------------------

echo -e "${YELLOW}[2/5] Resolving APK...${NC}"
if [[ -z "$APK_PATH" ]]; then
    APK_PATH="$PROJECT_DIR/app/build/outputs/apk/$FLAVOR/$BUILD_TYPE/app-$FLAVOR-$BUILD_TYPE.apk"
    if [[ $FORCE_BUILD -eq 1 || ! -f "$APK_PATH" ]]; then
        if [[ $NO_BUILD -eq 1 ]]; then
            echo -e "${RED}[ERROR] APK not found and --no-build was passed: $APK_PATH${NC}" >&2
            exit 1
        fi
        echo -e "      Building it with ./build_apk.sh -f $FLAVOR -t $BUILD_TYPE"
        if [[ -x ./build_apk.sh ]]; then
            APK_PATH="$(./build_apk.sh -q -f "$FLAVOR" -t "$BUILD_TYPE")"
        else
            VARIANT="$(tr '[:lower:]' '[:upper:]' <<< "${BUILD_TYPE:0:1}")${BUILD_TYPE:1}"
            FLAVOR_CAP="$(tr '[:lower:]' '[:upper:]' <<< "${FLAVOR:0:1}")${FLAVOR:1}"
            ./gradlew "assemble$FLAVOR_CAP$VARIANT"
        fi
    fi
elif [[ $FORCE_BUILD -eq 1 ]]; then
    echo -e "${YELLOW}[warn] --build ignored: an explicit --apk was given.${NC}"
fi

if [[ ! -f "$APK_PATH" ]]; then
    echo -e "${RED}[ERROR] APK not found: $APK_PATH${NC}" >&2
    exit 1
fi

# Determine and display build type.
if [[ "$BUILD_TYPE" == "release" ]]; then
    BUILD_TYPE_LABEL="${GREEN}RELEASE (production-safe)${NC}"
else
    BUILD_TYPE_LABEL="${YELLOW}DEBUG (development only)${NC}"
fi

echo -e "${GREEN}[OK] $APK_PATH ($(du -h "$APK_PATH" | cut -f1)) - Build type: $BUILD_TYPE_LABEL${NC}"

# --- 3. Optional uninstall ----------------------------------------------------

echo -e "${YELLOW}[3/5] Preparing the device...${NC}"
if [[ $UNINSTALL_FIRST -eq 1 ]]; then
    echo -e "      Uninstalling $PACKAGE (settings, PIN and contacts config are lost)..."
    adb_t shell am force-stop "$PACKAGE" >/dev/null 2>&1 || true
    adb_t uninstall "$PACKAGE" || true
else
    echo -e "      Keeping existing data (use --uninstall for a clean install)."
fi

# --- 4. Install ---------------------------------------------------------------

echo -e "${YELLOW}[4/5] Installing...${NC}"
INSTALL_ARGS=(install -r -d)
[[ $GRANT_PERMS -eq 1 ]] && INSTALL_ARGS+=(-g)

set +e
INSTALL_OUT="$(adb_t "${INSTALL_ARGS[@]}" "$APK_PATH" 2>&1)"
INSTALL_RC=$?
set -e
echo "$INSTALL_OUT"

if [[ $INSTALL_RC -ne 0 ]]; then
    # A signature clash is the usual cause when moving between debug and release
    # builds; the app must be uninstalled to change signing key.
    if grep -q "INSTALL_FAILED_UPDATE_INCOMPATIBLE\|signatures do not match" <<< "$INSTALL_OUT"; then
        echo -e "${RED}[ERROR] The installed app is signed with a different key.${NC}" >&2
        echo "        Re-run with --uninstall (device settings will be wiped)." >&2
        exit 1
    fi
    # MIUI/HyperOS blocks USB installs without a Mi account; leave the APK on the
    # device so it can be installed by hand from Files > Download.
    if grep -q "INSTALL_FAILED_USER_RESTRICTED" <<< "$INSTALL_OUT"; then
        echo -e "${YELLOW}[warn] MIUI/HyperOS refused the USB install. Pushing the APK to the phone...${NC}"
        adb_t push "$APK_PATH" /sdcard/Download/CalmaPhone.apk
        echo -e "${YELLOW}Open Files > Download > CalmaPhone.apk on the phone and install it manually.${NC}"
        echo -e "${YELLOW}To avoid this: Developer options > 'Install via USB' (needs a Mi account).${NC}"
        exit 1
    fi
    echo -e "${RED}[ERROR] Installation failed.${NC}" >&2
    exit 1
fi
echo -e "${GREEN}[OK] APK installed.${NC}"

INSTALLED_VERSION="$(adb_t shell dumpsys package "$PACKAGE" 2>/dev/null \
    | grep -m1 versionName | tr -d '\r' | sed 's/.*versionName=//')"
[[ -n "$INSTALLED_VERSION" ]] && echo -e "      Installed version: $INSTALLED_VERSION"

# --- 5. Launch ----------------------------------------------------------------

echo -e "${YELLOW}[5/5] Launching...${NC}"
if [[ $LAUNCH_APP -eq 1 ]]; then
    adb_t shell am start -n "$PACKAGE/$MAIN_ACTIVITY" >/dev/null
    echo -e "${GREEN}[OK] $PACKAGE started on the device.${NC}"
else
    echo -e "      Skipped (--no-launch)."
fi

echo ""
echo -e "${GREEN}======================================================${NC}"
echo -e "${GREEN}  Done. Deployed to $SERIAL${NC}"
echo -e "${GREEN}======================================================${NC}"
if [[ -n "$IP_TARGET" ]]; then
    echo -e "${CYAN}Wi-Fi session still open. Close it with: adb disconnect $SERIAL${NC}"
fi
echo -e "${CYAN}Logs:  adb -s $SERIAL logcat -s CalmaPhone:V AndroidRuntime:E${NC}"
