package com.mediaflow.app.data.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import com.mediaflow.app.data.db.daos.FolderGrantDao
import com.mediaflow.app.data.db.entities.FolderGrantEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Represents an entry inside a Storage Access Framework (SAF) folder listing.
 */
data class FolderEntry(
    val id: String,
    val uri: String,
    val name: String,
    val isDirectory: Boolean,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val canRename: Boolean,
    val canDelete: Boolean,
) {
    val isVideo: Boolean
        get() = !isDirectory && (mimeType.startsWith("video/") || hasExtension(VIDEO_EXTENSIONS))

    val isImage: Boolean
        get() = !isDirectory && (mimeType.startsWith("image/") || hasExtension(IMAGE_EXTENSIONS))

    val isSupportedMedia: Boolean
        get() = isVideo || isImage

    private fun hasExtension(extensions: Set<String>): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in extensions
    }

    companion object {
        val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "ts", "m2ts", "3gp", "flv", "wmv")
        val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp", "dng")
    }
}

data class FolderGrantState(
    val grant: FolderGrantEntity,
    val isRevoked: Boolean,
)

data class FolderPage(
    val entries: List<FolderEntry>,
    val totalCount: Int,
    val loadedCount: Int,
    val pageIndex: Int,
    val hasMore: Boolean,
    val isReadOnly: Boolean,
)

data class StorageSummary(
    val totalBytes: Long,
    val freeBytes: Long,
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) {
            ((totalBytes - freeBytes).toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

/**
 * Manages SAF folder grants, directory browsing, revocation detection, and 200-item paging.
 */
@Singleton
class FolderRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val folderGrantDao: FolderGrantDao,
    private val dispatchers: DispatcherProvider,
) {
    fun observeGrants(): Flow<List<FolderGrantEntity>> = folderGrantDao.observeAll()

    /**
     * Takes a persistable read+write SAF permission when possible (falling back to read-only)
     * and stores the folder grant in Room.
     */
    suspend fun addGrant(treeUri: Uri): AppResult<FolderGrantEntity> = withContext(dispatchers.io) {
        try {
            val resolver = context.contentResolver
            val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            try {
                resolver.takePersistableUriPermission(treeUri, rwFlags)
            } catch (se: SecurityException) {
                // Some providers grant read-only access; persist read permission and report read-only later.
                LocalLog.w("FolderRepository", "Write permission unavailable, taking read-only grant", se)
                resolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            val displayName = rootDoc?.name?.takeIf { it.isNotBlank() }
                ?: treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')
                ?: "Folder"

            val entity = FolderGrantEntity(
                treeUri = treeUri.toString(),
                displayName = displayName,
                addedMs = System.currentTimeMillis(),
            )
            folderGrantDao.upsert(entity)
            AppResult.Success(entity)
        } catch (se: SecurityException) {
            LocalLog.w("FolderRepository", "SAF grant denied", se)
            AppResult.Failure(AppError.PermissionMissing(se.message))
        } catch (t: Throwable) {
            LocalLog.e("FolderRepository", "Failed to add folder grant", t)
            AppResult.Failure(AppError.Unknown(t.message))
        }
    }

    suspend fun removeGrant(treeUri: String) = withContext(dispatchers.io) {
        runCatching {
            val parsed = Uri.parse(treeUri)
            context.contentResolver.releasePersistableUriPermission(
                parsed,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        folderGrantDao.delete(treeUri)
    }

    suspend fun isGrantRevoked(treeUri: String): Boolean = withContext(dispatchers.io) {
        runCatching {
            val uri = Uri.parse(treeUri)
            val hasPersisted = context.contentResolver.persistedUriPermissions.any { perm ->
                perm.uri == uri && perm.isReadPermission
            }
            if (!hasPersisted) return@runCatching true
            val doc = DocumentFile.fromTreeUri(context, uri)
            doc == null || !doc.exists() || !doc.canRead()
        }.getOrDefault(true)
    }

    suspend fun listChildrenPage(
        rootTreeUri: String,
        directoryUri: String,
        showAllFiles: Boolean,
        pageIndex: Int,
        pageSize: Int = DEFAULT_PAGE_SIZE,
    ): AppResult<FolderPage> = withContext(dispatchers.io) {
        try {
            val rootUri = Uri.parse(rootTreeUri)
            val dirUri = Uri.parse(directoryUri)
            if (isGrantRevoked(rootTreeUri)) {
                return@withContext AppResult.Failure(AppError.PermissionMissing("Folder access revoked"))
            }

            val dirDoc = DocumentFile.fromTreeUri(context, dirUri)
            val isReadOnly = dirDoc?.canWrite() != true

            val rawEntries = queryChildrenFast(rootUri, dirUri)
                ?: listViaDocumentFile(dirDoc)

            val filteredSorted = sortAndFilterEntries(rawEntries, showAllFiles)
            val page = paginateEntries(
                entries = filteredSorted,
                pageIndex = pageIndex,
                pageSize = pageSize,
                pagingThreshold = PAGING_THRESHOLD,
            )
            AppResult.Success(page.copy(isReadOnly = isReadOnly))
        } catch (se: SecurityException) {
            LocalLog.w("FolderRepository", "SAF permission revoked during listing", se)
            AppResult.Failure(AppError.PermissionMissing(se.message))
        } catch (t: Throwable) {
            LocalLog.e("FolderRepository", "Failed to list folder children", t)
            AppResult.Failure(AppError.StorageUnavailable(t.message))
        }
    }

    suspend fun getStorageSummary(): StorageSummary = withContext(dispatchers.io) {
        runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            StorageSummary(
                totalBytes = stat.totalBytes,
                freeBytes = stat.availableBytes,
            )
        }.getOrDefault(StorageSummary(totalBytes = 0L, freeBytes = 0L))
    }

    private fun queryChildrenFast(rootTreeUri: Uri, dirUri: Uri): List<FolderEntry>? {
        val parentDocId = runCatching {
            if (DocumentsContract.isDocumentUri(context, dirUri)) {
                DocumentsContract.getDocumentId(dirUri)
            } else {
                DocumentsContract.getTreeDocumentId(rootTreeUri)
            }
        }.getOrNull() ?: return null

        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(rootTreeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_FLAGS,
        )

        val entries = mutableListOf<FolderEntry>()
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            val flagsCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)

            while (cursor.moveToNext()) {
                val docId = if (idCol >= 0) cursor.getString(idCol) else continue
                val name = (if (nameCol >= 0) cursor.getString(nameCol) else null) ?: continue
                val mime = (if (mimeCol >= 0) cursor.getString(mimeCol) else null).orEmpty()
                val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                val modified = if (modCol >= 0 && !cursor.isNull(modCol)) cursor.getLong(modCol).coerceAtLeast(0L) else 0L
                val flags = if (flagsCol >= 0 && !cursor.isNull(flagsCol)) cursor.getInt(flagsCol) else 0

                val docUri = DocumentsContract.buildDocumentUriUsingTree(rootTreeUri, docId).toString()
                entries.add(
                    FolderEntry(
                        id = MediaStoreScanner.sha256(docUri),
                        uri = docUri,
                        name = name,
                        isDirectory = isDir,
                        mimeType = mime,
                        sizeBytes = size,
                        lastModifiedMs = modified,
                        canRename = (flags and DocumentsContract.Document.FLAG_SUPPORTS_RENAME) != 0,
                        canDelete = (flags and DocumentsContract.Document.FLAG_SUPPORTS_DELETE) != 0,
                    ),
                )
            }
        }
        return entries
    }

    private fun listViaDocumentFile(dirDoc: DocumentFile?): List<FolderEntry> {
        if (dirDoc == null) return emptyList()
        return dirDoc.listFiles().mapNotNull { file ->
            val name = file.name ?: return@mapNotNull null
            val uriStr = file.uri.toString()
            FolderEntry(
                id = MediaStoreScanner.sha256(uriStr),
                uri = uriStr,
                name = name,
                isDirectory = file.isDirectory,
                mimeType = file.type.orEmpty(),
                sizeBytes = file.length().coerceAtLeast(0L),
                lastModifiedMs = file.lastModified().coerceAtLeast(0L),
                canRename = file.canWrite(),
                canDelete = file.canWrite(),
            )
        }
    }

    companion object {
        const val DEFAULT_PAGE_SIZE = 200
        const val PAGING_THRESHOLD = 500

        /**
         * Places directories first, then supported media (or all files), sorted naturally by name.
         */
        fun sortAndFilterEntries(
            raw: List<FolderEntry>,
            showAllFiles: Boolean,
        ): List<FolderEntry> {
            return raw
                .filter { entry ->
                    entry.isDirectory || showAllFiles || entry.isSupportedMedia
                }
                .sortedWith { a, b ->
                    when {
                        a.isDirectory != b.isDirectory -> if (a.isDirectory) -1 else 1
                        else -> VideoRepository.compareNatural(a.name, b.name)
                    }
                }
        }

        /**
         * Returns all entries when total <= pagingThreshold, otherwise slices pages of pageSize (200).
         */
        fun paginateEntries(
            entries: List<FolderEntry>,
            pageIndex: Int,
            pageSize: Int = DEFAULT_PAGE_SIZE,
            pagingThreshold: Int = PAGING_THRESHOLD,
        ): FolderPage {
            if (entries.size <= pagingThreshold) {
                return FolderPage(
                    entries = entries,
                    totalCount = entries.size,
                    loadedCount = entries.size,
                    pageIndex = 0,
                    hasMore = false,
                    isReadOnly = false,
                )
            }
            val safePage = pageIndex.coerceAtLeast(0)
            val endExclusive = ((safePage + 1) * pageSize).coerceAtMost(entries.size)
            return FolderPage(
                entries = entries.subList(0, endExclusive),
                totalCount = entries.size,
                loadedCount = endExclusive,
                pageIndex = safePage,
                hasMore = endExclusive < entries.size,
                isReadOnly = false,
            )
        }
    }
}
