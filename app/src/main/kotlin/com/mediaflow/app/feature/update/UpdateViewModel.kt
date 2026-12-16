package com.mediaflow.app.feature.update

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediaflow.app.BuildConfig
import com.mediaflow.app.data.prefs.SettingsStore
import com.mediaflow.app.data.prefs.UpdateSource
import com.mediaflow.app.data.update.ChecksumVerifier
import com.mediaflow.app.data.update.UpdateCheckResult
import com.mediaflow.app.data.update.UpdateDownloader
import com.mediaflow.app.data.update.UpdateError
import com.mediaflow.app.data.update.UpdateInstaller
import com.mediaflow.app.data.update.UpdateManifest
import com.mediaflow.app.data.update.UpdateManifestClient
import com.mediaflow.app.data.update.UpdateOutcome
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

sealed interface UpdateFlowPhase {
    data object Idle : UpdateFlowPhase
    data object Checking : UpdateFlowPhase
    data class UpToDate(val versionName: String) : UpdateFlowPhase
    data class Available(val manifest: UpdateManifest) : UpdateFlowPhase
    data class Downloading(val manifest: UpdateManifest, val progressFraction: Float) : UpdateFlowPhase
    data class Verifying(val manifest: UpdateManifest) : UpdateFlowPhase
    data class InstallBlocked(val manifest: UpdateManifest, val apkFile: File) : UpdateFlowPhase
    data class Ready(val manifest: UpdateManifest, val apkFile: File) : UpdateFlowPhase
    data class Error(
        val error: UpdateError,
        val lastManifest: UpdateManifest? = null,
        val lastApkFile: File? = null,
    ) : UpdateFlowPhase
}

data class UpdateUiState(
    val installedVersionName: String = BuildConfig.VERSION_NAME,
    val installedVersionCode: Int = BuildConfig.VERSION_CODE,
    val selectedSource: UpdateSource = UpdateSource.GITHUB,
    val phase: UpdateFlowPhase = UpdateFlowPhase.Idle,
)

sealed interface UpdateEvent {
    data object CheckClicked : UpdateEvent
    data class SelectSource(val source: UpdateSource) : UpdateEvent
    data object DownloadClicked : UpdateEvent
    data object CancelDownloadClicked : UpdateEvent
    data object OpenInstallSettingsClicked : UpdateEvent
    data object OpenInstallerClicked : UpdateEvent
    data class InstallerFinished(val resultCode: Int) : UpdateEvent
    data object RetryClicked : UpdateEvent
    data object SwitchToGitHubClicked : UpdateEvent
    data object SwitchToDriveClicked : UpdateEvent
    data object ResetToIdle : UpdateEvent
}

sealed interface UpdateEffect {
    data class LaunchIntent(val intent: Intent, val isInstaller: Boolean) : UpdateEffect
}

/**
 * Drives S24 manual update checking, APK download with progress/cancellation,
 * SHA-256 verification, install permission prompt, and typed error recovery.
 */
@HiltViewModel
class UpdateViewModel @Inject constructor(
    private val manifestClient: UpdateManifestClient,
    private val downloader: UpdateDownloader,
    private val checksumVerifier: ChecksumVerifier,
    private val installer: UpdateInstaller,
    private val settingsStore: SettingsStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(UpdateUiState())
    val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()

    private val _effects = Channel<UpdateEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var activeJob: Job? = null
    private var userOverrodeSource = false

    init {
        viewModelScope.launch {
            settingsStore.settings.collect { settings ->
                if (!userOverrodeSource && _uiState.value.phase is UpdateFlowPhase.Idle) {
                    _uiState.update { it.copy(selectedSource = settings.updateSourceDefault) }
                }
            }
        }
    }

    fun onEvent(event: UpdateEvent) {
        when (event) {
            UpdateEvent.CheckClicked -> checkForUpdates()
            is UpdateEvent.SelectSource -> {
                userOverrodeSource = true
                _uiState.update { it.copy(selectedSource = event.source) }
            }
            UpdateEvent.DownloadClicked -> {
                val manifest = when (val phase = _uiState.value.phase) {
                    is UpdateFlowPhase.Available -> phase.manifest
                    is UpdateFlowPhase.Error -> phase.lastManifest
                    else -> null
                } ?: return
                downloadAndVerify(manifest, _uiState.value.selectedSource)
            }
            UpdateEvent.CancelDownloadClicked -> {
                activeJob?.cancel()
                activeJob = null
                downloader.cleanupDownloads()
                val manifest = (_uiState.value.phase as? UpdateFlowPhase.Downloading)?.manifest
                _uiState.update {
                    it.copy(
                        phase = if (manifest != null) UpdateFlowPhase.Available(manifest) else UpdateFlowPhase.Idle,
                    )
                }
            }
            UpdateEvent.OpenInstallSettingsClicked -> viewModelScope.launch {
                _effects.send(UpdateEffect.LaunchIntent(installer.buildInstallPermissionIntent(), isInstaller = false))
            }
            UpdateEvent.OpenInstallerClicked -> launchInstallerFromCurrentPhase()
            is UpdateEvent.InstallerFinished -> {
                val error = installer.mapInstallerResult(event.resultCode)
                if (error == null) {
                    downloader.cleanupDownloads()
                    _uiState.update { it.copy(phase = UpdateFlowPhase.Idle) }
                } else {
                    val currentPhase = _uiState.value.phase
                    val lastManifest = when (currentPhase) {
                        is UpdateFlowPhase.Ready -> currentPhase.manifest
                        is UpdateFlowPhase.InstallBlocked -> currentPhase.manifest
                        else -> null
                    }
                    val lastApk = when (currentPhase) {
                        is UpdateFlowPhase.Ready -> currentPhase.apkFile
                        is UpdateFlowPhase.InstallBlocked -> currentPhase.apkFile
                        else -> null
                    }
                    _uiState.update { it.copy(phase = UpdateFlowPhase.Error(error, lastManifest, lastApk)) }
                }
            }
            UpdateEvent.RetryClicked -> {
                val phase = _uiState.value.phase
                if (phase is UpdateFlowPhase.Error && phase.lastManifest != null) {
                    val cachedApk = phase.lastApkFile
                    if (
                        phase.error == UpdateError.InstallerCancelled &&
                        cachedApk != null &&
                        cachedApk.exists() &&
                        checksumVerifier.verify(cachedApk, phase.lastManifest.sha256)
                    ) {
                        if (installer.canRequestPackageInstalls()) {
                            _uiState.update { it.copy(phase = UpdateFlowPhase.Ready(phase.lastManifest, cachedApk)) }
                            launchInstaller(phase.lastManifest, cachedApk)
                        } else {
                            _uiState.update { it.copy(phase = UpdateFlowPhase.InstallBlocked(phase.lastManifest, cachedApk)) }
                        }
                    } else {
                        downloadAndVerify(phase.lastManifest, _uiState.value.selectedSource)
                    }
                } else {
                    checkForUpdates()
                }
            }
            UpdateEvent.SwitchToGitHubClicked -> {
                userOverrodeSource = true
                _uiState.update { it.copy(selectedSource = UpdateSource.GITHUB) }
                val manifest = (_uiState.value.phase as? UpdateFlowPhase.Error)?.lastManifest
                if (manifest != null) {
                    downloadAndVerify(manifest, UpdateSource.GITHUB)
                } else {
                    checkForUpdates()
                }
            }
            UpdateEvent.SwitchToDriveClicked -> {
                userOverrodeSource = true
                _uiState.update { it.copy(selectedSource = UpdateSource.DRIVE) }
                val manifest = (_uiState.value.phase as? UpdateFlowPhase.Error)?.lastManifest
                if (manifest != null) {
                    downloadAndVerify(manifest, UpdateSource.DRIVE)
                } else {
                    checkForUpdates()
                }
            }
            UpdateEvent.ResetToIdle -> _uiState.update { it.copy(phase = UpdateFlowPhase.Idle) }
        }
    }

    fun onPermissionCheckReturned() {
        val phase = _uiState.value.phase
        if (phase is UpdateFlowPhase.InstallBlocked && installer.canRequestPackageInstalls()) {
            _uiState.update { it.copy(phase = UpdateFlowPhase.Ready(phase.manifest, phase.apkFile)) }
            launchInstaller(phase.manifest, phase.apkFile)
        }
    }

    private fun checkForUpdates() {
        activeJob?.cancel()
        _uiState.update { it.copy(phase = UpdateFlowPhase.Checking) }
        activeJob = viewModelScope.launch {
            when (val res = manifestClient.checkForUpdate()) {
                is UpdateOutcome.Success -> when (val result = res.data) {
                    is UpdateCheckResult.UpToDate -> _uiState.update {
                        it.copy(phase = UpdateFlowPhase.UpToDate(result.currentVersionName))
                    }
                    is UpdateCheckResult.UpdateAvailable -> {
                        val effectiveSource = if (
                            _uiState.value.selectedSource == UpdateSource.DRIVE &&
                            !result.manifest.hasDriveOption
                        ) {
                            UpdateSource.GITHUB
                        } else {
                            _uiState.value.selectedSource
                        }
                        _uiState.update {
                            it.copy(
                                selectedSource = effectiveSource,
                                phase = UpdateFlowPhase.Available(result.manifest),
                            )
                        }
                    }
                }
                is UpdateOutcome.Failure -> _uiState.update {
                    it.copy(phase = UpdateFlowPhase.Error(res.error))
                }
            }
        }
    }

    private fun downloadAndVerify(manifest: UpdateManifest, source: UpdateSource) {
        activeJob?.cancel()
        _uiState.update { it.copy(phase = UpdateFlowPhase.Downloading(manifest, 0f)) }
        activeJob = viewModelScope.launch {
            when (
                val dlResult = downloader.download(manifest, source) { progress ->
                    _uiState.update {
                        it.copy(phase = UpdateFlowPhase.Downloading(manifest, progress.fraction))
                    }
                }
            ) {
                is UpdateOutcome.Failure -> _uiState.update {
                    it.copy(phase = UpdateFlowPhase.Error(dlResult.error, manifest))
                }
                is UpdateOutcome.Success -> {
                    val apkFile = dlResult.data
                    _uiState.update { it.copy(phase = UpdateFlowPhase.Verifying(manifest)) }
                    if (!checksumVerifier.verify(apkFile, manifest.sha256)) {
                        apkFile.delete()
                        _uiState.update {
                            it.copy(phase = UpdateFlowPhase.Error(UpdateError.ChecksumMismatch, manifest))
                        }
                        return@launch
                    }
                    if (!installer.canRequestPackageInstalls()) {
                        _uiState.update { it.copy(phase = UpdateFlowPhase.InstallBlocked(manifest, apkFile)) }
                    } else {
                        _uiState.update { it.copy(phase = UpdateFlowPhase.Ready(manifest, apkFile)) }
                        launchInstaller(manifest, apkFile)
                    }
                }
            }
        }
    }

    private fun launchInstallerFromCurrentPhase() {
        val phase = _uiState.value.phase
        when (phase) {
            is UpdateFlowPhase.Ready -> launchInstaller(phase.manifest, phase.apkFile)
            is UpdateFlowPhase.InstallBlocked -> {
                if (installer.canRequestPackageInstalls()) {
                    _uiState.update { it.copy(phase = UpdateFlowPhase.Ready(phase.manifest, phase.apkFile)) }
                    launchInstaller(phase.manifest, phase.apkFile)
                } else {
                    viewModelScope.launch {
                        _effects.send(UpdateEffect.LaunchIntent(installer.buildInstallPermissionIntent(), false))
                    }
                }
            }
            else -> Unit
        }
    }

    private fun launchInstaller(manifest: UpdateManifest, apkFile: File) {
        when (val intentResult = installer.buildInstallIntent(apkFile)) {
            is UpdateOutcome.Success -> viewModelScope.launch {
                _effects.send(UpdateEffect.LaunchIntent(intentResult.data, isInstaller = true))
            }
            is UpdateOutcome.Failure -> _uiState.update {
                it.copy(phase = UpdateFlowPhase.Error(intentResult.error, manifest))
            }
        }
    }
}
