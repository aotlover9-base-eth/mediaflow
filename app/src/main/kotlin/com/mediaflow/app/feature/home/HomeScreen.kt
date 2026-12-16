package com.mediaflow.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediaflow.app.R
import com.mediaflow.app.core.design.components.EmptyState
import com.mediaflow.app.core.design.components.SkeletonPlaceholder
import com.mediaflow.app.core.design.components.StatusBanner
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing

/**
 * S04 Home screen route matching Stitch 04-home header and empty/loading states.
 */
@Composable
fun HomeRoute(
    onNavigateToVideosSearch: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                HomeEffect.NavigateToVideosSearch -> onNavigateToVideosSearch()
                is HomeEffect.ShowMessage -> onShowMessage(context.getString(effect.messageRes))
            }
        }
    }

    HomeScreen(
        state = state,
        onEvent = viewModel::onEvent,
        modifier = modifier,
    )
}

@Composable
fun HomeScreen(
    state: HomeUiState,
    onEvent: (HomeEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = spacing.lg),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = spacing.screenMargin,
                    end = spacing.screenMargin,
                    top = spacing.md,
                    bottom = spacing.sm,
                ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.cd_app_logo),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onEvent(HomeEvent.SearchClicked) },
                    modifier = Modifier.defaultMinSize(
                        minWidth = spacing.touchMin,
                        minHeight = spacing.touchMin,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = stringResource(R.string.cd_search),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(
                    onClick = { onEvent(HomeEvent.SettingsClicked) },
                    modifier = Modifier.defaultMinSize(
                        minWidth = spacing.touchMin,
                        minHeight = spacing.touchMin,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.cd_settings),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        if (state.isOffline) {
            StatusBanner(
                icon = Icons.Rounded.CloudOff,
                message = stringResource(R.string.home_banner_offline),
                modifier = Modifier.padding(
                    horizontal = spacing.screenMargin,
                    vertical = spacing.sm,
                ),
            )
        }

        when {
            state.isLoading -> {
                Column(
                    modifier = Modifier.padding(horizontal = spacing.screenMargin),
                    verticalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    SkeletonPlaceholder(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        SkeletonPlaceholder(
                            modifier = Modifier
                                .weight(1f)
                                .height(128.dp),
                        )
                        SkeletonPlaceholder(
                            modifier = Modifier
                                .weight(1f)
                                .height(128.dp),
                        )
                    }
                }
            }

            !state.hasMedia -> {
                EmptyState(
                    icon = Icons.Rounded.VideoLibrary,
                    title = stringResource(R.string.home_empty_title),
                    body = stringResource(R.string.home_empty_body),
                    primaryLabel = stringResource(R.string.action_scan_again),
                    onPrimaryClick = { onEvent(HomeEvent.ScanAgainClicked) },
                    secondaryLabel = stringResource(R.string.action_add_folder),
                    onSecondaryClick = { onEvent(HomeEvent.AddFolderClicked) },
                )
            }
        }
    }
}
