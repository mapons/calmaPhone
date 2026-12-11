#!/usr/bin/env bash
# Prints the certificate that signs a build, so it can be compared with docs/SIGNING.md and
# with the Play Console (Setup > App signing) before uploading.
#
#   ./tools/signing/print_signing_info.sh                       # the keystore named in local.properties
#   ./tools/signing/print_signing_info.sh path/to/app.apk       # a built APK or AAB
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/../.."

if [[ $# -ge 1 ]]; then
  file="$1"
  case "$file" in
    *.apk)
      keytool -printcert -jarfile "$file" | grep -E 'Owner|Valid|SHA256|Signature algorithm|Subject Public Key'
      ;;
    *.aab)
      # An AAB is a zip whose META-INF holds the upload-key signature.
      tmp="$(mktemp -d)"
      unzip -q -o "$file" 'META-INF/*.RSA' 'META-INF/*.EC' -d "$tmp" 2>/dev/null || true
      sig="$(find "$tmp/META-INF" -type f \( -name '*.RSA' -o -name '*.EC' \) | head -1)"
      [[ -n "$sig" ]] || { echo "No signature block found in $file (unsigned bundle?)" >&2; exit 1; }
      keytool -printcert -file "$sig" | grep -E 'Owner|Valid|SHA256|Signature algorithm|Subject Public Key'
      rm -rf "$tmp"
      ;;
    *) echo "Expected an .apk or .aab" >&2; exit 1 ;;
  esac
  exit 0
fi

prop() { grep -E "^$1=" local.properties 2>/dev/null | head -1 | cut -d= -f2- ; }
store="${RELEASE_STORE_FILE:-$(prop RELEASE_STORE_FILE)}"
alias_name="${RELEASE_KEY_ALIAS:-$(prop RELEASE_KEY_ALIAS)}"
password="${RELEASE_STORE_PASSWORD:-$(prop RELEASE_STORE_PASSWORD)}"
[[ -n "$store" && -n "$alias_name" ]] || { echo "RELEASE_STORE_FILE / RELEASE_KEY_ALIAS not set (local.properties or environment)" >&2; exit 1; }
[[ -f "$store" ]] || store="$(pwd)/$store"
echo "Keystore: $store  alias: $alias_name"
keytool -list -v -keystore "$store" -alias "$alias_name" ${password:+-storepass "$password"} 2>/dev/null \
  | grep -E 'Owner|Valid|SHA256|Signature algorithm|Subject Public Key'
