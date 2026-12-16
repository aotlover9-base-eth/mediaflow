# MediaFlow

A free, open-source, video-first Android media player and image viewer built with Kotlin, Jetpack Compose, and Material 3 Expressive.

## Screenshots

Screenshots for release `v0.1.0` are tracked against the 28 screens (`S01`–`S28`) mapped in [design/ui-map.md](design/ui-map.md). Capture on-device screenshots before tagging `v0.1.0` for release.

## Features

- **Playback:** Dual engines — `libVLC` (default) and `libmpv` (switchable in Settings or the player Engine tab, keeping playback position), hardware/auto/software decoding, HDR10/HLG/HDR10+/Dolby Vision base-layer support, color matrix/range accuracy, HDR-to-SDR tone mapping, upscaling/sharpen controls, and full aspect/crop/rotate/flip/zoom/pan transforms.
- **Controls:** Edge brightness and volume gestures, horizontal seek, double-tap skip, pinch zoom/pan, long-press speed boost, 0.25x–4.0x pitch-kept speed, A-B repeat, frame stepping while paused, sleep timer, screenshots, embedded and external SRT/VTT/ASS subtitles with encoding and style controls, multi-audio with 200% boost and loudness normalization, queue, chapters, and intro/credits skip markers.
- **Library & Sources:** Incremental MediaStore scanning, Storage Access Framework folder browser, SMB/NFS shares, HTTP/HLS/DASH direct links, opening files/links from other apps, Continue watching, History, Bookmarks, Favorites, Playlists, and standard image viewing with zoom, rotation, EXIF details, and slideshows.
- **Connections & Security:** Wi-Fi DLNA/UPnP casting, Android Auto audio browse tree (`MediaLibraryService`), AndroidX Glance home-screen widgets, app shortcuts, headset/audio-focus controls, self-update via GitHub/Google Drive with SHA-256 verification, and PBKDF2 PIN + biometric app lock.
- **Look & Feel:** Material 3 Expressive with Light, Dark, and pure-black AMOLED modes; Wallpaper dynamic colors and Sunrise, Lagoon, and Berry presets; comfortable/compact density; and expressive, subtle, or reduced motion.

## Install

- Requires **Android 12 (API 31) or newer** on an **arm64-v8a** phone.
- Enable installing from your browser or file manager if Android prompts to allow unknown sources.

## Known Limitations

- No 32-bit (`armeabi-v7a`) or x86/x86_64 builds (`arm64-v8a` only).
- No audio equalizer or AV receiver passthrough.
- No bitmap/image subtitles (PGS, VobSub, DVB).
- No on-device AI upscaling model or online subtitle search.
- Direct links do not support authenticated logins in this version.
- Sideloaded builds appear in Android Auto only after enabling **Unknown sources** in Android Auto developer settings.
- DLNA/UPnP casting works on local Wi-Fi networks only.

## Privacy

MediaFlow collects **zero** analytics, telemetry, crash reports, ads, or user accounts. Network access occurs only when you browse or play a network share, open a direct link, cast to a TV on Wi-Fi, press **Check for updates**, or download an update you chose. Share passwords are encrypted locally with Android Keystore (`AES-256-GCM`) and are never logged or placed in URLs.

## Build

- **JDK:** JDK 17 (required by Android Gradle Plugin 9.5.0)
- **Android SDK:** `compileSdk 37.2`, `minSdk 31`, `targetSdk 37`, `arm64-v8a` ABI only

Run unit tests and assemble the debug APK:

```bash
./gradlew testDebugUnitTest assembleDebug
```

Assemble the release APK (requires `keystore.properties` and Gradle signing configuration):

```bash
./gradlew assembleRelease
```

### Release Signing (`keystore.properties`)

Keep the release keystore file outside the repository and create an untracked `keystore.properties` in the project root with these keys (do not commit values):

- `storeFile`
- `storePassword`
- `keyAlias`
- `keyPassword`

## Engine Notes

- **Default engine:** `libVLC` (`org.videolan.android:libvlc-all`).
- **Alternative engine:** `libmpv` (`dev.jdtech.mpv:libmpv`), switchable in **Settings > Player** or the player's **Engine** tab; switching preserves position and falls back if enabled.
- **Video surface policy:** Both engines render directly to `SurfaceView` (`vo=gpu`, `opengl-es=yes` on `libmpv`) and call `Surface.setFrameRate` when source FPS is known. `TextureView` is not used.
- **Capability gating:** Controls not supported live by the active engine (such as live picture filters, tone-mapping curve selection, rotation/flip, and live subtitle styling on `libVLC`) are disabled in the UI with a clear reason. See [design/ui-map.md](design/ui-map.md#m2-engine-capability-matrix-libvlc-vs-libmpv).

## Video Verification Checklist

Record on-device verification results across real hardware before release (`prompt.md` §9):

| Test Case | Device & Android Version | Engine (`libVLC` / `libmpv`) | Colors Match Source | Gradient Banding | `Original` Aspect (No Stretch) | Notes |
|---|---|---|---|---|---|---|
| 8-bit SDR MP4 | _Pending hardware run_ | — | — | — | — | — |
| 10-bit HDR10 MKV | _Pending hardware run_ | — | — | — | — | — |
| HLG | _Pending hardware run_ | — | — | — | — | — |
| Dolby Vision (device-dependent base layer) | _Pending hardware run_ | — | — | — | — | — |
| 4:2:0 chroma subsampling | _Pending hardware run_ | — | — | — | — | — |
| 4:2:2 chroma subsampling | _Pending hardware run_ | — | — | — | — | — |
| Variable frame rate (VFR) recording | _Pending hardware run_ | — | — | — | — | — |
| Rotated phone video (EXIF / stream matrix) | _Pending hardware run_ | — | — | — | — | — |
| Anamorphic SD (non-square SAR) | _Pending hardware run_ | — | — | — | — | — |
| Missing color metadata (BT.709 >=720p / BT.601 <720p fallback) | _Pending hardware run_ | — | — | — | — | — |

## Third-Party Notices

See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## License

MediaFlow is licensed under the **GNU General Public License v3.0 or later** (`GPL-3.0-or-later`). See [LICENSE](LICENSE).

> [!CAUTION]
> **Keystore Backup Warning:** Always keep a secure, offline backup of your release signing keystore (`storeFile`) and its passwords. Losing the release keystore permanently prevents updating already-installed copies of MediaFlow on user devices.
