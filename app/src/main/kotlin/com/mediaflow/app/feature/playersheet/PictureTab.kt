package com.mediaflow.app.feature.playersheet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.design.theme.MediaFlowMonoStyle
import com.mediaflow.app.data.prefs.ToneMappingMode
import com.mediaflow.app.data.prefs.UpscalingMode
import com.mediaflow.app.feature.player.EngineCapabilitiesUi
import com.mediaflow.app.feature.player.PictureFiltersState
import com.mediaflow.app.feature.player.PicturePreset
import com.mediaflow.app.player.picture.ColorRange
import kotlin.math.roundToInt

/**
 * S11 Picture tab: presets, 6 video filters with individual resets, tone mapping, upscaling, and motion smoothing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PictureTab(
    filters: PictureFiltersState,
    toneMapping: ToneMappingMode,
    hdrOutput: Boolean = true,
    colorRange: ColorRange = ColorRange.AUTO,
    upscalingMode: UpscalingMode,
    sharpenStrength: Int,
    motionSmoothing: Boolean,
    isBatterySaver: Boolean,
    capabilities: EngineCapabilitiesUi,
    onSelectPreset: (PicturePreset) -> Unit,
    onUpdateFilter: (
        brightness: Int?,
        contrast: Int?,
        saturation: Int?,
        gamma: Int?,
        sharpness: Int?,
        hue: Int?,
    ) -> Unit,
    onSelectToneMapping: (ToneMappingMode) -> Unit,
    onSetHdrOutput: (Boolean) -> Unit = {},
    onSetColorRange: (ColorRange) -> Unit = {},
    onSelectUpscaling: (UpscalingMode) -> Unit,
    onSetSharpenStrength: (Int) -> Unit,
    onSetMotionSmoothing: (Boolean) -> Unit,
    onUseAsDefault: () -> Unit,
    onResetAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            PicturePreset.entries.forEach { preset ->
                val labelRes = when (preset) {
                    PicturePreset.STANDARD -> R.string.picture_preset_standard
                    PicturePreset.VIVID -> R.string.picture_preset_vivid
                    PicturePreset.CINEMATIC -> R.string.picture_preset_cinematic
                    PicturePreset.WARM -> R.string.picture_preset_warm
                    PicturePreset.COOL -> R.string.picture_preset_cool
                    PicturePreset.CUSTOM -> R.string.picture_preset_custom
                }
                FilterChip(
                    selected = filters.preset == preset,
                    onClick = { onSelectPreset(preset) },
                    label = { Text(text = stringResource(labelRes)) },
                    shape = CircleShape,
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                )
            }
        }

        FilterSliderRow(
            label = stringResource(R.string.picture_video_brightness),
            value = filters.brightness,
            min = -100,
            max = 100,
            valueText = filters.brightness.toString(),
            onValueChange = { onUpdateFilter(it, null, null, null, null, null) },
            onReset = { onUpdateFilter(0, null, null, null, null, null) },
        )
        FilterSliderRow(
            label = stringResource(R.string.picture_contrast),
            value = filters.contrast,
            min = -100,
            max = 100,
            valueText = filters.contrast.toString(),
            onValueChange = { onUpdateFilter(null, it, null, null, null, null) },
            onReset = { onUpdateFilter(null, 0, null, null, null, null) },
        )
        FilterSliderRow(
            label = stringResource(R.string.picture_saturation),
            value = filters.saturation,
            min = -100,
            max = 100,
            valueText = filters.saturation.toString(),
            onValueChange = { onUpdateFilter(null, null, it, null, null, null) },
            onReset = { onUpdateFilter(null, null, 0, null, null, null) },
        )
        FilterSliderRow(
            label = stringResource(R.string.picture_gamma),
            value = filters.gamma,
            min = -100,
            max = 100,
            valueText = filters.gamma.toString(),
            onValueChange = { onUpdateFilter(null, null, null, it, null, null) },
            onReset = { onUpdateFilter(null, null, null, 0, null, null) },
        )
        FilterSliderRow(
            label = stringResource(R.string.picture_sharpness),
            value = filters.sharpness,
            min = 0,
            max = 100,
            valueText = "${filters.sharpness}%",
            onValueChange = { onUpdateFilter(null, null, null, null, it, null) },
            onReset = { onUpdateFilter(null, null, null, null, 0, null) },
        )
        val hueDegrees = ((filters.hue / 100f) * 180f).roundToInt()
        FilterSliderRow(
            label = stringResource(R.string.picture_hue),
            value = filters.hue,
            min = -100,
            max = 100,
            valueText = "${hueDegrees}°",
            onValueChange = { onUpdateFilter(null, null, null, null, null, it) },
            onReset = { onUpdateFilter(null, null, null, null, null, 0) },
        )

        if (capabilities.supportsToneMapping) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Text(
                    text = stringResource(R.string.picture_tone_mapping),
                    style = MaterialTheme.typography.titleSmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    ToneMappingMode.entries.forEach { mode ->
                        val labelRes = when (mode) {
                            ToneMappingMode.AUTO -> R.string.picture_tone_auto
                            ToneMappingMode.GENTLE -> R.string.picture_tone_gentle
                            ToneMappingMode.STRONG -> R.string.picture_tone_strong
                        }
                        FilterChip(
                            selected = toneMapping == mode,
                            onClick = { onSelectToneMapping(mode) },
                            label = { Text(text = stringResource(labelRes)) },
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        )
                    }
                }
                SwitchRow(
                    label = stringResource(R.string.picture_hdr_output),
                    checked = hdrOutput,
                    onCheckedChange = onSetHdrOutput,
                )
                Text(
                    text = stringResource(R.string.picture_color_range),
                    style = MaterialTheme.typography.titleSmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    ColorRange.entries.forEach { range ->
                        val labelRes = when (range) {
                            ColorRange.AUTO -> R.string.picture_color_range_auto
                            ColorRange.LIMITED -> R.string.picture_color_range_limited
                            ColorRange.FULL -> R.string.picture_color_range_full
                        }
                        FilterChip(
                            selected = colorRange == range,
                            onClick = { onSetColorRange(range) },
                            label = { Text(text = stringResource(labelRes)) },
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        )
                    }
                }
            }
        } else {
            Text(
                text = stringResource(R.string.picture_tone_unavailable),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text(
                text = stringResource(R.string.picture_upscaling),
                style = MaterialTheme.typography.titleSmall,
            )
            val availableModes = if (capabilities.supportsSharpenUpscaling) {
                UpscalingMode.entries
            } else {
                listOf(UpscalingMode.OFF, UpscalingMode.AUTO)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                availableModes.forEach { mode ->
                    val labelRes = when (mode) {
                        UpscalingMode.OFF -> R.string.picture_upscaling_off
                        UpscalingMode.AUTO -> R.string.picture_upscaling_auto
                        UpscalingMode.SHARPEN -> R.string.picture_upscaling_sharpen
                    }
                    FilterChip(
                        selected = upscalingMode == mode,
                        onClick = { onSelectUpscaling(mode) },
                        label = { Text(text = stringResource(labelRes)) },
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    )
                }
            }
            if (upscalingMode == UpscalingMode.SHARPEN && capabilities.supportsSharpenUpscaling) {
                FilterSliderRow(
                    label = stringResource(R.string.picture_sharpen_strength),
                    value = sharpenStrength,
                    min = 0,
                    max = 100,
                    valueText = "$sharpenStrength%",
                    onValueChange = onSetSharpenStrength,
                    onReset = { onSetSharpenStrength(40) },
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = spacing.touchMin),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.picture_motion_smoothing),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (!capabilities.supportsMotionSmoothing) {
                    Text(
                        text = stringResource(R.string.picture_motion_smoothing_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (isBatterySaver) {
                    Text(
                        text = stringResource(R.string.picture_motion_smoothing_battery),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Switch(
                checked = motionSmoothing && !isBatterySaver && capabilities.supportsMotionSmoothing,
                onCheckedChange = onSetMotionSmoothing,
                enabled = capabilities.supportsMotionSmoothing && !isBatterySaver,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onResetAll,
                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
            ) {
                Text(text = stringResource(R.string.picture_reset_all))
            }
            FilledTonalButton(
                onClick = onUseAsDefault,
                shape = CircleShape,
                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
            ) {
                Text(text = stringResource(R.string.picture_use_as_default))
            }
        }
    }
}

@Composable
private fun FilterSliderRow(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    valueText: String,
    onValueChange: (Int) -> Unit,
    onReset: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Text(
                        text = valueText,
                        style = MediaFlowMonoStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = spacing.sm, vertical = spacing.xs),
                    )
                }
                IconButton(
                    onClick = onReset,
                    enabled = value != 0,
                    modifier = Modifier.defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = stringResource(R.string.picture_reset_filter, label),
                    )
                }
            }
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.roundToInt()) },
            valueRange = min.toFloat()..max.toFloat(),
        )
    }
}
