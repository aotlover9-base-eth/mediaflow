package com.mediaflow.app.data.library

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import com.mediaflow.app.data.db.daos.MediaItemDao
import com.mediaflow.app.data.db.entities.MediaItemEntity
import com.mediaflow.app.data.prefs.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/**
 * Incrementally scans MediaStore video entries into Room on Dispatchers.IO.
 * Uses content URIs only, skips .nomedia and excluded folders, and updates rows only when modified or resized.
 */
@Singleton
class MediaStoreScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaItemDao: MediaItemDao,
    private val settingsStore: SettingsStore,
    private val dispatchers: DispatcherProvider,
) {
    companion object {
        const val SOURCE_TYPE_MEDIASTORE = "mediastore"

        fun sha256(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        /** Extracts a normalized relative folder path (e.g. "movies/trailers") from an SAF tree URI or raw path. */
        internal fun extractRelativeFolderPrefix(folderUriOrPath: String): String? {
            val trimmed = folderUriOrPath.trim()
            if (trimmed.isEmpty()) return null
            val decoded = runCatching { Uri.decode(trimmed) }.getOrDefault(trimmed)
            val rawRelative = when {
                "/tree/" in decoded -> {
                    val afterTree = decoded.substringAfter("/tree/").substringBefore("/document/")
                    if (':' in afterTree) afterTree.substringAfter(':') else afterTree
                }
                decoded.startsWith("content://", ignoreCase = true) -> {
                    val segment = Uri.parse(decoded).lastPathSegment.orEmpty()
                    if (':' in segment) segment.substringAfter(':') else segment
                }
                decoded.startsWith("/storage/emulated/0/", ignoreCase = true) ->
                    decoded.removePrefix("/storage/emulated/0/")
                else -> decoded
            }
            val normalized = rawRelative.replace('\\', '/').trim('/').lowercase()
            return normalized.takeIf { it.isNotEmpty() }
        }

        /** Returns true when [relativePath] lies inside any folder configured in [excludedFolders]. */
        internal fun isExcludedRelativePath(relativePath: String, excludedFolders: Set<String>): Boolean {
            if (excludedFolders.isEmpty()) return false
            val rel = relativePath.replace('\\', '/').trim('/').lowercase()
            if (rel.isEmpty()) return false
            return excludedFolders.any { entry ->
                val prefix = extractRelativeFolderPrefix(entry) ?: return@any false
                rel == prefix || rel.startsWith("$prefix/")
            }
        }
    }

    suspend fun scanVideos(): AppResult<Int> = withContext(dispatchers.io) {
        try {
            val nowMs = System.currentTimeMillis()
            val excludedFolders = runCatching { settingsStore.settings.first().excludedFolders }.getOrDefault(emptySet())
            val existingById = mediaItemDao.getBySourceType(SOURCE_TYPE_MEDIASTORE).associateBy { it.id }

            // Remove items already flagged missing on the previous scan.
            mediaItemDao.deleteMissingForSource(SOURCE_TYPE_MEDIASTORE)

            val scanned = queryMediaStoreVideos(nowMs, existingById, excludedFolders)
            val seenIds = scanned.mapTo(HashSet()) { it.id }
            val toUpsert = scanned.filter { fresh ->
                val prev = existingById[fresh.id]
                prev == null ||
                    prev.isMissing ||
                    prev.dateModifiedMs != fresh.dateModifiedMs ||
                    prev.sizeBytes != fresh.sizeBytes
            }

            if (toUpsert.isNotEmpty()) {
                mediaItemDao.upsertAll(toUpsert)
            }

            val newlyMissing = existingById.values
                .filter { !it.isMissing && it.id !in seenIds }
                .map { it.id }
            if (newlyMissing.isNotEmpty()) {
                mediaItemDao.markMissing(newlyMissing)
            }

            AppResult.Success(scanned.size)
        } catch (se: SecurityException) {
            LocalLog.w("MediaStoreScanner", "Missing storage permission during scan", se)
            AppResult.Failure(AppError.PermissionMissing(se.message))
        } catch (t: Throwable) {
            LocalLog.e("MediaStoreScanner", "MediaStore scan failed", t)
            AppResult.Failure(AppError.Unknown(t.message))
        }
    }

    private suspend fun queryMediaStoreVideos(
        nowMs: Long,
        existingById: Map<String, MediaItemEntity>,
        excludedFolders: Set<String>,
    ): List<MediaItemEntity> {
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.RELATIVE_PATH,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
        )

        val results = mutableListOf<MediaItemEntity>()
        val noMediaDirs = HashSet<String>()

        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            "${MediaStore.Video.Media.DATE_ADDED} DESC",
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
            val widthCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
            val heightCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
            val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
            val modCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)
            val relPathCol = cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
            val bucketCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)

            while (cursor.moveToNext()) {
                coroutineContext.ensureActive()
                val mediaStoreId = cursor.getLong(idCol)
                val uri = ContentUris.withAppendedId(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    mediaStoreId,
                ).toString()

                val relPath = if (relPathCol >= 0) cursor.getString(relPathCol).orEmpty() else ""
                if (relPath.isNotEmpty() && (isNoMediaFolder(relPath, noMediaDirs) || isExcludedRelativePath(relPath, excludedFolders))) {
                    continue
                }

                val folder = (if (bucketCol >= 0) cursor.getString(bucketCol) else null)
                    ?.takeIf { it.isNotBlank() }
                    ?: relPath.trimEnd('/').substringAfterLast('/', "Storage")

                val id = sha256(uri)
                val prev = existingById[id]
                val entity = MediaItemEntity(
                    id = id,
                    sourceType = SOURCE_TYPE_MEDIASTORE,
                    sourceUri = uri,
                    displayName = cursor.getString(nameCol) ?: "Video $mediaStoreId",
                    folderName = folder,
                    durationMs = cursor.getLong(durCol).coerceAtLeast(0L),
                    sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L),
                    mimeType = cursor.getString(mimeCol) ?: "video/*",
                    width = cursor.getInt(widthCol).coerceAtLeast(0),
                    height = cursor.getInt(heightCol).coerceAtLeast(0),
                    frameRate = prev?.frameRate ?: 0f,
                    videoCodec = prev?.videoCodec ?: "",
                    audioCodec = prev?.audioCodec ?: "",
                    hdrType = prev?.hdrType ?: "",
                    dateAddedMs = cursor.getLong(addedCol) * 1000L,
                    dateModifiedMs = cursor.getLong(modCol) * 1000L,
                    lastSeenMs = nowMs,
                    isMissing = false,
                )
                results.add(entity)
            }
        }
        return results
    }

    private fun isNoMediaFolder(relativePath: String, cache: MutableSet<String>): Boolean {
        if (relativePath in cache) return true
        val dir = File("/storage/emulated/0", relativePath)
        val hasNoMedia = runCatching { File(dir, ".nomedia").exists() }.getOrDefault(false)
        if (hasNoMedia) cache.add(relativePath)
        return hasNoMedia
    }

}
