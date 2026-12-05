# Wear OS app quality

Google Play rejected the watch app for not meeting the Wear OS quality requirements (user, 2026-12-03).
Source: https://developer.android.com/docs/quality-guidelines/wear-app-quality (read 2026-12-03).

## Fixed 2026-12-05 (checked on the 192dp and 227dp round emulators, ar/en/fr, font size 1.0 and 1.24)
| ID | Fix |
|---|---|
| WO-V13 | App and tile background black (`WearColors.bg`, tile `BLACK`). |
| WO-V10 | Tile preview = a picture of the tile: `drawable-nodpi/tile_preview.png` (en), `drawable-ar-nodpi/` (ar). |
| WO-V14 / V1 | Text in real sp (follows the watch's font size), at least 12sp (10sp for «ص/م»); long titles and names wrap. |
| WO-V8 | List and grid scroll when the text is too big, with a `ScrollIndicator` only then. |
| WO-V15 | `core-splashscreen`: the round launcher icon on black (also on Wear OS 3). |
| WO-V3 | Window swipe off; list/grid close through `BasicSwipeToDismissBox` (swipe right anywhere). Star screen closes itself on a swipe right (≥30% of the width, or a flick ≥900dp/s over ≥15%): from anywhere on the page with nothing to show that way (first page LTR, last page RTL), and from the left edge on any page — within 15% (left-to-right) or 6.5% (right-to-left) of the round rim along the radius, left side only (±50° of 9 o'clock). Only a real lift closes (not a cancel). Crown: scrolls a long list/grid, then turns the page. |
| WO-V16 | Nothing cut by the round edge; the pre-sync note fits inside the star. |
| WO-G5 | Store screenshots (454×454, app only): `play-store/wear-screenshots/{ar,en}/`. |

Left for the user in Play Console: WO-G2 (listing names the Tile and complication, localized) and
uploading the screenshots. Not testable on the emulator: the complication (needs a real watch).

## Notes from the first read (2026-12-03)
Already fine (from code): same package + key as phone (WO-G7), targetSdk 36 ≥ 34 (WO-P1),
no login on the watch (WO-P6), pure Kotlin so 64-bit is fine.

## Full checklist (apps; watch-face-only items left out)
- **V1** user font size respected · **V2** touch targets ≥ 48×48dp · **V3** swipe-to-close (except
  ongoing workouts / maps, which need a clear close) · **V4** long operations use OngoingActivity /
  Live Update · **V5** keep state on leaving / back · **V6** launcher icon and name correct ·
  **V8** scroll bar shows while scrolling · **V9** tile prompts sign-in when signed out ·
  **V10** tile preview · **V13** black background (apps + tiles) · **V14** 12sp / 10sp minimum ·
  **V15** splash = 48dp launcher icon on black · **V16** fits the display, ≥ 192dp circle, no overlap or cut-off.
- **P1** target API ≥ 34 · **P2** no crashes · **P5** non-standalone: phone app must connect and work ·
  **P6** no username/password on the watch.
- **G1** Play policy · **G2** listing: main features, mention Tile/complication, localized, no «Android Wear» ·
  **G3** Play icon specs · **G5** screenshots (above) · **G7** same package + signing key ·
  **G8** test credentials if paid features.
- Test on Wear OS 3+; emulators: small round 1.2" (192dp) and large round 1.39" (227dp).
