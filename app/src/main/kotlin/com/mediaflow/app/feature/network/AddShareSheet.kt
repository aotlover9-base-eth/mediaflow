package com.mediaflow.app.feature.network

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowShapes
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.data.network.ShareType
import com.mediaflow.app.data.network.ShareValidationError

/**
 * S09 Modal sheet for adding or editing an SMB or NFS home-network share.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddShareSheet(
    state: ShareFormState,
    onUpdate: ((ShareFormState) -> ShareFormState) -> Unit,
    onTestConnection: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    val shapes = LocalMediaFlowShapes.current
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
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Text(
                text = stringResource(
                    if (state.editingId > 0L) R.string.network_edit_share_title else R.string.network_add_share_title,
                ),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ShareType.entries.forEachIndexed { index, type ->
                    SegmentedButton(
                        selected = state.shareType == type,
                        onClick = { onUpdate { it.copy(shareType = type) } },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = ShareType.entries.size),
                    ) {
                        Text(
                            text = stringResource(
                                if (type == ShareType.SMB) R.string.network_share_type_smb else R.string.network_share_type_nfs,
                            ),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            OutlinedTextField(
                value = state.host,
                onValueChange = { value -> onUpdate { it.copy(host = value) } },
                label = { Text(stringResource(R.string.network_share_host)) },
                placeholder = { Text(stringResource(R.string.network_share_host_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                OutlinedTextField(
                    value = state.portText,
                    onValueChange = { value -> onUpdate { it.copy(portText = value.filter { ch -> ch.isDigit() }) } },
                    label = { Text(stringResource(R.string.network_share_port)) },
                    placeholder = { Text(state.shareType.defaultPort.toString()) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(0.4f),
                )
                OutlinedTextField(
                    value = state.sharePath,
                    onValueChange = { value -> onUpdate { it.copy(sharePath = value) } },
                    label = { Text(stringResource(R.string.network_share_path)) },
                    placeholder = { Text(stringResource(R.string.network_share_path_hint)) },
                    singleLine = true,
                    modifier = Modifier.weight(0.6f),
                )
            }

            OutlinedTextField(
                value = state.username,
                onValueChange = { value -> onUpdate { it.copy(username = value) } },
                label = { Text(stringResource(R.string.network_share_username)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = state.password,
                    onValueChange = { value -> onUpdate { it.copy(password = value) } },
                    label = { Text(stringResource(R.string.network_share_password)) },
                    singleLine = true,
                    visualTransformation = if (state.passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = { onUpdate { it.copy(passwordVisible = !it.passwordVisible) } },
                    shape = CircleShape,
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Text(
                        text = stringResource(
                            if (state.passwordVisible) R.string.network_hide_password else R.string.network_show_password,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }

            Text(
                text = stringResource(R.string.network_share_guest_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
                value = state.displayName,
                onValueChange = { value -> onUpdate { it.copy(displayName = value) } },
                label = { Text(stringResource(R.string.network_share_display_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            state.validationError?.let { err ->
                val messageRes = when (err) {
                    ShareValidationError.EMPTY_HOST,
                    ShareValidationError.INVALID_HOST_SCHEME -> R.string.network_share_host_required
                    ShareValidationError.INVALID_PORT -> R.string.network_share_port_invalid
                    ShareValidationError.EMPTY_PATH -> R.string.network_share_path_required
                    ShareValidationError.NFS_PATH_MUST_START_WITH_SLASH -> R.string.network_share_nfs_slash
                }
                Text(
                    text = stringResource(messageRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            state.testItemCount?.let { count ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.network_test_connected, count),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(spacing.md),
                    )
                }
            }

            state.testError?.let { err ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = err.detail ?: stringResource(err.messageRes),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(spacing.md),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = spacing.xs, bottom = spacing.md),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Text(stringResource(R.string.network_cancel))
                }
                FilledTonalButton(
                    onClick = onTestConnection,
                    enabled = !state.isTesting,
                    shape = CircleShape,
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    if (state.isTesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(stringResource(R.string.network_test_connection))
                    }
                }
                Button(
                    onClick = onSave,
                    enabled = !state.isTesting,
                    shape = CircleShape,
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Text(stringResource(R.string.network_save))
                }
            }
        }
    }
}
