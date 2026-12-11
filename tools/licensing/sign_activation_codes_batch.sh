#!/usr/bin/env bash
# Issues device-bound Premium activation codes in batch, for fleet onboarding (T-192).
#
#   ./tools/licensing/sign_activation_codes_batch.sh --key license_private.pem \
#       --csv devices.csv --serial-prefix ORDER-2026-10 [--expires YYYY-MM-DD | --never]
#
# devices.csv: one row per phone, "device_id" or "device_id,serial". Blank lines and lines
# starting with # are skipped. Rows without a serial get "<prefix>-NNN" (NNN = row counter).
# Output on stdout, one row per code: device_id,serial,code  -- keep it with the order records:
# the serial is the revocation handle.
#
# Only device-bound codes: a "*" device id is refused; universal codes go through
# sign_activation_code.sh and its explicit SEC-09 flags.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"

key=""
csv=""
prefix=""
expiry_args=(--never)

usage() { sed -n '2,13p' "$0" | sed 's/^# \{0,1\}//'; exit 1; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --key) key="$2"; shift 2 ;;
    --csv) csv="$2"; shift 2 ;;
    --serial-prefix) prefix="$2"; shift 2 ;;
    --expires) expiry_args=(--expires "$2"); shift 2 ;;
    --never) expiry_args=(--never); shift ;;
    -h|--help) usage ;;
    *) echo "Unknown argument: $1" >&2; usage ;;
  esac
done

[[ -n "$key" && -n "$csv" && -n "$prefix" ]] || usage
[[ -r "$csv" ]] || { echo "Cannot read CSV: $csv" >&2; exit 1; }

row=0
while IFS=, read -r device serial _ || [[ -n "${device:-}" ]]; do
  device="$(echo "${device:-}" | tr -d '[:space:]')"
  serial="$(echo "${serial:-}" | tr -d '[:space:]')"
  [[ -z "$device" || "$device" == \#* ]] && continue
  if [[ "$device" == "*" ]]; then
    echo "Refusing any-device row in $csv; use sign_activation_code.sh for universal codes." >&2
    exit 1
  fi
  row=$((row + 1))
  [[ -n "$serial" ]] || serial="$(printf '%s-%03d' "$prefix" "$row")"
  code="$("$here/sign_activation_code.sh" --key "$key" --serial "$serial" --device "$device" "${expiry_args[@]}")"
  echo "$device,$serial,$code"
done < "$csv"

if [[ "$row" -eq 0 ]]; then
  echo "No device rows found in $csv" >&2
  exit 1
fi
