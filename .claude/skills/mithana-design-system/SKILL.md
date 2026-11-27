---
name: mithana-design-system
description: Mithana's visual system — cut corners, colours, grid, fonts, ornaments — and where each lives in code. Use before styling or restyling any screen, card, button, dialog or widget in mithana-android.
---

# Mithana design system (approved 2026-11-25)

The full decisions are in `../DEVELOPMENT_CONTEXT.md` (Visual system, Unified design system).
The style's internal name never appears in the app, changelog or descriptions.

## Shape — only the cut (chamfered) corner
| Size | dp | For | Code |
|---|---|---|---|
| small | 6 | icons, buttons, chips, small icon buttons | `Shapes.SMALL` |
| medium | 10 | cards | `Shapes.MEDIUM` |
| large | 16 | panels, the player | `Shapes.LARGE` |

- `Shapes.cut(ctx, Shapes.MEDIUM, color, stroke)` / `cutShape(...)` / `MaterialCardView.cutCorners(px)`
  (`Shapes.kt`). Dialogs, chips and outlined icon buttons get it through the theme (`res/values/themes.xml`).
- **No** circles, long pills, diamonds, horseshoe arches. The eight-point star only as ornament between cards.

## Colour — one job each (`res/values/colors.xml`, `app_palette.xml`, night in `values-night/`)
- ivory background `bg`, warm-white cards `surface`, navy `rail_navy` for key text / rail / panels,
  gold `primary` **only for actions** (buttons), teal `zellige` **only for «now»** (next prayer,
  open tab, ayah being recited; tint `zellige_container`, text `on_zellige_container`).
- Use theme attributes (`?attr/colorPrimary`, `?attr/colorSurface`…) or these resources — never a new hex in code.
- Home cards may take a user card colour (Settings › المظهر); text and icons follow that hue.

## Grid & type
- 8dp unit, 24dp margins, 12dp gutters. Phone 4 columns; wide screens (≥600dp) 12 columns, two columns of content.
- Section headings: the geometric Kufi (default only — the user's font choice still applies via `?attr/appFont`).
  Text styles: `Text.*` in `themes.xml`. Fonts in `res/font/`, catalog `FontCatalog.kt`.

## Ornament
- Faint zellige lattice behind screens (`ZelligeLatticeDrawable`) — **not** on the Quran screens.
- Thin zellige strip only on inner-screen headers (`ZelligeStripView`).
- Custom line icons only for bottom nav and home shortcuts; the rest Material.

## Never touch
- Home prayer card inside (sky, sun/moon, fonts, Kaaba icon, countdown) — only its outer frame.
- Quran ayah text and surah frame. Screen arrangement during a restyle (look only).

## Done check
Light **and** dark, Arabic **and** one LTR language, phone (and wide if it applies) → screenshots to
the user for approval (`mithana-device-check`). Visual changes are final only after the user approves.
