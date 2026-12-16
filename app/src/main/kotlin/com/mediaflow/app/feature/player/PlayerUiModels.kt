package com.mediaflow.app.feature.player

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import com.mediaflow.app.R
import com.mediaflow.app.data.library.VideoLibraryItem
import com.mediaflow.app.data.prefs.AppSettings
import com.mediaflow.app.data.prefs.ToneMappingMode
import com.mediaflow.app.data.prefs.UpscalingMode
import com.mediaflow.app.player.controller.PlayQueue
import com.mediaflow.app.player.controller.PlaybackState
import com.mediaflow.app.player.gestures.GestureOverlayState
import com.mediaflow.app.player.picture.AspectMode as CoreAspectMode
import com.mediaflow.app.player.picture.ColorRange
import com.mediaflow.app.player.picture.CropMode
import com.mediaflow.app.player.picture.FilterPreset as CoreFilterPreset
import com.mediaflow.app.player.picture.FilterSettings as CoreFilterSettings
import com.mediaflow.app.player.picture.VideoTransformState
import com.mediaflow.app.player.subtitles.SubtitleEncodingOption
import com.mediaflow.app.player.subtitles.SubtitleStyle as CoreSubtitleStyle
import kotlin.math.roundToInt

enum class PlayerSheetTab {
    PICTURE,
    ASPECT,
    AUDIO,
    SUBTITLES,
    PLAYBACK,
    ENGINE,
}

enum class PicturePreset {
    STANDARD,
    VIVID,
    CINEMATIC,
    WARM,
    COOL,
    CUSTOM,
    ;

    fun toCorePreset(): CoreFilterPreset = when (this) {
        STANDARD -> CoreFilterPreset.STANDARD
        VIVID -> CoreFilterPreset.VIVID
        CINEMATIC -> CoreFilterPreset.CINEMATIC
        WARM -> CoreFilterPreset.WARM
        COOL -> CoreFilterPreset.COOL
        CUSTOM -> CoreFilterPreset.CUSTOM
    }

    companion object {
        fun fromCore(preset: CoreFilterPreset): PicturePreset = when (preset) {
            CoreFilterPreset.STANDARD -> STANDARD
            CoreFilterPreset.VIVID -> VIVID
            CoreFilterPreset.CINEMATIC -> CINEMATIC
            CoreFilterPreset.WARM -> WARM
            CoreFilterPreset.COOL -> COOL
            CoreFilterPreset.CUSTOM -> CUSTOM
        }
    }
}

@Immutable
data class PictureFiltersState(
    val brightness: Int = 0,
    val contrast: Int = 0,
    val saturation: Int = 0,
    val gamma: Int = 0,
    val sharpness: Int = 0,
    val hue: Int = 0,
    val preset: PicturePreset = PicturePreset.STANDARD,
) {
    fun toCoreFilters(): CoreFilterSettings = CoreFilterSettings(
        preset = preset.toCorePreset(),
        brightness = brightness,
        contrast = contrast,
        saturation = saturation,
        gamma = gamma,
        sharpness = sharpness,
        hue = hue,
    ).clamped()

    companion object {
        fun fromCore(filters: CoreFilterSettings): PictureFiltersState = PictureFiltersState(
            brightness = filters.brightness,
            contrast = filters.contrast,
            saturation = filters.saturation,
            gamma = filters.gamma,
            sharpness = filters.sharpness,
            hue = filters.hue,
            preset = PicturePreset.fromCore(filters.preset),
        )

        fun fromPreset(preset: PicturePreset): PictureFiltersState =
            fromCore(CoreFilterSettings.fromPreset(preset.toCorePreset()))
    }
}

enum class AspectMode(val key: String, val ratio: Float?) {
    ORIGINAL("original", null),
    FIT("fit", null),
    FILL("fill", null),
    STRETCH("stretch", null),
    RATIO_1_1("1:1", 1f / 1f),
    RATIO_5_4("5:4", 5f / 4f),
    RATIO_4_3("4:3", 4f / 3f),
    RATIO_3_2("3:2", 3f / 2f),
    RATIO_16_10("16:10", 16f / 10f),
    RATIO_16_9("16:9", 16f / 9f),
    RATIO_1_85_1("1.85:1", 1.85f),
    RATIO_21_9("21:9", 21f / 9f),
    RATIO_2_35_1("2.35:1", 2.35f),
    RATIO_2_39_1("2.39:1", 2.39f),
    RATIO_9_16("9:16", 9f / 16f),
    CUSTOM("custom", null),
    ;

    fun toCoreAspectMode(): CoreAspectMode = CoreAspectMode.fromKey(key)

    companion object {
        fun fromKey(key: String): AspectMode =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: ORIGINAL

        fun fromCore(mode: CoreAspectMode): AspectMode = fromKey(mode.key)
    }
}

@Immutable
data class AspectTransformState(
    val mode: AspectMode = AspectMode.ORIGINAL,
    val customWidth: Int = 16,
    val customHeight: Int = 9,
    val cropMode: CropMode = CropMode.NONE,
    val cropEnabled: Boolean = false,
    val rotationDegrees: Int = 0,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
) {
    val activeCustomRatio: Float
        get() = customWidth.coerceIn(1, 99).toFloat() / customHeight.coerceIn(1, 99).toFloat()

    companion object {
        fun fromCore(transform: VideoTransformState): AspectTransformState = AspectTransformState(
            mode = AspectMode.fromCore(transform.aspectMode),
            customWidth = transform.customAspectRatio.width,
            customHeight = transform.customAspectRatio.height,
            cropMode = transform.cropMode,
            cropEnabled = transform.cropMode != CropMode.NONE,
            rotationDegrees = transform.rotationDegrees,
            flipHorizontal = transform.flipHorizontal,
            flipVertical = transform.flipVertical,
        )
    }
}

@Immutable
data class AudioTrackUi(
    val id: Int,
    val label: String,
    val language: String,
    val codec: String,
    val channels: String,
    val isSelected: Boolean,
)

@Immutable
data class SubtitleTrackUi(
    val id: Int,
    val label: String,
    val language: String,
    val format: String,
    val isDefault: Boolean = false,
    val isForced: Boolean = false,
    val isSelected: Boolean = false,
    val isImageSubtitle: Boolean = false,
)

enum class SubtitleEncoding(val labelRes: Int?, val rawLabel: String) {
    AUTO(R.string.subs_encoding_auto, "Auto"),
    UTF_8(null, "UTF-8"),
    UTF_16(null, "UTF-16"),
    WINDOWS_1252(null, "Windows-1252"),
    ISO_8859_1(null, "ISO-8859-1"),
    ;

    fun toCoreEncoding(): SubtitleEncodingOption = when (this) {
        AUTO -> SubtitleEncodingOption.AUTO
        UTF_8 -> SubtitleEncodingOption.UTF_8
        UTF_16 -> SubtitleEncodingOption.UTF_16
        WINDOWS_1252 -> SubtitleEncodingOption.WINDOWS_1252
        ISO_8859_1 -> SubtitleEncodingOption.ISO_8859_1
    }

    companion object {
        fun fromCore(option: SubtitleEncodingOption): SubtitleEncoding = when (option) {
            SubtitleEncodingOption.AUTO -> AUTO
            SubtitleEncodingOption.UTF_8 -> UTF_8
            SubtitleEncodingOption.UTF_16 -> UTF_16
            SubtitleEncodingOption.WINDOWS_1252 -> WINDOWS_1252
            SubtitleEncodingOption.ISO_8859_1 -> ISO_8859_1
        }
    }
}

enum class SubtitleFont(val labelRes: Int, val fontFamily: String) {
    SANS(R.string.subs_font_sans, "sans-serif"),
    SERIF(R.string.subs_font_serif, "serif"),
    MONO(R.string.subs_font_mono, "monospace"),
    ROUNDED(R.string.subs_font_rounded, "sans-serif-rounded"),
    ;

    companion object {
        fun fromFamily(family: String): SubtitleFont =
            entries.firstOrNull { it.fontFamily.equals(family, ignoreCase = true) } ?: SANS
    }
}

enum class SubtitleColorOption(val argb: Long) {
    WHITE(0xFFFFFFFF),
    YELLOW(0xFFFFEB3B),
    CYAN(0xFF4DD0E1),
    GREEN(0xFF81C784),
    BLACK(0xFF000000),
}

@Immutable
data class SubtitleStyleState(
    val overrideAss: Boolean = false,
    val font: SubtitleFont = SubtitleFont.ROUNDED,
    val textSizeSp: Int = 20,
    val textColor: SubtitleColorOption = SubtitleColorOption.WHITE,
    val outlineColor: SubtitleColorOption = SubtitleColorOption.BLACK,
    val outlineWidthDp: Int = 2,
    val shadowEnabled: Boolean = true,
    val backgroundOpacityPercent: Int = 40,
    val verticalPositionPercent: Int = CoreSubtitleStyle.DEFAULT_VERTICAL_POSITION,
) {
    fun toCoreStyle(): CoreSubtitleStyle = CoreSubtitleStyle(
        fontFamily = font.fontFamily,
        fontSizeSp = textSizeSp.toFloat(),
        textColorArgb = textColor.argb,
        outlineColorArgb = outlineColor.argb,
        outlineWidthDp = outlineWidthDp.toFloat(),
        shadowEnabled = shadowEnabled,
        backgroundOpacity = (backgroundOpacityPercent.coerceIn(0, 100) / 100f),
        verticalPositionPercent = verticalPositionPercent.coerceIn(0, 100),
        overrideAssStyles = overrideAss,
    ).clamped()

    companion object {
        fun fromCore(style: CoreSubtitleStyle): SubtitleStyleState = SubtitleStyleState(
            overrideAss = style.overrideAssStyles,
            font = SubtitleFont.fromFamily(style.fontFamily),
            textSizeSp = style.fontSizeSp.roundToInt(),
            textColor = SubtitleColorOption.entries.firstOrNull { it.argb == style.textColorArgb }
                ?: SubtitleColorOption.WHITE,
            outlineColor = SubtitleColorOption.entries.firstOrNull { it.argb == style.outlineColorArgb }
                ?: SubtitleColorOption.BLACK,
            outlineWidthDp = style.outlineWidthDp.roundToInt(),
            shadowEnabled = style.shadowEnabled,
            backgroundOpacityPercent = (style.backgroundOpacity * 100f).roundToInt().coerceIn(0, 100),
            verticalPositionPercent = style.verticalPositionPercent,
        )
    }
}

@Immutable
data class AbLoopState(
    val pointAMs: Long? = null,
    val pointBMs: Long? = null,
    val enabled: Boolean = false,
) {
    val canEnable: Boolean
        get() = pointAMs != null && pointBMs != null && pointBMs > pointAMs
}

@Immutable
data class ChapterItem(
    val index: Int,
    val title: String,
    val startMs: Long,
)

@Immutable
data class SkipMarkerState(
    val introStartMs: Long? = null,
    val introEndMs: Long? = null,
    val creditsStartMs: Long? = null,
    val showSkipIntroPill: Boolean = false,
    val showSkipCreditsPill: Boolean = false,
)

@Immutable
data class SleepTimerState(
    val isActive: Boolean = false,
    val endOfVideo: Boolean = false,
    val selectedPresetMinutes: Int? = null,
    val remainingSeconds: Long = 0L,
    val fadeOutEnabled: Boolean = true,
)

sealed interface ScreenshotSnackbarState {
    data object Hidden : ScreenshotSnackbarState
    data class Saved(val uri: Uri, val savedAsSdr: Boolean) : ScreenshotSnackbarState
    data class Error(val isStorageFull: Boolean) : ScreenshotSnackbarState
}

enum class SessionOrientation {
    AUTO,
    PORTRAIT,
    LANDSCAPE,
}

@Immutable
data class EngineCapabilitiesUi(
    val supportsSpeedAbove2xWithPitch: Boolean = true,
    val supportsFrameStep: Boolean = true,
    val supportsSnapshot: Boolean = true,
    val supportsMotionSmoothing: Boolean = true,
    val supportsSharpenUpscaling: Boolean = true,
    val supportsToneMapping: Boolean = true,
    val supportsExternalSubtitles: Boolean = true,
    val supportsSubtitleDelay: Boolean = true,
    val supportsAudioDelay: Boolean = true,
)

@Immutable
data class PlayerUiState(
    val playback: PlaybackState = PlaybackState(),
    val queue: PlayQueue = PlayQueue(),
    val settings: AppSettings = AppSettings(),
    val controlsVisible: Boolean = true,
    val isLocked: Boolean = false,
    val unlockHintVisible: Boolean = false,
    val isPipMode: Boolean = false,
    val sessionOrientation: SessionOrientation = SessionOrientation.AUTO,
    val activeSheetTab: PlayerSheetTab? = null,
    val queueSheetVisible: Boolean = false,
    val chaptersSheetVisible: Boolean = false,
    val sleepTimerDialogVisible: Boolean = false,
    val castSheetVisible: Boolean = false,
    val bookmarksSheetVisible: Boolean = false,
    val videoInfoSheetVisible: Boolean = false,
    val pictureFilters: PictureFiltersState = PictureFiltersState(),
    val toneMapping: ToneMappingMode = ToneMappingMode.AUTO,
    val hdrOutput: Boolean = true,
    val colorRange: ColorRange = ColorRange.AUTO,
    val upscalingMode: UpscalingMode = UpscalingMode.AUTO,
    val sharpenStrength: Int = 40,
    val motionSmoothing: Boolean = false,
    val isBatterySaver: Boolean = false,
    val aspectState: AspectTransformState = AspectTransformState(),
    val audioTracks: List<AudioTrackUi> = emptyList(),
    val effectiveVolumePercent: Int = 100,
    val keepVolumeBoost: Boolean = false,
    val loudnessNormalization: Boolean = false,
    val audioDelayMs: Int = 0,
    val subtitleTracks: List<SubtitleTrackUi> = emptyList(),
    val subtitleDelayMs: Int = 0,
    val subtitleEncoding: SubtitleEncoding = SubtitleEncoding.AUTO,
    val subtitleStyle: SubtitleStyleState = SubtitleStyleState(),
    val abLoop: AbLoopState = AbLoopState(),
    val chapters: List<ChapterItem> = emptyList(),
    val skipMarkers: SkipMarkerState = SkipMarkerState(),
    val sleepTimer: SleepTimerState = SleepTimerState(),
    val shuffleEnabled: Boolean = false,
    val isFavorite: Boolean = false,
    val isNetworkLink: Boolean = false,
    val isLiveStream: Boolean = false,
    val isAudioOnly: Boolean = false,
    val resumePromptPositionMs: Long? = null,
    val autoPlayCountdownSeconds: Int? = null,
    val screenshotSnackbar: ScreenshotSnackbarState = ScreenshotSnackbarState.Hidden,
    val libraryVideos: List<VideoLibraryItem> = emptyList(),
    val capabilities: EngineCapabilitiesUi = EngineCapabilitiesUi(),
    val gestureOverlay: GestureOverlayState = GestureOverlayState(),
    val zoom: Float = 1.0f,
    val panOffset: Offset = Offset.Zero,
    val windowBrightness: Float = -1f,
) {
    val activeChapterIndex: Int
        get() {
            if (chapters.isEmpty()) return -1
            val pos = playback.positionMs
            var active = 0
            for (i in chapters.indices) {
                if (chapters[i].startMs <= pos) active = i else break
            }
            return active
        }
}
