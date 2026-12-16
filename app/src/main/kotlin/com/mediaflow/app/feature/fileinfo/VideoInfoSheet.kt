package com.mediaflow.app.feature.fileinfo

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediaflow.app.R
import com.mediaflow.app.core.common.Formatters
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.data.files.ColorMatrixOverride
import com.mediaflow.app.data.files.VideoFileInfo
import com.mediaflow.app.feature.dialogs.DeleteConfirmDialog
import com.mediaflow.app.feature.dialogs.RenameDialog

/**
 * S15 Video info modal bottom sheet matching Stitch 15-video-info-sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoInfoSheet(
    mediaId: String,
    onDismiss: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    fallbackUri: String? = null,
    fallbackTitle: String? = null,
    fallbackMime: String? = null,
    liveAudioTracks: List<String> = emptyList(),
    liveSubtitleTracks: List<String> = emptyList(),
    liveChapterCount: Int? = null,
    onColorMatrixOverrideChanged: (ColorMatrixOverride) -> Unit = {},
    onDeleted: () -> Unit = onDismiss,
    viewModel: FileInfoViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val intentSenderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onPermissionResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(mediaId, fallbackUri, fallbackTitle) {
        viewModel.load(
            mediaId = mediaId,
            fallbackUri = fallbackUri,
            fallbackTitle = fallbackTitle,
            fallbackMime = fallbackMime,
            liveAudioTracks = liveAudioTracks,
            liveSubtitleTracks = liveSubtitleTracks,
            liveChapterCount = liveChapterCount,
        )
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is FileInfoEffect.CopyToClipboard -> {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("path", effect.text))
                }
                is FileInfoEffect.LaunchShare -> {
                    context.startActivity(Intent.createChooser(effect.intent, null))
                }
                is FileInfoEffect.LaunchIntentSender -> {
                    intentSenderLauncher.launch(IntentSenderRequest.Builder(effect.intentSender).build())
                }
                is FileInfoEffect.ShowMessage -> onShowMessage(context.getString(effect.messageRes))
                FileInfoEffect.DeletedAndClose -> onDeleted()
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier,
    ) {
        VideoInfoSheetContent(
            state = state,
            onCopyPath = viewModel::copyPath,
            onSelectColorMatrix = { override ->
                viewModel.selectColorMatrixOverride(override)
                onColorMatrixOverrideChanged(override)
            },
            onRenameClick = viewModel::openRenameDialog,
            onShareClick = viewModel::share,
            onDeleteClick = viewModel::openDeleteDialog,
        )
    }

    val currentInfo = state.info
    if (state.showRenameDialog && currentInfo != null) {
        RenameDialog(
            currentFullName = currentInfo.displayName,
            isNetworkSource = currentInfo.isNetwork,
            onDismiss = viewModel::dismissRenameDialog,
            onConfirmRename = viewModel::confirmRename,
        )
    }

    if (state.showDeleteDialog && currentInfo != null) {
        DeleteConfirmDialog(
            itemCount = 1,
            onDismiss = viewModel::dismissDeleteDialog,
            onConfirmDelete = viewModel::confirmDelete,
        )
    }
}

@Composable
private fun VideoInfoSheetContent(
    state: FileInfoUiState,
    onCopyPath: () -> Unit,
    onSelectColorMatrix: (ColorMatrixOverride) -> Unit,
    onRenameClick: () -> Unit,
    onShareClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    val notAvailable = stringResource(R.string.fileinfo_not_available)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = spacing.sm)
            .padding(bottom = spacing.xl),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.fileinfo_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            FilledTonalButton(
                onClick = onCopyPath,
                enabled = state.info != null,
                shape = CircleShape,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                )
                Spacer(modifier = Modifier.width(spacing.xs))
                Text(
                    text = stringResource(R.string.fileinfo_copy_path),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }

        val info = state.info
        if (state.isLoading || info == null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(spacing.lg),
                horizontalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator()
            }
            return
        }

        Text(
            text = info.displayName,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        FactsGridCard(info = info, notAvailable = notAvailable)

        PathAndTracksCard(info = info, notAvailable = notAvailable)

        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text(
                text = stringResource(R.string.fileinfo_color_override),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                ColorMatrixOverride.entries.forEach { option ->
                    val selected = info.colorMatrixOverride == option
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectColorMatrix(option) },
                        label = { Text(text = option.label) },
                        shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            FilledTonalButton(
                onClick = onRenameClick,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = spacing.sm),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = spacing.touchMin),
            ) {
                Icon(imageVector = Icons.Rounded.Edit, contentDescription = null)
                Spacer(modifier = Modifier.width(spacing.xs))
                Text(
                    text = stringResource(R.string.videos_action_rename),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            FilledTonalButton(
                onClick = onShareClick,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = spacing.sm),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = spacing.touchMin),
            ) {
                Icon(imageVector = Icons.Rounded.Share, contentDescription = null)
                Spacer(modifier = Modifier.width(spacing.xs))
                Text(
                    text = stringResource(R.string.videos_action_share),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            FilledTonalButton(
                onClick = onDeleteClick,
                enabled = !info.isNetwork,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = spacing.sm),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = spacing.touchMin),
            ) {
                Icon(imageVector = Icons.Rounded.Delete, contentDescription = null)
                Spacer(modifier = Modifier.width(spacing.xs))
                Text(
                    text = stringResource(R.string.videos_action_delete),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (info.isNetwork) {
            Text(
                text = stringResource(R.string.dialog_delete_network_unsupported),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FactsGridCard(
    info: VideoFileInfo,
    notAvailable: String,
) {
    val spacing = LocalMediaFlowSpacing.current
    val resolutionText = if (info.width > 0 && info.height > 0) {
        "${info.width} x ${info.height}"
    } else {
        notAvailable
    }
    val fpsText = if (info.frameRate > 0f) {
        stringResource(R.string.fileinfo_fps_value, info.frameRate)
    } else {
        notAvailable
    }
    val bitrateText = info.bitrateBps?.let { bps ->
        if (bps >= 1_000_000L) {
            stringResource(R.string.fileinfo_bitrate_mbps, bps / 1_000_000.0)
        } else {
            stringResource(R.string.fileinfo_bitrate_kbps, (bps / 1_000L).toInt())
        }
    } ?: notAvailable
    val bitDepthText = info.bitDepth?.let { stringResource(R.string.fileinfo_bit_depth_value, it) } ?: notAvailable
    val durationText = if (info.durationMs > 0L) Formatters.formatDuration(info.durationMs) else notAvailable
    val sizeText = if (info.sizeBytes > 0L) Formatters.formatBytes(info.sizeBytes) else notAvailable
    val chaptersText = info.chapterCount?.let { stringResource(R.string.fileinfo_chapters_count, it) } ?: notAvailable

    val facts = listOf(
        stringResource(R.string.fileinfo_container) to (info.container ?: notAvailable),
        stringResource(R.string.fileinfo_video_codec) to (info.videoCodec ?: notAvailable),
        stringResource(R.string.fileinfo_resolution) to resolutionText,
        stringResource(R.string.fileinfo_aspect_ratio) to (info.displayAspectRatio ?: notAvailable),
        stringResource(R.string.fileinfo_frame_rate) to fpsText,
        stringResource(R.string.fileinfo_bit_depth) to bitDepthText,
        stringResource(R.string.fileinfo_hdr_format) to (info.hdrType ?: notAvailable),
        stringResource(R.string.fileinfo_color_primaries) to (info.colorPrimaries ?: notAvailable),
        stringResource(R.string.fileinfo_color_transfer) to (info.colorTransfer ?: notAvailable),
        stringResource(R.string.fileinfo_color_matrix_range) to (info.colorMatrixAndRange ?: notAvailable),
        stringResource(R.string.fileinfo_bitrate) to bitrateText,
        stringResource(R.string.fileinfo_duration) to durationText,
        stringResource(R.string.fileinfo_size) to sizeText,
        stringResource(R.string.fileinfo_chapters) to chaptersText,
    )

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            facts.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    pair.forEach { (label, value) ->
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = value,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun PathAndTracksCard(
    info: VideoFileInfo,
    notAvailable: String,
) {
    val spacing = LocalMediaFlowSpacing.current
    val pathText = if (info.isNetwork) {
        stringResource(R.string.fileinfo_network_source)
    } else {
        info.displayPath ?: notAvailable
    }
    val audioText = if (info.audioTracksSummary.isNotEmpty()) {
        info.audioTracksSummary.joinToString(", ")
    } else {
        notAvailable
    }
    val subText = if (info.subtitleTracksSummary.isNotEmpty()) {
        info.subtitleTracksSummary.joinToString(", ")
    } else {
        notAvailable
    }

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            Text(
                text = stringResource(R.string.fileinfo_path),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = pathText,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
            )

            Text(
                text = stringResource(R.string.fileinfo_tracks),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = spacing.xs),
            )
            Text(
                text = stringResource(R.string.fileinfo_audio_tracks, audioText),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.fileinfo_subtitle_tracks, subText),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )

            info.assumedColorMatrix709?.let { is709 ->
                Text(
                    text = stringResource(R.string.fileinfo_notes),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = spacing.xs),
                )
                Text(
                    text = stringResource(
                        if (is709) R.string.fileinfo_assumed_709 else R.string.fileinfo_assumed_601,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
