---
name: mithana-widgets
description: Add or change a Mithana home-screen widget design, size or customisation option. Use for anything in the widget gallery, widget editor, «تصاميم مِئذنة», Naqsh, or widget rendering.
---

# Home-screen widgets

Decisions: `../DEVELOPMENT_CONTEXT.md` (Widget gallery, sizes, corners, «حدّ النص», settings groups,
«تصاميم مِئذنة», Naqsh). Read them first.

## Map
| What | Where |
|---|---|
| Per-widget look (colours, corners `cut`, outline, fonts…) | `WidgetStyle.kt` (`data class WidgetStyle`, `LAYOUT_*` ids, `MITHANA` set, `Presets`) |
| Drawing RemoteViews | `WidgetRenderer.kt` |
| Size classes (one receiver per size) | `WidgetSizes.kt` + `<receiver>` in `AndroidManifest.xml` + `res/xml/prayer_widget_*_info.xml` |
| Gallery (by size / by design) | `WidgetShowcaseFragment.kt` (`Design(...)` list) |
| Editor | `WidgetConfigActivity.kt`, `PreviewTapLayer.kt`, `DayWidthHandles.kt` |
| Naqsh (code name `naqsh`, prefs keep `roofa…`) | `NaqshRenderer.kt`, `NaqshFonts.kt`, `HandKashida.kt`, `Midhana2.kt` |
| Outline, text, dhikr, pin, hidden | `WidgetOutline.kt`, `WidgetText.kt`, `WidgetDhikr.kt`, `WidgetPin.kt`, `HiddenWidgets.kt` |
| Refresh timing | `UpdateScheduler.kt`, `PrayerWidgetProvider.kt` |
| Layouts | `res/layout/widget_*.xml` (e.g. `widget_m_seal.xml`) |

## Add a new design (pattern of `LAYOUT_M_SEAL`)
1. `WidgetStyle.kt`: new `const val LAYOUT_…` (next free number — never reuse/renumber, ids are saved);
   add to `MITHANA` if it's one of the app's own designs.
2. `WidgetRenderer.kt` — grep an existing id (`grep -n LAYOUT_M_SEAL WidgetRenderer.kt`) and add yours
   at each spot: display name, one-line description, minimum size (`wDp >= … && hDp >= …`),
   layout resource, and its drawing branch.
3. `res/layout/widget_<name>.xml` — RemoteViews-safe views only (FrameLayout, LinearLayout,
   RelativeLayout, TextView, ImageView…; no custom views, no ConstraintLayout).
4. `WidgetShowcaseFragment.kt`: `add(Design(t("…"), t("…"), WidgetStyle.LAYOUT_…, w, h, mithana = …))`.
5. Settings groups for its parts (tabs: الخلفية / النص / التخطيط, one group open at a time);
   tapping a part of the preview opens its group; per-part outline colour key if it has text.
6. All new text through `t(...)` in 7 languages (`mithana-translations`).

## Rules
- Identity colours: cream / navy, gold numbers, teal next prayer. Corner choice: cut (default) or rounded.
- Keep a small clear margin on the home screen (One UI rounds widget corners) — not in in-app previews.
- Live countdowns (Chronometer) take no text outline.
- Every size the design fits must look right: 2×2 … 5×5 incl. «بعرض الشاشة».
- Battery: no extra alarms; reuse `UpdateScheduler` refresh points.

## Check
`WidgetRefreshTest`, `WidgetTimingTest` + `mithana-test-changed`. Then on the phone: add the widget
from the gallery, each size it fits, light/dark, Arabic + LTR, cut and rounded → screenshots to the user.
