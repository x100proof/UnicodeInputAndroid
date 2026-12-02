# Unicode Input for Android

Type symbols by name in any Android app, with your normal keyboard: `\to` then Space
gives `→`, `\all` gives `∀`, `\:tada:` gives 🎉.

This is the Android counterpart of
[Unicode Symbols Input](https://github.com/x100proof/UnicodeSymbolsInput), the macOS input
method, and uses the same symbol sets: **Lean 4** (default) or **Agda** for prover
symbols, and **Gemoji** for emoji shortcodes.

## Why it isn't a keyboard

On macOS an input method sits on top of the keyboard. Android runs one keyboard at a
time, and no app can add a layer on top of Gboard (or any other keyboard). So Unicode
Input is an **accessibility service**: it watches the text field you are typing in, and
when a backslash command is followed by Space, it replaces the command with its symbol.
You keep Gboard's autocorrect, swipe typing and voice input.

## Typing

| You type          | You get                                                        |
|-------------------|----------------------------------------------------------------|
| `\to` Space       | `→ `                                                           |
| `\to` Return      | `→` and a new line (in fields that take several lines)         |
| `\to\to` Space    | `→→ `: a backslash ends one command and starts the next        |
| `\ome` Space      | `\ome `: anything that isn't a command is left as typed        |
| `\\to` Space      | `\to `: a doubled backslash is a literal one                   |

Gboard's `\` key is on the second symbols page: **?123**, then **=\\<**.

**Start key.** Commands start with `\` by default, as on the Mac, but on Gboard that key
is on the second symbols page. Under **Start key** in the app you can switch to `,,`
(two commas, on the letter keys: `,,to` Space → `→`) or `;`. With `,,`, a single comma
after a command also ends it (`,,all,` → `∀,`), and with `;` a semicolon does. A
command that contains the start key can't be typed with it: Agda's `\,` with `,,`,
Agda's `\;` and `\z;` with `;`. The doubled-backslash escape only applies to `\`.

While you type a command, a list floats just above the line showing every command that
starts with what you've typed, shortest first, with its symbol. The row Space would
insert is highlighted, and the footer says what Space will do. If it says **Not a
command yet**, keep typing or tap a row; if it says **No command starts with …**, there
is no such command. Tap any row to insert its symbol in place of what you've typed. The
list never takes the keyboard away, and **Suggestions** on the settings screen turns it
off.

Differences from the macOS version, which come from working on text the keyboard has
already typed (see [docs/design.md](docs/design.md)):

- Tab and the arrow keys don't step through the list; tap a row instead.
- Space after an unfinished command is typed normally rather than refused.
- Return in a one-line field still sends or submits.

## Install

There are no prebuilt downloads: build the APK (see [Build](#build)) and install it on the
phone, for example with `adb install app/build/outputs/apk/debug/app-debug.apk`.

1. Install the APK. If Google Play Protect blocks it, tap **More details** → **Install
   anyway**; if it offers no way round, turn off **Scan apps with Play Protect** in the
   Play Store's Play Protect settings for the install, then turn it back on.
2. Open **Unicode Input**. A short setup walks you through the rest: tap **Open
   Accessibility settings**, choose **Unicode Input** and turn it on. Android warns that the service can read your screen, because
   it reads the field you are typing in to find commands. It doesn't keep what you type,
   and sends nothing unless the build was given a diagnostics endpoint (see
   [Diagnostics](#diagnostics)).
3. If the switch is greyed out ("Restricted setting"), go back to the app, tap **Open
   App info**, tap **⋮** at the top right and choose **Allow restricted settings**. Then
   try step 2 again. Android 13 and later ask this for any app installed outside the
   Play Store.
4. Choose a start key, and try it in the box on the last step.

## The app

The main page is a **symbol finder**, like the macOS cheat sheets. Search by command
(`to`), name (`arrow`, `integral`, `smile`) or the symbol itself (`ℕ`), or browse the
categories of the active sets (Logic and sets, Arrows, Greek, … and the emoji
categories). Tap a symbol to copy it; hold it to see every command that types it, its
Unicode name and code point. The finder works even while the service is off.

**Settings** (⚙) has the start key, suggestions, the symbol sets (one maths set, one
emoji set, or Off for either), the replace method, updates and recent activity:

- **Rewrite the field** (default) sets the field's whole text and puts the cursor back.
  It doesn't touch the clipboard.
- **Paste over the command** selects the command and pastes the symbol. It may work in
  apps where rewriting doesn't, but it leaves the symbol on the clipboard.

## Build

Needs JDK 17 and the Android SDK (platform 35).

```sh
./gradlew :app:testDebugUnitTest      # catalog rules + command handling
./gradlew :app:assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
```

## Self-hosted updates (optional)

`publish.sh` tests and builds the app, then copies it and an update manifest
(`latest.json`) to a directory you serve over HTTPS. Copy `publish.local.example` to
`publish.local` (not committed) and set where that directory is and its URL. Builds made
by `publish.sh` know the manifest's URL; plain Gradle builds don't, and have no
**Updates** section.

With [Shizuku](https://shizuku.rikka.app/) running, such a build updates itself: each
time you open it, it checks the manifest and installs a newer build without the install
prompt, then reopens. The accessibility service stays on. The first time, tap **Allow
updates in Shizuku** (under **Updates**) and approve it in Shizuku. Without Shizuku, the
app says an update is available, and **Check for updates** opens the download in the
browser.

## Symbol data

`app/src/main/assets/Sets/` is copied from the macOS project, which is the source of truth
for the sets and their rules (`Sets/SOURCE_REVISION` records the commit). To update it:

```sh
scripts/sync-sets.sh ../UnicodeSymbolsInput   # a checkout of the macOS project
./gradlew :app:testDebugUnitTest              # re-checks: no command shared between classes
```

## Diagnostics

The app shows its recent activity at the bottom of its screen and logs to logcat (tag
`USIDIAG`). A build can also POST each event as a JSON line to an endpoint of your own:
set `DEVLOG_URL` in `publish.local`, or `usi.devlogUrl` in `local.properties`. An event
records the app package, the command, the replace method and whether it worked, never
the text of the field.

## Credits and licence

MIT, see [LICENSE](LICENSE). The bundled symbol data keeps its own licences, in
`app/src/main/assets/Sets/licenses/`: Lean 4 abbreviations from
[leanprover/vscode-lean4](https://github.com/leanprover/vscode-lean4) (Apache 2.0), Agda's
from [banacorn/agda-mode-vscode](https://github.com/banacorn/agda-mode-vscode) (MIT), and
emoji shortcodes from [github/gemoji](https://github.com/github/gemoji) (MIT).
