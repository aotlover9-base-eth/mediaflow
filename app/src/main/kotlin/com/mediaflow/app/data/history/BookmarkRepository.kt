package com.mediaflow.app.data.history

import android.content.Context
import android.graphics.Bitmap
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.common.Formatters
import com.mediaflow.app.core.logging.LocalLog
import com.mediaflow.app.data.db.daos.BookmarkDao
import com.mediaflow.app.data.db.entities.BookmarkEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages per-video playback bookmarks with optional snapshot thumbnails under files/bookmarks.
 */
@Singleton
class BookmarkRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bookmarkDao: BookmarkDao,
    private val dispatchers: DispatcherProvider,
) {
    private val bookmarksDir: File by lazy {
        File(context.filesDir, "bookmarks").apply { mkdirs() }
    }

    fun observeForMedia(mediaId: String): Flow<List<BookmarkEntity>> =
        bookmarkDao.observeForMedia(mediaId)

    suspend fun addBookmark(
        mediaId: String,
        positionMs: Long,
        label: String? = null,
        thumbnail: Bitmap? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): AppResult<BookmarkEntity> = withContext(dispatchers.io) {
        try {
            val safePos = positionMs.coerceAtLeast(0L)
            val resolvedLabel = label?.trim()?.takeIf { it.isNotEmpty() }
                ?: Formatters.formatDuration(safePos)

            val thumbPath = if (thumbnail != null) {
                saveThumbnailFile(mediaId, nowMs, thumbnail)
            } else {
                null
            }

            val entity = BookmarkEntity(
                mediaId = mediaId,
                positionMs = safePos,
                label = resolvedLabel,
                thumbnailPath = thumbPath,
                createdMs = nowMs,
            )
            val id = bookmarkDao.insert(entity)
            AppResult.Success(entity.copy(id = id))
        } catch (t: Throwable) {
            LocalLog.e("BookmarkRepository", "Failed to add bookmark", t)
            AppResult.Failure(AppError.Unknown(t.message))
        }
    }

    suspend fun renameBookmark(id: Long, newLabel: String): AppResult<Unit> = withContext(dispatchers.io) {
        val trimmed = newLabel.trim()
        if (trimmed.isEmpty()) {
            return@withContext AppResult.Failure(AppError.Unsupported("Bookmark label cannot be empty"))
        }
        try {
            bookmarkDao.rename(id, trimmed)
            AppResult.Success(Unit)
        } catch (t: Throwable) {
            LocalLog.e("BookmarkRepository", "Failed to rename bookmark $id", t)
            AppResult.Failure(AppError.Unknown(t.message))
        }
    }

    suspend fun deleteBookmark(id: Long, thumbnailPath: String? = null): AppResult<Unit> = withContext(dispatchers.io) {
        try {
            bookmarkDao.deleteById(id)
            if (!thumbnailPath.isNullOrBlank()) {
                runCatching { File(thumbnailPath).delete() }
            }
            AppResult.Success(Unit)
        } catch (t: Throwable) {
            LocalLog.e("BookmarkRepository", "Failed to delete bookmark $id", t)
            AppResult.Failure(AppError.Unknown(t.message))
        }
    }

    suspend fun clearAll(): AppResult<Unit> = withContext(dispatchers.io) {
        try {
            bookmarkDao.clearAll()
            bookmarksDir.listFiles()?.forEach { it.delete() }
            AppResult.Success(Unit)
        } catch (t: Throwable) {
            LocalLog.e("BookmarkRepository", "Failed to clear bookmarks", t)
            AppResult.Failure(AppError.Unknown(t.message))
        }
    }

    private fun saveThumbnailFile(mediaId: String, nowMs: Long, bitmap: Bitmap): String? {
        return runCatching {
            val safeId = mediaId.take(12).replace(Regex("[^a-zA-Z0-9_-]"), "")
            val file = File(bookmarksDir, "bm_${safeId}_$nowMs.jpg")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            file.absolutePath
        }.onFailure { err ->
            LocalLog.w("BookmarkRepository", "Could not save bookmark thumbnail", err)
        }.getOrNull()
    }
}
