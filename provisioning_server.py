#!/usr/bin/env python3
"""
provisioning_server.py
Generates the Android Enterprise QR code with the SHA-256 checksum of the APK signature and file
and serves the binary through a local HTTP/HTTPS server optimised for OOBE provisioning.

Dependencies:
    pip install qrcode pillow
"""

import os
import sys
import re
import json
import socket
import shutil
import base64
import hashlib
import argparse
import subprocess
import http.server
import socketserver
import secrets
import tempfile
import threading
import ssl
import datetime

# ==============================================================================
# ⚙️ NETWORK AND PROVISIONING CONFIGURATION
# ==============================================================================
CONFIG_FILE = "provisioning_config.json"
EXAMPLE_CONFIG_FILE = "provisioning_config.example.json"

# Default values (overridden automatically from provisioning_config.json)
PORT = 8000
SERVER_IP = ""
WIFI_SSID = ""
WIFI_PASSWORD = ""
WIFI_SECURITY = "WPA" # WPA, WEP, or NONE

PACKAGE_NAME = "org.calmaphone.app"
ADMIN_RECEIVER = "org.calmaphone.app/org.calmaphone.app.core.admin.LauncherDeviceAdminReceiver"
DEFAULT_TIMEZONE = "Europe/Madrid"

def load_local_config():
    global PORT, SERVER_IP, WIFI_SSID, WIFI_PASSWORD, WIFI_SECURITY, PACKAGE_NAME, ADMIN_RECEIVER, DEFAULT_TIMEZONE
    config_path = os.path.join(os.path.dirname(os.path.abspath(__file__)), CONFIG_FILE)
    if os.path.exists(config_path):
        try:
            with open(config_path, "r", encoding="utf-8") as f:
                data = json.load(f)
                PORT = data.get("server_port", PORT)
                SERVER_IP = data.get("server_ip", SERVER_IP)
                WIFI_SSID = data.get("wifi_ssid", WIFI_SSID)
                WIFI_PASSWORD = data.get("wifi_password", WIFI_PASSWORD)
                WIFI_SECURITY = data.get("wifi_security", WIFI_SECURITY)
                PACKAGE_NAME = data.get("package_name", PACKAGE_NAME)
                ADMIN_RECEIVER = data.get("admin_receiver", ADMIN_RECEIVER)
                DEFAULT_TIMEZONE = data.get("timezone", DEFAULT_TIMEZONE)
                print(f"🔒 Configuration and Wi-Fi credentials loaded from {CONFIG_FILE}")
        except Exception as e:
            print(f"⚠️ Error reading {CONFIG_FILE}: {e}")

load_local_config()
# ==============================================================================


def get_all_candidate_ips():
    """
    Returns a list of tuples (source_or_interface, ip_address) for candidate non-loopback IPv4 addresses.
    """
    candidates = []
    seen_ips = set()

    def add_candidate(source: str, ip: str):
        if ip and not ip.startswith("127.") and ip not in seen_ips:
            try:
                socket.inet_aton(ip)
                seen_ips.add(ip)
                candidates.append((source, ip))
            except socket.error:
                pass

    # 1. Linux ioctl SIOCGIFCONF (retrieves all configured interface names and their IPv4s)
    try:
        import fcntl
        import array
        import struct
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        max_possible = 128
        bytes_needed = 2 * max_possible * 32
        names = array.array('B', b'\0' * bytes_needed)
        outbytes = struct.unpack('iL', fcntl.ioctl(
            s.fileno(),
            0x8912,  # SIOCGIFCONF
            struct.pack('iL', bytes_needed, names.buffer_info()[0])
        ))[0]
        namestr = names.tobytes()
        step = 40 if sys.maxsize > 2**32 else 32
        for i in range(0, outbytes, step):
            name = namestr[i:i+16].split(b'\0', 1)[0].decode('ascii', errors='ignore')
            ip = socket.inet_ntoa(namestr[i+20:i+24])
            add_candidate(name, ip)
        s.close()
    except Exception:
        pass

    # 2. UDP socket routing probes to common destinations (sends no actual data)
    for target in ['8.8.8.8', '1.1.1.1', '192.168.0.1', '192.168.1.1', '10.0.0.1']:
        try:
            s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
            s.connect((target, 80))
            ip = s.getsockname()[0]
            s.close()
            add_candidate('route', ip)
        except Exception:
            pass

    # 3. Hostname resolution
    try:
        host = socket.gethostname()
        for info in socket.getaddrinfo(host, None, socket.AF_INET):
            ip = info[4][0]
            add_candidate('host', ip)
    except Exception:
        pass

    return candidates


def score_ip_candidate(candidate: tuple) -> int:
    source, ip = candidate
    score = 0
    # Deprioritize virtual/container/bridge interfaces
    virtual_prefixes = ('docker', 'br-', 'veth', 'virbr', 'tun', 'tap', 'wg', 'dummy')
    if any(source.startswith(vp) for vp in virtual_prefixes):
        score -= 50
    # Prioritize Wi-Fi and physical LAN interfaces
    lan_prefixes = ('wl', 'wlan', 'en', 'eth')
    if any(source.startswith(lp) for lp in lan_prefixes):
        score += 30
    # Prioritize standard private LAN subnets commonly used by home/office routers
    if ip.startswith("192.168."):
        score += 20
    elif ip.startswith("10."):
        score += 15
    elif ip.startswith("172."):
        parts = ip.split(".")
        if len(parts) == 4 and parts[1].isdigit() and 16 <= int(parts[1]) <= 31:
            score += 10
    return score


def get_local_ip(warn_multihomed: bool = False) -> str:
    """Detects the local IP of the main network interface connected to the LAN."""
    if SERVER_IP and SERVER_IP.strip():
        return SERVER_IP.strip()

    candidates = get_all_candidate_ips()
    if not candidates:
        return "127.0.0.1"

    # Sort candidates by score descending
    sorted_candidates = sorted(candidates, key=score_ip_candidate, reverse=True)
    selected_ip = sorted_candidates[0][1]

    # Check for multi-homing (multiple distinct non-loopback candidate IPs)
    distinct_ips = list(dict.fromkeys(c[1] for c in candidates))
    if len(distinct_ips) > 1 and warn_multihomed:
        print("\n" + "=" * 60)
        print("⚠️  WARNING: Multi-homed environment detected with multiple IP addresses:")
        for src, ip in candidates:
            marker = " (auto-selected)" if ip == selected_ip else ""
            print(f"    • {src}: {ip}{marker}")
        print(f"\nThe QR code will advertise IP: {selected_ip}")
        print("If the phone is on another network/interface, pass the IP explicitly:")
        print("    python3 provisioning_server.py --ip <YOUR_PHONE_LAN_IP>")
        print("=" * 60 + "\n")

    return selected_ip


def find_apksigner() -> str:
    path = shutil.which("apksigner")
    if path:
        return path

    android_home = os.environ.get("ANDROID_HOME") or os.path.expanduser("~/Android/Sdk")
    build_tools = os.path.join(android_home, "build-tools")
    if os.path.exists(build_tools):
        versions = sorted(os.listdir(build_tools), reverse=True)
        for v in versions:
            candidate = os.path.join(build_tools, v, "apksigner")
            if os.path.isfile(candidate) and os.access(candidate, os.X_OK):
                return candidate

    raise FileNotFoundError("'apksigner' not found. Make sure the Android SDK build-tools are installed.")


def calculate_signature_checksum(apk_path: str, apksigner_path: str) -> str:
    """
    Computes the SHA-256 hash of the APK signing certificate in URL-safe Base64 without padding.
    Directly invokes apksigner without shell=True to safely handle paths with spaces,
    and extracts the certificate SHA-256 digest natively in Python without xxd/openssl/sed.
    """
    try:
        cmd = [apksigner_path, "verify", "--print-certs", apk_path]
        out = subprocess.check_output(cmd, stderr=subprocess.DEVNULL).decode("utf-8", errors="replace")
        match = re.search(r"SHA-256 digest:\s*([0-9a-fA-F]+)", out)
        if match:
            hex_digest = match.group(1).strip()
            raw_bytes = bytes.fromhex(hex_digest)
            return base64.urlsafe_b64encode(raw_bytes).decode("ascii").rstrip("=")
    except Exception as e:
        raise ValueError(f"Could not extract the signature hash: {e}. Check that the APK is signed.")

    raise ValueError("Could not find 'SHA-256 digest' in apksigner output. Check that the APK is signed.")


def calculate_package_checksum(apk_path: str) -> str:
    """
    Computes the SHA-256 hash of the whole APK file in URL-safe Base64 without padding.
    """
    hasher = hashlib.sha256()
    with open(apk_path, "rb") as f:
        while chunk := f.read(65536):
            hasher.update(chunk)
    raw_hash = hasher.digest()
    return base64.urlsafe_b64encode(raw_hash).decode().rstrip("=")


def generate_self_signed_cert(host: str) -> tuple[str, str]:
    """Generates a self-signed TLS cert and private key in a temp directory using openssl."""
    temp_dir = tempfile.mkdtemp(prefix="calma_prov_tls_")
    cert_path = os.path.join(temp_dir, "server.crt")
    key_path = os.path.join(temp_dir, "server.key")
    san = f"subjectAltName=IP:{host}" if re.match(r"^\d+\.\d+\.\d+\.\d+$", host) else f"subjectAltName=DNS:{host}"
    cmd = [
        "openssl", "req", "-x509", "-newkey", "rsa:2048",
        "-keyout", key_path, "-out", cert_path,
        "-days", "30", "-nodes",
        "-subj", f"/CN={host}",
        "-addext", san
    ]
    try:
        subprocess.check_call(cmd, stderr=subprocess.DEVNULL)
        return cert_path, key_path
    except Exception:
        cmd_fallback = [
            "openssl", "req", "-x509", "-newkey", "rsa:2048",
            "-keyout", key_path, "-out", cert_path,
            "-days", "30", "-nodes",
            "-subj", f"/CN={host}"
        ]
        subprocess.check_call(cmd_fallback, stderr=subprocess.DEVNULL)
        return cert_path, key_path


def generate_qr(data: dict) -> str:
    json_payload = json.dumps(data, indent=2)
    print("\n" + "="*60)
    print(" 📋 ANDROID ENTERPRISE PROVISIONING PAYLOAD (JSON):")
    print("="*60)
    print(json_payload)
    print("="*60 + "\n")

    try:
        import qrcode
        qr = qrcode.QRCode(
            version=None,
            error_correction=qrcode.constants.ERROR_CORRECT_M,
            box_size=10,
            border=4,
        )
        qr.add_data(json.dumps(data))
        qr.make(fit=True)

        print("[*] QR code to scan with the camera of the device in OOBE:\n")
        qr.print_ascii(invert=True)

        img = qr.make_image(fill_color="black", back_color="white")
        qr_file = "provisioning_qr.png"
        img.save(qr_file)
        print(f"\n[+] QR image saved as '{qr_file}'")
        return qr_file
    except Exception as e:
        print(f"[!] Error generating QR image: {e}")
        return ""


class DeviceProvisioningHTTPHandler(http.server.SimpleHTTPRequestHandler):
    def __init__(
        self,
        *args,
        target_apk=None,
        qr_path="provisioning_qr.png",
        qr_token="",
        on_apk_delivered=None,
        is_apk_delivered_fn=None,
        scheme="http",
        **kwargs
    ):
        self.target_apk = os.path.abspath(target_apk) if target_apk else None
        self.qr_path = qr_path
        self.qr_token = qr_token
        self.on_apk_delivered = on_apk_delivered
        self.is_apk_delivered_fn = is_apk_delivered_fn or (lambda: False)
        self.scheme = scheme
        super().__init__(*args, **kwargs)

    def log_message(self, format, *args):
        client_ip = self.client_address[0] if self.client_address else "unknown"
        try:
            msg = format % args
        except Exception:
            msg = " ".join(str(a) for a in args)
        print(f"[{client_ip}] {msg}")

    def do_HEAD(self):
        req_path = self.path.split("?")[0]
        req_file = os.path.basename(req_path)
        expected_file = os.path.basename(self.target_apk) if self.target_apk else ""

        if req_file == expected_file or req_path in [f"/{expected_file}", "/app.apk"]:
            if self.target_apk and os.path.exists(self.target_apk):
                size = os.path.getsize(self.target_apk)
                self.send_response(200)
                self.send_header("Content-Type", "application/vnd.android.package-archive")
                self.send_header("Content-Length", str(size))
                self.send_header("Accept-Ranges", "bytes")
                self.send_header("Connection", "close")
                self.end_headers()
                print(f"[+] APK HEAD request accepted from {self.client_address[0]} (Size: {size} bytes)")
                return
        self.send_error(404, "File Not Found")

    def _parse_range(self, size: int):
        """Parses the Range header (bytes=start-end). Returns (start, end) or None."""
        range_header = self.headers.get("Range")
        if not range_header or not range_header.startswith("bytes="):
            return None
        try:
            spec = range_header[len("bytes="):].split(",")[0].strip()
            start_str, _, end_str = spec.partition("-")
            if start_str:
                start = int(start_str)
                end = int(end_str) if end_str else size - 1
            else:
                # Suffix form: bytes=-N (the last N bytes)
                start = max(0, size - int(end_str))
                end = size - 1
            if start >= size or start < 0 or end < start:
                return None
            return start, min(end, size - 1)
        except Exception:
            return None

    def do_GET(self):
        req_path = self.path.split("?")[0]
        req_file = os.path.basename(req_path)
        expected_file = os.path.basename(self.target_apk) if self.target_apk else ""

        # 1. APK download endpoint
        if req_file == expected_file or req_path in [f"/{expected_file}", "/app.apk"]:
            if self.target_apk and os.path.exists(self.target_apk):
                size = os.path.getsize(self.target_apk)
                rng = self._parse_range(size)
                start, end = rng if rng else (0, size - 1)
                length = end - start + 1

                self.send_response(206 if rng else 200)
                self.send_header("Content-Type", "application/vnd.android.package-archive")
                self.send_header("Content-Length", str(length))
                self.send_header("Accept-Ranges", "bytes")
                if rng:
                    self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
                    print(f"[>] Resuming download from byte {start} ({length / (1024*1024):.2f} MB remaining)")
                self.send_header("Content-Disposition", f'attachment; filename="{expected_file}"')
                self.send_header("Connection", "close")
                self.end_headers()

                try:
                    sent = 0
                    with open(self.target_apk, "rb") as f:
                        f.seek(start)
                        while sent < length:
                            chunk = f.read(min(64 * 1024, length - sent))
                            if not chunk:
                                break
                            self.wfile.write(chunk)
                            sent += len(chunk)
                    print(f"\n✨ [SUCCESS!] APK delivered to the device at {self.client_address[0]} ({sent / (1024*1024):.2f} MB)\n")
                    if sent >= length and self.on_apk_delivered:
                        self.on_apk_delivered()
                except (BrokenPipeError, ConnectionResetError):
                    print(f"[!] Download interrupted by the device after {sent / (1024*1024):.2f} MB. Waiting for a Range retry...")
                return
            else:
                self.send_error(404, "APK not found")
                return

        # 2. Tokenized QR endpoint (protects Wi-Fi credentials from LAN scanning)
        if self.qr_token:
            # Once APK has been delivered, close the QR viewer to protect Wi-Fi credentials
            if self.is_apk_delivered_fn():
                if req_path in [f"/{self.qr_token}", f"/{self.qr_token}/", f"/{self.qr_token}/qr.png", f"/{self.qr_token}/index.html"]:
                    self.send_error(410, "Provisioning Completed - QR Expired")
                    return

            if req_path == f"/{self.qr_token}/qr.png" and os.path.exists(self.qr_path):
                self.send_response(200)
                self.send_header("Content-Type", "image/png")
                self.send_header("Content-Length", str(os.path.getsize(self.qr_path)))
                self.send_header("Cache-Control", "no-store")
                self.end_headers()
                with open(self.qr_path, "rb") as f:
                    shutil.copyfileobj(f, self.wfile)
                return

            if req_path in [f"/{self.qr_token}", f"/{self.qr_token}/", f"/{self.qr_token}/index.html"]:
                self.send_response(200)
                self.send_header("Content-Type", "text/html; charset=utf-8")
                self.send_header("Cache-Control", "no-store")
                html = f"""<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Calma Launcher - Secure Device Provisioning</title>
    <style>
        body {{
            font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
            background-color: #0d1117;
            color: #c9d1d9;
            display: flex;
            flex-direction: column;
            align-items: center;
            justify-content: center;
            min-height: 100vh;
            margin: 0;
            padding: 20px;
            box-sizing: border-box;
        }}
        .card {{
            background-color: #161b22;
            border: 1px solid #30363d;
            border-radius: 12px;
            padding: 30px;
            max-width: 520px;
            width: 100%;
            text-align: center;
            box-shadow: 0 8px 24px rgba(0,0,0,0.5);
        }}
        h1 {{
            color: #58a6ff;
            font-size: 24px;
            margin-top: 0;
            margin-bottom: 8px;
        }}
        p.subtitle {{
            color: #8b949e;
            font-size: 14px;
            margin-bottom: 24px;
        }}
        .qr-container {{
            background: white;
            padding: 16px;
            border-radius: 8px;
            display: inline-block;
            margin-bottom: 24px;
        }}
        .qr-container img {{
            display: block;
            max-width: 280px;
            height: auto;
        }}
        .instructions {{
            text-align: left;
            background: #21262d;
            padding: 16px;
            border-radius: 6px;
            font-size: 13px;
            line-height: 1.6;
        }}
        .instructions ol {{
            margin: 0;
            padding-left: 20px;
        }}
        .instructions li {{
            margin-bottom: 8px;
        }}
        .instructions li:last-child {{
            margin-bottom: 0;
        }}
        .url-box {{
            margin-top: 20px;
            padding: 10px;
            background: #0d1117;
            border-radius: 6px;
            font-family: monospace;
            font-size: 12px;
            color: #8b949e;
            word-break: break-all;
        }}
    </style>
</head>
<body>
    <div class="card">
        <h1>Calma Launcher</h1>
        <p class="subtitle">Android Enterprise Device Owner QR Provisioning</p>

        <div class="qr-container">
            <img src="/{self.qr_token}/qr.png" alt="Provisioning QR Code">
        </div>

        <div class="instructions">
            <b>📱 Steps on the freshly factory-reset phone:</b>
            <ol>
                <li>On Android's first welcome screen («Hello / Start»), <b>tap 6 times in a row on any empty space</b>.</li>
                <li>The Android Enterprise corporate QR code reader opens.</li>
                <li>Point the camera at this QR code.</li>
                <li>The phone connects to the Wi-Fi (<b>{WIFI_SSID or 'Manual'}</b>), then downloads and installs Calma Launcher as <b>Device Owner</b> automatically.</li>
            </ol>
        </div>

        <div class="url-box">
            Download URL: {self.scheme}://{get_local_ip()}:{PORT}/{os.path.basename(self.target_apk) if self.target_apk else 'app.apk'}
        </div>
    </div>
</body>
</html>"""
                encoded = html.encode("utf-8")
                self.send_header("Content-Length", str(len(encoded)))
                self.end_headers()
                self.wfile.write(encoded)
                return

        # Any unauthorized/untokenized QR requests return 404
        self.send_error(404, "File Not Found")


class ThreadedProvisioningServer(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True


def start_server(
    apk_path: str,
    qr_path: str,
    qr_token: str,
    bind_ip: str,
    port: int,
    use_tls: bool = False,
    cert_file: str = None,
    key_file: str = None,
    once: bool = False,
    insecure: bool = False
):
    apk_delivered = False

    def is_delivered():
        return apk_delivered

    httpd = None

    def on_delivered():
        nonlocal apk_delivered
        apk_delivered = True
        if once and httpd:
            print("[*] APK delivered successfully. --once mode enabled: shutting down server...")
            threading.Thread(target=httpd.shutdown).start()

    scheme = "https" if use_tls else "http"
    handler = lambda *args, **kwargs: DeviceProvisioningHTTPHandler(
        *args,
        target_apk=apk_path,
        qr_path=qr_path,
        qr_token=qr_token,
        on_apk_delivered=on_delivered,
        is_apk_delivered_fn=is_delivered,
        scheme=scheme,
        **kwargs
    )

    with ThreadedProvisioningServer((bind_ip, port), handler) as server:
        httpd = server
        if use_tls:
            context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
            context.load_cert_chain(certfile=cert_file, keyfile=key_file)
            httpd.socket = context.wrap_socket(httpd.socket, server_side=True)

        local_ip = get_local_ip()
        print(f"\n[*] Server listening on {scheme}://{bind_ip}:{port}/")
        print(f"[*] Secure tokenized QR web viewer: {scheme}://{local_ip}:{port}/{qr_token}/")
        print(f"[*] Waiting for the phone to connect...\n")
        try:
            httpd.serve_forever()
        except KeyboardInterrupt:
            print("\n[!] Server stopped by the user.")


def main():
    default_release_apk = "app/build/outputs/apk/deviceOwner/release/app-deviceOwner-release.apk"
    default_debug_apk = "app/build/outputs/apk/deviceOwner/debug/app-deviceOwner-debug.apk"

    parser = argparse.ArgumentParser(description="Calma Launcher Android Device Owner QR Provisioning Server")
    parser.add_argument("apk", nargs="?", default=None, help="Path to the signed .apk file (default: release APK)")
    parser.add_argument("--debug", action="store_true", help="Allow debug APK (development only; use release for production)")
    parser.add_argument("--ip", help="Force the advertised local IP (e.g. 192.168.0.126)", default=None)
    parser.add_argument("--bind", help="IP address to bind the server to (default: local IP candidate)", default=None)
    parser.add_argument("--port", type=int, default=PORT, help="Port to listen on (default: 8000)")
    parser.add_argument("--tls", action="store_true", help="Enable TLS (HTTPS). Generates a self-signed certificate if none provided.")
    parser.add_argument("--cert", help="Path to TLS certificate (.crt or .pem)", default=None)
    parser.add_argument("--key", help="Path to TLS private key (.key)", default=None)
    parser.add_argument("--insecure", action="store_true", help="Allow serving over plain HTTP without TLS (LAN development/testing only)")
    parser.add_argument("--once", action="store_true", help="Shut down server after the APK is delivered to a device")
    args = parser.parse_args()

    # Enforce TLS unless --insecure or TLS cert/key is provided
    use_tls = args.tls or bool(args.cert and args.key)
    if not args.insecure and not use_tls:
        print("[-] ERROR: Plain HTTP is disabled by default for provisioning hygiene.")
        print("    Android Enterprise QR provisioning exposes sensitive Wi-Fi and setup data.")
        print("")
        print("    Options:")
        print("      • Run with TLS (recommended):")
        print("          python3 provisioning_server.py --tls")
        print("          python3 provisioning_server.py --cert cert.pem --key key.pem")
        print("      • Allow plain HTTP explicitly (insecure LAN testing):")
        print("          python3 provisioning_server.py --insecure")
        print("")
        sys.exit(1)

    apk_path = args.apk
    if apk_path is None:
        if os.path.isfile(default_release_apk):
            apk_path = default_release_apk
        elif args.debug and os.path.isfile(default_debug_apk):
            apk_path = default_debug_apk
        else:
            if os.path.isfile(default_debug_apk):
                print("[-] Error: Release APK not found, but debug APK exists.")
                print("    Real kiosks must use RELEASE builds (debuggable-locked, OTA-safe).")
                print("")
                print("    To serve the debug APK for development, re-run with:")
                print("      python3 provisioning_server.py --debug --insecure")
                print("")
                print("    To build the release APK:")
                print("      ./gradlew assembleDeviceOwnerRelease")
            else:
                print("[-] Error: No APK found.")
                print("    Build the app first with: ./gradlew assembleDeviceOwnerRelease")
            sys.exit(1)

    global SERVER_IP
    if args.ip:
        SERVER_IP = args.ip

    if not os.path.isfile(apk_path):
        print(f"[-] Error: the file '{apk_path}' does not exist.")
        print("Build the app first with: ./gradlew assembleDeviceOwnerRelease")
        sys.exit(1)

    is_debug_apk = "debug" in os.path.basename(apk_path).lower()
    if is_debug_apk:
        print("=" * 60)
        print("⚠️  DEBUG BUILD DETECTED (development only)")
        print("=" * 60)
        print("This debug APK is:")
        print("  • Debuggable (adb run-as can access all files)")
        print("  • Cannot accept release OTA updates")
        print("  • Unsafe for real kiosks or field devices")
        print("=" * 60)
        print("")

    apk_mtime = os.path.getmtime(apk_path)
    apk_date = datetime.datetime.fromtimestamp(apk_mtime).strftime("%Y-%m-%d %H:%M:%S")
    print(f"[+] Using APK: {apk_path} ({os.path.getsize(apk_path) / (1024*1024):.2f} MB, built on {apk_date})")

    aapt = shutil.which("aapt") or shutil.which("aapt2")
    if not aapt:
        android_home = os.environ.get("ANDROID_HOME") or os.path.expanduser("~/Android/Sdk")
        build_tools = os.path.join(android_home, "build-tools")
        if os.path.exists(build_tools):
            for v in sorted(os.listdir(build_tools), reverse=True):
                candidate = os.path.join(build_tools, v, "aapt")
                if os.path.isfile(candidate):
                    aapt = candidate
                    break
    if aapt:
        try:
            out = subprocess.check_output([aapt, "dump", "badging", apk_path], stderr=subprocess.DEVNULL).decode(errors="replace")
            first_line = out.splitlines()[0] if out else ""
            if "versionName" in first_line:
                print(f"[+] {first_line.replace('package: ', 'Package: ')}")
        except Exception:
            pass

    if os.path.abspath(apk_path) == os.path.abspath(default_release_apk) and os.path.isfile(default_debug_apk):
        if os.path.getmtime(default_debug_apk) > apk_mtime:
            print("⚠️  WARNING: the app-release.apk being served is OLDER than the latest app-debug.apk.")
            print("    To serve the latest build, run './gradlew assembleDeviceOwnerRelease' before generating the QR.")

    local_ip = get_local_ip(warn_multihomed=True)
    print(f"[+] Local IP detected for the phone: {local_ip}")

    # Bind interface
    bind_ip = args.bind or local_ip
    if bind_ip == "0.0.0.0":
        print("⚠️  WARNING: Server bound to 0.0.0.0 (all interfaces). LAN devices can access this server.")
    else:
        print(f"[+] Server bound to specific interface: {bind_ip}")

    # TLS certificate configuration
    cert_file = args.cert
    key_file = args.key
    if use_tls:
        if not cert_file or not key_file:
            print("[*] Generating self-signed TLS certificate for", local_ip)
            cert_file, key_file = generate_self_signed_cert(local_ip)
        print(f"[+] TLS enabled (certificate: {cert_file})")

    # Signature and package checksums
    try:
        apksigner = find_apksigner()
        signature_checksum = calculate_signature_checksum(apk_path, apksigner)
        if not signature_checksum:
            raise ValueError("The signature checksum came out empty")
        print(f"[+] Signature SHA-256 checksum: {signature_checksum}")
    except Exception as e:
        print(f"[-] FATAL ERROR: could not compute the APK signature checksum: {e}")
        print("    Without this checksum the QR code is INVALID and provisioning will fail.")
        print("    Check that the APK is signed and that apksigner is available.")
        sys.exit(1)

    package_checksum = calculate_package_checksum(apk_path)
    print(f"[+] Package SHA-256 checksum: {package_checksum}")

    scheme = "https" if use_tls else "http"
    apk_filename = os.path.basename(apk_path)
    download_url = f"{scheme}://{local_ip}:{args.port}/{apk_filename}"

    provisioning_data = {
        "android.app.extra.PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME": ADMIN_RECEIVER,
        "android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_NAME": PACKAGE_NAME,
        "android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_DOWNLOAD_LOCATION": download_url,
        "android.app.extra.PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM": signature_checksum,
        "android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_CHECKSUM": package_checksum,
        "android.app.extra.PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED": True,
        "android.app.extra.PROVISIONING_SKIP_EDUCATION_SCREENS": True,
        "android.app.extra.PROVISIONING_TIME_ZONE": DEFAULT_TIMEZONE,
    }

    if WIFI_SSID:
        provisioning_data["android.app.extra.PROVISIONING_WIFI_SSID"] = WIFI_SSID
        provisioning_data["android.app.extra.PROVISIONING_WIFI_PASSWORD"] = WIFI_PASSWORD
        provisioning_data["android.app.extra.PROVISIONING_WIFI_SECURITY_TYPE"] = WIFI_SECURITY
        print(f"[+] Wi-Fi configured in the QR: '{WIFI_SSID}' ({WIFI_SECURITY})")
    else:
        print("[!] No Wi-Fi in the QR (the phone will ask to connect before scanning)")

    qr_token = secrets.token_hex(16)
    qr_file = generate_qr(provisioning_data)

    start_server(
        apk_path=apk_path,
        qr_path=qr_file,
        qr_token=qr_token,
        bind_ip=bind_ip,
        port=args.port,
        use_tls=use_tls,
        cert_file=cert_file,
        key_file=key_file,
        once=args.once,
        insecure=args.insecure
    )


if __name__ == "__main__":
    main()
