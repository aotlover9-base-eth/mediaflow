package com.mediaflow.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.mediaflow.app.core.design.theme.MediaFlowTheme
import com.mediaflow.app.navigation.MediaFlowNavHost
import dagger.hilt.android.AndroidEntryPoint

/**
 * Single Activity hosting MediaFlow's Compose UI and future media view/share intents.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MediaFlowTheme {
                MediaFlowNavHost()
            }
        }
    }
}
