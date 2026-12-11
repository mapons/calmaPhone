#!/usr/bin/env bash
# End-to-end CalmaPhone release builder, signer, and static-web publisher.
#
# Compiles and signs BOTH APKs with the same signing key (required so Mode 3
# Standard -> Device Owner migration keeps existing settings), verifies their
# matching certificate fingerprint, signs the Device Owner OTA manifest with
# ECDSA P-256, and writes every file needed by the static website & OTA channel:
#
#   <out-dir>/calmaphone-standard-<ver>.apk   Mode 1 (Standard / offline, no Device Owner)
#   <out-dir>/calmaphone-do-<ver>.apk         Mode 2 & 3 (Device Owner, SMS + OTA)
#   <out-dir>/latest.manifest                 ECDSA-signed OTA manifest for Device Owner phones
#   <out-dir>/provisioning.json               Android Enterprise QR / WebUSB metadata
#   <out-dir>/version.json                    Unified catalog for website/index.html & provision/
#   <out-dir>/SHA256SUMS.txt                  Human-verifiable checksums for GitHub Releases
#
# Usage:
#   ./tools/release/build_and_publish_release.sh \
#       --ota-key ~/calmaphone-keys/license_private.pem \
#       --seq 1 \
#       [--out-dir website/updates] \
#       [--base-url https://mapons.github.io/calmaPhone/updates] \
#       [--notes "Release notes"] \
#       [--min-version 0] [--kill-switch] \
#       [--skip-build --play-apk <path> --do-apk <path>] \
#       [--allow-debug-signed]
#
# Signing credentials are read from local.properties or environment variables:
#   RELEASE_STORE_FILE, RELEASE_STORE_PASSWORD, RELEASE_KEY_ALIAS, RELEASE_KEY_PASSWORD
# LICENSE_PUBLIC_KEY is derived automatically from --ota-key so the compiled
# deviceOwner APK always trusts the exact OTA manifest signed in this run.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
PUBLISH_DO_SCRIPT="$SCRIPT_DIR/publish_device_owner.sh"

ota_key=""
seq=""
out_dir="$REPO_ROOT/website/updates"
base_url="https://mapons.github.io/calmaPhone/updates"
notes=""
min_version="0"
kill_switch="false"
skip_build="false"
play_apk=""
do_apk=""
allow_debug_signed="false"
version_code_override=""
version_name_override=""
package_name="org.calmaphone.app"
admin_receiver="org.calmaphone.app/.core.admin.LauncherDeviceAdminReceiver"

usage() { sed -n '2,32p' "$0" | sed 's/^# \{0,1\}//'; exit 1; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --ota-key|--key) ota_key="$2"; shift 2 ;;
    --seq) seq="$2"; shift 2 ;;
    --out-dir) out_dir="$2"; shift 2 ;;
    --base-url) base_url="${2%/}"; shift 2 ;;
    --notes) notes="$2"; shift 2 ;;
    --min-version) min_version="$2"; shift 2 ;;
    --kill-switch) kill_switch="true"; shift ;;
    --skip-build) skip_build="true"; shift ;;
    --play-apk) play_apk="$2"; shift 2 ;;
    --do-apk) do_apk="$2"; shift 2 ;;
    --allow-debug-signed) allow_debug_signed="true"; shift ;;
    --version-code) version_code_override="$2"; shift 2 ;;
    --version-name) version_name_override="$2"; shift 2 ;;
    -h|--help) usage ;;
    *) echo "Unknown argument: $1" >&2; usage ;;
  esac
done

[[ -n "$ota_key" && -n "$seq" ]] || usage
[[ -r "$ota_key" ]] || { echo "Error: cannot read OTA private key: $ota_key" >&2; exit 1; }
[[ -x "$PUBLISH_DO_SCRIPT" ]] || { echo "Error: missing executable $PUBLISH_DO_SCRIPT" >&2; exit 1; }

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

# 1. Derive ECDSA P-256 public key (base64 DER) from --ota-key so the compiled APK
#    always embeds the matching BuildConfig.LICENSE_PUBLIC_KEY.
derived_pub_key="$(openssl pkey -in "$ota_key" -pubout -outform DER 2>/dev/null | base64 | tr -d '\n')"
if [[ -z "$derived_pub_key" ]]; then
  echo "Error: failed to derive public key from $ota_key (is it a valid ECDSA P-256 PEM?)." >&2
  exit 1
fi
export LICENSE_PUBLIC_KEY="${LICENSE_PUBLIC_KEY:-$derived_pub_key}"

# 2. Build both signed release APKs unless --skip-build was supplied.
if [[ "$skip_build" == "false" ]]; then
  gradle_args=(--max-workers=2)
  if [[ "$allow_debug_signed" == "true" ]]; then
    gradle_args+=(-PallowDebugSignedRelease)
  fi
  echo "==> Building playRelease (Standard) and deviceOwnerRelease APKs..."
  (
    cd "$REPO_ROOT"
    ./gradlew "${gradle_args[@]}" assemblePlayRelease assembleDeviceOwnerRelease
  )
  play_apk="$REPO_ROOT/app/build/outputs/apk/play/release/app-play-release.apk"
  do_apk="$REPO_ROOT/app/build/outputs/apk/deviceOwner/release/app-deviceOwner-release.apk"
fi

[[ -r "$play_apk" ]] || { echo "Error: cannot read Standard (play) APK: $play_apk" >&2; exit 1; }
[[ -r "$do_apk" ]] || { echo "Error: cannot read Device Owner APK: $do_apk" >&2; exit 1; }

extract_cert_sha256_hex() {
  local apk="$1"
  local hex=""
  if [[ -n "$apksigner_bin" ]]; then
    hex="$("$apksigner_bin" verify --print-certs "$apk" 2>/dev/null \
      | sed -n 's/.*certificate SHA-256 digest: \([0-9a-fA-F]\{64\}\).*/\1/p' \
      | awk 'NR==1{line=$0} END{print line}' || true)"
  fi
  if [[ -z "$hex" ]] && command -v keytool >/dev/null 2>&1; then
    local colon
    colon="$(keytool -printcert -jarfile "$apk" 2>/dev/null | awk '/SHA256:/ && !found {print $2; found=1}' || true)"
    if [[ -n "$colon" ]]; then
      hex="$(printf '%s' "$colon" | tr -d ':')"
    fi
  fi
  printf '%s' "$hex" | tr '[:upper:]' '[:lower:]'
}

# 3. Verify signing certificate parity between Standard and Device Owner APKs.
#    Required for Mode 3 (upgrading Standard -> Device Owner while keeping settings).
std_cert_hex="$(extract_cert_sha256_hex "$play_apk")"
do_cert_hex="$(extract_cert_sha256_hex "$do_apk")"
if [[ -n "$std_cert_hex" && -n "$do_cert_hex" && "$std_cert_hex" != "$do_cert_hex" ]]; then
  echo "Error: Standard and Device Owner APKs are signed with DIFFERENT certificates!" >&2
  echo "  Standard:     $std_cert_hex" >&2
  echo "  Device Owner: $do_cert_hex" >&2
  exit 1
fi

# 4. Publish Device Owner APK + latest.manifest + provisioning.json via publish_device_owner.sh.
pub_args=(
  --apk "$do_apk"
  --key "$ota_key"
  --seq "$seq"
  --out-dir "$out_dir"
  --base-url "$base_url"
  --min-version "$min_version"
  --notes "$notes"
)
if [[ -n "$version_code_override" ]]; then pub_args+=(--version-code "$version_code_override"); fi
if [[ -n "$version_name_override" ]]; then pub_args+=(--version-name "$version_name_override"); fi
if [[ "$kill_switch" == "true" ]]; then pub_args+=(--kill-switch); fi

"$PUBLISH_DO_SCRIPT" "${pub_args[@]}"

# Read back normalized version info from provisioning.json written by publish_device_owner.sh
read -r version_code version_name do_apk_file do_apk_url do_sha256 do_pkg_csum do_sig_csum do_size built_at_utc <<< "$(python3 - "$out_dir/provisioning.json" <<'PY'
import json, sys
p = json.load(open(sys.argv[1], encoding="utf-8"))
print(
    p["versionCode"],
    p["versionName"],
    p["apkFile"],
    p["apkUrl"],
    p["apkSha256Hex"],
    p["packageChecksum"],
    p["signatureChecksum"] or "-",
    p["sizeBytes"],
    p["builtAtUtc"],
)
PY
)"
[[ "$do_sig_csum" == "-" ]] && do_sig_csum=""

# 5. Copy and checksum Standard (play) APK
safe_version="$(printf '%s' "$version_name" | tr -cd 'A-Za-z0-9._-')"
std_apk_file="calmaphone-standard-${safe_version}.apk"
std_dest_apk="${out_dir}/${std_apk_file}"
cp -f "$play_apk" "$std_dest_apk"

std_size="$(wc -c < "$std_dest_apk" | tr -d '[:space:]')"
std_sha256="$(sha256sum "$std_dest_apk" | awk '{print tolower($1)}')"
std_apk_url="${base_url}/${std_apk_file}"
ota_manifest_url="${base_url}/latest.manifest"

# 6. Write unified version.json consumed by website/index.html & website/provision/
python3 - "$out_dir/version.json" \
  "$package_name" "$admin_receiver" "$seq" "$version_code" "$version_name" \
  "$ota_manifest_url" "$do_cert_hex" "$notes" "$built_at_utc" \
  "$std_apk_file" "$std_apk_url" "$std_sha256" "$std_size" \
  "$do_apk_file" "$do_apk_url" "$do_sha256" "$do_pkg_csum" "$do_sig_csum" "$do_size" <<'PY'
import json, sys

(
    out_file,
    package_name, admin_receiver, seq, version_code, version_name,
    ota_manifest_url, cert_sha256, notes, built_at_utc,
    std_file, std_url, std_sha, std_size,
    do_file, do_url, do_sha, do_pkg_csum, do_sig_csum, do_size,
) = sys.argv[1:]

catalog = {
    "schemaVersion": 1,
    "product": "CalmaPhone",
    "packageName": package_name,
    "adminReceiver": admin_receiver,
    "seq": int(seq),
    "versionCode": int(version_code),
    "versionName": version_name,
    "otaManifestUrl": ota_manifest_url,
    "signingCertSha256Hex": cert_sha256,
    "releaseNotes": notes,
    "builtAtUtc": built_at_utc,
    "editions": {
        "standard": {
            "flavor": "play",
            "apkFile": std_file,
            "apkUrl": std_url,
            "apkSha256Hex": std_sha,
            "sizeBytes": int(std_size),
        },
        "deviceOwner": {
            "flavor": "deviceOwner",
            "apkFile": do_file,
            "apkUrl": do_url,
            "apkSha256Hex": do_sha,
            "packageChecksum": do_pkg_csum,
            "signatureChecksum": do_sig_csum,
            "sizeBytes": int(do_size),
        },
    },
}

with open(out_file, "w", encoding="utf-8") as f:
    json.dump(catalog, f, indent=2, ensure_ascii=False)
    f.write("\n")
PY

# 7. Write SHA256SUMS.txt for GitHub Releases / manual verification
(
  cd "$out_dir"
  sha256sum "$std_apk_file" "$do_apk_file" latest.manifest version.json provisioning.json > SHA256SUMS.txt
)

echo ""
echo "=================================================================="
echo "CalmaPhone unified release ready in: $out_dir"
echo "=================================================================="
echo "  Standard APK (Mode 1):     $std_dest_apk ($std_size bytes)"
echo "  Device Owner APK (2 & 3):  ${out_dir}/${do_apk_file} ($do_size bytes)"
echo "  OTA Manifest (signed):     ${out_dir}/latest.manifest"
echo "  Unified version catalog:   ${out_dir}/version.json"
echo "  Enterprise QR metadata:    ${out_dir}/provisioning.json"
echo "  Checksums:                 ${out_dir}/SHA256SUMS.txt"
echo "  Signing cert SHA-256:      ${do_cert_hex:-<unsigned>}"
echo "  Embedded OTA public key:   ${LICENSE_PUBLIC_KEY:0:28}..."
