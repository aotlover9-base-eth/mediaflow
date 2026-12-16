# Changelog

All notable user-facing changes to MediaFlow are documented in this file.

## [Unreleased]

## [0.1.5] - 2026-12-17
- Calmed AMOLED dark-mode palette containers (`Lagoon` / `Berry`), `Home` Continue Watching card, `Settings` Quick Look card, and `EmptyState` / `PlaylistRow` badges so surfaces match `#000000` without neon glare.
- Fixed black video thumbnails (added mid-clip `MediaMetadataRetriever` fallback in `ThumbnailCache`), wired real thumbnails + progress bar into `MiniPlayerBar`, and replaced `< 1 min` zero countdown with `< 1 min left`.
- Decluttered `PlayerTopBar` on portrait phones (moving Orientation toggle to More menu on narrow widths), refined center Play/Pause contrast, added `48dp` touch targets + chapter tick alignment + scrub auto-hide lock on `SeekBar`, unified `AudioTab` slider & volume drag scales, exposed all `CropMode` / HDR / Color Range presets, and fixed `AbLoop.canEnable`, `QueueSheet` reorder stability, `ScreenshotSnackbar`, and `SleepTimerDialog` layout.
- Fixed `AddToQueue` restarting current playback across Home, Videos, and Folders; wired `excludedFolders` scanning, `playerStyle` (`Mini-player`), live Network connectivity refresh, inline `AddShareSheet` errors, `imePadding().navigationBarsPadding()` on all bottom sheets (preventing clipped Save/Cancel buttons), collapsed `PlaylistEntryRow` action icons into a `More` menu, and fixed `LockScreen` landscape scrollability, `resetAllToDefaults()` App Lock preservation, `Biometric` switch gating, and `UpdateScreen` duplicate card / cached APK retry.

## [0.1.3] - 2026-12-17
- Replaced heavy opaque black player top/bottom card boxes with translucent vertical gradient scrims so video stays visible behind the controls.
- Replaced the bulky 16dp seek slider with a sleek 4dp track, 14dp circular thumb, centered chapter ticks, and compact translucent glass action pills.
- Hid floating chapter skip pills during active playback so center controls stay clean and unobstructed.

## [0.1.1] - 2026-12-17
- Fixed video-track detection in `libVLC` and `libmpv` so real videos no longer show the audio-only card or miss top-bar resolution/FPS metadata.
- Fixed S10 center transport bar overflowing on portrait screens and removed duplicate frame-step icons by moving frame-step (`-1f` / `+1f`) and chapter-step pills cleanly below the 5-button transport row.
- Added `PixelCopy(SurfaceView)` + `MediaMetadataRetriever` fallback so screenshots save reliably on hardware-decoded video surfaces.
- Aligned chapter tick marks cleanly along the seek bar track, prevented `120 min` wrapping in Sleep timer, and formatted `libVLC` in Settings.

## [0.1.0] - 2026-12-17

### M2–M3: Dual Engines, Picture Quality, Subtitles, Audio, Queue & Windowing
- Added `libmpv` as a switchable playback engine alongside `libVLC` (default), with mid-playback position-preserving engine switching and automatic fallback on open failure.
- Added live picture filters (Brightness, Contrast, Saturation, Gamma, Sharpness, Hue), presets (Standard, Vivid, Cinematic, Warm, Cool, Custom), HDR-to-SDR tone mapping curves, color matrix/range overrides, upscaling/sharpen controls, and full aspect/crop/rotate/flip/zoom/pan transforms.
- Added embedded and external SRT/VTT/ASS subtitle loading, automatic sidecar discovery, character encoding selection, delay stepping, and live subtitle styling (`libmpv`).
- Added multi-audio track switching, audio delay stepping, loudness normalization, and persistent volume boost (up to 200%).
- Added the 6-tab Player Settings sheet (S11), Queue sheet with reorder/shuffle/repeat (S12), Chapters sheet (S13), A-B loop repeat, intro/credits skip markers, frame stepping while paused, Sleep Timer dialog (S19), native/surface screenshots with snackbar actions (S20), Picture-in-Picture mode, and gesture lock mode.

### M4–M5: Library, Folders, Collections & Image Viewer
- Added Storage Access Framework folder browsing with clickable breadcrumbs, 200-item paging, and revoked-grant recovery (S06).
- Added Favorites, custom Playlists with drag/button reordering (S16), timestamped Video Bookmarks (S14), Watch History grouped by day with pause/clear controls (S17), and detailed File Info sheets (S15).
- Added multi-select actions on Videos (S05), safe Rename/Delete confirmation dialogs (S18), and Home screen Favorites, Continue watching hide/mark-watched, and Playlists shortcuts (S04).
- Added the Images tab grouped by folder or month (S07) and full-screen Image Viewer (S08) with 1x–8x pinch zoom, double-tap zoom, animated GIF/WebP playback, EXIF details, saveable 90° rotation, share/delete, and configurable slideshows.

### M6–M8: Network, Casting, Connections, Security, Settings & Updates
- Added SMB/NFS network share browsing with Android Keystore AES-256-GCM credential protection and direct HTTP/HLS/DASH link streaming (S09), plus opening media links and files shared from other apps.
- Added Wi-Fi DLNA/UPnP discovery and TV casting backed by a token-protected local HTTP Range media server.
- Added Android Auto browse tree via `MediaLibraryService` (S28), AndroidX Glance home-screen widgets (S27), four static app shortcuts, and audio focus / unplugged-headset handling.
- Added PIN + biometric App Lock with 5-strike 30-second persistent lockout and configurable background timeout (S01, S23).
- Added the full Settings hierarchy covering every preference (S21–S22), self-update flow with GitHub/Google Drive manifest checking and SHA-256 verification (S24), What's new notes (S25), About & open-source licenses (S26), and first-run Onboarding (S02).

### M0–M1: Foundation & Local Playback
- Added local video library scanning via Android MediaStore with cached 512px thumbnails, grid/list layout toggle, search, filter chips, and natural-order sorting.
- Added runtime storage permission state banners (Granted, Limited access, Denied, and Permanently denied).
- Added the full-screen video player powered by libVLC with portrait/landscape controls, playback speed (0.25x to 4.0x), previous/next queue navigation, and touch gestures (brightness, volume with 200% boost, horizontal seek, double-tap skip, pinch zoom/pan, and long-press 2x speed).
- Added persistent mini-player bar, automatic resume position saving, playback history recording, and background audio playback with MediaSession notification controls.
- Initialized the MediaFlow Android application shell with Material 3 Expressive themes (Light, Dark, AMOLED Pure Black; Sunrise, Lagoon, and Berry presets) and five-tab navigation (Home, Videos, Images, Folders, Network).
