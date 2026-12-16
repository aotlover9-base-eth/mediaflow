# MediaFlow UI Map

Maps every Stitch HTML export in `design/stitch/` (exported from Stitch project `14934689855278206310`) to screens `S01`–`S28`, target Compose packages, current implementation status, and any adaptations.

## Design System & Tokens

- Stitch Design System: `design/tokens/design-system.md`
- Extracted Token Manifest: `design/tokens/tokens.json`
- Theme & Token Code:
  - `app/src/main/kotlin/com/mediaflow/app/core/design/tokens/DesignTokens.kt`
  - `app/src/main/kotlin/com/mediaflow/app/core/design/theme/Palettes.kt`
  - `app/src/main/kotlin/com/mediaflow/app/core/design/theme/Typography.kt`
  - `app/src/main/kotlin/com/mediaflow/app/core/design/theme/Shapes.kt`
  - `app/src/main/kotlin/com/mediaflow/app/core/design/theme/Motion.kt`
  - `app/src/main/kotlin/com/mediaflow/app/core/design/theme/MediaFlowTheme.kt`

## Screen Mapping (All 36 Stitch Exports)

| Screen | Stitch Export File(s) | Target Compose Package | Status | Notes / Deviations |
|---|---|---|---|---|
| S01 Lock screen | `design/stitch/01-lock-screen.html` | `feature/lock` | Planned (M7) | — |
| S02 Onboarding | `design/stitch/02-onboarding.html` | `feature/onboarding` | Planned (M1/M8) | — |
| S03 Permission states | `design/stitch/03-permission-states.html` | `feature/permissions` | Implemented (M1) | `MediaPermissionBanner` renders Limited (`Select more`), Denied (`Try again`), and Permanently Denied (`Open settings`) states from live Android permission checks; Granted renders no banner. |
| S04 Home | `design/stitch/04-home-light-sunrise.html`, `04-home-dark-amoled.html`, `04-home-lagoon.html`, `04-home-berry.html` | `feature/home` | Implemented (M1) | Displays Continue watching, Recently added, S03 banner, loading skeletons, real empty state, and `MiniPlayerBar` above the 5-tab bar. Favorites/Playlists rows arrive in M4. |
| S05 Videos | `design/stitch/05-videos-light.html`, `05-videos-dark.html` | `feature/videos` | Implemented (M1) | Live MediaStore videos with 512px cached thumbnails, Grid/List toggle, sort menu, search, filter chips, duplicate-name folder subtitle, and S03 banner. Multi-select bar & item menu arrive in M4. |
| S06 Folders | `design/stitch/06-folders.html` | `feature/folders` | M0 Shell Implemented | M0 shows header, `Add folder` button, and real empty state. Review-only `State` button omitted; SAF picker & breadcrumbs wired in M4. |
| S07 Images | `design/stitch/07-images.html` | `feature/images` | M0 Shell Implemented | M0 shows header (`Slideshow`, `Sort`), search bar, and real empty state. MediaStore image grid wired in M5. |
| S08 Image viewer | `design/stitch/08-image-viewer.html` | `feature/imageviewer` | Planned (M5) | — |
| S09 Network | `design/stitch/09-network.html` | `feature/network` | M0 Shell Implemented | M0 shows header (`Add share`, `Add link`) and real empty state. Add Share/Link modal sheets & SMB/NFS/HTTP backend wired in M6. |
| S10 Player | `design/stitch/10-player-portrait-light-sunrise.html`, `10-player-dark-landscape.html`, `10-player-lagoon.html`, `10-player-berry.html` | `feature/player` | M1 Implemented | Full-screen `SurfaceView` stage with libVLC playback, portrait/landscape controls, glowing seek bar, Speed sheet (0.25x–4.0x), Previous/Next/Skip, all touch gestures, buffering/error/ended states. Picture/Aspect/Subtitles/Audio/Lock/PiP pills show M2–M3 notices until implemented. |
| S11 Player settings sheet | `design/stitch/11-player-settings-sheet.html` | `feature/playersheet` | Planned (M2–M3) | — |
| S12 Queue sheet | `design/stitch/12-queue-sheet.html` | `feature/queue` | Planned (M3) | — |
| S13 Chapters sheet | `design/stitch/13-chapters-sheet.html` | `feature/chapters` | Planned (M3) | — |
| S14 Bookmarks sheet | `design/stitch/14-bookmarks-sheet.html` | `feature/bookmarks` | Planned (M4) | — |
| S15 Video info sheet | `design/stitch/15-video-info-sheet.html` | `feature/fileinfo` | Planned (M2/M4) | — |
| S16 Favorites and playlists | `design/stitch/16-favorites-and-playlists.html` | `feature/playlists` | Planned (M4) | — |
| S17 History | `design/stitch/17-history.html` | `feature/history` | Planned (M4) | — |
| S18 Rename and delete dialogs | `design/stitch/18-rename-and-delete-dialogs.html` | `feature/dialogs` | Planned (M4) | — |
| S19 Sleep timer dialog | `design/stitch/19-sleep-timer-dialog.html` | `feature/sleeptimer` | Planned (M2) | — |
| S20 Screenshot snackbar | `design/stitch/20-screenshot-snackbar.html` | `feature/snackbars` | Planned (M2) | — |
| S21 Settings | `design/stitch/21-settings-light.html`, `21-settings-dark-amoled.html` | `feature/settings` | Planned (M8) | — |
| S22 Settings sections | `design/stitch/22-settings-sub-screens.html` | `feature/settings/sections` | Planned (M8) | — |
| S23 App lock setup | `design/stitch/23-app-lock-setup.html` | `feature/security` | Planned (M7) | — |
| S24 Update flow | `design/stitch/24-update-flow.html` | `feature/update` | Planned (M8) | — |
| S25 What's new | `design/stitch/25-what-s-new.html` | `feature/whatsnew` | Planned (M8) | — |
| S26 About | `design/stitch/26-about.html` | `feature/about` | Planned (M8) | — |
| S27 Home-screen widgets | `design/stitch/27-home-screen-widgets.html` | `connections/widget` | Planned (M7) | — |
| S28 Android Auto browse list | `design/stitch/28-android-auto-browse-list.html` | `connections/auto` | Planned (M7) | — |

## Engine Capability Matrix (To be populated in M2)

Reserved for Milestone 2 testing of `libVLC` and `libmpv` on `arm64-v8a` hardware (`prompt.md` §8).
