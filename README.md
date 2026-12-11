# CalmaPhone

<p align="center">
  <img src="artwork/calma_icon_512.png" alt="CalmaPhone icon" width="128" height="128" />
</p>

<p align="center">
  <strong>A complete, dignified Android phone environment for older adults — free and open source (GPL-3.0).</strong><br/>
  <em>Simplicity without infantilizing. Clean typography, tactile elevation, high-contrast Light (default) &amp; OLED Dark themes.</em>
</p>

<p align="center">
  <a href="https://mapons.github.io/calmaPhone/">Website &amp; Screenshots</a> ·
  <a href="https://mapons.github.io/calmaPhone/provision/">Browser Installer (QR &amp; WebUSB)</a> ·
  <a href="LICENSE">License: GPL-3.0</a> ·
  <a href="docs/PROVISIONING.md">Provisioning Guide</a>
</p>

---

## Screenshots (Light default & Dark OLED)

| Home (Light — default) | Phone (Light) | Incoming Call (Light) | Home (Dark OLED) |
| :---: | :---: | :---: | :---: |
| <img src="website/assets/screenshots/es/light/01_home.webp" width="190" alt="Home Light" /> | <img src="website/assets/screenshots/es/light/02_phone.webp" width="190" alt="Phone Light" /> | <img src="website/assets/screenshots/es/light/03_incoming_call.webp" width="190" alt="Incoming Call Light" /> | <img src="website/assets/screenshots/es/dark/01_home.webp" width="190" alt="Home Dark" /> |

Full interactive gallery (Spanish, Catalan, and English, Light & Dark): **https://mapons.github.io/calmaPhone/**

---

## Why CalmaPhone?

Most senior-friendly Android apps treat older adults with childish clip-art or only wrap a home-screen launcher while leaving raw Android screens everywhere else. **CalmaPhone** (`org.calmaphone.app`) is an integrated suite built around one consistent, respectful adult interaction model:

- **Calma Phone:** Large-print contact directory, one-tap calling, full-screen incoming calls (single tap to answer, no swiping), and side-key ringer protection (gripping the volume keys never silences an incoming call).
- **Calma WA:** One-tap WhatsApp voice notes, video calls, and audio calls for each contact, plus clear unread summaries.
- **Calma Photos & Calma Camera:** Zero-menu photo gallery and single-button camera.
- **Calma ID & Calma Map:** Name, home address, emergency contacts, and one-tap route home.
- **Anti-Scam Shield:** Clear unknown-caller warning banner, optional family verification phrase, automatic banking/selected-app lock during active phone calls (*anti-vishing*), and suspicious SMS link filtering in `deviceOwner` mode.
- **"Expecting a call" 3-hour window:** Temporarily allow unknown callers (e.g., doctor or delivery) while contacts-only call filtering is active, automatically re-engaging protection after 3 hours.
- **Configurable selective auto-answer:** Off by default; optionally rings 4 seconds with an on-screen notice before answering trusted contacts on speakerphone.
- **Zero accidental silence:** Automatically restores accidental mute, zero volume, or Do Not Disturb.
- **PIN-protected caregiver settings:** Every feature and permission is modular and guarded behind a salted PIN hash.

---

## Two Build Flavors

Both flavors compile from the same codebase (`org.calmaphone.app`) with **zero obfuscation** and **zero proprietary Google Play Billing SDK**:

| Feature | `play` (Standard / Offline) | `deviceOwner` (Managed / Kiosk) |
| :--- | :---: | :---: |
| Integrated Phone, Contacts, WA, Camera, Gallery, ID, Map | Yes | Yes |
| Anti-Scam Shield, 3h Doctor Window, Selective Auto-Answer | Yes | Yes |
| `INTERNET` permission | **None** | HTTPS only (optional ECDSA-signed OTA) |
| `READ_CALL_LOG` permission | **None** (private local history) | Yes |
| SMS app + Anti-Smishing filter | No | Yes |
| Device Owner policies (anti-tamper, Doze, Airplane/Locale lock) | No | Yes |
| Browser QR OOBE & WebUSB ADB provisioning | — | Yes |

---

## Building from Source

Requires **JDK 17** (auto-provisioned via Gradle toolchain) and Android SDK (`compileSdk 36`, `minSdk 23`).

```bash
# Debug APKs (works immediately after clone, no keystore needed)
./gradlew assemblePlayDebug
./gradlew assembleDeviceOwnerDebug

# Full unit test suite (both flavors)
./gradlew -PallowDebugSignedRelease testPlayDebugUnitTest testDeviceOwnerDebugUnitTest

# Static checks (Android Lint + Detekt)
./gradlew -PallowDebugSignedRelease lintPlayDebug lintDeviceOwnerDebug detekt
```

For signed release builds and Device Owner OTA / QR checksums, see [`docs/SIGNING.md`](docs/SIGNING.md) and [`docs/PROVISIONING.md`](docs/PROVISIONING.md).

---

## Three Installation Modes

Visit **https://mapons.github.io/calmaPhone/provision/** (no server, runs locally in your browser):

1. **Mode 1 — Install WITHOUT Device Owner (try in 1 minute, zero wipe):**
   - Download `calmaphone-standard-<ver>.apk` straight on the phone and walk through the built-in guided permission wizard (zero `INTERNET`, zero `READ_CALL_LOG`, uninstall anytime; Google Play release planned as well).
   - Or connect over USB in Chrome/Edge (WebUSB) to install the Standard APK and grant permissions/roles automatically without removing Google accounts.
2. **Mode 2 — Install AS Device Owner (full lock-down, SMS anti-smishing & signed OTA):**
   - **Factory QR Code (OOBE):** 6 taps on the Android welcome screen — Wi-Fi credentials stay 100% local in your browser.
   - **WebUSB ADB:** Live account preflight, SHA-256 verification, and `dpm set-device-owner` with Android 14+ post-wipe retries.
3. **Mode 3 — Upgrade a Standard install to Device Owner (keeps your settings):**
   - Because both flavors share `org.calmaphone.app` and the same signing certificate, connect over WebUSB, temporarily remove any blocking accounts shown by the diagnostics panel, upgrade in-place to `calmaphone-do-<ver>.apk`, activate Device Owner, and re-add Google/WhatsApp via *Maintenance Mode (5 min)*.

Or use the CLI scripts directly:

```bash
# Provision Device Owner over USB CLI
./install_device_owner.sh

# Build, sign, and stage both APKs + version.json + signed latest.manifest for the website
./tools/release/build_and_publish_release.sh \
  --ota-key ~/calmaphone-keys/license_private.pem \
  --seq 1 \
  --notes "CalmaPhone release"
```

---

## Project Structure

- `app/` — Kotlin + Jetpack Compose Android application (`play` & `deviceOwner` flavors)
- `artwork/` — Master SVGs, zero-dependency Java2D icon renderer (`artwork/RenderAssets.java`), and store screenshots (Light & Dark, ES/CA/EN)
- `website/` — Static landing page + client-side QR/WebUSB provisioning hub deployed to GitHub Pages
- `tools/` — Release packaging, ECDSA OTA signing, store capture pipeline, and ADB smoke tests
- `docs/` — Provisioning, signing, privacy, and E2E test guides

---

## License

CalmaPhone is free software licensed under the **GNU General Public License v3.0 (GPL-3.0)**. See [`LICENSE`](LICENSE) for the full text.
