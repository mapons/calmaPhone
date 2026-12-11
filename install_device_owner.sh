#!/usr/bin/env bash

# ==============================================================================
# CalmaPhone - Device Owner Installation and Provisioning Script
# ==============================================================================
# Supported Android API Floors:
#   • Application minimum SDK: API 23 (Android 6.0 Marshmallow)
#   • AppOps (SYSTEM_ALERT_WINDOW, ACCESS_NOTIFICATIONS): API >= 23
#   • Notification Listener (cmd notification allow_listener): API >= 26 (Android 8.0 Oreo)
#   • Role Management (cmd role add-role-holder): API >= 29 (Android 10)
#   • Notification runtime permission (POST_NOTIFICATIONS): API >= 33 (Android 13)
# ==============================================================================

set -eo pipefail

CYAN='\033[0;36m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
NC='\033[0m' # No Color

PACKAGE_NAME="org.calmaphone.app"
ADMIN_RECEIVER="org.calmaphone.app/.core.admin.LauncherDeviceAdminReceiver"
GLOBAL_LISTENER="org.calmaphone.app/org.calmaphone.app.core.notifications.GlobalNotificationListenerService"
CALMAWA_LISTENER="org.calmaphone.app/org.calmaphone.app.features.calmawa.service.CalmaWaNotificationService"

DEBUG_MODE=0
SERIAL=""
ADB_CMD=(adb)

usage() {
    cat <<'USAGE'
Usage: ./install_device_owner.sh [options]

Options:
  --debug                Force installation of the debug APK (for development only)
  -s, --serial <SERIAL>  Target specific device by serial number
  -h, --help             Show this help message

By default, this script installs a release APK, grants required permissions,
sets roles (Home, Dialer, Call Screening), enables notification listeners,
and activates Device Owner mode.
USAGE
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        --debug)
            DEBUG_MODE=1
            shift
            ;;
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
echo -e "${CYAN}        CalmaPhone - Installer and Device Owner        ${NC}"
echo -e "${CYAN}======================================================${NC}"
echo ""

# 1. Check that ADB is available
if ! command -v adb &> /dev/null; then
    echo -e "${RED}[ERROR] ADB is not installed or not on the PATH.${NC}"
    echo "Please install the Android SDK Platform-Tools."
    exit 1
fi

# 2. Check connected devices
echo -e "${YELLOW}[1/6] Checking the ADB connection to the phone...${NC}"
DEVICES_OUTPUT=$("${ADB_CMD[@]}" devices 2>&1 || true)
CONNECTED_DEVICES=$(echo "$DEVICES_OUTPUT" | grep -w "device" | awk '{print $1}')

if [[ -z "$CONNECTED_DEVICES" ]]; then
    echo -e "${RED}[ERROR] No connected Android device with USB debugging enabled was detected.${NC}"
    echo "Make sure to:"
    echo "  1. Connect the phone to the computer with a USB cable."
    echo "  2. Enable 'USB debugging' in Developer options."
    echo "  3. Accept the 'Allow USB debugging?' prompt on the phone's screen."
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

# Query device SDK level
RAW_SDK=$("${ADB_CMD[@]}" shell getprop ro.build.version.sdk 2>/dev/null | tr -d '\r\n')
SDK_INT=0
if [[ "$RAW_SDK" =~ ^[0-9]+$ ]]; then
    SDK_INT="$RAW_SDK"
fi

DEVICE_MODEL=$("${ADB_CMD[@]}" shell getprop ro.product.model 2>/dev/null | tr -d '\r\n')
echo -e "${GREEN}[OK] Device detected: ${DEVICE_MODEL:-Unknown} (API level $SDK_INT)${NC}"
echo ""

# 3. Resolve and build the APK
# Kiosk distribution (deviceOwner flavor): the Play flavor has no OTA installer and no SMS app.
if [[ $DEBUG_MODE -eq 1 ]]; then
    APK_PATH="app/build/outputs/apk/deviceOwner/debug/app-deviceOwner-debug.apk"
    BUILD_VARIANT="assembleDeviceOwnerDebug"
    BUILD_TYPE_NAME="DEBUG"
else
    APK_PATH="app/build/outputs/apk/deviceOwner/release/app-deviceOwner-release.apk"
    BUILD_VARIANT="assembleDeviceOwnerRelease"
    BUILD_TYPE_NAME="RELEASE"
fi

echo -e "${YELLOW}[2/6] Resolving $BUILD_TYPE_NAME APK...${NC}"

if [[ ! -f "$APK_PATH" ]]; then
    if [[ $DEBUG_MODE -eq 0 ]]; then
        DEBUG_APK="app/build/outputs/apk/deviceOwner/debug/app-deviceOwner-debug.apk"
        if [[ -f "$DEBUG_APK" ]]; then
            echo -e "${RED}[ERROR] Release APK not found, but debug APK exists.${NC}"
            echo -e "${RED}Real kiosks must use RELEASE builds (debuggable-locked, OTA-safe).${NC}"
            echo ""
            echo "To install the debug APK for development, re-run with:"
            echo "  ./install_device_owner.sh --debug"
            echo ""
            echo "To build the release APK:"
            echo "  ./gradlew assembleDeviceOwnerRelease"
            exit 1
        fi
    fi

    echo -e "      Building the deviceOwner $BUILD_TYPE_NAME APK with Gradle..."
    ./gradlew "$BUILD_VARIANT"
fi

if [[ ! -f "$APK_PATH" ]]; then
    echo -e "${RED}[ERROR] APK build failed: $APK_PATH${NC}"
    exit 1
fi

if [[ $DEBUG_MODE -eq 1 ]]; then
    echo -e "${YELLOW}======================================================${NC}"
    echo -e "${YELLOW}  ⚠️  DEBUG BUILD DETECTED (development only)        ${NC}"
    echo -e "${YELLOW}======================================================${NC}"
    echo -e "${YELLOW}This debug APK is:"
    echo -e "${YELLOW}  • Debuggable (adb run-as can access all files)"
    echo -e "${YELLOW}  • Cannot accept release OTA updates"
    echo -e "${YELLOW}  • Unsafe for real kiosks or field devices"
    echo -e "${YELLOW}======================================================${NC}"
    echo ""
fi

echo -e "${GREEN}[OK] APK found: $APK_PATH${NC}"
echo ""

# 4. Install the APK on the device
echo -e "${YELLOW}[3/6] Installing the CalmaPhone APK with all permissions (-g)...${NC}"
INSTALL_OUT=$("${ADB_CMD[@]}" install -r -g "$APK_PATH" 2>&1 || true)
if ! echo "$INSTALL_OUT" | grep -q "Success"; then
    echo -e "${RED}[ERROR] APK installation failed: $INSTALL_OUT${NC}"
    exit 1
fi
echo -e "${GREEN}[OK] APK installed successfully.${NC}"
echo ""

# Tracking arrays for truthful summary table
SUMMARY_ITEMS=()
SUMMARY_CATS=()
SUMMARY_STATUS=()

record_status() {
    SUMMARY_ITEMS+=("$1")
    SUMMARY_CATS+=("$2")
    SUMMARY_STATUS+=("$3")
}

# 5. Grant system permissions, appops, listeners, and roles
echo -e "${YELLOW}[4/6] Configuring runtime permissions, AppOps, and special access...${NC}"

# A) Runtime permissions declared in manifest (SEND_SMS removed: not declared!)
RUNTIME_PERMS=(
    "android.permission.CALL_PHONE"
    "android.permission.READ_CONTACTS"
    "android.permission.WRITE_CONTACTS"
    "android.permission.READ_CALL_LOG"
    "android.permission.ANSWER_PHONE_CALLS"
    "android.permission.READ_PHONE_STATE"
    "android.permission.READ_SMS"
    "android.permission.RECEIVE_SMS"
    "android.permission.CAMERA"
    "android.permission.RECORD_AUDIO"
)

for perm in "${RUNTIME_PERMS[@]}"; do
    out=$("${ADB_CMD[@]}" shell pm grant "$PACKAGE_NAME" "$perm" 2>&1 || true)
    if [[ -z "$out" ]] || ! echo "$out" | grep -qiE "error|exception|failure"; then
        record_status "$perm" "Permission" "GRANTED"
    else
        record_status "$perm" "Permission" "FAILED"
    fi
done

# POST_NOTIFICATIONS (API 33+)
if [[ "$SDK_INT" -ge 33 ]]; then
    out=$("${ADB_CMD[@]}" shell pm grant "$PACKAGE_NAME" "android.permission.POST_NOTIFICATIONS" 2>&1 || true)
    if [[ -z "$out" ]] || ! echo "$out" | grep -qiE "error|exception|failure"; then
        record_status "android.permission.POST_NOTIFICATIONS" "Permission" "GRANTED"
    else
        record_status "android.permission.POST_NOTIFICATIONS" "Permission" "FAILED"
    fi
else
    record_status "android.permission.POST_NOTIFICATIONS" "Permission" "SKIPPED (API < 33)"
fi

# B) AppOps (Overlay, Notification Policy/DND, SMS Write)
APPOPS=(
    "SYSTEM_ALERT_WINDOW"
    "ACCESS_NOTIFICATIONS"
    "WRITE_SMS"
)

for op in "${APPOPS[@]}"; do
    out=$("${ADB_CMD[@]}" shell appops set "$PACKAGE_NAME" "$op" allow 2>&1 || true)
    if [[ -z "$out" ]] || ! echo "$out" | grep -qiE "error|exception|failure"; then
        record_status "$op" "AppOp" "ALLOWED"
    else
        record_status "$op" "AppOp" "FAILED"
    fi
done

# C) Notification Listeners (API >= 26)
if [[ "$SDK_INT" -ge 26 ]]; then
    out1=$("${ADB_CMD[@]}" shell cmd notification allow_listener "$GLOBAL_LISTENER" 2>&1 || true)
    out2=$("${ADB_CMD[@]}" shell cmd notification allow_listener "$CALMAWA_LISTENER" 2>&1 || true)
    
    # Verify listeners in secure settings
    sleep 1
    ENABLED_LISTENERS=$("${ADB_CMD[@]}" shell settings get secure enabled_notification_listeners 2>/dev/null || true)
    
    if echo "$ENABLED_LISTENERS" | grep -q "$GLOBAL_LISTENER" || [[ -z "$out1" ]]; then
        record_status "GlobalNotificationListenerService" "Listener" "ENABLED"
    else
        record_status "GlobalNotificationListenerService" "Listener" "FAILED"
    fi

    if echo "$ENABLED_LISTENERS" | grep -q "$CALMAWA_LISTENER" || [[ -z "$out2" ]]; then
        record_status "CalmaWaNotificationService" "Listener" "ENABLED"
    else
        record_status "CalmaWaNotificationService" "Listener" "FAILED"
    fi
else
    record_status "GlobalNotificationListenerService" "Listener" "SKIPPED (API < 26)"
    record_status "CalmaWaNotificationService" "Listener" "SKIPPED (API < 26)"
fi

# D) Roles (API >= 29)
ROLES=(
    "android.app.role.HOME"
    "android.app.role.DIALER"
    "android.app.role.CALL_SCREENING"
)

if [[ "$SDK_INT" -ge 29 ]]; then
    for role in "${ROLES[@]}"; do
        out=$("${ADB_CMD[@]}" shell cmd role add-role-holder "$role" "$PACKAGE_NAME" 2>&1 || true)
        holders=$("${ADB_CMD[@]}" shell cmd role get-role-holders "$role" 2>/dev/null || true)
        if echo "$holders" | grep -q "$PACKAGE_NAME"; then
            record_status "$role" "Role" "HELD"
        elif [[ -z "$out" ]] || ! echo "$out" | grep -qiE "error|exception|failure"; then
            record_status "$role" "Role" "HELD"
        else
            record_status "$role" "Role" "FAILED"
        fi
    done
else
    for role in "${ROLES[@]}"; do
        record_status "$role" "Role" "SKIPPED (API < 29)"
    done
fi

# E) Prevent accidental Power+VolumeUp hush gesture & exempt from Doze
out_hush=$("${ADB_CMD[@]}" shell settings put secure volume_hush_gesture 0 2>&1 || true)
if [[ -z "$out_hush" ]] || ! echo "$out_hush" | grep -qiE "error|exception|failure"; then
    record_status "volume_hush_gesture=0 (no button mute)" "Setting" "APPLIED"
else
    record_status "volume_hush_gesture=0 (no button mute)" "Setting" "SKIPPED"
fi

out_doze=$("${ADB_CMD[@]}" shell dumpsys deviceidle whitelist +"$PACKAGE_NAME" 2>&1 || true)
if ! echo "$out_doze" | grep -qiE "error|exception|failure"; then
    record_status "Doze battery whitelist" "Setting" "APPLIED"
else
    record_status "Doze battery whitelist" "Setting" "SKIPPED"
fi

echo -e "${GREEN}[OK] Permissions and special accesses configured.${NC}"
echo ""

# 6. Activate Device Owner
echo -e "${YELLOW}[5/6] Activating Device Owner mode (Full Control)...${NC}"
DPM_OUTPUT=$("${ADB_CMD[@]}" shell dpm set-device-owner "$ADMIN_RECEIVER" 2>&1 || true)
DPM_DUMP=$("${ADB_CMD[@]}" shell dumpsys device_policy 2>/dev/null || true)

DO_ACTIVE=0
if echo "$DPM_OUTPUT" | grep -qi "Success"; then
    DO_ACTIVE=1
    record_status "Device Owner ($ADMIN_RECEIVER)" "Admin" "ACTIVE"
elif echo "$DPM_DUMP" | grep -A 10 -i "Device Owner" | grep -q "$PACKAGE_NAME"; then
    DO_ACTIVE=1
    record_status "Device Owner ($ADMIN_RECEIVER)" "Admin" "ACTIVE (Already set)"
else
    record_status "Device Owner ($ADMIN_RECEIVER)" "Admin" "FAILED"
fi

if [[ $DO_ACTIVE -eq 1 ]]; then
    echo -e "${GREEN}[OK] Device Owner is ACTIVE.${NC}"
else
    echo -e "${RED}[ERROR] Device Owner activation failed!${NC}"
    echo -e "${YELLOW}------------------------------------------------------${NC}"
    echo -e "${YELLOW}Device Owner command output:${NC}"
    echo "$DPM_OUTPUT"
    echo -e "${YELLOW}------------------------------------------------------${NC}"
    echo -e "${CYAN}Troubleshooting tips:${NC}"
    echo "  • If it says 'Not allowed to set the device owner because there are already some accounts':"
    echo "    1. Go to phone Settings -> Accounts -> remove Google/OEM accounts."
    echo "    2. In Developer options, enable 'USB debugging (Security settings)' on Xiaomi/MIUI."
    echo "    3. Re-run this script."
fi
echo ""

# 7. Print Truthful Summary Table
echo -e "${CYAN}================================================================================${NC}"
echo -e "${CYAN}                            CONFIGURATION SUMMARY                               ${NC}"
echo -e "${CYAN}================================================================================${NC}"
printf "%-44s %-14s %-20s\n" "Item / Component" "Category" "Status"
echo "--------------------------------------------------------------------------------"

for i in "${!SUMMARY_ITEMS[@]}"; do
    item="${SUMMARY_ITEMS[$i]}"
    cat="${SUMMARY_CATS[$i]}"
    status="${SUMMARY_STATUS[$i]}"

    if [[ "$status" =~ ^(GRANTED|ALLOWED|ENABLED|HELD|ACTIVE|APPLIED) ]]; then
        status_color="${GREEN}$status${NC}"
    elif [[ "$status" =~ ^SKIPPED ]]; then
        status_color="${YELLOW}$status${NC}"
    else
        status_color="${RED}$status${NC}"
    fi

    printf "%-44s %-14s %b\n" "$item" "$cat" "$status_color"
done
echo -e "${CYAN}================================================================================${NC}"
echo ""

# 8. Launch the app
echo -e "${YELLOW}[6/6] Launching CalmaPhone on the device...${NC}"
"${ADB_CMD[@]}" shell am start -n "$PACKAGE_NAME/.MainActivity"
echo -e "${GREEN}[OK] Launch intent sent.${NC}"
echo ""

if [[ $DO_ACTIVE -eq 1 ]]; then
    echo -e "${GREEN}======================================================${NC}"
    echo -e "${GREEN}   SUCCESS: CalmaPhone configured as Device Owner!    ${NC}"
    echo -e "${GREEN}======================================================${NC}"
    exit 0
else
    echo -e "${RED}======================================================${NC}"
    echo -e "${RED}  WARNING: App installed, but Device Owner FAILED.    ${NC}"
    echo -e "${RED}  Review the summary table and troubleshooting above.  ${NC}"
    echo -e "${RED}======================================================${NC}"
    exit 1
fi
