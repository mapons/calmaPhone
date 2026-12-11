# CalmaPhone Static Releases & Updates Channel (`/updates/`)

This static directory serves **both signed APKs** (compiled from the same `org.calmaphone.app` package and signed with the **same release key** so Mode 3 upgrades keep all user settings) alongside the version catalog and signed OTA manifest:

| File | Consumer |
| :--- | :--- |
| `calmaphone-standard-<ver>.apk` | **Mode 1:** direct APK download on the phone or WebUSB install without Device Owner (zero `INTERNET`, zero `READ_CALL_LOG`, zero `BILLING`). |
| `calmaphone-do-<ver>.apk` | **Mode 2 & 3:** Factory QR OOBE, WebUSB Device Owner install, Standard → Device Owner upgrade, and silent nightly OTA updates. |
| `latest.manifest` | `OtaUpdateWorker` on Device Owner phones (detached ECDSA P-256 signature + SHA-256, checked nightly with random jitter between 02:00 and 05:00). |
| `version.json` | Unified catalog read by `website/index.html` and `website/provision/` (version, URLs, sizes, SHA-256, QR checksums). |
| `provisioning.json` | Backward-compatible Device Owner metadata for QR OOBE / WebUSB scripts. |
| `SHA256SUMS.txt` | Checksums for GitHub Releases and manual verification. |

## Publishing a Release (Local One-Command Script)

```bash
./tools/release/build_and_publish_release.sh \
  --ota-key ~/calmaphone-keys/license_private.pem \
  --seq 1 \
  --notes "Initial CalmaPhone open-source release"
```

This builds `assemblePlayRelease` and `assembleDeviceOwnerRelease`, embeds the matching ECDSA public key automatically, verifies both APKs share the same signing certificate, signs `latest.manifest`, and writes everything into `website/updates/`.

## Automatic Publishing on GitHub (Recommended)

Configure the five signing secrets documented in [`docs/SIGNING.md`](../../docs/SIGNING.md) and push a version tag (`git tag v1.8.0 && git push origin v1.8.0`) or run the **Release APKs & Publish Website** workflow manually in GitHub Actions. It compiles, signs, attaches the APKs to GitHub Releases, and deploys the complete `website/` (including `/updates/*.apk`) to `https://mapons.github.io/calmaPhone/` without storing binary `.apk` files in Git history.
