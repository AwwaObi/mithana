---
name: mithana-device-check
description: Install a Mithana build on the user's connected phone (Galaxy S24 Ultra), open a screen, take screenshots for approval, and check the crash log — with filtered output. Use after a visual or behaviour change that the user must see.
---

# Check on the phone

Never change the phone's size/density or simulate a fold (`mithana-foldables` uses an emulator).

```bash
ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"; export MSYS_NO_PATHCONV=1
PKG=io.github.awwaobi.mithana; OUT=build/device-check; mkdir -p $OUT
"$ADB" get-state || echo "no device — ask the user to connect the phone"
./gradlew :app:assembleDebug > $OUT/gradle.log 2>&1 && echo built || grep -E "^e: |What went wrong" -A3 $OUT/gradle.log | head -20
```
- Install the debug APK from `app/build/outputs/apk/debug/` with `"$ADB" install -r`. Debug is
  `$PKG.test` — a test copy beside the Play version, its data untouched. Ask before uninstalling anything.
- Open: `"$ADB" shell am start -n $PKG.test/com.adhan.widget.MainActivity --es tab <TAB_…>`
  (values: the `TAB_*` constants used by `openFrom` in `MainActivity.kt` — adhkar, kahf, wird,
  sunan, qibla, tasbih …; anything else opens the Quran; no extra = home).
- Screenshot: `"$ADB" exec-out screencap -p > $OUT/<name>.png`, then Read the PNG and send it to the user.
- Dark/light and language: change them in the app's Settings (or ask the user) — not system-wide.
- Crashes, filtered: `"$ADB" logcat -d -b crash | grep -A8 $PKG | head -30`
- `scripts/release-check.sh` does build + install + 4 screens + crash check in one go (includes lint, slow).
