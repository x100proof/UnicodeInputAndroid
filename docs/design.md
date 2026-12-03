# Design

## The constraint

The macOS project is an input method: it receives every key before the app does, holds
the command as underlined "marked" text, and decides what each key does. On Android, an
input method *is* the keyboard (one at a time), and the user wants to keep Gboard. The
only way to act on another keyboard's typing is an **accessibility service**, which is
told about text changes *after* the app has applied them and can then edit the field.

So the macOS `Composer` (a key-by-key state machine) becomes `Expander`: given the
field's text and the cursor, decide whether the character just typed ends a command, and
what to replace.

## The app's screens (`ui/`)

Three Compose (Material 3) screens, switched in `MainActivity`:

- **Finder** (main page): search and browse the active sets' symbols; tap copies, hold
  shows details. The categories and Unicode names come from the macOS cheat-sheet
  generator: `scripts/export-browse.py` calls its `prover_entries` / `emoji_entries` and
  writes `assets/Sets/browse/<set>.json` (run by `sync-sets.sh`). `SymbolSearch` ranks
  an exact command, then command prefixes, the symbol, names, and command substrings;
  search results are grouped per set so "arrow" doesn't bury maths arrows under emoji.
  The service ignores the search field (its accessibility label), so `\to` typed there
  stays a search term.
- **Settings**: grouped like Android's Settings.
- **Setup**: turn on, start key, try it. Shown on first launch unless the service is
  already on, and from "Turn on" / "Set up again".

## Start key (`Leader`)

`\` (default, as on macOS), `,,` or `;`, chosen in the app. Reaching `\` on Gboard takes
four taps (?123, =\<, \, ABC); `,,` is on the letter layout. Candidates were checked
against the sets: `,,` makes only Agda's `,` unreachable and `;` only Agda's `;` and
`z;`; `/` was rejected because "and/or" would become "and∨" (`\or`), `@` because of
"@all", `..` and `''` because they clash with dozens of commands. The leader's first
character also ends a command (so `,,to,,to` chains, and `,,all,` gives `∀,`). Only `\`
has the doubled escape; the others are too rare in ordinary text to need one.

## How a replacement happens (`SymbolService`)

1. `TYPE_VIEW_TEXT_CHANGED` arrives (no batching: `notificationTimeout` is 0).
2. Ignore deletions, password fields, hint text, text this service just wrote, and
   insertions of more than one character (paste, dictation, a picked suggestion).
3. `Expander.find(text, cursor)`. If the character before the cursor is Space, newline
   or `\`, and `\name` precedes it with `name` in the active table, replace `\name`.
4. Apply it with the chosen method: `ACTION_SET_TEXT` then `ACTION_SET_SELECTION`
   (default), or select the command, put the symbol on the clipboard and `ACTION_PASTE`.

The clipboard can't be restored afterwards: since Android 10 only the focused app and the
default keyboard may read it. The paste method therefore leaves the symbol there, and
marks the clip as sensitive so it stays out of the clipboard preview.

## Making it work in other apps

Apps differ in what their fields tell accessibility services, so the service is lenient:

- `flagIncludeNotImportantViews`, for fields marked not important for accessibility.
- No text on the node: use the text the change event carries.
- The node's cursor can lag one character behind the change in some apps, so both it and
  the event's `fromIndex + addedCount` are tried.
- `ACTION_SET_TEXT` refused: fall back to pasting (logged as `SET_TEXT>PASTE`).
- Web editors (Chrome, and WebView apps such as Capacitor ones) get their own path,
  `WebEdit` (logged as `WEB`). Their editors undo `ACTION_SET_TEXT`. Chrome's text for a
  one-block-per-line editor (CodeMirror) leaves out blank lines, while its cursor
  positions count them, so positions are counted back from the node's own cursor. A line's
  end can't be selected (it lands on the next line), so a command finishing there gets a
  space typed after it first, left at the line's end. Each step waits 120 ms (60 ms
  sometimes lost a step on the emulator), since the editor applies actions late and a
  paste reads the clipboard late. Enter at a line's end shows up as one or more line
  breaks added at once (blank lines appear in Chrome's text), not as a typed character.

When a trigger (Space, newline, `\`) is typed after a backslash and nothing is replaced,
the service logs a `skip` event with a reason (`no_source`, `not_editable`, `hint`,
`no_text`, `multi_char`, `no_command`) plus the package, class, cursor and lengths, never
the text. An unknown command (`\ome`) is only logged when the node and the event
disagree. Failed replacements log the node's action ids. With a device-log endpoint
configured (see the README's Diagnostics), these arrive there as JSON lines; otherwise
read them with `adb logcat -s USIDIAG`.

## The suggestion list (`SuggestionPanel`)

The macOS `CandidatePanel`, as a `TYPE_ACCESSIBILITY_OVERLAY` window with
`FLAG_NOT_FOCUSABLE`, so the keyboard stays up and the field keeps the cursor.

- **When.** On text, cursor (`TYPE_VIEW_TEXT_SELECTION_CHANGED`) and focus changes,
  `Expander.pending` finds `\typed` ending at the cursor (an unpaired backslash, no
  whitespace since). Non-empty `typed` shows the list; anything else hides it. Only the
  field the list belongs to can hide it this way: events from views that aren't editable,
  or from other editable views without focus, are ignored, and missing text or cursor
  leaves the list as it is. A `TYPE_WINDOW_STATE_CHANGED` from another package hides it,
  unless the package is an installed keyboard (Gboard changes window when it switches
  layers) or this app (its own list window). Hides for those outside reasons are logged
  as `panel_hidden` with the reason and the package that caused them.
  (Fixed 2026-12-02: in the Claude app the list flashed and vanished.)
- **Where.** Above the line being typed on, else below it, and always between the status
  bar and the keyboard's window (found with `flagRetrieveInteractiveWindows`); with too
  little room on either side it shows fewer rows. When the app doesn't say where its
  characters are, the anchor is the whole field; a field reaching under the keyboard
  counts as ending at its edge, and one filling the screen gets the list just above the
  keyboard. (Fixed 2026-12-03: the list could sit on the keyboard.)
- **What.** `SymbolTable.candidates(typed)`: shortest first, so an exact match is the
  first row and is highlighted. At most 50 rows are built, 5 visible, then it scrolls.
  The footer gives the macOS states: "Space inserts ∀", "Not a command yet", "No command
  starts with \…", and the match count.
- **Where.** Just above the line, else below it. The line is the screen rectangle of the
  command's backslash from `EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY`; apps that don't
  report character positions get the field's bounds instead.
- **Tap.** Replaces the command (re-read from the field at tap time) with the symbol, no
  space after, by the same replace method as Space.

## Updates (`Updater`)

Only in builds given an update manifest URL (`publish.sh` passes it). On each launch of
the settings screen (and on **Check for updates**) read `latest.json`; if its
`versionCode` is newer, download the APK, check the SHA-256, and stream it into
`pm install -r -S <size> && am start …` run by Shizuku as the shell user. Only a
user-initiated check asks Shizuku for permission or falls back to the browser.

Shizuku updaters often run `am force-stop` before relaunching. This app must not: force-stopping
removes the package's accessibility service from the enabled list (checked on the
emulator: enabled and bound services both empty afterwards), so the user would have to
switch it on again after every update. Plain `pm install -r` keeps it enabled, and the
system rebinds it a few seconds after the install (checked the same way).

## Verified so far (2026-12-02, emulator, Android 14, Gboard)

- Typing with Gboard's own keys: `\to` Space → `→ `, `\all` Space → `∀ ` (`SET_TEXT`).
- Through injected key events: `\all\N` → `∀ℕ`, `\:tada:` + Return → 🎉 and a newline,
  `\ome` left alone, `\\to` → `\to`, `\to\to` → `→→`.
- The paste method: `a \to b` → `a → b`, cursor in place.
- Suggestions: `\al` lists 9 matches above the line, anchored at the backslash;
  `\all` highlights the exact match ("Space inserts ∀"); tapping `\allm` gives `∀ᵐ` with
  the keyboard still up; `\zq` shows "No command starts with \zq"; Home removes the list.

Not yet tried: other apps (Chrome and WebViews, Messages, Signal, Slack, Google Docs,
Termux, Jetpack Compose fields), and where the list goes in apps that don't report
character positions. On a phone: replacements work in the Claude app and WhatsApp.

## Deferred / not yet implemented

- **Hiding the list when the keyboard is closed** with the field still focused: no event
  arrives, so the list stays until the cursor moves or the app changes.
- **Refusing Space on a partial command** (`\ome`). The service only learns of the Space
  after it is typed. A possible substitute is a short haptic or a flash of the overlay.
- **Return in single-line fields** submits before the service sees it. No fix known.
- **Cheat sheets.** The macOS project generates searchable HTML pages per set
  (`scripts/make-cheatsheet.py`); they could be bundled and shown in a WebView.
- **Hardware keyboards.** A separate input method would let a physical keyboard behave
  exactly like macOS (Tab, Esc, arrows), but only while it is the active keyboard.
