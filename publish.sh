#!/usr/bin/env bash
# Test, build and publish Unicode Input to a directory served over HTTPS, with the update
# manifest (latest.json) that the app's Shizuku updater reads.
#
#   cp publish.local.example publish.local   # once; fill in your own paths and URLs
#   bash publish.sh
#
# publish.local is not committed. It sets:
#   SERVE_DIR            where the APKs and latest.json are written (served by your web server)
#   BASE_URL             the URL that SERVE_DIR is served at
#   DEVLOG_URL           optional: where the app POSTs diagnostics ("" for none)
#   ANDROID_ENV_SCRIPT   optional: a script to source for JAVA_HOME / the Android SDK
#
# The build is debug-signed: keep the same debug keystore and updates install over the
# previous build.
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CONFIG="$HERE/publish.local"
[ -f "$CONFIG" ] || { echo "missing $CONFIG (copy publish.local.example)" >&2; exit 1; }
# shellcheck source=/dev/null
source "$CONFIG"
: "${SERVE_DIR:?set SERVE_DIR in publish.local}" "${BASE_URL:?set BASE_URL in publish.local}"
if [ -n "${ANDROID_ENV_SCRIPT:-}" ]; then
    # shellcheck source=/dev/null
    source "$ANDROID_ENV_SCRIPT"
fi

export USI_UPDATE_MANIFEST_URL="$BASE_URL/latest.json"
export USI_DEVLOG_URL="${DEVLOG_URL:-}"

EPOCH_S="$(date -u +%s)"
export USI_BUILD_EPOCH_MS="${EPOCH_S}000"
VCODE=$(( EPOCH_S - 1577836800 ))          # must match app/build.gradle.kts
BUILD_ISO="$(date -u -d "@${EPOCH_S}" +%Y-%m-%dT%H:%M:%SZ)"
export USI_BUILD_SHA="$(cd "$HERE" && find app/src -type f | sort | xargs sha256sum | sha256sum | cut -c1-12)"

echo "==> testing and building versionCode=$VCODE ($BUILD_ISO, src $USI_BUILD_SHA)"
( cd "$HERE" && ./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug )

APK_SRC="$HERE/app/build/outputs/apk/debug/app-debug.apk"
[ -f "$APK_SRC" ] || { echo "expected APK not found: $APK_SRC" >&2; exit 1; }
SHA="$(sha256sum "$APK_SRC" | cut -d' ' -f1)"
APK_NAME="unicodeinput-${VCODE}.apk"

mkdir -p "$SERVE_DIR"
install -m 0644 "$APK_SRC" "$SERVE_DIR/$APK_NAME"
install -m 0644 "$APK_SRC" "$SERVE_DIR/latest.apk"
cat > "$SERVE_DIR/latest.json" <<JSON
{
  "applicationId": "xyz.usr0.unicodeinput",
  "versionCode": ${VCODE},
  "versionName": "${BUILD_ISO}",
  "buildSha": "${USI_BUILD_SHA}",
  "sha256": "${SHA}",
  "apk": "${APK_NAME}",
  "url": "${BASE_URL}/${APK_NAME}",
  "latestUrl": "${BASE_URL}/latest.apk"
}
JSON

echo
echo "published: $SERVE_DIR/$APK_NAME  (+ latest.apk, latest.json)"
echo "  install on the phone: $BASE_URL/latest.apk"

# Keep at most 10 published APKs for this app (oldest deleted); see the shared script.
PRUNE="$HOME/code/empty-set-sysadmin/bin/prune-apks.sh"
[ -x "$PRUNE" ] && "$PRUNE" "$SERVE_DIR" | sed "s/^/  /" || true
