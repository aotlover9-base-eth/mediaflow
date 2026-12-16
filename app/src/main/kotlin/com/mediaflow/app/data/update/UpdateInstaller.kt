package com.mediaflow.app.data.update

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.mediaflow.app.core.logging.LocalLog
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Checks package install permission and builds the system APK installer intent via FileProvider.
 */
@Singleton
class UpdateInstaller @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun canRequestPackageInstalls(): Boolean = runCatching {
        context.packageManager.canRequestPackageInstalls()
    }.getOrDefault(false)

    fun buildInstallPermissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
        }

    fun buildInstallIntent(apkFile: File): UpdateOutcome<Intent> {
        if (!canRequestPackageInstalls()) {
            return UpdateOutcome.Failure(UpdateError.InstallsNotAllowed)
        }
        return runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile,
            )
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, APK_MIME_TYPE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra(Intent.EXTRA_RETURN_RESULT, true)
            }
        }.fold(
            onSuccess = { UpdateOutcome.Success(it) },
            onFailure = { err ->
                LocalLog.w("UpdateInstaller", "Failed to build APK installer intent", err)
                UpdateOutcome.Failure(UpdateError.InstallsNotAllowed)
            },
        )
    }

    fun mapInstallerResult(resultCode: Int): UpdateError? = when (resultCode) {
        Activity.RESULT_OK -> null
        Activity.RESULT_CANCELED -> UpdateError.InstallerCancelled
        else -> UpdateError.SignatureDiffers
    }

    companion object {
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    }
}
