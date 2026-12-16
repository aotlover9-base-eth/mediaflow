package com.mediaflow.app.feature.history

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.data.db.daos.HistoryDao
import com.mediaflow.app.data.db.daos.MediaItemDao
import com.mediaflow.app.data.db.daos.ResumeDao
import com.mediaflow.app.data.db.entities.HistoryEntryEntity
import com.mediaflow.app.data.db.entities.MediaItemEntity
import com.mediaflow.app.data.db.entities.ResumePositionEntity
import com.mediaflow.app.data.library.ThumbnailCache
import com.mediaflow.app.data.prefs.SettingsStore
import com.mediaflow.app.player.controller.PlaybackController
import com.mediaflow.app.player.controller.QueueItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.inject.Inject

data class HistoryRowItem(
    val entryId: Long,
    val mediaId: String,
    val title: String,
    val sourceUri: String?,
    val mimeType: String,
    val startedMs: Long,
    val lastPositionMs: Long,
    val durationMs: Long,
    val isFinished: Boolean,
    val isMissing: Boolean,
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) {
            if (isFinished) 1f else (lastPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

data class HistoryDayGroup(
    val dayKey: Long,
    val items: List<HistoryRowItem>,
)

data class HistoryUiState(
    val isHistoryPaused: Boolean = false,
    val groups: List<HistoryDayGroup> = emptyList(),
)

sealed interface HistoryEffect {
    data object OpenPlayer : HistoryEffect
    data object NavigateToVideos : HistoryEffect
}

/**
 * Coordinates S17 Watch History grouped by day, pause toggle, delete entry, and clear-all actions.
 */
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val historyDao: HistoryDao,
    private val mediaItemDao: MediaItemDao,
    private val resumeDao: ResumeDao,
    private val settingsStore: SettingsStore,
    private val thumbnailCache: ThumbnailCache,
    private val playbackController: PlaybackController,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {

    private val _effects = Channel<HistoryEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    val uiState: StateFlow<HistoryUiState> = combine(
        historyDao.observeAll(),
        mediaItemDao.observeVideos(),
        resumeDao.observeAll(),
        settingsStore.settings,
    ) { entries, videos, resumes, settings ->
        HistoryUiState(
            isHistoryPaused = settings.historyPaused,
            groups = buildDayGroups(entries, videos, resumes),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HistoryUiState(),
    )

    fun setHistoryPaused(paused: Boolean) {
        viewModelScope.launch {
            settingsStore.setHistoryPaused(paused)
        }
    }

    fun deleteEntry(entryId: Long) {
        viewModelScope.launch {
            withContext(dispatchers.io) {
                historyDao.deleteById(entryId)
            }
        }
    }

    fun clearAll() {
        viewModelScope.launch {
            withContext(dispatchers.io) {
                historyDao.clearAll()
            }
        }
    }

    fun openHistoryItem(item: HistoryRowItem) {
        val uri = item.sourceUri ?: return
        if (item.isMissing) return
        val queueItem = QueueItem(
            mediaId = item.mediaId,
            uri = Uri.parse(uri),
            title = item.title,
            mimeType = item.mimeType,
            durationMs = item.durationMs,
        )
        playbackController.openQueue(listOf(queueItem), 0)
        viewModelScope.launch {
            _effects.send(HistoryEffect.OpenPlayer)
        }
    }

    fun browseVideos() {
        viewModelScope.launch {
            _effects.send(HistoryEffect.NavigateToVideos)
        }
    }

    suspend fun loadThumbnail(item: HistoryRowItem): Bitmap? {
        val uri = item.sourceUri ?: return null
        return thumbnailCache.loadThumbnail(item.mediaId, uri)
    }

    companion object {
        fun buildDayGroups(
            entries: List<HistoryEntryEntity>,
            videos: List<MediaItemEntity>,
            resumes: List<ResumePositionEntity>,
        ): List<HistoryDayGroup> {
            if (entries.isEmpty()) return emptyList()
            val videoById = videos.associateBy { it.id }
            val resumeById = resumes.associateBy { it.mediaId }

            val rows = entries.map { entry ->
                val media = videoById[entry.mediaId]
                val resume = resumeById[entry.mediaId]
                HistoryRowItem(
                    entryId = entry.id,
                    mediaId = entry.mediaId,
                    title = media?.displayName ?: "",
                    sourceUri = media?.sourceUri,
                    mimeType = media?.mimeType ?: "video/*",
                    startedMs = entry.startedMs,
                    lastPositionMs = entry.lastPositionMs,
                    durationMs = media?.durationMs ?: resume?.durationMs ?: 0L,
                    isFinished = resume?.finished == true,
                    isMissing = media == null || media.isMissing,
                )
            }

            val cal = Calendar.getInstance()
            return rows.groupBy { row ->
                cal.timeInMillis = row.startedMs
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                cal.timeInMillis
            }.entries
                .sortedByDescending { it.key }
                .map { (dayStart, dayItems) ->
                    HistoryDayGroup(dayKey = dayStart, items = dayItems)
                }
        }

        fun formatDayHeader(
            dayStartMs: Long,
            nowMs: Long,
            todayLabel: String,
            yesterdayLabel: String,
        ): String {
            val nowCal = Calendar.getInstance().apply { timeInMillis = nowMs }
            val targetCal = Calendar.getInstance().apply { timeInMillis = dayStartMs }
            val sameDay = nowCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) &&
                nowCal.get(Calendar.DAY_OF_YEAR) == targetCal.get(Calendar.DAY_OF_YEAR)
            if (sameDay) return todayLabel

            val yesterdayCal = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
            val isYesterday = yesterdayCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) &&
                yesterdayCal.get(Calendar.DAY_OF_YEAR) == targetCal.get(Calendar.DAY_OF_YEAR)
            if (isYesterday) return yesterdayLabel

            return SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(dayStartMs))
        }
    }
}
