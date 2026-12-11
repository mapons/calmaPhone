#!/usr/bin/env python3
"""Smoke battery for the `play` flavor on an emulator or a phone, driven over adb.

  python3 tools/e2e/play_smoke.py --fresh            # uninstall, install, full first-run setup
  python3 tools/e2e/play_smoke.py                    # already configured app: home, admin, premium
  python3 tools/e2e/play_smoke.py --fresh --preset simple -s emulator-5554

--fresh uninstalls CalmaPhone first (its settings and PIN are lost), installs the APK without
pre-granted permissions, as Google Play does, and walks the setup wizard. Without it the wizard is
skipped and the app must already be set up with the PIN given by --pin.

On a real phone the steps that need the emulator are skipped: seeding contacts (it would wipe the
phone's address book) and the simulated calls (they need the emulator console).

Screenshots and report.md land in build/e2e/<timestamp>/. Exit status 1 when a step fails.
"""
import argparse
import re
import sys
import time
import traceback
from datetime import datetime
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from device import PACKAGE, REPO, Device  # noqa: E402

HOME_ROLE = "android.app.role.HOME"
DIALER_ROLE = "android.app.role.DIALER"
DEFAULT_APK = REPO / "app/build/outputs/apk/play/debug/app-play-debug.apk"

# Home tiles each wizard preset leaves on the home screen.
PRESET_TILES = {
    "simple": ["home_tile_phone", "home_tile_contacts"],
    "medium": ["home_tile_apps", "home_tile_contacts", "home_tile_gallery", "home_tile_camera",
               "home_tile_whatsapp", "home_tile_phone"],
}

# Tile -> a string only the screen it opens shows.
TILE_SCREENS = {
    "home_tile_phone": "tab_history",
    "home_tile_contacts": "contacts_available_count",
    "home_tile_gallery": "back_to_home",
    "home_tile_camera": "take_photo",
    "home_tile_apps": "all_apps",
}


class Skip(Exception):
    pass


class Battery:
    def __init__(self, d: Device, out: Path, args):
        self.d, self.out, self.args = d, out, args
        self.results = []

    def run(self, name, fn, blocking=False):
        n = len(self.results) + 1
        shot = self.out / f"{n:02d}-{name}.png"
        started = time.time()
        try:
            detail = fn() or ""
            status = "PASS"
        except Skip as e:
            status, detail = "SKIP", str(e)
        except Exception as e:  # noqa: BLE001 -- every failure is reported, the run goes on
            status = "FAIL"
            detail = str(e) if isinstance(e, AssertionError) else traceback.format_exc(limit=2)
        try:
            self.d.screenshot(shot)
        except Exception:  # noqa: BLE001
            shot = None
        self.results.append((n, name, status, detail.strip(), shot, time.time() - started))
        print(f"[{status}] {n:02d} {name}" + (f" -- {detail.strip().splitlines()[0]}" if detail else ""))
        if status == "FAIL" and blocking:
            raise SystemExit(self.report())
        return status

    def report(self) -> int:
        failed = sum(1 for r in self.results if r[2] == "FAIL")
        lines = [
            f"# CalmaPhone play smoke -- {datetime.now():%Y-%m-%d %H:%M}",
            "",
            f"Device `{self.d.serial or 'default'}`, language `{self.d.lang}`, preset `{self.args.preset}`, "
            f"fresh install: {'yes' if self.args.fresh else 'no'}",
            "",
            "| # | Step | Result | Detail |",
            "|---|---|---|---|",
        ]
        for n, name, status, detail, shot, secs in self.results:
            cell = detail.replace("|", "\\|").replace("\n", "<br>")
            link = f" ([png]({shot.name}))" if shot else ""
            lines.append(f"| {n} | {name} | {status}{link} | {cell} |")
        counts = {s: sum(1 for r in self.results if r[2] == s) for s in ("PASS", "FAIL", "SKIP")}
        lines += ["", " · ".join(f"{k}: {v}" for k, v in counts.items())]
        (self.out / "report.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
        print(f"\n{counts}  report: {self.out / 'report.md'}")
        return 1 if failed else 0


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("-s", "--serial")
    p.add_argument("--fresh", action="store_true", help="uninstall + install + setup wizard")
    p.add_argument("--apk", type=Path, default=DEFAULT_APK)
    p.add_argument("--preset", choices=["simple", "medium"], default="medium")
    p.add_argument("--pin", default="1234", help="admin PIN of an already configured app")
    p.add_argument("--lang", help="override the device language used to resolve strings")
    p.add_argument("--call-number", default="612345678", help="caller for the simulated incoming call")
    p.add_argument("--out", type=Path)
    args = p.parse_args()

    d = Device(args.serial, args.lang)
    out = args.out or REPO / "build" / "e2e" / datetime.now().strftime("%Y%m%d-%H%M%S")
    out.mkdir(parents=True, exist_ok=True)
    b = Battery(d, out, args)
    s = d.s
    label = s["app_name"]

    def go_home():
        d.key("KEYCODE_HOME")
        if not d.wait("home_tile_phone", timeout=6):
            raise AssertionError(f"home screen not shown (focus: {d.focus()})")

    def scroll_top():
        for _ in range(4):
            d.swipe_down(0.6)

    # --- first run ---------------------------------------------------------------------------

    def install():
        if not args.apk.exists():
            raise AssertionError(f"APK not found: {args.apk} (./gradlew assemblePlayDebug)")
        removed = d.adb("uninstall", PACKAGE)
        if "DELETE_FAILED_DEVICE_POLICY_MANAGER" in removed:
            raise AssertionError("CalmaPhone is an active device admin and adb cannot remove it: "
                                 "Settings > Apps > CalmaPhone > Uninstall > Deactivate and "
                                 "uninstall, then run again")
        out_ = d.adb("install", "-r", args.apk, timeout=300)
        assert "Success" in out_, out_.strip()
        d.adb("logcat", "-c")
        d.adb("logcat", "-c", "-b", "crash")
        d.shell("am", "start", "-n", f"{PACKAGE}/.MainActivity")
        assert d.wait("wizard_start_button", timeout=15), "setup wizard did not open"
        return f"installed {args.apk.name}, previous HOME: {d.role_holders(HOME_ROLE) or '-'}"

    def walk_to_permissions():
        d.tap("wizard_start_button")
        # The Premium notice exists only in a build with Premium on (T-301).
        if d.wait("premium_notice_title", timeout=3):
            d.tap("premium_notice_continue")
        d.tap(d.scroll_to(f"preset_{args.preset}_desc"))
        assert d.wait("permissions_management_title"), "permissions step not shown"

    def wizard_to_permissions():
        d.tap("wizard_start_button")
        # The Premium notice exists only in a build with Premium on (T-301).
        notice = d.wait("premium_notice_title", timeout=3)
        detail = "no Premium notice (Premium off in this build)"
        if notice:
            body = " ".join(n.text for n in d.dump() if n.text)
            days = re.search(r"(\d+)", body.split(notice.text, 1)[-1])
            detail = f"trial announced: {days.group(1) if days else '?'} days"
            d.tap("premium_notice_continue")
        d.tap(d.scroll_to(f"preset_{args.preset}_desc"))
        assert d.wait("permissions_management_title"), "permissions step not shown"
        return detail

    def default_home():
        d.tap("wizard_set_as_default")
        assert d.accept_role_dialog(label), "HOME role chooser did not appear"
        time.sleep(1.5)
        holder = d.role_holders(HOME_ROLE)
        assert holder == PACKAGE, f"HOME role holder is {holder!r}"
        if not d.wait("permissions_management_title", timeout=4):
            restarted = d.visible("wizard_start_button")
            walk_to_permissions()  # recover so the rest of the battery can run
            raise AssertionError("setup wizard restarted from the intro after becoming the HOME app"
                                 if restarted else f"wizard left the permissions step (focus {d.focus()})")

    def grant_feature(card_res):
        scroll_top()
        d.tap(d.scroll_to(card_res))
        d.tap("activation_grant_all")
        return d.allow_permission_dialogs()

    def phone_permissions():
        accepted = grant_feature("integrated_phone_title")
        need = {"android.permission.CALL_PHONE", "android.permission.READ_CONTACTS",
                "android.permission.READ_PHONE_STATE"}
        granted = d.granted_permissions()
        missing = need - granted
        assert not missing, f"not granted: {sorted(missing)}"
        assert "android.permission.READ_CALL_LOG" not in granted, "READ_CALL_LOG must not be requested in play"
        return f"{len(accepted)} dialogs"

    def dialer_role():
        accepted = grant_feature("integrated_incall_title")
        assert d.accept_role_dialog(label), "DIALER role chooser did not appear"
        accepted += d.allow_permission_dialogs()
        holder = d.role_holders(DIALER_ROLE)
        assert holder == PACKAGE, f"DIALER role holder is {holder!r}"
        return f"{len(accepted)} dialogs"

    def camera_photos():
        if args.preset == "simple":
            raise Skip("camera is off in the simple preset")
        grant_feature("integrated_camera_title")
        missing = {"android.permission.CAMERA", "android.permission.READ_MEDIA_IMAGES"} - d.granted_permissions()
        assert not missing, f"not granted: {sorted(missing)}"

    def notification_access():
        if args.preset == "simple":
            raise Skip("Calma WA is off in the simple preset")
        scroll_top()
        d.tap(d.scroll_to("cat_feat_feature_calma_wa_title"))
        d.tap("activation_grant_all", settle=2)
        # Android 11+ opens Calma's own page (T-214 P-12); older releases list every listener.
        if not d.wait(rid="switchWidget", timeout=3):
            row = d.wait(text=label)
            assert row and "settings" in row.package, f"notification access screen not shown ({d.focus()})"
            d.tap(row)
        d.tap(rid="switchWidget", settle=1.2)
        d.tap(d.scroll_to(rid="settings:id/allow_button"))
        for _ in range(3):
            if PACKAGE in d.focus():
                break
            d.key("KEYCODE_BACK")
            time.sleep(1)
        listeners = d.shell("settings", "get", "secure", "enabled_notification_listeners")
        assert PACKAGE in listeners, "notification listener not enabled"
        assert d.wait("permissions_management_title"), f"did not return to the wizard ({d.focus()})"

    def nothing_pending():
        scroll_top()
        nodes = d.dump()
        if d.find("permissions_attention_title", nodes=nodes):
            pending = d.find("wizard_pending_requirements_desc", nodes=nodes)
            raise AssertionError("wizard still asks for: "
                                 + (pending.text if pending else "(no list shown)")
                                 + " -- with no button to grant it")

    def finish_wizard():
        d.tap("wizard_continue_to_home", settle=2)
        # A-10: with the factory PIN still set, a one-time dialog tells the caregiver the PIN.
        if d.wait("wizard_step_pin_title", timeout=3):
            d.tap("common_understood")
        assert d.wait("admin_submenu_main", timeout=10), "admin settings not shown after the wizard"
        warnings = d.find("admin_health_status_warnings")
        d.tap("back_to_home")
        assert d.wait("home_tile_phone", timeout=6), "home not shown after leaving admin"
        return warnings.text if warnings else "no health warnings"

    def seed_contacts():
        # The receiver's clear=true deletes EVERY raw contact on the device, and a real phone syncs
        # that deletion to its accounts. Seed only emulators (T-217).
        if not d.is_emulator:
            raise Skip("real phone: seeding would delete its whole address book")
        out_ = d.shell("am", "broadcast", "-a", f"{PACKAGE}.SEED_CONTACTS",
                       "-n", f"{PACKAGE}/.core.dev.SeedContactsReceiver", "--ez", "clear", "true")
        if "result=-1" not in out_:
            raise Skip("SeedContactsReceiver missing (release build?)")

    # --- configured app --------------------------------------------------------------------------

    def home_tiles():
        go_home()
        nodes = d.dump()
        missing = [t for t in PRESET_TILES[args.preset] if not d.find(t, nodes=nodes)]
        assert not missing, f"missing tiles: {missing}"
        assert not d.find("home_tile_messages", nodes=nodes), "SMS tile shown in the play build"

    def tiles_open():
        opened = []
        for tile, marker in TILE_SCREENS.items():
            if tile not in PRESET_TILES[args.preset]:
                continue
            go_home()
            d.tap(tile, settle=1.5)
            assert d.wait(marker, timeout=6), f"{tile}: screen marker {marker!r} not shown ({d.focus()})"
            # The gear is the one element only the home screen has; tile labels reappear as titles.
            assert not d.visible("cd_settings"), f"{tile}: still on home"
            opened.append(tile.removeprefix("home_tile_"))
        go_home()
        return ", ".join(opened)

    def back_on_home():
        go_home()
        d.key("KEYCODE_BACK")
        time.sleep(1)
        assert PACKAGE in d.focus() and d.visible("home_tile_phone"), f"Back left home ({d.focus()})"

    def camera_capture():
        if "home_tile_camera" not in PRESET_TILES[args.preset]:
            raise Skip("no camera tile")
        go_home()
        before = d.media_count()
        d.tap("home_tile_camera", settle=2.5)
        d.tap("take_photo", settle=2.5)
        assert d.media_count() > before, "no new image in MediaStore"
        go_home()

    def admin_hint():
        go_home()
        gear = d.wait("cd_settings")
        assert gear, "settings gear not found"
        d.tap(gear, settle=1.2)
        assert not d.visible("admin_pin_title"), "a short tap opened the PIN screen"
        # What a caregiver does next after reading "hold to open".
        d.hold(*gear.center, 2000)
        opened = d.wait("admin_pin_title", timeout=3)
        go_home()
        assert opened, "after a short tap, the 'hold to open' banner covers the gear and swallows the hold"

    def admin_gate():
        go_home()
        time.sleep(6)  # outlast any banner left by admin_hint
        gear = d.wait("cd_settings")
        assert gear, "settings gear not found"
        d.hold(*gear.center, 2000)
        assert d.wait("admin_pin_title", timeout=4), "holding the gear did not open the PIN screen"
        for digit in "000000":
            d.tap(text=digit, settle=0.2)
        assert d.wait("pin_error", timeout=3), "wrong PIN not rejected"
        for digit in args.pin:
            d.tap(text=digit, settle=0.2)
        assert d.wait("admin_submenu_main", timeout=5), "correct PIN did not open admin settings"

    def premium():
        if not d.visible("admin_submenu_main"):
            admin_gate()
        try:
            entry = d.scroll_to("admin_submenu_premium")
        except AssertionError:
            go_home()
            raise Skip("no Premium entry in Admin (Premium off in this build)") from None
        d.tap(entry)
        assert d.wait("premium_buy_heading", timeout=6), "Premium screen not shown"
        # Read on the Premium screen itself: in the admin list the status line can sit just
        # below the fold, depending on where the scroll stopped.
        trial = d.find("premium_status_trial")
        detail = trial.text if trial else "no trial status line"
        if d.visible("premium_play_unavailable"):
            try:
                d.scroll_to("premium_code_heading", max_swipes=5)
            except AssertionError:
                raise AssertionError("Google Play billing reported unavailable, but no activation-code "
                                     "entry is offered") from None
            detail += "; Play unavailable, activation code offered"
        go_home()
        return detail

    def cold_restart():
        d.shell("am", "force-stop", PACKAGE)
        time.sleep(1)
        d.key("KEYCODE_HOME")
        assert d.wait("home_tile_phone", timeout=12), f"home not shown after restart ({d.focus()})"
        assert not d.visible("wizard_start_button"), "setup wizard shown again after restart"

    def sound_protection():
        # "Zero isolation": every way of silencing the phone is undone by VolumeLockManager.
        d.shell("cmd", "audio", "set-volume", "2", "0")
        d.shell("cmd", "audio", "set-ringer-mode", "SILENT")
        d.shell("cmd", "notification", "set_dnd", "on")
        time.sleep(4)
        volume = int(re.search(r"-> (\d+)", d.shell("cmd", "audio", "get-stream-volume", "2")).group(1))
        zen = d.shell("settings", "get", "global", "zen_mode").strip()
        mode = re.search(r"mode \(external\) = (\w+)", d.shell("dumpsys", "audio"))
        problems = []
        if volume == 0:
            problems.append("ring volume left at 0")
        if zen != "0":
            problems.append(f"Do Not Disturb left on (zen_mode={zen})")
        if mode and mode.group(1) != "NORMAL":
            problems.append(f"ringer mode left at {mode.group(1)}")
        assert not problems, "; ".join(problems)
        return f"ring volume {volume}, ringer NORMAL, DND off"

    def console():
        reply = d.adb("emu", "avd", "name").strip()
        if not reply or reply.startswith("KO"):
            raise Skip(f"no emulator console ({reply or 'no reply'}); copy "
                       "~/.emulator_console_auth_token from the machine running the emulator")

    def incoming_call():
        console()
        number = args.call_number
        go_home()
        d.adb("emu", "gsm", "call", number)
        try:
            assert d.wait("call_answer", timeout=10), "incoming-call screen not shown"
            time.sleep(1)  # let the call screen finish entering before touching it
            d.tap("call_answer", settle=2)
            if not d.wait("call_ongoing", prefix=True, timeout=4) and d.visible("call_answer"):
                d.tap("call_answer", settle=2)
            assert d.wait("call_ongoing", prefix=True, timeout=6), "call not shown as ongoing after answering"
            d.key("KEYCODE_BACK")
            time.sleep(1)
            assert d.visible("call_ongoing", prefix=True), "Back left the ongoing-call screen"
            d.tap("call_hangup", settle=2)
        finally:
            d.adb("emu", "gsm", "cancel", number)
        assert d.wait("home_tile_phone", timeout=10), "home not restored after hanging up"
        d.tap("home_tile_phone", settle=1.5)
        d.tap("tab_history", settle=1.5)
        assert d.wait("call_type_incoming"), "answered call missing from the call history"
        go_home()
        return f"answered, Back kept the call, hung up, logged ({number})"

    def missed_call():
        console()
        number = "699000111"  # not in the seeded address book
        go_home()
        d.adb("emu", "gsm", "call", number)
        assert d.wait("call_answer", timeout=10), "incoming-call screen not shown"
        d.adb("emu", "gsm", "cancel", number)
        assert d.wait("home_tile_phone", timeout=10), "home not restored after the caller hung up"
        nodes = d.dump()
        line = d.find(text=number, prefix=True, nodes=nodes)
        assert line, "no missed-call card on the home screen"
        label = d.find("home_tile_apps", nodes=nodes)
        height = line.bounds[3] - line.bounds[1]
        if label and height < 0.4 * (label.bounds[3] - label.bounds[1]):
            raise AssertionError(f"missed-call card is clipped: '{line.text}' is {height}px tall")
        return line.text

    def no_crashes():
        crashes = d.crash_log()
        assert not crashes, crashes[:1500]

    if args.fresh:
        b.run("install", install, blocking=True)
        b.run("wizard_to_permissions", wizard_to_permissions, blocking=True)
        b.run("default_home", default_home)
        b.run("phone_permissions", phone_permissions)
        b.run("dialer_role", dialer_role)
        b.run("camera_photos", camera_photos)
        b.run("notification_access", notification_access)
        b.run("nothing_pending", nothing_pending)
        b.run("finish_wizard", finish_wizard, blocking=True)
        b.run("seed_contacts", seed_contacts)
    b.run("home_tiles", home_tiles)
    b.run("tiles_open", tiles_open)
    b.run("back_on_home", back_on_home)
    b.run("camera_capture", camera_capture)
    b.run("admin_hint", admin_hint)
    b.run("admin_gate", admin_gate)
    b.run("premium", premium)
    b.run("cold_restart", cold_restart)
    b.run("sound_protection", sound_protection)
    b.run("incoming_call", incoming_call)
    b.run("missed_call", missed_call)
    b.run("no_crashes", no_crashes)
    return b.report()


if __name__ == "__main__":
    sys.exit(main())
