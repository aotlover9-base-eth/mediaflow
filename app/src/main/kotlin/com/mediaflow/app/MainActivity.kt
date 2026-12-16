package com.mediaflow.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.mediaflow.app.core.design.theme.MediaFlowTheme
import com.mediaflow.app.navigation.MediaFlowNavHost
import com.mediaflow.app.player.controller.PlaybackController
import com.mediaflow.app.player.service.PlaybackService
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Single Activity hosting MediaFlow's Compose UI, PlaybackService startup, and notification permission.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var playbackController: PlaybackController

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        playbackController.setOnPlaybackActiveListener {
            ensurePlaybackServiceStarted()
            requestNotificationPermissionIfNeeded()
        }

        setContent {
            MediaFlowTheme {
                MediaFlowNavHost(playbackController = playbackController)
            }
        }
    }

    override fun onDestroy() {
        playbackController.setOnPlaybackActiveListener(null)
        super.onDestroy()
    }

    private fun ensurePlaybackServiceStarted() {
        val intent = Intent(this, PlaybackService::class.java)
        startService(intent)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
