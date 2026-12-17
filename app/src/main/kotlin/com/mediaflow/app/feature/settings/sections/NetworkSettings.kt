package com.mediaflow.app.feature.settings.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.data.prefs.AppSettings
import com.mediaflow.app.feature.settings.SettingsViewModel

/**
 * S22 Network section covering network_timeout_s and allow_untrusted_certs.
 */
@Composable
fun NetworkSettingsSection(
    settings: AppSettings,
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        SettingsSwitchRow(
            title = stringResource(R.string.pref_show_network_tab),
            helper = stringResource(R.string.pref_show_network_tab_desc),
            checked = settings.showNetworkTab,
            onCheckedChange = viewModel::setShowNetworkTab,
        )

        SettingsChipRow(
            title = stringResource(R.string.pref_network_timeout),
            options = listOf(10 to "10 s", 20 to "20 s", 30 to "30 s"),
            selected = settings.networkTimeoutSeconds,
            onSelect = viewModel::setNetworkTimeoutSeconds,
        )

        SettingsSwitchRow(
            title = stringResource(R.string.pref_allow_untrusted_certs),
            helper = stringResource(R.string.pref_allow_untrusted_certs_desc),
            checked = settings.allowUntrustedCerts,
            onCheckedChange = viewModel::setAllowUntrustedCerts,
        )
    }
}
