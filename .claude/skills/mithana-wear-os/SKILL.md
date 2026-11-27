---
name: mithana-wear-os
description: Plan and build a Wear OS (smartwatch) version of Mithana — prayer times, next-prayer tile and complication, adhan alert on the wrist. Use when the user wants to work on the watch app. Phase 1 exists: `:core` (shared calculator) and `:wear` (times screens).
---

# Wear OS for Mithana

Phase 1 is built (`:core`, `:wear`; build: `./gradlew :wear:assembleDebug`). For new parts **start with discussion** (CLAUDE.md §2) — the scope below is a starting
point, not decided. Record each confirmed choice in `../DEVELOPMENT_CONTEXT.md`.

## 1. Questions to settle first (ask in stages, clickable options)
- What on the watch? (a) next prayer + countdown tile, (b) complication on watch faces, (c) today's
  times screen, (d) adhan/iqama alert as vibration, (e) tasbih counter, (f) adhkar.
- Standalone (works with no phone: own location + calculation) or companion (settings synced from the phone)?
  Recommendation: compute on the watch with the same calculator, sync only settings → works offline, no lag.
- Languages: same 7, Arabic RTL first; round screens.
- Target watches the user owns (Galaxy Watch? model / Wear OS version) — for testing.

## Google references (in this folder)
- `wear-compose-m3` — Wear Compose Material 3 components and samples (screens).
- `wear-widgets` — Wear widgets with Glance Wear / Remote Compose (the next-prayer widget/tile).
Read only the part needed; Mithana's own rules here win where they differ.

## 2. Structure (when approved)
- New Gradle module `wear/` in this project, **same applicationId** `io.github.awwaobi.mithana`
  (Play pairs phone and watch by package), its own `versionCode` range (e.g. phone N, watch 1_000_000+N)
  so codes never clash.
- `minSdk` 30 (Wear OS 3+). Compose for Wear OS (`androidx.wear.compose`), Horologist only if needed.
- Shared logic: move pure calculation (`PrayerCalculator.kt`, and what it needs) into a plain
  Kotlin module `core/` used by `app` and `wear`. Check its `android.*` uses first; keep `app`
  behaviour identical and its tests passing (`:app:testReleaseUnitTest`).
- Tile: `androidx.wear.tiles` + ProtoLayout (next prayer, time, countdown via timeline entries).
- Complication: `androidx.wear.watchface.complications.datasource` (SHORT_TEXT / RANGED_VALUE).
- Settings sync (if companion): Data Layer API (`play-services-wearable`, DataClient) — method,
  madhab, offsets, language, location.
- Alerts: exact alarms are limited on watches — prefer a notification with vibration, scheduled
  like the phone's `AlertPlan`; test battery impact.

## 3. Look
Same system as the phone (`mithana-design-system`) adapted to round dark screens: navy/black
background, gold numbers, teal for «now», cut corners on buttons/chips. User approves from screenshots.

## 4. Testing & release
- Wear OS emulator (round, large/small) in Android Studio, then the user's watch.
- Play: add the Wear OS form factor in Play Console (the user does it), upload the wear AAB
  (`:wear:bundleRelease`, same keystore) to the same app; Wear needs its own screenshots.
- Same release rules: changelog in 7 languages, no removed features mentioned.

## 5. Emulator testing (set up 2026-11-27)
- AVD `Wear_Round` (Wear OS 6, `system-images;android-36;android-wear-signed;x86_64`); start:
  `"$LOCALAPPDATA/Android/Sdk/emulator/emulator.exe" -avd Wear_Round -no-snapshot-save` (background).
  sdkmanager/avdmanager live in `Sdk/cmdline-tools/latest/bin` (need `JAVA_HOME` = Android Studio `jbr`).
- In Git Bash set `MSYS_NO_PATHCONV=1` before `adb push … /data/local/tmp/…`.
- Fake a sync without a paired phone: write `shared_prefs/wear.xml` (keys in `WearSettings`/`Sync.save`)
  via `run-as io.github.awwaobi.mithana.test`; grant `POST_NOTIFICATIONS` and
  `appops set … SCHEDULE_EXACT_ALARM allow`; check `dumpsys alarm` (window=0 = exact).
- Tile: `am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE --es operation add-tile --ecn component <pkg>/com.adhan.widget.wear.NextPrayerTile`,
  then `-a com.google.android.wearable.app.DEBUG_SYSUI --es operation show-tile --ei index 0`.
- The emulator's default face (Orbita) has no enabled complication slots — test the complication on a real watch.
