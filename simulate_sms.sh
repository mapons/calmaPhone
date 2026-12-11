#!/usr/bin/env bash

# ==============================================================================
# Calma Launcher - simulated incoming SMS on a physical phone
#
#   ./simulate_sms.sh                        # one message from the first seeded contact
#   ./simulate_sms.sh --from "+34600111222" --body "Hola, ¿qué tal?"
#   ./simulate_sms.sh --burst                # 4 messages from 3 senders (grouping, counts)
#   ./simulate_sms.sh --long                 # one very long message (wrapping, scrolling)
#   ./simulate_sms.sh --watch                # send a REAL SMS to the phone and watch it arrive
#   ./simulate_sms.sh --clean                # delete every simulated message
#   ./simulate_sms.sh -s <SERIAL> ...        # pick a device
#
# Needs the kiosk DEBUG build (./gradlew assembleDeviceOwnerDebug): the simulator receiver only
# exists there. A physical phone has no `adb emu sms send` and the real SMS_RECEIVED broadcast is
# protected, so the simulator writes the message into the SMS inbox and fires the same alert path
# the real receiver does (tone + Home refresh).
#
# The stock SMS app's popup can only be exercised with a real SMS: use --watch.
# ==============================================================================

set -euo pipefail

CYAN='\033[0;36m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
NC='\033[0m'

PACKAGE="org.calmaphone.app"
RECEIVER="$PACKAGE/.core.dev.SimulateSmsReceiver"
ACTION="org.calmaphone.app.SIMULATE_SMS"
LISTENERS=(
    "$PACKAGE/$PACKAGE.core.notifications.GlobalNotificationListenerService"
    "$PACKAGE/$PACKAGE.features.calmawa.service.CalmaWaNotificationService"
)
# Kept in step with NotificationFilterPolicy.KNOWN_SMS_APP_PACKAGES.
SMS_APPS_REGEX='com\.google\.android\.apps\.messaging|com\.android\.mms|com\.android\.messaging|com\.samsung\.android\.messaging|com\.oneplus\.mms|com\.motorola\.messaging'

SERIAL=""
FROM=""
BODY=""
MODE="single"

while [ $# -gt 0 ]; do
    case "$1" in
        -s) SERIAL="$2"; shift 2 ;;
        --from) FROM="$2"; shift 2 ;;
        --body) BODY="$2"; shift 2 ;;
        --burst) MODE="burst"; shift ;;
        --long) MODE="long"; shift ;;
        --watch) MODE="watch"; shift ;;
        --clean) MODE="clean"; shift ;;
        -h|--help) sed -n 3,20p "$0"; exit 0 ;;
        *) echo -e "${RED}Unknown argument: $1${NC}"; exit 1 ;;
    esac
done

ADB=(adb)
[ -n "$SERIAL" ] && ADB=(adb -s "$SERIAL")

# --- Preconditions ------------------------------------------------------------

if ! command -v adb &>/dev/null; then
    echo -e "${RED}adb not found in PATH.${NC}"; exit 1
fi
if [ "$("${ADB[@]}" get-state 2>/dev/null)" != "device" ]; then
    echo -e "${RED}No device connected (or more than one: use -s <SERIAL>).${NC}"
    adb devices; exit 1
fi
if ! "${ADB[@]}" shell pm path "$PACKAGE" | grep -q package:; then
    echo -e "${RED}$PACKAGE is not installed. Build and install the kiosk debug APK first.${NC}"; exit 1
fi
if [ "$MODE" != "watch" ] && ! "${ADB[@]}" shell dumpsys package "$PACKAGE" | grep -q "$ACTION"; then
    echo -e "${RED}The installed build has no SMS simulator. Install the deviceOwner DEBUG APK:${NC}"
    echo "   ./gradlew assembleDeviceOwnerDebug && ./deploy_apk.sh"
    exit 1
fi

echo -e "${CYAN}Preparing the phone...${NC}"
# Reading the inbox and the contacts (sender names).
for perm in READ_SMS RECEIVE_SMS READ_CONTACTS; do
    "${ADB[@]}" shell pm grant "$PACKAGE" "android.permission.$perm" 2>/dev/null || true
done
# Writing into the inbox: only the default SMS app may, unless this app-op is allowed.
"${ADB[@]}" shell appops set "$PACKAGE" WRITE_SMS allow 2>/dev/null || true
# The listener that removes the stock SMS app's popup.
for listener in "${LISTENERS[@]}"; do
    "${ADB[@]}" shell cmd notification allow_listener "$listener" 2>/dev/null || true
done
sleep 1  # the secure setting is written asynchronously
if "${ADB[@]}" shell settings get secure enabled_notification_listeners | grep -q "$PACKAGE"; then
    echo -e "  ${GREEN}✓${NC} notification listener enabled"
else
    echo -e "  ${YELLOW}!${NC} notification listener NOT enabled: grant 'Notification access' to Calma Launcher"
    echo "    in Settings, or the stock SMS popup cannot be removed."
fi
# Android 10+ keeps the default SMS app as a role; older releases in a secure setting.
DEFAULT_SMS="$("${ADB[@]}" shell cmd role get-role-holders android.app.role.SMS 2>/dev/null | tr -d '\r')"
if [ -z "$DEFAULT_SMS" ] || [ "$DEFAULT_SMS" = "null" ]; then
    DEFAULT_SMS="$("${ADB[@]}" shell settings get secure sms_default_application 2>/dev/null | tr -d '\r')"
fi
echo -e "  default SMS app: ${DEFAULT_SMS:-unknown}"

# --- Helpers ------------------------------------------------------------------

send_sms() {
    local from="$1" body="$2"
    local out
    out="$("${ADB[@]}" shell am broadcast -a "$ACTION" -n "$RECEIVER" \
        --es from "\"$from\"" --es body "\"$body\"" 2>&1)"
    if echo "$out" | grep -q 'data="stored"'; then
        echo -e "  ${GREEN}✓${NC} $from: ${body:0:60}"
    elif echo "$out" | grep -q 'data="alert-only"'; then
        echo -e "  ${YELLOW}!${NC} $from: tone played, but the SMS provider refused the inbox write."
        echo "    Home/lock-screen cards will not show it. This ROM ignores the WRITE_SMS app-op:"
        echo "    use --watch with a real SMS instead."
    else
        echo -e "  ${RED}✗${NC} $from: $out"
    fi
}

stock_sms_notifications() {
    "${ADB[@]}" shell dumpsys notification --noredact 2>/dev/null \
        | grep -E "NotificationRecord\(.*pkg=($SMS_APPS_REGEX)" || true
}

# --- Modes --------------------------------------------------------------------

case "$MODE" in
    clean)
        out="$("${ADB[@]}" shell am broadcast -a "$ACTION" -n "$RECEIVER" --ez clean true)"
        echo -e "${GREEN}$(echo "$out" | grep -o 'data="[^"]*"')${NC}"
        exit 0
        ;;

    single)
        echo -e "${CYAN}Sending one simulated SMS...${NC}"
        send_sms "${FROM:-+34 612 345 678}" "${BODY:-Hola mamá, esta tarde paso a verte sobre las seis.}"
        ;;

    burst)
        echo -e "${CYAN}Sending a burst (4 messages, 3 senders, one unknown)...${NC}"
        send_sms "+34 612 345 678" "Hola mamá, ¿has comido ya?"
        sleep 2
        send_sms "+34 623 456 789" "Mañana te llevo al médico a las 10."
        sleep 2
        send_sms "+34 699 000 111" "Su pedido ha sido enviado."
        sleep 2
        send_sms "+34 612 345 678" "Llámame cuando puedas."
        ;;

    long)
        echo -e "${CYAN}Sending one long message...${NC}"
        send_sms "${FROM:-+34 612 345 678}" "Hola mamá. Te escribo para recordarte que mañana por la mañana viene Rosa a ayudarte con la compra. Tienes que tener preparada la lista y la tarjeta del súper. Después, a las doce, te llamo yo para ver qué tal ha ido todo. Si no me coges el teléfono, llamaré a la vecina. Un beso muy fuerte, te quiero mucho."
        ;;

    watch)
        echo -e "${CYAN}Send a REAL SMS to this phone now. Watching for 90 s (Ctrl+C to stop)...${NC}"
        echo "  Expected: Calma tone, Home card '1 NEW MESSAGE', NO popup from the stock SMS app."
        "${ADB[@]}" logcat -c
        timeout 90 "${ADB[@]}" logcat -v time \
            SmsBroadcastReceiver:D GlobalNotifListener:W RingtonePlayer:D '*:S' || true
        ;;
esac

# --- Verification -------------------------------------------------------------

if [ "$MODE" != "clean" ]; then
    sleep 2
    echo ""
    echo -e "${CYAN}Unread SMS in the inbox (newest first):${NC}"
    # adb shell re-joins the arguments into one remote command line: quote for the remote shell.
    "${ADB[@]}" shell "content query --uri content://sms/inbox --projection address:body:read \
        --where 'read=0' --sort 'date DESC'" 2>/dev/null | head -5 || true
    echo ""
    remaining="$(stock_sms_notifications)"
    if [ -z "$remaining" ]; then
        echo -e "${GREEN}✓ No notification from the stock SMS app is showing.${NC}"
    else
        echo -e "${RED}✗ The stock SMS app still has notifications:${NC}"
        echo "$remaining"
    fi
    echo ""
    echo "Check on the phone: tone played; Home shows the unread card; lock screen shows it;"
    echo "Messages shows it under NEW. Clean up with: ./simulate_sms.sh --clean"
fi
