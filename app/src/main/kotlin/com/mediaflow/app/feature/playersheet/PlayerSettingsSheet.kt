package com.mediaflow.app.feature.playersheet

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowShapes
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.data.prefs.ToneMappingMode
import com.mediaflow.app.data.prefs.UpscalingMode
import com.mediaflow.app.feature.player.AspectMode
import com.mediaflow.app.feature.player.PicturePreset
import com.mediaflow.app.feature.player.PlayerSheetTab
import com.mediaflow.app.feature.player.PlayerUiState
import com.mediaflow.app.feature.player.SubtitleEncoding
import com.mediaflow.app.feature.player.SubtitleStyleState
import com.mediaflow.app.player.engine.EngineType
import com.mediaflow.app.player.picture.ColorRange
import com.mediaflow.app.player.picture.CropMode

/**
 * S11 Player settings modal bottom sheet hosting Picture, Aspect, Audio, Subtitles, Playback, and Engine tabs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerSettingsSheet(
    activeTab: PlayerSheetTab,
    uiState: PlayerUiState,
    onSelectTab: (PlayerSheetTab) -> Unit,
    onDismiss: () -> Unit,
    onSelectPicturePreset: (PicturePreset) -> Unit,
    onUpdateFilter: (
        brightness: Int?,
        contrast: Int?,
        saturation: Int?,
        gamma: Int?,
        sharpness: Int?,
        hue: Int?,
    ) -> Unit,
    onResetAllPicture: () -> Unit,
    onSavePictureAsDefault: () -> Unit,
    onSelectToneMapping: (ToneMappingMode) -> Unit,
    onSetHdrOutput: (Boolean) -> Unit = {},
    onSetColorRange: (ColorRange) -> Unit = {},
    onSelectUpscaling: (UpscalingMode) -> Unit,
    onSetSharpenStrength: (Int) -> Unit,
    onSetMotionSmoothing: (Boolean) -> Unit,
    onSelectAspectMode: (AspectMode) -> Unit,
    onSetCustomAspect: (Int, Int) -> Unit,
    onSelectCropMode: (CropMode) -> Unit = {},
    onToggleCrop: () -> Unit,
    onSetZoom: (Float) -> Unit,
    onRotate: (Int) -> Unit,
    onFlipHorizontal: () -> Unit,
    onFlipVertical: () -> Unit,
    onResetAspectTransforms: () -> Unit,
    onSelectAudioTrack: (Int) -> Unit,
    onSetVolumeBoost: (Int) -> Unit,
    onSetKeepBoost: (Boolean) -> Unit,
    onSetLoudnessNorm: (Boolean) -> Unit,
    onAdjustAudioDelay: (Int) -> Unit,
    onResetAudioDelay: () -> Unit,
    onSelectSubtitleTrack: (Int) -> Unit,
    onPickSubtitleFile: () -> Unit,
    onSetForcedSubs: (Boolean) -> Unit,
    onAdjustSubtitleDelay: (Int) -> Unit,
    onResetSubtitleDelay: () -> Unit,
    onSetSubtitleEncoding: (SubtitleEncoding) -> Unit,
    onUpdateSubtitleStyle: ((SubtitleStyleState) -> SubtitleStyleState) -> Unit,
    onResetSubtitleStyle: () -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSetAbA: () -> Unit,
    onSetAbB: () -> Unit,
    onToggleAbLoop: (Boolean) -> Unit,
    onClearAbLoop: () -> Unit,
    onStepFrame: (Boolean) -> Unit,
    onOpenSleepTimer: () -> Unit,
    onSetDoubleTapSeconds: (Int) -> Unit,
    onSwitchEngine: (EngineType) -> Unit,
    onShowDisabledReason: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val shapes = LocalMediaFlowShapes.current
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val sheetContentMaxHeight = minOf(420, (screenHeightDp * 0.58f).toInt().coerceAtLeast(220)).dp
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = shapes.bottomSheetTop,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = spacing.lg)
                .padding(bottom = spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Text(
                    text = stringResource(R.string.player_settings_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.sheet_per_file_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                PlayerSheetTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    val labelRes = when (tab) {
                        PlayerSheetTab.PICTURE -> R.string.sheet_tab_picture
                        PlayerSheetTab.ASPECT -> R.string.sheet_tab_aspect
                        PlayerSheetTab.AUDIO -> R.string.sheet_tab_audio
                        PlayerSheetTab.SUBTITLES -> R.string.sheet_tab_subtitles
                        PlayerSheetTab.PLAYBACK -> R.string.sheet_tab_playback
                        PlayerSheetTab.ENGINE -> R.string.sheet_tab_engine
                    }
                    FilledTonalButton(
                        onClick = { onSelectTab(tab) },
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            contentColor = if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = sheetContentMaxHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                when (activeTab) {
                    PlayerSheetTab.PICTURE -> PictureTab(
                        filters = uiState.pictureFilters,
                        toneMapping = uiState.toneMapping,
                        hdrOutput = uiState.hdrOutput,
                        colorRange = uiState.colorRange,
                        upscalingMode = uiState.upscalingMode,
                        sharpenStrength = uiState.sharpenStrength,
                        motionSmoothing = uiState.motionSmoothing,
                        isBatterySaver = uiState.isBatterySaver,
                        capabilities = uiState.capabilities,
                        onSelectPreset = onSelectPicturePreset,
                        onUpdateFilter = onUpdateFilter,
                        onSelectToneMapping = onSelectToneMapping,
                        onSetHdrOutput = onSetHdrOutput,
                        onSetColorRange = onSetColorRange,
                        onSelectUpscaling = onSelectUpscaling,
                        onSetSharpenStrength = onSetSharpenStrength,
                        onSetMotionSmoothing = onSetMotionSmoothing,
                        onUseAsDefault = onSavePictureAsDefault,
                        onResetAll = onResetAllPicture,
                    )

                    PlayerSheetTab.ASPECT -> AspectTab(
                        aspectState = uiState.aspectState,
                        zoom = uiState.zoom,
                        onSelectAspectMode = onSelectAspectMode,
                        onSetCustomAspect = onSetCustomAspect,
                        onSelectCropMode = onSelectCropMode,
                        onToggleCrop = onToggleCrop,
                        onSetZoom = onSetZoom,
                        onRotate = onRotate,
                        onFlipHorizontal = onFlipHorizontal,
                        onFlipVertical = onFlipVertical,
                        onResetTransforms = onResetAspectTransforms,
                    )

                    PlayerSheetTab.AUDIO -> AudioTab(
                        tracks = uiState.audioTracks,
                        volumePercent = uiState.effectiveVolumePercent,
                        keepVolumeBoost = uiState.keepVolumeBoost,
                        loudnessNormalization = uiState.loudnessNormalization,
                        audioDelayMs = uiState.audioDelayMs,
                        supportsAudioDelay = uiState.capabilities.supportsAudioDelay,
                        onSelectTrack = onSelectAudioTrack,
                        onSetVolumeBoost = onSetVolumeBoost,
                        onSetKeepBoost = onSetKeepBoost,
                        onSetLoudnessNorm = onSetLoudnessNorm,
                        onAdjustDelay = onAdjustAudioDelay,
                        onResetDelay = onResetAudioDelay,
                    )

                    PlayerSheetTab.SUBTITLES -> SubtitlesTab(
                        tracks = uiState.subtitleTracks,
                        forcedSubs = uiState.settings.forcedSubs,
                        subtitleDelayMs = uiState.subtitleDelayMs,
                        encoding = uiState.subtitleEncoding,
                        style = uiState.subtitleStyle,
                        supportsExternalSubtitles = uiState.capabilities.supportsExternalSubtitles,
                        supportsSubtitleDelay = uiState.capabilities.supportsSubtitleDelay,
                        onSelectTrack = onSelectSubtitleTrack,
                        onPickSubtitleFile = onPickSubtitleFile,
                        onSetForcedSubs = onSetForcedSubs,
                        onAdjustDelay = onAdjustSubtitleDelay,
                        onResetDelay = onResetSubtitleDelay,
                        onSetEncoding = onSetSubtitleEncoding,
                        onUpdateStyle = onUpdateSubtitleStyle,
                        onResetStyle = onResetSubtitleStyle,
                    )

                    PlayerSheetTab.PLAYBACK -> PlaybackTab(
                        currentRate = uiState.playback.rate,
                        isPlaying = uiState.playback.isPlaying,
                        abLoop = uiState.abLoop,
                        sleepTimer = uiState.sleepTimer,
                        doubleTapSeconds = uiState.settings.doubleTapSeconds,
                        capabilities = uiState.capabilities,
                        onSetSpeed = onSetSpeed,
                        onSetAbA = onSetAbA,
                        onSetAbB = onSetAbB,
                        onToggleAbLoop = onToggleAbLoop,
                        onClearAbLoop = onClearAbLoop,
                        onStepFrame = onStepFrame,
                        onOpenSleepTimer = onOpenSleepTimer,
                        onSetDoubleTapSeconds = onSetDoubleTapSeconds,
                        onShowDisabledReason = onShowDisabledReason,
                    )

                    PlayerSheetTab.ENGINE -> EngineTab(
                        currentEngine = uiState.playback.engineType,
                        onSelectEngine = onSwitchEngine,
                    )
                }
            }
        }
    }
}
