package com.mediaflow.app.feature.settings.sections

import androidx.biometric.BiometricManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.data.prefs.AppSettings
import com.mediaflow.app.feature.settings.SettingsViewModel

/**
 * S22 Security section covering app_lock_enabled, biometric_enabled, lock_after_seconds,
 * and navigation to S23 App lock setup.
 */
@Composable
fun SecuritySettingsSection(
    settings: AppSettings,
    hasConfiguredPin: Boolean,
    viewModel: SettingsViewModel,
    onOpenPinSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val context = LocalContext.current
    val biometricAvailable = remember(context) {
        BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        SettingsSwitchRow(
            title = stringResource(R.string.security_app_lock_switch),
            checked = settings.appLockEnabled && hasConfiguredPin,
            onCheckedChange = viewModel::setAppLockEnabled,
            enabled = hasConfiguredPin,
            disabledReason = stringResource(R.string.security_app_lock_need_pin),
        )

        SettingsSwitchRow(
            title = stringResource(R.string.security_biometric_title),
            helper = stringResource(R.string.security_biometric_desc),
            checked = settings.biometricEnabled && hasConfiguredPin,
            onCheckedChange = viewModel::setBiometricEnabled,
            enabled = hasConfiguredPin && biometricAvailable,
            disabledReason = if (!hasConfiguredPin) {
                stringResource(R.string.security_app_lock_need_pin)
            } else {
                stringResource(R.string.security_biometric_unavailable)
            },
        )

        SettingsChipRow(
            title = stringResource(R.string.security_lock_timeout_title),
            options = listOf(
                0 to stringResource(R.string.security_timeout_immediately),
                60 to stringResource(R.string.security_timeout_1m),
                300 to stringResource(R.string.security_timeout_5m),
                900 to stringResource(R.string.security_timeout_15m),
            ),
            selected = settings.lockAfterSeconds,
            onSelect = viewModel::setLockAfterSeconds,
            enabled = hasConfiguredPin,
            disabledReason = stringResource(R.string.security_app_lock_need_pin),
        )

        Button(
            onClick = onOpenPinSetup,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = spacing.touchMin),
        ) {
            Text(stringResource(R.string.security_configure_pin))
        }
    }
}
