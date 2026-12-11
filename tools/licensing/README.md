# Activation codes (Premium, offline)

A provisioned kiosk usually has no Google account, so Google Play Billing cannot run on it. The
activation code is the second route to Premium: it is bought anywhere (web, another phone, a
support call), issued here, and pasted by the caregiver under **Admin > Premium**.

Codes are verified **offline** on the device with ECDSA P-256. The private key lives only with
whoever issues codes; the app embeds the public key at build time.

## One-time setup

```bash
./tools/licensing/generate_keys.sh ~/calma-keys        # never inside the repository
# then add the printed LICENSE_PUBLIC_KEY=... line to local.properties
```

`LICENSE_PUBLIC_KEY` reaches the app as `BuildConfig.LICENSE_PUBLIC_KEY`. A build without it
rejects every code (the Premium screen says so), which is the correct behaviour for a clone that
has no key. Losing the private key means no new codes can be issued for existing installs, so
back it up with the release keystore.

## Issuing a code

```bash
# Bound to one phone (the id is shown in Admin > Premium, with a Copy button), never expires:
./tools/licensing/sign_activation_code.sh --key ~/calma-keys/license_private.pem \
    --serial ORDER-2026-0042 --device 9774d56d682e549c --never

# Valid on any phone until a date (support / evaluation). SEC-09: an any-device code is a bearer
# token for every install, so it must carry an expiry and the explicit acknowledgement flag:
./tools/licensing/sign_activation_code.sh --key ~/calma-keys/license_private.pem \
    --serial SUPPORT-17 --any-device --expires 2027-12-31 --i-know-this-is-universal
```

The output is one line. It survives SMS and email; the app strips whitespace before verifying.

**Keep the serial with the order records.** The serial (`--serial`, the payload's `sn`) is the
revocation handle; issuing without recording who got which serial makes a leak unrecoverable.

## Issuing a fleet (batch)

```bash
# devices.csv: one row per phone, "device_id" or "device_id,serial" (# comments allowed)
./tools/licensing/sign_activation_codes_batch.sh --key ~/calma-keys/license_private.pem \
    --csv devices.csv --serial-prefix ORDER-2026-10 --expires 2030-06-30
```

Prints `device_id,serial,code` per row. Only device-bound codes: universal codes must go through
`sign_activation_code.sh` and its explicit flags.

## Revoking a leaked or refunded code

Add its serial to `app/src/main/assets/licensing/revoked_serials.json` and release (Play and/or
OTA). `ActivationCodeVerifier` re-checks the stored code on every entitlement evaluation, so the
update that carries the list kills the code (the Premium screen then says the code was cancelled).
Revocation only affects code grants; Google Play purchases never consult the list.

## Tool tests

```bash
./tools/licensing/tests/test_signing_tools.sh   # refusal matrix, payload, signature, batch
```

## Payload

`base64url({"v":1,"tier":"PREMIUM","dev":"<android-id>|*","exp":<epoch-seconds>|0,"sn":"<serial>"})`
followed by `.` and the base64url DER signature. `ActivationCodeVerifier` in
`core/licensing/` is the single reader; `ActivationCodeVerifierTest` carries a code produced by
this script as a fixture, so a change to either side fails the build rather than the field.

---

# OTA Update Manifests (Device Owner)

OTA update manifests for Device Owner units are authenticated using the same ECDSA P-256 keypair.
The manifest contains update metadata (sequence number, version code, SHA-256 hash, APK URL, etc.)
and is signed with a detached signature verified by `OtaManifestVerifier` before parsing.

## Signing an OTA Manifest

```bash
./tools/licensing/sign_ota_manifest.sh \
    --key ~/calma-keys/license_private.pem \
    --seq 1 \
    --version-code 102 \
    --version-name "1.0.2" \
    --apk-url "https://mapons.github.io/calmaPhone/ota/calma-1.0.2.apk" \
    --apk-sha256 "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855" \
    --size-bytes 25000000 \
    --flavor deviceOwner \
    --notes "Security hardening and bug fixes"
```

The output format is:
`base64url(payload) . base64url(ECDSA signature)`
verified by `OtaManifestVerifier` using `BuildConfig.LICENSE_PUBLIC_KEY`.

