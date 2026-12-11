#!/usr/bin/env bash
# Publishes a single signed CalmaPhone Device Owner APK to a static /updates/ directory
# consumed simultaneously by:
#   1. Nightly silent OTA updates (latest.manifest, ECDSA P-256 signed)
#   2. Factory-reset Android Enterprise QR provisioning (provisioning.json)
#   3. Browser-based WebUSB ADB Device Owner activation (provisioning.json + APK)
#
# Usage:
#   ./tools/release/publish_device_owner.sh \
#       --apk app/build/outputs/apk/deviceOwner/release/app-deviceOwner-release.apk \
#       --key ~/calma-keys/license_private.pem \
#       --seq 1 \
#       [--out-dir website/updates] \
#       [--base-url https://mapons.github.io/calmaPhone/updates] \
#       [--version-code <int>] [--version-name <str>] \
#       [--min-version <int>] [--notes "Release notes"] [--kill-switch]
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
SIGN_SCRIPT="$REPO_ROOT/tools/licensing/sign_ota_manifest.sh"

apk_path=""
key_path=""
seq=""
out_dir="$REPO_ROOT/website/updates"
base_url="https://mapons.github.io/calmaPhone/updates"
version_code=""
version_name=""
min_version="0"
notes=""
kill_switch="false"
package_name="org.calmaphone.app"
admin_receiver="org.calmaphone.app/.core.admin.LauncherDeviceAdminReceiver"

usage() { sed -n '2,18p' "$0" | sed 's/^# \{0,1\}//'; exit 1; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --apk) apk_path="$2"; shift 2 ;;
    --key) key_path="$2"; shift 2 ;;
    --seq) seq="$2"; shift 2 ;;
    --out-dir) out_dir="$2"; shift 2 ;;
    --base-url) base_url="${2%/}"; shift 2 ;;
    --version-code) version_code="$2"; shift 2 ;;
    --version-name) version_name="$2"; shift 2 ;;
    --min-version) min_version="$2"; shift 2 ;;
    --notes) notes="$2"; shift 2 ;;
    --kill-switch) kill_switch="true"; shift ;;
    -h|--help) usage ;;
    *) echo "Unknown argument: $1" >&2; usage ;;
  esac
done

[[ -n "$apk_path" && -n "$key_path" && -n "$seq" ]] || usage
[[ -r "$apk_path" ]] || { echo "Error: cannot read APK: $apk_path" >&2; exit 1; }
[[ -r "$key_path" ]] || { echo "Error: cannot read private key: $key_path" >&2; exit 1; }
[[ -x "$SIGN_SCRIPT" ]] || { echo "Error: signing script not executable: $SIGN_SCRIPT" >&2; exit 1; }

if [[ ! "$base_url" =~ ^https:// ]]; then
  echo "Error: --base-url must start with https://" >&2
  exit 1
fi

find_build_tool() {
  local tool="$1"
  if command -v "$tool" >/dev/null 2>&1; then
    command -v "$tool"
    return 0
  fi
  local sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/lib/android-sdk}}"
  if [[ -d "$sdk/build-tools" ]]; then
    local found
    found="$(find "$sdk/build-tools" -maxdepth 2 -name "$tool" -type f -executable 2>/dev/null | sort -V | tail -n 1 || true)"
    if [[ -n "$found" ]]; then
      echo "$found"
      return 0
    fi
  fi
  return 1
}

aapt2_bin="$(find_build_tool aapt2 || true)"
apksigner_bin="$(find_build_tool apksigner || true)"

# Auto-detect package metadata from APK if not explicitly supplied.
if [[ -z "$version_code" || -z "$version_name" ]]; then
  if [[ -z "$aapt2_bin" ]]; then
    echo "Error: --version-code and --version-name are required when aapt2 is not available." >&2
    exit 1
  fi
  badging="$("$aapt2_bin" dump badging "$apk_path" | awk 'NR==1{line=$0} END{print line}')"
  read -r detected_pkg detected_code detected_name <<< "$(python3 - "$badging" <<'PY'
import re, sys
s = sys.argv[1]
pkg = (re.search(r"package:\s+name='([^']+)'", s) or [None, ""])[1]
code = (re.search(r"\bversionCode='([^']+)'", s) or [None, ""])[1]
name = (re.search(r"\bversionName='([^']+)'", s) or [None, ""])[1]
print(pkg, code, name)
PY
)"
  if [[ -n "$detected_pkg" && "$detected_pkg" != "$package_name" ]]; then
    echo "Error: APK package '$detected_pkg' does not match expected '$package_name'." >&2
    exit 1
  fi
  version_code="${version_code:-$detected_code}"
  version_name="${version_name:-$detected_name}"
fi

if [[ -z "$version_code" || -z "$version_name" ]]; then
  echo "Error: could not determine versionCode / versionName." >&2
  exit 1
fi

safe_version="$(printf '%s' "$version_name" | tr -cd 'A-Za-z0-9._-')"
apk_filename="calmaphone-do-${safe_version}.apk"
apk_url="${base_url}/${apk_filename}"

mkdir -p "$out_dir"
dest_apk="${out_dir}/${apk_filename}"
cp -f "$apk_path" "$dest_apk"

size_bytes="$(wc -c < "$dest_apk" | tr -d '[:space:]')"
apk_sha256_hex="$(sha256sum "$dest_apk" | awk '{print tolower($1)}')"

# URL-safe base64 without padding of the raw APK SHA-256 digest (Android Enterprise package checksum)
package_checksum="$(openssl dgst -sha256 -binary "$dest_apk" | base64 | tr -d '\n=' | tr '+/' '-_')"

# URL-safe base64 without padding of the signing certificate SHA-256 digest (Android Enterprise signature checksum)
signature_checksum=""
if [[ -n "$apksigner_bin" ]]; then
  sig_hex="$("$apksigner_bin" verify --print-certs "$dest_apk" 2>/dev/null | sed -n 's/.*certificate SHA-256 digest: \([0-9a-fA-F]\{64\}\).*/\1/p' | awk 'NR==1{line=$0} END{print line}' || true)"
  if [[ -n "$sig_hex" ]]; then
    signature_checksum="$(python3 -c 'import base64, sys; print(base64.urlsafe_b64encode(bytes.fromhex(sys.argv[1])).decode().rstrip("="))' "$sig_hex")"
  fi
fi

if [[ -z "$signature_checksum" ]] && command -v keytool >/dev/null 2>&1; then
  sig_colon="$(keytool -printcert -jarfile "$dest_apk" 2>/dev/null | awk '/SHA256:/ && !found {print $2; found=1}' || true)"
  if [[ -n "$sig_colon" ]]; then
    sig_hex="$(printf '%s' "$sig_colon" | tr -d ':')"
    signature_checksum="$(python3 -c 'import base64, sys; print(base64.urlsafe_b64encode(bytes.fromhex(sys.argv[1])).decode().rstrip("="))' "$sig_hex")"
  fi
fi

# Sign the OTA manifest (format: <payload_b64url>.<ecdsa_sig_b64url>)
sign_args=(
  --key "$key_path"
  --seq "$seq"
  --version-code "$version_code"
  --version-name "$version_name"
  --apk-url "$apk_url"
  --apk-sha256 "$apk_sha256_hex"
  --size-bytes "$size_bytes"
  --flavor deviceOwner
  --min-version "$min_version"
  --notes "$notes"
)
if [[ "$kill_switch" == "true" ]]; then
  sign_args+=(--kill-switch)
fi

"$SIGN_SCRIPT" "${sign_args[@]}" > "${out_dir}/latest.manifest"

built_at_utc="$(date -u +"%Y-%m-%dT%H:%M:%SZ")"

# Write provisioning.json (consumed by website/provision/ for QR OOBE and WebUSB ADB activation)
python3 - "${out_dir}/provisioning.json" \
  "$package_name" "$admin_receiver" "$seq" "$version_code" "$version_name" \
  "$apk_filename" "$apk_url" "$apk_sha256_hex" "$package_checksum" \
  "$signature_checksum" "$size_bytes" "$notes" "$built_at_utc" <<'PY'
import json, sys
out_file = sys.argv[1]
data = {
    "schemaVersion": 1,
    "product": "CalmaPhone",
    "flavor": "deviceOwner",
    "packageName": sys.argv[2],
    "adminReceiver": sys.argv[3],
    "seq": int(sys.argv[4]),
    "versionCode": int(sys.argv[5]),
    "versionName": sys.argv[6],
    "apkFile": sys.argv[7],
    "apkUrl": sys.argv[8],
    "apkSha256Hex": sys.argv[9],
    "packageChecksum": sys.argv[10],
    "signatureChecksum": sys.argv[11],
    "sizeBytes": int(sys.argv[12]),
    "releaseNotes": sys.argv[13],
    "builtAtUtc": sys.argv[14]
}
with open(out_file, "w", encoding="utf-8") as f:
    json.dump(data, f, indent=2, ensure_ascii=False)
    f.write("\n")
PY

echo "Published CalmaPhone Device Owner release to: $out_dir"
echo "  APK:               $dest_apk ($size_bytes bytes)"
echo "  OTA manifest:      ${out_dir}/latest.manifest (seq=$seq, v$version_name / $version_code)"
echo "  Provisioning JSON: ${out_dir}/provisioning.json"
echo "  APK SHA-256 (hex): $apk_sha256_hex"
echo "  Package checksum:  $package_checksum"
echo "  Cert checksum:     ${signature_checksum:-<unsigned or no apksigner/keytool>}"
