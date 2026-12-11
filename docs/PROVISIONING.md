# Android Enterprise Device Owner Provisioning Guide

This document describes the secure QR provisioning workflow for Calma Launcher on Android Enterprise devices (OOBE Method 1).

---

## 1. Overview & Security Architecture

Calma Launcher operates as a **Fully Managed Device (Device Owner)**. Provisioning configures the device directly from a factory-reset state without requiring a Google Account or user intervention.

### Security Hardening (T-164 / PV-02, PV-03, PV-06)
1. **Dual Checksum Pinning (`PV-06`)**:
   - `PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM`: Base64url SHA-256 digest of the signing certificate.
   - `PROVISIONING_DEVICE_ADMIN_PACKAGE_CHECKSUM`: Base64url SHA-256 digest of the APK file binary.
   - Pinning both checksums guarantees that even on local HTTP networks, same-key APK substitutions (e.g. downgrades or flavor swaps) are strictly rejected by `ManagedProvisioning`.

2. **TLS & Plain HTTP Protection (`PV-06`)**:
   - `provisioning_server.py` enforces TLS by default (`--tls` or `--cert`/`--key`).
   - Plain HTTP is disabled by default. Testing over plaintext HTTP on a trusted LAN requires explicitly passing `--insecure`.

3. **Randomized QR Endpoint Path (`PV-06`)**:
   - The QR code image and web viewer are served behind a cryptographically randomized token path:
     `https://<server-ip>:<port>/<random-token>/`
   - Static endpoints (`/`, `/qr.png`, `/provisioning_qr.png`) return `404 Not Found`, preventing unauthorized LAN discovery of Wi-Fi credentials embedded in the QR payload.

4. **Single-Use (`--once`) & Credential Expiration**:
   - With `--once`, the server shuts down automatically once the APK binary has been successfully delivered.
   - Upon APK download completion, the web QR endpoint returns `410 Gone`, expiring the Wi-Fi credentials.

5. **Interface Binding**:
   - By default, the server binds only to the specific local network interface IP rather than `0.0.0.0`, minimizing exposure across multi-homed devices.

6. **Truthful Compliance Screen (`PolicyComplianceActivity`, `PV-02`)**:
   - Performs real execution and verification of Device Owner policies (`isDeviceOwner`, `setAsDefaultLauncher`, `applyInitialProvisioningPolicies`).
   - Reflects policy failures in red without displaying false success checkmarks.
   - Provides an interactive retry mechanism (`RETRY`) on failure.
   - Guarantees idempotent completion (`AtomicBoolean`).

7. **Modes & Back Handling (`GetProvisioningActivity`, `PV-03`)**:
   - Validates `EXTRA_PROVISIONING_ALLOWED_PROVISIONING_MODES` (API 31+); flags incompatible profile-only modes.
   - Intercepts Back navigation with a warning dialog explaining that cancelling setup at this stage requires a factory reset.

---

## 2. Setting Up the Provisioning Server

### Prerequisites
- Python 3.9+ with `pip install qrcode pillow`
- Android SDK build-tools (for `apksigner` and `aapt`)
- Release APK built via `./gradlew assembleDeviceOwnerRelease`

### Configuration (`provisioning_config.json`)
Create `provisioning_config.json` (or copy from `provisioning_config.example.json`):
```json
{
  "server_port": 8000,
  "server_ip": "192.168.1.100",
  "wifi_ssid": "SeniorHomeWiFi",
  "wifi_password": "SecretPassword123",
  "wifi_security": "WPA",
  "timezone": "Europe/Madrid"
}
```

### Running the Server

#### Option A: TLS Mode (Recommended for Production / Managed Environments)
```bash
# Auto-generate a self-signed TLS certificate:
python3 provisioning_server.py --tls --once

# Or supply custom enterprise certificates:
python3 provisioning_server.py --cert /path/to/cert.pem --key /path/to/key.pem --once
```

#### Option B: Insecure LAN Development / Testing Mode
```bash
# When testing on an isolated development LAN without TLS certificates:
python3 provisioning_server.py --insecure --once
```

The terminal will print:
1. JSON provisioning payload with dual SHA-256 checksums.
2. Terminal ASCII QR code for direct scanning.
3. Secure tokenized web URL for viewing the QR code in a browser:
   `http(s)://<ip>:8000/<token>/`

---

## 3. Provisioning the Device (OOBE)

1. **Factory Reset**: Ensure the device is on the initial Android setup welcome screen ("Hello" / "Start").
2. **Trigger QR Scanner**: Tap **6 times rapidly** on any empty space of the welcome screen.
3. **Camera QR Reader**: The system Android Enterprise camera scanner will open.
4. **Scan QR**: Point the camera at the QR code (displayed in terminal or web viewer).
5. **Automated Setup**:
   - The device automatically connects to the Wi-Fi network specified in the QR code.
   - It downloads the APK and verifies both the file checksum and signing certificate checksum.
   - Android Enterprise launches `GetProvisioningActivity` to confirm fully managed device mode.
   - Android Enterprise completes setup and transitions to `PolicyComplianceActivity`, which applies and verifies all Device Owner policies with real-time truthful feedback.
