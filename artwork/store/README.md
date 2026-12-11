# Google Play store listing (T-224)

One folder per Play Console language, laid out the way `fastlane supply` expects:

| File | Play Console field | Limit |
| :--- | :--- | :--- |
| `title.txt` | App name | 30 |
| `short_description.txt` | Short description | 80 |
| `full_description.txt` | Full description | 4000 |
| `featureGraphic.png` | Feature graphic (light theme, default) | 1024×500, 24-bit PNG |
| `featureGraphic_dark.png` | Feature graphic (dark theme) | 1024×500, 24-bit PNG |
| `phoneScreenshots/*.png` | Phone screenshots, light theme (default), in file order | 1080×1920 (9:16), 24-bit PNG |
| `phoneScreenshots_dark/*.png` | Phone screenshots, dark theme, in file order | 1080×1920 (9:16), 24-bit PNG |
| `promo_video.mp4` | Not uploaded: Play takes a YouTube URL (upload it unlisted, ads off) | 1080×1920, ~45 s |

Languages: `es-ES` (default), `ca`, `en-US`. App icon: `../calma_icon_512.png`.

## How they are made

No personal data, never the test phone (owner requirement 2026-10-09): every name, number,
address and photo is fictional, from `DemoData` in `app/src/test/java/org/calmaphone/app/store/`.

1. `tools/store/capture_store_assets.sh` renders every screen with Robolectric in the light theme
   and exports the demo data (`build/store-capture/demo/`).
2. `python3 tools/store/emulator_capture.py -s <emulator> --clips` stages an emulator with that
   data and captures the real app: screens to `build/store-capture/device/`, video clips to
   `build/store-capture/clips/`. It refuses a real phone (staging wipes contacts, call log and
   photos). See `tools/store/README.md`.
3. `tools/store/capture_store_assets.sh` again: the emulator screens replace the renders, and the
   captions from `tools/store/captions.json` are added.
4. `python3 tools/store/make_promo_video.py` cuts the clips into `promo_video.mp4`.

Shots from the emulator: Home, Calma Teléfono, incoming call, Calma WA, Calma Fotos, Calma ID.
Rendered: the camera (the emulator's virtual camera films a TV showing a test pattern; the render
puts a demo photo in the viewfinder) and the setup presets (shown only during the first setup).

## Wording rules (docs/google-play-release.md §5 and §7)

No medical claims, no "kiosk", no promise that the phone cannot be misused, nothing about SMS or
self-update (absent from the `play` flavour). v1 is free; the neutral future-subscription sentence
from §7 closes each description. WhatsApp is named only to say what Calma WA works with, followed
by the trademark notice.
