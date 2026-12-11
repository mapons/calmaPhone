#!/usr/bin/env bash
# End-to-end test for tools/release/build_and_publish_release.sh (skip-build mode with temp ECDSA key).
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

# Generate temporary ECDSA P-256 keypair
openssl ecparam -name prime256v1 -genkey -noout -out "$TMP_DIR/ota_private.pem" 2>/dev/null
openssl pkey -in "$TMP_DIR/ota_private.pem" -pubout -out "$TMP_DIR/ota_public.pem" 2>/dev/null

# Create deterministic dummy APKs for standard and deviceOwner flavors
printf 'dummy-calmaphone-standard-apk-v2.0.0\n' > "$TMP_DIR/play.apk"
printf 'dummy-calmaphone-device-owner-apk-v2.0.0\n' > "$TMP_DIR/do.apk"

"$SCRIPT_DIR/build_and_publish_release.sh" \
  --skip-build \
  --play-apk "$TMP_DIR/play.apk" \
  --do-apk "$TMP_DIR/do.apk" \
  --ota-key "$TMP_DIR/ota_private.pem" \
  --seq 3 \
  --version-code 30 \
  --version-name "2.0.0" \
  --base-url "https://mapons.github.io/calmaPhone/updates" \
  --notes "Unified dual-edition open-source release" \
  --out-dir "$TMP_DIR/updates"

# Verify every expected file exists
for f in \
  "calmaphone-standard-2.0.0.apk" \
  "calmaphone-do-2.0.0.apk" \
  "latest.manifest" \
  "provisioning.json" \
  "version.json" \
  "SHA256SUMS.txt"; do
  [[ -s "$TMP_DIR/updates/$f" ]] || { echo "FAIL: missing $f" >&2; exit 1; }
done

# Verify SHA256SUMS.txt validates cleanly
(cd "$TMP_DIR/updates" && sha256sum -c SHA256SUMS.txt >/dev/null)

# Verify version.json + ECDSA signature on latest.manifest
python3 - "$TMP_DIR/updates" "$TMP_DIR/ota_public.pem" <<'PY'
import base64, hashlib, json, subprocess, sys, tempfile
from pathlib import Path

out = Path(sys.argv[1])
pub = Path(sys.argv[2])

ver = json.loads((out / "version.json").read_text(encoding="utf-8"))
assert ver["packageName"] == "org.calmaphone.app"
assert ver["versionCode"] == 30
assert ver["versionName"] == "2.0.0"
assert ver["seq"] == 3
assert ver["otaManifestUrl"] == "https://mapons.github.io/calmaPhone/updates/latest.manifest"

std = ver["editions"]["standard"]
do_ed = ver["editions"]["deviceOwner"]
assert std["apkUrl"] == "https://mapons.github.io/calmaPhone/updates/calmaphone-standard-2.0.0.apk"
assert do_ed["apkUrl"] == "https://mapons.github.io/calmaPhone/updates/calmaphone-do-2.0.0.apk"
assert std["apkSha256Hex"] == hashlib.sha256((out / std["apkFile"]).read_bytes()).hexdigest()
assert do_ed["apkSha256Hex"] == hashlib.sha256((out / do_ed["apkFile"]).read_bytes()).hexdigest()

# Verify detached ECDSA signature on latest.manifest
manifest = (out / "latest.manifest").read_text(encoding="utf-8").strip()
payload_b64, sig_b64 = manifest.split(".", 1)
pad = lambda s: s + "=" * (-len(s) % 4)
payload_raw = base64.urlsafe_b64decode(pad(payload_b64))
sig_raw = base64.urlsafe_b64decode(pad(sig_b64))
payload = json.loads(payload_raw.decode("utf-8"))
assert payload["seq"] == 3
assert payload["versionCode"] == 30
assert payload["apkSha256"] == do_ed["apkSha256Hex"]
assert payload["flavor"] == "deviceOwner"

with tempfile.NamedTemporaryFile(delete=False) as p_f, tempfile.NamedTemporaryFile(delete=False) as s_f:
    p_f.write(payload_b64.encode("ascii"))
    s_f.write(sig_raw)
    p_path, s_path = p_f.name, s_f.name

subprocess.run(["openssl", "dgst", "-sha256", "-verify", str(pub), "-signature", s_path, p_path], check=True)
print("PASS: build_and_publish_release.sh verified end-to-end")
PY
