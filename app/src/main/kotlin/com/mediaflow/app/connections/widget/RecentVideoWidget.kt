package com.mediaflow.app.connections.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import com.mediaflow.app.core.common.Formatters
import com.mediaflow.app.data.db.MediaFlowDatabase
import com.mediaflow.app.data.library.ThumbnailCache
import com.mediaflow.app.player.controller.PlaybackController
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first

sealed interface RecentWidgetState {
    data object Empty : RecentWidgetState
    data object MissingFile : RecentWidgetState
    data class Ready(
        val mediaId: String,
        val title: String,
        val positionMs: Long,
        val durationMs: Long,
        val isPlaying: Boolean,
        val qualityBadge: String?,
        val thumbnail: Bitmap?,
    ) : RecentWidgetState {
        val progressFraction: Float
            get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

        val timeSummary: String
            get() = "${Formatters.formatDuration(positionMs)} / ${Formatters.formatDuration(durationMs)}"
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun database(): MediaFlowDatabase
    fun playbackController(): PlaybackController
    fun thumbnailCache(): ThumbnailCache
}

/**
 * S27 Glance app widget displaying the active or most recent video in Small (2x2) and Medium (4x2) sizes.
 */
class RecentVideoWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(SMALL_SIZE, MEDIUM_SIZE),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = loadWidgetState(context)
        provideContent {
            GlanceTheme {
                WidgetContent(context = context, state = state)
            }
        }
    }

    private suspend fun loadWidgetState(context: Context): RecentWidgetState {
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            WidgetEntryPoint::class.java,
        )
        val controller = entryPoint.playbackController()
        val db = entryPoint.database()
        val thumbCache = entryPoint.thumbnailCache()

        val live = controller.state.value
        val activeItem = live.currentItem
        if (live.isLoaded && activeItem != null) {
            val entity = db.mediaItemDao().getById(activeItem.mediaId)
            if (entity?.isMissing == true) return RecentWidgetState.MissingFile
            val thumb = thumbCache.loadThumbnail(activeItem.mediaId, activeItem.uri.toString())
            val badge = when {
                live.width >= 3840 || live.height >= 2160 -> "4K"
                live.width >= 1920 || live.height >= 1080 -> "1080p"
                else -> null
            }
            return RecentWidgetState.Ready(
                mediaId = activeItem.mediaId,
                title = activeItem.title,
                positionMs = live.positionMs,
                durationMs = live.durationMs,
                isPlaying = live.isPlaying,
                qualityBadge = badge,
                thumbnail = thumb,
            )
        }

        val latestResume = db.resumeDao().observeContinueWatching().first().firstOrNull()
            ?: db.resumeDao().getLatest()
        if (latestResume != null) {
            val entity = db.mediaItemDao().getById(latestResume.mediaId)
                ?: return RecentWidgetState.MissingFile
            if (entity.isMissing) return RecentWidgetState.MissingFile
            val thumb = thumbCache.loadThumbnail(entity.id, entity.sourceUri)
            val badge = when {
                entity.width >= 3840 || entity.height >= 2160 -> "4K"
                entity.width >= 1920 || entity.height >= 1080 -> "1080p"
                else -> null
            }
            return RecentWidgetState.Ready(
                mediaId = entity.id,
                title = entity.displayName,
                positionMs = latestResume.positionMs,
                durationMs = entity.durationMs,
                isPlaying = false,
                qualityBadge = badge,
                thumbnail = thumb,
            )
        }

        val mostRecentVideo = db.mediaItemDao().observeVideos().first()
            .maxByOrNull { it.dateAddedMs }
            ?: return RecentWidgetState.Empty
        val thumb = thumbCache.loadThumbnail(mostRecentVideo.id, mostRecentVideo.sourceUri)
        val badge = when {
            mostRecentVideo.width >= 3840 || mostRecentVideo.height >= 2160 -> "4K"
            mostRecentVideo.width >= 1920 || mostRecentVideo.height >= 1080 -> "1080p"
            else -> null
        }
        return RecentWidgetState.Ready(
            mediaId = mostRecentVideo.id,
            title = mostRecentVideo.displayName,
            positionMs = 0L,
            durationMs = mostRecentVideo.durationMs,
            isPlaying = false,
            qualityBadge = badge,
            thumbnail = thumb,
        )
    }

    companion object {
        val SMALL_SIZE = DpSize(120.dp, 120.dp)
        val MEDIUM_SIZE = DpSize(240.dp, 110.dp)
        const val EXTRA_MEDIA_ID = "com.mediaflow.app.extra.WIDGET_MEDIA_ID"

        suspend fun pushUpdate(context: Context) {
            runCatching { RecentVideoWidget().updateAll(context) }
        }
    }
}

@Composable
private fun WidgetContent(
    context: Context,
    state: RecentWidgetState,
) {
    val size = LocalSize.current
    if (size.width >= RecentVideoWidget.MEDIUM_SIZE.width) {
        WidgetMedium(context = context, state = state)
    } else {
        WidgetSmall(context = context, state = state)
    }
}

class WidgetPlayPauseAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        context.sendBroadcast(
            Intent(context, WidgetReceiver::class.java).apply {
                action = WidgetReceiver.ACTION_PLAY_PAUSE
            },
        )
    }
}

class WidgetPreviousAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        context.sendBroadcast(
            Intent(context, WidgetReceiver::class.java).apply {
                action = WidgetReceiver.ACTION_PREVIOUS
            },
        )
    }
}

class WidgetNextAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        context.sendBroadcast(
            Intent(context, WidgetReceiver::class.java).apply {
                action = WidgetReceiver.ACTION_NEXT
            },
        )
    }
}
