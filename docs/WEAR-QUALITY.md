# Wear OS app quality — to fix later

Google Play rejected the watch app for not meeting the Wear OS quality requirements (user, 2026-12-03).
Source: https://developer.android.com/docs/quality-guidelines/wear-app-quality (read 2026-12-03).
Fixing is postponed — nothing below is built or approved yet.

## Likely gaps in `:wear` (from a quick code read 2026-12-03, not tested)
| ID | Requirement | What the code does now |
|---|---|---|
| WO-V13 | Black background for apps **and tiles** | `WearColors.bg = 0xFF0E1E3A` (navy) — **confirmed mismatch**. Tile background to check. |
| WO-V10 | Tile preview for the tile manager | `androidx.wear.tiles.PREVIEW` points to `@mipmap/ic_launcher`, not a picture of the tile — **confirmed mismatch**. |
| WO-V14 | Text ≥ 12sp essential, ≥ 10sp other | Sizes are a share of the screen (`s * 0.045f` …). On a 192dp screen the note line is ~8.6sp, list names ~12sp — **likely fails** on small watches. |
| WO-V1 | Follow the user's font size, no overlap/cut | `Dp.sp()` converts dp→sp so text ignores the font-size setting — **likely fails**. |
| WO-V8 | Scroll bar while scrolling | No `ScrollIndicator` / `PositionIndicator` found — to check on the list screen. |
| WO-V15 | Splash: 48dp launcher icon on black | Theme `Theme.DeviceDefault`, no SplashScreen API — to check. |
| WO-V3 | Swipe-to-close from almost every screen | `AppScaffold` + `HorizontalPager`; the pager may swallow the swipe — to check. |
| WO-V16 | Fits a 192dp circle, nothing cut by the edge | To check on the small round emulator (192dp) and large (227dp). |
| WO-G5 | ≥1 watch screenshot, 1:1, app UI only, no frame/text; Tile screenshot recommended | To prepare. |
| WO-G2 | Listing names the Tile and complication; localized | To check the listing. |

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
