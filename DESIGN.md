# DESIGN.md — مِئذنة (Mithana)

How Mithana should look and feel. Read this before building or restyling any screen, widget or
watch surface. Confirmed decisions (with dates) live in `../DEVELOPMENT_CONTEXT.md`; if this file and
that one disagree, that one wins — fix this file.

Rules marked **[observed]** are what the code does today but were never decided in words. Follow
them by default; ask the user before treating one as fixed or changing it.

The system has no name in the app. Never write a style name in UI text, changelog, store text,
descriptions or code comments.

---

## 1. Visual theme & atmosphere

- Calm, simple, distinctive. A prayer app used several times a day: quiet by default, the next
  prayer always the clearest thing on screen.
- Identity comes from **geometry, not decoration**: one cut (chamfered) corner shape everywhere,
  the zellige eight-point star used sparingly, a barely visible zellige lattice behind screens.
- Arabic and RTL first. Every layout is designed in Arabic, then checked in en, ur, in, tr, fr, ms.
- **[observed]** Flat surfaces: depth comes from outlines and tone, not shadows (see §6).

## 2. Colour palette & roles

One job per colour. Values are the default palette, copied from `res/values/colors.xml` and
`res/values-night/colors.xml` — **those files are the source of truth**; if a value here differs,
the XML is right and this table is stale. The user can pick other light/dark palettes in «المظهر», so code
uses the theme attributes (`?attr/palBg`, `?attr/palSurface`, `?attr/colorPrimary` …), never the hex.

| Role | Light | Dark | Use for |
|---|---|---|---|
| Background (ivory) | `#F6F2EA` | `#101114` | Screen background |
| Card (warm white) | `#FFFFFF` | `#1B1C21` | Cards, sheets, dialogs |
| Surface variant | `#EFE9DE` | `#25262C` | Quiet fills, inactive tiles |
| Text | `#1C1B19` | `#ECE9E2` | Body and key text |
| Text, secondary | `#6B655A` | `#A9A49A` | Captions, hints, past prayers |
| Outline | `#DDD5C6` | `#33343B` | Card and field borders |
| Gold — action | `#83631F` | `#E0B84F` | Buttons and actions **only** |
| Gold container | `#F5E7C4` | `#3A321F` | Tonal buttons, selected chips |
| Navy | `#13284A` | — | Key text, the wide-screen rail, panels |
| Teal — "now" | `#2F7F78` | `#6FC2B8` | **Only** the current state: next prayer, open tab, ayah being recited |
| Teal container | `#D9EAE6` | `#1F3A37` | Wash behind the next prayer / open tab |

Rules:
- Gold never marks "now"; teal never marks an action. A teal button is wrong.
- Next prayer = a wash of the accent plus a line; earlier prayers fade (secondary text colour).
- Custom card colours (home «لون البطاقات») bring their own text and icon colours from the same hue:
  deeper on light cards, paler on dark. Icons on a coloured card take that colour's accent.
- Notifications keep the brand gold (`#C9A13F`) in both modes.
- The day card (sky artwork) and the Quran pages have their own colours — never repaint them.

## 3. Typography

- **Body/UI font:** IBM Plex Sans Arabic (`@font/plex_arabic`) through `?attr/appFont`. The user can
  change it in Settings; never hard-code a font family in a layout — use `?attr/appFont`.
- **Section and screen headings:** geometric Kufi (Reem Kufi, `?attr/headingFont`, style
  `Text.TitleLarge.Heading`) — default font in Arabic only. With another language or another chosen
  font, headings follow the app font.
- **Quran:** only the King Fahd Complex «خط حفص العثماني» 3.0, bundled unmodified. Never style,
  subset or replace it. Tajweed: a letter and its marks always take one colour.
- Weights: titles bold or 600, labels 600/500, body regular. No all-caps, no letter spacing.
- **[observed]** Sizes in use (sp): 11–12 captions, 14–15 body, 16 emphasis, 22–26 big numbers and
  titles. In the app's screens prefer the theme's `textAppearance*` styles over a raw `textSize`.
  Widgets are the exception: they are RemoteViews, can't read theme attributes, and set sizes and
  colours directly — that is expected there, not a fault to clean up.
- Arabic needs room: never clip ascenders/descenders (diacritics, ـكـ joins); let text wrap or
  move parts side by side rather than shrink below 11sp.

## 4. Component stylings

**Shape — the core rule.** Only the cut corner, in three sizes (`Shapes.SMALL / MEDIUM / LARGE`,
theme `adhanButtonCorner / adhanCardCorner / adhanPanelCorner`):

| Size | Depth | For |
|---|---|---|
| Small | 3dp | Icons containers, buttons, chips, small icon buttons |
| Medium | 5dp | Cards, dialogs, popup menus |
| Large | 8dp | Panels, the player, the rail |

All cuts pass through `CUT_SCALE` (0.5) in `Shapes.kt` — app, widgets and watch alike. Use
`cutShape()` / `Shapes.cut()` / `cutCorners()`, never a new `GradientDrawable` with radius.
**No circles, long pills, diamonds or rounded corners** (exception: a widget whose user chose
«مستديرة»). Horseshoe-arch containers were rejected.

- **Buttons:** `Widget.Adhan.Button` — gold fill, small cut, min height 48dp, no caps.
  Outlined variant for secondary actions.
- **Cards:** `Widget.Adhan.Card` — outlined, medium cut, **[observed]** a slight scale on press
  (`press_scale`), no elevation.
- **Dialogs, chips, bottom sheets, popup menus:** take the cut through the theme — don't override.
- **Icons:** custom line icons for the bottom nav and home shortcuts only; Material icons elsewhere.
  **[observed]** Custom icons: 24dp on a 24-unit grid, line weight about 1.6 units, drawn as
  outlines (filled paths that look like lines), one colour tinted by state — no fills, no
  two-tone. Match an existing `ic_nav_*` icon when adding one.
  Icon containers and the active nav indicator: the octagon (`@drawable/icon_octagon`) — a square
  with deep cut corners, so it belongs to the cut-only rule. It is the one deep cut, and only for
  icon containers (confirmed 2026-12-02).
- **Ornament:** eight-point zellige star only where cards meet / as a divider ornament; thin zellige
  strip only on inner-screen headers. Lattice behind every screen except the Quran screens, so faint
  it is barely visible, same perceived contrast in light and dark.
  **Ornaments are exempt from this file's shape rules, not its colours** (the user, 2026-12-02):
  inside an ornament, circles, diamonds and curves are allowed, but only the identity colours
  (ivory, navy, gold, teal and their shades). Draw each one as in `ornaments-preview.html` (the
  atlas of all eleven); the rules still apply to the cards, buttons and panels around it.
  **An ornament is never cut by an edge** (the user, 2026-12-02): strips and friezes end on a whole
  star or octagon, with whole repeats centred in the space; an image of one is never shown with
  `centerCrop`. Only the background lattice may run under the edges. An ornament never stands
  inside a card — the card is notched round it (`StarNotchEdge`). Where each one goes: `../DEVELOPMENT_CONTEXT.md`.
- **Floating panels:** resize grip, and «—» (tuck away, «إرجاع» brings it back) and «×» (close)
  side by side, Windows style.
- **Settings groups:** fold/unfold, one open per tab.

### Interaction states

| State | Rule |
|---|---|
| Pressed | **[observed]** Cards and buttons scale to 97% (100ms in, 150ms out, `press_scale`); rows show the theme highlight. Row highlights take the medium 5dp cut (`row_ripple.xml` → `CutRowMask`, 2026-12-02). |
| Disabled | **[observed]** The element at about 55% opacity, same shape and colour — never greyed into a different colour. Say why it is off nearby when it isn't obvious. |
| Selected / now | Teal container wash + teal line (see §2). Selected chip: gold container. |
| Keyboard focus | A 2dp teal ring following the element's own cut corners (confirmed 2026-12-02). Never remove focus feedback. |
| Loading | **[observed]** A thin `LinearProgressIndicator` (or small `ProgressBar`) in place of the content being loaded; no shimmer, no skeleton cards. Keep the screen's layout in place so nothing jumps. |
| Empty | (Confirmed 2026-12-02.) One short line in secondary text saying what will appear here and, if there is one, the action that fills it (a text button). No illustrations. |
| Error | (Confirmed 2026-12-02.) A thin error-colour line at the start side; say what happened and what the user can do, in one or two lines, with one action («أعد المحاولة» / open the setting). Use the error colour only for the icon or line, not a red card. Adhan problems go to «حتى تصل التنبيهات في وقتها». |

## 5. Layout principles

- 8dp unit · 24dp screen margins · 12dp gutters. Phone 4 columns; wide screens (≥600dp) 12.
- **Never rearrange a screen as part of a restyle.** A restyle changes shapes, corners, icons,
  fonts and colour accents only — the arrangement stays unless the user asks.
- Home: day card full width; the blocks under it follow the user's «ترتيب الصفحة الرئيسية». No
  Quran/Adhkar shortcut cards on home (they are in the bottom nav).
- Home prayer card: nothing inside it changes (sky, sun, moon, fonts, Kaaba icon, countdown); only
  its outer frame may.
- **[observed]** Inner padding: 14–16dp in cards, 6–10dp between small parts.
- RTL: use `start/end`, never `left/right`. Mirrored order Fajr→Isha runs right to left in Arabic.

### Numbers & time

Prayer times are the product's core content; how they read is part of the identity.
- Digits follow the user's choice (`L.digits`: Latin `0123` default, or Arabic-Indic `٠١٢٣`).
  Always format through the app's helpers — never `String.format("%d")` or a raw `toString()` in UI.
- 12/24-hour follows the app's setting (`h24`); in 12-hour, times carry ص/م (or the language's AM/PM)
  as the app's setting says.
- **[observed]** Times are the largest text in their row or tile; the prayer name is smaller and
  secondary to it.
- Live countdowns update in place without moving the layout (tabular width); they never carry the
  widget text outline.
- Hijri dates use the user's offset; the watch follows the phone's digits, 24h and language.

### Writing (voice & tone)

**[observed]** from the app's ~2800 Arabic strings:
- Modern Standard Arabic, plain and calm — not Gulf dialect, not formal-legal.
- Short. Buttons and actions are imperative verbs: «حدّث»، «أعد التشغيل»، «استماع»، «اختر».
- **No exclamation marks** (none in the app). Questions only when actually asking the user.
- UI names and modes in «guillemets»: «صمت تام»، «صلواتي».
- Explain the consequence, not the mechanism: «موقوفة للتطبيق، فلن يصلك أذان ولا تذكير».
- Separators: `·` between short facts, `—` before an explanation.
- **Values, not explanations, under titles** (user, 2026-12-02): a settings row shows its current
  value as a small line under the title. A (!) after the title is only for text that warns of a
  consequence (`infoTitles`); a summary that restates the title is hidden (`quietSummaries`).
- **No description by default** (user, 2026-12-02): a new option or feature gets a clear name, not
  a line of explanation under it. Add a short line only when the user would otherwise go wrong or
  miss a consequence (e.g. «فلن يصلك أذان»).
- Hadith text stays Arabic in every language; other languages translate meaning, not word for word.

### Widgets

- Colours: the identity's cream / navy, gold numbers, teal for the next prayer — set directly
  (RemoteViews have no theme attributes, see §3).
- Corners: each widget offers cut (default) or rounded; cut depth = half the chosen radius.
  Keep a small clear margin so the drawn border and cuts survive One UI's own rounding.
- Ornament «الزخرفة»: faint zellige lattice over the background, wiped out about 6dp around every
  letter and digit (live clocks and Naqsh's drawn letters too) — never ornament behind a word.
  Zellige strip with a middle star under the title where there is room. Not on the Khatma widget.
- «حدّ النص»: optional outline round letters, width 0–5, one general colour or per part.
- Wide widgets lay parts side by side (columns/rows); text is never cut or dropped.
- Tap: the widget follows «الصفحة الرئيسية / تخصيص الويدجت / لا شيء»; tapping a widget's own text
  shows the next text where the widget has a series (ayah, sunnah, season, parents' duas, adhkar).

## 6. Depth & elevation

- **[observed]** Flat: elevation 0 for cards; separation by outline, tone (surface vs background) and
  spacing. Shadows only on things that genuinely float above content (floating panels, sheets).
- No gradients for decoration. The only gradients are the sky artwork and the prayer card's very
  slight fade at its top and bottom edges.

## 6b. Accessibility

- Touch targets at least **48×48dp** (buttons already have min height 48dp). A small icon keeps a
  48dp touch area even when drawn smaller.
- Contrast: body text at least 4.5:1 on its background, large text and icons 3:1 — check custom
  card colours and widgets over photos too. Teal and gold are never the only sign of a state:
  "now" also has its line, selection also has its shape.
  Measured on the default palette (2026-12-02): white on gold button 5.6 · secondary text 5.2 ·
  navy panel 14.7 · dark mode all above 7 — pass. **Light teal `#2F7F78` as text: 4.3 on the
  background, 3.8 on its own container — below 4.5**, so in light mode use teal for lines, icons
  and large/bold text only; small text on the teal wash uses `on_zellige_container`. Outlines
  (1.4–1.5) are decorative — a field or toggle must not rely on its outline alone to be seen.
- Text in `sp`, never `dp`; layouts must survive the phone's largest font size without clipping
  Arabic (wrap or go to two lines rather than cut).
- TalkBack: every icon-only button has a translated `contentDescription`; decorative ornament
  (lattice, stars, strips) is `importantForAccessibility="no"`. A prayer row reads as one item:
  name, time, and «القادمة» when it is next.
- Don't rely on motion; nothing important happens only through animation.

## 7. Do's and don'ts

Do:
- Translate every new phrase into all seven languages (`TranslationsTest`).
- Check RTL Arabic first, then a long language (fr/tr) for overflow.
- Show the user screenshots before a visual change is final.
- Reuse existing helpers (`Shapes`, theme styles, `AppFonts`) before adding drawables.

Don't:
- Generic AI UI: stacks of rounded cards, needless gradients, heavy shadows, decoration with no job.
- Circles, pills, diamonds, rounded corners in UI shapes (outside the user's widget choice; ornament drawings are exempt, their colours are not).
- Teal for actions, gold for "now", a third accent colour.
- Touch the ayah text, surah frames or the Quran font; no lattice or Kufi on the Quran screens.
- Write hadith from memory or translate it (hadith stays in Arabic, Bukhari/Muslim only).
- Put any ornament behind a word in widgets (the lattice is wiped out under the letters' shape).

## 8. Responsive behaviour

- **Phone:** one column, arrangement as designed.
- **Wide (≥600dp):** two columns (home: day card 5 columns, content 7); bottom nav becomes a navy
  rail with cut corners, a gold double line on the content side, the open tab on a teal tile edged
  in gold; a button at its foot switches to a 44dp bottom bar and back.
- **Mushaf wide:** two pages side by side like a printed mushaf (odd page right), only the spine
  line between; one thin top strip; extra tools go into «⋯» when space is short — tools never shrink.
- **Tabletop:** the half below the hinge is a full control surface.
- **Widgets:** wide widgets use their width — parts side by side in columns/rows, not one long
  stack; text never cut or dropped. Keep a small clear margin so cut corners show on One UI.
- **Watch (Wear OS):** same cut shapes and colour roles, redrawn for round screens; six equal
  cut-corner tiles, no gold frame or stars.
- **[observed]** Motion is short: 140–240ms for most transitions; page curl about ¼ s.
- Never test fold/large-screen behaviour on the user's phone — emulator only.

## 9. Agent prompt guide

Before building UI here:
1. Read this file and the relevant part of `../DEVELOPMENT_CONTEXT.md`. `design-preview.html`
   (next to this file) shows the tokens and components in light and dark — keep it in step when
   a colour, cut or component rule changes.
2. Look at one existing screen of the same kind and copy its structure and styles.
3. Discuss and get the user's approval before changing code (see `../CLAUDE.md`).

Checklist before showing the result:
- Only cut corners, at 3 / 5 / 8dp through `CUT_SCALE`?
- Gold only on actions, teal only on "now"?
- Colours from theme attributes, works in light and dark and in a custom palette?
- `?attr/appFont` / heading style, no hard-coded font?
- RTL correct; all seven languages present and not overflowing?
- Arrangement unchanged unless the user asked?
- Pressed / disabled / loading / empty / error states covered; 48dp targets; TalkBack labels?
- Digits and 12/24h through the app's helpers; text in the app's voice (no «!»)?
- Screenshots ready for the user's approval?
