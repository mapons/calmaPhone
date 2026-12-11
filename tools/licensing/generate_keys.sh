#!/usr/bin/env bash
# Generates the activation-code signing key pair (EC P-256).
#
#   ./tools/licensing/generate_keys.sh [output-dir]
#
# Writes <output-dir>/license_private.pem (KEEP SECRET, never commit) and prints the line to add
# to local.properties so the app embeds the public half. Regenerating the key invalidates every
# code issued with the old one, so back the private key up like the release keystore.
set -euo pipefail

out_dir="${1:-.}"
private="$out_dir/license_private.pem"
public="$out_dir/license_public.pem"

if [[ -e "$private" ]]; then
  echo "Refusing to overwrite existing $private" >&2
  exit 1
fi

mkdir -p "$out_dir"
openssl ecparam -name prime256v1 -genkey -noout -out "$private"
chmod 600 "$private"
openssl ec -in "$private" -pubout -out "$public" 2>/dev/null

# The app expects the DER-encoded SubjectPublicKeyInfo, base64 on one line.
public_b64="$(openssl ec -in "$private" -pubout -outform DER 2>/dev/null | base64 | tr -d '\n')"

echo "Private key: $private  (keep secret, never commit)"
echo "Public key:  $public"
echo
echo "Add this line to local.properties (and to the CI secrets that produce releases):"
echo
echo "LICENSE_PUBLIC_KEY=$public_b64"
