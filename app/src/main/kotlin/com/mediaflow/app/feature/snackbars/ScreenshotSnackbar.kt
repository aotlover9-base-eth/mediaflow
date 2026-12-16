package com.mediaflow.app.feature.snackbars

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.feature.player.ScreenshotSnackbarState

/**
 * S20 Screenshot snackbar matching Stitch 20-screenshot-snackbar.html:
 * Saved (Open + Share, plus "Saved as SDR" for HDR sources) or Error (Retry).
 */
@Composable
fun ScreenshotSnackbar(
    state: ScreenshotSnackbarState,
    onOpen: (Uri) -> Unit,
    onShare: (Uri) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current

    AnimatedVisibility(
        visible = state != ScreenshotSnackbarState.Hidden,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        when (state) {
            ScreenshotSnackbarState.Hidden -> Unit
            is ScreenshotSnackbarState.Saved -> {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.md),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = spacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(spacing.xxl)
                                        .clip(MaterialTheme.shapes.small)
                                        .background(
                                            Brush.linearGradient(
                                                colors = listOf(
                                                    MaterialTheme.colorScheme.primaryContainer,
                                                    MaterialTheme.colorScheme.tertiaryContainer,
                                                ),
                                            ),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PhotoCamera,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                                Column {
                                    Text(
                                        text = stringResource(R.string.screenshot_saved),
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (state.savedAsSdr) {
                                        Text(
                                            text = stringResource(R.string.screenshot_saved_as_sdr),
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }

                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_close),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.xs, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = { onOpen(state.uri) },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = spacing.md, vertical = spacing.xs),
                                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Text(text = stringResource(R.string.screenshot_open), maxLines = 1, softWrap = false)
                            }
                            FilledTonalButton(
                                onClick = { onShare(state.uri) },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = spacing.md, vertical = spacing.xs),
                                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Text(text = stringResource(R.string.screenshot_share), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            is ScreenshotSnackbarState.Error -> {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.md),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                            )
                            Text(
                                text = stringResource(
                                    if (state.isStorageFull) {
                                        R.string.screenshot_error_storage_full
                                    } else {
                                        R.string.screenshot_error_generic
                                    },
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!state.isStorageFull) {
                                Button(
                                    onClick = onRetry,
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError,
                                    ),
                                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                                ) {
                                    Text(text = stringResource(R.string.action_retry))
                                }
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_close),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
