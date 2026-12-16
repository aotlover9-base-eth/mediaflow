package com.mediaflow.app.player.session

import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.mediaflow.app.player.controller.PlaybackController
import com.mediaflow.app.player.controller.PlaybackState
import kotlin.math.max

/**
 * Exposes PlaybackController's state and transport actions as a Media3 SimpleBasePlayer
 * so MediaSession, notifications, headsets, and Android Auto share one state source.
 */
@OptIn(UnstableApi::class)
class MediaSessionPlayerAdapter(
    looper: Looper,
    private val controller: PlaybackController,
) : SimpleBasePlayer(looper) {

    @Volatile
    private var latestState: PlaybackState = controller.state.value

    private val supportedCommands: Player.Commands = Player.Commands.Builder()
        .addAll(
            COMMAND_PLAY_PAUSE,
            COMMAND_PREPARE,
            COMMAND_STOP,
            COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            COMMAND_SEEK_TO_NEXT,
            COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            COMMAND_SEEK_TO_PREVIOUS,
            COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            COMMAND_GET_CURRENT_MEDIA_ITEM,
            COMMAND_GET_TIMELINE,
            COMMAND_GET_METADATA,
        )
        .build()

    fun updateFromController(state: PlaybackState) {
        latestState = state
        invalidateState()
    }

    override fun getState(): State {
        val snapshot = latestState
        val playlistItems = snapshot.queue.items.map { item ->
            MediaItemData.Builder(item.mediaId)
                .setMediaItem(
                    MediaItem.Builder()
                        .setMediaId(item.mediaId)
                        .setUri(item.uri)
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(item.title)
                                .build(),
                        )
                        .build(),
                )
                .setDurationUs(max(0L, item.durationMs) * 1000L)
                .setIsSeekable(item.durationMs > 0L)
                .build()
        }

        val playbackState = when {
            !snapshot.isLoaded -> STATE_IDLE
            snapshot.isLoading || snapshot.isBuffering -> STATE_BUFFERING
            snapshot.isEnded -> STATE_ENDED
            else -> STATE_READY
        }

        val builder = State.Builder()
            .setAvailableCommands(supportedCommands)
            .setPlaybackState(playbackState)
            .setPlayWhenReady(snapshot.isPlaying, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setContentPositionMs { snapshot.positionMs.coerceAtLeast(0L) }

        if (playlistItems.isNotEmpty()) {
            val idx = snapshot.queue.currentIndex.coerceIn(0, playlistItems.lastIndex)
            builder.setPlaylist(playlistItems)
            builder.setCurrentMediaItemIndex(idx)
        }

        return builder.build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady) controller.play() else controller.pause()
        return Futures.immediateVoidFuture()
    }

    override fun handlePrepare(): ListenableFuture<*> = Futures.immediateVoidFuture()

    override fun handleStop(): ListenableFuture<*> {
        controller.stopAndSave()
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(
        mediaItemIndex: Int,
        positionMs: Long,
        seekCommand: Int,
    ): ListenableFuture<*> {
        when (seekCommand) {
            COMMAND_SEEK_TO_NEXT,
            COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            -> controller.next()

            COMMAND_SEEK_TO_PREVIOUS,
            COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            -> controller.previous()

            else -> controller.seekTo(positionMs)
        }
        return Futures.immediateVoidFuture()
    }
}
