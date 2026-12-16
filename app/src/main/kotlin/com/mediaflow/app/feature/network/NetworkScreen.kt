package com.mediaflow.app.feature.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediaflow.app.R
import com.mediaflow.app.core.design.components.EmptyState
import com.mediaflow.app.core.design.components.ErrorPanel
import com.mediaflow.app.core.design.components.SkeletonPlaceholder
import com.mediaflow.app.core.design.components.StatusBanner
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.design.theme.MediaFlowMonoStyle
import com.mediaflow.app.data.network.LinkValidator
import com.mediaflow.app.data.network.NetworkBrowseEntry
import com.mediaflow.app.data.network.SavedLink
import com.mediaflow.app.data.network.SavedShare
import com.mediaflow.app.data.network.ShareType

/**
 * S09 Network screen route matching Stitch 09-network layout with Shares/Links tabs,
 * live share folder browsing, and Add Share / Add Link modal sheets.
 */
@Composable
fun NetworkRoute(
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenPlayer: () -> Unit = {},
    viewModel: NetworkViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LifecycleResumeEffect(viewModel) {
        viewModel.onEvent(NetworkEvent.RefreshConnectivity)
        onPauseOrDispose { }
    }

    DisposableEffect(context, viewModel) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                viewModel.onEvent(NetworkEvent.RefreshConnectivity)
            }

            override fun onLost(network: Network) {
                viewModel.onEvent(NetworkEvent.RefreshConnectivity)
            }
        }
        val registered = if (cm != null) {
            runCatching { cm.registerNetworkCallback(NetworkRequest.Builder().build(), callback) }.isSuccess
        } else {
            false
        }
        onDispose {
            if (registered) {
                runCatching { cm?.unregisterNetworkCallback(callback) }
            }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is NetworkEffect.ShowMessage -> {
                    val msg = when {
                        effect.messageRes != null && effect.argInt != null ->
                            context.getString(effect.messageRes, effect.argInt)
                        effect.messageRes != null ->
                            context.getString(effect.messageRes)
                        else -> effect.text.orEmpty()
                    }
                    if (msg.isNotBlank()) onShowMessage(msg)
                }
                NetworkEffect.OpenPlayer -> onOpenPlayer()
            }
        }
    }

    NetworkScreen(
        state = state,
        onEvent = viewModel::onEvent,
        modifier = modifier,
    )
}

@Composable
fun NetworkScreen(
    state: NetworkUiState,
    onEvent: (NetworkEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current

    BackHandler(enabled = state.activeBrowse != null) {
        onEvent(NetworkEvent.BrowseUpClicked)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = spacing.screenMargin),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = spacing.md, bottom = spacing.xs),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.nav_network),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (state.activeTab == NetworkTab.SHARES) {
                Button(
                    onClick = { onEvent(NetworkEvent.AddShareClicked) },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = spacing.md, vertical = spacing.xs),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Text(
                        text = stringResource(R.string.action_add_share),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                }
            } else {
                FilledTonalButton(
                    onClick = { onEvent(NetworkEvent.AddLinkClicked) },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = spacing.md, vertical = spacing.xs),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Text(
                        text = stringResource(R.string.action_add_link),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                }
            }
        }

        if (!state.isOnline) {
            StatusBanner(
                icon = Icons.Rounded.WifiOff,
                message = stringResource(R.string.network_offline_banner),
            )
        }

        val activeBrowse = state.activeBrowse
        if (activeBrowse != null) {
            ShareBrowserView(
                browse = activeBrowse,
                onUp = { onEvent(NetworkEvent.BrowseUpClicked) },
                onRefresh = { onEvent(NetworkEvent.RefreshBrowseClicked) },
                onEntryClick = { onEvent(NetworkEvent.OpenBrowseEntry(it)) },
                onEditShare = { onEvent(NetworkEvent.EditShareClicked(activeBrowse.share)) },
            )
        } else {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                NetworkTab.entries.forEachIndexed { index, tab ->
                    SegmentedButton(
                        selected = state.activeTab == tab,
                        onClick = { onEvent(NetworkEvent.SelectTab(tab)) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = NetworkTab.entries.size),
                    ) {
                        Text(
                            text = stringResource(
                                if (tab == NetworkTab.SHARES) R.string.network_tab_shares else R.string.network_tab_links,
                            ),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            when (state.activeTab) {
                NetworkTab.SHARES -> {
                    if (state.shares.isEmpty()) {
                        EmptyState(
                            icon = Icons.Rounded.Lan,
                            title = stringResource(R.string.network_shares_empty_title),
                            body = stringResource(R.string.network_shares_empty_body),
                            primaryLabel = stringResource(R.string.action_add_share),
                            onPrimaryClick = { onEvent(NetworkEvent.AddShareClicked) },
                            secondaryLabel = stringResource(R.string.action_add_link),
                            onSecondaryClick = { onEvent(NetworkEvent.AddLinkClicked) },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs),
                        ) {
                            items(state.shares, key = { it.id }) { share ->
                                SavedShareRow(
                                    share = share,
                                    onClick = { onEvent(NetworkEvent.OpenShare(share)) },
                                    onEdit = { onEvent(NetworkEvent.EditShareClicked(share)) },
                                    onTest = { onEvent(NetworkEvent.TestSavedShareClicked(share)) },
                                    onForgetPassword = { onEvent(NetworkEvent.ForgetSharePasswordClicked(share.id)) },
                                    onRemove = { onEvent(NetworkEvent.RemoveShareClicked(share.id)) },
                                )
                            }
                        }
                    }
                }

                NetworkTab.LINKS -> {
                    if (state.links.isEmpty()) {
                        EmptyState(
                            icon = Icons.Rounded.Link,
                            title = stringResource(R.string.network_links_empty_title),
                            body = stringResource(R.string.network_links_empty_body),
                            primaryLabel = stringResource(R.string.action_add_link),
                            onPrimaryClick = { onEvent(NetworkEvent.AddLinkClicked) },
                            secondaryLabel = stringResource(R.string.action_add_share),
                            onSecondaryClick = { onEvent(NetworkEvent.AddShareClicked) },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs),
                        ) {
                            items(state.links, key = { it.id }) { link ->
                                SavedLinkRow(
                                    link = link,
                                    onPlay = { onEvent(NetworkEvent.PlaySavedLink(link)) },
                                    onEdit = { onEvent(NetworkEvent.EditSavedLink(link)) },
                                    onRemove = { onEvent(NetworkEvent.RemoveSavedLink(link.id)) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    state.shareSheet?.let { sheetState ->
        AddShareSheet(
            state = sheetState,
            onUpdate = { transform -> onEvent(NetworkEvent.UpdateShareForm(transform)) },
            onTestConnection = { onEvent(NetworkEvent.TestShareFormClicked) },
            onSave = { onEvent(NetworkEvent.SaveShareFormClicked) },
            onDismiss = { onEvent(NetworkEvent.DismissShareSheet) },
        )
    }

    state.linkSheet?.let { sheetState ->
        AddLinkSheet(
            state = sheetState,
            globalAllowUntrustedCerts = state.globalAllowUntrustedCerts,
            onUpdate = { transform -> onEvent(NetworkEvent.UpdateLinkForm(transform)) },
            onPaste = { text -> onEvent(NetworkEvent.PasteLinkUrl(text)) },
            onSave = { onEvent(NetworkEvent.SaveLinkFormClicked) },
            onDismiss = { onEvent(NetworkEvent.DismissLinkSheet) },
        )
    }
}

@Composable
private fun ShareBrowserView(
    browse: ActiveShareBrowseState,
    onUp: () -> Unit,
    onRefresh: () -> Unit,
    onEntryClick: (NetworkBrowseEntry) -> Unit,
    onEditShare: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.sm, vertical = spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    IconButton(onClick = onUp) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = browse.share.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (browse.currentSubPath.isNotEmpty()) {
                            Text(
                                text = "/${browse.currentSubPath}",
                                style = MediaFlowMonoStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                IconButton(onClick = onRefresh) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.action_retry),
                    )
                }
            }
        }

        when {
            browse.isLoading -> {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    repeat(5) {
                        SkeletonPlaceholder(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(68.dp),
                        )
                    }
                }
            }

            browse.error != null -> {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    ErrorPanel(
                        title = browse.share.displayName,
                        message = browse.error.detail ?: stringResource(browse.error.messageRes),
                        actionLabel = stringResource(R.string.action_retry),
                        onActionClick = onRefresh,
                    )
                    FilledTonalButton(
                        onClick = onEditShare,
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Text(stringResource(R.string.action_edit_share))
                    }
                }
            }

            browse.entries.isEmpty() -> {
                EmptyState(
                    icon = Icons.Rounded.Folder,
                    title = stringResource(R.string.network_empty_folder),
                    body = browse.share.summaryAddress,
                    primaryLabel = stringResource(R.string.action_retry),
                    onPrimaryClick = onRefresh,
                )
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    items(browse.entries, key = { it.cleanUri + it.name }) { entry ->
                        Surface(
                            onClick = { onEntryClick(entry) },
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
                                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                            ) {
                                Icon(
                                    imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = if (entry.isDirectory) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.secondary
                                    },
                                )
                                Text(
                                    text = entry.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (entry.isDirectory) {
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SavedShareRow(
    share: SavedShare,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onTest: () -> Unit,
    onForgetPassword: () -> Unit,
    onRemove: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .combinedClickable(
                onClick = onClick,
                onLongClick = { menuExpanded = true },
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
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
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            if (share.shareType == ShareType.SMB) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.tertiaryContainer
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (share.shareType == ShareType.SMB) Icons.Rounded.Lan else Icons.Rounded.Dns,
                        contentDescription = null,
                        tint = if (share.shareType == ShareType.SMB) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        },
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = share.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = share.summaryAddress,
                        style = MediaFlowMonoStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_options),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.network_action_edit)) },
                        onClick = {
                            menuExpanded = false
                            onEdit()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.network_action_test)) },
                        onClick = {
                            menuExpanded = false
                            onTest()
                        },
                    )
                    if (share.hasSavedPassword) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.network_action_forget_password)) },
                            onClick = {
                                menuExpanded = false
                                onForgetPassword()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.network_action_remove)) },
                        onClick = {
                            menuExpanded = false
                            onRemove()
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SavedLinkRow(
    link: SavedLink,
    onPlay: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .combinedClickable(
                onClick = onPlay,
                onLongClick = { menuExpanded = true },
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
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
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = link.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Text(
                                text = link.kind.name,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = spacing.sm, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = LinkValidator.redactCredentials(link.url),
                        style = MediaFlowMonoStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_options),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.network_action_edit)) },
                        onClick = {
                            menuExpanded = false
                            onEdit()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.network_action_remove)) },
                        onClick = {
                            menuExpanded = false
                            onRemove()
                        },
                    )
                }
            }
        }
    }
}
