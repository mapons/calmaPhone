# Release Signing, OTA Keys & Automated Web Publishing

CalmaPhone separates signing secrets completely from Git so anyone can clone and build debug APKs immediately, while release builds publish both signed APKs (`standard` + `deviceOwner`) and the ECDSA-signed OTA manifest automatically.

## 1. Android Release Keystore

Generate a release keystore **outside** the repository:

```bash
./tools/signing/create_release_keystore.sh ~/calmaphone-keys
```

> **Important:** Both `playRelease` (**Standard / Mode 1**) and `deviceOwnerRelease` (**Device Owner / Mode 2 & 3**) MUST be signed with this exact same keystore. Matching certificates allow Mode 3 (*Standard → Device Owner* upgrade) to keep contacts, preferences, and the caregiver PIN intact.

For local signed builds, add the four properties to your gitignored `local.properties`:

```properties
RELEASE_STORE_FILE=/absolute/path/to/release.keystore
RELEASE_STORE_PASSWORD=...
RELEASE_KEY_ALIAS=calmaphone
RELEASE_KEY_PASSWORD=...
```

## 2. ECDSA P-256 Keypair for Signed OTA Manifests (`deviceOwner`)

Generate an offline ECDSA P-256 keypair (outside the repository):

```bash
./tools/licensing/generate_keys.sh ~/calmaphone-keys
```

You do **not** need to paste `LICENSE_PUBLIC_KEY` manually when using `build_and_publish_release.sh`: the script automatically derives the public key from `--ota-key` and injects it into Gradle during compilation so every built `deviceOwner` APK trusts the exact `latest.manifest` signed in the same run.

## 3. One-Command Local Build, Sign & Publish

```bash
./tools/release/build_and_publish_release.sh \
  --ota-key ~/calmaphone-keys/license_private.pem \
  --seq 1 \
  --base-url https://mapons.github.io/calmaPhone/updates \
  --notes "Initial CalmaPhone open-source release"
```

This compiles both release APKs, verifies matching signing certificates, signs `website/updates/latest.manifest`, writes `website/updates/version.json`, `website/updates/provisioning.json`, and `website/updates/SHA256SUMS.txt`, and stages both APKs in `website/updates/`.

## 4. Automated GitHub Releases + GitHub Pages Deployment

To have `.github/workflows/release.yml` automatically compile both signed APKs, publish a GitHub Release, and deploy `https://mapons.github.io/calmaPhone/` with ready-to-install APKs (without committing `.apk` binaries to Git), add these 5 repository secrets in **GitHub → Settings → Secrets and variables → Actions**:

| Secret | Value |
| :--- | :--- |
| `RELEASE_KEYSTORE_BASE64` | Output of `base64 -w 0 ~/calmaphone-keys/release.keystore` |
| `RELEASE_STORE_PASSWORD` | Keystore password |
| `RELEASE_KEY_ALIAS` | Key alias (e.g. `calmaphone`) |
| `RELEASE_KEY_PASSWORD` | Key password |
| `OTA_PRIVATE_KEY_PEM` | Full contents of `~/calmaphone-keys/license_private.pem` |

Then either push a tag (`git tag v1.8.0 && git push origin v1.8.0`) or trigger **Actions → Release APKs & Publish Website → Run workflow**.
