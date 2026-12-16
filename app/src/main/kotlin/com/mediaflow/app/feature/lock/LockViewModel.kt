package com.mediaflow.app.feature.lock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediaflow.app.core.security.LockPolicy
import com.mediaflow.app.core.security.PinHasher
import com.mediaflow.app.data.prefs.SettingKeys
import com.mediaflow.app.data.prefs.SettingsStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LockUiState(
    val enteredPin: String = "",
    val triesRemainingBeforeLockout: Int? = null,
    val showWrongPinError: Boolean = false,
    val lockoutRemainingSeconds: Int = 0,
    val biometricEnabled: Boolean = true,
    val showForgotPinDialog: Boolean = false,
) {
    val isLockedOut: Boolean
        get() = lockoutRemainingSeconds > 0

    val canSubmit: Boolean
        get() = !isLockedOut && enteredPin.length >= PinHasher.MIN_PIN_LENGTH
}

sealed interface LockEvent {
    data class DigitPressed(val digit: Int) : LockEvent
    data object BackspacePressed : LockEvent
    data object ClearAllPressed : LockEvent
    data object SubmitPressed : LockEvent
    data object BiometricClicked : LockEvent
    data object BiometricSucceeded : LockEvent
    data object ForgotPinClicked : LockEvent
    data object DismissForgotPinDialog : LockEvent
    data object OpenAppSettingsClicked : LockEvent
}

sealed interface LockEffect {
    data object Unlocked : LockEvent, LockEffect
    data object LaunchBiometricPrompt : LockEffect
    data object OpenAppSettings : LockEffect
}

/**
 * Coordinates S01 App lock verification, persistent 5-strike 30s lockout countdown,
 * and biometric unlock.
 */
@HiltViewModel
class LockViewModel @Inject constructor(
    private val settingsStore: SettingsStore,
    private val pinHasher: PinHasher,
) : ViewModel() {

    private data class LocalState(
        val enteredPin: String = "",
        val triesRemaining: Int? = null,
        val showWrongPinError: Boolean = false,
        val lockoutRemainingSeconds: Int = 0,
        val showForgotPinDialog: Boolean = false,
    )

    private val localState = MutableStateFlow(LocalState())
    private var countdownJob: Job? = null

    val uiState: StateFlow<LockUiState> = combine(
        settingsStore.settings,
        localState,
    ) { settings, local ->
        LockUiState(
            enteredPin = local.enteredPin,
            triesRemainingBeforeLockout = local.triesRemaining,
            showWrongPinError = local.showWrongPinError,
            lockoutRemainingSeconds = local.lockoutRemainingSeconds,
            biometricEnabled = settings.biometricEnabled,
            showForgotPinDialog = local.showForgotPinDialog,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LockUiState(),
    )

    private val _effects = Channel<LockEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    init {
        viewModelScope.launch {
            settingsStore.settings.collect { settings ->
                val remaining = LockPolicy.remainingLockoutSeconds(
                    lockoutUntilMs = settings.pinLockoutUntilMs,
                    nowMs = System.currentTimeMillis(),
                )
                if (remaining > 0) {
                    startLockoutTicker(settings.pinLockoutUntilMs)
                } else {
                    countdownJob?.cancel()
                    localState.update { it.copy(lockoutRemainingSeconds = 0) }
                }
            }
        }
    }

    fun onEvent(event: LockEvent) {
        when (event) {
            is LockEvent.DigitPressed -> {
                if (localState.value.lockoutRemainingSeconds > 0) return
                val digit = event.digit
                if (digit !in 0..9) return
                localState.update { state ->
                    if (state.enteredPin.length >= PinHasher.MAX_PIN_LENGTH) return@update state
                    state.copy(
                        enteredPin = state.enteredPin + digit.toString(),
                        showWrongPinError = false,
                    )
                }
            }
            LockEvent.BackspacePressed -> {
                if (localState.value.lockoutRemainingSeconds > 0) return
                localState.update { state ->
                    if (state.enteredPin.isEmpty()) state
                    else state.copy(enteredPin = state.enteredPin.dropLast(1), showWrongPinError = false)
                }
            }
            LockEvent.ClearAllPressed -> {
                if (localState.value.lockoutRemainingSeconds > 0) return
                localState.update { it.copy(enteredPin = "", showWrongPinError = false) }
            }
            LockEvent.SubmitPressed -> verifyEnteredPin()
            LockEvent.BiometricClicked -> viewModelScope.launch {
                _effects.send(LockEffect.LaunchBiometricPrompt)
            }
            LockEvent.BiometricSucceeded -> onUnlockSuccess()
            LockEvent.ForgotPinClicked -> localState.update { it.copy(showForgotPinDialog = true) }
            LockEvent.DismissForgotPinDialog -> localState.update { it.copy(showForgotPinDialog = false) }
            LockEvent.OpenAppSettingsClicked -> viewModelScope.launch {
                localState.update { it.copy(showForgotPinDialog = false) }
                _effects.send(LockEffect.OpenAppSettings)
            }
        }
    }

    private fun verifyEnteredPin() {
        val current = localState.value
        if (current.lockoutRemainingSeconds > 0) return
        if (current.enteredPin.length < PinHasher.MIN_PIN_LENGTH) return

        viewModelScope.launch {
            val settings = settingsStore.settings.first()
            val now = System.currentTimeMillis()
            if (LockPolicy.isLockedOut(settings.pinLockoutUntilMs, now)) {
                startLockoutTicker(settings.pinLockoutUntilMs)
                return@launch
            }

            val valid = pinHasher.verifyPin(
                candidatePin = current.enteredPin,
                storedHashBase64 = settings.pinHash,
                storedSaltBase64 = settings.pinSalt,
                iterations = settings.pinIterations,
            )

            if (valid) {
                onUnlockSuccess()
            } else {
                val outcome = LockPolicy.recordFailure(settings.pinFailedCount, now)
                settingsStore.update { prefs ->
                    prefs[SettingKeys.PIN_FAILED_COUNT] = outcome.newFailedCount
                    prefs[SettingKeys.PIN_LOCKOUT_UNTIL_MS] = outcome.lockoutUntilMs
                }
                localState.update {
                    it.copy(
                        enteredPin = "",
                        showWrongPinError = !outcome.didTriggerLockout,
                        triesRemaining = outcome.triesRemainingBeforeLockout,
                    )
                }
                if (outcome.didTriggerLockout) {
                    startLockoutTicker(outcome.lockoutUntilMs)
                }
            }
        }
    }

    private fun onUnlockSuccess() {
        countdownJob?.cancel()
        viewModelScope.launch {
            settingsStore.update { prefs ->
                prefs[SettingKeys.PIN_FAILED_COUNT] = 0
                prefs[SettingKeys.PIN_LOCKOUT_UNTIL_MS] = 0L
            }
            localState.value = LocalState()
            _effects.send(LockEffect.Unlocked)
        }
    }

    private fun startLockoutTicker(lockoutUntilMs: Long) {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            while (true) {
                val remaining = LockPolicy.remainingLockoutSeconds(lockoutUntilMs, System.currentTimeMillis())
                localState.update {
                    it.copy(
                        lockoutRemainingSeconds = remaining,
                        showWrongPinError = if (remaining > 0) false else it.showWrongPinError,
                    )
                }
                if (remaining <= 0) break
                delay(500L)
            }
        }
    }
}
