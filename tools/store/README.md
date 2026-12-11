# Store capture kit (T-223, T-224)

Screenshots, feature graphic and promotional video for the Google Play listing, made from the
real app with fictional data. Output: `artwork/store/<Play locale>/` (see its README).

## Emulator

Any AVD with a 1080×2400 screen, a userdebug image (`adb root` must work: Google APIs, or the
16 KB-page images), gesture navigation and the emulator console reachable from this machine
(`adb emu avd name` answers; when the emulator runs on another host, copy its
`~/.emulator_console_auth_token` here). The reference run used `Resizable_Experimental`, Android 17.

If the emulator resumes from a Quick Boot snapshot with Calma already running, text can render
with missing glyphs: restart the app or cold-boot the emulator (`-no-snapshot-load`).

## Run

```bash
./gradlew assemblePlayDebug
python3 tools/e2e/play_smoke.py -s emulator-5554 --fresh   # clean install + setup wizard
tools/store/capture_store_assets.sh                         # renders, exports build/store-capture/demo/
python3 tools/store/emulator_capture.py -s emulator-5554 --clips
tools/store/capture_store_assets.sh                         # frames the emulator screens
python3 tools/store/make_promo_video.py
```

`emulator_capture.py` refuses a serial that is not an emulator. Per language it:

- deletes every contact, call-log entry and photo, then adds the demo people (with WhatsApp's
  contact rows), the eight demo photos and, through the debug-only `ImportSettingsReceiver`, the
  demo settings: light theme, Calma ID with name, address and emergency contacts, Calma Mapa on,
  Apps and SOS tiles off;
- installs an empty `com.whatsapp` package (no code, built with aapt2) so Calma WA sees WhatsApp,
  and uninstalls it at the end;
- sets the clock to 10:30 tomorrow (missed calls only count after the call history was last
  opened), battery 85 %, full signal; automatic time is switched back on at the end;
- rings from the daughter (incoming-call shot, then the missed call on Home) and captures each
  screen; with `--clips` it records the call, answer, Calma WA, photos and Calma ID scenes.

## Files

| File | Role |
| :--- | :--- |
| `captions.json` | Screenshot and video captions per language, feature-graphic tagline |
| `capture_store_assets.sh` | Robolectric renders + framing (`StoreListingCapture`, `StoreFrame`) |
| `emulator_capture.py` | Emulator staging, screens and clips |
| `make_promo_video.py` | Promotional video (ffmpeg) |
