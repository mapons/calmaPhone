#!/usr/bin/env python3
"""
Unit tests for provisioning_server.py (T-164).
Verifies:
  1. Plain HTTP refusal unless --insecure or TLS is provided.
  2. Randomized QR endpoint path (404 on root /qr.png, 200 on /{token}/).
  3. Package checksum calculation (Base64url SHA-256 without padding).
  4. Range request handling (206 Partial Content).
  5. Post-delivery QR expiration (--once / credential exposure protection).
"""

import os
import sys
import io
import unittest
import tempfile
import hashlib
import base64
import subprocess
from unittest.mock import MagicMock

# Import provisioning_server functions
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import provisioning_server


class TestProvisioningServer(unittest.TestCase):

    def test_refuses_plain_http_without_insecure_flag(self):
        script_path = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "provisioning_server.py")
        proc = subprocess.run(
            [sys.executable, script_path],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True
        )
        self.assertEqual(proc.returncode, 1)
        self.assertIn("Plain HTTP is disabled by default", proc.stdout + proc.stderr)
        self.assertIn("--insecure", proc.stdout + proc.stderr)

    def test_calculate_package_checksum(self):
        with tempfile.NamedTemporaryFile("wb", delete=False) as f:
            content = b"CalmaLauncher Dummy APK Content For Testing"
            f.write(content)
            temp_path = f.name

        try:
            expected_raw = hashlib.sha256(content).digest()
            expected_b64 = base64.urlsafe_b64encode(expected_raw).decode("ascii").rstrip("=")
            actual = provisioning_server.calculate_package_checksum(temp_path)
            self.assertEqual(actual, expected_b64)
            self.assertFalse(actual.endswith("="))
        finally:
            if os.path.exists(temp_path):
                os.remove(temp_path)

    def test_randomized_qr_path_and_root_protection(self):
        with tempfile.NamedTemporaryFile("wb", suffix=".png", delete=False) as qr_f:
            qr_f.write(b"\x89PNG\r\n\x1a\nDummyPNG")
            qr_file = qr_f.name

        with tempfile.NamedTemporaryFile("wb", suffix=".apk", delete=False) as apk_f:
            apk_f.write(b"PK\x03\x04DummyAPK")
            apk_file = apk_f.name

        try:
            token = "secrettoken12345"
            delivered = False

            class MockSocket:
                def makefile(self, *args, **kwargs):
                    return io.BytesIO()

            def create_handler(request_bytes, is_delivered=False):
                req_io = io.BytesIO(request_bytes)
                out_io = io.BytesIO()

                class TestableHandler(provisioning_server.DeviceProvisioningHTTPHandler):
                    def __init__(self, *args, **kwargs):
                        super().__init__(*args, **kwargs)

                    def setup(self):
                        self.connection = MockSocket()
                        self.rfile = req_io
                        self.wfile = out_io

                    def finish(self):
                        pass

                handler = TestableHandler(
                    req_io,
                    ("127.0.0.1", 12345),
                    None,
                    target_apk=apk_file,
                    qr_path=qr_file,
                    qr_token=token,
                    on_apk_delivered=lambda: None,
                    is_apk_delivered_fn=lambda: is_delivered,
                    scheme="http"
                )
                return out_io.getvalue().decode("utf-8", errors="replace")

            # 1. Unauthenticated requests to root or static QR endpoints must be 404
            out_root = create_handler(b"GET / HTTP/1.1\r\nHost: localhost\r\n\r\n")
            self.assertIn("404", out_root)

            out_qr_png = create_handler(b"GET /qr.png HTTP/1.1\r\nHost: localhost\r\n\r\n")
            self.assertIn("404", out_qr_png)

            out_prov_qr = create_handler(b"GET /provisioning_qr.png HTTP/1.1\r\nHost: localhost\r\n\r\n")
            self.assertIn("404", out_prov_qr)

            # 2. Tokenized request must return 200 with HTML viewer referencing tokenized qr.png
            out_token_html = create_handler(f"GET /{token}/ HTTP/1.1\r\nHost: localhost\r\n\r\n".encode())
            self.assertIn("200 OK", out_token_html)
            self.assertIn(f"/{token}/qr.png", out_token_html)

            # 3. Tokenized qr.png request must return 200 image/png
            out_token_png = create_handler(f"GET /{token}/qr.png HTTP/1.1\r\nHost: localhost\r\n\r\n".encode())
            self.assertIn("200 OK", out_token_png)
            self.assertIn("Content-Type: image/png", out_token_png)

            # 4. Once APK is delivered, QR endpoint must return 410 Gone (protect Wi-Fi credentials)
            out_expired = create_handler(f"GET /{token}/ HTTP/1.1\r\nHost: localhost\r\n\r\n".encode(), is_delivered=True)
            self.assertIn("410", out_expired)

        finally:
            if os.path.exists(qr_file):
                os.remove(qr_file)
            if os.path.exists(apk_file):
                os.remove(apk_file)

    def test_range_requests(self):
        content = b"0123456789abcdefghijklmnopqrstuvwxyz"
        with tempfile.NamedTemporaryFile("wb", suffix=".apk", delete=False) as apk_f:
            apk_f.write(content)
            apk_file = apk_f.name

        try:
            req_io = io.BytesIO(f"GET /{os.path.basename(apk_file)} HTTP/1.1\r\nHost: localhost\r\nRange: bytes=10-19\r\n\r\n".encode())
            out_io = io.BytesIO()

            class MockSocket:
                def makefile(self, *args, **kwargs):
                    return io.BytesIO()

            class TestableHandler(provisioning_server.DeviceProvisioningHTTPHandler):
                def setup(self):
                    self.connection = MockSocket()
                    self.rfile = req_io
                    self.wfile = out_io
                def finish(self):
                    pass

            handler = TestableHandler(
                req_io,
                ("127.0.0.1", 12345),
                None,
                target_apk=apk_file,
                qr_path="none",
                qr_token="token",
                on_apk_delivered=None,
                is_apk_delivered_fn=lambda: False,
                scheme="http"
            )

            response = out_io.getvalue()
            header_end = response.find(b"\r\n\r\n")
            headers = response[:header_end].decode("utf-8")
            body = response[header_end + 4:]

            self.assertIn("206 Partial Content", headers)
            self.assertIn(f"Content-Range: bytes 10-19/{len(content)}", headers)
            self.assertEqual(body, content[10:20])

        finally:
            if os.path.exists(apk_file):
                os.remove(apk_file)


if __name__ == "__main__":
    unittest.main()
