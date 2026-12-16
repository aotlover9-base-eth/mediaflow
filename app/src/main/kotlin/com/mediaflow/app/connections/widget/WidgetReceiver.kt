package com.mediaflow.app.connections.widget

import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * S27 Glance widget receiver handling widget refresh and Play/Pause/Previous/Next broadcasts.
 */
class WidgetReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = RecentVideoWidget()

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action !in TRANSPORT_ACTIONS) return

        val pendingResult = goAsync()
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            WidgetEntryPoint::class.java,
        )
        val controller = entryPoint.playbackController()

        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            try {
                when (action) {
                    ACTION_PLAY_PAUSE -> controller.togglePlayPause()
                    ACTION_PREVIOUS -> controller.previous()
                    ACTION_NEXT -> controller.next()
                }
                RecentVideoWidget.pushUpdate(context)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.mediaflow.app.widget.ACTION_PLAY_PAUSE"
        const val ACTION_PREVIOUS = "com.mediaflow.app.widget.ACTION_PREVIOUS"
        const val ACTION_NEXT = "com.mediaflow.app.widget.ACTION_NEXT"

        private val TRANSPORT_ACTIONS = setOf(
            ACTION_PLAY_PAUSE,
            ACTION_PREVIOUS,
            ACTION_NEXT,
        )
    }
}
