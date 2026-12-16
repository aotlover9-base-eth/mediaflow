package com.mediaflow.app.feature.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing

/**
 * S10 Player top bar matching Stitch 10-player exports:
 * Back, title + video metadata subtitle, orientation cycle, Cast, PiP, and full More menu.
 */
@Composable
fun PlayerTopBar(
    title: String,
    subtitle: String,
    sessionOrientation: SessionOrientation,
    isFavorite: Boolean,
    isNetworkLink: Boolean,
    hasMarkers: Boolean,
    supportsSnapshot: Boolean,
    onBack: () -> Unit,
    onCycleOrientation: () -> Unit,
    onCast: () -> Unit,
    onPip: () -> Unit,
    onOpenInfo: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onAddBookmark: () -> Unit,
    onOpenChapters: () -> Unit,
    onScreenshot: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onMarkIntroStart: () -> Unit,
    onMarkIntroEnd: () -> Unit,
    onMarkCreditsStart: () -> Unit,
    onClearMarkers: () -> Unit,
    onShare: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSaveToNetwork: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    var menuExpanded by remember { mutableStateOf(false) }
    val isNarrowPortrait = LocalConfiguration.current.screenWidthDp < 480

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.sm, vertical = spacing.xs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            IconButton(
                onClick = onBack,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = Color.White.copy(alpha = 0.14f),
                    contentColor = Color.White,
                ),
                modifier = Modifier.defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isNarrowPortrait) 0.dp else spacing.xs),
        ) {
            val orientationDesc = when (sessionOrientation) {
                SessionOrientation.AUTO -> stringResource(R.string.player_orientation_auto)
                SessionOrientation.PORTRAIT -> stringResource(R.string.player_orientation_portrait)
                SessionOrientation.LANDSCAPE -> stringResource(R.string.player_orientation_landscape)
            }
            if (!isNarrowPortrait) {
                IconButton(
                    onClick = onCycleOrientation,
                    colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White),
                    modifier = Modifier.defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ScreenRotation,
                        contentDescription = "${stringResource(R.string.player_orientation)}: $orientationDesc",
                        tint = if (sessionOrientation != SessionOrientation.AUTO) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.White
                        },
                    )
                }
            }
            IconButton(
                onClick = onCast,
                colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White),
                modifier = Modifier.defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Cast,
                    contentDescription = stringResource(R.string.player_cast),
                )
            }
            IconButton(
                onClick = onPip,
                colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White),
                modifier = Modifier.defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PictureInPictureAlt,
                    contentDescription = stringResource(R.string.player_pip),
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White),
                    modifier = Modifier.defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_options),
                    )
                }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        if (isNarrowPortrait) {
                            PlayerMenuItem(
                                icon = Icons.Rounded.ScreenRotation,
                                label = "${stringResource(R.string.player_orientation)}: $orientationDesc",
                                onClick = {
                                    menuExpanded = false
                                    onCycleOrientation()
                                },
                            )
                        }
                        PlayerMenuItem(
                            icon = Icons.Rounded.Info,
                            label = stringResource(R.string.player_info),
                            onClick = {
                                menuExpanded = false
                                onOpenInfo()
                            },
                        )
                        PlayerMenuItem(
                            icon = Icons.AutoMirrored.Rounded.MenuBook,
                            label = stringResource(R.string.player_chapters),
                            onClick = {
                                menuExpanded = false
                                onOpenChapters()
                            },
                        )
                        PlayerMenuItem(
                            icon = Icons.Rounded.Bookmarks,
                            label = stringResource(R.string.player_bookmarks),
                            onClick = {
                                menuExpanded = false
                                onOpenBookmarks()
                            },
                        )
                        PlayerMenuItem(
                            icon = Icons.Rounded.BookmarkAdd,
                            label = stringResource(R.string.player_add_bookmark),
                            onClick = {
                                menuExpanded = false
                                onAddBookmark()
                            },
                        )
                        PlayerMenuItem(
                            icon = Icons.Rounded.PhotoCamera,
                            label = stringResource(R.string.player_screenshot),
                            enabled = supportsSnapshot,
                            onClick = {
                                menuExpanded = false
                                onScreenshot()
                            },
                        )
                        PlayerMenuItem(
                            icon = Icons.Rounded.Bedtime,
                            label = stringResource(R.string.player_sleep_timer),
                            onClick = {
                                menuExpanded = false
                                onOpenSleepTimer()
                            },
                        )
                        HorizontalDivider()
                        PlayerMenuItem(
                            icon = Icons.Rounded.Flag,
                            label = stringResource(R.string.player_mark_intro_start),
                            onClick = {
                                menuExpanded = false
                                onMarkIntroStart()
                            },
                        )
                        PlayerMenuItem(
                            icon = Icons.Rounded.Flag,
                            label = stringResource(R.string.player_mark_intro_end),
                            onClick = {
                                menuExpanded = false
                                onMarkIntroEnd()
                            },
                        )
                        PlayerMenuItem(
                            icon = Icons.Rounded.Flag,
                            label = stringResource(R.string.player_mark_credits_start),
                            onClick = {
                                menuExpanded = false
                                onMarkCreditsStart()
                            },
                        )
                        if (hasMarkers) {
                            PlayerMenuItem(
                                icon = Icons.Rounded.ClearAll,
                                label = stringResource(R.string.player_clear_markers),
                                onClick = {
                                    menuExpanded = false
                                    onClearMarkers()
                                },
                            )
                        }
                        HorizontalDivider()
                        PlayerMenuItem(
                            icon = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            label = stringResource(
                                if (isFavorite) R.string.player_unfavorite else R.string.player_favorite,
                            ),
                            onClick = {
                                menuExpanded = false
                                onToggleFavorite()
                            },
                        )
                        PlayerMenuItem(
                            icon = Icons.Rounded.Share,
                            label = stringResource(R.string.player_share),
                            onClick = {
                                menuExpanded = false
                                onShare()
                            },
                        )
                        if (isNetworkLink) {
                            PlayerMenuItem(
                                icon = Icons.Rounded.Save,
                                label = stringResource(R.string.player_save_to_network),
                                onClick = {
                                    menuExpanded = false
                                    onSaveToNetwork()
                                },
                            )
                        }
                    }
                }
            }
        }
    }

@Composable
private fun PlayerMenuItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    DropdownMenuItem(
        text = { Text(text = label) },
        leadingIcon = { Icon(imageVector = icon, contentDescription = null) },
        enabled = enabled,
        onClick = onClick,
    )
}
