package com.mediaflow.app.feature.update

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.design.theme.MediaFlowMonoStyle
import com.mediaflow.app.data.prefs.UpdateSource
import com.mediaflow.app.data.update.UpdateError
import kotlin.math.roundToInt

/**
 * S24 Update flow screen matching Stitch 24-update-flow.html.
 */
@Composable
fun UpdateRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    startCheckImmediately: Boolean = false,
    viewModel: UpdateViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val settingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        viewModel.onPermissionCheckReturned()
    }

    val installerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        viewModel.onEvent(UpdateEvent.InstallerFinished(result.resultCode))
    }

    LaunchedEffect(startCheckImmediately) {
        if (startCheckImmediately && state.phase is UpdateFlowPhase.Idle) {
            viewModel.onEvent(UpdateEvent.CheckClicked)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is UpdateEffect.LaunchIntent -> {
                    if (effect.isInstaller) {
                        installerLauncher.launch(effect.intent)
                    } else {
                        settingsLauncher.launch(effect.intent)
                    }
                }
            }
        }
    }

    UpdateScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
fun UpdateScreen(
    state: UpdateUiState,
    onEvent: (UpdateEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(spacing.screenMargin),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                )
            }
            Text(
                text = stringResource(R.string.update_screen_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        when (val phase = state.phase) {
            UpdateFlowPhase.Idle -> {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        Text(
                            text = stringResource(R.string.update_installed_version),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(
                                R.string.settings_version_format,
                                state.installedVersionName,
                                state.installedVersionCode,
                            ),
                            style = MediaFlowMonoStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = { onEvent(UpdateEvent.CheckClicked) },
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(stringResource(R.string.settings_check_updates))
                        }
                    }
                }
            }

            UpdateFlowPhase.Checking -> {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(spacing.lg),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                        Text(
                            text = stringResource(R.string.update_checking),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }

            is UpdateFlowPhase.UpToDate -> {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.md),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                            )
                            Text(
                                text = stringResource(R.string.update_up_to_date, phase.versionName),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        FilledTonalButton(
                            onClick = onBack,
                            shape = CircleShape,
                            modifier = Modifier
                                .align(Alignment.End)
                                .defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(stringResource(R.string.update_done))
                        }
                    }
                }
            }

            is UpdateFlowPhase.Available -> {
                val manifest = phase.manifest
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SystemUpdate,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            Column {
                                Text(
                                    text = stringResource(R.string.update_available_version, manifest.versionName),
                                    style = MaterialTheme.typography.headlineSmall,
                                )
                                Text(
                                    text = manifest.publishedAt,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Text(
                            text = manifest.releaseNotes,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        if (manifest.hasDriveOption) {
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                UpdateSource.entries.forEachIndexed { idx, source ->
                                    SegmentedButton(
                                        selected = state.selectedSource == source,
                                        onClick = { onEvent(UpdateEvent.SelectSource(source)) },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = idx,
                                            count = UpdateSource.entries.size,
                                        ),
                                    ) {
                                        Text(
                                            text = stringResource(
                                                if (source == UpdateSource.GITHUB) {
                                                    R.string.updates_source_github
                                                } else {
                                                    R.string.updates_source_drive
                                                },
                                            ),
                                        )
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = { onEvent(UpdateEvent.DownloadClicked) },
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(stringResource(R.string.update_download_install))
                        }
                    }
                }
            }

            is UpdateFlowPhase.Downloading -> {
                val pct = (phase.progressFraction * 100f).roundToInt()
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.update_downloading, phase.manifest.versionName),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "$pct%",
                                style = MediaFlowMonoStyle,
                            )
                        }
                        if (phase.progressFraction > 0f) {
                            LinearProgressIndicator(
                                progress = { phase.progressFraction },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        FilledTonalButton(
                            onClick = { onEvent(UpdateEvent.CancelDownloadClicked) },
                            shape = CircleShape,
                            modifier = Modifier
                                .align(Alignment.End)
                                .defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(stringResource(R.string.network_cancel))
                        }
                    }
                }
            }

            is UpdateFlowPhase.Verifying -> {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(spacing.lg),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                        Text(
                            text = stringResource(R.string.update_verifying),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }

            is UpdateFlowPhase.InstallBlocked -> {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        Text(
                            text = stringResource(R.string.update_install_blocked_title),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = stringResource(R.string.update_install_blocked_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = { onEvent(UpdateEvent.OpenInstallSettingsClicked) },
                            shape = CircleShape,
                            modifier = Modifier
                                .align(Alignment.End)
                                .defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(stringResource(R.string.action_open_settings))
                        }
                    }
                }
            }

            is UpdateFlowPhase.Ready -> {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.update_ready_title),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ) {
                                Text(
                                    text = stringResource(R.string.update_sha256_verified),
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
                                )
                            }
                        }
                        Button(
                            onClick = { onEvent(UpdateEvent.OpenInstallerClicked) },
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(stringResource(R.string.update_open_installer))
                        }
                    }
                }
            }

            is UpdateFlowPhase.Error -> {
                UpdateErrorCard(
                    error = phase.error,
                    hasDriveOption = phase.lastManifest?.hasDriveOption ?: true,
                    onEvent = onEvent,
                    onDone = onBack,
                )
            }
        }

        // Installed version summary card matching Stitch 24-update-flow (hidden on Idle to avoid duplicating the Idle card)
        if (state.phase !is UpdateFlowPhase.Idle) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.md),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.update_installed_version),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = stringResource(
                                R.string.settings_version_format,
                                state.installedVersionName,
                                state.installedVersionCode,
                            ),
                            style = MediaFlowMonoStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateErrorCard(
    error: UpdateError,
    hasDriveOption: Boolean,
    onEvent: (UpdateEvent) -> Unit,
    onDone: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    val messageRes = when (error) {
        UpdateError.NoNetwork -> R.string.update_error_no_network
        UpdateError.ManifestUnreachable -> R.string.update_error_unreachable
        UpdateError.InvalidManifest -> R.string.update_error_invalid_manifest
        UpdateError.DriveConfirmationPage -> R.string.update_error_drive_html
        UpdateError.GitHubUnavailable -> R.string.update_error_github_unavailable
        UpdateError.ChecksumMismatch -> R.string.update_error_checksum
        UpdateError.LowStorage -> R.string.update_error_low_storage
        UpdateError.InstallsNotAllowed -> R.string.update_install_blocked_body
        UpdateError.InstallerCancelled -> R.string.update_error_installer_cancelled
        UpdateError.SignatureDiffers -> R.string.update_error_signature
    }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Text(
                text = stringResource(messageRes),
                style = MaterialTheme.typography.bodyLarge,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.End),
            ) {
                when (error) {
                    UpdateError.DriveConfirmationPage -> {
                        Button(
                            onClick = { onEvent(UpdateEvent.SwitchToGitHubClicked) },
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(stringResource(R.string.update_use_github))
                        }
                    }
                    UpdateError.GitHubUnavailable -> {
                        if (hasDriveOption) {
                            FilledTonalButton(
                                onClick = { onEvent(UpdateEvent.SwitchToDriveClicked) },
                                shape = CircleShape,
                                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Text(stringResource(R.string.update_use_drive))
                            }
                        }
                        Button(
                            onClick = { onEvent(UpdateEvent.RetryClicked) },
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(stringResource(R.string.action_retry))
                        }
                    }
                    UpdateError.LowStorage,
                    UpdateError.SignatureDiffers -> {
                        Button(
                            onClick = onDone,
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(stringResource(R.string.update_done))
                        }
                    }
                    UpdateError.InstallsNotAllowed -> {
                        Button(
                            onClick = { onEvent(UpdateEvent.OpenInstallSettingsClicked) },
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(stringResource(R.string.action_open_settings))
                        }
                    }
                    UpdateError.InstallerCancelled -> {
                        TextButton(
                            onClick = onDone,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(stringResource(R.string.update_done))
                        }
                        Button(
                            onClick = { onEvent(UpdateEvent.RetryClicked) },
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(stringResource(R.string.update_try_again))
                        }
                    }
                    else -> {
                        TextButton(
                            onClick = onDone,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(stringResource(R.string.update_done))
                        }
                        Button(
                            onClick = { onEvent(UpdateEvent.RetryClicked) },
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(stringResource(R.string.action_retry))
                        }
                    }
                }
            }
        }
    }
}
