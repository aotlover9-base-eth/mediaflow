package com.mediaflow.app.feature.settings.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.data.prefs.AppSettings
import com.mediaflow.app.feature.settings.SettingsViewModel

/**
 * S22 Connections section covering cast_idle_minutes and Android Auto sideload note.
 */
@Composable
fun ConnectionsSettingsSection(
    settings: AppSettings,
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        SettingsIntSliderRow(
            title = stringResource(R.string.pref_cast_idle_minutes),
            value = settings.castIdleMinutes,
            valueRange = 1..30,
            step = 1,
            valueLabel = "${settings.castIdleMinutes} min",
            onValueChange = viewModel::setCastIdleMinutes,
        )

        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.pref_android_auto_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(spacing.md),
            )
        }
    }
}
