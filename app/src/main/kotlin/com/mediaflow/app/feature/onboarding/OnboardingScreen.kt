package com.mediaflow.app.feature.onboarding

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PermMedia
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.BrandPalette
import com.mediaflow.app.core.design.theme.ColorSource
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.design.theme.ThemeMode
import com.mediaflow.app.core.design.tokens.DesignTokens
import com.mediaflow.app.core.permissions.PermissionHelper
import com.mediaflow.app.data.prefs.PlayerStyle

/**
 * S02 Onboarding screen matching Stitch 02-onboarding.html with Welcome, Media Access,
 * and Look (theme, color source, palette, player style) pages.
 */
@Composable
fun OnboardingRoute(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        val permState = PermissionHelper.evaluateMediaPermission(context)
        viewModel.onEvent(OnboardingEvent.MediaPermissionResult(PermissionHelper.canScanVideos(permState)))
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                OnboardingEffect.RequestMediaPermission ->
                    permissionLauncher.launch(PermissionHelper.requiredMediaPermissions())
                OnboardingEffect.Completed -> onFinished()
            }
        }
    }

    OnboardingScreen(
        state = state,
        onEvent = viewModel::onEvent,
        modifier = modifier,
    )
}

@Composable
fun OnboardingScreen(
    state: OnboardingUiState,
    onEvent: (OnboardingEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(spacing.screenMargin),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Header: progress dots + Skip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(OnboardingViewModel.PAGE_COUNT) { index ->
                    val active = index == state.currentPage
                    Box(
                        modifier = Modifier
                            .height(10.dp)
                            .width(if (active) 32.dp else 10.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                            )
                            .clickable { onEvent(OnboardingEvent.GoToPage(index)) },
                    )
                }
            }

            TextButton(
                onClick = { onEvent(OnboardingEvent.SkipClicked) },
                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
            ) {
                Text(
                    text = stringResource(R.string.onboarding_skip),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Page content
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = if (state.currentPage == OnboardingViewModel.LAST_PAGE) {
                Arrangement.Top
            } else {
                Arrangement.Center
            },
        ) {
            when (state.currentPage) {
                0 -> OnboardingWelcomePage()
                1 -> OnboardingAccessPage(
                    granted = state.mediaAccessGranted,
                    onAllowAccess = { onEvent(OnboardingEvent.AllowAccessClicked) },
                    onContinueWithout = { onEvent(OnboardingEvent.ContinueWithoutAccessClicked) },
                )
                else -> OnboardingLookPage(
                    state = state,
                    onSelectTheme = { onEvent(OnboardingEvent.SelectThemeMode(it)) },
                    onSelectColorSource = { onEvent(OnboardingEvent.SelectColorSource(it)) },
                    onSelectPalette = { onEvent(OnboardingEvent.SelectPalette(it)) },
                    onSelectPlayerStyle = { onEvent(OnboardingEvent.SelectPlayerStyle(it)) },
                )
            }
        }

        // Footer: Back (hidden on page 1) + Next / Get started
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = spacing.sm),
            horizontalArrangement = if (state.currentPage > 0) Arrangement.SpaceBetween else Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.currentPage > 0) {
                FilledTonalButton(
                    onClick = { onEvent(OnboardingEvent.BackClicked) },
                    shape = CircleShape,
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Text(stringResource(R.string.onboarding_back))
                }
            }

            Button(
                onClick = { onEvent(OnboardingEvent.NextClicked) },
                shape = CircleShape,
                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
            ) {
                Text(
                    text = stringResource(
                        if (state.currentPage == OnboardingViewModel.LAST_PAGE) {
                            R.string.onboarding_get_started
                        } else {
                            R.string.onboarding_next
                        },
                    ),
                )
            }
        }
    }
}

@Composable
private fun OnboardingWelcomePage() {
    val spacing = LocalMediaFlowSpacing.current
    Column(verticalArrangement = Arrangement.spacedBy(spacing.lg)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(spacing.lg),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = (-24).dp, y = (-24).dp)
                    .size(112.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 16.dp, y = 24.dp)
                    .size(144.dp)
                    .rotate(12f)
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.8f)),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Box(
                    modifier = Modifier
                        .size(112.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(56.dp),
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_badge_hdr),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Text(
                text = stringResource(R.string.onboarding_welcome_title),
                style = MaterialTheme.typography.displayLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.onboarding_welcome_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OnboardingAccessPage(
    granted: Boolean,
    onAllowAccess: () -> Unit,
    onContinueWithout: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    Column(verticalArrangement = Arrangement.spacedBy(spacing.lg)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .padding(spacing.lg),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 16.dp, y = (-16).dp)
                    .size(112.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = (-24).dp, y = 24.dp)
                    .size(128.dp)
                    .rotate(-12f)
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Box(
                    modifier = Modifier
                        .size(112.dp)
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PermMedia,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(52.dp),
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_badge_local),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Text(
                text = stringResource(R.string.onboarding_access_title),
                style = MaterialTheme.typography.displayLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.onboarding_access_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Button(
                onClick = onAllowAccess,
                enabled = !granted,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = spacing.touchMin),
            ) {
                Text(
                    text = stringResource(
                        if (granted) R.string.onboarding_access_granted else R.string.onboarding_allow_access,
                    ),
                )
            }
            TextButton(
                onClick = onContinueWithout,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = spacing.touchMin),
            ) {
                Text(stringResource(R.string.onboarding_continue_without))
            }
        }
    }
}

@Composable
private fun OnboardingLookPage(
    state: OnboardingUiState,
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectColorSource: (ColorSource) -> Unit,
    onSelectPalette: (BrandPalette) -> Unit,
    onSelectPlayerStyle: (PlayerStyle) -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text(
                text = stringResource(R.string.onboarding_look_title),
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.onboarding_look_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Text(
            text = stringResource(R.string.onboarding_theme_mode),
            style = MaterialTheme.typography.titleSmall,
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val themes = listOf(
                ThemeMode.SYSTEM to R.string.pref_theme_system,
                ThemeMode.LIGHT to R.string.pref_theme_light,
                ThemeMode.DARK to R.string.pref_theme_dark,
            )
            themes.forEachIndexed { idx, (mode, labelRes) ->
                SegmentedButton(
                    selected = state.themeMode == mode,
                    onClick = { onSelectTheme(mode) },
                    shape = SegmentedButtonDefaults.itemShape(idx, themes.size),
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Text(
            text = stringResource(R.string.onboarding_color_source),
            style = MaterialTheme.typography.titleSmall,
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val sources = listOf(
                ColorSource.WALLPAPER to R.string.pref_color_wallpaper,
                ColorSource.BRAND to R.string.pref_color_brand,
                ColorSource.BOTH to R.string.pref_color_both,
            )
            sources.forEachIndexed { idx, (src, labelRes) ->
                SegmentedButton(
                    selected = state.colorSource == src,
                    onClick = { onSelectColorSource(src) },
                    shape = SegmentedButtonDefaults.itemShape(idx, sources.size),
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Text(
            text = stringResource(R.string.onboarding_palette),
            style = MaterialTheme.typography.titleSmall,
        )
        val paletteEnabled = state.colorSource != ColorSource.WALLPAPER
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            val palettes = listOf(
                Triple(BrandPalette.SUNRISE, R.string.pref_palette_sunrise, DesignTokens.SunriseLight.primary to DesignTokens.SunriseLight.primaryContainer),
                Triple(BrandPalette.LAGOON, R.string.pref_palette_lagoon, DesignTokens.LagoonLight.primary to DesignTokens.LagoonLight.primaryContainer),
                Triple(BrandPalette.BERRY, R.string.pref_palette_berry, DesignTokens.BerryLight.primary to DesignTokens.BerryLight.primaryContainer),
            )
            palettes.forEach { (palette, labelRes, colors) ->
                val selected = state.brandPalette == palette
                Surface(
                    onClick = { onSelectPalette(palette) },
                    enabled = paletteEnabled,
                    shape = MaterialTheme.shapes.large,
                    color = if (selected) {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = if (selected) {
                        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                    } else {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .alpha(if (paletteEnabled) 1f else 0.45f),
                ) {
                    Column(
                        modifier = Modifier.padding(spacing.md),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(colors.second),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(colors.first),
                            )
                        }
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (!paletteEnabled) {
            Text(
                text = stringResource(R.string.pref_palette_disabled_reason),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Text(
            text = stringResource(R.string.onboarding_player_style),
            style = MaterialTheme.typography.titleSmall,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            val styles = listOf(
                Triple(PlayerStyle.IMMERSIVE, R.string.onboarding_style_immersive, R.string.onboarding_style_immersive_desc),
                Triple(PlayerStyle.MINI_PLAYER, R.string.onboarding_style_mini, R.string.onboarding_style_mini_desc),
            )
            styles.forEach { (style, titleRes, descRes) ->
                val selected = state.playerStyle == style
                Surface(
                    onClick = { onSelectPlayerStyle(style) },
                    shape = MaterialTheme.shapes.large,
                    color = if (selected) {
                        MaterialTheme.colorScheme.surfaceContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                    modifier = Modifier.weight(1f),
                ) {
                    Column(
                        modifier = Modifier.padding(spacing.md),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        Text(
                            text = stringResource(titleRes),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = stringResource(descRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(spacing.xs))
    }
}
