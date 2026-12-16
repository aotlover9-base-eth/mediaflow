package com.mediaflow.app.player.session

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaStyleNotificationHelper
import com.google.common.collect.ImmutableList
import com.mediaflow.app.MainActivity
import com.mediaflow.app.R

/**
 * Provides the low-importance Playback notification channel and MediaStyle notification
 * with Previous, Play/Pause, and Next controls.
 */
@OptIn(UnstableApi::class)
class PlaybackNotificationProvider(
    private val context: Context,
) : MediaNotification.Provider {

    companion object {
        const val CHANNEL_ID = "mediaflow_playback"
        const val NOTIFICATION_ID = 1001
    }

    init {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_playback),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notification_channel_playback_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    override fun createNotification(
        mediaSession: MediaSession,
        customLayout: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback,
    ): MediaNotification {
        val player = mediaSession.player
        val isPlaying = player.playWhenReady && player.playbackState != Player.STATE_ENDED
        val title = player.mediaMetadata.title?.toString()
            ?: context.getString(R.string.app_name)

        val contentIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val prevAction = actionFactory.createMediaAction(
            mediaSession,
            androidx.core.graphics.drawable.IconCompat.createWithResource(
                context,
                android.R.drawable.ic_media_previous,
            ),
            context.getString(R.string.player_previous),
            Player.COMMAND_SEEK_TO_PREVIOUS,
        )
        val playPauseAction = actionFactory.createMediaAction(
            mediaSession,
            androidx.core.graphics.drawable.IconCompat.createWithResource(
                context,
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            ),
            context.getString(if (isPlaying) R.string.player_pause else R.string.player_play),
            Player.COMMAND_PLAY_PAUSE,
        )
        val nextAction = actionFactory.createMediaAction(
            mediaSession,
            androidx.core.graphics.drawable.IconCompat.createWithResource(
                context,
                android.R.drawable.ic_media_next,
            ),
            context.getString(R.string.player_next),
            Player.COMMAND_SEEK_TO_NEXT,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(context.getString(R.string.app_name))
            .setContentIntent(contentIntent)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .setStyle(
                MediaStyleNotificationHelper.MediaStyle(mediaSession)
                    .setShowActionsInCompactView(0, 1, 2),
            )
            .build()

        return MediaNotification(NOTIFICATION_ID, notification)
    }

    override fun handleCustomCommand(
        session: MediaSession,
        action: String,
        extras: android.os.Bundle,
    ): Boolean = false

    override fun getNotificationChannelInfo(): MediaNotification.Provider.NotificationChannelInfo =
        MediaNotification.Provider.NotificationChannelInfo(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_playback),
        )
}
