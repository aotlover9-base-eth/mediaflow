package com.mediaflow.app.feature.settings.sections

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.data.library.MediaStoreScanner
import com.mediaflow.app.data.prefs.AppSettings
import com.mediaflow.app.data.prefs.VideoSortOption
import com.mediaflow.app.feature.settings.SettingsViewModel

/**
 * S22 Library section covering scan_on_start, library_layout, default_sort,
 * show_thumbnails, excluded_folders, show_all_files, and history_paused.
 */
@Composable
fun LibrarySettingsSection(
    settings: AppSettings,
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.addExcludedFolder(uri.toString())
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        SettingsSwitchRow(
            title = stringResource(R.string.pref_scan_on_start),
            checked = settings.scanOnStart,
            onCheckedChange = viewModel::setScanOnStart,
        )

        SettingsSegmentedRow(
            title = stringResource(R.string.pref_library_layout),
            options = listOf(
                true to R.string.pref_layout_grid,
                false to R.string.pref_layout_list,
            ),
            selected = settings.isGridLayout,
            onSelect = viewModel::setLibraryGrid,
        )

        SettingsDropdownRow(
            title = stringResource(R.string.pref_default_sort),
            options = listOf(
                VideoSortOption.NAME to stringResource(R.string.videos_sort_name),
                VideoSortOption.DATE_ADDED to stringResource(R.string.videos_sort_date_added),
                VideoSortOption.DATE_MODIFIED to stringResource(R.string.videos_sort_date_modified),
                VideoSortOption.DURATION to stringResource(R.string.videos_sort_duration),
                VideoSortOption.SIZE to stringResource(R.string.videos_sort_size),
                VideoSortOption.LAST_PLAYED to stringResource(R.string.videos_sort_last_played),
            ),
            selected = settings.defaultSort,
            onSelect = viewModel::setDefaultSort,
        )

        SettingsSwitchRow(
            title = stringResource(R.string.pref_show_thumbnails),
            checked = settings.showThumbnails,
            onCheckedChange = viewModel::setShowThumbnails,
        )

        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.pref_excluded_folders),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = if (settings.excludedFolders.isEmpty()) {
                                stringResource(R.string.pref_excluded_folders_none)
                            } else {
                                stringResource(R.string.pref_excluded_folders_count, settings.excludedFolders.size)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FilledTonalButton(
                        onClick = { folderPicker.launch(null) },
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Text(stringResource(R.string.pref_excluded_add))
                    }
                }

                settings.excludedFolders.forEach { folder ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = formatExcludedFolderLabel(folder),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = { viewModel.removeExcludedFolder(folder) },
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(stringResource(R.string.pref_excluded_remove))
                        }
                    }
                }
            }
        }

        SettingsSwitchRow(
            title = stringResource(R.string.pref_show_all_files),
            checked = settings.showAllFiles,
            onCheckedChange = viewModel::setShowAllFiles,
        )

        SettingsSwitchRow(
            title = stringResource(R.string.pref_history_paused),
            checked = settings.historyPaused,
            onCheckedChange = viewModel::setHistoryPaused,
        )
    }
}

private fun formatExcludedFolderLabel(folderUriOrPath: String): String =
    MediaStoreScanner.extractRelativeFolderPrefix(folderUriOrPath)
        ?: Uri.decode(Uri.parse(folderUriOrPath).lastPathSegment ?: folderUriOrPath)
