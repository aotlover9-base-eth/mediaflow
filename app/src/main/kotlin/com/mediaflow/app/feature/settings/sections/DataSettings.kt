package com.mediaflow.app.feature.settings.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.feature.settings.SettingsViewModel

private enum class DataConfirmAction {
    CLEAR_HISTORY,
    CLEAR_BOOKMARKS,
    CLEAR_CACHE,
    RESET_SETTINGS,
}

/**
 * S22 Data section covering clear history, clear bookmarks, clear thumbnail cache,
 * reset settings (all with confirmation), and copy diagnostics.
 */
@Composable
fun DataSettingsSection(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    var pendingConfirm by remember { mutableStateOf<DataConfirmAction?>(null) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        DataActionCard(
            title = stringResource(R.string.data_clear_history),
            subtitle = stringResource(R.string.data_clear_history_desc),
            onClick = { pendingConfirm = DataConfirmAction.CLEAR_HISTORY },
        )
        DataActionCard(
            title = stringResource(R.string.data_clear_bookmarks),
            subtitle = stringResource(R.string.data_clear_bookmarks_desc),
            onClick = { pendingConfirm = DataConfirmAction.CLEAR_BOOKMARKS },
        )
        DataActionCard(
            title = stringResource(R.string.data_clear_cache),
            subtitle = stringResource(R.string.data_clear_cache_desc),
            onClick = { pendingConfirm = DataConfirmAction.CLEAR_CACHE },
        )
        DataActionCard(
            title = stringResource(R.string.data_reset_settings),
            subtitle = stringResource(R.string.data_reset_settings_desc),
            destructive = true,
            onClick = { pendingConfirm = DataConfirmAction.RESET_SETTINGS },
        )

        Surface(
            onClick = viewModel::copyDiagnostics,
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = spacing.touchMin)
                    .padding(spacing.md),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.data_copy_diagnostics),
                    style = MaterialTheme.typography.titleMedium,
                )
                Icon(imageVector = Icons.Rounded.ContentCopy, contentDescription = null)
            }
        }
    }

    pendingConfirm?.let { action ->
        val isReset = action == DataConfirmAction.RESET_SETTINGS
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            title = {
                Text(
                    stringResource(
                        if (isReset) R.string.data_reset_confirm_title else R.string.data_clear_confirm_title,
                    ),
                )
            },
            text = {
                Text(
                    stringResource(
                        if (isReset) R.string.data_reset_confirm_body else R.string.data_clear_confirm_body,
                    ),
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirm = null }) {
                    Text(stringResource(R.string.network_cancel))
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (action) {
                            DataConfirmAction.CLEAR_HISTORY -> viewModel.clearHistory()
                            DataConfirmAction.CLEAR_BOOKMARKS -> viewModel.clearBookmarks()
                            DataConfirmAction.CLEAR_CACHE -> viewModel.clearThumbnailCache()
                            DataConfirmAction.RESET_SETTINGS -> viewModel.resetAllSettings()
                        }
                        pendingConfirm = null
                    },
                    colors = if (isReset) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        )
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                ) {
                    Text(stringResource(R.string.data_action_confirm))
                }
            },
        )
    }
}

@Composable
private fun DataActionCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    destructive: Boolean = false,
) {
    val spacing = LocalMediaFlowSpacing.current
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = spacing.touchMin)
                .padding(spacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = spacing.sm)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
