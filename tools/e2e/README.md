# Device smoke tests (adb + UI Automator)

Black-box tests that drive the installed app over adb, the way a person would: system permission
dialogs, the HOME and DIALER role choosers, Settings pages, the home screen, the admin PIN. Nothing
is added to the app; the APK under test is the one users get.

Screens are read with `uiautomator dump` and matched by **string resource name**
(`home_tile_phone`, `pin_error`), resolved from `app/src/main/res/values-<lang>/strings.xml` for the
device's language, so a reworded string or a phone in Catalan does not break a test. System
dialogs are matched by their resource ids. Only the Python 3.10+ standard library is needed.

## Run

```bash
./gradlew assemblePlayDebug

# First run on a clean install: uninstalls Calma Launcher (settings and PIN are lost), installs
# without pre-granted permissions, walks the setup wizard, then runs every check below.
python3 tools/e2e/play_smoke.py -s emulator-5554 --fresh

# App already set up: home, tiles, admin PIN, Premium, restart. --pin if it is not 1234.
python3 tools/e2e/play_smoke.py -s emulator-5554

# Other preset, other language for string lookup
python3 tools/e2e/play_smoke.py --fresh --preset simple --lang ca
```

Each step prints PASS / FAIL / SKIP; screenshots and `report.md` go to `build/e2e/<timestamp>/`.
The exit status is 1 when any step fails. A failed step that leaves the app unusable (install,
wizard) stops the run; any other failure is recorded and the run goes on.

## What it covers (`play_smoke.py`)

| Step | Checks |
|---|---|
| install | clean install, the setup wizard opens |
| wizard_to_permissions | intro, Premium notice (trial length), preset, permissions step |
| default_home | HOME role granted, and the wizard is still on the permissions step afterwards |
| phone_permissions, dialer_role, camera_photos, notification_access | each feature card grants what it needs |
| nothing_pending | no requirement is left pending without a way to grant it |
| finish_wizard | A-10 PIN reminder, admin settings, back to home |
| seed_contacts | 5 test contacts (debug builds: `SeedContactsReceiver`). Emulators only: it deletes every contact on the device first, so on a real phone it is skipped |
| home_tiles, tiles_open | the preset's tiles, no SMS tile in `play`, each tile opens its screen |
| back_on_home, camera_capture | Back never leaves home; a photo reaches MediaStore |
| admin_hint, admin_gate | short tap does not open admin; hold + wrong PIN + right PIN |
| premium | trial status; activation code offered when Google Play says billing is impossible |
| cold_restart | force-stop: home comes back, no wizard |
| sound_protection | ring volume 0, silent mode and Do Not Disturb are all undone |
| incoming_call | answer, Back keeps the call, hang up, the call is in the history |
| missed_call | unknown caller hangs up: missed-call card on home, not clipped |
| no_crashes | crash buffer has no Calma Launcher crash |

The two call steps need the emulator console and are skipped without it.

## Requirements and limits

- An emulator or phone in adb, unlocked and awake. Use a debug build: release builds set
  `FLAG_SECURE`, so screenshots come out black (the dump still works).
- `--fresh` cannot remove the app while it is an active device admin ("uninstall protection");
  the run stops and says how to deactivate it.
- Simulated calls and SMS need the emulator console. `adb emu` authenticates with
  `~/.emulator_console_auth_token` of the machine running the emulator; when the emulator runs on
  another host, copy that file to this machine's home directory.
- The Settings and permission-controller ids are those of AOSP / Pixel images. MIUI and other skins
  rename them, so the `--fresh` part is meant for emulators; the rest works on real phones.
- Never point `--fresh` at a phone someone uses: see the real-device rules in `tasks/VERIFY.md`.
