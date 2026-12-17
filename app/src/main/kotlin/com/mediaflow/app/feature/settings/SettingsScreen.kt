package com.mediaflow.app.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.BrandPalette
import com.mediaflow.app.core.design.theme.ColorSource
import com.mediaflow.app.core.design.theme.LocalMediaFlowShapes
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.design.theme.MediaFlowMonoStyle
import com.mediaflow.app.core.design.theme.ThemeMode
import com.mediaflow.app.core.design.tokens.DesignTokens
import com.mediaflow.app.feature.settings.sections.AboutSettingsSection
import com.mediaflow.app.feature.settings.sections.AppearanceSettingsSection
import com.mediaflow.app.feature.settings.sections.ConnectionsSettingsSection
import com.mediaflow.app.feature.settings.sections.CornerRoundnessControllerCard
import com.mediaflow.app.feature.settings.sections.DataSettingsSection
import com.mediaflow.app.feature.settings.sections.GesturesSettingsSection
import com.mediaflow.app.feature.settings.sections.LibrarySettingsSection
import com.mediaflow.app.feature.settings.sections.NetworkSettingsSection
import com.mediaflow.app.feature.settings.sections.PlayerSettingsSection
import com.mediaflow.app.feature.settings.sections.SecuritySettingsSection
import com.mediaflow.app.feature.settings.sections.UpdatesSettingsSection

/**
 * S21 Settings overview & S22 section sub-screens route matching Stitch 21-settings-* and 22-settings-sub-screens.
 */
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onOpenPinSetup: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenAbout: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    initialSection: SettingsSection? = null,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var activeSection by rememberSaveable { mutableStateOf(initialSection) }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is SettingsEffect.ShowMessage -> onShowMessage(context.getString(effect.messageRes))
            }
        }
    }

    BackHandler(enabled = activeSection != null) {
        activeSection = null
    }

    if (activeSection != null) {
        SettingsSectionDetailScreen(
            section = activeSection!!,
            state = state,
            viewModel = viewModel,
            onBack = { activeSection = null },
            onOpenPinSetup = onOpenPinSetup,
            onOpenUpdates = onOpenUpdates,
            onOpenAbout = onOpenAbout,
            modifier = modifier,
        )
    } else {
        SettingsOverviewScreen(
            state = state,
            viewModel = viewModel,
            onBack = onBack,
            onSelectSection = { section ->
                if (section == SettingsSection.ABOUT) {
                    onOpenAbout()
                } else {
                    activeSection = section
                }
            },
            onCheckUpdates = onOpenUpdates,
            modifier = modifier,
        )
    }
}

@Composable
private fun SettingsOverviewScreen(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onSelectSection: (SettingsSection) -> Unit,
    onCheckUpdates: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val shapes = LocalMediaFlowShapes.current
    val settings = state.settings
    val paletteLabel = stringResource(
        when (settings.brandPalette) {
            BrandPalette.SUNRISE -> R.string.pref_palette_sunrise
            BrandPalette.LAGOON -> R.string.pref_palette_lagoon
            BrandPalette.BERRY -> R.string.pref_palette_berry
        },
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(spacing.screenMargin),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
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
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineMedium,
                )
            }
            Surface(
                shape = shapes.pill,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                Text(
                    text = paletteLabel,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
                )
            }
        }

        // Minimal monochrome AMOLED & Palette quick summary card
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = spacing.sm)) {
                        Text(
                            text = stringResource(R.string.pref_amoled_black),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.pref_amoled_black_desc),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(
                        checked = settings.amoledBlack,
                        enabled = settings.themeMode != ThemeMode.LIGHT,
                        onCheckedChange = viewModel::setAmoledBlack,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    val palettes = listOf(
                        Triple(BrandPalette.SUNRISE, R.string.pref_palette_sunrise, MaterialTheme.colorScheme.onSurfaceVariant),
                        Triple(BrandPalette.LAGOON, R.string.pref_palette_lagoon, DesignTokens.LagoonLight.primary),
                        Triple(BrandPalette.BERRY, R.string.pref_palette_berry, DesignTokens.BerryLight.primary),
                    )
                    palettes.forEach { (palette, labelRes, dotColor) ->
                        val selected = settings.brandPalette == palette
                        val enabled = settings.colorSource != ColorSource.WALLPAPER
                        Surface(
                            onClick = { viewModel.setBrandPalette(palette) },
                            enabled = enabled,
                            shape = shapes.pill,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            contentColor = if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            border = if (selected) {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.onPrimary)
                            } else {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = spacing.touchMin)
                                    .padding(horizontal = spacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.xs, Alignment.CenterHorizontally),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(dotColor),
                                )
                                Text(
                                    text = stringResource(labelRes),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        CornerRoundnessControllerCard(
            roundnessPercent = settings.cornerRoundness,
            onRoundnessChange = viewModel::setCornerRoundness,
        )

        // Group 1: Playback & look
        SettingsGroupHeader(stringResource(R.string.settings_group_playback_look))
        SettingsOverviewRow(
            icon = Icons.Rounded.Palette,
            title = stringResource(R.string.settings_appearance_title),
            subtitle = stringResource(R.string.settings_appearance_desc),
            iconBg = MaterialTheme.colorScheme.surfaceContainerHigh,
            iconTint = MaterialTheme.colorScheme.onSurface,
            onClick = { onSelectSection(SettingsSection.APPEARANCE) },
        )
        SettingsOverviewRow(
            icon = Icons.Rounded.PlayCircle,
            title = stringResource(R.string.settings_player_title),
            subtitle = stringResource(R.string.settings_player_desc),
            iconBg = MaterialTheme.colorScheme.surfaceContainerHigh,
            iconTint = MaterialTheme.colorScheme.onSurface,
            badgeText = if (settings.engineDefault.equals("libmpv", ignoreCase = true)) "libmpv" else "libVLC",
            onClick = { onSelectSection(SettingsSection.PLAYER) },
        )
        SettingsOverviewRow(
            icon = Icons.Rounded.TouchApp,
            title = stringResource(R.string.settings_gestures_title),
            subtitle = stringResource(R.string.settings_gestures_desc),
            iconBg = MaterialTheme.colorScheme.surfaceContainerHigh,
            iconTint = MaterialTheme.colorScheme.onSurface,
            onClick = { onSelectSection(SettingsSection.GESTURES) },
        )

        // Group 2: Library & devices
        SettingsGroupHeader(stringResource(R.string.settings_group_library_devices))
        SettingsOverviewRow(
            icon = Icons.Rounded.VideoLibrary,
            title = stringResource(R.string.settings_library_title),
            subtitle = stringResource(R.string.settings_library_desc),
            iconBg = MaterialTheme.colorScheme.surfaceContainerHigh,
            iconTint = MaterialTheme.colorScheme.onSurface,
            onClick = { onSelectSection(SettingsSection.LIBRARY) },
        )
        SettingsOverviewRow(
            icon = Icons.Rounded.Lan,
            title = stringResource(R.string.settings_network_title),
            subtitle = stringResource(R.string.settings_network_desc),
            iconBg = MaterialTheme.colorScheme.surfaceContainerHigh,
            iconTint = MaterialTheme.colorScheme.onSurface,
            onClick = { onSelectSection(SettingsSection.NETWORK) },
        )
        SettingsOverviewRow(
            icon = Icons.Rounded.Cast,
            title = stringResource(R.string.settings_connections_title),
            subtitle = stringResource(R.string.settings_connections_desc),
            iconBg = MaterialTheme.colorScheme.surfaceContainerHigh,
            iconTint = MaterialTheme.colorScheme.onSurface,
            onClick = { onSelectSection(SettingsSection.CONNECTIONS) },
        )

        // Group 3: Privacy & app
        SettingsGroupHeader(stringResource(R.string.settings_group_privacy_app))
        SettingsOverviewRow(
            icon = Icons.Rounded.Lock,
            title = stringResource(R.string.settings_security_title),
            subtitle = stringResource(R.string.settings_security_desc),
            iconBg = MaterialTheme.colorScheme.surfaceContainerHigh,
            iconTint = MaterialTheme.colorScheme.onSurface,
            badgeText = if (settings.appLockEnabled && state.hasConfiguredPin) "PIN on" else null,
            onClick = { onSelectSection(SettingsSection.SECURITY) },
        )
        SettingsOverviewRow(
            icon = Icons.Rounded.Storage,
            title = stringResource(R.string.settings_data_title),
            subtitle = stringResource(R.string.settings_data_desc),
            iconBg = MaterialTheme.colorScheme.surfaceContainerHigh,
            iconTint = MaterialTheme.colorScheme.onSurface,
            onClick = { onSelectSection(SettingsSection.DATA) },
        )
        SettingsOverviewRow(
            icon = Icons.Rounded.Info,
            title = stringResource(R.string.settings_about_title),
            subtitle = stringResource(R.string.settings_about_desc),
            iconBg = MaterialTheme.colorScheme.surfaceContainerHigh,
            iconTint = MaterialTheme.colorScheme.onSurface,
            onClick = { onSelectSection(SettingsSection.ABOUT) },
        )
        SettingsOverviewRow(
            icon = Icons.Rounded.SystemUpdate,
            title = stringResource(R.string.settings_updates_title),
            subtitle = stringResource(R.string.settings_updates_desc),
            iconBg = MaterialTheme.colorScheme.surfaceContainerHigh,
            iconTint = MaterialTheme.colorScheme.onSurface,
            badgeText = "v${state.versionName}",
            onClick = { onSelectSection(SettingsSection.UPDATES) },
        )

        // Footer: Check for updates button + version
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = spacing.md, bottom = spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            Button(
                onClick = onCheckUpdates,
                shape = CircleShape,
                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
            ) {
                Text(stringResource(R.string.settings_check_updates))
            }
            Text(
                text = stringResource(R.string.settings_version_format, state.versionName, state.versionCode),
                style = MediaFlowMonoStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(spacing.lg))
    }
}

@Composable
private fun SettingsSectionDetailScreen(
    section: SettingsSection,
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenPinSetup: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val titleRes = when (section) {
        SettingsSection.APPEARANCE -> R.string.settings_appearance_title
        SettingsSection.PLAYER -> R.string.settings_player_title
        SettingsSection.GESTURES -> R.string.settings_gestures_title
        SettingsSection.LIBRARY -> R.string.settings_library_title
        SettingsSection.NETWORK -> R.string.settings_network_title
        SettingsSection.CONNECTIONS -> R.string.settings_connections_title
        SettingsSection.SECURITY -> R.string.settings_security_title
        SettingsSection.DATA -> R.string.settings_data_title
        SettingsSection.ABOUT -> R.string.settings_about_title
        SettingsSection.UPDATES -> R.string.settings_updates_title
    }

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
                text = stringResource(titleRes),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        when (section) {
            SettingsSection.APPEARANCE -> AppearanceSettingsSection(state.settings, viewModel)
            SettingsSection.PLAYER -> PlayerSettingsSection(state.settings, viewModel)
            SettingsSection.GESTURES -> GesturesSettingsSection(state.settings, viewModel)
            SettingsSection.LIBRARY -> LibrarySettingsSection(state.settings, viewModel)
            SettingsSection.NETWORK -> NetworkSettingsSection(state.settings, viewModel)
            SettingsSection.CONNECTIONS -> ConnectionsSettingsSection(state.settings, viewModel)
            SettingsSection.SECURITY -> SecuritySettingsSection(
                settings = state.settings,
                hasConfiguredPin = state.hasConfiguredPin,
                viewModel = viewModel,
                onOpenPinSetup = onOpenPinSetup,
            )
            SettingsSection.DATA -> DataSettingsSection(viewModel)
            SettingsSection.ABOUT -> AboutSettingsSection(onOpenAbout = onOpenAbout)
            SettingsSection.UPDATES -> UpdatesSettingsSection(
                settings = state.settings,
                viewModel = viewModel,
                onCheckUpdates = onOpenUpdates,
            )
        }

        Spacer(modifier = Modifier.height(spacing.lg))
    }
}

@Composable
private fun SettingsGroupHeader(title: String) {
    val spacing = LocalMediaFlowSpacing.current
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = spacing.xs),
    )
}

@Composable
private fun SettingsOverviewRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    iconBg: Color,
    iconTint: Color,
    onClick: () -> Unit,
    badgeText: String? = null,
) {
    val spacing = LocalMediaFlowSpacing.current
    val shapes = LocalMediaFlowShapes.current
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
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(iconBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                if (badgeText != null) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = badgeText,
                            style = MediaFlowMonoStyle,
                            modifier = Modifier.padding(horizontal = spacing.sm, vertical = 2.dp),
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
