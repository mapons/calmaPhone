# Contributing to CalmaPhone

Thank you for helping make smartphones calmer and more accessible for older adults.

## Design Principles

1. **Dignified adult UX:** No childish illustrations, no patronizing copy, high contrast (AAA where possible), generous touch targets (`>= 48dp`, senior primary targets `>= 64dp`), and tactile feedback.
2. **Light theme by default, Dark OLED optional:** Every screen must be legible in both `LightPalette` and `DarkPalette`.
3. **Zero surprises on the `play` flavor:** Never add `INTERNET`, `READ_CALL_LOG`, SMS, or tracking permissions to `app/src/play/` or `app/src/main/AndroidManifest.xml`.
4. **English in code, localized UI strings:** Keep identifiers, comments, commits, and docs in English; user-facing UI strings belong in `res/values*/strings.xml` (EN, ES, CA).

## Local Development Checks

Before opening a pull request, please verify:

```bash
./gradlew -PallowDebugSignedRelease testPlayDebugUnitTest testDeviceOwnerDebugUnitTest
./gradlew -PallowDebugSignedRelease lintPlayDebug lintDeviceOwnerDebug detekt
```

## Regenerating Icons & Store Assets

- Brand icons (`artwork/svg/` → Android adaptive layers, mipmaps, 512/1024px icons, website icon):
  ```bash
  python3 artwork/generate_assets.py
  ```
- Store screenshots (Light default + Dark OLED, ES/CA/EN):
  ```bash
  bash tools/store/capture_store_assets.sh
  ```

## Secrets & Personal Data

Never commit keystores (`*.keystore`, `*.jks`), `local.properties`, `provisioning_config.json`, private ECDSA keys, or real personal phone numbers/addresses. Use fictional demo data in tests and screenshots.
