package com.mediaflow.app.connections.auto

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.mediaflow.app.R
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.data.db.daos.FavoriteDao
import com.mediaflow.app.data.db.daos.MediaItemDao
import com.mediaflow.app.data.db.daos.PlaylistDao
import com.mediaflow.app.data.db.daos.ResumeDao
import com.mediaflow.app.data.db.entities.MediaItemEntity
import com.mediaflow.app.player.controller.QueueItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Builds the paged Android Auto media browse tree (50 items per page, local files only)
 * for Continue watching, Recent, Favorites, Playlists, and Folders (prompt.md §16, S28).
 */
@Singleton
class AutoTree @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaItemDao: MediaItemDao,
    private val resumeDao: ResumeDao,
    private val favoriteDao: FavoriteDao,
    private val playlistDao: PlaylistDao,
    private val dispatchers: DispatcherProvider,
) {

    fun buildRootItem(): MediaItem =
        browsableItem(
            mediaId = ROOT_ID,
            title = context.getString(R.string.auto_root_title),
            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        )

    suspend fun getChildren(
        parentId: String,
        page: Int,
        pageSize: Int,
    ): List<MediaItem> = withContext(dispatchers.io) {
        val effectivePageSize = pageSize.coerceIn(1, PAGE_SIZE)
        val allItems: List<MediaItem> = when {
            parentId == ROOT_ID -> listOf(
                browsableItem(NODE_CONTINUE, context.getString(R.string.auto_continue_watching), MediaMetadata.MEDIA_TYPE_FOLDER_VIDEOS),
                browsableItem(NODE_RECENT, context.getString(R.string.auto_recent), MediaMetadata.MEDIA_TYPE_FOLDER_VIDEOS),
                browsableItem(NODE_FAVORITES, context.getString(R.string.auto_favorites), MediaMetadata.MEDIA_TYPE_FOLDER_VIDEOS),
                browsableItem(NODE_PLAYLISTS, context.getString(R.string.auto_playlists), MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                browsableItem(NODE_FOLDERS, context.getString(R.string.auto_folders), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
            )

            parentId == NODE_CONTINUE -> {
                val localById = localVideos().associateBy { it.id }
                resumeDao.observeContinueWatching().first()
                    .mapNotNull { localById[it.mediaId] }
                    .map { it.toPlayableMediaItem() }
            }

            parentId == NODE_RECENT -> {
                localVideos()
                    .sortedByDescending { it.dateAddedMs }
                    .map { it.toPlayableMediaItem() }
            }

            parentId == NODE_FAVORITES -> {
                val localById = localVideos().associateBy { it.id }
                favoriteDao.observeAll().first()
                    .mapNotNull { localById[it.mediaId] }
                    .map { it.toPlayableMediaItem() }
            }

            parentId == NODE_PLAYLISTS -> {
                playlistDao.observePlaylists().first().map { playlist ->
                    browsableItem(
                        mediaId = "$PREFIX_PLAYLIST${playlist.id}",
                        title = playlist.name,
                        mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                    )
                }
            }

            parentId.startsWith(PREFIX_PLAYLIST) -> {
                val playlistId = parentId.removePrefix(PREFIX_PLAYLIST).toLongOrNull() ?: return@withContext emptyList()
                val localById = localVideos().associateBy { it.id }
                playlistDao.observeItems(playlistId).first()
                    .mapNotNull { localById[it.mediaId] }
                    .map { it.toPlayableMediaItem() }
            }

            parentId == NODE_FOLDERS -> {
                localVideos()
                    .map { it.folderName }
                    .distinct()
                    .sortedBy { it.lowercase() }
                    .map { folder ->
                        browsableItem(
                            mediaId = "$PREFIX_FOLDER$folder",
                            title = folder,
                            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_VIDEOS,
                        )
                    }
            }

            parentId.startsWith(PREFIX_FOLDER) -> {
                val folderName = parentId.removePrefix(PREFIX_FOLDER)
                localVideos()
                    .filter { it.folderName == folderName }
                    .sortedBy { it.displayName.lowercase() }
                    .map { it.toPlayableMediaItem() }
            }

            else -> emptyList()
        }

        paginate(allItems, page, effectivePageSize)
    }

    suspend fun getItem(mediaId: String): MediaItem? = withContext(dispatchers.io) {
        if (mediaId == ROOT_ID) return@withContext buildRootItem()
        val entity = mediaItemDao.getById(mediaId) ?: return@withContext null
        if (!isLocalMedia(entity)) return@withContext null
        entity.toPlayableMediaItem()
    }

    suspend fun resolveQueueItems(requestedIds: List<String>): List<QueueItem> = withContext(dispatchers.io) {
        requestedIds.mapNotNull { id ->
            val entity = mediaItemDao.getById(id) ?: return@mapNotNull null
            if (!isLocalMedia(entity)) return@mapNotNull null
            QueueItem(
                mediaId = entity.id,
                uri = Uri.parse(entity.sourceUri),
                title = entity.displayName,
                mimeType = entity.mimeType,
                durationMs = entity.durationMs,
                width = entity.width,
                height = entity.height,
            )
        }
    }

    private suspend fun localVideos(): List<MediaItemEntity> =
        mediaItemDao.observeVideos().first().filter { isLocalMedia(it) }

    private fun isLocalMedia(entity: MediaItemEntity): Boolean =
        entity.sourceType == "mediastore" || entity.sourceType == "saf"

    private fun browsableItem(
        mediaId: String,
        title: String,
        mediaType: Int,
    ): MediaItem = MediaItem.Builder()
        .setMediaId(mediaId)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(mediaType)
                .build(),
        )
        .build()

    private fun MediaItemEntity.toPlayableMediaItem(): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setUri(Uri.parse(sourceUri))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(displayName)
                .setSubtitle(folderName)
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_VIDEO)
                .build(),
        )
        .build()

    companion object {
        const val ROOT_ID = "mediaflow_root"
        const val NODE_CONTINUE = "continue_watching"
        const val NODE_RECENT = "recent"
        const val NODE_FAVORITES = "favorites"
        const val NODE_PLAYLISTS = "playlists"
        const val NODE_FOLDERS = "folders"
        const val PREFIX_PLAYLIST = "playlist:"
        const val PREFIX_FOLDER = "folder:"
        const val PAGE_SIZE = 50

        fun <T> paginate(items: List<T>, page: Int, pageSize: Int): List<T> {
            if (items.isEmpty() || page < 0 || pageSize <= 0) return emptyList()
            val fromIndex = page * pageSize
            if (fromIndex >= items.size) return emptyList()
            val toIndex = minOf(fromIndex + pageSize, items.size)
            return items.subList(fromIndex, toIndex)
        }
    }
}
