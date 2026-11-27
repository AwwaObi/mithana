---
name: mithana-navigation
description: Navigation and motion in Mithana — tabs, sub-screens, back, deep links, keyboard shortcuts, screen transitions, the Mushaf page turn. Use when adding a screen, changing how screens open/close, or touching any animation.
---

# Navigation & motion

## Structure (`MainActivity.kt`)
- One activity, fragments in `R.id.content`. Five main tabs in `res/menu/bottom_nav.xml`
  (bottom bar on phone; navy rail on wide screens, `layout-w600dp/activity_main.xml`, `RailBackground.kt`).
- **Switch tab**: `openTab(R.id.nav_…)` → `show(fragment)`: drops the old tab's sub-screens, fade.
- **Open a sub-screen inside a tab**: `push(SomeFragment())` — sets `ARG_SUB`, adds to back stack,
  slide-in animation. Back returns. Use this for any new inner screen.
- Helpers already exist: `goHome()`, `openQuran()`, `openKahf()`, `openAdhkar()`, `openSettings()`,
  `openHadith()`, `openQibla()`, `openGallery()` — reuse before adding.
- Deep links / widget / shortcut taps: `EXTRA_TAB` ("tab") read in `openFrom(intent)`; app
  shortcuts in `res/xml/shortcuts.xml`.
- Back: `onBackPressedDispatcher` callback in `MainActivity` (handles open panels first).

## Keyboard (wide screens, decided 2026-11-24/25)
Ctrl+1…5 tabs, Ctrl+, settings, Esc back, Ctrl+/ the list. Mushaf: arrows / Page Up-Down pages,
Space play/pause, Ctrl+F search. Adhkar & tasbih: Space/Enter count. A new shortcut goes in the
Ctrl+/ list too (with `t(...)` text in 7 languages).

## Motion (`res/anim/`, `res/animator/`)
| File | Use | Rule |
|---|---|---|
| `tab_enter/exit` | tab switch | 150 ms fade only — happens many times a day, nothing moves |
| `sub_enter/exit`, `sub_pop_*` | inner screen | 220 ms, comes in from the reading side, −6 % + fade |
| `animator/press_scale.xml` | press feedback | small scale |
| `PageCurl.kt` | Mushaf page turn | light paper curl RTL, ~¼ s, one soft shade; written in-app, no library; LTR keeps the spine turn |

- Direction follows reading direction (RTL in ar/ur): use percent/`start`, check both directions.
- Keep motion short and calm; no bouncy/overshoot, no new animation library.
- Respect the system "remove animations" setting (durations scale to 0) — don't rely on an
  animation finishing for logic; use end callbacks or none.

## Check
Open/close/back in Arabic and an LTR language; from a widget tap and a shortcut; on a wide
screen in the emulator (`mithana-foldables`) if the rail is involved.
