package com.mediaflow.app.data.library

import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.data.db.daos.HistoryDao
import com.mediaflow.app.data.db.daos.MediaItemDao
import com.mediaflow.app.data.db.daos.ResumeDao
import com.mediaflow.app.data.db.entities.MediaItemEntity
import com.mediaflow.app.data.db.entities.ResumePositionEntity
import com.mediaflow.app.data.prefs.VideoSortOption
import com.mediaflow.app.feature.videos.VideoFilter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject
import javax.inject.Singleton

/**
 * UI-ready video projection combining media metadata, resume progress, and duplicate-name hints.
 */
data class VideoLibraryItem(
    val id: String,
    val sourceUri: String,
    val displayName: String,
    val folderName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val dateAddedMs: Long,
    val dateModifiedMs: Long,
    val resumePositionMs: Long,
    val finished: Boolean,
    val lastPlayedMs: Long,
    val hasDuplicateName: Boolean,
) {
    val qualityBadge: String?
        get() = when {
            width >= 3840 || height >= 2160 -> "4K"
            width >= 1920 || height >= 1080 -> "1080p"
            width >= 1280 || height >= 720 -> "720p"
            else -> null
        }

    val containerLabel: String
        get() = displayName.substringAfterLast('.', "").uppercase().ifBlank { "VIDEO" }
}

/**
 * Single repository backing Home and Videos screens with scanning, filtering, and natural sorting.
 */
@Singleton
class VideoRepository @Inject constructor(
    private val mediaItemDao: MediaItemDao,
    private val resumeDao: ResumeDao,
    private val historyDao: HistoryDao,
    private val scanner: MediaStoreScanner,
) {
    fun observeAllVideos(): Flow<List<VideoLibraryItem>> = combine(
        mediaItemDao.observeVideos(),
        resumeDao.observeAll(),
        historyDao.observeLastPlayedTimes(),
    ) { items, resumes, lastPlayed ->
        val resumeMap = resumes.associateBy { it.mediaId }
        val lastPlayedMap = lastPlayed.associate { it.media_id to it.last_played }
        val nameCounts = items.groupingBy { it.displayName.lowercase() }.eachCount()

        items.map { item ->
            val resume = resumeMap[item.id]
            VideoLibraryItem(
                id = item.id,
                sourceUri = item.sourceUri,
                displayName = item.displayName,
                folderName = item.folderName,
                durationMs = item.durationMs,
                sizeBytes = item.sizeBytes,
                mimeType = item.mimeType,
                width = item.width,
                height = item.height,
                dateAddedMs = item.dateAddedMs,
                dateModifiedMs = item.dateModifiedMs,
                resumePositionMs = resume?.positionMs ?: 0L,
                finished = resume?.finished ?: false,
                lastPlayedMs = lastPlayedMap[item.id] ?: 0L,
                hasDuplicateName = (nameCounts[item.displayName.lowercase()] ?: 0) > 1,
            )
        }
    }

    suspend fun getVideoById(mediaId: String): MediaItemEntity? = mediaItemDao.getById(mediaId)

    suspend fun getResume(mediaId: String): ResumePositionEntity? = resumeDao.getByMediaId(mediaId)

    suspend fun getLatestResume(): ResumePositionEntity? = resumeDao.getLatest()

    suspend fun scanDeviceVideos(): AppResult<Int> = scanner.scanVideos()

    companion object Filtering {
        fun applyFilterAndSort(
            items: List<VideoLibraryItem>,
            query: String,
            filter: VideoFilter,
            sort: VideoSortOption,
        ): List<VideoLibraryItem> {
            val trimmed = query.trim()
            val filtered = items.filter { item ->
                val matchesQuery = trimmed.isEmpty() ||
                    item.displayName.contains(trimmed, ignoreCase = true) ||
                    item.folderName.contains(trimmed, ignoreCase = true)

                val matchesFilter = when (filter) {
                    VideoFilter.ALL -> true
                    VideoFilter.UNWATCHED -> item.resumePositionMs <= 0L && !item.finished && item.lastPlayedMs == 0L
                    VideoFilter.IN_PROGRESS -> item.resumePositionMs > 0L && !item.finished
                    VideoFilter.FAVORITES -> false // Populated in M4 with favorites table
                }
                matchesQuery && matchesFilter
            }

            return when (sort) {
                VideoSortOption.NAME -> filtered.sortedWith(Comparator { a, b ->
                    compareNatural(a.displayName, b.displayName)
                })
                VideoSortOption.DATE_ADDED -> filtered.sortedByDescending { it.dateAddedMs }
                VideoSortOption.DATE_MODIFIED -> filtered.sortedByDescending { it.dateModifiedMs }
                VideoSortOption.DURATION -> filtered.sortedByDescending { it.durationMs }
                VideoSortOption.SIZE -> filtered.sortedByDescending { it.sizeBytes }
                VideoSortOption.LAST_PLAYED -> filtered.sortedByDescending { it.lastPlayedMs }
            }
        }

        /**
         * Natural number string ordering so "Episode 2" comes before "Episode 10".
         */
        fun compareNatural(a: String, b: String): Int {
            var i = 0
            var j = 0
            while (i < a.length && j < b.length) {
                val ca = a[i]
                val cb = b[j]
                if (ca.isDigit() && cb.isDigit()) {
                    var na = 0L
                    while (i < a.length && a[i].isDigit()) {
                        na = na * 10 + (a[i] - '0')
                        i++
                    }
                    var nb = 0L
                    while (j < b.length && b[j].isDigit()) {
                        nb = nb * 10 + (b[j] - '0')
                        j++
                    }
                    if (na != nb) return na.compareTo(nb)
                } else {
                    val cmp = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                    if (cmp != 0) return cmp
                    i++
                    j++
                }
            }
            return a.length.compareTo(b.length)
        }
    }
}
