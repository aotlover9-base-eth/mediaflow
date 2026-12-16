package com.mediaflow.app.feature.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.data.files.FileOperations
import com.mediaflow.app.data.files.RenameError
import com.mediaflow.app.data.files.RenameValidation

/**
 * S18 Rename dialog showing the base name with a fixed extension suffix and live validation.
 */
@Composable
fun RenameDialog(
    currentFullName: String,
    siblingNames: Collection<String> = emptyList(),
    isNetworkSource: Boolean = false,
    onDismiss: () -> Unit,
    onConfirmRename: (newBaseName: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val (initialBase, extension) = remember(currentFullName) {
        FileOperations.splitNameAndExtension(currentFullName)
    }
    var baseName by remember(currentFullName) { mutableStateOf(initialBase) }

    val validation = remember(baseName, extension, siblingNames, currentFullName) {
        FileOperations.validateRename(
            baseName = baseName,
            extension = extension,
            siblingNames = siblingNames,
            currentFullName = currentFullName,
        )
    }
    val errorText = when (validation) {
        RenameValidation.Valid -> null
        is RenameValidation.Invalid -> when (validation.error) {
            RenameError.EMPTY -> stringResource(R.string.dialog_rename_error_empty)
            RenameError.INVALID_CHARACTER -> stringResource(R.string.dialog_rename_error_slash)
            RenameError.TOO_LONG -> stringResource(R.string.dialog_rename_error_length)
            RenameError.DUPLICATE -> stringResource(R.string.dialog_rename_error_duplicate)
        }
    }
    val isValidAndChanged = validation == RenameValidation.Valid && baseName.trim() != initialBase

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier.padding(spacing.lg),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                Text(
                    text = stringResource(R.string.dialog_rename_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    OutlinedTextField(
                        value = baseName,
                        onValueChange = { baseName = it },
                        label = { Text(text = stringResource(R.string.dialog_rename_label)) },
                        suffix = if (extension.isNotEmpty()) {
                            {
                                Text(
                                    text = extension,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            null
                        },
                        isError = errorText != null,
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = spacing.touchMin),
                    )
                    if (errorText != null) {
                        Text(
                            text = errorText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else if (isNetworkSource) {
                        Text(
                            text = stringResource(R.string.dialog_rename_network_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm, androidx.compose.ui.Alignment.End),
                ) {
                    TextButton(
                        onClick = onDismiss,
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Text(
                            text = stringResource(R.string.dialog_cancel),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    Button(
                        onClick = { onConfirmRename(baseName.trim()) },
                        enabled = isValidAndChanged,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Text(
                            text = stringResource(R.string.dialog_rename_action),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}
