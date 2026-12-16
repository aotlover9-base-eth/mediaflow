package com.mediaflow.app.feature.playersheet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.RotateLeft
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.feature.player.AspectMode
import com.mediaflow.app.feature.player.AspectTransformState
import com.mediaflow.app.player.picture.CropMode

/**
 * S11 Aspect tab: aspect modes & popular ratios, custom W:H (1..99), crop presets, zoom (1x..4x), rotate, and flip.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AspectTab(
    aspectState: AspectTransformState,
    zoom: Float,
    onSelectAspectMode: (AspectMode) -> Unit,
    onSetCustomAspect: (Int, Int) -> Unit,
    onSelectCropMode: (CropMode) -> Unit = {},
    onToggleCrop: () -> Unit,
    onSetZoom: (Float) -> Unit,
    onRotate: (Int) -> Unit,
    onFlipHorizontal: () -> Unit,
    onFlipVertical: () -> Unit,
    onResetTransforms: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    var showCustomInputs by remember(aspectState.mode) {
        mutableStateOf(aspectState.mode == AspectMode.CUSTOM)
    }
    var customWText by remember(aspectState.customWidth) { mutableStateOf(aspectState.customWidth.toString()) }
    var customHText by remember(aspectState.customHeight) { mutableStateOf(aspectState.customHeight.toString()) }
    var customError by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            AspectMode.entries.forEach { mode ->
                val label = when (mode) {
                    AspectMode.ORIGINAL -> stringResource(R.string.aspect_original)
                    AspectMode.FIT -> stringResource(R.string.aspect_fit)
                    AspectMode.FILL -> stringResource(R.string.aspect_fill)
                    AspectMode.STRETCH -> stringResource(R.string.aspect_stretch)
                    AspectMode.CUSTOM -> stringResource(R.string.aspect_custom)
                    else -> mode.key
                }
                FilterChip(
                    selected = aspectState.mode == mode,
                    onClick = {
                        if (mode == AspectMode.CUSTOM) {
                            showCustomInputs = true
                        } else {
                            showCustomInputs = false
                            onSelectAspectMode(mode)
                        }
                    },
                    label = { Text(text = label) },
                    shape = CircleShape,
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                )
            }

            FilterChip(
                selected = aspectState.cropEnabled,
                onClick = onToggleCrop,
                leadingIcon = { Icon(imageVector = Icons.Rounded.Crop, contentDescription = null) },
                label = { Text(text = stringResource(R.string.aspect_crop)) },
                shape = CircleShape,
                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text(
                text = stringResource(R.string.aspect_crop),
                style = MaterialTheme.typography.titleSmall,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                CropMode.entries.forEach { crop ->
                    val label = if (crop == CropMode.NONE) {
                        stringResource(R.string.aspect_crop_none)
                    } else {
                        crop.key
                    }
                    FilterChip(
                        selected = aspectState.cropMode == crop,
                        onClick = { onSelectCropMode(crop) },
                        label = { Text(text = label) },
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    )
                }
            }
        }

        if (showCustomInputs) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = customWText,
                        onValueChange = {
                            customWText = it.filter(Char::isDigit).take(2)
                            customError = false
                        },
                        label = { Text(text = stringResource(R.string.aspect_custom_width)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = customHText,
                        onValueChange = {
                            customHText = it.filter(Char::isDigit).take(2)
                            customError = false
                        },
                        label = { Text(text = stringResource(R.string.aspect_custom_height)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            val w = customWText.toIntOrNull()
                            val h = customHText.toIntOrNull()
                            if (w != null && h != null && w in 1..99 && h in 1..99) {
                                customError = false
                                onSetCustomAspect(w, h)
                            } else {
                                customError = true
                            }
                        },
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Text(text = stringResource(R.string.aspect_custom_apply))
                    }
                }
                if (customError) {
                    Text(
                        text = stringResource(R.string.aspect_custom_error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text(
                text = stringResource(R.string.aspect_zoom_label, zoom),
                style = MaterialTheme.typography.labelLarge,
            )
            Slider(
                value = zoom,
                onValueChange = onSetZoom,
                valueRange = 1.0f..4.0f,
                steps = 11,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text(
                text = stringResource(R.string.aspect_rotation_value, aspectState.rotationDegrees),
                style = MaterialTheme.typography.labelLarge,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                FilledTonalButton(
                    onClick = { onRotate(-90) },
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Icon(imageVector = Icons.Rounded.RotateLeft, contentDescription = null)
                    Spacer(modifier = Modifier.width(spacing.xs))
                    Text(text = stringResource(R.string.aspect_rotate_left))
                }
                FilledTonalButton(
                    onClick = { onRotate(90) },
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Icon(imageVector = Icons.Rounded.RotateRight, contentDescription = null)
                    Spacer(modifier = Modifier.width(spacing.xs))
                    Text(text = stringResource(R.string.aspect_rotate_right))
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            FilterChip(
                selected = aspectState.flipHorizontal,
                onClick = onFlipHorizontal,
                leadingIcon = { Icon(imageVector = Icons.Rounded.Flip, contentDescription = null) },
                label = { Text(text = stringResource(R.string.aspect_flip_h)) },
                shape = CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = spacing.touchMin),
            )
            FilterChip(
                selected = aspectState.flipVertical,
                onClick = onFlipVertical,
                leadingIcon = { Icon(imageVector = Icons.Rounded.Flip, contentDescription = null) },
                label = { Text(text = stringResource(R.string.aspect_flip_v)) },
                shape = CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = spacing.touchMin),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(
                onClick = onResetTransforms,
                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
            ) {
                Text(text = stringResource(R.string.aspect_reset_transforms))
            }
        }
    }
}
