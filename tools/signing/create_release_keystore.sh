#!/usr/bin/env bash
# Creates the release signing keystore for CalmaPhone:
#
#   ./tools/signing/create_release_keystore.sh [output-dir]
#
#  - RSA 4096, SHA-384 signature, valid 40 years. Google Play requires the certificate to expire
#    after 22 October 2033; a long validity is what lets the same key sign kiosk installs and
#    Play uploads for the life of the product.
#  - Generated OUTSIDE the repository (default: ~/calma-keys, next to the licensing key), never
#    committed. The keystore and its two passwords go into a password manager; every machine that
#    builds a release gets them from there (see docs/SIGNING.md).
#
# The script prompts for the passwords (keytool does), prints the certificate fingerprint to
# record in docs/SIGNING.md, and prints the four lines to put in local.properties or in the
# environment of a CI runner.
set -euo pipefail

out_dir="${1:-$HOME/calma-keys}"
alias_name="calmaphone"
keystore="$out_dir/release.keystore"

if ! command -v keytool >/dev/null 2>&1; then
  echo "keytool not found: install a JDK (17) or put its bin/ on PATH" >&2
  exit 1
fi
if [[ -e "$keystore" ]]; then
  echo "Refusing to overwrite existing $keystore" >&2
  exit 1
fi

mkdir -p "$out_dir"
chmod 700 "$out_dir"

# 40 years. Play App Signing accepts any validity past 2033-10-22; kiosks installed today must
# still be updatable when the product is old.
keytool -genkeypair \
  -keystore "$keystore" \
  -alias "$alias_name" \
  -keyalg RSA -keysize 4096 -sigalg SHA384withRSA \
  -validity 14600 \
  -dname "CN=CalmaPhone, OU=Open Source, O=CalmaPhone, C=ES"
chmod 600 "$keystore"

echo
echo "Keystore: $keystore   (alias: $alias_name)"
echo
echo "Certificate fingerprint (record it in docs/SIGNING.md; it is not a secret):"
keytool -list -v -keystore "$keystore" -alias "$alias_name" 2>/dev/null | grep -E 'SHA256:|Valid from' | sed 's/^[[:space:]]*/  /'
echo
echo "Put these in local.properties (or export them in the CI environment) on every machine that"
echo "builds a release; the passwords come from the password manager, never from a tracked file:"
echo
echo "RELEASE_STORE_FILE=$keystore"
echo "RELEASE_STORE_PASSWORD=<the store password you just typed>"
echo "RELEASE_KEY_ALIAS=$alias_name"
echo "RELEASE_KEY_PASSWORD=<the key password you just typed>"
echo
echo "Next: back up $keystore and both passwords in two separate secure places (see docs/SIGNING.md)."
