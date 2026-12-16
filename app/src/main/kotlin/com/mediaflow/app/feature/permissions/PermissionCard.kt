package com.mediaflow.app.feature.permissions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.permissions.MediaPermissionState

/**
 * S03 permission state card matching Stitch 03-permission-states.html for Limited, Denied,
 * and Permanently Denied states. Granted renders nothing.
 */
@Composable
fun MediaPermissionBanner(
    state: MediaPermissionState,
    onRequestPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state == MediaPermissionState.GRANTED) return

    val spacing = LocalMediaFlowSpacing.current
    val isBlocked = state == MediaPermissionState.PERMANENTLY_DENIED
    val isLimited = state == MediaPermissionState.LIMITED

    val containerColor = when {
        isBlocked -> MaterialTheme.colorScheme.errorContainer
        isLimited -> MaterialTheme.colorScheme.surfaceContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (isBlocked) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val badgeContainer = when {
        isBlocked -> MaterialTheme.colorScheme.surfaceContainerLowest
        isLimited -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val badgeIconTint = when {
        isBlocked -> MaterialTheme.colorScheme.error
        isLimited -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    val icon = when {
        isBlocked -> Icons.Rounded.Settings
        isLimited -> Icons.Rounded.PhotoLibrary
        else -> Icons.Rounded.FolderOff
    }

    val title = stringResource(
        when (state) {
            MediaPermissionState.LIMITED -> R.string.perm_limited_title
            MediaPermissionState.DENIED -> R.string.perm_denied_title
            MediaPermissionState.PERMANENTLY_DENIED -> R.string.perm_blocked_title
            MediaPermissionState.GRANTED -> R.string.perm_limited_title
        },
    )
    val body = stringResource(
        when (state) {
            MediaPermissionState.LIMITED -> R.string.perm_limited_body
            MediaPermissionState.DENIED -> R.string.perm_denied_body
            MediaPermissionState.PERMANENTLY_DENIED -> R.string.perm_blocked_body
            MediaPermissionState.GRANTED -> R.string.perm_limited_body
        },
    )
    val actionLabel = stringResource(
        when (state) {
            MediaPermissionState.LIMITED -> R.string.perm_limited_action
            MediaPermissionState.DENIED -> R.string.perm_denied_action
            MediaPermissionState.PERMANENTLY_DENIED -> R.string.perm_blocked_action
            MediaPermissionState.GRANTED -> R.string.perm_limited_action
        },
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Column(
            modifier = Modifier.padding(spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(badgeContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = badgeIconTint,
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isBlocked) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Button(
                    onClick = if (isBlocked) onOpenAppSettings else onRequestPermissions,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = when {
                            isBlocked -> MaterialTheme.colorScheme.error
                            isLimited -> MaterialTheme.colorScheme.secondary
                            else -> MaterialTheme.colorScheme.primary
                        },
                        contentColor = when {
                            isBlocked -> MaterialTheme.colorScheme.onError
                            isLimited -> MaterialTheme.colorScheme.onSecondary
                            else -> MaterialTheme.colorScheme.onPrimary
                        },
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}
