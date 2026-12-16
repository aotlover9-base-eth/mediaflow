# MediaFlow 0.1.1

- Fixed video track detection in libVLC and libmpv so the audio-only card never covers playing video and top-bar resolution/FPS appear accurately.
- Fixed portrait center player controls so transport buttons stay centered without edge clipping or duplicate icons, with clean -1f/+1f frame-step pills below when paused.
- Improved screenshot capture reliability on libVLC using SurfaceView PixelCopy with MediaMetadataRetriever frame extraction fallback.
- Aligned seek-bar chapter ticks and fixed Sleep timer "120 min" chip wrapping.
