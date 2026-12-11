#!/usr/bin/env bash
# T-192 / SEC-09: refusal matrix and output checks for the activation-code signing tools.
# Self-contained: generates a throwaway P-256 key pair in a temp dir. Run from anywhere:
#
#   ./tools/licensing/tests/test_signing_tools.sh
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
sign="$here/../sign_activation_code.sh"
batch="$here/../sign_activation_codes_batch.sh"

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

openssl ecparam -name prime256v1 -genkey -noout -out "$tmp/key.pem"
openssl ec -in "$tmp/key.pem" -pubout -out "$tmp/pub.pem" 2>/dev/null

failures=0
check() { # check <description> <expected-exit> <cmd...>
  local desc="$1" expected="$2"; shift 2
  local out rc=0
  out="$("$@" 2>&1)" || rc=$?
  if [[ "$rc" -eq "$expected" ]]; then
    echo "ok: $desc"
  else
    echo "FAIL: $desc (exit $rc, expected $expected)"; echo "$out" | sed 's/^/      /'
    failures=$((failures + 1))
  fi
}

b64url_decode() {
  local s="${1//-/+}"; s="${s//_//}" padding=""
  case $(( ${#s} % 4 )) in 2) padding="==" ;; 3) padding="=" ;; esac
  printf '%s%s' "$s" "$padding" | base64 -d
}

# --- Refusal matrix ---------------------------------------------------------------------------

check "device-bound + --never is allowed" 0 \
  "$sign" --key "$tmp/key.pem" --serial T-1 --device dev-1 --never
check "any-device without --expires is refused (even acknowledged)" 1 \
  "$sign" --key "$tmp/key.pem" --serial T-2 --any-device --never --i-know-this-is-universal
check "any-device with --expires but not acknowledged is refused" 1 \
  "$sign" --key "$tmp/key.pem" --serial T-3 --any-device --expires 2030-01-01
check "any-device with --expires and acknowledged is allowed" 0 \
  "$sign" --key "$tmp/key.pem" --serial T-4 --any-device --expires 2030-01-01 --i-know-this-is-universal
check "a missing --serial is refused" 1 \
  "$sign" --key "$tmp/key.pem" --device dev-1 --never

# --- Payload and signature of an issued code ----------------------------------------------------

code="$("$sign" --key "$tmp/key.pem" --serial ORDER-9 --device dev-9 --expires 2031-12-31)"
payload_b64="${code%%.*}"
signature_b64="${code##*.}"
payload="$(b64url_decode "$payload_b64")"

for want in '"v":1' '"tier":"PREMIUM"' '"dev":"dev-9"' '"sn":"ORDER-9"' '"exp":1956527999'; do
  if [[ "$payload" == *"$want"* ]]; then echo "ok: payload carries $want"; else
    echo "FAIL: payload missing $want -> $payload"; failures=$((failures + 1)); fi
done

b64url_decode "$signature_b64" > "$tmp/sig.bin"
if printf '%s' "$payload_b64" | openssl dgst -sha256 -verify "$tmp/pub.pem" -signature "$tmp/sig.bin" >/dev/null 2>&1; then
  echo "ok: signature verifies over the base64url payload text"
else
  echo "FAIL: signature does not verify"; failures=$((failures + 1))
fi

# --- Batch issuance ------------------------------------------------------------------------------

printf '%s\n' "# fleet A" "dev-a" "dev-b,CUSTOM-7" "dev-c" > "$tmp/devices.csv"
out="$("$batch" --key "$tmp/key.pem" --csv "$tmp/devices.csv" --serial-prefix ORDER-2026 --expires 2030-06-30)"
if [[ "$(echo "$out" | wc -l)" -eq 3 ]]; then echo "ok: batch issued 3 codes"; else
  echo "FAIL: batch output -> $out"; failures=$((failures + 1)); fi
echo "$out" | grep -q '^dev-a,ORDER-2026-001,' && echo "ok: generated serial uses the prefix" || { echo "FAIL: prefix serial"; failures=$((failures + 1)); }
echo "$out" | grep -q '^dev-b,CUSTOM-7,' && echo "ok: explicit serial is kept" || { echo "FAIL: explicit serial"; failures=$((failures + 1)); }

row_code="$(echo "$out" | grep '^dev-c,' | cut -d, -f3)"
row_payload="$(b64url_decode "${row_code%%.*}")"
if [[ "$row_payload" == *'"dev":"dev-c"'* ]]; then echo "ok: batch codes are device-bound"; else
  echo "FAIL: batch payload -> $row_payload"; failures=$((failures + 1)); fi

printf '%s\n' "*" > "$tmp/universal.csv"
check "batch refuses an any-device row" 1 \
  "$batch" --key "$tmp/key.pem" --csv "$tmp/universal.csv" --serial-prefix X --expires 2030-01-01
printf '%s\n' "# only comments" > "$tmp/empty.csv"
check "batch refuses a CSV with no device rows" 1 \
  "$batch" --key "$tmp/key.pem" --csv "$tmp/empty.csv" --serial-prefix X

# -------------------------------------------------------------------------------------------------

if [[ "$failures" -eq 0 ]]; then echo "All signing-tool tests passed."; else
  echo "$failures signing-tool test(s) FAILED."; exit 1; fi
