package com.mediaflow.app.data.library

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import com.mediaflow.app.data.db.daos.FolderGrantDao
import com.mediaflow.app.data.db.entities.FolderGrantEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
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

data class SystemMediaFile(
    val id: String,
    val uri: String,
    val name: String,
    val relativePath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
) {
    val isVideo: Boolean
        get() = mimeType.startsWith("video/")

    val isImage: Boolean
        get() = mimeType.startsWith("image/")

    fun toFolderEntry(): FolderEntry = FolderEntry(
        id = id,
        uri = uri,
        name = name,
        isDirectory = false,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        lastModifiedMs = lastModifiedMs,
        canRename = true,
        canDelete = true,
    )

    fun toCustomFolderItem(): CustomFolderItem = CustomFolderItem(
        id = id,
        uri = uri,
        name = name,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        addedMs = System.currentTimeMillis(),
    )
}

data class SystemFolderEntry(
    val relativePath: String,
    val name: String,
    val videoCount: Int,
    val imageCount: Int,
) {
    val totalCount: Int
        get() = videoCount + imageCount
}

data class SystemDirectoryPage(
    val subfolders: List<SystemFolderEntry>,
    val files: List<FolderEntry>,
    val branchVideos: List<FolderEntry>,
)

data class CustomFolderItem(
    val id: String,
    val uri: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val addedMs: Long,
) {
    val isVideo: Boolean
        get() = mimeType.startsWith("video/") ||
            name.substringAfterLast('.', "").lowercase() in FolderEntry.VIDEO_EXTENSIONS

    val isImage: Boolean
        get() = mimeType.startsWith("image/") ||
            name.substringAfterLast('.', "").lowercase() in FolderEntry.IMAGE_EXTENSIONS

    fun toFolderEntry(): FolderEntry = FolderEntry(
        id = id,
        uri = uri,
        name = name,
        isDirectory = false,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        lastModifiedMs = addedMs,
        canRename = false,
        canDelete = false,
    )
}

data class CustomFolder(
    val id: String,
    val parentId: String? = null,
    val name: String,
    val createdMs: Long,
    val items: List<CustomFolderItem> = emptyList(),
)

/**
 * Manages SAF folder grants, directory browsing, revocation detection, and 200-item paging.
 */
@Singleton
class FolderRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val folderGrantDao: FolderGrantDao,
    private val dispatchers: DispatcherProvider,
) {
    private val customMutex = Mutex()
    private val customFoldersFile: File by lazy {
        File(context.filesDir, CUSTOM_FOLDERS_FILE_NAME)
    }
    private val _customFolders = MutableStateFlow<List<CustomFolder>>(readCustomFoldersFromDisk())

    fun observeGrants(): Flow<List<FolderGrantEntity>> = folderGrantDao.observeAll()

    fun observeCustomFolders(): Flow<List<CustomFolder>> = _customFolders.asStateFlow()

    suspend fun scanAllSystemMedia(excludedFolders: Set<String> = emptySet()): List<SystemMediaFile> =
        withContext(dispatchers.io) {
            val noMediaDirs = HashMap<String, Boolean>()
            val videos = querySystemMediaTable(
                tableUri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                defaultMime = "video/mp4",
                idColName = MediaStore.Video.Media._ID,
                nameColName = MediaStore.Video.Media.DISPLAY_NAME,
                sizeColName = MediaStore.Video.Media.SIZE,
                mimeColName = MediaStore.Video.Media.MIME_TYPE,
                modColName = MediaStore.Video.Media.DATE_MODIFIED,
                relPathColName = MediaStore.Video.Media.RELATIVE_PATH,
                bucketColName = MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
                excludedFolders = excludedFolders,
                noMediaDirs = noMediaDirs,
            )
            val images = querySystemMediaTable(
                tableUri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                defaultMime = "image/jpeg",
                idColName = MediaStore.Images.Media._ID,
                nameColName = MediaStore.Images.Media.DISPLAY_NAME,
                sizeColName = MediaStore.Images.Media.SIZE,
                mimeColName = MediaStore.Images.Media.MIME_TYPE,
                modColName = MediaStore.Images.Media.DATE_MODIFIED,
                relPathColName = MediaStore.Images.Media.RELATIVE_PATH,
                bucketColName = MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
                excludedFolders = excludedFolders,
                noMediaDirs = noMediaDirs,
            )
            videos + images
        }

    fun listSystemDirectory(
        allMedia: List<SystemMediaFile>,
        relativePath: String,
    ): SystemDirectoryPage {
        val prefix = normalizeRelativePath(relativePath)
        val childCounts = LinkedHashMap<String, Pair<Int, Int>>()
        val directFiles = ArrayList<FolderEntry>()
        val branchVideos = ArrayList<FolderEntry>()

        for (item in allMedia) {
            if (!item.relativePath.startsWith(prefix)) continue
            if (item.isVideo) {
                branchVideos.add(item.toFolderEntry())
            }
            val remainder = item.relativePath.removePrefix(prefix)
            if (remainder.isEmpty()) {
                directFiles.add(item.toFolderEntry())
            } else {
                val segment = remainder.substringBefore('/')
                if (segment.isNotBlank()) {
                    val childPath = "$prefix$segment/"
                    val prev = childCounts[childPath] ?: (0 to 0)
                    childCounts[childPath] = if (item.isVideo) {
                        (prev.first + 1) to prev.second
                    } else {
                        prev.first to (prev.second + 1)
                    }
                }
            }
        }

        val subfolders = childCounts.entries.map { (path, counts) ->
            SystemFolderEntry(
                relativePath = path,
                name = path.trimEnd('/').substringAfterLast('/'),
                videoCount = counts.first,
                imageCount = counts.second,
            )
        }.sortedWith { a, b -> VideoRepository.compareNatural(a.name, b.name) }

        val sortedFiles = directFiles.sortedWith { a, b -> VideoRepository.compareNatural(a.name, b.name) }
        val sortedBranchVideos = branchVideos.sortedWith { a, b -> VideoRepository.compareNatural(a.name, b.name) }
        return SystemDirectoryPage(
            subfolders = subfolders,
            files = sortedFiles,
            branchVideos = sortedBranchVideos,
        )
    }

    suspend fun createCustomFolder(name: String, parentId: String? = null): CustomFolder? =
        withContext(dispatchers.io) {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) return@withContext null
            customMutex.withLock {
                val current = _customFolders.value
                val siblingDuplicate = current.any {
                    it.parentId == parentId && it.name.equals(trimmed, ignoreCase = true)
                }
                if (siblingDuplicate) return@withLock null
                val created = CustomFolder(
                    id = UUID.randomUUID().toString(),
                    parentId = parentId,
                    name = trimmed,
                    createdMs = System.currentTimeMillis(),
                )
                val updated = current + created
                writeCustomFoldersToDisk(updated)
                _customFolders.value = updated
                created
            }
        }

    suspend fun renameCustomFolder(folderId: String, newName: String): Boolean =
        withContext(dispatchers.io) {
            val trimmed = newName.trim()
            if (trimmed.isEmpty()) return@withContext false
            customMutex.withLock {
                val current = _customFolders.value
                val target = current.firstOrNull { it.id == folderId } ?: return@withContext false
                val duplicate = current.any {
                    it.id != folderId && it.parentId == target.parentId && it.name.equals(trimmed, ignoreCase = true)
                }
                if (duplicate) return@withContext false
                val updated = current.map { folder ->
                    if (folder.id == folderId) folder.copy(name = trimmed) else folder
                }
                writeCustomFoldersToDisk(updated)
                _customFolders.value = updated
                true
            }
        }

    suspend fun deleteCustomFolder(folderId: String) = withContext(dispatchers.io) {
        customMutex.withLock {
            val current = _customFolders.value
            val toDelete = HashSet<String>()
            val queue = ArrayDeque<String>()
            queue.add(folderId)
            while (queue.isNotEmpty()) {
                val id = queue.removeFirst()
                if (toDelete.add(id)) {
                    current.filter { it.parentId == id }.forEach { queue.add(it.id) }
                }
            }
            val updated = current.filterNot { it.id in toDelete }
            writeCustomFoldersToDisk(updated)
            _customFolders.value = updated
        }
    }

    suspend fun addItemsToCustomFolder(folderId: String, newItems: List<CustomFolderItem>): Int =
        withContext(dispatchers.io) {
            if (newItems.isEmpty()) return@withContext 0
            customMutex.withLock {
                var addedCount = 0
                val updated = _customFolders.value.map { folder ->
                    if (folder.id != folderId) {
                        folder
                    } else {
                        val existingUris = folder.items.mapTo(HashSet()) { it.uri }
                        val distinctNew = newItems.filter { existingUris.add(it.uri) }
                        addedCount = distinctNew.size
                        folder.copy(items = folder.items + distinctNew)
                    }
                }
                if (addedCount > 0) {
                    writeCustomFoldersToDisk(updated)
                    _customFolders.value = updated
                }
                addedCount
            }
        }

    suspend fun removeItemFromCustomFolder(folderId: String, itemUri: String) =
        withContext(dispatchers.io) {
            customMutex.withLock {
                val updated = _customFolders.value.map { folder ->
                    if (folder.id != folderId) {
                        folder
                    } else {
                        folder.copy(items = folder.items.filterNot { it.uri == itemUri })
                    }
                }
                writeCustomFoldersToDisk(updated)
                _customFolders.value = updated
            }
        }

    fun collectCustomBranchVideos(allFolders: List<CustomFolder>, rootFolderId: String): List<CustomFolderItem> {
        val byId = allFolders.associateBy { it.id }
        val result = ArrayList<CustomFolderItem>()
        val seenUris = HashSet<String>()
        val visited = HashSet<String>()
        val queue = ArrayDeque<String>()
        queue.add(rootFolderId)
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            if (!visited.add(id)) continue
            val folder = byId[id] ?: continue
            folder.items.filter { it.isVideo }.forEach { item ->
                if (seenUris.add(item.uri)) result.add(item)
            }
            allFolders.filter { it.parentId == id }.forEach { queue.add(it.id) }
        }
        return result
    }

    private fun querySystemMediaTable(
        tableUri: Uri,
        defaultMime: String,
        idColName: String,
        nameColName: String,
        sizeColName: String,
        mimeColName: String,
        modColName: String,
        relPathColName: String,
        bucketColName: String,
        excludedFolders: Set<String>,
        noMediaDirs: MutableMap<String, Boolean>,
    ): List<SystemMediaFile> {
        val items = ArrayList<SystemMediaFile>()
        val projection = arrayOf(
            idColName,
            nameColName,
            sizeColName,
            mimeColName,
            modColName,
            relPathColName,
            bucketColName,
        )
        runCatching {
            context.contentResolver.query(tableUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(idColName)
                val nameCol = cursor.getColumnIndexOrThrow(nameColName)
                val sizeCol = cursor.getColumnIndexOrThrow(sizeColName)
                val mimeCol = cursor.getColumnIndexOrThrow(mimeColName)
                val modCol = cursor.getColumnIndexOrThrow(modColName)
                val relPathCol = cursor.getColumnIndex(relPathColName)
                val bucketCol = cursor.getColumnIndex(bucketColName)

                while (cursor.moveToNext()) {
                    val mediaId = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(tableUri, mediaId).toString()
                    val rawRelPath = if (relPathCol >= 0) cursor.getString(relPathCol).orEmpty() else ""
                    val rawBucket = if (bucketCol >= 0) cursor.getString(bucketCol).orEmpty() else ""
                    val relPath = normalizeRelativePath(
                        rawRelPath.ifBlank { if (rawBucket.isNotBlank()) "$rawBucket/" else "" },
                    )
                    if (relPath.isNotEmpty() && (isNoMediaPath(relPath, noMediaDirs) || MediaStoreScanner.isExcludedRelativePath(relPath, excludedFolders))) {
                        continue
                    }
                    val name = cursor.getString(nameCol) ?: "Media $mediaId"
                    items.add(
                        SystemMediaFile(
                            id = MediaStoreScanner.sha256(uri),
                            uri = uri,
                            name = name,
                            relativePath = relPath,
                            mimeType = cursor.getString(mimeCol)?.takeIf { it.isNotBlank() } ?: defaultMime,
                            sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L),
                            lastModifiedMs = cursor.getLong(modCol) * 1000L,
                        ),
                    )
                }
            }
        }
        return items
    }

    private fun isNoMediaPath(relativePath: String, cache: MutableMap<String, Boolean>): Boolean {
        cache[relativePath]?.let { return it }
        val hasNoMedia = runCatching {
            File(File("/storage/emulated/0", relativePath), ".nomedia").exists()
        }.getOrDefault(false)
        cache[relativePath] = hasNoMedia
        return hasNoMedia
    }

    private fun normalizeRelativePath(raw: String): String {
        val trimmed = raw.trim().trim('/')
        return if (trimmed.isEmpty()) "" else "$trimmed/"
    }

    private fun readCustomFoldersFromDisk(): List<CustomFolder> = runCatching {
        val file = customFoldersFile
        if (!file.exists()) return emptyList()
        val root = JSONObject(file.readText())
        val foldersJson = root.optJSONArray("folders") ?: return emptyList()
        buildList(foldersJson.length()) {
            for (i in 0 until foldersJson.length()) {
                val obj = foldersJson.optJSONObject(i) ?: continue
                val itemsArr = obj.optJSONArray("items")
                val items = buildList(itemsArr?.length() ?: 0) {
                    if (itemsArr != null) {
                        for (j in 0 until itemsArr.length()) {
                            val itemObj = itemsArr.optJSONObject(j) ?: continue
                            add(
                                CustomFolderItem(
                                    id = itemObj.optString("id"),
                                    uri = itemObj.optString("uri"),
                                    name = itemObj.optString("name"),
                                    mimeType = itemObj.optString("mimeType", "video/*"),
                                    sizeBytes = itemObj.optLong("sizeBytes", 0L),
                                    addedMs = itemObj.optLong("addedMs", 0L),
                                ),
                            )
                        }
                    }
                }
                val parentRaw = obj.optString("parentId", "").ifBlank { null }
                add(
                    CustomFolder(
                        id = obj.optString("id"),
                        parentId = parentRaw,
                        name = obj.optString("name"),
                        createdMs = obj.optLong("createdMs", 0L),
                        items = items,
                    ),
                )
            }
        }
    }.getOrElse { emptyList() }

    private fun writeCustomFoldersToDisk(folders: List<CustomFolder>) {
        runCatching {
            val arr = JSONArray()
            folders.forEach { folder ->
                val itemsArr = JSONArray()
                folder.items.forEach { item ->
                    itemsArr.put(
                        JSONObject().apply {
                            put("id", item.id)
                            put("uri", item.uri)
                            put("name", item.name)
                            put("mimeType", item.mimeType)
                            put("sizeBytes", item.sizeBytes)
                            put("addedMs", item.addedMs)
                        },
                    )
                }
                arr.put(
                    JSONObject().apply {
                        put("id", folder.id)
                        put("parentId", folder.parentId ?: "")
                        put("name", folder.name)
                        put("createdMs", folder.createdMs)
                        put("items", itemsArr)
                    },
                )
            }
            val payload = JSONObject().apply { put("folders", arr) }.toString()
            val tmp = File(customFoldersFile.parentFile, "${customFoldersFile.name}.tmp")
            tmp.writeText(payload)
            if (!tmp.renameTo(customFoldersFile)) {
                customFoldersFile.writeText(payload)
                tmp.delete()
            }
        }.onFailure { err ->
            LocalLog.e("FolderRepository", "Failed saving custom folders", err)
        }
    }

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
        private const val CUSTOM_FOLDERS_FILE_NAME = "mediaflow_custom_folders.json"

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
