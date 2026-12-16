package com.mediaflow.app.player.pip

import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.util.Rational
import androidx.core.content.ContextCompat
import com.mediaflow.app.R
import com.mediaflow.app.core.logging.LocalLog
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * Configures Android 12+ Picture-in-Picture parameters, clamped video aspect ratio,
 * and Previous / Play-Pause / Next RemoteActions (prompt.md §10.9).
 */
@Singleton
class PipController @Inject constructor() {

    fun isPipSupported(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    fun buildParams(
        context: Context,
        isPlaying: Boolean,
        autoEnterEnabled: Boolean,
        videoWidth: Int,
        videoHeight: Int,
    ): PictureInPictureParams {
        val aspect = computeSafeAspectRatio(videoWidth, videoHeight)
        val actions = listOf(
            createAction(
                context = context,
                requestCode = REQUEST_PREVIOUS,
                action = ACTION_PIP_PREVIOUS,
                iconRes = android.R.drawable.ic_media_previous,
                title = context.getString(R.string.pip_action_previous),
            ),
            createAction(
                context = context,
                requestCode = REQUEST_PLAY_PAUSE,
                action = ACTION_PIP_PLAY_PAUSE,
                iconRes = if (isPlaying) {
                    android.R.drawable.ic_media_pause
                } else {
                    android.R.drawable.ic_media_play
                },
                title = context.getString(
                    if (isPlaying) R.string.pip_action_pause else R.string.pip_action_play,
                ),
            ),
            createAction(
                context = context,
                requestCode = REQUEST_NEXT,
                action = ACTION_PIP_NEXT,
                iconRes = android.R.drawable.ic_media_next,
                title = context.getString(R.string.pip_action_next),
            ),
        )

        return PictureInPictureParams.Builder()
            .setAspectRatio(aspect)
            .setAutoEnterEnabled(autoEnterEnabled && isPlaying)
            .setSeamlessResizeEnabled(true)
            .setActions(actions)
            .build()
    }

    fun updateParams(
        activity: Activity,
        isPlaying: Boolean,
        autoEnterEnabled: Boolean,
        videoWidth: Int,
        videoHeight: Int,
    ) {
        if (!isPipSupported(activity) || activity.isFinishing || activity.isDestroyed) return
        runCatching {
            val params = buildParams(
                context = activity,
                isPlaying = isPlaying,
                autoEnterEnabled = autoEnterEnabled,
                videoWidth = videoWidth,
                videoHeight = videoHeight,
            )
            activity.setPictureInPictureParams(params)
        }.onFailure { err ->
            LocalLog.w("PipController", "Unable to update PiP params: ${err.message}")
        }
    }

    fun enterPip(
        activity: Activity,
        isPlaying: Boolean,
        autoEnterEnabled: Boolean,
        videoWidth: Int,
        videoHeight: Int,
    ): Boolean {
        if (!isPipSupported(activity) || activity.isFinishing || activity.isDestroyed) return false
        return runCatching {
            val params = buildParams(
                context = activity,
                isPlaying = isPlaying,
                autoEnterEnabled = autoEnterEnabled,
                videoWidth = videoWidth,
                videoHeight = videoHeight,
            )
            activity.enterPictureInPictureMode(params)
        }.onFailure { err ->
            LocalLog.w("PipController", "Failed to enter PiP: ${err.message}")
        }.getOrDefault(false)
    }

    fun registerActionReceiver(
        context: Context,
        onPrevious: () -> Unit,
        onTogglePlayPause: () -> Unit,
        onNext: () -> Unit,
    ): BroadcastReceiver {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    ACTION_PIP_PREVIOUS -> onPrevious()
                    ACTION_PIP_PLAY_PAUSE -> onTogglePlayPause()
                    ACTION_PIP_NEXT -> onNext()
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(ACTION_PIP_PREVIOUS)
            addAction(ACTION_PIP_PLAY_PAUSE)
            addAction(ACTION_PIP_NEXT)
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        return receiver
    }

    fun unregisterActionReceiver(context: Context, receiver: BroadcastReceiver?) {
        if (receiver == null) return
        runCatching { context.unregisterReceiver(receiver) }
    }

    private fun createAction(
        context: Context,
        requestCode: Int,
        action: String,
        iconRes: Int,
        title: String,
    ): RemoteAction {
        val intent = Intent(action).setPackage(context.packageName)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val icon = Icon.createWithResource(context, iconRes)
        return RemoteAction(icon, title, title, pendingIntent)
    }

    companion object {
        const val ACTION_PIP_PREVIOUS = "com.mediaflow.app.action.PIP_PREVIOUS"
        const val ACTION_PIP_PLAY_PAUSE = "com.mediaflow.app.action.PIP_PLAY_PAUSE"
        const val ACTION_PIP_NEXT = "com.mediaflow.app.action.PIP_NEXT"

        private const val REQUEST_PREVIOUS = 201
        private const val REQUEST_PLAY_PAUSE = 202
        private const val REQUEST_NEXT = 203

        private const val MIN_ASPECT = 0.42f
        private const val MAX_ASPECT = 2.38f

        /**
         * Clamps video aspect ratio to Android's allowed PiP range (~1:2.39 to 2.39:1).
         */
        fun computeSafeAspectRatio(videoWidth: Int, videoHeight: Int): Rational {
            if (videoWidth <= 0 || videoHeight <= 0) return Rational(16, 9)
            val ratio = (videoWidth.toFloat() / videoHeight.toFloat()).coerceIn(MIN_ASPECT, MAX_ASPECT)
            val scaledW = (ratio * 1000f).roundToInt().coerceAtLeast(1)
            return Rational(scaledW, 1000)
        }
    }
}
