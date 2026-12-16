package com.mediaflow.app.data.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Loads 512px video thumbnails via ContentResolver.loadThumbnail (falling back to
 * MediaMetadataRetriever when missing or near-black) and caches them in memory + 200 MB LRU disk cache.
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
    private val blackFallbackChecked = Collections.synchronizedSet(HashSet<String>())

    private val memoryCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    suspend fun loadThumbnail(mediaId: String, uriString: String): Bitmap? = withContext(dispatchers.io) {
        memoryCache.get(mediaId)?.let { return@withContext it }

        val diskFile = File(diskDir, "$mediaId.jpg")
        if (diskFile.exists()) {
            val decoded = runCatching { BitmapFactory.decodeFile(diskFile.absolutePath) }.getOrNull()
            if (decoded != null) {
                if (isNearBlack(decoded) && blackFallbackChecked.add(mediaId)) {
                    val upgraded = loadWithRetriever(uriString)
                    if (upgraded != null && !isNearBlack(upgraded)) {
                        memoryCache.put(mediaId, upgraded)
                        saveToDiskAndTrim(diskFile, upgraded)
                        return@withContext upgraded
                    }
                }
                diskFile.setLastModified(System.currentTimeMillis())
                memoryCache.put(mediaId, decoded)
                return@withContext decoded
            }
        }

        val contentThumb = runCatching {
            context.contentResolver.loadThumbnail(Uri.parse(uriString), Size(512, 512), null)
        }.onFailure { err ->
            LocalLog.d("ThumbnailCache", "Could not load thumbnail for $mediaId: ${err.message}")
        }.getOrNull()

        val resolved = if (contentThumb == null || (isNearBlack(contentThumb) && blackFallbackChecked.add(mediaId))) {
            val retrieverThumb = loadWithRetriever(uriString)
            when {
                retrieverThumb != null && !isNearBlack(retrieverThumb) -> retrieverThumb
                contentThumb != null -> contentThumb
                else -> retrieverThumb
            }
        } else {
            contentThumb
        } ?: return@withContext null

        memoryCache.put(mediaId, resolved)
        saveToDiskAndTrim(diskFile, resolved)
        resolved
    }

    suspend fun clear() = withContext(dispatchers.io) {
        memoryCache.evictAll()
        blackFallbackChecked.clear()
        diskDir.listFiles()?.forEach { it.delete() }
    }

    private fun loadWithRetriever(uriString: String): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, Uri.parse(uriString))
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?: 0L
            val targetUs = if (durationMs > 0L) {
                val fifteenPercentUs = durationMs * 150L
                val minUs = if (durationMs >= 10_000L) 3_000_000L else 0L
                fifteenPercentUs.coerceIn(minUs, 15_000_000L)
            } else {
                15_000_000L
            }
            val firstFrame = extractScaledFrame(retriever, targetUs)
            if (firstFrame != null && !isNearBlack(firstFrame)) {
                firstFrame
            } else if (durationMs > 0L) {
                val midUs = (durationMs * 350L).coerceAtMost(45_000_000L)
                extractScaledFrame(retriever, midUs) ?: firstFrame
            } else {
                firstFrame
            }
        } catch (t: Throwable) {
            LocalLog.d("ThumbnailCache", "Retriever fallback failed: ${t.message}")
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun extractScaledFrame(retriever: MediaMetadataRetriever, timeUs: Long): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            retriever.getScaledFrameAtTime(
                timeUs,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                512,
                512,
            )
        } else {
            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }
    }

    private fun isNearBlack(bitmap: Bitmap): Boolean {
        val readable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return false
        } else {
            bitmap
        }
        val createdCopy = readable !== bitmap
        return try {
            val w = readable.width
            val h = readable.height
            if (w <= 0 || h <= 0) return false
            val grid = 6
            var sumLuma = 0L
            var maxLuma = 0
            var count = 0
            for (gx in 1..grid) {
                val x = (w * gx / (grid + 1)).coerceIn(0, w - 1)
                for (gy in 1..grid) {
                    val y = (h * gy / (grid + 1)).coerceIn(0, h - 1)
                    val pixel = readable.getPixel(x, y)
                    val luma = (Color.red(pixel) * 299 + Color.green(pixel) * 587 + Color.blue(pixel) * 114) / 1000
                    sumLuma += luma
                    if (luma > maxLuma) maxLuma = luma
                    count++
                }
            }
            val avgLuma = if (count > 0) sumLuma / count else 0L
            avgLuma < 14L && maxLuma < 26
        } finally {
            if (createdCopy) {
                readable.recycle()
            }
        }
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
