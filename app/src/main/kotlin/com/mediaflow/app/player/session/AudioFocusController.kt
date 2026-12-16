package com.mediaflow.app.player.session

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages Android audio focus during playback: pauses on call/transient loss,
 * resumes only when focus returns after transient loss if playback was active.
 */
@Singleton
class AudioFocusController @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var pausedByTransientLoss = false

    fun requestFocus(
        onPauseRequested: () -> Unit,
        onResumeRequested: () -> Unit,
        isCurrentlyPlaying: () -> Boolean,
    ): Boolean {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
            .build()

        val listener = AudioManager.OnAudioFocusChangeListener { focusChange ->
            when (focusChange) {
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
                -> {
                    if (isCurrentlyPlaying()) {
                        pausedByTransientLoss = true
                        onPauseRequested()
                    }
                }

                AudioManager.AUDIOFOCUS_GAIN -> {
                    if (pausedByTransientLoss) {
                        pausedByTransientLoss = false
                        onResumeRequested()
                    }
                }

                AudioManager.AUDIOFOCUS_LOSS -> {
                    pausedByTransientLoss = false
                    onPauseRequested()
                }
            }
        }

        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener(listener)
            .build()

        focusRequest = request
        return audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    fun abandonFocus() {
        pausedByTransientLoss = false
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        focusRequest = null
    }
}
