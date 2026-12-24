#!/usr/bin/env bash
# Everything checked before a release, in one run:
#   1. unit tests, lint and the release builds (APK, AAB and the watch's AAB);
#   2. if an emulator or phone is connected: install, open the main screens, screenshot them,
#      and a look at the crash log.
# Screenshots land in build/release-check/. Exits non-zero on the first failure.
set -u
cd "$(dirname "$0")/.."
OUT=build/release-check
mkdir -p "$OUT"
PKG=io.github.awwaobi.mithana
ADB="${ADB:-$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe}"
export MSYS_NO_PATHCONV=1

fail() { echo "FAILED: $*"; exit 1; }

echo "== build"
./gradlew :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease :app:bundleRelease :wear:bundleRelease > "$OUT/gradle.log" 2>&1
grep -q "BUILD SUCCESSFUL" "$OUT/gradle.log" || { grep -E "^e: |error:|What went wrong" -A3 "$OUT/gradle.log" | head -20; fail "build"; }
tests=$(cat app/build/test-results/testReleaseUnitTest/*.xml | grep -o 'tests="[0-9]*"' | grep -o '[0-9]*' | paste -sd+ | sed 's/+/ + /g')
echo "tests: $(( ${tests:-0} ))  lint: $(tail -1 app/build/reports/lint-results-release.txt)"
grep -qE "^(0 errors|No issues found)" app/build/reports/lint-results-release.txt || fail "lint errors"
grep -E "versionCode|versionName" app/build.gradle.kts | sed 's/^ */  /'

# The phone finds the watch by this name; the resource shrinker once dropped it without a word.
unzip -p wear/build/outputs/bundle/release/wear-release.aab base/resources.pb 2>/dev/null | grep -aq mithana_wear \
    || fail "the watch bundle has no mithana_wear capability: the phone would never find the watch"

devices=$("$ADB" devices 2>/dev/null | tr -d '\r' | grep -c "device$" || true)
if [ "$devices" = "0" ]; then
    echo "== no device connected: build checks only"
    exit 0
fi
[ "$devices" = "1" ] || [ -n "${ANDROID_SERIAL:-}" ] || fail "$devices devices connected: leave one, or set ANDROID_SERIAL"

echo "== install"
"$ADB" install -r app/build/outputs/apk/release/app-release.apk | tail -1 | grep -q Success || fail "install"
"$ADB" logcat -c
"$ADB" shell am force-stop $PKG
shot() { sleep "${2:-3}"; "$ADB" exec-out screencap -p > "$OUT/$1.png"; [ -s "$OUT/$1.png" ] || fail "screenshot $1"; }
start() { "$ADB" shell am start -n $PKG/com.adhan.widget.MainActivity "$@" 2>&1 | grep -q "Error" && fail "opening the app"; return 0; }

echo "== screens"
start; shot home 6
start --es tab quran; shot quran 5
"$ADB" shell am force-stop $PKG; start --es tab adhkar; shot adhkar 5
"$ADB" shell am force-stop $PKG; start --es tab sunan; shot sunan 4

crashes=$("$ADB" logcat -d -b crash | grep -c "$PKG" || true)
[ "$crashes" = "0" ] || { "$ADB" logcat -d -b crash | grep -A8 "$PKG" | head -30; fail "$crashes crash lines"; }

echo "== all good: screenshots in $OUT"
