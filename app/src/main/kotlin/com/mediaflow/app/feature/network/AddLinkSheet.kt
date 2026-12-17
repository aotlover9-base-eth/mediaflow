package com.mediaflow.app.feature.network

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowShapes
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.data.network.LinkValidationError

/**
 * S09 Modal sheet for adding or editing a direct HTTP, HLS, or DASH stream link.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddLinkSheet(
    state: LinkFormState,
    globalAllowUntrustedCerts: Boolean,
    onUpdate: ((LinkFormState) -> LinkFormState) -> Unit,
    onPaste: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    val shapes = LocalMediaFlowShapes.current
    val context = LocalContext.current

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
                    if (state.editingId > 0L) R.string.network_edit_link_title else R.string.network_add_link_title,
                ),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = state.url,
                    onValueChange = { value -> onUpdate { it.copy(url = value) } },
                    label = { Text(stringResource(R.string.network_link_url)) },
                    placeholder = { Text(stringResource(R.string.network_link_url_hint)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (text.isNotEmpty()) onPaste(text)
                    },
                    shape = CircleShape,
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Text(
                        text = stringResource(R.string.network_link_paste),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }

            state.detectedKind?.let { kind ->
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Text(
                        text = stringResource(R.string.network_link_kind_detected, kind.label),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
                    )
                }
            }

            OutlinedTextField(
                value = state.displayName,
                onValueChange = { value -> onUpdate { it.copy(displayName = value) } },
                label = { Text(stringResource(R.string.network_link_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                text = stringResource(R.string.network_link_no_login_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Surface(
                shape = MaterialTheme.shapes.medium,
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
                    Column(modifier = Modifier.weight(1f).padding(end = spacing.sm)) {
                        Text(
                            text = stringResource(R.string.network_link_allow_untrusted),
                            style = MaterialTheme.typography.titleSmall,
                            color = if (globalAllowUntrustedCerts) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Text(
                            text = stringResource(R.string.network_link_untrusted_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.allowUntrustedCert && globalAllowUntrustedCerts,
                        onCheckedChange = { checked ->
                            onUpdate { it.copy(allowUntrustedCert = checked) }
                        },
                        enabled = globalAllowUntrustedCerts,
                    )
                }
            }

            state.validationError?.let { err ->
                val messageRes = when (err) {
                    LinkValidationError.EMPTY,
                    LinkValidationError.INVALID_SCHEME -> R.string.network_link_invalid_scheme
                    LinkValidationError.MISSING_HOST -> R.string.network_link_invalid_host
                    LinkValidationError.CONTAINS_SPACES -> R.string.network_link_invalid_spaces
                    LinkValidationError.TOO_LONG -> R.string.network_link_invalid_length
                    LinkValidationError.EMBEDDED_CREDENTIALS -> R.string.network_link_401_403
                }
                Text(
                    text = stringResource(messageRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            state.submitError?.let { err ->
                Text(
                    text = err.detail ?: stringResource(err.messageRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = spacing.xs, bottom = spacing.md),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.End),
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Text(stringResource(R.string.network_cancel))
                }
                Button(
                    onClick = onSave,
                    shape = CircleShape,
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Text(stringResource(R.string.network_save))
                }
            }
        }
    }
}
