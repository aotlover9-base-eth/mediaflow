package com.mediaflow.app.connections.cast

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediaflow.app.R
import com.mediaflow.app.core.design.components.ErrorPanel
import com.mediaflow.app.core.design.components.StatusBanner
import com.mediaflow.app.core.design.theme.LocalMediaFlowShapes
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.player.controller.QueueItem

/**
 * Modal bottom sheet for discovering DLNA/UPnP TVs on Wi-Fi and controlling cast playback.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastSheet(
    castController: CastController,
    currentItem: QueueItem?,
    onDismiss: () -> Unit,
) {
    val state by castController.state.collectAsStateWithLifecycle()
    val spacing = LocalMediaFlowSpacing.current
    val shapes = LocalMediaFlowShapes.current

    LaunchedEffect(Unit) {
        if (state.connectedDevice == null) {
            castController.scanDevices()
        }
    }

    DisposableEffect(Unit) {
        onDispose { castController.onSheetClosed() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = shapes.bottomSheetTop,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.lg, vertical = spacing.md)
                .padding(bottom = spacing.xl),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cast,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.cast_sheet_title),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                }
                if (state.wifiConnected && !state.isScanning &&
                    !(state.hasScannedOnce && state.devices.isEmpty())
                ) {
                    FilledTonalButton(
                        onClick = { castController.scanDevices() },
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Text(stringResource(R.string.cast_scan_again))
                    }
                }
            }

            if (!state.wifiConnected) {
                StatusBanner(
                    icon = Icons.Rounded.WifiOff,
                    message = stringResource(R.string.cast_wifi_required),
                )
            }

            state.incompatibleWarningDevice?.let { pendingDevice ->
                val item = state.castingItem ?: currentItem
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(spacing.md),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        Text(
                            text = stringResource(R.string.cast_incompatible_warning),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (item != null) {
                            Button(
                                onClick = { castController.startCast(pendingDevice, item, forceTryAnyway = true) },
                                shape = CircleShape,
                                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Text(stringResource(R.string.cast_try_anyway))
                            }
                        }
                    }
                }
            }

            if (state.connectionLost && state.connectedDevice != null) {
                ErrorPanel(
                    title = state.connectedDevice?.friendlyName.orEmpty(),
                    message = stringResource(R.string.cast_lost_connection),
                    actionLabel = stringResource(R.string.cast_reconnect),
                    onActionClick = { castController.reconnect() },
                )
            }

            state.connectedDevice?.let { active ->
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.md),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.cast_connected_to, active.friendlyName),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            state.castingItem?.let { item ->
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            IconButton(
                                onClick = { if (state.isPlaying) castController.pause() else castController.play() },
                            ) {
                                Icon(
                                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = stringResource(
                                        if (state.isPlaying) R.string.cast_pause else R.string.cast_play,
                                    ),
                                )
                            }
                            IconButton(onClick = { castController.stopCasting() }) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = stringResource(R.string.cast_stop),
                                )
                            }
                        }
                    }
                }
            }

            when {
                state.isScanning -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                        Text(
                            text = stringResource(R.string.cast_scanning),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }

                state.wifiConnected && state.hasScannedOnce && state.devices.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        Text(
                            text = stringResource(R.string.cast_no_tvs),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = { castController.scanDevices() },
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(stringResource(R.string.cast_scan_again))
                        }
                    }
                }

                else -> {
                    state.devices.forEach { device ->
                        Surface(
                            onClick = {
                                val item = currentItem ?: return@Surface
                                castController.startCast(device, item)
                            },
                            enabled = currentItem != null,
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = spacing.touchMin)
                                    .padding(spacing.md),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tv,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = device.friendlyName,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
