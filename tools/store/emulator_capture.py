#!/usr/bin/env python3
"""Google Play captures on an emulator with fictional data (T-223 / T-224).

  python3 tools/store/emulator_capture.py -s emulator-5554                 # es, ca, en
  python3 tools/store/emulator_capture.py -s emulator-5554 --lang es --clips

Stages the emulator with the demo people, photos and settings exported by StoreListingCapture
(build/store-capture/demo/, written by tools/store/capture_store_assets.sh), then walks the shot
list and saves raw 1080x2400 screens to build/store-capture/device/<lang>/<shot>.png. With
--clips it also records short screen videos to build/store-capture/clips/<lang>/ for the
promotional video. capture_store_assets.sh then frames the screens with their captions.

Needs a configured playDebug install (tools/e2e/play_smoke.py --fresh), root (a Google APIs
image) and the emulator console. Refuses a real phone: staging deletes every contact, every
call-log entry and every photo on the device.

Calma WA only works next to WhatsApp, which an emulator does not have. For the run, an empty
package named com.whatsapp (no code, no activity; built here with aapt2) stands in for it, and
the demo contacts carry WhatsApp's contact rows; the stub is uninstalled at the end. Nothing in
the captures calls WhatsApp.
"""
import argparse
import base64
import json
import os
import re
import shlex
import subprocess
import sys
import tempfile
import time
from datetime import datetime, timedelta
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "e2e"))
from device import PACKAGE, REPO, Device  # noqa: E402

CAPTURE = REPO / "build" / "store-capture"
DEMO = CAPTURE / "demo"
APP_LOCALES = {"es": "es-ES", "ca": "ca-ES", "en": "en-US"}
COUNTRY_CODE = {"es": "34", "ca": "34", "en": "44"}

WA_MIME = [
    "vnd.android.cursor.item/vnd.com.whatsapp.profile",
    "vnd.android.cursor.item/vnd.com.whatsapp.voip.call",
    "vnd.android.cursor.item/vnd.com.whatsapp.video.call",
]
PHOTO_DIR = "/sdcard/DCIM/Camera"
WHATSAPP_STUB = CAPTURE / "whatsapp-stub.apk"
STUB_MANIFEST = """<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="com.whatsapp" android:versionCode="1" android:versionName="calma-capture-stub">
    <uses-sdk android:minSdkVersion="23" android:targetSdkVersion="34" />
    <application android:hasCode="false" android:label="Calma capture stub" />
</manifest>
"""


def digits(number: str) -> str:
    return re.sub(r"\D", "", number)


def sdk_dir() -> Path:
    for var in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        if os.environ.get(var):
            return Path(os.environ[var])
    props = REPO / "local.properties"
    if props.exists():
        m = re.search(r"^sdk\.dir=(.+)$", props.read_text(), re.M)
        if m:
            return Path(m.group(1).strip())
    return Path("/usr/lib/android-sdk")


def build_whatsapp_stub() -> Path:
    """An installable, code-free com.whatsapp package, signed with the debug key."""
    if WHATSAPP_STUB.exists():
        return WHATSAPP_STUB
    sdk = sdk_dir()
    tools = sorted((sdk / "build-tools").iterdir())[-1]
    platform = sorted((sdk / "platforms").iterdir())[-1]
    with tempfile.TemporaryDirectory() as tmp:
        manifest = Path(tmp) / "AndroidManifest.xml"
        manifest.write_text(STUB_MANIFEST)
        unsigned = Path(tmp) / "stub.apk"
        subprocess.run([tools / "aapt2", "link", "-o", unsigned, "--manifest", manifest,
                        "-I", platform / "android.jar"], check=True)
        WHATSAPP_STUB.parent.mkdir(parents=True, exist_ok=True)
        subprocess.run([tools / "apksigner", "sign", "--ks", Path.home() / ".android/debug.keystore",
                        "--ks-pass", "pass:android", "--out", WHATSAPP_STUB, unsigned], check=True)
    return WHATSAPP_STUB


class Capture:
    def __init__(self, d: Device, lang: str, out: Path):
        self.d, self.lang, self.out = d, lang, out
        self.demo = json.loads((DEMO / f"{lang}.json").read_text(encoding="utf-8"))
        self.display = self._display_id()

    # --- device state ----------------------------------------------------------------------

    def sh(self, command: str) -> str:
        return self.d.shell(command)

    def _display_id(self) -> str | None:
        ids = re.findall(r"Display (\d+)", self.sh("dumpsys SurfaceFlinger --display-id"))
        return ids[0] if ids else None

    def set_clock(self, hhmm: str):
        """Wall clock for the screens; ACTION_TIME_CHANGED makes Home redraw its clock.

        Tomorrow, not today: missed calls only count after the last time the call history was
        opened (CALL_HISTORY_VIEWED_AT), so a clock set back in time would hide the missed call.
        """
        day = datetime.now() + timedelta(days=1)
        self.sh("settings put global auto_time 0")
        self.sh(f"date {day:%m%d}{hhmm}{day:%Y}.00")
        self.sh("am broadcast -a android.intent.action.TIME_SET")
        time.sleep(1)

    def stage_device(self):
        """Language-independent state: battery, signal, the demo photos."""
        self.d.adb("emu", "power", "ac", "off")
        self.d.adb("emu", "power", "status", "discharging")
        self.d.adb("emu", "power", "capacity", "85")
        self.d.adb("emu", "gsm", "signal-profile", "4")
        self.sh("svc wifi enable")

        self.sh("rm -rf /sdcard/Pictures/Calma /sdcard/DCIM/Camera /sdcard/*.png")
        self.sh("content delete --uri content://media/external/images/media")
        self.sh(f"mkdir -p {PHOTO_DIR}")
        photos = sorted((DEMO / "photos").glob("*.jpg"))
        # Newest first in the gallery: photo_0 gets the latest timestamp.
        for i, photo in enumerate(photos):
            target = f"{PHOTO_DIR}/IMG_20261101_{1800 - i * 100:04d}00.jpg"
            self.d.adb("push", photo, target)
            self.sh(f"touch -d '2026-11-01 {18 - i:02d}:00:00' {target}")
        for photo in self.sh(f"ls {PHOTO_DIR}").split():
            self.sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://{PHOTO_DIR}/{photo}")
        time.sleep(2)

    def stage_locale(self):
        """Contacts, call log and settings in this language, then a cold start of the app."""
        self.sh(f"cmd locale set-app-locales {PACKAGE} --locales {APP_LOCALES[self.lang]}")

        self.sh("content delete --uri 'content://com.android.contacts/raw_contacts?caller_is_syncadapter=true'")
        self.sh("content delete --uri content://call_log/calls")
        for person in self.demo["contacts"]:
            self._insert_contact(person["name"], person["number"], person["starred"])

        settings = {
            "is_dark_theme": False,
            "is_24_hour_format": True,
            "external_apps_enabled": False,
            "contacts_app_enabled": False,
            "sos_button_enabled": False,
            "calma_wa_enabled": True,
            "calma_wa_video_calls_enabled": True,
            "calma_wa_audio_calls_enabled": True,
            "user_identity_app_enabled": True,
            "calma_map_app_enabled": True,
            "user_identity_name": self.demo["user_name"],
            "user_identity_address": self.demo["home_address"],
            "user_identity_contacts_json": json.dumps(self.demo["emergency_contacts"], ensure_ascii=False),
        }
        document = json.dumps({"schema": 1, "settings": settings}, ensure_ascii=False)
        encoded = base64.b64encode(document.encode()).decode()
        reply = self.sh(f"am broadcast -a {PACKAGE}.IMPORT_SETTINGS "
                        f"-n {PACKAGE}/.core.dev.ImportSettingsReceiver --es json_b64 {encoded}")
        if "result=-1" not in reply:
            raise SystemExit(f"settings import failed: {reply.strip()}")
        if "rejected=[]" not in reply:
            print(f"  settings: {reply.strip().splitlines()[-1]}")

        self.sh(f"pm grant {PACKAGE} android.permission.RECORD_AUDIO")
        self.sh(f"am force-stop {PACKAGE}")
        time.sleep(1)
        self.home()

    def _insert_contact(self, name: str, number: str, starred: bool):
        self.sh(f"content insert --uri content://com.android.contacts/raw_contacts "
                f"--bind starred:i:{int(starred)}")
        rows = self.sh("content query --uri content://com.android.contacts/raw_contacts "
                       "--projection _id --sort '_id DESC'")
        raw_id = re.search(r"_id=(\d+)", rows).group(1)
        jid = f"{COUNTRY_CODE[self.lang]}{digits(number).lstrip('0')}@s.whatsapp.net"
        data = [("vnd.android.cursor.item/name", name, ""),
                ("vnd.android.cursor.item/phone_v2", number, " --bind data2:i:2")]
        data += [(mime, jid, "") for mime in WA_MIME]
        for mime, value, extra in data:
            self.sh(f"content insert --uri content://com.android.contacts/data "
                    f"--bind raw_contact_id:i:{raw_id} --bind mimetype:s:{mime} "
                    f"--bind data1:s:{shlex.quote(value)}{extra}")

    # --- navigation ------------------------------------------------------------------------

    def home(self):
        self.d.key("KEYCODE_HOME")
        if not self.d.wait("home_tile_phone", timeout=12):
            raise AssertionError(f"home screen not shown (focus: {self.d.focus()})")
        time.sleep(1)

    def shot(self, name: str, settle: float = 1.5):
        time.sleep(settle)
        path = self.out / self.lang / f"{name}.png"
        self.d.screenshot(path)
        print(f"  {self.lang}/{name}.png")

    def caller(self) -> tuple[str, str]:
        daughter = self.demo["contacts"][0]
        return daughter["name"], digits(daughter["number"])

    # --- shots -----------------------------------------------------------------------------

    def shots(self):
        name, number = self.caller()

        # 03 first: the call it rings with is the missed call Home then shows.
        self.set_clock("1027")
        self.home()
        self.d.adb("emu", "gsm", "call", number)
        try:
            assert self.d.wait("call_answer", timeout=10), "incoming-call screen not shown"
            assert self.d.wait(text=name, timeout=5), f"caller {name!r} not resolved from contacts"
            self.shot("03_incoming_call", settle=2)
        finally:
            self.d.adb("emu", "gsm", "cancel", number)

        self.set_clock("1030")
        self.home()
        self.shot("01_home")

        self.d.tap("home_tile_phone", settle=2)
        self.shot("02_phone")
        self.home()

        self.d.tap("home_tile_whatsapp", settle=2)
        self.d.tap(text=name, settle=2)
        self.shot("04_calma_wa")
        self.home()

        self.d.tap("home_tile_gallery", settle=3)
        self.shot("05_photos")
        self.home()

        # No 06_camera: the emulator's virtual scene points the lens at a TV showing a test
        # checkerboard, so the listing keeps the rendered camera screen.

        self.d.tap("home_tile_identity", settle=2)
        self.shot("07_identity")
        self.home()

        self.d.tap("home_tile_map", settle=2)
        self.shot("07b_map")
        self.home()

    # --- clips -----------------------------------------------------------------------------

    def record(self, name: str, actions):
        """Screen-records [actions], starting and ending on Home, to clips/<lang>/<name>.mp4."""
        remote = f"/sdcard/calma_clip_{name}.mp4"
        self.sh(f"rm -f {remote}")
        self.home()
        cmd = ["adb", "-s", self.d.serial, "shell", "screenrecord", "--bit-rate", "16000000"]
        if self.display:
            cmd += ["--display-id", self.display]
        recorder = subprocess.Popen(cmd + [remote])
        time.sleep(1.5)
        try:
            actions()
        finally:
            # SIGINT lets screenrecord finish the MP4 container; a kill leaves it unreadable.
            self.sh("pkill -INT screenrecord")
            recorder.wait(timeout=20)
            time.sleep(1)
        target = self.out.parent / "clips" / self.lang / f"{name}.mp4"
        target.parent.mkdir(parents=True, exist_ok=True)
        self.d.adb("pull", remote, target)
        self.sh(f"rm -f {remote}")
        print(f"  clips/{self.lang}/{name}.mp4")

    def clips(self):
        name, number = self.caller()
        call_name = self.d.s["contact_call_action"].replace("%1$s", name)
        self.set_clock("1030")

        def call():
            self.d.tap("home_tile_phone", settle=2)
            self.d.tap(text=call_name, settle=3)
            self.d.adb("emu", "gsm", "accept", number)
            time.sleep(4)
            self.d.tap("call_hangup", settle=2)

        def answer():
            self.d.adb("emu", "gsm", "call", number)
            try:
                assert self.d.wait("call_answer", timeout=10), "incoming-call screen not shown"
                time.sleep(2.5)
                self.d.tap("call_answer", settle=4)
                self.d.tap("call_hangup", settle=2)
            finally:
                self.d.adb("emu", "gsm", "cancel", number)

        # The photo cells are located before recording: while Coil fades thumbnails in, a
        # uiautomator dump waits seconds for an idle screen and the taps land late.
        self.home()
        self.d.tap("home_tile_gallery", settle=2.5)
        cells = [n.center for n in self.d.dump() if n.desc and self.d.s.pattern("cd_photo").fullmatch(n.desc)]
        back = self.d.find("back_to_home").center

        def photos():
            self.d.tap("home_tile_gallery", settle=2.5)
            for x, y in cells[1:3]:
                self.sh(f"input tap {x} {y}")
                time.sleep(3)
                self.sh(f"input tap {back[0]} {back[1]}")
                time.sleep(1.5)

        def calma_wa():
            self.d.tap("home_tile_whatsapp", settle=2.5)
            self.d.tap(text=name, settle=3.5)

        def identity():
            self.d.tap("home_tile_identity", settle=2.5)
            self.d.swipe_up(0.35)
            time.sleep(2)

        for clip, actions in [("02_call", call), ("03_answer", answer), ("05_photos", photos),
                              ("04_calma_wa", calma_wa), ("07_identity", identity)]:
            self.record(clip, actions)
        self.home()


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("-s", "--serial", required=True)
    p.add_argument("--lang", choices=sorted(APP_LOCALES), action="append",
                   help="language to capture (repeatable; default: all)")
    p.add_argument("--out", type=Path, default=CAPTURE / "device")
    p.add_argument("--clips", action="store_true", help="also record the promotional-video clips")
    args = p.parse_args()

    if not (DEMO / "es.json").exists():
        raise SystemExit(f"no demo data in {DEMO}: run tools/store/capture_store_assets.sh first")

    probe = Device(args.serial, "en")
    if not probe.is_emulator:
        raise SystemExit(f"{args.serial} is not an emulator: staging would delete its contacts, "
                         "call log and photos. Store captures are taken on an emulator only.")
    probe.adb("root")
    time.sleep(2)
    probe.adb("wait-for-device")
    reply = probe.adb("emu", "avd", "name").strip()
    if not reply or reply.startswith("KO"):
        raise SystemExit("no emulator console: copy ~/.emulator_console_auth_token from the host")

    installed = probe.adb("install", "-r", build_whatsapp_stub())
    if "Success" not in installed:
        raise SystemExit(f"WhatsApp stub not installed: {installed.strip()}")
    try:
        for i, lang in enumerate(args.lang or ["es", "ca", "en"]):
            print(f"[{lang}]")
            c = Capture(Device(args.serial, lang), lang, args.out)
            if i == 0:
                c.stage_device()
            c.stage_locale()
            c.shots()
            if args.clips:
                c.clips()
    finally:
        probe.adb("uninstall", "com.whatsapp")
        probe.shell("settings", "put", "global", "auto_time", "1")
    print(f"\nScreens: {args.out}")


if __name__ == "__main__":
    main()
