# MediaFlow: Owner Decisions

Every question the owner was asked, with the exact answer. Typed answers are quoted word for word, including spelling. For multi-select questions, the chosen items are listed. "all" means every option was chosen.

## Starting brief (summary of the first message)

- A feature-packed Android media player that plays video of almost any format and resolution, with accurate graphics and every control a player needs.
- Image viewing is a secondary, basic feature. Video is about 99 percent of the app.
- Ask the questions first, as multiple-choice questions.
- Then produce: a detailed Google Stitch prompt for the UI (Stitch outputs HTML), a full prompt.md, and an agent.md for Antigravity.
- Stack: strict Kotlin, Material You 3 with its animations, Antigravity as the build agent, Stitch for the UI.
- The prompts must leave no edge case and no blank button uncovered.

## Questions and answers

### Q1. Which playback engine should power the player?
- Options: libVLC (easiest integration); libmpv (best picture and HDR); Media3 + libVLC fallback; Media3 only (hardware codecs)
- Your answer: "both a and b (a defualt) switchable by settings"
- Recorded as: libVLC is the default. libmpv is also included and can be switched in Settings.

### Q2. What is the minimum Android version to support?
- Options: Android 8.0+ (API 26), widest reach; Android 10+ (API 29); Android 12+ (API 31), native Material You
- Your answer: Android 12+ (API 31), native Material You
- Recorded as: minSdk 31.

### Q3. Where will the app be released?
- Options: Personal use only (sideload APK); Open-source on GitHub + F-Droid; Google Play Store; Play Store + F-Droid (two flavors)
- Your answer: "personal use but will post on github so universal apk needed (no fdroid it sucks)"
- Recorded as: personal use. The APK is posted on GitHub. No F-Droid, no Play Store.

### Q4. Which CPU types should the universal APK include?
- Options: arm64 only (smallest APK); arm64 + armv7 (older phones too); All ABIs incl. x86 (emulators too)
- Your answer: arm64 only (smallest APK)
- Recorded as: one APK for arm64-v8a only.

### Q5. Which file formats must the player handle?
- Options: Mainstream (MP4, MKV, WebM, MOV, AVI); Plus broadcast and legacy (TS, M2TS, 3GP, FLV, WMV, VOB); Everything incl. disc images (ISO, BDMV)
- Your answer: Mainstream (MP4, MKV, WebM, MOV, AVI)
- Recorded as: these five formats must play.

### Q6. What is the top resolution and frame rate to support?
- Options: 1080p at 60fps; 4K at 60fps; 8K / 120fps (best effort, device-dependent)
- Your answer: 4K at 60fps
- Recorded as: supported up to 4K at 60 fps.

### Q7. How much HDR should the player support?
- Options: SDR only; HDR10 + HLG; HDR10, HLG and HDR10+; Everything incl. Dolby Vision (device-dependent)
- Your answer: Everything incl. Dolby Vision (device-dependent)
- Recorded as: all HDR types. Dolby Vision where the device supports it.

### Q8. What should "100% accurate graphics" include? (pick all that apply)
- Options: Correct color matrix and range (BT.601/709/2020); Accurate HDR-to-SDR tone mapping; Exact aspect ratio, no unwanted stretching; Artifact-free scaling (no banding or halos)
- Your answer: all
- Recorded as: all four.

### Q9. Should the picture be enhanced in any way?
- Options: No, show the picture unaltered; Basic color and sharpness sliders; Shader upscaling (Lanczos or FSR-style); AI upscaling (heavy, optional)
- Your answer (typed): "options and filters to make the experience better can be changed from settings + while playing using player settings so we dont have to go back and forth" and "ai upscaling idk you can add hardware accelaration and hardware upscaling on device no cloud no data no api key no money"
- Recorded as: filters and options can be changed in Settings and inside the player. Hardware and GPU upscaling only. No cloud, no data collection, no API key, no paid service.

### Q10. Should the player include an on-device AI upscaler?
- Options: No, hardware and GPU upscaling only (recommended); Yes, add a small bundled on-device AI model
- Your answer: No, hardware and GPU upscaling only (recommended)
- Recorded as: no AI upscaler.

### Q11. How should frame rate be handled?
- Options: Native frame rate only (most accurate); Optional motion smoothing, off by default; Motion smoothing on by default (heavy)
- Your answer: Optional motion smoothing, off by default
- Recorded as: motion smoothing is optional and off by default.

### Q12. Which aspect and zoom modes should the player offer?
- Options: Standard: fit, fill, original, stretch; Standard plus custom ratio and crop; Everything: zoom, pan, crop, custom ratio, rotate
- Your answer (typed): "c+ all popular asepct ratios out there"
- Recorded as: everything (zoom, pan, crop, custom ratio, rotate) plus all popular aspect ratios.

### Q13. Which touch gestures should work during playback? (pick all that apply)
- Options: Brightness and volume swipes on screen edges; Horizontal swipe to seek; Double-tap to seek 10 seconds; Pinch to zoom and long-press for 2x speed
- Your answer: all
- Recorded as: all four gesture groups.

### Q14. Which playback controls do you want? (pick all that apply)
- Options: Speed 0.25x to 4x, pitch-corrected; A-B repeat and frame-by-frame stepping; Sleep timer; Screenshot button
- Your answer: all
- Recorded as: all four.

### Q15. Which subtitle types should be supported? (pick all that apply)
- Options: SRT and VTT (text); ASS/SSA with full styling; Image subtitles (PGS, VobSub, DVB); Embedded tracks inside MKV and MP4
- Your answer: Embedded tracks inside MKV and MP4, SRT and VTT (text)
- Recorded as: embedded tracks, SRT and VTT. ASS/SSA and image subtitles were not selected here (see Q20 and Q22).

### Q16. Which audio features do you want? (pick all that apply)
- Options: Multi-audio track switching; 10-band equalizer with presets; Passthrough to AV receiver (AC3, DTS, TrueHD); Volume boost and loudness normalization
- Your answer: Multi-audio track switching, Volume boost and loudness normalization
- Recorded as: track switching, volume boost, loudness normalization. The equalizer and passthrough were not selected here (see Q19).

### Q17. Which queue and navigation features do you want? (pick all that apply)
- Options: Next/previous and playlist queue; Shuffle and repeat modes; Chapter list and chapter skipping; Skip intro and credits buttons
- Your answer: Next/previous and playlist queue, Shuffle and repeat modes, Chapter list and chapter skipping, Skip intro and credits buttons
- Recorded as: all four.

### Q18. Which background and window features do you want? (pick all that apply)
- Options: Background audio when minimized; Picture-in-picture window; Resume each video where you left off; Orientation lock and auto-rotate
- Your answer: Background audio when minimized, Picture-in-picture window, Resume each video where you left off, Orientation lock and auto-rotate
- Recorded as: all four.

### Q19. You skipped the 10-band equalizer and AV passthrough. Should they be included?
- Options: Add both (recommended); Equalizer only; Passthrough only; Skip both
- Your answer: Skip both
- Recorded as: no equalizer and no passthrough.

### Q20. You skipped ASS/SSA styling and image subtitles. Should they be included?
- Options: Add both (recommended); ASS/SSA styling only; Image subtitles only; Skip both
- Your answer (typed): "idk what it is explain first then ask"
- Recorded as: the difference was explained in chat, and the question was asked again as Q22.

### Q21. How should the library find your videos?
- Options: Auto-scan and folder browser (recommended); Auto-scan device storage only; Folder browser only
- Your answer: Auto-scan and folder browser (recommended)
- Recorded as: auto-scan plus folder browser.

### Q22. Should ASS/SSA styling and image subtitles be included?
- Options: Add both (recommended); ASS/SSA styling only; Image subtitles only; Skip both
- Your answer: ASS/SSA styling only
- Recorded as: ASS/SSA styling is included. Image subtitles are not.

### Q23. Where should the player be able to open videos from?
- Options: Local files only (fully offline); Home-network shares (SMB/NFS); Direct links (HTTP, HLS, DASH); Both shares and direct links
- Your answer: all
- Recorded as: all three sources (local files, home-network shares, direct links). "all" was read as every option.

### Q24. Which library and history features do you want? (pick all that apply)
- Options: Continue watching row and history; Bookmarks with thumbnails; Favorites and custom playlists; File info, rename, delete, share
- Your answer: Continue watching row and history, Bookmarks with thumbnails, Favorites and custom playlists, File info, rename, delete, share
- Recorded as: all four.

### Q25. Which connection and home-screen features do you want? (pick all that apply)
- Options: DLNA/UPnP to send videos to smart TVs; Android Auto support; Home-screen widget and app shortcuts; Bluetooth and headset media controls
- Your answer: Android Auto support, Home-screen widget and app shortcuts, Bluetooth and headset media controls, DLNA/UPnP to send videos to smart TVs
- Recorded as: all four.

### Q26. What should happen with files outside the supported formats?
- Options: Try to play anyway, show a clear error if it fails (recommended); Show "unsupported" with file details right away; Hide unsupported files from the library
- Your answer: Try to play anyway, show a clear error if it fails (recommended)
- Recorded as: try to play, then show a clear error.

### Q27. How complete should image viewing be?
- Options: Basic: open, zoom, pan, swipe; Standard: plus slideshow, rotate, share, delete; Advanced: plus EXIF info and basic crop or edits
- Your answer: Standard: plus slideshow, rotate, share, delete
- Recorded as: standard image viewing.

### Q28. How should the color scheme work? A pure-black AMOLED dark theme will be included either way.
- Options: Dynamic colors from wallpaper (Material You); Fixed brand palette I choose; Both, switchable in settings (recommended)
- Your answer: Both, switchable in settings (recommended)
- Recorded as: wallpaper colors and brand palettes, switchable in Settings. The AMOLED dark theme is included.

### Q29. How much motion should the app use? A reduce-motion setting will be included either way.
- Options: Full expressive motion: springs and shared elements (recommended); Subtle: fades and slides only; Minimal: performance first
- Your answer: Full expressive motion: springs and shared elements (recommended)
- Recorded as: full expressive motion. The reduce-motion setting is included.

### Q30. How should the video player screen look?
- Options: Immersive fullscreen, controls auto-hide; Mini-player bar that expands into full player; Both, user chooses in settings (recommended)
- Your answer: Both, user chooses in settings (recommended)
- Recorded as: both styles. The user chooses in Settings.

### Q31. What personality should the app have?
- Options: Minimal and calm; Bold and expressive; Cinematic dark, immersive; Playful and colorful
- Your answer: Playful and colorful
- Recorded as: playful and colorful.

### Q32. How should navigation adapt to screen size?
- Options: Bottom bar on phones, rail on tablets (recommended); Phones only, bottom bar; Fully adaptive: phones, tablets, foldables, landscape
- Your answer (typed): "B but phones comes in different sizes so like adaptable okay"
- Recorded as: phones only, with a bottom bar. Layouts adapt to every phone size.

### Q33. How closely should the Android app match your Stitch designs?
- Options: Pixel-close match to the Stitch HTML; Close match, adapted to Material 3 components (recommended); Loose inspiration only
- Your answer: Close match, adapted to Material 3 components (recommended)
- Recorded as: close match, adapted to Material 3 components.

### Q34. How should the video library look?
- Options: Thumbnail grid with colorful covers; List view with small thumbnails; Both, toggle in settings (recommended)
- Your answer: Both, toggle in settings (recommended)
- Recorded as: grid and list views, with a toggle in Settings.

### Q35. Which tech stack should the agent use?
- Options: Standard: Compose, Hilt, Room, DataStore, Coroutines (recommended); Same, but Koin instead of Hilt; Same, but no database (DataStore only)
- Your answer: Standard: Compose, Hilt, Room, DataStore, Coroutines (recommended)
- Recorded as: standard stack.

### Q36. How much testing and automation should the project have?
- Options: Unit tests plus GitHub Actions build (recommended); Unit and UI tests, plus auto-released APK on GitHub; Full: plus benchmarks and baseline profiles
- Your answer: Unit tests plus GitHub Actions build (recommended)
- Recorded as: unit tests and a GitHub Actions build.

### Q37. Which security features do you want? (pick all that apply)
- Options: Private folder with PIN or biometric lock; App lock on launch (PIN or biometric); Hide thumbnails in recent apps; None needed
- Your answer: App lock on launch (PIN or biometric)
- Recorded as: app lock only.

### Q38. Which license should the GitHub repo use?
- Options: GPL-3.0 (safest with libmpv, recommended); MIT (permissive); Apache-2.0 (permissive); Not sure, you choose
- Your answer: GPL-3.0 (safest with libmpv, recommended)
- Recorded as: GPL-3.0.

### Q39. How should the app check for new versions?
- Options: Manual check only, no network call (recommended); Check GitHub Releases on launch, can be turned off; Manual check, plus a what's-new screen after updating
- Your answer (typed): "c+upload apk to gdrive using plugin i connected into antigravity and check for updates button in settiiings down ok"
- Recorded as: manual check plus a what's-new screen after updating. The check button sits at the bottom of Settings. The APK is uploaded to Google Drive through the plugin connected in Antigravity.

### Q40. Where should the Check for updates button look for new versions?
- Options: GitHub Releases; The Google Drive file I upload to; Both GitHub and Google Drive; Not sure, you choose
- Your answer: Both GitHub and Google Drive
- Recorded as: both sources.

### Q41. How independently should the Antigravity agent work?
- Options: Ask me before every major change; Milestone by milestone, then report back (recommended); Fully autonomous: build, test, fix, commit
- Your answer: Milestone by milestone, then report back (recommended)
- Recorded as: work milestone by milestone and report back after each one.

### Q42. How much should the agent explain while it builds?
- Options: Explain each file and decision (learning mode, recommended); Short comments plus a summary per milestone; Just build, no explanations
- Your answer: Short comments plus a summary per milestone
- Recorded as: short comments and a summary per milestone.

### Q43. How should the build be ordered?
- Options: MVP first (core player), then phases (recommended); Full feature list in one pass
- Your answer: MVP first (core player), then phases (recommended)
- Recorded as: MVP first, then phases.

### Q44. Which rules should the agent always follow? (pick all that apply)
- Options: Run the Gradle build and unit tests after each milestone; Ask before adding any new dependency; Commit to Git after each milestone; Never change the Stitch design without asking
- Your answer: Commit to Git after each milestone, Ask before adding any new dependency, Run the Gradle build and unit tests after each milestone. Typed additions: "not in between after each milestone only because gradlew build thing and test thing takes too much time so doing it must be meaning full" and "also git and gh is installed in my system so commit and push at each milestone" and "github repo create urself (antigravity will make using gh)"
- Recorded as: build and test at milestone boundaries only, because they are slow. Ask before any new dependency. Commit and push after each milestone. The agent creates the GitHub repository itself with gh. The rule "Never change the Stitch design without asking" was not selected.

### Q45. Do you have a name for the app?
- Options: Yes, I'll type it; Suggest a few names for me; Decide later
- Your answer: Suggest a few names for me
- Recorded as: name suggestions were requested.

### Q46. Which app name do you like? (You can also type your own.)
- Options: Vividreel; Playlark; Chromaplay; Reelbox
- Your answer (typed): "ewww need more options"
- Recorded as: none of these. More options were requested.

### Q47. Should the GitHub repo be public or private?
- Options: Public, so anyone can download the releases; Private, I'll share the APK another way; Not sure, you choose
- Your answer: Public, so anyone can download the releases
- Recorded as: public repository.

### Q48. When should the APK be uploaded to Google Drive?
- Options: Only on tagged releases (recommended); After every successful milestone build; Only when I say so
- Your answer: Only on tagged releases (recommended)
- Recorded as: Google Drive upload only for tagged releases.

### Q49. Which app name do you like? You can also type one of the others from the list above.
- Options: Candyreel; Glowreel; Pixelpop; None, show me more
- Your answer: None, show me more
- Recorded as: none chosen. More options were requested.

### Q50. Which languages should the app support?
- Options: English only, text ready for translation later; English plus a few major languages; Full multi-language with right-to-left support
- Your answer: English plus a few major languages
- Recorded as: English plus a few major languages. The owner names them before translation starts.

### Q51. Is there any feature or edge case I haven't covered yet?
- Options: No, that's everything; Yes, I'll type it
- Your answer: No, that's everything
- Recorded as: no further features or edge cases to add.

### Q52. Which app name should we use?
- Options: Bloomreel; Frolic; Splashreel; Decide later (use a placeholder)
- Your answer (typed): MediaFlow
- Recorded as: the app name is MediaFlow.

## Later instructions (after the questions)

- The Stitch UI is already built and sits in the current project directory. Integrate it. Do not redesign it. (This is recorded in the project notes.)
- prompt.md must be detailed, with the exact file structure at the top.
- decisions.md (this file) lists every question and answer.
