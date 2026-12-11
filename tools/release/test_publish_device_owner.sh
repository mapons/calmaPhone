#!/usr/bin/env bash
# Automated test for tools/release/publish_device_owner.sh.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PUBLISH_SCRIPT="$SCRIPT_DIR/publish_device_owner.sh"

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

# Generate temporary ECDSA P-256 keypair
openssl ecparam -name prime256v1 -genkey -noout -out "$tmp/priv.pem" 2>/dev/null
openssl ec -in "$tmp/priv.pem" -pubout -out "$tmp/pub.pem" 2>/dev/null

# Create deterministic dummy APK binary
printf 'PK\003\004CalmaPhoneDummyApkPayloadForReleaseScriptTest' > "$tmp/test.apk"
out_dir="$tmp/updates"

"$PUBLISH_SCRIPT" \
  --apk "$tmp/test.apk" \
  --key "$tmp/priv.pem" \
  --seq 7 \
  --version-code 42 \
  --version-name "2.1.0" \
  --base-url "https://mapons.github.io/calmaPhone/updates" \
  --notes "Test release" \
  --out-dir "$out_dir"

[[ -f "$out_dir/calmaphone-do-2.1.0.apk" ]] || { echo "FAIL: APK missing"; exit 1; }
[[ -f "$out_dir/latest.manifest" ]] || { echo "FAIL: latest.manifest missing"; exit 1; }
[[ -f "$out_dir/provisioning.json" ]] || { echo "FAIL: provisioning.json missing"; exit 1; }

# Verify ECDSA signature of latest.manifest using OpenSSL
manifest="$(tr -d '\n' < "$out_dir/latest.manifest")"
payload_b64="${manifest%%.*}"
sig_b64="${manifest##*.}"

python3 - "$sig_b64" "$tmp/sig.der" <<'PY'
import base64, sys
s = sys.argv[1]
s += "=" * ((4 - len(s) % 4) % 4)
with open(sys.argv[2], "wb") as f:
    f.write(base64.urlsafe_b64decode(s))
PY

printf '%s' "$payload_b64" | openssl dgst -sha256 -verify "$tmp/pub.pem" -signature "$tmp/sig.der" >/dev/null

# Verify provisioning.json and payload_b64 match
python3 - "$out_dir/provisioning.json" "$payload_b64" "$out_dir/calmaphone-do-2.1.0.apk" <<'PY'
import base64, hashlib, json, sys

with open(sys.argv[1], "r", encoding="utf-8") as f:
    prov = json.load(f)

p = sys.argv[2]
p += "=" * ((4 - len(p) % 4) % 4)
manifest = json.loads(base64.urlsafe_b64decode(p).decode("utf-8"))

raw = open(sys.argv[3], "rb").read()
expected_hex = hashlib.sha256(raw).hexdigest()
expected_pkg_b64 = base64.urlsafe_b64encode(hashlib.sha256(raw).digest()).decode().rstrip("=")

assert prov["product"] == "CalmaPhone"
assert prov["packageName"] == "org.calmaphone.app"
assert prov["adminReceiver"] == "org.calmaphone.app/.core.admin.LauncherDeviceAdminReceiver"
assert prov["versionCode"] == 42
assert prov["versionName"] == "2.1.0"
assert prov["apkSha256Hex"] == expected_hex
assert prov["packageChecksum"] == expected_pkg_b64
assert prov["apkUrl"] == "https://mapons.github.io/calmaPhone/updates/calmaphone-do-2.1.0.apk"
assert manifest["seq"] == 7
assert manifest["flavor"] == "deviceOwner"
assert manifest["apkSha256"] == expected_hex
assert manifest["apkUrl"] == prov["apkUrl"]
print("PASS: publish_device_owner.sh verified end-to-end")
PY
