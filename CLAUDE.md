# UnicodeInputAndroid

Android counterpart of `github.com/x100proof/UnicodeSymbolsInput` (macOS). An
accessibility service, not a keyboard: the user keeps their own keyboard (e.g. Gboard).
Read `docs/design.md` before changing how replacements work.

This repo is **public**. Never commit server names, URLs, paths or other details of a
particular machine: they belong in `publish.local`, `local.properties` or
`CLAUDE.local.md`, which are not committed.

@CLAUDE.local.md

## Build, test, publish

- `./gradlew :app:testDebugUnitTest` must pass before a publish (`publish.sh` runs it).
- `publish.sh` reads its targets from `publish.local` (see `publish.local.example`) and
  passes the update and device-log URLs to the build. Plain Gradle builds have neither.
- Never add `am force-stop` of this package to the update path: Android switches off
  the accessibility service of a force-stopped app (checked on Android 14).

## Symbol data

`app/src/main/assets/Sets/` is a copy; the macOS repo is the source of truth. Update with
`scripts/sync-sets.sh <macOS checkout>`, never by hand-editing the JSON.

## Emulator testing

- Enable the service with
  `adb shell settings put secure enabled_accessibility_services xyz.usr0.unicodeinput/.SymbolService`.
- Don't use `uiautomator dump` while testing: it disconnects every accessibility service
  for a moment. Use `adb exec-out screencap -p` and `adb logcat -s USIDIAG` instead.
- `adb shell "input text '\to'"` types one backslash; `'\\to'` types two.
