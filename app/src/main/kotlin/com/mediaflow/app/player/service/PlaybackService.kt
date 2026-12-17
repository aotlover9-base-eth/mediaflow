package com.mediaflow.app.player.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.mediaflow.app.player.controller.PlaybackController
import com.mediaflow.app.player.session.AudioFocusController
import com.mediaflow.app.player.session.MediaSessionPlayerAdapter
import com.mediaflow.app.player.session.PlaybackNotificationProvider
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Foreground playback service keeping audio alive in the background with MediaSession,
 * media notification controls, audio focus, and unplugged-headset handling.
 */
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    @Inject lateinit var controller: PlaybackController
    @Inject lateinit var audioFocusController: AudioFocusController

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateJob: Job? = null
    private var mediaSession: MediaSession? = null
    private var playerAdapter: MediaSessionPlayerAdapter? = null
    private var noisyReceiverRegistered = false

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                controller.pause()
            }
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val adapter = MediaSessionPlayerAdapter(mainLooper, controller)
        playerAdapter = adapter
        mediaSession = MediaSession.Builder(this, adapter)
            .setId("mediaflow_playback_session")
            .build()
        setMediaNotificationProvider(PlaybackNotificationProvider(this))

        ContextCompat.registerReceiver(
            this,
            becomingNoisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        noisyReceiverRegistered = true

        stateJob = serviceScope.launch {
            var wasPlaying = false
            controller.state.collect { state ->
                adapter.updateFromController(state)
                if (state.isPlaying && !wasPlaying) {
                    audioFocusController.requestFocus(
                        onPauseRequested = { controller.pause() },
                        onResumeRequested = { controller.play() },
                        isCurrentlyPlaying = { controller.state.value.isPlaying },
                    )
                }
                wasPlaying = state.isPlaying
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        controller.savePositionNow()
        if (!controller.state.value.isPlaying) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        stateJob?.cancel()
        serviceScope.cancel()
        audioFocusController.abandonFocus()
        if (noisyReceiverRegistered) {
            runCatching { unregisterReceiver(becomingNoisyReceiver) }
            noisyReceiverRegistered = false
        }
        mediaSession?.release()
        mediaSession = null
        playerAdapter?.release()
        playerAdapter = null
        super.onDestroy()
    }
}
