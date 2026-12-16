# ProGuard / R8 keep rules for MediaFlow.

# libVLC JNI callbacks and native classes
-keep class org.videolan.libvlc.** { *; }
-dontwarn org.videolan.libvlc.**

# libmpv JNI callbacks and native classes
-keep class dev.jdtech.mpv.** { *; }
-dontwarn dev.jdtech.mpv.**
