package com.mediaflow.app.data.update

import com.mediaflow.app.data.prefs.UpdateSource

data class UpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val publishedAt: String,
    val minSdk: Int,
    val abi: String,
    val releaseNotes: String,
    val githubApkUrl: String,
    val driveApkUrl: String,
    val sha256: String,
) {
    val hasDriveOption: Boolean
        get() = driveApkUrl.isNotBlank()

    fun urlForSource(source: UpdateSource): String = when (source) {
        UpdateSource.GITHUB -> githubApkUrl
        UpdateSource.DRIVE -> driveApkUrl.ifBlank { githubApkUrl }
    }
}

sealed interface UpdateError {
    data object NoNetwork : UpdateError
    data object ManifestUnreachable : UpdateError
    data object InvalidManifest : UpdateError
    data object DriveConfirmationPage : UpdateError
    data object GitHubUnavailable : UpdateError
    data object ChecksumMismatch : UpdateError
    data object LowStorage : UpdateError
    data object InstallsNotAllowed : UpdateError
    data object InstallerCancelled : UpdateError
    data object SignatureDiffers : UpdateError
}

sealed interface UpdateOutcome<out T> {
    data class Success<T>(val data: T) : UpdateOutcome<T>
    data class Failure(val error: UpdateError) : UpdateOutcome<Nothing>
}

sealed interface UpdateCheckResult {
    data class UpToDate(val currentVersionName: String) : UpdateCheckResult
    data class UpdateAvailable(val manifest: UpdateManifest) : UpdateCheckResult
}
