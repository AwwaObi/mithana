---
name: mithana-release
description: Prepare a new Mithana (مِئذنة) release — bump the version, add the changelog entry in all 7 languages, build and test the AAB, copy it to play-store/. Use when the user asks for a new release/build for Google Play («إصدار جديد», «ابنِ الـAAB»).
---

# Mithana release

Only when the user asked for a release. The user uploads the AAB to Play themselves.
Never commit or push unless asked.

## 1. Version — `app/build.gradle.kts`
- `versionCode` +1, `versionName` as the user says (default: minor +0.1, e.g. 4.1 → 4.2).
- Check: `grep -nE "versionCode|versionName" app/build.gradle.kts`

## 2. Changelog — `app/src/main/assets/changelog.json`
- New entry at the **top** of `versions`, same shape as the existing ones:
  `version`, `items` (Arabic), `items_en`, `items_fr`, `items_in`, `items_ms`, `items_tr`, `items_ur`.
- Items = user-visible changes since the last release, short. Ask the user to confirm the Arabic wording.
- Never mention removed features. Nothing visible → «إصلاحات وتحسينات» / "Fixes and improvements"
  (copy the other languages from the 4.1 entry).
- The style's internal name never appears.
- Validate: `py -3 -c "import json;d=json.load(open('app/src/main/assets/changelog.json',encoding='utf-8'));v=d['versions'][0];print(v['version'],sorted(k for k in v))"`

## 3. Build + tests (background, filtered)
```bash
./gradlew :app:testReleaseUnitTest :app:bundleRelease > build/release.log 2>&1
```
Run it in the background, then read only the result:
```bash
grep -q "BUILD SUCCESSFUL" build/release.log && echo OK || grep -E "^e: |error:|FAILED|What went wrong" -A3 build/release.log | head -30
```
- No lint (15+ min) unless the user asks — then `bash scripts/release-check.sh` (full check).
- No monkey test.

## 4. Copy the AAB
```bash
cp app/build/outputs/bundle/release/app-release.aab ../play-store/mithana-X.Y.aab
```
Then remove older AABs (keeps the newest two of each group, the rest go to the Recycle Bin):
```bash
powershell -NoProfile -ExecutionPolicy Bypass -File "C:/Users/Awab/.claude/scripts/cleanup-old.ps1" -Mode Release
```

## 5. Report
Version / code, test result, AAB path, and the Play release notes (from the changelog items, per language).
