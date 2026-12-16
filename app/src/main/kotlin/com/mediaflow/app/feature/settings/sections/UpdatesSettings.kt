package com.mediaflow.app.feature.settings.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.data.prefs.AppSettings
import com.mediaflow.app.data.prefs.UpdateSource
import com.mediaflow.app.feature.settings.SettingsViewModel

/**
 * S22 Updates section covering update_source_default and launching S24 UpdateScreen.
 */
@Composable
fun UpdatesSettingsSection(
    settings: AppSettings,
    viewModel: SettingsViewModel,
    onCheckUpdates: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        SettingsSegmentedRow(
            title = stringResource(R.string.updates_default_source),
            options = listOf(
                UpdateSource.GITHUB to R.string.updates_source_github,
                UpdateSource.DRIVE to R.string.updates_source_drive,
            ),
            selected = settings.updateSourceDefault,
            onSelect = viewModel::setUpdateSourceDefault,
        )

        Button(
            onClick = onCheckUpdates,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = spacing.touchMin),
        ) {
            Text(stringResource(R.string.settings_check_updates))
        }
    }
}
