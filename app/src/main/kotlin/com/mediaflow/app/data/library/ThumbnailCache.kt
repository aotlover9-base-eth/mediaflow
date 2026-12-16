package com.mediaflow.app.data.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import android.util.Size
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Loads 512px video thumbnails via ContentResolver.loadThumbnail and caches them in memory
 * and under cache/thumbs (capped at 200 MB LRU).
 */
@Singleton
class ThumbnailCache @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) {
    private val maxDiskBytes = 200L * 1024L * 1024L
    private val diskDir: File by lazy {
        File(context.cacheDir, "thumbs").apply { mkdirs() }
    }

    private val memoryCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    suspend fun loadThumbnail(mediaId: String, uriString: String): Bitmap? = withContext(dispatchers.io) {
        memoryCache.get(mediaId)?.let { return@withContext it }

        val diskFile = File(diskDir, "$mediaId.jpg")
        if (diskFile.exists()) {
            val decoded = runCatching { BitmapFactory.decodeFile(diskFile.absolutePath) }.getOrNull()
            if (decoded != null) {
                diskFile.setLastModified(System.currentTimeMillis())
                memoryCache.put(mediaId, decoded)
                return@withContext decoded
            }
        }

        val loaded = runCatching {
            context.contentResolver.loadThumbnail(Uri.parse(uriString), Size(512, 512), null)
        }.onFailure { err ->
            LocalLog.d("ThumbnailCache", "Could not load thumbnail for $mediaId: ${err.message}")
        }.getOrNull() ?: return@withContext null

        memoryCache.put(mediaId, loaded)
        saveToDiskAndTrim(diskFile, loaded)
        loaded
    }

    suspend fun clear() = withContext(dispatchers.io) {
        memoryCache.evictAll()
        diskDir.listFiles()?.forEach { it.delete() }
    }

    private fun saveToDiskAndTrim(target: File, bitmap: Bitmap) {
        runCatching {
            FileOutputStream(target).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            trimDiskCacheIfNeeded()
        }
    }

    private fun trimDiskCacheIfNeeded() {
        val files = diskDir.listFiles()?.toList() ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxDiskBytes) return

        for (file in files.sortedBy { it.lastModified() }) {
            val len = file.length()
            if (file.delete()) {
                total -= len
            }
            if (total <= maxDiskBytes) break
        }
    }
}
