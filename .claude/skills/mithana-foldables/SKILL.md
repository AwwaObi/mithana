---
name: mithana-foldables
description: Wide screens, foldables and tabletop posture in Mithana — the rail, two columns, Mushaf spreads, tabletop panel — and how to test them safely. Use for any change that behaves differently at ≥600dp or on a fold.
---

# Wide screens & foldables

## ⚠️ Testing rule (user, 2026-11-24)
**Never** test fold/large-screen behaviour on the user's phone: no `adb shell wm size`,
`wm density`, or any fold simulation on it — and never suggest it. Use an **emulator**
(Android Studio AVD: a foldable such as "7.6\" Fold-in with outer display", or "Pixel Fold"/tablet).
If no such AVD exists, ask the user before creating one.

## Decisions (see `../DEVELOPMENT_CONTEXT.md`)
- ≥600dp: navy rail on the side (or bar at the bottom by the user's choice, kept); content in two
  columns (home: day card 5 cols, content 7); phone keeps its arrangement.
- Mushaf: page mode by default, two pages filling the screen with only the spine line, odd page
  right, turn together; one thin top strip; bottom bar half height.
- Tabletop: the half below the hinge is a full control surface — the ayah/recitation panel fixed
  there with the first ayah on screen chosen (no «— ×», no drag).

## Code
- `WideScreen.kt`: `isWide(ctx)` (≥600dp), `twoColumns(ctx)`, `navAtBottom/setNavAtBottom`,
  `sidePadding`, `center(v)`, `RAIL_DP`, `RAIL_MIN_HEIGHT_DP` (short wide screens keep the bottom bar).
- Resources: `layout-w600dp/`, `values-w600dp/` (incl. 44dp bottom bar).
- Tabletop: `QuranFragment.kt` uses `androidx.window` (`WindowInfoTrackerCallbackAdapter`,
  `FoldingFeature.State.HALF_OPENED` + `Orientation.HORIZONTAL`) → `tabletop`, `tabletopHinge`.
  Reuse it; don't add a second tracker.
- Decide by available width (`screenWidthDp`), never by device model.

## Check (in the emulator)
Folded ↔ unfolded while on the screen (state kept, no crash), portrait/landscape, tabletop for the
Mushaf, rail ↔ bottom-bar switch, Arabic + LTR, keyboard shortcuts if touched. Screenshots to the user.
