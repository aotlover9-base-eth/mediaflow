package com.mediaflow.app.feature.security

import androidx.biometric.BiometricManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.security.LockPolicy
import com.mediaflow.app.core.security.PinHasher
import com.mediaflow.app.data.prefs.SettingKeys
import com.mediaflow.app.data.prefs.SettingsStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class PinSetupMode {
    CREATE,
    ACTIVE_IDLE,
    CHANGE_PIN,
    REMOVE_PIN,
}

data class AppLockSetupUiState(
    val hasConfiguredPin: Boolean = false,
    val mode: PinSetupMode = PinSetupMode.CREATE,
    val currentPin: String = "",
    val newPin: String = "",
    val confirmPin: String = "",
    val biometricEnabled: Boolean = true,
    val lockAfterSeconds: Int = 0,
    val errorRes: Int? = null,
    val statusRes: Int? = null,
)

@HiltViewModel
class AppLockSetupViewModel @Inject constructor(
    private val settingsStore: SettingsStore,
    private val pinHasher: PinHasher,
) : ViewModel() {

    private data class FormState(
        val modeOverride: PinSetupMode? = null,
        val currentPin: String = "",
        val newPin: String = "",
        val confirmPin: String = "",
        val errorRes: Int? = null,
        val statusRes: Int? = null,
    )

    private val formState = MutableStateFlow(FormState())

    val uiState: StateFlow<AppLockSetupUiState> = combine(
        settingsStore.settings,
        formState,
    ) { settings, form ->
        val hasPin = settings.pinHash.isNotBlank() && settings.pinSalt.isNotBlank()
        val effectiveMode = form.modeOverride ?: if (hasPin) PinSetupMode.ACTIVE_IDLE else PinSetupMode.CREATE
        AppLockSetupUiState(
            hasConfiguredPin = hasPin,
            mode = effectiveMode,
            currentPin = form.currentPin,
            newPin = form.newPin,
            confirmPin = form.confirmPin,
            biometricEnabled = settings.biometricEnabled,
            lockAfterSeconds = settings.lockAfterSeconds,
            errorRes = form.errorRes,
            statusRes = form.statusRes,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppLockSetupUiState(),
    )

    fun updateCurrentPin(value: String) {
        formState.update { it.copy(currentPin = value, errorRes = null, statusRes = null) }
    }

    fun updateNewPin(value: String) {
        formState.update { it.copy(newPin = value, errorRes = null, statusRes = null) }
    }

    fun updateConfirmPin(value: String) {
        formState.update { it.copy(confirmPin = value, errorRes = null, statusRes = null) }
    }

    fun startChangePin() {
        formState.value = FormState(modeOverride = PinSetupMode.CHANGE_PIN)
    }

    fun startRemovePin() {
        formState.value = FormState(modeOverride = PinSetupMode.REMOVE_PIN)
    }

    fun cancelPinAction() {
        formState.value = FormState()
    }

    fun savePin() {
        val form = formState.value
        val mode = uiState.value.mode
        viewModelScope.launch {
            val settings = settingsStore.settings.first()
            if (mode == PinSetupMode.CHANGE_PIN) {
                val validCurrent = pinHasher.verifyPin(
                    candidatePin = form.currentPin,
                    storedHashBase64 = settings.pinHash,
                    storedSaltBase64 = settings.pinSalt,
                    iterations = settings.pinIterations,
                )
                if (!validCurrent) {
                    formState.update { it.copy(errorRes = R.string.security_current_pin_wrong) }
                    return@launch
                }
            }

            if (!pinHasher.isValidPinFormat(form.newPin)) {
                formState.update { it.copy(errorRes = R.string.security_pin_length_error) }
                return@launch
            }
            if (form.newPin != form.confirmPin) {
                formState.update { it.copy(errorRes = R.string.security_pins_mismatch) }
                return@launch
            }

            val hashed = pinHasher.hashPin(form.newPin)
            settingsStore.update { prefs ->
                prefs[SettingKeys.PIN_HASH] = hashed.hashBase64
                prefs[SettingKeys.PIN_SALT] = hashed.saltBase64
                prefs[SettingKeys.PIN_ITERATIONS] = hashed.iterations
                prefs[SettingKeys.PIN_LENGTH] = form.newPin.length
                prefs[SettingKeys.PIN_FAILED_COUNT] = 0
                prefs[SettingKeys.PIN_LOCKOUT_UNTIL_MS] = 0L
                prefs[SettingKeys.APP_LOCK_ENABLED] = true
            }
            formState.value = FormState(statusRes = R.string.security_pin_saved)
        }
    }

    fun confirmRemovePin() {
        val form = formState.value
        viewModelScope.launch {
            val settings = settingsStore.settings.first()
            val validCurrent = pinHasher.verifyPin(
                candidatePin = form.currentPin,
                storedHashBase64 = settings.pinHash,
                storedSaltBase64 = settings.pinSalt,
                iterations = settings.pinIterations,
            )
            if (!validCurrent) {
                formState.update { it.copy(errorRes = R.string.security_current_pin_wrong) }
                return@launch
            }
            settingsStore.update { prefs ->
                prefs.remove(SettingKeys.PIN_HASH)
                prefs.remove(SettingKeys.PIN_SALT)
                prefs.remove(SettingKeys.PIN_LENGTH)
                prefs[SettingKeys.PIN_FAILED_COUNT] = 0
                prefs[SettingKeys.PIN_LOCKOUT_UNTIL_MS] = 0L
                prefs[SettingKeys.APP_LOCK_ENABLED] = false
            }
            formState.value = FormState(statusRes = R.string.security_pin_removed)
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.update { it[SettingKeys.BIOMETRIC_ENABLED] = enabled }
        }
    }

    fun setLockAfterSeconds(seconds: Int) {
        if (seconds !in LockPolicy.VALID_LOCK_AFTER_OPTIONS_SECONDS) return
        viewModelScope.launch {
            settingsStore.update { it[SettingKeys.LOCK_AFTER_SECONDS] = seconds }
        }
    }
}

/**
 * S23 App lock setup screen matching Stitch 23-app-lock-setup.html.
 */
@Composable
fun AppLockSetupRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AppLockSetupViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    AppLockSetupScreen(
        state = state,
        onBack = onBack,
        onCurrentPinChange = viewModel::updateCurrentPin,
        onNewPinChange = viewModel::updateNewPin,
        onConfirmPinChange = viewModel::updateConfirmPin,
        onSavePin = viewModel::savePin,
        onStartChangePin = viewModel::startChangePin,
        onStartRemovePin = viewModel::startRemovePin,
        onConfirmRemovePin = viewModel::confirmRemovePin,
        onCancelPinAction = viewModel::cancelPinAction,
        onBiometricToggle = viewModel::setBiometricEnabled,
        onSelectLockAfter = viewModel::setLockAfterSeconds,
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppLockSetupScreen(
    state: AppLockSetupUiState,
    onBack: () -> Unit,
    onCurrentPinChange: (String) -> Unit,
    onNewPinChange: (String) -> Unit,
    onConfirmPinChange: (String) -> Unit,
    onSavePin: () -> Unit,
    onStartChangePin: () -> Unit,
    onStartRemovePin: () -> Unit,
    onConfirmRemovePin: () -> Unit,
    onCancelPinAction: () -> Unit,
    onBiometricToggle: (Boolean) -> Unit,
    onSelectLockAfter: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val context = LocalContext.current
    val biometricAvailable = remember(context) {
        val manager = BiometricManager.from(context)
        val result = manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        )
        result == BiometricManager.BIOMETRIC_SUCCESS
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .navigationBarsPadding()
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
                text = stringResource(R.string.security_setup_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(spacing.lg),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Text(
                    text = stringResource(R.string.security_pin_section_title),
                    style = MaterialTheme.typography.titleMedium,
                )

                when (state.mode) {
                    PinSetupMode.CREATE -> {
                        PinEntryField(
                            value = state.newPin,
                            label = stringResource(R.string.security_enter_new_pin),
                            onValueChange = onNewPinChange,
                            isError = state.errorRes != null,
                        )
                        PinEntryField(
                            value = state.confirmPin,
                            label = stringResource(R.string.security_confirm_new_pin),
                            onValueChange = onConfirmPinChange,
                            isError = state.errorRes != null,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Button(
                                onClick = onSavePin,
                                shape = CircleShape,
                                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Text(stringResource(R.string.security_save_pin))
                            }
                        }
                    }

                    PinSetupMode.ACTIVE_IDLE -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            FilledTonalButton(
                                onClick = onStartChangePin,
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Text(stringResource(R.string.security_change_pin))
                            }
                            Button(
                                onClick = onStartRemovePin,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Text(stringResource(R.string.security_remove_pin))
                            }
                        }
                    }

                    PinSetupMode.CHANGE_PIN -> {
                        PinEntryField(
                            value = state.currentPin,
                            label = stringResource(R.string.security_enter_current_pin),
                            onValueChange = onCurrentPinChange,
                            isError = state.errorRes != null,
                        )
                        PinEntryField(
                            value = state.newPin,
                            label = stringResource(R.string.security_enter_new_pin),
                            onValueChange = onNewPinChange,
                            isError = state.errorRes != null,
                        )
                        PinEntryField(
                            value = state.confirmPin,
                            label = stringResource(R.string.security_confirm_new_pin),
                            onValueChange = onConfirmPinChange,
                            isError = state.errorRes != null,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.End),
                        ) {
                            FilledTonalButton(
                                onClick = onCancelPinAction,
                                shape = CircleShape,
                                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Text(stringResource(R.string.network_cancel))
                            }
                            Button(
                                onClick = onSavePin,
                                shape = CircleShape,
                                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Text(stringResource(R.string.security_save_pin))
                            }
                        }
                    }

                    PinSetupMode.REMOVE_PIN -> {
                        PinEntryField(
                            value = state.currentPin,
                            label = stringResource(R.string.security_enter_current_pin),
                            onValueChange = onCurrentPinChange,
                            isError = state.errorRes != null,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.End),
                        ) {
                            FilledTonalButton(
                                onClick = onCancelPinAction,
                                shape = CircleShape,
                                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Text(stringResource(R.string.network_cancel))
                            }
                            Button(
                                onClick = onConfirmRemovePin,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Text(stringResource(R.string.security_remove_pin))
                            }
                        }
                    }
                }

                state.errorRes?.let { errRes ->
                    Text(
                        text = stringResource(errRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                state.statusRes?.let { msgRes ->
                    Text(
                        text = stringResource(msgRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }

        // Biometric toggle (prompt.md §14 S23)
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = spacing.touchMin),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = spacing.sm)) {
                        Text(
                            text = stringResource(R.string.security_biometric_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.security_biometric_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (biometricAvailable) {
                        Switch(
                            checked = state.biometricEnabled,
                            onCheckedChange = onBiometricToggle,
                        )
                    }
                }
                if (!biometricAvailable) {
                    Text(
                        text = stringResource(R.string.security_biometric_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Lock timeout chips
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Text(
                    text = stringResource(R.string.security_lock_timeout_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                val options = listOf(
                    0 to R.string.security_timeout_immediately,
                    60 to R.string.security_timeout_1m,
                    300 to R.string.security_timeout_5m,
                    900 to R.string.security_timeout_15m,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    options.forEach { (seconds, labelRes) ->
                        FilterChip(
                            selected = state.lockAfterSeconds == seconds,
                            onClick = { onSelectLockAfter(seconds) },
                            label = { Text(stringResource(labelRes)) },
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        )
                    }
                }
            }
        }
    }
}
