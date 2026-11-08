#!/usr/bin/env bash
# Everything checked before a release, in one run:
#   1. unit tests, lint and the release builds (APK and AAB);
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
./gradlew :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease :app:bundleRelease > "$OUT/gradle.log" 2>&1
grep -q "BUILD SUCCESSFUL" "$OUT/gradle.log" || { grep -E "^e: |error:|What went wrong" -A3 "$OUT/gradle.log" | head -20; fail "build"; }
tests=$(cat app/build/test-results/testReleaseUnitTest/*.xml | grep -o 'tests="[0-9]*"' | grep -o '[0-9]*' | paste -sd+ | sed 's/+/ + /g')
echo "tests: $(( ${tests:-0} ))  lint: $(tail -1 app/build/reports/lint-results-release.txt)"
grep -q "^0 errors" app/build/reports/lint-results-release.txt || fail "lint errors"
grep -E "versionCode|versionName" app/build.gradle.kts | sed 's/^ */  /'

if ! "$ADB" get-state > /dev/null 2>&1; then
    echo "== no device connected: build checks only"
    exit 0
fi

echo "== install"
"$ADB" install -r app/build/outputs/apk/release/app-release.apk | tail -1 | grep -q Success || fail "install"
"$ADB" logcat -c
"$ADB" shell am force-stop $PKG
shot() { sleep "${2:-3}"; "$ADB" exec-out screencap -p > "$OUT/$1.png"; }
start() { "$ADB" shell am start -n $PKG/com.adhan.widget.MainActivity "$@" > /dev/null; }

echo "== screens"
start; shot home 6
start --es tab quran; shot quran 5
"$ADB" shell am force-stop $PKG; start --es tab adhkar; shot adhkar 5
"$ADB" shell am force-stop $PKG; start --es tab sunan; shot sunan 4

crashes=$("$ADB" logcat -d -b crash | grep -c "$PKG" || true)
[ "$crashes" = "0" ] || { "$ADB" logcat -d -b crash | grep -A8 "$PKG" | head -30; fail "$crashes crash lines"; }

echo "== all good: screenshots in $OUT"
