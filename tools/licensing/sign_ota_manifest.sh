#!/usr/bin/env bash
# Signs an OTA Update Manifest for CalmaPhone (Device Owner).
#
#   ./tools/licensing/sign_ota_manifest.sh --key license_private.pem \
#       --seq 1 --version-code 102 --version-name "1.0.2" \
#       --apk-url "https://mapons.github.io/calmaPhone/updates/calmaphone-do-1.0.2.apk" \
#       --apk-sha256 "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855" \
#       --size-bytes 25000000 [--flavor deviceOwner] [--min-version 1] [--notes "Release notes"]
#
# Output format (verified by OtaManifestVerifier):
#   base64url(payload) "." base64url(ECDSA signature)
# where the signature is SHA256withECDSA over the base64url payload text.
set -euo pipefail

key=""
seq=""
version_code=""
version_name=""
apk_url=""
apk_sha256=""
size_bytes="0"
flavor="deviceOwner"
min_version="0"
notes=""
kill_switch="false"

usage() { sed -n '2,13p' "$0" | sed 's/^# \{0,1\}//'; exit 1; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --key) key="$2"; shift 2 ;;
    --seq) seq="$2"; shift 2 ;;
    --version-code) version_code="$2"; shift 2 ;;
    --version-name) version_name="$2"; shift 2 ;;
    --apk-url) apk_url="$2"; shift 2 ;;
    --apk-sha256) apk_sha256="$2"; shift 2 ;;
    --size-bytes) size_bytes="$2"; shift 2 ;;
    --flavor) flavor="$2"; shift 2 ;;
    --min-version) min_version="$2"; shift 2 ;;
    --notes) notes="$2"; shift 2 ;;
    --kill-switch) kill_switch="true"; shift ;;
    -h|--help) usage ;;
    *) echo "Unknown argument: $1" >&2; usage ;;
  esac
done

[[ -n "$key" && -n "$seq" && -n "$version_code" && -n "$version_name" && -n "$apk_url" && -n "$apk_sha256" ]] || usage
[[ -r "$key" ]] || { echo "Cannot read private key: $key" >&2; exit 1; }

if [[ ! "$apk_url" =~ ^https:// ]]; then
  echo "Error: apk-url must use https://" >&2
  exit 1
fi

b64url() { base64 | tr -d '\n=' | tr '+/' '-_'; }

# Escape quotes in notes
escaped_notes="$(printf '%s' "$notes" | sed 's/"/\\"/g')"

payload_json="{\"seq\":$seq,\"versionCode\":$version_code,\"versionName\":\"$version_name\",\"apkUrl\":\"$apk_url\",\"apkSha256\":\"$apk_sha256\",\"sizeBytes\":$size_bytes,\"flavor\":\"$flavor\",\"minSupportedVersionCode\":$min_version,\"notes\":\"$escaped_notes\",\"killSwitch\":$kill_switch}"
payload_b64="$(printf '%s' "$payload_json" | b64url)"
signature_b64="$(printf '%s' "$payload_b64" | openssl dgst -sha256 -sign "$key" -binary | b64url)"

echo "$payload_b64.$signature_b64"
