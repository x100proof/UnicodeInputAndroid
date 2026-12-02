#!/usr/bin/env bash
# Copy the symbol sets from a checkout of the macOS project
# (github.com/x100proof/UnicodeSymbolsInput) into the app's assets, with the symbol
# finder's categories (scripts/export-browse.py).
# That repo is the source of truth for the data and the class rules; this repo
# only bundles it. Run `./gradlew test` afterwards: it re-checks the rules.
#
#   scripts/sync-sets.sh ../UnicodeSymbolsInput
set -euo pipefail
SRC="${1:?usage: scripts/sync-sets.sh <path to UnicodeSymbolsInput checkout>}"
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$HERE/app/src/main/assets/Sets"
[ -f "$SRC/Sets/catalog.json" ] || { echo "no Sets/catalog.json under $SRC" >&2; exit 1; }
rm -rf "$DEST"
mkdir -p "$DEST"
# The cheat-sheet categories (Sets/categories) aren't needed on Android.
( cd "$SRC/Sets" && find . -name categories -prune -o -type f -print | cpio -pdm --quiet "$DEST" )
# The symbol finder's categories and names, computed by the macOS cheat-sheet generator.
python3 "$HERE/scripts/export-browse.py" "$SRC" "$DEST/browse"
rev="$(git -C "$SRC" rev-parse --short HEAD 2>/dev/null || echo unknown)"
echo "$rev" > "$DEST/SOURCE_REVISION"
echo "synced Sets/ from $SRC at $rev"
