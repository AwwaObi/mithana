---
name: mithana-ux-review
description: How to discuss, sketch and review a UI/UX change in Mithana with the user before and after building it. Use when the user proposes a new screen, a layout change, a new interaction, or asks for a UX opinion.
---

# UI/UX review for Mithana

Discussion first (CLAUDE.md §2): understand → questions → 2–3 options → recommend → explicit «نفّذ».
Ask choices with clickable options (AskUserQuestion), in Arabic.

## 1. Before proposing
- Read the screen's fragment/layout (`app/src/main/java/com/adhan/widget/<Screen>Fragment.kt`,
  `res/layout/`, `res/layout-w600dp/`) — not the whole app.
- Check `../DEVELOPMENT_CONTEXT.md` for decisions on that screen; a conflict is discussed, never overridden.

## 2. Questions that change the answer
- What is the user doing on this screen, how often (daily vs rare)? What is the primary action?
- Arabic RTL first; the longest LTR language still fits? Urdu also RTL.
- Light/dark; large font sizes; TalkBack labels (`contentDescription`, via `t(...)`); touch ≥ 48dp.
- Phone vs wide screen (≥600dp two columns, rail) vs tabletop.
- Does it clash with an existing feature, setting or widget?

## 3. Show before building
- Sketch options as a small HTML/SVG mock (visualize widget or artifact) using the real palette
  and cut corners (`mithana-design-system`), side by side, labelled A/B/C.
- Avoid generic AI UI: repeated rounded cards, gradients, heavy shadows, decoration without purpose.

## 4. After building
- Screenshots on the S24 Ultra (`mithana-device-check`): Arabic light + dark, one LTR language.
- Interaction states: empty, loading, error, long text, first run.
- Report what was checked and what wasn't; the user approves from screenshots.
- Record the confirmed decision in `../DEVELOPMENT_CONTEXT.md` (short, dated).
