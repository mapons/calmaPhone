#!/usr/bin/env bash

# ==============================================================================
# Calma Launcher - Script to Remove / Transition App to Standard Mode
# ==============================================================================
# IMPORTANT:
# Android Enterprise security strictly blocks removing an active Device Owner app
# via ADB (adb uninstall fails with DELETE_FAILED_DEVICE_POLICY_MANAGER, and
# 'dpm remove-active-admin' rejects non-testOnly apps).
#
# If Calma Launcher is active as Device Owner, this script detects it via
# 'dumpsys device_policy' and provides the truthful in-app revocation or wipe
# instructions. It will NEVER falsely claim that the app runs in standard mode
# while Device Owner remains active.
#
# If Calma Launcher is NOT Device Owner (or has already been revoked in-app),
# this script uninstalls it, reinstalls the debug APK, and launches standard mode.
# ==============================================================================

set -eo pipefail

CYAN='\033[0;36m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
NC='\033[0m'

PACKAGE_NAME="org.calmaphone.app"
ADMIN_RECEIVER="org.calmaphone.app/.core.admin.LauncherDeviceAdminReceiver"
SERIAL=""
ADB_CMD=(adb)

usage() {
    cat <<'USAGE'
Usage: ./remove_device_owner.sh [options]

Options:
  -s, --serial <SERIAL>  Target specific device by serial number
  -h, --help             Show this help message

Note:
  Active Device Owner apps cannot be uninstalled via ADB.
  If Device Owner is active, this script will report it and guide you to
  the in-app revocation screen or factory reset.
USAGE
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        -s|--serial)
            if [[ -z "${2:-}" ]]; then
                echo -e "${RED}[ERROR] --serial requires a non-empty argument.${NC}" >&2
                exit 2
            fi
            SERIAL="$2"
            shift 2
            ;;
        -h|--help)
            usage
            exit 0
            ;;
        *)
            echo -e "${RED}[ERROR] Unknown option: $1${NC}" >&2
            usage >&2
            exit 2
            ;;
    esac
done

if [[ -n "$SERIAL" ]]; then
    ADB_CMD=(adb -s "$SERIAL")
fi

echo -e "${CYAN}======================================================${NC}"
echo -e "${CYAN}      Calma Launcher - Standard Mode Transition         ${NC}"
echo -e "${CYAN}======================================================${NC}"
echo ""

# 1. Check ADB connection
if ! command -v adb &> /dev/null; then
    echo -e "${RED}[ERROR] ADB is not installed or not on PATH.${NC}"
    exit 1
fi

DEVICES_OUTPUT=$("${ADB_CMD[@]}" devices 2>&1 || true)
CONNECTED_DEVICES=$(echo "$DEVICES_OUTPUT" | grep -w "device" | awk '{print $1}')

if [[ -z "$CONNECTED_DEVICES" ]]; then
    echo -e "${RED}[ERROR] No connected Android device with USB debugging enabled was detected.${NC}"
    exit 1
fi

if [[ -z "$SERIAL" ]]; then
    DEVICE_COUNT=$(echo "$CONNECTED_DEVICES" | wc -l)
    if [[ "$DEVICE_COUNT" -gt 1 ]]; then
        echo -e "${RED}[ERROR] Multiple devices connected. Please specify one with -s <SERIAL>:${NC}"
        echo "$CONNECTED_DEVICES"
        exit 1
    fi
fi

# 2. Check if package is installed
if ! "${ADB_CMD[@]}" shell pm path "$PACKAGE_NAME" &>/dev/null; then
    echo -e "${YELLOW}[INFO] $PACKAGE_NAME is not currently installed on the device.${NC}"
fi

# 3. Detect Device Owner state via dumpsys device_policy
echo -e "${YELLOW}[1/3] Checking Device Owner status...${NC}"
DPM_DUMP=$("${ADB_CMD[@]}" shell dumpsys device_policy 2>/dev/null || true)

IS_DO=0
# Look for Device Owner section containing our package or admin component
if echo "$DPM_DUMP" | grep -A 10 -i "Device Owner" | grep -q "$PACKAGE_NAME"; then
    IS_DO=1
fi

if [[ $IS_DO -eq 1 ]]; then
    echo -e "${RED}======================================================${NC}"
    echo -e "${RED}  ERROR: Calma Launcher is active as DEVICE OWNER!   ${NC}"
    echo -e "${RED}======================================================${NC}"
    echo ""
    echo -e "${YELLOW}Android Enterprise platform security strictly blocks uninstalling or${NC}"
    echo -e "${YELLOW}revoking an active Device Owner application via ADB.${NC}"
    echo ""
    echo -e "Because this build does not declare ${CYAN}android:testOnly=\"true\"${NC},"
    echo -e "the system rejects ${CYAN}'dpm remove-active-admin'${NC} and ${CYAN}'adb uninstall'${NC}."
    echo ""
    echo -e "${GREEN}To safely remove Device Owner, choose one of these truthful paths:${NC}"
    echo ""
    echo -e "  ${CYAN}Path 1: In-App Revocation (Recommended)${NC}"
    echo "    1. Open Calma Launcher on the phone."
    echo "    2. Access Settings (Caregiver / Admin)."
    echo "    3. Navigate to: Security (Seguridad) -> Revoke Device Owner / Reset Launcher."
    echo "    4. Enter the Admin PIN to confirm."
    echo "    5. Calma Launcher will internally call clearDeviceOwnerApp() and reset."
    echo "    6. Once revoked in-app, run this script again to reinstall standard mode."
    echo ""
    echo -e "  ${CYAN}Path 2: Device Wipe (Factory Reset)${NC}"
    echo "    1. Settings -> System -> Reset options -> Erase all data (factory reset), OR"
    echo "    2. Perform 'Wipe data / factory reset' from Android Recovery."
    echo ""
    exit 1
fi

echo -e "${GREEN}[OK] No active Device Owner detected for $PACKAGE_NAME.${NC}"
echo ""

# 4. If regular Device Admin is active, revoke it before uninstalling
echo -e "${YELLOW}[2/3] Checking for regular Device Admin and uninstalling...${NC}"
"${ADB_CMD[@]}" shell dpm remove-active-admin "$ADMIN_RECEIVER" 2>/dev/null || true
"${ADB_CMD[@]}" shell am force-stop "$PACKAGE_NAME" 2>/dev/null || true

UNINSTALL_OUT=$("${ADB_CMD[@]}" uninstall "$PACKAGE_NAME" 2>&1 || true)
if echo "$UNINSTALL_OUT" | grep -q "DELETE_FAILED_DEVICE_POLICY_MANAGER"; then
    echo -e "${RED}[ERROR] adb uninstall failed with DELETE_FAILED_DEVICE_POLICY_MANAGER.${NC}"
    echo "Device Owner is still active on this device. Please revoke it in-app or factory reset."
    exit 1
fi

if echo "$UNINSTALL_OUT" | grep -q "Failure" && ! echo "$UNINSTALL_OUT" | grep -q "not installed"; then
    echo -e "${RED}[ERROR] Uninstall failed: $UNINSTALL_OUT${NC}"
    exit 1
fi

echo -e "${GREEN}[OK] Package uninstalled or not present.${NC}"
echo ""

# 5. Reinstall the debug APK in standard mode
echo -e "${YELLOW}[3/3] Reinstalling APK in standard mode (no Device Owner)...${NC}"
APK_PATH="app/build/outputs/apk/deviceOwner/debug/app-deviceOwner-debug.apk"
if [[ ! -f "$APK_PATH" ]]; then
    echo "      Building deviceOwnerDebug APK..."
    ./gradlew assembleDeviceOwnerDebug
fi

if [[ ! -f "$APK_PATH" ]]; then
    echo -e "${RED}[ERROR] APK file not found: $APK_PATH${NC}"
    exit 1
fi

INSTALL_OUT=$("${ADB_CMD[@]}" install -r "$APK_PATH" 2>&1 || true)
if ! echo "$INSTALL_OUT" | grep -q "Success"; then
    echo -e "${RED}[ERROR] Failed to install APK: $INSTALL_OUT${NC}"
    exit 1
fi
echo -e "${GREEN}[OK] APK installed successfully.${NC}"
echo ""

# 6. Launch Calma Launcher in standard mode
echo -e "${GREEN}Launching Calma Launcher in Standard Mode...${NC}"
"${ADB_CMD[@]}" shell am start -n "$PACKAGE_NAME/.MainActivity"

echo ""
echo -e "${GREEN}======================================================${NC}"
echo -e "${GREEN}  Done! The app is now running in STANDARD MODE.     ${NC}"
echo -e "${GREEN}  Device Owner is NOT active.                         ${NC}"
echo -e "${GREEN}  You can test the standard Setup Wizard.            ${NC}"
echo -e "${GREEN}======================================================${NC}"
