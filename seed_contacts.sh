#!/usr/bin/env bash
# ==============================================================================
# CalmaPhone - Contact Seeding Script for Emulator / Test Devices
# ==============================================================================
# Inserts 5 mock contacts with realistic Spanish names, mobile numbers,
# high-resolution avatar photos, and 4 of them marked as favorites (starred).
# ==============================================================================

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PACKAGE_NAME="org.calmaphone.app"
ACTION_SEED="org.calmaphone.app.SEED_CONTACTS"

DEVICE_ARG=""
if [ $# -gt 0 ] && [ "$1" == "-s" ] && [ -n "${2:-}" ]; then
    DEVICE_ARG="-s $2"
    shift 2
fi

echo "============================================================"
echo " 📱 CalmaPhone: Emulator Contact Seeding"
echo "============================================================"

# 1. Verify ADB connection
if ! command -v adb &>/dev/null; then
    echo "❌ Error: 'adb' not found in system PATH."
    exit 1
fi

DEVICES=$(adb $DEVICE_ARG devices | awk 'NR>1 && $2=="device" {print $1}')
if [ -z "$DEVICES" ]; then
    echo "❌ Error: No connected device or emulator detected via ADB."
    echo "   Start the Android emulator and re-run this script."
    exit 1
fi

TARGET_DEVICE=$(echo "$DEVICES" | head -n 1)
echo "✓ Target device: $TARGET_DEVICE"

# 2. Grant Contacts Permissions to CalmaPhone
echo "✓ Granting contacts permissions to $PACKAGE_NAME..."
adb $DEVICE_ARG shell pm grant "$PACKAGE_NAME" android.permission.READ_CONTACTS 2>/dev/null || true
adb $DEVICE_ARG shell pm grant "$PACKAGE_NAME" android.permission.WRITE_CONTACTS 2>/dev/null || true

# 3. Trigger SeedContactsReceiver
echo "✓ Dispatching seed contacts command (5 contacts, 4 favorites, 256x256 avatar photos)..."
BROADCAST_OUTPUT=$(adb $DEVICE_ARG shell am broadcast \
    -a "$ACTION_SEED" \
    -n "$PACKAGE_NAME/.core.dev.SeedContactsReceiver" \
    --ez clear true)

if echo "$BROADCAST_OUTPUT" | grep -q "result=-1"; then
    echo "✓ Contacts generated and inserted successfully into Android Contacts Provider."
else
    echo "⚠️ Broadcast response: $BROADCAST_OUTPUT"
fi

# 4. Verify contacts in Android database
echo ""
echo "============================================================"
echo " 📋 Verified Contacts in Android Contacts Provider:"
echo "============================================================"

QUERY_OUTPUT=$(adb $DEVICE_ARG shell content query \
    --uri content://com.android.contacts/data/phones \
    --projection display_name:data1:starred:photo_uri)

echo "$QUERY_OUTPUT" | awk -F', ' '
BEGIN {
    printf "%-22s | %-16s | %-10s | %-8s\n", "NAME", "PHONE", "FAVORITE", "PHOTO"
    print "----------------------------------------------------------------------"
}
/Row:/ {
    sub(/^Row: [0-9]+ /, "")
    name = ""
    phone = ""
    starred = 0
    photo = ""
    for (i=1; i<=NF; i++) {
        split($i, kv, "=")
        if (kv[1] == "display_name") name = kv[2]
        if (kv[1] == "data1") phone = kv[2]
        if (kv[1] == "starred") starred = kv[2]
        if (kv[1] == "photo_uri") photo = kv[2]
    }
    fav_icon = (starred == 1) ? "⭐ Yes" : "  No"
    photo_icon = (photo != "" && photo != "NULL") ? "🖼️  Yes" : "  No"
    if (name != "") {
        printf "%-22s | %-16s | %-10s | %-8s\n", name, phone, fav_icon, photo_icon
    }
}'

echo ""
echo "✓ Seeding process finished successfully."
echo "  Contacts are now available in the dialer and speed dial in CalmaPhone."
