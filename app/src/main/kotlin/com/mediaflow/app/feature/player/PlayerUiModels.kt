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
    companion object {
        fun fromPreset(preset: PicturePreset): PictureFiltersState = when (preset) {
            PicturePreset.STANDARD -> PictureFiltersState(preset = PicturePreset.STANDARD)
            PicturePreset.VIVID -> PictureFiltersState(
                contrast = 10,
                saturation = 30,
                preset = PicturePreset.VIVID,
            )
            PicturePreset.CINEMATIC -> PictureFiltersState(
                contrast = 15,
                saturation = -8,
                gamma = -5,
                preset = PicturePreset.CINEMATIC,
            )
            PicturePreset.WARM -> PictureFiltersState(
                saturation = 5,
                hue = 8,
                preset = PicturePreset.WARM,
            )
            PicturePreset.COOL -> PictureFiltersState(
                saturation = 5,
                hue = -8,
                preset = PicturePreset.COOL,
            )
            PicturePreset.CUSTOM -> PictureFiltersState(preset = PicturePreset.CUSTOM)
        }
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

    companion object {
        fun fromKey(key: String): AspectMode =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: ORIGINAL
    }
}

@Immutable
data class AspectTransformState(
    val mode: AspectMode = AspectMode.ORIGINAL,
    val customWidth: Int = 16,
    val customHeight: Int = 9,
    val cropEnabled: Boolean = false,
    val rotationDegrees: Int = 0,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
) {
    val activeCustomRatio: Float
        get() = customWidth.coerceIn(1, 99).toFloat() / customHeight.coerceIn(1, 99).toFloat()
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
}

enum class SubtitleFont(val labelRes: Int) {
    SANS(R.string.subs_font_sans),
    SERIF(R.string.subs_font_serif),
    MONO(R.string.subs_font_mono),
    ROUNDED(R.string.subs_font_rounded),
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
    val verticalPositionPercent: Int = 8,
)

@Immutable
data class AbLoopState(
    val pointAMs: Long? = null,
    val pointBMs: Long? = null,
    val enabled: Boolean = false,
) {
    val canEnable: Boolean
        get() = pointAMs != null && pointBMs != null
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
    val pictureFilters: PictureFiltersState = PictureFiltersState(),
    val toneMapping: ToneMappingMode = ToneMappingMode.AUTO,
    val upscalingMode: UpscalingMode = UpscalingMode.AUTO,
    val sharpenStrength: Int = 40,
    val motionSmoothing: Boolean = false,
    val isBatterySaver: Boolean = false,
    val aspectState: AspectTransformState = AspectTransformState(),
    val audioTracks: List<AudioTrackUi> = emptyList(),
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
