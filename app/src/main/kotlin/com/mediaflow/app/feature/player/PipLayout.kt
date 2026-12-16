package com.mediaflow.app.feature.player

import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.util.Rational
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.mediaflow.app.R
import com.mediaflow.app.core.design.tokens.DesignTokens

/**
 * Picture-in-Picture layout showing only the video stage (or neutral artwork for audio-only media),
 * matching prompt.md §10.9 ("The PiP layout shows only the video").
 */
@Composable
fun PipLayout(
    isAudioOnly: Boolean,
    videoContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DesignTokens.Amoled.surface),
        contentAlignment = Alignment.Center,
    ) {
        videoContent()
        if (isAudioOnly) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = stringResource(R.string.player_audio_only),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/**
 * Builds Android 12+ PictureInPictureParams with video aspect ratio, auto-enter on Home,
 * and Previous / Play-Pause / Next remote actions.
 */
object PipParamsBuilder {
    const val ACTION_PIP_CONTROL = "com.mediaflow.app.ACTION_PIP_CONTROL"
    const val EXTRA_PIP_COMMAND = "pip_command"
    const val CMD_PREVIOUS = "previous"
    const val CMD_PLAY_PAUSE = "play_pause"
    const val CMD_NEXT = "next"

    fun build(
        context: Context,
        width: Int,
        height: Int,
        isPlaying: Boolean,
        autoEnterEnabled: Boolean,
    ): PictureInPictureParams {
        val aspectRatio = computeSafeAspectRatio(width, height)
        val actions = listOf(
            createAction(
                context = context,
                requestCode = 1,
                iconRes = android.R.drawable.ic_media_previous,
                title = context.getString(R.string.player_previous),
                command = CMD_PREVIOUS,
            ),
            createAction(
                context = context,
                requestCode = 2,
                iconRes = if (isPlaying) {
                    android.R.drawable.ic_media_pause
                } else {
                    android.R.drawable.ic_media_play
                },
                title = context.getString(if (isPlaying) R.string.player_pause else R.string.player_play),
                command = CMD_PLAY_PAUSE,
            ),
            createAction(
                context = context,
                requestCode = 3,
                iconRes = android.R.drawable.ic_media_next,
                title = context.getString(R.string.player_next),
                command = CMD_NEXT,
            ),
        )

        return PictureInPictureParams.Builder()
            .setAspectRatio(aspectRatio)
            .setActions(actions)
            .setAutoEnterEnabled(autoEnterEnabled && isPlaying)
            .build()
    }

    fun tryUpdateParams(
        activity: Activity?,
        width: Int,
        height: Int,
        isPlaying: Boolean,
        autoEnterEnabled: Boolean,
    ) {
        if (activity == null) return
        runCatching {
            activity.setPictureInPictureParams(
                build(
                    context = activity,
                    width = width,
                    height = height,
                    isPlaying = isPlaying,
                    autoEnterEnabled = autoEnterEnabled,
                ),
            )
        }
    }

    fun tryEnterPip(
        activity: Activity?,
        width: Int,
        height: Int,
        isPlaying: Boolean,
        autoEnterEnabled: Boolean,
    ): Boolean {
        if (activity == null) return false
        return runCatching {
            activity.enterPictureInPictureMode(
                build(
                    context = activity,
                    width = width,
                    height = height,
                    isPlaying = isPlaying,
                    autoEnterEnabled = autoEnterEnabled,
                ),
            )
        }.getOrDefault(false)
    }

    private fun computeSafeAspectRatio(width: Int, height: Int): Rational {
        if (width <= 0 || height <= 0) return Rational(16, 9)
        val ratio = width.toFloat() / height.toFloat()
        // Android requires PiP aspect ratio between 1:2.39 and 2.39:1
        val clamped = ratio.coerceIn(0.45f, 2.35f)
        val scaledW = (clamped * 100).toInt().coerceAtLeast(1)
        return Rational(scaledW, 100)
    }

    private fun createAction(
        context: Context,
        requestCode: Int,
        iconRes: Int,
        title: String,
        command: String,
    ): RemoteAction {
        val intent = Intent(ACTION_PIP_CONTROL).apply {
            setPackage(context.packageName)
            putExtra(EXTRA_PIP_COMMAND, command)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return RemoteAction(
            Icon.createWithResource(context, iconRes),
            title,
            title,
            pendingIntent,
        )
    }
}
