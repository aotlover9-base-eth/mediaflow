package com.mediaflow.app.data.files

import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import com.mediaflow.app.data.db.daos.BookmarkDao
import com.mediaflow.app.data.db.daos.ContinueHiddenDao
import com.mediaflow.app.data.db.daos.FavoriteDao
import com.mediaflow.app.data.db.daos.HistoryDao
import com.mediaflow.app.data.db.daos.MediaItemDao
import com.mediaflow.app.data.db.daos.PlaylistDao
import com.mediaflow.app.data.db.daos.ResumeDao
import com.mediaflow.app.data.db.daos.SkipMarkerDao
import com.mediaflow.app.data.library.ThumbnailCache
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class FileTarget(
    val mediaId: String,
    val uri: String,
    val displayName: String,
    val mimeType: String,
    val sourceType: String = "mediastore",
    val folderName: String = "",
)

enum class RenameError {
    EMPTY,
    INVALID_CHARACTER,
    TOO_LONG,
    DUPLICATE,
}

sealed interface RenameValidation {
    data object Valid : RenameValidation
    data class Invalid(val error: RenameError) : RenameValidation
}

sealed interface FileOpResult {
    data object Success : FileOpResult
    data class NeedsPermission(
        val intentSender: IntentSender,
        val pendingRename: PendingRename? = null,
        val pendingDeleteIds: List<String> = emptyList(),
    ) : FileOpResult

    data class Failure(val error: AppError) : FileOpResult
}

data class PendingRename(
    val mediaId: String,
    val uri: String,
    val newFullName: String,
)

/**
 * Coordinates MediaStore and SAF rename, delete (with Room cascade cleanup), and FileProvider sharing.
 */
@Singleton
class FileOperations @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaItemDao: MediaItemDao,
    private val resumeDao: ResumeDao,
    private val historyDao: HistoryDao,
    private val bookmarkDao: BookmarkDao,
    private val favoriteDao: FavoriteDao,
    private val playlistDao: PlaylistDao,
    private val skipMarkerDao: SkipMarkerDao,
    private val continueHiddenDao: ContinueHiddenDao,
    private val thumbnailCache: ThumbnailCache,
    private val dispatchers: DispatcherProvider,
) {
    suspend fun renameFile(
        target: FileTarget,
        newBaseName: String,
        siblingNames: Collection<String> = emptyList(),
    ): FileOpResult = withContext(dispatchers.io) {
        val (_, extension) = splitNameAndExtension(target.displayName)
        when (val validation = validateRename(newBaseName, extension, siblingNames, target.displayName)) {
            is RenameValidation.Invalid -> return@withContext FileOpResult.Failure(
                AppError.Unsupported(validation.error.name),
            )
            RenameValidation.Valid -> Unit
        }

        val newFullName = "${newBaseName.trim()}$extension"
        if (newFullName == target.displayName) return@withContext FileOpResult.Success

        if (isNetworkSource(target.sourceType, target.uri)) {
            return@withContext try {
                mediaItemDao.updateDisplayName(target.mediaId, newFullName)
                FileOpResult.Success
            } catch (t: Throwable) {
                LocalLog.e("FileOperations", "Failed renaming network item in Room", t)
                FileOpResult.Failure(AppError.Unknown(t.message))
            }
        }

        val parsedUri = Uri.parse(target.uri)
        if (isSafUri(parsedUri)) {
            return@withContext renameSafDocument(target.mediaId, parsedUri, newFullName)
        }

        try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, newFullName)
            }
            val updated = context.contentResolver.update(parsedUri, values, null, null)
            if (updated > 0) {
                mediaItemDao.updateDisplayName(target.mediaId, newFullName)
                FileOpResult.Success
            } else {
                requestMediaStoreWritePermission(target.mediaId, parsedUri, newFullName)
                    ?: FileOpResult.Failure(AppError.AccessDenied("This file can't be renamed here."))
            }
        } catch (rse: RecoverableSecurityException) {
            requestMediaStoreWritePermission(target.mediaId, parsedUri, newFullName)
                ?: FileOpResult.NeedsPermission(
                    intentSender = rse.userAction.actionIntent.intentSender,
                    pendingRename = PendingRename(target.mediaId, target.uri, newFullName),
                )
        } catch (se: SecurityException) {
            requestMediaStoreWritePermission(target.mediaId, parsedUri, newFullName)
                ?: FileOpResult.Failure(AppError.AccessDenied("This file can't be renamed here."))
        } catch (t: Throwable) {
            LocalLog.e("FileOperations", "Rename failed for ${target.displayName}", t)
            FileOpResult.Failure(AppError.AccessDenied("This file can't be renamed here."))
        }
    }

    suspend fun finalizeMediaStoreRename(pending: PendingRename): FileOpResult = withContext(dispatchers.io) {
        try {
            val uri = Uri.parse(pending.uri)
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, pending.newFullName)
            }
            val updated = context.contentResolver.update(uri, values, null, null)
            if (updated > 0) {
                mediaItemDao.updateDisplayName(pending.mediaId, pending.newFullName)
                FileOpResult.Success
            } else {
                FileOpResult.Failure(AppError.AccessDenied("This file can't be renamed here."))
            }
        } catch (t: Throwable) {
            LocalLog.e("FileOperations", "Finalizing MediaStore rename failed", t)
            FileOpResult.Failure(AppError.AccessDenied("This file can't be renamed here."))
        }
    }

    suspend fun deleteFiles(targets: List<FileTarget>): FileOpResult = withContext(dispatchers.io) {
        if (targets.isEmpty()) return@withContext FileOpResult.Success
        if (targets.any { isNetworkSource(it.sourceType, it.uri) }) {
            return@withContext FileOpResult.Failure(
                AppError.Unsupported("Deleting from network shares is not available in this version."),
            )
        }

        val safTargets = targets.filter { isSafUri(Uri.parse(it.uri)) }
        val mediaStoreTargets = targets.filterNot { isSafUri(Uri.parse(it.uri)) }

        if (safTargets.isNotEmpty()) {
            val deletedSafIds = mutableListOf<String>()
            for (target in safTargets) {
                val uri = Uri.parse(target.uri)
                val doc = DocumentFile.fromSingleUri(context, uri)
                if (doc == null || !doc.canWrite()) {
                    if (deletedSafIds.isNotEmpty()) cleanupDeletedMediaIds(deletedSafIds)
                    return@withContext FileOpResult.Failure(
                        AppError.AccessDenied("This folder is read-only."),
                    )
                }
                val deleted = runCatching {
                    DocumentsContract.deleteDocument(context.contentResolver, uri) || doc.delete()
                }.getOrDefault(false)
                if (!deleted) {
                    if (deletedSafIds.isNotEmpty()) cleanupDeletedMediaIds(deletedSafIds)
                    return@withContext FileOpResult.Failure(
                        AppError.AccessDenied("This folder is read-only."),
                    )
                }
                deletedSafIds.add(target.mediaId)
            }
            cleanupDeletedMediaIds(deletedSafIds)
        }

        if (mediaStoreTargets.isNotEmpty()) {
            return@withContext try {
                val uris = mediaStoreTargets.map { Uri.parse(it.uri) }
                val pendingIntent = MediaStore.createDeleteRequest(context.contentResolver, uris)
                FileOpResult.NeedsPermission(
                    intentSender = pendingIntent.intentSender,
                    pendingDeleteIds = mediaStoreTargets.map { it.mediaId },
                )
            } catch (se: SecurityException) {
                LocalLog.w("FileOperations", "Cannot build delete request", se)
                FileOpResult.Failure(AppError.AccessDenied(se.message))
            } catch (t: Throwable) {
                LocalLog.e("FileOperations", "Failed creating MediaStore delete request", t)
                FileOpResult.Failure(AppError.Unknown(t.message))
            }
        }

        FileOpResult.Success
    }

    /**
     * Removes deleted items from library index, playlists, favorites, resume positions,
     * bookmarks, skip markers, and history entries.
     */
    suspend fun cleanupDeletedMediaIds(mediaIds: List<String>) = withContext(dispatchers.io) {
        if (mediaIds.isEmpty()) return@withContext
        mediaItemDao.deleteByIds(mediaIds)
        playlistDao.deleteMediaFromAll(mediaIds)
        historyDao.deleteByMediaIds(mediaIds)
        bookmarkDao.deleteByMediaIds(mediaIds)
        favoriteDao.deleteByMediaIds(mediaIds)
        resumeDao.deleteByMediaIds(mediaIds)
        mediaIds.forEach { id ->
            skipMarkerDao.deleteForMedia(id)
            continueHiddenDao.unhide(id)
        }
    }

    suspend fun clearThumbnailCache() {
        thumbnailCache.clear()
    }

    fun buildShareIntent(targets: List<FileTarget>): AppResult<Intent> {
        if (targets.isEmpty()) return AppResult.Failure(AppError.NotFound())
        return try {
            val networkTargets = targets.filter { isNetworkSource(it.sourceType, it.uri) }
            if (networkTargets.isNotEmpty() && networkTargets.size == targets.size) {
                val text = networkTargets.joinToString("\n") { target ->
                    val clean = sanitizeUrlForDisplayOrShare(target.uri)
                    if (clean.startsWith("http", ignoreCase = true)) clean else "${target.displayName} ($clean)"
                }
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                return AppResult.Success(intent)
            }

            val uris = ArrayList<Uri>(targets.size)
            for (target in targets) {
                if (isNetworkSource(target.sourceType, target.uri)) continue
                val raw = Uri.parse(target.uri)
                val shareable = if (raw.scheme == "file" && raw.path != null) {
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        File(raw.path!!),
                    )
                } else {
                    raw
                }
                uris.add(shareable)
            }
            if (uris.isEmpty()) return AppResult.Failure(AppError.NotFound())

            val mime = resolveCommonMimeType(targets.map { it.mimeType })
            val intent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uris.first())
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = mime
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            AppResult.Success(intent)
        } catch (t: Throwable) {
            LocalLog.e("FileOperations", "Failed building share intent", t)
            AppResult.Failure(AppError.Unknown(t.message))
        }
    }

    private suspend fun renameSafDocument(
        mediaId: String,
        uri: Uri,
        newFullName: String,
    ): FileOpResult {
        return try {
            val doc = DocumentFile.fromSingleUri(context, uri)
            if (doc == null || !doc.canWrite()) {
                return FileOpResult.Failure(AppError.AccessDenied("This file can't be renamed here."))
            }
            val renamedUri = DocumentsContract.renameDocument(context.contentResolver, uri, newFullName)
            if (renamedUri != null || doc.renameTo(newFullName)) {
                mediaItemDao.updateDisplayName(mediaId, newFullName)
                FileOpResult.Success
            } else {
                FileOpResult.Failure(AppError.AccessDenied("This file can't be renamed here."))
            }
        } catch (t: Throwable) {
            LocalLog.w("FileOperations", "SAF rename failed", t)
            FileOpResult.Failure(AppError.AccessDenied("This file can't be renamed here."))
        }
    }

    fun createMediaStoreWriteIntent(uriString: String): IntentSender? {
        return runCatching {
            val uri = Uri.parse(uriString)
            if (isSafUri(uri)) null
            else MediaStore.createWriteRequest(context.contentResolver, listOf(uri)).intentSender
        }.getOrNull()
    }

    private fun requestMediaStoreWritePermission(
        mediaId: String,
        uri: Uri,
        newFullName: String,
    ): FileOpResult? {
        return runCatching {
            val pi = MediaStore.createWriteRequest(context.contentResolver, listOf(uri))
            FileOpResult.NeedsPermission(
                intentSender = pi.intentSender,
                pendingRename = PendingRename(mediaId, uri.toString(), newFullName),
            )
        }.getOrNull()
    }

    private fun isSafUri(uri: Uri): Boolean =
        runCatching { DocumentsContract.isDocumentUri(context, uri) }.getOrDefault(false) &&
            uri.authority != MediaStore.AUTHORITY

    companion object {
        const val MAX_FILE_NAME_LENGTH = 200

        fun splitNameAndExtension(displayName: String): Pair<String, String> {
            val dotIndex = displayName.lastIndexOf('.')
            return if (dotIndex > 0 && dotIndex < displayName.length - 1) {
                displayName.substring(0, dotIndex) to displayName.substring(dotIndex)
            } else {
                displayName to ""
            }
        }

        fun validateRename(
            baseName: String,
            extension: String,
            siblingNames: Collection<String>,
            currentFullName: String,
        ): RenameValidation {
            val trimmed = baseName.trim()
            if (trimmed.isEmpty()) {
                return RenameValidation.Invalid(RenameError.EMPTY)
            }
            if ('/' in trimmed || '\\' in trimmed) {
                return RenameValidation.Invalid(RenameError.INVALID_CHARACTER)
            }
            val fullName = "$trimmed$extension"
            if (fullName.length > MAX_FILE_NAME_LENGTH) {
                return RenameValidation.Invalid(RenameError.TOO_LONG)
            }
            val duplicate = siblingNames.any { existing ->
                existing.equals(fullName, ignoreCase = true) &&
                    !existing.equals(currentFullName, ignoreCase = true)
            }
            if (duplicate) {
                return RenameValidation.Invalid(RenameError.DUPLICATE)
            }
            return RenameValidation.Valid
        }

        fun isNetworkSource(sourceType: String, uri: String): Boolean {
            val st = sourceType.lowercase()
            if (st.startsWith("smb") || st.startsWith("nfs") || st.startsWith("network") ||
                st == "http" || st == "https" || st == "hls" || st == "dash"
            ) {
                return true
            }
            val scheme = uri.substringBefore("://", "").lowercase()
            return scheme in setOf("smb", "nfs", "http", "https")
        }

        fun sanitizeUrlForDisplayOrShare(rawUri: String): String {
            return runCatching {
                val parsed = Uri.parse(rawUri)
                if (parsed.userInfo.isNullOrEmpty()) {
                    rawUri
                } else {
                    parsed.buildUpon().encodedAuthority(
                        parsed.encodedAuthority?.substringAfter('@'),
                    ).build().toString()
                }
            }.getOrDefault(rawUri)
        }

        private fun resolveCommonMimeType(mimeTypes: List<String>): String {
            val distinct = mimeTypes.filter { it.isNotBlank() }.distinct()
            return when {
                distinct.size == 1 -> distinct.first()
                distinct.all { it.startsWith("video/") } -> "video/*"
                distinct.all { it.startsWith("image/") } -> "image/*"
                else -> "*/*"
            }
        }
    }
}
