#!/usr/bin/env bash
# Issues a Premium activation code for Calma Launcher.
#
#   ./tools/licensing/sign_activation_code.sh --key license_private.pem --serial ORDER-123 \
#       [--device <android-id> | --any-device] [--expires YYYY-MM-DD | --never]
#
# The device id is shown in the app under Admin > Premium ("This phone's ID"). A code bound to a
# device works only there; --any-device issues one that works anywhere, for support cases.
# The code is printed on stdout: send it to the caregiver, who pastes it in Admin > Premium.
#
# SEC-09: an any-device code is a bearer token for the whole fleet, so it must carry an expiry
# (--expires; --never is refused) and the explicit --i-know-this-is-universal flag. The serial is
# the revocation handle: to kill a leaked code, add its serial to
# app/src/main/assets/licensing/revoked_serials.json and release.
#
# Format (verified by ActivationCodeVerifier): base64url(payload) "." base64url(ECDSA signature),
# where the signature is SHA256withECDSA over the base64url payload text itself.
set -euo pipefail

key=""
serial=""
device=""
expires="0"
universal_ok=0

usage() { sed -n '2,17p' "$0" | sed 's/^# \{0,1\}//'; exit 1; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --key) key="$2"; shift 2 ;;
    --serial) serial="$2"; shift 2 ;;
    --device) device="$2"; shift 2 ;;
    --any-device) device="*"; shift ;;
    --expires) expires="$(date -u -d "$2 23:59:59" +%s)"; shift 2 ;;
    --never) expires="0"; shift ;;
    --i-know-this-is-universal) universal_ok=1; shift ;;
    -h|--help) usage ;;
    *) echo "Unknown argument: $1" >&2; usage ;;
  esac
done

[[ -n "$key" && -n "$serial" && -n "$device" ]] || usage
[[ -r "$key" ]] || { echo "Cannot read private key: $key" >&2; exit 1; }

if [[ "$device" == "*" ]]; then
  if [[ "$expires" == "0" ]]; then
    echo "Refusing: an any-device code must expire. Pass --expires YYYY-MM-DD (SEC-09)." >&2
    exit 1
  fi
  if [[ "$universal_ok" != "1" ]]; then
    echo "Refusing: an any-device code unlocks every phone until it expires or its serial is" >&2
    echo "revoked. Pass --i-know-this-is-universal to confirm (SEC-09)." >&2
    exit 1
  fi
fi

b64url() { base64 | tr -d '\n=' | tr '+/' '-_'; }

payload_json="{\"v\":1,\"tier\":\"PREMIUM\",\"dev\":\"$device\",\"exp\":$expires,\"sn\":\"$serial\"}"
payload_b64="$(printf '%s' "$payload_json" | b64url)"
signature_b64="$(printf '%s' "$payload_b64" | openssl dgst -sha256 -sign "$key" -binary | b64url)"

echo "$payload_b64.$signature_b64"
