# MediaFlow

A free, open-source, video-first Android media player and image viewer built with Kotlin, Jetpack Compose, and Material 3 Expressive.

> Status: Early development (Milestone 0 — project skeleton, design tokens, theme system, and 5-tab shell).

## Screenshots

Screenshots will be added in Milestone 8.

## Features (Planned & In Progress)

- **Playback:** libVLC (default) and libmpv (switchable in Settings), up to 4K 60fps, HDR (HDR10, HLG, HDR10+, Dolby Vision where supported), color matrix/range accuracy, HDR-to-SDR tone mapping, hardware/GPU upscaling, optional motion smoothing, and full aspect/zoom/pan/crop/rotate controls.
- **Controls:** Edge brightness/volume, horizontal seek, double-tap skip, pinch zoom, long-press speed boost, 0.25x–4.0x speed, A-B repeat, frame stepping, sleep timer, screenshots, embedded & external SRT/VTT/ASS subtitles, multi-audio with boost and loudness normalization, queue, chapters, and intro/credits skip markers.
- **Library & Sources:** Incremental MediaStore scanning, Storage Access Framework folder browser, SMB/NFS shares, HTTP/HLS/DASH direct links, Continue watching, History, Bookmarks, Favorites, Playlists, and standard image viewing.
- **Connections & Security:** DLNA/UPnP casting, Android Auto, Glance home-screen widgets, app shortcuts, headset controls, and PIN/biometric app lock.
- **Look & Feel:** Material 3 Expressive with Light, Dark, and pure-black AMOLED modes; Wallpaper dynamic colors and Sunrise, Lagoon, and Berry presets; full expressive motion with a reduce-motion option.

## Install

- Requires **Android 12 (API 31) or newer** on an **arm64-v8a** phone.
- Enable installing from your browser/file manager if Android prompts for unknown sources.

## Known Limitations

- No 32-bit (`armeabi-v7a`) or x86 builds (arm64-v8a only).
- No audio equalizer or AV receiver passthrough.
- No bitmap/image subtitles (PGS, VobSub, DVB).
- No on-device AI upscaling model or online subtitle search.
- Direct links do not support authenticated logins in this version.
- Sideloaded builds require enabling "Unknown sources" in Android Auto developer settings.
- DLNA casting works on Wi-Fi only.

## Privacy

MediaFlow collects **zero** analytics, telemetry, crash reports, ads, or user accounts. Network access occurs only when you browse/play a share, open a direct link, cast to a TV, press **Check for updates**, or download an update you chose.

## Build

- **JDK:** JDK 17 (required by Android Gradle Plugin 9.5.0)
- **Android SDK:** `compileSdk 37.2`, `minSdk 31`, `arm64-v8a` only

Run unit tests and assemble the debug APK:

```bash
./gradlew testDebugUnitTest assembleDebug
```

### Release Signing (`keystore.properties`)

Keep the release keystore file outside the repository and create an untracked `keystore.properties` in the project root with these keys:

- `storeFile`
- `storePassword`
- `keyAlias`
- `keyPassword`

**Important:** Always keep a secure backup of your release keystore. Losing it prevents updating already-installed copies of the app.

## Engine Notes

- Default engine: libVLC (integrated in M1).
- Alternative engine: libmpv (integrated in M2).
- Video surface policy: `SurfaceView` by default; any `TextureView` fallback and its reason will be documented here if needed.

## Video Verification Checklist

To be populated in Milestone 2 on real hardware (8-bit SDR, 10-bit HDR10, HLG, Dolby Vision, 4:2:0 / 4:2:2, VFR, rotated video, anamorphic SD, missing metadata).

## Third-Party Notices

See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## License

MediaFlow is licensed under the **GNU General Public License v3.0 or later** (`GPL-3.0-or-later`). See [LICENSE](LICENSE).
