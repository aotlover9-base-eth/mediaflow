package com.mediaflow.app.core.permissions

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * Represents the four Android media storage permission states shown in S03.
 */
enum class MediaPermissionState {
    GRANTED,
    LIMITED,
    DENIED,
    PERMANENTLY_DENIED,
}

/**
 * Evaluates Android 12, 13, and 14+ media permissions without hard-coding UI state.
 */
object PermissionHelper {

    fun requiredMediaPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_IMAGES,
        )
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun evaluateMediaPermission(
        context: Context,
        activity: Activity? = null,
        hasRequestedBefore: Boolean = false,
    ): MediaPermissionState {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val videoGranted = isGranted(context, Manifest.permission.READ_MEDIA_VIDEO)
            val imagesGranted = isGranted(context, Manifest.permission.READ_MEDIA_IMAGES)
            if (videoGranted && imagesGranted) return MediaPermissionState.GRANTED

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val partial = isGranted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                if (partial) return MediaPermissionState.LIMITED
            }
            if (videoGranted) return MediaPermissionState.GRANTED
        } else {
            if (isGranted(context, Manifest.permission.READ_EXTERNAL_STORAGE)) {
                return MediaPermissionState.GRANTED
            }
        }

        if (hasRequestedBefore && activity != null) {
            val shouldShowRationale = requiredMediaPermissions().any { perm ->
                ActivityCompat.shouldShowRequestPermissionRationale(activity, perm)
            }
            if (!shouldShowRationale) {
                return MediaPermissionState.PERMANENTLY_DENIED
            }
        }
        return MediaPermissionState.DENIED
    }

    fun canScanVideos(state: MediaPermissionState): Boolean =
        state == MediaPermissionState.GRANTED || state == MediaPermissionState.LIMITED

    private fun isGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
